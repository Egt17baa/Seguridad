// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import app.seguridad.nucleo.Nucleo
import org.bouncycastle.crypto.hpke.HPKE
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import app.seguridad.oraculo.crypto.KdfParams as KdfDeLa212
import app.seguridad.oraculo.crypto.PasswordUse as UsoDeLa212
import app.seguridad.oraculo.crypto.argon2id as argon2idDeLa212
import app.seguridad.oraculo.crypto.pk.Identity as IdentidadDeLa212

/**
 * 3.0, parte 2, tarea 2.2: la foto de los formatos de hoy contra el oráculo de la v2.1.2, antes de pasarlos a Rust. En
 * cada formato, los dos dan lo mismo con lo bueno, con cada variante de [variantes], con los tamaños y los topes y con
 * dos fallos a la vez, que es lo que fija el orden de las comprobaciones; y escriben los mismos bytes pidiendo lo mismo
 * al aleatorio.
 *
 * Los datos hostiles que hay que sellar o firmar se arman aquí a mano, sin las funciones de escribir de ninguno de los
 * dos lados: con las de la app no se pueden hacer, y así los datos asociados y las etiquetas quedan escritos también en
 * el test.
 *
 * Estos tests no se tocan al pasar cada formato a Rust. La salida parcial de un archivo que falla es la misma, byte a byte
 * (R23-1 del director). Las diferencias que el diseño admite no se fijan: no hay firmas con claves de orden pequeño o mixto (`frontera-ed25519.txt`, tarea 2.0)
 * ni nombres con caracteres nuevos de Unicode.
 */
class CaracterizacionTest {
    @get:Rule val tmp = TemporaryFolder()

    private val clave = ByteArray(32) { it.toByte() }
    private val conClave = Secreto.Clave(clave)
    private val conContrasena = Secreto.Contrasena("contraseña de prueba")
    private val barata = Coste()
    /** Con una clave el coste no se usa. */
    private val sinCoste = Coste()

    private fun b64u(b: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    private fun deB64u(s: String) = Base64.getUrlDecoder().decode(s)
    private fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)
    private fun deB64(s: String) = Base64.getDecoder().decode(s)
    private fun datos(n: Int) = ByteArray(n) { (it * 31 + it / 251).toByte() }
    private fun be32(n: Int) = ByteBuffer.allocate(4).putInt(n).array()

    /**
     * Bytes que no son UTF-8 y con cuántos U+FFFD los lee la 2.1.2 (los de Java, que no son los de `from_utf8_lossy`), y al
     * final algunos que sí lo son y se confunden (la marca de orden, un no carácter y el último punto de código).
     */
    private val utf8Raro = listOf(
        "eda080" to 1, "edb080" to 1, "eda080edb080" to 2, "edbfbf" to 1, "e0a0" to 1, "e080" to 2, "f0808080" to 4, "f4908080" to 4, "c0af" to 2, "c1bf" to 2, "f09f98" to 1, "f09f" to 1,
        "f8888080" to 4, "fc8080808080" to 6, "fe" to 1, "80" to 1, "bfbf" to 2, "c3" to 1, "c3c3a9" to 1, "e282" to 1, "e2e282ac" to 1, "61ff" to 1, "efbbbf" to 0, "efbfbe" to 0, "f48fbfbf" to 0, "00" to 0,
    ).map { (hex, n) -> hex.hexToByteArray() to n }

    /** Los bytes de [utf8Raro] al principio, en medio y al final de un texto, y cuántos U+FFFD hay que leer. */
    private fun utf8RaroEnUnTexto(): List<Triple<String, ByteArray, Int>> = utf8Raro.flatMap { (b, n) ->
        listOf(Triple("${b.toHexString()} al principio", b + "z".toByteArray(), n), Triple("${b.toHexString()} al final", "a".toByteArray() + b, n), Triple("${b.toHexString()} en medio", "a".toByteArray() + b + "z".toByteArray(), n))
    }

    private fun reemplazos(s: String) = s.count { it == '\uFFFD' }

    // ---------------------------------------------------------------- SG1

    private fun sg1(crudo: ByteArray) = "SG1:" + b64u(crudo)

    @Test fun sg1() {
        val foto = Foto("SG1")
        val texto = "Hola, ñ, € y 🔐\nsegunda línea"
        // Escribir: los seis algoritmos, con contraseña y con clave. Primero la sal (16) y después el nonce (12).
        for (alg in 1..6) for ((como, secreto) in listOf("contraseña" to conContrasena, "clave" to conClave)) {
            for (claro in listOf("", "x", texto)) {
                val token = foto.escribe("algoritmo $alg con $como", listOf(16, 12)) { l, azar -> l.sg1Cifrar(claro, secreto, alg, Coste(1024, 2, 2), azar).toByteArray() }.decodeToString()
                assertEquals(claro, foto.bien("algoritmo $alg con $como, abrir") { it.sg1Abrir(token, secreto) })
                foto.bien("algoritmo $alg con $como, mirar") { it.sg1Mirar(token) }
            }
        }
        foto.igual("cifrar un sustituto suelto") { it.sg1Cifrar("a\uD800b", conClave, 1, sinCoste, AleatorioFijo(1)) }
        foto.igual("contraseña con un sustituto suelto, cifrar") { it.sg1Cifrar("a", Secreto.Contrasena("a\uD800"), 1, barata, AleatorioFijo(1)) }
        for (n in listOf(0, 31, 33)) foto.igual("clave de $n bytes, cifrar") { it.sg1Cifrar("a", Secreto.Clave(ByteArray(n)), 1, sinCoste, AleatorioFijo(1)) }
        for (c in listOf(Coste(7, 1, 1), Coste(8, 1, 1), Coste(131_073, 1, 1), Coste(1024, 0, 1), Coste(1024, 11, 1), Coste(1024, 1, 0), Coste(1024, 1, 5))) {
            foto.igual("cifrar con $c") { it.sg1Cifrar("a", conContrasena, 1, c, AleatorioFijo(1)) }
        }

        val porClave = (1..6).map { deB64u(DeLa212.sg1Cifrar(texto, conClave, it, sinCoste, AleatorioFijo(it.toLong())).drop(4)) }
        val porContrasena = deB64u(DeLa212.sg1Cifrar(texto, conContrasena, 1, barata, AleatorioFijo(9)).drop(4))
        for ((i, crudo) in porClave.withIndex()) {
            foto.barrido(crudo, listOf(0..1, 2..5, 6..11, 12..27, 28..39, 40 until crudo.size, crudo.size - 16 until crudo.size)) { l, v -> l.sg1Abrir(sg1(v), conClave) }
            foto.barrido(crudo) { l, v -> l.sg1Mirar(sg1(v)) }
            assertEquals(i + 1, crudo[4].toInt())
        }
        // Con contraseña, los campos de Argon2id van aparte (cada bit de la memoria es un coste de verdad).
        for ((nombre, v) in variantes(porContrasena, listOf(12..27, 28..39))) {
            if (nombre.startsWith("byte ") && nombre.drop(5).toInt() in 6..11) continue
            foto.igual("con contraseña, $nombre") { it.sg1Abrir(sg1(v), conContrasena) }
        }

        // Los 256 valores de cada byte de la cabecera que elige algo.
        for (byte in listOf(0, 1, 2, 3, 4, 5, 10, 11)) for (valor in 0..255) {
            foto.igual("contraseña, byte $byte = $valor") { it.sg1Abrir(sg1(porContrasena.con(byte to valor)), conContrasena) }
            foto.igual("clave, byte $byte = $valor") { it.sg1Abrir(sg1(porClave[0].con(byte to valor)), conClave) }
        }
        fun memoria(kib: Int) = porContrasena.con(6, be32(kib))
        for (kib in listOf(0, 1, 7, 8, 9, 65_536, 131_072)) foto.igual("memoria $kib") { it.sg1Abrir(sg1(memoria(kib)), conContrasena) }
        val fueraDeRango = "Parámetros de cifrado no válidos"
        for (kib in listOf(0, 7, 131_073, Int.MAX_VALUE, Int.MIN_VALUE, -1)) foto.mal("memoria $kib", fueraDeRango) { it.sg1Abrir(sg1(memoria(kib)), conContrasena) }
        for (p in 2..4) {
            foto.mal("memoria ${8 * p - 1} con $p carriles", fueraDeRango) { it.sg1Abrir(sg1(memoria(8 * p - 1).con(11 to p)), conContrasena) }
            foto.mal("memoria ${8 * p} con $p carriles", GENERICO) { it.sg1Abrir(sg1(memoria(8 * p).con(11 to p)), conContrasena) }
        }
        // Los topes van en la cabecera, antes de mirar el secreto: con una clave se ve que no es la derivación quien los dice.
        for ((nombre, v) in listOf("7 KiB" to memoria(7), "15 KiB y 2 carriles" to memoria(15).con(11 to 2), "31 KiB y 4 carriles" to memoria(31).con(11 to 4), "131 073 KiB" to memoria(131_073),
            "0 pasadas" to porContrasena.con(10 to 0), "11 pasadas" to porContrasena.con(10 to 11), "0 carriles" to porContrasena.con(11 to 0), "5 carriles" to porContrasena.con(11 to 5),
        )) foto.mal("$nombre y otro secreto", fueraDeRango) { it.sg1Abrir(sg1(v), conClave) }
        // Lo que no cabe en el montón se dice antes de reservarlo; hasta 64 MiB se intenta siempre.
        for ((kib, monton) in listOf(65_536 to 1024L, 65_537 to 87_382L, 131_072 to 174_762L)) {
            val d = foto.igual("memoria $kib con un montón de $monton KiB") { it.sg1Abrir(sg1(memoria(kib)), conContrasena, monton) }
            assertTrue("$kib: $d", d is Desenlace.Mal && (d.texto == GENERICO) == (kib == 65_536) && d.texto != fueraDeRango)
        }
        foto.mal("memoria 65537 en el límite del montón", GENERICO) { it.sg1Abrir(sg1(memoria(65_537)), conContrasena, 87_384) }

        // El claro que no es UTF-8 no se rechaza: se lee con los reemplazos de Java, punto de código a punto de código.
        val cabeza = porClave[0].copyOf(40)
        val k = hkdf(clave, cabeza.copyOfRange(12, 28), "seguridad-raw-key".toByteArray())
        for ((nombre, b, n) in utf8RaroEnUnTexto()) {
            val leido = foto.bien("no es UTF-8, $nombre") { it.sg1Abrir(sg1(cabeza + gcm(k, cabeza.copyOfRange(28, 40), cabeza, b)), conClave) } as String
            assertEquals(nombre, n, reemplazos(leido))
        }

        // El orden: dos fallos a la vez, y sale el del primero que se mira.
        val c = porContrasena
        val noCompatible = "No es un dato cifrado compatible"
        val version = "Versión de formato no compatible"
        foto.mal("corto y otra marca", noCompatible) { it.sg1Abrir(sg1(c.con(0 to 0).copyOf(27)), conContrasena) }
        foto.mal("corto y otra versión", noCompatible) { it.sg1Abrir(sg1(c.con(2 to 9).copyOf(27)), conContrasena) }
        foto.mal("marca y versión", noCompatible) { it.sg1Abrir(sg1(c.con(1 to 0, 2 to 9)), conContrasena) }
        foto.mal("versión y tipo", version) { it.sg1Abrir(sg1(c.con(2 to 9, 3 to 2)), conContrasena) }
        foto.mal("versión y algoritmo", version) { it.sg1Abrir(sg1(c.con(2 to 9, 4 to 99)), conContrasena) }
        foto.mal("tipo de archivo y algoritmo", "Esto es un archivo cifrado") { it.sg1Abrir(sg1(c.con(3 to 2, 4 to 99)), conContrasena) }
        foto.mal("tipo que no existe y algoritmo", "Esto es un texto cifrado") { it.sg1Abrir(sg1(c.con(3 to 7, 4 to 99)), conContrasena) }
        foto.mal("algoritmo y derivación", "Algoritmo desconocido") { it.sg1Abrir(sg1(c.con(4 to 99, 5 to 99)), conContrasena) }
        foto.mal("derivación y coste", "Derivación de clave desconocida") { it.sg1Abrir(sg1(c.con(5 to 99, 10 to 0)), conContrasena) }
        foto.mal("coste y nonce corto", fueraDeRango) { it.sg1Abrir(sg1(c.con(10 to 0).copyOf(30)), conContrasena) }
        foto.mal("coste y otro secreto", fueraDeRango) { it.sg1Abrir(sg1(c.con(10 to 0)), conClave) }
        foto.mal("nonce corto y otro secreto", GENERICO) { it.sg1Abrir(sg1(c.copyOf(39)), conClave) }
        foto.mal("sin sitio para la etiqueta y otro secreto", GENERICO) { it.sg1Abrir(sg1(c.copyOf(55)), conClave) }
        foto.mal("etiqueta y otro secreto", "Esto se cifró con una contraseña, no con una clave") { it.sg1Abrir(sg1(c.con(60 to 0, 61 to 0)), conClave) }
        foto.igual("clave de otro tamaño y otro secreto") { it.sg1Abrir(sg1(c), Secreto.Clave(ByteArray(3))) }
        foto.mal("etiqueta y contraseña en vez de clave", "Esto se cifró con una clave, no con una contraseña") { it.sg1Abrir(sg1(porClave[0].copyOf(56)), conContrasena) }
        for (n in listOf(0, 31, 33)) foto.igual("clave de $n bytes") { it.sg1Abrir(sg1(porClave[0]), Secreto.Clave(ByteArray(n))) }
        foto.mal("contraseña vacía", GENERICO) { it.sg1Abrir(sg1(c), Secreto.Contrasena("")) }
        foto.igual("contraseña con un sustituto suelto") { it.sg1Abrir(sg1(c), Secreto.Contrasena("a\uD800")) }

        // El texto: el prefijo, los espacios que mete un chat y el Base64url.
        val token = sg1(porClave[2])
        val incompleto = "El texto cifrado está incompleto o dañado"
        val prefijo = "El texto cifrado debe empezar por SG1:"
        for ((nombre, t) in listOf(
            "partido en líneas" to token.chunked(20).joinToString("\r\n"), "con espacios dentro del prefijo" to " S G\t1:" + token.drop(4),
            "con relleno" to token + "=".repeat((4 - (token.length - 4) % 4) % 4),
        )) assertEquals(nombre, texto, foto.bien(nombre) { it.sg1Abrir(t, conClave) })
        for (t in listOf("", "SG1", "sg1:AAAA", "SG2:AAAA", "CP1:AAAA", "Hola $token", "SGM1:AAAA", "\u200B$token")) foto.mal("prefijo de «${t.take(12)}»", prefijo) { it.sg1Abrir(t, conClave) }
        for (t in listOf("SG1:A", "SG1:AAAAA", "SG1:AAAA+", "SG1:AA/A", "SG1:AAA*", "SG1:AA=", "SG1:AA=A", "SG1:ñ", token + "=", "$token.", token.dropLast(1) + "é")) {
            foto.igual("Base64url «${t.takeLast(8)}»") { it.sg1Abrir(t, conClave) }
        }
        foto.mal("un «+»", incompleto) { it.sg1Abrir("SG1:AAA+", conClave) }
        foto.mal("nada tras el prefijo", noCompatible) { it.sg1Abrir("SG1:", conClave) }
        // Los bits que sobran en el último carácter (no canónico).
        for (n in 40..60) for (cola in listOf('A', 'B', 'E', 'Q', '_')) {
            val t = sg1(porClave[0].copyOf(n)).dropLast(1) + cola
            foto.igual("$n bytes acabados en «$cola»") { it.sg1Abrir(t, conClave) }
        }
        // Qué caracteres se quitan como espacios: los 65 536 (solo se quitan los que dejan el prefijo entero).
        val quita = { l: Lado -> (0..0xFFFF).filter { desenlace { l.sg1Abrir("S${it.toChar()}G1:AAAA", conClave) } != Desenlace.Mal("CryptoFailure", prefijo) } }
        mismosEspaciosSalvoLosDeAndroid("los espacios de un SG1", quita(Hoy).toSet(), quita(DeLa212).toSet())
        assertTrue(' '.code in quita(DeLa212))

        foto.vistos(noCompatible, version, "Esto es un archivo cifrado", "Esto es un texto cifrado", "Algoritmo desconocido", "Derivación de clave desconocida", fueraDeRango, GENERICO, prefijo, incompleto)
    }

    // ---------------------------------------------------------------- .sgenc

    /** Abre [archivo]; si falla, lo escrito antes tiene que ser lo de la 2.1.2 ([aMedias]). Bien: el nombre y el contenido. */
    private fun abrirSgenc(l: Lado, archivo: ByteArray, claro: ByteArray, secreto: Secreto = conClave): Any {
        val salida = Salida()
        try {
            return listOf(l.sgencAbrir(ByteArrayInputStream(archivo), salida, secreto), resumen(salida.toByteArray()))
        } catch (e: Exception) {
            aMedias(l, claro, salida.toByteArray())
            throw e
        }
    }

    /** Lo que dejó escrito la 2.1.2 en el último fallo, hasta que se compara. [Foto] la llama siempre antes que al código de hoy. */
    private var deLa212: ByteArray? = null

    /** Lo escrito antes de un fallo: un principio de [claro], y hoy lo mismo que con la 2.1.2. */
    private fun aMedias(l: Lado, claro: ByteArray, escrito: ByteArray) {
        assertTrue("lo escrito antes del fallo (${escrito.size} bytes) no es un principio del contenido", escrito.size <= claro.size && escrito.contentEquals(claro.copyOf(escrito.size)))
        if (l == DeLa212) { deLa212 = escrito; return }
        val antes = checkNotNull(deLa212) { "falta lo de la 2.1.2" }
        deLa212 = null
        assertEquals("lo escrito antes del fallo no mide lo que con la 2.1.2", antes.size, escrito.size)
    }

    /** Un `InputStream` que da los bytes de uno en uno o a trozos: leer no puede depender de cuánto da cada llamada. */
    private class APoquitos(b: ByteArray, private val trozo: Int) : InputStream() {
        private val de = ByteArrayInputStream(b)
        override fun read() = de.read()
        override fun read(b: ByteArray, off: Int, len: Int) = de.read(b, off, minOf(len, trozo))
    }

    @Test fun sgenc() {
        val foto = Foto(".sgenc")
        val registro = 64 * 1024
        for (alg in 1..6) for ((como, secreto) in listOf("contraseña" to conContrasena, "clave" to conClave)) {
            val tamanos = if (alg == 1 && como == "clave") listOf(0, 1, registro - 1, registro, registro + 1, 2 * registro, 2 * registro + 5) else listOf(0, 300)
            for (n in tamanos) {
                val claro = datos(n)
                val archivo = foto.escribe("algoritmo $alg con $como, $n bytes", listOf(16, 7)) { l, azar ->
                    l.sgencCifrar(APoquitos(claro, 40_000), "informe ñ.txt", secreto, alg, barata, azar)
                }
                assertEquals(listOf("informe ñ.txt", resumen(claro)), foto.bien("algoritmo $alg con $como, $n bytes, abrir") { abrirSgenc(it, archivo, claro, secreto) })
                foto.bien("$n bytes, a trozos") { l -> Salida().let { s -> listOf(l.sgencAbrir(APoquitos(archivo, 1000), s, secreto), resumen(s.toByteArray())) } }
            }
        }
        for (nombre in listOf("", ".", "../../x", "a/b\\c.txt", "x".repeat(300) + ".txt", "ñ".repeat(200), "a\u202Eb.txt", " . x . ", "a\uD800b", "nul\u0000")) {
            foto.escribe("nombre «${nombre.take(12)}»", listOf(16, 7)) { l, azar -> l.sgencCifrar(ByteArrayInputStream(datos(3)), nombre, conClave, 1, sinCoste, azar) }
        }

        for (alg in 1..6) {
            val claro = datos(150)
            val a = DeLa212.sgencCifrar(ByteArrayInputStream(claro), "a.txt", conClave, alg, sinCoste, AleatorioFijo(alg.toLong()))
            foto.barrido(a, listOf(0..1, 2..5, 6..11, 12..27, 28..34, 35..36, 37 until a.size)) { l, v -> abrirSgenc(l, v, claro) }
        }
        val porContrasena = DeLa212.sgencCifrar(ByteArrayInputStream(datos(20)), "a.txt", conContrasena, 1, barata, AleatorioFijo(3))
        for (byte in listOf(2, 3, 4, 5, 10, 11)) for (valor in 0..255) foto.igual("byte $byte = $valor") { abrirSgenc(it, porContrasena.con(byte to valor), datos(20), conContrasena) }
        // El coste fuera de rango dice lo mismo que en un SG1, y con la clave se ve que va antes que el secreto (B-3).
        for ((nombre, v) in listOf(0, 7, 131_073, Int.MAX_VALUE, Int.MIN_VALUE, -1).map { "memoria $it" to porContrasena.con(6, be32(it)) } + listOf(
            "15 KiB y 2 carriles" to porContrasena.con(6, be32(15)).con(11 to 2), "0 pasadas" to porContrasena.con(10 to 0), "11 pasadas" to porContrasena.con(10 to 11), "5 carriles" to porContrasena.con(11 to 5),
        )) for (secreto in listOf(conContrasena, conClave)) foto.mal(nombre, "Parámetros de cifrado no válidos") { abrirSgenc(it, v, datos(20), secreto) }
        for (c in listOf(Coste(7, 1, 1), Coste(131_073, 1, 1), Coste(1024, 0, 1), Coste(1024, 1, 5))) {
            foto.igual("cifrar con $c") { it.sgencCifrar(ByteArrayInputStream(datos(3)), "a", conContrasena, 1, c, AleatorioFijo(1)) }
        }

        // Los registros: cortados en sus bordes, repetidos, cambiados de sitio, quitados y de otro archivo.
        val claro = datos(3 * registro + 100)
        val grande = DeLa212.sgencCifrar(ByteArrayInputStream(claro), "a.txt", conClave, 1, sinCoste, AleatorioFijo(4))
        val cabeza = 35 + 2 + (5 + 16)
        val sellado = registro + 16
        fun reg(i: Int) = grande.copyOfRange(cabeza + i * sellado, minOf(grande.size, cabeza + (i + 1) * sellado))
        val inicio = grande.copyOf(cabeza)
        for (i in 0..3) for (d in listOf(-1, 0, 1, 15, 16, 17)) {
            val n = cabeza + i * sellado + d
            foto.mal("cortado en $n", GENERICO) { abrirSgenc(it, grande.copyOf(n), claro) }
        }
        for ((nombre, a) in listOf(
            "registros 1 y 2 cambiados" to inicio + reg(1) + reg(0) + reg(2) + reg(3), "registro repetido" to inicio + reg(0) + reg(0) + reg(1) + reg(2) + reg(3),
            "registro quitado" to inicio + reg(0) + reg(2) + reg(3), "el último, repetido" to grande + reg(3), "solo el último" to inicio + reg(3),
            "un byte tras el último" to grande + 0, "tocado el tercero" to grande.con(cabeza + 2 * sellado + 7 to grande[cabeza + 2 * sellado + 7] + 1),
        )) foto.mal(nombre, GENERICO) { abrirSgenc(it, a, claro) }

        // El largo del nombre: de la etiqueta sola a 1024 + 16, sellado a mano.
        fun conNombre(nombre: ByteArray): ByteArray {
            val cab = grande.copyOf(35)
            val k = hkdf(clave, cab.copyOfRange(12, 28), "seguridad-raw-key".toByteArray())
            val prefijo = cab.copyOfRange(28, 35)
            val s0 = gcm(k, prefijo + be32(0) + 0, cab, nombre)
            return cab + ByteBuffer.allocate(2).putShort(s0.size.toShort()).array() + s0 + gcm(k, prefijo + be32(1) + 1, cab, "x".toByteArray())
        }
        for (n in listOf(0, 1, 255, 256, 1023, 1024)) foto.bien("nombre sellado de $n bytes") { abrirSgenc(it, conNombre(ByteArray(n) { 'n'.code.toByte() }), "x".toByteArray()) }
        foto.mal("nombre sellado de 1025 bytes", GENERICO) { abrirSgenc(it, conNombre(ByteArray(1025) { 'n'.code.toByte() }), ByteArray(0)) }
        for ((nombre, b, n) in utf8RaroEnUnTexto()) {
            val leido = foto.bien("nombre que no es UTF-8, $nombre") { abrirSgenc(it, conNombre(b), "x".toByteArray()) } as List<*>
            assertEquals(nombre, n, reemplazos(leido[0] as String))
        }
        foto.bien("nombre hostil") { abrirSgenc(it, conNombre("../../\u202Ex\u0000".toByteArray()), "x".toByteArray()) }

        // El orden.
        val c = porContrasena
        val abrir = { a: ByteArray, s: Secreto -> { l: Lado -> abrirSgenc(l, a, datos(20), s) } }
        foto.mal("corto y otra marca", "No es un archivo cifrado compatible", abrir(c.con(0 to 0).copyOf(34), conContrasena))
        foto.mal("marca y versión", "No es un dato cifrado compatible", abrir(c.con(0 to 0, 2 to 9), conContrasena))
        foto.mal("versión y algoritmo", "Versión de formato no compatible", abrir(c.con(2 to 9, 4 to 99), conContrasena))
        foto.mal("tipo de texto y algoritmo", "Esto es un texto cifrado", abrir(c.con(3 to 1, 4 to 99), conContrasena))
        foto.mal("algoritmo y derivación", "Algoritmo desconocido", abrir(c.con(4 to 99, 5 to 99), conContrasena))
        foto.mal("derivación y coste", "Derivación de clave desconocida", abrir(c.con(5 to 99, 10 to 0), conContrasena))
        foto.mal("coste y otro secreto", "Parámetros de cifrado no válidos", abrir(c.con(10 to 0), conClave))
        foto.mal("otro secreto y sin nombre", "Esto se cifró con una contraseña, no con una clave", abrir(c.copyOf(35), conClave))
        foto.vistos("No es un archivo cifrado compatible", "No es un dato cifrado compatible", "Esto es un texto cifrado", GENERICO)
    }

    private fun hmac(k: ByteArray, m: ByteArray) = javax.crypto.Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(k, "HmacSHA256")); doFinal(m) }
    private fun hkdf(ikm: ByteArray, sal: ByteArray, info: ByteArray) = hmac(hmac(sal, ikm), info + 1)
    private fun gcm(k: ByteArray, nonce: ByteArray, aad: ByteArray, claro: ByteArray): ByteArray = Cipher.getInstance("AES/GCM/NoPadding").run {
        init(Cipher.ENCRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(128, nonce)); updateAAD(aad); doFinal(claro)
    }

    // ---------------------------------------------------------------- La bóveda

    private val ahora = 1_800_000_000_000L

    /** Los datos asociados de una bóveda, escritos a mano: la etiqueta y los campos a la vista, separados por ceros. */
    private fun aad(cual: String, f: Map<String, Any>, vararg mas: Any): ByteArray =
        (listOf("seguridad-vault-$cual-v2", "seguridad-vault", f["version"], f["memoria"], f["pasadas"], f["carriles"], f["sal"]) + mas).joinToString("\u0000").toByteArray()

    /** Una bóveda sellada a mano con `javax.crypto` (y la Argon2id del oráculo), con los datos y los campos que se quieran. */
    private fun bovedaAMano(
        datos: String, version: Int = 4, versionEscrita: Int? = version, dek: ByteArray = clave, sal: ByteArray = ByteArray(16) { (it + 7).toByte() },
        revision: Long = 5, mirada: Long = ahora, maestra: String = "m", salTexto: String = b64(sal),
    ) = bovedaAMano(datos.toByteArray(), version, versionEscrita, dek, sal, revision, mirada, maestra, salTexto)

    /** La de arriba, con los datos en bytes (que pueden no ser UTF-8) y la sal escrita como se quiera: así va en los datos asociados. */
    private fun bovedaAMano(datos: ByteArray, version: Int = 4, versionEscrita: Int? = version, dek: ByteArray = clave, sal: ByteArray = ByteArray(16) { (it + 7).toByte() }, revision: Long = 5, mirada: Long = ahora, maestra: String = "m", salTexto: String = b64(sal)): String {
        val nonce = ByteArray(12) { 3 }
        val f = mapOf("version" to version, "memoria" to 1024, "pasadas" to 1, "carriles" to 1, "sal" to salTexto)
        val kek = if (sal.size == 16) argon2idDeLa212(maestra.toCharArray(), sal, KdfDeLa212(1024, 1, 1), use = UsoDeLa212.EXISTING) else ByteArray(32)
        val envuelta = b64(nonce + gcm(kek, nonce, aad("key", f), dek))
        val sellados = if (dek.size in listOf(16, 24, 32)) b64(nonce + gcm(dek, nonce, aad("data", f, revision, mirada), datos)) else ""
        val v = versionEscrita?.let { "\"version\":$it," }.orEmpty()
        return """{"format":"seguridad-vault",$v"kdf":{"memoryKiB":1024,"iterations":1,"parallelism":1},"salt":"$salTexto","wrappedKey":"$envuelta","data":"$sellados","masterCheckedAt":$mirada,"revision":$revision}"""
    }

    private fun entrada(id: String, mas: String = "") = """{"id":"$id","type":"NOTE","title":"t$id","createdAt":1,"updatedAt":2$mas}"""
    private fun campo(texto: String, nombre: String) = Regex("\"$nombre\":(\"[^\"]*\"|-?\\d+)").find(texto)!!.groupValues[1].trim('"')

    private fun con(texto: String, nombre: String, valor: String): String {
        val r = Regex("(\"$nombre\":)(\"[^\"]*\"|-?\\d+)")
        assertTrue(nombre, r.containsMatchIn(texto))
        return r.replaceFirst(texto, "$1" + Regex.escapeReplacement(valor))
    }

    @Test fun boveda() {
        val foto = Foto("la bóveda")
        val noEsBoveda = "No es una bóveda compatible"
        val v4Datos = """{"entries":[${entrada("a", ",\"notes\":\"ñ € 🔐\",\"tags\":[\"x\"]")}],"vaultTag":"${"0a".repeat(16)}","name":"Casa"}"""

        // Escribir. Al crear: la clave de los datos, la etiqueta de la bóveda, la sal y los nonces de la clave y de los datos.
        var texto = ""
        for (nombre in listOf("", "Bóveda de prueba")) texto = foto.escribe("crear «$nombre»", listOf(32, 16, 16, 12, 12)) { l, azar ->
            l.bovedaCrear("maestra-de-prueba", ahora, Coste(1024, 2, 2), azar, nombre).let { it.texto + "\n" + it.dek.toHexString() }.toByteArray()
        }.decodeToString()
        val dek = texto.substringAfter('\n').hexToByteArray()
        val creada = texto.substringBefore('\n')
        val datosCreada = foto.bien("leer la creada") { it.bovedaLeer(creada, dek) } as String
        assertTrue(datosCreada, "Bóveda de prueba" in datosCreada)
        val guardada = foto.escribe("guardar", listOf(12)) { l, azar -> l.bovedaGuardar(creada, dek, v4Datos, azar).toByteArray() }.decodeToString()
        assertEquals("1", campo(guardada, "revision"))
        foto.bien("leer la guardada") { it.bovedaLeer(guardada, dek) }
        foto.escribe("tras la maestra, mismo coste", listOf(12)) { l, azar -> l.bovedaTrasLaMaestra(guardada, dek, "maestra-de-prueba", ahora + 9, Coste(1024, 2, 2), azar).toByteArray() }
        foto.escribe("tras la maestra, más coste", listOf(16, 12, 12)) { l, azar -> l.bovedaTrasLaMaestra(guardada, dek, "maestra-de-prueba", ahora + 9, Coste(2048, 1, 1), azar).toByteArray() }
        val sinEtiqueta = bovedaAMano("""{"entries":[]}""")
        foto.escribe("tras la maestra, sin etiqueta de bóveda", listOf(16, 12)) { l, azar -> l.bovedaTrasLaMaestra(sinEtiqueta, clave, "m", ahora + 9, barata, azar).toByteArray() }
        foto.escribe("cambiar la maestra", listOf(32, 16, 12, 12)) { l, azar ->
            l.bovedaCambiarMaestra(guardada, dek, "otra maestra", ahora + 9, barata, azar).let { it.texto + it.dek.toHexString() }.toByteArray()
        }

        // Las versiones 2 y 3 (una lista de entradas) y las que no dicen cuál son; una 4 siempre lo dice.
        val lista = "[${entrada("a")},${entrada("b", ",\"seedWords\":\"abandon about\"")}]"
        for ((nombre, f, bien) in listOf(
            Triple("versión 2", bovedaAMano(lista, 2), true), Triple("versión 3", bovedaAMano(lista, 3), true), Triple("versión 4", bovedaAMano(v4Datos), true),
            Triple("sin versión, es una 2", bovedaAMano(lista, 2, null), true), Triple("sin versión, es una 3", bovedaAMano(lista, 3, null), true),
            Triple("versión 0 escrita, es una 3", bovedaAMano(lista, 3, 0), true),
            Triple("sin versión, es una 4", bovedaAMano(v4Datos, 4, null), false), Triple("una 3 que dice 2", bovedaAMano(lista, 3, 2), false),
            Triple("una 2 que dice 3", bovedaAMano(lista, 2, 3), false), Triple("una 3 que dice 4", bovedaAMano(lista, 3, 4), false),
        )) {
            val clave = foto.igual("$nombre, la clave") { it.bovedaClave(f, "m") }
            val leida = foto.igual("$nombre, los datos") { it.bovedaLeer(f, this.clave) }
            foto.igual("$nombre, la versión") { it.bovedaVersionQueAutentica(f, this.clave) }
            assertEquals(nombre, bien, clave is Desenlace.Bien)
            assertEquals(nombre, bien, leida is Desenlace.Bien)
        }
        for (v in listOf(2, 3)) for (dice in listOf(v, null)) foto.escribe("pasar una $v (dice $dice) a la 4", listOf(16, 16, 12, 12)) { l, azar ->
            l.bovedaTrasLaMaestra(bovedaAMano(lista, v, dice), clave, "m", ahora, barata, azar).toByteArray()
        }

        // Un archivo que no es de esta app, o de otra versión; el orden: el formato, el coste, la sal, la clave.
        val b = bovedaAMano(v4Datos)
        val coste = "Parámetros de cifrado no válidos"
        for (t in listOf("", "{}", "[]", "null", "{", b.dropLast(1), "$b x", con(b, "version", "\"cuatro\""), con(b, "salt", "7"), b.replace("\"salt\"", "\"otra\""), "\uFEFF$b")) {
            foto.mal("«${t.take(20)}…${t.takeLast(12)}»", noEsBoveda) { it.bovedaClave(t, "m") }
        }
        foto.igual("un campo que sobra") { it.bovedaClave(b.dropLast(1) + ",\"nuevo\":1}", "m") }
        foto.igual("un campo repetido") { it.bovedaClave(b.dropLast(1) + ",\"revision\":6}", "m") }
        for (v in listOf(-1, 1, 5, 99)) foto.mal("versión $v y coste malo", noEsBoveda) { it.bovedaClave(con(con(b, "version", "$v"), "iterations", "0"), "m") }
        foto.mal("otro formato y coste malo", noEsBoveda) { it.bovedaClave(con(con(b, "format", "\"criptopanel-vault\""), "iterations", "0"), "m") }
        foto.mal("coste malo y sal mala", coste) { it.bovedaClave(con(con(b, "iterations", "0"), "salt", "\"*\""), "m") }
        foto.mal("sal mala y clave mala", GENERICO) { it.bovedaClave(con(con(b, "salt", "\"*\""), "wrappedKey", "\"*\""), "m") }
        for ((nombre, valores) in listOf("memoryKiB" to listOf(-1, 0, 7, 8, 1023, 1025, 131_073), "iterations" to listOf(-1, 0, 2, 10, 11), "parallelism" to listOf(-1, 0, 2, 4, 5))) {
            for (v in valores) foto.igual("$nombre $v") { it.bovedaClave(con(b, nombre, "$v"), "m") }
        }
        foto.igual("65 537 KiB en un montón pequeño") { it.bovedaClave(con(b, "memoryKiB", "65537"), "m", 87_382) }
        for (n in listOf(0, 8, 15, 17, 32)) foto.igual("sal de $n bytes") { it.bovedaClave(bovedaAMano(v4Datos, sal = ByteArray(n)), "m") }
        for (n in listOf(0, 16, 24, 31, 33)) foto.mal("una clave de datos de $n bytes, bien sellada", GENERICO) { it.bovedaClave(bovedaAMano(v4Datos, dek = ByteArray(n)), "m") }
        foto.mal("maestra equivocada", GENERICO) { it.bovedaClave(b, "n") }
        foto.igual("maestra con un sustituto suelto") { it.bovedaClave(b, "a\uD800") }

        // Cada byte de lo sellado, y cada campo a la vista, que va en los datos asociados.
        val sal = deB64(campo(b, "salt"))
        val envuelta = deB64(campo(b, "wrappedKey"))
        val sellados = deB64(campo(b, "data"))
        foto.barrido(sal) { l, v -> l.bovedaClave(con(b, "salt", "\"${b64(v)}\""), "m") }
        foto.barrido(envuelta, listOf(0..11, 12..43, 44..59)) { l, v -> l.bovedaClave(con(b, "wrappedKey", "\"${b64(v)}\""), "m") }
        foto.barrido(sellados, listOf(0..11, sellados.size - 16 until sellados.size)) { l, v -> l.bovedaLeer(con(b, "data", "\"${b64(v)}\""), clave) }
        for ((nombre, valor) in listOf("masterCheckedAt" to "${ahora + 1}", "revision" to "4", "memoryKiB" to "1032", "iterations" to "2", "parallelism" to "2", "version" to "3", "salt" to "\"${b64(ByteArray(16))}\"")) {
            foto.mal("los datos con otro $nombre", GENERICO) { it.bovedaLeer(con(b, nombre, valor), clave) }
        }
        foto.bien("la clave no depende de la revisión") { it.bovedaClave(con(con(b, "revision", "4"), "masterCheckedAt", "0"), "m") }
        for (t in listOf("", "=", "AA=A", "A", "*", campo(b, "data").trimEnd('=').dropLast(1), campo(b, "data") + "\\n", campo(b, "data").replace('/', '_'))) {
            foto.igual("Base64 de los datos «${t.takeLast(8)}»") { it.bovedaLeer(con(b, "data", "\"$t\""), clave) }
            foto.igual("Base64 de la clave «${t.takeLast(8)}»") { it.bovedaClave(con(b, "wrappedKey", "\"$t\""), "m") }
        }
        for (n in listOf(1, 16, 24, 31, 33)) foto.igual("leer con una clave de $n bytes") { it.bovedaLeer(b, ByteArray(n)) }

        // Bien sellados y mal formados por dentro; el anidamiento, hasta 16.
        fun hondo(n: Int) = """{"nuevo":${"[".repeat(n - 1)}${"]".repeat(n - 1)}}"""
        foto.bien("anidado 16") { it.bovedaLeer(bovedaAMano(hondo(16)), clave) }
        foto.mal("anidado 17", GENERICO) { it.bovedaLeer(bovedaAMano(hondo(17)), clave) }
        foto.mal("anidado 100 000", GENERICO) { it.bovedaLeer(bovedaAMano(hondo(100_000)), clave) }
        foto.bien("corchetes dentro de un texto") { it.bovedaLeer(bovedaAMano("""{"name":"${"[".repeat(40)}\"[["}"""), clave) }
        for (d in listOf("", "{", "[]", "{}", "null", "\u0000", "{\"entries\":7}", """{"entries":[${entrada("a").replace("NOTE", "OTRO")}]}""", """{"entries":[{"id":"a"}]}""", """{"entries":[${entrada("a", ",\"favorite\":3")}]}""", "$v4Datos {}")) {
            foto.igual("datos «${d.take(40)}»") { it.bovedaLeer(bovedaAMano(d), clave) }
            foto.igual("datos de una 3 «${d.take(40)}»") { it.bovedaLeer(bovedaAMano(d, 3), clave) }
        }

        // La huella: a los 7 días pide la maestra, y con el reloj más de 5 minutos por detrás.
        val dia = 86_400_000L
        val sinVersion = bovedaAMano(lista, 3, null)
        for ((cuando, marca) in listOf(ahora to 0L, ahora + 7 * dia to 0L, ahora + 7 * dia + 1 to 0L, ahora - 1 to 0L, ahora - 300_000 to 0L, ahora - 300_001 to 0L, ahora to ahora + 300_000, ahora to ahora + 300_001, ahora + 8 * dia to ahora + 9 * dia)) {
            for (f in listOf(b, con(b, "version", "9"), con(b, "masterCheckedAt", "0"))) foto.igual("la huella en $cuando con la marca $marca") { it.bovedaHuella(f, cuando, marca) }
            // Tarea 3.7 (R46, R78): la única diferencia adrede con la 2.1.2, que pedía la maestra para pasarla a la 4. Suelta ya no se abre; dentro de una copia, sí.
            assertEquals("la 2.1.2, sin versión, en $cuando con la marca $marca", "UPGRADE", DeLa212.bovedaHuella(sinVersion, cuando, marca))
            assertEquals("hoy, sin versión, en $cuando con la marca $marca", "UNSUPPORTED", Hoy.bovedaHuella(sinVersion, cuando, marca))
        }
        foto.vistos(noEsBoveda, coste, GENERICO)
    }

    /** Lo que va en los datos asociados tal cual: el texto de la sal, los números de 64 bits, la versión y el formato. */
    @Test fun bovedaDatosAsociados() {
        val foto = Foto("los datos asociados de la bóveda")
        val datos = """{"entries":[${entrada("a")}],"name":"Casa"}"""

        // El Base64 se lee sin relleno y con bits de sobra, y la sal va en los datos asociados con el texto que trae.
        val sal = ByteArray(16) { (it + 7).toByte() }
        val texto = b64(sal)
        fun conBits(t: String): String {
            val sinRelleno = t.trimEnd('=')
            val abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
            return sinRelleno.dropLast(1) + abc[abc.indexOf(sinRelleno.last()) + 1] + t.drop(sinRelleno.length)
        }
        val salesQueValen = listOf(texto, texto.trimEnd('='), conBits(texto), conBits(texto).trimEnd('='))
        assertEquals(4, salesQueValen.distinct().size)
        for (t in salesQueValen) {
            val b = bovedaAMano(datos, salTexto = t)
            assertEquals(clave.toHexString(), foto.bien("la sal «$t», la clave") { it.bovedaClave(b, "m") })
            foto.bien("la sal «$t», los datos") { it.bovedaLeer(b, clave) }
            val guardada = foto.escribe("la sal «$t», guardar", listOf(12)) { l, azar -> l.bovedaGuardar(b, clave, datos, azar).toByteArray() }.decodeToString()
            assertEquals("la sal no se vuelve a escribir", t, campo(guardada, "salt"))
            foto.bien("la sal «$t», leer lo guardado") { it.bovedaLeer(guardada, clave) }
            foto.escribe("la sal «$t», tras la maestra", listOf(16, 12)) { l, azar -> l.bovedaTrasLaMaestra(b, clave, "m", ahora + 9, barata, azar).toByteArray() }
            for (otro in salesQueValen - t) {
                foto.mal("la sal «$t» escrita «$otro», la clave", GENERICO) { it.bovedaClave(con(b, "salt", "\"$otro\""), "m") }
                foto.mal("la sal «$t» escrita «$otro», los datos", GENERICO) { it.bovedaLeer(con(b, "salt", "\"$otro\""), clave) }
            }
        }
        for (t in listOf("$texto=", texto.dropLast(1), " $texto", "$texto\\n", texto.replaceRange(3, 4, "-"), texto.replaceRange(3, 4, "é"))) foto.mal("la sal «$t»", GENERICO) { it.bovedaClave(bovedaAMano(datos, salTexto = t), "m") }
        // Lo sellado no va en los datos asociados: las mismas formas, con los tres restos de tres (la clave envuelta, de 60 bytes, no lleva relleno).
        for (n in 0..2) {
            val b = bovedaAMano(datos + " ".repeat(n))
            val t = campo(b, "data")
            val formas = if (t.endsWith("=")) listOf(t.trimEnd('='), conBits(t), conBits(t).trimEnd('=')) else listOf(t)
            for (forma in formas) foto.bien("los datos «…${forma.takeLast(6)}»") { it.bovedaLeer(con(b, "data", "\"$forma\""), clave) }
            foto.mal("los datos con un relleno de más", GENERICO) { it.bovedaLeer(con(b, "data", "\"$t=\""), clave) }
        }
        foto.mal("la clave envuelta con relleno de más", GENERICO) { l -> bovedaAMano(datos).let { l.bovedaClave(con(it, "wrappedKey", "\"${campo(it, "wrappedKey")}=\""), "m") } }

        // La revisión y la fecha, de 64 bits y con signo.
        val dosA32 = 1L shl 32
        for (n in listOf(0, -1, -7, Int.MAX_VALUE + 1L, dosA32, dosA32 + 5, (1L shl 53) + 1, Long.MAX_VALUE, Long.MIN_VALUE)) {
            for ((nombre, b) in listOf("la revisión" to bovedaAMano(datos, revision = n), "la fecha" to bovedaAMano(datos, mirada = n), "la revisión de una 3" to bovedaAMano("[${entrada("a")}]", 3, null, revision = n))) {
                foto.bien("$nombre $n") { it.bovedaLeer(b, clave) }
                foto.bien("$nombre $n, la clave") { it.bovedaClave(b, "m") }
                foto.igual("$nombre $n, guardar") { it.bovedaGuardar(b, clave, datos, AleatorioFijo(1)) }
                foto.bien("$nombre $n, tras la maestra") { it.bovedaTrasLaMaestra(b, clave, "m", n, barata, AleatorioFijo(1)) }
            }
            foto.mal("la revisión, a 32 bits de $n", GENERICO) { it.bovedaLeer(con(bovedaAMano(datos, revision = n), "revision", "${n xor dosA32}"), clave) }
            foto.mal("la fecha, a 32 bits de $n", GENERICO) { it.bovedaLeer(con(bovedaAMano(datos, mirada = n), "masterCheckedAt", "${n xor dosA32}"), clave) }
        }

        // Leer no mira si la versión o el formato se conocen (lo mira antes la clave): solo cuenta lo que autentica (B-2).
        val formato = "\"format\":\"seguridad-vault\""
        for (v in listOf(-1, 1, 5, 99)) {
            val b = bovedaAMano("[${entrada("a")}]", v)
            foto.bien("los datos de una versión $v bien sellada") { it.bovedaLeer(b, clave) }
            foto.mal("la clave de una versión $v bien sellada", "No es una bóveda compatible") { it.bovedaClave(b, "m") }
        }
        foto.mal("los datos de una versión 5 con la forma de una 4", GENERICO) { it.bovedaLeer(bovedaAMano(datos, 5), clave) }
        val otro = bovedaAMano(datos).replace(formato, "\"format\":\"otro\"")
        foto.mal("los datos con otro formato escrito", GENERICO) { it.bovedaLeer(otro, clave) }
        foto.mal("la clave con otro formato escrito", "No es una bóveda compatible") { it.bovedaClave(otro, "m") }
        // El formato va dos veces en los datos asociados: en la etiqueta y como primer campo.
        val nonce = ByteArray(12) { 3 }
        fun selladosCon(etiqueta: String, f: String) =
            con(otro, "data", "\"${b64(nonce + gcm(clave, nonce, listOf(etiqueta, f, 4, 1024, 1, 1, texto, 5, ahora).joinToString("\u0000").toByteArray(), datos.toByteArray()))}\"")
        foto.bien("sellados con el otro formato") { it.bovedaLeer(selladosCon("otro-data-v2", "otro"), clave) }
        foto.mal("sellados con la etiqueta de siempre y el otro formato", GENERICO) { it.bovedaLeer(selladosCon("seguridad-vault-data-v2", "otro"), clave) }

        // Cambiar la maestra de una 2 o una 3: pasa a la 4 y su etiqueta (16) se pide antes que la clave nueva (32).
        val lista = "[${entrada("a", ",\"tags\":[\"x\"]")},${entrada("b", ",\"seedWords\":\"abandon about\"")}]"
        for ((v, dice) in listOf(2 to 2, 3 to 3, 2 to null, 3 to null)) {
            val b = bovedaAMano(lista, v, dice)
            val salida = foto.escribe("cambiar la maestra de una $v (dice $dice)", listOf(16, 32, 16, 12, 12)) { l, azar ->
                l.bovedaCambiarMaestra(b, clave, "otra maestra", ahora + 9, barata, azar).let { it.texto + "\n" + it.dek.toHexString() }.toByteArray()
            }.decodeToString()
            val (nueva, dek) = salida.split("\n")
            assertEquals("4", campo(nueva, "version"))
            assertEquals("6", campo(nueva, "revision"))
            val leida = foto.bien("leerla con la clave nueva") { it.bovedaLeer(nueva, dek.hexToByteArray()) } as String
            assertTrue(leida, Regex("\"vaultTag\":\"[0-9a-f]{32}\"").containsMatchIn(leida) && "abandon about" in leida)
            assertEquals(dek, foto.bien("abrirla con la maestra nueva") { it.bovedaClave(nueva, "otra maestra") })
            foto.mal("abrirla con la de antes", GENERICO) { it.bovedaClave(nueva, "m") }
        }
        foto.mal("cambiar la maestra con otra clave", GENERICO) { it.bovedaCambiarMaestra(bovedaAMano(lista, 3), ByteArray(32), "otra", ahora, barata, AleatorioFijo(1)) }
        foto.igual("cambiar la maestra a una con un sustituto suelto") { it.bovedaCambiarMaestra(bovedaAMano(lista, 3), clave, "a\uD800", ahora, barata, AleatorioFijo(1)) }
    }

    /** Lo que acepta y rechaza hoy el lector del JSON, que es menos estricto que otros: en el archivo y en los datos. */
    @Test fun bovedaJson() {
        val foto = Foto("el JSON de la bóveda")
        val noEsBoveda = "No es una bóveda compatible"
        val b = bovedaAMano("""{"entries":[${entrada("a")}]}""")
        // [con] solo cambia el valor: el campo que se prueba lleva en los datos asociados su número de verdad.
        for ((nombre, valores) in listOf(
            "version" to listOf("\"4\"", "4e0", "04", "0004", "40e-1", "4E0", "4e+0", "\"4e0\"", "\"04\""),
            "revision" to listOf("\"5\"", "50e-1", "5e0", "05", "500e-2"),
            "masterCheckedAt" to listOf("\"$ahora\"", "18e11", "0$ahora"),
            "memoryKiB" to listOf("\"1024\"", "1024e0", "01024"), "iterations" to listOf("\"1\"", "1e0", "10e-1"), "parallelism" to listOf("\"1\"", "01"),
        )) for (v in valores) {
            foto.bien("$nombre $v, la clave") { it.bovedaClave(con(b, nombre, v), "m") }
            foto.bien("$nombre $v, los datos") { it.bovedaLeer(con(b, nombre, v), clave) }
        }
        for ((nombre, valores) in listOf(
            "version" to listOf("4.0", "0.4e1", "+4", "\"+4\"", "\" 4\"", "2147483648", "4294967300", "-4294967292", "4e10", "4e-1", "0x4", "4f", "true", "\"\"", "[4]", "{}", "-", "NaN", "1e999"),
            "revision" to listOf("5.0", "0.5e1", "+5", "9223372036854775808", "-9223372036854775809", "5e19", "5e-1", "5L", "5_0"),
            "masterCheckedAt" to listOf("9223372036854775808", "1.8e12"), "memoryKiB" to listOf("4294968320", "1024.0"), "parallelism" to listOf("4294967297"),
        )) for (v in valores) for (que in listOf("la clave", "los datos")) {
            foto.mal("$nombre $v, $que", noEsBoveda) { if (que == "la clave") it.bovedaClave(con(b, nombre, v), "m") else it.bovedaLeer(con(b, nombre, v), clave) }
        }
        // Un número que se pasa de 64 bits en más de una vuelta no se rechaza: da la vuelta (es del lector de JSON; la app nunca lo escribe).
        for ((nombre, v) in listOf("revision" to "18446744073709551621", "version" to "18446744073709551620")) foto.bien("$nombre $v") { it.bovedaLeer(con(b, nombre, v), clave) }
        for ((nombre, t) in listOf(
            "la revisión repetida, vale la última" to b.replace("\"revision\":5", "\"revision\":6,\"revision\":5"), "la versión repetida" to b.replace("\"version\":4", "\"version\":9,\"version\":4"),
            "un campo que sobra, con de todo dentro" to b.dropLast(1) + ",\"nuevo\":{\"a\":[1.5e400,null,\"\\ud800\"]}}", "espacios" to " \t\r\n" + b.replace(",", " ,\n ") + "\n ",
            "con escapes" to b.replace("seguridad-vault", "seguridad\\u002dvault"), "una clave con escapes" to b.replace("\"revision\"", "\"rev\\u0069sion\""), "la barra escapada" to b.replace("/", "\\/"),
        )) {
            foto.bien("$nombre, la clave") { it.bovedaClave(t, "m") }
            foto.bien("$nombre, los datos") { it.bovedaLeer(t, clave) }
        }
        for ((nombre, t) in listOf(
            "la revisión a null" to con(b, "revision", "null"), "la versión a null" to con(b, "version", "null"), "la sal a null" to con(b, "salt", "null"), "sin la revisión" to b.replace(",\"revision\":5", ""), "sin la fecha" to b.replace(",\"masterCheckedAt\":$ahora", ""),
            "sin el coste" to b.replace(Regex("\"kdf\":\\{[^}]*\\},"), ""), "el coste vacío" to b.replace(Regex("\"kdf\":\\{[^}]*\\}"), "\"kdf\":{}"), "coma final" to b.dropLast(1) + ",}", "dos comas" to b.replaceFirst(",", ",,"), "un comentario" to b.dropLast(1) + "/**/}", "comillas simples" to b.replace('"', '\''),
            "claves sin comillas" to b.replace("\"revision\"", "revision"), "la sal sin comillas" to con(b, "salt", campo(b, "salt").trimEnd('=')), "un escape que no existe" to b.replace("seguridad-vault", "seguridad\\x2dvault"), "un salto crudo en el formato" to b.replace("seguridad-vault", "seguridad-\nvault"), "algo detrás" to "$b}", "otra detrás" to b + b,
        )) {
            foto.igual("$nombre, la clave") { it.bovedaClave(t, "m") }
            foto.igual("$nombre, los datos") { it.bovedaLeer(t, clave) }
        }

        // Dentro, en los datos.
        fun leer(que: String, datos: ByteArray) = foto.igual(que) { it.bovedaLeer(bovedaAMano(datos), clave) }
        fun lee(datos: String, dentro: String) = (leer(datos, datos.toByteArray()) as? Desenlace.Bien ?: throw AssertionError("no se lee $datos")).let { assertTrue("$datos da ${it.v}", dentro in it.v as String) }
        fun noLee(datos: String) = assertEquals(datos, Desenlace.Mal("CryptoFailure", GENERICO), leer(datos, datos.toByteArray()))
        fun uno(campos: String) = """{"entries":[{"id":"a","type":"NOTE","title":"t",$campos}]}"""
        lee(uno(""""createdAt":"1","updatedAt":2"""), "\"createdAt\":1,")
        lee(uno(""""createdAt":1e3,"updatedAt":002"""), "\"createdAt\":1000,\"updatedAt\":2")
        lee(uno(""""createdAt":1,"updatedAt":2,"favorite":"true""""), "\"favorite\":true")
        lee(uno(""""createdAt":-0,"updatedAt":${Long.MIN_VALUE}"""), "\"updatedAt\":${Long.MIN_VALUE}")
        lee(uno(""""createdAt":1,"createdAt":3,"updatedAt":2,"title":"u""""), "\"title\":\"u\",\"createdAt\":3")
        lee("""{"name":"uno","name":"dos"}""", "\"name\":\"dos\"")
        lee("""{"entries":null,"name":"x"}""", "\"name\":\"x\"")
        lee(uno(""""createdAt":1,"updatedAt":2,"notesFormat":"OTRO""""), "\"title\":\"t\"")
        lee("{\"name\":\"a\nb\tc\u0000d\"}", "a\\nb\\tc\\u0000d")
        lee("""{"name":"\ud800x"}""", "\uD800x")
        lee("""{"name":"\ud83d\udd10\/\u00e9"}""", "🔐/é")
        lee("""{"nuevo":[1.50,{"a":nada}],"name":"x"}""", "\"name\":\"x\"")
        for (campos in listOf("1.5", "1.0", "+1", "9223372036854775808", "1e19", "1e-1", "true", "null", "[]", "\"\"")) noLee(uno("\"createdAt\":$campos,\"updatedAt\":2"))
        noLee("""{"name":"x",}""")
        noLee("\uFEFF{\"name\":\"x\"}")
        for (d in listOf(
            """{"name":"\x"}""", """{"name":"\u12"}""", """{"name":"\u+123"}""", """{"name":x}""", """{name:"x"}""", """{"name":7}""", """{"name":true}""", """{"name":null}""", """{"name":"x"}/**/""", """{"name":"x"}//""", """{"name" "x"}""", """{"name":"x" "vaultTag":""}""",
            """{"name":"x"""", """{"name":"x}""", "{'name':'x'}", " \n{\"name\":\"x\"}\t ", "\u00A0{\"name\":\"x\"}", """{"name":"x"}{}""", """{"entries":[,]}""", """{"entries":{}}""", """{"entries":[null]}""", """{"NAME":"x"}""", """{"entries":[],"entries":null}""",
            uno(""""createdAt":1,"updatedAt":2,"favorite":TRUE"""), uno(""""createdAt":1,"updatedAt":2,"favorite":1"""), uno(""""createdAt":1,"updatedAt":2,"favorite":null"""), uno(""""createdAt":1,"updatedAt":2,"type":"note""""), uno(""""createdAt":1,"updatedAt":2,"type":null"""),
            uno(""""createdAt":1,"updatedAt":2,"tags":null"""), uno(""""createdAt":1,"updatedAt":2,"tags":[1,true]"""), uno(""""createdAt":1,"updatedAt":2,"tags":"x""""),
        )) leer(d, d.toByteArray())
        // El JSON que no es UTF-8 también se lee con los reemplazos de Java.
        for ((nombre, t, n) in utf8RaroEnUnTexto()) {
            val d = leer("no es UTF-8, $nombre", "{\"name\":\"".toByteArray() + t + "\"}".toByteArray())
            assertEquals(nombre, n, reemplazos((d as Desenlace.Bien).v as String))
        }
        foto.vistos(noEsBoveda, GENERICO)
    }

    /**
     * **Una diferencia de hoy con la 2.1.2** (la única que se ha encontrado; AD-16, documentada en `aead`): leer los datos
     * con una clave que no mide 32 bytes. La 2.1.2 abría los sellados con AES-128 o AES-192 y con una clave vacía lanzaba
     * `IllegalArgumentException`; el núcleo rechaza todas como un dato que no se abre. No se llega a ella desde la app: en
     * los dos códigos [Lado.bovedaClave] rechaza una clave de otro tamaño, que es de donde sale la de la huella.
     */
    @Test fun leerConUnaClaveQueNoMide32() {
        for (n in listOf(16, 24)) {
            val b = bovedaAMano("""{"entries":[]}""", dek = ByteArray(n) { 9 })
            assertTrue("$n", desenlace { DeLa212.bovedaLeer(b, ByteArray(n) { 9 }) } is Desenlace.Bien)
            assertEquals("$n", Desenlace.Mal("CryptoFailure", GENERICO), desenlace { Hoy.bovedaLeer(b, ByteArray(n) { 9 }) })
            for (l in Lado.LOS_DOS) assertEquals("$n", Desenlace.Mal("CryptoFailure", GENERICO), desenlace { l.bovedaClave(b, "m") })
        }
        val b = bovedaAMano("""{"entries":[]}""")
        assertEquals(Desenlace.Mal("IllegalArgumentException", "Empty key"), desenlace { DeLa212.bovedaLeer(b, ByteArray(0)) })
        assertEquals(Desenlace.Mal("CryptoFailure", GENERICO), desenlace { Hoy.bovedaLeer(b, ByteArray(0)) })
    }

    // ---------------------------------------------------------------- La copia

    private fun zip(vararg archivos: Pair<String, ByteArray>, nivel: Int = 6): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> z.setLevel(nivel); for ((n, b) in archivos) { z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray()

    /** Lee una copia y, si falla, comprueba que no ha dejado ningún archivo. */
    private fun leerCopia(l: Lado, copia: InputStream): Any {
        val carpeta = File(tmp.root, "copia").apply { deleteRecursively(); mkdirs() }
        try {
            return l.copiaLeer(copia, carpeta)
        } catch (e: Exception) {
            assertEquals("lo que deja una copia que no se lee", emptyList<String>(), carpeta.list()!!.toList())
            throw e
        }
    }

    private fun leerCopia(l: Lado, copia: ByteArray) = leerCopia(l, ByteArrayInputStream(copia))
    private fun id(n: Int) = "%032x".format(n)

    @Test fun copia() {
        val foto = Foto("la copia")
        val v4 = bovedaAMano("""{"entries":[${entrada("a")}],"vaultTag":"${"0a".repeat(16)}"}""")
        val v3 = bovedaAMano("[${entrada("a")}]", 3)
        val marca = "seguridad-backup"
        val danada = "La copia está dañada o no es una copia de Clavero. Elige otra copia."
        val nueva = "La copia es de una versión más nueva de Clavero. Actualiza Clavero."
        val pesa6 = "Un archivo de la copia pasa de 6 MB"

        // Los adjuntos: la clave, el id y el nonce, en ese orden; sus bytes y su referencia.
        val carpetas = carpetasDeLosDos()
        val refs = listOf("hola.txt" to datos(500), "../ñ.bin" to ByteArray(0)).mapIndexed { i, (nombre, contenido) ->
            foto.escribe("adjunto $nombre", listOf(32, 16, 12), semilla = 20L + i) { l, azar ->
                val dir = carpetas.getValue(l)
                val ref = l.adjuntoCrear(dir, contenido, nombre, azar)
                (ref + "\n" + File(dir, campo(ref, "id") + ".bin").readBytes().toHexString()).toByteArray()
            }.decodeToString().substringBefore('\n').also { ref -> assertEquals(contenido.toHexString(), foto.bien("abrir $nombre") { it.adjuntoAbrir(carpetas.getValue(it), ref) }) }
        }
        val danado = "El adjunto está dañado o se ha cambiado"
        val ref = refs[0]
        val archivo = File(carpetas.getValue(DeLa212), campo(ref, "id") + ".bin").readBytes()
        val dirHostil = tmp.newFolder("hostil")
        for ((nombre, v) in variantes(archivo, listOf(0..11, 12 until archivo.size))) {
            File(dirHostil, campo(ref, "id") + ".bin").writeBytes(v)
            foto.mal("adjunto, $nombre", danado) { it.adjuntoAbrir(dirHostil, ref) }
            // Con la suma de lo tocado, lo que lo caza es la etiqueta.
            foto.mal("adjunto con su suma, $nombre", danado) { it.adjuntoAbrir(dirHostil, con(ref, "sha256", "\"${sha256(v)}\"")) }
        }
        File(dirHostil, id(1) + ".bin").writeBytes(archivo)
        for ((nombre, valor) in listOf("id" to "\"${id(1)}\"", "id" to "\"${id(2)}\"", "id" to "\"../${id(1)}\"", "size" to "499", "size" to "-1", "size" to "5242881", "key" to "\"${b64(ByteArray(32))}\"", "key" to "\"AAAA\"", "key" to "\"*\"", "sha256" to "\"${sha256(archivo).uppercase()}\"")) {
            foto.mal("referencia con $nombre $valor", danado) { it.adjuntoAbrir(if (valor.contains(id(1))) dirHostil else carpetas.getValue(it), con(ref, nombre, valor)) }
        }

        // Escribir: con adjuntos, lo mismo dentro y no los mismos bytes, porque la 2.1.2 cambiaba el nivel y en Android 13 salían rotos (R81;
        // diferencia 13 de la §2.2). Su fecha es vieja, para que se vea si la copia la lleva. Sin ellos, los mismos bytes: el ZIP lleva
        // la hora (de 2 en 2 segundos), así que se repite si cambia entre medias.
        val adjuntos = refs.associate { campo(it, "id") to File(carpetas.getValue(DeLa212), campo(it, "id") + ".bin") }
        for (f in adjuntos.values) assertTrue(f.setLastModified(1_700_000_000_000))
        val sumas = refs.associate { campo(it, "id") to campo(it, "sha256") }
        for ((nombre, boveda, adj) in listOf(Triple("de una 4", v4, adjuntos), Triple("de una 3", v3, adjuntos), Triple("sin adjuntos", v4, emptyMap()), Triple("de algo que no es una bóveda", "{}", emptyMap()))) {
            val antes = System.currentTimeMillis()
            var a = DeLa212.copiaEscribir(boveda, adj, sumas)
            var b = Hoy.copiaEscribir(boveda, adj, sumas)
            val ahora = System.currentTimeMillis()
            val dentro = listOf(marca, "vault.json") + adj.keys.sorted().map { "att/$it.bin" }
            for (copia in listOf(a, b)) assertEquals("la copia $nombre", dentro, nombres(copia))
            if (adj.isEmpty()) {
                for (intento in 1..4) if (!a.contentEquals(b)) {
                    a = DeLa212.copiaEscribir(boveda, adj, sumas)
                    b = Hoy.copiaEscribir(boveda, adj, sumas)
                }
                assertArrayEquals("la copia $nombre", a, b)
            } else {
                for (n in dentro) assertArrayEquals("la copia $nombre, $n", contenido(a, n), contenido(b, n))
                val (dice, horas) = loQueDice(b)
                assertEquals("lo que dice la copia $nombre", loQueDice(a).first, dice)
                assertTrue("la hora de la copia $nombre: $horas", horas.all { it in antes - 2_000..ahora })
                // Nada detrás de su registro final, que sin comentario mide 22 bytes.
                assertEquals("el final de la copia $nombre", listOf("504b0506", "0000"), b.takeLast(22).toByteArray().toHexString().let { listOf(it.take(8), it.takeLast(4)) })
            }
            // Cada una, con los dos lectores: la huella es la de la 2.1.2.
            val leida = foto.bien("leer la copia $nombre") { leerCopia(it, a) }
            for (l in listOf(DeLa212, Hoy)) assertEquals("la copia de hoy $nombre", leida, leerCopia(l, b))
        }
        val uno = adjuntos.entries.first()
        foto.igual("un adjunto con otra suma") { it.copiaEscribir(v4, adjuntos, mapOf(uno.key to "00".repeat(32))) }
        foto.igual("un adjunto que falta") { it.copiaEscribir(v4, mapOf(id(9) to File(tmp.root, "no está")), mapOf(id(9) to "00".repeat(32))) }
        foto.igual("un id que no lo es") { it.copiaEscribir(v4, mapOf("X" to uno.value)) }
        val pequeno = tmp.newFile("pequeño").apply { writeBytes(ByteArray(3)) }
        foto.igual("1 999 adjuntos no caben") { it.copiaEscribir(v3, (1..1_999).associate { n -> id(n) to pequeno }) }
        val gordo = tmp.newFile("gordo").apply { writeBytes(ByteArray(6 * 1024 * 1024 + 1)) }
        for (b in listOf(v3, v4)) foto.igual("un adjunto de 6 MB y un byte") { it.copiaEscribir(b, mapOf(id(1) to gordo)) }
        foto.igual("una bóveda 3 de más de 6 MB") { it.copiaEscribir(v3 + " ".repeat(6 * 1024 * 1024), emptyMap()) }

        // Las tres marcas, y las que no.
        val vault = "vault.json" to v4.toByteArray()
        for (n in 1..3) assertEquals(n, (foto.bien("marca $n") { leerCopia(it, zip(marca to "$n\n".toByteArray(), vault)) } as List<*>)[0])
        for (m in listOf("4\n", "10\n", "99999\n")) foto.mal("marca ${m.trim()}", nueva) { leerCopia(it, zip(marca to m.toByteArray(), vault)) }
        for (m in listOf("", "\n", "0\n", "2", "2\r\n", "-1\n", "02\n", "03\n", "4", "x\n", "٤\n", "99999999999999999999\n", " 4\n", "4\n\n")) foto.igual("marca «$m»") { leerCopia(it, zip(marca to m.toByteArray(), vault)) }
        val dos = marca to "2\n".toByteArray()
        val tres = marca to "3\n".toByteArray()
        val bin = "att/${id(1)}.bin" to datos(40)
        for ((nombre, c) in listOf(
            "sin marca" to zip(vault), "la marca, la segunda" to zip(vault, dos), "sin bóveda" to zip(dos, bin), "solo la marca" to zip(dos), "vacía" to zip("x" to ByteArray(0)), "no es un ZIP" to v4.toByteArray(),
            "marca nueva y sin bóveda" to zip(marca to "4\n".toByteArray()),
        )) foto.igual(nombre) { leerCopia(it, c) }
        foto.mal("una marca de más arriba y nada más", nueva) { leerCopia(it, zip(marca to "4\n".toByteArray())) }
        foto.bien("nombres que no conoce") { leerCopia(it, zip(tres, "../fuera" to datos(9), "att/X.bin" to datos(9), "att/${id(1)}.bin/x" to datos(9), "att/${id(1).uppercase().replace('0', 'A')}.bin" to datos(9), vault, bin)) }
        foto.bien("la bóveda después de los adjuntos") { leerCopia(it, zip(tres, bin, vault)) }
        val doble = { a: String, b: String -> zip(tres, vault, "att/${id(1)}.bin" to datos(4), "att/${id(2)}.bin" to datos(5), a to datos(6)).let { z -> reemplaza(z, a, b) } }
        foto.mal("un adjunto dos veces", danada) { leerCopia(it, doble("att/${id(3)}.bin", "att/${id(1)}.bin")) }
        foto.mal("dos bóvedas", danada) { leerCopia(it, doble("vault.jsox", "vault.json")) }
        foto.igual("dos marcas") { leerCopia(it, doble("seguridad-backuq", marca)) }

        // Los topes: archivos, tamaño de cada uno, total, y lo que se lee del archivo.
        fun con(n: Int) = zip(dos, vault, *(3..n).map { "x$it" to ByteArray(0) }.toTypedArray())
        foto.bien("2 000 archivos") { leerCopia(it, con(2_000)) }
        foto.mal("2 001 archivos", "La copia tiene más de 2 000 archivos") { leerCopia(it, con(2_001)) }
        val mb = 1024 * 1024
        for ((m, tope) in listOf(dos to 6 * mb, tres to 33 * mb)) {
            val texto = if (m === dos) pesa6 else "Un archivo de la copia pasa de 33 MB"
            foto.bien("bóveda de $tope") { leerCopia(it, zip(m, "vault.json" to ByteArray(tope) { 32 })) }
            foto.mal("bóveda de $tope y un byte", texto) { leerCopia(it, zip(m, "vault.json" to ByteArray(tope + 1) { 32 })) }
            foto.bien("otro archivo de 6 MB") { leerCopia(it, zip(m, vault, "x" to ByteArray(6 * mb), bin.first to ByteArray(6 * mb))) }
            foto.mal("otro archivo de 6 MB y un byte", pesa6) { leerCopia(it, zip(m, vault, "x" to ByteArray(6 * mb + 1))) }
            foto.mal("adjunto de 6 MB y un byte", pesa6) { leerCopia(it, zip(m, vault, bin.first to ByteArray(6 * mb + 1))) }
        }
        // 100 MB en todo: la marca (2 bytes), 16 archivos de 6 MB y el resto.
        fun total(n: Int) = zip(dos, "vault.json" to ByteArray(4 * mb - 2 + n) { 32 }, *(1..16).map { "x$it" to ByteArray(6 * mb) }.toTypedArray(), nivel = 1)
        foto.bien("100 MB justos") { leerCopia(it, total(0)) }
        foto.mal("100 MB y un byte", "La copia pasa de 100 MB") { leerCopia(it, total(1)) }
        val leido = 110L * mb
        for (l in Lado.LOS_DOS) {
            val sinFin = BloquesVacios()
            assertEquals(Desenlace.Mal("CryptoFailure", "La copia pasa de 100 MB"), desenlace { leerCopia(l, sinFin) })
            assertTrue("de unos bloques vacíos sin fin se leen ${sinFin.leidos} bytes", sinFin.leidos in leido..leido + mb)
        }

        // Cada byte de una copia pequeña, y su principio, que es lo que se mira antes de pedir la contraseña.
        val entera = zip(tres, vault, bin)
        foto.barrido(entera, listOf(0..3, 26..29, entera.size - 22 until entera.size)) { l, v -> leerCopia(l, v) }
        foto.barrido(entera.copyOf(64)) { l, v -> l.copiaPorSuPrincipio(v) }
        for (p in listOf("{", "  \r\n\t{", "\uFEFF{", "[", " ".repeat(64), " ".repeat(63), "", "\u000B{")) foto.igual("principio «$p»") { it.copiaPorSuPrincipio(p.toByteArray()) }

        // Los datos de una copia, como los guardaría «Importar copia».
        val forma = "La copia está dañada: no se puede importar. Elige otra copia."
        fun datosDe(nombre: String, d: String, version: Int = 4) = foto.igual(nombre) { it.copiaDatos(bovedaAMano(d, version), "m", AleatorioFijo(8)) }
        fun entradas(n: Int) = (1..n).joinToString(",") { entrada("$it") }
        fun etiquetas(n: Int) = entrada("a", ",\"tags\":[" + (1..n).joinToString(",") { "\"$it\"" } + "]")
        assertTrue(datosDe("una 4 sin etiqueta de bóveda", """{"entries":[${entrada("a")}]}""") is Desenlace.Bien)
        assertTrue(datosDe("una 3", "[${entrada("a")}]", 3) is Desenlace.Bien)
        assertTrue(datosDe("una 2", "[${entrada("a")}]", 2) is Desenlace.Bien)
        assertTrue(datosDe("10 001 entradas", """{"entries":[${entradas(10_001)}]}""") is Desenlace.Bien)
        assertTrue(datosDe("10 000 etiquetas en una entrada", """{"entries":[${etiquetas(10_000)}]}""") is Desenlace.Bien)
        assertTrue(datosDe("10 000 etiquetas de más entre dos", """{"entries":[${etiquetas(10_000)},${etiquetas(20).replace("\"id\":\"a\"", "\"id\":\"b\"")}]}""") is Desenlace.Bien)
        for ((nombre, d) in listOf(
            "10 001 etiquetas en una entrada" to """{"entries":[${etiquetas(10_001)}]}""",
            "10 001 etiquetas de más entre dos" to """{"entries":[${etiquetas(10_000)},${etiquetas(21).replace("\"id\":\"a\"", "\"id\":\"b\"")}]}""",
            "10 001 carpetas" to """{"folders":[${(1..10_001).joinToString(",") { "{\"id\":\"$it\",\"name\":\"n\"}" }}]}""",
            "un nombre de campo con una barra" to """{"entries":[${entrada("a", ",\"n\\u006ftes\":\"x\"")}]}""",
            "el mismo id dos veces" to """{"entries":[${entrada("a")},${entrada("a")}]}""",
            "una etiqueta de bóveda que no lo es" to """{"entries":[],"vaultTag":"${"0A".repeat(16)}"}""",
            "un contacto con adjunto" to """{"entries":[${entrada("a", ",\"attachments\":[$ref]").replace("NOTE", "CONTACT")}]}""",
            "un adjunto de 5 MB y un byte" to """{"entries":[${entrada("a", ",\"attachments\":[${con(ref, "size", "5242881")}]")}]}""",
        )) assertEquals(nombre, Desenlace.Mal("CryptoFailure", forma), datosDe(nombre, d))
        datosDe("dos identidades", """{"entries":[${entrada("a").replace("NOTE", "IDENTITY")},${entrada("b").replace("NOTE", "IDENTITY")}]}""")
        // El orden: la clave, el anidamiento, la forma y los datos.
        foto.mal("la forma y datos que no se decodifican", forma) { it.copiaDatos(bovedaAMano("""{"a\u0062":1,"entries":7}"""), "m", AleatorioFijo(8)) }
        foto.mal("el anidamiento y la forma", GENERICO) { it.copiaDatos(bovedaAMano("""{"a\u0062":${"[".repeat(17)}${"]".repeat(17)}}"""), "m", AleatorioFijo(8)) }
        foto.mal("la maestra y la forma", GENERICO) { it.copiaDatos(bovedaAMano("""{"a\u0062":1}"""), "x", AleatorioFijo(8)) }

        foto.vistos(danada, nueva, pesa6, danado, forma, GENERICO, "La copia pasa de 100 MB", "La copia tiene más de 2 000 archivos")
    }

    private fun carpetasDeLosDos(): Map<Lado, File> = Lado.LOS_DOS.mapIndexed { i, l -> l to tmp.newFolder("att$i") }.toMap()
    private fun sha256(b: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(b).toHexString()

    /** Lo que un ZIP dice de cada archivo, en su orden, y de sí mismo: del directorio central, y el campo extra también de cada cabecera. */
    private fun loQueDice(zip: ByteArray): Pair<List<Any?>, List<Long>> {
        val archivo = File(tmp.root, "dice.zip").apply { writeBytes(zip) }
        val locales = ZipInputStream(ByteArrayInputStream(zip)).use { z -> generateSequence { z.nextEntry }.map { it.extra?.toHexString() to it.time }.toList() }
        return ZipFile(archivo).use { z ->
            val central = z.entries().toList()
            val dicho = central.map { listOf(it.name, it.size, it.crc, it.method, it.extra?.toHexString(), it.comment) } + listOf(z.comment, locales.map { it.first })
            dicho to central.map { it.time } + locales.map { it.second }
        }
    }

    private fun contenido(zip: ByteArray, nombre: String): ByteArray =
        ZipInputStream(ByteArrayInputStream(zip)).use { z -> generateSequence { z.nextEntry }.first { it.name == nombre }.let { z.readBytes() } }
    private fun nombres(zip: ByteArray): List<String> = ZipInputStream(ByteArrayInputStream(zip)).use { z -> generateSequence { z.nextEntry }.map { it.name }.toList() }

    /** Cambia el nombre [de] por [a] (del mismo largo) en todo el ZIP: `ZipOutputStream` no deja escribir dos iguales. */
    private fun reemplaza(zip: ByteArray, de: String, a: String): ByteArray {
        assertEquals(de.length, a.length)
        val s = zip.toString(Charsets.ISO_8859_1)
        assertTrue(de in s)
        return s.replace(de, a).toByteArray(Charsets.ISO_8859_1)
    }

    /** Una copia con la marca y un archivo hecho de bloques de deflate vacíos, sin fin: no da ni un byte de contenido. */
    private inner class BloquesVacios : InputStream() {
        private val inicio = zip("seguridad-backup" to "2\n".toByteArray()).let { z ->
            // Hasta el directorio central, y otra cabecera local: nombre «x», deflate, tamaños después.
            z.copyOf(z.toString(Charsets.ISO_8859_1).indexOf("PK\u0001\u0002")) + byteArrayOf(0x50, 0x4b, 3, 4, 20, 0, 8, 0, 8, 0) + ByteArray(16) + byteArrayOf(1, 0, 0, 0, 'x'.code.toByte())
        }
        private val bloque = byteArrayOf(0, 0, 0, -1, -1)
        private var i = 0L
        val leidos get() = i
        override fun read(): Int = (if (i < inicio.size) inicio[i.toInt()] else bloque[((i - inicio.size) % 5).toInt()]).toInt().and(0xFF).also { i++ }
        override fun read(b: ByteArray, off: Int, len: Int): Int { for (k in 0 until len) b[off + k] = read().toByte(); return len }
    }

    // ---------------------------------------------------------------- Clave pública

    private val yo = ByteArray(32) { it.toByte() }
    private val ana = ByteArray(32) { (0xA0 + it).toByte() }
    private val otra = ByteArray(32) { (0x60 + it).toByte() }
    private val firmante = IdentidadDeLa212(yo)
    private val destino = IdentidadDeLa212(ana)
    private val tarjetaDeAna = DeLa212.tarjetaEscribir(ana, "Ana")
    private val noCompatible = "No es un dato compatible"
    private val otroTipo = "Es de otro tipo"

    private fun cabecera(tipo: Int) = byteArrayOf(0x53, 0x47, 2, tipo.toByte(), 1)

    private fun tipoDe(b: ByteArray) = b[3].toInt()

    /** Una tarjeta armada a mano y bien firmada, con el nombre y la clave de cifrado que se quieran. */
    private fun tarjetaAMano(nombre: ByteArray, kem: ByteArray = destino.kemPublic, largo: Int = nombre.size, cab: ByteArray = tarjetaDeAna.copyOf(5), firmaMala: Boolean = false): ByteArray {
        val cuerpo = cab + destino.edPublic + kem + largo.toByte() + nombre
        val firma = destino.sign("seguridad-card-v1", cuerpo)
        return cuerpo + if (firmaMala) firma.con(5 to firma[5] + 1) else firma
    }

    @Test fun tarjeta() {
        val foto = Foto("la tarjeta")
        for (semilla in listOf(yo, ana, otra, ByteArray(32), ByteArray(32) { -1 })) foto.bien("las claves públicas") { it.publicas(semilla) }
        for (n in listOf(0, 31, 33)) foto.igual("una semilla de $n bytes") { it.publicas(ByteArray(n)) }

        val largo = "El nombre es demasiado largo: como máximo 64 bytes en UTF-8"
        val caracteres = "El nombre de la tarjeta tiene caracteres de control, de dirección del texto, invisibles o no permitidos"
        val nombreMalo = "El nombre de la tarjeta no es válido"
        val firmaMala = "La firma de la tarjeta no es válida"
        val claveMala = "La clave de cifrado de la tarjeta no es válida"
        val danada = "La tarjeta está dañada o incompleta"
        val grande = "La tarjeta es demasiado grande"

        // Escribir: no pide nada al aleatorio; el nombre va en NFC y se mira el largo antes que los caracteres.
        for (nombre in listOf("", "Ana", "e\u0301", "a".repeat(64), "ñ".repeat(32), "👩‍💻", "\u212B")) {
            val t = foto.escribe("nombre «$nombre»", emptyList()) { l, _ -> l.tarjetaEscribir(ana, nombre) }
            foto.bien("leer «$nombre»") { it.tarjetaLeer(t) }
            foto.bien("sus textos") { it.tarjetaTextos(t) }
        }
        foto.mal("escribir 65 bytes", largo) { it.tarjetaEscribir(ana, "a".repeat(65)) }
        foto.mal("escribir 65 bytes con un control", largo) { it.tarjetaEscribir(ana, "a".repeat(64) + "\u0000") }
        foto.mal("escribir un control", caracteres) { it.tarjetaEscribir(ana, "a\u0000") }
        foto.mal("escribir un sustituto suelto y 65 bytes", nombreMalo) { it.tarjetaEscribir(ana, "a".repeat(65) + "\uD800") }

        // Leer: cada byte; con firma buena, el nombre y la clave.
        val t = tarjetaDeAna
        foto.barrido(t, listOf(0..4, 5..36, 37..1220, 1221..1252, 1253..1253, 1254..1256, t.size - 64 until t.size, t.size - 32 until t.size)) { l, v -> l.tarjetaLeer(v) }
        for (byte in 0..4) for (v in 0..255) foto.igual("cabecera, byte $byte = $v") { it.tarjetaLeer(t.con(byte to v)) }
        for (v in 0..255) foto.igual("largo del nombre $v") { it.tarjetaLeer(tarjetaAMano("Ana".toByteArray(), largo = v)) }
        for (v in listOf(0, 1, 63, 64)) foto.bien("un nombre de $v bytes") { it.tarjetaLeer(tarjetaAMano(ByteArray(v) { 97 })) }
        for (v in listOf(65, 255)) foto.mal("un nombre de $v bytes", largo) { it.tarjetaLeer(tarjetaAMano(ByteArray(v) { 97 })) }
        for (hex in listOf("ff", "c080", "eda080", "f4908080", "c3", "e282")) foto.mal("nombre que no es UTF-8, $hex", nombreMalo) { it.tarjetaLeer(tarjetaAMano(hex.hexToByteArray())) }
        for (n in listOf("e\u0301", "\u212B", "\u1100\u1161", "a\u0323\u0307".reversed())) foto.igual("nombre «$n» sin normalizar") { it.tarjetaLeer(tarjetaAMano(n.toByteArray())) }
        // Los 65 536 primeros caracteres y algunos de los planos de arriba, por la función que los mira
        // (con la tarjeta entera costarían una firma cada uno); debajo, los que cierran cada rango, con ella.
        val prohibidos = { l: Lado -> ((0..0xFFFF) + listOf(0x1BC9F, 0x1BCA0, 0x1BCA3, 0x1BCA4, 0x1D172, 0x1D173, 0x1D17A, 0x1D17B, 0x1F600, 0xDFFFF, 0xE0000, 0xE0001, 0xE0FFF, 0xE1000, 0xEFFFF, 0xF0000, 0x10FFFF)).filter { cp ->
            !l.nombrePermitido(cp)
        } }
        assertEquals("los caracteres que no puede tener un nombre", prohibidos(DeLa212), prohibidos(Hoy))
        for (cp in listOf(0, 0x1F, 0x7F, 0x9F, 0xAD, 0x34F, 0x61C, 0x115F, 0x200B, 0x200E, 0x2028, 0x202E, 0x2060, 0x206F, 0x3164, 0xE000, 0xFEFF, 0xFFA0, 0xFFFB, 0xE0001, 0xF0000)) {
            foto.mal("nombre con U+%04X".format(cp), caracteres) { it.tarjetaLeer(tarjetaAMano(("a" + String(Character.toChars(cp))).toByteArray())) }
        }
        for (cp in listOf(0x20, 0x7E, 0xA0, 0x200C, 0x200D, 0x3000, 0xFE0F, 0x1F600)) foto.igual("nombre con U+%04X, permitido".format(cp)) { it.tarjetaLeer(tarjetaAMano(("a" + String(Character.toChars(cp))).toByteArray())) }

        // La clave de cifrado: los coeficientes de ML-KEM por debajo de 3329, y X25519 que no sea de orden pequeño.
        val kem = destino.kemPublic
        val x = kem.size - 32
        fun conX(hex: String) = tarjetaAMano("Ana".toByteArray(), kem.con(x, hex.hexToByteArray()))
        foto.mal("ML-KEM con un coeficiente de 4095", claveMala) { it.tarjetaLeer(tarjetaAMano("Ana".toByteArray(), kem.con(0 to 0xFF, 1 to kem[1].toInt().or(0x0F)))) }
        foto.mal("ML-KEM con un coeficiente de 3329", claveMala) { it.tarjetaLeer(tarjetaAMano("Ana".toByteArray(), kem.con(0 to 0x01, 1 to (kem[1].toInt() and 0xF0 or 0x0D)))) }
        foto.bien("ML-KEM con un coeficiente de 3328") { it.tarjetaLeer(tarjetaAMano("Ana".toByteArray(), kem.con(0 to 0x00, 1 to (kem[1].toInt() and 0xF0 or 0x0D)))) }
        for (hex in listOf(
            "00".repeat(32), "01" + "00".repeat(31), "e0eb7a7c3b41b8ae1656e3faf19fc46ada098deb9c32b1fd866205165f49b800", "5f9c95bca3508c24b1d0b1559c83ef5b04445cc4581c8e86d8224eddd09f1157",
            "ec" + "ff".repeat(30) + "7f", "ed" + "ff".repeat(30) + "7f", "ee" + "ff".repeat(30) + "7f",
            "00".repeat(31) + "80", "ed" + "ff".repeat(30) + "ff",
        )) foto.mal("X25519 de orden pequeño, ${hex.take(6)}…${hex.takeLast(2)}", claveMala) { it.tarjetaLeer(conX(hex)) }
        for (hex in listOf("09" + "00".repeat(31), "02" + "00".repeat(31), "ff".repeat(32), "ef" + "ff".repeat(30) + "7f")) foto.bien("X25519 ${hex.take(4)}…") { it.tarjetaLeer(conX(hex)) }

        // El orden.
        val a = "Ana".toByteArray()
        val kemMala = kem.con(0 to 0xFF, 1 to 0xFF)
        foto.bien("a mano") { it.tarjetaLeer(tarjetaAMano(a)) }
        foto.mal("4 097 bytes y otra marca", grande) { it.tarjetaLeer(ByteArray(4_097)) }
        foto.mal("4 096 bytes y otra marca", noCompatible) { it.tarjetaLeer(ByteArray(4_096)) }
        foto.mal("4 096 bytes con la cabecera buena", danada) { it.tarjetaLeer(t.copyOf(4_096)) }
        foto.mal("versión y tipo", noCompatible) { it.tarjetaLeer(t.con(2 to 1, 3 to 1)) }
        foto.mal("tipo y suite", noCompatible) { it.tarjetaLeer(t.con(3 to 1, 4 to 2)) }
        foto.mal("tipo que no existe", noCompatible) { it.tarjetaLeer(t.con(3 to 0xEE)) }
        foto.mal("otro tipo y corta", otroTipo) { it.tarjetaLeer(DeLa212.archivoFirmar(ByteArrayInputStream(a), ana)) }
        foto.mal("corta y nombre largo", danada) { it.tarjetaLeer(t.con(1253 to 65).copyOf(1317)) }
        foto.mal("nombre largo y no cuadra", largo) { it.tarjetaLeer(t.con(1253 to 65)) }
        foto.mal("nombre largo y firma", largo) { it.tarjetaLeer(tarjetaAMano(ByteArray(65) { 97 }, firmaMala = true)) }
        foto.mal("no cuadra y firma", danada) { it.tarjetaLeer(t.con(1253 to 4, t.size - 1 to 0)) }
        foto.mal("firma y nombre que no es UTF-8", firmaMala) { it.tarjetaLeer(tarjetaAMano(byteArrayOf(-1), firmaMala = true)) }
        foto.mal("firma y nombre sin normalizar", firmaMala) { it.tarjetaLeer(tarjetaAMano("e\u0301".toByteArray(), firmaMala = true)) }
        foto.mal("firma y clave", firmaMala) { it.tarjetaLeer(tarjetaAMano(a, kemMala, firmaMala = true)) }
        foto.mal("nombre que no es UTF-8 y clave", nombreMalo) { it.tarjetaLeer(tarjetaAMano(byteArrayOf(-1), kemMala)) }
        foto.mal("nombre sin normalizar y con un invisible", nombreMalo) { it.tarjetaLeer(tarjetaAMano("e\u0301\u200B".toByteArray(), kemMala)) }
        foto.mal("nombre con un invisible y clave", caracteres) { it.tarjetaLeer(tarjetaAMano("a\u200B".toByteArray(), kemMala)) }

        // El texto y el QR.
        val (texto, qr) = DeLa212.tarjetaTextos(t)
        for ((nombre, s) in listOf("texto" to texto, "QR" to qr)) {
            foto.bien(nombre) { it.tarjetaDeTexto(s) }
            for (n in 0..s.length step 41) foto.igual("$nombre cortado en $n") { it.tarjetaDeTexto(s.take(n)) }
            for (i in 0 until s.length step 23) for (c in "A0-_*é ") foto.igual("$nombre, «$c» en $i") { it.tarjetaDeTexto(s.replaceRange(i, i + 1, "$c")) }
            for ((como, v) in listOf("en líneas" to s.chunked(60).joinToString("\n"), "con espacios fuera" to "\n $s \t", "con algo delante" to "Mi tarjeta: $s", "con algo detrás" to "$s gracias", "en minúsculas" to s.lowercase(), "con relleno" to "$s=")) {
                foto.igual("$nombre $como") { it.tarjetaDeTexto(v) }
            }
        }
        foto.mal("un texto de 4 097 caracteres", grande) { it.tarjetaDeTexto("x".repeat(4_097)) }
        foto.mal("un texto de 4 096 caracteres", "El texto de la tarjeta debe empezar por SGK1:") { it.tarjetaDeTexto("x".repeat(4_096)) }
        for (s in listOf("", "SGK1:", "SGK1: ", "sgk1:AAAA", "SGK1:A", "SGK1:AA", "SGK1:AB", "SGK1::::", "SGK1:ZZZ", "SGK1:ñ", "SGK1:a:")) foto.igual("texto «$s»") { it.tarjetaDeTexto(s) }

        foto.vistos(largo, caracteres, nombreMalo, firmaMala, claveMala, danada, grande, noCompatible, otroTipo, "La tarjeta tiene caracteres que no son válidos")
    }


    // ---------------------------------------------------------------- Mensaje para un contacto

    private fun hpke() = HPKE(HPKE.mode_base, HPKE.kem_X_WING, HPKE.kdf_HKDF_SHA256, HPKE.aead_CHACHA20_POLY1305)

    /** Un mensaje para Ana con ese [interior], bien sellado: HPKE a mano, con la cabecera como datos asociados. */
    private fun mensajeAMano(info: String = "seguridad-msg-v1", cab: ByteArray = cabeceraMensaje, interior: (ByteArray) -> ByteArray): String {
        val h = hpke()
        val ctx = h.setupBaseS(h.deserializePublicKey(destino.kemPublic), info.toByteArray(), ByteArray(64) { it.toByte() })
        val aad = cab + ctx.encapsulation
        return "SGM1:" + b64u(aad + ctx.seal(aad, interior(aad)))
    }

    private val cabeceraMensaje by lazy { deB64u(DeLa212.mensajeCifrar("a", tarjetaDeAna, null, AleatorioFijo(1)).drop(5)).copyOf(5) }

    /** Una clave Ed25519 de 32 bytes que no es un punto de la curva. */
    private val noEsPunto = ByteArray(32).con(0 to 2)

    private fun firmado(m: ByteArray, malo: Boolean = false): (ByteArray) -> ByteArray = { aad ->
        val firma = firmante.sign("seguridad-msg-sig-v1", aad + destino.edPublic + destino.kemPublic + m)
        byteArrayOf(1) + firmante.edPublic + (if (malo) firma.con(0 to firma[0] + 1) else firma) + m
    }

    @Test fun mensaje() {
        val foto = Foto("el mensaje")
        val noEsParaTi = "No es para ti o está dañado"
        val firmaMala = "La firma del mensaje no es válida"
        val marcas = "El mensaje usa una función que esta versión no conoce"
        val danado = "El mensaje está dañado"
        val largo = "El mensaje es demasiado largo: como máximo 64 KiB en UTF-8"
        val noTexto = "El mensaje no es texto válido"

        for ((como, de) in listOf("firmado" to yo, "sin firmar" to null)) {
            for (texto in listOf("", "Hola, ñ, € y 🔐\nadiós", "a".repeat(65_536))) {
                val m = foto.escribe("$como, ${texto.length} caracteres", listOf(64)) { l, azar -> l.mensajeCifrar(texto, tarjetaDeAna, de, azar).toByteArray() }.decodeToString()
                assertEquals(listOf(texto, de?.let { firmante.edPublic.toHexString() }), foto.bien("$como, abrir") { it.mensajeAbrir(m, ana) })
                foto.mal("$como, para otra persona", noEsParaTi) { it.mensajeAbrir(m, otra) }
            }
            foto.mal("$como, 65 537 bytes", largo) { it.mensajeCifrar("a".repeat(65_537), tarjetaDeAna, de, AleatorioFijo(1)) }
            foto.mal("$como, un sustituto suelto y 65 539 bytes", noTexto) { it.mensajeCifrar("a".repeat(65_536) + "\uD800", tarjetaDeAna, de, AleatorioFijo(1)) }
            val crudo = deB64u(DeLa212.mensajeCifrar("Hola", tarjetaDeAna, de, AleatorioFijo(2)).drop(5))
            foto.barrido(crudo, listOf(0..4, 5..1092, 1093..1124, crudo.size - 16 until crudo.size)) { l, v -> l.mensajeAbrir("SGM1:" + b64u(v), ana) }
            for (byte in 0..4) for (v in 0..255) foto.igual("$como, cabecera, byte $byte = $v") { it.mensajeAbrir("SGM1:" + b64u(crudo.con(byte to v)), ana) }
        }

        // Bien sellados y mal formados por dentro, y el orden: marcas, tamaño, firma y texto.
        val a = "Hola".toByteArray()
        val noUtf8 = byteArrayOf(0x61, -1)
        assertEquals(listOf("Hola", firmante.edPublic.toHexString()), foto.bien("a mano, firmado") { it.mensajeAbrir(mensajeAMano(interior = firmado(a)), ana) })
        foto.bien("a mano, sin firmar") { it.mensajeAbrir(mensajeAMano { byteArrayOf(0) + a }, ana) }
        foto.mal("otro info de HPKE", noEsParaTi) { it.mensajeAbrir(mensajeAMano("seguridad-file-v1") { byteArrayOf(0) + a }, ana) }
        foto.mal("sin interior", noEsParaTi) { it.mensajeAbrir(mensajeAMano { ByteArray(0) }, ana) }
        for (m in 2..255) if (m < 8 || m % 32 < 2) foto.mal("marcas $m, y corto", marcas) { it.mensajeAbrir(mensajeAMano { byteArrayOf(m.toByte()) }, ana) }
        foto.mal("marcas y más de 64 KiB", marcas) { it.mensajeAbrir(mensajeAMano { byteArrayOf(2) + ByteArray(65_537) }, ana) }
        for (n in listOf(1, 33, 96)) foto.mal("firmado y corto, $n", danado) { it.mensajeAbrir(mensajeAMano { byteArrayOf(1) + ByteArray(n - 1) }, ana) }
        foto.mal("64 KiB y un byte, y no es texto", largo) { it.mensajeAbrir(mensajeAMano { byteArrayOf(0) + ByteArray(65_537) { -1 } }, ana) }
        foto.igual("64 KiB y un byte, y firma mala") { it.mensajeAbrir(mensajeAMano(interior = firmado(ByteArray(65_537) { 97 }, malo = true)), ana) }
        foto.mal("firma mala", firmaMala) { it.mensajeAbrir(mensajeAMano(interior = firmado(a, malo = true)), ana) }
        foto.mal("firma mala y no es texto", firmaMala) { it.mensajeAbrir(mensajeAMano(interior = firmado(noUtf8, malo = true)), ana) }
        foto.mal("no es texto, firmado", noTexto) { it.mensajeAbrir(mensajeAMano(interior = firmado(noUtf8)), ana) }
        foto.mal("no es texto, sin firmar", noTexto) { it.mensajeAbrir(mensajeAMano { byteArrayOf(0) + noUtf8 }, ana) }
        foto.mal("la firma no cubre al destinatario", firmaMala) { l ->
            l.mensajeAbrir(mensajeAMano { aad -> byteArrayOf(1) + firmante.edPublic + firmante.sign("seguridad-msg-sig-v1", aad + a) + a }, ana)
        }
        foto.mal("firmado con otra etiqueta", firmaMala) { l ->
            l.mensajeAbrir(mensajeAMano { aad -> byteArrayOf(1) + firmante.edPublic + firmante.sign("seguridad-text-sig-v1", aad + destino.edPublic + destino.kemPublic + a) + a }, ana)
        }

        // La clave de quien firma que no es un punto: en un mensaje es una firma mala (en un archivo tiene su propio error).
        foto.mal("la clave de quien firma no es un punto", firmaMala) { it.mensajeAbrir(mensajeAMano { byteArrayOf(1) + noEsPunto + ByteArray(64) + noUtf8 }, ana) }
        foto.mal("la clave de quien firma no es un punto, y corto", danado) { it.mensajeAbrir(mensajeAMano { byteArrayOf(1) + noEsPunto + ByteArray(63) }, ana) }
        foto.mal("la clave de quien firma no es un punto, y largo", noEsParaTi) { it.mensajeAbrir(mensajeAMano { byteArrayOf(1) + noEsPunto + ByteArray(64 + 65_537) }, ana) }
        // Aquí el texto sí tiene que ser UTF-8, sin reemplazos.
        for ((nombre, b, n) in utf8RaroEnUnTexto()) {
            val d = foto.igual("no es UTF-8, $nombre") { it.mensajeAbrir(mensajeAMano { byteArrayOf(0) + b }, ana) }
            assertEquals(nombre, n > 0, d == Desenlace.Mal("CryptoFailure", noTexto))
        }
        // El tope de lo pegado son unidades de UTF-16, no bytes; el del texto, bytes.
        foto.mal("700 000 eñes", "El texto debe empezar por SGM1:") { it.mensajeAbrir("ñ".repeat(700_000), ana) }
        foto.mal("524 288 candados", "El texto debe empezar por SGM1:") { it.mensajeAbrir("🔐".repeat(524_288), ana) }
        foto.mal("524 289 candados", "El mensaje cifrado es demasiado grande") { it.mensajeAbrir("🔐".repeat(524_289), ana) }
        foto.bien("32 768 eñes") { it.mensajeCifrar("ñ".repeat(32_768), tarjetaDeAna, null, AleatorioFijo(1)) }
        foto.mal("32 769 eñes", largo) { it.mensajeCifrar("ñ".repeat(32_769), tarjetaDeAna, null, AleatorioFijo(1)) }

        // Lo que hace un chat: partirlo, meter espacios y ponerle texto delante y detrás. Como mucho, 8 intentos.
        val m = DeLa212.mensajeCifrar("Hola", tarjetaDeAna, yo, AleatorioFijo(2))
        for ((nombre, t) in listOf(
            "con texto delante" to "Mira: $m", "en líneas" to m.chunked(64).joinToString("\r\n"), "con espacios raros" to m.chunked(100).joinToString("\u00A0\u2003"), "y un punto" to "$m.",
            "y «Gracias»" to "$m Gracias", "y una frase con acentos" to "$m Adiós, hasta luego", "dos mensajes" to "$m\n$m", "un prefijo detrás" to "$m SGM1:", "un prefijo delante" to "SGM1:SGM1: $m",
        )) foto.igual(nombre) { it.mensajeAbrir(t, ana) }
        // Tras cada unión que se puede decodificar hay otra: «AAAA» no cambia el resto de cuatro.
        val justo = generateSequence("Hol") { it + "a" }.map { DeLa212.mensajeCifrar(it, tarjetaDeAna, yo, AleatorioFijo(2)) }.first { (it.length - 5) % 4 == 0 }
        foto.bien("7 trozos detrás") { it.mensajeAbrir(justo + " AAAA".repeat(7), ana) }
        foto.mal("8 trozos detrás", noEsParaTi) { it.mensajeAbrir(justo + " AAAA".repeat(8), ana) }
        foto.bien("trozos detrás que no gastan intento") { it.mensajeAbrir(justo + " B".repeat(3), ana) }
        foto.mal("más de 1 MiB, aunque no sea un mensaje", "El mensaje cifrado es demasiado grande") { it.mensajeAbrir("x".repeat(1024 * 1024 + 1), ana) }
        foto.mal("1 MiB justo", "El texto debe empezar por SGM1:") { it.mensajeAbrir("x".repeat(1024 * 1024), ana) }
        foto.bien("1 MiB con el mensaje al final") { it.mensajeAbrir("x".repeat(1024 * 1024 - m.length) + m, ana) }
        for (t in listOf("", "SGM1:", "sgm1:AAAA", "SGM1:AAAA", "SG1:AAAA", "SGK1:" + "A".repeat(2000), "SGM1:" + "A".repeat(2000), "SGM1:*")) foto.igual("texto «${t.take(12)}»") { it.mensajeAbrir(t, ana) }
        val otroDato = b64u(cabecera(tipoDe(tarjetaDeAna)) + ByteArray(1200))
        foto.mal("una tarjeta en vez de un mensaje, y para otro", otroTipo) { it.mensajeAbrir("SGM1:$otroDato", otra) }
        foto.mal("versión y tipo", noCompatible) { it.mensajeAbrir("SGM1:" + b64u(ByteArray(1200)), ana) }

        foto.vistos(noEsParaTi, firmaMala, marcas, danado, largo, noTexto, otroTipo, noCompatible)
    }

    // ---------------------------------------------------------------- Archivo para un contacto

    private fun abrirArchivo(l: Lado, archivo: ByteArray, claro: ByteArray, quien: ByteArray = ana): Any {
        val salida = Salida()
        try {
            return listOf(l.archivoAbrir(ByteArrayInputStream(archivo), salida, quien), resumen(salida.toByteArray()))
        } catch (e: Exception) {
            aMedias(l, claro, salida.toByteArray())
            throw e
        }
    }

    private fun chacha(k: ByteArray, nonce: ByteArray, aad: ByteArray, claro: ByteArray): ByteArray = Cipher.getInstance("ChaCha20-Poly1305").run {
        init(Cipher.ENCRYPT_MODE, SecretKeySpec(k, "ChaCha20"), IvParameterSpec(nonce)); updateAAD(aad); doFinal(claro)
    }

    /** Un archivo para Ana sellado a mano, con ese registro 0, esos registros de datos y ese final (null: la firma buena). */
    private fun archivoAMano(registro0: ByteArray, datos: List<ByteArray>, final: ByteArray?, contexto: String = "seguridad-file-msg-sig-v1", largo: Int? = null): ByteArray {
        val h = hpke()
        val ctx = h.setupBaseS(h.deserializePublicKey(destino.kemPublic), "seguridad-file-v1".toByteArray(), ByteArray(64) { it.toByte() })
        val prefijo = ByteArray(7) { (it + 1).toByte() }
        val cab = cabeceraArchivo + ctx.encapsulation + prefijo
        val k = ctx.export("seguridad-file-key-v1".toByteArray(), 32)
        val s0 = chacha(k, prefijo + be32(0) + 0, cab, registro0)
        val cierre = final ?: firmante.fileSigner(contexto).run {
            for (b in listOf(cab, destino.edPublic, destino.kemPublic, registro0) + datos) update(b, 0, b.size)
            generateSignature()
        }
        var todo = cab + ByteBuffer.allocate(2).putShort((largo ?: s0.size).toShort()).array() + s0
        for ((i, d) in datos.withIndex()) todo += chacha(k, prefijo + be32(i + 1) + 0, cab, d)
        return todo + chacha(k, prefijo + be32(datos.size + 1) + 1, cab, cierre)
    }

    private val cabeceraArchivo by lazy { DeLa212.archivoCifrar(ByteArrayInputStream(ByteArray(0)), "a", tarjetaDeAna, null, AleatorioFijo(1)).copyOf(5) }

    @Test fun archivoParaContacto() {
        val foto = Foto("el archivo para un contacto")
        val noEsParaTi = "No es para ti o está dañado"
        val danado = "El archivo está dañado o incompleto"
        val marcas = "El archivo usa una función que esta versión no conoce"
        val firmaMala = "La firma del archivo no es válida"
        val registro = 65_536

        for ((como, de) in listOf("firmado" to yo, "sin firmar" to null)) {
            for (n in listOf(0, 1, registro - 1, registro, registro + 1, 2 * registro)) {
                val claro = datos(n)
                val f = foto.escribe("$como, $n bytes", listOf(64, 7)) { l, azar -> l.archivoCifrar(APoquitos(claro, 40_000), "informe ñ.txt", tarjetaDeAna, de, azar) }
                assertEquals(listOf(listOf("informe ñ.txt", de?.let { firmante.edPublic.toHexString() }), resumen(claro)), foto.bien("$como, $n bytes, abrir") { abrirArchivo(it, f, claro) })
                foto.mal("$como, $n bytes, para otra persona", noEsParaTi) { abrirArchivo(it, f, claro, otra) }
            }
            for (nombre in listOf("", "../x", "x".repeat(400), "a\u202Eb")) foto.escribe("nombre «${nombre.take(9)}»", listOf(64, 7)) { l, azar -> l.archivoCifrar(ByteArrayInputStream(datos(2)), nombre, tarjetaDeAna, de, azar) }
            val claro = datos(90)
            val f = DeLa212.archivoCifrar(ByteArrayInputStream(claro), "a.txt", tarjetaDeAna, de, AleatorioFijo(3))
            foto.barrido(f, listOf(0..4, 5..1092, 1093..1124, 1125..1131, 1132..1133, f.size - 16 until f.size)) { l, v -> abrirArchivo(l, v, claro) }
            for (byte in 0..4) for (v in 0..255) foto.igual("$como, cabecera, byte $byte = $v") { abrirArchivo(it, f.con(byte to v), claro) }

            // Los registros de uno de tres: cortados en sus bordes, repetidos, cambiados y quitados.
            val claro3 = datos(2 * registro + 100)
            val g = DeLa212.archivoCifrar(ByteArrayInputStream(claro3), "a.txt", tarjetaDeAna, de, AleatorioFijo(4))
            val cab = 1132 + 2 + (1 + (if (de == null) 0 else 32) + 5 + 16)
            val sellado = registro + 16
            fun reg(i: Int) = g.copyOfRange(cab + i * sellado, minOf(g.size, cab + (i + 1) * sellado))
            for (i in 0..2) for (d in listOf(-1, 0, 1, 16, 17, 80, 81)) foto.mal("$como, cortado en ${cab + i * sellado + d}", danado) { abrirArchivo(it, g.copyOf(cab + i * sellado + d), claro3) }
            for ((nombre, v) in listOf("cambiados" to g.copyOf(cab) + reg(1) + reg(0) + reg(2), "repetido" to g.copyOf(cab) + reg(0) + reg(0) + reg(1) + reg(2), "quitado" to g.copyOf(cab) + reg(0) + reg(2), "con un byte de más" to g + 0)) {
                foto.mal("$como, $nombre", danado) { abrirArchivo(it, v, claro3) }
            }
        }

        // A mano: el registro 0 y el final.
        val ed = firmante.edPublic
        val sinFirma = byteArrayOf(0) + "a.txt".toByteArray()
        val conFirma = byteArrayOf(1) + ed + "a.txt".toByteArray()
        val d = listOf(datos(50))
        fun abre(l: Lado, a: ByteArray) = abrirArchivo(l, a, d[0])
        foto.bien("a mano, sin firmar") { abre(it, archivoAMano(sinFirma, d, ByteArray(0))) }
        foto.bien("a mano, firmado") { abre(it, archivoAMano(conFirma, d, null)) }
        foto.bien("a mano, vacío y firmado") { abre(it, archivoAMano(conFirma, emptyList(), null)) }
        foto.mal("firmado con el contexto de un .sgsig", firmaMala) { abre(it, archivoAMano(conFirma, d, null, "seguridad-file-sig-v1")) }
        foto.mal("una firma de 64 ceros", firmaMala) { abre(it, archivoAMano(conFirma, d, ByteArray(64))) }
        for (n in listOf(0, 63, 65)) foto.mal("firmado, con un final de $n bytes", danado) { abre(it, archivoAMano(conFirma, d, ByteArray(n))) }
        for (n in listOf(1, 64)) foto.mal("sin firmar, con un final de $n bytes", danado) { abre(it, archivoAMano(sinFirma, d, ByteArray(n))) }
        foto.mal("un registro de datos vacío", danado) { abre(it, archivoAMano(sinFirma, listOf(ByteArray(0)), ByteArray(0))) }
        foto.mal("un registro corto antes del último", danado) { abre(it, archivoAMano(sinFirma, d + d, ByteArray(0))) }
        for (m in listOf(2, 3, 0x80, 0xFF)) foto.mal("marcas $m y nombre que no es UTF-8", marcas) { abre(it, archivoAMano(byteArrayOf(m.toByte(), -1), d, ByteArray(0))) }
        for (n in listOf(0, 31)) foto.mal("firmado, con $n bytes de clave", danado) { abre(it, archivoAMano(byteArrayOf(1) + ByteArray(n), d, ByteArray(64))) }
        foto.mal("nombre que no es UTF-8 y firma mala", danado) { abre(it, archivoAMano(byteArrayOf(1) + ed + -1, d, ByteArray(64))) }
        for ((nombre, b, n) in utf8RaroEnUnTexto()) {
            val e = foto.igual("nombre que no es UTF-8, $nombre") { abre(it, archivoAMano(byteArrayOf(0) + b, d, ByteArray(0))) }
            assertEquals(nombre, n > 0, e == Desenlace.Mal("CryptoFailure", danado))
        }
        // La clave del remitente que no es un punto: su propio error, tras el nombre y antes de escribir nada.
        foto.mal("la clave del remitente no es un punto", "La clave pública no es válida") { l ->
            val salida = Salida()
            try {
                l.archivoAbrir(ByteArrayInputStream(archivoAMano(byteArrayOf(1) + noEsPunto + "a.txt".toByteArray(), listOf(datos(registro), datos(50)), ByteArray(64))), salida, ana)
            } finally {
                assertEquals("lo escrito", 0, salida.size())
            }
        }
        foto.mal("la clave del remitente no es un punto y el nombre no es UTF-8", danado) { abre(it, archivoAMano(byteArrayOf(1) + noEsPunto + -1, d, ByteArray(64))) }
        foto.bien("nombre hostil") { abre(it, archivoAMano(byteArrayOf(0) + "../\u202Ex\u0000".toByteArray(), d, ByteArray(0))) }
        for (n in listOf(0, 1023, 1024)) foto.bien("nombre de $n bytes, firmado") { abre(it, archivoAMano(byteArrayOf(1) + ed + ByteArray(n) { 97 }, d, null)) }
        foto.mal("nombre de 1 025 bytes, firmado", danado) { abre(it, archivoAMano(byteArrayOf(1) + ed + ByteArray(1_025) { 97 }, d, null)) }
        foto.bien("nombre de 1 056 bytes, sin firmar") { abre(it, archivoAMano(byteArrayOf(0) + ByteArray(1_056) { 97 }, d, ByteArray(0))) }
        foto.mal("nombre de 1 057 bytes, sin firmar", danado) { abre(it, archivoAMano(byteArrayOf(0) + ByteArray(1_057) { 97 }, d, ByteArray(0))) }
        for (n in listOf(0, 16, 1_074, 0xFFFF)) foto.mal("dice que el registro 0 mide $n", danado) { abre(it, archivoAMano(sinFirma, d, ByteArray(0), largo = n)) }

        // El orden.
        val f = archivoAMano(conFirma, d, null)
        foto.mal("vacío", noCompatible) { abre(it, ByteArray(0)) }
        foto.mal("versión, tipo y corto", noCompatible) { abre(it, f.con(2 to 1, 3 to 1).copyOf(6)) }
        foto.mal("otro tipo y corto", otroTipo) { abre(it, tarjetaDeAna.copyOf(6)) }
        foto.mal("corto", danado) { abre(it, f.copyOf(1131)) }
        foto.mal("sin registro 0, para otra persona", danado) { abrirArchivo(it, f.copyOf(1132), d[0], otra) }
        foto.mal("tamaño del registro 0, para otra persona", danado) { abrirArchivo(it, f.con(1132 to 0xFF), d[0], otra) }
        foto.mal("registro 0 cortado, para otra persona", danado) { abrirArchivo(it, f.copyOf(1140), d[0], otra) }
        foto.mal("registro 0 tocado y sin final", noEsParaTi) { abre(it, f.con(1140 to f[1140] + 1).copyOf(1300)) }

        foto.vistos(noEsParaTi, danado, marcas, firmaMala, noCompatible, otroTipo, "La clave pública no es válida")
    }

    // ---------------------------------------------------------------- Firmas

    @Test fun firmaDeTexto() {
        val foto = Foto("la firma de texto")
        val danada = "La firma está dañada o incompleta"
        val detras = "Hay texto después de la firma: no se puede comprobar qué está firmado"
        val sinFirma = "El texto no lleva una firma (SGS1:)"
        val mala = "La firma no es válida: el texto ha cambiado o no es de quien dice"
        val noTexto = "El texto no es válido"
        val texto = "Pago de 10? a Ana\nñ € 🔐"

        for (t in listOf("", " ", texto, " \r\n$texto\r\n ", "a\rb\r\nc", "e\u0301", "\u00A0x\u00A0", "\u0000x\u001F", "SGS1:AAAA", "\u2028x\u0085", "a".repeat(100_000))) {
            val b = foto.escribe("«${t.take(12)}»", emptyList()) { l, _ -> l.textoFirmar(t, yo).toByteArray() }.decodeToString()
            foto.bien("verificar «${t.take(12)}»") { it.textoVerificar(b) }
        }
        foto.mal("firmar un sustituto suelto", noTexto) { it.textoFirmar("a\uD800", yo) }
        val bloque = DeLa212.textoFirmar(texto, yo)
        val firma = bloque.substringAfterLast("SGS1:")
        val tope = 1024 * 1024
        for (n in tope - 200..tope - 100) foto.igual("firmar $n caracteres") { l -> resumen(l.textoFirmar("a".repeat(n), yo).toByteArray()) }

        val crudo = deB64u(firma)
        foto.barrido(crudo, listOf(0..4, 5..36, 37..68, 69..100)) { l, v -> l.textoVerificar("$texto\nSGS1:" + b64u(v)) }
        for (byte in 0..4) for (v in 0..255) foto.igual("cabecera, byte $byte = $v") { it.textoVerificar("$texto\nSGS1:" + b64u(crudo.con(byte to v))) }
        for (i in texto.indices) foto.igual("sin el carácter $i") { it.textoVerificar(bloque.removeRange(i, i + 1)) }
        for ((nombre, b) in listOf(
            "con otros saltos" to bloque.replace("\n", "\r\n"), "con espacios fuera" to "  \n$bloque \n\t", "sin salto antes de la firma" to texto + "SGS1:$firma", "la firma en líneas" to "$texto\nSGS1:" + firma.chunked(30).joinToString("\n "),
            "descompuesto" to java.text.Normalizer.normalize(texto, java.text.Normalizer.Form.NFD) + "\nSGS1:$firma", "con otro SGS1: delante" to "SGS1:$firma\n$bloque", "un espacio dentro del texto" to bloque.replace("10?", "10 ?"),
            "un espacio raro detrás" to "$bloque\u00A0\u2028", "un byte nulo detrás" to "$bloque\u0000",
        )) foto.igual(nombre) { it.textoVerificar(b) }

        // Con la firma hecha para otra cosa: la etiqueta la separa.
        fun aMano(etiqueta: String, t: String) = "$t\nSGS1:" + b64u(crudo.copyOf(5) + firmante.edPublic + firmante.sign(etiqueta, t.toByteArray()))
        foto.bien("a mano") { it.textoVerificar(aMano("seguridad-text-sig-v1", texto)) }
        foto.mal("con la etiqueta de un mensaje", mala) { it.textoVerificar(aMano("seguridad-msg-sig-v1", texto)) }

        // El tope de lo pegado son unidades de UTF-16; el de lo que se firma, bytes, y antes se mira si es texto.
        foto.mal("700 000 eñes y sin firma", sinFirma) { it.textoVerificar("ñ".repeat(700_000)) }
        foto.mal("524 289 candados y sin firma", "El texto es demasiado grande") { it.textoVerificar("🔐".repeat(524_289)) }
        for (n in tope / 2 - 100..tope / 2 - 50) foto.igual("firmar $n eñes") { l -> resumen(l.textoFirmar("ñ".repeat(n), yo).toByteArray()) }
        foto.mal("firmar un sustituto suelto y más de 1 MiB", noTexto) { it.textoFirmar("a".repeat(2 * tope) + "\uD800", yo) }
        foto.mal("firmar un sustituto suelto delante y más de 1 MiB", noTexto) { it.textoFirmar("\uD800" + "a".repeat(2 * tope), yo) }
        foto.mal("la clave de quien firma no es un punto", mala) { it.textoVerificar("$texto\nSGS1:" + b64u(crudo.con(5, noEsPunto))) }

        // El orden.
        foto.mal("más de 1 MiB y sin firma", "El texto es demasiado grande") { it.textoVerificar("x".repeat(tope + 1)) }
        foto.mal("1 MiB y sin firma", sinFirma) { it.textoVerificar("x".repeat(tope)) }
        foto.mal("firma con un carácter malo y texto detrás", danada) { it.textoVerificar("$texto\nSGS1:" + firma.replaceRange(4, 5, "*") + " PD") }
        foto.mal("firma corta", danada) { it.textoVerificar(bloque.dropLast(1)) }
        foto.mal("texto detrás y otra cabecera", detras) { it.textoVerificar("$texto\nSGS1:" + b64u(crudo.con(0 to 0)) + " PD") }
        foto.mal("un punto detrás", detras) { it.textoVerificar("$bloque.") }
        foto.mal("bits de sobra y otra cabecera", "El texto no es Base64url válido") { it.textoVerificar("$texto\nSGS1:" + b64u(crudo.con(0 to 0)).dropLast(1) + "_") }
        foto.mal("otra versión y no es texto", noCompatible) { it.textoVerificar("a\uD800\nSGS1:" + b64u(crudo.con(2 to 1))) }
        foto.mal("otro tipo y no es texto", otroTipo) { it.textoVerificar("a\uD800\nSGS1:" + b64u(crudo.con(3 to tipoDe(tarjetaDeAna)))) }
        foto.mal("no es texto y firma mala", noTexto) { it.textoVerificar("a\uD800\nSGS1:" + b64u(crudo.con(80 to 0))) }
        foto.vistos(danada, detras, sinFirma, mala, noTexto, noCompatible, otroTipo)
    }

    @Test fun firmaDeArchivo() {
        val foto = Foto("la firma de archivo")
        val danada = "La firma está dañada o incompleta"
        val mala = "La firma no es válida: el archivo ha cambiado o no es de quien dice"
        for (n in listOf(0, 1, 65_535, 65_536, 65_537, 200_000)) {
            val d = datos(n)
            val f = foto.escribe("$n bytes", emptyList()) { l, _ -> l.archivoFirmar(APoquitos(d, 50_000), yo) }
            assertEquals(101, f.size)
            assertEquals(firmante.edPublic.toHexString(), foto.bien("$n bytes, verificar") { it.archivoVerificar(APoquitos(d, 777), f) })
            for ((nombre, v) in listOf("un byte más" to d + 0, "un byte menos" to d.copyOf(maxOf(0, n - 1)), "otro byte" to if (n == 0) d else d.con(n - 1 to d[n - 1] + 1))) {
                if (!v.contentEquals(d)) foto.mal("$n bytes, $nombre", mala) { it.archivoVerificar(ByteArrayInputStream(v), f) }
            }
        }
        val d = datos(70)
        val f = DeLa212.archivoFirmar(ByteArrayInputStream(d), yo)
        foto.barrido(f, listOf(0..4, 5..36, 37..68, 69..100)) { l, v -> l.archivoVerificar(ByteArrayInputStream(d), v) }
        for (byte in 0..4) for (v in 0..255) foto.igual("cabecera, byte $byte = $v") { it.archivoVerificar(ByteArrayInputStream(d), f.con(byte to v)) }

        // El contexto de Ed25519ph separa esta firma de la de dentro de un archivo para un contacto.
        fun aMano(contexto: String) = f.copyOf(37) + firmante.fileSigner(contexto).run { update(d, 0, d.size); generateSignature() }
        foto.bien("a mano") { it.archivoVerificar(ByteArrayInputStream(d), aMano("seguridad-file-sig-v1")) }
        foto.mal("con el otro contexto", mala) { it.archivoVerificar(ByteArrayInputStream(d), aMano("seguridad-file-msg-sig-v1")) }
        foto.mal("una firma de texto", otroTipo) { it.archivoVerificar(ByteArrayInputStream(d), deB64u(DeLa212.textoFirmar("a", yo).substringAfter("SGS1:"))) }

        // El orden, y que lo que ya se sabe malo no lee el archivo.
        val noSeLee = object : InputStream() { override fun read(): Int = throw AssertionError("se ha leído el archivo") }
        foto.mal("versión y corta", noCompatible) { it.archivoVerificar(noSeLee, f.con(2 to 1).copyOf(50)) }
        foto.mal("otro tipo y corta", otroTipo) { it.archivoVerificar(noSeLee, tarjetaDeAna.copyOf(50)) }
        for (n in listOf(5, 100)) foto.mal("corta, $n", danada) { it.archivoVerificar(noSeLee, f.copyOf(n)) }
        foto.mal("larga", danada) { it.archivoVerificar(noSeLee, f + 0) }
        foto.vistos(danada, mala, noCompatible, otroTipo)
    }

    companion object {
        @BeforeClass @JvmStatic fun cargar() {
            Nucleo.cargar()
        }
    }
}
