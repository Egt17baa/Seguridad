// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoException
import app.seguridad.nucleo.NucleoNativo

/** The UTF-16 units that fit in a field, with the composition (`campo::TOPE` in the core). */
const val TOPE = 4096

/**
 * There are already 32 open fields. Its own type (H-6 of the review of task 0b.2): the core gives the same code for this and
 * for an order to a field that is closed, and only the second one can be ignored.
 */
class DemasiadosCampos : RuntimeException()

/**
 * The text of a password field (3.0, part 0 bis), which never becomes a `String`. What does not fit is refused whole
 * ([Codigo.ARGUMENTO_INVALIDO]) and changes nothing; so is any order after [close]. Out of memory is an [OutOfMemoryError].
 */
interface BuferDelCampo : AutoCloseable {
    /** Writes [unidades] in place of the composition, which ends. Always leaves the array at zero. */
    fun confirmar(unidades: CharArray)

    /** Writes [unidades] in place of the composition; they are the composition now. Always leaves the array at zero. */
    fun componer(unidades: CharArray)

    /** Ends the composition; its text stays. */
    fun terminar()

    /** Deletes [antes] units, or code points when [enPuntos], before the composition. Never negative. */
    fun borrar(antes: Int, enPuntos: Boolean)

    fun vaciar()

    /** The length with the composition, in units or, when [enPuntos], in code points. */
    fun largo(enPuntos: Boolean): Int

    /** Copies to [destino] what fits from the unit [desde] on, and returns how many units. The caller wipes [destino]. */
    fun leer(desde: Int, destino: CharArray): Int

    /** The SHA-256 of the units in UTF-16LE, for the tests. */
    fun resumen(): ByteArray
}

/** The [BuferDelCampo] of the Rust core. Whoever creates it must [close] it: that is what wipes the text. */
class BuferNativo : BuferDelCampo {
    private val id: Long = try {
        Nucleo.llamar(Nucleo.Contexto.OTRA) { NucleoNativo.probarCampoCrear() }
    } catch (e: NucleoException) {
        throw if (e.codigo == Codigo.ARGUMENTO_INVALIDO) DemasiadosCampos() else e
    }
    private var cerrado = false

    override fun confirmar(unidades: CharArray) = Nucleo.conSecreto(unidades) { usar { NucleoNativo.probarCampoConfirmar(id, it) } }

    override fun componer(unidades: CharArray) = Nucleo.conSecreto(unidades) { usar { NucleoNativo.probarCampoComponer(id, it) } }

    override fun terminar() = usar { NucleoNativo.probarCampoTerminar(id) }

    override fun borrar(antes: Int, enPuntos: Boolean) = usar { NucleoNativo.probarCampoBorrar(id, antes, enPuntos) }

    override fun vaciar() = usar { NucleoNativo.probarCampoVaciar(id) }

    override fun largo(enPuntos: Boolean): Int = usar { NucleoNativo.probarCampoLargo(id, enPuntos) }

    override fun leer(desde: Int, destino: CharArray): Int = usar { NucleoNativo.probarCampoLeer(id, desde, destino) }

    override fun resumen(): ByteArray = usar { NucleoNativo.probarCampoResumen(id) }

    /** Wipes the text in the core. The second time it does nothing. */
    override fun close() {
        if (cerrado) return
        cerrado = true
        Nucleo.llamar(Nucleo.Contexto.OTRA) { NucleoNativo.probarCampoSoltar(id) }
    }

    /**
     * Runs a native call. After [Codigo.INTERNO] the field cannot be used any more but its text is still in memory, so it is
     * closed here (the review of task 0b.2); whoever gets the exception finds it closed.
     */
    internal inline fun <T> usar(f: () -> T): T = try {
        Nucleo.llamar(Nucleo.Contexto.OTRA, f)
    } catch (e: NucleoException) {
        if (e.codigo == Codigo.INTERNO) {
            try {
                close()
            } catch (otra: NucleoException) {
                e.addSuppressed(otra)
            }
        }
        throw e
    }
}
