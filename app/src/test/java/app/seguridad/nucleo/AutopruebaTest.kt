// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 3.0, part 1, task 1.8: the known-answer self-test of the core (Ruling R-C of the director's audit,
 * `nucleo/src/prim/autoprueba.rs`). It runs once, when the core loads ([Nucleo.cargar]), off the main thread
 * ([app.seguridad.SeguridadApp]); if it fails, the core does not count as loaded, the app shows only the core's failure
 * screen ([textoSinNucleo]: NUCLEO_NO_CARGA on a phone whose ABI has a .so) and nothing is created or touched.
 */
class AutopruebaTest {
    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, "nucleo/Cargo.toml").isFile }

    /** The number of cases of the self-test (`CASOS` in `nucleo/src/prim/autoprueba.rs`): one per primitive. */
    private val casos = 19

    @Test
    fun pasaConElNucleoDeVerdad() {
        assertTrue(Nucleo.cargar())
        NucleoNativo.autoprueba()
        assertEquals(0, NucleoNativo.probarAutoprueba(-1))
    }

    /** Each case is really compared: with its expected value changed by one bit, the self-test fails with INTERNO. */
    @Test
    fun cadaCasoCuenta() {
        assertTrue(Nucleo.cargar())
        for (i in 0 until casos) {
            assertEquals("case $i", Codigo.INTERNO.valor, NucleoNativo.probarAutoprueba(i))
        }
        assertEquals("no case $casos", 0, NucleoNativo.probarAutoprueba(casos))
    }

    /** The decision of [Nucleo.cargar]: a .so that loads and a self-test that passes; anything else is false. */
    @Test
    fun laCargaExigeLaAutoprueba() {
        assertTrue(Nucleo.decidirCarga(cargarSo = {}, autoprueba = {}))
        assertFalse(Nucleo.decidirCarga(cargarSo = {}, autoprueba = { throw NucleoException(Codigo.INTERNO) }))
        assertFalse(Nucleo.decidirCarga(cargarSo = {}, autoprueba = { throw UnsatisfiedLinkError("autoprueba") }))
        var probada = false
        assertFalse(Nucleo.decidirCarga(cargarSo = { throw UnsatisfiedLinkError("no .so") }, autoprueba = { probada = true }))
        assertFalse("without the .so the self-test is never called", probada)
        assertFalse(Nucleo.decidirCarga(cargarSo = { throw SecurityException("no") }, autoprueba = {}))
    }

    /**
     * Forcing the failure in the real .so, in a child JVM (nothing loaded the core there before): with one case broken
     * ([NucleoNativo.probarRomperAutoprueba], only with test-rng), [Nucleo.cargar] is false, stays false without loading
     * again, and every call of the facade is INTERNO: nothing is encrypted, derived or digested by a core that failed.
     */
    @Test
    fun siFallaNadaPasaPorElNucleo() {
        val java = File(System.getProperty("java.home"), "bin/java").path
        val pb = ProcessBuilder(
            java,
            "-cp", System.getProperty("java.class.path"),
            "-Djava.library.path=" + System.getProperty("java.library.path"),
            AutopruebaRotaEnOtroProceso::class.java.name,
        )
        pb.environment().remove("JAVA_TOOL_OPTIONS")
        pb.environment().remove("JDK_JAVA_OPTIONS")
        pb.environment().remove("_JAVA_OPTIONS")
        val salida = File.createTempFile("autoprueba-rota", ".txt")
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
            assertEquals("false false 1 INTERNO INTERNO INTERNO", out.trim())
        } finally {
            salida.delete()
        }
    }

    /**
     * Where it runs: [Nucleo.cargar] runs the self-test right after `System.loadLibrary`, and the app calls it off the
     * main thread before it creates anything (the main thread waits for it, as it waits for the settings).
     */
    @Test
    fun correAlCargarYFueraDelHiloPrincipal() {
        val nucleo = File(repo, "app/src/main/java/app/seguridad/nucleo/Nucleo.kt").readText()
        val cargar = nucleo.substringAfter("fun cargar(): Boolean").substringBefore("\n    }\n")
        assertTrue("cargar loads the .so and runs the self-test", "System.loadLibrary(\"clavero_nucleo\")" in cargar && "NucleoNativo.autoprueba()" in cargar)
        val app = File(repo, "app/src/main/java/app/seguridad/SeguridadApp.kt").readText()
        val onCreate = app.substringAfter("override fun onCreate()")
        assertTrue(
            "SeguridadApp loads the core (and runs the self-test) off the main thread",
            "nucleoListo = runBlocking(Dispatchers.Default) { Nucleo.cargar() }" in onCreate,
        )
        assertTrue("before anything else", onCreate.indexOf("Nucleo.cargar()") < onCreate.indexOf("container"))
        // The failure screen says NUCLEO_NO_CARGA on a phone whose processor has a .so: no new text (point 2 of the
        // director's «Textos para el Abogado»).
        assertEquals(NUCLEO_NO_CARGA, textoSinNucleo(listOf("arm64-v8a")))
    }
}

/** Run by [AutopruebaTest.siFallaNadaPasaPorElNucleo] in a child JVM. */
object AutopruebaRotaEnOtroProceso {
    @JvmStatic
    fun main(args: Array<String>) {
        // Loaded by hand first, only to break one case before the facade's first load (loadLibrary is idempotent).
        System.loadLibrary("clavero_nucleo")
        NucleoNativo.probarRomperAutoprueba(3)
        val primera = Nucleo.cargar()
        val segunda = Nucleo.cargar()
        fun codigo(f: () -> Unit): String = try {
            f()
            "SIN-EXCEPCION"
        } catch (e: NucleoException) {
            e.codigo.name
        }
        val aead = codigo { Nucleo.aead(1, true, ByteArray(32), ByteArray(12), ByteArray(0), ByteArray(1)) }
        val resumen = codigo { Nucleo.resumen(2, ByteArray(1)) }
        val hkdf = codigo { Nucleo.hkdfSha256(ByteArray(32), null, ByteArray(0), 32) }
        println("$primera $segunda ${Nucleo.intentosDeCarga} $aead $resumen $hkdf")
    }
}
