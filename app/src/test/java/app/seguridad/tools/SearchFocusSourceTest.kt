// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 2.1.3 (owner, 8-12-2026): opening the vault does not put the focus on «Buscar»; the user decides when to search. */
class SearchFocusSourceTest {
    private fun mainRoot(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            val f = File(dir, "app/src/main/java")
            if (f.isDirectory) return f
            val g = File(dir, "src/main/java")
            if (g.isDirectory) return g
            dir = dir.parentFile
        }
        error("app/src/main/java not found")
    }

    @Test
    fun vaultListDoesNotFocusSearchOnOpen() {
        val src = File(mainRoot(), "app/seguridad/ui/screens/VaultList.kt").readText()
        // Only the search item: a dialog of this file may focus its own field.
        val search = src.substringAfter("item(key = \"search\")", "").substringBefore("item(key = ")
        assertTrue("the search item is where the test looks", "SEARCH_LABEL" in search)
        assertFalse("the search field must not request the focus", "requestFocus" in search)
        assertFalse("the search field must not hold a FocusRequester", "focusRequester" in search || "FocusRequester" in search)
        assertFalse("no opening is remembered to focus the search", "focusedOpening" in src)
    }
}
