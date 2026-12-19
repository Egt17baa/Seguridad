// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GeneratorAndChecksTest {
    @Test fun `password has every chosen type and only allowed characters`() {
        repeat(200) {
            val p = generatePassword(PasswordOptions(length = 12, excludeAmbiguous = true))!!
            assertEquals(12, p.length)
            assertTrue(p.any { it in LOWER } && p.any { it in UPPER } && p.any { it in DIGITS } && p.any { it in SYMBOLS })
            assertTrue(p.none { it in AMBIGUOUS })
        }
        val digitsOnly = generatePassword(PasswordOptions(length = 10, lower = false, upper = false, symbols = false))!!
        assertTrue(digitsOnly.all { it.isDigit() })
        assertNull(generatePassword(PasswordOptions(lower = false, upper = false, digits = false, symbols = false)))
    }

    @Test fun `entropy and strength`() {
        assertEquals(20 * (Math.log((26 + 26 + 10 + SYMBOLS.length).toDouble()) / Math.log(2.0)), passwordEntropy(PasswordOptions()), 1e-9)
        assertEquals(6 * 12.925, passphraseEntropy(7776, PassphraseOptions(words = 6)), 0.01)
        assertEquals(Strength.WEAK, strength(40.0))
        assertEquals(Strength.VERY_STRONG, strength(130.0))
    }

    @Test fun `bundled word list is the EFF large list`() {
        // Run from app/ (Gradle Android tests) or from jvm-check/.
        val file = listOf("src/main/assets", "../app/src/main/assets").map { File(it, "eff_large_wordlist.txt") }.first { it.exists() }
        val words = file.readLines().filter { it.isNotBlank() }
        assertEquals(7776, words.size)
        assertEquals(7776, words.toSet().size)
        val phrase = generatePassphrase(words, PassphraseOptions(words = 5, separator = " ", addNumber = true))
        assertEquals(6, phrase.split(" ").size)
    }

    /**
     * 2.1.2, R-31: what the KDoc of passphraseEntropy says of the EFF list. Exactly four words carry a «-», and no piece of
     * them but «down» and «shirt» is a word on its own, so a phrase with the «-» separator is read back in one way only.
     */
    @Test fun `the EFF words with a hyphen never make two phrases the same`() {
        val file = listOf("src/main/assets", "../app/src/main/assets").map { File(it, "eff_large_wordlist.txt") }.first { it.exists() }
        val words = file.readLines().filter { it.isNotBlank() }.toSet()
        assertEquals(setOf("drop-down", "felt-tip", "t-shirt", "yo-yo"), words.filter { '-' in it }.toSet())
        for (piece in listOf("drop", "felt", "tip", "t", "yo")) assertTrue(piece, piece !in words)
        val phrase = generatePassphrase(listOf("t-shirt", "yo-yo", "drop-down", "felt-tip"), PassphraseOptions(words = 4))
        // It looks like 8 words; the bits are those of the 4 drawn (2 each from a list of 4).
        assertEquals(8, phrase.split("-").size)
        assertEquals(8.0, passphraseEntropy(4, PassphraseOptions(words = 4)), 1e-9)
    }

    // The HTTP side (only the 5-character prefix is sent) is tested with the network client.
    @Test fun `sha1 of a password and range counts, ignoring padding`() {
        // SHA-1("password") = 5BAA61E4C9B93F3F0682250B6CF8331B7EE68FD8
        val hash = sha1HexChars("password".toCharArray())
        assertEquals("5BAA61E4C9B93F3F0682250B6CF8331B7EE68FD8", String(hash))
        val body = "0018A45C4D1DEF81644B54AB7F969B88D65:0\r\n1E4C9B93F3F0682250B6CF8331B7EE68FD8:9659365\r\n"
        // The suffix as a view of the CharArray (CIFRADO-1: no String of the hash), and as a String.
        assertEquals(9659365, pwnedCount(body, java.nio.CharBuffer.wrap(hash, 5, hash.size - 5)))
        assertEquals(9659365, pwnedCount(body, String(hash).drop(5).lowercase()))
        assertEquals(0, pwnedCount("0018A45C4D1DEF81644B54AB7F969B88D65:0", "0018A45C4D1DEF81644B54AB7F969B88D65"))
    }
}
