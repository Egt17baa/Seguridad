package app.seguridad.vault

import app.seguridad.crypto.CryptoFailure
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
import kotlinx.coroutines.async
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
            trashClockMark = { clock - DAY_MS },
            beforeUpgrade = { auto!!.copyBeforeUpgrade() },
            writeFile = { f, t -> events += "bóveda"; f.writeText(t) },
            coreCopyDone = { marked },
            onCoreCopyDone = { marked = true },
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
    private fun oracleImports(copy: ByteArray): OVaultState.Unlocked = runBlocking {
        val dir = tmp.newFolder()
        val o = OVaultStore(File(dir, "vault.bin"), Dispatchers.Unconfined, Dispatchers.Unconfined, now = { clock }, kdf = { OKdfParams(1024, 1, 1) })
        o.load()
        o.importReplace(copy.inputStream(), master.toCharArray())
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
}
