// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.URLClassLoader

private const val POOL_SIZE = "kotlinx.serialization.json.pool.size"

/** R79: kotlinx.serialization keeps no buffers with pieces of the vault, because all the JSON the app writes goes through [appJson]. */
class JsonTest {
    /**
     * In a class loader of its own, so it does not matter what other tests have loaded. It fails if [appJson] stops setting the
     * property, or if another version of the library stops obeying it.
     */
    @Test
    fun theLibraryKeepsNoBuffers() {
        val before = System.getProperty(POOL_SIZE)
        val classPath = System.getProperty("java.class.path").split(File.pathSeparator).map { File(it).toURI().toURL() }.toTypedArray()
        fun limit(withAppJson: Boolean): Int {
            System.clearProperty(POOL_SIZE)
            return URLClassLoader(classPath, ClassLoader.getSystemClassLoader().parent).use { loader ->
                if (withAppJson) Class.forName("app.seguridad.core.JsonKt", true, loader)
                val pools = Class.forName("kotlinx.serialization.json.internal.ArrayPoolsKt", true, loader)
                assertEquals("not the ones of this test", loader, pools.classLoader)
                pools.getDeclaredField("MAX_CHARS_IN_POOL").apply { isAccessible = true }.getInt(null)
            }
        }
        try {
            assertEquals("the control: on its own, the library keeps them", 2 * 1024 * 1024, limit(withAppJson = false))
            assertEquals(0, limit(withAppJson = true))
        } finally {
            if (before == null) System.clearProperty(POOL_SIZE) else System.setProperty(POOL_SIZE, before)
        }
    }

    /**
     * Texts and comments, in one go: the start of a comment inside a text opens none, and a quote inside a comment opens no text. A text may have
     * templates with texts and braces inside them, one level deep.
     */
    private val textOrComment: Regex = run {
        val plain = """"(?:\\.|[^"\\])*+""""
        val template = """\$\{(?:[^{}"]++|$plain|\{[^{}]*+\})*+\}"""
        val raw = "\"\"\"(?:$template|[^\"$]++|(?!\"\"\")[\"$])*+\"\"\"+"
        Regex("""$raw|"(?:\\.|$template|[^"\\\n$]++|\$)*+"|'(?:\\.[^'\n]*|[^'\\\n])'|/\*[\s\S]*?\*/|//[^\n]*""")
    }

    /** [code] without its comments and with its texts empty, but for those with a template, which is code too. */
    private fun codeOnly(code: String): String = textOrComment.replace(code) { m ->
        when {
            m.value.startsWith("/") -> " "
            "\${" in m.value -> m.value
            else -> "\"\""
        }
    }

    /** What in [code], a file called [name], writes JSON, or could, without going through [appJson]. */
    private fun otherWriters(name: String, code: String): List<String> {
        val bare = codeOnly(code).lines().filterNot { it.startsWith("import kotlinx.serialization.json.") && " as " !in it }.joinToString("\n")
        // The other `encodeToString`, the one of java.util.Base64.
        val base64 = Regex("""\b(\w+)\s*(?::[^=\n]*)?=\s*(?:java\.util\.)?Base64\.get\w*Encoder\(\)""").findAll(bare).map { it.groupValues[1] }.toSet()
        val writes = Regex("""([\w.()]*?)\s*\??\.?\s*\bencodeTo(String|Stream|JsonElement|BufferedSink|Sink)\b""").findAll(bare).filterNot { m ->
            val on = m.groupValues[1]
            val last = on.takeLastWhile { it.isLetterOrDigit() || it == '_' }
            last == "appJson" || m.groupValues[2] == "String" && (last in base64 || Regex("""\bBase64\.get\w*Encoder\(\)(\.withoutPadding\(\))?$""").containsMatchIn(on))
        }.map { it.value.trim() }
        // `Json`, the default one, only reads. Another one is made only in this file.
        val others = Regex("""\bJson\b(?!\.parseToJsonElement\()[^\n]{0,30}""").findAll(bare).map { it.value }.filterNot { name == "Json.kt" && (it.startsWith("Json {") || it.startsWith("Json = run {")) }
        val android = Regex("""\borg\.json\b|\bJSON(Object|Array|Stringer)\b|\bJsonWriter\b""").findAll(bare).map { it.value }
        return (writes + others + android).map { "$name: $it" }.toList()
    }

    @Test
    fun onlyAppJsonWritesJson() {
        val repo = generateSequence(File(".").absoluteFile) { it.parentFile }.first { File(it, "nucleo/Cargo.toml").isFile }
        val files = File(repo, "app/src/main/java").walkTopDown().filter { it.extension in listOf("kt", "java") }.toList()
        assertTrue("${files.size}", files.size > 100)
        assertEquals(emptyList<String>(), files.flatMap { otherWriters(it.name, it.readText()) })
        assertTrue("the vault is among them", files.any { it.name == "Vault.kt" && "appJson.encodeToString(VaultData.serializer(), data)" in it.readText() })
        for (bad in listOf(
            "val x = Json.encodeToString(a)", "val mine = Json { }", "val mine = Json(appJson) { }", "with(appJson) { encodeToString(a) }", "val j = Json", "Json\n    .encodeToString(a)",
            "import kotlinx.serialization.json.Json as Other", "other.encodeToStream(s, a, out)", "Json.encodeToJsonElement(a)", "appJson.let { it.encodeToString(a) }",
            "val b64 = appJson\nb64.encodeToString(a)", "import org.json.JSONObject", "android.util.JsonWriter(out)",
            // A text that looks like a comment, a quote that opens nothing, and templates, which are code.
            "pick(\"image/*\")\nJson.encodeToString(a)\n/** x */", "pick(\"*/*\")\nJson.encodeToString(a) /* x */", "say(\"\${Json.encodeToString(a)}\")", "say(\"\${f(\"x\", Json.encodeToString(a))}\")",
            "say(\"\"\"\${Json.encodeToString(a)}\"\"\")", "c == '\"'\nJson.encodeToString(a)\nd == '\"'", "// it's \"\nJson.encodeToString(a) // \"", "say(\"https://x\"); Json.encodeToString(a)",
        )) assertTrue(bad, otherWriters("Vault.kt", bad).isNotEmpty())
        for (good in listOf(
            "appJson.encodeToString(a)", "f(appJson.encodeToString(a))", "f(Base64.getEncoder().encodeToString(a))", "Json.parseToJsonElement(text)", "val b64 = Base64.getEncoder()\nb64.encodeToString(a)", "Base64.getUrlEncoder().withoutPadding().encodeToString(a)",
            "import kotlinx.serialization.json.Json", "/** [Json] */", "x() // Json.encodeToString(a)", "say(\"Json { }\")", "say(\"\"\"a \"Json { }\" // b\"\"\")", "say(\"/* Json { } */ // \\\" Json { }\")", "/* \" */ x() /* Json { } \" */",
        )) assertEquals(good, emptyList<String>(), otherWriters("Vault.kt", good))
    }
}
