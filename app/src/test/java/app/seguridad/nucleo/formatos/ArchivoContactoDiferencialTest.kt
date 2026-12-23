// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.pk.Card
import app.seguridad.crypto.pk.IdentidadesDePrueba
import app.seguridad.crypto.pk.Identity
import app.seguridad.crypto.pk.NOT_FOR_ME
import app.seguridad.crypto.pk.decryptFileFor
import app.seguridad.crypto.pk.encryptFileFor
import app.seguridad.crypto.pk.encryptFileForNameBytes
import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoException
import app.seguridad.nucleo.NucleoFormatos
import app.seguridad.nucleo.NucleoPk
import app.seguridad.vault.decryptReceivedFileToTemp
import app.seguridad.vault.newIdentityEntry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.CancellationException
import kotlin.random.Random
import app.seguridad.oraculo.crypto.pk.Card as TarjetaLa212
import app.seguridad.oraculo.crypto.pk.Identity as IdentidadLa212
import app.seguridad.oraculo.crypto.pk.decryptFileFor as abreLa212
import app.seguridad.oraculo.crypto.pk.encryptFileFor as cifraLa212
import app.seguridad.oraculo.crypto.pk.encryptFileForNameBytes as cifraConNombreLa212
import app.seguridad.oraculo.crypto.pk.hpkeSuite as hpkeLa212

/**
 * 3.0, parte 2, tarea 2.12: el archivo para un contacto en el núcleo contra la v2.1.2. Con el mismo azar sale lo mismo, byte a
 * byte, y cada lado abre y rechaza lo del otro. Los errores de dentro, en su orden, y los registros cambiados, en
 * `CaracterizacionTest.archivoParaContacto`; un fallo de la entrada o de la salida, en `EfectosDeFlujoTest`; los guardados, en
 * `DatosFijosTest`.
 */
class ArchivoContactoDiferencialTest {
    @get:Rule val ids = IdentidadesDePrueba()
    @get:Rule val carpeta = TemporaryFolder()

    private val ikm = ByteArray(64) { (it * 7).toByte() }
    private val prefijo = ByteArray(7) { (it + 9).toByte() }

    @Before fun conElNucleo() = assertTrue(Nucleo.cargar())

    private fun semilla(n: Int) = ByteArray(32) { (it * 5 + n).toByte() }
    private fun Identity.tarjeta() = Card(edPublic, kemPublic, "x")
    private fun Card.deLa212() = TarjetaLa212(edPublic, kemPublic, name)

    /** Cómo acaba y todo lo que ha salido, también si acaba mal. */
    private data class Final(val como: Desenlace, val escrito: String)

    private fun final(salida: Salida = Salida(), f: (Salida) -> Any?): Final = desenlace { f(salida) }.let { Final(it, resumen(salida.toByteArray())) }

    private fun abre(entra: InputStream, yo: Identity, salida: Salida = Salida()) =
        final(salida) { decryptFileFor(entra, it, yo).run { "$name ${senderEd?.toHexString()}" } }

    private fun abre(entra: InputStream, yo: IdentidadLa212, salida: Salida = Salida()) =
        final(salida) { abreLa212(entra, it, yo).run { "$name ${senderEd?.toHexString()}" } }

    private fun cifra(claro: ByteArray, para: Identity, de: Identity?, nombre: String = "a.txt") =
        Salida().also { encryptFileFor(Entrada(claro), it, nombre, para.tarjeta(), de, ikm, prefijo) }.toByteArray()

    /** Con y sin firma, de los tamaños de alrededor de cada registro y de otros cualesquiera, y leídos a trozos. */
    @Test fun enLasDosDirecciones() {
        val azar = Random(212)
        val gente = List(4) { ids.de(semilla(it)) }
        val tamanos = listOf(0, 1, 15, 16, 17, 63, 64, 65, 79, 80, 81) + (1..3).flatMap { listOf(it * REGISTRO - 1, it * REGISTRO, it * REGISTRO + 1, it * REGISTRO + 80) } + List(30) { azar.nextInt(4 * REGISTRO) }
        for ((i, n) in tamanos.withIndex()) for (firma in listOf(true, false)) {
            val (de, para) = gente.shuffled(azar)
            val claro = azar.nextBytes(n)
            val (ikmE, pre) = azar.nextBytes(64) to azar.nextBytes(7)
            val nombre = listOf("informe ñ.txt", "", "🔐".repeat(100), "../x")[i % 4]
            val trozo = listOf(1_000, REGISTRO, 100_000)[i % 3]
            val la212 = Salida().also { cifraLa212(Entrada(claro, trozo = trozo), it, nombre, para.tarjeta().deLa212(), if (firma) ids.oraculoDe(de) else null, ikmE, pre) }.toByteArray()
            val hoy = Salida().also { encryptFileFor(Entrada(claro, trozo = trozo), it, nombre, para.tarjeta(), if (firma) de else null, ikmE, pre) }.toByteArray()
            assertTrue("$n, $firma", la212.contentEquals(hoy))
            val sale = abre(Entrada(la212, trozo = trozo), para)
            assertEquals("$n, $firma", sale, abre(Entrada(hoy, trozo = trozo), ids.oraculoDe(para)))
            assertEquals("$n, $firma", resumen(claro), sale.escrito)
            assertTrue("$n, $firma", (sale.como as Desenlace.Bien).v.toString().endsWith(" " + if (firma) de.edPublic.toHexString() else "null"))
            assertEquals("$n, $firma", Final(Desenlace.Mal("CryptoFailure", NOT_FOR_ME), resumen(ByteArray(0))), abre(Entrada(hoy), de))
        }
    }

    /**
     * Un registro cualquiera cambiado, cortado, quitado o repetido, y la firma de otro archivo: el mismo error que la v2.1.2 y lo mismo
     * escrito hasta ahí. Si es la firma, el archivo entero está ya en la salida: por eso quien llama la borra ([nadaQuedaAMedias]).
     */
    @Test fun cambiados() {
        val azar = Random(2_120)
        val (yo, para) = ids.de(semilla(1)) to ids.de(semilla(2))
        val vistos = mutableSetOf<Desenlace>()
        for (de in listOf(yo, null)) for (n in listOf(0, 90, REGISTRO, 2 * REGISTRO + 90)) {
            val f = cifra(azar.nextBytes(n), para, de)
            val fin = 16 + if (de == null) 0 else 64
            val otro = cifra(azar.nextBytes(n), para, de)
            val casos = List(60) { f.con(azar.nextInt(f.size).let { i -> i to f[i] + 1 + azar.nextInt(255) }) } +
                List(40) { f.copyOf(azar.nextInt(f.size)) } +
                listOf(f.copyOf(f.size - fin), f + f.copyOfRange(f.size - fin, f.size), f + f, f.copyOf(f.size - fin) + otro.copyOfRange(otro.size - fin, otro.size))
            for ((i, malo) in casos.withIndex()) {
                val la212 = abre(Entrada(malo), ids.oraculoDe(para))
                assertEquals("$n bytes, caso $i", la212, abre(Entrada(malo), para))
                vistos += la212.como
            }
        }
        val firmaDeOtro = "La firma del archivo no es válida"
        assertTrue(vistos.any { it == Desenlace.Mal("CryptoFailure", firmaDeOtro) }) // el final de otro con la misma clave y los mismos nonces
        assertTrue(vistos.any { it == Desenlace.Mal("CryptoFailure", NOT_FOR_ME) })
        assertTrue(vistos.any { it == Desenlace.Mal("CryptoFailure", "El archivo está dañado o incompleto") })
    }

    /** Lo descifrado se escribe en un temporal propio de quien llama: con la firma mala, el final quitado o un disco que falla, no queda. */
    @Test fun nadaQuedaAMedias() {
        val (yo, para) = ids.de(semilla(1)) to ids.de(semilla(2))
        val claro = ByteArray(3 * REGISTRO + 5) { it.toByte() }
        val f = cifra(claro, para, yo)
        val otro = cifra(claro.con(0 to 1), para, yo)
        val cache = carpeta.newFolder()
        val entradas = listOf(newIdentityEntry(0).copy(identitySeed = Base64.getEncoder().encodeToString(semilla(2))))
        fun quedan() = cache.walk().filter { it.isFile }.toList()
        val malos = listOf(f.copyOf(f.size - 80) + otro.copyOfRange(otro.size - 80, otro.size), f.copyOf(f.size - 80), f.copyOf(f.size - 1))
        for ((i, malo) in malos.withIndex()) {
            // Control: lo que llega a la salida antes del error.
            assertEquals("$i", listOf(claro.size, 2 * REGISTRO, 3 * REGISTRO)[i], Salida().also { s -> assertThrows(CryptoFailure::class.java) { decryptFileFor(Entrada(malo), s, para) } }.size())
            assertThrows("$i", CryptoFailure::class.java) { decryptReceivedFileToTemp(cache, Entrada(malo), entradas) }
            assertEquals("$i", emptyList<Any>(), quedan())
        }
        val rota = IOException("fuera")
        assertSame(rota, assertThrows(IOException::class.java) { decryptReceivedFileToTemp(cache, Entrada(f, f.size - 90, rota), entradas) })
        assertEquals(emptyList<Any>(), quedan())
        decryptReceivedFileToTemp(cache, Entrada(f), entradas)
        assertTrue(quedan().single().readBytes().contentEquals(claro))
    }

    /**
     * R17-1: los 7 puntos de orden pequeño de X25519, con el bit alto a 0 y a 1, en una tarjeta hecha a mano. No se cifra para ellos y no se
     * escribe nada. Control: sin el sondeo de `ClaveDestinatario::leer`, el núcleo cifra para los 14 y esto falla.
     */
    @Test fun noSeCifraParaUnaClaveMala() {
        val yo = ids.de(semilla(3))
        val lineas = requireNotNull(javaClass.getResource("/vectors/xwing-entradas-malas.txt")).readText().lines()
        val bajos = lineas.filter { it.startsWith("clave-x25519-bajo-") }.map { l -> l.split(' ')[3].let { it.substringBefore(':').toInt() to it.substringAfter(':').hexToByteArray() } }
        assertEquals(14, bajos.size)
        val claves = bajos.map { (en, v) -> yo.kemPublic.con(en, v) } + listOf(ByteArray(1216) { -1 }, ByteArray(1215), ByteArray(1217), ByteArray(0))
        val mal = Final(Desenlace.Mal("CryptoFailure", "No se ha podido cifrar el archivo para este contacto"), resumen(ByteArray(0)))
        for ((i, kem) in claves.withIndex()) for (de in listOf(null, yo)) {
            val tarjeta = yo.tarjeta().copy(kemPublic = kem)
            assertEquals("$i", mal, final { cifraLa212(Entrada(ByteArray(9)), it, "a", tarjeta.deLa212(), de?.let { ids.oraculoDe(it) }, ikm, prefijo) })
            assertEquals("$i", mal, final { encryptFileFor(Entrada(ByteArray(9)), it, "a", tarjeta, de, ikm, prefijo) })
        }
        for ((i, p) in listOf(ikm.copyOf(63) to prefijo, ikm to prefijo.copyOf(6), ikm to prefijo.copyOf(8)).withIndex()) {
            assertEquals("$i", mal, final { encryptFileFor(Entrada(ByteArray(9)), it, "a", yo.tarjeta(), null, p.first, p.second) })
        }
    }

    /** Las 253 encapsulaciones de `xwing-entradas-malas.txt`, con un registro 0 que abre si sale el mismo secreto que en la v2.1.2, y sin él. */
    @Test fun encapsulacionesMalas() {
        val lineas = requireNotNull(javaClass.getResource("/vectors/xwing-entradas-malas.txt")).readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split(' ') }
        val buena = lineas.single { it[0] == "base" && it[1] == "enc" }[2].hexToByteArray()
        val yo = ids.de(semilla(4))
        val h = hpkeLa212()
        val par = ids.oraculoDe(yo).kemKeyPair()
        var malas = 0
        var buenas = 0
        for ((nombre, tipo, _, cambio) in lineas.filter { it[0] != "base" }) {
            if (tipo != "enc" || cambio.startsWith("largo:")) continue
            val enc = if (cambio == "=") buena else buena.con(cambio.substringBefore(':').toInt(), cambio.substringAfter(':').hexToByteArray())
            val cabeza = byteArrayOf(0x53, 0x47, 2, 3, 1) + enc + prefijo
            val clave = runCatching { h.setupBaseR(enc, par, "seguridad-file-v1".toByteArray()).export("seguridad-file-key-v1".toByteArray(), 32) }.getOrNull()
            val f = if (clave == null) cabeza + ByteArray(60) else {
                val cero = chacha(clave, prefijo + byteArrayOf(0, 0, 0, 0, 0), cabeza, "\u0000a".toByteArray())
                cabeza + byteArrayOf(0, cero.size.toByte()) + cero + chacha(clave, prefijo + byteArrayOf(0, 0, 0, 1, 1), cabeza, ByteArray(0))
            }
            val hoy = abre(Entrada(f), yo)
            assertEquals(nombre, if (clave == null) Desenlace.Mal("CryptoFailure", NOT_FOR_ME) else Desenlace.Bien("a null"), hoy.como)
            // Y cortado después de la cabecera: si la encapsulación no se admite, se dice antes.
            for (n in listOf(f.size, 1132, 1133, 1140)) assertEquals("$nombre, $n", abre(Entrada(f.copyOf(n)), ids.oraculoDe(yo)), abre(Entrada(f.copyOf(n)), yo))
            if (clave == null) malas++ else buenas++
        }
        assertEquals(14 to 236, malas to buenas)
    }

    private fun chacha(clave: ByteArray, nonce: ByteArray, aad: ByteArray, claro: ByteArray): ByteArray =
        app.seguridad.oraculo.crypto.aead(app.seguridad.oraculo.crypto.Aead.CHACHA20_POLY1305, true, clave, nonce, aad, claro)

    /**
     * Uno, dos y tres fallos a la vez (la entrada, la salida y los datos): el mismo error y lo mismo leído y escrito que la v2.1.2, y el error de un
     * flujo es el suyo, sin envolver.
     */
    @Test fun variosFallos() {
        val (yo, para) = ids.de(semilla(1)) to ids.de(semilla(2))
        val claro = ByteArray(2 * REGISTRO + 50) { (it * 31).toByte() }
        for (de in listOf(yo, null)) {
            val f = cifra(claro, para, de)
            val cero = 1134 + 1 + (if (de == null) 0 else 32) + 5 + 16
            val alAbrir = listOf(null, 3, 600, 1133, 1140, cero + 7, cero + SELLADO, cero + SELLADO + 7, f.size - 90, f.size - 1, f.size)
            val alEscribir = listOf(null, 0, 7, REGISTRO, REGISTRO + 7, 2 * REGISTRO + 49)
            for (entra in alAbrir) for (sale in alEscribir) for (datos in alAbrir) {
                val malo = if (datos == null || datos == f.size) f else f.con(datos to f[datos] + 1)
                fun lado(abrir: (Entrada, Salida) -> Final): Triple<Final, List<Int>, List<Int>> {
                    val e = Entrada(malo, entra ?: Int.MAX_VALUE, IOException("la entrada"))
                    val s = Salida(sale ?: Int.MAX_VALUE, IOException("la salida"))
                    return Triple(abrir(e, s), s.vaciada.toList(), listOf(e.leidos, e.cerrada, s.cerrada))
                }
                assertEquals("abrir: $entra, $sale, $datos", lado { e, s -> abre(e, ids.oraculoDe(para), s) }, lado { e, s -> abre(e, para, s) })
            }
            for (entra in listOf(null, 0, 7, REGISTRO, REGISTRO + 7, claro.size)) for (sale in listOf(null, 0, 1131, 1132, 1133, 1134, cero, cero + 7, cero + SELLADO, f.size - 90, f.size - 1)) {
                fun lado(cifrar: (InputStream, OutputStream) -> Unit): Triple<Final, List<Int>, Int> {
                    val e = Entrada(claro, entra ?: Int.MAX_VALUE, IOException("la entrada"))
                    val s = Salida(sale ?: Int.MAX_VALUE, IOException("la salida"))
                    return Triple(final(s) { cifrar(e, it) }, s.vaciada.toList(), e.leidos)
                }
                assertEquals(
                    "cifrar: $entra, $sale",
                    lado { e, s -> cifraLa212(e, s, "a.txt", para.tarjeta().deLa212(), de?.let { ids.oraculoDe(it) }, ikm, prefijo) },
                    lado { e, s -> encryptFileFor(e, s, "a.txt", para.tarjeta(), de, ikm, prefijo) },
                )
            }
        }
    }

    /**
     * R23-1, como `FlujoDiferencialTest.unoDosYTresFallos` y con más de un registro: la entrada, la salida, vaciarla, un bit y el largo, de
     * uno a tres a la vez, con y sin firma. El mismo error (y la misma excepción, no una copia), la misma salida a medias, lo mismo leído, y no se cierra nada.
     */
    @Test fun unoDosYTresFallos() {
        val azar = Random(2_123)
        val (yo, para) = ids.de(semilla(1)) to ids.de(semilla(2))
        val archivos = listOf(yo, null).flatMap { de ->
            listOf(5, REGISTRO, 2 * REGISTRO + 1, 4 * REGISTRO, 4 * REGISTRO + 9).map { n -> azar.nextBytes(n).let { Triple(de, it, cifra(it, para, de)) } }
        }
        val lanza = listOf<(String) -> Exception>(::IOException, ::EOFException, ::IllegalStateException, ::CancellationException)
        val distintos = java.util.TreeMap<String, Int>()
        val conFallo = java.util.TreeMap<String, Int>()
        for (vuelta in 0 until 900) {
            val fallos = vuelta % 3 + 1
            val abre = azar.nextBoolean()
            val (de, claro, cifrado) = archivos[azar.nextInt(archivos.size)]
            var entra = if (abre) cifrado else claro
            var entradaFalla: Pair<Int, Exception>? = null
            var salidaFalla: Pair<Int, Exception>? = null
            var alVaciar: Exception? = null
            fun sitio(n: Int) = if (azar.nextBoolean()) azar.nextInt(n + 1) else (azar.nextInt(n / REGISTRO + 1) * SELLADO + 1134 + azar.nextInt(120)).coerceAtMost(n)
            val cuales = (if (abre) listOf(0, 1, 2, 3, 4) else listOf(0, 1, 2)).shuffled(azar).take(fallos)
            for (c in cuales.sortedDescending()) when (c) {
                0 -> entradaFalla = sitio(entra.size) to lanza[azar.nextInt(4)]("la entrada")
                1 -> salidaFalla = sitio(if (abre) claro.size else cifrado.size) to lanza[azar.nextInt(4)]("la salida")
                2 -> alVaciar = lanza[azar.nextInt(4)]("al vaciar")
                3 -> entra = sitio(entra.size - 1).let { i -> entra.con(i to (entra[i].toInt() xor (1 shl azar.nextInt(8)))) }
                4 -> entra = if (azar.nextBoolean()) entra.copyOf(sitio(entra.size)) else entra + ByteArray(1 + azar.nextInt(2 * SELLADO))
            }
            val trozo = listOf(1000, 40_000, Int.MAX_VALUE)[azar.nextInt(3)]
            val puestas = listOfNotNull(entradaFalla?.second, salidaFalla?.second, alVaciar)
            fun lado(hacer: (InputStream, OutputStream) -> Any?): Triple<Final, List<Int>, Pair<Int, Int>> {
                val salida = object : Salida(salidaFalla?.first ?: Int.MAX_VALUE, salidaFalla?.second) {
                    override fun flush() { super.flush(); alVaciar?.let { throw it } }
                }
                val entrada = Entrada(entra, entradaFalla?.first ?: Int.MAX_VALUE, entradaFalla?.second, trozo)
                var cual = -1
                val fin = final(salida) { try { hacer(entrada, it) } catch (e: Throwable) { cual = puestas.indexOfFirst { p -> p === e }; throw e } }
                assertEquals("no se cierra nada", 0 to 0, entrada.cerrada to salida.cerrada)
                return Triple(fin, salida.vaciada.toList(), cual to entrada.leidos)
            }
            val vieja = lado { e, s ->
                if (abre) abreLa212(e, s, ids.oraculoDe(para)).run { "$name ${senderEd?.toHexString()}" }
                else cifraLa212(e, s, "a.txt", para.tarjeta().deLa212(), de?.let { ids.oraculoDe(it) }, ikm, prefijo)
            }
            val nueva = lado { e, s ->
                if (abre) decryptFileFor(e, s, para).run { "$name ${senderEd?.toHexString()}" }
                else encryptFileFor(e, s, "a.txt", para.tarjeta(), de, ikm, prefijo)
            }
            val que = "$fallos fallos, ${if (abre) "abrir" else "cifrar"}, ${if (de == null) "sin firma" else "con firma"}"
            if (vieja.first.como is Desenlace.Mal) conFallo.merge(que, 1, Int::plus)
            if (vieja != nueva) distintos.merge(que, 1, Int::plus)
        }
        assertEquals("frente a la 2.1.2", emptyMap<String, Int>(), distintos)
        assertTrue("fallan de verdad: $conFallo", conFallo.size == 12 && conFallo.values.all { it > 30 })
    }

    /** Un nombre que no cabe en el registro 0 no llega al núcleo: el error de la 2.1.2, y no se escribe nada. */
    @Test fun elNombreTieneTope() {
        val para = ids.de(semilla(2))
        for (n in listOf(1024, 1025, 70_000)) {
            val la212 = final { cifraConNombreLa212(Entrada(ByteArray(9)), it, ByteArray(n) { 97 }, para.tarjeta().deLa212(), null, ikm, prefijo) }
            assertEquals("$n", la212, final { encryptFileForNameBytes(Entrada(ByteArray(9)), it, ByteArray(n) { 97 }, para.tarjeta(), null, ikm, prefijo) })
            assertEquals("$n", n > 1024, la212.como is Desenlace.Mal)
        }
    }

    /** Cerrada antes, no se escribe nada, como en la v2.1.2. Cerrada a mitad, el núcleo ya no la tiene y no puede firmar: no hay archivo. */
    @Test fun laIdentidadCerrada() {
        val (yo, para) = ids.de(semilla(5)) to ids.de(semilla(6))
        val f = cifra(ByteArray(9), yo, null)
        val aMitad = object : InputStream() {
            override fun read() = -1
            override fun read(b: ByteArray, off: Int, len: Int): Int { yo.close(); return -1 }
        }
        val cerrada = Desenlace.Mal("IllegalStateException", "La identidad está cerrada")
        val cortado = Salida()
        assertEquals(cerrada, final(cortado) { encryptFileFor(aMitad, it, "a", para.tarjeta(), yo, ikm, prefijo) }.como)
        assertEquals("sin el registro final", 1134 + 1 + 32 + 1 + 16, cortado.size())
        assertEquals(emptyList<Int>(), cortado.vaciada)
        val la212 = ids.oraculoDe(yo).also { it.close() }
        val nada = Final(cerrada, resumen(ByteArray(0)))
        assertEquals(nada, final { cifraLa212(Entrada(ByteArray(9)), it, "a", para.tarjeta().deLa212(), la212, ikm, prefijo) })
        assertEquals(nada, final { encryptFileFor(Entrada(ByteArray(9)), it, "a", para.tarjeta(), yo, ikm, prefijo) })
        for (n in listOf(f.size, 1132)) {
            assertEquals("$n", nada, abre(Entrada(f.copyOf(n)), la212))
            assertEquals("$n", nada, abre(Entrada(f.copyOf(n)), yo))
        }
        // Lo que está mal en el principio se dice antes.
        for (n in listOf(0, 5, 1131)) assertEquals("$n", abre(Entrada(f.copyOf(n)), la212), abre(Entrada(f.copyOf(n)), yo))
    }

    /**
     * Lo que queda en claro en los arrays de Kotlin se pone a cero, acabe bien o mal: la semilla efímera, el nombre y el búfer de los
     * registros, que se ven aquí porque pasan por el azar y por los flujos de quien llama. El registro 0 abierto y las claves del núcleo, en
     * `NucleoFuenteTest.loDeLosContactosSeBorra`.
     */
    @Test fun loQueSeBorra() {
        val (yo, para) = ids.de(semilla(1)) to ids.de(semilla(2))
        val claro = ByteArray(REGISTRO + 90) { (it % 250 + 1).toByte() }
        val f = cifra(claro, para, yo)
        val otro = cifra(claro.con(0 to 9), para, yo)
        val vistos = mutableListOf<ByteArray>()
        val azar = object : SecureRandom() {
            override fun nextBytes(bytes: ByteArray) { bytes.fill(5); if (bytes.size == 64) vistos += bytes }
        }
        /** Un flujo que se queda con el array que le dan, y falla tras [bien] veces. */
        fun entra(datos: ByteArray, bien: Int) = object : InputStream() {
            val dentro = Entrada(datos)
            var van = 0
            override fun read() = error("no se usa")
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (b.size >= REGISTRO) { vistos += b; if (van++ == bien) throw IOException("la entrada") }
                return dentro.read(b, off, len)
            }
        }
        fun sale(bien: Int) = object : OutputStream() {
            var van = 0
            override fun write(b: Int) = error("no se usa")
            override fun write(b: ByteArray, off: Int, len: Int) {
                if (b.size >= REGISTRO) { vistos += b; if (van++ == bien) throw IOException("la salida") }
            }
        }
        val nunca = Int.MAX_VALUE
        for ((i, fallos) in listOf(nunca to nunca, 1 to nunca, nunca to 0, nunca to 1).withIndex()) {
            fun mira(que: String, cuantos: Int, hacer: () -> Unit) {
                vistos.clear()
                assertEquals("$que, $i", i == 0 && "mala" !in que, runCatching(hacer).isSuccess)
                assertTrue("$que, $i", vistos.distinctBy { System.identityHashCode(it) }.size >= cuantos)
                for (b in vistos) assertTrue("$que, $i: ${b.size} bytes", b.all { it == 0.toByte() })
            }
            for (de in listOf(yo, null)) mira("cifrar", 2) { encryptFileFor(entra(claro, fallos.first), sale(fallos.second), "a.txt", para.tarjeta(), de, azar) }
            mira("abrir", 1) { decryptFileFor(entra(f, fallos.first), sale(fallos.second), para) }
            mira("abrir con una firma mala", 1) { decryptFileFor(entra(f.copyOf(f.size - 80) + otro.copyOfRange(otro.size - 80, otro.size), fallos.first), sale(fallos.second), para) }
            val nombre = "a.txt".toByteArray()
            desenlace { encryptFileForNameBytes(entra(claro, fallos.first), sale(fallos.second), nombre, para.tarjeta(), yo, ikm, prefijo) }
            assertArrayEquals("$i", ByteArray(5), nombre)
        }
        for (kem in listOf(ByteArray(1216) { -1 }, ByteArray(3))) {
            vistos.clear()
            assertThrows(CryptoFailure::class.java) { encryptFileFor(Entrada(claro), Salida(), "a.txt", para.tarjeta().copy(kemPublic = kem), null, azar) }
            assertArrayEquals(ByteArray(64), vistos.single())
        }
    }

    /** I-1 e I-2: un flujo de una clase no pasa por las funciones de la otra, y lo que Kotlin no llega a pasar, dado al núcleo directamente. */
    @Test fun losArgumentosDelPuente() {
        val (yo, para) = ids.de(semilla(7)) to ids.de(semilla(8))
        fun codigo(f: () -> Unit) = assertThrows(NucleoException::class.java) { f() }.codigo
        val cabeza = ByteArray(1132)
        fun <T> contacto(de: ByteArray? = null, usar: (Long) -> T): T =
            Nucleo.conManejador({ NucleoPk.contactoNuevoCifrar(para.edPublic, para.kemPublic, de, ikm, prefijo, cabeza) }, { NucleoPk.contactoSoltar(it) }, usar)
        fun <T> firma(usar: (Long) -> T): T = yo.conSuNumero(Nucleo.Contexto.OTRA) { usar(it) }
        val mal = Codigo.ARGUMENTO_INVALIDO

        // Un .sgenc.
        val cabecera = DeLa212.sgencCifrar(Entrada(ByteArray(0)), "a", Secreto.Clave(ByteArray(32)), 1, Coste(), AleatorioFijo(1)).copyOf(35)
        Nucleo.conManejador({ NucleoFormatos.flujoNuevoCifrar(cabecera, 1, null, ByteArray(32), Lado.MONTON) }, { NucleoFormatos.flujoSoltar(it) }) { id ->
            assertEquals(mal, codigo { NucleoPk.contactoNombre(id, ByteArray(3)) })
            assertEquals(mal, codigo { NucleoPk.contactoCerrar(id, 0, ByteArray(0)) })
            NucleoFormatos.flujoNombre(id, "a".toByteArray())
            assertEquals(mal, codigo { NucleoPk.contactoCerrar(id, 0, ByteArray(0)) })
        }
        contacto { id ->
            assertEquals(mal, codigo { NucleoFormatos.flujoNombre(id, ByteArray(3)) })
            assertEquals("sin nombre", mal, codigo { NucleoPk.contactoCerrar(id, 0, ByteArray(0)) })
            NucleoPk.contactoNombre(id, ByteArray(1))
            assertEquals("con algo que cerrar, al cifrar", mal, codigo { NucleoPk.contactoCerrar(id, 0, ByteArray(16)) })
            assertEquals(16, NucleoPk.contactoCerrar(id, 0, ByteArray(0)).size)
            assertEquals("dos veces", mal, codigo { NucleoPk.contactoCerrar(id, 0, ByteArray(0)) })
        }
        // Firmado: con otra identidad, o sin ninguna, no sale nunca un final, ni sin firma.
        val sinIdentidad = { id: Long -> assertEquals(mal, codigo { NucleoPk.contactoCerrar(id, 0, ByteArray(0)) }) }
        val conOtra = { id: Long -> // ARGUMENTO_INVALIDO, que `conSuNumero` da como un error de programa
            assertThrows(IllegalStateException::class.java) { para.conSuNumero(Nucleo.Contexto.OTRA) { NucleoPk.contactoCerrar(id, it, ByteArray(0)) } }
            Unit
        }
        for (malCerrado in listOf(sinIdentidad, conOtra)) contacto(yo.edPublic) { id ->
            NucleoPk.contactoNombre(id, ByteArray(1))
            malCerrado(id)
            assertThrows(IllegalStateException::class.java) { firma { NucleoPk.contactoCerrar(id, it, ByteArray(0)) } }
            sinIdentidad(id)
        }
        contacto(yo.edPublic) { id ->
            NucleoPk.contactoNombre(id, ByteArray(1))
            assertEquals(80, firma { NucleoPk.contactoCerrar(id, it, ByteArray(0)) }.size)
        }
        for (n in listOf(0, 31, 33)) assertEquals("firmante de $n", mal, codigo { contacto(ByteArray(n)) { } })
        for (n in listOf(0, 1131, 1133)) assertEquals("cabeza de $n", mal, codigo { NucleoPk.contactoNuevoCifrar(para.edPublic, para.kemPublic, null, ikm, prefijo, ByteArray(n)) })
        assertEquals(Codigo.CLAVE_PUBLICA_NO_VALIDA, codigo { NucleoPk.contactoNuevoCifrar(ByteArray(31), para.kemPublic, null, ikm, prefijo, cabeza) })
        for (id in listOf(0L, -5L)) {
            assertEquals(mal, codigo { NucleoPk.contactoNombre(id, ByteArray(3)) })
            assertEquals(mal, codigo { NucleoPk.contactoCerrar(id, 0, ByteArray(0)) })
            NucleoPk.contactoSoltar(id)
        }
        // Un principio más largo no se copia: no llega a decir que no es compatible.
        assertThrows(IllegalStateException::class.java) { firma { NucleoPk.contactoNuevoAbrir(it, ByteArray(1133)) } }
        assertEquals(Codigo.FORMATO_NO_COMPATIBLE, codigo { firma { NucleoPk.contactoNuevoAbrir(it, ByteArray(1132)) } })
        val antes = ByteArray(1132) { 5 }
        codigo { NucleoPk.contactoNuevoCifrar(para.edPublic, ByteArray(1216), null, ikm, prefijo, antes) }
        assertArrayEquals("con una clave mala no se escribe la cabeza", ByteArray(1132) { 5 }, antes)
    }

    private companion object {
        const val REGISTRO = 64 * 1024
        const val SELLADO = REGISTRO + 16
    }
}
