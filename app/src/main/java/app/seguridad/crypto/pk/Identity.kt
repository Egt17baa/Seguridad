// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.crypto.pk

import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.KEY_BYTES
import app.seguridad.crypto.randomBytes
import app.seguridad.crypto.secureRandom
import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoException
import app.seguridad.nucleo.NucleoPk
import org.bouncycastle.crypto.AsymmetricCipherKeyPair
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.crypto.signers.Ed25519phSigner
import java.security.SecureRandom

private const val ED_INFO = "seguridad-identity-ed25519-v1"
private const val XWING_INFO = "seguridad-identity-xwing-v1"

private const val BAD_SEED = "La semilla de la identidad no es válida"
internal const val BAD_PUBLIC_KEY = "La clave pública no es válida"

/**
 * La identidad de una persona: de una semilla de 32 bytes salen, con HKDF-SHA256 (sal vacía) y un `info` propio para
 * cada una, la clave privada de Ed25519 (firmar) y la de X-Wing (recibir mensajes). Con la misma semilla salen siempre
 * las mismas claves.
 *
 * No guarda la semilla: solo la lee al construirse, y quien la pasa sigue siendo dueño de su array y lo pone a cero cuando
 * quiera. Las claves privadas viven en el núcleo (3.0, tarea 2.8), que las borra en [close]; después, [sign], [fileSigner] y
 * [kemKeyPair] lanzan [IllegalStateException]. Las claves públicas siguen disponibles. Hay que cerrarla siempre: el núcleo
 * no tiene sitio más que para 64.
 *
 * De transición, hasta que las tareas 2.11 y 2.12 pasen al núcleo los mensajes y los archivos para un contacto: [fileSigner] y [kemKeyPair] siguen con Bouncy Castle, y sus objetos de clave no se pueden poner
 * a cero (guardan su propia copia). [close] solo suelta la referencia, y esa copia vive hasta que el recolector de basura la
 * libere.
 */
class Identity(seed: ByteArray) : AutoCloseable {
    // @Volatile: un close() desde otro hilo lo ven sign(), fileSigner() y kemKeyPair().
    /** El número de esta identidad en el núcleo; 0, si está cerrada. */
    @Volatile private var manejador = 0L
    @Volatile private var edPrivate: Ed25519PrivateKeyParameters?
    @Volatile private var kemPair: AsymmetricCipherKeyPair?

    private val edPublicBytes: ByteArray
    private val kemPublicBytes: ByteArray

    /** Clave pública de Ed25519 (32 bytes). Una copia en cada llamada: quien la recibe puede modificarla sin efecto. */
    val edPublic: ByteArray get() = edPublicBytes.copyOf()

    /** Clave pública de X-Wing (1216 bytes). Una copia en cada llamada: quien la recibe puede modificarla sin efecto. */
    val kemPublic: ByteArray get() = kemPublicBytes.copyOf()

    init {
        if (seed.size != KEY_BYTES) throw CryptoFailure(BAD_SEED)
        val ed = derived(seed, ED_INFO, Ed25519PrivateKeyParameters.KEY_SIZE) { Ed25519PrivateKeyParameters(it, 0) }
        // Las dos claves de Bouncy Castle son de transición: las borran las tareas 2.11 y 2.12.
        val h = hpkeSuite()
        // Nunca `HPKE.deriveKeyPair`: en Bouncy Castle 1.86 no coincide con el borrador. La pública sale de la privada.
        val kem = derived(seed, XWING_INFO, KEM_SECRET_BYTES) { h.deserializePrivateKey(it, null) }
        edPrivate = ed
        kemPair = kem
        edPublicBytes = ByteArray(ED_PUBLIC_BYTES)
        kemPublicBytes = ByteArray(KEM_PUBLIC_BYTES)
        // Lo último: si algo fallara después, nadie tendría la identidad para cerrarla.
        manejador = Nucleo.llamar(Nucleo.Contexto.OTRA) { NucleoPk.identidadNueva(seed, edPublicBytes, kemPublicBytes) }
    }

    /** Firma [data] con Ed25519 puro: el mensaje firmado es `labeled(label) ‖ data`. */
    fun sign(label: String, data: ByteArray): ByteArray {
        val etiqueta = labeled(label)
        return conSuNumero(Nucleo.Contexto.OTRA) { id -> NucleoPk.identidadFirmar(id, etiqueta, data) }
    }

    /**
     * Llama al núcleo ([usar], con lo que diga [contexto] de sus errores) con el número de esta identidad. Lo único que el núcleo
     * puede encontrar mal en sus argumentos es ese número: cerrada, también si el [close] cae durante la llamada, es
     * [IllegalStateException].
     */
    internal fun <T> conSuNumero(contexto: Nucleo.Contexto, usar: (Long) -> T): T = try {
        Nucleo.llamar(contexto) { usar(manejador) }
    } catch (e: NucleoException) {
        throw if (e.codigo == Codigo.ARGUMENTO_INVALIDO) closed() else e
    }

    /** Lanza [IllegalStateException] si está cerrada: para saberlo antes de leer un archivo entero. */
    internal fun exigeAbierta() {
        if (manejador == 0L) throw closed()
    }

    /**
     * Un firmador de Ed25519ph (prehash SHA-512) ya iniciado, con [context] como contexto del RFC 8032. Se le pasan los
     * datos con `update` a medida que llegan y se termina con `generateSignature()`.
     */
    fun fileSigner(context: String): Ed25519phSigner =
        Ed25519phSigner(asciiLabel(context)).apply { init(true, edKey()) }

    /** El par de claves de X-Wing, para `HPKE.setupBaseR`. */
    fun kemKeyPair(): AsymmetricCipherKeyPair = kemPair ?: throw closed()

    override fun close() {
        val id = manejador
        manejador = 0
        edPrivate = null
        kemPair = null
        if (id != 0L) NucleoPk.identidadSoltar(id)
    }

    private fun edKey(): Ed25519PrivateKeyParameters = edPrivate ?: throw closed()

    private fun closed() = IllegalStateException("La identidad está cerrada")
}

/** Semilla nueva de una identidad: 32 bytes del generador seguro. Quien la pide la pone a cero al terminar. */
fun newIdentitySeed(random: SecureRandom = secureRandom): ByteArray = randomBytes(KEY_BYTES, random)

/**
 * Comprueba una firma de [Identity.sign]. Da `false`, nunca lanza, con una clave o una firma que no miden lo que deben
 * o que no son válidas; tampoco con una firma con `S` fuera de rango, una clave no canónica o una de orden pequeño (con la que
 * una firma con R neutro y S = 0 valdría para casi cualquier mensaje). La regla es la de `nucleo/src/pk/firma.rs`: la de
 * Bouncy Castle en la v2.1.2, y además se rechaza lo que solo cuadra con el cofactor, que ninguna firma de Clavero necesita
 * (`FirmasDiferencialTest.casosFrontera`).
 */
fun verify(edPublic: ByteArray, label: String, data: ByteArray, sig: ByteArray): Boolean {
    // Antes de copiar nada: lo que no mide lo que debe no es una firma ni una clave.
    if (sig.size != SIG_BYTES || edPublic.size != ED_PUBLIC_BYTES) return false
    val etiqueta = labeled(label)
    return Nucleo.llamar(Nucleo.Contexto.OTRA) { NucleoPk.firmaVerificar(edPublic, etiqueta, data, sig) }
}

/**
 * El verificador de Ed25519ph para [fileSigner], ya iniciado: `update` con los datos y `verifySignature(sig)`. De transición,
 * con Bouncy Castle: lo pasa al núcleo la tarea 2.12.
 */
fun fileVerifier(edPublic: ByteArray, context: String): Ed25519phSigner {
    val key = decodeEdPublic(edPublic) ?: throw CryptoFailure(BAD_PUBLIC_KEY)
    return Ed25519phSigner(asciiLabel(context)).apply { init(false, key) }
}

/** La clave pública de Ed25519, o `null` si no mide 32 bytes o no es un punto válido de la curva. */
private fun decodeEdPublic(edPublic: ByteArray): Ed25519PublicKeyParameters? {
    if (edPublic.size != ED_PUBLIC_BYTES) return null
    return try {
        Ed25519PublicKeyParameters(edPublic, 0)
    } catch (e: IllegalArgumentException) {
        null // Bouncy Castle decodifica el punto al construirla y lanza con uno que no está en la curva
    }
}

/**
 * La huella para comparar dos tarjetas por teléfono: `SHA-512(labeled("seguridad-fingerprint-v1") ‖ suite ‖ Ed25519 ‖
 * X-Wing)`, en 6 grupos de 5 cifras. El grupo `i` es el valor de los 5 bytes que empiezan en `i*5` (big-endian, sin
 * signo) módulo 100.000. No depende del nombre de la tarjeta. Los tamaños tienen que ser exactos, porque si no se podría
 * mover un byte de una clave a la otra sin cambiar la huella.
 */
fun fingerprint(edPublic: ByteArray, kemPublic: ByteArray): String {
    if (edPublic.size != ED_PUBLIC_BYTES || kemPublic.size != KEM_PUBLIC_BYTES) throw CryptoFailure(BAD_PUBLIC_KEY)
    return Nucleo.llamar(Nucleo.Contexto.OTRA) { NucleoPk.huella(edPublic, kemPublic) }.decodeToString()
}

/**
 * HKDF-SHA256 (RFC 5869) de [seed] con sal vacía y [info]; [build] usa la clave y después se pone a cero.
 *
 * Lo que no se puede poner a cero con la API de Bouncy Castle: `HKDFParameters` clona la semilla, y el HMAC del
 * `HKDFBytesGenerator` guarda la clave pseudoaleatoria (PRK) y sus bloques internos hasta que el recolector de basura
 * libere esos objetos. Solo se pone a cero lo que es nuestro: la clave derivada [key].
 */
private inline fun <T> derived(seed: ByteArray, info: String, length: Int, build: (ByteArray) -> T): T {
    val key = ByteArray(length)
    try {
        HKDFBytesGenerator(SHA256Digest()).apply {
            init(HKDFParameters(seed, null, asciiLabel(info)))
            generateBytes(key, 0, length)
        }
        return build(key)
    } finally {
        key.fill(0)
    }
}
