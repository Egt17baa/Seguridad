// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import app.seguridad.core.Notice
import app.seguridad.crypto.CryptoFailure
import app.seguridad.imports.IMPORT_COPY_FAILED
import app.seguridad.imports.IMPORT_COPY_LOCKED
import app.seguridad.imports.IMPORT_COPY_MASTER_CHANGED
import app.seguridad.imports.IMPORT_COPY_NO_FOLDER
import app.seguridad.imports.IMPORT_COPY_NO_PERMISSION
import app.seguridad.imports.IMPORT_COPY_VAULT_CHANGED
import app.seguridad.imports.IMPORT_COPY_VAULT_PROBLEM
import app.seguridad.imports.IMPORT_COPY_WRITE_FAILED
import app.seguridad.settings.AUTO_BACKUP_KEEP_CHOICES
import app.seguridad.settings.AUTO_BACKUP_KEEP_DEFAULT
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.time.DateTimeException
import kotlin.math.abs
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * A folder the automatic copies go to (on Android, a folder chosen with the system picker). Names are plain file
 * names inside that folder; every call may block, and throws on any failure (a revoked permission is a
 * SecurityException, a folder that is gone a FileNotFoundException).
 */
interface BackupTarget {
    /**
     * Creates an empty file named [name] and returns that very file: it is written, renamed or deleted through the
     * result, never looked up again by its name (a provider may give it another name, or allow two with one name).
     */
    suspend fun create(name: String): BackupFile

    /**
     * The files in the folder whose names start with [prefix]; IOException if the folder says that it does not show them all. A
     * list with no such notice may still be short: [AutoBackup] only trusts one that brings a file known to be there. The
     * exception (R91): deleting the only copy there was leaves none to look for; then it is gone only if the delete gave no
     * error either.
     */
    fun list(prefix: String): List<BackupEntry>

    /** The names starting with [prefix] that are seen, all or not: only to give a new copy a free one, never to tell what is gone. */
    fun nombres(prefix: String): Set<String> = list(prefix).mapTo(HashSet()) { it.name }

    /**
     * Asks to delete the file whose [BackupEntry.id] is [id]; IOException if it is not seen (seeing it is enough, whether or not
     * the folder shows the rest). Only a later [list] tells that it went.
     */
    fun delete(id: String)
}

/** A file in a [BackupTarget]: [id] is the provider's handle for it (on Android, its document id), [name] what it is called. */
data class BackupEntry(val id: String, val name: String)

/** A file [BackupTarget.create] made. */
interface BackupFile {
    /** Its [BackupEntry.id] as it is now (a rename may change it). */
    val id: String

    /** False when the provider says it cannot rename it: the copy is then written straight under its real name. */
    val canRename: Boolean get() = true

    /** Lets [writer] fill the file; [writer]'s stream is closed afterwards. */
    suspend fun write(writer: suspend (OutputStream) -> Unit)

    /** Renames it to [to], a name not in the folder; throws if the provider cannot. */
    fun rename(to: String)

    fun delete()
}

/** How long after the last saved change the copy is made. */
const val AUTO_BACKUP_DEBOUNCE_MS = 3_000L

const val AUTO_BACKUP_PREFIX = "seguridad-auto-"
private const val SUFFIX = ".sgbak"
private const val TEMP_SUFFIX = ".tmp"

/** The temporary names this class writes: the only files it deletes by name. They are cut copies, unless the
 * folder shows a complete one with the name of before its rename (R92: [AutoBackup] then deletes none). */
private val TEMP_NAME = Regex("seguridad-auto-[0-9]{8}-[0-9]{6}\\.sgbak\\.tmp")

/** The names of complete copies: only counted (COPIAS-2), never deleted by name (NV-2). */
private val COPY_NAME = Regex("seguridad-auto-[0-9]{8}-[0-9]{6}\\.sgbak")

/**
 * 1.4.0: the copy made just before «Importar de otra app» ([AutoBackup.copyBeforeImport]), in the same folder, with a
 * name of its own so the rotation never takes it for one of its copies: it is never rotated nor counted in [keep].
 */
const val IMPORT_COPY_PREFIX = "seguridad-antes-de-importar-"

/** [TEMP_NAME] for [IMPORT_COPY_PREFIX]: a cut import copy, deleted with the automatic ones' leftovers. */
private val IMPORT_TEMP_NAME = Regex("seguridad-antes-de-importar-[0-9]{8}-[0-9]{6}\\.sgbak\\.tmp")

/** [COPY_NAME] for [IMPORT_COPY_PREFIX]: only counted by the «copias sin apuntar» notice, never deleted by name. */
private val IMPORT_COPY_NAME = Regex("seguridad-antes-de-importar-[0-9]{8}-[0-9]{6}\\.sgbak")

/**
 * The copies the 2.x made just before a vault passed to format v4. The 3.0 makes none (R46), but its folder may be the one
 * of the 2.x: the whole ones are only counted as unlisted, never listed nor deleted by name; the cut ones
 * ([UPGRADE_TEMP_NAME]) are deleted, as any other temporary copy left behind.
 */
const val UPGRADE_COPY_PREFIX = "seguridad-antes-de-2-0-"

/** [TEMP_NAME] for [UPGRADE_COPY_PREFIX]. */
private val UPGRADE_TEMP_NAME = Regex("seguridad-antes-de-2-0-[0-9]{8}-[0-9]{6}\\.sgbak\\.tmp")

/** [COPY_NAME] for [UPGRADE_COPY_PREFIX]: only counted by the «copias sin apuntar» notice, never deleted by name. */
private val UPGRADE_COPY_NAME = Regex("seguridad-antes-de-2-0-[0-9]{8}-[0-9]{6}\\.sgbak")

/**
 * 2.1.2, R-16: the date in the name of any of the temporary copies above ([TEMP_NAME], [IMPORT_TEMP_NAME],
 * [UPGRADE_TEMP_NAME]).
 */
private val TEMP_STAMP = Regex("seguridad-(?:auto-|antes-de-importar-|antes-de-2-0-)([0-9]{8}-[0-9]{6})\\.sgbak\\.tmp")

/** 2.1.2, R-16: a temporary copy begun longer ago than this is a leftover; a newer one may be another vault's, being written. */
private const val STALE_TEMP_MS = 24L * 60 * 60 * 1000

/** 3.3 bis (R84): how many times a list that is not to be trusted is asked for, and the wait between one and the next. */
private const val LIST_TRIES = 3
private const val LIST_RETRY_MS = 2_000L

/**
 * What [AUTO_BACKUP_PREFIX], [IMPORT_COPY_PREFIX] and [UPGRADE_COPY_PREFIX] start with: the rotation lists the folder once
 * for all.
 */
private const val COPIES_PREFIX = "seguridad-"

private val STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

// Shown in Ajustes. Fixed texts: never a path, a URI, an attachment name or what an exception said.
const val AUTO_BACKUP_NO_PERMISSION = "La app ya no tiene permiso para usar la carpeta de la copia automática. Vuelve a elegirla."
const val AUTO_BACKUP_NO_FOLDER = "No se encuentra la carpeta de la copia automática: puede que se haya borrado. Vuelve a elegirla."
const val AUTO_BACKUP_WRITE_FAILED = "No se pudo escribir la copia automática en la carpeta elegida. ¿Queda espacio?"
const val AUTO_BACKUP_VAULT_PROBLEM = "No se pudo hacer la copia automática: un adjunto falta o está dañado, o la bóveda no cabe en una copia. " +
    "Exporta la bóveda a mano para ver el motivo."
const val AUTO_BACKUP_FAILED = "No se pudo hacer la copia automática."

/** 3.0, task 3.2: only when the copy was not made; without memory after it, the texts of what was not deleted. */
const val AUTO_BACKUP_NO_MEMORY = "No hay memoria suficiente para hacer la copia automática."

/**
 * R-6 (final review of the Abogado Digital): the next copy does try again, as the copies not deleted stay on the list (a
 * normal rotation) or as targets of the saved request (a replacement whose request is saved; it stays until every target
 * went). Only where that holds: otherwise [AUTO_BACKUP_OLD_NOT_DELETED_NO_RETRY].
 */
const val AUTO_BACKUP_OLD_NOT_DELETED =
    "La copia automática se hizo, pero no se pudieron borrar las antiguas. Se volverá a intentar en la próxima copia."

/**
 * A replacement with no request saved behind it (an import dropped it while the copy was written, or it could not be
 * saved): nothing tries those copies again, so no promise that it will.
 */
const val AUTO_BACKUP_OLD_NOT_DELETED_NO_RETRY = "La copia automática se hizo, pero no se pudieron borrar las antiguas."

/**
 * 2.1.2, R-1 of the Abogado's final ruling: a replacement where every target went and every leftover it tried went, and
 * all that holds it up is a temporary copy of the last [STALE_TEMP_MS] in a folder shared with another vault (R-16): it
 * may be another vault's copy being written now, so it is not deleted yet. Only the text changes: what is deleted, and
 * when, is as with [AUTO_BACKUP_OLD_NOT_DELETED]. The retry is as true as there (the request stays saved, and at the
 * latest [STALE_TEMP_MS] later that copy is stale and goes); without a request saved, [AUTO_BACKUP_TEMP_LEFT_NO_RETRY].
 */
const val AUTO_BACKUP_TEMP_LEFT_NO_RETRY =
    "La copia automática se hizo, pero en la carpeta queda una copia a medio escribir que aún no se puede borrar."
const val AUTO_BACKUP_TEMP_LEFT = "$AUTO_BACKUP_TEMP_LEFT_NO_RETRY Se volverá a intentar en la próxima copia."

// «Borrar las copias automáticas anteriores y hacer una nueva» (tras cambiar la contraseña maestra).
// Only what is true whatever the folder holds: the copies deleted are those the app had listed (COPIAS-2). O-2 (final
// review of the Abogado Digital): the colon keeps «que la app tenía apuntadas» from being read as said of «contraseña».
const val AUTO_BACKUP_REPLACED =
    "Se hizo una copia nueva y se borraron las copias automáticas y las de antes de importar " +
        "hechas antes del cambio de contraseña: las que la app tenía apuntadas en esta carpeta. " +
        "Las que hayas cambiado de nombre, copiado o movido a otro sitio (otra carpeta o la nube) o mandado a la papelera " +
        "pueden seguir ahí."

/**
 * 2.0, task 8: [AUTO_BACKUP_REPLACED] when the vault has several folders for its copies: each one deleted only the copies
 * it had listed.
 */
const val AUTO_BACKUP_REPLACED_SEVERAL =
    "Se hizo una copia nueva en cada carpeta y se borraron las copias automáticas y las de antes de importar " +
        "hechas antes del cambio de contraseña: las que la app tenía apuntadas en cada carpeta. " +
        "Las que hayas cambiado de nombre, copiado o movido a otro sitio (otra carpeta o la nube) o mandado a la papelera " +
        "pueden seguir ahí."

/**
 * COPIAS-2: added to [AUTO_BACKUP_REPLACED] when [n] files with a copy's name, not on the app's list, are left in the folder
 * ([severalFolders]: in the folders, 2.0, task 8).
 */
fun autoBackupUnlistedText(n: Int, severalFolders: Boolean = false): String {
    // Task 8, round 3: with several folders the count is of the moment each folder replaced its copies (maybe an earlier
    // pass), and the text says so.
    if (severalFolders) {
        return if (n == 1) {
            "Al borrar las copias anteriores, en las carpetas quedaba 1 copia con nombre de copia de la app (automática, de " +
                "antes de importar o de antes de la 2.0) que la app no tenía apuntada (por ejemplo, de antes de la versión 1.2.1 o de otra bóveda): " +
                "no se ha borrado y puede que se abra con una contraseña anterior. Si no la necesitas, bórrala a mano."
        } else {
            "Al borrar las copias anteriores, en las carpetas quedaban $n copias con nombre de copia de la app (automáticas, " +
                "de antes de importar o de antes de la 2.0) que la app no tenía apuntadas (por ejemplo, de antes de la versión 1.2.1 o de otra " +
                "bóveda): no se han borrado y puede que se abran con una contraseña anterior. Si no las necesitas, bórralas a mano."
        }
    }
    return if (n == 1) {
        "En la carpeta queda 1 copia con nombre de copia de la app (automática, de antes de importar o de antes de la 2.0) que la app no tenía " +
            "apuntada (por ejemplo, de antes de " +
            "la versión 1.2.1 o de otra bóveda): no se ha borrado y puede que se abra con una contraseña anterior. Si no la " +
            "necesitas, bórrala a mano."
    } else {
        "En la carpeta quedan $n copias con nombre de copia de la app (automáticas, de antes de importar o de antes de la 2.0) que la app no " +
            "tenía apuntadas (por ejemplo, de antes " +
            "de la versión 1.2.1 o de otra bóveda): no se han borrado y puede que se abran con una contraseña anterior. Si no " +
            "las necesitas, bórralas a mano."
    }
}

const val AUTO_BACKUP_REPLACE_WAITS = "Se hará en cuanto abras la bóveda con la contraseña nueva."

/**
 * 2.0, task 8 (review M-3): how long after a failed copy opening the app does not try that target again (the next unlock,
 * a change saved or its A6 request still do).
 */
const val RETRY_AFTER_FAILURE_MS = 5 * 60_000L

/** Task 8, round 4: a new id for an A6 request (a random UUID, as text). */
internal fun newA6RequestId(): String = java.util.UUID.randomUUID().toString()

/** 2.0, task 8: what [AutoBackup.runDue] says after [n] copies made by the calendar. */
fun scheduledCopiesText(n: Int): String = if (n == 1) "Se hizo la copia con calendario." else "Se hicieron $n copias con calendario."

/**
 * How a copy went: [folder] is the one it was made for (as [AutoBackup]'s folder gave it), [writtenAt] when the copy
 * was taken (its name's time) if it was written, even when [error] says its old copies could not be deleted; [error]
 * null when all went well. [copies] is, after a written copy, the ids of this app's copies in that folder, oldest
 * first, to keep for the next rotation (only the new one with [addsCopies]); null when nothing was written (the list stays
 * as it was).
 */
data class AutoBackupResult(
    val folder: String,
    val writtenAt: Long?,
    val error: String?,
    val copies: List<String>? = null,
    /**
     * This copy replaced the old ones ([AutoBackup.replaceOldCopies]): written, and every target and every leftover
     * temporary copy (which may be a complete one under the old password) deleted (CR-1, M3), or, where the
     * folder shows the names of before, counted in [unlistedLeft] (R92). Once recorded, the saved request is done. False
     * when any was left ([error] then says so): the request stays.
     */
    val replaced: Boolean = false,
    /** Nothing was written: [AutoBackup.replaceOldCopies] was asked while the vault was locked, to be done after the next unlock. */
    val replaceRequested: Boolean = false,
    /**
     * With [replaceRequested]: the ids of the copies to replace (those listed when it was asked, M4). After an attempt
     * that wrote a copy: the targets still left; null when this result says nothing about them (they stay as saved).
     */
    val replaceTargets: List<String>? = null,
    /** The failure ([error]) this result tells the user about for the pending request, to be saved with it (M2); null if none. */
    val toldKey: String? = null,
    /** [AutoBackup.replaceOldCopies] was asked again with the vault open: what was told for the request starts again. */
    val newRequest: Boolean = false,
    /**
     * [VaultStore.generation] when the copy started; null when nothing was written. The settings keep [copies] only if
     * it is still the vault's when this is recorded (CADENAS-3).
     */
    val generation: Long? = null,
    /**
     * After [replaced]: the files left in the folder with exactly a copy's name (R92: or with its temporary one, where the
     * folder shows the new copy so) that are not on the list (made before 1.2.1, before choosing another folder and coming back, by another vault, or by someone else). Never deleted, only
     * counted, so the text does not claim more than was done (COPIAS-2).
     */
    val unlistedLeft: Int = 0,
    /**
     * 1.4.0: after a written copy, the import copies ([AutoBackup.copyBeforeImport]) still listed and still in the folder,
     * in the order they were made: those a replacement deleted, or that are gone, are no longer on it. Null when this
     * result says nothing about them (the list stays as saved).
     */
    val importCopies: List<String>? = null,
    /**
     * Task 8, round 3 (D-3): the vault's change mark ([VaultStore.changeMark]) read before the copy, kept by the target
     * ([BackupTargetSettings.copiedMark]) once the copy is written and listed; null when unknown or nothing was written.
     */
    val mark: String? = null,
    /** Task 8, round 4: the A6 request this result is of ([A6State.id], or [LEGACY_A6_REQUEST]); null when it is of none. */
    val request: String? = null,
    /** Task 8, round 4: with [replaced], how many of the copies asked to be deleted were deleted. */
    val deleted: Int = 0,
    /**
     * Task 8, round 4: in an outcome told to the user ([AutoBackup.replaceOutcome]), its text, written by [a6Text] when it
     * was posted (frozen: the dialog never writes its own).
     */
    val text: String? = null,
    /** Round 5 (m-7): with [text], the summary it told ([a6Summary]). */
    val summary: A6Summary? = null,
    /** Round 6: with [summary], the [a6Snapshot] it told, kept as [A6State.said] once the user closes it. */
    val said: String? = null,
    /**
     * R89-4: [copies] is only the copy just written, to be added to the list saved, not a list in its place: after a failure, or
     * for a copy under the password of before, no list read before this result is ever written.
     */
    val addsCopies: Boolean = false,
)

/** How [AutoBackup.copyBeforeImport] went. */
sealed interface CopyResult {
    /** The copy is complete under the name [where] (a file name, never a path or a URI). */
    data class Saved(val where: String) : CopyResult

    /** No copy; [message] is a fixed Spanish text that says nothing was imported. */
    data class Failed(val message: String) : CopyResult
}

/**
 * Writes `seguridad-backup` copies ([VaultStore.exportBackup], still encrypted with the master password) of one vault to
 * its targets (2.0, task 8: up to [VaultLimits.BACKUP_TARGETS_MAX] folders, [targets], read again before each copy), as
 * `seguridad-auto-AAAAMMDD-HHMMSS.sgbak`, each keeping its newest [BackupTargetSettings.keep] copies (3, 5 or 10;
 * anything else counts as 5). Copies are made one at a time ([lock]), in the order of the targets, in [scope] (off the
 * main thread), never two at once:
 * - a [BackupSchedule.ON_CHANGE] target gets one [AUTO_BACKUP_DEBOUNCE_MS] after the last change saved
 *   ([VaultStore.revision]), and at the unlock when one was missed ([VaultStore.lastChangeSavedAt] newer than its
 *   [BackupTargetSettings.lastAt]), as 1.x did;
 * - a target with a calendar gets one only from [runDue], when [due] says so: at the unlock and when the app is opened
 *   (no background work, no WorkManager, no permission), and only if the vault changed since that target's last copy
 *   (owner's decision D-3: [VaultStore.changeMark] against [BackupTargetSettings.copiedMark]); never skipped are an A6
 *   request, a copy that waited for the unlock, the first copy to a target; a skip writes, rotates and dates nothing;
 * - any target gets one after [request] (a folder just chosen, «Hacer una copia ahora»), and at the unlock if one waited
 *   for it, or for its A6 request.
 *
 * Each copy is first written under a `.tmp` name and only renamed once complete, so a folder never holds a cut copy with
 * the real name. A provider that cannot rename gets it written straight under the real name (deleted if that fails), the
 * only way to have a copy there at all. A name already in the folder is never reused (the next free second is), so no
 * complete copy is deleted to make room. A target only ever deletes the copies it made itself (its own
 * [BackupTargetSettings.copies], by id, never by name alone) and temporary files with exactly this class's names (2.1.2,
 * R-16: only this copy's own, or one begun more than 24 hours from now, as a nearer one may be another vault's; final
 * review, B1-4: any, when no other vault copies to that folder; R92: none while the folder shows the copy just written with a
 * temporary name), never the copy just written, and only after a copy was written and checked.
 *
 * Copies are only made from an open vault, where [VaultStore.exportBackup] checks every attachment against its SHA-256:
 * a copy due while the vault is locked waits, and is made as soon as the vault is opened again. A lock in the middle
 * stops the copies that follow (they wait for the unlock). This object is of one vault (AppContainer keeps one per
 * vault, with its own store): it never writes another vault's copy, and a copy whose vault was replaced while it was
 * written (an import, a new vault, [VaultStore.generation]) is left in its folder unlisted.
 *
 * [replaceOldCopies] makes a copy now in each target and then deletes the old copies (after a change of master password,
 * whose old copies still open with the old one, A6): the new copy first, so that a failure never leaves the folder with
 * none, by id from the target's own lists only. Asked while the vault is locked, each target's request is handed to
 * [onResult] ([AutoBackupResult.replaceRequested]) to be saved with the ids listed at that moment, its targets (M4); the
 * first copy of that target after the next unlock, even after a restart, whatever its calendar, deletes them. The request
 * is done in a target ([AutoBackupResult.replaced], which clears it there) only when every target and every leftover
 * temporary copy is gone (CR-1, M3) or, R92, counted as unlisted, and the target then saves its result for the
 * request ([BackupTargetSettings.replaceDone], with the request's id, round 4). What is told comes from [a6Summary] and [a6Text] only, kept in [replaceOutcome] until the
 * user has been told ([replaceOutcomeShown]); each different failure is told once per request (M2).
 *
 * Nothing here can close the app or touch the vault: every outcome goes to [onResult], failures as a fixed Spanish
 * message (never a path, a URI or what an exception said), with [AutoBackupResult.folder] the target it was for. With no
 * target, none usable, or no vault, nothing happens. The one exception (limit L-3.3): with no memory left even to build the
 * outcome, the app closes; the vault loses nothing, and the copy just written may stay in its folder unlisted.
 */
@OptIn(FlowPreview::class)
class AutoBackup(
    private val store: VaultStore,
    /** The vault's targets as they are saved now, in their order; read again before each copy. */
    private val targets: () -> List<BackupTargetSettings>,
    /** A target's folder, to write to; null if it cannot be used. */
    private val open: (String) -> BackupTarget?,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    /** Keeps the result before the next copy starts (it holds [AutoBackupResult.copies]); must not throw. */
    private val onResult: suspend (AutoBackupResult) -> Unit,
    /** The time zone of the calendar and of the copies' names; null: the phone's, read at each use (it may change). */
    private val zone: ZoneId? = null,
    /**
     * Keeps the id of an import copy (or of before 2.0) just written to the target [folder], made from the vault of
     * [generation] (VaultStore.generation when it started); must not throw. Waited for before the next copy, as [onResult].
     */
    private val onImportCopy: suspend (folder: String, id: String, generation: Long, oldPassword: Boolean) -> Unit = { _, _, _, _ -> },
    /**
     * Task 8, round 4: the vault's A6 request as saved ([A6State], with what was last told of it); null when none. Kept in
     * memory when not given (tests of one folder).
     */
    a6: (() -> A6State?)? = null,
    /**
     * Saves the A6 request ([A6State]); must not throw. True when it was saved (round 5, m-2: a request whose id is not saved
     * is not made). Kept in memory when not given.
     */
    onA6: (suspend (A6State) -> Boolean)? = null,
    /**
     * 2.1.2, C-2: a copy (automatic or before importing) written to the target [folder] under the master password of before
     * (it changed while the copy was written) that the folder refused to delete: [id] joins the old copies of the A6 dialog
     * open now ([MasterChanged.addOldCopy]); must not throw.
     */
    private val onOldPasswordCopy: (folder: String, id: String) -> Unit = { _, _ -> },
    /**
     * Final review of 2.1.2, B1-4: whether another vault of the phone has a target in the folder [uri] ([sameFolder]),
     * read at each rotation. False: every temporary copy with the app's names and a readable date is this vault's, a
     * leftover deleted at once, as in 2.1.1. True (the default, the safe side): R-16's rule, a temporary copy of the last
     * [STALE_TEMP_MS] may be the other vault's, being written now.
     */
    private val folderShared: (uri: String) -> Boolean = { true },
) {
    @Volatile private var a6InMemory: A6State? = null
    private val a6: () -> A6State? = a6 ?: { a6InMemory }
    private val onA6: suspend (A6State) -> Boolean = onA6 ?: { a6InMemory = it; true }

    private val requests = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** A change was saved since the last debounced run: the [BackupSchedule.ON_CHANGE] targets get a copy. */
    private val changed = AtomicBoolean(false)

    /** The targets [request] asked a copy for, made at the next debounced run. */
    private val asked: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** The targets whose copy was due while the vault was locked: made when the vault is next open. */
    private val pending: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val _replacing = MutableStateFlow(false)

    /** True while [replaceOldCopies] works (also after the screen that asked for it was recreated). */
    val replacing: StateFlow<Boolean> = _replacing.asStateFlow()

    private val outcome = Notice<AutoBackupResult>()

    /**
     * How a replacement that ran by itself (it was asked for while locked) went, until [replaceOutcomeShown]: it lives with
     * this object, not with a screen, so an activity re-created meanwhile still shows it, and once shown it is gone. One
     * outcome for all the targets ([publish]): its [AutoBackupResult.text] is [a6Text]'s, from what each target saved for the
     * request of now ([a6Summary]); «replaced» only when every target of now replaced for it. Closing it keeps what it said
     * ([replaceOutcomeShown]).
     */
    val replaceOutcome: StateFlow<AutoBackupResult?> = outcome.value

    /**
     * The user has been told [shown], the outcome that was on screen. Only that one goes: an outcome that arrived between
     * showing it and closing it is still told (compare-and-set by identity, [Notice]).
     */
    fun replaceOutcomeShown(shown: AutoBackupResult) {
        outcome.shown(shown)
        // Round 5 (m-7): what was said is kept once the user closed it, not when it was posted, so a process death before
        // it was seen tells it again (at the next unlock, [runDue]). Round 6: what is kept is what the targets in the
        // request held then ([a6Snapshot]); nothing is kept that silences the request for good.
        val said = shown.said ?: return
        val request = shown.summary?.request ?: return
        scope.launch {
            lock.withLock {
                val state = a6()
                if (currentA6Request(state) == request) {
                    val _ = onA6((state ?: A6State(request)).copy(said = said))
                }
            }
        }
    }

    private val scheduled = Notice<String>()

    /** Guards [scheduled] and [scheduledEpoch] together (review M-1 of task 8). */
    private val scheduledLock = Any()

    /** The [VaultStore.lockEpoch] of the run that posted [scheduled]. */
    private var scheduledEpoch = -1

    /**
     * 2.0, task 8 (design «Copias»: «se hace la copia y se dice»): what [runDue] did by the calendar
     * ([scheduledCopiesText]), until shown ([takeScheduled]). Posted only if no lock came during that run, and dropped at
     * every lock, so it is never shown after one.
     */
    val scheduledNotice: StateFlow<String?> = scheduled.value

    /**
     * The screen is about to show [shown]: it is gone from [scheduledNotice] whatever this says, and true only if no lock
     * came since it was posted (a lock and an unlock too quick for the collector still count, by the lock epoch).
     */
    fun takeScheduled(shown: String): Boolean = synchronized(scheduledLock) {
        val current = scheduled.value.value === shown && scheduledEpoch == store.lockEpoch && store.state.value is VaultState.Unlocked
        scheduled.shown(shown)
        current
    }

    /** Posts [scheduledCopiesText] of [n] copies, only while the lock epoch is still [epoch], the run's. */
    private fun postScheduled(n: Int, epoch: Int) = synchronized(scheduledLock) {
        if (n > 0 && store.lockEpoch == epoch && store.state.value is VaultState.Unlocked) {
            scheduledEpoch = epoch
            scheduled.post(scheduledCopiesText(n))
        }
    }

    /** Review M-4 of task 8: the [VaultStore.revision] each target last copied, so a change copied already is not copied again. */
    private val copiedRevision = ConcurrentHashMap<String, Long>()

    /** Review M-3 of task 8: when each target's last copy failed (in memory), so opening the app does not retry it at once. */
    private val failedAt = ConcurrentHashMap<String, Long>()

    /** One copy at a time: the collector's, [runDue]'s, [replaceOldCopies]'s and the copies before importing never overlap. */
    private val lock = Mutex()

    init {
        scope.launch {
            // drop(1): the revision the store starts with is not a change.
            val changes = store.revision.drop(1).map { changed.set(true) }
            val due = merge(changes, requests).debounce(AUTO_BACKUP_DEBOUNCE_MS).map { true }
            // Each time the vault is opened (not each change saved while it is open: those wait for the debounce).
            val opened = store.state.map { it is VaultState.Unlocked }.distinctUntilChanged().filter { it }.map { false }
            // One collector: copies never overlap.
            merge(due, opened).collect { isDue -> if (isDue) runChanged() else runDue(now(), afterUnlock = true) }
        }
        scope.launch {
            // A lock drops what the calendar's copies said: never shown after it.
            store.state.map { it is VaultState.Unlocked }.distinctUntilChanged().filter { !it }.collect {
                synchronized(scheduledLock) { scheduled.value.value?.let(scheduled::shown) }
            }
        }
    }

    /**
     * Makes a copy soon (after [AUTO_BACKUP_DEBOUNCE_MS]) even without a change, to the target of [folder] (a folder just
     * chosen, «Hacer una copia ahora»), whatever its calendar; with the vault locked it waits for the unlock.
     */
    fun request(folder: String) {
        asked += folder
        requests.tryEmit(Unit)
    }

    /**
     * The debounced run: the [BackupSchedule.ON_CHANGE] targets after a change, and the targets [request] asked for. A
     * target with an A6 request does it with this copy, as 1.x did. Each target is read again just before its copy, inside
     * [lock] (review I-3 of task 8): an import or a change of master password during the copy of the one before is seen.
     */
    private suspend fun runChanged() {
        val notices = ArrayList<AutoBackupResult>()
        lock.withLock {
            val since = store.generation
            val change = changed.getAndSet(false)
            val told = toldInRequests()
            val revision = store.revision.value
            for (uri in targets().map { it.uri }) {
                val wanted = asked.remove(uri)
                val t = target(uri) ?: continue
                if (!wanted && !(change && t.schedule == BackupSchedule.ON_CHANGE)) continue
                // Review M-4: the state of now was already copied there (the app was opened meanwhile): no second copy.
                if (!wanted && !t.replacePending && copiedRevision[uri] == revision) continue
                val result = attempt(uri, if (t.replacePending) Replace(withOld(uri, t.replaceTargets), announce = true, told = told, request = t.requestId) else null) ?: continue
                if (t.replacePending) notices += result
            }
            // Round 3 (N-4): decided inside the lock, from one read of the targets, and only while the vault is still the
            // one of this run.
            tell(notices, since)
        }
    }

    /** 2.0, task 8 (review M-2): [runDue] in this object's scope, so a deletion of the vault cancels it with the rest. */
    fun launchDue(now: Long) {
        scope.launch { runDue(now) }
    }

    /**
     * 2.0, task 8: called when the vault is unlocked (here, [afterUnlock]) and when the app is opened ([launchDue]): makes,
     * one at a time and in the order of the targets, the copies that are due at [now]: a target with a calendar when [due]
     * says so, an [BackupSchedule.ON_CHANGE] one when a change was missed, any one that waited for the unlock or has an A6
     * request. Each target is read again just before its copy, inside [lock] (review I-3). With the vault locked, nothing
     * is written: the unlock runs this again. A lock in the middle stops the copies that follow. A target whose copy failed
     * is not tried again when the app is opened within [RETRY_AFTER_FAILURE_MS] (review M-3), only at the next unlock, its
     * A6 request, or later. Returns once they are done; cancelled with this object's scope.
     */
    suspend fun runDue(now: Long, afterUnlock: Boolean = false) {
        val notices = ArrayList<AutoBackupResult>()
        var byCalendar = 0
        var epoch = 0
        lock.withLock {
            epoch = store.lockEpoch
            val since = store.generation
            if (afterUnlock) failedAt.clear()
            val told = toldInRequests()
            for (uri in targets().map { it.uri }) {
                val t = target(uri) ?: continue
                val replace = t.replacePending
                val waited = uri in pending
                val calendar = t.schedule != BackupSchedule.ON_CHANGE && t.due(now, zone())
                val run = replace || waited || calendar || (t.schedule == BackupSchedule.ON_CHANGE && missed(t))
                if (!run) continue
                // Locked: nothing is written, and nothing is kept as pending either: the unlock runs this again, from
                // what is saved then (the calendar, A6, a change missed), so a clock corrected meanwhile makes no copy.
                if (store.state.value !is VaultState.Unlocked) continue
                if (!replace && !waited && failedLately(uri, now)) continue
                // D-3 (owner, 13-11-2026): a copy by the calendar is skipped while the vault has not changed since this
                // target's last copy. Never an A6 request, a copy that waited (it may be one asked by hand), the first copy
                // to a target, nor one «con cada cambio». A skip does nothing: no write, no rotation, no new date (it stays due).
                if (calendar && !replace && !waited && t.lastAt != null && t.copiedMark != null && t.copiedMark == store.changeMark()) continue
                val result = attempt(uri, if (replace) Replace(withOld(uri, t.replaceTargets), announce = true, told = told, request = t.requestId) else null) ?: continue
                if (replace) notices += result
                if (calendar && result.writtenAt != null && result.copies != null) byCalendar++
            }
            // Round 5 (m-7): at an unlock the summary is told again if it was never closed (a process death lost it).
            if (afterUnlock) publish(notices, since) else tell(notices, since)
        }
        postScheduled(byCalendar, epoch)
    }

    /** Whether the last copy to [uri] failed less than [RETRY_AFTER_FAILURE_MS] before [now] (a clock set back: no). */
    private fun failedLately(uri: String, now: Long): Boolean = failedAt[uri]?.let { now >= it && now - it < RETRY_AFTER_FAILURE_MS } == true

    /**
     * Review I-2 of task 8: the failures already told for the A6 request, which is one per change of master password
     * whatever the number of targets: those told in any target that still has it. A failure is told once in all.
     */
    private fun toldInRequests(): Set<String> = targets().filter { it.replacePending }.flatMapTo(HashSet()) { it.replaceTold }

    /**
     * M2 and round 4: what a pass that A6 targets tried ([notices], one per target that tried) tells, under [lock], at the end
     * of the pass that began with the vault's generation [since]. Nothing with no notices.
     */
    private suspend fun tell(notices: List<AutoBackupResult>, since: Long) {
        if (notices.isEmpty()) return
        publish(notices, since)
    }

    /**
     * Rounds 4 and 6: tells, under [lock], what [a6Decide] says (the one place that decides whether to speak or not): the
     * failures of [notices] not told yet for the request (review I-2 of round 1: once in all), and the summary of the
     * request of now ([a6Summary], from what each target saved, read once now) when the targets in the request hold
     * something the last summary the user closed ([A6State.said]) did not. The text is [a6Text]'s, frozen in the outcome
     * with what it said ([AutoBackupResult.said], kept when the user closes it, [replaceOutcomeShown]). An import since
     * [since] (round 3, N-4) tells no summary: the request is gone.
     */
    private suspend fun publish(notices: List<AutoBackupResult>, since: Long) {
        val told = notices.mapNotNull { it.toldKey }.distinct()
        val decision = a6Decide(targets(), a6(), told, store.generation == since, store.masterMark()) ?: return
        val summary = decision.summary
        val base = when {
            notices.size == 1 -> notices.single()
            notices.isEmpty() -> AutoBackupResult("", null, null)
            else -> combined(notices, null, replaced = false)
        }
        outcome.post(
            base.copy(
                error = told.joinToString("\n").ifEmpty { null },
                replaced = summary != null && summary.notReplaced == 0,
                unlistedLeft = summary?.unlisted ?: 0,
                toldKey = told.firstOrNull(),
                text = a6Text(told, summary),
                summary = summary,
                said = decision.snapshot.takeIf { summary != null },
            ),
        )
    }

    /**
     * Round 4: a target that had the A6 request waiting was removed, or its folder changed (Ajustes): the summary of the
     * request is told if it changed (it may be the end of the request: every folder left replaced).
     */
    fun retell() {
        // Round 5 (m-6): not waited for: a copy going on (a slow provider) never holds up Ajustes; it comes by [replaceOutcome].
        scope.launch { lock.withLock { publish(emptyList(), store.generation) } }
    }

    /** One result for the dialog out of each target's: [error] its text, the copies left unlisted added up. */
    private fun combined(results: List<AutoBackupResult>, error: String?, replaced: Boolean) = AutoBackupResult(
        folder = results.first().folder,
        writtenAt = results.mapNotNull { it.writtenAt }.maxOrNull(),
        error = error,
        replaced = replaced,
        toldKey = error,
        unlistedLeft = results.sumOf { it.unlistedLeft },
    )

    /**
     * Makes a copy now in every target and, once each is written and checked, deletes that target's other copies (the
     * ids on its own lists, never a file by its name) and the leftover temporary ones. Returns one [AutoBackupResult] for
     * all ([AutoBackupResult.error] the first target's failure, null when all went well; [AutoBackupResult.unlistedLeft]
     * added up). If a target's new copy fails nothing is deleted there. With the vault locked (as it is right after a
     * change of master password) nothing can be copied yet: each target's request is given to [onResult] to be saved, and
     * it returns [AUTO_BACKUP_REPLACE_WAITS] ([AUTO_BACKUP_FAILED] if one could not be saved). With no target or no vault
     * it returns [AUTO_BACKUP_FAILED]. The work is not cancelled with the caller.
     *
     * Each call is a new A6 request, with an id of its own and the vault's master mark ([A6State], rounds 4 and 6), saved
     * first: if it cannot be saved, it returns [AUTO_BACKUP_FAILED] and no target is touched (round 5, m-2). A target it
     * cannot even try records its failure as every other ([failedFor]). The answer names its request
     * ([AutoBackupResult.request]): the dialog that asked shows only that request's summary (round 6, m-1).
     *
     * [targets] are the copies to replace: the app passes those listed when the password changed ([MasterChanged]), so
     * neither the first request nor a «Volver a intentarlo» ever deletes a copy made after the change (m2 of the CR
     * re-review); each target only deletes those on its own lists. A pending request uses what it still has to delete.
     * Null (tests, and a request with no snapshot) means every copy listed now.
     */
    suspend fun replaceOldCopies(targets: List<String>? = null): AutoBackupResult = scope.async { replaceNow(targets) }.await()

    private suspend fun replaceNow(asked: List<String>?): AutoBackupResult = lock.withLock {
        _replacing.value = true
        try {
            val all = targets()
            if (all.isEmpty()) return@withLock AutoBackupResult("", null, AUTO_BACKUP_FAILED)
            // Review I-3 of task 8: an import during the copies replaces the vault; the targets after it never say they
            // deleted copies of the vault of before (see [attempt]).
            val since = store.generation
            // Round 4: a new A6 request, with an id of its own: what the targets saved for an earlier one never counts.
            val request = newA6RequestId()
            // Round 5 (m-2): not saved, nothing is touched: otherwise the folders would keep a request the vault does not know.
            // Round 6 (I-2): with the vault's master mark of now, so a later change of the master password is known.
            if (!onA6(A6State(request, masterMark = store.masterMark())) || a6()?.id != request) {
                return@withLock AutoBackupResult("", null, AUTO_BACKUP_FAILED)
            }
            val results = ArrayList<AutoBackupResult>()
            for (uri in all.map { it.uri }) {
                val t = target(uri) ?: continue // Read again: removed meanwhile.
                // C-2: with the copies under a password of before that a folder refused to delete (maybe listed after the
                // dialog read [asked]). 2.1.2, R-13: a request saved earlier and still pending joins this one: its copies
                // are under a password of before too, and the new request replaces it, so they are never left out.
                // A pending request with no targets (saved before 1.3.0) adds none, as before: never a copy made after the
                // change of now (m2 of the CR re-review).
                val here = joined(withOld(uri, asked), if (t.replacePending) withOld(uri, t.replaceTargets).orEmpty() else emptyList())
                results += when (store.state.value) {
                    is VaultState.Unlocked -> {
                        // A failure here is reported: asked while open, it is not retried behind the user's back (unless a
                        // request saved while locked is still pending: it goes on, with the targets of both, and what it
                        // told starts again).
                        attempt(uri, Replace(here, announce = false, newRequest = true, since = since, request = request))
                            ?: if (store.state.value is VaultState.Locked) waitForUnlock(uri, here, request) else failedFor(uri, request)
                    }
                    is VaultState.Locked -> waitForUnlock(uri, here, request)
                    else -> failedFor(uri, request)
                }
            }
            if (results.isEmpty()) return@withLock AutoBackupResult("", null, AUTO_BACKUP_FAILED)
            // One target: its own result, as 1.x gave it. Round 6 (m-1): every answer names its request, so the dialog that
            // asked shows only that request's summary.
            if (results.size == 1) return@withLock results.single().copy(request = request)
            val error = results.firstNotNullOfOrNull { it.error }
            AutoBackupResult(
                folder = all.first().uri,
                writtenAt = results.mapNotNull { it.writtenAt }.maxOrNull(),
                // «Se hará en cuanto abras la bóveda» only when every target waits; a real failure wins over it.
                error = results.firstNotNullOfOrNull { r -> r.error?.takeIf { it != AUTO_BACKUP_REPLACE_WAITS } } ?: error,
                unlistedLeft = results.filter { it.replaced }.sumOf { it.unlistedLeft },
                request = request,
            )
        } finally {
            _replacing.value = false
        }
    }

    /**
     * Round 5 (m-2): [replaceOldCopies] could not even try the target [uri] (its folder not usable, the vault gone): the
     * failure is recorded as every other ([onResult]: the target is in [request], with no result for it), with a text that
     * promises no retry.
     */
    private suspend fun failedFor(uri: String, request: String): AutoBackupResult {
        val r = AutoBackupResult(uri, null, AUTO_BACKUP_FAILED, newRequest = true, request = request)
        onResult(r)
        return r
    }

    /** The vault is locked: the request is saved (through [onResult]) and the first copy after the next unlock does it. */
    private suspend fun waitForUnlock(uri: String, asked: List<String>?, request: String): AutoBackupResult {
        defer(uri)
        // M4: the copies listed when the password changed ([asked]; or, without them, those listed now, which are the
        // same while the vault has stayed locked since) are the ones to replace; later ones follow the target's keep.
        onResult(
            AutoBackupResult(
                uri, null, AUTO_BACKUP_REPLACE_WAITS, replaceRequested = true, replaceTargets = asked ?: target(uri)?.copies.orEmpty(),
                request = request,
            ),
        )
        // Not saved (a full disk): do not say it will be done.
        return AutoBackupResult(uri, null, if (target(uri)?.replacePending == true) AUTO_BACKUP_REPLACE_WAITS else AUTO_BACKUP_FAILED)
    }

    private fun zone(): ZoneId = zone ?: ZoneId.systemDefault()

    /** The target of [uri] as it is saved now; null once it is no longer one. */
    private fun target(uri: String): BackupTargetSettings? = targets().firstOrNull { it.uri == uri }

    /** [target], or [siFalla] if it cannot be read: once a copy is made, that never keeps it off its list (3.0, task 3.3). */
    private fun targetOr(uri: String, siFalla: BackupTargetSettings?): BackupTargetSettings? = try {
        target(uri)
    } catch (e: Throwable) {
        if (!e.esDeLaCarpeta()) throw e
        siFalla
    }

    /**
     * 3.0, task 3.3: a copy being made in [folder], with what was read before its snapshot ([attempt]), and [written] once it is
     * there (null again once it was deleted, [oldPassword]). Made before the copy, so noting it needs no memory.
     */
    private class EnCurso(val folder: BackupTarget, val at: Long, val generation: Long, val master: Long, val mark: String?) {
        var written: BackupEntry? = null
    }

    /**
     * The copy before «Importar de otra app» (spec «Confirmar: la copia y el guardado»), with the vault as it is: the
     * same `seguridad-backup` copy, with the same master password, as the automatic ones ([VaultStore.exportBackup]),
     * named `seguridad-antes-de-importar-AAAAMMDD-HHMMSS.sgbak`, in the first target that takes it (2.0, task 8: in the
     * order of the targets; one that fails is skipped, a lock or a vault replaced stops). Written like them: under a
     * `.tmp` name and renamed once complete, or straight under its name when the provider cannot rename (deleted if that
     * fails), so the folder never holds a cut copy with the real name. Its id goes to [onImportCopy] (that target's list
     * of import copies, which A6 replaces after a change of master password); it is never rotated.
     *
     * Null when there is no target (the caller asks where to save it). Otherwise [CopyResult.Saved] with its name, or
     * [CopyResult.Failed] with a fixed text (the first target's): the folder unusable, the vault locked or replaced while
     * it was written (that copy is left unlisted), or the write failing. It runs in this class's scope and under its
     * lock, so it never overlaps an automatic copy or its rotation, and the caller leaving cannot cut it between the
     * rename and the list.
     */
    suspend fun copyBeforeImport(): CopyResult? = scope.async { lock.withLock { copyBeforeAny(IMPORT_COPY_PREFIX, store::exportBackup) } }.await()

    /** [copyBeforeNow] in each target in order until one is saved; a lock or a vault replaced ends it at once. */
    private suspend fun copyBeforeAny(prefix: String, export: suspend (OutputStream) -> Boolean): CopyResult? {
        var first: CopyResult? = null
        for (t in targets()) {
            val r = copyBeforeNow(t.uri, prefix, export)
            if (r is CopyResult.Saved) return r
            if (r is CopyResult.Failed && (r.message == IMPORT_COPY_LOCKED || r.message == IMPORT_COPY_VAULT_CHANGED || r.message == IMPORT_COPY_MASTER_CHANGED)) return r
            if (first == null) first = r
        }
        return first
    }

    private suspend fun copyBeforeNow(uri: String, prefix: String, export: suspend (OutputStream) -> Boolean): CopyResult {
        return try {
            val target = open(uri) ?: return CopyResult.Failed(IMPORT_COPY_NO_FOLDER)
            if (store.state.value !is VaultState.Unlocked) return CopyResult.Failed(IMPORT_COPY_LOCKED)
            // As [attempt]: a copy whose vault was replaced while it was written is never listed as this vault's.
            val generation = store.generation
            // 2.1.2, C-2: as [attempt], the changes of the master password too.
            val master = store.masterChanges
            // A lock meanwhile refuses the copy, and schedules no automatic one (nothing changed in the vault).
            val written = copyTo(uri, target, now(), prefix, defer = false, export = export) ?: return CopyResult.Failed(IMPORT_COPY_LOCKED)
            if (store.generation != generation) return CopyResult.Failed(IMPORT_COPY_VAULT_CHANGED)
            // C-2 and O-2 of the Abogado Digital: the copy is under the password of before, so it is not the copy before
            // importing, and nothing is imported (decision R17 of 1.4.0: without a copy there is no import). It is deleted
            // at once; if the folder refuses, it goes to this target's import copies (which A6 deletes and the rotation
            // never touches), and to the A6 dialog open now.
            if (store.masterChanges != master) {
                if (!removed(target, written, generation)) {
                    // R91-2: replaced while the list was waited for: left there, unlisted, as any copy of a vault replaced.
                    if (store.generation != generation) return CopyResult.Failed(IMPORT_COPY_VAULT_CHANGED)
                    keepOld(uri, written.id)
                    try {
                        // Under the password of before: it also joins an A6 request saved for this folder (review m-1).
                        onImportCopy(uri, written.id, generation, true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        if (!e.esDeLaCarpeta()) throw e
                        // Not listed (a full disk, no memory): A6 counts it as unlisted, by its name, and [oldLeft] still has it.
                    }
                    tellOldPassword(uri, written.id)
                }
                return CopyResult.Failed(IMPORT_COPY_MASTER_CHANGED)
            }
            try {
                onImportCopy(uri, written.id, generation, false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (!e.esDeLaCarpeta()) throw e
                // Not listed (a full disk; no memory, R89-1): the copy is there all the same; A6 then counts it as unlisted, by its name.
            }
            // Audit FA-01 (2.1.2): looked at again once listed, as [attempt] does: a change of the master password while it
            // was listed (the A6 dialog read the copies without it) makes it a copy under the password of before. It stays
            // listed with the import copies (A6 deletes them, the rotation never), joins a saved A6 request and the dialog,
            // and nothing is imported (the vault is locked by the change, R66, and the text says why).
            if (store.masterChanges != master) {
                keepOld(uri, written.id)
                try {
                    onImportCopy(uri, written.id, generation, true)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    if (!e.esDeLaCarpeta()) throw e
                    // Not saved (a full disk, no memory): the copy is on the list of import copies and in [oldLeft] all the same.
                }
                tellOldPassword(uri, written.id)
                return CopyResult.Failed(IMPORT_COPY_MASTER_CHANGED)
            }
            CopyResult.Saved(written.name)
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            CopyResult.Failed(IMPORT_COPY_FAILED)
        } catch (e: Throwable) {
            CopyResult.Failed(
                when (e) {
                    is SecurityException -> IMPORT_COPY_NO_PERMISSION
                    is FileNotFoundException -> IMPORT_COPY_NO_FOLDER
                    is CryptoFailure -> IMPORT_COPY_VAULT_PROBLEM
                    is IOException -> IMPORT_COPY_WRITE_FAILED
                    else -> IMPORT_COPY_FAILED
                },
            )
        }
    }

    /**
     * A change saved after [t]'s last copy (or no copy yet): one was due when the app was closed. 3.3 bis (R84, B-1): the file's
     * time may come without milliseconds, so a change of the same second as the copy counts; at worst, a copy more.
     */
    private fun missed(t: BackupTargetSettings): Boolean = try {
        val changed = store.lastChangeSavedAt()
        val last = t.lastAt
        changed != null && (last == null || changed >= last - last % 1000)
    } catch (e: Exception) {
        false
    }

    /**
     * A replacement of the old copies: [targets] the ids to delete (null: every listed copy but the new one, as before
     * 1.3.0); [announce] when its failure may be told to the user ([AutoBackupResult.toldKey]); [newRequest] when it was
     * asked again just now.
     */
    private class Replace(
        val targets: List<String>?,
        val announce: Boolean,
        val newRequest: Boolean = false,
        /** The failures already told for this request, in any target (review I-2): not told again. */
        val told: Set<String> = emptySet(),
        /** [VaultStore.generation] when [replaceOldCopies] was asked: an import since makes it say it deleted nothing. */
        val since: Long? = null,
        /** Round 4: the id of the A6 request this replacement is for ([A6State.id], or [LEGACY_A6_REQUEST]). */
        val request: String = LEGACY_A6_REQUEST,
    )

    /**
     * One copy to the target of [uri], then its rotation ([replace]: its targets go too, see [rotate]). The result it gave
     * [onResult], or null if nothing was done (no longer a target, its folder not usable, no vault, or the vault locked,
     * which defers it). Call with [lock] held.
     */
    private suspend fun attempt(uri: String, replace: Replace?): AutoBackupResult? {
        val replaceAll = replace != null
        // C-2: a copy under the password of before that could not be deleted, told to the A6 dialog once it is listed.
        var leftOld: String? = null
        // Audit FA-01 (2.1.2): a copy checked against [VaultStore.masterChanges] ([master]) and then rotated, looked at again
        // once it is listed.
        var checked: String? = null
        var master = 0L
        // 3.0, task 3.3 (R88, T3): once [copyTo] gives the copy, no failure says that there is none.
        var enCurso: EnCurso? = null
        pending -= uri
        // Only for what was already told and for whether to tell ([nothingToRotate]): its lists may be of a vault an import is
        // replacing right now, so none is written (R89-4).
        val antes = target(uri) ?: return null
        // The last reading of the target: [antes], then the one after the copy.
        var ultimo = antes

        /**
         * What is said of the copy [written] if something fails after it, whatever it is: it is added to the list, with its time, and
         * the old ones stay. It never touches the folder again (R89, B-1). With no copy too many and no A6, there is nothing to tell.
         */
        fun trasEscribirla(c: EnCurso, written: BackupEntry): AutoBackupResult {
            if (store.generation != c.generation) return stale(uri, c.at, c.generation, replaceAll)
            if (store.masterChanges != c.master) {
                return oldPasswordLeft(uri, c, written, replace).also { leftOld = written.id }
            }
            checked = written.id
            val error = if (replace == null && ultimo.nothingToRotate()) null else AUTO_BACKUP_OLD_NOT_DELETED
            return AutoBackupResult(
                uri, c.at, error, listOf(written.id), generation = c.generation, replaceTargets = replace?.targets,
                newRequest = replace?.newRequest == true, mark = c.mark, request = replace?.request, addsCopies = true,
            )
        }
        val result = try {
            val folder = open(uri) ?: return null
            if (store.state.value !is VaultState.Unlocked) {
                defer(uri)
                return null
            }
            val at = now()
            // Read before the snapshot: if it is the same after the copy, no import, new vault or deletion came in between,
            // so the copy is of the vault the list belongs to. The vault's mutex only covers the snapshot, not the write
            // (a slow provider must not hold the vault), so an import can run while the copy is written (CADENAS-3).
            val generation = store.generation
            // Review M-4: the state this copy holds at least (read before its snapshot). D-3: its change mark, the same way.
            val revision = store.revision.value
            val mark = store.changeMark()
            // 2.1.2, C-2: read with the generation. A change of the master password while the copy is written (a slow
            // provider) leaves a copy that opens with the password of before ([VaultStore.masterChanges]).
            master = store.masterChanges
            val copia = EnCurso(folder, at, generation, master, mark)
            enCurso = copia
            val written = copyTo(uri, folder, at) ?: return null
            copia.written = written
            if (store.generation == generation && store.masterChanges == master) copiedRevision[uri] = revision
            if (store.generation != generation) {
                stale(uri, at, generation, replaceAll)
            } else if (store.masterChanges != master) {
                oldPassword(uri, copia, written, replace).also { if (it.copies != null) leftOld = written.id }
            } else {
                // R91-3: no longer a target (removed while it was written): its lists are not known, so none is written in their
                // place, nothing is deleted there and no request is done ([trasEscribirla]).
                val leido = target(uri) ?: throw IOException()
                ultimo = leido
                val owned = leido.copies
                // A request without targets (saved before 1.3.0): every listed copy but the new one, as before (M4).
                // It is an inherited request ([LEGACY_A6_REQUEST]), so since row 17 it always ends with [a6StaleText],
                // never with AUTO_BACKUP_REPLACED. No import copy (1.4.0) nor the copy before 2.0 is from before that
                // change: both were made after it, so leaving them out leaves nothing under that old password.
                val targets = replace?.let { it.targets ?: owned.filter { id -> id != written.id } }
                val rotation = try {
                    rotate(uri, folder, owned, written, targets, generation)
                } catch (e: Throwable) {
                    // The rotation waits for a list: this class's scope cancelled meanwhile ends it here.
                    if (e is CancellationException) currentCoroutineContext().ensureActive()
                    if (!e.esDeLaCarpeta()) throw e
                    if (store.generation != generation) {
                        Rotation(null, null, 0)
                    } else {
                        // The copy is there all the same; nothing was deleted for sure, so every copy stays listed and every target
                        // is still one. Told only for A6 or with a copy too many (R89, T-4).
                        val error = if (replace == null && ultimo.nothingToRotate()) null else AUTO_BACKUP_OLD_NOT_DELETED
                        Rotation(error, (owned.filter { it != written.id } + written.id).distinct(), 0, targets, replaceDone = false, importsLeft = null)
                    }
                }
                if (rotation.mine == null) {
                    stale(uri, at, generation, replaceAll)
                } else {
                    checked = written.id
                    // Review I-3 of task 8: the request is still the one asked for when this ends: still saved for this
                    // target (an import drops it), or, asked now ([replaceOldCopies]), no import since it was asked.
                    // Otherwise nothing it was asked to delete is said to be deleted. If it cannot be read now, as it was after the
                    // copy, never as before it (R89-6): an import may have dropped it since.
                    val stillAsked = replace == null ||
                        if (replace.newRequest) replace.since == null || replace.since == generation else targetOr(uri, leido)?.replacePending == true
                    val done = rotation.replaceDone && stillAsked
                    val error = if (replaceAll && rotation.error == null && !stillAsked) AUTO_BACKUP_OLD_NOT_DELETED_NO_RETRY else rotation.error
                    // CR-1: «replaced» (which clears the saved request) only when every target and every leftover temporary
                    // copy went, or was counted as unlisted (R92). Otherwise the request stays with the targets
                    // left, and the next copy (after a change, or the next unlock) tries again.
                    AutoBackupResult(
                        uri, at, error, rotation.mine, replaced = replaceAll && done,
                        generation = generation, unlistedLeft = rotation.unlistedLeft,
                        replaceTargets = if (replaceAll) rotation.targetsLeft else null, newRequest = replace?.newRequest == true,
                        importCopies = rotation.importsLeft, mark = mark, request = replace?.request, deleted = rotation.deleted,
                    )
                }
            }
        } catch (e: CancellationException) {
            // Only this class's scope being cancelled ends the copies; one thrown by the folder is just a failure.
            currentCoroutineContext().ensureActive()
            enCurso?.let { c -> c.written?.let { trasEscribirla(c, it) } }
                ?: AutoBackupResult(uri, null, AUTO_BACKUP_FAILED, newRequest = replace?.newRequest == true, request = replace?.request)
        } catch (e: Throwable) {
            // Never closes the app: even an Error here only means there is no copy this time, or that the old ones stay.
            enCurso?.let { c -> c.written?.let { trasEscribirla(c, it) } }
                ?: AutoBackupResult(uri, null, messageFor(e), newRequest = replace?.newRequest == true, request = replace?.request)
        }
        // R-6: a replacement promises the retry only while its request is saved (read now, after an import that may have
        // dropped it; one that failed puts it back, and then it is tried again).
        val noRetry = when (result.error) {
            AUTO_BACKUP_OLD_NOT_DELETED -> AUTO_BACKUP_OLD_NOT_DELETED_NO_RETRY
            AUTO_BACKUP_TEMP_LEFT -> AUTO_BACKUP_TEMP_LEFT_NO_RETRY // R-1 of the Abogado's final ruling.
            else -> null
        }
        // With the copy made, settings that cannot be read promise nothing ([targetOr]), and the copy is still listed.
        val said = if (replace != null && noRetry != null && targetOr(uri, null)?.replacePending != true) {
            result.copy(error = noRetry)
        } else {
            result
        }
        // Review I-2: told once per request, whatever the target that told it.
        val told = said.error?.takeIf {
            replace != null && replace.announce && !said.replaced && it !in replace.told && it !in targetOr(uri, antes)?.replaceTold.orEmpty()
        }
        val recorded = if (told != null) said.copy(toldKey = told) else said
        // Review M-3: a copy that could not be written is not tried again at once when the app is opened.
        if (recorded.writtenAt == null && recorded.error != null) failedAt[uri] = now() else if (recorded.writtenAt != null) failedAt.remove(uri)
        onResult(recorded)
        // After [onResult]: a dialog opened in between reads it from the list, one opened before gets it here.
        leftOld?.let { tellOldPassword(uri, it) }
        // Audit FA-01 (2.1.2): the master password may change after the check above, during the rotation (a slow
        // provider's list or delete), before [onResult] listed the copy: the A6 dialog opened then read the copies without
        // it. Looked at again now that it is listed (the change of master password takes no lock of this class, so «list,
        // then check» is what closes the race): if it changed, the copy is under the password of before, as in [oldPassword].
        val id = checked
        if (id != null && store.masterChanges != master && recorded.copies?.contains(id) == true) oldAfterListed(uri, id, recorded)
        return recorded
    }

    /**
     * Audit FA-01 (2.1.2): the copy [id] of [uri], already listed by [recorded], turned out to be under the master
     * password of before. As [oldPassword] does for one it could not delete: kept in [oldLeft], added to the targets of a
     * request saved for this folder (through [onResult] again, with [recorded] and those targets: the rest of what it
     * records is the same), and told to the A6 dialog open now; and the state of now counts as not copied there yet
     * ([copiedRevision]), as for a copy found under the password of before right after its write. No setting gets a new
     * field.
     */
    private suspend fun oldAfterListed(uri: String, id: String, recorded: AutoBackupResult) {
        keepOld(uri, id)
        // As [attempt] leaves it for a copy under the password of before: the state of now is not copied with the new one.
        copiedRevision.remove(uri)
        // Not readable now (no memory): the saved request stays as it is, [oldLeft] has the copy and the dialog is told all the same.
        val t = targetOr(uri, null)
        val saved = t?.takeIf { it.replacePending }?.replaceTargets
        if (saved != null && id !in saved) {
            try {
                onResult(recorded.copy(replaceTargets = saved + id))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (!e.esDeLaCarpeta()) throw e
                // Not saved (a full disk, no memory): the copy is on the target's list and in [oldLeft] all the same.
            }
        }
        tellOldPassword(uri, id)
    }

    /**
     * 2.1.2, C-2: the copy [written] to [folder] was made under the master password of before (it changed while the copy
     * was written). Nobody has seen it, and the next copy is made with the new one ([defer]), so it is deleted at once,
     * whether A6 is asked or not.
     *
     * Deleted ([removed]), the result is as a copy never written (O-3 of the Abogado Digital: «Última copia» never shows
     * the time of a copy that is gone; no rotation, no mark). Without a replacement there is no notice (error null). A
     * replacement (A6) says [AUTO_BACKUP_FAILED] (review I-1: never a text that says the copy was made, and never
     * [AUTO_BACKUP_OLD_NOT_DELETED_NO_RETRY], which only replaces [AUTO_BACKUP_OLD_NOT_DELETED]); it is not «replaced», so
     * its request stays and the copy deferred to the next unlock does it.
     *
     * If the folder refuses (or [removed] cannot tell it is gone), the copy exists: it is listed as any copy
     * ([AutoBackupResult.copies]), kept in [oldLeft] for the next A6 request of this process, added to the targets of a
     * request saved ([AutoBackupResult.replaceTargets]) and, by the caller, to the A6 dialog open now ([onOldPasswordCopy]).
     * Review m-3: on [AutoBackupResult.copies] it goes last, as the newest (the list is in the order the copies were made),
     * so the rotation by «keep» deletes it last of all; A6 deletes it whatever its place. A replacement says
     * [AUTO_BACKUP_OLD_NOT_DELETED] (true: the copy was made, the old ones not deleted) and its request stays. No setting
     * gets a new field.
     */
    private suspend fun oldPassword(uri: String, c: EnCurso, written: BackupEntry, replace: Replace?): AutoBackupResult {
        if (removed(c.folder, written, c.generation)) {
            c.written = null // First of all (R89-6): it is gone, so whatever fails now never lists it.
            defer(uri)
            val failed = if (replace != null) AUTO_BACKUP_FAILED else null
            return AutoBackupResult(uri, null, failed, generation = c.generation, newRequest = replace?.newRequest == true, request = replace?.request)
        }
        // R91-2: the vault was replaced while the list was waited for: the copy stays, unlisted, as any of a vault replaced.
        if (store.generation != c.generation) return stale(uri, c.at, c.generation, replace != null)
        return oldPasswordLeft(uri, c, written, replace)
    }

    /**
     * [oldPassword] for a copy that stays in the folder: it is added to its list ([AutoBackupResult.addsCopies]), without asking the
     * folder anything. A saved request that cannot be read stays as it is, and [oldLeft] has the copy.
     */
    private fun oldPasswordLeft(uri: String, c: EnCurso, written: BackupEntry, replace: Replace?): AutoBackupResult {
        val error = if (replace != null) AUTO_BACKUP_OLD_NOT_DELETED else null
        keepOld(uri, written.id)
        val saved = if (replace != null) replace.targets else targetOr(uri, null)?.takeIf { it.replacePending }?.replaceTargets
        return AutoBackupResult(
            uri, c.at, error, copies = listOf(written.id), generation = c.generation, replaceTargets = saved?.let { (it + written.id).distinct() },
            newRequest = replace?.newRequest == true, request = replace?.request, addsCopies = true,
        )
    }

    /**
     * C-2: deletes [written] from [folder]; true only if a list to be trusted, asked for after the delete, no longer brings
     * it, whatever the delete says. 3.3 bis (R85): that list has to bring another of the files there were before (a folder that
     * cannot be read comes empty, with no notice); if there was none, the delete must have given no error either (R91-1).
     * Nothing is deleted without a list of before that shows it, nor once the vault is no longer the one of [generation]: an
     * import while that list is waited for (R91-2), which the caller looks at again. Review m-2: if no such list comes, it is counted as
     * not deleted, on purpose: the copy is then listed and in the A6 lists, and A6 (or the rotation) tries it again, while an
     * id already gone is just forgotten by the next rotation. Never the other way round, which could leave a copy of before
     * unlisted.
     * Final review of 2.1.2, A-3: false too when [written] was never listed in the folder before the delete (a provider
     * that keeps the copy outside the tree, which V-1 lets through: [documentOfTree]): «not listed» after it would not mean
     * deleted. Such a copy still goes into `copies`, the A6 lists and the dialog. 3.3 bis: while the provider keeps the copies
     * outside, the one just written is not seen either, so no list is to be trusted ([rotate]): nothing is forgotten and A6
     * does not end. The limit: if it shows the later ones and not this one, a list to be trusted does not bring it, and it is
     * forgotten as gone.
     */
    private suspend fun removed(folder: BackupTarget, written: BackupEntry, generation: Long): Boolean {
        return try {
            val before = trustedList(folder) { l -> l.any { it.id == written.id } }?.mapTo(HashSet()) { it.id } ?: return false
            before -= written.id
            if (store.generation != generation) return false
            try {
                folder.delete(written.id)
            } catch (e: Throwable) {
                if (!e.esDeLaCarpeta()) throw e
                if (before.isEmpty()) return false // No other file to tell an empty list by; otherwise the list of after decides.
            }
            val after = trustedList(folder) { l -> before.isEmpty() || l.any { it.id in before } }
            after != null && after.none { it.id == written.id }
        } catch (e: Throwable) {
            if (e is CancellationException) currentCoroutineContext().ensureActive()
            if (!e.esDeLaCarpeta()) throw e
            false
        }
    }

    /**
     * 3.3 bis (R84, R85): what the folder shows of the app's copies, once it says that it is all and it brings the [witness], a
     * file known to be there; null if it does not after [LIST_TRIES] times, [LIST_RETRY_MS] apart: then nothing can be told of
     * what it does not bring. The vault's mutex is not held meanwhile, so an import may come in between: the caller looks at
     * [VaultStore.generation] again. Any other failure than an IOException is not asked again and goes out.
     */
    private suspend fun trustedList(folder: BackupTarget, witness: (List<BackupEntry>) -> Boolean): List<BackupEntry>? {
        repeat(LIST_TRIES) { n ->
            if (n > 0) delay(LIST_RETRY_MS)
            try {
                val seen = folder.list(COPIES_PREFIX)
                if (witness(seen)) return seen
            } catch (e: IOException) {
                // Not whole, or not there now: asked again.
            }
        }
        return null
    }

    /** How many copies this target keeps. */
    private fun BackupTargetSettings.keepN(): Int = keep.takeIf { it in AUTO_BACKUP_KEEP_CHOICES } ?: AUTO_BACKUP_KEEP_DEFAULT

    /**
     * R89 (T-4): with one more copy there is none too many, by the list of this reading. Only for whether a failure is worth a
     * notice when no list of the folder is to be trusted: nothing is listed nor deleted by it.
     */
    private fun BackupTargetSettings.nothingToRotate(): Boolean = copies.size < keepN()

    /**
     * C-2: the copies under a master password of before that a folder refused to delete, by target: every later A6 request
     * of this process deletes them too ([withOld]), even one asked before they were listed. In memory only: they are also on
     * the target's lists ([BackupTargetSettings.copies] or [BackupTargetSettings.importCopies]), which outlive the process.
     */
    private val oldLeft = ConcurrentHashMap<String, MutableSet<String>>()

    private fun keepOld(uri: String, id: String) {
        oldLeft.getOrPut(uri) { ConcurrentHashMap.newKeySet() } += id
    }

    /** [ids] of a replacement of [uri] with [oldLeft]'s; null stays null (every listed copy, these among them). */
    private fun withOld(uri: String, ids: List<String>?): List<String>? {
        val left = oldLeft[uri]?.takeIf { it.isNotEmpty() } ?: return ids
        return ids?.let { (it + left).distinct() }
    }

    /** 2.1.2, R-13: the copies of two A6 requests together; null (every copy listed now) when either is null. */
    private fun joined(a: List<String>?, b: List<String>?): List<String>? = if (a == null || b == null) null else (a + b).distinct()

    private fun tellOldPassword(uri: String, id: String) {
        try {
            onOldPasswordCopy(uri, id)
        } catch (e: Exception) {
            // Never closes the app: the copy is on the target's list and in [oldLeft] all the same.
        }
    }

    /**
     * A copy of a vault replaced while it was written: it stays in the folder, never listed (so never deleted by a
     * rotation of the vault there is now, nor by A6), and the list already forgotten is not written back. A replacement
     * asked for says it deleted nothing, and its request (if any is left) stays.
     */
    private fun stale(uri: String, at: Long, generation: Long, replaceAll: Boolean) =
        AutoBackupResult(uri, at, if (replaceAll) AUTO_BACKUP_OLD_NOT_DELETED else null, copies = null, generation = generation)

    /**
     * What [rotate] did: [mine] null when the vault was replaced meanwhile (it stopped deleting). For a replacement,
     * [targetsLeft] the targets still in the folder and [replaceDone] whether every target and leftover temporary copy went,
     * or these were counted as unlisted (R92).
     */
    private class Rotation(
        val error: String?,
        val mine: List<String>?,
        val unlistedLeft: Int,
        val targetsLeft: List<String>? = null,
        val replaceDone: Boolean = false,
        /** The import copies still listed and in the folder; null when unknown. */
        val importsLeft: List<String>? = null,
        /** Round 4: how many of the targets of a replacement were deleted. */
        val deleted: Int = 0,
    )

    /** No vault: nothing to copy. A locked one: the copy of [uri] waits for it to be opened. */
    private fun defer(uri: String) {
        if (store.state.value !is VaultState.NoVault) pending += uri
    }

    /**
     * Writes the copy under its temporary name, then renames it; the copy, or null if there was nothing to copy.
     * If the provider cannot rename, the copy is written again straight under its name.
     */
    private suspend fun copyTo(
        uri: String,
        folder: BackupTarget,
        now: Long,
        prefix: String = AUTO_BACKUP_PREFIX,
        defer: Boolean = true,
        export: suspend (OutputStream) -> Boolean = store::exportBackup,
    ): BackupEntry? {
        // The names seen, whole or not: a copy is always written, whatever the folder shows (R84).
        val name = freeName(folder.nombres(prefix), now, prefix)
        val temp = folder.create(name + TEMP_SUFFIX)
        if (temp.canRename) {
            if (!fill(uri, temp, defer, export)) return null
            val renamed = try {
                temp.rename(name)
                true
            } catch (e: Throwable) {
                discard(temp) // Refused (some providers cannot rename): written again below.
                if (e !is Exception) throw e // An [Error] leaves no temporary copy either (AU2-2).
                false
            }
            // Outside the try: once renamed, the complete copy is never discarded, whatever reading its id does.
            if (renamed) return BackupEntry(temp.id, name)
        } else {
            discard(temp)
        }
        val direct = folder.create(name)
        return if (fill(uri, direct, defer, export)) BackupEntry(direct.id, name) else null
    }

    /**
     * Writes the copy to [file]; false if there was nothing to copy. On false or a failure, [file] is deleted. With
     * [defer], a vault locked meanwhile has an automatic copy made at the next unlock ([defer]).
     */
    private suspend fun fill(uri: String, file: BackupFile, defer: Boolean = true, export: suspend (OutputStream) -> Boolean = store::exportBackup): Boolean {
        try {
            var exported = false
            file.write { out -> exported = export(out) }
            if (!exported) {
                file.delete() // Locked or deleted meanwhile: no empty file left.
                if (defer) defer(uri)
            }
            return exported
        } catch (e: Throwable) {
            // A cut or refused copy never stays in the folder, under either name.
            discard(file)
            throw e
        }
    }

    private suspend fun discard(file: BackupFile) = withContext(NonCancellable) {
        try {
            file.delete()
        } catch (ignored: Exception) {
            // Gone with the folder; a temporary one is cleaned up by the next copy.
        }
    }

    /** The name for [now], or (clock set back) the next second whose copy and temporary names are both free. */
    private fun freeName(taken: Set<String>, now: Long, prefix: String): String {
        var at = Instant.ofEpochMilli(now)
        while (true) {
            val name = prefix + STAMP.format(at.atZone(zone())) + SUFFIX
            if (name !in taken && name + TEMP_SUFFIX !in taken) return name
            at = at.plusSeconds(1)
        }
    }

    /**
     * Deletes the oldest of the target [uri]'s own copies beyond its keep, and leftover temporary ones; with [targets] (a
     * replacement), every copy among them too, and its keep applies to the others only (M4). Returns the error (null if
     * all went well) and the ids of its copies still in the folder, oldest first, [newest] last.
     *
     * Its own copies are only those in [owned], the documents it created, by id: never a file by its name alone, as
     * another app that can write to the folder could leave some with a later date in the name to have the real ones
     * deleted, and a target is deleted only if it is on that list too. They are ordered by when they were made, not by the
     * date in their names, so a clock set back changes nothing either. Copies made before 1.2.1 are not on the list: they
     * stay until deleted by hand; with [targets] they are counted ([Rotation.unlistedLeft]). Before each deletion it
     * checks that the vault is still the one of [generation]: if an import replaced it meanwhile, it stops and lists
     * nothing (CADENAS-3).
     *
     * 3.3 bis (R84, R85): a copy is gone only if a list to be trusted ([trustedList], with [newest] as its witness, by id) no
     * longer brings it. Nothing is deleted without one, and after deleting another is asked for: that one decides what went,
     * whatever each delete said. Without one, before or after, it throws IOException: nothing is given as deleted.
     *
     * R91: the list may be waited for, so the target is read again after it, and before each deletion. No longer a target, or
     * not readable: IOException and nothing deleted, or no more deleted and the list of after decides. No setting is read
     * after the last deletion. A copy on a list of the app is never a temporary one, whatever name the folder shows.
     *
     * R92: with the new copy, by its id, shown under a temporary name, no temporary copy of that list is deleted: one may be a
     * whole copy on no list (an import forgets them all). If either list shows it so, they do not hold a replacement up: they
     * are counted as unlisted copies ([Rotation.unlistedLeft]), by their names without the suffix.
     */
    private suspend fun rotate(uri: String, folder: BackupTarget, owned: List<String>, newest: BackupEntry, targets: List<String>?, generation: Long): Rotation {
        val witness = { l: List<BackupEntry> -> l.any { it.id == newest.id } }
        val before = trustedList(folder, witness) ?: throw IOException()
        val seen = before.mapTo(HashSet()) { it.id }
        val current = targetOr(uri, null) ?: throw IOException()
        val keepN = current.keepN()
        // The one just written always stays.
        val others = owned.filter { it != newest.id }.distinct()
        val doomed = targets?.toHashSet() ?: emptySet()
        val surplus = others.filter { it in seen && it !in doomed }.dropLast(keepN - 1)
        // 2.1.2, R-16: several vaults may copy to one folder, and a temporary copy's name does not say whose it is. Only
        // this copy's own (its rename and its discard both failed) or one whose name says it was begun more than
        // [STALE_TEMP_MS] away from now (before, or after: a clock set back since) is deleted: a nearer one may be another
        // vault's copy being written now. With a replacement, a nearer one left counts as a leftover not deleted (M3: it
        // may be a complete copy under the password of before), so the request stays and a later copy tries again; at the
        // latest [STALE_TEMP_MS] later it is stale and goes, so the request always ends. A name whose date cannot be read
        // was never written by the app: never deleted, and never holding a request up (round I-1).
        // Final review, B1-4: with no other vault in this folder, a fresh one is this vault's own (a cut copy): it goes too.
        val at = now()
        val shared = try {
            folderShared(uri)
        } catch (e: Exception) {
            true // Not known: the safe side.
        }
        // Import copies: never rotated, only deleted as targets of a replacement (A6), by id from their own list.
        val imports = current.importCopies.filter { it != newest.id }.distinct()
        val listed = (others + imports + newest.id).toHashSet()
        // R92: whether [list] shows the copy just written with a temporary name: then its names say nothing.
        fun oldNames(list: List<BackupEntry>) = list.any { it.id == newest.id && it.name.endsWith(TEMP_SUFFIX) }
        // The temporary copies of [list] to delete, and whether a nearer one is there.
        fun temps(list: List<BackupEntry>): Pair<List<String>, Boolean> {
            val leftovers = ArrayList<String>()
            var fresh = false
            for (temp in list) {
                if (temp.id in listed) continue // A provider may still show the name of before the rename.
                if (!TEMP_NAME.matches(temp.name) && !IMPORT_TEMP_NAME.matches(temp.name) && !UPGRADE_TEMP_NAME.matches(temp.name)) continue
                val age = tempAge(temp.name, at)
                when {
                    temp.name == newest.name + TEMP_SUFFIX -> leftovers += temp.id
                    age == null -> Unit
                    age > STALE_TEMP_MS || !shared -> leftovers += temp.id
                    else -> fresh = true
                }
            }
            return leftovers to fresh
        }
        val old = (others + imports).distinct().filter { it in doomed }
        val toDelete = (old.filter { it in seen } + surplus + if (oldNames(before)) emptyList() else temps(before).first).distinct()
        for (id in toDelete) {
            val still = targetOr(uri, null) != null
            if (store.generation != generation) return Rotation(null, null, 0)
            if (!still) break
            try {
                folder.delete(id)
            } catch (e: Throwable) {
                if (!e.esDeLaCarpeta()) throw e // The list of after says what is left.
            }
        }
        // From here on, only what the last list brings counts: what it brings is still ours, and tried again next time.
        val last = if (toDelete.isEmpty()) before else trustedList(folder, witness)
        if (store.generation != generation) return Rotation(null, null, 0)
        if (last == null) throw IOException()
        val left = last.mapTo(HashSet()) { it.id }
        val mine = others.filter { it in left } + newest.id
        val importsLeft = imports.filter { it in left }
        if (targets == null) {
            return Rotation(if (toDelete.any { it in left }) AUTO_BACKUP_OLD_NOT_DELETED else null, mine, 0, importsLeft = importsLeft)
        }
        // R92: with the names of before in either list, a temporary one counts as the copy it may be: told, never holding A6 up.
        val namesLost = oldNames(before) || oldNames(last)
        val (leftovers, freshTemps) = if (namesLost) emptyList<String>() to false else temps(last)
        val ownedIds = owned.toHashSet()
        val importIds = imports.toHashSet()
        val unlisted = last.count {
            val name = if (namesLost) it.name.removeSuffix(TEMP_SUFFIX) else it.name
            it.id != newest.id &&
                (COPY_NAME.matches(name) && it.id !in ownedIds || (IMPORT_COPY_NAME.matches(name) || UPGRADE_COPY_NAME.matches(name)) && it.id !in importIds)
        }
        val targetsLeft = old.filter { it in left }
        val done = targetsLeft.isEmpty() && leftovers.isEmpty() && !freshTemps
        // R-1 of the Abogado's final ruling: only a fresh temporary copy left (every target and every leftover tried went)
        // has its own text; anything else not deleted keeps the text of always. What is deleted does not change.
        val error = when {
            done -> null
            targetsLeft.isEmpty() && leftovers.isEmpty() -> AUTO_BACKUP_TEMP_LEFT
            else -> AUTO_BACKUP_OLD_NOT_DELETED
        }
        // m2 (CR re-review): a replacement is said by its targets and leftovers only. Once they are all gone it is a
        // success, even if a copy beyond [keep] (made after the change, under the new password) could not be deleted:
        // that one stays listed ([mine]) and the next rotation tries it again, as any normal copy.
        return Rotation(
            error, mine, unlisted, targetsLeft, replaceDone = done, importsLeft = importsLeft,
            deleted = toDelete.count { it in doomed && it !in left },
        )
    }

    /**
     * 2.1.2, R-16: how far from [at] the temporary copy [name] was begun, in ms and either way, by the date in its name
     * (written in [zone], as [freeName] writes it); null when that date cannot be read (the app never wrote it). Round I-1:
     * a date ahead of [at] counts as far as one behind, so a clock set back never keeps a temporary copy for ever.
     * In theory a change of time zone of more than [STALE_TEMP_MS] between writing a copy and this rotation could make a
     * copy being written now look stale; no zone change is that large in practice (the widest gap between zones is 26 h,
     * and only by crossing the date line while a copy is written).
     */
    private fun tempAge(name: String, at: Long): Long? {
        val stamp = TEMP_STAMP.matchEntire(name)?.groupValues?.get(1) ?: return null
        val begun = try {
            LocalDateTime.parse(stamp, STAMP).atZone(zone()).toInstant().toEpochMilli()
        } catch (e: DateTimeException) {
            return null
        }
        return abs(at - begun)
    }

    /** 3.0, task 3.2: a failure while deleting that only leaves a copy more: any exception, or no memory. */
    private fun Throwable.esDeLaCarpeta() = this is Exception || this is OutOfMemoryError

    private fun messageFor(e: Throwable): String = when (e) {
        is OutOfMemoryError -> AUTO_BACKUP_NO_MEMORY
        is SecurityException -> AUTO_BACKUP_NO_PERMISSION
        is FileNotFoundException -> AUTO_BACKUP_NO_FOLDER
        is CryptoFailure -> AUTO_BACKUP_VAULT_PROBLEM
        is IOException -> AUTO_BACKUP_WRITE_FAILED
        else -> AUTO_BACKUP_FAILED
    }
}

/** What the dialog after a change of master password says about the replacement of the old copies. */
sealed interface ReplaceStatus {
    /** Not asked for yet. */
    data object NotAsked : ReplaceStatus

    /** Asked, but it cannot be told how it went (the screen was re-created while it ran): never shown as done. */
    data object Unknown : ReplaceStatus

    /** Asked while the vault is locked: it is done after the next unlock. */
    data object Waits : ReplaceStatus

    /** A copy was written and the old ones were deleted. */
    data object Done : ReplaceStatus

    data class Failed(val message: String) : ReplaceStatus
}

/**
 * The status to show. [requestedAt] is when the button was pressed (0 if not yet); [answered] and [answerError] what the call
 * said (kept across a re-creation); [pending], [lastError] and [lastBackupAt] what the settings say, which are what is
 * left when the answer was lost, and what wins over an answer «waits» once they show the replacement ran. «Done» only
 * comes from an answer without error or from a copy written after the request with no error and nothing waiting.
 * [toldSinceRequest]: a failure of an attempt for this request was already told (the settings' told list is not empty).
 */
fun replaceStatus(
    requestedAt: Long,
    answered: Boolean,
    answerError: String?,
    pending: Boolean,
    lastError: String?,
    lastBackupAt: Long?,
    toldSinceRequest: Boolean = false,
): ReplaceStatus = when {
    requestedAt == 0L -> ReplaceStatus.NotAsked
    // T11-b: «waits» was true when the call answered; once the settings record the replacement (nothing waiting and a
    // copy written after the request), that record is what is shown.
    answered && answerError == AUTO_BACKUP_REPLACE_WAITS && !pending && lastBackupAt != null && lastBackupAt >= requestedAt ->
        lastError?.let { ReplaceStatus.Failed(it) } ?: ReplaceStatus.Done
    // CR-1, M1: a copy was written after the request (so the replacement ran) and the last attempt failed: the request
    // still waits to be retried, and the dialog says what happened (with «Volver a intentarlo») instead of «se hará en
    // cuanto abras la bóveda».
    // m3 (CR re-review): an attempt that wrote nothing (offline) leaves the date as it was; that a failure was told for
    // this request ([toldSinceRequest]: each target's replaceTold, emptied at each request) shows it ran too.
    pending && lastError != null && (toldSinceRequest || (lastBackupAt != null && lastBackupAt >= requestedAt)) -> ReplaceStatus.Failed(lastError)
    answered -> when (answerError) {
        null -> ReplaceStatus.Done
        AUTO_BACKUP_REPLACE_WAITS -> ReplaceStatus.Waits
        else -> ReplaceStatus.Failed(answerError)
    }
    pending -> ReplaceStatus.Waits
    lastError != null -> ReplaceStatus.Failed(lastError)
    lastBackupAt != null && lastBackupAt >= requestedAt -> ReplaceStatus.Done
    else -> ReplaceStatus.Unknown
}
