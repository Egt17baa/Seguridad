// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.canario

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.text.Collator
import java.util.Locale

/** 3.0, parte 3, tarea 3.6, paso 1: qué se ordena, cómo se escribe, y que las listas guardadas son de estos títulos y estos hosts. */
class ListasDeOrdenTest {
    private val orden = File("src/test/resources/orden")
    private val apis = listOf("api33", "api36")

    private fun texto(hex: String): String {
        assertTrue(hex, Regex("([0-9a-f]{4})+").matches(hex))
        return hex.chunked(4).map { it.toInt(16).toChar() }.toCharArray().concatToString()
    }

    /** Las dos listas del archivo [api], cada una por su línea de cabecera. */
    private fun listas(api: String): Map<String, List<List<String>>> {
        val lineas = File(orden, "$api.txt").readText().removeSuffix("\n").lines()
        val donde = listOf(DE_LA_LISTA, DE_LOS_CONTACTOS).map { lineas.indexOf(it) }
        assertEquals("$api: $donde", 0, donde[0])
        assertTrue("$api: $donde", donde[1] > 0)
        return mapOf(DE_LA_LISTA to lineas.subList(1, donde[1]), DE_LOS_CONTACTOS to lineas.drop(donde[1] + 1)).mapValues { (_, l) -> l.map { it.split(' ') } }
    }

    @Test
    fun losTitulosSonLosQuePideElPlan() {
        val t = titulos()
        assertTrue("${t.size}", t.size in 4500..5500)
        assertEquals(t.size, t.toSet().size)
        assertTrue(t.none { it.isEmpty() })
        for (uno in listOf("ñ", "n\u0303", "ch", "ll", "l·l", "ŀl", "É".lowercase(), "é", "e\u0301", "7", " ", "a b", "-", "€", "ω", "ж", "🔑", "👩‍💻", "\uD800", "\u0301a")) assertTrue(uno, uno in t)
        // Un hueco de Unicode daría dos órdenes según la versión, y no diría nada.
        assertEquals(emptyList<String>(), t.filter { s -> s.codePoints().anyMatch { Character.getType(it) == Character.UNASSIGNED.toInt() } }.map(::hex))
    }

    @Test
    fun losHostsSonLosQuePideElPlan() {
        val h = hosts()
        assertTrue("${h.size}", h.size in 450..600)
        assertEquals(h.size, h.toSet().size)
        for (uno in listOf("", "españa.example", "xn--espaa-rta.example", "例え.テスト", "127.0.0.1", "https://[::1]")) assertTrue(uno, uno in h)
    }

    /** Un grupo por línea, en orden, y dentro por su valor; los empates son los del comparador, no los del texto. */
    @Test
    fun unaLineaPorGrupoDeEmpatados() {
        val es = Collator.getInstance(Locale.forLanguageTag("es-ES")).apply { strength = Collator.PRIMARY }
        assertEquals(listOf("0041 0061 00e1", "0062", "0063"), enOrden(listOf("c", "á", "b", "a", "A"), es) { it })
        // Se ordena por lo que da `como`, y se escribe el título.
        assertEquals(listOf("0063", "0062", "0061"), enOrden(listOf("a", "b", "c"), es) { ('a'.code + 'c'.code - it[0].code).toChar().toString() })
        assertEquals("d83dde00", hex("😀"))
        assertEquals("d800", hex("\uD800"))
    }

    @Test
    fun lasListasGuardadasSonDeEstosTitulos() {
        val estos = titulos().map(::hex).sorted()
        for (api in apis) for ((cual, grupos) in listas(api)) {
            assertEquals("$api, $cual", estos, grupos.flatten().sorted())
            for (g in grupos) assertEquals("$api, $cual", g.sorted(), g)
            // Un orden de verdad: ni un solo grupo ni ningún empate, y las letras en su sitio.
            val sitio = grupos.flatMapIndexed { i, g -> g.map { texto(it) to i } }.toMap()
            assertEquals("$api, $cual", 1, listOf("a", "A", "á", "a\u0301").map(sitio::getValue).toSet().size)
            for ((antes, despues) in listOf("n", "nz", "ñ", "ña", "o").zipWithNext() + listOf("9" to "a", "z" to "α", "ch" to "ci", "cz" to "d", "lla" to "lm")) {
                assertTrue("$api, $cual: $antes, $despues", sitio.getValue(antes) < sitio.getValue(despues))
            }
        }
    }

    @Test
    fun losHostsGuardadosSonDeEstosEnlaces() {
        for (api in apis) {
            val filas = File(orden, "hosts-$api.txt").readText().removeSuffix("\n").lines().map { it.split('\t') }
            assertTrue(api, filas.all { it.size == 2 })
            assertEquals(api, hosts().map(::hex), filas.map { it[0] })
            val lee = filas.associate { (de, a) -> (if (de.isEmpty()) "" else texto(de)) to a.takeIf { it != "-" }?.let(::texto) }
            assertEquals(api, null, lee.getValue(""))
            assertEquals(api, "foro.example", lee.getValue("https://ana:clave@foro.example"))
            assertEquals(api, "españa.example", lee.getValue("www.xn--espaa-rta.example"))
            assertEquals(api, "127.0.0.1", lee.getValue("0x7f.1"))
        }
    }
}
