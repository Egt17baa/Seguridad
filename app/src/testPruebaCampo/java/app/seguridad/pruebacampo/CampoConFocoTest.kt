// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

import android.app.Activity
import android.app.Application
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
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

/** What our field does when it loses the focus (R39-3), with the real views of Android and the real core. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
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
}

@Config(sdk = [33])
class CampoConFocoEnAndroid13Test : CampoConFocoTest()

@Config(sdk = [36])
class CampoConFocoEnAndroid16Test : CampoConFocoTest()
