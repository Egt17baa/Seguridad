// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import java.time.ZoneOffset
import java.io.OutputStream
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CoroutineScope
import app.seguridad.settings.withResult
import app.seguridad.imports.planImport
import app.seguridad.imports.importedEntry
import app.seguridad.imports.MergePlan
import app.seguridad.imports.ImportedItem
import app.seguridad.imports.ImportRead
import app.seguridad.imports.ImportOutcome
import app.seguridad.imports.ImportFormat
import app.seguridad.imports.ImportFlow
import app.seguridad.imports.IMPORT_COPY_FAILED
import app.seguridad.imports.DuplicateChoice
import app.seguridad.vault.a6PartialText
import app.seguridad.vault.BackupTargetSettings
import app.seguridad.vault.BackupTarget
import app.seguridad.vault.BackupSchedule
import app.seguridad.vault.BackupFile
import app.seguridad.vault.BackupEntry
import app.seguridad.vault.AutoBackupResult
import app.seguridad.vault.AutoBackup
import app.seguridad.vault.AUTO_BACKUP_REPLACE_WAITS
import app.seguridad.vault.AUTO_BACKUP_OLD_NOT_DELETED_NO_RETRY
import app.seguridad.vault.AUTO_BACKUP_OLD_NOT_DELETED
import app.seguridad.vault.AUTO_BACKUP_FAILED
import app.seguridad.vault.AUTO_BACKUP_DEBOUNCE_MS
import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.KDF_NO_MEMORY_NOW
import app.seguridad.crypto.KdfParams
import app.seguridad.crypto.pk.IdentidadesDePrueba
import app.seguridad.crypto.pk.Identity
import app.seguridad.crypto.pk.cardBytes
import app.seguridad.crypto.pk.decryptFileFor
import app.seguridad.crypto.pk.encryptFileFor
import app.seguridad.crypto.pk.parseCard
import app.seguridad.crypto.secureRandom
import app.seguridad.vault.SAVE_NO_MEMORY
import app.seguridad.vault.COPY_NO_MEMORY
import app.seguridad.vault.AttachmentStore
import app.seguridad.vault.EntryType
import app.seguridad.vault.ReplacePrepared
import app.seguridad.vault.CopyReadStep
import app.seguridad.vault.VaultCrypto
import app.seguridad.vault.beforeCopyRead
import app.seguridad.vault.VaultData
import app.seguridad.vault.VaultEntry
import app.seguridad.vault.VaultFile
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
import java.io.IOException
import java.security.SecureRandom
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn

/**
 * 3.0, the round of the branch review of part 1 (RBB-2, RBB-3 and RBB-7; R14-18 and R14-19 of the director): a failure inside the
 * core ([Codigo.INTERNO]) is never told as data that is damaged, and it leaves no key and no state that is not true. The
 * core fails for real: with its state set to «not loaded», each call of the facade throws that code.
 */
@OptIn(ExperimentalCoroutinesApi::class)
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
        beforeCopyRead = {}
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
        onClockSeen: (Long) -> Unit = {},
        onClockReset: (Long) -> Unit = {},
        archivo: File = boveda,
    ) = VaultStore(
        archivo, io, compute, now = { 5_000L }, kdf = kdf, beforeCreate = beforeCreate, writeFile = writeFile, beforeReplace = beforeReplace,
        onClockSeen = onClockSeen, onClockReset = onClockReset,
    )

    /** Runs in place; the hop number [en] from now does its work and fails as it comes back (0: none). */
    private class FallaAlVolver : CoroutineDispatcher() {
        var en = 0
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            block.run()
            if (en > 0 && --en == 0) throw OutOfMemoryError("test")
        }
    }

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

    @get:Rule val ids = IdentidadesDePrueba()
    private val yo by lazy { ids.de(ByteArray(32) { it.toByte() }) }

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
        assertEquals("No se ha podido abrir. Inténtalo otra vez y, si sigue igual, comprueba que está completo.", openErrorMessage(e))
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
        assertDice(Sabido.NO_SE_SABE.frase, runCatching { s.upsert(VaultEntry("a", EntryType.NOTE, "A", createdAt = 0, updatedAt = 0)) })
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
     * An old vault, sound, back in its place since the start. 3.0, task 3.1: the creation reads it before anything, so it is
     * found, never set aside nor written over, and its own master opens it. (What happens with no memory to read the disk after
     * a failed creation is in [creadaYSinMemoriaParaLeerlaNoSePierde] and in ApartarTest.)
     */
    @Test fun sinMemoriaParaLeerElDiscoNoSeSuponeQueEsLaNueva() = runTest {
        val vieja = "maestra-de-la-antigua".toCharArray()
        VaultStore(boveda, Dispatchers.Unconfined, Dispatchers.Unconfined, now = { 4_000L }, kdf = { KdfParams(1024, 1, 1) }).also { it.load(); it.create(vieja) }
        val antigua = boveda.readBytes()
        boveda.delete()
        val s = store()
        s.load()
        boveda.writeBytes(antigua) // Not readable at the start; here again since.
        val e = runCatching { s.create(maestra) }.exceptionOrNull()
        assertTrue("$e", e is IllegalStateException)
        assertTrue("${s.state.value}", s.state.value is VaultState.Locked)
        assertArrayEquals("the old vault", antigua, boveda.readBytes())
        assertEquals(emptyList<String>(), tmp.root.list()!!.filter { ".bad-" in it })
        // The master of the vault that was never made opens nothing; its own does.
        assertTrue(runCatching { s.unlock(maestra) }.exceptionOrNull() is CryptoFailure)
        s.unlock(vieja)
        assertTrue(s.state.value is VaultState.Unlocked)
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
    private fun importa(
        io: CoroutineDispatcher = Dispatchers.Unconfined,
        writeFile: (File, String) -> Unit = { f, t -> f.writeText(t) },
        onClockSeen: (Long) -> Unit = {},
        onClockReset: (Long) -> Unit = {},
        alDeshacer: () -> Unit = {},
        alEmpezar: () -> Unit,
    ): Importa {
        var claves = emptyList<ByteArray>()
        var deshechos = 0
        val s = store(io = io, writeFile = writeFile, onClockSeen = onClockSeen, onClockReset = onClockReset, beforeReplace = {
            claves = clavesDeQuienLlama()
            alEmpezar()
            ReplacePrepared(false) { deshechos++; alDeshacer() }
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

    /** 3.0, task 3.2: running out of memory is a [CryptoFailure] with [texto], never an [Error]. */
    private fun assertDice(texto: String, r: Result<*>) {
        val e = r.exceptionOrNull()
        assertTrue("$e", e is CryptoFailure)
        assertEquals(texto, e!!.message)
    }

    /** The import fails saying [texto], and the open vault is as before it: open, its file and its attachment. */
    private suspend fun assertImportarNoCambiaNada(i: Importa, copia: ByteArray, disco: ByteArray, antes: Map<String, List<Byte>>, texto: String) {
        assertDice(texto, runCatching { i.s.importReplace(ByteArrayInputStream(copia), maestra) })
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
        assertImportarNoCambiaNada(i, copia, boveda.readBytes(), adjuntos(), COPY_NO_MEMORY)
    }

    @Test fun importarSinMemoriaAlGuardarConAdjuntosDeshaceTodo() = runTest {
        var falla = false
        val i = importa(writeFile = { f, t -> if (falla) throw OutOfMemoryError("test") else f.writeText(t) }) { falla = true }
        val copia = copiaConAdjunto(i.s)
        assertImportarNoCambiaNada(i, copia, boveda.readBytes(), adjuntos(), Sabido.NO_SE_SABE.frase)
    }

    @Test fun importarSinMemoriaAlGuardarSinAdjuntosDeshaceLosAjustes() = runTest {
        var falla = false
        val i = importa(writeFile = { f, t -> if (falla) throw OutOfMemoryError("test") else f.writeText(t) }) { falla = true }
        i.s.load()
        i.s.create(maestra)
        val export = boveda.readText()
        assertDice(Sabido.NO_SE_SABE.frase, runCatching { i.s.importReplace(export, maestra) })
        assertClaveBorrada(i)
        assertEquals(1, i.deshechos())
        assertEquals(export, boveda.readText())
        assertTrue(i.s.state.value is VaultState.Unlocked)
    }

    /** With no vault, before anything is written: going to save. Setting aside goes before the settings since task 3.1. */
    @Test fun importarSinMemoriaAlPasarAGuardarDeshaceLosAjustes() = runTest {
        val origen = store().also { it.load(); it.create(maestra) }
        origen.lock()
        val export = boveda.readText()
        boveda.delete()
        val io = SinMemoria()
        val i = importa(io) { io.falla = true }
        i.s.load()
        assertDice(COPY_NO_MEMORY, runCatching { i.s.importReplace(export, maestra) })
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
        assertDice(COPY_NO_MEMORY, runCatching { i.s.importReplace(export, maestra) })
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

    // ---- CR-3 to CR-5 (review of the delta): an import whose vault is already written, and what fails while undoing ----

    private val otraMaestra get() = "maestra-de-la-copia".toCharArray()

    /** The copy of another vault, with its own master and one note, «c»: a .sgbak with an attachment, or the JSON export. */
    private suspend fun otraCopia(conAdjunto: Boolean = true): ByteArray {
        val archivo = File(tmp.newFolder(), "vault.bin")
        val s = store(archivo = archivo)
        s.load()
        s.create(otraMaestra)
        s.upsert(VaultEntry("c", EntryType.NOTE, "De la copia", createdAt = 0, updatedAt = 0))
        if (conAdjunto) assertTrue(s.addAttachment("c", ByteArrayInputStream(ByteArray(10) { 4 }), "c.txt"))
        return if (!conAdjunto) archivo.readBytes() else ByteArrayOutputStream().also { assertTrue(s.exportBackup(it)) }.toByteArray()
    }

    private suspend fun VaultStore.conSuNota() {
        load()
        create(maestra)
        upsert(VaultEntry("n", EntryType.NOTE, "Nota", createdAt = 0, updatedAt = 0))
        assertTrue(addAttachment("n", ByteArrayInputStream(ByteArray(10) { 3 }), "a.txt"))
    }

    /** The imported vault is the open one and the one on disk, with its attachment if it brings one: here and after a restart. */
    private suspend fun assertImportada(s: VaultStore, conAdjunto: Boolean) {
        suspend fun mira(v: VaultStore) {
            val e = (v.state.value as VaultState.Unlocked).entries.single()
            assertEquals("c", e.id)
            if (conAdjunto) assertArrayEquals(ByteArray(10) { 4 }, v.openAttachment("c", e.attachments.single().id))
        }
        mira(s)
        assertEquals(if (conAdjunto) 1 else 0, adjuntos().size)
        val otra = store().also { it.load(); it.unlock(otraMaestra) }
        mira(otra)
    }

    /** CR-3: the memory runs out as the save comes back, with the file written: the import is saved, and nothing is undone. */
    @Test fun importarConElArchivoYaEscritoNoSeDeshace() = runTest {
        for ((conBoveda, conAdjunto) in listOf(false to true, true to true, false to false, true to false)) {
            val caso = "with a vault open: $conBoveda, with an attachment: $conAdjunto"
            tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
            val copia = otraCopia(conAdjunto)
            val io = FallaAlVolver()
            // The hops to io after the settings: moving (attachments) and the save. Setting aside goes before them (task 3.1).
            var cuenta = false
            var escrita = false
            val i = importa(io, writeFile = { f, t -> f.writeText(t); if (cuenta) escrita = true }) {
                io.en = 1 + (if (conAdjunto) 1 else 0)
                cuenta = true
            }
            if (conBoveda) i.s.conSuNota() else i.s.load()
            val e = runCatching { i.s.importReplace(ByteArrayInputStream(copia), otraMaestra) }.exceptionOrNull()
            assertEquals("$caso: the hop that fails is reached", 0, io.en)
            assertTrue("$caso: with the file already written", escrita)
            assertEquals(caso, null, e)
            assertEquals("$caso: the settings stay", 0, i.deshechos())
            assertImportada(i.s, conAdjunto)
        }
    }

    /** CR-4: the move of the attachments is done and fails as it comes back: they go back all the same. */
    @Test fun importarQueFallaAlVolverDeMoverDevuelveLosAdjuntos() = runTest {
        val copia = otraCopia()
        val io = FallaAlVolver()
        val i = importa(io) { io.en = 1 }
        i.s.conSuNota()
        val antes = adjuntos()
        val disco = boveda.readBytes()
        assertTrue(runCatching { i.s.importReplace(ByteArrayInputStream(copia), otraMaestra) }.isFailure)
        assertEquals("none of the copy's stays", antes, adjuntos())
        assertArrayEquals(disco, boveda.readBytes())
        assertEquals(1, i.deshechos())
        assertClaveBorrada(i)
        assertEquals("n", (i.s.state.value as VaultState.Unlocked).entries.single().id)
    }

    /** CR-4: what goes wrong while undoing never hides the first error. */
    @Test fun unErrorAlDeshacerNoTapaElPrimero() = runTest {
        var falla = false
        val i = importa(writeFile = { f, t -> if (falla) throw OutOfMemoryError("test") else f.writeText(t) }, alDeshacer = { throw StackOverflowError("undo") }) { falla = true }
        val copia = copiaConAdjunto(i.s)
        assertImportarNoCambiaNada(i, copia, boveda.readBytes(), adjuntos(), Sabido.NO_SE_SABE.frase)
    }

    private fun movido(target: File, displaced: File?): Any =
        Class.forName("app.seguridad.vault.VaultStore\$Moved").declaredConstructors.first { it.parameterCount == 2 }.apply { isAccessible = true }.newInstance(target, displaced)

    private fun devuelve(vararg moved: Any) {
        VaultStore::class.java.getDeclaredMethod("putBack", List::class.java).apply { isAccessible = true }.invoke(store(), moved.toList())
    }

    /** CR-4: an [Error] with one attachment does not keep the others from going back; one noted and never set aside stays. */
    @Test fun unErrorConUnAdjuntoNoImpideDevolverLosDemas() {
        fun f(name: String, text: String? = null) = File(tmp.root, name).apply { if (text != null) writeText(text) }
        val roto = object : File(tmp.root, "roto") { override fun toPath(): java.nio.file.Path = throw OutOfMemoryError("test") }
        roto.writeText("x")
        val quieto = f("quieto.bin", "el de antes")
        val a = f("a.bin", "el nuevo")
        devuelve(movido(a, f("a.prev", "el de antes")), movido(quieto, f("no-llego.prev")), movido(f("b.bin", "nuevo"), roto))
        assertEquals("el de antes", a.readText())
        assertEquals("noted, never moved", "el de antes", quieto.readText())
    }

    /** CR-4: the first move, setting the old file aside, fails: it stays in its place. */
    @Test fun siNoSePuedeApartarUnAdjuntoSigueEnSuSitio() {
        val a = "a".repeat(32)
        val att = File(tmp.root, "att").apply { mkdirs() }
        File(att, "$a.bin").writeText("el de antes")
        val temp = File(tmp.root, "import-x")
        File(temp, "prev/$a.bin/x").apply { parentFile!!.mkdirs(); writeText("x") } // In the way: nothing can be moved over it.
        val nuevo = File(temp, a).apply { writeText("el nuevo") }
        val mueve = VaultStore::class.java.getDeclaredMethod("moveIn", Set::class.java, Map::class.java, File::class.java).apply { isAccessible = true }
        assertThrows(java.lang.reflect.InvocationTargetException::class.java) { mueve.invoke(store(), setOf(a), mapOf(a to nuevo), temp) }
        assertEquals("el de antes", File(att, "$a.bin").readText())
    }

    /** CR-5: the clock's mark fails after the save: the imported vault is already the open one, and the next save is of it. */
    @Test fun importarQueFallaAlBajarElRelojDejaAbiertaLaImportada() = runTest {
        for (conAdjunto in listOf(true, false)) {
            tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
            val copia = otraCopia(conAdjunto)
            val i = importa(onClockReset = { throw OutOfMemoryError("test") }) {}
            i.s.conSuNota()
            assertDice(Sabido.GUARDADO.frase, runCatching { i.s.importReplace(ByteArrayInputStream(copia), otraMaestra) })
            assertEquals(0, i.deshechos())
            i.s.upsert(VaultEntry("d", EntryType.NOTE, "Después", createdAt = 0, updatedAt = 0))
            val otra = store().also { it.load(); it.unlock(otraMaestra) }
            assertEquals(setOf("c", "d"), (otra.state.value as VaultState.Unlocked).entries.map { it.id }.toSet())
        }
    }

    /** CR-5: it fails while it opens, once saved: locked, the key wiped, and never the vault of before over the new file. */
    @Test fun importarQueFallaAlAbrirQuedaBloqueadaConLaImportada() = runTest {
        for ((conBoveda, conAdjunto) in listOf(true to true, true to false, false to true, false to false)) {
            tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
            val copia = otraCopia(conAdjunto)
            var falla = false
            val i = importa(onClockSeen = { if (falla) throw OutOfMemoryError("test") }) { falla = true }
            if (conBoveda) i.s.conSuNota() else i.s.load()
            assertDice(Sabido.GUARDADO.frase, runCatching { i.s.importReplace(ByteArrayInputStream(copia), otraMaestra) })
            assertClaveBorrada(i)
            assertEquals(0, i.deshechos())
            assertTrue("${i.s.state.value}", i.s.state.value is VaultState.Locked)
            falla = false
            val disco = boveda.readBytes()
            runCatching { i.s.upsert(VaultEntry("x", EntryType.NOTE, "X", createdAt = 0, updatedAt = 0)) }
            assertArrayEquals("nothing is saved with it closed", disco, boveda.readBytes())
            i.s.unlock(otraMaestra)
            assertImportada(i.s, conAdjunto)
        }
    }

    /** A11 with that order: only an import that is saved lowers the clock's mark, and lowering it is the last thing said. */
    @Test fun laImportacionBajaElRelojSoloDespuesDeGuardar() = runTest {
        for (conAdjunto in listOf(true, false)) {
            tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
            val copia = otraCopia(conAdjunto)
            val pasos = mutableListOf<String>()
            var falla = true
            val i = importa(
                writeFile = { f, t -> if (falla) throw IOException("disco lleno"); f.writeText(t); pasos += "guarda" },
                onClockSeen = { pasos += "sube" }, onClockReset = { pasos += "baja" },
            ) {}
            i.s.load()
            assertTrue(runCatching { i.s.importReplace(ByteArrayInputStream(copia), otraMaestra) }.isFailure)
            assertEquals("a failed save lowers nothing", emptyList<String>(), pasos)
            falla = false
            i.s.importReplace(ByteArrayInputStream(copia), otraMaestra)
            assertEquals(listOf("guarda", "sube", "baja"), pasos)
        }
    }

    /**
     * RBB-7 with DIR-1: the new file is written and there is no memory to read it back. 3.0, task 3.1: locked without its
     * header, never «Crea tu bóveda»: another creation is refused, and it opens with its master with no restart (or after one).
     */
    @Test fun creadaYSinMemoriaParaLeerlaNoSePierde() = runTest {
        val io = SinMemoria()
        var falla = true
        val s = store(io = io, writeFile = { f, t -> f.writeText(t); if (falla) { io.falla = true; throw OutOfMemoryError("test") } })
        s.load()
        assertEquals(KDF_NO_MEMORY_NOW, runCatching { s.create(maestra) }.exceptionOrNull()?.message)
        assertTrue("${s.state.value}", s.state.value is VaultState.Locked)
        io.falla = false
        falla = false
        val primera = boveda.readBytes()
        val reiniciada = store().also { it.load() }
        assertTrue(reiniciada.state.value is VaultState.Locked)
        val copiaDelDisco = File(tmp.newFolder(), "vault.bin").apply { writeBytes(primera) }
        store(archivo = copiaDelDisco).also { it.load(); it.unlock(maestra) }.let { assertTrue(it.state.value is VaultState.Unlocked) }
        assertTrue(runCatching { s.create(otraMaestra) }.exceptionOrNull() is IllegalStateException)
        assertArrayEquals(primera, boveda.readBytes())
        assertEquals(emptyList<String>(), tmp.root.list()!!.filter { ".bad-" in it })
        s.unlock(maestra)
        assertTrue(s.state.value is VaultState.Unlocked)
    }

    // ---- AU2-2 (audit of part 1, zone 2): an [Error] wipes the key too, as any failure ----

    /** `VaultStore.modifyData`, private, with [change]: every save of the open vault goes through it. */
    private suspend fun VaultStore.modifica(change: suspend (VaultData) -> VaultData?): Any? {
        val m = VaultStore::class.java.declaredMethods.single { it.name == "modifyData" }.apply { isAccessible = true }
        val accept: suspend (VaultFile) -> Boolean = { true }
        return suspendCoroutineUninterceptedOrReturn { c ->
            try {
                m.invoke(this, accept, false, lockEpoch, SAVE_NO_MEMORY, change, c)
            } catch (e: java.lang.reflect.InvocationTargetException) {
                throw e.targetException
            }
        }
    }

    @Test fun unCambioQueFallaBorraSuCopiaDeLaClave() = runTest {
        val s = store()
        s.create(maestra)
        val abierta = s.dataKeyCopy()!!
        for (fallo in listOf(IllegalStateException("test"), OutOfMemoryError("test"), StackOverflowError("test"))) {
            var claves = emptyList<ByteArray>()
            val e = runCatching {
                s.modifica {
                    claves = clavesDeQuienLlama().filter { it !== abierta } // Not the array of this test.
                    assertTrue("the copy of the key was seen", claves.any { it.contentEquals(abierta) })
                    throw fallo
                }
            }.exceptionOrNull()
            if (fallo is OutOfMemoryError) assertDice(SAVE_NO_MEMORY, Result.failure<Unit>(e!!)) else assertEquals(fallo.javaClass, e?.javaClass)
            for (k in claves) assertArrayEquals("$fallo", ByteArray(32), k)
            assertArrayEquals("the open vault keeps its own", abierta, s.dataKeyCopy())
        }
        assertTrue(s.upsert(VaultEntry("a", EntryType.NOTE, "A", createdAt = 0, updatedAt = 0)))
    }

    @Test fun siCambiarLaMaestraFallaLaClaveNuevaQuedaACero() {
        val (file, dek) = VaultCrypto.create(maestra, 0, KdfParams(1024, 1, 1))
        for (fallo in listOf(IllegalStateException("test"), OutOfMemoryError("test"))) {
            val capta = Capta { throw fallo }
            assertThrows(fallo.javaClass) { VaultCrypto.changeMaster(file, dek, "otra-maestra-de-prueba".toCharArray(), 0, KdfParams(1024, 1, 1), capta) }
            assertArrayEquals("$fallo", ByteArray(32), capta.clave)
        }
    }

    // ---- Task 3.3 (N-3): what is said when the core fails half way through something of several steps ----

    private fun interno(): Nothing = throw NucleoException(Codigo.INTERNO)

    /** A folder in memory; the call number `en` of the step `falla` (create, write, half, list, delete) is a failure of the core. */
    private class Carpeta : BackupTarget {
        val archivos = LinkedHashMap<String, ByteArray>()
        var falla: String? = null
        var en = 1

        /** Runs as the copy gets its name: it is complete from there on. */
        var alAcabar: () -> Unit = {}

        private fun paso(cual: String) {
            if (cual == falla && --en == 0) throw NucleoException(Codigo.INTERNO)
        }

        override suspend fun create(name: String): BackupFile {
            paso("create")
            archivos[name] = ByteArray(0)
            return object : BackupFile {
                var nombre = name
                override val id get() = nombre
                override suspend fun write(writer: suspend (OutputStream) -> Unit) {
                    paso("write")
                    writer(object : OutputStream() {
                        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
                        override fun write(b: ByteArray, off: Int, len: Int) {
                            archivos[nombre] = archivos.getValue(nombre) + b.copyOfRange(off, off + len)
                            paso("half")
                        }
                    })
                }
                override fun rename(to: String) {
                    archivos[to] = archivos.remove(nombre)!!
                    nombre = to
                    alAcabar()
                }
                override fun delete() {
                    archivos.remove(nombre)
                }
            }
        }

        override fun list(prefix: String): List<BackupEntry> {
            paso("list")
            return archivos.keys.filter { it.startsWith(prefix) }.map { BackupEntry(it, it) }
        }

        override fun delete(id: String) {
            paso("delete")
            archivos.remove(id)
        }
    }

    /** The automatic copies of [s] to [carpetas], with what Ajustes keeps of each result. */
    private class Copias(scope: CoroutineScope, s: VaultStore, private val carpetas: Map<String, Carpeta>) {
        var reloj = System.currentTimeMillis() + 3_600_000

        /** With a copy later than any change, so opening the vault makes none by itself. */
        var destinos = carpetas.keys.map { BackupTargetSettings(it, 5, BackupSchedule.ON_CHANGE, lastAt = reloj) }
        val dichos = ArrayList<AutoBackupResult>()

        /** The next reading of Ajustes fails. */
        var noSeLee = false
        val auto = AutoBackup(
            s,
            targets = {
                if (noSeLee) {
                    noSeLee = false
                    throw NucleoException(Codigo.INTERNO)
                }
                destinos
            },
            open = { carpetas[it] }, scope = scope, now = { reloj },
            onResult = { r ->
                dichos += r
                destinos = destinos.map { if (it.uri == r.folder) it.withResult(r, s.generation) else it }
            },
            zone = ZoneOffset.UTC,
        )
    }

    private suspend fun TestScope.unaCopia(c: Copias) {
        runCurrent()
        c.reloj += 60_000
        for (t in c.destinos) c.auto.request(t.uri)
        advanceTimeBy(AUTO_BACKUP_DEBOUNCE_MS + 1)
        runCurrent()
    }

    private fun nota(id: String) = VaultEntry(id, EntryType.NOTE, "Nota $id", createdAt = 0, updatedAt = 0)

    private suspend fun planDeOtraApp(s: VaultStore): MergePlan = s.planImport(
        ImportRead(ImportFormat.OTPAUTH, listOf(ImportedItem(0, importedEntry(EntryType.NOTE, "Otra", notes = "u"), emptyList())), emptyList(), 0),
    )!!

    /** «Importar de otra app»: the copy before, and then the save. */
    @Test fun copiaDeAntesDeImportar() = runTest {
        val casos = mapOf(
            "create" to null, "write" to null, "half" to null, "list" to null,
            "the core, after the copy" to Sabido.COPIA_HECHA_SIN_IMPORTAR,
            "writing the vault" to Sabido.NO_SE_SABE, "the vault written, on the way back" to Sabido.NO_SE_SABE,
            "opening what was saved" to Sabido.GUARDADO,
        )
        for ((paso, sabido) in casos) {
            tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
            var falla = ""
            val s = store(
                writeFile = { f, t ->
                    if (falla == "writing the vault") interno()
                    f.writeText(t)
                    if (falla == "the vault written, on the way back") interno()
                },
                onClockSeen = { if (falla == "opening what was saved") interno() },
            )
            s.load()
            s.create(maestra)
            val plan = planDeOtraApp(s)
            val antes = boveda.readBytes()
            val carpeta = Carpeta().also { it.falla = paso }
            val c = Copias(backgroundScope, s, mapOf("a" to carpeta))
            val r = ImportFlow(
                copy = { c.auto.copyBeforeImport()!! },
                apply = {
                    falla = paso
                    if (paso == "the core, after the copy") rompe()
                    s.applyImport(plan, DuplicateChoice.SKIP, emptyMap())
                },
            ).confirm()
            falla = ""
            arregla()
            if (sabido == null) {
                assertEquals(paso, ImportOutcome.CopyFailed(IMPORT_COPY_FAILED), r)
                assertEquals("$paso: no cut copy", emptySet<String>(), carpeta.archivos.keys)
            } else {
                assertEquals(paso, ImportOutcome.SaveFailed(carpeta.archivos.keys.single(), textoDeInterno(sabido)), r)
            }
            if (sabido == null || sabido == Sabido.COPIA_HECHA_SIN_IMPORTAR) assertArrayEquals(paso, antes, boveda.readBytes())
            // What it says is so: another start reads the vault, with the import or without it.
            if (sabido != Sabido.NO_SE_SABE) {
                val otra = store().also { it.load(); it.unlock(maestra) }
                assertEquals(paso, if (sabido == Sabido.GUARDADO) 1 else 0, (otra.state.value as VaultState.Unlocked).entries.size)
            }
        }
    }

    /** An automatic copy: before it is whole there is none; after, it is on the list, with its time. */
    @Test fun copiasAutomaticas() = runTest {
        for ((paso, en) in listOf("create" to 1, "write" to 1, "half" to 1, "list" to 1, "list" to 2, "settings" to 1)) {
            tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
            val s = store().also { it.load(); it.create(maestra) }
            val carpeta = Carpeta()
            val c = Copias(backgroundScope, s, mapOf("a" to carpeta))
            val yaEscrita = en == 2 || paso == "settings"
            // 3.3 bis (R89, T-4): the notice is for when there is a copy too many, so as many as it keeps are already there.
            if (yaEscrita) repeat(5) { unaCopia(c) }
            c.dichos.clear()
            carpeta.falla = paso
            carpeta.en = en
            if (paso == "settings") carpeta.alAcabar = { c.noSeLee = true }
            unaCopia(c)
            val dicho = c.dichos.single()
            if (yaEscrita) {
                assertEquals("$paso $en", AUTO_BACKUP_OLD_NOT_DELETED, dicho.error)
                assertEquals("$paso $en", c.reloj, c.destinos.single().lastAt)
                assertEquals("$paso $en", 6, carpeta.archivos.size)
                assertEquals("$paso $en", carpeta.archivos.keys.toList(), c.destinos.single().copies)
            } else {
                assertEquals("$paso $en", AUTO_BACKUP_FAILED, dicho.error)
                assertEquals("$paso $en", null, dicho.writtenAt)
                assertEquals("$paso $en", emptySet<String>(), carpeta.archivos.keys)
            }
        }
    }

    /** A6, with the texts of today: they already say what is left. */
    @Test fun reemplazoTrasCambiarLaMaestra() = runTest {
        for (guardada in listOf(true, false)) {
            for (paso in listOf("create", "write", "half", "delete", "settings")) {
                val caso = "$paso, request saved: $guardada"
                tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
                val s = store().also { it.load(); it.create(maestra) }
                val carpeta = Carpeta()
                val c = Copias(backgroundScope, s, mapOf("a" to carpeta))
                unaCopia(c)
                val vieja = c.destinos.single().copies.single()
                assertTrue(s.changeMaster(otraMaestra))
                runCurrent()
                c.reloj += 60_000
                fun arma() {
                    carpeta.falla = paso
                    if (paso == "settings") carpeta.alAcabar = { c.noSeLee = true }
                }
                if (guardada) {
                    assertEquals(AUTO_BACKUP_REPLACE_WAITS, c.auto.replaceOldCopies(listOf(vieja)).error)
                    arma()
                    s.unlock(otraMaestra)
                    runCurrent()
                } else {
                    s.unlock(otraMaestra)
                    runCurrent()
                    arma()
                    c.auto.replaceOldCopies(listOf(vieja))
                }
                val hecha = paso == "delete" || paso == "settings"
                val texto = when {
                    !hecha -> AUTO_BACKUP_FAILED
                    guardada -> AUTO_BACKUP_OLD_NOT_DELETED
                    else -> AUTO_BACKUP_OLD_NOT_DELETED_NO_RETRY
                }
                val dicho = c.dichos.last()
                assertEquals(caso, texto, dicho.error)
                assertFalse(caso, dicho.replaced)
                assertTrue("$caso: the old one stays", vieja in carpeta.archivos)
                val lista = c.destinos.single().copies
                assertTrue("$caso: and on the list", vieja in lista)
                assertEquals("$caso: a copy more, listed", if (hecha) 2 else 1, lista.size)
                assertEquals(caso, lista.toSet(), carpeta.archivos.keys)
                assertEquals(caso, guardada, c.destinos.single().replacePending)
                if (guardada) assertTrue(caso, c.auto.replaceOutcome.value!!.text!!.startsWith(texto))
            }
        }
    }

    /** A6 with two folders: one replaced and the other not. */
    @Test fun reemplazoEnVariasCarpetasConUnaHecha() = runTest {
        val s = store().also { it.load(); it.create(maestra) }
        val (una, otra) = Carpeta() to Carpeta()
        val c = Copias(backgroundScope, s, mapOf("a" to una, "b" to otra))
        unaCopia(c)
        val viejas = c.destinos.flatMap { it.copies }.distinct()
        assertTrue(s.changeMaster(otraMaestra))
        runCurrent()
        c.reloj += 60_000
        assertEquals(AUTO_BACKUP_REPLACE_WAITS, c.auto.replaceOldCopies(viejas).error)
        otra.falla = "delete"
        s.unlock(otraMaestra)
        runCurrent()
        assertEquals(1, una.archivos.size)
        assertEquals(2, otra.archivos.size)
        val dicho = c.auto.replaceOutcome.value!!
        assertFalse(dicho.replaced)
        assertEquals(AUTO_BACKUP_OLD_NOT_DELETED + "\n" + a6PartialText(1, 2), dicho.text)
    }

    /** The Abogado, §5: the copy before importing is said to be made only when it ended, never when it only began. */
    @Test fun unaCopiaAMediasNoEstaHecha() = runTest {
        val s = store().also { it.load(); it.create(maestra) }
        val plan = planDeOtraApp(s)
        val antes = boveda.readBytes()
        for (en in 1..3) { // Cut after each of its first pieces.
            val carpeta = Carpeta().also { it.falla = "half"; it.en = en }
            var guardados = 0
            val r = ImportFlow(
                copy = { Copias(backgroundScope, s, mapOf("a" to carpeta)).auto.copyBeforeImport()!! },
                apply = { guardados++; s.applyImport(plan, DuplicateChoice.SKIP, emptyMap()) },
            ).confirm()
            assertEquals("the cut was reached", 0, carpeta.en)
            val texto = (r as ImportOutcome.CopyFailed).message
            assertFalse(texto, "está hecha" in texto)
            assertEquals(0, guardados)
            assertEquals(emptySet<String>(), carpeta.archivos.keys)
        }
        assertArrayEquals(antes, boveda.readBytes())
        // And no copy, no «sí está hecha», whatever the copy itself said.
        val r = ImportFlow(copy = { throw CryptoFailure(textoDeInterno(Sabido.NADA_CAMBIADO)) }, apply = { error("never") }).confirm()
        assertEquals(ImportOutcome.CopyFailed(IMPORT_COPY_FAILED), r)
    }

    /** The Abogado, §5: «sí está guardado» only when the save was confirmed; in doubt, that it is not known. */
    @Test fun sinConfirmarNoDiceGuardado() = runTest {
        val copia = otraCopia()
        val export = otraCopia(conAdjunto = false).decodeToString()
        val cambios = mapOf<String, suspend (VaultStore) -> Unit>(
            "upsert" to { it.upsert(nota("x")) },
            "changeMaster" to { it.changeMaster(otraMaestra) },
            "import a .sgbak" to { it.importReplace(ByteArrayInputStream(copia), otraMaestra) },
            "import an export" to { it.importReplace(export, otraMaestra) },
        )
        for ((que, cambia) in cambios) {
            for ((paso, sabido) in listOf(
                "the core" to Sabido.NADA_CAMBIADO, "writing" to Sabido.NO_SE_SABE, "written" to Sabido.NO_SE_SABE, "opening" to Sabido.GUARDADO,
            )) {
                if (que == "changeMaster" && paso == "opening") continue // It locks: nothing opens after its save.
                val caso = "$que, $paso"
                tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
                var falla = ""
                val s = store(
                    writeFile = { f, t ->
                        if (falla == "writing") interno()
                        f.writeText(t)
                        if (falla == "written") interno()
                    },
                    onClockSeen = { if (falla == "opening") interno() },
                )
                s.conSuNota()
                val antes = boveda.readBytes()
                falla = paso
                if (paso == "the core") rompe()
                val r = runCatching { cambia(s) }
                falla = ""
                arregla()
                assertDice(textoDeInterno(sabido), Result.failure<Unit>(r.exceptionOrNull() ?: AssertionError(caso)))
                if (paso == "the core" || paso == "writing") assertArrayEquals(caso, antes, boveda.readBytes())
                if (sabido == Sabido.GUARDADO) assertFalse(caso, antes.contentEquals(boveda.readBytes()))
            }
        }
    }

    /** Only [Codigo.INTERNO] is a failure inside the core: any other code goes on as it is. */
    @Test fun otroCodigoNoEsUnFalloInterno() = runTest {
        var falla = false
        val s = store(writeFile = { f, t -> if (falla) throw NucleoException(Codigo.DEMASIADO_GRANDE) else f.writeText(t) })
        s.load()
        s.create(maestra)
        falla = true
        val e = runCatching { s.upsert(nota("x")) }.exceptionOrNull()
        assertEquals(Codigo.DEMASIADO_GRANDE, (e as? NucleoException)?.codigo)
    }

    /** R89, minor 1: the core fails while the copy is read, before anything of the vault is touched: nothing has changed. */
    @Test fun importarConUnFalloInternoAlLeerLaCopiaNoCambiaNada() = runTest {
        val copia = otraCopia()
        val s = store()
        s.conSuNota()
        val disco = boveda.readBytes()
        for (paso in listOf(CopyReadStep.READ, CopyReadStep.DECODE_FILE)) {
            var alcanzado = false
            beforeCopyRead = {
                if (it == paso) {
                    alcanzado = true
                    throw NucleoException(Codigo.INTERNO)
                }
            }
            assertDice(textoDeInterno(Sabido.NADA_CAMBIADO), runCatching { s.importReplace(ByteArrayInputStream(copia), otraMaestra) })
            assertTrue("$paso: reached", alcanzado)
            if (paso == CopyReadStep.DECODE_FILE) {
                alcanzado = false
                assertDice(textoDeInterno(Sabido.NADA_CAMBIADO), runCatching { s.importReplace(String(disco), maestra) })
                assertTrue("text: reached", alcanzado)
            }
            assertArrayEquals(disco, boveda.readBytes())
            assertTrue(s.state.value is VaultState.Unlocked)
        }
    }
}
