// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import app.seguridad.crypto.Aead
import app.seguridad.crypto.aead
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest
import app.seguridad.oraculo.crypto.Aead as OAead
import app.seguridad.oraculo.crypto.aead as oAead

/**
 * 3.0, part 1, R8-14 (I-1 of the review of task 1.8): where the long vectors of the core come from. The oracle (the code of
 * v2.1.2, Bouncy Castle and javax) seals the same 4 099 bytes, and the SHA-256 of the result (by the JVM) with its last tag
 * is the value fixed here, in `vectores_largos` of `nucleo/src/prim/aead.rs` (the six) and in the self-test (AES and
 * ChaCha20). They exist for the code that encrypts several blocks at once, which each processor has of its own: from 512
 * bytes with ChaCha20 on ARM. If someone shortens the input in Rust, its values stop being these.
 */
class VectoresLargosTest {
    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }.first { File(it, "nucleo/Cargo.toml").isFile }

    private val esperados = mapOf(
        Aead.AES_256_GCM to "bf025fdb0e779789fc07102c9cf25f9710f510271aaa95cc2c2325faac6a98ac" + "afb1fcad3f18935de52ea6dca8bd2991",
        Aead.CHACHA20_POLY1305 to "4547db6a1c8f09432e9e4e12fe3f181c77b3d23da4e5d4934bb9ae3d5ec18f6a" + "f86328ada4743b802db24b67ad1904aa",
        Aead.TWOFISH_256_GCM to "cf1ce1758d8e2b3326f5b849ca22dafd3295012dd4a0b303ef79a81be72ffef9" + "6a74a5733561f4f796cc61b2ca8d5a0b",
        Aead.SERPENT_256_GCM to "ef10505c3cd96dde6e5389fe952fb3eff2022b2d1034f18fd9e41d9ad0e92844" + "43991579d9bf7733e0afe7babf4065ed",
        Aead.CAMELLIA_256_GCM to "98a0271623ce0a84893c44e2ac587141f58176fb0d03a9495ecfad1ad612f0e3" + "d7ca8516e589471aad9df9ec1354a92c",
        Aead.CASCADE to "8fc611699b6aa57fa4b8bf063518e9894f5398a0bfd4d902a030d67a0835dbb4" + "4a28b825a1bbd9ebdfac9537b2a5a6f9",
    )

    private val clave = ByteArray(32) { it.toByte() }
    private val nonce = ByteArray(12) { (0xA0 + it).toByte() }
    private val aad = "SG1-cabecera-13".toByteArray()
    private val datos = ByteArray(4099) { ((it * 31 + 7) % 251).toByte() }

    private fun huella(sellado: ByteArray): String =
        (MessageDigest.getInstance("SHA-256").digest(sellado) + sellado.copyOfRange(sellado.size - 16, sellado.size)).joinToString("") { "%02x".format(it) }

    @Test
    fun losValoresSonLosDelOraculo() {
        assertEquals("every Aead", Aead.entries.toSet(), esperados.keys)
        for ((alg, esperado) in esperados) {
            val delOraculo = oAead(OAead.valueOf(alg.name), true, clave, nonce, aad, datos)
            assertEquals("$alg, the oracle", esperado, huella(delOraculo))
            val sellado = aead(alg, true, clave, nonce, aad, datos)
            assertArrayEquals("$alg, the core", delOraculo, sellado)
            assertArrayEquals("$alg, opened by the core", datos, aead(alg, false, clave, nonce, aad, sellado))
        }
    }

    /** The same values in Rust: the six in the tests, which the CI also runs on ARM, and two in the self-test of each start. */
    @Test
    fun losMismosValoresEnRust() {
        fun fuente(nombre: String) = File(repo, "nucleo/src/prim/$nombre").readText()
        val tests = fuente("aead.rs").substringAfter("fn vectores_largos() {").substringBefore("\n    }\n")
        assertEquals("one per Aead", 6, Regex("\"[0-9a-f]{96}\"").findAll(tests).count())
        for ((alg, esperado) in esperados) assertTrue("$alg in vectores_largos", "\"$esperado\"" in tests)
        val tabla = fuente("autoprueba.rs").substringAfter("static TABLA: [Caso; CASOS] = [").substringBefore("\n];\n")
        for (alg in listOf(Aead.AES_256_GCM, Aead.CHACHA20_POLY1305)) {
            assertTrue("$alg in the self-test", "\"${esperados.getValue(alg)}\"" in tabla)
        }
    }
}
