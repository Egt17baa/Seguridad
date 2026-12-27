// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.pruebaabort

import app.seguridad.vault.BackupReader
import app.seguridad.vault.VaultFile
import app.seguridad.vault.writeBackup
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileDescriptor
import java.io.FileOutputStream
import java.io.OutputStream
import kotlin.random.Random

// 3.0, part 3, R81: a copy with files written on Android 13 came out broken, because of its Deflater, and no test of the JVM could see it.
// So the app's own writer and reader go there and back on ART, with invented data and without the core.

internal const val COPIAS_BIEN = "Las copias con adjuntos vuelven iguales."
internal const val COPIAS_MAL = "Las copias con adjuntos no vuelven iguales: "

/** In a process of its own, with ART and nothing else, as [PuenteSolo]; fa0-10.sh starts it with a folder for its files. */
internal object CopiaIdaYVuelta {
    @JvmStatic
    fun main(args: Array<String>) {
        FileOutputStream(FileDescriptor.out).write("${copiaIdaYVuelta(File(args[0]))}\n".toByteArray())
    }
}

/** The one of 512 is the smallest that broke; the vault files, one shorter and one longer than the buffer of ZipOutputStream. */
private val ADJUNTOS = listOf(100, 512, 4_613, 300_000)
private val BOVEDAS = listOf(200, 5_759)

/** Each file by itself, and the four together with each of them first: they go by their id. [escribir] is only for the test. */
internal fun copiaIdaYVuelta(
    carpeta: File,
    escribir: (OutputStream, String, Map<String, File>) -> Unit = { out, boveda, adjuntos -> writeBackup(out, boveda, adjuntos, vaultVersion = VaultFile.VERSION) },
): String {
    val azar = Random(81)
    val juntos = ADJUNTOS.map { primero -> listOf(primero) + (ADJUNTOS - primero) }
    val mal = mutableListOf<String>()
    var casos = 0
    for (largo in BOVEDAS) for (tamanos in ADJUNTOS.map { listOf(it) } + juntos) {
        val boveda = String(CharArray(largo) { ('0'..'z').random(azar) })
        val ida = File(carpeta, "ida").apply { mkdirs() }
        val vuelta = File(carpeta, "vuelta").apply { mkdirs() }
        val adjuntos = tamanos.withIndex().associate { (i, n) ->
            val id = "%032x".format(i + 1)
            id to File(ida, id).apply { writeBytes(azar.nextBytes(n)) }
        }
        val dice = try {
            val copia = ByteArrayOutputStream().also { escribir(it, boveda, adjuntos) }.toByteArray()
            val leida = BackupReader().read(ByteArrayInputStream(copia), vuelta)
            when {
                leida.vaultJson != boveda -> "otra bóveda"
                leida.attachments.keys != adjuntos.keys -> "otros adjuntos"
                leida.attachments.any { (id, f) -> !f.readBytes().contentEquals(adjuntos.getValue(id).readBytes()) } -> "otro contenido"
                else -> null
            }
        } catch (e: Exception) {
            e.javaClass.simpleName
        }
        casos++
        if (dice != null) mal += "bóveda de $largo y ${tamanos.joinToString(" y ")}, $dice"
        carpeta.listFiles().orEmpty().forEach { it.deleteRecursively() }
    }
    return if (mal.isEmpty()) COPIAS_BIEN else "$COPIAS_MAL${mal.size} de $casos. La primera, ${mal.first()}."
}
