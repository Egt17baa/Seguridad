// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebaabort

import app.seguridad.nucleo.Bloque
import app.seguridad.nucleo.Codigo
import app.seguridad.nucleo.NucleoBoveda
import app.seguridad.nucleo.NucleoException
import app.seguridad.nucleo.NucleoFormatos
import app.seguridad.nucleo.NucleoNativo
import app.seguridad.nucleo.NucleoPk
import app.seguridad.nucleo.NucleoSesion
import java.security.MessageDigest
import java.util.Base64

// 3.0, part 3, task 3.5: every entry of the bridge on ART, where its signatures, its arrays and its strings are the real ones; the
// JVM tests only show that they are right on a PC. PuenteSolo runs it with CheckJNI, which closes the process on a wrong use of JNI,
// and without it. CryptoInventarioTest.puenteSoloLlamaACadaEntrada asks for a call of each entry here and for each function in
// ENTRADAS. EntradasDelPuenteTest runs this same list on the JVM and checks that the files, the ciphers, the digests, the fingerprint and
// the vault below are the ones the tests already have. The vectors of the RFC are only copied from it, in [derivaciones]. Nothing here is
// anybody's data.

/** What is checked, by the name that goes in the line of PuenteSolo: only letters and spaces, as fa0-10.sh takes no others. */
internal val ENTRADAS: List<Pair<String, () -> Boolean>> = listOf(
    "versión y autoprueba" to ::versionYAutoprueba,
    "resúmenes" to ::resumenes,
    "cifrados" to ::cifrados,
    "derivaciones" to ::derivaciones,
    "textos cifrados" to ::textosCifrados,
    "archivos cifrados" to ::archivosCifrados,
    "bóveda" to ::boveda,
    "bóveda abierta" to ::bovedaAbierta,
    "bóveda importada" to ::bovedaImportada,
    "identidad y tarjeta" to ::identidadYTarjeta,
    "textos firmados" to ::textosFirmados,
    "archivos firmados" to ::archivosFirmados,
    "mensajes" to ::mensajes,
    "archivos para un contacto" to ::archivosParaUnContacto,
)

/** Every one of [entradas], also after one fails. A wrong use of JNI closes the process with CheckJNI, and then there is no line. */
internal fun comprobarEntradas(entradas: List<Pair<String, () -> Boolean>> = ENTRADAS): String {
    val mal = entradas.filterNot { (_, comprueba) ->
        try {
            comprueba()
        } catch (_: Exception) {
            false
        } catch (_: LinkageError) {
            false
        }
    }
    return if (mal.isEmpty()) PUENTE_BIEN else PUENTE_MAL + mal.joinToString { it.first } + "."
}

private const val MONTON_KIB = 256L * 1024
private val NADA = ByteArray(0)

/** [n] bytes in a row from [desde]. */
private fun seguidos(desde: Int, n: Int) = ByteArray(n) { (desde + it).toByte() }
private fun deBase64(s: String): ByteArray = Base64.getDecoder().decode(s)

/** With Android's own digest, not the core's. */
private fun sha256(b: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(b).toHexString()

/** Whether [llama] with a handle that is no longer worth anything says so: `…Soltar` has let go of it. */
private fun yaNoVale(llama: () -> Unit): Boolean = try {
    llama()
    false
} catch (e: NucleoException) {
    e.codigo == Codigo.ARGUMENTO_INVALIDO
}

private fun versionYAutoprueba(): Boolean {
    NucleoNativo.autoprueba()
    return Regex("""\d+\.\d+\.\d+""").matches(NucleoNativo.version())
}

/** The digests of «abc», by the number of each. */
internal val DE_ABC = listOf(
    "a9993e364706816aba3e25717850c26c9cd0d89d",
    "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
    "ddaf35a193617abacc417349ae20413112e6fa4e89a97ea20a9eeee64b55d39a2192992a274fc1a836ba3c23a3feebbd454d4423643ce80e2a9ac94fa54ca49f",
    "3a985da74fe225b2045c172d6bd390bd855f086e3e9d525b46bfe24511431532",
    "ba80a53f981c4d0d6a2797b69f12f6e94c212f14685ac4b74b12bb6fdbffa2d17d87c5392aab792dc252d5de4533cc9518d38aa8dbf1925ab92386edd4009923",
    "6437b3ac38465133ffb63b75273a8db548c558465d79db03fd359c6cd5bd9d85",
)

private fun resumenes(): Boolean =
    DE_ABC.withIndex().all { (i, da) -> NucleoNativo.resumen(i + 1, "abc".toByteArray()).toHexString() == da } &&
        NucleoNativo.sha1HexContrasena("password".toCharArray()).decodeToString() == "5BAA61E4C9B93F3F0682250B6CF8331B7EE68FD8"

internal val CLAVE = seguidos(0x80, 32)
internal val NONCE = seguidos(0x40, 12)
internal val ASOCIADOS = "datos asociados".toByteArray()
internal val CLARO = "Un texto inventado, de más de dos bloques: ñ, € y otra cosa.".toByteArray()

/** The SHA-256 of [CLARO] sealed with each of the six ciphers, one after another. */
internal const val LOS_SEIS_SELLADOS = "0edf2d6e591eddf7054f70ca46043baa4b55e26a4b1e7f71c5541e727b3af9a7"

private fun cifrados(): Boolean {
    val sellados = (1..6).map { NucleoNativo.aead(it, true, CLAVE, NONCE, ASOCIADOS, CLARO) }
    return sha256(sellados.reduce(ByteArray::plus)) == LOS_SEIS_SELLADOS &&
        sellados.withIndex().all { (i, s) -> NucleoNativo.aead(i + 1, false, CLAVE, NONCE, ASOCIADOS, s).contentEquals(CLARO) }
}

/** The vectors of RFC 9106 (§5.3) and RFC 7914 (§11 and §12); PBKDF2 with SHA-512, the inputs of RFC 6070, by Python's `hashlib`. */
private fun derivaciones(): Boolean {
    val crudo = NucleoNativo.argon2idCrudo(ByteArray(32) { 1 }, ByteArray(16) { 2 }, ByteArray(8) { 3 }, ByteArray(12) { 4 }, 32, 3, 4, 32)
    // The password goes in as characters: the same as its UTF-8, by the entry that the RFC has just checked.
    val frase = "contraseña de prueba"
    val sal = seguidos(0x10, 16)
    val conLetras = NucleoNativo.argon2id(frase.toCharArray(), 1, sal, 1024, 1, 1, MONTON_KIB, 32)
    return crudo.toHexString() == "0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659" &&
        conLetras.contentEquals(NucleoNativo.argon2idCrudo(frase.toByteArray(), sal, NADA, NADA, 1024, 1, 1, 32)) &&
        NucleoNativo.scrypt(NADA, NADA, 16, 1, 1, 64).toHexString() == "77d6576238657b203b19ca42c18a0497f16b4844e3074ae8dfdffa3fede21442" +
        "fcd0069ded0948f8326a753a0fc81f17e8d3e0fb2e0d3628cf35e20c38d18906" &&
        NucleoNativo.pbkdf2(2, "passwd".toByteArray(), "salt".toByteArray(), 1, 64).toHexString() == "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc" +
        "49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783" &&
        NucleoNativo.pbkdf2(3, "password".toByteArray(), "salt".toByteArray(), 1, 32).toHexString() == "867f70cf1ade02cff3752599a3a53dc4af34c7a669815ae5d513554e1c8cf252"
}

private const val FRASE = "contraseña de prueba"

/** An `SG1:` of version 1.3.0, with its text. Its salt is 10 to 1f, and its nonce 20 to 2b. */
internal const val TEXTO_130 = "SG1:U0cBAQEBAAAEAAEBEBESExQVFhcYGRobHB0eHyAhIiMkJSYnKCkqK_qmjh65h-WTEM00aWiqe-9m-PXydQpOv71GhobYWRiWzyze8aXraqbT73icGvfiR8zB6oYTLQ" +
    "1ZCC3NALJN8mKNbGTmQw"
private const val CLARO_130 = "Texto de Clavero 1.3.0: ñ, € y 🔐\nsegunda línea"

/** The same text with a key file, 00 to 1f, and the Cascade. Its salt is 40 to 4f, and its nonce 50 to 5b. */
internal const val TEXTO_CLAVE_130 = "SG1:U0cBAQYDAAAAAAAAQEFCQ0RFRkdISUpLTE1OT1BRUlNUVVZXWFlaW7YCI4Uxr6Ou0DjNjx-OsbGAPmvaT_Wy9nUtV2U8DpwkFYq71WyqQJ" +
    "q9JLvviXDTs34ZEeRRIVNpqNgn3OINJjXF_UQTAHfw0J96BaHs-kofHmCVBG2pDj_R-M570JgbZ2q1Aseu"

private fun textosCifrados(): Boolean {
    val sellado = NucleoFormatos.textoCifrar(
        CLARO_130.toByteArray(), 0, FRASE.toCharArray(), null, 1, 1024, 1, 1, MONTON_KIB, seguidos(0x10, 16), seguidos(0x20, 12),
    )
    val conArchivoDeClave = NucleoFormatos.textoCifrar(
        CLARO_130.toByteArray(), 1, null, seguidos(0, 32), 6, 0, 0, 0, MONTON_KIB, seguidos(0x40, 16), seguidos(0x50, 12),
    )
    return sellado.decodeToString() == TEXTO_130 &&
        NucleoFormatos.textoAbrir(TEXTO_130.toCharArray(), 0, FRASE.toCharArray(), null, MONTON_KIB).decodeToString() == CLARO_130 &&
        conArchivoDeClave.decodeToString() == TEXTO_CLAVE_130 &&
        NucleoFormatos.textoAbrir(TEXTO_CLAVE_130.toCharArray(), 1, null, seguidos(0, 32), MONTON_KIB).decodeToString() == CLARO_130
}

/** A `.sgenc` of version 1.3.0: 35 bytes of header, 2 with the size of the sealed name, the name and one record. */
internal const val ARCHIVO_130 = "U0cBAgIBAAAEAAEBcHFyc3R1dnd4eXp7fH1+f4CBgoOEhYYAHJHId3PcDvB9jauZDbUnbiOTO9FtM/R8uSphjHCjuospYjRDLbOIQkpppsxQCWxlPpCcMg14nc0RC6mLck" +
    "8N2Fjxht8inWoTYtStWdfF042E+JHF66Gf109uBzd5yZ2ko7Jc/AvbswrMm+yj1Rwloa0or0Qn/fpLazSDNpoDAidRAebOGURcjy6jS9F4gCo+5w=="

/** The same file with a key file, 00 to 1f, and Twofish. */
internal const val ARCHIVO_CLAVE_130 = "U0cBAgMDAAAAAAAAoKGio6SlpqeoqaqrrK2ur7CxsrO0tbYAHHb1p2IH4WMZnl26447WDWUUNR4T8/86rdZcD3jDE+xiAj+chlybxB8VbD5y" +
    "O2XSJkoxo2/XU/FkfxYP/echfIFfYSAXMfZNK8ZMeMZQ9v1Y9J6waVBmfy8aOswsCI3ZqaOLRBPh5pH700/TyHOECUV7yzciOM1Zm2U1KzXDFIygvJHUKtAfO4IIJHHCLUazDg=="

private fun archivosCifrados(): Boolean =
    abreYCifra(ARCHIVO_130, 0, FRASE.toCharArray(), null) && abreYCifra(ARCHIVO_CLAVE_130, 1, null, seguidos(0, 32))

/** Opens the `.sgenc` [guardado] and encrypts it again, which with its own header gives the same bytes. */
private fun abreYCifra(guardado: String, tipo: Int, contrasena: CharArray?, clave: ByteArray?): Boolean {
    val archivo = deBase64(guardado)
    val cabecera = archivo.copyOf(35)
    val hastaElNombre = 37 + archivo[36]
    val nombre = archivo.copyOfRange(37, hastaElNombre)
    val registro = archivo.copyOfRange(hastaElNombre, archivo.size)
    val claro = ByteArray(100) { (it * 7 % 251).toByte() }

    val abre = NucleoFormatos.flujoNuevoAbrir(cabecera, tipo, contrasena, clave, MONTON_KIB)
    val abierto = try {
        val salida = ByteArray(registro.size)
        NucleoFormatos.flujoNombre(abre, nombre).decodeToString() == "datos ñ.txt" &&
            NucleoFormatos.flujoLote(abre, registro, registro.size, true, salida) == claro.size && salida.copyOf(claro.size).contentEquals(claro)
    } finally {
        NucleoFormatos.flujoSoltar(abre)
    }
    // Let go of before its name, so that only that can make the call after it fail.
    val soltado = NucleoFormatos.flujoNuevoCifrar(cabecera, tipo, contrasena, clave, MONTON_KIB)
    NucleoFormatos.flujoSoltar(soltado)
    val cifra = NucleoFormatos.flujoNuevoCifrar(cabecera, tipo, contrasena, clave, MONTON_KIB)
    return try {
        val salida = ByteArray(registro.size)
        abierto && yaNoVale { NucleoFormatos.flujoNombre(soltado, nombre) } &&
            NucleoFormatos.flujoNombre(cifra, "datos ñ.txt".toByteArray()).contentEquals(nombre) &&
            NucleoFormatos.flujoLote(cifra, claro, claro.size, true, salida) == registro.size && salida.contentEquals(registro)
    } finally {
        NucleoFormatos.flujoSoltar(cifra)
    }
}

/** The vault of version 1.1.1 of the tests (vault-1.1.json): its salt, its wrapped key and its data. */
internal const val SAL_11 = "i/l9M+iEMMvShkbvqo34XA=="
internal const val CLAVE_11 = "3hTIFS//2XoKMhh5KaPhev/h9BZQ6bHssh2xGC7mwNaBn4Jm9OZ22U0loW6qxdsZI/GfDkRdc48UpOL1"
internal const val DATOS_11 = "Woe5FD3CceS4sfSBgqBvjkV2sYPhFu0Xg8rpaOfRj/lIctQHeB36yQyUVsQtS7/ivduwXk36+51x+BGskyCMtUEwXIPaboYBeWXdWw+W967bWGqFIjD0qyPINan4bgn8wq" +
    "4nEnjuwgIHgaYeO3Ca57hoJ2qZwSi5MJM2cv3jBv8CgyK9N8hulk4YfgeEw7+jigV1Z7+1PUzA/4RaVuIHbnZbAXRuBWYJiL0CKSiE+BkhzdFf8xB+4pmR/RIKoDDx+6DK" +
    "C5FJ2/9scU9zdZ5Ypfy9REZdKRXu5QfTUM2JFpfQpyT6OY0wRjge9r1uP1uxYcJLku1wKAiuNoda3+ww8ME817XykWM4tXmsYLqdTB/fh5i6dfIu2Qs6u/xy2Sdt6kOG4k" +
    "7t2t0HRHb+cdTPGibs/q86Ul0ROcDoNq9SQFnjhfImROTDcfMBeaACgdjVktvrVhtCCJ1oMTxTOa44dy+2ZWooamIFy7mnNKJUTiiJpKFDmLlOyRRPztJoBJTl5Vw7MfDZ" +
    "v3odIkhCXWDPO6Uh8g5eYg7TaZcXlqtoJ+xubPsZVVMKm5HvC5+tSwna9aWsg3QyZEE/2nwGsdDj4Vg4pGktg9ziyw4uG1TXrwComfaWHORE9gIDhczlyqIfozgRZuGIlk" +
    "1hLcOW+Q1KmvlgNNeMrvl9+IjU/w=="

private fun boveda(): Boolean {
    val formato = "seguridad-vault".toByteArray()
    val sal = SAL_11.toByteArray()
    // version, memory, passes, lanes, revision and masterCheckedAt.
    val campos = longArrayOf(VERSION_11, 1024, 1, 1, 3, 1_790_000_000_000)
    val envuelta = deBase64(CLAVE_11)
    val sellados = deBase64(DATOS_11)
    fun maestra() = "maestra-de-prueba".toCharArray()
    val dek = NucleoBoveda.bovedaAbrirClave(maestra(), deBase64(SAL_11), MONTON_KIB, campos, formato, sal, envuelta)
    val version = IntArray(1)
    val claro = NucleoBoveda.bovedaAbrirDatos(dek, campos, formato, sal, sellados, version)
    // Sealed again with its own nonces, the same bytes.
    return dek.size == 32 && version[0].toLong() == VERSION_11 && "clave-1.1" in claro.decodeToString() &&
        NucleoBoveda.bovedaEnvolverClave(maestra(), 1, deBase64(SAL_11), MONTON_KIB, campos, formato, sal, dek, envuelta.copyOf(12)).contentEquals(envuelta) &&
        NucleoBoveda.bovedaSellarDatos(dek, campos, formato, sal, claro, sellados.copyOf(12)).contentEquals(sellados)
}

internal const val VERSION_11 = 2L

private val COSTE = intArrayOf(1024, 1, 1)

/** Runs [f] with the number of a vault, and always releases it. */
private fun conNumero(f: (Long) -> Boolean): Boolean {
    val id = NucleoSesion.sesionReservar()
    val bien = try {
        f(id)
    } finally {
        NucleoSesion.sesionSoltar(id)
    }
    return bien && bloqueada { NucleoSesion.sesionEstado(id) }
}

private fun bloqueada(llama: () -> Unit): Boolean = try {
    llama()
    false
} catch (e: NucleoException) {
    e.codigo == Codigo.BLOQUEADA
}

private fun texto(t: String) = Bloque.escribir(Bloque.Parte.texto(t))

private fun textosDe(bloque: ByteArray, n: Int) = Bloque.leer(bloque, n).map { Bloque.texto(it) }

/** One note, with a lone surrogate in its title: in the JSON of Kotlin it is escaped. */
private const val NOTA = """{"entries":[{"id":"a","type":"NOTE","title":"ñ 🔐 \ud83d","createdAt":1,"updatedAt":1}],"vaultTag":"e","name":"casa"}"""

/** A vault is created, changed, sealed, read, opened again in the two ways, and given another master. */
private fun bovedaAbierta(): Boolean {
    fun maestra() = "maestra-de-prueba".toCharArray()
    val resultado = LongArray(2)
    val revision = LongArray(1)
    val sucesos = LongArray(6)
    var archivo = NADA
    var clave = NADA
    val creada = conNumero { id ->
        val borrador = NucleoSesion.sesionNuevaCreada(id, maestra(), MONTON_KIB, COSTE, 1, texto("casa"))
        NucleoSesion.sesionBorrador(id, borrador)
        NucleoSesion.sesionConfirmar(id, borrador)
        archivo = NucleoSesion.reemplazarDatosTemporal(id, 0, NOTA.toByteArray(), 2, resultado)!!
        NucleoSesion.sesionConfirmar(id, resultado[0])
        clave = NucleoSesion.sesionCopiaClave(id)
        NucleoSesion.entradasParaKotlinTemporal(id, revision).concatToString() == NOTA && revision[0] == 1L &&
            NucleoSesion.sesionEstado(id).toList() == listOf(4L, 1, 1, 1024, 1, 1, 1, 0, 0, 0) && textosDe(NucleoSesion.sesionTextos(id), 2) == listOf("casa", "e") &&
            NucleoSesion.sesionComprobarMaestra(id, maestra(), MONTON_KIB) && NucleoSesion.sesionEsLoGuardado(id, archivo) &&
            Bloque.leer(NucleoSesion.sesionAdjuntos(id), 0).isEmpty() && !NucleoSesion.sesionEsLoGuardado(id, NucleoSesion.sesionSellar(id))
    }
    val deMaestra = conNumero { id ->
        // What was not written is discarded, and locking in the middle of a save lets it end.
        NucleoSesion.sesionDescartar(id, NucleoSesion.sesionNuevaMaestra(id, archivo, maestra(), MONTON_KIB, COSTE, 9, 9, sucesos))
        NucleoSesion.sesionBloquear(id, true)
        val usada = NucleoSesion.sesionCambiar(id, 11, texto("a"), 50, resultado)
        NucleoSesion.sesionConfirmar(id, resultado[0])
        sucesos[4] == 1L && usada != null && bloqueada { NucleoSesion.sesionTextos(id) }
    }
    return creada && deMaestra && conNumero { id ->
        NucleoSesion.sesionNuevaClave(id, archivo, clave, 9, 9, sucesos)
        NucleoSesion.sesionDescartar(id, 1)
        val otro = NucleoSesion.sesionCambiarMaestra(id, "otra maestra".toCharArray(), MONTON_KIB, COSTE, 9, resultado)
        NucleoSesion.sesionConfirmar(id, resultado[0])
        textosDe(NucleoSesion.sesionNombreConMaestra(otro, "otra maestra".toCharArray(), MONTON_KIB), 1) == listOf("casa")
    }
}

/** The vault of version 1.1.1, imported: what is written is opened with the same master, in version 4. */
private fun bovedaImportada(): Boolean {
    val copia = """{"format":"seguridad-vault","version":$VERSION_11,"kdf":{"memoryKiB":1024,"iterations":1,"parallelism":1},"salt":"$SAL_11",""" +
        """"wrappedKey":"$CLAVE_11","data":"$DATOS_11","masterCheckedAt":1790000000000,"revision":3}"""
    fun maestra() = "maestra-de-prueba".toCharArray()
    val (numeros, formato, sal) = Bloque.leer(NucleoSesion.archivoCabecera(copia.toByteArray()), 3)
    var archivo = NADA
    val sucesos = LongArray(6)
    return Bloque.numeros(numeros).toList() == listOf(VERSION_11, 1024, 1, 1, 3, 1_790_000_000_000) && Bloque.texto(formato) == "seguridad-vault" &&
        Bloque.bytes(sal).contentEquals(deBase64(SAL_11)) && conNumero { id ->
            val borrador = NucleoSesion.sesionNuevaImportada(id, copia.toByteArray(), maestra(), MONTON_KIB, COSTE, 9, true, false, sucesos)
            archivo = NucleoSesion.sesionBorrador(id, borrador)
            NucleoSesion.sesionConfirmar(id, borrador)
            "clave-1.1" in NucleoSesion.entradasParaKotlinTemporal(id, LongArray(1)).concatToString()
        } && conNumero { id ->
            NucleoSesion.sesionNuevaMaestra(id, archivo, maestra(), MONTON_KIB, COSTE, 9, 9, sucesos)
            "clave-1.1" in NucleoSesion.entradasParaKotlinTemporal(id, LongArray(1)).concatToString() && NucleoSesion.sesionEstado(id)[0] == 4L
        }
}

// The vectors of vectors/seguridad-pk.json, made outside Clavero: who signs has the seed 00 to 1f, and Ana, who receives, a0 to bf. Here
// goes the SHA-256 of each one.
internal const val TARJETA = "429a1fd46c6fc9714fee37ab621027317bc1c6058272787b0d9da319e098b941"
internal const val TEXTO_FIRMADO = "c2a05b224f14b3f05a5009079a835d9e16b5fb664f493f80a9f8e558390da4f0"
internal const val FIRMA_DE_ARCHIVO = "bc15c3631a4ece3dcb606476c1950d072f6e775ee4479ff9daab3676952e772d"
internal const val MENSAJE_FIRMADO = "30bc05efb3029f083b7bcdc3a4cceb21a922e6105d0746361142c2cb46849e46"
internal const val MENSAJE_SIN_FIRMAR = "597c8cb79026e911ac91c38016df2c012871e68aa846d90c7d04b1519629f28a"
internal const val ARCHIVO_FIRMADO = "666e22f362c0bee6365202d9cd4520dce56c1a994ebb1881592492fa1682ac2b"
internal const val ARCHIVO_SIN_FIRMAR = "6dc0f1553ca7dfbd501bb581d66c5c85592a9fdd96c0bb31df60329300578877"

private const val TEXTO = "Hola Ana, ¿quedamos mañana a las 10? 🔐"
private const val POR_REGISTRO = 65_536
private const val ETIQUETA = 16

/** The 70,000 bytes of the vectors' file: a whole record and a short one. */
private fun archivo() = ByteArray(70_000) { (it * 7 + 3).toByte() }

private class Alguien(val id: Long, val ed: ByteArray, val kem: ByteArray)

/** Opens who has the seed that starts at [desde], and always closes it. */
private fun con(desde: Int, f: (Alguien) -> Boolean): Boolean {
    val ed = ByteArray(32)
    val kem = ByteArray(1216)
    val id = NucleoPk.identidadNueva(seguidos(desde, 32), ed, kem)
    val bien = try {
        f(Alguien(id, ed, kem))
    } finally {
        NucleoPk.identidadSoltar(id)
    }
    return bien && yaNoVale { NucleoPk.identidadFirmar(id, NADA, NADA) }
}

private fun conLosDos(f: (Alguien, Alguien) -> Boolean): Boolean = con(0) { yo -> con(0xA0) { ana -> f(yo, ana) } }

/** The fingerprint of who has the seed 00 to 1f, as IdentityTest has it. */
internal const val HUELLA = "21415 99006 12148 39231 74939 41740"

private fun identidadYTarjeta(): Boolean = con(0) { yo ->
    val tarjeta = NucleoPk.tarjetaEscribir(yo.id, "Ana".toByteArray())
    val ed = ByteArray(32)
    val kem = ByteArray(1216)
    // The card is signed: its last 64 bytes are the signature of the rest.
    val dentro = tarjeta.copyOf(tarjeta.size - 64)
    val firma = tarjeta.copyOfRange(dentro.size, tarjeta.size)
    val etiqueta = "seguridad-card-v1\u0000".toByteArray()
    sha256(tarjeta) == TARJETA && NucleoPk.tarjetaLeer(tarjeta, ed, kem).decodeToString() == "Ana" && ed.contentEquals(yo.ed) && kem.contentEquals(yo.kem) &&
        NucleoPk.tarjetaNombre("A\u0301na".toByteArray()).decodeToString() == "\u00C1na" &&
        NucleoPk.identidadFirmar(yo.id, etiqueta, dentro).contentEquals(firma) && NucleoPk.firmaVerificar(yo.ed, etiqueta, dentro, firma) &&
        !NucleoPk.firmaVerificar(yo.ed, etiqueta, tarjeta, firma) &&
        NucleoPk.huella(yo.ed, yo.kem).decodeToString() == HUELLA
}

private fun textosFirmados(): Boolean = con(0) { yo ->
    val firmado = NucleoPk.textoFirmar(yo.id, TEXTO.toCharArray())
    val ed = ByteArray(32)
    sha256(firmado) == TEXTO_FIRMADO && NucleoPk.textoVerificar(firmado.decodeToString().toCharArray(), ed).decodeToString() == TEXTO && ed.contentEquals(yo.ed)
}

private fun archivosFirmados(): Boolean = con(0) { yo ->
    val archivo = archivo()
    fun pasa(id: Long, acaba: (Long) -> ByteArray): ByteArray = try {
        NucleoPk.firmaArchivoDatos(id, archivo, archivo.size)
        acaba(id)
    } finally {
        NucleoPk.firmaArchivoSoltar(id)
    }
    val firma = pasa(NucleoPk.firmaArchivoNueva()) { NucleoPk.firmaArchivoFirmar(it, yo.id) }
    val soltada = NucleoPk.firmaArchivoNueva()
    NucleoPk.firmaArchivoSoltar(soltada)
    sha256(firma) == FIRMA_DE_ARCHIVO && yaNoVale { NucleoPk.firmaArchivoDatos(soltada, archivo, archivo.size) } &&
        pasa(NucleoPk.firmaArchivoNuevaVerificar(firma)) { NucleoPk.firmaArchivoVerificar(it) }.contentEquals(yo.ed)
}

private fun mensajes(): Boolean = conLosDos { yo, ana ->
    listOf(true to MENSAJE_FIRMADO, false to MENSAJE_SIN_FIRMAR).all { (firmado, da) ->
        val mensaje = NucleoPk.mensajeCifrar(firmado, if (firmado) yo.id else 0, TEXTO.toCharArray(), ana.ed, ana.kem, seguidos(0x40, 64))
        val firmante = ByteArray(33)
        val datos = Base64.getUrlDecoder().decode(mensaje.decodeToString().removePrefix("SGM1:"))
        sha256(mensaje) == da && NucleoPk.mensajeAbrir(ana.id, datos, firmante).decodeToString() == TEXTO &&
            firmante.contentEquals(if (firmado) byteArrayOf(1) + yo.ed else ByteArray(33))
    }
}

private fun archivosParaUnContacto(): Boolean = conLosDos { yo, ana ->
    listOf(true to ARCHIVO_FIRMADO, false to ARCHIVO_SIN_FIRMAR).all { (firmado, da) ->
        val claro = archivo()
        val cabeza = ByteArray(1132)
        val cifra = NucleoPk.contactoNuevoCifrar(ana.ed, ana.kem, if (firmado) yo.ed else null, seguidos(0x40, 64), seguidos(0x20, 7), cabeza)
        val (nombre, datos, final) = try {
            val nombre = NucleoPk.contactoNombre(cifra, "doc.pdf".toByteArray())
            Triple(nombre, porRegistros(cifra, claro, POR_REGISTRO), NucleoPk.contactoCerrar(cifra, if (firmado) yo.id else 0, NADA))
        } finally {
            NucleoPk.contactoSoltar(cifra)
        }
        val soltado = NucleoPk.contactoNuevoAbrir(ana.id, cabeza)
        NucleoPk.contactoSoltar(soltado)
        val abre = NucleoPk.contactoNuevoAbrir(ana.id, cabeza)
        try {
            val quien = if (firmado) byteArrayOf(1) + yo.ed else ByteArray(1)
            // Between the header and the name goes its size, in two bytes.
            sha256(cabeza + byteArrayOf(0, nombre.size.toByte()) + nombre + datos + final) == da && yaNoVale { NucleoPk.contactoNombre(soltado, nombre) } &&
                NucleoPk.contactoNombre(abre, nombre).contentEquals(quien + "doc.pdf".toByteArray()) &&
                porRegistros(abre, datos, POR_REGISTRO + ETIQUETA).contentEquals(claro) && NucleoPk.contactoCerrar(abre, 0, final).isEmpty()
        } finally {
            NucleoPk.contactoSoltar(abre)
        }
    }
}

/** [entrada] through the handle [id], one record of [largo] bytes in each call. */
private fun porRegistros(id: Long, entrada: ByteArray, largo: Int): ByteArray {
    var todo = NADA
    for (desde in entrada.indices step largo) {
        val n = minOf(largo, entrada.size - desde)
        val registro = entrada.copyOfRange(desde, desde + n).copyOf(POR_REGISTRO + ETIQUETA)
        todo += registro.copyOf(NucleoFormatos.flujoLote(id, registro, n, n < largo, registro))
    }
    return todo
}
