// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * SecureRandom que da los bytes de una semilla fija y apunta cuántos se piden en cada llamada ([pedidos]): dos códigos
 * con la misma semilla escriben lo mismo si piden lo mismo en el mismo orden. Los bytes son los de SHA-256(semilla ‖
 * contador), así que no dependen de la versión de Kotlin ni de la del JDK, y los datos fijos se pueden rehacer.
 */
class AleatorioFijo(private val semilla: Long) : SecureRandom() {
    // `lista` y `resto` son null mientras corre el constructor de SecureRandom, que no pide bytes.
    private val lista = ArrayList<Int>()
    private var bloque = 0L
    private var resto = ByteArray(0)

    val pedidos: List<Int> get() = lista.toList()

    override fun nextBytes(bytes: ByteArray) {
        lista += bytes.size
        for (i in bytes.indices) {
            if (resto.isEmpty()) resto = MessageDigest.getInstance("SHA-256").digest("clavero $semilla ${bloque++}".toByteArray())
            bytes[i] = resto[0]
            resto = resto.copyOfRange(1, resto.size)
        }
    }
}
