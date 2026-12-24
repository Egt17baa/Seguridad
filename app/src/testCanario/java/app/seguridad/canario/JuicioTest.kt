// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.canario

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0, parte 3, tarea 3.4: qué da por bueno el recorrido del canario. Se ejecuta con `:app:testCanarioUnitTest`. */
class JuicioTest {
    private fun informe(vararg lineas: String) = leerInforme((lineas.toList() + "leido 4096 0 7").joinToString("\n", postfix = "\n").toByteArray())
    private val dos = parejas(intArrayOf(3, 1, 3, 2))

    @Test
    fun cadaAgujaTieneSuNumero() {
        assertEquals(AGUJAS.size, AGUJAS.map { it.numero }.toSet().size)
        assertEquals(AGUJAS.size, AGUJAS.map { it.nombre }.toSet().size)
        assertEquals(listOf(1, 2), listOf(KEK.numero, CLAVE_DE_LOS_DATOS.numero))
        // Dos entradas enteras y la identidad no se enseñan nunca.
        assertEquals(2 * Campo.entries.size + 2, AGUJAS.count { it.nuncaMostrada })
        assertTrue(Campo.entries.none { aguja(0, it).nuncaMostrada })
    }

    @Test
    fun sinSuFinalUnInformeNoVale() {
        val i = informe("3 1 n scudo:primary v 0 2", "3 2 p principal - 1 1")
        assertEquals(Hallazgo(3, 1, 'n', "scudo:primary", 'v', false, 2), i.hallazgos[0])
        assertEquals(Triple(4096L, 0L, 7L), Triple(i.leido, i.sinLeer, i.sucesos))
        for (malo in listOf("", "3 1 n x v 0 2\n", "leido 0 0 0\n", "leido 9 0\n", "3 1 q x v 0 2\nleido 9 0 0\n", "3 1 n x v 0\nleido 9 0 0\n")) {
            assertThrows(malo, IllegalArgumentException::class.java) { leerInforme(malo.toByteArray()) }
        }
    }

    /** Lo que no se ha podido leer se dice, y dónde: ahí no se sabe si hay algo. */
    @Test
    fun loQueNoSeLeeSeDice() {
        val i = leerInforme("3 1 n x v 0 2\nsinleer goldfish 8192\nsinleer - 1024\nleido 4096 9216 7\n".toByteArray())
        assertEquals(listOf("goldfish" to 8192L, "-" to 1024L), i.zonasSinLeer)
        assertEquals("Paso: nativas 2. Leídos 4 KiB; sin poder leer, 9 KiB (goldfish, 8 KiB; -, 1 KiB); el núcleo ha dado y soltado 7 bloques.", lineas("Paso", i)[0])
        // Las partes tienen que sumar el total.
        assertThrows(IllegalArgumentException::class.java) { leerInforme("sinleer x 1\nleido 4096 2 7\n".toByteArray()) }
    }

    @Test
    fun unaAgujaSinApuntarSeDice() {
        val todas = AGUJAS.map { it.numero to 0 }
        assertEquals(emptyList<Aguja>(), agujasQueFaltan(todas))
        assertEquals(listOf(KEK), agujasQueFaltan(todas.filter { it.first != 1 }))
        assertEquals(AGUJAS, agujasQueFaltan(emptyList()))
    }

    /** El control tiene que ser de esa forma, en esa zona, y ser un control: una fuga no lo suple. */
    @Test
    fun cadaPatronTieneSuControl() {
        assertEquals(emptyList<Any>(), controlesQueFaltan(dos, informe("3 1 n x v 1 1", "3 2 n x v 1 1"), 'n'))
        assertEquals(listOf(3 to 2), controlesQueFaltan(dos, informe("3 1 n x v 1 1", "3 2 n x v 0 1"), 'n'))
        assertEquals(listOf(3 to 2), controlesQueFaltan(dos, informe("3 1 n x v 1 1", "3 2 p x v 1 1"), 'n'))
        assertEquals(dos, controlesQueFaltan(dos, informe(), 'j'))
    }

    @Test
    fun leerMasVecesNoPuedeSubirLaCuenta() {
        val antes = informe("7 0 n x - 0 2", "7 0 j y - 0 1", "3 1 n x - 0 1")
        assertEquals(emptyList<String>(), contamina(antes, informe("7 0 n x - 0 1", "7 0 n z s 0 1", "3 1 n x - 0 9")))
        // Que baje en un sitio no tapa que suba en otro.
        assertEquals(listOf("semilla de la identidad, en bytes, pilas: de 0 a 1"), contamina(antes, informe("7 0 p x - 0 1")))
        assertEquals(1, contamina(antes, informe("7 0 j y - 0 2")).size)
    }

    @Test
    fun losVeredictos() {
        val i = informe("3 1 n x v 0 2", "20 1 n x v 0 3", "20 1 h hprof - 0 4", "10 1 h hprof - 0 5", "3 1 n x v 1 6")
        assertEquals(listOf("al bloquear: 5 copias de 2 agujas"), fugas("al bloquear", i, "np"))
        assertEquals(listOf("el volcado: 4 copias de 1 agujas"), fugas("el volcado", i, "h") { it.nuncaMostrada })
        assertEquals(emptyList<String>(), fugas("al bloquear", informe("3 1 n x v 1 6", "3 1 j x - 0 6"), "np"))
        assertEquals("VEREDICTO java: BIEN", veredicto("java", emptyList()))
        assertEquals("VEREDICTO java: MAL. a; b", veredicto("java", listOf("a", "b")))
        val texto = lineas("Paso 1", i)
        assertEquals("Paso 1: nativas 5, volcado de Java 9. Leídos 4 KiB; sin poder leer, 0 KiB; el núcleo ha dado y soltado 7 bloques.", texto[0])
        assertTrue(texto.toString(), "  contraseña maestra: nativas 2 (x, bloque vivo del núcleo)" in texto)
    }
}
