// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.0, part 0 bis: which connection of a keyboard writes, in the orders in which Android asks for them and closes them
 * (`InputMethodManager.startInputInner`, android-16.0.0_r1). Found by row 18 of campo-contrato.sh in CI #184.
 */
class TurnoDelTecladoTest {
    private val logica = LogicaDelCampo(BuferNativo()) { }
    private val turno = TurnoDelTeclado(LoteDeCambios { }) { logica.terminar() }

    @After
    fun suelta() = logica.soltar()

    private fun texto() = logica.conTexto { String(it) }

    /** What [ConexionDelCampo] does with each order. */
    private fun confirma(pase: TurnoDelTeclado.Pase, s: String) = turno.usa(pase) && logica.confirmar(s.toCharArray())

    private fun compone(pase: TurnoDelTeclado.Pase, s: String) = turno.usa(pase) && logica.componer(s.toCharArray())

    /** Another keyboard: Android closes the one in use, takes a new one, and once bound asks for one more, which it throws away. */
    @Test
    fun laQueAndroidPideYTiraNoDejaSinTeclado() {
        val primera = turno.pide()
        confirma(primera, "ab")
        compone(primera, "cd")
        turno.cierra(primera)
        val segunda = turno.pide()
        turno.pide()
        assertTrue("the one Android kept still writes", confirma(segunda, "e"))
        assertEquals("abcde", texto())
        assertTrue(confirma(segunda, "f"))
    }

    /** The one that is thrown away changes nothing: the keyboard goes on with what it was composing. */
    @Test
    fun pedirUnaNoTocaLaComposicion() {
        val una = turno.pide()
        compone(una, "ca")
        turno.pide()
        assertTrue(compone(una, "cas"))
        assertEquals("cas", texto())
    }

    /** H-1: `restartInput` in the middle of a composition, whether the old one is closed before the new one writes or after. */
    @Test
    fun unaConexionNuevaNoSeComeLaComposicion() {
        for (tarde in listOf(false, true)) {
            logica.vaciar()
            val vieja = turno.pide()
            confirma(vieja, "ab")
            compone(vieja, "cd")
            val nueva = turno.pide()
            if (!tarde) turno.cierra(vieja)
            assertTrue(compone(nueva, "e"))
            if (tarde) turno.cierra(vieja)
            assertTrue(compone(nueva, "ef"))
            assertEquals("closed late: $tarde", "abcdef", texto())
            assertFalse("the old one writes no more", confirma(vieja, "x"))
            assertFalse(turno.manda(vieja))
            assertTrue(turno.manda(nueva))
            turno.cierra(nueva)
        }
    }

    /** H-8 and H-2: without the focus none of them writes, not even one never used; and the field knows it needs another. */
    @Test
    fun sinElFocoNoEscribeNinguna() {
        assertFalse("it never had one", turno.seQuedoSin)
        val usada = turno.pide()
        confirma(usada, "a")
        val sinUsar = turno.pide()
        assertFalse(turno.seQuedoSin)
        turno.retiraTodos()
        assertTrue(turno.seQuedoSin)
        assertFalse(confirma(usada, "x"))
        assertFalse(confirma(sinUsar, "x"))
        assertTrue(confirma(turno.pide(), "b"))
        assertEquals("ab", texto())
    }

    /** R-1 of the review of tasks 0b.6 and 0b.7: an order that was on its way does not bring back what «Vaciar» has just deleted. */
    @Test
    fun trasVaciarLoQueVeniaDeCaminoNoVuelve() {
        for (nuevaAntes in listOf(false, true)) {
            val vieja = turno.pide()
            compone(vieja, "clave")
            vaciaSinTeclado(turno, logica)
            assertFalse(compone(vieja, "clavero"))
            assertEquals("", texto())
            assertTrue("the view has to ask for another", turno.seQuedoSin)
            val nueva = turno.pide()
            if (nuevaAntes) assertTrue(confirma(nueva, "n"))
            assertFalse(compone(vieja, "clavero"))
            turno.cierra(vieja)
            if (!nuevaAntes) assertTrue(confirma(nueva, "n"))
            assertTrue(confirma(nueva, "o"))
            assertEquals("the new one writes first: $nuevaAntes", "no", texto())
            assertFalse(turno.seQuedoSin)
            vaciaSinTeclado(turno, logica)
        }
    }

    /**
     * S-3 of the review of task 0b.8: a batch that the keyboard left open goes with its connections. If not, the new keyboard would
     * not hear what is put in the field without it, and would take it for empty.
     */
    @Test
    fun retirarlasTodasCierraTambienElLote() {
        val avisos = mutableListOf<Int>()
        val lote = LoteDeCambios { avisos += it.despues }
        val turno = TurnoDelTeclado(lote) { }
        val logica = LogicaDelCampo(BuferNativo()) { lote.cambia(it) }
        val vieja = turno.pide()
        assertTrue(turno.usa(vieja))
        lote.abre()
        logica.confirmar("ab".toCharArray())
        assertEquals("still in its batch", emptyList<Int>(), avisos)
        vaciaSinTeclado(turno, logica)
        logica.confirmar("clave!".toCharArray())
        assertEquals("the emptying and the new text", listOf(0, 6), avisos)
        logica.soltar()
    }

    /** One that never wrote and is closed does not end what another one is composing. */
    @Test
    fun cerrarUnaSinUsarNoTocaNada() {
        val una = turno.pide()
        compone(una, "ca")
        turno.cierra(turno.pide())
        assertTrue(compone(una, "cas"))
        assertEquals("cas", texto())
    }

    /** R37-2: what is refused is counted by its reason, and what is done is not. Counting changes no answer. */
    @Test
    fun cadaOrdenDescartadaSeCuentaPorSuMotivo() {
        val cuentas = Contadores()
        val turno = TurnoDelTeclado(LoteDeCambios { }, cuentas) { }
        fun mira(vararg esperado: Pair<Contador, Int>) =
            assertEquals(Contador.entries.map { esperado.toMap()[it] ?: 0 }.joinToString(" "), cuentas.leer())

        val primera = turno.pide()
        assertTrue(turno.usa(primera))
        val segunda = turno.pide()
        assertTrue(turno.usa(segunda))
        mira(Contador.CONEXIONES to 2)
        assertFalse(turno.usa(primera))
        mira(Contador.CONEXIONES to 2, Contador.RELEVADAS to 1)
        turno.cierra(segunda)
        assertFalse(turno.usa(segunda))
        assertFalse(turno.usa(segunda))
        mira(Contador.CONEXIONES to 2, Contador.RELEVADAS to 1, Contador.CERRADAS to 2)
        val tercera = turno.pide()
        turno.retiraTodos()
        assertFalse(turno.usa(tercera))
        // Closed after its batch was withdrawn, the reason is still the first one.
        turno.cierra(tercera)
        assertFalse(turno.usa(tercera))
        mira(Contador.CONEXIONES to 3, Contador.RELEVADAS to 1, Contador.CERRADAS to 2, Contador.RETIRADAS to 2)
    }
}
