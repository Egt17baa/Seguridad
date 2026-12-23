// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.util.concurrent.TimeUnit

/**
 * 3.0, part 0 (tasks 0.4 and 0.5): the JNI bridge, on the linux .so built with the test-rng feature (cargoHost).
 * Review focus 1 (a panic is INTERNO and writes nothing) and 4 (a secret array is zero after the call, also on failure).
 */
class NucleoPuenteTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun cargar() {
            assertTrue("the linux .so of the core loads (java.library.path=${System.getProperty("java.library.path")})", Nucleo.cargar())
        }

        private fun repoFile(path: String): File {
            var dir: File? = File(".").absoluteFile
            while (dir != null) {
                val f = File(dir, path)
                if (f.exists() && File(dir, "nucleo").isDirectory) return f
                dir = dir.parentFile
            }
            error("$path not found")
        }
    }

    @Test
    fun laVersionLlega() {
        val toml = repoFile("nucleo/Cargo.toml").readText()
        val version = Regex("""(?m)^version\s*=\s*"([^"]+)"""").find(toml)!!.groupValues[1]
        assertEquals(version, Nucleo.version())
    }

    @Test
    fun unPanicoLlegaComoInterno() {
        try {
            NucleoNativo.probarPanico()
            fail("a panic must arrive as NucleoException")
        } catch (e: NucleoException) {
            assertEquals(Codigo.INTERNO, e.codigo)
            assertFalse("the panic message never leaves Rust", "dato-que-no-debe-salir" in e.message.orEmpty())
            assertFalse("dato-que-no-debe-salir" in e.toString())
        }
    }

    @Test
    fun elHookNoEscribe() {
        // In this process: System.err receives nothing.
        val err = ByteArrayOutputStream()
        val old = System.err
        System.setErr(PrintStream(err, true))
        try {
            val _ = runCatching { NucleoNativo.probarPanico() }
        } finally {
            System.setErr(old)
        }
        assertEquals("", err.toString())
        // File descriptor 2 too: in a child JVM, whose whole stderr is read.
        val java = File(System.getProperty("java.home"), "bin/java").path
        val pb = ProcessBuilder(
            java,
            "-cp", System.getProperty("java.class.path"),
            "-Djava.library.path=" + System.getProperty("java.library.path"),
            PanicoEnOtroProceso::class.java.name,
        )
        pb.environment().remove("JAVA_TOOL_OPTIONS") // the JVM writes «Picked up…» to stderr otherwise
        pb.environment().remove("JDK_JAVA_OPTIONS")
        // AD-05 of the director's audit: the JVM also says «Picked up _JAVA_OPTIONS…» on stderr, which the child inherits.
        pb.environment().remove("_JAVA_OPTIONS")
        val p = pb.start()
        val out = p.inputStream.readBytes().decodeToString()
        val stderr = p.errorStream.readBytes().decodeToString()
        assertTrue(p.waitFor(60, TimeUnit.SECONDS))
        assertEquals("child: $out", 0, p.exitValue())
        assertEquals("INTERNO", out.trim())
        assertEquals("the panic writes nothing on stderr", "", stderr)
    }

    /**
     * A Java exception pending when a JNI call fails (code-review of part 0): an OutOfMemoryError of the JVM arrives as
     * SIN_MEMORIA (5), anything else as INTERNO (6); only a NucleoException reaches Kotlin.
     */
    @Test
    fun unaExcepcionDeJavaLlegaComoCodigo() {
        for ((valor, codigo) in listOf(5 to Codigo.SIN_MEMORIA, 6 to Codigo.INTERNO)) {
            try {
                NucleoNativo.probarError(valor)
                fail("probarError($valor) must throw")
            } catch (e: NucleoException) {
                assertEquals(codigo, e.codigo)
            }
        }
    }

    /**
     * CS-1 (complement of the reviews of part 1): the JVM has no room for the array of the result (a real `NewByteArray` that
     * fails, not an exception left pending by hand): SIN_MEMORIA, not INTERNO. In a child JVM with a small heap, filled with
     * blocks of 1 MiB until none fits (one is then let go, for the exception itself), so a result of 8 MiB never does.
     */
    @Test
    fun sinSitioParaElResultadoLlegaComoSinMemoria() {
        val pb = ProcessBuilder(
            File(System.getProperty("java.home"), "bin/java").path,
            "-Xmx64m", "-XX:+UseSerialGC",
            "-cp", System.getProperty("java.class.path"),
            "-Djava.library.path=" + System.getProperty("java.library.path"),
            SinSitioEnOtroProceso::class.java.name,
        ).redirectErrorStream(true)
        val p = pb.start()
        val out = p.inputStream.readBytes().decodeToString()
        assertTrue(p.waitFor(60, TimeUnit.SECONDS))
        assertEquals("child: $out", 0, p.exitValue())
        assertEquals("SIN_MEMORIA, 2.a vez 8388624", out.trim().lines().last())
    }

    /**
     * Z2-1 of the audit of part 2: the heap full to its last bytes, with the default collector. `jni` looks for the class of
     * OutOfMemoryError to know what failed; if that was its first time, it called itself until the stack ran out and the process
     * fell (SIGSEGV, 139). JNI_OnLoad looks for it now. Each room left in its own process: only the first time counts.
     */
    @Test
    fun conElMontonLlenoNoSeCae() {
        for (kib in listOf(0, 4, 64, 128)) {
            val p = ProcessBuilder(
                File(System.getProperty("java.home"), "bin/java").path, "-Xmx64m",
                "-cp", System.getProperty("java.class.path"),
                "-Djava.library.path=" + System.getProperty("java.library.path"),
                MontonLlenoEnOtroProceso::class.java.name, "$kib",
            ).redirectErrorStream(true).start()
            val out = p.inputStream.readBytes().decodeToString()
            assertTrue(p.waitFor(60, TimeUnit.SECONDS))
            assertEquals("$kib KiB: ${out.takeLast(2000)}", 0, p.exitValue())
            assertTrue("$kib KiB: $out", out.trim().lines().last() in listOf("SIN_MEMORIA, 2.a vez 1048592", "OutOfMemoryError, 2.a vez 1048592"))
        }
    }

    /** The codes are the same on both sides, 1 to 27, each with its name; they never change (28 is kept for part 3). */
    @Test
    fun losCodigosSonLosDeRust() {
        val rust = Regex("""(?m)^    ([A-Z]\w+) = (\d+),$""").findAll(repoFile("nucleo/src/error.rs").readText())
            .associate { it.groupValues[2].toInt() to it.groupValues[1].replace(Regex("(?<!^)(?=[A-Z])"), "_").uppercase() }
        assertEquals(rust, Codigo.entries.associate { it.valor to it.name })
        assertEquals((1..27).toList(), Codigo.entries.map { it.valor })
        for (codigo in Codigo.entries) assertEquals(codigo, Codigo.de(codigo.valor))
        for (otro in listOf(Int.MIN_VALUE, -1, 0, 28, 99, Int.MAX_VALUE)) assertEquals(Codigo.INTERNO, Codigo.de(otro))
    }

    @Test
    fun losCodigosLleganTalCual() {
        for ((valor, codigo) in listOf(1 to Codigo.INTERNO, 2 to Codigo.SIN_MEMORIA, 3 to Codigo.BLOQUEADA, 4 to Codigo.ARGUMENTO_INVALIDO, 99 to Codigo.INTERNO)) {
            try {
                NucleoNativo.probarError(valor)
                fail("probarError($valor) must throw")
            } catch (e: NucleoException) {
                assertEquals(codigo, e.codigo)
                assertEquals(codigo.name, e.message)
            }
        }
        // 0 is «fine»: nothing is thrown.
        NucleoNativo.probarError(0)
    }

    @Test
    fun elArrayQuedaACeroAunqueFalle() {
        val array = byteArrayOf(1, 2, 3)
        var longitud = -1
        try {
            Nucleo.conSecreto(array) {
                longitud = NucleoNativo.probarSecreto(it)
                throw IllegalStateException()
            }
        } catch (_: IllegalStateException) {
        }
        assertEquals(3, longitud)
        assertArrayEquals(byteArrayOf(0, 0, 0), array)
    }

    /**
     * Focus 4 with Rust failing while it holds the secret (Minor 7 of the branch review, FA0-07 of the audit): a
     * first byte 0x7F makes `probarSecreto` panic after copying it, and 0x7E return an error; the array is at zero.
     */
    @Test
    fun elArrayQuedaACeroSiRustFallaConElSecretoDentro() {
        for ((primero, codigo) in listOf(0x7F to Codigo.INTERNO, 0x7E to Codigo.ARGUMENTO_INVALIDO)) {
            val array = byteArrayOf(primero.toByte(), 5, 6, 7)
            try {
                Nucleo.conSecreto(array) { NucleoNativo.probarSecreto(it) }
                fail("probarSecreto must fail with ${"%02X".format(primero)}")
            } catch (e: NucleoException) {
                assertEquals(codigo, e.codigo)
            }
            assertArrayEquals(ByteArray(4), array)
        }
    }

    @Test
    fun elArrayDeCharsQuedaACero() {
        val chars = "a😀".toCharArray()
        val n = Nucleo.conSecreto(chars) { NucleoNativo.probarCopiaUtf16(it) }
        assertEquals(3, n)
        assertArrayEquals(CharArray(3), chars)
    }

    @Test
    fun unSecretoVacioYUnoGrande() {
        assertEquals(0, Nucleo.conSecreto(ByteArray(0)) { NucleoNativo.probarSecreto(it) })
        val grande = ByteArray(1 shl 20) { 7 }
        assertEquals(1 shl 20, Nucleo.conSecreto(grande) { NucleoNativo.probarSecreto(it) })
        assertTrue(grande.all { it == 0.toByte() })
    }
}

/** Run by [NucleoPuenteTest.elHookNoEscribe] in a child JVM: a panic, then «INTERNO» on stdout. */
object PanicoEnOtroProceso {
    @JvmStatic
    fun main(args: Array<String>) {
        check(Nucleo.cargar())
        try {
            NucleoNativo.probarPanico()
            println("SIN_EXCEPCION")
        } catch (e: NucleoException) {
            println(e.codigo.name)
        }
    }
}

/** Run by [NucleoPuenteTest.sinSitioParaElResultadoLlegaComoSinMemoria] in a child JVM: what `aead` says with the heap full, and then with room. */
object SinSitioEnOtroProceso {
    @JvmStatic
    fun main(args: Array<String>) {
        check(Nucleo.cargar())
        val datos = ByteArray(8 shl 20)
        val clave = ByteArray(32)
        val nonce = ByteArray(12)
        val aad = ByteArray(0)
        val alg = 1 // AES-256-GCM
        // Every class of both paths loaded before the heap is full: loading one then would be what fails.
        check(NucleoNativo.aead(alg, true, clave, nonce, aad, ByteArray(1)).size == 17)
        for (valor in listOf(1, 2)) {
            try {
                NucleoNativo.probarError(valor)
            } catch (e: NucleoException) {
                check(e.codigo.name.isNotEmpty())
            }
        }
        val lleno = arrayOfNulls<ByteArray>(64)
        var n = 0
        try {
            while (n < lleno.size) lleno[n++] = ByteArray(1 shl 20)
        } catch (_: OutOfMemoryError) {
        }
        lleno[0] = null // Room for the exception itself, not for the 8 MiB.
        val codigo = try {
            NucleoNativo.aead(alg, true, clave, nonce, aad, datos)
            null
        } catch (e: NucleoException) {
            e.codigo
        }
        lleno.fill(null)
        println("$codigo, 2.a vez ${NucleoNativo.aead(alg, true, clave, nonce, aad, datos).size}")
    }
}

/** Called once with each end before the heap is full: the first time, the JVM has to resolve the classes of each `catch`. */
private fun comoAcaba(f: () -> Unit): String = try {
    f()
    "sin fallo"
} catch (e: NucleoException) {
    e.codigo.name
} catch (_: OutOfMemoryError) {
    "OutOfMemoryError"
}

/** How [f] ends with the heap full to blocks of a few bytes, but for [libre] bytes. Nothing it kept outlives it. */
private fun conElMontonLleno(libre: Int, f: () -> Unit): String {
    var sitio: ByteArray? = ByteArray(libre)
    // A chain of arrays, each one with the one before inside, so nothing else is needed to keep them.
    var cadena: Array<Any?>? = null
    var n = 1 shl 18
    while (n > 0) {
        try {
            while (true) cadena = arrayOfNulls<Any?>(n).also { it[0] = cadena }
        } catch (_: OutOfMemoryError) {
            n = n shr 1
        }
    }
    check(sitio != null)
    sitio = null
    val como = comoAcaba(f)
    return if (cadena != null) como else "no estaba lleno"
}

/** Run by [NucleoPuenteTest.conElMontonLlenoNoSeCae] in a child JVM, with the KiB to let go before the call. */
object MontonLlenoEnOtroProceso {
    @JvmStatic
    fun main(args: Array<String>) {
        check(Nucleo.cargar())
        val datos = ByteArray(1 shl 20)
        val clave = ByteArray(32)
        val nonce = ByteArray(12)
        val aad = ByteArray(0)
        // The classes of both paths, loaded before: probarError does not fail inside `jni`, so its class stays not looked for.
        check(NucleoNativo.aead(1, true, clave, nonce, aad, ByteArray(1)).size == 17)
        check(comoAcaba { NucleoNativo.probarError(2) } == "SIN_MEMORIA")
        check(comoAcaba { throw OutOfMemoryError() } == "OutOfMemoryError")
        val como = conElMontonLleno(args[0].toInt() * 1024) { NucleoNativo.aead(1, true, clave, nonce, aad, datos) }
        println("$como, 2.a vez ${NucleoNativo.aead(1, true, clave, nonce, aad, datos).size}")
    }
}
