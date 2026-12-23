// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.crypto.Aead
import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.Header
import app.seguridad.crypto.KDF_NO_MEMORY_NOW
import app.seguridad.crypto.KDF_OUT_OF_MEMORY
import app.seguridad.crypto.KDF_PARAMS_INVALID
import app.seguridad.crypto.KdfParams
import app.seguridad.crypto.Secret
import app.seguridad.crypto.encryptStream
import app.seguridad.crypto.encryptText
import app.seguridad.crypto.newHeader
import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoException
import app.seguridad.nucleo.NucleoFormatos
import app.seguridad.nucleo.NucleoNativo
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.OutputStream
import java.security.SecureRandom
import java.util.Base64
import java.util.Random

/**
 * 3.0, parte 2, tarea 2.4: `SG1:` en Rust contra el código de la v2.1.2, con más tamaños y textos que [CaracterizacionTest]
 * (que sigue siendo la foto de antes), y lo que el puente dice por sí mismo: sus códigos y sus reservas.
 */
class TextoDiferencialTest {
    private val clave = ByteArray(32) { (it * 7 + 1).toByte() }
    private val conClave = Secreto.Clave(clave)
    private val conContrasena = Secreto.Contrasena("contraseña de prueba 🔐")
    private val barata = Coste(64, 1, 2)
    private val tamanos = listOf(0, 1, 15, 16, 17, 1_000, 70_000)

    /** [n] bytes de UTF-8, con caracteres de uno a cuatro. */
    private fun claro(n: Int): String {
        val s = StringBuilder()
        var quedan = n
        var i = 0
        while (quedan > 0) {
            val c = listOf("a", "ñ", "€", "🔐")[i++ % 4].takeIf { it.toByteArray().size <= quedan } ?: "z"
            s.append(c)
            quedan -= c.toByteArray().size
        }
        return s.toString().also { assertEquals(n, it.toByteArray().size) }
    }

    private fun cadaUno(f: (alg: Int, secreto: Secreto, claro: String, nombre: String) -> Unit) {
        for (alg in 1..6) for ((como, secreto) in listOf("contraseña" to conContrasena, "clave" to conClave)) for (n in tamanos) {
            f(alg, secreto, claro(n), "algoritmo $alg con $como, $n bytes")
        }
    }

    @Test fun mismosBytes() {
        val foto = Foto("SG1")
        cadaUno { alg, secreto, claro, nombre ->
            foto.escribe(nombre, listOf(16, 12), alg.toLong()) { l, azar -> l.sg1Cifrar(claro, secreto, alg, barata, azar).toByteArray() }
        }
    }

    @Test fun cadaUnoAbreLoDelOtro() = cadaUno { alg, secreto, claro, nombre ->
        assertEquals("$nombre: hoy abre lo de la 2.1.2", claro, Hoy.sg1Abrir(DeLa212.sg1Cifrar(claro, secreto, alg, barata, AleatorioFijo(5)), secreto))
        assertEquals("$nombre: la 2.1.2 abre lo de hoy", claro, DeLa212.sg1Abrir(Hoy.sg1Cifrar(claro, secreto, alg, barata, AleatorioFijo(6)), secreto))
    }

    @Test fun pegadoDesdeUnChat() {
        val foto = Foto("SG1 pegado")
        val texto = "Nos vemos el lunes."
        val token = DeLa212.sg1Cifrar(texto, conClave, 2, barata, AleatorioFijo(1))
        for ((nombre, t) in mapOf(
            "en líneas de 76" to token.chunked(76).joinToString("\r\n"),
            "de una en una" to token.toList().joinToString("\n"),
            "sangrado y con espacios al final" to token.chunked(30).joinToString("") { "\t  $it \u00A0\n" },
            "con espacios de anchura cero ni uno" to token.chunked(10).joinToString("\u2009"),
            "con el espacio de los textos en chino" to "\u3000$token\u3000",
        )) assertEquals(nombre, texto, foto.bien(nombre) { it.sg1Abrir(t, conClave) })
        for ((nombre, t) in mapOf(
            "con una cita" to "> $token", "con un punto" to "$token.", "entre comillas" to "«$token»", "con texto detrás" to "$token Gracias",
            "un espacio de anchura cero" to token.take(20) + "\u200B" + token.drop(20), "la marca de orden" to "\uFEFF$token", "un guion blando" to token.take(20) + "\u00AD" + token.drop(20),
            "la línea siguiente de los mainframes" to token.take(20) + "\u0085" + token.drop(20),
        )) assertTrue(nombre, foto.igual(nombre) { it.sg1Abrir(t, conClave) } is Desenlace.Mal)
    }

    /** El código con que el núcleo rechaza [token], o null si lo abre. Con la clave, sin pasar por `decryptText`. */
    private fun codigo(token: String): Codigo? = codigo { NucleoFormatos.textoAbrir(token.toCharArray(), 1, null, clave, Lado.MONTON) }

    private fun codigo(f: () -> Any?): Codigo? {
        assertTrue(Nucleo.cargar())
        return try {
            f()
            null
        } catch (e: NucleoException) {
            e.codigo
        }
    }

    /**
     * Las 65 536 unidades, contra `Char.isWhitespace` de Kotlin, con la única excepción de [ESPACIOS_SOLO_DE_ANDROID]. Manda Android (R16-1, R35-1): la variante `pruebaAbort`
     * compara allí las respuestas con una copia de la lista, que se comprueba aquí, y dice cuáles cambian.
     */
    @Test fun espaciosDeKotlin() {
        val delNucleo = (0..0xFFFF).filter { codigo("S${it.toChar()}G1:AAAA") != Codigo.SIN_PREFIJO }
        mismosEspaciosSalvoLosDeAndroid("Rust y Kotlin", delNucleo.toSet(), (0..0xFFFF).filter { it.toChar().isWhitespace() }.toSet())
        // The copy of the list that the test variant compares with Android's answers.
        val art = generateSequence(File(".").absoluteFile) { it.parentFile }.map { File(it, "app/src/pruebaAbort/java/app/seguridad/pruebaabort/ComprobarArt.kt") }.first { it.isFile }
        val copia = Regex("""0x([0-9A-F]+)\.\.0x([0-9A-F]+)""").findAll(art.readText().substringAfter("ESPACIOS_DEL_NUCLEO = listOf(").substringBefore("\n)"))
            .flatMap { it.groupValues[1].toInt(16)..it.groupValues[2].toInt(16) }.toList()
        assertEquals("la lista de ComprobarArt.kt", delNucleo, copia)
    }

    /** R35-1: con U+180E en cualquier sitio, un `SG1:` de la 2.1.2 se abre, como en la 2.1.2 en Android. */
    @Test fun elEspacioQueSoloQuitaAndroid() {
        val token = DeLa212.sg1Cifrar("Nos vemos el lunes.", conClave, 2, barata, AleatorioFijo(1))
        for (t in listOf("\u180E$token", "S\u180E" + token.drop(1), token.take(40) + "\u180E" + token.drop(40), "$token\u180E")) {
            assertEquals("Nos vemos el lunes.", Hoy.sg1Abrir(t, conClave))
            assertTrue("the oracle on the JVM does not", runCatching { DeLa212.sg1Abrir(t, conClave) }.isFailure)
        }
    }

    /** Lo que acepta el decodificador del JDK, y los mismos bytes: los que sobran, el relleno y los dos alfabetos. */
    @Test fun base64DelJdk() {
        fun jdk(t: String) = runCatching { Base64.getUrlDecoder().decode(t) }.getOrNull()
        // Con menos de 28 bytes no hay cabecera: o es 15, o el Base64 estaba bien y es 9.
        val sueltos = listOf('A', 'Q', 'h', '9', '-', '_', '=', '=', '+', '/', 'ñ', 'Ł', '.')
        val azar = Random(1)
        var bien = 0
        var mal = 0
        for (i in 0 until 60_000) {
            val t = String(CharArray(azar.nextInt(11)) { sueltos[azar.nextInt(if (i % 2 == 0) 6 else sueltos.size)] }) + "=".repeat(azar.nextInt(4))
            val espera = if (jdk(t) == null) Codigo.DANADO else Codigo.FORMATO_NO_COMPATIBLE
            if (espera == Codigo.DANADO) mal++ else bien++
            assertEquals("«$t»", espera, codigo("SG1:$t"))
        }
        assertTrue("$bien y $mal", bien > 5_000 && mal > 5_000)
        // Con un token de verdad los bytes importan: el claro mide de 0 a 2 más, y la cola cambia los bits que sobran.
        val foto = Foto("SG1, Base64")
        for (n in 0..2) {
            val token = DeLa212.sg1Cifrar(claro(n), conClave, 1, barata, AleatorioFijo(8))
            for (cola in ('A'..'Z') + ('a'..'z') + ('0'..'9') + listOf('-', '_', '+', '/')) for (relleno in listOf("", "=", "==", "===")) {
                foto.igual("$n bytes, «$cola$relleno»") { it.sg1Abrir(token.dropLast(1) + cola + relleno, conClave) }
            }
        }
        foto.vistos("El texto cifrado está incompleto o dañado", GENERICO)
    }

    /** Los códigos del puente, uno por uno y en su orden. */
    @Test fun losCodigosDeAbrir() {
        fun sg1(b: ByteArray) = "SG1:" + Base64.getUrlEncoder().withoutPadding().encodeToString(b)
        val c = Base64.getUrlDecoder().decode(DeLa212.sg1Cifrar("a", conContrasena, 1, Coste(8, 1, 1), AleatorioFijo(2)).drop(4))
        val k = Base64.getUrlDecoder().decode(DeLa212.sg1Cifrar("a", conClave, 1, barata, AleatorioFijo(2)).drop(4))
        for ((espera, t) in listOf(
            Codigo.SIN_PREFIJO to "+", Codigo.DANADO to "SG1:+", Codigo.FORMATO_NO_COMPATIBLE to sg1(c.con(0 to 1, 2 to 9)), Codigo.FORMATO_VERSION to sg1(c.con(2 to 9, 3 to 2)),
            Codigo.FORMATO_OTRO_TIPO to sg1(c.con(3 to 2, 4 to 9)), Codigo.ALGORITMO_DESCONOCIDO to sg1(c.con(4 to 9, 5 to 2)), Codigo.DERIVACION_DESCONOCIDA to sg1(c.con(5 to 2, 10 to 0)),
            Codigo.KDF_PARAMETROS_INVALIDOS to sg1(c.con(10 to 0)), Codigo.AUTENTICACION to sg1(c.copyOf(55)), Codigo.PIDE_CONTRASENA to sg1(c), Codigo.AUTENTICACION to sg1(k.con(k.size - 1 to 0, k.size - 2 to 0)), null to sg1(k),
        )) assertEquals(t, espera, codigo(t))
        fun abrir(t: ByteArray, contrasena: String, monton: Long = Lado.MONTON) = codigo { NucleoFormatos.textoAbrir(sg1(t).toCharArray(), 0, contrasena.toCharArray(), null, monton) }
        assertEquals(Codigo.PIDE_CLAVE, abrir(k, "\uD800"))
        assertEquals(Codigo.CONTRASENA_NO_ES_TEXTO, abrir(c, "\uD800"))
        assertEquals(Codigo.KDF_NO_CABE, abrir(c.con(7 to 2, 9 to 0), "\uD800", 1024)) // 128 MiB
        assertEquals(Codigo.KDF_NO_CABE, abrir(c.con(7 to 2, 9 to 0), "a", -1))
    }

    /** Lo que Kotlin nunca manda: un error, y nunca un cierre. */
    @Test fun argumentosQueNoValen() {
        val token = DeLa212.sg1Cifrar("a", conClave, 1, barata, AleatorioFijo(2)).toCharArray()
        val pw = "a".toCharArray()
        fun abrir(tipo: Int, contrasena: CharArray?, clave: ByteArray?) = codigo { NucleoFormatos.textoAbrir(token, tipo, contrasena, clave, Lado.MONTON) }
        fun cifrar(tipo: Int = 1, contrasena: CharArray? = null, clave: ByteArray? = this.clave, alg: Int = 1, sal: Int = 16, nonce: Int = 12) =
            codigo { NucleoFormatos.textoCifrar(byteArrayOf(1), tipo, contrasena, clave, alg, 8, 1, 1, Lado.MONTON, ByteArray(sal), ByteArray(nonce)) }
        val casos = mapOf(
            "tipo 2" to abrir(2, pw, clave), "sin contraseña" to abrir(0, null, clave), "sin clave" to abrir(1, pw, null), "clave de 31" to abrir(1, null, ByteArray(31)),
            "cifrar, tipo -1" to cifrar(tipo = -1), "cifrar sin contraseña" to cifrar(tipo = 0), "cifrar sin clave" to cifrar(clave = null), "cifrado 0" to cifrar(alg = 0), "cifrado 7" to cifrar(alg = 7),
            "sal de 15" to cifrar(sal = 15), "nonce de 7" to cifrar(nonce = 7),
        )
        assertEquals(casos.mapValues { Codigo.ARGUMENTO_INVALIDO }, casos)
        assertEquals(null, cifrar())
    }

    /** El código 11 no dice qué tipo trae: el texto lo elige Kotlin por el byte 3 de la cabecera. Un test por cada texto. */
    private fun conTipo(tipo: Int): Desenlace {
        val bueno = Base64.getUrlDecoder().decode(DeLa212.sg1Cifrar("a", conClave, 1, barata, AleatorioFijo(2)).drop(4))
        val token = "SG1:" + Base64.getUrlEncoder().withoutPadding().encodeToString(bueno.con(3 to tipo))
        // También con espacios por medio, antes de ese byte.
        return desenlace { Hoy.sg1Abrir(" S G1:" + token.drop(4).toList().joinToString("\n"), conClave) }
    }

    @Test fun unArchivoDiceQueEsUnArchivo() = assertEquals(Desenlace.Mal("CryptoFailure", "Esto es un archivo cifrado"), conTipo(2))

    @Test fun cualquierOtroTipoDiceQueEsUnTexto() {
        for (tipo in listOf(0, 3, 0x7F, 0x80, 0xFF)) assertEquals("tipo $tipo", Desenlace.Mal("CryptoFailure", "Esto es un texto cifrado"), conTipo(tipo))
    }

    /**
     * Cada reserva de la llamada, una detrás de otra: las de la derivación (la copia de la contraseña, su UTF-8 y los bloques) dicen
     * el texto de Argon2id que toca a su coste, y las demás son un `OutOfMemoryError`, como hoy. Nada más, y nunca un cierre.
     */
    @Test fun sinMemoria() {
        fun cada(nombre: String, f: () -> Unit): Map<String, Int> {
            val vistos = sortedMapOf<String, Int>()
            for (n in 1..20) {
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
            throw AssertionError("$nombre: más de 20 reservas")
        }
        assertTrue(Nucleo.cargar())
        val oom = "OutOfMemoryError"
        for ((coste, texto) in listOf(Coste(8, 1, 1) to KDF_NO_MEMORY_NOW, Coste(65_537, 1, 1) to KDF_OUT_OF_MEMORY)) {
            val token = DeLa212.sg1Cifrar("hola", conContrasena, 1, coste, AleatorioFijo(1))
            assertEquals("cifrar con $coste", mapOf(texto to 3, oom to 2), cada("cifrar") { Hoy.sg1Cifrar("hola", conContrasena, 1, coste, AleatorioFijo(1)) })
            assertEquals("abrir con $coste", mapOf(texto to 3, oom to 2), cada("abrir") { Hoy.sg1Abrir(token, conContrasena) })
        }
        val token = DeLa212.sg1Cifrar("hola", conClave, 1, barata, AleatorioFijo(1))
        assertEquals("cifrar con clave", mapOf(oom to 2), cada("cifrar") { Hoy.sg1Cifrar("hola", conClave, 1, barata, AleatorioFijo(1)) })
        assertEquals("abrir con clave", mapOf(oom to 2), cada("abrir") { Hoy.sg1Abrir(token, conClave) })
    }

    /** Lo descifrado sale en bytes, tal cual: leerlo como texto es de Kotlin. */
    @Test fun losBytesSalenTalCual() {
        val raros = "ff00eda080efbbbf61".hexToByteArray()
        val token = NucleoFormatos.textoCifrar(raros, 1, null, clave, 6, 0, 0, 0, Lado.MONTON, ByteArray(16), ByteArray(12))
        assertArrayEquals(raros, NucleoFormatos.textoAbrir(CharArray(token.size) { token[it].toInt().toChar() }, 1, null, clave, Lado.MONTON))
    }

    /**
     * B-2 of the review of task 2.3: the header keeps the passes and the lanes in a byte, so 257 would be written as 1 and the
     * core, which reads the header, would derive with one pass. A cost out of bounds never gets to a header.
     */
    @Test
    fun unCosteQueNoCabeEnLaCabeceraNoLlegaAElla() {
        val secreto = Secret.Password("contraseña".toCharArray())
        val rng = SecureRandom()
        for (p in listOf(KdfParams(8192, 257, 1), KdfParams(8192, 1, 257), KdfParams(8192, 256 + 3, 256 + 1), KdfParams(8192, 11, 1), KdfParams(7, 1, 1))) {
            val casos = listOf<Pair<String, () -> Unit>>(
                "the header of a text" to { newHeader(Header.KIND_TEXT, Aead.AES_256_GCM, secreto, p, rng) },
                "the header of a file" to { newHeader(Header.KIND_FILE, Aead.AES_256_GCM, secreto, p, rng) },
                "a text" to { encryptText("a", secreto, kdf = p) },
                "a file" to { encryptStream(ByteArrayInputStream(ByteArray(1)), SinEscribir, "a.txt", secreto, kdf = p) },
            )
            for ((caso, f) in casos) assertEquals("$caso, $p", KDF_PARAMS_INVALID, (runCatching(f).exceptionOrNull() as? CryptoFailure)?.message)
        }
        // A key does not derive: its cost is not used, as always.
        assertEquals(Header.KDF_RAW_KEY_HKDF, newHeader(Header.KIND_FILE, Aead.AES_256_GCM, Secret.RawKey(ByteArray(32)), KdfParams(8192, 257, 1), rng).kdfId)
    }

    private object SinEscribir : OutputStream() {
        override fun write(b: Int) = error("nothing is written")
    }
}
