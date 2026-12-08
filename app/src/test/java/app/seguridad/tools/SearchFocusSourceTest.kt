package app.seguridad.tools

import org.junit.Assert.assertFalse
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
        assertFalse("VaultList must not request the focus", "requestFocus" in src)
        assertFalse("VaultList must not track a focused opening", "focusedOpening" in src)
        assertFalse("VaultList must not hold a FocusRequester", "FocusRequester" in src)
    }
}
