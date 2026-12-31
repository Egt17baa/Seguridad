// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.KDF_NO_MEMORY_NOW
import app.seguridad.crypto.KDF_OUT_OF_MEMORY
import app.seguridad.crypto.KdfParams
import app.seguridad.crypto.PasswordUse
import app.seguridad.crypto.appHeapKiB
import app.seguridad.oraculo.crypto.KDF_OUT_OF_MEMORY as KDF_OUT_OF_MEMORY_212
import app.seguridad.oraculo.crypto.argon2id as argon2idOraculo
import org.bouncycastle.crypto.Digest
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.digests.SHA512Digest
import org.bouncycastle.crypto.generators.PKCS5S2ParametersGenerator
import org.bouncycastle.crypto.generators.SCrypt
import org.bouncycastle.crypto.params.KeyParameter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import app.seguridad.oraculo.crypto.KdfParams as KdfParamsOraculo
import app.seguridad.oraculo.crypto.PasswordUse as PasswordUseOraculo

/**
 * 3.0, part 1 (task 1.5): Argon2id, scrypt and PBKDF2 of the Rust core (`nucleo/src/prim/kdf.rs`) give, byte for byte,
 * what the oracle of v2.1.2 gives (Bouncy Castle), with the same `CryptoFailure` texts; the core's `checkSane` says what
 * the oracle's says at every edge; and the derivation guard waits instead of failing. Through the facade ([Nucleo]), on
 * the linux .so built with test-rng (cargoHost).
 */
class KdfRustTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun cargar() {
            assertTrue("the linux .so of the core loads", Nucleo.cargar())
        }

        /** A heap where every cost within the hard bounds fits (¾ of it is above 128 MiB). */
        private const val MONTON_GRANDE = 1L shl 30

        private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
    }

    private fun usoOraculo(uso: PasswordUse) = when (uso) {
        PasswordUse.NEW -> PasswordUseOraculo.NEW
        PasswordUse.EXISTING -> PasswordUseOraculo.EXISTING
    }

    /** A unit as in `ContrasenaDiferencialTest` (task 1.2): 20 % surrogates, otherwise one, two or three UTF-8 bytes. */
    private fun unidad(r: Random): Char = when (r.nextInt(10)) {
        0, 1 -> (0xD800 + r.nextInt(0x800)).toChar()
        2, 3, 4 -> r.nextInt(0x80).toChar()
        5, 6 -> (0x80 + r.nextInt(0x800 - 0x80)).toChar()
        else -> {
            val c = 0x800 + r.nextInt(0x10000 - 0x800 - 0x800)
            (if (c >= 0xD800) c + 0x800 else c).toChar()
        }
    }

    /** Valid text: letters of one, two and three UTF-8 bytes and whole pairs (four bytes). */
    private fun textoValido(r: Random, n: Int): CharArray {
        val sb = StringBuilder()
        repeat(n) {
            when (r.nextInt(4)) {
                0 -> sb.append(('a'.code + r.nextInt(26)).toChar())
                1 -> sb.append((0xE0 + r.nextInt(0x20)).toChar())
                2 -> sb.append((0x4E00 + r.nextInt(0x100)).toChar())
                else -> sb.appendCodePoint(0x1F600 + r.nextInt(0x40))
            }
        }
        return sb.toString().toCharArray()
    }

    /** What the oracle and the core do with the same call: the same bytes, or a `CryptoFailure` with the same text. */
    private fun comoElOraculo(chars: CharArray, uso: PasswordUse, sal: ByteArray, p: KdfParams, largo: Int, donde: String): Boolean {
        val oraculo = runCatching {
            argon2idOraculo(chars.copyOf(), sal, KdfParamsOraculo(p.memoryKiB, p.iterations, p.parallelism), largo, usoOraculo(uso))
        }
        val nucleo = runCatching { Nucleo.argon2id(chars.copyOf(), uso, sal, p, appHeapKiB(), largo) }
        val esperado = oraculo.getOrNull()
        if (esperado != null) {
            assertArrayEquals(donde, esperado, nucleo.getOrThrow())
            return true
        }
        val e = nucleo.exceptionOrNull()
        assertTrue("$donde: ${nucleo.exceptionOrNull()}", e is CryptoFailure)
        assertEquals(donde, oraculo.exceptionOrNull()!!.message, e!!.message)
        return false
    }

    /** 30 random passwords (15 of valid text, 15 with surrogates), in both uses and with small costs. */
    @Test
    fun argon2idComoElOraculo() {
        val r = Random(0x3_0_1_5)
        var derivadas = 0
        var rechazadas = 0
        repeat(30) { caso ->
            val n = r.nextInt(0, 24)
            val chars = if (caso < 15) textoValido(r, n) else CharArray(n) { unidad(r) }
            val sal = r.nextBytes(16)
            val paralelismo = r.nextInt(1, 5)
            val p = KdfParams(8 * paralelismo + r.nextInt(0, 57), r.nextInt(1, 4), paralelismo)
            val largo = r.nextInt(4, 65)
            for (uso in PasswordUse.entries) {
                if (comoElOraculo(chars, uso, sal, p, largo, "case $caso, $uso, $p, $largo bytes")) derivadas++ else rechazadas++
            }
        }
        // Both paths ran: keys derived and passwords refused with PASSWORD_NOT_TEXT.
        assertTrue("$derivadas derived", derivadas >= 30)
        assertTrue("$rechazadas refused", rechazadas >= 5)
        // The edges of the output length, and the default cost (64 MiB, 3 passes) once.
        for (largo in listOf(4, 1024)) comoElOraculo("pw".toCharArray(), PasswordUse.NEW, ByteArray(16) { 9 }, KdfParams(8, 1, 1), largo, "$largo bytes")
        assertTrue(comoElOraculo("contraseña".toCharArray(), PasswordUse.EXISTING, ByteArray(16) { 1 }, KdfParams(), 32, "default cost"))
    }

    /** RFC 9106 §5.3 through the bridge (`argon2idRaw`'s test vector). */
    @Test
    fun argon2idCrudoRfc9106() {
        val tag = Nucleo.argon2idCrudo(ByteArray(32) { 1 }, ByteArray(16) { 2 }, ByteArray(8) { 3 }, ByteArray(12) { 4 }, KdfParams(32, 3, 4), 32)
        assertEquals("0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659", hex(tag))
    }

    /**
     * `checkSane`'s edges: the oracle and the core accept the same costs and refuse the rest with the same text. The core's
     * answer is read with `probarComprobarKdf` (no 128 MiB derivation for each accepted case); each refused cost is also
     * sent through [Nucleo.argon2id], which must say the same. The heap stays within `Runtime.maxMemory() / 1024`'s range
     * (under `Long.MAX_VALUE / 3`, where Kotlin's `heapKiB * 3` does not overflow); negative heaps included.
     */
    @Test
    fun checkSaneComoElOraculo() {
        val casos = buildList {
            // Memory 8·p - 1, 8·p, 131 072 and 131 073 KiB, for each parallelism.
            for (p in 1..4) for (m in listOf(8 * p - 1, 8 * p, 131_072, 131_073)) add(KdfParams(m, 1, p) to MONTON_GRANDE)
            // Iterations 0, 1, 10 and 11; parallelism 0, 1, 4 and 5.
            for (t in listOf(0, 1, 10, 11)) add(KdfParams(1024, t, 1) to MONTON_GRANDE)
            for (p in listOf(0, 1, 4, 5)) add(KdfParams(1024, 1, p) to MONTON_GRANDE)
            // 65 537 KiB with a heap that cannot hold it and with one that can, and the default with no heap.
            for (heap in listOf(-5L, 0L, 87_381L, 87_382L, 87_383L, MONTON_GRANDE)) {
                add(KdfParams(65_537, 1, 1) to heap)
                add(KdfParams(65_536, 3, 1) to heap)
                add(KdfParams(131_072, 1, 1) to heap)
            }
            // Negatives and extremes: out of bounds whatever the heap.
            for (v in listOf(-1, Int.MIN_VALUE, Int.MAX_VALUE)) {
                add(KdfParams(v, 1, 1) to MONTON_GRANDE)
                add(KdfParams(1024, v, 1) to MONTON_GRANDE)
                add(KdfParams(1024, 1, v) to MONTON_GRANDE)
            }
            // Out of bounds and not fitting at once: «not valid» wins, as in Kotlin.
            add(KdfParams(131_073, 1, 1) to 0L)
        }
        var aceptados = 0
        for ((p, heap) in casos) {
            val donde = "$p, heap $heap"
            val de212 = runCatching { KdfParamsOraculo(p.memoryKiB, p.iterations, p.parallelism).checkSane(heap) }.exceptionOrNull()?.message
            val codigo = NucleoNativo.probarComprobarKdf(p.memoryKiB, p.iterations, p.parallelism, heap)
            // 3.0, task 3.2: the text of a cost that does not fit has changed, so here the code is compared, not the sentence.
            val noCabe = de212 == KDF_OUT_OF_MEMORY_212
            assertEquals("$donde, does not fit", noCabe, codigo == Codigo.KDF_NO_CABE.valor)
            val oraculo = if (noCabe) KDF_OUT_OF_MEMORY else de212
            val nucleo = if (codigo == 0) null else Nucleo.traducir(NucleoException(codigo), Nucleo.Contexto.Derivacion(p)).message
            assertEquals(donde, oraculo, nucleo)
            if (oraculo == null) {
                aceptados++
            } else {
                try {
                    Nucleo.argon2id("pw".toCharArray(), PasswordUse.NEW, ByteArray(16), p, heap, 32)
                    fail("$donde must be refused")
                } catch (e: CryptoFailure) {
                    assertEquals("$donde through argon2id", oraculo, e.message)
                }
            }
        }
        assertTrue("both answers seen", aceptados in 1 until casos.size)
    }

    /** Runs [f] with allocation number [n] of a primitive failing, and always turns that off afterwards. */
    private fun <T> conLaReservaQueFalla(n: Int, f: () -> T): T = try {
        NucleoNativo.probarReservaFalla(n)
        f()
    } finally {
        NucleoNativo.probarReservaFalla(0)
    }

    /**
     * Memory that runs out in a derivation says today's text: [KDF_OUT_OF_MEMORY] above 64 MiB and [KDF_NO_MEMORY_NOW]
     * up to it (`crypto/Crypto.kt:117`). The four allocations of `argon2id` (the copy of the password, its UTF-8, the
     * output and Argon2's blocks), each in turn; outside a derivation (scrypt, PBKDF2) it is an [OutOfMemoryError].
     */
    @Test
    fun sinMemoriaDaElTextoDeHoy() {
        for ((p, texto) in listOf(KdfParams(65_537, 1, 1) to KDF_OUT_OF_MEMORY, KdfParams(8, 1, 1) to KDF_NO_MEMORY_NOW)) {
            for (n in 1..4) {
                try {
                    conLaReservaQueFalla(n) { Nucleo.argon2id("pw".toCharArray(), PasswordUse.EXISTING, ByteArray(16), p, MONTON_GRANDE, 32) }
                    fail("$p, allocation $n must fail")
                } catch (e: CryptoFailure) {
                    assertEquals("$p, allocation $n", texto, e.message)
                }
            }
            try {
                conLaReservaQueFalla(1) { Nucleo.argon2idCrudo(ByteArray(1), ByteArray(16), ByteArray(0), ByteArray(0), p, 32) }
                fail("$p, raw must fail")
            } catch (e: CryptoFailure) {
                assertEquals("$p, raw", texto, e.message)
            }
        }
        // The fifth allocation does not exist: with the count at 5 the derivation works (and turns nothing on later).
        val p = KdfParams(8, 1, 1)
        val esperado = argon2idOraculo("pw".toCharArray(), ByteArray(16), KdfParamsOraculo(8, 1, 1), 32, PasswordUseOraculo.EXISTING)
        assertArrayEquals(esperado, conLaReservaQueFalla(5) { Nucleo.argon2id("pw".toCharArray(), PasswordUse.EXISTING, ByteArray(16), p, MONTON_GRANDE, 32) })
        for ((nombre, llamada) in listOf<Pair<String, () -> Any>>(
            "scrypt" to { Nucleo.scrypt(ByteArray(2), ByteArray(2), 16, 1, 1, 32) },
            "pbkdf2" to { Nucleo.pbkdf2(2, ByteArray(2), ByteArray(2), 1, 32) },
        )) {
            try {
                conLaReservaQueFalla(1) { llamada() }
                fail("$nombre must throw")
            } catch (_: OutOfMemoryError) {
            }
            llamada()
        }
    }

    /** scrypt against Bouncy Castle's `SCrypt` and PBKDF2 against its `PKCS5S2ParametersGenerator`, with SHA-256 and SHA-512. */
    @Test
    fun scryptYPbkdf2ComoBouncyCastle() {
        val r = Random(0x5C_4_1_5)
        repeat(20) { caso ->
            val rr = r.nextInt(1, 9)
            val n = 1 shl r.nextInt(1, 11)
            val p = r.nextInt(1, 5)
            val pw = r.nextBytes(r.nextInt(0, 41))
            val sal = r.nextBytes(r.nextInt(0, 41))
            val largo = r.nextInt(1, 81)
            assertArrayEquals("scrypt case $caso: N $n r $rr p $p", SCrypt.generate(pw, sal, n, rr, p, largo), Nucleo.scrypt(pw, sal, n.toLong(), rr, p, largo))
        }
        // RFC 7914 §12, the first vector, through the bridge.
        assertEquals(
            "77d6576238657b203b19ca42c18a0497f16b4844e3074ae8dfdffa3fede21442fcd0069ded0948f8326a753a0fc81f17e8d3e0fb2e0d3628cf35e20c38d18906",
            hex(Nucleo.scrypt(ByteArray(0), ByteArray(0), 16, 1, 1, 64)),
        )
        fun bc(digest: Digest, pw: ByteArray, sal: ByteArray, c: Int, largo: Int): ByteArray =
            (PKCS5S2ParametersGenerator(digest).apply { init(pw, sal, c) }.generateDerivedParameters(largo * 8) as KeyParameter).key
        repeat(60) { caso ->
            val alg = if (caso % 2 == 0) 2 else 3
            val pw = r.nextBytes(r.nextInt(0, 200))
            val sal = r.nextBytes(r.nextInt(0, 40))
            val c = r.nextInt(1, 2_001)
            val largo = r.nextInt(1, 131)
            val esperado = bc(if (alg == 2) SHA256Digest() else SHA512Digest(), pw, sal, c, largo)
            assertArrayEquals("pbkdf2 case $caso, alg $alg", esperado, Nucleo.pbkdf2(alg, pw, sal, c, largo))
        }
        // RFC 7914 §11, the first vector.
        assertEquals(
            "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783",
            hex(Nucleo.pbkdf2(2, "passwd".toByteArray(), "salt".toByteArray(), 1, 64)),
        )
    }

    /** What the bridge refuses before any work is `ARGUMENTO_INVALIDO`: a use that does not derive, a salt that is not 16 bytes. */
    @Test
    fun loQueElPuenteRechaza() {
        val llamadas = listOf<() -> Any>(
            { NucleoNativo.argon2id("pw".toCharArray(), 2, ByteArray(16), 8, 1, 1, MONTON_GRANDE, 32) },
            { NucleoNativo.argon2id("pw".toCharArray(), -1, ByteArray(16), 8, 1, 1, MONTON_GRANDE, 32) },
            { NucleoNativo.argon2id("pw".toCharArray(), 0, ByteArray(15), 8, 1, 1, MONTON_GRANDE, 32) },
            { NucleoNativo.argon2id("pw".toCharArray(), 0, ByteArray(16), 8, 1, 1, MONTON_GRANDE, 1025) },
            { NucleoNativo.scrypt(ByteArray(0), ByteArray(0), -16, 1, 1, 32) },
            { NucleoNativo.scrypt(ByteArray(0), ByteArray(0), 15, 1, 1, 32) },
            { NucleoNativo.pbkdf2(1, ByteArray(0), ByteArray(0), 1, 32) },
            { NucleoNativo.pbkdf2(2, ByteArray(0), ByteArray(0), 0, 32) },
        )
        for ((i, llamada) in llamadas.withIndex()) {
            try {
                llamada()
                fail("call $i must be refused")
            } catch (e: NucleoException) {
                assertEquals("call $i", Codigo.ARGUMENTO_INVALIDO, e.codigo)
            }
        }
        // m-4 de la revisión: un largo enorme se rechaza antes de reservar nada. Con la primera reserva puesta a fallar,
        // tiene que salir ARGUMENTO_INVALIDO y no SIN_MEMORIA (lo que probaría que la salida se reservó antes).
        val enormes = listOf<Pair<String, () -> Any>>(
            "argon2idCrudo" to { NucleoNativo.argon2idCrudo(ByteArray(1), ByteArray(16), ByteArray(0), ByteArray(0), 8, 1, 1, Int.MAX_VALUE) },
            "scrypt" to { NucleoNativo.scrypt(ByteArray(1), ByteArray(1), 16, 1, 1, Int.MAX_VALUE) },
            "pbkdf2" to { NucleoNativo.pbkdf2(2, ByteArray(1), ByteArray(1), 1, Int.MAX_VALUE) },
        )
        for ((nombre, llamada) in enormes) {
            try {
                conLaReservaQueFalla(1) { llamada() }
                fail("$nombre with Int.MAX_VALUE must be refused")
            } catch (e: NucleoException) {
                assertEquals(nombre, Codigo.ARGUMENTO_INVALIDO, e.codigo)
            }
        }
        assertEquals(0, Nucleo.usoDelPuente(PasswordUse.NEW))
        assertEquals(1, Nucleo.usoDelPuente(PasswordUse.EXISTING))
    }

    /**
     * The guard does not fail (m-3 of the review of task 1.5): eight derivations started at once from eight threads, with
     * no `KdfLock` (as the tests that call `argon2id` directly do), all give the oracle's key; none fails, as one would
     * with a guard built on `try_lock`. That it waits and excludes is tested in Rust (`la_guarda_espera`,
     * `la_guarda_excluye` in `nucleo/src/prim/kdf.rs`).
     */
    @Test
    fun laGuardaNoFallaEnLaJvm() {
        val hilos = Executors.newFixedThreadPool(8)
        try {
            val salida = CountDownLatch(1)
            val tareas = (0 until 8).map { i ->
                hilos.submit<ByteArray> {
                    salida.await()
                    Nucleo.argon2id("hilo-$i".toCharArray(), PasswordUse.NEW, ByteArray(16) { i.toByte() }, KdfParams(1024, 1, 1), MONTON_GRANDE, 32)
                }
            }
            salida.countDown()
            for ((i, t) in tareas.withIndex()) {
                val esperado = argon2idOraculo("hilo-$i".toCharArray(), ByteArray(16) { i.toByte() }, KdfParamsOraculo(1024, 1, 1), 32, PasswordUseOraculo.NEW)
                assertArrayEquals("thread $i", esperado, t.get(60, TimeUnit.SECONDS))
            }
        } finally {
            hilos.shutdownNow()
        }
    }
}
