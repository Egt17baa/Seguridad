// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.crypto.pk

import app.seguridad.crypto.CHUNK_BYTES
import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.MAX_TEXT_FILE_BYTES
import app.seguridad.crypto.readFully
import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoPk
import java.io.InputStream

/*
 * Firmas de clave pública (diseño: «Firma de un texto» y «Firma de un archivo»). Se leen para siempre desde la 1.2.0.
 *
 * Texto: el texto normalizado, un salto de línea y la línea `SGS1:` + Base64url sin relleno de
 *
 *   "SG" | 0x02 | 0x04 (firma de texto) | 0x01 (suite) | clave Ed25519 del firmante (32)
 *   | firma Ed25519 (64) de "seguridad-text-sig-v1" 00 ‖ texto normalizado en UTF-8
 *
 * Archivo (`.sgsig`, exactamente 101 bytes):
 *
 *   "SG" | 0x02 | 0x05 (firma de archivo) | 0x01 (suite) | clave Ed25519 del firmante (32)
 *   | firma Ed25519ph (64), contexto "seguridad-file-sig-v1", del contenido del archivo (SHA-512 lo aplica el firmador)
 *
 * El contexto de `.sgsig` no es el de la firma dentro de un archivo cifrado para un contacto
 * (`seguridad-file-msg-sig-v1`): si lo fuera, alguien podría convencer a Ana de firmar un archivo preparado y usar su
 * firma como si ella hubiera enviado un archivo cifrado. Por eso una no vale como la otra.
 *
 * Los dos formatos los escribe y los lee el núcleo (3.0, tarea 2.9: `nucleo/src/pk/texto_firmado.rs` y `archivo_firmado.rs`).
 * Aquí quedan sus errores y leer el archivo.
 *
 * La firma solo dice «esta clave firmó esto»: **nada dice que la clave sea de ningún contacto**. Quien llama la compara
 * con las que conoce.
 */

/** Prefijo de la línea con la firma de un texto. */
const val SIGNATURE_PREFIX = "SGS1:"

/** Extensión del archivo con la firma de otro archivo. */
const val SIGNATURE_EXTENSION = ".sgsig"

private const val TOO_LONG_TEXT = "El texto es demasiado largo para firmarlo"
private const val TOO_BIG_TEXT = "El texto es demasiado grande"
private const val BAD_TEXT = "El texto no es válido"
private const val NOT_SIGNED = "El texto no lleva una firma ($SIGNATURE_PREFIX)"
private const val TEXT_AFTER_SIGNATURE = "Hay texto después de la firma: no se puede comprobar qué está firmado"
private const val DAMAGED_SIGNATURE = "La firma está dañada o incompleta"
private const val BAD_TEXT_SIGNATURE = "La firma no es válida: el texto ha cambiado o no es de quien dice"
private const val BAD_FILE_SIGNATURE = "La firma no es válida: el archivo ha cambiado o no es de quien dice"

/** Lo que falla al firmar un texto. No hay derivación, y ningún coste que decir. */
private val SIGNING_TEXT = Nucleo.Contexto.Formato({ null }) {
    when (it) {
        Codigo.TEXTO_NO_VALIDO -> BAD_TEXT
        Codigo.DEMASIADO_LARGO -> TOO_LONG_TEXT
        else -> null
    }
}

/** Lo que falla al comprobar un texto firmado. */
private val CHECKING_TEXT = Nucleo.Contexto.Formato({ null }) {
    when (it) {
        Codigo.DEMASIADO_GRANDE -> TOO_BIG_TEXT
        Codigo.SIN_PREFIJO -> NOT_SIGNED
        Codigo.DANADO -> DAMAGED_SIGNATURE
        Codigo.TEXTO_TRAS_LA_FIRMA -> TEXT_AFTER_SIGNATURE
        // Los bits que sobran en el último carácter de la firma no son cero.
        Codigo.MARCAS_DESCONOCIDAS -> BAD_BASE64
        Codigo.FORMATO_NO_COMPATIBLE -> NOT_COMPATIBLE
        Codigo.FORMATO_OTRO_TIPO -> OTHER_KIND
        Codigo.TEXTO_NO_VALIDO -> BAD_TEXT
        Codigo.FIRMA_NO_VALIDA -> BAD_TEXT_SIGNATURE
        else -> null
    }
}

/** Lo que falla al comprobar la firma de un archivo. */
private val CHECKING_FILE = Nucleo.Contexto.Formato({ null }) {
    when (it) {
        Codigo.FORMATO_NO_COMPATIBLE -> NOT_COMPATIBLE
        Codigo.FORMATO_OTRO_TIPO -> OTHER_KIND
        Codigo.DANADO -> DAMAGED_SIGNATURE
        Codigo.CLAVE_PUBLICA_NO_VALIDA -> BAD_PUBLIC_KEY
        Codigo.FIRMA_NO_VALIDA -> BAD_FILE_SIGNATURE
        else -> null
    }
}

/**
 * Firma [text] con [me]: da el texto normalizado, un `\n` y la línea `SGS1:` con la firma. Normalizado es en Unicode NFC, con
 * `\r\n` y `\r` pasados a `\n` y sin espacios ni saltos al principio ni al final (el `trim()` de Kotlin): así los cambios que
 * suelen hacer las apps de chat no rompen la firma. Ed25519 es determinista: el mismo texto da siempre el mismo bloque. Lanza
 * [CryptoFailure] con un sustituto suelto o con un texto de tal tamaño que el bloque pasaría de [MAX_TEXT_FILE_BYTES] (lo máximo
 * que se lee al verificar).
 */
fun signText(text: String, me: Identity): String =
    text(Nucleo.conSecreto(text.toCharArray()) { chars -> me.conSuNumero(SIGNING_TEXT) { id -> NucleoPk.textoFirmar(id, chars) } })

/** El texto de [utf8], que después se pone a cero. */
private fun text(utf8: ByteArray): String = try {
    utf8.decodeToString()
} finally {
    utf8.fill(0)
}

/**
 * El texto firmado, ya normalizado, y la clave Ed25519 de quien lo firmó (32 bytes). Con `equals` por el contenido de
 * la clave; sin el texto en `toString`.
 */
data class SignedText(val text: String, val signerEd: ByteArray) {
    override fun equals(other: Any?): Boolean = other is SignedText && text == other.text && signerEd.contentEquals(other.signerEd)

    override fun hashCode(): Int = text.hashCode() * 31 + signerEd.contentHashCode()

    override fun toString(): String = "SignedText(length=${text.length})"
}

/**
 * Comprueba un texto firmado y da el texto y la clave del firmante, o lanza [CryptoFailure] (nunca otra excepción).
 *
 * - Se toma la **última** aparición de [SIGNATURE_PREFIX]: lo que va antes, normalizado igual que al firmar, es el texto
 *   firmado, y la firma tiene que cuadrar con eso. Una línea `SGS1:` falsa antes (o dentro del texto) solo forma parte
 *   del texto; una añadida después deja el bloque sin firma válida.
 * - La firma mide siempre 135 caracteres: si el chat la ha partido en varias líneas o con espacios se
 *   juntan hasta completarlos. Se lee en Base64url canónico. **Detrás de la firma solo puede haber espacios y saltos de
 *   línea**: con cualquier otra cosa (una nota, «PD: mi cuenta nueva es…») se rechaza, para que nadie pueda añadir texto
 *   que parezca avalado por una firma válida.
 * - Con más de [MAX_TEXT_FILE_BYTES] caracteres se rechaza sin mirarlo.
 *
 * La clave que se devuelve es con la que se comprobó la firma, pero **nada dice que sea de un contacto**.
 */
fun verifySignedText(block: String): SignedText {
    // También lo mira el núcleo: aquí, para no copiar un texto enorme.
    if (block.length > MAX_TEXT_FILE_BYTES) throw CryptoFailure(TOO_BIG_TEXT)
    val signerEd = ByteArray(ED_PUBLIC_BYTES)
    val signed = Nucleo.conSecreto(block.toCharArray()) { chars -> Nucleo.llamar(CHECKING_TEXT) { NucleoPk.textoVerificar(chars, signerEd) } }
    return SignedText(text(signed), signerEd)
}

/**
 * Los bytes del `.sgsig` de [input] con [me] (101 exactamente), que se lee entero en bloques de 64 KiB: la memoria no
 * crece con el tamaño. No cierra [input], y sus errores salen tal cual.
 */
fun signFile(input: InputStream, me: Identity): ByteArray {
    me.exigeAbierta()
    return Nucleo.conManejador(
        crear = { Nucleo.llamar(Nucleo.Contexto.OTRA) { NucleoPk.firmaArchivoNueva() } },
        soltar = { NucleoPk.firmaArchivoSoltar(it) },
    ) { id ->
        readInto(id, input)
        me.conSuNumero(Nucleo.Contexto.OTRA) { yo -> NucleoPk.firmaArchivoFirmar(id, yo) }
    }
}

/**
 * Comprueba que [sig] (un `.sgsig`) es de [input] y da la clave Ed25519 de quien lo firmó, o lanza [CryptoFailure]. Se
 * rechaza sin leer [input] un `.sgsig` que no mide exactamente 101 bytes, que no es de la suite 1, que es de otro tipo (por
 * ejemplo, un archivo cifrado) o cuya clave no vale. Una firma hecha con otro contexto (como la de dentro de un archivo cifrado
 * para un contacto) no vale. [input] se lee entero, en bloques de 64 KiB, y no se cierra; sus errores salen tal cual. La regla
 * es la de [verify]. **Nada dice que la clave que se devuelve sea de un contacto**: quien llama la compara con las que conoce.
 */
fun verifyFileSignature(input: InputStream, sig: ByteArray): ByteArray = Nucleo.conManejador(
    crear = { Nucleo.llamar(CHECKING_FILE) { NucleoPk.firmaArchivoNuevaVerificar(sig) } },
    soltar = { NucleoPk.firmaArchivoSoltar(it) },
) { id ->
    readInto(id, input)
    Nucleo.llamar(CHECKING_FILE) { NucleoPk.firmaArchivoVerificar(id) }
}

/** Pasa [input] entero al archivo [id] del núcleo. */
private fun readInto(id: Long, input: InputStream) {
    val chunk = ByteArray(CHUNK_BYTES)
    try {
        while (true) {
            val n = input.readFully(chunk)
            if (n == 0) break
            Nucleo.llamar(Nucleo.Contexto.OTRA) { NucleoPk.firmaArchivoDatos(id, chunk, n) }
            if (n < chunk.size) break
        }
    } finally {
        chunk.fill(0)
    }
}
