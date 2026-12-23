// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.crypto

import app.seguridad.core.EMOJI_SELECTOR
import app.seguridad.core.VISIBLE_PREPENDED_MARKS
import app.seguridad.core.ZERO_WIDTH_JOINER
import app.seguridad.core.canJoin
import app.seguridad.core.drawsNothing
import app.seguridad.core.emojiSelectorShows
import app.seguridad.crypto.pk.isForbiddenNameCodePoint
import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoFormatos
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.nio.ByteBuffer
import java.security.SecureRandom

const val STREAM_PREFIX_BYTES = 7
const val CHUNK_BYTES = 64 * 1024
/**
 * How many records of [CHUNK_BYTES] go to the core in one call; at most 16. One, as 2.1.2: more are not faster, and what is
 * written before a failure, and which one comes out of two, are then not those of 2.1.2. Raising it needs a ruling of the
 * director (R23-1); `FlujoDiferencialTest.unoDosYTresFallos` fails if it is raised.
 */
internal const val REGISTROS_POR_LLAMADA = 1
private const val PLAIN_BATCH = REGISTROS_POR_LLAMADA * CHUNK_BYTES
/** Extension of the files this app writes and reads ([Dialect.SEGURIDAD]). */
const val ENCRYPTED_EXTENSION = ".sgenc"
/** The most the sealed file name may measure, in UTF-8 bytes ([safeFileName] keeps it far below: [MAX_SAVED_NAME_BYTES]). Shared with the public-key files (`pk/FileMessage.kt`). */
internal const val MAX_FILE_NAME_BYTES = 1024

/** STREAM nonce: prefix (7) ‖ counter (4, big-endian) ‖ last-record flag (1). */
internal fun streamNonce(prefix: ByteArray, counter: Int, last: Boolean): ByteArray =
    ByteBuffer.allocate(NONCE_BYTES).put(prefix).putInt(counter).put(if (last) 1 else 0).array()

/** Reads until [len] bytes are in [buf] (from [off]) or the stream ends; returns how many arrived. */
internal fun InputStream.readFully(buf: ByteArray, len: Int = buf.size, off: Int = 0): Int {
    var n = 0
    while (n < len) {
        val r = read(buf, off + n, len - n)
        if (r < 0) break
        n += r
    }
    return n
}

/**
 * Encrypts [input] to [output] in 64 KiB records (STREAM construction, as in age or Tink):
 * header, then the original file [name] as record 0, then the data; the last record is flagged, so truncation,
 * reordering and any changed bit are all detected. Memory use stays constant whatever the file size.
 *
 * 3.0, task 2.5: the Rust core does it (`nucleo/src/formato/flujo.rs`), with the key expanded once and [REGISTROS_POR_LLAMADA]
 * records per call: the same bytes. A password derives with an Argon2id, so it takes [KdfLock] (ruling R40): one large
 * derivation at a time in the app, also against an unlock of the vault or a check of a copy. Only the derivation holds the
 * lock, never the encryption of the stream, so an unlock never waits for a whole file; a raw key (HKDF, no memory) does not
 * wait. Off the main thread, and never with [KdfLock] already held: it is not reentrant.
 *
 * If anything fails (a stream, or a cancellation it throws), its own exception comes out, and [output] has the whole batches
 * before it, as in 2.1.2: the caller deletes it, as it always did (R18-2).
 */
fun encryptStream(
    input: InputStream,
    output: OutputStream,
    name: String,
    password: CharArray,
    alg: Aead = Aead.AES_256_GCM,
    kdf: KdfParams = KdfParams(),
    random: SecureRandom = secureRandom,
) = encryptStream(input, output, name, Secret.Password(password), alg, kdf, random)

fun encryptStream(
    input: InputStream,
    output: OutputStream,
    name: String,
    secret: Secret,
    alg: Aead = Aead.AES_256_GCM,
    kdf: KdfParams = KdfParams(),
    random: SecureRandom = secureRandom,
) {
    val header = newHeader(Header.KIND_FILE, alg, secret, kdf, random)
    val aad = header.bytes()
    val context = Nucleo.Contexto.Formato({ kdf }, ::fileFailure)
    Nucleo.conManejador(
        crear = {
            if (secret is Secret.Password)
                KdfLock.deriveBlocking { Nucleo.llamar(context) { NucleoFormatos.flujoNuevoCifrar(aad, secret.tipo, secret.contrasena, secret.clave, appHeapKiB()) } }
            else
                Nucleo.llamar(context) { NucleoFormatos.flujoNuevoCifrar(aad, secret.tipo, secret.contrasena, secret.clave, appHeapKiB()) }
        },
        soltar = { NucleoFormatos.flujoSoltar(it) },
    ) { id ->
        output.write(aad)
        // safeFileName keeps it within MAX_SAVED_NAME_BYTES (255); a longer one would be a bug, never cut (it could split a
        // UTF-8 character).
        val nameBytes = safeFileName(name).toByteArray(Charsets.UTF_8)
        if (nameBytes.size > MAX_FILE_NAME_BYTES) throw CryptoFailure("No se ha podido cifrar el archivo")
        val sealedName = Nucleo.llamar(context) { NucleoFormatos.flujoNombre(id, nameBytes) }
        output.write(ByteBuffer.allocate(2).putShort(sealedName.size.toShort()).array())
        output.write(sealedName)
        // Two batches, sealed where they were read, and reused: wiped whatever ends the work (CS-4).
        var current = ByteArray(REGISTROS_POR_LLAMADA * (CHUNK_BYTES + alg.overhead))
        var next = ByteArray(current.size)
        try {
            var n = input.readFully(current, PLAIN_BATCH)
            while (true) {
                // The first record of the next batch, before this one is written: it says whether this is the last, and a
                // failure to read it leaves written what 2.1.2 left (R23-1).
                val ahead = if (n == PLAIN_BATCH) input.readFully(next, CHUNK_BYTES) else 0
                val last = ahead == 0
                val sealed = Nucleo.llamar(context) { NucleoFormatos.flujoLote(id, current, n, last, current) }
                output.write(current, 0, sealed)
                if (last) break
                current = next.also { next = current }
                n = if (ahead == CHUNK_BYTES) CHUNK_BYTES + input.readFully(current, PLAIN_BATCH - CHUNK_BYTES, off = CHUNK_BYTES) else ahead
            }
            output.flush()
        } finally {
            current.fill(0)
            next.fill(0)
        }
    }
}

/** What each code of a file that is not encrypted or does not open says; null for those that say the same everywhere ([Nucleo.traducir]). */
private fun fileFailure(code: Codigo): String? = when (code) {
    Codigo.FORMATO_OTRO_TIPO -> IS_A_TEXT // Any other kind.
    Codigo.DEMASIADO_GRANDE -> "Archivo demasiado grande" // The counter ran out: a nonce is never reused.
    else -> headerFailure(code)
}

/**
 * Decrypts what [encryptStream] wrote; returns the original file name. Throws [CryptoFailure] on any problem.
 *
 * 2.1.2 (design §6, discarded): no cap on the size of what is written. A cap would refuse large files that are fine
 * today; the output goes to a file the user chose or to a temporary copy, and a full disk is already said as such.
 *
 * 3.0, task 2.5: in the core and in batches, as [encryptStream]: nothing of a batch is written until all its records
 * authenticate, and the caller deletes what the ones before left if a later one fails.
 */
fun decryptStream(input: InputStream, output: OutputStream, password: CharArray): String =
    decryptStream(input, output, Secret.Password(password))

fun decryptStream(input: InputStream, output: OutputStream, secret: Secret): String {
    val pin = PushbackInputStream(input, 1)
    val fixed = ByteArray(Header.SIZE_BEFORE_NONCE + STREAM_PREFIX_BYTES)
    if (pin.readFully(fixed) != fixed.size) throw CryptoFailure("No es un archivo cifrado compatible")
    val context = Nucleo.Contexto.Formato({ costInHeader(fixed) }, ::fileFailure)
    return Nucleo.conManejador(
        crear = {
            if (secret is Secret.Password)
                KdfLock.deriveBlocking { Nucleo.llamar(context) { NucleoFormatos.flujoNuevoAbrir(fixed, secret.tipo, secret.contrasena, secret.clave, appHeapKiB()) } }
            else
                Nucleo.llamar(context) { NucleoFormatos.flujoNuevoAbrir(fixed, secret.tipo, secret.contrasena, secret.clave, appHeapKiB()) }
        },
        soltar = { NucleoFormatos.flujoSoltar(it) },
    ) { id ->
        val overhead = Aead.of(fixed[4]).overhead // The core has read the header.
        // Opened where it was read, and wiped after each write, also if it fails (CS-4).
        val batch = ByteArray(REGISTROS_POR_LLAMADA * (CHUNK_BYTES + overhead))
        try {
            val lenBytes = ByteArray(2)
            if (pin.readFully(lenBytes) != 2) throw CryptoFailure()
            val nameLen = ByteBuffer.wrap(lenBytes).short.toInt() and 0xFFFF
            if (nameLen < overhead || nameLen > MAX_FILE_NAME_BYTES + overhead) throw CryptoFailure()
            val sealedName = ByteArray(nameLen)
            if (pin.readFully(sealedName) != nameLen) throw CryptoFailure()
            val name = Nucleo.llamar(context) { NucleoFormatos.flujoNombre(id, sealedName) }.toString(Charsets.UTF_8)
            while (true) {
                val n = pin.readFully(batch)
                if (n < overhead) throw CryptoFailure() // Missing final record: truncated.
                val peek = pin.read()
                val last = peek < 0
                if (!last) pin.unread(peek)
                if (!last && n != batch.size) throw CryptoFailure()
                val plain = Nucleo.llamar(context) { NucleoFormatos.flujoLote(id, batch, n, last, batch) }
                output.write(batch, 0, plain)
                batch.fill(0)
                if (last) break
            }
            output.flush()
            name
        } catch (e: EOFException) {
            throw CryptoFailure()
        } finally {
            batch.fill(0)
        }
    }
}

/** The most code points [safeFileName] and `sanitizeReceivedName` keep (before the byte limit, [MAX_SAVED_NAME_BYTES]; CR-9: one rule). */
internal const val MAX_FILE_NAME_CODE_POINTS = 120

/**
 * The most UTF-8 bytes of a name that is written or proposed to save under (A16b, design: «sin pasar de 255 bytes»; many
 * file systems and some SAF providers refuse longer names). Only for writing and saving: reading still accepts up to
 * [MAX_FILE_NAME_BYTES].
 */
const val MAX_SAVED_NAME_BYTES = 255

/**
 * CIFRADO-2 (audit 1.3.0): a code point no name that is shown or saved keeps, the one list of [safeFileName] and
 * `sanitizeReceivedName` (they used to differ). Taken out:
 *  - everything that draws nothing ([drawsNothing], the list `plainReportText` and the QR Inspector also use, rulings
 *    R43 and R49): Unicode's default ignorables (such as the bidi controls, U+200B, U+200C, U+2065, U+FFF0–FFF8, CGJ
 *    U+034F, the Hangul fillers, the Khmer inherent vowels U+17B4/17B5, the Mongolian free variation selectors
 *    U+180B–180F, the variation selectors U+FE00–FE0E and plane 14, the tags and the supplementary variation
 *    selectors), the Braille blank U+2800, U+FFF9–FFFB and U+13430–1343F; except the zero-width joiner, which is left
 *    to [withoutLooseJoiners], and U+FE0F, the emoji one, which is left to [withoutLooseSelectors];
 *  - the prepended concatenation marks ([VISIBLE_PREPENDED_MARKS]: U+0600–0605, U+06DD, U+070F, U+0890–0891, U+08E2,
 *    U+110BD, U+110CD), as CIFRADO-2 has always done (ruling R52): they are drawn, so the lists show them (RT-13), but
 *    they span and reshape the digits after them, and a name drops more rather than less;
 *  - everything the fixed list of card names forbids (`isForbiddenNameCodePoint`, `crypto/pk/Card.kt`): C0, DEL, C1,
 *    U+2028/2029, the soft hyphen, zero width, LRM/RLM and the bidi controls, U+2060–206F, U+FEFF, U+FFF0–FFFB,
 *    U+FFFE/FFFF, lone surrogates, private use, and U+E0000–E0FFF;
 *  - the noncharacters U+FDD0–FDEF and the last two code points of every plane.
 * The card list is fixed (it is also the read rule of a card); here it is only shown or saved, so it may take more.
 */
internal fun isHiddenInName(cp: Int): Boolean = cp != ZERO_WIDTH_JOINER && cp != EMOJI_SELECTOR && (
    drawsNothing(cp) ||
        cp in VISIBLE_PREPENDED_MARKS ||
        isForbiddenNameCodePoint(cp) ||
        cp in 0xFDD0..0xFDEF || (cp and 0xFFFE) == 0xFFFE
    )

/**
 * [s] without the code points of [isHiddenInName]. A lone surrogate (half of a pair: not text, but visible as «�») is
 * [loneSurrogate] if given, or goes: [safeFileName] keeps the «?» that UTF-8 has always written for it inside a file
 * (`FileMessageTest`), and `sanitizeReceivedName` drops it.
 */
internal fun withoutHiddenNameCharacters(s: String, loneSurrogate: Char? = null): String {
    val out = StringBuilder(s.length)
    s.codePoints().forEach { cp ->
        when {
            cp in 0xD800..0xDFFF -> loneSurrogate?.let { out.append(it) }
            !isHiddenInName(cp) -> out.appendCodePoint(cp)
        }
    }
    return out.toString()
}

/** What [safeFileName] trims from both ends: dots and spaces (also the no-break ones), as `sanitizeReceivedName` does. */
private fun isNameTrimmable(c: Char) = c == '.' || c.isWhitespace() || Character.isSpaceChar(c)

/**
 * [s] without the emoji presentation selectors (U+FE0F) that show nothing ([emojiSelectorShows]): one at the start,
 * after ASCII (a digit, # or * only stays with U+20E3 after it), after a space, a joiner or another selector goes
 * («fac\uFE0Ftura» and «factura1\uFE0F.pdf» are «factura» and «factura1.pdf»). One after an emoji or a symbol («❤️»),
 * or in a keycap («1️⃣»), stays. [trimWithJoiners] repeats it until nothing changes, so a cut that drops the U+20E3 of a
 * keycap also drops its selector.
 */
internal fun withoutLooseSelectors(s: String): String {
    if (s.indexOf('\uFE0F') < 0) return s
    val cps = s.codePoints().toArray()
    val out = StringBuilder(s.length)
    var previous = -1
    for (i in cps.indices) {
        val cp = cps[i]
        if (cp == EMOJI_SELECTOR && !emojiSelectorShows(previous, cps.getOrElse(i + 1) { -1 })) continue
        out.appendCodePoint(cp)
        previous = cp
    }
    return out.toString()
}

/**
 * [s] without the zero-width joiners (U+200D) that do not sit between two code points that [canJoin]: one at either end,
 * next to ASCII, next to a space or next to another joiner goes («fac\u200Dtura» is «factura»). One between two emoji
 * («👨‍👩‍👧») stays: it only joins them into one picture. Idempotent: the neighbours of a kept joiner are never removed.
 */
internal fun withoutLooseJoiners(s: String): String {
    if (s.indexOf('\u200D') < 0) return s
    val cps = s.codePoints().toArray()
    val out = StringBuilder(s.length)
    for (i in cps.indices) {
        val cp = cps[i]
        if (cp == ZERO_WIDTH_JOINER && !(i > 0 && i < cps.size - 1 && canJoin(cps[i - 1]) && canJoin(cps[i + 1]))) continue
        out.appendCodePoint(cp)
    }
    return out.toString()
}

/**
 * [withoutLooseSelectors], [withoutLooseJoiners] and trimming with [trim], until none changes anything (a trim can leave
 * a joiner or a selector at an end).
 */
internal fun trimWithJoiners(s: String, trim: (String) -> String): String {
    var current = s
    while (true) {
        val next = trim(withoutLooseJoiners(withoutLooseSelectors(current)))
        if (next == current) return current
        current = next
    }
}

/**
 * Name to save a decrypted file under, and the one written inside a new file: the stored one, never a path, nor turned
 * around («factura\u202Efdp.exe»). Taken out: every code point of [isHiddenInName] (CIFRADO-2: the controls, the format
 * characters, the bidi controls, the Hangul fillers and the other blanks and invisibles of the card list, everything
 * that draws nothing ([drawsNothing], R43: also U+2800, U+180B–180D, U+180F and U+FE00–FE0E), private use and the
 * noncharacters), the same list as `sanitizeReceivedName`; a lone surrogate becomes «?», the byte
 * that is written for it anyway. That covers the invisible characters known to make one name look like another (Unicode
 * TR #36), not every look-alike: letters of other scripts that look the same stay. The zero-width joiner (U+200D) stays only between two non-ASCII code points that are not spaces (an
 * emoji sequence such as «👨‍👩‍👧»), and U+FE0F only after an emoji or a symbol, or in a keycap («❤️», «1️⃣»): elsewhere
 * they go ([withoutLooseJoiners], [withoutLooseSelectors]), also after the cuts. No dots or spaces at either end (so
 * never «.» nor «..»); with nothing visible left (only joiners, fillers, dots or spaces), it is «archivo».
 *
 * At most [MAX_FILE_NAME_CODE_POINTS] code points and [MAX_SAVED_NAME_BYTES] UTF-8 bytes minus [reservedBytes] (the
 * bytes of a suffix the caller appends, such as «.sgenc»), always cut between whole code points (A16b: never half of a
 * surrogate pair, never inside a UTF-8 character). Idempotent. It only shortens, never rejects: a file written with a
 * longer name (up to [MAX_FILE_NAME_BYTES]) still decrypts, and the name inside an old file is read as it is; only the
 * name proposed or shown changes.
 */
fun safeFileName(name: String, reservedBytes: Int = 0): String {
    val maxBytes = (MAX_SAVED_NAME_BYTES - reservedBytes).coerceAtLeast(1)
    val trim = { t: String -> t.trim(::isNameTrimmable) }
    val clean = trimWithJoiners(withoutHiddenNameCharacters(name.substringAfterLast('/').substringAfterLast('\\'), loneSurrogate = '?'), trim)
    val cut = trimWithJoiners(takeUtf8Bytes(takeCodePoints(clean, MAX_FILE_NAME_CODE_POINTS), maxBytes), trim)
    return if (cut.isEmpty() || cut == "." || cut == "..") "archivo" else cut
}

/** The first [max] code points of [s] (never half of a surrogate pair). */
internal fun takeCodePoints(s: String, max: Int): String =
    if (s.codePointCount(0, s.length) <= max) s else s.substring(0, s.offsetByCodePoints(0, max))

/** The longest start of [s] made of whole code points whose UTF-8 measures at most [maxBytes]. */
internal fun takeUtf8Bytes(s: String, maxBytes: Int): String {
    var bytes = 0
    var i = 0
    while (i < s.length) {
        val cp = s.codePointAt(i)
        // A lone surrogate is written as «?» (1 byte); counting 3 only keeps the name shorter.
        val n = when {
            cp < 0x80 -> 1
            cp < 0x800 -> 2
            cp < 0x10000 -> 3
            else -> 4
        }
        if (bytes + n > maxBytes) break
        bytes += n
        i += Character.charCount(cp)
    }
    return s.substring(0, i)
}

/**
 * [text] without the characters that change the direction text is shown in: the bidi embeddings and overrides
 * (U+202A–U+202E), isolates (U+2066–U+2069) and marks (U+200E, U+200F, U+061C). With them «factura\u202Efdp.exe» shows
 * as «facturaexe.pdf», and a name from someone else could pass for another.
 */
fun withoutBidiControls(text: String): String =
    text.filterNot { it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' || it == '\u200E' || it == '\u200F' || it == '\u061C' }
