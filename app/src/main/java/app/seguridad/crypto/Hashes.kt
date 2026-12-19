// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.crypto

import app.seguridad.nucleo.Nucleo

private val HEX_DIGITS = "0123456789ABCDEF".toCharArray()
private val HEX_DIGITS_LOWER = "0123456789abcdef".toCharArray()

private fun hexWith(bytes: ByteArray, table: CharArray): String {
    val out = CharArray(bytes.size * 2)
    for (i in bytes.indices) {
        val b = bytes[i].toInt() and 0xFF
        out[2 * i] = table[b shr 4]
        out[2 * i + 1] = table[b and 0x0F]
    }
    return String(out)
}

/** [bytes] as uppercase hex (table-based: no `String.format` per byte). */
fun hex(bytes: ByteArray): String = hexWith(bytes, HEX_DIGITS)

/** [bytes] as lowercase hex, how download pages publish a hash. */
fun hexLower(bytes: ByteArray): String = hexWith(bytes, HEX_DIGITS_LOWER)

/**
 * The SHA-1 of [password] in UTF-8, as uppercase hex in a new [CharArray] the caller wipes (what Have I Been Pwned
 * expects). CIFRADO-1 (audit 1.3.0): no `String` of the password or of its hash is made. A lone surrogate is «?», as
 * `String(password).toByteArray(UTF_8)` did, so the lookup gives the same answer as before.
 *
 * 3.0, task 1.8: the core encodes and digests it in one call (`nucleo/src/prim/resumen.rs`, `sha1_hex_contrasena`): the
 * UTF-8 copy and the digest are wiped there. What crosses back is the hex in ASCII bytes, copied here into chars and
 * wiped at once.
 */
fun sha1HexChars(password: CharArray): CharArray {
    val ascii = Nucleo.sha1HexContrasena(password)
    try {
        return CharArray(ascii.size) { (ascii[it].toInt() and 0xFF).toChar() }
    } finally {
        ascii.fill(0)
    }
}
