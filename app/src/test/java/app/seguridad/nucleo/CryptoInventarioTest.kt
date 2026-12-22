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
 *
 * Both list whole lines and how many times each appears, in every folder, and find the calls also qualified, as a function
 * reference or through [Nucleo]; an import with another name is refused (M-1 of the review of task 1.8).
 * [lasSieteFormasDeEsquivarloSeVen] tries the ways round it that the review found.
 */
class CryptoInventarioTest {
    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }.first { File(it, "nucleo/Cargo.toml").isFile }
    private val main = File(repo, "app/src/main/java/app/seguridad")

    /** Every main source, by its path under app/seguridad. A test changes a copy to see that a new call is found. */
    private val fuentes: Map<String, String> =
        main.walk().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }.associate { it.relativeTo(main).path to it.readText() }

    /** Code lines of every main source (comments dropped), as `path:trimmed line`, in file order. */
    private fun lineasDeCodigo(de: Map<String, String> = fuentes): List<Pair<String, String>> = de.flatMap { (ruta, texto) ->
        texto.lines().map { it.trim() }.filterNot { it.startsWith("*") || it.startsWith("/*") || it.startsWith("//") }.map { ruta to it }
    }

    /** The core's own two files declare the calls; what goes through them is looked for everywhere else. */
    private val delNucleo = setOf("nucleo/Nucleo.kt", "nucleo/NucleoNativo.kt")

    /**
     * The ways a call could hide from a search by its name: an import with another name of anything an inventory looks for,
     * a member of [Nucleo] imported by itself, and [Nucleo]'s AEAD and derivations, or the bridge, used past `crypto/`.
     */
    private fun escondites(de: Map<String, String>): List<String> = lineasDeCodigo(de).filter { it.first !in delNucleo }.mapNotNull { (ruta, l) ->
        when {
            Regex("""^import\s+app\.seguridad\.\S*\.($NOMBRES|VaultCrypto|KdfLock|Nucleo|NucleoNativo)\s+as\s""").containsMatchIn(l) -> "$ruta: another name: $l"
            Regex("""^import\s+app\.seguridad\.nucleo\.Nucleo(Nativo)?\.""").containsMatchIn(l) -> "$ruta: a member of the core: $l"
            Regex("""\bNucleoNativo\b""").containsMatchIn(l) -> "$ruta: the bridge: $l"
            !ruta.startsWith("crypto/") && Regex("""\bNucleo\s*(\.|::)\s*(aead|argon2id\w*|scrypt|pbkdf2)\b""").containsMatchIn(l) -> "$ruta: past crypto/: $l"
            else -> null
        }
    }

    /** The lines of [de] with a call that [busca] finds, neither an import nor the start of a declaration, and how many times each. */
    private fun llamadas(de: Map<String, String>, busca: Regex): Map<Pair<String, String>, Int> =
        lineasDeCodigo(de).filter { (ruta, l) -> ruta !in delNucleo && busca.containsMatchIn(l) && !l.startsWith("import ") && !esSoloDeclaracion(l, busca) }
            .groupingBy { it }.eachCount()

    /** A declaration whose body is on other lines, or calls nothing that [busca] finds: «fun aead(» is not a call of it. */
    private fun esSoloDeclaracion(l: String, busca: Regex): Boolean {
        val nombre = Regex("""^((internal|private|suspend|inline|override) )*fun (<\w+> )?\w+\(""").find(l) ?: return false
        return !busca.containsMatchIn(l.substring(nombre.range.last + 1))
    }

    /** What differs between the calls [encontradas] and those listed: new lines, lines gone, and lines repeated or missing once. */
    private fun diferencias(encontradas: Map<Pair<String, String>, Int>, listadas: Map<Pair<String, String>, Int>): List<String> =
        (encontradas.keys + listadas.keys).filter { encontradas[it] != listadas[it] }
            .map { "${it.first}: «${it.second}» is there ${encontradas[it] ?: 0} times, listed ${listadas[it] ?: 0}" }

    // --- AD-16 ---

    /** Every line of the app that calls `aead`, by file, and the source of its nonce (all 12 bytes). */
    private val llamadasAead = mapOf(
        // The facade itself: the nonce is its caller's, one of these. header.nonce: Header.parse reads exactly
        // nonceSize(KIND_TEXT) = NONCE_BYTES; newHeader draws that many.
        "crypto/Crypto.kt" to listOf(
            "return Nucleo.aead(alg.id.toInt(), encrypt, key, nonce, aad, input)",
            "val sealed = aead(alg, true, key, header.nonce, aad, plainBytes, header.dialect)",
            "val plain = aead(header.alg, false, key, header.nonce, aad, sealed, header.dialect)",
        ),
        // streamNonce: ByteBuffer.allocate(NONCE_BYTES) with a 7-byte prefix, an Int and a byte.
        "crypto/FileCrypto.kt" to listOf(
            "val sealedName = aead(alg, true, key, streamNonce(header.nonce, 0, false), aad, nameBytes, header.dialect)",
            "output.write(aead(alg, true, key, streamNonce(header.nonce, counter, last), aad, plain, header.dialect))",
            "val name = aead(header.alg, false, key, streamNonce(header.nonce, 0, false), aad, sealedName, header.dialect).toString(Charsets.UTF_8)",
            "val plain = aead(header.alg, false, key, streamNonce(header.nonce, counter, last), aad, record.copyOf(n), header.dialect)",
        ),
        // streamNonce, with a streamPrefix of STREAM_PREFIX_BYTES (checked on encrypting, a fixed slice on decrypting).
        "crypto/pk/FileMessage.kt" to listOf(
            "aead(Aead.CHACHA20_POLY1305, true, key, streamNonce(streamPrefix, counter, last), header, plain)",
            "aead(Aead.CHACHA20_POLY1305, false, key, streamNonce(streamPrefix, counter, last), header, sealed)",
        ),
        // randomBytes(NONCE_BYTES), and the first NONCE_BYTES of a file of at least NONCE_BYTES + TAG_BYTES.
        "vault/Attachments.kt" to listOf(
            "val sealed = nonce + aead(Aead.AES_256_GCM, true, key, nonce, aad(id), plain)",
            "val plain = aead(Aead.AES_256_GCM, false, key, sealed.copyOfRange(0, NONCE_BYTES), aad(ref.id), sealed.copyOfRange(NONCE_BYTES, sealed.size))",
        ),
        // The same in seal and open of the vault.
        "vault/Vault.kt" to listOf(
            "return b64.encodeToString(nonce + aead(Aead.AES_256_GCM, true, key, nonce, aad, plain))",
            "return aead(Aead.AES_256_GCM, false, key, raw.copyOfRange(0, NONCE_BYTES), aad, raw.copyOfRange(NONCE_BYTES, raw.size))",
        ),
    )

    /** What is wrong with the calls of `aead` in [de]: one not listed, one gone or repeated, or a way to hide one. */
    private fun problemasDeAead(de: Map<String, String>): List<String> =
        escondites(de) + diferencias(
            llamadas(de, Regex("""\baead\s*\(|::\s*aead\b""")),
            llamadasAead.flatMap { (ruta, lineas) -> lineas.map { ruta to it } }.associateWith { 1 },
        )

    @Test
    fun cadaLlamadaAAeadDaUnNonceDe12Bytes() {
        assertEquals("every call of aead is listed, with where its nonce comes from", emptyList<String>(), problemasDeAead(fuentes))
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

    /** What holds the lock when a listed line runs, and where the test looks for it, at each place the line appears. */
    private enum class Guarda {
        /** The line itself, or the one before: it is inside that block. */
        AQUI,

        /** Elsewhere in the same file: a lambda or a default that runs there. */
        EN_EL_ARCHIVO,

        /** In crypto/FileCrypto.kt: only the key of a password derives, in fileKey. */
        FILE_KEY,

        /** In what calls it: this is a definition of `crypto/`, the vault or a reader, and every line that calls it is listed too. */
        EN_QUIEN_LA_LLAMA,
    }

    private class Derivacion(val ruta: String, val linea: String, val donde: Guarda, val guarda: String = "", val veces: Int = 1)

    /**
     * Every line of the app that starts a key derivation (Argon2id through `crypto/`; the derivations of «Importar de otra
     * app» and of SLIP-0039 still run in Bouncy Castle until part 5, and are listed for the same lock), and what holds
     * [app.seguridad.crypto.KdfLock] when it runs. The whole line, as it is in the code.
     */
    private val derivaciones = listOf(
        // crypto/: the facade, and what uses it with a password.
        Derivacion("crypto/Crypto.kt", "return Nucleo.argon2id(password, use, salt, p, appHeapKiB(), length)", Guarda.EN_QUIEN_LA_LLAMA),
        // argon2idRaw: only the RFC 9106 vector, in the tests (nobody calls it in the app, or its line would be here).
        Derivacion("crypto/Crypto.kt", "Nucleo.argon2idCrudo(password, salt, secret, ad, p, length)", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("crypto/Crypto.kt", "argon2id(secret.chars, header.salt, header.kdf, use = use)", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("crypto/Crypto.kt", "encryptText(plain, Secret.Password(password), alg, kdf, random)", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("crypto/Crypto.kt", "fun decryptText(token: String, password: CharArray): String = decryptText(token, Secret.Password(password))", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("crypto/Crypto.kt", "val key = keyForHeader(secret, header, PasswordUse.NEW)", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("crypto/Crypto.kt", "val key = keyForHeader(secret, header, PasswordUse.EXISTING)", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("crypto/FileCrypto.kt", FILE_KEY, Guarda.AQUI, "KdfLock.deriveBlocking { keyForHeader(secret, header, use) }"),
        Derivacion("crypto/FileCrypto.kt", "val key = fileKey(secret, header, PasswordUse.NEW)", Guarda.FILE_KEY),
        Derivacion("crypto/FileCrypto.kt", "val key = fileKey(secret, header, PasswordUse.EXISTING)", Guarda.FILE_KEY),
        Derivacion("crypto/FileCrypto.kt", ") = encryptStream(input, output, name, Secret.Password(password), alg, kdf, random)", Guarda.FILE_KEY),
        Derivacion("crypto/FileCrypto.kt", "decryptStream(input, output, Secret.Password(password))", Guarda.FILE_KEY),
        // The vault's own: VaultCrypto, called only from VaultStore and BackupCheck (below).
        Derivacion("vault/Vault.kt", "val EXISTING_DERIVE: KekDerive = { m, s, p -> argon2id(m, s, p, use = PasswordUse.EXISTING) }", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("vault/Vault.kt", "derive: KekDerive = { m, s, p -> argon2id(m, s, p, use = use) },", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("vault/Vault.kt", "val kek = argon2id(master, salt, kdf, use = PasswordUse.EXISTING)", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("vault/Vault.kt", "derive: KekDerive = EXISTING_DERIVE,", Guarda.EN_QUIEN_LA_LLAMA, veces = 2),
        // The two defaults that only tests change: the Argon2id of VaultStore's wrap again, run inside its derive.
        Derivacion("vault/VaultStore.kt", "private val kekDerive: KekDerive = EXISTING_DERIVE,", Guarda.EN_EL_ARCHIVO, "val unlocked = derive {"),
        Derivacion("AppContainer.kt", "private val vaultKekDerive: app.seguridad.vault.KekDerive = app.seguridad.vault.EXISTING_DERIVE,", Guarda.EN_QUIEN_LA_LLAMA),
        // VaultStore.derive is KdfLock.derive(compute, block): create, unlock, confirm, delete, change, import.
        Derivacion("vault/VaultStore.kt", "private suspend fun <T> derive(block: () -> T): T = KdfLock.derive(compute, block)", Guarda.AQUI, "KdfLock.derive(compute, block)"),
        Derivacion("vault/VaultStore.kt", "val (v, key) = derive { VaultCrypto.create(master, now(), kdf(), name = name) }", Guarda.AQUI, "derive { VaultCrypto.create("),
        Derivacion("vault/VaultStore.kt", "val key = derive { VaultCrypto.unlock(v, master) }", Guarda.AQUI, "derive { VaultCrypto.unlock(", veces = 3),
        Derivacion("vault/VaultStore.kt", "derive { VaultCrypto.changeMaster(v, key, newMaster, now(), kdf()) }", Guarda.AQUI, "derive { VaultCrypto.changeMaster("),
        Derivacion("vault/VaultStore.kt", "val key = derive { VaultCrypto.unlock(incoming, master) }", Guarda.AQUI, "derive { VaultCrypto.unlock("),
        // Its wrap again (kekDerive) runs inside the derive of the line before.
        Derivacion("vault/VaultStore.kt", "VaultCrypto.afterMasterUnlockWithData(", Guarda.AQUI, "= derive {", veces = 2),
        // «Comprobar una copia»: the default unlock, run inside KdfLock.derive(compute) { key = unlock(...) }.
        Derivacion("vault/BackupCheck.kt", "unlock: (VaultFile, CharArray) -> ByteArray = { file, pw -> VaultCrypto.unlock(file, pw) },", Guarda.EN_EL_ARCHIVO, "KdfLock.derive(compute) { key = unlock(incoming, master) }"),
        Derivacion("vault/BackupCheck.kt", "KdfLock.derive(compute) { key = unlock(incoming, master) }", Guarda.AQUI, "KdfLock.derive(compute) {"),
        // «Cifrar texto»: encryptText and decryptText inside KdfLock.derive(Dispatchers.Default).
        Derivacion("ui/screens/SecurityToolsScreen.kt", "val result = KdfLock.derive(Dispatchers.Default) {", Guarda.AQUI, "KdfLock.derive(Dispatchers.Default) {"),
        Derivacion("ui/screens/SecurityToolsScreen.kt", "if (encryptNow) encryptText(plainNow, secret, algNow, kdf) else decryptText(inputNow, secret)", Guarda.AQUI, "val result = KdfLock.derive(Dispatchers.Default) {"),
        // «Cifrar archivo»: the key of a password through fileKey, KdfLock.deriveBlocking (never on the main thread).
        Derivacion("ui/screens/SecurityToolsScreen.kt", "appContext.contentResolver.openOutputStream(dest, \"wt\")!!.use { out -> encryptStream(input.buffered(), out.buffered(), name, secret, algNow, kdf) }", Guarda.FILE_KEY),
        Derivacion("ui/screens/SecurityToolsScreen.kt", "file.outputStream().buffered().use { out -> decryptStream(input.buffered(), out, secret) }", Guarda.FILE_KEY),
        // «Importar de otra app»: read (readImport) derives only with a password, and then runs in
        // KdfLock.derive(Dispatchers.Default, read); without one, on Default with nothing to derive.
        Derivacion("ui/screens/ImportScreen.kt", "readImport(bytes, pw)", Guarda.EN_EL_ARCHIVO, IMPORTAR),
        Derivacion("ui/screens/ImportScreen.kt", IMPORTAR, Guarda.AQUI, "else KdfLock.derive(Dispatchers.Default, read)"),
        // The readers, from readImport down to each derivation (Bouncy Castle until part 5).
        Derivacion("imports/Detect.kt", "fun readImport(bytes: ByteArray, password: CharArray? = null): ReadResult = readImport(bytes, password, READERS)", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("imports/ImportJson.kt", "else -> ReadResult.Ok(openAegis(root, password, treeBudget))", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("imports/ImportJson.kt", "else -> ReadResult.Ok(openTwoFas(root, password, treeBudget))", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("imports/BitwardenJson.kt", "if (password != null) return ReadResult.Ok(openBitwarden(root, password, treeBudget))", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("imports/AegisCrypto.kt", "scryptKey(importPasswordBytes(password, s), slot.salt, slot.n, slot.r, slot.p, MASTER_KEY_BYTES, s)", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("imports/TwoFasCrypto.kt", "pbkdf2Sha256(importPasswordBytes(password, s), e.salt, TWOFAS_PBKDF2_ITERATIONS, KEY_BYTES, s)", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("imports/BitwardenCrypto.kt", "pbkdf2Sha256(pw, salt, p.iterations, KEY_BYTES, s)", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("imports/BitwardenCrypto.kt", "argon2idKey(pw, s.keep(MessageDigest.getInstance(\"SHA-256\").digest(salt)), p.argon2, KEY_BYTES, s)", Guarda.EN_QUIEN_LA_LLAMA),
        // «Repartir un secreto»: splitSecret and combineShares run their PBKDF2 (feistel) inside SecretShareRuns.derive.
        Derivacion("tools/slip39/SecretShareRuns.kt", "return KdfLock.derive(work) { op { run.ensureActive() } }.also { run.ensureActive() }", Guarda.AQUI, "KdfLock.derive(work) {"),
        Derivacion("tools/slip39/Slip39.kt", "feistel(master, pass, iterationExponent, id, extendable = true, encrypt = true, check)", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("tools/slip39/Slip39.kt", "return feistel(ems, pass, first.exponent, first.identifier, first.extendable, encrypt = false, check)", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("ui/screens/SecretShareScreen.kt", "runs.split({ check -> slip.splitSecret(master, pass, r.groupThreshold, r.groups, check = check) }) {", Guarda.AQUI, "runs.split({"),
        Derivacion("ui/screens/SecretShareScreen.kt", "runs.combine({ check -> slip.combineShares(r.parts, pass, check) }) { pass.fill('\\u0000') }", Guarda.AQUI, "runs.combine({"),
    )

    /** Where a derivation can start, or its lock is taken: qualified or not, called or as a reference. */
    private val inicioDeDerivacion = Regex(
        """\bVaultCrypto\s*(\.|::)\s*(create|unlock|changeMaster|afterMasterUnlock\w*)\b|\b($DERIVAN)\s*\(|::\s*($DERIVAN)\b|\bEXISTING_DERIVE\b|\bKdfLock\s*(\.|::)\s*(derive|deriveBlocking)\b""",
    )

    /** What is wrong with the derivations in [de]: one not listed, gone or repeated, one without its lock, or a way to hide one. */
    private fun problemasDeDerivacion(de: Map<String, String>): List<String> {
        val problemas = (escondites(de) + diferencias(llamadas(de, inicioDeDerivacion), derivaciones.associate { (it.ruta to it.linea) to it.veces })).toMutableList()
        for (d in derivaciones) {
            val lineas = lineasDeCodigo(de).filter { it.first == d.ruta }.map { it.second }
            for (i in lineas.indices.filter { lineas[it] == d.linea }) {
                val conGuarda = when (d.donde) {
                    Guarda.AQUI -> d.guarda in lineas[i] || d.guarda in lineas.getOrElse(i - 1) { "" }
                    Guarda.EN_EL_ARCHIVO -> lineas.any { d.guarda in it }
                    Guarda.FILE_KEY -> FILE_KEY in de.getValue("crypto/FileCrypto.kt")
                    Guarda.EN_QUIEN_LA_LLAMA -> true
                }
                if (!conGuarda) problemas += "${d.ruta}: «${d.linea}» does not run under «${d.guarda}»"
            }
        }
        // The engines of Bouncy Castle, only behind the functions listed above.
        val motores = lineasDeCodigo(de).filter { (_, l) -> Regex("""\b(Argon2BytesGenerator|PKCS5S2ParametersGenerator|SCrypt)\b""").containsMatchIn(l) }.map { it.first }.toSet()
        if (motores != setOf("imports/ImportKdf.kt", "tools/slip39/Slip39.kt")) problemas += "the files with a derivation of Bouncy Castle: $motores"
        return problemas
    }

    @Test
    fun todaDerivacionPasaPorKdfLock() {
        assertEquals("every derivation is listed, with the lock it runs under", emptyList<String>(), problemasDeDerivacion(fuentes))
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

    /**
     * M-1 of the review of task 1.8: the seven ways it found to add a call without either inventory seeing it, each on a
     * copy of the sources, and three more of the same kind.
     */
    @Test
    fun lasSieteFormasDeEsquivarloSeVen() {
        fun con(ruta: String, linea: String, import: String = ""): Map<String, String> {
            val texto = fuentes.getValue(ruta)
            val conImport = if (import.isEmpty()) texto else texto.replaceFirst("\nimport ", "\n$import\nimport ")
            assertTrue("the import goes in", import.isEmpty() || conImport != texto)
            return fuentes + (ruta to "$conImport\nprivate fun nueva() {\n    $linea\n}\n")
        }
        val aead = mapOf(
            "1, qualified" to con("vault/Trash.kt", "app.seguridad.crypto.aead(alg, true, key, ByteArray(8), aad, plain)"),
            "2, the core's" to con("vault/Trash.kt", "Nucleo.aead(1, true, key, ByteArray(8), aad, plain)"),
            "3, another name" to con("vault/Trash.kt", "cifra(alg, true, key, ByteArray(8), aad, plain)", "import app.seguridad.crypto.aead as cifra"),
            "a reference" to con("vault/Trash.kt", "val cifra = ::aead"),
            "a line repeated" to con("vault/Vault.kt", "return b64.encodeToString(nonce + aead(Aead.AES_256_GCM, true, key, nonce, aad, plain))"),
        )
        for ((forma, copia) in aead) assertTrue(forma, problemasDeAead(copia).isNotEmpty())
        val repetida = "unlock: (VaultFile, CharArray) -> ByteArray = { file, pw -> VaultCrypto.unlock(file, pw) },"
        val derivacion = mapOf(
            "4, qualified" to con("vault/Trash.kt", "app.seguridad.crypto.argon2id(pw, salt, p, use = PasswordUse.EXISTING)"),
            "5, another name" to con("vault/Trash.kt", "deriva(pw, salt, p, use = PasswordUse.EXISTING)", "import app.seguridad.crypto.argon2id as deriva"),
            "6, the core's, in imports/" to con("imports/AegisCrypto.kt", "Nucleo.argon2id(pw, use, salt, p, 0, 32)"),
            "7, a line repeated" to con("vault/BackupCheck.kt", repetida),
            "in tools/slip39/" to con("tools/slip39/Shamir.kt", "argon2id(pw, salt, p, use = PasswordUse.EXISTING)"),
        )
        for ((forma, copia) in derivacion) assertTrue(forma, problemasDeDerivacion(copia).isNotEmpty())
        // And a listed line that loses its lock.
        val sinCerrojo = fuentes + ("vault/VaultStore.kt" to fuentes.getValue("vault/VaultStore.kt").replaceFirst("val unlocked = derive {", "val unlocked = run {"))
        assertTrue("without its lock", problemasDeDerivacion(sinCerrojo).any { "does not run under" in it })
    }

    private companion object {
        /** The functions that derive a key from a password, or call one that does. */
        const val DERIVAN = "encryptText|decryptText|encryptStream|decryptStream|keyForHeader|fileKey|argon2id\\w*|scrypt\\w*|pbkdf2\\w*|" +
            "readImport|openAegis|openTwoFas|openBitwarden|splitSecret|combineShares|feistel"
        const val NOMBRES = "aead|$DERIVAN|EXISTING_DERIVE"
        const val FILE_KEY = "if (secret is Secret.Password) KdfLock.deriveBlocking { keyForHeader(secret, header, use) } else keyForHeader(secret, header, use)"
        const val IMPORTAR = "if (pw == null) withContext(Dispatchers.Default) { read() } else KdfLock.derive(Dispatchers.Default, read)"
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
