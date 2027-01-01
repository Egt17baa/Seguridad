// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.medidas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The rules of «boveda3» (3.0, part 3, task 3.6) that its figures do not show. The measurement itself is run by hand. */
class MedidasTest {
    /** A fault of the oracle is written down and the rest goes on; one of the core, never: red. A lack of heap is an answer, in both. */
    @Test
    fun onlyTheOracleMayFail() {
        val antes = fallosDelOraculo.size
        for (cual in listOf("v2.1.2", "nucleo")) assertEquals(cual, NO_CABE, sinMedir(cual, "100 entradas, frio", "código 1; en «guardar»: java.lang.OutOfMemoryError: Java heap space"))
        assertEquals(antes, fallosDelOraculo.size)
        val fallo = "código 1; en «abrir»: javax.crypto.AEADBadTagException: Tag mismatch"
        assertEquals(SIN_MEDIR, sinMedir("v2.1.2", "100 entradas, frio", fallo))
        assertEquals("100 entradas, frio: $fallo", fallosDelOraculo.removeLast())
        val rojo = assertThrows(IllegalStateException::class.java) { sinMedir("nucleo", "100 entradas, frio", fallo) }
        assertTrue(rojo.message, fallo in rojo.message!!)
        assertEquals(antes, fallosDelOraculo.size)
    }

    /** M-1 of its review: without it, the AES of the 2.1.2 is measured cold in the rows called hot. */
    @Test
    fun theAesIsHotInTheHotRows() {
        val codigo = File("src/test/kotlin/app/seguridad/medidas/Medidas.kt").readText()
        val hijo = codigo.substringAfter("\nprivate fun hijoBoveda3(").substringBefore("\n}\n")
        val caliente = hijo.substringAfter("    if (modo == \"caliente\") {\n").substringBefore("\n    }\n")
        // In both, and a fault of the oracle while warming up is never taken for one of the core.
        assertEquals("        try { calentarElAesDeLaJvm() } catch (e: Throwable) { if (cual == \"v2.1.2\") throw e }", caliente.lines().first { "//" !in it })
        assertTrue("the 2.1.2 does not carry the core", "if (cual != \"v2.1.2\") check(Nucleo.cargar())" in hijo)
    }

    // From here, R94, with made-up figures.

    private fun proceso(ms: Double, ruido: Boolean = false) = Proceso(ruido, listOf(List(10) { ms }))

    private fun fila(viejo: Double, nuevo: Double, ruido: Boolean = false) = Fila(Lado(List(5) { proceso(viejo) }, false), Lado(List(5) { proceso(nuevo) }, ruido), 0)

    /** R94-4, 2: one slow process out of five does not move the row, and it is seen in it. */
    @Test
    fun oneSlowProcessDoesNotChangeTheRow() {
        val viejo = Lado(listOf(2.2, 2.0, 2.4, 2.1, 2.3).map(::proceso), false)
        val nuevo = Lado(listOf(2.2, 2.0, 90.0, 2.1, 2.3).map(::proceso), false)
        val fila = Fila(viejo, nuevo, 0)
        assertEquals(2.2, fila.viejo, 1e-9)
        assertEquals(2.2, fila.nuevo, 1e-9)
        assertEquals(
            "v2.1.2: 2.20 ms (medianas de 2.00 a 2.40; p95 2.40; 5 procesos, n = 50) | hoy: 2.20 ms (medianas de 2.00 a 90.00; p95 90.00; 5 procesos, n = 50) | hoy / v2.1.2: 1.00, +0.00 ms",
            "$fila",
        )
        // The median of each process, not that of all the samples: here that one would be 1.
        val desiguales = Lado(listOf(listOf(1.0, 1.0, 5.0, 5.0, 5.0), listOf(1.0, 1.0, 6.0, 6.0, 6.0), listOf(1.0, 1.0, 1.0, 1.0, 1.0)).map { Proceso(false, listOf(it)) }, false)
        assertEquals(5.0, Fila(desiguales, desiguales, 0).nuevo, 0.0)
    }

    /** R94-4, 1 and 3: by turns, five clean ones for each side; a noisy one is repeated, up to ten in all, and then the row says so. */
    @Test
    fun theProcessesGoByTurnsAndTheNoisyOnesAreRepeated() {
        val cuales = listOf("v2.1.2", "nucleo")
        val orden = mutableListOf<String>()
        val limpios = porTurnos(cuales) { orden += it; proceso(1.0) }
        assertEquals(List(5) { cuales }.flatten(), orden)
        for (c in cuales) assertEquals(5 to false, limpios[c]!!.let { it.procesos.size to it.ruido })

        orden.clear()
        // The first two of today's are noisy: seven of it, and their figures do not count.
        val dosConRuido = porTurnos(cuales) { c -> orden += c; if (c == "nucleo" && orden.count { it == c } <= 2) proceso(50.0, ruido = true) else proceso(1.0) }
        assertEquals(List(5) { cuales }.flatten() + listOf("nucleo", "nucleo"), orden)
        assertFalse(dosConRuido["nucleo"]!!.ruido)
        assertEquals(List(5) { 1.0 }, dosConRuido["nucleo"]!!.procesos.map { it.pasos[0][0] })

        orden.clear()
        val sinBastantes = porTurnos(cuales) { c -> orden += c; proceso(1.0, ruido = c == "nucleo" && orden.count { it == c } > 4) }
        assertEquals(10, orden.count { it == "nucleo" })
        assertEquals(10 to true, sinBastantes["nucleo"]!!.let { it.procesos.size to it.ruido })
        assertTrue("${Fila(sinBastantes["v2.1.2"]!!, sinBastantes["nucleo"]!!, 0)}".endsWith("CON RUIDO"))

        orden.clear()
        val falla = porTurnos(cuales) { orden += it; if (it == "v2.1.2") null else proceso(1.0) }
        assertNull(falla["v2.1.2"])
        assertEquals("the one that fails is not run again, and the other one is measured", listOf("v2.1.2") + List(5) { "nucleo" }, orden)
    }

    /** R94-5: kept by 1.10 or by 1 ms; passed only when it is more than both. */
    @Test
    fun theLimitIsKeptByTheRatioOrByOneMillisecond() {
        val limite = Limite(1.10, 1.0)
        assertFalse("+45 %, but 0.9 ms", limite.sePasa(fila(2.0, 2.9)))
        assertFalse("1 ms and no more", limite.sePasa(fila(2.0, 3.0)))
        assertTrue("+55 % and 1.1 ms", limite.sePasa(fila(2.0, 3.1)))
        assertFalse("10 ms, but 1.08", limite.sePasa(fila(125.0, 135.0)))
        assertTrue("1.12 and 15 ms", limite.sePasa(fila(125.0, 140.0)))
        val de24 = Limite(1.25, 0.0)
        assertFalse(de24.sePasa(fila(400.0, 500.0)))
        assertTrue(de24.sePasa(fila(400.0, 501.0)))
    }

    /** R94-4, 4: only passing it twice counts, both are kept, and a noisy row does not decide. */
    @Test
    fun aLimitCountsOnlyIfItIsPassedTwice() {
        val limite = Limite(1.10, 1.0)
        val (bien, mal) = fila(20.0, 21.0) to fila(20.0, 30.0)
        fun mide(vararg filas: Fila): Pair<Int, String> {
            var veces = 0
            val (primera, segunda) = hastaDosVeces(listOf(limite)) { listOf(filas[veces++]) }
            return veces to veredicto(limite, primera[0]!!, segunda?.get(0))
        }
        assertEquals(1 to "cumple", mide(bien, mal))
        assertEquals(2 to "SE PASA LAS DOS VECES", mide(mal, mal, bien))
        assertEquals(2 to "cumple: solo se pasa en la primera", mide(mal, bien, mal))
        assertEquals(1 to "CON RUIDO, no decide", mide(fila(20.0, 30.0, ruido = true), mal))
        assertEquals(2 to "se pasa en la primera y la segunda NO DECIDE", mide(mal, fila(20.0, 30.0, ruido = true)))
        assertEquals("without a limit it is not measured again", listOf(mal) to null, hastaDosVeces(listOf(null)) { listOf(mal) })
    }

    /** R94-5 and R94-7: the limit of each size, and 1 GiB only for the 24 MiB. */
    @Test
    fun eachSizeHasItsHeapAndItsLimits() {
        val sinLimite = List(4) { "null" }
        val deR94 = List(3) { "1.10 o 1 ms más" } + "null"
        assertEquals(
            listOf("100 entradas" to (256 to sinLimite), "1 000 entradas" to (256 to deR94), "10 000 entradas" to (256 to deR94), "24 MiB" to (1024 to listOf("1.25", "1.25", "null", "null"))),
            TAMANOS.map { t -> t.que to (t.monton to t.limites.map { "$it" }) },
        )
    }
}
