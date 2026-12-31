// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebaabort

import app.seguridad.vault.VaultFile
import app.seguridad.vault.writeBackup
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream

/** R81: the program that fa0-10.sh runs on ART. Here, on the JVM, the copies were never broken: this is that it sees one that is. */
class CopiaIdaYVueltaTest {
    @get:Rule val tmp = TemporaryFolder()

    /** The copy of today, changed by [cambia]. */
    private fun rota(cambia: (ByteArray) -> ByteArray): (OutputStream, String, Map<String, File>) -> Unit = { out, boveda, adjuntos ->
        out.write(cambia(ByteArrayOutputStream().also { writeBackup(it, boveda, adjuntos, vaultVersion = VaultFile.VERSION) }.toByteArray()))
    }

    @Test
    fun copiaIdaYVuelta() {
        assertEquals(COPIAS_BIEN, copiaIdaYVuelta(tmp.root))
        assertEquals("nothing is left", emptyList<String>(), tmp.root.list()!!.toList())
        // Cut, broken as in Android 13: the reader refuses it.
        assertEquals("${COPIAS_MAL}16 de 16. La primera, bóveda de 200 y 100, CryptoFailure.", copiaIdaYVuelta(tmp.root, rota { it.copyOf(it.size / 3) }))
        val otra: (OutputStream, String, Map<String, File>) -> Unit = { out, boveda, adjuntos -> writeBackup(out, "$boveda.", adjuntos, vaultVersion = VaultFile.VERSION) }
        assertEquals("${COPIAS_MAL}16 de 16. La primera, bóveda de 200 y 100, otra bóveda.", copiaIdaYVuelta(tmp.root, otra))
        val sin: (OutputStream, String, Map<String, File>) -> Unit = { out, boveda, adjuntos -> writeBackup(out, boveda, adjuntos - adjuntos.keys.last(), vaultVersion = VaultFile.VERSION) }
        assertEquals("${COPIAS_MAL}16 de 16. La primera, bóveda de 200 y 100, otros adjuntos.", copiaIdaYVuelta(tmp.root, sin))
        val vacio: (OutputStream, String, Map<String, File>) -> Unit = { out, boveda, adjuntos -> writeBackup(out, boveda, adjuntos.mapValues { File(tmp.root, "x").apply { writeBytes(ByteArray(3)) } }, vaultVersion = VaultFile.VERSION) }
        assertEquals("${COPIAS_MAL}16 de 16. La primera, bóveda de 200 y 100, otro contenido.", copiaIdaYVuelta(tmp.root, vacio))
    }
}
