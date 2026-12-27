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
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 3.0, task P.3 (AD-11): the Android platform, the build-tools and the NDK that compile the APK are pinned with their SHA-256
 * in sdk-versions.properties, they are the ones Gradle uses, and scripts/android-sdk.sh installs nothing if one of them is
 * not that file. The script runs here on a copy of the repository's two files, with small zips and a `curl` that serves
 * them. That the workflow uses it is checked by WorkflowHardeningTest.
 */
class SdkFijadoTest {
    @get:Rule val tmp = TemporaryFolder()

    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, ".github/workflows/build-apk.yml").isFile }
    private val google = "https://dl.google.com/android/repository/"

    private fun props(): Map<String, String> = File(repo, "sdk-versions.properties").readLines()
        .filter { it.isNotBlank() && !it.startsWith("#") }.associate { it.substringBefore("=") to it.substringAfter("=") }

    private fun only(file: String, regex: String): String = Regex(regex, RegexOption.MULTILINE).findAll(File(repo, file).readText()).toList()
        .also { assertEquals("$file: $regex", 1, it.size) }.single().groupValues[1]

    @Test fun eachPackageHasItsSha256AndComesFromGoogle() {
        val p = props()
        assertEquals(
            setOf("platformPackage", "platformUrl", "platformSha256", "buildTools", "buildToolsUrl", "buildToolsSha256", "ndk", "ndkUrl", "ndkSha256") +
                // The JDK is of scripts/jdk.sh: JdkFijadoTest.
                setOf("jdkVersion", "jdkX64Url", "jdkX64Sha256", "jdkArm64Url", "jdkArm64Sha256"),
            p.keys,
        )
        for (name in listOf("platform", "buildTools", "ndk")) {
            assertTrue(name, Regex("[0-9a-f]{64}").matches(p.getValue("${name}Sha256")))
            assertTrue(name, Regex(Regex.escape(google) + "[A-Za-z0-9._-]+[.]zip").matches(p.getValue("${name}Url")))
        }
    }

    @Test fun theyAreTheOnesGradleUses() {
        val p = props()
        assertEquals("android-${only("app/build.gradle.kts", """^    compileSdk = (\d+)$""")}.0", p["platformPackage"])
        assertEquals(only("app/build.gradle.kts", """^    buildToolsVersion = "([^"]+)"$"""), p["buildTools"])
        assertEquals(only("gradle/nucleo.gradle.kts", """^val nucleoNdkFijado = "([^"]+)"$"""), p["ndk"])
    }

    @Test fun onlyTheEmulatorUsesSdkmanager() {
        val users = listOf(".github/workflows", "scripts").flatMap { d -> File(repo, d).walkTopDown().filter { it.isFile } }
            .filter { f -> f.readText().lines().any { !it.trimStart().startsWith("#") && "sdkmanager" in it } }
            .map { it.relativeTo(repo).invariantSeparatorsPath }
        assertEquals(listOf("scripts/emulador/arrancar.sh"), users)
    }

    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    private fun zip(files: Map<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> for ((name, text) in files) { z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() } }
    }.toByteArray()

    private val platform = zip(
        mapOf(
            "android-37.0/source.properties" to "Pkg.Revision=2\nAndroidVersion.ApiLevel=37.0\nAndroidVersion.ExtensionLevel=22\nAndroidVersion.IsBaseSdk=true\nLayoutlib.Api=15\n",
            "android-37.0/android.jar" to "x",
        ),
    )
    private val buildTools = zip(mapOf("android-37.0/source.properties" to "Pkg.UserSrc=false\nPkg.Revision=37.0.0\n", "android-37.0/aapt2" to "x"))
    private val ndk = zip(
        mapOf("android-ndk-r30/source.properties" to "Pkg.Desc = Android NDK\nPkg.Revision = 30.0.16248370\n", "android-ndk-r30/toolchains/llvm/x" to "x"),
    )

    private val sdk get() = File(tmp.root, "sdk")
    private val calls get() = File(tmp.root, "calls").takeIf { it.isFile }?.readLines().orEmpty()

    /** The script on a repository whose sums are those of the small zips, changed by [edit]; [served] is what `curl` gives. */
    private fun install(
        vararg args: String = arrayOf(sdk.path),
        served: Map<String, ByteArray> = mapOf("platform.zip" to platform, "bt.zip" to buildTools, "ndk.zip" to ndk),
        edit: (String) -> String = { it },
    ): Pair<Int, String> {
        val root = File(tmp.root, "repo").apply { deleteRecursively(); File(this, "scripts").mkdirs() }
        File(repo, "scripts/android-sdk.sh").copyTo(File(root, "scripts/android-sdk.sh"))
        File(root, "sdk-versions.properties").writeText(
            edit(
                "# a comment\nplatformPackage=android-37.0\nplatformUrl=${google}platform.zip\nplatformSha256=${sha256(platform)}\n" +
                    "buildTools=37.0.0\nbuildToolsUrl=${google}bt.zip\nbuildToolsSha256=${sha256(buildTools)}\n" +
                    "ndk=30.0.16248370\nndkUrl=${google}ndk.zip\nndkSha256=${sha256(ndk)}\n",
            ),
        )
        val web = File(tmp.root, "web").apply { deleteRecursively(); mkdirs() }
        for ((name, bytes) in served) File(web, name).writeBytes(bytes)
        val bin = File(tmp.root, "bin").apply { mkdirs() }
        File(bin, "curl").apply {
            writeText(
                """
                |#!/usr/bin/env bash
                |while [ "${'$'}#" -gt 1 ]; do if [ "${'$'}1" = -o ]; then out="${'$'}2"; shift; fi; shift; done
                |echo "${'$'}1" >> '${tmp.root}/calls'
                |cp "${web.path}/${'$'}{1##*/}" "${'$'}out"
                |
                """.trimMargin(),
            )
            assertTrue(setExecutable(true))
        }
        val out = File(tmp.root, "out.txt")
        val p = ProcessBuilder("bash", File(root, "scripts/android-sdk.sh").path, *args).directory(tmp.root).redirectErrorStream(true).redirectOutput(out)
            .apply { environment()["PATH"] = "${bin.path}:${environment()["PATH"]}" }.start()
        assertTrue("it does not end", p.waitFor(60, TimeUnit.SECONDS))
        return p.exitValue() to out.readText()
    }

    private fun installed(): List<String> = sdk.walkTopDown().filter { it.isFile }.map { it.relativeTo(sdk).invariantSeparatorsPath }.sorted().toList()

    @Test fun itInstallsTheThreeAndDoesNotDownloadThemAgain() {
        val (code, text) = install()
        assertEquals(text, 0, code)
        assertEquals("ANDROID_HOME=${sdk.canonicalPath}", text.trimEnd().lines().last())
        for (f in listOf("platforms/android-37.0/android.jar", "build-tools/37.0.0/aapt2", "ndk/30.0.16248370/toolchains/llvm/x")) assertTrue(f, f in installed())
        assertTrue("<api-level>37.0</api-level>" in File(sdk, "platforms/android-37.0/package.xml").readText())
        assertEquals("nothing else is left", setOf("platforms", "build-tools", "ndk"), sdk.list()!!.toSet())
        assertEquals(3, calls.size)
        val (again, textAgain) = install()
        assertEquals(textAgain, 0, again)
        assertEquals("ANDROID_HOME=${sdk.canonicalPath}", textAgain.trimEnd().lines().last())
        assertEquals("nothing is downloaded again", 3, calls.size)
    }

    /** H-5 of the review: a directory with only the mark is not an installed package. */
    @Test fun theMarkAloneIsNotAnInstalledPackage() {
        File(sdk, "ndk/30.0.16248370/.sha256").apply { parentFile!!.mkdirs(); writeText(sha256(ndk) + "\n") }
        val (code, text) = install()
        assertEquals(text, 0, code)
        assertTrue("ndk/30.0.16248370/toolchains/llvm/x" in installed())
        assertEquals(3, calls.size)
    }

    @Test fun aZipWithAnotherSumLeavesNothingInstalled() {
        val good = mapOf("platform.zip" to platform, "bt.zip" to buildTools, "ndk.zip" to ndk)
        for (name in good.keys) {
            // One byte, in the middle.
            val changed = good.getValue(name).copyOf().also { it[it.size / 2] = (it[it.size / 2].toInt() xor 1).toByte() }
            val (code, text) = install(served = good + (name to changed))
            assertNotEquals("$name: $text", 0, code)
            assertTrue(text, "SHA-256" in text)
            assertFalse(text, "ANDROID_HOME=" in text)
            assertEquals(name, emptyList<String>(), sdk.list().orEmpty().toList())
        }
        // The same with another sum in the file.
        val (code, text) = install { it.replace(sha256(ndk), sha256(platform)) }
        assertNotEquals(text, 0, code)
        assertEquals(emptyList<String>(), sdk.list().orEmpty().toList())
    }

    @Test fun aMissingOrOddValueInTheFileStopsBeforeDownloading() {
        for ((what, edit) in mapOf<String, (String) -> String>(
            "no sum" to { it.replace(Regex("ndkSha256=.*\n"), "") },
            "an empty sum" to { it.replace(Regex("ndkSha256=.*\n"), "ndkSha256=\n") },
            "a SHA-1" to { it.replace(Regex("ndkSha256=.*\n"), "ndkSha256=5107f898313790e449e87eee2183d9a20602dee9\n") },
            "two sums" to { it + "ndkSha256=${sha256(platform)}\n" },
            "another host" to { it.replace("ndkUrl=$google", "ndkUrl=https://example.org/") },
            "no TLS" to { it.replace("ndkUrl=https:", "ndkUrl=http:") },
            "a version with a path" to { it.replace("ndk=30.0.16248370", "ndk=../../x") },
        )) {
            // With an NDK that nobody checked already there, an empty sum must not pass as «already installed».
            File(sdk, "ndk/30.0.16248370").mkdirs()
            val (code, text) = install(edit = edit)
            assertNotEquals("$what: $text", 0, code)
            assertFalse(what, "ANDROID_HOME=" in text)
            assertEquals(what, emptyList<String>(), calls)
            assertEquals(what, listOf("ndk"), sdk.list().orEmpty().toList())
        }
    }

    @Test fun aZipThatIsAnotherVersionLeavesNothingInstalled() {
        for ((what, edit) in mapOf<String, (String) -> String>(
            "platform" to { it.replace("platformPackage=android-37.0", "platformPackage=android-37.2") },
            "build-tools" to { it.replace("buildTools=37.0.0", "buildTools=36.0.0") },
            "ndk" to { it.replace("ndk=30.0.16248370", "ndk=29.0.1") },
        )) {
            val (code, text) = install(edit = edit)
            assertNotEquals("$what: $text", 0, code)
            assertEquals(what, emptyList<String>(), sdk.list().orEmpty().toList())
        }
    }

    @Test fun itReplacesWhatNobodyCheckedAndTouchesNothingElse() {
        File(sdk, "ndk/30.0.16248370/other").apply { parentFile!!.mkdirs(); writeText("x") }
        File(sdk, "build-tools/36.0.0/aapt2").apply { parentFile!!.mkdirs(); writeText("x") }
        File(sdk, "cmdline-tools/latest/x").apply { parentFile!!.mkdirs(); writeText("x") }
        val (code, text) = install()
        assertEquals(text, 0, code)
        assertFalse("ndk/30.0.16248370/other" in installed())
        assertTrue("build-tools/36.0.0/aapt2" in installed())
        assertTrue("cmdline-tools/latest/x" in installed())
    }

    @Test fun soloInstallsOnlyTheBuildTools() {
        val (code, text) = install(sdk.path, "--solo", "build-tools")
        assertEquals(text, 0, code)
        assertEquals(listOf("build-tools"), sdk.list()!!.toList())
        assertEquals(listOf("${google}bt.zip"), calls)
        for (bad in listOf(arrayOf(), arrayOf(sdk.path, "--solo"), arrayOf(sdk.path, "--solo", "ndk"), arrayOf(sdk.path, "x"))) {
            assertEquals(bad.toList().toString(), 2, install(*bad).first)
        }
    }

    /** scripts/check-manifest.sh reads the APK with the pinned aapt2, not with the newest that happens to be there. */
    @Test fun checkManifestUsesThePinnedBuildTools() {
        fun aapt2(version: String) = File(sdk, "build-tools/$version/aapt2").apply {
            parentFile!!.mkdirs()
            writeText("#!/usr/bin/env bash\necho $version >> '${tmp.root}/calls'\nexit 7\n")
            assertTrue(setExecutable(true))
        }
        val apk = File(tmp.root, "app.apk").apply { writeText("not a real one") }
        fun check(): Pair<Int, String> {
            val out = File(tmp.root, "out.txt")
            val p = ProcessBuilder("bash", "scripts/check-manifest.sh", apk.path).directory(repo).redirectErrorStream(true).redirectOutput(out)
                .apply { environment().apply { put("ANDROID_HOME", sdk.path); remove("AAPT2") } }.start()
            assertTrue("it does not end", p.waitFor(60, TimeUnit.SECONDS))
            return p.exitValue() to out.readText()
        }
        aapt2("99.0.0")
        val (code, text) = check()
        assertEquals(text, 2, code)
        assertEquals("without the pinned one it stops", emptyList<String>(), calls)
        val pinned = props().getValue("buildTools")
        aapt2(pinned)
        check()
        assertEquals(setOf(pinned), calls.toSet())
    }
}
