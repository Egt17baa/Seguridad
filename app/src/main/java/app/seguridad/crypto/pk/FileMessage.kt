// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.crypto.pk

import app.seguridad.crypto.CHUNK_BYTES
import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.MAX_FILE_NAME_BYTES
import app.seguridad.crypto.STREAM_PREFIX_BYTES
import app.seguridad.crypto.TAG_BYTES
import app.seguridad.crypto.randomBytes
import app.seguridad.crypto.readFully
import app.seguridad.crypto.safeFileName
import app.seguridad.crypto.secureRandom
import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoException
import app.seguridad.nucleo.NucleoFormatos
import app.seguridad.nucleo.NucleoPk
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom

/*
 * Archivo cifrado para un contacto (diseño: «Archivo cifrado para un contacto (`.sgenc`)»). Se lee para siempre desde
 * la 1.2.0:
 *
 *   cabecera   = "SG" | 0x02 | 0x03 (archivo para un contacto) | 0x01 (suite) | enc (1120) | prefijo STREAM (7)
 *   clave      = HPKE (setupBaseS, info = "seguridad-file-v1").export("seguridad-file-key-v1", 32)
 *   registro 0 = longitud (2, como en `.sgenc` con contraseña) | sellado(marcas (1) | [clave Ed25519 del remitente (32)]
 *                | nombre del archivo en UTF-8)
 *   datos      = registros de 64 KiB de texto en claro (el último puede ser más corto), ninguno marcado como último
 *   final      = marcado como último: vacío si no está firmado, o la firma (64) si lo está
 *   firma      = Ed25519ph(contexto "seguridad-file-msg-sig-v1",
 *                          cabecera ‖ clave Ed25519 del destinatario (32) ‖ clave X-Wing del destinatario (1216)
 *                          ‖ registro 0 en claro ‖ datos en claro)
 *
 * Todos los registros se sellan con ChaCha20-Poly1305, con el nonce STREAM de `FileCrypto.kt` (prefijo ‖ contador de
 * 4 bytes ‖ marca de último) y la cabecera completa como datos asociados: el registro 0 lleva el contador 0, los de datos
 * el 1, 2, … y el final el siguiente, con la marca de último. Así, truncar, quitar el final, repetir, reordenar o cambiar
 * un bit se detecta.
 *
 * Cómo se reconoce el final sin longitudes: los registros de después del 0 no llevan longitud. El lector sabe cuánto
 * mide el registro final (16 bytes, o 80 si el registro 0 dice «firmado») y que todos los de datos miden 64 KiB + 16
 * salvo el último, que puede ser más corto; por eso los últimos 16 u 80 bytes del flujo son siempre el final, y lo
 * anterior son los registros de datos.
 *
 * La firma lleva su propio contexto (`seguridad-file-msg-sig-v1`), distinto del de `.sgsig` (`seguridad-file-sig-v1`): una
 * firma de un `.sgsig` nunca vale dentro de un archivo cifrado. Cubre la cabecera (con su `enc` y su prefijo), la
 * identidad entera del destinatario (Ed25519 ‖ X-Wing) y el registro 0 (con el nombre), así que no se puede reenviar a
 * otra persona ni cambiar el nombre, y una tarjeta con la X-Wing de otra persona y su propia Ed25519 (unknown key-share:
 * Davis, «Defective Sign & Encrypt», USENIX 2001) no hace que la dueña de esa X-Wing lo vea como firmado para ella.
 *
 * Los registros los sella y los abre el núcleo (3.0, tarea 2.12: `nucleo/src/pk/archivo.rs` y `formato/flujo.rs`), que tiene la clave
 * y no la da. Aquí quedan los flujos, los tamaños, los errores y el azar.
 */

private const val FLAG_SIGNED: Byte = 0x01
private const val FILE_HEADER_BYTES = 5 + ENC_BYTES + STREAM_PREFIX_BYTES
private const val RECORD_BYTES = CHUNK_BYTES + TAG_BYTES
private const val MIN_RECORD0_BYTES = 1 + TAG_BYTES
private const val MAX_RECORD0_BYTES = 1 + ED_PUBLIC_BYTES + MAX_FILE_NAME_BYTES + TAG_BYTES

private const val CANNOT_ENCRYPT_FILE = "No se ha podido cifrar el archivo para este contacto"
private const val TOO_BIG_FILE = "Archivo demasiado grande"
private const val DAMAGED_FILE = "El archivo está dañado o incompleto"
private const val UNKNOWN_FILE_MARKS = "El archivo usa una función que esta versión no conoce"
private const val BAD_FILE_SIGNATURE = "La firma del archivo no es válida"

/** Lo que falla al cifrar. No hay derivación, y ningún coste que decir. */
private val ENCRYPTING_FILE = Nucleo.Contexto.Formato({ null }) {
    when (it) {
        Codigo.CLAVE_PUBLICA_NO_VALIDA -> CANNOT_ENCRYPT_FILE
        Codigo.DEMASIADO_GRANDE -> TOO_BIG_FILE // Nunca se repite un nonce.
        else -> null
    }
}

/** Lo que falla al abrir. */
private val OPENING_FILE = Nucleo.Contexto.Formato({ null }) {
    when (it) {
        Codigo.FORMATO_NO_COMPATIBLE -> NOT_COMPATIBLE
        Codigo.FORMATO_OTRO_TIPO -> OTHER_KIND
        Codigo.NO_ES_PARA_TI -> NOT_FOR_ME
        Codigo.MARCAS_DESCONOCIDAS -> UNKNOWN_FILE_MARKS
        Codigo.CLAVE_PUBLICA_NO_VALIDA -> BAD_PUBLIC_KEY // La de quien firma.
        Codigo.DANADO, Codigo.AUTENTICACION -> DAMAGED_FILE
        Codigo.DEMASIADO_GRANDE -> TOO_BIG_FILE
        Codigo.FIRMA_NO_VALIDA -> BAD_FILE_SIGNATURE
        else -> null
    }
}

/**
 * Lo que se ha abierto: el nombre (sin ruta, listo para guardar) y, si venía firmado y la firma es válida, la clave
 * Ed25519 de quien lo firmó. **Nada dice que esa clave sea de ningún contacto**: quien llama la compara con las que conoce.
 */
data class OpenedFile(val name: String, val senderEd: ByteArray?) {
    override fun equals(other: Any?): Boolean =
        other is OpenedFile && name == other.name && (senderEd contentEquals other.senderEd)

    override fun hashCode(): Int = name.hashCode() * 31 + (senderEd?.contentHashCode() ?: 0)

    /** Sin el nombre: que un registro o una pantalla de errores no lo copie sin querer. */
    override fun toString(): String = "OpenedFile(signed=${senderEd != null})"
}

/**
 * Cifra [input] para [recipient] y lo escribe en [output] en registros de 64 KiB, con [name] (sin ruta) en el registro 0.
 * Con [sender] el archivo va firmado (la firma lleva su clave Ed25519); con `null`, sin firmar. La memoria que se usa no
 * depende del tamaño del archivo. Lanza [CryptoFailure] con una clave del destinatario con la que no se puede cifrar (una
 * tarjeta de [parseCard] no la tiene, pero [Card] se puede construir a mano) y con un archivo de más de 2^32 registros;
 * [IllegalStateException] si [sender] está cerrada. Los errores de lectura y de escritura son los del flujo.
 *
 * La semilla efímera y el prefijo STREAM salen de [random]. [input] y [output] los abre y los cierra quien llama.
 */
fun encryptFileFor(
    input: InputStream,
    output: OutputStream,
    name: String,
    recipient: Card,
    sender: Identity?,
    random: SecureRandom = secureRandom,
) {
    val ikmE = randomBytes(IKM_E_BYTES, random)
    val streamPrefix = randomBytes(STREAM_PREFIX_BYTES, random)
    try {
        encryptFileFor(input, output, name, recipient, sender, ikmE, streamPrefix)
    } finally {
        ikmE.fill(0)
    }
}

/**
 * [encryptFileFor] con la semilla efímera [ikmE] (64 bytes) y el prefijo STREAM [streamPrefix] (7 bytes) fijos, para los
 * vectores: con la misma entrada sale siempre el mismo archivo. Un tamaño que no es el suyo es un [CryptoFailure].
 * Nunca se usa con valores repetidos salvo en los tests: repetirlos repite la clave y los nonces.
 */
internal fun encryptFileFor(
    input: InputStream,
    output: OutputStream,
    name: String,
    recipient: Card,
    sender: Identity?,
    ikmE: ByteArray,
    streamPrefix: ByteArray,
) {
    encryptFileForNameBytes(input, output, safeFileName(name).toByteArray(Charsets.UTF_8), recipient, sender, ikmE, streamPrefix)
}

/**
 * [encryptFileFor] with the name already as UTF-8 [nameBytes] (wiped at the end), without [safeFileName]: only so the tests
 * can write a file like one from an older build or another app, with a name up to [MAX_FILE_NAME_BYTES]. Same format.
 */
internal fun encryptFileForNameBytes(
    input: InputStream,
    output: OutputStream,
    nameBytes: ByteArray,
    recipient: Card,
    sender: Identity?,
    ikmE: ByteArray,
    streamPrefix: ByteArray,
) {
    try {
        if (ikmE.size != IKM_E_BYTES || streamPrefix.size != STREAM_PREFIX_BYTES) throw CryptoFailure(CANNOT_ENCRYPT_FILE)
        if (nameBytes.size > MAX_FILE_NAME_BYTES) throw CryptoFailure(CANNOT_ENCRYPT_FILE)
        val header = ByteArray(FILE_HEADER_BYTES)
        val signerEd = sender?.edPublic
        Nucleo.conManejador(
            crear = { Nucleo.llamar(ENCRYPTING_FILE) { NucleoPk.contactoNuevoCifrar(recipient.edPublic, recipient.kemPublic, signerEd, ikmE, streamPrefix, header) } },
            soltar = { NucleoPk.contactoSoltar(it) },
        ) { id ->
            sender?.exigeAbierta() // antes de escribir nada
            val sealed0 = Nucleo.llamar(ENCRYPTING_FILE) { NucleoPk.contactoNombre(id, nameBytes) }
            output.write(header)
            output.write(ByteBuffer.allocate(2).putShort(sealed0.size.toShort()).array())
            output.write(sealed0)

            val record = ByteArray(RECORD_BYTES) // se sella donde se lee
            try {
                while (true) {
                    val n = input.readFully(record, CHUNK_BYTES)
                    if (n == 0) break
                    val last = n < CHUNK_BYTES // un registro corto solo puede ser el último de datos
                    val sealed = Nucleo.llamar(ENCRYPTING_FILE) { NucleoFormatos.flujoLote(id, record, n, last, record) }
                    output.write(record, 0, sealed)
                    if (last) break
                }
            } finally {
                record.fill(0)
            }
            val close = { signer: Long -> NucleoPk.contactoCerrar(id, signer, ByteArray(0)) }
            output.write(if (sender != null) sender.conSuNumero(ENCRYPTING_FILE, close) else Nucleo.llamar(ENCRYPTING_FILE) { close(0) })
            output.flush()
        }
    } finally {
        nameBytes.fill(0)
    }
}

/**
 * Abre un archivo de [encryptFileFor] para la identidad [me] y escribe lo descifrado en [output]; devuelve el nombre
 * (pasado por [safeFileName]) y, con firma válida, la clave del remitente (ver [OpenedFile]).
 *
 * **Se escribe a medida que se descifra.** Cada registro se autentica antes de escribirse, pero que el archivo esté
 * completo (que no le falte el final), y que la firma sea válida, solo se sabe al llegar al registro final. Con un
 * [CryptoFailure] la salida tiene un trozo del archivo o todo, sin comprobar: **quien llama tiene que borrarla** (se
 * escribe aparte y solo se da por buena si esta función vuelve) y no enseñar el remitente ni abrir lo escrito.
 *
 * 2.1.2 (diseño, §6, descartado): no se cambia para comprobar la firma antes de escribir, porque haría falta leer el
 * archivo dos veces o guardarlo entero en memoria. Por eso **quien la llame tiene que escribir en un temporal propio y no
 * entregarlo si la firma o el final fallan**. El único que la llama, `decryptReceivedFileToTemp` (`vault/PkActions.kt`),
 * escribe en una subcarpeta propia de la caché, la borra con cualquier excepción y solo devuelve el archivo y el
 * remitente si esta función vuelve; el usuario solo lo guarda después, desde ese temporal.
 *
 * Lanza [CryptoFailure] por lo que está mal en el archivo o no es para mí (los errores del flujo son los suyos). Un fallo
 * interno del núcleo no dice nada del archivo y sale como [NucleoException] (RBB-3). Los [CryptoFailure] son:
 * - [NOT_FOR_ME] si HPKE no lo abre: es de otra persona, o la cabecera o el registro 0 están manipulados;
 * - el rechazo de la cabecera si no es de la suite 1 o no es de un archivo para un contacto;
 * - con una marca desconocida (un bit distinto de 0 que no es el de «firmado»), un registro que no cuadra, un archivo
 *   truncado, con algo de más o con un registro cambiado de sitio;
 * - con la marca de «firmado» y una firma que no es válida: se rechaza entero, nunca se enseña como «sin firmar».
 */
fun decryptFileFor(input: InputStream, output: OutputStream, me: Identity): OpenedFile = decryptFileFor(input, output, me, rawName = false)

/**
 * [decryptFileFor] que, con [rawName], devuelve el nombre de dentro tal cual (UTF-8 estricto, sin pasar por [safeFileName]),
 * para que «Abrir lo recibido» lo sanee con su propia regla (un nombre vacío da «archivo-recibido» y no «archivo»). El
 * formato y todo lo demás son idénticos.
 */
internal fun decryptFileFor(input: InputStream, output: OutputStream, me: Identity, rawName: Boolean): OpenedFile {
    val head = ByteArray(FILE_HEADER_BYTES)
    val header = head.copyOf(input.readFully(head))
    return Nucleo.conManejador(
        crear = { me.conSuNumero(OPENING_FILE) { yo -> NucleoPk.contactoNuevoAbrir(yo, header) } },
        soltar = { NucleoPk.contactoSoltar(it) },
    ) { id ->
        val lengthBytes = ByteArray(2)
        if (input.readFully(lengthBytes) != 2) throw CryptoFailure(DAMAGED_FILE)
        val length = ByteBuffer.wrap(lengthBytes).short.toInt() and 0xFFFF
        if (length < MIN_RECORD0_BYTES || length > MAX_RECORD0_BYTES) throw CryptoFailure(DAMAGED_FILE)
        val sealed0 = ByteArray(length)
        if (input.readFully(sealed0) != length) throw CryptoFailure(DAMAGED_FILE)
        // Es el primer registro que se autentica: si no abre, la clave es otra (no es para esta identidad) o algo está tocado.
        val plain0 = Nucleo.llamar(OPENING_FILE) { NucleoPk.contactoNombre(id, sealed0) }
        val senderEd: ByteArray?
        val name: String
        try {
            // Ya comprobado: la marca, la clave de quien firma y que el nombre es UTF-8.
            val nameAt = if (plain0[0] == FLAG_SIGNED) 1 + ED_PUBLIC_BYTES else 1
            senderEd = if (nameAt > 1) plain0.copyOfRange(1, nameAt) else null
            name = plain0.decodeToString(nameAt).let { if (rawName) it else safeFileName(it) }
        } finally {
            plain0.fill(0)
        }

        val finalSize = TAG_BYTES + if (senderEd != null) SIG_BYTES else 0
        val window = ByteArray(RECORD_BYTES + finalSize)
        try {
            var have = input.readFully(window)
            // Con tantos bytes por delante, los primeros 64 KiB + 16 son un registro de datos completo.
            while (have == window.size) {
                writeData(id, window, RECORD_BYTES, output)
                System.arraycopy(window, RECORD_BYTES, window, 0, finalSize)
                have = finalSize + input.readFully(window, len = RECORD_BYTES, off = finalSize)
            }
            // Se acabó el flujo: los últimos `finalSize` bytes son el final y lo anterior, a lo sumo un registro de datos corto.
            if (have < finalSize) throw CryptoFailure(DAMAGED_FILE)
            val dataLength = have - finalSize
            if (dataLength > 0) writeData(id, window, dataLength, output)
            val final = window.copyOfRange(dataLength, have)
            Nucleo.llamar(OPENING_FILE) { NucleoPk.contactoCerrar(id, 0, final) }
            output.flush()
            OpenedFile(name, senderEd)
        } finally {
            window.fill(0)
        }
    }
}

/**
 * Lo que dicen los 5 primeros bytes de [head] (el principio de un archivo): [PkKind.FILE_MESSAGE] para un archivo
 * cifrado para un contacto, [PkKind.FILE_SIGNATURE] para un `.sgsig`, y `null` para cualquier otra cosa, con menos de 5
 * bytes, o con otra versión o suite. Nunca lanza. Lo que viene después de los 5 bytes no se mira.
 */
fun pkKindOfFile(head: ByteArray): PkKind? =
    listOf(PkKind.FILE_MESSAGE, PkKind.FILE_SIGNATURE).firstOrNull { kind ->
        try {
            parsePkHeader(head, kind)
            true
        } catch (e: CryptoFailure) {
            false
        }
    }

/** Abre el registro de datos que hay en los primeros [length] bytes de [window], en su sitio, y lo escribe. */
private fun writeData(id: Long, window: ByteArray, length: Int, output: OutputStream) {
    val plain = Nucleo.llamar(OPENING_FILE) { NucleoFormatos.flujoLote(id, window, length, length < RECORD_BYTES, window) }
    output.write(window, 0, plain)
}
