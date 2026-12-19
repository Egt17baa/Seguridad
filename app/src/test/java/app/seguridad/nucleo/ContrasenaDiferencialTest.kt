// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import app.seguridad.oraculo.crypto.CryptoFailure
import app.seguridad.oraculo.crypto.PASSWORD_NOT_TEXT
import app.seguridad.oraculo.crypto.PasswordUse
import app.seguridad.oraculo.crypto.passwordUtf8
import app.seguridad.oraculo.crypto.utf8Replacing
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.Test
import kotlin.random.Random

/**
 * 3.0, part 1 (task 1.2): the encoding of a password in Rust (`nucleo/src/prim/contrasena.rs`) gives, byte for byte,
 * what the oracle of v2.1.2 gives (`passwordUtf8` for NEW and EXISTING, `utf8Replacing`), and refuses the same inputs:
 * the oracle with [PASSWORD_NOT_TEXT] and Rust with [Codigo.CONTRASENA_NO_ES_TEXTO]. On the linux .so built with
 * test-rng (cargoHost), through `probarCodificarContrasena`.
 */
class ContrasenaDiferencialTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun cargar() {
            assertTrue("the linux .so of the core loads", Nucleo.cargar())
        }

        private const val NUEVA = 0
        private const val EXISTENTE = 1
        private const val REEMPLAZANDO = 2
    }

    /** What the oracle gives for [uso], or null when it refuses with [PASSWORD_NOT_TEXT]. */
    private fun oraculo(chars: CharArray, uso: Int): ByteArray? = try {
        when (uso) {
            NUEVA -> passwordUtf8(chars, PasswordUse.NEW)
            EXISTENTE -> passwordUtf8(chars, PasswordUse.EXISTING)
            else -> utf8Replacing(chars)
        }
    } catch (e: CryptoFailure) {
        assertEquals(PASSWORD_NOT_TEXT, e.message)
        null
    }

    /** What Rust gives for [uso], or null when it refuses with [Codigo.CONTRASENA_NO_ES_TEXTO]. */
    private fun rust(chars: CharArray, uso: Int): ByteArray? = try {
        NucleoNativo.probarCodificarContrasena(chars, uso)
    } catch (e: NucleoException) {
        assertEquals(Codigo.CONTRASENA_NO_ES_TEXTO, e.codigo)
        null
    }

    /** A unit: 20 % surrogates (half high, half low), otherwise ASCII, two-byte or three-byte UTF-8. */
    private fun unidad(r: Random): Char = when (r.nextInt(10)) {
        0, 1 -> (0xD800 + r.nextInt(0x800)).toChar()
        2, 3, 4 -> r.nextInt(0x80).toChar()
        5, 6 -> (0x80 + r.nextInt(0x800 - 0x80)).toChar()
        else -> {
            val c = 0x800 + r.nextInt(0x10000 - 0x800 - 0x800)
            (if (c >= 0xD800) c + 0x800 else c).toChar()
        }
    }

    @Test
    fun igualQueElOraculoEnLosTresUsos() {
        val r = Random(0x3_0_1_2)
        val aceptadas = IntArray(3)
        val rechazadas = IntArray(3)
        repeat(10_000) { caso ->
            val chars = CharArray(r.nextInt(41)) { unidad(r) }
            for (uso in NUEVA..REEMPLAZANDO) {
                val esperado = oraculo(chars.copyOf(), uso)
                val obtenido = rust(chars.copyOf(), uso)
                val donde = "case $caso, uso $uso, units ${chars.joinToString(" ") { "%04X".format(it.code) }}"
                if (esperado == null) {
                    assertEquals("both refuse: $donde", null, obtenido)
                    rechazadas[uso]++
                } else {
                    assertNotNull("Rust refused: $donde", obtenido)
                    assertArrayEquals(donde, esperado, obtenido)
                    aceptadas[uso]++
                }
            }
        }
        // Not vacuous: each use accepts, and NEW and EXISTING also refuse; NEW refuses more than EXISTING.
        for (uso in NUEVA..REEMPLAZANDO) assertTrue("uso $uso accepts some", aceptadas[uso] > 100)
        assertTrue(rechazadas[NUEVA] > rechazadas[EXISTENTE])
        assertTrue(rechazadas[EXISTENTE] > 100)
        assertEquals(0, rechazadas[REEMPLAZANDO])
    }

    /** Compares Rust with the oracle for [chars] in the three uses; true if some use accepted it. */
    private fun comoElOraculo(chars: CharArray, donde: String): Boolean {
        var acepta = false
        for (uso in NUEVA..REEMPLAZANDO) {
            val esperado = oraculo(chars.copyOf(), uso)
            val obtenido = rust(chars.copyOf(), uso)
            if (esperado == null) {
                assertEquals("both refuse: $donde, uso $uso", null, obtenido)
            } else {
                assertNotNull("Rust refused: $donde, uso $uso", obtenido)
                assertArrayEquals("$donde, uso $uso", esperado, obtenido)
                acepta = true
            }
        }
        return acepta
    }

    /**
     * m-1 of the review: the edges that random cases hit only by chance: the UTF-8 length boundaries, NUL, U+FFFD and
     * the noncharacters, the highest pair, reversed pairs, and lone surrogates at the start, in the middle and at the end.
     */
    @Test
    fun losCasosLimiteComoElOraculo() {
        val casos = listOf(
            intArrayOf(),
            intArrayOf(0x0000),
            intArrayOf(0x007F),
            intArrayOf(0x0080),
            intArrayOf(0x07FF),
            intArrayOf(0x0800),
            intArrayOf(0xFFFD),
            intArrayOf(0xFFFE),
            intArrayOf(0xFFFF),
            intArrayOf(0xD800, 0xDC00),
            intArrayOf(0xDBFF, 0xDFFF),
            intArrayOf(0xD800),
            intArrayOf(0xDC00),
            intArrayOf(0xD800, 0xD800, 0xDC00),
            intArrayOf(0xDBFF, 0xFFFF),
            intArrayOf(0xDC00, 0xD800),
            intArrayOf(0xFFFD, 0xDC00),
            intArrayOf(0xDC00, 0x0061, 0x0062),
            intArrayOf(0x0061, 0xDC00, 0x0062),
            intArrayOf(0x0061, 0x0062, 0xDC00),
            intArrayOf(0xD800, 0x0061, 0x0062),
            intArrayOf(0x0061, 0xD800, 0x0062),
            intArrayOf(0x0061, 0x0062, 0xD800),
            intArrayOf(0x0000, 0xD83D, 0xDE00, 0x0000),
        )
        for (caso in casos) {
            val chars = CharArray(caso.size) { caso[it].toChar() }
            comoElOraculo(chars, "units ${caso.joinToString(" ") { "%04X".format(it) }}")
        }
        // The highest pair is U+10FFFF in the three uses.
        val maximo = byteArrayOf(0xF4.toByte(), 0x8F.toByte(), 0xBF.toByte(), 0xBF.toByte())
        for (uso in NUEVA..REEMPLAZANDO) assertArrayEquals(maximo, rust(charArrayOf('\uDBFF', '\uDFFF'), uso))
    }

    /** m-2 of the review: one password of 100 000 units, with pairs and lone surrogates, in the three uses. */
    @Test
    fun unaContrasenaGrandeComoElOraculo() {
        val r = Random(0x3_0_1_2_2)
        val grande = CharArray(100_000) { unidad(r) }
        comoElOraculo(grande, "100 000 random units")
        // REPLACING accepts it, so its size really went through the measuring pass and one reservation.
        assertTrue(rust(grande.copyOf(), REEMPLAZANDO)!!.size >= 100_000)
        // And one that every use accepts: only valid text, with pairs.
        val valida = CharArray(100_000) { i -> if (i % 2 == 0) '\uD83D' else '\uDE00' }
        assertTrue(comoElOraculo(valida, "50 000 pairs"))
        assertEquals(200_000, rust(valida.copyOf(), NUEVA)!!.size)
    }

    @Test
    fun losCasosDelBrief() {
        assertArrayEquals(byteArrayOf(0xF0.toByte(), 0x90.toByte(), 0x81.toByte(), 0x81.toByte()), rust(charArrayOf('\uD800', 'A'), EXISTENTE))
        assertEquals(null, rust(charArrayOf('\uD800', 'A'), NUEVA))
        assertArrayEquals(byteArrayOf(0x61, 0x3F), rust(charArrayOf('a', '\uDC00'), REEMPLAZANDO))
        assertArrayEquals(ByteArray(0), rust(CharArray(0), NUEVA))
    }

    @Test
    fun unUsoDesconocidoEsArgumentoInvalido() {
        for (uso in listOf(-1, 3, Int.MAX_VALUE)) {
            try {
                NucleoNativo.probarCodificarContrasena(charArrayOf('a'), uso)
                fail("uso $uso must throw")
            } catch (e: NucleoException) {
                assertEquals(Codigo.ARGUMENTO_INVALIDO, e.codigo)
            }
        }
    }

    @Test
    fun losCodigosNuevos() {
        for ((valor, codigo) in listOf(
            5 to Codigo.AUTENTICACION,
            6 to Codigo.CONTRASENA_NO_ES_TEXTO,
            7 to Codigo.KDF_PARAMETROS_INVALIDOS,
            8 to Codigo.KDF_NO_CABE,
        )) {
            assertEquals(valor, codigo.valor)
            assertEquals(codigo, Codigo.de(valor))
        }
    }
}
