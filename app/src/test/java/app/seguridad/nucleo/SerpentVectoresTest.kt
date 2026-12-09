package app.seguridad.nucleo

import app.seguridad.oraculo.crypto.blockGcm
import org.bouncycastle.crypto.engines.SerpentEngine
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 3.0, part 1 (task 1.4, step 1, the gate): the Serpent-256-GCM vectors of the oracle of v2.1.2, `GCMBlockCipher` over
 * Bouncy Castle's `SerpentEngine` (not `TnepresEngine`). The same constants are pinned in Rust
 * (`serpent_como_bouncy_castle` in `nucleo/src/prim/aead.rs`), so the `serpent` crate is held to exactly what Bouncy
 * Castle wrote. Each vector is key ‖ nonce ‖ AAD ‖ data, and the ciphertext ‖ tag.
 */
class SerpentVectoresTest {
    internal data class Vector(val clave: String, val nonce: String, val aad: String, val datos: String, val sellado: String)

    companion object {
        private fun patron(n: Int, a: Int, b: Int): ByteArray = ByteArray(n) { (it * a + b).toByte() }

        private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

        /** The inputs: empty data and AAD, AAD only, one block, one byte more than a block, and several blocks with AAD. */
        internal val ENTRADAS: List<List<ByteArray>> = listOf(
            listOf(patron(32, 1, 0), patron(12, 1, 0x40), ByteArray(0), ByteArray(0)),
            listOf(patron(32, 3, 7), patron(12, 5, 1), patron(20, 7, 2), ByteArray(0)),
            listOf(patron(32, 11, 13), patron(12, 3, 9), ByteArray(0), patron(16, 17, 5)),
            listOf(patron(32, 29, 31), patron(12, 7, 3), patron(13, 19, 1), patron(17, 23, 11)),
            listOf(patron(32, 37, 41), patron(12, 9, 2), patron(33, 43, 47), patron(100, 53, 59)),
        )

        /** What Bouncy Castle 1.86 gives for [ENTRADAS] (generated once with this test, and copied into the Rust test). */
        internal val SELLADOS: List<String> = listOf(
            "4c3fa218d85582d0309618a2ce2ccc0a",
            "e94530c2378c7575a1d8f38f8069b229",
            "273019549c9059ff79d0b71bb3f649ead9fdd6f133e21464e4f77f05967fc5aa",
            "4021568d15129cea872954a60911786d777e8a588b6c9c2101038d7dfccb52abb5",
            "1da50a88fde85a0e29cd315d054243b6482317d341b0f089b0fcbe4ce01501a04669bc49869c549d847fd5f53860a0451629a3342cc1" +
                "ead484596bd0e896af2f016709e649e11403b0cb62fd31e63acba9b24cb7823c82fd1973077bc2549e4b66d4f207c374ac28daf420c6f2" +
                "0c13365c75359a",
        )
    }

    @Test
    fun losVectoresSonLosDeBouncyCastle() {
        val obtenidos = ENTRADAS.map { (clave, nonce, aad, datos) ->
            hex(blockGcm(SerpentEngine(), true, clave.copyOf(), nonce, aad, datos))
        }
        assertEquals(SELLADOS, obtenidos)
        // And they open again with the oracle.
        ENTRADAS.zip(obtenidos).forEach { (e, s) ->
            val sellado = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            assertEquals(hex(e[3]), hex(blockGcm(SerpentEngine(), false, e[0].copyOf(), e[1], e[2], sellado)))
        }
    }
}
