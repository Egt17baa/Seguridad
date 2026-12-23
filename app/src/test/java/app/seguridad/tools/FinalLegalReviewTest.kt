// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import app.seguridad.vault.AUTO_BACKUP_OLD_NOT_DELETED
import app.seguridad.vault.AUTO_BACKUP_OLD_NOT_DELETED_NO_RETRY
import app.seguridad.vault.AUTO_BACKUP_REPLACED
import app.seguridad.vault.AUTO_BACKUP_TEMP_LEFT
import app.seguridad.vault.AUTO_BACKUP_TEMP_LEFT_NO_RETRY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * The final review of the Abogado Digital (31-10-2026, `abogado-revision-final.md`): its required changes (O-1 to O-8)
 * and recommended ones (R-1 to R-14), as applied after the technical check, with the owner's decisions of 31-10-2026
 * (Data safety option A, developer name «Egt17baa», no donations ever, France, Russia and Belarus left out).
 */
class FinalLegalReviewTest {
    private fun repo(): File {
        var dir: File? = File(".").absoluteFile
        while (dir != null) {
            if (File(dir, "app/src/main/java").isDirectory && File(dir, "docs").isDirectory) return dir
            dir = dir.parentFile
        }
        error("repository root not found")
    }

    private fun read(path: String) = File(repo(), path).readText()

    /** One line per run of spacing, so a sentence wrapped in the source still matches. */
    private fun flat(text: String) = text.replace(Regex("\\s+"), " ")

    private fun policy() = flat(
        read("docs/privacidad.html").replace(Regex("<style[\\s\\S]*?</style>"), " ").replace(Regex("<[^>]+>"), "")
            .replace("&laquo;", "«").replace("&raquo;", "»").replace("&amp;", "&"),
    )

    private fun literals(path: String) = kotlinLiterals(read(path)).map { it.second }

    private val months = listOf(
        "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre",
    )

    /** The date of «Última actualización: D de <mes> de AAAA.»; fails if the policy does not have one in that form. */
    private fun policyDate(text: String): LocalDate {
        val m = Regex("Última actualización: (\\d{1,2}) de (${months.joinToString("|")}) de (\\d{4})\\.").find(text)
        assertNotNull("no «Última actualización: D de <mes> de AAAA.» in the policy", m)
        val (d, mo, y) = m!!.destructured
        return LocalDate.of(y.toInt(), months.indexOf(mo) + 1, d.toInt())
    }

    /** Every Kotlin literal of the app's sources, with its file and line. */
    private fun appLiterals(): List<Triple<File, Int, String>> = File(repo(), "app/src/main/java").walkTopDown()
        .filter { it.isFile && it.extension == "kt" }
        .flatMap { f -> kotlinLiterals(f.readText()).map { Triple(f, it.first, it.second) } }
        .toList()

    @Test
    fun thePolicyDateIsReadInEveryFormTheOwnerMayWrite() {
        assertEquals(LocalDate.of(2026, 11, 4), policyDate("Última actualización: 4 de noviembre de 2026."))
        assertEquals(LocalDate.of(2026, 10, 31), policyDate("x Última actualización: 31 de octubre de 2026. y"))
        assertTrue(policyDate("Última actualización: 30 de octubre de 2026.").isBefore(LocalDate.of(2026, 10, 31)))
    }

    @Test
    fun o1ThePolicySaysOnlyTheListedCopiesAreDeleted() {
        val p = policy()
        assertTrue(
            p,
            // R15 (1.4.0, Task 8 and Task 12): A6 also deletes the listed copies made before an import.
            ("Puedes pedir que se haga una copia nueva y se borren las copias automáticas y las de antes de importar " +
                "hechas antes del cambio: las que la app tiene apuntadas en esa carpeta. No se borran las que no tenga " +
                "apuntadas (por ejemplo, las de antes de la versión 1.2.1, las de otra bóveda o las de antes de importar " +
                "que guardaste en otro sitio) ni las que se hayan copiado a otro sitio (otra carpeta, la nube o su " +
                "papelera).") in p,
        )
        assertFalse("que la app hizo en esa carpeta" in p)
        assertFalse("se borren las copias automáticas de antes del cambio que la app" in p)
    }

    @Test
    fun o2AndR6TheA6TextsAreTheProposedOnes() {
        assertEquals(
            // R15 (1.4.0, Task 8): the import copies listed in the folder are replaced too.
            // Branch review, B I-2: and those made before the upgrade to 2.0.
            // 3.0, task 1.7: and the copy made before the new core (CORE_COPY_PREFIX).
            "Se hizo una copia nueva y se borraron las copias automáticas, las de antes de importar y las de antes de la 2.0 " +
                "y de la 3.0 hechas antes del cambio de contraseña: las que la app tenía apuntadas en esta carpeta. Las que se hayan " +
                "copiado a otro sitio (otra carpeta, la nube o su papelera) no se borran.",
            AUTO_BACKUP_REPLACED,
        )
        assertEquals(
            "La copia automática se hizo, pero no se pudieron borrar las antiguas. Se volverá a intentar en la próxima copia.",
            AUTO_BACKUP_OLD_NOT_DELETED,
        )
        // Where nothing tries again (the request was dropped, or there is none saved): the sentence without the promise.
        assertEquals("La copia automática se hizo, pero no se pudieron borrar las antiguas.", AUTO_BACKUP_OLD_NOT_DELETED_NO_RETRY)
        assertTrue(ALL_TOOL_TEXTS.containsAll(listOf(AUTO_BACKUP_OLD_NOT_DELETED, AUTO_BACKUP_OLD_NOT_DELETED_NO_RETRY)))
        // 2.1.2, R-1 of the Abogado's final ruling: when all that is left is a temporary copy still being written.
        assertEquals(
            "La copia automática se hizo, pero en la carpeta queda una copia a medio escribir que aún no se puede borrar. " +
                "Se volverá a intentar en la próxima copia.",
            AUTO_BACKUP_TEMP_LEFT,
        )
        assertEquals(
            "La copia automática se hizo, pero en la carpeta queda una copia a medio escribir que aún no se puede borrar.",
            AUTO_BACKUP_TEMP_LEFT_NO_RETRY,
        )
        assertTrue(ALL_TOOL_TEXTS.containsAll(listOf(AUTO_BACKUP_TEMP_LEFT, AUTO_BACKUP_TEMP_LEFT_NO_RETRY)))
    }

    @Test
    fun o3ToO8ThePlayConsoleStepsAreInPublicarPlay() {
        // 3.0, task P.10: what is of Google Play moved, as it was, to its own document.
        val pub = flat(read("docs/PUBLICAR-PLAY.md"))
        // O-3, owner's option A.
        assertTrue("Responde **«No»** a «¿Tu app recoge o comparte alguno de los tipos de datos de usuario obligatorios?»" in pub)
        assertFalse("tratamiento efímero" in pub)
        // O-4: no encryption form in Play.
        assertTrue("Play no tiene un formulario de cifrado (a diferencia del App Store)" in pub)
        assertFalse("En el formulario de exportación de Play" in pub)
        // O-5 and the owner's decision on Russia and Belarus.
        for (place in listOf("Guadalupe", "Martinica", "Guayana Francesa", "Reunión", "Mayotte", "San Pedro y Miquelón", "San Bartolomé",
            "San Martín", "Polinesia Francesa", "Nueva Caledonia", "Wallis y Futuna", "Rusia", "Bielorrusia")) {
            assertTrue(place, place in pub)
        }
        // O-6.
        assertTrue("**Estado de comerciante (DSA):** declara **«no comerciante»**" in pub)
        assertTrue("1-2-2027" in pub)
        // O-7.
        assertTrue("actualiza la fecha de la política el día que se publique y publica `docs/privacidad.html` en GitHub Pages antes de enviar la app a revisión" in pub)
        // The owner sets the publication day (PUBLICAR-PLAY 3.5): only the format, and never older than the reviewed policy.
        val date = policyDate(policy())
        assertFalse("older than the reviewed policy: $date", date.isBefore(LocalDate.of(2026, 10, 31)))
        // O-8: the developer name is the policy's.
        assertTrue("**Nombre de desarrollador:** «Egt17baa»" in pub)
        // The owner's open actions.
        assertTrue("## 9. Acciones pendientes del dueño" in read("docs/PUBLICAR.md"))
    }

    @Test
    fun r1AndR2ThePolicyNamesHibpsOperatorAndKeepsNothing() {
        val p = policy()
        assertTrue(
            ("Have I Been Pwned lo gestiona Superlative Enterprises Pty Ltd, en Australia, fuera de la Unión Europea, y usa " +
                "Cloudflare para atender las consultas; tu proveedor de red y cada uno de ellos lo tratan según su propia " +
                "política (la de Have I Been Pwned: haveibeenpwned.com/Privacy). Nosotros no recibimos nada de esa consulta.") in p,
        )
        assertTrue("tu identidad ni tus contactos. Como no recibimos datos, no conservamos ninguno." in p)
    }

    @Test
    fun r3ToR5TheToolsSummaryIsTheProposedOne() {
        val texts = literals("app/src/main/java/app/seguridad/ui/screens/ToolsScreen.kt")
        assertTrue(
            "El cifrado y el análisis de las imágenes se hacen en tu móvil. Solo «¿Filtrada?» y «Comprobar filtraciones» usan " +
                "internet, cuando las pulsas, y solo envían 5 caracteres de la huella de cada contraseña." in texts,
        )
        assertTrue("Cifrado autenticado (AES-256-GCM, ChaCha20-Poly1305 y otros): si lo cifrado se cambia, se detecta al descifrarlo." in texts)
        val src = flat(read("app/src/main/java/app/seguridad/ui/screens/ToolsScreen.kt"))
        assertTrue(
            src,
            "\"Tu contraseña se convierte en clave con Argon2id (\${kdf.label}), que hace muy lento cada intento de " +
                "adivinarla por fuerza bruta. Una contraseña corta sigue siendo débil.\"" in src,
        )
        assertFalse(texts.any { it.startsWith("Todo se hace en tu móvil") })
    }

    @Test
    fun r7TheListingNamesNoMessagingBrand() {
        val listing = read("docs/ficha-google-play.md").substringAfter("## Descripción breve")
        assertFalse("WhatsApp" in listing || "Telegram" in listing)
        // 2.0, O-3 of the Abogado Digital: the short full description (annex A) says it without naming any app.
        val full = listing.substringAfter("## Descripción completa\n").substringBefore("\n## ")
        assertTrue("envíalos por el canal que quieras" in full)
    }

    @Test
    fun r8ToR10TheLicencesAndTheName() {
        val licenses = read("app/src/main/java/app/seguridad/ui/screens/LicensesScreen.kt")
        assertTrue("AndroidX (Core, Activity, Fragment, Lifecycle, Navigation, Biometric y otras bibliotecas de AndroidX)" in licenses)
        assertTrue("\"Guava ListenableFuture, JetBrains Annotations y JSpecify\", \"Apache-2.0\"" in licenses)
        val notice = flat(read("NOTICE"))
        assertTrue(
            notice,
            ("- ZXing (Apache-2.0). Its NOTICE file includes: \"Barcode4J Copyright 2002-2010 Jeremias Märki, Copyright " +
                "2005-2006 Dietmar Bürkle. Portions of this software were contributed under section 5 of the Apache License.\"") in notice,
        )
        val readme = flat(read("README.md"))
        assertTrue(
            // 2.0, O-C7 and R-C4 of the Abogado (abogado-2.0-cristal.md): the current icon and the earlier ones.
            // 2.1, R-5 of the Abogado's final review (abogado-2.1-final.md): the icon's letters and their font.
            // 3.0, task 1.7 bis (O-10 of the GPLv3 opinion and R-2 of its addendum): the GPL and the term (e) of NOTICE.
            ("**Nombre.** La GPL no da derechos sobre el nombre «Clavero» ni sobre sus logos (término (e) de `NOTICE`), que " +
                "incluyen el icono de la app, el actual y los anteriores. Los archivos del icono se publican con la " +
                "GPL-3.0-only, pero su dibujo identifica a Clavero. " +
                "Las letras «C» y «L» del icono son contornos de Liberation Serif Bold (SIL Open Font License 1.1); la app " +
                "no incluye la fuente. " +
                "Si publicas una versión modificada, márcala como distinta y usa otro nombre y otro icono, y mejor también " +
                "otro identificador de paquete, para que nadie la confunda con esta.") in readme,
        )
        assertFalse("®" in readme)
    }

    @Test
    fun r11SecurityGivesTheProjectAddressAndNoOther() {
        val sec = read("SECURITY.md")
        assertTrue("Si no aparece, escribe a seguridad.egt17baa@gmail.com antes de publicar los detalles." in flat(sec))
        assertTrue("Private vulnerability reporting" in sec)
        val mails = Regex("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+").findAll(sec).map { it.value }.toSet()
        assertEquals(setOf("seguridad.egt17baa@gmail.com"), mails)
    }

    @Test
    fun r12AndDonationsInTheReadme() {
        val readme = flat(read("README.md"))
        assertTrue("Comprobado el 31-10-2026 en la revisión final del Abogado Digital: el SHA-256 coincide y `cmp` no escribe nada." in readme)
        // Owner's decision (P-6): never donations, as the policy says.
        assertFalse("donaciones que condicionen" in readme)
        assertTrue("versión de pago, donaciones ni uso de datos con fines comerciales" in readme)
    }

    @Test
    fun r13NoButtonSaysCameraToTalkBack() {
        assertEquals("Escanear QR", QR_SCAN)
        // The camera emoji only as the decoration of ScanQrLabel: alone in its literal, on a line hidden from TalkBack.
        val cameras = appLiterals().filter { "📷" in it.third }
        assertEquals(cameras.map { "${it.first.name}:${it.second}" }.toString(), 1, cameras.size)
        val (file, line, text) = cameras.single()
        assertEquals("Components.kt", file.name)
        assertEquals("📷", text)
        assertTrue("clearAndSetSemantics" in file.readLines()[line - 1])
        // QR_SCAN is shown only through ScanQrLabel, never as a label of its own.
        val users = File(repo(), "app/src/main/java").walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { f -> f.readLines().any { Regex("\\bQR_SCAN\\b") in it && !it.trimStart().startsWith("import ") } }
            .map { it.name }.toSet()
        assertEquals(setOf("ToolTexts.kt", "Components.kt"), users)
        val label = read("app/src/main/java/app/seguridad/ui/theme/Components.kt").substringAfter("fun ScanQrLabel()").substringBefore("\n}\n")
        assertTrue(label, "Text(QR_SCAN)" in label)
    }

    // M-2 of the review of this batch: R-14's reason holds for every screen that may be in a Play screenshot.
    @Test
    fun noAppTextSaysWallet() {
        val bad = appLiterals().filter { "wallet" in it.third.lowercase() }.map { "${it.first.name}:${it.second} «${it.third}»" }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test
    fun r14TheCreateTextSaysCryptocurrencyWallets() {
        assertTrue("frases semilla de tus carteras de criptomonedas" in VAULT_CREATE_INTRO)
        assertFalse("wallet" in VAULT_CREATE_INTRO.lowercase())
    }

    // R-5 of the earlier dictamen: with no identity, the advice on passwords and 2FA stays, without «renueva tu identidad».
    @Test
    fun theAdviceWithoutIdentityIsTheSameSentenceWithoutTheRenewal() {
        assertEquals(
            "Si temes que alguien tenga la contraseña anterior y una copia, con las dos puede ver todo lo que guardabas al " +
                "hacerla: cambia las contraseñas y los códigos 2FA que más te importen.",
            PASSWORD_CHANGE_SECRETS_HINT,
        )
        assertEquals(PASSWORD_CHANGE_SECRETS_HINT.removeSuffix(".") + ", y renueva tu identidad.", PASSWORD_CHANGE_RENEW_HINT)
        assertTrue(PASSWORD_CHANGE_SECRETS_HINT in ALL_TOOL_TEXTS)
    }

    /** 3.0, part 2, O-5 and R-6 of the Abogado: X-Wing is a published draft, never a standard, and the README says who does it now. */
    @Test
    fun xWingIsNeverCalledAStandard() {
        val formats = read("README.md").lines().single { it.startsWith("**Formatos nuevos de la 1.2.0**") }
        assertTrue("X-Wing, publicado como borrador (`draft-ietf-hpke-pq-05`) y todavía no como estándar." in formats)
        assertTrue("Hasta la 2.1.x las hacía Bouncy Castle; desde la 3.0, los crates de RustCrypto, dalek y `hpke` del núcleo en Rust." in formats)
        assertTrue("Hay dos excepciones, que se comprueban de otra manera." in formats)
        val export = read("docs/PUBLICAR-PLAY.md").lines().single { it.startsWith("- **Cifrado / exportación:**") }
        assertTrue("y el KEM híbrido X-Wing, publicado como borrador en el IETF" in export)
        assertFalse("algoritmos estándar y publicados" in export)
        assertFalse("primitivas estándar" in export)
    }

    /** 3.0, part 1, O-3 of the Abogado (addendum): what Bouncy Castle still does, by its uses; the part that moves one to the core takes it out. */
    @Test
    fun theNoteOfBouncyCastleSaysWhatItStillDoes() {
        val note = "Operaciones criptográficas que aún no hace el núcleo en Rust; entre ellas, " +
            "leer exportaciones cifradas de otras apps, el «Laboratorio de hashes» y «Repartir un secreto»."
        assertTrue("\"bouncycastle.txt\", \"$note\")" in read("app/src/main/java/app/seguridad/ui/screens/LicensesScreen.kt"))
        for (use in listOf("imports/ImportKdf.kt", "tools/hashlab/HashLab.kt", "tools/slip39/Slip39.kt")) {
            assertTrue(use, "import org.bouncycastle." in read("app/src/main/java/app/seguridad/$use"))
        }
        // Part 2, task 2.12: the contacts are in the core, and only these files still use it.
        val root = File(repo(), "app/src/main/java/app/seguridad")
        val users = root.walk().filter { it.extension == "kt" && "org.bouncycastle" in it.readText() }.map { it.relativeTo(root).invariantSeparatorsPath }
        assertEquals(
            listOf("imports/BitwardenCrypto.kt", "imports/ImportKdf.kt", "net/DistrustedCertificates.kt", "tools/hashlab/HashLab.kt", "tools/slip39/Slip39.kt"),
            users.sorted().toList(),
        )
    }
}
