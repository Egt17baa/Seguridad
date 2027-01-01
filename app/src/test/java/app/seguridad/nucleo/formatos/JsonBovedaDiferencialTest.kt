// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.nucleo.Bloque
import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoException
import app.seguridad.nucleo.NucleoNativo
import app.seguridad.oraculo.crypto.Aead
import app.seguridad.oraculo.crypto.CryptoFailure
import app.seguridad.oraculo.crypto.aead
import app.seguridad.oraculo.vault.EntryType
import app.seguridad.oraculo.vault.FieldKind
import app.seguridad.oraculo.vault.NotesFormat
import app.seguridad.oraculo.vault.SortOrder
import app.seguridad.oraculo.vault.TagColor
import app.seguridad.oraculo.vault.VaultCrypto
import app.seguridad.oraculo.vault.VaultData
import app.seguridad.oraculo.vault.VaultFile
import app.seguridad.oraculo.vault.VaultKdf
import app.seguridad.oraculo.vault.dataAad
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.descriptors.elementDescriptors
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64
import kotlin.random.Random

/**
 * 3.0, parte 3, tarea 3.8: el JSON de la bóveda en Rust contra el de la v2.1.2. Cada caso pasa por los dos lados en [vuelta] y en
 * [archivo]: aceptan o rechazan lo mismo y, si aceptan, escriben los mismos bytes. Aquí se fijan además las reglas que
 * [CaracterizacionTest.bovedaJson] no fija, clase de campo por clase de campo.
 */
class JsonBovedaDiferencialTest {
    private val clave = ByteArray(32) { 9 }

    @Before fun conElNucleo() = assertTrue(Nucleo.cargar())

    /**
     * Lo que la v2.1.2 escribe de lo que lee de [json], o nulo si no lo lee; y el núcleo hace lo mismo. La única diferencia es el
     * UTF-8 de un sustituto, donde el núcleo hace lo de Android ([comoAndroid]).
     */
    private fun vuelta(json: ByteArray, version: Int = 4): String? {
        val sale = vueltaDeLaApp(json, version)
        val android = comoAndroid(json)
        val espera = if (android === json) sale else vueltaDeLaApp(android, version)
        // Se comparan los textos: el núcleo solo escribe UTF-8 bien formado, y si no, se vería aquí un U+FFFD de más.
        if (espera != vueltaDelNucleo(json, version)) assertEquals("versión $version: ${json.decodeToString().take(2_000)}", espera, vueltaDelNucleo(json, version))
        return sale
    }

    private fun vueltaDelNucleo(json: ByteArray, version: Int = 4): String? = try {
        NucleoNativo.probarJsonLeer(json, version).decodeToString(throwOnInvalidSequence = true)
    } catch (e: NucleoException) {
        assertEquals(Codigo.DANADO, e.codigo)
        null
    }

    /** [json] con los U+FFFD que Android pone donde la JVM pone uno solo: tres por un sustituto en UTF-8 y dos si está cortado (R69-7). */
    private fun comoAndroid(json: ByteArray): ByteArray {
        fun b(i: Int) = json.getOrElse(i) { 0 }.toInt() and 0xFF
        if (json.indices.none { b(it) == 0xED && b(it + 1) in 0xA0..0xBF }) return json
        val sale = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < json.size) {
            val cuantos = if (b(i) != 0xED || b(i + 1) !in 0xA0..0xBF) 0 else if (b(i + 2) in 0x80..0xBF) 3 else 2
            if (cuantos == 0) sale.write(b(i)) else repeat(cuantos) { sale.write("\uFFFD".toByteArray()) }
            i += maxOf(cuantos, 1)
        }
        return sale.toByteArray()
    }

    /** El archivo exterior: los campos que leen los dos, con lo que da cada Base64 al decodificarlo; nulo si no se lee. */
    private fun archivo(json: ByteArray): VaultFile? {
        val f = try {
            VaultCrypto.decodeFile(comoAndroid(json).decodeToString())
        } catch (_: CryptoFailure) {
            null
        }
        fun base64(t: String): List<Any> = try {
            listOf(0L, Base64.getDecoder().decode(t).toHexString())
        } catch (_: IllegalArgumentException) {
            listOf(Codigo.AUTENTICACION.valor.toLong(), "")
        }
        val espera = f?.let {
            listOf<Any>(it.format.toByteArray().toHexString(), listOf(it.version.toLong(), it.kdf.memoryKiB.toLong(), it.kdf.iterations.toLong(), it.kdf.parallelism.toLong(), it.masterCheckedAt, it.revision), it.salt.toByteArray().toHexString(), it.wrappedKey.toByteArray().toHexString()) +
                base64(it.salt) + base64(it.wrappedKey) + base64(it.data)
        }
        val da = try {
            val p = Bloque.leer(NucleoNativo.probarJsonArchivo(json), 10)
            fun hex(i: Int) = Bloque.bytes(p[i]).toHexString()
            fun numeros(i: Int) = Bloque.numeros(p[i]).toList()
            listOf(hex(0), numeros(1), hex(2), hex(3), numeros(4).single(), hex(5), numeros(6).single(), hex(7), numeros(8).single(), hex(9))
        } catch (e: NucleoException) {
            assertEquals(Codigo.FORMATO_NO_COMPATIBLE, e.codigo)
            null
        }
        if (espera != da) assertEquals(json.decodeToString().take(2_000), espera, da)
        return f
    }

    /**
     * No leerlo es un [CryptoFailure] o, solo si los datos se acaban dentro de un número entre comillas, una
     * [StringIndexOutOfBoundsException] (diferencia 11 de la §2.2, R73). Cualquier otra excepción es un fallo.
     */
    private fun vueltaDeLaApp(json: ByteArray, version: Int): String? = try {
        leeYEscribe(json, version)
    } catch (_: CryptoFailure) {
        null
    } catch (e: StringIndexOutOfBoundsException) {
        if (!numeroCortado.containsMatchIn(json.decodeToString())) throw e
        null
    }

    private val numeroCortado = Regex(""":\s*"-?[0-9][-+0-9eE]*$""")

    private fun leeYEscribe(json: ByteArray, version: Int): String {
        val f = VaultFile(format = VaultFile.FORMAT, version = version, kdf = VaultKdf(1024, 1, 1), salt = "", wrappedKey = "", data = "")
        val nonce = ByteArray(12)
        val sellado = Base64.getEncoder().encodeToString(nonce + aead(Aead.AES_256_GCM, true, clave, nonce, dataAad(f, version), json))
        val leida = VaultCrypto.read(f.copy(data = sellado), clave)
        // Se escribe en UTF-8: un sustituto suelto ya no está.
        return VaultCrypto.readJson(VaultCrypto.write(f.copy(version = 4), clave, leida), clave)
    }

    private fun vuelta(json: String, version: Int = 4) = vuelta(json.toByteArray(), version)

    private fun uno(campos: String) = """{"entries":[{"id":"a","type":"NOTE","title":"t",$campos}]}"""

    /** Cada caso, con lo que dan sus campos detrás de las dos fechas; nulo si no se lee. */
    private fun campos(vararg casos: Pair<String, String?>) {
        for ((entra, sale) in casos) {
            assertEquals(entra, sale?.let { uno("\"createdAt\":1,\"updatedAt\":2$it") }, vuelta(uno("\"createdAt\":1,\"updatedAt\":2,$entra")))
        }
    }

    private fun archivoCon(campo: String, v: String): VaultFile? {
        val campos = mapOf("version" to "4", "memoryKiB" to "1024", "iterations" to "1", "parallelism" to "1", "masterCheckedAt" to "1", "revision" to "5") + (campo to v)
        fun c(n: String) = "\"$n\":${campos[n]}"
        return archivo("""{"format":"seguridad-vault",${c("version")},"kdf":{${c("memoryKiB")},${c("iterations")},${c("parallelism")}},"salt":"","wrappedKey":"","data":"",${c("masterCheckedAt")},${c("revision")}}""".toByteArray())
    }

    /** Cada número del archivo exterior, si es un `Int`, y cómo se mira. */
    private val enElArchivo = listOf<Triple<String, Boolean, (VaultFile) -> Number>>(
        Triple("version", true) { it.version }, Triple("memoryKiB", true) { it.kdf.memoryKiB }, Triple("iterations", true) { it.kdf.iterations },
        Triple("parallelism", true) { it.kdf.parallelism }, Triple("masterCheckedAt", false) { it.masterCheckedAt }, Triple("revision", false) { it.revision },
    )
    // El sitio del número es «#». Con un valor que no es el de por defecto, se escribe donde estaba.
    private fun entrada(campos: String) = """{"entries":[{"id":"a","type":"NOTE","title":"t",$campos}]}"""
    private val enLosDatos = listOf(
        true to """{"templatesVersion":#}""", true to """{"folders":[{"id":"","name":"","order":#}]}""", false to """{"lastCheckedBackupAt":#}""", false to """{"lastUnlockAt":#}""",
        true to entrada(""""createdAt":3,"updatedAt":3,"rotateMonths":#"""), true to """{"entries":[{"id":"a","type":"NOTE","title":"t","totp":{"secret":"","digits":#},"createdAt":3,"updatedAt":3}]}""",
        true to """{"entries":[{"id":"a","type":"NOTE","title":"t","totp":{"secret":"","period":#},"createdAt":3,"updatedAt":3}]}""",
        false to entrada(""""createdAt":#,"updatedAt":3"""), false to entrada(""""createdAt":3,"updatedAt":#"""),
        false to entrada(""""createdAt":3,"updatedAt":3,"passwordHistory":[{"password":"","changedAt":#}]"""),
        false to entrada(""""createdAt":3,"updatedAt":3,"attachments":[{"id":"","name":"","size":#,"sha256":"","key":""}]"""),
        false to entrada(""""createdAt":3,"updatedAt":3,"verifiedAt":#"""),
        false to entrada(""""createdAt":3,"updatedAt":3,"history":[{"savedAt":#,"entry":{"id":"","type":"NOTE","title":"","createdAt":3,"updatedAt":3}}]"""),
        false to entrada(""""createdAt":3,"updatedAt":3,"deletedAt":#"""), false to entrada(""""createdAt":3,"updatedAt":3,"expiresAt":#"""),
        false to entrada(""""createdAt":3,"updatedAt":3,"lastUsedAt":#"""), false to entrada(""""createdAt":3,"updatedAt":3,"passwordChangedAt":#"""),
    )

    /**
     * En cada `Int` y en cada `Long`, de los datos y del archivo, lo mismo: el valor, o que no se lee. Uno que no cabe en un `Int`
     * se rechaza; nunca se corta.
     */
    @Test fun losEnterosDeLaApp() {
        for ((t, vale) in listOf(
            "2147483648" to (1L shl 31), "2147483647" to Int.MAX_VALUE.toLong(), "-2147483648" to Int.MIN_VALUE.toLong(), "-2147483649" to -2147483649, "4294967301" to 4294967301,
            "9223372036854775807" to Long.MAX_VALUE, "9223372036854775808" to null, "-9223372036854775808" to Long.MIN_VALUE, "-9223372036854775809" to null,
            // Con más de 64 bits, a veces da la vuelta y a veces no se lee.
            "18446744073709551615" to null, "18446744073709551616" to 0L, "18446744073709551621" to 5L, "-18446744073709551621" to -5L, "18446744075857035264" to (1L shl 31), "36893488147419103237" to 5L,
            "99999999999999999999" to null, "-99999999999999999999" to null,
            "\"5\"" to 5L, "\"-5\"" to -5L, "\"4e0\"" to 4L, "007" to 7L, "-007" to -7L, "-0" to 0L,
            "\"\"" to null, "\" 5\"" to null, "\"5 \"" to null, "\"5" to null, "-" to null, "+4" to null, "4.0" to null, "5-" to null, "5x" to null, "5~" to null, "0x4" to null, "true" to null, "null5" to null, "\u0663" to null,
            // El exponente: 300000e-5 da 3.0000000000000004.
            "300000e-5" to null, "40e-1" to 4L, "4e1" to 40L, "4E1" to 40L, "4e" to 4L, "4e+" to 4L, "4e-" to 4L, "4e-+1" to 40L, "40e1-" to 4L, "4e1-" to null, "4e1e1" to null, "4e1.0" to null, "e5" to null, "-e" to 0L, "-e5" to 0L,
            "4e18446744073709551616" to 4L, "4e9223372036854775808" to 0L, "9007199254740993e0" to 9007199254740992, "9223372036854775000e0" to 9223372036854774784, "9223372036854775807e0" to null, "-9223372036854775808e0" to Long.MIN_VALUE,
            "1e18" to 1_000_000_000_000_000_000, "92e17" to 9_200_000_000_000_000_000, "93e17" to null, "-93e17" to null, "1e19" to null, "-1e19" to null, "0e308" to 0L, "0e309" to null, "0e-400" to 0L,
            "5e-19" to null, "1e-323" to null, "1e-324" to 0L, "1e-400" to 0L, "123456789e-5" to null,
        )) {
            for ((campo, esInt, da) in enElArchivo) {
                assertEquals("$campo $t", vale?.takeIf { !esInt || it == it.toInt().toLong() }, archivoCon(campo, t)?.let { da(it).toLong() })
            }
            for ((esInt, json) in enLosDatos) {
                val n = vale?.takeIf { !esInt || it == it.toInt().toLong() }
                // El de por defecto no se escribe: se compara con lo que da ese número escrito como siempre.
                assertEquals("$t en $json", n?.let { vuelta(json.replace("#", "$it")) }, vuelta(json.replace("#", t)))
                if (n != null && n !in 0L..1L) assertEquals("$n en $json", json.replace("#", "$n"), vuelta(json.replace("#", "$n")))
            }
        }
    }

    @Test fun losBooleanos() {
        val si = ""","favorite":true"""
        campos(
            """"favorite":true""" to si, """"favorite":TRUE""" to si, """"favorite":tRuE""" to si, """"favorite":"true"""" to si, """"favorite":"TRUE"""" to si, """"favorite":"false"""" to "", """"favorite":null""" to "",
            """"favorite":true,"favorite":null""" to si,
            """"favorite":"true""" to null, """"favorite":true"""" to null, """"favorite":"true """" to null, """"favorite":truex""" to null, """"favorite":"null"""" to null, """"favorite":nullx""" to null, """"favorite":fals""" to null, """"favorite":1""" to null,
        )
    }

    /** Un `null` y un enumerado que no se conoce, según el campo tenga valor por defecto, pueda ser `null` o sea obligatorio. */
    @Test fun elNullYLosEnumerados() {
        val limitado = ""","notesFormat":"LIMITED""""
        campos(
            // Con la clave repetida, el null no quita lo que hubiera.
            """"tags":["x"],"tags":null""" to ""","tags":["x"]""", """"notesFormat":"LIMITED","notesFormat":null""" to limitado, """"notesFormat":"LIMITED","notesFormat":"ZZ"""" to limitado,
            """"notesFormat":"LIM\u0049TED"""" to limitado, """"notesFormat":"limited"""" to "", """"notesFormat":7""" to null, """"notesFormat":LIMITED""" to null, """"notesFormat":[]""" to null,
            // Salvo que el campo pueda ser null.
            """"folderId":"x","folderId":null""" to "", """"deletedAt":5,"deletedAt":null""" to "", """"folderId":7""" to null, """"totp":null""" to "", """"totp":{}""" to null, """"totp":[]""" to null, """"totp":{"secret":null}""" to null,
            """"fields":[{"id":"","name":"","kind":"NOPE","value":""}]""" to null, """"fields":[{"id":"","name":"","kind":null,"value":""}]""" to null,
            """"fields":[{"id":"","name":"","kind":"DATE","value":"","expires":null}]""" to ""","fields":[{"id":"","name":"","kind":"DATE","value":""}]""",
            """"totp":{"secret":"s"},"totp":null""" to "", """"expiresAt":5,"expiresAt":null""" to "", """"rotateMonths":5,"rotateMonths":null""" to "", """"lastUsedAt":5,"lastUsedAt":null""" to "", """"passwordChangedAt":5,"passwordChangedAt":null""" to "",
            """"type":"note"""" to null, """"type":null""" to null, """"title":null""" to null, """"rotateMonths":0,"expiresAt":0""" to ""","expiresAt":0,"rotateMonths":0""",
        )
    }

    @Test fun lasComas() {
        campos(
            // Entre dos miembros de un objeto puede faltar; en una lista, no. Y no puede sobrar.
            """"favorite":True"tags":["b"]""" to ""","favorite":true,"tags":["b"]""", """"folderId":null"tags":["b"] "favorite":false""" to ""","tags":["b"]""",
            """"notes":"",""" to null, """"notes":"",,"url":""""" to null, """"tags":["a","a"]""" to ""","tags":["a","a"]""", """"tags":["a" "b"]""" to null, """"tags":[,"a"]""" to null, """"tags":["a",]""" to null,
            """"tags":["a",,"b"]""" to null, """"tags":[null]""" to null, """"tags":["a"}""" to null, """"tags":[1]""" to null,
        )
        for (mal in listOf("""{,"name":"x"}""", """{"name":"x",}""", """{"name" "x"}""", """{"name":"x"]""")) assertEquals(mal, null, vuelta(mal))
    }

    /** Lo de una clave que no se conoce: dentro de una lista o de un objeto, casi cualquier cosa. */
    @Test fun loQueSeSalta() {
        for (bien in listOf("nada", "\u007F", "1.5e400", "tré", "\"x\" ", "null", "[1 2 3]", "[,,:]", "{\"a\"}", "[a\\b]", "[\u0001]", "[[],{}]", "[a\"b\"]", "[\"]\"]", "{\"\\\"}\":1}")) {
            for (sigue in listOf(",", " ")) """{"z":$bien$sigue"name":"q"}""".let { assertEquals(it, """{"name":"q"}""", vuelta(it)) }
        }
        for (mal in listOf("", "\u0001", "\\", "nada nada", "a\"b\"", "[}", "{]", "[", "[\"", "\"a\\x\"", "\"a\\ud8\"", "{\"a\":\"\\q\"}", "[]]")) {
            """{"z":$mal,"name":"q"}""".let { assertEquals(it, null, vuelta(it)) }
        }
    }

    @Test fun conjuntosYMapas() {
        fun vista(f: String) = """{"views":[{"id":"v","name":"n","filter":$f}]}"""
        for ((entra, sale) in listOf(
            // La posición de la primera y el valor de la última.
            """{"tagColors":{"a":"RED","b":"BLUE","a":"GREEN","c":"GRAY","b":"TEAL","a":"PURPLE"}}""" to """{"tagColors":{"a":"PURPLE","b":"TEAL","c":"GRAY"}}""",
            // Se comparan las unidades, no lo que se escribe de ellas.
            """{"tagColors":{"\ud800":"RED","\ud801":"BLUE","?":"RED"}}""" to """{"tagColors":{"?":"RED","?":"BLUE","?":"RED"}}""",
            """{"tagColors":{}}""" to "{}", """{"tagColors":{"a":"RED" "b":"BLUE"}}""" to null, """{"tagColors":{"a":"RED",}}""" to null, """{"tagColors":{"a":"NOPE"}}""" to null, """{"tagColors":{"a":null}}""" to null,
            """{"tagColors":{"a"}}""" to null, """{"tagColors":[]}""" to null,
            """{"folders":[{"id":"","name":"","parentId":"x","parentId":null}]}""" to """{"folders":[{"id":"","name":""}]}""", vista("""{"folderId":"x","folderId":null}""") to vista("{}"),
            vista("{}") to vista("{}"), vista("null") to null, vista("""{"types":["ZZ"]}""") to null, vista("""{"types":null,"tags":null,"folderId":null,"sort":null}""") to vista("{}"),
            vista("""{"types":["SEED","NOTE","SEED"],"tags":["b","a","b","c","a"],"sort":"ZZ"}""") to vista("""{"types":["SEED","NOTE"],"tags":["b","a","c"]}"""),
        )) assertEquals(entra, sale, vuelta(entra))
    }

    /** Lo que se escribe: los controles, la comilla y la barra con su escape, y un sustituto suelto como «?». */
    @Test fun loQueSeEscribe() {
        val controles = (0..0x1F).joinToString("") { "\\u%04x".format(it) }
        val cortos = mapOf(8 to "\\b", 9 to "\\t", 10 to "\\n", 12 to "\\f", 13 to "\\r")
        assertEquals("""{"name":"${(0..0x1F).joinToString("") { cortos[it] ?: "\\u%04x".format(it) }}\"\\/${"\u007F\u0080\u2028"}"}""", vuelta("""{"name":"$controles\"\\\/\u007f\u0080\u2028"}"""))
        assertEquals("""{"name":"?"}""", vuelta("""{"name":"\ud800"}"""))
        assertEquals("{\"name\":\"\uD800\uDC00??a\"}", vuelta("""{"name":"\ud800\udc00\udc00\ud800a"}"""))
    }

    private fun nombreEnHex(hex: String) = vuelta("{\"name\":\"".toByteArray() + hex.hexToByteArray() + "\"}".toByteArray())

    /** El UTF-8 malo que la JVM y Android sustituyen igual. */
    @Test fun elUtf8Malo() {
        for ((hex, sale) in listOf(
            "e2827cf09f987cf09f" to "\uFFFD|\uFFFD|\uFFFD", "c080fffe" to "\uFFFD\uFFFD\uFFFD\uFFFD", "e1805c6ec3b1c3" to "\uFFFD\\nñ\uFFFD", "f4908080" to "\uFFFD\uFFFD\uFFFD\uFFFD", "e08080" to "\uFFFD\uFFFD\uFFFD",
            "ed7ced9f7ced9fbf" to "\uFFFD|\uFFFD|\uD7FF",
        )) assertEquals(hex, "{\"name\":\"$sale\"}", nombreEnHex(hex))
    }

    /**
     * Donde no lo hacen igual: `ED` seguido de `A0` a `BF`, que en UTF-8 sería un sustituto. La JVM pone un U+FFFD; Android, tres si está
     * entero y dos si está cortado, y manda Android (R69-7).
     */
    @Test fun elUtf8DeUnSustituto() {
        val malo = "\uFFFD"
        fun nombre(hex: String) = "{\"name\":\"".toByteArray() + hex.hexToByteArray() + "\"}".toByteArray()
        fun mira(hex: String, enLaJvm: String, enAndroid: String) {
            assertEquals(hex, "{\"name\":\"$enLaJvm\"}", nombreEnHex(hex))
            assertEquals(hex, "{\"name\":\"$enAndroid\"}", vueltaDelNucleo(nombre(hex)))
        }
        for ((hex, cuantos) in listOf("eda080" to 3, "edbfbf" to 3, "eda0" to 2, "edbf" to 2)) mira(hex, malo, malo.repeat(cuantos))
        mira("eda07cedbf5c6e", "$malo|$malo\\n", "$malo$malo|$malo$malo\\n")
        mira("eda0eda080", malo.repeat(2), malo.repeat(5))
    }

    /** Las versiones salen sin historial ni adjuntos, que se leen igual: si están mal, no se lee nada. */
    @Test fun lasVersionesDeLasVersiones() {
        fun e(mas: String = "") = """{"id":"a","type":"NOTE","title":"t","createdAt":1,"updatedAt":2$mas}"""
        fun con(dentro: String) = e(""","history":[{"savedAt":1,"entry":$dentro}]""")
        fun boveda(e: String) = """{"entries":[$e]}"""
        val adjunto = ""","attachments":[{"id":"a","name":"n","size":1,"sha256":"s","key":"k"}]"""
        val limpia = boveda(con(e()))
        assertEquals(limpia, vuelta(boveda(con(con(con(e(adjunto)))))))
        assertEquals(limpia, vuelta(boveda(con(e(adjunto)))))
        assertEquals(null, vuelta(boveda(con(con(e(""","notes":1"""))))))
        assertEquals(null, vuelta(boveda(con(con("null")))))
        val version = ""","history":[{"savedAt":1,"entry":${e()}}]"""
        // Con la entrada repetida, la última; y lo que le falta a una versión no lo toma de la anterior.
        assertEquals(limpia, vuelta(boveda(e(""","history":[{"savedAt":1,"entry":${e(""","notes":"x"""")},"entry":${e()}}]"""))))
        assertEquals(null, vuelta(boveda(e(""","history":[{"savedAt":1,"entry":${e()}},{"entry":${e()}}]"""))))
        assertEquals(null, vuelta(boveda(e(""","history":[{"savedAt":1,"entry":${e()}},{"savedAt":1}]"""))))
        assertEquals(limpia, vuelta(boveda(e("""$version,"history":null"""))))
        assertEquals(boveda(e()), vuelta(boveda(e("""$version,"history":[]"""))))
    }

    /** Los datos de una 2 o una 3 son la lista de entradas, y los de una 4 no. */
    @Test fun laListaDeAntes() {
        val e = """{"id":"a","type":"NOTE","title":"t","createdAt":1,"updatedAt":2}"""
        for (version in 2..3) {
            assertEquals("""{"entries":[$e,$e]}""", vuelta("[$e,$e]", version))
            assertEquals("{}", vuelta(" [ ] ", version))
            for (mal in listOf("{}", "null", "[null]", "[{}]", "[],")) assertEquals(mal, null, vuelta(mal, version))
        }
        assertEquals(null, vuelta("[]"))
    }

    /**
     * Unos datos cortados por cualquier sitio no se leen. Dentro de un número entre comillas, la v2.1.2 no da un [CryptoFailure] sino la
     * excepción de Java, y ninguna otra parte la da. El núcleo los rechaza como cualquier otro JSON a medias.
     */
    @Test fun losDatosCortados() {
        val json = """{"name":"12","lastUnlockAt":"-12e0","favorite":"true","views":[{"id":"1","name":"","filter":{"text":"5","weak":"true"}}],"folders":[{"id":"","name":"","order":"3"}],"tagColors":{"1":"RED"},"nueva":["1",{"a":"2"}]}"""
        assertEquals("{\"folders\":", vuelta(json)?.take(11))
        val conLaDeJava = json.indices.filter { n ->
            val cortado = json.take(n).toByteArray()
            assertEquals(json.take(n), null, vuelta(cortado))
            runCatching { leeYEscribe(cortado, 4) }.exceptionOrNull() is StringIndexOutOfBoundsException
        }
        // Desde la primera cifra hasta antes de las comillas de cierre.
        fun desde(cifra: String) = json.indexOf(cifra).let { it + 1..it + cifra.length }
        assertEquals(desde("12e0").toList() + desde("3").toList(), conLaDeJava)
    }

    /** También en la bóveda propia, y no solo en una copia: 16 niveles se leen y 17 no (`VaultCrypto.read`, antes de `copy`). */
    @Test fun laProfundidadDeLosDatos() {
        fun hondo(n: Int) = """{"nueva":${"[".repeat(n - 1)}${"]".repeat(n - 1)},"name":"[[[[[[[[[[[[[[[[[["}"""
        assertEquals("""{"name":"[[[[[[[[[[[[[[[[[["}""", vuelta(hondo(16)))
        for (n in listOf(17, 100_000)) assertEquals("$n", null, vuelta(hondo(n)))
    }

    /** Leer el archivo no mira su Base64: eso va después, en el orden de abrir (R73). Aquí, qué textos valen. */
    @Test fun elBase64DelArchivo() {
        fun vale(t: String) = runCatching { Base64.getDecoder().decode(t) }.isSuccess
        for ((base64, bien) in listOf("", "Zg", "Zg==", "Zh", "Zm8=", "Zm9v", "+/+/", "\\u005ag").map { it to true } +
            listOf("Z", "Zg=", "Zg===", "=", "-_-_", "Zm9v Zm9v", "Zm9v\\n", "Zmñ", "\\u0000AAA", "Zm8=A", "\\ud800AAA").map { it to false }) {
            val f = archivo("""{"format":"seguridad-vault","kdf":{"memoryKiB":1,"iterations":1,"parallelism":1},"salt":"$base64","wrappedKey":"$base64","data":"$base64"}""".toByteArray())!!
            for (t in listOf(f.salt, f.wrappedKey, f.data)) assertEquals(base64, bien, vale(t))
        }
    }

    /** Textos buenos, con relleno o sin él, y los mismos con un carácter cambiado: el núcleo los lee por grupos y da lo que Java (R90). */
    @Test fun elBase64PorGrupos() {
        val azar = Random(311)
        val alfabeto = ('A'..'Z') + ('a'..'z') + ('0'..'9') + listOf('+', '/')
        val otros = listOf('=', '-', '_', ' ', '\t', '\u0000', '\u007f', '%', '.', ',', '@', '[', '`', '{', ':', 'ñ', '\u0100', '\u0141', '\uFF21', '\uD800')
        fun lee(t: String): Boolean {
            val f = archivo("""{"format":"seguridad-vault","kdf":{"memoryKiB":1,"iterations":1,"parallelism":1},"salt":"$t","wrappedKey":"$t","data":"$t"}""".toByteArray())!!
            return runCatching { Base64.getDecoder().decode(f.data) }.isSuccess
        }
        var malos = 0
        repeat(5_000) {
            val bytes = ByteArray(azar.nextInt(100)).also(azar::nextBytes)
            val codifica = Base64.getEncoder().let { if (azar.nextInt(4) == 0) it.withoutPadding() else it }
            val bueno = codifica.encodeToString(bytes)
            assertTrue(bueno, lee(bueno))
            if (bueno.isNotEmpty()) {
                val en = azar.nextInt(bueno.length)
                val de = if (azar.nextInt(4) == 0) alfabeto else otros
                if (!lee(bueno.replaceRange(en, en + 1, de[azar.nextInt(de.size)].toString()))) malos++
            }
        }
        assertTrue("$malos malos", malos in 3_000..4_500)
    }

    /** Dos textos con un sustituto suelto se escriben igual, «?». Al volver a leerlos ya son el mismo: límite de la v2.1.2 (R73). */
    @Test fun dosEtiquetasConElMismoNombre() {
        fun json(a: String, b: String, filtro: String, colores: String) =
            """{"entries":[{"id":"a","type":"NOTE","title":"t","createdAt":1,"updatedAt":2,"tags":["$a","$b"]}],"views":[{"id":"v","name":"n","filter":{"tags":[$filtro]}}],"tagColors":{$colores}}"""
        val una = json("?", "?", """"?","?"""", """"?":"RED","?":"BLUE"""")
        assertEquals(una, vuelta(json("\\ud800", "\\udfff", """"\ud800","\udfff"""", """"\ud800":"RED","\udfff":"BLUE"""")))
        assertEquals(json("?", "?", """"?"""", """"?":"BLUE""""), vuelta(una))
    }

    /** Los nombres de cada enumerado de la v2.1.2, los mismos que `los_nombres_de_los_enumerados`, en Rust. */
    @Test fun losEnumeradosDeLaApp() {
        fun nombres(v: List<Enum<*>>) = v.joinToString(" ") { it.name }
        assertEquals("LOGIN SEED NOTE TOTP IDENTITY CONTACT CARD WIFI LICENSE PASSPORT", nombres(EntryType.entries))
        assertEquals("TEXT HIDDEN NUMBER DATE", nombres(FieldKind.entries))
        assertEquals("PLAIN LIMITED", nombres(NotesFormat.entries))
        assertEquals("NAME UPDATED CREATED USED", nombres(SortOrder.entries))
        assertEquals("RED ORANGE YELLOW GREEN TEAL BLUE PURPLE GRAY", nombres(TagColor.entries))
        // En el JSON van con ese nombre.
        for (t in EntryType.entries) uno(""""createdAt":1,"updatedAt":2""").replace("NOTE", t.name).let { assertEquals(it, vuelta(it)) }
        for (k in FieldKind.entries) uno(""""createdAt":1,"updatedAt":2,"fields":[{"id":"","name":"","kind":"$k","value":""}]""").let { assertEquals(it, vuelta(it)) }
        for (c in TagColor.entries) """{"tagColors":{"a":"$c"}}""".let { assertEquals(it, vuelta(it)) }
        for (o in SortOrder.entries - SortOrder.NAME) """{"views":[{"id":"","name":"","filter":{"sort":"$o"}}]}""".let { assertEquals(it, vuelta(it)) }
    }

    /** Los `Int` y los `Long` que se salen, sus negativos y los dos entre comillas, en cada sitio. Lo que da cada uno, en [losEnterosDeLaApp]. */
    @Test fun losEnterosComoElOraculo() {
        val dos64 = "18446744073709551616".toBigInteger()
        val numeros = listOf(31, 32, 63, 64, 65).flatMap { n -> (-3..5).map { (1.toBigInteger().shiftLeft(n) + it.toBigInteger()).toString() } } +
            listOf((dos64 + (1L shl 31).toBigInteger()).toString(), (dos64 * 3.toBigInteger() + 7.toBigInteger()).toString(), "9".repeat(20), "9".repeat(40)) +
            listOf("300000e-5", "9007199254740993e0", "4e", "1e-400", "0e309", "4e18446744073709551616", "0", "1", "007", "4e-1e", "1e18", "1e19", "922337203685477580e1")
        for (n in numeros) for (t in listOf(n, "-$n", "\"$n\"", "\"-$n\"")) {
            for ((campo) in enElArchivo) archivoCon(campo, t)
            for ((_, json) in enLosDatos) vuelta(json.replace("#", t))
        }
    }

    /** El archivo exterior no tiene tope de profundidad; los datos, 16 (R69-6). Los corchetes de un texto no cuentan. */
    @Test fun unCampoDesconocidoMuyHondo() {
        fun en(json: String, dentro: String) = json.dropLast(1) + ""","nueva":$dentro}"""
        for ((abre, cierra) in listOf("[" to "]", "{\"a\":" to "}")) {
            fun hondo(n: Int) = abre.repeat(n) + (if (abre == "[") "" else "1") + cierra.repeat(n)
            for (n in listOf(1, 16, 17, 100_000)) assertEquals("$n", 5L, archivo(en(ARCHIVO, hondo(n)).toByteArray())?.revision)
            assertEquals(null, archivo(en(ARCHIVO, hondo(100_000).dropLast(1)).toByteArray()))
            // El objeto de fuera es el primer nivel.
            assertEquals("""{"name":"q"}""", vuelta(en("""{"name":"q"}""", hondo(15))))
            for (n in listOf(16, 100_000)) assertEquals(null, vuelta(en("""{"name":"q"}""", hondo(n))))
        }
        assertEquals("""{"name":"q"}""", vuelta(en("""{"name":"q"}""", "\"${"[{".repeat(1_000)}\\\"[\"")))
        val e = """{"id":"a","type":"NOTE","title":"t","createdAt":1,"updatedAt":2,"nueva":#}"""
        for (version in 2..3) for ((n, bien) in listOf(14 to true, 15 to false, 100_000 to false)) {
            assertEquals("$n", bien, vuelta("[${e.replace("#", "[".repeat(n) + "]".repeat(n))}]", version) != null)
        }
    }

    /**
     * Cada valor de [e], de una clave o de una lista, con su descriptor en la v2.1.2 y cómo queda el JSON entero al poner otra cosa en su
     * sitio. En un objeto lo que se pone es el miembro entero, con su clave.
     */
    private fun sitios(e: JsonElement, d: SerialDescriptor?, poner: (String) -> String, ver: (Sitio) -> Unit) {
        val partes = when (e) {
            is JsonObject -> e.entries.map { (k, v) ->
                val hijo = d?.let { if (it.kind == StructureKind.MAP) it.getElementDescriptor(1) else it.getElementDescriptor(it.getElementIndex(k)) }
                Triple(Json.encodeToString(k) + ":", v, hijo)
            }
            is JsonArray -> e.map { Triple("", it, d?.getElementDescriptor(0)) }
            else -> return
        }
        val (abre, cierra) = if (e is JsonObject) "{" to "}" else "[" to "]"
        for ((i, parte) in partes.withIndex()) {
            val (clave, valor, hijo) = parte
            val con = { s: String -> poner(partes.withIndex().joinToString(",", abre, cierra) { (j, p) -> if (i == j) s else p.first + p.second }) }
            ver(Sitio(d?.serialName.orEmpty().trimEnd('?') + "." + clave.trim(':', '"'), clave, "$valor", hijo, con))
            sitios(valor, hijo, { con(clave + it) }, ver)
        }
    }

    /** [campo], con su tipo: `name` es de la bóveda, de una carpeta, de una vista, de un adjunto y de un campo propio. */
    private class Sitio(val campo: String, val clave: String, val valor: String, val descriptor: SerialDescriptor?, val con: (String) -> String)

    private fun mutaciones(json: String, d: SerialDescriptor, prueba: (String) -> Unit) {
        val vistos = mutableSetOf<String>()
        sitios(Json.parseToJsonElement(json), d, { it }) { s ->
            vistos += s.campo
            // `entries` de cada enumerado, por su descriptor.
            val nombres = generateSequence(s.descriptor) { x -> x.takeIf { it.kind == StructureKind.LIST }?.getElementDescriptor(0) }.last()
                .takeIf { it.kind == SerialKind.ENUM }?.elementNames?.toList().orEmpty().flatMap { listOf("\"$it\"", "[\"$it\"]") }
            for (v in nombres + VALORES + s.valor) {
                for (miembros in listOf("${s.clave}$v", "${s.clave}$v,${s.clave}${s.valor}", "${s.clave}${s.valor},${s.clave}$v")) prueba(s.con(miembros))
            }
            // Sin el campo, y con uno que no se conoce en su lugar.
            if (s.clave.isNotEmpty()) for (v in VALORES) prueba(s.con("\"nueva\":$v"))
        }
        // Ningún campo de ningún tipo de la v2.1.2 se queda fuera de [json].
        fun campos(d: SerialDescriptor, ya: MutableSet<String>): Set<String> {
            if (d.kind == StructureKind.CLASS && !ya.add(d.serialName.trimEnd('?'))) return emptySet()
            return (if (d.kind == StructureKind.CLASS) d.elementNames.map { d.serialName.trimEnd('?') + "." + it }.toSet() else emptySet()) + d.elementDescriptors.filter { it.kind is StructureKind }.flatMap { campos(it, ya) }
        }
        assertEquals(emptySet<String>(), campos(d, mutableSetOf()) - vistos)
    }

    /** Los casos de dentro de [CaracterizacionTest.bovedaJson], las mutaciones de cada campo y 20 000 al azar, por los dos lados. */
    @Test fun jsonComoElOraculo() {
        for (caso in DE_BOVEDA_JSON) vuelta(caso)
        assertEquals("lo que se muta no lleva nada que no se escriba", DATOS, vuelta(DATOS))
        var cuantas = 0
        mutaciones(DATOS, VaultData.serializer().descriptor) { vuelta(it); cuantas++ }
        assertTrue("$cuantas mutaciones de los datos", cuantas > 5_000)
        val lista = Json.encodeToString(JsonElement.serializer(), (Json.parseToJsonElement(DATOS) as JsonObject).getValue("entries"))
        for (version in 2..3) assertEquals("""{"entries":$lista}""", vuelta(lista, version))
        alAzar(listOf(DATOS, """{"entries":$lista}""") + DE_BOVEDA_JSON) { vuelta(it) != null }
        alAzar(listOf(lista, "[]"), 2_000) { vuelta(it, 3) != null }
    }

    /** Lo mismo con el archivo exterior. */
    @Test fun elArchivoComoElOraculo() {
        assertEquals(5L, archivo(ARCHIVO.toByteArray())?.revision)
        mutaciones(ARCHIVO, VaultFile.serializer().descriptor) { archivo(it.toByteArray()) }
        for (t in listOf(" \t\r\n" + ARCHIVO.replace(",", " ,\n ") + "\n ", "\uFEFF$ARCHIVO", "$ARCHIVO}", ARCHIVO + ARCHIVO, ARCHIVO.dropLast(1) + ",}", ARCHIVO.dropLast(1) + "/**/}", ARCHIVO.replace('"', '\''), "", "{}", "[]", "null")) archivo(t.toByteArray())
        for (n in 0..<ARCHIVO.length) assertEquals(null, archivo(ARCHIVO.take(n).toByteArray()))
        alAzar(listOf(ARCHIVO)) { archivo(it) != null }
    }

    internal companion object {
        /** [cuantos] cambios al azar, siempre los mismos, sobre [semillas]. Tiene que haber de los que se leen y de los que no. */
        fun alAzar(semillas: List<String>, cuantos: Int = 20_000, trozos: List<String> = TROZOS, lee: (ByteArray) -> Boolean) {
            val azar = Random(38)
            val bien = (1..cuantos).count {
                var b = semillas[if (azar.nextInt(4) == 0) azar.nextInt(semillas.size) else 0].toByteArray()
                repeat(1 + azar.nextInt(3)) {
                    val en = azar.nextInt(b.size + 1)
                    val hasta = minOf(b.size, en + 1 + azar.nextInt(12))
                    b = when (azar.nextInt(6)) {
                        0 -> b.copyOf(en) + azar.nextInt().toByte() + b.copyOfRange(minOf(b.size, en + 1), b.size)
                        1 -> b.copyOf(en) + b.copyOfRange(hasta, b.size)
                        2 -> b.copyOf(hasta) + b.copyOfRange(en, b.size)
                        3 -> if (azar.nextInt(8) == 0) b.copyOf(en) else b
                        else -> b.copyOf(en) + trozos[azar.nextInt(trozos.size)].hexToByteArray() + b.copyOfRange(if (azar.nextBoolean()) en else hasta, b.size)
                    }
                }
                lee(b)
            }
            assertTrue("$bien de $cuantos se leen", bien in cuantos / 20..cuantos * 19 / 20)
        }

        const val ARCHIVO = """{"format":"seguridad-vault","version":4,"kdf":{"memoryKiB":1024,"iterations":2,"parallelism":3},"salt":"AAECAw==","wrappedKey":"Zm9v","data":"Zg==","masterCheckedAt":6,"revision":5}"""

        /** Los que se ponen en cada sitio, sea del tipo que sea. */
        val VALORES = listOf(
            "null", "\"\"", "\"ZZ\"", "\"5\"", "\"null\"", "\"\\ud800\"", "0", "7", "-1", "2147483648", "9223372036854775808", "1.5", "true", "\"TRUE\"", "nada", "[]", "[null]", "[\"x\",\"x\"]", "{}", "{\"a\":1}", "[[[[[[[[[[[[[[[[]]]]]]]]]]]]]]]]",
        )

        /** Todos los campos, en el orden en que se escriben y con un valor que no es el de por defecto. */
        val DATOS = run {
            fun ficha(id: String, tipo: String) = """"id":"$id","type":"$tipo","title":"t","username":"u","password":"p","url":"https://ejemplo.org","notes":"n\n","seedWords":"s","totp":{"secret":"GE","issuer":"i","account":"c","algorithm":"SHA256","digits":8,"period":60},"createdAt":3,"updatedAt":4,"favorite":true,"tags":["x","ñ"],"passwordHistory":[{"password":"q","changedAt":5}]"""
            val resto = """"identitySeed":"is","card":"cc","verified":true,"verifiedAt":7,"verifiedBy":"vk""""
            val nuevos = """"folderId":"c1","fields":[{"id":"f","name":"fn","kind":"DATE","value":"v","expires":true}],"notesFormat":"LIMITED""""
            val fechas = """"deletedAt":0,"expiresAt":9,"rotateMonths":6,"lastUsedAt":10,"passwordChangedAt":11"""
            val adjuntos = """"attachments":[{"id":"a1","name":"an","size":12,"sha256":"sh","key":"k"}]"""
            val version = """"history":[{"savedAt":8,"entry":{${ficha("a", "LOGIN")},$resto,$nuevos,$fechas}}]"""
            """{"entries":[{${ficha("a", "SEED")},$adjuntos,$resto,$nuevos,$version,$fechas},{"id":"b","type":"NOTE","title":"t","createdAt":1,"updatedAt":2}],"folders":[{"id":"c1","name":"cn","parentId":"c2","order":13}],"views":[{"id":"v","name":"vn","filter":{"text":"ft","types":["LOGIN","CARD"],"tags":["x"],"folderId":"c1","includeSubfolders":false,"favorites":true,"weak":true,"noTotp":true,"expiringSoon":true,"sort":"USED"}}],"tagColors":{"x":"RED","ñ":"BLUE"},"lastCheckedBackupAt":14,"lastUnlockAt":15,"trashPurgeSkipped":true,"vaultTag":"vt","templatesVersion":2,"name":"vn"}"""
        }

        /** Lo que entra en medio en [alAzar], en hexadecimal: hay UTF-8 malo. */
        val TROZOS = listOf(
            "{", "}", "[", "]", ",", ":", "\"", "\\", "null", "true", "\"false\"", "0", "-", "e", "E-", "9223372036854775808", "\\u", "\\ud800", "\\n", " ", "\t", "\u0000", "\"id\":\"z\",", "\"nueva\":[1,{}],", "\"entries\":[],", "\"revision\":", "\"SEED\"", "\uFFFD", "ñ", "🔐",
        ).map { it.toByteArray().toHexString() } + listOf("eda080", "eda0", "ed9fbf", "c3", "f09f98", "ff", "c080", "80")

        /** Los datos que da `CaracterizacionTest.bovedaJson`. */
        val DE_BOVEDA_JSON = run {
            fun uno(campos: String) = """{"entries":[{"id":"a","type":"NOTE","title":"t",$campos}]}"""
            listOf(
                """"createdAt":"1","updatedAt":2""", """"createdAt":1e3,"updatedAt":002""", """"createdAt":1,"updatedAt":2,"favorite":"true"""", """"createdAt":-0,"updatedAt":${Long.MIN_VALUE}""", """"createdAt":1,"createdAt":3,"updatedAt":2,"title":"u"""",
                """"createdAt":1,"updatedAt":2,"notesFormat":"OTRO"""", """"createdAt":1,"updatedAt":2,"favorite":TRUE""", """"createdAt":1,"updatedAt":2,"favorite":1""", """"createdAt":1,"updatedAt":2,"favorite":null""", """"createdAt":1,"updatedAt":2,"type":"note"""",
                """"createdAt":1,"updatedAt":2,"type":null""", """"createdAt":1,"updatedAt":2,"tags":null""", """"createdAt":1,"updatedAt":2,"tags":[1,true]""", """"createdAt":1,"updatedAt":2,"tags":"x"""",
            ).map(::uno) + listOf("1.5", "1.0", "+1", "9223372036854775808", "1e19", "1e-1", "true", "null", "[]", "\"\"").map { uno("\"createdAt\":$it,\"updatedAt\":2") } + listOf(
                """{"name":"uno","name":"dos"}""", """{"entries":null,"name":"x"}""", "{\"name\":\"a\nb\tc\u0000d\"}", """{"name":"\ud800x"}""", """{"name":"\ud83d\udd10\/\u00e9"}""", """{"nuevo":[1.50,{"a":nada}],"name":"x"}""", """{"name":"x",}""", "\uFEFF{\"name\":\"x\"}",
                """{"name":"\x"}""", """{"name":"\u12"}""", """{"name":"\u+123"}""", """{"name":x}""", """{name:"x"}""", """{"name":7}""", """{"name":true}""", """{"name":null}""", """{"name":"x"}/**/""", """{"name":"x"}//""", """{"name" "x"}""", """{"name":"x" "vaultTag":""}""",
                """{"name":"x"""", """{"name":"x}""", "{'name':'x'}", " \n{\"name\":\"x\"}\t ", "\u00A0{\"name\":\"x\"}", """{"name":"x"}{}""", """{"entries":[,]}""", """{"entries":{}}""", """{"entries":[null]}""", """{"NAME":"x"}""", """{"entries":[],"entries":null}""",
            )
        }
    }
}
