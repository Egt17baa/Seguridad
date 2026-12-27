// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 3.0, P6-1 of the review of P.6: scripts/publicar/reproducir.sh with a Gradle, a cargo and a check of the .so that say what they
 * are told, so it runs in every CI. The real compilation, in the job reproducible.
 */
class ReproducirTest {
    @get:Rule val tmp = TemporaryFolder()

    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, ".github/workflows/build-apk.yml").isFile }
    private val real = File(repo, "scripts/publicar/reproducir.sh").readText()

    private fun script(path: String, body: String) = File(tmp.root, path).apply {
        parentFile!!.mkdirs()
        writeText("#!/usr/bin/env bash\n" + body.replace('¤', '$') + "\n")
        assertTrue(setExecutable(true))
    }

    private fun apk(name: String, code: String, so: String = "good") = File(tmp.root, name).apply {
        ZipOutputStream(outputStream()).use { z ->
            for ((n, d) in listOf("classes.dex" to code) + listOf("arm64-v8a", "armeabi-v7a", "x86_64").map { "lib/$it/libclavero_nucleo.so" to so }) {
                z.putNextEntry(ZipEntry(n).apply { time = 315_532_800_000L })
                z.write(d.toByteArray())
                z.closeEntry()
            }
        }
    }

    /** The code, what it says and what the fake Gradle saw. [so]: what its .so carry; [paths]: what the .so of the control carries. */
    private fun reproduce(script: String, same: Boolean = true, so: String = "good", paths: String = "PATHS", control: Boolean = true, jdk: List<String> = pinned, home: Boolean = false, vararg args: String): Triple<Int, String, List<String>> {
        tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
        script("tools/scripts/publicar/reproducir.sh", "").writeText(script)
        File(repo, "scripts/publicar/comparar-apk.py").copyTo(File(tmp.root, "tools/scripts/publicar/comparar-apk.py"))
        // RO-2 of the review of P.8: a comparar-apk.py whose own control fails.
        if (!control) File(tmp.root, "tools/scripts/publicar/comparar-apk.py").apply { writeText("import sys\nif '--control' in sys.argv: sys.exit(1)\n" + readText()) }
        script("tools/scripts/nucleo/comprobar-so.sh", "if grep -q PATHS \"¤1\"; then echo 'carries the path of CARGO_HOME' >&2; exit 1; fi\n! grep -q bad \"¤1\"")
        val input = apk("sin-firmar.apk", "code", so)
        val compiled = apk("compiled.apk", if (same) "code" else "another", so)
        script(
            "code/Clavero-9.8.7/gradlew",
            """
            echo "¤CARGO_HOME|¤GRADLE_USER_HOME|¤(ls -A "¤CARGO_HOME" "¤GRADLE_USER_HOME" | grep -v ':¤' | tr -d '\n')|¤PWD|¤*" >> "¤SEEN"
            case "¤*" in *assembleRelease*) mkdir -p app/build/outputs/apk/release; cp "¤COMPILED" app/build/outputs/apk/release/app-release-unsigned.apk ;; esac
            """.trimIndent(),
        )
        File(repo, "scripts/gradle-complementos.sh").copyTo(File(tmp.root, "code/Clavero-9.8.7/scripts/gradle-complementos.sh"))
        File(tmp.root, "code/Clavero-9.8.7/nucleo").mkdirs()
        File(tmp.root, "code/Clavero-9.8.7/sdk-versions.properties").writeText("# x\njdkVersion=21.0.1.2+3\n")
        // As the real one: its properties, by the error output.
        fun java(path: String, jdk: List<String>) = script(
            path, "[ \"¤*\" = '-XshowSettings:properties -version' ] || exit 9\ncat >&2 << 'FIN'\nPicked up JAVA_TOOL_OPTIONS: -Dx=y\n    java.runtime.version = ${jdk[1]}\n    java.vendor = ${jdk[0]}\n" +
                (if (jdk[2].isEmpty()) "" else "    java.vendor.version = ${jdk[2]}\n") + "FIN",
        )
        // With JAVA_HOME, gradlew takes that one and not the one of the PATH.
        java("bin/java", if (home) (if (jdk == pinned) ubuntu else pinned) else jdk)
        if (home) java("home/bin/java", jdk)
        script("bin/cargo", "while [ ¤# -gt 0 ]; do [ \"¤1\" != -o ] || o=\"¤2\"; shift; done\nmkdir -p \"¤o/arm64-v8a\"; echo $paths > \"¤o/arm64-v8a/libclavero_nucleo.so\"")
        assertEquals(0, ProcessBuilder("tar", "-czf", "../fuentes.tar.gz", "Clavero-9.8.7").directory(File(tmp.root, "code")).start().waitFor())
        val log = File(tmp.root, "log.txt")
        val seen = File(tmp.root, "seen.txt")
        val p = ProcessBuilder("bash", File(tmp.root, "tools/scripts/publicar/reproducir.sh").path, File(tmp.root, "fuentes.tar.gz").path, input.path, File(tmp.root, "new").path, *args)
            .directory(tmp.root).redirectErrorStream(true).redirectOutput(log).apply {
                environment() += mapOf(
                    "PATH" to "${File(tmp.root, "bin")}:${System.getenv("PATH")}", "SEEN" to seen.path, "COMPILED" to compiled.path, "GITHUB_STEP_SUMMARY" to File(tmp.root, "summary.md").path,
                    "CARGO_HOME" to File(tmp.root, "machine/cargo").path, "GRADLE_USER_HOME" to File(tmp.root, "machine/gradle").path, "ESPERA" to "0",
                )
                environment().remove("JAVA_HOME")
                if (home) environment()["JAVA_HOME"] = File(tmp.root, "home").path
            }.start()
        assertTrue("it does not end", p.waitFor(120, TimeUnit.SECONDS))
        return Triple(p.exitValue(), log.readText(), if (seen.isFile) seen.readLines() else emptyList())
    }

    private val pinned = listOf("Eclipse Adoptium", "21.0.1.2+3-LTS", "Temurin-21.0.1.2+3")
    private val ubuntu = listOf("Ubuntu", "21.0.1+9-Ubuntu-1", "")

    /** B-2 of the review of the JDK: it compiles with the pinned one, or with another only if it is asked for, and says which. */
    private fun jdkProblems(script: String): List<String> {
        val problems = mutableListOf<String>()
        fun check(what: String, passes: Boolean, jdk: List<String>, home: Boolean, vararg args: String) {
            val (code, text, seen) = reproduce(script, jdk = jdk, home = home, args = args)
            if ((code == 0) != passes || seen.isNotEmpty() != passes) problems += "$what, JAVA_HOME $home: $code, $text"
            val says = "${jdk[0]} ${jdk[1]}"
            if (passes && code == 0 && (says !in text || says !in File(tmp.root, "summary.md").readText() || ("--otro-jdk" in text) != args.isNotEmpty())) problems += "$what does not say its JDK: $text"
        }
        for (home in listOf(false, true)) {
            check("the pinned one", true, pinned, home)
            check("another one", false, ubuntu, home)
            check("another version", false, listOf("Eclipse Adoptium", "21.0.1+3-LTS", "Temurin-21.0.1+3"), home)
            check("another one, asked for", true, ubuntu, home, "--otro-jdk")
            // The gate of the tag compares two: with the same one it would say nothing.
            check("another one asked for, and it is the pinned one", false, pinned, home, "--otro-jdk")
        }
        check("another argument", false, pinned, false, "--otro")
        return problems
    }

    @Test fun itCompilesWithThePinnedJdkOrSaysWhichOne() {
        assertEquals(emptyList<String>(), jdkProblems(real))
        for ((from, to) in listOf("java=\"\${JAVA_HOME:+\$JAVA_HOME/bin/}java\"" to "java=java", "= \"Temurin-\$fijado\"" to "!= x")) {
            assertTrue(from, from in real)
            assertTrue(from, jdkProblems(real.replace(from, to)).isNotEmpty())
        }
    }

    /** What [script] does wrong. */
    private fun problems(script: String): List<String> {
        val problems = mutableListOf<String>()
        val (code, text, seen) = reproduce(script)
        if (code != 0 || "el archivo de fuentes da el mismo APK con el JDK Eclipse Adoptium" !in text) problems += "the same APK: $code, $text"
        val new = File(tmp.root, "new").path
        val before = "$new/cargo|$new/gradle||$new/codigo|"
        if (seen != listOf("${before}help --no-daemon", "$before:app:assembleRelease --no-daemon --no-build-cache")) problems += "Gradle: $seen"
        reproduce(script, same = false).let { (c, t) ->
            if (c != 1 || "«classes.dex»" !in t || "no da el mismo APK" !in t) problems += "another APK: $c, $t"
            if ("NO son el mismo archivo" !in File(tmp.root, "summary.md").readText()) problems += "the summary does not say it"
        }
        reproduce(script, so = "bad").let { (c, t) -> if (c != 1) problems += "a .so that does not pass: $c, $t" }
        reproduce(script, paths = "good").let { (c, t) -> if (c != 1 || "no rechaza una .so con las rutas" !in t) problems += "the control of the paths: $c, $t" }
        reproduce(script, control = false).let { (c, t) -> if (c != 1 || "no ve lo que tiene que ver" !in t) problems += "the control of the comparison: $c, $t" }
        return problems
    }

    @Test fun onlyTheSameApkFromTheSourceArchivePasses() {
        assertEquals(emptyList<String>(), problems(real))
        for ((from, to) in listOf(
            "| tee \"\$carpeta/comparacion.txt\" || codigo=1" to "| tee \"\$carpeta/comparacion.txt\" || true",
            "comparar-apk.py\" \"\$sin\" \"\$carpeta/Clavero-recompilado.apk\"" to "comparar-apk.py\" \"\$sin\" \"\$sin\"",
            "cp app/build/outputs/apk/release/app-release-unsigned.apk" to "cp \"\$sin\"",
            "export CARGO_HOME=\"\$carpeta/cargo\" GRADLE_USER_HOME=\"\$carpeta/gradle\"\n" to "",
            "export CARGO_HOME=\"\$carpeta/cargo\" GRADLE" to "export GRADLE",
            " --no-build-cache" to "", "--no-build-cache" to "--build-cache",
            "libclavero_nucleo.so\" || codigo=1" to "libclavero_nucleo.so\" || true",
            "for abi in arm64-v8a armeabi-v7a x86_64" to "for abi in",
            "[ \"\$codigo\" -eq 0 ] ||" to "true ||",
            "|| falla \"comparar-apk.py no ve" to "|| echo \"comparar-apk.py no ve",
            "    falla \"comprobar-so.sh no rechaza" to "    echo \"comprobar-so.sh no rechaza",
        )) {
            // In the code, not in the comments of the head.
            val at = real.indexOf("set -euo pipefail")
            assertTrue(from, real.indexOf(from, at) >= 0)
            assertTrue("$from -> $to", problems(real.substring(0, at) + real.substring(at).replaceFirst(from, to)).isNotEmpty())
        }
    }
}
