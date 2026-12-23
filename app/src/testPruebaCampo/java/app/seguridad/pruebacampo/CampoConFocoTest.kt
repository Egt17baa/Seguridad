// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

import android.app.Activity
import android.app.Application
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowInputMethodManager

/** As Android hands [ic] to the keyboard: a write is always answered with true, done or not, and only a read tells. */
private class ComoLaDaAndroid(ic: InputConnection) : InputConnectionWrapper(ic, false) {
    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
        super.commitText(text, newCursorPosition)
        return true
    }
}

/** Android's own, that says for whom it was asked to begin again: the counter of the field only says that it meant to. */
@Implements(InputMethodManager::class)
class TecladoQueCuentaReinicios : ShadowInputMethodManager() {
    val reiniciadas = mutableListOf<View>()

    @Implementation
    override fun restartInput(view: View) {
        reiniciadas += view
        super.restartInput(view)
    }
}

/** What our field does when it loses the focus or its connection (R39-3), with the real views of Android and the real core. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, shadows = [TecladoQueCuentaReinicios::class])
abstract class CampoConFocoTest {
    private val campo = CampoSecreto(BuferNativo())
    private lateinit var raiz: View
    private lateinit var vista: CampoSecretoView
    private lateinit var otra: EditText
    private lateinit var teclado: InputMethodManager

    @Before
    fun conElTecladoFuera() {
        val actividad = Robolectric.buildActivity(Activity::class.java).setup().get()
        vista = CampoSecretoView(actividad)
        otra = EditText(actividad)
        actividad.setContentView(LinearLayout(actividad).apply { addView(vista, 300, 100); addView(otra, 300, 100) })
        raiz = actividad.window.decorView
        espera()
        comoEnUnMovil(raiz)
        teclado = actividad.getSystemService(InputMethodManager::class.java)
        vista.poner(campo)
        vista.performClick()
        espera()
        assertTrue(vista.isFocused && seVe())
    }

    private fun seVe() = shadowOf(teclado).isSoftInputVisible

    private fun reiniciadas() = Shadow.extract<TecladoQueCuentaReinicios>(teclado).reiniciadas

    private fun conexion() = checkNotNull(vista.onCreateInputConnection(EditorInfo()))

    private fun texto() = campo.logica.conTexto { String(it) }

    private fun lee(ic: InputConnection) = listOf(ic.getTextBeforeCursor(5, 0), ic.getTextAfterCursor(5, 0))

    // B11.

    @Test
    fun siNadieTomaElFocoEscondeElTeclado() {
        vista.clearFocus()
        espera()
        assertNull("and it does not take the focus back", raiz.findFocus())
        assertFalse(seVe())
    }

    @Test
    fun siLoTomaOtraVistaLoDeja() {
        otra.requestFocus()
        espera()
        assertTrue(otra.isFocused && seVe())
    }

    @Test
    fun siLoRecuperaEnSeguidaLoDeja() {
        vista.clearFocus()
        vista.requestFocus()
        espera()
        assertTrue(vista.isFocused && seVe())
    }

    /** Another window has the focus: the keyboard is of that one. */
    @Test
    fun sinElFocoDeLaVentanaLoDeja() {
        comoEnUnMovil(raiz, conVentana = false)
        vista.clearFocus()
        espera()
        assertTrue(seVe())
    }

    // R37-2, and R39-3, 2.

    @Test
    fun unaConexionRetiradaNoContesta() {
        val ic = conexion()
        assertEquals("the one in use reads nothing, and says so", listOf("", ""), lee(ic))
        assertEquals("hecho", escribe("confirma", "ab", 1, ComoLaDaAndroid(ic)))
        vista.clearFocus()
        assertEquals(listOf(null, null), lee(ic))
        assertEquals("sin respuesta", escribe("confirma", "c", 1, ComoLaDaAndroid(ic)))
        assertEquals("ab", texto())
    }

    @Test
    fun niUnaCerradaNiUnaRelevada() {
        val primera = conexion()
        val segunda = conexion()
        primera.commitText("a", 1)
        assertEquals("not used yet, but good", listOf("", ""), lee(segunda))
        segunda.commitText("b", 1)
        assertEquals("the other one writes now", listOf(null, null), lee(primera))
        segunda.closeConnection()
        assertEquals(listOf(null, null), lee(segunda))
        assertEquals("ab", texto())
    }

    // R39-3, 3.

    @Test
    fun alTocarloConFocoYSinConexionPideOtra() {
        val ic = conexion()
        reiniciadas().clear()
        vista.performClick()
        assertEquals("it has one", emptyList<View>(), reiniciadas())
        ic.closeConnection()
        vista.performClick()
        assertEquals("Android is asked for another one, for this view", listOf<View>(vista), reiniciadas())
        conexion()
        vista.performClick()
        assertEquals("and only once", listOf<View>(vista), reiniciadas())
    }

    /** With no other view in between, Android goes on serving this one with the connection that no longer writes. */
    @Test
    fun alRecuperarElFocoPideOtra() {
        conexion()
        reiniciadas().clear()
        vista.clearFocus()
        espera()
        assertEquals("nothing is asked for without the focus", emptyList<View>(), reiniciadas())
        vista.requestFocus()
        espera()
        assertEquals(listOf<View>(vista), reiniciadas())
        assertEquals("hecho", escribe("confirma", "a", 1, ComoLaDaAndroid(conexion())))
        assertEquals("a", texto())
    }
}

@Config(sdk = [33])
class CampoConFocoEnAndroid13Test : CampoConFocoTest()

@Config(sdk = [36])
class CampoConFocoEnAndroid16Test : CampoConFocoTest()
