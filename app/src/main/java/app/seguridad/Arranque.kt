// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad

import app.seguridad.tools.share.ShareTemp
import app.seguridad.vault.BACKUP_CHECK_DIR
import app.seguridad.vault.removeBackupCheckLeftovers
import app.seguridad.vault.wipePkTemp
import java.io.File

/** Decrypted files wait in the app's private cache, in a `dec….tmp`, until saved; leftovers are wiped at start ([borrarRestos]). */
const val DECRYPT_TMP_PREFIX = "dec"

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
internal fun borrarRestos(cacheDir: File, compartido: ShareTemp) {
    cacheDir.listFiles { f -> f.name.startsWith(DECRYPT_TMP_PREFIX) && f.name.endsWith(".tmp") }?.forEach { it.delete() }
    wipePkTemp(cacheDir)
    compartido.wipeAll()
    removeBackupCheckLeftovers(File(cacheDir, BACKUP_CHECK_DIR))
}
