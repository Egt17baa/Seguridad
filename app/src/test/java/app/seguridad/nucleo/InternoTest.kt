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
import app.seguridad.vault.ReplacePrepared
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
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn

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
        io: CoroutineDispatcher = Dispatchers.Unconfined,
        beforeReplace: suspend () -> ReplacePrepared = { ReplacePrepared(false) {} },
    ) = VaultStore(
        boveda, io, compute, now = { 5_000L }, kdf = kdf, beforeCreate = beforeCreate, writeFile = writeFile, beforeReplace = beforeReplace,
    )

    /** Runs in place; while [falla] is true, going to it runs out of memory (only the next time with [unaVez]). */
    private class SinMemoria(private val unaVez: Boolean = false) : CoroutineDispatcher() {
        var falla = false
        override fun isDispatchNeeded(context: CoroutineContext): Boolean {
            if (!falla) return false
            if (unaVez) falla = false
            throw OutOfMemoryError("test")
        }
        override fun dispatch(context: CoroutineContext, block: Runnable) = block.run()
    }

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
        val compute = SinMemoria()
        assertSinBoveda(store(compute, kdf = { derivando = true; compute.falla = true; KdfParams(1024, 1, 1) }))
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

    // ---- DIR-1 (R14-27): what is on disk is never supposed without reading it ----

    /**
     * An old vault still in its place (it could not be set aside), the write of the new one failed, and no memory to read
     * the file: the new vault, never written, must not pass for the one on disk, or its first save would go over the old one.
     */
    @Test fun sinMemoriaParaLeerElDiscoNoSeSuponeQueEsLaNueva() = runTest {
        val vieja = "maestra-de-la-antigua".toCharArray()
        VaultStore(boveda, Dispatchers.Unconfined, Dispatchers.Unconfined, now = { 4_000L }, kdf = { KdfParams(1024, 1, 1) }).also { it.load(); it.create(vieja) }
        val antigua = boveda.readBytes()
        boveda.delete()
        val io = SinMemoria()
        var falla = true
        val s = store(io = io, writeFile = { f, t -> if (falla) { io.falla = true; throw OutOfMemoryError("test") } else f.writeText(t) })
        s.load()
        boveda.writeBytes(antigua) // Not readable at the start; here again since.
        val tapa = File(tmp.root, "vault.bin.bad-5000/x").apply { parentFile!!.mkdirs(); writeText("x") } // keepAside cannot rename.
        assertEquals(KDF_NO_MEMORY_NOW, runCatching { s.create(maestra) }.exceptionOrNull()?.message)
        io.falla = false
        falla = false
        assertArrayEquals(antigua, boveda.readBytes())
        // The master of the vault that was never written opens nothing, and nothing goes over the old file.
        runCatching { s.unlock(maestra) }
        assertArrayEquals("the old vault", antigua, boveda.readBytes())
        assertTrue("${s.state.value}", s.state.value is VaultState.NoVault)
        // Tried again, once it can be set aside: the old one is kept whole.
        tapa.parentFile!!.deleteRecursively()
        s.create(maestra)
        assertTrue(s.state.value is VaultState.Unlocked)
        assertArrayEquals(antigua, File(tmp.root, "vault.bin.bad-5000").readBytes())
    }

    // ---- R14-26: an import without memory, after its settings: the key, the attachments and the settings, as with any failure ----

    /** The 32-byte arrays that the callers of a suspended function keep: the key an import holds while it asks its settings. */
    private suspend fun clavesDeQuienLlama(): List<ByteArray> = suspendCoroutineUninterceptedOrReturn { c ->
        val claves = ArrayList<ByteArray>()
        var k: Any? = c
        while (k != null) {
            var clase: Class<*>? = k.javaClass
            var siguiente: Any? = null
            while (clase != null && clase != Any::class.java) {
                for (f in clase.declaredFields.filterNot { java.lang.reflect.Modifier.isStatic(it.modifiers) }) {
                    if (!clase.name.startsWith("app.") && f.name != "completion") continue
                    val v = f.apply { isAccessible = true }.get(k)
                    if (v is ByteArray && v.size == 32) claves += v
                    if (f.name == "completion") siguiente = v
                }
                clase = clase.superclass
            }
            k = siguiente
        }
        claves
    }

    private class Importa(val s: VaultStore, val claves: () -> List<ByteArray>, val deshechos: () -> Int)

    /** A store whose import keeps its key for the test and counts each undo; [alEmpezar] runs in its settings' step. */
    private fun importa(io: CoroutineDispatcher = Dispatchers.Unconfined, writeFile: (File, String) -> Unit = { f, t -> f.writeText(t) }, alEmpezar: () -> Unit): Importa {
        var claves = emptyList<ByteArray>()
        var deshechos = 0
        val s = store(io = io, writeFile = writeFile, beforeReplace = {
            claves = clavesDeQuienLlama()
            alEmpezar()
            ReplacePrepared(false) { deshechos++ }
        })
        return Importa(s, { claves }, { deshechos })
    }

    private fun assertClaveBorrada(i: Importa) {
        assertTrue("the key was seen", i.claves().isNotEmpty())
        for (k in i.claves()) assertArrayEquals("the key of the copy", ByteArray(32), k)
    }

    private fun adjuntos() = File(tmp.root, "att").listFiles().orEmpty().associate { it.name to it.readBytes().toList() }

    /** Fills an open vault with one note and its attachment, and gives its copy. */
    private suspend fun copiaConAdjunto(s: VaultStore): ByteArray {
        s.load()
        s.create(maestra)
        s.upsert(VaultEntry("n", EntryType.NOTE, "Nota", createdAt = 0, updatedAt = 0))
        assertTrue(s.addAttachment("n", ByteArrayInputStream(ByteArray(10) { 3 }), "a.txt"))
        return ByteArrayOutputStream().also { assertTrue(s.exportBackup(it)) }.toByteArray()
    }

    /** The import fails with the same [OutOfMemoryError], and the open vault is as before it: open, its file and its attachment. */
    private suspend fun assertImportarNoCambiaNada(i: Importa, copia: ByteArray, disco: ByteArray, antes: Map<String, List<Byte>>) {
        assertTrue(runCatching { i.s.importReplace(ByteArrayInputStream(copia), maestra) }.exceptionOrNull() is OutOfMemoryError)
        assertClaveBorrada(i)
        assertEquals("the settings are put back once", 1, i.deshechos())
        assertArrayEquals(disco, boveda.readBytes())
        assertEquals(antes, adjuntos())
        val e = (i.s.state.value as VaultState.Unlocked).entries.single()
        assertArrayEquals(ByteArray(10) { 3 }, i.s.openAttachment("n", e.attachments.single().id))
    }

    @Test fun importarSinMemoriaAlMoverLosAdjuntosDeshaceTodo() = runTest {
        // With the vault open, the next thing that goes to io after the settings is the move of the attachments.
        val io = SinMemoria(unaVez = true)
        val i = importa(io) { io.falla = true }
        val copia = copiaConAdjunto(i.s)
        assertImportarNoCambiaNada(i, copia, boveda.readBytes(), adjuntos())
    }

    @Test fun importarSinMemoriaAlGuardarConAdjuntosDeshaceTodo() = runTest {
        var falla = false
        val i = importa(writeFile = { f, t -> if (falla) throw OutOfMemoryError("test") else f.writeText(t) }) { falla = true }
        val copia = copiaConAdjunto(i.s)
        assertImportarNoCambiaNada(i, copia, boveda.readBytes(), adjuntos())
    }

    @Test fun importarSinMemoriaAlGuardarSinAdjuntosDeshaceLosAjustes() = runTest {
        var falla = false
        val i = importa(writeFile = { f, t -> if (falla) throw OutOfMemoryError("test") else f.writeText(t) }) { falla = true }
        i.s.load()
        i.s.create(maestra)
        val export = boveda.readText()
        assertTrue(runCatching { i.s.importReplace(export, maestra) }.exceptionOrNull() is OutOfMemoryError)
        assertClaveBorrada(i)
        assertEquals(1, i.deshechos())
        assertEquals(export, boveda.readText())
        assertTrue(i.s.state.value is VaultState.Unlocked)
    }

    /** With no vault, before anything is written: setting aside the file that is there. */
    @Test fun importarSinMemoriaAlApartarElArchivoDeshaceLosAjustes() = runTest {
        val origen = store().also { it.load(); it.create(maestra) }
        origen.lock()
        val export = boveda.readText()
        boveda.delete()
        val io = SinMemoria()
        val i = importa(io) { io.falla = true }
        i.s.load()
        assertTrue(runCatching { i.s.importReplace(export, maestra) }.exceptionOrNull() is OutOfMemoryError)
        assertClaveBorrada(i)
        assertEquals(1, i.deshechos())
        assertTrue(i.s.state.value is VaultState.NoVault)
        assertFalse(boveda.exists())
    }

    /** In the settings' own step: nothing to undo, but the key is wiped too. */
    @Test fun importarSinMemoriaEnLosAjustesBorraLaClave() = runTest {
        val i = importa { throw OutOfMemoryError("test") }
        i.s.load()
        i.s.create(maestra)
        val export = boveda.readText()
        assertTrue(runCatching { i.s.importReplace(export, maestra) }.exceptionOrNull() is OutOfMemoryError)
        assertClaveBorrada(i)
        assertEquals(0, i.deshechos())
        assertEquals(export, boveda.readText())
    }

    /** `moveIn` cut half way, at the second file: the first one goes and what it displaced comes back. */
    @Test fun sinMemoriaAMitadDeMoverLosAdjuntosVuelvenLosDeAntes() {
        val s = store()
        val (a, b) = "a".repeat(32) to "b".repeat(32)
        val att = File(tmp.root, "att").apply { mkdirs() }
        File(att, "$a.bin").writeText("el de antes")
        val temp = File(tmp.root, "import-x").apply { mkdirs() }
        val nuevo = File(temp, a).apply { writeText("el nuevo") }
        val archivos = object : AbstractMap<String, File>() {
            override val entries = setOf(java.util.AbstractMap.SimpleEntry(a, nuevo))
            override fun get(key: String): File? = if (key == b) throw OutOfMemoryError("test") else super.get(key)
        }
        val mueve = VaultStore::class.java.getDeclaredMethod("moveIn", Set::class.java, Map::class.java, File::class.java).apply { isAccessible = true }
        val e = assertThrows(java.lang.reflect.InvocationTargetException::class.java) { mueve.invoke(s, setOf(a, b), archivos, temp) }
        assertTrue("${e.cause}", e.cause is OutOfMemoryError)
        assertEquals("el de antes", File(att, "$a.bin").readText())
        assertEquals(listOf("$a.bin"), att.list()!!.toList())
    }
}
