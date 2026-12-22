// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import app.seguridad.crypto.CryptoFailure
import app.seguridad.imports.DuplicateChoice
import app.seguridad.imports.ImportFormat
import app.seguridad.imports.ImportRead
import app.seguridad.imports.ImportedItem
import app.seguridad.imports.importedEntry
import app.seguridad.imports.planMerge
import app.seguridad.crypto.KdfParams
import app.seguridad.settings.SettingsStore
import app.seguridad.settings.autoBackupReplacePending
import app.seguridad.settings.autoBackupReplaceTargets
import app.seguridad.settings.autoBackupReplaceTold
import app.seguridad.settings.autoBackupUri
import app.seguridad.settings.currentAutoBackupCopies
import app.seguridad.settings.currentImportCopies
import app.seguridad.settings.oneTarget
import app.seguridad.settings.principal
import app.seguridad.settings.updatePrincipal
import app.seguridad.settings.withAutoBackupResult
import app.seguridad.settings.withImportCopy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.time.ZoneOffset
import java.util.zip.ZipInputStream
import app.seguridad.oraculo.crypto.KdfParams as OKdfParams
import app.seguridad.oraculo.vault.EntryType as OEntryType
import app.seguridad.oraculo.vault.VaultEntry as OVaultEntry
import app.seguridad.oraculo.vault.VaultState as OVaultState
import app.seguridad.oraculo.vault.VaultStore as OVaultStore

private const val DAY_MS = 24 * 60 * 60_000L

/**
 * A folder in memory for the copies ([BackupTarget]): it notes, in [events], each copy it starts by its prefix; a write
 * can wait on [gate] (a slow upload), and the next [failWrites] writes fail.
 */
private class CopiesFolder(private val events: MutableList<String>, private val onCreate: (String) -> Unit = {}) : BackupTarget {
    val files = LinkedHashMap<String, ByteArray>()
    private val ids = HashMap<String, String>()
    private var next = 0
    val created = mutableListOf<String>()
    var gate: CompletableDeferred<Unit>? = null
    var failWrites = 0

    private fun idOf(name: String) = ids.getOrPut(name) { "doc-${next++}" }

    override suspend fun create(name: String): BackupFile {
        created += name
        events += "copia:" + name.substringBefore("2026").substringBefore("2027")
        onCreate(name)
        files[name] = ByteArray(0)
        ids[name] = "doc-${next++}"
        return object : BackupFile {
            var current = name
            override val id: String get() = idOf(current)
            override suspend fun write(writer: suspend (OutputStream) -> Unit) {
                if (failWrites > 0) {
                    failWrites--
                    throw IOException("sin permiso")
                }
                writer(object : OutputStream() {
                    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
                    override fun write(b: ByteArray, off: Int, len: Int) {
                        files[current] = files.getValue(current) + b.copyOfRange(off, off + len)
                    }
                })
                gate?.let { g -> gate = null; g.await() }
            }
            override fun rename(to: String) {
                files[to] = files.remove(current)!!
                ids.remove(current)
                ids[to] = "doc-${next++}"
                current = to
            }
            override fun delete() {
                files.remove(current)
                ids.remove(current)
            }
        }
    }

    override fun list(prefix: String) = files.keys.filter { it.startsWith(prefix) }.map { BackupEntry(idOf(it), it) }

    override fun delete(id: String) {
        val name = ids.entries.firstOrNull { it.value == id }?.key ?: return
        files.remove(name)
        ids.remove(name)
    }

    fun put(name: String): String {
        files[name] = byteArrayOf(1)
        return idOf(name)
    }

    fun idOfName(name: String) = idOf(name)

    /** The complete copy whose name starts with [prefix]. */
    fun copy(prefix: String): ByteArray = files.entries.single { it.key.startsWith(prefix) && !it.key.endsWith(".tmp") }.value
}

/**
 * 3.0, part 1, task 1.7 (I-6): the copy `seguridad-antes-de-3-0-` of the vault as the 2.1.x left it on disk, and its gate:
 * nothing writes the vault file or an attachment (nor deletes one) before that copy is made or «Seguir sin copia» is
 * chosen. The vaults «of the 2.1.x» are written by the oracle (app.seguridad.oraculo, the code of v2.1.2).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CopiaAntesDe30Test {
    @get:Rule val tmp = TemporaryFolder()

    /** No test may hang the shared lock of Gradle. */
    @get:Rule val timeout: org.junit.rules.Timeout = org.junit.rules.Timeout.seconds(60)

    /** 2027-01-15 08:00:00 UTC. */
    private var clock = 1_800_000_000_000L
    private val folder = "content://x/tree/primary%3ACopias"
    private val master = "maestra-de-prueba-30"
    private lateinit var settings: SettingsStore
    private var auto: AutoBackup? = null

    /** The mark of the vault ([app.seguridad.settings.VaultSettings.copiaAntesDe30]), kept here as the settings keep it. */
    private var marked = false

    /** Runs while the mark is set ([VaultStore] `onCoreCopyDone`), after it. */
    private var markHook: () -> Unit = {}

    /** Runs inside an unlock, while it reads the trash's clock rule (inside the store's mutex and its NonCancellable block). */
    private var unlockHook: () -> Unit = {}

    /** Runs before each write of the vault file, with the text; what it throws is a write that fails. */
    private var saveHook: (String) -> Unit = {}

    /** What happened, in order: «copia:<prefix>» for each copy started in the folder, «bóveda» for each write of the file. */
    private val events = mutableListOf<String>()

    private val vaultFile get() = File(tmp.root, "vault.bin")
    private val attDir get() = File(tmp.root, "att")

    /** The attachments' folder as it is: each file name with the SHA-256 of its bytes. */
    private fun attSnapshot(): Map<String, String> = attDir.listFiles().orEmpty().associate { f ->
        f.name to MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }
    }

    /** The vault as the 2.1.x leaves it: written by the oracle, with an attachment and the entry in the trash if asked. */
    private fun oldVault(attachment: Boolean = false, trashed: Boolean = false, extra: Int = 0) = runBlocking {
        val o = OVaultStore(vaultFile, Dispatchers.Unconfined, Dispatchers.Unconfined, now = { clock }, kdf = { OKdfParams(1024, 1, 1) })
        o.load()
        o.create(master.toCharArray())
        o.upsert(OVaultEntry("e1", OEntryType.NOTE, "Nota de prueba", notes = "texto inventado", createdAt = clock, updatedAt = clock))
        repeat(extra) { i -> o.upsert(OVaultEntry("x$i", OEntryType.NOTE, "Otra nota $i", createdAt = clock, updatedAt = clock)) }
        if (attachment) assertTrue(o.addAttachment("e1", "adjunto inventado".byteInputStream(), "adjunto.txt"))
        if (trashed) assertEquals(1, o.moveToTrash(setOf("e1")))
        // The data key, as the fingerprint would release it.
        o.dataKeyCopy()!!.also { o.lock() }
    }

    /** The store of this version, wired as AppContainer wires it, with [target] as the automatic copies' folder (or none). */
    private fun TestScope.open(
        target: CopiesFolder?,
        scope: CoroutineScope = backgroundScope,
        lastCopyAt: Long? = Long.MAX_VALUE,
        a6: List<String>? = null,
    ): VaultStore {
        settings = SettingsStore(File(tmp.root, "settings.json"), Dispatchers.Unconfined)
        runBlocking {
            settings.load()
            settings.updatePrincipal {
                it.oneTarget(
                    autoBackupUri = if (target != null) folder else null, autoBackupCopies = a6.orEmpty(), autoBackupCopiesFolder = a6?.let { folder },
                    autoBackupReplacePending = a6 != null, autoBackupReplaceTargets = a6,
                )
            }
        }
        val s = VaultStore(
            vaultFile, Dispatchers.Unconfined, Dispatchers.Unconfined, now = { clock }, kdf = { KdfParams(1024, 1, 1) },
            // The trash's clock rule sees the vault in use yesterday, so an expired entry goes at this unlock.
            trashClockMark = { unlockHook(); clock - DAY_MS },
            beforeUpgrade = { auto!!.copyBeforeUpgrade() },
            writeFile = { f, t -> events += "bóveda"; saveHook(t); f.writeText(t) },
            coreCopyDone = { marked },
            onCoreCopyDone = { marked = true; markHook() },
            beforeCore = { auto!!.copyBeforeCore() },
        )
        auto = oneTargetBackup(
            s, folder = { settings.settings.value.principal.autoBackupUri }, open = { target }, scope, now = { clock },
            keep = { 5 }, lastCopyAt = { lastCopyAt }, copies = { settings.settings.value.principal.currentAutoBackupCopies },
            replacePending = { settings.settings.value.principal.autoBackupReplacePending },
            replaceTargets = { settings.settings.value.principal.autoBackupReplaceTargets },
            replaceTold = { settings.settings.value.principal.autoBackupReplaceTold },
            onResult = { r -> settings.updatePrincipal { it.withAutoBackupResult(r, s.generation) } },
            zone = ZoneOffset.UTC,
            importCopies = { settings.settings.value.principal.currentImportCopies },
            onImportCopy = { f, id, generation, oldPassword -> settings.updatePrincipal { it.withImportCopy(f, id, generation, s.generation, oldPassword) } },
        )
        runCurrent()
        runBlocking { s.load() }
        return s
    }

    private fun TestScope.settle() {
        advanceTimeBy(AUTO_BACKUP_DEBOUNCE_MS + 1)
        runCurrent()
    }

    /** The entry `vault` of a `seguridad-backup` copy. */
    private fun vaultEntryOf(copy: ByteArray): ByteArray {
        ZipInputStream(copy.inputStream()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.name == BACKUP_VAULT) return z.readBytes()
            }
        }
        throw AssertionError("no vault entry in the copy")
    }

    /** The names of the entries of a copy. */
    private fun entriesOf(copy: ByteArray): List<String> = ZipInputStream(copy.inputStream()).use { z ->
        generateSequence { z.nextEntry }.map { it.name }.toList()
    }

    /** The oracle (v2.1.2) imports [copy] into a new vault, with the master password: its state once open. */
    private fun oracleImports(copy: ByteArray, password: String = master): OVaultState.Unlocked = runBlocking {
        val dir = tmp.newFolder()
        val o = OVaultStore(File(dir, "vault.bin"), Dispatchers.Unconfined, Dispatchers.Unconfined, now = { clock }, kdf = { OKdfParams(1024, 1, 1) })
        o.load()
        o.importReplace(copy.inputStream(), password.toCharArray())
        o.state.value as OVaultState.Unlocked
    }

    private fun refusal(block: suspend () -> Unit): String? = try {
        runBlocking { block() }
        null
    } catch (e: IllegalStateException) {
        e.message
    } catch (e: CryptoFailure) {
        e.message
    }

    private fun note(id: String) = VaultEntry(id, EntryType.NOTE, "Nota $id", notes = "n $id", createdAt = 0, updatedAt = 0)

    @Test fun laCopiaEsElArchivoDelDiscoTalCual() = runTest {
        oldVault(attachment = true)
        val disk = vaultFile.readBytes()
        val t = CopiesFolder(events)
        val s = open(t)
        s.unlock(master.toCharArray())
        runCurrent()
        val copy = t.copy(CORE_COPY_PREFIX)
        assertArrayEquals("the automatic copy holds the file on disk, byte for byte", disk, vaultEntryOf(copy))
        assertTrue("with its attachment: ${entriesOf(copy)}", entriesOf(copy).any { it.startsWith("att/") })
        assertTrue(marked)
    }

    @Test fun laExportacionDelDialogoEsElArchivoDelDiscoTalCual() = runTest {
        oldVault(attachment = true)
        val disk = vaultFile.readBytes()
        val s = open(null)
        s.unlock(master.toCharArray())
        runCurrent()
        assertTrue("no folder: the dialog asks", s.coreCopyPending.value)
        val out = ByteArrayOutputStream()
        assertTrue(s.exportBeforeCore(out))
        assertArrayEquals("«Exportar una copia antes» holds the file on disk, byte for byte", disk, vaultEntryOf(out.toByteArray()))
        assertTrue(entriesOf(out.toByteArray()).any { it.startsWith("att/") })
        assertEquals("nothing written yet", emptyList<String>(), events)
        assertTrue(s.completeCoreCopy(s.lockEpoch))
        assertTrue(marked)
        assertFalse(s.coreCopyPending.value)
        // Once done there is no copy «de antes» to make: refused, nothing written.
        assertFalse(s.exportBeforeCore(ByteArrayOutputStream()))
    }

    @Test fun lasCopiasAutomaticasEsperan() = runTest {
        oldVault()
        // A copy missed (lastCopyAt null) and an A6 request waiting: both would write, and A6 would delete the old copy.
        val t = CopiesFolder(events).apply { failWrites = 1 }
        val old = t.put("seguridad-auto-20261001-100000.sgbak")
        val s = open(t, lastCopyAt = null, a6 = listOf(old))
        s.unlock(master.toCharArray())
        runCurrent()
        // The copy before 3.0 failed: the dialog asks; nothing else is made nor deleted meanwhile, whatever is asked for.
        assertTrue(s.coreCopyPending.value)
        assertTrue(s.coreAutoCopyFailed)
        assertTrue(s.coreCopyBlocking.value)
        auto!!.launchDue(clock)
        auto!!.request(folder)
        settle()
        assertEquals("only the copy before 3.0 was tried: ${t.created}", 1, t.created.size)
        assertTrue("the old copy is still there", "seguridad-auto-20261001-100000.sgbak" in t.files)
        assertFalse(marked)
        // «Seguir sin copia»: from here the copies go, and A6 deletes the old one.
        assertTrue(s.completeCoreCopy(s.lockEpoch))
        assertFalse(s.coreCopyBlocking.value)
        settle()
        assertTrue("an automatic copy after it: ${t.created}", t.created.drop(1).any { it.startsWith(AUTO_BACKUP_PREFIX) })
        assertFalse("A6 ran: ${t.files.keys}", "seguridad-auto-20261001-100000.sgbak" in t.files)
    }

    @Test fun lasCopiasAutomaticasEsperanALaCopiaLenta() = runTest {
        oldVault()
        val t = CopiesFolder(events)
        val old = t.put("seguridad-auto-20261001-100000.sgbak")
        val s = open(t, lastCopyAt = null, a6 = listOf(old))
        val gate = CompletableDeferred<Unit>().also { t.gate = it }
        val unlocking = async { s.unlock(master.toCharArray()) }
        runCurrent()
        try {
            assertTrue(s.coreCopyBlocking.value)
            auto!!.launchDue(clock)
            settle()
            assertEquals("only the copy before 3.0: ${t.created}", 1, t.created.size)
            assertTrue(t.created.single().startsWith(CORE_COPY_PREFIX))
            assertEquals(CORE_COPY_COPYING, refusal { s.upsert(note("x")) })
        } finally {
            gate.complete(Unit)
        }
        runCurrent()
        withTimeout(5_000) { unlocking.await() }
        settle()
        assertTrue(marked)
        assertTrue("an automatic copy after it: ${t.created}", t.created.drop(1).any { it.startsWith(AUTO_BACKUP_PREFIX) })
        assertFalse("A6 ran: ${t.files.keys}", "seguridad-auto-20261001-100000.sgbak" in t.files)
        assertTrue("the copy before 3.0 stays", t.files.keys.any { it.startsWith(CORE_COPY_PREFIX) })
    }

    @Test fun lasDosCopiasEnOrden() = runTest {
        // A vault of 1.4.3 (v3): it waits for the copy before 3.0 and for the upgrade to v4. Both are made, that of 3.0
        // first, each with its prefix, both listed with the import copies (so A6 deletes them).
        vaultFile.writeBytes(javaClass.getResourceAsStream("/seguridad/vault-1.4.3.json")!!.use { it.readBytes() })
        val disk = vaultFile.readBytes()
        val t = CopiesFolder(events)
        val s = open(t)
        s.unlock("maestra-de-prueba-143".toCharArray())
        runCurrent()
        val copies = events.filter { it.startsWith("copia:") }
        assertEquals(listOf("copia:$CORE_COPY_PREFIX", "copia:$UPGRADE_COPY_PREFIX"), copies)
        assertEquals("the vault file is written after both: $events", "bóveda", events.last())
        assertEquals(events.indexOf("bóveda"), events.size - 1)
        assertArrayEquals(disk, vaultEntryOf(t.copy(CORE_COPY_PREFIX)))
        assertEquals(4, VaultCrypto.decodeFile(vaultFile.readText()).version)
        val listed = settings.settings.value.principal.currentImportCopies
        assertTrue(t.idOfName(t.files.keys.single { it.startsWith(CORE_COPY_PREFIX) }) in listed)
        assertTrue(t.idOfName(t.files.keys.single { it.startsWith(UPGRADE_COPY_PREFIX) }) in listed)
        assertTrue(marked)
    }

    @Test fun antesQueLaDeLa20() = runTest {
        // Without a folder: the dialog of 3.0 asks first; the one of the upgrade to v4 only after its choice.
        vaultFile.writeBytes(javaClass.getResourceAsStream("/seguridad/vault-1.4.3.json")!!.use { it.readBytes() })
        val s = open(null)
        s.unlock("maestra-de-prueba-143".toCharArray())
        runCurrent()
        assertTrue(s.coreCopyPending.value)
        assertFalse("the upgrade waits its turn", s.pendingUpgrade.value)
        assertEquals(CORE_COPY_PENDING, refusal { s.upsert(note("x")) })
        assertTrue(s.completeCoreCopy(s.lockEpoch))
        runCurrent()
        assertFalse(s.coreCopyPending.value)
        assertTrue("then the upgrade's choice", s.pendingUpgrade.value)
        assertEquals("nothing written yet: $events", emptyList<String>(), events)
        assertTrue(s.completeUpgrade(s.lockEpoch))
        assertEquals(4, VaultCrypto.decodeFile(vaultFile.readText()).version)
    }

    @Test fun elOraculoAbreLaCopia() = runTest {
        oldVault(attachment = true)
        val t = CopiesFolder(events)
        val s = open(t)
        s.unlock(master.toCharArray())
        runCurrent()
        val opened = oracleImports(t.copy(CORE_COPY_PREFIX))
        assertEquals(listOf("Nota de prueba"), opened.entries.map { it.title })
        assertEquals("adjunto.txt", opened.entries.single().attachments.single().name)
    }

    @Test fun laCopiaLlevaLosAdjuntosDeLaPapeleraCaducada() = runTest {
        oldVault(attachment = true, trashed = true)
        val before = attSnapshot()
        assertEquals(1, before.size)
        clock += 31 * DAY_MS
        val t = CopiesFolder(events) { assertEquals("the attachment is still there when the copy starts", before, attSnapshot()) }
        val s = open(t)
        s.unlock(master.toCharArray())
        runCurrent()
        val copy = t.copy(CORE_COPY_PREFIX)
        assertEquals("the copy holds the attachment of the expired entry: ${entriesOf(copy)}", 1, entriesOf(copy).count { it.startsWith("att/") })
        val opened = oracleImports(copy)
        assertEquals("the oracle imports it whole, the trash too", listOf("Nota de prueba"), opened.trash.map { it.title })
        // This unlock emptied the trash, after the copy: the entry and its file are gone from the vault now.
        assertTrue((s.state.value as VaultState.Unlocked).trash.isEmpty())
        assertTrue("its file went after the copy", attSnapshot().isEmpty())
    }

    @Test fun nadaSeEscribeAntesDeLaCopiaConLaMaestra() = runTest {
        oldVault(attachment = true, trashed = true)
        clock += 31 * DAY_MS
        val before = attSnapshot()
        val t = CopiesFolder(events) {
            assertEquals("no write before the copy: $events", listOf("copia:$CORE_COPY_PREFIX"), events)
            assertEquals("no attachment written or deleted before the copy", before, attSnapshot())
        }
        val s = open(t)
        s.unlock(master.toCharArray())
        runCurrent()
        assertEquals(listOf("copia:$CORE_COPY_PREFIX", "bóveda"), events)
        assertTrue(attSnapshot().isEmpty())
    }

    @Test fun nadaSeEscribeAntesDeLaCopiaConLaHuella() = runTest {
        val key = oldVault(attachment = true)
        clock += DAY_MS // Within the 7 days of the master password: the fingerprint is allowed.
        val before = attSnapshot()
        val t = CopiesFolder(events) {
            assertEquals("no write before the copy: $events", listOf("copia:$CORE_COPY_PREFIX"), events)
            assertEquals(before, attSnapshot())
        }
        val s = open(t)
        s.unlockWithKey(key)
        runCurrent()
        assertTrue(s.state.value is VaultState.Unlocked)
        assertEquals(listOf("copia:$CORE_COPY_PREFIX", "bóveda"), events)
        assertTrue(marked)
    }

    @Test fun nadaSeEscribeAntesDeLaCopiaConLaHuellaSinCarpeta() = runTest {
        val key = oldVault()
        clock += DAY_MS
        val s = open(null)
        s.unlockWithKey(key)
        runCurrent()
        assertTrue(s.state.value is VaultState.Unlocked)
        assertTrue(s.coreCopyPending.value)
        assertEquals(emptyList<String>(), events)
        assertTrue(s.completeCoreCopy(s.lockEpoch))
        assertEquals(listOf("bóveda"), events)
    }

    @Test fun nadaSeEscribeAntesDeLaCopiaEnLaSubidaAV4() = runTest {
        vaultFile.writeBytes(javaClass.getResourceAsStream("/seguridad/vault-1.4.3.json")!!.use { it.readBytes() })
        val t = CopiesFolder(events) { name ->
            if (name.startsWith(CORE_COPY_PREFIX)) assertEquals("nothing before the copy of 3.0: $events", listOf("copia:$CORE_COPY_PREFIX"), events)
        }
        val s = open(t)
        s.unlock("maestra-de-prueba-143".toCharArray())
        runCurrent()
        assertEquals("copia:$CORE_COPY_PREFIX", events.first())
        assertTrue(events.indexOf("bóveda") > events.indexOf("copia:$UPGRADE_COPY_PREFIX"))
    }

    @Test fun nadaSeEscribeAntesDeLaCopiaConUnAdjuntoUnBorradoOLaContabilidad() = runTest {
        oldVault(attachment = true)
        val before = attSnapshot()
        val s = open(null)
        s.unlock(master.toCharArray())
        runCurrent()
        assertTrue(s.coreCopyPending.value)
        val entry = (s.state.value as VaultState.Unlocked).entries.single()
        val epoch = s.lockEpoch
        // An attachment, a deletion and the bookkeeping saves: refused, or skipped, with nothing written.
        assertEquals(CORE_COPY_PENDING, refusal { s.addAttachment("e1", "otro adjunto".byteInputStream(), "otro.txt") })
        assertEquals(CORE_COPY_PENDING, refusal { s.removeAttachment("e1", entry.attachments.single().id, epoch) })
        assertEquals(CORE_COPY_PENDING, refusal { s.emptyTrash(epoch) })
        assertEquals(CORE_COPY_PENDING, refusal { s.moveToTrash(setOf("e1")) })
        assertEquals(CORE_COPY_PENDING, refusal { s.changeMaster("otra-maestra-de-prueba".toCharArray()) })
        assertEquals(CORE_COPY_PENDING, refusal { s.importReplace(ByteArray(0).inputStream(), master.toCharArray()) })
        assertFalse("«Recientes» is skipped", s.markUsed("e1"))
        assertNull(s.recordBackupChecked("00112233445566778899aabbccddeeff"))
        assertEquals(emptyList<String>(), events)
        assertEquals(before, attSnapshot())
        assertEquals(CORE_COPY_PENDING, storeSaveErrorText(IllegalStateException(CORE_COPY_PENDING)))
        assertEquals(CORE_COPY_COPYING, storeSaveErrorText(IllegalStateException(CORE_COPY_COPYING)))
        // After «Seguir sin copia», saves go again.
        assertTrue(s.completeCoreCopy(epoch))
        assertTrue(s.upsert(note("n1")))
    }

    @Test fun unaBovedaQueNoCabePideElDialogo() = runTest {
        // More attachments than a copy holds (row 104: a vault of 1.4.3 may have them). Written as the 2.1.x writes it.
        val (file, key) = VaultCrypto.create(master.toCharArray(), clock, KdfParams(1024, 1, 1))
        val refs = (0 until BACKUP_MAX_ENTRIES - 1).map { i ->
            AttachmentRef("%032x".format(i), "a$i.txt", 1, "0".repeat(64), java.util.Base64.getEncoder().encodeToString(ByteArray(32)))
        }
        val data = VaultData(entries = listOf(VaultEntry("e1", EntryType.NOTE, "Nota", createdAt = clock, updatedAt = clock, attachments = refs)))
        vaultFile.writeText(VaultCrypto.encodeFile(VaultCrypto.write(file, key, data)))
        key.fill(0)
        val t = CopiesFolder(events)
        val s = open(t)
        s.unlock(master.toCharArray())
        runCurrent()
        assertTrue("the copy failed: the dialog asks", s.coreCopyPending.value)
        assertTrue(s.coreAutoCopyFailed)
        assertFalse(marked)
        try {
            s.exportBeforeCore(ByteArrayOutputStream())
            fail("«Exportar una copia antes» fails too")
        } catch (e: CryptoFailure) {
            assertEquals(BACKUP_DOES_NOT_FIT_V3, e.message)
        }
        assertEquals("nothing written: $events", listOf("copia:$CORE_COPY_PREFIX"), events)
        // «Seguir sin copia» remains.
        assertTrue(s.completeCoreCopy(s.lockEpoch))
        assertTrue(marked)
    }

    @Test fun importadaEnHuecoVacioNoPide() = runTest {
        oldVault()
        val t = CopiesFolder(events)
        val s1 = open(t)
        s1.unlock(master.toCharArray())
        runCurrent()
        val copy = t.copy(CORE_COPY_PREFIX)
        // «Importar como bóveda nueva» in an empty slot: no file of before to keep; it is born with the mark.
        vaultFile.delete()
        attDir.deleteRecursively()
        marked = false
        events.clear()
        val s = open(t)
        assertTrue(s.state.value is VaultState.NoVault)
        s.importReplace(copy.inputStream(), master.toCharArray(), newTag = true)
        assertTrue(marked)
        s.lock()
        s.unlock(master.toCharArray())
        runCurrent()
        assertFalse(s.coreCopyPending.value)
        assertFalse(s.coreCopyBlocking.value)
        assertTrue("no copy before 3.0: ${t.created}", t.created.drop(1).none { it.startsWith(CORE_COPY_PREFIX) })
    }

    @Test fun sinCarpetaPreguntaYSeguirSinCopiaPoneLaMarca() = runTest {
        oldVault()
        val s = open(null)
        s.unlock(master.toCharArray())
        runCurrent()
        assertTrue(s.coreCopyPending.value)
        assertFalse(s.coreAutoCopyFailed)
        assertFalse(marked)
        assertEquals(emptyList<String>(), events)
        assertTrue(s.completeCoreCopy(s.lockEpoch))
        assertTrue(marked)
        assertEquals("the bookkeeping save of the unlock, now: $events", listOf("bóveda"), events)
        assertTrue(s.upsert(note("n1")))
    }

    @Test fun unBloqueoDejaLaEleccionParaLaProximaVez() = runTest {
        oldVault()
        val s = open(null)
        s.unlock(master.toCharArray())
        runCurrent()
        val shown = s.lockEpoch
        s.lock()
        assertFalse(s.coreCopyPending.value)
        assertFalse(s.coreCopyBlocking.value)
        assertFalse("a choice made before a lock is not saved after it", s.completeCoreCopy(shown))
        assertFalse(marked)
        assertEquals(emptyList<String>(), events)
        s.unlock(master.toCharArray())
        runCurrent()
        assertTrue("asked again", s.coreCopyPending.value)
    }

    @Test fun unaBovedaNuevaNoPide() = runTest {
        val t = CopiesFolder(events)
        val s = open(t)
        assertTrue(s.state.value is VaultState.NoVault)
        s.create(master.toCharArray())
        assertTrue("a new vault is born with the mark", marked)
        s.lock()
        s.unlock(master.toCharArray())
        runCurrent()
        assertFalse(s.coreCopyPending.value)
        assertTrue("no copy before 3.0: ${t.created}", t.created.none { it.startsWith(CORE_COPY_PREFIX) })
    }

    @Test fun soloUnaVezPorBoveda() = runTest {
        oldVault()
        val t = CopiesFolder(events)
        val s = open(t)
        s.unlock(master.toCharArray())
        runCurrent()
        assertTrue(marked)
        s.lock()
        clock += 60_000
        s.unlock(master.toCharArray())
        runCurrent()
        val key = s.dataKeyCopy()!!
        s.lock()
        s.unlockWithKey(key)
        runCurrent()
        assertEquals("one copy before 3.0 in all: ${t.created}", 1, t.created.count { it.startsWith(CORE_COPY_PREFIX) })
    }

    @Test fun a6BorraLaCopia() = runTest {
        oldVault()
        val t = CopiesFolder(events)
        val s = open(t)
        s.unlock(master.toCharArray())
        runCurrent()
        val listed = settings.settings.value.principal.currentImportCopies
        val id = t.idOfName(t.files.keys.single { it.startsWith(CORE_COPY_PREFIX) })
        assertEquals("listed with the import copies", listOf(id), listed)
        // After a change of master password, A6's list holds the import copies (AppContainer): the copy before 3.0 goes.
        clock += 60_000
        val r = auto!!.replaceOldCopies(listed)
        assertNull(r.error)
        assertTrue(t.files.keys.none { it.startsWith(CORE_COPY_PREFIX) })
        assertTrue(settings.settings.value.principal.currentImportCopies.isEmpty())
    }

    @Test fun unaCopiaCortadaSeBorraYUnaCompletaSoloSeCuenta() = runTest {
        oldVault()
        val t = CopiesFolder(events)
        t.put("${CORE_COPY_PREFIX}20200101-000000.sgbak.tmp")
        t.put("${CORE_COPY_PREFIX}20200101-000000.sgbak") // Complete and not listed: counted, never deleted.
        marked = true
        val s = open(t)
        s.unlock(master.toCharArray())
        runCurrent()
        assertTrue(s.upsert(note("1")))
        settle()
        assertFalse("${CORE_COPY_PREFIX}20200101-000000.sgbak.tmp" in t.files.keys)
        assertTrue("${CORE_COPY_PREFIX}20200101-000000.sgbak" in t.files.keys)
    }

    @Test fun laCopiaTieneSuNombre() {
        assertEquals("seguridad-antes-de-3-0-", CORE_COPY_PREFIX)
        assertNotNull(CORE_COPY_PENDING)
    }

    /**
     * Las dos pasadas de las copias automáticas esperan a esta copia justo antes de esperar a la de la 2.0 (que sigue
     * justo antes del cerrojo, RC-3), y la copia de antes de la 3.0 nunca se espera a sí misma.
     */
    @Test fun lasDosPasadasEsperanALaCopiaAntesQueALaDeLa20() {
        val path = generateSequence(File(".").absoluteFile) { it.parentFile }
            .map { File(it, "app/src/main/java/app/seguridad/vault/AutoBackup.kt") }.first { it.isFile }
        val code = path.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("//") && !it.startsWith("*") && !it.startsWith("/*") }
        val waits = code.indices.filter { code[it] == "store.coreCopyBlocking.first { !it }" }
        assertEquals("two waits: $waits", 2, waits.size)
        for (w in waits) assertEquals(code[w + 1], "store.upgradeCopying.first { !it }", code[w + 1])
        val core = code.single { it.startsWith("suspend fun copyBeforeCore()") }
        assertFalse(core, "coreCopyBlocking" in core)
    }

    // ---- Ronda de arreglos de la 1.7 (revisión y dictamen del director, RP-1 a RP-11) ----

    private val v143 = "maestra-de-prueba-143"

    private fun oldV3() = vaultFile.writeBytes(javaClass.getResourceAsStream("/seguridad/vault-1.4.3.json")!!.use { it.readBytes() })

    /** What a file to import brings: one note, invented. */
    private fun importRead() = ImportRead(ImportFormat.AEGIS, listOf(ImportedItem(0, importedEntry(EntryType.NOTE, "Importada", notes = "inventada"), emptyList())), emptyList(), 0)

    /**
     * I-1 (RP-1): «Exportar una copia» of Ajustes while the automatic copy before 3.0 runs (the dialog not up yet) pairs the
     * file on disk with the attachments on disk: the copy brings the attachment of the expired entry of the trash, and the
     * oracle (v2.1.2) imports it whole.
     */
    @Test fun laExportacionDeAjustesDuranteLaCopiaSeRestaura() = runTest {
        oldVault(attachment = true, trashed = true)
        clock += 31 * DAY_MS
        val t = CopiesFolder(events)
        val s = open(t)
        val gate = CompletableDeferred<Unit>().also { t.gate = it }
        val unlocking = async { s.unlock(master.toCharArray()) }
        runCurrent()
        val out = ByteArrayOutputStream()
        try {
            assertTrue(s.coreCopyBlocking.value)
            assertFalse("no dialog yet", s.coreCopyPending.value)
            assertEquals(CORE_COPY_COPYING, s.coreCopyRefusal())
            assertTrue(s.exportBackup(out))
        } finally {
            gate.complete(Unit)
        }
        runCurrent()
        withTimeout(5_000) { unlocking.await() }
        assertNull(s.coreCopyRefusal())
        val copy = out.toByteArray()
        assertEquals("the attachment of the trash: ${entriesOf(copy)}", 1, entriesOf(copy).count { it.startsWith("att/") })
        val opened = oracleImports(copy)
        assertEquals(listOf("Nota de prueba"), opened.trash.map { it.title })
        assertEquals("adjunto.txt", opened.trash.single().attachments.single().name)
    }

    /** I-1 (RP-1) with a vault of version 3, where the gate of 3.0 and the upgrade to v4 wait together. */
    @Test fun laExportacionDeAjustesDuranteLaCopiaSeRestauraConUnaV3() = runTest {
        oldV3()
        val t = CopiesFolder(events)
        val s = open(t)
        val gate = CompletableDeferred<Unit>().also { t.gate = it }
        val unlocking = async { s.unlock(v143.toCharArray()) }
        runCurrent()
        val out = ByteArrayOutputStream()
        try {
            assertTrue(s.coreCopyBlocking.value)
            assertTrue(s.exportBackup(out))
        } finally {
            gate.complete(Unit)
        }
        runCurrent()
        withTimeout(5_000) { unlocking.await() }
        val shown = (s.state.value as VaultState.Unlocked).entries.map { it.title }.sorted()
        assertEquals(shown, oracleImports(out.toByteArray(), v143).entries.map { it.title }.sorted())
    }

    /**
     * I-1 (RP-1), the way of «Importar de otra app»: the copy before importing made while the copy before 3.0 waits (here,
     * the dialog asks) opens with the oracle with the trash's attachment, and the import saves nothing.
     */
    @Test fun laCopiaDeAntesDeImportarDuranteLaEsperaSeRestauraYNoSeImporta() = runTest {
        oldVault(attachment = true, trashed = true)
        clock += 31 * DAY_MS
        val t = CopiesFolder(events).apply { failWrites = 1 }
        val s = open(t)
        s.unlock(master.toCharArray())
        runCurrent()
        assertTrue("the copy before 3.0 failed: the dialog asks", s.coreCopyPending.value)
        assertEquals(CORE_COPY_PENDING, s.coreCopyRefusal())
        assertTrue(auto!!.copyBeforeImport() is CopyResult.Saved)
        val copy = t.copy(IMPORT_COPY_PREFIX)
        assertEquals(1, entriesOf(copy).count { it.startsWith("att/") })
        assertEquals(listOf("Nota de prueba"), oracleImports(copy).trash.map { it.title })
        val plan = planMerge(importRead(), (s.state.value as VaultState.Unlocked).entries, s.revision.value)
        assertEquals(CORE_COPY_PENDING, refusal { s.applyImport(plan, DuplicateChoice.KEEP_BOTH, emptyMap()) })
        assertTrue("nothing saved: $events", "bóveda" !in events)
    }

    /** The same with a vault of version 3. */
    @Test fun laCopiaDeAntesDeImportarDuranteLaEsperaSeRestauraConUnaV3() = runTest {
        oldV3()
        val t = CopiesFolder(events).apply { failWrites = 1 }
        val s = open(t)
        s.unlock(v143.toCharArray())
        runCurrent()
        assertTrue(s.coreCopyPending.value)
        assertTrue(auto!!.copyBeforeImport() is CopyResult.Saved)
        val shown = (s.state.value as VaultState.Unlocked).entries.map { it.title }.sorted()
        assertEquals(shown, oracleImports(t.copy(IMPORT_COPY_PREFIX), v143).entries.map { it.title }.sorted())
        val plan = planMerge(importRead(), (s.state.value as VaultState.Unlocked).entries, s.revision.value)
        assertEquals(CORE_COPY_PENDING, refusal { s.applyImport(plan, DuplicateChoice.KEEP_BOTH, emptyMap()) })
        assertTrue("nothing saved: $events", "bóveda" !in events)
    }

    /**
     * RP-2 (m-6): «Confirmar» of «Importar de otra app» asks the vault before its copy (no import copy without an import).
     * The save dialog's way (n-1) asks inside its copy, before writing, and deletes the empty document the dialog made
     * when the gate refuses: never a document named as a copy that is not one.
     */
    @Test fun importarPreguntaALaPuertaAntesDeSuCopia() {
        val src = generateSequence(File(".").absoluteFile) { it.parentFile }
            .map { File(it, "app/src/main/java/app/seguridad/ui/screens/ImportScreen.kt") }.first { it.isFile }.readText()
        val confirm = src.substringAfter("fun confirm() {").substringBefore("fun copyTo(")
        assertTrue(confirm, confirm.indexOf("store.coreCopyRefusal()") in 0 until confirm.indexOf("copyBeforeImport()"))
        val copyTo = src.substringAfter("fun copyTo(uri: Uri) {").substringBefore("fun copyPlaceCancelled(")
        assertFalse("asked inside the copy, not before it", "refusal =" in copyTo)
        val gated = src.substringAfter("private suspend fun copyToDocumentUnlessShut(uri: Uri): CopyResult {").substringBefore("\n    }\n")
        assertTrue(copyTo, "copy = { copyToDocumentUnlessShut(uri) }" in copyTo)
        val asked = gated.indexOf("store.coreCopyRefusal()")
        assertTrue(gated, asked >= 0)
        assertTrue(gated, gated.indexOf("discardDocumentNow(appContext, uri)") in asked until gated.indexOf("copyToDocument(uri)"))
    }

    /** m-1: «Comprobar una copia» finds the copy before 3.0 of a v4 sound, the attachment of the expired trash included. */
    @Test fun comprobarUnaCopiaDaPorBuenaLaCopia() = runTest {
        oldVault(attachment = true, trashed = true)
        clock += 31 * DAY_MS
        val t = CopiesFolder(events)
        val s = open(t)
        s.unlock(master.toCharArray())
        runCurrent()
        val report = checkBackup(ByteArrayInputStream(t.copy(CORE_COPY_PREFIX)), master.toCharArray(), tmp.newFolder(), Dispatchers.Unconfined, Dispatchers.Unconfined)
        assertEquals(emptyList<String>(), report.problems)
        assertEquals(1, report.attachmentsOk)
    }

    /** m-1: and that of a vault of version 3, which the oracle imports too. */
    @Test fun comprobarUnaCopiaYElOraculoConUnaV3() = runTest {
        oldV3()
        val t = CopiesFolder(events)
        val s = open(t)
        s.unlock(v143.toCharArray())
        runCurrent()
        val copy = t.copy(CORE_COPY_PREFIX)
        val report = checkBackup(ByteArrayInputStream(copy), v143.toCharArray(), tmp.newFolder(), Dispatchers.Unconfined, Dispatchers.Unconfined)
        assertEquals(emptyList<String>(), report.problems)
        assertTrue(oracleImports(copy, v143).entries.isNotEmpty())
    }

    /**
     * m-2 (R-1.7-b): a caller cancelled inside the unlock (its screen left) still gets the copy before 3.0, and the gate
     * does not stay shut.
     */
    @Test fun unLlamanteCanceladoNoDejaLaPuertaCerrada() = runTest {
        oldVault()
        val t = CopiesFolder(events)
        val s = open(t)
        lateinit var unlocking: Job
        unlockHook = { unlocking.cancel() }
        unlocking = launch { s.unlock(master.toCharArray()) }
        runCurrent()
        assertTrue(unlocking.isCancelled)
        assertTrue(s.state.value is VaultState.Unlocked)
        assertTrue("the copy was made: ${t.created}", t.created.any { it.startsWith(CORE_COPY_PREFIX) })
        assertTrue(marked)
        assertFalse(s.coreCopyBlocking.value)
        assertTrue(s.upsert(note("n1")))
    }

    /** m-2 (R-1.7-b), with no folder: the cancelled caller still leaves the choice. */
    @Test fun unLlamanteCanceladoSinCarpetaDejaLaEleccion() = runTest {
        oldVault()
        val s = open(null)
        lateinit var unlocking: Job
        unlockHook = { unlocking.cancel() }
        unlocking = launch { s.unlock(master.toCharArray()) }
        runCurrent()
        assertTrue(unlocking.isCancelled)
        assertTrue("asked", s.coreCopyPending.value)
        assertEquals(CORE_COPY_PENDING, refusal { s.upsert(note("x")) })
    }

    /**
     * m-2 (D-1): a folder that does not answer in [UPGRADE_COPY_WAIT_MS]: the user is asked, saying the copy has not
     * ended; the copy made late is listed with the import copies, does not set the mark, and is not told.
     */
    @Test fun unaCarpetaQueNoContestaDejaLaEleccion() = runTest {
        oldVault()
        val t = CopiesFolder(events)
        val s = open(t)
        val gate = CompletableDeferred<Unit>().also { t.gate = it }
        try {
            val unlocking = async { s.unlock(master.toCharArray()) }
            runCurrent()
            advanceTimeBy(UPGRADE_COPY_WAIT_MS - 1)
            runCurrent()
            assertFalse("still waiting just before the time", s.coreCopyPending.value)
            advanceTimeBy(2)
            runCurrent()
            assertTrue(s.coreCopyPending.value)
            assertTrue(s.coreAutoCopyNotDone)
            assertTrue(s.coreCopyBlocking.value)
            assertEquals(CORE_COPY_PENDING, refusal { s.upsert(note("x")) })
            withTimeout(5_000) { unlocking.await() }
        } finally {
            gate.complete(Unit)
        }
        runCurrent()
        val late = t.files.keys.single { it.startsWith(CORE_COPY_PREFIX) }
        assertFalse(late, late.endsWith(".tmp"))
        assertTrue("listed with the import copies", t.idOfName(late) in settings.settings.value.principal.currentImportCopies)
        assertFalse("a late copy does not set the mark", marked)
        assertTrue("the choice stays", s.coreCopyPending.value)
        assertNull("a late copy is not told", s.coreCopyNotice.value)
        assertTrue(s.completeCoreCopy(s.lockEpoch))
        assertTrue(marked)
        assertNull(s.coreCopyNotice.value)
    }

    /**
     * m-2, the guard of AutoBackup.attempt (as RC-2 of the 2.0): a pass that got past the wait with the vault locked and
     * queued on the lock behind a slow copy gets it after a new opening started the copy before 3.0: it is deferred, and
     * the next copy made is the one before 3.0.
     */
    @Test fun unaPasadaQueEsperoAlCerrojoSeAplaza() = runTest {
        oldVault()
        val t = CopiesFolder(events)
        val old = t.put("seguridad-auto-20261001-100000.sgbak")
        val s = open(t, lastCopyAt = null, a6 = listOf(old))
        val gate = CompletableDeferred<Unit>().also { t.gate = it }
        val first = async { s.unlock(master.toCharArray()) }
        runCurrent()
        val held = t.created.size
        assertEquals(1, held)
        var second: kotlinx.coroutines.Deferred<Unit>? = null
        try {
            s.lock()
            assertFalse(s.coreCopyBlocking.value)
            auto!!.launchDue(clock)
            runCurrent()
            second = async { s.unlock(master.toCharArray()) }
            runCurrent()
            assertTrue(s.coreCopyBlocking.value)
            assertEquals("nothing else while the copy is held: ${t.created}", held, t.created.size)
        } finally {
            gate.complete(Unit)
        }
        runCurrent()
        withTimeout(5_000) { first.await() }
        withTimeout(5_000) { second!!.await() }
        assertTrue("the next one is the copy before 3.0: ${t.created}", t.created[held].startsWith(CORE_COPY_PREFIX))
    }

    /**
     * m-3 (RP-8): a lock while the mark is being set, after the choice, leaves the choice made and the mark set, and
     * nothing is saved after the lock (the bookkeeping held back waits for the next opening).
     */
    @Test fun unBloqueoAlPonerLaMarcaNoGuardaDespues() = runTest {
        oldVault()
        val s = open(null)
        s.unlock(master.toCharArray())
        runCurrent()
        assertTrue(s.coreCopyPending.value)
        markHook = { s.lock() }
        val done = s.completeCoreCopy(s.lockEpoch)
        assertTrue("the choice was made before the lock", done)
        assertTrue(marked)
        assertTrue(s.state.value is VaultState.Locked)
        assertEquals("nothing saved after the lock: $events", emptyList<String>(), events)
        markHook = {}
        s.unlock(master.toCharArray())
        runCurrent()
        assertFalse("not asked again", s.coreCopyPending.value)
    }

    /** RP-9: the automatic copy is told once, with its name. */
    @Test fun elAvisoDeLaCopiaAutomaticaSaleUnaVez() = runTest {
        oldVault()
        val t = CopiesFolder(events)
        val s = open(t)
        s.unlock(master.toCharArray())
        runCurrent()
        val name = t.files.keys.single { it.startsWith(CORE_COPY_PREFIX) }
        assertEquals(CoreCopyNotice.Automatic(name), s.coreCopyNotice.value)
        s.coreCopyNoticeShown()
        assertNull(s.coreCopyNotice.value)
        s.lock()
        s.unlock(master.toCharArray())
        runCurrent()
        assertNull("once", s.coreCopyNotice.value)
    }

    /** RP-9: «Exportar una copia antes» that worked is told once too. */
    @Test fun elAvisoDeLaExportacionSaleUnaVez() = runTest {
        oldVault()
        val s = open(null)
        s.unlock(master.toCharArray())
        runCurrent()
        assertNull(s.coreCopyNotice.value)
        assertTrue(s.exportBeforeCore(ByteArrayOutputStream()))
        assertTrue(s.completeCoreCopy(s.lockEpoch, exported = true))
        assertEquals(CoreCopyNotice.Manual, s.coreCopyNotice.value)
        s.coreCopyNoticeShown()
        assertNull(s.coreCopyNotice.value)
    }

    /** RP-9: nothing told with «Seguir sin copia», nor after an export that failed (then «Seguir sin copia»). */
    @Test fun sinAvisoConSeguirSinCopia() = runTest {
        oldVault()
        val s = open(null)
        s.unlock(master.toCharArray())
        runCurrent()
        // n-2: an export that fails (a document that cannot be written) tells nothing, and neither does the choice after it.
        val broken = object : OutputStream() {
            override fun write(b: Int) = throw IOException("sin sitio")
            override fun write(b: ByteArray, off: Int, len: Int) = throw IOException("sin sitio")
        }
        try {
            s.exportBeforeCore(broken)
            fail("the export should fail")
        } catch (e: Exception) {
            assertNull(s.coreCopyNotice.value)
        }
        assertTrue(s.coreCopyPending.value)
        assertTrue(s.completeCoreCopy(s.lockEpoch))
        assertNull(s.coreCopyNotice.value)
        // A choice made before a lock tells nothing either.
        s.lock()
        marked = false
        s.unlock(master.toCharArray())
        runCurrent()
        val shown = s.lockEpoch
        s.lock()
        assertFalse(s.completeCoreCopy(shown, exported = true))
        assertNull(s.coreCopyNotice.value)
    }

    /** RP-9, as the 2.0 does with its own: a lock before it is shown keeps it for the next opening; deleting the vault drops it. */
    @Test fun unBloqueoAntesDeVerloLoDejaParaLaProximaApertura() = runTest {
        oldVault()
        val t = CopiesFolder(events)
        val s = open(t)
        s.unlock(master.toCharArray())
        runCurrent()
        val notice = s.coreCopyNotice.value
        assertNotNull(notice)
        s.lock()
        assertEquals(notice, s.coreCopyNotice.value)
        s.unlock(master.toCharArray())
        runCurrent()
        assertEquals(notice, s.coreCopyNotice.value)
        assertTrue(s.destroy())
        assertNull("nothing to tell of a vault that is gone", s.coreCopyNotice.value)
    }

    // ---- code-review de la parte 1 (CR-1 y CR-2) ----

    /** CR-1: after the copy, out of memory writing what the opening held back: as a full disk, open, and the next save writes. */
    private fun TestScope.abiertaSinMemoria(s: VaultStore, disk: ByteArray) {
        runCurrent()
        assertTrue(marked)
        assertTrue("${s.state.value}", s.state.value is VaultState.Unlocked)
        assertFalse(s.coreCopyBlocking.value)
        assertEquals("the write was tried", listOf("bóveda"), events.filter { it == "bóveda" })
        assertArrayEquals("the file of before", disk, vaultFile.readBytes())
        saveHook = {}
        runBlocking { s.upsert(note("n1")) }
        s.lock()
        runBlocking { s.unlock(master.toCharArray()) }
        assertTrue((s.state.value as VaultState.Unlocked).entries.any { it.id == "n1" })
    }

    @Test fun sinMemoriaTrasLaCopiaAutomaticaSigueAbierta() = runTest {
        oldVault()
        val disk = vaultFile.readBytes()
        val s = open(CopiesFolder(events))
        saveHook = { throw OutOfMemoryError("test") }
        s.unlock(master.toCharArray())
        assertTrue("the copy is told", s.coreCopyNotice.value is CoreCopyNotice.Automatic)
        abiertaSinMemoria(s, disk)
    }

    @Test fun sinMemoriaTrasElDialogoSigueAbierta() = runTest {
        oldVault()
        val disk = vaultFile.readBytes()
        val s = open(null)
        s.unlock(master.toCharArray())
        runCurrent()
        assertTrue(s.coreCopyPending.value)
        saveHook = { throw OutOfMemoryError("test") }
        assertTrue(s.completeCoreCopy(s.lockEpoch))
        abiertaSinMemoria(s, disk)
    }

    /** CR-1, the upgrade to v4: out of memory is a failed save: the file of before stays, the user is asked, and it can be tried again. */
    @Test fun sinMemoriaEnElPasoAV4DejaLaEleccion() = runTest {
        oldV3()
        val disk = vaultFile.readBytes()
        val s = open(CopiesFolder(events))
        saveHook = { throw OutOfMemoryError("test") }
        s.unlock(v143.toCharArray())
        runCurrent()
        assertTrue(s.state.value is VaultState.Unlocked)
        assertTrue(s.pendingUpgrade.value)
        assertFalse(s.upgradeCopying.value)
        assertNull(s.upgradeDone.value)
        assertFalse("the dialog's own try", s.completeUpgrade(s.lockEpoch))
        assertTrue(s.pendingUpgrade.value)
        assertEquals(UPGRADE_PENDING, refusal { s.upsert(note("n1")) })
        assertArrayEquals(disk, vaultFile.readBytes())
        saveHook = {}
        assertTrue(s.completeUpgrade(s.lockEpoch))
        assertFalse(s.pendingUpgrade.value)
        assertEquals(VaultFile.VERSION, VaultCrypto.decodeFile(vaultFile.readText()).version)
        s.upsert(note("n1"))
    }

    /**
     * CR-2: a vault of the 2.1.x that could not be read at the start (here, a folder in its place) gives «Crea tu bóveda». Its
     * file is still there (it could not be set aside) when the write of [fill] fails: the mark is not set, so its next
     * opening still asks for the copy before 3.0.
     */
    private suspend fun TestScope.falloEnHuecoVacio(old: ByteArray, fill: suspend (VaultStore) -> Unit) {
        vaultFile.delete()
        attDir.deleteRecursively()
        vaultFile.mkdirs()
        marked = false
        events.clear()
        val s = open(null)
        assertTrue(s.state.value is VaultState.NoVault)
        saveHook = {
            assertFalse("the mark is set before the vault is saved", marked)
            vaultFile.writeBytes(old)
            throw IOException("disco lleno")
        }
        assertTrue(runCatching { fill(s) }.exceptionOrNull() is IOException)
        saveHook = {}
        assertFalse(marked)
        assertArrayEquals(old, vaultFile.readBytes())
        val again = open(null)
        again.unlock(master.toCharArray())
        runCurrent()
        assertTrue("the copy is asked for", again.coreCopyPending.value)
        assertArrayEquals("nothing written before it", old, vaultFile.readBytes())
    }

    @Test fun crearQueFallaNoPoneLaMarca() = runTest {
        oldVault()
        falloEnHuecoVacio(vaultFile.readBytes()) { it.create("otra-maestra-de-prueba".toCharArray()) }
    }

    @Test fun importarSinAdjuntosQueFallaNoPoneLaMarca() = runTest {
        oldVault()
        val export = vaultFile.readText()
        falloEnHuecoVacio(vaultFile.readBytes()) { it.importReplace(export, master.toCharArray()) }
    }

    @Test fun importarConAdjuntosQueFallaNoPoneLaMarca() = runTest {
        oldVault(attachment = true)
        val old = vaultFile.readBytes()
        val s = open(null)
        s.unlock(master.toCharArray())
        runCurrent()
        val copy = ByteArrayOutputStream().also { assertTrue(s.exportBeforeCore(it)) }.toByteArray()
        falloEnHuecoVacio(old) { it.importReplace(copy.inputStream(), master.toCharArray()) }
    }

    /** CR-2: once saved the mark is set, both ways of importing (the new vault, [unaBovedaNuevaNoPide]). */
    @Test fun importarGuardadoPoneLaMarca() = runTest {
        oldVault()
        val export = vaultFile.readText()
        vaultFile.delete()
        val s = open(null)
        s.importReplace(export, master.toCharArray())
        assertTrue(marked)
        s.lock()
        s.unlock(master.toCharArray())
        runCurrent()
        assertFalse(s.coreCopyPending.value)
    }

    /** CR-2: the mark comes after the save, so one that cannot be kept, also without memory, does not undo a vault already made. */
    @Test fun crearSinPoderPonerLaMarcaDejaLaBovedaAbierta() = runTest {
        val s = open(null)
        markHook = { throw OutOfMemoryError("test") }
        s.create(master.toCharArray())
        assertTrue(s.state.value is VaultState.Unlocked)
    }

    // ---- AU2-1 (audit of part 1, zone 2): no attachment goes while the file on disk still names it ----

    /** The vault of the 2.1.x with an expired entry of the trash that has an attachment, open with the copy before 3.0 waiting. */
    private suspend fun TestScope.caducadaEsperandoLaCopia(): VaultStore {
        oldVault(attachment = true, trashed = true)
        clock += 31 * DAY_MS
        val s = open(null)
        s.unlock(master.toCharArray())
        runCurrent()
        assertTrue(s.coreCopyPending.value)
        assertEquals(1, attSnapshot().size)
        return s
    }

    /** The mark and the bookkeeping save fail: next time the copy is asked for again, and it can still be made, whole. */
    @Test fun siElApunteNoSeGuardaLosAdjuntosDelArchivoSeQuedan() = runTest {
        for (fallo in listOf<() -> Throwable>({ IOException("disco lleno") }, { OutOfMemoryError("test") })) {
            tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
            val s = caducadaEsperandoLaCopia()
            val antes = attSnapshot()
            val disco = vaultFile.readBytes()
            markHook = { marked = false; throw fallo() }
            saveHook = { throw fallo() }
            assertTrue(s.completeCoreCopy(s.lockEpoch))
            assertTrue("open all the same", s.state.value is VaultState.Unlocked)
            assertArrayEquals(disco, vaultFile.readBytes())
            assertEquals("the file on disk still names it", antes, attSnapshot())
            markHook = {}
            saveHook = {}
            // Another start of the app: the choice again, and «Exportar una copia antes» holds the attachment.
            val otra = open(null)
            otra.unlock(master.toCharArray())
            runCurrent()
            assertTrue(otra.coreCopyPending.value)
            val out = ByteArrayOutputStream()
            assertTrue(otra.exportBeforeCore(out))
            assertEquals(1, entriesOf(out.toByteArray()).count { it.startsWith("att/") })
            assertEquals(listOf("Nota de prueba"), oracleImports(out.toByteArray()).trash.map { it.title })
            // Saved now: the file no longer names it, and it goes.
            assertTrue(otra.completeCoreCopy(otra.lockEpoch))
            assertTrue(attSnapshot().isEmpty())
            marked = false
        }
    }

    /** The same rule in any opening ([VaultStore] `commit` with mustSave false), with the master password and with the fingerprint. */
    @Test fun siElDesbloqueoNoSeGuardaLosAdjuntosDelArchivoSeQuedan() = runTest {
        for (huella in listOf(false, true)) {
            tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
            val key = oldVault(attachment = true, trashed = true)
            marked = true // The copy before 3.0 does not wait.
            val s = open(null)
            if (huella) {
                // Within the 7 days of the master password: opened with it at the 28th day, and with the fingerprint at the 31st.
                clock += 28 * DAY_MS
                s.unlock(master.toCharArray())
                s.lock()
                clock += 3 * DAY_MS
            } else {
                clock += 31 * DAY_MS
            }
            val antes = attSnapshot()
            assertEquals(1, antes.size)
            saveHook = { throw IOException("disco lleno") }
            if (huella) s.unlockWithKey(key) else s.unlock(master.toCharArray())
            assertTrue((s.state.value as VaultState.Unlocked).trash.isEmpty())
            assertEquals("the file on disk still names it (fingerprint: $huella)", antes, attSnapshot())
            saveHook = {}
            // The next save writes the vault without the entry, and its attachment goes.
            assertTrue(s.upsert(note("n1")))
            assertTrue(attSnapshot().isEmpty())
        }
    }

    // ---- CS-2 and CS-3 (complement of the reviews of part 1): a copy said to be made can always be restored ----

    /** [copy] imported by this version into a new vault: the titles of its trash (as read, before any opening empties it). */
    private suspend fun importaEstaVersion(copy: ByteArray): List<String> {
        val dir = tmp.newFolder()
        val s = VaultStore(File(dir, "vault.bin"), Dispatchers.Unconfined, Dispatchers.Unconfined, now = { clock }, kdf = { KdfParams(1024, 1, 1) })
        s.load()
        s.importReplace(copy.inputStream(), master.toCharArray())
        val open = s.state.value as VaultState.Unlocked
        for (e in open.trash) for (a in e.attachments) assertEquals("adjunto inventado", File(dir, "att/${a.id}.bin").let { f -> AttachmentStore(f.parentFile!!).open(a).decodeToString() })
        return open.trash.map { it.title }
    }

    private suspend fun assertCopiaBuena(s: VaultStore, que: String) {
        val out = ByteArrayOutputStream()
        assertTrue(que, s.exportBeforeCore(out))
        assertArrayEquals("$que: the file on disk, byte for byte", vaultFile.readBytes(), vaultEntryOf(out.toByteArray()))
        assertEquals(que, listOf("Nota de prueba"), oracleImports(out.toByteArray()).trash.map { it.title })
        assertEquals(que, listOf("Nota de prueba"), importaEstaVersion(out.toByteArray()))
    }

    /** CS-2: the bookkeeping save failed; locked and opened again, with and without another start of the app, the copy is good. */
    @Test fun trasUnApunteFallidoLaCopiaDeLaSiguienteAperturaEsBuena() = runTest {
        val s = caducadaEsperandoLaCopia()
        markHook = { marked = false; throw IOException("disco lleno") }
        saveHook = { throw IOException("disco lleno") }
        assertTrue(s.completeCoreCopy(s.lockEpoch))
        markHook = {}
        saveHook = {}
        // While it is still open, a copy is of what the vault holds in memory: whole too.
        val abierta = ByteArrayOutputStream()
        assertTrue(s.exportBackup(abierta))
        assertTrue(oracleImports(abierta.toByteArray()).trash.isEmpty())
        repeat(2) { vez ->
            s.lock()
            s.unlock(master.toCharArray())
            runCurrent()
            assertTrue("asked again", s.coreCopyPending.value)
            assertCopiaBuena(s, "sin reiniciar, vez $vez")
        }
        val otra = open(null)
        otra.unlock(master.toCharArray())
        runCurrent()
        assertCopiaBuena(otra, "tras reiniciar")
        // And once saved, everything is as always.
        assertTrue(otra.completeCoreCopy(otra.lockEpoch))
        assertTrue(attSnapshot().isEmpty())
        assertTrue(otra.upsert(note("n1")))
    }

    /** CS-2, the other side: a save that works makes the file on disk of before be forgotten; a lock never brings it back. */
    @Test fun unGuardadoTrasElApunteFallidoNoSePierdeAlBloquear() = runTest {
        for (como in listOf("cambio", "maestra", "uso")) {
            tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
            marked = false
            val s = caducadaEsperandoLaCopia()
            saveHook = { throw IOException("disco lleno") }
            assertTrue(s.completeCoreCopy(s.lockEpoch))
            assertTrue(marked)
            saveHook = {}
            var clave = master
            when (como) {
                "maestra" -> { clave = "otra-maestra-de-prueba"; assertTrue(s.changeMaster(clave.toCharArray())) }
                else -> assertTrue(s.upsert(note("n1")))
            }
            if (como == "uso") assertTrue(s.markUsed("n1"))
            val disco = vaultFile.readText()
            s.lock()
            assertEquals("$como: what a lock leaves is the file on disk", disco, s.exportText())
            s.unlock(clave.toCharArray())
            assertEquals(como, if (como == "maestra") 0 else 1, (s.state.value as VaultState.Unlocked).entries.size)
            assertTrue(s.upsert(note("n2")))
        }
    }

    /** CS-3: an export that meets a lock half way: nothing written, never the file on disk with the attachments of the emptied trash. */
    @Test fun unaExportacionDuranteElBloqueoNoMezclaLosAdjuntos() = runTest {
        val s = caducadaEsperandoLaCopia()
        val out = ByteArrayOutputStream()
        var exportado: Boolean? = null
        val mira = launch(Dispatchers.Unconfined) {
            s.coreCopyBlocking.collect { if (!it && exportado == null) exportado = s.exportBackup(out) }
        }
        s.lock()
        mira.cancel()
        assertEquals("inside the lock, there is nothing to export", false, exportado)
        assertEquals(0, out.size())
    }

    /**
     * CS-6 and O-6: an attachment of the copy damaged or lost for any reason: before 3.0 and before the upgrade to v4 the reason
     * asks for nothing that cannot be done while the dialog waits (each dialog adds what comes next, `VaultUpgradeTextsTest`).
     */
    @Test fun unAdjuntoDanadoEnLaCopiaDeAntesNoPideQuitarloDeSuEntrada() = runTest {
        oldVault(attachment = true)
        val s = open(null)
        s.unlock(master.toCharArray())
        runCurrent()
        attDir.listFiles()!!.single().delete()
        assertEquals("El adjunto «adjunto.txt» falta o está dañado y la copia no se puede hacer", refusal { s.exportBeforeCore(ByteArrayOutputStream()) })
        assertTrue(s.completeCoreCopy(s.lockEpoch))
        // Any other copy keeps its own.
        assertEquals("El adjunto «adjunto.txt» falta o está dañado: quítalo de su entrada para poder hacer la copia", refusal { s.exportBackup(ByteArrayOutputStream()) })
    }

    // ---- CS-2, the matrix of R14-31 of the director (its other cases, in the tests above) ----

    /** The mark and the bookkeeping save fail from now on; [bien] ends it. */
    private fun mal(block: () -> Unit = {}) {
        markHook = { marked = false; throw IOException("disco lleno") }
        saveHook = { block(); throw IOException("disco lleno") }
    }

    private fun bien() {
        markHook = {}
        saveHook = {}
    }

    /** Case 1 with a folder, and case 2: the automatic copy of the next opening, without and with another start of the app. */
    @Test fun laCopiaAutomaticaTrasUnApunteFallidoSeRestaura() = runTest {
        oldVault(attachment = true, trashed = true)
        clock += 31 * DAY_MS
        val disco = vaultFile.readBytes()
        val t = CopiesFolder(events)
        suspend fun buena(que: String) {
            val copia = t.copy(CORE_COPY_PREFIX)
            assertArrayEquals(que, disco, vaultEntryOf(copia))
            assertEquals(que, 1, entriesOf(copia).count { it.startsWith("att/") })
            assertEquals(que, listOf("Nota de prueba"), oracleImports(copia).trash.map { it.title })
            assertEquals(que, listOf("Nota de prueba"), importaEstaVersion(copia))
            t.files.clear()
        }
        mal()
        val s = open(t)
        s.unlock(master.toCharArray())
        runCurrent()
        buena("la primera")
        assertFalse(marked)
        assertFalse("the opening went on: the save failed after it", s.coreCopyBlocking.value)
        s.lock()
        s.unlock(master.toCharArray())
        runCurrent()
        buena("sin reiniciar")
        s.lock()
        val otra = open(t)
        otra.unlock(master.toCharArray())
        runCurrent()
        buena("tras reiniciar")
        bien()
        otra.lock()
        otra.unlock(master.toCharArray())
        runCurrent()
        buena("y la que ya se guarda")
        assertTrue(marked)
        assertTrue("saved: the attachment goes", attSnapshot().isEmpty())
    }

    /** Case 3: the same, opened with the fingerprint. */
    @Test fun trasUnApunteFallidoLaCopiaEsBuenaTambienConLaHuella() = runTest {
        val key = oldVault(attachment = true, trashed = true)
        // The oracle opens it on the 28th day, so the fingerprint is allowed on the 31st.
        clock += 28 * DAY_MS
        val o = OVaultStore(vaultFile, Dispatchers.Unconfined, Dispatchers.Unconfined, now = { clock }, kdf = { OKdfParams(1024, 1, 1) })
        o.load()
        o.unlock(master.toCharArray())
        o.lock()
        clock += 3 * DAY_MS
        val s = open(null)
        s.unlockWithKey(key.copyOf())
        runCurrent()
        assertTrue(s.coreCopyPending.value)
        mal()
        assertTrue(s.completeCoreCopy(s.lockEpoch))
        bien()
        s.lock()
        s.unlockWithKey(key.copyOf())
        runCurrent()
        assertTrue("asked again", s.coreCopyPending.value)
        assertCopiaBuena(s, "con la huella")
    }

    /** Case 4: a change saved after the failure is in memory and on disk after a lock, and another save keeps it. */
    @Test fun unCambioTrasElApunteFallidoSigueTrasBloquear() = runTest {
        val s = caducadaEsperandoLaCopia()
        mal()
        assertTrue(s.completeCoreCopy(s.lockEpoch))
        bien()
        fun titulos(v: VaultStore) = (v.state.value as VaultState.Unlocked).entries.map { it.title }.sorted()
        suspend fun enDisco() = open(null).also { it.unlock(master.toCharArray()) }.let(::titulos)
        assertTrue(s.upsert(note("n1")))
        s.lock()
        s.unlock(master.toCharArray())
        runCurrent()
        assertEquals(listOf("Nota n1"), titulos(s))
        // The mark failed: it asks again, now of the new file.
        assertTrue(s.coreCopyPending.value)
        val copia = ByteArrayOutputStream()
        assertTrue(s.exportBeforeCore(copia))
        assertEquals(listOf("Nota n1"), oracleImports(copia.toByteArray()).entries.map { it.title })
        assertTrue(s.completeCoreCopy(s.lockEpoch))
        assertEquals(listOf("Nota n1"), enDisco())
        assertTrue(s.upsert(note("n2")))
        assertEquals(listOf("Nota n1", "Nota n2"), titulos(s))
        assertEquals(listOf("Nota n1", "Nota n2"), enDisco())
    }

    /** Case 5: only the bookkeeping save fails, the mark stays: no copy asked for, nothing lost, and the attachments go then. */
    @Test fun siSoloFallaElApunteNoSeVuelveAPedirLaCopia() = runTest {
        oldVault(attachment = true, trashed = true, extra = 1)
        clock += 31 * DAY_MS
        val s = open(null)
        s.unlock(master.toCharArray())
        runCurrent()
        saveHook = { throw IOException("disco lleno") }
        assertTrue(s.completeCoreCopy(s.lockEpoch))
        bien()
        assertTrue(marked)
        assertEquals(1, attSnapshot().size)
        s.lock()
        s.unlock(master.toCharArray())
        runCurrent()
        assertFalse(s.coreCopyPending.value)
        assertFalse(s.coreCopyBlocking.value)
        val abierta = s.state.value as VaultState.Unlocked
        assertEquals(listOf("Otra nota 0"), abierta.entries.map { it.title })
        assertTrue("due to go", abierta.trash.isEmpty())
        assertTrue("saved by this opening: its attachment goes now", attSnapshot().isEmpty())
        val copia = ByteArrayOutputStream()
        assertTrue(s.exportBackup(copia))
        assertEquals(listOf("Otra nota 0"), oracleImports(copia.toByteArray()).entries.map { it.title })
    }

    /** Case 6: the lock comes while the bookkeeping save fails: the file on disk is what stays, and the next copy is good. */
    @Test fun unBloqueoMientrasFallaElApunteDejaElArchivoDelDisco() = runTest {
        val s = caducadaEsperandoLaCopia()
        val disco = vaultFile.readText()
        mal { s.lock() }
        assertTrue(s.completeCoreCopy(s.lockEpoch))
        bien()
        assertEquals(VaultState.Locked, s.state.value)
        assertEquals(disco, s.exportText())
        assertEquals(1, attSnapshot().size)
        s.unlock(master.toCharArray())
        runCurrent()
        assertTrue(s.coreCopyPending.value)
        assertCopiaBuena(s, "tras el bloqueo a mitad")
    }

    /** Case 8, the deletion (the change of master, in [unGuardadoTrasElApunteFallidoNoSePierdeAlBloquear]): the old file never comes back. */
    @Test fun borrarTrasElApunteFallidoNoDevuelveElArchivoViejo() = runTest {
        val s = caducadaEsperandoLaCopia()
        mal()
        assertTrue(s.completeCoreCopy(s.lockEpoch))
        bien()
        assertTrue(s.destroy())
        s.lock()
        assertEquals(VaultState.NoVault, s.state.value)
        assertNull(s.exportText())
        assertFalse(vaultFile.exists())
        s.create("otra-maestra-de-prueba".toCharArray())
        s.lock()
        s.unlock("otra-maestra-de-prueba".toCharArray())
        val nueva = s.state.value as VaultState.Unlocked
        assertTrue(nueva.entries.isEmpty() && nueva.trash.isEmpty())
    }

    /** CS-8 (R14-34): the whole copy, byte for byte, is the one the 2.1.2 writes of the same file and attachments. */
    @Test fun laCopiaEnteraEsLaQueEscribeLa212() = runTest {
        for (v3 in listOf(false, true)) {
            tmp.root.listFiles()!!.forEach { it.deleteRecursively() }
            marked = false
            if (v3) oldV3() else oldVault(attachment = true)
            val s = open(null)
            s.unlock((if (v3) v143 else master).toCharArray())
            runCurrent()
            val archivos = attDir.listFiles().orEmpty().associateBy { it.name.removeSuffix(".bin") }
            assertEquals(!v3, archivos.isNotEmpty())
            fun la212() = ByteArrayOutputStream().also {
                app.seguridad.oraculo.vault.writeBackup(it, vaultFile.readText(), archivos, emptyMap(), if (v3) 3 else 4)
            }.toByteArray()
            // A zip holds the time of each entry in steps of 2 s: compared only when no step fell between the two of the 2.1.2.
            var iguales = false
            for (vez in 0 until 10) {
                val antes = la212()
                val nueva = ByteArrayOutputStream().also { assertTrue(s.exportBeforeCore(it)) }.toByteArray()
                if (!antes.contentEquals(la212())) continue
                assertArrayEquals("v3: $v3", antes, nueva)
                iguales = true
                break
            }
            assertTrue(iguales)
        }
    }
}
