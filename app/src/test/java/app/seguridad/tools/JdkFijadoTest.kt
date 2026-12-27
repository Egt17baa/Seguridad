// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * R72 and R74 of the director: the JDK that compiles and signs is pinned with its SHA-256 in sdk-versions.properties, and
 * scripts/jdk.sh unpacks nothing if the file is not that one. The script runs here on a copy, with a small archive, a `curl`
 * that serves it and a `tar` that says it was called. That every job uses it is checked by WorkflowHardeningTest.
 */
class JdkFijadoTest {
    @get:Rule val tmp = TemporaryFolder()

    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, ".github/workflows/build-apk.yml").isFile }
    private val adoptium = "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/OpenJDK21U-jdk_"
    private val script = File(repo, "scripts/jdk.sh").let { if (it.isFile) it.readText() else "" }

    @Test fun bothFilesAreOfTheReleaseOfAdoptiumWithTheirSha256() {
        val p = File(repo, "sdk-versions.properties").readLines().filter { it.startsWith("jdk") }.associate { it.substringBefore("=") to it.substringAfter("=") }
        assertEquals("21.0.13.1+2", p["jdkVersion"])
        for ((key, arch) in listOf("X64" to "x64", "Arm64" to "aarch64")) assertEquals("$adoptium${arch}_linux_hotspot_21.0.13.1_2.tar.gz", p["jdk${key}Url"])
        // Written down by others in November 2026, before the incident of Adoptium: nixpkgs and the official images of Docker (R74).
        assertEquals("bb8a93f9ae6e7a693b2b721e85dbeff26ae1a77447985a8d7afcdd9c7cf6222e", p["jdkX64Sha256"])
        assertEquals("8c72816a6b308842d5ed1f13e5826b69c567da4784f7238d7e800efa71fe54b1", p["jdkArm64Sha256"])
    }

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private fun archive(arch: String, version: String = "21.0.13.1+2"): ByteArray {
        val from = File(tmp.root, "from-$arch-$version").apply { mkdirs() }
        val top = File(from, "jdk-$version")
        File(top, "bin").mkdirs()
        File(top, "bin/java").apply { writeText("x"); setExecutable(true) }
        File(top, "release").writeText("IMPLEMENTOR=\"Eclipse Adoptium\"\nSEMANTIC_VERSION=\"$version\"\nOS_ARCH=\"$arch\"\n")
        val out = File(tmp.root, "$arch-$version.tar.gz")
        assertEquals(0, ProcessBuilder("tar", "-czf", out.path, "-C", from.path, top.name).start().waitFor())
        return out.readBytes()
    }

    private val x64 by lazy { archive("x86_64") }
    private val arm64 by lazy { archive("aarch64") }
    private val jdk get() = File(tmp.root, "jdk")
    private val env get() = File(tmp.root, "env").takeIf { it.isFile }?.readText().orEmpty()
    private val path get() = File(tmp.root, "path").takeIf { it.isFile }?.readText().orEmpty()
    private fun calls(program: String) = File(tmp.root, "calls").takeIf { it.isFile }?.readLines().orEmpty().filter { it.startsWith("$program ") }.map { it.substringAfter(" ") }

    /** The script on a repository whose sums are those of the small archives, changed by [edit]; [served] is what `curl` gives, or null if it fails. */
    private fun install(
        vararg args: String = arrayOf(jdk.path), machine: String = "x86_64", served: ByteArray? = if (machine == "x86_64") x64 else arm64, code: String = script, edit: (String) -> String = { it },
    ): Pair<Int, String> {
        for (f in listOf("calls", "env", "path")) File(tmp.root, f).delete()
        val root = File(tmp.root, "repo").apply { deleteRecursively(); File(this, "scripts").mkdirs() }
        File(root, "scripts/jdk.sh").writeText(code)
        File(root, "sdk-versions.properties").writeText(
            edit(
                "# a comment\njdkVersion=21.0.13.1+2\njdkX64Url=${adoptium}x64_linux_hotspot_21.0.13.1_2.tar.gz\njdkX64Sha256=${sha256(x64)}\n" +
                    "jdkArm64Url=${adoptium}aarch64_linux_hotspot_21.0.13.1_2.tar.gz\njdkArm64Sha256=${sha256(arm64)}\n",
            ),
        )
        val web = File(tmp.root, "web").apply { delete(); served?.let { writeBytes(it) } }
        val bin = File(tmp.root, "bin").apply { mkdirs() }
        fun program(name: String, text: String) = File(bin, name).apply { writeText("#!/bin/bash\n$text\n"); assertTrue(setExecutable(true)) }
        program(
            "curl",
            "while [ \"\$#\" -gt 1 ]; do if [ \"\$1\" = -o ]; then out=\"\$2\"; shift; fi; shift; done\n" +
                "echo \"curl \$1\" >> '${tmp.root}/calls'\ncp '${web.path}' \"\$out\" 2> /dev/null || exit 22",
        )
        program("tar", "echo \"tar \$*\" >> '${tmp.root}/calls'\nPATH=\"\${PATH#*:}\" exec tar \"\$@\"")
        program("uname", "case \"\$*\" in -m) echo '$machine' ;; -s) echo Linux ;; *) exit 9 ;; esac")
        val out = File(tmp.root, "out.txt")
        val p = ProcessBuilder("/bin/bash", File(root, "scripts/jdk.sh").path, *args).directory(tmp.root).redirectErrorStream(true).redirectOutput(out)
            .apply { environment().apply { put("PATH", "${bin.path}:${get("PATH")}"); put("GITHUB_ENV", "${tmp.root}/env"); put("GITHUB_PATH", "${tmp.root}/path") } }.start()
        assertTrue("it does not end", p.waitFor(60, TimeUnit.SECONDS))
        return p.exitValue() to out.readText()
    }

    private fun nothingLeft(what: String) {
        assertFalse(what, jdk.exists())
        assertEquals("$what: nothing half done", emptyList<String>(), tmp.root.list()!!.filter { it.startsWith(".jdk") })
        assertEquals(what, "" to "", env to path)
    }

    @Test fun itInstallsTheOneOfTheMachineAndLeavesItForTheNextSteps() {
        for ((machine, arch, name) in listOf(Triple("x86_64", "x64", "X64"), Triple("aarch64", "aarch64", "ARM64"))) {
            val (code, text) = install(machine = machine)
            assertEquals(text, 0, code)
            assertTrue(File(jdk, "bin/java").canExecute())
            assertEquals("JAVA_HOME=${jdk.canonicalPath}", text.trimEnd().lines().last())
            assertEquals("JAVA_HOME=${jdk.canonicalPath}\nJAVA_HOME_21_$name=${jdk.canonicalPath}\n", env)
            assertEquals("${jdk.canonicalPath}/bin\n", path)
            assertEquals(listOf("$adoptium${arch}_linux_hotspot_21.0.13.1_2.tar.gz"), calls("curl"))
            assertEquals(emptyList<String>(), tmp.root.list()!!.filter { it.startsWith(".jdk") })
            jdk.deleteRecursively()
        }
    }

    /** The case it exists for: one byte changed. It is not unpacked and there is no second place to download it from. */
    @Test fun aFileWithOneByteChangedIsNotUnpacked() {
        for ((machine, good) in listOf("x86_64" to x64, "aarch64" to arm64)) for (at in listOf(4, good.size / 2, good.size - 1)) {
            val changed = good.copyOf().also { it[at] = (it[at].toInt() xor 1).toByte() }
            val (code, text) = install(machine = machine, served = changed)
            assertNotEquals("$machine $at: $text", 0, code)
            assertTrue(text, "SHA-256" in text && "JAVA_HOME=" !in text)
            assertEquals("not unpacked", emptyList<String>(), calls("tar"))
            assertEquals("no other download", 1, calls("curl").size)
            nothingLeft("$machine $at")
        }
        // The good one of the other machine is not this one either.
        assertNotEquals(0, install(served = arm64).first)
        nothingLeft("the other machine")
        // Without the check, byte 4 (the time in the header of gzip) would go in unseen.
        val check = Regex("""(?m)^\[ "\$\(sha256sum < .*$""")
        assertEquals(1, check.findAll(script).count())
        val changed = x64.copyOf().also { it[4] = (it[4].toInt() xor 1).toByte() }
        assertEquals(0, install(served = changed, code = check.replace(script, "")).first)
    }

    @Test fun aFailedDownloadStops() {
        val (code, text) = install(served = null)
        assertNotEquals(text, 0, code)
        assertEquals(1, calls("curl").size)
        nothingLeft("no download")
    }

    @Test fun aMissingOrOddValueInTheFileStopsBeforeDownloading() {
        val url = "jdkX64Url=$adoptium"
        for ((what, edit) in mapOf<String, (String) -> String>(
            "no sum" to { it.replace(Regex("jdkX64Sha256=.*\n"), "") },
            "an empty sum" to { it.replace(Regex("jdkX64Sha256=.*\n"), "jdkX64Sha256=\n") },
            "two sums" to { it + "jdkX64Sha256=${sha256(arm64)}\n" },
            "the API" to { it.replace(url, "jdkX64Url=https://api.adoptium.net/v3/binary/") },
            "another project" to { it.replace(url, url.replace("adoptium/", "otro/")) },
            "no TLS" to { it.replace("jdkX64Url=https:", "jdkX64Url=http:") },
            "another version" to { it.replace("jdkVersion=21.0.13.1+2", "jdkVersion=21.0.12+8") },
            "the file of ARM" to { it.replace("jdk_x64", "jdk_aarch64") },
        )) {
            val (code, text) = install(edit = edit)
            assertNotEquals("$what: $text", 0, code)
            assertEquals(what, emptyList<String>(), calls("curl"))
            nothingLeft(what)
        }
        assertNotEquals("a machine without its file", 0, install(machine = "riscv64", served = x64).first)
        assertEquals(emptyList<String>(), calls("curl"))
    }

    @Test fun anArchiveThatIsAnotherJdkIsNotInstalled() {
        for (other in listOf(archive("x86_64", "21.0.12+8"), arm64)) {
            val (code, text) = install(served = other) { it.replace(sha256(x64), sha256(other)) }
            assertNotEquals(text, 0, code)
            nothingLeft("another JDK")
        }
    }

    /** B-2 of the review: what the documents say to paste compiles nothing if the JDK could not be installed. */
    @Test fun theCommandsOfTheDocumentsStopWithoutTheJdk() {
        for (doc in listOf("README.md", "docs/PUBLICAR.md")) for ((exit, expected) in listOf(1 to false, 0 to true)) {
            val block = File(repo, doc).readText().split("```bash\n").drop(1).map { it.substringBefore("\n```") }.single { "scripts/jdk.sh" in it }
            val root = File(tmp.root, "doc").apply { deleteRecursively(); File(this, "scripts/publicar").mkdirs() }
            File(root, "scripts/jdk.sh").writeText("[ $exit = 1 ] || echo JAVA_HOME=/fijado\nexit $exit\n")
            File(root, "scripts/publicar/reproducir.sh").writeText("echo \"\$JAVA_HOME\" > compilado\n")
            // As pasted in a terminal: the shell goes on after a line that fails.
            val p = ProcessBuilder("bash", "-c", block).directory(root).redirectErrorStream(true).redirectOutput(File(tmp.root, "out.txt"))
                .apply { environment()["JAVA_HOME"] = "/anterior" }.start()
            assertTrue(p.waitFor(60, TimeUnit.SECONDS))
            assertEquals("$doc, jdk.sh exits $exit", expected, File(root, "compilado").isFile)
            if (expected) assertEquals("/fijado", File(root, "compilado").readText().trim())
        }
    }

    @Test fun itNeverWritesOverAFolderThatIsThere() {
        jdk.mkdirs()
        val (code, text) = install()
        assertNotEquals(text, 0, code)
        assertEquals(emptyList<String>(), calls("curl"))
        assertEquals(emptyList<String>(), jdk.list()!!.toList())
        for (bad in listOf(arrayOf(), arrayOf(""), arrayOf(jdk.path, "x"))) assertEquals(bad.toList().toString(), 2, install(*bad).first)
    }
}
