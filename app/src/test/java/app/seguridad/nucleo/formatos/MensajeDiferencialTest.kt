// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.pk.Card
import app.seguridad.crypto.pk.IdentidadesDePrueba
import app.seguridad.crypto.pk.Identity
import app.seguridad.crypto.pk.NOT_FOR_ME
import app.seguridad.crypto.pk.base64UrlDecode
import app.seguridad.crypto.pk.base64UrlEncode
import app.seguridad.crypto.pk.decryptMessage
import app.seguridad.crypto.pk.encryptMessage
import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoException
import app.seguridad.nucleo.NucleoNativo
import app.seguridad.nucleo.NucleoPk
import org.bouncycastle.crypto.hpke.HPKEContext
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.random.Random
import app.seguridad.oraculo.crypto.pk.Card as TarjetaLa212
import app.seguridad.oraculo.crypto.pk.Identity as IdentidadLa212
import app.seguridad.oraculo.crypto.pk.decryptMessage as abreLa212
import app.seguridad.oraculo.crypto.pk.encryptMessage as cifraLa212
import app.seguridad.oraculo.crypto.pk.hpkeSuite as hpkeLa212

/**
 * 3.0, parte 2, tarea 2.11: el mensaje para un contacto en el núcleo contra la v2.1.2. Con el mismo azar sale lo mismo, byte a
 * byte, y cada lado abre y rechaza lo del otro. Los errores de dentro, en su orden, y los mensajes cambiados byte a byte, en
 * `CaracterizacionTest.mensaje`; los guardados, en `DatosFijosTest`.
 */
class MensajeDiferencialTest {
    @get:Rule val ids = IdentidadesDePrueba()

    private val info = "seguridad-msg-v1".toByteArray()
    private val exportacion = "seguridad-file-key-v1".toByteArray()
    private val ikm = ByteArray(64) { (it * 7).toByte() }

    @Before fun conElNucleo() = assertTrue(Nucleo.cargar())

    private fun semilla(n: Int) = ByteArray(32) { (it * 5 + n).toByte() }

    private fun abre(mensaje: String, yo: Identity) = desenlace { decryptMessage(mensaje, yo).run { "$text ${senderEd?.toHexString()}" } }

    private fun abre(mensaje: String, yo: IdentidadLa212) = desenlace { abreLa212(mensaje, yo).run { "$text ${senderEd?.toHexString()}" } }

    /** Un texto cualquiera de hasta [largo] caracteres, de uno a cuatro bytes en UTF-8. */
    private fun Random.texto(largo: Int) = buildString {
        repeat(nextInt(largo + 1)) {
            appendCodePoint(when (nextInt(4)) { 0 -> nextInt(0x80); 1 -> nextInt(0x80, 0x800); 2 -> nextInt(0x800, 0xD800); else -> nextInt(0x10000, 0x110000) })
        }
    }

    @Test fun enLasDosDirecciones() {
        val azar = Random(211)
        val gente = List(4) { ids.de(semilla(it)) }
        repeat(200) { n ->
            val (de, para) = gente.shuffled(azar)
            val texto = azar.texto(if (n % 20 == 0) 9_000 else 300)
            val firma = n % 3 != 0
            val ikmE = azar.nextBytes(64)
            val la212 = cifraLa212(texto, TarjetaLa212(para.edPublic, para.kemPublic, "x"), if (firma) ids.oraculoDe(de) else null, ikmE)
            val hoy = encryptMessage(texto, Card(para.edPublic, para.kemPublic, "x"), if (firma) de else null, ikmE)
            assertEquals("$n", la212, hoy)
            val espera = Desenlace.Bien("$texto ${if (firma) de.edPublic.toHexString() else null}")
            assertEquals("$n", espera, abre(la212, para))
            assertEquals("$n", espera, abre(hoy, ids.oraculoDe(para)))
            assertEquals("$n", Desenlace.Mal("CryptoFailure", NOT_FOR_ME), abre(hoy, de))
        }
    }

    /** El tope justo, en bytes de UTF-8, y uno más, con lo que mida cada carácter. */
    @Test fun elTope() {
        val para = ids.de(semilla(1))
        val tarjeta = Card(para.edPublic, para.kemPublic, "x")
        val la212 = TarjetaLa212(para.edPublic, para.kemPublic, "x")
        for (c in listOf("a", "ñ", "€", "🔐")) for (de in listOf(null, ids.de(semilla(2)))) {
            val n = 65_536 / c.toByteArray().size
            val justo = c.repeat(n) + "a".repeat(65_536 - n * c.toByteArray().size)
            for (texto in listOf(justo, justo + "a", justo + "\uD800")) {
                val hoy = desenlace { encryptMessage(texto, tarjeta, de, ikm) }
                assertEquals(desenlace { cifraLa212(texto, la212, de?.let { ids.oraculoDe(it) }, ikm) }, hoy)
                if (texto == justo) assertEquals(Desenlace.Bien("$texto ${de?.edPublic?.toHexString()}"), abre((hoy as Desenlace.Bien).v as String, para))
            }
        }
    }

    private val lineas = requireNotNull(javaClass.getResource("/vectors/xwing-entradas-malas.txt")).readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split(' ') }

    private fun base(nombre: String) = lineas.single { it[0] == "base" && it[1] == nombre }[2].hexToByteArray()

    /** Los casos de [tipo]: su nombre, qué campo cambia, su valor cambiado y la columna `bc`. */
    private fun casos(tipo: String) = lineas.filter { it[0] != "base" && it[1] == tipo }.map { (nombre, _, campo, cambio, bc) ->
        val bueno = base(campo)
        val valor = when {
            cambio == "=" -> bueno
            cambio.startsWith("largo:") -> bueno.copyOf(cambio.substringAfter(':').toInt())
            else -> bueno.also { cambio.substringAfter(':').hexToByteArray().copyInto(it, cambio.substringBefore(':').toInt()) }
        }
        Caso(nombre, campo, valor, bc)
    }

    private class Caso(val nombre: String, val campo: String, val valor: ByteArray, val bc: String)

    private fun sha256(vararg partes: ByteArray) = MessageDigest.getInstance("SHA-256").run { partes.forEach(::update); digest() }.toHexString()

    /**
     * R17-1: los 636 casos de `xwing-entradas-malas.txt`. Aquí se recalcula la columna `bc` con la v2.1.2; la `rust`, en
     * `pk::tests::entradas_malas`. Y por el puente: con las 277 claves, en una tarjeta hecha a mano, sale el mismo mensaje o el mismo
     * error. Control: sin el sondeo de `ClaveDestinatario::leer`, el núcleo cifra para las 14 de orden pequeño y esto falla.
     */
    @Test fun entradasMalas() {
        val h = hpkeLa212()
        val yo = ids.de(semilla(3))
        val privada = h.deserializePrivateKey(base("privada"), null)
        fun sale(f: () -> String) = runCatching(f).getOrDefault("no")
        val claves = casos("clave")
        var rechazadas = 0
        for ((i, c) in claves.withIndex()) {
            assertEquals(c.nombre, c.bc, sale { h.setupBaseS(h.deserializePublicKey(c.valor), info, base("ikme")).run { sha256(encapsulation, export(exportacion, 32)) } })
            val de = yo.takeIf { i % 2 == 0 }
            val la212 = desenlace { cifraLa212("Hola", TarjetaLa212(yo.edPublic, c.valor, "x"), de?.let { ids.oraculoDe(it) }, ikm) }
            assertEquals(c.nombre, la212, desenlace { encryptMessage("Hola", Card(yo.edPublic, c.valor, "x"), de, ikm) })
            assertEquals(c.nombre, c.bc != "no", la212 is Desenlace.Bien)
            if (la212 is Desenlace.Mal) {
                assertEquals(c.nombre, Desenlace.Mal("CryptoFailure", "No se ha podido cifrar el mensaje para este contacto"), la212)
                rechazadas++
            }
        }
        assertEquals(14, claves.count { it.nombre.startsWith("clave-x25519-bajo-") && it.bc == "no" })
        assertTrue("$rechazadas", rechazadas in 14..<277)

        val encs = casos("enc")
        for (c in encs) assertEquals(c.nombre, c.bc, sale { h.setupBaseR(c.valor, privada, info).export(exportacion, 32).toHexString() })
        val abrir = casos("abrir")
        for (c in abrir) {
            fun de(campo: String) = if (c.campo == campo) c.valor else base(campo)
            assertEquals(c.nombre, c.bc, sale { sha256(h.setupBaseR(de("enc"), privada, info).open(de("aad"), de("cifrado"))) })
        }
        assertEquals(listOf(277, 253, 106), listOf(claves.size, encs.size, abrir.size))
    }

    /**
     * Las 253 encapsulaciones, en un mensaje que se abriría con el secreto que saca de ellas la v2.1.2: el núcleo saca el mismo,
     * también cuando ML-KEM la rechaza por dentro. Las que la v2.1.2 no admite, como las de orden pequeño, «No es para ti».
     */
    @Test fun encapsulacionesMalas() {
        val yo = ids.de(semilla(4))
        val h = hpkeLa212()
        val par = ids.oraculoDe(yo).kemKeyPair()
        val desenlaces = casos("enc").filter { it.valor.size == 1120 }.map { c ->
            val cabecera = byteArrayOf(0x53, 0x47, 2, 2, 1) + c.valor
            val contexto: HPKEContext? = runCatching { h.setupBaseR(c.valor, par, info) }.getOrNull()
            val sellado = contexto?.seal(cabecera, "\u0000Hola".toByteArray()) ?: ByteArray(21)
            val mensaje = "SGM1:" + base64UrlEncode(cabecera + sellado)
            val hoy = abre(mensaje, yo)
            assertEquals(c.nombre, if (contexto == null) Desenlace.Mal("CryptoFailure", NOT_FOR_ME) else Desenlace.Bien("Hola null"), hoy)
            assertEquals(c.nombre, abre(mensaje, ids.oraculoDe(yo)), hoy)
            hoy
        }
        assertEquals(14, desenlaces.count { it is Desenlace.Mal })
        assertEquals(236, desenlaces.count { it is Desenlace.Bien })
    }

    /** Cerrada, es un error de programa: también sin nada que abrir, y después de lo que esté mal en el texto o en la clave. */
    @Test fun laIdentidadCerrada() {
        val yo = ids.de(semilla(5))
        val la212 = ids.oraculoDe(yo)
        val tarjeta = Card(yo.edPublic, yo.kemPublic, "x")
        val deLa212 = TarjetaLa212(yo.edPublic, yo.kemPublic, "x")
        val mensaje = encryptMessage("Hola", tarjeta, null, ikm)
        yo.close()
        la212.close()
        for (m in listOf(mensaje, "SGM1:", "SGM1:AAAA")) {
            assertEquals(m.take(9), Desenlace.Mal("IllegalStateException", "La identidad está cerrada"), abre(m, yo))
            assertEquals(m.take(9), abre(m, la212), abre(m, yo))
        }
        for (texto in listOf("Hola", "\uD800", "a".repeat(65_537))) for (kem in listOf(yo.kemPublic, ByteArray(1216))) {
            val espera = desenlace { cifraLa212(texto, deLa212.copy(kemPublic = kem), la212, ikm) }
            assertEquals(espera, desenlace { encryptMessage(texto, tarjeta.copy(kemPublic = kem), yo, ikm) })
        }
        // Nada de caer en «sin firmar».
        val e = assertThrows(NucleoException::class.java) { NucleoPk.mensajeCifrar(true, 0, "Hola".toCharArray(), yo.edPublic, yo.kemPublic, ikm) }
        assertEquals(Codigo.ARGUMENTO_INVALIDO, e.codigo)
    }

    /**
     * La semilla efímera de Kotlin y las copias en claro del núcleo se ponen a cero. Los topes van justos: con una copia del texto sin borrar
     * fallan. El texto en claro de Kotlin, en `NucleoFuenteTest.loDeLosContactosSeBorra`.
     */
    @Test fun loQueSeBorra() {
        val (yo, para) = ids.de(semilla(1)) to ids.de(semilla(2))
        val tarjeta = Card(para.edPublic, para.kemPublic, "x")
        var visto: ByteArray? = null
        val azar = object : SecureRandom() {
            override fun nextBytes(bytes: ByteArray) { bytes.fill(5); visto = bytes }
        }
        val n = 60_000
        val texto = "a".repeat(n)
        fun borrados(f: () -> Unit): Long = NucleoNativo.probarBorrados().let { antes ->
            f()
            NucleoNativo.probarBorrados() - antes
        }
        // Al cifrar: las unidades de UTF-16 (2), el texto, lo de dentro del mensaje y el Base64url (4/3); al abrir, el mensaje. Y lo que se firma.
        for ((de, firma) in listOf(null to 0, yo to 1)) {
            lateinit var mensaje: String
            val alCifrar = borrados { mensaje = encryptMessage(texto, tarjeta, de, azar) }
            assertTrue("cifrar, $firma: $alCifrar", alCifrar >= (4 + firma) * n + n * 4 / 3)
            assertTrue("cifrar, $firma: $alCifrar", alCifrar < (5 + firma) * n + n * 4 / 3)
            assertArrayEquals(ByteArray(64), visto)
            val alAbrir = borrados { assertEquals(texto, decryptMessage(mensaje, para).text) }
            assertTrue("abrir, $firma: $alAbrir", alAbrir in (1 + firma) * n..<(2 + firma) * n)
        }
        visto = null
        assertThrows(CryptoFailure::class.java) { encryptMessage("Hola", tarjeta.copy(kemPublic = ByteArray(3)), yo, azar) }
        assertArrayEquals(ByteArray(64), visto)
    }

    /** Lo que Kotlin no llega a pasar, dado al núcleo directamente. */
    @Test fun losArgumentosDelPuente() {
        val yo = ids.de(semilla(6))
        fun codigo(f: () -> Unit) = assertThrows(NucleoException::class.java) { f() }.codigo
        fun abre(datos: ByteArray, firmante: ByteArray = ByteArray(33)) = yo.conSuNumero(Nucleo.Contexto.OTRA) { NucleoPk.mensajeAbrir(it, datos, firmante) }
        val texto = "Hola".toCharArray()
        for (n in listOf(0, 63, 65)) assertEquals(Codigo.ARGUMENTO_INVALIDO, codigo { NucleoPk.mensajeCifrar(false, 0, texto, yo.edPublic, yo.kemPublic, ByteArray(n)) })
        for (n in listOf(0, 31, 33)) assertEquals(Codigo.CLAVE_PUBLICA_NO_VALIDA, codigo { NucleoPk.mensajeCifrar(false, 0, texto, ByteArray(n), yo.kemPublic, ikm) })
        val datos = base64UrlDecode(encryptMessage("Hola", Card(yo.edPublic, yo.kemPublic, "x"), yo, ikm).removePrefix("SGM1:"))
        for (n in listOf(0, 32, 34)) assertThrows(IllegalStateException::class.java) { abre(datos, ByteArray(n)) }
        // El más largo, y uno más: ni se mira, y no es para nadie.
        val maximo = 5 + 1120 + 1 + 96 + 65_536 + 16
        assertEquals(Codigo.FORMATO_NO_COMPATIBLE, codigo { abre(ByteArray(maximo)) })
        assertEquals(Codigo.NO_ES_PARA_TI, codigo { abre(ByteArray(maximo + 1)) })
        // Quien firma solo se escribe si el mensaje es bueno, y si va firmado.
        val firmante = ByteArray(33)
        val malo = datos.copyOf().also { it[it.size - 1]++ }
        assertEquals(Codigo.NO_ES_PARA_TI, codigo { abre(malo, firmante) })
        assertArrayEquals(ByteArray(33), firmante)
        assertEquals("Hola", abre(datos, firmante).decodeToString())
        assertArrayEquals(byteArrayOf(1) + yo.edPublic, firmante)
        val sinFirmar = base64UrlDecode(encryptMessage("Hola", Card(yo.edPublic, yo.kemPublic, "x"), null, ikm).removePrefix("SGM1:"))
        val nadie = ByteArray(33)
        abre(sinFirmar, nadie)
        assertArrayEquals(ByteArray(33), nadie)
    }
}
