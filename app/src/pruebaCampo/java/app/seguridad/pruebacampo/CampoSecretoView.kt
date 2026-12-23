// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextPaint
import android.util.TypedValue
import android.view.ActionMode
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import app.seguridad.ui.theme.isCopyOrCutKey

/** The colours of the theme, as Android's. */
data class ColoresDelCampo(val texto: Int, val nombre: Int, val borde: Int, val foco: Int)

/**
 * The password field of the prototype (3.0, part 0 bis): one line, hidden, with the cursor always at the end. Its text is in
 * the Rust core ([campo]): hidden, it is not even read to paint it, and shown, it passes through arrays that are wiped.
 *
 * It asks the keyboard for what a password field must (B2), does not let itself be copied or cut (B4), and tells
 * accessibility only dots and counts (§4). It saves no state: whoever holds [campo] keeps it through a rotation and closes it.
 */
class CampoSecretoView(context: Context) : View(context) {
    private var campo: CampoSecreto? = null
    private var menu: ActionMode? = null
    private var acento = 0
    private var pulsacionLarga = false

    var nombre: CharSequence = ""
        set(valor) {
            field = valor
            invalidate()
        }
    var numerico = false
    var siguiente = false

    /** «Ver». TalkBack still gets dots (DO-2 is not decided). */
    var ver = false
        set(valor) {
            field = valor
            invalidate()
        }
    var colores = ColoresDelCampo(0, 0, 0, 0)
        set(valor) {
            field = valor
            invalidate()
        }

    /** Moves the focus: true to the next one. Without it, Tab goes the way of any other key. */
    var alMover: ((Boolean) -> Unit)? = null
    var alEnfocar: ((Boolean) -> Unit)? = null

    private val teclado get() = context.getSystemService(InputMethodManager::class.java)

    private val pincelTexto = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sp(16f) }
    private val pincelNombre = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sp(12f) }
    private val pincelBorde = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val margen = dp(16f)
    private val hueco = dp(8f)

    init {
        contadores.suma(Contador.VISTAS)
        isFocusable = true
        isFocusableInTouchMode = true
        isClickable = true
        isLongClickable = true
        isSaveEnabled = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) importantForContentCapture = IMPORTANT_FOR_CONTENT_CAPTURE_NO
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) isAutoHandwritingEnabled = false
    }

    private fun dp(n: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, n, resources.displayMetrics)

    private fun sp(n: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, n, resources.displayMetrics)

    private val alCambiar: (Cambio) -> Unit = ::cambiado

    /** Shows [nuevo] from now on, and stops hearing the one before. */
    fun poner(nuevo: CampoSecreto) {
        if (campo === nuevo) return
        quitar()
        campo = nuevo
        nuevo.alCambiar = alCambiar
        if (isFocused) {
            pideOtraConexion()
        }
        invalidate()
    }

    /** The view goes away: the late orders of its keyboard are ignored, and the text stays where it was. */
    fun quitar() {
        contadores.suma(Contador.QUITADAS)
        turno.retiraTodos()
        menu?.finish()
        campo?.deja(alCambiar)
        campo = null
    }

    /** What the screen paints and what accessibility is told are the same count (R19-1). */
    private fun circulos() = campo?.logica?.circulos() ?: 0

    private fun puntos(n: Int): CharSequence = "•".repeat(n)

    /** The keyboard counts in UTF-16 units. */
    private val lote = LoteDeCambios { c ->
        teclado.updateSelection(this, c.despues, c.despues, c.composicionDesde, if (c.composicionDesde >= 0) c.despues else -1)
    }

    /** A connection that begins to write does it without the composition or the batch that the one before left open (H-1). */
    private val turno = TurnoDelTeclado(lote) { campo?.logica?.terminar() }

    private fun cambiado(c: Cambio) {
        invalidate()
        lote.cambia(c)
        cuenta(c)
    }

    /** Accessibility counts in code points, and hears each change at once, also inside a batch. */
    private fun cuenta(c: Cambio) {
        val p = c.puntos
        if (p.anadidos == 0 && p.borrados == 0) return
        if (!context.getSystemService(AccessibilityManager::class.java).isEnabled) return
        @Suppress("DEPRECATION") // The constructor is Android 11's.
        val evento = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED)
        evento.isPassword = true
        evento.fromIndex = p.desde
        evento.addedCount = p.anadidos
        evento.removedCount = p.borrados
        evento.beforeText = puntos(p.antes)
        evento.text.add(puntos(p.despues))
        sendAccessibilityEventUnchecked(evento)
    }

    // The keyboard.

    override fun onCheckIsTextEditor(): Boolean = true

    /** Changes nothing: Android may throw this one away and go on with the one it had ([TurnoDelTeclado]). */
    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val logica = campo?.logica ?: return null
        val n = logica.largo() ?: return null
        outAttrs.inputType = if (numerico) {
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        } else {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        // Compose's NoLearningInput does not see a View: the field asks for it itself (A7).
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_FULLSCREEN or
            if (siguiente) EditorInfo.IME_ACTION_NEXT else EditorInfo.IME_ACTION_DONE
        outAttrs.initialSelStart = n
        outAttrs.initialSelEnd = n
        return ConexionDelCampo(this, logica, lote, turno, ::pegar, ::accionar)
    }

    private fun accionar(accion: Int) {
        when (accion) {
            EditorInfo.IME_ACTION_NEXT -> alMover?.invoke(true)
            EditorInfo.IME_ACTION_PREVIOUS -> alMover?.invoke(false)
            else -> if (siguiente) alMover?.invoke(true) else teclado.hideSoftInputFromWindow(windowToken, 0)
        }
    }

    private fun insertar(texto: CharSequence?): Boolean {
        val logica = campo?.logica ?: return false
        return logica.insertar(unidadesDe(texto ?: return false) ?: return false)
    }

    /** What the clipboard has as text, whole and as it is: a line break at the end stays (DD-6). */
    private fun pegar(): Boolean =
        insertar(context.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text)

    private fun vaciar() {
        campo?.logica?.let { vaciaSinTeclado(turno, it) }
        // The keyboard did not ask for this: it starts again, with nothing of what it was composing.
        pideOtraConexion()
    }

    // The keys: of a physical keyboard, of adb and of the keyboards that send them.

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (isCopyOrCutKey(keyCode, event.isCtrlPressed, event.isShiftPressed)) return true
        val logica = campo?.logica ?: return super.onKeyDown(keyCode, event)
        val pega = keyCode == KeyEvent.KEYCODE_PASTE || (keyCode == KeyEvent.KEYCODE_V && event.isCtrlPressed) ||
            (keyCode == KeyEvent.KEYCODE_INSERT && event.isShiftPressed)
        if (pega) {
            pegar()
            return true
        }
        when (keyCode) {
            KeyEvent.KEYCODE_DEL -> {
                acento = 0
                logica.retroceso()
                return true
            }
            // Nothing is after the cursor, which can only be at the end. An arrow that is not taken moves the focus, and what is
            // typed next would go to another field, perhaps in sight (H-3 of the review of task 0b.5).
            KeyEvent.KEYCODE_FORWARD_DEL -> return true
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.KEYCODE_MOVE_END -> return true
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (logica.lineaNueva()) accionar(if (siguiente) EditorInfo.IME_ACTION_NEXT else EditorInfo.IME_ACTION_DONE)
                return true
            }
            KeyEvent.KEYCODE_TAB -> {
                val mover = alMover ?: return super.onKeyDown(keyCode, event)
                mover(!event.isShiftPressed)
                return true
            }
        }
        // A shortcut is not a letter.
        if (event.isCtrlPressed || event.isMetaPressed) return super.onKeyDown(keyCode, event)
        val leido = event.unicodeChar
        if (leido and KeyCharacterMap.COMBINING_ACCENT != 0) {
            acento = leido and KeyCharacterMap.COMBINING_ACCENT_MASK
            return true
        }
        if (leido == 0 || Character.isISOControl(leido)) return super.onKeyDown(keyCode, event)
        val compuesto = if (acento != 0) KeyCharacterMap.getDeadChar(acento, leido) else 0
        acento = 0
        logica.insertar(Character.toChars(if (compuesto != 0) compuesto else leido))
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        isCopyOrCutKey(keyCode, event.isCtrlPressed, event.isShiftPressed) || super.onKeyUp(keyCode, event)

    // Touch, focus and the menu.

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            pulsacionLarga = false
            contadores.suma(Contador.TOQUES_EN_LA_VISTA)
        }
        val dentro = event.x >= 0 && event.y >= 0 && event.x < width && event.y < height
        val sinFoco = !isFocused
        val suyo = super.onTouchEvent(event)
        // The base class does not take as a click the touch that gives the focus, and that one has to bring the keyboard too.
        if (event.actionMasked == MotionEvent.ACTION_UP && dentro && sinFoco && !pulsacionLarga) performClick()
        return suyo
    }

    override fun performClick(): Boolean {
        super.performClick()
        requestFocus()
        // It had the focus already, and Android had closed its connection: onFocusChanged does not run, and nobody would ask for another.
        if (isFocused && turno.seQuedoSin) pideOtraConexion()
        teclado.showSoftInput(this, 0)
        return true
    }

    private fun pideOtraConexion() {
        contadores.suma(Contador.REINICIOS)
        teclado.restartInput(this)
    }

    override fun performLongClick(): Boolean {
        pulsacionLarga = true
        requestFocus()
        menu?.finish()
        menu = startActionMode(MenuDelCampo(), ActionMode.TYPE_FLOATING)
        return true
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        acento = 0
        // If no other view took the focus, Android still serves this one and does not ask for another connection.
        if (gainFocus && turno.seQuedoSin) pideOtraConexion()
        if (gainFocus) contadores.suma(Contador.GANANCIAS) else trasPerderElFoco()
        if (!gainFocus) {
            menu?.finish()
            turno.retiraTodos()
            campo?.logica?.terminar()
        }
        invalidate()
        alEnfocar?.invoke(gainFocus)
    }

    /**
     * R37-2: why the focus was lost. Android tells the one that loses it before another one has it, so who has it is looked at
     * once it has finished; if this same view has it again by then, it is counted as nobody's.
     *
     * B11 (R39-3): if nobody has it and the window does, the keyboard goes. Android would leave it there, still serving this view, and
     * what is typed would be lost in silence. The field never takes the focus back by itself: that is for a tap.
     *
     * Two losses are left out, and nothing is said of them here: with the window without the focus, where Android asks for a new
     * connection when it comes back (read in its code, not measured), and when a view that is not an editor takes the focus, as
     * Compose's own: it counts as another view and the keyboard stays, writing to nobody.
     */
    private fun trasPerderElFoco() {
        rastro.apunta()
        if (!hasWindowFocus()) return contadores.suma(Contador.PIERDE_SIN_VENTANA)
        val raiz = rootView
        Handler(Looper.getMainLooper()).post {
            val quien = raiz.findFocus()
            contadores.suma(if (quien == null || quien === this) Contador.PIERDE_POR_NADIE else Contador.PIERDE_POR_OTRA)
            if (quien == null && hasWindowFocus()) teclado.hideSoftInputFromWindow(windowToken, 0)
        }
    }

    /** «Pegar» and «Vaciar», and nothing else: Android adds nothing of its own to a menu that is not of a TextView. */
    private inner class MenuDelCampo : ActionMode.Callback2() {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            menu.add(Menu.NONE, android.R.id.paste, 0, PEGAR)
            menu.add(Menu.NONE, Menu.NONE, 1, VACIAR)
            return true
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            if (item.itemId == android.R.id.paste) pegar() else vaciar()
            mode.finish()
            return true
        }

        override fun onDestroyActionMode(mode: ActionMode) {
            if (menu === mode) menu = null
        }

        override fun onGetContentRect(mode: ActionMode, view: View, outRect: Rect) = outRect.set(0, 0, width, height)
    }

    /** It only counts (R39-4): with no width or no height, Android takes the focus away. */
    override fun onSizeChanged(ancho: Int, alto: Int, antesAncho: Int, antesAlto: Int) {
        super.onSizeChanged(ancho, alto, antesAncho, antesAlto)
        if ((ancho == 0 || alto == 0) && antesAncho > 0 && antesAlto > 0) contadores.suma(Contador.VISTA_SIN_TAMANO)
    }

    // The painting.

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val alto = maxOf(dp(56f), hueco * 2 + pincelNombre.fontSpacing + pincelTexto.fontSpacing)
        setMeasuredDimension(
            getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize(kotlin.math.ceil(alto).toInt(), heightMeasureSpec),
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val grueso = dp(if (isFocused) 2f else 1f)
        pincelBorde.strokeWidth = grueso
        pincelBorde.color = if (isFocused) colores.foco else colores.borde
        canvas.drawRoundRect(grueso / 2, grueso / 2, width - grueso / 2, height - grueso / 2, dp(4f), dp(4f), pincelBorde)
        pincelNombre.color = if (isFocused) colores.foco else colores.nombre
        canvas.drawText(nombre, 0, nombre.length, margen, hueco - pincelNombre.ascent(), pincelNombre)
        pincelTexto.color = colores.texto
        val base = hueco + pincelNombre.fontSpacing - pincelTexto.ascent()
        val guardado = canvas.save()
        canvas.clipRect(margen, 0f, width - margen, height.toFloat())
        val logica = campo?.logica
        val fin = when {
            logica == null -> margen
            else -> (if (ver) logica.conTexto { pintarVisto(canvas, it, base) } else pintarOculto(canvas, logica.circulos() ?: 0, base)) ?: margen
        }
        canvas.restoreToCount(guardado)
        if (isFocused) canvas.drawRect(fin, base + pincelTexto.ascent(), fin + dp(2f), base + pincelTexto.descent(), pincelTexto)
    }

    private val sitio get() = width - margen * 2 - dp(2f)

    /** One circle for each code point, which is what a Backspace takes away; the last ones that fit. Returns where they end. */
    private fun pintarOculto(canvas: Canvas, circulos: Int, base: Float): Float {
        val radio = pincelTexto.textSize / 4
        val paso = radio * 3
        val caben = minOf(circulos, kotlin.math.ceil(sitio / paso).toInt())
        val x = margen + minOf(0f, sitio - caben * paso)
        for (i in 0 until caben) canvas.drawCircle(x + paso * i + paso / 2, base + pincelTexto.ascent() / 3, radio, pincelTexto)
        return x + caben * paso
    }

    /**
     * «Ver»: the last graphemes of [texto] that fit, each one measured and painted from an array of its own. Android copies whole
     * the array it is given, to native memory that nobody can wipe, and keeps what it has measured: this way it only gets loose
     * letters. They are not nothing: until the next painting, the window's list of drawings has them in their places.
     */
    private fun pintarVisto(canvas: Canvas, texto: CharArray, base: Float): Float {
        val finales = grafemas(texto)
        var ancho = 0f
        var primero = finales.size
        while (primero > 0 && ancho < sitio) {
            primero--
            ancho += conGrafema(texto, finales, primero, ::ancho)
        }
        var x = margen + minOf(0f, sitio - ancho)
        for (i in primero until finales.size) {
            x += conGrafema(texto, finales, i) { trozo ->
                canvas.drawText(trozo, 0, trozo.size, x, base, pincelTexto)
                ancho(trozo)
            }
        }
        return x
    }

    private fun ancho(trozo: CharArray): Float = pincelTexto.measureText(trozo, 0, trozo.size)

    private inline fun conGrafema(texto: CharArray, finales: IntArray, i: Int, f: (CharArray) -> Float): Float {
        val trozo = texto.copyOfRange(if (i == 0) 0 else finales[i - 1], finales[i])
        try {
            return f(trozo)
        } finally {
            trozo.fill('\u0000')
        }
    }

    // Accessibility (§4): the name, dots and counts. Never the text, nor Copy or Cut.

    override fun getAccessibilityClassName(): CharSequence = "android.widget.EditText"

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        val n = circulos()
        info.isPassword = true
        info.isEditable = true
        info.hintText = nombre
        info.text = puntos(n)
        info.setTextSelection(n, n)
        info.inputType = if (numerico) {
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        } else {
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_PASTE)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_TEXT)
    }

    override fun onInitializeAccessibilityEvent(event: AccessibilityEvent) {
        super.onInitializeAccessibilityEvent(event)
        event.isPassword = true
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean = when (action) {
        AccessibilityNodeInfo.ACTION_PASTE -> pegar()
        AccessibilityNodeInfo.ACTION_SET_TEXT -> ponerTexto(arguments?.getCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE))
        else -> super.performAccessibilityAction(action, arguments)
    }

    /** All or nothing: a text that does not fit does not empty the field either. */
    private fun ponerTexto(texto: CharSequence?): Boolean {
        val unidades = unidadesDe(texto ?: "") ?: return false
        vaciar()
        return campo?.logica?.confirmar(unidades) ?: false.also { unidades.fill('\u0000') }
    }
}

internal const val PEGAR = "Pegar"
internal const val VACIAR = "Vaciar"
