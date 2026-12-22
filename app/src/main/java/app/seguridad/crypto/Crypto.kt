// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.crypto

import app.seguridad.nucleo.Nucleo
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64

/**
 * What the header of the texts and files this app writes and reads says of their format: the header magic and the HKDF
 * label prefix. Only [SEGURIDAD], the names of when the app was called «Seguridad»: since 1.3.1 no other is read
 * (owner's decision, 1-11-2026), so any other magic is [NOT_COMPATIBLE]. The text prefix is [TEXT_PREFIX] and the file
 * extension [ENCRYPTED_EXTENSION], each defined once (F8).
 */
enum class Dialect(val magic: ByteArray, val labelPrefix: String) {
    SEGURIDAD(byteArrayOf('S'.code.toByte(), 'G'.code.toByte()), "seguridad"),
    ;

    companion object {
        fun ofMagic(magic: ByteArray): Dialect? = entries.firstOrNull { it.magic.contentEquals(magic) }
    }
}

/**
 * The authenticated ciphers Clavero reads, all of them for ever; [id] is what the header stores. For new things only
 * [app.seguridad.tools.cipher.OFFERED_CIPHERS] are offered.
 */
enum class Aead(val id: Byte, val label: String, val detail: String) {
    AES_256_GCM(1, "AES-256", "AES-256-GCM: el estándar mundial; muchos móviles lo aceleran por hardware"),
    CHACHA20_POLY1305(2, "ChaCha20", "ChaCha20-Poly1305: el moderno de TLS 1.3 y WireGuard"),
    TWOFISH_256_GCM(3, "Twofish-256", "Twofish-256-GCM: finalista de AES, de Bruce Schneier"),
    SERPENT_256_GCM(4, "Serpent-256", "Serpent-256-GCM: finalista de AES, con el mayor margen de seguridad"),
    CAMELLIA_256_GCM(5, "Camellia-256", "Camellia-256-GCM: estándar ISO y del gobierno japonés"),
    CASCADE(6, "Cascada", "AES-256 → Twofish-256 → Serpent-256: tres cifrados seguidos, cada uno con su propia clave, derivada de la tuya"),
    ;

    companion object {
        fun of(id: Byte): Aead = entries.firstOrNull { it.id == id } ?: throw CryptoFailure("Algoritmo desconocido")
    }
}

/** Argon2id cost; stored with every ciphertext so it can be raised later without breaking old ones. */
data class KdfParams(val memoryKiB: Int = DEFAULT_KDF_MEMORY_KIB, val iterations: Int = 3, val parallelism: Int = 1) {
    /**
     * Refuses absurd values from a crafted header (memory bombs) and costs that plainly cannot fit this phone.
     * [heapKiB] is what this phone lets the app use ([appHeapKiB]).
     */
    fun checkSane(heapKiB: Long = appHeapKiB()) {
        // Hard bounds, the same on every phone: no header may ask for more than MAX_KDF_MEMORY_KIB (128 MiB),
        // 10 passes or 4 lanes, however big the heap is.
        val outOfBounds = memoryKiB !in 8 * parallelism..MAX_KDF_MEMORY_KIB || iterations !in 1..10 || parallelism !in 1..4
        // Above the default, refuse only what cannot fit. The bound comes from Bouncy Castle's Argon2, which until 3.0
        // took memoryKiB of the heap (plus about 3 % of object overhead) while the app needs room for itself, so a
        // quarter of the heap stays free; the core's memory is native, and the bound is kept ([appHeapKiB]). «Alto»
        // (128 MiB) then opens on any phone with at least 171 MiB per app, also on one that does not offer it for new
        // data (see KdfProfile.availableOn); a 128 MiB phone could never run it, so it is refused before any work.
        // Inside this bound running out of memory is still possible and [argon2id] turns it into a CryptoFailure.
        // The default is always accepted, or a phone with a small heap could not open its own data.
        val cannotFit = memoryKiB > DEFAULT_KDF_MEMORY_KIB && memoryKiB > heapKiB * 3 / 4
        // 2.0, task 10, phase C, ronda 2 (n-1): two answers. Out of bounds first (a header no Clavero writes): the
        // parameters are not valid. Within bounds but more than this phone can give: it has no memory for them.
        if (outOfBounds) throw CryptoFailure(KDF_PARAMS_INVALID)
        if (cannotFit) throw CryptoFailure(KDF_OUT_OF_MEMORY)
    }
}

/**
 * What this phone lets the app use on the Java heap, in KiB. Bouncy Castle's Argon2 allocated its memory there until
 * 3.0; the core's takes native memory, but [KdfParams.checkSane] and the core (task 1.5) still bound the cost by it, so
 * what opens and what is refused stays the same.
 */
fun appHeapKiB(): Long = Runtime.getRuntime().maxMemory() / 1024

/**
 * What [KdfParams.checkSane] throws for a header that asks for Argon2id parameters out of bounds (2.0, task 10, phase C:
 * a constant, with the same value it always had; ronda 2: more memory than this phone can give is [KDF_OUT_OF_MEMORY]).
 */
const val KDF_PARAMS_INVALID = "Parámetros de cifrado no válidos"

/**
 * Shown when Argon2id runs out of memory instead of crashing the app, for a cost above the default (branch review, row
 * 38: «Alto», or a header with between 64 and 128 MiB; [KdfParams.checkSane]'s «cannot fit» is always above it). With the
 * default or less it is [KDF_NO_MEMORY_NOW]. No «close other apps»: decided by the Abogado Digital (§4.1 of
 * abogado-parte-1-textos.md). The text also comes from a cap of the app itself (three quarters of the heap), which closing
 * other apps does not change, and nothing measured says it helps with the native memory Argon2id takes since 3.0.
 */
const val KDF_OUT_OF_MEMORY =
    "No hay memoria suficiente para este coste de Argon2id, más alto que «Estándar». Cierra Clavero del todo, vuelve a " +
        "abrirlo e inténtalo otra vez; si sigue igual, este móvil no puede con ese coste."

/** Branch review, row 38: what running out of memory for the cost [p] says: a higher cost only when [p] is above the default. */
fun kdfOutOfMemoryText(p: KdfParams): String = if (p.memoryKiB > DEFAULT_KDF_MEMORY_KIB) KDF_OUT_OF_MEMORY else KDF_NO_MEMORY_NOW

/** Branch review, row 38: running out of memory for an Argon2id cost of the default or less: no higher cost to blame. */
const val KDF_NO_MEMORY_NOW = "Ahora no hay memoria suficiente para esta operación. Cierra Clavero del todo, vuelve a abrirlo e inténtalo otra vez."

/**
 * CIFRADO-1 (audit 1.3.0): a new password with a lone surrogate (half of an emoji, only possible when pasted from
 * another app) is not text, so nothing new is protected with it ([PasswordUse.NEW]). Data made earlier under one still
 * opens ([PasswordUse.EXISTING]): Seguridad 1.0.x and 1.1.x (Bouncy Castle 1.80) derived a key for some of them.
 */
const val PASSWORD_NOT_TEXT = "La contraseña tiene un carácter que no es texto válido: escríbela de nuevo."

/**
 * What a password is for, which decides how one that is not valid UTF-16 is encoded (review F5, M1). Valid text is
 * encoded the same way in both cases, byte for byte as every version of the app did.
 */
enum class PasswordUse {
    /**
     * It protects something new: a new vault, a new master password, a new text or file. A lone surrogate is refused
     * with [PASSWORD_NOT_TEXT], as Bouncy Castle 1.82 and later do.
     */
    NEW,

    /**
     * It opens something made earlier (unlocking the vault, importing a copy, decrypting an `SG1:` text or a `.sgenc`
     * file), or wraps it again under the same password it already had. Encoded exactly as Bouncy
     * Castle 1.80 did (Seguridad 1.0.x and 1.1.x): a high surrogate takes **whatever unit follows** as its pair,
     * `(((hi and 0x3FF) shl 10) or (next and 0x3FF)) + 0x10000` in 4 bytes, even when that unit is not a low surrogate
     * (from 1.2.0, Bouncy Castle 1.86 refused those, so no other key can exist for them). A lone low surrogate and a high
     * one at the end are refused, as every version did.
     */
    EXISTING,
}

/**
 * How [utf8Of] treats a password that is not valid UTF-16. Task 1.8 of 3.0: the «?» of Have I Been Pwned is now encoded
 * by the core (`sha1HexChars`, `Uso::Reemplazando` in `nucleo/src/prim/contrasena.rs`), so only these two are left here.
 */
private enum class LoneSurrogates { REFUSE, BC_1_80 }

/**
 * CIFRADO-1 (audit 1.3.0): [chars] in UTF-8, in a new array of exactly that size that the caller wipes. For valid text it
 * is byte for byte what Bouncy Castle's `PasswordConverter.UTF8` gives (1.80 and 1.86: `PKCS5PasswordToUTF8Bytes`), and
 * so every Argon2id key stays the same; but it leaves no copy behind (Bouncy Castle encodes through a buffer of its own
 * and a `ByteArrayOutputStream`, and wipes neither). What is not valid UTF-16 follows [malformed]; a refusal throws
 * [CryptoFailure] ([PASSWORD_NOT_TEXT]) in the measuring pass, before anything is allocated. Plain arithmetic: no
 * `String`, no `CharsetEncoder` (whose buffers are not ours to wipe).
 */
private fun utf8Of(chars: CharArray, malformed: LoneSurrogates): ByteArray {
    // A pair: a high surrogate and a low one; with BC_1_80, a high surrogate and any unit after it.
    fun pairAt(i: Int) = chars[i].isHighSurrogate() && i + 1 < chars.size &&
        (chars[i + 1].isLowSurrogate() || malformed == LoneSurrogates.BC_1_80)
    var size = 0
    var i = 0
    while (i < chars.size) {
        val c = chars[i].code
        size += when {
            c < 0x80 -> 1
            c < 0x800 -> 2
            pairAt(i) -> 4.also { i++ }
            chars[i].isSurrogate() -> throw CryptoFailure(PASSWORD_NOT_TEXT)
            else -> 3
        }
        i++
    }
    val out = ByteArray(size)
    var o = 0
    i = 0
    while (i < chars.size) {
        val c = chars[i].code
        when {
            c < 0x80 -> out[o++] = c.toByte()
            c < 0x800 -> {
                out[o++] = (0xC0 or (c shr 6)).toByte()
                out[o++] = (0x80 or (c and 0x3F)).toByte()
            }
            pairAt(i) -> {
                // For a real pair this is Character.toCodePoint; for BC_1_80 it is Bouncy Castle 1.80's arithmetic.
                val cp = (((c and 0x3FF) shl 10) or (chars[i + 1].code and 0x3FF)) + 0x10000
                out[o++] = (0xF0 or (cp shr 18)).toByte()
                out[o++] = (0x80 or ((cp shr 12) and 0x3F)).toByte()
                out[o++] = (0x80 or ((cp shr 6) and 0x3F)).toByte()
                out[o++] = (0x80 or (cp and 0x3F)).toByte()
                i++
            }
            else -> {
                out[o++] = (0xE0 or (c shr 12)).toByte()
                out[o++] = (0x80 or ((c shr 6) and 0x3F)).toByte()
                out[o++] = (0x80 or (c and 0x3F)).toByte()
            }
        }
        i++
    }
    return out
}

/**
 * [chars] in UTF-8 as Argon2id hashes it for [use] ([utf8Of], [PasswordUse]); [CryptoFailure] if it is refused. The caller
 * wipes it. Task 1.8 of 3.0: [argon2id] no longer uses it (the core encodes the password itself, byte for byte the same,
 * ContrasenaDiferencialTest); only «Importar de otra app» does (`imports/ImportKdf.kt`), until part 5.
 */
internal fun passwordUtf8(chars: CharArray, use: PasswordUse): ByteArray =
    utf8Of(chars, if (use == PasswordUse.NEW) LoneSurrogates.REFUSE else LoneSurrogates.BC_1_80)

/**
 * What to say when protecting something with a new password failed: the [CryptoFailure] texts meant for that
 * ([PASSWORD_NOT_TEXT], [KDF_OUT_OF_MEMORY], [KDF_NO_MEMORY_NOW]), or [fallback] for anything else (never a raw
 * exception). Review F5, M2.
 */
fun newPasswordFailureMessage(e: Throwable, fallback: String): String =
    (e as? CryptoFailure)?.message?.takeIf { it == PASSWORD_NOT_TEXT || it == KDF_OUT_OF_MEMORY || it == KDF_NO_MEMORY_NOW } ?: fallback

/** Wrong password, damaged or tampered data: deliberately one message, so it leaks nothing about which. */
class CryptoFailure(message: String = "Contraseña incorrecta o datos dañados") : Exception(message)

const val KEY_BYTES = 32
/** Argon2id memory used for new ciphertexts and vaults: 64 MiB. */
const val DEFAULT_KDF_MEMORY_KIB = 64 * 1024
/** Highest Argon2id memory a header may ask for: 2× the default (checked against the heap as when Bouncy Castle took it from there). */
const val MAX_KDF_MEMORY_KIB = 128 * 1024
const val SALT_BYTES = 16
const val NONCE_BYTES = 12
const val TAG_BYTES = 16

val secureRandom: SecureRandom by lazy { SecureRandom() }

fun randomBytes(n: Int, random: SecureRandom = secureRandom): ByteArray = ByteArray(n).also(random::nextBytes)

/**
 * Argon2id (RFC 9106, version 0x13) of [password] in UTF-8, encoded for [use] ([PasswordUse]: what protects something new
 * and what opens something made earlier differ only for a password that is not valid text); the caller wipes the result
 * when done. Throws [CryptoFailure] ([kdfOutOfMemoryText]) when the phone has no memory for [p]'s cost, so opening «Alto»
 * data on a small phone fails with a clear message rather than crashing the app, and ([PASSWORD_NOT_TEXT]) for a
 * password [use] refuses. [use] has no default on purpose (review F5, m1): a new path that opens data must say
 * [PasswordUse.EXISTING], or 1.0.x/1.1.x data would stop opening without any test noticing.
 *
 * 3.0, task 1.8: the Rust core derives it (`nucleo/src/prim/kdf.rs`), in one native call: the password's UTF-8 is made,
 * used and wiped there (`Zeroizing`), and its memory is the core's, not the Java heap. The checks stay here first, with
 * the same texts in the same order; the core checks the cost against the heap once more (task 1.5). The caller still
 * takes [KdfLock] first (AD-07); the core's own guard only waits.
 */
fun argon2id(password: CharArray, salt: ByteArray, p: KdfParams, length: Int = KEY_BYTES, use: PasswordUse): ByteArray {
    // Keep this public entry point safe too: callers must not be able to bypass header validation.
    require(salt.size == SALT_BYTES) { "Argon2id salt must be 16 bytes" }
    require(length in 4..1024) { "Argon2id output length is out of bounds" }
    p.checkSane()
    return Nucleo.argon2id(password, use, salt, p, appHeapKiB(), length)
}

/** Raw Argon2id with secret and associated data, only for the RFC 9106 test vector (the core's, task 1.8). */
internal fun argon2idRaw(password: ByteArray, salt: ByteArray, secret: ByteArray, ad: ByteArray, p: KdfParams, length: Int): ByteArray =
    Nucleo.argon2idCrudo(password, salt, secret, ad, p, length)

private val CASCADE_LAYERS = listOf(Aead.AES_256_GCM, Aead.TWOFISH_256_GCM, Aead.SERPENT_256_GCM)

/** Bytes each encryption adds: one tag, or one per layer for the cascade. */
val Aead.overhead: Int get() = if (this == Aead.CASCADE) CASCADE_LAYERS.size * TAG_BYTES else TAG_BYTES

/**
 * One-shot AEAD: returns ciphertext ‖ tag, or the plaintext; throws [CryptoFailure] on a bad tag.
 * [dialect] only matters for [Aead.CASCADE], whose layer keys are derived with the dialect's labels («seguridad-cascade-…»,
 * HKDF-SHA256 without salt).
 *
 * 3.0, task 1.8: the Rust core runs every algorithm and the cascade (`nucleo/src/prim/aead.rs`, RustCrypto), byte for
 * byte what javax and Bouncy Castle gave (AeadDiferencialTest, CryptoDiferencialTest). CRY-A03 holds there: the core's
 * copy of [key], its ciphers' key schedules and the cascade's layer keys are zeroized when the call ends, and a bad tag
 * leaves no plaintext (`aead.rs`, `etiqueta_mala_no_da_texto` and `tras_un_fallo_no_queda_texto_en_claro`). [key] is
 * not touched: it is the caller's to wipe, as it was. A key or a nonce of the wrong length is [CryptoFailure] too: every
 * caller gives 32 and 12 bytes (AD-16, CryptoInventarioTest). The core only has the
 * labels of [Dialect.SEGURIDAD]: any other [dialect] fails closed, before the core is called (R8-11).
 */
fun aead(
    alg: Aead,
    encrypt: Boolean,
    key: ByteArray,
    nonce: ByteArray,
    aad: ByteArray,
    input: ByteArray,
    dialect: Dialect = Dialect.SEGURIDAD,
): ByteArray {
    check(dialect == Dialect.SEGURIDAD) { "The core only has the labels of Dialect.SEGURIDAD" }
    return Nucleo.aead(alg.id.toInt(), encrypt, key, nonce, aad, input)
}

/** What unlocks a ciphertext: a password (stretched with Argon2id) or a random 256-bit key used as is. */
sealed interface Secret {
    class Password(val chars: CharArray) : Secret
    class RawKey(val bytes: ByteArray) : Secret {
        init {
            require(bytes.size == KEY_BYTES)
        }
    }
}

/** A fresh random AES-256 key, as 64 hex characters in groups of 4 for writing down. */
fun newRawKeyHex(random: SecureRandom = secureRandom): String =
    hex(randomBytes(KEY_BYTES, random)).lowercase().chunked(4).joinToString(" ")

/** Whether [text] is a 64-hex-character key (same rules as [parseRawKey]) without building the key itself. */
fun isRawKeyText(text: String): Boolean {
    var digits = 0
    for (c in text) {
        when {
            c.isWhitespace() || c == '-' || c == ':' -> Unit
            c.lowercaseChar() in "0123456789abcdef" -> digits++
            else -> return false
        }
    }
    return digits == KEY_BYTES * 2
}

/** Parses a 64-hex-character key, ignoring spaces, dashes and case; null if it is not one. */
fun parseRawKey(text: String): ByteArray? {
    val clean = text.filter { !it.isWhitespace() && it != '-' && it != ':' }
    if (clean.length != KEY_BYTES * 2 || clean.any { it.lowercaseChar() !in "0123456789abcdef" }) return null
    return ByteArray(KEY_BYTES) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

/**
 * The encryption key for [secret]; for a raw key, a copy (the caller wipes it). A password is encoded for [use]: [PasswordUse.NEW]
 * when encrypting, [PasswordUse.EXISTING] when decrypting (review F5, M1); no default, as in [argon2id].
 */
internal fun keyForHeader(secret: Secret, header: Header, use: PasswordUse): ByteArray = when (secret) {
    is Secret.Password -> {
        if (header.kdfId != Header.KDF_ARGON2ID) throw CryptoFailure("Esto se cifró con una clave, no con una contraseña")
        argon2id(secret.chars, header.salt, header.kdf, use = use)
    }
    is Secret.RawKey -> when (header.kdfId) {
        // A fresh key per message from the random salt, so one raw key can protect any number of texts and files.
        Header.KDF_RAW_KEY_HKDF -> rawKeyHkdf(secret.bytes, header.salt, header.dialect)
        else -> throw CryptoFailure("Esto se cifró con una contraseña, no con una clave")
    }
}

/** The key of one text or file under a raw key: HKDF-SHA256 with the header's [salt] and «<labelPrefix>-raw-key» (the core's, task 1.8). */
internal fun rawKeyHkdf(key: ByteArray, salt: ByteArray, dialect: Dialect): ByteArray =
    Nucleo.hkdfSha256(key, salt, "${dialect.labelPrefix}-raw-key".toByteArray(), KEY_BYTES)

/** Whether [kdfId] means a raw key rather than a password. */
internal fun isRawKdf(kdfId: Byte) = kdfId == Header.KDF_RAW_KEY_HKDF

/** Header shared by texts and files; the whole of it is authenticated as associated data. */
internal data class Header(
    val kind: Byte,
    val alg: Aead,
    val kdf: KdfParams,
    /** [KDF_ARGON2ID] for passwords, [KDF_RAW_KEY_HKDF] for a raw key; then [kdf] is unused and stored as zeros. */
    val kdfId: Byte,
    val salt: ByteArray,
    /** Full 12-byte nonce for texts, 7-byte STREAM prefix for files. */
    val nonce: ByteArray,
    /** Which magic the header carries; it also picks the HKDF labels. */
    val dialect: Dialect,
) {
    fun bytes(): ByteArray = ByteBuffer.allocate(SIZE_BEFORE_NONCE + nonce.size).apply {
        put(dialect.magic); put(VERSION); put(kind); put(alg.id); put(kdfId)
        if (kdfId == KDF_ARGON2ID) {
            putInt(kdf.memoryKiB); put(kdf.iterations.toByte()); put(kdf.parallelism.toByte())
        } else {
            putInt(0); put(0); put(0)
        }
        put(salt); put(nonce)
    }.array()

    companion object {
        const val VERSION: Byte = 1
        const val KDF_ARGON2ID: Byte = 1
        // 2 was a raw key used as it is, without HKDF: only CriptoPanel 1.9.0 wrote it, never under this app's magic
        // (newHeader has written KDF_RAW_KEY_HKDF from the start). Refused since 1.3.1; never to be reused.
        /** Raw key, expanded with HKDF-SHA256 and the header's random salt. */
        const val KDF_RAW_KEY_HKDF: Byte = 3
        const val KIND_TEXT: Byte = 1
        const val KIND_FILE: Byte = 2
        const val SIZE_BEFORE_NONCE = 2 + 1 + 1 + 1 + 1 + 4 + 1 + 1 + SALT_BYTES

        fun nonceSize(kind: Byte) = if (kind == KIND_FILE) STREAM_PREFIX_BYTES else NONCE_BYTES

        /** Parses and validates; [expectedKind] guards against feeding a file header to the text decoder and vice versa. */
        fun parse(buf: ByteBuffer, expectedKind: Byte, heapKiB: Long = appHeapKiB()): Header {
            if (buf.remaining() < SIZE_BEFORE_NONCE) throw CryptoFailure(NOT_COMPATIBLE)
            val magic = ByteArray(2).also { buf.get(it) }
            val dialect = Dialect.ofMagic(magic) ?: throw CryptoFailure(NOT_COMPATIBLE)
            if (buf.get() != VERSION) throw CryptoFailure("Versión de formato no compatible")
            val kind = buf.get()
            if (kind != expectedKind) throw CryptoFailure(if (kind == KIND_FILE) "Esto es un archivo cifrado" else "Esto es un texto cifrado")
            val alg = Aead.of(buf.get())
            val kdfId = buf.get()
            if (kdfId != KDF_ARGON2ID && !isRawKdf(kdfId)) throw CryptoFailure("Derivación de clave desconocida")
            val kdf = KdfParams(buf.int, buf.get().toInt() and 0xFF, buf.get().toInt() and 0xFF)
            if (kdfId == KDF_ARGON2ID) kdf.checkSane(heapKiB)
            val salt = ByteArray(SALT_BYTES).also { buf.get(it) }
            if (buf.remaining() < nonceSize(kind)) throw CryptoFailure()
            val nonce = ByteArray(nonceSize(kind)).also { buf.get(it) }
            return Header(kind, alg, kdf, kdfId, salt, nonce, dialect)
        }
    }
}

/** Prefix of the texts this app writes and reads ([Dialect.SEGURIDAD]): the one definition, for writing and reading. */
const val TEXT_PREFIX = "SG1:"

/** A header without this app's magic ([Dialect.SEGURIDAD]). */
internal const val NOT_COMPATIBLE = "No es un dato cifrado compatible"

/** Largest .txt imported into the text decrypter (a ciphertext is a few KB). */
const val MAX_TEXT_FILE_BYTES = 1024 * 1024

/** The first "SG1:" ciphertext inside a text file, which may also hold other lines; null if there is none. */
fun extractToken(text: String): String? {
    val start = text.indexOf(TEXT_PREFIX)
    return if (start < 0) null else extractPrefixedToken(text, TEXT_PREFIX, start)
}

/**
 * The token that starts with [prefix] at [start] (its first appearance) inside [text], which may be a chat message or a
 * file with other lines; null if nothing follows the prefix. Only for the "SG1:" texts, through [extractToken]: the
 * public-key formats ("SGM1:", "SGS1:", "SGK1:") have their own reader (`pk/Message.kt`, `pk/Received.kt`), which tries
 * every way of joining the pieces because a word after the token can look like Base64url too.
 * The token is Base64url: on its own line it ends at the first other character (a space, a full stop…), and chat apps
 * and editors that wrap it are handled by joining the following lines as long as they are nothing but Base64url.
 */
private fun extractPrefixedToken(text: String, prefix: String, start: Int): String? {
    fun isB64(c: Char) = c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '-' || c == '_'
    val lines = text.substring(start + prefix.length).lines()
    // On its own line the token ends at the first other character (a space, a full stop…).
    val body = StringBuilder(lines.first().trimStart().takeWhile(::isB64))
    // Chat apps and editors may wrap it: a following line continues it only if it is nothing but Base64url,
    // so a note written after it ("Guardado el lunes") is never glued on.
    if (body.length == lines.first().trim().length) {
        for (line in lines.drop(1)) {
            val t = line.trim()
            if (t.isEmpty() || !t.all(::isB64)) break
            body.append(t)
        }
    }
    return if (body.isEmpty()) null else prefix + body
}

internal fun newHeader(kind: Byte, alg: Aead, secret: Secret, kdf: KdfParams, random: SecureRandom): Header {
    val raw = secret is Secret.RawKey
    return Header(
        kind = kind,
        alg = alg,
        kdf = kdf,
        kdfId = if (raw) Header.KDF_RAW_KEY_HKDF else Header.KDF_ARGON2ID,
        salt = randomBytes(SALT_BYTES, random),
        nonce = randomBytes(Header.nonceSize(kind), random),
        dialect = Dialect.SEGURIDAD,
    )
}

/** Encrypts [plain] into "SG1:" + URL-safe Base64 of header ‖ ciphertext ‖ tag. */
fun encryptText(plain: String, password: CharArray, alg: Aead = Aead.AES_256_GCM, kdf: KdfParams = KdfParams(), random: SecureRandom = secureRandom): String =
    encryptText(plain, Secret.Password(password), alg, kdf, random)

fun encryptText(plain: String, secret: Secret, alg: Aead = Aead.AES_256_GCM, kdf: KdfParams = KdfParams(), random: SecureRandom = secureRandom): String {
    val header = newHeader(Header.KIND_TEXT, alg, secret, kdf, random)
    val aad = header.bytes()
    val key = keyForHeader(secret, header, PasswordUse.NEW)
    var plainBytes: ByteArray? = null // Made inside: without memory for it, the key is wiped too (CS-5).
    try {
        val bytes = plain.toByteArray(Charsets.UTF_8).also { plainBytes = it }
        val sealed = aead(alg, true, key, header.nonce, aad, bytes, header.dialect)
        return TEXT_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(aad + sealed)
    } finally {
        key.fill(0)
        plainBytes?.fill(0)
    }
}

/** Decrypts a "SG1:" text; spaces and line breaks added by chat apps are ignored. */
fun decryptText(token: String, password: CharArray): String = decryptText(token, Secret.Password(password))

/** How a "SG1:" text was encrypted, read from its header without any secret; null if it is not one. */
fun inspectText(token: String): Pair<Aead, Boolean>? = try {
    val clean = token.trim().filterNot { it.isWhitespace() }
    if (!clean.startsWith(TEXT_PREFIX)) {
        null
    } else {
        val raw = Base64.getUrlDecoder().decode(clean.removePrefix(TEXT_PREFIX))
        val h = Header.parse(ByteBuffer.wrap(raw), Header.KIND_TEXT)
        h.alg to isRawKdf(h.kdfId)
    }
} catch (e: Exception) {
    null
}

/** [heapKiB] is only for tests: what the reading phone lets the app use. */
fun decryptText(token: String, secret: Secret, heapKiB: Long = appHeapKiB()): String {
    val clean = token.trim().filterNot { it.isWhitespace() }
    if (!clean.startsWith(TEXT_PREFIX)) throw CryptoFailure("El texto cifrado debe empezar por $TEXT_PREFIX")
    val raw = try {
        Base64.getUrlDecoder().decode(clean.removePrefix(TEXT_PREFIX))
    } catch (e: IllegalArgumentException) {
        throw CryptoFailure("El texto cifrado está incompleto o dañado")
    }
    val buf = ByteBuffer.wrap(raw)
    // Header.parse refuses any magic but this app's (NOT_COMPATIBLE), also behind this app's prefix.
    val header = Header.parse(buf, Header.KIND_TEXT, heapKiB)
    val aad = raw.copyOfRange(0, raw.size - buf.remaining())
    val sealed = raw.copyOfRange(aad.size, raw.size)
    if (sealed.size < header.alg.overhead) throw CryptoFailure()
    val key = keyForHeader(secret, header, PasswordUse.EXISTING)
    try {
        val plain = aead(header.alg, false, key, header.nonce, aad, sealed, header.dialect)
        try {
            return plain.toString(Charsets.UTF_8)
        } finally {
            plain.fill(0)
        }
    } finally {
        key.fill(0)
    }
}
