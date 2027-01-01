// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import app.seguridad.AppContainer
import app.seguridad.SETTINGS_FILE
import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.FallaAlEntrar
import app.seguridad.crypto.KDF_NO_MEMORY_NOW
import app.seguridad.crypto.KdfParams
import app.seguridad.crypto.conLoQuePideAlAzar
import app.seguridad.imports.DuplicateChoice
import app.seguridad.imports.IMPORT_NO_MEMORY
import app.seguridad.imports.ImportFormat
import app.seguridad.imports.ImportRead
import app.seguridad.imports.ImportedItem
import app.seguridad.imports.importedEntry
import app.seguridad.imports.planImport
import app.seguridad.nucleo.Sabido
import app.seguridad.settings.withTargetAdded
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/**
 * RT-21, part c (ruling of the director on the final attack): an [OutOfMemoryError] while a copy or the vault is read is
 * the last defence, and says what is true: [COPY_NO_MEMORY] with nothing changed, [VAULT_NO_MEMORY] with the vault saved
 * and locked and its fingerprint on. The error is made by hand through [VaultCrypto.beforeDecode]: no test runs out of
 * memory for real.
 */
class NoMemoryTest {
    @get:Rule val tmp = TemporaryFolder()

    private val master = "maestra-de-prueba-memoria"

    @After fun reset() {
        VaultCrypto.beforeDecode = {}
        VaultCrypto.beforeEncode = {}
        beforeCopyRead = {}
    }

    private fun failAt(step: CopyReadStep) {
        beforeCopyRead = { if (it == step) throw OutOfMemoryError() }
    }

    private fun failDecode(times: Int = Int.MAX_VALUE) {
        var left = times
        VaultCrypto.beforeDecode = { if (left-- > 0) throw OutOfMemoryError() }
    }

    private suspend fun expect(text: String, block: suspend () -> Unit) {
        try {
            block()
            fail("No failure")
        } catch (e: CryptoFailure) {
            assertEquals(text, e.message)
        }
    }

    private fun note(id: String) = VaultEntry(id, EntryType.NOTE, "Nota $id", notes = "n $id", createdAt = 0, updatedAt = 0)

    /**
     * Final review of 2.1.2, A-1: the settings as JSON without the A11 clock marks. The highest time seen is the wall
     * clock's bookkeeping, written in the background (AppContainer.saveClock, in the app's scope) whenever it is due, so
     * its first write for a vault may land during the import: every `clockHighWaterMs` goes, and then each vault of
     * `perVault` left empty by that, and `perVault` itself if none is left. Anything else of the settings (a
     * vault, a copy target, a request) still counts.
     */
    private fun withoutClock(bytes: ByteArray): JsonElement {
        fun strip(e: JsonElement): JsonElement = when (e) {
            is JsonObject -> JsonObject(e.filterKeys { it != "clockHighWaterMs" }.mapValues { (k, v) ->
                val stripped = strip(v)
                if (k == "perVault" && stripped is JsonObject) JsonObject(stripped.filterValues { it !is JsonObject || it.isNotEmpty() }) else stripped
            }.filterNot { (k, v) -> k == "perVault" && v is JsonObject && v.isEmpty() })
            is JsonArray -> JsonArray(e.map(::strip))
            else -> e
        }
        return strip(Json.parseToJsonElement(bytes.decodeToString()))
    }

    /** A-1: only the clock marks, and a vault left empty by them, are left out; anything else still counts. */
    @Test fun withoutClockLeavesOutOnlyTheClock() {
        fun j(s: String) = withoutClock(s.toByteArray())
        assertEquals(j("""{"perVault":{}}"""), j("""{"perVault":{"principal":{"clockHighWaterMs":5}}}"""))
        assertEquals(j("""{"a":1}"""), j("""{"a":1,"clockHighWaterMs":7}"""))
        // Before the first mark of all, the settings have no perVault yet: defaults are not written.
        assertEquals(j("""{"a":1}"""), j("""{"a":1,"perVault":{"principal":{"clockHighWaterMs":5}}}"""))
        assertFalse(j("""{"a":1}""") == j("""{"a":1,"perVault":{"principal":{"clockHighWaterMs":5,"x":1}}}"""))
        assertFalse(j("""{"perVault":{}}""") == j("""{"perVault":{"principal":{"clockHighWaterMs":5,"targets":[]}}}"""))
        assertFalse(j("""{"perVault":{"principal":{}}}""") == j("""{"perVault":{"otra":{"x":1}}}"""))
    }

    private fun assertSettingsSameButTheClock(message: String, before: ByteArray) =
        assertEquals(message, withoutClock(before), withoutClock(File(tmp.root, SETTINGS_FILE).readBytes()))

    @Test fun anImportWithoutMemoryChangesNothing() = runTest {
        val c = AppContainer(tmp.root, tmp.newFolder("cache"), appVersion = "test", appScope = backgroundScope)
        c.settings.load()
        c.vault.load()
        c.vault.create(master.toCharArray())
        c.vault.upsert(note("1"))
        c.settings.updateVault(c.activeVaultId) { it.withTargetAdded("content://prueba", app.seguridad.vault.BackupSchedule.ON_CHANGE) }
        val copy = ByteArrayOutputStream().also { assertTrue(c.vault.exportBackup(it)) }.toByteArray()
        val dir = c.registry.dirOf(c.activeVaultId)
        val vaultBefore = File(dir, "vault.bin").readBytes()
        val settingsBefore = File(tmp.root, SETTINGS_FILE).readBytes()
        failDecode()
        expect(COPY_NO_MEMORY) { c.vault.importReplace(ByteArrayInputStream(copy), master.toCharArray()) }
        assertArrayEquals(vaultBefore, File(dir, "vault.bin").readBytes())
        assertSettingsSameButTheClock("settings", settingsBefore) // A-1: the clock mark may be written meanwhile.
        assertTrue("the temporary folder goes", dir.walkTopDown().none { it.name.startsWith("import-") })
        assertTrue(c.vault.state.value is VaultState.Unlocked)
    }

    /**
     * Round 2 of the fixes of the attack, informative 3: out of memory at each read before the checks of «Importar copia»
     * (a `.sgbak`: reading it into its folder and decoding its file; a JSON export of 1.0: its bytes, its text and its
     * file) is [COPY_NO_MEMORY], with the vault's file and settings.json the same byte for byte, the temporary folder gone
     * and the vault still open.
     */
    @Test fun readingACopyWithoutMemoryChangesNothing() = runTest {
        val c = AppContainer(tmp.root, tmp.newFolder("cache"), appVersion = "test", appScope = backgroundScope)
        c.settings.load()
        c.vault.load()
        c.vault.create(master.toCharArray())
        c.vault.upsert(note("1"))
        c.settings.updateVault(c.activeVaultId) { it.withTargetAdded("content://prueba", app.seguridad.vault.BackupSchedule.ON_CHANGE) }
        val copy = ByteArrayOutputStream().also { assertTrue(c.vault.exportBackup(it)) }.toByteArray()
        val export = javaClass.getResourceAsStream("/seguridad/export-1.0.2.json")!!.use { it.readBytes() }
        val dir = c.registry.dirOf(c.activeVaultId)
        val vaultBefore = File(dir, "vault.bin").readBytes()
        val settingsBefore = File(tmp.root, SETTINGS_FILE).readBytes()
        val cases = listOf(
            Triple("sgbak", copy to master, listOf(CopyReadStep.READ, CopyReadStep.DECODE_FILE)),
            Triple("json", export to "maestra-de-prueba", listOf(CopyReadStep.READ, CopyReadStep.TEXT, CopyReadStep.DECODE_FILE)),
        )
        for ((name, file, steps) in cases) for (step in steps) {
            failAt(step)
            try {
                c.vault.importReplace(ByteArrayInputStream(file.first), file.second.toCharArray())
                fail("$name, $step: imported")
            } catch (e: CryptoFailure) {
                assertEquals("$name, $step", COPY_NO_MEMORY, e.message)
            }
            assertArrayEquals("$name, $step", vaultBefore, File(dir, "vault.bin").readBytes())
            assertSettingsSameButTheClock("$name, $step", settingsBefore) // A-1.
            assertTrue("$name, $step: the temporary folder goes", tmp.root.walkTopDown().none { it.name.startsWith("import-") })
            assertTrue("$name, $step", c.vault.state.value is VaultState.Unlocked)
        }
        // Without the seam, the same copy imports: each step above was really reached.
        beforeCopyRead = {}
        c.vault.importReplace(ByteArrayInputStream(copy), master.toCharArray())
        assertTrue(c.vault.state.value is VaultState.Unlocked)
    }

    /** Informative 3: the same in «Comprobar una copia», reading the copy and decoding its file; no folder is left. */
    @Test fun checkingACopyWithoutMemoryAtEachReadLeavesNoFolder() = runTest {
        val s = VaultStore(File(tmp.newFolder("b"), "vault.bin"), Dispatchers.Unconfined, Dispatchers.Unconfined, kdf = { KdfParams(1024, 1, 1) })
            .apply { load(); create(master.toCharArray()); upsert(note("1")) }
        val copy = ByteArrayOutputStream().also { assertTrue(s.exportBackup(it)) }.toByteArray()
        val temp = File(tmp.root, "comprobar")
        for (step in listOf(CopyReadStep.READ, CopyReadStep.DECODE_FILE)) {
            failAt(step)
            expect(COPY_NO_MEMORY) { checkBackup(ByteArrayInputStream(copy), master.toCharArray(), temp, Dispatchers.Unconfined, Dispatchers.Unconfined) }
            assertTrue("$step", temp.listFiles().isNullOrEmpty())
        }
        beforeCopyRead = {}
        assertEquals(1, checkBackup(ByteArrayInputStream(copy), master.toCharArray(), temp, Dispatchers.Unconfined, Dispatchers.Unconfined).entries.values.sum())
    }

    @Test fun aCheckWithoutMemoryLeavesNoFolder() = runTest {
        val s = VaultStore(File(tmp.newFolder("a"), "vault.bin"), Dispatchers.Unconfined, Dispatchers.Unconfined, kdf = { KdfParams(1024, 1, 1) })
            .apply { load(); create(master.toCharArray()); upsert(note("1")) }
        val copy = ByteArrayOutputStream().also { assertTrue(s.exportBackup(it)) }.toByteArray()
        val temp = File(tmp.root, "comprobar")
        failDecode()
        expect(COPY_NO_MEMORY) { checkBackup(ByteArrayInputStream(copy), master.toCharArray(), temp, Dispatchers.Unconfined, Dispatchers.Unconfined) }
        assertTrue(temp.listFiles().isNullOrEmpty())
    }

    @Test fun anImportAsNewWithoutMemoryLeavesNoVault() = runTest {
        val c = AppContainer(tmp.root, tmp.newFolder("cache"), appVersion = "test", appScope = backgroundScope)
        c.settings.load()
        c.vault.load()
        c.vault.create(master.toCharArray(), name = "Uno")
        c.vault.upsert(note("1"))
        val copy = ByteArrayOutputStream().also { assertTrue(c.vault.exportBackup(it)) }.toByteArray()
        val before = c.registry.vaults.value
        val active = c.activeVaultId
        val vaultBefore = File(c.registry.dirOf(active), "vault.bin").readBytes()
        failDecode()
        expect(COPY_NO_MEMORY) { c.importAsNewVault(ByteArrayInputStream(copy), master.toCharArray(), "") }
        assertEquals(before, c.registry.vaults.value)
        assertEquals(active, c.activeVaultId)
        assertTrue(c.vault.state.value is VaultState.Unlocked)
        assertArrayEquals(vaultBefore, File(c.registry.dirOf(active), "vault.bin").readBytes())
    }

    /**
     * Round 2, point 6 of the coordinator: «Importar como bóveda nueva» out of memory at each read of the copy (reading
     * it and decoding its file, informative 3) undoes its new slot (AppContainer.newVault catches any Throwable and drops
     * it), so «No se ha cambiado nada» stays true.
     */
    @Test fun anImportAsNewWithoutMemoryAtEachReadLeavesNoVault() = runTest {
        val c = AppContainer(tmp.root, tmp.newFolder("cache"), appVersion = "test", appScope = backgroundScope)
        c.settings.load()
        c.vault.load()
        c.vault.create(master.toCharArray(), name = "Uno")
        c.vault.upsert(note("1"))
        val copy = ByteArrayOutputStream().also { assertTrue(c.vault.exportBackup(it)) }.toByteArray()
        val before = c.registry.vaults.value
        val active = c.activeVaultId
        val settingsBefore = File(tmp.root, SETTINGS_FILE).readBytes()
        for (step in listOf(CopyReadStep.READ, CopyReadStep.DECODE_FILE)) {
            failAt(step)
            expect(COPY_NO_MEMORY) { c.importAsNewVault(ByteArrayInputStream(copy), master.toCharArray(), "") }
            assertEquals("$step", before, c.registry.vaults.value)
            assertEquals("$step", active, c.activeVaultId)
            // The highest time seen (A11) is the wall clock's bookkeeping, saved by startClock whatever happens next: only
            // it may move, also by its first write for a vault (A-1); nothing else of the settings changes (no vault, no
            // copy target, no request).
            assertSettingsSameButTheClock("$step", settingsBefore)
            assertTrue("$step", c.vault.state.value is VaultState.Unlocked)
        }
    }

    @Test fun anUnlockWithTheMasterWithoutMemoryIsNeverAWrongPassword() = runTest {
        val dir = tmp.newFolder("m")
        val s = VaultStore(File(dir, "vault.bin"), Dispatchers.Unconfined, Dispatchers.Unconfined, kdf = { KdfParams(1024, 1, 1) })
            .apply { load(); create(master.toCharArray()); upsert(note("1")) }
        s.lock()
        val before = File(dir, "vault.bin").readBytes()
        failDecode(times = 1)
        try {
            s.unlock(master.toCharArray())
            fail("It opened")
        } catch (e: CryptoFailure) {
            assertEquals(VAULT_NO_MEMORY, masterUnlockErrorText(e))
            assertFalse(masterUnlockErrorText(e) == WRONG_MASTER)
        }
        assertEquals(VaultState.Locked, s.state.value)
        assertArrayEquals(before, File(dir, "vault.bin").readBytes())
        s.unlock(master.toCharArray())
        assertTrue(s.state.value is VaultState.Unlocked)
    }

    @Test fun anUnlockWithTheFingerprintWithoutMemoryKeepsTheFingerprint() = runTest {
        val s = VaultStore(File(tmp.newFolder("h"), "vault.bin"), Dispatchers.Unconfined, Dispatchers.Unconfined, kdf = { KdfParams(1024, 1, 1) })
            .apply { load(); create(master.toCharArray()); upsert(note("1")) }
        val key = s.dataKeyCopy()!!
        s.lock()
        failDecode(times = 1)
        try {
            s.unlockWithKey(key.copyOf())
            fail("It opened")
        } catch (e: StaleBiometricKey) {
            fail("Taken for a stale key: the fingerprint would be turned off")
        } catch (e: CryptoFailure) {
            assertEquals(VAULT_NO_MEMORY, e.message)
        }
        assertEquals(VaultState.Locked, s.state.value)
        s.unlockWithKey(key.copyOf())
        assertTrue(s.state.value is VaultState.Unlocked)
    }

    // ---- 3.0, task 3.2: a text, and never an Error ----

    private val claro = KdfParams(1024, 1, 1)

    private class Caso(val s: VaultStore, val file: File)

    /** An open vault with a note, «1», in its own folder. */
    private suspend fun abierta(
        writeFile: (File, String) -> Unit = { f, t -> f.writeText(t) },
        onClockSeen: (Long) -> Unit = {},
        onClockReset: (Long) -> Unit = {},
        kdf: () -> KdfParams = { claro },
        kekDerive: KekDerive = EXISTING_DERIVE,
        onCostKept: () -> Unit = {},
    ): Caso {
        val file = File(tmp.newFolder(), "vault.bin")
        val s = VaultStore(
            file, Dispatchers.Unconfined, Dispatchers.Unconfined, kdf = kdf, writeFile = writeFile, onClockSeen = onClockSeen, onClockReset = onClockReset, kekDerive = kekDerive,
            onCostKept = onCostKept,
        )
        s.load()
        s.create(master.toCharArray())
        s.upsert(note("1"))
        return Caso(s, file)
    }

    private fun VaultStore.notas() = (state.value as VaultState.Unlocked).entries.map { it.id }

    /** The two operations of the table that save with the same text. */
    private val guardados = listOf<Pair<String, suspend (VaultStore) -> Unit>>(
        "guardar" to { it.upsert(note("2")) },
        "cambiar la maestra" to { it.changeMaster("otra-maestra-de-prueba".toCharArray()) },
    )

    /** Once the write has begun, only what is known: written (its notice came) or not known. Never «sigue como estaba». */
    @Test fun sinMemoriaTrasEmpezarAEscribirNoDiceQueSigueComoEstaba() = runTest {
        for ((que, f) in guardados) for (llega in listOf(false, true)) {
            var falla = false
            val c = abierta(writeFile = { file, t ->
                if (!falla || llega) file.writeText(t)
                if (falla) throw OutOfMemoryError("test")
            })
            falla = true
            val e = runCatching { f(c.s) }.exceptionOrNull()
            assertTrue("$que, $llega: $e", e is CryptoFailure)
            assertEquals("$que, $llega", Sabido.NO_SE_SABE.frase, e!!.message)
            assertFalse("sigue como estaba" in e.message!!)
            assertEquals("$que, $llega: not locked yet (task 3.13)", listOf("1"), c.s.notas())
        }
        // Written, and its notice came: it fails later, as the vault tells its clock.
        var falla = false
        val c = abierta(onClockSeen = { if (falla) throw OutOfMemoryError("test") })
        falla = true
        expect(Sabido.GUARDADO.frase) { c.s.upsert(note("2")) }
        falla = false
        c.s.lock()
        c.s.unlock(master.toCharArray())
        assertEquals("it is", listOf("1", "2"), c.s.notas().sorted())
    }

    /** The text of the file is made before the write begins: without memory for it, nothing is written. */
    @Test fun sinMemoriaAlHacerElTextoDiceQueSigueComoEstaba() = runTest {
        for ((que, f) in guardados) {
            var escrituras = 0
            val c = abierta(writeFile = { file, t -> escrituras++; file.writeText(t) })
            val antes = c.file.readBytes()
            val abiertaCon = c.s.dataKeyCopy()!!
            escrituras = 0
            VaultCrypto.beforeEncode = { throw OutOfMemoryError("test") }
            val pedidos = conLoQuePideAlAzar { expect(SAVE_NO_MEMORY) { f(c.s) } }
            VaultCrypto.beforeEncode = {}
            assertEquals(que, 0, escrituras)
            assertArrayEquals(que, antes, c.file.readBytes())
            assertEquals(que, listOf("1"), c.s.notas())
            assertArrayEquals("$que: the open vault keeps its key", abiertaCon, c.s.dataKeyCopy())
            if (que != "guardar") assertArrayEquals("the new key", ByteArray(32), pedidos.first { it.size == 32 })
            assertTrue(c.s.upsert(note("3")))
        }
    }

    @Test fun importarDeOtraAppSinMemoriaDaSuTexto() = runTest {
        var falla = false
        val c = abierta(writeFile = { f, t -> if (falla) throw OutOfMemoryError("test") else f.writeText(t) })
        val antes = c.file.readBytes()
        val leido = ImportRead(ImportFormat.OTPAUTH, listOf(ImportedItem(0, importedEntry(EntryType.NOTE, "Otra", notes = "u"), emptyList())), emptyList(), 0)
        val plan = c.s.planImport(leido)!!
        VaultCrypto.beforeEncode = { throw OutOfMemoryError("test") }
        expect(IMPORT_NO_MEMORY) { c.s.applyImport(plan, DuplicateChoice.SKIP, emptyMap()) }
        VaultCrypto.beforeEncode = {}
        falla = true
        expect(Sabido.NO_SE_SABE.frase) { c.s.applyImport(plan, DuplicateChoice.SKIP, emptyMap()) }
        assertArrayEquals(antes, c.file.readBytes())
        assertEquals(listOf("1"), c.s.notas())
    }

    /** Opening, after the derivation: telling the clock, and as it opens. Locked, no key left, and it opens later. */
    @Test fun abrirSinMemoriaTrasDerivarQuedaCerradaYSinClave() = runTest {
        for (caso in listOf("reloj", "al abrir")) {
            var falla = ""
            var coste = claro
            var clave: ByteArray? = null
            val c = abierta(
                onClockReset = { if (falla == "reloj") throw OutOfMemoryError("test") },
                onClockSeen = { if (falla == "al abrir") throw OutOfMemoryError("test") },
                kdf = { coste },
                kekDerive = { m, use, sal, p, f, dek, n ->
                    clave = dek
                    EXISTING_DERIVE(m, use, sal, p, f, dek, n)
                },
            )
            c.s.lock()
            coste = KdfParams(1024, 2, 1) // Dearer than the file's: its key is wrapped again, and the test sees it.
            val antes = c.file.readBytes()
            falla = caso
            expect(VAULT_NO_MEMORY) { c.s.unlock(master.toCharArray()) }
            assertEquals(caso, VaultState.Locked, c.s.state.value)
            assertArrayEquals("$caso: the key", ByteArray(32), clave)
            assertEquals("$caso: none kept", null, c.s.dataKeyCopy())
            if (caso != "al abrir") assertArrayEquals(caso, antes, c.file.readBytes()) // There, the last check is already saved.
            falla = ""
            c.s.unlock(master.toCharArray())
            assertEquals(caso, listOf("1"), c.s.notas())
        }
    }

    @Test fun laHuellaSinMemoriaAlAbrirSigueActivadaYNoDejaLaClave() = runTest {
        var falla = false
        val c = abierta(onClockSeen = { if (falla) throw OutOfMemoryError("test") })
        val clave = c.s.dataKeyCopy()!!
        c.s.lock()
        falla = true
        val dada = clave.copyOf()
        expect(VAULT_NO_MEMORY) { c.s.unlockWithKey(dada) } // A CryptoFailure, not StaleBiometricKey, which turns it off.
        assertArrayEquals(ByteArray(32), dada)
        assertEquals(null, c.s.dataKeyCopy())
        assertEquals(VaultState.Locked, c.s.state.value)
        falla = false
        c.s.unlockWithKey(clave)
        assertEquals(listOf("1"), c.s.notas())
    }

    @Test fun confirmarLaMaestraSinMemoriaNoCambiaNada() = runTest {
        var falla = false
        val c = abierta(onClockReset = { if (falla) throw OutOfMemoryError("test") })
        val antes = c.file.readBytes()
        falla = true
        expect(KDF_NO_MEMORY_NOW) { c.s.confirmMaster(master.toCharArray()) }
        assertEquals(listOf("1"), c.s.notas())
        assertArrayEquals(antes, c.file.readBytes())
    }

    /** «Comprobar una copia»: no memory in the derivation itself, or once the key is made. */
    @Test fun comprobarUnaCopiaSinMemoriaTrasDerivarBorraLaClave() = runTest {
        val c = abierta()
        val copia = ByteArrayOutputStream().also { assertTrue(c.s.exportBackup(it)) }.toByteArray()
        val temp = File(tmp.root, "comprobar")
        var clave: ByteArray? = null
        suspend fun comprueba(unlock: (VaultFile, CharArray) -> ByteArray) =
            checkBackup(ByteArrayInputStream(copia), master.toCharArray(), temp, Dispatchers.Unconfined, Dispatchers.Unconfined, unlock)
        expect(COPY_NO_MEMORY) { comprueba { _, _ -> throw OutOfMemoryError("test") } }
        failDecode()
        expect(COPY_NO_MEMORY) { comprueba { f, pw -> VaultCrypto.unlock(f, pw).also { clave = it } } }
        assertArrayEquals(ByteArray(32), clave)
        assertTrue(temp.listFiles().isNullOrEmpty())
        assertEquals(listOf("1"), c.s.notas())
    }

    // ---- 3.0, the fixes of the review of task 3.2 ----

    /** [f] with no memory as the function [en] goes into its [antes]-th step that is not cancelled; what it throws, if anything. */
    private suspend fun sinMemoriaEn(en: String, antes: Int = 0, f: suspend () -> Unit): Throwable? {
        val falla = FallaAlEntrar(en, antes)
        val e = runCatching { withContext(falla) { f() } }.exceptionOrNull()
        assertTrue("$en: the place is reached", falla.fallo)
        return e
    }

    private fun assertDice(texto: String, e: Throwable?) {
        assertTrue("$e", e is CryptoFailure)
        assertEquals(texto, e!!.message)
    }

    /** A document that runs out of memory as it is read. */
    private val sinSitio = object : InputStream() {
        override fun read(): Int = throw OutOfMemoryError("test")
        override fun read(b: ByteArray, off: Int, len: Int): Int = throw OutOfMemoryError("test")
    }

    /**
     * An open vault whose key the test sees each time it is wrapped again: that is what [Observada.coste], once raised, makes an
     * unlock or an import do.
     */
    private inner class Observada {
        var coste = claro
        var clave: ByteArray? = null
        lateinit var c: Caso
    }

    private suspend fun observada() = Observada().also { o ->
        o.c = abierta(kdf = { o.coste }, kekDerive = { m, use, sal, p, f, dek, n ->
            o.clave = dek
            EXISTING_DERIVE(m, use, sal, p, f, dek, n)
        })
    }

    // T1: the step that saves and opens is not even entered: the key it was going to keep is wiped all the same.

    @Test fun sinMemoriaAlEntrarAGuardarLaMaestraNuevaSeBorraSuClave() = runTest {
        val c = abierta()
        val antes = c.file.readBytes()
        var e: Throwable? = null
        val pedidos = conLoQuePideAlAzar { e = sinMemoriaEn("changeMaster") { c.s.changeMaster("otra-maestra-de-prueba".toCharArray()) } }
        assertDice(SAVE_NO_MEMORY, e)
        assertArrayEquals(ByteArray(32), pedidos.first { it.size == 32 })
        assertEquals(listOf("1"), c.s.notas())
        assertArrayEquals(antes, c.file.readBytes())
    }

    @Test fun sinMemoriaAlEntrarAImportarSeBorraLaClaveDeLaCopia() = runTest {
        val o = observada()
        val copia = ByteArrayOutputStream().also { assertTrue(o.c.s.exportBackup(it)) }.toByteArray()
        val antes = o.c.file.readBytes()
        val abiertaCon = o.c.s.dataKeyCopy()!!
        o.coste = KdfParams(1024, 2, 1)
        assertDice(COPY_NO_MEMORY, sinMemoriaEn("replace") { o.c.s.importReplace(ByteArrayInputStream(copia), master.toCharArray()) })
        assertArrayEquals(ByteArray(32), o.clave)
        assertEquals(listOf("1"), o.c.s.notas())
        assertArrayEquals("the open vault keeps its key", abiertaCon, o.c.s.dataKeyCopy())
        assertArrayEquals(antes, o.c.file.readBytes())
    }

    @Test fun sinMemoriaAlEntrarAAbrirSeBorraLaClave() = runTest {
        val o = observada()
        val antes = o.c.file.readBytes()
        o.c.s.lock()
        o.coste = KdfParams(1024, 2, 1)
        assertDice(VAULT_NO_MEMORY, sinMemoriaEn("commit") { o.c.s.unlock(master.toCharArray()) })
        assertArrayEquals(ByteArray(32), o.clave)
        assertEquals(VaultState.Locked, o.c.s.state.value)
        assertArrayEquals(antes, o.c.file.readBytes())
        o.c.s.unlock(master.toCharArray())
        assertEquals(listOf("1"), o.c.s.notas())
    }

    /** A3: the document of an attachment is read before anything is saved: the vault is as it was, and no file is added. */
    @Test fun sinMemoriaAlLeerElAdjuntoDiceQueSigueComoEstaba() = runTest {
        val c = abierta()
        val antes = c.file.readBytes()
        fun archivos() = c.file.parentFile!!.walkTopDown().map { it.path }.toSet()
        val habia = archivos()
        val e = runCatching { c.s.addAttachment("1", sinSitio, "a.bin") }.exceptionOrNull()
        assertDice(SAVE_NO_MEMORY, e)
        assertEquals("it reaches the screen", SAVE_NO_MEMORY, storeSaveErrorText(e!!, fallback = "No se pudo añadir el adjunto."))
        assertEquals(habia, archivos())
        assertArrayEquals(antes, c.file.readBytes())
        assertTrue(c.s.addAttachment("1", ByteArrayInputStream(ByteArray(3)), "a.bin"))
    }

    /**
     * R88-5: cancelled as the document has just been read: it never comes back, and it is wiped. 8 192 bytes fill the first array of
     * the reading exactly, so the array the stream sees is the one that would be handed over.
     */
    @Test fun elAdjuntoLeidoSeBorraSiSeCancelaAlVolver() = runTest {
        val file = File(tmp.newFolder(), "vault.bin")
        val s = VaultStore(file, Dispatchers.IO, Dispatchers.Unconfined, kdf = { claro }).apply { load(); create(master.toCharArray()); upsert(note("1")) }
        var leido: ByteArray? = null
        lateinit var tarea: Job
        val documento = object : InputStream() {
            override fun read(): Int = (-1).also { tarea.cancel() } // The end: the last thing asked of it.
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                assertEquals(8192, len)
                b.fill(7)
                leido = b
                return len
            }
        }
        tarea = launch(start = CoroutineStart.LAZY) { s.addAttachment("1", documento, "a.bin") }
        tarea.join()
        assertTrue(tarea.isCancelled)
        assertArrayEquals(ByteArray(8192), leido)
        assertTrue((s.state.value as VaultState.Unlocked).entries.single().attachments.isEmpty())
    }

    /** T4: with the vault already open, no memory for the notice of the cost is not «it could not be opened»; it is said the next time. */
    @Test fun sinMemoriaParaElAvisoDelCosteLaBovedaSeAbre() = runTest {
        var coste = claro
        var falla = true
        var dichos = 0
        val c = abierta(
            kdf = { coste },
            kekDerive = { _, _, _, _, _, _, _ -> throw CryptoFailure(KDF_NO_MEMORY_NOW) },
            onCostKept = { if (falla) throw OutOfMemoryError("test") else dichos++ },
        )
        c.s.lock()
        coste = KdfParams(1024, 2, 1)
        c.s.unlock(master.toCharArray())
        assertEquals(listOf("1"), c.s.notas())
        assertEquals(0, dichos)
        falla = false
        repeat(2) {
            c.s.lock()
            c.s.unlock(master.toCharArray())
        }
        assertEquals("said once", 1, dichos)
    }

    /** T5: the check is done, or has its own failure: no memory to delete its folder changes neither. */
    @Test fun sinMemoriaAlBorrarLaCarpetaDeLaComprobacionNoTapaElResultado() = runTest {
        val c = abierta()
        val copia = ByteArrayOutputStream().also { assertTrue(c.s.exportBackup(it)) }.toByteArray()
        suspend fun comprueba(clave: String) =
            checkBackup(ByteArrayInputStream(copia), clave.toCharArray(), File(tmp.root, "comprobar"), Dispatchers.Unconfined, Dispatchers.Unconfined)
        var informe: BackupCheckReport? = null
        val e = sinMemoriaEn("checkBackup", antes = 1) { informe = comprueba(master) }
        assertEquals(null, e)
        assertEquals(1, informe!!.entries.values.sum())
        assertDice(CryptoFailure().message!!, sinMemoriaEn("checkBackup", antes = 1) { comprueba("no-es-la-maestra") })
    }

    /** Reading the head of the copy, before it is known what it is. */
    @Test fun sinMemoriaAlLeerLaCabeceraDeLaCopiaNoCambiaNada() = runTest {
        val c = abierta()
        val antes = c.file.readBytes()
        assertDice(COPY_NO_MEMORY, runCatching { c.s.importReplace(sinSitio, master.toCharArray()) }.exceptionOrNull())
        assertArrayEquals(antes, c.file.readBytes())
        assertEquals(listOf("1"), c.s.notas())
    }

    /** The import is done: no memory to delete its folder does not say otherwise; the folder goes at the next start. */
    @Test fun sinMemoriaAlBorrarLaCarpetaDeLaImportacionQuedaImportada() = runTest {
        val c = abierta()
        val copia = ByteArrayOutputStream().also { assertTrue(c.s.exportBackup(it)) }.toByteArray()
        c.s.upsert(note("2"))
        assertEquals(null, sinMemoriaEn("importStream") { c.s.importReplace(ByteArrayInputStream(copia), master.toCharArray()) })
        assertEquals("the copy's", listOf("1"), c.s.notas())
        fun carpetas() = c.file.parentFile!!.list()!!.filter { it.startsWith("import-") }
        assertEquals("left", 1, carpetas().size)
        VaultStore(c.file, Dispatchers.Unconfined, Dispatchers.Unconfined).load()
        assertEquals("gone at the next start", 0, carpetas().size)
    }

    /** The master checked to delete a locked vault: outside its reading too. */
    @Test fun comprobarLaMaestraParaBorrarSinMemoriaNoCambiaNada() = runTest {
        val c = abierta()
        c.s.lock()
        val antes = c.file.readBytes()
        assertDice(VAULT_NO_MEMORY, sinMemoriaEn("checkMasterToDelete") { c.s.checkMasterToDelete(master.toCharArray()) })
        assertEquals(VaultState.Locked, c.s.state.value)
        assertArrayEquals(antes, c.file.readBytes())
        assertEquals("", c.s.checkMasterToDelete(master.toCharArray()))
    }
}
