// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebaabort

import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.NucleoException
import app.seguridad.nucleo.NucleoNativo
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

// 3.0, part 1, task 1.6 (R6-4 of the director): ART's own use of the signals the core's guard takes (nucleo/src/cierre.rs).
// In compiled code a null access and a stack overflow are a SIGSEGV that ART turns into an exception, and its collector may
// use SIGBUS; if the guard went before ART's handlers, the process would end here instead. Only in the test variant.

/**
 * Part 2, Z2-1 and Z2-2 of its audit: the bridge itself on ART. A Java exception pending when the core throws its own (CheckJNI
 * closes the process if it is not cleared first), and the app's heap full when a result has to come out (`jni` called itself until
 * the stack ran out). A failure of either closes the process, so there is no line. The heap goes first: that search of `jni` only
 * failed the first time in a process. [paso] gets each step (`PASO_…`), so a run with no result says where it was.
 */
internal fun comprobarPuente(paso: (String) -> Unit): String {
    val clave = ByteArray(32)
    val nonce = ByteArray(12)
    val nada = ByteArray(0)
    fun sellar(datos: ByteArray) = NucleoNativo.aead(1, true, clave, nonce, nada, datos).size
    fun codigo(valor: Int): Codigo? = try {
        NucleoNativo.probarError(valor)
        null
    } catch (e: NucleoException) {
        e.codigo
    }
    val mal = mutableListOf<String>()
    val datos = ByteArray(1 shl 20)
    // Every class of both paths, those of each `catch` too, the text of the step and the call itself: all made before the heap is
    // full. ART makes the String of a constant the first time it is used, and then it would not fit.
    val dentro = StringBuilder(PASO_LLENO).toString()
    val sella: () -> Unit = { sellar(datos) }
    // Android's own threads, those of its finalizers, also need memory then: they fail, or take more than their limit, and their
    // error would close the app, which is not what is checked here. Only while the heap is full.
    val anterior = Thread.getDefaultUncaughtExceptionHandler()
    val deAndroid = Thread.currentThread().threadGroup?.parent
    val sinCerrar = Thread.UncaughtExceptionHandler { hilo, e ->
        if (e !is OutOfMemoryError && (deAndroid == null || hilo.threadGroup !== deAndroid)) anterior?.uncaughtException(hilo, e)
    }
    paso(PASO_ANTES)
    if (sellar(nada) != 16 || !faltaMemoria { NucleoNativo.probarError(2) } || !faltaMemoria { throw OutOfMemoryError() } || faltaMemoria { }) mal += "antes"
    if (Lleno().llenar(0)) mal += "el tope de tiempo"
    val lleno = Lleno()
    paso(PASO_LLENANDO)
    Thread.setDefaultUncaughtExceptionHandler(sinCerrar)
    if (lleno.llenar(TOPE_DE_LLENAR)) {
        paso(dentro)
        val bien = faltaMemoria(sella)
        // Before anything else: nothing works well with the heap full.
        lleno.soltar()
        paso(PASO_SUELTO)
        if (!bien) mal += "montón lleno"
    } else {
        lleno.soltar()
        mal += "no se llena a tiempo"
    }
    if (sellar(datos) != datos.size + 16) mal += "después del montón lleno"
    Thread.setDefaultUncaughtExceptionHandler(anterior)
    paso(PASO_EXCEPCIONES)
    if (codigo(5) != Codigo.SIN_MEMORIA) mal += "OutOfMemoryError pendiente"
    if (codigo(6) != Codigo.INTERNO) mal += "otra excepción pendiente"
    if (!azarBien(NucleoNativo::probarAzar)) mal += "azar"
    paso(PASO_FIN)
    return if (mal.isEmpty()) PUENTE_BIEN else PUENTE_MAL + mal.joinToString() + "."
}

/** Part 3, task 3.8: whether the core gets its random bytes from Android: two calls, different and neither of them zeros. */
internal fun azarBien(pide: (Int) -> ByteArray): Boolean {
    val dos = List(2) { pide(32) }
    return dos.all { b -> b.size == 32 && b.any { it != 0.toByte() } } && !dos[0].contentEquals(dos[1])
}

/** Whether [f] ends in the core's SIN_MEMORIA or in the error of ART. */
private fun faltaMemoria(f: () -> Unit): Boolean = try {
    f()
    false
} catch (e: NucleoException) {
    e.codigo == Codigo.SIN_MEMORIA
} catch (_: OutOfMemoryError) {
    true
}

/** Nanoseconds: 60 s, less than what fa0-10.sh waits, so the app itself says that it could not fill it. */
private const val TOPE_DE_LLENAR = 60_000_000_000L

private class Bloque(@JvmField val datos: ByteArray?, @JvmField val antes: Bloque?)

/**
 * The app's heap, full. In blocks of bytes, which ART's collector does not look into: with arrays of references it read the
 * 192 MB in each collection, about three for each size, and in the run #201 it had not finished in 90 s. Two sizes and the
 * blocks themselves, the smallest object there is (16 bytes).
 *
 * One refusal of the smallest is not a full heap (CI #211, Android 13): each refusal makes an error with its stack, the next
 * collection takes them back, and those crumbs, some 50 to 150 bytes, are enough for what `jni` asks for. Then the control of
 * fa0-10.sh may end well without showing what it controls: four times out of five in an emulator without KVM. So the errors are kept, and it is full when the
 * smallest does not fit [SEGUIDAS] times in a row.
 */
private class Lleno {
    @Volatile
    private var cadena: Bloque? = null
    private val errores = arrayOfNulls<Throwable>(256)

    /** Whether it was full before [tope] nanoseconds. */
    fun llenar(tope: Long): Boolean {
        val hasta = System.nanoTime() + tope
        var guardados = 0
        for (n in TAMANOS) {
            var seguidas = 0
            while (seguidas < if (n == 0) SEGUIDAS else 1) {
                try {
                    while (System.nanoTime() < hasta) {
                        cadena = Bloque(if (n > 0) ByteArray(n) else null, cadena)
                        seguidas = 0
                    }
                    return false
                } catch (e: OutOfMemoryError) {
                    // This size does not fit now.
                    seguidas++
                    if (guardados < errores.size) errores[guardados++] = e
                }
            }
        }
        return true
    }

    fun soltar() {
        cadena = null
        errores.fill(null)
    }
}

private const val SEGUIDAS = 5
private val TAMANOS = intArrayOf(1 shl 20, 1 shl 14, 0)

/** The three checks, [espaciosDistintos], [plataformaDistinta] and [sustitucionDistinta], each with its name for the line. A process that closes has failed too: there is no line then. */
internal fun comprobarArt(): String {
    val mal = listOf("nulo" to ::nuloDaExcepcion, "pila" to ::pilaDaExcepcion, "recolector" to ::recolectaConHilosLeyendo)
        .filterNot { (_, comprueba) -> comprueba() }.map { it.first } + listOfNotNull(espaciosDistintos()?.let { "espacios ($it)" }, plataformaDistinta()?.let { "plataforma ($it)" }, sustitucionDistinta()?.let { "UTF-8 que sustituye ($it)" })
    return if (mal.isEmpty()) ART_BIEN else ART_MAL + mal.joinToString() + "."
}

/** The core's fixed list of white space (`es_espacio`, `nucleo/src/formato/texto.rs`). TextoDiferencialTest.espaciosDeKotlin checks this copy. */
private val ESPACIOS_DEL_NUCLEO = listOf(
    0x09..0x0D, 0x1C..0x20, 0xA0..0xA0, 0x1680..0x1680, 0x180E..0x180E, 0x2000..0x200A, 0x2028..0x2029, 0x202F..0x202F, 0x205F..0x205F, 0x3000..0x3000,
)

/**
 * 3.0, part 2, task 2.4 (R16-1): the core has a fixed list of the characters that Kotlin's `Char.isWhitespace` takes out of an
 * `SG1:`, and here Android is the one that must agree with it, in its 65,536 answers. Null if it does; if not, which ones
 * differ (code points, nobody's data). [esEspacio] is only for the test.
 */
internal fun espaciosDistintos(esEspacio: (Char) -> Boolean = { it.isWhitespace() }): String? {
    fun lista(l: List<Int>) = l.take(20).joinToString(" ") { "U+" + it.toString(16).uppercase().padStart(4, '0') } + if (l.size > 20) " y ${l.size - 20} más" else ""
    val (deAndroid, delNucleo) = (0..0xFFFF).filter { c -> esEspacio(c.toChar()) != ESPACIOS_DEL_NUCLEO.any { c in it } }.partition { esEspacio(it.toChar()) }
    if (deAndroid.isEmpty() && delNucleo.isEmpty()) return null
    return "solo Android: ${lista(deAndroid).ifEmpty { "ninguno" }}; solo el núcleo: ${lista(delNucleo).ifEmpty { "ninguno" }}"
}

internal class Caja(@JvmField val valor: Int)

/** An array typed as never holding null, so Kotlin adds no check of its own: the field read is the null access. */
private fun leer(cajas: Array<Caja>, i: Int): Int = cajas[i].valor

internal fun nuloDaExcepcion(): Boolean {
    @Suppress("UNCHECKED_CAST")
    val cajas = arrayOfNulls<Caja>(1) as Array<Caja>
    repeat(1000) {
        try {
            leer(cajas, 0)
            return false
        } catch (_: NullPointerException) {
            // What ART must give, each time.
        }
    }
    return true
}

private fun sinFondo(n: Long): Long = 1 + sinFondo(n + 1) xor n

/** In a thread of its own, with a small stack, ten times. */
internal fun pilaDaExcepcion(): Boolean {
    repeat(10) {
        val visto = AtomicBoolean(false)
        val hilo = Thread(null, {
            try {
                sinFondo(0)
            } catch (_: StackOverflowError) {
                visto.set(true)
            }
        }, "sin-fondo", 256L * 1024)
        hilo.start()
        hilo.join()
        if (!visto.get()) return false
    }
    return true
}

/** Twenty collections while four threads read and replace the same objects. */
internal fun recolectaConHilosLeyendo(): Boolean {
    val cajas = Array(20_000) { Caja(it) }
    val fin = AtomicBoolean(false)
    val fallo = AtomicReference<Throwable?>(null)
    val hilos = List(4) { h ->
        Thread {
            try {
                var i = h
                while (!fin.get()) {
                    i = (i + 7) % cajas.size
                    check(cajas[i].valor == i)
                    cajas[i] = Caja(i)
                }
            } catch (e: Throwable) {
                fallo.set(e)
            }
        }.apply { start() }
    }
    repeat(20) {
        Runtime.getRuntime().gc()
        Thread.sleep(20)
    }
    fin.set(true)
    hilos.forEach { it.join() }
    return fallo.get() == null
}
