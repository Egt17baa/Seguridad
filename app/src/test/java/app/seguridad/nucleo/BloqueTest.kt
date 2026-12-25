// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import app.seguridad.nucleo.Bloque.Parte
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** 3.0, parte 3, tarea 3.8: el lado de Kotlin del bloque. No usa el núcleo; el otro lado es `nucleo/src/bloque.rs`. */
class BloqueTest {
    /** El mismo que `el_ejemplo_de_los_dos_lados`, en Rust: unos bytes, un texto con un sustituto suelto, dos números y nada. */
    private val ejemplo = ("04000000" + "03000000010203" + "0600000061003dd8e900" + "10000000ffffffffffffffff0000000000000080" + "00000000").hexToByteArray()

    private fun mal(codigo: Codigo = Codigo.ARGUMENTO_INVALIDO, que: () -> Unit) =
        assertEquals(codigo, assertThrows(NucleoException::class.java) { que() }.codigo)

    @Test fun elEjemploDeLosDosLados() {
        val suelto = "a\uD83Dé"
        val bytes = byteArrayOf(1, 2, 3)
        val numeros = longArrayOf(-1, Long.MIN_VALUE)
        for (texto in listOf(Parte.texto(suelto), Parte.texto(suelto.toCharArray()), Parte.texto(StringBuilder(suelto)))) {
            assertArrayEquals(ejemplo, Bloque.escribir(Parte.bytes(bytes), texto, Parte.numeros(numeros), Parte.bytes(ByteArray(0))))
        }
        val (b, t, n, nada) = Bloque.leer(ejemplo, 4)
        // Dos veces: leer una parte no la gasta.
        repeat(2) {
            assertArrayEquals(bytes, Bloque.bytes(b))
            assertEquals(suelto, Bloque.texto(t))
            assertArrayEquals(suelto.toCharArray(), Bloque.letras(t))
            assertArrayEquals(numeros, Bloque.numeros(n))
            assertEquals("", Bloque.texto(nada))
        }
        // Tres bytes no son ni letras ni números.
        mal { Bloque.texto(b) }
        mal { Bloque.letras(b) }
        mal { Bloque.numeros(b) }
    }

    @Test fun sinPartes() {
        assertArrayEquals(ByteArray(4), Bloque.escribir())
        assertEquals(0, Bloque.leer(ByteArray(4), 0).size)
    }

    /** Todas las unidades de 16 bits, sueltas y en su orden, van y vuelven iguales. */
    @Test fun cualquierTexto() {
        val todas = CharArray(1 shl 16) { it.toChar() }
        val (parte) = Bloque.leer(Bloque.escribir(Parte.texto(todas)), 1)
        assertArrayEquals(todas, Bloque.letras(parte))
        assertEquals(String(todas), Bloque.texto(parte))
    }

    /** Cortado por cualquier sitio, con un byte de más, con otro número de partes o con un largo que miente. */
    @Test fun elQueNoCuadra() {
        for (n in ejemplo.indices) mal { Bloque.leer(ejemplo.copyOf(n), 4) }
        mal { Bloque.leer(ejemplo + 0.toByte(), 4) }
        for (cuantas in listOf(-1, 0, 3, 5, Int.MAX_VALUE)) mal { Bloque.leer(ejemplo, cuantas) }
        for ((donde, valor) in listOf(0 to 3, 0 to 5, 3 to 0x80, 4 to 2, 4 to 4, 7 to 0xFF)) {
            mal { Bloque.leer(ejemplo.copyOf().also { it[donde] = valor.toByte() }, 4) }
        }
        // Un número de partes enorme no reserva nada por él.
        mal { Bloque.leer(ByteArray(8) { -1 }, -1) }
        mal { Bloque.leer(ByteArray(4) { -1 }, -1) }
        mal { Bloque.leer(byteArrayOf(-1, -1, -1, 0x7F), Int.MAX_VALUE) }
    }

    /** Un texto que cambia entre crear su parte y escribirla: nunca sale un bloque con ceros de más ni con las partes corridas. */
    @Test fun elTextoQueCambiaDeLargo() {
        for (ahora in listOf("h", "hola y más")) for (otras in listOf(emptyArray(), arrayOf(Parte.numeros(longArrayOf(1, 2))))) {
            val texto = StringBuilder("hola")
            val parte = Parte.texto(texto)
            texto.setLength(0)
            texto.append(ahora)
            mal { Bloque.escribir(parte, *otras) }
        }
    }

    /** Lo que no cabe se dice antes de reservar. Cuatro partes que son la misma no gastan memoria. */
    @Test fun elQueNoCabe() {
        val parte = Parte.numeros(LongArray(1 shl 23))
        mal(Codigo.DEMASIADO_GRANDE) { Bloque.escribir(*Array(32) { parte }) }
    }
}
