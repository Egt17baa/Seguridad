// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.crypto

import app.seguridad.nucleo.NucleoFormatos
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Ruling R38 (branch review B, M-4): [KdfLock] lets one large key derivation run at a time in the process, and a caller
 * cancelled during its derivation keeps the lock until the derivation really ends (Bouncy Castle cannot be cut).
 */
class KdfLockTest {
    private fun scope() = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Test fun twoDerivationsAtOnceNeverOverlap() = runBlocking {
        val s = scope()
        val running = AtomicInteger()
        val most = AtomicInteger()
        val runs = (1..6).map {
            s.async {
                KdfLock.derive(Dispatchers.Default) {
                    most.accumulateAndGet(running.incrementAndGet(), ::maxOf)
                    Thread.sleep(30)
                    running.decrementAndGet()
                    it
                }
            }
        }
        assertEquals((1..6).toList(), withTimeout(10_000) { runs.map { it.await() } })
        assertEquals("one at a time", 1, most.get())
        assertFalse(KdfLock.isLocked)
        s.cancel()
    }

    @Test fun aCancelledDerivationKeepsTheLockUntilItEnds() = runBlocking {
        val s = scope()
        val events = Collections.synchronizedList(mutableListOf<String>())
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        var kept: ByteArray? = null
        val first = s.launch {
            // What a derivation gives reaches its caller even after a cancel, so the caller can wipe it (BOV-3).
            kept = KdfLock.derive(Dispatchers.Default) {
                events += "empieza 1"
                started.complete(Unit)
                check(release.await(10, TimeUnit.SECONDS))
                events += "acaba 1"
                ByteArray(32) { 7 }
            }
        }
        val second = try {
            started.await()
            first.cancel()
            val waiting = s.async { KdfLock.derive(Dispatchers.Default) { events += "empieza 2" } }
            delay(300)
            assertEquals("the second waits for the cancelled one's work", listOf("empieza 1"), events.toList())
            assertTrue(KdfLock.isLocked)
            waiting
        } finally {
            release.countDown() // Never left held: the lock is the whole process's, other tests derive too.
        }
        withTimeout(10_000) { second.await() }
        first.join()
        assertEquals(listOf("empieza 1", "acaba 1", "empieza 2"), events.toList())
        assertEquals(32, kept?.size)
        assertFalse(KdfLock.isLocked)
        s.cancel()
    }

    @Test fun aCallerCancelledWhileItWaitsNeverDerives() = runBlocking {
        val s = scope()
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val ran = AtomicInteger()
        val holder = s.launch {
            KdfLock.derive(Dispatchers.Default) {
                started.complete(Unit)
                check(release.await(10, TimeUnit.SECONDS))
            }
        }
        val waiting = try {
            started.await()
            s.launch { KdfLock.derive(Dispatchers.Default) { ran.incrementAndGet() } }.also {
                delay(100)
                it.cancel()
            }
        } finally {
            release.countDown()
        }
        withTimeout(10_000) {
            holder.join()
            waiting.join()
        }
        // A third one gets the lock at once: the cancelled waiter left the queue without running.
        withTimeout(10_000) { KdfLock.derive(Dispatchers.Default) { ran.addAndGet(10) } }
        assertEquals(10, ran.get())
        s.cancel()
    }

    @Test fun anExceptionInTheBlockReleasesTheLock() = runBlocking {
        try {
            KdfLock.derive(Dispatchers.Default) { throw CryptoFailure(KDF_OUT_OF_MEMORY) }
        } catch (e: CryptoFailure) {
            assertEquals(KDF_OUT_OF_MEMORY, e.message)
        }
        assertFalse(KdfLock.isLocked)
        assertEquals(3, withTimeout(10_000) { KdfLock.derive(Dispatchers.Default) { 3 } })
    }

    @Test fun theBlockingEntryRefusesTheMainThread() {
        var ran = false
        try {
            KdfLock.deriveBlocking({ true }) { ran = true }
            org.junit.Assert.fail("waited on the main thread")
        } catch (e: IllegalStateException) {
            assertFalse(ran)
        }
        assertFalse(KdfLock.isLocked)
        // Off Android (these tests), the real check says no main thread, and it runs here.
        assertEquals(5, KdfLock.deriveBlocking { 5 })
    }

    /**
     * Ruling R40: «Cifrar archivo» takes the lock for the Argon2id of its key only. While another derivation holds it,
     * encrypting or decrypting a file with a password waits before it writes anything; a raw key (HKDF) does not wait;
     * and once the key is derived the stream is encrypted without the lock.
     */
    @Test fun aFileDerivationAndAnotherDerivationNeverOverlap() = runBlocking {
        val s = scope()
        val cheap = KdfParams(1024, 1, 1)
        val plain = ByteArray(200_000) { (it % 251).toByte() }
        val sealed = java.io.ByteArrayOutputStream().also {
            encryptStream(java.io.ByteArrayInputStream(plain), it, "a.bin", "clave-de-prueba".toCharArray(), kdf = cheap)
        }.toByteArray()
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val holder = s.launch { KdfLock.derive(Dispatchers.Default) { started.complete(Unit); check(release.await(10, TimeUnit.SECONDS)) } }
        val out = java.io.ByteArrayOutputStream()
        val decrypted = java.io.ByteArrayOutputStream()
        var name = ""
        val encrypting = Thread {
            encryptStream(java.io.ByteArrayInputStream(plain), out, "b.bin", "clave-de-prueba".toCharArray(), kdf = cheap)
        }
        val decrypting = Thread { name = decryptStream(java.io.ByteArrayInputStream(sealed), decrypted, "clave-de-prueba".toCharArray()) }
        try {
            started.await()
            encrypting.start()
            decrypting.start()
            delay(300)
            assertTrue("both wait for the lock", encrypting.isAlive && decrypting.isAlive)
            assertEquals("nothing written before the key", 0, out.size())
            assertEquals(0, decrypted.size())
            // A raw key derives nothing of large memory: it does not wait.
            val key = ByteArray(32) { 1 }
            val raw = java.io.ByteArrayOutputStream()
            encryptStream(java.io.ByteArrayInputStream(plain), raw, "c.bin", Secret.RawKey(key))
            assertTrue(raw.size() > plain.size)
        } finally {
            release.countDown() // Never left held: the lock is the whole process's.
        }
        encrypting.join(10_000)
        decrypting.join(10_000)
        holder.join()
        assertFalse(encrypting.isAlive || decrypting.isAlive)
        assertEquals("a.bin", name)
        org.junit.Assert.assertArrayEquals(plain, decrypted.toByteArray())
        val again = java.io.ByteArrayOutputStream()
        assertEquals("b.bin", decryptStream(java.io.ByteArrayInputStream(out.toByteArray()), again, "clave-de-prueba".toCharArray()))
        org.junit.Assert.assertArrayEquals(plain, again.toByteArray())
        assertFalse(KdfLock.isLocked)
        s.cancel()
    }

    /** 3.0, task 3.2: made, and it cannot come back: the caller never gets it, so [KdfLock] wipes it; and the lock goes. */
    @Test fun laClaveDerivadaSeBorraSiNoSePuedeDevolver() = runBlocking {
        fun clave() = ByteArray(32) { 7 }
        val (sola, enPar, dentro, dicha) = List(4) { clave() }
        val formas = listOf<Pair<ByteArray, suspend (FallaAlVolver) -> Any?>>(
            sola to { d -> KdfLock.derive(d) { d.en = 1; sola } },
            enPar to { d -> KdfLock.derive(d) { d.en = 1; "x" to enPar } },
            dentro to { d -> KdfLock.derive(d) { d.en = 1; object : ConClave { override val clave = dentro } } },
            dicha to { d -> KdfLock.derive(d, { l: List<ByteArray> -> l.forEach { it.fill(0) } }) { d.en = 1; listOf(dicha) } },
        )
        for ((clave, f) in formas) {
            val e = runCatching { f(FallaAlVolver()) }.exceptionOrNull()
            assertTrue("not handed back", e != null)
            assertTrue("wiped", clave.all { it == 0.toByte() })
            assertFalse(KdfLock.isLocked)
        }
        assertTrue("handed back, it stays", KdfLock.derive(Dispatchers.Default) { clave() }.all { it == 7.toByte() })
    }

    /**
     * 3.0, task 3.2 (A1 of its review): between the key being made and its note there is nothing that can run out of memory: two
     * assignments, no object. It reads the code: an allocation that fails right there cannot be made to happen on purpose.
     */
    @Test fun laClaveSeApuntaSinReservarNada() {
        val codigo = listOf("src/main/java", "../app/src/main/java", "app/src/main/java").map { java.io.File(it, "app/seguridad/crypto/KdfLock.kt") }.first { it.isFile }.readText()
        val derive = codigo.substringAfter("suspend fun <T> derive(context: CoroutineContext, borrar: (T) -> Unit, block: () -> T): T {").substringBefore("\n    }\n")
        val apunte = derive.substringAfter("block().also {", "").substringBefore("}").lines().map { it.trim() }.filter { it.isNotEmpty() }
        assertEquals(listOf("valor = it", "hecho = true"), apunte)
        assertTrue("one note, and what it is wiped by", "var hecho = false" in derive && "if (hecho) borrar(valor as T)" in derive)
    }

    /**
     * 3.0, task 3.2 (T2 of its review): a flow of the core whose number cannot be handed back is released. With 64 lost ones the
     * core has no place left, so more than that many are made here, and then one more.
     */
    @Test fun elFlujoQueNoSePuedeDevolverSeSuelta() {
        val clave = ByteArray(32) { 5 }
        val cabecera = java.io.ByteArrayOutputStream().also { encryptStream(java.io.ByteArrayInputStream(ByteArray(1)), it, "a", Secret.RawKey(clave)) }
            .toByteArray().copyOf(Header.SIZE_BEFORE_NONCE + STREAM_PREFIX_BYTES)
        fun nuevo() = NucleoFormatos.flujoNuevoAbrir(cabecera, Secret.RawKey(clave).tipo, null, clave, appHeapKiB())
        val hechos = ArrayList<Long>()
        val sueltos = ArrayList<Long>()
        try {
            repeat(70) {
                val e = runCatching {
                    KdfLock.deriveBlocking(
                        isMainThread = { false },
                        context = FallaAlVolver().also { it.en = 1 },
                        borrar = { id: Long -> NucleoFormatos.flujoSoltar(id); sueltos += id },
                    ) { nuevo().also { hechos += it } }
                }.exceptionOrNull()
                assertTrue("not handed back", e != null)
            }
            assertEquals("each one was made", 70, hechos.size)
            assertEquals("and released, once", hechos, sueltos)
            NucleoFormatos.flujoSoltar(nuevo())
        } finally {
            (hechos - sueltos.toSet()).forEach(NucleoFormatos::flujoSoltar)
        }
        assertFalse(KdfLock.isLocked)
    }
}
