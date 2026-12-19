// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import app.seguridad.crypto.CryptoFailure
import app.seguridad.oraculo.crypto.Aead
import app.seguridad.oraculo.crypto.aead
import app.seguridad.oraculo.crypto.blockGcm
import app.seguridad.oraculo.crypto.overhead
import org.bouncycastle.crypto.engines.SerpentEngine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.Test
import kotlin.random.Random

/**
 * 3.0, part 1 (task 1.4): the AEADs and the cascade of the Rust core (`nucleo/src/prim/aead.rs`) give, byte for byte,
 * what `aead` of the oracle of v2.1.2 gives (javax for AES-256-GCM, Bouncy Castle for the rest), and each opens what the
 * other sealed. Through the facade ([Nucleo.aead]), on the linux .so built with test-rng (cargoHost).
 */
class AeadDiferencialTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun cargar() {
            assertTrue("the linux .so of the core loads", Nucleo.cargar())
        }

        /** The text of `CryptoFailure()`, the one every screen shows for a tag that does not authenticate. */
        private val TEXTO_DE_SIEMPRE = CryptoFailure().message
    }

    private fun sellarOraculo(alg: Aead, clave: ByteArray, nonce: ByteArray, aad: ByteArray, datos: ByteArray) =
        aead(alg, true, clave.copyOf(), nonce, aad, datos)

    private fun abrirOraculo(alg: Aead, clave: ByteArray, nonce: ByteArray, aad: ByteArray, sellado: ByteArray) =
        aead(alg, false, clave.copyOf(), nonce, aad, sellado)

    @Test
    fun igualQueElOraculo() {
        val r = Random(0x3_0_1_4)
        for (alg in Aead.entries) {
            repeat(300) { caso ->
                val clave = r.nextBytes(32)
                val nonce = r.nextBytes(12)
                val aad = r.nextBytes(r.nextInt(65))
                // The director's ruling on m-2 of the review of task 1.4 (a deviation from the brief, which asked for 300
                // cases of 0 to 70 000 bytes): 270 cases of 0 to 4 096 bytes and 30 of 0 to 70 000 (more than four JNI
                // copy chunks of 16 KiB), with the fixed seed; the edges below cover the sizes in between.
                val datos = r.nextBytes(if (caso < 270) r.nextInt(4_097) else r.nextInt(70_001))
                val donde = "$alg, case $caso, ${datos.size} bytes, AAD ${aad.size}"
                val esperado = sellarOraculo(alg, clave, nonce, aad, datos)
                val sellado = Nucleo.aead(alg.id.toInt(), true, clave.copyOf(), nonce, aad, datos)
                assertArrayEquals(donde, esperado, sellado)
                assertEquals(donde, datos.size + alg.overhead, sellado.size)
                assertArrayEquals("$donde: Rust opens the oracle's", datos, Nucleo.aead(alg.id.toInt(), false, clave.copyOf(), nonce, aad, esperado))
                assertArrayEquals("$donde: the oracle opens Rust's", datos, abrirOraculo(alg, clave, nonce, aad, sellado))
            }
            // The edges: empty, one byte, around a block (16), a JNI chunk (16 KiB) and two (32 KiB), 64 KiB (a record
            // of «Cifrar archivo») and exactly 70 000.
            for (n in listOf(0, 1, 15, 16, 17, 47, 48, 49, 16_383, 16_384, 16_385, 32_767, 32_768, 32_769, 65_536, 70_000)) {
                val clave = ByteArray(32) { (it * 7 + n).toByte() }
                val nonce = ByteArray(12) { (it * 3 + 1).toByte() }
                val datos = ByteArray(n) { (it * 31 + 7).toByte() }
                val esperado = sellarOraculo(alg, clave, nonce, ByteArray(0), datos)
                assertArrayEquals("$alg, $n bytes", esperado, Nucleo.aead(alg.id.toInt(), true, clave.copyOf(), nonce, ByteArray(0), datos))
                assertArrayEquals("$alg, $n bytes, open", datos, Nucleo.aead(alg.id.toInt(), false, clave.copyOf(), nonce, ByteArray(0), esperado))
            }
        }
    }

    /** Serpent against Bouncy Castle's `SerpentEngine` directly (not `TnepresEngine`), in both directions. */
    @Test
    fun serpentComoBouncyCastle() {
        val r = Random(0x5E_4_9E_47)
        repeat(200) { caso ->
            val clave = r.nextBytes(32)
            val nonce = r.nextBytes(12)
            val aad = r.nextBytes(r.nextInt(40))
            val datos = r.nextBytes(r.nextInt(2049))
            val bc = blockGcm(SerpentEngine(), true, clave.copyOf(), nonce, aad, datos)
            val rust = Nucleo.aead(Aead.SERPENT_256_GCM.id.toInt(), true, clave.copyOf(), nonce, aad, datos)
            assertArrayEquals("case $caso", bc, rust)
            assertArrayEquals("case $caso: Bouncy Castle opens Rust's", datos, blockGcm(SerpentEngine(), false, clave.copyOf(), nonce, aad, rust))
            assertArrayEquals("case $caso: Rust opens Bouncy Castle's", datos, Nucleo.aead(4, false, clave.copyOf(), nonce, aad, bc))
        }
    }

    private fun esCryptoFailure(donde: String, llamada: () -> Any) {
        try {
            llamada()
            fail("$donde must throw CryptoFailure")
        } catch (e: CryptoFailure) {
            assertEquals(donde, TEXTO_DE_SIEMPRE, e.message)
        }
    }

    @Test
    fun etiquetaMalaEsCryptoFailure() {
        val clave = ByteArray(32) { it.toByte() }
        val nonce = ByteArray(12) { (it + 100).toByte() }
        val aad = "cabecera".toByteArray()
        val datos = ByteArray(100) { (it * 13).toByte() }
        for (alg in Aead.entries) {
            val id = alg.id.toInt()
            val sellado = Nucleo.aead(id, true, clave.copyOf(), nonce, aad, datos)
            // A bit in the ciphertext, in each tag (the cascade has three) and in the AAD.
            for (i in listOf(0, datos.size - 1, datos.size, sellado.size - 17, sellado.size - 1)) {
                val malo = sellado.copyOf().also { it[i] = (it[i].toInt() xor 0x10).toByte() }
                esCryptoFailure("$alg, byte $i") { Nucleo.aead(id, false, clave.copyOf(), nonce, aad, malo) }
            }
            val mala = aad.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }
            esCryptoFailure("$alg, AAD") { Nucleo.aead(id, false, clave.copyOf(), nonce, mala, sellado) }
            val otraClave = clave.copyOf().also { it[31] = (it[31].toInt() xor 1).toByte() }
            esCryptoFailure("$alg, another key") { Nucleo.aead(id, false, otraClave, nonce, aad, sellado) }
            // The oracle says the same.
            try {
                abrirOraculo(alg, otraClave, nonce, aad, sellado)
                fail("the oracle must refuse it too")
            } catch (e: app.seguridad.oraculo.crypto.CryptoFailure) {
                assertEquals(TEXTO_DE_SIEMPRE, e.message)
            }
        }
    }

    @Test
    fun cifradoTruncadoEsCryptoFailure() {
        val clave = ByteArray(32) { 1 }
        val nonce = ByteArray(12) { 2 }
        for (alg in Aead.entries) {
            val id = alg.id.toInt()
            val sellado = Nucleo.aead(id, true, clave.copyOf(), nonce, ByteArray(0), ByteArray(0))
            assertEquals("$alg", alg.overhead, sellado.size)
            for (largo in 0 until alg.overhead) {
                esCryptoFailure("$alg, $largo bytes") { Nucleo.aead(id, false, clave.copyOf(), nonce, ByteArray(0), sellado.copyOf(largo)) }
            }
        }
    }

    /** A key or a nonce of the wrong length, and an unknown algorithm, are `CryptoFailure()` (ARGUMENTO_INVALIDO in `aead`). */
    @Test
    fun claveDeLongitudErroneaEsCryptoFailure() {
        val nonce = ByteArray(12)
        for (alg in Aead.entries) {
            val id = alg.id.toInt()
            for (n in listOf(0, 16, 24, 31, 33, 64)) {
                for (cifrar in listOf(true, false)) {
                    esCryptoFailure("$alg, key of $n bytes, cifrar=$cifrar") { Nucleo.aead(id, cifrar, ByteArray(n), nonce, ByteArray(0), ByteArray(48)) }
                }
            }
            for (n in listOf(0, 8, 11, 13, 16)) {
                esCryptoFailure("$alg, nonce of $n bytes") { Nucleo.aead(id, true, ByteArray(32), ByteArray(n), ByteArray(0), ByteArray(5)) }
            }
        }
        for (alg in listOf(0, 7, -1, Int.MAX_VALUE)) {
            esCryptoFailure("alg $alg") { Nucleo.aead(alg, true, ByteArray(32), nonce, ByteArray(0), ByteArray(5)) }
        }
    }

    /** Runs [f] with allocation number [n] of a primitive failing, and always turns that off afterwards. */
    private fun <T> conLaReservaQueFalla(n: Int, f: () -> T): T = try {
        NucleoNativo.probarReservaFalla(n)
        f()
    } finally {
        NucleoNativo.probarReservaFalla(0)
    }

    /**
     * SIN_MEMORIA in `aead` is an [OutOfMemoryError], as the JVM threw before. `aead` makes three allocations, in this
     * order: the copy of the AAD, the copy of the input and the output (the key and the nonce go into fixed arrays).
     * Each one fails on its own; there is no fourth.
     */
    @Test
    fun sinMemoriaEsOutOfMemoryError() {
        val clave = ByteArray(32) { 9 }
        val nonce = ByteArray(12) { 8 }
        val aad = byteArrayOf(1, 2, 3)
        val datos = ByteArray(1000) { it.toByte() }
        for (alg in Aead.entries) {
            val id = alg.id.toInt()
            val sellado = Nucleo.aead(id, true, clave.copyOf(), nonce, aad, datos)
            for (cifrar in listOf(true, false)) {
                val entrada = if (cifrar) datos else sellado
                for (n in 1..3) {
                    try {
                        conLaReservaQueFalla(n) { Nucleo.aead(id, cifrar, clave.copyOf(), nonce, aad, entrada) }
                        fail("$alg, cifrar=$cifrar: allocation $n must fail")
                    } catch (_: OutOfMemoryError) {
                    }
                }
                val esperado = if (cifrar) sellado else datos
                assertArrayEquals("$alg, cifrar=$cifrar: no fourth allocation", esperado, conLaReservaQueFalla(4) { Nucleo.aead(id, cifrar, clave.copyOf(), nonce, aad, entrada) })
            }
        }
    }
}
