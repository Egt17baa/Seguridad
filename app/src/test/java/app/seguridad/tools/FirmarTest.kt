// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Base64
import java.util.concurrent.TimeUnit

/**
 * 3.0, task P.5 (RP-22): how scripts/publicar/firmar.sh treats the key, with an apksigner that only writes down what it is
 * given, so it runs in every CI. What the real one gives is seen by scripts/publicar/ensayo-firma.sh. And Gradle, which runs
 * other people's code, no longer knows of the key.
 */
class FirmarTest {
    @get:Rule val tmp = TemporaryFolder()

    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, ".github/workflows/build-apk.yml").isFile }
    private val key = mapOf(
        "CLAVE_BASE64" to Base64.getMimeEncoder(76, byteArrayOf(10)).encodeToString(ByteArray(300) { it.toByte() }), "CLAVE_ALMACEN" to "almacen-7f3a",
        "CLAVE_ALIAS" to "alias-91bc", "CLAVE_ENTRADA" to "entrada-c04d",
    )

    /** B-2 of the review of P.5: what firmar.sh and everything it starts leave outside RUNNER_TEMP, and what it says when it goes well. */
    private val elsewhere get() = File(tmp.root, "elsewhere")

    /** Its code, all it wrote, and whether the output is there. [fake]: what apksigner does at the end. */
    private fun sign(env: Map<String, String>, fake: String = "echo firmado > \"\$salida\""): Triple<Int, String, Boolean> {
        val version = Regex("(?m)^buildTools=(.+)$").find(File(repo, "sdk-versions.properties").readText())!!.groupValues[1]
        val temp = File(tmp.root, "temp").apply { deleteRecursively(); mkdirs() }
        File(tmp.root, "sdk/build-tools/$version/apksigner").apply {
            parentFile!!.mkdirs()
            writeText(
                "#!/usr/bin/env bash\n" + """
                printf '%s\n' "¤@" > "¤VISTO.args"
                while [ ¤# -gt 0 ]; do case "¤1" in --ks) almacen="¤2" ;; --out) salida="¤2" ;; esac; shift; done
                stat -c %a "¤almacen" > "¤VISTO.modo"
                sha256sum < "¤almacen" > "¤VISTO.suma"
                env > "¤VISTO.env"
                echo "IOException: ¤CLAVE_ALMACEN ¤CLAVE_ENTRADA ¤CLAVE_ALIAS ¤(tr '\n' ' ' < "¤VISTO.args")" | tee /dev/stderr
                """.trimIndent().replace('¤', '$') + "\n$fake\n",
            )
            assertTrue(setExecutable(true))
        }
        elsewhere.apply { deleteRecursively(); mkdirs() }
        val input = File(tmp.root, "sin.apk").apply { writeText("apk") }
        val output = File(tmp.root, "output/out.apk").apply { parentFile!!.deleteRecursively(); parentFile!!.mkdirs() }
        // RP5-3 of the repaso of P.5: what a step leaves here is public, and GitHub only hides a secret as it is written.
        val github = listOf("GITHUB_STEP_SUMMARY", "GITHUB_OUTPUT", "GITHUB_ENV", "GITHUB_PATH").associateWith { File(tmp.root, it).apply { writeText("") } }
        val log = File(tmp.root, "log.txt")
        val p = ProcessBuilder("bash", File(repo, "scripts/publicar/firmar.sh").path, input.path, output.path).redirectErrorStream(true).redirectOutput(log).apply {
            environment().keys.removeAll(key.keys)
            environment() += github.mapValues { it.value.path }
            environment() += env + mapOf("RUNNER_TEMP" to temp.path, "ANDROID_HOME" to File(tmp.root, "sdk").path, "VISTO" to File(tmp.root, "visto").path, "TMPDIR" to elsewhere.path, "HOME" to elsewhere.path)
        }.start()
        assertTrue("it does not end", p.waitFor(60, TimeUnit.SECONDS))
        assertEquals("nothing is left of the keystore", emptyList<String>(), temp.list()!!.toList())
        assertEquals("nothing is left anywhere else", emptyList<String>(), elsewhere.list()!!.toList())
        assertEquals("nothing is left next to the APK", if (output.isFile) listOf("out.apk") else emptyList(), output.parentFile!!.list()!!.toList())
        for ((name, file) in github) assertEquals("nothing goes to $name", "", file.readText())
        return Triple(p.exitValue(), log.readText(), output.isFile)
    }

    private fun seen(what: String) = File(tmp.root, "visto.$what").readText()

    @Test fun theKeyIsNeverInTheArgumentsNorLeftBehind() {
        val (code, text, signed) = sign(key)
        assertEquals(text, 0, code)
        assertTrue(signed)
        // That line and nothing else: no password, no keystore, whatever its form.
        assertEquals("firmar: ${File(tmp.root, "output/out.apk").path}, solo con v2\n", text)
        val args = seen("args").lines()
        for (secret in listOf("CLAVE_BASE64", "CLAVE_ALMACEN", "CLAVE_ENTRADA")) assertTrue(secret, key.getValue(secret).lines().none { it in seen("args") })
        for ((option, value) in listOf(
            "--ks-pass" to "env:CLAVE_ALMACEN", "--key-pass" to "env:CLAVE_ENTRADA", "--ks-key-alias" to "alias-91bc",
            // DP-3: only v2, as what is already published. apksigner adds v3 by itself.
            "--v1-signing-enabled" to "false", "--v2-signing-enabled" to "true", "--v3-signing-enabled" to "false", "--v4-signing-enabled" to "false",
            "--alignment-preserved" to "true",
        )) assertEquals(option, listOf(value), args.windowed(2).filter { it[0] == option }.map { it[1] })
        assertEquals("600", seen("modo").trim())
        assertEquals(java.security.MessageDigest.getInstance("SHA-256").digest(ByteArray(300) { it.toByte() }).joinToString("") { "%02x".format(it) }, seen("suma").substringBefore(" "))
        assertTrue("apksigner does not need the keystore in its environment", "CLAVE_BASE64" !in seen("env"))
    }

    @Test fun whatFailsSaysWhyWithoutAnyValueAndLeavesNoApk() {
        fun fails(why: String, env: Map<String, String>, fake: String = "exit 3") {
            val (code, text, signed) = sign(env, fake)
            assertEquals(text, 1, code)
            assertTrue(text, why in text)
            assertTrue(text, !signed)
            for (value in key.values.flatMap { it.lines() }) assertTrue(text, value !in text)
        }
        for (name in key.keys) {
            fails("falta $name", key - name)
            fails("falta $name", key + (name to ""))
        }
        fails("CLAVE_BASE64 no es", key + ("CLAVE_BASE64" to "%%%"))
        fails("apksigner no ha podido firmar", key)
        fails("apksigner no ha podido firmar", key, "echo a medias > \"\$salida\"; exit 3")
    }

    @Test fun gradleKnowsNothingOfTheKey() {
        fun problems(gradle: String): List<String> {
            val code = gradle.lines().filter { !it.trimStart().startsWith("//") }
            val bad = listOf("SEGURIDAD_", "keystore.properties", "getenv", "environmentVariable", "checkReleaseKey").filter { b -> code.any { b in it } }
            val signing = code.map { it.trim() }.filter { "signingConfig " in it || "storeFile" in it }
            // One of these for each test variant: pruebaAbort, pruebaCampo and canario.
            val debug = "signingConfig = signingConfigs.getByName(\"debug\")"
            val expected = listOf("storeFile = file(\"debug.keystore\")", "signingConfig = if (firmaDePrueba) signingConfigs.getByName(\"debug\") else null", debug, debug, debug)
            return bad + if (signing == expected) emptyList() else signing
        }
        val gradle = File(repo, "app/build.gradle.kts").readText()
        assertEquals(emptyList<String>(), problems(gradle))
        assertTrue(problems(gradle.replace("if (firmaDePrueba) ", "").replace("(\"debug\") else null", "(\"debug\")")).isNotEmpty())
        assertTrue(problems(gradle + "\nval x = System.getenv(\"X\")\n").isNotEmpty())
        // The file that used to have it stays out of Git, if someone still has it.
        assertTrue("keystore.properties" in File(repo, ".gitignore").readLines())
    }
}
