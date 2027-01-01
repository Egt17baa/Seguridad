// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.medidas

import org.junit.Assert.assertEquals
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
}
