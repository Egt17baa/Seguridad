// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import app.seguridad.crypto.KdfParams
import app.seguridad.crypto.CryptoFailure
import app.seguridad.vault.AttachmentStore
import app.seguridad.vault.BACKUP_DAMAGED
import app.seguridad.vault.BackupReader
import app.seguridad.vault.EntryType
import app.seguridad.vault.VaultCrypto
import app.seguridad.vault.VaultState
import app.seguridad.vault.VaultStore
import app.seguridad.vault.WIFI_HIDDEN_KEY
import app.seguridad.vault.WIFI_PASSWORD_KEY
import app.seguridad.vault.WIFI_SECURITY_KEY
import app.seguridad.vault.WIFI_SSID_KEY
import app.seguridad.vault.checkBackup
import app.seguridad.vault.contactCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipException
import java.util.zip.ZipFile
import app.seguridad.oraculo.vault.VaultCrypto as OVaultCrypto

/**
 * 3.0, part 3, task 3.6, step 2 (R28-5, point 3): one copy made by each published 2.x, by its own APK in an emulator
 * (`scripts/emulador/copias-2x.sh`), with invented data: what R8 and Android write, which the oracle in the JVM cannot tell. The four hold
 * the same: a contact and an identity, a note with a file, a login with its old password, a wifi, a note in the trash and a 2FA (R42-1).
 */
class CopiasReales2xTest {
    @get:Rule val tmp = TemporaryFolder()

    private val copias = listOf("apk-2.0.0.sgbak", "apk-2.1.0.sgbak", "apk-2.1.1.sgbak", "apk-2.1.2.sgbak")
    private val rotas = mapOf("apk-2.0.0-android13.sgbak" to 1, "apk-2.1.2-android13.sgbak" to 3)
    private val adjunto = (5083..5999).joinToString("\n", postfix = "\n")

    /** The three of the note of the last one, as the script makes them: each with its own text. */
    private val adjuntos = mapOf("Adjunto-inventado.txt" to adjunto) + (2..3).associate { n -> "Adjunto-inventado-$n.txt" to (n * 10_000..n * 10_000 + 900).joinToString("\n", postfix = "\n") }

    private fun recurso(nombre: String) = javaClass.getResourceAsStream("/seguridad/$nombre")!!.use { it.readBytes() }

    @Test
    fun cadaUnaTraeLoMismo() {
        for (v in copias) {
            val copia = BackupReader().read(recurso(v).inputStream(), tmp.newFolder())
            assertEquals("$v: the marker of a copy of a v4", 3, copia.version)
            val file = VaultCrypto.decodeFile(copia.vaultJson)
            assertEquals(v, 4, file.version)
            assertEquals("$v: the default cost of the 2.x", KdfParams(65_536, 3, 1), file.kdf.params())
            val dek = VaultCrypto.unlock(file, MAESTRA.toCharArray())
            val data = VaultCrypto.read(file, dek)

            assertEquals(v, listOf(EntryType.CONTACT, EntryType.IDENTITY, EntryType.LOGIN, EntryType.NOTE, EntryType.TOTP, EntryType.WIFI), data.live.map { it.type }.sortedBy { it.name })
            val nota = data.live.single { it.type == EntryType.NOTE }
            assertEquals(v, "Prueba-uno" to "Nota-inventada-5083", nota.title to nota.notes)
            val ref = nota.attachments.single()
            assertEquals(v, "Adjunto-inventado.txt" to setOf(ref.id), ref.name to copia.attachments.keys)
            val dir = tmp.newFolder()
            copia.attachments.getValue(ref.id).copyTo(File(dir, "${ref.id}.bin"))
            assertEquals(v, adjunto, AttachmentStore(dir).open(ref).decodeToString())

            val acceso = data.live.single { it.type == EntryType.LOGIN }
            assertEquals(v, listOf("Prueba-dos", "usuaria-inventada", "Clave-inventada-6214-2"), listOf(acceso.title, acceso.username, acceso.password))
            assertEquals(v, listOf("Clave-inventada-6214"), acceso.passwordHistory.map { it.password })
            assertEquals(v, listOf("Clave-inventada-6214"), acceso.history.map { it.entry.password })

            val codigo = data.live.single { it.type == EntryType.TOTP }.totp!!
            assertEquals(v, listOf("JBSWY3DPEHPK3PXP", "Ejemplo", "usuaria-inventada"), listOf(codigo.secret, codigo.issuer, codigo.account))
            val red = mapOf(WIFI_SSID_KEY to "Red-inventada", WIFI_PASSWORD_KEY to "Clave-inventada-4471", WIFI_SECURITY_KEY to "WPA", WIFI_HIDDEN_KEY to "false")
            val wifi = data.live.single { it.type == EntryType.WIFI }
            assertEquals(v, "Prueba-wifi" to red, wifi.title to wifi.fields.associate { it.id to it.value })
            // The card is the one of formatos/boveda-v4-contactos.json, pasted: not verified. It reads, and so does the seed.
            val contacto = data.live.single { it.type == EntryType.CONTACT }
            assertEquals(v, listOf("Ana", "Ana", false), listOf(contacto.title, contacto.contactCard().name, contacto.verified))
            val yo = data.live.single { it.type == EntryType.IDENTITY }
            assertEquals(v, "Usuaria-inventada" to 32, yo.username to Base64.getDecoder().decode(yo.identitySeed).size)
            assertEquals(v, listOf("Prueba-tres" to "Nota-inventada-7492"), data.trash.map { it.title to it.notes })
            assertNotNull(v, data.trash.single().deletedAt)

            // The oracle, which is the 2.1.2, reads the very same data.
            val delOraculo = OVaultCrypto.decodeFile(copia.vaultJson)
            assertEquals(v, OVaultCrypto.readJson(delOraculo, OVaultCrypto.unlock(delOraculo, MAESTRA.toCharArray())), VaultCrypto.readJson(file, dek))
        }
    }

    /** What the screens do with it: «Comprobar una copia» finds nothing wrong and «Importar copia» brings all of it. */
    @Test
    fun seCompruebanYSeImportan() = runTest {
        for (v in copias) {
            val copia = recurso(v)
            val informe = checkBackup(copia.inputStream(), MAESTRA.toCharArray(), tmp.newFolder(), Dispatchers.Unconfined, Dispatchers.Unconfined)
            assertEquals(v, emptyList<String>(), informe.problems)
            assertEquals(v, mapOf(EntryType.NOTE to 2, EntryType.LOGIN to 1, EntryType.TOTP to 1, EntryType.WIFI to 1, EntryType.CONTACT to 1, EntryType.IDENTITY to 1), informe.entries)
            assertEquals(v, 1 to 1, informe.attachments to informe.attachmentsOk)

            // A day after the note went to the trash, whenever that was: thirty later the app deletes it.
            val file = VaultCrypto.decodeFile(BackupReader().read(copia.inputStream(), tmp.newFolder()).vaultJson)
            val data = VaultCrypto.read(file, VaultCrypto.unlock(file, MAESTRA.toCharArray()))
            val ahora = data.trash.single().deletedAt!! + 86_400_000L
            val tienda = VaultStore(File(tmp.newFolder(), "vault.bin"), Dispatchers.Unconfined, Dispatchers.Unconfined, now = { ahora }, kdf = { KdfParams(1024, 1, 1) }, elapsed = { 1_000L })
            tienda.load()
            // False: with no vault before, there was no request to replace the old automatic copies to drop.
            assertFalse(v, tienda.importReplace(copia.inputStream(), MAESTRA.toCharArray()))
            tienda.lock()
            tienda.unlock(MAESTRA.toCharArray())
            val abierta = (tienda.state.value as VaultState.Unlocked).data
            assertEquals(v, data.entries.sortedBy { it.id }, abierta.entries.sortedBy { it.id })
            val nota = abierta.live.single { it.type == EntryType.NOTE }
            assertArrayEquals(v, adjunto.toByteArray(), tienda.openAttachment(nota.id, nota.attachments.single().id))
        }
    }

    /**
     * R81: made on Android 13, where the 2.x broke the first file of each copy. Reading or checking it says it is damaged, and what is
     * lost is only that file: the marker, the vault and the other files are whole, by the central directory. Importing it leaves nothing behind.
     */
    @Test
    fun laRotaDeAndroid13() = runTest {
        for ((v, cuantos) in rotas) {
            val copia = recurso(v)
            val lee = assertThrows(v, CryptoFailure::class.java) { BackupReader().read(copia.inputStream(), tmp.newFolder()) }
            assertEquals(v, BACKUP_DAMAGED, lee.message)
            val comprueba = runCatching { checkBackup(copia.inputStream(), MAESTRA.toCharArray(), tmp.newFolder(), Dispatchers.Unconfined, Dispatchers.Unconfined) }
            assertEquals(v, BACKUP_DAMAGED, (comprueba.exceptionOrNull() as CryptoFailure).message)

            val carpeta = tmp.newFolder()
            val tienda = VaultStore(File(carpeta, "vault.bin"), Dispatchers.Unconfined, Dispatchers.Unconfined, kdf = { KdfParams(1024, 1, 1) }, elapsed = { 1_000L })
            tienda.load()
            val importa = runCatching { tienda.importReplace(copia.inputStream(), MAESTRA.toCharArray()) }
            assertEquals(v, BACKUP_DAMAGED, (importa.exceptionOrNull() as CryptoFailure).message)
            assertEquals(v, VaultState.NoVault, tienda.state.value)
            assertEquals(v, emptyList<String>(), carpeta.walk().filter { it.isFile }.map { it.name }.toList())
            assertEquals("$v: the folder of the import", emptyList<String>(), carpeta.list()!!.filter { it.startsWith("import-") })

            ZipFile(tmp.newFile().apply { writeBytes(copia) }).use { zip ->
                val dentro = zip.entries().toList().map { it.name }
                val file = VaultCrypto.decodeFile(zip.getInputStream(zip.getEntry("vault.json")).readBytes().decodeToString())
                val refs = VaultCrypto.read(file, VaultCrypto.unlock(file, MAESTRA.toCharArray())).entries.flatMap { it.attachments }.sortedBy { it.id }
                assertEquals(v, adjuntos.keys.take(cuantos).toSet(), refs.map { it.name }.toSet())
                assertEquals("$v: the marker is not what is broken", "3\n", zip.getInputStream(zip.getEntry("seguridad-backup")).readBytes().decodeToString())
                assertEquals(v, listOf("seguridad-backup", "vault.json") + refs.map { "att/${it.id}.bin" }, dentro)
                val primero = zip.getEntry("att/${refs.first().id}.bin")
                assertThrows(v, ZipException::class.java) { zip.getInputStream(primero).readBytes() }
                val dir = tmp.newFolder()
                for (ref in refs.drop(1)) {
                    File(dir, "${ref.id}.bin").writeBytes(zip.getInputStream(zip.getEntry("att/${ref.id}.bin")).readBytes())
                    assertEquals("$v, ${ref.name}", adjuntos.getValue(ref.name), AttachmentStore(dir).open(ref).decodeToString())
                }
            }
        }
    }

    /** The files are the ones its README says, and nobody has made them again without saying so. */
    @Test
    fun susSumasSonLasDelReadme() {
        val dice = recurso("README.txt").decodeToString()
        for (v in copias + rotas.keys) {
            val suma = MessageDigest.getInstance("SHA-256").digest(recurso(v)).toHexString()
            assertTrue("$v: $suma", "$v: $suma" in dice)
        }
    }

    private companion object {
        /** Invented, and public: the one of `scripts/emulador/subida.sh`. */
        const val MAESTRA = "kaluvo-remit-9402-zendra-tupi"
    }
}
