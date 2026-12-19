// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import app.seguridad.oraculo.crypto.decryptText
import app.seguridad.oraculo.vault.VaultCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * 3.0, part 0 (task 0.9, M-11): the oracle, the Kotlin core of v2.1.2 copied into the tests under
 * app.seguridad.oraculo by scripts/nucleo/copiar-oraculo.sh. It never changes, and it works on its own.
 */
class OraculoTest {
    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }
        .first { File(it, "nucleo/Cargo.toml").isFile }

    @Test
    fun elOraculoNoCambia() {
        val dir = File(repo, "app/src/test/java/app/seguridad/oraculo")
        val esperado = File(repo, "app/src/test/resources/oraculo.sha256").readLines().filter { it.isNotBlank() }
            .associate { it.substringAfter("  ") to it.substringBefore("  ") }
        val actual = dir.walk().filter { it.isFile }.associate {
            it.relativeTo(dir).invariantSeparatorsPath to
                MessageDigest.getInstance("SHA-256").digest(it.readBytes()).joinToString("") { b -> "%02x".format(b) }
        }
        assertTrue("the oracle has the files of v2.1.2", esperado.size > 100)
        assertEquals("the oracle is exactly what copiar-oraculo.sh wrote (never edited)", esperado.toSortedMap(), actual.toSortedMap())
    }

    @Test
    fun elOraculoAbreLosDatosDeSiempre() {
        // A vault written by 1.4.3 (seguridad-vault v3; app/src/test/resources/seguridad/README.txt).
        val text = javaClass.getResourceAsStream("/seguridad/vault-1.4.3.json")!!.use { it.readBytes() }.decodeToString()
        val file = VaultCrypto.decodeFile(text)
        val dek = VaultCrypto.unlock(file, "maestra-de-prueba-143".toCharArray())
        val data = VaultCrypto.read(file, dek)
        assertEquals(listOf("Foro de ejemplo", "Nota de prueba", "Correo de ejemplo", "Cartera de prueba"), data.entries.map { it.title })
        assertEquals("clave-actual-143", data.entries.first().password)

        // An SG1 text written by 1.3.0 (the same as DialectTest).
        val sg1 = "SG1:U0cBAQEBAAAEAAEBEBESExQVFhcYGRobHB0eHyAhIiMkJSYnKCkqK_qmjh65h-WTEM00aWiqe-9m-PXydQpOv71GhobYWRiWzyze8aXraqbT" +
            "73icGvfiR8zB6oYTLQ1ZCC3NALJN8mKNbGTmQw"
        assertEquals("Texto de Clavero 1.3.0: ñ, € y 🔐\nsegunda línea", decryptText(sg1, "contraseña de prueba".toCharArray()))
    }
}
