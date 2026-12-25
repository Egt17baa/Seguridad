// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebaabort

import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.Base64
import kotlin.math.pow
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
    secuencias(azar, ::leer)
}

private fun secuencias(azar: Random, leer: (ByteArray) -> Unit) {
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
    unidades(azar, ::escribir)
}

private fun unidades(azar: Random, escribir: (String) -> Unit) {
    for (u in 0..0xFFFF) escribir(u.toChar().toString())
    val limites = "a\u007F\u0080\u07FF\u0800\uD7FF\uD800\uD83D\uDBFF\uDC00\uDD10\uDFFF\uE000\uFFFF"
    repeat(CASOS) { escribir(String(CharArray(azar.nextInt(7)) { limites.random(azar) })) }
}

// 3.0, part 3, task 3.5, step 6 (R35-2, R69-7): what 2.1.2 reads and writes the vault with does not refuse, it replaces. There ART does
// not answer as the JVM, and Android rules, so here it is not compared with a digest but, case by case, with the rule written below.

private const val MALO = '\uFFFD'

/** The closed list of what the JVM answers otherwise: a surrogate written in UTF-8, ED and then A0 to BF. */
private fun empiezaSustituto(b: ByteArray, i: Int) = i + 1 < b.size && b[i] == 0xED.toByte() && (b[i + 1].toInt() and 0xFF) in 0xA0..0xBF

/**
 * How bad UTF-8 is read: one U+FFFD for each piece that could not go on, the longest one (the rule of `utf8_chunks` of Rust, which the
 * core uses). So a surrogate gives one per byte, three if it is whole; with [comoLaJvm], one for all of it.
 */
internal fun leerSustituyendo(b: ByteArray, comoLaJvm: Boolean): String = buildString {
    var i = 0
    while (i < b.size) {
        if (comoLaJvm && empiezaSustituto(b, i)) {
            append(MALO)
            i += if (i + 2 < b.size && (b[i + 2].toInt() and 0xC0) == 0x80) 3 else 2
            continue
        }
        val primero = b[i++].toInt() and 0xFF
        val siguen = when (primero) {
            in 0x00..0x7F -> 0
            in 0xC2..0xDF -> 1
            in 0xE0..0xEF -> 2
            in 0xF0..0xF4 -> 3
            else -> -1
        }
        var punto = if (siguen > 0) primero and (0x3F shr siguen) else primero
        // The second byte has its own limits: no overlong ones, no surrogates and nothing past U+10FFFF.
        var vale = when (primero) {
            0xE0 -> 0xA0..0xBF
            0xED -> 0x80..0x9F
            0xF0 -> 0x90..0xBF
            0xF4 -> 0x80..0x8F
            else -> 0x80..0xBF
        }
        var faltan = siguen
        while (faltan > 0 && i < b.size && (b[i].toInt() and 0xFF) in vale) {
            punto = (punto shl 6) or (b[i++].toInt() and 0x3F)
            vale = 0x80..0xBF
            faltan--
        }
        if (faltan == 0) appendCodePoint(punto) else append(MALO)
    }
}

/** How text is written: the same on both, a «?» for each lone surrogate. */
internal fun escribirSustituyendo(t: String): ByteArray {
    val solo = StringBuilder()
    for ((i, c) in t.withIndex()) {
        val suelto = (c.isHighSurrogate() && t.getOrNull(i + 1)?.isLowSurrogate() != true) || (c.isLowSurrogate() && t.getOrNull(i - 1)?.isHighSurrogate() != true)
        solo.append(if (suelto) '?' else c)
    }
    // The strict encoder, already compared with the JVM's: it would fail with one left.
    val b = Charsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPORT).encode(CharBuffer.wrap(solo))
    return ByteArray(b.remaining()).also { b.get(it) }
}

/**
 * Null if here `String(bytes, UTF_8)` and `toByteArray(UTF_8)` answer by those rules, or the first cases that do not: the invented bytes
 * and how many characters came out. [leer] and [escribir] are only for the test.
 */
internal fun sustitucionDistinta(
    comoLaJvm: Boolean = false,
    leer: (ByteArray) -> String = { String(it, Charsets.UTF_8) },
    escribir: (String) -> ByteArray = { it.toByteArray(Charsets.UTF_8) },
): String? {
    val mal = mutableListOf<String>()
    fun mira(b: ByteArray) {
        if (mal.size >= MUESTRA) return
        val sale = leer(b)
        if (sale != leerSustituyendo(b, comoLaJvm)) mal += "leer ${b.toHexString(HexFormat.UpperCase)} da ${sale.length}"
    }
    // The whole surrogates, all of them, first: they are the ones that differ.
    for (b in 0xA0..0xBF) for (c in 0x80..0xBF) mira(byteArrayOf(0xED.toByte(), b.toByte(), c.toByte()))
    secuencias(Random(35), ::mira)
    unidades(Random(35)) { t ->
        if (mal.size < MUESTRA && !escribir(t).contentEquals(escribirSustituyendo(t))) mal += "escribir ${t.map { it.code.toString(16) }}"
    }
    return mal.joinToString().ifEmpty { null }
}

private const val MUESTRA = 3

// R73, 7: 2.1.2 reads a number with an exponent in the vault with `10.0.pow(n)`, and the core with a table of literals. Clavero never writes
// one, so a difference fails nothing: it is written down (§2.2 of the plan of part 3).

private val DIECES = doubleArrayOf(
    1e-18, 1e-17, 1e-16, 1e-15, 1e-14, 1e-13, 1e-12, 1e-11, 1e-10, 1e-9, 1e-8, 1e-7, 1e-6, 1e-5, 1e-4, 1e-3, 1e-2, 1e-1,
    1e0, 1e1, 1e2, 1e3, 1e4, 1e5, 1e6, 1e7, 1e8, 1e9, 1e10, 1e11, 1e12, 1e13, 1e14, 1e15, 1e16, 1e17, 1e18,
)

/** Whether `10.0.pow(n)`, from -18 to 18, has here the bits of its literal: the exponents that do not, with those they give. */
internal fun potenciasDeDiez(potencia: (Int) -> Double = { 10.0.pow(it) }): String {
    val otras = DIECES.withIndex().mapNotNull { (i, literal) ->
        potencia(i - 18).toRawBits().takeIf { it != literal.toRawBits() }?.let { "${i - 18} da ${it.toHexString()}" }
    }
    return POTENCIAS + if (otras.isEmpty()) "las ${DIECES.size}, iguales que su literal." else "${otras.size} de ${DIECES.size}, distintas: ${otras.joinToString()}."
}

internal const val POTENCIAS = "Potencias de diez: "
