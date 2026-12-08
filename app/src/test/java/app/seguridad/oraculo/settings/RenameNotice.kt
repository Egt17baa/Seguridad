// Oráculo (3.0, M-11): copia de v2.1.2:app/src/main/java/app/seguridad/settings/RenameNotice.kt (scripts/nucleo/copiar-oraculo.sh). No se edita.
package app.seguridad.oraculo.settings

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The one notice that the app used to be called «Seguridad» (owner's decision, 31-10-2026): only for those who updated
 * from an earlier version ([SettingsStore.decideRenameNotice]). [visible] keeps the dialog up (this lives in AppContainer,
 * so a rotation keeps it) until [closed]. Marked as shown on disk only at «Entendido» ([closed]; controller decision, m5
 * and C2 of the CR re-review): if the process dies before, the next start shows it again (better seen twice than
 * never). That write runs in [scope] (the app's), not cancellable, so the screen going away cannot cut it. In this run it
 * is never shown again once taken, even if the mark could not be saved.
 */
class RenameNotice(settings: SettingsStore, scope: CoroutineScope) :
    OnceNotice(settings, scope, pending = { it.renameNoticePending }, shown = { it.copy(renameNoticePending = false) })

/**
 * 2.0, task 5 bis (R-C8 of the Abogado Digital): the one line, for those who updated, that says how to go back to a look
 * without transparencies ([Settings.appearanceNoticePending]). It works as [RenameNotice].
 */
class AppearanceNotice(settings: SettingsStore, scope: CoroutineScope) :
    OnceNotice(settings, scope, pending = { it.appearanceNoticePending }, shown = { it.copy(appearanceNoticePending = false) })

/** A notice shown once, as [RenameNotice] describes: [pending] says whether it is due, [shown] marks it as seen. */
open class OnceNotice(
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
    private val pending: (Settings) -> Boolean?,
    private val shown: (Settings) -> Settings,
) {
    private val _visible = MutableStateFlow(false)
    val visible: StateFlow<Boolean> = _visible.asStateFlow()

    @Volatile private var taken = false

    /** Shows it if it is due and was not shown yet in this run; true when it was shown now. Writes nothing. */
    fun showIfDue(): Boolean {
        if (taken || pending(settings.settings.value) != true) return false
        taken = true
        _visible.value = true
        return true
    }

    /** «Entendido»: the dialog goes, and the notice is marked as shown on disk. */
    fun closed() {
        _visible.value = false
        scope.launch {
            withContext(NonCancellable) {
                try {
                    settings.update(shown)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // A full disk: not shown again in this run ([taken]); the next start may show it once more.
                }
            }
        }
    }
}
