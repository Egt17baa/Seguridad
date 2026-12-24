// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebaabort

import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

// 3.0, part 1, task 1.6 (the FA0-10 gate): only in the test variant pruebaAbort, which is never published. What its
// screen looks for in the crash report of its own process (ApplicationExitInfo, REASON_CRASH_NATIVE: Android's
// tombstone, in the protobuf format of tombstone.proto), and the mark the core's guard leaves instead. The data are invented (O-8): the same patterns that
// NucleoNativo.probarAbort() writes before it aborts (nucleo/src/prueba_abort.rs).

/** The length of each pattern, in bytes. */
internal const val LARGO = 16

/** Where each pattern goes: the stack of the frame that aborts, the heap, and the value of a register. */
internal const val PILA = 1
internal const val MONTON = 2
internal const val REGISTRO = 3

/**
 * The largest report this screen reads, counted after inflating it if it comes compressed (review m-3). A tombstone is
 * usually well under 1 MiB (256-byte windows around the registers, the threads' stacks and the last 500 log lines), so
 * 8 MiB leaves room; and a ByteArrayOutputStream can peak near three times what it holds (doubling plus toByteArray),
 * which at 8 MiB is about 24 MiB, inside the heap of any phone with Android 12, where 64 MiB could have reached ~192 MiB
 * and an OutOfMemoryError. The screen also catches any error of the reading as a last defence (m-1).
 */
internal const val TOPE_DEL_INFORME = 8 * 1024 * 1024

/** The invented pattern of [sitio]: `((i·59 + 17 + sitio·31) mod 256) xor 0xA5`, as in the core. */
internal fun patron(sitio: Int): ByteArray = ByteArray(LARGO) { i -> (((i * 59 + 17 + sitio * 31) and 0xFF) xor 0xA5).toByte() }

/** The value the core puts in a register: the first 8 bytes of the [REGISTRO] pattern, little endian. */
internal fun valorRegistro(): Long {
    val p = patron(REGISTRO)
    var v = 0L
    for (i in 7 downTo 0) v = (v shl 8) or (p[i].toLong() and 0xFF)
    return v
}

/** [v] as an unsigned varint (LEB128), the way the tombstone keeps `Register.u64`. */
internal fun varint(v: Long): ByteArray {
    val out = ByteArrayOutputStream()
    var x = v
    while (true) {
        val b = (x and 0x7F).toInt()
        x = x ushr 7
        if (x == 0L) {
            out.write(b)
            return out.toByteArray()
        }
        out.write(b or 0x80)
    }
}

/** How many times [aguja] is in [datos], without overlapping. */
internal fun contar(datos: ByteArray, aguja: ByteArray): Int {
    if (aguja.isEmpty() || datos.size < aguja.size) return 0
    var n = 0
    var i = 0
    while (i <= datos.size - aguja.size) {
        var j = 0
        while (j < aguja.size && datos[i + j] == aguja[j]) j++
        if (j == aguja.size) {
            n++
            i += aguja.size
        } else {
            i++
        }
    }
    return n
}

/**
 * How many copies of each pattern the report holds, and whether it names this app's package (its process name), a sign
 * that it is this test's. Not the core's .so: it has no DT_SONAME and is mapped from base.apk (stored uncompressed), so
 * the report may never name libclavero_nucleo.so.
 */
internal data class Recuento(val pila: Int, val monton: Int, val registro: Int, val deEstaApp: Boolean) {
    val total get() = pila + monton + registro
}

internal fun recontar(informe: ByteArray, paquete: String) = Recuento(
    pila = contar(informe, patron(PILA)),
    monton = contar(informe, patron(MONTON)),
    registro = contar(informe, varint(valorRegistro())),
    deEstaApp = contar(informe, paquete.toByteArray(Charsets.US_ASCII)) > 0,
)

/** All of [entrada], or null if it holds more than [tope] bytes (decision (a): never read without a limit). */
internal fun leerConTope(entrada: InputStream, tope: Int): ByteArray? {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(64 * 1024)
    while (true) {
        val n = entrada.read(buf)
        if (n < 0) return out.toByteArray()
        if (out.size() + n > tope) return null
        out.write(buf, 0, n)
    }
}

/** A report read whole: its bytes (inflated, if it came compressed) and whether it came compressed. */
internal class Informe(val bytes: ByteArray, val comprimido: Boolean)

/**
 * Review m-2: Android keeps the tombstone as it wrote it, which may be gzip on some versions or vendors; if the report
 * starts with gzip's magic (1f 8b) it is read through GZIPInputStream, with [tope] on the inflated bytes, so a small
 * compressed report cannot inflate past it. Null if it holds more than [tope] bytes.
 */
internal fun leerInforme(entrada: InputStream, tope: Int): Informe? {
    val buffered = BufferedInputStream(entrada)
    buffered.mark(2)
    val b0 = buffered.read()
    val b1 = if (b0 < 0) -1 else buffered.read()
    buffered.reset()
    val comprimido = b0 == 0x1F && b1 == 0x8B
    val bytes = if (comprimido) leerConTope(GZIPInputStream(buffered), tope) else leerConTope(buffered, tope)
    return bytes?.let { Informe(it, comprimido) }
}

// The texts of the screen (only in this variant; SourceTextsTest checks them too).
internal const val TITULO = "Prueba de cierre del núcleo"
internal const val EXPLICACION = "Esta app solo sirve para una prueba de Clavero y no se publica. Los cuatro primeros botones " +
    "cierran la app desde el núcleo con unos datos inventados: el primero, sin el cierre sin informe (el control), y los " +
    "otros tres, con él. Ábrela otra vez y pulsa «Leer el informe»: dice qué guarda Android de ese cierre. No escribas " +
    "nada tuyo en ella."
internal const val PROVOCAR_CONTROL = "Abortar sin la guarda (control)"
internal const val PROVOCAR_ABORTO = "Abortar con la guarda"
internal const val PROVOCAR_NULO = "Escribir en nulo con la guarda"
internal const val PROVOCAR_TRAMPA = "Ejecutar la trampa con la guarda"
internal const val COMPROBAR_ART = "Comprobar ART"
internal const val LEER = "Leer el informe"
internal const val SIN_ANDROID_12 = "Esta prueba necesita Android 12 o más: antes, Android no da a la app el informe de su cierre."
internal const val SIN_NUCLEO = "El núcleo no se ha cargado en este móvil, así que no se puede provocar el cierre."
internal const val SIN_INFORME = "No hay ningún cierre de esta app. Pulsa «Abortar sin la guarda (control)», ábrela otra vez " +
    "y pulsa «Leer el informe»."
internal const val SIN_FUNCION = "Esta app no tiene la función de la prueba. Instala el APK de prueba que deja la CI."
internal const val NO_SE_CIERRA = "El núcleo no ha cerrado la app: no se ha podido quitar la guarda para el control."

/** On the screen until the first tap arrives: while it is there, fa0-10.sh knows that its tap has not (CI #212). */
internal const val SIN_PULSAR = "Ningún botón pulsado todavía."

/**
 * R65-6 and R67: what this app saw of the taps, for one that fa0-10.sh sees to be lost: those that reached it, with another window over
 * them ([MotionEvent.FLAG_WINDOW_IS_OBSCURED]; the buttons ignore them on purpose, secureWindow), how they ended, whether they went down
 * on a button and with the focus, and how many times the buttons had changed place until then since they were first drawn. Plain variables, on
 * the main thread: the state of Compose does not change during the gesture.
 */
internal class Toques {
    private var todos = 0
    private var tapados = 0
    private var soltados = 0
    private var anulados = 0
    private var enBoton = 0
    private var conFoco = 0
    private var movidos = 0
    private var tras = 0L

    private val sitios = mutableMapOf<Int, Rect>()
    private var vistos = emptyMap<Int, Rect>()
    private var primerDibujo: Long? = null
    private var cambios = 0

    /** Where a button is in the window, each time it is placed. */
    fun coloca(boton: Int, sitio: Rect) {
        sitios[boton] = sitio
    }

    fun dibuja(ahora: Long) {
        if (sitios.isEmpty()) return
        if (primerDibujo == null) {
            primerDibujo = ahora
            vistos = sitios.toMap()
        } else {
            compara()
        }
    }

    private fun compara() {
        if (sitios == vistos) return
        cambios++
        vistos = sitios.toMap()
    }

    fun evento(accion: Int, marcas: Int, donde: Offset, cuando: Long, foco: Boolean) {
        when (accion) {
            MotionEvent.ACTION_DOWN -> {
                todos++
                if (marcas and MotionEvent.FLAG_WINDOW_IS_OBSCURED != 0) tapados++
                if (sitios.values.any { donde in it }) enBoton++
                if (foco) conFoco++
                primerDibujo?.let {
                    compara()
                    tras = cuando - it
                }
                movidos = cambios
            }
            MotionEvent.ACTION_UP -> soltados++
            MotionEvent.ACTION_CANCEL -> anulados++
        }
    }

    /** Of 40 characters at most: `textos` of emulador.py cuts there. */
    fun lineas(): List<String> = listOf(
        "Toques: $todos; tapados: $tapados.",
        "Soltados: $soltados; anulados: $anulados.",
        "En un botón: $enBoton; con foco: $conFoco.",
        "Movidos: $movidos; a los $tras ms.",
    )
}
internal const val CERRANDO = "Cerrando la app desde el núcleo…"
internal const val LEYENDO = "Leyendo el informe…"
internal const val COMPROBANDO = "Comprobando ART…"
internal const val ART_BIEN = "ART sigue bien con la guarda: el acceso a nulo, la pila desbordada y el recolector."
internal const val ART_MAL = "ART falla con la guarda: "
internal const val PUENTE_BIEN = "El puente va bien: el montón lleno y las excepciones pendientes."
internal const val PUENTE_MAL = "El puente falla: "

// The steps of PuenteSolo, one per line: with no result, fa0-10.sh says the last one it saw.
internal const val PASO_ANTES = "antes de llenar el montón"
internal const val PASO_LLENANDO = "llenando el montón"
internal const val PASO_LLENO = "montón lleno, dentro del núcleo"
internal const val PASO_SUELTO = "montón suelto"
internal const val PASO_EXCEPCIONES = "excepciones pendientes"
internal const val PASO_FIN = "fin de los pasos"
internal val PASOS = listOf(PASO_ANTES, PASO_LLENANDO, PASO_LLENO, PASO_SUELTO, PASO_EXCEPCIONES, PASO_FIN)

/**
 * What the core does in each mode of [app.seguridad.nucleo.NucleoNativo.probarAbort], with the numbers of
 * nucleo/src/prueba_abort.rs. Only [CONTROL] puts back the handlers there were before the guard.
 */
internal enum class Modo(val valor: Int, val boton: String) {
    CONTROL(0, PROVOCAR_CONTROL),
    ABORTO(1, PROVOCAR_ABORTO),
    NULO(2, PROVOCAR_NULO),
    TRAMPA(3, PROVOCAR_TRAMPA),
}

/** The eight signals of the guard (`SENALES` in nucleo/src/cierre.rs), with their Linux numbers. */
internal val SENALES = mapOf(
    4 to "SIGILL", 5 to "SIGTRAP", 6 to "SIGABRT", 7 to "SIGBUS", 8 to "SIGFPE", 11 to "SIGSEGV", 16 to "SIGSTKFLT", 31 to "SIGSYS",
)

/** The value of ApplicationExitInfo.REASON_EXIT_SELF: the process ended with an exit of its own. */
internal const val SALIDA_PROPIA = 1

/** The value of ApplicationExitInfo.REASON_CRASH_NATIVE, the only reason to which Android ties a tombstone. */
internal const val CIERRE_NATIVO = 5

/**
 * Whether Android has a report of the process [pid], given the pid and reason of every close of this app: it would be an
 * entry of its own, not the guard's (NativeTombstoneManager.matches).
 */
internal fun hayInformeDe(pid: Int, cierres: List<Pair<Int, Int>>): Boolean =
    cierres.any { (otro, motivo) -> otro == pid && motivo == CIERRE_NATIVO }

/** The signal of a close made by the guard, `_exit(128 + signal)`, or null if [motivo] and [estado] are not its mark. */
internal fun senalDeLaGuarda(motivo: Int, estado: Int): Int? =
    (estado - 128).takeIf { motivo == SALIDA_PROPIA && it in SENALES }

/** The fixed line of a close by the guard: the signal, and that Android gives the app no report of it (or that it does). */
internal fun cierreDeLaGuarda(fecha: String, senal: Int, hayInforme: Boolean): String {
    val informe = if (hayInforme) "Pero Android da a la app un informe de él." else "Android no da a la app ningún informe de él."
    return "Cierre del $fecha por la guarda: señal $senal (${SENALES[senal]}), estado ${128 + senal}. $informe"
}

internal fun otroCierre(fecha: String, motivo: Int, estado: Int) =
    "El último cierre, del $fecha, no es de esta prueba (motivo $motivo, estado $estado). Repítela."

internal fun sinTraza(fecha: String) = "Android no da el informe del cierre del $fecha."

internal fun demasiadoGrande(fecha: String) = "El informe del cierre del $fecha es demasiado grande para leerlo (más de ${TOPE_DEL_INFORME / (1024 * 1024)} MiB)."

/** [fecha] is null when the error came before finding the crash (getHistoricalProcessExitReasons, m-1). */
internal fun noSeLee(fecha: String?) =
    if (fecha == null) "Android no deja leer los cierres de esta app." else "No se ha podido leer el informe del cierre del $fecha."

private fun veces(n: Int) = if (n == 1) "1 vez" else "$n veces"

/** The one line the owner copies by hand (FLAG_SECURE: no screenshots). */
internal fun textoDelRecuento(fecha: String, bytes: Int, r: Recuento, comprimido: Boolean = false): String {
    val app = if (r.deEstaApp) "de esta app" else "sin el nombre de esta app: puede que no sea el de esta prueba"
    val patron = if (r.total == 0) {
        "no encontrado"
    } else {
        "encontrado ${veces(r.total)} (pila: ${r.pila}, montón: ${r.monton}, registro: ${r.registro})"
    }
    val como = if (comprimido) " (venía comprimido)" else ""
    return "Informe del $fecha, de $bytes bytes$como, $app. Patrón: $patron."
}
