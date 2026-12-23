// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.crypto.pk.Identity
import app.seguridad.crypto.pk.parseCard
import app.seguridad.crypto.pk.verify
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoPk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.bouncycastle.crypto.Signer
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.bouncycastle.crypto.signers.Ed25519phSigner
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import app.seguridad.oraculo.crypto.pk.verify as verificaLa212

/**
 * 3.0, parte 2, tarea 2.8: qué firmas de Ed25519 da por buenas Rust y cuáles la v2.1.2 (Bouncy Castle). La regla es la DD-1
 * (R16-2, R17-4): Rust nunca acepta una que Bouncy Castle rechaza, y solo rechaza de más las hechas a propósito con puntos
 * de orden pequeño o mixto. Los mismos vectores, y Ed25519ph, van también en `nucleo/src/pk/tests.rs`.
 */
class FirmasDiferencialTest {
    private val contexto = "seguridad-file-sig-v1"
    private val nada = ByteArray(0)

    @Before fun conElNucleo() = assertTrue(Nucleo.cargar())

    private fun lineas(archivo: String) =
        requireNotNull(javaClass.getResource("/vectors/$archivo")).readText().lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }

    private val rfc8032 = lineas("rfc8032.txt").associate { it.substringBefore('=') to it.substringAfter('=').hexToByteArray() }

    /** Lo que dice Bouncy Castle, con la clave leída como en la v2.1.2 (`decodeEdPublic` y `verify`). */
    private fun conBouncyCastle(verificador: Signer, clave: ByteArray, mensaje: ByteArray, firma: ByteArray): Boolean {
        val publica = try {
            Ed25519PublicKeyParameters(clave, 0)
        } catch (_: IllegalArgumentException) {
            return false
        }
        verificador.init(false, publica)
        verificador.update(mensaje, 0, mensaje.size)
        return verificador.verifySignature(firma)
    }

    @Test fun losVectoresDelRfc8032() {
        for (prueba in listOf("test1", "test2", "test3", "test1024", "sha-abc")) {
            val (clave, mensaje, firma) = listOf("public", "message", "signature").map { rfc8032.getValue("ed25519-$prueba.$it") }
            assertTrue(prueba, NucleoPk.firmaVerificar(clave, nada, mensaje, firma))
            // La etiqueta y los datos son un solo mensaje, se corte por donde se corte.
            for (corte in listOf(0, mensaje.size / 2, mensaje.size)) assertTrue("$prueba, $corte", NucleoPk.firmaVerificar(clave, mensaje.copyOf(corte), mensaje.copyOfRange(corte, mensaje.size), firma))
            assertFalse(prueba, NucleoPk.firmaVerificar(clave, byteArrayOf(0), mensaje, firma))
        }
    }

    /** Las firmas con contexto de `rfc8032.txt`, que no son del RFC, son las que hace Bouncy Castle. */
    @Test fun lasFirmasConContextoSonDeBouncyCastle() {
        val clave = Ed25519PrivateKeyParameters(rfc8032.getValue("ed25519ph-abc.secret"), 0)
        val mensaje = rfc8032.getValue("ed25519ph-abc.message")
        for (c in listOf(contexto, "seguridad-file-msg-sig-v1")) {
            val firma = Ed25519phSigner(c.toByteArray()).run { init(true, clave); update(mensaje, 0, mensaje.size); generateSignature() }
            assertArrayEquals(c, rfc8032.getValue("ed25519ph-abc.signature.$c"), firma)
        }
    }

    /**
     * `ed25519-frontera.txt`, sin fiarse de lo que dice: la columna `bc` se recalcula entera, y la `rust`, en Ed25519 puro (la
     * de Ed25519ph, en `cargo test`, `casos_frontera`, hasta que la 2.9 lo lleve al puente).
     *
     * Límite con nombre: los 80 casos con una clave o un R no canónicos que no son de orden pequeño solo prueban que nadie los
     * acepta. No se puede fabricar una firma que cumpla la ecuación con ellos.
     */
    @Test fun casosFrontera() {
        val cuenta = HashMap<String, Int>()
        for (linea in lineas("ed25519-frontera.txt")) {
            val campos = linea.split(' ')
            assertEquals(linea, 7, campos.size)
            val (nombre, categoria) = campos
            val (clave, firma, mensaje) = campos.subList(2, 5).map(String::hexToByteArray)
            val bc = campos[5] == "si"
            val rust = campos[6] == "si"
            val puro = nombre.startsWith("puro-")
            assertEquals("$nombre, bc", bc, conBouncyCastle(if (puro) Ed25519Signer() else Ed25519phSigner(contexto.toByteArray()), clave, mensaje, firma))
            if (puro) assertEquals("$nombre, rust", rust, NucleoPk.firmaVerificar(clave, nada, mensaje, firma))
            val partes = categoria.split('+')
            val pequenoOMixto = partes.any { it in setOf("a-mixto", "r-mixto", "a-orden-pequeno", "r-orden-pequeno") }
            assertFalse("$nombre: Rust acepta lo que la v2.1.2 rechaza", rust && !bc)
            if (bc && !rust) assertTrue("$nombre: $categoria", pequenoOMixto)
            for (que in listOfNotNull(if (puro) "puro" else "ph", "de más".takeIf { bc && !rust }, "solo no canónico".takeIf { "no-canonico" in partes && !pequenoOMixto }))
                cuenta.merge(que, 1, Int::plus)
        }
        assertEquals(mapOf("puro" to 596, "ph" to 272, "de más" to 209, "solo no canónico" to 80), cuenta)
    }

    /** Lo que la app usa da lo mismo que el puente y que la v2.1.2: con cada bit de la firma y de la clave cambiado. */
    @Test fun unBitDeMenosEnLosDosLados() = Identity(ByteArray(32) { 9 }).use { yo ->
        val datos = "Hola, ¿qué tal?".toByteArray()
        val firma = yo.sign("etiqueta", datos)
        val clave = yo.edPublic
        fun igual(que: String, ed: ByteArray, sig: ByteArray, vale: Boolean) {
            assertEquals("$que, v2.1.2", vale, verificaLa212(ed, "etiqueta", datos, sig))
            assertEquals("$que, hoy", vale, verify(ed, "etiqueta", datos, sig))
        }
        igual("sin tocar", clave, firma, true)
        fun ByteArray.sinElBit(i: Int) = copyOf().also { it[i / 8] = (it[i / 8].toInt() xor (1 shl i % 8)).toByte() }
        for (i in 0 until 512) igual("firma, bit $i", clave, firma.sinElBit(i), false)
        for (i in 0 until 256) igual("clave, bit $i", clave.sinElBit(i), firma, false)
        for (n in listOf(0, 31, 33)) igual("clave de $n", clave.copyOf(n), firma, false)
        for (n in listOf(0, 63, 65)) igual("firma de $n", clave, firma.copyOf(n), false)
    }

    /** La tarjeta guardada por la 1.2.0: Rust da por buena su firma y la vuelve a hacer igual. */
    @Test fun laTarjetaGuardada() {
        val v = Json.parseToJsonElement(requireNotNull(javaClass.getResource("/vectors/seguridad-pk.json")).readText()).jsonObject
        val tarjeta = v.getValue("card_hex").jsonPrimitive.content.hexToByteArray()
        val (cuerpo, firma) = tarjeta.copyOf(tarjeta.size - 64) to tarjeta.copyOfRange(tarjeta.size - 64, tarjeta.size)
        Identity(ByteArray(32) { it.toByte() }).use { yo ->
            assertArrayEquals(yo.edPublic, parseCard(tarjeta).edPublic)
            assertArrayEquals(yo.kemPublic, parseCard(tarjeta).kemPublic)
            assertTrue(verify(yo.edPublic, "seguridad-card-v1", cuerpo, firma))
            assertArrayEquals(firma, yo.sign("seguridad-card-v1", cuerpo))
        }
    }
}
