// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.NucleoException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0, part 0 bis (task 0b.4): what the field does with each order of a keyboard, on the real buffer of the core. */
class LogicaDelCampoTest {
    private val cambios = mutableListOf<Cambio>()
    private val bufer = BuferNativo()
    private val logica = LogicaDelCampo(bufer) { cambios += it }

    @After
    fun suelta() = logica.soltar()

    private fun texto(l: LogicaDelCampo = logica): String? = l.conTexto { String(it) }

    private fun a(s: String) = s.toCharArray()

    @Test
    fun componerYConfirmarNoDuplica() {
        assertTrue(logica.componer(a("ca")))
        assertTrue(logica.componer(a("cañ")))
        assertEquals("cañ", texto())
        assertTrue(logica.confirmar(a("caña")))
        assertEquals("caña", texto())
        // Without a composition, the text is added.
        assertTrue(logica.confirmar(a("s")))
        assertEquals("cañas", texto())
        // The composition that ends stays; an empty one is erased.
        logica.componer(a("xy"))
        assertTrue(logica.terminar())
        logica.componer(a("z"))
        assertEquals("cañasxyz", texto())
        logica.componer(a(""))
        assertEquals("cañasxy", texto())
        logica.componer(a("w"))
        assertEquals("the composition does not swallow what was there", "cañasxyw", texto())
    }

    @Test
    fun retrocesoEnComposicion() {
        logica.confirmar(a("a"))
        logica.componer(a("b\uD83D\uDE00"))
        assertTrue(logica.retroceso())
        assertEquals("ab", texto())
        assertEquals("the composition goes on, written again", Cambio(antes = 4, anadidos = 1, borrados = 3, composicionDesde = 1, puntos = Cuenta(antes = 3, anadidos = 1, borrados = 2, desde = 1)), cambios.last())
        logica.componer(a("cd"))
        assertEquals("acd", texto())
        repeat(2) { logica.retroceso() }
        assertEquals("a", texto())
        assertEquals("and ends when nothing is left of it", -1, cambios.last().composicionDesde)
        logica.retroceso()
        assertEquals("", texto())
        cambios.clear()
        assertTrue("with nothing to delete, nothing happens", logica.retroceso())
        assertEquals(emptyList<Cambio>(), cambios)
    }

    @Test
    fun retrocesoBorraElParEntero() {
        logica.confirmar(a("x\uD83D\uDE00"))
        assertTrue(logica.retroceso())
        assertEquals("x", texto())
        logica.confirmar(a("n\u0303"))
        logica.retroceso()
        assertEquals("a mark is a code point of its own", "xn", texto())
        logica.confirmar(a("\uD83D"))
        logica.retroceso()
        assertEquals("xn", texto())
    }

    /** A physical key or a paste in the middle of a composition: it goes after it, not in its place. */
    @Test
    fun insertarNoSustituyeLaComposicion() {
        logica.confirmar(a("a"))
        logica.componer(a("bc"))
        val pegado = a("\u00F1d")
        assertTrue(logica.insertar(pegado))
        assertEquals("abcñd", texto())
        assertTrue(pegado.all { it == '\u0000' })
        assertEquals(Cambio(antes = 3, anadidos = 2, borrados = 0, composicionDesde = -1), cambios.last())
        logica.componer(a("e"))
        assertEquals("abcñde", texto())
        // What does not fit is refused whole.
        assertFalse(logica.insertar(CharArray(TOPE - 5) { 'x' }))
        assertEquals("abcñde", texto())
    }

    @Test
    fun borrarAlrededorBorraAntesDeLaComposicion() {
        logica.confirmar(a("ab"))
        logica.componer(a("cd"))
        // R16-15: as the platform, never the composition. Nothing is after the end.
        assertTrue(logica.borrarAlrededor(1, 5, enPuntos = false))
        assertEquals("acd", texto())
        assertEquals(Cambio(antes = 4, anadidos = 0, borrados = 1, composicionDesde = 1), cambios.last())
        logica.terminar()
        logica.vaciar()
        logica.confirmar(a("x\uD83D\uDE00"))
        // R16-16: half a pair is never left.
        assertTrue(logica.borrarAlrededor(1, 0, enPuntos = false))
        assertEquals("x", texto())
        assertFalse("a negative count", logica.borrarAlrededor(-1, 0, enPuntos = true))
        cambios.clear()
        assertTrue(logica.borrarAlrededor(0, 3, enPuntos = true))
        assertEquals(emptyList<Cambio>(), cambios)
        assertEquals("x", texto())
    }

    @Test
    fun seleccionarFueraDelFinalSeRechaza() {
        assertTrue(logica.seleccionar(0, 0))
        logica.confirmar(a("a\uD83D\uDE00"))
        cambios.clear()
        assertTrue(logica.seleccionar(3, 3))
        for ((desde, hasta) in listOf(0 to 0, 0 to 3, 3 to 0, 2 to 2, 4 to 4, -1 to -1, 3 to 4)) {
            assertFalse("$desde, $hasta", logica.seleccionar(desde, hasta))
        }
        assertEquals(emptyList<Cambio>(), cambios)
    }

    @Test
    fun lineaNuevaNoEscribe() {
        logica.componer(a("clave"))
        assertTrue(logica.lineaNueva())
        assertEquals("clave", texto())
        // The composition ended, so the next word does not take its place.
        logica.confirmar(a("s"))
        assertEquals("claves", texto())
        // DD-6: a line break that comes inside a text stays.
        logica.confirmar(a("\n"))
        assertEquals("claves\n", texto())
    }

    /** Focus 1 of the plan's review: the order of a keyboard that arrives late. */
    @Test
    fun trasSoltarTodoDevuelveFalse() {
        logica.confirmar(a("secreta"))
        cambios.clear()
        logica.soltar()
        logica.soltar()
        todoDevuelveFalse(logica)
        assertEquals(emptyList<Cambio>(), cambios)
        // The buffer was closed too, not only forgotten: its number is free.
        val abiertos = mutableListOf<BuferNativo>()
        try {
            repeat(32) { abiertos += BuferNativo() }
        } finally {
            abiertos.forEach { it.close() }
        }
    }

    private fun todoDevuelveFalse(l: LogicaDelCampo) {
        val tarde = listOf(a("tarde"), a("tarde"), a("tarde"))
        val ordenes = listOf<() -> Boolean>(
            { l.confirmar(tarde[0]) }, { l.componer(tarde[1]) }, { l.insertar(tarde[2]) }, l::terminar, { l.borrarAlrededor(1, 1, enPuntos = true) },
            { l.borrarAlrededor(1, 1, enPuntos = false) }, { l.seleccionar(0, 0) }, l::retroceso, l::lineaNueva,
        )
        for ((i, orden) in ordenes.withIndex()) assertFalse("$i", orden())
        for (t in tarde) assertTrue(t.all { it == '\u0000' })
        l.vaciar()
        assertNull(l.conTexto { it.size })
        assertNull(l.largo())
        assertNull(l.resumen())
    }

    @Test
    fun siNoCabeNoCambiaYNoAvisa() {
        assertTrue(logica.confirmar(CharArray(TOPE - 2) { 'a' }))
        assertTrue(logica.componer(a("bc")))
        cambios.clear()
        assertFalse(logica.componer(a("bcd")))
        assertFalse(logica.confirmar(a("bcd")))
        assertFalse(logica.confirmar(CharArray(TOPE + 1) { 'x' }))
        assertEquals(emptyList<Cambio>(), cambios)
        assertEquals("a".repeat(TOPE - 2) + "bc", texto())
        // What it had goes on: the composition is still the last two.
        assertTrue(logica.confirmar(a("de")))
        assertEquals("a".repeat(TOPE - 2) + "de", texto())
    }

    @Test
    fun cadaCambioDaSusCuentas() {
        logica.confirmar(a("abc"))
        logica.componer(a("d"))
        logica.componer(a("ef"))
        logica.terminar()
        logica.terminar()
        logica.retroceso()
        logica.vaciar()
        logica.vaciar()
        assertEquals(
            listOf(
                Cambio(0, 3, 0, -1), Cambio(3, 1, 0, 3), Cambio(4, 2, 1, 3), Cambio(5, 0, 0, -1),
                Cambio(5, 0, 1, -1), Cambio(4, 0, 4, -1),
            ),
            cambios,
        )
        assertEquals("where each change starts, for accessibility", listOf(0, 3, 3, 5, 4, 0), cambios.map { it.desde })
        assertEquals("and the length it leaves", listOf(3, 4, 5, 5, 4, 0), cambios.map { it.despues })
    }

    @Test
    fun elArrayQuedaACero() {
        val lleno = CharArray(TOPE + 1) { 'x' }
        val confirma = a("hola")
        val compone = a("hola")
        logica.confirmar(confirma)
        logica.componer(compone)
        logica.confirmar(lleno)
        for (t in listOf(confirma, compone, lleno)) assertTrue(t.all { it == '\u0000' })
        var visto = CharArray(0)
        assertEquals(8, logica.conTexto { visto = it; it.size })
        assertTrue("what is read to paint too", visto.size == 8 && visto.all { it == '\u0000' })
        try {
            logica.conTexto { visto = it; error("paint") }
        } catch (_: IllegalStateException) {
        }
        assertTrue("also if painting fails", visto.size == 8 && visto.all { it == '\u0000' })
    }

    private class Falla(private val base: BuferDelCampo) : BuferDelCampo by base {
        var con: Throwable? = null
        var cerrado = 0

        override fun confirmar(unidades: CharArray) = con?.let { throw it } ?: base.confirmar(unidades)

        override fun close() {
            cerrado++
            base.close()
        }
    }

    /** No failure of the core closes the app from a keyboard; after INTERNO the field is closed, and after another it goes on. */
    @Test
    fun unFalloDelNucleoNoSale() {
        val falla = Falla(BuferNativo())
        val avisos = mutableListOf<Cambio>()
        val l = LogicaDelCampo(falla) { avisos += it }
        for (e in listOf(OutOfMemoryError(), NucleoException(Codigo.ARGUMENTO_INVALIDO))) {
            falla.con = e
            val u = a("abc")
            assertFalse(l.confirmar(u))
            assertTrue(u.all { it == '\u0000' })
        }
        falla.con = null
        assertTrue(l.confirmar(a("sigue")))
        assertEquals("sigue", texto(l))
        assertEquals(0, falla.cerrado)
        falla.con = NucleoException(Codigo.INTERNO)
        assertFalse(l.confirmar(a("abc")))
        assertEquals(1, falla.cerrado)
        assertEquals(1, avisos.size)
        falla.con = null
        todoDevuelveFalse(l)
        l.soltar()
        assertEquals(1, falla.cerrado)
    }

    /** R19-1: a circle is what one Backspace takes away, so no deletion goes unseen; accessibility gets the same count. */
    @Test
    fun cadaRetrocesoQuitaUnCirculo() {
        for ((texto, cuentas) in listOf(
            "an\u0303" to listOf(3, 2, 1, 0),
            "\uD83D\uDC69\u200D\uD83D\uDCBB" to listOf(3, 2, 1, 0),
            "x\uD83D\uDE00" to listOf(2, 1, 0),
            "\uD83D" to listOf(1, 0),
        )) {
            for (compone in listOf(false, true)) {
                logica.vaciar()
                if (compone) logica.componer(a(texto)) else logica.confirmar(a(texto))
                val vistas = mutableListOf(logica.circulos())
                assertEquals(cuentas.first(), cambios.last().puntos.despues)
                while (logica.largo() != 0) {
                    assertTrue(logica.retroceso())
                    vistas += logica.circulos()
                    assertEquals("accessibility gets the same", logica.circulos(), cambios.last().puntos.despues)
                }
                assertEquals("composing: $compone", cuentas, vistas.toList())
            }
        }
    }

    @Test
    fun losPuntosDeCadaCambio() {
        logica.confirmar(a("\uD83D\uDE00b"))
        assertEquals(Cuenta(0, 2, 0, 0), cambios.last().puntos)
        logica.componer(a("\uD83D\uDE00"))
        assertEquals(Cuenta(2, 1, 0, 2), cambios.last().puntos)
        logica.componer(a("cd"))
        assertEquals(Cuenta(3, 2, 1, 2), cambios.last().puntos)
        logica.borrarAlrededor(1, 0, enPuntos = false)
        assertEquals("before the composition", Cuenta(4, 0, 1, 1), cambios.last().puntos)
        logica.terminar()
        assertEquals(Cuenta(3, 0, 0, 3), cambios.last().puntos)
        // Two halves that come apart make one: the count of the screen is the one that holds.
        logica.vaciar()
        logica.confirmar(a("\uD83D"))
        logica.confirmar(a("\uDE00"))
        assertEquals(1, logica.circulos())
        assertEquals(1, cambios.last().puntos.despues)
        logica.soltar()
        assertNull(logica.circulos())
    }

    /** H-1 of the review of tasks 0b.4 and 0b.5: what a new connection does first keeps what was being composed. */
    @Test
    fun unaConexionNuevaNoPierdeLaComposicion() {
        logica.confirmar(a("ab"))
        logica.componer(a("cd"))
        logica.terminar()
        logica.confirmar(a("e"))
        assertEquals("abcde", texto())
    }

    /** H-4: inside a batch the keyboard hears nothing; at the end, only how it ended. */
    @Test
    fun unLoteAvisaUnaVez() {
        val oidos = mutableListOf<Cambio>()
        val lote = LoteDeCambios { oidos += it }
        val (uno, dos, tres) = listOf(Cambio(0, 1, 0, 0), Cambio(1, 0, 0, -1), Cambio(1, 1, 0, 1))
        lote.cambia(uno)
        assertEquals(listOf(uno), oidos)
        lote.abre()
        lote.abre()
        lote.cambia(dos)
        lote.cambia(tres)
        assertTrue("still inside the outer one", lote.cierra())
        assertEquals(listOf(uno), oidos)
        assertFalse(lote.cierra())
        assertEquals(listOf(uno, tres), oidos)
        assertFalse("one too many", lote.cierra())
        lote.abre()
        assertFalse("nothing changed, nothing is said", lote.cierra())
        assertEquals(2, oidos.size)
        lote.abre()
        lote.cambia(dos)
        lote.olvida()
        lote.cambia(uno)
        assertEquals("a new connection starts outside of any", listOf(uno, tres, uno), oidos)
    }

    /** R16-15 and H-4: what a real keyboard does with the field is known by counting its orders, never by its text. */
    @Test
    fun cuentaLoQueHaceElTeclado() {
        assertEquals("0 0 0 0 0 0", logica.cuentas().joinToString(" "))
        logica.confirmar(a("ab"))
        logica.borrarAlrededor(1, 0, enPuntos = false)
        logica.retroceso()
        assertEquals("nothing of this is in a composition", "0 0 0 0 0 0", logica.cuentas().joinToString(" "))
        logica.componer(a("c"))
        logica.componer(a("cd"))
        logica.borrarAlrededor(1, 0, enPuntos = false)
        logica.borrarAlrededor(0, 1, enPuntos = false)
        logica.retroceso()
        logica.seleccionar(0, 0)
        logica.seleccionar(1, 1)
        logica.componer(a(""))
        assertEquals("two compositions written, one deletion, one Backspace, one selection refused", "2 1 1 1 0 0", logica.cuentas().joinToString(" "))
        // What a slide over the delete key may ask for: choose up to the end, and write nothing over it.
        logica.vaciar()
        logica.confirmar(a("casa"))
        assertFalse(logica.seleccionar(1, 4))
        assertFalse("a cursor in the middle, as over the space bar", logica.seleccionar(2, 2))
        logica.confirmar(a(""))
        logica.componer(a(""))
        assertEquals("casa", texto())
        assertEquals("two refused, one of them up to the end, and two empty texts", "0 0 0 2 1 2", logica.cuentas().joinToString(" "))
        assertEquals("each reading starts again", "0 0 0 0 0 0", logica.cuentas().joinToString(" "))
    }

    @Test
    fun conVerUnGrafemaCadaVez() {
        fun partes(s: String) = grafemas(s.toCharArray()).let { f -> f.indices.map { i -> s.substring(if (i == 0) 0 else f[i - 1], f[i]) } }
        assertEquals(emptyList<String>(), partes(""))
        assertEquals(listOf("a", "ñ", "o"), partes("año"))
        assertEquals("a mark goes with its letter", listOf("n\u0303", "o"), partes("n\u0303o"))
        assertEquals("and so does a selector", listOf("\u2764\uFE0F", "x"), partes("\u2764\uFE0Fx"))
        assertEquals("a pair is one", listOf("\uD83D\uDE00", "\uD83D\uDE00"), partes("\uD83D\uDE00\uD83D\uDE00"))
        assertEquals("a joiner joins", listOf("\uD83D\uDC69\u200D\uD83D\uDCBB", "a"), partes("\uD83D\uDC69\u200D\uD83D\uDCBBa"))
        assertEquals("lone surrogates, one each", listOf("\uD83D", "a", "\uDE00"), partes("\uD83Da\uDE00"))
        assertEquals("a mark on its own", listOf("\u0303", "a"), partes("\u0303a"))
        assertEquals(listOf("\u200D"), partes("\u200D"))
    }
}
