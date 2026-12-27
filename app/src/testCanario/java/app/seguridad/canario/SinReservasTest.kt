// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.canario

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** La prueba de R68-5: solo si se pide, y nunca dicha sin que la biblioteca haya hecho caso. */
class SinReservasTest {
    @get:Rule val carpeta = TemporaryFolder()

    @After fun quita() {
        System.clearProperty(PROPIEDAD)
    }

    @Test
    fun soloSiSePide() {
        assertFalse(quitaSiSePide(carpeta.root))
        assertEquals(null, System.getProperty(PROPIEDAD))
        carpeta.newFile(MARCA)
        assertTrue(quitaSiSePide(carpeta.root))
        assertEquals("0", System.getProperty(PROPIEDAD))
        // Quien no la pide no lleva la línea que `canario.sh` cuenta.
        assertEquals(emptyList<String>(), SinReservas.dicho())
    }

    /** El campo sigue ahí con ese nombre. Aquí nadie pone la propiedad antes de que la biblioteca la lea: es el valor de siempre. */
    @Test
    fun laBibliotecaDiceSuTope() {
        assertEquals(2 * 1024 * 1024, topeDeLasReservas())
    }

    @Test
    fun noSeDiceLoQueNoSeHaHecho() {
        assertTrue(sinReservas(0).startsWith("Reservas de kotlinx.serialization: ninguna"))
        assertThrows(IllegalStateException::class.java) { sinReservas(1) }
        assertThrows(IllegalStateException::class.java) { sinReservas(topeDeLasReservas()) }
    }
}
