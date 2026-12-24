// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * AU1-1 of the audit of part 1 of 3.0: with `pipefail`, `if tool | grep -q x` is false now and then although x is there.
 * grep ends at the first match, the tool is still writing, SIGPIPE fails it, and the check is skipped with an «OK». Here the
 * tools are fakes that write far more than a pipe holds, so that it happens every time and not one time in twenty.
 */
class EarlyExitPipeTest {
    @get:Rule val tmp = TemporaryFolder()

    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, ".github/workflows/build-apk.yml").isFile }

    private fun tool(path: String, body: String): File = File(tmp.root, path).apply {
        parentFile!!.mkdirs()
        writeText("#!/usr/bin/env bash\n$body\n")
        assertTrue(setExecutable(true))
    }

    private fun bash(env: Map<String, String>, vararg args: String): Pair<Int, String> {
        val out = File(tmp.root, "out.txt")
        val p = ProcessBuilder("bash", *args).directory(repo).redirectErrorStream(true).redirectOutput(out)
            .apply { environment().putAll(env) }.start()
        assertTrue("it does not end", p.waitFor(60, TimeUnit.SECONDS))
        return p.exitValue() to out.readText()
    }

    /** More than any pipe holds (a Linux pipe is at most 1 MiB for a normal user, and 64 KiB by default). */
    private val padding = "seq 1 400000"

    private fun checkSo(needed: String, instructions: String, content: String = "not a real one", env: Map<String, String> = emptyMap()): Pair<Int, String> {
        val bin = "ndk/toolchains/llvm/prebuilt/linux-x86_64/bin"
        tool(
            "$bin/llvm-readelf",
            """
            case "${'$'}1" in
              -lW) echo "  LOAD 0x000000 0x0 0x0 0x1 0x1 R 0x4000" ;;
              -dW) echo " 0x1 (NEEDED) Shared library: [$needed]"; $padding ;;
              --dyn-syms)
                for s in sigaction sigfillset _exit; do echo " 1: 0 0 FUNC GLOBAL DEFAULT UND ${'$'}s@LIBC"; done
                echo " 4: 1 1 FUNC GLOBAL DEFAULT 9 JNI_OnLoad" ;;
              -hW) echo "  Machine:                           AArch64"; $padding ;;
              *) exit 3 ;;
            esac
            """.trimIndent(),
        )
        tool("$bin/llvm-objdump", "for i in $(seq 1 1200); do printf ' 0:\\tadd\\tx0\\n'; done\nfor i in $instructions; do printf ' 0:\\t%s\\tv0\\n' \"${'$'}i\"; done")
        val so = tmp.root.resolve("lib.so").apply { writeText(content) }
        return bash(env + mapOf("ANDROID_NDK_HOME" to File(tmp.root, "ndk").path), "scripts/nucleo/comprobar-so.sh", so.path)
    }

    @Test fun theArm64CheckOfTheSoIsNeverSkipped() {
        val (good, goodText) = checkSo("libc.so", "aese aesmc pmull2")
        assertEquals(goodText, 0, good)
        assertTrue(goodText, "AES y GHASH con aese, aesmc y pmull" in goodText)
        val (bad, badText) = checkSo("libc.so", "")
        assertEquals(badText, 1, bad)
        for (i in listOf("aese", "aesmc", "pmull")) assertTrue(badText, "has no $i instruction" in badText)
    }

    /** 3.0, task P.6: the paths of the machine that builds, wherever they are and not only in /home, /root or /Users. */
    @Test fun aSoWithAPathOfTheMachineIsRejected() {
        val all = "aese aesmc pmull2"
        for (name in listOf("HOME", "CARGO_HOME", "RUSTUP_HOME", "GITHUB_WORKSPACE", "RUNNER_TEMP")) {
            val env = mapOf(name to "/mnt/build er")
            val (code, text) = checkSo("libc.so", all, "x/mnt/build er/registry/src/a.rs", env)
            assertEquals("$name: $text", 1, code)
            assertTrue(text, "carries the path of $name" in text)
            // Another path that only starts the same, and the ones of --remap-path-prefix.
            checkSo("libc.so", all, "/mnt/build erased/a.rs /cargo/registry /nucleo/src", env).let { (c, t) -> assertEquals(t, 0, c) }
        }
        checkSo("libc.so", all, "/root/.cargo/registry").let { (c, t) -> assertEquals(1, c); assertTrue(t, "carries a path of the machine" in t) }
        // «/» or nothing is no path to look for.
        for (v in listOf("/", "")) checkSo("libc.so", all, "a/b", mapOf("RUNNER_TEMP" to v)).let { (c, t) -> assertEquals(t, 0, c) }
    }

    @Test fun aSoThatNeedsLiblogIsAlwaysRejected() {
        val (code, text) = checkSo("liblog.so", "aese aesmc pmull")
        assertEquals(text, 1, code)
        assertTrue(text, "needs liblog.so" in text)
    }

    /** A zip with [entry] and, before its central directory, an APK signing block with a pair for each id of [blocks]; [broken]: its two sizes differ. */
    private fun apk(entry: String, blocks: List<Int>, broken: Boolean): ByteArray {
        val zip = ByteArrayOutputStream().also { out -> ZipOutputStream(out).use { it.putNextEntry(ZipEntry(entry)); it.write(1) } }.toByteArray()
        if (blocks.isEmpty()) return zip
        val end = zip.size - 22
        val b = ByteBuffer.wrap(zip).order(ByteOrder.LITTLE_ENDIAN)
        val at = b.getInt(end + 16)
        val size = blocks.size * (8L + 4 + 4) + 8 + 16
        val sig = ByteBuffer.allocate(size.toInt() + 8).order(ByteOrder.LITTLE_ENDIAN)
            .putLong(if (broken) size + 1 else size).apply { for (id in blocks) putLong(8).putInt(id).putInt(0) }
            .putLong(size).put("APK Sig Block 42".toByteArray()).array()
        b.putInt(end + 16, at + sig.size)
        return zip.copyOfRange(0, at) + sig + zip.copyOfRange(at, zip.size)
    }

    private val gradle = File(repo, "app/build.gradle.kts").readText()
    private val code = Regex("""versionCode = ([0-9]+)""").find(gradle)?.groupValues?.get(1).orEmpty()
    private val name = Regex("""versionName = "([^"]*)"""").find(gradle)!!.groupValues[1]

    private fun checkManifest(
        library: String, versionCode: String = code, versionName: String = name, minSdk: String? = "33", entry: String = "classes.dex",
        blocks: List<Int> = emptyList(), broken: Boolean = false,
    ): Pair<Int, String> {
        val permissions = Regex("(?s)EXPECTED_PERMISSIONS=\"(.*?)\"\n").find(File(repo, "scripts/check-manifest.sh").readText())!!.groupValues[1]
        File(tmp.root, "permissions.txt").writeText(permissions + "\n")
        val ns = "http://schemas.android.com/apk/res/android"
        File(tmp.root, "tree.txt").writeText(
            """
            |E: manifest (line=2)
            |  A: $ns:versionCode(0x0101021b)=$versionCode
            |  A: $ns:versionName(0x0101021c)="$versionName" (Raw: "$versionName")
            |    E: uses-sdk (line=7)
            |${minSdk?.let { "      A: $ns:minSdkVersion(0x0101020c)=$it" }.orEmpty()}
            |      A: $ns:targetSdkVersion(0x01010270)=36
            |    E: application (line=9)
            |$library
            |        E: activity (line=20)
            |          A: $ns:name(0x01010003)="app.seguridad.MainActivity" (Raw: "app.seguridad.MainActivity")
            |          A: $ns:exported(0x01010010)=true
            |          A: $ns:taskAffinity(0x01010012)="" (Raw: "")
            |        E: provider (line=30)
            |          A: $ns:name(0x01010003)="androidx.core.content.FileProvider" (Raw: "androidx.core.content.FileProvider")
            |          A: $ns:exported(0x01010010)=false
            |          A: $ns:grantUriPermissions(0x0101001b)=true
            """.trimMargin() + "\n" + "        E: meta-data (line=40)\n".repeat(60_000),
        )
        val aapt2 = tool("aapt2", "case \"${'$'}2\" in xmltree) cat '${tmp.root}/tree.txt' ;; permissions) cat '${tmp.root}/permissions.txt' ;; *) exit 3 ;; esac")
        val apk = File(tmp.root, "app.apk").apply { writeBytes(this@EarlyExitPipeTest.apk(entry, blocks, broken)) }
        return bash(mapOf("AAPT2" to aapt2.path), "scripts/check-manifest.sh", "--release", apk.path)
    }

    @Test fun aUsesLibraryInTheManifestIsAlwaysSeen() {
        val (good, goodText) = checkManifest("        E: meta-data (line=10)")
        assertEquals(goodText, 0, good)
        for (tag in listOf("uses-library", "uses-native-library")) {
            val (code, text) = checkManifest("        E: $tag (line=10)\n          A: http://schemas.android.com/apk/res/android:name(0x01010003)=\"org.example\" (Raw: \"org.example\")")
            assertEquals("$tag: $text", 1, code)
            assertTrue(text, "uses-library en el manifiesto final: org.example" in text)
        }
    }

    /** R34-1: 3.0 needs Android 13, so the APK that is published says 33: neither a lower one, nor a higher one, nor none. */
    @Test fun aReleaseNeedsAndroid13() {
        val none = "        E: meta-data (line=10)"
        val (good, goodText) = checkManifest(none)
        assertEquals(goodText, 0, good)
        for (other in listOf("26", "32", "34", "333", null)) {
            val (code, text) = checkManifest(none, minSdk = other)
            assertEquals("$other: $text", 1, code)
            assertTrue(text, "minSdkVersion ${other ?: "ninguno"}, y tiene que ser 33" in text)
        }
    }

    /** 3.0, task P.4: a release has the version of Gradle and says nothing of its clone nor, for Google, of its dependencies. */
    @Test fun aReleaseHasItsVersionAndNoMetadata() {
        val none = "        E: meta-data (line=10)"
        val v2 = 0x7109871a
        val padding = 0x42726577
        for (signature in listOf(emptyList(), listOf(v2), listOf(v2, padding))) checkManifest(none, blocks = signature).let { (c, text) -> assertEquals(text, 0, c) }
        fun refused(why: String, result: Pair<Int, String>) {
            assertEquals(result.second, 1, result.first)
            assertTrue(result.second, why in result.second)
        }
        refused("versionCode 143", checkManifest(none, versionCode = "143"))
        refused("versionName 2.1.2", checkManifest(none, versionName = "2.1.2"))
        // In a real APK Google's block goes after the v2 one (review of P.4, B-2).
        for (blocks in listOf(listOf(0x504b4453), listOf(v2, 0x504b4453), listOf(v2, padding, 0x504b4453))) refused("0x504b4453", checkManifest(none, blocks = blocks))
        refused("no se puede leer la zona de firma del APK", checkManifest(none, blocks = listOf(v2), broken = true))
        refused("version-control-info", checkManifest(none, entry = "META-INF/version-control-info.textproto"))
        refused("version-control-info", checkManifest(none, entry = "base/root/META-INF/version-control-info.textproto"))
        refused("dependencies.pb", checkManifest(none, entry = "BUNDLE-METADATA/com.android.tools.build.libraries/dependencies.pb"))
    }

    /** The words of the command that starts at [from], up to what ends it, without its quotes. */
    private fun words(s: String, from: Int): List<String> {
        val words = mutableListOf<String>()
        val word = StringBuilder()
        var quote: Char? = null
        var started = false
        var i = from
        while (i < s.length) {
            val c = s[i]
            when {
                quote != null -> if (c == quote) quote = null else word.append(c)
                c == '\'' || c == '"' -> { quote = c; started = true }
                c == '|' || c == ';' || c == '&' || c == ')' || c == '`' -> break
                c == ' ' -> { if (started) { words += word.toString(); word.clear(); started = false } }
                else -> { word.append(c); started = true }
            }
            i++
        }
        if (started) words += word.toString()
        return words
    }

    /** Whether this command, that reads a pipe, can end before it has read it all. */
    private fun endsEarly(command: List<String>): Boolean {
        val args = command.dropWhile { Regex("""[A-Za-z_]\w*=.*""").matches(it) || it == "command" || it == "sudo" }
        val rest = args.drop(1)
        return when (args.firstOrNull()) {
            "head" -> true
            "grep", "egrep", "fgrep", "zgrep" -> rest.takeWhile { it != "--" }.any { o ->
                if (o.startsWith("--")) Regex("--(quiet|silent|max-count|files-with).*").matches(o)
                // The letters after one that takes a value are that value (-e PATTERN, -A3).
                else o.startsWith("-") && o.drop(1).takeWhile { it !in "eABCDdf" }.any { it in "qmlL" }
            }
            "sed" -> rest.any { Regex("""(^|[;{}\s\d$/])[qQ]\d*\s*([;}]|$)""").containsMatchIn(it) }
            "awk", "gawk", "mawk" -> rest.any { Regex("""\bexit\b""").containsMatchIn(it.replace(Regex("""END\s*\{[^}]*\}"""), "")) }
            else -> false
        }
    }

    /** The commands of [text] (a script or a workflow) that read a pipe and may close it early. */
    private fun earlyExits(text: String): List<String> = text.lines().filterNot { it.trimStart().startsWith("#") }.joinToString("\n")
        .replace(Regex("""\\\n\s*"""), " ").replace(Regex("""(?<!\|)\|\s*\n\s*"""), "| ").replace(Regex("""\n\s*\|(?!\|)"""), " |")
        .lines().flatMap { l ->
            Regex("""(?<!\|)\|(?!\|)&?\s*""").findAll(l).map { words(l, it.range.last + 1) }.filter(::endsEarly).map { it.joinToString(" ") + "  <-  " + l.trim() }
        }

    /**
     * No script and no workflow has the pattern, whether or not it fails open there: read the output whole into a variable
     * and look in it with `<<<`, or use a reader that goes to the end (`sed -n 1p`). No exceptions: nothing needs one.
     */
    @Test fun noScriptReadsAPipeWithACommandThatEndsEarly() {
        val files = listOf(".github/workflows", "scripts").flatMap { d -> File(repo, d).walkTopDown().filter { it.isFile && it.extension in setOf("sh", "bash", "yml", "yaml") } }
        assertTrue("only ${files.size} files", files.size > 15)
        assertEquals(emptyList<String>(), files.flatMap { f -> earlyExits(f.readText()).map { "${f.name}: $it" } })
    }

    /** The red of the test above, and what it must not reject. */
    @Test fun theDetectorSeesThePatternAndNothingElse() {
        for (bad in listOf(
            "if tool | grep -q x; then", "if ! tool | grep -E -q 'a|b'; then", "tool | LC_ALL=C grep -m 1 x", "tool | grep x -q", "tool | grep -qxF x",
            "tool | grep --quiet x", "tool | grep --max-count=1 x", "tool | grep -l x", "x=\"$(tool | sort | head -n 1)\"", "tool | head -3", "tool | sed 1q", "tool | sed -n '/x/{p;q}'",
            "tool | awk '/x/ { print; exit }'", "tool | \\\n  grep -q x", "tool |\n  grep -q x", "tool \\\n  | grep -q x", "        run: tool | grep -q x", "tool |& grep -q x",
        )) assertEquals(bad, 1, earlyExits(bad).size)
        for (good in listOf(
            "grep -q x <<< \"\$v\"", "grep -q x file || tool", "tool || grep -q x file", "head -n 1 file | tool", "tool | grep -c .", "tool | grep -oE 'x-q'",
            "tool | grep -vxF -- \"\$tag\"", "tool | grep -E 'a|b' -A3", "tool | tail -n 1", "tool | sed -n 1p", "tool | sed 's/\"//g'", "tool | awk 'END { exit n }'", "# tool | grep -q x", "case a | b) grep -q x f ;; esac",
        )) assertEquals(good, emptyList<String>(), earlyExits(good))
    }
}
