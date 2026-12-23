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

/** 3.0, task P.9: scripts/avisos-osv.py, without the network. What OSV says today, in avisos.yml, once a week. */
class AvisosOsvTest {
    @get:Rule val tmp = TemporaryFolder()

    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, ".github/workflows/build-apk.yml").isFile }

    /** -B: nothing is left in scripts/. The proxy is a port where nobody listens: whatever tries to go out fails. */
    private fun python(vararg args: String): Pair<Int, String> {
        val out = File(tmp.root, "out.txt")
        val p = ProcessBuilder("python3", "-I", "-B", *args).directory(tmp.root).redirectErrorStream(true).redirectOutput(out).apply {
            for (v in listOf("https_proxy", "HTTPS_PROXY", "http_proxy", "HTTP_PROXY")) environment()[v] = "http://127.0.0.1:1"
            for (v in listOf("no_proxy", "NO_PROXY", "all_proxy", "ALL_PROXY", "GITHUB_ACTIONS")) environment().remove(v)
        }.start()
        assertTrue("it does not end", p.waitFor(120, TimeUnit.SECONDS))
        return p.exitValue() to out.readText()
    }

    @Test fun itsOwnTestsPass() {
        val (code, text) = python(File(repo, "scripts/test_avisos_osv.py").path)
        assertEquals(text, 0, code)
        assertTrue(text, Regex("""Ran (\d+) tests""").find(text)!!.groupValues[1].toInt() >= 69)
    }

    @Test fun withoutAnAnswerItIsNeverGreen() {
        val (code, text) = python(File(repo, "scripts/avisos-osv.py").path)
        assertEquals(text, 2, code)
        // It read the real files before it asked: the two lists of modules, the workflows and what is accepted.
        assertTrue(text, "Gradle components queried: " in text && "could not run" in text && "version not comparable" !in text)
    }

    @Test fun whatIsAcceptedIsInTheBuildAndSaysWhy() {
        val modules = listOf("gradle/verification-metadata.xml", "jvm-check/gradle/verification-metadata.xml").flatMap { f ->
            Regex("""<component group="([^"]+)" name="([^"]+)" version="([^"]+)"""").findAll(File(repo, f).readText()).map { "${it.groupValues[1]}:${it.groupValues[2]} ${it.groupValues[3]}" }
        }.toSet()
        val accepted = File(repo, "config/avisos-aceptados.txt").readLines().filter { it.isNotBlank() && !it.startsWith("#") }
        assertTrue(accepted.isNotEmpty())
        for (line in accepted) {
            val (id, module, version, expiry, why) = line.split(" ", limit = 5)
            assertTrue(line, Regex("GHSA(-[0-9a-z]{4}){3}").matches(id) && Regex("""\d{4}-\d\d-\d\d""").matches(expiry) && why.length > 20)
            assertTrue(line, "$module $version" in modules)
        }
    }
}
