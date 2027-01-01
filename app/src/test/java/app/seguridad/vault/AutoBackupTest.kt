// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import app.seguridad.settings.oneTarget
import app.seguridad.settings.autoBackupUri
import app.seguridad.settings.autoBackupKeep
import app.seguridad.settings.lastAutoBackupError
import app.seguridad.settings.autoBackupReplacePending
import app.seguridad.settings.autoBackupReplaceTargets
import app.seguridad.settings.autoBackupReplaceTold
import app.seguridad.settings.principal
import app.seguridad.settings.updatePrincipal
import app.seguridad.crypto.KdfParams
import app.seguridad.settings.Settings
import app.seguridad.settings.VaultSettings
import app.seguridad.settings.SettingsStore
import app.seguridad.settings.currentAutoBackupCopies
import app.seguridad.settings.withResult
import app.seguridad.settings.withAutoBackupResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import java.time.ZoneOffset

/**
 * A folder in memory; a file exists (with what was written so far) from the moment it is created, as in SAF, and a
 * name already taken gets « (1)» added, as ExternalStorageProvider does. Each file has a document id, which a rename
 * changes (as with ExternalStorageProvider, whose ids are paths); a file put straight into [files] (by another app)
 * gets one the first time it is listed.
 */
private class MemoryTarget : BackupTarget {
    val files = LinkedHashMap<String, ByteArray>()
    private val ids = HashMap<String, String>()
    private var nextId = 0
    private fun idOf(name: String) = ids.getOrPut(name) { "doc-${nextId++}" }
    var failWrite: Exception? = null
    var failAfterBytes: Int? = null
    var failRename: Exception? = null
    var failList: Exception? = null
    var failDelete: Throwable? = null
    /** M3/M4: files that cannot be deleted, by name (a read-only document, a provider error on that one file). */
    var undeletable: (String) -> Boolean = { false }
    /** How many times [list] was called; at the call whose index is [failListAt], it throws (a folder gone mid-copy). */
    var listCount = 0
    var failListAt: Int? = null
    /** How many calls in a row fail from [failListAt] on (3.3 bis: a list that is not to be trusted is asked for up to three times). */
    var failListTimes = 1
    var failListWith: () -> Throwable = { IOException("carpeta desaparecida") }
    /** 3.3 bis: what [list] shows out of what there is (it may throw); [nombres] always shows it. */
    var alListar: ((List<BackupEntry>) -> List<BackupEntry>)? = null
    /** Every id [delete] was asked for. */
    val pedidos = mutableListOf<String>()
    /** A provider that says it deleted a file and did not (R84), and one that deletes it and says it could not. */
    var callaYNoBorra = false
    /** R91: a provider whose ids stay the same when a file is renamed. */
    var idsEstables = false
    var borraYFalla = false
    /** What each file's flags say: a provider without FLAG_SUPPORTS_RENAME. */
    var renames = true
    var writes = 0
    val written = mutableListOf<String>()
    /** 2.1.2, m-2: a created file's own delete (a discard) fails, as with a provider that refuses it. */
    var failFileDelete: Exception? = null
    /** Called at the first byte written to any file (to cut the caller in the middle of the work). */
    var onWrite: (() -> Unit)? = null

    override suspend fun create(name: String): BackupFile {
        failWrite?.let { throw it }
        writes++
        written += name
        val created = if (name in files) "$name (1)" else name
        files[created] = ByteArray(0)
        ids[created] = "doc-${nextId++}"
        return object : BackupFile {
            var current = created

            override val id: String get() = idOf(current)

            override val canRename: Boolean get() = renames

            override suspend fun write(writer: suspend (OutputStream) -> Unit) {
                val out = object : OutputStream() {
                    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
                    override fun write(b: ByteArray, off: Int, len: Int) {
                        onWrite?.let { hook ->
                            onWrite = null
                            hook()
                        }
                        val next = files.getValue(current) + b.copyOfRange(off, off + len)
                        failAfterBytes?.let { if (next.size > it) throw IOException("disco lleno") }
                        files[current] = next
                    }
                }
                writer(out)
            }

            override fun rename(to: String) {
                failRename?.let { throw it }
                check(to !in files) { "Renombrar encima de $to" }
                files[to] = files.remove(current) ?: throw FileNotFoundException()
                val antes = ids.remove(current)
                ids[to] = if (idsEstables) antes!! else "doc-${nextId++}"
                current = to
            }

            override fun delete() {
                failFileDelete?.let { throw it }
                files.remove(current)
                ids.remove(current)
            }
        }
    }

    override fun list(prefix: String): List<BackupEntry> {
        failList?.let { throw it }
        val n = listCount++
        if (failListAt?.let { n in it until it + failListTimes } == true) throw failListWith()
        val hay = files.keys.filter { it.startsWith(prefix) }.map { BackupEntry(idOf(it), it) }
        return alListar?.invoke(hay) ?: hay
    }

    override fun nombres(prefix: String): Set<String> {
        failList?.let { throw it }
        return files.keys.filter { it.startsWith(prefix) }.toSet()
    }

    override fun delete(id: String) {
        pedidos += id
        failDelete?.let { throw it }
        if (callaYNoBorra) return
        val name = ids.entries.firstOrNull { it.value == id }?.key ?: return
        if (undeletable(name)) throw IOException("solo lectura")
        files.remove(name)
        ids.remove(name)
        if (borraYFalla) throw IOException("dice que no")
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AutoBackupTest {
    @get:Rule val tmp = TemporaryFolder()

    private val master = "maestra-de-prueba"

    /** 2026-10-26 10:00:00 UTC. */
    private var clock = 1_793_008_800_000L

    private fun store(dir: File = tmp.root) =
        VaultStore(File(dir, "vault.bin"), Dispatchers.Unconfined, Dispatchers.Unconfined, now = { clock }, kdf = { KdfParams(1024, 1, 1) })

    private fun note(id: String) = VaultEntry(id, EntryType.NOTE, "Nota $id", notes = "secreto $id", createdAt = 0, updatedAt = 0)

    private val results = mutableListOf<AutoBackupResult>()
    private val errors = mutableListOf<String?>()

    /** The folder chosen in Ajustes; the copies go to [target] whatever it is. */
    private var folder: String? = FOLDER

    /** When the last copy was written, as Ajustes keeps it: by default after any change to the vault file. */
    private var lastCopy: Long? = Long.MAX_VALUE

    /** The copies made, as Ajustes keeps them from each result (only those to the folder still chosen). */
    private var copies: List<String> = emptyList()

    /** The request to replace the old copies (pending, targets, told), as Ajustes keeps it from each result. */
    private var request = BackupTargetSettings(FOLDER, 5, BackupSchedule.ON_CHANGE)

    /** The target's replacePending, as Ajustes keeps it from each result. */
    private var replaceFlag: Boolean
        get() = request.replacePending
        set(v) {
            request = request.copy(replacePending = v)
        }

    private fun TestScope.auto(store: VaultStore, target: BackupTarget?, keep: () -> Int = { 5 }, shared: Boolean = true, onOldPasswordCopy: (String, String) -> Unit = { _, _ -> }): AutoBackup =
        oneTargetBackup(
            store,
            folder = { folder },
            open = { target },
            backgroundScope,
            now = { clock },
            keep = keep,
            lastCopyAt = { lastCopy },
            copies = { copies },
            replacePending = { replaceFlag },
            replaceTargets = { request.replaceTargets },
            replaceTold = { request.replaceTold },
            importCopies = { request.importCopies },
            onImportCopy = { _, id, _, _ -> request = request.copy(importCopies = (request.importCopies + id).distinct()) },
            onResult = { r ->
                results += r
                errors += r.error
                // The list as the app keeps it ([withResult]), also when the result only adds to it (R89-4).
                if (r.folder == folder) {
                    request = request.copy(copies = copies).withResult(r)
                    copies = request.copies
                }
            },
            zone = ZoneOffset.UTC,
            onOldPasswordCopy = onOldPasswordCopy,
            folderShared = { shared },
        ).also { runCurrent() }

    private suspend fun opened(s: VaultStore = store()) = s.apply {
        load()
        create(master.toCharArray())
    }

    private fun TestScope.settle() {
        advanceTimeBy(AUTO_BACKUP_DEBOUNCE_MS + 1)
        runCurrent()
    }

    /** 3.3 bis: past the two waits of a list asked for three times, before deleting and after it. */
    private fun TestScope.esperaLasListas() {
        advanceTimeBy(8_001)
        runCurrent()
    }

    private val name = Regex("seguridad-auto-\\d{8}-\\d{6}\\.sgbak")

    @Test fun writesAfterChangeDebounced() = runTest {
        val s = opened()
        val target = MemoryTarget()
        auto(s, target)
        s.upsert(note("1"))
        advanceTimeBy(1_000)
        s.upsert(note("2"))
        advanceTimeBy(1_000)
        s.upsert(note("3"))
        advanceTimeBy(AUTO_BACKUP_DEBOUNCE_MS - 1)
        runCurrent()
        assertTrue("Aún no: 3 s desde el último cambio", target.files.isEmpty())
        advanceTimeBy(2)
        runCurrent()
        assertEquals(1, target.writes)
        assertEquals(listOf("seguridad-auto-20261026-100000.sgbak"), target.files.keys.toList())
        // Written under a temporary name and renamed when complete: a cut copy never has the real name.
        assertEquals(listOf("seguridad-auto-20261026-100000.sgbak.tmp"), target.written)
        assertEquals(listOf<String?>(null), errors) // null: the copy went well.
    }

    @Test fun startingDoesNotCopy() = runTest {
        val s = opened()
        val target = MemoryTarget()
        auto(s, target)
        settle()
        assertTrue(target.files.isEmpty())
        assertTrue(errors.isEmpty())
    }

    @Test fun requestCopiesWithoutAChange() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val a = auto(s, target)
        a.requestOne(folder)
        settle()
        assertEquals(1, target.files.size)
    }

    @Test fun rotationKeepsN() = runTest {
        val s = opened()
        val target = MemoryTarget()
        // Not ours, or not exactly our name: never touched.
        val foreign = listOf(
            "notas.txt",
            "seguridad-boveda-20260101.sgbak",
            "seguridad-auto-2026.sgbak",
            "seguridad-auto-20200101-000000.sgbak.bak",
            "seguridad-auto-20200101-000000 (1).sgbak",
            "xseguridad-auto-20200101-000000.sgbak",
        )
        foreign.forEach { target.files[it] = byteArrayOf(1) }
        auto(s, target, keep = { 3 })
        repeat(5) { i ->
            clock += 60_000
            s.upsert(note("$i"))
            settle()
        }
        val ours = target.files.keys.filter { name.matches(it) }.sorted()
        assertEquals(
            listOf("seguridad-auto-20261026-100300.sgbak", "seguridad-auto-20261026-100400.sgbak", "seguridad-auto-20261026-100500.sgbak"),
            ours,
        )
        foreign.forEach { assertTrue(it, target.files.containsKey(it)) }
        assertTrue(errors.all { it == null })
    }

    /**
     * 2.0, tarea 10, ronda 1 (m-7): «Borrar todo el historial» is a save, so with copies «con cada cambio» it makes a copy
     * without history, and the rotation takes the oldest out, which had it. With the fewest copies Ajustes offers, some
     * copy of before still has the history right after (so the confirmation says they *pueden* keep it), but not every one
     * (so it never says they do).
     */
    @Test fun clearingTheHistoryMayRotateAnOlderCopyOut() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val fewest = app.seguridad.settings.AUTO_BACKUP_KEEP_CHOICES.min()
        auto(s, target, keep = { fewest })
        fun edit(v: Int) = VaultEntry("n", EntryType.NOTE, "Nota", notes = "versión $v", createdAt = 0, updatedAt = v.toLong())
        // Copies of before the clear, each with the history of the note (from its second version on).
        for (v in 1..fewest + 1) {
            clock += 60_000
            assertTrue(s.upsert(edit(v)))
            settle()
        }
        val before = target.files.keys.filter { name.matches(it) }.sorted()
        assertEquals(fewest, before.size)
        assertEquals(1, s.clearAllHistory())
        clock += 60_000
        settle()
        val after = target.files.keys.filter { name.matches(it) }.sorted()
        assertEquals(fewest, after.size)
        assertFalse("The oldest copy with the history is gone", before.first() in after)
        val kept = before.filter { it in after }
        assertTrue("Some copy of before is still there", kept.isNotEmpty())
        // And it does hold the history: restored, the note has its versions.
        val restored = store(tmp.newFolder("restaurada")).apply { load() }
        restored.importReplace(ByteArrayInputStream(target.files.getValue(kept.last())), master.toCharArray())
        assertTrue((restored.state.value as VaultState.Unlocked).entries.single { it.id == "n" }.history.isNotEmpty())
        // The copy made after the clear has none.
        val newest = store(tmp.newFolder("nueva")).apply { load() }
        newest.importReplace(ByteArrayInputStream(target.files.getValue(after.last())), master.toCharArray())
        assertTrue((newest.state.value as VaultState.Unlocked).entries.single { it.id == "n" }.history.isEmpty())
    }

    @Test fun rotationGoesByWhenCopiesWereMadeEvenWithTheClockBack() = runTest {
        val s = opened()
        val target = MemoryTarget()
        auto(s, target, keep = { 3 })
        clock += 4L * 365 * 24 * 3_600_000 // Ahead (2030), then back to the right time.
        repeat(3) { i ->
            clock += 60_000
            s.upsert(note("$i"))
            settle()
        }
        clock = 1_793_008_800_000L
        s.upsert(note("x"))
        settle()
        // The copy just written always stays, then the newest made: the oldest made (the first 2030 one) goes.
        val left = target.files.keys.filter { name.matches(it) }.sorted()
        assertEquals(listOf("seguridad-auto-20261026-100000.sgbak", "seguridad-auto-20301025-100200.sgbak", "seguridad-auto-20301025-100300.sgbak"), left)
    }

    @Test fun filesLeftByAnotherAppWithLaterDatesNeverDisplaceTheRealCopies() = runTest {
        val s = opened()
        val target = MemoryTarget()
        auto(s, target, keep = { 3 })
        repeat(3) { i ->
            clock += 60_000
            s.upsert(note("$i"))
            settle()
        }
        val genuine = target.files.keys.filter { name.matches(it) }.toSet()
        assertEquals(3, genuine.size)
        // Another app that can write to the folder leaves two with the latest possible dates, and a copy of 1.2.0's.
        val planted = listOf("seguridad-auto-99991231-235958.sgbak", "seguridad-auto-99991231-235959.sgbak", "seguridad-auto-20200101-000000.sgbak")
        planted.forEach { target.files[it] = byteArrayOf(1) }
        clock += 60_000
        s.upsert(note("3"))
        settle()
        // Only the oldest real copy went: the planted files neither take the kept places nor get deleted.
        val oldest = genuine.min()
        assertEquals(genuine - oldest + "seguridad-auto-20261026-100400.sgbak" + planted, target.files.keys.toSet())
        assertTrue(errors.all { it == null })
    }

    @Test fun unknownKeepFallsBackToFive() = runTest {
        val s = opened()
        val target = MemoryTarget()
        auto(s, target, keep = { 1 })
        repeat(7) { i ->
            clock += 60_000
            s.upsert(note("$i"))
            settle()
        }
        assertEquals(5, target.files.keys.count { name.matches(it) })
    }

    @Test fun leftoverTemporaryCopiesAreCleaned() = runTest {
        val s = opened()
        val target = MemoryTarget()
        target.files["seguridad-auto-20200101-000000.sgbak.tmp"] = byteArrayOf(1)
        target.files["otra-cosa.sgbak.tmp"] = byteArrayOf(1)
        auto(s, target)
        s.upsert(note("1"))
        settle()
        assertEquals(setOf("otra-cosa.sgbak.tmp", "seguridad-auto-20261026-100000.sgbak"), target.files.keys)
    }

    /**
     * 2.1.2, V-1: a document the provider gives back outside its own folder's authority makes SafBackupTarget.create
     * throw FileNotFoundException before anything is written. The copy then fails with the folder error of always, and
     * no copy is recorded or counted as written.
     */
    @Test fun refusedDocumentFromTheProviderRecordsNoCopy() = runTest {
        val s = opened()
        val target = MemoryTarget()
        auto(s, target)
        target.failWrite = FileNotFoundException()
        s.upsert(note("1"))
        settle()
        assertEquals(AUTO_BACKUP_NO_FOLDER, errors.last())
        assertEquals(null, results.last().writtenAt)
        assertTrue(copies.toString(), copies.isEmpty())
        assertTrue(target.files.keys.toString(), target.files.isEmpty())
        assertTrue(s.state.value is VaultState.Unlocked)
    }

    @Test fun targetErrorReportedNotThrown() = runTest {
        val s = opened()
        s.upsert(note("1"))
        val target = MemoryTarget()
        val a = auto(s, target)

        // Permission revoked.
        target.failWrite = SecurityException("Permission Denial: content://secret/tree")
        clock += 60_000
        s.upsert(note("2"))
        settle()
        assertEquals(AUTO_BACKUP_NO_PERMISSION, errors.last())
        // Folder deleted.
        target.failWrite = FileNotFoundException("/storage/emulated/0/Copias")
        s.upsert(note("3"))
        settle()
        assertEquals(AUTO_BACKUP_NO_FOLDER, errors.last())
        // Full disk halfway through: no partial copy is left behind.
        target.failWrite = null
        target.failAfterBytes = 100
        s.upsert(note("4"))
        settle()
        assertEquals(AUTO_BACKUP_WRITE_FAILED, errors.last())
        assertTrue(target.files.keys.toString(), target.files.isEmpty())
        // Rename refused and the copy written again straight under its name also fails: nothing is left either.
        target.failAfterBytes = null
        target.failRename = UnsupportedOperationException("rename")
        target.renames = false
        target.failAfterBytes = 100
        s.upsert(note("5"))
        settle()
        assertEquals(AUTO_BACKUP_WRITE_FAILED, errors.last())
        assertTrue(target.files.keys.toString(), target.files.isEmpty())
        target.failAfterBytes = null
        target.renames = true
        // Listing fails: reported too.
        target.failRename = null
        target.failList = IllegalStateException("cursor")
        s.upsert(note("6"))
        settle()
        assertEquals(AUTO_BACKUP_FAILED, errors.last())

        // No message carries what the exception said (paths, URIs).
        errors.filterNotNull().forEach { e -> assertFalse(e, e.contains("content://") || e.contains("/storage") || e.contains("cursor")) }
        // The vault is untouched and still open; the next change copies again.
        assertTrue(s.state.value is VaultState.Unlocked)
        assertEquals(6, (s.state.value as VaultState.Unlocked).entries.size)
        target.failList = null
        s.upsert(note("7"))
        settle()
        assertNull(errors.last())
        assertEquals(1, target.files.keys.count { name.matches(it) })

        // A failing copy with no change by the user leaves the vault file byte for byte as it was.
        val vaultBytes = File(tmp.root, "vault.bin").readBytes()
        target.failWrite = IOException("disco lleno")
        clock += 60_000
        a.requestOne(folder)
        settle()
        assertEquals(AUTO_BACKUP_WRITE_FAILED, errors.last())
        assertArrayEquals(vaultBytes, File(tmp.root, "vault.bin").readBytes())
    }

    @Test fun damagedAttachmentLeavesNoCopyAndNamesNothing() = runTest {
        val s = opened()
        s.upsert(note("1"))
        assertTrue(s.addAttachment("1", ByteArrayInputStream(ByteArray(100) { 7 }), "pasaporte-secreto.jpg"))
        File(tmp.root, "att").listFiles()!!.single().writeBytes(ByteArray(140))
        val target = MemoryTarget()
        auto(s, target)
        s.upsert(note("2"))
        settle()
        assertEquals(AUTO_BACKUP_VAULT_PROBLEM, errors.last())
        assertFalse(errors.last()!!.contains("pasaporte"))
        assertTrue(target.files.isEmpty())
    }

    @Test fun noTargetNoWrite() = runTest {
        val s = opened()
        auto(s, null)
        s.upsert(note("1"))
        settle()
        assertTrue(errors.isEmpty())
    }

    @Test fun noVaultNothingWritten() = runTest {
        val s = store().apply { load() }
        val target = MemoryTarget()
        val a = auto(s, target)
        a.requestOne(folder)
        settle()
        assertTrue(target.files.isEmpty())
        assertTrue(errors.isEmpty())
    }

    @Test fun backupIsValidSgbak() = runTest {
        val s = opened()
        s.upsert(note("1"))
        assertTrue(s.addAttachment("1", ByteArrayInputStream(ByteArray(5_000) { it.toByte() }), "foto.jpg"))
        val target = MemoryTarget()
        auto(s, target)
        s.upsert(note("2"))
        settle()
        val copy = target.files.getValue("seguridad-auto-20261026-100000.sgbak")
        assertTrue(isBackup(copy.copyOf(BACKUP_HEAD_BYTES)))
        val read = BackupReader().read(ByteArrayInputStream(copy), File(tmp.root, "read"))
        assertEquals(1, read.attachments.size)

        // It opens on another phone with the master password, attachment included.
        val other = store(File(tmp.root, "otro").apply { mkdirs() }).apply { load() }
        other.importReplace(ByteArrayInputStream(copy), master.toCharArray())
        val entries = (other.state.value as VaultState.Unlocked).entries
        assertEquals(listOf("1", "2"), entries.map { it.id }.sorted())
        val att = entries.first { it.id == "1" }.attachments.single()
        assertArrayEquals(ByteArray(5_000) { it.toByte() }, other.openAttachment("1", att.id))
    }

    @Test fun strayCancellationIsReportedAndCopiesGoOn() = runTest {
        val s = opened()
        val target = MemoryTarget()
        target.failWrite = CancellationException("cancelado")
        auto(s, target)
        s.upsert(note("1"))
        settle()
        // Thrown by the folder, not by cancelling AutoBackup's scope: a failure like any other, not the end of the copies.
        assertEquals(listOf<String?>(AUTO_BACKUP_FAILED), errors)
        target.failWrite = null
        s.upsert(note("2"))
        settle()
        assertNull(errors.last())
        assertEquals(1, target.files.keys.count { name.matches(it) })
    }

    @Test fun lockedVaultCopiesOnlyAfterUnlock() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val a = auto(s, target)
        s.upsert(note("1"))
        s.lock() // Left the app within the 3 s.
        settle()
        assertTrue("Sin copia con la bóveda bloqueada", target.files.isEmpty())
        assertEquals(0, target.writes)
        assertTrue(errors.isEmpty())
        // «Hacer una copia ahora» while locked waits too.
        a.requestOne(folder)
        settle()
        assertTrue(target.files.isEmpty())

        s.unlock(master.toCharArray())
        runCurrent()
        assertEquals(1, target.writes)
        assertEquals(listOf("seguridad-auto-20261026-100000.sgbak"), target.files.keys.toList())
        assertEquals(listOf<String?>(null), errors)

        // Nothing waits any more: locking and opening again makes no other copy.
        s.lock()
        s.unlock(master.toCharArray())
        settle()
        assertEquals(1, target.writes)
    }

    @Test fun changeMasterCopiesAfterTheNextUnlock() = runTest {
        val s = opened()
        s.upsert(note("1"))
        val target = MemoryTarget()
        auto(s, target)
        assertTrue(s.changeMaster("otra-maestra-larga".toCharArray())) // Locks the vault.
        settle()
        assertTrue(target.files.isEmpty())
        s.unlock("otra-maestra-larga".toCharArray())
        runCurrent()
        val copy = target.files.getValue("seguridad-auto-20261026-100000.sgbak")
        val other = store(File(tmp.root, "otro").apply { mkdirs() }).apply { load() }
        other.importReplace(ByteArrayInputStream(copy), "otra-maestra-larga".toCharArray())
        assertEquals(listOf("1"), (other.state.value as VaultState.Unlocked).entries.map { it.id })
    }

    @Test fun damagedOrMissingAttachmentFailsAndKeepsOlderCopies() = runTest {
        val s = opened()
        s.upsert(note("1"))
        assertTrue(s.addAttachment("1", ByteArrayInputStream(ByteArray(100) { 7 }), "foto.jpg"))
        val target = MemoryTarget()
        val a = auto(s, target, keep = { 3 })
        repeat(3) { i ->
            clock += 60_000
            s.upsert(note("n$i"))
            settle()
        }
        val good = target.files.toMap()
        assertEquals(3, good.size)
        assertTrue(errors.all { it == null })

        val att = File(tmp.root, "att").listFiles()!!.single()
        for (damage in listOf<() -> Unit>({ att.writeBytes(ByteArray(140)) }, { att.delete() })) {
            damage()
            repeat(4) { i ->
                clock += 60_000
                s.upsert(note("d$i"))
                settle()
                assertEquals(AUTO_BACKUP_VAULT_PROBLEM, errors.last())
            }
            // Locked and opened again: still checked, still refused.
            s.lock()
            a.requestOne(folder)
            settle()
            s.unlock(master.toCharArray())
            runCurrent()
            assertEquals(AUTO_BACKUP_VAULT_PROBLEM, errors.last())
            // No new file, not even a temporary one, and the good copies are all still there, unchanged.
            assertEquals(good.keys, target.files.keys)
            good.forEach { (n, bytes) -> assertArrayEquals(n, bytes, target.files.getValue(n)) }
        }
    }

    @Test fun anExistingNameIsNeverReplaced() = runTest {
        val s = opened()
        val target = MemoryTarget()
        // A complete copy with the name of now (clock set back), and a cut temporary one with the next second's.
        target.files["seguridad-auto-20261026-100000.sgbak"] = byteArrayOf(1, 2, 3)
        target.files["seguridad-auto-20261026-100001.sgbak.tmp"] = byteArrayOf(9)
        auto(s, target)
        target.failRename = IOException("rename")
        s.upsert(note("1"))
        settle()
        // The rename failed: written again under the next free name, and the older complete copy is still there.
        assertNull(errors.last())
        assertEquals(listOf("seguridad-auto-20261026-100002.sgbak.tmp", "seguridad-auto-20261026-100002.sgbak"), target.written)
        assertArrayEquals(byteArrayOf(1, 2, 3), target.files.getValue("seguridad-auto-20261026-100000.sgbak"))
        // The new copy is the complete one written now, never the cut temporary one. 2.1.2, R-16: that one is from the
        // last 24 hours (it may be another vault's copy being written), so the rotation leaves it.
        assertTrue(isBackup(target.files.getValue("seguridad-auto-20261026-100002.sgbak").copyOf(BACKUP_HEAD_BYTES)))
        assertArrayEquals(byteArrayOf(9), target.files.getValue("seguridad-auto-20261026-100001.sgbak.tmp"))

        target.failRename = null
        s.upsert(note("2"))
        settle()
        assertNull(errors.last())
        // Neither its name nor its temporary name is reused.
        assertEquals("seguridad-auto-20261026-100003.sgbak.tmp", target.written.last())
        assertArrayEquals(byteArrayOf(1, 2, 3), target.files.getValue("seguridad-auto-20261026-100000.sgbak"))
        assertArrayEquals(byteArrayOf(9), target.files.getValue("seguridad-auto-20261026-100001.sgbak.tmp"))
        assertTrue(isBackup(target.files.getValue("seguridad-auto-20261026-100003.sgbak").copyOf(BACKUP_HEAD_BYTES)))
    }

    @Test fun revisionCountsSavedChangesOnly() = runTest {
        val s = store().apply { load() }
        assertEquals(0L, s.revision.value)
        s.create(master.toCharArray())
        assertEquals(1L, s.revision.value)
        s.upsert(note("1"))
        assertEquals(2L, s.revision.value)
        s.lock()
        s.unlock(master.toCharArray()) // Bookkeeping only (the last master check): not a change to copy.
        assertEquals(2L, s.revision.value)
        s.delete("nada", sinceLock = s.lockEpoch) // Nothing removed, but saved: still counts (cheap and safe).
        val afterDelete = s.revision.value
        assertTrue(s.addAttachment("1", ByteArrayInputStream(ByteArray(10)), "a.txt"))
        assertEquals(afterDelete + 1, s.revision.value)
        assertTrue(s.changeMaster("otra-maestra-larga".toCharArray()))
        assertEquals(afterDelete + 2, s.revision.value)
        val copy = java.io.ByteArrayOutputStream()
        s.unlock("otra-maestra-larga".toCharArray())
        s.exportBackup(copy)
        assertEquals(afterDelete + 2, s.revision.value) // Exporting changes nothing.
        s.importReplace(ByteArrayInputStream(copy.toByteArray()), "otra-maestra-larga".toCharArray())
        assertEquals(afterDelete + 3, s.revision.value)
    }

    @Test fun failedSaveDoesNotBumpRevision() = runTest {
        val dir = File(tmp.root, "v").apply { mkdirs() }
        val s = opened(store(dir))
        val before = s.revision.value
        File(dir, "vault.bin.tmp").mkdirs() // The atomic write cannot create its temporary file (works as root too).
        assertTrue(runCatching { s.upsert(note("1")) }.isFailure)
        assertEquals(before, s.revision.value)
    }

    @Test fun providerWithoutRenameGetsTheCopyUnderItsName() = runTest {
        val s = opened()
        val target = MemoryTarget()
        target.renames = false
        auto(s, target)
        s.upsert(note("1"))
        settle()
        assertNull(errors.last())
        // The temporary file is only made to read its flags: the copy is written once, straight under its name.
        assertEquals(listOf("seguridad-auto-20261026-100000.sgbak.tmp", "seguridad-auto-20261026-100000.sgbak"), target.written)
        assertEquals(setOf("seguridad-auto-20261026-100000.sgbak"), target.files.keys)
        assertTrue(isBackup(target.files.getValue("seguridad-auto-20261026-100000.sgbak").copyOf(BACKUP_HEAD_BYTES)))
    }

    @Test fun renameRefusedWritesTheCopyAgainUnderItsName() = runTest {
        val s = opened()
        val target = MemoryTarget()
        target.failRename = UnsupportedOperationException("Rename not supported")
        auto(s, target)
        s.upsert(note("1"))
        settle()
        assertNull(errors.last())
        assertEquals(setOf("seguridad-auto-20261026-100000.sgbak"), target.files.keys)
        val read = BackupReader().read(ByteArrayInputStream(target.files.getValue("seguridad-auto-20261026-100000.sgbak")), File(tmp.root, "read"))
        assertTrue(read.vaultJson.isNotEmpty())
    }

    @Test fun resultNamesTheFolderAndTheTimeOfTheCopy() = runTest {
        val s = opened()
        val target = MemoryTarget()
        auto(s, target)
        s.upsert(note("1"))
        settle()
        val r = results.single()
        assertEquals(FOLDER, r.folder)
        assertEquals(1_793_008_800_000L, r.writtenAt) // The time in its name.
        assertNull(r.error)

        // Another folder chosen: the next result names that one.
        folder = "content://otra/tree/primary%3AOtra"
        s.upsert(note("2"))
        settle()
        assertEquals("content://otra/tree/primary%3AOtra", results.last().folder)

        // Turned off: no copy, nothing to report.
        folder = null
        s.upsert(note("3"))
        settle()
        assertEquals(2, results.size)
    }

    @Test fun oldCopiesNotDeletedStillCountsAsWritten() = runTest {
        val s = opened()
        val target = MemoryTarget()
        auto(s, target, keep = { 3 })
        repeat(3) { i ->
            clock += 60_000
            s.upsert(note("$i"))
            settle()
        }
        target.failDelete = IOException("borrar")
        clock += 60_000
        s.upsert(note("3"))
        settle()
        val r = results.last()
        assertEquals(AUTO_BACKUP_OLD_NOT_DELETED, r.error)
        assertEquals(clock, r.writtenAt) // The copy exists: Ajustes shows its date.
        assertTrue(target.files.containsKey("seguridad-auto-20261026-100400.sgbak"))
        // The one that could not be deleted is still listed as ours, and goes at the next copy.
        target.failDelete = null
        clock += 60_000
        s.upsert(note("4"))
        settle()
        assertNull(errors.last())
        assertEquals(3, target.files.keys.count { name.matches(it) })
        assertEquals(3, copies.size)
    }

    @Test fun failedCopyIsNotWritten() = runTest {
        val s = opened()
        val target = MemoryTarget()
        target.failWrite = IOException("disco lleno")
        auto(s, target)
        s.upsert(note("1"))
        settle()
        assertNull(results.single().writtenAt)
        assertEquals(FOLDER, results.single().folder)
    }

    /** The app closed with a copy waiting (locked, or within the 3 s): the next unlock in a new process makes it. */
    @Test fun changeNotCopiedBeforeTheAppClosedIsCopiedAtTheNextUnlock() = runTest {
        opened().apply { upsert(note("1")) }
        val vaultFile = File(tmp.root, "vault.bin")
        val changedAt = 1_700_000_000_000L
        assertTrue(vaultFile.setLastModified(changedAt))
        lastCopy = changedAt - 60_000 // The last copy is older than the last change.

        val s = store().apply { load() } // A new process: nothing pending in memory.
        val target = MemoryTarget()
        auto(s, target)
        settle()
        assertTrue("Bloqueada: sin copia", target.files.isEmpty())
        s.unlock(master.toCharArray())
        runCurrent()
        assertEquals(1, target.writes)
        assertNull(errors.single())
        // Opening wrote the last master check, but the file keeps the time of the last change.
        assertEquals(changedAt, vaultFile.lastModified())

        // With the copy recorded, opening again copies nothing.
        lastCopy = results.single().writtenAt
        s.lock()
        s.unlock(master.toCharArray())
        settle()
        assertEquals(1, target.writes)
    }

    @Test fun upToDateCopyIsNotRepeatedAtUnlock() = runTest {
        opened().apply { upsert(note("1")) }
        val vaultFile = File(tmp.root, "vault.bin")
        assertTrue(vaultFile.setLastModified(1_700_000_000_000L))
        lastCopy = 1_700_000_000_000L + 1_000 // 3.3 bis: in a later second, as the file's time may have no milliseconds.
        val s = store().apply { load() }
        val target = MemoryTarget()
        auto(s, target)
        s.unlock(master.toCharArray())
        settle()
        assertEquals(0, target.writes)
    }

    /**
     * 3.3 bis (R84, B-1): a change saved 400 ms after the last copy, with a file whose time has no milliseconds: it looks earlier
     * than the copy, and it is not in it.
     */
    @Test fun unCambioDelMismoSegundoQueLaCopiaSeCopia() = runTest {
        opened().apply { upsert(note("1")) }
        val segundo = 1_700_000_000_000L
        val vaultFile = File(tmp.root, "vault.bin")
        assertTrue(vaultFile.setLastModified((segundo + 700) / 1_000 * 1_000))
        assertEquals("reached", segundo, vaultFile.lastModified())
        lastCopy = segundo + 300
        val s = store().apply { load() }
        val target = MemoryTarget()
        auto(s, target)
        s.unlock(master.toCharArray())
        settle()
        assertEquals(1, target.writes)
    }

    @Test fun noCopyYetIsMadeAtUnlock() = runTest {
        opened().apply { upsert(note("1")) }
        lastCopy = null // A folder chosen while locked, and the app closed before the vault was opened.
        val s = store().apply { load() }
        val target = MemoryTarget()
        auto(s, target)
        s.unlock(master.toCharArray())
        runCurrent()
        assertEquals(1, target.writes)
    }

    // ---- «Borrar las copias automáticas anteriores y hacer una nueva» (A6) ----

    /** Three copies made by the app, and the ids it keeps for them. */
    private suspend fun TestScope.threeCopies(s: VaultStore, target: MemoryTarget): Set<String> {
        repeat(3) { i ->
            clock += 60_000
            s.upsert(note("$i"))
            settle()
        }
        val own = target.files.keys.filter { name.matches(it) }.toSet()
        assertEquals(3, own.size)
        assertEquals(3, copies.size)
        return own
    }

    /** Three copies made with the real settings of [settings]; their names. */
    private suspend fun TestScope.threeCopiesInto(s: VaultStore, settings: SettingsStore, target: MemoryTarget): Set<String> {
        repeat(3) { i ->
            clock += 60_000
            s.upsert(note("$i"))
            settle()
        }
        val own = target.files.keys.filter { name.matches(it) }.toSet()
        assertEquals(3, own.size)
        assertEquals(3, settings.settings.value.principal.currentAutoBackupCopies.size)
        return own
    }

    @Test fun replaceOldCopiesDeletesOnlyOwnIds() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val a = auto(s, target)
        val own = threeCopies(s, target)
        // Not ours, though named like a copy (one with the latest possible date, one older): never touched.
        val foreign = listOf("seguridad-auto-99991231-235959.sgbak", "seguridad-auto-20200101-000000.sgbak", "notas.txt")
        foreign.forEach { target.files[it] = byteArrayOf(1) }
        clock += 60_000
        val result = a.replaceOldCopies()
        assertNull(result.error)
        assertEquals(clock, result.writtenAt)
        assertEquals(FOLDER, result.folder)
        // The own copies are gone, the foreign ones stay, and there is one new copy.
        val fresh = "seguridad-auto-20261026-100400.sgbak"
        assertEquals(foreign.toSet() + fresh, target.files.keys.toSet())
        assertTrue(own.none { it in target.files })
        // The list kept in Ajustes holds only the new one.
        assertEquals(1, copies.size)
        assertEquals(result.copies, copies)
        // And it is a copy that opens.
        val other = store(File(tmp.root, "otro").apply { mkdirs() }).apply { load() }
        other.importReplace(ByteArrayInputStream(target.files.getValue(fresh)), master.toCharArray())
        assertEquals(3, (other.state.value as VaultState.Unlocked).entries.size)
    }

    @Test fun replaceOldCopiesLeavesOldOnesWhenTheNewOneFails() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val a = auto(s, target)
        val own = threeCopies(s, target)
        val listed = copies
        target.failAfterBytes = 100 // Full disk halfway through the new copy.
        clock += 60_000
        val result = a.replaceOldCopies()
        assertEquals(AUTO_BACKUP_WRITE_FAILED, result.error)
        assertNull(result.writtenAt)
        // Never zero copies: the old ones are all there, the half-written one is not, and the list is as it was.
        assertEquals(own, target.files.keys.toSet())
        assertEquals(listed, copies)
        assertEquals(AUTO_BACKUP_WRITE_FAILED, errors.last())
    }

    @Test fun replaceOldCopiesThatCannotDeleteKeepsThemOnTheListAndSaysSo() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val a = auto(s, target)
        val own = threeCopies(s, target)
        target.failDelete = IOException("sin permiso")
        clock += 60_000
        val result = a.replaceOldCopies()
        // R-6: asked with the vault open and no request saved, nothing tries them again as a replacement: no promise.
        assertEquals(AUTO_BACKUP_OLD_NOT_DELETED_NO_RETRY, result.error)
        assertEquals(clock, result.writtenAt) // The new copy is there all the same.
        assertEquals(own + "seguridad-auto-20261026-100400.sgbak", target.files.keys.toSet())
        assertEquals(4, copies.size) // The old ones are still ours (listed), never forgotten.
        assertFalse("CR-1: not a replacement while old copies are left", result.replaced)
    }

    /** 3.0, task 3.2: no memory to make the copy: its text, once, nothing deleted, no cut copy, and the request of A6 stays. */
    @Test fun sinMemoriaParaLaCopiaLoDiceUnaVezYNoBorraNinguna() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val settings = SettingsStore(settingsFile(), Dispatchers.Unconfined).apply {
            load()
            updatePrincipal { it.oneTarget(autoBackupUri = FOLDER) }
        }
        val a = persistent(s, settings, target)
        val own = threeCopiesInto(s, settings, target)
        s.lock()
        runCurrent()
        a.replaceOldCopies()
        VaultCrypto.beforeEncode = { throw OutOfMemoryError("test") }
        try {
            // The unlock's own save is bookkeeping: without memory the vault opens all the same.
            s.unlock(master.toCharArray())
            runCurrent()
            assertEquals(AUTO_BACKUP_NO_MEMORY, a.replaceOutcome.value!!.error)
            a.replaceOutcomeShown(a.replaceOutcome.value!!)
            assertEquals(own, target.files.keys.toSet())
            assertTrue(settings.settings.value.principal.autoBackupReplacePending)
            assertEquals(listOf(AUTO_BACKUP_NO_MEMORY), settings.settings.value.principal.autoBackupReplaceTold)
            clock += 60_000
            s.lock()
            s.unlock(master.toCharArray())
            runCurrent()
            assertNull("told once", a.replaceOutcome.value)
        } finally {
            VaultCrypto.beforeEncode = {}
        }
        assertEquals(own, target.files.keys.toSet())
    }

    /**
     * 3.0, task 3.3 (R88, T3): from the moment the copy is in its folder, a failure outside the rotation never says that there is
     * none: it is on the list, with its time (or A6 would never delete it), and what is said is that the old ones stay.
     */
    @Test fun conLaCopiaEscritaNuncaDiceQueNoHay() = runTest {
        val fallos = listOf(OutOfMemoryError("test"), IllegalStateException("test"), StackOverflowError("test"), CancellationException("test"))
        for (fallo in fallos) for (caso in listOf("normal", "A6", "A6, request saved")) {
            val que = "$fallo, $caso"
            clock = 1_793_008_800_000L
            results.clear()
            errors.clear()
            copies = emptyList()
            request = BackupTargetSettings(FOLDER, 5, BackupSchedule.ON_CHANGE)
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget()
            var own = emptySet<String>()
            var falla = false
            // R89 (T-4): a normal copy only says that the old ones stay if there was one too many, so it keeps as many as are listed.
            val guardar = if (caso == "normal") 3 else 5
            val a = auto(s, target, keep = {
                // The first reading of Ajustes with the new copy already in the folder.
                if (falla && target.files.keys.any { name.matches(it) && it !in own }) {
                    falla = false
                    throw fallo
                }
                guardar
            })
            own = threeCopies(s, target)
            clock += 60_000
            when (caso) {
                "normal" -> {
                    falla = true
                    s.upsert(note("x"))
                    settle()
                }
                "A6" -> {
                    falla = true
                    a.replaceOldCopies()
                }
                else -> {
                    s.lock()
                    runCurrent()
                    a.replaceOldCopies()
                    falla = true
                    s.unlock(master.toCharArray())
                    runCurrent()
                }
            }
            assertFalse("$que: reached", falla)
            val r = results.last()
            assertEquals(que, if (caso == "A6") AUTO_BACKUP_OLD_NOT_DELETED_NO_RETRY else AUTO_BACKUP_OLD_NOT_DELETED, r.error)
            assertEquals(que, clock, r.writtenAt)
            assertFalse(que, r.replaced)
            assertEquals(que, own.size + 1, target.files.size)
            assertEquals("$que: every one on the list", target.list(AUTO_BACKUP_PREFIX).map { it.id }.toSet(), copies.toSet())
            assertEquals(que, caso == "A6, request saved", replaceFlag)
            // So A6 deletes it later, with the others.
            clock += 60_000
            assertNull(que, a.replaceOldCopies().error)
            assertEquals(que, 1, target.files.size)
        }
    }

    /** The same with Ajustes unreadable for the rest of that copy: it is added to the list Ajustes has, never to one read before (R89-4). */
    @Test fun sinPoderLeerLosAjustesLaCopiaEscritaSeApunta() = runTest {
        for (fallo in listOf(OutOfMemoryError("test"), IllegalStateException("test"))) {
            clock = 1_793_008_800_000L
            results.clear()
            copies = emptyList()
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget()
            var own = emptySet<String>()
            var falla = false
            val a = auto(s, target, keep = { if (falla && target.files.keys.any { name.matches(it) && it !in own }) throw fallo else 5 })
            own = threeCopies(s, target)
            clock += 60_000
            falla = true
            a.replaceOldCopies()
            falla = false
            assertEquals("$fallo: it promises nothing", AUTO_BACKUP_OLD_NOT_DELETED_NO_RETRY, results.last().error)
            assertEquals("$fallo", clock, results.last().writtenAt)
            assertEquals("$fallo", target.list(AUTO_BACKUP_PREFIX).map { it.id }.toSet(), copies.toSet())
            assertEquals("$fallo", 4, copies.size)
        }
    }

    /** With the master changed, or the vault replaced, while it was written: as without the failure. */
    @Test fun conLaCopiaEscritaDeLaMaestraDeAntesOLaBovedaDeAntesComoHoy() = runTest {
        for (importa in listOf(false, true)) {
            clock = 1_793_008_800_000L
            results.clear()
            errors.clear()
            copies = emptyList()
            val s = opened(store(tmp.newFolder()))
            val export = s.exportText()!!
            val target = MemoryTarget()
            var own = emptySet<String>()
            var falla = false
            val a = auto(s, target, keep = { if (falla && target.files.keys.any { name.matches(it) && it !in own }) throw OutOfMemoryError("test") else 5 })
            own = threeCopies(s, target)
            val listadas = copies
            clock += 60_000
            target.failDelete = IOException("no")
            target.onWrite = {
                kotlinx.coroutines.runBlocking { if (importa) s.importReplace(export, master.toCharArray()) else s.changeMaster("otra-maestra-de-prueba".toCharArray()) }
            }
            falla = true
            a.requestOne(folder)
            settle()
            falla = false
            val r = results.first { it.writtenAt == clock || it.writtenAt == null }
            assertNull("$importa", r.error)
            assertEquals("$importa", clock, r.writtenAt)
            if (importa) {
                assertNull("of the vault of before: never listed", r.copies)
                assertEquals(listadas, copies)
            } else {
                assertEquals("under the password of before: listed", 4, copies.size)
            }
        }
    }

    /**
     * R89, M-2 and B-1: the vault is replaced, or its master changed, after the copy was looked at, and then something fails. Of
     * the vault of before, it is not listed (CADENAS-3); under the password of before, it is, as one that the folder did
     * not let delete, without asking the folder again.
     */
    @Test fun siCambiaLaBovedaOLaMaestraYLuegoFallaSeApuntaLoCierto() = runTest {
        for (fallo in listOf(OutOfMemoryError("test"), IllegalStateException("test"))) for (importa in listOf(true, false)) for (a6 in listOf(false, true)) {
            val que = "$fallo, import: $importa, A6: $a6"
            clock = 1_793_008_800_000L
            results.clear()
            errors.clear()
            copies = emptyList()
            request = BackupTargetSettings(FOLDER, 5, BackupSchedule.ON_CHANGE)
            val s = opened(store(tmp.newFolder()))
            val export = s.exportText()!!
            val target = MemoryTarget()
            var own = emptySet<String>()
            var falla = false
            var listados = 0
            val dichas = ArrayList<String>()
            val a = auto(s, target, onOldPasswordCopy = { _, id -> dichas += id }, keep = {
                // The first reading of Ajustes with the new copy already in the folder and looked at.
                if (falla && target.files.keys.any { name.matches(it) && it !in own }) {
                    falla = false
                    kotlinx.coroutines.runBlocking {
                        if (importa) s.importReplace(export, master.toCharArray()) else assertTrue(s.changeMaster("otra-maestra-de-prueba".toCharArray()))
                    }
                    listados = target.listCount
                    throw fallo
                }
                5
            })
            own = threeCopies(s, target)
            val listadas = copies
            clock += 60_000
            if (a6) {
                s.lock()
                runCurrent()
                a.replaceOldCopies()
                falla = true
                s.unlock(master.toCharArray())
                runCurrent()
            } else {
                falla = true
                a.requestOne(folder)
                settle()
            }
            assertFalse("$que: reached", falla)
            val r = results.first { it.writtenAt == clock || it.writtenAt == null && !it.replaceRequested }
            assertEquals(que, clock, r.writtenAt)
            assertEquals(que, if (a6) AUTO_BACKUP_OLD_NOT_DELETED else null, r.error)
            assertFalse(que, r.replaced)
            val nueva = target.list(AUTO_BACKUP_PREFIX).single { it.name == "seguridad-auto-20261026-100400.sgbak" }.id
            if (importa) {
                assertNull(que, r.copies)
                assertFalse("$que: never listed", nueva in copies)
                assertTrue(que, dichas.isEmpty())
            } else {
                assertEquals("$que: the folder is not asked again", listados + 1, target.listCount) // The one of this test.
                assertEquals("$que: listed, the last one", listadas + nueva, copies)
                assertEquals("$que: told to the dialog", listOf(nueva), dichas)
                if (a6) assertEquals("$que: with those of the request", listadas + nueva, request.replaceTargets)
            }
            assertEquals(que, a6, replaceFlag)
        }
    }

    /** R89, B-1: a folder that throws an [Error] while the copy under the password of before is deleted never closes the app. */
    @Test fun unErrorDeLaCarpetaAlBorrarLaDeLaMaestraDeAntesNoSale() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val a = auto(s, target)
        threeCopies(s, target)
        val listadas = copies
        clock += 60_000
        results.clear()
        target.failDelete = StackOverflowError("test")
        target.onWrite = { kotlinx.coroutines.runBlocking { assertTrue(s.changeMaster("otra-maestra-de-prueba".toCharArray())) } }
        a.requestOne(folder)
        settle()
        val r = results.single()
        assertNull(r.error)
        assertEquals(clock, r.writtenAt)
        assertEquals(listadas, copies.dropLast(1))
        assertEquals(target.list(AUTO_BACKUP_PREFIX).map { it.id }.toSet(), copies.toSet())
    }

    /** R89-6: the copy under the password of before was deleted, and then something fails: it counts as not made (O-3). */
    @Test fun siYaSeBorroLaDeLaMaestraDeAntesCuentaComoNoHecha() = runTest {
        for (fallo in listOf(OutOfMemoryError("test"), IllegalStateException("test"))) {
            clock = 1_793_008_800_000L
            copies = emptyList()
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget()
            val a = auto(s, target)
            threeCopies(s, target)
            val listadas = copies
            clock += 60_000
            results.clear()
            var alcanzado = false
            var armado = false
            // Right after the delete, the target is noted as waiting for the unlock: that is what fails.
            AutoBackup::class.java.getDeclaredField("pending").apply { isAccessible = true }.set(
                a,
                object : HashSet<String>() {
                    override fun add(element: String): Boolean {
                        if (armado) {
                            armado = false
                            alcanzado = true
                            throw fallo
                        }
                        return super.add(element)
                    }
                },
            )
            target.onWrite = {
                kotlinx.coroutines.runBlocking { assertTrue(s.changeMaster("otra-maestra-de-prueba".toCharArray())) }
                armado = true
            }
            a.requestOne(folder)
            settle()
            assertTrue("$fallo: reached", alcanzado)
            assertEquals("$fallo: it is gone", listadas.toSet(), target.list(AUTO_BACKUP_PREFIX).map { it.id }.toSet())
            val r = results.single()
            assertNull("$fallo: without its time", r.writtenAt)
            assertNull("$fallo", r.copies)
            assertEquals("$fallo: not listed", listadas, copies)
        }
    }

    /** R89, M-2: with a request saved and Ajustes unreadable for the whole attempt, it promises nothing, and the copy is listed. */
    @Test fun sinPoderLeerLosAjustesConLaPeticionGuardadaNoPrometeNada() = runTest {
        for (fallo in listOf(OutOfMemoryError("test"), IllegalStateException("test"))) {
            clock = 1_793_008_800_000L
            results.clear()
            copies = emptyList()
            request = BackupTargetSettings(FOLDER, 5, BackupSchedule.ON_CHANGE)
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget()
            var own = emptySet<String>()
            var falla = false
            var veces = 0
            val a = auto(s, target, keep = {
                if (falla && results.none { it.writtenAt == clock } && target.files.keys.any { name.matches(it) && it !in own }) {
                    veces++
                    throw fallo
                }
                5
            })
            own = threeCopies(s, target)
            clock += 60_000
            s.lock()
            runCurrent()
            a.replaceOldCopies()
            falla = true
            s.unlock(master.toCharArray())
            runCurrent()
            falla = false
            assertTrue("$fallo: every reading failed ($veces)", veces > 2)
            val r = results.last()
            assertEquals("$fallo", clock, r.writtenAt)
            assertEquals("$fallo: it promises nothing", AUTO_BACKUP_OLD_NOT_DELETED_NO_RETRY, r.error)
            assertEquals("$fallo", target.list(AUTO_BACKUP_PREFIX).map { it.id }.toSet(), copies.toSet())
            assertEquals("$fallo", 4, copies.size)
            assertTrue("$fallo: the request stays", replaceFlag)
        }
    }

    /** R89, B-2: the old ones are gone and only then Ajustes cannot be read: they were replaced, and that is what is said. */
    @Test fun siYaSeBorraronLasViejasNoDiceQueNoSePudo() = runTest {
        for (fallo in listOf(OutOfMemoryError("test"), IllegalStateException("test"))) {
            clock = 1_793_008_800_000L
            results.clear()
            copies = emptyList()
            request = BackupTargetSettings(FOLDER, 5, BackupSchedule.ON_CHANGE)
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget()
            var own = emptySet<String>()
            var falla = false
            val a = auto(s, target, keep = {
                if (falla && own.none { it in target.files }) {
                    falla = false
                    throw fallo
                }
                5
            })
            own = threeCopies(s, target)
            clock += 60_000
            s.lock()
            runCurrent()
            a.replaceOldCopies()
            falla = true
            s.unlock(master.toCharArray())
            runCurrent()
            assertFalse("$fallo: reached", falla)
            val r = results.last()
            assertNull("$fallo", r.error)
            assertTrue("$fallo", r.replaced)
            assertFalse("$fallo: the request is done", replaceFlag)
            assertEquals("$fallo", 1, copies.size)
        }
    }

    /** R89-1: the copy listed turns out to be under the password of before, and noting it with the request finds no memory. */
    @Test fun sinMemoriaAlSumarlaALaPeticionSeDiceIgual() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val dichas = ArrayList<String>()
        var req = BackupTargetSettings(FOLDER, 5, BackupSchedule.ON_CHANGE)
        var cambia = false
        var alcanzado = false
        val a = oneTargetBackup(
            s, folder = { FOLDER }, open = { target }, backgroundScope, now = { clock }, lastCopyAt = { lastCopy }, copies = { req.copies },
            replacePending = { req.replacePending }, replaceTargets = { req.replaceTargets },
            onResult = { r ->
                if (cambia) {
                    cambia = false
                    assertTrue(s.changeMaster("otra-maestra-de-prueba".toCharArray()))
                    req = req.withResult(r).copy(replacePending = true, replaceTargets = listOf("otra"))
                    alcanzado = true
                } else if (alcanzado) {
                    throw OutOfMemoryError("test")
                } else {
                    req = req.withResult(r)
                }
            },
            zone = ZoneOffset.UTC, onOldPasswordCopy = { _, id -> dichas += id },
        )
        runCurrent()
        cambia = true
        a.requestOne(FOLDER)
        settle()
        assertTrue("reached", alcanzado)
        assertEquals(1, req.copies.size)
        assertEquals("told to the dialog all the same", req.copies, dichas)
    }

    /** Re-review of 3.3: something fails after the copy, and the master changes while it is being listed: it is still looked at again. */
    @Test fun siFallaTrasLaCopiaYLaMaestraCambiaAlApuntarlaSeDice() = runTest {
        for (fallo in listOf(OutOfMemoryError("test"), IllegalStateException("test"))) {
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget()
            val dichas = ArrayList<String>()
            var req = BackupTargetSettings(FOLDER, 5, BackupSchedule.ON_CHANGE)
            var falla = false
            var cambia = false
            val a = oneTargetBackup(
                s, folder = { FOLDER }, open = { target }, backgroundScope, now = { clock }, lastCopyAt = { lastCopy }, copies = { req.copies },
                keep = {
                    if (falla && target.files.keys.any(name::matches)) {
                        falla = false
                        throw fallo
                    }
                    5
                },
                replacePending = { req.replacePending }, replaceTargets = { req.replaceTargets },
                onResult = { r ->
                    req = req.withResult(r)
                    if (cambia) {
                        cambia = false
                        assertTrue(s.changeMaster("otra-maestra-de-prueba".toCharArray()))
                        req = req.copy(replacePending = true, replaceTargets = listOf("otra"))
                    }
                },
                zone = ZoneOffset.UTC, onOldPasswordCopy = { _, id -> dichas += id },
            )
            runCurrent()
            falla = true
            cambia = true
            a.requestOne(FOLDER)
            settle()
            assertFalse("$fallo: reached", falla || cambia)
            assertEquals("$fallo", 1, req.copies.size)
            assertEquals("$fallo: told to the dialog", req.copies, dichas)
            assertEquals("$fallo: with those of the request", listOf("otra") + req.copies, req.replaceTargets)
        }
    }

    /** Re-review of 3.3: the same change of master, with Ajustes unreadable right after listing the copy: told all the same. */
    @Test fun sinPoderLeerLaPeticionTrasApuntarlaSeDiceIgual() = runTest {
        for (fallo in listOf(OutOfMemoryError("test"), IllegalStateException("test"))) {
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget()
            val dichas = ArrayList<String>()
            var req = BackupTargetSettings(FOLDER, 5, BackupSchedule.ON_CHANGE)
            var cambia = false
            var falla = false
            val a = oneTargetBackup(
                s, folder = { FOLDER }, open = { target }, backgroundScope, now = { clock }, lastCopyAt = { lastCopy }, copies = { req.copies },
                replacePending = {
                    if (falla) {
                        falla = false
                        throw fallo
                    }
                    req.replacePending
                },
                replaceTargets = { req.replaceTargets },
                onResult = { r ->
                    req = req.withResult(r)
                    if (cambia) {
                        cambia = false
                        assertTrue(s.changeMaster("otra-maestra-de-prueba".toCharArray()))
                        falla = true
                    }
                },
                zone = ZoneOffset.UTC, onOldPasswordCopy = { _, id -> dichas += id },
            )
            runCurrent()
            cambia = true
            a.requestOne(FOLDER)
            settle()
            assertFalse("$fallo: reached", falla || cambia)
            assertEquals("$fallo", 1, req.copies.size)
            assertEquals("$fallo: told to the dialog", req.copies, dichas)
        }
    }

    /** 3.0, task 3.2: with the copy already made, no memory while the old ones go is as a folder that refuses: never «no copy». */
    @Test fun sinMemoriaAlBorrarLasViejasLaCopiaNuevaEstaHecha() = runTest {
        for (alListar in listOf(false, true)) {
            clock = 1_793_008_800_000L
            results.clear()
            copies = emptyList()
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget()
            val a = auto(s, target)
            val own = threeCopies(s, target)
            if (alListar) {
                target.failListAt = target.listCount // The rotation's: the name comes from [nombres].
                target.failListWith = { OutOfMemoryError("test") }
            } else {
                target.failDelete = OutOfMemoryError("test")
            }
            clock += 60_000
            val result = a.replaceOldCopies()
            assertEquals("$alListar", AUTO_BACKUP_OLD_NOT_DELETED_NO_RETRY, result.error)
            assertEquals("$alListar", clock, result.writtenAt)
            assertEquals("$alListar", own.size + 1, target.files.size)
            assertEquals("$alListar", 4, copies.size)
            assertFalse(result.replaced)
        }
    }

    @Test fun replaceOldCopiesWhileLockedWaitsForTheNextUnlock() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val a = auto(s, target)
        val own = threeCopies(s, target)
        // As after «Cambiar contraseña maestra»: the vault is locked.
        s.lock()
        runCurrent()
        clock += 60_000
        val result = a.replaceOldCopies()
        assertEquals(AUTO_BACKUP_REPLACE_WAITS, result.error)
        assertNull(result.writtenAt)
        assertTrue("The request is kept (persisted) until it is done", replaceFlag)
        assertEquals(own, target.files.keys.toSet()) // Nothing deleted, nothing written yet.
        s.unlock(master.toCharArray())
        runCurrent()
        assertEquals(setOf("seguridad-auto-20261026-100400.sgbak"), target.files.keys.toSet())
        assertEquals(1, copies.size)
        assertFalse("Cleared once the new copy is recorded", replaceFlag)
        // It was asked for once: the next copy after a change is a normal one and the new copy stays.
        clock += 60_000
        s.upsert(note("x"))
        settle()
        assertEquals(2, target.files.size)
    }

    /** The settings file of "the phone", which a restart reads again. */
    private fun settingsFile() = File(tmp.root, "settings.json")

    /** An AutoBackup over [s] that keeps its results in [settings] (the real ones, on disk), as the app does. */
    private fun TestScope.persistent(s: VaultStore, settings: SettingsStore, target: MemoryTarget): AutoBackup {
        val a = oneTargetBackup(
            s,
            folder = { settings.settings.value.principal.autoBackupUri },
            open = { target },
            backgroundScope,
            now = { clock },
            keep = { 5 },
            lastCopyAt = { Long.MAX_VALUE },
            copies = { settings.settings.value.principal.currentAutoBackupCopies },
            replacePending = { settings.settings.value.principal.autoBackupReplacePending },
            replaceTargets = { settings.settings.value.principal.autoBackupReplaceTargets },
            replaceTold = { settings.settings.value.principal.autoBackupReplaceTold },
            onResult = { r -> settings.updatePrincipal { it.withAutoBackupResult(r) } },
            zone = ZoneOffset.UTC,
        )
        return a.also { runCurrent() }
    }

    @Test fun aReplacementAskedWhileLockedSurvivesARestartAndRunsAtTheNextUnlock() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val settings1 = SettingsStore(settingsFile(), Dispatchers.Unconfined).apply {
            load()
            updatePrincipal { it.oneTarget(autoBackupUri = FOLDER) }
        }
        val a = persistent(s, settings1, target)
        val own = threeCopiesInto(s, settings1, target)
        s.lock() // As after «Cambiar contraseña maestra».
        runCurrent()
        clock += 60_000
        assertEquals(AUTO_BACKUP_REPLACE_WAITS, a.replaceOldCopies().error)
        assertTrue(settings1.settings.value.principal.autoBackupReplacePending)
        assertEquals(own, target.files.keys.toSet())

        // The process dies: a new settings store and a new AutoBackup read what is on disk.
        val settings2 = SettingsStore(settingsFile(), Dispatchers.Unconfined).apply { load() }
        assertTrue("Persisted", settings2.settings.value.principal.autoBackupReplacePending)
        val s2 = store().apply { load() }
        val a2 = persistent(s2, settings2, target)
        s2.unlock(master.toCharArray())
        runCurrent()
        assertEquals(setOf("seguridad-auto-20261026-100400.sgbak"), target.files.keys.toSet())
        assertEquals(1, settings2.settings.value.principal.currentAutoBackupCopies.size)
        assertFalse(settings2.settings.value.principal.autoBackupReplacePending)
        assertFalse("Saved too", SettingsStore(settingsFile(), Dispatchers.Unconfined).apply { load() }.settings.value.principal.autoBackupReplacePending)
        // The outcome waits (in the object, not in a screen) until it has been shown, then it is gone.
        assertNull(a2.replaceOutcome.value!!.error)
        a2.replaceOutcomeShown(a2.replaceOutcome.value!!)
        assertNull(a2.replaceOutcome.value)
    }

    @Test fun theReplacementStaysAskedWhileTheNewCopyFailsAndIsClearedOnlyAfterItWorks() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val settings = SettingsStore(settingsFile(), Dispatchers.Unconfined).apply {
            load()
            updatePrincipal { it.oneTarget(autoBackupUri = FOLDER) }
        }
        val a = persistent(s, settings, target)
        val own = threeCopiesInto(s, settings, target)
        s.lock()
        runCurrent()
        a.replaceOldCopies()
        assertTrue(settings.settings.value.principal.autoBackupReplacePending)

        // The next unlock cannot write the copy: the old ones stay, the request stays, the error is recorded and told.
        target.failAfterBytes = 100
        clock += 60_000
        s.unlock(master.toCharArray())
        runCurrent()
        assertEquals(own, target.files.keys.toSet())
        assertTrue(settings.settings.value.principal.autoBackupReplacePending)
        assertEquals(AUTO_BACKUP_WRITE_FAILED, settings.settings.value.principal.lastAutoBackupError)
        assertEquals(own.size, settings.settings.value.principal.currentAutoBackupCopies.size)
        assertEquals(AUTO_BACKUP_WRITE_FAILED, a.replaceOutcome.value!!.error)
        a.replaceOutcomeShown(a.replaceOutcome.value!!)

        // Locked and opened again with room: it works, and only then is the request cleared.
        target.failAfterBytes = null
        s.lock()
        runCurrent()
        clock += 60_000
        s.unlock(master.toCharArray())
        runCurrent()
        assertEquals(setOf("seguridad-auto-20261026-100500.sgbak"), target.files.keys.toSet())
        assertFalse(settings.settings.value.principal.autoBackupReplacePending)
        assertNull(settings.settings.value.principal.lastAutoBackupError)
        assertNull(a.replaceOutcome.value!!.error)
    }

    // CR-1: a replacement whose old copies could not all be deleted is not done: the request stays and the next copy retries.
    @Test fun aReplacementThatCouldNotDeleteTheOldCopiesStaysAskedAndIsRetried() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val settings = SettingsStore(settingsFile(), Dispatchers.Unconfined).apply {
            load()
            updatePrincipal { it.oneTarget(autoBackupUri = FOLDER) }
        }
        val a = persistent(s, settings, target)
        val own = threeCopiesInto(s, settings, target)
        s.lock() // As after «Cambiar contraseña maestra».
        runCurrent()
        a.replaceOldCopies()
        assertTrue(settings.settings.value.principal.autoBackupReplacePending)

        // The unlock writes the new copy, but the provider refuses every deletion.
        target.failDelete = IOException("sin permiso")
        clock += 60_000
        s.unlock(master.toCharArray())
        runCurrent()
        val first = "seguridad-auto-20261026-100400.sgbak"
        assertEquals(own + first, target.files.keys.toSet())
        assertTrue("The request stays: the old copies (old password) are still there", settings.settings.value.principal.autoBackupReplacePending)
        assertTrue("And it survives a restart", SettingsStore(settingsFile(), Dispatchers.Unconfined).apply { load() }.settings.value.principal.autoBackupReplacePending)
        assertEquals(AUTO_BACKUP_OLD_NOT_DELETED, settings.settings.value.principal.lastAutoBackupError)
        assertEquals(AUTO_BACKUP_OLD_NOT_DELETED, a.replaceOutcome.value!!.error) // Told.
        assertFalse(a.replaceOutcome.value!!.replaced)
        a.replaceOutcomeShown(a.replaceOutcome.value!!)

        // A provider that keeps refusing: each copy retries, none is told again (one notice for the same outcome).
        repeat(2) { i ->
            clock += 60_000
            s.upsert(note("r$i"))
            settle()
            assertNull(a.replaceOutcome.value)
            assertTrue(settings.settings.value.principal.autoBackupReplacePending)
        }

        // The provider lets it delete again: the next copy deletes the old ones, and only then is the request done. The
        // copies made since the request (new password) follow «Copias que guardar» (M4).
        target.failDelete = null
        clock += 60_000
        s.upsert(note("ok"))
        settle()
        assertEquals((4..7).map { "seguridad-auto-20261026-10%02d00.sgbak".format(it) }.toSet(), target.files.keys.toSet())
        assertFalse(settings.settings.value.principal.autoBackupReplacePending)
        assertNull(settings.settings.value.principal.lastAutoBackupError)
        assertEquals(4, settings.settings.value.principal.currentAutoBackupCopies.size)
        assertNull(a.replaceOutcome.value!!.error)
        assertTrue(a.replaceOutcome.value!!.replaced)
    }

    // CR-1: the rotation itself failing (the folder could not be listed after the copy) does not count as replaced either.
    @Test fun aReplacementWhoseRotationThrowsStaysAsked() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val settings = SettingsStore(settingsFile(), Dispatchers.Unconfined).apply {
            load()
            updatePrincipal { it.oneTarget(autoBackupUri = FOLDER) }
        }
        val a = persistent(s, settings, target)
        val own = threeCopiesInto(s, settings, target)
        s.lock()
        runCurrent()
        a.replaceOldCopies()
        // copyTo asks for the names, and rotate for the list: it throws the three times it is asked for.
        target.failListAt = target.listCount
        target.failListTimes = 3
        clock += 60_000
        s.unlock(master.toCharArray())
        esperaLasListas()
        assertEquals(own + "seguridad-auto-20261026-100400.sgbak", target.files.keys.toSet())
        assertTrue(settings.settings.value.principal.autoBackupReplacePending)
        assertEquals(AUTO_BACKUP_OLD_NOT_DELETED, a.replaceOutcome.value!!.error)
        // Retried at the next unlock, and done.
        s.lock()
        runCurrent()
        clock += 60_000
        s.unlock(master.toCharArray())
        runCurrent()
        // The old ones went; the copy made since the request stays (M4).
        assertEquals(setOf("seguridad-auto-20261026-100400.sgbak", "seguridad-auto-20261026-100500.sgbak"), target.files.keys.toSet())
        assertFalse(settings.settings.value.principal.autoBackupReplacePending)
    }

    @Test fun aFolderThatKeepsFailingDoesNotOpenTheOutcomeAgainAndTheSuccessIsToldOnce() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val settings = SettingsStore(settingsFile(), Dispatchers.Unconfined).apply {
            load()
            updatePrincipal { it.oneTarget(autoBackupUri = FOLDER) }
        }
        val a = persistent(s, settings, target)
        threeCopiesInto(s, settings, target)
        s.lock()
        runCurrent()
        a.replaceOldCopies()
        target.failAfterBytes = 100
        s.unlock(master.toCharArray())
        runCurrent()
        assertEquals(AUTO_BACKUP_WRITE_FAILED, a.replaceOutcome.value!!.error) // Told once, after the unlock.
        a.replaceOutcomeShown(a.replaceOutcome.value!!)
        // Copies after edits retry the replacement and fail the same way: nothing opens again.
        repeat(3) { i ->
            clock += 60_000
            s.upsert(note("f$i"))
            settle()
            assertNull(a.replaceOutcome.value)
        }
        assertTrue(settings.settings.value.principal.autoBackupReplacePending)
        // It works at last, from a copy after an edit: that success is told, once.
        target.failAfterBytes = null
        clock += 60_000
        s.upsert(note("ok"))
        settle()
        assertNull(a.replaceOutcome.value!!.error)
        assertFalse(settings.settings.value.principal.autoBackupReplacePending)
        a.replaceOutcomeShown(a.replaceOutcome.value!!)
        clock += 60_000
        s.upsert(note("after"))
        settle()
        assertNull("Dismissed: it does not come back", a.replaceOutcome.value)
        assertEquals(2, target.files.keys.count { name.matches(it) }) // Normal rotation again: no replacement.
    }

    /** Settings on disk with the copies on, an AutoBackup over them, and three copies made: for the M2 to M4 tests. */
    private suspend fun TestScope.persistentWithThree(keep: Int = 5): Triple<VaultStore, SettingsStore, Pair<MemoryTarget, AutoBackup>> {
        val s = opened()
        val target = MemoryTarget()
        val settings = SettingsStore(settingsFile(), Dispatchers.Unconfined).apply {
            load()
            updatePrincipal { it.oneTarget(autoBackupUri = FOLDER, autoBackupKeep = keep) }
        }
        val a = persistent(s, settings, target)
        threeCopiesInto(s, settings, target)
        return Triple(s, settings, target to a)
    }

    // M2: with the request kept, failures that alternate are each told once per request, not once per alternation.
    @Test fun alternatingFailuresAreEachToldOncePerRequest() = runTest {
        val (s, settings, ta) = persistentWithThree()
        val (target, a) = ta
        s.lock()
        runCurrent()
        a.replaceOldCopies()
        val told = mutableListOf<String?>()
        suspend fun TestScope.attempt(deletes: Boolean, writes: Boolean) {
            target.failDelete = if (deletes) null else IOException("sin permiso")
            target.failAfterBytes = if (writes) null else 100
            clock += 60_000
            s.lock()
            runCurrent()
            s.unlock(master.toCharArray())
            runCurrent()
            told += a.replaceOutcome.value?.error
            a.replaceOutcome.value?.let(a::replaceOutcomeShown)
        }
        attempt(deletes = false, writes = true) // Written, old copies left.
        attempt(deletes = true, writes = false) // Offline: nothing written.
        attempt(deletes = false, writes = true)
        attempt(deletes = true, writes = false)
        attempt(deletes = false, writes = true)
        assertEquals(listOf(AUTO_BACKUP_OLD_NOT_DELETED, AUTO_BACKUP_WRITE_FAILED, null, null, null), told)
        assertTrue(settings.settings.value.principal.autoBackupReplacePending)
        assertEquals(listOf(AUTO_BACKUP_OLD_NOT_DELETED, AUTO_BACKUP_WRITE_FAILED), settings.settings.value.principal.autoBackupReplaceTold)
        // The success is told, once, and ends the request with what it told.
        attempt(deletes = true, writes = true)
        assertEquals(null, told.last()) // Its error is null: told as a success.
        assertFalse(settings.settings.value.principal.autoBackupReplacePending)
        assertEquals(emptyList<String>(), settings.settings.value.principal.autoBackupReplaceTold)
        assertNull(settings.settings.value.principal.autoBackupReplaceTargets)
    }

    // M2: what was told is saved with the request, so a restart does not open the same failure again.
    @Test fun aFailureAlreadyToldIsNotToldAgainAfterARestart() = runTest {
        val (s, settings, ta) = persistentWithThree()
        val (target, a) = ta
        s.lock()
        runCurrent()
        a.replaceOldCopies()
        target.failDelete = IOException("sin permiso")
        clock += 60_000
        s.unlock(master.toCharArray())
        runCurrent()
        assertEquals(AUTO_BACKUP_OLD_NOT_DELETED, a.replaceOutcome.value!!.error)

        // Cold start: the process died (the dialog was never even closed); everything is read again from disk.
        val settings2 = SettingsStore(settingsFile(), Dispatchers.Unconfined).apply { load() }
        assertEquals(listOf(AUTO_BACKUP_OLD_NOT_DELETED), settings2.settings.value.principal.autoBackupReplaceTold)
        val s2 = store().apply { load() }
        val a2 = persistent(s2, settings2, target)
        clock += 60_000
        s2.unlock(master.toCharArray())
        runCurrent()
        assertNull("Same failure, same request: not told again", a2.replaceOutcome.value)
        assertTrue(settings2.settings.value.principal.autoBackupReplacePending)
        // A different failure is still told, once.
        target.failAfterBytes = 100
        clock += 60_000
        s2.upsert(note("x"))
        settle()
        assertEquals(AUTO_BACKUP_WRITE_FAILED, a2.replaceOutcome.value!!.error)
    }

    // M3: a leftover temporary copy that cannot be deleted keeps the request (it may be a complete copy under the old
    // password); the request is done once it goes.
    @Test fun anUndeletableLeftoverTemporaryCopyKeepsTheRequest() = runTest {
        val (s, settings, ta) = persistentWithThree()
        val (target, a) = ta
        // 2.1.2, R-16: more than 24 hours old, so a leftover the rotation deletes (a newer one may be another vault's).
        val leftover = "seguridad-auto-20261025-095900.sgbak.tmp"
        target.files[leftover] = ByteArray(10) // A copy whose rename and discard both failed, long ago.
        target.undeletable = { it == leftover }
        s.lock()
        runCurrent()
        a.replaceOldCopies()
        clock += 60_000
        s.unlock(master.toCharArray())
        runCurrent()
        assertEquals(setOf(leftover, "seguridad-auto-20261026-100400.sgbak"), target.files.keys.toSet()) // Every target went.
        assertTrue(settings.settings.value.principal.autoBackupReplacePending)
        assertEquals(emptyList<String>(), settings.settings.value.principal.autoBackupReplaceTargets)
        assertEquals(AUTO_BACKUP_OLD_NOT_DELETED, a.replaceOutcome.value!!.error)
        target.undeletable = { false }
        clock += 60_000
        s.upsert(note("x"))
        settle()
        assertFalse(leftover in target.files)
        assertFalse(settings.settings.value.principal.autoBackupReplacePending)
    }

    // M4: the request deletes the copies listed when it was asked; the ones made after it (new password) follow
    // «Copias que guardar», also while a target that cannot be deleted keeps the request pending.
    @Test fun whileARequestStaysPendingTheNewCopiesFollowKeep() = runTest {
        val (s, settings, ta) = persistentWithThree(keep = 5)
        val (target, a) = ta
        val stuck = "seguridad-auto-20261026-100100.sgbak" // The oldest copy, under the old password.
        target.undeletable = { it == stuck }
        s.lock()
        runCurrent()
        a.replaceOldCopies()
        assertEquals(3, settings.settings.value.principal.autoBackupReplaceTargets!!.size) // Snapshot at the request.
        clock += 60_000
        s.unlock(master.toCharArray()) // 10:04: the two other old copies go.
        runCurrent()
        assertEquals(setOf(stuck, "seguridad-auto-20261026-100400.sgbak"), target.files.keys.toSet())
        assertEquals(1, settings.settings.value.principal.autoBackupReplaceTargets!!.size)
        repeat(6) { i -> // 10:05 to 10:10
            clock += 60_000
            s.upsert(note("n$i"))
            settle()
        }
        assertTrue(settings.settings.value.principal.autoBackupReplacePending)
        val expected = (6..10).map { "seguridad-auto-20261026-10%02d00.sgbak".format(it) }.toSet()
        assertEquals("Five new-password copies kept, as asked, plus the stuck one", expected + stuck, target.files.keys.toSet())
        // The stuck one can be deleted at last: the request is done, and the five stay.
        target.undeletable = { false }
        clock += 60_000
        s.upsert(note("ok"))
        settle()
        assertFalse(settings.settings.value.principal.autoBackupReplacePending)
        assertEquals((7..11).map { "seguridad-auto-20261026-10%02d00.sgbak".format(it) }.toSet(), target.files.keys.toSet())
    }

    // m2 (CR re-review): once every target is gone the replacement is done and said as a success, even if a copy beyond
    // «Copias que guardar» (made after the change, new password) could not be deleted; that one is just tried again.
    @Test fun aSurplusCopyThatCannotBeDeletedDoesNotMakeADoneReplacementAFailure() = runTest {
        val (s, settings, ta) = persistentWithThree(keep = 5)
        val (target, a) = ta
        val stuck = "seguridad-auto-20261026-100100.sgbak"
        target.undeletable = { it == stuck }
        s.lock()
        runCurrent()
        a.replaceOldCopies()
        clock += 60_000
        s.unlock(master.toCharArray()) // 10:04
        runCurrent()
        a.replaceOutcome.value?.let(a::replaceOutcomeShown)
        repeat(6) { i -> // 10:05 to 10:10: five new copies kept
            clock += 60_000
            s.upsert(note("n$i"))
            settle()
        }
        // 10:11: the stuck target can go now, but the surplus new copy (10:06) cannot.
        val surplus = "seguridad-auto-20261026-100600.sgbak"
        target.undeletable = { it == surplus }
        clock += 60_000
        s.upsert(note("ok"))
        settle()
        assertFalse(stuck in target.files)
        assertTrue(surplus in target.files)
        assertFalse(settings.settings.value.principal.autoBackupReplacePending)
        assertNull("A success, not «no se pudieron borrar las antiguas»", a.replaceOutcome.value!!.error)
        assertNull(settings.settings.value.principal.lastAutoBackupError)
        // The surplus one stays listed and goes with the next normal rotation.
        target.undeletable = { false }
        clock += 60_000
        s.upsert(note("after"))
        settle()
        assertFalse(surplus in target.files)
        assertEquals(5, target.files.keys.count { name.matches(it) })
    }

    // m2 (CR re-review): «Volver a intentarlo» with the vault open and nothing pending deletes only the copies listed when the
    // password changed (the snapshot the dialog took), never those made after the change.
    @Test fun aReplacementAskedWithTheVaultOpenDeletesOnlyTheCopiesFromBeforeTheChange() = runTest {
        val (s, settings, ta) = persistentWithThree(keep = 5)
        val (target, a) = ta
        val beforeChange = settings.settings.value.principal.currentAutoBackupCopies
        repeat(2) { i -> // Copies made after the change (the vault was opened again with the new password).
            clock += 60_000
            s.upsert(note("n$i"))
            settle()
        }
        clock += 60_000
        val r = a.replaceOldCopies(beforeChange)
        assertNull(r.error)
        assertEquals(
            setOf("seguridad-auto-20261026-100400.sgbak", "seguridad-auto-20261026-100500.sgbak", "seguridad-auto-20261026-100600.sgbak"),
            target.files.keys.toSet(),
        )
    }

    // M4: a request saved before 1.3.0 has no targets: its first attempt deletes every listed copy but the new one, as
    // before, and what is left becomes the targets; from then on the new copies follow «Copias que guardar».
    @Test fun aRequestWithoutTargetsFallsBackToReplacingEverythingOnce() = runTest {
        val (s, settings, ta) = persistentWithThree(keep = 5)
        val (target, _) = ta
        val stuck = "seguridad-auto-20261026-100100.sgbak"
        target.undeletable = { it == stuck }
        s.lock()
        runCurrent()
        settings.updatePrincipal { it.oneTarget(autoBackupReplacePending = true, autoBackupReplaceTargets = null) } // As 1.2.x saved it.
        clock += 60_000
        s.unlock(master.toCharArray())
        runCurrent()
        assertEquals(setOf(stuck, "seguridad-auto-20261026-100400.sgbak"), target.files.keys.toSet())
        assertEquals(1, settings.settings.value.principal.autoBackupReplaceTargets!!.size)
        repeat(2) { i ->
            clock += 60_000
            s.upsert(note("n$i"))
            settle()
        }
        assertEquals(
            setOf(stuck, "seguridad-auto-20261026-100400.sgbak", "seguridad-auto-20261026-100500.sgbak", "seguridad-auto-20261026-100600.sgbak"),
            target.files.keys.toSet(),
        )
    }

    @Test fun anOutcomeNotShownYetSurvivesUntilItIsAcknowledged() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val settings = SettingsStore(settingsFile(), Dispatchers.Unconfined).apply {
            load()
            updatePrincipal { it.oneTarget(autoBackupUri = FOLDER) }
        }
        val a = persistent(s, settings, target)
        threeCopiesInto(s, settings, target)
        s.lock()
        runCurrent()
        a.replaceOldCopies()
        s.unlock(master.toCharArray())
        runCurrent()
        // Nobody collected anything (the activity was being re-created): it is still there for whoever looks next.
        val first = a.replaceOutcome.value
        assertNull(first!!.error)
        assertEquals(first, a.replaceOutcome.value)
    }

    /** A folder whose copies fail, a replacement asked while locked whose failure was told and shown: [a]'s state then. */
    private suspend fun TestScope.failureToldAndShown(): Triple<VaultStore, MemoryTarget, AutoBackup> {
        val s = opened()
        val target = MemoryTarget()
        val settings = SettingsStore(settingsFile(), Dispatchers.Unconfined).apply {
            load()
            updatePrincipal { it.oneTarget(autoBackupUri = FOLDER) }
        }
        val a = persistent(s, settings, target)
        threeCopiesInto(s, settings, target)
        s.lock()
        runCurrent()
        a.replaceOldCopies()
        target.failAfterBytes = 100
        s.unlock(master.toCharArray())
        runCurrent()
        assertEquals(AUTO_BACKUP_WRITE_FAILED, a.replaceOutcome.value!!.error)
        a.replaceOutcomeShown(a.replaceOutcome.value!!)
        assertTrue(settings.settings.value.principal.autoBackupReplacePending)
        return Triple(s, target, a)
    }

    @Test fun aNewRequestWhileOpenStartsTheOnceRuleAgain() = runTest {
        val (s, _, a) = failureToldAndShown()
        // Asked again with the vault open (the direct path, not waitForUnlock): the caller gets the failure.
        assertEquals(AUTO_BACKUP_WRITE_FAILED, a.replaceOldCopies().error)
        assertNull(a.replaceOutcome.value)
        // The request is still saved; the next unlock retries it and fails the same way: that outcome belongs to the
        // new request, so it is told, once.
        s.lock()
        runCurrent()
        clock += 60_000
        s.unlock(master.toCharArray())
        runCurrent()
        assertEquals(AUTO_BACKUP_WRITE_FAILED, a.replaceOutcome.value!!.error)
        a.replaceOutcomeShown(a.replaceOutcome.value!!)
        s.lock()
        runCurrent()
        clock += 60_000
        s.unlock(master.toCharArray())
        runCurrent()
        assertNull("Same request, same outcome: not told again", a.replaceOutcome.value)
    }

    @Test fun closingTheDialogAcknowledgesOnlyTheOutcomeItShowed() = runTest {
        val (s, target, a) = failureToldAndShown()
        // A new request while locked: it fails again after the unlock, and that is on screen.
        s.lock()
        runCurrent()
        a.replaceOldCopies()
        s.unlock(master.toCharArray())
        runCurrent()
        val onScreen = a.replaceOutcome.value!!
        assertEquals(AUTO_BACKUP_WRITE_FAILED, onScreen.error)
        // Before the user taps «Entendido», a copy after an edit does the replacement: a different outcome.
        target.failAfterBytes = null
        clock += 60_000
        s.upsert(note("ok"))
        settle()
        a.replaceOutcomeShown(onScreen)
        val next = a.replaceOutcome.value
        assertNull("The success arrived after what was shown: it is still to be told", next!!.error)
        a.replaceOutcomeShown(next)
        assertNull(a.replaceOutcome.value)
    }

    @Test fun replaceStatusNeverClaimsDoneWithoutARecordedReplacement() {
        val waits = AUTO_BACKUP_REPLACE_WAITS
        assertEquals(ReplaceStatus.NotAsked, replaceStatus(0, false, null, false, null, null))
        // The call said it could not save the request: after a rotation (answer kept) it is still a failure.
        assertEquals(ReplaceStatus.Failed(AUTO_BACKUP_FAILED), replaceStatus(100, true, AUTO_BACKUP_FAILED, false, null, null))
        assertEquals(ReplaceStatus.Done, replaceStatus(100, true, null, false, null, 150))
        assertEquals(ReplaceStatus.Waits, replaceStatus(100, true, waits, true, null, null))
        // The answer was lost (re-created while it ran): only the settings can say.
        assertEquals(ReplaceStatus.Waits, replaceStatus(100, false, null, true, null, null))
        assertEquals(ReplaceStatus.Failed(AUTO_BACKUP_WRITE_FAILED), replaceStatus(100, false, null, false, AUTO_BACKUP_WRITE_FAILED, 90))
        assertEquals(ReplaceStatus.Done, replaceStatus(100, false, null, false, null, 150))
        // Nothing recorded after the request, nothing waiting, no error: unknown, never «done».
        assertEquals(ReplaceStatus.Unknown, replaceStatus(100, false, null, false, null, null))
        assertEquals(ReplaceStatus.Unknown, replaceStatus(100, false, null, false, null, 99))
        // T11-b: the call said «waits», and then the settings record that it ran: the record wins.
        assertEquals(ReplaceStatus.Done, replaceStatus(100, true, waits, false, null, 150))
        assertEquals(ReplaceStatus.Failed(AUTO_BACKUP_OLD_NOT_DELETED), replaceStatus(100, true, waits, false, AUTO_BACKUP_OLD_NOT_DELETED, 150))
        // M1: still pending, but a copy was written after the request and the last attempt failed: that failure is said
        // (with «Volver a intentarlo»), whatever it was, never «se hará en cuanto abras la bóveda».
        assertEquals(ReplaceStatus.Failed(AUTO_BACKUP_WRITE_FAILED), replaceStatus(100, true, waits, true, AUTO_BACKUP_WRITE_FAILED, 150))
        assertEquals(ReplaceStatus.Failed(AUTO_BACKUP_NO_PERMISSION), replaceStatus(100, true, waits, true, AUTO_BACKUP_NO_PERMISSION, 150))
        assertEquals(ReplaceStatus.Failed(AUTO_BACKUP_NO_FOLDER), replaceStatus(100, false, null, true, AUTO_BACKUP_NO_FOLDER, 150))
        // Nothing written after the request: it still waits, unless an attempt for this request already failed and was
        // told (m3: the first attempt after the unlock was offline, so no copy was written).
        assertEquals(ReplaceStatus.Waits, replaceStatus(100, true, waits, true, AUTO_BACKUP_WRITE_FAILED, 99))
        assertEquals(ReplaceStatus.Failed(AUTO_BACKUP_WRITE_FAILED), replaceStatus(100, true, waits, true, AUTO_BACKUP_WRITE_FAILED, 99, toldSinceRequest = true))
        assertEquals(ReplaceStatus.Failed(AUTO_BACKUP_NO_FOLDER), replaceStatus(100, false, null, true, AUTO_BACKUP_NO_FOLDER, null, toldSinceRequest = true))
        assertEquals(ReplaceStatus.Waits, replaceStatus(100, true, waits, true, null, null, toldSinceRequest = true))
        assertEquals(ReplaceStatus.Waits, replaceStatus(100, true, waits, false, null, 99))
        // CR-1: the copy after the request was written but its old copies are left: that is said, though it is retried.
        assertEquals(ReplaceStatus.Failed(AUTO_BACKUP_OLD_NOT_DELETED), replaceStatus(100, true, waits, true, AUTO_BACKUP_OLD_NOT_DELETED, 150))
        assertEquals(ReplaceStatus.Failed(AUTO_BACKUP_OLD_NOT_DELETED), replaceStatus(100, false, null, true, AUTO_BACKUP_OLD_NOT_DELETED, 150))
        // An older copy's error (before the request) still waits.
        assertEquals(ReplaceStatus.Waits, replaceStatus(100, true, waits, true, AUTO_BACKUP_OLD_NOT_DELETED, 99))
    }

    @Test fun cancellingTheCallerDoesNotCutTheReplacement() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val a = auto(s, target)
        val own = threeCopies(s, target)
        var caller: Job? = null
        // The caller (the dialog's scope, on a rotation) is cancelled while the new copy is being written.
        target.onWrite = { caller?.cancel() }
        clock += 60_000
        caller = launch { a.replaceOldCopies() }
        runCurrent()
        assertTrue(caller.isCancelled)
        // The work went on: the new copy is on the list, the old ones are gone, nothing is left outside the list.
        val fresh = "seguridad-auto-20261026-100400.sgbak"
        assertEquals(setOf(fresh), target.files.keys.toSet())
        assertTrue(own.none { it in target.files })
        assertEquals(1, copies.size)
        assertEquals(copies, results.last().copies)
        assertFalse(a.replacing.value)
    }

    @Test fun replaceOldCopiesWithNoFolderOrNoVaultWritesNothing() = runTest {
        val s = store().apply { load() } // No vault.
        val target = MemoryTarget()
        val a = auto(s, target)
        assertEquals(AUTO_BACKUP_FAILED, a.replaceOldCopies().error)
        assertTrue(target.files.isEmpty())
        val open = opened(store(File(tmp.root, "v2").apply { mkdirs() }))
        val b = auto(open, target)
        folder = null
        assertEquals(AUTO_BACKUP_FAILED, b.replaceOldCopies().error)
        assertTrue(target.files.isEmpty())
        assertEquals(0, target.writes)
    }

    @Test fun changesWhileOpenStillWaitForTheDebounce() = runTest {
        val s = opened()
        val target = MemoryTarget()
        lastCopy = 0L // Behind: but only opening the vault checks it, not each change saved while it is open.
        auto(s, target)
        settle() // Already open when AutoBackup started: the check at start copies once.
        val atStart = target.writes
        s.upsert(note("1"))
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(atStart, target.writes)
        settle()
        assertEquals(atStart + 1, target.writes)
    }

    // ---- 2.1.2, R-13 y R-16 ----

    /**
     * 2.1.2, R-13: a request saved earlier (asked while the vault was locked) still waits when a new one is asked with the
     * vault open: the new request deletes the copies of both, never only those of the request of before.
     */
    @Test fun replaceNowJoinsAPendingRequest() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val a = auto(s, target)
        val own = threeCopies(s, target).sorted()
        val ids = copies
        // The request of before, saved and still waiting, for the oldest copy only.
        request = request.copy(replacePending = true, replaceTargets = listOf(ids[0]))
        clock += 60_000
        val result = a.replaceOldCopies(listOf(ids[1]))
        assertNull(result.error)
        assertFalse("The copy of the request of before goes", own[0] in target.files)
        assertFalse("The copy asked for now goes", own[1] in target.files)
        assertTrue("A copy in neither request stays (keep 5)", own[2] in target.files)
        assertTrue("seguridad-auto-20261026-100400.sgbak" in target.files)
    }

    /**
     * 2.1.2, R-16: two vaults may copy to one folder. A temporary copy of the last 24 hours that is not this copy's may be
     * another vault's being written now: the rotation leaves it, whatever prefix it has.
     */
    @Test fun rotationKeepsAnotherVaultsFreshTemp() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val fresh = listOf(
            "seguridad-auto-20261026-095930.sgbak.tmp",
            "seguridad-antes-de-importar-20261026-095000.sgbak.tmp",
            "seguridad-antes-de-2-0-20261025-100001.sgbak.tmp", // 23 h 59 min 59 s before.
        )
        fresh.forEach { target.files[it] = byteArrayOf(1) }
        auto(s, target)
        s.upsert(note("1"))
        settle()
        assertEquals(listOf<String?>(null), errors)
        assertEquals(fresh.toSet() + "seguridad-auto-20261026-100000.sgbak", target.files.keys)
    }

    /**
     * 2.1.2, R-16 with A6 (M3): a temporary copy of the last 24 hours is not deleted, and it may be a complete copy under the
     * password of before, so the replacement is not said to be done while it is there.
     */
    @Test fun aFreshTempLeftKeepsTheReplacementFromBeingDone() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val a = auto(s, target)
        val own = threeCopies(s, target)
        val fresh = "seguridad-auto-20261026-100100.sgbak.tmp"
        target.files[fresh] = byteArrayOf(1)
        clock += 60_000
        val result = a.replaceOldCopies()
        assertFalse("Not a replacement while it is left", result.replaced)
        assertTrue(fresh in target.files)
        assertTrue("The copies listed went all the same", own.none { it in target.files })
        // R-1 of the Abogado's final ruling: the old ones went, so the text says what is left (no request saved: no retry).
        assertEquals(AUTO_BACKUP_TEMP_LEFT_NO_RETRY, result.error)
    }

    /**
     * R-1 of the Abogado's final ruling: with a saved request, a fresh temporary copy left (and nothing else) says so, and
     * the next copy tries again; nothing deleted changes. With a target not deleted as well, the text of always.
     */
    @Test fun aFreshTempLeftAloneSaysSoAndTheRequestStays() = runTest {
        val (s, settings, ta) = persistentWithThree()
        val (target, a) = ta
        val fresh = "seguridad-auto-20261026-100100.sgbak.tmp"
        target.files[fresh] = ByteArray(10)
        s.lock()
        runCurrent()
        a.replaceOldCopies()
        clock += 60_000
        s.unlock(master.toCharArray())
        runCurrent()
        assertEquals(setOf(fresh, "seguridad-auto-20261026-100400.sgbak"), target.files.keys.toSet()) // Every target went.
        assertTrue(settings.settings.value.principal.autoBackupReplacePending)
        assertEquals(emptyList<String>(), settings.settings.value.principal.autoBackupReplaceTargets)
        assertEquals(AUTO_BACKUP_TEMP_LEFT, a.replaceOutcome.value!!.error)
        assertEquals(AUTO_BACKUP_TEMP_LEFT, settings.settings.value.principal.lastAutoBackupError)
        assertTrue("Se volverá a intentar en la próxima copia." in AUTO_BACKUP_TEMP_LEFT)
        assertEquals(AUTO_BACKUP_TEMP_LEFT, AUTO_BACKUP_TEMP_LEFT_NO_RETRY + " Se volverá a intentar en la próxima copia.")
    }

    @Test fun aFreshTempAndATargetLeftSayTheTextOfAlways() = runTest {
        val (s, settings, ta) = persistentWithThree()
        val (target, a) = ta
        val fresh = "seguridad-auto-20261026-100100.sgbak.tmp"
        target.files[fresh] = ByteArray(10)
        val stuck = target.files.keys.filter { it.startsWith("seguridad-auto-") && it.endsWith(".sgbak") }.sorted().first()
        target.undeletable = { it == stuck }
        s.lock()
        runCurrent()
        a.replaceOldCopies()
        clock += 60_000
        s.unlock(master.toCharArray())
        runCurrent()
        assertTrue(fresh in target.files && stuck in target.files)
        assertTrue(settings.settings.value.principal.autoBackupReplacePending)
        assertEquals(AUTO_BACKUP_OLD_NOT_DELETED, a.replaceOutcome.value!!.error)
    }

    /**
     * Final review of 2.1.2, B1-4: with no other vault copying to this folder, every temporary copy with the app's names
     * and a date is this vault's: a leftover the rotation deletes at once, as in 2.1.1 (a cut copy is not kept 24 hours).
     * A name whose date cannot be read still stays (round I-1).
     */
    @Test fun rotationRemovesAFreshTempWhenNoOtherVaultUsesTheFolder() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val fresh = listOf(
            "seguridad-auto-20261026-095930.sgbak.tmp",
            "seguridad-antes-de-importar-20261026-095000.sgbak.tmp",
            "seguridad-antes-de-2-0-20261025-100001.sgbak.tmp",
        )
        fresh.forEach { target.files[it] = byteArrayOf(1) }
        val notADate = "seguridad-auto-20261399-000000.sgbak.tmp"
        target.files[notADate] = byteArrayOf(1)
        auto(s, target, shared = false)
        s.upsert(note("1"))
        settle()
        assertEquals(listOf<String?>(null), errors)
        assertEquals(setOf(notADate, "seguridad-auto-20261026-100000.sgbak"), target.files.keys)
    }

    /** B1-4 with A6: with no other vault in the folder, a fresh temporary copy goes and the replacement is done. */
    @Test fun aFreshTempOfTheOnlyVaultDoesNotHoldUpTheReplacement() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val a = auto(s, target, shared = false)
        val own = threeCopies(s, target)
        val fresh = "seguridad-auto-20261026-100100.sgbak.tmp"
        target.files[fresh] = byteArrayOf(1)
        clock += 60_000
        val result = a.replaceOldCopies()
        assertTrue(result.replaced)
        assertNull(result.error)
        assertFalse(fresh in target.files)
        assertTrue(own.none { it in target.files })
    }

    /** 2.1.2, R-16: a temporary copy whose name says more than 24 hours ago is a leftover: the rotation deletes it. */
    @Test fun rotationRemovesAStaleTemp() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val stale = listOf(
            "seguridad-auto-20261025-095959.sgbak.tmp", // 24 h and 1 s before.
            "seguridad-antes-de-importar-20200101-000000.sgbak.tmp",
            "seguridad-antes-de-2-0-20261001-120000.sgbak.tmp",
        )
        stale.forEach { target.files[it] = byteArrayOf(1) }
        val fresh = "seguridad-auto-20261026-090000.sgbak.tmp"
        target.files[fresh] = byteArrayOf(1)
        // Not a date: never written by the app, so never deleted by its name.
        val notADate = "seguridad-auto-20261399-000000.sgbak.tmp"
        target.files[notADate] = byteArrayOf(1)
        // Round I-1: more than 24 hours ahead (a clock set back since) is as stale as behind; less is not.
        val farAhead = "seguridad-auto-20261027-100001.sgbak.tmp"
        val nearAhead = "seguridad-antes-de-importar-20261027-095959.sgbak.tmp"
        target.files[farAhead] = byteArrayOf(1)
        target.files[nearAhead] = byteArrayOf(1)
        auto(s, target)
        s.upsert(note("1"))
        settle()
        assertEquals(listOf<String?>(null), errors)
        assertEquals(setOf(fresh, notADate, nearAhead, "seguridad-auto-20261026-100000.sgbak"), target.files.keys)
    }

    /**
     * Round I-1: a temporary name whose date cannot be read (never written by the app) is never deleted, and never keeps
     * a replacement from being done: otherwise every later copy would say «Se volverá a intentar» for ever.
     */
    @Test fun aTempWithAnUnreadableDateNeverHoldsUpTheReplacement() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val a = auto(s, target)
        val own = threeCopies(s, target)
        val notADate = "seguridad-auto-20261399-000000.sgbak.tmp"
        target.files[notADate] = byteArrayOf(1)
        clock += 60_000
        val result = a.replaceOldCopies()
        assertTrue(result.replaced)
        assertNull(result.error)
        assertTrue(notADate in target.files)
        assertTrue(own.none { it in target.files })
    }

    /** Round I-1: a temporary copy dated more than 24 hours ahead (a clock set back) is a leftover: deleted, the replacement done. */
    @Test fun aTempFarInTheFutureIsDeletedAndTheReplacementDone() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val a = auto(s, target)
        val own = threeCopies(s, target)
        val ahead = "seguridad-antes-de-2-0-20261128-000000.sgbak.tmp"
        target.files[ahead] = byteArrayOf(1)
        clock += 60_000
        val result = a.replaceOldCopies()
        assertTrue(result.replaced)
        assertNull(result.error)
        assertFalse(ahead in target.files)
        assertTrue(own.none { it in target.files })
    }

    /**
     * m-2: this copy's own temporary file (the rename refused, and its discard too, so the copy was written again under
     * its name) is deleted by the rotation even though it is minutes old, and it never holds up a replacement.
     */
    @Test fun ownFreshTempIsDeletedAlsoDuringAReplacement() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val a = auto(s, target)
        target.failRename = IOException("rename")
        target.failFileDelete = IOException("delete")
        s.upsert(note("1"))
        settle()
        assertNull(errors.last())
        assertEquals(setOf("seguridad-auto-20261026-100000.sgbak"), target.files.keys)
        assertTrue(isBackup(target.files.getValue("seguridad-auto-20261026-100000.sgbak").copyOf(BACKUP_HEAD_BYTES)))
        // The same during A6.
        clock += 60_000
        val result = a.replaceOldCopies()
        assertTrue(result.replaced)
        assertNull(result.error)
        assertEquals(setOf("seguridad-auto-20261026-100100.sgbak"), target.files.keys)
    }

    // ---- 3.0, task 3.3 bis (R84, R85, R89): a copy is deleted once a list to be trusted no longer brings it ----

    /** The copy of 10:04, the one made after [threeCopies]. */
    private val nueva = "seguridad-auto-20261026-100400.sgbak"

    private fun limpia() {
        clock = 1_793_008_800_000L
        results.clear()
        errors.clear()
        copies = emptyList()
        request = BackupTargetSettings(FOLDER, 5, BackupSchedule.ON_CHANGE)
    }

    /** What a folder may show that is not to be trusted. The three notices reach AutoBackup as an IOException of [BackupTarget.list]. */
    private val noDeFiar = mapOf<String, (List<BackupEntry>) -> List<BackupEntry>>(
        "EXTRA_LOADING" to { throw IOException("cargando") },
        "EXTRA_ERROR" to { throw IOException("error") },
        "EXTRA_INFO" to { throw IOException("info") },
        "empty, no notice" to { emptyList() },
        "whole but the new copy" to { l -> l.filter { it.name != nueva } },
    )

    @Test fun unaListaQueNoEsDeFiarNoOlvidaNada() = runTest {
        val pedidas = LinkedHashMap<String, List<Long>>()
        for (despues in listOf(false, true)) for ((caso, ve) in noDeFiar) {
            val que = "$caso, ${if (despues) "after" else "before"} deleting"
            limpia()
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget()
            val a = auto(s, target)
            threeCopies(s, target)
            val viejas = copies
            s.lock()
            runCurrent()
            a.replaceOldCopies()
            clock += 60_000
            val horas = mutableListOf<Long>()
            target.alListar = { l ->
                if (nueva in target.files && (!despues || target.pedidos.isNotEmpty())) {
                    horas += testScheduler.currentTime
                    ve(l)
                } else {
                    l
                }
            }
            s.unlock(master.toCharArray())
            esperaLasListas()
            assertTrue("$que: reached", horas.isNotEmpty())
            pedidas[que] = horas.map { it - horas.first() }
            assertEquals("$que: only deleted after a list to be trusted", despues, target.pedidos.isNotEmpty())
            val r = results.last()
            assertEquals(que, clock, r.writtenAt)
            assertFalse(que, r.replaced)
            assertEquals(que, 0, r.deleted)
            assertEquals(que, AUTO_BACKUP_OLD_NOT_DELETED, r.error)
            assertNull("$que: nothing said of the import copies", r.importCopies)
            assertEquals("$que: every copy stays listed", 4, copies.size)
            assertEquals(que, viejas, copies.dropLast(1))
            assertTrue("$que: the request stays", replaceFlag)
            assertEquals("$que: with its targets", viejas, request.replaceTargets)
            assertEquals(que, AUTO_BACKUP_OLD_NOT_DELETED, a.replaceOutcome.value!!.error)
            assertFalse(que, a.replaceOutcome.value!!.replaced)
            // Once the folder shows what there is, the next copy ends it.
            target.alListar = null
            clock += 60_000
            s.upsert(note("y"))
            settle()
            assertFalse(que, replaceFlag)
            assertTrue(que, results.last().replaced)
            assertEquals(que, setOf(nueva, "seguridad-auto-20261026-100500.sgbak"), target.files.keys.toSet())
            assertEquals(que, target.list(AUTO_BACKUP_PREFIX).map { it.id }, copies)
        }
        assertEquals(10, pedidas.size)
        for ((que, horas) in pedidas) assertEquals("$que: three times, 2 s apart", listOf(0L, 2_000L, 4_000L), horas)
    }

    @Test fun conLaListaAMediasA6NoTermina() = runTest {
        for (avisa in listOf(false, true)) for (guardada in listOf(true, false)) {
            limpia()
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget()
            val a = auto(s, target)
            val own = threeCopies(s, target)
            // What a cloud folder with an empty cache gives, with its notice (an IOException of the list) or without it.
            var pedidas = 0
            target.alListar = {
                pedidas++
                if (avisa) throw IOException("cargando")
                emptyList()
            }
            clock += 60_000
            if (guardada) {
                s.lock()
                runCurrent()
                a.replaceOldCopies()
                s.unlock(master.toCharArray())
                esperaLasListas()
            } else {
                assertEquals(AUTO_BACKUP_OLD_NOT_DELETED_NO_RETRY, a.replaceOldCopies().error)
            }
            assertFalse("$avisa $guardada: never said to be done", results.last().replaced)
            assertEquals("$guardada", own + nueva, target.files.keys.toSet())
            assertTrue("$guardada", target.pedidos.isEmpty())
            assertEquals("$guardada: reached", 3, pedidas)
            assertEquals("$guardada", 4, copies.size)
            assertEquals("$guardada", guardada, replaceFlag)
            // However many copies are made meanwhile, it never ends by itself.
            repeat(2) { i ->
                clock += 60_000
                s.upsert(note("m$i"))
                settle()
                esperaLasListas()
            }
            assertEquals("$guardada", guardada, replaceFlag)
            assertTrue("$guardada", results.none { it.replaced })
            assertEquals("$guardada", 6, copies.size)
            assertEquals("$guardada", 6, target.files.size)
        }
    }

    @Test fun conLaListaAMediasLaCopiaSeEscribe() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val a = auto(s, target)
        var pedidas = 0
        target.alListar = { pedidas++; throw IOException("cargando") }
        repeat(2) { // Twice in the same second: the names seen are never used again, whole or not.
            a.requestOne(folder)
            settle()
            esperaLasListas()
        }
        assertEquals(setOf("seguridad-auto-20261026-100000.sgbak", "seguridad-auto-20261026-100001.sgbak"), target.files.keys.toSet())
        assertEquals("reached", 6, pedidas)
        assertEquals(2, copies.size)
        assertEquals(clock, results.last().writtenAt)
        for (f in target.files.values) assertTrue(isBackup(f.copyOf(BACKUP_HEAD_BYTES)))
    }

    /** What the list of after says, never what `delete` says: a provider may not delete and give no error, or the other way round. */
    @Test fun loQueSeDiceBorradoSeComprueba() = runTest {
        for (a6 in listOf(true, false)) for (miente in listOf(true, false)) {
            val que = "A6: $a6, says it deleted and did not: $miente"
            limpia()
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget()
            val a = auto(s, target, keep = { 3 })
            val own = threeCopies(s, target)
            if (miente) target.callaYNoBorra = true else target.borraYFalla = true
            clock += 60_000
            if (a6) {
                s.lock()
                runCurrent()
                a.replaceOldCopies()
                s.unlock(master.toCharArray())
                runCurrent()
            } else {
                s.upsert(note("x"))
                settle()
            }
            assertEquals("$que: reached", if (a6) 3 else 1, target.pedidos.size)
            val r = results.last()
            assertEquals(que, clock, r.writtenAt)
            assertEquals(que, target.list(AUTO_BACKUP_PREFIX).map { it.id }, copies)
            if (miente) {
                assertEquals(que, own + nueva, target.files.keys.toSet())
                assertEquals(que, AUTO_BACKUP_OLD_NOT_DELETED, r.error)
                assertFalse(que, r.replaced)
                assertEquals(que, 0, r.deleted)
                assertEquals(que, a6, replaceFlag)
                if (a6) assertEquals(que, copies.dropLast(1), request.replaceTargets)
            } else {
                assertEquals(que, if (a6) 1 else 3, target.files.size)
                assertNull(que, r.error)
                assertEquals(que, a6, r.replaced)
                assertEquals(que, if (a6) 3 else 0, r.deleted)
                assertFalse(que, replaceFlag)
            }
        }
    }

    /** R91: the same with a copy of before importing that stays: its id is still listed and A6 pending, or no A6 would ever delete it. */
    @Test fun loQueSeDiceBorradoSeCompruebaTambienEnLaDeAntesDeImportar() = runTest {
        for (calla in listOf(true, false)) {
            limpia()
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget()
            val a = auto(s, target)
            threeCopies(s, target)
            assertTrue(a.copyBeforeImport() is CopyResult.Saved)
            val importada = request.importCopies.single()
            s.lock()
            runCurrent()
            a.replaceOldCopies()
            if (calla) target.callaYNoBorra = true else target.undeletable = { it.startsWith(IMPORT_COPY_PREFIX) }
            clock += 60_000
            s.unlock(master.toCharArray())
            runCurrent()
            assertTrue("$calla: reached", importada in target.pedidos)
            val r = results.last()
            assertEquals("$calla", listOf(importada), r.importCopies)
            assertEquals("$calla: still listed", listOf(importada), request.importCopies)
            assertTrue("$calla: A6 pending", replaceFlag)
            assertTrue("$calla", importada in request.replaceTargets.orEmpty())
            assertFalse("$calla", r.replaced)
            assertEquals("$calla", AUTO_BACKUP_OLD_NOT_DELETED, r.error)
        }
    }

    /** The list is whole at the third time: it rotates, and the vault can be used while it waits. */
    @Test fun laListaQueAcabaDeCargarseRota() = runTest {
        for (a6 in listOf(true, false)) {
            limpia()
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget()
            val a = auto(s, target, keep = { 3 })
            val own = threeCopies(s, target)
            clock += 60_000
            var cargando = 0
            target.alListar = { l -> if (nueva in target.files && cargando < 2) { cargando++; throw IOException("cargando") } else l }
            if (a6) {
                s.lock()
                runCurrent()
                a.replaceOldCopies()
                s.unlock(master.toCharArray())
                runCurrent()
            } else {
                s.upsert(note("x"))
                settle()
            }
            assertEquals("$a6: reached", 1, cargando)
            assertEquals("$a6: it waits", own + nueva, target.files.keys.toSet())
            val hechos = results.size
            val hora = testScheduler.currentTime
            assertTrue("$a6: the vault is not held", s.upsert(note("mientras")))
            assertEquals(hora, testScheduler.currentTime)
            assertEquals(hechos, results.size)
            advanceTimeBy(4_001)
            runCurrent()
            assertEquals("$a6", 2, cargando)
            val r = results[hechos]
            assertNull("$a6", r.error)
            assertEquals("$a6", a6, r.replaced)
            assertEquals("$a6", if (a6) 1 else 3, r.copies!!.size)
            assertFalse("$a6", own.min() in target.files)
            assertFalse("$a6", replaceFlag)
        }
    }

    /** Nothing beyond the copies to keep and no A6: a list that is not to be trusted is not worth a notice. */
    @Test fun sinNadaQueBorrarNoAvisa() = runTest {
        for (ve in noDeFiar.values) for (previas in listOf(0, 2, 3)) {
            limpia()
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget()
            auto(s, target, keep = { 3 })
            repeat(previas) { i ->
                clock += 60_000
                s.upsert(note("$i"))
                settle()
            }
            clock = 1_793_008_800_000L + 4 * 60_000
            var pedidas = 0
            target.alListar = { pedidas++; ve(it) }
            s.upsert(note("x"))
            settle()
            esperaLasListas()
            assertEquals("$previas", if (previas == 3) AUTO_BACKUP_OLD_NOT_DELETED else null, results.last().error)
            assertEquals("$previas: reached", 3, pedidas)
            assertEquals("$previas: with its time", clock, results.last().writtenAt)
            assertEquals("$previas: listed", previas + 1, copies.size)
            assertEquals("$previas", previas + 1, target.files.size)
        }
    }

    /** R89 (T-4): the same with a failure in the rotation, or right after the copy: only as many listed as there are to keep make a notice. */
    @Test fun laPrimeraCopiaConUnFalloDespuesNoAvisa() = runTest {
        val fallos = listOf(OutOfMemoryError("test"), IllegalStateException("test"))
        for (fallo in fallos) for (enRotate in listOf(true, false)) for (previas in listOf(0, 2, 3)) {
            val que = "$fallo, in rotate: $enRotate, listed before: $previas"
            limpia()
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget()
            var falla = false
            auto(s, target, keep = {
                if (falla && !enRotate && nueva in target.files) {
                    falla = false
                    throw fallo
                }
                3
            })
            repeat(previas) { i ->
                clock += 60_000
                s.upsert(note("$i"))
                settle()
            }
            clock = 1_793_008_800_000L + 4 * 60_000
            if (enRotate) {
                target.alListar = {
                    falla = false
                    throw fallo
                }
            }
            falla = true
            s.upsert(note("x"))
            settle()
            assertFalse("$que: reached", falla)
            target.alListar = null
            val r = results.last()
            assertEquals(que, if (previas == 3) AUTO_BACKUP_OLD_NOT_DELETED else null, r.error)
            assertEquals("$que: with its time", clock, r.writtenAt)
            assertEquals("$que: listed", target.list(AUTO_BACKUP_PREFIX).map { it.id }, copies)
            assertEquals(que, previas + 1, copies.size)
        }
    }

    /** The copy under the password of before: gone only if the list of after brings another of the files there were, and not it. */
    @Test fun laDeLaMaestraDeAntesSoloEstaBorradaSiSeVe() = runTest {
        val casos = mapOf<String, (MemoryTarget) -> Unit>(
            "deleted" to {},
            "deleted, though it says not" to { it.borraYFalla = true },
            "says it deleted it, and did not" to { it.callaYNoBorra = true },
            "then an empty list" to { t -> t.alListar = { l -> if (t.pedidos.isEmpty()) l else emptyList() } },
            "then a list still loading" to { t -> t.alListar = { l -> if (t.pedidos.isEmpty()) l else throw IOException("cargando") } },
        )
        for ((caso, prepara) in casos) {
            limpia()
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget()
            val dichas = ArrayList<String>()
            val a = auto(s, target, onOldPasswordCopy = { _, id -> dichas += id })
            threeCopies(s, target)
            val listadas = copies
            clock += 60_000
            results.clear()
            prepara(target)
            target.onWrite = { kotlinx.coroutines.runBlocking { assertTrue(s.changeMaster("otra-maestra-de-prueba".toCharArray())) } }
            a.requestOne(folder)
            settle()
            esperaLasListas()
            assertEquals("$caso: reached", 1, target.pedidos.size)
            val r = results.single()
            if (caso.startsWith("deleted")) {
                assertNull(caso, r.writtenAt)
                assertEquals(caso, listadas, copies)
                assertTrue(caso, dichas.isEmpty())
            } else {
                assertEquals(caso, clock, r.writtenAt)
                assertEquals("$caso: listed", listadas + target.pedidos, copies)
                assertEquals("$caso: told to the dialog", target.pedidos.toList(), dichas)
            }
        }
    }

    /** The next copy (automatic, or before importing) is written while the master password changes. */
    private suspend fun TestScope.copiaConLaMaestraCambiada(s: VaultStore, a: AutoBackup, target: MemoryTarget, deImportar: Boolean, espera: suspend () -> Unit): CopyResult? {
        clock += 60_000
        results.clear()
        var cambiada = false
        target.onWrite = {
            kotlinx.coroutines.runBlocking { cambiada = s.changeMaster("otra-maestra-de-prueba".toCharArray()) }
        }
        var dicho: CopyResult? = null
        if (deImportar) backgroundScope.launch { dicho = a.copyBeforeImport() } else a.requestOne(folder)
        if (deImportar) runCurrent() else settle()
        assertTrue("reached: the master changed", cambiada)
        espera()
        esperaLasListas()
        return dicho
    }

    /** R91-1: with no other file to be a witness, an empty list says nothing if the delete failed. */
    @Test fun laUnicaCopiaDeLaMaestraDeAntesNoSeDaPorBorradaSiFallaElBorrado() = runTest {
        for (deImportar in listOf(false, true)) for (falla in listOf(true, false)) {
            val que = "import copy: $deImportar, the delete fails: $falla"
            limpia()
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget()
            val dichas = ArrayList<String>()
            val a = auto(s, target, onOldPasswordCopy = { _, id -> dichas += id })
            if (falla) target.failDelete = IOException("no se ve")
            target.alListar = { l -> if (target.pedidos.isEmpty()) l else emptyList() }
            val dicho = copiaConLaMaestraCambiada(s, a, target, deImportar) {}
            assertEquals("$que: reached", 1, target.pedidos.size)
            val apuntadas = if (deImportar) request.importCopies else copies
            assertEquals("$que: listed", if (falla) target.pedidos.toList() else emptyList(), apuntadas)
            assertEquals("$que: told to the dialog", if (falla) target.pedidos.toList() else emptyList(), dichas)
            if (deImportar) {
                assertEquals(que, CopyResult.Failed(app.seguridad.imports.IMPORT_COPY_MASTER_CHANGED), dicho)
            } else {
                assertEquals(que, if (falla) clock else null, results.single().writtenAt)
            }
        }
    }

    /** R91-2: it waits for a list that shows the copy before deleting it; a vault imported meanwhile leaves it there, unlisted. */
    @Test fun laDeLaMaestraDeAntesEsperaALaLista() = runTest {
        for (deImportar in listOf(false, true)) for (importa in listOf(false, true)) {
            val que = "import copy: $deImportar, imported in the wait: $importa"
            limpia()
            val s = opened(store(tmp.newFolder()))
            val export = s.exportText()!!
            val target = MemoryTarget()
            val dichas = ArrayList<String>()
            val a = auto(s, target, onOldPasswordCopy = { _, id -> dichas += id })
            threeCopies(s, target)
            val listadas = copies
            var pedidas = 0
            target.alListar = { l -> if (++pedidas == 1) throw IOException("cargando") else l }
            val antes = target.files.keys.toSet()
            val dicho = copiaConLaMaestraCambiada(s, a, target, deImportar) {
                assertEquals("$que: reached, waiting", 1, pedidas)
                assertTrue(que, target.pedidos.isEmpty())
                if (importa) {
                    s.unlock("otra-maestra-de-prueba".toCharArray()) // The change locked it.
                    s.importReplace(export, master.toCharArray())
                    target.failWrite = IOException("no more copies") // The import asks for one of its own: not of this test.
                }
            }
            assertTrue("$que: asked again", pedidas >= 2)
            assertEquals("$que: deleted, or never asked to", if (importa) 0 else 1, target.pedidos.size)
            assertEquals(que, if (importa) 4 else 3, target.files.size)
            assertTrue(que, target.files.keys.containsAll(antes))
            assertEquals("$que: not listed", listadas, copies)
            assertTrue("$que: not listed", request.importCopies.isEmpty())
            assertTrue("$que: not told", dichas.isEmpty())
            if (deImportar) {
                val texto = if (importa) app.seguridad.imports.IMPORT_COPY_VAULT_CHANGED else app.seguridad.imports.IMPORT_COPY_MASTER_CHANGED
                assertEquals(que, CopyResult.Failed(texto), dicho)
            } else {
                assertNull(que, results.first().copies)
                assertEquals(que, if (importa) clock else null, results.first().writtenAt)
            }
        }
    }

    /** R91-4: a provider that keeps the ids and still shows the name of before the rename: a copy on a list is never a temporary one. */
    @Test fun unaCopiaApuntadaConNombreTemporalNoSeBorra() = runTest {
        for (a6 in listOf(false, true)) for (cual in listOf("previous", "import", "new")) {
            val que = "$cual, A6: $a6"
            limpia()
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget().apply { idsEstables = true }
            val a = auto(s, target, shared = false) // With no other vault in the folder, a near temporary copy goes too.
            threeCopies(s, target)
            assertTrue(a.copyBeforeImport() is CopyResult.Saved)
            val importada = request.importCopies.single()
            val viejas = copies
            clock += 60_000
            var vista = 0
            target.alListar = { l ->
                l.map {
                    val esa = when (cual) {
                        "new" -> it.name == nueva
                        "previous" -> it.id == viejas.last()
                        else -> it.id == importada
                    }
                    if (esa) BackupEntry(it.id, it.name + ".tmp").also { vista++ } else it
                }
            }
            if (a6) {
                // Only the oldest is asked for: the others are under the password of now.
                assertNull(que, a.replaceOldCopies(viejas.take(1)).error)
            } else {
                s.upsert(note("x"))
                settle()
            }
            assertTrue("$que: reached", vista > 0)
            assertEquals("$que: only what was asked for", if (a6) viejas.take(1) else emptyList(), target.pedidos)
            assertTrue("$que: the new one is there", nueva in target.files)
            assertEquals(que, if (a6) 3 else 4, copies.size)
            assertEquals(que, listOf(importada), request.importCopies)
            assertNull(que, results.last().error)
            assertEquals(que, a6, results.last().replaced)
            assertEquals("$que: a listed one is not told as unlisted", 0, results.last().unlistedLeft)
        }
    }

    /** R92: a provider that keeps the ids and shows every file with the name of before the rename. */
    private val conNombresDeAntes = { l: List<BackupEntry> -> l.map { if (it.name.endsWith(".tmp")) it else BackupEntry(it.id, it.name + ".tmp") } }

    /** An A6 request for the copies listed now, saved with the vault locked and done by the copy of the next unlock. */
    private suspend fun TestScope.a6AlDesbloquear(s: VaultStore, a: AutoBackup) {
        s.lock()
        runCurrent()
        a.replaceOldCopies()
        assertTrue(replaceFlag)
        clock += 60_000
        s.unlock(master.toCharArray())
        esperaLasListas()
    }

    /**
     * R92: if the folder shows the copy just written with a temporary name, the names of that list say nothing: whole copies
     * on no list (of the vault before an import, or of another vault) are not deleted as temporary ones. A6 ends and says how many.
     */
    @Test fun siLaNuevaSaleConNombreTemporalNoSeBorraNingunTemporal() = runTest {
        for ((importada, compartida) in listOf(true to false, true to true, false to true)) {
            val que = if (importada) "after an import, shared: $compartida" else "another vault's, days old"
            limpia()
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget().apply {
                idsEstables = true
                alListar = conNombresDeAntes
            }
            val a = auto(s, target, shared = compartida)
            val ajenas = if (importada) {
                val export = s.exportText()!!
                val own = threeCopies(s, target)
                clock += 60_000
                copies = emptyList() // As the settings do with an import: every list is forgotten.
                s.importReplace(export, master.toCharArray())
                own
            } else {
                setOf("seguridad-auto-20261020-100000.sgbak", "seguridad-antes-de-importar-20261021-100000.sgbak").onEach { target.files[it] = byteArrayOf(1) }
            }
            s.upsert(note("x"))
            settle()
            esperaLasListas()
            assertEquals("$que: nothing asked to be deleted", emptyList<String>(), target.pedidos)
            assertTrue(que, results.all { it.error == null })
            assertEquals("$que: only the new ones are listed", target.files.size - ajenas.size, copies.size)
            val destinos = copies
            assertTrue(que, destinos.isNotEmpty())
            a6AlDesbloquear(s, a)
            assertEquals("$que: only its targets", destinos, target.pedidos)
            assertEquals(que, ajenas + nombreDeAhora(), target.files.keys.toSet())
            assertEquals(que, clock, results.last().writtenAt)
            assertNull(que, results.last().error)
            assertTrue("$que: it ends", results.last().replaced)
            assertEquals("$que: the others are told", ajenas.size, results.last().unlistedLeft)
            assertFalse(que, replaceFlag)
        }
    }

    /** The name of a copy made at [clock]. */
    private fun nombreDeAhora() =
        "seguridad-auto-" + java.time.format.DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss").format(java.time.Instant.ofEpochMilli(clock).atZone(ZoneOffset.UTC)) + ".sgbak"

    /** R92: an A6 that ends with names of before asks for no copy more: the ones made after the change are not pushed out. */
    @Test fun conNombresViejosA6NoRepiteCopias() = runTest {
        val s = opened()
        val target = MemoryTarget().apply {
            idsEstables = true
            alListar = conNombresDeAntes
        }
        val a = auto(s, target, keep = { 5 })
        threeCopies(s, target)
        target.files["seguridad-auto-20261020-100000.sgbak"] = byteArrayOf(1)
        a6AlDesbloquear(s, a)
        val escritas = target.writes
        val quedan = target.files.keys.toSet()
        assertEquals(setOf("seguridad-auto-20261020-100000.sgbak", nueva), quedan)
        repeat(6) { i ->
            s.lock()
            runCurrent()
            clock += 60_000
            s.unlock(master.toCharArray())
            settle()
            esperaLasListas()
            assertEquals("unlock $i", escritas, target.writes)
        }
        assertEquals(quedan, target.files.keys.toSet())
    }

    /** R92: whatever names the folder shows, a target still there keeps the request. */
    @Test fun unDestinoSinBorrarDejaA6PendienteAunqueLosNombresNoValgan() = runTest {
        val s = opened()
        val target = MemoryTarget().apply {
            idsEstables = true
            alListar = conNombresDeAntes
        }
        val a = auto(s, target)
        val own = threeCopies(s, target).sorted()
        val destinos = copies
        target.undeletable = { it == own.first() }
        a6AlDesbloquear(s, a)
        assertEquals("reached", destinos, target.pedidos)
        assertEquals(setOf(own.first(), nueva), target.files.keys.toSet())
        assertEquals(AUTO_BACKUP_OLD_NOT_DELETED, results.last().error)
        assertFalse(results.last().replaced)
        assertTrue(replaceFlag)
        assertEquals(destinos.take(1), request.replaceTargets)
    }

    /**
     * R92: names of before in only one of the two lists of an A6 are enough: it ends and the leftover counts as a copy on no
     * list. With the names right again, the next copy deletes it.
     */
    @Test fun cuandoLosNombresVuelvenSeLimpianLosRestos() = runTest {
        for (enLaPrimera in listOf(true, false)) {
            val que = "names of before in the ${if (enLaPrimera) "first" else "second"} list"
            limpia()
            val s = opened(store(tmp.newFolder()))
            val target = MemoryTarget().apply { idsEstables = true }
            val a = auto(s, target)
            threeCopies(s, target)
            val destinos = copies
            val resto = "seguridad-auto-20200101-000000.sgbak.tmp"
            target.files[resto] = byteArrayOf(1)
            // With the names right in the first list it is tried: it has to be refused to be there still.
            target.undeletable = { it == resto }
            val deAntes = mutableListOf<Boolean>()
            target.alListar = { l ->
                deAntes += target.pedidos.isEmpty() == enLaPrimera
                if (deAntes.last()) conNombresDeAntes(l) else l
            }
            a6AlDesbloquear(s, a)
            assertEquals("$que: reached", listOf(enLaPrimera, !enLaPrimera), deAntes)
            assertEquals("$que: tried only with the names right", destinos.size + if (enLaPrimera) 0 else 1, target.pedidos.size)
            assertEquals(que, setOf(resto, nueva), target.files.keys.toSet())
            assertNull(que, results.last().error)
            assertTrue("$que: it ends", results.last().replaced)
            assertEquals("$que: the leftover is told", 1, results.last().unlistedLeft)
            assertFalse(que, replaceFlag)
            target.alListar = null
            target.undeletable = { false }
            clock += 60_000
            s.upsert(note("y"))
            settle()
            assertEquals(que, setOf(nueva, nombreDeAhora()), target.files.keys.toSet())
            assertNull(que, results.last().error)
        }
    }

    /** R91-7: a temporary copy the folder does not delete is told, with no A6 and no copy too many. */
    @Test fun unTemporalQueNoSeBorraSeAvisa() = runTest {
        val s = opened()
        val target = MemoryTarget()
        target.files["seguridad-auto-20200101-000000.sgbak.tmp"] = byteArrayOf(1)
        target.callaYNoBorra = true
        auto(s, target)
        s.upsert(note("1"))
        settle()
        assertEquals("reached", 1, target.pedidos.size)
        assertEquals(AUTO_BACKUP_OLD_NOT_DELETED, results.single().error)
        assertEquals(clock, results.single().writtenAt)
        assertEquals(1, copies.size)
    }

    /** The vault may be replaced while the list is waited for: nothing of the one before is deleted, listed nor said. */
    @Test fun siSeImportaMientrasSeEsperaLaListaNoSeBorraNiSeApunta() = runTest {
        for (acabaBien in listOf(true, false)) {
            limpia()
            val s = opened(store(tmp.newFolder()))
            val export = s.exportText()!!
            val target = MemoryTarget()
            auto(s, target, keep = { 3 })
            threeCopies(s, target)
            clock += 60_000
            var pedidas = 0
            target.alListar = { l -> if (++pedidas == 1 || !acabaBien) throw IOException("cargando") else l }
            results.clear()
            s.upsert(note("x"))
            settle()
            assertEquals("$acabaBien: reached", 1, pedidas)
            assertTrue(results.isEmpty())
            s.importReplace(export, master.toCharArray())
            target.failWrite = IOException("no more copies") // The import asks for one of its own: not of this test.
            advanceTimeBy(4_001)
            runCurrent()
            assertEquals("$acabaBien", if (acabaBien) 2 else 3, pedidas)
            val r = results.first()
            assertNull("$acabaBien: not listed", r.copies)
            assertNull("$acabaBien: no notice of the vault of before", r.error)
            assertTrue("$acabaBien", target.pedidos.isEmpty())
        }
    }

    /** The vault deleted while the list is waited for ([AutoBackup]'s scope cancelled): nothing more is done nor recorded. */
    @Test fun siSeCancelaMientrasSeEsperaLaListaNoSigue() = runTest {
        val s = opened()
        val target = MemoryTarget()
        val job = Job(backgroundScope.coroutineContext[Job])
        var pedidas = 0
        val dichos = ArrayList<AutoBackupResult>()
        target.alListar = { pedidas++; throw IOException("cargando") }
        val a = oneTargetBackup(
            s, folder = { FOLDER }, open = { target }, kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + job),
            now = { clock }, lastCopyAt = { lastCopy }, onResult = { dichos += it }, zone = ZoneOffset.UTC,
        )
        runCurrent()
        a.requestOne(FOLDER)
        settle()
        assertEquals("reached", 1, pedidas)
        job.cancel()
        esperaLasListas()
        assertEquals(1, pedidas)
        assertTrue(dichos.isEmpty())
    }
}

private const val FOLDER = "content://com.android.externalstorage.documents/tree/primary%3ACopias"
