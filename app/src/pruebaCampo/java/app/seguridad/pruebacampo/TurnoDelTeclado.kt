// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

/**
 * Which connection of a keyboard writes. Android may ask for one and throw it away while it goes on with the one before: it does
 * so each time a keyboard is bound (`InputMethodManager.startInputInner`, BOUND_TO_IMMS). So asking for one changes nothing;
 * the first order that comes through it is what puts it in charge, and only then the one before writes no more.
 *
 * [alRelevar] ends what the one before left open. Only for the main thread.
 */
internal class TurnoDelTeclado(private val alRelevar: () -> Unit) {
    class Pase internal constructor() {
        internal var retirado = false
    }

    /** The ones that Android has asked for since the field got the focus; it does not say which ones it threw away. */
    private val pedidos = ArrayList<Pase>()
    private var alMando: Pase? = null

    /** It had one and has none: Android does not know, and has to be asked to begin again (H-2 of the review of task 0b.5). */
    var seQuedoSin = false
        private set

    fun pide(): Pase {
        seQuedoSin = false
        return Pase().also { pedidos += it }
    }

    /** An order comes through [pase]: whether it may be done. If it was not in charge, it is now. */
    fun usa(pase: Pase): Boolean {
        if (pase.retirado) return false
        if (alMando !== pase) {
            alMando?.let(::retira)
            alMando = pase
            alRelevar()
        }
        return true
    }

    /** Whether [pase] is the one in charge; unlike [usa], it does not put it there. */
    fun manda(pase: Pase): Boolean = alMando === pase

    /** Android closes it. One that never wrote left nothing open. */
    fun cierra(pase: Pase) {
        if (alMando === pase) {
            alMando = null
            alRelevar()
        }
        retira(pase)
    }

    /** Without the focus, or without the view, none of them writes, not even one that has not been used yet. */
    fun retiraTodos() {
        if (pedidos.isNotEmpty()) seQuedoSin = true
        pedidos.forEach { it.retirado = true }
        pedidos.clear()
        alMando = null
    }

    private fun retira(pase: Pase) {
        pase.retirado = true
        if (pedidos.remove(pase) && pedidos.isEmpty()) seQuedoSin = true
    }
}
