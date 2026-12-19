// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import app.seguridad.crypto.KdfParams
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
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
import kotlin.coroutines.CoroutineContext

/**
 * 2.1.2, R-1 to R-4: what was asked for before a lock (the [VaultStore.lockEpoch] of the tap, or of the moment the upgrade's
 * dialog was shown) is never done after it, even if the vault was opened again meanwhile; and «He olvidado la contraseña»
 * is never cut half way.
 */
class VaultStoreSinceLockTest {
    @get:Rule val tmp = TemporaryFolder()

    private var clock = 1_800_000_000_000L
    private val master = "maestra-de-prueba-r4"
    private val file get() = File(tmp.root, "vault.bin")

    /** Holds the next block dispatched after [holdNext] until [release]; every other block runs at once. */
    private class OneShotGate : CoroutineDispatcher() {
        private var held: Runnable? = null
        var holdNext = false
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (holdNext && held == null) {
                holdNext = false
                held = block
            } else {
                block.run()
            }
        }
        val holding: Boolean get() = held != null
        fun release() {
            held?.also { held = null }?.run()
        }
    }

    private fun store(io: CoroutineDispatcher = Dispatchers.Unconfined, compute: CoroutineDispatcher = Dispatchers.Unconfined) = VaultStore(
        file, io, compute, now = { clock }, kdf = { KdfParams(1024, 1, 1) },
        elapsed = { clock }, clockHighWater = { clock }, trashClockMark = { clock },
    )

    private fun login(id: String, tags: List<String> = emptyList()) =
        VaultEntry(id, EntryType.LOGIN, "Acceso $id", password = "clave-$id", createdAt = 0, updatedAt = 0, tags = tags)

    private fun VaultStore.data() = (state.value as VaultState.Unlocked).data

    private suspend fun open(io: CoroutineDispatcher = Dispatchers.Unconfined): VaultStore = store(io).apply {
        load()
        create(master.toCharArray())
        upsert(login("a"))
        upsert(login("b"))
    }

    /** The epoch of a tap, then a lock and the vault opened again: what that tap asked for is now old. */
    private suspend fun VaultStore.staleEpoch(): Int {
        val since = lockEpoch
        lock()
        unlock(master.toCharArray())
        assertTrue(state.value is VaultState.Unlocked)
        return since
    }

    @Test fun addAllAfterALockSavesNothing() = runTest {
        val s = open()
        val since = s.staleEpoch()
        assertFalse(s.addAll(listOf(login("c")), since))
        assertEquals(setOf("a", "b"), s.data().live.map { it.id }.toSet())
        assertTrue(s.addAll(listOf(login("c")), s.lockEpoch))
        assertEquals(setOf("a", "b", "c"), s.data().live.map { it.id }.toSet())
    }

    @Test fun moveEntriesAfterALockMovesNothing() = runTest {
        val s = open()
        val folder = s.createFolder("Banco", null)!!
        val since = s.staleEpoch()
        assertEquals(0, s.moveEntries(setOf("a"), folder.id, since))
        assertNull(s.data().live.single { it.id == "a" }.folderId)
        assertEquals(1, s.moveEntries(setOf("a"), folder.id, s.lockEpoch))
    }

    @Test fun setFavoriteAfterALockChangesNothing() = runTest {
        val s = open()
        val since = s.staleEpoch()
        assertEquals(0, s.setFavorite(setOf("a", "b"), true, since))
        assertTrue(s.data().live.none { it.favorite })
        assertEquals(2, s.setFavorite(setOf("a", "b"), true, s.lockEpoch))
    }

    @Test fun addTagAfterALockChangesNothing() = runTest {
        val s = open()
        val since = s.staleEpoch()
        assertEquals(0, s.addTag(setOf("a"), "Viajes", since))
        assertTrue(s.data().live.all { it.tags.isEmpty() })
        assertEquals(1, s.addTag(setOf("a"), "Viajes", s.lockEpoch))
    }

    @Test fun trashAfterALockMovesNothing() = runTest {
        val s = open()
        val since = s.staleEpoch()
        assertEquals(emptySet<String>(), s.trash(setOf("a"), since))
        assertTrue(s.data().trash.isEmpty())
        assertEquals(setOf("a"), s.trash(setOf("a"), s.lockEpoch))
    }

    @Test fun restoreAfterALockBringsNothingBack() = runTest {
        val s = open()
        assertEquals(setOf("a"), s.trash(setOf("a"), s.lockEpoch))
        val since = s.staleEpoch()
        assertEquals(0, s.restore(setOf("a"), since))
        assertEquals(listOf("a"), s.data().trash.map { it.id })
        assertEquals(1, s.restore(setOf("a"), s.lockEpoch))
    }

    /** «Deshacer» brings back only with the epoch of its move: a lock since (even with the vault open again) forgets it. */
    @Test fun undoAfterALockBringsNothingBack() = runTest {
        val s = open()
        val undo = UndoTrash(s, elapsed = { clock })
        assertEquals(1, undo.moveToTrash(setOf("a"), s.lockEpoch))
        s.staleEpoch()
        assertEquals(0, undo.undo())
        assertEquals(listOf("a"), s.data().trash.map { it.id })
    }

    /** A move asked for before a lock: nothing goes and nothing is offered to undo. */
    @Test fun undoMoveAfterALockMovesNothing() = runTest {
        val s = open()
        val undo = UndoTrash(s, elapsed = { clock })
        val since = s.staleEpoch()
        assertEquals(0, undo.moveToTrash(setOf("a"), since))
        assertEquals(0, undo.offer.value)
        assertTrue(s.data().trash.isEmpty())
    }

    /** M-2: «Borrar carpeta» with its entries to the trash, asked for before a lock: nothing goes. */
    @Test fun deleteFolderAfterALockChangesNothing() = runTest {
        val s = open()
        val folder = s.createFolder("Banco", null)!!
        assertEquals(1, s.moveEntries(setOf("a"), folder.id, s.lockEpoch))
        val since = s.staleEpoch()
        assertFalse(s.deleteFolder(folder.id, FolderDeletion.TRASH, since))
        assertEquals(listOf(folder.id), s.data().folders.map { it.id })
        assertTrue(s.data().trash.isEmpty())
        assertTrue(s.deleteFolder(folder.id, FolderDeletion.TRASH, s.lockEpoch))
        assertEquals(listOf("a"), s.data().trash.map { it.id })
    }

    /** M-2: deleting an entry (to the trash) or the identity (for good), asked for before a lock: nothing goes. */
    @Test fun deleteAfterALockDeletesNothing() = runTest {
        val s = open()
        assertTrue(s.upsert(VaultEntry("me", EntryType.IDENTITY, "Yo", identitySeed = "AAAA", createdAt = 0, updatedAt = 0)))
        val since = s.staleEpoch()
        assertFalse(s.delete("a", since))
        assertFalse(s.delete("me", since))
        assertEquals(setOf("a", "b", "me"), s.data().live.map { it.id }.toSet())
        assertTrue(s.data().trash.isEmpty())
        assertTrue(s.delete("a", s.lockEpoch))
        assertTrue(s.delete("me", s.lockEpoch))
        assertEquals(setOf("b"), s.data().live.map { it.id }.toSet())
    }

    /** M-2: «Restaurar esta versión», asked for before a lock: the entry stays as it is. */
    @Test fun restoreVersionAfterALockChangesNothing() = runTest {
        val s = open()
        clock += 1_000L
        assertTrue(s.upsert(login("a").copy(password = "otra-clave")))
        val version = s.data().live.single { it.id == "a" }.history.single()
        val since = s.staleEpoch()
        assertFalse(s.restoreVersion("a", version.savedAt, since))
        assertEquals("otra-clave", s.data().live.single { it.id == "a" }.password)
        assertTrue(s.restoreVersion("a", version.savedAt, s.lockEpoch))
        assertEquals("clave-a", s.data().live.single { it.id == "a" }.password)
    }

    @Test fun completeUpgradeAfterALockSavesNothing() = runTest {
        file.writeText(javaClass.getResourceAsStream("/seguridad/vault-1.4.3.json")!!.use { it.readBytes() }.decodeToString())
        val s = store().apply { load() }
        s.unlock("maestra-de-prueba-143".toCharArray())
        assertTrue(s.pendingUpgrade.value)
        val shown = s.lockEpoch // The dialog was shown.
        s.lock()
        s.unlock("maestra-de-prueba-143".toCharArray()) // Opened again: the dialog is shown again, with its own epoch.
        assertTrue(s.pendingUpgrade.value)
        assertFalse(s.completeUpgrade(shown))
        assertTrue(s.pendingUpgrade.value)
        assertFalse(file.readText().contains("\"version\":4"))
        assertTrue(s.completeUpgrade(s.lockEpoch))
        assertTrue(file.readText().contains("\"version\":4"))
    }

    @Test fun openAttachmentAfterALockDuringDecryptReturnsNull() = runTest {
        val io = OneShotGate()
        val s = open(io)
        assertTrue(s.addAttachment("a", ByteArrayInputStream(byteArrayOf(1, 2, 3)), "a.bin"))
        val ref = s.data().live.single { it.id == "a" }.attachments.single()
        assertArrayEquals(byteArrayOf(1, 2, 3), s.openAttachment("a", ref.id))
        var result: ByteArray? = byteArrayOf(9)
        io.holdNext = true
        val job = launch(start = CoroutineStart.UNDISPATCHED) { result = s.openAttachment("a", ref.id) }
        assertTrue(io.holding) // Decrypting.
        s.lock()
        s.unlock(master.toCharArray()) // Even opened again.
        io.release()
        job.join()
        assertNull(result)
        assertNotNull(s.openAttachment("a", ref.id))
    }

    @Test fun destroyIsNotCancelledHalfway() = runTest {
        val io = OneShotGate()
        val s = open(io)
        s.lock()
        io.holdNext = true
        val job = launch(start = CoroutineStart.UNDISPATCHED) { s.destroy() }
        assertTrue(io.holding)
        job.cancel() // The screen left while the vault was being deleted.
        io.release()
        job.join()
        assertFalse(file.exists())
        assertEquals(VaultState.NoVault, s.state.value)
    }

    /** A store that is no longer the active vault (a switch came first) deletes nothing. */
    @Test fun destroyOfAVaultNotActiveDeletesNothing() = runTest {
        var active = true
        val s = VaultStore(
            file, Dispatchers.Unconfined, Dispatchers.Unconfined, now = { clock }, kdf = { KdfParams(1024, 1, 1) },
            elapsed = { clock }, clockHighWater = { clock }, trashClockMark = { clock }, active = { active },
        ).apply { load(); create(master.toCharArray()); lock() }
        active = false
        assertFalse(s.destroy())
        assertTrue(file.exists())
        active = true
        assertTrue(s.destroy())
        assertFalse(file.exists())
    }

    // Final review of 2.1.2, B1-2: the irreversible ones (borrar para siempre, vaciar la papelera, borrar el historial,
    // quitar un adjunto), «Duplicar» and the upserts of contacts, identity and codes take the epoch of the tap too.

    @Test fun deleteForeverAfterALockDeletesNothing() = runTest {
        val s = open()
        s.trash(setOf("a", "b"), s.lockEpoch)
        val since = s.staleEpoch()
        assertEquals(0, s.deleteForever(setOf("a"), since))
        assertEquals(setOf("a", "b"), s.data().trash.map { it.id }.toSet())
        assertEquals(1, s.deleteForever(setOf("a"), s.lockEpoch))
    }

    @Test fun emptyTrashAfterALockDeletesNothing() = runTest {
        val s = open()
        s.trash(setOf("a"), s.lockEpoch)
        val since = s.staleEpoch()
        assertEquals(0, s.emptyTrash(since))
        assertEquals(setOf("a"), s.data().trash.map { it.id }.toSet())
        assertEquals(1, s.emptyTrash(s.lockEpoch))
    }

    @Test fun clearHistoryAfterALockClearsNothing() = runTest {
        val s = open()
        s.upsert(login("a").copy(title = "Acceso a, otro título"))
        assertTrue(s.data().live.single { it.id == "a" }.history.isNotEmpty())
        val since = s.staleEpoch()
        assertFalse(s.clearHistory("a", since))
        assertTrue(s.data().live.single { it.id == "a" }.history.isNotEmpty())
        assertTrue(s.clearHistory("a", s.lockEpoch))
    }

    @Test fun removeAttachmentAfterALockRemovesNothing() = runTest {
        val s = open()
        assertTrue(s.addAttachment("a", ByteArrayInputStream(byteArrayOf(1, 2, 3)), "a.bin"))
        val ref = s.data().live.single { it.id == "a" }.attachments.single()
        val since = s.staleEpoch()
        assertFalse(s.removeAttachment("a", ref.id, since))
        assertEquals(1, s.data().live.single { it.id == "a" }.attachments.size)
        assertTrue(s.removeAttachment("a", ref.id, s.lockEpoch))
    }

    @Test fun duplicateAfterALockMakesNothing() = runTest {
        val s = open()
        val since = s.staleEpoch()
        assertNull(s.duplicate("a", since))
        assertEquals(2, s.data().live.size)
        assertNotNull(s.duplicate("a", s.lockEpoch))
    }

    @Test fun upsertWithTheEpochOfATapBeforeALockSavesNothing() = runTest {
        val s = open()
        val since = s.staleEpoch()
        assertFalse(s.upsert(login("c"), since))
        assertEquals(setOf("a", "b"), s.data().live.map { it.id }.toSet())
        assertTrue(s.upsert(login("c"), s.lockEpoch))
    }

    /**
     * code-review CR-3 (and director D-1, tagging): a move, a tagging or a folder deletion that came back undone because
     * of a lock (R-4) says «La bóveda se bloqueó…» (texts already in use, HISTORY_ALL_LOCKED and SAVE_LOCKED) instead of
     * closing as if it were done; one done, or with nothing to change, says nothing.
     */
    @Test fun aChangeUndoneByALockSaysSo() = runTest {
        val s = open()
        val folder = s.createFolder("Banco", null)!!
        val since = s.staleEpoch()
        val moved = s.moveEntries(setOf("a"), folder.id, since)
        assertEquals(SAVE_LOCKED, s.lockedSinceText(moved > 0, since, SAVE_LOCKED))
        val deleted = s.deleteFolder(folder.id, FolderDeletion.TRASH, since)
        assertEquals(HISTORY_ALL_LOCKED, s.lockedSinceText(deleted, since, HISTORY_ALL_LOCKED))

        val now = s.lockEpoch
        assertNull(s.lockedSinceText(s.moveEntries(setOf("a"), folder.id, now) > 0, now, SAVE_LOCKED))
        // Nothing to change (already there): 0, but no lock, so no text.
        assertEquals(0, s.moveEntries(setOf("a"), folder.id, now))
        assertNull(s.lockedSinceText(false, now, SAVE_LOCKED))
        assertNull(s.lockedSinceText(s.deleteFolder(folder.id, FolderDeletion.TRASH, now), now, HISTORY_ALL_LOCKED))

        // Director D-1: tagging a selection undone by a lock says so; one done says nothing ("a" went to the trash with
        // its folder just above, so only "b" is live).
        val tagSince = s.staleEpoch()
        val tagged = s.addTag(setOf("b"), "trabajo", tagSince)
        assertEquals(0, tagged)
        assertEquals(SAVE_LOCKED, s.lockedSinceText(tagged > 0, tagSince, SAVE_LOCKED))
        val tagNow = s.lockEpoch
        val taggedNow = s.addTag(setOf("b"), "trabajo", tagNow)
        assertEquals(1, taggedNow)
        assertNull(s.lockedSinceText(taggedNow > 0, tagNow, SAVE_LOCKED))
    }
}
