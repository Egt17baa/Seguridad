// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File

/**
 * 3.0, part 1 (task 1.7 bis; the director's plan, B.3 point 9): Licencias reads every text of `assets/licenses/`, the
 * NOTICE and the GPL included, as plain text, with a size cap and strict UTF-8; a text over the cap or not valid UTF-8
 * shows nothing (the button stays off) instead of a broken or truncated text.
 */
class LicenseTextTest {
    @Test
    fun leeElTextoTalCual() {
        assertEquals("Clavero — GPL-3.0-only\n", readLicenseText(ByteArrayInputStream("Clavero — GPL-3.0-only\n".toByteArray())))
    }

    @Test
    fun unTextoPorEncimaDelTopeNoSeMuestra() {
        val atCap = ByteArray(LICENSE_TEXT_MAX_BYTES) { 'a'.code.toByte() }
        assertEquals(LICENSE_TEXT_MAX_BYTES, readLicenseText(ByteArrayInputStream(atCap)).length)
        assertEquals("", readLicenseText(ByteArrayInputStream(atCap + 'a'.code.toByte())))
    }

    @Test
    fun unTextoQueNoEsUtf8NoSeMuestra() {
        assertEquals("", readLicenseText(ByteArrayInputStream(byteArrayOf('a'.code.toByte(), 0xC3.toByte()))))
        assertEquals("", readLicenseText(ByteArrayInputStream(byteArrayOf(0xFF.toByte(), 'a'.code.toByte()))))
    }

    @Test
    fun cadaTextoDeLaAppCabeYSeLee() {
        val dir = generateSequence(File(".").absoluteFile) { it.parentFile }
            .map { File(it, "app/src/main/assets/licenses") }.first { it.isDirectory }
        val names = dir.listFiles()!!.map { it.name }.toSet()
        assertTrue("the GPL and the NOTICE are there", "gpl-3.0.txt" in names && "notice.txt" in names)
        for (f in dir.listFiles()!!) {
            assertTrue("${f.name} fits under the cap with room to spare", f.length() * 2 < LICENSE_TEXT_MAX_BYTES)
            assertEquals(f.name, f.readText(), readLicenseText(f.inputStream()))
        }
    }
}
