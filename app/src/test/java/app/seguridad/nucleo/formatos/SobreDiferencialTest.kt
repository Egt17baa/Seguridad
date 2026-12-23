// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.KDF_NO_MEMORY_NOW
import app.seguridad.crypto.KDF_OUT_OF_MEMORY
import app.seguridad.crypto.KDF_PARAMS_INVALID
import app.seguridad.crypto.PASSWORD_NOT_TEXT
import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoBoveda
import app.seguridad.nucleo.NucleoException
import app.seguridad.nucleo.NucleoFormatos
import app.seguridad.nucleo.NucleoNativo
import app.seguridad.vault.VaultCrypto
import app.seguridad.vault.VaultFile
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64

/**
 * 3.0, parte 2, tarea 2.6: el sobre de la bóveda en Rust contra el código de la v2.1.2, con más tamaños y costes que
 * [CaracterizacionTest] (que sigue siendo la foto de antes), y lo que el puente dice por sí mismo: sus códigos y sus
 * reservas. Lo escrito por un lado lo abre siempre el otro.
 */
class SobreDiferencialTest {
    private val ahora = 1_800_000_000_000L
    private val maestra = "maestra ñ € 🔐 de prueba"
    private val costes = listOf(Coste(8, 1, 1), Coste(1024, 2, 2), Coste(33, 3, 4))
    private val generico = Desenlace.Mal("CryptoFailure", GENERICO)

    @Before fun conElNucleo() = assertTrue(Nucleo.cargar())

    /** Unos datos de la versión 4 (o, con [lista], la lista de las de antes) con una nota de [n] caracteres. */
    private fun datos(n: Int, lista: Boolean = false): String {
        val entrada = """{"id":"a","type":"NOTE","title":"título €","notes":"${"ñ🔐x€".repeat(n / 5 + 1).take(n / 5 * 5)}","createdAt":1,"updatedAt":2}"""
        return if (lista) "[$entrada]" else """{"entries":[$entrada],"vaultTag":"${"0b".repeat(16)}","name":"Casa"}"""
    }

    /** [texto], escrito por un lado, lo abren los dos con [maestra] y da [dek] y los mismos datos. */
    private fun Foto.laAbrenLosDos(nombre: String, texto: String, dek: ByteArray, maestra: String = this@SobreDiferencialTest.maestra): Any? {
        assertEquals("$nombre, la clave", dek.toHexString(), bien("$nombre, la clave") { it.bovedaClave(texto, maestra) })
        mal("$nombre, otra maestra", GENERICO) { it.bovedaClave(texto, "$maestra.") }
        return bien("$nombre, los datos") { it.bovedaLeer(texto, dek) }
    }

    @Test fun mismosBytes() {
        val foto = Foto("el sobre")
        for ((i, coste) in costes.withIndex()) {
            val semilla = 10L + i
            fun Abierta.enBytes() = (dek.toHexString() + texto).toByteArray()
            fun abierta(b: ByteArray) = b.decodeToString().let { Abierta(it.drop(64), it.take(64).hexToByteArray()) }
            val creada = abierta(foto.escribe("crear, $coste", listOf(32, 16, 16, 12, 12), semilla) { l, azar -> l.bovedaCrear(maestra, ahora, coste, azar, "Casa").enBytes() })
            foto.laAbrenLosDos("creada, $coste", creada.texto, creada.dek)
            for (n in listOf(0, 1_000, 70_000)) {
                val guardada = foto.escribe("guardar $n, $coste", listOf(12), semilla) { l, azar -> l.bovedaGuardar(creada.texto, creada.dek, datos(n), azar).toByteArray() }.decodeToString()
                foto.laAbrenLosDos("guardada $n, $coste", guardada, creada.dek)
                val cambiada = abierta(foto.escribe("cambiar la maestra $n, $coste", listOf(32, 16, 12, 12), semilla) { l, azar -> l.bovedaCambiarMaestra(guardada, creada.dek, "otra maestra", ahora + 1, coste, azar).enBytes() })
                foto.laAbrenLosDos("cambiada $n, $coste", cambiada.texto, cambiada.dek, "otra maestra")
            }
            val subida = foto.escribe("subir el coste, $coste", listOf(16, 12, 12), semilla) { l, azar -> l.bovedaTrasLaMaestra(creada.texto, creada.dek, maestra, ahora + 1, Coste(2048, 4, 1), azar).toByteArray() }.decodeToString()
            foto.laAbrenLosDos("con más coste, $coste", subida, creada.dek)
        }
    }

    /** Una bóveda de las versiones de antes, sellada por el puente: el oráculo ya no las sabe escribir. */
    private fun deAntes(version: Int, dice: Int? = version, n: Int = 500): Pair<String, ByteArray> {
        val dek = ByteArray(32) { (it * 5).toByte() }
        val sal = ByteArray(16) { (it + 1).toByte() }
        val f = Campos(version = version.toLong(), memoria = 8, revision = 7, mirada = ahora, sal = b64(sal))
        val envuelta = NucleoBoveda.bovedaEnvolverClave(maestra.toCharArray(), 1, sal, Lado.MONTON, f.numeros(), f.formato(), f.sal(), dek, ByteArray(12) { 1 })
        val sellados = NucleoBoveda.bovedaSellarDatos(dek, f.numeros(), f.formato(), f.sal(), datos(n, lista = version < 4).toByteArray(), ByteArray(12) { 2 })
        val v = dice?.let { "\"version\":$it," }.orEmpty()
        return """{"format":"seguridad-vault",$v"kdf":{"memoryKiB":8,"iterations":1,"parallelism":1},"salt":"${f.sal}","wrappedKey":"${b64(envuelta)}","data":"${b64(sellados)}","masterCheckedAt":$ahora,"revision":7}""" to dek
    }

    @Test fun lasDeAntes() {
        val foto = Foto("las versiones de antes")
        for (version in listOf(2, 3, 4)) {
            val (texto, dek) = deAntes(version)
            foto.laAbrenLosDos("versión $version", texto, dek)
            val pedidos = if (version == 4) listOf(12) else listOf(16, 16, 12, 12)
            val subida = foto.escribe("subir la $version a la 4", pedidos) { l, azar -> l.bovedaTrasLaMaestra(texto, dek, maestra, ahora + 1, Coste(8, 1, 1), azar).toByteArray() }.decodeToString()
            foto.laAbrenLosDos("la $version, subida", subida, dek)
        }
    }

    @Test fun sinVersion() {
        val foto = Foto("sin versión")
        for (dice in listOf(null, 0)) {
            for (version in listOf(2, 3)) {
                val (texto, dek) = deAntes(version, dice)
                foto.laAbrenLosDos("una $version que dice $dice", texto, dek)
                assertEquals(version, foto.bien("la versión de una $version que dice $dice") { it.bovedaVersionQueAutentica(texto, dek) })
            }
            // La 4 siempre se dice.
            val (texto, dek) = deAntes(4, dice)
            foto.mal("una 4 que dice $dice, la clave", GENERICO) { it.bovedaClave(texto, maestra) }
            foto.mal("una 4 que dice $dice, los datos", GENERICO) { it.bovedaLeer(texto, dek) }
            assertEquals(null, foto.bien("la versión de una 4 que dice $dice") { it.bovedaVersionQueAutentica(texto, dek) })
        }
    }

    /** La derivación pide 16 bytes de sal: con otros, la excepción de siempre, después del coste y antes de la clave. */
    @Test fun salRara() {
        val foto = Foto("la sal")
        val (texto, _) = deAntes(4)
        fun con(sal: String, envuelta: String? = null, memoria: Int = 8) = texto
            .replace(Regex("\"salt\":\"[^\"]*\""), "\"salt\":\"$sal\"").replace("\"memoryKiB\":8", "\"memoryKiB\":$memoria")
            .let { t -> if (envuelta == null) t else t.replace(Regex("\"wrappedKey\":\"[^\"]*\""), "\"wrappedKey\":\"$envuelta\"") }
        for (n in listOf(0, 1, 8, 15, 17, 32)) {
            val sal = b64(ByteArray(n))
            val espera = Desenlace.Mal("IllegalArgumentException", "Argon2id salt must be 16 bytes")
            assertEquals(espera, foto.igual("sal de $n bytes") { it.bovedaClave(con(sal), maestra) })
            assertEquals(espera, foto.igual("sal de $n bytes y clave que no es Base64") { it.bovedaClave(con(sal, "*"), "\uD800") })
            foto.mal("sal de $n bytes y coste malo", KDF_PARAMS_INVALID) { it.bovedaClave(con(sal, memoria = 7), maestra) }
        }
        // Los textos de siempre, en su orden: la maestra que no es texto se mira antes que lo envuelto.
        val sal = b64(ByteArray(16))
        for (envuelta in listOf("*", "", "AAAA", "AA==AA", b64(ByteArray(27)), b64(ByteArray(28)), b64(ByteArray(60)))) {
            foto.mal("«$envuelta» y una maestra que no es texto", PASSWORD_NOT_TEXT) { it.bovedaClave(con(sal, envuelta), "\uD800") }
            foto.mal("«$envuelta»", GENERICO) { it.bovedaClave(con(sal, envuelta), maestra) }
        }
    }

    // ---------------------------------------------------------------- El puente

    private fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)

    private data class Campos(
        val version: Long = 4, val memoria: Long = 8, val pasadas: Long = 1, val carriles: Long = 1, val revision: Long = 3, val mirada: Long = 9,
        val formato: String = "seguridad-vault", val sal: String = "AQIDBAUGBwgJCgsMDQ4PEA==",
    ) {
        fun numeros() = longArrayOf(version, memoria, pasadas, carriles, revision, mirada)
        fun formato() = formato.toByteArray()
        fun sal() = sal.toByteArray()
    }

    private val dek = ByteArray(32) { (it * 7 + 1).toByte() }
    private val sal = ByteArray(16) { (it + 1).toByte() }
    private val nonce = ByteArray(12) { 4 }

    private fun abrirClave(c: Campos, envuelta: ByteArray, maestra: String = this.maestra, sal: ByteArray = this.sal, monton: Long = Lado.MONTON, numeros: LongArray = c.numeros()) =
        NucleoBoveda.bovedaAbrirClave(maestra.toCharArray(), sal, monton, numeros, c.formato(), c.sal(), envuelta)

    private fun envolver(c: Campos, dek: ByteArray = this.dek, uso: Int = 0, maestra: String = this.maestra, sal: ByteArray = this.sal, nonce: ByteArray = this.nonce, monton: Long = Lado.MONTON) =
        NucleoBoveda.bovedaEnvolverClave(maestra.toCharArray(), uso, sal, monton, c.numeros(), c.formato(), c.sal(), dek, nonce)

    private fun abrirDatos(c: Campos, sellado: ByteArray, dek: ByteArray = this.dek, version: IntArray = IntArray(1), numeros: LongArray = c.numeros()) =
        NucleoBoveda.bovedaAbrirDatos(dek, numeros, c.formato(), c.sal(), sellado, version)

    private fun sellarDatos(c: Campos, claro: ByteArray, dek: ByteArray = this.dek, nonce: ByteArray = this.nonce) =
        NucleoBoveda.bovedaSellarDatos(dek, c.numeros(), c.formato(), c.sal(), claro, nonce)

    private fun codigo(f: () -> Any?): Codigo? = try {
        f()
        null
    } catch (e: NucleoException) {
        e.codigo
    }

    @Test fun cadaCampoCuenta() {
        val c = Campos()
        val claro = "datos".toByteArray()
        val envuelta = envolver(c)
        val sellado = sellarDatos(c, claro)
        assertEquals(60, envuelta.size)
        assertArrayEquals(nonce, envuelta.copyOf(12))
        assertArrayEquals(nonce, sellado.copyOf(12))
        assertArrayEquals(dek, abrirClave(c, envuelta))
        val version = IntArray(1)
        assertArrayEquals(claro, abrirDatos(c, sellado, version = version))
        assertEquals(4, version[0])
        // Estos cuentan en los dos.
        for (otro in listOf(
            c.copy(version = 3), c.copy(version = 0), c.copy(memoria = 9), c.copy(pasadas = 2), c.copy(formato = "seguridad-vaulT"), c.copy(formato = ""),
            c.copy(sal = c.sal.dropLast(1)), c.copy(sal = c.sal.dropLast(2)), c.copy(sal = ""),
        )) {
            assertEquals("$otro, la clave", Codigo.AUTENTICACION, codigo { abrirClave(otro, envuelta) })
            assertEquals("$otro, los datos", Codigo.AUTENTICACION, codigo { abrirDatos(otro, sellado) })
        }
        // Y estos, solo en los datos.
        for (otro in listOf(c.copy(revision = 4), c.copy(revision = -3), c.copy(mirada = 8), c.copy(revision = c.mirada, mirada = c.revision), c.copy(carriles = 2))) {
            if (otro.carriles == c.carriles) assertArrayEquals("$otro, la clave", dek, abrirClave(otro, envuelta))
            assertEquals("$otro, los datos", Codigo.AUTENTICACION, codigo { abrirDatos(otro, sellado) })
        }
        // Una clave no abre como datos, ni al revés.
        assertEquals(Codigo.AUTENTICACION, codigo { abrirDatos(c, envuelta) })
        assertEquals(Codigo.AUTENTICACION, codigo { abrirClave(c, sellado) })
        for (extremo in listOf(Long.MIN_VALUE, -1, 0, Long.MAX_VALUE)) {
            val e = c.copy(revision = extremo, mirada = extremo)
            assertArrayEquals("$extremo", claro, abrirDatos(e, sellarDatos(e, claro)))
        }
    }

    /** Los códigos del puente, uno por uno y en su orden, y lo que Kotlin nunca manda: un error, y nunca un cierre. */
    @Test fun losCodigos() {
        val c = Campos()
        val envuelta = envolver(c)
        val sellado = sellarDatos(c, ByteArray(3))
        val grande = c.copy(memoria = 131_072)
        val casos = listOf(
            Codigo.ARGUMENTO_INVALIDO to listOf(
                { abrirClave(c, envuelta, sal = ByteArray(15)) }, { abrirClave(c, envuelta, numeros = LongArray(5)) }, { abrirClave(c, envuelta, numeros = LongArray(7)) },
                { abrirClave(c.copy(version = 1L shl 32 or 4), envuelta) }, { abrirClave(c.copy(memoria = 1L shl 32 or 8), envuelta) }, { envolver(c, uso = 2) }, { envolver(c, uso = -1) },
                { envolver(c, nonce = ByteArray(11)) }, { envolver(c, sal = ByteArray(17)) }, { abrirDatos(c, sellado, version = IntArray(0)) }, { abrirDatos(c, sellado, version = IntArray(2)) },
                { abrirDatos(c, sellado, numeros = LongArray(0)) }, { sellarDatos(c, ByteArray(3), nonce = ByteArray(13)) }, { sellarDatos(c.copy(carriles = Long.MAX_VALUE), ByteArray(3)) },
            ),
            Codigo.AUTENTICACION to listOf(
                { abrirClave(c, ByteArray(0)) }, { abrirClave(c, envuelta.copyOf(59)) }, { abrirClave(c, envuelta, maestra = "") }, { abrirDatos(c, ByteArray(0)) }, { abrirDatos(c, sellado.copyOf(27)) },
                { abrirDatos(c, sellado, dek = ByteArray(0)) }, { abrirDatos(c, sellado, dek = dek.copyOf(31)) }, { abrirDatos(c, sellado, dek = dek.copyOf(33)) },
                { sellarDatos(c, ByteArray(3), dek = ByteArray(16)) }, { envolver(c, dek = ByteArray(31)) },
            ),
            Codigo.KDF_PARAMETROS_INVALIDOS to listOf({ abrirClave(c.copy(memoria = 7), envuelta, maestra = "\uD800") }, { envolver(c.copy(pasadas = -1)) }, { envolver(c.copy(pasadas = 11)) }, { envolver(c.copy(carriles = 0)) }),
            Codigo.KDF_NO_CABE to listOf({ abrirClave(grande, envuelta, maestra = "\uD800", monton = 1024) }, { envolver(grande, monton = -1) }),
            Codigo.CONTRASENA_NO_ES_TEXTO to listOf({ abrirClave(c, ByteArray(0), maestra = "\uD800") }, { envolver(c, maestra = "\uD800a") }),
            null to listOf({ abrirClave(c, envuelta) }, { envolver(c, maestra = "\uD800a", uso = 1) }, { abrirDatos(c, sellado) }),
        )
        for ((espera, lista) in casos) for ((i, f) in lista.withIndex()) assertEquals("$espera, $i", espera, codigo(f))
    }

    /** CR-5: la bóveda y los textos tienen el mismo tope de memoria (el coste, como mucho tres cuartos del montón), también en su borde. */
    @Test fun elMismoTopeQueLosTextos() {
        val c = Campos(memoria = 65_537)
        for ((monton, espera) in listOf(-1L to Codigo.KDF_NO_CABE, 1024L to Codigo.KDF_NO_CABE, 87_382L to Codigo.KDF_NO_CABE, 87_383L to null)) {
            assertEquals("la bóveda con $monton KiB", espera, codigo { envolver(c, monton = monton) })
            assertEquals("un texto con $monton KiB", espera, codigo { NucleoFormatos.textoCifrar(ByteArray(1), 0, maestra.toCharArray(), null, 1, 65_537, 1, 1, monton, sal, nonce) })
        }
    }

    /** Un error no deja la versión, y nada cambia los arrays de quien llama. */
    @Test fun losArraysSonDeQuienLlama() {
        val c = Campos()
        val claro = "datos".toByteArray()
        val pw = maestra.toCharArray()
        val numeros = c.numeros()
        val envuelta = NucleoBoveda.bovedaEnvolverClave(pw, 0, sal, Lado.MONTON, numeros, c.formato(), c.sal(), dek, nonce)
        val sellado = NucleoBoveda.bovedaSellarDatos(dek, numeros, c.formato(), c.sal(), claro, nonce)
        val copias = envuelta.copyOf() to sellado.copyOf()
        NucleoBoveda.bovedaAbrirClave(pw, sal, Lado.MONTON, numeros, c.formato(), c.sal(), envuelta)
        abrirDatos(c, sellado)
        val version = intArrayOf(77)
        assertEquals(Codigo.AUTENTICACION, codigo { abrirDatos(c.copy(revision = 8), sellado, version = version) })
        assertEquals(77, version[0])
        assertEquals(maestra, String(pw))
        assertEquals("datos", claro.decodeToString())
        assertArrayEquals(c.numeros(), numeros)
        assertArrayEquals(ByteArray(32) { (it * 7 + 1).toByte() }, dek)
        assertArrayEquals(ByteArray(16) { (it + 1).toByte() }, sal)
        assertArrayEquals(ByteArray(12) { 4 }, nonce)
        assertArrayEquals(copias.first, envuelta)
        assertArrayEquals(copias.second, sellado)
    }

    /**
     * Cada reserva de la llamada, una detrás de otra. Las de la derivación (la copia de la maestra, su UTF-8 y los bloques) dicen
     * el texto que toca a su coste, y las demás son un `OutOfMemoryError`, como hoy. Los datos se reservan una sola vez: las
     * otras son el formato, el texto de la sal y los datos asociados.
     */
    @Test fun sinMemoria() {
        fun cada(nombre: String, f: () -> Unit): Map<String, Int> {
            val vistos = sortedMapOf<String, Int>()
            for (n in 1..30) {
                val que = try {
                    NucleoNativo.probarReservaFalla(n)
                    f()
                    return vistos
                } catch (e: CryptoFailure) {
                    e.message!!
                } catch (_: OutOfMemoryError) {
                    "OutOfMemoryError"
                } finally {
                    NucleoNativo.probarReservaFalla(0)
                }
                vistos.merge(que, 1, Int::plus)
            }
            throw AssertionError("$nombre: más de 30 reservas")
        }
        val oom = "OutOfMemoryError"
        for ((coste, texto) in listOf(Coste(8, 1, 1) to KDF_NO_MEMORY_NOW, Coste(65_537, 1, 1) to KDF_OUT_OF_MEMORY)) {
            val b = DeLa212.bovedaCrear(maestra, ahora, coste, AleatorioFijo(1), "Casa")
            assertEquals("la clave con $coste", mapOf(texto to 3, oom to 4), cada("la clave") { Hoy.bovedaClave(b.texto, maestra) })
            // Envolver (3 y 4) y sellar los datos (4).
            assertEquals("crear con $coste", mapOf(texto to 3, oom to 8), cada("crear") { Hoy.bovedaCrear(maestra, ahora, coste, AleatorioFijo(1), "Casa") })
            assertEquals("leer", mapOf(oom to 4), cada("leer") { Hoy.bovedaLeer(b.texto, b.dek) })
            assertEquals("guardar", mapOf(oom to 4), cada("guardar") { Hoy.bovedaGuardar(b.texto, b.dek, datos(100), AleatorioFijo(1)) })
            // Quedarse sin memoria no es «otra clave»: `authenticated` no dice que no.
            assertEquals("la huella", mapOf(oom to 4), cada("la huella") { Hoy.bovedaVersionQueAutentica(b.texto, b.dek) })
        }
    }

    /** Abrir y sellar los datos cuesta una sola copia nativa, también en la entrada: con 1 MiB, menos de 1,5 veces los datos. */
    @Test fun unaSolaCopia() {
        val c = Campos()
        val claro = ByteArray(1024 * 1024) { 5 }
        lateinit var sellado: ByteArray
        fun borrados(f: () -> Unit): Long = NucleoNativo.probarBorrados().let { antes ->
            f()
            NucleoNativo.probarBorrados() - antes
        }
        for ((que, n) in listOf("sellar" to borrados { sellado = sellarDatos(c, claro) }, "abrir" to borrados { assertArrayEquals(claro, abrirDatos(c, sellado)) }))
            assertTrue("$que: $n bytes", n in claro.size..claro.size * 3L / 2)
    }

    /** Las claves de otro largo, que podría soltar la huella, no abren nada, y `authenticated` dice que son de otra bóveda. */
    @Test fun claveDeOtroLargo() {
        val (texto, buena) = deAntes(4)
        for (n in listOf(0, 1, 16, 31, 33)) {
            assertEquals("$n", generico, desenlace { Hoy.bovedaLeer(texto, buena.copyOf(n)) })
            assertEquals("$n", Desenlace.Bien(null), desenlace { Hoy.bovedaVersionQueAutentica(texto, buena.copyOf(n)) })
            assertEquals("$n", generico, desenlace { VaultCrypto.write(VaultCrypto.decodeFile(texto), buena.copyOf(n), app.seguridad.vault.VaultData()) })
        }
    }

    /** Se escribe siempre una 4, y la revisión da la vuelta como un `Long`. */
    @Test fun laRevisionDaLaVuelta() {
        val foto = Foto("la revisión")
        val f = VaultCrypto.decodeFile(DeLa212.bovedaCrear(maestra, ahora, costes[0], AleatorioFijo(1), "").texto)
        assertEquals(VaultFile.VERSION, f.version)
        val texto = VaultCrypto.encodeFile(f.copy(revision = Long.MAX_VALUE))
        val guardada = foto.escribe("guardar", listOf(12)) { l, azar -> l.bovedaGuardar(texto, dek, datos(5), azar).toByteArray() }.decodeToString()
        assertEquals(Long.MIN_VALUE, VaultCrypto.decodeFile(guardada).revision)
        foto.bien("leerla") { it.bovedaLeer(guardada, dek) }
    }
}
