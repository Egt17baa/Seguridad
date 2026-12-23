// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.seguridad.nucleo.NucleoException

/** One field of ours: its rules, and the view that shows it now. */
class CampoSecreto(bufer: BuferDelCampo) {
    var alCambiar: ((Cambio) -> Unit)? = null
    val logica = LogicaDelCampo(bufer) { alCambiar?.invoke(it) }

    /** A view that goes away: it stops hearing, unless another one has already taken its place. */
    fun deja(vista: (Cambio) -> Unit) {
        if (alCambiar === vista) alCambiar = null
    }
}

/**
 * [n] fields with the buffers of [abre], or null if the core cannot give them. If one fails, the ones before it are closed:
 * nobody else has them, and their place and their text would stay until the process ends.
 */
fun abrirCampos(n: Int, abre: () -> BuferDelCampo): List<CampoSecreto>? {
    val campos = ArrayList<CampoSecreto>(n)
    var completos = false
    try {
        repeat(n) { campos += CampoSecreto(abre()) }
        completos = true
        return campos
    } catch (_: DemasiadosCampos) {
        return null
    } catch (_: NucleoException) {
        return null
    } catch (_: OutOfMemoryError) {
        return null
    } finally {
        if (!completos) campos.forEach { it.logica.soltar() }
    }
}

/** «Propio», «Propio 2», «Propio numérico» and the one of the dialog. */
const val CAMPOS = 4

/**
 * What outlives a rotation: the fields of ours, which are closed when the screen goes away for good ([onCleared]), and what is
 * written in the fields of today, which are the controls. Nothing goes in a saved state.
 */
class CamposViewModel : ViewModel() {
    /** Null if they could not be opened: the screen says so. */
    val propios: List<CampoSecreto>? = abrirCampos(CAMPOS) { BuferNativo() }

    var deHoy by mutableStateOf("")
    var buscar by mutableStateOf("")
    var deHoySinMarca by mutableStateOf("")
    var ver by mutableStateOf(false)
    var dialogo by mutableStateOf(false)
    var resultado by mutableStateOf("")
    /** Of the last «Medir», for the scripts: [enMicros], or why there is none. */
    var medida = ""
    var soltados by mutableStateOf(false)
        private set

    fun soltar() {
        propios?.forEach { it.logica.soltar() }
        soltados = true
    }

    override fun onCleared() = soltar()
}

/**
 * B10: how long it takes to write a letter and delete it with the field full ([TOPE] units), [veces] times, in nanoseconds.
 * With everything the view does at each change, but not the painting, which comes later. Leaves the field empty. Null if the
 * field is closed or refuses an order.
 */
fun medir(logica: LogicaDelCampo, veces: Int): LongArray? {
    logica.vaciar()
    try {
        if (!logica.confirmar(CharArray(TOPE - 1) { 'a' })) return null
        val tiempos = LongArray(veces)
        for (i in 0 until veces) {
            val principio = System.nanoTime()
            if (!logica.confirmar(charArrayOf('b')) || !logica.retroceso()) return null
            tiempos[i] = System.nanoTime() - principio
        }
        return tiempos
    } finally {
        logica.vaciar()
    }
}

/**
 * [medir] [tandas] times, with a rest after each one: a thousand at once hold the main thread for seconds, which can be an ANR
 * even if each one is fast.
 */
suspend fun medirEnTandas(logica: LogicaDelCampo, tandas: Int, veces: Int, descansa: suspend () -> Unit): LongArray? {
    val tiempos = LongArray(tandas * veces)
    for (i in 0 until tandas) {
        (medir(logica, veces) ?: return null).copyInto(tiempos, i * veces)
        descansa()
    }
    return tiempos
}

/** «p50 p99» in whole microseconds, rounded up. */
fun enMicros(tiempos: LongArray): String = listOf(50, 99).joinToString(" ") { "${(percentil(tiempos, it) + 999) / 1000}" }

/** The smallest time that [p] % of [tiempos] do not go over. */
fun percentil(tiempos: LongArray, p: Int): Long = tiempos.sorted()[(tiempos.size * p + 99) / 100 - 1]

const val LARGO_DE_LA_BASURA = 24

private const val LETRAS = "abcdefghijklmnopqrstuvwxyz0123456789"

/**
 * R15-4: the letter [i] of the pattern of «Basura», the control of the heap dumps (0b.9), whose script repeats this formula. The
 * whole pattern is never written in the code: it would be in every dump.
 */
fun letraDeLaBasura(i: Int): Char = LETRAS[(i * 7 + 3) % LETRAS.length]
