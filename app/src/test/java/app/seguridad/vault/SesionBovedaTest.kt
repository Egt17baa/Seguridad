// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import app.seguridad.crypto.KdfLock
import app.seguridad.nucleo.Bloque
import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoException
import app.seguridad.nucleo.NucleoHilos
import app.seguridad.nucleo.NucleoNativo
import app.seguridad.nucleo.NucleoSesion
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import kotlin.coroutines.CoroutineContext

/** 3.0, parte 3, tarea 3.12: la bóveda abierta por el puente, su dueño en Kotlin y lo que pasa al bloquear, al cancelar y sin memoria. */
class SesionBovedaTest {
    /** Los números que pide cada test, para que ninguno se quede abierto: la tabla es una para todo el proceso. */
    private val pedidos = CopyOnWriteArrayList<Long>()

    @Before fun conElNucleo() {
        assertTrue(Nucleo.cargar())
        // Aquí, y no a mitad de un test: hacerlo pide un número.
        assertTrue(archivo.isNotEmpty())
    }

    @After fun sueltaTodo() {
        NucleoNativo.probarReservaFalla(0)
        NucleoNativo.probarBloquearEnReserva(0, false, 0)
        pedidos.forEach(NucleoSesion::sesionSoltar)
        // Ningún test se deja un número: caben dos a la vez. Lo de `soltarLuego` va por su hilo, y se le espera.
        val hasta = System.nanoTime() + 20_000_000_000
        while (true) {
            val dos = ArrayList<Long>()
            val fallo = codigo { repeat(2) { dos += NucleoSesion.sesionReservar() } }
            dos.forEach(NucleoSesion::sesionSoltar)
            if (fallo == null) break
            assertTrue("un número sin soltar", System.nanoTime() < hasta)
            Thread.sleep(1)
        }
    }

    private fun reserva() = NucleoSesion.sesionReservar().also { pedidos += it }

    private fun maestra(m: String = MAESTRA) = m.toCharArray()

    private fun nombre(t: String = "casa") = Bloque.escribir(Bloque.Parte.texto(t))

    private fun crear(id: Long) = NucleoSesion.sesionNuevaCreada(id, maestra(), MONTON, COSTE, 1, nombre())

    private fun conMaestra(id: Long, archivo: ByteArray, m: String = MAESTRA, coste: IntArray = COSTE, sucesos: LongArray = LongArray(6)) =
        NucleoSesion.sesionNuevaMaestra(id, archivo, maestra(m), MONTON, coste, 9, 9, sucesos)

    private fun importar(id: Long, archivo: ByteArray, sucesos: LongArray = LongArray(6)) =
        NucleoSesion.sesionNuevaImportada(id, archivo, maestra(), MONTON, COSTE, 9, false, true, sucesos)

    private fun reemplazar(id: Long, json: String, revision: Long, resultado: LongArray = LongArray(2)) =
        NucleoSesion.reemplazarDatosTemporal(id, revision, json.toByteArray(), 9, resultado)

    private fun usada(id: Long, entrada: String, resultado: LongArray = LongArray(2)) =
        NucleoSesion.sesionCambiar(id, USADA, nombre(entrada), 50, resultado)

    private fun papelera(id: Long, entrada: String, resultado: LongArray = LongArray(2)) =
        NucleoSesion.sesionCambiar(id, A_LA_PAPELERA, nombre(entrada), 50, resultado)

    private fun revision(id: Long) = NucleoSesion.sesionEstado(id)[1]

    /** El archivo de una bóveda con dos entradas y un adjunto. */
    private val archivo: ByteArray by lazy { archivoCon(DATOS) }

    private fun archivoCon(datos: String): ByteArray {
        val id = reserva()
        NucleoSesion.sesionBorrador(id, crear(id))
        NucleoSesion.sesionConfirmar(id, 1)
        val resultado = LongArray(2)
        val bytes = reemplazar(id, datos, revision(id), resultado)
        NucleoSesion.sesionConfirmar(id, resultado[0])
        NucleoSesion.sesionSoltar(id)
        return bytes!!
    }

    /** Una bóveda abierta, sin nada por escribir. */
    private fun abierta(bytes: ByteArray = archivo): Long {
        val id = reserva()
        NucleoSesion.sesionDescartar(id, conMaestra(id, bytes))
        return id
    }

    private fun codigo(f: () -> Any?): Codigo? = try {
        f()
        null
    } catch (e: NucleoException) {
        e.codigo
    }

    private fun entradas(archivo: ByteArray, m: String = MAESTRA): String {
        val id = reserva()
        try {
            conMaestra(id, archivo, m)
            return String(NucleoSesion.entradasParaKotlinTemporal(id, LongArray(1)))
        } finally {
            NucleoSesion.sesionSoltar(id)
        }
    }

    // Lo que hace cada entrada.

    /** Una llamada a cada entrada que recibe el número de una sesión. */
    private val llamadas: Map<String, (Long) -> Any?> = mapOf(
        "sesionNuevaCreada" to ::crear,
        "sesionNuevaMaestra" to { id -> conMaestra(id, archivo) },
        "sesionNuevaClave" to { id -> NucleoSesion.sesionNuevaClave(id, archivo, ByteArray(32), 9, 9, LongArray(6)) },
        "sesionNuevaImportada" to { id -> importar(id, archivo) },
        "sesionBorrador" to { id -> NucleoSesion.sesionBorrador(id, 1) },
        "sesionConfirmar" to { id -> NucleoSesion.sesionConfirmar(id, 7) },
        "sesionDescartar" to { id -> NucleoSesion.sesionDescartar(id, 1) },
        "sesionBloquear" to { id -> NucleoSesion.sesionBloquear(id, true) },
        "sesionSoltar" to NucleoSesion::sesionSoltar,
        "sesionEstado" to NucleoSesion::sesionEstado,
        "sesionTextos" to NucleoSesion::sesionTextos,
        "sesionCopiaClave" to NucleoSesion::sesionCopiaClave,
        "sesionComprobarMaestra" to { id -> NucleoSesion.sesionComprobarMaestra(id, maestra(), MONTON) },
        "sesionCambiarMaestra" to { id -> NucleoSesion.sesionCambiarMaestra(id, maestra("otra"), MONTON, COSTE, 9, LongArray(2)) },
        "sesionEsLoGuardado" to { id -> NucleoSesion.sesionEsLoGuardado(id, archivo) },
        "sesionSellar" to NucleoSesion::sesionSellar,
        "sesionAdjuntos" to NucleoSesion::sesionAdjuntos,
        "sesionCambiar" to { id -> usada(id, "a") },
        "entradasParaKotlinTemporal" to { id -> NucleoSesion.entradasParaKotlinTemporal(id, LongArray(1)) },
        "reemplazarDatosTemporal" to { id -> reemplazar(id, DATOS.replace("uno", "otro"), 1) },
    )

    /** Con una bóveda que ya no vale, `BLOQUEADA`, salvo las que se dicen por su nombre. */
    @Test fun cadaEntradaConNumeroViejo() {
        val sinSesion = setOf("archivoCabecera", "sesionReservar", "sesionNombreConMaestra")
        val declaradas = NucleoSesion::class.java.declaredMethods.filter { java.lang.reflect.Modifier.isNative(it.modifiers) }.map { it.name }.toSet()
        assertEquals("hay una llamada por cada entrada con sesión", declaradas - sinSesion, llamadas.keys)
        val nuncaLanzan = setOf("sesionDescartar", "sesionSoltar", "sesionBloquear")
        val terminan = setOf(
            "sesionNuevaCreada", "sesionNuevaImportada", "sesionCambiar", "sesionCambiarMaestra", "reemplazarDatosTemporal", "sesionAdjuntos",
            "sesionBorrador", "sesionConfirmar",
        )
        for ((nombre, llama) in llamadas) {
            val abre = nombre.startsWith("sesionNueva")
            val esperado = if (nombre in nuncaLanzan) null else Codigo.BLOQUEADA
            fun mira(caso: String, id: Long, esperado: Codigo? = Codigo.BLOQUEADA) {
                assertEquals("$nombre, $caso", if (nombre in nuncaLanzan) null else esperado, codigo { llama(id) })
                NucleoSesion.sesionSoltar(id)
            }
            val conSesion = { if (abre) reserva() else abierta() }
            mira("bloqueada", conSesion().also { NucleoSesion.sesionBloquear(it, false) })
            val cerrando = conSesion().also { NucleoSesion.sesionBloquear(it, true) }
            if (nombre !in terminan) {
                mira("cerrando", cerrando)
            } else {
                NucleoSesion.sesionSoltar(cerrando)
            }
            // Ya soltada, y con otra abierta en su sitio.
            val vieja = conSesion().also(NucleoSesion::sesionSoltar)
            val otra = abierta()
            assertEquals("$nombre, vieja", esperado, codigo { llama(vieja) })
            assertEquals("$nombre no toca la otra", 2L, NucleoSesion.sesionEstado(otra)[6])
            NucleoSesion.sesionSoltar(otra)
        }
        // Con un número viejo no se deriva: ni siquiera se sabe que la maestra es mala.
        val suelta = reserva().also(NucleoSesion::sesionSoltar)
        assertEquals(Codigo.BLOQUEADA, codigo { conMaestra(suelta, archivo, "mala") })
        assertEquals(Codigo.ARGUMENTO_INVALIDO, codigo { conMaestra(Long.MAX_VALUE, archivo, "mala") })
        // Un número que nadie ha dado no es de una bóveda bloqueada.
        for (id in longArrayOf(0, -1, Long.MAX_VALUE)) assertEquals(Codigo.ARGUMENTO_INVALIDO, codigo { NucleoSesion.sesionEstado(id) })
    }

    /** La lista cerrada de lo que pasa con un guardado en curso (§3.2), y cada una acaba lo suyo. */
    @Test fun loQuePasaMientrasSeCierra() {
        fun cerrando(id: Long = abierta()) = id.also { NucleoSesion.sesionBloquear(it, true) }
        for (cambio in listOf("sesionCambiar", "sesionCambiarMaestra", "reemplazarDatosTemporal")) {
            val id = cerrando()
            assertNotNull(cambio, llamadas.getValue(cambio)(id))
            NucleoSesion.sesionConfirmar(id, 2)
            // Confirmado o no, la sesión se borró al entregar: un segundo guardado no entra.
            assertEquals(cambio, Codigo.BLOQUEADA, codigo { llamadas.getValue(cambio)(id) })
            // Ni mira lo que se le da: con algo mal hecho, tampoco es otro error.
            assertEquals(cambio, Codigo.BLOQUEADA, codigo { reemplazar(id, "{", 1) })
            assertEquals(cambio, Codigo.BLOQUEADA, codigo { NucleoSesion.sesionCambiar(id, USADA, ByteArray(3), 9, LongArray(2)) })
            NucleoSesion.sesionSoltar(id)
        }
        for (nueva in listOf<(Long) -> Long>(::crear, { importar(it, archivo) })) {
            val id = cerrando(reserva())
            val borrador = nueva(id)
            // Nada confirmado: los adjuntos son los del borrador.
            assertTrue(NucleoSesion.sesionAdjuntos(id).isNotEmpty())
            assertTrue(NucleoSesion.sesionBorrador(id, borrador).isNotEmpty())
            assertEquals(Codigo.BLOQUEADA, codigo { NucleoSesion.sesionAdjuntos(id) })
            NucleoSesion.sesionConfirmar(id, borrador)
            NucleoSesion.sesionSoltar(id)
        }
        // Con algo en el disco, los adjuntos no: quien los recoge no debe leer nada.
        assertEquals(Codigo.BLOQUEADA, codigo { NucleoSesion.sesionAdjuntos(cerrando()) })
        // Lo entregado se confirma también con la bóveda bloqueada del todo.
        val id = reserva()
        NucleoSesion.sesionDescartar(id, conMaestra(id, archivo))
        val resultado = LongArray(2)
        assertNotNull(usada(id, "a", resultado))
        NucleoSesion.sesionBloquear(id, false)
        NucleoSesion.sesionConfirmar(id, resultado[0])
    }

    @Test fun loQueDaCadaUna() {
        val (numeros, formato, sal) = Bloque.leer(NucleoSesion.archivoCabecera(archivo), 3)
        assertEquals(listOf(4L, 8, 1, 1, 1, 1), Bloque.numeros(numeros).toList())
        assertEquals("seguridad-vault", Bloque.texto(formato))
        assertEquals(16, sal.remaining())
        assertEquals(Codigo.FORMATO_NO_COMPATIBLE, codigo { NucleoSesion.archivoCabecera("{}".toByteArray()) })
        val (dentro) = Bloque.leer(NucleoSesion.sesionNombreConMaestra(archivo, maestra(), MONTON), 1)
        assertEquals(NOMBRE, Bloque.texto(dentro))
        assertEquals(Codigo.AUTENTICACION, codigo { NucleoSesion.sesionNombreConMaestra(archivo, maestra("mala"), MONTON) })

        val id = reserva()
        val sucesos = LongArray(6)
        NucleoSesion.sesionDescartar(id, conMaestra(id, archivo, sucesos = sucesos))
        assertEquals(listOf(0L, 0, 0, 0, 1, 0), sucesos.toList())
        assertEquals(listOf(4L, 1, 1, 8, 1, 1, 2, 0, 77, 0), NucleoSesion.sesionEstado(id).toList())
        val (nombre, etiqueta) = Bloque.leer(NucleoSesion.sesionTextos(id), 2)
        assertEquals(NOMBRE to ETIQUETA, Bloque.texto(nombre) to Bloque.texto(etiqueta))
        assertTrue(NucleoSesion.sesionComprobarMaestra(id, maestra(), MONTON))
        assertFalse(NucleoSesion.sesionComprobarMaestra(id, maestra("mala"), MONTON))
        assertTrue(NucleoSesion.sesionEsLoGuardado(id, archivo))
        assertFalse(NucleoSesion.sesionEsLoGuardado(id, archivo + 32))
        val (suId, suma, tamano, suNombre) = Bloque.leer(NucleoSesion.sesionAdjuntos(id), 4)
        assertEquals(listOf("f", "ab".repeat(32), "foto"), listOf(suId, suma, suNombre).map(Bloque::texto))
        assertEquals(listOf(3L), Bloque.numeros(tamano).toList())
        assertEquals(entradas(archivo), entradas(NucleoSesion.sesionSellar(id)))

        // La clave abre lo mismo que la maestra.
        val clave = NucleoSesion.sesionCopiaClave(id)
        val otra = reserva()
        NucleoSesion.sesionNuevaClave(otra, archivo, clave, 9, 9, sucesos)
        assertEquals(1L, revision(otra))
        NucleoSesion.sesionSoltar(otra)
        for (mala in listOf(ByteArray(32), ByteArray(0), clave + 1)) {
            val n = reserva()
            assertEquals(Codigo.AUTENTICACION, codigo { NucleoSesion.sesionNuevaClave(n, archivo, mala, 9, 9, sucesos) })
            NucleoSesion.sesionSoltar(n)
        }

        // Otra maestra, y se acaba.
        val resultado = LongArray(2)
        val nuevo = NucleoSesion.sesionCambiarMaestra(id, maestra("otra"), MONTON, COSTE, 9, resultado)
        NucleoSesion.sesionConfirmar(id, resultado[0])
        assertEquals(Codigo.BLOQUEADA, codigo { revision(id) })
        assertEquals(Codigo.AUTENTICACION, codigo { NucleoSesion.sesionNombreConMaestra(nuevo, maestra(), MONTON) })
        assertEquals(1, Bloque.leer(NucleoSesion.sesionNombreConMaestra(nuevo, maestra("otra"), MONTON), 1).size)
    }

    /** La lista de Kotlin: los sustitutos sueltos van escapados y vuelven siendo los mismos. */
    @Test fun laListaTemporalVaYVuelve() {
        val id = abierta()
        val revision = LongArray(1)
        val json = String(NucleoSesion.entradasParaKotlinTemporal(id, revision))
        assertEquals(1L, revision[0])
        // El nombre viene del archivo, donde el suelto ya es un «?».
        assertTrue(json, json.contains(""""name":"$NOMBRE""""))
        // Lo mismo no es un cambio.
        assertNull(reemplazar(id, json, 1))
        assertEquals(Codigo.CAMBIO_MIENTRAS, codigo { reemplazar(id, json, 0) })
        val resultado = LongArray(2)
        val bytes = reemplazar(id, json.replace("uno", "u\\udc00"), 1, resultado)
        NucleoSesion.sesionConfirmar(id, resultado[0])
        assertTrue(String(NucleoSesion.entradasParaKotlinTemporal(id, revision)).contains("u\\udc00"))
        assertEquals(2L, revision[0])
        // En el archivo, un «?», como siempre.
        assertTrue(entradas(bytes!!).contains("\"u?\""))
        // Más larga que un trozo de los que se copian.
        val larga = "ñ🔑".repeat(9_000)
        reemplazar(id, json.replace("uno", "u").replace("nota-b", larga), 2, resultado)
        NucleoSesion.sesionConfirmar(id, resultado[0])
        assertTrue(String(NucleoSesion.entradasParaKotlinTemporal(id, revision)).contains(larga))
    }

    /** Lo que no cabe o no se entiende se dice antes de hacer nada, y el límite llega en `resultado`. */
    @Test fun losTopesYLosLimites() {
        val id = abierta()
        assertEquals(Codigo.DEMASIADO_GRANDE, codigo { NucleoSesion.archivoCabecera(ByteArray(40 * MIB + 1)) })
        assertEquals(Codigo.DEMASIADO_GRANDE, codigo { NucleoSesion.sesionEsLoGuardado(id, ByteArray(40 * MIB + 1)) })
        assertFalse(NucleoSesion.sesionEsLoGuardado(id, ByteArray(40 * MIB)))
        assertEquals(Codigo.DEMASIADO_GRANDE, codigo { NucleoSesion.sesionCambiar(id, USADA, ByteArray(MIB / 2 + 1), 9, LongArray(2)) })
        assertEquals(Codigo.DEMASIADO_GRANDE, codigo { NucleoSesion.reemplazarDatosTemporal(id, 1, ByteArray(24 * MIB + 4097), 9, LongArray(2)) })
        val largo = ByteArray(40 * MIB + 1)
        val nueva = reserva()
        for ((nombre, llama) in mapOf<String, () -> Any?>(
            "creada" to { NucleoSesion.sesionNuevaCreada(nueva, maestra(), MONTON, COSTE, 1, ByteArray(MIB / 2 + 1)) },
            "maestra" to { conMaestra(nueva, largo) },
            "clave" to { NucleoSesion.sesionNuevaClave(nueva, largo, ByteArray(32), 9, 9, LongArray(6)) },
            "importada" to { importar(nueva, largo) },
            "nombre" to { NucleoSesion.sesionNombreConMaestra(largo, maestra(), MONTON) },
        )) assertEquals(nombre, Codigo.DEMASIADO_GRANDE, codigo(llama))
        NucleoSesion.sesionSoltar(nueva)
        for (que in intArrayOf(0, 1, 2, 30, -1)) assertEquals("$que", Codigo.ARGUMENTO_INVALIDO, codigo { NucleoSesion.sesionCambiar(id, que, nombre("a"), 9, LongArray(2)) })
        assertEquals(Codigo.ARGUMENTO_INVALIDO, codigo { NucleoSesion.sesionCambiar(id, USADA, ByteArray(3), 9, LongArray(2)) })
        for (n in intArrayOf(0, 1, 3)) assertEquals(Codigo.ARGUMENTO_INVALIDO, codigo { usada(id, "a", LongArray(n)) })
        assertEquals(Codigo.ARGUMENTO_INVALIDO, codigo { conMaestra(id, archivo, sucesos = LongArray(5)) })
        assertEquals(Codigo.ARGUMENTO_INVALIDO, codigo { conMaestra(reserva(), archivo, coste = IntArray(2)) })

        val resultado = longArrayOf(9, 9)
        assertEquals(Codigo.NO_CABE, codigo { reemplazar(id, DATOS.replace(NOMBRE_JSON, "x".repeat(500)), 1, resultado) })
        assertEquals(listOf(0L, 13), resultado.toList())
        assertEquals(VAULT_NAME_TOO_LONG, Nucleo.conSuLimite(NucleoException(Codigo.NO_CABE), resultado[1]).message)
        // Sin nada que cambiar.
        assertNull(papelera(id, "no está", resultado))
        assertEquals(listOf(0L, 0), resultado.toList())
        assertNotNull(papelera(id, "a", resultado))
        NucleoSesion.sesionConfirmar(id, resultado[0])
        assertEquals(1L, NucleoSesion.sesionEstado(id)[7])

        // La maestra buena se sabe también cuando falla lo demás.
        val sucesos = LongArray(6)
        NucleoSesion.sesionSoltar(id)
        assertEquals(Codigo.AUTENTICACION, codigo { conMaestra(reserva(), archivo, "mala", sucesos = sucesos) })
        assertEquals(0L, sucesos[4])
        pedidos.forEach(NucleoSesion::sesionSoltar)
        val puntos = ultimaReserva { conMaestra(reserva(), archivo) }
        val n = reserva()
        NucleoNativo.probarBloquearEnReserva(n, false, puntos)
        assertEquals(Codigo.BLOQUEADA, codigo { conMaestra(n, archivo, sucesos = sucesos) })
        assertEquals(1L, sucesos[4])
    }

    /** Lo que mide justo el tope entra: un tope más corto dejaría fuera una bóveda que hoy cabe. */
    @Test fun loQueMideElTopeEntra() {
        val id = abierta()
        val lista = ByteArray(24 * MIB + 4096) { ' '.code.toByte() }
        DATOS.replace("uno", "otro").toByteArray().copyInto(lista)
        val resultado = LongArray(2)
        assertNotNull(NucleoSesion.reemplazarDatosTemporal(id, 1, lista, 9, resultado))
        NucleoSesion.sesionDescartar(id, resultado[0])
        // Un id que no está, con el que el bloque mide 512 KiB.
        val datos = nombre("x".repeat((MIB / 2 - 8) / 2))
        assertEquals(MIB / 2, datos.size)
        assertNull(NucleoSesion.sesionCambiar(id, A_LA_PAPELERA, datos, 50, resultado))
    }

    /** Cuántas reservas hace `f`, contando los arrays de Kotlin. */
    private fun ultimaReserva(f: () -> Any?): Int {
        NucleoNativo.probarBloquearEnReserva(0, false, MUCHAS)
        f()
        return (MUCHAS - NucleoNativo.probarBloquearEnReserva(0, false, 0)).also {
            pedidos.forEach(NucleoSesion::sesionSoltar)
        }
    }

    // Bloquear en cada punto.

    /** Un guardado: si parte de un número sin bóveda, qué lleva el archivo que deja, con qué maestra se abre, y cómo se hace. */
    private class Guardado(val nombre: String, val sin: Boolean, val tiene: String, val maestra: String = MAESTRA, val hace: (Long) -> Pair<Long, ByteArray>)

    private val guardados = listOf(
        Guardado("cambiar", false, """"lastUsedAt":50""") { id ->
            val r = LongArray(2)
            val bytes = usada(id, "a", r)!!
            r[0] to bytes
        },
        Guardado("reemplazar", false, "otro") { id ->
            val r = LongArray(2)
            val bytes = reemplazar(id, DATOS.replace("uno", "otro"), 1, r)!!
            r[0] to bytes
        },
        Guardado("cambiar la maestra", false, "uno", "otra") { id ->
            val r = LongArray(2)
            val bytes = NucleoSesion.sesionCambiarMaestra(id, maestra("otra"), MONTON, COSTE, 9, r)
            r[0] to bytes
        },
        Guardado("crear", true, "casa") { id -> crear(id).let { it to NucleoSesion.sesionBorrador(id, it) } },
        Guardado("importar", true, "uno") { id -> importar(id, archivo).let { it to NucleoSesion.sesionBorrador(id, it) } },
    )

    /**
     * Cada guardado, bloqueado justo antes de cada una de sus reservas. Si se bloquea con el guardado en curso, acaba, lo escrito se abre con el
     * cambio y nadie vuelve a leer. Si no, no sale ningún byte. También al crear y al importar.
     */
    @Test fun bloquearEnCadaPuntoDeUnGuardado() {
        for (g in guardados) {
            fun nueva() = if (g.sin) reserva() else abierta()
            val puntos = nueva().let { id -> ultimaReserva { g.hace(id) } }
            assertTrue("${g.nombre}: $puntos", puntos > 3)
            for (n in 1..puntos) for (guardando in listOf(true, false)) {
                val caso = "${g.nombre}, $n de $puntos, $guardando"
                val id = nueva()
                NucleoNativo.probarBloquearEnReserva(id, guardando, n)
                var hecho: Pair<Long, ByteArray>? = null
                val fallo = codigo { hecho = g.hace(id) }
                assertEquals("$caso: se ha bloqueado", 0, NucleoNativo.probarBloquearEnReserva(0, false, 0))
                if (guardando) {
                    assertNull(caso, fallo)
                    val (borrador, bytes) = hecho!!
                    NucleoSesion.sesionConfirmar(id, borrador)
                    assertTrue(caso, entradas(bytes, g.maestra).contains(g.tiene))
                } else {
                    assertEquals(caso, Codigo.BLOQUEADA, fallo)
                }
                assertEquals(caso, Codigo.BLOQUEADA, codigo { NucleoSesion.sesionEstado(id) })
                assertEquals(caso, Codigo.BLOQUEADA, codigo { NucleoSesion.sesionCopiaClave(id) })
                NucleoSesion.sesionSoltar(id)
            }
            // Entre una llamada y otra: ya entregado, se confirma igual.
            for (guardando in listOf(true, false)) {
                val id = nueva()
                val (borrador, _) = g.hace(id)
                NucleoSesion.sesionBloquear(id, guardando)
                NucleoSesion.sesionConfirmar(id, borrador)
                assertEquals(Codigo.BLOQUEADA, codigo { NucleoSesion.sesionEstado(id) })
                NucleoSesion.sesionSoltar(id)
            }
        }
    }

    /** Abrir no es un guardado: de las dos formas, si se bloquea a mitad no se abre, y el sitio vuelve. */
    @Test fun bloquearMientrasSeAbre() {
        val clave = NucleoSesion.sesionCopiaClave(abierta())
        val formas = listOf<(Long) -> Long>({ conMaestra(it, archivo) }, { NucleoSesion.sesionNuevaClave(it, archivo, clave, 9, 9, LongArray(6)) })
        for (abre in formas) {
            pedidos.forEach(NucleoSesion::sesionSoltar)
            val puntos = ultimaReserva { abre(reserva()) }
            for (n in 1..puntos) for (guardando in listOf(true, false)) {
                val id = reserva()
                NucleoNativo.probarBloquearEnReserva(id, guardando, n)
                assertEquals("$n, $guardando", Codigo.BLOQUEADA, codigo { abre(id) })
                assertEquals("$n, $guardando", Codigo.BLOQUEADA, codigo { NucleoSesion.sesionEstado(id) })
                NucleoSesion.sesionSoltar(id)
            }
        }
        // Y desde otro hilo, en el momento que toque.
        runBlocking {
            repeat(40) { vez ->
                val s = SesionBoveda.reservar()
                val abre = async(NucleoHilos.sesion) { codigo { runBlocking { s.derivar({ }) { conMaestra(it, archivo) } } } }
                delay(vez % 4L)
                s.bloquear(vez % 2 == 0)
                val como = abre.await()
                assertTrue("$como", como == null || como == Codigo.BLOQUEADA)
                assertEquals(Codigo.BLOQUEADA, codigo { runBlocking { s.usar({ it.fill(0) }, NucleoSesion::sesionEstado) } })
                s.soltarLuego()
            }
        }
    }

    /**
     * Un bloqueo de antes de abrir no quita que se sepa si la maestra era buena (§3.2): con ella se pone al día la marca del reloj de la huella. La
     * mala da su error, como siempre.
     */
    @Test fun unBloqueoDeAntesDiceSiLaMaestraEraBuena() {
        for (guardando in listOf(true, false)) for ((m, codigo, buena) in listOf(Triple(MAESTRA, Codigo.BLOQUEADA, 1L), Triple("mala", Codigo.AUTENTICACION, 0L))) {
            val id = reserva()
            NucleoSesion.sesionBloquear(id, guardando)
            val sucesos = LongArray(6)
            assertEquals("$m, $guardando", codigo, codigo { conMaestra(id, archivo, m, sucesos = sucesos) })
            assertEquals("$m, $guardando", listOf(0L, 0, 0, 0, buena, 0), sucesos.toList())
            NucleoSesion.sesionSoltar(id)
        }
    }

    /** Lo mismo, si se bloquea mientras espera a que acabe otra derivación. */
    @Test fun bloquearMientrasEsperaParaDerivar() = runBlocking {
        for ((m, codigo, buena) in listOf(Triple(MAESTRA, Codigo.BLOQUEADA, 1L), Triple("mala", Codigo.AUTENTICACION, 0L))) {
            val dentro = CompletableDeferred<Unit>()
            val acaba = CountDownLatch(1)
            val otra = launch { KdfLock.derive(Dispatchers.Default) { dentro.complete(Unit); acaba.await() } }
            dentro.await()
            val s = SesionBoveda.reservar()
            val sucesos = LongArray(6)
            var haEntrado = false
            val abre = async(start = CoroutineStart.UNDISPATCHED) {
                try {
                    s.derivar({ }) { haEntrado = true; conMaestra(it, archivo, m, sucesos = sucesos) }
                    null
                } catch (e: NucleoException) {
                    e.codigo
                }
            }
            assertFalse("espera", haEntrado)
            s.bloquear(false)
            acaba.countDown()
            assertEquals(m, codigo, abre.await())
            assertEquals(m, buena, sucesos[4])
            otra.join()
            s.soltarLuego()
        }
    }

    /** Comprobar la maestra deriva sin el turno: si se bloquea a mitad, no dice que es la buena. */
    @Test fun bloquearMientrasSeCompruebaLaMaestra() {
        val comprueba = { id: Long -> NucleoSesion.sesionComprobarMaestra(id, maestra(), MONTON) }
        val puntos = abierta().let { id -> ultimaReserva { comprueba(id) } }
        assertTrue("$puntos", puntos > 1)
        for (n in 1..puntos) for (guardando in listOf(true, false)) {
            val id = abierta()
            NucleoNativo.probarBloquearEnReserva(id, guardando, n)
            assertEquals("$n de $puntos, $guardando", Codigo.BLOQUEADA, codigo { comprueba(id) })
            NucleoSesion.sesionSoltar(id)
        }
        // Tampoco dice que es la mala: ese `false` sería «contraseña incorrecta» con la bóveda ya bloqueada.
        for (guardando in listOf(true, false)) {
            val id = abierta()
            NucleoNativo.probarBloquearEnReserva(id, guardando, puntos)
            assertEquals("mala, $guardando", Codigo.BLOQUEADA, codigo { NucleoSesion.sesionComprobarMaestra(id, maestra("mala"), MONTON) })
            NucleoSesion.sesionSoltar(id)
        }
    }

    /** Una bloqueada, o un número viejo, no mira lo que se le da: ni lo copia ni lo lee. Con el guardado en curso, sí. */
    @Test fun bloqueadaNoMiraLosDatos() {
        val malos = mapOf<String, (Long) -> Any?>(
            "reemplazar" to { id -> reemplazar(id, "{", 1) },
            "reemplazar, larga" to { id -> NucleoSesion.reemplazarDatosTemporal(id, 1, ByteArray(24 * MIB + 4097), 9, LongArray(2)) },
            "cambiar, otro" to { id -> NucleoSesion.sesionCambiar(id, 30, nombre("a"), 9, LongArray(2)) },
            "cambiar, mal hecho" to { id -> NucleoSesion.sesionCambiar(id, USADA, ByteArray(3), 9, LongArray(2)) },
            "cambiar, largo" to { id -> NucleoSesion.sesionCambiar(id, USADA, ByteArray(MIB / 2 + 1), 9, LongArray(2)) },
        )
        for ((nombre, llama) in malos) {
            val id = abierta()
            NucleoSesion.sesionBloquear(id, true)
            assertNotEquals("$nombre, cerrando", Codigo.BLOQUEADA, codigo { llama(id) })
            NucleoSesion.sesionBloquear(id, false)
            assertEquals("$nombre, bloqueada", Codigo.BLOQUEADA, codigo { llama(id) })
            NucleoSesion.sesionSoltar(id)
            assertEquals("$nombre, vieja", Codigo.BLOQUEADA, codigo { llama(id) })
        }
    }

    /** Lo que había en el array de números no se confunde con lo de esta llamada, falle donde falle. */
    @Test fun losNumerosDeAntesNoSeQuedan() {
        val vieja = reserva().also(NucleoSesion::sesionSoltar)
        val id = reserva()
        val largo = ByteArray(40 * MIB + 1)
        val dejan = mapOf<String, Pair<Int, (LongArray) -> Any?>>(
            "maestra, vieja" to (6 to { s -> conMaestra(vieja, archivo, sucesos = s) }),
            "maestra, larga" to (6 to { s -> conMaestra(id, largo, sucesos = s) }),
            "maestra, coste" to (6 to { s -> conMaestra(id, archivo, coste = IntArray(2), sucesos = s) }),
            "clave, vieja" to (6 to { s -> NucleoSesion.sesionNuevaClave(vieja, archivo, ByteArray(32), 9, 9, s) }),
            "importada, vieja" to (6 to { s -> importar(vieja, archivo, s) }),
            "cambiar" to (2 to { r -> usada(vieja, "a", r) }),
            "reemplazar" to (2 to { r -> reemplazar(vieja, DATOS, 1, r) }),
            "cambiar la maestra" to (2 to { r -> NucleoSesion.sesionCambiarMaestra(vieja, maestra("otra"), MONTON, COSTE, 9, r) }),
            "la lista" to (1 to { r -> NucleoSesion.entradasParaKotlinTemporal(vieja, r) }),
        )
        for ((nombre, caso) in dejan) {
            val numeros = LongArray(caso.first) { 7 }
            assertNotNull(nombre, codigo { caso.second(numeros) })
            assertTrue("$nombre: ${numeros.toList()}", numeros.all { it == 0L })
        }
    }

    /** La hora y la marca del reloj no se cruzan: de ellas depende qué se borra de la papelera para siempre. */
    @Test fun laHoraYLaMarcaNoSeCruzan() {
        val papelera = archivoCon(PAPELERA)
        val clave = NucleoSesion.sesionCopiaClave(abierta(papelera))
        pedidos.forEach(NucleoSesion::sesionSoltar)
        val formas = mapOf<String, (Long, Long, Long, LongArray) -> Long>(
            "maestra" to { id, ahora, marca, s -> NucleoSesion.sesionNuevaMaestra(id, papelera, maestra(), MONTON, COSTE, ahora, marca, s) },
            "clave" to { id, ahora, marca, s -> NucleoSesion.sesionNuevaClave(id, papelera, clave, ahora, marca, s) },
        )
        for ((nombre, abre) in formas) for ((marca, vaciadas, saltada) in listOf(Triple(39, 2L, 0L), Triple(1, 0L, 1L))) {
            val id = reserva()
            val sucesos = LongArray(6)
            val borrador = abre(id, 40 * DIA, marca * DIA, sucesos)
            assertEquals("$nombre, $marca", listOf(0L, vaciadas, saltada, 0, if (nombre == "maestra") 1L else 0L, 0), sucesos.toList())
            NucleoSesion.sesionBorrador(id, borrador)
            NucleoSesion.sesionConfirmar(id, borrador)
            val quedan = String(NucleoSesion.entradasParaKotlinTemporal(id, LongArray(1)))
            assertEquals("$nombre, $marca", if (saltada == 1L) "abc" else "c", "abc".filter { "\"id\":\"$it\"" in quedan })
            NucleoSesion.sesionSoltar(id)
        }
    }

    /** Cada cosa que pasa al abrir o al importar va en su sitio de `sucesos`; lo de la papelera, en el test de arriba. */
    @Test fun cadaSucesoEnSuSitio() {
        fun sucesos(f: (Long, LongArray) -> Any?): Pair<Codigo?, List<Long>> {
            val id = reserva()
            val s = LongArray(6)
            val fallo = codigo { f(id, s) }
            NucleoSesion.sesionSoltar(id)
            return fallo to s.toList()
        }
        // Un coste que no cabe en 1 MiB de montón: se queda el del archivo.
        val mantenido = sucesos { id, s -> NucleoSesion.sesionNuevaMaestra(id, archivo, maestra(), 1024, intArrayOf(65_537, 1, 1), 9, 9, s) }
        assertEquals(null to listOf(1L, 0, 0, 0, 1, 0), mantenido)
        assertEquals(null to listOf(0L, 0, 0, 1, 1, 0), sucesos { id, s -> conMaestra(id, archivo, coste = intArrayOf(16, 1, 1), sucesos = s) })
        // La copia dice que tiene adjuntos, y no vienen: `MalaCopia::SinArchivos`.
        val sinArchivos = sucesos { id, s -> NucleoSesion.sesionNuevaImportada(id, archivo, maestra(), MONTON, COSTE, 9, false, false, s) }
        assertEquals(Codigo.COPIA_CON_MALA_FORMA to listOf(0L, 0, 0, 0, 1, 3), sinArchivos)
    }

    /** Un array largo, que se escribe y se borra por trozos, queda a cero entero. */
    @Test fun unArrayLargoQuedaACero() {
        val muchos = (0 until 12).joinToString(",") { e ->
            val adjuntos = (0 until 10).joinToString(",") { a -> """{"id":"f$e-$a","name":"foto","size":3,"sha256":"${"ab".repeat(32)}","key":"${"A".repeat(43)}="}""" }
            """{"id":"e$e","type":"NOTE","title":"uno","createdAt":1,"updatedAt":1,"attachments":[$adjuntos]}"""
        }
        val largo = archivoCon("""{"entries":[$muchos],"vaultTag":"$ETIQUETA","name":"casa"}""")
        val dan = mapOf<String, (Long) -> Pair<Any, Int>>(
            "adjuntos" to { id -> NucleoSesion.sesionAdjuntos(id).let { it to it.size } },
            "la lista" to { id -> NucleoSesion.entradasParaKotlinTemporal(id, LongArray(1)).let { it to it.size } },
        )
        for ((nombre, da) in dan) {
            var cuantos = 0
            val puntos = abierta(largo).let { id -> ultimaReserva { cuantos = da(id).second } }
            assertTrue("$nombre: $cuantos", cuantos > 16_384)
            val id = abierta(largo)
            NucleoNativo.probarBloquearEnReserva(id, false, puntos)
            assertEquals(nombre, Codigo.BLOQUEADA, codigo { da(id) })
            assertEquals("$nombre: lo que queda sin borrar", 0L, NucleoNativo.probarSinBorrar())
            NucleoSesion.sesionSoltar(id)
        }
    }

    /** El array se crea después de dejar el turno: si en ese momento se bloquea, no sale, y queda a cero. */
    @Test fun bloquearAlCrearElArrayLoBorra() {
        for (nombre in listOf("sesionEstado", "sesionTextos", "sesionCopiaClave", "sesionAdjuntos", "entradasParaKotlinTemporal")) {
            val llama = llamadas.getValue(nombre)
            val puntos = abierta().let { id -> ultimaReserva { llama(id) } }
            for (guardando in listOf(true, false)) {
                val id = abierta()
                NucleoNativo.probarBloquearEnReserva(id, guardando, puntos)
                assertEquals(nombre, Codigo.BLOQUEADA, codigo { llama(id) })
                assertEquals("$nombre: lo que queda sin borrar", 0L, NucleoNativo.probarSinBorrar())
                NucleoSesion.sesionSoltar(id)
            }
        }
    }

    // Sin memoria.

    /** Falla cada reserva de un guardado, la del array de Kotlin incluida: no queda borrador, y después se puede guardar. */
    @Test fun sinMemoriaAlEntregarElBorrador() {
        for (cerrando in listOf(false, true)) {
            val puntos = abierta().let { id -> ultimaReserva { usada(id, "a") } }
            for (n in 1..puntos) {
                val id = abierta()
                if (cerrando) NucleoSesion.sesionBloquear(id, true)
                NucleoNativo.probarReservaFalla(n)
                assertEquals("$n de $puntos", Codigo.SIN_MEMORIA, codigo { usada(id, "a") })
                val resultado = LongArray(2)
                assertNotNull("$n de $puntos", usada(id, "a", resultado))
                NucleoSesion.sesionConfirmar(id, resultado[0])
                if (!cerrando) assertEquals(2L, revision(id))
                NucleoSesion.sesionSoltar(id)
            }
        }
        // Al crear, lo que no se entrega se acaba, y se puede crear otra.
        val id = reserva()
        val borrador = crear(id)
        NucleoNativo.probarReservaFalla(1)
        assertEquals(Codigo.SIN_MEMORIA, codigo { NucleoSesion.sesionBorrador(id, borrador) })
        assertEquals(Codigo.BLOQUEADA, codigo { NucleoSesion.sesionBorrador(id, borrador) })
        val otra = reserva()
        NucleoSesion.sesionBorrador(otra, crear(otra))
        NucleoSesion.sesionConfirmar(otra, 1)
        val resultado = LongArray(2)
        assertNotNull(reemplazar(otra, DATOS, 0, resultado))
        NucleoSesion.sesionConfirmar(otra, resultado[0])
    }

    /** Lo mismo en cada reserva de cada guardado: no sale nada a medias, y se puede volver a hacer. Derivar sin memoria tiene su propio código. */
    @Test fun sinMemoriaEnCadaPuntoDeUnGuardado() {
        for (g in guardados) {
            fun nueva() = if (g.sin) reserva() else abierta()
            val puntos = nueva().let { id -> ultimaReserva { g.hace(id) } }
            // Crear e importar son dos llamadas: si falla la segunda, lo que no se ha entregado se acaba.
            val primeras = when (g.nombre) {
                "crear" -> reserva().let { id -> ultimaReserva { crear(id) } }
                "importar" -> reserva().let { id -> ultimaReserva { importar(id, archivo) } }
                else -> puntos
            }
            val fallos = HashMap<Codigo?, Int>()
            for (n in 1..puntos) {
                val caso = "${g.nombre}, $n de $puntos"
                val id = nueva()
                NucleoNativo.probarReservaFalla(n)
                val fallo = codigo { g.hace(id) }
                NucleoNativo.probarReservaFalla(0)
                fallos.merge(fallo, 1, Int::plus)
                if (n > primeras) {
                    assertEquals(caso, Codigo.BLOQUEADA, codigo { g.hace(id) })
                } else {
                    val (borrador, bytes) = g.hace(id)
                    NucleoSesion.sesionConfirmar(id, borrador)
                    assertTrue(caso, entradas(bytes, g.maestra).contains(g.tiene))
                }
                NucleoSesion.sesionSoltar(id)
            }
            assertEquals("${g.nombre}: $fallos", emptySet<Codigo?>(), fallos.keys - setOf(Codigo.SIN_MEMORIA, Codigo.KDF_NO_CABE))
        }
    }

    // El dueño.

    /** Una bóveda abierta por su dueño. */
    private suspend fun abre(hilo: CoroutineDispatcher = NucleoHilos.sesion, m: String = MAESTRA): SesionBoveda {
        val s = withContext(NonCancellable) { SesionBoveda.reservar(hilo) }
        var vale = false
        try {
            s.derivar({ }) { id -> NucleoSesion.sesionDescartar(id, conMaestra(id, archivo, m)) }
            vale = true
            return s
        } finally {
            if (!vale) s.soltarLuego()
        }
    }

    /** Cancelar con el cambio hecho y sin escribir: se descarta, y se puede hacer otro. */
    @Test fun cancelarEntreCambiarYEscribir() = runBlocking {
        val s = abre()
        try {
            val cambiado = CompletableDeferred<Unit>()
            val guarda = launch {
                val resultado = LongArray(2)
                try {
                    s.usar({ }) { usada(it, "a", resultado) }
                    cambiado.complete(Unit)
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) { s.usar({ }) { NucleoSesion.sesionDescartar(it, resultado[0]) } }
                }
            }
            cambiado.await()
            assertEquals(Codigo.CAMBIO_MIENTRAS, codigo { runBlocking { s.usar({ }) { usada(it, "b") } } })
            guarda.cancel()
            guarda.join()
            assertEquals(1L, s.usar({ }) { revision(it) })
            val resultado = LongArray(2)
            assertNotNull(s.usar({ }) { usada(it, "b", resultado) })
            s.usar({ }) { NucleoSesion.sesionConfirmar(it, resultado[0]) }
            assertEquals(2L, s.usar({ }) { revision(it) })
        } finally {
            s.soltarLuego()
        }
    }

    private fun aCero(hecho: Any?) {
        when (hecho) {
            is ByteArray -> hecho.fill(0)
            is LongArray -> hecho.fill(0)
            is CharArray -> hecho.fill('\u0000')
            is Pair<*, *> -> { aCero(hecho.first); aCero(hecho.second) }
        }
    }

    private fun sinBorrar(hecho: Any?): Int = when (hecho) {
        is ByteArray -> hecho.count { it.toInt() != 0 }
        is LongArray -> hecho.count { it != 0L }
        is CharArray -> hecho.count { it.code != 0 }
        is Pair<*, *> -> sinBorrar(hecho.first) + sinBorrar(hecho.second)
        else -> throw AssertionError("no se sabe qué es")
    }

    /** Si se cancela mientras el núcleo trabaja, lo que da no llega a nadie y se borra. */
    @Test fun cancelarBorraLoDevuelto() = runBlocking {
        val s = abre()
        try {
            val dan = listOf<(Long) -> Any>(
                NucleoSesion::sesionCopiaClave,
                NucleoSesion::sesionEstado,
                { id -> NucleoSesion.entradasParaKotlinTemporal(id, LongArray(1)) },
                // Lo que da la 3.13: la lista junto con su revisión.
                { id -> LongArray(1).let { r -> NucleoSesion.entradasParaKotlinTemporal(id, r) to r } },
            )
            for (da in dan) for (deriva in listOf(false, true)) {
                var dado: Any? = null
                val dentro = CompletableDeferred<Unit>()
                val sigue = CountDownLatch(1)
                val bloque = { id: Long ->
                    dentro.complete(Unit)
                    sigue.await()
                    da(id).also { dado = it }
                }
                var borrado: Any? = null
                val lee = launch {
                    if (deriva) s.derivar({ borrado = it }, bloque) else s.usar(::aCero, bloque)
                    currentCoroutineContext().ensureActive()
                }
                dentro.await()
                lee.cancel()
                sigue.countDown()
                lee.join()
                val quedan = sinBorrar(dado)
                // `KdfLock.derive` entrega lo hecho aunque se cancele, así que lo borra quien llama: aquí, nadie.
                if (deriva) assertNull(borrado) else assertEquals(0, quedan)
            }
        } finally {
            s.soltarLuego()
        }
    }

    /** Un número reservado justo antes de cancelar no se queda sin dueño: con cinco perdidos no habría sitio para el sexto. */
    @Test fun cancelarNadaMasReservar() = runBlocking {
        repeat(5) {
            launch {
                val s = withContext(NonCancellable) { SesionBoveda.reservar().also { this@launch.coroutineContext.job.cancel() } }
                try {
                    currentCoroutineContext().ensureActive()
                    throw AssertionError("no se ha cancelado")
                } finally {
                    s.soltarLuego()
                }
            }.join()
        }
        abre().soltarLuego()
        // Y si se cancela dentro de la propia reserva, la suelta ella.
        repeat(5) {
            // Se cancela con el número ya reservado, justo antes de que `reservar` siga. El núcleo no empieza hasta que ella espera: si acabara
            // antes, seguiría sin volver a pasar por aquí.
            val espera = CountDownLatch(1)
            val alVolver = object : CoroutineDispatcher() {
                var veces = 0

                override fun dispatch(context: CoroutineContext, block: Runnable) {
                    if (++veces == 2) context.job.cancel()
                    NucleoHilos.sesion.dispatch(context) {
                        block.run()
                        espera.countDown()
                    }
                }
            }
            val r = launch(alVolver) { SesionBoveda.reservar(AlDespachar(espera::await)) }
            r.join()
            assertEquals(2, alVolver.veces)
            assertTrue(r.isCancelled)
        }
        abre().soltarLuego()
    }

    /** Todo lo que espera o trabaja corre en los hilos del núcleo; en el de quien llama, solo bloquear. */
    @Test fun elHiloPrincipalNoLlamaAlNucleo() = runBlocking {
        val hilo = AlDespachar()
        val s = SesionBoveda.reservar(hilo)
        assertEquals("reservar", 1, hilo.hechos.size)
        val quienes = CopyOnWriteArrayList<Thread>()
        s.derivar({ }) { id -> quienes += Thread.currentThread(); NucleoSesion.sesionDescartar(id, conMaestra(id, archivo)) }
        s.usar({ }) { quienes += Thread.currentThread(); revision(it) }
        s.bloquear(false)
        // Ya está bloqueada, sin que nadie más haya corrido.
        val antes = hilo.hechos.size
        s.soltarLuego()
        while (hilo.hechos.size == antes) delay(1)
        assertEquals(antes + 1, hilo.hechos.size)
        for (t in quienes + hilo.hechos) {
            assertTrue(t.name, t.name == "clavero-nucleo-1" || t.name == "clavero-nucleo-2")
            assertTrue(t.isDaemon)
        }
        assertEquals(Codigo.BLOQUEADA, codigo { runBlocking { s.usar({ }) { revision(it) } } })
    }

    /**
     * Si soltarla no se puede ni lanzar (sin memoria), no lanza nada y no pierde el sitio: la siguiente reserva la suelta antes. Cinco veces con la
     * maestra mala, que dejan un número que nunca ha tenido bóveda, y cinco con ella abierta y bloqueada.
     */
    @Test fun soltarLuegoSinPoderLanzar() = runBlocking {
        val hilo = AlDespachar()
        suspend fun sinLanzar(s: SesionBoveda) {
            hilo.falla = true
            // Dos veces: solo se apunta una.
            s.soltarLuego()
            s.soltarLuego()
            hilo.falla = false
        }
        repeat(5) {
            val s = withContext(NonCancellable) { SesionBoveda.reservar(hilo) }
            assertEquals(Codigo.AUTENTICACION, codigo { runBlocking { s.derivar({ }) { conMaestra(it, archivo, "mala") } } })
            sinLanzar(s)
        }
        repeat(5) {
            val s = abre(hilo)
            s.bloquear(false)
            sinLanzar(s)
        }
        val s = abre(hilo)
        assertEquals(1L, s.usar({ }) { revision(it) })
        s.soltarLuego()
        s.soltarLuego()
        // Con lo que se ha soltado ya no hay nada suyo.
        abre(hilo).soltarLuego()
    }

    /** El hilo del núcleo, que apunta dónde corre cada trabajo y puede no admitirlo, como sin memoria. */
    private class AlDespachar(private val antes: () -> Unit = {}) : CoroutineDispatcher() {
        val hechos = CopyOnWriteArrayList<Thread>()

        @Volatile var falla = false

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (falla) throw OutOfMemoryError("de prueba")
            NucleoHilos.sesion.dispatch(context) {
                // Antes: quien espera puede seguir en cuanto acaba.
                hechos += Thread.currentThread()
                antes()
                block.run()
            }
        }
    }

    private companion object {
        const val MAESTRA = "maestra-de-prueba"
        const val MONTON = 1024L * 1024
        const val MIB = 1024 * 1024
        const val MUCHAS = 1_000_000
        const val A_LA_PAPELERA = 4
        const val USADA = 11
        val COSTE = intArrayOf(8, 1, 1)

        /** Con un sustituto suelto: en el archivo es un «?». */
        const val NOMBRE = "c? ñ🔑"
        const val ETIQUETA = "0123456789abcdef0123456789abcdef"
        const val DIA = 24L * 60 * 60 * 1000

        /** Tres en la papelera: el día 40, la primera y la segunda llevan más de 30 días; el 39, solo la primera. La tercera, nunca. */
        const val PAPELERA = """{"entries":[{"id":"a","type":"NOTE","title":"uno","createdAt":1,"updatedAt":1,"deletedAt":${1 * DIA}},{"id":"b","type":"NOTE","title":"dos","createdAt":1,"updatedAt":1,"deletedAt":${9 * DIA + DIA / 2}},{"id":"c","type":"NOTE","title":"tres","createdAt":1,"updatedAt":1,"deletedAt":${20 * DIA}}],"vaultTag":"$ETIQUETA","name":"casa"}"""
        const val NOMBRE_JSON = "c\\ud83d ñ🔑"
        const val DATOS = """{"entries":[{"id":"a","type":"NOTE","title":"uno","createdAt":1,"updatedAt":1,"attachments":[{"id":"f","name":"foto","size":3,"sha256":"abababababababababababababababababababababababababababababababab","key":"AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="}]},{"id":"b","type":"NOTE","title":"dos","notes":"nota-b","createdAt":1,"updatedAt":1}],"lastCheckedBackupAt":77,"vaultTag":"$ETIQUETA","name":"$NOMBRE_JSON"}"""
    }
}
