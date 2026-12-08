package app.seguridad.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 3.0, part 0 (task 0.8, O-4 of the Abogado): every crate in the core's .so is attributed in the same PR it enters, in
 * NOTICE (the «--- crates ---» block that checkCrateLicenses compares with `cargo metadata`) and in Licencias, with the
 * Rust standard library and the pieces of the NDK.
 */
class CrateLicensesTest {
    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, "nucleo/Cargo.toml").isFile }

    private fun read(path: String) = File(repo, path).readText()

    private fun crates(): List<Triple<String, String, String>> {
        val notice = read("NOTICE")
        assertTrue("NOTICE has the crates block", "--- crates ---\n" in notice && "\n--- fin de crates ---" in notice)
        return notice.substringAfter("--- crates ---\n").substringBefore("\n--- fin de crates ---").lines().map {
            val (name, version, licence) = it.split(" ", limit = 3)
            Triple(name, version, licence)
        }
    }

    @Test
    fun cadaCrateEstaEnLicencias() {
        val screen = read("app/src/main/java/app/seguridad/ui/screens/LicensesScreen.kt")
        assertTrue("Biblioteca estándar de Rust" in screen)
        assertTrue("libunwind" in screen && "LLVM-exception" in screen)
        val list = crates()
        assertTrue("the part 0 crates are there", list.any { it.first == "jni" } && list.any { it.first == "zeroize" })
        for ((name, _, licence) in list) {
            assertTrue("$name is named in Licencias", Regex("""\b${Regex.escape(name)}\b""").containsMatchIn(screen))
            assertTrue("$name: licence $licence allowed (O-2)", licence in setOf("Apache-2.0", "Apache-2.0 WITH LLVM-exception", "MIT", "BSD-2-Clause", "BSD-3-Clause", "ISC", "Unicode-3.0"))
        }
    }

    @Test
    fun losAvisosMitEstanEnLaApp() {
        val mit = read("app/src/main/assets/licenses/mit-rust.txt")
        for ((name, _, licence) in crates()) {
            if (licence == "MIT") assertTrue("$name has its MIT notice", Regex("""(?m)^${Regex.escape(name)}: Copyright""").containsMatchIn(mit))
        }
        assertTrue("Permission is hereby granted, free of charge" in mit)
        assertTrue("THE SOFTWARE IS PROVIDED \"AS IS\"" in mit)
    }

    @Test
    fun laListaEsLaDeCargo() {
        // The same order and format as scripts/nucleo/licencias-crates.sh (sorted by name and version).
        val list = crates()
        assertEquals(list.sortedWith(compareBy({ it.first }, { it.second })), list)
        val gradle = read("gradle/nucleo.gradle.kts")
        assertTrue("checkCrateLicenses compares NOTICE with the script", "checkCrateLicenses" in gradle && "licencias-crates.sh" in gradle)
        // I-2 of the branch review of part 0: `check` alone is never run, so the CI and CLAUDE.md name the task.
        val ci = read(".github/workflows/build-apk.yml")
        assertTrue("the CI runs checkCrateLicenses", Regex("""run: \./gradlew [^\n]*:app:checkCrateLicenses""").containsMatchIn(ci))
        assertTrue("CLAUDE.md runs checkCrateLicenses", Regex("""\./gradlew [^\n]*:app:checkCrateLicenses""").containsMatchIn(read("CLAUDE.md")))
    }

    /** O-1 to O-3 and O-5 of the licence gate: what cargo deny does not see (the standard library and the NDK). */
    @Test
    fun laBibliotecaEstandarYElNdkEstanAtribuidos() {
        val notice = read("NOTICE")
        val screen = read("app/src/main/java/app/seguridad/ui/screens/LicensesScreen.kt")
        val mit = read("app/src/main/assets/licenses/mit-rust.txt")
        for (std in listOf("addr2line", "adler2", "gimli", "hashbrown", "libc", "miniz_oxide", "object", "rustc-demangle", "compiler_builtins")) {
            assertTrue("$std named in NOTICE", Regex("""\b${Regex.escape(std)}\b""").containsMatchIn(notice))
            assertTrue("$std named in Licencias", Regex("""\b${Regex.escape(std)}\b""").containsMatchIn(screen))
        }
        assertTrue("compiler_builtins has its MIT notice", Regex("""(?m)^compiler_builtins\b.*Copyright""").containsMatchIn(mit))
        assertTrue("libm has its MIT notice", Regex("""(?m)^libm\b.*Copyright""").containsMatchIn(mit) && "Sun Microsystems" in mit)
        val unicode = read("app/src/main/assets/licenses/unicode-3.0.txt")
        assertTrue("the Unicode-3.0 text", "UNICODE LICENSE V3" in unicode && "Unicode, Inc." in unicode)
        assertTrue("Licencias links it", "\"unicode-3.0.txt\"" in screen && "Unicode-3.0" in notice)
        val llvm = read("app/src/main/assets/licenses/llvm-ndk.txt")
        assertTrue("the LLVM exceptions", "LLVM Exceptions to the Apache 2.0 License" in llvm)
        assertTrue("the legacy NCSA notice", "Copyright (c) 2003-2019 University of Illinois at Urbana-Champaign." in llvm)
        assertTrue("the compiler-rt notice", "The compiler_rt library is dual licensed" in llvm)
        assertTrue("Licencias links it", "\"llvm-ndk.txt\"" in screen)
    }

    /** R-3 of the licence gate: a new toolchain or NDK fails here until NOTICE, Licencias and the texts are reviewed. */
    @Test
    fun laVersionDeRustYDelNdkEsLaFijada() {
        val rust = Regex("""channel = "([0-9.]+)"""").find(read("nucleo/rust-toolchain.toml"))!!.groupValues[1]
        val ndk = Regex("""val nucleoNdkFijado = "([0-9.]+)"""").find(read("gradle/nucleo.gradle.kts"))!!.groupValues[1]
        val notice = read("NOTICE")
        val screen = read("app/src/main/java/app/seguridad/ui/screens/LicensesScreen.kt")
        assertTrue("NOTICE names Rust $rust", "Rust $rust" in notice)
        assertTrue("Licencias names Rust $rust", "Biblioteca estándar de Rust $rust" in screen)
        assertTrue("mit-rust.txt names Rust $rust", "Rust $rust" in read("app/src/main/assets/licenses/mit-rust.txt"))
        assertTrue("unicode-3.0.txt names Rust $rust", "Rust $rust" in read("app/src/main/assets/licenses/unicode-3.0.txt"))
        assertTrue("NOTICE names the NDK $ndk", "NDK $ndk" in notice)
        assertTrue("llvm-ndk.txt is from the NDK $ndk", "NDK $ndk" in read("app/src/main/assets/licenses/llvm-ndk.txt").lineSequence().first())
    }
}
