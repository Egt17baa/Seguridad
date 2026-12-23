// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

/**
 * Which connection of a keyboard writes. Android may ask for one and throw it away while it goes on with the one before: it does
 * so each time a keyboard is bound (`InputMethodManager.startInputInner`, BOUND_TO_IMMS). So asking for one changes nothing;
 * the first order that comes through it is what puts it in charge, and only then the one before writes no more.
 *
 * It has a price (R-4 of the review of tasks 0b.6 and 0b.7): if an order did come through one that was thrown away, the good one
 * would write no more. Android 16 leaves that one before the keyboard can have it; other versions, and a maker's Android, are
 * not measured: row 18 of campo-contrato.sh is the one that sees it.
 *
 * And it has a limit, still open (M-1 of the review of stage 2): Android does not say that it threw one away. If it never closes it, there
 * is always one that could write, [seQuedoSin] stays false and a tap does not ask for another. If an order also comes through the one
 * thrown away, the good one is withdrawn and the field hears nothing until it loses the focus and gets it back. No way of Android that
 * does it has been found.
 *
 * The batch that the one before left open in [lote] goes with it, however it goes (S-3 of the review of task 0b.8), and
 * [alRelevar] ends what it was composing. Only for the main thread. [cuentas] only counts: nothing here looks at it (R37-2).
 */
internal class TurnoDelTeclado(
    private val lote: LoteDeCambios,
    private val cuentas: Contadores = contadores,
    private val alRelevar: () -> Unit,
) {
    class Pase internal constructor(internal val tanda: Int) {
        internal var retirado = false

        /** Only for the count: why it was withdrawn. */
        internal var cerrado = false
    }

    /** All the ones asked for before the last [retiraTodos] are of an earlier batch, and write no more. */
    private var tanda = 0

    /** Of this batch, how many could still write. Only the count: Android does not say which ones it threw away, and never closes them. */
    private var vivos = 0
    private var alMando: Pase? = null

    /** It had one and has none: Android does not know, and has to be asked to begin again (H-2 of the review of task 0b.5). */
    var seQuedoSin = false
        private set

    fun pide(): Pase {
        seQuedoSin = false
        vivos++
        cuentas.suma(Contador.CONEXIONES)
        return Pase(tanda)
    }

    /** An order comes through [pase]: whether it may be done. If it was not in charge, it is now. */
    fun usa(pase: Pase): Boolean {
        if (!vale(pase)) {
            cuentas.suma(if (pase.cerrado) Contador.CERRADAS else if (pase.retirado) Contador.RELEVADAS else Contador.RETIRADAS)
            return false
        }
        if (alMando !== pase) {
            alMando?.let(::retira)
            alMando = pase
            lote.olvida()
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
            lote.olvida()
            alRelevar()
        }
        if (vale(pase)) pase.cerrado = true
        retira(pase)
    }

    /** Without the focus, or without the view, none of them writes, not even one that has not been used yet. */
    fun retiraTodos() {
        if (vivos > 0) seQuedoSin = true
        vivos = 0
        tanda++
        alMando = null
        lote.olvida()
    }

    private fun retira(pase: Pase) {
        if (!vale(pase)) return
        pase.retirado = true
        if (--vivos == 0) seQuedoSin = true
    }

    /** Whether [pase] can still write; it changes nothing. */
    fun vale(pase: Pase): Boolean = !pase.retirado && pase.tanda == tanda
}

/**
 * Empties the field when the keyboard has not asked for it. First none of its connections writes any more: an order that was on its
 * way would bring back what has just been deleted (R-1 of the review of tasks 0b.6 and 0b.7). Then the view has to ask for another.
 */
internal fun vaciaSinTeclado(turno: TurnoDelTeclado, logica: LogicaDelCampo) {
    turno.retiraTodos()
    logica.vaciar()
}
