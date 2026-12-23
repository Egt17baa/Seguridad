// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.pk.Identity
import app.seguridad.crypto.pk.fingerprint
import app.seguridad.crypto.pk.labeled
import app.seguridad.crypto.pk.verify
import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoException
import app.seguridad.nucleo.NucleoNativo
import app.seguridad.nucleo.NucleoPk
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import app.seguridad.oraculo.crypto.pk.Identity as IdentidadDeLa212
import app.seguridad.oraculo.crypto.pk.fingerprint as huellaDeLa212
import app.seguridad.oraculo.crypto.pk.verify as verificaLa212

/**
 * 3.0, parte 2, tarea 2.8: las claves de una identidad, su firma y la huella, en Rust, contra el código de la v2.1.2; y lo
 * que pasa al cerrarla.
 */
class IdentidadRustTest {
    private val etiqueta = "seguridad-text-sig-v1"

    @Before fun conElNucleo() = assertTrue(Nucleo.cargar())

    /** La identidad de [semilla] por el puente, sin pasar por [Identity]: su número y sus claves públicas. */
    private fun <T> porElPuente(semilla: ByteArray, f: (Long, ByteArray, ByteArray) -> T): T {
        val (ed, kem) = ByteArray(32) to ByteArray(1216)
        val id = NucleoPk.identidadNueva(semilla, ed, kem)
        return try {
            f(id, ed, kem)
        } finally {
            NucleoPk.identidadSoltar(id)
        }
    }

    /** 500 semillas: las mismas claves, la misma firma y la misma huella, y cada lado da por buena la firma del otro. */
    @Test fun lasMismasClavesFirmasYHuellas() {
        val azar = SecureRandom.getInstance("SHA1PRNG").apply { setSeed(28L) }
        val semillas = listOf(ByteArray(32), ByteArray(32) { -1 }, ByteArray(32) { it.toByte() }) + List(497) { ByteArray(32).also(azar::nextBytes) }
        for ((i, semilla) in semillas.withIndex()) {
            val antes = semilla.copyOf()
            val datos = ByteArray(i * 41 % 20_000).also(azar::nextBytes)
            IdentidadDeLa212(semilla).use { suya ->
                porElPuente(semilla) { id, ed, kem ->
                    assertArrayEquals("$i, ed", suya.edPublic, ed)
                    assertArrayEquals("$i, kem", suya.kemPublic, kem)
                    assertArrayEquals("$i, firma", suya.sign(etiqueta, datos), NucleoPk.identidadFirmar(id, labeled(etiqueta), datos))
                }
                Identity(semilla).use { mia ->
                    assertArrayEquals("$i, ed", suya.edPublic, mia.edPublic)
                    assertArrayEquals("$i, kem", suya.kemPublic, mia.kemPublic)
                    val firma = mia.sign(etiqueta, datos)
                    assertArrayEquals("$i, firma", suya.sign(etiqueta, datos), firma)
                    assertTrue("$i, la mía en la v2.1.2", verificaLa212(mia.edPublic, etiqueta, datos, firma))
                    assertTrue("$i, la suya aquí", verify(suya.edPublic, etiqueta, datos, firma))
                    assertEquals("$i, huella", huellaDeLa212(suya.edPublic, suya.kemPublic), fingerprint(mia.edPublic, mia.kemPublic))
                    assertEquals("$i, huella por el puente", fingerprint(mia.edPublic, mia.kemPublic), NucleoPk.huella(mia.edPublic, mia.kemPublic).decodeToString())
                }
            }
            assertArrayEquals("$i, la semilla es de quien llama", antes, semilla)
        }
    }

    /** B-2 de la revisión de la 2.8: la copia del mensaje se borra al firmar y al comprobar, y es una sola. */
    @Test fun elMensajeSeBorra() = Identity(ByteArray(32) { 5 }).use { yo ->
        val datos = ByteArray(1024 * 1024) { 7 }
        lateinit var firma: ByteArray
        fun borrados(f: () -> Unit): Long = NucleoNativo.probarBorrados().let { antes ->
            f()
            NucleoNativo.probarBorrados() - antes
        }
        for ((que, n) in listOf("firmar" to borrados { firma = yo.sign(etiqueta, datos) }, "comprobar" to borrados { assertTrue(verify(yo.edPublic, etiqueta, datos, firma)) }))
            assertTrue("$que: $n bytes", n in datos.size..datos.size * 3L / 2)
    }

    /** La huella es la misma con claves cualesquiera, que no tienen por qué ser puntos. */
    @Test fun laHuellaDeCualquierBytes() {
        val azar = SecureRandom.getInstance("SHA1PRNG").apply { setSeed(29L) }
        repeat(2_000) {
            val (ed, kem) = ByteArray(32).also(azar::nextBytes) to ByteArray(1216).also(azar::nextBytes)
            assertEquals(huellaDeLa212(ed, kem), NucleoPk.huella(ed, kem).decodeToString())
        }
    }

    @Test fun cerradaYaNoFirma() {
        val id = Identity(ByteArray(32) { 5 })
        val (ed, kem) = id.edPublic to id.kemPublic
        assertEquals(64, id.sign(etiqueta, ByteArray(3)).size)
        id.close()
        id.close()
        assertEquals("La identidad está cerrada", assertThrows(IllegalStateException::class.java) { id.sign(etiqueta, ByteArray(3)) }.message)
        assertArrayEquals(ed, id.edPublic)
        assertArrayEquals(kem, id.kemPublic)
    }

    /** Por el puente, un número soltado, inventado o el 0 es ARGUMENTO_INVALIDO, y también lo que no mide lo que debe. */
    @Test fun loQueNoValePorElPuente() {
        fun invalido(que: String, f: () -> Unit) = assertEquals(que, Codigo.ARGUMENTO_INVALIDO, assertThrows(que, NucleoException::class.java) { f() }.codigo)
        val soltada = porElPuente(ByteArray(32) { 6 }) { id, _, _ -> id }
        for (id in listOf(soltada, 0L, -1L, Long.MAX_VALUE)) {
            invalido("$id") { NucleoPk.identidadFirmar(id, labeled("a"), ByteArray(1)) }
            NucleoPk.identidadSoltar(id)
        }
        for ((s, e, k) in listOf(Triple(31, 32, 1216), Triple(33, 32, 1216), Triple(0, 32, 1216), Triple(32, 31, 1216), Triple(32, 32, 1215), Triple(32, 33, 1217)))
            invalido("$s, $e, $k") { NucleoPk.identidadNueva(ByteArray(s), ByteArray(e), ByteArray(k)) }
        for ((e, k) in listOf(31 to 1216, 33 to 1215, 32 to 1217, 0 to 0)) invalido("huella, $e, $k") { NucleoPk.huella(ByteArray(e), ByteArray(k)) }
        assertEquals("La semilla de la identidad no es válida", assertThrows(CryptoFailure::class.java) { Identity(ByteArray(31)) }.message)
    }

    /**
     * R16-8: un hilo firma sin parar y otro cierra. Cada firma sale entera y es la de siempre, o sale
     * [IllegalStateException] con su texto: también si el cierre cae entre la comprobación de Kotlin y la llamada (I-3). Las
     * rondas no dejan nada abierto: caben 64, y son más.
     */
    @Test fun cerrarAMitad() {
        val semilla = ByteArray(32) { (it * 3).toByte() }
        val datos = ByteArray(2_000) { it.toByte() }
        val buena = IdentidadDeLa212(semilla).use { it.sign(etiqueta, datos) }
        val medio = AtomicReference<String?>()
        repeat(300) { ronda ->
            val id = Identity(semilla)
            val firmando = CountDownLatch(2)
            val hilos = List(2) {
                thread {
                    try {
                        assertArrayEquals(buena, id.sign(etiqueta, datos))
                        firmando.countDown()
                        while (true) assertArrayEquals(buena, id.sign(etiqueta, datos))
                    } catch (e: IllegalStateException) {
                        if (e.message != "La identidad está cerrada") medio.set("ronda $ronda: $e")
                    } catch (e: Throwable) {
                        medio.set("ronda $ronda: $e")
                    } finally {
                        firmando.countDown()
                    }
                }
            }
            firmando.await()
            if (ronda % 3 == 0) Thread.sleep(0, ronda * 1_000)
            id.close()
            assertThrows(IllegalStateException::class.java) { id.sign(etiqueta, datos) }
            hilos.forEach { it.join(20_000) }
            assertTrue("el hilo acaba", hilos.none { it.isAlive })
            assertEquals(null, medio.get())
        }
    }
}
