// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 3.0, part 1, task 1.7 (design I-6): the copy `seguridad-antes-de-3-0-` while it waits, taken out of [VaultStore] as
 * [PendingUpgrade] is. From the first opening of a vault the 2.1.x left (its mark,
 * [app.seguridad.settings.VaultSettings.copiaAntesDe30], not set) until that copy is made or «Seguir sin copia» is chosen,
 * nothing writes the vault file or an attachment, nor deletes one: the file on disk stays byte for byte the one the 2.1.x
 * wrote, and the copy is of that file, not of one written again.
 *
 * It holds the attachments the copy takes ([refs]: those of the data **as they are on disk**, read before the opening
 * emptied the trash of what was due, so the copy never names in its vault file an attachment it does not carry) and the
 * bookkeeping file the opening would have saved ([held]: the last master check, a key wrapped again, the trash emptied),
 * which waits to be saved after the copy. The store decides when the vault opens, locks and saves, and keeps every rule
 * about its mutex and its epoch; every change but those of [afterUnlock] is made with [opening] held, the store's lock
 * between [VaultStore.lock] and the last step of an opening.
 */
internal class PendingCoreCopy(private val opening: Any) {
    private val _notice = MutableStateFlow<CoreCopyNotice?>(null)

    /**
     * [VaultStore.coreCopyNotice] (RP-9, owner's decision): the copy made, told once: the automatic one with its name, or
     * the one exported from the dialog. Kept in memory only (lost if Android closes the app first: the copy is in its
     * place all the same), across a lock as the 2.0 keeps its own, until [noticeShown]. Never set by «Seguir sin copia»
     * nor by a copy made late (after [UPGRADE_COPY_WAIT_MS], when the user was already asked).
     */
    val notice: StateFlow<CoreCopyNotice?> = _notice.asStateFlow()

    /** The copy was made and the choice applied ([VaultStore.completeCoreCopy] or the automatic way): tell it once. */
    fun told(what: CoreCopyNotice) {
        _notice.value = what
    }

    /** The notice was shown, or the vault is gone. */
    fun noticeShown() {
        _notice.value = null
    }

    /** The attachments the copy takes; not null exactly while the copy waits ([pending]). */
    @Volatile var refs: List<AttachmentRef>? = null
        private set

    /** The bookkeeping file the opening holds back until the copy (null when there is none: an upgrade to v4 holds its own). */
    @Volatile var held: VaultFile? = null
        private set

    /** Whether the copy waits: every save is refused, and every write and deletion waits. */
    val pending: Boolean get() = refs != null

    private val _blocking = MutableStateFlow(false)

    /**
     * [VaultStore.coreCopyBlocking]: true for as long as [pending], the copy in the folder running or the user being asked.
     * The automatic copies and their rotation wait for it to be false (AutoBackup): none of them goes out, nor deletes a
     * copy of the 2.1.x, before the copy before 3.0 or «Seguir sin copia» (unlike the upgrade to v4, whose copies only
     * wait while its copy runs: accepted difference D-3.0-1, RP-6 of the director). A lock makes it false; the next
     * opening sets it again.
     */
    val blocking: StateFlow<Boolean> = _blocking.asStateFlow()

    private val _asking = MutableStateFlow(false)

    /** [VaultStore.coreCopyPending]: the user has to choose (only once there is a choice to make, as the upgrade). */
    val asking: StateFlow<Boolean> = _asking.asStateFlow()

    /** [VaultStore.coreAutoCopyFailed]: there was a folder and its copy was not made. */
    @Volatile var autoCopyFailed: Boolean = false
        private set

    /** [VaultStore.coreAutoCopyNotDone]: that copy had not ended after [UPGRADE_COPY_WAIT_MS] (as audit D-1). */
    @Volatile var autoCopyNotDone: Boolean = false
        private set

    /** With [opening] held: the vault opened; [refs] not null when the copy waits, with what the opening [held] back. */
    fun openedWith(refs: List<AttachmentRef>?, held: VaultFile?) {
        this.refs = refs
        this.held = if (refs == null) null else held
        _asking.value = false
        autoCopyFailed = false
        autoCopyNotDone = false
        _blocking.value = refs != null
    }

    /** With [opening] held: a lock, an opening cut short, or the copy done; the file on disk stays as it is. */
    fun drop() = openedWith(null, null)

    /**
     * Right after an opening that left the copy waiting, with the store's mutex free (so the copy can read the file on
     * disk): the copy in the automatic copies' folder ([copyBefore], AutoBackup.copyBeforeCore; what it throws counts as a
     * failed copy). When it is made, [complete] sets the mark and saves what was held back. Otherwise the user is asked
     * ([asking]) unless the vault locked meanwhile ([stillOpen] false, or nothing waits any more), saying whether a
     * folder's copy failed or had not ended after [waitMs] (then only the wait ends: the copy goes on in AutoBackup's
     * scope and, made late, is listed with the import copies). True when it ended with the copy done. Not cancelled with
     * the caller.
     */
    suspend fun afterUnlock(
        copyBefore: suspend () -> CopyResult?,
        complete: suspend () -> Boolean,
        stillOpen: () -> Boolean,
        waitMs: Long = UPGRADE_COPY_WAIT_MS,
    ): Boolean =
        withContext(NonCancellable) {
            // As [PendingUpgrade.afterUnlock] (audit D-1 and its recheck D-1.m2).
            var waited = true
            var made: CopyResult? = null
            val copy = try {
                withTimeoutOrNull(waitMs) { copyBefore().also { made = it; waited = false } }
            } catch (e: Exception) {
                waited = false
                CopyResult.Failed(AUTO_BACKUP_FAILED) // No copy: the user chooses.
            } ?: if (waited) CopyResult.Failed(AUTO_BACKUP_FAILED) else made
            if (copy is CopyResult.Saved && complete()) {
                told(CoreCopyNotice.Automatic(copy.where)) // RP-9: told once.
                return@withContext true
            }
            synchronized(opening) {
                if (pending && stillOpen()) {
                    autoCopyFailed = copy != null && copy !is CopyResult.Saved
                    autoCopyNotDone = waited
                    _asking.value = true
                }
            }
            false
        }
}

/** 3.0, task 1.7, RP-9: what [VaultStore.coreCopyNotice] tells once: where the copy before 3.0 went. */
sealed interface CoreCopyNotice {
    /** Made in the automatic copies' folder, named [name] (a file name, never a path nor a URI). */
    data class Automatic(val name: String) : CoreCopyNotice

    /** Exported from the dialog («Exportar una copia antes») to the place the user chose. */
    data object Manual : CoreCopyNotice
}
