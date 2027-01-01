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
import app.seguridad.vault.EntryFilter
import app.seguridad.vault.EntryType
import app.seguridad.vault.SearchIndex
import app.seguridad.vault.VaultCrypto
import app.seguridad.vault.VaultData
import app.seguridad.vault.VaultEntry
import app.seguridad.vault.VaultFile
import app.seguridad.vault.query
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.runBlocking
import org.bouncycastle.crypto.digests.SHA512Digest
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.lang.management.ManagementFactory
import java.lang.management.MemoryType
import java.nio.file.Files
import java.util.Base64
import java.util.Locale
import kotlin.coroutines.CoroutineContext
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
import app.seguridad.oraculo.crypto.pk.verify as verifyOraculo
import app.seguridad.oraculo.vault.EntryFilter as EntryFilterOraculo
import app.seguridad.oraculo.vault.EntryType as EntryTypeOraculo
import app.seguridad.oraculo.vault.SearchIndex as SearchIndexOraculo
import app.seguridad.oraculo.vault.VaultCrypto as VaultCryptoOraculo
import app.seguridad.oraculo.vault.VaultData as VaultDataOraculo
import app.seguridad.oraculo.vault.VaultEntry as VaultEntryOraculo
import app.seguridad.oraculo.vault.VaultFile as VaultFileOraculo
import app.seguridad.oraculo.vault.VaultKdf as VaultKdfOraculo
import app.seguridad.oraculo.vault.VaultState as VaultStateOraculo
import app.seguridad.oraculo.vault.VaultStore as VaultStoreOraculo
import app.seguridad.oraculo.vault.dataAad as dataAadOraculo
import app.seguridad.oraculo.vault.keyAad as keyAadOraculo
import app.seguridad.oraculo.vault.query as queryOraculo

/*
 * The measurements of 3.0 (task 1.9 of part 1, 2.5 and 2.14 of part 2, 3.11 bis of part 3) in the JVM: the app's own calls through the Rust core (its RELEASE .so)
 * against the oracle of v2.1.2 (Bouncy Castle, and javax.crypto for AES). Not a test: no suite runs it. From the root:
 *
 *   ./gradlew -p jvm-check medidas --no-daemon                          every section
 *   ./gradlew -p jvm-check medidas --no-daemon -Pmedidas=argon2,puente  some of them
 *
 * Sections: carga, argon2, puente (one call of 16 MiB), archivo (100 MB, «Cifrar archivo»), boveda (24 MiB of entries),
 * boveda3 (part 3, task 3.6: opening, saving, sorting and searching with 100, 1 000 and 10 000 entries and with 24 MiB; boveda3-24mib, only the last),
 * bloqueo (from the lock to the key wiped, only v2.1.2: the core's side is `cargo bench --locked --bench medidas -- bloqueo`, and
 * nothing divides one by the other: to compare them, run only these two, one right after the other; the CI runs other sections in between),
 * contactos (an identity, a message and a file of 100 MB), diagnostico (the oracle on arm64; there, by itself), memoria and memoria-archivo (its files only).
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
private fun medir(muestras: Int, hacer: () -> Unit) = medirLoQueDice(muestras) {
    val t = System.nanoTime()
    hacer()
    (System.nanoTime() - t) / 1e9
}

/** [medir] of the part of [hacer] that it times itself, in seconds. The noise is looked for in all of it. */
private fun medirLoQueDice(muestras: Int, hacer: () -> Double): Medida {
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
        val s = hacer()
        val total = (System.nanoTime() - t) / 1e9
        val sinCpu = (espera() - antes) / 1e9
        todas += s
        if (sinCpu <= 0.02 * total) limpias += s
    }
    val conRuido = limpias.size < n
    return Medida((if (conRuido) todas else limpias).sorted(), todas.size - limpias.size, conRuido)
}

/** What failed of the oracle, to say it again at the end. */
internal val fallosDelOraculo = mutableListOf<String>()

private class FalloDelOraculo(val causa: Exception) : Exception(causa)

/**
 * [medir] for the oracle, or null if it throws with data it had accepted: then its comparison is «SIN MEDIR», it is
 * written and counted, and the rest goes on (it happened in the CI's arm64: tarea-2.14-informe.md). Never for the core.
 */
private fun medirOraculo(que: String, muestras: Int, hacer: () -> Unit): Medida? {
    var bien = 0
    fun una() = try {
        hacer()
        bien++
    } catch (e: Exception) {
        throw FalloDelOraculo(e)
    }
    return try {
        medir(muestras) { una() }
    } catch (e: FalloDelOraculo) {
        val antes = bien
        var mal = 0
        val t = System.nanoTime()
        while (mal + bien - antes < 200 && System.nanoTime() - t < 5_000_000_000) try { una() } catch (_: FalloDelOraculo) { mal++ }
        fallosDelOraculo += "$que: ${e.causa}, tras $antes vueltas buenas; en ${mal + bien - antes} vueltas más, $mal fallos"
        null
    }
}

/** Measures [viejo] (the oracle) and then [nuevo] (the core). Whatever the core throws ends the process: red, always. */
private fun comparar(que: String, bytes: Int?, muestras: Int, viejo: () -> Unit, nuevo: () -> Unit) {
    fun v(m: Medida) = if (bytes == null) "" else f(", %.1f MB/s", bytes / 1e6 / m.mediana)
    val a = medirOraculo(que, muestras, viejo)
    val b = medir(muestras, nuevo)
    println("$que | v2.1.2: ${a?.let { it.texto() + v(it) } ?: "FALLA EL ORÁCULO"} | núcleo: ${b.texto()}${v(b)} | núcleo / v2.1.2: ${if (a == null) "SIN MEDIR" else f("%.2f", b.mediana / a.mediana)}")
    if (a == null) println("  FALLO DEL ORÁCULO: ${fallosDelOraculo.last()}")
}

/** Why the last [hijo] that did not end well did not: its exit code and what it wrote to its error output. */
private var errorDelHijo = ""

/** This same JVM with [xmx] MiB of heap and [args]: its output, or null if it did not end well ([errorDelHijo]). It has no time limit. */
private fun hijo(xmx: Int, vararg args: String): String? {
    val errores = File.createTempFile("medidas", ".txt")
    val p = ProcessBuilder(
        File(System.getProperty("java.home"), "bin/java").path, "-Xmx${xmx}m", "-XX:+UseSerialGC",
        "-Dstderr.encoding=UTF-8", "-Djava.library.path=${System.getProperty("java.library.path")}", "-cp", System.getProperty("java.class.path"),
        "app.seguridad.medidas.MedidasKt", *args,
    ).redirectError(errores).start()
    try {
        val salida = p.inputStream.bufferedReader().readText()
        val codigo = p.waitFor()
        if (codigo == 0) return salida
        errorDelHijo = "código $codigo; " + errores.readLines().filterNot { it.startsWith("Picked up ") }.take(3).joinToString(" / ").ifEmpty { "sin mensaje" }.take(400)
        return null
    } finally {
        errores.delete()
    }
}

/** Whether [error], of [errorDelHijo], is the heap: Java's own error, the core's code for it or a JVM that does not start with so little. */
private fun faltaMonton(error: String) = listOf("OutOfMemoryError", "SIN_MEMORIA", "initialization of VM", "Too small maximum heap").any { it in error }

private fun carga() {
    println("\n## Cargar la .so y pasar la autoprueba (Nucleo.cargar), en procesos nuevos")
    val ms = List(15) { hijo(256, "hijo-carga")!!.trim().toLong() / 1e6 }.sorted()
    println(f("%.2f ms (%.2f a %.2f; n = 15)", ms[7], ms.first(), ms.last()))
}

private fun argon2() {
    println("\n## Argon2id, 3 pasadas, 1 carril")
    val sal = ByteArray(16) { 7 }
    for (mib in listOf(64, 128)) {
        comparar(
            "$mib MiB", null, 9,
            { argon2idOraculo("una maestra inventada".toCharArray(), sal, KdfParamsOraculo(mib * 1024), use = PasswordUseOraculo.NEW) },
            { argon2id("una maestra inventada".toCharArray(), sal, KdfParams(mib * 1024), use = PasswordUse.NEW) },
        )
    }
}

/**
 * The JVM only compiles its AES-GCM after many calls, and a vault or 16 MiB are one big call: cold, the v2.1.2 took three
 * times as long or more as after the section «archivo». A phone's AES (Conscrypt) is native, always hot, so it is compiled first.
 */
private fun calentarElAesDeLaJvm() {
    val trozo = datos(MIB)
    val t = System.nanoTime()
    while (System.nanoTime() - t < 4_000_000_000) {
        val sellado = ByteArrayOutputStream(2 * MIB).also { encryptStreamOraculo(trozo.inputStream(), it, "a.bin", SecretOraculo.RawKey(clave.copyOf()), AeadOraculo.AES_256_GCM) }
        decryptStreamOraculo(sellado.toByteArray().inputStream(), OutputStream.nullOutputStream(), SecretOraculo.RawKey(clave.copyOf()))
    }
}

private fun puente() {
    println("\n## Una llamada de aead con 16 MiB, por el puente")
    calentarElAesDeLaJvm()
    val claro = datos(16 * MIB)
    for (alg in Aead.entries) {
        val de = AeadOraculo.entries.single { it.id == alg.id }
        val sellado = aeadOraculo(de, true, clave, nonce, aadFija, claro)
        check(sellado.contentEquals(aead(alg, true, clave, nonce, aadFija, claro)))
        comparar("$alg, cifrar", claro.size, 7, { aeadOraculo(de, true, clave, nonce, aadFija, claro) }, { aead(alg, true, clave, nonce, aadFija, claro) })
        comparar("$alg, abrir", claro.size, 7, { aeadOraculo(de, false, clave, nonce, aadFija, sellado) }, { aead(alg, false, clave, nonce, aadFija, sellado) })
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
            "$alg, cifrar", CIEN_MB, 5,
            { encryptStreamOraculo(entrada(claro), nada, "a.bin", SecretOraculo.RawKey(clave.copyOf()), de) },
            { encryptStream(entrada(claro), nada, "a.bin", Secret.RawKey(clave.copyOf()), alg) },
        )
        comparar(
            "$alg, abrir", CIEN_MB, 5,
            { decryptStreamOraculo(entrada(sellado), nada, SecretOraculo.RawKey(clave.copyOf())) },
            { decryptStream(entrada(sellado), nada, Secret.RawKey(clave.copyOf())) },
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
    calentarElAesDeLaJvm()
    comparar("guardar", null, 9, { VaultCryptoOraculo.write(deLa212, nueva.dek, datosDeLa212) }, { VaultCrypto.write(archivo, nueva.dek, datos) })
    comparar("leer", null, 9, { VaultCryptoOraculo.read(deLa212, nueva.dek) }, { VaultCrypto.read(archivo, nueva.dek) })
}

// ---- boveda3: the starting point of part 3 (task 3.6, step 3)

/** Cold: processes for each side, one sample each. */
private const val MUESTRAS_DE_BOVEDA3 = 20

/** Hot (R94-4): clean processes for each side, how many may be run to get them, and the samples of each one. */
internal const val PROCESOS = 5
internal const val PROCESOS_COMO_MUCHO = 10
private const val MUESTRAS_EN_CALIENTE = 10

/** What is done with a vault, in the order of a day's use, so that in a new process each one is the first of its kind. */
private val PASOS = listOf("abrir", "guardar", "ordenar, con el índice de la primera búsqueda", "buscar")

/** What somebody would type: a whole word, a beginning, two words, one with a typo and one that is not there. */
private val BUSQUEDAS = listOf("correo", "ban", "tienda 42", "ejenplo", "zzzz")

internal const val NO_CABE = "no cabe"
internal const val SIN_MEDIR = "sin medir"

/**
 * What to write in place of the figures of [cual], whose process ended with [error]: it does not fit, or its fault, which is kept and told again at
 * the end. Only the oracle's: one of the core that is not the heap ends the measurements in red, as in [comparar].
 */
internal fun sinMedir(cual: String, donde: String, error: String): String {
    if (faltaMonton(error)) return NO_CABE
    check(cual == "v2.1.2") { "$donde, $cual: $error" }
    fallosDelOraculo += "$donde: $error"
    println("  FALLO DEL ORÁCULO, SIN MEDIR: ${fallosDelOraculo.last()}")
    return SIN_MEDIR
}

private fun entradaInventada(i: Int) = VaultEntry(
    "$i", EntryType.LOGIN, "${listOf("Correo", "Banco", "Tienda", "Foro", "Árbol", "ñandú", "Única", "Éxito")[i % 8]} de ejemplo ${i * 7919 % 10_007}", username = "usuaria$i@example.org",
    password = "clave-inventada-$i", url = "https://www.sitio$i.example/entrar", notes = "nota inventada ".repeat(3), tags = listOf("etiqueta ${i % 20}"), createdAt = 1, updatedAt = 1L + i,
)

/** A size of the vault: the heap of the processes that are timed, in MiB, and the limit of each of the [PASOS], hot. */
internal class Tamano(val que: String, val monton: Int, val limites: List<Limite?>, val entradas: () -> List<VaultEntry>)

/** 1.10, or at most 1 ms more than the 2.1.2 (R94-5). «buscar» has no limit here. */
private val DE_R94 = Limite(1.10, 1.0).let { listOf(it, it, it, null) }

internal val TAMANOS = listOf(
    Tamano("100 entradas", 256, listOf(null, null, null, null)) { List(100, ::entradaInventada) },
    Tamano("1 000 entradas", 256, DE_R94) { List(1_000, ::entradaInventada) },
    Tamano("10 000 entradas", 256, DE_R94) { List(10_000, ::entradaInventada) },
    // The same vault as in «boveda», and its heap: neither side saves it with 256 MiB (R94-7).
    Tamano("24 MiB", 1024, Limite(1.25, 0.0).let { listOf(it, it, null, null) }) { List(6 * 1024) { VaultEntry("$it", EntryType.NOTE, "Nota $it", notes = "inventada ".repeat(400), createdAt = 1, updatedAt = 1) } },
)

internal fun mediana(ms: List<Double>) = ms.sorted().let { (it[(it.size - 1) / 2] + it[it.size / 2]) / 2 }
private fun p95(ms: List<Double>) = ms.sorted()[(ms.size * 95 + 99) / 100 - 1]

/** One process of one side, hot: whether it had too few clean samples of some step, and the milliseconds of each sample of each step. */
internal class Proceso(val ruido: Boolean, val pasos: List<List<Double>>)

/** What one side gives, hot. With [ruido] there were not enough clean processes, and these are all of them. */
internal class Lado(val procesos: List<Proceso>, val ruido: Boolean) {
    /** One step, as it is written: the median of the medians of its processes, the least and the most of them, and the percentile 95 of every sample. */
    fun texto(paso: Int): String {
        val muestras = procesos.map { it.pasos[paso] }
        val medianas = muestras.map(::mediana)
        return f("%.2f ms (medianas de %.2f a %.2f; p95 %.2f; %d procesos, n = %d)", mediana(medianas), medianas.min(), medianas.max(), p95(muestras.flatten()), muestras.size, muestras.sumOf { it.size })
    }
}

/**
 * [PROCESOS] clean processes for each of [cuales], by turns, so that what the machine does in those minutes falls on both. A noisy one is
 * repeated, up to [PROCESOS_COMO_MUCHO] for each side in all. Null for the one whose process gives no figures.
 */
internal fun porTurnos(cuales: List<String>, uno: (String) -> Proceso?): Map<String, Lado?> {
    val hechos = cuales.associateWith { mutableListOf<Proceso>() }
    val sinCifras = mutableSetOf<String>()
    fun faltan(cual: String) = cual !in sinCifras && hechos.getValue(cual).let { todos -> todos.count { !it.ruido } < PROCESOS && todos.size < PROCESOS_COMO_MUCHO }
    while (cuales.any(::faltan)) for (cual in cuales.filter(::faltan)) uno(cual)?.let { hechos.getValue(cual) += it } ?: sinCifras.add(cual)
    return cuales.associateWith { cual ->
        val limpios = hechos.getValue(cual).filterNot { it.ruido }
        if (cual in sinCifras) null else if (limpios.size < PROCESOS) Lado(hechos.getValue(cual), true) else Lado(limpios, false)
    }
}

/** One step, hot: the figure of each side is the median of the medians of its processes (R94-4). */
internal class Fila(private val deLa212: Lado, private val deHoy: Lado, private val paso: Int) {
    val ruido = deLa212.ruido || deHoy.ruido
    val viejo = mediana(deLa212.procesos.map { mediana(it.pasos[paso]) })
    val nuevo = mediana(deHoy.procesos.map { mediana(it.pasos[paso]) })

    override fun toString() = "v2.1.2: ${deLa212.texto(paso)} | hoy: ${deHoy.texto(paso)} | hoy / v2.1.2: ${f("%.2f, %+.2f ms", nuevo / viejo, nuevo - viejo)}${if (ruido) " CON RUIDO" else ""}"
}

/** Kept with [veces] times the 2.1.2 or with [ms] more than it: only passing both is passing it. */
internal class Limite(val veces: Double, val ms: Double) {
    fun sePasa(fila: Fila) = fila.nuevo > fila.viejo * veces && fila.nuevo > fila.viejo + ms

    override fun toString() = f("%.2f", veces) + if (ms > 0) f(" o %.0f ms más", ms) else ""
}

/** Measures every step and, if a row passes its limit, once more: the first and the second, or null if there was no need. */
internal fun hastaDosVeces(limites: List<Limite?>, medir: () -> List<Fila?>): Pair<List<Fila?>, List<Fila?>?> {
    val primera = medir()
    val otraVez = primera.zip(limites).any { (fila, limite) -> fila != null && limite != null && !fila.ruido && limite.sePasa(fila) }
    return primera to if (otraVez) medir() else null
}

/** A limit counts only if it is passed in the two measurements, and a noisy row does not decide (R94-4). */
internal fun veredicto(limite: Limite, primera: Fila, segunda: Fila?) = when {
    primera.ruido -> "CON RUIDO, no decide"
    !limite.sePasa(primera) -> "cumple"
    segunda == null || segunda.ruido -> "se pasa en la primera y la segunda NO DECIDE"
    limite.sePasa(segunda) -> "SE PASA LAS DOS VECES"
    else -> "cumple: solo se pasa en la primera"
}

/**
 * Today's app against the v2.1.2, each in processes of its own with 256 MiB of heap: a fixed reference to compare 3.0 with, not the heap of
 * any phone; 24 MiB of entries, with 1 GiB. What does not fit in it is said, and the smallest heap of each one, with the resident memory with that heap.
 * Cold is the first time in a new process, one process for each sample; hot, after 3 s of the same step, [PROCESOS] processes for each side, and it is the one
 * with limits (R94). Passing one twice is written, and it is for whoever reads it: it does not end in red. No Argon2id: the open key.
 * In «bloqueo», whose two sides are two programs, the second measurement of a limit that is passed is run by hand.
 */
private fun boveda3(tamanos: List<Tamano> = TAMANOS) {
    println("\n## La bóveda abierta, hoy y en la v2.1.2. En frío, $MUESTRAS_DE_BOVEDA3 procesos (mediana, de menos a más y percentil 95); en caliente, $PROCESOS procesos por lado de $MUESTRAS_EN_CALIENTE muestras (mediana de sus medianas, la menor y la mayor, y percentil 95 de todas)")
    val carpeta = java.nio.file.Files.createTempDirectory("medidas").toFile()
    try {
        for (tamano in tamanos) {
            val que = tamano.que
            val nueva = VaultCrypto.createWithData("una maestra inventada".toCharArray(), 1, KdfParams(1024, 1, 1))
            val texto = VaultCrypto.encodeFile(VaultCrypto.write(nueva.file, nueva.dek, nueva.data.copy(entries = tamano.entradas())))
            File(carpeta, "vault").writeText(texto)
            File(carpeta, "dek").writeBytes(nueva.dek)
            println("\n### $que (${f("%.1f", texto.length / 1e6)} MB en el disco), montón de ${tamano.monton} MiB")
            val cuales = listOf("v2.1.2", "nucleo")
            // The ones without figures, because they do not fit in the heap or the oracle fails, and what is written instead: the other one is measured.
            val noCabe = mutableMapOf<String, String>()
            fun conLaReferencia(cual: String, modo: String): String? = hijo(tamano.monton, "hijo-boveda3", cual, carpeta.path, modo)?.trim() ?: run {
                noCabe[cual] = sinMedir(cual, "$que, $modo", errorDelHijo)
                if (noCabe[cual] == NO_CABE) println("$cual, $modo: NO CABE en ${tamano.monton} MiB ($errorDelHijo)")
                null
            }
            // By turns, so what the machine does in those minutes falls on both.
            val frias = cuales.associateWith { mutableListOf<List<Double>>() }
            val sucias = cuales.associateWith { mutableListOf<List<Double>>() }
            fun faltan(cual: String) = cual !in noCabe && frias.getValue(cual).size < MUESTRAS_DE_BOVEDA3 && sucias.getValue(cual).size < 2 * MUESTRAS_DE_BOVEDA3
            while (cuales.any(::faltan)) for (cual in cuales.filter(::faltan)) {
                val una = conLaReferencia(cual, "frio")?.split(' ')?.map { it.toDouble() } ?: continue
                (if (una[0] <= 0.02) frias else sucias).getValue(cual) += una.drop(1)
            }
            fun di(cual: String, ms: List<Double>?) = ms?.sorted()?.let { f("%.2f ms (%.2f a %.2f; p95 %.2f; n = %d)", mediana(it), it.first(), it.last(), p95(it), it.size) } ?: noCabe[cual]
            fun fila(paso: String, viejo: List<Double>?, nuevo: List<Double>?, ruido: Boolean) = println(
                "$paso | v2.1.2: ${di("v2.1.2", viejo)} | hoy: ${di("nucleo", nuevo)} | hoy / v2.1.2: ${if (viejo == null || nuevo == null) "sin comparar" else f("%.2f", mediana(nuevo) / mediana(viejo))}${if (ruido) " CON RUIDO" else ""}",
            )
            val conRuido = cuales.any { it !in noCabe && frias.getValue(it).size < MUESTRAS_DE_BOVEDA3 }
            val enFrio = cuales.associateWith { c -> if (c in noCabe) null else frias.getValue(c).let { if (it.size < MUESTRAS_DE_BOVEDA3) it + sucias.getValue(c) else it } }
            PASOS.forEachIndexed { i, paso -> cuales.map { c -> enFrio[c]?.map { it[i] } }.let { (viejo, nuevo) -> fila("en frío, $paso", viejo, nuevo, conRuido) } }
            val (primera, segunda) = hastaDosVeces(tamano.limites) {
                val lados = porTurnos(cuales) { c ->
                    if (c in noCabe) null else conLaReferencia(c, "caliente")?.lines()?.map { l -> l.split(' ').map { it.toDouble() } }?.let { pasos -> Proceso(pasos.any { it[0] > 0 }, pasos.map { it.drop(1) }) }
                }
                val (viejo, nuevo) = cuales.map { lados[it] }
                if (viejo != null && nuevo != null) return@hastaDosVeces PASOS.indices.map { Fila(viejo, nuevo, it) }
                // The one that has figures is written too.
                PASOS.forEachIndexed { i, paso -> println("en caliente, $paso | v2.1.2: ${viejo?.texto(i) ?: noCabe["v2.1.2"]} | hoy: ${nuevo?.texto(i) ?: noCabe["nucleo"]} | hoy / v2.1.2: sin comparar") }
                PASOS.map { null }
            }
            PASOS.forEachIndexed { i, paso ->
                val fila = primera[i] ?: return@forEachIndexed
                println("en caliente, $paso | $fila")
                if (segunda != null) println("  segunda medida | ${segunda[i] ?: "sin comparar"}")
                tamano.limites[i]?.let { println("  límite de $it: ${veredicto(it, fila, segunda?.get(i))}") }
            }
            for ((i, m) in listOf("el pico del montón de Java, con su basura", "la memoria residente máxima, Java y nativa").withIndex()) {
                val (viejo, nuevo) = cuales.map { c -> enFrio[c]?.map { it[PASOS.size + i] }?.sorted()?.let { f("%.1f MiB (%.1f a %.1f)", mediana(it), it.first(), it.last()) } ?: noCabe[c] }
                println("en frío, todo seguido, $m | v2.1.2: $viejo | hoy: $nuevo")
            }
            // The smallest heap with which it ends, and why the one just below does not: above 256 MiB too, up to 4 GiB.
            buscar@ for (cual in cuales) {
                var falla = false
                // The resident memory of the last one that fits, which is the smallest: with more heap it would count garbage (R94-7).
                var residente = 0.0
                fun cabe(mib: Int) = (hijo(mib, "hijo-boveda3", cual, carpeta.path, "frio")?.also { residente = it.trim().substringAfterLast(' ').toDouble() } != null).also { if (!it) falla = sinMedir(cual, "$que, $mib MiB", errorDelHijo) == SIN_MEDIR }
                var no = 1
                var si = 256
                var porQue = ""
                while (!cabe(si)) {
                    if (falla) continue@buscar
                    porQue = errorDelHijo
                    no = si
                    si *= 2
                    check(si <= 4096) { "$que, $cual: it does not fit in 4 GiB: $porQue" }
                }
                while (si - no > 1) ((si + no) / 2).let { if (cabe(it)) si = it else { if (falla) continue@buscar; no = it; porQue = errorDelHijo } }
                println("montón mínimo para todo seguido | ${if (cual == "nucleo") "hoy" else cual}: $si MiB, con ${f("%.1f", residente)} MiB de memoria residente máxima | con $no: ${porQue.ifEmpty { "sin probar" }}")
            }
        }
    } finally {
        carpeta.deleteRecursively()
    }
}

/** The [PASOS], each on what the one before left. Opening lets go first of the vault that was open, as locking does. */
private class BovedaDeHoy(private val texto: String, private val dek: ByteArray) {
    private var abierta: Pair<VaultFile, VaultData>? = null
    private var indice: SearchIndex? = null
    private var vez = 0
    val pasos = listOf<() -> Unit>(
        {
            abierta = null
            indice = null
            abierta = VaultCrypto.decodeFile(texto).let { it to VaultCrypto.read(it, dek) }
        },
        { abierta!!.let { (archivo, datos) -> check(VaultCrypto.encodeFile(VaultCrypto.write(archivo, dek, datos)).isNotEmpty()) } },
        {
            val datos = abierta!!.second
            indice = SearchIndex.build(datos.entries, datos.folders)
            check(datos.entries.query(EntryFilter(), datos, 1, { false }, index = indice).size == datos.entries.size)
        },
        { abierta!!.second.let { it.entries.query(EntryFilter(text = BUSQUEDAS[vez++ % BUSQUEDAS.size]), it, 1, { false }, index = indice!!) }; Unit },
    )
}

private class BovedaDeLa212(private val texto: String, private val dek: ByteArray) {
    private var abierta: Pair<VaultFileOraculo, VaultDataOraculo>? = null
    private var indice: SearchIndexOraculo? = null
    private var vez = 0
    val pasos = listOf<() -> Unit>(
        {
            abierta = null
            indice = null
            abierta = VaultCryptoOraculo.decodeFile(texto).let { it to VaultCryptoOraculo.read(it, dek) }
        },
        { abierta!!.let { (archivo, datos) -> check(VaultCryptoOraculo.encodeFile(VaultCryptoOraculo.write(archivo, dek, datos)).isNotEmpty()) } },
        {
            val datos = abierta!!.second
            indice = SearchIndexOraculo.build(datos.entries, datos.folders)
            check(datos.entries.queryOraculo(EntryFilterOraculo(), datos, 1, { false }, index = indice).size == datos.entries.size)
        },
        { abierta!!.second.let { it.entries.queryOraculo(EntryFilterOraculo(text = BUSQUEDAS[vez++ % BUSQUEDAS.size]), it, 1, { false }, index = indice!!) }; Unit },
    )
}

/**
 * Cold: one line, the share of the time without a processor, the milliseconds of each step, the most Java heap used and the most resident
 * memory, in MiB. Hot, with the JVM's AES compiled first in both: a line for each step, 1 if there were too few clean samples or 0, and the milliseconds of each sample.
 */
private fun hijoBoveda3(cual: String, carpeta: String, modo: String) {
    // The 2.1.2 does not carry the core: its memory and its times are without it. Today's process loads it before the clock starts, as the app does
    // on starting; the section «carga» says what that takes.
    if (cual != "v2.1.2") check(Nucleo.cargar())
    val texto = File(carpeta, "vault").readText()
    val dek = File(carpeta, "dek").readBytes()
    val pasos = if (cual == "v2.1.2") BovedaDeLa212(texto, dek).pasos else BovedaDeHoy(texto, dek).pasos
    // Which one did not fit goes with the error.
    fun haz(i: Int) = try {
        pasos[i]()
    } catch (e: Throwable) {
        System.err.print("en «${PASOS[i]}»: ")
        throw e
    }
    if (modo == "caliente") {
        // The same in both. Its code is the oracle's: if it fails in today's process, that is not a fault of the core, and the 2.1.2's tells it.
        try { calentarElAesDeLaJvm() } catch (e: Throwable) { if (cual == "v2.1.2") throw e }
        pasos.indices.forEach(::haz)
        for (paso in pasos) medir(MUESTRAS_EN_CALIENTE, paso).let { m -> println((listOf(if (m.conRuido) 1 else 0) + m.segundos.map { it * 1e3 }).joinToString(" ")) }
        return
    }
    val sinCpu = espera()
    val ms = pasos.indices.map { i -> System.nanoTime().let { t -> haz(i); (System.nanoTime() - t) / 1e6 } }
    val parado = (espera() - sinCpu) / 1e6 / ms.sum()
    val monton = ManagementFactory.getMemoryPoolMXBeans().filter { it.type == MemoryType.HEAP }.sumOf { it.peakUsage.used } / MIB.toDouble()
    val residente = File("/proc/self/status").readLines().first { it.startsWith("VmHWM") }.filter { it.isDigit() }.toLong() / 1024.0
    println((listOf(parado) + ms + monton + residente).joinToString(" "))
}

/** Runs each block at once, on the caller's thread; the one number [en] since it was set, right after calling [antes]. */
private class AlMomento : CoroutineDispatcher() {
    var en = 0
    var antes = {}

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        if (en > 0 && --en == 0) antes()
        block.run()
    }
}

/** The JSON of `boveda_de_24_mib` of `medidas.rs`, byte by byte. */
private fun bovedaDe24MiB(notas: Int): String {
    val json = StringBuilder("""{"entries":[""")
    val texto = "x".repeat(notas)
    for (i in generateSequence(0) { it + 1 }) {
        val una = """{"id":"e$i","type":"NOTE","title":"t$i","notes":"$texto","createdAt":1,"updatedAt":1}"""
        if (json.length + una.length > 24 * MIB - 1024) break
        if (i > 0) json.append(',')
        json.append(una)
    }
    return json.append("""],"vaultTag":"00112233445566778899aabbccddeeff"}""").toString()
}

private const val MAESTRA = "aaaa"
private val costeNormal = KdfParamsOraculo(64 * 1024, 3, 1)

/** `sellada` of `medidas.rs`: the vault's file with [json], under [clave] and [MAESTRA]. */
private fun sellada(json: String): String {
    fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)
    val sal = ByteArray(16) { 3 }
    val f = VaultFileOraculo(
        VaultFileOraculo.FORMAT, 4, VaultKdfOraculo(costeNormal.memoryKiB, costeNormal.iterations, costeNormal.parallelism),
        salt = b64(sal), wrappedKey = "", data = "", masterCheckedAt = 1, revision = 5,
    )
    fun sella(con: ByteArray, n: Byte, aad: ByteArray, claro: ByteArray) =
        ByteArray(12) { n }.let { b64(it + aeadOraculo(AeadOraculo.AES_256_GCM, true, con, it, aad, claro)) }
    val kek = argon2idOraculo(MAESTRA.toCharArray(), sal, costeNormal, use = PasswordUseOraculo.NEW)
    return VaultCryptoOraculo.encodeFile(f.copy(wrappedKey = sella(kek, 4, keyAadOraculo(f, 4), clave), data = sella(clave, 5, dataAadOraculo(f, 4), json.toByteArray())))
}

/**
 * From `lock()` to `key.fill(0)` in v2.1.2, with the lock right at the start of each operation, as `medir_bloqueo` of `medidas.rs`: the same two
 * JSON and the same cost, the median of 20. Neither side writes to the disk. The end is the call that would write the
 * file: the oracle wipes the key after it. What comes in between is left out: a counter or, on opening, putting the file's date back.
 */
private fun bloqueo() {
    println("\n## Del bloqueo a la clave borrada, en la v2.1.2 (el núcleo: cargo bench --locked --bench medidas -- bloqueo)")
    calentarElAesDeLaJvm()
    for ((que, notas) in listOf("entradas de 60 KB" to 60_000, "entradas de 1 KB" to 1_000)) {
        val carpeta = Files.createTempDirectory("medidas").toFile()
        try {
            val json = bovedaDe24MiB(notas)
            println("bloqueo, $que: ${json.length} bytes de JSON")
            bloqueo(carpeta, sellada(json))
        } finally {
            carpeta.deleteRecursively()
        }
    }
}

private fun bloqueo(carpeta: File, sellada: String) {
    val conBoveda = File(carpeta, "vault.json").apply { writeText(sellada) }
    val sinBoveda = File(carpeta, "nada/vault.json").apply { parentFile.mkdirs() }

    /** One lock: at the block number [en] of [hace] or, with 0, when the store asks for the mark of the clock. */
    fun uno(archivo: File, abierta: Boolean, en: Int, hace: suspend (VaultStoreOraculo) -> Unit): Double {
        var bloquea: (() -> Unit)? = null
        var empieza = 0L
        var fin = 0L
        val hilo = AlMomento()
        val tienda = VaultStoreOraculo(
            archivo, Dispatchers.Unconfined, hilo, now = { 9 }, kdf = { costeNormal }, idleLockMs = { 0 }, keptOpen = { false },
            clockHighWater = { bloquea?.invoke(); 9 }, trashClockMark = { 9 }, elapsed = { 0 }, writeFile = { _, _ -> fin = System.nanoTime() },
        )
        runBlocking {
            tienda.load()
            if (abierta) {
                tienda.unlockWithKey(clave.copyOf())
                check(tienda.state.value is VaultStateOraculo.Unlocked)
            }
            System.gc()
            fin = 0
            val alBloquear = {
                bloquea = null
                empieza = System.nanoTime()
                tienda.lock()
            }
            if (en == 0) bloquea = alBloquear
            hilo.antes = alBloquear
            hilo.en = en
            hace(tienda)
        }
        check(empieza in 1..<fin && tienda.state.value is VaultStateOraculo.Locked) { "the lock did not come in the middle" }
        return (fin - empieza) / 1e9
    }

    fun mide(que: String, archivo: File, abierta: Boolean, en: Int, hace: suspend (VaultStoreOraculo) -> Unit) =
        println("  $que: clave borrada, ${medirLoQueDice(20) { uno(archivo, abierta, en, hace) }.texto()}")

    val otra = VaultEntryOraculo("e7", EntryTypeOraculo.NOTE, "t7", notes = "otra", createdAt = 1, updatedAt = 2)
    mide("guardar una", conBoveda, true, 1) { check(it.upsert(otra)) }
    println("  reemplazar los datos: no existe en la v2.1.2, y se compara con guardar una")
    mide("otra maestra", conBoveda, true, 1) { check(it.changeMaster(MAESTRA.toCharArray())) }
    mide("crear (vacía)", sinBoveda, false, 1) { it.create(MAESTRA.toCharArray()) }
    // The first block, once the bytes are read: the core gets them read.
    val bytes = sellada.toByteArray()
    mide("importar", sinBoveda, false, 1) { it.importReplace(bytes.inputStream(), MAESTRA.toCharArray(), newTag = true) }
    // Opening, just before decrypting: with the master, once its key is derived; with the fingerprint's, when its clock is looked at.
    mide("abrir con la maestra", conBoveda, false, 2) { it.unlock(MAESTRA.toCharArray()) }
    mide("abrir con la huella", conBoveda, false, 0) { it.unlockWithKey(clave.copyOf()) }
}

/** The public key: opening an identity, a signed message of 1 KB and a signed file of 100 MB, in memory. */
private fun contactos() {
    println("\n## La clave pública, con firma. Los mensajes y las identidades, de 100 en 100")
    val (yo, viejo) = ByteArray(32) { 1 }.let { Identity(it) to IdentityOraculo(it) }
    val tarjeta = Card(yo.edPublic, yo.kemPublic, "Inventado")
    val tarjetaVieja = CardOraculo(viejo.edPublic, viejo.kemPublic, "Inventado")
    fun cien(que: String, viejo: () -> Unit, nuevo: () -> Unit) = comparar(que, null, 9, { repeat(100) { viejo() } }, { repeat(100) { nuevo() } })
    val semilla = ByteArray(32) { 2 }
    cien("abrir y cerrar una identidad, con sus públicas", { IdentityOraculo(semilla).use { it.kemPublic } }, { Identity(semilla).use { it.kemPublic } })
    val texto = "Un texto inventado para medir. ".repeat(33)
    val mensaje = encryptMessage(texto, tarjeta, yo)
    check(decryptMessageOraculo(mensaje, viejo).text == texto)
    cien("un mensaje de 1 KB, cifrar", { encryptMessageOraculo(texto, tarjetaVieja, viejo) }, { encryptMessage(texto, tarjeta, yo) })
    cien("un mensaje de 1 KB, abrir", { check(decryptMessageOraculo(mensaje, viejo).text == texto) }, { check(decryptMessage(mensaje, yo).text == texto) })
    val claro = datos(CIEN_MB)
    val nada = OutputStream.nullOutputStream()
    val sellado = ByteArrayOutputStream(CIEN_MB + MIB).also { encryptFileFor(claro.inputStream(), it, "a.bin", tarjeta, yo) }.toByteArray()
    calentarElAesDeLaJvm()
    comparar(
        "un archivo de 100 MB, cifrar", CIEN_MB, 5,
        { encryptFileForOraculo(claro.inputStream(), nada, "a.bin", tarjetaVieja, viejo) },
        { encryptFileFor(claro.inputStream(), nada, "a.bin", tarjeta, yo) },
    )
    comparar(
        "un archivo de 100 MB, abrir", CIEN_MB, 5,
        { decryptFileForOraculo(sellado.inputStream(), nada, viejo) },
        { decryptFileFor(sellado.inputStream(), nada, yo) },
    )
}

private const val DIAGNOSTICO_S = 24

/**
 * Why the oracle rejected, in the CI's arm64, a message it had just opened (tarea-2.14-informe.md): the same message, over
 * and over, in new processes, with other options of the JVM. One line for each process, with how many times each failed.
 * A failure of the core, or a process that ends badly, ends this one: red.
 */
private fun diagnostico() {
    println("\n## Diagnóstico: el mismo mensaje muchas veces, con el oráculo y con el núcleo (cada línea, un proceso nuevo)")
    val variantes = List(5) { emptyList<String>() } + List(2) { listOf("-XX:UseSVE=0") } + List(2) { listOf("-XX:-UseSuperWord") } +
        List(2) { listOf("-XX:TieredStopAtLevel=1") } + listOf(listOf("-Xint"))
    for (opciones in variantes) {
        val p = ProcessBuilder(
            listOf(File(System.getProperty("java.home"), "bin/java").path, "-Xmx1g", "-XX:+IgnoreUnrecognizedVMOptions") + opciones + listOf(
                "-Djava.library.path=${System.getProperty("java.library.path")}", "-Dstdout.encoding=UTF-8", "-cp", System.getProperty("java.class.path"),
                "app.seguridad.medidas.MedidasKt", "hijo-diagnostico",
            ),
        ).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        val salida = p.inputStream.bufferedReader().readText().trim()
        val fin = p.waitFor()
        println("${opciones.joinToString(" ").ifEmpty { "de siempre" }}: $salida")
        check(fin == 0) { "the process of the diagnosis ended with $fin: a failure of the core, or of the JVM" }
    }
}

private class Cuenta(val que: String) {
    var n = 0
    var mal = 0
    var primero = -1
    var como = ""

    /** [bien] over and over for [segundos]; an exception counts as a failure. */
    fun durante(segundos: Double, bien: () -> Boolean) = apply {
        val t = System.nanoTime()
        while (System.nanoTime() - t < segundos * 1e9) {
            val r = try { if (bien()) null else "da otro resultado" } catch (e: Exception) { e.toString() }
            if (r != null) {
                if (mal++ == 0) { primero = n; como = r }
            }
            n++
        }
    }

    override fun toString() = "$que $mal de $n" + if (mal == 0) "" else " (la primera, en la vuelta $primero: $como)"
}

private fun hijoDiagnostico() {
    check(Nucleo.cargar())
    val (yo, viejo) = ByteArray(32) { 1 }.let { Identity(it) to IdentityOraculo(it) }
    val tarjeta = Card(yo.edPublic, yo.kemPublic, "Inventado")
    val tarjetaVieja = CardOraculo(viejo.edPublic, viejo.kemPublic, "Inventado")
    val texto = "Un texto inventado para medir. ".repeat(33)
    val mensaje = encryptMessage(texto, tarjeta, yo)
    val datos = datos(3 * 1024)
    val firma = yo.sign("medidas", datos)
    // The arbiter is neither of them: the JVM's own SHA-512.
    val resumen = java.security.MessageDigest.getInstance("SHA-512").digest(datos)
    val s = DIAGNOSTICO_S / 12.0
    // The same order as in «contactos», which is what the JVM's compiler had seen when it failed.
    val identidades = Cuenta("abrir identidad").durante(s) { IdentityOraculo(ByteArray(32) { 1 }).use { it.kemPublic.contentEquals(yo.kemPublic) && it.edPublic.contentEquals(yo.edPublic) } }
    val cifrar = Cuenta("cifrar").durante(s) { encryptMessageOraculo(texto, tarjetaVieja, viejo).isNotEmpty() }
    val abrir = Cuenta("abrir").durante(5 * s) { decryptMessageOraculo(mensaje, viejo).text == texto }
    val firmar = Cuenta("firmar").durante(s) { viejo.sign("medidas", datos).contentEquals(firma) }
    val verificar = Cuenta("verificar").durante(2 * s) { verifyOraculo(viejo.edPublic, "medidas", datos, firma) }
    val sha = Cuenta("SHA-512").durante(s) { ByteArray(64).also { r -> SHA512Digest().run { update(datos, 0, datos.size); doFinal(r, 0) } }.contentEquals(resumen) }
    val nucleo = Cuenta("abrir").durante(s) { decryptMessage(mensaje, yo).text == texto }
    println("fallos del oráculo: ${listOf(identidades, cifrar, abrir, firmar, verificar, sha).joinToString("; ")} | del núcleo: $nucleo")
    if (nucleo.mal > 0) exitProcess(1)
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
        var no = 1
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

/** Those that change a measurement, wherever they come from (`_JAVA_OPTIONS` too): `-XX:` and the heap's. Never a `-D`: it may hold the proxy's. */
private fun opcionesDeLaJvm() = ManagementFactory.getRuntimeMXBean().inputArguments.filter { Regex("-XX:.*|-Xm[nsx].*").matches(it) }

fun main(args: Array<String>) {
    when (args.firstOrNull()) {
        "hijo-carga" -> {
            val t = System.nanoTime()
            check(Nucleo.cargar())
            println(System.nanoTime() - t)
            return
        }
        "hijo-diagnostico" -> return hijoDiagnostico()
        "hijo-memoria", "hijo-boveda3" -> {
            try {
                if (args[0] == "hijo-boveda3") hijoBoveda3(args[1], args[2], args[3]) else hijoMemoria(args[1], args[2], args[3], args[4].toInt())
            } catch (e: Throwable) {
                // The parent keeps it ([errorDelHijo]): without it, a lack of heap and a fault are the same.
                System.err.println(generateSequence(e) { it.cause }.joinToString(" <- "))
                exitProcess(1)
            }
            return
        }
    }
    check(Nucleo.cargar()) { "the release .so of the core does not load: ${Nucleo.estado()}" }
    println("arquitectura: ${System.getProperty("os.arch")}; Java ${System.getProperty("java.version")}; montón ${Runtime.getRuntime().maxMemory() / MIB} MiB")
    println("opciones de la JVM: ${opcionesDeLaJvm().joinToString(" ").ifEmpty { "ninguna" }}")
    val secciones = mapOf("carga" to ::carga, "argon2" to ::argon2, "puente" to ::puente, "archivo" to ::archivo, "boveda" to ::boveda, "boveda3" to { boveda3() }, "boveda3-24mib" to { boveda3(TAMANOS.takeLast(1)) }, "bloqueo" to { bloqueo() }, "contactos" to ::contactos, "diagnostico" to ::diagnostico, "memoria" to { memoria() }, "memoria-archivo" to ::memoriaDeArchivos)
    for (pedida in args) require(pedida in secciones) { "no such section: $pedida (${secciones.keys})" }
    for ((nombre, seccion) in secciones) if (nombre in args || (args.isEmpty() && nombre !in setOf("memoria-archivo", "boveda3-24mib") && (nombre != "diagnostico" || System.getProperty("os.arch") == "aarch64"))) {
        seccion()
        println("(carga de la máquina al acabar: ${File("/proc/loadavg").takeIf { it.isFile }?.readText()?.trim()})")
    }
    if (fallosDelOraculo.isNotEmpty()) println("\n## FALLOS DEL ORÁCULO: ${fallosDelOraculo.size}. Sus comparaciones están SIN MEDIR.\n${fallosDelOraculo.joinToString("\n")}")
}
