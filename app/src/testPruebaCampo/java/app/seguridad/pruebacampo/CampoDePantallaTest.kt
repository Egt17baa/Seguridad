// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.NucleoException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * 3.0, part 0 bis (task 0b.5): the screen of the field, as far as it can be tested without Android. What the code of the
 * `View` and its connection must keep is read from their source; whether they work, the emulator says (0b.6 to 0b.9).
 */
class CampoDePantallaTest {
    private fun archivo(ruta: String): String =
        generateSequence(File(".").absoluteFile) { it.parentFile }.map { File(it, ruta) }.first { it.isFile }.readText()

    private fun variante(nombre: String) = archivo("app/src/pruebaCampo/java/app/seguridad/pruebacampo/$nombre")

    /** Without comments: what a rule asks for has to be in the code. */
    private fun codigo(texto: String) = texto.replace(Regex("(?s)/\\*.*?\\*/"), "").lines().joinToString("\n") { it.substringBefore("// ") }

    private val conexion by lazy { codigo(variante("ConexionDelCampo.kt")) }
    private val vista by lazy { codigo(variante("CampoSecretoView.kt")) }
    private val pantalla by lazy { codigo(variante("PruebaCampoActivity.kt")) }

    @Test
    fun elContenidoNuncaEsUnaCadena() {
        for ((nombre, texto) in listOf("ConexionDelCampo" to conexion, "CampoSecretoView" to vista, "LogicaDelCampo" to codigo(variante("LogicaDelCampo.kt")))) {
            for (malo in listOf("toString(", "String(", "concatToString", "joinToString", "StringBuilder", "rememberSaveable", "Log.", "println", "coerceToText")) {
                assertFalse("$nombre uses $malo", malo in texto)
            }
        }
        assertFalse("rememberSaveable" in pantalla)
        assertFalse(Regex("""\bLog\.|println""").containsMatchIn(pantalla))
    }

    /** B3: the keyboard reads nothing. The bodies are fixed whole, so none can call the buffer. */
    @Test
    fun lasCincoLecturasNoDanNada() {
        for (lectura in listOf(
            "private fun nada(): CharSequence? = if (turno.vale(pase)) \"\" else null\n",
            "override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? = nada()\n",
            "override fun getTextAfterCursor(n: Int, flags: Int): CharSequence? = nada()\n",
            "override fun getSelectedText(flags: Int): CharSequence? = null\n",
            "override fun getExtractedText(request: ExtractedTextRequest?, flags: Int): ExtractedText? = null\n",
            "override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText? = null\n",
            "override fun getEditable(): Editable? = null\n",
        )) assertTrue(lectura, lectura in conexion)
        for (malo in listOf("conTexto", "resumen", "probarCampo", "setInitialSurrounding")) assertFalse(malo, malo in conexion)
    }

    /** B4: from the keyboard's menu only a paste. What this field does not do is refused, not left to the base class. */
    @Test
    fun loQueNoHaceSeRechaza() {
        val menu = conexion.substringAfter("override fun performContextMenuAction(id: Int): Boolean =", "").substringBefore("\n\n").trim()
        assertEquals("(id == android.R.id.paste || id == android.R.id.pasteAsPlainText) && turno.usa(pase) && pegar()", menu)
        for (nada in listOf(
            "override fun commitCompletion(text: CompletionInfo?): Boolean = false\n",
            "override fun commitCorrection(correctionInfo: CorrectionInfo?): Boolean = false\n",
            "override fun commitContent(inputContentInfo: InputContentInfo, flags: Int, opts: Bundle?): Boolean = false\n",
            "override fun setComposingRegion(start: Int, end: Int): Boolean = false\n",
            "override fun replaceText(start: Int, end: Int, text: CharSequence, newCursorPosition: Int, textAttribute: TextAttribute?): Boolean = false\n",
        )) assertTrue(nada, nada in conexion)
    }

    @Test
    fun elCampoPideLoQueDebe() {
        for (necesario in listOf(
            "isCopyOrCutKey(", "IME_FLAG_NO_PERSONALIZED_LEARNING", "IME_FLAG_NO_FULLSCREEN", "IMPORTANT_FOR_AUTOFILL_NO",
            "TYPE_TEXT_VARIATION_PASSWORD", "TYPE_NUMBER_VARIATION_PASSWORD", "isPassword = true", "isSaveEnabled = false",
        )) assertTrue(necesario, necesario in vista)
        // §4: never Copy or Cut, for TalkBack either; and nobody is told the text.
        for (malo in listOf("ACTION_COPY", "ACTION_CUT", "R.id.copy", "R.id.cut", "setPrimaryClip", "setInitialSurrounding", "announceForAccessibility")) {
            assertFalse(malo, malo in vista)
        }
        // The copy and cut keys come first, before any other reading of the key.
        val teclas = vista.substringAfter("override fun onKeyDown(", "")
        assertTrue(teclas.indexOf("isCopyOrCutKey(") in 0..<teclas.indexOf("KEYCODE_"))
    }

    /** R37-2: the counters are figures, and each one is next to what it counts, which stays as it was. */
    @Test
    fun losContadoresSoloCuentan() {
        val cuentas = codigo(variante("Contadores.kt"))
        assertEquals("figures only", listOf("IntArray(Contador.entries.size)"), Regex("= (\\w*Array\\(.*\\))").findAll(cuentas).map { it.groupValues[1] }.toList())
        for (malo in listOf("campo", "logica", "CharArray", "conTexto", "requestFocus", "restartInput")) assertFalse(malo, malo in cuentas.substringAfter("package app.seguridad.pruebacampo\n"))
        assertTrue("\"contadores\" -> contadores.leer()\n" in pantalla)
        assertTrue("contadores.suma(Contador.ACTIVIDADES)" in pantalla.substringAfter("override fun onCreate(").substringBefore("setContent"))
        assertEquals(Regex("teclado\\.restartInput\\(this\\)").findAll(vista).count(), Regex("contadores\\.suma\\(Contador\\.REINICIOS\\)").findAll(vista).count())
        assertTrue("contadores.suma(Contador.QUITADAS)" in vista.substringAfter("fun quitar() {").substringBefore("\n    }\n"))
        assertTrue("contadores.suma(Contador.VISTAS)" in vista.substringAfter("\n    init {").substringBefore("\n    }\n"))
        // The scripts read their names from here, one in each line, in this order.
        assertEquals(Contador.entries.map { it.name }, Regex("(?m)^    ([A-Z_]+)\\(\"[a-zñáéíóú ,]+\"\\),$").findAll(cuentas).map { it.groupValues[1] }.toList())
        assertEquals(listOf(Contador.PIERDE_SIN_VENTANA, Contador.PIERDE_POR_OTRA, Contador.PIERDE_POR_NADIE), Contador.entries.take(3))
    }

    /** R37-4: the trail has names of methods of Android and Compose, and nothing of ours nor of what they had in hand. */
    @Test
    fun elRastroSoloDiceNombres() {
        fun paso(clase: String, metodo: String) = StackTraceElement(clase, metodo, "View.java", 1)
        val sube = paso("android.view.ViewGroup", "clearFocus")
        val pila = arrayOf(
            paso("app.seguridad.pruebacampo.CampoSecretoView", "onFocusChanged"), paso("android.view.View", "clearFocus"), sube, sube, sube,
            paso("java.lang.Thread", "run"), paso("androidx.compose.ui.focus.FocusOwnerImpl", "clearFocus-\u0024ui"), paso("androidx.compose.x", "casa secreta"),
        )
        assertEquals("android.view.View.clearFocus android.view.ViewGroup.clearFocus androidx.compose.ui.focus.FocusOwnerImpl.clearFocus-\u0024ui", nombresDe(pila))
        assertEquals("sin rastro", nombresDe(arrayOf(paso("app.seguridad.X", "y"))))
        assertEquals(20, nombresDe(Array(40) { paso("android.view.V$it", "f") }).split(" ").size)
        val rastro = codigo(variante("Rastro.kt"))
        for (malo in listOf("campo.", "logica", "CharArray", "conTexto", "message", "clearFocus", "requestFocus")) assertFalse(malo, malo in rastro.substringAfter("package app.seguridad.pruebacampo\n"))
        // Taken where the focus is lost, before anybody else runs.
        assertTrue("private fun trasPerderElFoco() {\n        rastro.apunta()\n" in vista)
        assertTrue("if (!deHoyEnfocado) rastro.apunta()\n" in pantalla)
        // B11: it hides the keyboard, and that is all: only a tap gives the focus back.
        assertFalse("requestFocus" in vista.substringAfter("private fun trasPerderElFoco() {").substringBefore("\n    }\n"))
    }

    /** R37-4: the screen only looks at the taps and at its height, and it is as MainActivity unless a script asks for the window of before (R39-2). */
    @Test
    fun laPantallaMiraSinCambiarNada() {
        val toque = pantalla.substringAfter("override fun dispatchTouchEvent(ev: MotionEvent): Boolean {").substringBefore("\n    }\n")
        assertTrue(toque.trimEnd().endsWith("return super.dispatchTouchEvent(ev)"))
        assertEquals(1, Regex("\\breturn\\b").findAll(toque).count())
        assertEquals(1, Regex("enableEdgeToEdge\\(").findAll(pantalla).count())
        assertTrue("if (!intent.getBooleanExtra(\"antigua\", false)) enableEdgeToEdge()\n" in pantalla.substringBefore("setContent {"))
        assertTrue("if (abajo == arriba && antesAbajo > antesArriba) contadores.suma(Contador.SIN_ALTO)" in pantalla)
    }

    /** R39-4: how a field is, in figures, without Android's isActive(), which starts the keyboard again if it was due; and the dialog is looked at too. */
    @Test
    fun elEstadoDeLaVistaSoloSeMira() {
        val mira = pantalla.substringAfter("private fun vista(n: Int): String {", "").substringBefore("\n    }\n")
        for (dato in listOf("v.width", "v.height", "isLayoutRequested", "v.isFocused", "getGlobalVisibleRect(", "System.identityHashCode(v)")) assertTrue(dato, dato in mira)
        for (malo in listOf("isActive", "checkFocus", "requestFocus", "requestLayout", "restartInput", "logica")) assertFalse(malo, malo in mira)
        assertTrue("\"vista\" -> vista(n)\n" in pantalla)
        assertTrue("contadores.suma(Contador.DIALOGO_SIN_ALTO)" in pantalla)
        assertTrue("(ancho == 0 || alto == 0) && antesAncho > 0 && antesAlto > 0) contadores.suma(Contador.VISTA_SIN_TAMANO)" in vista)
    }

    /** The control is worth something only if it is the field of the app. */
    @Test
    fun losControlesSonLosDeLaApp() {
        val opciones = Regex("""keyboardOptions = (KeyboardOptions\([^)]*\))""")
        val lista = archivo("app/src/main/java/app/seguridad/ui/screens/VaultList.kt")
        val deLaApp = opciones.find(lista.substringAfter("Text(SEARCH_LABEL)"))!!.groupValues[1]
        assertEquals(deLaApp, opciones.find(pantalla.substringAfter("Text(BUSCAR)"))?.groupValues?.get(1))
        assertTrue("import app.seguridad.ui.theme.PasswordField" in pantalla)
        assertFalse("fun PasswordField" in pantalla)
        assertFalse("today's field as it is, with nothing of its own for Enter", "onPreviewKeyEvent" in pantalla)
        // The control of the events is a field of Android that is no password, and it learns nothing either.
        val deAndroid = pantalla.substringAfter("EditText(it).apply {", "").substringBefore("\n    }\n")
        for (pide in listOf("isSaveEnabled = false", "IME_FLAG_NO_PERSONALIZED_LEARNING")) assertTrue(pide, pide in deAndroid)
        assertFalse("PASSWORD" in deAndroid)
        // The control of B2 is the only field outside of NoLearningInput.
        val dentro = pantalla.substringAfter("\n            NoLearningInput {\n").substringBefore("\n            }\n")
        assertTrue("PROPIO_DEL_DIALOGO" in dentro && "Text(BUSCAR)" in dentro && "label = DE_HOY)" in dentro)
        assertFalse("FueraDeLaMarca" in dentro || "SIN_MARCA" in dentro)
        assertTrue("\n            FueraDeLaMarca(campos)\n" in pantalla)
        assertTrue("secureWindow()" in pantalla.substringAfter("super.onCreate(savedInstanceState)").substringBefore("setContent"))
        assertTrue("the dialog's window too", "FilterObscuredTouches()" in pantalla.substringAfter("Dialog("))
    }

    /** R-1 of the review of tasks 0b.6 and 0b.7: the view empties the field in that way, and only then asks for another connection. */
    @Test
    fun vaciarRetiraAntesAlTeclado() {
        val vaciar = variante("CampoSecretoView.kt").substringAfter("private fun vaciar() {").substringBefore("\n    }\n")
        assertTrue(vaciar.indexOf("vaciaSinTeclado(turno, it)") in 0 until vaciar.indexOf("pideOtraConexion()"))
    }

    /** B10: the script reads whole microseconds, rounded up: p50 and p99. */
    @Test
    fun laMedidaVaEnMicrosegundos() {
        assertEquals("2 100", enMicros(LongArray(100) { if (it < 50) 1_001 else 99_999 }))
    }

    /** The review of tasks 0b.4 and 0b.5, and R19-1. What each one gives in a real Android, the emulator says. */
    @Test
    fun loQueArregloLaRevision() {
        val crea = vista.substringAfter("override fun onCreateInputConnection(").substringBefore("\n    }\n")
        for (cambia in listOf("terminar", "olvida", "retira", "cierra", "turno.")) assertFalse("asking for a connection changes nothing: $cambia", cambia in crea.replace("lote, turno, ", ""))
        assertTrue("H-1", "TurnoDelTeclado(lote) { campo?.logica?.terminar() }" in vista)
        val foco = vista.substringAfter("override fun onFocusChanged(").substringBefore("\n    }\n")
        assertTrue("H-2", "if (gainFocus && turno.seQuedoSin) pideOtraConexion()" in foco)
        assertTrue("H-3", "KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.KEYCODE_MOVE_END -> return true" in vista.replace(Regex("\\s+"), " "))
        assertTrue("H-4", "override fun beginBatchEdit(): Boolean" in conexion && "override fun endBatchEdit(): Boolean" in conexion)
        assertTrue("H-8", "override fun sendKeyEvent(event: KeyEvent?): Boolean = turno.usa(pase) && super.sendKeyEvent(event)\n" in conexion)
        // H-5: Android copies whole the array it is given to measure or paint, so it only ever gets one grapheme.
        assertEquals(setOf("measureText(trozo, 0, trozo.size)", "drawText(trozo, 0, trozo.size, x, base, pincelTexto)"), Regex("(measure|draw)Text\\(t[^)]*\\)").findAll(vista).map { it.value }.toSet())
        assertTrue("the small array is wiped", Regex("""finally \{\s*trozo\.fill\('\\u0000'\)""").containsMatchIn(vista))
        // R19-1: hidden, the text is not read at all.
        assertEquals(1, Regex("conTexto").findAll(vista).count())
        assertTrue("if (ver) logica.conTexto { pintarVisto(canvas, it, base) } else pintarOculto(canvas, logica.circulos() ?: 0, base)" in vista)
        val nodo = vista.substringAfter("override fun onInitializeAccessibilityNodeInfo(").substringBefore("\n    }\n")
        assertTrue("circulos()" in nodo && "largo()" !in nodo)
        val evento = vista.substringAfter("private fun cuenta(").substringBefore("\n    }\n")
        assertFalse("the event counts code points only", Regex("""\bc\.(antes|despues|desde|anadidos|borrados)\b""").containsMatchIn(evento))
        assertTrue("c.puntos" in evento)
    }

    private fun libres(): Int {
        val abiertos = mutableListOf<BuferNativo>()
        try {
            while (true) abiertos += BuferNativo()
        } catch (_: DemasiadosCampos) {
            return abiertos.size
        } finally {
            abiertos.forEach { it.close() }
        }
    }

    @Test
    fun alCerrarLaPantallaSeSueltanTodos() {
        val almacen = ViewModelStore()
        val campos = ViewModelProvider.create(almacen, ViewModelProvider.NewInstanceFactory())[CamposViewModel::class]
        assertEquals(CAMPOS, campos.propios!!.size)
        assertEquals(32 - CAMPOS, libres())
        for (c in campos.propios) assertTrue(c.logica.confirmar("secreta".toCharArray()))
        almacen.clear()
        assertEquals(32, libres())
        for (c in campos.propios) assertFalse(c.logica.confirmar("tarde".toCharArray()))
    }

    /** If one cannot be opened, the ones before it are closed: nobody else knows them. */
    @Test
    fun siNoSePuedenAbrirTodosNoQuedaNinguno() {
        for (fallo in listOf(DemasiadosCampos(), OutOfMemoryError(), NucleoException(Codigo.INTERNO))) {
            var n = 0
            assertNull(abrirCampos(3) { if (++n == 3) throw fallo else BuferNativo() })
            assertEquals(3, n)
            assertEquals(32, libres())
        }
        assertThrows("a bug is not hidden", IllegalStateException::class.java) { abrirCampos(2) { if (++fallos == 2) error("bug") else BuferNativo() } }
        assertEquals("but closes them too", 32, libres())
    }

    private var fallos = 0

    @Test
    fun elAvisoLlegaSoloALaVistaPuesta() {
        val campo = abrirCampos(1) { BuferNativo() }!!.single()
        try {
            assertTrue("without a view, it writes all the same", campo.logica.confirmar("a".toCharArray()))
            val vistos = mutableListOf<Cambio>()
            val vista: (Cambio) -> Unit = { vistos += it }
            campo.alCambiar = vista
            campo.logica.confirmar("b".toCharArray())
            // The old view of a rotation leaves after the new one has come: it must not take its place away.
            campo.deja { }
            campo.logica.confirmar("c".toCharArray())
            assertEquals(2, vistos.size)
            campo.deja(vista)
            campo.logica.confirmar("d".toCharArray())
            assertEquals(2, vistos.size)
        } finally {
            campo.logica.soltar()
        }
    }

    @Test
    fun losPercentiles() {
        val tiempos = LongArray(1000) { (1000 - it).toLong() }
        assertEquals(500L, percentil(tiempos, 50))
        assertEquals(990L, percentil(tiempos, 99))
        assertEquals(7L, percentil(longArrayOf(7), 99))
    }

    @Test
    fun medirDejaElCampoVacio() {
        val campo = abrirCampos(1) { BuferNativo() }!!.single()
        try {
            campo.logica.confirmar("algo".toCharArray())
            val tiempos = medir(campo.logica, veces = 20)!!
            assertEquals(20, tiempos.size)
            assertTrue(tiempos.all { it > 0 })
            assertEquals(0, campo.logica.largo())
        } finally {
            campo.logica.soltar()
        }
        assertNull("a closed field gives no figure", medir(campo.logica, veces = 20))
    }

    /** B10 in batches: 1000 at once on the main thread could be an ANR even with every one of them under 16 ms. */
    @Test
    fun medirDescansaEntreTandas() = runBlocking {
        val campo = abrirCampos(1) { BuferNativo() }!!.single()
        try {
            var descansos = 0
            assertEquals(12, medirEnTandas(campo.logica, tandas = 3, veces = 4) { descansos++ }!!.size)
            assertEquals(3, descansos)
            assertNull("released in between", medirEnTandas(campo.logica, tandas = 3, veces = 4) { campo.logica.soltar() })
        } finally {
            campo.logica.soltar()
        }
    }

    /** «Resumen» compares our field with today's: both have to hash the same units, also a lone surrogate. */
    @Test
    fun elResumenDeUnaCadenaEsElDelNucleo() {
        val campo = abrirCampos(1) { BuferNativo() }!!.single()
        try {
            for (s in listOf("", "ñandú 1", "a\uD83D", "\uDE00\uD83D\uDE00")) {
                campo.logica.vaciar()
                assertTrue(campo.logica.confirmar(s.toCharArray()))
                assertArrayEquals(MessageDigest.getInstance("SHA-256").digest(s.toByteArray16()), campo.logica.resumen())
            }
        } finally {
            campo.logica.soltar()
        }
    }

    /** U-4 of the review of task 0b.9: the control of the measure is a plain field, in a screen that is only for it. */
    @Test
    fun elControlDelAutorrellenoEsUnCampoNormal() {
        val control = codigo(variante("ControlActivity.kt"))
        for (pide in listOf("EditText(this)", "IMPORTANT_FOR_AUTOFILL_YES", "FLAG_SECURE", "isSaveEnabled = false", "IME_FLAG_NO_PERSONALIZED_LEARNING")) assertTrue(pide, pide in control)
        for (malo in listOf("secureWindow", "IMPORTANT_FOR_AUTOFILL_NO", "PasswordField", "compose", "CampoSecreto", "Log.", "println")) assertFalse(malo, malo in control)
        // It goes away when the test screen comes back, and takes nobody's place in the launcher.
        val suya = archivo("app/src/pruebaCampo/AndroidManifest.xml").substringAfter("android:name=\"app.seguridad.pruebacampo.ControlActivity\"", "").substringBefore("<activity").substringBefore("<service")
        assertTrue(suya, "android:noHistory=\"true\"" in suya && "intent-filter" !in suya)
    }

    /** R15-4: the pattern of the garbage control comes out letter by letter and is written nowhere. */
    @Test
    fun elPatronDeLaBasuraNoEstaEnElCodigo() {
        val patron = CharArray(LARGO_DE_LA_BASURA, ::letraDeLaBasura)
        assertEquals(24, patron.size)
        assertEquals("no letter twice, so no pair twice", 24, patron.toSet().size)
        val texto = String(patron)
        for (f in listOf("CamposViewModel.kt", "PruebaCampoActivity.kt")) {
            for (i in 0..patron.size - 4) assertFalse("$f, ${texto.substring(i, i + 4)}", texto.substring(i, i + 4) in variante(f))
        }
    }
}
