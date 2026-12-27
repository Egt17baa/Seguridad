// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 3.0, parte 3, M-1 de la revisión de la tarea 3.7: los guiones del emulador leen los textos de las fuentes de la app con
 * `texto_de NOMBRE archivo` (`comun.sh`), y si la constante ya no está, el guion solo falla en el emulador de la CI. Aquí se
 * comprueba que está cada una, con la misma forma que pide `constante` de `emulador.py`. Una llamada que esta lectura no
 * entienda es un fallo, no una que se salta.
 */
class ConstantesDeLosGuionesTest {
    private val raiz = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "scripts/emulador").isDirectory }

    private val asignacion = Regex("""^\s*(\w+)="([^"]*)"$""", RegexOption.MULTILINE)
    private val llamada = Regex("""\btexto_de (?!\(\))("\$\w+"|\w+) (?:"([^"]+)"|([\w./-]+\.kt)\b)""")
    private val variable = Regex("""\$(\w+)""")

    /** Los pares «constante, archivo» que pide [guion]; las llamadas que no se entienden, en [sinEntender]. */
    private fun pide(guion: String, sinEntender: MutableList<String>): List<Pair<String, String>> {
        val codigo = guion.lines().filterNot { it.trimStart().startsWith("#") }.joinToString("\n")
        val valores = asignacion.findAll(codigo).associate { it.groupValues[1] to it.groupValues[2] }
        fun ruta(t: String): String = generateSequence(t) { r -> variable.replace(r) { valores[it.groupValues[1]] ?: it.value }.takeIf { it != r } }.last()

        /** Las palabras del último `for` antes de [hasta] que da su valor a la variable [v], o a la de `read -r v … <<< "$otra"`. */
        fun vueltas(v: String, hasta: Int): List<String> {
            fun ultimo(r: String) = Regex(r).findAll(codigo.substring(0, hasta)).lastOrNull()?.groupValues?.get(1)
            ultimo("""\bfor $v in ([^;]+); do""")?.let { return it.split(" ") }
            val otra = ultimo("""\bread -r $v \w+ <<< "\$(\w+)"""") ?: return emptyList()
            val lista = ultimo("""\bfor $otra in ([^;]+); do""") ?: return emptyList()
            return Regex("\"([^\"]+)\"").findAll(lista).map { it.groupValues[1].substringBefore(' ') }.toList()
        }
        val pares = llamada.findAll(codigo).toList()
        if (Regex("""\btexto_de (?!\(\))""").findAll(codigo).count() != pares.size) sinEntender += "una llamada sin nombre o sin archivo"
        return pares.flatMap { m ->
            val nombre = m.groupValues[1]
            val archivo = m.groupValues[2] + m.groupValues[3]
            val nombres = if (nombre.startsWith("\"")) vueltas(nombre.trim('"', '$'), m.range.first) else listOf(nombre)
            if (nombres.isEmpty() || nombres.any { !Regex("[A-Z][A-Z0-9_]*").matches(it) } || '$' in ruta(archivo)) sinEntender += m.value
            nombres.map { it to ruta(archivo) }
        }
    }

    private fun esta(nombre: String, archivo: File) = archivo.isFile &&
        Regex("""^(?:\w+ )?const val ${Regex.escape(nombre)} =(?:\s*\+?\s*"(?:[^"\\$]|\\")*")+[ \t]*$""", RegexOption.MULTILINE).containsMatchIn(archivo.readText())

    @Test fun cadaConstanteQuePidenLosGuionesEsta() {
        val sinEntender = mutableListOf<String>()
        val pedidas = File(raiz, "scripts").walk().filter { it.isFile && it.extension == "sh" }.sortedBy { it.path }
            .flatMap { g -> pide(g.readText(), sinEntender).map { (n, a) -> Triple(g.name, n, a) } }.toList()
        assertEquals(emptyList<String>(), sinEntender)
        assertTrue("se leen las de los cinco guiones: $pedidas", pedidas.map { it.first }.toSet().containsAll(setOf("campo.sh", "comun.sh", "fa0-08.sh", "fa0-10.sh", "subida.sh")))
        assertEquals(emptyList<Triple<String, String, String>>(), pedidas.filterNot { (_, n, a) -> esta(n, File(raiz, a)) })
    }

    @Test fun entiendeLasFormasDeLosGuiones() {
        val sinEntender = mutableListOf<String>()
        val guion = """
            # texto_de NO_CUENTA "x.kt"
            f="a/b"
            for n in 1 2 3; do echo; done
            w="${'$'}(texto_de CERO d/F.kt)"
            g="${'$'}f/C.kt"
            x="${'$'}(texto_de UNO "${'$'}g")"
            y="${'$'}(for n in DOS TRES; do texto_de "${'$'}n" "${'$'}f/D.kt"; done)"
            for modo in "CUATRO 6" "CINCO 11"; do
                read -r nombre senal <<< "${'$'}modo"
                z="${'$'}(texto_de "${'$'}nombre" "E.kt")"
            done
        """.trimIndent()
        assertEquals(listOf("CERO" to "d/F.kt", "UNO" to "a/b/C.kt", "DOS" to "a/b/D.kt", "TRES" to "a/b/D.kt", "CUATRO" to "E.kt", "CINCO" to "E.kt"), pide(guion, sinEntender))
        assertEquals(emptyList<String>(), sinEntender)
        for (raro in listOf("texto_de \"\$nadie\" \"a.kt\"", "texto_de UNO \"\$nadie/a.kt\"", "texto_de UNO a.txt", "texto_de UNO")) {
            val no = mutableListOf<String>()
            pide(raro, no)
            assertTrue(raro, no.isNotEmpty())
        }
    }
}
