// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.crypto.KDF_OUT_OF_MEMORY
import app.seguridad.oraculo.crypto.KDF_OUT_OF_MEMORY as KDF_OUT_OF_MEMORY_212
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import java.security.SecureRandom
import java.util.TreeMap

/** Qué pasa al ejecutar algo: lo que devuelve, o la clase (su nombre simple) y el texto de lo que lanza. */
sealed interface Desenlace {
    data class Bien(val v: Any?) : Desenlace
    data class Mal(val clase: String, val texto: String?) : Desenlace
}

/**
 * Ejecuta [f]. Un `ByteArray` se da en hexadecimal, para que dos iguales lo sean. Solo recoge las `Exception`: un `Error`
 * (un `AssertionError`, la falta de memoria) sigue su camino, que nunca es el desenlace de un dato.
 */
fun desenlace(f: () -> Any?): Desenlace = try {
    val v = f()
    Desenlace.Bien(if (v is ByteArray) v.toHexString() else v)
} catch (e: Exception) {
    Desenlace.Mal(e.javaClass.simpleName, e.message)
}

/**
 * Variantes de [bueno]: cada byte cambiado (o 512 repartidos, y siempre los 64 primeros y los 64 últimos), cada truncado
 * hasta 200 y después cada 61, un byte de más, y las [zonas] a 00 y a FF. Ninguna es [bueno].
 */
fun variantes(bueno: ByteArray, zonas: List<IntRange>): Sequence<Pair<String, ByteArray>> = sequence {
    val donde = if (bueno.size <= 512) bueno.indices.toList()
    else (bueno.indices.filter { it < 64 || it >= bueno.size - 64 } + (0 until 512).map { (it.toLong() * bueno.size / 512).toInt() }).distinct()
    // Un bit distinto en cada sitio: el cambio de un campo no es siempre el mismo.
    for (i in donde) yield("byte $i" to bueno.copyOf().also { it[i] = (it[i].toInt() xor (1 shl (i % 8))).toByte() })
    for (n in bueno.indices) if (n <= 200 || (n - 200) % 61 == 0) yield("cortado en $n" to bueno.copyOf(n))
    yield("un byte de menos" to bueno.copyOf(bueno.size - 1))
    yield("un byte de más" to bueno + 0)
    for (z in zonas) for (relleno in listOf(0x00, 0xFF)) {
        val v = bueno.copyOf().also { it.fill(relleno.toByte(), z.first, z.last + 1) }
        if (!v.contentEquals(bueno)) yield("$z a ${"%02X".format(relleno)}" to v)
    }
}

/** [this] con los bytes de [cambios] en su sitio. */
fun ByteArray.con(vararg cambios: Pair<Int, Int>): ByteArray = copyOf().also { b -> for ((i, v) in cambios) b[i] = v.toByte() }

/** [this] con [otros] puestos desde [en]. */
fun ByteArray.con(en: Int, otros: ByteArray): ByteArray = copyOf().also { otros.copyInto(it, en) }

/**
 * La foto de un formato: todo lo que se le da pasa por los dos lados y tiene que dar lo mismo. Cuenta los errores que ha
 * visto, para que un barrido que ya no llegue a donde llegaba (por ejemplo, porque todo falle en la primera comprobación)
 * no pase por bueno ([vistos]).
 */
class Foto(private val formato: String) {
    private val cuenta = TreeMap<String, Int>()

    /**
     * [f] en los dos lados: el mismo desenlace, que se devuelve. 3.0, tarea 3.2: el coste que no cabe en este móvil lleva hoy
     * otra frase, y solo esa, entera, vale por la de la 2.1.2.
     */
    fun igual(nombre: String, f: (Lado) -> Any?): Desenlace {
        val de212 = desenlace { f(DeLa212) }
        val oraculo = if (de212 == Desenlace.Mal("CryptoFailure", KDF_OUT_OF_MEMORY_212)) Desenlace.Mal("CryptoFailure", KDF_OUT_OF_MEMORY) else de212
        val hoy = desenlace { f(Hoy) }
        if (oraculo != hoy) fail("$formato, $nombre: la 2.1.2 da ${corto(oraculo)} y hoy ${corto(hoy)}")
        cuenta.merge(if (oraculo is Desenlace.Mal) "${oraculo.clase}: ${oraculo.texto}" else BIEN, 1, Int::plus)
        return oraculo
    }

    /** [igual], y además no se rechaza. Da el valor. */
    fun bien(nombre: String, f: (Lado) -> Any?): Any? = when (val d = igual(nombre, f)) {
        is Desenlace.Bien -> d.v
        is Desenlace.Mal -> throw AssertionError("$formato, $nombre: ${corto(d)}")
    }

    /** [igual], y además se rechaza con [texto] como `CryptoFailure`: con dos fallos a la vez, dice cuál se mira antes. */
    fun mal(nombre: String, texto: String, f: (Lado) -> Any?) {
        assertEquals("$formato, $nombre", Desenlace.Mal("CryptoFailure", texto), igual(nombre, f))
    }

    /** Todas las [variantes] de [bueno] por los dos lados. */
    fun barrido(bueno: ByteArray, zonas: List<IntRange> = emptyList(), f: (Lado, ByteArray) -> Any?) {
        for ((nombre, v) in variantes(bueno, zonas)) igual(nombre) { f(it, v) }
    }

    /**
     * [f] escribe lo mismo en los dos lados con el mismo aleatorio, y pide al aleatorio exactamente [pedidos] (cuántos
     * bytes en cada llamada, y en ese orden). Da lo escrito por la 2.1.2.
     */
    fun escribe(nombre: String, pedidos: List<Int>, semilla: Long = 1, f: (Lado, SecureRandom) -> ByteArray): ByteArray {
        val azarOraculo = AleatorioFijo(semilla)
        val azarHoy = AleatorioFijo(semilla)
        val oraculo = f(DeLa212, azarOraculo)
        val hoy = f(Hoy, azarHoy)
        assertArrayEquals("$formato, $nombre: los bytes", oraculo, hoy)
        assertEquals("$formato, $nombre: lo que pide la 2.1.2 al aleatorio", pedidos, azarOraculo.pedidos)
        assertEquals("$formato, $nombre: lo que se pide hoy al aleatorio", pedidos, azarHoy.pedidos)
        return oraculo
    }

    /** Ha llegado al menos una vez a cada uno de [textos] y a algo bueno. */
    fun vistos(vararg textos: String) {
        val faltan = (textos.map { "CryptoFailure: $it" } + BIEN).filter { it !in cuenta }
        assertTrue("$formato: no se ha llegado a $faltan; sí a $cuenta", faltan.isEmpty())
    }

    private fun corto(d: Desenlace) = d.toString().let { if (it.length > 300) it.take(300) + "…" else it }

    private companion object {
        const val BIEN = "bien"
    }
}

/** El texto de un dato cifrado que no se abre, el mismo para una contraseña mala y para un dato tocado. */
const val GENERICO = "Contraseña incorrecta o datos dañados"
