// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.medidas

import app.seguridad.crypto.Aead
import app.seguridad.crypto.KdfParams
import app.seguridad.crypto.PasswordUse
import app.seguridad.crypto.Secret
import app.seguridad.crypto.aead
import app.seguridad.crypto.argon2id
import app.seguridad.crypto.decryptStream
import app.seguridad.crypto.encryptStream
import app.seguridad.crypto.pk.Card
import app.seguridad.crypto.pk.Identity
import app.seguridad.crypto.pk.decryptFileFor
import app.seguridad.crypto.pk.decryptMessage
import app.seguridad.crypto.pk.encryptFileFor
import app.seguridad.crypto.pk.encryptMessage
import app.seguridad.nucleo.Nucleo
import app.seguridad.vault.EntryType
import app.seguridad.vault.VaultCrypto
import app.seguridad.vault.VaultEntry
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.Locale
import kotlin.system.exitProcess
import app.seguridad.oraculo.crypto.Aead as AeadOraculo
import app.seguridad.oraculo.crypto.KdfParams as KdfParamsOraculo
import app.seguridad.oraculo.crypto.PasswordUse as PasswordUseOraculo
import app.seguridad.oraculo.crypto.Secret as SecretOraculo
import app.seguridad.oraculo.crypto.aead as aeadOraculo
import app.seguridad.oraculo.crypto.argon2id as argon2idOraculo
import app.seguridad.oraculo.crypto.decryptStream as decryptStreamOraculo
import app.seguridad.oraculo.crypto.encryptStream as encryptStreamOraculo
import app.seguridad.oraculo.crypto.pk.Card as CardOraculo
import app.seguridad.oraculo.crypto.pk.Identity as IdentityOraculo
import app.seguridad.oraculo.crypto.pk.decryptFileFor as decryptFileForOraculo
import app.seguridad.oraculo.crypto.pk.decryptMessage as decryptMessageOraculo
import app.seguridad.oraculo.crypto.pk.encryptFileFor as encryptFileForOraculo
import app.seguridad.oraculo.crypto.pk.encryptMessage as encryptMessageOraculo
import app.seguridad.oraculo.vault.VaultCrypto as VaultCryptoOraculo

/*
 * The measurements of 3.0 (task 1.9 of part 1, 2.5 and 2.14 of part 2) in the JVM: the app's own calls through the Rust core (its RELEASE .so)
 * against the oracle of v2.1.2 (Bouncy Castle, and javax.crypto for AES). Not a test: no suite runs it. From the root:
 *
 *   ./gradlew -p jvm-check medidas --no-daemon                          every section
 *   ./gradlew -p jvm-check medidas --no-daemon -Pmedidas=argon2,puente  some of them
 *
 * Sections: carga, argon2, puente (one call of 16 MiB), archivo (100 MB, «Cifrar archivo»), boveda (24 MiB of entries),
 * contactos (an identity, a message and a file of 100 MB), memoria and memoria-archivo (its files only).
 *
 * It measures a desktop JVM, never ART: on a phone, AES is Conscrypt's in 2.1.x, and Bouncy Castle goes through R8 and
 * ART's compiler. Every key and byte is made up. A sample during which this thread waited for a processor more than 2 % of its time
 * (/proc/thread-self/schedstat) is thrown away and repeated; «CON RUIDO» says there were not enough clean ones.
 */

private const val MIB = 1024 * 1024
private const val CIEN_MB = 100_000_000
private val clave = ByteArray(32) { 0x42 }
private val nonce = ByteArray(12) { 0x24 }
private val aadFija = "cabecera inventada".toByteArray()

private fun f(formato: String, vararg a: Any?) = String.format(Locale.ROOT, formato, *a)

private fun espera(): Long = try {
    File("/proc/thread-self/schedstat").readText().trim().split(' ')[1].toLong()
} catch (_: Exception) {
    0
}

private class Medida(val segundos: List<Double>, val descartadas: Int, val conRuido: Boolean) {
    val mediana get() = segundos[segundos.size / 2]
    fun texto() = f("%.2f ms (%.2f a %.2f; n = %d, descartadas %d)%s", mediana * 1e3, segundos.first() * 1e3, segundos.last() * 1e3, segundos.size, descartadas, if (conRuido) " CON RUIDO" else "")
}

private fun datos(n: Int) = ByteArray(n) { ((it * 31L + 7) % 251).toByte() }

/** [muestras] clean samples of [hacer] (3 if one takes over 20 s), after warming up for 3 s (the JIT) and at least once. */
private fun medir(muestras: Int, hacer: () -> Unit): Medida {
    val t0 = System.nanoTime()
    hacer()
    val n = if (System.nanoTime() - t0 > 20_000_000_000) 3 else muestras
    while (System.nanoTime() - t0 < 3_000_000_000) hacer()
    val limpias = mutableListOf<Double>()
    val todas = mutableListOf<Double>()
    while (limpias.size < n && todas.size < 4 * n) {
        System.gc()
        val antes = espera()
        val t = System.nanoTime()
        hacer()
        val s = (System.nanoTime() - t) / 1e9
        val sinCpu = (espera() - antes) / 1e9
        todas += s
        if (sinCpu <= 0.02 * s) limpias += s
    }
    val conRuido = limpias.size < n
    return Medida((if (conRuido) todas else limpias).sorted(), todas.size - limpias.size, conRuido)
}

private fun comparar(que: String, bytes: Int?, viejo: Medida, nuevo: Medida) {
    fun v(m: Medida) = if (bytes == null) "" else f(", %.1f MB/s", bytes / 1e6 / m.mediana)
    println("$que | v2.1.2: ${viejo.texto()}${v(viejo)} | núcleo: ${nuevo.texto()}${v(nuevo)} | núcleo / v2.1.2: ${f("%.2f", nuevo.mediana / viejo.mediana)}")
}

/** This same JVM with [xmx] MiB of heap and [args]: its output, or null if it did not end well. */
private fun hijo(xmx: Int, vararg args: String): String? {
    val p = ProcessBuilder(
        File(System.getProperty("java.home"), "bin/java").path, "-Xmx${xmx}m", "-XX:+UseSerialGC",
        "-Djava.library.path=${System.getProperty("java.library.path")}", "-cp", System.getProperty("java.class.path"),
        "app.seguridad.medidas.MedidasKt", *args,
    ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
    val salida = p.inputStream.bufferedReader().readText()
    return salida.takeIf { p.waitFor() == 0 }
}

private fun carga() {
    println("\n## Cargar la .so y pasar la autoprueba (Nucleo.cargar), en procesos nuevos")
    val ms = List(15) { hijo(256, "hijo-carga")!!.trim().toLong() / 1e6 }.sorted()
    println(f("%.2f ms (%.2f a %.2f; n = 15)", ms[7], ms.first(), ms.last()))
}

private fun argon2() {
    println("\n## Argon2id, 3 pasadas, 1 carril")
    val sal = ByteArray(16) { 7 }
    for (mib in listOf(64, 128)) {
        val viejo = medir(9) { argon2idOraculo("una maestra inventada".toCharArray(), sal, KdfParamsOraculo(mib * 1024), use = PasswordUseOraculo.NEW) }
        val nuevo = medir(9) { argon2id("una maestra inventada".toCharArray(), sal, KdfParams(mib * 1024), use = PasswordUse.NEW) }
        comparar("$mib MiB", null, viejo, nuevo)
    }
}

private fun puente() {
    println("\n## Una llamada de aead con 16 MiB, por el puente")
    val claro = datos(16 * MIB)
    for (alg in Aead.entries) {
        val de = AeadOraculo.entries.single { it.id == alg.id }
        val sellado = aeadOraculo(de, true, clave, nonce, aadFija, claro)
        check(sellado.contentEquals(aead(alg, true, clave, nonce, aadFija, claro)))
        comparar("$alg, cifrar", claro.size, medir(7) { aeadOraculo(de, true, clave, nonce, aadFija, claro) }, medir(7) { aead(alg, true, clave, nonce, aadFija, claro) })
        comparar("$alg, abrir", claro.size, medir(7) { aeadOraculo(de, false, clave, nonce, aadFija, sellado) }, medir(7) { aead(alg, false, clave, nonce, aadFija, sellado) })
    }
}

/** 100 MB through `encryptStream` and `decryptStream` (records of 64 KiB), in memory: no disk and no Argon2id (a raw key). */
private fun archivo() {
    println("\n## Un archivo de 100 MB con «Cifrar archivo» (umbral en arm64: más de 3 veces la v2.1.2 o más de 60 s)")
    val claro = datos(CIEN_MB)
    for (alg in Aead.entries) {
        val de = AeadOraculo.entries.single { it.id == alg.id }
        val sellado = ByteArrayOutputStream(CIEN_MB + MIB).also { encryptStream(claro.inputStream(), it, "a.bin", Secret.RawKey(clave.copyOf()), alg) }.toByteArray()
        val nada = OutputStream.nullOutputStream()
        fun entrada(b: ByteArray) = ByteArrayInputStream(b)
        comparar(
            "$alg, cifrar", CIEN_MB,
            medir(5) { encryptStreamOraculo(entrada(claro), nada, "a.bin", SecretOraculo.RawKey(clave.copyOf()), de) },
            medir(5) { encryptStream(entrada(claro), nada, "a.bin", Secret.RawKey(clave.copyOf()), alg) },
        )
        comparar(
            "$alg, abrir", CIEN_MB,
            medir(5) { decryptStreamOraculo(entrada(sellado), nada, SecretOraculo.RawKey(clave.copyOf())) },
            medir(5) { decryptStream(entrada(sellado), nada, Secret.RawKey(clave.copyOf())) },
        )
    }
}

/** A vault with 24 MiB of entries, written and read whole: its JSON, its Base64 and AES. No Argon2id: the open key. */
private fun boveda() {
    println("\n## Una bóveda con 24 MiB de entradas: guardar y leer, con su JSON y su Base64")
    val nueva = VaultCrypto.createWithData("una maestra inventada".toCharArray(), 1, KdfParams(1024, 1, 1))
    val datos = nueva.data.copy(entries = List(6 * 1024) { VaultEntry("$it", EntryType.NOTE, "Nota $it", notes = "inventada ".repeat(400), createdAt = 1, updatedAt = 1) })
    val archivo = VaultCrypto.write(nueva.file, nueva.dek, datos)
    val deLa212 = VaultCryptoOraculo.decodeFile(VaultCrypto.encodeFile(archivo))
    val datosDeLa212 = VaultCryptoOraculo.read(deLa212, nueva.dek)
    check(VaultCrypto.read(archivo, nueva.dek) == datos && datosDeLa212.entries.size == datos.entries.size)
    comparar("guardar", null, medir(9) { VaultCryptoOraculo.write(deLa212, nueva.dek, datosDeLa212) }, medir(9) { VaultCrypto.write(archivo, nueva.dek, datos) })
    comparar("leer", null, medir(9) { VaultCryptoOraculo.read(deLa212, nueva.dek) }, medir(9) { VaultCrypto.read(archivo, nueva.dek) })
}

/** The public key: opening an identity, a signed message of 1 KB and a signed file of 100 MB, in memory. */
private fun contactos() {
    println("\n## La clave pública, con firma. Los mensajes y las identidades, de 100 en 100")
    val (yo, viejo) = ByteArray(32) { 1 }.let { Identity(it) to IdentityOraculo(it) }
    val tarjeta = Card(yo.edPublic, yo.kemPublic, "Inventado")
    val tarjetaVieja = CardOraculo(viejo.edPublic, viejo.kemPublic, "Inventado")
    fun cien(hacer: () -> Unit) = medir(9) { repeat(100) { hacer() } }
    val semilla = ByteArray(32) { 2 }
    comparar("abrir y cerrar una identidad, con sus públicas", null, cien { IdentityOraculo(semilla).use { it.kemPublic } }, cien { Identity(semilla).use { it.kemPublic } })
    val texto = "Un texto inventado para medir. ".repeat(33)
    val mensaje = encryptMessage(texto, tarjeta, yo)
    check(decryptMessageOraculo(mensaje, viejo).text == texto)
    comparar("un mensaje de 1 KB, cifrar", null, cien { encryptMessageOraculo(texto, tarjetaVieja, viejo) }, cien { encryptMessage(texto, tarjeta, yo) })
    comparar("un mensaje de 1 KB, abrir", null, cien { decryptMessageOraculo(mensaje, viejo) }, cien { decryptMessage(mensaje, yo) })
    val claro = datos(CIEN_MB)
    val nada = OutputStream.nullOutputStream()
    val sellado = ByteArrayOutputStream(CIEN_MB + MIB).also { encryptFileFor(claro.inputStream(), it, "a.bin", tarjeta, yo) }.toByteArray()
    comparar(
        "un archivo de 100 MB, cifrar", CIEN_MB,
        medir(5) { encryptFileForOraculo(claro.inputStream(), nada, "a.bin", tarjetaVieja, viejo) },
        medir(5) { encryptFileFor(claro.inputStream(), nada, "a.bin", tarjeta, yo) },
    )
    comparar(
        "un archivo de 100 MB, abrir", CIEN_MB,
        medir(5) { decryptFileForOraculo(sellado.inputStream(), nada, viejo) },
        medir(5) { decryptFileFor(sellado.inputStream(), nada, yo) },
    )
}

/**
 * The least heap, in MiB, with which one operation works in a new JVM (with a margin of 1 MiB), and the most resident memory
 * that process had (VmHWM) with 512 MiB of heap: Java and native together.
 */
private fun memoria() = memoria { true }

/** Only the files (V4 of part 2). */
private fun memoriaDeArchivos() = memoria { it.startsWith("archivo") }

private fun memoria(cuales: (String) -> Boolean) {
    println("\n## La memoria de una operación, en procesos nuevos (SerialGC)")
    val casos = listOf(
        "aead AES_256_GCM 5" to "un adjunto de 5 MiB, AES, cifrar y abrir", "aead CASCADE 5" to "5 MiB, Cascada, cifrar y abrir",
        "aead AES_256_GCM 24" to "una bóveda de 24 MiB, AES, cifrar y abrir", "aead CASCADE 24" to "24 MiB, Cascada, cifrar y abrir",
        "argon2 - 64" to "Argon2id de 64 MiB", "argon2 - 128" to "Argon2id de 128 MiB",
        "archivo AES_256_GCM 40" to "un archivo de 40 MiB, AES, cifrar y abrir (V4)", "archivo CASCADE 40" to "un archivo de 40 MiB, Cascada, cifrar y abrir (V4)",
    )
    for ((caso, que) in casos.filter { cuales(it.first) }) for (cual in listOf("v2.1.2", "nucleo")) {
        val args = arrayOf("hijo-memoria", cual) + caso.split(' ')
        var no = 4
        var si = 512
        while (si - no > 1) ((si + no) / 2).let { if (hijo(it, *args) != null) si = it else no = it }
        println("$que, $cual: montón mínimo $si MiB; residente máxima con 512 MiB de montón: ${hijo(512, *args)!!.trim()}")
    }
    println("base, sin operación: residente máxima ${hijo(512, "hijo-memoria", "nucleo", "nada", "-", "0")!!.trim()}")
}

private fun hijoMemoria(cual: String, que: String, alg: String, mib: Int) {
    val viejo = cual == "v2.1.2"
    Nucleo.cargar()
    when (que) {
        "argon2" -> {
            val sal = ByteArray(16)
            if (viejo) argon2idOraculo("inventada".toCharArray(), sal, KdfParamsOraculo(mib * 1024), use = PasswordUseOraculo.NEW)
            else argon2id("inventada".toCharArray(), sal, KdfParams(mib * 1024), use = PasswordUse.NEW)
        }
        // From a disk to a disk, as «Cifrar archivo»: the data are never in memory.
        "archivo" -> {
            val claro = File.createTempFile("medidas", null)
            val sellado = File.createTempFile("medidas", null)
            try {
                java.io.RandomAccessFile(claro, "rw").use { it.setLength(mib.toLong() * MIB) }
                val nada = OutputStream.nullOutputStream()
                claro.inputStream().buffered().use { e ->
                    sellado.outputStream().buffered().use { s ->
                        if (viejo) encryptStreamOraculo(e, s, "a.bin", SecretOraculo.RawKey(clave.copyOf()), AeadOraculo.valueOf(alg))
                        else encryptStream(e, s, "a.bin", Secret.RawKey(clave.copyOf()), Aead.valueOf(alg))
                    }
                }
                sellado.inputStream().buffered().use { e ->
                    if (viejo) decryptStreamOraculo(e, nada, SecretOraculo.RawKey(clave.copyOf())) else decryptStream(e, nada, Secret.RawKey(clave.copyOf()))
                }
            } finally {
                claro.delete()
                sellado.delete()
            }
        }
        "aead" -> {
            // Each one seals and opens with its own code: nothing of the other counts in the process's peak.
            val claro = ByteArray(mib * MIB)
            if (viejo) {
                val de = AeadOraculo.valueOf(alg)
                aeadOraculo(de, false, clave, nonce, aadFija, aeadOraculo(de, true, clave, nonce, aadFija, claro))
            } else {
                val con = Aead.valueOf(alg)
                aead(con, false, clave, nonce, aadFija, aead(con, true, clave, nonce, aadFija, claro))
            }
        }
    }
    println(File("/proc/self/status").readLines().first { it.startsWith("VmHWM") }.substringAfter(':').trim())
}

fun main(args: Array<String>) {
    when (args.firstOrNull()) {
        "hijo-carga" -> {
            val t = System.nanoTime()
            check(Nucleo.cargar())
            println(System.nanoTime() - t)
            return
        }
        "hijo-memoria" -> {
            try {
                hijoMemoria(args[1], args[2], args[3], args[4].toInt())
            } catch (_: Throwable) {
                exitProcess(1)
            }
            return
        }
    }
    check(Nucleo.cargar()) { "the release .so of the core does not load: ${Nucleo.estado()}" }
    println("arquitectura: ${System.getProperty("os.arch")}; Java ${System.getProperty("java.version")}; montón ${Runtime.getRuntime().maxMemory() / MIB} MiB")
    val secciones = mapOf("carga" to ::carga, "argon2" to ::argon2, "puente" to ::puente, "archivo" to ::archivo, "boveda" to ::boveda, "contactos" to ::contactos, "memoria" to { memoria() }, "memoria-archivo" to ::memoriaDeArchivos)
    for (pedida in args) require(pedida in secciones) { "no such section: $pedida (${secciones.keys})" }
    for ((nombre, seccion) in secciones) if (nombre in args || (args.isEmpty() && nombre != "memoria-archivo")) {
        seccion()
        println("(carga de la máquina al acabar: ${File("/proc/loadavg").takeIf { it.isFile }?.readText()?.trim()})")
    }
}
