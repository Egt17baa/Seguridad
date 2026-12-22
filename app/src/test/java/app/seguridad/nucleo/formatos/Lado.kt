// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo.formatos

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom

/** Un secreto, sin decir de qué lado es. */
sealed interface Secreto {
    data class Contrasena(val texto: String) : Secreto
    class Clave(val bytes: ByteArray) : Secreto
}

/** Un coste de Argon2id, sin decir de qué lado es. */
data class Coste(val memoriaKiB: Int = 1024, val pasadas: Int = 1, val carriles: Int = 1)

/** Una bóveda abierta: el texto de su archivo y la clave de sus datos. */
class Abierta(val texto: String, val dek: ByteArray)

/** Lo que mide y dice un `ByteArray`, para comparar sin guardarlo entero. */
fun resumen(b: ByteArray): String = "${b.size}:" + MessageDigest.getInstance("SHA-256").digest(b).toHexString()

/** Lo que un lado ha escrito en una salida que quien llama borra si falla. */
class Salida : ByteArrayOutputStream()

/**
 * Los formatos de Clavero, vistos igual desde los dos lados: [Hoy] (el código de `app/src/main`) y [DeLa212] (el oráculo,
 * el código de la v2.1.2). Los dos cuerpos son el mismo texto y solo cambian los `import`. Todo entra y sale en tipos
 * que no son de ninguno (`String`, `ByteArray`, listas), para que la comparación sea de valores.
 */
interface Lado {
    // SG1 y .sgenc
    fun sg1Cifrar(claro: String, secreto: Secreto, alg: Int, coste: Coste, azar: SecureRandom): String
    fun sg1Abrir(token: String, secreto: Secreto, montonKiB: Long = MONTON): String
    fun sg1Mirar(token: String): String?
    fun sgencCifrar(datos: InputStream, nombre: String, secreto: Secreto, alg: Int, coste: Coste, azar: SecureRandom): ByteArray
    fun sgencAbrir(archivo: InputStream, salida: Salida, secreto: Secreto): String

    // La bóveda y sus copias
    fun bovedaCrear(maestra: String, ahora: Long, coste: Coste, azar: SecureRandom, nombre: String): Abierta
    fun bovedaClave(texto: String, maestra: String, montonKiB: Long = MONTON): ByteArray
    fun bovedaLeer(texto: String, dek: ByteArray, copia: Boolean = false): String
    fun bovedaGuardar(texto: String, dek: ByteArray, datos: String, azar: SecureRandom): String
    fun bovedaTrasLaMaestra(texto: String, dek: ByteArray, maestra: String, ahora: Long, coste: Coste, azar: SecureRandom): String
    fun bovedaCambiarMaestra(texto: String, dek: ByteArray, nueva: String, ahora: Long, coste: Coste, azar: SecureRandom): Abierta
    fun bovedaVersionQueAutentica(texto: String, dek: ByteArray): Int?
    fun bovedaHuella(texto: String, ahora: Long, marca: Long): String?
    fun copiaEscribir(boveda: String, adjuntos: Map<String, File>, sumas: Map<String, String> = emptyMap()): ByteArray
    fun copiaLeer(copia: InputStream, carpeta: File): List<Any>
    fun copiaDatos(texto: String, maestra: String, azar: SecureRandom): String
    fun copiaPorSuPrincipio(principio: ByteArray): List<Boolean>
    fun adjuntoCrear(carpeta: File, contenido: ByteArray, nombre: String, azar: SecureRandom): String
    fun adjuntoAbrir(carpeta: File, referencia: String): ByteArray

    // Clave pública. Una identidad se da por su semilla y una tarjeta por sus bytes
    fun publicas(semilla: ByteArray): List<String>
    fun tarjetaEscribir(semilla: ByteArray, nombre: String): ByteArray
    fun tarjetaLeer(bytes: ByteArray): List<String>
    fun tarjetaDeTexto(texto: String): List<String>
    fun nombrePermitido(cp: Int): Boolean
    fun tarjetaTextos(bytes: ByteArray): List<String>
    fun mensajeCifrar(texto: String, para: ByteArray, de: ByteArray?, azar: SecureRandom): String
    fun mensajeAbrir(token: String, yo: ByteArray): List<String?>
    fun archivoCifrar(datos: InputStream, nombre: String, para: ByteArray, de: ByteArray?, azar: SecureRandom): ByteArray
    fun archivoAbrir(archivo: InputStream, salida: Salida, yo: ByteArray): List<String?>
    fun textoFirmar(texto: String, yo: ByteArray): String
    fun textoVerificar(bloque: String): List<String>
    fun archivoFirmar(datos: InputStream, yo: ByteArray): ByteArray
    fun archivoVerificar(datos: InputStream, firma: ByteArray): String

    /** De los datos de una bóveda ([bovedaLeer]): las claves de la identidad y la tarjeta de cada contacto, o su fallo. */
    fun identidadYContactos(datos: String): List<Any?>

    companion object {
        /** Un montón de sobra (KiB): el de las JVM de los tests cambia de una a otra. */
        const val MONTON = 1024L * 1024
        val LOS_DOS: List<Lado> get() = listOf(DeLa212, Hoy)
    }
}
