// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools.cipher

import app.seguridad.crypto.Aead
import app.seguridad.crypto.Secret
import app.seguridad.crypto.decryptStream
import app.seguridad.crypto.decryptText
import app.seguridad.crypto.inspectText
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import app.seguridad.oraculo.crypto.Aead as OAead
import app.seguridad.oraculo.crypto.KdfParams as OKdfParams
import app.seguridad.oraculo.crypto.Secret as OSecret
import app.seguridad.oraculo.crypto.encryptStream as oEncryptStream
import app.seguridad.oraculo.crypto.encryptText as oEncryptText

/**
 * 3.0, part 1, task 1.8 bis (the owner's decision, 9-12-2026): «Cifrar texto» and «Cifrar archivos» offer four ciphers
 * for new things; what the other two encrypted is still read. The screen's own code is in PlatformSourcesTest.
 */
class OfferedCiphersTest {
    @Test fun `the ciphers offered for new things, in their order`() {
        assertEquals(listOf(Aead.AES_256_GCM, Aead.CHACHA20_POLY1305, Aead.CAMELLIA_256_GCM, Aead.CASCADE), OFFERED_CIPHERS)
        assertTrue(Aead.entries.containsAll(OFFERED_CIPHERS))
        assertTrue(Aead.AES_256_GCM in OFFERED_CIPHERS)
    }

    @Test fun `a cipher that is not offered becomes AES-256, an offered one stays`() {
        val expected = mapOf(
            Aead.AES_256_GCM to Aead.AES_256_GCM,
            Aead.CHACHA20_POLY1305 to Aead.CHACHA20_POLY1305,
            Aead.TWOFISH_256_GCM to Aead.AES_256_GCM,
            Aead.SERPENT_256_GCM to Aead.AES_256_GCM,
            Aead.CAMELLIA_256_GCM to Aead.CAMELLIA_256_GCM,
            Aead.CASCADE to Aead.CASCADE,
        )
        assertEquals(expected, Aead.entries.associateWith(::offeredOrAes))
    }

    @Test fun `only the Cascada says that it is slower, and only for files that it can take long`() {
        assertEquals("Más lenta que las demás opciones.", cipherNote(Aead.CASCADE, forFiles = false))
        assertEquals(
            "Más lenta que las demás opciones. Con archivos grandes puede tardar bastante.",
            cipherNote(Aead.CASCADE, forFiles = true),
        )
        for (alg in Aead.entries - Aead.CASCADE) {
            assertNull(alg.name, cipherNote(alg, forFiles = false))
            assertNull(alg.name, cipherNote(alg, forFiles = true))
        }
    }

    /** Written by the code of v2.1.2 (the oracle), as what a user already has; read by today's code. */
    @Test fun `lo retirado se sigue leyendo`() {
        val fast = OKdfParams(1024, 1, 1)
        val password = "contraseña de prueba"
        val key = ByteArray(32) { (it * 7 + 1).toByte() }
        val text = "Texto de prueba: ñandú, 文字, 😀"
        val file = ByteArray(70_000) { (it * 31 + 7).toByte() } // More than one record of the stream.
        for ((old, alg) in listOf(OAead.TWOFISH_256_GCM to Aead.TWOFISH_256_GCM, OAead.SERPENT_256_GCM to Aead.SERPENT_256_GCM)) {
            for (raw in listOf(false, true)) {
                val case = "${alg.name}, raw key: $raw"
                fun oldSecret() = if (raw) OSecret.RawKey(key.copyOf()) else OSecret.Password(password.toCharArray())
                fun secret() = if (raw) Secret.RawKey(key.copyOf()) else Secret.Password(password.toCharArray())

                val token = oEncryptText(text, oldSecret(), old, fast)
                assertTrue(case, token.startsWith("SG1:"))
                assertEquals(case, alg to raw, inspectText(token))
                assertEquals(case, text, decryptText(token, secret()))

                val sealed = ByteArrayOutputStream()
                oEncryptStream(ByteArrayInputStream(file), sealed, "nota.txt", oldSecret(), old, fast)
                val out = ByteArrayOutputStream()
                assertEquals(case, "nota.txt", decryptStream(ByteArrayInputStream(sealed.toByteArray()), out, secret()))
                assertArrayEquals(case, file, out.toByteArray())
            }
        }
    }
}
