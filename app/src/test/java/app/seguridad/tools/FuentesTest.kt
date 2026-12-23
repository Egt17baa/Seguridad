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
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 3.0, task P.6 (O-7, RP-25): the source archive has the files of the commit and no other, and comparar-apk.py says what is
 * different between two APKs, and where. On a repository and on zips of their own.
 */
class FuentesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, ".github/workflows/build-apk.yml").isFile }

    private fun run(dir: File, vararg command: String): Pair<Int, String> {
        val out = File(tmp.root, "out.txt")
        val p = ProcessBuilder(*command).directory(dir).redirectErrorStream(true).redirectOutput(out).apply {
            environment().apply { put("GIT_CONFIG_GLOBAL", "/dev/null"); put("TMPDIR", tmp.root.path); remove("GITHUB_STEP_SUMMARY") }
        }.start()
        assertTrue("it does not end", p.waitFor(120, TimeUnit.SECONDS))
        return p.exitValue() to out.readText()
    }

    private val files = listOf(
        "LICENSE", "NOTICE", "LICENSES/Apache-2.0.txt", "app/src/main/assets/licenses/one.txt", "nucleo/Cargo.toml", "nucleo/Cargo.lock",
        "nucleo/rust-toolchain.toml", "nucleo/src/lib.rs", "nucleo/terceros/twofish-tablas/LICENSE-APACHE", "nucleo/terceros/twofish-tablas/LICENSE-MIT",
        "gradlew", "gradle/wrapper/gradle-wrapper.jar", "gradle/wrapper/gradle-wrapper.properties", "gradle/verification-metadata.xml", "settings.gradle.kts",
        "sdk-versions.properties", "con espacio.txt",
    )

    private fun git(dir: File, vararg args: String): String {
        val (code, text) = run(dir, "git", "-c", "user.name=x", "-c", "user.email=x@example.invalid", *args)
        assertEquals(text, 0, code)
        return text.trim()
    }

    private fun repository(without: String? = null, attributes: String? = null): File {
        val dir = File(tmp.root, "repo").apply { deleteRecursively(); mkdirs() }
        for (f in files - setOfNotNull(without)) File(dir, f).apply { parentFile!!.mkdirs(); writeText("$f\n") }
        File(dir, "app/build.gradle.kts").apply { parentFile!!.mkdirs(); writeText("        versionName = \"9.8.7\"\n") }
        attributes?.let { File(dir, ".gitattributes").writeText(it) }
        File(dir, "gradlew").setExecutable(true)
        File(repo, "scripts/publicar/fuentes.sh").copyTo(File(dir, "scripts/publicar/fuentes.sh"))
        git(dir, "init", "-q")
        git(dir, "add", ".")
        git(dir, "commit", "-q", "-m", "x")
        return dir
    }

    private fun sources(dir: File, version: String = "9.8.7"): Pair<Int, String> =
        run(dir, "bash", "scripts/publicar/fuentes.sh", "HEAD", version, File(tmp.root, "out").apply { deleteRecursively() }.path)

    @Test fun theArchiveIsTheCommitAndNothingElse() {
        val dir = repository()
        // Neither what is not in Git nor what is changed and not committed.
        File(dir, "secreto.txt").writeText("x")
        File(dir, "LICENSE").writeText("another\n")
        val (code, text) = sources(dir)
        assertEquals(text, 0, code)
        val out = File(tmp.root, "out")
        val archive = "Clavero-9.8.7-source.tar.gz"
        assertEquals(setOf(archive, "$archive.sha256", "LICENSE.txt", "NOTICE.txt"), out.list()!!.toSet())
        assertEquals("LICENSE\n", File(out, "LICENSE.txt").readText())
        assertEquals("NOTICE\n", File(out, "NOTICE.txt").readText())
        assertEquals(0, run(out, "sha256sum", "--check", "--strict", "$archive.sha256").first)
        val listed = run(out, "tar", "--quoting-style=literal", "-tzf", archive).second.lines().filter { it.isNotEmpty() && !it.endsWith("/") }
        assertEquals((files + listOf("app/build.gradle.kts", "scripts/publicar/fuentes.sh")).map { "Clavero-9.8.7/$it" }.toSet(), listed.toSet())
        run(dir, "bash", "scripts/publicar/fuentes.sh", "--control", "HEAD").let { (c, t) -> assertEquals(t, 0, c) }
    }

    private fun refused(why: String, result: Pair<Int, String>) {
        assertEquals(result.second, 1, result.first)
        assertTrue(result.second, why in result.second)
        assertTrue("it leaves an archive", File(tmp.root, "out").list().orEmpty().none { it.endsWith(".tar.gz") })
    }

    @Test fun anArchiveWithSomethingMissingIsRefused() {
        for (f in listOf("LICENSE", "LICENSES/Apache-2.0.txt", "nucleo/terceros/twofish-tablas/LICENSE-MIT", "nucleo/terceros/twofish-tablas/LICENSE-APACHE", "nucleo/Cargo.lock")) {
            refused("falta $f", sources(repository(without = f)))
        }
        refused("falta app/src/main/assets/licenses/", sources(repository(without = "app/src/main/assets/licenses/one.txt")))
        refused("no es la versión", sources(repository(), "9.8.6"))
        // An attribute that takes a file out of the archive, or changes it.
        refused("nucleo/src/lib.rs", sources(repository(attributes = "nucleo/src export-ignore\n")))
        refused("NOTICE", sources(repository(attributes = "NOTICE text eol=crlf\n")))
    }

    /** P6-6 of the review of P.6: what goes after the end of the tar is in no list of its files. --control has the two cases. */
    @Test fun nothingGoesAfterTheEndOfTheArchive() {
        val dir = repository()
        val script = File(dir, "scripts/publicar/fuentes.sh")
        val good = script.readText()
        val (code, text) = run(dir, "bash", script.path, "--control", "HEAD")
        assertEquals(text, 0, code)
        for (case in listOf("archivo_con_algo_detras_del_final", "archivo_con_algo_detras_del_gzip")) assertTrue(text, "  $case: bien" in text)
        for (line in listOf("        males.append(\"lleva algo detrás de su final\")\n", "    males.append(\"lleva algo detrás del gzip\")\n")) {
            assertTrue(line, line in good)
            script.writeText(good.replace(line, line.substringBefore("males") + "pass\n"))
            assertTrue(line, run(dir, "bash", script.path, "--control", "HEAD").first != 0)
        }
    }

    private fun zip(name: String, entries: List<Pair<String, ByteArray>>, time: Long = 315_532_800_000L): File = File(tmp.root, name).apply {
        ZipOutputStream(outputStream()).use { z ->
            for ((n, data) in entries) {
                z.putNextEntry(ZipEntry(n).apply { method = ZipEntry.STORED; size = data.size.toLong(); crc = CRC32().apply { update(data) }.value; this.time = time })
                z.write(data)
                z.closeEntry()
            }
        }
    }

    @Test fun aDifferenceHasItsNameAndItsPlace() {
        val script = File(repo, "scripts/publicar/comparar-apk.py").path
        fun compare(a: File, b: File) = run(tmp.root, "python3", "-I", script, a.path, b.path)
        val entries = listOf("a.txt" to "one two three".toByteArray(), "lib/x86_64/libclavero_nucleo.so" to ByteArray(300) { 'z'.code.toByte() })
        val good = zip("good.apk", entries)
        compare(good, zip("same.apk", entries)).let { (c, t) -> assertEquals(t, 0, c) }
        fun different(b: File, vararg says: String) {
            val (code, text) = compare(good, b)
            assertEquals(text, 1, code)
            for (s in says) assertTrue("$s: $text", s in text)
        }
        val so = entries[1].second.clone().also { "/home/someone/.cargo/x".toByteArray().copyInto(it, 100) }
        different(zip("b.apk", listOf(entries[0], entries[1].first to so)), "lib/x86_64/libclavero_nucleo.so", "0x64", "/home/someone/.cargo/x")
        different(zip("b.apk", entries.take(1)), "solo en el primero: lib/x86_64/libclavero_nucleo.so")
        different(zip("b.apk", entries.reversed()), "en otro orden")
        different(zip("b.apk", entries, 946_684_800_000L), "a.txt", "fecha")
        // The entries are the same, and the file is not.
        val end = good.readBytes()
        different(File(tmp.root, "b.apk").apply { writeBytes(end.copyOf(end.size - 2) + byteArrayOf(1, 0, 'x'.code.toByte())) }, "el final del ZIP")
        // P6-5 of the review of P.6: an entry that is twice, and the signing zone, by its name.
        val two = zip("two.apk", listOf("a.txt" to byteArrayOf(1), "b.txt" to byteArrayOf(1)))
        val twice = File(tmp.root, "twice.apk").apply { writeBytes(String(two.readBytes(), Charsets.ISO_8859_1).replace("b.txt", "a.txt").toByteArray(Charsets.ISO_8859_1)) }
        for ((a, b) in listOf(two to twice, twice to two)) compare(a, b).let { (c, t) -> assertEquals(t, 1, c); assertTrue(t, "«a.txt» está 2 veces" in t && "Traceback" !in t) }
        fun le(vararg n: Long) = java.nio.ByteBuffer.allocate(8 * n.size).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply { n.forEach { putLong(it) } }.array()
        val directory = java.nio.ByteBuffer.wrap(end).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(end.size - 6)
        val zone = le(24) + le(24) + "APK Sig Block 42".toByteArray()
        val signed = end.copyOf(directory) + zone + end.copyOfRange(directory, end.size)
        java.nio.ByteBuffer.wrap(signed).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(signed.size - 6, directory + zone.size)
        different(File(tmp.root, "b.apk").apply { writeBytes(signed) }, "la zona de firma")
        assertEquals(2, compare(good, File(tmp.root, "b.apk").apply { writeText("not a zip") }).first)
        assertEquals(2, compare(good, File(tmp.root, "none.apk")).first)
        run(tmp.root, "python3", "-I", script, "--control", good.path).let { (c, t) -> assertEquals(t, 0, c) }
    }
}
