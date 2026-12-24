// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** 3.0, part 0 bis: scripts/comprobar-dex.sh against made-up APKs (H-7 of the review of task 0b.5): what it cannot see, it says. */
class ComprobarDexTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val repo = generateSequence(File(".").absoluteFile) { it.parentFile }.first { File(it, "scripts/comprobar-dex.sh").isFile }
    private val nucleo = "Lapp/seguridad/nucleo/NucleoNativo;"
    private val variante = "Lapp/seguridad/pruebacampo/Vista;"
    private fun r8(id: String) = "~~R8{\"backend\":\"dex\",\"pg-map-id\":\"$id\",\"version\":\"9\"}"
    private fun mapa(id: String, mas: String = "") = "# pg_map_id: $id\napp.seguridad.nucleo.NucleoNativo -> app.seguridad.nucleo.NucleoNativo:\n$mas"

    private fun comprueba(dex: List<String>, mapa: String? = null): Pair<Int, String> {
        val apk = File(tmp.root, "app.apk")
        ZipOutputStream(apk.outputStream()).use { z ->
            dex.forEachIndexed { i, s ->
                z.putNextEntry(ZipEntry(if (i == 0) "classes.dex" else "classes${i + 1}.dex"))
                z.write(byteArrayOf(0, 1) + s.toByteArray() + 0)
            }
        }
        val args = listOf("bash", "scripts/comprobar-dex.sh", apk.path) + listOfNotNull(mapa?.let { m -> File(tmp.root, "mapping.txt").also { it.writeText(m) }.path })
        val out = File(tmp.root, "out.txt")
        val p = ProcessBuilder(args).directory(repo).redirectErrorStream(true).redirectOutput(out).start()
        assertTrue(p.waitFor(60, TimeUnit.SECONDS))
        return p.exitValue() to out.readText()
    }

    private fun da(salida: Int, texto: String, r: Pair<Int, String>) {
        assertEquals(r.second, salida, r.first)
        assertTrue(r.second, texto in r.second)
    }

    @Test
    fun veElCodigoDeLaVariante() {
        da(1, "lleva código de la variante de prueba pruebaCampo", comprueba(listOf(nucleo, variante)))
        da(1, "lleva código de la variante de prueba pruebaCampo", comprueba(listOf(nucleo + r8("ab12")), mapa("ab12", "app.seguridad.pruebacampo.Vista -> a.b:\n")))
        // 3.0, part 3, task 3.4: the same for the variant that reads its own memory.
        da(1, "lleva código de la variante de prueba canario", comprueba(listOf(nucleo, "Lapp/seguridad/canario/NucleoCanario;")))
        da(1, "lleva código de la variante de prueba canario", comprueba(listOf(nucleo + r8("ab12")), mapa("ab12", "app.seguridad.canario.Recorrido -> a.b:\n")))
        da(0, "OK", comprueba(listOf(nucleo + r8("ab12")), mapa("ab12")))
        da(0, "OK", comprueba(listOf(nucleo)))
        da(2, "no se ha podido leer", comprueba(listOf("nada")))
    }

    @Test
    fun conR8PideSuMapping() {
        da(2, "sin su mapping.txt", comprueba(listOf(nucleo + r8("ab12"))))
        da(2, "no es el de este APK", comprueba(listOf(nucleo + r8("ab12")), mapa("ab13")))
        da(2, "no es el de este APK", comprueba(listOf(nucleo + r8("ab12")), "app.seguridad.nucleo.NucleoNativo -> x:\n"))
        da(2, "no es el de este APK", comprueba(listOf(nucleo), mapa("ab12")))
        da(2, "no es el de este APK", comprueba(listOf(nucleo + r8("ab12"), r8("ab13")), mapa("ab12")))
    }
}
