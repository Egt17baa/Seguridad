// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.crypto.KdfParams
import app.seguridad.nucleo.Nucleo
import app.seguridad.vault.CardCheck
import app.seguridad.vault.EntryType
import app.seguridad.vault.VaultEntry
import app.seguridad.vault.VaultState
import app.seguridad.vault.VaultStore
import app.seguridad.vault.checkIncomingCard
import app.seguridad.vault.contactCard
import app.seguridad.vault.identity
import app.seguridad.vault.sameKeyCount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.zip.ZipInputStream
import app.seguridad.oraculo.crypto.pk.Identity as IdentidadDeLa212

/**
 * 3.0, parte 2, tarea 2.2: los datos ya escritos (los archivos de `resources/seguridad`, los textos y archivos de
 * `DialectTest`, `vectors/seguridad-pk.json` y la bóveda con identidad y contactos de `resources/formatos`) se abren hoy
 * con el mismo contenido, entero, que con el oráculo de la v2.1.2.
 */
class DatosFijosTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun recurso(ruta: String) = DatosFijosTest::class.java.getResourceAsStream(ruta)!!.use { it.readBytes() }
    private fun deB64(s: String) = Base64.getDecoder().decode(s)

    /** Las bóvedas y su maestra. */
    private val bovedas = listOf(
        Triple("/seguridad/export-1.0.2.json", "maestra-de-prueba", listOf("Banco", "clave-1.0.2")),
        Triple("/seguridad/vault-1.1.json", "maestra-de-prueba", listOf("Banco", "clave-1.1", "hola.txt")),
        Triple("/seguridad/vault-1.4.3.json", "maestra-de-prueba-143", listOf("clave-actual-143", "clave-vieja-1", "abandon")),
        Triple("/seguridad/vault-2.1.2.json", "maestra-de-prueba-212", listOf("clave-actual-212", "Proyectos", "Nota borrada")),
        Triple(BOVEDA, MAESTRA, listOf("Mi identidad", "Ana", "Bea")),
    )

    @Test fun lasBovedas() {
        for ((ruta, maestra, dentro) in bovedas) {
            val foto = Foto(ruta)
            val texto = recurso(ruta).decodeToString()
            val clave = (foto.bien("la clave") { it.bovedaClave(texto, maestra) } as String).hexToByteArray()
            val datos = foto.bien("los datos") { it.bovedaLeer(texto, clave) } as String
            for (d in dentro) assertTrue("$ruta: falta «$d»", d in datos)
            foto.bien("los datos, como copia") { it.bovedaLeer(texto, clave, copia = true) }
            assertNotNull(foto.bien("la versión") { it.bovedaVersionQueAutentica(texto, clave) })
            foto.bien("lo que se importaría") { it.copiaDatos(texto, maestra, AleatorioFijo(1)) }
            foto.mal("otra maestra", GENERICO) { it.bovedaClave(texto, "$maestra.") }
            // Pasarla a la 4 da los mismos bytes: es lo que se guarda en el móvil la primera vez.
            foto.bien("tras la maestra") { it.bovedaTrasLaMaestra(texto, clave, maestra, 1_800_000_000_000L, Coste(), AleatorioFijo(2)) }
        }
    }

    @Test fun lasCopias() {
        for ((ruta, maestra, version) in listOf(Triple("/seguridad/backup-1.1.sgbak", "maestra-de-prueba", 1), Triple("/seguridad/backup-2.1.2.sgbak", "maestra-de-prueba-212", 3), Triple(COPIA, MAESTRA, 3))) {
            val foto = Foto(ruta)
            val copia = recurso(ruta)
            val leida = foto.bien("leer") { l -> l.copiaLeer(ByteArrayInputStream(copia), File(tmp.root, "copia").apply { deleteRecursively(); mkdirs() }) } as List<*>
            assertEquals(ruta, version, leida[0])
            val boveda = archivos(copia).getValue("vault.json").decodeToString()
            val datos = foto.bien("los datos") { it.copiaDatos(boveda, maestra, AleatorioFijo(3)) } as String
            // Cada adjunto que nombran las entradas, abierto con su referencia.
            val carpeta = tmp.newFolder()
            for ((nombre, b) in archivos(copia)) if (nombre.startsWith("att/")) File(carpeta, nombre.drop(4)).writeBytes(b)
            val refs = Regex("""\{"id":"[0-9a-f]{32}","name":[^}]*\}""").findAll(datos).map { it.value }.distinct().toList()
            assertEquals("$ruta: los adjuntos", archivos(copia).size - 2, refs.size)
            for (r in refs) foto.bien("el adjunto $r") { it.adjuntoAbrir(carpeta, r) }
        }
    }

    private fun archivos(zip: ByteArray): Map<String, ByteArray> =
        ZipInputStream(ByteArrayInputStream(zip)).use { z -> generateSequence { z.nextEntry }.associate { it.name to z.readBytes() } }

    @Test fun losTextosYArchivosDeDialectTest() {
        val foto = Foto("los datos de DialectTest")
        val clave = Secreto.Clave(ByteArray(32) { it.toByte() })
        val pw = Secreto.Contrasena("contraseña de prueba")
        val fuera = Secreto.Contrasena("contraseña independiente 🔐")
        val texto = "Texto de Clavero 1.3.0: ñ, € y 🔐\nsegunda línea"
        for ((token, secreto, claro) in listOf(Triple(TEXTO_130, pw, texto), Triple(TEXTO_CLAVE_130, clave, texto), Triple(TEXTO_FUERA, fuera, "Texto escrito fuera de Clavero: ñ, € y 🔐\nsegunda línea"))) {
            assertEquals(claro, foto.bien(token.take(16)) { it.sg1Abrir(token, secreto) })
            foto.bien("mirar ${token.take(16)}") { it.sg1Mirar(token) }
        }
        val datos = ByteArray(100) { (it * 7 % 251).toByte() }
        for ((archivo, secreto, dentro) in listOf(
            Triple(ARCHIVO_130, pw, "datos ñ.txt" to datos), Triple(ARCHIVO_CLAVE_130, clave, "datos ñ.txt" to datos),
            Triple(ARCHIVO_FUERA, fuera, "informe ñ.txt" to ByteArray(300) { ((it * 13 + 5) % 256).toByte() }),
        )) assertEquals(listOf(dentro.first, resumen(dentro.second)), foto.bien(archivo.take(16)) { l -> Salida().let { s -> listOf(l.sgencAbrir(ByteArrayInputStream(deB64(archivo)), s, secreto), resumen(s.toByteArray())) } })
    }

    @Test fun losVectoresDeClavePublica() {
        val foto = Foto("seguridad-pk.json")
        val v = Json.parseToJsonElement(recurso("/vectors/seguridad-pk.json").decodeToString()).jsonObject
        fun de(nombre: String) = v.getValue(nombre).jsonPrimitive.content
        val yo = ByteArray(32) { it.toByte() }
        val ana = ByteArray(32) { (0xA0 + it).toByte() }
        val miClave = (foto.bien("mis claves") { it.publicas(yo) } as List<*>)[0]
        val claro = ByteArray(70_000) { (it * 7 + 3).toByte() }
        val texto = "Hola Ana, ¿quedamos mañana a las 10? 🔐"

        val tarjeta = de("card_hex").hexToByteArray()
        assertEquals("Ana", (foto.bien("la tarjeta") { it.tarjetaLeer(tarjeta) } as List<*>)[2])
        assertEquals(de("card_hex"), foto.bien("escribir la tarjeta") { it.tarjetaEscribir(yo, "Ana") })
        foto.bien("sus textos") { l -> l.tarjetaTextos(tarjeta).map { l.tarjetaDeTexto(it) } }
        for ((nombre, quien) in listOf("message_signed" to miClave, "message_unsigned" to null)) assertEquals(listOf(texto, quien), foto.bien(nombre) { it.mensajeAbrir(de(nombre), ana) })
        for ((nombre, quien) in listOf("file_signed_hex" to miClave, "file_unsigned_hex" to null)) {
            val archivo = de(nombre).hexToByteArray()
            assertEquals(listOf(listOf("doc.pdf", quien), resumen(claro)), foto.bien(nombre) { l -> Salida().let { s -> listOf(l.archivoAbrir(ByteArrayInputStream(archivo), s, ana), resumen(s.toByteArray())) } })
        }
        assertEquals(listOf(texto, miClave), foto.bien("text_signature") { it.textoVerificar(de("text_signature")) })
        assertEquals(de("text_signature"), foto.bien("firmar el texto") { it.textoFirmar(texto, yo) })
        assertEquals(miClave, foto.bien("file_signature") { it.archivoVerificar(ByteArrayInputStream(claro), de("file_signature").hexToByteArray()) })
        assertEquals(de("file_signature"), foto.bien("firmar el archivo") { it.archivoFirmar(ByteArrayInputStream(claro), yo) })
    }

    /** Cada archivo de `resources/formatos` tiene quien lo lea: uno nuevo sin su test, o uno que falte, hace fallar este. */
    @Test fun cadaArchivoTieneSuTest() {
        val carpeta = File(DatosFijosTest::class.java.getResource(BOVEDA)!!.toURI()).parentFile
        assertEquals(setOf("README.txt", BOVEDA.substringAfterLast('/'), COPIA.substringAfterLast('/')), carpeta.list()!!.toSet())
        assertTrue("la bóveda", bovedas.any { it.first == BOVEDA })
        val dice = recurso("/formatos/README.txt").decodeToString()
        for (f in listOf(BOVEDA, COPIA)) assertTrue("el README no habla de $f", f.substringAfterLast('/') in dice)
    }

    // ---------------------------------------------------------------- La bóveda con identidad y contactos (R16-1)

    /**
     * Lo que hay en `resources/formatos`: una bóveda v4 con una entrada normal, una identidad, dos contactos con su
     * tarjeta (uno verificado) y dos con una tarjeta que ya no se lee. La escribe el oráculo con el aleatorio fijo.
     */
    private fun escribirDatosFijos(): Pair<String, ByteArray> {
        fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)
        fun entrada(id: String, tipo: String, titulo: String, mas: String) = """{"id":"$id","type":"$tipo","title":"$titulo","createdAt":1799999990000,"updatedAt":1799999990000,$mas}"""
        val cea = IdentidadDeLa212(CEA)
        // Bien firmada y con el nombre sin normalizar: la firma vale y la tarjeta, no.
        val nombre = "Ce\u0301a".toByteArray()
        val cuerpo = DeLa212.tarjetaEscribir(CEA, "").copyOf(1253) + nombre.size.toByte() + nombre
        val sinNormalizar = cuerpo + cea.sign("seguridad-card-v1", cuerpo)
        val datos = "{\"entries\":[" + listOf(
            entrada("e1", "LOGIN", "Foro de ejemplo", "\"username\":\"usuaria\",\"password\":\"clave-de-prueba\""),
            entrada("yo", "IDENTITY", "Mi identidad", "\"identitySeed\":\"${b64(YO)}\""),
            entrada("ana", "CONTACT", "Ana", "\"card\":\"${b64(DeLa212.tarjetaEscribir(ANA, "Ana"))}\",\"verified\":true,\"verifiedAt\":1799999990000,\"verifiedBy\":\"qr\""),
            entrada("bea", "CONTACT", "Bea", "\"card\":\"${b64(DeLa212.tarjetaEscribir(BEA, "Bea"))}\""),
            entrada("cea", "CONTACT", "Cea", "\"card\":\"${b64(sinNormalizar)}\",\"notes\":\"nota de Cea\""),
            entrada("dea", "CONTACT", "Dea", "\"card\":\"no es Base64\""),
        ).joinToString(",") + "],\"vaultTag\":\"${"5c".repeat(16)}\",\"name\":\"Bóveda con contactos\"}"
        val azar = AleatorioFijo(212)
        val creada = DeLa212.bovedaCrear(MAESTRA, 1_800_000_000_000L, Coste(), azar, "")
        val boveda = DeLa212.bovedaGuardar(creada.texto, creada.dek, datos, azar)
        return boveda to DeLa212.copiaEscribir(boveda, emptyMap())
    }

    /**
     * Lo guardado es lo que escribe el oráculo, byte a byte (la copia, archivo a archivo: el ZIP lleva la hora). No se
     * rehace: si esto falla, ha cambiado el oráculo o el generador. Para volver a escribirlos se ejecuta este test con
     * `CLAVERO_ESCRIBIR_FORMATOS` = una carpeta (`resources/formatos/README.txt`).
     */
    @Test fun losDatosFijosSonLosDelOraculo() {
        val (boveda, copia) = escribirDatosFijos()
        System.getenv("CLAVERO_ESCRIBIR_FORMATOS")?.let { carpeta ->
            File(carpeta, BOVEDA.substringAfterLast('/')).writeText(boveda)
            File(carpeta, COPIA.substringAfterLast('/')).writeBytes(copia)
        }
        assertEquals(boveda, recurso(BOVEDA).decodeToString())
        val guardada = archivos(recurso(COPIA))
        assertEquals(archivos(copia).keys.toList(), guardada.keys.toList())
        for ((nombre, b) in archivos(copia)) assertArrayEquals(nombre, b, guardada[nombre])
    }

    @Test fun laIdentidadYLosContactos() {
        val foto = Foto(BOVEDA)
        val texto = recurso(BOVEDA).decodeToString()
        val clave = DeLa212.bovedaClave(texto, MAESTRA)
        val datos = DeLa212.bovedaLeer(texto, clave)
        val (yo, ana, bea, cea, dea) = foto.bien("identity() y contactCard()") { it.identidadYContactos(it.bovedaLeer(texto, clave)) } as List<*>
        fun claves(semilla: ByteArray) = DeLa212.publicas(semilla).take(2)
        assertEquals("yo" to Desenlace.Bien(claves(YO).let { it[0] to it[1] }), yo)
        assertEquals("ana" to Desenlace.Bien(claves(ANA) + "Ana"), ana)
        assertEquals("bea" to Desenlace.Bien(claves(BEA) + "Bea"), bea)
        assertEquals("cea" to Desenlace.Mal("CryptoFailure", "El nombre de la tarjeta no es válido"), cea)
        assertEquals("dea" to Desenlace.Mal("CryptoFailure", "La tarjeta guardada del contacto no se puede leer"), dea)

        // Cualquier otro fallo de la tarjeta guardada sale con el texto de quien la lee, y una semilla mala, con el suyo.
        val buena = Base64.getEncoder().encodeToString(DeLa212.tarjetaEscribir(BEA, "Bea"))
        val firmaMala = Base64.getEncoder().encodeToString(DeLa212.tarjetaEscribir(BEA, "Bea").let { it.con(it.size - 1 to it.last() + 1) })
        for ((nombre, tarjeta) in listOf("firma" to firmaMala, "vacía" to "", "corta" to buena.take(400), "con un salto" to buena.take(40) + "\\n" + buena.drop(40), "en Base64url" to buena.replace('+', '-').replace('/', '_'))) {
            foto.igual("tarjeta: $nombre") { it.identidadYContactos(datos.replace(buena, tarjeta)) }
        }
        val semilla = Base64.getEncoder().encodeToString(YO)
        for (s in listOf("", "*", "AAAA", semilla.dropLast(1), semilla + "AAAA")) foto.igual("semilla «${s.takeLast(6)}»") { it.identidadYContactos(datos.replace(semilla, s)) }
    }

    /**
     * R16-1: un contacto cuya tarjeta guardada ya no se lee no estorba a nada: la bóveda se abre, la lista los tiene
     * todos, comprobar una tarjeta nueva los salta, y guardar otra cosa los deja como estaban, sin borrarlos.
     */
    @Test fun unaTarjetaGuardadaQueNoSeLeeSeQueda() = runTest {
        val archivo = File(tmp.newFolder("boveda"), "vault.bin").apply { writeBytes(recurso(BOVEDA)) }
        fun tienda() = VaultStore(archivo, Dispatchers.Unconfined, Dispatchers.Unconfined, now = { 1_800_000_100_000L }, kdf = { KdfParams(1024, 1, 1) }, elapsed = { 1_000L })
        fun VaultStore.entradas(): List<VaultEntry> = (state.value as VaultState.Unlocked).entries

        val tienda = tienda().apply { load(); unlock(MAESTRA.toCharArray()) }
        val antes = tienda.entradas().associateBy { it.id }
        assertEquals(setOf("e1", "yo", "ana", "bea", "cea", "dea"), antes.keys)
        assertEquals("yo", tienda.entradas().identity()?.id)
        for (id in listOf("cea", "dea")) assertTrue(id, desenlace { antes.getValue(id).contactCard() } is Desenlace.Mal)
        val ana = antes.getValue("ana").contactCard()
        assertEquals(1, sameKeyCount(ana.edPublic, tienda.entradas()))
        assertTrue(checkIncomingCard(ana, tienda.entradas()).toString(), checkIncomingCard(ana, tienda.entradas()) !is CardCheck.New)

        assertEquals(true, tienda.upsert(antes.getValue("e1").copy(notes = "cambiada")))
        // También se puede cambiar el nombre del propio contacto: su tarjeta va tal cual.
        assertEquals(true, tienda.upsert(antes.getValue("cea").copy(title = "Cea de clase")))
        tienda.lock()

        val despues = tienda().apply { load(); unlock(MAESTRA.toCharArray()) }.entradas().associateBy { it.id }
        assertEquals(antes.keys, despues.keys)
        for (id in listOf("yo", "ana", "bea", "dea")) assertEquals(antes[id], despues[id])
        assertEquals("cambiada", despues.getValue("e1").notes)
        assertEquals("Cea de clase", despues.getValue("cea").title)
        assertEquals(antes.getValue("cea").card, despues.getValue("cea").card)
        assertEquals(4, despues.values.count { it.type == EntryType.CONTACT })
        val copia = ByteArrayOutputStream()
        assertTrue(tienda().apply { load(); unlock(MAESTRA.toCharArray()) }.exportBackup(copia))
        val datos = Hoy.copiaDatos(archivos(copia.toByteArray()).getValue("vault.json").decodeToString(), MAESTRA, AleatorioFijo(1))
        assertTrue("la copia lleva la tarjeta", antes.getValue("cea").card in datos)
    }

    companion object {
        const val BOVEDA = "/formatos/boveda-v4-contactos.json"
        const val COPIA = "/formatos/boveda-v4-contactos.sgbak"
        const val MAESTRA = "maestra-de-prueba-contactos"
        val YO = ByteArray(32) { (0x11 + it).toByte() }
        val ANA = ByteArray(32) { (0x21 + it).toByte() }
        val BEA = ByteArray(32) { (0x31 + it).toByte() }
        val CEA = ByteArray(32) { (0x41 + it).toByte() }

        // De `DialectTest`: escritos por el código de la 1.3.0 y, los dos últimos, fuera de Clavero.
        const val TEXTO_130 =
            "SG1:U0cBAQEBAAAEAAEBEBESExQVFhcYGRobHB0eHyAhIiMkJSYnKCkqK_qmjh65h-WTEM00aWiqe-9m-PXydQpOv71GhobYWRiWzyze8aXraqbT73icGv" +
                "fiR8zB6oYTLQ1ZCC3NALJN8mKNbGTmQw"
        const val TEXTO_CLAVE_130 =
            "SG1:U0cBAQYDAAAAAAAAQEFCQ0RFRkdISUpLTE1OT1BRUlNUVVZXWFlaW7YCI4Uxr6Ou0DjNjx-OsbGAPmvaT_Wy9nUtV2U8DpwkFYq71WyqQJq9JLvviX" +
                "DTs34ZEeRRIVNpqNgn3OINJjXF_UQTAHfw0J96BaHs-kofHmCVBG2pDj_R-M570JgbZ2q1Aseu"
        const val ARCHIVO_130 =
            "U0cBAgIBAAAEAAEBcHFyc3R1dnd4eXp7fH1+f4CBgoOEhYYAHJHId3PcDvB9jauZDbUnbiOTO9FtM/R8uSphjHCjuospYjRDLbOIQkpppsxQCWxlPpCcMg" +
                "14nc0RC6mLck8N2Fjxht8inWoTYtStWdfF042E+JHF66Gf109uBzd5yZ2ko7Jc/AvbswrMm+yj1Rwloa0or0Qn/fpLazSDNpoDAidRAebOGURcjy6jS9F4" +
                "gCo+5w=="
        const val ARCHIVO_CLAVE_130 =
            "U0cBAgMDAAAAAAAAoKGio6SlpqeoqaqrrK2ur7CxsrO0tbYAHHb1p2IH4WMZnl26447WDWUUNR4T8/86rdZcD3jDE+xiAj+chlybxB8VbD5yO2XSJkoxo2" +
                "/XU/FkfxYP/echfIFfYSAXMfZNK8ZMeMZQ9v1Y9J6waVBmfy8aOswsCI3ZqaOLRBPh5pH700/TyHOECUV7yzciOM1Zm2U1KzXDFIygvJHUKtAfO4IIJHHC" +
                "LUazDg=="
        const val TEXTO_FUERA =
            "SG1:U0cBAQEBAAAEAAICMDEyMzQ1Njc4OTo7PD0-P2BhYmNkZWZnaGlqa33HEVI8DXD57gJ6TTrKyHfqnrEV62CbXvr3MVPhH7JGc71sgsw1kX4CAk4dtb" +
                "ZW2vFnSFUQ5J2dLo-QkqprzC_XQOUE5Z0rM-6Duy_H"
        const val ARCHIVO_FUERA =
            "U0cBAgIBAAAIAAEBgIGCg4SFhoeIiYqLjI2Oj6ChoqOkpaYAHniay2z+OQCax8OzeY9fXB/+92x1MW9HcQU0VW3QwtsHOqtOJkGNhRalWuBgeKBlvkOpkf" +
                "3xQjjLo5guvUy66BV901kU0CN8l0gm7/U418KDzQt/Fp0fauc8qRzeJHb7K2HsuLM3ci/l7MVrfxosrakfwidknX0PSAb2lM+JC0DDytknWKTC9CMtC6Ha" +
                "KSq0nEaDoFtsz4T63MPDzbpJgxXDVGlOj3H3OjudEOOopPe2U2z5drvUTf/54PXFMQ1yzWEAhicDsO2dfTzySQh44BQbGhxr333GYzCvgSmgJtm1gY09+l" +
                "8k9n/WaOFFpq73WRldRNiBDwSsoCvWqvrJcgermgWolVhwO8k2rgc+hL+XIRghnecE9HFTgQSt/uJhQfHj7X4hVr0fBzy8NuI8DHpXSvKjjS9NFyOnXO1I" +
                "+v+58HQLwgaXPcL+BoGxxLEkgyv3AqyjWKhPayE="

        @BeforeClass @JvmStatic fun cargar() {
            Nucleo.cargar()
        }
    }
}
