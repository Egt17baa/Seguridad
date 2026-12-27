// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.File

/**
 * R14-31 of the director (CS-2): the vault file is written only by `save` and `saveBookkeeping` of [VaultStore]
 * (3.0, task 3.7: there is no file of before to forget any more). It reads the text of the code: a write through a new helper that gets the
 * file under another name is only seen if it uses one of [otherWrites] on `file`.
 */
class VaultFileWritesSourceTest {
    private val main = listOf(File("src/main/java"), File("../app/src/main/java"), File("app/src/main/java")).first { it.isDirectory }
    private val source = File(main, "app/seguridad/vault/VaultStore.kt").readText()

    /** Any other way to write, make or replace the vault file, with `file` as its name. */
    private val otherWrites = Regex(
        """(?<![\w.])(?:this\.)?file\s*\.\s*(?:write\w*|append\w*|outputStream|printWriter|bufferedWriter|createNewFile)\b""" +
            """|(?:FileOutputStream|FileWriter|RandomAccessFile|AtomicFile|PrintWriter)\(\s*file\b|(?:renameTo|copyTo)\(\s*file\b|\bmover\(.*,\s*file\s*\)""",
    )

    private fun code(src: String) = src.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "").lines()
        .map { it.substringBefore("//").trim() }.filter { it.isNotEmpty() }

    /** What is wrong in [src]; empty when the rule holds. */
    private fun problems(src: String): List<String> {
        val lines = code(src)
        val out = ArrayList<String>()
        val writers = ArrayList<String>()
        for ((i, line) in lines.withIndex()) {
            if (otherWrites.containsMatchIn(line)) out += "another write: $line"
            if (!Regex("""\bwriteFile\b""").containsMatchIn(line) || line.startsWith("private val writeFile:")) continue
            writers += lines.subList(0, i).last { Regex("""\bfun\b""").containsMatchIn(it) }.substringAfter("fun ").substringBefore("(")
            if (line != "writeFile(file, texto)") out += "not the known write: $line"
            // 3.0, task 3.2: nothing between the two notices and the write, and the text made before both.
            val alrededor = lines.subList(maxOf(0, i - 2), i) + lines.getOrElse(i + 1) { "" }
            if (alrededor != listOf("val texto = VaultCrypto.encodeFile(v)", "empieza()", "written()")) out += "around the write: $alrededor"
        }
        if (writers != listOf("save", "saveBookkeeping")) out += "writers: $writers"
        return out
    }

    @Test fun onlyTheTwoSavesWriteTheVaultFile() {
        assertEquals(emptyList<String>(), problems(source))
    }

    /** The rule sees each way of breaking it, on the real code changed in one place. */
    @Test fun theRuleSeesEachWayOfBreakingIt() {
        val write = "        val texto = VaultCrypto.encodeFile(v)\n        empieza()\n        writeFile(file, texto)\n        written()\n"
        assertEquals("both saves have it", 3, source.split(write).size)
        fun plus(line: String) = source.replace("    private fun keepAside() {\n", "    private fun keepAside() {\n        $line\n")
        val bad = listOf(
            "writeFile(file, \"\")", "val w = writeFile", "file.writeText(\"\")", "file.writeTextAtomically(\"\")", "file.outputStream().use { }",
            "FileOutputStream(file).use { }", "other.renameTo(file)", "other.copyTo(file, true)", "this.file.writeBytes(b)",
            "mover(otro, file)", "mover(apartado(file, \"1\"), file)",
        ).map(::plus) + listOf(
            "        val texto = VaultCrypto.encodeFile(v)\n        writeFile(file, texto)\n        empieza()\n        written()\n",
            "        empieza()\n        val texto = VaultCrypto.encodeFile(v)\n        writeFile(file, texto)\n        written()\n",
            "        val texto = VaultCrypto.encodeFile(v)\n        empieza()\n        writeFile(file, texto)\n        otra()\n        written()\n",
        ).map { source.replaceFirst(write, it) }
        for (b in bad) {
            assertNotEquals("the change is in the code", source, b)
            assertNotEquals(emptyList<String>(), problems(b))
        }
    }

    /** No other file of the app writes it: the few lines that name it only ask whether it is there, or give it to [VaultStore]. */
    @Test fun noOtherFileOfTheAppWritesIt() {
        val named = main.walk().filter { it.extension == "kt" && it.name != "VaultStore.kt" }.flatMap { f ->
            code(f.readText()).filter { "\"vault.bin" in it }.map { f.name to it }
        }.toList()
        val allowed = listOf(
            "File(registry.dirOf(id), \"vault.bin\"),",
            "private fun anyVaultFile(salvo: String? = null): Boolean = registry.vaults.value.any { it.id != salvo && !Files.notExists(File(registry.dirOf(it.id), \"vault.bin\").toPath()) }",
            "return names.none { it == \"vault.bin\" || it.startsWith(\"vault.bin.bad-\") || it.startsWith(\"att.bad-\") }",
        )
        assertEquals(allowed.map { "AppContainer.kt" to it }, named)
    }
}
