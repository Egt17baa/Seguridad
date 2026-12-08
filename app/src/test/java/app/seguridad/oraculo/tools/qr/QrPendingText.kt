// Oráculo (3.0, M-11): copia de v2.1.2:app/src/main/java/app/seguridad/tools/qr/QrPendingText.kt (scripts/nucleo/copiar-oraculo.sh). No se edita.
package app.seguridad.oraculo.tools.qr

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The QR text a screen took from [QrHandoff] for [target], held for the life of that screen's flow (CR-4): it lives in
 * the screen's ViewModel, so a rotation before saving still has it, and never in saved state (a Bundle can go to disk,
 * and a 2FA key must not outlive the process). Taken from the handoff at once, so nothing is left there for another
 * screen. It goes:
 * - when the vault locks after having been open in this flow ([vaultStateIs]), as the app empties [QrHandoff] when the
 *   vault is not open; waiting at the locked gate before the first unlock keeps it, as the handoff did;
 * - on [clear]: saving, going back, leaving the screen without a configuration change, or the ViewModel being cleared.
 * - when the app is left (2.0, task 9, ronda 1, I-1: [QrHandoff.appLeft], with the rule of the lock on leaving, so not
 *   for a picker or the scanner the app opened): then [left] is true and the screen goes back to the inspector.
 * Once the vault is open it is handed over, once, to the entry form's own ViewModel (EntryEditSession.takeHandOver),
 * which keeps it from there (a rotation included), and cleared here. Once gone it never comes back.
 */
class QrPendingText(target: QrTarget) {
    @Volatile var text: String? = QrHandoff.take(target)
        private set

    private val _left = MutableStateFlow(false)

    /**
     * The text went because the app was left while it waited: the flow ends, back to the inspector. A state the screen
     * collects (ronda 2, n-1), so it goes back as soon as the app is on screen again, not at the next unlock.
     */
    val leftState: StateFlow<Boolean> = _left.asStateFlow()

    val left: Boolean get() = _left.value

    init {
        if (text != null) QrHandoff.hold(this)
    }

    /** [QrHandoff.appLeft]: only a text still waiting is marked; one already handed over or cleared is not here. */
    internal fun leftApp() {
        if (text != null) {
            text = null
            _left.value = true
        }
    }

    /** The vault has been open at some point of this flow: a lock from here on ends it. */
    @Volatile var wasOpen: Boolean = false
        private set

    fun vaultStateIs(unlocked: Boolean) {
        if (unlocked) {
            wasOpen = true
        } else if (wasOpen) {
            clear()
        }
    }

    fun clear() {
        text = null
        QrHandoff.release(this)
    }
}
