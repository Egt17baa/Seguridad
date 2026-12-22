// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * 3.0, part 1 (task 1.7 bis, L-1): Clavero moves to GPL-3.0-only (the owner's decision of 19-12-2026; the Abogado's
 * opinion `sdd-3.0/abogado-3.0-gplv3.md` and its addendum, O-1 to O-10; the director's brief, RB-1 to RB-10). The
 * licence texts by their sums, the NOTICE with its header, the sentence on what was published before and the terms of
 * section 7 (the same as EgtKorin's but the name), the core's licence and its by-name exception in cargo-deny, the texts
 * of the app, the README, CLAUDE.md and the PR template, and the check of the tag apache-2.0-final.
 */
class LicenciaGplTest {
    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, "app/src/main/java").isDirectory && File(it, "nucleo/Cargo.toml").isFile }

    private fun file(path: String) = File(repo, path)
    private fun read(path: String) = file(path).readText()
    private fun flat(text: String) = text.replace(Regex("\\s+"), " ")
    private fun sha256(path: String) =
        MessageDigest.getInstance("SHA-256").digest(file(path).readBytes()).joinToString("") { "%02x".format(it) }

    // --- The licence texts (O-2 of the opinion, RB-8, R-1) ---

    @Test
    fun laLicenciaEsLaGpl3Literal() {
        // The text of gnu.org/licenses/gpl-3.0.txt, byte for byte the same as EgtKorin's (35 149 bytes).
        assertEquals(35_149L, file("LICENSE").length())
        assertEquals("3972dc9744f6499f0f9b2dbf76696f2ae7ad8af9b23dde66d6af86c9dfb36986", sha256("LICENSE"))
        assertArrayEquals("the asset gpl-3.0.txt is LICENSE", file("LICENSE").readBytes(), file("app/src/main/assets/licenses/gpl-3.0.txt").readBytes())
    }

    @Test
    fun elTextoDeApacheEstaEnLicensesYElAssetNoCambia() {
        // RB-8: the canonical text, the same as EgtKorin's; not the old LICENSE, which had another indentation.
        assertEquals("cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30", sha256("LICENSES/Apache-2.0.txt"))
        assertEquals("58d1e17ffe5109a7ae296caafcadfdbe6a7d176f0bc4ab01e12a689b0499d8bd", sha256("app/src/main/assets/licenses/apache-2.0.txt"))
    }

    @Test
    fun elAssetDelNoticeEsElNotice() {
        assertArrayEquals("the asset notice.txt is NOTICE", file("NOTICE").readBytes(), file("app/src/main/assets/licenses/notice.txt").readBytes())
    }

    @Test
    fun checkAssetsExigeLaGplYElNotice() {
        // RB-14 (C-2): LicensesScreen reads them strictly, so a missing one would only leave its button off, without a
        // sign; the GPL and term (b) ask for them with the binary. checkAssets fails the build without them.
        for (asset in LICENSE_ASSETS) assertTrue("the asset $asset is in the app", file("app/src/main/assets/$asset").isFile)
        val gradle = read("app/build.gradle.kts")
        val task = gradle.substringAfter("val checkAssets = tasks.register(\"checkAssets\")").substringBefore("tasks.named(\"check\")")
        val required = task.substringAfter("val licenseTexts = listOf(", "").substringBefore(")")
        for (asset in LICENSE_ASSETS) assertTrue("checkAssets requires $asset", "\"$asset\"" in required)
        assertTrue("checkAssets fails without them", "val missingLicenses = licenseTexts - packed" in task)
    }

    // --- NOTICE (O-3 of the opinion, O-1 and O-10 of the addendum, §2.2 of the brief) ---

    @Test
    fun elNoticeEmpiezaPorSuCabecera() {
        val notice = read("NOTICE")
        assertTrue("NOTICE starts with the header of §2.2:\n${notice.take(1200)}", notice.startsWith(NOTICE_HEADER))
        assertFalse("the Apache sentence of the old header is gone", "This product is licensed under the Apache License" in notice)
    }

    @Test
    fun elNoticeDiceQueLoAnteriorEstaConApache() {
        val notice = read("NOTICE")
        val m = BEFORE.find(flat(notice))
        assertNotNull("NOTICE has the sentence of O-10 of the addendum, with a date and a 40-character hash", m)
        val (date, hash) = m!!.destructured
        LocalDate.parse(date) // AAAA-MM-DD, a real date
        assertEquals(40, hash.length)
        assertEquals("one hash next to «tag apache-2.0-final»", 1, Regex("[0-9a-f]{40} \\(tag apache-2\\.0-final\\)").findAll(flat(notice)).count())
        assertTrue("the header comes right before it", flat(notice).indexOf(m.value) == flat(NOTICE_HEADER).length)
    }

    @Test
    fun elNoticeLlevaLosTerminosDeLaSeccion7DeEgtKorin() {
        val notice = read("NOTICE")
        assertTrue("the block of section 7, byte for byte (O-1 of the addendum)", SECTION_7 in notice)
        assertEquals("only once", 1, notice.split(SECTION_7).size - 1)
        val b = notice.indexOf(SECTION_7)
        assertTrue("after the sentence on what was published before", b > notice.indexOf("LICENSES/Apache-2.0.txt."))
        val third = notice.indexOf("It includes third-party components under their own licenses")
        assertTrue("and before the third-party components, which do not change", third > b)
        assertTrue("the crates block is still there", "\n--- crates ---\n" in notice && "\n--- fin de crates ---" in notice)
        // EgtKorin's block, with «EgtKorin» in place of «Clavero» (checked by hand against 093ad8b: R-1 of the addendum).
        assertFalse("EgtKorin" in SECTION_7)
    }

    // --- The core (O-9 of the opinion) ---

    @Test
    fun elNucleoEsGplYDenySoloLaPermitePorNombre() {
        assertTrue(Regex("""(?m)^license = "GPL-3.0-only"$""").containsMatchIn(read("nucleo/Cargo.toml")))
        val deny = read("nucleo/deny.toml")
        val licenses = deny.substringAfter("\n[licenses]\n").substringBefore("\n[")
        val allow = Regex("""(?s)\nallow = \[(.*?)]""").find("\n" + licenses)!!.groupValues[1]
        assertFalse("GPL is never in allow: a third-party GPL crate still fails", "GPL" in allow)
        val exceptions = Regex("""(?m)^exceptions = (.*)$""").findAll(licenses).map { it.groupValues[1] }.toList()
        assertEquals(listOf("""[{ crate = "clavero_nucleo", allow = ["GPL-3.0-only"] }]"""), exceptions)
        assertTrue("permissive by default (dictamen GPLv3, O-8)" in deny.lineSequence().takeWhile { it.startsWith("#") }.joinToString(" "))
        assertEquals("only one exceptions key in the file", 1, Regex("(?m)^exceptions").findAll(deny).count())
    }

    // --- The app (O-6 of the opinion, §2.3 of the brief) ---

    @Test
    fun laPantallaDeLicenciasDiceLaLicenciaYMuestraElNotice() {
        val screen = read("app/src/main/java/app/seguridad/ui/screens/LicensesScreen.kt")
        val literals = kotlinLiterals(screen).map { it.second }
        for (text in listOf(LICENSES_INTRO, LICENSES_SOURCE, "Aviso legal de Clavero (NOTICE)", "Ver el aviso legal", "Ocultar el aviso legal")) {
            assertTrue("Licencias says «$text»", text in literals)
        }
        assertFalse("the old line is gone", "Clavero solo usa componentes de código abierto con licencia libre y gratuita." in literals)
        val first = screen.substringAfter("private val components = listOf(").trimStart().lineSequence().first()
        assertEquals("Clavero is the first entry", CLAVERO_ENTRY, first)
        assertTrue("the NOTICE card reads notice.txt", "\"notice.txt\"" in screen)
    }

    @Test
    fun ajustesDiceLaLicencia() {
        val literals = kotlinLiterals(read("app/src/main/java/app/seguridad/ui/screens/SettingsScreen.kt")).map { it.second }
        assertTrue(SETTINGS_LICENSE in literals)
    }

    @Test
    fun ningunTextoDeLaAppDiceQueSuLicenciaEsApache() {
        val java = file("app/src/main/java")
        val bad = java.walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { f ->
            val path = f.relativeTo(java).invariantSeparatorsPath
            kotlinLiterals(f.readText()).filter { (_, lit) ->
                "Apache" in lit && (path != "app/seguridad/ui/screens/LicensesScreen.kt" || "Clavero es" in lit || "código es abierto" in lit)
            }.map { "$path:${it.first} «${it.second}»" }
        }.toList()
        assertTrue("Apache outside the third-party entries of Licencias:\n" + bad.joinToString("\n"), bad.isEmpty())
        // The only «licencia Apache-2.0» about Clavero is the one on the versions up to 2.1.3.
        val screen = kotlinLiterals(read("app/src/main/java/app/seguridad/ui/screens/LicensesScreen.kt")).map { it.second }
        assertEquals(listOf(CLAVERO_NOTE), screen.filter { "licencia Apache-2.0" in it })
    }

    // --- The README, CLAUDE.md and the PR template (O-10 and O-12 of the opinion, R-2 and R-3; §2.4 and §2.5 of the brief) ---

    @Test
    fun elReadmeDiceLaLicencia() {
        val readme = flat(read("README.md"))
        for (text in README_TEXTS) assertTrue("README: $text", flat(text) in readme)
        assertFalse("the old line 7", "**Licencia: [Apache-2.0](LICENSE).**" in readme)
        assertFalse("the old reason of line 204", "que no son compatibles con la Apache-2.0 de Clavero" in readme)
        assertFalse("the old rule of «Licencias»", "No se permiten GPL, AGPL, LGPL, SSPL ni licencias propietarias." in readme)
        assertFalse("the old step 2", "Si es copyleft o propietaria, no la añadas: cambia de biblioteca." in readme)
        assertFalse("C-3: the list there is of licences", "Si no está en esa lista, no la añadas" in readme)
        assertFalse("RB-15: the oracle is not the code as published", "tal como se publicó" in readme)
    }

    @Test
    fun claudeMdLlevaLaReglaNuevaYLaDeEgtKorin() {
        val text = read("CLAUDE.md")
        assertFalse("the old rule is gone", "Solo dependencias gratuitas y de licencia permisiva" in text)
        for (needle in listOf(
            "**Licencia de la app y de sus dependencias** (dictamen `sdd-3.0/abogado-3.0-gplv3.md` y su adenda, 19-12-2026,",
            "Clavero se publica con licencia **GPL-3.0-only** desde el *commit* del cambio, con los términos adicionales de la sección 7 que están en `NOTICE`",
            "donde la GPL-3.0-only solo se permite, por nombre, al crate propio",
            "`SPDX-License-Identifier: GPL-3.0-only` y `Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.`",
            "La etiqueta `apache-2.0-final` no se borra ni se mueve (`scripts/check-etiqueta-licencia.sh`).",
            "**Traer archivos de EgtKorin** (dueño, 19-12-2026;",
            // O-2 of abogado-1.9bis-twofish.md: the exception, only for Twofish, in the two rules.
            "**Única excepción, solo para Twofish** (dueño, 22-12-2026; director, R14-2; dictamen `sdd-3.0/abogado-1.9bis-twofish.md`):",
            "La única excepción a «solo crates de crates.io» es `nucleo/terceros/twofish-tablas/` (regla anterior).",
            "EgtKorin no se toca desde este repositorio: lo que haya que cambiar allí se le pregunta al dueño.",
            // O-2 of abogado-3.0-cabeceras.md (variant A): what carries the header, what does not, and the exceptions.
            "Los demás archivos propios (los documentos, el JSON, las listas de datos, los *assets*, los recursos de los tests, " +
                "`.gitignore`, `Cargo.lock`…) no la llevan y quedan cubiertos por `LICENSE` y `NOTICE`, pero ninguno puede declarar " +
                "otra licencia SPDX, y la CI falla con un tipo de archivo que no conoce, hasta que se clasifica.",
            "Las excepciones tienen nombre en ese script: los archivos de Gradle, lo de terceros, el registro de `docs/` y el oráculo " +
                "de los tests, que es la copia del código de la `v2.1.2` que hace `scripts/nucleo/copiar-oraculo.sh` y se publica con " +
                "la GPL-3.0-only como el resto (ese código, tal como está en la etiqueta `v2.1.2`, sigue disponible con Apache-2.0).",
        )) assertTrue("CLAUDE.md: $needle", needle in text)
        assertFalse("O-1: .claude/ has no exception of its own", "`.claude/`" in text.substringAfter("**Licencia de la app y de sus dependencias**").substringBefore("\n"))
        assertFalse("RB-15: the oracle is not the code as published", "tal como se publicó" in text)
    }

    @Test
    fun losTestsDeLicenciasSeRepitenSiCambiaUnoDeSusArchivos() {
        // C-5: the files these tests read outside the sources are inputs of the test tasks of the app and of jvm-check.
        for ((build, prefix) in listOf("app/build.gradle.kts" to "../", "jvm-check/build.gradle.kts" to "../")) {
            val inputs = read(build).substringAfter("inputs.files(\n        \"../README.md\"").substringBefore(".withPropertyName(\"textsReadByTests\")")
            for (path in listOf("LICENSE", "LICENSES/Apache-2.0.txt", "nucleo/Cargo.toml", "nucleo/deny.toml")) {
                assertTrue("$build: $path in textsReadByTests", "\"$prefix$path\"" in inputs)
            }
        }
    }

    @Test
    fun laPlantillaDePrDiceLaRegla() {
        val template = read(".github/pull_request_template.md")
        assertTrue(PR_LINE in template)
        assertFalse("Las dependencias nuevas son gratuitas y de licencia permisiva (Apache-2.0, MIT, BSD, ISC o CC BY para datos)." in template)
    }

    @Test
    fun elFlujoDeMaestroVeLaLicenciaNueva() {
        val flow = read(".maestro/p20-version-y-licencias.yaml")
        assertFalse("Clavero solo usa componentes" in flow)
        assertTrue("""assertVisible: 'Clavero es software libre con la Licencia Pública General de GNU, versión 3 \(GPL-3\.0-only\).*'""" in flow)
        assertTrue("it opens the GPL of the entry «Clavero»", "'.*GNU GENERAL PUBLIC LICENSE.*'" in flow && "text: \"Clavero\"" in flow)
        assertTrue("it opens the NOTICE", "tapOn: \"Ver el aviso legal\"" in flow && "section 7" in flow)
        // RB-16 (C-4): the version is checked by its shape, not by a fixed number that goes stale with each version.
        assertFalse("no fixed version", Regex("Clavero \\d+\\.\\d+\\.\\d+").containsMatchIn(flow.substringAfter("\n---\n")))
        assertTrue("the version by a regex", "visible: 'Clavero [0-9]+\\.[0-9]+\\.[0-9]+'" in flow)
        assertTrue("it is pending on a device", "`p20-version-y-licencias`" in read(".maestro/README.md").substringAfter("**Comprobaciones que faltan"))
    }

    // --- The tag apache-2.0-final (RB-3) ---

    @Test
    fun laCiCompruebaLaEtiqueta() {
        val ci = read(".github/workflows/build-apk.yml")
        val jvm = ci.substringAfter("\n  jvm-check:\n").substringBefore("\n  nucleo:")
        assertTrue("a required job runs the check", "run: bash scripts/check-etiqueta-licencia.sh" in jvm)
    }

    @Test
    fun laComprobacionDeLaEtiquetaFallaSinElHashDeLaEtiqueta() {
        val dir = Files.createTempDirectory("etiqueta").toFile()
        try {
            fun git(vararg args: String): String {
                val p = ProcessBuilder(listOf("git", "-c", "user.name=Prueba", "-c", "user.email=prueba@example.invalid", "-c", "tag.gpgSign=false", "-c", "commit.gpgSign=false") + args)
                    .directory(dir).redirectErrorStream(true).start()
                val out = p.inputStream.bufferedReader().readText()
                assertTrue("git ${args.joinToString(" ")}: $out", p.waitFor(60, TimeUnit.SECONDS) && p.exitValue() == 0)
                return out.trim()
            }
            git("init", "-q", "-b", "trabajo")
            File(dir, "a.txt").writeText("a\n")
            git("add", "a.txt")
            git("commit", "-q", "-m", "a")
            val tagged = git("rev-parse", "HEAD")
            File(dir, "a.txt").writeText("b\n")
            git("commit", "-q", "-am", "b")
            val other = git("rev-parse", "HEAD")
            val notice = File(dir, "NOTICE")
            fun noticeWith(hash: String) = notice.writeText(
                "Everything published in this repository before 2026-12-19, on any branch,\nthat is not marked with another " +
                    "licence, including every commit up to and\nincluding commit $hash\n(tag apache-2.0-final) and the releases\n",
            )
            fun check(): Pair<Int, String> {
                val pb = ProcessBuilder("bash", file("scripts/check-etiqueta-licencia.sh").path).directory(repo).redirectErrorStream(true)
                pb.environment()["ETIQUETA_PRUEBA"] = "1"
                pb.environment()["ETIQUETA_NOTICE"] = notice.path
                pb.environment()["ETIQUETA_REMOTO"] = dir.path
                val p = pb.start()
                val out = p.inputStream.bufferedReader().readText()
                assertTrue("the check ends", p.waitFor(60, TimeUnit.SECONDS))
                return p.exitValue() to out
            }

            noticeWith(tagged)
            val none = check()
            assertTrue("no tag: it fails, ${none.second}", none.first != 0 && "not in" in none.second)

            git("tag", "apache-2.0-final", tagged)
            val light = check()
            assertTrue("a lightweight tag is not enough: ${light.second}", light.first != 0 && "annotated" in light.second)

            git("tag", "-d", "apache-2.0-final")
            git("tag", "-a", "apache-2.0-final", tagged, "-m", "prueba")
            val ok = check()
            assertEquals(ok.second, 0, ok.first)

            noticeWith(other)
            val wrong = check()
            assertTrue("another hash: it fails and names both, ${wrong.second}", wrong.first != 0 && tagged in wrong.second && other in wrong.second)

            notice.writeText("no hash here\n")
            val missing = check()
            assertTrue("no hash in NOTICE: it fails, ${missing.second}", missing.first != 0 && "NOTICE" in missing.second)

            notice.writeText("commit $tagged (tag apache-2.0-final)\ncommit $other (tag apache-2.0-final)\n")
            val two = check()
            assertTrue("two different hashes: it fails, ${two.second}", two.first != 0 && "NOTICE" in two.second)

            // Without ETIQUETA_PRUEBA=1, exactly, the overrides are ignored: it reads the repository's NOTICE and origin.
            val script = read("scripts/check-etiqueta-licencia.sh")
            assertTrue("the overrides are for its own test only", "if [ \"\${ETIQUETA_PRUEBA:-}\" = \"1\" ]; then" in script)
            val code = script.lines().filterNot { it.trimStart().startsWith("#") }
            assertEquals("one guard, nothing else reads the switch", 1, code.count { "ETIQUETA_PRUEBA" in it })
            assertTrue("otherwise the repository's NOTICE and origin", "notice=\"\$raiz/NOTICE\"\nremoto=\"origin\"\n" in script)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun elNoticeDelRepositorioTieneUnSoloHashParaLaComprobacion() {
        val hashes = Regex("commit ([0-9a-f]{40}) \\(tag apache-2\\.0-final\\)").findAll(flat(read("NOTICE"))).map { it.groupValues[1] }.toSet()
        assertEquals(1, hashes.size)
    }

    // --- The licence header of every own file (L-2, RB-9; §3 of the brief) ---

    private fun runHeaders(root: File): Pair<Int, String> {
        val p = ProcessBuilder("bash", file("scripts/check-cabeceras.sh").path, root.path).directory(repo).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        assertTrue("the check ends", p.waitFor(120, TimeUnit.SECONDS))
        return p.exitValue() to out
    }

    @Test
    fun laCiCompruebaLasCabeceras() {
        val ci = read(".github/workflows/build-apk.yml")
        val jvm = ci.substringAfter("\n  jvm-check:\n").substringBefore("\n  nucleo:")
        assertTrue("a required job runs the check", "run: bash scripts/check-cabeceras.sh\n" in jvm)
        assertTrue("and checks that it catches a file without the header", "bash scripts/check-cabeceras.sh 2>&1" in jvm && "SinCabecera.kt" in jvm)
        assertTrue("the tag stays the last step", jvm.substringAfterLast("      - name: ").startsWith("The tag apache-2.0-final is on the commit NOTICE names\n"))
    }

    @Test
    fun laComprobacionDeCabecerasFallaConUnArchivoSinCabecera() {
        val dir = Files.createTempDirectory("cabeceras").toFile()
        try {
            fun git(vararg args: String) {
                val p = ProcessBuilder(listOf("git") + args).directory(dir).redirectErrorStream(true).start()
                val out = p.inputStream.bufferedReader().readText()
                assertTrue("git ${args.joinToString(" ")}: $out", p.waitFor(60, TimeUnit.SECONDS) && p.exitValue() == 0)
            }
            fun put(path: String, text: String) {
                File(dir, path).apply { parentFile.mkdirs() }.writeText(text)
                git("add", path)
            }
            git("init", "-q", "-b", "trabajo")
            put("app/src/main/java/A.kt", "$KT_HEADER\npackage a\n")
            put("scripts/a.sh", "#!/usr/bin/env bash\n$HASH_HEADER\necho a\n")
            put("a.yml", "$HASH_HEADER\nname: a\n")
            put("app/src/main/res/a.xml", "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n$XML_HEADER\n<a/>\n")
            put("app/src/test/java/app/seguridad/oraculo/crypto/B.kt", "// Oráculo\npackage b\n")
            put("docs/x/Probe.java", "class Probe {}\n")
            put(".claude/skills/x/a.md", "Sin cabecera, como todo documento\n")
            put("gradlew", "#!/bin/sh\n")
            put("README.md", "# Sin cabecera, y no hace falta\n")
            val ok = runHeaders(dir)
            assertEquals(ok.second, 0, ok.first)

            // O-1 of abogado-3.0-cabeceras.md: .claude/ has no exception; its code carries the header like the rest.
            put(".claude/skills/x/a.py", "print(1)\n")
            val claude = runHeaders(dir)
            assertTrue("a .py in .claude/ without the header fails: ${claude.second}", claude.first != 0 && ".claude/skills/x/a.py" in claude.second)
            git("rm", "-q", "-f", ".claude/skills/x/a.py")

            put("app/src/main/java/SinCabecera.kt", "package a\n")
            val none = runHeaders(dir)
            assertTrue("a file without the header fails and is named: ${none.second}", none.first != 0 && "app/src/main/java/SinCabecera.kt" in none.second)
            git("rm", "-q", "-f", "app/src/main/java/SinCabecera.kt")

            put("b.toml", "# SPDX-License-Identifier: GPL-3.0-only\n# Copyright (C) 2026 Egt17baa.\n")
            val half = runHeaders(dir)
            assertTrue("the copyright line must be EgtKorin's, whole: ${half.second}", half.first != 0 && "b.toml" in half.second)
            git("rm", "-q", "-f", "b.toml")

            put("c.rs", "$HASH_HEADER\nfn main() {}\n")
            val style = runHeaders(dir)
            assertTrue("the comment of its language: ${style.second}", style.first != 0 && "c.rs" in style.second)
            git("rm", "-q", "-f", "c.rs")

            put("d.kt", "package d\n$KT_HEADER\n")
            val late = runHeaders(dir)
            assertTrue("in lines 1 and 2: ${late.second}", late.first != 0 && "d.kt" in late.second)
            git("rm", "-q", "-f", "d.kt")

            put("e.md", "<!-- SPDX-License-Identifier: Apache-2.0 -->\n")
            val other = runHeaders(dir)
            assertTrue("another licence fails in any own file: ${other.second}", other.first != 0 && "e.md" in other.second)
            git("rm", "-q", "-f", "e.md")

            put("docs/f.kt", "// SPDX-License-Identifier: Apache-2.0\n")
            assertEquals("an excepted file is left as it is", 0, runHeaders(dir).first)
        } finally {
            dir.deleteRecursively()
        }
    }

    /** A temporary git repository for the header check (the review of the 1.7 bis, M-1 to M-3). */
    private inner class Repo(val dir: File) {
        fun git(vararg args: String) {
            val p = ProcessBuilder(listOf("git", "-c", "core.symlinks=true") + args).directory(dir).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            assertTrue("git ${args.joinToString(" ")}: $out", p.waitFor(60, TimeUnit.SECONDS) && p.exitValue() == 0)
        }
        fun put(path: String, text: String) {
            File(dir, path).apply { parentFile?.mkdirs() }.writeText(text)
            git("add", path)
        }
        fun fails(path: String, why: String) {
            val r = runHeaders(dir)
            assertTrue("$why: ${r.second}", r.first != 0 && path in r.second)
        }
        fun passes(why: String) {
            val r = runHeaders(dir)
            assertEquals("$why: ${r.second}", 0, r.first)
        }
        fun drop(path: String) {
            git("rm", "-q", "-f", "--cached", path)
            File(dir, path).delete()
        }
    }

    private fun withRepo(block: Repo.() -> Unit) {
        val dir = Files.createTempDirectory("cabeceras-cerrada").toFile()
        try {
            Repo(dir).apply {
                git("init", "-q", "-b", "trabajo")
                put("app/src/main/java/A.kt", "$KT_HEADER\npackage a\n")
                block()
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun laComprobacionDeCabecerasCierraPorDefectoConLoQueNoConoce() = withRepo {
        // M-1: the kinds that carry no header, by extension or by name, pass without it.
        for (path in listOf("a.txt", "b.json", "README.md", "c.csv", "d.pem", "e.2fas", "f.sha256", "g.sgbak", "Cargo.lock",
            "h.keystore", "i.cpenc", "k.jar", ".gitignore", "x/.gitignore", "LICENSE", "NOTICE")) put(path, "dato\n")
        passes("the kinds without a header")
        // The extension in capitals, the new ones, a script with #! and no extension, and an unknown kind.
        put("C.KT", "package c\n"); fails("C.KT", "an extension in capitals is the same kind"); drop("C.KT")
        for (ext in listOf("aidl", "gradle", "c", "h", "cpp", "js", "bash")) {
            put("n.$ext", "x\n"); fails("n.$ext", ".$ext carries the header"); drop("n.$ext")
        }
        put("app/src/main/aidl/I.aidl", "$KT_HEADER\ninterface I {}\n")
        put("b.bash", "$HASH_HEADER\necho b\n")
        put("herramienta", "#!/bin/sh\necho a\n"); fails("herramienta", "a file with #! carries the # header")
        put("herramienta", "#!/bin/sh\n$HASH_HEADER\necho a\n")
        put("notas.txt", "#!/bin/sh\necho a\n"); fails("notas.txt", "#! wins over a kind that carries no header"); drop("notas.txt")
        put("a.ps1", "x\n"); fails("a.ps1", "an unknown kind fails closed"); drop("a.ps1")
        put("Makefile", "x\n"); fails("Makefile", "an unknown name fails closed"); drop("Makefile")
        put("j.png", "x\n"); fails("j.png", "a kind only docs/ has today is not on the list"); drop("j.png")
        passes("the header in the new kinds")
    }

    @Test
    fun laComprobacionDeCabecerasExceptuaLaCopiaDeTwofishArchivoAArchivo() = withRepo {
        // O-7 of abogado-1.9bis-twofish.md: the files of the copy by name; a new one there, or another patch, fails.
        put("nucleo/terceros/twofish-tablas/src/lib.rs", "// SPDX-License-Identifier: MIT OR Apache-2.0\n")
        put("nucleo/terceros/twofish-tablas.patch", "SPDX-License-Identifier: MIT OR Apache-2.0\n")
        passes("the copy of twofish and its patch")
        val another = "nucleo/terceros/twofish-tablas/src/otro.rs"
        put(another, "pub fn otro() {}\n"); fails(another, "a new file in the copy"); drop(another)
        put("nucleo/terceros/otro.patch", "x\n"); fails("nucleo/terceros/otro.patch", "another patch"); drop("nucleo/terceros/otro.patch")
    }

    @Test
    fun laComprobacionDeCabecerasFallaConEnlacesYArchivosQueFaltan() = withRepo {
        // M-2: a symbolic link, a gitlink and a path of the index that is not on disk fail; an excepted one is left alone.
        Files.createSymbolicLink(File(dir, "enlace.kt").toPath(), File(dir, "app/src/main/java/A.kt").toPath())
        git("add", "enlace.kt"); fails("enlace.kt", "a symbolic link fails"); drop("enlace.kt")
        git("update-index", "--add", "--cacheinfo", "160000,1111111111111111111111111111111111111111,sub")
        fails("sub", "a gitlink fails"); git("rm", "-q", "--cached", "sub")
        put("perdido.kt", "$KT_HEADER\n"); File(dir, "perdido.kt").delete()
        fails("perdido.kt", "a path of the index missing on disk fails"); git("rm", "-q", "--cached", "perdido.kt")
        put("README.md", "dato\n")
        File(dir, "docs").mkdirs()
        Files.createSymbolicLink(File(dir, "docs/enlace.md").toPath(), File(dir, "README.md").toPath())
        git("add", "docs/enlace.md")
        passes("an excepted link is left alone")
    }

    @Test
    fun laComprobacionDeCabecerasSoloAdmiteGplEnLasCincoPrimerasLineas() = withRepo {
        // M-3: every SPDX line in the first five says exactly GPL-3.0-only.
        put("m.kt", "$KT_HEADER\n// SPDX-License-Identifier: Apache-2.0\npackage m\n"); fails("m.kt", "a second SPDX in line 3"); drop("m.kt")
        put("n.md", "<!-- SPDX-License-Identifier: GPL-3.0-only OR Apache-2.0 -->\n"); fails("n.md", "a compound expression"); drop("n.md")
        put("o.md", "a\nb\nc\nd\nSPDX-License-Identifier: MIT\n"); fails("o.md", "line 5 counts"); drop("o.md")
        put("p.md", "a\nb\nc\nd\ne\nSPDX-License-Identifier: MIT\n")
        put("q.md", "<!-- SPDX-License-Identifier: GPL-3.0-only -->\n")
        passes("line 6 is not looked at, and the exact one passes")
    }

    @Test
    fun laComprobacionDeCabecerasComparaExtensionesYNombresEnteros() = withRepo {
        // Info-1 of the round of the 1.7 bis: an extension or a name with a space is not two kinds of the lists.
        put("x.md txt", "dato\n"); fails("x.md txt", "an extension «md txt» is not «md» and «txt»"); drop("x.md txt")
        put("license notice", "dato\n"); fails("license notice", "a name «license notice» is not «license» and «notice»"); drop("license notice")
        put("y.kt md", "dato\n"); fails("y.kt md", "an extension «kt md» is not «kt»"); drop("y.kt md")
        put("mi nota.md", "dato\n")
        passes("a space in the name, before a known extension, is still that kind")
    }

    @Test
    fun laComprobacionDeCabecerasFallaConUnNulEnLaCabecera() = withRepo {
        // Info-2: a NUL in the first five lines of a file that carries the header fails, also in the middle of the header.
        put("n.kt", "// SPDX-License-Identifier: GPL-3.0\u0000-only\n// $COPYRIGHT\npackage n\n")
        fails("n.kt", "a NUL in the middle of the header"); drop("n.kt")
        put("o.kt", "$KT_HEADER\npackage o\n\u0000\n"); fails("o.kt", "a NUL in line 4"); drop("o.kt")
        put("p.xml", "$XML_HEADER\n<p/>\u0000\n"); fails("p.xml", "a NUL in an XML file"); drop("p.xml")
        put("q.kt", "$KT_HEADER\npackage q\n\n\n\n// \u0000 in line 7\n")
        put("r.jar", "\u0000\u0001binario\n")
        passes("a NUL after line 5, or in a kind without a header, is not looked at")
    }

    @Test
    fun laEtiquetaSpdxSeBuscaSinDistinguirMayusculas() = withRepo {
        // Info-3: the SPDX tag in any case counts as an SPDX line.
        put("s.md", "<!-- spdx-license-identifier: MIT -->\n"); fails("s.md", "the tag in lower case"); drop("s.md")
        put("t.kt", "$KT_HEADER\n// Spdx-License-Identifier: Apache-2.0\npackage t\n"); fails("t.kt", "the tag in mixed case"); drop("t.kt")
        put("v.kt", "// spdx-license-identifier: GPL-3.0-only\n// $COPYRIGHT\npackage v\n"); fails("v.kt", "the header itself is exact"); drop("v.kt")
        put("w.md", "SPDX-LICENSE-IDENTIFIER: GPL-3.0-only\n")
        passes("the tag in another case, with GPL-3.0-only, in a kind without a header")
    }

    @Test
    fun claudeMdNombraLasMismasExtensionesQueElScript() {
        // O-2: the sentence of CLAUDE.md lists exactly the kinds the script requires the header in.
        val script = read("scripts/check-cabeceras.sh")
        fun list(name: String) = Regex("^$name=\"([^\"]*)\"$", RegexOption.MULTILINE).find(script)!!.groupValues[1].split(" ").toSet()
        val inScript = list("con_barras") + list("con_almohadilla") + list("con_xml")
        val sentence = read("CLAUDE.md").substringAfter("Cada archivo propio de código o de configuración que admite comentarios (").substringBefore(")")
        val inClaude = Regex("`\\.([a-z]+)`").findAll(sentence).map { it.groupValues[1] }.toSet()
        assertEquals(inScript, inClaude)
        assertTrue("and the files that start with #!", "y los que empiezan por `#!`" in sentence)
    }

    @Test
    fun cadaArchivoPropioLlevaLaCabeceraYElOraculoNo() {
        val all = runHeaders(repo)
        assertEquals(all.second, 0, all.first)
        // The header is EgtKorin's, byte for byte (RB-1), and the exceptions are the ones the brief names (§3).
        val script = read("scripts/check-cabeceras.sh")
        assertTrue("spdx=\"SPDX-License-Identifier: GPL-3.0-only\"" in script)
        assertTrue("copia=\"Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.\"" in script)
        for (exception in listOf(
            "app/src/test/java/app/seguridad/oraculo/*)", "gradlew | gradlew.bat | gradle/wrapper/gradle-wrapper.properties)",
            "gradle/verification-metadata.xml | jvm-check/gradle/verification-metadata.xml)", "docs/*)",
        )) assertTrue("the exception $exception", exception in script)
        assertFalse("O-1: no exception for .claude/", ".claude/*)" in script)
        assertTrue("O-1: the skill's script carries the header", read(".claude/skills/experto-seguridad-cripto/scripts/analisis_clasico.py").startsWith("#!/usr/bin/env python3\n$HASH_HEADER\n"))
        assertTrue("the oracle's reason (R-1)", "# (OraculoTest checks its sums; RP-17). GPL-3.0-only like the rest of the repository; the same code at tag v2.1.2\n" +
            "        # stays available under Apache-2.0 (Abogado, abogado-3.0-cabeceras.md)." in script)
        assertTrue("the final message (O-1)", "tracked files left out by name (the oracle, Gradle's files, the copy of twofish and docs/)\"" in script)
        // RP-17: the oracle keeps no header; OraculoTest checks its sums.
        val oracle = file("app/src/test/java/app/seguridad/oraculo").walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.toList()
        assertEquals(149, oracle.size)
        assertTrue(oracle.none { "SPDX-License-Identifier" in it.readText() })
    }

    companion object {
        const val SPDX = "SPDX-License-Identifier: GPL-3.0-only"
        const val COPYRIGHT = "Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE."
        const val KT_HEADER = "// $SPDX\n// $COPYRIGHT"
        const val HASH_HEADER = "# $SPDX\n# $COPYRIGHT"
        const val XML_HEADER = "<!-- $SPDX -->\n<!-- $COPYRIGHT -->"
        val LICENSE_ASSETS = listOf("licenses/gpl-3.0.txt", "licenses/notice.txt")
        const val NOTICE_HEADER = """Clavero (formerly Seguridad)
Copyright (C) 2026 Egt17baa

Clavero is free software: you can redistribute it and/or modify it under the
terms of the GNU General Public License as published by the Free Software
Foundation, version 3 of the License only (SPDX: GPL-3.0-only).

Clavero is distributed in the hope that it will be useful, but WITHOUT ANY
WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR
A PARTICULAR PURPOSE. See sections 15 to 17 of the GNU General Public License.

You should have received a copy of the GNU General Public License along with
Clavero (the file LICENSE, also shown in the app under Ajustes > Acerca de >
Licencias). If not, see <https://www.gnu.org/licenses/gpl-3.0.html>.

Source code: https://github.com/Egt17baa/Seguridad. The Corresponding Source of
each app release vX.Y.Z is its tag and the source archive attached to it.

"""

        val BEFORE = Regex(
            "Everything published in this repository before (\\d{4}-\\d{2}-\\d{2}), on any branch, that is not marked with " +
                "another licence, including every commit up to and including commit ([0-9a-f]{40}) \\(tag apache-2\\.0-final\\) " +
                "and the releases Seguridad 1\\.0\\.2 to 1\\.2\\.2 and Clavero 1\\.3\\.0 to 2\\.1\\.3, is available under the Apache " +
                "License, Version 2\\.0\\. The text of the Apache License 2\\.0, which also applies to the Apache-licensed " +
                "components listed below, is in LICENSES/Apache-2\\.0\\.txt\\.",
        )

        /** EgtKorin's block (NOTICE:35-51 at 093ad8b) with «Clavero» for «EgtKorin»: O-1 of the addendum. */
        const val SECTION_7 = """Additional terms (GNU GPL version 3, section 7)
-----------------------------------------------
These terms supplement the GNU GPL version 3 for the material written for
Clavero by its copyright holder, as allowed by section 7 of that License:

(b) Every copy and every modified version must preserve, in this NOTICE file
    and in the app's Appropriate Legal Notices, the copyright notice, these
    additional terms, and the third-party notices and data source
    attributions that apply to the material it contains. Notices may be
    added.
(c) The origin of the material must not be misrepresented: a modified version
    must be marked in a reasonable way as different from the original and must
    not be presented as Clavero as released by Egt17baa.
(d) The names "Egt17baa" and "Clavero" may not be used for publicity purposes
    to promote or endorse a modified version without prior written permission.
(e) No rights are granted under trademark law to use the name "Clavero" or
    its logos.
"""

        const val LICENSES_INTRO = "Clavero es software libre con la Licencia Pública General de GNU, versión 3 (GPL-3.0-only), y se " +
            "ofrece sin ninguna garantía, en la medida en que lo permita la ley aplicable (secciones 15 y 16 de la licencia). Aquí " +
            "están su aviso legal (NOTICE), el texto completo de la licencia y las licencias y avisos del código y de los datos de " +
            "terceros que usa."
        const val LICENSES_SOURCE = "Código fuente: https://github.com/Egt17baa/Seguridad"
        const val CLAVERO_NOTE = "© 2026 Egt17baa. Términos adicionales de la sección 7 en NOTICE. Las versiones hasta la 2.1.3 se " +
            "publicaron con la licencia Apache-2.0."
        const val CLAVERO_ENTRY = "Component(\"Clavero\", \"GPL-3.0-only\", \"https://github.com/Egt17baa/Seguridad\", \"gpl-3.0.txt\", " +
            "\"$CLAVERO_NOTE\"),"
        const val SETTINGS_LICENSE = "La app es gratuita, sin anuncios ni compras, y es software libre: © 2026 Egt17baa, licencia GNU " +
            "GPL v3 (GPL-3.0-only), sin ninguna garantía. Usa componentes de código abierto con sus propias licencias."
        const val PR_LINE = "Las dependencias nuevas son gratuitas, compatibles con la GPL-3.0-only y permisivas (Apache-2.0, MIT, BSD, " +
            "ISC; CC BY o Unicode-3.0 para datos), o tienen el dictamen del Abogado Digital (O-8 de la GPLv3). Los archivos nuevos " +
            "llevan la cabecera SPDX."

        val README_TEXTS = listOf(
            "**Licencia: [GPL-3.0-only](LICENSE)** (Licencia Pública General de GNU, versión 3 únicamente). Se permite usar, " +
                "estudiar, modificar y redistribuir el código según esa licencia, sin ninguna garantía (secciones 15 a 17). Los " +
                "términos adicionales de su sección 7 y los avisos de terceros están en [NOTICE](NOTICE). El código fuente de cada " +
                "versión publicada es el de su etiqueta `vX.Y.Z` y el archivo de fuentes adjunto a su *release*. Las versiones hasta " +
                "la 2.1.3 (hasta la etiqueta `apache-2.0-final`) se publicaron con la licencia Apache-2.0 y siguen disponibles con " +
                "ella. Las dependencias conservan sus propias licencias. Copyright (C) 2026 Egt17baa.",
            "Por ahora no se aceptan contribuciones externas (*pull requests* de terceros).",
            "La mayor parte del código de Clavero se escribe con ayuda de un asistente de IA, por encargo y bajo la dirección del " +
                "titular, Egt17baa, que decide qué se publica.",
            "Las dependencias tienen que ser gratuitas y, por defecto, de licencia permisiva.",
            "Apache-2.0, MIT, BSD-2-Clause, BSD-3-Clause, ISC y CC BY. Clavero se publica con GPL-3.0-only. Una dependencia " +
                "*copyleft* compatible con ella (LGPL-2.1, LGPL-3.0, GPL-2.0-or-later, GPL-3.0 o MPL-2.0 sin «Incompatible With " +
                "Secondary Licenses») solo entra con dictamen del Abogado Digital y decisión del dueño. Nunca se permiten " +
                "GPL-2.0-only, AGPL, SSPL ni licencias propietarias o con condiciones añadidas.",
            "Si no es una de esas licencias permisivas, no la añadas: cambia de biblioteca, o pide el dictamen que exige la regla de " +
                "licencias.",
            "Clavero no copia ni adapta código, tests ni archivos de prueba de esas apps ni de otros importadores, aunque sus " +
                "licencias lo permitan: los lectores se escriben desde la documentación pública de cada formato.",
            "El crate propio, `clavero_nucleo`, es GPL-3.0-only y entra por una excepción con su nombre; la GPL no está en la lista " +
                "de las dependencias.",
            "**El oráculo de los tests (3.0).** Los archivos de `app/src/test/java/app/seguridad/oraculo/` son una copia del código " +
                "de la `v2.1.2`, hecha con `scripts/nucleo/copiar-oraculo.sh`: solo cambian el nombre del paquete y sus referencias, y " +
                "llevan una primera línea que dice de qué archivo sale cada uno. Solo se usan en los tests, no se editan y no llevan la " +
                "cabecera de licencia. Es código del mismo titular y se publica con la GPL-3.0-only, como el resto del repositorio. " +
                "El mismo código, tal como está en la etiqueta `v2.1.2`, sigue disponible con la licencia Apache-2.0.",
        )
    }
}
