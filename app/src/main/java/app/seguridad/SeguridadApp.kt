// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad

import android.app.Application
import android.os.SystemClock
import app.seguridad.android.BiometricVault
import app.seguridad.android.PrefsPlaceStore
import app.seguridad.android.SafBackupTarget
import app.seguridad.android.androidTrustedChain
import app.seguridad.android.revokeSharedCopy
import app.seguridad.nucleo.Nucleo
import app.seguridad.tools.qr.QrHandoff
import app.seguridad.tools.share.ShareTemp
import app.seguridad.ui.screens.DECRYPT_TMP_PREFIX
import app.seguridad.vault.BACKUP_CHECK_DIR
import app.seguridad.vault.VaultState
import app.seguridad.vault.removeBackupCheckLeftovers
import app.seguridad.vault.wipePkTemp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class SeguridadApp : Application() {
    /**
     * 3.0, part 0: whether the Rust core loaded. Without it nothing else is created (no container, no settings) and
     * MainActivity shows only its screen (NUCLEO_ABI or NUCLEO_NO_CARGA); only the leftovers of an earlier process
     * are deleted from cacheDir ([borrarRestos]).
     */
    var nucleoListo = false
        private set

    val container: AppContainer by lazy {
        AppContainer(
            filesDir,
            cacheDir,
            appVersion = BuildConfig.VERSION_NAME,
            // Only a folder the app holds a persisted permission for (CADENAS-1): any other throws, and no copy goes there.
            backupFolder = { uri -> SafBackupTarget.open(contentResolver, uri) },
            releaseFolder = { uri -> SafBackupTarget.releaseFolder(contentResolver, uri) },
            // Counts deep sleep too (System.nanoTime does not): the idle lock must see the time the screen was off.
            elapsedRealtime = SystemClock::elapsedRealtime,
            // ANDROID-1: no app keeps reading a shared copy's URI once the copy is gone.
            revokeShare = { file -> revokeSharedCopy(this, file) },
            placeStore = PrefsPlaceStore(this),
            packageName = packageName,
            // CRY-B01: the eMudhra check also looks at the chain Android validated, with its cached intermediates.
            trustedChainOf = { androidTrustedChain(it) },
            // F6: the word lists of the master rule and of the Generator, read once per process.
            openAsset = { name -> assets.open(name) },
            // 2.0, task 2 and audit B-3: a deleted vault's fingerprint key and its preferences file go with it.
            forgetBiometric = { id -> BiometricVault.forget(this, id) },
        )
    }

    override fun onCreate() {
        super.onCreate()
        // 3.0, part 0: the core first (System.loadLibrary; its JNI_OnLoad only registers the native methods). Task
        // 1.8 (R-C): cargar also runs the core's known-answer self-test, off the main thread (I-2); the main thread waits
        // for its answer, because nothing may be created or touched before it (some ms, like reading the settings).
        nucleoListo = runBlocking(Dispatchers.Default) { Nucleo.cargar() }
        if (!nucleoListo) {
            // What an earlier process (2.1.x, or this one with the core) left decrypted goes as on every start.
            val compartido = ShareTemp(cacheDir, System::currentTimeMillis) { file -> revokeSharedCopy(this, file) }
            Thread { val _ = runCatching { borrarRestos(compartido) } }.start()
            return
        }
        // The first call through the bridge, off the main thread (I-2): nothing visible depends on it.
        container.appScope.launch(Dispatchers.IO) { val _ = runCatching { Nucleo.version() } }
        // What an earlier process left in cacheDir (see borrarRestos), off the main thread.
        container.appScope.launch(Dispatchers.IO) { borrarRestos(container.shareTemp) }
        // Same for what «Abrir lo recibido» decrypted (one subfolder per operation): never survives a process death, nor
        // the vault being open. Wiped at start and each time the vault is not open, even with the app in the background
        // (the screen's own clean-up only runs while it is in view, and a save picker may be on top). A recursive delete,
        // so off the main thread. Nothing can be decrypted before the first one ends in practice (the vault opens first);
        // if it ever did, the copy would vanish and saving it fails closed («vuelve a descifrar»).
        // The first state collected is Loading, so it is also wiped at start. A QR text the inspector handed to a vault
        // screen (a 2FA key among them) goes at the same moments.
        container.appScope.launch(Dispatchers.IO) {
            // 2.0: of whichever vault is active (a switch locks the one left, which counts as not open).
            container.vaultState.collect {
                if (it !is VaultState.Unlocked) {
                    QrHandoff.clear()
                    wipePkTemp(cacheDir)
                }
            }
        }
        // A few hundred bytes, read before the first frame: the theme, the start notice and the lock time must be the
        // saved ones from the start (a damaged file just gives the defaults). Then, once, whether this start comes after an
        // update from an earlier version (the notice of the new name).
        runBlocking(Dispatchers.IO) {
            container.settings.load()
            container.decideRenameNotice()
        }
        // The clock mark also rises when the app starts, not only on use; the trash's clock does not (task 3, focus 3).
        container.appStarted(System.currentTimeMillis())
        // Branch review, B m-2: the settings of a vault whose deletion was cut half way, once the settings are read.
        container.appScope.launch(Dispatchers.IO) { container.forgetOrphanVaults() }
    }

    /**
     * What an earlier process left in cacheDir, deleted at every start (also without the core: no container needed).
     * Off the main thread.
     * - A decrypted file left behind if the app died before it was saved.
     * - What «Abrir lo recibido» decrypted (one subfolder per operation; also wiped each time the vault is not open).
     * - The copy handed to another app by «Compartir»: its share time lived only in memory, so a new process deletes it
     *   (and revokes its URI). It cannot race a prepare in practice (the user must reach a tool screen and pick a photo
     *   first), and if it ever did, ShareTemp is synchronized: the wipe runs before or after, never in the middle.
     * - What a «Comprobar una copia» cut short by the death of the process left in cacheDir/comprobar/.
     */
    private fun borrarRestos(compartido: ShareTemp) {
        cacheDir.listFiles { f -> f.name.startsWith(DECRYPT_TMP_PREFIX) && f.name.endsWith(".tmp") }?.forEach { it.delete() }
        wipePkTemp(cacheDir)
        compartido.wipeAll()
        removeBackupCheckLeftovers(File(cacheDir, BACKUP_CHECK_DIR))
    }
}
