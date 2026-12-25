// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebaabort

import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.NucleoException
import app.seguridad.nucleo.NucleoNativo
import java.io.FileDescriptor
import java.io.FileOutputStream

// 3.0, part 3, task 3.5, step 5 (CS-1): which code reaches Kotlin when the result of the core does not fit in the heap. comprobarPuente
// fills it to its last bytes, and then the exception may not fit either and ART's own error is as good. Here there is room for the
// exception and none for the result, so the answer is only one: SIN_MEMORIA.

internal const val SIN_SITIO_BIEN = "Sin sitio para el resultado, el núcleo dice SIN_MEMORIA, y con sitio va bien."
internal const val SIN_SITIO_MAL = "Sin sitio para el resultado, el núcleo dice otra cosa: "

/** In a process of its own, with ART and nothing else, as [PuenteSolo]; fa0-10.sh starts it and takes its two lines. The second is not of CS-1:
 * [potenciasDeDiez] is only to be written down, and the screen has a single line, which says whether all is well. */
internal object ResultadoSinSitio {
    @JvmStatic
    fun main(args: Array<String>) {
        System.load(args[0])
        FileOutputStream(FileDescriptor.out).write("${resultadoSinSitio()}\n${potenciasDeDiez()}\n".toByteArray())
    }
}

/** What does not fit: four times what is left free at most, the block that is let go and less than another. */
private const val RESULTADO = 8 shl 20
private const val PIEZA = 1 shl 20

internal fun resultadoSinSitio(): String {
    val clave = ByteArray(32)
    val nonce = ByteArray(12)
    val nada = ByteArray(0)
    fun sellar(datos: ByteArray) = NucleoNativo.aead(1, true, clave, nonce, nada, datos).size
    fun codigo(f: () -> Unit): String = try {
        f()
        "nada"
    } catch (e: NucleoException) {
        e.codigo.name
    } catch (e: Throwable) {
        e.javaClass.simpleName
    }
    val datos = ByteArray(RESULTADO)
    // Both ways out once with room, and the call itself made here: no class is loaded for the first time without it.
    val sella: () -> Unit = { check(sellar(datos) == RESULTADO + 16) }
    val antes = codigo { NucleoNativo.probarError(2) } + " y " + codigo(sella)
    val lleno = arrayOfNulls<ByteArray>(4096)
    var n = 0
    try {
        while (n < lleno.size) lleno[n++] = ByteArray(PIEZA)
    } catch (_: OutOfMemoryError) {
        // Full, but for less than one block.
    }
    val cabe = n == lleno.size
    lleno[0] = null
    val sale = codigo(sella)
    // By hand: `fill` is of a class not loaded yet, and it does not fit.
    for (i in 0 until n) lleno[i] = null
    val despues = codigo(sella)
    return when {
        cabe -> SIN_SITIO_MAL + "el montón no se llena."
        antes != "SIN_MEMORIA y nada" || despues != "nada" -> "$SIN_SITIO_MAL$antes antes y $despues después."
        sale != Codigo.SIN_MEMORIA.name -> "$SIN_SITIO_MAL$sale."
        else -> SIN_SITIO_BIEN
    }
}
