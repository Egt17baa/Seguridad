// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 3.0, parte 3, tarea 3.7 (R46 del director): de la subida en el sitio no queda nada. La lista es cerrada, de pares «nombre,
 * archivo», cada nombre en el archivo donde estaba, porque algunos nombres se quedan en otros (`VaultData.upgraded` de
 * `Vault.kt`, el `held` de `ImportKdf.kt` y de `QrHandoff.kt`). Lee el código sin comentarios y con el nombre entero.
 */
class SubidaEnElSitioFuenteTest {
    private val main = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "app/src/main") }.first { it.isDirectory }
    private val raiz = File(main, "java/app/seguridad")

    private val archivosEnteros = listOf("vault/PendingCoreCopy.kt", "vault/PendingUpgrade.kt", "ui/screens/VaultUpgrade.kt")

    /** Los nombres de cada archivo, separados por espacios. */
    private val lista: Map<String, String> = mapOf(
        "vault/VaultStore.kt" to """
            coreCopies PendingCoreCopy exportBeforeCore completeCoreCopy completeCoreLocked coreRefusal coreCopyPending
            coreCopyBlocking coreAutoCopyFailed coreAutoCopyNotDone coreCopyNotice coreCopyNoticeShown CoreCopyNotice
            coreCopyNotNeeded coreCopyDoneNow coreCopyRefusal coreCopyDone onCoreCopyDone beforeCore core
            upgrades PendingUpgrade upgrade completeUpgrade completeUpgradeLocked exportBeforeUpgrade beforeUpgrade
            beforeUpgradeOnly pendingUpgrade upgradeCopying upgradeRefusal upgradeAutoCopyFailed upgradeAutoCopyNotDone
            upgradeDone upgradeDoneShown UPGRADE_PENDING UPGRADE_COPYING CORE_COPY_PENDING CORE_COPY_COPYING
            onDiskStill held upgraded Waiting NOTHING_WAITS afterOpening afterCoreCopy needsMaster _needsMaster
            needsMasterForContacts NEEDS_MASTER_FOR_CONTACTS ATTACHMENT_NOT_COPIED attachmentNotCopied
        """,
        "vault/Vault.kt" to "UPGRADE_NEEDS_MASTER UPGRADE",
        "vault/AutoBackup.kt" to """
            CORE_COPY_PREFIX CORE_TEMP_NAME CORE_COPY_NAME copyBeforeUpgrade copyBeforeCore exportBeforeUpgrade exportBeforeCore
            coreCopyBlocking upgradeCopying
        """,
        "vault/ContactsView.kt" to "ContactsGate contactsGate NEEDS_MASTER_NOTICE NOT_SAVED_STATE NOT_OPENED masterFailureMessage",
        "AppContainer.kt" to "beforeUpgrade copyBeforeUpgrade coreCopyDone onCoreCopyDone beforeCore copyBeforeCore copiaAntesDe30",
        "settings/Settings.kt" to "copiaAntesDe30",
        "settings/Opening.kt" to "CORE_COPY CORE_COPY_DONE UPGRADE UPGRADE_DONE upgradePending upgradeDone coreCopyPending coreCopyDone",
        "ui/AppNavHost.kt" to """
            CORE_COPY CORE_COPY_DONE UPGRADE UPGRADE_DONE upgradePending upgradeDone coreCopyPending coreCopyDone coreCopyNotice
            pendingUpgrade CoreCopyDialog CoreCopyDoneNotice VaultUpgradeDialog VaultUpgradeDoneNotice
        """,
        "ui/screens/ImportScreen.kt" to "coreCopyRefusal",
        "ui/screens/VaultScreen.kt" to "UPGRADE_NEEDS_MASTER UPGRADE",
        "ui/screens/ContactsScreen.kt" to """
            ContactsGate contactsGate NEEDS_MASTER_NOTICE MasterPrompt needsMasterForContacts pendingUpgrade upgradeCopying
        """,
    )

    private val pares = lista.flatMap { (archivo, nombres) -> nombres.split(Regex("\\s+")).filter { it.isNotEmpty() }.map { it to archivo } }

    private val trozo = Regex("\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*+\"|'(?:\\\\.|[^'\\\\\\n])'|/\\*[\\s\\S]*?\\*/|//[^\\n]*")

    /** [texto] sin sus comentarios; las cadenas se quedan, también si dentro hay un `//`. */
    private fun codigo(texto: String): String = trozo.replace(texto) { m -> if (m.value.startsWith("/")) " " else m.value }

    /** Los que solo cuentan como parámetro (el plan): `core` está también en los `import app.seguridad.core.…`. */
    private val soloParametro = setOf("upgraded", "core")

    private fun esta(nombre: String, codigo: String) =
        Regex("(?<!\\w)${Regex.escape(nombre)}" + if (nombre in soloParametro) "\\s*[:=]" else "\\b").containsMatchIn(codigo)

    @Test fun noQuedaNingunNombreDeLaListaEnSuArchivo() {
        val fuentes = lista.keys.associateWith { codigo(File(raiz, it).readText()) }
        assertEquals(emptyList<Pair<String, String>>(), pares.filter { (nombre, archivo) -> esta(nombre, fuentes.getValue(archivo)) })
    }

    @Test fun losTresArchivosNoEstan() {
        assertEquals(emptyList<String>(), archivosEnteros.filter { File(raiz, it).exists() })
    }

    @Test fun elNombreDeLaCopiaDeAntesDeLa30NoEstaEnLaApp() {
        val con = main.walk().filter { it.isFile && "seguridad-antes-de-3-0-" in it.readText() }.map { it.relativeTo(main).path }.sorted().toList()
        assertEquals(emptyList<String>(), con)
    }

    /** Lo que se conserva (R46) sigue: el nombre de la 2.0, solo para contarlas, y la conversión dentro de una copia. */
    @Test fun loQueSeConservaSigue() {
        val copias = codigo(File(raiz, "vault/AutoBackup.kt").readText())
        for (n in listOf("UPGRADE_COPY_PREFIX", "UPGRADE_TEMP_NAME", "UPGRADE_COPY_NAME")) assertTrue(n, esta(n, copias))
        val boveda = codigo(File(raiz, "vault/Vault.kt").readText())
        assertTrue("fun VaultData.upgraded(" in boveda)
        for (n in listOf("afterMasterUnlockWithData", "readAsImported", "resolve", "openVersion")) assertTrue(n, esta(n, boveda))
    }

    /** La regla ve un nombre en el código, y no en un comentario ni dentro de otro nombre. */
    @Test fun laReglaVeElCodigoYNoLosComentarios() {
        val fuente = "/** [held] */\nval u = \"https://x\" // upgrade\nval x = f(upgraded = 1)\nval c = '\"' + held\n"
        val limpio = codigo(fuente)
        assertTrue(esta("held", limpio))
        assertTrue(esta("upgraded", limpio))
        assertEquals(false, esta("upgrade", limpio))
        assertTrue("https://x" in limpio)
        assertEquals("cada par una vez", pares.size, pares.toSet().size)
    }
}
