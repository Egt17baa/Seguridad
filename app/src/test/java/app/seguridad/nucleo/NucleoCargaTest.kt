// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.DEFAULT_KDF_MEMORY_KIB
import app.seguridad.crypto.KDF_NO_MEMORY_NOW
import app.seguridad.crypto.KDF_OUT_OF_MEMORY
import app.seguridad.crypto.KDF_PARAMS_INVALID
import app.seguridad.crypto.KdfParams
import app.seguridad.crypto.PASSWORD_NOT_TEXT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 3.0, part 1 (task 1.3): the facade loads the core lazily and once, without an `Application`, and turns each [Codigo]
 * into what Kotlin threw before (the table of «Restricciones» of part 1).
 */
class NucleoCargaTest {
    /** [Nucleo.conManejador]: the handle is released once, whatever happens, and what failed first is what comes out. */
    @Test
    fun elManejadorSeSueltaPaseLoQuePase() {
        val visto = mutableListOf<String>()
        fun <T> con(usar: (Long) -> T) = Nucleo.conManejador(crear = { visto += "crear"; 7L }, soltar = { visto += "soltar $it" }) { visto += "usar $it"; usar(it) }
        val entero = listOf("crear", "usar 7", "soltar 7")
        assertEquals("a", con { "a" })
        assertEquals(entero, visto)
        for (fallo in listOf(CryptoFailure("x"), OutOfMemoryError("y"))) {
            visto.clear()
            assertSame(fallo, runCatching { con { throw fallo } }.exceptionOrNull())
            assertEquals(entero, visto)
        }
        // Leaving the caller from inside the use (it is inline) releases it too, and one that was not made is not released.
        visto.clear()
        fun sale(): Int = Nucleo.conManejador({ 7L }, { visto += "soltar $it" }) { return 3 }
        assertEquals(3, sale())
        assertEquals(listOf("soltar 7"), visto)
        visto.clear()
        val fallo = CryptoFailure("z")
        assertSame(fallo, runCatching { Nucleo.conManejador({ throw fallo }, { visto += "soltar" }) { visto += "usar" } }.exceptionOrNull())
        assertEquals(emptyList<String>(), visto)
    }

    /**
     * In a child JVM, where nothing loaded the core before: the first call of the facade loads it (one attempt), and
     * the next calls, and [Nucleo.cargar] itself, do not load it again.
     */
    @Test
    fun laCargaEsPerezosaEIdempotente() {
        val java = File(System.getProperty("java.home"), "bin/java").path
        val pb = ProcessBuilder(
            java,
            "-cp", System.getProperty("java.class.path"),
            "-Djava.library.path=" + System.getProperty("java.library.path"),
            CargaEnOtroProceso::class.java.name,
        )
        pb.environment().remove("JAVA_TOOL_OPTIONS")
        pb.environment().remove("JDK_JAVA_OPTIONS")
        // AD-05 of the director's audit: the JVM also says «Picked up _JAVA_OPTIONS…» on stderr, which the child inherits.
        pb.environment().remove("_JAVA_OPTIONS")
        // m-4 of the review: one stream (stderr into stdout) to a file, so a full pipe never blocks the child, and the
        // time limit is waited for before reading anything.
        val salida = File.createTempFile("carga-en-otro-proceso", ".txt")
        try {
            pb.redirectErrorStream(true)
            pb.redirectOutput(salida)
            val p = pb.start()
            if (!p.waitFor(60, TimeUnit.SECONDS)) {
                p.destroyForcibly()
                fail("the child JVM did not end in 60 s")
            }
            val out = salida.readText()
            assertEquals("child: $out", 0, p.exitValue())
            assertEquals("antes 0, después de la primera llamada 1, al final 1", "0 1 1 OK", out.trim())
        } finally {
            salida.delete()
        }
    }

    private fun excepcion(codigo: Codigo) = NucleoException(codigo)

    private fun mensaje(t: Throwable): String? {
        assertTrue("$t is a CryptoFailure", t is CryptoFailure)
        return t.message
    }

    @Test
    fun traduceCadaCodigo() {
        val estandar = KdfParams()
        val alto = KdfParams(memoryKiB = DEFAULT_KDF_MEMORY_KIB * 2)
        val contextos = listOf(Nucleo.Contexto.AEAD, Nucleo.Contexto.OTRA, Nucleo.Contexto.Derivacion(estandar), Nucleo.Contexto.Derivacion(alto))
        val porDefecto = CryptoFailure().message
        for (c in contextos) {
            assertEquals(porDefecto, mensaje(Nucleo.traducir(excepcion(Codigo.AUTENTICACION), c)))
            assertEquals(PASSWORD_NOT_TEXT, mensaje(Nucleo.traducir(excepcion(Codigo.CONTRASENA_NO_ES_TEXTO), c)))
            assertEquals(KDF_PARAMS_INVALID, mensaje(Nucleo.traducir(excepcion(Codigo.KDF_PARAMETROS_INVALIDOS), c)))
            assertEquals(KDF_OUT_OF_MEMORY, mensaje(Nucleo.traducir(excepcion(Codigo.KDF_NO_CABE), c)))
            // INTERNO and BLOQUEADA have no row: the NucleoException itself, with no new text.
            // Nor do those of the formats, from 9 on: only their callers know their text.
            for (codigo in listOf(Codigo.INTERNO, Codigo.BLOQUEADA) + Codigo.entries.filter { it.valor > 8 }) {
                val e = excepcion(codigo)
                assertSame(e, Nucleo.traducir(e, c))
            }
        }
        // SIN_MEMORIA: kdfOutOfMemoryText(p) in a derivation, an OutOfMemoryError outside one.
        assertEquals(KDF_NO_MEMORY_NOW, mensaje(Nucleo.traducir(excepcion(Codigo.SIN_MEMORIA), Nucleo.Contexto.Derivacion(estandar))))
        assertEquals(KDF_OUT_OF_MEMORY, mensaje(Nucleo.traducir(excepcion(Codigo.SIN_MEMORIA), Nucleo.Contexto.Derivacion(alto))))
        for (c in listOf(Nucleo.Contexto.AEAD, Nucleo.Contexto.OTRA)) {
            assertTrue(Nucleo.traducir(excepcion(Codigo.SIN_MEMORIA), c) is OutOfMemoryError)
        }
        // Z2-1: the JVM's own error is the same failure, in a derivation and outside one.
        fun sinSitio(c: Nucleo.Contexto) = runCatching { Nucleo.llamar(c) { throw OutOfMemoryError("prueba") } }.exceptionOrNull()!!
        assertEquals(KDF_NO_MEMORY_NOW, mensaje(sinSitio(Nucleo.Contexto.Derivacion(estandar))))
        assertEquals(KDF_OUT_OF_MEMORY, mensaje(sinSitio(Nucleo.Contexto.Derivacion(alto))))
        for (c in listOf(Nucleo.Contexto.AEAD, Nucleo.Contexto.OTRA, Nucleo.Contexto.Formato({ alto }) { null })) assertTrue(sinSitio(c) is OutOfMemoryError)
        // ARGUMENTO_INVALIDO: CryptoFailure() in aead (a key of the wrong length), the NucleoException elsewhere.
        assertEquals(porDefecto, mensaje(Nucleo.traducir(excepcion(Codigo.ARGUMENTO_INVALIDO), Nucleo.Contexto.AEAD)))
        for (c in listOf(Nucleo.Contexto.OTRA, Nucleo.Contexto.Derivacion(estandar))) {
            val e = excepcion(Codigo.ARGUMENTO_INVALIDO)
            assertSame(e, Nucleo.traducir(e, c))
        }
    }

    /**
     * 3.0, part 2 (task 2.3): in a format, a code with a text of its caller is a CryptoFailure with it, whatever the code; one
     * without is the same as in OTRA, and those of the formats stay the NucleoException.
     */
    @Test
    fun traduceConElTextoDeCadaFormato() {
        for (codigo in Codigo.entries) {
            val e = excepcion(codigo)
            assertEquals("su texto", mensaje(Nucleo.traducir(e, Nucleo.Contexto.Formato({ KdfParams() }) { if (it == codigo) "su texto" else null })))
            val sinTexto = Nucleo.traducir(e, Nucleo.Contexto.Formato({ KdfParams() }) { null })
            val otra = Nucleo.traducir(e, Nucleo.Contexto.OTRA)
            if (codigo == Codigo.KDF_NO_CABE) continue // its text depends on the cost: elTextoDeKdfNoCabeEsElDeSuCoste
            assertEquals("$codigo", otra::class, sinTexto::class)
            assertEquals("$codigo", otra.message, sinTexto.message)
            if (codigo.valor > 8) assertSame(e, sinTexto)
        }
        // SIN_MEMORIA without a text is still an OutOfMemoryError, which the screens catch.
        assertTrue(Nucleo.traducir(excepcion(Codigo.SIN_MEMORIA), Nucleo.Contexto.Formato({ KdfParams() }) { null }) is OutOfMemoryError)
    }

    /**
     * M-3 of the review of task 2.3: a format says what running out of memory in its derivation says today, by its cost, without its
     * caller having to remember that code. Without a cost to read, the text that blames none.
     */
    @Test
    fun elTextoDeKdfNoCabeEsElDeSuCoste() {
        val e = excepcion(Codigo.KDF_NO_CABE)
        for ((coste, texto) in listOf(KdfParams(65_536, 3, 1) to KDF_NO_MEMORY_NOW, KdfParams(65_537, 3, 1) to KDF_OUT_OF_MEMORY, null to KDF_NO_MEMORY_NOW)) {
            assertEquals("$coste", texto, mensaje(Nucleo.traducir(e, Nucleo.Contexto.Formato({ coste }) { null })))
        }
        // The cost is only read when it is needed.
        Nucleo.traducir(excepcion(Codigo.AUTENTICACION), Nucleo.Contexto.Formato({ error("not needed") }) { null })
    }

    /** Through the bridge: a code thrown by Rust reaches [Nucleo.llamar] and comes out translated. */
    @Test
    fun llamarTraduceLoQueLanzaRust() {
        assertTrue(Nucleo.cargar())
        try {
            Nucleo.llamar(Nucleo.Contexto.OTRA) { NucleoNativo.probarError(2) }
            error("must throw")
        } catch (_: OutOfMemoryError) {
        }
        try {
            Nucleo.llamar(Nucleo.Contexto.AEAD) { NucleoNativo.probarError(4) }
            error("must throw")
        } catch (e: CryptoFailure) {
            assertEquals(CryptoFailure().message, e.message)
        }
        try {
            Nucleo.llamar(Nucleo.Contexto.OTRA) { NucleoNativo.probarError(3) }
            error("must throw")
        } catch (e: NucleoException) {
            assertEquals(Codigo.BLOQUEADA, e.codigo)
        }
    }
}

/** Run by [NucleoCargaTest.laCargaEsPerezosaEIdempotente] in a child JVM: never calls [Nucleo.cargar] before the facade. */
object CargaEnOtroProceso {
    @JvmStatic
    fun main(args: Array<String>) {
        val antes = Nucleo.intentosDeCarga
        val sha256 = Nucleo.resumen(2, "abc".toByteArray())
        val despues = Nucleo.intentosDeCarga
        repeat(3) { Nucleo.resumen(1, ByteArray(it)) }
        check(Nucleo.cargar())
        Nucleo.version()
        val alFinal = Nucleo.intentosDeCarga
        val bien = sha256.joinToString("") { "%02x".format(it) } == "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        println("$antes $despues $alFinal ${if (bien) "OK" else "MAL"}")
    }
}
