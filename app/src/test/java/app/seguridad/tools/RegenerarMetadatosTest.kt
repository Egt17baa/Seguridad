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

/**
 * 3.0, task P.4: scripts/regenerar-metadatos.sh sees a sum that is missing, left over or different. On a repository of its own
 * whose gradlew is a fake that, as Gradle does, only adds to what the file already has.
 */
class RegenerarMetadatosTest {
    @get:Rule val tmp = TemporaryFolder()

    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, ".github/workflows/build-apk.yml").isFile }
    private val script = File(repo, "scripts/regenerar-metadatos.sh").readText()
    private val files = listOf("gradle/verification-metadata.xml", "jvm-check/gradle/verification-metadata.xml")

    private fun run(dir: File, vararg command: String): Pair<Int, String> {
        val out = File(tmp.root, "out.txt")
        val p = ProcessBuilder(*command).directory(dir).redirectErrorStream(true).redirectOutput(out).apply {
            environment().apply { put("JAVA_HOME", File(tmp.root, "jdk").path); put("GIT_CONFIG_GLOBAL", "/dev/null"); put("TMPDIR", tmp.root.path) }
        }.start()
        assertTrue("it does not end", p.waitFor(60, TimeUnit.SECONDS))
        return p.exitValue() to out.readText()
    }

    private fun executable(path: String, body: String) = File(tmp.root, path).apply {
        parentFile!!.mkdirs()
        writeText("#!/usr/bin/env bash\n$body\n")
        assertTrue(setExecutable(true))
    }

    private fun metadata(vararg sums: String) = "<v>\n   <components>\n" + sums.joinToString("") { "      <c $it/>\n" } + "   </components>\n</v>\n"

    /** The script on a repository that has [app] and [jvm]; Gradle finds the sums a and b in each one. */
    private fun regenerate(app: String, jvm: String, java: String = "21.0.9", fails: String = ""): Pair<Int, String> {
        val dir = File(tmp.root, "repo").apply { deleteRecursively(); mkdirs() }
        File(tmp.root, "result").deleteRecursively()
        executable("jdk/bin/java", "echo 'openjdk version \"$java\"' >&2")
        executable(
            "repo/gradlew",
            """
            f=gradle/verification-metadata.xml; [ "${'$'}1" != -p ] || f="${'$'}2/${'$'}f"
            [ "${'$'}f" != "$fails" ] || exit 1
            [ -n "${'$'}GRADLE_USER_HOME" ] && [ ! -e "${'$'}GRADLE_USER_HOME" ] || exit 7
            for s in a b; do grep -q "<c ${'$'}s/>" "${'$'}f" || sed -i "s|^   </components>|      <c ${'$'}s/>\\n&|" "${'$'}f"; done
            """.trimIndent(),
        )
        for ((f, text) in files.zip(listOf(app, jvm))) File(dir, f).apply { parentFile!!.mkdirs(); writeText(text) }
        File(dir, "scripts").mkdirs()
        File(dir, "scripts/regenerar-metadatos.sh").writeText(script)
        for (c in listOf("init -q", "add .", "-c user.name=x -c user.email=x@example.invalid commit -q -m x")) {
            val (code, text) = run(dir, "git", *c.split(" ").toTypedArray())
            assertEquals(text, 0, code)
        }
        return run(dir, "bash", "scripts/regenerar-metadatos.sh", File(tmp.root, "result").path)
    }

    @Test fun aMissingLeftOverOrChangedSumFails() {
        val good = metadata("a", "b")
        regenerate(good, good).let { (code, text) -> assertEquals(text, 0, code) }
        for ((what, bad) in listOf("missing" to metadata("a"), "left over" to metadata("a", "b", "invented"), "changed" to metadata("a", "other"))) {
            for ((app, jvm) in listOf(bad to good, good to bad)) {
                val (code, text) = regenerate(app, jvm)
                assertEquals("$what: $text", 1, code)
                assertTrue(text, "no es el que sale de cero" in text)
            }
        }
        // What could not be compared is not a difference, nor an OK.
        val (code, text) = regenerate(good, good, java = "17.0.9")
        assertEquals(text, 2, code)
        assertTrue(text, "hace falta el JDK 21" in text)
        for (f in files) regenerate(good, good, fails = f).let { (c, t) -> assertEquals(t, 2, c); assertTrue(t, "no se ha comparado" in t) }
    }

    @Test fun itRunsTheCommandsOfTheReadme() {
        fun commands(text: String) = Regex("""(?m)^GRADLE_USER_HOME=(?:\$\(mktemp -d\)|"[^"]+") (\./gradlew (?:.*\\\n)*.*?)(?: \|\| falla .*)?$""").findAll(text).map { it.groupValues[1].replace(Regex("""\\?\s+"""), " ") }.toList()
        val readme = commands(File(repo, "README.md").readText())
        assertEquals(2, readme.size)
        assertEquals(readme, commands(script))
    }
}
