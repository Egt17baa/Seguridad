// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.KDF_NO_MEMORY_NOW
import app.seguridad.crypto.KdfParams
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.nio.file.Files
import kotlin.coroutines.CoroutineContext

/**
 * 3.0, task 3.1 (R47, R49, R59 and R62 of the director): a vault file whose format cannot be read is set aside before
 * anything is written, with its attachments, or nothing is written; one that could not be read for any other reason stays.
 */
class ApartarTest {
    @get:Rule val tmp = TemporaryFolder()

    /** The vault file; [alMirar] runs each time the store asks whether it is there, which it does before each read. */
    private class Archivo(path: File) : File(path.path) {
        var miradas = 0
        var alMirar: () -> Unit = {}
        override fun exists(): Boolean {
            miradas++
            alMirar()
            return super.exists()
        }

        /** With it, the folder of the vault cannot be listed through this file. */
        var sinListado = false
        override fun getAbsoluteFile(): File = if (!sinListado) super.getAbsoluteFile() else object : File(super.getAbsoluteFile().path) {
            override fun getParentFile(): File = object : File(super.getParentFile()!!.path) {
                override fun list(): Array<String>? = null
            }
        }
    }

    private val boveda by lazy { Archivo(File(tmp.root, "vault.bin")) }
    private val att get() = File(tmp.root, "att")
    private val maestra get() = "maestra-de-prueba-apartar".toCharArray()
    private val otraMaestra get() = "maestra-de-la-copia".toCharArray()
    private var hora = 5_000L
    private var ajustesDeCrear = 0
    private var ajustesDeImportar = 0

    @After fun limpia() {
        beforeCopyRead = {}
    }

    private fun store(
        archivo: File = boveda,
        writeFile: (File, String) -> Unit = { f, t -> f.writeText(t) },
        io: CoroutineDispatcher = Dispatchers.Unconfined,
        active: () -> Boolean = { true },
        mover: (File, File) -> Boolean = File::renameTo,
    ) = VaultStore(
        archivo, io, Dispatchers.Unconfined, now = { hora }, kdf = { KdfParams(1024, 1, 1) }, writeFile = writeFile,
        beforeCreate = { ajustesDeCrear++ }, beforeReplace = { ajustesDeImportar++; ReplacePrepared(false) {} }, active = active, mover = mover,
    )

    private fun apartado(f: File, sello: String) = File(f.path + ".bad-" + sello)
    private fun nombres() = tmp.root.list()!!.sorted()
    private fun apartados() = nombres().filter { ".bad-" in it }
    private fun adjuntos(dir: File = att) = dir.listFiles().orEmpty().associate { it.name to it.readBytes().toList() }

    private suspend fun fallo(f: suspend () -> Unit): Throwable? = runCatching { f() }.exceptionOrNull()

    private fun assertTexto(texto: String, e: Throwable?) {
        assertTrue("$e", e is CryptoFailure)
        assertEquals(texto, e!!.message)
    }

    /** A vault with a name, a note and its attachment, locked; its file. */
    private suspend fun conBoveda(): ByteArray {
        val s = store()
        s.load()
        s.create(maestra, name = "Casa")
        s.upsert(VaultEntry("n", EntryType.NOTE, "Nota", createdAt = 0, updatedAt = 0))
        assertTrue(s.addAttachment("n", ByteArrayInputStream(ByteArray(10) { 3 }), "a.txt"))
        s.lock()
        ajustesDeCrear = 0
        boveda.miradas = 0
        return boveda.readBytes()
    }

    /** Opens as the vault of [conBoveda], with its attachment. */
    private suspend fun assertEsLaDeSiempre(s: VaultStore) {
        s.unlock(maestra)
        val e = (s.state.value as VaultState.Unlocked).entries.single()
        assertEquals("Nota", e.title)
        assertArrayEquals(ByteArray(10) { 3 }, s.openAttachment("n", e.attachments.single().id))
    }

    /** The two ways to import another vault, with one note, «De la copia»: the .sgbak as a stream, and the exported JSON. */
    private suspend fun importaciones(): Map<String, suspend (VaultStore) -> Unit> {
        val archivo = File(tmp.newFolder("origen"), "vault.bin")
        val s = VaultStore(archivo, Dispatchers.Unconfined, Dispatchers.Unconfined, now = { 4_000L }, kdf = { KdfParams(1024, 1, 1) })
        s.load()
        s.create(otraMaestra)
        s.upsert(VaultEntry("c", EntryType.NOTE, "De la copia", createdAt = 0, updatedAt = 0))
        val texto = archivo.readText()
        val copia = ByteArrayOutputStream().also { assertTrue(s.exportBackup(it)) }.toByteArray()
        archivo.parentFile!!.deleteRecursively()
        return mapOf(
            "sgbak" to { v -> v.importReplace(ByteArrayInputStream(copia), otraMaestra) },
            "json" to { v -> v.importReplace(texto, otraMaestra) },
        )
    }

    private suspend fun assertImportadaYCerrada(caso: String, s: VaultStore) {
        assertEquals(caso, VaultState.Locked, s.state.value)
        s.unlock(otraMaestra)
        assertEquals(caso, listOf("De la copia"), (s.state.value as VaultState.Unlocked).entries.map { it.title })
    }

    private fun vacia() {
        tmp.root.listFiles()!!.forEach { it.deleteRecursively(); it.delete() } // A link to itself, too.
        boveda.alMirar = {}
        ajustesDeCrear = 0
        ajustesDeImportar = 0
    }

    /** The vault file, whole, is out of reach: a folder in its place makes every read of it an [IOException]. */
    private fun estorba(): () -> Unit {
        val guardada = File(tmp.root, "guardada")
        assertTrue(File(boveda.path).renameTo(guardada))
        assertTrue(File(boveda.path).mkdir())
        return {
            assertTrue("still in its place", File(boveda.path).delete())
            assertTrue(guardada.renameTo(File(boveda.path)))
        }
    }

    /** Neither there nor known not to be there. */
    private fun enlaceASiMismo(f: File) {
        val p = File(f.path).toPath()
        Files.createSymbolicLink(p, p)
        assertFalse(Files.exists(p) || Files.notExists(p))
    }

    private fun sinMemoria() {
        boveda.alMirar = { throw OutOfMemoryError("test") }
    }

    // ---- Setting aside: before writing, the two together, and never over another ----

    @Test fun crearNoEscribeEncimaSiNoSePuedeApartar() = runTest {
        boveda.writeText("dañado")
        val s = store { _, _ -> false }
        s.load()
        assertEquals(VaultState.NoVault, s.state.value)
        val e = fallo { s.create(maestra) }
        assertEquals("dañado", boveda.readText())
        assertTexto(KEEP_ASIDE_FAILED, e)
        assertEquals(VaultState.NoVault, s.state.value)
        assertNull(s.dataKeyCopy())
    }

    @Test fun importarNoEscribeEncimaSiNoSePuedeApartar() = runTest {
        for ((caso, importa) in importaciones()) {
            vacia()
            boveda.writeText("dañado")
            val s = store { _, _ -> false }
            s.load()
            val e = fallo { importa(s) }
            assertEquals(caso, "dañado", boveda.readText())
            assertTexto(KEEP_ASIDE_FAILED, e)
            assertEquals(caso, 0, ajustesDeImportar)
            assertEquals(caso, VaultState.NoVault, s.state.value)
        }
    }

    @Test fun siNoSeApartanLosAdjuntosNoSeApartaNada() = runTest {
        conBoveda()
        val antes = adjuntos()
        boveda.writeText("dañado")
        val s = store { de, a -> de.name != "att" && de.renameTo(a) }
        s.load()
        assertTexto(KEEP_ASIDE_FAILED, fallo { s.create(maestra) })
        assertEquals("dañado", boveda.readText())
        assertEquals(antes, adjuntos())
        assertEquals(emptyList<String>(), apartados())
    }

    @Test fun siFallaElArchivoLosAdjuntosVuelven() = runTest {
        conBoveda()
        val antes = adjuntos()
        boveda.writeText("dañado")
        for (falla in listOf({ false }, { throw OutOfMemoryError("test") }, { throw SecurityException("test") })) {
            val pasos = ArrayList<String>()
            val s = store { de, a -> pasos += "${de.name} > ${a.name}"; if (de.name == "vault.bin") falla() else de.renameTo(a) }
            s.load()
            assertEquals(VaultState.NoVault, s.state.value)
            assertEquals(listOf("att > att.bad-5000", "vault.bin > vault.bin.bad-5000", "att.bad-5000 > att"), pasos)
            assertEquals("dañado", boveda.readText())
            assertEquals(antes, adjuntos())
            assertEquals(emptyList<String>(), apartados())
        }
    }

    @Test fun nuncaSustituyeOtroApartado() = runTest {
        conBoveda()
        val antes = adjuntos()
        boveda.writeText("dañado")
        apartado(boveda, "5000").writeText("otro")
        apartado(att, "5000-2").mkdir()
        store().load()
        assertEquals("otro", apartado(boveda, "5000").readText())
        assertEquals(emptyMap<String, List<Byte>>(), adjuntos(apartado(att, "5000-2")))
        assertEquals("dañado", apartado(boveda, "5000-3").readText())
        assertEquals(antes, adjuntos(apartado(att, "5000-3")))
    }

    @Test fun elParLlevaElMismoSello() = runTest {
        conBoveda()
        val antes = adjuntos()
        boveda.writeText("dañado")
        var falla = true
        // Neither the file goes nor the folder comes back: the folder stays aside alone.
        val s = store { de, a -> !(falla && de.name != "att") && de.renameTo(a) }
        s.load()
        assertEquals(listOf("att.bad-5000"), apartados())
        falla = false
        hora = 9_000L
        s.create(maestra)
        assertEquals(listOf("att.bad-5000", "vault.bin.bad-5000"), apartados())
        assertEquals("dañado", apartado(boveda, "5000").readText())
        assertEquals(antes, adjuntos(apartado(att, "5000")))
        // And both at once.
        s.lock()
        att.mkdir()
        boveda.writeText("otra vez")
        store().load()
        assertEquals(listOf("att.bad-5000", "att.bad-9000", "vault.bin.bad-5000", "vault.bin.bad-9000"), apartados())
    }

    /** Repaso of task 3.1, N-2: attachments not known not to be there (here, a link to itself) go aside with the file. */
    @Test fun losAdjuntosQueNoSeSabeSiEstanSeApartanConElArchivo() = runTest {
        boveda.writeText("dañado")
        enlaceASiMismo(att)
        val s = store()
        s.load()
        assertEquals(VaultState.NoVault, s.state.value)
        assertEquals(listOf("att.bad-5000", "vault.bin.bad-5000"), apartados())
        assertTrue(Files.notExists(att.toPath()))
        // And if they cannot go, nothing does.
        vacia()
        boveda.writeText("dañado")
        enlaceASiMismo(att)
        store { de, a -> de.name != "att" && de.renameTo(a) }.also { it.load() }
        assertEquals("dañado", boveda.readText())
        assertEquals(emptyList<String>(), apartados())
    }

    /** The same doubt about the names set aside before: a stamp not known to be free is not used. */
    @Test fun nuncaSustituyeUnApartadoQueNoSeSabeSiEsta() = runTest {
        for (sola in listOf(false, true)) {
            vacia()
            boveda.writeText("dañado")
            enlaceASiMismo(apartado(boveda, "5000"))
            if (sola) apartado(att, "5000").mkdir() // Its file is not known not to be there: not a folder alone.
            store().load()
            assertTrue(Files.isSymbolicLink(apartado(boveda, "5000").toPath()))
            assertEquals("dañado", apartado(boveda, "5000-2").readText())
        }
    }

    /**
     * No name can be told to be free (here, every one is too long for the disk): it gives up, and nothing moves. With a
     * timeout, as before it never ended, with the mutex held.
     */
    @Test(timeout = 20_000) fun sinNingunNombreLibreSeRindeYNoMueveNada() = runTest {
        val largo = File(tmp.root, "v".repeat(250)).apply { writeText("dañado") }
        assertFalse(Files.exists(apartado(largo, "5000").toPath()) || Files.notExists(apartado(largo, "5000").toPath()))
        att.mkdir()
        File(att, "uno").writeText("suyo")
        val movidos = ArrayList<String>()
        val s = store(largo) { de, a -> movidos += de.name; de.renameTo(a) }
        s.load()
        assertEquals(VaultState.NoVault, s.state.value)
        assertTexto(KEEP_ASIDE_FAILED, fallo { s.create(maestra) })
        for ((caso, importa) in importaciones()) assertTexto(KEEP_ASIDE_FAILED, fallo { importa(s) }.also { assertEquals(caso, VaultState.NoVault, s.state.value) })
        assertEquals(emptyList<String>(), movidos)
        assertEquals("dañado", largo.readText())
        assertEquals("suyo", File(att, "uno").readText())
        assertEquals(listOf(0, 0), listOf(ajustesDeCrear, ajustesDeImportar))
    }

    // ---- A folder set aside alone ----

    @Test fun laCarpetaApartadaVuelveSiElArchivoSeLeeBien() = runTest {
        conBoveda()
        assertTrue(att.renameTo(apartado(att, "5000")))
        val alArrancar = store()
        alArrancar.load()
        assertEquals(VaultState.Locked, alArrancar.state.value)
        assertEquals(emptyList<String>(), apartados())
        assertEsLaDeSiempre(alArrancar)
        alArrancar.lock()

        assertTrue(att.renameTo(apartado(att, "5000")))
        sinMemoria()
        val alAbrir = store()
        alAbrir.load()
        assertEquals("not read: nothing moves", listOf("att.bad-5000"), apartados())
        boveda.alMirar = {}
        assertEsLaDeSiempre(alAbrir)
        assertEquals(emptyList<String>(), apartados())
    }

    @Test fun laCarpetaApartadaVuelveAlQuererCrearOImportar() = runTest {
        for ((caso, pisa) in importaciones() + mapOf<String, suspend (VaultStore) -> Unit>("crear" to { it.create(maestra) })) {
            vacia()
            conBoveda()
            assertTrue(att.renameTo(apartado(att, "5000")))
            val guardada = File(tmp.root, "guardada")
            assertTrue(File(boveda.path).renameTo(guardada))
            val s = store()
            s.load()
            assertEquals(caso, VaultState.NoVault, s.state.value)
            assertTrue(guardada.renameTo(File(boveda.path)))
            assertTrue(caso, fallo { pisa(s) } != null)
            assertEquals(caso, emptyList<String>(), apartados())
            assertEsLaDeSiempre(s)
        }
    }

    @Test fun siLaCarpetaNoPuedeVolverSeAbreIgual() = runTest {
        conBoveda()
        assertTrue(att.renameTo(apartado(att, "5000")))
        for (falla in listOf({ false }, { throw OutOfMemoryError("test") })) {
            val s = store { _, _ -> falla() }
            s.load()
            s.unlock(maestra)
            val e = (s.state.value as VaultState.Unlocked).entries.single()
            assertTexto(ATTACHMENT_DAMAGED, fallo { s.openAttachment("n", e.attachments.single().id) })
            assertEquals(listOf("att.bad-5000"), apartados())
        }
        assertEsLaDeSiempre(store().also { it.load() }) // The next read tries again.
    }

    @Test fun conDosCarpetasSinParejaNoSeDevuelveNinguna() = runTest {
        conBoveda()
        assertTrue(att.renameTo(apartado(att, "5000")))
        assertTrue(apartado(att, "6000").mkdir())
        val s = store()
        s.load()
        s.unlock(maestra)
        assertTrue(s.state.value is VaultState.Unlocked)
        assertEquals(listOf("att.bad-5000", "att.bad-6000"), apartados())
        assertFalse(att.exists())
        assertEquals(1, adjuntos(apartado(att, "5000")).size)
    }

    /**
     * R70, A3: a folder left aside alone is of a vault that was then damaged and set aside with other attachments. The next
     * vault, with none yet, never gets it: its collection would delete files only the old one can open.
     */
    @Test fun laCarpetaDeOtraBovedaNoVuelve() = runTest {
        for (despues in listOf(9_000L, 1_000L)) { // Also with the clock set back.
            vacia()
            hora = 5_000L
            conBoveda()
            val suyos = adjuntos()
            // 1 and 2: aside alone, it cannot come back, and the vault gets another attachment.
            assertTrue(att.renameTo(apartado(att, "5000")))
            val s = store { _, _ -> false }
            s.load()
            s.unlock(maestra)
            assertTrue(s.addAttachment("n", ByteArrayInputStream(ByteArray(10) { 7 }), "b.txt"))
            s.lock()
            // 3: its file is damaged, and set aside with the folder of now.
            boveda.writeText("dañado")
            hora = despues
            val nueva = store()
            nueva.load()
            val apartadas = listOf("att.bad-5000", "att.bad-$despues", "vault.bin.bad-$despues").sorted()
            assertEquals(apartadas, apartados())
            // 4: another vault, and the app starts again.
            nueva.create(otraMaestra)
            nueva.lock()
            val otraVez = store()
            otraVez.load()
            otraVez.unlock(otraMaestra) // The collection runs.
            assertTrue(otraVez.state.value is VaultState.Unlocked)
            assertEquals("hour $despues", apartadas, apartados())
            assertEquals("byte for byte", suyos, adjuntos(apartado(att, "5000")))
        }
    }

    /** R70, A3, its named limit: with a vault file set aside before, nobody knows whose the folder is, and nothing is deleted. */
    @Test fun conUnaBovedaApartadaAntesLaCarpetaNoVuelve() = runTest {
        conBoveda()
        val suyos = adjuntos()
        apartado(boveda, "1000").writeText("otra, de antes")
        assertTrue(att.renameTo(apartado(att, "5000")))
        val s = store()
        s.load()
        s.unlock(maestra)
        val e = (s.state.value as VaultState.Unlocked).entries.single()
        assertTexto(ATTACHMENT_DAMAGED, fallo { s.openAttachment("n", e.attachments.single().id) })
        assertEquals(listOf("att.bad-5000", "vault.bin.bad-1000"), apartados())
        assertEquals(suyos, adjuntos(apartado(att, "5000")))
        assertEquals("otra, de antes", apartado(boveda, "1000").readText())
    }

    /** Review of task 3.1, H-2: the screen that asked for [VaultStore.load] goes just as the folder is about to come back. */
    @Test fun laCarpetaVuelveAunqueSeCanceleElArranque() = runTest {
        conBoveda()
        assertTrue(att.renameTo(apartado(att, "5000")))
        lateinit var arranque: Job
        val io = object : CoroutineDispatcher() {
            var saltos = 0
            override fun isDispatchNeeded(context: CoroutineContext): Boolean {
                if (++saltos == 3) arranque.cancel() // The leftovers of an import, the vault file, and then the folder.
                return false
            }
            override fun dispatch(context: CoroutineContext, block: Runnable) = block.run()
        }
        val s = store(io = io)
        arranque = launch { s.load() }
        arranque.join()
        assertTrue(arranque.isCancelled)
        assertEquals(VaultState.Locked, s.state.value)
        assertEquals(emptyList<String>(), apartados())
        assertEsLaDeSiempre(s)
    }

    /** Review, H-5, and R72, 3: an empty folder in its place is replaced by the one set aside; one with anything in it, never. */
    @Test fun laCarpetaVuelveSobreUnaVaciaYNuncaSobreOtraConAlgo() = runTest {
        for (conAlgo in listOf(false, true)) {
            vacia()
            conBoveda()
            val suyos = adjuntos()
            assertTrue(att.renameTo(apartado(att, "5000")))
            assertTrue(att.mkdir())
            if (conAlgo) File(att, "uno").writeText("otro")
            val s = store()
            s.load()
            assertEquals(VaultState.Locked, s.state.value)
            if (conAlgo) {
                assertEquals(mapOf("uno" to "otro".toByteArray().toList()), adjuntos())
                assertEquals(suyos, adjuntos(apartado(att, "5000")))
            } else {
                assertEquals(emptyList<String>(), apartados())
                assertEsLaDeSiempre(s)
            }
        }
    }

    /** R72, 3: what is in its place and cannot be listed counts as something: not even asked to move over it. */
    @Test fun laCarpetaNoVuelveSobreLoQueNoSePuedeListar() = runTest {
        conBoveda()
        assertTrue(att.renameTo(apartado(att, "5000")))
        att.writeText("no es una carpeta")
        val movidos = ArrayList<String>()
        store { de, a -> movidos += "${de.name} > ${a.name}"; de.renameTo(a) }.load()
        assertEquals(emptyList<String>(), movidos)
        assertEquals("no es una carpeta", att.readText())
        assertEquals(listOf("att.bad-5000"), apartados())
    }

    /** Review, H-4: with no way to know whether another vault was set aside, nothing moves. */
    @Test fun sinPoderListarLaCarpetaNoVuelve() = runTest {
        conBoveda()
        assertTrue(att.renameTo(apartado(att, "5000")))
        boveda.sinListado = true
        val s = store()
        s.load()
        assertEquals(VaultState.Locked, s.state.value)
        assertEquals(listOf("att.bad-5000"), apartados())
        boveda.sinListado = false
        assertEsLaDeSiempre(store().also { it.load() })
    }

    // ---- Not read, and not known to be damaged ----

    /** Review, H-3: [File.exists] says no also when it cannot tell (here, a link to itself): that is not «no vault». */
    @Test fun siNoSeSabeSiEstaNoEsQueNoHaya() = runTest {
        val enlace = File(boveda.path).toPath()
        Files.createSymbolicLink(enlace, enlace)
        assertFalse(boveda.exists())
        val s = store()
        s.load()
        assertEquals(VaultState.Locked, s.state.value)
        assertTrue(fallo { s.unlock(maestra) } is IOException)
        assertTrue(fallo { s.create(maestra) } is IllegalStateException)
        assertTrue("still in its place", Files.isSymbolicLink(enlace))
        assertEquals(emptyList<String>(), apartados())
        Files.delete(enlace)
        s.unlock(maestra)
        assertEquals("now it is known", VaultState.NoVault, s.state.value)
    }

    /** I-2 of the review of the 3.1: a name not known to be free is not free: the pair takes the next one, together. */
    @Test fun unSelloQueNoSeSabeSiEstaLibreNoSeUsa() = runTest {
        boveda.writeText("dañado")
        assertTrue(att.mkdir())
        File(att, "uno").writeText("adjunto")
        val enlace = apartado(att, "5000").toPath()
        enlaceASiMismo(enlace.toFile())
        val s = store()
        s.load()
        s.create(maestra)
        assertTrue(s.state.value is VaultState.Unlocked)
        assertEquals(listOf("att.bad-5000", "att.bad-5000-2", "vault.bin.bad-5000-2"), apartados())
        assertEquals("adjunto", File(apartado(att, "5000-2"), "uno").readText())
        assertEquals("dañado", apartado(boveda, "5000-2").readText())
        assertTrue("the link, as it was", Files.isSymbolicLink(enlace))
        assertEquals(enlace, Files.readSymbolicLink(enlace))
    }

    /** R70, A5: out of memory at the first hop to io, the one that deletes what an import cut short left. */
    @Test fun sinMemoriaAlBorrarRestosArrancaIgual() = runTest {
        conBoveda()
        val restos = File(tmp.root, "import-0123456789abcdef").apply { mkdirs(); File(this, "x").writeText("x") }
        val io = object : CoroutineDispatcher() {
            var falla = true
            override fun isDispatchNeeded(context: CoroutineContext): Boolean {
                if (!falla) return false
                falla = false
                throw OutOfMemoryError("test")
            }
            override fun dispatch(context: CoroutineContext, block: Runnable) = block.run()
        }
        val s = store(io = io)
        s.load()
        assertFalse("it ran out", io.falla)
        assertEquals(VaultState.Locked, s.state.value)
        assertTrue("with its header: the vault was read", s.biometricAllowed)
        assertTrue(restos.exists())
        assertEsLaDeSiempre(s)
        s.lock()
        store().load()
        assertFalse("gone at the next start", restos.exists())
    }

    @Test fun sinMemoriaAlArrancarNoAparta() = runTest {
        val antes = conBoveda()
        sinMemoria()
        val s = store()
        s.load()
        assertEquals(VaultState.Locked, s.state.value)
        assertFalse("no fingerprint", s.biometricAllowed)
        assertNull(s.biometricRefusal)
        boveda.alMirar = {}
        assertArrayEquals(antes, boveda.readBytes())
        assertEquals(emptyList<String>(), apartados())
        assertEsLaDeSiempre(s)
        assertTrue(s.biometricAllowed)
    }

    @Test fun unIOExceptionAlArrancarNoAparta() = runTest {
        val antes = conBoveda()
        val vuelve = estorba()
        val s = store()
        s.load()
        assertEquals(VaultState.Locked, s.state.value)
        assertFalse(s.biometricAllowed)
        assertEquals(emptyList<String>(), apartados())
        vuelve()
        assertArrayEquals(antes, boveda.readBytes())
        assertEsLaDeSiempre(s)
    }

    @Test fun crearConLockedSinCabeceraSeRechaza() = runTest {
        val antes = conBoveda()
        val suyos = adjuntos()
        val vuelve = estorba()
        val s = store()
        s.load()
        boveda.miradas = 0
        val e = fallo { s.create(otraMaestra) }
        assertTrue("$e", e is IllegalStateException)
        assertEquals("refused before reading", 0, boveda.miradas)
        assertEquals(VaultState.Locked, s.state.value)
        assertEquals(0, ajustesDeCrear)
        assertEquals(suyos, adjuntos())
        assertEquals(emptyList<String>(), apartados())
        vuelve()
        assertArrayEquals(antes, boveda.readBytes())
        assertEsLaDeSiempre(s)
    }

    private suspend fun importarConLockedSinCabecera(caso: String) {
        val importa = importaciones().getValue(caso)
        val antes = conBoveda()
        val suyos = adjuntos()
        val vuelve = estorba()
        val s = store()
        s.load()
        assertTexto("Abre la bóveda antes de importar una copia", fallo { importa(s) })
        assertEquals(VaultState.Locked, s.state.value)
        assertEquals(0, ajustesDeImportar)
        assertEquals(suyos, adjuntos())
        assertEquals(emptyList<String>(), apartados())
        vuelve()
        assertArrayEquals(antes, boveda.readBytes())
        // Readable again, with the store still without its header: found, and refused the same.
        assertTexto("Abre la bóveda antes de importar una copia", fallo { importa(s) })
        assertArrayEquals(antes, boveda.readBytes())
        assertEsLaDeSiempre(s)
    }

    @Test fun importarCopiaConLockedSinCabeceraSeRechaza() = runTest { importarConLockedSinCabecera("sgbak") }

    @Test fun importarTextoConLockedSinCabeceraSeRechaza() = runTest { importarConLockedSinCabecera("json") }

    // ---- «Crea tu bóveda», and the file is back since ----

    @Test fun crearVuelveALeerAunqueDigaNoVault() = runTest {
        val antes = conBoveda()
        val guardada = File(tmp.root, "guardada")
        assertTrue(File(boveda.path).renameTo(guardada))
        val s = store()
        s.load()
        assertEquals(VaultState.NoVault, s.state.value)
        assertTrue(guardada.renameTo(File(boveda.path)))
        val e = fallo { s.create(otraMaestra) }
        assertTrue("$e", e is IllegalStateException)
        assertEquals(VaultState.Locked, s.state.value)
        assertArrayEquals(antes, boveda.readBytes())
        assertEquals(emptyList<String>(), apartados())
        assertEquals(0, ajustesDeCrear)
        assertEsLaDeSiempre(s)
    }

    /** The same with no way to know what is there: never «Crea tu bóveda» over it. */
    @Test fun crearSinPoderLeerQuedaBloqueada() = runTest {
        for (falla in listOf(OutOfMemoryError("test"), IOException("test"))) {
            vacia()
            val s = store()
            s.load()
            assertEquals(VaultState.NoVault, s.state.value)
            boveda.alMirar = { throw falla }
            val e = fallo { s.create(maestra) }
            assertTrue("$e", e is IllegalStateException)
            assertEquals(VaultState.Locked, s.state.value)
            assertEquals(0, ajustesDeCrear)
            assertFalse(s.biometricAllowed)
        }
    }

    @Test fun importarVuelveALeerAunqueDigaNoVault() = runTest {
        for ((caso, importa) in importaciones()) {
            vacia()
            val antes = conBoveda()
            val guardada = File(tmp.root, "guardada")
            assertTrue(File(boveda.path).renameTo(guardada))
            val s = store()
            s.load()
            assertEquals(caso, VaultState.NoVault, s.state.value)
            assertTrue(guardada.renameTo(File(boveda.path)))
            assertTexto("Abre la bóveda antes de importar una copia", fallo { importa(s) })
            assertEquals(caso, VaultState.Locked, s.state.value)
            assertArrayEquals(caso, antes, boveda.readBytes())
            assertEquals(caso, emptyList<String>(), apartados())
            assertEquals(caso, 0, ajustesDeImportar)
            assertEsLaDeSiempre(s)
        }
    }

    /** `replace` looks for itself: the file comes back once `checkCanReplace` has found none. */
    @Test fun importarVuelveALeerTambienAlReemplazar() = runTest {
        for ((caso, importa) in importaciones()) {
            vacia()
            val antes = conBoveda()
            val guardada = File(tmp.root, "guardada")
            assertTrue(File(boveda.path).renameTo(guardada))
            val s = store()
            s.load()
            beforeCopyRead = { if (it == CopyReadStep.DECODE_FILE) assertTrue(guardada.renameTo(File(boveda.path))) }
            assertTexto("Abre la bóveda antes de importar una copia", fallo { importa(s) })
            beforeCopyRead = {}
            assertEquals(caso, VaultState.Locked, s.state.value)
            assertArrayEquals(caso, antes, boveda.readBytes())
            assertEquals(caso, emptyList<String>(), apartados())
            assertEquals(caso, 0, ajustesDeImportar)
        }
    }

    /** The same when the disk stops answering between the two reads. */
    @Test fun importarSinPoderLeerAlReemplazarSeRechaza() = runTest {
        for ((caso, importa) in importaciones()) for (falla in listOf(OutOfMemoryError("test"), IOException("test"))) {
            vacia()
            val s = store()
            s.load()
            beforeCopyRead = { if (it == CopyReadStep.DECODE_FILE) boveda.alMirar = { throw falla } }
            assertTexto("Abre la bóveda antes de importar una copia", fallo { importa(s) })
            beforeCopyRead = {}
            boveda.alMirar = {}
            assertEquals(caso, VaultState.Locked, s.state.value)
            assertFalse(caso, s.biometricAllowed)
            assertFalse(caso, boveda.exists())
            assertEquals(caso, 0, ajustesDeImportar)
        }
    }

    /**
     * Review, H-1, and R72, 1: no vault when the import started, and one now: whoever asked for it replaces nothing, so it
     * goes over neither the one another call found or made while the copy was read, nor one just opened.
     */
    @Test fun importarEnUnHuecoVacioNoPisaLaQueAparezcaMientrasSeLeeLaCopia() = runTest {
        val otraImportacion = importaciones().getValue("sgbak")
        class Otra(val vuelve: Boolean, val abierta: List<String>?, val hace: suspend (VaultStore) -> Unit)
        val otras = mapOf(
            "create finds it" to Otra(true, null) { assertTrue(fallo { it.create(otraMaestra) } is IllegalStateException) },
            "unlock finds it" to Otra(true, null) { assertTrue(fallo { it.unlock(otraMaestra) } is CryptoFailure) },
            "unlock opens it" to Otra(true, listOf("Nota")) { it.unlock(maestra) },
            "create makes it" to Otra(false, listOf("Nueva")) {
                it.create(maestra)
                it.upsert(VaultEntry("n", EntryType.NOTE, "Nueva", createdAt = 0, updatedAt = 0))
                assertTrue(it.addAttachment("n", ByteArrayInputStream(ByteArray(10) { 4 }), "b.txt"))
            },
            "another import" to Otra(false, listOf("De la copia")) { otraImportacion(it) },
        )
        for ((forma, importa) in importaciones()) for ((cual, otra) in otras) {
            val caso = "$forma, $cual"
            vacia()
            conBoveda()
            val guardada = File(tmp.root, "guardada")
            assertTrue(File(boveda.path).renameTo(guardada))
            if (!otra.vuelve) assertTrue(att.deleteRecursively())
            val s = store()
            s.load()
            assertEquals(caso, VaultState.NoVault, s.state.value)
            lateinit var antes: ByteArray
            lateinit var suyos: Map<String, List<Byte>>
            fun abierta() = (s.state.value as? VaultState.Unlocked)?.entries?.map { it.title }
            beforeCopyRead = { paso ->
                if (paso == CopyReadStep.DECODE_FILE) {
                    beforeCopyRead = {} // The other import reads its copy too.
                    if (otra.vuelve) assertTrue(guardada.renameTo(File(boveda.path)))
                    runBlocking { otra.hace(s) }
                    assertEquals("$caso: before", otra.abierta, abierta())
                    antes = boveda.readBytes()
                    suyos = adjuntos()
                    ajustesDeImportar = 0
                }
            }
            val e = fallo { importa(s) }
            assertArrayEquals(caso, antes, boveda.readBytes())
            assertEquals(caso, suyos, adjuntos())
            assertEquals("$caso: as it was", otra.abierta, abierta())
            if (otra.abierta == null) assertEquals(caso, VaultState.Locked, s.state.value)
            assertTexto("Abre la bóveda antes de importar una copia", e)
            assertEquals(caso, emptyList<String>(), apartados())
            assertEquals(caso, 0, ajustesDeImportar)
        }
    }

    /** R72, 1: whether there was none is decided before waiting for the mutex: one made meanwhile is not replaced. */
    @Test fun importarQueEsperaElMutexNoPisaLaRecienCreada() = runTest {
        for ((caso, importa) in importaciones()) {
            vacia()
            val s = store()
            s.load()
            val mutex = VaultStore::class.java.getDeclaredField("mutex").apply { isAccessible = true }.get(s) as Mutex
            mutex.lock()
            val crear = launch(start = CoroutineStart.UNDISPATCHED) { s.create(maestra, name = "Casa") }
            var copiaLeida = false
            beforeCopyRead = { copiaLeida = true }
            var e: Throwable? = null
            val importar = launch(start = CoroutineStart.UNDISPATCHED) { e = fallo { importa(s) } }
            mutex.unlock()
            crear.join()
            importar.join()
            assertEquals(caso, "Casa", (s.state.value as VaultState.Unlocked).data.name)
            assertTexto("Abre la bóveda antes de importar una copia", e)
            assertFalse("$caso: refused before the copy is read", copiaLeida)
        }
    }

    /** Review, H-6: from [VaultState.Locked] without its header, with the vault gone or damaged since. */
    @Test fun importarDesdeLockedSinCabeceraYSinBovedaEntra() = runTest {
        for ((forma, importa) in importaciones()) for (dañada in listOf(false, true)) {
            val caso = "$forma, damaged: $dañada"
            vacia()
            conBoveda()
            val suyos = adjuntos()
            sinMemoria()
            val s = store()
            s.load()
            assertEquals(caso, VaultState.Locked, s.state.value)
            boveda.alMirar = {}
            if (dañada) boveda.writeText("dañado") else boveda.delete()
            importa(s)
            assertEquals(caso, listOf("De la copia"), (s.state.value as VaultState.Unlocked).entries.map { it.title })
            assertEquals(caso, if (dañada) listOf("att.bad-5000", "vault.bin.bad-5000") else emptyList<String>(), apartados())
            if (dañada) {
                assertEquals(caso, "dañado", apartado(boveda, "5000").readText())
                assertEquals(caso, suyos, adjuntos(apartado(att, "5000")))
            }
        }
    }

    // ---- «Importando» (R72, 2) ----

    @Test fun importandoSeQuitaConExitoConErrorYConCancelacion() = runTest {
        for ((forma, importa) in importaciones()) for (fin in listOf("success", "error", "cancelled")) {
            val caso = "$forma, $fin"
            vacia()
            val s = store()
            s.load()
            assertFalse(caso, s.importando.value)
            lateinit var importacion: Job
            var alLeer = false
            beforeCopyRead = {
                alLeer = s.importando.value
                if (fin == "error") throw IOException("test")
                if (fin == "cancelled") importacion.cancel()
            }
            var e: Throwable? = null
            importacion = launch { e = fallo { importa(s) } }
            importacion.join()
            beforeCopyRead = {}
            assertTrue("$caso: while it runs", alLeer)
            assertEquals("$caso: $e", fin == "success", e == null)
            assertEquals(caso, fin == "cancelled", importacion.isCancelled)
            assertFalse("$caso: at the end", s.importando.value)
        }
    }

    /** Refused before the copy is read, too. */
    @Test fun importandoSeQuitaSiSeRechaza() = runTest {
        for ((caso, importa) in importaciones()) {
            vacia()
            conBoveda()
            val s = store()
            s.load()
            assertTexto("Abre la bóveda antes de importar una copia", fallo { importa(s) })
            assertFalse(caso, s.importando.value)
        }
    }

    @Test fun importandoSigueHastaQueAcabaLaUltima() = runTest {
        val copias = importaciones()
        conBoveda()
        val s = store()
        s.load()
        s.unlock(maestra)
        val mutex = VaultStore::class.java.getDeclaredField("mutex").apply { isAccessible = true }.get(s) as Mutex
        mutex.lock()
        val larga = launch(start = CoroutineStart.UNDISPATCHED) { copias.getValue("sgbak")(s) }
        assertTrue(larga.isActive)
        assertTrue(fallo { s.importReplace("no es una copia", maestra) } is CryptoFailure)
        assertTrue("the first one is still running", s.importando.value)
        mutex.unlock()
        larga.join()
        assertFalse(s.importando.value)
        assertEquals(listOf("De la copia"), (s.state.value as VaultState.Unlocked).entries.map { it.title })
    }

    /** «Crea tu bóveda» turns its two buttons off and shows its circle meanwhile. Read from the code: no Compose test here. */
    @Test fun crearEImportarEsperanEnLaPantalla() {
        val pantalla = generateSequence(File(".").absoluteFile) { it.parentFile }
            .map { File(it, "app/src/main/java/app/seguridad/ui/screens/VaultScreen.kt") }.first { it.isFile }.readText()
            .substringAfter("private fun CreateVault(").substringBefore("private fun UnlockVault(")
        for (linea in listOf(
            "val importando by store.importando.collectAsStateWithLifecycle()", "val ocupada = busy || importando", "enabled = !ocupada && words != null",
            "if (ocupada) CircularProgressIndicator(", "OutlinedButton(onClick = onImport, enabled = !ocupada,",
        )) assertTrue(linea, linea in pantalla)
    }

    // ---- Leaving the app, and the open vault ----

    @Test fun salirDeLaAppAlComprobarElDiscoDejaCerradaLaImportada() = runTest {
        for ((caso, importa) in importaciones()) {
            vacia()
            val s = store()
            s.load()
            var leyendoLaCopia = false
            var salio = false
            beforeCopyRead = { leyendoLaCopia = true }
            boveda.alMirar = {
                if (!salio) {
                    assertFalse("$caso: in checkCanReplace, before the copy is read", leyendoLaCopia)
                    salio = true
                    s.lock(LockReason.LEFT_APP)
                }
            }
            importa(s)
            assertTrue(caso, salio)
            assertNull(caso, s.dataKeyCopy())
            assertImportadaYCerrada(caso, s)
        }
    }

    @Test fun importarConLaAbiertaNoLeeElDiscoAntes() = runTest {
        for ((caso, importa) in importaciones()) {
            vacia()
            conBoveda()
            val s = store()
            s.load()
            s.unlock(maestra)
            val mutex = VaultStore::class.java.getDeclaredField("mutex").apply { isAccessible = true }.get(s) as Mutex
            boveda.miradas = 0
            var leyendoLaCopia = false
            beforeCopyRead = { leyendoLaCopia = true }
            mutex.lock()
            val job = launch(start = CoroutineStart.UNDISPATCHED) { importa(s) }
            assertTrue("$caso: past checkCanReplace with the mutex taken", leyendoLaCopia)
            assertEquals(caso, 0, boveda.miradas)
            mutex.unlock()
            job.join()
            assertEquals(caso, listOf("De la copia"), (s.state.value as VaultState.Unlocked).entries.map { it.title })
            assertEquals("$caso: nor in replace", 0, boveda.miradas)
        }
    }

    @Test fun bloquearMientrasSeLeeLaCopiaLaGuarda() = runTest {
        val copia = ByteArrayOutputStream()
        val origen = VaultStore(File(tmp.newFolder(), "vault.bin"), Dispatchers.Unconfined, Dispatchers.Unconfined, now = { 4_000L }, kdf = { KdfParams(1024, 1, 1) })
        origen.load()
        origen.create(otraMaestra)
        origen.upsert(VaultEntry("c", EntryType.NOTE, "De la copia", createdAt = 0, updatedAt = 0))
        assertTrue(origen.exportBackup(copia))
        conBoveda()
        val s = store()
        s.load()
        s.unlock(maestra)
        val entrada = object : FilterInputStream(ByteArrayInputStream(copia.toByteArray())) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (s.state.value is VaultState.Unlocked) s.lock(LockReason.LEFT_APP)
                return super.read(b, off, len)
            }
        }
        s.importReplace(entrada, otraMaestra)
        assertImportadaYCerrada("sgbak", s)
    }

    // ---- Opening and deleting without the header ----

    @Test fun abrirSinCabeceraVuelveALeer() = runTest {
        val antes = conBoveda()
        sinMemoria()
        val s = store()
        s.load()
        assertTexto(VAULT_NO_MEMORY, fallo { s.unlock(maestra) })
        assertEquals(VaultState.Locked, s.state.value)
        assertEquals(emptyList<String>(), apartados())
        boveda.alMirar = {}
        assertArrayEquals(antes, boveda.readBytes())
        assertTrue("a wrong one is still said", fallo { s.unlock(otraMaestra) } is CryptoFailure)
        assertEquals(VaultState.Locked, s.state.value)
        assertEsLaDeSiempre(s)
    }

    @Test fun abrirDesdeNoVaultSinPoderLeerQuedaBloqueada() = runTest {
        val s = store()
        s.load()
        assertEquals(VaultState.NoVault, s.state.value)
        sinMemoria()
        assertTexto(VAULT_NO_MEMORY, fallo { s.unlock(maestra) })
        assertEquals(VaultState.Locked, s.state.value)
    }

    /** Review, H-4: a vault no longer shown is neither read nor set aside, to open it or to delete it. */
    @Test fun laQueYaNoEsLaActivaNoSeLeeNiSeAparta() = runTest {
        conBoveda()
        sinMemoria()
        var activa = true
        val s = store(active = { activa })
        s.load()
        boveda.alMirar = {}
        boveda.writeText("dañado")
        activa = false
        boveda.miradas = 0
        assertNull(s.checkMasterToDelete(maestra))
        assertEquals("to delete it", 0, boveda.miradas)
        s.unlock(maestra)
        assertEquals("to open it", 0, boveda.miradas)
        assertEquals(VaultState.Locked, s.state.value)
        assertEquals("dañado", boveda.readText())
        assertEquals(emptyList<String>(), apartados())
    }

    @Test fun abrirSinCabeceraYSinBovedaDejaCrearla() = runTest {
        for (dañada in listOf(false, true)) {
            vacia()
            conBoveda()
            sinMemoria()
            val s = store()
            s.load()
            assertEquals(VaultState.Locked, s.state.value)
            boveda.alMirar = {}
            if (dañada) boveda.writeText("dañado") else boveda.delete()
            s.unlock(maestra)
            assertEquals(VaultState.NoVault, s.state.value)
            assertEquals(if (dañada) listOf("att.bad-5000", "vault.bin.bad-5000") else emptyList<String>(), apartados())
            assertFalse(boveda.exists())
        }
    }

    @Test fun abrirConIOExceptionNoDiceContrasenaIncorrecta() = runTest {
        conBoveda()
        val vuelve = estorba()
        val s = store()
        s.load()
        val e = fallo { s.unlock(maestra) }
        assertTrue("$e", e is IOException) // VaultScreen: «No se pudo abrir la bóveda».
        assertEquals(VaultState.Locked, s.state.value)
        assertEquals(emptyList<String>(), apartados())
        vuelve()
        assertEsLaDeSiempre(s)
    }

    @Test fun borrarSinCabeceraVuelveALeer() = runTest {
        val antes = conBoveda()
        sinMemoria()
        val s = store()
        s.load()
        assertTexto(VAULT_NO_MEMORY, fallo { s.checkMasterToDelete(maestra) })
        boveda.alMirar = {}
        assertEquals("Casa", s.checkMasterToDelete(maestra))
        assertTrue(fallo { s.checkMasterToDelete(otraMaestra) } is CryptoFailure)
        assertEquals(VaultState.Locked, s.state.value)
        assertFalse("still without its header", s.biometricAllowed)
        assertArrayEquals(antes, boveda.readBytes())
        val vuelve = estorba()
        assertTrue(fallo { s.checkMasterToDelete(maestra) } is IOException)
        vuelve()
        boveda.writeText("dañado")
        assertNull(s.checkMasterToDelete(maestra))
        assertEquals("dañado", boveda.readText())
        boveda.delete()
        assertNull(s.checkMasterToDelete(maestra))
        assertEquals(VaultState.Locked, s.state.value)
        assertEquals(emptyList<String>(), apartados())
    }

    @Test fun conLaClaveSinCabeceraNoSeAbreYSeBorra() = runTest {
        conBoveda()
        val abierta = store()
        abierta.load()
        abierta.unlock(maestra)
        val clave = abierta.dataKeyCopy()!!
        abierta.lock()
        sinMemoria()
        val s = store()
        s.load()
        boveda.alMirar = {}
        boveda.miradas = 0
        s.unlockWithKey(clave)
        assertArrayEquals(ByteArray(32), clave)
        assertEquals(VaultState.Locked, s.state.value)
        assertEquals("it does not read", 0, boveda.miradas)
    }

    // ---- A creation that fails ----

    @Test fun crearFallidoSinPoderReleerNoDejaCrearOtra() = runTest {
        var falla = true
        val s = store(writeFile = { f, t ->
            f.writeText(t)
            if (falla) {
                sinMemoria()
                throw OutOfMemoryError("test")
            }
        })
        s.load()
        assertTexto(KDF_NO_MEMORY_NOW, fallo { s.create(maestra) })
        assertEquals(VaultState.Locked, s.state.value)
        assertFalse(s.biometricAllowed)
        falla = false
        val escrita = boveda.readBytes()
        assertTrue(fallo { s.create(otraMaestra) } is IllegalStateException)
        boveda.alMirar = {}
        assertArrayEquals(escrita, boveda.readBytes())
        assertEquals(emptyList<String>(), apartados())
        s.unlock(maestra)
        assertTrue(s.state.value is VaultState.Unlocked)
    }

    @Test fun crearFallidoConElArchivoAMediasNoLoToca() = runTest {
        val s = store(writeFile = { f, _ -> f.writeText("a medias"); throw IOException("test") })
        s.load()
        assertTrue(fallo { s.create(maestra) } is IOException)
        assertEquals(VaultState.NoVault, s.state.value)
        assertEquals("a medias", boveda.readText())
        assertEquals(emptyList<String>(), apartados())
    }

    // ---- Nothing touched when it cannot be set aside ----

    @Test fun losAjustesNoSeTocanSiNoSePuedeApartar() = runTest {
        for ((caso, pisa) in importaciones() + mapOf<String, suspend (VaultStore) -> Unit>("crear" to { it.create(maestra) })) {
            vacia()
            boveda.writeText("dañado")
            var falla = true
            val s = store { de, a -> !falla && de.renameTo(a) }
            s.load()
            val generacion = s.generation
            assertTexto(KEEP_ASIDE_FAILED, fallo { pisa(s) })
            assertEquals(caso, 0, ajustesDeCrear + ajustesDeImportar)
            assertEquals(caso, generacion, s.generation)
            falla = false
            pisa(s) // And it can be tried again.
            assertEquals(caso, 1, ajustesDeCrear + ajustesDeImportar)
            assertTrue(caso, s.state.value is VaultState.Unlocked)
            assertEquals(caso, "dañado", apartado(boveda, "5000").readText())
        }
    }

    @Test fun apartarVaAntesDeEscribirNada() = runTest {
        for ((caso, pisa) in importaciones() + mapOf<String, suspend (VaultStore) -> Unit>("crear" to { it.create(maestra) })) {
            vacia()
            conBoveda()
            boveda.writeText("dañado")
            val antes = nombres()
            val suyos = adjuntos()
            var escrituras = 0
            val s = store(writeFile = { f, t -> escrituras++; f.writeText(t) }) { _, _ -> false }
            s.load()
            assertTexto(KEEP_ASIDE_FAILED, fallo { pisa(s) })
            assertEquals(caso, antes, nombres())
            assertEquals(caso, suyos, adjuntos())
            assertEquals(caso, 0, escrituras)
            assertEquals(caso, "dañado", boveda.readText())
        }
    }

    /** R47, word for word, and it reaches «Crea tu bóveda» and «Importar copia». */
    @Test fun elTextoLlegaALasPantallas() {
        val texto = "No se ha podido apartar el archivo de la bóveda anterior, que no se puede leer. Sigue en su sitio, y no se ha " +
            "creado ni importado nada. Reinicia el móvil y vuelve a intentarlo."
        assertEquals(texto, KEEP_ASIDE_FAILED)
        assertEquals(texto, copyFailureText(CryptoFailure(KEEP_ASIDE_FAILED)))
        assertEquals(texto, createVaultErrorText(CryptoFailure(KEEP_ASIDE_FAILED)))
        assertEquals(KDF_NO_MEMORY_NOW, createVaultErrorText(CryptoFailure(KDF_NO_MEMORY_NOW)))
        assertEquals("No se pudo crear la bóveda. Inténtalo de nuevo.", createVaultErrorText(IOException("x")))
        val pantalla = generateSequence(File(".").absoluteFile) { it.parentFile }
            .map { File(it, "app/src/main/java/app/seguridad/ui/screens/VaultScreen.kt") }.first { it.isFile }.readText()
        assertTrue("failed = createVaultErrorText(e)" in pantalla)
    }
}
