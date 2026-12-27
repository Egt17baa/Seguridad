// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebaabort

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

/**
 * Task 1.6 of part 1 (the FA0-10 gate): what the test variant's screen looks for in the crash report. Only in the
 * pruebaAbort variant, which is never published; run with `:app:testPruebaAbortUnitTest --tests 'app.seguridad.pruebaabort.*'`.
 */
class InformeDeCierreTest {
    private fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

    /** The same bytes as `los_patrones_son_los_fijados` in nucleo/src/prueba_abort.rs. */
    @Test
    fun losPatronesSonLosDelNucleo() {
        assertArrayEquals(bytes(0x95, 0xCE, 0x03, 0x44, 0xB9, 0xF2, 0x37, 0x68, 0xAD, 0xE6, 0xDB, 0x1C, 0x51, 0x8A, 0xCF, 0x00), patron(PILA))
        assertArrayEquals(bytes(0xEA, 0x2F, 0x60, 0xA5, 0x9E, 0xD3, 0x14, 0x49, 0x82, 0xC7, 0x38, 0x7D, 0xB6, 0xEB, 0x2C, 0x61), patron(MONTON))
        assertEquals(0xAE7530FFBA410CCBuL.toLong(), valorRegistro())
    }

    /** tombstone.proto: `Register.u64` is a uint64, so the report holds it as a varint (LEB128), not as 8 raw bytes. */
    @Test
    fun elRegistroSeBuscaComoVarint() {
        assertArrayEquals(bytes(0xCB, 0x99, 0x84, 0xD2, 0xFB, 0x9F, 0xCC, 0xBA, 0xAE, 0x01), varint(valorRegistro()))
        assertArrayEquals(bytes(0x00), varint(0))
        assertArrayEquals(bytes(0x7F), varint(127))
        assertArrayEquals(bytes(0x80, 0x01), varint(128))
        assertArrayEquals(bytes(0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0x01), varint(-1))
    }

    @Test
    fun cuentaSinSolaparYEnLosBordes() {
        val a = bytes(1, 2)
        assertEquals(0, contar(ByteArray(0), a))
        assertEquals(1, contar(bytes(1, 2), a))
        assertEquals(2, contar(bytes(1, 2, 1, 2), a))
        assertEquals(1, contar(bytes(0, 1, 2, 1), a))
        assertEquals(1, contar(bytes(1, 1, 1), bytes(1, 1)))
        assertEquals(0, contar(bytes(1), a))
    }

    /**
     * The core's .so has no DT_SONAME and is mapped from base.apk (stored uncompressed), so the report may never name
     * libclavero_nucleo.so; the sign that the report is this test's is the app's own package (its process name).
     */
    @Test
    fun recuentaCadaSitioYSiElInformeEsDeEstaApp() {
        val paquete = "io.github.egt17baa.clavero.pruebaabort"
        val informe = patron(PILA) + byteArrayOf(9) + patron(PILA) + patron(MONTON) + byteArrayOf(0x10) + varint(valorRegistro()) +
            paquete.toByteArray()
        assertEquals(Recuento(pila = 2, monton = 1, registro = 1, deEstaApp = true), recontar(informe, paquete))
        assertEquals(4, recontar(informe, paquete).total)
        val nada = recontar(ByteArray(300) { it.toByte() }, paquete)
        assertEquals(Recuento(pila = 0, monton = 0, registro = 0, deEstaApp = false), nada)
        // A copy cut at either end is not counted: the report's windows can start in the middle of one.
        assertEquals(0, recontar(patron(PILA).copyOfRange(1, LARGO) + patron(PILA).copyOfRange(0, LARGO - 1), paquete).pila)
    }

    @Test
    fun leeConTope() {
        assertArrayEquals(bytes(1, 2, 3), leerConTope(ByteArrayInputStream(bytes(1, 2, 3)), 3))
        assertNull(leerConTope(ByteArrayInputStream(bytes(1, 2, 3, 4)), 3))
        assertArrayEquals(ByteArray(0), leerConTope(ByteArrayInputStream(ByteArray(0)), 3))
        val grande = ByteArray(200_000) { (it % 251).toByte() }
        assertArrayEquals(grande, leerConTope(ByteArrayInputStream(grande), 200_000))
    }

    private fun gzip(datos: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(datos) }
        return out.toByteArray()
    }

    /** Review m-2: a report that starts with 1f 8b is read through GZIPInputStream, with the limit on what it inflates to. */
    @Test
    fun unInformeComprimidoSeLeeDescomprimido() {
        val claro = patron(PILA) + patron(MONTON) + ByteArray(1000)
        val plano = leerInforme(ByteArrayInputStream(claro), 2000)!!
        assertArrayEquals(claro, plano.bytes)
        assertFalse(plano.comprimido)
        val comprimido = leerInforme(ByteArrayInputStream(gzip(claro)), 2000)!!
        assertArrayEquals(claro, comprimido.bytes)
        assertTrue(comprimido.comprimido)
        // The limit counts the inflated bytes: a small gzip that inflates past it is refused.
        assertNull(leerInforme(ByteArrayInputStream(gzip(ByteArray(10_000))), 2000))
        // One byte, or 1f alone, is not gzip.
        assertArrayEquals(bytes(0x1F), leerInforme(ByteArrayInputStream(bytes(0x1F)), 10)!!.bytes)
        assertArrayEquals(ByteArray(0), leerInforme(ByteArrayInputStream(ByteArray(0)), 10)!!.bytes)
    }

    /** Review m-3: the limit is 8 MiB (a ByteArrayOutputStream can peak near three times it), and the text says so. */
    @Test
    fun elTopeEsDe8MiB() {
        assertEquals(8 * 1024 * 1024, TOPE_DEL_INFORME)
        assertTrue(demasiadoGrande("1-1-2027"), "más de 8 MiB" in demasiadoGrande("1-1-2027"))
    }

    /** Review m-1: an error before finding the crash has its own line, without a date. */
    @Test
    fun unErrorAntesDeEncontrarElCierreTieneSuTexto() {
        assertEquals("Android no deja leer los cierres de esta app.", noSeLee(null))
        assertEquals("No se ha podido leer el informe del cierre del 1-1-2027.", noSeLee("1-1-2027"))
    }

    @Test
    fun elTextoDiceSiVeniaComprimido() {
        val r = Recuento(pila = 1, monton = 0, registro = 0, deEstaApp = true)
        assertEquals(
            "Informe del 9-12-2026 10:31, de 50 bytes (venía comprimido), de esta app. Patrón: encontrado 1 vez (pila: 1, montón: 0, registro: 0).",
            textoDelRecuento("9-12-2026 10:31", 50, r, comprimido = true),
        )
    }

    @Test
    fun elTextoDiceEncontradoONoEncontrado() {
        val encontrado = textoDelRecuento("9-12-2026 10:31", 123_456, Recuento(pila = 3, monton = 1, registro = 0, deEstaApp = true))
        assertEquals(
            "Informe del 9-12-2026 10:31, de 123456 bytes, de esta app. Patrón: encontrado 4 veces (pila: 3, montón: 1, registro: 0).",
            encontrado,
        )
        val una = textoDelRecuento("9-12-2026 10:31", 10, Recuento(pila = 0, monton = 0, registro = 1, deEstaApp = true))
        assertTrue(una, "encontrado 1 vez (" in una)
        val no = textoDelRecuento("9-12-2026 10:31", 10, Recuento(pila = 0, monton = 0, registro = 0, deEstaApp = false))
        assertEquals(
            "Informe del 9-12-2026 10:31, de 10 bytes, sin el nombre de esta app: puede que no sea el de esta prueba. Patrón: no encontrado.",
            no,
        )
        assertFalse(no, "encontrado " in no.replace("no encontrado", ""))
    }

    /** R6-4: a close by the core's guard is an exit of its own with status 128 + signal, for its eight signals only. */
    @Test
    fun laMarcaDeLaGuarda() {
        assertEquals(1, android.app.ApplicationExitInfo.REASON_EXIT_SELF)
        assertEquals(setOf(4, 5, 6, 7, 8, 11, 16, 31), SENALES.keys)
        for (senal in SENALES.keys) assertEquals(senal, senalDeLaGuarda(SALIDA_PROPIA, 128 + senal))
        // Killed by the signal (REASON_SIGNALED), a native crash, a normal exit and other statuses are not the guard's.
        assertNull(senalDeLaGuarda(2, 6))
        assertNull(senalDeLaGuarda(2, 134))
        assertNull(senalDeLaGuarda(5, 134))
        for (estado in listOf(0, 1, 6, 128, 129, 131, 137, 143, 163, 255)) assertNull("$estado", senalDeLaGuarda(SALIDA_PROPIA, estado))
    }

    @Test
    fun laLineaDeLaGuarda() {
        assertEquals(
            "Cierre del 22-12-2026 10:31:00 por la guarda: señal 6 (SIGABRT), estado 134. Android no da a la app ningún informe de él.",
            cierreDeLaGuarda("22-12-2026 10:31:00", 6, hayInforme = false),
        )
        assertTrue(cierreDeLaGuarda("1-1-2027", 11, hayInforme = true).endsWith("señal 11 (SIGSEGV), estado 139. Pero Android da a la app un informe de él."))
        assertEquals("El último cierre, del 1-1-2027, no es de esta prueba (motivo 10, estado 0). Repítela.", otroCierre("1-1-2027", 10, 0))
    }

    /**
     * CSI-3 of the review: Android ties a tombstone only to a close with REASON_CRASH_NATIVE, so a report of the process
     * the guard closed would be another entry of the list, with the same pid and never the guard's own.
     */
    @Test
    fun unInformeDelMismoProcesoSeBuscaEnTodaLaLista() {
        assertEquals(CIERRE_NATIVO, android.app.ApplicationExitInfo.REASON_CRASH_NATIVE)
        val guarda = 77 to SALIDA_PROPIA
        assertFalse(hayInformeDe(77, listOf(guarda)))
        assertFalse(hayInformeDe(77, emptyList()))
        assertTrue(hayInformeDe(77, listOf(guarda, 77 to CIERRE_NATIVO)))
        assertTrue(hayInformeDe(77, listOf(77 to CIERRE_NATIVO, guarda)))
        // The control's, of another process, and a close of the same pid for another reason are not it.
        assertFalse(hayInformeDe(77, listOf(guarda, 76 to CIERRE_NATIVO, 77 to 10)))
    }

    private val boton = Rect(100f, 200f, 300f, 250f)

    /** R65-6 and R67: every tap counts once, when it goes down (0), and those with another window over them (flag 1) apart; and how it ends. */
    @Test
    fun cuentaLosToquesYComoAcaban() {
        val t = Toques()
        val nada = listOf("Toques: 0; tapados: 0.", "Soltados: 0; anulados: 0.", "En un botón: 0; con foco: 0.", "Movidos: 0; a los 0 ms.")
        assertEquals(nada, t.lineas())
        t.coloca(0, boton)
        t.dibuja(1000)
        t.evento(accion = 0, marcas = 0, donde = Offset(200f, 220f), cuando = 3500, foco = true)
        assertEquals(listOf("Toques: 1; tapados: 0.", "Soltados: 0; anulados: 0.", "En un botón: 1; con foco: 1.", "Movidos: 0; a los 2500 ms."), t.lineas())
        // Up (1) and cancel (3) end it; move and a second finger do nothing.
        for (accion in listOf(1, 2, 3, 5, 6)) t.evento(accion, marcas = 1, donde = Offset(200f, 220f), cuando = 3600, foco = true)
        assertEquals(listOf("Toques: 1; tapados: 0.", "Soltados: 1; anulados: 1.", "En un botón: 1; con foco: 1.", "Movidos: 0; a los 2500 ms."), t.lineas())
        // 2 is partially obscured: Android does not filter it. In a gap, without the focus.
        for (marcas in 1..3) t.evento(0, marcas, Offset(200f, 260f), cuando = 4000, foco = false)
        assertEquals(listOf("Toques: 4; tapados: 2.", "Soltados: 1; anulados: 1.", "En un botón: 1; con foco: 1.", "Movidos: 0; a los 3000 ms."), t.lineas())
        // The lines never pass for one that fa0-10.sh looks for, and `textos` cuts at 40.
        for (l in nada + t.lineas()) for (otro in listOf(SIN_PULSAR, LEER, COMPROBAR_ART, ART_BIEN) + Modo.entries.map { it.boton }) assertFalse(otro, l in otro || otro in l)
        val largo = Toques().apply { dibuja(0); coloca(0, boton); dibuja(1); repeat(1000) { coloca(0, boton.translate(0f, it + 1f)); dibuja(2) }; repeat(1000) { evento(0, 1, Offset.Zero, 9_999_999, true) } }
        for (l in largo.lineas()) assertTrue(l, l.length <= 40)
    }

    /** R67: a move is a frame in which some button has changed place since the first one drawn, however many buttons, up to the tap. */
    @Test
    fun cuentaLasVecesQueSeMuevenLosBotones() {
        val t = Toques()
        fun toca() = t.evento(0, 0, Offset(200f, 220f), cuando = 1500, foco = true).let { t.lineas()[2] to t.lineas()[3] }
        // Drawn without buttons yet, and placed twice before the first drawing: neither is a move.
        t.dibuja(900)
        t.coloca(0, boton.translate(0f, 9f))
        t.coloca(0, boton)
        t.coloca(1, boton.translate(0f, 60f))
        t.dibuja(1000)
        t.coloca(0, boton)
        t.dibuja(1010)
        assertEquals("En un botón: 1; con foco: 1." to "Movidos: 0; a los 500 ms.", toca())
        // The two of them at once, one move; and it still counts with no drawing before the tap.
        t.coloca(0, boton.translate(0f, 100f))
        t.coloca(1, boton.translate(0f, 160f))
        t.dibuja(1020)
        t.coloca(0, boton.translate(0f, 90f))
        assertEquals("En un botón: 1; con foco: 2." to "Movidos: 2; a los 500 ms.", toca())
        // What moves after the tap waits for the next one.
        t.coloca(0, boton)
        t.dibuja(1600)
        assertEquals("Movidos: 2; a los 500 ms.", t.lineas()[3])
        assertEquals("En un botón: 2; con foco: 3." to "Movidos: 3; a los 500 ms.", toca())
    }

    /** The numbers and names of the modes and the signals are the core's. */
    @Test
    fun losModosYLasSenalesSonLosDelNucleo() {
        fun nucleo(nombre: String) = generateSequence(java.io.File(".").absoluteFile) { it.parentFile }
            .map { java.io.File(it, "nucleo/src/$nombre") }.first { it.isFile }.readText()
        val modos = Regex("""const (\w+): jint = (\d+);""").findAll(nucleo("prueba_abort.rs")).associate { it.groupValues[1] to it.groupValues[2].toInt() }
        assertEquals(mapOf("CONTROL" to 0, "ABORTAR" to 1, "NULO" to 2, "TRAMPA" to 3), modos)
        assertEquals(modos.values.toList(), Modo.entries.map { it.valor })
        val senales = nucleo("cierre.rs").substringAfter("const SENALES").substringBefore("];")
        assertEquals(SENALES.values.toSet(), Regex("""libc::(SIG\w+)""").findAll(senales).map { it.groupValues[1] }.toSet())
    }

    /** R35-2: what ART has to answer is what this JVM answers, which is what the diferenciales compare the core with. */
    @Test
    fun laPlataformaDeLaJvm() {
        assertEquals(RESPUESTAS_DE_LA_JVM, respuestasDeLaPlataforma())
        assertNull(plataformaDistinta())
    }

    /**
     * R69-7: how bad UTF-8 is replaced. On the JVM the rule of Android fails only in the closed list, and ART has to be right in all of it
     * (`comprobarArt`, in fa0-10.sh).
     */
    @Test
    fun elUtf8QueSustituye() {
        assertNull("the JVM, with its list", sustitucionDistinta(comoLaJvm = true))
        assertEquals("leer EDA080 da 1, leer EDA081 da 1, leer EDA082 da 1", sustitucionDistinta())
        for ((hex, android, jvm) in listOf(Triple("eda080", 3, 1), Triple("eda0", 2, 1), Triple("eda041", 3, 2), Triple("edbfbf", 3, 1), Triple("eda080edb080", 6, 2), Triple("ed9fbf", 1, 1), Triple("e18041", 2, 2), Triple("f09080", 1, 1), Triple("c080", 2, 2), Triple("f4908080", 4, 4))) {
            assertEquals(hex, listOf(android, jvm), listOf(false, true).map { leerSustituyendo(hex.hexToByteArray(), it).length })
        }
        // Only those: with the surrogates read as Android does, the JVM answers by the rule.
        val hayLista = Regex("^(?:..)*ED[AB]")
        assertNull(sustitucionDistinta(leer = { b -> if (hayLista.containsMatchIn(b.toHexString(HexFormat.UpperCase))) leerSustituyendo(b, false) else String(b, Charsets.UTF_8) }))
        // It would see another way of writing one.
        assertEquals("escribir [d800], escribir [d801], escribir [d802]", sustitucionDistinta(comoLaJvm = true, escribir = { t -> t.toByteArray(Charsets.UTF_16LE).toString(Charsets.UTF_16LE).toByteArray() }))
        assertEquals("61F09F98803F3F", escribirSustituyendo("a\uD83D\uDE00\uDC00\uD800").toHexString(HexFormat.UpperCase))
    }

    /** On the JVM the checks pass too, so a failure on Android is Android's. The white space and the replaced UTF-8 are Android's: the JVM differs (R35-1, R69-7). */
    @Test
    fun lasComprobacionesDeArt() {
        assertTrue("nulo", nuloDaExcepcion())
        assertTrue("pila", pilaDaExcepcion())
        assertTrue("recolector", recolectaConHilosLeyendo())
        assertEquals(ART_MAL + "espacios (solo Android: ninguno; solo el núcleo: U+180E), UTF-8 que sustituye (leer EDA080 da 1, leer EDA081 da 1, leer EDA082 da 1).", comprobarArt())
        val android = { c: Char -> c.isWhitespace() || c == '\u180E' }
        assertNull(espaciosDistintos(android))
        assertEquals("solo Android: ninguno; solo el núcleo: U+00A0", espaciosDistintos { android(it) && it != '\u00A0' })
        assertEquals("solo Android: U+200B; solo el núcleo: ninguno", espaciosDistintos { android(it) || it == '\u200B' })
    }
}
