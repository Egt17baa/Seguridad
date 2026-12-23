// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import app.seguridad.oraculo.crypto.Aead
import app.seguridad.oraculo.crypto.Dialect
import app.seguridad.oraculo.crypto.cascadeKey
import app.seguridad.oraculo.crypto.rawKeyHkdf
import app.seguridad.oraculo.crypto.sha1HexChars
import app.seguridad.oraculo.tools.hashlab.HashAlgo
import app.seguridad.oraculo.tools.hashlab.digest
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.params.HKDFParameters
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.Test
import java.security.MessageDigest
import kotlin.random.Random

/**
 * 3.0, part 1 (task 1.3): the digests and HKDF of the Rust core (`nucleo/src/prim/resumen.rs`) give, byte for byte, what
 * the oracle of v2.1.2 gives: `HashLab`'s digests (Bouncy Castle), `MessageDigest` for SHA-1, `sha1HexChars`, and
 * `rawKeyHkdf` and `cascadeKey`. Through the facade ([Nucleo]), on the linux .so built with test-rng (cargoHost).
 */
class ResumenDiferencialTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun cargar() {
            assertTrue("the linux .so of the core loads", Nucleo.cargar())
        }

        /** The bridge's value of each digest of `HashLab` (`Resumen` in resumen.rs). */
        private val DEL_PUENTE = mapOf(
            HashAlgo.SHA256 to 2,
            HashAlgo.SHA512 to 3,
            HashAlgo.SHA3_256 to 4,
            HashAlgo.BLAKE2B_512 to 5,
            HashAlgo.BLAKE3_256 to 6,
        )
        private const val SHA1 = 1
    }

    @Test
    fun igualQueElOraculo() {
        val r = Random(0x3_0_1_3)
        assertEquals("every HashLab digest has its value", HashAlgo.entries.toSet(), DEL_PUENTE.keys)
        repeat(1000) { caso ->
            val datos = r.nextBytes(r.nextInt(5001))
            for ((algo, valor) in DEL_PUENTE) {
                assertArrayEquals("case $caso, $algo, ${datos.size} bytes", digest(algo, datos), Nucleo.resumen(valor, datos))
            }
            assertArrayEquals("case $caso, SHA-1", MessageDigest.getInstance("SHA-1").digest(datos), Nucleo.resumen(SHA1, datos))
        }
        // The edges: empty, one byte, around the block sizes (64, 128, 136 for SHA3-256, 1024 for BLAKE3's chunk), and
        // one input bigger than a JNI copy chunk (16 KiB) and not a multiple of it.
        for (n in listOf(0, 1, 55, 56, 63, 64, 65, 111, 112, 127, 128, 129, 135, 136, 137, 1023, 1024, 1025, 16384, 16385, 100_001)) {
            val datos = ByteArray(n) { (it * 31 + 7).toByte() }
            for ((algo, valor) in DEL_PUENTE) assertArrayEquals("$algo, $n bytes", digest(algo, datos), Nucleo.resumen(valor, datos))
            assertArrayEquals("SHA-1, $n bytes", MessageDigest.getInstance("SHA-1").digest(datos), Nucleo.resumen(SHA1, datos))
        }
    }

    @Test
    fun unAlgoritmoDesconocidoEsArgumentoInvalido() {
        for (alg in listOf(0, 7, -1, Int.MAX_VALUE)) {
            try {
                Nucleo.resumen(alg, byteArrayOf(1))
                fail("alg $alg must throw")
            } catch (e: NucleoException) {
                assertEquals(Codigo.ARGUMENTO_INVALIDO, e.codigo)
            }
        }
    }

    /** A unit as in `ContrasenaDiferencialTest` (task 1.2): 20 % surrogates, otherwise one, two or three UTF-8 bytes. */
    private fun unidad(r: Random): Char = when (r.nextInt(10)) {
        0, 1 -> (0xD800 + r.nextInt(0x800)).toChar()
        2, 3, 4 -> r.nextInt(0x80).toChar()
        5, 6 -> (0x80 + r.nextInt(0x800 - 0x80)).toChar()
        else -> {
            val c = 0x800 + r.nextInt(0x10000 - 0x800 - 0x800)
            (if (c >= 0xD800) c + 0x800 else c).toChar()
        }
    }

    private fun comoElOraculo(chars: CharArray, donde: String) {
        val esperado = sha1HexChars(chars.copyOf())
        val obtenido = Nucleo.sha1HexContrasena(chars.copyOf())
        assertEquals(donde, String(esperado), String(obtenido, Charsets.US_ASCII))
        assertEquals(40, obtenido.size)
    }

    /** The same CharArrays as task 1.2: the random ones of its seed, its edge cases and its big one. */
    @Test
    fun sha1HexComoElOraculo() {
        val r = Random(0x3_0_1_2)
        repeat(10_000) { caso ->
            val chars = CharArray(r.nextInt(41)) { unidad(r) }
            comoElOraculo(chars, "case $caso, units ${chars.joinToString(" ") { "%04X".format(it.code) }}")
        }
        val limite = listOf(
            intArrayOf(), intArrayOf(0x0000), intArrayOf(0x007F), intArrayOf(0x0080), intArrayOf(0x07FF), intArrayOf(0x0800),
            intArrayOf(0xFFFD), intArrayOf(0xFFFE), intArrayOf(0xFFFF), intArrayOf(0xD800, 0xDC00), intArrayOf(0xDBFF, 0xDFFF),
            intArrayOf(0xD800), intArrayOf(0xDC00), intArrayOf(0xD800, 0xD800, 0xDC00), intArrayOf(0xDBFF, 0xFFFF),
            intArrayOf(0xDC00, 0xD800), intArrayOf(0xFFFD, 0xDC00), intArrayOf(0x0061, 0xDC00, 0x0062), intArrayOf(0x0061, 0x0062, 0xD800),
            intArrayOf(0x0000, 0xD83D, 0xDE00, 0x0000),
        )
        for (caso in limite) comoElOraculo(CharArray(caso.size) { caso[it].toChar() }, "units ${caso.joinToString(" ") { "%04X".format(it) }}")
        val r2 = Random(0x3_0_1_2_2)
        comoElOraculo(CharArray(100_000) { unidad(r2) }, "100 000 random units")
        // The value Have I Been Pwned documents for «password».
        assertEquals("5BAA61E4C9B93F3F0682250B6CF8331B7EE68FD8", String(Nucleo.sha1HexContrasena("password".toCharArray()), Charsets.US_ASCII))
    }

    /** What Bouncy Castle's HKDF gives with [salt] (null is «no salt»), as the oracle does it. */
    private fun hkdfBc(ikm: ByteArray, salt: ByteArray?, info: ByteArray, largo: Int): ByteArray {
        val out = ByteArray(largo)
        HKDFBytesGenerator(SHA256Digest()).apply { init(HKDFParameters(ikm, salt, info)) }.generateBytes(out, 0, out.size)
        return out
    }

    @Test
    fun hkdfComoElOraculo() {
        val r = Random(0x3_0_1_3_4)
        val prefijo = Dialect.SEGURIDAD.labelPrefix
        repeat(500) { caso ->
            val clave = r.nextBytes(if (caso % 5 == 0) r.nextInt(1, 100) else 32)
            val sal = r.nextBytes(16)
            assertArrayEquals(
                "case $caso: rawKeyHkdf",
                rawKeyHkdf(clave, sal, Dialect.SEGURIDAD),
                Nucleo.hkdfSha256(clave, sal, "seguridad-raw-key".toByteArray(), 32),
            )
            // The labels as literals (m-3 of the review), copied from v2.1.2 (crypto/Crypto.kt:332-336): a typo shared
            // with how the oracle builds them would not show otherwise.
            for ((capa, etiqueta) in listOf(
                Aead.AES_256_GCM to "seguridad-cascade-AES_256_GCM",
                Aead.TWOFISH_256_GCM to "seguridad-cascade-TWOFISH_256_GCM",
                Aead.SERPENT_256_GCM to "seguridad-cascade-SERPENT_256_GCM",
            )) {
                assertArrayEquals(
                    "case $caso: cascadeKey ${capa.name}",
                    cascadeKey(clave, capa.name, Dialect.SEGURIDAD),
                    Nucleo.hkdfSha256(clave, null, etiqueta.toByteArray(), 32),
                )
            }
            // An empty salt that is not null is «no salt» too, in Bouncy Castle and in Rust; and other lengths.
            val info = r.nextBytes(r.nextInt(0, 40))
            val largo = r.nextInt(0, 200)
            assertArrayEquals("case $caso: empty salt", hkdfBc(clave, ByteArray(0), info, largo), Nucleo.hkdfSha256(clave, ByteArray(0), info, largo))
            assertArrayEquals("case $caso: no salt", hkdfBc(clave, null, info, largo), Nucleo.hkdfSha256(clave, null, info, largo))
        }
        // The oracle's dialect still builds those four labels (crypto/Crypto.kt:332-336, :467-471).
        assertEquals("seguridad", prefijo)
        // The longest output (255 × 32) as Bouncy Castle; one more, or a negative length, is ARGUMENTO_INVALIDO.
        assertArrayEquals(hkdfBc(byteArrayOf(1), null, byteArrayOf(), 8160), Nucleo.hkdfSha256(byteArrayOf(1), null, byteArrayOf(), 8160))
        for (largo in listOf(8161, -1, Int.MIN_VALUE)) {
            try {
                Nucleo.hkdfSha256(byteArrayOf(1), null, byteArrayOf(), largo)
                fail("largo $largo must throw")
            } catch (e: NucleoException) {
                assertEquals(Codigo.ARGUMENTO_INVALIDO, e.codigo)
            }
        }
    }

    /** Runs [f] with allocation number [n] of a primitive failing, and always turns that off afterwards. */
    private fun <T> conLaReservaQueFalla(n: Int, f: () -> T): T = try {
        NucleoNativo.probarReservaFalla(n)
        f()
    } finally {
        NucleoNativo.probarReservaFalla(0)
    }

    /** SIN_MEMORIA outside a derivation is an [OutOfMemoryError], as the JVM threw before: each `*_NO_MEMORY` still holds. */
    @Test
    fun sinMemoriaEsOutOfMemoryError() {
        val llamadas = listOf<Pair<String, () -> Any>>(
            "resumen" to { Nucleo.resumen(2, ByteArray(10)) },
            "sha1HexContrasena" to { Nucleo.sha1HexContrasena("abc".toCharArray()) },
            "hkdfSha256" to { Nucleo.hkdfSha256(ByteArray(32), ByteArray(16), byteArrayOf(1), 32) },
        )
        for ((nombre, llamada) in llamadas) {
            // The first allocation (the copy of the input) fails.
            try {
                conLaReservaQueFalla(1) { llamada() }
                fail("$nombre with a failing allocation must throw")
            } catch (_: OutOfMemoryError) {
            }
            // Turned off, it works again.
            llamada()
        }
        // Under the facade it is the bridge's SIN_MEMORIA, not an error of the JVM.
        try {
            conLaReservaQueFalla(1) { NucleoNativo.resumen(2, ByteArray(3)) }
            fail("must throw")
        } catch (e: NucleoException) {
            assertEquals(Codigo.SIN_MEMORIA, e.codigo)
        }
        // Each later allocation, alone (the controller's ruling: only allocation number n fails). The order is the one of
        // nucleo/src/jni/mod.rs: resumen copies the input (1) and reserves the output (2); sha1HexContrasena copies the UTF-16
        // (1), encodes the UTF-8 (2) and writes the hex (3); hkdfSha256 copies ikm (1), the salt if not null (2) and info
        // (3, or 2 without salt), then reserves the output (4, or 3). An empty array is an allocation too.
        val porReserva = listOf<Triple<String, Int, () -> Any>>(
            Triple("resumen, output", 2) { Nucleo.resumen(2, ByteArray(10)) },
            Triple("sha1HexContrasena, UTF-8", 2) { Nucleo.sha1HexContrasena("abc".toCharArray()) },
            Triple("sha1HexContrasena, hex", 3) { Nucleo.sha1HexContrasena("abc".toCharArray()) },
            Triple("hkdfSha256, salt", 2) { Nucleo.hkdfSha256(ByteArray(32), ByteArray(16), byteArrayOf(1), 32) },
            Triple("hkdfSha256, output", 4) { Nucleo.hkdfSha256(ByteArray(32), ByteArray(16), byteArrayOf(1), 32) },
            Triple("hkdfSha256 without salt, output", 3) { Nucleo.hkdfSha256(ByteArray(32), null, byteArrayOf(1), 32) },
        )
        for ((nombre, n, llamada) in porReserva) {
            try {
                conLaReservaQueFalla(n) { llamada() }
                fail("$nombre (allocation $n) must throw")
            } catch (_: OutOfMemoryError) {
            }
        }
        // One past the last allocation: nothing fails (the count is turned off afterwards by conLaReservaQueFalla).
        assertEquals(32, conLaReservaQueFalla(3) { Nucleo.resumen(2, ByteArray(10)) }.size)
        assertEquals(32, conLaReservaQueFalla(5) { Nucleo.hkdfSha256(ByteArray(32), ByteArray(16), byteArrayOf(1), 32) }.size)
    }
}
