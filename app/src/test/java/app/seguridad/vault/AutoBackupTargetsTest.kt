// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import app.seguridad.AppContainer
import app.seguridad.crypto.KdfParams
import app.seguridad.imports.IMPORT_COPY_MASTER_CHANGED
import app.seguridad.settings.LegacyVaultSettings
import app.seguridad.settings.SettingsStore
import app.seguridad.settings.TargetRefusal
import app.seguridad.settings.VaultSettings
import app.seguridad.settings.canAddTarget
import app.seguridad.settings.decodeSettings
import app.seguridad.settings.firstBackupError
import app.seguridad.settings.oldestBackupAt
import app.seguridad.settings.replaceToldAny
import app.seguridad.settings.a6Summary
import app.seguridad.settings.listedCopies
import app.seguridad.settings.vault
import app.seguridad.settings.withAutoBackupResult
import app.seguridad.settings.withTarget
import app.seguridad.settings.withImportCopy
import app.seguridad.settings.withTargetAdded
import app.seguridad.settings.withTargetFolderChanged
import app.seguridad.settings.withTargetRemoved
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlin.coroutines.CoroutineContext

/**
 * 2.0, task 8 (design «Copias»): up to 3 targets per vault, each with its calendar and its own lists; A6, the rotation and
 * the copies before importing by target and by vault; the settings of 1.4.3 as one [BackupSchedule.ON_CHANGE] target.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AutoBackupTargetsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val masterA = "maestra-de-prueba-a"
    private val masterB = "maestra-de-prueba-b"

    /** November 2030: later than the files' own times, so no copy looks missed by them. */
    private fun at(d: Int, h: Int = 10, m: Int = 0) = LocalDateTime.of(2030, 11, d, h, m).toInstant(ZoneOffset.UTC).toEpochMilli()

    private var clock = at(13)

    private fun store(name: String, beforeReplace: (suspend () -> ReplacePrepared)? = null) =
        if (beforeReplace == null) {
            VaultStore(File(tmp.newFolder(name), "vault.bin"), Dispatchers.Unconfined, Dispatchers.Unconfined, now = { clock }, kdf = { KdfParams(1024, 1, 1) })
        } else {
            VaultStore(
                File(tmp.newFolder(name), "vault.bin"), Dispatchers.Unconfined, Dispatchers.Unconfined, now = { clock },
                kdf = { KdfParams(1024, 1, 1) }, beforeReplace = beforeReplace,
            )
        }

    private fun VaultStore.data() = (state.value as VaultState.Unlocked).data

    private fun note(id: String) = VaultEntry(id, EntryType.NOTE, "Nota $id", notes = "secreto $id", createdAt = 0, updatedAt = 0)

    private suspend fun opened(name: String, master: String) = store(name).apply {
        load()
        create(master.toCharArray())
    }

    /** Files in memory; a document id is the file's name (a rename changes it, as with ExternalStorageProvider). */
    private class Folder : BackupTarget {
        val files = LinkedHashMap<String, ByteArray>()
        /** Every file created here, in order. */
        val created = mutableListOf<String>()
        /** Called at the first byte written (to cut the copy in the middle). */
        var onWrite: (() -> Unit)? = null
        /** Called once a copy has its final name. */
        var onRename: () -> Unit = {}
        /** Thrown by [create] (a folder that cannot be written); [tries] counts the attempts. */
        var failCreate: Exception? = null
        var tries = 0

        override suspend fun create(name: String): BackupFile {
            tries++
            failCreate?.let { throw it }
            check(name !in files)
            files[name] = ByteArray(0)
            created += name
            return object : BackupFile {
                var current = name
                override val id: String get() = "doc:$current"

                override suspend fun write(writer: suspend (OutputStream) -> Unit) {
                    writer(object : OutputStream() {
                        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
                        override fun write(b: ByteArray, off: Int, len: Int) {
                            onWrite?.let { hook ->
                                onWrite = null
                                hook()
                            }
                            files[current] = files.getValue(current) + b.copyOfRange(off, off + len)
                        }
                    })
                }

                override fun rename(to: String) {
                    check(to !in files)
                    files[to] = files.remove(current)!!
                    current = to
                    onRename()
                }

                override fun delete() {
                    files.remove(current)
                }
            }
        }

        /** Thrown by [list] from the call number [failListFrom] on (0: every call), to fail the listing of a rotation. */
        var failListFrom: Int? = null
        private var lists = 0

        override fun list(prefix: String): List<BackupEntry> {
            val n = lists++
            failListFrom?.let { if (n >= it) throw java.io.IOException("no se puede listar") }
            alListar()
            return files.keys.filter { it.startsWith(prefix) }.map { BackupEntry("doc:$it", it) }
        }

        override fun nombres(prefix: String): Set<String> {
            return files.keys.filter { it.startsWith(prefix) }.toSet()
        }

        /** R91: runs at each [list] (it may throw), and after each [delete], whose ids are in [pedidos]. */
        var alListar: () -> Unit = {}
        var alBorrar: () -> Unit = {}
        val pedidos = mutableListOf<String>()

        fun resetLists() {
            lists = 0
        }

        /** Thrown by [delete] (a folder that refuses). */
        var failDelete: Exception? = null

        override fun delete(id: String) {
            pedidos += id
            failDelete?.let { throw it }
            files.remove(id.removePrefix("doc:"))
            alBorrar()
        }

        fun copies() = files.keys.filter { it.startsWith(AUTO_BACKUP_PREFIX) && !it.endsWith(".tmp") }
    }

    private val settings by lazy { SettingsStore(File(tmp.root, "settings.json"), Dispatchers.Unconfined) }

    /** As AppContainer wires it: the vault [id]'s targets from the settings, each result recorded there. */
    private fun TestScope.auto(
        s: VaultStore,
        id: String,
        folders: Map<String, Folder>,
        /** Runs after each result is recorded (round 3: an import right after a folder replaced). */
        afterResult: suspend (AutoBackupResult) -> Unit = {},
        /** Round 5 (m-2): whether a write of the A6 request goes through (false: a full disk for that write). */
        a6Writes: (A6State) -> Boolean = { true },
        /** Runs at each reading of the targets (3.0, task 3.3: settings that cannot be read). */
        alLeer: () -> Unit = {},
    ) = AutoBackup(
        s,
        targets = {
            alLeer()
            settings.settings.value.vault(id).targets
        },
        open = { folders[it] },
        scope = backgroundScope,
        now = { clock },
        onResult = { r ->
            settings.updateVault(id) { it.withAutoBackupResult(r, s.generation) }
            afterResult(r)
        },
        zone = ZoneOffset.UTC,
        // Round 4: the A6 request in the settings, as AppContainer keeps it.
        a6 = { settings.settings.value.vault(id).a6 },
        onA6 = { state ->
            if (a6Writes(state)) {
                settings.updateVault(id) { it.copy(a6 = state) }
                true
            } else {
                false
            }
        },
    ).also { runCurrent() }

    private fun TestScope.settle() {
        advanceTimeBy(AUTO_BACKUP_DEBOUNCE_MS + 1)
        runCurrent()
    }

    private fun target(id: String, uri: String) = settings.settings.value.vault(id).targets.single { it.uri == uri }

    /** What a copy holds, opened with [master] in a phone of its own: the titles of its entries. */
    private suspend fun titlesIn(copy: ByteArray, master: String): Set<String> {
        val other = store("abrir-${System.nanoTime()}").apply { load() }
        other.importReplace(ByteArrayInputStream(copy), master.toCharArray())
        return (other.state.value as VaultState.Unlocked).entries.map { it.title }.toSet()
    }

    @Test fun threeTargetsMax() = runTest {
        var v = VaultSettings()
        for (n in 1..4) v = v.withTargetAdded("content://c$n", BackupSchedule.ON_CHANGE)
        assertEquals(listOf("content://c1", "content://c2", "content://c3"), v.targets.map { it.uri })
        assertEquals(TargetRefusal.TOO_MANY, v.canAddTarget("content://c4"))
        assertEquals(TargetRefusal.ALREADY_A_TARGET, v.canAddTarget("content://c2"))
        assertEquals(v, v.withTargetFolderChanged("content://c1", "content://c2")) // Never one folder twice.
        assertEquals(TargetRefusal.ALREADY_A_TARGET, v.withTargetRemoved("content://c3").canAddTarget("content://c1"))
        assertNull(v.withTargetRemoved("content://c3").canAddTarget("content://c4"))
        // A settings file with more (or one folder twice) is read as at most 3, never one folder twice.
        File(tmp.root, "settings.json").writeText(
            """{"perVault":{"v":{"targets":[{"uri":"content://c1","keep":3,"schedule":"DAILY"},{"uri":"content://c1","keep":5,"schedule":"WEEKLY","copies":["dup"]},""" +
                """{"uri":"content://c2","keep":7,"schedule":"ON_CHANGE"},{"uri":"content://c3","keep":10,"schedule":"MONTHLY"},""" +
                """{"uri":"content://c4","keep":5,"schedule":"ON_CHANGE","copies":["d4"]}]}}}""",
        )
        settings.load()
        val read = settings.settings.value.vault("v").targets
        assertEquals(listOf("content://c1", "content://c2", "content://c3"), read.map { it.uri })
        assertEquals(listOf(3, 5, 10), read.map { it.keep }) // 7 is not a choice: 5.
        assertEquals(listOf(BackupSchedule.DAILY, BackupSchedule.ON_CHANGE, BackupSchedule.MONTHLY), read.map { it.schedule })
        // Review M-7: the lists of the targets left out are kept as past ones, never lost.
        val past = settings.settings.value.vault("v").pastTargets
        assertEquals(listOf(listOf("dup"), listOf("d4")), past.map { it.copies })

        // Three targets: one change, one copy in each, one at a time and in their order.
        val s = opened("a", masterA)
        val order = mutableListOf<String>()
        val folders = (1..3).associate { n -> "content://f$n" to Folder().also { f -> f.onWrite = { order += "f$n" } } }
        auto(s, "a", folders)
        settings.updateVault("a") { (1..3).fold(it) { acc, n -> acc.withTargetAdded("content://f$n", BackupSchedule.ON_CHANGE) } }
        s.upsert(note("1"))
        settle()
        assertEquals(listOf("f1", "f2", "f3"), order)
        for ((uri, f) in folders) {
            assertEquals(1, f.copies().size)
            assertEquals(f.copies().map { "doc:$it" }, target("a", uri).copies)
        }
    }

    /**
     * Two targets whose folders hold the same files (two tree URIs of one folder): each deletes only the copies on its own
     * list, never the other's, even with names alike; and a file left there by someone else is never touched.
     */
    @Test fun eachTargetRotatesOnlyItsOwn() = runTest {
        val s = opened("a", masterA)
        val shared = Folder()
        shared.files["seguridad-auto-20200101-000000.sgbak"] = byteArrayOf(1) // Not on any list.
        auto(s, "a", mapOf("content://uno" to shared, "content://dos" to shared))
        settings.updateVault("a") {
            it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE, keep = 3).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE, keep = 5)
        }
        repeat(7) { i ->
            clock += 60_000
            s.upsert(note("n$i"))
            settle()
        }
        val uno = target("a", "content://uno").copies
        val dos = target("a", "content://dos").copies
        assertEquals(3, uno.size)
        assertEquals(5, dos.size)
        assertTrue(uno.none { it in dos })
        // In the folder: the 3 of the one, the 5 of the other, and the foreign file.
        assertEquals((uno + dos).map { it.removePrefix("doc:") }.toSet() + "seguridad-auto-20200101-000000.sgbak", shared.files.keys.toSet())
    }

    /** A6 by target: each replaces the old copies on its own lists, whatever its calendar, at the first unlock. */
    @Test fun a6PerTarget() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val two = Folder()
        val a = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two))
        settings.updateVault("a") {
            it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.DAILY)
        }
        // Copies under the old password: three in «uno» (by change), one in «dos» (its calendar, once a day) and two asked.
        repeat(3) { i ->
            clock += 60_000
            s.upsert(note("n$i"))
            settle()
        }
        a.request("content://dos")
        settle()
        assertEquals(3, one.copies().size)
        assertEquals(1, two.copies().size)
        val old = settings.settings.value.vault("a").listedCopies
        // The password changes (the vault locks): the request is saved for each target, with its own copies.
        s.lock()
        clock += 60_000
        assertEquals(AUTO_BACKUP_REPLACE_WAITS, a.replaceOldCopies(old).error)
        assertTrue(target("a", "content://uno").replacePending)
        assertTrue(target("a", "content://dos").replacePending)
        // The next unlock does both, «dos» also though its calendar is not due (it copied today).
        s.unlock(masterA.toCharArray())
        runCurrent()
        assertEquals(1, one.copies().size)
        assertEquals(1, two.copies().size)
        assertTrue(old.none { id -> id.removePrefix("doc:") in one.files || id.removePrefix("doc:") in two.files })
        assertFalse(target("a", "content://uno").replacePending)
        assertFalse(target("a", "content://dos").replacePending)
        // Told once, as one outcome for both, with the text of several folders.
        val told = a.replaceOutcome.value!!
        assertTrue(told.replaced)
        assertNull(told.error)
        assertTrue(told.text!!.startsWith("Se hizo una copia nueva en cada carpeta"))
    }

    /** A settings.json of 1.4.3 (and the objects the builds of tasks 2 to 7 wrote) give one ON_CHANGE target; nothing is lost. */
    @Test fun oldSettingsGiveOneOnChangeTarget() = runTest {
        val folder = "content://com.android.externalstorage.documents/tree/primary%3ACopias"
        val before = "content://com.android.externalstorage.documents/tree/primary%3AAntes"
        File(tmp.root, "settings.json").writeText(
            """{"lockAfter":"MIN_1","kdf":"HIGH","autoBackupUri":"$folder","autoBackupKeep":10,
               "lastAutoBackupError":"No se pudo hacer la copia automática.","lastAutoBackupAt":1700000000000,
               "autoBackupCopies":["c1","c2"],"autoBackupCopiesFolder":"$folder","autoBackupReplacePending":true,
               "autoBackupReplaceTargets":["c1","i1"],"autoBackupReplaceTold":["x"],"importCopies":["i0"],"importCopiesFolder":"$before",
               "clockHighWaterMs":1800000000000,
               "perVault":{"otra":{"autoBackupKeep":3,"autoBackupCopies":["d1"],"autoBackupCopiesFolder":"$before","autoBackupOffForNewVault":true}}}""",
        )
        val big = SettingsStore(File(tmp.root, "settings.json"), Dispatchers.Unconfined, heapKiB = { 1L shl 30 })
        big.load()
        val v = big.settings.value.vault(PRIMARY_VAULT_ID)
        assertEquals(
            listOf(
                BackupTargetSettings(
                    folder, 10, BackupSchedule.ON_CHANGE, 1700000000000L, "No se pudo hacer la copia automática.", listOf("c1", "c2"),
                    replacePending = true, replaceTargets = listOf("c1", "i1"), replaceTold = listOf("x"),
                ),
            ),
            v.targets,
        )
        // The import copies of another folder are kept for it, as 1.4.3 kept them.
        assertEquals(listOf(before), v.pastTargets.map { it.uri })
        assertEquals(listOf("i0"), v.pastTargets.single().importCopies)
        assertEquals(1800000000000L, v.clockHighWaterMs)
        assertEquals(app.seguridad.settings.KdfProfile.HIGH, v.kdf)
        // A vault of the builds before task 8, copies off with its list kept: no target, the list kept for that folder.
        val other = big.settings.value.vault("otra")
        assertEquals(emptyList<BackupTargetSettings>(), other.targets)
        assertTrue(other.autoBackupOffForNewVault)
        assertEquals(listOf("d1"), other.pastTargets.single { it.uri == before }.copies)
        // The same folder chosen again goes on rotating that list.
        assertEquals(listOf("d1"), other.withTargetAdded(before, BackupSchedule.WEEKLY).targets.single().copies)
        // Written once in the new shape, read again the same; the old names are gone.
        big.update { it.copy(lockAfter = app.seguridad.settings.LockAfter.MIN_5) }
        val text = File(tmp.root, "settings.json").readText()
        assertFalse("autoBackupUri" in text || "autoBackupCopiesFolder" in text)
        val again = SettingsStore(File(tmp.root, "settings.json"), Dispatchers.Unconfined, heapKiB = { 1L shl 30 }).apply { load() }
        assertEquals(v, again.settings.value.vault(PRIMARY_VAULT_ID))
        assertEquals(other, again.settings.value.vault("otra"))
        // The conversion itself, with a request of 1.2.x (no targets) and the copies off.
        assertNull(LegacyVaultSettings(autoBackupUri = folder, autoBackupReplacePending = true).converted().targets.single().replaceTargets)
        assertEquals(VaultSettings(), LegacyVaultSettings().converted())
    }

    /**
     * Each vault's copies go only to its own targets: the target of vault A never gets B's copy, also with B's copies
     * running at the same time; a lock in the middle of A's copies writes nothing more of A, and says nothing after it.
     */
    @Test fun noCopyOfAnotherVault() = runTest {
        val a = opened("a", masterA)
        val b = opened("b", masterB)
        val folderA = Folder()
        val folderA2 = Folder()
        val folderB = Folder()
        // One opener for every folder: only each vault's own targets say where its copies go, as in AppContainer.
        val all = mapOf("content://a" to folderA, "content://a2" to folderA2, "content://b" to folderB)
        val autoA = auto(a, "a", all)
        val autoB = auto(b, "b", all)
        settings.updateVault("a") {
            it.withTargetAdded("content://a", BackupSchedule.DAILY).withTargetAdded("content://a2", BackupSchedule.DAILY)
        }
        settings.updateVault("b") { it.withTargetAdded("content://b", BackupSchedule.ON_CHANGE) }
        a.upsert(note("de-A"))
        b.upsert(note("de-B"))
        settle()
        // B's change copies B, into B's folder only; A's targets have a calendar and wait for runDue.
        assertEquals(1, folderB.copies().size)
        assertTrue(folderA.files.isEmpty() && folderA2.files.isEmpty())
        assertEquals(setOf("Nota de-B"), titlesIn(folderB.files.getValue(folderB.copies().single()), masterB))
        // A's calendar, while B copies again.
        b.upsert(note("otra-de-B"))
        autoA.runDue(clock)
        settle()
        assertEquals(setOf("Nota de-A"), titlesIn(folderA.files.getValue(folderA.copies().single()), masterA))
        assertEquals(setOf("Nota de-A"), titlesIn(folderA2.files.getValue(folderA2.copies().single()), masterA))
        assertEquals(2, folderB.copies().size)
        assertTrue(folderB.copies().all { titlesIn(folderB.files.getValue(it), masterB).all { t -> t.endsWith("de-B") } })
        assertEquals(scheduledCopiesText(2), autoA.scheduledNotice.value)

        // The next day, A locks (a switch to B locks it) while its first copy is being written: that copy, of A, ends in
        // A's own folder (its snapshot was taken before the lock), but nothing else of A is written, nothing lands in B's
        // folder, and nothing is said after the lock.
        clock = at(14)
        a.upsert(note("dos-de-A")) // D-3: a copy by the calendar needs a change.
        settle()
        val inA = folderA.files.keys.toSet()
        val inA2 = folderA2.files.keys.toSet()
        val inB = folderB.files.keys.toSet()
        folderA.onWrite = { a.lock() }
        autoA.runDue(clock)
        runCurrent()
        assertEquals(1, (folderA.files.keys - inA).size)
        assertTrue((folderA.files.keys - inA).all { titlesIn(folderA.files.getValue(it), masterA).all { t -> t.endsWith("de-A") } })
        assertEquals(inA2, folderA2.files.keys.toSet())
        assertEquals(inB, folderB.files.keys.toSet())
        assertNull(autoA.scheduledNotice.value)
        assertEquals(at(13), target("a", "content://a2").lastAt)
        // Unlocked again: the target that waited gets its copy, of A.
        a.unlock(masterA.toCharArray())
        runCurrent()
        assertEquals(2, folderA.copies().size)
        assertEquals(2, folderA2.copies().size)
        assertEquals(inB, folderB.files.keys.toSet())
        assertTrue(folderA.copies().all { titlesIn(folderA.files.getValue(it), masterA).all { t -> t.endsWith("de-A") } })
        autoB.runDue(clock) // B has nothing due: «con cada cambio», and nothing missed.
        runCurrent()
        assertEquals(inB, folderB.files.keys.toSet())
    }

    /** A target with a calendar copies only from [AutoBackup.runDue] and only when due; never twice with the clock set back. */
    @Test fun calendarTargetsCopyOnlyWhenDue() = runTest {
        val s = opened("a", masterA)
        val f = Folder()
        val a = auto(s, "a", mapOf("content://a" to f))
        settings.updateVault("a") { it.withTargetAdded("content://a", BackupSchedule.WEEKLY) }
        s.upsert(note("1"))
        settle()
        assertTrue("A change does not copy to a target with a calendar", f.files.isEmpty())
        a.runDue(clock)
        assertEquals(1, f.copies().size)
        a.scheduledNotice.value?.let { assertTrue(a.takeScheduled(it)) }
        // The same day, later in the week, and with the clock set back: nothing.
        for (t in listOf(at(13, 18), at(19, 23, 59), at(12), at(10))) {
            clock = t
            a.runDue(t)
            assertEquals(1, f.copies().size)
        }
        assertNull(a.scheduledNotice.value)
        // A week after, with a change (D-3): one, and a second call that day makes none.
        clock = at(20, 9)
        s.upsert(note("semana"))
        settle()
        a.runDue(clock)
        a.runDue(clock + 1_000)
        assertEquals(2, f.copies().size)
        // Locked: it waits, and is made at the unlock (which runs runDue).
        clock = at(27, 9)
        s.upsert(note("otra-semana"))
        settle()
        s.lock()
        a.runDue(clock)
        runCurrent()
        assertEquals(2, f.copies().size)
        s.unlock(masterA.toCharArray())
        runCurrent()
        assertEquals(3, f.copies().size)
        // Changing the calendar keeps the target and its copies.
        settings.updateVault("a") { it.withTarget("content://a") { t -> t.copy(schedule = BackupSchedule.ON_CHANGE) } }
        clock += 60_000
        s.upsert(note("2"))
        settle()
        assertEquals(4, f.copies().size)
        assertEquals(4, target("a", "content://a").copies.size)
    }

    // ---- Round 1 of fixes (review of task 8) ----

    /** Files in [f] with a copy's name, as a phone of 1.4.3 left them: their ids are "doc:<name>". */
    private fun oldCopies(f: Folder, n: Int): List<String> = (1..n).map { i ->
        val name = "seguridad-auto-202001%02d-000000.sgbak".format(i)
        f.files[name] = byteArrayOf(i.toByte())
        "doc:$name"
    }

    /**
     * Review I-1: a folder chosen again keeps its «Conservar las N últimas» (and its calendar): its first copy never deletes
     * copies the user wanted to keep. Removed and added again in 2.0, and from 1.4.3 with the copies off.
     */
    @Test fun aFolderChosenAgainKeepsItsNumberOfCopies() = runTest {
        val s = opened("a", masterA)
        val f = Folder()
        val a = auto(s, "a", mapOf("content://f" to f))
        settings.updateVault("a") { it.withTargetAdded("content://f", BackupSchedule.WEEKLY, keep = 10) }
        settings.updateVault("a") { it.withTarget("content://f") { t -> t.copy(schedule = BackupSchedule.ON_CHANGE) } }
        repeat(10) { i ->
            clock += 60_000
            s.upsert(note("n$i"))
            settle()
        }
        assertEquals(10, f.copies().size)
        settings.updateVault("a") { it.withTargetRemoved("content://f") }
        // As Ajustes adds it: «con cada cambio» and the default number; what the folder had comes back.
        settings.updateVault("a") { it.withTargetAdded("content://f", BackupSchedule.ON_CHANGE) }
        assertEquals(10, target("a", "content://f").keep)
        clock += 60_000
        a.request("content://f")
        settle()
        assertEquals(10, f.copies().size)
        assertEquals(10, target("a", "content://f").copies.size)

        // From 1.4.3 with the copies off and «Conservar las 10»: chosen again, the 10 listed stay (9 and the new one).
        val g = Folder()
        val ids = oldCopies(g, 10)
        File(tmp.root, "settings.json").writeText(
            """{"perVault":{"b":{"autoBackupKeep":10,"autoBackupCopies":[${ids.joinToString(",") { "\"$it\"" }}],""" +
                """"autoBackupCopiesFolder":"content://g"}}}""",
        )
        settings.load()
        val b = opened("b", masterB)
        val autoB = auto(b, "b", mapOf("content://g" to g))
        settings.updateVault("b") { it.withTargetAdded("content://g", BackupSchedule.ON_CHANGE) }
        assertEquals(10, target("b", "content://g").keep)
        autoB.request("content://g")
        settle()
        assertEquals(10, g.files.size)
        // A folder changed to one that had its own number keeps the larger.
        val v = VaultSettings().withTargetAdded("content://x", BackupSchedule.DAILY, keep = 3).withTargetAdded("content://y", BackupSchedule.DAILY, keep = 10)
            .withTarget("content://y") { it.copy(copies = listOf("y1")) }.withTargetRemoved("content://y")
        assertEquals(10, v.withTargetFolderChanged("content://x", "content://y").targets.single().keep)
    }

    private suspend fun TestScope.a6Asked(s: VaultStore, a: AutoBackup) {
        val old = settings.settings.value.vault("a").listedCopies
        s.lock()
        runCurrent()
        assertEquals(AUTO_BACKUP_REPLACE_WAITS, a.replaceOldCopies(old).error)
    }

    /** Review I-2: with two folders that fail differently, both failures are told, in one outcome, each once in all. */
    @Test fun a6FailuresAreToldOnceInAll() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val two = Folder()
        val a = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two))
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        a6Asked(s, a)
        one.failCreate = java.io.IOException("lleno")
        two.failCreate = SecurityException("sin permiso")
        s.unlock(masterA.toCharArray())
        runCurrent()
        val told = a.replaceOutcome.value!!
        assertFalse(told.replaced)
        assertEquals(listOf(AUTO_BACKUP_WRITE_FAILED, AUTO_BACKUP_NO_PERMISSION), told.error!!.lines())
        assertEquals(listOf(AUTO_BACKUP_WRITE_FAILED), target("a", "content://uno").replaceTold)
        assertEquals(listOf(AUTO_BACKUP_NO_PERMISSION), target("a", "content://dos").replaceTold)
        a.replaceOutcomeShown(told)
        // The same failures at the next unlock: nothing told again.
        s.lock()
        runCurrent()
        s.unlock(masterA.toCharArray())
        runCurrent()
        assertNull(a.replaceOutcome.value)
        // «uno» now fails as «dos» did: already told for this request, so not told again either.
        one.failCreate = SecurityException("sin permiso")
        s.lock()
        runCurrent()
        s.unlock(masterA.toCharArray())
        runCurrent()
        assertNull(a.replaceOutcome.value)
        // Both work: the success, once.
        one.failCreate = null
        two.failCreate = null
        s.lock()
        runCurrent()
        s.unlock(masterA.toCharArray())
        runCurrent()
        assertTrue(a.replaceOutcome.value!!.replaced)
    }

    /** Review I-2: two folders that fail the same way: the failure is told once, not once per folder. */
    @Test fun a6SameFailureInTwoFoldersIsToldOnce() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val two = Folder()
        val a = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two))
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        a6Asked(s, a)
        one.failCreate = java.io.IOException("lleno")
        two.failCreate = java.io.IOException("lleno")
        s.unlock(masterA.toCharArray())
        runCurrent()
        val told = a.replaceOutcome.value!!
        assertEquals(AUTO_BACKUP_WRITE_FAILED, told.error)
        a.replaceOutcomeShown(told)
        s.lock()
        runCurrent()
        s.unlock(masterA.toCharArray())
        runCurrent()
        assertNull(a.replaceOutcome.value)
    }

    /**
     * Review I-3: an «Importar copia» while the first of two folders is written, during A6: the second folder is read again
     * and its request is gone, so nothing says the old copies were deleted (they are still there), at the unlock and when
     * asked with the vault open.
     */
    @Test fun anImportDuringA6NeverSaysTheOldCopiesWereDeleted() = runTest {
        val s = opened("a", masterA)
        val imported = store("i", beforeReplace = { settings.forgetAutoBackupCopiesForImport("a") })
        val one = Folder()
        val two = Folder()
        val a = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two))
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        val oldInTwo = two.copies().toSet()
        val copy = one.files.getValue(one.copies().single())
        // The import runs on a store of its own that shares the settings, as the import of the app forgets the lists.
        a6Asked(s, a)
        one.onWrite = { kotlinx.coroutines.runBlocking { imported.load(); imported.importReplace(ByteArrayInputStream(copy), masterA.toCharArray()) } }
        s.unlock(masterA.toCharArray())
        runCurrent()
        assertTrue(oldInTwo.all { it in two.files })
        assertTrue(a.replaceOutcome.value?.replaced != true)
        assertFalse(target("a", "content://dos").replacePending)

        // Asked again with the vault open, and an import (here, a new vault: the generation changes) during the first copy.
        a.replaceOutcome.value?.let(a::replaceOutcomeShown)
        clock += 60_000
        s.upsert(note("2"))
        settle()
        val listed = settings.settings.value.vault("a").listedCopies
        val inTwo = two.copies().toSet()
        one.onWrite = { kotlinx.coroutines.runBlocking { settings.forgetAutoBackupCopiesForImport("a"); s.destroy(); s.create(masterA.toCharArray()) } }
        val r = a.replaceOldCopies(listed)
        assertTrue("never «done» after the vault changed", r.error != null)
        assertTrue(inTwo.all { it in two.files })
    }

    /** Review M-8 (a): A6 in one folder shared by two targets: each deletes only its own, never another's nor a stranger's. */
    @Test fun a6InASharedFolderDeletesOnlyEachOnesOwn() = runTest {
        val s = opened("a", masterA)
        val shared = Folder()
        val stranger = "seguridad-auto-20200101-000000.sgbak"
        shared.files[stranger] = byteArrayOf(1)
        val a = auto(s, "a", mapOf("content://uno" to shared, "content://dos" to shared))
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.DAILY) }
        repeat(3) { i ->
            clock += 60_000
            s.upsert(note("n$i"))
            settle()
        }
        a.request("content://dos")
        settle()
        val uno = target("a", "content://uno").copies
        val dos = target("a", "content://dos").copies
        assertEquals(3, uno.size)
        assertEquals(1, dos.size)
        // «dos» is asked to delete everything in the folder, the stranger and «uno»'s too: it deletes only its own.
        settings.updateVault("a") { it.withTarget("content://dos") { t -> t.copy(replacePending = true, replaceTargets = uno + dos + "doc:$stranger") } }
        clock += 60_000
        s.lock()
        runCurrent()
        s.unlock(masterA.toCharArray())
        runCurrent()
        assertTrue(stranger in shared.files)
        assertTrue(uno.all { it.removePrefix("doc:") in shared.files })
        assertTrue(dos.none { it.removePrefix("doc:") in shared.files })
        assertFalse(target("a", "content://dos").replacePending)
    }

    /** Review M-8 (b): after «Cambiar de carpeta» or «Quitar», the folder left is never touched, by the rotation nor by A6. */
    @Test fun aFolderLeftIsNeverTouched() = runTest {
        val s = opened("a", masterA)
        val x = Folder()
        val y = Folder()
        val a = auto(s, "a", mapOf("content://x" to x, "content://y" to y))
        settings.updateVault("a") { it.withTargetAdded("content://x", BackupSchedule.ON_CHANGE, keep = 3) }
        repeat(3) { i ->
            clock += 60_000
            s.upsert(note("n$i"))
            settle()
        }
        val inX = x.files.toMap()
        settings.updateVault("a") { it.withTargetFolderChanged("content://x", "content://y") }
        repeat(5) { i ->
            clock += 60_000
            s.upsert(note("m$i"))
            settle()
        }
        a6Asked(s, a)
        s.unlock(masterA.toCharArray())
        runCurrent()
        assertEquals(inX.keys, x.files.keys)
        assertEquals(1, y.copies().size)
        // Removed with copies listed: none is deleted, and its list is kept for the same folder chosen again.
        settings.updateVault("a") { it.withTargetRemoved("content://y") }
        val inY = y.files.keys.toSet()
        repeat(4) { i ->
            clock += 60_000
            s.upsert(note("k$i"))
            settle()
        }
        assertEquals(inY, y.files.keys)
        assertEquals(1, settings.settings.value.vault("a").pastTargets.single { it.uri == "content://y" }.copies.size)
    }

    /** Review M-1: the calendar's notice is never shown after a lock, also one too quick for the collector to see. */
    @Test fun theCalendarNoticeNeverOutlivesALock() = runTest {
        val s = opened("a", masterA)
        val f = Folder()
        val a = auto(s, "a", mapOf("content://f" to f))
        settings.updateVault("a") { it.withTargetAdded("content://f", BackupSchedule.DAILY) }
        a.runDue(clock)
        val text = a.scheduledNotice.value!!
        s.lock()
        s.unlock(masterA.toCharArray()) // No yield: the collector never sees the lock.
        assertFalse(a.takeScheduled(text))
        assertNull(a.scheduledNotice.value)
        // A lock during the copy: nothing posted.
        clock = at(14)
        f.onWrite = { s.lock() }
        a.runDue(clock)
        runCurrent()
        assertNull(a.scheduledNotice.value)
    }

    /** Review M-3: a folder that fails is not tried again each time the app comes back, only later or at the unlock. */
    @Test fun aFailingFolderIsNotRetriedAtEveryOpening() = runTest {
        val s = opened("a", masterA)
        val f = Folder()
        val a = auto(s, "a", mapOf("content://f" to f))
        settings.updateVault("a") { it.withTargetAdded("content://f", BackupSchedule.DAILY) }
        f.failCreate = java.io.IOException("lleno")
        a.runDue(clock)
        assertEquals(1, f.tries)
        a.runDue(clock + 60_000)
        a.runDue(clock + 4 * 60_000)
        assertEquals(1, f.tries)
        a.runDue(clock + RETRY_AFTER_FAILURE_MS + 60_000)
        assertEquals(2, f.tries)
        s.lock()
        runCurrent()
        s.unlock(masterA.toCharArray())
        runCurrent()
        assertEquals(3, f.tries)
        assertEquals(AUTO_BACKUP_WRITE_FAILED, target("a", "content://f").lastError)
    }

    /** Review M-4: a change copied when the app was opened is not copied again by the debounce that follows. */
    @Test fun aChangeIsCopiedOnce() = runTest {
        val s = opened("a", masterA)
        val f = Folder()
        val a = auto(s, "a", mapOf("content://f" to f))
        settings.updateVault("a") { it.withTargetAdded("content://f", BackupSchedule.ON_CHANGE) }
        s.upsert(note("1"))
        a.runDue(clock) // The app comes back before the debounce: the change is missed, and copied now.
        assertEquals(1, f.copies().size)
        settle()
        assertEquals(1, f.copies().size)
        clock += 60_000
        s.upsert(note("2"))
        settle()
        assertEquals(2, f.copies().size)
    }

    /** Review M-5: the dialog of A6 reads the folders that still have the request, not a later failure of another. */
    @Test fun theA6DialogReadsOnlyTheFoldersWithTheRequest() {
        val v = VaultSettings(
            targets = listOf(
                BackupTargetSettings("content://uno", 5, BackupSchedule.ON_CHANGE, lastAt = 9L, lastError = AUTO_BACKUP_WRITE_FAILED),
                BackupTargetSettings("content://dos", 5, BackupSchedule.ON_CHANGE, lastAt = 7L, replacePending = true, replaceTold = emptyList()),
            ),
        )
        assertNull(v.firstBackupError)
        assertEquals(7L, v.oldestBackupAt)
        assertFalse(v.replaceToldAny)
        val done = v.copy(targets = v.targets.map { it.copy(replacePending = false) })
        assertEquals(AUTO_BACKUP_WRITE_FAILED, done.firstBackupError)
    }

    /** Review M-8 (g): a vault's settings of 1.4.3 with a value of the wrong type lose nothing else. */
    @Test fun aBadOldVaultLosesNothingElse() = runTest {
        File(tmp.root, "settings.json").writeText(
            """{"lockAfter":"MIN_1","perVault":{"mala":{"autoBackupUri":"content://m","autoBackupCopies":"x"},""" +
                """"buena":{"targets":[{"uri":"content://b","keep":10,"schedule":"WEEKLY","copies":["b1"]}]},""" +
                """"vieja":{"autoBackupUri":"content://v","autoBackupKeep":3}}}""",
        )
        settings.load()
        val all = settings.settings.value
        assertEquals(app.seguridad.settings.LockAfter.MIN_1, all.lockAfter)
        assertEquals(listOf(BackupTargetSettings("content://b", 10, BackupSchedule.WEEKLY, copies = listOf("b1"))), all.vault("buena").targets)
        assertEquals(listOf(BackupTargetSettings("content://v", 3, BackupSchedule.ON_CHANGE)), all.vault("vieja").targets)
        assertEquals(emptyList<BackupTargetSettings>(), all.vault("mala").targets)
    }

    /**
     * Re-review 1, I-3 (a): a change copies «uno» (con cada cambio), which replaces its old copies, while «dos» (daily, its
     * request still waiting) does not try: nothing says the old copies were deleted «en cada carpeta» until «dos» did too.
     */
    @Test fun noSuccessWhileAFolderThatDidNotTryStillHasTheRequest() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val two = Folder()
        val a = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two))
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.DAILY) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        a.request("content://dos")
        settle()
        val oldInTwo = two.copies().toSet()
        a6Asked(s, a)
        one.failCreate = java.io.IOException("lleno")
        two.failCreate = SecurityException("sin permiso")
        s.unlock(masterA.toCharArray())
        runCurrent()
        a.replaceOutcomeShown(a.replaceOutcome.value!!)
        // «uno» works again and a change is saved: «uno» replaces, «dos» (daily) does not try.
        one.failCreate = null
        clock += 60_000
        s.upsert(note("2"))
        settle()
        assertFalse(target("a", "content://uno").replacePending)
        assertTrue(target("a", "content://dos").replacePending)
        // Round 4: what is told is what happened, never «en cada carpeta» while «dos» still has its old copies.
        val partial = a.replaceOutcome.value!!
        assertFalse(partial.replaced)
        assertEquals(a6PartialText(1, 2), partial.text)
        a.replaceOutcomeShown(partial)
        assertTrue(oldInTwo.all { it in two.files })
        // «dos» works at the next unlock: now the success, once, with every folder done.
        two.failCreate = null
        s.lock()
        runCurrent()
        s.unlock(masterA.toCharArray())
        runCurrent()
        assertTrue(a.replaceOutcome.value!!.replaced)
        assertTrue(oldInTwo.none { it in two.files })
    }

    /** Re-review 1, I-3 (b): a lock after the first of two folders replaced: no success until the second one has too. */
    @Test fun noSuccessWhenALockLeavesAFolderOut() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val two = Folder()
        val a = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two))
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        val oldInTwo = two.copies().toSet()
        a6Asked(s, a)
        one.onWrite = { s.lock() }
        s.unlock(masterA.toCharArray())
        runCurrent()
        assertFalse(target("a", "content://uno").replacePending)
        assertTrue(target("a", "content://dos").replacePending)
        val partial = a.replaceOutcome.value!!
        assertFalse(partial.replaced)
        assertEquals(a6PartialText(1, 2), partial.text)
        a.replaceOutcomeShown(partial)
        assertTrue(oldInTwo.all { it in two.files })
        s.unlock(masterA.toCharArray())
        runCurrent()
        assertTrue(a.replaceOutcome.value!!.replaced)
        assertTrue(oldInTwo.none { it in two.files })
    }

    // ---- Round 3 of fixes (re-review 2 of task 8; ruling «T8 ronda 3»; owner's decision D-3) ----

    private val stranger = "seguridad-auto-20200101-000000.sgbak"

    private suspend fun TestScope.cycle(s: VaultStore) {
        s.lock()
        runCurrent()
        s.unlock(masterA.toCharArray())
        runCurrent()
    }

    /**
     * Round 3, option A: a copy left unlisted in «uno», which replaces in the first pass while «dos» fails: the failure
     * carries uno's count, and the success of the later pass (only «dos») still counts it, «al borrar las copias anteriores».
     */
    @Test fun theSuccessCountsTheUnlistedCopiesOfEveryPass() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val two = Folder()
        one.files[stranger] = byteArrayOf(1)
        val a = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two))
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        a6Asked(s, a)
        two.failCreate = java.io.IOException("lleno")
        s.unlock(masterA.toCharArray())
        runCurrent()
        assertEquals(1, target("a", "content://uno").replaceDone!!.unlisted)
        val failed = a.replaceOutcome.value!!
        assertEquals(AUTO_BACKUP_WRITE_FAILED, failed.error)
        assertFalse(failed.replaced)
        assertEquals(1, failed.unlistedLeft)
        // Round 4 (m-3): the failure, and then that one folder of two did replace, with its count: no contradiction.
        assertEquals(AUTO_BACKUP_WRITE_FAILED + "\n" + a6PartialText(1, 2) + " " + a6UnlistedInDoneText(1, 1), failed.text)
        a.replaceOutcomeShown(failed)
        two.failCreate = null
        clock += 60_000
        s.upsert(note("2"))
        settle()
        val done = a.replaceOutcome.value!!
        assertTrue(done.replaced)
        assertEquals(1, done.unlistedLeft)
        assertEquals(AUTO_BACKUP_REPLACED_SEVERAL + " " + autoBackupUnlistedText(1, severalFolders = true), done.text)
        assertTrue(stranger in one.files)
    }

    /** Round 3: «Borrar…» asked with the vault open and cut by a lock after «uno»: the success at the unlock still counts uno's. */
    @Test fun aReplacementCutByALockKeepsTheFirstFoldersCount() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val two = Folder()
        one.files[stranger] = byteArrayOf(1)
        val a = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two))
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        val old = settings.settings.value.vault("a").listedCopies
        one.onWrite = { s.lock() }
        assertEquals(AUTO_BACKUP_REPLACE_WAITS, a.replaceOldCopies(old).error)
        assertEquals(1, target("a", "content://uno").replaceDone!!.unlisted)
        assertTrue(target("a", "content://dos").replacePending)
        s.unlock(masterA.toCharArray())
        runCurrent()
        val done = a.replaceOutcome.value!!
        assertTrue(done.replaced)
        assertEquals(1, done.unlistedLeft)
    }

    /**
     * Round 3: a folder whose listing fails never replaces, so its count is never taken as 0: it stays without a result and
     * its request stays. Round 4: a folder added after the request is not in it, so the text says in how many folders the
     * copies of before were deleted (2 of 3) and that in the other one some may be left.
     */
    @Test fun aFailedListingIsNeverAZeroCount() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val two = Folder()
        val three = Folder()
        val a = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two, "content://tres" to three))
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        a6Asked(s, a)
        two.resetLists()
        two.failListFrom = 0 // The name of the copy is found; the listing of the rotation fails.
        s.unlock(masterA.toCharArray())
        advanceTimeBy(4_001) // 3.3 bis: asked for three times, 2 s apart.
        runCurrent()
        assertNull(target("a", "content://dos").replaceDone)
        assertTrue(target("a", "content://dos").replacePending)
        assertFalse(a.replaceOutcome.value!!.replaced)
        a.replaceOutcomeShown(a.replaceOutcome.value!!)
        // A third folder added now has no request and no count; «dos» lists again and replaces: the success says the third
        // folder was not looked at.
        settings.updateVault("a") { it.withTargetAdded("content://tres", BackupSchedule.DAILY) }
        two.failListFrom = null
        cycle(s)
        // Round 4: the third folder is not in the request: 2 of 3 replaced, and the text says the other did not.
        val done = a.replaceOutcome.value!!
        assertFalse(done.replaced)
        assertEquals(a6PartialText(2, 3), done.text)
    }

    /** Round 3, N-4: an import right after «uno» replaced (its request gone from «dos»): no success, decided in the lock. */
    @Test fun anImportRightAfterAReplacementMakesNoSuccess() = runTest {
        val s = store("a", beforeReplace = { settings.forgetAutoBackupCopiesForImport("a") }).apply {
            load()
            create(masterA.toCharArray())
        }
        val one = Folder()
        val two = Folder()
        var importNow = false
        var copy = ByteArray(0)
        val a = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two), afterResult = { r ->
            if (importNow && r.replaced) {
                importNow = false
                s.importReplace(ByteArrayInputStream(copy), masterA.toCharArray())
            }
        })
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.DAILY) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        a.request("content://dos")
        settle()
        copy = one.files.getValue(one.copies().single())
        val oldInTwo = two.copies().toSet()
        a6Asked(s, a)
        one.failCreate = java.io.IOException("lleno")
        two.failCreate = java.io.IOException("lleno")
        s.unlock(masterA.toCharArray())
        runCurrent()
        a.replaceOutcomeShown(a.replaceOutcome.value!!)
        // «uno» works and a change is saved: «uno» replaces, and an import comes right after (it drops «dos»'s request).
        one.failCreate = null
        importNow = true
        clock += 60_000
        s.upsert(note("2"))
        settle()
        assertFalse(target("a", "content://dos").replacePending)
        assertNull("the import replaced the vault: no «se borraron … en cada carpeta»", a.replaceOutcome.value)
        assertTrue(oldInTwo.all { it in two.files })
    }

    /** Round 3, O-5: a folder removed and added again during A6 brings its request back, also after the others closed theirs. */
    @Test fun aFolderAddedAgainBringsItsRequestBack() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val two = Folder()
        val a = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two))
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        val oldInTwo = two.copies().toSet()
        a6Asked(s, a)
        two.failCreate = java.io.IOException("lleno")
        s.unlock(masterA.toCharArray())
        runCurrent()
        a.replaceOutcomeShown(a.replaceOutcome.value!!)
        assertTrue(settings.removeTarget("a", "content://dos")) // «… no se borraron: siguen en su carpeta».
        assertTrue(settings.settings.value.vault("a").pastTargets.single().replacePending)
        assertFalse(settings.settings.value.vault("a").targets.any { it.replacePending })
        // Added again: its request is back, so nothing says «se borraron» until its old copies are gone.
        settings.updateVault("a") { it.withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        assertTrue(target("a", "content://dos").replacePending)
        two.failCreate = null
        cycle(s)
        assertTrue(oldInTwo.none { it in two.files })
        assertTrue(a.replaceOutcome.value!!.replaced)
    }

    /** D-3: a copy by the calendar is skipped while the vault has not changed; a skip writes, rotates and dates nothing. */
    @Test fun aCalendarCopyIsSkippedWhileNothingChanged() = runTest {
        val s = opened("a", masterA)
        val f = Folder()
        val a = auto(s, "a", mapOf("content://f" to f))
        settings.updateVault("a") { it.withTargetAdded("content://f", BackupSchedule.DAILY) }
        a.runDue(clock)
        assertEquals(1, f.copies().size)
        a.scheduledNotice.value?.let { a.takeScheduled(it) }
        val before = target("a", "content://f")
        val files = f.files.keys.toSet()
        // The next days, nothing changed (only bookkeeping: an unlock, «Recientes», a check of a copy): no copy.
        clock = at(14)
        cycle(s)
        s.markUsed(s.data().entries.firstOrNull()?.id ?: "x")
        a.runDue(clock)
        clock = at(16)
        a.runDue(clock)
        assertEquals(files, f.files.keys.toSet())
        assertEquals(before.lastAt, target("a", "content://f").lastAt)
        assertEquals(before.copies, target("a", "content://f").copies)
        assertNull(a.scheduledNotice.value)
        // A change: the next opening (still due) copies.
        s.upsert(note("1"))
        settle()
        a.runDue(clock)
        assertEquals(2, f.copies().size)
    }

    /**
     * D-3: never skipped, with the vault unchanged: an A6 request, the first copy to a target, a copy asked by hand, and a
     * change for one «con cada cambio».
     */
    @Test fun whatIsNeverSkipped() = runTest {
        val s = opened("a", masterA)
        val f = Folder()
        val g = Folder()
        val h = Folder()
        val a = auto(s, "a", mapOf("content://f" to f, "content://g" to g, "content://h" to h))
        settings.updateVault("a") { it.withTargetAdded("content://f", BackupSchedule.DAILY) }
        a.runDue(clock)
        assertEquals(1, f.copies().size)
        // The first copy to a new target, with nothing changed.
        settings.updateVault("a") { it.withTargetAdded("content://g", BackupSchedule.WEEKLY) }
        a.runDue(clock + 1_000)
        assertEquals(1, g.copies().size)
        assertEquals(1, f.copies().size)
        // By hand.
        clock = at(14)
        a.request("content://f")
        settle()
        assertEquals(2, f.copies().size)
        // By hand while locked, on a day the calendar is due: it waits for the unlock, where it is made though nothing
        // changed (it may be the copy asked by hand).
        clock = at(15)
        s.lock()
        runCurrent()
        a.request("content://f")
        settle()
        s.unlock(masterA.toCharArray())
        runCurrent()
        assertEquals(3, f.copies().size)
        // A6 saved before a restart (nothing waits in memory), with nothing changed since, on a due day: made.
        clock = at(16)
        settings.updateVault("a") { v ->
            v.withTarget("content://f") { it.copy(replacePending = true, replaceTargets = it.copies) }
                .withTarget("content://g") { it.copy(replacePending = true, replaceTargets = it.copies) }
        }
        cycle(s)
        assertFalse(target("a", "content://f").replacePending)
        assertEquals(1, f.copies().size)
        // «Con cada cambio»: each change copies, as before.
        settings.updateVault("a") { it.withTargetAdded("content://h", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        clock += 60_000
        s.upsert(note("2"))
        settle()
        assertEquals(2, h.copies().size)
    }

    /** D-3: a copy that failed never marks the target as up to date: it is made at the next try. */
    @Test fun aFailedCopyDoesNotMarkTheTargetUpToDate() = runTest {
        val s = opened("a", masterA)
        val f = Folder()
        val a = auto(s, "a", mapOf("content://f" to f))
        settings.updateVault("a") { it.withTargetAdded("content://f", BackupSchedule.DAILY) }
        a.runDue(clock)
        val mark = target("a", "content://f").copiedMark
        clock = at(14)
        s.upsert(note("1"))
        settle()
        f.failCreate = java.io.IOException("lleno")
        a.runDue(clock)
        assertEquals(mark, target("a", "content://f").copiedMark)
        f.failCreate = null
        a.runDue(clock + RETRY_AFTER_FAILURE_MS + 1)
        assertEquals(2, f.copies().size)
    }

    /** D-3: a wrap again with a higher Argon2id cost at an unlock (A8) is a change, though it keeps the time of the file. */
    @Test fun aWrapWithAHigherCostIsAChange() = runTest {
        var cost = KdfParams(1024, 1, 1)
        val s = VaultStore(File(tmp.newFolder("a8"), "vault.bin"), Dispatchers.Unconfined, Dispatchers.Unconfined, now = { clock }, kdf = { cost }).apply {
            load()
            create(masterA.toCharArray())
        }
        val f = Folder()
        val a = auto(s, "a", mapOf("content://f" to f))
        settings.updateVault("a") { it.withTargetAdded("content://f", BackupSchedule.DAILY) }
        a.runDue(clock)
        val changedAt = s.lastChangeSavedAt()
        cost = KdfParams(2048, 1, 1)
        clock = at(14)
        cycle(s)
        assertEquals(changedAt, s.lastChangeSavedAt())
        a.runDue(clock)
        assertEquals(2, f.copies().size)
    }

    /** D-3: the mark is opaque, and moves with the time of the last change, the Argon2id cost and the vault's tag. */
    @Test fun theChangeMarkMovesWithEachPart() {
        val base = changeMarkOf(1_000L, VaultKdf(1024, 1, 1), "tag")
        assertEquals(64, base.length)
        assertFalse("tag" in base)
        assertEquals(base, changeMarkOf(1_000L, VaultKdf(1024, 1, 1), "tag"))
        assertTrue(base != changeMarkOf(1_001L, VaultKdf(1024, 1, 1), "tag"))
        assertTrue(base != changeMarkOf(1_000L, VaultKdf(2048, 1, 1), "tag"))
        assertTrue(base != changeMarkOf(1_000L, VaultKdf(1024, 2, 1), "tag"))
        assertTrue(base != changeMarkOf(1_000L, VaultKdf(1024, 1, 1), "otra"))
    }

    // ---- Round 4 (re-review 3; ruling «T8 ronda 4»): one stored result per target, one text function ----

    /**
     * Re-review 3, I-1, camino A: «uno» removed before the change of password (so not in the request) and added back while
     * «dos» still has it: when «dos» replaces, the text says 1 of 2 folders, never «en cada carpeta», and uno's old copies
     * are still there.
     */
    @Test fun aFolderRemovedBeforeTheChangeAndAddedBackIsNotSaidDeleted() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val two = Folder()
        val a = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two))
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        val oldInOne = one.copies().toSet()
        settings.removeTarget("a", "content://uno")
        a6Asked(s, a)
        two.failCreate = java.io.IOException("lleno")
        s.unlock(masterA.toCharArray())
        runCurrent()
        a.replaceOutcomeShown(a.replaceOutcome.value!!)
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE) }
        a.request("content://uno")
        settle()
        two.failCreate = null
        clock += 60_000
        s.upsert(note("2"))
        settle()
        val told = a.replaceOutcome.value!!
        assertFalse(told.replaced)
        assertEquals(a6PartialText(1, 2), told.text)
        assertFalse("cada carpeta" in told.text!!)
        assertTrue(oldInOne.all { it in one.files })
        assertEquals(1, settings.settings.value.vault("a").a6Summary.notReplaced)
    }

    /**
     * Re-review 3, I-1, camino B: «Borrar…» with the vault open; «uno» fails while the vault locks; «dos» saves the request
     * and replaces at the unlock: 1 of 2 folders, never «en cada carpeta»; uno's old copies are still there.
     */
    @Test fun aFailureThenALockInReplaceNowIsNotSaidDeleted() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val two = Folder()
        val a = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two))
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        val oldInOne = one.copies().toSet()
        val old = settings.settings.value.vault("a").listedCopies
        one.onWrite = {
            s.lock()
            throw java.io.IOException("lleno")
        }
        val answer = a.replaceOldCopies(old)
        assertEquals(AUTO_BACKUP_WRITE_FAILED, answer.error)
        assertNull(target("a", "content://uno").replaceDone)
        assertTrue(target("a", "content://dos").replacePending)
        s.unlock(masterA.toCharArray())
        runCurrent()
        val told = a.replaceOutcome.value!!
        assertFalse(told.replaced)
        assertEquals(a6PartialText(1, 2), told.text)
        assertTrue(oldInOne.all { it in one.files })
        // The dialog of the change of password reads the same: partial, from the same function.
        assertEquals(a6PartialText(1, 2), a6Text(emptyList(), settings.settings.value.vault("a").a6Summary))
    }

    /**
     * Re-review 3, I-2: «uno» fails with the same error again (told already) while «dos» replaces leaving 1 copy unlisted:
     * the change is told, with the count; and told once.
     */
    @Test fun aFolderThatKeepsFailingNeverHidesTheCountOfTheOthers() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val two = Folder()
        two.files[stranger] = byteArrayOf(1)
        val a = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two))
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        a6Asked(s, a)
        one.failCreate = java.io.IOException("lleno")
        two.failCreate = SecurityException("sin permiso")
        s.unlock(masterA.toCharArray())
        runCurrent()
        a.replaceOutcomeShown(a.replaceOutcome.value!!)
        two.failCreate = null
        cycle(s)
        val told = a.replaceOutcome.value!!
        assertNull(told.error)
        assertEquals(1, told.unlistedLeft)
        assertEquals(a6PartialText(1, 2) + " " + a6UnlistedInDoneText(1, 1), told.text)
        a.replaceOutcomeShown(told)
        cycle(s) // Nothing changed: nothing told again.
        assertNull(a.replaceOutcome.value)
        // Removing «uno», the last folder waiting, ends the request: the summary of the folders left is told.
        assertTrue(settings.removeTarget("a", "content://uno"))
        a.retell()
        runCurrent() // Round 5 (m-6): not waited for by the caller.
        val end = a.replaceOutcome.value!!
        assertTrue(end.replaced)
        assertEquals(AUTO_BACKUP_REPLACED + " " + autoBackupUnlistedText(1), end.text)
    }

    private enum class Fate { REPLACED, FAILED, ADDED_AFTER, READDED_WAITING, READDED_DONE, REMOVED_BEFORE, MOVED_TO_DONE, MOVED_TO_WAITING }

    /**
     * Round 4: every combination of 2 and 3 folders in each state, reached through the real transitions (adding, removing,
     * the results [attempt] and [waitForUnlock] give, recorded by [withAutoBackupResult]): «en cada carpeta» only when every
     * folder of now replaced for this request; the count shown is the sum saved for it; replaced and not replaced add up to
     * the folders; never «1 de 1»; nothing about the request when no folder replaced.
     */
    @Test fun everyCombinationOfFolders() {
        val request = "R"
        var checked = 0
        for (n in 2..3) {
            val all = Fate.entries
            fun combos(k: Int): List<List<Fate>> = if (k == 0) listOf(emptyList()) else combos(k - 1).flatMap { c -> all.map { c + it } }
            for (fates in combos(n)) {
                val uris = fates.indices.map { "content://c$it" }
                var v = VaultSettings()
                // Before the change: the folders there, each with one old copy listed.
                for ((i, f) in fates.withIndex()) {
                    if (f == Fate.ADDED_AFTER) continue
                    v = v.withTargetAdded(uris[i], BackupSchedule.ON_CHANGE)
                    v = v.withAutoBackupResult(AutoBackupResult(uris[i], 1L, null, copies = listOf("old$i")))
                }
                // A result of an earlier request, then removed before the change.
                for ((i, f) in fates.withIndex()) {
                    if (f != Fate.REMOVED_BEFORE) continue
                    v = v.withAutoBackupResult(AutoBackupResult(uris[i], null, AUTO_BACKUP_REPLACE_WAITS, replaceRequested = true, replaceTargets = listOf("old$i"), request = "R0"))
                    v = v.withAutoBackupResult(AutoBackupResult(uris[i], 2L, null, copies = listOf("new$i"), replaced = true, replaceTargets = emptyList(), request = "R0", deleted = 1, unlistedLeft = 5))
                    v = v.withTargetRemoved(uris[i])
                }
                // The request, asked while locked: each folder of now saves it.
                v = v.copy(a6 = A6State(request))
                for (t in v.targets) {
                    v = v.withAutoBackupResult(AutoBackupResult(t.uri, null, AUTO_BACKUP_REPLACE_WAITS, replaceRequested = true, replaceTargets = t.copies, request = request))
                }
                var expectedUnlisted = 0
                for ((i, f) in fates.withIndex()) {
                    val uri = uris[i]
                    val done = AutoBackupResult(uri, 3L, null, copies = listOf("n$i"), replaced = true, replaceTargets = emptyList(), request = request, deleted = 1, unlistedLeft = i + 1)
                    when (f) {
                        Fate.REPLACED -> {
                            v = v.withAutoBackupResult(done)
                            expectedUnlisted += i + 1
                        }
                        Fate.FAILED -> v = v.withAutoBackupResult(AutoBackupResult(uri, null, AUTO_BACKUP_WRITE_FAILED, request = request, toldKey = AUTO_BACKUP_WRITE_FAILED))
                        Fate.ADDED_AFTER -> v = v.withTargetAdded(uri, BackupSchedule.DAILY)
                        Fate.READDED_WAITING -> v = v.withTargetRemoved(uri).withTargetAdded(uri, BackupSchedule.ON_CHANGE)
                        Fate.READDED_DONE -> {
                            v = v.withAutoBackupResult(done).withTargetRemoved(uri).withTargetAdded(uri, BackupSchedule.ON_CHANGE)
                            expectedUnlisted += i + 1
                        }
                        Fate.REMOVED_BEFORE -> v = v.withTargetAdded(uri, BackupSchedule.ON_CHANGE)
                        // Round 5 (m-1): another folder (added after) is changed to this one, which had left with its
                        // result, or with its request waiting.
                        Fate.MOVED_TO_DONE -> {
                            v = v.withAutoBackupResult(done).withTargetRemoved(uri).withTargetAdded("content://tmp$i", BackupSchedule.DAILY)
                                .withTargetFolderChanged("content://tmp$i", uri)
                            expectedUnlisted += i + 1
                        }
                        Fate.MOVED_TO_WAITING -> v = v.withTargetRemoved(uri).withTargetAdded("content://tmp$i", BackupSchedule.DAILY)
                            .withTargetFolderChanged("content://tmp$i", uri)
                    }
                }
                val summary = v.a6Summary
                val text = a6Text(emptyList(), summary)
                val doneFates = setOf(Fate.REPLACED, Fate.READDED_DONE, Fate.MOVED_TO_DONE)
                val all2 = fates.all { it in doneFates }
                val anyDone = fates.any { it in doneFates }
                val label = fates.toString()
                assertEquals(label, n, summary.folders)
                assertEquals(label, fates.count { it in doneFates }, summary.replaced)
                assertEquals(label, n, summary.replaced + summary.notReplaced)
                assertEquals(label, expectedUnlisted, summary.unlisted)
                assertEquals(label, all2, text.startsWith(AUTO_BACKUP_REPLACED_SEVERAL))
                assertEquals(label, all2, "cada carpeta" in text)
                assertFalse(label, "1 de 1" in text)
                assertEquals(label, !anyDone, text.isEmpty())
                // Rounds 5 and 6 (m-3, m-4): a failure comes first, on its own line, and the summary after it, never empty.
                assertEquals(label, if (anyDone) AUTO_BACKUP_WRITE_FAILED + "\n" + text else AUTO_BACKUP_WRITE_FAILED, a6Text(listOf(AUTO_BACKUP_WRITE_FAILED), summary))
                // Round 6: when to speak. Nothing closed: it speaks iff a folder is done.
                assertEquals(label, anyDone, a6Decide(v.targets, v.a6, emptyList(), true, null) != null)
                // Closed as it is now: silent, and a folder added after the request does not open it again.
                val closed = v.copy(a6 = v.a6!!.copy(said = a6Snapshot(v.targets, v.a6)))
                assertNull(label, a6Decide(closed.targets, closed.a6, emptyList(), true, null))
                val withNew = closed.withTargetAdded("content://nueva", BackupSchedule.WEEKLY)
                assertNull(label, a6Decide(withNew.targets, withNew.a6, emptyList(), true, null))
                // Each folder in the request that was out when the summary was closed, and comes back: it speaks (if one is
                // done). The invariant: never silent while a folder of the request holds something the closed one did not.
                for ((i, f) in fates.withIndex()) {
                    val inRequest = v.targets.firstOrNull { it.uri == uris[i] }?.let { it.requestId == request } == true
                    if (!inRequest) continue
                    val out = v.withTargetRemoved(uris[i])
                    if (out.pastTargets.none { it.uri == uris[i] }) continue // Nothing listed: nothing comes back.
                    val closedOut = out.copy(a6 = out.a6!!.copy(said = a6Snapshot(out.targets, out.a6)))
                    val back = closedOut.withTargetAdded(uris[i], BackupSchedule.ON_CHANGE)
                    val speaks = a6Decide(back.targets, back.a6, emptyList(), true, null) != null
                    assertEquals("$label, $f vuelve", back.a6Summary.replaced > 0, speaks)
                }
                // Branch review, row 17, P-17b: a request asked with the mark m1 and told with the vault's mark m2 is stale.
                val marked = v.copy(a6 = v.a6!!.copy(masterMark = "m1"))
                val staleOne = a6Decide(marked.targets, marked.a6, emptyList(), true, "m2")?.summary
                assertEquals(label, anyDone, staleOne != null)
                if (staleOne != null) {
                    assertTrue(label, staleOne.stale)
                    assertTrue(label, a6Text(emptyList(), staleOne).startsWith(a6StaleText(staleOne.replaced, n)))
                }
                assertFalse(label, a6Decide(marked.targets, marked.a6, emptyList(), true, "m1")?.summary?.stale == true)
                if (anyDone && !all2) assertTrue(label, text.startsWith(a6PartialText(summary.replaced, n)))
                if (expectedUnlisted > 0) assertTrue(label, "$expectedUnlisted cop" in text)
                checked++
            }
        }
        assertEquals(8 * 8 + 8 * 8 * 8, checked)
    }

    /** Round 4 (m-2): forgetting the copies for an import and undoing it gives back the A6 state as it was. */
    @Test fun anImportUndoneGivesBackTheA6StateExactly() = runTest {
        settings.load()
        settings.updateVault("a") {
            it.withTargetAdded("content://uno", BackupSchedule.DAILY).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE).copy(a6 = A6State("R", said = "k"))
                .withAutoBackupResult(AutoBackupResult("content://uno", 1L, null, copies = listOf("u1"), mark = "m"))
                .withAutoBackupResult(AutoBackupResult("content://uno", null, AUTO_BACKUP_REPLACE_WAITS, replaceRequested = true, replaceTargets = listOf("u1"), request = "R"))
                .withAutoBackupResult(AutoBackupResult("content://dos", 2L, null, copies = listOf("d1"), replaced = true, request = "R", deleted = 2, unlistedLeft = 1))
        }
        val before = settings.settings.value.vault("a")
        val prepared = settings.forgetAutoBackupCopiesForImport("a")
        assertNull(settings.settings.value.vault("a").a6)
        prepared.undo()
        assertEquals(before, settings.settings.value.vault("a"))
    }

    /** Round 4: a request saved by 1.4.3 (no id) is the request of now while none newer was asked, and its result counts. */
    @Test fun aRequestOf143IsTheRequestOfNow() {
        val v = LegacyVaultSettings(autoBackupUri = "content://x", autoBackupCopies = listOf("c1"), autoBackupCopiesFolder = "content://x", autoBackupReplacePending = true)
            .converted()
        val t = v.targets.single()
        assertEquals(LEGACY_A6_REQUEST, t.requestId)
        val done = v.withAutoBackupResult(AutoBackupResult("content://x", 1L, null, copies = listOf("n"), replaced = true, request = t.requestId, deleted = 1))
        // Branch review, row 17 (B I-1): a request of 1.4.3 has no mark, so it may be of a change before the last one; it
        // says so (prudent text), never the plain success.
        assertEquals(a6StaleText(1, 1), a6Text(emptyList(), done.a6Summary))
    }

    private enum class LegacyFate { REPLACED, FAILED, READDED_WAITING, READDED_DONE }

    private enum class NewFate { ADDED, COPIED, FAILED }

    /**
     * Branch review, row 17, P-17a: every combination of the folder of a 1.4.3 request ([LegacyVaultSettings], A6 request
     * waiting, no id, no mark) and up to two folders added in 2.0 after it, through the real transitions: the summary is
     * always [A6Summary.stale] (its text starts with [a6StaleText]); a folder added after is never in the request
     * ([a6Snapshot] has no line of it) and never opens the closed summary again.
     */
    @Test fun everyCombinationOfFoldersWithARequestOf143() {
        var checked = 0
        for (extra in 0..2) {
            fun combos(k: Int): List<List<NewFate>> = if (k == 0) listOf(emptyList()) else combos(k - 1).flatMap { c -> NewFate.entries.map { c + it } }
            for (first in LegacyFate.entries) for (others in combos(extra)) {
                val label = "$first $others"
                val uri0 = "content://c0"
                var v = LegacyVaultSettings(
                    autoBackupUri = uri0, autoBackupCopies = listOf("old0"), autoBackupCopiesFolder = uri0,
                    autoBackupReplacePending = true, autoBackupReplaceTargets = listOf("old0"),
                ).converted()
                val t0 = v.targets.single()
                for ((j, f) in others.withIndex()) {
                    val uri = "content://c${j + 1}"
                    v = v.withTargetAdded(uri, BackupSchedule.ON_CHANGE)
                    v = when (f) {
                        NewFate.ADDED -> v
                        NewFate.COPIED -> v.withAutoBackupResult(AutoBackupResult(uri, 2L, null, copies = listOf("n${j + 1}")))
                        NewFate.FAILED -> v.withAutoBackupResult(AutoBackupResult(uri, null, AUTO_BACKUP_WRITE_FAILED))
                    }
                }
                val done = AutoBackupResult(uri0, 3L, null, copies = listOf("n0"), replaced = true, replaceTargets = emptyList(), request = t0.requestId, deleted = 1)
                v = when (first) {
                    LegacyFate.REPLACED -> v.withAutoBackupResult(done)
                    LegacyFate.FAILED -> v.withAutoBackupResult(AutoBackupResult(uri0, null, AUTO_BACKUP_WRITE_FAILED, request = t0.requestId, toldKey = AUTO_BACKUP_WRITE_FAILED))
                    LegacyFate.READDED_WAITING -> v.withTargetRemoved(uri0).withTargetAdded(uri0, BackupSchedule.ON_CHANGE)
                    LegacyFate.READDED_DONE -> v.withAutoBackupResult(done).withTargetRemoved(uri0).withTargetAdded(uri0, BackupSchedule.ON_CHANGE)
                }
                val isDone = first == LegacyFate.REPLACED || first == LegacyFate.READDED_DONE
                val summary = v.a6Summary
                val n = 1 + extra
                assertEquals(label, LEGACY_A6_REQUEST, summary.request)
                assertTrue(label, summary.stale)
                assertEquals(label, if (isDone) 1 else 0, summary.replaced)
                val text = a6Text(emptyList(), summary)
                if (isDone) assertTrue(label, text.startsWith(a6StaleText(1, n))) else assertEquals(label, "", text)
                assertFalse(label, text.startsWith(AUTO_BACKUP_REPLACED))
                // The folders added after are not in the request.
                val snapshot = a6Snapshot(v.targets, v.a6)
                for (j in 1..extra) assertFalse(label, "content://c$j=" in snapshot)
                assertTrue(label, "$uri0=" in snapshot)
                // Closed as it is now (as [AutoBackup.replaceOutcomeShown] keeps it): silent, also with a folder added after.
                val closed = v.copy(a6 = A6State(LEGACY_A6_REQUEST, said = snapshot))
                assertNull(label, a6Decide(closed.targets, closed.a6, emptyList(), true, null))
                val withNew = closed.withTargetAdded("content://nueva", BackupSchedule.WEEKLY)
                assertNull(label, a6Decide(withNew.targets, withNew.a6, emptyList(), true, null))
                assertEquals(label, snapshot, a6Snapshot(withNew.targets, withNew.a6))
                // The closed one of 1.4.3 (no mark) stays stale.
                assertTrue(label, a6Summary(closed.targets, closed.a6, "m").stale)
                checked++
            }
        }
        assertEquals(4 * (1 + 3 + 9), checked)
    }

    /**
     * Branch review, row 18, P-18: two folders done, the summary closed, then one done folder is removed: nothing new to
     * tell (a line «hecha» that goes away is no change); one that was waiting and goes away, or a line that is new, is.
     */
    @Test fun aFolderDoneAndRemovedAfterClosingSaysNothing() {
        var v = VaultSettings().withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE)
            .withAutoBackupResult(AutoBackupResult("content://uno", 1L, null, copies = listOf("u0")))
            .withAutoBackupResult(AutoBackupResult("content://dos", 1L, null, copies = listOf("d0")))
            .copy(a6 = A6State("R"))
        for (t in v.targets) v = v.withAutoBackupResult(AutoBackupResult(t.uri, null, AUTO_BACKUP_REPLACE_WAITS, replaceRequested = true, replaceTargets = t.copies, request = "R"))
        for (t in v.targets) v = v.withAutoBackupResult(AutoBackupResult(t.uri, 2L, null, copies = listOf("n"), replaced = true, replaceTargets = emptyList(), request = "R", deleted = 1))
        val closed = v.copy(a6 = v.a6!!.copy(said = a6Snapshot(v.targets, v.a6)))
        assertNull(a6Decide(closed.targets, closed.a6, emptyList(), true, null))
        val removed = closed.withTargetRemoved("content://dos")
        assertNull(a6Decide(removed.targets, removed.a6, emptyList(), true, null))
        // A folder that was waiting when the summary was closed and goes away: that is a change.
        var w = v.withTargetAdded("content://tres", BackupSchedule.ON_CHANGE)
            .withAutoBackupResult(AutoBackupResult("content://tres", 1L, null, copies = listOf("t0")))
            .withAutoBackupResult(AutoBackupResult("content://tres", null, AUTO_BACKUP_REPLACE_WAITS, replaceRequested = true, replaceTargets = listOf("t0"), request = "R"))
        w = w.copy(a6 = w.a6!!.copy(said = a6Snapshot(w.targets, w.a6)))
        assertNull(a6Decide(w.targets, w.a6, emptyList(), true, null))
        val goneWaiting = w.withTargetRemoved("content://tres")
        assertNotNull(a6Decide(goneWaiting.targets, goneWaiting.a6, emptyList(), true, null))
        // Another request (another header): a change.
        val other = closed.copy(a6 = closed.a6!!.copy(said = closed.a6!!.said!!.replaceFirst("R\n", "R0\n")))
        assertNotNull(a6Decide(other.targets, other.a6, emptyList(), true, null))
    }

    /**
     * 3.0, task 3.7 (R46): the app makes no copies before 2.0 or 3.0, so what A6 deletes names neither; the texts that count
     * the files left unlisted still name those of before 2.0, which the 2.x may have left in the folder
     * ([UPGRADE_COPY_PREFIX]); none names those of before 3.0.
     */
    @Test fun theA6TextsNameTheCopiesOfBefore20() {
        val deleted = listOf(
            app.seguridad.tools.PASSWORD_CHANGE_REPLACE_COPIES, AUTO_BACKUP_REPLACED, AUTO_BACKUP_REPLACED_SEVERAL,
            a6PartialText(1, 2), a6PartialText(1, 3),
        )
        val unlisted = listOf(
            autoBackupUnlistedText(1), autoBackupUnlistedText(2), autoBackupUnlistedText(1, true), autoBackupUnlistedText(2, true),
            a6UnlistedInDoneText(1, 1), a6UnlistedInDoneText(2, 2),
        )
        for (t in unlisted) assertTrue(t, "antes de la 2.0" in t)
        for (t in deleted) assertFalse(t, "antes de la 2.0" in t)
        for (t in deleted + unlisted) assertFalse(t, "de la 3.0" in t)
        // Re-review B m-1: several copies in one folder, in plural.
        assertTrue(autoBackupUnlistedText(2), "(automáticas," in autoBackupUnlistedText(2))
    }

    /** Branch review, row 17, P-17c: the three branches of [a6StaleText]. */
    @Test fun theStaleTextSaysWhere() {
        assertTrue("en la carpeta." in a6StaleText(1, 1))
        assertTrue("en todas las carpetas" in a6StaleText(2, 2))
        assertTrue("en 1 de las 2 carpetas; en las demás puede quedar" in a6StaleText(1, 2))
        // O-2 of the Abogado Digital (final review of 2.0): what this request did, not a state of the folder.
        for (t in listOf(a6StaleText(1, 1), a6StaleText(2, 2), a6StaleText(1, 2))) {
            assertTrue(t, "Esta petición no borró las copias hechas después de ese cambio: si cambiaste la contraseña" in t)
            assertFalse(t, "no se han borrado" in t)
        }
    }

    private fun settingsOf143WithARequest(): VaultSettings {
        val real = javaClass.getResourceAsStream("/seguridad/settings-1.4.3.json")!!.use { it.readBytes() }.decodeToString()
        val json = real.trimEnd().removeSuffix("}") + ",\"autoBackupReplacePending\":true,\"autoBackupReplaceTargets\":[\"doc-prueba-1\"]}"
        return decodeSettings(json).vault(PRIMARY_VAULT_ID)
    }

    /**
     * Branch review, row 17, P-17d (path a), from the real settings.json of 1.4.3 with a request waiting: the folder fails,
     * the master password is changed again without «Borrar…» (the vault's mark is another), the folder comes back and
     * replaces: the text is the prudent one, never [AUTO_BACKUP_REPLACED].
     */
    @Test fun aRequestOf143FinishedAfterAnotherChangeSaysSo() {
        var v = settingsOf143WithARequest()
        val t = v.targets.single()
        assertTrue(t.replacePending)
        assertEquals(listOf("doc-prueba-1"), t.replaceTargets)
        v = v.withAutoBackupResult(AutoBackupResult(t.uri, null, AUTO_BACKUP_WRITE_FAILED, request = t.requestId, toldKey = AUTO_BACKUP_WRITE_FAILED))
        assertTrue(v.targets.single().replacePending)
        v = v.withAutoBackupResult(AutoBackupResult(t.uri, 5L, null, copies = listOf("doc-nueva"), replaced = true, replaceTargets = emptyList(), request = t.requestId, deleted = 1))
        val d = a6Decide(v.targets, v.a6, emptyList(), true, "marca-de-ahora")!!
        val text = a6Text(d.failures, d.summary)
        assertEquals(a6StaleText(1, 1), text)
        assertFalse(text.startsWith(AUTO_BACKUP_REPLACED))
    }

    /**
     * Branch review, row 17, P-17e (path b), from the same file: it replaces, the summary is closed, a folder is added: nothing
     * is told, and what was closed does not change.
     */
    @Test fun aFolderAddedAfterAClosedRequestOf143SaysNothing() {
        var v = settingsOf143WithARequest()
        val t = v.targets.single()
        v = v.withAutoBackupResult(AutoBackupResult(t.uri, 5L, null, copies = listOf("doc-nueva"), replaced = true, replaceTargets = emptyList(), request = t.requestId, deleted = 1))
        val said = a6Snapshot(v.targets, v.a6)
        v = v.copy(a6 = A6State(LEGACY_A6_REQUEST, said = said))
        v = v.withTargetAdded("content://dos", BackupSchedule.ON_CHANGE)
        assertNull(a6Decide(v.targets, v.a6, emptyList(), true, "marca-de-ahora"))
        assertEquals(said, a6Snapshot(v.targets, v.a6))
    }

    /**
     * Branch review, row 17, P-17f: a folder of 1.4.3 that finishes keeps its result for [LEGACY_A6_REQUEST] and is still in
     * it; a folder added after, with no request, is not; one of a 2.0 request is in its own only.
     */
    @Test fun whoIsInARequest() {
        var v = settingsOf143WithARequest()
        val t = v.targets.single()
        assertTrue(t.inRequest(LEGACY_A6_REQUEST))
        v = v.withAutoBackupResult(AutoBackupResult(t.uri, 5L, null, copies = listOf("doc-nueva"), replaced = true, replaceTargets = emptyList(), request = t.requestId, deleted = 1))
        val after = v.targets.single()
        assertEquals(LEGACY_A6_REQUEST, after.replaceRequest)
        assertEquals(LEGACY_A6_REQUEST, after.replaceDone?.request)
        assertTrue(after.inRequest(LEGACY_A6_REQUEST))
        val fresh = BackupTargetSettings("content://dos", 5, BackupSchedule.ON_CHANGE)
        assertFalse(fresh.inRequest(LEGACY_A6_REQUEST))
        val of20 = fresh.copy(replacePending = true, replaceRequest = "R")
        assertTrue(of20.inRequest("R"))
        assertFalse(of20.inRequest(LEGACY_A6_REQUEST))
        assertFalse(of20.inRequest("R2"))
    }

    /** m-4: a check of a copy and the purge of the trash at an unlock are no change for D-3; «Importar copia» is. */
    @Test fun whatIsAndIsNotAChangeForTheCalendar() = runTest {
        val s = store("a", beforeReplace = { settings.forgetAutoBackupCopiesForImport("a") }).apply {
            load()
            create(masterA.toCharArray())
            upsert(note("1"))
        }
        assertTrue(s.delete("1", sinceLock = s.lockEpoch)) // In the trash.
        val f = Folder()
        val a = auto(s, "a", mapOf("content://f" to f))
        settings.updateVault("a") { it.withTargetAdded("content://f", BackupSchedule.DAILY) }
        a.runDue(clock)
        assertEquals(1, f.copies().size)
        val copy = f.files.getValue(f.copies().single())
        // A check of a copy of this vault (it keeps its date in the vault): no copy the next day.
        assertEquals(true, s.recordBackupChecked(s.data().vaultTag))
        clock = at(14)
        a.runDue(clock)
        assertEquals(1, f.copies().size)
        // 31 days later the trash empties at an unlock (the first one skips it, the clock jumped): still no copy.
        clock = at(14) + 31L * 24 * 60 * 60 * 1000
        cycle(s)
        cycle(s)
        assertTrue(s.data().trash.isEmpty())
        a.runDue(clock)
        assertEquals(1, f.copies().size)
        // «Importar copia» (here, of the copy itself): the vault is another one for the copies, the next opening copies.
        s.importReplace(ByteArrayInputStream(copy), masterA.toCharArray())
        assertNull(target("a", "content://f").copiedMark)
        a.runDue(clock + 1_000)
        assertEquals(2, f.copies().size)
    }

    // ---- Round 5 (re-review 4; ruling «T8 ronda 5, la última») ----

    /** m-2: a store that only fails to write the id of the new request: no folder is touched and nothing says anything was deleted. */
    @Test fun aRequestWhoseIdIsNotSavedTouchesNothing() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val two = Folder()
        val a = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two), a6Writes = { it.said != null })
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        val before = settings.settings.value.vault("a")
        val files = one.files.keys.toSet() to two.files.keys.toSet()
        val answer = a.replaceOldCopies(before.listedCopies)
        assertEquals(AUTO_BACKUP_FAILED, answer.error)
        assertEquals(files, one.files.keys.toSet() to two.files.keys.toSet())
        assertEquals(before, settings.settings.value.vault("a"))
        assertNull(a.replaceOutcome.value)
        assertEquals("", a6Text(emptyList(), settings.settings.value.vault("a").a6Summary))
    }

    /** m-2: a folder that cannot even be opened in «Borrar…» records its failure, in the request, with no promise of a retry. */
    @Test fun aFolderThatCannotBeOpenedRecordsItsFailure() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val a = auto(s, "a", mapOf("content://uno" to one)) // «dos» is not usable.
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        val answer = a.replaceOldCopies(settings.settings.value.vault("a").listedCopies)
        assertEquals(AUTO_BACKUP_FAILED, answer.error)
        assertFalse("Se volverá a intentar" in answer.error!!)
        val v = settings.settings.value.vault("a")
        assertEquals(v.a6!!.id, target("a", "content://dos").replaceRequest)
        assertNull(target("a", "content://dos").replaceDone)
        assertEquals(AUTO_BACKUP_FAILED, target("a", "content://dos").lastError)
        assertEquals(a6PartialText(1, 2), a6Text(emptyList(), v.a6Summary))
    }

    /** m-7: a summary posted but never closed (the process died) is told again after a restart, at the unlock. */
    @Test fun aSummaryNotClosedIsToldAgainAfterARestart() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val a = auto(s, "a", mapOf("content://uno" to one))
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        a6Asked(s, a)
        s.unlock(masterA.toCharArray())
        runCurrent()
        val told = a.replaceOutcome.value!!
        assertTrue(told.replaced)
        assertFalse(target("a", "content://uno").replacePending)
        // A new engine from the saved settings (as after a restart): nothing is waiting, and the summary comes again.
        val again = auto(s, "a", mapOf("content://uno" to one))
        cycle(s)
        assertEquals(told.text, again.replaceOutcome.value!!.text)
    }

    /** m-7: a summary closed by the user is never told again, also after a restart. */
    @Test fun aSummaryClosedIsNotToldAgain() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val a = auto(s, "a", mapOf("content://uno" to one))
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        a6Asked(s, a)
        s.unlock(masterA.toCharArray())
        runCurrent()
        a.replaceOutcomeShown(a.replaceOutcome.value!!)
        runCurrent()
        assertNotNull(settings.settings.value.vault("a").a6!!.said)
        val two = Folder()
        val again = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two))
        cycle(s)
        assertNull(again.replaceOutcome.value)
        assertNull(a.replaceOutcome.value)
        // Not even when, months later, another folder is added: that request is closed.
        settings.updateVault("a") { it.withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        cycle(s)
        assertNull(again.replaceOutcome.value)
    }

    // ---- Round 6 (re-review 5; ruling «T8 tras la ronda 5»; owner, 14-11-2026) ----

    private suspend fun TestScope.closeOutcome(a: AutoBackup): AutoBackupResult {
        val told = a.replaceOutcome.value!!
        a.replaceOutcomeShown(told)
        runCurrent()
        return told
    }

    /**
     * Re-review 5, I-1, as it is: «dos» fails, is removed with its request waiting, the summary is closed, «dos» comes back
     * and replaces: the summary (with its copies left unlisted) is told, also after a restart while not closed.
     */
    @Test fun aFolderThatComesBackReopensTheRequest() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val two = Folder()
        two.files[stranger] = byteArrayOf(1)
        val a = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two))
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        a6Asked(s, a)
        two.failCreate = SecurityException("sin permiso")
        s.unlock(masterA.toCharArray())
        runCurrent()
        assertEquals(AUTO_BACKUP_NO_PERMISSION + "\n" + a6PartialText(1, 2), closeOutcome(a).text)
        assertTrue(settings.removeTarget("a", "content://dos"))
        a.retell()
        runCurrent()
        assertEquals(AUTO_BACKUP_REPLACED, closeOutcome(a).text)
        // Back, with its request; it replaces now.
        settings.updateVault("a") { it.withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        assertTrue(target("a", "content://dos").replacePending)
        two.failCreate = null
        a.request("content://dos")
        settle()
        val told = a.replaceOutcome.value!!
        assertTrue(told.replaced)
        assertEquals(AUTO_BACKUP_REPLACED_SEVERAL + " " + autoBackupUnlistedText(1, severalFolders = true), told.text)
        // Not closed (the process died): told again at the unlock of a new engine.
        val again = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two))
        cycle(s)
        assertEquals(told.text, again.replaceOutcome.value!!.text)
    }

    /** Re-review 5, I-1, variant b: it comes back and fails again with a failure told already: the partial is told, once. */
    @Test fun aFolderThatComesBackAndFailsIsToldOnce() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val two = Folder()
        val a = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two))
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        a6Asked(s, a)
        two.failCreate = SecurityException("sin permiso")
        s.unlock(masterA.toCharArray())
        runCurrent()
        closeOutcome(a)
        settings.removeTarget("a", "content://dos")
        a.retell()
        runCurrent()
        closeOutcome(a)
        settings.updateVault("a") { it.withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        a.request("content://dos")
        settle()
        assertEquals(a6PartialText(1, 2), closeOutcome(a).text)
        cycle(s)
        assertNull(a.replaceOutcome.value)
    }

    /**
     * Re-review 5, I-2: a request asked at the change 1 finishes after a change 2 for which «Borrar…» was not pressed: it says
     * it is of an earlier change and that the copies made after it were not deleted, never «en cada carpeta»; the copy left
     * unlisted is still told.
     */
    @Test fun aRequestOfAnEarlierChangeSaysSo() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        val two = Folder()
        two.files[stranger] = byteArrayOf(1)
        val a = auto(s, "a", mapOf("content://uno" to one, "content://dos" to two))
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        val old = settings.settings.value.vault("a").listedCopies
        // Change 1, and «Borrar…» (the vault is locked by the change).
        assertTrue(s.changeMaster("maestra-de-prueba-b".toCharArray()))
        runCurrent()
        assertEquals(AUTO_BACKUP_REPLACE_WAITS, a.replaceOldCopies(old).error)
        two.failCreate = SecurityException("sin permiso")
        s.unlock("maestra-de-prueba-b".toCharArray())
        runCurrent()
        closeOutcome(a)
        // Copies with the password of the change 1, then change 2, with no «Borrar…».
        clock += 60_000
        s.upsert(note("2"))
        settle()
        assertTrue(s.changeMaster("maestra-de-prueba-c".toCharArray()))
        runCurrent()
        two.failCreate = null
        s.unlock("maestra-de-prueba-c".toCharArray())
        runCurrent()
        val told = a.replaceOutcome.value!!
        assertFalse("cada carpeta" in told.text!!)
        assertEquals(a6StaleText(2, 2) + " " + autoBackupUnlistedText(1, severalFolders = true), told.text)
    }

    /**
     * Re-review 5, m-1: R0 done in every folder; another change; «Borrar…» whose id cannot be saved: the dialog shows only
     * the failure, never R0's summary (it is not the request it asked).
     */
    @Test fun theDialogShowsOnlyItsOwnRequest() = runTest {
        val s = opened("a", masterA)
        val one = Folder()
        var writes = true
        val a = auto(s, "a", mapOf("content://uno" to one), a6Writes = { writes || it.said != null })
        settings.updateVault("a") { it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE) }
        clock += 60_000
        s.upsert(note("1"))
        settle()
        a6Asked(s, a)
        s.unlock(masterA.toCharArray())
        runCurrent()
        assertTrue(a.replaceOutcome.value!!.replaced)
        writes = false
        val answer = a.replaceOldCopies(settings.settings.value.vault("a").listedCopies)
        assertEquals(AUTO_BACKUP_FAILED, answer.error)
        assertNull(answer.request)
        val summary = settings.settings.value.vault("a").a6Summary
        assertEquals(1, summary.replaced) // R0's, still there.
        val view = a6DialogView(ReplaceStatus.Failed(AUTO_BACKUP_FAILED), working = false, summary = summary.takeIf { it.request == answer.request })
        assertEquals(AUTO_BACKUP_FAILED, view.text)
        assertTrue(view.canReplace)
    }

    /** Round 6, m-4: what the dialog of the change shows, in each state, from one pure function. */
    @Test fun theDialogOfTheChangeInEachState() {
        val none = A6Summary("R", 2, 0, 0, 0)
        val part = A6Summary("R", 2, 1, 1, 0)
        val all = A6Summary("R", 2, 2, 2, 1)
        // «Done» with no folder done for this request (or no summary of it): not known as done.
        for (s in listOf(none, null)) {
            val v = a6DialogView(ReplaceStatus.Done, working = false, summary = s)
            assertNull(v.text)
            assertTrue(v.canReplace)
        }
        assertEquals(A6DialogView(true, a6PartialText(1, 2), negative = true), a6DialogView(ReplaceStatus.Done, false, part))
        assertEquals(A6DialogView(false, AUTO_BACKUP_REPLACED_SEVERAL + " " + autoBackupUnlistedText(1, true), negative = false), a6DialogView(ReplaceStatus.Done, false, all))
        assertEquals(A6DialogView(false, AUTO_BACKUP_REPLACE_WAITS, negative = false), a6DialogView(ReplaceStatus.Waits, false, null))
        assertEquals(A6DialogView(true, AUTO_BACKUP_WRITE_FAILED + "\n" + a6PartialText(1, 2), negative = true), a6DialogView(ReplaceStatus.Failed(AUTO_BACKUP_WRITE_FAILED), false, part))
        assertEquals(A6DialogView(true, null, negative = false), a6DialogView(ReplaceStatus.NotAsked, false, null))
        // Working: nothing can be pressed, and no result is shown.
        assertEquals(A6DialogView(false, null, negative = false), a6DialogView(ReplaceStatus.Done, true, all))
    }

    /** Round 6, m-3: «Cambiar de carpeta» says whether a waiting request moved away from the write itself. */
    @Test fun changingAFolderSaysFromTheWriteWhetherARequestMoved() = runTest {
        settings.load()
        settings.updateVault("a") {
            it.withTargetAdded("content://uno", BackupSchedule.ON_CHANGE).withTargetAdded("content://dos", BackupSchedule.ON_CHANGE)
                .withAutoBackupResult(AutoBackupResult("content://uno", 1L, null, copies = listOf("u1")))
                .withAutoBackupResult(AutoBackupResult("content://uno", null, AUTO_BACKUP_REPLACE_WAITS, replaceRequested = true, replaceTargets = listOf("u1"), request = "R"))
        }
        assertFalse(settings.changeTargetFolder("a", "content://dos", "content://tres")) // No request there.
        assertFalse(settings.changeTargetFolder("a", "content://uno", "content://uno")) // The same folder keeps it.
        assertTrue(target("a", "content://uno").replacePending)
        // Replaced just before the write (as a pass that ends while the picker was open): nothing moved away.
        settings.updateVault("a") { it.withAutoBackupResult(AutoBackupResult("content://uno", 2L, null, copies = listOf("u2"), replaced = true, request = "R")) }
        assertFalse(settings.changeTargetFolder("a", "content://uno", "content://cuatro"))
        settings.updateVault("a") {
            it.withAutoBackupResult(AutoBackupResult("content://cuatro", 3L, null, copies = listOf("c1")))
                .withAutoBackupResult(AutoBackupResult("content://cuatro", null, AUTO_BACKUP_REPLACE_WAITS, replaceRequested = true, replaceTargets = listOf("c1"), request = "R"))
        }
        assertTrue(settings.changeTargetFolder("a", "content://cuatro", "content://cinco"))
        assertTrue(settings.settings.value.vault("a").pastTargets.single { it.uri == "content://cuatro" }.replacePending)
    }

    /**
     * R89-4: an import bumps the generation and then forgets the list of the vault it replaces. A copy begun in between reads the new
     * generation with the old list, in whatever order. If the settings cannot be read after it, that old list is never
     * written as the new vault's: a rotation of it would delete the copies of the vault of before.
     */
    @Test fun importarMientrasEmpiezaLaCopiaNoApuntaLasDeAntes() = runTest {
        val uri = "content://uno"
        for (fallo in listOf(OutOfMemoryError("test"), IllegalStateException("test"))) {
            val que = fallo.javaClass.simpleName
            var para = false
            val parada = CompletableDeferred<Unit>()
            val sigue = CompletableDeferred<Unit>()
            settings.load()
            val s = store("hueco-$que") {
                if (para) {
                    parada.complete(Unit)
                    sigue.await()
                }
                settings.forgetAutoBackupCopiesForImport(que)
            }
            s.load()
            s.create(masterA.toCharArray())
            val folder = Folder()
            var ilegibles = false
            var alcanzado = 0
            val a = auto(s, que, mapOf(uri to folder), alLeer = {
                if (ilegibles) {
                    alcanzado++
                    throw fallo
                }
            })
            settings.updateVault(que) { it.withTargetAdded(uri, BackupSchedule.ON_CHANGE, keep = 3) }
            repeat(3) { i ->
                clock += 60_000
                s.upsert(note("$i"))
                settle()
            }
            val deAntes = target(que, uri).copies
            assertEquals(que, 3, deAntes.size)
            val otra = opened("otra-$que", masterB)
            val export = otra.exportText()!!
            // The import stops between the two things, and the copy begins there.
            para = true
            val importa = backgroundScope.launch { s.importReplace(export, masterB.toCharArray()) }
            runCurrent()
            assertTrue(que, parada.isCompleted)
            assertEquals("$que: not forgotten yet", deAntes, target(que, uri).copies)
            clock += 60_000
            a.request(uri)
            settle()
            assertEquals("$que: begun, and waiting for the vault", 3, folder.copies().size)
            folder.onWrite = { ilegibles = true }
            para = false
            sigue.complete(Unit)
            runCurrent()
            ilegibles = false
            assertTrue(que, importa.isCompleted)
            assertTrue("$que: reached", alcanzado > 0)
            val nueva = folder.copies().last()
            assertEquals("$que: of the new vault", emptySet<String>(), titlesIn(folder.files.getValue(nueva), masterB))
            assertEquals("$que: only the new one", listOf("doc:$nueva"), target(que, uri).copies)
            // So the rotations of the new vault never delete them.
            repeat(4) { i ->
                clock += 60_000
                s.upsert(note("n$i"))
                settle()
            }
            assertTrue("$que: those of before stay", folder.copies().map { "doc:$it" }.containsAll(deAntes))
        }
    }

    /**
     * R89-6: as the one before, with an A6 request saved. Whatever reading of the settings fails, the request of the vault of before
     * is never said to be done: nothing of it was deleted.
     */
    @Test fun importarMientrasEmpiezaLaCopiaNuncaDaPorHechaLaPeticionDeAntes() = runTest {
        val uri = "content://uno"
        var alcanzados = 0
        for (n in 1..6) {
            val id = "peticion-$n"
            var para = false
            val sigue = CompletableDeferred<Unit>()
            settings.load()
            val s = store(id) {
                if (para) sigue.await()
                settings.forgetAutoBackupCopiesForImport(id)
            }
            s.load()
            s.create(masterA.toCharArray())
            val folder = Folder()
            var lecturas = -1
            val resultados = ArrayList<AutoBackupResult>()
            val a = auto(s, id, mapOf(uri to folder), afterResult = {
                resultados += it
                lecturas = -1 // Only the readings of the attempt.
            }, alLeer = {
                if (lecturas >= 0 && ++lecturas == n) {
                    alcanzados++
                    throw IllegalStateException("test")
                }
            })
            settings.updateVault(id) { it.withTargetAdded(uri, BackupSchedule.ON_CHANGE, keep = 3) }
            repeat(3) { i ->
                clock += 60_000
                s.upsert(note("$i"))
                settle()
            }
            val deAntes = target(id, uri).copies
            settings.updateVault(id) {
                it.withAutoBackupResult(AutoBackupResult(uri, null, AUTO_BACKUP_REPLACE_WAITS, replaceRequested = true, replaceTargets = deAntes, request = "R"))
            }
            resultados.clear()
            val export = opened("otra-$id", masterB).exportText()!!
            para = true
            backgroundScope.launch { s.importReplace(export, masterB.toCharArray()) }
            runCurrent()
            clock += 60_000
            a.request(uri)
            settle()
            folder.onWrite = { lecturas = 0 }
            para = false
            sigue.complete(Unit)
            runCurrent()
            lecturas = -1
            val r = resultados.first()
            assertEquals("$n", clock, r.writtenAt)
            assertFalse("$n: nothing was deleted", r.replaced)
            assertEquals("$n", AUTO_BACKUP_OLD_NOT_DELETED_NO_RETRY, r.error)
            assertTrue("$n", folder.copies().map { "doc:$it" }.containsAll(deAntes))
            assertTrue("$n: none of before listed", target(id, uri).copies.none { it in deAntes })
        }
        assertTrue("reached: $alcanzados", alcanzados >= 4)
    }

    /** Runs in place; while [falla] is true, going to it runs out of memory. */
    private class SinMemoria : CoroutineDispatcher() {
        var falla = false
        var veces = 0
        override fun isDispatchNeeded(context: CoroutineContext): Boolean {
            if (!falla) return false
            veces++
            throw OutOfMemoryError("test")
        }
        override fun dispatch(context: CoroutineContext, block: Runnable) = block.run()
    }

    /**
     * R89, M-1: no memory to save in the settings what was copied is as a full disk: the copy is there, the app is not closed,
     * the copy before importing is good (one, whatever the folders), and the next one goes on.
     */
    @Test fun sinMemoriaAlApuntarEsComoElDiscoLleno() = runTest {
        for (cuantas in 1..2) {
            val fallos = ArrayList<Throwable>()
            val io = SinMemoria()
            val folders = (1..cuantas).associate { "content://f$it" to Folder() }
            val c = AppContainer(
                tmp.newFolder("app-$cuantas"), tmp.newFolder("cache-$cuantas"), appVersion = "test", backupFolder = { folders[it] },
                appScope = CoroutineScope(backgroundScope.coroutineContext + CoroutineExceptionHandler { _, e -> fallos += e }),
                settingsIo = io, vaultCompute = Dispatchers.Unconfined,
            )
            c.settings.load()
            c.vault.load()
            c.vault.create(masterA.toCharArray())
            c.settings.updateVault(PRIMARY_VAULT_ID) { v -> folders.keys.fold(v) { acc, uri -> acc.withTargetAdded(uri, BackupSchedule.ON_CHANGE) } }
            for (f in folders.values) f.onRename = { io.falla = true }
            fun archivos(prefix: String) = folders.values.flatMap { it.files.keys }.filter { it.startsWith(prefix) }
            val r = c.autoBackup.copyBeforeImport()
            assertTrue("$cuantas: reached", io.veces > 0)
            assertTrue("$cuantas: $r", r is CopyResult.Saved)
            assertEquals("$cuantas: one copy", listOf((r as CopyResult.Saved).where), archivos(IMPORT_COPY_PREFIX))
            // Each of the three that save.
            fun alcanzado(que: String) {
                assertTrue("$cuantas, $que: reached", io.veces > 0)
                io.veces = 0
            }
            io.veces = 0
            val antes = c.settings.settings.value
            val uri = folders.keys.first()
            c.recordAutoBackup(PRIMARY_VAULT_ID, c.vault, AutoBackupResult(uri, 1L, null, listOf("x")))
            alcanzado("copy")
            c.recordImportCopy(PRIMARY_VAULT_ID, c.vault, uri, "x", c.vault.generation)
            alcanzado("import copy")
            assertFalse("$cuantas: a request not saved is not made", c.recordA6(PRIMARY_VAULT_ID, A6State("R")))
            alcanzado("request")
            assertEquals(antes, c.settings.settings.value)
            // The automatic ones, one change after another: each is made in every folder, and nothing gets out.
            repeat(2) { n ->
                val hechas = archivos(AUTO_BACKUP_PREFIX).size
                io.falla = false
                c.vault.upsert(note("$n"))
                settle()
                // The vault writes the copy on the real Dispatchers.IO.
                val limite = System.nanoTime() + 20_000_000_000
                while ((archivos(AUTO_BACKUP_PREFIX).count { !it.endsWith(".tmp") } < hechas + cuantas || io.veces == 0) && System.nanoTime() < limite) {
                    Thread.sleep(5)
                    runCurrent()
                }
                alcanzado("automatic $n")
                assertTrue("$cuantas: $fallos", archivos(AUTO_BACKUP_PREFIX).size >= hechas + cuantas)
            }
            assertTrue("$cuantas: $fallos", fallos.isEmpty())
        }
    }

    /** R89-1: whatever [AutoBackup]'s caller does, a copy before importing that cannot be listed for lack of memory is good. */
    @Test fun sinMemoriaAlApuntarLaDeAntesDeImportar() = runTest {
        for (cuantas in 1..2) for (caso in listOf("normal", "changed while listed", "changed while written")) {
            val que = "$cuantas, $caso"
            val s = opened("importar-$cuantas-${caso.replace(' ', '-')}", masterA)
            val folders = (1..cuantas).associate { "content://f$it" to Folder() }
            val dichas = ArrayList<String>()
            var veces = 0
            fun cambia() = kotlinx.coroutines.runBlocking { assertTrue(s.changeMaster(masterB.toCharArray())) }
            if (caso == "changed while written") folders.values.forEach { it.onWrite = { cambia() }; it.failDelete = java.io.IOException("no") }
            val a = AutoBackup(
                s, targets = { folders.keys.map { BackupTargetSettings(it, 5, BackupSchedule.ON_CHANGE, lastAt = Long.MAX_VALUE) } }, open = { folders[it] },
                scope = backgroundScope, now = { clock }, onResult = {}, zone = ZoneOffset.UTC,
                onImportCopy = { _, _, _, _ ->
                    if (veces++ == 0 && caso == "changed while listed") cambia()
                    throw OutOfMemoryError("test")
                },
                onOldPasswordCopy = { _, id -> dichas += id },
            )
            val r = a.copyBeforeImport()
            assertEquals("$que: reached", if (caso == "changed while listed") 2 else 1, veces)
            assertEquals("$que: one copy", 1, folders.values.sumOf { it.files.size })
            if (caso == "normal") {
                assertEquals(que, CopyResult.Saved(folders.values.first().files.keys.single()), r)
                assertTrue(que, dichas.isEmpty())
            } else {
                assertEquals(que, CopyResult.Failed(IMPORT_COPY_MASTER_CHANGED), r)
                assertEquals("$que: told to the dialog", 1, dichas.size)
            }
        }
    }

    // ---- R91-3: the target is read again before deleting ----

    private val uno = "content://uno"

    /** «uno» with [n] copies, one of before importing and a temporary one of long ago, keeping [n]; its folder. */
    private suspend fun TestScope.conCopias(s: VaultStore, id: String, carpeta: Folder, n: Int) {
        settings.updateVault(id) { it.withTargetAdded(uno, BackupSchedule.ON_CHANGE, keep = n) }
        repeat(n) { i ->
            clock += 60_000
            s.upsert(note("n$i"))
            settle()
        }
        val importada = "seguridad-antes-de-importar-20301101-100000.sgbak"
        carpeta.files[importada] = byteArrayOf(1)
        carpeta.files["seguridad-auto-20200101-000000.sgbak.tmp"] = byteArrayOf(1)
        settings.updateVault(id) { it.withImportCopy(uno, "doc:$importada") }
        assertEquals(n, target(id, uno).copies.size)
        assertTrue(carpeta.pedidos.isEmpty())
    }

    @Test fun siSeQuitaLaCarpetaMientrasSeEsperaNoSeBorra() = runTest {
        for (cuando in listOf("waiting", "between deletes", "writing", "writing, and chosen again")) for (a6 in listOf(null, "saved", "now")) {
            val que = "$cuando, A6: $a6"
            if (cuando == "writing, and chosen again" && a6 != "saved") continue // Only then is the target read again.
            val id = que
            val s = opened(que.filter { it.isLetter() }, masterA)
            val carpeta = Folder()
            val results = ArrayList<AutoBackupResult>()
            var alLeer: () -> Unit = {}
            val a = auto(s, id, mapOf(uno to carpeta), afterResult = { results += it }, alLeer = { alLeer() })
            conCopias(s, id, carpeta, 10)
            val antes = target(id, uno)
            fun ajusta(cambio: (VaultSettings) -> VaultSettings) = kotlinx.coroutines.runBlocking { settings.updateVault(id, cambio) }
            var quitada = false
            fun quita() {
                if (quitada) return
                quitada = true
                ajusta { it.withTargetRemoved(uno) }
            }
            var espera = false
            fun arma() {
                when (cuando) {
                    "waiting" -> carpeta.alListar = {
                        if (!espera) {
                            espera = true
                            throw java.io.IOException("cargando")
                        }
                    }
                    "between deletes" -> carpeta.alBorrar = { quita() }
                    else -> carpeta.onWrite = { quita() }
                }
                var lecturas = 0
                if (cuando == "writing, and chosen again") {
                    alLeer = { if (quitada && ++lecturas == 2) ajusta { it.withTargetAdded(uno, BackupSchedule.ON_CHANGE) } }
                }
            }
            results.clear()
            clock += 60_000
            when (a6) {
                null -> {
                    arma()
                    s.upsert(note("x"))
                    settle()
                }
                "saved" -> {
                    a6Asked(s, a)
                    arma()
                    s.unlock(masterA.toCharArray())
                    runCurrent()
                }
                else -> {
                    arma()
                    backgroundScope.launch { a.replaceOldCopies(antes.copies + antes.importCopies) }
                    runCurrent()
                }
            }
            if (cuando == "waiting") {
                assertTrue("$que: reached", espera)
                quita()
            }
            advanceTimeBy(8_001)
            runCurrent()
            assertTrue("$que: reached", quitada)
            assertEquals("$que: nothing more is deleted", if (cuando == "between deletes") 1 else 0, carpeta.pedidos.size)
            assertTrue("$que: never said to be done", results.none { it.replaced })
            if (cuando != "writing, and chosen again") ajusta { it.withTargetAdded(uno, BackupSchedule.ON_CHANGE) }
            val vuelta = target(id, uno)
            assertEquals("$que: its list is whole", antes.copies, vuelta.copies.take(10))
            assertEquals("$que: and that of before importing", antes.importCopies, vuelta.importCopies)
            assertEquals(que, 10, vuelta.keep)
            if (a6 == "saved") assertTrue("$que: A6 pending", vuelta.replacePending)
        }
    }

    /** The settings cannot be read half way through: no more is deleted, and what is listed is what the folder still has. */
    @Test fun siLosAjustesNoSeLeenAMitadDeBorrarDecideLaLista() = runTest {
        for (fallo in listOf(OutOfMemoryError("test"), IllegalStateException("test"))) for (borradas in listOf(0, 1)) {
            val que = "$fallo, after $borradas deleted"
            val s = opened("lee-${fallo.javaClass.simpleName}-$borradas", masterA)
            val carpeta = Folder()
            var falla = false
            var veces = 0
            val results = ArrayList<AutoBackupResult>()
            val a = auto(
                s, que, mapOf(uno to carpeta),
                afterResult = {
                    results += it
                    falla = false
                },
                alLeer = {
                    if (falla) {
                        veces++
                        throw fallo
                    }
                },
            )
            conCopias(s, que, carpeta, 3)
            val antes = target(que, uno)
            clock += 60_000
            val pedidas = antes.copies + antes.importCopies
            s.lock()
            runCurrent()
            assertEquals(AUTO_BACKUP_REPLACE_WAITS, a.replaceOldCopies(pedidas).error)
            if (borradas == 0) carpeta.alListar = { falla = carpeta.pedidos.isEmpty() && results.none { it.writtenAt == clock } } else carpeta.alBorrar = { falla = true }
            s.unlock(masterA.toCharArray())
            runCurrent()
            assertTrue("$que: reached", veces > 0)
            assertEquals("$que: it stops", borradas, carpeta.pedidos.size)
            val despues = target(que, uno)
            val enLaCarpeta = carpeta.copies().map { "doc:$it" }
            assertEquals("$que: listed, what is there", enLaCarpeta.toSet(), despues.copies.toSet())
            assertEquals(que, 4 - borradas, despues.copies.size)
            assertEquals("$que: not forgotten", antes.importCopies, despues.importCopies)
            assertTrue("$que: A6 pending", despues.replacePending)
            assertEquals(que, pedidas.drop(borradas), despues.replaceTargets)
            assertFalse(que, results.last().replaced)
        }
    }
}
