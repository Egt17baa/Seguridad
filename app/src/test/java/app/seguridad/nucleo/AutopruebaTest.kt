// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import app.seguridad.borrarRestos
import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.KdfParams
import app.seguridad.tools.share.ShareTemp
import app.seguridad.vault.EntryType
import app.seguridad.vault.VaultEntry
import app.seguridad.vault.VaultStore
import kotlinx.coroutines.runBlocking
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
 * screen, with a text of its own ([NUCLEO_AUTOPRUEBA], R8-5), and nothing is created or touched.
 */
class AutopruebaTest {
    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, "nucleo/Cargo.toml").isFile }

    /** The number of cases of the self-test (`CASOS` in `nucleo/src/prim/autoprueba.rs`): one per primitive, two long ones (R8-14) and three of the public key (part 2). */
    private val casos = 24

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

    /**
     * The decision of [Nucleo.cargar]: a .so that loads and a self-test that passes. R8-5: a self-test that fails, also for
     * lack of memory (M-4), is told apart from a .so that does not load, as the screen must not say the copy is damaged.
     */
    @Test
    fun laCargaExigeLaAutoprueba() {
        assertEquals(EstadoDelNucleo.LISTO, Nucleo.decidirCarga(cargarSo = {}, autoprueba = {}))
        for (codigo in listOf(Codigo.INTERNO, Codigo.SIN_MEMORIA)) {
            assertEquals("$codigo", EstadoDelNucleo.AUTOPRUEBA_FALLIDA, Nucleo.decidirCarga(cargarSo = {}, autoprueba = { throw NucleoException(codigo) }))
        }
        // A .so without the method is another version's or incomplete: it does not load.
        assertEquals(EstadoDelNucleo.NO_CARGA, Nucleo.decidirCarga(cargarSo = {}, autoprueba = { throw UnsatisfiedLinkError("autoprueba") }))
        var probada = false
        assertEquals(EstadoDelNucleo.NO_CARGA, Nucleo.decidirCarga(cargarSo = { throw UnsatisfiedLinkError("no .so") }, autoprueba = { probada = true }))
        assertFalse("without the .so the self-test is never called", probada)
        assertEquals(EstadoDelNucleo.NO_CARGA, Nucleo.decidirCarga(cargarSo = { throw SecurityException("no") }, autoprueba = {}))
    }

    /**
     * Forcing the failure in the real .so, in a child JVM (nothing loaded the core there before): with one case broken
     * ([NucleoNativo.probarRomperAutoprueba], only with test-rng), [Nucleo.cargar] is false, stays false without loading
     * again, and every call of the facade is INTERNO: nothing is encrypted, derived or digested by a core that failed.
     * The screen says its own text (R8-5), never that the copy is damaged.
     */
    @Test
    fun siFallaNadaPasaPorElNucleo() {
        val out = enOtroProceso(AutopruebaRotaEnOtroProceso::class.java.name)
        assertEquals("false false 1 INTERNO INTERNO INTERNO AUTOPRUEBA_FALLIDA true", out)
    }

    /**
     * M-6 of the review: a failed self-test, watched on real files. The parent writes a vault with its attachment, the
     * settings, a copy and what an earlier process left in cacheDir. The child, with one case broken, does what
     * [app.seguridad.SeguridadApp] does then ([app.seguridad.borrarRestos], and nothing else), and also what it never
     * reaches: opening that vault, and importing the copy and creating a vault where there is none. Every file outside cacheDir is the same byte for
     * byte, there is none new, and of cacheDir only the leftovers of always go.
     */
    @Test
    fun siFallaNoSeCreaNiCambiaNingunArchivo() {
        assertTrue(Nucleo.cargar())
        val raiz = java.nio.file.Files.createTempDirectory("sin-nucleo").toFile()
        try {
            val vault = File(raiz, "files/vault/vault.bin").apply { parentFile!!.mkdirs() }
            runBlocking {
                val s = VaultStore(vault, kdf = { KdfParams(1024, 1, 1) })
                s.load()
                s.create(MAESTRA_SIN_NUCLEO.toCharArray())
                s.upsert(VaultEntry("1", EntryType.NOTE, "Nota", notes = "texto", createdAt = 1, updatedAt = 1))
                File(raiz, "files/copia.sgbak").outputStream().use { assertTrue(s.exportBackup(it)) }
                s.lock()
            }
            File(raiz, "files/vault/att").mkdirs()
            File(raiz, "files/vault/att/uno.bin").writeBytes(ByteArray(64) { it.toByte() })
            File(raiz, "files/settings.json").writeText("{\"theme\":\"DARK\"}")
            val cache = File(raiz, "cache").apply { mkdirs() }
            File(cache, "dec123.tmp").writeText("left decrypted by an earlier process")
            File(cache, "otra-cosa.txt").writeText("not ours to delete")
            fun foto(dir: File) = dir.walkTopDown().filter { it.isFile }.associate { it.relativeTo(raiz).path to it.readBytes().toList() }
            val antes = foto(raiz)
            assertTrue("a vault, a copy, an attachment and the settings", antes.size >= 6)

            val out = enOtroProceso(SinTocarNadaEnOtroProceso::class.java.name, raiz.path)
            // Importing says it with its text, that nothing changed (3.0, task 3.3); the files below prove it true.
            assertEquals("AUTOPRUEBA_FALLIDA Locked INTERNO NADA_CAMBIADO INTERNO", out)

            val despues = foto(raiz)
            assertEquals("the same files, but the leftover", antes.keys - "cache/dec123.tmp", despues.keys)
            for ((ruta, bytes) in despues) assertEquals("$ruta, byte for byte", antes.getValue(ruta), bytes)
        } finally {
            raiz.deleteRecursively()
        }
    }

    /** Runs the `main` of [clase] with [args] in a child JVM with the same class path and core; what it prints. */
    private fun enOtroProceso(clase: String, vararg args: String): String {
        val java = File(System.getProperty("java.home"), "bin/java").path
        val pb = ProcessBuilder(
            java,
            "-cp", System.getProperty("java.class.path"),
            "-Djava.library.path=" + System.getProperty("java.library.path"),
            clase, *args,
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
            return out.lines().filterNot { it.isBlank() || it.startsWith("Picked up ") }.joinToString("\n")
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
        assertTrue("fun cargar(): Boolean = estado() == EstadoDelNucleo.LISTO" in nucleo)
        val cargar = nucleo.substringAfter("fun estado(): EstadoDelNucleo").substringBefore("\n    }\n")
        assertTrue("estado loads the .so and runs the self-test", "System.loadLibrary(\"clavero_nucleo\")" in cargar && "NucleoNativo.autoprueba()" in cargar)
        val app = File(repo, "app/src/main/java/app/seguridad/SeguridadApp.kt").readText()
        val onCreate = app.substringAfter("override fun onCreate()")
        assertTrue(
            "SeguridadApp loads the core (and runs the self-test) off the main thread",
            "nucleoListo = runBlocking(Dispatchers.Default) { Nucleo.cargar() }" in onCreate,
        )
        assertTrue("before anything else", onCreate.indexOf("Nucleo.cargar()") < onCreate.indexOf("container"))
        // Without the core: only the leftovers, and nothing after (what siFallaNoSeCreaNiCambiaNingunArchivo runs).
        val sinNucleo = onCreate.substringAfter("if (!nucleoListo) {").substringBefore("\n        }\n").lines().map { it.trim() }.filterNot { it.isEmpty() || it.startsWith("//") }
        assertEquals(
            listOf(
                "val compartido = ShareTemp(cacheDir, System::currentTimeMillis) { file -> revokeSharedCopy(this, file) }",
                "Thread { val _ = runCatching { borrarRestos(cacheDir, compartido) } }.start()",
                "return",
            ),
            sinNucleo,
        )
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
        val hkdf = codigo { hkdfSha256(ByteArray(32), null, ByteArray(0), 32) }
        val texto = textoSinNucleo(Nucleo.estado(), listOf("arm64-v8a")) == NUCLEO_AUTOPRUEBA
        println("$primera $segunda ${Nucleo.intentosDeCarga} $aead $resumen $hkdf ${Nucleo.estado()} $texto")
    }
}

private const val MAESTRA_SIN_NUCLEO = "maestra-de-prueba-sin-nucleo"

/** Run by [AutopruebaTest.siFallaNoSeCreaNiCambiaNingunArchivo] in a child JVM, on the folder of its argument. */
object SinTocarNadaEnOtroProceso {
    @JvmStatic
    fun main(args: Array<String>) {
        System.loadLibrary("clavero_nucleo")
        NucleoNativo.probarRomperAutoprueba(0)
        val estado = Nucleo.estado()
        val raiz = File(args[0])
        val cache = File(raiz, "cache")
        if (!Nucleo.cargar()) borrarRestos(cache, ShareTemp(cache, System::currentTimeMillis))
        // What the app never reaches without the core: each of these fails and leaves every file as it was.
        fun codigo(f: suspend () -> Unit): String = try {
            runBlocking { f() }
            "SIN-EXCEPCION"
        } catch (e: NucleoException) {
            e.codigo.name
        } catch (e: CryptoFailure) {
            Sabido.entries.single { e.message == textoDeInterno(it) }.name
        }
        val s = VaultStore(File(raiz, "files/vault/vault.bin"), kdf = { KdfParams(1024, 1, 1) })
        runBlocking { s.load() }
        val abrir = codigo { s.unlock(MAESTRA_SIN_NUCLEO.toCharArray()) }
        val otra = VaultStore(File(raiz, "files/otra/vault.bin"), kdf = { KdfParams(1024, 1, 1) })
        runBlocking { otra.load() }
        val importar = codigo { File(raiz, "files/copia.sgbak").inputStream().use { otra.importReplace(it, MAESTRA_SIN_NUCLEO.toCharArray()) } }
        val crear = codigo { otra.create(MAESTRA_SIN_NUCLEO.toCharArray()) }
        println("$estado ${s.state.value} $abrir $importar $crear")
    }
}
