// Oráculo (3.0, M-11): copia de v2.1.2:app/src/main/java/app/seguridad/vault/MasterChanged.kt (scripts/nucleo/copiar-oraculo.sh). No se edita.
package app.seguridad.oraculo.vault

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The dialog after a change of master password (A6), kept as long as the process (in AppContainer), not in the
 * composition: a rotation while Argon2id derives (seconds) re-creates the activity, and the new one must still show it
 * (M-3). Nothing here is a secret: whether it is open, whether the fingerprint could not be turned off, and when the
 * replacement of the old copies was asked and what it answered. [replace] runs in [scope], so its answer is recorded
 * even when no screen is waiting for it.
 *
 * 2.1.2 (design §6, discarded): the offer itself is not saved to disk. If Android closes the app before it is answered,
 * the offer is lost; a request already asked is saved with its targets ([BackupTargetSettings.replacePending]) and goes on. Saving the offer
 * would be new state and new texts for a rare case.
 */
class MasterChanged(
    private val scope: CoroutineScope,
    replace: suspend (List<String>?) -> AutoBackupResult,
    private val now: () -> Long,
    /** The copies listed now (VaultSettings.listedCopies, of every target): read once, when the password has changed ([changed]). */
    private val oldCopies: () -> List<String>? = { null },
) {
    data class State(
        val open: Boolean = false,
        /** The password changed but the fingerprint could not be turned off (PASSWORD_CHANGED_FINGERPRINT_FAILED). */
        val fingerprintFailed: Boolean = false,
        /**
         * R-5 of the earlier dictamen: whether the vault had an identity when the password changed (read then, as the vault
         * locks right after), so «Renovar identidad» is offered only when there is one. True when unknown.
         */
        val hasIdentity: Boolean = true,
        /** When «Borrar las copias automáticas anteriores» was pressed; 0 if not yet. */
        val requestedAt: Long = 0L,
        val answered: Boolean = false,
        val answerError: String? = null,
        /**
         * Round 6 (m-1): the A6 request this dialog asked ([AutoBackupResult.request] of the answer); its summary is the only
         * one it shows. Null when it asked none (the id could not be saved) or the answer is lost.
         */
        val answerRequest: String? = null,
        val busy: Boolean = false,
        /**
         * m2 (CR re-review): the copies listed when the password changed, the only ones «Borrar…» and «Volver a intentarlo»
         * replace (copies made after it are under the new password); null if none could be read.
         */
        val oldCopies: List<String>? = null,
    )

    private val replaceCopies = replace

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Called once the new password is saved (the vault is then locked), from whichever screen changed it. */
    fun changed(fingerprintFailed: Boolean, hasIdentity: Boolean = true) {
        _state.value = State(open = true, fingerprintFailed = fingerprintFailed, hasIdentity = hasIdentity, oldCopies = oldCopies())
    }

    /**
     * 2.1.2, C-2: a copy made under the password of before ([id]) was listed after the dialog read [State.oldCopies] (it
     * was being written when the password changed, and the folder refused to delete it): it joins them, so «Borrar…» and
     * «Volver a intentarlo» delete it too. Nothing while the dialog is closed, nor when [State.oldCopies] is null: that
     * replaces every copy listed when it runs, this one with them.
     */
    fun addOldCopy(id: String) {
        _state.update { s ->
            val listed = s.oldCopies
            if (s.open && listed != null && id !in listed) s.copy(oldCopies = listed + id) else s
        }
    }

    fun close() {
        _state.value = State()
    }

    /** Starts the replacement; false (nothing done) while one is running or the dialog is closed. */
    fun replace(): Boolean {
        var started: State? = null
        _state.update { s ->
            if (!s.open || s.busy) {
                started = null
                s
            } else {
                s.copy(requestedAt = now(), answered = false, answerError = null, answerRequest = null, busy = true).also { started = it }
            }
        }
        val asked = started ?: return false
        scope.launch {
            val r = try {
                replaceCopies(asked.oldCopies)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AutoBackupResult("", null, AUTO_BACKUP_FAILED) // replace() reports its own failures; never closes the app.
            }
            // Only into the dialog that asked: closed (or opened again for another change) meanwhile, it is not reopened.
            _state.update { s -> if (s.open && s.requestedAt == asked.requestedAt && s.busy) s.copy(answered = true, answerError = r.error, answerRequest = r.request, busy = false) else s }
        }
        return true
    }
}
