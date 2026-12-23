// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.NucleoException

/**
 * One change of the field, in UTF-16 units: the length it had ([antes]), how many units came in and went out, and where the
 * composition starts now (-1 without one). Never the text.
 */
data class Cambio(
    val antes: Int,
    val anadidos: Int,
    val borrados: Int,
    val composicionDesde: Int,
    val puntos: Cuenta = Cuenta(antes, anadidos, borrados, if (composicionDesde >= 0) composicionDesde else antes - borrados),
) {
    /** The length now. */
    val despues: Int get() = antes + anadidos - borrados

    /** Where the change starts: everything happens at the end, or just before the composition. */
    val desde: Int get() = if (composicionDesde >= 0) composicionDesde else antes - borrados
}

/**
 * The same change in code points, which is what the screen shows, a circle each, and what accessibility is told (R19-1): what
 * one Backspace takes away.
 */
data class Cuenta(val antes: Int, val anadidos: Int, val borrados: Int, val desde: Int) {
    val despues: Int get() = antes + anadidos - borrados
}

/**
 * The rules of the password field (3.0, part 0 bis), without Android: what each order of a keyboard does to [bufer]. The
 * cursor is always at the end. Each order returns whether it was done; the ones that do not fit, fail in the core or arrive
 * after [soltar] return false, change nothing and never throw ([insertar] is the only exception). [avisa] gets each change, once it is done.
 *
 * Only for the main thread. It owns [bufer]: [soltar] closes it.
 */
class LogicaDelCampo(private val bufer: BuferDelCampo, private val avisa: (Cambio) -> Unit) {
    /** The units at the end that the keyboard is composing. The core has the same count; it gives no way to ask for it. */
    private var composicion = 0
    private var puntosDeLaComposicion = 0
    private var suelto = false

    /**
     * For the measures of task 0b.7: what the keyboard has asked for since this was last read. «Compositions written, deletions
     * with a composition open, Backspace keys with a composition open, selections refused, those of them that reach the end from before it, empty texts with nothing to
     * take the place of». Counts, never the text.
     */
    fun cuentas(): IntArray = cuentas.copyOf().also { cuentas.fill(0) }

    private val cuentas = IntArray(6)

    /** Writes [unidades] in place of the composition, which ends. Always leaves the array at zero. */
    fun confirmar(unidades: CharArray): Boolean = escribir(unidades, sigue = false)

    /** Writes [unidades] in place of the composition; they are the composition now. Always leaves the array at zero. */
    fun componer(unidades: CharArray): Boolean {
        if (unidades.isNotEmpty()) cuentas[0]++
        return escribir(unidades, sigue = true)
    }

    /**
     * Adds [unidades] at the end, after the composition, which ends: a physical key or a paste. If it does
     * not fit, it returns false and adds nothing, but the composition ends all the same: no text is lost. Always leaves the
     * array at zero.
     */
    fun insertar(unidades: CharArray): Boolean {
        terminar()
        return confirmar(unidades)
    }

    private fun escribir(unidades: CharArray, sigue: Boolean): Boolean {
        val n = unidades.size
        if (n == 0 && composicion == 0) cuentas[5]++
        val puntos = Character.codePointCount(unidades, 0, n)
        try {
            return orden {
                val antes = bufer.largo(enPuntos = false)
                val puntosAntes = bufer.largo(enPuntos = true)
                val quita = composicion
                val quitaPuntos = puntosDeLaComposicion
                if (sigue) bufer.componer(unidades) else bufer.confirmar(unidades)
                compone(if (sigue) n else 0, if (sigue) puntos else 0)
                if (n > 0 || quita > 0) cambio(antes, n, quita, puntosAntes, quitaPuntos) else null
            }
        } finally {
            unidades.fill('\u0000')
        }
    }

    /** Ends the composition; its text stays. */
    fun terminar(): Boolean = orden {
        bufer.terminar()
        val habia = composicion > 0
        compone(0, 0)
        if (habia) cambio(bufer.largo(enPuntos = false), 0, 0, bufer.largo(enPuntos = true), 0) else null
    }

    /**
     * Deletes [antes] units, or code points when [enPuntos], before the composition, as the platform does
     * (`BaseInputConnection.deleteSurroundingText`), but never half a pair. [despues] is ignored: nothing is after the cursor.
     */
    @Suppress("UNUSED_PARAMETER")
    fun borrarAlrededor(antes: Int, despues: Int, enPuntos: Boolean): Boolean {
        if (antes > 0 && composicion > 0) cuentas[1]++
        return antes >= 0 && orden { quitar(antes, enPuntos) }
    }

    /** The selection of a keyboard: only the end is accepted, where the cursor already is. */
    fun seleccionar(desde: Int, hasta: Int): Boolean {
        var esElFinal = false
        var llegaAlFinal = false
        val abierto = orden {
            val largo = bufer.largo(enPuntos = false)
            esElFinal = desde == largo && hasta == largo
            llegaAlFinal = maxOf(desde, hasta) == largo
            null
        }
        if (abierto && !esElFinal) cuentas[3]++
        if (abierto && !esElFinal && llegaAlFinal) cuentas[4]++
        return abierto && esElFinal
    }

    /** The Backspace key: the last code point, of the composition if there is one, which goes on with what is left of it. */
    fun retroceso(): Boolean = orden {
        if (composicion == 0) return@orden quitar(1, enPuntos = true)
        cuentas[2]++
        val largo = bufer.largo(enPuntos = false)
        val puntos = bufer.largo(enPuntos = true)
        val cola = CharArray(composicion)
        try {
            bufer.leer(largo - composicion, cola)
            val quedan = cola.size - Character.charCount(Character.codePointBefore(cola, cola.size))
            // The buffer leaves this copy at zero.
            bufer.componer(cola.copyOf(quedan))
            val quita = composicion
            val quitaPuntos = puntosDeLaComposicion
            compone(quedan, quitaPuntos - 1)
            // The composition written again, shorter: what a keyboard that composes would have asked for.
            cambio(largo, quedan, quita, puntos, quitaPuntos)
        } finally {
            cola.fill('\u0000')
        }
    }

    /** The Enter key: writes nothing and ends the composition. When it returns true, the caller does the keyboard's action. */
    fun lineaNueva(): Boolean = terminar()

    fun vaciar() {
        orden {
            val antes = bufer.largo(enPuntos = false)
            val puntos = bufer.largo(enPuntos = true)
            bufer.vaciar()
            compone(0, 0)
            if (antes > 0) cambio(antes, 0, antes, puntos, puntos) else null
        }
    }

    /** Wipes the text and closes the field. The second time it does nothing. */
    fun soltar() {
        if (suelto) return
        suelto = true
        compone(0, 0)
        try {
            bufer.close()
        } catch (_: NucleoException) {
            // The table of the core is broken: there is nothing left to close, and no reason to close the app.
        }
    }

    /** The length in units, or null once released: what the keyboard is told. */
    fun largo(): Int? = largo(enPuntos = false)

    /** The length in code points, or null once released: the circles of the screen and the dots of accessibility (R19-1). */
    fun circulos(): Int? = largo(enPuntos = true)

    private fun largo(enPuntos: Boolean): Int? {
        var largo: Int? = null
        orden {
            largo = bufer.largo(enPuntos)
            null
        }
        return largo
    }

    /**
     * Gives [f] all the text, to paint it, in an array that is at zero when this returns: [f] must not keep it nor make a
     * `String` of it. Null once released or if the core fails; what [f] throws goes on.
     */
    fun <R> conTexto(f: (CharArray) -> R): R? {
        var destino: CharArray? = null
        orden {
            destino = CharArray(bufer.largo(enPuntos = false)).also { bufer.leer(0, it) }
            null
        }
        val texto = destino ?: return null
        try {
            return f(texto)
        } finally {
            texto.fill('\u0000')
        }
    }

    /** The SHA-256 of the units in UTF-16LE, for the tests; null once released. */
    fun resumen(): ByteArray? {
        var resumen: ByteArray? = null
        orden {
            resumen = bufer.resumen()
            null
        }
        return resumen
    }

    private fun quitar(n: Int, enPuntos: Boolean): Cambio? {
        val antes = bufer.largo(enPuntos = false)
        val puntos = bufer.largo(enPuntos = true)
        bufer.borrar(n, enPuntos)
        val quita = antes - bufer.largo(enPuntos = false)
        return if (quita > 0) cambio(antes, 0, quita, puntos, puntos - bufer.largo(enPuntos = true)) else null
    }

    private fun compone(unidades: Int, puntos: Int) {
        composicion = unidades
        puntosDeLaComposicion = puntos
    }

    /**
     * The change once it is done, with the composition of now. In code points, what came in is what the new length says: two
     * halves of a pair that come one after the other make one.
     */
    private fun cambio(antes: Int, anadidos: Int, borrados: Int, puntosAntes: Int, puntosBorrados: Int): Cambio {
        val puntos = bufer.largo(enPuntos = true)
        val entran = maxOf(0, puntos - puntosAntes + puntosBorrados)
        return Cambio(
            antes, anadidos, borrados,
            composicionDesde = if (composicion > 0) antes + anadidos - borrados - composicion else -1,
            puntos = Cuenta(
                puntosAntes, entran, puntosAntes + entran - puntos,
                desde = if (composicion > 0) maxOf(0, puntos - puntosDeLaComposicion) else puntos - entran,
            ),
        )
    }

    /** Does [f] and tells its change, outside of what is caught: a failure of the core is a false, and never one of [avisa]. */
    private inline fun orden(f: () -> Cambio?): Boolean {
        if (suelto) return false
        val cambio = try {
            f()
        } catch (e: NucleoException) {
            // INTERNO: the core cannot use this field any more, and its text is in memory until it is closed.
            if (e.codigo == Codigo.INTERNO) soltar()
            return false
        } catch (_: OutOfMemoryError) {
            return false
        }
        cambio?.let(avisa)
        return true
    }
}

/**
 * Where each grapheme of [texto] ends. A grapheme is a code point with the combining marks and variation selectors after it,
 * and whatever a U+200D joins. Not all of Unicode's rules (a flag is two): `BreakIterator` has them, but asks for a `String`.
 */
fun grafemas(texto: CharArray): IntArray {
    val finales = IntArray(texto.size)
    var n = 0
    var i = 0
    var une = false
    while (i < texto.size) {
        val punto = Character.codePointAt(texto, i)
        val sigue = i > 0 && (une || punto == UNION || esMarca(punto))
        i += Character.charCount(punto)
        une = punto == UNION
        if (!sigue) n++
        finales[n - 1] = i
    }
    return finales.copyOf(n)
}

private const val UNION = 0x200D

/** The variation selectors are marks too (Mn). */
private fun esMarca(punto: Int): Boolean = when (Character.getType(punto).toByte()) {
    Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK -> true
    else -> false
}
