// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.KdfParams
import app.seguridad.vault.AttachmentStore
import app.seguridad.vault.BackupReader
import app.seguridad.vault.EntryType
import app.seguridad.vault.Folder
import app.seguridad.vault.VaultCrypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipInputStream
import app.seguridad.oraculo.vault.VaultCrypto as OVaultCrypto

/**
 * 3.0, part 1, task 1.8, AD-20 of the director's audit: the real data of earlier versions in `app/src/test/resources`
 * open through the Rust path, in the same commit that moves `crypto/` to the core. `crypto/Crypto.kt` has no other path
 * left (CryptoDiferencialTest.cryptoNoImportaBouncyCastle), so every test that opens these files goes through Rust; this
 * class opens each one directly, and keeps the inventory of the tests that read each file true.
 *
 * The files (their README.txt): `export-1.0.2.json` (v1.0.2, a vault file of version 2), `vault-1.1.json` (v1.1.1,
 * version 2, with an attachment), `backup-1.1.sgbak` (v1.1.1, the same vault byte for byte with its attachment),
 * `vault-1.4.3.json` (v1.4.3, version 3), and `vault-2.1.2.json` with its copy `backup-2.1.2.sgbak` (version 4 at the
 * default cost, 64 MiB and 3 passes; written once in the JVM by the code of v2.1.2, the oracle, not by a phone). The `SG1:` and `.sgenc` written by 1.3.0 and by Python are in DialectTest;
 * the lone-surrogate vault of 1.0/1.1 in PasswordBytesTest.
 */
class DatosAnterioresPorRustTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun cargar() {
            assertTrue("the linux .so of the core loads", Nucleo.cargar())
        }

        private const val MAESTRA = "maestra-de-prueba"
        private const val MAESTRA_143 = "maestra-de-prueba-143"
        private const val MAESTRA_212 = "maestra-de-prueba-212"
    }

    @get:Rule val tmp = TemporaryFolder()

    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }.first { File(it, "nucleo/Cargo.toml").isFile }

    private fun recurso(nombre: String): ByteArray = javaClass.getResourceAsStream("/seguridad/$nombre")!!.use { it.readBytes() }

    @Test
    fun laExportacionDeLa102() {
        val file = VaultCrypto.decodeFile(recurso("export-1.0.2.json").decodeToString())
        assertEquals(2, file.version)
        val dek = VaultCrypto.unlock(file, MAESTRA.toCharArray())
        val data = VaultCrypto.read(file, dek)
        assertEquals(listOf("Banco", "Correo"), data.entries.map { it.title }.sorted())
        val banco = data.entries.single { it.title == "Banco" }
        assertEquals(EntryType.LOGIN to ("ana" to "clave-1.0.2"), banco.type to (banco.username to banco.password))
        assertEquals("JBSWY3DPEHPK3PXP", data.entries.single { it.title == "Correo" }.totp?.secret)
        assertEquals(CryptoFailure().message, falloDe { VaultCrypto.unlock(file, "otra".toCharArray()) })
    }

    @Test
    fun laBovedaDeLa11ConSuAdjunto() {
        val file = VaultCrypto.decodeFile(recurso("vault-1.1.json").decodeToString())
        assertEquals(2, file.version)
        val dek = VaultCrypto.unlock(file, MAESTRA.toCharArray())
        val data = VaultCrypto.read(file, dek)
        val banco = data.entries.single { it.title == "Banco" }
        assertEquals("ana" to "clave-1.1", banco.username to banco.password)
        assertEquals("JBSWY3DPEHPK3PXP", data.entries.single { it.title == "Correo" }.totp?.secret)
        // Its attachment, from the copy of the same vault (vault.json byte for byte, att/<id>.bin).
        val dir = tmp.newFolder()
        var vaultJson: ByteArray? = null
        ZipInputStream(recurso("backup-1.1.sgbak").inputStream()).use { z ->
            generateSequence { z.nextEntry }.forEach { e ->
                when {
                    e.name == "vault.json" -> vaultJson = z.readBytes()
                    e.name.startsWith("att/") -> File(dir, e.name.removePrefix("att/")).writeBytes(z.readBytes())
                }
            }
        }
        assertArrayEquals("the copy holds vault-1.1.json byte for byte", recurso("vault-1.1.json"), vaultJson)
        val ref = banco.attachments.single()
        assertEquals("hola.txt", ref.name)
        assertEquals("hola", AttachmentStore(dir).open(ref).decodeToString())
    }

    @Test
    fun laBovedaDeLa143() {
        val file = VaultCrypto.decodeFile(recurso("vault-1.4.3.json").decodeToString())
        assertEquals(3, file.version)
        val dek = VaultCrypto.unlock(file, MAESTRA_143.toCharArray())
        val data = VaultCrypto.read(file, dek)
        assertEquals(listOf("Foro de ejemplo", "Nota de prueba", "Correo de ejemplo", "Cartera de prueba"), data.entries.map { it.title })
        val foro = data.entries[0]
        assertEquals("usuaria" to "clave-actual-143", foro.username to foro.password)
        assertEquals(listOf("clave-vieja-2", "clave-vieja-1"), foro.passwordHistory.map { it.password })
        assertEquals("texto de la nota", data.entries[1].notes)
        assertTrue(data.entries[3].seedWords.startsWith("abandon abandon"))
        // The upgrade to v4 after the master opens it (re-wrapped and re-sealed by Rust) opens again with the same key.
        val subida = VaultCrypto.afterMasterUnlock(file, dek, MAESTRA_143.toCharArray(), 1_800_000_001_000L, file.kdf.params())
        assertEquals(4, subida.version)
        val dek2 = VaultCrypto.unlock(subida, MAESTRA_143.toCharArray())
        assertArrayEquals("the data key stays", dek, dek2)
        assertEquals(data.entries.map { it.title }, VaultCrypto.read(subida, dek2).entries.map { it.title })
    }

    /** R8-18: a v4 fixed in the repository, at the cost of the real ones, and its copy, read as «Importar copia» reads it. */
    @Test
    fun laBovedaV4DeLa212YSuCopia() {
        val file = VaultCrypto.decodeFile(recurso("vault-2.1.2.json").decodeToString())
        assertEquals(4, file.version)
        assertEquals("the default cost of 2.1.2", KdfParams(65_536, 3, 1), file.kdf.params())
        val copia = BackupReader().read(recurso("backup-2.1.2.sgbak").inputStream(), tmp.newFolder())
        assertEquals("the marker of a copy of a v4", 3, copia.version)
        assertArrayEquals("the copy holds vault-2.1.2.json byte for byte", recurso("vault-2.1.2.json"), copia.vaultJson.toByteArray())

        val dek = VaultCrypto.unlock(file, MAESTRA_212.toCharArray())
        assertEquals("the fingerprint's path", file, VaultCrypto.authenticated(file, dek))
        val data = VaultCrypto.read(file, dek)
        assertEquals("Bóveda de prueba 212", data.name)
        assertEquals(listOf(Folder("f1", "Trabajo"), Folder("f2", "Proyectos", parentId = "f1", order = 1)), data.folders)
        assertEquals(listOf("Foro de ejemplo", "Correo de ejemplo", "Cartera de prueba"), data.live.map { it.title })
        val foro = data.live[0]
        assertEquals("usuaria" to "clave-actual-212", foro.username to foro.password)
        assertEquals("f2", foro.folderId)
        assertEquals(listOf("clave-vieja-2" to 1_799_999_998_000L, "clave-vieja-1" to 1_799_999_997_500L), foro.passwordHistory.map { it.password to it.changedAt })
        assertEquals(listOf("clave-vieja-2"), foro.history.map { it.entry.password })
        assertEquals("JBSWY3DPEHPK3PXP", data.live[1].totp?.secret)
        assertTrue(data.live[2].seedWords.startsWith("abandon abandon"))
        assertEquals(listOf("Nota borrada" to 1_799_999_999_000L), data.trash.map { it.title to it.deletedAt })

        // Its attachment, longer than the parts a processor encrypts at once.
        val ref = foro.attachments.single()
        assertEquals("notas.txt" to setOf(ref.id), ref.name to copia.attachments.keys)
        val dir = tmp.newFolder()
        copia.attachments.getValue(ref.id).copyTo(File(dir, "${ref.id}.bin"))
        assertEquals("línea de prueba 212\n".repeat(250), AttachmentStore(dir).open(ref).decodeToString())

        assertEquals(CryptoFailure().message, falloDe { VaultCrypto.unlock(file, "otra".toCharArray()) })
        // Sealed again by Rust, the oracle reads the same data: the 2.1.2 could still open it.
        val guardada = VaultCrypto.write(file, dek, data)
        val delOraculo = OVaultCrypto.decodeFile(VaultCrypto.encodeFile(guardada))
        assertEquals(VaultCrypto.readJson(guardada, dek), OVaultCrypto.readJson(delOraculo, OVaultCrypto.unlock(delOraculo, MAESTRA_212.toCharArray())))
    }

    /** The CriptoPanel files are still refused, with the generic error, through Rust as before. */
    @Test
    fun loDeCriptoPanelSigueSinAbrirse() {
        for (n in listOf("vault-v2.json", "vault-noversion.json")) {
            val text = javaClass.getResourceAsStream("/criptopanel/$n")!!.use { it.readBytes() }.decodeToString()
            val refused = try {
                VaultCrypto.unlock(VaultCrypto.decodeFile(text), MAESTRA.toCharArray())
                false
            } catch (_: CryptoFailure) {
                true
            }
            assertTrue(n, refused)
        }
    }

    /**
     * The inventory of AD-20: each real file of `app/src/test/resources/seguridad` is read by these tests (outside the
     * oracle), so each keeps passing through Rust from this commit on. A file with no reader, or one gone, fails here.
     */
    @Test
    fun cadaArchivoRealTieneSusTests() {
        val lectores = mapOf(
            "export-1.0.2.json" to listOf("nucleo/DatosAnterioresPorRustTest.kt", "redteam/RedTeam20CheckAsImportTest.kt", "redteam/RedTeam20CopyShapeTest.kt"),
            "vault-1.1.json" to listOf("nucleo/DatosAnterioresPorRustTest.kt", "crypto/PasswordBytesTest.kt", "redteam/RedTeam20CopyShapeTest.kt"),
            "backup-1.1.sgbak" to listOf("nucleo/DatosAnterioresPorRustTest.kt", "redteam/RedTeam20CheckAsImportTest.kt", "redteam/RedTeam20CopyShapeTest.kt"),
            "vault-1.4.3.json" to listOf("nucleo/DatosAnterioresPorRustTest.kt", "vault/BackupV3Test.kt", "vault/VaultStoreTest.kt", "nucleo/OraculoTest.kt"),
            "vault-2.1.2.json" to listOf("nucleo/DatosAnterioresPorRustTest.kt"),
            "backup-2.1.2.sgbak" to listOf("nucleo/DatosAnterioresPorRustTest.kt"),
            // Task 3.6 of part 3: the copy each published 2.x made.
            "apk-2.0.0.sgbak" to listOf("nucleo/CopiasReales2xTest.kt"),
            "apk-2.1.0.sgbak" to listOf("nucleo/CopiasReales2xTest.kt"),
            "apk-2.1.1.sgbak" to listOf("nucleo/CopiasReales2xTest.kt"),
            "apk-2.1.2.sgbak" to listOf("nucleo/CopiasReales2xTest.kt"),
            "apk-2.0.0-android13.sgbak" to listOf("nucleo/CopiasReales2xTest.kt"),
            "apk-2.1.2-android13.sgbak" to listOf("nucleo/CopiasReales2xTest.kt"),
            "settings-1.4.3.json" to emptyList(), // Settings, not crypto: no key, nothing through the core.
        )
        val carpeta = File(repo, "app/src/test/resources/seguridad")
        assertEquals("the real files", lectores.keys + "README.txt", carpeta.list()!!.toSet())
        val tests = File(repo, "app/src/test/java/app/seguridad")
        for ((archivo, quienes) in lectores) {
            for (q in quienes) assertTrue("$q reads $archivo", archivo in File(tests, q).readText())
        }
        // And the SG1/.sgenc of 1.3.0 and of Python, and the vault with a lone surrogate.
        val dialect = File(tests, "crypto/DialectTest.kt").readText()
        assertTrue("SG1 texts and sgenc files written by 1_3_0 still open" in dialect)
        assertTrue("SG1 texts and sgenc files written outside Clavero with Python cryptography open" in dialect)
        assertFalse("DialectTest still runs through crypto/", "org.bouncycastle.crypto.modes" in dialect)
    }

    private fun falloDe(block: () -> Unit): String? = try {
        block()
        fail("expected CryptoFailure")
        null
    } catch (e: CryptoFailure) {
        e.message
    }
}
