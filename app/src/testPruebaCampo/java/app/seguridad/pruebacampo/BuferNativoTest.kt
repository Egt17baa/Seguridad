// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.NucleoException
import app.seguridad.nucleo.NucleoNativo
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

/**
 * 3.0, part 0 bis (task 0b.3): the bridge of the test field, on the linux .so (cargoHost, features test-rng and
 * prueba-campo). What the core does with the text is tested in `nucleo/src/campo.rs`; this is what crosses and how it fails.
 */
class BuferNativoTest {
    private val bufer = BuferNativo()

    @After
    fun cierra() {
        NucleoNativo.probarReservaFalla(0)
        bufer.close()
    }

    private fun texto(b: BuferDelCampo = bufer): String {
        val destino = CharArray(b.largo(enPuntos = false))
        assertEquals(destino.size, b.leer(0, destino))
        return String(destino)
    }

    private fun codigo(f: () -> Unit): Codigo = assertThrows(NucleoException::class.java) { f() }.codigo

    private fun aCero(a: CharArray) = assertTrue("the array is wiped", a.all { it == '\u0000' })

    @Test
    fun escribeComponeYBorra() {
        bufer.confirmar("ab".toCharArray())
        bufer.componer("xy".toCharArray())
        bufer.componer("cd".toCharArray())
        assertEquals("abcd", texto())
        bufer.terminar()
        bufer.borrar(1, enPuntos = false)
        assertEquals("abc", texto())
        bufer.componer("\uD83D\uDE00".toCharArray())
        bufer.confirmar("\uD83D\uDE00".toCharArray())
        assertEquals(5, bufer.largo(enPuntos = false))
        assertEquals(4, bufer.largo(enPuntos = true))
        bufer.borrar(2, enPuntos = true)
        assertEquals("ab", texto())
        bufer.vaciar()
        assertEquals("", texto())
    }

    @Test
    fun elArrayQuedaACeroAunqueFalle() {
        val bien = "secreta".toCharArray()
        bufer.confirmar(bien)
        aCero(bien)
        // Too long: refused whole, before the copy is reserved. If the bridge reserved first, this would be out of memory.
        for (escribe in listOf(bufer::confirmar, bufer::componer)) {
            NucleoNativo.probarReservaFalla(1)
            val grande = CharArray(TOPE + 1) { 'x' }
            assertEquals(Codigo.ARGUMENTO_INVALIDO, codigo { escribe(grande) })
            aCero(grande)
            // No memory, with one that fits: the failure prepared above was still waiting.
            val cabe = "cabe".toCharArray()
            assertThrows(OutOfMemoryError::class.java) { escribe(cabe) }
            aCero(cabe)
        }
        assertEquals("a failure changes nothing", "secreta", texto())
        val casi = CharArray(TOPE - "secreta".length + 1) { 'x' }
        assertEquals(Codigo.ARGUMENTO_INVALIDO, codigo { bufer.confirmar(casi) })
        aCero(casi)
        bufer.confirmar(CharArray(TOPE - "secreta".length) { 'x' })
        assertEquals(TOPE, bufer.largo(enPuntos = false))
    }

    @Test
    fun trasCerrarDaArgumentoInvalido() {
        val otro = BuferNativo()
        val cerrado = BuferNativo()
        cerrado.confirmar("viejo".toCharArray())
        cerrado.close()
        cerrado.close() // Closing twice is fine.
        BuferNativo().use { nuevo ->
            nuevo.confirmar("nuevo".toCharArray())
            val tarde = "tarde".toCharArray()
            val ordenes = listOf<() -> Unit>(
                { cerrado.confirmar(tarde) }, { cerrado.componer("x".toCharArray()) }, { cerrado.terminar() },
                { cerrado.borrar(1, enPuntos = false) }, { cerrado.vaciar() }, { cerrado.largo(enPuntos = true) },
                { cerrado.leer(0, CharArray(1)) }, { cerrado.resumen() },
            )
            for ((i, orden) in ordenes.withIndex()) assertEquals("$i", Codigo.ARGUMENTO_INVALIDO, codigo(orden))
            aCero(tarde)
            assertEquals("a late order never reaches the next field", "nuevo", texto(nuevo))
        }
        assertEquals("", texto(otro))
        otro.close()
    }

    @Test
    fun resumenDeUnaClaveConocida() {
        bufer.confirmar("Año".toCharArray())
        val utf16le = byteArrayOf(0x41, 0x00, 0xF1.toByte(), 0x00, 0x6F, 0x00)
        assertArrayEquals(MessageDigest.getInstance("SHA-256").digest(utf16le), bufer.resumen())
        // A lone surrogate and a line break enter as they are.
        bufer.vaciar()
        bufer.confirmar("\uD83D\n".toCharArray())
        assertArrayEquals(MessageDigest.getInstance("SHA-256").digest(byteArrayOf(0x3D, 0xD8.toByte(), 0x0A, 0x00)), bufer.resumen())
    }

    @Test
    fun leerNoPasaDelDestino() {
        bufer.confirmar("abcdef".toCharArray())
        val corto = CharArray(3) { '-' }
        assertEquals(3, bufer.leer(1, corto))
        assertEquals("bcd", String(corto))
        val largo = CharArray(4) { '-' }
        assertEquals(2, bufer.leer(4, largo))
        assertEquals("only what there is", "ef--", String(largo))
        assertEquals(0, bufer.leer(6, largo))
        assertEquals(0, bufer.leer(0, CharArray(0)))
        for (fuera in listOf(7, -1, Int.MAX_VALUE, Int.MIN_VALUE)) assertEquals("$fuera", Codigo.ARGUMENTO_INVALIDO, codigo { bufer.leer(fuera, largo) })
        assertEquals("ef--", String(largo))
    }

    /** H-1 of the review of task 0b.3: painting the field reads it, so reading changes nothing, the composition included. */
    @Test
    fun leerNoCambiaElCampo() {
        bufer.confirmar("a".toCharArray())
        bufer.componer("ca".toCharArray())
        assertEquals("aca", texto())
        bufer.largo(enPuntos = true)
        bufer.resumen()
        bufer.componer("cañ".toCharArray())
        assertEquals("the composition was still open", "acañ", texto())

        bufer.vaciar()
        val lleno = CharArray(TOPE) { ('a'.code + it % 26).toChar() }
        bufer.confirmar(lleno.copyOf())
        repeat(2) { assertEquals(String(lleno), texto()) }
    }

    /** H-1: what is read is what is there: a lone surrogate, and half a pair at the end of a short array. */
    @Test
    fun leerNoArreglaLosSustitutos() {
        bufer.confirmar("\uD83D".toCharArray())
        assertEquals("\uD83D", texto())
        bufer.vaciar()
        bufer.confirmar("x\uD83D\uDE00".toCharArray())
        val corto = CharArray(2)
        assertEquals(2, bufer.leer(0, corto))
        assertEquals("x\uD83D", String(corto))
        assertEquals(1, bufer.leer(2, corto))
        assertEquals('\uDE00', corto[0])
    }

    @Test
    fun unBorradoNegativoSeRechaza() {
        bufer.confirmar("ab".toCharArray())
        for (enPuntos in listOf(true, false)) {
            assertEquals(Codigo.ARGUMENTO_INVALIDO, codigo { bufer.borrar(-1, enPuntos) })
        }
        assertEquals("ab", texto())
        bufer.borrar(Int.MAX_VALUE, enPuntos = false)
        assertEquals("", texto())
    }

    /** The review of task 0b.2: after INTERNO the text is still in memory, so the field is closed, once. */
    @Test
    fun trasInternoElCampoQuedaSoltado() {
        bufer.confirmar("secreta".toCharArray())
        assertEquals(Codigo.INTERNO, codigo { bufer.usar { NucleoNativo.probarPanico() } })
        assertEquals("the core has closed it", Codigo.ARGUMENTO_INVALIDO, codigo { texto() })
        bufer.close()
        // Any other error leaves it open.
        BuferNativo().use { otro ->
            otro.confirmar("sigue".toCharArray())
            codigo { otro.borrar(-1, enPuntos = false) }
            assertThrows(OutOfMemoryError::class.java) { otro.usar { NucleoNativo.probarError(2) } }
            assertEquals("sigue", texto(otro))
        }
    }

    /** 32 at once, all in the same table; closing one leaves room for another. H-6: not the error of a closed field. */
    @Test
    fun elCampo33SeRechaza() {
        val abiertos = mutableListOf<BuferNativo>()
        try {
            repeat(31) { abiertos += BuferNativo() }
            assertThrows(DemasiadosCampos::class.java) { abiertos += BuferNativo() }
            abiertos.removeAt(abiertos.lastIndex).close()
            abiertos += BuferNativo()
        } finally {
            abiertos.forEach { it.close() }
        }
    }
}
