// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * The threads where the core works with the open vault (3.0, part 3, task 3.12). They are its own because the core wipes the stack it has
 * used only if the zone it wipes fits in what is left of it: here the size is known, [PILA], whatever the phone. Two, so that reading does
 * not wait for a derivation.
 */
internal object NucleoHilos {
    private const val CUANTOS = 2
    private const val PILA = 1L shl 20

    val sesion: ExecutorCoroutineDispatcher = run {
        val hechos = AtomicInteger()
        Executors.newFixedThreadPool(CUANTOS) { trabajo ->
            // One made to replace a dead one takes the next name in turn, which may be that of the one still alive.
            val n = 1 + hechos.getAndIncrement() % CUANTOS
            Thread(null, trabajo, "clavero-nucleo-$n", PILA).apply { isDaemon = true }
        }.asCoroutineDispatcher()
    }
}
