// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

/**
 * The batches of a keyboard (`beginBatchEdit`): until the outermost one ends it hears nothing of what it did, and then only
 * how it ended. If it saw the state in the middle, it could start its own composition again (H-4 of the review of task 0b.5).
 */
internal class LoteDeCambios(private val avisa: (Cambio) -> Unit) {
    private var abiertos = 0
    private var pendiente: Cambio? = null

    fun abre() {
        abiertos++
    }

    /** Whether it is still inside another one, as `endBatchEdit` answers. */
    fun cierra(): Boolean {
        if (abiertos > 0) abiertos--
        if (abiertos > 0) return true
        pendiente?.let(avisa)
        pendiente = null
        return false
    }

    fun cambia(c: Cambio) = if (abiertos > 0) pendiente = c else avisa(c)

    /** A new connection: the batch that the one before left open is not its own. */
    fun olvida() {
        abiertos = 0
        pendiente = null
    }
}
