// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import app.seguridad.crypto.Dialect
import app.seguridad.crypto.ENCRYPTED_EXTENSION
import app.seguridad.crypto.TEXT_PREFIX
import app.seguridad.crypto.pk.CARD_TEXT_PREFIX
import app.seguridad.crypto.pk.MESSAGE_PREFIX
import app.seguridad.crypto.pk.SIGNATURE_EXTENSION
import app.seguridad.crypto.pk.SIGNATURE_PREFIX
import app.seguridad.vault.AUTO_BACKUP_PREFIX
import app.seguridad.vault.BACKUP_MARKER
import app.seguridad.vault.CORE_COPY_PREFIX
import app.seguridad.vault.IMPORT_COPY_PREFIX
import app.seguridad.vault.UPGRADE_COPY_PREFIX
import app.seguridad.vault.VaultFile
import app.seguridad.vault.backupFileName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Task 16 (owner's decision, 31-10-2026): the app's visible name is «Clavero» (before, «Seguridad»). The Kotlin package,
 * the formats and the clipboard label stay, so that 1.2.x data and copies are still recognised. The installed identity
 * stayed too up to 2.1.x; 3.0 has another one and is installed next to 2.x (owner's decision, 23-12-2026; R28-1).
 */
class AppNameTest {
    private fun repo(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            if (File(dir, "app/src/main/java").isDirectory && File(dir, "docs").isDirectory) return dir
            dir = dir.parentFile
        }
        error("repository root not found")
    }

    private fun read(path: String) = File(repo(), path).readText()

    /** The old name as a word, case-sensitive: «seguridad» (the common noun, or a format name) is fine. */
    private val oldName = Regex("\\bSeguridad\\b")

    /** [text] without links and the contact address, which still say «Seguridad» (the repository keeps its name). */
    private fun withoutAddresses(text: String) = text
        .replace(Regex("""href="[^"]*""""), "")
        .replace(Regex("""(https?://)?[\w.-]*(github\.com|github\.io)/[\w./#-]*"""), "")
        .replace(Regex("""[\w.]+@[\w.]+"""), "")

    /** Each «Seguridad» left in [text], with what surrounds it, except «antes «Seguridad»» and [allowed]. */
    private fun oldNamesIn(text: String, allowed: List<String> = emptyList()): List<String> {
        var t = withoutAddresses(text).replace("antes «Seguridad»", "")
        allowed.forEach { t = t.replace(it, "") }
        return oldName.findAll(t).map { t.substring((it.range.first - 30).coerceAtLeast(0), (it.range.last + 30).coerceAtMost(t.length - 1)) }.toList()
    }

    @Test
    fun theLauncherLabelIsClavero() {
        val strings = read("app/src/main/res/values/strings.xml")
        assertTrue(strings, "<string name=\"app_name\">Clavero</string>" in strings)
        assertTrue("@string/app_name" in read("app/src/main/AndroidManifest.xml"))
    }

    @Test
    fun noAppTextNamesTheAppSeguridad() {
        // Only the clipboard label keeps the old name (below); the links to the repository are not texts.
        val bad = mutableListOf<String>()
        val java = File(repo(), "app/src/main/java")
        for (f in java.walkTopDown().filter { it.isFile && it.extension == "kt" }) {
            for ((line, lit) in kotlinLiterals(f.readText())) {
                if (f.name == "ClipboardClearing.kt" && lit == CLIPBOARD_OWN_LABEL) continue
                // The one notice that says the app used to be called «Seguridad» (owner's decision, 31-10-2026).
                if (f.name == "ToolTexts.kt" && lit == APP_RENAMED_TEXT) continue
                if (oldName in withoutAddresses(lit)) bad += "${f.name}:$line «$lit»"
            }
        }
        assertTrue("Texts that still name the app «Seguridad»:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    @Test
    fun onlyTheRenameNoticeNamesTheOldName() {
        // The named exception above covers exactly this text, which must say both names.
        assertTrue(oldName in APP_RENAMED_TEXT && "Clavero" in APP_RENAMED_TEXT)
        val uses = kotlinLiterals(read("app/src/main/java/app/seguridad/tools/ToolTexts.kt")).count { (_, lit) -> oldName in lit }
        assertEquals("only APP_RENAMED_TEXT in ToolTexts.kt", 1, uses)
    }

    /** Every Kotlin source of the app, with its (line, text) literals ([kotlinLiterals], as SourceTextsTest reads them). */
    private fun appLiterals() = File(repo(), "app/src/main/java").walkTopDown().filter { it.isFile && it.extension == "kt" }
        .map { it to kotlinLiterals(it.readText()) }.toList().also { assertTrue("Too few sources: ${it.size}", it.size > 50) }

    /** 1.3.1 (owner's decision, 1-11-2026): CriptoPanel is out of Clavero, and no text of the app names it. */
    @Test
    fun `no visible text names CriptoPanel`() {
        val bad = mutableListOf<String>()
        for ((f, found) in appLiterals()) {
            for ((line, lit) in found) if ("criptopanel" in lit.lowercase()) bad += "${f.name}:$line «$lit»"
        }
        val res = File(repo(), "app/src/main/res").listFiles { d -> d.isDirectory && d.name.startsWith("values") }.orEmpty()
            .flatMap { it.listFiles { x -> x.extension == "xml" }.orEmpty().toList() }
        assertTrue("strings.xml not found", res.any { it.name == "strings.xml" })
        for (x in res) for ((line, text) in xmlTexts(x.readText())) if ("criptopanel" in text.lowercase()) bad += "${x.parentFile?.name}/${x.name}:$line «$text»"
        assertTrue("Texts that name CriptoPanel:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    /**
     * 1.3.1: nothing reads CriptoPanel's texts (`CP1:`), files (`.cpenc`) or vaults (`criptopanel-vault`) any more, and no
     * text offers them: no literal is one of those names, nor holds the prefix or the extension inside it («empieza por
     * SG1: o CP1:», «Elegir archivo .sgenc o .cpenc»). «criptopanel» inside a text is the test above.
     */
    @Test
    fun `no code reads CriptoPanel`() {
        val formats = setOf("CP1:", ".cpenc", "criptopanel", "criptopanel-vault")
        fun readsIt(lit: String) = lit in formats || "CP1:" in lit || ".cpenc" in lit.lowercase()
        val bad = appLiterals().flatMap { (f, found) -> found.filter { (_, lit) -> readsIt(lit) }.map { (line, lit) -> "${f.name}:$line «$lit»" } }
        assertTrue("CriptoPanel's formats still in the code:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    /**
     * 3.0: the test variants pruebaAbort (part 1, task 1.6, the FA0-10 gate) and pruebaCampo (part 0 bis, the prototype of the
     * password field) are the only build types with another identity (io.github.egt17baa.clavero.pruebaabort and
     * .pruebacampo), so they never take Clavero's place; the checks of this class read app/src/main and ignore them. They are
     * not debuggable, they are signed with the public debug key, their own names are not «Clavero» and their manifests
     * remove MainActivity.
     */
    @Test
    fun onlyTheTestVariantChangesTheIdentity() {
        val gradle = read("app/build.gradle.kts")
        assertEquals(
            listOf("applicationIdSuffix = \".pruebaabort\"", "applicationIdSuffix = \".pruebacampo\"", "applicationIdSuffix = \".canario\""),
            Regex("""applicationIdSuffix\s*=\s*"[^"]*"""").findAll(gradle).map { it.value }.toList(),
        )
        assertFalse("the release build type has no suffix", "applicationIdSuffix" in gradle.substringAfter("release {").substringBefore("\n        }"))
        val script = read("scripts/check-manifest.sh")
        for ((tipo, nombre) in listOf("pruebaAbort" to "Prueba de cierre de Clavero", "pruebaCampo" to "Prueba del campo de Clavero", "canario" to "Prueba de memoria de Clavero")) {
            val variante = gradle.substringAfter("create(\"$tipo\") {", "").substringBefore("\n        }")
            assertTrue(variante, "applicationIdSuffix = \".${tipo.lowercase()}\"" in variante)
            assertTrue(variante, "isDebuggable = false" in variante)
            assertTrue(variante, "signingConfig = signingConfigs.getByName(\"debug\")" in variante)
            assertTrue(tipo, "<string name=\"app_name\">$nombre</string>" in read("app/src/$tipo/res/values/strings.xml"))
            val manifiesto = read("app/src/$tipo/AndroidManifest.xml").replace(Regex("""\s+"""), " ")
            assertTrue(manifiesto, """<activity android:name="app.seguridad.MainActivity" tools:node="remove" />""" in manifiesto)
            assertTrue("check-manifest.sh knows $tipo", "io.github.egt17baa.clavero.${tipo.lowercase()}) test_variant=\"$tipo\" ;;" in script)
        }
        // R-7 of the Abogado for part 0 bis: Settings lists the variant's keyboard under this name, and only Android may bind it.
        assertTrue("<string name=\"teclado_de_prueba\">Teclado de prueba de Clavero (no usar)</string>" in read("app/src/pruebaCampo/res/values/strings.xml"))
        val servicio = read("app/src/pruebaCampo/AndroidManifest.xml").substringAfter("<service", "").substringBefore("</service>").replace(Regex("""\s+"""), " ")
        for (needed in listOf(
            "android:name=\"app.seguridad.pruebacampo.TecladoDePrueba\"", "android:label=\"@string/teclado_de_prueba\"",
            "android:permission=\"android.permission.BIND_INPUT_METHOD\"", "android:process=\":teclado\"",
        )) assertTrue(needed, needed in servicio)
        assertTrue("check-manifest.sh refuses them with --release", "--release con la variante de prueba \$test_variant" in script && "nunca se publica" in script)
    }

    @Test
    fun theIdentityTheFormatsAndTheClipboardLabelDoNotChange() {
        val gradle = read("app/build.gradle.kts")
        // R28-1: new in 3.0, and fixed from its first published version on.
        assertEquals(listOf("applicationId = \"io.github.egt17baa.clavero\""), Regex("""applicationId\s*=.*""").findAll(gradle).map { it.value }.toList())
        assertTrue("namespace = \"app.seguridad\"" in gradle)
        // 2.0 (branch review D, Minor-4): the version the APK says, in Ajustes → Acerca de and in the User-Agent (2.1.3 since 2.1.3).
        assertTrue("versionName = \"2.1.3\"" in gradle)
        assertTrue("android:authorities=\"\${applicationId}.compartir\"" in read("app/src/main/AndroidManifest.xml"))
        val biometric = read("app/src/main/java/app/seguridad/android/BiometricVault.kt")
        assertTrue("private const val ALIAS = \"seguridad_vault_biometric\"" in biometric)
        assertTrue("private const val PREFS = \"vault_biometric\"" in biometric)

        // The clipboard clearing recognises the app's own copies by this label, also those made by 1.2.x.
        assertEquals("Seguridad", CLIPBOARD_OWN_LABEL)

        assertEquals("seguridad-vault", VaultFile.FORMAT)
        assertEquals("seguridad-backup", BACKUP_MARKER)
        assertEquals("seguridad-auto-", AUTO_BACKUP_PREFIX)
        // 1.4.0 (branch review C, M-4): the copies before importing are recognised by this name in the folders where
        // they already are («copias sin apuntar»), and the manual copy keeps its name too.
        assertEquals("seguridad-antes-de-importar-", IMPORT_COPY_PREFIX)
        // 2.0: the copy before the vault passes to format v4.
        assertEquals("seguridad-antes-de-2-0-", UPGRADE_COPY_PREFIX)
        // 3.0, part 1 (task 1.7, I-6): the copy before the new core writes the vault.
        assertEquals("seguridad-antes-de-3-0-", CORE_COPY_PREFIX)
        assertEquals("seguridad-boveda-20261026.sgbak", backupFileName(java.time.LocalDate.of(2026, 10, 26)))
        assertEquals("SG1:", TEXT_PREFIX)
        assertEquals(listOf(Dialect.SEGURIDAD), Dialect.entries) // CriptoPanel's is not read since 1.3.1.
        assertEquals(".sgenc", ENCRYPTED_EXTENSION)
        assertEquals(".sgsig", SIGNATURE_EXTENSION)
        assertEquals("SGK1:", CARD_TEXT_PREFIX)
        assertEquals("SGM1:", MESSAGE_PREFIX)
        assertEquals("SGS1:", SIGNATURE_PREFIX)
    }

    /** Paths under [root] with 2.x's identifier, in any case. Left out: the oracle (the code of v2.1.2) and the record of what was done. */
    private fun filesWithTheOldIdentifier(root: File): List<String> {
        val skipped = setOf("app/src/test/java/app/seguridad/oraculo", "docs/superpowers", "docs/auditorias", "auditoria", ".claude")
        val path = { f: File -> f.relativeTo(root).invariantSeparatorsPath }
        return root.walkTopDown()
            .onEnter { d -> d == root || (d.name !in setOf("build", "target", ".git", ".gradle", ".kotlin") && path(d) !in skipped) }
            .filter { it.isFile && it.name != ".git" && it.readBytes().toString(Charsets.ISO_8859_1).contains("io.github.egt17baa.seguridad", ignoreCase = true) }
            .map(path).toList().sorted()
    }

    /**
     * R28-1: 2.x's identifier is only where it is a fact of 2.x: what is said of the published versions, and the scripts that
     * install the published 2.1.2 next to 3.0. A new file with it, or one of these without it any more, changes this list.
     */
    @Test
    fun theOldIdentifierIsOnlyWhereItIsAFactOf2x() {
        val allowed = listOf(
            "CLAUDE.md", "README.md",
            "app/src/test/java/app/seguridad/tools/AppNameTest.kt", "app/src/test/java/app/seguridad/tools/WorkflowHardeningTest.kt",
            "docs/PUBLICAR-PLAY.md", "docs/PUBLICAR.md", "docs/ficha-google-play.md", "docs/privacidad.html",
            "scripts/emulador/apk-2.1.2.sh", "scripts/emulador/subida.sh",
        )
        assertEquals(allowed, filesWithTheOldIdentifier(repo()))
    }

    /** The scan itself: it finds the identifier in any file and case, and skips only what it says. */
    @Test
    fun theScanOfTheOldIdentifierFindsIt() {
        val root = kotlin.io.path.createTempDirectory("identificador").toFile()
        try {
            for (p in listOf("app/src/main/A.kt", "scripts/a.sh", "app/build/a.txt", "docs/superpowers/a.md", "docs/a.md", "app/src/test/java/app/seguridad/oraculo/A.kt"))
                File(root, p).apply { parentFile.mkdirs() }.writeText(if (p == "scripts/a.sh") "IO.github.egt17baa.Seguridad.x" else "«io.github.egt17baa.seguridad»")
            File(root, "docs/b.md").writeText("io.github.egt17baa.clavero, github.com/Egt17baa/Seguridad")
            assertEquals(listOf("app/src/main/A.kt", "docs/a.md", "scripts/a.sh"), filesWithTheOldIdentifier(root))
        } finally {
            root.deleteRecursively()
        }
    }

    /** O-4 of `abogado-P.10.md`, `abogado-P.11-visto-bueno.md` and O-5 of `abogado-clave-nueva.md`: what is said of the change. */
    @Test
    fun theDocumentsSayTheNewIdentifier() {
        val readme = read("README.md")
        for (said in listOf(
            "La 3.0 cambia el identificador y la clave de firma, así que se instala como una app aparte: lo guardado pasa con una copia de cada bóveda.",
            "**Identificador:** `io.github.egt17baa.clavero` desde la 3.0 (de la 1.1.1 a la 2.1.x, `io.github.egt17baa.seguridad`; antes, `app.seguridad`).",
            "declara `io.github.egt17baa.clavero.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`",
        )) assertTrue(said, said in readme)
        assertTrue("(<code>io.github.egt17baa.clavero</code>; hasta la 2.1.x, <code>io.github.egt17baa.seguridad</code>)" in read("docs/privacidad.html"))
        assertTrue("- **El `applicationId` cambió en la 3.0:** es `io.github.egt17baa.clavero`." in read("docs/PUBLICAR-PLAY.md"))
    }

    @Test
    fun thePolicyTheListingAndTheReadmeUseTheNewName() {
        val policy = read("docs/privacidad.html")
        assertTrue("<title>Política de privacidad de Clavero</title>" in policy)
        assertTrue("<h1>Política de privacidad de Clavero</h1>" in policy)
        assertTrue("antes «Seguridad»" in policy)
        // «Seguridad» as the heading of the section about security is the common noun.
        val inPolicy = oldNamesIn(policy, allowed = listOf("<h2>Seguridad</h2>"))
        assertTrue("privacidad.html:\n" + inPolicy.joinToString("\n"), inPolicy.isEmpty())

        val listing = read("docs/ficha-google-play.md")
        val forPlay = listing.substringAfter("## Nombre de la app")
        val name = forPlay.lines().drop(1).first { it.isNotBlank() }
        assertTrue("$name: ${name.length}", name.startsWith("Clavero") && name.length <= 30)
        val inListing = oldNamesIn(forPlay)
        assertTrue("ficha-google-play.md:\n" + inListing.joinToString("\n"), inListing.isEmpty())
        assertTrue("antes «Seguridad»" in forPlay)

        val readme = read("README.md")
        assertEquals("# Clavero", readme.lines().first())
        assertTrue("antes «Seguridad»" in readme)
    }

    @Test
    fun theReleaseApkIsNamedAfterClaveroAndTheWorkflowKeepsItsFile() {
        val workflow = read(".github/workflows/build-apk.yml")
        assertTrue("apk=\"Clavero-\$GITHUB_REF_NAME.apk\"" in workflow)
        assertTrue("fuentes=\"Clavero-\${GITHUB_REF_NAME#v}-source.tar.gz\"" in workflow)
        assertFalse(workflow, oldName in workflow)
        // 3.0, task P.8: the title of the release and what goes under its notes.
        assertTrue("self.titulo = f\"Clavero {etiqueta[1:]}\"" in read("scripts/publicar/publicar.py"))
        assertEquals(emptyList<String>(), oldNamesIn(read("scripts/publicar/bloque-notas.md")))
        assertEquals(emptyList<String>(), oldNamesIn(read("docs/versiones/README.md")))
    }
}
