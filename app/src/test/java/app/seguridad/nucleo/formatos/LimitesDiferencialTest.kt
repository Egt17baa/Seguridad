// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.nucleo.Bloque
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoNativo
import app.seguridad.oraculo.core.appJson
import app.seguridad.oraculo.crypto.Aead
import app.seguridad.oraculo.crypto.TotpSecret
import app.seguridad.oraculo.crypto.aead
import app.seguridad.oraculo.vault.AttachmentRef
import app.seguridad.oraculo.vault.BackupReader
import app.seguridad.oraculo.vault.CustomField
import app.seguridad.oraculo.vault.ENTRY_TOO_BIG
import app.seguridad.oraculo.vault.EntryFilter
import app.seguridad.oraculo.vault.EntryType
import app.seguridad.oraculo.vault.EntryVersion
import app.seguridad.oraculo.vault.FIELD_NAME_TOO_LONG
import app.seguridad.oraculo.vault.FIELD_VALUE_TOO_LONG
import app.seguridad.oraculo.vault.FOLDERS_TOO_DEEP
import app.seguridad.oraculo.vault.FOLDER_CYCLE
import app.seguridad.oraculo.vault.FieldKind
import app.seguridad.oraculo.vault.Folder
import app.seguridad.oraculo.vault.HISTORY_TOO_BIG
import app.seguridad.oraculo.vault.NotesFormat
import app.seguridad.oraculo.vault.ORGANIZE_DAMAGED
import app.seguridad.oraculo.vault.PasswordChange
import app.seguridad.oraculo.vault.SavedView
import app.seguridad.oraculo.vault.TOO_MANY_FIELDS
import app.seguridad.oraculo.vault.TOO_MANY_FOLDERS
import app.seguridad.oraculo.vault.TOO_MANY_TAG_COLORS
import app.seguridad.oraculo.vault.TOO_MANY_VIEWS
import app.seguridad.oraculo.vault.TagColor
import app.seguridad.oraculo.vault.VAULT_NAME_TOO_LONG
import app.seguridad.oraculo.vault.VAULT_TOO_BIG
import app.seguridad.oraculo.vault.VaultCrypto
import app.seguridad.oraculo.vault.VaultData
import app.seguridad.oraculo.vault.VaultEntry
import app.seguridad.oraculo.vault.VaultFile
import app.seguridad.oraculo.vault.VaultKdf
import app.seguridad.oraculo.vault.VaultLimitExceeded
import app.seguridad.oraculo.vault.VaultLimits
import app.seguridad.oraculo.vault.checkStructure
import app.seguridad.oraculo.vault.dataAad
import app.seguridad.oraculo.vault.entryLimitProblem
import app.seguridad.oraculo.vault.fitted
import app.seguridad.oraculo.vault.fittedForSave
import app.seguridad.oraculo.vault.jsonBytes
import app.seguridad.oraculo.vault.purgedTrash
import app.seguridad.oraculo.vault.withVersion
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Base64
import java.util.Random
import app.seguridad.core.appJson as jsonApp
import app.seguridad.vault.VaultCrypto as CriptoApp
import app.seguridad.vault.VaultData as DatosApp
import app.seguridad.vault.VaultLimitExceeded as NoCabeApp
import app.seguridad.vault.fitted as recortadaApp
import app.seguridad.vault.fittedForSave as ajustadaApp
import app.seguridad.vault.purgedTrash as vaciadaApp
import app.seguridad.vault.withVersion as conVersionApp

/**
 * 3.0, parte 3, tarea 3.10: los límites, el historial y la papelera del núcleo (`boveda/limites.rs` y `boveda/historial.rs`) contra
 * los de la v2.1.2 (`fittedForSave`, `withVersion`, `purgedTrash` y, de `readAsImported`, `upgraded` y `fitted`): el mismo JSON, o el
 * mismo límite que falla.
 *
 * Hasta la parte 5 importar usa los de Kotlin, así que uno de cada diez casos va también contra los de la app.
 */
class LimitesDiferencialTest {
    @get:Rule val tmp = TemporaryFolder()

    @Before fun conElNucleo() = assertTrue(Nucleo.cargar())

    /** Cuántas veces ha pasado cada cosa: un diferencial que no llega a un límite no lo compara. */
    private val veces = java.util.TreeMap<String, Int>()

    private fun pasa(que: String) = veces.merge(que, 1, Int::plus)

    private fun json(d: VaultData) = appJson.encodeToString(VaultData.serializer(), d)

    /** Los mismos datos en objetos nuevos, como los que llegan por `reemplazarDatosTemporal`. */
    private fun releida(d: VaultData) = appJson.decodeFromString(VaultData.serializer(), json(d))

    /** [json] con sus sustitutos sueltos escapados: en UTF-8 llegarían al núcleo como `?`. */
    private fun conSueltos(json: String) = SUELTO.replace(json) { "\\u%04x".format(it.value.single().code) }

    private fun nucleo(numeros: LongArray, antes: VaultData?, nuevos: VaultData) = nucleo(numeros, antes, json(nuevos))

    private fun nucleo(numeros: LongArray, antes: VaultData?, nuevos: String): Pair<List<Long>, String> {
        val partes = listOf(antes?.let(::json).orEmpty(), nuevos).map { Bloque.Parte.bytes(conSueltos(it).toByteArray()) }
        val (hecho, queda) = Bloque.leer(NucleoNativo.probarReglas(Bloque.escribir(Bloque.Parte.numeros(numeros), partes[0], partes[1])), 2)
        return hecho.asLongBuffer().let { b -> List(b.remaining()) { b.get() } } to Bloque.bytes(queda).decodeToString()
    }

    /** Lo que la app de hoy hace con lo mismo. */
    private fun app(d: VaultData) = jsonApp.decodeFromString(DatosApp.serializer(), json(d))

    private fun json(d: DatosApp) = jsonApp.encodeToString(DatosApp.serializer(), d)

    private fun igual(que: String, deLaApp: Pair<List<Long>, String>, hay: Pair<List<Long>, String>) {
        // Lo que se guarda son los bytes, y ahí un sustituto suelto es un `?`.
        val espera = deLaApp.first to deLaApp.second.toByteArray().decodeToString()
        if (espera == hay) return
        val en = espera.second.commonPrefixWith(hay.second).length
        fun cerca(t: String) = t.substring(maxOf(0, en - 200), minOf(t.length, en + 200))
        throw AssertionError("$que: ${espera.first} y ${hay.first}, ${espera.second.length} y ${hay.second.length}, en $en:\n${cerca(espera.second)}\n${cerca(hay.second)}")
    }

    /** Lo que queda al guardar [nuevos] en lugar de [antes], o nulo si no cabe. Con [tope], el de la bóveda entera es ese. */
    private fun ajustar(antes: VaultData?, nuevos: VaultData, tope: Int = 0, conLaApp: Boolean = false): VaultData? {
        val cuales = nuevos.entries.map { e -> antes?.entries.orEmpty().indexOfFirst { it === e }.toLong() }
        val espera = try {
            if (tope == 0) {
                nuevos.fittedForSave(antes)
            } else {
                // `fittedForSave` no deja elegir el tope; estos son sus pasos, sin nada antes.
                check(antes == null)
                nuevos.fitted(tope.toLong()).also { d ->
                    d.checkStructure()
                    d.entries.forEach { e -> e.entryLimitProblem()?.let { throw VaultLimitExceeded(it) } }
                    if (jsonBytes(d) > tope) throw VaultLimitExceeded(VAULT_TOO_BIG)
                }
            }.let { it to null }
        } catch (e: VaultLimitExceeded) {
            null to e.message
        }
        val (queda, texto) = espera
        val limite = if (texto == null) 0 else 1L + LIMITES.indexOf(texto).also { assertTrue(texto, it >= 0) }
        igual("ajustar", listOf(limite, 0L) to json(queda ?: nuevos), nucleo(longArrayOf(0, tope.toLong()) + cuales, antes, nuevos))
        if (conLaApp) {
            val vieja = antes?.let(::app)
            val nueva = app(nuevos).let { d -> d.copy(entries = d.entries.mapIndexed { i, e -> cuales[i].toInt().let { if (it < 0) e else vieja!!.entries[it] } }) }
            val deLaApp = try {
                json(nueva.ajustadaApp(vieja))
            } catch (e: NoCabeApp) {
                e.message
            }
            assertEquals("la que se queda en Kotlin", if (queda == null) texto else json(queda), deLaApp)
        }
        pasa(texto ?: if (queda!!.entries.zip(nuevos.entries).all { (a, b) -> a.history.size == b.history.size }) "cabe" else "se recorta")
        if (queda != null && antes != null && queda.entries.any { it.entryLimitProblem() != null }) pasa("se conserva una que ya no cabía")
        return queda
    }

    private fun conVersion(antes: VaultEntry, nueva: VaultEntry, ahora: Long, conLaApp: Boolean = false): VaultEntry {
        val queda = nueva.withVersion(antes, ahora)
        fun de(e: VaultEntry) = VaultData(entries = listOf(e))
        igual("con versión", listOf(0L, 0L) to json(de(queda)), nucleo(longArrayOf(1, ahora), de(antes), de(nueva)))
        if (conLaApp) {
            val (a, n) = listOf(antes, nueva).map { app(de(it)).entries.single() }
            assertEquals("la que se queda en Kotlin", json(de(queda)), json(DatosApp(entries = listOf(n.conVersionApp(a, ahora)))))
        }
        pasa(if (queda.history.firstOrNull()?.savedAt == ahora) "una versión" else "sin versión")
        return queda
    }

    private fun vaciar(d: VaultData, ahora: Long, marca: Long, conLaApp: Boolean = false): VaultData {
        val queda = d.purgedTrash(ahora, marca)
        val quitadas = d.entries.size - queda.entries.size
        igual("vaciar en $ahora con $marca", listOf(quitadas.toLong(), if (queda.trashPurgeSkipped) 1 else 0) to json(queda), nucleo(longArrayOf(2, ahora, marca), null, d))
        if (conLaApp) assertEquals("la que se queda en Kotlin", json(queda), json(app(d).vaciadaApp(ahora, marca)))
        pasa(if (queda.trashPurgeSkipped) "la papelera se salta" else if (quitadas > 0) "la papelera se vacía" else "la papelera se queda")
        return queda
    }

    private fun lista(entradas: List<VaultEntry>) = conSueltos(appJson.encodeToString(ListSerializer(VaultEntry.serializer()), entradas))

    /** Una copia de la [version] 2 o 3 con esos datos, sellada con [CLAVE]. */
    private fun sellada(lista: String, version: Int): VaultFile {
        val f = VaultFile(VaultFile.FORMAT, version, VaultKdf(1024, 1, 1), salt = "", wrappedKey = "", data = "")
        val nonce = ByteArray(12)
        return f.copy(data = Base64.getEncoder().encodeToString(nonce + aead(Aead.AES_256_GCM, true, CLAVE, nonce, dataAad(f, version), lista.toByteArray())))
    }

    /** Lo que se importa de [copia], que abre [dek] (R87). Con [tope], el de la bóveda entera es ese. */
    private fun importar(copia: VaultFile, dek: ByteArray, tope: Int = 0, conLaApp: Boolean = false): VaultData {
        val abierta = VaultCrypto.readAsImported(copia, dek, copy = true)
        val entera = abierta.imported
        // Con un tope menor se recorta lo ya recortado: si con los 24 MiB solo sobraba dentro de cada entrada, es lo mismo que hacerlo de una vez.
        val queda = if (tope == 0) entera else entera.fitted(tope.toLong())
        // La etiqueta, que sale al azar, la pone quien llama.
        val sale = nucleo(longArrayOf(3, abierta.known.version.toLong(), tope.toLong()), VaultData(vaultTag = entera.vaultTag), VaultCrypto.readJson(copia, dek))
        igual("pasar a la 4 con $tope", listOf(0L, 0L) to json(queda), sale)
        if (conLaApp) {
            val deLaApp = CriptoApp.readAsImported(CriptoApp.decodeFile(VaultCrypto.encodeFile(copia)), dek, copy = true).imported.copy(vaultTag = entera.vaultTag)
            assertEquals("la que se queda en Kotlin", json(queda), json(if (tope == 0) deLaApp else deLaApp.recortadaApp(tope.toLong())))
        }
        for ((antes, e) in abierta.read.entries.zip(entera.entries)) {
            val habia = antes.history.size.takeIf { it > 0 } ?: antes.passwordHistory.size
            if (antes.history.isEmpty() && e.history.isNotEmpty()) pasa(if (e.type == EntryType.LOGIN) "pasa de un acceso" else "pasa de otro tipo")
            if (antes.history.isNotEmpty() && antes.passwordHistory.isNotEmpty()) pasa("ya traía historial")
            if (e.history.size < habia) pasa(if (e.history.isEmpty()) "no queda ninguna" else "se recorta la entrada")
        }
        if (queda.entries.sumOf { it.history.size } < entera.entries.sumOf { it.history.size }) pasa("se recorta la bóveda")
        if (tope > 0 && jsonBytes(queda) > tope) pasa("ni sin historial cabe")
        if (queda.entries.any { it.entryLimitProblem() != null }) pasa("entra una que ajustar no deja")
        return queda
    }

    /** Bóvedas al borde de un límite y cambios como los de la app. */
    private inner class Azar(semilla: Long) {
        val r = Random(semilla)
        private var ids = 0

        fun <T> uno(de: List<T>): T = de[r.nextInt(de.size)]

        fun texto(largo: Int) = buildString {
            repeat(largo) { if (r.nextInt(16) == 0) appendCodePoint(uno(RAROS)) else append('n') }
        }

        /** Unos segundos alrededor de [T0], para que haya fechas repetidas; de vez en cuando, un extremo. */
        fun hora(): Long = if (r.nextInt(12) == 0) uno(EXTREMOS) else T0 + r.nextInt(6)

        fun dias() = uno(listOf(0L, 1, 2, 3, 29, 30, 31, 33, 400)) * DIA + r.nextInt(3) - 1

        /** Sin adjuntos, como todas las que guarda la app: en el núcleo no tienen dónde ponerlos. */
        fun version(largo: Int) = EntryVersion(hora(), sencilla().copy(notes = texto(largo), attachments = emptyList()))

        /** Una entrada corta, con sus contraseñas. */
        fun sencilla(): VaultEntry {
            val tipo = uno(listOf(EntryType.LOGIN, EntryType.LOGIN, EntryType.WIFI, EntryType.NOTE, EntryType.CARD))
            return VaultEntry(
                "e${ids++}", tipo, texto(3), username = texto(r.nextInt(3)), password = uno(CLAVES), createdAt = hora(), updatedAt = hora(),
                fields = if (tipo == EntryType.WIFI) listOf(CustomField("password", "Clave", FieldKind.HIDDEN, uno(CLAVES))) else emptyList(),
                passwordHistory = List(r.nextInt(3)) { PasswordChange(uno(CLAVES), hora()) },
                attachments = if (r.nextInt(4) == 0) listOf(AttachmentRef("a${ids++}", "foto.jpg", 12, "00", "AA==")) else emptyList(),
                passwordChangedAt = if (r.nextInt(3) == 0) hora() else null, deletedAt = if (r.nextInt(5) == 0) T0 - dias() else null,
            )
        }

        /** Una al borde de lo que cabe en una entrada, por uno de sus lados. */
        fun alBorde(): VaultEntry {
            val e = sencilla()
            fun campo(nombre: Int, valor: Int) = CustomField("f${ids++}", texto(nombre), uno(FieldKind.entries), texto(valor))
            return when (r.nextInt(5)) {
                0 -> {
                    val notas = texto(1_000).repeat(48)
                    val mide = jsonBytes(VaultEntry.serializer(), e.copy(notes = notas, passwordChangedAt = null))
                    e.copy(notes = notas + "n".repeat((VaultLimits.ENTRY_MAX_JSON_BYTES - mide).toInt() + r.nextInt(5) - 2))
                }
                1 -> e.copy(history = List(18 + r.nextInt(6)) { version(r.nextInt(40)) })
                2 -> {
                    val versiones = List(2 + r.nextInt(5)) { version(3_000 + r.nextInt(9_000)) }
                    val falta = VaultLimits.HISTORY_MAX_BYTES - 2 - versiones.sumOf { jsonBytes(EntryVersion.serializer(), it) + 1 } - jsonBytes(EntryVersion.serializer(), version(0).copy(savedAt = T0))
                    e.copy(history = versiones + version(maxOf(0, falta.toInt() * 2 / 3 + r.nextInt(60) - 30)))
                }
                3 -> e.copy(fields = List(29 + r.nextInt(3)) { campo(if (r.nextInt(20) == 0) 98 + r.nextInt(5) else 4, 4) })
                else -> e.copy(fields = List(2) { campo(3, if (r.nextInt(3) == 0) 9_999 + r.nextInt(3) else 5) })
            }
        }

        /** Una de las versiones 2 y 3, con contraseñas antiguas; y con historial o en otro tipo, que solo se hace a mano. */
        fun deAntes(): VaultEntry {
            val e = if (r.nextInt(5) == 0) alBorde() else sencilla()
            val notas = if (r.nextInt(3) == 0) e.notes else texto(uno(listOf(40, 2_900, 3_300, 13_000, 30_000, 66_000)))
            return e.copy(notes = notas, passwordHistory = List(uno(listOf(0, 1, 5, 20, 25))) { PasswordChange(uno(CLAVES) + texto(2), hora()) })
        }

        fun carpetas(): List<Folder> = when (r.nextInt(4)) {
            0 -> List(499 + r.nextInt(3)) { Folder("c$it", "n") }
            // Una cadena: la madre de cada una es la siguiente, y la última puede no estar o ser de la cadena.
            1 -> (4 + r.nextInt(3)).let { n -> List(n) { Folder("c$it", "n", parentId = if (it < n - 1) "c${it + 1}" else uno(listOf(null, null, "no", "c${r.nextInt(n)}"))) }.shuffled(r) }
            2 -> List(3) { Folder("c${r.nextInt(8)}", "n", parentId = uno(listOf(null, "c${r.nextInt(3)}")), order = r.nextInt(3)) }
            else -> emptyList()
        }

        fun organizada(d: VaultData) = when (r.nextInt(4)) {
            0 -> d.copy(folders = carpetas())
            1 -> d.copy(views = List(49 + r.nextInt(3)) { SavedView(if (r.nextInt(80) == 0) "v0" else "v$it", "n", EntryFilter(tags = setOf("x", "ñ"))) })
            2 -> d.copy(tagColors = (1..199 + r.nextInt(3)).associate { "t$it" to uno(TagColor.entries) })
            else -> d.copy(name = texto(99 + r.nextInt(3)))
        }

        fun boveda(): VaultData {
            val d = VaultData(entries = (listOf(alBorde()) + List(r.nextInt(4)) { sencilla() }).shuffled(r), lastUnlockAt = T0 - dias(), trashPurgeSkipped = r.nextInt(4) == 0, vaultTag = "00")
            return if (r.nextInt(3) == 0) organizada(d) else d
        }

        /** Un cambio de lo que lleva [e], sin contar su versión. */
        fun editada(e: VaultEntry): VaultEntry = when (r.nextInt(12)) {
            0 -> e.copy(title = texto(3))
            1 -> e.copy(notes = e.notes + "n")
            2 -> e.copy(notes = e.notes.dropLast(1))
            3 -> e.copy(password = uno(CLAVES))
            4 -> e.copy(type = uno(EntryType.entries))
            5 -> e.copy(tags = e.tags + uno(listOf("x", "ñ")), favorite = !e.favorite)
            6 -> e.copy(fields = e.fields.map { it.copy(value = uno(CLAVES)) })
            7 -> e.copy(fields = e.fields + CustomField("f${ids++}", "n", FieldKind.TEXT, "v", expires = true), notesFormat = NotesFormat.LIMITED)
            8 -> e.copy(totp = TotpSecret("GEZDGNBV", issuer = "i", algorithm = uno(listOf("SHA1", "SHA256")), digits = uno(listOf(6, 8))))
            9 -> e.copy(updatedAt = hora(), lastUsedAt = hora(), passwordChangedAt = hora())
            10 -> e.copy(attachments = emptyList(), passwordHistory = emptyList(), expiresAt = hora(), rotateMonths = 6)
            else -> e
        }

        fun deSitio(e: VaultEntry) = when (r.nextInt(3)) {
            0 -> e.copy(folderId = uno(listOf(null, "c0", "c1")))
            1 -> e.copy(lastUsedAt = hora())
            else -> e.copy(deletedAt = if (e.deletedAt == null) T0 else null)
        }

        fun cambiada(d: VaultData): VaultData {
            if (d.entries.isEmpty()) return d.copy(entries = listOf(sencilla()))
            val en = r.nextInt(d.entries.size)
            fun con(e: VaultEntry) = d.copy(entries = d.entries.toMutableList().also { it[en] = e })
            val e = d.entries[en]
            return when (r.nextInt(14)) {
                in 0..4 -> con(conVersion(e, editada(e), hora(), r.nextInt(10) == 0))
                5 -> con(editada(e))
                6, 7 -> con(deSitio(e))
                8 -> d.copy(entries = d.entries + if (r.nextBoolean()) sencilla() else alBorde())
                9 -> d.copy(entries = d.entries - e)
                // Dos con el mismo id no salen de la app, pero una bóveda dañada las puede traer.
                10 -> d.copy(entries = (d.entries + editada(e)).shuffled(r))
                11 -> releida(d)
                12 -> releida(d).let { n -> n.copy(entries = n.entries.map { if (r.nextInt(3) == 0) deSitio(it) else it }) }
                else -> organizada(d)
            }
        }
    }

    private fun secuencias(semilla: Long, cuantas: Int) {
        val a = Azar(semilla)
        repeat(cuantas) {
            var d = a.boveda()
            ajustar(null, d, conLaApp = a.r.nextInt(10) == 0)
            repeat(3) {
                val nueva = a.cambiada(d)
                val queda = ajustar(d, nueva, conLaApp = a.r.nextInt(10) == 0)
                // Una que no cabe se queda a veces: es la bóveda vieja que ya pasaba de un límite.
                d = queda ?: if (a.r.nextInt(3) == 0) nueva else d
                val historial = d.entries.sumOf { e -> e.history.sumOf { jsonBytes(EntryVersion.serializer(), it) + 1 } }.toInt()
                if (historial > 0) ajustar(null, d, tope = jsonBytes(d).toInt() + 3 - a.r.nextInt(historial + 40))
                if (a.r.nextInt(3) == 0) {
                    val ahora = if (a.r.nextInt(8) == 0) a.uno(EXTREMOS) else T0 + a.dias()
                    d = vaciar(d, ahora, if (a.r.nextInt(8) == 0) a.uno(EXTREMOS) else ahora - a.dias(), a.r.nextInt(10) == 0)
                }
            }
        }
    }

    /** 5 000 secuencias de cambios, siempre las mismas, sobre bóvedas al borde de cada límite. */
    @Test fun lasMismasReglasQueLaApp() {
        for (semilla in 1L..5) secuencias(310 + semilla, 1_000)
        val nunca = (LIMITES - HISTORY_TOO_BIG + listOf("cabe", "se recorta", "se conserva una que ya no cabía", "una versión", "sin versión", "la papelera se salta", "la papelera se vacía", "la papelera se queda"))
            .filter { (veces[it] ?: 0) < 20 }
        assertTrue("casi nunca pasa $nunca: $veces", nunca.isEmpty())
        assertEquals("el historial se recorta antes de mirarlo", null, veces[HISTORY_TOO_BIG])
    }

    /** El borde de verdad de la bóveda entera, con historial y sin él. */
    @Test fun losVeinticuatroMegas() {
        val a = Azar(24)
        val notas = a.texto(1_000).repeat(48)
        fun nota(i: Int) = VaultEntry("e$i", EntryType.NOTE, "t", notes = notas, createdAt = 0, updatedAt = 0)
        for (conHistorial in listOf(false, true)) {
            val versiones = { i: Int -> if (conHistorial) List(3) { EntryVersion(T0 + (i * 7 + it) % 50, nota(i).copy(notes = notas.take(9_000))) } else emptyList() }
            val una = jsonBytes(VaultEntry.serializer(), nota(100).copy(history = versiones(100))) + 1
            val d = VaultData(entries = List((VaultLimits.VAULT_MAX_DATA_BYTES / una).toInt()) { nota(it).copy(history = versiones(it)) })
            val falta = (VaultLimits.VAULT_MAX_DATA_BYTES - jsonBytes(d)).toInt()
            for (n in listOf(falta - 1, falta, falta + 1, falta + 30_000)) {
                // El resto va en el título de varias entradas, que no llegan a sus 64 KiB.
                val llena = d.copy(entries = d.entries.mapIndexed { i, e -> if (i < 20) e.copy(title = "t" + "n".repeat(n / 20 + if (i < n % 20) 1 else 0)) else e })
                val queda = ajustar(null, llena, conLaApp = n == falta + 1)
                assertEquals("$conHistorial, $n de $falta", conHistorial || n <= falta, queda != null)
            }
        }
        assertEquals(mapOf(VAULT_TOO_BIG to 2, "cabe" to 4, "se recorta" to 2), veces.toMap())
    }

    /** Las restas de la papelera dan la vuelta en los extremos, igual en los dos lados. */
    @Test fun laPapeleraEnLosExtremos() {
        val nota = VaultEntry("e", EntryType.NOTE, "t", createdAt = 0, updatedAt = 0)
        val borradas = VaultData(entries = EXTREMOS.mapIndexed { i, t -> nota.copy(id = "e$i", deletedAt = t) } + nota)
        for (ahora in EXTREMOS) for (ultima in EXTREMOS) for (marca in EXTREMOS) for (saltada in listOf(false, true)) {
            vaciar(borradas.copy(lastUnlockAt = ultima, trashPurgeSkipped = saltada), ahora, marca, conLaApp = true)
        }
    }

    /**
     * Los casos de `PasswordMarkTest` que solo piden estas reglas, con sus valores: la fecha de la contraseña aguanta los cambios que
     * no la tocan, y no cuenta en los 64 KiB de la entrada.
     */
    @Test fun laFechaDeLaContrasenaNoSePierde() {
        val vieja = 1_700_000_000_000L
        var hora = vieja + 2 * 365 * DIA
        fun guardada(antes: VaultEntry, nueva: VaultEntry): VaultEntry {
            hora += 1_000
            val queda = conVersion(antes, nueva.copy(updatedAt = hora), hora, conLaApp = true)
            return ajustar(VaultData(entries = listOf(antes)), VaultData(entries = listOf(queda)), conLaApp = true)!!.entries.single()
        }
        val acceso = VaultEntry("e", EntryType.LOGIN, "Banco", password = "clave-antigua", createdAt = vieja, updatedAt = vieja, rotateMonths = 6)
        // editsThatKeepThePasswordKeepItsDate: favorita, una etiqueta, un adjunto que se pone y se quita.
        var e = acceso
        for (cambio in listOf<(VaultEntry) -> VaultEntry>(
            { it.copy(favorite = true) }, { it.copy(tags = listOf("banco")) },
            { it.copy(attachments = listOf(AttachmentRef("a", "hola.txt", 4, "00", "AA=="))) }, { it.copy(attachments = emptyList()) },
        )) {
            e = guardada(e, cambio(e))
            assertEquals(vieja, e.passwordChangedAt)
        }
        // clearingTheHistoryKeepsTheDateOfTheList, hasta que se borra el historial, que es de la 3.17.
        val deLaLista = acceso.copy(passwordHistory = listOf(PasswordChange("aún-más-antigua", vieja + 1_000)))
        assertEquals(vieja + 1_000, guardada(deLaLista, deLaLista.copy(notes = "nota nueva")).passwordChangedAt)
        // aSaveWithoutChangesAddsNoVersion.
        assertEquals(emptyList<EntryVersion>(), guardada(acceso, acceso).history)
        // anEntryWithoutPasswordStaysWithoutAMarkAndANewPasswordIsNow.
        val sin = acceso.copy(password = "", rotateMonths = null)
        assertEquals(null, guardada(sin, sin.copy(favorite = true)).passwordChangedAt)
        assertEquals(hora + 1_000, guardada(acceso, acceso.copy(password = "clave-nueva")).passwordChangedAt)
        // anEntryOf143JustUnderTheEntryCap…: a 10 bytes del tope, con una edición del mismo largo y al dejar de ser favorita.
        fun alTope(favorita: Boolean) = acceso.copy(favorite = favorita).let { a ->
            a.copy(notes = "x".repeat(1 + (VaultLimits.ENTRY_MAX_JSON_BYTES - 10 - jsonBytes(VaultEntry.serializer(), a.copy(notes = "x"))).toInt()))
        }
        val llena = alTope(favorita = false)
        assertEquals(VaultLimits.ENTRY_MAX_JSON_BYTES - 10L, jsonBytes(VaultEntry.serializer(), llena))
        val editada = guardada(llena, llena.copy(notes = llena.notes.dropLast(1) + "y"))
        assertEquals(vieja, editada.passwordChangedAt)
        assertTrue(jsonBytes(VaultEntry.serializer(), editada.copy(history = emptyList())) > VaultLimits.ENTRY_MAX_JSON_BYTES)
        val favorita = alTope(favorita = true)
        assertEquals(vieja, guardada(favorita, favorita.copy(favorite = false)).passwordChangedAt)
    }

    /** Un sustituto suelto es un punto de código en los topes de los textos, un byte en los tamaños y una letra distinta de las demás. */
    @Test fun losSustitutosSueltos() {
        val nota = VaultEntry("e", EntryType.NOTE, "\uDFFF", createdAt = 0, updatedAt = 0)
        fun cabe(d: VaultData, antes: VaultData? = null) = ajustar(antes, d, conLaApp = true) != null
        for ((n, bien) in listOf(100 to true, 101 to false)) {
            assertEquals(bien, cabe(VaultData(entries = listOf(nota.copy(fields = listOf(CustomField("f", "\uD800".repeat(n), FieldKind.TEXT, "")))))))
            assertEquals(bien, cabe(VaultData(name = "\uDC00".repeat(n))))
        }
        val sitio = VaultLimits.ENTRY_MAX_JSON_BYTES - jsonBytes(VaultEntry.serializer(), nota.copy(notes = "n")).toInt() + 1
        val justa = nota.copy(notes = "\uD800".repeat(sitio))
        assertTrue(cabe(VaultData(entries = listOf(justa))))
        val grande = VaultData(entries = listOf(justa.copy(notes = justa.notes + "\uD800")))
        assertFalse(cabe(grande))
        // Se escriben igual, pero no son la misma: la que ya pasaba del tope se conserva solo si no cambia.
        assertTrue(cabe(releida(grande), grande))
        assertFalse(cabe(grande.copy(entries = grande.entries.map { it.copy(title = "\uDFFE") }), grande))
        val acceso = nota.copy(type = EntryType.LOGIN, password = "\uD800")
        assertEquals(100L, conVersion(acceso, acceso.copy(password = "\uDBFF"), 100, conLaApp = true).passwordChangedAt)
        assertEquals(0L, conVersion(acceso, acceso.copy(favorite = true), 100, conLaApp = true).passwordChangedAt)
    }

    /** R87: una copia de antes de la 2.0 pasa a la versión 4 como en la 2.1.2, sin que ningún límite la rechace. */
    @Test fun pasarUnaCopiaALaVersion4() {
        val a = Azar(387)
        repeat(1_500) {
            val copia = sellada(lista(List(1 + a.r.nextInt(4)) { a.deAntes() }), 2 + a.r.nextInt(2))
            val entera = importar(copia, CLAVE, conLaApp = a.r.nextInt(10) == 0)
            val historial = entera.entries.sumOf { e -> e.history.sumOf { jsonBytes(EntryVersion.serializer(), it) + 1 } }.toInt()
            importar(copia, CLAVE, tope = maxOf(1, jsonBytes(entera).toInt() + 3 - a.r.nextInt(historial + 200)), conLaApp = a.r.nextInt(10) == 0)
        }
        val nunca = listOf("pasa de un acceso", "pasa de otro tipo", "ya traía historial", "no queda ninguna", "se recorta la entrada", "se recorta la bóveda", "ni sin historial cabe", "entra una que ajustar no deja")
            .filter { (veces[it] ?: 0) < 20 }
        assertTrue("casi nunca pasa $nunca: $veces", nunca.isEmpty())
    }

    /** Una contraseña antigua y una versión que ya traía otra entrada, con la misma fecha: con un byte de menos se va la de la que está antes. */
    @Test fun elEmpateEntreUnaConvertidaYUnaPropia() {
        val nota = VaultEntry("a", EntryType.NOTE, "t", createdAt = 0, updatedAt = 0)
        val dos = listOf(nota.copy(passwordHistory = listOf(PasswordChange("p", 5))), nota.copy(id = "b", history = listOf(EntryVersion(5, nota.copy(id = "b", title = "u")))))
        for (entradas in listOf(dos, dos.reversed())) {
            val copia = sellada(lista(entradas), 3)
            val entera = importar(copia, CLAVE, conLaApp = true)
            assertEquals(listOf(1, 1), entera.entries.map { it.history.size })
            assertEquals(listOf(0, 1), importar(copia, CLAVE, tope = jsonBytes(entera).toInt() - 1, conLaApp = true).entries.map { it.history.size })
        }
    }

    /** Lo mismo con los 24 MiB de verdad: notas de unos 3 KiB, con las 5 contraseñas antiguas de la 1.4.3 y, hechas a mano, con 20. */
    @Test fun pasarUnaCopiaDeVeinticuatroMegas() {
        val a = Azar(2487)
        val notas = a.texto(3_000)
        for (cuantas in listOf(5, 20)) {
            fun una(i: Int) = VaultEntry("e$i", EntryType.LOGIN, "t", password = "p", notes = notas, createdAt = 0, updatedAt = 0, passwordHistory = List(cuantas) { PasswordChange("p$it", T0 + (i * 7 + it) % 50) })
            val entradas = List((VaultLimits.VAULT_MAX_DATA_BYTES / (jsonBytes(VaultEntry.serializer(), una(9_999)) + 1)).toInt() - 100) { una(it) }
            val queda = importar(sellada(lista(entradas), 3), CLAVE, conLaApp = cuantas == 5)
            // Sobra menos de una versión y, por cada entrada que se queda sin ninguna, el `,"history":[]` que la 2.1.2 no cuenta al quitarla.
            val sobra = VaultLimits.VAULT_MAX_DATA_BYTES - jsonBytes(queda)
            assertTrue("$cuantas: $sobra", sobra in 0..10_000L + 13 * entradas.size)
        }
    }

    /** Los archivos de verdad de la 1.0.2, la 1.1 y la 1.4.3 (`FittedHistoryTest.theRealFilesGiveTheSameData`): no se recorta nada. */
    @Test fun losArchivosDeVerdad() {
        fun recurso(nombre: String) = javaClass.getResourceAsStream("/seguridad/$nombre")!!.use { it.readBytes() }
        fun importada(archivo: String, maestra: String): VaultData {
            val copia = VaultCrypto.decodeFile(archivo)
            val queda = importar(copia, VaultCrypto.unlock(copia, maestra.toCharArray()), conLaApp = true)
            for (e in queda.entries) assertEquals(e.passwordHistory, e.history.map { PasswordChange(it.entry.password, it.savedAt) })
            return queda
        }
        for (nombre in listOf("vault-1.1.json", "export-1.0.2.json")) assertEquals(listOf("Banco", "Correo"), importada(recurso(nombre).decodeToString(), "maestra-de-prueba").entries.map { it.title })
        val copia = BackupReader().read(recurso("backup-1.1.sgbak").inputStream(), tmp.newFolder())
        assertEquals("hola.txt", importada(copia.vaultJson, "maestra-de-prueba").entries.flatMap { it.attachments }.single().name)
        val foro = importada(recurso("vault-1.4.3.json").decodeToString(), "maestra-de-prueba-143").entries.single { it.id == "e1" }
        assertEquals(listOf("clave-vieja-2", "clave-vieja-1"), foro.history.map { it.entry.password })
        // PasswordMarkTest.aRealVaultOf143KeepsItsDate: deja de ser favorita, y la fecha de su contraseña es la que se le conocía.
        assertEquals(1_799_999_998_000L, conVersion(foro, foro.copy(favorite = false), 1_800_003_601_000L, conLaApp = true).passwordChangedAt)
    }

    private companion object {
        const val T0 = 1_800_000_000_000L
        const val DIA = 24 * 60 * 60_000L
        val EXTREMOS = listOf(Long.MIN_VALUE, Long.MIN_VALUE + 1, -2 * DIA, -1, 0, 1, T0, T0 + 1, T0 + 30 * DIA, Long.MAX_VALUE - 1, Long.MAX_VALUE)
        val CLAVE = ByteArray(32) { 9 }
        val CLAVES = listOf("", "una", "otra", "ñ\"\\")

        /** Los que se escapan o no ocupan un byte, y dos sustitutos sueltos: el tamaño no es el largo. */
        val RAROS = listOf('"'.code, '\\'.code, 1, 0x1F, '\n'.code, 0x2028, 'ñ'.code, '€'.code, 0x1F510, 0xD800, 0xDFFF)

        /** Una pareja es un solo carácter para `Regex`: aquí solo caen los sueltos. */
        val SUELTO = Regex("[\\uD800-\\uDFFF]")

        /** Los textos de la v2.1.2, cada uno en el sitio de su número en `Limite`, desde el 1. */
        val LIMITES = listOf(
            VAULT_TOO_BIG, ENTRY_TOO_BIG, TOO_MANY_FIELDS, FIELD_NAME_TOO_LONG, FIELD_VALUE_TOO_LONG, HISTORY_TOO_BIG, TOO_MANY_FOLDERS, FOLDERS_TOO_DEEP, FOLDER_CYCLE,
            TOO_MANY_VIEWS, TOO_MANY_TAG_COLORS, ORGANIZE_DAMAGED, VAULT_NAME_TOO_LONG,
        )
    }
}
