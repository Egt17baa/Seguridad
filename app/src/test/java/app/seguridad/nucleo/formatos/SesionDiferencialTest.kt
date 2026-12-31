// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.nucleo.Bloque
import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoNativo
import app.seguridad.oraculo.core.appJson
import app.seguridad.oraculo.crypto.Aead
import app.seguridad.oraculo.crypto.CryptoFailure
import app.seguridad.oraculo.crypto.KDF_PARAMS_INVALID
import app.seguridad.oraculo.crypto.KdfParams
import app.seguridad.oraculo.crypto.PasswordUse
import app.seguridad.oraculo.crypto.aead
import app.seguridad.oraculo.crypto.argon2id
import app.seguridad.oraculo.vault.ATTACHMENTS_TOTAL_TOO_BIG
import app.seguridad.oraculo.vault.AttachmentRef
import app.seguridad.oraculo.vault.COPY_DAMAGED
import app.seguridad.oraculo.vault.CustomField
import app.seguridad.oraculo.vault.EntryFilter
import app.seguridad.oraculo.vault.EntryType
import app.seguridad.oraculo.vault.EntryVersion
import app.seguridad.oraculo.vault.FieldKind
import app.seguridad.oraculo.vault.Folder
import app.seguridad.oraculo.vault.NOT_A_VAULT
import app.seguridad.oraculo.vault.PasswordChange
import app.seguridad.oraculo.vault.SEVERAL_IDENTITIES
import app.seguridad.oraculo.vault.SavedView
import app.seguridad.oraculo.vault.VaultCrypto
import app.seguridad.oraculo.vault.VaultData
import app.seguridad.oraculo.vault.VaultEntry
import app.seguridad.oraculo.vault.VaultFile
import app.seguridad.oraculo.vault.VaultKdf
import app.seguridad.oraculo.vault.VaultLimitExceeded
import app.seguridad.oraculo.vault.VaultLimits
import app.seguridad.oraculo.vault.VaultStore
import app.seguridad.oraculo.vault.checkCopyData
import app.seguridad.oraculo.vault.dataAad
import app.seguridad.oraculo.vault.fittedForSave
import app.seguridad.oraculo.vault.jsonBytes
import app.seguridad.oraculo.vault.keyAad
import app.seguridad.oraculo.vault.purgedTrash
import app.seguridad.oraculo.vault.sortedForShow
import app.seguridad.oraculo.vault.withEntriesMoved
import app.seguridad.oraculo.vault.withUsed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.SecureRandom
import java.util.Base64
import java.util.Random

/**
 * 3.0, parte 3, tarea 3.11: la sesión de la bóveda (`boveda/sesion.rs` y `boveda/cambios.rs`) contra la v2.1.2. Con el mismo azar en los
 * dos lados, el archivo que se escribe es el mismo byte a byte; y si no se escribe, falla lo mismo.
 *
 * Los cambios parten de una bóveda ordenada por título: la 2.1.2 la ordena al abrirla, y eso no se porta hasta la tarea 3.17 (R88).
 */
class SesionDiferencialTest {
    @get:Rule val tmp = TemporaryFolder()

    @Before fun conElNucleo() = assertTrue(Nucleo.cargar())

    /**
     * Lo que da el núcleo: el código (-1, nada que cambiar), el detalle, si la maestra era buena, los cuatro sucesos (el último, si la clave se ha
     * envuelto con más memoria o más pasadas; pasar de la 2 o la 3 a la 4 no cuenta) y el archivo.
     */
    private class Sale(val numeros: List<Long>, val archivo: ByteArray) {
        val codigo get() = numeros[0].toInt()
        val detalle get() = numeros[1]
        val maestraBuena get() = numeros[2] == 1L
        val texto get() = archivo.decodeToString()
        val fallo get() = Fallo(codigo, detalle)
    }

    private data class Fallo(val codigo: Int, val detalle: Long = 0) {
        constructor(codigo: Codigo, detalle: Long = 0) : this(codigo.valor, detalle)
    }

    private fun nucleo(numeros: LongArray, archivo: String, secreto: ByteArray, datos: ByteArray, azar: ByteArray = AZAR): Sale {
        val resto = Bloque.escribir(Bloque.Parte.bytes(azar), Bloque.Parte.bytes(secreto), Bloque.Parte.bytes(datos))
        val sale = NucleoNativo.probarReglas(Bloque.escribir(Bloque.Parte.numeros(numeros), Bloque.Parte.bytes(archivo.toByteArray()), Bloque.Parte.bytes(resto)))
        val (hecho, bytes) = Bloque.leer(sale, 2)
        return Sale(Bloque.numeros(hecho).toList(), Bloque.bytes(bytes))
    }

    /** Los bytes de [AZAR], en orden: los mismos que da el núcleo. */
    private class Puesto : SecureRandom() {
        private var en = 0

        override fun nextBytes(b: ByteArray) {
            AZAR.copyInto(b, 0, en, en + b.size)
            en += b.size
        }
    }

    private fun utf16(t: String) = t.toByteArray(Charsets.UTF_16LE)

    private fun coste(k: KdfParams) = longArrayOf(MONTON, k.memoryKiB.toLong(), k.iterations.toLong(), k.parallelism.toLong())

    private fun conMaestra(archivo: String, maestra: String = MAESTRA, kdf: KdfParams = MINIMO) =
        nucleo(longArrayOf(4) + coste(kdf) + longArrayOf(AHORA, MARCA), archivo, utf16(maestra), ByteArray(0))

    private fun conClave(archivo: String, clave: ByteArray = DEK) = nucleo(longArrayOf(7, AHORA, MARCA), archivo, clave, ByteArray(0))

    private fun importar(archivo: String, kdf: KdfParams = MINIMO, nueva: Boolean = false, conAdjuntos: Boolean = false) =
        nucleo(longArrayOf(5) + coste(kdf) + longArrayOf(AHORA, if (nueva) 1 else 0, if (conAdjuntos) 1 else 0), archivo, utf16(MAESTRA), ByteArray(0))

    private fun json(d: VaultData) = appJson.encodeToString(VaultData.serializer(), d)

    private fun cambiar(cual: Long, archivo: String, datos: VaultData) = nucleo(longArrayOf(8, cual, AHORA), archivo, DEK, json(datos).toByteArray())

    /** Un archivo con esos datos ya en JSON, de la [version] que sea, con la clave [DEK] envuelta con [MAESTRA]. */
    private fun sellado(datos: String, version: Int, revisada: Long = 1_000): String {
        val f = VaultFile(VaultFile.FORMAT, version, VaultKdf(8, 1, 1), salt = b64(SAL), wrappedKey = "", data = "", masterCheckedAt = revisada, revision = 5)
        fun sella(clave: ByteArray, aad: ByteArray, claro: ByteArray) = b64(NONCE + aead(Aead.AES_256_GCM, true, clave, NONCE, aad, claro))
        val kek = argon2id(MAESTRA.toCharArray(), SAL, MINIMO, use = PasswordUse.EXISTING)
        return VaultCrypto.encodeFile(f.copy(wrappedKey = sella(kek, keyAad(f, version), DEK), data = sella(DEK, dataAad(f, version), datos.toByteArray())))
    }

    private fun sellado(d: VaultData, revisada: Long = 1_000) = sellado(json(d), 4, revisada)

    /** Un archivo que no dice su versión: es de la 3 o de la 2, y se sabe al abrirlo. */
    private fun sinVersion(archivo: String) = VaultCrypto.encodeFile(VaultCrypto.decodeFile(archivo).copy(version = 0))

    private fun lista(entradas: List<VaultEntry>) = appJson.encodeToString(ListSerializer(VaultEntry.serializer()), entradas)

    private fun datosDe(archivo: String) = VaultCrypto.read(VaultCrypto.decodeFile(archivo), DEK)

    /** Lo que hace la 2.1.2: el archivo que escribe, o cómo falla. */
    private fun oraculo(hace: () -> VaultFile): Any = try {
        VaultCrypto.encodeFile(hace())
    } catch (e: CryptoFailure) {
        when (e.message) {
            NOT_A_VAULT -> Fallo(Codigo.FORMATO_NO_COMPATIBLE)
            KDF_PARAMS_INVALID -> Fallo(Codigo.KDF_PARAMETROS_INVALIDOS)
            COPY_DAMAGED -> Fallo(Codigo.COPIA_CON_MALA_FORMA)
            SEVERAL_IDENTITIES -> Fallo(Codigo.COPIA_CON_MALA_FORMA, 1)
            ATTACHMENTS_TOTAL_TOO_BIG -> Fallo(Codigo.COPIA_CON_MALA_FORMA, 2)
            CON_ADJUNTOS -> Fallo(Codigo.COPIA_CON_MALA_FORMA, 3)
            else -> Fallo(Codigo.AUTENTICACION)
        }
    }

    private fun igual(que: String, espera: Any, sale: Sale) {
        if (espera is Fallo) return assertEquals(que, espera, sale.fallo)
        assertEquals(que, Fallo(0), sale.fallo)
        val hay = sale.texto
        if (espera != hay) {
            val en = (espera as String).commonPrefixWith(hay).length
            throw AssertionError("$que: ${espera.length} y ${hay.length}, en $en: ${espera.drop(en).take(80)} y ${hay.drop(en).take(80)}")
        }
    }

    private fun conMaestraEnLa212(archivo: String, maestra: String = MAESTRA, kdf: KdfParams = MINIMO) = oraculo {
        val f = VaultCrypto.decodeFile(archivo)
        val dek = VaultCrypto.unlock(f, maestra.toCharArray(), MONTON)
        VaultCrypto.afterMasterUnlock(f, dek, maestra.toCharArray(), AHORA, kdf, Puesto(), prepare = { it.purgedTrash(AHORA, MARCA) })
    }

    private fun conClaveEnLa212(archivo: String) = oraculo {
        val f = VaultCrypto.decodeFile(archivo)
        VaultCrypto.write(f, DEK, VaultCrypto.read(f, DEK).purgedTrash(AHORA, MARCA), Puesto())
    }

    private fun importarEnLa212(archivo: String, kdf: KdfParams = MINIMO, nueva: Boolean = false, conAdjuntos: Boolean = false) = oraculo {
        val f = VaultCrypto.decodeFile(archivo)
        val dek = VaultCrypto.unlock(f, MAESTRA.toCharArray(), MONTON)
        val azar = Puesto()
        VaultCrypto.afterMasterUnlockWithData(
            f, dek, MAESTRA.toCharArray(), AHORA, kdf, azar, copy = true,
            // Lo de `VaultStore.replace`.
            prepare = { d ->
                checkCopyData(d)
                if (!conAdjuntos && d.entries.any { it.attachments.isNotEmpty() }) throw CryptoFailure(CON_ADJUNTOS)
                if (nueva) d.copy(vaultTag = ByteArray(16).also(azar::nextBytes).joinToString("") { "%02x".format(it) }, lastCheckedBackupAt = 0) else d
            },
        ).file
    }

    private fun importada(que: String, archivo: String, kdf: KdfParams = MINIMO, nueva: Boolean = false, conAdjuntos: Boolean = false): Sale {
        val espera = importarEnLa212(archivo, kdf, nueva, conAdjuntos)
        return importar(archivo, kdf, nueva, conAdjuntos).also { igual(que, espera, it) }
    }

    private fun nota(id: String, notas: String = "") = VaultEntry(id, EntryType.NOTE, id, notes = notas, createdAt = 1, updatedAt = 2)

    private fun versiones(n: Int, notas: String = "", etiquetas: Int = 0) =
        List(n) { EntryVersion(it.toLong(), nota("v", notas).copy(tags = List(etiquetas) { t -> "t$t" })) }

    /** Con de todo: varios tipos, contraseñas de antes, papelera caducada y carpetas. En el orden de sus títulos. */
    private fun variada() = VaultData(
        entries = listOf(
            VaultEntry("a", EntryType.LOGIN, "a", username = "u", password = "p", createdAt = 1, updatedAt = 2, passwordHistory = List(5) { PasswordChange("p$it", 9L - it) }, folderId = "c1"),
            nota("b", "con «ñ», 😀 y \u0001").copy(attachments = listOf(AttachmentRef("0".repeat(32), "n", 3, "s", "k"))),
            VaultEntry("i", EntryType.IDENTITY, "i", createdAt = 1, updatedAt = 2, identitySeed = "AA=="),
            nota("m", "se fue hace mucho").copy(deletedAt = 5),
            nota("n", "se fue ayer").copy(deletedAt = AHORA - 1_000),
        ),
        folders = listOf(Folder("c1", "Casa"), Folder("c2", "Banco", parentId = "c1")),
        views = listOf(SavedView("v1", "Vista", EntryFilter(folderId = "c1"))), lastCheckedBackupAt = 7, name = "Mía",
    )

    @Test fun losTresBase64MalosComoHoy() {
        val bueno = VaultCrypto.decodeFile(sellado(variada()))
        val malos = listOf("a sal" to { f: VaultFile -> f.copy(salt = "%") }, "a envuelta" to { f -> f.copy(wrappedKey = "%\"") }, "os datos" to { f -> f.copy(data = "%") })
        for ((cual, estropea) in malos) {
            val malo = estropea(bueno)
            for ((que, f) in listOf("" to malo, " con otra versión" to malo.copy(version = 5), " con otro coste" to malo.copy(kdf = VaultKdf(8, 11, 1)))) {
                val archivo = VaultCrypto.encodeFile(f)
                val sale = conMaestra(archivo)
                igual("l$cual$que", conMaestraEnLa212(archivo), sale)
                assertEquals("l$cual$que", que.isEmpty() && cual == "os datos", sale.maestraBuena)
                igual("l$cual$que, al importar", importarEnLa212(archivo), importar(archivo))
                if (que.isEmpty()) igual("l$cual, con la huella", conClaveEnLa212(archivo), conClave(archivo))
            }
            // La maestra mala no llega a los datos.
            val archivo = VaultCrypto.encodeFile(malo)
            igual("l$cual, con otra maestra", conMaestraEnLa212(archivo, "otra"), conMaestra(archivo, "otra"))
        }
        // Con la clave envuelta mala, se abre con la huella, se guarda y se vuelve a abrir.
        val malo = VaultCrypto.encodeFile(malos[1].second(bueno))
        val escrito = conClave(malo)
        assertEquals("%\"", VaultCrypto.decodeFile(escrito.texto).wrappedKey)
        igual("otra vez", conClaveEnLa212(escrito.texto), conClave(escrito.texto))
        assertEquals(Codigo.AUTENTICACION.valor, conMaestra(escrito.texto).codigo)
        // Una sal que no mide 16 bytes no dice «Contraseña incorrecta».
        val corta = VaultCrypto.encodeFile(bueno.copy(salt = "AAAA"))
        assertEquals(Codigo.ARGUMENTO_INVALIDO.valor, conMaestra(corta).codigo)
    }

    @Test fun abrirEscribeLosMismosBytes() {
        for ((que, d) in listOf("vacía" to VaultData(), "variada" to variada(), "con etiqueta" to variada().copy(vaultTag = "0".repeat(32)))) {
            val archivo = sellado(d)
            for (kdf in listOf(MINIMO, KdfParams(16, 1, 1), KdfParams(8, 2, 1), KdfParams(16, 1, 2), KdfParams(16, 1, 1).copy(iterations = 3))) {
                val sale = conMaestra(archivo, kdf = kdf)
                igual("$que con $kdf", conMaestraEnLa212(archivo, kdf = kdf), sale)
                assertEquals("subida", if (kdf == MINIMO) 0L else 1L, sale.numeros[6])
                assertTrue(sale.maestraBuena)
            }
            igual("$que con la huella", conClaveEnLa212(archivo), conClave(archivo))
        }
        val sale = conMaestra(sellado(variada()))
        assertEquals("una caducada", listOf(1L, 0L), sale.numeros.subList(4, 6))
        // Las que ha escrito la app de verdad.
        for ((recurso, maestra) in listOf("vault-2.1.2" to "maestra-de-prueba-212", "vault-1.4.3" to "maestra-de-prueba-143", "vault-1.1" to "maestra-de-prueba")) {
            val archivo = javaClass.getResource("/seguridad/$recurso.json")!!.readText()
            // Una 2 o una 3 suelta no se abre desde la 3.0 (R46).
            val espera = if (recurso == "vault-2.1.2") conMaestraEnLa212(archivo, maestra) else Fallo(Codigo.FORMATO_NO_COMPATIBLE)
            igual(recurso, espera, conMaestra(archivo, maestra))
        }
    }

    @Test fun crearYCambiarLaMaestraEscribenLosMismosBytes() {
        for (nombre in listOf("", "Casa ñ")) {
            val espera = oraculo { VaultCrypto.create(MAESTRA.toCharArray(), AHORA, MINIMO, Puesto(), nombre).first }
            igual("crear", espera, nucleo(longArrayOf(6) + coste(MINIMO) + longArrayOf(AHORA), "", utf16(MAESTRA), utf16(nombre)))
        }
        val largo = nucleo(longArrayOf(6) + coste(MINIMO) + longArrayOf(AHORA), "", utf16(MAESTRA), utf16("n".repeat(101)))
        assertEquals(Fallo(Codigo.NO_CABE, 13), largo.fallo)
        for (d in listOf(VaultData(), variada(), variada().let { it.copy(entries = it.entries.reversed()) })) {
            val archivo = sellado(d)
            val espera = oraculo { VaultCrypto.changeMaster(VaultCrypto.decodeFile(archivo), DEK, "otra ñ".toCharArray(), AHORA, MINIMO, Puesto()).first }
            igual("otra maestra", espera, otraMaestra(archivo))
        }
    }

    private fun otraMaestra(archivo: String) = nucleo(longArrayOf(8, 5, AHORA) + coste(MINIMO), archivo, DEK, utf16("otra ñ"))

    /** La versión 3 con esas `etiquetas` de más en la primera entrada: 100 entradas con 50, y 40 versiones de 13 cada una. */
    private fun conEtiquetas(deMas: Int) = List(100) { i ->
        nota("e%02d".format(i)).copy(tags = List(50 + if (i == 0) deMas else 0) { "t$it" }, history = versiones(40, etiquetas = 13))
    }

    /** Que la sesión abierta queda intacta lo mira `importar_con_otra_abierta`, en `sesion.rs`: aquí todavía no se puede tener una. */
    @Test fun importar_una_v3_suma_las_etiquetas_despues_de_recortar() {
        val sale = importada("quedan 20 versiones y 10 000 sobrantes", sellado(lista(conEtiquetas(0)), 3))
        assertTrue(datosDe(sale.texto).entries.all { it.history.size == 20 })
        val una = importada("una etiqueta más", sellado(lista(conEtiquetas(1)), 3))
        assertEquals(Fallo(Codigo.COPIA_CON_MALA_FORMA, 0), una.fallo)
    }

    /** El mismo archivo con las entradas por título, como quedan al abrirlo en la 2.1.2 (R88). */
    private fun enOrden(archivo: String): String {
        val f = VaultCrypto.decodeFile(archivo)
        val d = VaultCrypto.read(f, DEK)
        val puestas = d.sortedForShow()
        return if (puestas.entries == d.entries) archivo else VaultCrypto.encodeFile(VaultCrypto.write(f, DEK, puestas, Puesto()))
    }

    /** Lo que hace `modifyData` con [cambio], y lo mismo en el núcleo, por el cambio [cual] y con los datos enteros. */
    private fun guardada(que: String, desde: String, cual: Long, pide: VaultEntry, cambio: (VaultData) -> VaultData?): String {
        val archivo = enOrden(desde)
        val f = VaultCrypto.decodeFile(archivo)
        val antes = VaultCrypto.read(f, DEK)
        val sale = cambiar(cual, archivo, VaultData(entries = listOf(pide)))
        val nuevos = try {
            cambio(antes)
        } catch (e: VaultLimitExceeded) {
            igual(que, Fallo(Codigo.NO_CABE, 2), sale)
            val enteros = antes.copy(entries = antes.entries.map { if (it.id == pide.id) pide else it })
            igual("$que, con los datos enteros", Fallo(Codigo.NO_CABE, 2), cambiar(0, archivo, enteros))
            return desde
        } catch (e: IllegalStateException) {
            assertEquals("Solo puede haber una identidad", e.message)
            igual(que, Fallo(Codigo.ARGUMENTO_INVALIDO), sale)
            return desde
        }
        val espera = if (nuevos == null) Fallo(-1) else oraculo { VaultCrypto.write(f, DEK, nuevos.fittedForSave(antes), Puesto()) }
        igual(que, espera, sale)
        // Con los datos enteros no se sabe qué se ha tocado: si queda todo igual, aunque sea en otro orden, no hay nada que guardar.
        val nada = nuevos == null || nuevos.copy(entries = nuevos.entries.sortedBy { it.id }) == antes.copy(entries = antes.entries.sortedBy { it.id })
        igual("$que, con los datos enteros", if (nada) Fallo(-1) else espera, cambiar(0, archivo, nuevos ?: antes))
        return if (espera is Fallo) desde else sale.texto
    }

    /**
     * Lo que queda en el disco tras [hace] con el `VaultStore` de la 2.1.2, abierto con la huella sobre estos datos; null si no guarda
     * nada. Abrirlo solo cambia las dos marcas de la papelera, que se dejan como estaban: aquí se compara el cambio.
     */
    private fun VaultData.enLa212(hace: suspend (VaultStore) -> Boolean): VaultData? {
        val archivo = File(tmp.newFolder(), "vault.json")
        // Con el reloj muy por delante de la última vez, al abrir no se vacía la papelera.
        archivo.writeText(sellado(copy(lastUnlockAt = 0, trashPurgeSkipped = false), revisada = AHORA))
        val tienda = VaultStore(archivo, Dispatchers.Unconfined, Dispatchers.Unconfined, now = { AHORA }, kdf = { MINIMO }, idleLockMs = { 0 }, keptOpen = { false }, elapsed = { 0 })
        val guarda = runBlocking {
            tienda.load()
            tienda.unlockWithKey(DEK.copyOf())
            hace(tienda)
        }
        val quedan = datosDe(archivo.readText()).copy(lastUnlockAt = lastUnlockAt, trashPurgeSkipped = trashPurgeSkipped)
        assertTrue("dice si ha guardado", guarda || quedan == this)
        return quedan.takeIf { guarda }
    }

    private fun mover(archivo: String, id: String, a: String?) = guardada("mover $id", archivo, 1, nota(id).copy(folderId = a)) { it.withEntriesMoved(setOf(id), a)?.first }

    private fun usar(archivo: String, id: String) = guardada("usar $id", archivo, 2, nota(id)) { it.withUsed(id, AHORA) }

    private fun aLaPapelera(archivo: String, id: String) = guardada("a la papelera $id", archivo, 3, nota(id)) { d -> d.enLa212 { it.moveToTrash(setOf(id)) > 0 } }

    /** Guarda una entrada, nueva o de las que hay, como el editor. */
    private fun editar(archivo: String, e: VaultEntry) = guardada("editar ${e.id}", archivo, 4, e) { d -> d.enLa212 { it.upsert(e) } }

    /** Los bytes no llegan al núcleo: solo la referencia, que aquí es la que ha hecho la 2.1.2. */
    private fun adjuntar(archivo: String, id: String): String {
        val quedan = datosDe(archivo).enLa212 { it.addAttachment(id, "hola".byteInputStream(), "n.txt") }
        if (quedan == null) {
            val sale = cambiar(6, archivo, VaultData(entries = listOf(nota(id).copy(attachments = listOf(AttachmentRef("0".repeat(32), "n", 3, "s", "k"))))))
            igual("adjuntar a $id", Fallo(Codigo.YA_NO_ESTA), sale)
            return archivo
        }
        val nuevo = quedan.entries.first { it.id == id }.attachments.last()
        return guardada("adjuntar a $id", archivo, 6, nota(id).copy(attachments = listOf(nuevo))) { quedan }
    }

    /** Lo que no es editar una que ya está: entradas nuevas, personales, la segunda identidad, las de la papelera y los adjuntos. */
    @Test fun loDemasQueSeGuardaComoLa212() {
        var archivo = sellado(variada())
        val sobra = nota("z", "nueva").copy(
            history = versiones(2), attachments = listOf(AttachmentRef("1".repeat(32), "n", 3, "s", "k")), deletedAt = 5, passwordHistory = listOf(PasswordChange("p", 1)),
        )
        archivo = editar(archivo, sobra.copy(folderId = "c2"))
        archivo = editar(archivo, sobra.copy(id = "z1", folderId = "no está"))
        archivo = editar(archivo, VaultEntry("z2", EntryType.LOGIN, "z2", password = "p", createdAt = 1, updatedAt = 2))
        assertEquals("con su fecha", AHORA, datosDe(archivo).entries.first { it.id == "z2" }.passwordChangedAt)
        archivo = editar(archivo, sobra.copy(id = "z3", type = EntryType.CONTACT, folderId = "c1"))
        assertEquals(5, datosDe(archivo).entries.count { it.id.startsWith("z") || it.id == "i" })
        // La identidad que hay se edita; otra, no.
        archivo = editar(archivo, sobra.copy(id = "i", type = EntryType.IDENTITY, title = "i", folderId = "c1"))
        val otra = sobra.copy(id = "j", type = EntryType.IDENTITY)
        assertEquals("la segunda", archivo, editar(archivo, otra))
        assertEquals("sin identidad, sí", "j", datosDe(editar(sellado(VaultData()), otra)).entries.single().id)
        // Una de la papelera no se escribe encima.
        assertEquals("la de la papelera", archivo, editar(archivo, nota("n", "otra")))
        archivo = adjuntar(archivo, "b")
        archivo = adjuntar(archivo, "z2")
        assertEquals(listOf(2, 1), listOf("b", "z2").map { id -> datosDe(archivo).entries.first { it.id == id }.attachments.size })
        for (id in listOf("i", "z3", "n", "no está")) assertEquals(id, archivo, adjuntar(archivo, id))
        // Los adjuntos, la carpeta y el último uso no los cambia el editor, mande lo que mande.
        archivo = mover(usar(archivo, "b"), "b", "c1")
        editar(archivo, nota("b", "otra"))
    }

    @Test fun importar_v2_y_v3_con_una_entrada_grande() {
        for (version in 2..3) {
            val grande = nota("a", "x".repeat(70_000)).copy(passwordHistory = List(3) { PasswordChange("p$it", it.toLong()) })
            val otra = VaultEntry("b", EntryType.LOGIN, "b", password = "p", createdAt = 1, updatedAt = 2)
            var archivo = importada("la $version", sellado(lista(listOf(grande, otra)), version)).texto
            archivo = editar(archivo, otra.copy(password = "q"))
            // Una carpeta, para moverla.
            val conCarpeta = datosDe(archivo).copy(folders = listOf(Folder("c", "Casa")))
            archivo = cambiar(0, archivo, conCarpeta).also { assertEquals(0, it.codigo) }.texto
            archivo = mover(archivo, "a", "c")
            archivo = usar(archivo, "a")
            editar(archivo, datosDe(archivo).entries.first().copy(notes = "y".repeat(69_000)))
            val noCabe = cambiar(4, archivo, VaultData(entries = listOf(grande.copy(title = "otro"))))
            assertEquals("sin bajar de 64 KiB", Fallo(Codigo.NO_CABE, 2), noCabe.fallo)
            archivo = aLaPapelera(archivo, "a")
            archivo = editar(archivo, otra.copy(username = "u", password = "q"))
            assertEquals(listOf("b", "a"), datosDe(archivo).entries.map { it.id })
            assertEquals("lo grande sigue", 70_000, datosDe(archivo).entries.last().notes.length)
        }
    }

    @Test fun cadaCambioEscribeLosMismosBytes() {
        val r = Random(311)
        var archivo = sellado(variada())
        repeat(200) { n ->
            val d = datosDe(archivo)
            val vivas = d.entries.filter { it.deletedAt == null && !it.type.isPersonal }
            val id = if (n % 7 == 0 || vivas.isEmpty()) d.entries[r.nextInt(d.entries.size)].id else vivas[r.nextInt(vivas.size)].id
            val e = d.entries.first { it.id == id }
            archivo = when (r.nextInt(6)) {
                0 -> mover(archivo, id, listOf(null, "c1", "c2")[r.nextInt(3)])
                1 -> usar(archivo, id)
                2 -> if (vivas.size > 1) aLaPapelera(archivo, id) else archivo
                3, 4 -> if (e.type.isPersonal || e.deletedAt != null) archivo else editar(archivo, e.copy(password = "p${r.nextInt(3)}", notes = "n${r.nextInt(3)}", updatedAt = AHORA))
                else -> {
                    val nuevos = d.copy(entries = (d.entries + nota("z$n")).sortedBy { it.id }, name = "n$n")
                    val espera = oraculo { VaultCrypto.write(VaultCrypto.decodeFile(archivo), DEK, nuevos.fittedForSave(d), Puesto()) }
                    cambiar(0, archivo, nuevos).also { igual("los datos enteros", espera, it) }.texto
                }
            }
        }
    }

    /** Datos de la versión 4 que miden justo [mide] en JSON, o la lista de la 3 que los da al pasar a la 4. */
    private fun justa(mide: Long, version: Int): String {
        val etiqueta = "0123456789abcdef".repeat(2)
        val hueco = jsonBytes(VaultData(entries = listOf(nota("a", "x")), vaultTag = etiqueta)) - 1
        val a = nota("a", "x".repeat((mide - hueco).toInt()))
        return if (version == 4) json(VaultData(entries = listOf(a), vaultTag = etiqueta)) else lista(listOf(a))
    }

    @Test fun los_bordes_de_una_copia() {
        val tope = VaultLimits.VAULT_MAX_DATA_BYTES.toLong()
        for (version in 3..4) {
            for (mide in listOf(tope, tope + 4 * 1024, tope + 4 * 1024 + 1)) {
                val sale = importada("la $version con $mide", sellado(justa(mide, version), version))
                assertEquals(if (mide > tope + 4 * 1024) Fallo(Codigo.COPIA_CON_MALA_FORMA) else Fallo(0), sale.fallo)
            }
        }
    }

    @Test fun importar_la_que_solo_cabe_recortando() {
        val entradas = List(400) { nota("e$it", "x".repeat(58_000)).copy(history = versiones(4, "y".repeat(2_000))) }
        val copia = lista(entradas)
        assertTrue(copia.length > VaultLimits.VAULT_MAX_DATA_BYTES + 4 * 1024)
        val sale = importada("la 3", sellado(copia, 3))
        val quedan = datosDe(sale.texto).entries.sumOf { it.history.size }
        assertTrue("$quedan", quedan in 1 until 1_600)
        // La misma en la versión 4 no se recorta, así que no cabe.
        val cuatro = importada("la 4", sellado(json(VaultData(entries = entradas, vaultTag = "0".repeat(32))), 4))
        assertEquals(Fallo(Codigo.COPIA_CON_MALA_FORMA), cuatro.fallo)
    }

    @Test fun una_v4_no_se_recorta() {
        val d = VaultData(entries = listOf(nota("a", "x".repeat(70_000)).copy(history = versiones(25)), nota("b").copy(history = versiones(25))))
        val sale = importada("con 25 versiones", sellado(d))
        assertEquals(listOf(25, 25), datosDe(sale.texto).entries.map { it.history.size })
        // La misma, en la 3, se queda con 20.
        assertEquals(listOf(20, 20), datosDe(importada("la 3", sellado(lista(d.entries), 3)).texto).entries.map { it.history.size })
    }

    @Test fun abrir_y_cambiar_la_maestra_no_ajustan() {
        val justa = appJson.decodeFromString(VaultData.serializer(), justa(VaultLimits.VAULT_MAX_DATA_BYTES.toLong() - 20_000, 4))
        val archivo = sellado(justa.copy(entries = justa.entries + nota("b").copy(history = versiones(25, "z".repeat(1_000)))))
        assertTrue(jsonBytes(datosDe(archivo)) > VaultLimits.VAULT_MAX_DATA_BYTES)
        for ((que, espera, sale) in listOf(
            Triple("con la maestra", conMaestraEnLa212(archivo), conMaestra(archivo)),
            Triple("con la huella", conClaveEnLa212(archivo), conClave(archivo)),
            Triple("otra maestra", oraculo { VaultCrypto.changeMaster(VaultCrypto.decodeFile(archivo), DEK, "otra ñ".toCharArray(), AHORA, MINIMO, Puesto()).first }, otraMaestra(archivo)),
        )) {
            assertEquals(que, 0, sale.codigo)
            igual(que, espera, sale)
        }
    }

    @Test fun importar_como_nueva_borra_la_fecha_de_comprobacion() {
        val d = variada().copy(vaultTag = "a".repeat(32))
        for (archivo in listOf(sellado(d), sellado(variada()), sellado(lista(d.entries), 3), sinVersion(sellado(lista(d.entries), 2)), sinVersion(sellado(lista(d.entries), 3)), sellado(lista(d.entries), 2))) {
            for (kdf in listOf(MINIMO, KdfParams(16, 2, 1))) {
                val sale = importada("como nueva", archivo, kdf, nueva = true, conAdjuntos = true)
                val hay = datosDe(sale.texto)
                assertEquals(0L, hay.lastCheckedBackupAt)
                assertNotEquals(d.vaultTag, hay.vaultTag)
                importada("encima", archivo, kdf, nueva = false, conAdjuntos = true)
            }
        }
        assertEquals(7L, datosDe(importar(sellado(d), conAdjuntos = true).texto).lastCheckedBackupAt)
        assertEquals(Fallo(Codigo.COPIA_CON_MALA_FORMA, 3), importada("sin sus archivos", sellado(d)).fallo)
    }

    @Test fun lo_que_solo_mira_checkCopyData() {
        val campo = CustomField("f", "n", FieldKind.TEXT, "v")
        val e = nota("a")
        val con = { x: VaultEntry -> VaultData(entries = listOf(x)) }
        val adjunto = AttachmentRef("0".repeat(32), "n", 5 * 1024 * 1024, "s", "k")
        val identidad = VaultEntry("i", EntryType.IDENTITY, "i", createdAt = 1, updatedAt = 2)
        val casos = listOf(
            true to VaultData(folders = listOf(Folder("c", "😀".repeat(60))), views = listOf(SavedView("v", "ñ".repeat(60), EntryFilter()))),
            false to VaultData(folders = listOf(Folder("c", "n".repeat(61)))),
            false to VaultData(views = listOf(SavedView("v", "n".repeat(61), EntryFilter()))),
            false to VaultData(folders = listOf(Folder("c", "n", parentId = "c"))),
            true to VaultData(vaultTag = "0123456789abcdef".repeat(2)),
            false to VaultData(vaultTag = "0123456789abcdeF".repeat(2)),
            false to VaultData(vaultTag = "0".repeat(31)),
            false to VaultData(vaultTag = "0".repeat(33)),
            false to VaultData(vaultTag = "٠".repeat(32)),
            true to con(e.copy(fields = listOf(campo, campo.copy(id = "g")))),
            false to con(e.copy(fields = listOf(campo, campo.copy(name = "otro")))),
            false to con(e.copy(history = listOf(EntryVersion(1, e.copy(fields = listOf(campo, campo)))))),
            false to con(e.copy(history = listOf(EntryVersion(1, e.copy(fields = List(31) { campo.copy(id = "f$it") }))))),
            false to con(e.copy(fields = listOf(campo.copy(value = "v".repeat(10_001))))),
            true to con(e.copy(id = "x".repeat(1024))),
            false to con(e.copy(id = "x".repeat(1025))),
            false to con(e.copy(id = "")),
            false to con(e.copy(id = "a\u007f")),
            false to con(e.copy(id = "a\u009f")),
            true to con(e.copy(id = "a\u00a0")),
            false to VaultData(entries = listOf(e, e)),
            true to con(identidad),
            false to con(identidad.copy(attachments = listOf(adjunto))),
            false to con(identidad.copy(type = EntryType.CONTACT, passwordHistory = listOf(PasswordChange("p", 1)))),
            false to VaultData(entries = listOf(identidad, identidad.copy(id = "j"))),
            true to VaultData(entries = listOf(identidad, identidad.copy(id = "j", deletedAt = 1))),
            true to con(e.copy(attachments = List(10) { adjunto })),
            false to con(e.copy(attachments = List(10) { adjunto } + adjunto.copy(size = 1))),
            false to con(e.copy(attachments = listOf(adjunto.copy(size = adjunto.size + 1)))),
            false to con(e.copy(attachments = listOf(adjunto.copy(size = -1)))),
        )
        for ((n, caso) in casos.withIndex()) {
            val (vale, d) = caso
            val sale = importada("el caso $n", sellado(d), conAdjuntos = true)
            assertEquals("el caso $n", if (vale) 0 else Codigo.COPIA_CON_MALA_FORMA.valor, sale.codigo)
        }
    }

    /** Lo que se importa de los archivos que escribieron las versiones de verdad. */
    @Test fun importarLasDeVerdad() {
        for ((recurso, maestra) in listOf("vault-1.1" to "maestra-de-prueba", "vault-1.4.3" to "maestra-de-prueba-143", "vault-2.1.2" to "maestra-de-prueba-212")) {
            val archivo = javaClass.getResource("/seguridad/$recurso.json")!!.readText()
            val espera = oraculo {
                val f = VaultCrypto.decodeFile(archivo)
                VaultCrypto.afterMasterUnlock(f, VaultCrypto.unlock(f, maestra.toCharArray(), MONTON), maestra.toCharArray(), AHORA, MINIMO, Puesto())
            }
            val sale = nucleo(longArrayOf(5) + coste(MINIMO) + longArrayOf(AHORA, 0, 1), archivo, utf16(maestra), ByteArray(0))
            igual(recurso, espera, sale)
        }
        assertArrayEquals(ByteArray(0), importar("no es un archivo").archivo)
        assertEquals(Codigo.FORMATO_NO_COMPATIBLE.valor, importar("no es un archivo").codigo)
    }

    private companion object {
        const val AHORA = 1_900_000_000_000L
        const val MARCA = AHORA - 1_000
        const val MAESTRA = "maestra ñ"
        const val CON_ADJUNTOS = "trae adjuntos"

        /** En KiB, de sobra para el coste de los tests. */
        const val MONTON = 1024L * 1024
        val MINIMO = KdfParams(8, 1, 1)
        val DEK = ByteArray(32) { (it + 1).toByte() }
        val SAL = ByteArray(16) { it.toByte() }
        val NONCE = ByteArray(12) { it.toByte() }
        val AZAR = ByteArray(512).also { Random(7).nextBytes(it) }

        fun b64(b: ByteArray): String = Base64.getEncoder().encodeToString(b)
    }
}
