// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.ui.screens

import app.seguridad.vault.BACKUP_DOES_NOT_FIT_V3
import app.seguridad.vault.ATTACHMENT_NOT_COPIED
import app.seguridad.vault.BACKUP_DOES_NOT_FIT
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import app.seguridad.ui.theme.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.seguridad.android.FilterObscuredTouches
import app.seguridad.core.PickerPlace
import app.seguridad.crypto.CryptoFailure
import app.seguridad.imports.plainReportText
import app.seguridad.ui.theme.NegativeColor
import app.seguridad.vault.VaultLock
import app.seguridad.vault.CoreCopyNotice
import app.seguridad.vault.VaultStore
import app.seguridad.vault.backupFileName
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 2.0, task 1: the choice before the vault passes to format v4 (design «Formato v4»; Abogado Digital, O-3).
internal const val UPGRADE_TITLE = "Formato nuevo de la bóveda"
internal const val UPGRADE_NOT_BACK = "Después del cambio, las versiones anteriores de Clavero no abrirán esta bóveda ni sus copias nuevas."
internal const val UPGRADE_COPY_FIRST = "Antes, exporta una copia: esa sí la abren las versiones anteriores."
internal const val UPGRADE_MORE =
    "La copia guarda la bóveda tal como está ahora, cifrada con tu contraseña maestra. " +
        "Hasta que elijas, la bóveda se puede ver pero no se guarda ningún cambio."
internal const val UPGRADE_EXPORT = "Exportar una copia antes"
internal const val UPGRADE_SKIP = "Seguir sin copia"
internal const val UPGRADE_EXPORT_FAILED = "No se pudo guardar la copia. Vuelve a intentarlo o sigue sin copia."
internal const val UPGRADE_SAVE_FAILED = "No se pudo guardar la bóveda en el formato nuevo. ¿Queda espacio en el móvil? Vuelve a intentarlo."

/** Review M-5: at sight, when there was an automatic copies' folder and its copy before the upgrade was not made. */
internal const val UPGRADE_AUTO_COPY_FAILED = "No se pudo hacer la copia automática de antes del cambio."

/**
 * Audit D-1: at sight, instead of [UPGRADE_AUTO_COPY_FAILED], when that copy had not ended after
 * [app.seguridad.vault.UPGRADE_COPY_WAIT_MS] (2 minutes); the copy goes on, and is listed with the import copies if it ends.
 */
internal const val UPGRADE_AUTO_COPY_NOT_DONE =
    "La copia automática de antes del cambio al formato nuevo no ha terminado en 2 minutos: la carpeta tarda en contestar. " +
        "Puedes exportar una copia a otro sitio o seguir sin copia."

// O-3 with a folder (ruling of the review of task 1): told once, after the upgrade saved with its automatic copy.
internal const val UPGRADE_DONE_TITLE = "Bóveda en el formato nuevo"
internal const val UPGRADE_DONE_NOT_BACK = "Las versiones anteriores de Clavero ya no abren esta bóveda ni sus copias nuevas."
internal const val UPGRADE_DONE_OK = "Entendido"

/** [name] is the copy's file name ([app.seguridad.vault.CopyResult.Saved.where]), never a path or a URI. */
internal fun upgradeDoneCopy(name: String) = "La copia de antes del cambio está en la carpeta de la copia automática: «$name»."

/**
 * Branch review, row 39: what to do when the vault does not fit in a copy, after the reason, in the upgrade's dialog
 * (there is no export to try again: it can go on without one).
 */
internal const val UPGRADE_DOES_NOT_FIT_TODO =
    "Puedes seguir sin copia: la bóveda pasará al formato nuevo y las versiones anteriores ya no la abrirán."

/**
 * Review M-3: what the dialog says when «Exportar una copia antes» failed: the export's own reason, as «Exportar» does;
 * branch review, row 39: a vault that does not fit says what it can do here, and so does an attachment that cannot be copied
 * (O-6 of the Abogado, part 1 of 3.0): going on without a copy cannot be undone, so it is said again next to the failure.
 */
internal fun upgradeExportFailure(e: Throwable?): String = when (val m = (e as? CryptoFailure)?.message) {
    null -> UPGRADE_EXPORT_FAILED
    BACKUP_DOES_NOT_FIT, BACKUP_DOES_NOT_FIT_V3 -> "$m. $UPGRADE_DOES_NOT_FIT_TODO"
    else -> if (m.endsWith(ATTACHMENT_NOT_COPIED)) "$m. $UPGRADE_DOES_NOT_FIT_TODO" else m
}

/**
 * Shown over every vault screen while [VaultStore.pendingUpgrade]: a vault of version 2 or 3 was opened with the master
 * password and there is no automatic copy to make first. «Exportar una copia antes» (the highlighted choice) saves the
 * same copy as «Exportar», of the file still on disk, and then the version 4; «Seguir sin copia» saves the version 4 at
 * once. It cannot be dismissed: the vault saves nothing until one is chosen. Its texts are fixed; nothing secret is
 * kept here.
 */
@Composable
internal fun VaultUpgradeDialog(store: VaultStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // 2.1.2, R-2: the epoch of the moment the dialog was shown. A lock takes the dialog away (AppNavHost), so a new
    // opening shows a new one with its own; a choice made before a lock is never saved after it.
    val shownAt = remember(store) { store.lockEpoch }

    suspend fun complete() {
        if (!store.completeUpgrade(shownAt) && store.pendingUpgrade.value) error = UPGRADE_SAVE_FAILED
    }

    val exporter = rememberDocumentPicker(ActivityResultContracts.CreateDocument("application/octet-stream"), place = PickerPlace.EXPORT_COPY) { uri ->
        VaultLock.keepOpenOnce = false // 2.1.2, R-5: back from the picker, whatever it brings (as VaultPickerScreen).
        if (uri == null) {
            busy = false
        } else {
            scope.launch {
                // Only the file still on disk, of version 2 or 3 (review I-1): false once no upgrade waits.
                val result = runCatching {
                    withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")!!.use { store.exportBeforeUpgrade(it) } }
                }
                if (result.getOrNull() == true) {
                    complete()
                } else {
                    // Never leave an empty or cut copy that looks like a backup.
                    discardDocumentNow(context, uri)
                    error = upgradeExportFailure(result.exceptionOrNull())
                }
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = {},
        title = { Text(UPGRADE_TITLE) },
        text = {
            FilterObscuredTouches()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (store.upgradeAutoCopyNotDone) Text(UPGRADE_AUTO_COPY_NOT_DONE, color = NegativeColor)
                else if (store.upgradeAutoCopyFailed) Text(UPGRADE_AUTO_COPY_FAILED, color = NegativeColor)
                Text(UPGRADE_NOT_BACK)
                Text(UPGRADE_COPY_FIRST)
                MoreInfo { Text(UPGRADE_MORE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (busy) CircularProgressIndicator()
                error?.let { Text(it, color = NegativeColor, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            }
        },
        confirmButton = {
            Button(enabled = !busy, onClick = {
                error = null
                busy = true
                VaultLock.keepOpenOnce = true
                store.touch() // The time away is counted from here (AWAY_BACKSTOP_MS with «Al salir»).
                exporter.launchOrError(backupFileName(LocalDate.now()))?.let { failure ->
                    VaultLock.keepOpenOnce = false // The app never left: leaving later must lock.
                    error = failure
                    busy = false
                }
            }) { Text(UPGRADE_EXPORT) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = {
                error = null
                busy = true
                scope.launch {
                    complete()
                    busy = false
                }
            }) { Text(UPGRADE_SKIP) }
        },
    )
}

// 3.0, part 1, task 1.7 (design I-6): the choice before the new core saves anything of a vault the 2.1.x left. The kind of
// encryption does not change. The text says nothing of the format: a vault of 1.x goes on to v4 right after this notice,
// which tells it in its own (O-1 of the Abogado Digital, abogado-parte-1-textos.md).
internal const val CORE_COPY_TITLE = "Copia antes de seguir"
internal const val CORE_COPY_BODY =
    // m-5 of the review: the code that encrypts changes, not the encryption (the same AES-256-GCM and Argon2id).
    "Esta versión cambia por dentro el código que cifra la bóveda, sin cambiar el tipo de cifrado. Antes de guardar " +
        "nada, exporta una copia de la bóveda tal como está."
internal const val CORE_COPY_MORE =
    "La copia guarda la bóveda tal como está ahora, cifrada con tu contraseña maestra. " +
        "Hasta que elijas, la bóveda se puede ver pero no se guarda ningún cambio."
internal const val CORE_COPY_EXPORT = "Exportar una copia antes"
internal const val CORE_COPY_SKIP = "Seguir sin copia"
internal const val CORE_COPY_EXPORT_FAILED = "No se pudo guardar la copia. Vuelve a intentarlo o sigue sin copia."
internal const val CORE_COPY_SAVE_FAILED = "No se pudo seguir. Vuelve a intentarlo."

/** At sight, when there was an automatic copies' folder and its copy was not made. */
internal const val CORE_COPY_AUTO_FAILED = "No se pudo hacer la copia automática de antes de seguir."

/** At sight, instead of [CORE_COPY_AUTO_FAILED], when that copy had not ended after 2 minutes (as audit D-1). */
internal const val CORE_COPY_AUTO_NOT_DONE =
    "La copia automática de antes de seguir no ha terminado en 2 minutos: la carpeta tarda en contestar. " +
        "Puedes exportar una copia a otro sitio o seguir sin copia."

/** What to do when the vault does not fit in a copy (row 104), after the reason: it can go on without one. */
internal const val CORE_COPY_DOES_NOT_FIT_TODO = "Puedes seguir sin copia: la bóveda se guardará con esta versión."

/** What to do about an attachment that is missing or damaged, after the reason (R-9 of the Abogado): the next copies need it out of its entry. */
internal const val CORE_COPY_ATTACHMENT_TODO = "Puedes seguir sin copia y, después, quitar ese adjunto de su entrada y hacer una copia."

/** What the dialog says when «Exportar una copia antes» failed: the export's own reason, as [upgradeExportFailure]. */
internal fun coreCopyExportFailure(e: Throwable?): String = when (val m = (e as? CryptoFailure)?.message) {
    null -> CORE_COPY_EXPORT_FAILED
    BACKUP_DOES_NOT_FIT, BACKUP_DOES_NOT_FIT_V3 -> "$m. $CORE_COPY_DOES_NOT_FIT_TODO"
    else -> if (m.endsWith(ATTACHMENT_NOT_COPIED)) "$m. $CORE_COPY_ATTACHMENT_TODO" else m
}

/**
 * 3.0, part 1, task 1.7: shown over every vault screen while [VaultStore.coreCopyPending]: a vault the 2.1.x left was
 * opened and its copy before the new core was not made in the automatic copies' folder (none, or it failed). «Exportar una
 * copia antes» (the highlighted choice) saves the file on disk as it is, with its attachments
 * ([VaultStore.exportBeforeCore]); «Seguir sin copia» goes on at once. It cannot be dismissed: the vault saves nothing
 * until one is chosen. A lock takes it away, and the next opening shows it again. Its texts are fixed; nothing secret is
 * kept here. As [VaultUpgradeDialog], which comes after it for a vault of version 2 or 3.
 */
@Composable
internal fun CoreCopyDialog(store: VaultStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // As 2.1.2, R-2: the epoch of the moment the dialog was shown; a choice made before a lock is never saved after it.
    val shownAt = remember(store) { store.lockEpoch }

    suspend fun complete(exported: Boolean) {
        if (!store.completeCoreCopy(shownAt, exported) && store.coreCopyPending.value) error = CORE_COPY_SAVE_FAILED
    }

    val exporter = rememberDocumentPicker(ActivityResultContracts.CreateDocument("application/octet-stream"), place = PickerPlace.EXPORT_COPY) { uri ->
        VaultLock.keepOpenOnce = false // As VaultUpgradeDialog (2.1.2, R-5).
        if (uri == null) {
            busy = false
        } else {
            scope.launch {
                // Only while the copy waits: false once it was made, declined or the vault locked.
                val result = runCatching {
                    withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")!!.use { store.exportBeforeCore(it) } }
                }
                if (result.getOrNull() == true) {
                    complete(exported = true) // RP-9: told once.
                } else {
                    // Never leave an empty or cut copy that looks like a backup.
                    discardDocumentNow(context, uri)
                    error = coreCopyExportFailure(result.exceptionOrNull())
                }
                busy = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = {},
        title = { Text(CORE_COPY_TITLE) },
        text = {
            FilterObscuredTouches()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (store.coreAutoCopyNotDone) Text(CORE_COPY_AUTO_NOT_DONE, color = NegativeColor)
                else if (store.coreAutoCopyFailed) Text(CORE_COPY_AUTO_FAILED, color = NegativeColor)
                Text(CORE_COPY_BODY)
                MoreInfo { Text(CORE_COPY_MORE, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (busy) CircularProgressIndicator()
                error?.let { Text(it, color = NegativeColor, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            }
        },
        confirmButton = {
            Button(enabled = !busy, onClick = {
                error = null
                busy = true
                VaultLock.keepOpenOnce = true
                store.touch() // The time away is counted from here (AWAY_BACKSTOP_MS with «Al salir»).
                exporter.launchOrError(backupFileName(LocalDate.now()))?.let { failure ->
                    VaultLock.keepOpenOnce = false // The app never left: leaving later must lock.
                    error = failure
                    busy = false
                }
            }) { Text(CORE_COPY_EXPORT) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = {
                error = null
                busy = true
                scope.launch {
                    complete(exported = false)
                    busy = false
                }
            }) { Text(CORE_COPY_SKIP) }
        },
    )
}

// 3.0, part 1, task 1.7, RP-9 (owner's decision) and A.5 of the director: the line once the copy before 3.0 is made.
// Reviewed by the Abogado Digital (O-2 of abogado-parte-1-textos.md). «se ha escrito», not more: the app knows it wrote and closed the
// file, not what a documents provider does after. A6 deletes the automatic one (it is listed with the import copies) if it is
// still in its folder, and not the one saved with the dialog (R15 of 1.4.0: not on any list).
internal const val CORE_COPY_DONE_TITLE = "Copia hecha"
internal const val CORE_COPY_DONE_MANUAL = "La copia de la bóveda tal como estaba se ha escrito en el sitio que elegiste."
internal const val CORE_COPY_DONE_MORE_AUTOMATIC =
    "La copia está cifrada con tu contraseña maestra de ahora. Si cambias la contraseña maestra y eliges borrar las copias " +
        "anteriores, Clavero borrará también esta, si sigue en la carpeta de la copia automática. Puedes revisarla con «Comprobar una copia»."
internal const val CORE_COPY_DONE_MORE_MANUAL =
    "La copia está cifrada con tu contraseña maestra de ahora. Clavero no la apunta, así que no la borra si cambias la " +
        "contraseña maestra. Puedes revisarla con «Comprobar una copia»."

/** What the line of [notice] says; the name of an automatic copy only as plain text ([plainReportText]). */
internal fun coreCopyDoneBody(notice: CoreCopyNotice): String = when (notice) {
    is CoreCopyNotice.Automatic ->
        "Antes de guardar nada con esta versión, Clavero ha hecho una copia de la bóveda tal como estaba. Está en la carpeta " +
            "de la copia automática: «${plainReportText(notice.name)}»."
    CoreCopyNotice.Manual -> CORE_COPY_DONE_MANUAL
}

/** What «Más información» of the line of [notice] says. */
internal fun coreCopyDoneMore(notice: CoreCopyNotice): String = when (notice) {
    is CoreCopyNotice.Automatic -> CORE_COPY_DONE_MORE_AUTOMATIC
    CoreCopyNotice.Manual -> CORE_COPY_DONE_MORE_MANUAL
}

/**
 * 3.0, task 1.7, RP-9: shown once after the copy before 3.0 was made ([VaultStore.coreCopyNotice]), in the automatic
 * copies' folder or with «Exportar una copia antes»; drawn by the navigation, before the upgrade's choice (RP-10), only
 * with the vault open. Informational, as [VaultUpgradeDoneNotice]: closing it any way counts as shown.
 */
@Composable
internal fun CoreCopyDoneNotice(store: VaultStore, notice: CoreCopyNotice) {
    AlertDialog(
        onDismissRequest = { store.coreCopyNoticeShown() },
        title = { Text(CORE_COPY_DONE_TITLE) },
        text = {
            FilterObscuredTouches()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(coreCopyDoneBody(notice))
                MoreInfo { Text(coreCopyDoneMore(notice), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        },
        confirmButton = { TextButton(onClick = { store.coreCopyNoticeShown() }) { Text(UPGRADE_DONE_OK) } },
    )
}

/**
 * O-3 with a folder: shown once after the vault passed to v4 with its automatic copy made, no question asked
 * ([VaultStore.upgradeDone]): earlier versions no longer open the vault nor its new copies, and where the copy from before
 * is. Informational: closing it any way counts as shown.
 */
@Composable
internal fun VaultUpgradeDoneNotice(store: VaultStore, copyName: String) {
    AlertDialog(
        onDismissRequest = { store.upgradeDoneShown() },
        title = { Text(UPGRADE_DONE_TITLE) },
        text = {
            FilterObscuredTouches()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(UPGRADE_DONE_NOT_BACK)
                Text(upgradeDoneCopy(plainReportText(copyName)))
            }
        },
        confirmButton = { TextButton(onClick = { store.upgradeDoneShown() }) { Text(UPGRADE_DONE_OK) } },
    )
}
