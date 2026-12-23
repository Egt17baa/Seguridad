// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.crypto.pk

import org.junit.rules.ExternalResource
import app.seguridad.oraculo.crypto.pk.Identity as DeLa212

/**
 * 3.0, parte 2, tarea 2.8: las identidades de un test, que se cierran al acabarlo. Desde esa tarea cada [Identity] abierta
 * ocupa un sitio del núcleo, que tiene 64 para todo el proceso, y los tests comparten el proceso.
 */
class IdentidadesDePrueba : ExternalResource() {
    private val abiertas = ArrayList<Pair<Identity, ByteArray>>()

    /** La identidad de [semilla], nueva en cada llamada. */
    fun de(semilla: ByteArray): Identity = Identity(semilla).also { abiertas += it to semilla.copyOf() }

    /** La de la v2.1.2 con la misma semilla que [identidad]: la que sabe dar sus claves privadas, para lo hecho a mano. */
    fun oraculoDe(identidad: Identity): DeLa212 = DeLa212(abiertas.first { it.first === identidad }.second)

    override fun after() = abiertas.forEach { it.first.close() }
}
