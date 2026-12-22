// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import app.seguridad.crypto.Aead
import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.NONCE_BYTES
import app.seguridad.crypto.STREAM_PREFIX_BYTES
import app.seguridad.crypto.aead
import app.seguridad.crypto.streamNonce
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * 3.0, part 1, task 1.8: the inventories the director asked for in the audit up to task 1.5, kept true by tests.
 *
 * - AD-16: Rust refuses a nonce that is not 12 bytes (Bouncy Castle and javax took other sizes), so every caller of
 *   `aead` must give 12. The callers are listed here, each with where its nonce comes from.
 * - AD-07: every key derivation of the app takes the Kotlin [app.seguridad.crypto.KdfLock] before it reaches the core
 *   (the Rust guard of task 1.5 only waits, and is not a second cerrojo with its own order). The call sites are listed
 *   here, each with the lock it runs under; a new one makes this test fail until it is listed.
 */
class CryptoInventarioTest {
    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }.first { File(it, "nucleo/Cargo.toml").isFile }
    private val main = File(repo, "app/src/main/java/app/seguridad")

    /** Code lines of every main source (comments dropped), as `path:trimmed line`, in file order. */
    private fun lineasDeCodigo(): List<Pair<String, String>> = main.walk().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }.flatMap { f ->
        val ruta = f.relativeTo(main).path
        f.readLines().map { it.trim() }.filterNot { it.startsWith("*") || it.startsWith("/*") || it.startsWith("//") }.map { ruta to it }
    }.toList()

    // --- AD-16 ---

    /** Every `aead(` call of the app, by file, and the source of its nonce (all 12 bytes). */
    private val llamadasAead = mapOf(
        // header.nonce: Header.parse reads exactly nonceSize(KIND_TEXT) = NONCE_BYTES; newHeader draws that many.
        "crypto/Crypto.kt" to listOf("aead(alg, true, key, header.nonce,", "aead(header.alg, false, key, header.nonce,"),
        // streamNonce: ByteBuffer.allocate(NONCE_BYTES) with a 7-byte prefix, an Int and a byte.
        "crypto/FileCrypto.kt" to listOf(
            "aead(alg, true, key, streamNonce(header.nonce, 0, false)",
            "aead(alg, true, key, streamNonce(header.nonce, counter, last)",
            "aead(header.alg, false, key, streamNonce(header.nonce, 0, false)",
            "aead(header.alg, false, key, streamNonce(header.nonce, counter, last)",
        ),
        // streamNonce, with a streamPrefix of STREAM_PREFIX_BYTES (checked on encrypting, a fixed slice on decrypting).
        "crypto/pk/FileMessage.kt" to listOf(
            "aead(Aead.CHACHA20_POLY1305, true, key, streamNonce(streamPrefix, counter, last)",
            "aead(Aead.CHACHA20_POLY1305, false, key, streamNonce(streamPrefix, counter, last)",
        ),
        // randomBytes(NONCE_BYTES), and the first NONCE_BYTES of a file of at least NONCE_BYTES + TAG_BYTES.
        "vault/Attachments.kt" to listOf("aead(Aead.AES_256_GCM, true, key, nonce,", "aead(Aead.AES_256_GCM, false, key, sealed.copyOfRange(0, NONCE_BYTES)"),
        // The same in seal and open of the vault.
        "vault/Vault.kt" to listOf("aead(Aead.AES_256_GCM, true, key, nonce,", "aead(Aead.AES_256_GCM, false, key, raw.copyOfRange(0, NONCE_BYTES)"),
    )

    @Test
    fun cadaLlamadaAAeadDaUnNonceDe12Bytes() {
        val llamadas = lineasDeCodigo().filter { (_, l) -> Regex("""(^|[^.\w])aead\(""").containsMatchIn(l) && !l.contains("fun aead(") }
        val porArchivo = llamadas.groupBy({ it.first }, { it.second })
        assertEquals("the files that call aead", llamadasAead.keys, porArchivo.keys)
        for ((ruta, esperadas) in llamadasAead) {
            val lineas = porArchivo.getValue(ruta)
            assertEquals("$ruta: how many calls of aead", esperadas.size, lineas.size)
            for (e in esperadas) assertTrue("$ruta: $e", lineas.any { e in it })
        }
        // Where the nonces come from: 12 bytes each.
        assertEquals(12, NONCE_BYTES)
        assertEquals(7, STREAM_PREFIX_BYTES)
        val fileCrypto = File(main, "crypto/FileCrypto.kt").readText()
        assertTrue("streamNonce allocates NONCE_BYTES", "ByteBuffer.allocate(NONCE_BYTES).put(prefix).putInt(counter).put(if (last) 1 else 0)" in fileCrypto)
        for (c in listOf(0, 1, Int.MAX_VALUE)) for (last in listOf(false, true)) assertEquals(12, streamNonce(ByteArray(STREAM_PREFIX_BYTES), c, last).size)
        val crypto = File(main, "crypto/Crypto.kt").readText()
        assertTrue("a text's nonce is NONCE_BYTES", "fun nonceSize(kind: Byte) = if (kind == KIND_FILE) STREAM_PREFIX_BYTES else NONCE_BYTES" in crypto)
        assertTrue("and is drawn at that size", "nonce = randomBytes(Header.nonceSize(kind), random)" in crypto)
        assertTrue("and read at that size", "val nonce = ByteArray(nonceSize(kind)).also { buf.get(it) }" in crypto)
        val fileMessage = File(main, "crypto/pk/FileMessage.kt").readText()
        assertTrue("FileMessage checks its prefix", "streamPrefix.size != STREAM_PREFIX_BYTES) throw CryptoFailure(CANNOT_ENCRYPT_FILE)" in fileMessage)
        assertTrue("and slices it at that size", "header.copyOfRange(FILE_HEADER_BYTES - STREAM_PREFIX_BYTES, FILE_HEADER_BYTES)" in fileMessage)
        for (ruta in listOf("vault/Attachments.kt", "vault/Vault.kt")) {
            val code = File(main, ruta).readText()
            assertTrue("$ruta draws NONCE_BYTES", "val nonce = randomBytes(NONCE_BYTES" in code)
            assertTrue("$ruta checks the size before slicing", Regex("""size < NONCE_BYTES \+ TAG_BYTES""").containsMatchIn(code))
        }
    }

    /** What changed with Rust (AD-16): a nonce of another size is a [CryptoFailure], with the text of always, for every [Aead]. */
    @Test
    fun unNonceDeOtroTamanoEsCryptoFailure() {
        for (alg in Aead.entries) {
            for (n in listOf(0, 8, 11, 13, 16, 24)) {
                for (cifrar in listOf(true, false)) {
                    try {
                        aead(alg, cifrar, ByteArray(32) { 1 }, ByteArray(n), ByteArray(0), ByteArray(40))
                        fail("$alg, nonce of $n bytes")
                    } catch (e: CryptoFailure) {
                        assertEquals("$alg, nonce of $n", CryptoFailure().message, e.message)
                    }
                }
            }
        }
    }

    // --- AD-07 ---

    /**
     * Every line of the app that starts a key derivation (Argon2id through `crypto/`; the derivations of «Importar de otra
     * app» and of SLIP-0039 still run in Bouncy Castle until part 5, and are listed for the same lock), and what holds
     * [app.seguridad.crypto.KdfLock] when it runs. The file and a piece of the line.
     */
    private val derivaciones = listOf(
        // VaultStore.derive is KdfLock.derive(compute, block): create, unlock, confirm, delete, change, import.
        Triple("vault/VaultStore.kt", "derive { VaultCrypto.create(", "derive {"),
        Triple("vault/VaultStore.kt", "derive { VaultCrypto.unlock(v, master) }", "derive {"),
        Triple("vault/VaultStore.kt", "derive { VaultCrypto.changeMaster(", "derive {"),
        Triple("vault/VaultStore.kt", "derive { VaultCrypto.unlock(incoming, master) }", "derive {"),
        // Its wrap again (kekDerive) runs inside the derive of the line before.
        Triple("vault/VaultStore.kt", "VaultCrypto.afterMasterUnlockWithData(", "val u = derive {|val unlocked = derive {"),
        // «Comprobar una copia»: the default unlock, run inside KdfLock.derive(compute) { key = unlock(...) }.
        Triple("vault/BackupCheck.kt", "unlock: (VaultFile, CharArray) -> ByteArray = { file, pw -> VaultCrypto.unlock(file, pw) }", "KdfLock.derive(compute) { key = unlock(incoming, master) }"),
        Triple("vault/BackupCheck.kt", "KdfLock.derive(compute) { key = unlock(incoming, master) }", "KdfLock.derive(compute) { key = unlock(incoming, master) }"),
        // «Cifrar texto»: encryptText and decryptText inside KdfLock.derive(Dispatchers.Default).
        Triple("ui/screens/SecurityToolsScreen.kt", "val result = KdfLock.derive(Dispatchers.Default) {", "val result = KdfLock.derive(Dispatchers.Default) {"),
        Triple("ui/screens/SecurityToolsScreen.kt", "if (encryptNow) encryptText(plainNow, secret, algNow, kdf) else decryptText(inputNow, secret)", "val result = KdfLock.derive(Dispatchers.Default) {"),
        // «Cifrar archivo»: the key of a password through fileKey, KdfLock.deriveBlocking (never on the main thread).
        Triple("ui/screens/SecurityToolsScreen.kt", "encryptStream(input.buffered(), out.buffered(), name, secret, algNow, kdf)", "KdfLock.deriveBlocking { keyForHeader(secret, header, use) }"),
        Triple("ui/screens/SecurityToolsScreen.kt", "decryptStream(input.buffered(), out, secret)", "KdfLock.deriveBlocking { keyForHeader(secret, header, use) }"),
        // «Importar de otra app»: read (readImport) derives only with a password, and then runs in
        // KdfLock.derive(Dispatchers.Default, read); without one, on Default with nothing to derive. SLIP-0039 runs its
        // PBKDF2 inside KdfLock.derive(work). Both in Bouncy Castle until part 5.
        Triple("ui/screens/ImportScreen.kt", "readImport(bytes, pw)", "if (pw == null) withContext(Dispatchers.Default) { read() } else KdfLock.derive(Dispatchers.Default, read)"),
        Triple("ui/screens/ImportScreen.kt", "KdfLock.derive(Dispatchers.Default, read)", "KdfLock.derive(Dispatchers.Default, read)"),
        Triple("tools/slip39/SecretShareRuns.kt", "KdfLock.derive(work)", "KdfLock.derive(work)"),
    )

    /** Where a derivation can start (outside the files that define them: crypto/Crypto.kt, crypto/FileCrypto.kt, vault/Vault.kt). */
    private val inicioDeDerivacion = Regex(
        """VaultCrypto\.(create|unlock|changeMaster|afterMasterUnlock\w*)\(|(^|[^.\w])(encryptText|decryptText|encryptStream|decryptStream|keyForHeader|argon2id|argon2idRaw|readImport|openAegis|openTwoFas|openBitwarden)\(|EXISTING_DERIVE|Nucleo\.(argon2id\w*|scrypt|pbkdf2)\(|KdfLock\.(derive|deriveBlocking)\(""",
    )

    @Test
    fun todaDerivacionPasaPorKdfLock() {
        val definiciones = setOf("crypto/Crypto.kt", "crypto/FileCrypto.kt", "vault/Vault.kt", "crypto/KdfLock.kt", "nucleo/Nucleo.kt", "nucleo/NucleoNativo.kt")
        val encontradas = lineasDeCodigo().filter { (ruta, l) ->
            ruta !in definiciones && !ruta.startsWith("imports/") && !ruta.startsWith("tools/slip39/") && inicioDeDerivacion.containsMatchIn(l) &&
                !l.startsWith("import ") && !Regex("""^(internal |private )?(suspend )?fun """).containsMatchIn(l)
        }
        // The two defaults that only tests change: the Argon2id of VaultStore's wrap again, run inside its derive.
        val porDefecto = setOf("private val kekDerive: KekDerive = EXISTING_DERIVE,", "private val vaultKekDerive: app.seguridad.vault.KekDerive = app.seguridad.vault.EXISTING_DERIVE,")
        val sinListar = encontradas.filterNot { (ruta, l) -> l in porDefecto || derivaciones.any { (r, trozo, _) -> r == ruta && trozo in l } }
        assertEquals("derivations not in the inventory of AD-07: list them with the lock they run under", emptyList<Pair<String, String>>(), sinListar)
        for ((ruta, trozo, guarda) in derivaciones) {
            val lineas = File(main, ruta).readLines().map { it.trim() }
            val i = lineas.indexOfFirst { trozo in it }
            assertTrue("$ruta still has «$trozo»", i >= 0)
            val dondeVaLaGuarda = when {
                guarda.startsWith("KdfLock.deriveBlocking") -> File(main, "crypto/FileCrypto.kt").readText()
                // VaultStore: the same line, or the line before (a multi-line call inside the block).
                "derive {" in guarda -> lineas[i] + "\n" + lineas.getOrElse(i - 1) { "" }
                // A lambda or a default run under the lock elsewhere in the same file.
                else -> lineas.joinToString("\n")
            }
            assertTrue("$ruta «$trozo» runs under «$guarda»", guarda.split('|').any { it in dondeVaLaGuarda })
        }
        // VaultStore.derive is the Kotlin lock, on compute (Dispatchers.Default).
        val store = File(main, "vault/VaultStore.kt").readText()
        assertTrue("private suspend fun <T> derive(block: () -> T): T = KdfLock.derive(compute, block)" in store)
        assertTrue("private val compute: CoroutineDispatcher = Dispatchers.Default," in store)
        // «Cifrar archivo»: only a password derives; it waits for the lock off the main thread.
        val fileCrypto = File(main, "crypto/FileCrypto.kt").readText()
        assertTrue("if (secret is Secret.Password) KdfLock.deriveBlocking { keyForHeader(secret, header, use) } else keyForHeader(secret, header, use)" in fileCrypto)
        val kdfLock = File(main, "crypto/KdfLock.kt").readText()
        assertTrue("check(!isMainThread()) { \"A key derivation must not wait on the main thread\" }" in kdfLock)
    }

    // --- R8-1 to R8-3: no native call on the main thread (design, §7.2) ---

    /** From the brace that closes [apertura] (the text up to and with its «{») to its «}», in [codigo]. */
    private fun bloque(codigo: String, apertura: String): String {
        val inicio = codigo.indexOf(apertura)
        assertTrue("«$apertura» is there", inicio >= 0)
        assertEquals("«$apertura» is there once", inicio, codigo.lastIndexOf(apertura))
        val desde = inicio + apertura.length
        var abiertas = 1
        for (i in desde until codigo.length) {
            when (codigo[i]) {
                '{' -> abiertas++
                '}' -> if (--abiertas == 0) return codigo.substring(desde, i)
            }
        }
        error("«$apertura» does not close")
    }

    private fun codigoDe(ruta: String) = lineasDeCodigo().filter { it.first == ruta }.joinToString("\n") { it.second }

    /**
     * R8-1 (P-1): the fingerprint's key opens the whole vault with AES-GCM to be checked, on compute; and the vault shown
     * is looked at again before saying the fingerprint is stale.
     */
    @Test
    fun laClaveDeLaHuellaSeCompruebaFueraDelHiloPrincipal() {
        val store = codigoDe("vault/VaultStore.kt")
        assertEquals("VaultStore checks the key once", 1, Regex("""\bauthenticated\(""").findAll(store).count())
        assertTrue("on compute", "withContext(compute) { VaultCrypto.authenticated(v, key) }" in store)
        val despues = store.substringAfter("VaultCrypto.authenticated(v, key)").substringBefore("throw StaleBiometricKey()")
        assertTrue("the active vault, before the verdict", "if (!active()) return false.also { key.fill(0) }" in despues)
        assertTrue("out of memory is not a stale key", "catch (e: OutOfMemoryError)" in despues && "throw CryptoFailure(VAULT_NO_MEMORY)" in despues)
    }

    /** R8-2 (P-2): the SHA-1 of «¿Filtrada?» is made, used and wiped inside one block on Dispatchers.IO. */
    @Test
    fun elSha1DeLasFiltradasNaceYSeBorraFueraDelHiloPrincipal() {
        val pwned = codigoDe("net/PwnedPasswords.kt")
        val dentro = bloque(pwned, "suspend fun times(password: CharArray): Int = withContext(Dispatchers.IO) {")
        assertEquals("the app digests a password once, here", 1, Regex("""\bsha1HexChars\(""").findAll(pwned).count())
        assertTrue("the hash is made inside", "val hash = sha1HexChars(password)" in dentro)
        assertTrue("and wiped inside, whatever happens", "hash.fill('\\u0000')" in bloque(dentro, "finally {"))
        assertEquals("one block: the hash never leaves it", 1, Regex("""\bwithContext\(""").findAll(pwned).count())
        val otros = lineasDeCodigo().filter { (_, l) -> Regex("""\bsha1HexChars\b""").containsMatchIn(l) && !l.startsWith("import ") }.map { it.first }.toSet()
        assertEquals("nobody else calls it", setOf("crypto/Hashes.kt", "net/PwnedPasswords.kt"), otros)
    }
}
