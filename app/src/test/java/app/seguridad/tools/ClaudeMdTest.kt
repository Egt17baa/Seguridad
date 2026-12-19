// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.0, part 0 (task 0.1): CLAUDE.md carries Doctor Rust PhD and the primitives and licences rules (O-2, O-3; O-2 replaced by O-8 of the GPLv3 opinion in task 1.7 bis). */
class ClaudeMdTest {
    private fun claudeMd(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val f = File(dir, "CLAUDE.md")
            if (f.isFile && File(dir, "app/src/main/java").isDirectory) return f
            dir = dir.parentFile
        }
        error("CLAUDE.md not found")
    }

    @Test
    fun lasReglasDeLa30EstanEscritas() {
        val text = claudeMd().readText()
        for (needle in listOf(
            "Doctor Rust PhD",
            "«Revisión Doctor Rust PhD»",
            "Nada de criptografía propia: ningún algoritmo, modo ni construcción inventados.",
            "Unicode-3.0",
            // 3.0, task 1.7 bis (O-8 of the GPLv3 opinion): the rule of the app's licence and its dependencies.
            "**Licencia de la app y de sus dependencias**",
            "GPL-2.0-only, AGPL, SSPL, CDDL, EPL o EUPL",
        )) {
            assertTrue("CLAUDE.md must contain: $needle", needle in text)
        }
    }
}
