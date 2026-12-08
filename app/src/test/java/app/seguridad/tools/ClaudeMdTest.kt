package app.seguridad.tools

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.0, part 0 (task 0.1): CLAUDE.md carries Doctor Rust PhD and the primitives and licences rules (O-2, O-3). */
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
            "GPL, AGPL, LGPL ni MPL",
        )) {
            assertTrue("CLAUDE.md must contain: $needle", needle in text)
        }
    }
}
