// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.KdfParams
import app.seguridad.crypto.pk.Identity
import app.seguridad.crypto.pk.cardBytes
import app.seguridad.crypto.pk.decryptFileFor
import app.seguridad.crypto.pk.encryptFileFor
import app.seguridad.crypto.pk.parseCard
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
import kotlinx.coroutines.Dispatchers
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

/**
 * 3.0, the round of the branch review of part 1 (RBB-2 and RBB-3; R14-18 and R14-19 of the director): a failure inside the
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

    private fun store() =
        VaultStore(File(tmp.root, "vault.bin"), Dispatchers.Unconfined, Dispatchers.Unconfined, now = { 5_000L }, kdf = { KdfParams(1024, 1, 1) })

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
}
