// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import app.seguridad.crypto.CryptoFailure
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.SecureRandom

/** Review of task 2.6 (3.0), B-2: the vault's JSON in the open never outlives its sealing, whatever happens. */
class SealDataTest {
    private val file = VaultFile(
        format = VaultFile.FORMAT, version = VaultFile.VERSION, kdf = VaultKdf(8, 1, 1), salt = "AAAAAAAAAAAAAAAAAAAAAA==", wrappedKey = "", data = "",
        masterCheckedAt = 1, revision = 1,
    )

    private fun wiped(what: String, seal: (ByteArray) -> Unit) {
        val plain = "the entries".toByteArray()
        seal(plain)
        assertArrayEquals(what, ByteArray(plain.size), plain)
    }

    @Test fun sealDataWipesTheEntriesAlsoWhenItFails() {
        wiped("sealed") { sealData(file, ByteArray(32), it, SecureRandom()) }
        wiped("a key of 31 bytes") { assertThrows(CryptoFailure::class.java) { sealData(file, ByteArray(31), it, SecureRandom()) } }
        val broken = object : SecureRandom() {
            override fun nextBytes(bytes: ByteArray) = throw IllegalStateException("no randomness")
        }
        wiped("no nonce") { assertThrows(IllegalStateException::class.java) { sealData(file, ByteArray(32), it, broken) } }
    }
}
