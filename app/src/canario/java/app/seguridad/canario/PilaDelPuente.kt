// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.canario

import app.seguridad.nucleo.Bloque
import app.seguridad.nucleo.NucleoBoveda
import app.seguridad.nucleo.NucleoFormatos
import app.seguridad.nucleo.NucleoNativo
import app.seguridad.nucleo.NucleoPk
import app.seguridad.nucleo.NucleoSesion
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.util.Base64

/** 3.0, parte 3, tarea 3.5, paso 2: las entradas de `nucleo/src/canario/medida_pila.rs`. `JNI_OnLoad` las registra, como [NucleoCanario]. */
internal object NucleoPila {
    /** Pinta la pila de este hilo por debajo de quien llama. Tiene que medir más de 1 MiB. */
    @JvmStatic
    external fun pintar()

    /** Los bytes que ha bajado lo que se ha llamado desde [pintar]: hasta el marco más hondo o, con [todo], hasta la palabra más honda. */
    @JvmStatic
    external fun leer(todo: Boolean): Int

    /** No hace nada. */
    @JvmStatic
    external fun vacia()

    /** Lee 16 bytes de [array]. */
    @JvmStatic
    external fun region(array: ByteArray)

    /** Escribe 16 bytes en [array]. */
    @JvmStatic
    external fun ponerRegion(array: ByteArray)

    /** Un array nuevo de 16 bytes. */
    @JvmStatic
    external fun nuevo(): ByteArray

    /** El control: baja 64 KiB. */
    @JvmStatic
    external fun fondo()

    /** El otro control: baja 64 KiB y solo escribe en el fondo. */
    @JvmStatic
    external fun disperso()

    /** Deja cuatro copias de un texto de control y sale por la entrada que borra la pila (tarea 3.12). */
    @JvmStatic
    external fun dejarYBorrar()

    /** Lo mismo por la que no la borra: el control. */
    @JvmStatic
    external fun dejarSinBorrar()

    /** Cuántas de esas copias hay en lo que pintó [pintar]. */
    @JvmStatic
    external fun quedan(): Int
}

/**
 * Cuánto baja la pila en las entradas del puente (R71), y si al salir se borra (R74). En un proceso con ART y nada más, que abre
 * `scripts/emulador/pila.sh` con este mismo APK, como `PuenteSolo` en pruebaAbort. Escribe una línea por entrada, con lo menos y lo
 * más que ha bajado en [VECES] veces y lo más que ha bajado sin filtro (`medida_pila.rs`; en la JVM eso no dice nada), y [ACABA].
 * `CryptoInventarioTest` exige aquí todas las entradas de *release*. Los datos son inventados y ninguno sale.
 */
internal object PilaDelPuente {
    @JvmStatic
    fun main(args: Array<String>) {
        System.load(args[0])
        val lineas = mutableListOf<String>()
        var fallo: Throwable? = null
        val hilo = Thread(null, { Medida { lineas += it }.todo() }, "pila", 4L shl 20)
        hilo.setUncaughtExceptionHandler { _, e -> fallo = e }
        hilo.start()
        hilo.join()
        lineas += fallo?.let { "FALLO ${it.javaClass.simpleName}" } ?: ACABA
        FileOutputStream(FileDescriptor.out).write(lineas.joinToString("\n", postfix = "\n").toByteArray())
    }
}

internal const val VECES = 5
internal const val ACABA = "FIN"

/** Las que se hacen antes sin medir: la primera vez se cargan clases y se buscan los métodos, en esta misma pila. */
private const val ANTES = 3
private const val POR_REGISTRO = 65_536
/** Lo que crece un registro al sellarlo: una etiqueta de 16 bytes, o las tres de la cascada. */
private const val ETIQUETAS = 48
private const val MONTON_KIB = 262_144L
private val NADA = ByteArray(0)

private fun seguidos(desde: Int, n: Int) = ByteArray(n) { (desde + it).toByte() }

private class Alguien(desde: Int) {
    val ed = ByteArray(32)
    val kem = ByteArray(1216)
    val id = NucleoPk.identidadNueva(seguidos(desde, 32), ed, kem)
}

/** Cada `mide`, en una línea y con una sola llamada al núcleo en su último bloque: así las cuenta `CryptoInventarioTest`. */
private class Medida(private val escribe: (String) -> Unit) {
    /** Lo de [prepara] y [despues] no cuenta. A [llama] le llega lo que da [prepara]: el número de la vez, si no se dice otra cosa. */
    private fun mide(nombre: String, prepara: (Int) -> Long = { it.toLong() }, despues: (Long, Any?) -> Unit = { _, _ -> }, llama: (Long) -> Any?) {
        val bajan = List(ANTES + VECES) { vez ->
            val con = prepara(vez)
            NucleoPila.pintar()
            val sale = llama(con)
            val baja = NucleoPila.leer(false)
            val sinFiltro = NucleoPila.leer(true)
            despues(con, sale)
            baja to sinFiltro
        }.drop(ANTES)
        escribe("$nombre: ${bajan.minOf { it.first }} a ${bajan.maxOf { it.first }}; sin filtro, ${bajan.maxOf { it.second }}")
    }

    private val clave = seguidos(0x80, 32)
    private val nonce = seguidos(0x40, 12)
    private val sal = seguidos(0x10, 16)
    private val dieciseis = ByteArray(16)
    private val frase = "maestra inventada".toCharArray()

    fun todo() {
        NucleoPila.pintar()
        NucleoPila.dejarSinBorrar()
        escribe("Copias sin borrar: ${NucleoPila.quedan()}")
        NucleoPila.pintar()
        NucleoPila.dejarYBorrar()
        escribe("Copias tras borrar: ${NucleoPila.quedan()}")
        mide("Control de 64 KiB") { NucleoPila.fondo() }
        mide("Control disperso") { NucleoPila.disperso() }
        mide("Entrada vacía") { NucleoPila.vacia() }
        mide("GetByteArrayRegion") { NucleoPila.region(dieciseis) }
        mide("SetByteArrayRegion") { NucleoPila.ponerRegion(dieciseis) }
        mide("NewByteArray") { NucleoPila.nuevo() }
        primitivas()
        boveda()
        textos()
        for (alg in 1..6) archivos("Archivo con el cifrado $alg", alg, 1)
        archivos("Archivo con contraseña", 1, 0)
        val yo = Alguien(0)
        val ana = Alguien(0xA0)
        firmas(yo)
        mensajes(yo, ana)
        contacto(yo, ana)
        sesion()
        NucleoPk.identidadSoltar(yo.id)
        NucleoPk.identidadSoltar(ana.id)
        escribe("No cabe: ${leerBorrados(NucleoCanario.borrados()).noCabe}")
    }

    private fun primitivas() {
        mide("Versión") { NucleoNativo.version() }
        // R74: no cuenta para la `ZONA` de `borrar_pila`. Solo usa vectores públicos y no borra.
        mide("Autoprueba, que no borra") { NucleoNativo.autoprueba() }
        val largo = ByteArray(100 shl 10)
        for (alg in 1..6) mide("Resumen $alg") { NucleoNativo.resumen(alg, largo) }
        mide("SHA-1 de una contraseña") { NucleoNativo.sha1HexContrasena(frase) }
        for (alg in 1..6) {
            val sellado = NucleoNativo.aead(alg, true, clave, nonce, NADA, dieciseis)
            mide("Cifrado $alg, cifrar") { NucleoNativo.aead(alg, true, clave, nonce, NADA, dieciseis) }
            mide("Cifrado $alg, abrir") { NucleoNativo.aead(alg, false, clave, nonce, NADA, sellado) }
        }
        mide("Argon2id") { NucleoNativo.argon2id(frase, 1, sal, 1024, 1, 1, MONTON_KIB, 32) }
        mide("Argon2id en crudo") { NucleoNativo.argon2idCrudo(clave, sal, NADA, NADA, 1024, 1, 1, 32) }
        mide("scrypt") { NucleoNativo.scrypt(clave, sal, 16, 8, 1, 32) }
        mide("PBKDF2 con SHA-256") { NucleoNativo.pbkdf2(2, clave, sal, 2, 64) }
        mide("PBKDF2 con SHA-512") { NucleoNativo.pbkdf2(3, clave, sal, 2, 64) }
    }

    private fun boveda() {
        val formato = "seguridad-vault".toByteArray()
        val salTexto = "c2FsIGludmVudGFkYS4uLg==".toByteArray()
        val campos = longArrayOf(4, 1024, 1, 1, 3, 1_790_000_000_000)
        val datos = "{\"entries\":[]}".toByteArray()
        val envuelta = NucleoBoveda.bovedaEnvolverClave(frase, 1, sal, MONTON_KIB, campos, formato, salTexto, clave, nonce)
        val sellados = NucleoBoveda.bovedaSellarDatos(clave, campos, formato, salTexto, datos, nonce)
        val version = IntArray(1)
        mide("Bóveda, envolver su clave") { NucleoBoveda.bovedaEnvolverClave(frase, 1, sal, MONTON_KIB, campos, formato, salTexto, clave, nonce) }
        mide("Bóveda, abrir su clave") { NucleoBoveda.bovedaAbrirClave(frase, sal, MONTON_KIB, campos, formato, salTexto, envuelta) }
        mide("Bóveda, sellar sus datos") { NucleoBoveda.bovedaSellarDatos(clave, campos, formato, salTexto, datos, nonce) }
        mide("Bóveda, abrir sus datos") { NucleoBoveda.bovedaAbrirDatos(clave, campos, formato, salTexto, sellados, version) }
    }

    private fun textos() {
        val claro = "Un texto inventado".toByteArray()
        fun letras(token: ByteArray) = CharArray(token.size) { token[it].toInt().toChar() }
        for (alg in 1..6) {
            val token = letras(NucleoFormatos.textoCifrar(claro, 1, null, clave, alg, 0, 0, 0, MONTON_KIB, sal, nonce))
            mide("Texto con el cifrado $alg, cifrar") { NucleoFormatos.textoCifrar(claro, 1, null, clave, alg, 0, 0, 0, MONTON_KIB, sal, nonce) }
            mide("Texto con el cifrado $alg, abrir") { NucleoFormatos.textoAbrir(token, 1, null, clave, MONTON_KIB) }
        }
        val token = letras(NucleoFormatos.textoCifrar(claro, 0, frase, null, 1, 1024, 1, 1, MONTON_KIB, sal, nonce))
        mide("Texto con contraseña, cifrar") { NucleoFormatos.textoCifrar(claro, 0, frase, null, 1, 1024, 1, 1, MONTON_KIB, sal, nonce) }
        mide("Texto con contraseña, abrir") { NucleoFormatos.textoAbrir(token, 0, frase, null, MONTON_KIB) }
    }

    /** Un `.sgenc` con archivo de clave ([tipo] 1) o con contraseña (0). */
    private fun archivos(que: String, alg: Int, tipo: Int) {
        // La cabecera de un `.sgenc` de la 1.3.0; su quinto byte es el cifrado, y el sexto, el secreto.
        val cabecera = Base64.getDecoder().decode(if (tipo == 1) "U0cBAgMDAAAAAAAAoKGio6SlpqeoqaqrrK2ur7CxsrO0tbYA" else "U0cBAgIBAAAEAAEBcHFyc3R1dnd4eXp7fH1+f4CBgoOEhYYA").copyOf(35).also { it[4] = alg.toByte() }
        val contrasena = frase.takeIf { tipo == 0 }
        val deArchivo = clave.takeIf { tipo == 1 }
        fun nuevo() = NucleoFormatos.flujoNuevoCifrar(cabecera, tipo, contrasena, deArchivo, MONTON_KIB)
        fun abrir() = NucleoFormatos.flujoNuevoAbrir(cabecera, tipo, contrasena, deArchivo, MONTON_KIB)
        val doc = "doc.pdf".toByteArray()
        val suelta = { id: Long, _: Any? -> NucleoFormatos.flujoSoltar(id) }
        mide("$que, nuevo", despues = { _, id -> NucleoFormatos.flujoSoltar(id as Long) }) { NucleoFormatos.flujoNuevoCifrar(cabecera, tipo, contrasena, deArchivo, MONTON_KIB) }
        mide("$que, empezar a abrir", despues = { _, id -> NucleoFormatos.flujoSoltar(id as Long) }) { NucleoFormatos.flujoNuevoAbrir(cabecera, tipo, contrasena, deArchivo, MONTON_KIB) }
        val cifra = nuevo()
        val sellado = NucleoFormatos.flujoNombre(cifra, doc)
        mide("$que, cifrar el nombre", { nuevo() }, suelta) { NucleoFormatos.flujoNombre(it, doc) }
        mide("$que, abrir el nombre", { abrir() }, suelta) { NucleoFormatos.flujoNombre(it, sellado) }
        val abre = abrir()
        NucleoFormatos.flujoNombre(abre, sellado)
        lotes(que, cifra, abre)
        mide("$que, soltar", { nuevo() }) { NucleoFormatos.flujoSoltar(it) }
        NucleoFormatos.flujoSoltar(cifra)
        NucleoFormatos.flujoSoltar(abre)
    }

    /** Un registro entero en cada llamada: al cifrar con [cifra] y al abrirlos después con [abre]. */
    private fun lotes(que: String, cifra: Long, abre: Long) {
        val claro = ByteArray(POR_REGISTRO) { (it * 7).toByte() }
        val sellados = List(ANTES + VECES) { ByteArray(POR_REGISTRO + ETIQUETAS) }
        val largos = IntArray(sellados.size)
        val sale = ByteArray(POR_REGISTRO)
        mide("$que, cifrar un lote", despues = { vez, n -> largos[vez.toInt()] = n as Int }) { NucleoFormatos.flujoLote(cifra, claro, claro.size, false, sellados[it.toInt()]) }
        mide("$que, abrir un lote") { NucleoFormatos.flujoLote(abre, sellados[it.toInt()], largos[it.toInt()], false, sale) }
        check(sale.contentEquals(claro))
    }

    private fun firmas(yo: Alguien) {
        mide("Identidad nueva", despues = { _, id -> NucleoPk.identidadSoltar(id as Long) }) { NucleoPk.identidadNueva(clave, ByteArray(32), ByteArray(1216)) }
        mide("Identidad, soltar", { NucleoPk.identidadNueva(clave, ByteArray(32), ByteArray(1216)) }) { NucleoPk.identidadSoltar(it) }
        val etiqueta = "seguridad-card-v1\u0000".toByteArray()
        val firma = NucleoPk.identidadFirmar(yo.id, etiqueta, dieciseis)
        mide("Identidad, firmar") { NucleoPk.identidadFirmar(yo.id, etiqueta, dieciseis) }
        mide("Comprobar una firma") { NucleoPk.firmaVerificar(yo.ed, etiqueta, dieciseis, firma) }
        val nombre = "Ana".toByteArray()
        val tarjeta = NucleoPk.tarjetaEscribir(yo.id, nombre)
        val ed = ByteArray(32)
        val kem = ByteArray(1216)
        mide("Tarjeta, escribir") { NucleoPk.tarjetaEscribir(yo.id, nombre) }
        mide("Tarjeta, leer") { NucleoPk.tarjetaLeer(tarjeta, ed, kem) }
        mide("Tarjeta, su nombre") { NucleoPk.tarjetaNombre(nombre) }
        mide("Huella") { NucleoPk.huella(yo.ed, yo.kem) }
        val texto = "Un texto inventado".toCharArray()
        val firmado = NucleoPk.textoFirmar(yo.id, texto).decodeToString().toCharArray()
        mide("Texto, firmar") { NucleoPk.textoFirmar(yo.id, texto) }
        mide("Texto, comprobar su firma") { NucleoPk.textoVerificar(firmado, ed) }

        val datos = ByteArray(POR_REGISTRO)
        val suelta = { id: Long, _: Any? -> NucleoPk.firmaArchivoSoltar(id) }
        fun conDatos(id: Long) = id.also { NucleoPk.firmaArchivoDatos(it, datos, datos.size) }
        val nueva = conDatos(NucleoPk.firmaArchivoNueva())
        val sgsig = NucleoPk.firmaArchivoFirmar(nueva, yo.id)
        NucleoPk.firmaArchivoSoltar(nueva)
        mide("Archivo firmado, nuevo", despues = { _, id -> NucleoPk.firmaArchivoSoltar(id as Long) }) { NucleoPk.firmaArchivoNueva() }
        mide("Archivo firmado, empezar a comprobar", despues = { _, id -> NucleoPk.firmaArchivoSoltar(id as Long) }) { NucleoPk.firmaArchivoNuevaVerificar(sgsig) }
        mide("Archivo firmado, sus datos", { NucleoPk.firmaArchivoNueva() }, suelta) { NucleoPk.firmaArchivoDatos(it, datos, datos.size) }
        mide("Archivo firmado, firmar", { conDatos(NucleoPk.firmaArchivoNueva()) }, suelta) { NucleoPk.firmaArchivoFirmar(it, yo.id) }
        mide("Archivo firmado, comprobar", { conDatos(NucleoPk.firmaArchivoNuevaVerificar(sgsig)) }, suelta) { NucleoPk.firmaArchivoVerificar(it) }
        mide("Archivo firmado, soltar", { conDatos(NucleoPk.firmaArchivoNueva()) }) { NucleoPk.firmaArchivoSoltar(it) }
    }

    private fun mensajes(yo: Alguien, ana: Alguien) {
        val texto = "Un texto inventado".toCharArray()
        val ikm = seguidos(0x40, 64)
        val firmante = ByteArray(33)
        val mensaje = Base64.getUrlDecoder().decode(NucleoPk.mensajeCifrar(true, yo.id, texto, ana.ed, ana.kem, ikm).decodeToString().removePrefix("SGM1:"))
        mide("Mensaje, cifrar") { NucleoPk.mensajeCifrar(true, yo.id, texto, ana.ed, ana.kem, ikm) }
        mide("Mensaje, abrir") { NucleoPk.mensajeAbrir(ana.id, mensaje, firmante) }
    }

    private fun contacto(yo: Alguien, ana: Alguien) {
        val que = "Archivo para un contacto"
        val ikm = seguidos(0x40, 64)
        val prefijo = seguidos(0x20, 7)
        val cabeza = ByteArray(1132)
        val doc = "doc.pdf".toByteArray()
        val suelta = { id: Long, _: Any? -> NucleoPk.contactoSoltar(id) }
        fun nuevo() = NucleoPk.contactoNuevoCifrar(ana.ed, ana.kem, yo.ed, ikm, prefijo, cabeza)
        fun abrir() = NucleoPk.contactoNuevoAbrir(ana.id, cabeza)
        mide("$que, nuevo", despues = { _, id -> NucleoPk.contactoSoltar(id as Long) }) { NucleoPk.contactoNuevoCifrar(ana.ed, ana.kem, yo.ed, ikm, prefijo, cabeza) }
        mide("$que, empezar a abrir", despues = { _, id -> NucleoPk.contactoSoltar(id as Long) }) { NucleoPk.contactoNuevoAbrir(ana.id, cabeza) }
        val cifra = nuevo()
        val sellado = NucleoPk.contactoNombre(cifra, doc)
        mide("$que, cifrar el nombre", { nuevo() }, suelta) { NucleoPk.contactoNombre(it, doc) }
        mide("$que, abrir el nombre", { abrir() }, suelta) { NucleoPk.contactoNombre(it, sellado) }
        val abre = abrir()
        check(NucleoPk.contactoNombre(abre, sellado).decodeToString().endsWith("doc.pdf"))
        lotes(que, cifra, abre)

        // Con un solo lote, el último, y después el registro que lo cierra.
        val lote = ByteArray(dieciseis.size + ETIQUETAS)
        fun alFinal(id: Long, nombre: ByteArray, datos: ByteArray, n: Int, sale: ByteArray) = id.also {
            NucleoPk.contactoNombre(it, nombre)
            NucleoFormatos.flujoLote(it, datos, n, true, sale)
        }
        val otro = alFinal(nuevo(), doc, dieciseis, dieciseis.size, lote)
        val final = NucleoPk.contactoCerrar(otro, yo.id, NADA)
        val claro = ByteArray(lote.size)
        val aparte = ByteArray(lote.size)
        mide("$que, cerrarlo", { alFinal(nuevo(), doc, dieciseis, dieciseis.size, aparte) }, suelta) { NucleoPk.contactoCerrar(it, yo.id, NADA) }
        mide("$que, comprobar el final", { alFinal(abrir(), sellado, lote, dieciseis.size + 16, claro) }, suelta) { NucleoPk.contactoCerrar(it, 0, final) }
        mide("$que, soltar", { nuevo() }) { NucleoPk.contactoSoltar(it) }
        for (id in listOf(cifra, abre, otro)) NucleoPk.contactoSoltar(id)
    }
    /** La bóveda abierta (tarea 3.12), con dos entradas y un adjunto. Cada vez que algo la cambia o la acaba, es otra. */
    private fun sesion() {
        val coste = intArrayOf(1024, 1, 1)
        val datos = DATOS.toByteArray()
        val nombre = Bloque.escribir(Bloque.Parte.texto("casa"))
        val entrada = Bloque.escribir(Bloque.Parte.texto("a"))
        val otra = "otra maestra".toCharArray()
        val sucesos = LongArray(6)
        val resultado = LongArray(2)
        val revision = LongArray(1)
        val suelta = { id: Long, _: Any? -> NucleoSesion.sesionSoltar(id) }
        fun reservada() = NucleoSesion.sesionReservar()
        fun creada() = reservada().also { check(NucleoSesion.sesionNuevaCreada(it, frase, MONTON_KIB, coste, 1, nombre) == 1L) }
        fun entregada() = creada().also { NucleoSesion.sesionBorrador(it, 1) }
        val primera = entregada()
        NucleoSesion.sesionConfirmar(primera, 1)
        val archivo = checkNotNull(NucleoSesion.reemplazarDatosTemporal(primera, 0, datos, 9, resultado))
        NucleoSesion.sesionSoltar(primera)
        fun abierta() = reservada().also { NucleoSesion.sesionDescartar(it, NucleoSesion.sesionNuevaMaestra(it, archivo, frase, MONTON_KIB, coste, 9, 9, sucesos)) }
        val id = abierta()
        val clave = NucleoSesion.sesionCopiaClave(id)
        mide("Sesión, cabecera de un archivo") { NucleoSesion.archivoCabecera(archivo) }
        mide("Sesión, reservar", despues = { _, n -> NucleoSesion.sesionSoltar(n as Long) }) { NucleoSesion.sesionReservar() }
        mide("Sesión, crear", { reservada() }, suelta) { NucleoSesion.sesionNuevaCreada(it, frase, MONTON_KIB, coste, 1, nombre) }
        mide("Sesión, abrir con la maestra", { reservada() }, suelta) { NucleoSesion.sesionNuevaMaestra(it, archivo, frase, MONTON_KIB, coste, 9, 9, sucesos) }
        mide("Sesión, abrir con la clave", { reservada() }, suelta) { NucleoSesion.sesionNuevaClave(it, archivo, clave, 9, 9, sucesos) }
        mide("Sesión, importar", { reservada() }, suelta) { NucleoSesion.sesionNuevaImportada(it, archivo, frase, MONTON_KIB, coste, 9, true, true, sucesos) }
        mide("Sesión, dar el borrador", { creada() }, suelta) { NucleoSesion.sesionBorrador(it, 1) }
        mide("Sesión, confirmar", { entregada() }, suelta) { NucleoSesion.sesionConfirmar(it, 1) }
        mide("Sesión, descartar", { entregada() }, suelta) { NucleoSesion.sesionDescartar(it, 1) }
        mide("Sesión, bloquear", { abierta() }, suelta) { NucleoSesion.sesionBloquear(it, false) }
        mide("Sesión, soltar", { abierta() }) { NucleoSesion.sesionSoltar(it) }
        mide("Sesión, su estado") { NucleoSesion.sesionEstado(id) }
        mide("Sesión, sus textos") { NucleoSesion.sesionTextos(id) }
        mide("Sesión, copiar la clave") { NucleoSesion.sesionCopiaClave(id) }
        mide("Sesión, comprobar la maestra") { NucleoSesion.sesionComprobarMaestra(id, frase, MONTON_KIB) }
        mide("Sesión, nombre con la maestra") { NucleoSesion.sesionNombreConMaestra(archivo, frase, MONTON_KIB) }
        mide("Sesión, cambiar la maestra", { abierta() }, suelta) { NucleoSesion.sesionCambiarMaestra(it, otra, MONTON_KIB, coste, 9, resultado) }
        mide("Sesión, es lo guardado") { NucleoSesion.sesionEsLoGuardado(id, archivo) }
        mide("Sesión, sellar") { NucleoSesion.sesionSellar(id) }
        mide("Sesión, sus adjuntos") { NucleoSesion.sesionAdjuntos(id) }
        mide("Sesión, cambiar", { abierta() }, suelta) { NucleoSesion.sesionCambiar(it, 11, entrada, 50, resultado) }
        mide("Sesión, la lista temporal") { NucleoSesion.entradasParaKotlinTemporal(id, revision) }
        mide("Sesión, reemplazar los datos", { abierta() }, suelta) { NucleoSesion.reemplazarDatosTemporal(it, revision[0], OTROS.toByteArray(), 9, resultado) }
        NucleoSesion.sesionSoltar(id)
    }

    private companion object {
        const val DATOS = """{"entries":[{"id":"a","type":"LOGIN","title":"uno","password":"inventada","createdAt":1,"updatedAt":1,"attachments":[{"id":"0123456789abcdef0123456789abcdef","name":"foto","size":3,"sha256":"abababababababababababababababababababababababababababababababab","key":"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="}]},{"id":"b","type":"NOTE","title":"dos","notes":"nota","createdAt":1,"updatedAt":1}],"vaultTag":"0123456789abcdef0123456789abcdef","name":"casa"}"""
        val OTROS = DATOS.replace("uno", "otro")
    }
}
