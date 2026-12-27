// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.canario

import app.seguridad.nucleo.NucleoBoveda
import app.seguridad.nucleo.NucleoFormatos
import app.seguridad.nucleo.NucleoNativo
import app.seguridad.nucleo.NucleoPk
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.util.Base64

/** 3.0, parte 3, tarea 3.5, paso 2: las entradas de `nucleo/src/canario/medida_pila.rs`. `JNI_OnLoad` las registra, como [NucleoCanario]. */
internal object NucleoPila {
    /** Pinta la pila de este hilo por debajo de quien llama. Tiene que medir más de 1 MiB. */
    @JvmStatic
    external fun pintar()

    /** Los bytes que ha bajado lo que se ha llamado desde [pintar]; 4096 si no llega a eso. */
    @JvmStatic
    external fun leer(): Int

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
}

/**
 * Cuánto baja la pila en las entradas del puente (R71: solo medir). En un proceso con ART y nada más, que abre
 * `scripts/emulador/pila.sh` con este mismo APK, como `PuenteSolo` en pruebaAbort. Escribe una línea por entrada, con lo menos y lo
 * más que ha bajado en [VECES] veces, y [ACABA]. Los datos son inventados y ninguno sale.
 */
internal object PilaDelPuente {
    @JvmStatic
    fun main(args: Array<String>) {
        System.load(args[0])
        val lineas = mutableListOf<String>()
        var fallo: Throwable? = null
        val hilo = Thread(null, { medirTodo { nombre, menos, mas -> lineas += "$nombre: $menos a $mas" } }, "pila", 4L shl 20)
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

private fun medirTodo(da: (String, Int, Int) -> Unit) {
    fun mide(nombre: String, despues: (Any?) -> Unit = {}, llama: (Int) -> Any?) {
        val bajan = List(ANTES + VECES) { vez ->
            NucleoPila.pintar()
            val sale = llama(vez)
            val baja = NucleoPila.leer()
            despues(sale)
            baja
        }.drop(ANTES)
        da(nombre, bajan.min(), bajan.max())
    }
    val dieciseis = ByteArray(16)
    mide("Control de 64 KiB") { NucleoPila.fondo() }
    mide("Entrada vacía") { NucleoPila.vacia() }
    mide("GetByteArrayRegion") { NucleoPila.region(dieciseis) }
    mide("SetByteArrayRegion") { NucleoPila.ponerRegion(dieciseis) }
    mide("NewByteArray") { NucleoPila.nuevo() }

    // R74: no cuenta para la `ZONA` de `borrar_pila`. Solo usa vectores públicos y no borra.
    mide("Autoprueba, que no borra") { NucleoNativo.autoprueba() }
    mide("Resumen de 100 KiB") { NucleoNativo.resumen(2, ByteArray(100 shl 10)) }
    val clave = seguidos(0x80, 32)
    for (alg in 1..6) mide("Cifrado $alg") { NucleoNativo.aead(alg, true, clave, seguidos(0x40, 12), NADA, dieciseis) }

    val formato = "seguridad-vault".toByteArray()
    val sal = "c2FsIGludmVudGFkYS4uLg==".toByteArray()
    val campos = longArrayOf(4, 1024, 1, 1, 3, 1_790_000_000_000)
    val maestra = "maestra inventada".toCharArray()
    val dek = seguidos(0x60, 32)
    val nonce = seguidos(0x20, 12)
    fun envolver() = NucleoBoveda.bovedaEnvolverClave(maestra, 1, seguidos(0x10, 16), MONTON_KIB, campos, formato, sal, dek, nonce)
    val envuelta = envolver()
    mide("Bóveda, envolver su clave") { envolver() }
    mide("Bóveda, abrir su clave") { NucleoBoveda.bovedaAbrirClave(maestra, seguidos(0x10, 16), MONTON_KIB, campos, formato, sal, envuelta) }

    val yo = Alguien(0)
    val ana = Alguien(0xA0)
    mide("Identidad nueva", { NucleoPk.identidadSoltar(it as Long) }) { NucleoPk.identidadNueva(seguidos(0, 32), ByteArray(32), ByteArray(1216)) }
    val texto = "Un texto inventado".toCharArray()
    fun cifrar() = NucleoPk.mensajeCifrar(true, yo.id, texto, ana.ed, ana.kem, seguidos(0x40, 64))
    val mensaje = Base64.getUrlDecoder().decode(cifrar().decodeToString().removePrefix("SGM1:"))
    val firmante = ByteArray(33)
    mide("Mensaje, cifrar") { cifrar() }
    mide("Mensaje, abrir") { NucleoPk.mensajeAbrir(ana.id, mensaje, firmante) }

    val cabeza = ByteArray(1132)
    fun nuevo() = NucleoPk.contactoNuevoCifrar(ana.ed, ana.kem, yo.ed, seguidos(0x40, 64), seguidos(0x20, 7), cabeza)
    mide("Archivo para un contacto, nuevo", { NucleoPk.contactoSoltar(it as Long) }) { nuevo() }
    mide("Archivo para un contacto, empezar a abrir", { NucleoPk.contactoSoltar(it as Long) }) { NucleoPk.contactoNuevoAbrir(ana.id, cabeza) }
    lotes("Archivo para un contacto", nuevo(), { NucleoPk.contactoNuevoAbrir(ana.id, cabeza) }, NucleoPk::contactoNombre, ::mide)

    // La cabecera de un `.sgenc` de la 1.3.0, con archivo de clave; su quinto byte es el cifrado.
    for (alg in 1..6) {
        val cabecera = Base64.getDecoder().decode("U0cBAgMDAAAAAAAAoKGio6SlpqeoqaqrrK2ur7CxsrO0tbYA").copyOf(35).also { it[4] = alg.toByte() }
        lotes(
            "Archivo con el cifrado $alg", NucleoFormatos.flujoNuevoCifrar(cabecera, 1, null, clave, MONTON_KIB),
            { NucleoFormatos.flujoNuevoAbrir(cabecera, 1, null, clave, MONTON_KIB) }, NucleoFormatos::flujoNombre, ::mide,
        )
    }
    NucleoPk.identidadSoltar(yo.id)
    NucleoPk.identidadSoltar(ana.id)
}

/** Un registro entero en cada llamada: al cifrar con [cifra] y al abrirlos después. */
private fun lotes(que: String, cifra: Long, abrir: () -> Long, nombre: (Long, ByteArray) -> ByteArray, mide: (String, (Any?) -> Unit, (Int) -> Any?) -> Unit) {
    val claro = ByteArray(POR_REGISTRO) { (it * 7).toByte() }
    val sellados = List(ANTES + VECES) { ByteArray(POR_REGISTRO + ETIQUETAS) }
    val largos = IntArray(sellados.size)
    val sellado = nombre(cifra, "doc.pdf".toByteArray())
    mide("$que, cifrar un lote", {}) { largos[it] = NucleoFormatos.flujoLote(cifra, claro, claro.size, false, sellados[it]) }
    val abre = abrir()
    check(nombre(abre, sellado).decodeToString().endsWith("doc.pdf"))
    val sale = ByteArray(POR_REGISTRO)
    mide("$que, abrir un lote", {}) { check(NucleoFormatos.flujoLote(abre, sellados[it], largos[it], false, sale) == sale.size) }
    check(sale.contentEquals(claro))
    NucleoFormatos.flujoSoltar(cifra)
    NucleoFormatos.flujoSoltar(abre)
}
