// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.KDF_NO_MEMORY_NOW
import app.seguridad.crypto.KdfParams
import app.seguridad.crypto.pk.Identity
import app.seguridad.crypto.pk.cardBytes
import app.seguridad.crypto.pk.decryptFileFor
import app.seguridad.crypto.pk.encryptFileFor
import app.seguridad.crypto.pk.parseCard
import app.seguridad.crypto.secureRandom
import app.seguridad.vault.AttachmentStore
import app.seguridad.vault.EntryType
import app.seguridad.vault.VaultCrypto
import app.seguridad.vault.VaultEntry
import app.seguridad.vault.VaultState
import app.seguridad.vault.VaultStore
import app.seguridad.vault.decryptReceivedFileToTemp
import app.seguridad.vault.newIdentityEntry
import app.seguridad.vault.openErrorMessage
import app.seguridad.vault.openIdentity
import app.seguridad.vault.sortedForShow
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom
import kotlin.coroutines.CoroutineContext

/**
 * 3.0, the round of the branch review of part 1 (RBB-2, RBB-3 and RBB-7; R14-18 and R14-19 of the director): a failure inside the
 * core ([Codigo.INTERNO]) is never told as data that is damaged, and it leaves no key and no state that is not true. The
 * core fails for real: with its state set to «not loaded», each call of the facade throws that code.
 */
class InternoTest {
    @get:Rule val tmp = TemporaryFolder()

    private val estado = Nucleo::class.java.getDeclaredField("cargado").apply { isAccessible = true }

    private fun rompe() {
        assertTrue(Nucleo.cargar())
        estado.set(null, EstadoDelNucleo.NO_CARGA)
    }

    @After fun arregla() {
        // Not null: the load is one attempt per process (NucleoCargaTest), and rompe() has checked that it is this.
        if (Nucleo.estado() == EstadoDelNucleo.NO_CARGA) estado.set(null, EstadoDelNucleo.LISTO)
        VaultCrypto.beforeDecode = {}
    }

    private fun assertInterno(que: String, f: () -> Unit) =
        assertEquals(que, Codigo.INTERNO, assertThrows(que, NucleoException::class.java) { f() }.codigo)

    private val boveda get() = File(tmp.root, "vault.bin")

    private fun store(
        compute: CoroutineDispatcher = Dispatchers.Unconfined,
        kdf: () -> KdfParams = { KdfParams(1024, 1, 1) },
        beforeCreate: suspend () -> Unit = {},
        writeFile: (File, String) -> Unit = { f, t -> f.writeText(t) },
    ) = VaultStore(boveda, Dispatchers.Unconfined, compute, now = { 5_000L }, kdf = kdf, beforeCreate = beforeCreate, writeFile = writeFile)

    // ---- RBB-3: attachments ----

    @Test fun unAdjuntoSanoNoSaleDanado() {
        val a = AttachmentStore(File(tmp.root, "att"))
        val ref = a.add(ByteArrayInputStream(ByteArray(100) { 7 }), "a.txt")
        rompe()
        assertInterno("open") { a.open(ref) }
        arregla()
        assertEquals(100, a.open(ref).size)
    }

    /** The caller: the exception goes through `VaultStore.openAttachment` to the screen's own `catch (e: Exception)`. */
    @Test fun elAlmacenDejaPasarElFalloDelAdjunto() = runTest {
        val s = store()
        s.create("maestra-de-prueba-interno".toCharArray())
        s.upsert(VaultEntry("n", EntryType.NOTE, "Nota", createdAt = 0, updatedAt = 0))
        assertTrue(s.addAttachment("n", ByteArrayInputStream(ByteArray(10)), "a.txt"))
        val id = (s.state.value as VaultState.Unlocked).entries.single().attachments.single().id
        rompe()
        val e = runCatching { s.openAttachment("n", id) }.exceptionOrNull()
        assertEquals(Codigo.INTERNO, (e as? NucleoException)?.codigo)
        assertTrue("the vault stays open", s.state.value is VaultState.Unlocked)
    }

    // ---- RBB-3: a file received ----

    private val yo = Identity(ByteArray(32) { it.toByte() })

    private fun cifrado(bytes: Int, me: Identity = yo): ByteArray = ByteArrayOutputStream().also {
        encryptFileFor(ByteArrayInputStream(ByteArray(bytes)), it, "doc.pdf", parseCard(me.cardBytes("Yo")), null)
    }.toByteArray()

    @Test fun unArchivoRecibidoSanoNoSaleDanado() {
        val file = cifrado(200_000)
        rompe()
        assertInterno("record 0") { decryptFileFor(ByteArrayInputStream(file), ByteArrayOutputStream(), yo) }
        arregla()
        // The core fails half way, after the first data record.
        val seRompe = object : ByteArrayOutputStream() {
            override fun write(b: ByteArray, off: Int, len: Int) = rompe()
        }
        assertInterno("a data record") { decryptFileFor(ByteArrayInputStream(file), seRompe, yo) }
    }

    /** The caller of the screen: nothing decrypted stays, and the text is the generic one, never the code's name. */
    @Test fun abrirLoRecibidoBorraLoSuyoYDaElTextoGenerico() {
        val root = File(tmp.root, "recibido").apply { mkdirs() }
        val entries = listOf(newIdentityEntry(0))
        val file = entries.single().openIdentity().use { cifrado(1000, it) }
        rompe()
        val e = assertThrows(NucleoException::class.java) {
            decryptReceivedFileToTemp(root, ByteArrayInputStream(file), entries)
        }
        assertEquals(emptyList<String>(), root.list()!!.toList())
        assertEquals("No se ha podido abrir. Comprueba que está completo.", openErrorMessage(e))
    }

    // ---- RBB-2: a new vault ----

    /** What was just made is not read again: after the save nothing can fail, so the state and the disk agree. */
    @Test fun crearNoReleeLoQueAcabaDeGuardar() = runTest {
        VaultCrypto.beforeDecode = { throw NucleoException(Codigo.INTERNO) }
        val s = store()
        s.create("maestra-de-prueba-interno".toCharArray(), name = "Casa")
        VaultCrypto.beforeDecode = {}
        val shown = (s.state.value as VaultState.Unlocked).data
        assertEquals("Casa", shown.name)
        // What it shows is what the file holds.
        val file = VaultCrypto.decodeFile(File(tmp.root, "vault.bin").readText())
        val key = VaultCrypto.unlock(file, "maestra-de-prueba-interno".toCharArray())
        assertEquals(VaultCrypto.read(file, key).sortedForShow(), shown)
    }

    @Test fun siElNucleoFallaAlCrearNoHayBovedaNiArchivo() = runTest {
        val s = store().also { it.load() }
        rompe()
        val e = runCatching { s.create("maestra-de-prueba-interno".toCharArray()) }.exceptionOrNull()
        assertEquals(Codigo.INTERNO, (e as? NucleoException)?.codigo)
        assertTrue(s.state.value is VaultState.NoVault)
        assertFalse(File(tmp.root, "vault.bin").exists())
    }

    /** The first array asked to [SecureRandom] is the new data key; [segundo] runs when more is asked. */
    private class Capta(private val segundo: () -> Unit) : SecureRandom() {
        var clave: ByteArray? = null
        override fun nextBytes(bytes: ByteArray) {
            if (clave == null) clave = bytes else segundo()
            bytes.fill(9)
        }
    }

    @Test fun siCrearFallaLaClaveNuevaQuedaACero() {
        val conInterno = Capta {}
        rompe()
        assertInterno("create") { VaultCrypto.create("maestra-de-prueba".toCharArray(), 0, KdfParams(1024, 1, 1), conInterno) }
        assertArrayEquals(ByteArray(32), conInterno.clave)
        arregla()
        val sinMemoria = Capta { throw OutOfMemoryError("test") }
        assertThrows(OutOfMemoryError::class.java) { VaultCrypto.create("maestra-de-prueba".toCharArray(), 0, KdfParams(1024, 1, 1), sinMemoria) }
        assertArrayEquals(ByteArray(32), sinMemoria.clave)
    }

    // ---- RBB-7: a new vault without memory, from the key made until the vault has it ----

    private val maestra get() = "maestra-de-prueba-interno".toCharArray()

    /** Creates with [s] failing by memory: the text said (never an [Error], which would close the app), and the new key. */
    private suspend fun creaSinMemoria(s: VaultStore): Pair<String?, ByteArray> {
        // The app's own generator is a lazy value: changed for one that keeps the key it fills, and put back.
        val lazy = Class.forName("app.seguridad.crypto.CryptoKt").getDeclaredField("secureRandom\$delegate").apply { isAccessible = true }.get(null)
        secureRandom // Made already, so what is put back is it.
        val valor = lazy.javaClass.getDeclaredField("_value").apply { isAccessible = true }
        val antes = valor.get(lazy)
        val capta = Capta {}
        valor.set(lazy, capta)
        val e = try {
            s.load()
            runCatching { s.create(maestra) }.exceptionOrNull()
        } finally {
            valor.set(lazy, antes)
        }
        assertTrue("$e", e is CryptoFailure)
        return e!!.message to capta.clave!!
    }

    private suspend fun assertSinBoveda(s: VaultStore) {
        val (texto, clave) = creaSinMemoria(s)
        assertEquals(KDF_NO_MEMORY_NOW, texto)
        assertArrayEquals("the new key", ByteArray(32), clave)
        assertTrue("${s.state.value}", s.state.value is VaultState.NoVault)
        assertFalse(boveda.exists())
    }

    @Test fun sinMemoriaAlOrdenarNoQuedaLaClave() = runTest {
        // [kdf] is read in the derivation: the next thing that goes to compute is the sorting.
        var derivando = false
        val compute = object : CoroutineDispatcher() {
            override fun isDispatchNeeded(context: CoroutineContext): Boolean = if (derivando) throw OutOfMemoryError("test") else false
            override fun dispatch(context: CoroutineContext, block: Runnable) = block.run()
        }
        assertSinBoveda(store(compute, kdf = { derivando = true; KdfParams(1024, 1, 1) }))
        assertTrue(derivando)
    }

    @Test fun sinMemoriaAntesDeCrearNoQuedaLaClave() = runTest {
        assertSinBoveda(store(beforeCreate = { throw OutOfMemoryError("test") }))
    }

    @Test fun sinMemoriaAlGuardarNoQuedaLaClaveNiUnEstadoFalso() = runTest {
        var falla = true
        val s = store(writeFile = { f, t -> if (falla) throw OutOfMemoryError("test") else f.writeText(t) })
        assertSinBoveda(s)
        falla = false
        s.create(maestra) // And it can be tried again.
        assertTrue(s.state.value is VaultState.Unlocked)
    }

    /** With the file already on disk the vault exists: locked, never «Crea tu bóveda», and its master opens it. */
    @Test fun sinMemoriaConElArchivoYaGuardadoQuedaBloqueada() = runTest {
        var falla = true
        val s = store(writeFile = { f, t -> f.writeText(t); if (falla) throw OutOfMemoryError("test") })
        val (texto, clave) = creaSinMemoria(s)
        assertEquals(KDF_NO_MEMORY_NOW, texto)
        assertArrayEquals(ByteArray(32), clave)
        assertTrue("${s.state.value}", s.state.value is VaultState.Locked)
        falla = false
        s.unlock(maestra)
        assertTrue(s.state.value is VaultState.Unlocked)
    }

    /** A save of the vault already open that runs out of memory wipes only its own copy of the key: the vault still saves. */
    @Test fun sinMemoriaAlGuardarLaBovedaAbiertaConservaSuClave() = runTest {
        var falla = false
        val s = store(writeFile = { f, t -> if (falla) throw OutOfMemoryError("test") else f.writeText(t) }).also { it.load() }
        s.create(maestra)
        falla = true
        assertTrue(runCatching { s.upsert(VaultEntry("a", EntryType.NOTE, "A", createdAt = 0, updatedAt = 0)) }.exceptionOrNull() is OutOfMemoryError)
        falla = false
        assertTrue((s.state.value as VaultState.Unlocked).entries.isEmpty())
        s.upsert(VaultEntry("b", EntryType.NOTE, "B", createdAt = 0, updatedAt = 0))
        s.lock()
        s.unlock(maestra)
        assertEquals(listOf("B"), (s.state.value as VaultState.Unlocked).entries.map { it.title })
    }

    /** The last master check is bookkeeping: without memory to write it, the vault opens all the same, as with a full disk. */
    @Test fun sinMemoriaAlApuntarElDesbloqueoSeAbreIgual() = runTest {
        var falla = false
        val s = store(writeFile = { f, t -> if (falla) throw OutOfMemoryError("test") else f.writeText(t) }).also { it.load() }
        s.create(maestra)
        s.lock()
        falla = true
        s.unlock(maestra)
        assertTrue(s.state.value is VaultState.Unlocked)
    }
}
