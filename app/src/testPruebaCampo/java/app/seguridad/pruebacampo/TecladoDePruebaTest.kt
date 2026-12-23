// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/** 3.0, part 0 bis (task 0b.6): what each order of the test keyboard asks of the connection, without Android. */
class TecladoDePruebaTest {
    private val llamadas = mutableListOf<String>()

    /** Writes down what it is asked; [lectura] is what it lets be read, and [vale] what the writes return. */
    private fun conexion(lectura: () -> CharSequence? = { "" }, vale: Boolean = true) =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(InputConnection::class.java)) { _, m, args ->
            if (m.name == "getTextBeforeCursor") {
                lectura()
            } else {
                llamadas += m.name + args.orEmpty().joinToString(",", "(", ")") { a -> if (a is CharSequence) a.map { "%04x".format(it.code) }.joinToString("") else "$a" }
                vale
            }
        } as InputConnection

    private fun pide(orden: String, u: String = "", n: Int = 1): List<String> {
        llamadas.clear()
        assertEquals(orden, HECHO_POR_EL_TECLADO, escribe(orden, u, n, conexion()))
        return llamadas.toList()
    }

    @Test
    fun elHexSeLeeUnidadAUnidad() {
        assertEquals("", unidadesDeHex(""))
        assertEquals("a\uD83D", unidadesDeHex("0061d83d"))
        for (malo in listOf("006", "00g1", "0061 ", "+061", null)) assertNull("$malo", unidadesDeHex(malo))
    }

    @Test
    fun letrasVaDeUnaEnUnaSinPartirUnEmoji() {
        assertEquals(listOf("commitText(0061,1)", "commitText(d83dde00,1)", "commitText(0062,1)"), pide("letras", "a\uD83D\uDE00b"))
        assertEquals(List(3) { "commitText(0061,1)" }, pide("letras", "a", 3))
    }

    @Test
    fun componeCreceDeUnaEnUna() {
        assertEquals(listOf("setComposingText(0061,1)", "setComposingText(0061d83dde00,1)"), pide("compone", "a\uD83D\uDE00"))
    }

    @Test
    fun lasDemasSonUnaLlamada() {
        assertEquals(listOf("commitText(00610301,1)"), pide("confirma", "a\u0301"))
        assertEquals(listOf("finishComposingText()"), pide("termina"))
        assertEquals(listOf("deleteSurroundingText(5,0)"), pide("borra", n = 5))
        assertEquals(listOf("deleteSurroundingTextInCodePoints(2,0)"), pide("borraPuntos", n = 2))
        assertEquals(listOf("performEditorAction(6)"), pide("accion", n = 6))
        assertEquals(listOf("performContextMenuAction(7)"), pide("menu", n = 7))
    }

    /** The review of tasks 0b.4 and 0b.5: a batch as a real keyboard sends it, and a selection that is refused or not. */
    @Test
    fun loteYSeleccion() {
        assertEquals(
            listOf("beginBatchEdit()", "finishComposingText()", "setComposingText(0065,1)", "setComposingText(00650066,1)", "commitText(00650066,1)", "endBatchEdit()"),
            pide("lote", "ef"),
        )
        assertEquals(listOf("setSelection(2,2)"), pide("selecciona", n = 2))
        assertEquals("the script goes on after a refusal, and only then", "hecho", escribe("selecciona", "", 2, conexion(vale = false)))
        assertEquals("rechazado", escribe("lote", "ef", 1, conexion(vale = false)))
    }

    /** For the measure of the painting: each change waits for the app, so that each one is a frame (task 0b.8). */
    @Test
    fun elVaivenEscribeYBorra() {
        assertEquals(List(2) { listOf("commitText(0062,1)", "deleteSurroundingText(1,0)") }.flatten(), pide("vaiven", "b", 2))
        assertEquals("rechazado", escribe("vaiven", "b", 2, conexion(vale = false)))
        assertEquals("rechazado", escribe("vaiven", "b", 2, conexion(lectura = { null })))
    }

    /** A key goes to the window of the app and not through the text: down and up, and nothing else (task 0b.7). */
    @Test
    fun unaTeclaBajaYSube() {
        val acciones = mutableListOf<Int>()
        assertTrue(bajaYSube { acciones += it; true })
        assertEquals(listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP), acciones)
        for (falla in acciones.toList()) assertFalse(bajaYSube { it != falla })
        // A key is never left down.
        acciones.clear()
        bajaYSube { acciones += it; false }
        assertEquals(2, acciones.size)
    }

    /** The answer is what tells the script which step failed, and why. */
    @Test
    fun laRespuestaDiceQueHaPasado() {
        assertEquals("sin campo", escribe("confirma", "a", 1, null))
        assertEquals("rechazado", escribe("confirma", "a", 1, conexion(vale = false)))
        assertEquals("sin respuesta", escribe("confirma", "a", 1, conexion({ null })))
        assertEquals("orden desconocida", escribe("otra", "a", 1, conexion()))
        // The app may be busy for a moment: the write has arrived, and only its answer is late.
        var n = 0
        assertEquals(HECHO_POR_EL_TECLADO, escribe("confirma", "a", 1, conexion({ if (++n < 3) null else "" })))
    }

    @Test
    fun lasLecturasSoloDanLongitudes() {
        assertEquals("10 0 0 10 10 sí", lineaDeLecturas(listOf("Clavero-93", "", null, "Clavero-93", "Clavero-93"), "Clavero-93", cinco = true))
        assertEquals("0 0 0 0 0 no", lineaDeLecturas(listOf("", "", null, null, null), "Clavero-93", cinco = true))
        assertEquals("0 0 0 0 - no", lineaDeLecturas(listOf("", "", null, null, null), "Clavero-93", cinco = false))
        assertEquals("sin respuesta", lineaDeLecturas(listOf(null, "", null, null, null), "Clavero-93", cinco = true))
        assertEquals("nothing to look for is never found", "1 0 0 0 0 no", lineaDeLecturas(listOf("a", "", null, null, null), "", cinco = true))
    }
}
