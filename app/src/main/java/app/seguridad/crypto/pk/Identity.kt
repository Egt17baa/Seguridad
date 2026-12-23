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
import java.security.SecureRandom

private const val BAD_SEED = "La semilla de la identidad no es válida"
internal const val BAD_PUBLIC_KEY = "La clave pública no es válida"

/**
 * La identidad de una persona: de una semilla de 32 bytes salen, con HKDF-SHA256 (sal vacía) y un `info` propio para
 * cada una, la clave privada de Ed25519 (firmar) y la de X-Wing (recibir mensajes). Con la misma semilla salen siempre
 * las mismas claves.
 *
 * No guarda la semilla: solo la lee al construirse, y quien la pasa sigue siendo dueño de su array y lo pone a cero cuando
 * quiera. Las claves privadas viven en el núcleo (3.0, tarea 2.8), que las borra en [close]; después, todo lo que las
 * usa lanza [IllegalStateException]. Las claves públicas siguen disponibles. Hay que cerrarla siempre: el núcleo
 * no tiene sitio más que para 64.
 */
class Identity(seed: ByteArray) : AutoCloseable {
    /** El número de esta identidad en el núcleo; 0, si está cerrada. `@Volatile`: un [close] desde otro hilo lo ven todos. */
    @Volatile private var manejador = 0L

    private val edPublicBytes = ByteArray(ED_PUBLIC_BYTES)
    private val kemPublicBytes = ByteArray(KEM_PUBLIC_BYTES)

    /** Clave pública de Ed25519 (32 bytes). Una copia en cada llamada: quien la recibe puede modificarla sin efecto. */
    val edPublic: ByteArray get() = edPublicBytes.copyOf()

    /** Clave pública de X-Wing (1216 bytes). Una copia en cada llamada: quien la recibe puede modificarla sin efecto. */
    val kemPublic: ByteArray get() = kemPublicBytes.copyOf()

    init {
        if (seed.size != KEY_BYTES) throw CryptoFailure(BAD_SEED)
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

    override fun close() {
        val id = manejador
        manejador = 0
        if (id != 0L) NucleoPk.identidadSoltar(id)
    }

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
 * La huella para comparar dos tarjetas por teléfono: `SHA-512(labeled("seguridad-fingerprint-v1") ‖ suite ‖ Ed25519 ‖
 * X-Wing)`, en 6 grupos de 5 cifras. El grupo `i` es el valor de los 5 bytes que empiezan en `i*5` (big-endian, sin
 * signo) módulo 100.000. No depende del nombre de la tarjeta. Los tamaños tienen que ser exactos, porque si no se podría
 * mover un byte de una clave a la otra sin cambiar la huella.
 */
fun fingerprint(edPublic: ByteArray, kemPublic: ByteArray): String {
    if (edPublic.size != ED_PUBLIC_BYTES || kemPublic.size != KEM_PUBLIC_BYTES) throw CryptoFailure(BAD_PUBLIC_KEY)
    return Nucleo.llamar(Nucleo.Contexto.OTRA) { NucleoPk.huella(edPublic, kemPublic) }.decodeToString()
}
