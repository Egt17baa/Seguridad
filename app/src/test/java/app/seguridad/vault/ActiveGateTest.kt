// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import app.seguridad.crypto.KdfParams
import app.seguridad.crypto.CryptoFailure
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoNativo
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.coroutines.CoroutineContext

/**
 * 2.0, tarea 10 (n-1 y n-2 de la fase A): un cambio de bóveda en mitad de un desbloqueo, después de la primera
 * comprobación de bóveda activa. Con la maestra, durante Argon2id; con la huella, mientras se descifra la bóveda. En
 * los dos casos, la segunda comprobación, justo antes de escribir, deja el archivo como estaba, la bóveda bloqueada y
 * la marca del reloj sin tocar.
 */
class ActiveGateTest {
    @get:Rule val tmp = TemporaryFolder()

    private val master = "maestra-de-prueba-puerta"
    private val kdfParams = KdfParams(1024, 1, 1)
    private fun file() = File(tmp.root, "vault.bin")

    /** A vault made and locked, and its data key (what the fingerprint would release). */
    private suspend fun made(): ByteArray {
        val s = VaultStore(file(), Dispatchers.Unconfined, Dispatchers.Unconfined, kdf = { kdfParams })
        s.load()
        s.create(master.toCharArray())
        val key = s.dataKeyCopy()!!
        s.lock()
        return key
    }

    /** n-2: the switch happens while Argon2id runs ([kdf] is read by the master's check, after the first gate). */
    @Test fun aSwitchDuringArgon2idWritesNothing() = runTest {
        made()
        val before = file().readBytes()
        var switched = false
        var armed = false
        var resets = 0
        val s = VaultStore(
            file(), Dispatchers.Unconfined, Dispatchers.Unconfined,
            kdf = { if (armed) switched = true; kdfParams },
            onClockReset = { resets++ },
            active = { !switched },
        )
        s.load()
        armed = true
        s.unlock(master.toCharArray())
        assertTrue("It was the active one when it started", switched)
        assertEquals(VaultState.Locked, s.state.value)
        assertArrayEquals("The file, byte for byte", before, file().readBytes())
        assertEquals("The clock mark is not lowered", 0, resets)
    }

    /** n-1: the switch happens while the fingerprint's unlock decrypts the vault (after the trash's mark is read). */
    @Test fun aSwitchDuringTheFingerprintsDecryptionWritesNothing() = runTest {
        val key = made()
        val before = file().readBytes()
        var switched = false
        var armed = false
        val s = VaultStore(
            file(), Dispatchers.Unconfined, Dispatchers.Unconfined,
            kdf = { kdfParams },
            trashClockMark = { if (armed) switched = true; 0L },
            active = { !switched },
        )
        s.load()
        armed = true
        s.unlockWithKey(key.copyOf())
        assertTrue(switched)
        assertEquals(VaultState.Locked, s.state.value)
        assertArrayEquals("The file, byte for byte", before, file().readBytes())
        // Not switched: the same key opens it.
        armed = false
        switched = false
        s.unlockWithKey(key)
        assertTrue(s.state.value is VaultState.Unlocked)
    }

    // ---- 3.0, part 1, R8-1 (P-1): the fingerprint's key is checked on compute, not on the caller's thread ----

    /**
     * A «compute» that runs its work at once, on this thread, and does [antes] just before its job number [trabajo] once
     * armed (the first unless said otherwise): for the fingerprint's unlock, the first is [VaultCrypto.authenticated], so
     * whatever [antes] does happens during that hop.
     */
    private class ComputeConGancho(private var trabajo: Int = 1) : CoroutineDispatcher() {
        var antes: (() -> Unit)? = null

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (antes != null && --trabajo <= 0) antes?.also { antes = null }?.invoke()
            block.run()
        }
    }

    /** B-2 of the review of task 3.7: the first gate, before the vault is even read: the key is wiped all the same. */
    @Test fun aFingerprintForAVaultNoLongerShownWipesItsKey() = runTest {
        val key = made()
        val before = file().readBytes()
        val s = VaultStore(file(), Dispatchers.Unconfined, Dispatchers.Unconfined, kdf = { kdfParams }, active = { false })
        s.load()
        s.unlockWithKey(key)
        assertEquals(VaultState.Locked, s.state.value)
        assertTrue("The key is wiped", key.all { it == 0.toByte() })
        assertArrayEquals("The file, byte for byte", before, file().readBytes())
    }

    /** B-2: the last gate: the switch comes as the vault is encrypted again (check, read and write: the third job). */
    @Test fun aSwitchWhileTheVaultIsEncryptedAgainWipesTheKey() = runTest {
        val key = made()
        val before = file().readBytes()
        var switched = false
        val compute = ComputeConGancho(trabajo = 3)
        val s = VaultStore(file(), Dispatchers.Unconfined, compute, kdf = { kdfParams }, active = { !switched })
        s.load()
        compute.antes = { switched = true }
        s.unlockWithKey(key)
        assertTrue("The switch came", switched)
        assertEquals(VaultState.Locked, s.state.value)
        assertTrue("The key is wiped", key.all { it == 0.toByte() })
        assertArrayEquals("The file, byte for byte", before, file().readBytes())
    }

    /** A key that does not authenticate the vault: another vault's. */
    private fun ajena() = ByteArray(32) { (it + 1).toByte() }

    /** The switch happens while the key is checked, and the key is another vault's: nothing at all for the one not shown. */
    @Test fun aSwitchWhileTheKeyIsCheckedIsNeverAStaleFingerprint() = runTest {
        made()
        val before = file().readBytes()
        var switched = false
        val compute = ComputeConGancho()
        val s = VaultStore(file(), Dispatchers.Unconfined, compute, kdf = { kdfParams }, active = { !switched })
        s.load()
        val key = ajena()
        var off = 0
        val errors = mutableListOf<String>()
        compute.antes = { switched = true }
        launchUnlockWithKey(s, key, onWrongKey = { off++ }) { errors += it }.join()
        assertTrue("The switch came during the check", switched)
        assertEquals("The fingerprint of the vault no longer shown stays on", 0, off)
        assertEquals("No text either", emptyList<String>(), errors)
        assertEquals(VaultState.Locked, s.state.value)
        assertTrue("The key is wiped", key.all { it == 0.toByte() })
        assertArrayEquals("The file, byte for byte", before, file().readBytes())
    }

    /**
     * RR-4 of the re-review of task 1.8: a switch that comes with a failure is still a switch. Out of memory while the key
     * is checked or while the entries are read, and entries that authenticate but do not decode: no text for the vault no
     * longer shown, and its key wiped.
     */
    @Test fun aSwitchTogetherWithAFailureSaysNothing() = runTest {
        val key = made()
        val before = file().readBytes()
        assertTrue(Nucleo.cargar())
        val fallos = listOf<Pair<String, () -> Unit>>(
            "no memory in the check" to { NucleoNativo.probarReservaFalla(1) },
            "no memory in the reading" to { VaultCrypto.beforeDecode = { throw OutOfMemoryError("test") } },
            "entries that do not decode" to { VaultCrypto.beforeDecode = { throw CryptoFailure("test") } },
        )
        for ((caso, fallo) in fallos) for (cambia in listOf(true, false)) {
            var switched = false
            val compute = ComputeConGancho()
            val s = VaultStore(file(), Dispatchers.Unconfined, compute, kdf = { kdfParams }, active = { !switched })
            s.load()
            val given = key.copyOf()
            var off = 0
            val errors = mutableListOf<String>()
            try {
                compute.antes = {
                    fallo()
                    // In the check, during it; in the reading, just before the entries are decoded.
                    val decode = VaultCrypto.beforeDecode
                    if (caso == "no memory in the check") switched = cambia else VaultCrypto.beforeDecode = { switched = cambia; decode() }
                }
                launchUnlockWithKey(s, given, onWrongKey = { off++ }) { errors += it }.join()
            } finally {
                NucleoNativo.probarReservaFalla(0)
                VaultCrypto.beforeDecode = {}
            }
            assertEquals("$caso: switched", cambia, switched)
            // Without the switch, the same failure has its text: the failure is real.
            assertEquals("$caso, switched $cambia: texts", if (cambia) 0 else 1, errors.size)
            assertEquals("$caso: the fingerprint stays on", 0, off)
            assertEquals(caso, VaultState.Locked, s.state.value)
            assertTrue("$caso: the key is wiped", given.all { it == 0.toByte() })
            assertArrayEquals("$caso: the file", before, file().readBytes())
        }
    }

    /** A lock while the key is checked: the vault stays locked and the key wiped, as with one during the reading. */
    @Test fun aLockWhileTheKeyIsCheckedLeavesItLocked() = runTest {
        val key = made()
        val compute = ComputeConGancho()
        val s = VaultStore(file(), Dispatchers.Unconfined, compute, kdf = { kdfParams })
        s.load()
        val given = key.copyOf()
        var decoded = 0
        var locked = false
        VaultCrypto.beforeDecode = { decoded++ }
        try {
            compute.antes = {
                assertEquals("Before the entries are read", 0, decoded)
                s.lock()
                locked = true
            }
            s.unlockWithKey(given)
        } finally {
            VaultCrypto.beforeDecode = {}
        }
        assertTrue(locked)
        assertEquals(VaultState.Locked, s.state.value)
        assertNull(s.dataKeyCopy())
        assertTrue("The key is wiped", given.all { it == 0.toByte() })
        s.unlockWithKey(key)
        assertTrue("Without the lock, the same key opens it", s.state.value is VaultState.Unlocked)
    }

    /**
     * Out of memory in the core while the key is checked (each of the three allocations of `aead`): [VAULT_NO_MEMORY],
     * never a stale fingerprint nor an [OutOfMemoryError] that would close the app; locked, the key wiped.
     */
    @Test fun noMemoryWhileTheKeyIsCheckedIsNotAStaleFingerprint() = runTest {
        val key = made()
        val before = file().readBytes()
        assertTrue(Nucleo.cargar())
        val s = VaultStore(file(), Dispatchers.Unconfined, Dispatchers.Unconfined, kdf = { kdfParams })
        s.load()
        for (n in 1..3) {
            val given = key.copyOf()
            var off = 0
            var text: String? = null
            try {
                NucleoNativo.probarReservaFalla(n)
                try {
                    s.unlockWithKey(given)
                } catch (e: StaleBiometricKey) {
                    off++
                } catch (e: CryptoFailure) {
                    text = e.message
                }
            } finally {
                NucleoNativo.probarReservaFalla(0)
            }
            assertEquals("allocation $n", VAULT_NO_MEMORY, text)
            assertEquals("allocation $n: the fingerprint stays on", 0, off)
            assertEquals("allocation $n", VaultState.Locked, s.state.value)
            assertTrue("allocation $n: the key is wiped", given.all { it == 0.toByte() })
            assertArrayEquals("allocation $n: the file", before, file().readBytes())
        }
        // The same through the screen's launch: its text, and onWrongKey never runs.
        var off = 0
        val errors = mutableListOf<String>()
        try {
            NucleoNativo.probarReservaFalla(1)
            launchUnlockWithKey(s, key.copyOf(), onWrongKey = { off++ }) { errors += it }.join()
        } finally {
            NucleoNativo.probarReservaFalla(0)
        }
        assertEquals(0 to listOf(VAULT_NO_MEMORY), off to errors)
        s.unlockWithKey(key)
        assertTrue(s.state.value is VaultState.Unlocked)
    }
}
