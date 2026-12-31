// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import app.seguridad.core.writeTextAtomically
import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.KdfParams
import app.seguridad.nucleo.Sabido
import app.seguridad.oraculo.crypto.KdfParams as OKdfParams
import app.seguridad.oraculo.vault.VaultState as OVaultState
import app.seguridad.oraculo.vault.VaultStore as OVaultStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val DIA = 24 * 60 * 60_000L

/**
 * 3.0, parte 3, tarea 3.7: la matriz de R14-31 del director, contra el almacén y sin la copia de antes de la 3.0: el
 * guardado falla o no; el bloqueo llega antes, durante, después o nunca; y se vuelve a abrir, en el mismo proceso y desde
 * cero. La hereda la 3.13. Reglas que comprueba en cada caso:
 * - el archivo del disco es el de antes, byte a byte, o el nuevo entero;
 * - un cambio que se dio por guardado sigue al reabrir, de las dos maneras; uno que falló no está en el disco;
 * - todo adjunto que nombra el archivo del disco se puede leer.
 */
class MatrizDeGuardadoTest {
    @get:Rule val tmp = TemporaryFolder()

    /** Ningún test deja parada la cola de Gradle. */
    @get:Rule val timeout: org.junit.rules.Timeout = org.junit.rules.Timeout.seconds(120)

    private val master = "maestra-de-prueba-30"
    private val nueva = "otra-maestra-de-prueba"
    private var clock = 1_800_000_000_000L

    /** Corre antes de cada escritura del archivo; lo que lanza es una escritura que falla. */
    private var alGuardar: () -> Unit = {}

    private enum class Bloqueo { NUNCA, ANTES, DURANTE, DESPUES }

    private fun store(dir: File) = VaultStore(
        File(dir, "vault.bin"), Dispatchers.Unconfined, Dispatchers.Unconfined, now = { clock }, kdf = { KdfParams(1024, 1, 1) },
        // El reloj de la papelera ve la bóveda en uso ayer, así que lo caducado se va al abrir.
        trashClockMark = { clock - DIA },
        writeFile = { f, t -> alGuardar(); f.writeTextAtomically(t) },
    )

    private fun nota(id: String) = VaultEntry(id, EntryType.NOTE, "Nota $id", notes = "n $id", createdAt = 0, updatedAt = 0)
    private fun VaultStore.abierta() = state.value as VaultState.Unlocked
    private fun VaultStore.titulos() = abierta().entries.map { it.title }.sorted()
    private fun disco(dir: File) = File(dir, "vault.bin").readBytes()
    private fun adjuntosEnDisco(dir: File) = File(dir, "att").list().orEmpty().toSet()

    /** Una bóveda cerrada con «e1» y su adjunto; [papelera]: «e1» en la papelera desde hace 31 días. */
    private suspend fun boveda(papelera: Boolean = false): File {
        alGuardar = {}
        val dir = tmp.newFolder()
        val s = store(dir).apply { load(); create(master.toCharArray()) }
        s.upsert(nota("e1"))
        s.upsert(nota("e2"))
        assertTrue(s.addAttachment("e1", "adjunto inventado".byteInputStream(), "adjunto.txt"))
        if (papelera) {
            assertEquals(1, s.moveToTrash(setOf("e1")))
            clock += 31 * DIA
        }
        s.lock()
        return dir
    }

    /** Lo que hay en el disco, leído con la clave que da [clave], sin pasar por ningún almacén. */
    private fun datosDelDisco(dir: File, clave: String): VaultData {
        val f = VaultCrypto.decodeFile(File(dir, "vault.bin").readText())
        return VaultCrypto.read(f, VaultCrypto.unlock(f, clave.toCharArray()))
    }

    private fun adjuntosBuenos(que: String, dir: File, clave: String) {
        for (a in datosDelDisco(dir, clave).entries.flatMap { it.attachments }) {
            assertTrue(que, AttachmentStore(File(dir, "att")).open(a).isNotEmpty())
        }
    }

    private suspend fun reabre(s: VaultStore, dir: File, clave: String): List<VaultStore> {
        s.lock()
        s.unlock(clave.toCharArray())
        return listOf(s, store(dir).apply { load(); unlock(clave.toCharArray()) })
    }

    private suspend fun importaElOraculo(copia: ByteArray, clave: String): OVaultState.Unlocked {
        val dir = tmp.newFolder()
        val o = OVaultStore(File(dir, "vault.bin"), Dispatchers.Unconfined, Dispatchers.Unconfined, now = { clock }, kdf = { OKdfParams(1024, 1, 1) })
        o.load()
        o.importReplace(copia.inputStream(), clave.toCharArray())
        return o.state.value as OVaultState.Unlocked
    }

    /** Un cambio del usuario: su nombre, cómo se hace (true: se dio por guardado), los títulos que deja y la maestra de después. */
    private class Cambio(val nombre: String, val titulos: List<String>, val clave: String, val hacer: suspend (VaultStore) -> Boolean)

    @Test fun unCambioQueSeGuardaONoConElBloqueoEnCadaMomento() = runTest {
        val antes = listOf("Nota e1", "Nota e2")
        val cambios = listOf(
            Cambio("nueva entrada", antes + "Nota n1", master) { it.upsert(nota("n1")) },
            Cambio("borrar", listOf("Nota e2"), master) { it.delete("e1", sinceLock = it.lockEpoch) },
            Cambio("adjunto", antes, master) { it.addAttachment("e2", "otro inventado".byteInputStream(), "otro.txt") },
            Cambio("quitar adjunto", antes, master) { s -> s.removeAttachment("e1", s.abiertaOVacia().flatMap { it.attachments }.firstOrNull()?.id.orEmpty(), s.lockEpoch) },
            Cambio("maestra", antes, nueva) { it.changeMaster(nueva.toCharArray()) },
        )
        for (c in cambios) for (falla in listOf<(() -> Throwable)?>(null, { IOException("disco lleno") }, { OutOfMemoryError("test") })) for (b in Bloqueo.entries) {
            val que = "${c.nombre}, falla ${falla?.invoke()}, bloqueo $b"
            val dir = boveda()
            val s = store(dir).apply { load(); unlock(master.toCharArray()) }
            val viejo = disco(dir)
            if (b == Bloqueo.ANTES) s.lock()
            alGuardar = {
                if (b == Bloqueo.DURANTE) s.lock()
                falla?.let { throw it() }
            }
            val hecho = runCatching { c.hacer(s) }
            alGuardar = {}
            if (b == Bloqueo.DESPUES) s.lock()
            val guardado = b != Bloqueo.ANTES && falla == null
            when {
                b == Bloqueo.ANTES -> assertEquals(que, false, hecho.getOrThrow())
                // Tarea 3.2: sin memoria, con la escritura ya empezada, un texto que no dice ni que sí ni que no.
                falla != null && falla() is OutOfMemoryError ->
                    assertEquals(que, Sabido.NO_SE_SABE.frase, (hecho.exceptionOrNull() as? CryptoFailure)?.message)
                falla != null -> assertEquals(que, falla()::class, hecho.exceptionOrNull()?.let { it::class })
                else -> assertEquals(que, true, hecho.getOrThrow())
            }
            if (!guardado) assertArrayEquals(que, viejo, disco(dir)) else assertFalse(que, viejo.contentEquals(disco(dir)))
            // Solo sigue abierta si no se bloqueó y el cambio no era de maestra (que bloquea al guardar).
            val sigue = b == Bloqueo.NUNCA && !(guardado && c.nombre == "maestra")
            assertEquals(que, sigue, s.state.value is VaultState.Unlocked)
            val clave = if (guardado) c.clave else master
            adjuntosBuenos(que, dir, clave)
            for (r in reabre(s, dir, clave)) {
                assertEquals(que, if (guardado) c.titulos else antes, r.titulos())
                val adjuntos = when {
                    !guardado -> 1
                    c.nombre == "adjunto" -> 2
                    c.nombre == "quitar adjunto" -> 0
                    else -> 1 // También «borrar»: va a la papelera con su adjunto.
                }
                assertEquals(que, adjuntos, r.abierta().data.entries.flatMap { it.attachments }.size)
                assertEquals(que, adjuntos, adjuntosEnDisco(dir).size)
            }
            // Y se puede seguir guardando.
            assertTrue(que, s.upsert(nota("z")))
            assertTrue(que, datosDelDisco(dir, clave).entries.any { it.id == "z" })
        }
    }

    private fun VaultStore.abiertaOVacia() = (state.value as? VaultState.Unlocked)?.entries.orEmpty()

    /** El apunte del desbloqueo (la última maestra y la papelera caducada): si falla, abre igual, y no se pierde nada. */
    @Test fun elApunteDelDesbloqueoConElBloqueoEnCadaMomento() = runTest {
        for (huella in listOf(false, true)) for (falla in listOf(false, true)) for (b in listOf(Bloqueo.NUNCA, Bloqueo.DURANTE, Bloqueo.DESPUES)) {
            val que = "huella $huella, falla $falla, bloqueo $b"
            val dir = boveda(papelera = true)
            val s = store(dir).apply { load() }
            if (huella) {
                // Dentro de los 7 días de la maestra: abierta con ella a los 28 y con la huella a los 31.
                clock -= 3 * DIA
                s.unlock(master.toCharArray())
                s.lock()
                clock += 3 * DIA
            }
            val viejo = disco(dir)
            assertEquals(que, 1, adjuntosEnDisco(dir).size)
            alGuardar = {
                if (b == Bloqueo.DURANTE) s.lock()
                if (falla) throw IOException("disco lleno")
            }
            val f = VaultCrypto.decodeFile(File(dir, "vault.bin").readText())
            if (huella) s.unlockWithKey(VaultCrypto.unlock(f, master.toCharArray())) else s.unlock(master.toCharArray())
            alGuardar = {}
            if (b == Bloqueo.DESPUES) s.lock()
            assertEquals(que, b == Bloqueo.NUNCA, s.state.value is VaultState.Unlocked)
            assertEquals(que, falla, viejo.contentEquals(disco(dir)))
            // El archivo del disco nombra el adjunto mientras no se guarde sin él (AU2-1); con la bóveda ya bloqueada nadie
            // recoge, y se va en la apertura siguiente.
            assertEquals(que, if (falla || b == Bloqueo.DURANTE) 1 else 0, adjuntosEnDisco(dir).size)
            adjuntosBuenos(que, dir, master)
            if (b == Bloqueo.NUNCA) {
                // Una copia de ahora es de lo que la bóveda enseña, y se restaura en la 2.1.2.
                val copia = ByteArrayOutputStream()
                assertTrue(que, s.exportBackup(copia))
                val o = importaElOraculo(copia.toByteArray(), master)
                assertEquals(que, listOf("Nota e2"), o.entries.map { it.title })
                assertTrue(que, o.trash.isEmpty())
            }
            for (r in reabre(s, dir, master)) {
                assertEquals(que, listOf("Nota e2"), r.titulos())
                assertTrue(que, r.abierta().trash.isEmpty())
            }
            assertEquals("$que: guardado ya, su adjunto se va", 0, adjuntosEnDisco(dir).size)
        }
    }

    /** Caso 4: un cambio guardado tras un apunte fallido está en memoria y en el disco después de un bloqueo. */
    @Test fun unCambioTrasElApunteFallidoSigueTrasBloquear() = runTest {
        for (como in listOf("cambio", "maestra", "uso")) {
            val dir = boveda(papelera = true)
            val s = store(dir).apply { load() }
            alGuardar = { throw IOException("disco lleno") }
            s.unlock(master.toCharArray())
            alGuardar = {}
            var clave = master
            if (como == "maestra") {
                clave = nueva
                assertTrue(s.changeMaster(clave.toCharArray()))
            } else {
                assertTrue(s.upsert(nota("n1")))
                if (como == "uso") assertTrue(s.markUsed("n1"))
            }
            val guardado = disco(dir).decodeToString()
            s.lock()
            assertEquals("$como: lo que deja un bloqueo es el archivo del disco", guardado, s.exportText())
            // Cambiar la maestra bloquea al guardar, antes de recoger: su adjunto se va en la apertura siguiente.
            assertEquals(como, if (como == "maestra") 1 else 0, adjuntosEnDisco(dir).size)
            val esperado = if (como == "maestra") listOf("Nota e2") else listOf("Nota e2", "Nota n1")
            for (r in reabre(s, dir, clave)) assertEquals(como, esperado, r.titulos())
            assertEquals(como, 0, adjuntosEnDisco(dir).size)
            assertTrue(s.upsert(nota("n2")))
            assertEquals(como, esperado + "Nota n2", store(dir).apply { load(); unlock(clave.toCharArray()) }.titulos())
        }
    }

    /** Un uso que no se guarda no se da por perdido ni cierra la bóveda; sigue en memoria y el siguiente guardado lo lleva. */
    @Test fun unUsoQueNoSeGuardaVaConElSiguienteGuardado() = runTest {
        val dir = boveda()
        val s = store(dir).apply { load(); unlock(master.toCharArray()) }
        val viejo = disco(dir)
        alGuardar = { throw IOException("disco lleno") }
        assertTrue(s.markUsed("e2"))
        alGuardar = {}
        assertArrayEquals(viejo, disco(dir))
        assertNull(datosDelDisco(dir, master).entries.single { it.id == "e2" }.lastUsedAt)
        assertTrue(s.upsert(nota("n1")))
        assertEquals(clock, datosDelDisco(dir, master).entries.single { it.id == "e2" }.lastUsedAt)
    }

    /** Caso 7 (CS-3): una copia que coincide con un bloqueo es buena o no es: nunca un archivo con los adjuntos de otro. */
    @Test fun unaCopiaDuranteElBloqueoEsBuenaONoEs() = runTest {
        for (falla in listOf(false, true)) {
            val dir = boveda(papelera = true)
            val s = store(dir).apply { load() }
            if (falla) alGuardar = { throw IOException("disco lleno") }
            s.unlock(master.toCharArray())
            alGuardar = {}
            val copia = ByteArrayOutputStream()
            var hecha: Boolean? = null
            val mira = launch(Dispatchers.Unconfined) { s.state.collect { if (it is VaultState.Locked && hecha == null) hecha = s.exportBackup(copia) } }
            s.lock()
            mira.cancel()
            assertEquals("bloqueada no hay nada que copiar", false, hecha)
            assertEquals(0, copia.size())
            // Y la de la apertura siguiente es buena.
            s.unlock(master.toCharArray())
            assertTrue(s.exportBackup(copia))
            assertEquals(listOf("Nota e2"), importaElOraculo(copia.toByteArray(), master).entries.map { it.title })
        }
    }

    /** Caso 8: borrar la bóveda tras un apunte fallido no devuelve el archivo viejo. */
    @Test fun borrarTrasElApunteFallidoNoDevuelveElArchivoViejo() = runTest {
        val dir = boveda(papelera = true)
        val s = store(dir).apply { load() }
        alGuardar = { throw IOException("disco lleno") }
        s.unlock(master.toCharArray())
        alGuardar = {}
        assertTrue(s.destroy())
        s.lock()
        assertEquals(VaultState.NoVault, s.state.value)
        assertNull(s.exportText())
        assertFalse(File(dir, "vault.bin").exists())
        s.create(nueva.toCharArray())
        for (r in reabre(s, dir, nueva)) assertTrue(r.abierta().data.entries.isEmpty())
    }
}
