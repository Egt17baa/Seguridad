// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import app.seguridad.crypto.KdfLock
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoHilos
import app.seguridad.nucleo.NucleoSesion
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The only owner of the number of an open vault in the core (3.0, part 3, task 3.12). Only `VaultStore` makes one:
 * `withContext(NonCancellable) { SesionBoveda.reservar() }`, and right after it the `try` whose `finally` calls [soltarLuego] if the vault
 * was not published.
 */
internal class SesionBoveda private constructor(private val id: Long, private val hilo: CoroutineDispatcher) {
    /** The next one waiting to be released, and whether this one has already been put in the queue: both under [cerrojo]. */
    private var siguiente: SesionBoveda? = null
    private var pedida = false

    /**
     * Runs [block] with the number, on the core's thread. If it cannot be handed back, because the caller was cancelled meanwhile, [borrar]
     * wipes what it gave.
     */
    suspend fun <T> usar(borrar: (T) -> Unit, block: (Long) -> T): T {
        var valor: T? = null
        var hecho = false
        try {
            return withContext(hilo) {
                block(id).also {
                    valor = it
                    hecho = true
                }
            }
        } catch (e: Throwable) {
            @Suppress("UNCHECKED_CAST")
            if (hecho) borrar(valor as T)
            throw e
        }
    }

    /** [usar] for what derives: under [KdfLock]. A caller cancelled once [block] has started gets what it gives all the same, and wipes it. */
    suspend fun <T> derivar(borrar: (T) -> Unit, block: (Long) -> T): T = KdfLock.derive(hilo, borrar) { block(id) }

    /** Nobody else reads the vault; with a save under way ([guarda]), that one ends. From any thread: it does not wait and never throws. */
    fun bloquear(guarda: Boolean) = NucleoSesion.sesionBloquear(id, guarda)

    /**
     * Releases the vault on the core's thread, without waiting. It never throws, not even without memory: it runs inside `lock()`. The number
     * goes first to a queue that allocates nothing; if the release cannot be launched, the next [reservar] does it.
     */
    fun soltarLuego() {
        synchronized(cerrojo) {
            if (pedida) return
            pedida = true
            siguiente = cola
            cola = this
        }
        try {
            proceso.launch(hilo) { vaciarCola() }
        } catch (_: Throwable) {
            // It stays in the queue.
        }
    }

    companion object {
        private val cerrojo = Any()
        private var cola: SesionBoveda? = null

        /** Of the process, not of a screen or of a vault, which are cancelled. A release that fails is left for [reservar], in silence. */
        private val proceso = CoroutineScope(SupervisorJob() + CoroutineExceptionHandler { _, _ -> })

        /** A new number, and its owner. First it releases, on the same thread, those that are waiting. */
        suspend fun reservar(hilo: CoroutineDispatcher = NucleoHilos.sesion): SesionBoveda {
            var hecha: SesionBoveda? = null
            try {
                return withContext(hilo) {
                    vaciarCola()
                    Nucleo.llamar(Nucleo.Contexto.OTRA) { conDueno(NucleoSesion.sesionReservar(), hilo) }.also { hecha = it }
                }
            } catch (e: Throwable) {
                hecha?.soltarLuego()
                throw e
            }
        }

        private fun conDueno(id: Long, hilo: CoroutineDispatcher): SesionBoveda = try {
            SesionBoveda(id, hilo)
        } catch (e: Throwable) {
            NucleoSesion.sesionSoltar(id)
            throw e
        }

        private fun vaciarCola() {
            while (true) {
                val s = synchronized(cerrojo) {
                    val primera = cola ?: return
                    cola = primera.siguiente
                    primera.siguiente = null
                    primera
                }
                try {
                    NucleoSesion.sesionSoltar(s.id)
                } catch (e: Throwable) {
                    synchronized(cerrojo) {
                        s.siguiente = cola
                        cola = s
                    }
                    throw e
                }
            }
        }
    }
}
