// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebaabort

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/** 3.0, part 3, task 3.5, step 5 (CS-1): the program that fa0-10.sh runs on ART, here in a JVM of its own with 64 MB. */
class ResultadoSinSitioTest {
    @Test
    fun sinSitioDiceSinMemoria() {
        val nucleo = System.getProperty("java.library.path")!!.split(File.pathSeparator)
            .map { File(it, System.mapLibraryName("clavero_nucleo")) }.first { it.isFile }
        val p = ProcessBuilder(
            File(System.getProperty("java.home"), "bin/java").path, "-Xmx64m", "-XX:+UseSerialGC",
            "-cp", System.getProperty("java.class.path"), ResultadoSinSitio::class.java.name, nucleo.path,
        ).redirectErrorStream(true).start()
        val sale = p.inputStream.readBytes().decodeToString()
        assertTrue(p.waitFor(60, TimeUnit.SECONDS))
        assertEquals("child: $sale", 0, p.exitValue())
        assertEquals(listOf(SIN_SITIO_BIEN, potenciasDeDiez()), sale.trim().lines().takeLast(2))
    }

    /** R73, 7: what fa0-10.sh writes down of `10.0.pow(n)`. */
    @Test
    fun lasPotenciasDeDiez() {
        assertEquals("Potencias de diez: las 37, iguales que su literal.", potenciasDeDiez { "1e$it".toDouble() })
        assertEquals(
            "Potencias de diez: 2 de 37, distintas: -18 da 3c32725dd1d243ad, 18 da 43abc16d674ec801.",
            potenciasDeDiez { n -> "1e$n".toDouble().let { if (n in listOf(-18, 18)) Double.fromBits(it.toRawBits() + 1) else it } },
        )
        // A real one: the JVM has another `pow`, and three of its powers are not the literal.
        val otra = potenciasDeDiez { StrictMath.pow(10.0, it.toDouble()) }
        assertTrue(otra, Regex("Potencias de diez: 3 de 37, distintas: -17 da [0-9a-f]{16}, -11 da [0-9a-f]{16}, -5 da [0-9a-f]{16}\\.").matches(otra))
    }
}
