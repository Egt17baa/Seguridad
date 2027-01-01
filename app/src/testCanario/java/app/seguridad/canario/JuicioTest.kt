// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.canario

import app.seguridad.nucleo.NucleoHilos
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0, parte 3, tarea 3.4: qué da por bueno el recorrido del canario. Se ejecuta con `:app:testCanarioUnitTest`. */
private const val FIN = "leido 9 0 0 0 0\n"

class JuicioTest {
    private fun informe(vararg lineas: String) = leerInforme((lineas.toList() + "leido 4096 0 0 7 0").joinToString("\n", postfix = "\n").toByteArray())
    private val dos = parejas(intArrayOf(3, 1, 3, 2))

    @Test
    fun cadaAgujaTieneSuNumero() {
        assertEquals(AGUJAS.size, AGUJAS.map { it.numero }.toSet().size)
        assertEquals(AGUJAS.size, AGUJAS.map { it.nombre }.toSet().size)
        assertEquals(listOf(1, 2), listOf(KEK.numero, CLAVE_DE_LOS_DATOS.numero))
        // Dos entradas enteras, el secreto del 2FA de la primera, en texto y en bytes, y la identidad no se enseñan nunca.
        assertEquals(2 * Campo.entries.size + 2 + 2, AGUJAS.count { it.clase == Clase.NUNCA_MOSTRADA })
        assertEquals(listOf(Campo.SECRETO_2FA, Campo.BYTES_2FA), Campo.entries.filter { aguja(0, it).clase != Clase.MOSTRADA })
        assertEquals(setOf(KEK, CLAVE_DE_LOS_DATOS, MAESTRA, CLAVE_DEL_ADJUNTO, CLAVE_DEL_ADJUNTO_64), AGUJAS.filter { it.clase == Clase.CLAVE }.toSet())
        assertEquals(listOf(9, 40), AGUJAS.filter { it.clase == Clase.TESTIGO }.map { it.numero })
    }

    @Test
    fun sinSuFinalUnInformeNoVale() {
        val i = informe("3 1 n scudo:primary v 0 2", "3 2 p principal - 1 1")
        assertEquals(Hallazgo(3, 1, 'n', "scudo:primary", 'v', false, 2), i.hallazgos[0])
        assertEquals(listOf(4096L, 0L, 0L, 7L), listOf(i.leido, i.sinLeer, i.idos, i.sucesos))
        for (malo in listOf(
            "", "3 1 n x v 0 2\n", "leido 0 0 0 0 0\n", "leido 9 0 0\n", "leido 9 0 0 0 2\n", "3 1 q x v 0 2\n$FIN", "3 1 n x v 0\n$FIN", "3 4 n x v 0 2\n$FIN",
            // B-3: una aguja que nadie ha puesto en la lista.
            "18 1 n x v 0 2\n$FIN", "0 1 n x v 0 2\n$FIN", "3 1 n x v 3 2\n$FIN",
        )) {
            assertThrows(malo, IllegalArgumentException::class.java) { leerInforme(malo.toByteArray()) }
        }
        assertEquals(listOf(3 to 1), parejas(intArrayOf(3, 1)))
        for (malos in listOf(intArrayOf(3), intArrayOf(3, 1, 18, 0), intArrayOf(0, 0))) assertThrows(IllegalArgumentException::class.java) { parejas(malos) }
    }

    /** Lo que no se ha podido leer se dice, y dónde: ahí no se sabe si hay algo. */
    @Test
    fun loQueNoSeLeeSeDice() {
        val i = leerInforme("3 1 n x v 0 2\nsinleer goldfish 8192\nsinleer - 1024\nleido 4096 9216 3072 7 0\n".toByteArray())
        assertEquals(listOf("goldfish" to 8192L, "-" to 1024L), i.zonasSinLeer)
        assertEquals("Paso: nativas 2. Leídos 4 KiB; sin poder leer, 9 KiB (goldfish, 8 KiB; -, 1 KiB); ya no estaban, 3 KiB; el núcleo ha dado y soltado 7 bloques.", lineas("Paso", i)[0])
        // Las partes tienen que sumar el total.
        assertThrows(IllegalArgumentException::class.java) { leerInforme("sinleer x 1\nleido 4096 2 0 7 0\n".toByteArray()) }
    }

    @Test
    fun unaAgujaSinApuntarSeDice() {
        val todas = AGUJAS.map { it.numero to 0 }
        assertEquals(emptyList<Aguja>(), agujasQueFaltan(todas))
        assertEquals(listOf(KEK), agujasQueFaltan(todas.filter { it.first != 1 }))
        assertEquals(AGUJAS, agujasQueFaltan(emptyList()))
    }

    /** El control tiene que ser de esa forma, en esa zona, y ser un control: una fuga no lo suple. */
    @Test
    fun cadaPatronTieneSuControl() {
        fun faltan(sitio: Sitio, vararg lineas: String) = controlesQueFaltan(dos, informe(*lineas), sitio)
        assertEquals(emptyList<Any>(), faltan(Sitio.BLOQUE, "3 1 n x v 1 1", "3 2 n x v 1 1"))
        assertEquals(listOf(3 to 2), faltan(Sitio.BLOQUE, "3 1 n x v 1 1", "3 2 n x v 0 1"))
        assertEquals(listOf(3 to 2), faltan(Sitio.BLOQUE, "3 1 n x v 1 1", "3 2 p x v 1 1"))
        // Visto y sin saber de quién es, o de uno ya soltado, no vale: el anillo no atribuye.
        assertEquals(dos, faltan(Sitio.BLOQUE, "3 1 n x - 1 1", "3 2 n x s 1 1"))
        // Cada pila, la suya.
        assertEquals(emptyList<Any>(), faltan(Sitio.PILA, "3 1 p canario - 1 1", "3 2 p canario - 1 1"))
        assertEquals(dos, faltan(Sitio.PILA, "3 1 p principal - 1 1", "3 2 p principal - 1 1"))
        assertEquals(emptyList<Any>(), faltan(Sitio.PILA_PRINCIPAL, "3 1 p principal - 1 1", "3 2 p principal - 1 1"))
        assertEquals(dos, faltan(Sitio.PILA_PRINCIPAL, "3 1 p canario - 1 1", "3 2 p desconocido - 1 1"))
        assertEquals(emptyList<Any>(), faltan(Sitio.JAVA, "3 1 j x - 1 1", "3 2 j y - 1 1"))
        assertEquals(dos, faltan(Sitio.JAVA))
    }

    /** Lo que no se ha mirado no puede dar un verde. */
    @Test
    fun laCobertura() {
        fun de(cuerpo: String) = sinCubrir("tras abrir", leerInforme(cuerpo.toByteArray()))
        assertEquals(emptyList<String>(), de("sinleer goldfish_address_space 8192\nleido 9 8192 4096 7 0\n"))
        assertEquals(listOf("tras abrir: sin leer scudo:primary, 8 KiB"), de("sinleer goldfish_address_space 1024\nsinleer scudo:primary 8192\nleido 9 9216 0 7 0\n"))
        // Por su nombre exacto.
        for (otra in listOf("goldfish_address_space_b", "goldfish", "-")) assertEquals(otra, 1, de("sinleer $otra 4096\nleido 9 4096 0 7 0\n").size)
        assertEquals(listOf("tras abrir: el anillo del asignador se ha desbordado"), de("leido 9 0 0 7 1\n"))
    }

    /** R68-2: qué es un fallo con la bóveda bloqueada. 1 es la KEK, 7 la semilla, 9 el testigo y 40 el de la ficha; 10 es el título de la entrada 1, 12 la contraseña de la entrada 1 y 16 su 2FA; 22 es de la 2. */
    @Test
    fun loQueSobraBloqueada() {
        fun sobra(vararg lineas: String) = sobraBloqueada("tras copiar", informe(*lineas))
        assertEquals(emptyList<String>(), sobra())
        for (nada in listOf("1", "3", "5", "6", "7", "16", "17", "22")) for (sitio in listOf("n x v", "n x s", "n x -", "p y -")) {
            assertEquals("$nada $sitio", 1, sobra("9 0 n x - 0 9", "40 0 n x - 0 9", "$nada 0 $sitio 0 1").size)
        }
        // Lo mostrado: tantas como el testigo, sí; una más, no. En una pila o en un bloque vivo, nunca.
        assertEquals(emptyList<String>(), sobra("9 2 n x - 0 2", "10 2 n x - 0 1", "10 2 n x s 0 1", "40 2 n x - 0 1", "12 2 n x - 0 1", "4 2 n x s 0 1"))
        assertEquals(
            listOf("tras copiar, mostrado y con más copias que su testigo: título de la entrada 1 3 en UTF-16, y su testigo 2"),
            sobra("9 2 n x - 0 2", "10 2 n x - 0 2", "10 2 n x s 0 1"),
        )
        assertEquals(1, sobra("12 2 n x - 0 1").size)
        // N-1: por forma. Las mismas copias en total, con una en una forma que el testigo no deja, son un fallo.
        assertEquals(
            listOf("tras copiar, mostrado y con más copias que su testigo: contraseña de la entrada 1 1 en UTF-8, y su testigo 0"),
            sobra("9 2 n x - 0 2", "40 2 n x - 0 2", "12 2 n x - 0 1", "12 1 n x - 0 1"),
        )
        // Lo que solo sale en la ficha se compara con el testigo que solo sale ahí; el título y el usuario, con el otro.
        assertEquals(1, sobra("9 2 n x - 0 2", "40 2 n x - 0 1", "12 2 n x - 0 2").size)
        assertEquals(1, sobra("9 2 n x - 0 1", "40 2 n x - 0 2", "11 2 n x - 0 2").size)
        assertEquals(listOf("tras copiar, mostrado y en una pila: 1 (contraseña de la entrada 1 1)"), sobra("40 2 n x - 0 9", "12 2 p x - 0 1"))
        assertEquals(listOf("tras copiar, mostrado y en un bloque vivo del núcleo: 1 (contraseña de la entrada 1 1)"), sobra("40 2 n x - 0 9", "12 2 n x v 0 1"))
        // Ni los controles, ni Java, que se juzga en su volcado.
        assertEquals(emptyList<String>(), sobra("1 0 n x v 1 1", "1 0 j x - 0 1"))
        assertEquals(3, enBloquesSoltados(informe("12 2 n x s 0 3", "12 2 n x - 0 4", "9 2 n x s 0 5", "1 0 n x s 0 6")))
    }

    /** R76: las del portapapeles se cuentan aparte solo si lo cumplen todo. 12 es la contraseña copiada. */
    @Test
    fun loQueDejaElPortapapeles() {
        val sinCopiar = informe("12 1 j x - 0 1", "12 2 n x - 0 1")
        fun aparte(antes: Informe?, vararg lineas: String) = informe(*lineas).let { i -> delPortapapeles(i, antes) to sobraBloqueada("tras copiar", i, antes) }
        val nada = emptyList<String>()
        assertEquals(1 to nada, aparte(sinCopiar, "12 1 n x - 2 1"))
        assertEquals("y en un bloque que el núcleo ya soltó, que lo ha escrito otro", 3 to nada, aparte(sinCopiar, "12 1 n x - 2 1", "12 1 n x s 2 2"))
        fun esFallo(que: String, antes: Informe?, linea: String) {
            val (cuantas, sobra) = aparte(antes, linea)
            assertEquals(que, 0, cuantas)
            assertEquals("$que: $sobra", 1, sobra.size)
        }
        // 1: otro campo mostrado, una entrada nunca mostrada, una clave, u otra forma.
        for (otra in listOf("10", "13", "15", "4", "22", "3")) esFallo("la aguja $otra", sinCopiar, "$otra 1 n x - 2 1")
        for (forma in listOf(0, 2, 3)) esFallo("la forma $forma", sinCopiar, "12 $forma n x - 2 1")
        // 2: ya había alguna, en cualquier sitio que no sea Java, o no se ha copiado nada.
        for (ya in listOf("n x - 0", "n x - 2", "n x v 0", "p x - 0")) esFallo("antes, $ya", informe("12 1 $ya 1"), "12 1 n x - 2 1")
        esFallo("sin copiar", null, "12 1 n x - 2 1")
        // 3: en una pila o en un bloque vivo.
        esFallo("en una pila", sinCopiar, "12 1 p x - 2 1")
        esFallo("en un bloque vivo", sinCopiar, "12 1 n x v 2 1")
        // 4: sin lo que la rodea.
        esFallo("sin marca", sinCopiar, "12 1 n x - 0 1")
        // Una buena no tapa a una mala, y se dice cuántas son las malas.
        val conUnaMala = 1 to listOf("tras copiar, mostrado y con más copias que su testigo: contraseña de la entrada 1 2 en UTF-8, y su testigo 0")
        assertEquals(conUnaMala, aparte(sinCopiar, "12 1 n x - 2 1", "12 1 n x - 0 2"))
        // Ni perdona la de otro campo.
        for (otra in listOf("10", "13", "4")) assertEquals(otra, 1, aparte(sinCopiar, "12 1 n x - 2 1", "$otra 1 n x - 0 1").second.size)
        assertTrue("  contraseña de la entrada 1: nativas 1 (x, UTF-8, con lo que rodea a un Parcel de ClipData); nativas 2 (x, UTF-8)" in lineas("Paso", informe("12 1 n x - 2 1", "12 1 n x - 0 2")))
    }

    /** El control: el testigo, en UTF-8, en la memoria nativa, fuera de los bloques vivos y con la marca. */
    @Test
    fun elControlDelParcel() {
        assertEquals(emptyList<String>(), controlDelParcel(informe("9 1 n x - 2 1")))
        assertEquals(emptyList<String>(), controlDelParcel(informe("9 1 n x s 2 1", "9 1 n x - 0 1")))
        for (mala in listOf("9 1 n x - 0 1", "9 1 n x - 1 1", "9 2 n x - 2 1", "9 1 p x - 2 1", "9 1 n x v 2 1", "12 1 n x - 2 1", "40 1 n x - 2 1")) {
            assertEquals(mala, 1, controlDelParcel(informe(mala)).size)
        }
    }

    /** R68-3: las cuatro, y no más, no pueden quedar en el montón de Java. La del adjunto en Base64 es del otro veredicto (R70, B2), con lo nunca mostrado. */
    @Test
    fun lasClavesEnJava() {
        assertEquals(setOf(1, 2, 3, 5), CLAVES_EN_JAVA.map { it.numero }.toSet())
        val i = informe("3 2 h hprof - 0 1", "5 0 h hprof - 0 2", "6 1 h hprof - 0 4", "12 1 h hprof - 0 7", "1 0 j x - 0 8")
        assertEquals("el volcado: 3 (contraseña maestra 1, clave del adjunto, en bytes 2)", contadas("el volcado", i, "h") { it in CLAVES_EN_JAVA })
        assertEquals("el volcado: 4 (clave del adjunto, en Base64 4)", contadas("el volcado", i, "h", cuales = ::esDelVeredictoJava))
        assertEquals(AGUJAS.filter { it.clase == Clase.NUNCA_MOSTRADA } + CLAVE_DEL_ADJUNTO_64, AGUJAS.filter(::esDelVeredictoJava).sortedBy { it == CLAVE_DEL_ADJUNTO_64 })
    }

    /** R79: cuenta lo que haya en cualquiera de los dos volcados, y dice en cuál. */
    @Test
    fun losDosVolcadosDeJava() {
        val limpio = informe("12 1 h hprof - 0 7", "5 0 h hprof - 0 1", "22 1 h hprof - 1 1")
        val sucio = informe("22 1 h hprof - 0 1", "8 1 h hprof - 0 2")
        fun sobra(alAbrir: Informe, alFinal: Informe) = sobraEnJava(listOf("tras solo abrir" to alAbrir, "al final" to alFinal))
        assertEquals(emptyList<String>(), sobra(limpio, limpio))
        assertEquals(listOf("en el volcado, tras solo abrir: 3 (semilla de la identidad, en Base64 2, contraseña de la entrada 2 1)"), sobra(sucio, limpio))
        assertEquals(1, sobra(limpio, sucio).single().count { it == ':' })
        assertTrue(sobra(limpio, sucio).single().startsWith("en el volcado, al final: 3 "))
        assertEquals(2, sobra(sucio, sucio).size)
        // Las claves, igual: en cualquiera de los dos.
        fun claves(alAbrir: Informe, alFinal: Informe) = sobraEnJava(listOf("tras solo abrir" to alAbrir, "al final" to alFinal)) { it in CLAVES_EN_JAVA }
        assertEquals(emptyList<String>(), claves(sucio, sucio))
        assertEquals(listOf("en el volcado, tras solo abrir: 1 (clave del adjunto, en bytes 1)"), claves(limpio, sucio))
        assertEquals(listOf("en el volcado, al final: 1 (clave del adjunto, en bytes 1)"), claves(sucio, limpio))
    }

    /** Con reservas, el recorrido no da un resultado. Que `core/Json.kt` las quite lo mira JsonTest. */
    @Test
    fun conReservasNoHayResultado() {
        assertEquals("Reservas de kotlinx.serialization: ninguna.", sinReservas(0))
        for (tope in listOf(1, 2 * 1024 * 1024)) assertThrows(IllegalStateException::class.java) { sinReservas(tope) }
    }

    @Test
    fun leerMasVecesNoPuedeSubirLaCuenta() {
        val antes = informe("7 0 n x - 0 2", "7 0 j y - 0 1", "3 1 n x - 0 1")
        assertEquals(emptyList<String>(), contamina(antes, informe("7 0 n x - 0 1", "7 0 n z s 0 1", "3 1 n x - 0 9")))
        // Que baje en un sitio no tapa que suba en otro.
        assertEquals(listOf("semilla de la identidad, en bytes, pilas: de 0 a 1"), contamina(antes, informe("7 0 p x - 0 1")))
        assertEquals(1, contamina(antes, informe("7 0 j y - 0 2")).size)
    }

    /** Sin copias de un testigo, comparar con él no dice nada. */
    @Test
    fun losTestigosTienenQueVerse() {
        assertEquals(emptyList<String>(), testigosSinRastro(informe("9 2 n x - 0 1", "40 2 n x s 0 1")))
        assertEquals(listOf("el texto testigo de la ficha no deja ninguna copia"), testigosSinRastro(informe("9 2 n x - 0 1", "40 2 j x - 0 1")))
        assertEquals(2, testigosSinRastro(informe()).size)
    }

    @Test
    fun losVeredictos() {
        val i = informe("3 1 n x v 0 2", "20 1 n x v 0 3", "20 1 h hprof - 0 4", "10 1 h hprof - 0 5", "3 1 n x v 1 6")
        assertEquals("al bloquear: 5 (contraseña maestra 2, título de la entrada 2 3)", contadas("al bloquear", i, "np") { true })
        assertEquals("el volcado: 4 (título de la entrada 2 4)", contadas("el volcado", i, "h") { it.clase == Clase.NUNCA_MOSTRADA })
        assertEquals(null, contadas("al bloquear", informe("3 1 n x v 1 6", "3 1 j x - 0 6"), "np") { true })
        assertEquals("VEREDICTO java: BIEN", veredicto("java", emptyList()))
        assertEquals("VEREDICTO java: MAL. a; b", veredicto("java", listOf("a", "b")))
        val texto = lineas("Paso 1", i)
        assertEquals("Paso 1: nativas 5, volcado de Java 9. Leídos 4 KiB; sin poder leer, 0 KiB; ya no estaban, 0 KiB; el núcleo ha dado y soltado 7 bloques.", texto[0])
        assertTrue(texto.toString(), "  contraseña maestra: nativas 2 (x, UTF-8, bloque vivo del núcleo)" in texto)
        // Cada forma, por su lado.
        assertTrue("  KEK: nativas 1 (x, bytes); nativas 2 (x, UTF-16); nativas 4 (x, Latin-1)" in lineas("Paso", informe("1 0 n x - 0 1", "1 2 n x - 0 2", "1 3 n x - 0 4")))
        // N-5: una pila no es un bloque del núcleo, diga lo que diga el anillo de su dirección.
        assertTrue("  KEK: pilas 3 (y, bytes)" in lineas("Paso", informe("1 0 p y s 0 1", "1 0 p y - 0 2")))
    }

    /** Tarea 3.12: la pila se ha borrado siempre que hacía falta, y solo en los hilos de la lista. */
    @Test
    fun laPilaSeBorraEnLosHilosDeLaLista() {
        assertEquals(setOf("DefaultDispatch", "clavero-nucleo-", "canario", "recorrido"), HILOS_QUE_BORRAN)
        val deLaBoveda = runBlocking(NucleoHilos.sesion) { Thread.currentThread().name }
        assertEquals("con los 15 caracteres de Linux", DE_LA_BOVEDA, deLaBoveda.take(15))
        fun juzga(texto: String) = sinBorrar(leerBorrados(texto.toByteArray()))
        assertEquals(emptyList<String>(), juzga("0\nDefaultDispatch 7\nclavero-nucleo- 3\ncanario 2\nrecorrido 1\n"))
        assertEquals(listOf("la zona no cabía 2 veces"), juzga("2\nDefaultDispatch 7\n"))
        assertEquals(listOf("la app no ha borrado la pila ninguna vez"), juzga("0\ncanario 7\n"))
        assertEquals(listOf("se ha borrado en un hilo que no está en la lista: principal"), juzga("0\nDefaultDispatch 7\nprincipal 1\n"))
        assertEquals(listOf("se ha borrado en un hilo que no está en la lista: otro"), juzga("0\notro 7\nDefaultDispatch 7\n"))
        assertEquals(2, juzga("1\n").size)
        for (malo in listOf("", "\n", "x\n", "0\ncanario\n", "0\ncanario 0\n", "0\ncanario 1\ncanario 2\n", "0\nun hilo 2\n")) {
            assertThrows(malo, IllegalArgumentException::class.java) { leerBorrados(malo.toByteArray()) }
        }
    }
}
