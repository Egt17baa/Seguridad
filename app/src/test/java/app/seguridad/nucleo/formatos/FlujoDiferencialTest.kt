// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.KDF_NO_MEMORY_NOW
import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoException
import app.seguridad.nucleo.NucleoFormatos
import app.seguridad.nucleo.NucleoNativo
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Random
import java.util.concurrent.CancellationException

/**
 * 3.0, parte 2, tarea 2.5: `.sgenc` por lotes en Rust contra el código de la v2.1.2, en los bordes de los registros
 * y con varios fallos a la vez, y lo que dice el puente por sí mismo. [CaracterizacionTest] y [EfectosDeFlujoTest] siguen siendo la foto de antes.
 */
class FlujoDiferencialTest {
    private val clave = ByteArray(32) { (it * 7 + 1).toByte() }
    private val conClave = Secreto.Clave(clave)
    private val conContrasena = Secreto.Contrasena("contraseña de prueba 🔐")
    private val barata = Coste(64, 1, 2)
    private fun datos(n: Int) = ByteArray(n) { (it * 31 + it / 251).toByte() }

    /** Un archivo de la 2.1.2 con [n] bytes, y dónde empiezan sus registros. */
    private inner class Archivo(n: Int) {
        val claro = datos(n)
        val bytes = DeLa212.sgencCifrar(Entrada(claro), "a.txt", conClave, 1, barata, AleatorioFijo(4))
        val cabeza = bytes.copyOf(CABEZA)
        val registros = (CABEZA until bytes.size step SELLADO).map { bytes.copyOfRange(it, minOf(bytes.size, it + SELLADO)) }
        fun con(orden: List<ByteArray>) = orden.fold(cabeza) { a, b -> a + b }
    }

    /** Lo que da abrir [archivo] en los dos lados, que tiene que ser lo mismo, también lo escrito, y un principio de [claro]. */
    private fun abrir(que: String, archivo: ByteArray, claro: ByteArray? = null, entrada: () -> InputStream = { Entrada(archivo) }): Pair<Desenlace, ByteArray> {
        val (vieja, nueva) = listOf(DeLa212, Hoy).map { l -> Salida().let { s -> desenlace { l.sgencAbrir(entrada(), s, conClave) } to s } }
        assertEquals(que, vieja.first, nueva.first)
        assertEquals("$que: se vacía", vieja.second.vaciada, nueva.second.vaciada)
        val escrito = nueva.second.toByteArray()
        assertEquals("$que: cuánto se escribe", vieja.second.size(), escrito.size)
        assertTrue("$que: no es lo de la 2.1.2", escrito.contentEquals(vieja.second.toByteArray()))
        if (claro != null) assertTrue("$que: no son los datos", escrito.size <= claro.size && escrito.contentEquals(claro.copyOf(escrito.size)))
        return nueva.first to escrito
    }

    /** Falla, y con [registros] registros escritos. */
    private fun aMedias(que: String, claro: ByteArray, archivo: ByteArray, registros: Int, entrada: () -> InputStream = { Entrada(archivo) }) {
        val (fin, escrito) = abrir(que, archivo, claro, entrada)
        assertTrue("$que: $fin", fin is Desenlace.Mal)
        assertEquals(que, registros * REGISTRO, escrito.size)
    }

    @Test fun losLimites() {
        val foto = Foto(".sgenc, los límites")
        val todos = listOf(0, 1, REGISTRO - 1, REGISTRO, REGISTRO + 1, LOTE - 1, LOTE, LOTE + 1, LOTE + REGISTRO, 2 * LOTE, 2 * LOTE + REGISTRO + 1)
        for (alg in 1..6) for ((como, secreto) in listOf("clave" to conClave, "contraseña" to conContrasena)) {
            for (n in if (alg <= 2 && secreto == conClave) todos else listOf(0, LOTE, LOTE + 1)) {
                val claro = datos(n)
                val nombre = "algoritmo $alg con $como, $n bytes"
                val archivo = foto.escribe(nombre, listOf(16, 7), alg.toLong()) { l, azar -> l.sgencCifrar(Entrada(claro), "ñ.txt", secreto, alg, barata, azar) }
                for (l in Lado.LOS_DOS) {
                    val salida = Salida()
                    assertEquals(nombre, "ñ.txt", l.sgencAbrir(Entrada(archivo), salida, secreto))
                    assertTrue(nombre, salida.toByteArray().contentEquals(claro))
                }
            }
        }
    }

    @Test fun registrosCambiadosDeSitio() {
        val a = Archivo(9 * REGISTRO + 5)
        assertEquals(10, a.registros.size)
        for ((i, j) in listOf(0 to 1, 2 to 3, 3 to 4, 1 to 6, 4 to 5, 7 to 8, 0 to 8)) {
            val orden = a.registros.toMutableList().also { it[i] = a.registros[j]; it[j] = a.registros[i] }
            aMedias("$i y $j cambiados", a.claro, a.con(orden), i)
        }
        for (i in 0..9) {
            aMedias("sin el $i", a.claro, a.con(a.registros.filterIndexed { k, _ -> k != i }), minOf(i, 8)) // Sin el último, el 8 no lleva la marca.
            aMedias("tocado el $i", a.claro, a.bytes.con(CABEZA + i * SELLADO + 3 to a.bytes[CABEZA + i * SELLADO + 3] + 1), i)
        }
    }

    @Test fun cortadoEnCadaRegistro() {
        val a = Archivo(9 * REGISTRO + 5)
        for (i in 0..9) for (d in listOf(-1, 0, 1, 15, 16, 17)) {
            val n = CABEZA + i * SELLADO + d
            // En el borde justo, o antes, el registro anterior es el último: sin su marca, no abre.
            aMedias("cortado en el $i, $d", a.claro, a.bytes.copyOf(n), maxOf(0, if (d <= 0) i - 1 else i))
        }
    }

    @Test fun unRegistroDeMas() {
        for (n in listOf(REGISTRO + 5, 4 * REGISTRO, 5 * REGISTRO + 5)) {
            val a = Archivo(n)
            val ultimo = a.registros.last()
            for ((como, mas) in listOf("el último otra vez" to ultimo, "el primero" to a.registros[0], "un byte" to ByteArray(1), "una etiqueta" to ByteArray(16), "un registro a cero" to ByteArray(SELLADO))) {
                val (fin, _) = abrir("$n y $como", a.bytes + mas, a.claro)
                assertEquals("$n y $como", Desenlace.Mal("CryptoFailure", GENERICO), fin)
            }
        }
    }

    @Test fun elNombre() {
        val cabeza = Archivo(0).cabeza.copyOf(35)
        fun flujo() = nuevo { NucleoFormatos.flujoNuevoCifrar(cabeza, 1, null, clave, Lado.MONTON) }
        val roto = "61ff62eda08063c3".hexToByteArray()
        for ((que, b) in listOf(0, 1, 255, 1024).map { "$it bytes" to ByteArray(it) { 'n'.code.toByte() } } + ("UTF-8 roto" to roto)) {
            val id = flujo()
            val sellado = NucleoFormatos.flujoNombre(id, b)
            val datos = ByteArray(REGISTRO)
            val n = NucleoFormatos.flujoLote(id, "x".toByteArray(), 1, true, datos)
            NucleoFormatos.flujoSoltar(id)
            val archivo = cabeza + byteArrayOf((sellado.size shr 8).toByte(), sellado.size.toByte()) + sellado + datos.copyOf(n)
            val (fin, claro) = abrir(que, archivo)
            assertEquals(que, Desenlace.Bien(b.toString(Charsets.UTF_8)), fin)
            assertArrayEquals(que, "x".toByteArray(), claro)
            // Los bytes salen tal cual: leerlos como texto es de Kotlin.
            val abre = nuevo { NucleoFormatos.flujoNuevoAbrir(cabeza, 1, null, clave, Lado.MONTON) }
            assertArrayEquals(que, b, NucleoFormatos.flujoNombre(abre, sellado))
            NucleoFormatos.flujoSoltar(abre)
        }
        val id = flujo()
        assertEquals(Codigo.ARGUMENTO_INVALIDO, codigo { NucleoFormatos.flujoNombre(id, ByteArray(1025)) })
        NucleoFormatos.flujoSoltar(id)
    }

    @Test fun entradaALentos() {
        val claro = datos(LOTE + REGISTRO + 9)
        /** De 1 a 7 bytes por lectura. */
        fun aSorbos(b: ByteArray) = object : InputStream() {
            private val azar = Random(3)
            private var en = 0
            override fun read() = if (en == b.size) -1 else b[en++].toInt() and 0xFF
            override fun read(a: ByteArray, off: Int, len: Int): Int {
                if (en == b.size) return -1
                val n = minOf(len, 1 + azar.nextInt(7), b.size - en)
                b.copyInto(a, off, en, en + n)
                en += n
                return n
            }
        }
        val archivo = Foto(".sgenc a sorbos").escribe("cifrar", listOf(16, 7)) { l, azar -> l.sgencCifrar(aSorbos(claro), "a", conClave, 1, barata, azar) }
        val (fin, sale) = abrir("abrir", archivo) { aSorbos(archivo) }
        assertEquals(Desenlace.Bien("a"), fin)
        assertTrue(sale.contentEquals(claro))
    }

    /** La entrada falla en el borde de cada registro y dentro: el mismo error, y escrito lo mismo que con la 2.1.2. */
    @Test fun laEntradaFallaEnCadaBorde() {
        val a = Archivo(9 * REGISTRO + 5)
        for (i in 0..9) for (d in listOf(0, 1, 5)) {
            // El registro anterior solo sale si ya se había leído algo de este.
            val (vieja, nueva) = listOf(DeLa212, Hoy).map { l ->
                val s = Salida()
                val fin = desenlace { l.sgencCifrar(Entrada(a.claro, i * REGISTRO + d, IOException("fuera")), "a.txt", conClave, 1, barata, AleatorioFijo(4), s) }
                assertEquals(Desenlace.Mal("IOException", "fuera"), fin)
                s.toByteArray()
            }
            assertEquals("cifrar, $i, $d", vieja.size, nueva.size)
            assertTrue("cifrar, $i, $d", nueva.contentEquals(vieja) && nueva.contentEquals(a.bytes.copyOf(nueva.size)))
            aMedias("abrir, $i, $d", a.claro, a.bytes, if (d == 0) maxOf(0, i - 1) else i) { Entrada(a.bytes, CABEZA + i * SELLADO + d, IOException("fuera")) }
        }
    }

    /**
     * R23-1: con uno, dos y tres fallos a la vez, el mismo error y la misma salida a medias que la 2.1.2. Es la guarda de
     * `REGISTROS_POR_LLAMADA`: con más de uno, sale otro de los fallos y se escribe menos.
     */
    @Test fun unoDosYTresFallos() {
        val azar = Random(23)
        val archivos = listOf(5, REGISTRO, 3 * REGISTRO + 1, 5 * REGISTRO, 6 * REGISTRO + 9).map { Archivo(it) }
        val lanza = listOf<(String) -> Exception>(::IOException, ::EOFException, ::IllegalStateException, ::CancellationException)
        val distintos = java.util.TreeMap<String, Int>()
        val conFallo = IntArray(4)
        for (vuelta in 0 until 900) {
            val fallos = vuelta % 3 + 1
            val abre = vuelta % 2 == 0
            val a = archivos[azar.nextInt(archivos.size)]
            var entra = if (abre) a.bytes else a.claro
            var entradaFalla: Pair<Int, Exception>? = null
            var salidaFalla: Pair<Int, Exception>? = null
            var alVaciar: Exception? = null
            fun sitio(n: Int) = if (azar.nextBoolean()) azar.nextInt(n + 1) else (azar.nextInt(n / REGISTRO + 1) * (REGISTRO + 16) + azar.nextInt(80)).coerceAtMost(n)
            // Cuáles: al cifrar no hay registros que tocar.
            val cuales = (if (abre) listOf(0, 1, 2, 3, 4) else listOf(0, 1, 2)).shuffled(azar).take(fallos)
            for (c in cuales.sortedDescending()) when (c) {
                0 -> entradaFalla = sitio(entra.size) to lanza[azar.nextInt(4)]("la entrada")
                1 -> salidaFalla = sitio(if (abre) a.claro.size else a.bytes.size) to lanza[azar.nextInt(4)]("la salida")
                2 -> alVaciar = lanza[azar.nextInt(4)]("al vaciar")
                3 -> entra = azar.nextInt(CABEZA, entra.size).let { i -> entra.con(i to (entra[i].toInt() xor (1 shl azar.nextInt(8)))) }
                4 -> entra = if (azar.nextBoolean()) entra.copyOf(azar.nextInt(CABEZA, entra.size)) else entra + ByteArray(1 + azar.nextInt(2 * SELLADO))
            }
            val trozo = listOf(1000, 40_000, Int.MAX_VALUE)[azar.nextInt(3)]
            val (vieja, nueva) = listOf(DeLa212, Hoy).map { l ->
                val salida = object : Salida(salidaFalla?.first ?: Int.MAX_VALUE, salidaFalla?.second) {
                    override fun flush() { super.flush(); alVaciar?.let { throw it } }
                }
                val entrada = Entrada(entra, entradaFalla?.first ?: Int.MAX_VALUE, entradaFalla?.second, trozo)
                val fin = desenlace { if (abre) l.sgencAbrir(entrada, salida, conClave) else l.sgencCifrar(entrada, "a.txt", conClave, 1, barata, AleatorioFijo(4), salida) }
                assertEquals("no se cierra nada", 0 to 0, entrada.cerrada to salida.cerrada)
                Triple(fin, salida.toByteArray(), salida.vaciada)
            }
            if (vieja.first is Desenlace.Mal) conFallo[fallos]++
            if (vieja.first != nueva.first || vieja.third != nueva.third) distintos.merge("$fallos fallos: otro error", 1, Int::plus)
            if (!vieja.second.contentEquals(nueva.second)) distintos.merge("$fallos fallos: otra salida a medias", 1, Int::plus)
        }
        assertEquals("frente a la 2.1.2", emptyMap<String, Int>(), distintos)
        assertTrue("fallan de verdad: ${conFallo.toList()}", conFallo.drop(1).all { it > 200 })
    }

    /**
     * R18-2, condición 3: la salida falla en el borde de cada registro, al vaciarla o al cerrarla, con el `use` y el búfer de quien
     * llama («Cifrar archivo»). Sale lo mismo que con la 2.1.2: un archivo incompleto nunca acaba bien.
     */
    @Test fun laSalidaFallaEnCadaBordeAlVaciarOAlCerrar() {
        class Disco(val hasta: Int, val alVaciar: Boolean, val alCerrar: Boolean) : OutputStream() {
            var escritos = 0
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            override fun write(b: ByteArray, off: Int, len: Int) {
                if (escritos + len > hasta) throw IOException("sin sitio")
                escritos += len
            }
            override fun flush() { if (alVaciar) throw IOException("al vaciar") }
            override fun close() { if (alCerrar) throw IOException("al cerrar") }
        }
        val a = Archivo(9 * REGISTRO + 5)
        fun cifrar(l: Lado, d: Disco) = desenlace {
            d.buffered().use { b -> l.sgencCifrar(Entrada(a.claro), "a.txt", conClave, 1, barata, AleatorioFijo(4), hacia(b)) }
            "Archivo cifrado y guardado."
        }
        fun abrir(l: Lado, d: Disco) = desenlace { d.buffered().use { b -> l.sgencAbrir(Entrada(a.bytes), hacia(b), conClave) } }
        val bordes = (0..9).flatMap { i -> listOf(-1, 0, 1).map { it to i } }
        val discos = bordes.flatMap { (d, i) -> listOf(CABEZA + i * SELLADO + d to i * REGISTRO + d) } + (a.bytes.size - 1 to a.claro.size - 1)
        for ((nombre, hacer, cual) in listOf(
            Triple("cifrar", ::cifrar, { p: Pair<Int, Int> -> p.first }),
            Triple("abrir", ::abrir, { p: Pair<Int, Int> -> p.second }),
        )) {
            for (d in discos) {
                val hasta = maxOf(0, cual(d))
                val (vieja, nueva) = Lado.LOS_DOS.map { hacer(it, Disco(hasta, false, false)) }
                assertEquals("$nombre, sitio para $hasta", vieja, nueva)
                assertEquals("$nombre, sitio para $hasta", Desenlace.Mal("IOException", "sin sitio"), nueva)
            }
            for ((vaciar, cerrar) in listOf(true to false, false to true, true to true)) {
                val (vieja, nueva) = Lado.LOS_DOS.map { hacer(it, Disco(Int.MAX_VALUE, vaciar, cerrar)) }
                assertEquals("$nombre, $vaciar, $cerrar", vieja, nueva)
                assertTrue("$nombre: $nueva", nueva is Desenlace.Mal)
            }
            val (vieja, nueva) = Lado.LOS_DOS.map { hacer(it, Disco(Int.MAX_VALUE, false, false)) }
            assertEquals(vieja, nueva)
            assertTrue("$nombre: $nueva", nueva is Desenlace.Bien)
        }
    }

    /** Una [Salida] que lo pasa todo a [otra], con su `flush`. */
    private fun hacia(otra: OutputStream) = object : Salida() {
        override fun write(b: ByteArray, off: Int, len: Int) = otra.write(b, off, len)
        override fun flush() = otra.flush()
    }

    /**
     * El límite de una cancelación: los flujos se miran entre registros, así que lo más que se trabaja sin mirar es uno. La
     * que lanza un flujo sale ella misma, sin nada más leído ni escrito.
     */
    @Test fun unaCancelacionEsperaUnRegistroComoMucho() {
        val a = Archivo(9 * REGISTRO + 5)
        for (tras in 0..12) for (alEntrar in listOf(true, false)) for (abre in listOf(true, false)) {
            val lanzada = CancellationException("cancelado")
            var pasos = 0
            var mayor = 0
            fun paso(len: Int) {
                assertTrue("sigue tras la cancelación", pasos <= tras)
                if (pasos++ == tras) throw lanzada
                mayor = maxOf(mayor, len)
            }
            val entrada = object : InputStream() {
                private val de = Entrada(if (abre) a.bytes else a.claro, trozo = Int.MAX_VALUE)
                override fun read() = de.read()
                override fun read(b: ByteArray, off: Int, len: Int): Int { if (alEntrar) paso(len); return de.read(b, off, len) }
            }
            val salida = object : Salida() {
                override fun write(b: ByteArray, off: Int, len: Int) { if (!alEntrar) paso(len) }
            }
            var salio: Throwable? = null
            try {
                if (abre) Hoy.sgencAbrir(entrada, salida, conClave) else Hoy.sgencCifrar(entrada, "a.txt", conClave, 1, barata, AleatorioFijo(4), salida)
            } catch (e: CancellationException) {
                salio = e
            }
            if (pasos > tras) assertTrue("sale ella misma", salio === lanzada) else assertEquals(null, salio)
            assertTrue("$mayor bytes de una vez", mayor <= SELLADO)
        }
    }

    // --- El puente ---

    private fun codigo(f: () -> Any?): Codigo? = try {
        val _ = f()
        null
    } catch (e: NucleoException) {
        e.codigo
    }

    private fun nuevo(f: () -> Long): Long = f().also { assertTrue("un número", it > 0) }

    @Test fun soltarEsSeguro() {
        val cabeza = Archivo(0).cabeza.copyOf(35)
        val id = nuevo { NucleoFormatos.flujoNuevoCifrar(cabeza, 1, null, clave, Lado.MONTON) }
        NucleoFormatos.flujoSoltar(id)
        assertEquals(Codigo.ARGUMENTO_INVALIDO, codigo { NucleoFormatos.flujoNombre(id, ByteArray(1)) })
        for (otro in listOf(id, 0L, -1L, Long.MAX_VALUE, Long.MIN_VALUE)) {
            NucleoFormatos.flujoSoltar(otro)
            assertEquals(Codigo.ARGUMENTO_INVALIDO, codigo { NucleoFormatos.flujoLote(otro, ByteArray(1), 1, true, ByteArray(100)) })
        }
        // Ni lo que acaba bien ni lo que falla deja un flujo: caben 64, y esto son muchos más.
        val a = Archivo(3)
        repeat(100) {
            assertTrue(desenlace { Hoy.sgencCifrar(Entrada(a.claro), "a", conClave, 1, barata, AleatorioFijo(1), Salida(it % 70, IOException("x"))) } is Desenlace.Mal)
            assertTrue(desenlace { Hoy.sgencAbrir(Entrada(a.bytes.copyOf(36 + it % 20)), Salida(), conClave) } is Desenlace.Mal)
            assertTrue(desenlace { Hoy.sgencAbrir(Entrada(a.bytes), Salida(), conClave) } is Desenlace.Bien)
        }
    }

    /** Tras un fallo el flujo no hace nada más, y el array de la salida no ha cambiado, tampoco con registros buenos delante. */
    @Test fun falloAMitad() {
        val a = Archivo(3 * REGISTRO + 5)
        val id = nuevo { NucleoFormatos.flujoNuevoAbrir(a.cabeza.copyOf(35), 1, null, clave, Lado.MONTON) }
        NucleoFormatos.flujoNombre(id, a.cabeza.copyOfRange(37, CABEZA))
        val todo = a.bytes.copyOfRange(CABEZA, a.bytes.size)
        val malo = todo.con(2 * SELLADO + 1 to todo[2 * SELLADO + 1] + 1)
        val salida = ByteArray(LOTE) { 9 }
        assertEquals(Codigo.AUTENTICACION, codigo { NucleoFormatos.flujoLote(id, malo, malo.size, true, salida) })
        assertTrue("la salida no cambia", salida.all { it == 9.toByte() })
        assertEquals(Codigo.ARGUMENTO_INVALIDO, codigo { NucleoFormatos.flujoLote(id, todo, todo.size, true, salida) })
        NucleoFormatos.flujoSoltar(id)
        // En el mismo array, la entrada se queda como estaba.
        val otro = nuevo { NucleoFormatos.flujoNuevoAbrir(a.cabeza.copyOf(35), 1, null, clave, Lado.MONTON) }
        NucleoFormatos.flujoNombre(otro, a.cabeza.copyOfRange(37, CABEZA))
        val mismo = malo.copyOf()
        assertEquals(Codigo.AUTENTICACION, codigo { NucleoFormatos.flujoLote(otro, mismo, mismo.size, true, mismo) })
        assertTrue(mismo.contentEquals(malo))
        NucleoFormatos.flujoSoltar(otro)
    }

    @Test fun argumentosQueNoValen() {
        val cabeza = Archivo(0).cabeza.copyOf(35)
        val invalido = Codigo.ARGUMENTO_INVALIDO
        val pw = "a".toCharArray()
        for ((que, crear) in listOf<Pair<String, (ByteArray, Int, CharArray?, ByteArray?) -> Long>>(
            "cifrar" to { c, t, p, k -> NucleoFormatos.flujoNuevoCifrar(c, t, p, k, Lado.MONTON) },
            "abrir" to { c, t, p, k -> NucleoFormatos.flujoNuevoAbrir(c, t, p, k, Lado.MONTON) },
        )) {
            val casos = mapOf(
                "34 bytes" to codigo { crear(cabeza.copyOf(34), 1, null, clave) }, "36 bytes" to codigo { crear(cabeza + 0, 1, null, clave) },
                "tipo 2" to codigo { crear(cabeza, 2, pw, clave) }, "sin contraseña" to codigo { crear(cabeza, 0, null, clave) },
                "sin clave" to codigo { crear(cabeza, 1, pw, null) }, "clave de 31" to codigo { crear(cabeza, 1, null, ByteArray(31)) },
            )
            assertEquals(que, casos.mapValues { invalido }, casos)
            assertEquals(que, Codigo.PIDE_CLAVE, codigo { crear(cabeza, 0, pw, null) })
            assertEquals(que, Codigo.FORMATO_OTRO_TIPO, codigo { crear(cabeza.con(3 to 1), 1, null, clave) })
        }
        /** Un flujo nuevo, ya en los datos, para cada caso: tras el fallo no vale. */
        fun lote(largo: Int, ultimo: Boolean, entrada: Int = largo, salida: Int = 5 * SELLADO, nombre: Boolean = true): Codigo? {
            val id = nuevo { NucleoFormatos.flujoNuevoCifrar(cabeza, 1, null, clave, Lado.MONTON) }
            try {
                if (nombre) NucleoFormatos.flujoNombre(id, ByteArray(0))
                return codigo { NucleoFormatos.flujoLote(id, ByteArray(entrada), largo, ultimo, ByteArray(salida)) }
            } finally {
                NucleoFormatos.flujoSoltar(id)
            }
        }
        val casos = mapOf(
            "largo negativo" to lote(-1, true, entrada = 1), "más que la entrada" to lote(2, true, entrada = 1), "sin sitio" to lote(1, true, salida = 16),
            "no es entero" to lote(REGISTRO + 1, false), "vacío y no es el último" to lote(0, false), "más de 16" to lote(17 * REGISTRO, false, salida = 18 * SELLADO),
            "sin el nombre" to lote(1, true, nombre = false),
        )
        assertEquals(casos.mapValues { invalido }, casos)
        assertEquals(null, lote(1, true, salida = 17))
        assertEquals(null, lote(16 * REGISTRO, false, salida = 16 * SELLADO))
        // El nombre dos veces, y algo tras el último.
        val id = nuevo { NucleoFormatos.flujoNuevoCifrar(cabeza, 1, null, clave, Lado.MONTON) }
        NucleoFormatos.flujoNombre(id, ByteArray(0))
        NucleoFormatos.flujoLote(id, ByteArray(0), 0, true, ByteArray(16))
        assertEquals(invalido, codigo { NucleoFormatos.flujoLote(id, ByteArray(0), 0, true, ByteArray(16)) })
        assertEquals(invalido, codigo { NucleoFormatos.flujoNombre(id, ByteArray(0)) })
        NucleoFormatos.flujoSoltar(id)
    }

    /** Cada reserva que falla dice lo suyo, no deja un flujo y no escribe más de lo que tocaba. */
    @Test fun sinMemoria() {
        fun cada(f: () -> Unit): List<String> = buildList {
            for (n in 1..40) {
                try {
                    NucleoNativo.probarReservaFalla(n)
                    f()
                    return@buildList
                } catch (e: CryptoFailure) {
                    add(e.message!!)
                } catch (_: OutOfMemoryError) {
                    add("OutOfMemoryError")
                } finally {
                    NucleoNativo.probarReservaFalla(0)
                }
            }
            throw AssertionError("más de 40 reservas")
        }
        val claro = datos(LOTE + 5)
        for ((secreto, derivando) in listOf(conClave to 0, conContrasena to 3)) {
            val archivo = DeLa212.sgencCifrar(Entrada(claro), "a.txt", secreto, 1, barata, AleatorioFijo(1))
            for ((que, f) in listOf<Pair<String, () -> Unit>>(
                "cifrar" to { Hoy.sgencCifrar(Entrada(claro), "a.txt", secreto, 1, barata, AleatorioFijo(1)) },
                "abrir" to { Hoy.sgencAbrir(Entrada(archivo), Salida(), secreto) },
            )) {
                val vistos = cada(f)
                assertEquals("$que: la derivación", List(derivando) { KDF_NO_MEMORY_NOW }, vistos.take(derivando))
                assertTrue("$que: $vistos", vistos.drop(derivando).let { r -> r.size in 5..20 && r.all { it == "OutOfMemoryError" } })
            }
        }
    }

    companion object {
        private const val REGISTRO = 64 * 1024
        private const val SELLADO = REGISTRO + 16

        /** Cuatro registros: el puente los admite en una llamada, aunque la app los pase de uno en uno. */
        private const val LOTE = 4 * REGISTRO

        /** La cabecera, el largo del nombre y «a.txt» sellado con AES. */
        private const val CABEZA = 35 + 2 + 5 + 16

        @BeforeClass @JvmStatic fun cargar() {
            assertTrue(Nucleo.cargar())
        }
    }
}
