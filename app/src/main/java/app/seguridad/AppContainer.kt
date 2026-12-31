// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad

import app.seguridad.core.MemoryPlaceStore
import app.seguridad.core.writeTextAtomically
import app.seguridad.vault.masterChangedInOtherVaultText
import app.seguridad.vault.KDF_COST_KEPT
import app.seguridad.vault.Escrito
import app.seguridad.vault.VaultLimitExceeded
import app.seguridad.vault.VAULT_NEW_NEEDS_OPEN
import app.seguridad.vault.VAULT_FAILED
import app.seguridad.vault.VAULT_NO_MEMORY
import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.KDF_NO_MEMORY_NOW
import app.seguridad.nucleo.Sabido
import app.seguridad.nucleo.esInterno
import app.seguridad.nucleo.textoDeInterno
import app.seguridad.vault.copyFailureText
import app.seguridad.vault.masterUnlockErrorText
import app.seguridad.core.Notice
import app.seguridad.core.PickerPlaces
import app.seguridad.core.PlaceStore
import app.seguridad.net.PwnedPasswords
import app.seguridad.net.TrustedChain
import app.seguridad.net.secureClient
import app.seguridad.settings.CLOCK_WRITE_STEP_MS
import app.seguridad.settings.AppearanceNotice
import app.seguridad.settings.GuideHolder
import app.seguridad.health.MissionPostponements
import app.seguridad.health.LeakResults
import app.seguridad.settings.RenameNotice
import app.seguridad.settings.SettingsStore
import app.seguridad.settings.clockMarkWorthWriting
import app.seguridad.settings.folderInUse
import app.seguridad.settings.folderInUseByAnother
import app.seguridad.settings.backupFolders
import app.seguridad.settings.listedCopies
import app.seguridad.settings.resettingClock
import app.seguridad.settings.seeingClock
import app.seguridad.settings.vault
import app.seguridad.settings.withAutoBackupResult
import app.seguridad.settings.withImportCopy
import app.seguridad.settings.withVault
import app.seguridad.settings.withoutVault
import app.seguridad.imports.compareKey
import app.seguridad.tools.TwoStepCopy
import app.seguridad.tools.qr.QrHandoff
import app.seguridad.tools.share.ShareTemp
import app.seguridad.vault.AutoBackup
import app.seguridad.vault.AutoBackupResult
import app.seguridad.vault.BackupTarget
import app.seguridad.vault.LockReason
import app.seguridad.vault.MasterChanged
import app.seguridad.vault.PRIMARY_VAULT_ID
import app.seguridad.vault.TagColor
import app.seguridad.vault.UndoTrash
import app.seguridad.vault.VaultData
import app.seguridad.vault.VaultDeletion
import app.seguridad.vault.VaultRegistry
import app.seguridad.vault.VaultState
import app.seguridad.vault.VaultStore
import app.seguridad.vault.WordLists
import app.seguridad.vault.checkStructure
import app.seguridad.vault.displayName
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.X509TrustManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/** The settings file, in the app's private files directory. */
const val SETTINGS_FILE = "settings.json"

/**
 * The last guard of [AppContainer.appScope]: an exception a background job did not catch (each one catches what it
 * expects) must never close the app, as it would on Android (BOV-1). An Error (OutOfMemoryError, say) goes on to the
 * thread's handler as before. Nothing is logged: it could carry data.
 */
private val backgroundFailure = CoroutineExceptionHandler { _, e ->
    if (e !is Exception) Thread.currentThread().let { t -> t.uncaughtExceptionHandler?.uncaughtException(t, e) }
}

/**
 * Manual dependency graph, one per process. Plain JVM: no Android types, so jvm-check compiles it too.
 * [backupFolder] opens the folder saved for the automatic copies (Android passes the SAF one), and [releaseFolder]
 * gives its access back when creating a new vault turns them off.
 */
@OptIn(ExperimentalCoroutinesApi::class) // flatMapLatest: the state of whichever vault is active.
class AppContainer(
    filesDir: File,
    /** The app's private cache; holds the copy handed to another app by «Compartir» (see [shareTemp]). */
    cacheDir: File,
    /** The installed version (BuildConfig.VERSION_NAME), for the User-Agent of the HIBP queries. */
    appVersion: String,
    private val backupFolder: (String) -> BackupTarget? = { null },
    private val releaseFolder: (String) -> Unit = {},
    /**
     * Lives as long as the process: the automatic copies, the record of how they went, and the clean-ups that must finish
     * even if the screen that started them goes away (the temporary files of «Abrir lo recibido»).
     */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + backgroundFailure),
    /**
     * A clock that only moves forward, also while the phone sleeps (SeguridadApp passes SystemClock.elapsedRealtime):
     * the vault's idle lock (COV2-2) and the wait before writing the clock mark again after a failed write.
     */
    private val elapsedRealtime: () -> Long = { System.nanoTime() / 1_000_000 },
    /** Where the settings file is read and written (tests run it in place). */
    settingsIo: CoroutineDispatcher = Dispatchers.IO,
    /**
     * Revokes the read permission of a shared copy's URI before [shareTemp] deletes it (ANDROID-1; Android passes
     * Context.revokeUriPermission through the FileProvider). May throw: the copy is deleted all the same.
     */
    revokeShare: (File) -> Unit = {},
    /** 1.4.2: where the kept places of the file pickers are written ([PickerPlaces]); in memory on the JVM. */
    placeStore: PlaceStore = MemoryPlaceStore(),
    /** The app's package, for [PickerPlaces]' check that a place is another app's document. */
    packageName: String = "io.github.egt17baa.clavero",
    /**
     * CRY-B01: the chain the system validated, for the eMudhra check of [client]. SeguridadApp passes androidTrustedChain
     * (Android only); null on the JVM, which checks the chain the server presented (see secureClient).
     */
    trustedChainOf: ((X509TrustManager) -> TrustedChain)? = null,
    /**
     * Opens a file of the app's `assets/` for [wordLists]: SeguridadApp passes AssetManager.open. On the JVM there are
     * none, so the lists cannot be read and the rule of a new master stays at the length and the estimate.
     */
    openAsset: (String) -> InputStream = { name -> throw FileNotFoundException(name) },
    /**
     * 2.0, task 2: forgets the fingerprint key and its preferences of a vault that is deleted ([deleteVault]) or whose
     * settings are left from a deletion cut half way ([forgetOrphanVaults]); Android passes BiometricVault.forget for that
     * vault's id. The key wraps the vault's data key, which also opens the copies made before the deletion: a failure
     * leaves a key that can open those copies with the fingerprint (audit A-1).
     */
    private val forgetBiometric: suspend (String) -> Unit = {},
    /** Where the vaults derive and encrypt ([VaultStore]'s compute); the tests hold it to stop a save half way. */
    private val vaultCompute: CoroutineDispatcher = Dispatchers.Default,
    /** The wall clock of the vaults ([VaultStore]'s now); the tests move it (the trash's 30 days, task 3). */
    private val vaultNow: () -> Long = System::currentTimeMillis,
    /** The Argon2id that wraps a vault's key again after its master opens it ([VaultStore]'s kekDerive); only tests change it. */
    private val vaultKekDerive: app.seguridad.vault.KekDerive = app.seguridad.vault.EXISTING_DERIVE,
    /** Writes a vault's file ([VaultStore]'s writeFile); only tests change it. */
    private val vaultWriteFile: (File, String) -> Unit = { f, text -> f.writeTextAtomically(text) },
) {
    val settings = SettingsStore(File(filesDir, SETTINGS_FILE), settingsIo)

    /**
     * The app's activity is started (MainActivity.onStart to onStop). Set to false in onStop before the vault is locked,
     * so a lock seen while it is true happened with the app in use, on any tab («PIN y códigos» wipes then); a lock
     * from leaving the app is seen with it false.
     */
    @Volatile var foreground: Boolean = false

    private val _awayInOtherApp = MutableStateFlow(false)

    /**
     * COV2-3: in split screen or a floating window, another app has the focus (Seguridad is still visible, so no onStop).
     * Set by MainActivity through [leftForAnotherApp] and [backFromAnotherApp]; the vault's idle lock reads it (the
     * «Al salir» backstop) and «PIN y códigos» counts it as time away (M3 of the F1 review). The app's own dialogs and
     * menus never change it: they are windows of the activity, not activities.
     */
    val awayInOtherApp: StateFlow<Boolean> = _awayInOtherApp.asStateFlow()

    /**
     * The word lists of `assets/` (the rule of a new master and the Generator's phrases), read once per process and off
     * the main thread, so no screen reads or normalizes them again when it opens or turns (F6). Not secret.
     */
    val wordLists = WordLists(openAsset)

    /**
     * 2.0, task 2: the vaults of the phone (ids, colours, order and the last one opened; never names) in
     * `files/vaults.json`. Read once, here: a few hundred bytes, before the first frame as the settings.
     */
    val registry = VaultRegistry(filesDir)

    /** 1.4.2: where each file picker opens ([PickerPlace]); forgotten with the vault. */
    val pickerPlaces = PickerPlaces(placeStore, packageName, sessionOpen = { vault.state.value is VaultState.Unlocked })

    /** The only connection of the app (Have I Been Pwned), with the eMudhra keys distrusted; built on first use. */
    val client: OkHttpClient by lazy { secureClient(appVersion, trustedChainOf) }

    private val vaultDir = File(filesDir, "vault")

    /**
     * The notice of the new name (owner's decision, 31-10-2026), shown once to those who updated: here, not in a screen,
     * so a rotation keeps the dialog up until «Entendido».
     */
    val renameNotice = RenameNotice(settings, appScope)

    /** 2.0, task 5 bis (R-C8): the line after updating on how to go back to a look without transparencies. */
    val appearanceNotice = AppearanceNotice(settings, appScope)

    /** 2.0, task 10 (phase B): the guide on screen (the one due at the start, or one asked for from Ajustes). */
    val guide = GuideHolder(settings, appScope)

    /** 2.0, task 10 (phase B): «Ahora no» of the missions, per vault and until its next unlock; in memory only. */
    val missionPostponements = MissionPostponements()

    /**
     * At the start of the app, after the settings are loaded: decides once whether the notice of the new name is due
     * ([SettingsStore.decideRenameNotice]). Data from an earlier version: the settings file, or anything in the vault's
     * folder (the vault, its attachments, a damaged vault set aside). Blocking file access: call off the main thread.
     */
    suspend fun decideRenameNotice() {
        settings.decideRenameNotice(vaultExists = vaultDir.listFiles()?.isNotEmpty() == true)
    }

    /**
     * Another app took the focus in multi-window. With «Al salir» the vault's backstop counts from now
     * ([VaultStore.leftForAnotherWindow], M1); a repeat while already away changes nothing. Audit B-4 (c): the offer of
     * «Copiar contraseña» counts this as leaving ([TwoStepCopy.markLeft]); the vault stays open and the screen started here,
     * so the offer shows at once, in Clavero's part of the screen.
     */
    fun leftForAnotherApp() {
        if (_awayInOtherApp.value) return
        vault.leftForAnotherWindow()
        twoStepCopy.markLeft()
        _awayInOtherApp.value = true
    }

    /**
     * 2.0, task 9, ronda 1 (I-1): the app was left (MainActivity.onStop, not a rotation). Unless a picker or the scanner
     * the app opened is on top ([keepOpenOnce], the rule of the lock on leaving), every QR text waiting for a vault screen
     * goes, a wifi password or a 2FA key at the locked gate included ([QrHandoff.appLeft]), and those screens go back.
     */
    fun leftApp(keepOpenOnce: Boolean) {
        if (!keepOpenOnce) QrHandoff.appLeft()
    }

    /**
     * 2.1.2, C-1: how many times the app was left with the lock on leaving ([lockOnLeave]). [newVault] reads it before it
     * starts, so a leave that lands on the vault of before (or on the new one before it is open) still locks the new one.
     */
    private val leaves = AtomicInteger()

    /**
     * 2.1.2, C-1: the lock on leaving the app (MainActivity.onStop, unless a picker or the scanner the app opened is on
     * top, and not on a rotation): counts the leave in [leaves] first, then locks the active vault with
     * [LockReason.LEFT_APP], as before.
     */
    fun lockOnLeave() {
        leaves.incrementAndGet()
        vault.lock(LockReason.LEFT_APP)
    }

    /** Back on top: the time away is checked first (it may lock, as on onStart), then the flag goes. */
    fun backFromAnotherApp() {
        vault.lockIfIdle()
        _awayInOtherApp.value = false
    }

    // The A11 clock marks, one per vault (2.0, ruling T2, I-1). The ones in force are kept here, in memory, and saved to
    // the settings when it is worth it: a write that fails (a full disk) never closes the app and never lowers the mark
    // the fingerprint is checked against (BOV-1). All guarded by [clockLock].
    private val clockLock = Any()

    /**
     * Per vault, the highest time told by [rememberClock] since that vault's last [resetClock] (or since the app started).
     * 2.0 (ruling T2, I-1): every time seen raises it for every vault; a reset is only its own vault's.
     */
    private val clockSeen = HashMap<String, Long>()

    /** Per vault, a reset not saved yet: its mark restarts there instead of at the saved one. */
    private val clockLowered = HashMap<String, Long>()

    /** Counts the resets, so a write that started before one never clears it. */
    private var clockResets = 0

    private var clockWriting = false

    /** [elapsedRealtime] before which no write is tried again, after one failed. */
    private var clockRetryAt = Long.MIN_VALUE

    /** The vaults of the list: the only ones whose marks are kept and written (a deleted one is never brought back). */
    private fun clockIds(): List<String> = registry.vaults.value.map { it.id }

    /** [clockMark] with [clockLock] held. */
    private fun markOf(id: String): Long =
        maxOf(clockLowered[id] ?: settings.settings.value.vault(id).clockHighWaterMs, clockSeen[id] ?: 0L)

    /**
     * The highest time the app has seen (A11) for the vault [id]: its saved mark, or its reset not saved yet, raised by
     * every time seen since. That vault's fingerprint gate reads it, so a mark that could not be saved still counts.
     * Only that vault's master password lowers it ([resetClock]).
     */
    fun clockMark(id: String): Long = synchronized(clockLock) { markOf(id) }

    /**
     * Keeps the highest time seen (it only rises), for every vault. Called at every unlock and touch and once at start,
     * so it writes only when the time is [CLOCK_WRITE_STEP_MS] past a saved mark: the saved one may lag by that much,
     * well under the 5 minutes of slack, and the one in memory never does.
     */
    fun rememberClock(seen: Long) {
        synchronized(clockLock) {
            for (id in clockIds()) {
                if (seen > (clockSeen[id] ?: 0L)) clockSeen[id] = seen
                if (seen > (clockUsed[id] ?: 0L)) clockUsed[id] = seen
            }
        }
        saveClock()
    }

    /**
     * The start of the app (SeguridadApp): raises the A11 marks as [rememberClock] does, but is no use of any vault, so
     * the trash's clock ([trashClockMark]) does not take it: a clock set forward while the app was closed is seen at the
     * start, and must still look set forward at the first unlock (task 3, focus 3).
     */
    fun appStarted(now: Long) {
        synchronized(clockLock) {
            for (id in clockIds()) if (now > (clockSeen[id] ?: 0L)) clockSeen[id] = now
        }
        saveClock()
    }

    /**
     * Per vault, the highest time seen in this process by a use (an unlock, a touch, a master check; any vault's, as the
     * A11 marks), never by the start of the app ([appStarted]): in memory only.
     */
    private val clockUsed = HashMap<String, Long>()

    /**
     * 2.0, task 3: the mark the trash's clock rule of the vault [id] reads before an unlock ([app.seguridad.vault.purgedTrash],
     * focus 3): the highest time the app saw in use in this process; 0 when none. Not the A11 mark, which the start of the
     * app raises to the time of that start (so a clock set forward while the app was closed would never look so), and
     * which is saved (so a start of an earlier process would count too).
     */
    fun trashClockMark(id: String): Long = synchronized(clockLock) { clockUsed[id] ?: 0L }

    /**
     * After a master password check of the vault [id] its mark restarts at [now], even lower: a clock set forward by
     * mistake heals, for that vault only (ruling T2, I-1: another vault's master never heals the clock of this one's
     * fingerprint).
     */
    private fun resetClock(id: String, now: Long) {
        synchronized(clockLock) {
            clockLowered[id] = now
            clockSeen[id] = now
            clockUsed[id] = now
            clockResets++
        }
        saveClock()
    }

    /** A new vault [id] starts with the highest mark of that moment, of any vault (ruling T2, I-1). */
    private fun startClock(id: String) {
        synchronized(clockLock) {
            val highest = (clockIds() - id).maxOfOrNull { markOf(it) } ?: 0L
            clockLowered.remove(id)
            clockSeen[id] = maxOf(highest, clockSeen[id] ?: 0L)
        }
        saveClock()
    }

    /** A vault that is gone: its mark is not kept. */
    private fun forgetClock(id: String) {
        synchronized(clockLock) {
            clockSeen.remove(id)
            clockLowered.remove(id)
            clockUsed.remove(id)
        }
    }

    /**
     * Writes the vaults' marks to the settings when one is due (a reset, or a rise of [CLOCK_WRITE_STEP_MS]), one write
     * at a time, all of them in that write. A failed write is tried again by a later call, once [CLOCK_WRITE_STEP_MS]
     * have passed; meanwhile the marks in memory are the ones that count.
     */
    private fun saveClock() {
        synchronized(clockLock) {
            val s = settings.settings.value
            val due = clockLowered.isNotEmpty() || clockIds().any { clockMarkWorthWriting(s.vault(it).clockHighWaterMs, clockSeen[it] ?: 0L) }
            if (!due || clockWriting || elapsedRealtime() < clockRetryAt) return
            clockWriting = true
        }
        appScope.launch {
            var resets = -1
            var saved = false
            try {
                settings.update { s ->
                    synchronized(clockLock) {
                        resets = clockResets
                        // For each vault, its reset not saved yet (it may lower the mark), then the highest time seen since
                        // (only raises it).
                        clockIds().fold(s) { all, id ->
                            all.withVault(id) { v -> (clockLowered[id]?.let(v::resettingClock) ?: v).seeingClock(clockSeen[id] ?: 0L) }
                        }
                    }
                }
                saved = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A full disk: the marks stay in memory (see [clockMark]) and are written later. Never closes the app.
            } finally {
                synchronized(clockLock) {
                    clockWriting = false
                    if (saved && resets == clockResets) clockLowered.clear()
                    if (!saved) clockRetryAt = elapsedRealtime() + CLOCK_WRITE_STEP_MS
                }
            }
            if (saved) saveClock() // What was told while this write ran.
        }
    }

    /**
     * The one shared image copy (cacheDir/compartir/<random>/): wiped at start and on return after 10 minutes, never on
     * lock; the permission of its URI is revoked whenever it goes.
     */
    val shareTemp = ShareTemp(cacheDir, System::currentTimeMillis, revokeShare)

    val pwned: PwnedPasswords by lazy { PwnedPasswords(client) }

    /**
     * 2.0, task 2: one vault of the phone, built the first time it is needed and kept while it is on the list: its store
     * (its own file, folder, data key and settings) and its automatic copies, in a scope of its own that a deletion
     * cancels. Every vault is always locked but the active one ([activeVault]): the store's gate refuses to open any other.
     */
    private inner class Slot(val id: String) {
        val scope = CoroutineScope(appScope.coroutineContext + SupervisorJob(appScope.coroutineContext[Job]))

        /** files/vault/vault.bin for the first vault, files/vaults/<id>/vault.bin for the others; never in backups (allowBackup is off). */
        val store: VaultStore = VaultStore(
            File(registry.dirOf(id), "vault.bin"),
            compute = vaultCompute,
            now = vaultNow,
            kdf = { settings.settings.value.vault(id).kdf.params },
            idleLockMs = { settings.settings.value.lockAfter.ms },
            inForeground = { foreground },
            // The copies' rotation does not know which vault each copy is of: a new vault (the old one damaged and set
            // aside, or deleted) would have it delete the old vault's copies. Turned off; Ajustes says so.
            beforeCreate = {
                firstVaultMade(created = true) // 2.0, task 10: «Modo sencillo» on for the first vault of a new install.
                settings.turnOffAutoBackupForNewVault(id).forEach { releaseIfUnused(it) }
            },
            // Same for an import: the copies stay on, but those made so far (the replaced vault's) are never deleted. Written
            // before the vault is saved, and put back if that fails (COPIAS-3); a copy still being written of the replaced
            // vault is told apart by the vault's generation (CADENAS-3, see [recordAutoBackup]).
            beforeReplace = {
                firstVaultMade(created = false) // 2.0, task 10: a first vault from a copy leaves «Modo sencillo» off.
                // 2.1.1, branch review BR-1: the leaks of «Salud» are the replaced vault's (the vault stays open, so no lock
                // forgets them): gone now, and a check running stops. If the import then fails, only they are lost.
                leakResults.forget()
                settings.forgetAutoBackupCopiesForImport(id)
            },
            // A11, each vault's own mark: every time seen raises them all, its master password lowers only its own.
            clockHighWater = { clockMark(id) },
            onClockSeen = ::rememberClock,
            onClockReset = { now -> resetClock(id, now) },
            // 2.0, task 3: the trash's clock, which the start of the app does not raise.
            trashClockMark = { trashClockMark(id) },
            elapsed = elapsedRealtime,
            awayInMultiWindow = { _awayInOtherApp.value },
            id = id,
            active = { activeId == id },
            // Branch review, row 45: the vault opened with the cost it had (no memory to raise it), said once.
            onCostKept = { vaultsNotices.post(KDF_COST_KEPT) },
            kekDerive = vaultKekDerive,
            writeFile = vaultWriteFile,
        )

        /**
         * Encrypted copies of this vault to the folders chosen for it in Ajustes (2.0, task 8: up to 3 targets, each with
         * its calendar), a few seconds after each change or when the calendar says so.
         */
        val autoBackup: AutoBackup = AutoBackup(
            store,
            targets = { settings.settings.value.vault(id).targets },
            open = backupFolder,
            scope,
            now = System::currentTimeMillis,
            onResult = { recordAutoBackup(id, store, it) },
            onImportCopy = { folder, copy, generation, oldPassword -> recordImportCopy(id, store, folder, copy, generation, oldPassword) },
            // Task 8, round 4: the A6 request of this vault and what was last told of it.
            a6 = { settings.settings.value.vault(id).a6 },
            onA6 = { state -> recordA6(id, state) },
            // 2.1.2, C-2: a copy under the password of before that its folder refused to delete joins the A6 dialog of this
            // vault, if it is the one open (only ids; nothing is saved).
            onOldPasswordCopy = { _, copy -> if (masterChangedSlot?.id == id) masterChanged.addOldCopy(copy) },
            // Final review of 2.1.2, B1-4: R-16's rule only when another vault copies to the same folder.
            folderShared = { uri -> settings.settings.value.folderInUseByAnother(id, uri) },
        )

        /** 2.0, task 3: «Deshacer» after a move to this vault's trash; a lock of this vault (a switch locks it) forgets it. */
        val undoTrash = UndoTrash(store, elapsedRealtime, scope)
    }

    private val slots = HashMap<String, Slot>()

    /**
     * 2.0, task 10: a vault is being made (created, or imported from a copy): if no vault of the phone has a file yet, it
     * is the first one, and «Modo sencillo» is decided ([SettingsStore.firstVault]: only while undecided, as on a new
     * install). Never throws, so it never stops the vault being made.
     */
    private suspend fun firstVaultMade(created: Boolean) {
        try {
            val none = withContext(Dispatchers.IO) { !anyVaultFile() }
            if (none) settings.firstVault(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Undecided, so off: the vault is made all the same.
        }
    }

    /** The vault [id] of the list ([IllegalArgumentException] for any other), built once. */
    private fun slot(id: String): Slot = synchronized(slots) {
        slots[id] ?: run {
            require(registry.vaults.value.any { it.id == id }) { "Unknown vault" }
            Slot(id).also { slots[id] = it }
        }
    }

    /** The active vault's id. Written by [switchTo] before the one it leaves is locked, so that one's gate is shut first. */
    @Volatile private var activeId: String = registry.lastOpened

    private val _activeVault = MutableStateFlow(slot(activeId).store)

    /**
     * 2.0, task 2: the vault the app shows, the only one that can be open. A screen, a ViewModel or anything else that
     * keeps a store follows this and is built again for the new one ([switchTo]): a store kept from before only ever reads
     * or writes its own vault, which is locked by then, so nothing ends up in the other one.
     */
    val activeVault: StateFlow<VaultStore> = _activeVault.asStateFlow()

    /** [activeVault] now. Read it again after a [switchTo]. */
    val vault: VaultStore get() = activeVault.value

    /** The id of [vault]. */
    val activeVaultId: String get() = activeId

    /** The automatic copies of [vault]. */
    val autoBackup: AutoBackup get() = slot(_activeVault.value.id).autoBackup // Review M-3: always [vault]'s.

    /**
     * 2.0, task 8: the app came to the foreground (MainActivity.onStart): the active vault's copies that are due by their
     * calendar ([AutoBackup.runDue]), off the main thread; with the vault locked they wait for its unlock, which runs
     * them too. No background work: if the app is not opened, there is no copy (Ajustes says so).
     */
    fun appOpened() {
        // Review M-2: in the vault's own scope, which its deletion cancels.
        autoBackup.launchDue(System.currentTimeMillis())
    }

    /** 2.0, task 3: «Deshacer» of the active vault's trash; another vault's (after a switch) has nothing to undo. */
    val undoTrash: UndoTrash get() = slot(_activeVault.value.id).undoTrash

    /** The state of whichever vault is active: what app-wide clean-ups follow (a lock, a switch). */
    val vaultState: Flow<VaultState> = activeVault.flatMapLatest { it.state }

    // [lockEpoch] for the whole app: it goes up with every lock of the active vault and with every switch, and never comes
    // back to a value it had, so something kept for one vault (the offer of «Copiar contraseña») is never accepted in another.
    private val epochLock = Any()
    private var epochBase = 0
    private var epochFrom = 0

    /** Goes up with every lock of the active vault and every switch ([VaultStore.lockEpoch] for the whole app). */
    val lockEpoch: Int get() = synchronized(epochLock) { epochBase + (vault.lockEpoch - epochFrom) }

    private val switching = Mutex()

    /** One create, import as a new vault or delete at a time (each may switch twice). */
    private val changingVaults = Mutex()

    /**
     * 2.0, task 2: makes [id] the active vault. The one open is locked first ([LockReason.MANUAL], with everything a lock
     * does: «PIN y códigos», the screens with secrets), whatever it was doing ends
     * (its mutex: a save already started lands in it, never in the other), and then [id] is shown, locked. The dialog
     * after a change of master password goes too (it is of the vault left). [IllegalArgumentException] for an id not in
     * the list. The same vault again does nothing. 3.0, task 3.2 (R88): one that fails half way leaves the one shown as the
     * active one (locked, if it got to that), and it can be asked for again; the one left is always the one shown, so
     * [lockEpoch] only goes up.
     */
    suspend fun switchTo(id: String) = switching.withLock {
        require(registry.vaults.value.any { it.id == id }) { "Unknown vault" }
        val shown = _activeVault.value.id
        if (id == activeId && id == shown) return@withLock
        val old = slot(shown)
        val next = slot(id)
        withContext(NonCancellable) {
            try {
                // Branch review, A I-1: the active vault changes and the dialog of A6 (of the vault left) closes as one step
                // against [onMasterChanged], so that dialog never opens for another vault. One closed with nothing asked in it
                // is said ([vaultsNotice]): its copies are still under the password of before.
                val lost = synchronized(masterChangedLock) {
                    activeId = id // Shuts the old one's gate before it is locked: an unlock finishing now stays locked.
                    val s = masterChanged.state.value
                    masterChanged.close()
                    // Re-review B i-1: of the vault whose dialog it was.
                    s.takeIf { it.open && it.requestedAt == 0L }?.let { (masterChangedSlot?.id ?: old.store.id) to it.fingerprintFailed }
                }
                lost?.let { (vaultId, fingerprintFailed) -> lostDialogText(vaultId, fingerprintFailed)?.let(vaultsNotices::post) }
                old.store.lock(LockReason.MANUAL)
                old.store.awaitIdle()
                next.store.load()
                synchronized(epochLock) {
                    epochBase += old.store.lockEpoch - epochFrom + 1
                    epochFrom = next.store.lockEpoch
                    _activeVault.value = next.store
                }
            } catch (e: Throwable) {
                // R88, C1: cut half way: the active one is the one still shown, whatever becomes of [id].
                activeId = _activeVault.value.id
                // Its gate was open meanwhile: out of sight, neither [lockOnLeave] nor the idle lock would close it.
                if (_activeVault.value !== next.store) alDeshacer { next.store.lock() }
                throw e
            }
            try {
                registry.setLastOpened(id)
            } catch (e: Exception) {
                // A full disk: the app starts on another vault next time; never blocks the switch.
            }
        }
    }

    /** The colour for a new vault: the first no vault has, or one by turns. */
    private fun nextColor(): TagColor {
        val used = registry.vaults.value.map { it.color }.toSet()
        return TagColor.entries.firstOrNull { it !in used } ?: TagColor.entries[registry.vaults.value.size % TagColor.entries.size]
    }

    /**
     * 2.0, task 2: a new vault with [master] (the caller checks the rule of a new master, MasterPolicy) and [name] (saved
     * inside it, encrypted), born in format v4; it becomes the active one, open (locked, with LockReason.LEFT_APP, if the app was left meanwhile:
     * C-1). Returns its id. The one open before is
     * locked. [app.seguridad.vault.VaultLimitExceeded] when there are already 10, or the name is too long;
     * [IllegalStateException] unless [canAddVault]. If creating it
     * fails, nothing is left of it and the vault of before is active again, locked.
     */
    suspend fun createVault(name: String, master: CharArray): String = newVault(name, made = { it.create(master, name.trim()) })

    /**
     * 2.0, task 2: «Importar como bóveda nueva»: a new vault from a copy ([VaultStore.importReplace], with its master
     * password), with a new id, also when the same copy was imported before; it becomes the active one, open (locked, with
     * LockReason.LEFT_APP, if the app was left meanwhile: C-1). [name] is its name if not blank, else it keeps the
     * copy's; if the app is left while [VaultStore.unlock] runs, the copy's name stays (rename finds it locked). The
     * screen always passes "". Returns its id. The copy is checked and saved in the new vault's
     * folder first, with the vault open before still the active one (review I-2): a wrong password or a damaged copy
     * throws (the exception says why), leaves nothing of the new vault and the vault of before as it was, open or not. 3.0,
     * task 3.2 (R64, D-3): once its file is written, or may be, a failure leaves the new vault on the list, locked.
     * Only then is the vault open before locked and the new one opened with [master] (a second key derivation).
     */
    suspend fun importAsNewVault(input: InputStream, master: CharArray, name: String): String = newVault(
        name,
        conserva = true,
        // Not the active one yet: its gate keeps it locked, so the vault open now stays open while the copy is checked.
        before = { store ->
            store.load()
            // 2.0, task 8 (D-12): a tag of its own, never the copy's.
            store.importReplace(input, master, newTag = true)
        },
        made = { store ->
            store.unlock(master)
            if (name.isNotBlank()) store.rename(name)
        },
    )

    /**
     * Whether another vault can be made now: only from an open one, or when no vault of the phone has a file yet
     * (COV2-1 with several vaults: someone holding the phone for a moment, every vault locked, cannot make one of their own,
     * open, and with it change the settings of the whole app). An empty slot left by «He olvidado la contraseña» can
     * still be made into a vault on its own screen, as before.
     */
    /**
     * RT-22 (i): whether Ajustes lets the guarded settings change now ([app.seguridad.settings.settingsEditable], with
     * [anyVaultFile], the predicate [canAddVault] uses). Reads the disk: off the main thread. Each write asks it again.
     */
    suspend fun settingsEditableNow(): Boolean {
        val state = vault.state.value
        return app.seguridad.settings.settingsEditable(state, withContext(Dispatchers.IO) { anyVaultFile() })
    }

    /**
     * Whether any vault of the phone has its file (shared by [canAddVault] and [settingsEditableNow]); [salvo], an id not
     * looked at ([mayFillEmptySlot]). Reads the disk.
     */
    private fun anyVaultFile(salvo: String? = null): Boolean = registry.vaults.value.any { it.id != salvo && !Files.notExists(File(registry.dirOf(it.id), "vault.bin").toPath()) }

    fun canAddVault(): Boolean = vault.state.value is VaultState.Unlocked || !anyVaultFile()

    /**
     * RT-22 (ii) (owner's decision, 17-11-2026): whether the empty vault shown can be filled now («Crea tu bóveda» and
     * «Importar copia» into it): only when [canAddVault], or when no *other* vault has its file, so while
     * another vault of the phone has its file, the empty one can only be deleted, and making or importing another needs one of the user's vaults open (as «Bóveda nueva» in
     * «Bóvedas»). Checked by the screens right before they call the store; reads the disk. A new vault made or imported
     * from an open one ([createVault], [importAsNewVault]) does not go through it.
     *
     * 3.0, task 3.1 (R70, A2): the file of the vault shown, damaged and not set aside, does not count: its store reads it
     * again and sets it aside before it writes anything, or says why it cannot ([app.seguridad.vault.KEEP_ASIDE_FAILED]).
     */
    suspend fun mayFillEmptySlot(): Boolean = withContext(Dispatchers.IO) {
        val id = activeId // Read once: the state and the exception are of the same vault.
        canAddVault() || (slot(id).store.state.value is VaultState.NoVault && !anyVaultFile(salvo = id))
    }

    /**
     * A new vault: [before] runs on its store while the vault of now is still the active one (so a failure there changes
     * nothing of it), then the switch, then [made]. Review M-3: both get the new vault's own store, never whichever
     * is active.
     *
     * 2.1.2, C-1 (option A, with the Abogado's O-4): [made] always runs, so the new vault is really made, with its name,
     * and no empty slot is left. If the app was left ([lockOnLeave]) at any point since the start, before [made] or while
     * it ran, the new vault is locked with [LockReason.LEFT_APP] right after it: made, listed and active, but locked, as
     * [VaultStore.importReplace] leaves the open vault when the app is left while the copy is read (VaultStore.kt:1549,
     * `val since = epoch`). A leave that landed on the vault of before (still the active one during [before] and the
     * switch) would otherwise miss the new one.
     */
    private suspend fun newVault(
        name: String,
        conserva: Boolean = false,
        before: suspend (VaultStore) -> Unit = {},
        made: suspend (VaultStore) -> Unit,
    ): String {
        // Read before changingVaults (C-1, code-review CR-1): a leave while waiting for the mutex (held, for instance,
        // by forgetOrphanVaults at the start, which runs pruneOrphans under it, or by destroyActive or deleteVault) is
        // seen at the end too; one before this read has already locked the vault of before, and canAddVault refuses as
        // always.
        val leavesAtStart = leaves.get()
        return changingVaults.withLock { newVaultLocked(name, leavesAtStart, conserva, before, made) }
    }

    /**
     * The body of [newVault], under [changingVaults]; [leavesAtStart] was read before the mutex (CR-1). [conserva] (only
     * [importAsNewVault]): a vault already written, or that may be, stays ([quedaCerrada]); an empty one just made is undone.
     */
    private suspend fun newVaultLocked(
        name: String,
        leavesAtStart: Int,
        conserva: Boolean,
        before: suspend (VaultStore) -> Unit,
        made: suspend (VaultStore) -> Unit,
    ): String {
        if (!canAddVault()) throw VaultsRefused(VAULT_NEW_NEEDS_OPEN)
        VaultData(name = name.trim()).checkStructure() // A name too long: nothing is made.
        val previous = activeId
        val info = registry.create(nextColor())
        startClock(info.id) // Ruling T2, I-1: the highest mark of this moment.
        val store = slot(info.id).store
        try {
            before(store)
            switchTo(info.id)
            made(store)
            if (leaves.get() != leavesAtStart) store.lock(LockReason.LEFT_APP)
        } catch (e: Throwable) {
            // R88, C2: first of all, and outside the block below, which may not even be entered: the new vault never stays open.
            alDeshacer { store.lock(if (leaves.get() != leavesAtStart) LockReason.LEFT_APP else LockReason.MANUAL) }
            val escrita = if (conserva) store.importada else Escrito.NO
            try {
                withContext(NonCancellable) {
                    if (escrita != Escrito.NO) quedaCerrada(store, previous) else dropVault(info.id, previous)
                }
            } catch (otro: OutOfMemoryError) {
                // No memory to undo it either: what is said is the first failure.
            }
            throw loQueSeSabe(e, escrita)
        }
        return info.id
    }

    /**
     * R88, C3, and R89-3: what [e] says of an import as a new vault whose file is there, or may be ([escrita]): that, and never to try
     * again, which would make another one, nor that the password is wrong. So does a [CryptoFailure], whatever its text, but for
     * [VAULT_NO_MEMORY], which says already that the vault is saved. A cancellation, or an [Error] that is not of memory, as it is.
     * 3.0, task 3.3: if the core failed, behind [textoDeInterno]; also when it was the save after the import (its name), whose own
     * text is only of that save.
     */
    private fun loQueSeSabe(e: Throwable, escrita: Escrito): Throwable = when {
        escrita == Escrito.NO || e is CancellationException || (e !is Exception && e !is OutOfMemoryError) -> e
        e is CryptoFailure && e.message == VAULT_NO_MEMORY -> e
        e.esInterno() || e is CryptoFailure && Sabido.entries.any { e.message == textoDeInterno(it) } -> CryptoFailure(textoDeInterno(escrita.sabido))
        else -> CryptoFailure(escrita.sabido.frase)
    }

    /**
     * 3.0, task 3.2 (R64, D-3): [store], a new vault written, or that may be, is not deleted: it stays on the list, already
     * locked. If the switch to it was not done, the one of before ([previous]) goes on as the active one.
     */
    private suspend fun quedaCerrada(store: VaultStore, previous: String) {
        if (_activeVault.value !== store) repeat(2) { alDeshacer { switchTo(previous) } } // As in [dropVault].
    }

    /**
     * 3.0, task 3.2: one step of undoing a new vault, best effort: its failure, running out of memory too, neither stops the
     * next one nor hides the failure that is being undone.
     */
    private inline fun alDeshacer(paso: () -> Unit) {
        try {
            paso()
        } catch (e: Exception) {
            // The first failure is the one that counts.
        } catch (e: OutOfMemoryError) {
            // The same.
        }
    }

    /**
     * 2.1.2, R-3: «He olvidado la contraseña maestra» on [store], the vault the screen showed: deleted for good
     * ([VaultStore.destroy], never cut half way), one at a time with the creation, import and deletion of vaults
     * ([changingVaults]). False, with nothing deleted, when [store] is no longer the active vault (a switch came first):
     * never another vault than the one the user confirmed.
     *
     * Final review of 2.1.2, B1-1: [before] (Android: the fingerprint off, CRY-A02, and the pickers' places forgotten) runs
     * here, never cut half way, once [store] is known to be the active vault and before it is deleted. With [switching]
     * held no switch comes between the check and the deletion; a switch that came first touches nothing: false, the
     * vault, its fingerprint and the places as they were. Locks in the order of [newVault]: [changingVaults], then
     * [switching], then the vault's own (in [VaultStore.destroy]).
     */
    suspend fun destroyActive(store: VaultStore, before: suspend () -> Unit = {}): Boolean = withContext(NonCancellable) {
        changingVaults.withLock {
            switching.withLock {
                if (activeId != store.id || _activeVault.value !== store) return@withLock false
                before()
                store.destroy()
            }
        }
    }

    /**
     * Undoes a new vault that could not be made: [previous] active again, and nothing of [id] left. Best effort. 3.0, task 3.2:
     * the switch is tried twice, and if [id] is still the one shown it stays on the list, locked, to be deleted by hand: one
     * shown and not on the list could be filled, and the next start deletes the folders that are not on it.
     */
    private suspend fun dropVault(id: String, previous: String) {
        repeat(2) { alDeshacer { switchTo(previous) } }
        if (_activeVault.value.id == id) {
            alDeshacer { _activeVault.value.lock() }
            return
        }
        alDeshacer { synchronized(slots) { slots.remove(id) }?.let { it.store.lock(); it.scope.cancel() } }
        alDeshacer { forgetClock(id) }
        alDeshacer { registry.remove(id) } // At worst, a folder no vault points at: nothing reads it again until the registry is rebuilt.
        alDeshacer { settings.update { it.withoutVault(id) } } // At worst, settings of a vault that is gone: never read.
    }

    /**
     * 2.0, task 2 (ruling 3): deletes the vault [id] from this phone. A locked vault is not opened (review fixes, CR-7;
     * audit E-3): its [master] is only checked ([VaultStore.checkMasterToDelete]), and [typedName] is compared with the
     * name its data hold; an open one is checked with [VaultStore.confirmMaster]. A wrong master throws
     * [app.seguridad.crypto.CryptoFailure], nothing deleted. [typedName] must be that name as it is shown ([displayName]),
     * compared as the import compares titles ([compareKey]): an invisible character, or spaces at the ends, do not count,
     * the case does. A vault with no file (nothing to protect) needs neither. What happened is the result
     * ([VaultDeletion]); nothing is deleted unless it is [VaultDeletion.DELETED]: not when the name is not its own, the
     * open vault locked during that check or it is no longer the active one ([VaultDeletion.LOCKED]), a file of it is kept
     * for recovery, or it is the only vault (the existing «He olvidado la contraseña» is for that). A vault that locked
     * between the dialog and the confirmation is deleted if its master and its name are its own.
     * It switches to [id] first if it was not the active one (locking the one open). Forgets its fingerprint key first
     * (audit A-1), then deletes its folder (its file and attachments) and its settings, and gives back its copies' folder
     * if no other vault uses it; it never touches the copies already made (R-9, O-2: the confirmation says so). Then the
     * first vault left is active, locked.
     */
    suspend fun deleteVault(id: String, master: CharArray, typedName: String): VaultDeletion = changingVaults.withLock {
        require(registry.vaults.value.any { it.id == id }) { "Unknown vault" }
        // Re-review 1, minor 2: its own outcome, never taken for a damaged file.
        if (registry.vaults.value.size <= 1) return@withLock VaultDeletion.LAST_VAULT
        switchTo(id)
        val store = slot(id).store // Review M-3: the vault named, whatever is active.
        store.load()
        // Review M-2: no master nor name only for a slot with no vault file at all; a file set aside or unreadable stays.
        if (store.state.value is VaultState.NoVault && !isEmptySlot(id)) return@withLock VaultDeletion.KEPT_DAMAGED
        if (store.state.value !is VaultState.NoVault) {
            // Review fixes, CR-7: a locked vault (of any version) is never opened to be deleted: its master is only
            // checked (checkMasterToDelete), so no copy, purge of the trash or new wrap of its key happens.
            val name = if (store.state.value is VaultState.Unlocked) {
                if (!store.confirmMaster(master)) return@withLock VaultDeletion.LOCKED
                (store.state.value as? VaultState.Unlocked)?.data?.name ?: return@withLock VaultDeletion.LOCKED
            } else {
                store.checkMasterToDelete(master) ?: return@withLock VaultDeletion.LOCKED
            }
            val order = registry.vaults.value.indexOfFirst { it.id == id }
            if (compareKey(typedName) != compareKey(displayName(VaultData(name = name), order))) return@withLock VaultDeletion.WRONG_NAME
        }
        withContext(NonCancellable) {
            // Re-review C n-1: the dialog of A6 of the vault being deleted closes with no notice (there is no vault to go
            // back to; [VAULT_DELETED] says the copies stay), never by the switch below, which would say it.
            synchronized(masterChangedLock) {
                if (masterChangedSlot?.id == id && masterChanged.state.value.open) masterChanged.close()
            }
            switchTo(registry.vaults.value.first { it.id != id }.id)
            val gone = synchronized(slots) { slots.remove(id) }
            gone?.scope?.cancel()
            forgetClock(id)
            // Audit A-1 (CRY-A02's order): the fingerprint goes first, while the vault is still listed and on the disk, so
            // a process death half way leaves the vault without fingerprint, never a key of a vault that is gone.
            try {
                forgetBiometric(id)
            } catch (e: Exception) {
                // Best effort, the deletion goes on: a key left in the Keystore wraps this vault's data key, which also
                // opens the copies made before the deletion. forgetOrphanVaults cannot see it (the settings go below).
            }
            registry.remove(id)
            val folders = settings.settings.value.vault(id).backupFolders
            try {
                settings.update { it.withoutVault(id) }
            } catch (e: Exception) {
                // Settings of a vault that is gone: never read again (a new vault never gets the same id).
            }
            folders.forEach { releaseIfUnused(it) }
        }
        VaultDeletion.DELETED
    }

    /**
     * Branch review, B m-2: once at the start, after the settings are read, forgets the settings of a vault that is gone
     * (a deletion cut between the registry and the settings, or a full disk): an id of [Settings.perVault] goes only when
     * it is not in the registry **and** its folder (`files/vaults/<id>/`, or `files/vault/`) does not exist, so a registry
     * that could not be read never takes the settings (nor the A11 marks) of a vault still on the disk. Its fingerprint key
     * is forgotten first (audit A-1 + B-3). Then the copies' folders no vault uses any more are given back. 2.1.2, R-17:
     * before all that, the folders of vaults no longer listed are deleted ([VaultRegistry.pruneOrphans]). Best effort: a
     * failure to forget a fingerprint key does not stop the rest; a failure to write the settings leaves them as they were.
     */
    suspend fun forgetOrphanVaults() = changingVaults.withLock {
        // 2.1.2, R-17: first the folders a deletion could not delete (only with the registry read from its file), so the
        // settings and the fingerprint key of such a vault go below too.
        registry.pruneOrphans()
        val listed = registry.vaults.value.map { it.id }.toSet()
        val all = settings.settings.value
        val gone = all.perVault.keys.filter { id -> id !in listed && !folderOnDisk(id) }
        if (gone.isEmpty()) return@withLock
        val folders = gone.flatMap { all.vault(it).backupFolders }.distinct()
        // Audit A-1 + B-3: its fingerprint key too, before its settings (the only trace of it left), as best effort.
        for (id in gone) {
            try {
                forgetBiometric(id)
            } catch (e: Exception) {
                // Best effort: the settings go below, so the next start does not see it again; the key left in the
                // Keystore wraps this vault's data key, which also opens the copies made before (it needs the
                // fingerprint; audit A-1).
            }
        }
        try {
            settings.update { s -> gone.fold(s) { acc, id -> acc.withoutVault(id) } }
        } catch (e: Exception) {
            return@withLock // A full disk: the next start tries again.
        }
        folders.forEach { releaseIfUnused(it) }
    }

    /** Whether the folder of the vault [id] exists on the disk; an id that names no folder ([VaultRegistry.dirOf]) has none. */
    private fun folderOnDisk(id: String): Boolean = try {
        registry.dirOf(id).exists()
    } catch (e: IllegalArgumentException) {
        false
    }

    /**
     * Whether the folder of the vault [id] has no vault file at all: no `vault.bin` (also one that could not be read) and
     * nothing set aside as damaged (`vault.bin.bad-…`, `att.bad-…`, BOV-2, kept for recovery). Only such a slot is deleted
     * without its master and its name (review M-2). A folder that cannot be listed is empty only if it is known not to be there
     * (R72, 4). Reads the disk.
     */
    fun isEmptySlot(id: String): Boolean {
        val dir = registry.dirOf(id)
        val names = dir.list() ?: return Files.notExists(dir.toPath())
        return names.none { it == "vault.bin" || it.startsWith("vault.bin.bad-") || it.startsWith("att.bad-") }
    }

    private val vaultsNotices = Notice<String>()

    /**
     * 2.0 (review I-2): what the last action of «Bóvedas» said (created, imported, deleted, or why not), until it is shown
     * ([vaultsNoticeShown]). Here, not in the screen: the action switches vaults, which rebuilds every screen.
     */
    val vaultsNotice: StateFlow<String?> = vaultsNotices.value

    fun vaultsNoticeShown(message: String) = vaultsNotices.shown(message)

    private val _vaultsBusy = MutableStateFlow(false)

    /** An action of «Bóvedas» is running ([runVaultsAction]); its screen waits, also after it was rebuilt. */
    val vaultsBusy: StateFlow<Boolean> = _vaultsBusy.asStateFlow()

    /**
     * Runs one action of «Bóvedas» to its end ([block] gives what to say, or null) and keeps what it says in
     * [vaultsNotice]: a limit or a refusal by its own text, a wrong password or a damaged copy by the store's text, and
     * anything else by [VAULT_FAILED], but for no memory: [KDF_NO_MEMORY_NOW] (3.0, R88). A named limit: without memory even to
     * begin ([runMarked]'s own `withContext`), the app closes. Not cut by the caller leaving. One at a time: while another runs ([vaultsBusy]),
     * nothing is done and the result is null.
     */
    suspend fun runVaultsAction(block: suspend () -> String?): String? {
        if (!_vaultsBusy.compareAndSet(false, true)) return null // Another one runs: this one does nothing.
        return runMarked(block)
    }

    /** [runVaultsAction] once [vaultsBusy] is set by the caller; clears it at the end. */
    private suspend fun runMarked(block: suspend () -> String?): String? = withContext(NonCancellable) {
        val message = try {
            block()
        } catch (e: VaultLimitExceeded) {
            e.message
        } catch (e: VaultsRefused) {
            e.message
        } catch (e: CryptoFailure) {
            e.message ?: CryptoFailure().message
        } catch (e: Exception) {
            VAULT_FAILED
        } catch (e: OutOfMemoryError) {
            KDF_NO_MEMORY_NOW // R88, C4: a text, and the app does not close.
        } finally {
            _vaultsBusy.value = false
        }
        // Re-review C n-1: a notice posted while the action ran (the cost kept by the vault it opened, a dialog of A6 a
        // switch closed) is not covered by its result: both are said, the result first ([Notice] keeps one message).
        val said = message?.let { m ->
            val pending = vaultsNotices.value.value
            if (pending != null && pending != m) "$m\n\n$pending" else m
        }
        said?.let(vaultsNotices::post)
        said
    }

    /** [runVaultsAction] in [appScope], for the screen; one at a time ([vaultsBusy]). */
    fun launchVaultsAction(block: suspend () -> String?) {
        // Re-review 1, minor 1: marked busy here, at once and atomically, so a second tap in the same frame does nothing.
        if (!_vaultsBusy.compareAndSet(false, true)) return
        appScope.launch { runMarked(block) }
    }

    /**
     * Gives back the permission of the copies' folder [uri] (a target was removed or changed, or the vault was deleted),
     * unless a target of any vault still has its copies there.
     */
    fun releaseIfUnused(uri: String) {
        // 2.1.2, R-19: the same folder written another way ([app.seguridad.vault.sameFolder]) is still in use.
        if (!settings.settings.value.folderInUse(uri)) releaseFolder(uri)
    }

    /** The vault whose master password changed last ([onMasterChanged]): its dialog replaces its copies, never another's. */
    @Volatile private var masterChangedSlot: Slot? = null

    /**
     * The dialog after a change of master password (A6) and what its replacement of the old copies answered: here, not in
     * a screen, so a rotation during the key derivation or the replacement does not lose it (M-3). 2.0: of the vault whose
     * password changed; a switch closes it.
     */
    val masterChanged = MasterChanged(
        appScope,
        replace = { targets -> (masterChangedSlot ?: slot(activeId)).autoBackup.replaceOldCopies(targets) },
        now = System::currentTimeMillis,
        // 1.4.0: the import copies too, as they are under the password of before (AutoBackup.copyBeforeImport).
        // 2.0, task 8: those of every target; each target only deletes the ids on its own lists.
        oldCopies = { settings.settings.value.vault((masterChangedSlot ?: slot(activeId)).id).listedCopies },
    )

    /** Makes «check the active vault and open the dialog» and «switch and close it» one step each (branch review, A I-1). */
    private val masterChangedLock = Any()

    /**
     * The screen that changed the master password of vault [vaultId] says so ([MasterChanged.changed]). Branch review,
     * A I-1: the dialog opens only if [vaultId] is still the active vault, checked and opened under [masterChangedLock]
     * (so [switchTo] closes it, or it never opens); otherwise it is said in [vaultsNotice] that it was not shown.
     */
    fun onMasterChanged(vaultId: String, fingerprintFailed: Boolean, hasIdentity: Boolean) {
        val opened = synchronized(masterChangedLock) {
            if (vaultId != activeId) {
                false
            } else {
                masterChangedSlot = slot(vaultId)
                masterChanged.changed(fingerprintFailed, hasIdentity)
                true
            }
        }
        if (!opened) lostDialogText(vaultId, fingerprintFailed)?.let(vaultsNotices::post)
    }

    /**
     * Re-review B i-1: what is said of the dialog of A6 of [vaultId] that was not shown or was closed by a switch: by its
     * colour, and with or without folders as the dialog decides its offer (its targets, read now); null (nothing said)
     * when the vault is no longer in the registry.
     */
    private fun lostDialogText(vaultId: String, fingerprintFailed: Boolean): String? {
        val info = registry.vaults.value.firstOrNull { it.id == vaultId } ?: return null
        val hadFolders = settings.settings.value.vault(vaultId).targets.isNotEmpty()
        return masterChangedInOtherVaultText(info.color, hadFolders, fingerprintFailed)
    }

    /**
     * 2.0, task 6: «Copiar contraseña» offered for 30 s after «Copiar usuario» ([TwoStepCopy]): only the entry's id. A
     * lock or a switch of vault ends it ([lockEpoch]), and so does «Importar copia» over the open vault (2.1.2, R-7: the
     * store's [VaultStore.generation]); it is also cleared here.
     */
    val twoStepCopy = TwoStepCopy(elapsedRealtime, lockEpoch = { lockEpoch }, generation = { vault.generation }).also { offer ->
        appScope.launch {
            vaultState.map { it is VaultState.Unlocked }.distinctUntilChanged().collect { open -> if (!open) offer.clear() }
        }
    }

    /**
     * 2.1.1, task 5: the result of «Comprobar filtraciones de los accesos» of «Salud», in memory only, until the vault
     * locks or another one opens ([lockEpoch]), or «Importar copia» replaces the open vault (branch review, BR-1: the
     * store's [VaultStore.generation], and [LeakResults.forget] in `beforeReplace`); its check runs in [appScope], so it
     * goes on while a login is edited. It is also dropped here at every lock.
     */
    val leakResults = LeakResults(appScope, lockEpoch = { lockEpoch }, vaultIdentity = { vault.generation }).also { leaks ->
        appScope.launch {
            vaultState.map { it is VaultState.Unlocked }.distinctUntilChanged().collect { open -> if (!open) leaks.forget() }
        }
    }

    init {
        // 1.4.2: the picker places kept only in memory go at every lock and unlock (PickerPlace.kept). Here, after
        // [vault] exists. A lock and unlock quicker than this collector may be seen as none.
        appScope.launch {
            vaultState.map { it is VaultState.Unlocked }.distinctUntilChanged().drop(1).collect { pickerPlaces.forgetSession() }
        }
    }

    /**
     * Keeps how the last automatic copy of the vault [id] went, for Ajustes, and the copies it made (for the next
     * rotation), if it went to the folder still chosen. Waited for by [AutoBackup] before its next copy, so that one sees
     * this list. The vault's generation is read inside the settings' lock: an import bumps it before it forgets the list
     * (a write that takes that same lock), so a copy of the replaced vault can never put its list back, whichever of the
     * two writes first (CADENAS-3). Only the settings of [id] change.
     */
    internal suspend fun recordAutoBackup(id: String, store: VaultStore, result: AutoBackupResult) {
        try {
            // Review M-5: a late result of a vault deleted meanwhile is dropped, so its settings never come back.
            settings.update { s -> if (!listed(id)) s else s.withVault(id) { v -> v.withAutoBackupResult(result, store.generation) } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A full disk: Ajustes just shows the previous state, and the copy just made is not rotated; never closes the app.
        } catch (e: OutOfMemoryError) {
            // The same (R89).
        }
    }

    /**
     * Lists the import copy [copy] just written to [folder] (VaultSettings.importCopies of [id]), for A6. As
     * [recordAutoBackup], the vault's generation is read inside the settings' lock, so a copy of a vault replaced
     * meanwhile is never listed.
     */
    internal suspend fun recordImportCopy(id: String, store: VaultStore, folder: String, copy: String, generation: Long, oldPassword: Boolean = false) {
        try {
            settings.update { s -> if (!listed(id)) s else s.withVault(id) { v -> v.withImportCopy(folder, copy, generation, store.generation, oldPassword) } }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A full disk: the copy is there, only not listed (A6 counts it as unlisted by its name); never closes the app.
        } catch (e: OutOfMemoryError) {
            // The same (R89).
        }
    }

    /** Task 8, round 4: saves the A6 request of the vault [id] ([A6State]); a vault deleted meanwhile is left alone. */
    internal suspend fun recordA6(id: String, state: app.seguridad.vault.A6State): Boolean {
        return try {
            var saved = false
            settings.update { s ->
                if (!listed(id)) {
                    s
                } else {
                    saved = true
                    s.withVault(id) { v -> v.copy(a6 = state) }
                }
            }
            saved
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false // A full disk: a new request is not made (round 5, m-2); a summary may be told again. Never closes the app.
        } catch (e: OutOfMemoryError) {
            false // The same (R89).
        }
    }

    /** Whether [id] is still a vault of the list (a result that arrives after its deletion is not). */
    private fun listed(id: String): Boolean = registry.vaults.value.any { it.id == id }
}

/** A vault action refused by a rule of the app (not a failure): [message] is a fixed Spanish text that says why. */
class VaultsRefused(message: String) : IllegalStateException(message)

/** Branch review, row 42: [block], an action of «Bóvedas» with a copy, with its [CryptoFailure] said as [copyFailureText]. */
suspend fun <T> copyRefusal(block: suspend () -> T): T = try {
    block()
} catch (e: CryptoFailure) {
    throw VaultsRefused(copyFailureText(e))
}

/** Branch review, row 42: [block], an action of «Bóvedas» with the vault's master password, said as [masterUnlockErrorText]. */
suspend fun <T> masterRefusal(block: suspend () -> T): T = try {
    block()
} catch (e: CryptoFailure) {
    throw VaultsRefused(masterUnlockErrorText(e))
}
