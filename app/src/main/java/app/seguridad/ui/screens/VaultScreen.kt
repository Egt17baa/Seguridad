// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.ui.screens

import androidx.compose.runtime.produceState
import app.seguridad.SeguridadApp
import app.seguridad.vault.VAULT_NEW_NEEDS_OPEN
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import app.seguridad.vault.AutoBackup
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import app.seguridad.ui.theme.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import app.seguridad.ui.theme.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import app.seguridad.ui.theme.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.seguridad.android.BiometricVault
import app.seguridad.android.FilterObscuredTouches
import app.seguridad.crypto.CryptoFailure
import app.seguridad.imports.IMPORT_TITLE
import app.seguridad.tools.RESET_WIPES_DAMAGED
import app.seguridad.tools.VAULT_CREATE_INTRO
import app.seguridad.tools.VAULT_CREATE_SHORT
import app.seguridad.ui.theme.NegativeColor
import app.seguridad.ui.theme.PasswordField
import app.seguridad.vault.BiometricRefusal
import app.seguridad.vault.CLOCK_CHANGED_TEXT
import app.seguridad.vault.EntryType
import app.seguridad.vault.MASTER_TOO_WEAK
import app.seguridad.vault.MIN_MASTER
import app.seguridad.vault.masterUnlockErrorText
import app.seguridad.vault.UPGRADE_NEEDS_MASTER
import app.seguridad.vault.VaultEntry
import app.seguridad.vault.VaultState
import app.seguridad.vault.VaultStore
import app.seguridad.vault.createVaultErrorText
import app.seguridad.vault.launchUnlockWithKey
import app.seguridad.vault.newMasterProblem
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import app.seguridad.vault.TRASH_OPEN
import app.seguridad.vault.UNDO
import app.seguridad.vault.UNDO_TRASH_MS
import app.seguridad.vault.UndoTrash
import app.seguridad.vault.movedToTrash
import app.seguridad.tools.TwoStepCopy
import app.seguridad.android.copySensitive
import app.seguridad.vault.PASSWORD_COPIED
import app.seguridad.vault.passwordForHealth
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope

internal tailrec fun Context.fragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.fragmentActivity()
    else -> null
}

/** Any touch on the vault counts as use for the idle lock. */
internal fun Modifier.touchesVault(store: VaultStore) = pointerInput(store) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial)
            store.touch()
        }
    }
}

/**
 * Checked as a vault screen opens, before its first frame: time spent elsewhere in the app counts as idle.
 * The periodic check runs app-wide ([VaultIdleTicker]), so the vault also locks while the user is on other tabs.
 */
@Composable
fun VaultIdleLock(store: VaultStore) {
    remember(store) { store.lockIfIdle() }
}

/** Locks the vault after the time chosen in Ajustes without use, wherever the user is in the app (every 15 s). */
@Composable
fun VaultIdleTicker(store: VaultStore) {
    LaunchedEffect(store) {
        while (true) {
            store.lockIfIdle()
            delay(15_000)
        }
    }
}

/** The vault (or only its 2FA codes when [totpOnly]): the Bóveda and Códigos tabs. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
    store: VaultStore,
    undo: UndoTrash,
    twoStep: TwoStepCopy,
    totpOnly: Boolean,
    onOpen: (String) -> Unit,
    onEdit: (String) -> Unit,
    onNew: (EntryType) -> Unit,
    onHealth: () -> Unit,
    onImportOther: () -> Unit,
    onTrash: () -> Unit,
    /** 2.0, task 8: the vault's automatic copies, to say what the calendar copied ([AutoBackup.scheduledNotice]); none in «Códigos». */
    autoBackup: AutoBackup? = null,
) {
    VaultIdleLock(store)
    val state by store.state.collectAsStateWithLifecycle()
    LaunchedEffect(store) { store.load() }
    val list = viewModel { EntryListViewModel(store, totpOnly) }
    val selection by list.selection.ids.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var menu by remember { mutableStateOf(false) }
    // 2.0, task 7 (design «Entradas»): the «+» asks what to keep; in «Códigos» it is a 2FA code, as before.
    var choosing by remember { mutableStateOf(false) }
    val newEntry: () -> Unit = { if (totpOnly) onNew(EntryType.TOTP) else choosing = true }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val actions = vaultActions(store, snackbar)
    // M-4: «Activar huella» cut short by a re-creation of the activity is said here, by the new one, once.
    val interrupted by BiometricVault.interrupted.collectAsStateWithLifecycle()
    // Ronda 1 of phase B (m-9): nothing of the queue on screen first (taking it counts it as seen).
    val openingBusy = rememberUpdatedState(LocalOpeningBusy.current)
    interrupted?.let { message ->
        LaunchedEffect(message) {
            snapshotFlow { openingBusy.value }.first { !it }
            // Seen once shown (F-5): another re-creation while it is on screen cancels this, and the next one shows it.
            // Leaving the list or locking while it is on screen also cancels it: that counts as seen (code review of 1.4.2).
            try {
                snackbar.showSnackbar(message)
            } finally {
                val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
                if (activity?.isChangingConfigurations != true) BiometricVault.interruptionShown(message)
            }
        }
    }

    // 2.0, task 3: «Deshacer» for 5 s after a move to the trash; a lock (or leaving the list) ends it, and a lock forgets it.
    val undoCount by undo.offer.collectAsStateWithLifecycle()
    // 2.0, task 6: each move its own 5 s, also two of one entry each in a row (swipes), which give the same count.
    val undoMove by undo.moves.collectAsStateWithLifecycle()
    val unlocked = state is VaultState.Unlocked
    // Review I-1 of task 6: what is on screen goes at the lock (a message may name an entry, a tag or a folder).
    LaunchedEffect(unlocked) { if (!unlocked) snackbar.currentSnackbarData?.dismiss() }
    // 2.0, task 7: a lock closes the «+» chooser, so it does not come back by itself at the next unlock.
    LaunchedEffect(unlocked) { if (!unlocked) choosing = false }
    LaunchedEffect(undoCount, undoMove, unlocked) {
        if (undoCount == 0) return@LaunchedEffect
        if (!unlocked) return@LaunchedEffect undo.forget()
        // 2.0, task 6: its 5 s are its own: a message on screen («Usuario copiado»…) gives way at once.
        snackbar.currentSnackbarData?.dismiss()
        val answer = withTimeoutOrNull(UNDO_TRASH_MS) {
            snackbar.showSnackbar(movedToTrash(undoCount), actionLabel = UNDO, duration = SnackbarDuration.Indefinite)
        }
        if (answer == SnackbarResult.ActionPerformed) {
            try {
                undo.undo()
            } catch (e: Exception) {
                undo.forget() // A full disk: the entries stay in the trash, where «Restaurar» still brings them back.
            }
        } else {
            undo.forget()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                // 2.0, task 2: with the vault open, its name (and the way to another vault) is the title of the tab.
                title = { if (!totpOnly && state is VaultState.Unlocked) LocalVaultSwitcher.current() else Text(if (totpOnly) "Códigos 2FA" else "Bóveda") },
                actions = {
                    if (state is VaultState.Unlocked) {
                        TextButton(onClick = { store.lock() }) { Text("Bloquear") }
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Más opciones") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            FilterObscuredTouches() // The menu is its own window: no taps through an overlay on top of it.
                            val bio = BiometricVault.enabled(context, store.id)
                            if (BiometricVault.available(context)) {
                                DropdownMenuItem(text = { Text(if (bio) "Desactivar huella" else "Activar huella") }, onClick = {
                                    menu = false
                                    if (bio) {
                                        scope.launch {
                                            BiometricVault.disable(context, store.id)
                                            snackbar.showSnackbar("Huella desactivada")
                                        }
                                    } else {
                                        val activity = context.fragmentActivity() ?: return@DropdownMenuItem
                                        val key = store.dataKeyCopy() ?: return@DropdownMenuItem
                                        BiometricVault.enable(activity, store.id, key) { err -> scope.launch { snackbar.showSnackbar(err ?: "Huella activada") } }
                                    }
                                })
                            }
                            DropdownMenuItem(text = { Text("🩺 Salud de la bóveda") }, onClick = {
                                menu = false
                                onHealth()
                            })
                            // 2.0, task 3: the trash, with how many entries it holds.
                            val trashed = (state as? VaultState.Unlocked)?.trash?.size ?: 0
                            DropdownMenuItem(text = { Text("🗑 $TRASH_OPEN ($trashed)") }, onClick = {
                                menu = false
                                onTrash()
                            })
                            DropdownMenuItem(text = { Text("Exportar copia cifrada") }, onClick = {
                                menu = false
                                actions.export()
                            })
                            DropdownMenuItem(text = { Text("Importar copia") }, onClick = {
                                menu = false
                                actions.import()
                            })
                            // 1.4.0: entries from another app's export, added to this vault (it does not replace it).
                            DropdownMenuItem(text = { Text(IMPORT_TITLE) }, onClick = {
                                menu = false
                                onImportOther()
                            })
                            DropdownMenuItem(text = { Text("Cambiar contraseña maestra") }, onClick = {
                                menu = false
                                actions.changeMaster()
                            })
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            // 2.0, task 6: while selecting, the selection bar is at the bottom instead.
            if (state is VaultState.Unlocked && selection.isEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = newEntry,
                    // The icon says the name: material3 clears the semantics of the text (TalkBack would say nothing).
                    icon = { Icon(Icons.Default.Add, contentDescription = if (totpOnly) "Código" else "Añadir") },
                    text = { Text(if (totpOnly) "Código" else "Añadir") },
                )
            }
        },
    ) { padding ->
        VaultGate(store, onImport = actions.import, modifier = Modifier.padding(padding)) {
            // Review I-1 of task 6: a message can name an entry, a tag or a folder; it lives in a scope of the open vault's
            // content, which a lock cancels with it, so none still waiting comes up over «Bóveda bloqueada».
            val vaultScope = rememberCoroutineScope()
            val message: (String) -> Unit = { text -> vaultScope.launch { snackbar.showSnackbar(text) } }
            // 2.0, task 8: one line once 30 days have passed since a copy of this vault was checked (not in «Códigos»).
            val checkedAt = (state as? VaultState.Unlocked)?.data?.lastCheckedBackupAt
            Column(Modifier.fillMaxSize()) {
                if (!totpOnly && checkedAt != null) BackupCheckNoticeLine(checkedAt, explain = false, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                Box(Modifier.weight(1f)) {
                    EntryList(
                        store, undo, twoStep, totpOnly, list, onOpen, onEdit, newEntry,
                        onImport = actions.import, onImportOther = onImportOther, onMessage = message,
                    )
                }
            }
            // 2.0, task 8: what the calendar copied, said once; AutoBackup drops it at every lock, and this scope dies with one.
            val scheduled = autoBackup?.scheduledNotice?.collectAsStateWithLifecycle()?.value
            if (scheduled != null) {
                LaunchedEffect(scheduled) {
                    // Ronda 1 of phase B (m-9): taken only once nothing of the queue is on screen.
                    snapshotFlow { openingBusy.value }.first { !it }
                    // Review M-1: taken once, and shown only if no lock came since it was posted.
                    if (autoBackup.takeScheduled(scheduled)) snackbar.showSnackbar(scheduled)
                }
            }
            // 2.0, task 6: back in the app after «Copiar usuario», «Copiar contraseña» for what is left of its 30 s.
            PasswordOfferOnReturn(store, twoStep, snackbar) { e -> copyOfferedPassword(context, vaultScope, store, twoStep, e, message) }
        }
    }
    if (choosing && state is VaultState.Unlocked) {
        NewEntryChooser(onDismiss = { choosing = false }) { type ->
            choosing = false
            onNew(type)
        }
    }
}

/**
 * What every screen that needs the open vault shows until it is: a spinner while loading, «Crea tu bóveda» with no vault
 * and «Bóveda bloqueada» when locked. Only with the vault open does it draw [content], with the entries (the dialog of
 * the upgrade to format v4 is the navigation's, ronda 1 of task 10 phase B, I-1); when the vault locks, [content] leaves the composition at once, so no data stays on screen. Any touch counts as use for the idle lock.
 * [onImport] is the «Importar una copia exportada» button of the creation screen (see [vaultActions]).
 */
@Composable
fun VaultGate(store: VaultStore, onImport: () -> Unit, modifier: Modifier = Modifier, content: @Composable (List<VaultEntry>) -> Unit) {
    val state by store.state.collectAsStateWithLifecycle()
    Box(modifier.fillMaxSize().touchesVault(store)) {
        when (val s = state) {
            VaultState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
            VaultState.NoVault -> CreateVault(store, onImport = onImport)
            VaultState.Locked -> UnlockVault(store)
            // Ronda 1 of phase B (I-1): the choice before passing to format v4 and its line after are drawn by the navigation
            // (AppNavHost, openingItem), over every screen with the vault open, «Salud» included.
            is VaultState.Unlocked -> content(s.entries)
        }
    }
}

@Composable
private fun CreateVault(store: VaultStore, onImport: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var understood by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    // R72, 2: an import into this empty vault goes on after its dialog closes, and after leaving this screen.
    val importando by store.importando.collectAsStateWithLifecycle()
    val ocupada = busy || importando
    // Review F5, M2: a password that is not valid text, or no memory for Argon2id, says so; anything else, «Inténtalo de nuevo».
    var failed by remember { mutableStateOf<String?>(null) }
    // A single known word is not a master: the lists load off the main thread (null until they are in), once for this
    // screen, and the button of creating waits for them.
    val words = rememberMasterWords()
    // RT-22 (ii): while another vault of the phone has its file, this empty one can only be deleted («Bóvedas»); read off
    // the main thread, nothing offered until it is known.
    val guard = LocalEmptySlotGuard.current
    val mayFill by produceState<Boolean?>(null, store) { value = guard() }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LocalVaultSwitcher.current()
        when (mayFill) {
            null -> {
                CircularProgressIndicator(Modifier.size(24.dp))
                return@Column
            }
            false -> {
                Text(VAULT_NEW_NEEDS_OPEN)
                return@Column
            }
            true -> Unit
        }
        Text("Crea tu bóveda", style = MaterialTheme.typography.headlineSmall)
        failed?.let { Text(it, color = NegativeColor) }
        Text(VAULT_CREATE_SHORT)
        MoreInfo { Text(VAULT_CREATE_INTRO, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        PasswordField(a, { a = it }, label = "Contraseña maestra (mínimo $MIN_MASTER caracteres)")
        // CRY-A01: as soon as there is text, what is missing (length first, then strength, then a single known word); the
        // button waits for null. A polite live region, so TalkBack announces it when it changes.
        val problem = newMasterProblem(a, words ?: emptySet())
        if (a.isNotEmpty()) problem?.let { Text(it, color = NegativeColor, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        PasswordField(b, { b = it }, label = "Repítela")
        if (b.isNotEmpty() && a != b) Text("No coinciden", color = NegativeColor)
        // MASTER_TOO_WEAK already gives this advice: the fixed hint waits until that text is gone.
        if (problem != MASTER_TOO_WEAK) {
            Text(
                "Consejo: usa una frase de 5 o 6 palabras que solo tú conozcas (el Generador te puede dar una).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // One control for TalkBack, the whole row (RB-3).
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.toggleable(value = understood, role = Role.Checkbox) { understood = it }.heightIn(min = 48.dp),
        ) {
            Checkbox(checked = understood, onCheckedChange = null)
            Text("Entiendo que si olvido la contraseña maestra nadie puede recuperar lo que guarde.", modifier = Modifier.padding(start = 8.dp))
        }
        Button(
            enabled = !ocupada && words != null && problem == null && a == b && understood,
            onClick = {
                busy = true
                failed = null
                val pw = a.toCharArray()
                scope.launch {
                    try {
                        // RT-22 (ii): checked again right before the store is called.
                        if (!guard()) {
                            failed = VAULT_NEW_NEEDS_OPEN
                            return@launch
                        }
                        // A fingerprint left from a previous (deleted or damaged) vault wraps the wrong key.
                        BiometricVault.disable(context, store.id)
                        store.create(pw)
                    } catch (e: Exception) {
                        failed = createVaultErrorText(e)
                    } finally {
                        pw.fill('\u0000')
                        busy = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Crear bóveda") }
        if (ocupada) CircularProgressIndicator(Modifier.size(24.dp))
        OutlinedButton(onClick = onImport, enabled = !ocupada, modifier = Modifier.fillMaxWidth()) { Text("Importar una copia exportada") }
        Text(
            "Sirve una copia .sgbak de esta app (con los adjuntos) o una exportación .json de la 1.0.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun UnlockVault(store: VaultStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pw by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmDestroy by remember { mutableStateOf(false) }
    // A key that opened nothing (CRY-A02): the button is gone for this screen even if turning it off ever threw.
    var fingerprintStale by remember { mutableStateOf(false) }
    val bio = !fingerprintStale && BiometricVault.enabled(context, store.id) && store.biometricAllowed
    fun withFingerprint() {
        val activity = context.fragmentActivity() ?: return
        // The key is handed over even if this screen's scope is gone (a rotation): opened or wiped, never dropped (BOV-3);
        // only the store's own texts are shown, never a raw exception (LIBRE-4). A key of another vault (a fingerprint
        // that outlived a change of master password or an import) turns the fingerprint off and says so (CRY-A02);
        // launchUnlockWithKey shows the text even if turning it off throws, as VaultBackup does after a new master.
        BiometricVault.unlock(activity, store.id, onKey = { key ->
            scope.launchUnlockWithKey(store, key, onWrongKey = {
                fingerprintStale = true
                BiometricVault.disable(context, store.id)
            }) { error = it }
        }, onError = { error = it })
    }
    LaunchedEffect(Unit) { if (bio) withFingerprint() }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 2.0, task 2: which vault this is («Bóveda N» and its colour, before unlocking) and the way to another.
        LocalVaultSwitcher.current()
        Text("🔒 Bóveda bloqueada", style = MaterialTheme.typography.headlineSmall)
        PasswordField(pw, { pw = it; error = null }, label = "Contraseña maestra")
        Button(
            enabled = !busy && pw.isNotEmpty(),
            onClick = {
                busy = true
                val chars = pw.toCharArray()
                scope.launch {
                    try {
                        store.unlock(chars)
                        pw = ""
                    } catch (e: CryptoFailure) {
                        // A file this version cannot open, or an Argon2id that cannot run here, is not a forgotten password
                        // («He olvidado» deletes it): ronda 1 of phase C (I-2), one closed list.
                        error = masterUnlockErrorText(e)
                    } catch (e: Exception) {
                        error = "No se pudo abrir la bóveda"
                    } finally {
                        chars.fill('\u0000')
                        busy = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Desbloquear") }
        if (busy) CircularProgressIndicator(Modifier.size(24.dp))
        if (bio) OutlinedButton(onClick = ::withFingerprint, modifier = Modifier.fillMaxWidth()) { Text("Usar huella") }
        if (BiometricVault.enabled(context, store.id)) {
            when (store.biometricRefusal) {
                BiometricRefusal.CLOCK -> Text(CLOCK_CHANGED_TEXT, style = MaterialTheme.typography.bodySmall)
                BiometricRefusal.MASTER_DUE ->
                    Text("Por seguridad, cada 7 días hay que escribir la contraseña maestra.", style = MaterialTheme.typography.bodySmall)
                // 2.0: a vault of version 2 or 3 passes to v4 with the master password, once.
                BiometricRefusal.UPGRADE -> Text(UPGRADE_NEEDS_MASTER, style = MaterialTheme.typography.bodySmall)
                // A file this version cannot open: no notice (the master password says it is not compatible).
                BiometricRefusal.UNSUPPORTED, null -> Unit
            }
        }
        error?.let { Text(it, color = NegativeColor) }
        TextButton(onClick = { confirmDestroy = true }) { Text("He olvidado la contraseña maestra") }
    }
    if (confirmDestroy) {
        AlertDialog(
            onDismissRequest = { confirmDestroy = false },
            title = { Text("Sin la contraseña no hay recuperación") },
            text = {
                FilterObscuredTouches()
                Text(RESET_WIPES_DAMAGED)
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDestroy = false
                    scope.launch {
                        // 2.1.2, R-3: one at a time with the creation, import and deletion of vaults, never cut half
                        // way, and only of this vault while it is still the active one. Final review, B1-1: the
                        // fingerprint off (CRY-A02) and the pickers' places forgotten (1.4.2) go inside, once the vault
                        // is known to be still the active one and before it is deleted; after a switch, nothing.
                        val container = (context.applicationContext as? SeguridadApp)?.container
                        val before: suspend () -> Unit = {
                            BiometricVault.disable(context, store.id)
                            pickerPlaces(context)?.forgetAll()
                        }
                        if (container != null) container.destroyActive(store, before) else { before(); store.destroy() }
                    }
                }) { Text("Borrar bóveda", color = NegativeColor) }
            },
            dismissButton = { TextButton(onClick = { confirmDestroy = false }) { Text("Cancelar") } },
        )
    }
}

/** «Copiar contraseña» of the copy in two steps: the password of [e] as the open vault holds it now, then the offer ends. */
internal fun copyOfferedPassword(context: Context, scope: CoroutineScope, store: VaultStore, twoStep: TwoStepCopy, e: VaultEntry, onMessage: (String) -> Unit) {
    val live = liveEntry(store, e.id)?.takeIf { it.passwordForHealth().isNotEmpty() } ?: return twoStep.clear()
    copySensitive(context, live.passwordForHealth()) {
        twoStep.clear()
        scope.launch { val _ = runCatching { store.markUsed(live.id) } }
        onMessage(PASSWORD_COPIED)
    }
}

fun typeIcon(t: EntryType) = when (t) {
    EntryType.LOGIN -> "🔑"
    EntryType.SEED -> "🌱"
    EntryType.NOTE -> "📝"
    EntryType.TOTP -> "⏱"
    EntryType.IDENTITY -> "🪪"
    EntryType.CONTACT -> "👤"
    EntryType.CARD -> "💳"
    EntryType.WIFI -> "📶"
    EntryType.LICENSE -> "🧾"
    EntryType.PASSPORT -> "🛂"
}
