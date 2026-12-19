// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2.0, tarea 10 (fase B): lo que se enseña al abrir, de uno en uno ([openingItem]), en todas las combinaciones. «Antes
 * de empezar» va antes que todo (O-7: saltar la guía nunca lo salta); la guía nunca retrasa el paso a v4 ni su copia,
 * nunca tapa el bloqueo ni una entrega pendiente, y solo sale en una pestaña.
 */
class OpeningTest {
    private fun all(): Sequence<OpeningState> = sequence {
        val b = listOf(false, true)
        for (notice in b) for (phase in VaultPhase.entries) for (up in b) for (upDone in b) for (master in b) for (vaults in b)
            for (a6 in b) for (rename in b) for (look in b) for (guide in listOf(null) + GuideKind.entries) for (tab in b) for (delivery in b)
                for (core in b) for (coreDone in b) yield(OpeningState(notice, phase, up, upDone, master, vaults, a6, rename, look, guide, tab, delivery, core, coreDone))
    }

    /** What each item needs to be true to be shown at all. */
    private fun wanted(s: OpeningState, item: OpeningItem): Boolean = when (item) {
        OpeningItem.NOTICE -> !s.noticeAccepted
        OpeningItem.CORE_COPY -> s.coreCopyPending && s.vault == VaultPhase.OPEN
        OpeningItem.CORE_COPY_DONE -> s.coreCopyDone && s.vault == VaultPhase.OPEN
        OpeningItem.UPGRADE -> s.upgradePending && s.vault == VaultPhase.OPEN
        OpeningItem.UPGRADE_DONE -> s.upgradeDone && s.vault == VaultPhase.OPEN
        OpeningItem.MASTER_CHANGED -> s.masterChangedOpen
        OpeningItem.VAULTS_NOTICE -> s.vaultsNotice
        OpeningItem.A6_OUTCOME -> s.a6Outcome
        OpeningItem.RENAME -> s.renameDue && s.vault.calm
        OpeningItem.APPEARANCE -> s.appearanceDue && s.vault.calm
        OpeningItem.GUIDE -> s.guide != null && s.vault.calm && s.onTabRoot && !s.deliveryPending
    }

    private val VaultPhase.calm get() = this == VaultPhase.OPEN || this == VaultPhase.NONE

    @Test fun oneAtATimeInEveryCombination() {
        var n = 0
        for (s in all()) {
            n++
            val shown = openingItem(s)
            // The first of the order that is wanted, and only that one.
            assertEquals(s.toString(), OpeningItem.entries.firstOrNull { wanted(s, it) }, shown)
        }
        assertEquals(2 * 4 * 2048 * 3, n)
    }

    @Test fun theNoticeBeforeAnything() {
        for (s in all().filter { !it.noticeAccepted }) assertEquals(OpeningItem.NOTICE, openingItem(s))
    }

    @Test fun theGuideNeverDelaysTheUpgradeNorItsCopy() {
        for (s in all().filter { it.noticeAccepted && it.vault == VaultPhase.OPEN && (it.upgradePending || it.upgradeDone) }) {
            assertTrue(s.toString(), openingItem(s) in setOf(OpeningItem.CORE_COPY, OpeningItem.CORE_COPY_DONE, OpeningItem.UPGRADE, OpeningItem.UPGRADE_DONE))
        }
    }

    /**
     * 3.0, task 1.7, RP-10: the line of the copy made comes after the choice of 3.0 and before the upgrade's choice (no
     * dialog changes under the finger), only with the vault open (never over the gate); and the line of the new look
     * waits for it as it waits for the line of the upgrade.
     */
    @Test fun theCoreCopyLineBeforeTheUpgradeAndNeverOverTheGate() {
        assertEquals(
            listOf(OpeningItem.NOTICE, OpeningItem.CORE_COPY, OpeningItem.CORE_COPY_DONE, OpeningItem.UPGRADE, OpeningItem.UPGRADE_DONE),
            OpeningItem.entries.take(5),
        )
        for (s in all().filter { it.noticeAccepted && it.coreCopyDone }) {
            val shown = openingItem(s)
            if (s.vault != VaultPhase.OPEN) assertTrue(s.toString(), shown != OpeningItem.CORE_COPY_DONE)
            else assertEquals(s.toString(), if (s.coreCopyPending) OpeningItem.CORE_COPY else OpeningItem.CORE_COPY_DONE, shown)
        }
        val main = generateSequence(java.io.File(".").absoluteFile) { it.parentFile }
            .map { java.io.File(it, "app/src/main/java/app/seguridad/ui/AppNavHost.kt") }.first { it.isFile }.readText()
        assertTrue("val appearanceReady = renameReady && !renameVisible && upgradeDone == null && coreCopyNotice == null" in main)
    }

    /** 3.0, task 1.7: the choice before the new core saves anything comes before the 2.0 one, and only with the vault open. */
    @Test fun theCoreCopyFirstAndOnlyWithTheVaultOpen() {
        for (s in all().filter { it.noticeAccepted && it.coreCopyPending }) {
            assertEquals(s.toString(), s.vault == VaultPhase.OPEN, openingItem(s) == OpeningItem.CORE_COPY)
        }
    }

    @Test fun theGuideNeverCoversTheLockNorADelivery() {
        for (s in all()) {
            if (openingItem(s) != OpeningItem.GUIDE) continue
            assertTrue(s.vault == VaultPhase.OPEN || s.vault == VaultPhase.NONE)
            assertTrue(s.onTabRoot && !s.deliveryPending)
        }
        val ready = OpeningState(true, VaultPhase.OPEN, false, false, false, false, false, false, false, GuideKind.WHATS_NEW, true, false)
        assertEquals(OpeningItem.GUIDE, openingItem(ready))
        assertNull(openingItem(ready.copy(vault = VaultPhase.LOCKED)))
        assertNull(openingItem(ready.copy(vault = VaultPhase.LOADING)))
        assertNull(openingItem(ready.copy(deliveryPending = true)))
        assertNull(openingItem(ready.copy(onTabRoot = false)))
        // A new install sees the whole guide before «Crea tu bóveda», after «Antes de empezar».
        assertEquals(OpeningItem.GUIDE, openingItem(ready.copy(vault = VaultPhase.NONE, guide = GuideKind.FULL)))
        assertEquals(OpeningItem.NOTICE, openingItem(ready.copy(noticeAccepted = false, vault = VaultPhase.NONE, guide = GuideKind.FULL)))
        // The new look's line first, then what is new.
        assertEquals(OpeningItem.APPEARANCE, openingItem(ready.copy(appearanceDue = true)))
    }

    /** The navigation draws each dialog only when [openingItem] picks it (one at a time). */
    @Test fun theScreenDrawsWhatItPicks() {
        val main = generateSequence(java.io.File(".").absoluteFile) { it.parentFile }
            .map { java.io.File(it, "app/src/main/java/app/seguridad/ui/AppNavHost.kt") }.first { it.isFile }.readText()
        // Ronda 2 (n-1): every item but «Antes de empezar», the upgrade's two included (ronda 1, I-1).
        for (item in OpeningItem.entries - OpeningItem.NOTICE) {
            assertTrue(item.name, "showing == OpeningItem.${item.name}" in main)
        }
        assertTrue("openingItem(" in main)
        // «Antes de empezar» returns before any of them, in AppNavHost.
        assertTrue(main.indexOf("NoticeScreen(") < main.indexOf("openingItem("))
    }

    /**
     * Ronda 1 (m-7, I-1): every dialog of the queue is drawn once in ui/, and that one call is behind its own
     * `showing == OpeningItem.X` (on its line or the one before): none can be drawn on its own again. The upgrade's two
     * are drawn by the navigation too, so they show over every screen with the vault open, never over the gate.
     */
    @Test fun eachDialogIsDrawnOnceBehindItsCondition() {
        val ui = generateSequence(java.io.File(".").absoluteFile) { it.parentFile }
            .map { java.io.File(it, "app/src/main/java/app/seguridad/ui") }.first { it.isDirectory }
        val calls = mapOf(
            "CoreCopyDialog(" to OpeningItem.CORE_COPY,
            "CoreCopyDoneNotice(" to OpeningItem.CORE_COPY_DONE,
            "VaultUpgradeDialog(" to OpeningItem.UPGRADE,
            "VaultUpgradeDoneNotice(" to OpeningItem.UPGRADE_DONE,
            "MasterChangedDialog(" to OpeningItem.MASTER_CHANGED,
            "vaultsNotice?.let" to OpeningItem.VAULTS_NOTICE,
            "ReplaceOutcomeDialog(" to OpeningItem.A6_OUTCOME,
            "RenameNoticeDialog(" to OpeningItem.RENAME,
            "AppearanceNoticeDialog(" to OpeningItem.APPEARANCE,
            "GuideDialog(" to OpeningItem.GUIDE,
        )
        val files = ui.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        for ((call, item) in calls) {
            val found = files.flatMap { f ->
                val lines = f.readLines()
                lines.withIndex().filter { (_, l) ->
                    val t = l.trimStart()
                    call in l && !t.startsWith("*") && !t.startsWith("//") && !t.startsWith("/*") && "fun ${call.removeSuffix("(")}(" !in l
                }.map { (i, l) -> Triple(f.name, l, if (i > 0) lines[i - 1] else "") }
            }
            assertEquals("$call: ${found.map { it.first }}", 1, found.size)
            val (file, line, before) = found.single()
            assertEquals(call, "AppNavHost.kt", file)
            assertTrue("$call is not behind its condition", "showing == OpeningItem.${item.name}" in line || "showing == OpeningItem.${item.name}" in before)
        }
    }

    /**
     * Ronda 1 (m-1): a guide asked for from Ajustes is kept only while it can be shown there (on the tab of Ajustes, with
     * the vault open or with none); anywhere else it is forgotten, so it never comes up later by itself (over the gate,
     * or out of a tab).
     */
    @Test fun aRequestIsKeptOnlyWhereItWasAsked() {
        for (phase in VaultPhase.entries) for (tab in listOf(null, "vault", "codes", "contacts", "tools", "settings")) {
            val kept = guideRequestKept(tab, phase)
            assertEquals("$tab $phase", tab == "settings" && (phase == VaultPhase.OPEN || phase == VaultPhase.NONE), kept)
        }
    }

    /**
     * Ronda 1 (m-9): the two snackbars that come by themselves (what the calendar copied, and «Activar huella» cut short)
     * are taken only once nothing of the queue is on screen: the navigation says so, and the vault's screen waits for it
     * before taking them (taking one marks it as seen).
     */
    @Test fun theSnackbarsWaitForTheQueue() {
        fun src(path: String) = generateSequence(java.io.File(".").absoluteFile) { it.parentFile }
            .map { java.io.File(it, "app/src/main/java/app/seguridad/$path") }.first { it.isFile }.readText()
        assertTrue("LocalOpeningBusy provides (showing != null)" in src("ui/AppNavHost.kt"))
        val vault = src("ui/screens/VaultScreen.kt")
        val wait = "snapshotFlow { openingBusy.value }.first { !it }"
        assertEquals(2, Regex(Regex.escape(wait)).findAll(vault).count())
        assertTrue(vault.indexOf(wait) < vault.indexOf("BiometricVault.interruptionShown(message)"))
        assertTrue(vault.lastIndexOf(wait) < vault.indexOf("autoBackup.takeScheduled(scheduled)"))
    }
}
