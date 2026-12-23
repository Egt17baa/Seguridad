// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebaabort

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.Base64
import kotlin.random.Random

// 3.0, part 2 (R35-2 of the director): the real oracle is 2.1.2 on Android, and the tests compare the core with 2.1.2 on the JVM.
// So each function of the platform that 2.1.2 used in what is now in the core has to answer the same on ART as on the JVM. The
// inventory, with the ones that need no check and why, is in docs/superpowers/handoff/sdd-3.0/tarea-2.4-informe.md. White space
// has its own check (espaciosDistintos). Here, the same invented inputs on both sides, and the digest of every answer.

/** What the JVM answers, checked there by `InformeDeCierreTest.laPlataformaDeLaJvm`. */
internal val RESPUESTAS_DE_LA_JVM = mapOf(
    "Base64url" to "8d1c4af31a0854749197ce4e465f6a5d",
    "leer UTF-8" to "daabc4735c28debdfd255b0b288486f2",
    "escribir UTF-8" to "dfe55a5f7dbc2f44915fe37ed7bf5773",
)

/** The functions whose answers here are not the JVM's, or null. */
internal fun plataformaDistinta(): String? =
    respuestasDeLaPlataforma().filter { (nombre, resumen) -> RESPUESTAS_DE_LA_JVM[nombre] != resumen }.keys.joinToString().ifEmpty { null }

internal fun respuestasDeLaPlataforma(): Map<String, String> = mapOf(
    "Base64url" to resumen(::conBase64),
    "leer UTF-8" to resumen(::conBytes),
    "escribir UTF-8" to resumen(::conUnidades),
)

private const val CASOS = 100_000

private fun resumen(casos: (Random, (ByteArray?) -> Unit) -> Unit): String {
    val sha = MessageDigest.getInstance("SHA-256")
    casos(Random(35)) { r ->
        // Its length first (or that it was refused), so two answers never run together.
        sha.update(ByteBuffer.allocate(4).putInt(r?.size ?: -1).array())
        r?.let(sha::update)
    }
    return sha.digest().joinToString("") { "%02x".format(it) }.take(32)
}

/** The decoder that read an `SG1:` and the signatures: the leftover bits, the padding and what is not of its alphabet. */
private fun conBase64(azar: Random, da: (ByteArray?) -> Unit) {
    val normales = "ABQghwxyz0189-_"
    val raros = "=+/ñ\n .\u0141"
    repeat(CASOS) {
        val t = String(CharArray(azar.nextInt(14)) { if (azar.nextInt(12) == 0) raros.random(azar) else normales.random(azar) }) + "=".repeat(maxOf(0, azar.nextInt(8) - 5))
        val leido = try {
            Base64.getUrlDecoder().decode(t)
        } catch (_: IllegalArgumentException) {
            null
        }
        da(leido)
        if (leido != null) da(Base64.getUrlEncoder().withoutPadding().encodeToString(leido).toByteArray(Charsets.US_ASCII))
    }
}

/** The strict decoder: every sequence of two bytes, and longer ones around each limit. */
private fun conBytes(azar: Random, da: (ByteArray?) -> Unit) {
    fun leer(b: ByteArray) = da(
        try {
            val t = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b))
            ByteArray(t.length * 2) { i -> (t[i / 2].code shr (8 * (i % 2))).toByte() }
        } catch (_: CharacterCodingException) {
            null
        },
    )
    for (n in 0..0xFFFF) leer(byteArrayOf((n shr 8).toByte(), n.toByte()))
    val limites = intArrayOf(0x00, 0x7F, 0x80, 0x8F, 0x90, 0x9F, 0xA0, 0xBF, 0xC0, 0xC1, 0xC2, 0xDF, 0xE0, 0xE1, 0xEC, 0xED, 0xEE, 0xEF, 0xF0, 0xF1, 0xF3, 0xF4, 0xF5, 0xF8, 0xFF)
    // Every three and four of the limits: the overlong ones, the surrogates and what is past U+10FFFF.
    for (a in limites) for (b in limites) for (c in limites) {
        leer(byteArrayOf(a.toByte(), b.toByte(), c.toByte()))
        for (d in limites) leer(byteArrayOf(a.toByte(), b.toByte(), c.toByte(), d.toByte()))
    }
    repeat(CASOS) { leer(ByteArray(azar.nextInt(9)) { limites.random(azar).toByte() }) }
}

/** The strict encoder: every unit alone, and pairs whole and broken. */
private fun conUnidades(azar: Random, da: (ByteArray?) -> Unit) {
    fun escribir(t: String) = da(
        try {
            val b = Charsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).encode(CharBuffer.wrap(t))
            ByteArray(b.remaining()).also { b.get(it) }
        } catch (_: CharacterCodingException) {
            null
        },
    )
    for (u in 0..0xFFFF) escribir(u.toChar().toString())
    val limites = "a\u007F\u0080\u07FF\u0800\uD7FF\uD800\uD83D\uDBFF\uDC00\uDD10\uDFFF\uE000\uFFFF"
    repeat(CASOS) { escribir(String(CharArray(azar.nextInt(7)) { limites.random(azar) })) }
}
