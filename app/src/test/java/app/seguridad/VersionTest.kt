// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * RP-24 (3.0, task P.4): the versionCode is written next to the versionName and comes from it (major × 10000 + minor × 100 +
 * patch), never again from the CI's run number: the same source always gives the same APK. And what the APK would say of the
 * machine or of the clone it was compiled in stays out of it.
 */
class VersionTest {
    private val repo = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "README.md").isFile && File(it, "app").isDirectory }
    private val gradle = File(repo, "app/build.gradle.kts").readText()
    private val workflow = File(repo, ".github/workflows/build-apk.yml").readText()

    /** null if [version] is not exactly X.Y.Z, with no leading zeros and Y and Z below 100. */
    private fun codigoDe(version: String): Int? {
        val n = "(0|[1-9][0-9]*)"
        val (major, minor, patch) = Regex("$n\\.$n\\.$n").matchEntire(version)?.destructured?.toList()?.map { it.toInt() } ?: return null
        return if (minor > 99 || patch > 99) null else major * 10_000 + minor * 100 + patch
    }

    private fun problems(gradle: String): List<String> {
        val found = mutableListOf<String>()
        val code = gradle.lines().map { it.substringBefore(" //").trim() }.filterNot { it.startsWith("//") }
        val name = code.mapNotNull { Regex("""versionName = "([^"]*)"""").matchEntire(it)?.groupValues?.get(1) }
        val number = code.mapNotNull { Regex("""versionCode = ([0-9]+)""").matchEntire(it)?.groupValues?.get(1)?.toInt() }
        if (code.count { "versionName" in it } != 1 || name.size != 1) found += "versionName is not one literal: $name"
        if (code.count { "versionCode" in it } != 1 || number.size != 1) found += "versionCode is not one literal: $number"
        if (found.isEmpty() && codigoDe(name[0]) != number[0]) found += "versionCode ${number[0]} is not that of ${name[0]}"
        val block = code.joinToString("\n")
        if ("dependenciesInfo {\nincludeInApk = false\nincludeInBundle = false\n}" !in block) found += "the metadata of the dependencies, for Google, goes in the APK"
        if ("vcsInfo.include = false" !in block.substringAfter("\nrelease {\n", "").substringBefore("\n}")) found += "the commit of the clone goes in the APK"
        return found
    }

    @Test fun theCodeComesFromTheName() {
        assertEquals(20103, codigoDe("2.1.3"))
        assertEquals(30000, codigoDe("3.0.0"))
        assertEquals(30102, codigoDe("3.1.2"))
        for (bad in listOf("3.0", "3.0.0-rc1", "03.0.0", "3.100.0", "3.0.100")) assertNull(bad, codigoDe(bad))
    }

    @Test fun theVersionIsWrittenAndTheApkSaysNothingOfItsClone() {
        assertEquals(emptyList<String>(), problems(gradle))
        val code = Regex("""versionCode = ([0-9]+)""").find(gradle)!!.groupValues[1].toInt()
        // Above any run number of the CI: the APKs up to the 2.1.3 carried it, and the tests of the branches too.
        assertTrue("$code", code > 10_000)
        for ((from, to) in listOf(
            "versionCode = $code" to "versionCode = ${code + 1}",
            "versionCode = $code" to "versionCode = (project.findProperty(\"versionCode\") as String?)?.toInt() ?: $code",
            "versionName = \"" to "versionName = \"9",
            "includeInApk = false" to "includeInApk = true",
            "includeInBundle = false" to "includeInBundle = true",
            "vcsInfo.include = false" to "vcsInfo.include = true",
        )) {
            assertTrue(from, from in gradle)
            assertTrue(to, problems(gradle.replaceFirst(from, to)).isNotEmpty())
        }
        assertFalse("findProperty(\"versionCode\")" in gradle)
        assertFalse("PversionCode" in workflow)
        assertFalse("github.run_number" in workflow || "GITHUB_RUN_NUMBER" in workflow)
    }

    /** R34-1 (owner, 23-12-2026): Android 13 or later, in Gradle, in the guard of the published APK and in what is said. */
    @Test
    fun android13IsTheLowestOne() {
        val repo = generateSequence(java.io.File(".").absoluteFile) { it.parentFile }.first { java.io.File(it, "docs/PUBLICAR.md").exists() }
        fun text(path: String) = java.io.File(repo, path).readText()
        assertEquals(listOf("33"), Regex("(?m)^ *minSdk = (\\d+)$").findAll(text("app/build.gradle.kts")).map { it.groupValues[1] }.toList())
        assertEquals(listOf("33"), Regex("(?m)^MIN_SDK=(\\d+)$").findAll(text("scripts/check-manifest.sh")).map { it.groupValues[1] }.toList())
        val readme = text("README.md")
        for (said in listOf("La 3.0 necesita Android 13 o posterior y no se instala encima.", "**Clavero 3.0 necesita Android 13 o posterior.** En un Android anterior no se puede instalar.", "Con la 3.0, que necesita Android 13 o posterior, basta con firmar otra vez el texto"))
            assertTrue(said, said in readme)
    }

    /** R34-2: the core is linked for the lowest Android of the app, no other, in the four places that compile it for a phone. */
    @Test
    fun theCoreIsBuiltForTheLowestAndroidOfTheApp() {
        val minSdk = Regex("(?m)^ *minSdk = (\\d+)$").find(gradle)!!.groupValues[1]
        val places = mapOf("gradle/nucleo.gradle.kts" to 1, ".github/workflows/build-apk.yml" to 2, "scripts/publicar/reproducir.sh" to 1)
        for ((path, times) in places) {
            val code = File(repo, path).readLines().map { it.trim() }.filterNot { it.startsWith("#") || it.startsWith("//") }.joinToString("\n")
            assertEquals(path, times, Regex("""cargo ndk |"cargo", "ndk",""").findAll(code).count())
            assertEquals(path, List(times) { minSdk }, Regex("""(?:cargo ndk --platform |"cargo", "ndk", "--platform", ")(\d+)""").findAll(code).map { it.groupValues[1] }.toList())
        }
    }
}
