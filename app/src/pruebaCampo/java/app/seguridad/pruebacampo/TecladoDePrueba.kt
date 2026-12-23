// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.widget.TextView
import androidx.core.content.ContextCompat
import app.seguridad.R

/**
 * 3.0, part 0 bis (task 0b.6): the keyboard of the test variant pruebaCampo, which is never published. For Android it is a real
 * one; it writes what the scripts of the emulator order with `am broadcast` and answers only counts and fixed words, never what
 * was typed. It runs in its own process: the reads of a keyboard wait for the main thread of the app.
 *
 * The receiver asks for android.permission.DUMP, which `adb shell` has and no other app can have.
 */
class TecladoDePrueba : InputMethodService() {
    /** How many times Android has given it a field: the script waits for the next one after touching another field. */
    private var arranques = 0

    /** H-8 of the review of task 0b.5: a connection kept to use it late, when the focus is already in another field. */
    private var guardada: InputConnection? = null

    /** How many times Android has told it that the text or the cursor changed, since it was last asked. */
    private var avisos = 0

    private val ordenes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            resultCode = android.app.Activity.RESULT_OK
            resultData = responde(intent.getStringExtra("orden").orEmpty(), unidadesDeHex(intent.getStringExtra("u").orEmpty()), intent.getIntExtra("n", 1), intent.getIntExtra("m", 0))
        }
    }

    override fun onCreate() {
        super.onCreate()
        ContextCompat.registerReceiver(this, ordenes, IntentFilter(ORDEN_AL_TECLADO), PERMISO_DE_ADB, null, ContextCompat.RECEIVER_EXPORTED)
    }

    override fun onDestroy() {
        unregisterReceiver(ordenes)
        super.onDestroy()
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        arranques++
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        avisos++
    }

    /** As tall as a keyboard and always on the screen, for the test of the field that must not be covered (0b.8). */
    override fun onCreateInputView(): View = TextView(this).apply {
        setText(R.string.teclado_de_prueba)
        gravity = Gravity.CENTER
        minHeight = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 200f, resources.displayMetrics).toInt()
    }

    override fun onEvaluateInputViewShown(): Boolean {
        super.onEvaluateInputViewShown()
        return true
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    private fun responde(orden: String, u: String?, n: Int, m: Int): String = when {
        u == null -> "hexadecimal no válido"
        orden == "editor" -> "$arranques ${editor()}"
        orden == "lee" -> lee(u)
        orden == "avisos" -> "$avisos".also { avisos = 0 }
        orden == "guarda" -> conexion()?.let {
            guardada = it
            HECHO_POR_EL_TECLADO
        } ?: SIN_CAMPO
        // Whether Android lets it through, only the text of the fields tells.
        orden == "vieja" -> guardada?.let { if (tecla(n, m, it)) HECHO_POR_EL_TECLADO else "rechazado" } ?: SIN_CAMPO
        // B6: what is pasted goes to the clipboard from this process, and the app has it only because the field reads it.
        orden == "pon" -> {
            ponEnElPortapapeles(this, u)
            HECHO_POR_EL_TECLADO
        }
        else -> escribe(orden, u, n, conexion(), m)
    }

    /** Only the fields of this app: with another one on the screen, nothing is written nor read. */
    private fun suyo(): EditorInfo? = currentInputEditorInfo?.takeIf { it.packageName == packageName && it.inputType != 0 }

    private fun conexion(): InputConnection? = if (suyo() == null) null else currentInputConnection

    /** «inputType imeOptions length of the initial text» (- before Android 11, which has no way to give it), or «-» with no field. */
    private fun editor(): String {
        val e = suyo() ?: return "-"
        val inicial = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            listOf(e.getInitialTextBeforeCursor(TOPE, 0), e.getInitialSelectedText(0), e.getInitialTextAfterCursor(TOPE, 0)).sumOf { it?.length ?: 0 }.toString()
        } else {
            "-"
        }
        return "0x%x 0x%x %s".format(java.util.Locale.ROOT, e.inputType, e.imeOptions, inicial)
    }

    private fun lee(u: String): String {
        val ic = conexion() ?: return SIN_CAMPO
        val cinco = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val pedido = ExtractedTextRequest().apply { hintMaxChars = TOPE }
        return lineaDeLecturas(
            listOf(
                ic.getTextBeforeCursor(TOPE, 0),
                ic.getTextAfterCursor(TOPE, 0),
                ic.getSelectedText(0),
                ic.getExtractedText(pedido, 0)?.text,
                if (cinco) ic.getSurroundingText(TOPE, TOPE, 0)?.text else null,
            ),
            u,
            cinco,
        )
    }
}
