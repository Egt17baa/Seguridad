// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoException
import app.seguridad.nucleo.NucleoNativo
import app.seguridad.oraculo.core.appJson
import app.seguridad.oraculo.crypto.Aead
import app.seguridad.oraculo.crypto.CryptoFailure
import app.seguridad.oraculo.crypto.aead
import app.seguridad.oraculo.vault.AttachmentRef
import app.seguridad.oraculo.vault.COPY_DAMAGED
import app.seguridad.oraculo.vault.EntryFilter
import app.seguridad.oraculo.vault.EntryType
import app.seguridad.oraculo.vault.Folder
import app.seguridad.oraculo.vault.SavedView
import app.seguridad.oraculo.vault.TagColor
import app.seguridad.oraculo.vault.VaultCrypto
import app.seguridad.oraculo.vault.VaultData
import app.seguridad.oraculo.vault.VaultEntry
import app.seguridad.oraculo.vault.VaultFile
import app.seguridad.oraculo.vault.VaultKdf
import app.seguridad.oraculo.vault.VaultLimits
import app.seguridad.oraculo.vault.checkCopyShape
import app.seguridad.oraculo.vault.copyExtraTags
import app.seguridad.oraculo.vault.dataAad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64

/**
 * 3.0, parte 3, tarea 3.9: la forma de una copia en Rust (`boveda/forma.rs`) contra la de la v2.1.2 (`checkCopyShape` y
 * `copyExtraTags`: RT-21, RT-25 y RT-26). La única diferencia que se admite es que el núcleo acepte una que allí se rechaza por la
 * memoria que se calcula: sus tipos ocupan otra cosa. Nunca al revés.
 */
class FormaCopiaDiferencialTest {
    private enum class Dice { BIEN, MALA_FORMA, DANADA }

    private val clave = ByteArray(32) { 9 }

    @Before fun conElNucleo() = assertTrue(Nucleo.cargar())

    /** Lo que dice de una copia con estos datos la v2.1.2, tal como los importaría. */
    private fun app(json: ByteArray, version: Int): Dice {
        val f = VaultFile(format = VaultFile.FORMAT, version = version, kdf = VaultKdf(1024, 1, 1), salt = "", wrappedKey = "", data = "")
        val nonce = ByteArray(12)
        val sellado = Base64.getEncoder().encodeToString(nonce + aead(Aead.AES_256_GCM, true, clave, nonce, dataAad(f, version), json))
        return try {
            val datos = VaultCrypto.readAsImported(f.copy(data = sellado), clave, copy = true).imported
            if (copyExtraTags(datos.entries) > 10_000) Dice.MALA_FORMA else Dice.BIEN
        } catch (e: CryptoFailure) {
            if (e.message == COPY_DAMAGED) Dice.MALA_FORMA else Dice.DANADA
        } catch (_: StringIndexOutOfBoundsException) {
            Dice.DANADA // Un número cortado entre comillas: `JsonBovedaDiferencialTest.vueltaDeLaApp`.
        }
    }

    private fun nucleo(json: ByteArray, version: Int): Dice = try {
        NucleoNativo.probarJsonLeer(json, -version)
        Dice.BIEN
    } catch (e: NucleoException) {
        when (e.codigo) {
            Codigo.COPIA_CON_MALA_FORMA -> Dice.MALA_FORMA
            Codigo.DANADO -> Dice.DANADA
            else -> throw e
        }
    }

    /** Si la v2.1.2 solo rechaza la forma de [json] por la memoria que calcula. */
    private fun soloPorMemoria(json: ByteArray, version: Int) = try {
        checkCopyShape(json, version, treeMax = Long.MAX_VALUE)
        true
    } catch (_: CryptoFailure) {
        false
    }

    /** Lo que dice el núcleo de [json], que es lo mismo que la v2.1.2 o lo que se admite. */
    private fun comparar(json: ByteArray, version: Int = 4): Dice {
        val app = app(json, version)
        val nucleo = nucleo(json, version)
        val vale = when (app) {
            Dice.BIEN -> nucleo == Dice.BIEN
            Dice.MALA_FORMA -> nucleo == Dice.MALA_FORMA || (copiaGrande(json) && soloPorMemoria(json, version))
            // Las dos la rechazan. Las etiquetas sobrantes se cuentan aquí antes de saber si se lee.
            Dice.DANADA -> nucleo != Dice.BIEN
        }
        assertTrue("versión $version: $app en la app y $nucleo en el núcleo: ${json.decodeToString().take(500)}", vale)
        return nucleo
    }

    /** Con menos, la memoria no es la razón de nada: la medida de la v2.1.2 no llega a 100 bytes por byte. */
    private fun copiaGrande(json: ByteArray) = json.size > 2_000_000

    private fun comparar(json: String, version: Int = 4) = comparar(json.toByteArray(), version)

    private fun mala(que: String, json: String, version: Int = 4) = assertEquals(que, Dice.MALA_FORMA, comparar(json, version))

    private fun entrada(id: Any, mas: String = "") = """{"id":"$id","type":"NOTE","title":"t","createdAt":1,"updatedAt":1$mas}"""

    private fun version(mas: String = "") = """{"savedAt":1,"entry":${entrada("v", mas)}}"""

    private fun etiquetas(n: Int, una: (Int) -> String = { "a" }) = ""","tags":[""" + (0..<n).joinToString(",") { "\"${una(it)}\"" } + "]"

    private fun historial(vararg versiones: String) = ""","history":[${versiones.joinToString(",")}]"""

    private fun boveda(vararg entradas: String) = """{"entries":[${entradas.joinToString(",")}]}"""

    /** Entradas de [una] hasta los 24 MiB de una bóveda y lo que se deja de más en una copia. */
    private fun llena(una: (Int) -> String) = buildString {
        append("""{"entries":[""")
        var i = 0
        while (true) {
            val e = una(i++)
            if (length + e.length + 3 > VaultLimits.VAULT_MAX_DATA_BYTES + VaultLimits.COPY_DATA_MARGIN_BYTES) break
            if (i > 1) append(',')
            append(e)
        }
        append("]}")
    }

    /** Lo menos que ocupa una entrada que la app admite, con un id que no se repite. */
    private fun minima(i: Int, mas: String = "") =
        """{"id":"${(i + 46_656).toString(36)}","type":"NOTE","title":"","createdAt":1,"updatedAt":1$mas}"""

    /** Todas las que la v2.1.2 acepta, también las que más le cuestan al núcleo (R73). Su memoria la mide `nucleo/tests/semillas.rs`. */
    @Test fun ningunaCopiaBuenaSeRechaza() {
        for ((ruta, maestra) in listOf(
            "/seguridad/export-1.0.2.json" to "maestra-de-prueba", "/seguridad/vault-1.1.json" to "maestra-de-prueba", "/seguridad/vault-1.4.3.json" to "maestra-de-prueba-143",
            "/seguridad/vault-2.1.2.json" to "maestra-de-prueba-212", "/formatos/boveda-v4-contactos.json" to "maestra-de-prueba-contactos",
        )) {
            val f = VaultCrypto.decodeFile(javaClass.getResourceAsStream(ruta)!!.use { it.readBytes() }.decodeToString())
            val abierta = VaultCrypto.unlock(f, maestra.toCharArray())
            assertEquals(ruta, Dice.BIEN, comparar(VaultCrypto.readJson(f, abierta), VaultCrypto.resolve(f, abierta).version))
        }

        fun nota(i: Int) = VaultEntry("e$i", EntryType.NOTE, "Nota ñ $i", createdAt = 1, updatedAt = 2, tags = List(10) { "t\"$it" })
        val hechas = mapOf(
            "10 000 entradas" to VaultData(entries = List(10_000, ::nota)),
            "1 998 adjuntos" to VaultData(entries = List(3) { e -> nota(e).copy(attachments = List(666) { AttachmentRef("%032x".format(e * 666 + it), "a.txt", 5, "h".repeat(64), "k".repeat(44)) }) }),
            "500 carpetas y todo lo demás" to VaultData(
                entries = List(9, ::nota), folders = List(VaultLimits.FOLDERS_MAX) { Folder("c$it", "Carpeta", "c0".takeIf { _ -> it > 0 }, it) },
                views = List(VaultLimits.VIEWS_MAX) { SavedView("v$it", "Vista", EntryFilter(tags = setOf("a", "b"), types = EntryType.entries.toSet())) },
                tagColors = (0..<VaultLimits.TAG_COLORS_MAX).associate { "t\"$it\\" to TagColor.RED }, name = "Casa",
            ),
        )
        for ((nombre, datos) in hechas) assertEquals(nombre, Dice.BIEN, comparar(appJson.encodeToString(VaultData.serializer(), datos)))

        val version = """{"savedAt":1,"entry":${minima(0)}}"""
        val formas = mapOf<String, (Int) -> String>(
            "entradas mínimas" to { minima(it) },
            "con una versión" to { minima(it, historial(version)) },
            "con tres versiones" to { minima(it, historial(version, version, version)) },
            "con diecisiete versiones" to { minima(it, historial(*Array(17) { version })) },
            "con diez etiquetas" to { minima(it, etiquetas(10) { n -> "$n" }) },
            "notas largas" to { minima(it, ""","notes":"${"Texto con eñes y \\n. ".repeat(3_000)}"""") },
        )
        for ((nombre, una) in formas) assertEquals(nombre, Dice.BIEN, comparar(llena(una)))
        // Las de antes de la versión 4.
        assertEquals(Dice.BIEN, comparar(llena { minima(it) }.removePrefix("""{"entries":""").removeSuffix("}"), 3))
    }

    /** RT-21, las listas: cada una, con 10 000 y con una más. */
    @Test fun rt21LasListas() {
        fun varios(n: Int, uno: (Int) -> String) = (0..<n).joinToString(",", transform = uno)
        val formas = mapOf<String, (Int) -> String>(
            "tagColors" to { n -> """{"tagColors":{${varios(n) { "\"t$it\":\"RED\"" }}}}""" },
            "folders" to { n -> """{"folders":[${varios(n) { """{"id":"f$it","name":"c"}""" }}]}""" },
            "views" to { n -> """{"views":[${varios(n) { """{"id":"v$it","name":"v","filter":{}}""" }}]}""" },
            "las etiquetas de una vista" to { n -> """{"views":[{"id":"v","name":"v","filter":{"tags":[${varios(n) { "\"$it\"" }}]}}]}""" },
            "las etiquetas de una entrada" to { n -> boveda(entrada("a", etiquetas(n))) },
            "las versiones" to { n -> boveda(entrada("a", historial(*Array(n) { version() }))) },
            "lo que no se conoce" to { n -> """{"nuevo":[{"entries":[${varios(n) { "0" }}]}]}""" },
            "un objeto que no se conoce" to { n -> """{"nuevo":{${varios(n) { "\"a\":[]" }}}}""" },
        )
        for ((nombre, forma) in formas) {
            assertEquals(nombre, Dice.BIEN, comparar(forma(10_000)))
            mala(nombre, forma(10_001))
        }
        // La de entradas no tiene tope, y en una versión 3 es la raíz.
        val muchas = varios(10_001) { entrada("e$it") }
        assertEquals(Dice.BIEN, comparar("""{"entries":[$muchas]}"""))
        assertEquals(Dice.BIEN, comparar("[$muchas]", 3))
        mala("versión 3", "[${entrada("a", etiquetas(10_001))}]", 3)
    }

    /** RT-21, la memoria: las formas de `RedTeam20CopyShapeTest`. */
    @Test fun rt21ElArbol() {
        mala("24 MiB de «a», 10 000 en cada entrada", llena { entrada(it, etiquetas(10_000)) })
        mala("24 MiB de etiquetas distintas, repartidas", llena { entrada(it, etiquetas(5_000) { n -> (it * 5_000 + n).toString(36).padStart(5, 'a') }) })
        val vistas = (0..<2_000).joinToString(",") { v -> """{"id":"v$v","name":"v","filter":{${etiquetas(1_500) { (v * 1_500 + it).toString(36).padStart(5, 'a') }.drop(1)}}}""" }
        // Aquí ocupan menos que en la v2.1.2 y caben: es la diferencia que se admite.
        assertEquals(Dice.BIEN, comparar("""{"views":[$vistas]}"""))
        val vacias = """{"id":"v","name":"v","filter":{${etiquetas(8_200) { "" }.drop(1)}}}"""
        mala("vistas con etiquetas vacías", """{"views":[${List(1_000) { vacias }.joinToString(",")}]}""")
    }

    /** RT-25: las etiquetas por encima de diez, en las entradas y en sus versiones. */
    @Test fun rt25LasEtiquetasSobrantes() {
        fun cien(mas: String) = boveda(*Array(100) { entrada("e$it", mas) })
        assertEquals(Dice.BIEN, comparar(cien(etiquetas(110))))
        mala("una más en cada una", cien(etiquetas(111)))
        mala("la forma de `rt25_aCopyThatPassesTheBudgetCanAlsoBeListed`", boveda(*Array(60) { entrada("e$it", etiquetas(5_000) { n -> "$it-$n" }) }))
        val conHistorial = historial(version(etiquetas(10)), version(etiquetas(11)))
        assertEquals(Dice.BIEN, comparar(cien(etiquetas(109) + conHistorial)))
        mala("en una versión", cien(etiquetas(110) + conHistorial))
        // Con la clave repetida vale la última, y `null` no la cambia.
        assertEquals(Dice.BIEN, comparar(cien(etiquetas(200) + etiquetas(1))))
        assertEquals(Dice.BIEN, comparar(cien(historial(version(etiquetas(200))) + historial())))
        mala("con null detrás", cien(etiquetas(200) + ""","tags":null"""))
        assertEquals(Dice.BIEN, comparar(cien(etiquetas(200)).dropLast(1) + ""","entries":[]}"""))
        // Una versión no guarda las suyas.
        assertEquals(Dice.BIEN, comparar(cien(historial(version(historial(version(etiquetas(200))))))))
        // En una versión 3, importarla deja solo las veinte últimas versiones, y puede pasar.
        fun lista(cada: String) = List(100) { entrada("e$it", cada) }.joinToString(",", "[", "]")
        mala("versión 3", lista(etiquetas(111)), 3)
        assertEquals(Dice.BIEN, comparar(lista(etiquetas(50) + historial(*Array(40) { version(etiquetas(13)) })), 3))
    }

    /** RT-26: un `\` en el nombre de un campo. */
    @Test fun rt26LosNombresConEscapes() {
        mala("en la raíz", """{"tag\u0043olors":{"a":"RED"}}""")
        mala("con \\/", """{"entr\/ies":[]}""")
        mala("en una entrada", boveda("""{"id":"e","type":"NOTE","ti\u0074le":"t","createdAt":1,"updatedAt":1}"""))
        mala("en un campo", boveda(entrada("e", ""","fields":[{"na\u006de":"n","value":"v"}]""")))
        mala("en lo que no se conoce", """{"nuevo":{"a\n" :1}}""")
        mala("en otro tagColors", """{"nuevo":{"tagColors":{"a\n":1}}}""")
        mala("versión 3", """[{"id":"e","type":"NOTE","title":"t","created\u0041t":1,"updatedAt":1}]""", 3)
        assertEquals(Dice.BIEN, comparar(boveda(entrada("e", ""","notes":"\u0041\"","tags":["\n"]"""))))
        assertEquals(Dice.BIEN, comparar("""{"tagColors":{"a\"b":"BLUE","x\\y":"RED","c\u0007":"RED"}}"""))
    }

    /** Cambios al azar sobre unos datos con todos los campos: lo mismo en los dos lados. */
    @Test fun alAzar() {
        val trozos = JsonBovedaDiferencialTest.TROZOS + listOf("\"ta\\u0067s\":[],", "\"a\\n\"", "\"tagColors\":{\"\\n\":\"RED\"},", "::", "]]", "\"views\":[],").map { it.toByteArray().toHexString() }
        JsonBovedaDiferencialTest.alAzar(listOf(JsonBovedaDiferencialTest.DATOS) + JsonBovedaDiferencialTest.DE_BOVEDA_JSON, 20_000, trozos) { comparar(it) == Dice.BIEN }
        JsonBovedaDiferencialTest.alAzar(listOf("[${entrada("a", etiquetas(3) + historial(version()))}]"), 2_000, trozos) { comparar(it, 3) == Dice.BIEN }
    }
}
