// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebacampo

/**
 * What is counted to find out how a letter gets lost (R37-2). Their names are what the scripts say, which read them from here
 * (scripts/emulador/campo.sh): one in each line, and the three losses of the focus first.
 *
 * A withdrawn batch is one of before the focus was lost, the field was emptied or the view stopped showing it.
 */
enum class Contador(val nombre: String) {
    PIERDE_SIN_VENTANA("pérdidas de foco con la ventana sin foco"),
    PIERDE_POR_OTRA("pérdidas de foco por otra vista"),
    PIERDE_POR_NADIE("pérdidas de foco sin que lo tenga nadie"),
    GANANCIAS("ganancias de foco"),
    REINICIOS("reinicios pedidos al teclado"),
    CONEXIONES("conexiones pedidas"),
    RELEVADAS("órdenes descartadas por relevada"),
    RETIRADAS("órdenes descartadas por tanda retirada"),
    CERRADAS("órdenes descartadas por cerrada"),
    ACTIVIDADES("pantallas creadas"),
    VISTAS("vistas creadas"),
    QUITADAS("vistas que dejan el texto"),
}

/** Figures and nothing else: nobody reads them but the scripts. Only for the main thread. */
class Contadores {
    private val veces = IntArray(Contador.entries.size)

    fun suma(cual: Contador) {
        veces[cual.ordinal]++
    }

    fun leer(): String = veces.joinToString(" ")
}

/** Of the whole process, for the four fields: a screen or a view that is made again must not start from nothing. */
internal val contadores = Contadores()
