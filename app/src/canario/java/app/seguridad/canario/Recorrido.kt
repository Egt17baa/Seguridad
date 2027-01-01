// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.canario

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Debug
import android.os.Parcel
import android.os.SystemClock
import app.seguridad.SeguridadApp
import app.seguridad.android.CLIP_LABEL
import app.seguridad.android.copySensitive
import app.seguridad.crypto.TotpSecret
import app.seguridad.crypto.totpCode
import app.seguridad.nucleo.Nucleo
import app.seguridad.vault.CustomField
import app.seguridad.vault.EntryFilter
import app.seguridad.vault.EntryType
import app.seguridad.vault.FieldKind
import app.seguridad.vault.VaultData
import app.seguridad.vault.VaultEntry
import app.seguridad.vault.VaultState
import app.seguridad.vault.newIdentityEntry
import app.seguridad.vault.query
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.File
import java.lang.ref.Reference
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.experimental.xor

private const val LARGO = 24
private const val LARGO_2FA = 32
private const val LETRAS = "abcdefghijklmnopqrstuvwxyz"
private const val BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

/** Lo que se espera a que la pantalla se dibuje otra vez y a que lo que estaba en marcha termine. */
private const val CALMA_MS = 3_000L
private const val TOPE_PORTAPAPELES_S = 60L

/** Cuántas veces más se leen de Kotlin la clave del adjunto y la semilla en el control de contaminación (R66-3). */
private const val LECTURAS_DE_MAS = 8

/**
 * 3.0, parte 3, tarea 3.4 (diseño, §9.4): crea una bóveda con datos inventados por la misma capa que las pantallas, la usa y la
 * bloquea, y tras cada paso el núcleo busca esos datos en la memoria del proceso (`nucleo/src/canario.rs`).
 *
 * - Cada paso corre en un hilo que acaba con él, para que lo suyo no quede en una pila viva. Solo las llamadas a la bóveda van como
 *   en las pantallas, desde el principal ([enPrincipal]; las que ellas llevan a `Dispatchers.IO`, también): su pila no acaba nunca.
 * - De los datos solo se quedan aquí sus números: cada uno se inventa, se apunta tapado en el núcleo y se borra. La maestra, que
 *   una persona escribiría otra vez para abrir, y los textos testigo, que se pintan, se guardan tapados.
 * - Las líneas del resultado tienen números y nombres de aguja, nunca un dato. El volcado de Java y la copia de la bóveda se
 *   borran aquí mismo.
 */
internal class Recorrido(private val app: SeguridadApp, private val avisa: (String) -> Unit, private val pinta: (String) -> Unit) {
    private val store = app.container.vault
    private val azar = SecureRandom()
    private val salida = mutableListOf<String>()
    private val sinCubrir = mutableListOf<String>()
    private val maestraTapada = Tapado()
    private val testigoTapado = Tapado()
    private val testigoDeLaFichaTapado = Tapado()

    /** Los `id` de las entradas, que no son ningún secreto. */
    private val ids = List(ENTRADAS) { UUID.randomUUID().toString() }

    fun correr(): List<String> {
        salida += "Leer la memoria del proceso: " +
            if (nativo { NucleoCanario.preparar() } == 0) "se puede sin más." else "ha hecho falta PR_SET_DUMPABLE."
        val bloqueada = mutableListOf<String>()
        paso("crear la bóveda") { runBlocking { crear() } }
        paso("añadir las entradas, el adjunto y la identidad") { runBlocking { anadir() } }
        contaminacion()
        bloqueada += sobraBloqueada("tras añadir", paso("bloquear") { runBlocking { bloquear() } })
        // Lo siguiente reutiliza la memoria que deja abrir, y lo taparía: aquí no hay nada en medio, ni un barrido.
        bloqueada += sobraBloqueada("tras solo abrir", paso("abrir y bloquear sin más") { runBlocking { abrir(); bloquear() } })
        // Y se mira aquí también el montón de Java: el volcado del final puede perdérselo (R79 del director).
        val javaAlAbrir = volcado()
        salida += lineas("El volcado de Java, tras abrir y bloquear sin más", javaAlAbrir)
        paso("abrir") { runBlocking { abrir() } }
        paso("buscar") { runBlocking { buscar() } }
        paso("abrir la ficha") { runBlocking { ficha() } }
        val sinCopiar = paso("cerrar la ficha") { pinta("") }
        val copiado = paso("copiar") { runBlocking { copiar() } }
        val ultimo = paso("bloquear otra vez") { runBlocking { bloquear() } }
        bloqueada += sobraBloqueada("tras copiar", ultimo, sinCopiar)
        salida += "Del portapapeles, contadas aparte: tras copiar, ${delPortapapeles(copiado, sinCopiar)} copias; tras bloquear otra vez, ${delPortapapeles(ultimo, sinCopiar)}."
        salida += "Mostrado, en bloques que el núcleo ya soltó: ${enBloquesSoltados(ultimo)} copias."
        bloqueada += testigosSinRastro(ultimo)
        val java = volcado()
        salida += lineas("El volcado de Java, con la bóveda bloqueada", java)
        // Con la app ya usada, la biblioteca ha leído el tope hace rato.
        salida += sinReservas(topeDeLasReservas())
        controles(javaAlAbrir, java, bloqueada)
        return salida
    }

    /** Los veredictos. Primero los que hacen que los demás valgan: que estén todas las agujas, y que se vean las copias de control. */
    private fun controles(javaAlAbrir: Informe, java: Informe, bloqueada: List<String>) {
        val patrones = parejas(nativo { NucleoCanario.patrones() })
        val faltan = agujasQueFaltan(patrones).map { it.nombre }
        val sinVer = mutableListOf<String>()
        fun mira(sitio: Sitio, i: Informe) {
            sinCubrir += sinCubrir("control en ${sitio.nombre}", i)
            val otros = controlesQueFaltan(patrones, i, sitio)
            salida += "Control en ${sitio.nombre}: se ven ${patrones.size - otros.size} de ${patrones.size} patrones."
            if (otros.isNotEmpty()) sinVer += "en ${sitio.nombre} no se ve: " + otros.joinToString(", ") { (n, forma) -> "${AGUJAS.first { it.numero == n }.nombre} (forma $forma)" }
        }
        avisa("Los controles")
        enHilo { mira(Sitio.BLOQUE, leerInforme(nativo { NucleoCanario.controlar(NucleoCanario.EN_BLOQUE) })) }
        enHilo { mira(Sitio.PILA, leerInforme(nativo { NucleoCanario.controlar(NucleoCanario.EN_PILA) })) }
        enHilo {
            val desde = SystemClock.elapsedRealtime()
            val bytes = runBlocking { enPrincipal { nativo { NucleoCanario.controlar(NucleoCanario.EN_PILA) } } }
            salida += "Control en la pila del hilo principal: lo ha parado ${SystemClock.elapsedRealtime() - desde} ms."
            mira(Sitio.PILA_PRINCIPAL, leerInforme(bytes))
        }
        enHilo {
            val copias = patrones.indices.map { i -> nativo { NucleoCanario.copia(i) } }
            try {
                mira(Sitio.JAVA, leerInforme(nativo { NucleoCanario.barrer() }))
                mira(Sitio.VOLCADO, volcado())
            } finally {
                copias.forEach { it.fill(0) }
                Reference.reachabilityFence(copias)
            }
        }
        // Lo último que se mide, porque deja en la memoria nativa una copia más del testigo.
        lateinit var enParcel: Informe
        enHilo { enParcel = conUnParcel() }
        sinCubrir += sinCubrir("control en un Parcel", enParcel)
        salida += lineas("Control en un Parcel de ClipData", enParcel).filter { !it.startsWith(" ") || it.startsWith("  ${TESTIGO.nombre}:") }
        salida += veredicto("agujas", if (faltan.isEmpty()) emptyList() else listOf("faltan ${faltan.joinToString(", ")}"))
        salida += veredicto("controles", sinVer)
        salida += veredicto("portapapeles", controlDelParcel(enParcel))
        salida += veredicto("cobertura", sinCubrir)
        val borrados = leerBorrados(nativo { NucleoCanario.borrados() })
        salida += "La pila: la zona no cabía ${borrados.noCabe} veces. Borrada en ${borrados.hilos.entries.joinToString(", ") { (hilo, n) -> "$hilo, $n" }}."
        salida += veredicto("pila", sinBorrar(borrados))
        val volcados = listOf("tras solo abrir" to javaAlAbrir, "al final" to java)
        salida += veredicto("claves-java", sobraEnJava(volcados) { it in CLAVES_EN_JAVA })
        salida += veredicto("bloqueada", bloqueada)
        salida += veredicto("java", sobraEnJava(volcados))
        // Lo que no se juzga (tarea 3.4, mira 3), dicho aparte.
        salida += "En el volcado de Java, de lo demás: ${java.fugas("h") { it !in CLAVES_EN_JAVA && !esDelVeredictoJava(it) }} copias."
    }

    /** Un barrido con el testigo escrito en un `Parcel` como lo escribe el portapapeles, y vivo. No llega al portapapeles. */
    private fun conUnParcel(): Informe {
        val parcel = Parcel.obtain()
        try {
            ClipData.newPlainText(CLIP_LABEL, testigoTapado.texto()).writeToParcel(parcel, 0)
            return barre()
        } finally {
            parcel.recycle()
        }
    }

    private suspend fun crear() {
        enPrincipal { store.load() }
        check(store.state.value is VaultState.NoVault) { "ya hay una bóveda" }
        val maestra = letras(LETRAS, LARGO)
        try {
            apunta(MAESTRA, NucleoCanario.DE_TEXTO, maestra)
            maestraTapada.guarda(maestra)
            enPrincipal { store.create(maestra) }
        } finally {
            maestra.fill('\u0000')
        }
        abierta()
    }

    private suspend fun abrir() {
        val maestra = maestraTapada.claro()
        try {
            enPrincipal { store.unlock(maestra) }
        } finally {
            maestra.fill('\u0000')
        }
        abierta()
    }

    private suspend fun anadir() {
        for (n in ids.indices) entrada(n).let { e -> check(enPrincipal { store.upsert(e) }) { "no se guarda una entrada" } }
        val texto = letras(LETRAS, LARGO)
        val contenido = ByteArray(LARGO) { texto[it].code.toByte() }
        try {
            apunta(ADJUNTO, NucleoCanario.DE_TEXTO, texto)
            check(enPrincipal { withContext(Dispatchers.IO) { store.addAttachment(ids[0], ByteArrayInputStream(contenido), "adjunto.txt") } }) { "no se guarda el adjunto" }
        } finally {
            texto.fill('\u0000')
            contenido.fill(0)
        }
        check(enPrincipal { store.upsert(newIdentityEntry(System.currentTimeMillis())) }) { "no se guarda la identidad" }
        lasDeKotlin()
        for ((aguja, tapado) in listOf(TESTIGO to testigoTapado, TESTIGO_DE_LA_FICHA to testigoDeLaFichaTapado)) {
            val testigo = letras(LETRAS, LARGO)
            try {
                apunta(aguja, NucleoCanario.DE_TEXTO, testigo)
                tapado.guarda(testigo)
            } finally {
                testigo.fill('\u0000')
            }
        }
    }

    /** Una entrada con todos los campos. Los de la última llevan una «ñ»: en UTF-8 y en Latin-1 son distintos, y ART los guarda en UTF-16. */
    private fun entrada(n: Int): VaultEntry {
        val ahora = System.currentTimeMillis()
        fun texto(campo: Campo): String {
            val c = letras(LETRAS, LARGO)
            if (n == ENTRADAS - 1) c[LARGO / 2] = 'ñ'
            return apuntado(aguja(n, campo), NucleoCanario.DE_TEXTO, c)
        }
        val secreto = letras(BASE32, LARGO_2FA)
        apunta(aguja(n, Campo.BYTES_2FA), NucleoCanario.DE_BASE32, secreto)
        return VaultEntry(
            id = ids[n],
            type = EntryType.LOGIN,
            title = texto(Campo.TITULO),
            username = texto(Campo.USUARIO),
            password = texto(Campo.CONTRASENA),
            url = "https://${texto(Campo.WEB)}.example",
            notes = texto(Campo.NOTAS),
            totp = TotpSecret(apuntado(aguja(n, Campo.SECRETO_2FA), NucleoCanario.DE_TEXTO, secreto)),
            fields = listOf(CustomField("c$n", "Oculto", FieldKind.HIDDEN, texto(Campo.OCULTO))),
            createdAt = ahora,
            updatedAt = ahora,
        )
    }

    /** La clave del adjunto y la semilla, del objeto que la app ya tiene abierto (R66-3): a un array propio, que se borra. */
    private fun lasDeKotlin() {
        val entradas = abierta().entries
        fun apunta64(texto: String, enBytes: Aguja, en64: Aguja) {
            val c = texto.toCharArray()
            try {
                apunta(enBytes, NucleoCanario.DE_BASE64, c)
                apunta(en64, NucleoCanario.DE_TEXTO, c)
            } finally {
                c.fill('\u0000')
            }
        }
        apunta64(entradas.first { it.id == ids[0] }.attachments.single().key, CLAVE_DEL_ADJUNTO, CLAVE_DEL_ADJUNTO_64)
        apunta64(entradas.single { it.type == EntryType.IDENTITY }.identitySeed, SEMILLA, SEMILLA_64)
    }

    /** Si leerlas dejara copias, una fuga de esas agujas podría ser de la prueba y no de la app. */
    private fun contaminacion() {
        avisa("El control de contaminación")
        lateinit var antes: Informe
        lateinit var despues: Informe
        enHilo { antes = barre() }
        enHilo { repeat(LECTURAS_DE_MAS) { lasDeKotlin() } }
        enHilo { despues = barre() }
        for ((cuando, i) in listOf("antes" to antes, "después" to despues)) {
            salida += "Contaminación, $cuando: nativas ${i.fugas("n") { it in LEIDAS_DE_KOTLIN }}, " +
                "pilas ${i.fugas("p") { it in LEIDAS_DE_KOTLIN }}, Java ${i.fugas("j") { it in LEIDAS_DE_KOTLIN }}."
        }
        sinCubrir += sinCubrir("contaminación, antes", antes) + sinCubrir("contaminación, después", despues)
        salida += veredicto("contaminacion", contamina(antes, despues))
    }

    private suspend fun buscar() {
        val datos = abierta()
        val titulo = datos.entries.first { it.id == ids[0] }.title
        // En el hilo de la lista (VaultList.kt).
        val vistas = withContext(Dispatchers.Default) { datos.live.query(EntryFilter(text = titulo), datos, System.currentTimeMillis(), weak = { false }) }
        check(vistas.map { it.id } == listOf(ids[0])) { "la búsqueda no da la entrada" }
        pinta(vistas.joinToString("\n") { "${it.title}\n${testigoTapado.texto()}\n${it.username}" })
    }

    private suspend fun ficha() {
        val e = abierta().entries.first { it.id == ids[0] }
        val adjunto = checkNotNull(enPrincipal { store.openAttachment(e.id, e.attachments.single().id) }) { "no se abre el adjunto" }
        try {
            val codigo = checkNotNull(enPrincipal { totpCode(checkNotNull(e.totp), System.currentTimeMillis()) }) { "no hay código" }.first
            // Los testigos no van nunca al portapapeles, y van en medio, como dos campos más: Android reutiliza por párrafos los búferes en los que mide el texto, y en el
            // último se queda otra cosa que en los demás.
            pinta(listOf(e.title, e.username, testigoTapado.texto(), e.password, testigoDeLaFichaTapado.texto(), e.url, e.notes, e.fields.single().value, codigo, String(adjunto, Charsets.US_ASCII)).joinToString("\n"))
        } finally {
            adjunto.fill(0)
        }
    }

    private suspend fun copiar() {
        val e = abierta().entries.first { it.id == ids[0] }
        // Que ha llegado se sabe por el aviso y la etiqueta. El texto no se lee: leerlo dejaría copias de la prueba.
        val portapapeles = app.getSystemService(ClipboardManager::class.java)
        val llega = CountDownLatch(1)
        val aviso = ClipboardManager.OnPrimaryClipChangedListener { if (portapapeles.primaryClipDescription?.label.toString() == CLIP_LABEL) llega.countDown() }
        portapapeles.addPrimaryClipChangedListener(aviso)
        try {
            enPrincipal { copySensitive(app, e.password) }
            check(llega.await(TOPE_PORTAPAPELES_S, TimeUnit.SECONDS)) { "la contraseña no llega al portapapeles" }
        } finally {
            portapapeles.removePrimaryClipChangedListener(aviso)
        }
        val copia = File(app.filesDir, "canario.sgbak")
        try {
            check(enPrincipal { withContext(Dispatchers.IO) { copia.outputStream().use { store.exportBackup(it) } } } && copia.length() > 0) { "no se hace la copia" }
        } finally {
            copia.delete()
        }
    }

    private suspend fun bloquear() {
        enPrincipal {
            store.lock()
            store.awaitIdle()
        }
        check(store.state.value is VaultState.Locked) { "no se bloquea" }
        pinta("")
    }

    private fun abierta(): VaultData = checkNotNull(store.state.value as? VaultState.Unlocked) { "la bóveda no está abierta" }.data

    /** Hace [que] en su hilo, espera a que todo se calme, barre y lo apunta. */
    private fun paso(nombre: String, que: () -> Unit): Informe {
        avisa(nombre)
        nativo { NucleoCanario.paso() }
        enHilo(que)
        lateinit var informe: Informe
        enHilo { informe = barre() }
        salida += lineas("Tras $nombre", informe)
        sinCubrir += sinCubrir("tras $nombre", informe)
        return informe
    }

    private fun barre(): Informe {
        recoge()
        return leerInforme(nativo { NucleoCanario.barrer() })
    }

    /** El montón de Java en un archivo privado, el núcleo lo lee y se borra. Solo de números sale algo. */
    private fun volcado(): Informe {
        avisa("El volcado de Java")
        val archivo = File(app.filesDir, "canario.hprof")
        try {
            recoge()
            Debug.dumpHprofData(archivo.path)
            return leerInforme(nativo { NucleoCanario.barrerHprof(archivo.path.toByteArray()) })
        } finally {
            archivo.delete()
        }
    }

    private fun recoge() {
        Thread.sleep(CALMA_MS)
        repeat(2) {
            Runtime.getRuntime().gc()
            System.runFinalization()
        }
    }

    private fun letras(de: String, cuantas: Int) = CharArray(cuantas) { de[azar.nextInt(de.length)] }

    /** Apunta [c], lo da como texto para la entrada y lo borra. */
    private fun apuntado(aguja: Aguja, como: Int, c: CharArray): String = try {
        apunta(aguja, como, c)
        String(c)
    } finally {
        c.fill('\u0000')
    }

    private fun apunta(aguja: Aguja, como: Int, c: CharArray) = nativo { NucleoCanario.apuntar(aguja.numero, como, c) }

    /** Como llaman las pantallas a la bóveda, y donde hacen la identidad nueva y el código del 2FA. */
    private suspend fun <T> enPrincipal(que: suspend CoroutineScope.() -> T): T = withContext(Dispatchers.Main, que)

    /** Unas letras guardadas de forma que el buscador no las encuentre. */
    private inner class Tapado {
        private val tapado = ShortArray(LARGO)
        private val tapa = ShortArray(LARGO)

        fun guarda(claro: CharArray) {
            val bytes = ByteArray(LARGO).also(azar::nextBytes)
            for (i in claro.indices) {
                tapa[i] = (bytes[i].toInt() or 0x5A00).toShort()
                tapado[i] = claro[i].code.toShort() xor tapa[i]
            }
        }

        fun claro() = CharArray(LARGO) { (tapado[it] xor tapa[it]).toInt().toChar() }

        fun texto(): String = claro().let { c -> String(c).also { c.fill('\u0000') } }
    }

    private inline fun <T> nativo(f: () -> T): T = Nucleo.llamar(Nucleo.Contexto.OTRA, f)

    private fun enHilo(que: () -> Unit) {
        var fallo: Throwable? = null
        val hilo = Thread({ fallo = runCatching(que).exceptionOrNull() }, "canario")
        hilo.start()
        hilo.join()
        fallo?.let { throw it }
    }
}
