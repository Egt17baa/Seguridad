// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

import android.graphics.Insets
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import androidx.activity.enableEdgeToEdge
import app.seguridad.SeguridadApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

internal fun espera() = shadowOf(Looper.getMainLooper()).idle()

internal fun vistasDe(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0..<v.childCount).flatMap { vistasDe(v.getChildAt(it)) } else emptyList()

/** As on a phone: the window has the focus and what is used is a finger. Robolectric leaves both off, and then Android gives the focus to someone else at once. */
internal fun comoEnUnMovil(raiz: View, conVentana: Boolean = true) {
    val suyo = checkNotNull(View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(raiz))
    for ((que, como) in listOf("mInTouchMode" to true, "mHasWindowFocus" to conVentana)) {
        suyo.javaClass.getDeclaredField(que).apply { isAccessible = true }.setBoolean(suyo, como)
    }
}

internal fun toca(raiz: View, x: Float, y: Float) {
    val t = SystemClock.uptimeMillis()
    for (accion in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
        val toque = MotionEvent.obtain(t, t + accion * 50, accion, x, y, 0)
        toque.source = InputDevice.SOURCE_TOUCHSCREEN
        raiz.dispatchTouchEvent(toque)
        toque.recycle()
    }
    espera()
}

/**
 * The cause of row 18, measured in the CI #203 and forced here (R39-1, 4): a keyboard that for a moment says that it takes the whole
 * window leaves the screen with no height, and `View.sizeChange` takes the focus away from whoever has it: our field and today's. With one
 * pixel left it does not happen, nor with the window from edge to edge, which Android 16 gives to every activity.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = SeguridadApp::class, qualifiers = "w411dp-h891dp-xhdpi")
abstract class FocoSinAltoTest(private val seEncoge: Boolean) {
    /** What Android gives the window when the keyboard says that it takes [alto] px of it. */
    private fun teclado(raiz: View, alto: Int) {
        val suyo = Insets.of(0, 0, 0, alto)
        @Suppress("DEPRECATION")
        raiz.dispatchApplyWindowInsets(WindowInsets.Builder().setSystemWindowInsets(suyo).setInsets(WindowInsets.Type.ime(), suyo).build())
        espera()
    }

    /** What the counters say of a keyboard that leaves [sobran] px and goes away, and whether anybody has the focus afterwards. */
    private fun mide(deHoy: Boolean, borde: Boolean, sobran: Int): Pair<Map<Contador, Int>, Boolean> {
        val control = Robolectric.buildActivity(PruebaCampoActivity::class.java).setup()
        espera()
        if (borde) control.get().enableEdgeToEdge()
        espera()
        val raiz = control.get().window.decorView
        comoEnUnMovil(raiz)
        val campo = vistasDe(raiz).filterIsInstance<CampoSecretoView>().first()
        val arriba = IntArray(2).also(campo::getLocationInWindow)[1]
        toca(raiz, 300f, if (deHoy) arriba + campo.height + 84f else arriba + campo.height / 2f)
        assertNotNull("the field that was touched has the focus", raiz.findFocus())
        assertEquals("the one that was touched", !deHoy, campo.isFocused)
        fun cuentas() = contadores.leer().split(" ").map(String::toInt)
        val antes = cuentas()
        teclado(raiz, raiz.height - sobran)
        teclado(raiz, 0)
        val cambian = cuentas().zip(antes) { ahora, de -> ahora - de }.withIndex().filter { it.value != 0 }.associate { Contador.entries[it.index] to it.value }
        val queda = raiz.findFocus() != null
        control.pause().stop().destroy()
        espera()
        return cambian to queda
    }

    @Test
    fun sinAltoAndroidQuitaElFoco() {
        assertEquals(seEncoge, Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM)
        for ((deHoy, suya) in listOf(false to Contador.PIERDE_POR_NADIE, true to Contador.PERDIDAS_DE_HOY)) {
            val (cambian, queda) = mide(deHoy, borde = false, sobran = 0)
            if (seEncoge) {
                assertEquals(mapOf(Contador.SIN_ALTO to 1, suya to 1), cambian)
                assertTrue(rastro.leer(), "android.view.View.sizeChange" in rastro.leer() && "android.view.View.clearFocus " in rastro.leer())
            } else {
                assertEquals(emptyMap<Contador, Int>(), cambian)
            }
            assertEquals("it does not come back by itself", !seEncoge, queda)
        }
    }

    @Test
    fun conUnPixelODeBordeABordeNo() {
        for (deHoy in listOf(false, true)) {
            assertEquals(emptyMap<Contador, Int>() to true, mide(deHoy, borde = false, sobran = 1))
            assertEquals(emptyMap<Contador, Int>() to true, mide(deHoy, borde = true, sobran = 0))
        }
    }
}

@Config(sdk = [33])
class FocoSinAltoEnAndroid13Test : FocoSinAltoTest(seEncoge = true)

@Config(sdk = [36])
class FocoSinAltoEnAndroid16Test : FocoSinAltoTest(seEncoge = false)
