// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

/**
 * R37-4: who took the focus away the last time, as the names of the methods of Android and Compose that were running, the nearest
 * first. Names and nothing else: a stack has no values, and what is not of theirs is left out. Only for the main thread.
 */
class Rastro {
    private var ultimo = SIN_RASTRO

    fun apunta() {
        ultimo = nombresDe(Throwable().stackTrace)
    }

    fun leer(): String = ultimo
}

internal fun nombresDe(pila: Array<StackTraceElement>): String {
    val nombres = mutableListOf<String>()
    for (paso in pila) {
        if (DE_ELLOS.none(paso.className::startsWith)) continue
        val nombre = "${paso.className}.${paso.methodName}"
        // The way up through the views repeats itself.
        if (nombre != nombres.lastOrNull() && NOMBRE.matches(nombre)) nombres += nombre
        if (nombres.size == MAXIMO) break
    }
    return nombres.joinToString(" ").ifEmpty { SIN_RASTRO }
}

private val DE_ELLOS = listOf("android.", "androidx.compose.")
private val NOMBRE = Regex("[A-Za-z0-9_.$<>-]{1,160}")
private const val MAXIMO = 20
private const val SIN_RASTRO = "sin rastro"

internal val rastro = Rastro()
