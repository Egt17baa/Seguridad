// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.os.Bundle
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import app.seguridad.SeguridadApp
import app.seguridad.android.FilterObscuredTouches
import app.seguridad.android.secureWindow
import app.seguridad.ui.NoLearningInput
import app.seguridad.ui.theme.PasswordField
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.util.Locale

/**
 * 3.0, part 0 bis (task 0b.5): the only screen of the test variant pruebaCampo, which is never published. The field of ours, and
 * the ones of today as controls: the app's own [PasswordField] and a copy of «Buscar». The scripts of the emulator use its
 * buttons and read only its last line, which starts with «Resultado: » and never has what was typed. Nothing real goes in it.
 */
class PruebaCampoActivity : ComponentActivity() {
    private val campos: CamposViewModel by viewModels()

    /** H-8, on this side of Android: a connection of our field that is used again when it is no longer the one in use. */
    private var guardada: InputConnection? = null

    /** What the scripts ask for dozens of times: what some of the buttons do, and a few things only for them, without reading the screen. */
    private val ordenes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val propios = if ((application as SeguridadApp).nucleoListo) campos.propios else null
            resultCode = RESULT_OK
            resultData = if (propios == null) SIN_CAMPOS else responde(propios, intent.getStringExtra("orden"), intent.getStringExtra("u"), intent.getIntExtra("n", 0))
        }
    }

    private fun responde(propios: List<CampoSecreto>, orden: String?, u: String?, n: Int): String = when (orden) {
        "resumen" -> resumenes(campos, propios)
        "vacia" -> vaciaTodo(propios)
        "pon" -> unidadesDeHex(u ?: "")?.let { pon(it.ifEmpty { PRUEBA }) } ?: "hexadecimal no válido"
        "portapapeles" -> portapapeles()
        "ver", "oculta" -> {
            campos.ver = orden == "ver"
            HECHO
        }
        // What is counted of the focus and of the keyboard's connections since the process began (R37-2).
        "contadores" -> contadores.leer()
        // Who took the focus away the last time, and how tall is what the keyboard leaves: content, window and keyboard (R37-4).
        "rastro" -> rastro.leer()
        "altos" -> altos()
        // How a field of ours is, with the focus or without it, by its number of «foco» (R39-4).
        "vista" -> vista(n)
        // Whether the keyboard is in sight over the window of that field: 1 or 0 (B11).
        "asoma" -> asoma(n)
        "cuentas" -> propios[0].logica.cuentas().joinToString(" ")
        // As Android itself does it: the focused field gets a new connection while the keyboard is writing.
        "reinicia" -> currentFocus?.let {
            getSystemService(InputMethodManager::class.java).restartInput(it)
            HECHO
        } ?: SIN_CAMPO
        "guarda" -> (currentFocus as? CampoSecretoView)?.onCreateInputConnection(EditorInfo())?.let {
            guardada = it
            HECHO
        } ?: SIN_CAMPO
        // What it returns says nothing (the base class always returns false): the text of the fields does.
        "vieja" -> guardada?.let {
            tecla(n, 0, it)
            HECHO
        } ?: SIN_CAMPO
        // Task 0b.8.
        "dialogo" -> {
            campos.dialogo = true
            HECHO
        }
        "cierra" -> if (campos.dialogo) {
            campos.dialogo = false
            HECHO
        } else {
            NO_ESTABA
        }
        "ventana" -> if (hasWindowFocus()) "con foco" else "sin foco"
        "quita" -> {
            currentFocus?.clearFocus()
            if (currentFocus is CampoSecretoView) "sigue" else HECHO
        }
        "nodo" -> (currentFocus as? CampoSecretoView)?.let(::nodo) ?: SIN_CAMPO
        // Which field of ours has the focus, by its place among them: the node does not say whose it is.
        "foco" -> (currentFocus as? CampoSecretoView)?.let { "${NUESTROS.indexOf(it.nombre) + 1}" } ?: SIN_CAMPO
        "orientacion" -> "${resources.configuration.orientation}"
        "accesibilidad" -> if (getSystemService(AccessibilityManager::class.java).isEnabled) "encendida" else "apagada"
        "mide" -> {
            mide(propios)
            HECHO
        }
        "medida" -> campos.medida
        "suelta" -> {
            suelta()
            HECHO
        }
        // Task 0b.9.
        "basura" -> {
            basura()
            HECHO
        }
        "acaba" -> {
            finish()
            HECHO
        }
        else -> "orden desconocida"
    }

    private fun altos(): String {
        val raiz = window.decorView
        val teclado = ViewCompat.getRootWindowInsets(raiz)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0
        return "${contenido()?.height ?: 0} ${raiz.height} $teclado"
    }

    /** The views of our fields that are on the screen, by their name. */
    private val vistas = HashMap<String, CampoSecretoView>()

    /**
     * Its width and its height, how many of it and what is over it wait to be laid out, whether it has the focus, how much of its height is in
     * sight, and the number with which Android names it in its dumps: whom the keyboard serves is read there.
     */
    private fun vista(n: Int): String {
        val v = vistas[NUESTROS.getOrNull(n - 1)]?.takeIf { it.isAttachedToWindow } ?: return SIN_CAMPO
        val pendientes = generateSequence<View>(v) { it.parent as? View }.count { it.isLayoutRequested }
        val aLaVista = Rect().let { if (v.getGlobalVisibleRect(it)) it.height() else 0 }
        return "${v.width} ${v.height} $pendientes ${if (v.isFocused) 1 else 0} $aLaVista 0x%x".format(Locale.ROOT, System.identityHashCode(v))
    }

    private fun asoma(n: Int): String {
        val v = vistas[NUESTROS.getOrNull(n - 1)]?.takeIf { it.isAttachedToWindow } ?: return SIN_CAMPO
        return if (ViewCompat.getRootWindowInsets(v)?.isVisible(WindowInsetsCompat.Type.ime()) == true) "1" else "0"
    }

    /** What the screen is painted in: without the edges, Android makes it as small as the keyboard leaves it. */
    private fun contenido(): View? = findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0)

    /** R37-4: it only looks at each tap that Android gives this window, before anybody has it. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            contadores.suma(Contador.TOQUES)
            if (ev.flags and (MotionEvent.FLAG_WINDOW_IS_OBSCURED or MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED) != 0) contadores.suma(Contador.TAPADOS)
        }
        return super.dispatchTouchEvent(ev)
    }

    private var deHoyEnfocado = false

    private fun cuentaDeHoy(estado: FocusState) {
        if (estado.hasFocus == deHoyEnfocado) return
        deHoyEnfocado = estado.hasFocus
        contadores.suma(if (deHoyEnfocado) Contador.GANANCIAS_DE_HOY else Contador.PERDIDAS_DE_HOY)
        if (!deHoyEnfocado) rastro.apunta()
    }

    /** What accessibility is given of [campo], which `uiautomator` does not say whole: it leaves the actions out. Never its text. */
    private fun nodo(campo: CampoSecretoView): String {
        val n = campo.createAccessibilityNodeInfo()
        val acciones = n.actionList.map { it.id }
        val texto = n.text ?: ""
        return listOfNotNull(
            "clave".takeIf { n.isPassword },
            "editable".takeIf { n.isEditable },
            "enfocable".takeIf { n.isFocusable },
            // The one that the screen gave it, and not just any: on Android 13 nothing else says it (campo-pantalla.sh).
            "nombre".takeIf { n.hintText != null && vistas[n.hintText.toString()] === campo },
            "pegar".takeIf { AccessibilityNodeInfo.ACTION_PASTE in acciones },
            "poner".takeIf { AccessibilityNodeInfo.ACTION_SET_TEXT in acciones },
            "copiar".takeIf { AccessibilityNodeInfo.ACTION_COPY in acciones },
            "cortar".takeIf { AccessibilityNodeInfo.ACTION_CUT in acciones },
            if (texto.all { it == '•' }) "${texto.length}" else "otro texto",
        ).joinToString(" ")
    }

    /** The views and their connections stay: the late orders of the keyboard are the test (B10). */
    private fun suelta() {
        campos.soltar()
        campos.resultado = HECHO
    }

    private fun mide(propios: List<CampoSecreto>) {
        campos.resultado = MIDIENDO
        campos.medida = MIDIENDO
        lifecycleScope.launch {
            val tiempos = medirEnTandas(propios[0].logica, TANDAS, VECES) { delay(50) }
            campos.medida = tiempos?.let(::enMicros) ?: NO_SE_PUEDE
            campos.resultado = tiempos?.let { "p50 ${ms(percentil(it, 50))}, p99 ${ms(percentil(it, 99))}" } ?: NO_SE_PUEDE
        }
    }

    override fun onDestroy() {
        unregisterReceiver(ordenes)
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        contadores.suma(Contador.ACTIVIDADES)
        // As MainActivity (R39-2). The window of before is only the control of row 18, on Android 13: Android 16 gives the edges to them all.
        if (!intent.getBooleanExtra("antigua", false)) enableEdgeToEdge()
        ContextCompat.registerReceiver(this, ordenes, IntentFilter(ORDEN_A_LA_PANTALLA), PERMISO_DE_ADB, null, ContextCompat.RECEIVER_EXPORTED)
        // As every screen of Clavero: no screenshots, no recording, no taps through an overlay, no autofill.
        secureWindow()
        val listo = (application as SeguridadApp).nucleoListo
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    if (!listo) {
                        Text(SIN_NUCLEO, Modifier.safeDrawingPadding().padding(16.dp))
                        return@Surface
                    }
                    val propios = campos.propios
                    if (propios == null) Text(SIN_CAMPOS, Modifier.safeDrawingPadding().padding(16.dp)) else Pantalla(campos, propios)
                }
            }
        }
        contenido()?.addOnLayoutChangeListener { _, _, arriba, _, abajo, _, antesArriba, _, antesAbajo ->
            if (abajo == arriba && antesAbajo > antesArriba) contadores.suma(Contador.SIN_ALTO)
        }
    }

    @Composable
    private fun Pantalla(campos: CamposViewModel, propios: List<CampoSecreto>) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(EXPLICACION)
            NoLearningInput {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CampoPropio(campos, propios[0], PROPIO, ver = campos.ver)
                    Box(Modifier.onFocusChanged(::cuentaDeHoy)) { PasswordField(campos.deHoy, { campos.deHoy = it }, label = DE_HOY) }
                    CampoPropio(campos, propios[1], PROPIO_2)
                    CampoPropio(campos, propios[2], PROPIO_NUMERICO, numerico = true, siguiente = false)
                    // The options of the search of the vault, letter by letter (VaultList.kt).
                    OutlinedTextField(
                        value = campos.buscar,
                        onValueChange = { campos.buscar = it },
                        label = { Text(BUSCAR) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, showKeyboardOnFocus = false),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (campos.dialogo) {
                    Dialog(onDismissRequest = { campos.dialogo = false }) {
                        FilterObscuredTouches()
                        CuentaElDialogo()
                        Surface(Modifier.pointerInput(Unit) { cuentaToques() }, shape = MaterialTheme.shapes.large) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                CampoPropio(campos, propios[3], PROPIO_DEL_DIALOGO, siguiente = false)
                                DeAndroid()
                                Boton(CERRAR) { campos.dialogo = false }
                            }
                        }
                    }
                }
            }
            FueraDeLaMarca(campos)
            Boton(if (campos.ver) OCULTAR_PROPIO else VER_PROPIO) { campos.ver = !campos.ver }
            Boton(DIALOGO) { campos.dialogo = true }
            Boton(RESUMEN) { campos.resultado = resumenes(campos, propios) }
            Boton(PORTAPAPELES) { campos.resultado = portapapeles() }
            Boton(PONER_PRUEBA) { campos.resultado = pon(PRUEBA) }
            Boton(BASURA) { campos.resultado = basura() }
            Boton(VACIAR_TODO) { campos.resultado = vaciaTodo(propios) }
            Boton(SOLTAR) { suelta() }
            Boton(MEDIR) { mide(propios) }
            Text("Resultado: ${campos.resultado}")
        }
    }

    /** It only looks: the dialog is a window of its own, which the counters of the activity do not see (R39-5). */
    private suspend fun PointerInputScope.cuentaToques() = awaitPointerEventScope {
        while (true) if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) contadores.suma(Contador.TOQUES)
    }

    @Composable
    private fun CuentaElDialogo() {
        val raiz = LocalView.current
        DisposableEffect(raiz) {
            val oyente = View.OnLayoutChangeListener { _, _, arriba, _, abajo, _, antesArriba, _, antesAbajo ->
                if (abajo == arriba && antesAbajo > antesArriba) contadores.suma(Contador.DIALOGO_SIN_ALTO)
            }
            raiz.addOnLayoutChangeListener(oyente)
            onDispose { raiz.removeOnLayoutChangeListener(oyente) }
        }
    }

    /** The control of B2: today's field where nobody asks the keyboard not to learn. */
    @Composable
    private fun FueraDeLaMarca(campos: CamposViewModel) = PasswordField(campos.deHoySinMarca, { campos.deHoySinMarca = it }, label = DE_HOY_SIN_MARCA)

    /** The control of the events of accessibility: with only `uiautomator` listening, Compose's fields send none. Nobody keeps its text. */
    @Composable
    private fun DeAndroid() = AndroidView(modifier = Modifier.fillMaxWidth(), factory = {
        EditText(it).apply {
            hint = DE_ANDROID
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_FULLSCREEN
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
    })

    @Composable
    private fun CampoPropio(
        campos: CamposViewModel,
        campo: CampoSecreto,
        nombre: String,
        ver: Boolean = false,
        numerico: Boolean = false,
        siguiente: Boolean = true,
    ) {
        val foco = LocalFocusManager.current
        val tema = MaterialTheme.colorScheme
        val colores = ColoresDelCampo(tema.onSurface.toArgb(), tema.onSurfaceVariant.toArgb(), tema.outline.toArgb(), tema.primary.toArgb())
        val alaVista = remember { BringIntoViewRequester() }
        var enfocado by remember { mutableStateOf(false) }
        val teclado = WindowInsets.ime.getBottom(LocalDensity.current)
        // B9: the keyboard never covers the field that has the focus.
        LaunchedEffect(enfocado, teclado) { if (enfocado) alaVista.bringIntoView() }
        AndroidView(
            factory = { CampoSecretoView(it).also { v -> vistas[nombre] = v } },
            modifier = Modifier.fillMaxWidth().bringIntoViewRequester(alaVista),
            onRelease = { it.quitar() },
            update = {
                it.nombre = nombre
                it.numerico = numerico
                it.siguiente = siguiente
                it.ver = ver
                it.colores = colores
                it.alMover = { adelante -> foco.moveFocus(if (adelante) FocusDirection.Next else FocusDirection.Previous) }
                it.alEnfocar = { si -> enfocado = si }
                it.poner(campo)
                // «Soltar» tells nobody: without this, the circles of a text that is gone would stay painted.
                if (campos.soltados) it.invalidate()
            },
        )
    }

    @Composable
    private fun Boton(texto: String, alPulsar: () -> Unit) = Button(onClick = alPulsar, modifier = Modifier.fillMaxWidth()) { Text(texto) }

    private fun pon(texto: String): String {
        ponEnElPortapapeles(this, texto)
        return HECHO
    }

    private fun vaciaTodo(propios: List<CampoSecreto>): String {
        propios.forEach { it.logica.vaciar() }
        campos.deHoy = ""
        campos.buscar = ""
        campos.deHoySinMarca = ""
        return HECHO
    }

    private fun portapapeles(): String {
        val clip = getSystemService(ClipboardManager::class.java).primaryClip
        val texto = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text
        return if (texto.isNullOrEmpty()) VACIO else if (PRUEBA.contentEquals(texto)) PRUEBA else OTRA_COSA
    }

    /** R15-4: a text of the JVM that nobody keeps: the heap dump of before the collection must find it. */
    private fun basura(): String {
        val suelta = buildString(LARGO_DE_LA_BASURA) { for (i in 0 until LARGO_DE_LA_BASURA) append(letraDeLaBasura(i)) }
        return "$HECHO (${suelta.length})"
    }
}

/** For each field, a line with its name, how many units it has and their SHA-256 in UTF-16LE. */
private fun resumenes(campos: CamposViewModel, propios: List<CampoSecreto>): String {
    val nuestros = NUESTROS.zip(propios) { nombre, c ->
        val huella = c.logica.resumen()
        if (huella == null) "$nombre: $CERRADO" else "$nombre: ${c.logica.largo()} ${hex(huella)}"
    }
    val deHoy = listOf(DE_HOY to campos.deHoy, BUSCAR to campos.buscar, DE_HOY_SIN_MARCA to campos.deHoySinMarca).map { (nombre, texto) ->
        "$nombre: ${texto.length} ${hex(MessageDigest.getInstance("SHA-256").digest(texto.toByteArray16()))}"
    }
    return (nuestros + deHoy).joinToString("\n", prefix = "\n")
}

/** The units in UTF-16LE as they are: `toByteArray(UTF_16LE)` would change a lone surrogate. */
internal fun String.toByteArray16() = ByteArray(length * 2) { i -> (this[i / 2].code shr (i % 2 * 8)).toByte() }

private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(Locale.ROOT, it) }

private fun ms(nanos: Long) = "%.2f ms".format(Locale.ROOT, nanos / 1e6)

private const val TANDAS = 20
private const val VECES = 50
private const val PRUEBA = "prueba"
private const val PROPIO = "Propio"
private const val PROPIO_2 = "Propio 2"
private const val PROPIO_NUMERICO = "Propio numérico"
private const val PROPIO_DEL_DIALOGO = "Propio del diálogo"
private val NUESTROS = listOf(PROPIO, PROPIO_2, PROPIO_NUMERICO, PROPIO_DEL_DIALOGO)
private const val DE_HOY = "De hoy"
private const val DE_HOY_SIN_MARCA = "De hoy sin marca"
private const val BUSCAR = "Buscar"
private const val DE_ANDROID = "De Android"
private const val NO_ESTABA = "no estaba"
private const val VER_PROPIO = "Ver «Propio»"
private const val OCULTAR_PROPIO = "Ocultar «Propio»"
private const val DIALOGO = "Diálogo"
private const val CERRAR = "Cerrar"
private const val RESUMEN = "Resumen"
private const val PORTAPAPELES = "Portapapeles"
private const val PONER_PRUEBA = "Poner prueba"
private const val BASURA = "Basura"
private const val VACIAR_TODO = "Vaciar todo"
private const val SOLTAR = "Soltar"
private const val MEDIR = "Medir"
private const val HECHO = "hecho"
private const val MIDIENDO = "midiendo"
private const val VACIO = "vacío"
private const val OTRA_COSA = "otra cosa"
private const val CERRADO = "soltado"
private const val NO_SE_PUEDE = "no se puede medir"
private const val EXPLICACION = "App de prueba de un campo de contraseña. No escribas ninguna contraseña tuya."
private const val SIN_NUCLEO = "El núcleo no se ha cargado."
private const val SIN_CAMPOS = "No se han podido abrir los campos."
