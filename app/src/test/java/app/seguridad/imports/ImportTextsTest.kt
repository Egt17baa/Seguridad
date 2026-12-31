// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.imports

import app.seguridad.tools.ForbiddenWords
import app.seguridad.tools.kotlinLiterals
import app.seguridad.vault.EntryType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Product names, found in any case as a part of a literal, so a name glued to other letters («GoogleDrive»,
 * «misBitwarden», «MiEdge») is caught too: the formats the import screen reads, and the two products the vault form
 * named as examples before 1.4.0 («Binance» and «Ledger»), so they cannot come back. NotasDeVersionTest uses it too.
 */
internal val OTHER_PRODUCT_NAMES = listOf(
    "bitwarden", "aegis", "2fas", "firefox", "mozilla", "apple", "safari", "icloud", "chrome", "chromium", "brave", "steam",
    "keepass", "google", "microsoft", "edge", "binance", "ledger",
)

/**
 * Rulings R2, R7, R8 and R8a: the names of other products appear only in the string literals of `imports/ImportTexts.kt`
 * (Task 9 adds the screen's texts to this test). Outside it, only the exact literals of [ALLOWED] may name one: texts
 * from before 1.4.0 and a licence attribution. No word is exempted: a new literal with «Google» anywhere else fails.
 * Comments and Kotlin identifiers are not visible text and are not checked.
 */
class ImportTextsTest {
    /**
     * Ordinary words that contain a name of [OTHER_PRODUCT_NAMES] and are not that product, found as whole words and taken out before
     * the search. Empty: no literal of the app has one today («edge» was only inside «Ledger», now gone). A word joins
     * this list only when a real text needs it, written here in lower case.
     */
    private val ordinaryWords = emptyList<String>()

    /** The only file where any literal may name another product. */
    private val TEXTS_FILE = "app/seguridad/imports/ImportTexts.kt"

    /**
     * The exact literals (as [kotlinLiterals] gives them: a chain joined by `+` is one, a `${}` template drops out)
     * that may name another product, by file (path under `app/src/main/java`):
     * - R8: «Google Authenticator» and «la copia de Google», texts from before 1.4.0 that passed the 1.3.x review;
     * - R8a: the attribution of Guava's licence, which the licence requires.
     */
    private val ALLOWED = setOf(
        "app/seguridad/ui/screens/VaultEntryScreen.kt" to "El QR de Google Authenticator no es válido o está dañado",
        "app/seguridad/ui/screens/VaultEntryScreen.kt" to "Importados  códigos de Google Authenticator. Esta entrada sigue abierta: guárdala si la has cambiado.",
        "app/seguridad/ui/screens/VaultEntryScreen.kt" to "Importar de Google Authenticator",
        "app/seguridad/tools/ToolTexts.kt" to "Guarda contraseñas, frases semilla de tus carteras de criptomonedas, notas y códigos 2FA, cifrados con " +
            "AES-256-GCM y una clave derivada de tu contraseña maestra con Argon2id. Solo se guarda en este móvil (no va a la copia " +
            "de Google); puedes exportar una copia cifrada o activar la copia automática en una carpeta que elijas.",
        "app/seguridad/ui/screens/LicensesScreen.kt" to "https://github.com/google/guava, https://github.com/JetBrains/java-annotations y https://jspecify.dev",
    )

    private fun mainRoot(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            File(dir, "app/src/main/java").takeIf { it.isDirectory }?.let { return it }
            File(dir, "src/main/java").takeIf { it.isDirectory }?.let { return it }
            dir = dir.parentFile
        }
        error("app/src/main/java not found")
    }

    /** Every Kotlin source under `app/src/main/java`, by its path there, with its text. */
    private fun mainSources(): Map<String, String> {
        val java = mainRoot()
        return java.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .associate { it.relativeTo(java).invariantSeparatorsPath to it.readText() }
    }

    private fun namesIn(text: String, exceptions: List<String> = ordinaryWords): List<String> {
        var lower = text.lowercase()
        for (w in exceptions) lower = Regex("(?<![\\p{L}\\p{N}])${Regex.escape(w)}(?![\\p{L}\\p{N}])").replace(lower, " ")
        return OTHER_PRODUCT_NAMES.filter { it in lower }
    }

    /** Each literal of [sources] that names another product and is neither in [TEXTS_FILE] nor in [ALLOWED]. */
    private fun violations(sources: Map<String, String>): List<String> = sources.flatMap { (path, src) ->
        if (path == TEXTS_FILE) emptyList()
        else kotlinLiterals(src).filter { (_, lit) -> namesIn(lit).isNotEmpty() && (path to lit) !in ALLOWED }
            .map { (line, lit) -> "$path:$line ${namesIn(lit)} «$lit»" }
    }

    @Test fun otherProductNamesOnlyInImportTexts() {
        val sources = mainSources()
        assertTrue("sources not found", TEXTS_FILE in sources && sources.size > 50)
        val bad = violations(sources)
        assertTrue("Other products' names outside ImportTexts.kt:\n" + bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun everyAllowedLiteralStillExists() {
        // A list that no longer matches the code must not stay behind, allowing a text that is gone.
        val sources = mainSources()
        for ((path, lit) in ALLOWED) {
            val src = sources[path] ?: error("$path not found")
            assertTrue("$path: «$lit» is no longer there; take it off ALLOWED", kotlinLiterals(src).any { it.second == lit })
        }
    }

    @Test fun aNewLiteralWithANameFailsWhereverItIs() {
        val vault = "app/seguridad/ui/screens/VaultEntryScreen.kt"
        // The word alone is not allowed, not even in a file of the list or right next to an allowed literal.
        assertEquals(1, violations(mapOf(vault to "val a = \"Importar de Google Authenticator\"\nval b = \"Importar de Google Contraseñas\"")).size)
        assertEquals(1, violations(mapOf("app/seguridad/tools/Otra.kt" to "val a = \"Importar de Google Authenticator\"")).size)
        assertEquals(1, violations(mapOf("app/seguridad/imports/Detect.kt" to "val a = \"Formato de \" + \"Bitwarden\"")).size)
        assertEquals(0, violations(mapOf(TEXTS_FILE to "val a = \"importado-2fas\"", vault to "val a = \"Importar de Google Authenticator\"")).size)
    }

    @Test fun theCheckFindsANameInALiteral() {
        assertTrue(namesIn("Código de Steam").isNotEmpty())
        assertTrue(namesIn("importado-2fas").isNotEmpty())
        assertTrue(namesIn("GOOGLE").isNotEmpty())
        assertTrue(namesIn("importado-navegador").isEmpty())
        // Glued to other letters or digits, in any case: no name is matched as a whole word only.
        for (t in listOf("GoogleDrive", "misBitwarden", "copia2FASx", "iCloudDrive", "MicrosoftEdge", "msedge.exe", "Edge", "EdgeBrowser", "MiEdge", "mi_edge", "EDGE2"))
            assertTrue(t, namesIn(t).isNotEmpty())
        // The form's examples from before 1.4.0 are names now, glued or not; the generic ones that replace them are not.
        for (t in listOf("Nombre (p. ej. «Binance» o «Ledger»)", "MiBinance", "LedgerNano", "knowledge"))
            assertTrue(t, namesIn(t).isNotEmpty())
        assertTrue(namesIn("Nombre (p. ej. «Correo» o «Cartera»)").isEmpty())
    }

    /** The repository: four folders above `app/src/main/java` (canonical, as [mainRoot] may hold a «.»). */
    private fun repoRoot(): File {
        var dir = mainRoot().canonicalFile
        repeat(4) { dir = checkNotNull(dir.parentFile) }
        check(File(dir, "docs").isDirectory) { "$dir is not the repository" }
        return dir
    }

    /**
     * The one line of the Play listing that may name another product: the 1.1 sentence on Google Authenticator, which
     * passed the 1.3.x reviews and which the Abogado Digital decides (ruling R30). Exact, so nothing else rides on it.
     */
    // R-1 of the Abogado (R73, it settles R30): the listing names no other app, with no exception left.
    private val LISTING_ALLOWED = emptySet<String>()

    /**
     * Branch review C, M-5 (rulings R2, R7, R8, R31): the store texts of the Play listing (from «## Nombre de la app»
     * to the end, so a «Novedades» section added there counts too) and every Play «Novedades» draft of the handoffs
     * (the code block after «Google Play, «Novedades»») name no other product, line by line; only [LISTING_ALLOWED].
     */
    @Test fun thePlayListingAndItsNovedadesNameNoOtherProduct() {
        val repo = repoRoot()
        val listing = File(repo, "docs/ficha-google-play.md").readText()
        val store = listing.substringAfter("## Nombre de la app", missingDelimiterValue = "")
        assertTrue("the listing's store texts not found", store.length > 1000 && "## Descripción completa" in store)
        val parts = mutableListOf("docs/ficha-google-play.md" to store)
        val handoffs = File(repo, "docs/superpowers/handoff").listFiles { f -> f.name.endsWith("-traspaso.md") || f.name.endsWith("-notas.md") }.orEmpty()
        assertTrue("handoffs not found", handoffs.isNotEmpty())
        for (h in handoffs) {
            val text = h.readText()
            var at = text.indexOf("Google Play, «Novedades»")
            while (at >= 0) {
                val open = text.indexOf("```", at)
                val close = text.indexOf("```", open + 3)
                assertTrue("${h.name}: the «Novedades» block is not closed", open >= 0 && close > open)
                parts += h.name to text.substring(open + 3, close)
                at = text.indexOf("Google Play, «Novedades»", close)
            }
        }
        assertTrue("the 1.4.0 «Novedades» draft not found", parts.size >= 2)
        // 2.0 (branch review D, Minor-1): the draft of the release notes of 2.0 lives in its own «-notas.md» file.
        assertTrue("the 2.0 «Novedades» draft not read", parts.any { it.first == "2026-11-15-clavero-2.0-notas.md" })
        // 2.1: its draft too, in its own «-notas.md» file like that of 2.0.
        assertTrue("the 2.1 «Novedades» draft not read", parts.any { it.first == "2026-11-24-clavero-2.1-notas.md" })
        val bad = parts.flatMap { (name, text) ->
            text.lines().filter { namesIn(it).isNotEmpty() && it.trim() !in LISTING_ALLOWED }.map { "$name: ${namesIn(it)} «${it.trim()}»" }
        }
        assertEquals(emptyList<String>(), bad)
        // The exception is still there (else it goes off the list), and the check finds a name on a new line.
        assertTrue(LISTING_ALLOWED.all { allowed -> store.lines().any { it.trim() == allowed } })
        assertTrue(namesIn("• Importa desde Bitwarden y Aegis.").isNotEmpty())
    }

    @Test fun anOrdinaryWordIsTakenOutOnlyAsAWholeWord() {
        // How an entry of [ordinaryWords] would work: the whole word is not a name, but the product glued to it or next
        // to it still is.
        val words = listOf("knowledge")
        assertTrue(namesIn("knowledge", words).isEmpty())
        assertTrue(namesIn("Knowledge base", words).isEmpty())
        for (t in listOf("knowledgeEdge", "MiEdge knowledge", "knowledge, Edge", "knowledges"))
            assertTrue(t, namesIn(t, words).isNotEmpty())
    }

    @Test fun theVaultFormNamesNoProduct() {
        // Final fix wave: the name field's examples are generic.
        val entry = mainSources()["app/seguridad/ui/screens/VaultEntryScreen.kt"] ?: error("VaultEntryScreen.kt")
        val lits = kotlinLiterals(entry).map { it.second }
        assertTrue("Nombre (p. ej. «Correo» o «Cartera»)" in lits)
        assertFalse(lits.any { "Binance" in it || "Ledger" in it })
    }

    // ---- Task 9: the texts of the «Importar de otra app» screen ----

    /** Every fixed text the screen shows, and samples of those it builds. */
    private val screenTexts = listOf(
        IMPORT_TITLE, IMPORT_INTRO, IMPORT_FORMATS, IMPORT_TRADEMARKS, IMPORT_NOT_PROTECTED, IMPORT_WIPE_NOTE, IMPORT_PICK,
        IMPORT_PICK_OTHER, IMPORT_READING, IMPORT_CANCEL, IMPORT_READ_FAILED, IMPORT_PASSWORD_LABEL,
        IMPORT_PASSWORD_OPEN, IMPORT_PASSWORD_TOO_LONG, IMPORT_KDF_BUSY, IMPORT_PREVIEW_TITLE,
        IMPORT_DUPLICATES_ALL, IMPORT_REPLACE_NOTE, IMPORT_CHOICE_SKIP, IMPORT_CHOICE_KEEP_BOTH, IMPORT_CHOICE_REPLACE,
        IMPORT_SKIPPED_TITLE, IMPORT_NO_TITLE, IMPORT_NEW_TAGS_NONE, IMPORT_CONFIRM, IMPORT_CONFIRM_NOTE, IMPORT_ESTIMATING,
        IMPORT_NOTHING_TO_DO, IMPORT_SAVING, IMPORT_CHOOSE_COPY_PLACE, IMPORT_CHOOSE_COPY_PLACE_BUTTON, IMPORT_COPY_CANCELLED,
        IMPORT_COPY_DOCUMENT_FAILED, IMPORT_VAULT_CHANGED, IMPORT_DONE_TITLE, IMPORT_SKIPPED_DONE_TITLE, IMPORT_REMOVE,
        IMPORT_REMOVE_EXPLAIN, IMPORT_REMOVE_DECLINE, IMPORT_REMOVING, IMPORT_REMOVED, IMPORT_REMOVE_FAILED,
        IMPORT_REMOVE_UNSUPPORTED, IMPORT_REMOVE_DECLINED, IMPORT_ENDED_TITLE,
        IMPORT_WIPED_WHILE_SAVING, importFoldersNotTagsText(1), importFoldersNotTagsText(19_900),
        importNewTagsText((1..30).map { "t$it" }),
        importTooBigText(5L * 1024 * 1024, 3), importDoneText(2, 1), importDoneText(0, 0),
        previewEntersText(mapOf(EntryType.LOGIN to 2, EntryType.TOTP to 1)), importReplacedText(2), importDuplicatesText(4),
        importRepeatedText(2), importBecameNotesText(1), importNewTagsText(listOf("importado-bitwarden", "casa")),
        importCopyWhereText("copia.sgbak", inAutoFolder = true), importCopyWhereText("copia.sgbak", inAutoFolder = false),
        importSkippedLine("Banco", SkipReason.PASSKEY.text), importFileText("export.csv"),
        // Task 10 (rulings R19, R21).
        IMPORT_WRONG_PASSWORD, IMPORT_KDF_TOO_BIG, IMPORT_ENCRYPTED_TOO_BIG, IMPORT_ZIP, IMPORT_HTML, IMPORT_GOOGLE_AUTHENTICATOR,
        IMPORT_BITWARDEN_ACCOUNT_ENCRYPTED,
    ) + ImportFormat.entries.map(::importPasswordIntro)

    /**
     * Final review of 2.1.2, A-6: IMPORT_COPY_MASTER_CHANGED is not seen today (changeMaster locks and the screen closes),
     * kept as a defence; its text is pinned, true in both paths (deleted or listed for A6), and says nothing of the copy.
     */
    @Test fun theMasterChangedCopyTextIsPinned() {
        assertEquals(
            "La contraseña maestra ha cambiado mientras se hacía la copia, así que no se ha importado nada. Vuelve a intentarlo.",
            IMPORT_COPY_MASTER_CHANGED,
        )
        assertEquals(emptyList<String>(), ForbiddenWords.problems(IMPORT_COPY_MASTER_CHANGED))
        val texts = mainSources()["app/seguridad/imports/ImportTexts.kt"] ?: error("ImportTexts.kt")
        assertTrue("today it is never seen" in texts)
    }

    /** 3.3 bis (R84, §7): Android cannot tell whether the file went, so the text says only that no error was given. */
    @Test fun elArchivoImportadoNoSeDaPorBorrado() {
        assertEquals(
            "La app donde está el archivo no ha dado error al borrarlo. Compruébalo allí, y mira si queda alguna copia en la " +
                "nube, en la papelera o en otras apps.",
            IMPORT_REMOVED,
        )
    }

    @Test fun theScreenTextsPassTheForbiddenWordRules() {
        for (t in screenTexts) assertEquals(t, emptyList<String>(), ForbiddenWords.problems(t))
    }

    @Test fun theTrademarkLineIsVerbatimAndOnTheScreen() {
        assertEquals("Los nombres de otras apps son marcas de sus titulares. Clavero no tiene relación con ellos.", IMPORT_TRADEMARKS)
        val screen = mainSources()[SCREEN_FILE] ?: error("$SCREEN_FILE not found")
        assertTrue("Text(IMPORT_TRADEMARKS" in screen)
    }

    @Test fun theScreenSaysWhatItDoesNotProtect() {
        for (place in listOf("nube", "papelera", "otras apps")) assertTrue(place, place in IMPORT_NOT_PROTECTED)
        assertTrue("Text(IMPORT_NOT_PROTECTED" in (mainSources()[SCREEN_FILE] ?: error("$SCREEN_FILE not found")))
    }

    @Test fun removingTheExportedFileSaysWhatItDoesNotErase() {
        for (place in listOf("nube", "papelera", "otras apps")) assertTrue(place, place in IMPORT_REMOVE_EXPLAIN)
        assertTrue("no garantiza" in IMPORT_REMOVE_EXPLAIN)
        // M-7: some providers do not let Clavero delete: both texts say it only tries.
        for (t in listOf(IMPORT_REMOVE_EXPLAIN, IMPORT_NOT_PROTECTED)) {
            assertTrue(t, "puede intentar borrar" in t && "algunas apps no lo dejan" in t)
            assertFalse(t, "Clavero puede borrar" in t)
        }
        // The explanation is shown with the offer, and a failure or a provider that cannot delete says «a mano».
        for (t in listOf(IMPORT_REMOVE_FAILED, IMPORT_REMOVE_UNSUPPORTED)) assertTrue(t, "a mano" in t)
        // R33 (Task 12 review, I-3): since Task 10 a password-protected export is read too, so neither text may say
        // the exported file is unencrypted as a fact: it is only when it was exported without a password. Re-review
        // N-1: IMPORT_NOT_PROTECTED is shown on every step, also next to the «Cuenta restringida» error (a file that is
        // encrypted without a password), so it says «suele», as the Play listing does.
        assertEquals(
            "Clavero no protege el archivo exportado. Un archivo exportado sin contraseña suele estar sin cifrar en tu " +
                "móvil; si lo protegiste con contraseña, sus entradas siguen cifradas con esa contraseña. En los dos casos puede " +
                "haber copias en la nube, en la papelera o en otras apps. Al terminar, Clavero puede intentar borrar ese " +
                "archivo (algunas apps no lo dejan), pero no esas copias.",
            IMPORT_NOT_PROTECTED,
        )
        assertEquals(
            "El archivo que has importado sigue en tu móvil, sin cifrar si lo exportaste sin contraseña. Clavero puede " +
                "intentar borrar ese mismo archivo; algunas apps no lo dejan. No borra las copias que haya en la nube, en " +
                "la papelera ni en otras apps, y no garantiza que el almacenamiento lo borre físicamente.",
            IMPORT_REMOVE_EXPLAIN,
        )
        for (t in listOf(IMPORT_REMOVE_EXPLAIN, IMPORT_NOT_PROTECTED)) {
            assertFalse(t, "está sin cifrar en tu móvil, y" in t || "sigue en tu móvil sin cifrar" in t)
        }
        val screen = mainSources()[SCREEN_FILE] ?: error("$SCREEN_FILE not found")
        assertTrue("Text(IMPORT_REMOVE_EXPLAIN" in screen)
    }

    @Test fun theScreenNamesNoOtherProductOutsideImportTexts() {
        val sources = mainSources()
        assertTrue(SCREEN_FILE in sources)
        assertEquals(emptyList<String>(), violations(mapOf(SCREEN_FILE to sources.getValue(SCREEN_FILE))))
        // Where the screen says which formats it reads: the names are in ImportTexts.kt.
        assertTrue(namesIn(IMPORT_FORMATS).size >= 5)
        assertFalse(namesIn(IMPORT_TRADEMARKS).isNotEmpty())
    }

    private val SCREEN_FILE = "app/seguridad/ui/screens/ImportScreen.kt"

    // ---- Task 10: rulings R19 and R21 ----

    @Test fun bitwardenAccountExportNamesTheOptionsAsBitwardenShowsThem() {
        assertEquals(
            "Esta exportación está cifrada con tu cuenta de Bitwarden y solo Bitwarden puede abrirla. Vuelve a exportar " +
                "con el formato «.json», o con «.json (Encrypted)» y el tipo «Protegida con contraseña» (no «Cuenta restringida»).",
            IMPORT_BITWARDEN_ACCOUNT_ENCRYPTED,
        )
    }

    /**
     * The Abogado's O-1 and O-2 (R73), fixed word for word: «Reemplazar» keeps the vault's title and user written another
     * way (R58) and the old 2FA is only in the copy before importing (R63); the 20 000 cap is the most read at once
     * (decision (a), R12), not a size of the copy.
     */
    @Test fun theReplaceNoteAndTheItemCapSayWhatTheCodeDoes() {
        assertEquals(
            "«Reemplazar» toma del archivo el título, el usuario, la contraseña, la web y el 2FA que no estén vacíos, y suma sus " +
                "notas y sus etiquetas (hasta 10 por entrada) a las de la bóveda. Si el título o el usuario son los mismos " +
                "escritos de otra forma (por ejemplo, otras mayúsculas en el título, otros espacios o algo que no se ve), " +
                "se quedan los de la " +
                "bóveda. La contraseña anterior queda en el historial; el 2FA anterior, con su clave, solo queda en la copia de " +
                "antes de importar. Los adjuntos y el favorito no cambian.",
            IMPORT_REPLACE_NOTE,
        )
        assertEquals("El archivo tiene más de 20\u00A0000 elementos, el máximo que Clavero lee de una vez.", IMPORT_TOO_MANY_ITEMS)
        assertEquals(20_000, IMPORT_MAX_ITEMS)
    }

    @Test fun theFormatsTextSaysWhatIsReadAndWhatIsNot() {
        for (part in listOf("Bitwarden", "«Protegida con contraseña»", "cifrad", "Aegis", "2FAS", "TXT", "otpauth://", ".zip", "HTML"))
            assertTrue(part, part in IMPORT_FORMATS)
        assertFalse("todavía no" in IMPORT_FORMATS)
    }

    @Test fun googleAuthenticatorHelpNamesTheRealButtons() {
        // R21: its export QR cannot be captured, so it is scanned from another device with the vault's scanner.
        val t = IMPORT_GOOGLE_AUTHENTICATOR
        for (part in listOf("Google Authenticator", "otro dispositivo", "«Añadir»", "«${EntryType.TOTP.label}»", "«${app.seguridad.tools.QR_SCAN}»", "Aegis"))
            assertTrue(part, part in t)
        // M-7: several QR codes when there are many accounts (Google's help), the screenshot block on Android (2FAS's
        // help), and Aegis's option by its Spanish name; each scanned one by one.
        for (part in listOf("uno o varios códigos QR", "escanéalos uno a uno", "en Android", "«Exportar a Google Authenticator»"))
            assertTrue(part, part in t)
        assertFalse("como un código QR" in t)
        val screen = mainSources()[SCREEN_FILE] ?: error("$SCREEN_FILE not found")
        assertTrue("Text(IMPORT_GOOGLE_AUTHENTICATOR" in screen)
        // The vault's «Añadir» button and the TOTP form's scanner are still there under those names.
        val vault = mainSources()["app/seguridad/ui/screens/VaultScreen.kt"] ?: error("VaultScreen.kt")
        assertTrue("\"Añadir\"" in vault)
        val entry = mainSources()["app/seguridad/ui/screens/VaultEntryScreen.kt"] ?: error("VaultEntryScreen.kt")
        assertTrue("ScanQrLabel()" in entry && "otpauth-migration://" in entry)
    }

    @Test fun eachFormatsPasswordPromptNamesItsPassword() {
        assertTrue("bóveda de Aegis" in importPasswordIntro(ImportFormat.AEGIS))
        assertTrue("2FAS" in importPasswordIntro(ImportFormat.TWOFAS))
        assertTrue("Bitwarden" in importPasswordIntro(ImportFormat.BITWARDEN))
        assertTrue("Text(importPasswordIntro(" in (mainSources()[SCREEN_FILE] ?: error("$SCREEN_FILE not found")))
    }
}
