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

/** 3.0, part P: scripts/gradle-complementos.sh tries again only a download that failed, with a gradlew that is a fake. */
class ComplementosTest {
    @get:Rule val tmp = TemporaryFolder()

    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, ".github/workflows/build-apk.yml").isFile }

    // As Gradle 9.9.3 says it (run 184 of the CI).
    private val notFound = "Plugin [id: 'com.github.jk1.dependency-license-report', version: '3.1.6', apply: false] was not found in any of the following sources:"

    /** The code, what it says and what gradlew was asked, one line each time; [says]: what it says in each try, null if it goes well. */
    private fun run(vararg says: String?): Triple<Int, String, List<String>> {
        val dir = File(tmp.root, "repo").apply { deleteRecursively() }
        File(dir, "scripts").mkdirs()
        File(repo, "scripts/gradle-complementos.sh").copyTo(File(dir, "scripts/gradle-complementos.sh"))
        for ((i, text) in says.withIndex()) if (text != null) File(dir, "says.${i + 1}").writeText(text + "\n")
        File(dir, "gradlew").apply {
            writeText("#!/usr/bin/env bash\ncd \"\$(dirname \"\$0\")\"\necho \"\$*\" >> asked\nn=\$(wc -l < asked)\n[ ! -f \"says.\$n\" ] || { cat \"says.\$n\" >&2; exit 1; }\n")
            assertTrue(setExecutable(true))
        }
        val log = File(tmp.root, "log.txt")
        val p = ProcessBuilder("bash", File(dir, "scripts/gradle-complementos.sh").path).redirectErrorStream(true).redirectOutput(log)
            .apply { environment()["ESPERA"] = "0" }.start()
        assertTrue("it does not end", p.waitFor(60, TimeUnit.SECONDS))
        return Triple(p.exitValue(), log.readText(), File(dir, "asked").readLines())
    }

    @Test fun onlyADownloadIsTriedAgainAndFewTimes() {
        val help = "help --no-daemon"
        assertEquals(listOf(help), run(null).also { assertEquals(it.second, 0, it.first) }.third)
        for (download in listOf(notFound, "> Could not GET 'https://plugins.gradle.org/m2/x.pom'. Received status code 503 from server: Service Unavailable", "> Could not HEAD 'https://plugins.gradle.org/m2/x.jar'.")) {
            assertEquals(listOf(help, help), run(download, null).also { assertEquals(it.second, 0, it.first) }.third)
        }
        // One that is really not there still fails, and says so.
        val (code, text, asked) = run(notFound, notFound, notFound, null)
        assertEquals(text, 1, code)
        assertEquals(List(3) { help }, asked)
        assertTrue(text, notFound in text)
        for (other in listOf(
            "Dependency verification failed for configuration 'classpath'", "$notFound\nDependency verification failed for configuration 'classpath'",
            "e: build.gradle.kts:3:1: Unresolved reference: x", "Execution failed for task ':app:testDebugUnitTest'.", "",
        )) assertEquals(other, listOf(help), run(other, null).also { assertEquals(it.second, 1, it.first) }.third)
    }
}
