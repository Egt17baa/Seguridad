// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import app.seguridad.crypto.CryptoFailure
import app.seguridad.vault.HISTORY_TOO_BIG
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 3.0, part 3 (from the review of task 3.10, 6): the text of the limit of the vault that the core names with a number. */
class LimiteDelNucleoTest {
    private val repo = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "nucleo/src").isDirectory }

    /** `Limite` of limites.rs: each number, and the constant of VaultLimits.kt that its comment names. */
    private val enRust = Regex("""/// `(\w+)`[^\n]*\n\s*\w+ = (\d+),""")
        .findAll(File(repo, "nucleo/src/boveda/limites.rs").readText().substringAfter("pub(crate) enum Limite {").substringBefore("\n}"))
        .associate { it.groupValues[2].toLong() to it.groupValues[1] }

    /** The text of each constant of VaultLimits.kt. */
    private val textos = Regex("""(?m)^const val (\w+) = "([^"]*)"$""")
        .findAll(File(repo, "app/src/main/java/app/seguridad/vault/VaultLimits.kt").readText()).associate { it.groupValues[1] to it.groupValues[2] }

    private fun sale(codigo: Codigo, detalle: Long) = NucleoException(codigo).let { it to Nucleo.conSuLimite(it, detalle) }

    @Test
    fun cadaNumeroDaSuTexto() {
        assertEquals((1L..13L).toSet() - 6L, enRust.keys)
        for ((numero, constante) in enRust) {
            val (_, fallo) = sale(Codigo.NO_CABE, numero)
            assertTrue("$numero: $fallo", fallo is CryptoFailure)
            assertEquals("$numero", textos.getValue(constante), fallo.message)
        }
    }

    /** The 6 is the history's, which the core cuts before it looks at anything: if it comes, something is wrong inside. */
    @Test
    fun otroNumeroEsUnErrorInterno() {
        for (numero in listOf(0L, 6L, 14L, -1L, 29L, (1L shl 32) + 1, Long.MAX_VALUE, Long.MIN_VALUE)) {
            val (_, fallo) = sale(Codigo.NO_CABE, numero)
            assertEquals("$numero", Codigo.INTERNO, (fallo as NucleoException).codigo)
        }
        assertTrue("its text is still that of the 2.1.2", textos.getValue("HISTORY_TOO_BIG") == HISTORY_TOO_BIG)
    }

    @Test
    fun conOtroCodigoElNumeroNoDiceNada() {
        for (codigo in Codigo.entries - Codigo.NO_CABE) for (numero in 0L..14L) {
            val (entra, fallo) = sale(codigo, numero)
            assertSame("$codigo, $numero", entra, fallo)
        }
    }
}
