// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import app.seguridad.AppContainer
import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.KdfParams
import app.seguridad.settings.VaultSettings
import app.seguridad.settings.decodeSettings
import app.seguridad.settings.vault
import app.seguridad.settings.withTargetAdded
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.coroutines.CoroutineContext

/**
 * 3.0, parte 3, tarea 3.7 (R46 del director): la 3.0 no sube una bóveda en su sitio. Una de la versión 2 o 3, o que no dice
 * su versión, suelta en el disco no se abre ni se toca; dentro de una copia se sigue leyendo, y queda guardada como v4.
 * Los archivos son los reales de la 1.1 y de la 1.4.3 (`seguridad/README.txt`).
 */
class SinSubidaEnElSitioTest {
    @get:Rule val tmp = TemporaryFolder()

    private val master11 = "maestra-de-prueba"
    private val master143 = "maestra-de-prueba-143"

    /** Cerca de la última maestra del archivo más nuevo. */
    private var clock = 1_800_000_000_000L + 3_600_000L

    /** Cuenta lo que se manda calcular: toda derivación pasa por aquí ([VaultStore] `compute`). */
    private class Calculo : CoroutineDispatcher() {
        val veces = AtomicInteger()
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            veces.incrementAndGet()
            block.run()
        }
    }

    private fun bytes(name: String) = javaClass.getResourceAsStream("/seguridad/$name")!!.use { it.readBytes() }
    private fun texto(name: String) = bytes(name).decodeToString()
    private fun sinVersion(texto: String) = texto.replace(Regex("\"version\":\\d,"), "").also { assertEquals(VaultFile.VERSION_UNKNOWN, VaultCrypto.decodeFile(it).version) }

    private fun store(dir: File, compute: CoroutineDispatcher = Dispatchers.Unconfined) =
        VaultStore(File(dir, "vault.bin"), Dispatchers.Unconfined, compute, now = { clock }, kdf = { KdfParams(1024, 1, 1) })

    private suspend inline fun <reified T : Throwable> falla(block: () -> Unit): T {
        try {
            block()
        } catch (e: Throwable) {
            if (e is T) return e
            throw e
        }
        throw AssertionError("tenía que lanzar ${T::class.simpleName}")
    }

    private suspend fun sueltaNoSeAbreNiSeToca(contenido: String, master: String) {
        val dir = tmp.newFolder()
        val file = File(dir, "vault.bin").apply { writeText(contenido) }
        val antes = file.readBytes()
        val calculo = Calculo()
        val s = store(dir, calculo).apply { load() }
        assertEquals(VaultState.Locked, s.state.value)
        // La huella: ni se ofrece ni se prueba, también con el reloj atrasado o pasados los 7 días; no se desactiva (no es
        // StaleBiometricKey, lo único que la quita) y su clave se borra.
        val hora = clock
        for (t in listOf(hora, 0L, hora + 2 * MASTER_RECHECK_MS)) {
            clock = t
            assertEquals(BiometricRefusal.UNSUPPORTED, s.biometricRefusal)
            assertFalse(s.biometricAllowed)
            val key = VaultCrypto.unlock(VaultCrypto.decodeFile(contenido), master.toCharArray())
            assertEquals(BiometricRefusal.UNSUPPORTED, falla<MasterRequired> { s.unlockWithKey(key) }.reason)
            assertTrue("la clave se borra", key.all { it == 0.toByte() })
        }
        clock = hora
        // La maestra, buena o mala: el mismo texto, sin derivar nada.
        for (m in listOf(master, "otra-maestra-cualquiera")) assertEquals(NOT_A_VAULT, falla<CryptoFailure> { s.unlock(m.toCharArray()) }.message)
        assertEquals("ninguna derivación", 0, calculo.veces.get())
        assertEquals(VaultState.Locked, s.state.value)
        assertArrayEquals(antes, file.readBytes())
        assertEquals("nada más en la carpeta", listOf("vault.bin"), dir.list()!!.toList())
        // Borrarla sigue igual: se comprueba su maestra.
        assertEquals("", s.checkMasterToDelete(master.toCharArray()))
        falla<CryptoFailure> { s.checkMasterToDelete("otra-maestra-cualquiera".toCharArray()) }
        assertArrayEquals(antes, file.readBytes())
    }

    @Test fun unaV2SueltaNoSeAbreNiSeToca() = runTest { sueltaNoSeAbreNiSeToca(texto("vault-1.1.json"), master11) }

    @Test fun unaV3SueltaTampoco() = runTest { sueltaNoSeAbreNiSeToca(texto("vault-1.4.3.json"), master143) }

    @Test fun sinVersionTampoco() = runTest {
        sueltaNoSeAbreNiSeToca(sinVersion(texto("vault-1.1.json")), master11)
        sueltaNoSeAbreNiSeToca(sinVersion(texto("vault-1.4.3.json")), master143)
    }

    /** La copia real de la 1.1, con su `vault.json` cambiado por [cambio]. */
    private fun copia11(cambio: (String) -> String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            ZipInputStream(ByteArrayInputStream(bytes("backup-1.1.sgbak"))).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    val b = z.readBytes()
                    zip.putNextEntry(ZipEntry(e.name))
                    zip.write(if (e.name == BACKUP_VAULT) cambio(b.decodeToString()).toByteArray() else b)
                    zip.closeEntry()
                }
            }
        }
        return out.toByteArray()
    }

    /** La red de la tarea: verde antes y después. */
    @Test fun importarUnaV2OV3GuardaV4() = runTest {
        suspend fun queda(que: String, master: String, titulos: List<String>, adjunto: Boolean, importar: suspend (VaultStore) -> Unit) {
            for (sobreOtra in listOf(false, true)) {
                val dir = tmp.newFolder()
                val s = store(dir).apply { load() }
                if (sobreOtra) s.create("otra-maestra-cualquiera".toCharArray())
                importar(s)
                assertEquals(que, VaultFile.VERSION, VaultCrypto.decodeFile(File(dir, "vault.bin").readText()).version)
                // Bloqueada y abierta, y desde cero, como al reiniciar la app.
                s.lock()
                s.unlock(master.toCharArray())
                for (abierta in listOf(s, store(dir).apply { load(); unlock(master.toCharArray()) })) {
                    val entradas = (abierta.state.value as VaultState.Unlocked).entries
                    assertEquals(que, titulos, entradas.map { it.title })
                    if (adjunto) assertEquals(que, "hola", abierta.openAttachment(entradas[0].id, entradas[0].attachments.single().id)!!.decodeToString())
                }
            }
        }
        val de11 = listOf("Banco", "Correo")
        val de143 = listOf("Cartera de prueba", "Correo de ejemplo", "Foro de ejemplo", "Nota de prueba")
        queda("copia de la 1.1", master11, de11, true) { it.importReplace(ByteArrayInputStream(bytes("backup-1.1.sgbak")), master11.toCharArray()) }
        val copiaSinVersion = copia11(::sinVersion)
        queda("copia de la 1.1 sin versión", master11, de11, true) { it.importReplace(ByteArrayInputStream(copiaSinVersion), master11.toCharArray()) }
        for ((que, t) in listOf("1.4.3" to texto("vault-1.4.3.json"), "1.4.3 sin versión" to sinVersion(texto("vault-1.4.3.json")))) {
            queda("texto de la $que", master143, de143, false) { it.importReplace(t, master143.toCharArray()) }
            val copia = ByteArrayOutputStream().also { writeBackup(it, t, emptyMap()) }.toByteArray()
            queda("copia de la $que", master143, de143, false) { it.importReplace(ByteArrayInputStream(copia), master143.toCharArray()) }
        }
    }

    /** Una carpeta de copias en memoria; el id de cada archivo es su nombre. */
    private class Carpeta : BackupTarget {
        val archivos = java.util.Collections.synchronizedMap(LinkedHashMap<String, ByteArray>())
        override suspend fun create(name: String): BackupFile = object : BackupFile {
            private var nombre = name.also { archivos[it] = ByteArray(0) }
            override val id: String get() = nombre
            override suspend fun write(writer: suspend (OutputStream) -> Unit) {
                val out = ByteArrayOutputStream()
                writer(out)
                archivos[nombre] = out.toByteArray()
            }
            override fun rename(to: String) {
                archivos[to] = archivos.remove(nombre)!!
                nombre = to
            }
            override fun delete() {
                archivos.remove(nombre)
            }
        }
        override fun list(prefix: String) = synchronized(archivos) { archivos.keys.filter { it.startsWith(prefix) }.map { BackupEntry(it, it) } }
        override fun delete(id: String) {
            archivos.remove(id)
        }
    }

    /**
     * Lo que hace cierto «nunca otros archivos de la carpeta» (Abogado, §5): con la app entera y una carpeta donde ya hay
     * copias de antes de la 2.0 y de la 3.0, la lista propia nunca las lleva, no se escribe ninguna y ninguna se borra.
     */
    @Test fun laListaPropiaNoTieneCopiasDeAntesDeLa20NiDeLa30() = runTest {
        // Cada bóveda suelta con su copia, de donde salen sus adjuntos; la de la 1.4.3 no tiene ninguno.
        val casos = listOf(
            Triple("vault-1.1.json", bytes("backup-1.1.sgbak"), master11),
            Triple("vault-1.4.3.json", ByteArrayOutputStream().also { writeBackup(it, texto("vault-1.4.3.json"), emptyMap()) }.toByteArray(), master143),
            Triple("vault-2.1.2.json", bytes("backup-2.1.2.sgbak"), "maestra-de-prueba-212"),
        )
        for ((suelta, copia, master) in casos) {
            val carpeta = Carpeta()
            val deAntes = listOf("seguridad-antes-de-2-0-20261112-100000.sgbak", "seguridad-antes-de-3-0-20261222-100000.sgbak")
            deAntes.forEach { carpeta.archivos[it] = byteArrayOf(1) }
            val c = AppContainer(tmp.newFolder(), tmp.newFolder(), appVersion = "test", appScope = backgroundScope, backupFolder = { carpeta })
            c.settings.load()
            c.settings.updateVault(PRIMARY_VAULT_ID) { it.withTargetAdded("content://carpeta", BackupSchedule.ON_CHANGE, 5) }
            val dir = c.registry.dirOf(PRIMARY_VAULT_ID).apply { mkdirs() }
            File(dir, "vault.bin").writeText(texto(suelta))
            ZipInputStream(ByteArrayInputStream(copia)).use { z ->
                generateSequence { z.nextEntry }.filter { it.name.startsWith("att/") }.forEach { e -> File(dir, e.name).apply { parentFile!!.mkdirs() }.writeBytes(z.readBytes()) }
            }
            fun apuntadas() = c.settings.settings.value.vault(PRIMARY_VAULT_ID).targets.flatMap { it.copies + it.importCopies }
            fun comprueba(cuando: String) {
                assertEquals("$suelta, $cuando", emptyList<String>(), apuntadas().filter { "antes-de-2-0" in it || "antes-de-3-0" in it })
                assertEquals("$suelta, $cuando", deAntes, carpeta.archivos.keys.filter { "antes-de-2-0" in it || "antes-de-3-0" in it })
            }
            c.vault.load()
            try {
                c.vault.unlock(master.toCharArray())
            } catch (e: CryptoFailure) {
                assertEquals(NOT_A_VAULT, e.message)
            }
            comprueba("al abrir")
            if (c.vault.state.value !is VaultState.Unlocked) {
                c.vault.destroy()
                c.vault.importReplace(ByteArrayInputStream(copia), master.toCharArray())
            }
            assertTrue(c.autoBackup.copyBeforeImport() is CopyResult.Saved)
            assertTrue("se apunta la de antes de importar", apuntadas().any { it.startsWith(IMPORT_COPY_PREFIX) })
            comprueba("tras la copia de antes de importar")
            c.autoBackup.replaceOldCopies()
            comprueba("tras borrar las de antes")
        }
    }

    /** `copiaAntesDe30` ya no existe: unos ajustes que lo traigan se leen igual, con lo demás en su sitio. */
    @Test fun unosAjustesConLaMarcaDeLaCopiaSeLeen() {
        val leidos = decodeSettings("""{"perVault":{"principal":{"copiaAntesDe30":true,"targets":[]}}}""")
        assertEquals(mapOf("principal" to VaultSettings()), leidos.perVault)
    }
}
