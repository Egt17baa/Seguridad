// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.CompletionInfo
import android.view.inputmethod.CorrectionInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputContentInfo
import android.view.inputmethod.SurroundingText
import android.view.inputmethod.TextAttribute
import androidx.annotation.RequiresApi

/**
 * The units of a text that comes from outside (a keyboard, the clipboard, TalkBack), in an array that whoever takes it wipes.
 * Null if it is longer than any field ([TOPE], looked at before reserving anything) or if there is no memory. The text itself
 * is of whoever sent it and cannot be wiped (J-3, J-4).
 */
internal fun unidadesDe(texto: CharSequence): CharArray? {
    val n = texto.length
    if (n > TOPE) return null
    return try {
        CharArray(n).also { TextUtils.getChars(texto, 0, n, it, 0) }
    } catch (_: OutOfMemoryError) {
        null
    }
}

/**
 * What the keyboard gets of the password field: it writes, but it reads nothing back (B3) nor copies (B4). It keeps no text of
 * its own: [getEditable] is null, so nothing of the base class does either. Closed, without its turn ([TurnoDelTeclado]) or with
 * the field released, every order is ignored (focus 1 of the plan's review).
 */
internal class ConexionDelCampo(
    vista: View,
    private val logica: LogicaDelCampo,
    private val lote: LoteDeCambios,
    private val turno: TurnoDelTeclado,
    private val pegar: () -> Boolean,
    private val alAccionar: (Int) -> Unit,
) : BaseInputConnection(vista, false) {
    private val pase = turno.pide()

    override fun getEditable(): Editable? = null

    /**
     * Nothing, never the text; and null if this one can no longer write (R37-2). Android answers a keyboard that it has written, done or
     * not, so this is the only way for it to know that what it writes gets nowhere.
     */
    private fun nada(): CharSequence? = if (turno.vale(pase)) "" else null

    override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? = nada()

    override fun getTextAfterCursor(n: Int, flags: Int): CharSequence? = nada()

    override fun getSelectedText(flags: Int): CharSequence? = null

    override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? = null

    @RequiresApi(Build.VERSION_CODES.S)
    override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText? = null

    override fun getCursorCapsMode(reqModes: Int): Int = 0

    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean =
        turno.usa(pase) && unidadesDe(text ?: "")?.let(logica::confirmar) ?: false

    override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean =
        turno.usa(pase) && unidadesDe(text ?: "")?.let(logica::componer) ?: false

    override fun finishComposingText(): Boolean = turno.manda(pase) && logica.terminar()

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean =
        turno.usa(pase) && logica.borrarAlrededor(beforeLength, afterLength, enPuntos = false)

    override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean =
        turno.usa(pase) && logica.borrarAlrededor(beforeLength, afterLength, enPuntos = true)

    override fun beginBatchEdit(): Boolean {
        if (!turno.usa(pase)) return false
        lote.abre()
        return true
    }

    override fun endBatchEdit(): Boolean = turno.manda(pase) && lote.cierra()

    /** The base class sends the key to the window, so a late one would be typed in whatever field has the focus by then. */
    override fun sendKeyEvent(event: KeyEvent?): Boolean = turno.usa(pase) && super.sendKeyEvent(event)

    override fun setSelection(start: Int, end: Int): Boolean = turno.usa(pase) && logica.seleccionar(start, end)

    override fun performEditorAction(actionCode: Int): Boolean {
        if (!turno.usa(pase) || !logica.lineaNueva()) return false
        alAccionar(actionCode)
        return true
    }

    override fun performContextMenuAction(id: Int): Boolean =
        (id == android.R.id.paste || id == android.R.id.pasteAsPlainText) && turno.usa(pase) && pegar()

    override fun commitCompletion(text: CompletionInfo?): Boolean = false

    override fun commitCorrection(correctionInfo: CorrectionInfo?): Boolean = false

    override fun commitContent(inputContentInfo: InputContentInfo, flags: Int, opts: Bundle?): Boolean = false

    override fun setComposingRegion(start: Int, end: Int): Boolean = false

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun replaceText(start: Int, end: Int, text: CharSequence, newCursorPosition: Int, textAttribute: TextAttribute?): Boolean = false

    override fun closeConnection() {
        // The base class ends the composition through finishComposingText, so it goes first.
        super.closeConnection()
        turno.cierra(pase)
    }
}
