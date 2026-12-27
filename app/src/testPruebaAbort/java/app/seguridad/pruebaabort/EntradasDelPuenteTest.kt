// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebaabort

import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.formatos.DatosFijosTest
import app.seguridad.oraculo.crypto.Aead
import app.seguridad.oraculo.crypto.aead
import app.seguridad.oraculo.crypto.pk.Identity
import app.seguridad.oraculo.crypto.pk.fingerprint
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.bouncycastle.crypto.Digest
import org.bouncycastle.crypto.digests.Blake2bDigest
import org.bouncycastle.crypto.digests.Blake3Digest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.security.MessageDigest

/**
 * 3.0, part 3, task 3.5: what `PuenteSolo` runs on ART ([ENTRADAS]), here on the JVM, and where its fixed results come from. Which
 * entries it calls is asked by `CryptoInventarioTest.puenteSoloLlamaACadaEntrada`.
 */
class EntradasDelPuenteTest {
    private fun recurso(ruta: String): JsonObject =
        Json.parseToJsonElement(javaClass.getResourceAsStream(ruta)!!.use { it.readBytes() }.decodeToString()).jsonObject

    private fun JsonObject.de(nombre: String) = getValue(nombre).jsonPrimitive.content
    private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).toHexString()

    @Test
    fun todasVanBien() {
        // One by one, so that a failure says which and why.
        for ((nombre, comprueba) in ENTRADAS) assertTrue(nombre, comprueba())
        assertEquals(PUENTE_BIEN, comprobarEntradas())
    }

    /** What fa0-10.sh takes as the line of a failure; anything else it would not show. */
    @Test
    fun unaQueFallaSaleEnLaLinea() {
        val linea = comprobarEntradas(
            listOf("una" to { false }, "buena" to { true }, "otra más" to { throw IllegalStateException() }, "la que falta" to { throw UnsatisfiedLinkError() }),
        )
        assertEquals("El puente falla: una, otra más, la que falta.", linea)
        for ((nombre, _) in ENTRADAS) assertTrue(nombre, Regex("""[\p{L} ]+""").matches(nombre))
        assertEquals(ENTRADAS.size, ENTRADAS.map { it.first }.toSet().size)
    }

    /** What [comprobarPuente] asks of the core's random bytes, on ART: the .so of these tests does not have that entry. */
    @Test
    fun elAzarQueNoVale() {
        var n = 0
        assertTrue("two different", azarBien { l -> ByteArray(l) { n++.toByte() } })
        assertFalse("zeros", azarBien { ByteArray(it) })
        assertFalse("the same twice", azarBien { l -> ByteArray(l) { 1 } })
        n = 0
        assertFalse("zeros the second time", azarBien { l -> ByteArray(l) { if (n++ < 32) 1 else 0 } })
        assertFalse("too short", azarBien { ByteArray(it - 1) { n++.toByte() } })
    }

    /** The ciphers, by the oracle of v2.1.2 (Bouncy Castle and javax). */
    @Test
    fun losCifradosSonLosDelOraculo() {
        assertEquals((1..6).toList(), Aead.entries.map { it.id.toInt() })
        val sellados = Aead.entries.map { aead(it, true, CLAVE, NONCE, ASOCIADOS, CLARO) }
        assertEquals(sha256(sellados.reduce(ByteArray::plus)), LOS_SEIS_SELLADOS)
    }

    /** The digests, by the JVM and by Bouncy Castle, and the fingerprint, by the oracle of v2.1.2. */
    @Test
    fun losResumenesYLaHuellaSonLosDelOraculo() {
        val abc = "abc".toByteArray()
        fun bc(d: Digest) = ByteArray(d.digestSize).also {
            d.update(abc, 0, abc.size)
            d.doFinal(it, 0)
        }.toHexString()
        val deLaJvm = listOf("SHA-1", "SHA-256", "SHA-512", "SHA3-256").map { MessageDigest.getInstance(it).digest(abc).toHexString() }
        assertEquals(deLaJvm + bc(Blake2bDigest(512)) + bc(Blake3Digest(256)), DE_ABC)
        Identity(ByteArray(32) { it.toByte() }).use { assertEquals(fingerprint(it.edPublic, it.kemPublic), HUELLA) }
    }

    /** The texts, the files and the vault are those that earlier versions wrote. */
    @Test
    fun loFijoEsLoDeSiempre() {
        assertEquals(DatosFijosTest.TEXTO_130, TEXTO_130)
        assertEquals(DatosFijosTest.ARCHIVO_130, ARCHIVO_130)
        assertEquals(DatosFijosTest.TEXTO_CLAVE_130, TEXTO_CLAVE_130)
        assertEquals(DatosFijosTest.ARCHIVO_CLAVE_130, ARCHIVO_CLAVE_130)
        val boveda = recurso("/seguridad/vault-1.1.json")
        assertEquals(listOf(SAL_11, CLAVE_11, DATOS_11, "$VERSION_11"), listOf("salt", "wrappedKey", "data", "version").map { boveda.de(it) })
        val pk = recurso("/vectors/seguridad-pk.json")
        for ((nombre, da) in listOf("card_hex" to TARJETA, "file_signature" to FIRMA_DE_ARCHIVO, "file_signed_hex" to ARCHIVO_FIRMADO, "file_unsigned_hex" to ARCHIVO_SIN_FIRMAR)) {
            assertEquals(nombre, sha256(pk.de(nombre).hexToByteArray()), da)
        }
        for ((nombre, da) in listOf("text_signature" to TEXTO_FIRMADO, "message_signed" to MENSAJE_FIRMADO, "message_unsigned" to MENSAJE_SIN_FIRMAR)) {
            assertEquals(nombre, sha256(pk.de(nombre).toByteArray()), da)
        }
    }

    companion object {
        @BeforeClass @JvmStatic fun cargar() {
            assertTrue(Nucleo.cargar())
        }
    }
}
