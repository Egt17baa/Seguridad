// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.pk.Identity
import app.seguridad.crypto.pk.parseCard
import app.seguridad.crypto.pk.signFile
import app.seguridad.crypto.pk.signText
import app.seguridad.crypto.pk.verify
import app.seguridad.crypto.pk.verifyFileSignature
import app.seguridad.crypto.pk.verifySignedText
import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoException
import app.seguridad.nucleo.NucleoNativo
import app.seguridad.nucleo.NucleoPk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.bouncycastle.crypto.Signer
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.bouncycastle.crypto.signers.Ed25519phSigner
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.math.BigInteger
import java.security.MessageDigest
import java.text.Normalizer
import kotlin.random.Random
import app.seguridad.oraculo.crypto.pk.Identity as IdentidadLa212
import app.seguridad.oraculo.crypto.pk.normalizeSignedText as normalizaLa212
import app.seguridad.oraculo.crypto.pk.signText as firmaTextoLa212
import app.seguridad.oraculo.crypto.pk.verify as verificaLa212
import app.seguridad.oraculo.crypto.pk.verifyFileSignature as verificaArchivoLa212
import app.seguridad.oraculo.crypto.pk.verifySignedText as compruebaTextoLa212

/**
 * 3.0, parte 2, tareas 2.8 y 2.9: qué firmas de Ed25519 da por buenas Rust y cuáles la v2.1.2 (Bouncy Castle). La regla es la DD-1
 * (R16-2, R17-4): Rust nunca acepta una que Bouncy Castle rechaza, y solo rechaza de más las hechas a propósito con puntos
 * de orden pequeño o mixto. Los mismos vectores van también en `nucleo/src/pk/tests.rs`.
 */
class FirmasDiferencialTest {
    private val contexto = "seguridad-file-sig-v1"
    private val nada = ByteArray(0)

    @Before fun conElNucleo() = assertTrue(Nucleo.cargar())

    private fun lineas(archivo: String) =
        requireNotNull(javaClass.getResource("/vectors/$archivo")).readText().lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }

    private val rfc8032 = lineas("rfc8032.txt").associate { it.substringBefore('=') to it.substringAfter('=').hexToByteArray() }

    /** Lo que dice Bouncy Castle, con la clave leída como en la v2.1.2 (`decodeEdPublic` y `verify`). */
    private fun conBouncyCastle(verificador: Signer, clave: ByteArray, mensaje: ByteArray, firma: ByteArray): Boolean {
        val publica = try {
            Ed25519PublicKeyParameters(clave, 0)
        } catch (_: IllegalArgumentException) {
            return false
        }
        verificador.init(false, publica)
        verificador.update(mensaje, 0, mensaje.size)
        return verificador.verifySignature(firma)
    }

    @Test fun losVectoresDelRfc8032() {
        for (prueba in listOf("test1", "test2", "test3", "test1024", "sha-abc")) {
            val (clave, mensaje, firma) = listOf("public", "message", "signature").map { rfc8032.getValue("ed25519-$prueba.$it") }
            assertTrue(prueba, NucleoPk.firmaVerificar(clave, nada, mensaje, firma))
            // La etiqueta y los datos son un solo mensaje, se corte por donde se corte.
            for (corte in listOf(0, mensaje.size / 2, mensaje.size)) assertTrue("$prueba, $corte", NucleoPk.firmaVerificar(clave, mensaje.copyOf(corte), mensaje.copyOfRange(corte, mensaje.size), firma))
            assertFalse(prueba, NucleoPk.firmaVerificar(clave, byteArrayOf(0), mensaje, firma))
        }
    }

    /** Las firmas con contexto de `rfc8032.txt`, que no son del RFC, son las que hace Bouncy Castle. */
    @Test fun lasFirmasConContextoSonDeBouncyCastle() {
        val clave = Ed25519PrivateKeyParameters(rfc8032.getValue("ed25519ph-abc.secret"), 0)
        val mensaje = rfc8032.getValue("ed25519ph-abc.message")
        for (c in listOf(contexto, "seguridad-file-msg-sig-v1")) {
            val firma = Ed25519phSigner(c.toByteArray()).run { init(true, clave); update(mensaje, 0, mensaje.size); generateSignature() }
            assertArrayEquals(c, rfc8032.getValue("ed25519ph-abc.signature.$c"), firma)
        }
    }

    /**
     * `ed25519-frontera.txt`, sin fiarse de lo que dice: se recalculan las dos columnas, la `rust` por el puente. Los casos de
     * Ed25519ph son además firmas de archivo: donde los dos lados coinciden, la app da lo mismo que la v2.1.2, también el texto
     * del error; y donde Rust rechaza de más, dice que la firma no es válida.
     *
     * Límite con nombre: los 80 casos con una clave o un R no canónicos que no son de orden pequeño solo prueban que nadie los
     * acepta. No se puede fabricar una firma que cumpla la ecuación con ellos.
     */
    @Test fun casosFrontera() {
        val cuenta = HashMap<String, Int>()
        for (linea in lineas("ed25519-frontera.txt")) {
            val campos = linea.split(' ')
            assertEquals(linea, 7, campos.size)
            val (nombre, categoria) = campos
            val (clave, firma, mensaje) = campos.subList(2, 5).map(String::hexToByteArray)
            val bc = campos[5] == "si"
            val rust = campos[6] == "si"
            val puro = nombre.startsWith("puro-")
            assertEquals("$nombre, bc", bc, conBouncyCastle(if (puro) Ed25519Signer() else Ed25519phSigner(contexto.toByteArray()), clave, mensaje, firma))
            assertEquals("$nombre, rust", rust, if (puro) NucleoPk.firmaVerificar(clave, nada, mensaje, firma) else archivo(clave, mensaje, firma))
            if (!puro) {
                val suelta = SGSIG + clave + firma
                val hoy = desenlace { verifyFileSignature(ByteArrayInputStream(mensaje), suelta).toHexString() }
                val la212 = desenlace { verificaArchivoLa212(ByteArrayInputStream(mensaje), suelta).toHexString() }
                if (bc == rust) assertEquals(nombre, la212, hoy)
                else assertEquals(nombre, desenlace { throw CryptoFailure("La firma no es válida: el archivo ha cambiado o no es de quien dice") }, hoy)
            }
            val partes = categoria.split('+')
            val pequenoOMixto = partes.any { it in setOf("a-mixto", "r-mixto", "a-orden-pequeno", "r-orden-pequeno") }
            assertFalse("$nombre: Rust acepta lo que la v2.1.2 rechaza", rust && !bc)
            if (bc && !rust) assertTrue("$nombre: $categoria", pequenoOMixto)
            for (que in listOfNotNull(if (puro) "puro" else "ph", "de más".takeIf { bc && !rust }, "solo no canónico".takeIf { "no-canonico" in partes && !pequenoOMixto }))
                cuenta.merge(que, 1, Int::plus)
        }
        assertEquals(mapOf("puro" to 596, "ph" to 272, "de más" to 209, "solo no canónico" to 80), cuenta)
    }

    /**
     * Las firmas de archivo (Ed25519ph) con A y R de orden primo, mixto y pequeño, fabricadas con [PuntoDeEd25519]: Rust da por
     * buenas justo las que dice la regla de la DD-1, calculada aquí sin ninguna biblioteca (la ecuación exacta, sin A ni R de
     * orden pequeño), y ninguna que la v2.1.2 rechace. Con S correcta, con L sumada y equivocada.
     */
    @Test fun losArchivosDeOrdenMixto() {
        val azar = Random(30)
        fun escalar() = PuntoDeEd25519.numero(azar.nextBytes(32)).mod(PuntoDeEd25519.L)
        val torsion = generateSequence(PuntoDeEd25519.CERO) { it + PuntoDeEd25519.DE_ORDEN_8 }.take(8).toList()
        // Los de escalar 0 son los de orden pequeño.
        fun puntos(cuantos: Int) = (listOf(BigInteger.ZERO) + List(cuantos) { escalar() }).map { e -> (PuntoDeEd25519.BASE * e).let { p -> e to torsion.map { (p + it).bytes() } } }
        val largos = listOf(0, 1, 111, 112, 128, 16_383, 16_384, 16_385, 40_000)
        val dom = "SigEd25519 no Ed25519 collisions".toByteArray() + byteArrayOf(1, contexto.length.toByte()) + contexto.toByteArray()
        fun sha512(b: ByteArray) = MessageDigest.getInstance("SHA-512").digest(b)
        val cuenta = HashMap<String, Int>()
        val claves = puntos(5)
        val erres = puntos(12)
        for ((a, enA) in claves) for (i in 0..7) for ((r, enR) in erres) for (j in 0..7) {
            val datos = azar.nextBytes(largos.random(azar))
            val k = PuntoDeEd25519.numero(sha512(dom + enR[j] + enA[i] + sha512(datos))).mod(PuntoDeEd25519.L)
            val s = (r + k * a).mod(PuntoDeEd25519.L)
            val como = azar.nextInt(8)
            val firma = enR[j] + PuntoDeEd25519.enBytes(when (como) { 0 -> s + PuntoDeEd25519.L; 1 -> (s + BigInteger.ONE).mod(PuntoDeEd25519.L); else -> s })
            val seAnula = (k.toInt() * i + j) and 7 == 0
            val rara = i != 0 || j != 0
            val vale = como > 1 && seAnula && a.signum() != 0 && r.signum() != 0
            val que = "a $a + $i, r $r + $j, ${datos.size} bytes, $como"
            val suelta = SGSIG + enA[i] + firma
            val bc = desenlace { verificaArchivoLa212(ByteArrayInputStream(datos), suelta).toHexString() }
            val hoy = desenlace { verifyFileSignature(ByteArrayInputStream(datos), suelta).toHexString() }
            assertEquals(que, vale, hoy is Desenlace.Bien)
            assertEquals("$que, por el puente", vale, archivo(enA[i], datos, firma))
            assertFalse("$que: Rust acepta lo que la v2.1.2 rechaza", vale && bc is Desenlace.Mal)
            // Lo que puede hacer la app, sin torsión, da lo mismo en los dos lados.
            if (!rara && a.signum() != 0 && r.signum() != 0) assertEquals(que, bc, hoy)
            cuenta.merge(if (vale) (if (rara) "rara que vale" else "normal que vale") else if (bc is Desenlace.Bien) "de más" else "ninguno", 1, Int::plus)
        }
        println("losArchivosDeOrdenMixto: $cuenta")
        assertEquals(6 * 8 * 13 * 8, cuenta.values.sum())
        for ((c, n) in listOf("normal que vale" to 30, "rara que vale" to 200, "de más" to 1_000, "ninguno" to 500)) assertTrue("$c: $cuenta", (cuenta[c] ?: 0) >= n)
    }

    /** Si [firma] es la del archivo [datos] con la clave [clave], por el puente. */
    private fun archivo(clave: ByteArray, datos: ByteArray, firma: ByteArray): Boolean = try {
        val id = NucleoPk.firmaArchivoNuevaVerificar(SGSIG + clave + firma)
        try {
            NucleoPk.firmaArchivoDatos(id, datos, datos.size)
            assertArrayEquals(clave, NucleoPk.firmaArchivoVerificar(id))
            true
        } finally {
            NucleoPk.firmaArchivoSoltar(id)
        }
    } catch (e: NucleoException) {
        assertTrue("${e.codigo}", e.codigo == Codigo.CLAVE_PUBLICA_NO_VALIDA || e.codigo == Codigo.FIRMA_NO_VALIDA)
        false
    }

    private fun codigo(f: () -> Unit) = assertThrows(NucleoException::class.java) { f() }.codigo

    /** I-2: el archivo se termina una vez; después no vale ni para más datos ni para otro final. Y cada uno, para lo suyo. */
    @Test fun unArchivoSeTerminaUnaVez() = Identity(ByteArray(32) { 9 }).use { yo ->
        val datos = ByteArray(100) { it.toByte() }
        val sgsig = signFile(ByteArrayInputStream(datos), yo)
        val semilla = ByteArray(32) { 9 }
        val mio = NucleoPk.identidadNueva(semilla, ByteArray(32), ByteArray(1216))
        val firmar = NucleoPk.firmaArchivoNueva()
        val mirar = NucleoPk.firmaArchivoNuevaVerificar(sgsig)
        try {
            for (largo in listOf(-1, 101, Int.MIN_VALUE, Int.MAX_VALUE)) assertEquals(Codigo.ARGUMENTO_INVALIDO, codigo { NucleoPk.firmaArchivoDatos(firmar, datos, largo) })
            for (id in listOf(firmar, mirar)) {
                NucleoPk.firmaArchivoDatos(id, datos, 40)
                NucleoPk.firmaArchivoDatos(id, datos.copyOfRange(40, 100) + 7, 60)
                NucleoPk.firmaArchivoDatos(id, datos, 0)
            }
            assertEquals("era para firmar", Codigo.ARGUMENTO_INVALIDO, codigo { NucleoPk.firmaArchivoVerificar(firmar) })
            assertEquals("era para comprobar", Codigo.ARGUMENTO_INVALIDO, codigo { NucleoPk.firmaArchivoFirmar(mirar, mio) })
            assertArrayEquals(sgsig, NucleoPk.firmaArchivoFirmar(firmar, mio))
            assertArrayEquals(yo.edPublic, NucleoPk.firmaArchivoVerificar(mirar))
            for (id in listOf(firmar, mirar)) assertEquals(Codigo.ARGUMENTO_INVALIDO, codigo { NucleoPk.firmaArchivoDatos(id, datos, 1) })
            assertEquals(Codigo.ARGUMENTO_INVALIDO, codigo { NucleoPk.firmaArchivoFirmar(firmar, mio) })
            assertEquals(Codigo.ARGUMENTO_INVALIDO, codigo { NucleoPk.firmaArchivoVerificar(mirar) })
        } finally {
            NucleoPk.firmaArchivoSoltar(firmar)
            NucleoPk.firmaArchivoSoltar(mirar)
            NucleoPk.identidadSoltar(mio)
        }
        assertEquals("soltado", Codigo.ARGUMENTO_INVALIDO, codigo { NucleoPk.firmaArchivoDatos(firmar, datos, 1) })
    }

    /** Con la identidad cerrada: el fallo del texto va antes, como en la v2.1.2, y el archivo no se lee. */
    @Test fun conLaIdentidadCerrada() {
        val yo = Identity(ByteArray(32) { 9 }).apply { close() }
        assertThrows(IllegalStateException::class.java) { signText("hola", yo) }
        assertThrows(CryptoFailure::class.java) { signText("a\uD800", yo) }
        val noSeLee = object : InputStream() { override fun read(): Int = throw AssertionError("se ha leído el archivo") }
        assertThrows(IllegalStateException::class.java) { signFile(noSeLee, yo) }
    }

    /** Más de 64 firmas de archivo, buenas, malas y cortadas por un error de lectura: no queda ninguna abierta. */
    @Test fun ningunArchivoQuedaAbierto() = Identity(ByteArray(32) { 9 }).use { yo ->
        val sgsig = signFile(ByteArrayInputStream(nada), yo)
        val seCorta = object : InputStream() { override fun read(): Int = throw IOException("cortado") }
        repeat(70) {
            assertThrows(IOException::class.java) { signFile(seCorta, yo) }
            assertThrows(IOException::class.java) { verifyFileSignature(seCorta, sgsig) }
            assertThrows(CryptoFailure::class.java) { verifyFileSignature(ByteArrayInputStream(byteArrayOf(1)), sgsig) }
            assertArrayEquals(yo.edPublic, verifyFileSignature(ByteArrayInputStream(nada), sgsig))
        }
    }

    /** Todo lo que el núcleo copia de un texto y de un archivo se borra: la entrada en UTF-16 y el texto normalizado en UTF-8. */
    /** B-1 de la revisión: el bloque de 64 KiB por el que pasa el archivo queda a cero, también si la lectura falla o la firma no vale. */
    @Test fun elBloqueDelArchivoSeBorra() = Identity(ByteArray(32) { 9 }).use { yo ->
        val sgsig = signFile(ByteArrayInputStream(ByteArray(100_000) { 7 }), yo)
        for (fallaEn in listOf(Int.MAX_VALUE, 1)) for ((que, hacer) in listOf<Pair<String, (InputStream) -> Unit>>(
            "firmar" to { signFile(it, yo) }, "comprobar" to { verifyFileSignature(it, sgsig) }, "firma mala" to { verifyFileSignature(it, sgsig.con(100 to 0)) },
        )) {
            var visto: ByteArray? = null
            var van = 0
            val dentro = ByteArrayInputStream(ByteArray(100_000) { 7 })
            val espia = object : InputStream() {
                override fun read() = error("no se usa")
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    visto = b
                    if (van++ == fallaEn) throw IOException("fuera")
                    return dentro.read(b, off, len)
                }
            }
            val bien = runCatching { hacer(espia) }.isSuccess
            assertEquals(que, fallaEn == Int.MAX_VALUE && que != "firma mala", bien)
            assertEquals(que, 64 * 1024, visto?.size)
            assertTrue(que, visto!!.all { it == 0.toByte() })
        }
    }

    /** I-3 de la revisión: la clave de quien firma no se escribe si el texto se rechaza. */
    @Test fun sinFirmaBuenaNoHayClave() = Identity(ByteArray(32) { 9 }).use { yo ->
        val bloque = signText("Hola", yo)
        val ed = ByteArray(32)
        val e = assertThrows(NucleoException::class.java) { NucleoPk.textoVerificar("b$bloque".toCharArray(), ed) }
        assertEquals(Codigo.FIRMA_NO_VALIDA, e.codigo)
        assertArrayEquals(ByteArray(32), ed)
        NucleoPk.textoVerificar(bloque.toCharArray(), ed)
        assertArrayEquals(yo.edPublic, ed)
    }

    @Test fun loFirmadoSeBorra() = Identity(ByteArray(32) { 9 }).use { yo ->
        val n = 200_000
        val texto = "a".repeat(n)
        val datos = ByteArray(n)
        lateinit var bloque: String
        lateinit var sgsig: ByteArray
        fun borrados(f: () -> Unit): Long = NucleoNativo.probarBorrados().let { antes ->
            f()
            NucleoNativo.probarBorrados() - antes
        }
        for ((que, borrado, alMenos) in listOf(
            Triple("firmar un texto", borrados { bloque = signText(texto, yo) }, 3 * n),
            Triple("comprobar un texto", borrados { assertEquals(texto, verifySignedText(bloque).text) }, 3 * n),
            // Además de lo pegado (2 n): lo normalizado, que aquí no llega a salir.
            Triple("comprobar un texto con otra firma", borrados { assertThrows(CryptoFailure::class.java) { verifySignedText("b$bloque") } }, 3 * n),
            Triple("firmar un archivo", borrados { sgsig = signFile(ByteArrayInputStream(datos), yo) }, n),
            Triple("comprobar un archivo", borrados { verifyFileSignature(ByteArrayInputStream(datos), sgsig) }, n),
        )) assertTrue("$que: $borrado bytes", borrado >= alMenos)
    }

    /** Lo que se firma y se manda es lo de la v2.1.2, byte a byte, y cada lado comprueba lo del otro. */
    @Test fun elTextoQueViaja() = Identity(ByteArray(32) { 9 }).use { yo ->
        IdentidadLa212(ByteArray(32) { 9 }).use { la212 ->
            val azar = Random(29)
            val piezas = listOf("a", "É", "e\u0301", "\u0323", "\u0307", "\r", "\n", "\r\n", " ", "\t", "\u00A0", "\u2028", "\u0085", "\u001C", "🔐", "가", "\u1100", "\u1161", "\u11A8", "SGS1:", "\u0000", "\u0344", "\u212B", "\uFB1D", "\u0958")
            val textos = listOf("", " ", "\r\n") + List(3_000) { List(azar.nextInt(12)) { piezas.random(azar) }.joinToString("") }
            for (t in textos) {
                val bloque = signText(t, yo)
                assertEquals("«$t»", firmaTextoLa212(t, la212), bloque)
                assertEquals("«$t»", normalizaLa212(t), verifySignedText(bloque).text)
                assertEquals("«$t»", normalizaLa212(t), compruebaTextoLa212(bloque).text)
            }
            // Un sustituto suelto, en cualquier sitio y de las dos mitades.
            for (t in listOf("\uD800", "\uDC00a", "a\uDC00\uD800b", "\uD83D \uDD10")) assertThrows(t, CryptoFailure::class.java) { signText(t, yo) }
        }
    }

    /** R35-1: U+180E en los extremos de un texto o en su firma, como la 2.1.2 en Android: se quita. En medio del texto se queda. */
    @Test fun elEspacioQueSoloQuitaAndroid() = Identity(ByteArray(32) { 9 }).use { yo ->
        val limpio = signText("Hola", yo)
        for (t in listOf("\u180EHola", "Hola\u180E")) {
            assertEquals("firma lo mismo que sin él", limpio, signText(t, yo))
            assertEquals("y la 2.1.2 lo da por bueno", "Hola", compruebaTextoLa212(signText(t, yo)).text)
        }
        val firma = limpio.length - 40
        for (b in listOf("\u180E$limpio", "$limpio\u180E", limpio.take(firma) + "\u180E" + limpio.drop(firma))) assertEquals("Hola", verifySignedText(b).text)
        val enMedio = signText("Ho\u180Ela", yo)
        assertEquals("Ho\u180Ela", verifySignedText(enMedio).text)
        assertEquals("Ho\u180Ela", compruebaTextoLa212(enMedio).text)
    }

    /**
     * R16-10: el NFC del núcleo es el de Unicode 18.0, y el de la v2.1.2 el del móvil. En cada punto de código que la JVM de
     * este test conoce, solo, detrás de una letra y entre marcas, dan lo mismo. De los que no conoce, solo pueden dar otra cosa las
     * marcas de [EN_ESCRITURAS_CORRIENTES] y las de [EN_OTRAS] (R25-1 del director): una de fuera vuelve a él.
     * Y en el otro sentido (R25-3), en todos: lo que emite el núcleo no lo cambia el NFC de esta JVM, así que un texto firmado con la 3.0
     * lo comprueba una 2.1.x con tablas más viejas.
     * No cuenta las 20 letras y vocales nuevas que se componen de otras dos nuevas (todhri, tulu-tigalari, gurung khema y kirat rai).
     */
    @Test fun nfcComoLaJvm() = Identity(ByteArray(32) { 9 }).use { yo ->
        fun nucleo(t: String) = signText("|$t|", yo).substringBeforeLast("\nSGS1:").removeSurrounding("|")
        fun pruebas(cp: Int) = String(Character.toChars(cp)).let { "$it|a$it|q\u0345$it\u0334|$it\u0301" }
        val (conocidos, nuevos) = (0..0x10FFFF).filter { it !in 0xD800..0xDFFF && it != 0x0D && it != 0x0A }.partition { Character.getType(it) != Character.UNASSIGNED.toInt() }
        assertTrue("${conocidos.size}", conocidos.size > 280_000)
        for (grupo in conocidos.chunked(8_192)) {
            val t = grupo.joinToString("|", transform = ::pruebas)
            if (nucleo(t) != Normalizer.normalize(t, Normalizer.Form.NFC)) {
                assertEquals("otro NFC", emptyList<String>(), grupo.filter { nucleo(pruebas(it)) != Normalizer.normalize(pruebas(it), Normalizer.Form.NFC) }.map { "%04X".format(it) })
            }
        }
        for (grupo in (conocidos + nuevos).chunked(8_192)) {
            fun cambia(t: String) = nucleo(t).let { Normalizer.normalize(it, Normalizer.Form.NFC) != it }
            if (cambia(grupo.joinToString("|", transform = ::pruebas))) assertEquals("no lo comprobaría una 2.1.x", emptyList<String>(), grupo.filter { cambia(pruebas(it)) }.map { "%04X".format(it) })
        }
        val distintos = nuevos.chunked(8_192).flatMap { grupo ->
            val t = grupo.joinToString("|", transform = ::pruebas)
            if (nucleo(t) == Normalizer.normalize(t, Normalizer.Form.NFC)) emptyList() else grupo.filter { nucleo(pruebas(it)) != Normalizer.normalize(pruebas(it), Normalizer.Form.NFC) }
        }
        val fuera = distintos.filter { cp -> (EN_ESCRITURAS_CORRIENTES + EN_OTRAS).keys.none { cp in it } }
        assertEquals("con otro NFC y fuera de la lista", emptyList<String>(), fuera.map { "%04X".format(it) })
        fun cuenta(m: Map<IntRange, String>) = m.map { (r, n) -> "$n ${distintos.count { it in r }}" }
        println("nfcComoLaJvm, con Java ${System.getProperty("java.specification.version")}: ${conocidos.size} iguales; ${distintos.size} distintos: en escrituras corrientes, ${cuenta(EN_ESCRITURAS_CORRIENTES)}; en otras, ${cuenta(EN_OTRAS)}")
    }

    /** Lo que la app usa da lo mismo que el puente y que la v2.1.2: con cada bit de la firma y de la clave cambiado. */
    @Test fun unBitDeMenosEnLosDosLados() = Identity(ByteArray(32) { 9 }).use { yo ->
        val datos = "Hola, ¿qué tal?".toByteArray()
        val firma = yo.sign("etiqueta", datos)
        val clave = yo.edPublic
        fun igual(que: String, ed: ByteArray, sig: ByteArray, vale: Boolean) {
            assertEquals("$que, v2.1.2", vale, verificaLa212(ed, "etiqueta", datos, sig))
            assertEquals("$que, hoy", vale, verify(ed, "etiqueta", datos, sig))
        }
        igual("sin tocar", clave, firma, true)
        fun ByteArray.sinElBit(i: Int) = copyOf().also { it[i / 8] = (it[i / 8].toInt() xor (1 shl i % 8)).toByte() }
        for (i in 0 until 512) igual("firma, bit $i", clave, firma.sinElBit(i), false)
        for (i in 0 until 256) igual("clave, bit $i", clave.sinElBit(i), firma, false)
        for (n in listOf(0, 31, 33)) igual("clave de $n", clave.copyOf(n), firma, false)
        for (n in listOf(0, 63, 65)) igual("firma de $n", clave, firma.copyOf(n), false)
    }

    /** La tarjeta guardada por la 1.2.0: Rust da por buena su firma y la vuelve a hacer igual. */
    @Test fun laTarjetaGuardada() {
        val v = Json.parseToJsonElement(requireNotNull(javaClass.getResource("/vectors/seguridad-pk.json")).readText()).jsonObject
        val tarjeta = v.getValue("card_hex").jsonPrimitive.content.hexToByteArray()
        val (cuerpo, firma) = tarjeta.copyOf(tarjeta.size - 64) to tarjeta.copyOfRange(tarjeta.size - 64, tarjeta.size)
        Identity(ByteArray(32) { it.toByte() }).use { yo ->
            assertArrayEquals(yo.edPublic, parseCard(tarjeta).edPublic)
            assertArrayEquals(yo.kemPublic, parseCard(tarjeta).kemPublic)
            assertTrue(verify(yo.edPublic, "seguridad-card-v1", cuerpo, firma))
            assertArrayEquals(firma, yo.sign("seguridad-card-v1", cuerpo))
        }
    }

    private companion object {
        /** La cabecera de la firma de un archivo. */
        val SGSIG = byteArrayOf(0x53, 0x47, 2, 5, 1)

        /**
         * Las marcas nuevas, desde Unicode 14.0, de escrituras de uso corriente. Lo que ya existía de esas escrituras da lo mismo en
         * los dos lados. Las de Unicode 14.0 y 15.0 solo salen con una JVM más antigua que la 21.
         */
        val EN_ESCRITURAS_CORRIENTES = mapOf(
            0x05C8..0x05C9 to "hebreo, sheva na y dagesh hazaq",
            0x0897..0x0897 to "árabe, pepet",
            0x0898..0x089F to "árabe, marcas coránicas",
            0x08CA..0x08D2 to "árabe, marcas coránicas (2)",
            0x0C3C..0x0C3C to "telugu, nukta",
            0x10EC5..0x10EFF to "árabe extendido C",
        )

        /** Las de escrituras que casi nadie usa, las de transcripción y las de música. */
        val EN_OTRAS = mapOf(
            0x1715..0x1715 to "tagalo antiguo",
            0x1AC1..0x1AF0 to "diacríticos de transcripción",
            0x1DFA..0x1DFA to "diacríticos de transcripción (2)",
            0x10D69..0x10D6D to "garay",
            0x10F82..0x10F85 to "uigur antiguo",
            0x11070..0x11070 to "brahmi",
            0x113CE..0x113D0 to "tulu-tigalari",
            0x11F41..0x11F42 to "kawi",
            0x1612F..0x1612F to "gurung khema",
            0x1D127..0x1D281 to "música",
            0x1E08F..0x1E08F to "transcripción en cirílico",
            0x1E2AE..0x1E2AE to "toto",
            0x1E4EC..0x1E4EF to "nag mundari",
            0x1E5EE..0x1E5EF to "ol onal",
            0x1E6E3..0x1E6F5 to "tai yo",
        )
    }
}
