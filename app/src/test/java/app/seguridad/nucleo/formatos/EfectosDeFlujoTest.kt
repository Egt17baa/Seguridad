// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.nucleo.Nucleo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.EOFException
import java.io.IOException
import java.util.concurrent.CancellationException

/**
 * 3.0, parte 2, tarea 2.2: lo que hacen los archivos con los flujos de quien llama, contra el oráculo de la v2.1.2. Qué
 * excepción sale cuando falla la entrada o la salida (la misma, sin envolver: así llegan un disco lleno y la cancelación),
 * que la salida se vacía una vez y al final, que nada se cierra, y qué queda escrito.
 *
 * De lo escrito antes de un fallo se exige aquí un mínimo: un principio de lo que tocaba, con los registros anteriores
 * contados de [LOTE] en [LOTE]. Que sea exactamente lo de la 2.1.2 (R23-1) lo exigen [CaracterizacionTest] y
 * [FlujoDiferencialTest].
 */
class EfectosDeFlujoTest {
    private val clave = Secreto.Clave(ByteArray(32) { it.toByte() })
    private val yo = ByteArray(32) { it.toByte() }
    private val ana = ByteArray(32) { (0xA0 + it).toByte() }
    private val tarjetaDeAna = DeLa212.tarjetaEscribir(ana, "Ana")
    private fun datos(n: Int) = ByteArray(n) { (it * 31 + it / 251).toByte() }

    /** Una de las cuatro operaciones: [entra] y lo que tiene que salir, [sale]; dónde empiezan los datos en cada uno y cuánto mide allí un registro. */
    private class Operacion(
        val nombre: String, val entra: ByteArray, val sale: ByteArray, val datosEntran: Int, val registroEntra: Int, val datosSalen: Int, val registroSale: Int, val abre: Boolean,
        val hacer: (Lado, Entrada, Salida) -> Any?,
    )

    private fun operaciones(n: Int): List<Operacion> {
        val claro = datos(n)
        val sgenc = DeLa212.sgencCifrar(Entrada(claro), "a.txt", clave, 1, Coste(), AleatorioFijo(1))
        val lista = mutableListOf(
            Operacion("cifrar .sgenc", claro, sgenc, 0, REGISTRO, 35 + 2 + 21, SELLADO, false) { l, e, s -> l.sgencCifrar(e, "a.txt", clave, 1, Coste(), AleatorioFijo(1), s); "" },
            Operacion("abrir .sgenc", sgenc, claro, 35 + 2 + 21, SELLADO, 0, REGISTRO, true) { l, e, s -> l.sgencAbrir(e, s, clave) },
        )
        for ((como, de) in listOf("firmado" to yo, "sin firmar" to null)) {
            val archivo = DeLa212.archivoCifrar(Entrada(claro), "a.txt", tarjetaDeAna, de, AleatorioFijo(1))
            val cabeza = 1132 + 2 + (1 + (if (de == null) 0 else 32) + 5 + 16)
            lista += Operacion("cifrar para un contacto, $como", claro, archivo, 0, REGISTRO, cabeza, SELLADO, false) { l, e, s -> l.archivoCifrar(e, "a.txt", tarjetaDeAna, de, AleatorioFijo(1), s); "" }
            lista += Operacion("abrir de un contacto, $como", archivo, claro, cabeza, SELLADO, 0, REGISTRO, true) { l, e, s -> l.archivoAbrir(e, s, ana) }
        }
        return lista
    }

    /** Lo que se ve desde fuera, salvo lo escrito, que va aparte. [lanzada] es la que ha lanzado el flujo: sale ella misma o no. */
    private data class Visto(val fin: Desenlace, val esLaDelFlujo: Boolean, val vaciada: List<Int>, val cerradas: Pair<Int, Int>)

    private fun ver(o: Operacion, l: Lado, entrada: Entrada, salida: Salida, lanzada: Exception?): Visto {
        var salio: Exception? = null
        val fin = desenlace {
            try {
                o.hacer(l, entrada, salida)
            } catch (e: Exception) {
                salio = e
                throw e
            }
        }
        return Visto(fin, lanzada != null && salio === lanzada, salida.vaciada.toList(), entrada.cerrada to salida.cerrada)
    }

    private val excepciones = listOf({ IOException("No queda espacio") }, { EOFException("se acabó") }, { CancellationException("cancelado") }, { IllegalStateException("otra") })

    @Test fun bien() {
        for (n in listOf(0, 5, REGISTRO, 2 * REGISTRO + 5)) for (o in operaciones(n)) {
            val vistos = Lado.LOS_DOS.map { l ->
                val salida = Salida()
                ver(o, l, Entrada(o.entra, trozo = 1000), salida, null).also { assertTrue("${o.nombre}, $n", salida.toByteArray().contentEquals(o.sale)) }
            }
            assertEquals("${o.nombre}, $n", vistos[0], vistos[1])
            assertTrue("${o.nombre}, $n: ${vistos[0]}", vistos[0].fin is Desenlace.Bien)
            assertEquals("${o.nombre}, $n: se vacía una vez, con todo escrito, y nada se cierra", listOf(o.sale.size) to (0 to 0), vistos[0].vaciada to vistos[0].cerradas)
        }
    }

    /** La salida falla en cada sitio: se queda con los bytes de antes, los mismos en los dos lados. */
    @Test fun fallaLaSalida() {
        for (o in operaciones(3 * REGISTRO + 100)) for (excepcion in excepciones) {
            for (en in listOf(0, 1, 34, 35, 36, 40, 1131, 1132, 1134, 1140, o.datosSalen, o.datosSalen + 1, o.datosSalen + o.registroSale, o.datosSalen + 2 * o.registroSale + 7, o.sale.size - 1).distinct()) {
                val vistos = Lado.LOS_DOS.map { l ->
                    val lanzada = excepcion()
                    val salida = Salida(en, lanzada)
                    ver(o, l, Entrada(o.entra), salida, lanzada).also { assertTrue("${o.nombre}, $lanzada en $en, ${l.javaClass.simpleName}: ${salida.size()} bytes", salida.toByteArray().contentEquals(o.sale.copyOf(en))) }
                }
                comparar("${o.nombre}: la salida falla en $en", o, vistos, excepcion(), enLosRegistros = true)
            }
        }
    }

    /** La entrada falla en cada sitio. Al abrir, la cabecera de un `.sgenc` se lee antes de nada y su fin sale tal cual. */
    @Test fun fallaLaEntrada() {
        for (o in operaciones(3 * REGISTRO + 100)) for (excepcion in excepciones) {
            for (en in listOf(0, 1, 34, 35, 36, 40, 1131, 1132, 1134, 1140, o.datosEntran, o.datosEntran + 1, o.datosEntran + o.registroEntra, o.datosEntran + 2 * o.registroEntra + 7, o.entra.size - 1, o.entra.size).distinct()) {
                val vistos = Lado.LOS_DOS.map { l ->
                    val lanzada = excepcion()
                    val salida = Salida()
                    ver(o, l, Entrada(o.entra, en, lanzada), salida, lanzada).also { escrito("${o.nombre}, $lanzada en $en, ${l.javaClass.simpleName}", o, salida, 0) }
                }
                comparar("${o.nombre}: la entrada falla en $en", o, vistos, excepcion(), enLosRegistros = en >= 35)
            }
        }
    }

    /** Fallan las dos: la cabecera se escribe antes de leer los datos. */
    @Test fun fallanLasDos() {
        for (o in operaciones(10).filter { !it.abre }) {
            val vistos = Lado.LOS_DOS.map { l -> IOException("la salida").let { ver(o, l, Entrada(o.entra, 0, IOException("la entrada")), Salida(0, it), it) } }
            assertEquals(o.nombre, vistos[0], vistos[1])
            assertEquals(o.nombre, Desenlace.Mal("IOException", "la salida"), vistos[0].fin)
        }
    }

    /** Un fallo tarde en un archivo de muchos registros: los lotes enteros de antes ya están escritos (no se guarda todo hasta el final). */
    @Test fun losLotesDeAntesEstanEscritos() {
        val malo = 2 * LOTE + 3
        for (o in operaciones((malo + 2) * REGISTRO)) {
            val donde = o.datosEntran + malo * o.registroEntra + 9
            val casos = mutableListOf<Pair<String, () -> Entrada>>("la entrada falla" to { Entrada(o.entra, donde, IOException("fuera")) })
            if (o.abre) {
                casos += "un registro tocado" to { Entrada(o.entra.con(donde to o.entra[donde] + 1)) }
                casos += "cortado" to { Entrada(o.entra.copyOf(donde + 20)) }
            }
            for ((caso, entrada) in casos) {
                val vistos = Lado.LOS_DOS.map { l ->
                    val salida = Salida()
                    ver(o, l, entrada(), salida, null).also {
                        // La 2.1.2 los escribe uno a uno. El de antes de un final cortado o de una entrada que falla puede estar retenido.
                        escrito("${o.nombre}, $caso, ${l.javaClass.simpleName}", o, salida, if (l == DeLa212) malo - 1 else malo / LOTE * LOTE)
                    }
                }
                assertEquals("${o.nombre}, $caso", vistos[0], vistos[1])
                assertTrue("${o.nombre}, $caso: ${vistos[0]}", vistos[0].fin is Desenlace.Mal && vistos[0].vaciada.isEmpty())
            }
        }
    }

    /** Lo escrito es un principio de lo que tocaba y trae al menos [registros] registros de datos. */
    private fun escrito(que: String, o: Operacion, salida: Salida, registros: Int) {
        val b = salida.toByteArray()
        assertTrue("$que: lo escrito (${b.size} bytes) no es un principio de lo que tocaba", b.size <= o.sale.size && b.contentEquals(o.sale.copyOf(b.size)))
        if (registros > 0) assertTrue("$que: solo hay ${b.size} bytes", b.size >= o.datosSalen + registros * o.registroSale)
    }

    private fun comparar(que: String, o: Operacion, vistos: List<Visto>, lanzada: Exception, enLosRegistros: Boolean) {
        assertEquals("$que, ${lanzada.javaClass.simpleName}", vistos[0], vistos[1])
        val v = vistos[0]
        // La única que se cambia: el fin inesperado al abrir un .sgenc, una vez leída la cabecera.
        val fin = if (lanzada is EOFException && enLosRegistros && o.nombre == "abrir .sgenc") Desenlace.Mal("CryptoFailure", GENERICO) else Desenlace.Mal(lanzada.javaClass.simpleName, lanzada.message)
        assertEquals("$que, ${lanzada.javaClass.simpleName}", fin, v.fin)
        assertEquals("$que: la misma excepción", fin == Desenlace.Mal(lanzada.javaClass.simpleName, lanzada.message), v.esLaDelFlujo)
        assertEquals("$que: ni se vacía ni se cierra nada", emptyList<Int>() to (0 to 0), v.vaciada to v.cerradas)
    }

    /** Firmar y verificar un archivo: solo leen, no cierran y dejan salir la excepción de la entrada. */
    @Test fun laFirmaDeUnArchivo() {
        val claro = datos(REGISTRO + 9)
        val firma = DeLa212.archivoFirmar(Entrada(claro), yo)
        val operaciones = listOf<Pair<String, (Lado, Entrada) -> Any?>>("firmar" to { l, e -> l.archivoFirmar(e, yo) }, "verificar" to { l, e -> l.archivoVerificar(e, firma) })
        for ((nombre, hacer) in operaciones) {
            for (l in Lado.LOS_DOS) {
                val e = Entrada(claro, trozo = 1000)
                assertTrue(nombre, desenlace { hacer(l, e) } is Desenlace.Bien)
                assertEquals("$nombre: no se cierra", 0, e.cerrada)
                for (excepcion in excepciones) for (en in listOf(0, REGISTRO, claro.size)) {
                    val lanzada = excepcion()
                    val rota = Entrada(claro, en, lanzada)
                    var salio: Exception? = null
                    try { hacer(l, rota) } catch (x: Exception) { salio = x }
                    assertTrue("$nombre, $lanzada en $en: $salio", salio === lanzada && rota.cerrada == 0)
                }
            }
        }
    }

    companion object {
        private const val REGISTRO = 64 * 1024
        private const val SELLADO = REGISTRO + 16

        /** Los registros del lote más grande que admite el plan de la parte 2 (V2 de la tarea 2.5): 1 MiB. */
        private const val LOTE = 16

        @BeforeClass @JvmStatic fun cargar() {
            Nucleo.cargar()
        }
    }
}
