// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

import android.content.Intent
import android.os.Parcel
import android.view.accessibility.AccessibilityNodeInfo
import app.seguridad.SeguridadApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * CI #209: on Android 13 the dump of uiautomator writes no name, so what a screen reader gets is looked at here: the node of each field
 * on the screen itself, as soon as it opens, before anything is touched and after it has crossed to another process.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = SeguridadApp::class, qualifiers = "w411dp-h891dp-xhdpi")
abstract class NombreParaTalkBackTest {
    /** As the reader gets it: out of a parcel. */
    private fun alOtroLado(nodo: AccessibilityNodeInfo): AccessibilityNodeInfo {
        val p = Parcel.obtain()
        try {
            nodo.writeToParcel(p, 0)
            p.setDataPosition(0)
            return AccessibilityNodeInfo.CREATOR.createFromParcel(p)
        } finally {
            p.recycle()
        }
    }

    @Test
    fun cadaCampoLlegaConSuNombreNadaMasAbrir() {
        val control = Robolectric.buildActivity(PruebaCampoActivity::class.java, Intent()).setup()
        espera()
        val nodos = vistasDe(control.get().window.decorView).filterIsInstance<CampoSecretoView>().map { alOtroLado(it.createAccessibilityNodeInfo()) }
        assertEquals(listOf("Propio", "Propio 2", "Propio numérico"), nodos.map { it.hintText?.toString() })
        for (n in nodos) {
            assertTrue(n.isPassword && n.isEditable && n.isFocusable)
            assertEquals("android.widget.EditText", n.className.toString())
        }
        control.pause().stop().destroy()
        espera()
    }
}

@Config(sdk = [33])
class NombreParaTalkBackEnAndroid13Test : NombreParaTalkBackTest()

@Config(sdk = [36])
class NombreParaTalkBackEnAndroid16Test : NombreParaTalkBackTest()
