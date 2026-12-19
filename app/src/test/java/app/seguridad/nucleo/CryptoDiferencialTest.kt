// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import app.seguridad.crypto.Aead
import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.KdfParams
import app.seguridad.crypto.Secret
import app.seguridad.crypto.decryptStream
import app.seguridad.crypto.decryptText
import app.seguridad.crypto.encryptStream
import app.seguridad.crypto.encryptText
import app.seguridad.crypto.pk.Identity
import app.seguridad.crypto.pk.cardBytes
import app.seguridad.crypto.pk.decryptFileFor
import app.seguridad.crypto.pk.encryptFileFor
import app.seguridad.crypto.pk.parseCard
import app.seguridad.crypto.sha1HexChars
import app.seguridad.vault.AttachmentStore
import app.seguridad.vault.EntryType
import app.seguridad.vault.VaultCrypto
import app.seguridad.vault.VaultEntry
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.SecureRandom
import kotlin.random.Random
import app.seguridad.oraculo.crypto.Aead as OAead
import app.seguridad.oraculo.crypto.CryptoFailure as OCryptoFailure
import app.seguridad.oraculo.crypto.KdfParams as OKdfParams
import app.seguridad.oraculo.crypto.Secret as OSecret
import app.seguridad.oraculo.crypto.decryptStream as oDecryptStream
import app.seguridad.oraculo.crypto.decryptText as oDecryptText
import app.seguridad.oraculo.crypto.encryptStream as oEncryptStream
import app.seguridad.oraculo.crypto.encryptText as oEncryptText
import app.seguridad.oraculo.crypto.pk.Identity as OIdentity
import app.seguridad.oraculo.crypto.pk.cardBytes as oCardBytes
import app.seguridad.oraculo.crypto.pk.decryptFileFor as oDecryptFileFor
import app.seguridad.oraculo.crypto.pk.encryptFileFor as oEncryptFileFor
import app.seguridad.oraculo.crypto.pk.parseCard as oParseCard
import app.seguridad.oraculo.crypto.sha1HexChars as oSha1HexChars
import app.seguridad.oraculo.vault.AttachmentStore as OAttachmentStore
import app.seguridad.oraculo.vault.EntryType as OEntryType
import app.seguridad.oraculo.vault.VaultCrypto as OVaultCrypto
import app.seguridad.oraculo.vault.VaultEntry as OVaultEntry

/**
 * 3.0, part 1, task 1.8: `crypto/` encrypts, derives and digests with the Rust core, and nothing of what it writes or
 * reads changes by a byte. The other side is always the oracle (app.seguridad.oraculo, the code of v2.1.2 with Bouncy
 * Castle and javax): each opens what the other wrote (vaults v4 with attachments, `SG1:` and `.sgenc` with every [Aead]
 * and with a raw key, the public-key file stream), and with the same seeded [SecureRandom] both write the same bytes.
 */
class CryptoDiferencialTest {
    companion object {
        @BeforeClass
        @JvmStatic
        fun cargar() {
            assertTrue("the linux .so of the core loads", Nucleo.cargar())
        }

        /** A cheap Argon2id, as the other tests (memory, passes and lanes inside checkSane's bounds). */
        private val FAST = KdfParams(1024, 1, 1)
        private val OFAST = OKdfParams(1024, 1, 1)
        private const val MAESTRA = "maestra de prueba ñ 😀"
        private const val AHORA = 1_800_000_000_000L
        private const val TEXTO = "Texto de prueba de Clavero: ñandú, 文字, 😀, y una línea\nmás."
    }

    @get:Rule val tmp = TemporaryFolder()

    /** A [SecureRandom] whose bytes follow a seed: the same seed gives the same bytes, so the same ciphertext. */
    private class Semilla(seed: Long) : SecureRandom() {
        private val r = Random(seed)

        override fun nextBytes(bytes: ByteArray) {
            r.nextBytes(bytes)
        }
    }

    private val adjuntoPequeno = "hola, adjunto".toByteArray()
    private val adjuntoGrande = ByteArray(70_000) { (it * 31 + 7).toByte() }

    private fun clave() = ByteArray(32) { (0x40 + it).toByte() }
    private fun secreto(enBruto: Boolean): Secret = if (enBruto) Secret.RawKey(clave()) else Secret.Password(MAESTRA.toCharArray())
    private fun oSecreto(enBruto: Boolean): OSecret = if (enBruto) OSecret.RawKey(clave()) else OSecret.Password(MAESTRA.toCharArray())

    /** A v4 vault written by the app (Rust), with two entries and two attachments; the text of its file and the folder. */
    private fun bovedaDeRust(random: SecureRandom = SecureRandom()): Pair<String, File> {
        val dir = tmp.newFolder()
        val (f0, dek) = VaultCrypto.create(MAESTRA.toCharArray(), AHORA, FAST, random, name = "Bóveda de prueba")
        try {
            val att = AttachmentStore(dir, random)
            val refs = listOf(att.add(adjuntoPequeno.copyOf(), "hola.txt"), att.add(adjuntoGrande.copyOf(), "datos.bin"))
            val data = VaultCrypto.read(f0, dek).copy(
                entries = listOf(
                    VaultEntry("e1", EntryType.LOGIN, "Acceso", username = "ana", password = "clave-ñ-😀", createdAt = 1, updatedAt = 2, attachments = refs),
                    VaultEntry("e2", EntryType.NOTE, "Nota", notes = "texto de la nota", createdAt = 3, updatedAt = 4),
                ),
            )
            return VaultCrypto.encodeFile(VaultCrypto.write(f0, dek, data, random)) to dir
        } finally {
            dek.fill(0)
        }
    }

    /** The same vault, written by the oracle. */
    private fun bovedaDelOraculo(random: SecureRandom = SecureRandom()): Pair<String, File> {
        val dir = tmp.newFolder()
        val (f0, dek) = OVaultCrypto.create(MAESTRA.toCharArray(), AHORA, OFAST, random, name = "Bóveda de prueba")
        try {
            val att = OAttachmentStore(dir, random)
            val refs = listOf(att.add(adjuntoPequeno.copyOf(), "hola.txt"), att.add(adjuntoGrande.copyOf(), "datos.bin"))
            val data = OVaultCrypto.read(f0, dek).copy(
                entries = listOf(
                    OVaultEntry("e1", OEntryType.LOGIN, "Acceso", username = "ana", password = "clave-ñ-😀", createdAt = 1, updatedAt = 2, attachments = refs),
                    OVaultEntry("e2", OEntryType.NOTE, "Nota", notes = "texto de la nota", createdAt = 3, updatedAt = 4),
                ),
            )
            return OVaultCrypto.encodeFile(OVaultCrypto.write(f0, dek, data, random)) to dir
        } finally {
            dek.fill(0)
        }
    }

    @Test
    fun laBovedaQueEscribeRustLaAbreElOraculo() {
        val (texto, dir) = bovedaDeRust()
        val file = OVaultCrypto.decodeFile(texto)
        assertEquals("a v4", 4, file.version)
        val dek = OVaultCrypto.unlock(file, MAESTRA.toCharArray())
        val data = OVaultCrypto.read(file, dek)
        assertEquals("Bóveda de prueba", data.name)
        assertEquals(listOf("Acceso" to "clave-ñ-😀", "Nota" to ""), data.entries.map { it.title to it.password })
        val att = OAttachmentStore(dir)
        val refs = data.entries[0].attachments
        assertArrayEquals(adjuntoPequeno, att.open(refs[0]))
        assertArrayEquals(adjuntoGrande, att.open(refs[1]))
        // A wrong master is the one text of always, on the oracle's side too.
        assertEquals(CryptoFailure().message, falloDelOraculo { OVaultCrypto.unlock(file, "otra maestra".toCharArray()) })
    }

    @Test
    fun laQueEscribeElOraculoLaAbreRust() {
        val (texto, dir) = bovedaDelOraculo()
        val file = VaultCrypto.decodeFile(texto)
        assertEquals("a v4", 4, file.version)
        val dek = VaultCrypto.unlock(file, MAESTRA.toCharArray())
        val data = VaultCrypto.read(file, dek)
        assertEquals("Bóveda de prueba", data.name)
        assertEquals(listOf("Acceso" to "clave-ñ-😀", "Nota" to ""), data.entries.map { it.title to it.password })
        val att = AttachmentStore(dir)
        val refs = data.entries[0].attachments
        assertArrayEquals(adjuntoPequeno, att.open(refs[0]))
        assertArrayEquals(adjuntoGrande, att.open(refs[1]))
        assertEquals(CryptoFailure().message, falloDe { VaultCrypto.unlock(file, "otra maestra".toCharArray()) })
        // A changed byte of the data: the same text, through Rust.
        val roto = file.copy(data = file.data.replaceRange(20, 21, if (file.data[20] == 'A') "B" else "A"))
        assertEquals(CryptoFailure().message, falloDe { VaultCrypto.read(roto, dek) })
    }

    @Test
    fun sgEncYSg1EnLasDosDirecciones() {
        val datos = ByteArray(150_000) { (it * 13 + 5).toByte() } // More than two records of 64 KiB.
        for (alg in Aead.entries) {
            val oAlg = OAead.valueOf(alg.name)
            for (enBruto in listOf(false, true)) {
                val donde = "$alg, ${if (enBruto) "raw key" else "password"}"
                val t = encryptText(TEXTO, secreto(enBruto), alg, FAST)
                assertEquals("$donde: the oracle opens Rust's SG1", TEXTO, oDecryptText(t, oSecreto(enBruto)))
                val ot = oEncryptText(TEXTO, oSecreto(enBruto), oAlg, OFAST)
                assertEquals("$donde: Rust opens the oracle's SG1", TEXTO, decryptText(ot, secreto(enBruto)))

                val sgenc = ByteArrayOutputStream().also { encryptStream(ByteArrayInputStream(datos), it, "informe ñ.txt", secreto(enBruto), alg, FAST) }.toByteArray()
                val abierto = ByteArrayOutputStream()
                assertEquals(donde, "informe ñ.txt", oDecryptStream(ByteArrayInputStream(sgenc), abierto, oSecreto(enBruto)))
                assertArrayEquals("$donde: the oracle opens Rust's .sgenc", datos, abierto.toByteArray())

                val oSgenc = ByteArrayOutputStream().also { oEncryptStream(ByteArrayInputStream(datos), it, "informe ñ.txt", oSecreto(enBruto), oAlg, OFAST) }.toByteArray()
                val abierto2 = ByteArrayOutputStream()
                assertEquals(donde, "informe ñ.txt", decryptStream(ByteArrayInputStream(oSgenc), abierto2, secreto(enBruto)))
                assertArrayEquals("$donde: Rust opens the oracle's .sgenc", datos, abierto2.toByteArray())

                // A changed last byte (the last record's tag): the text of always.
                val roto = oSgenc.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
                assertEquals(donde, CryptoFailure().message, falloDe { decryptStream(ByteArrayInputStream(roto), ByteArrayOutputStream(), secreto(enBruto)) })
            }
        }
    }

    @Test
    fun igualByteAByteConSecureRandomDeSemillaFija() {
        for ((i, alg) in Aead.entries.withIndex()) {
            val oAlg = OAead.valueOf(alg.name)
            for (enBruto in listOf(false, true)) {
                val semilla = 1_000L + i * 2 + (if (enBruto) 1 else 0)
                val donde = "$alg, ${if (enBruto) "raw key" else "password"}"
                assertEquals(
                    "$donde: SG1",
                    oEncryptText(TEXTO, oSecreto(enBruto), oAlg, OFAST, Semilla(semilla)),
                    encryptText(TEXTO, secreto(enBruto), alg, FAST, Semilla(semilla)),
                )
                val datos = ByteArray(70_000 + i) { (it * 7 + i).toByte() }
                val rust = ByteArrayOutputStream().also { encryptStream(ByteArrayInputStream(datos), it, "a.bin", secreto(enBruto), alg, FAST, Semilla(semilla)) }
                val oraculo = ByteArrayOutputStream().also { oEncryptStream(ByteArrayInputStream(datos), it, "a.bin", oSecreto(enBruto), oAlg, OFAST, Semilla(semilla)) }
                assertArrayEquals("$donde: .sgenc", oraculo.toByteArray(), rust.toByteArray())
            }
        }
        // The vault file and every attachment, byte for byte.
        val (rust, dirRust) = bovedaDeRust(Semilla(77))
        val (oraculo, dirOraculo) = bovedaDelOraculo(Semilla(77))
        assertEquals("the vault file", oraculo, rust)
        val nombres = dirRust.list()!!.sorted()
        assertEquals("the attachments' files", dirOraculo.list()!!.sorted(), nombres)
        assertEquals(2, nombres.size)
        for (n in nombres) assertArrayEquals(n, File(dirOraculo, n).readBytes(), File(dirRust, n).readBytes())
    }

    /** The stream of `crypto/pk/FileMessage.kt` (its records are ChaCha20-Poly1305 through `aead`), against the oracle. */
    @Test
    fun elFlujoDeFileMessageComoElOraculo() {
        val datos = ByteArray(200_000) { (it * 11 + 3).toByte() }
        val ikmE = ByteArray(64) { (0x10 + it).toByte() }
        val prefijo = ByteArray(7) { (0x70 + it).toByte() }
        for (firmado in listOf(false, true)) {
            val donde = if (firmado) "signed" else "anonymous"
            Identity(ByteArray(32) { it.toByte() }).use { ana ->
                Identity(ByteArray(32) { (0xA0 + it).toByte() }).use { beto ->
                    OIdentity(ByteArray(32) { it.toByte() }).use { oAna ->
                        OIdentity(ByteArray(32) { (0xA0 + it).toByte() }).use { oBeto ->
                            val rust = ByteArrayOutputStream().also {
                                encryptFileFor(ByteArrayInputStream(datos), it, "doc ñ.pdf", parseCard(beto.cardBytes("Beto")), ana.takeIf { firmado }, ikmE.copyOf(), prefijo.copyOf())
                            }.toByteArray()
                            val oraculo = ByteArrayOutputStream().also {
                                oEncryptFileFor(ByteArrayInputStream(datos), it, "doc ñ.pdf", oParseCard(oBeto.oCardBytes("Beto")), oAna.takeIf { firmado }, ikmE.copyOf(), prefijo.copyOf())
                            }.toByteArray()
                            assertArrayEquals("$donde: the same file, byte for byte", oraculo, rust)

                            val out = ByteArrayOutputStream()
                            assertEquals(donde, "doc ñ.pdf", decryptFileFor(ByteArrayInputStream(oraculo), out, beto).name)
                            assertArrayEquals("$donde: Rust opens the oracle's", datos, out.toByteArray())
                            val oOut = ByteArrayOutputStream()
                            assertEquals(donde, "doc ñ.pdf", oDecryptFileFor(ByteArrayInputStream(rust), oOut, oBeto).name)
                            assertArrayEquals("$donde: the oracle opens Rust's", datos, oOut.toByteArray())
                        }
                    }
                }
            }
        }
    }

    /** `sha1HexChars` (Have I Been Pwned) gives the oracle's hash for any text, a lone surrogate («?») included. */
    @Test
    fun sha1HexCharsComoElOraculo() {
        val r = Random(0x5_4A1)
        val casos = mutableListOf("", "a", "contraseña", "😀", "\uD83D", "\uDE00x", "a\uD83Db", MAESTRA)
        repeat(300) { casos += String(CharArray(r.nextInt(0, 40)) { r.nextInt(0, 0x10000).toChar() }) }
        for (c in casos) {
            val rust = sha1HexChars(c.toCharArray())
            assertArrayEquals("<${c.map { it.code }}>", oSha1HexChars(c.toCharArray()), rust)
            assertEquals(40, rust.size)
            assertTrue(rust.all { it in '0'..'9' || it in 'A'..'F' })
        }
    }

    /** Step 1 of task 1.8: `crypto/Crypto.kt` and `crypto/Hashes.kt` reach neither Bouncy Castle nor javax.crypto. */
    @Test
    fun cryptoNoImportaBouncyCastle() {
        val repo = generateSequence(File(".").absoluteFile) { it.parentFile }.first { File(it, "nucleo/Cargo.toml").isFile }
        for (ruta in listOf("app/src/main/java/app/seguridad/crypto/Crypto.kt", "app/src/main/java/app/seguridad/crypto/Hashes.kt")) {
            val code = File(repo, ruta).readText()
            assertFalse("$ruta uses Bouncy Castle", "org.bouncycastle" in code)
            assertFalse("$ruta uses javax.crypto", "javax.crypto" in code)
            assertFalse("$ruta digests with the JVM", "MessageDigest" in code)
        }
    }

    private fun falloDelOraculo(block: () -> Unit): String? = try {
        block()
        fail("expected the oracle's CryptoFailure")
        null
    } catch (e: OCryptoFailure) {
        e.message
    }

    private fun falloDe(block: () -> Unit): String? = try {
        block()
        fail("expected CryptoFailure")
        null
    } catch (e: CryptoFailure) {
        e.message
    }
}
