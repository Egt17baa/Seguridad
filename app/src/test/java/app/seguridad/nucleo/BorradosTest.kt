// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * 3.0, part 2 (Z1-1 and Z1-3 of its audit): every wipe of a key or of data in the open, in the vault, in the cryptography and in
 * what they use. A wipe that goes missing changes no result, so no other test sees it: that happened twice in the vault. Here the
 * list is closed, in the order of each file: which function wipes, inside which `finally` or `catch`, and what. A new wipe needs
 * its row, and a row only goes when what it wiped is gone too.
 */
class BorradosTest {
    private val raiz = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "app/src/main/java/app/seguridad") }.first { it.isDirectory }

    private val borrado = Regex("""\.fill\((0|'\\u0000')\)|\bconSecreto\(|\.wipe\(\)""")
    private val funcion = Regex("""\bfun (?:<[^>]+> )?(?:\w+\.)?(\w+)\(""")

    private fun String.margen() = length - trimStart().length

    private fun borrados(codigo: String): List<String> {
        val lineas = codigo.lines()
        return lineas.indices.filter { i ->
            val l = lineas[i].trimStart()
            borrado.containsMatchIn(l) && !l.startsWith("*") && !l.startsWith("//") && "inline fun <T> conSecreto" !in l
        }.map { i ->
            val donde = (i downTo 0).firstNotNullOfOrNull { funcion.find(lineas[it])?.groupValues?.get(1) }.orEmpty()
            val bloque = (i - 1 downTo 0).map { lineas[it] }.firstOrNull { it.isNotBlank() && it.margen() < lineas[i].margen() }.orEmpty()
            val rama = Regex("^} (finally|catch \\(.*?\\)) \\{").find(bloque.trim())?.groupValues?.get(1).orEmpty()
            val que = lineas[i].trim().replace(Regex("\\s+//.*"), "")
            // Of a function with its body in the same line, only the body.
            "$donde | $rama | ${if ("fun " in que) que.substringAfter(" = ") else que}"
        }
    }

    @Test
    fun ningunBorradoFalta() {
        val archivos = listOf("core/Streams.kt", "nucleo/Nucleo.kt").map { File(raiz, it) } +
            listOf("crypto", "vault").flatMap { d -> File(raiz, d).walk().filter { it.extension == "kt" } }
        val hay = archivos.sortedBy { it.relativeTo(raiz).invariantSeparatorsPath }.mapNotNull { f ->
            borrados(f.readText()).ifEmpty { null }?.joinToString("\n", "# ${f.relativeTo(raiz).invariantSeparatorsPath}\n")
        }
        assertEquals(BORRADOS, hay.joinToString("\n"))
    }

    @Test
    fun loQueMiraDeCadaBorrado() {
        assertEquals(
            listOf("abre | finally | a.fill(0)", "abre |  | b.fill(0)", "cierra |  | conSecreto(c) {", "cierra | catch (e: Throwable) | d.fill('\\u0000')"),
            borrados(
                "fun abre() {\n    try {\n    } finally {\n        a.fill(0) // nota\n    }\n    b.fill(0)\n    // z.fill(0)\n    y.fill(1)\n}\n" +
                    "fun cierra(): Int = conSecreto(c) {\n    try {\n    } catch (e: Throwable) { // nota\n        d.fill('\\u0000')\n    }\n}\n",
            ),
        )
    }
}

/** `function | finally or catch | what`, by file. */
private val BORRADOS = """
    # core/Streams.kt
     | finally | out.wipe()
    grow |  | data.fill(0)
    wipe |  | if (!handedOver) data.fill(0)
    # crypto/Bip39.kt
    checksumOk |  | entropyOf(list)?.also { it.fill(0) } != null
    entropyOf |  | hash.fill(0)
    entropyOf |  | entropy.fill(0)
    entropyOf | finally | idx.fill(0)
    phraseOf |  | hash.fill(0)
    phraseOf | finally | idx.fill(0)
    # crypto/Crypto.kt
    encryptText |  | Nucleo.conSecreto(plain.toByteArray(Charsets.UTF_8)) {
    decryptText |  | return Nucleo.conSecreto(plain) { it.toString(Charsets.UTF_8) }
    # crypto/FileCrypto.kt
    encryptStream | finally | current.fill(0)
    encryptStream | finally | next.fill(0)
    decryptStream |  | batch.fill(0)
    decryptStream | finally | batch.fill(0)
    # crypto/Hashes.kt
    sha1HexChars | finally | ascii.fill(0)
    # crypto/OtpMigration.kt
    otpParameters |  | 1 -> { expect(wire, 2); secret.fill(0); secret = bytes() }
    left | finally | secret.fill(0)
    parseOtpMigration | finally | payload.fill(0)
    # crypto/Totp.kt
    longEnoughOrWiped |  | key.fill(0)
    isUsableTotpKey |  | key.fill(0)
    totpCode | finally | key.fill(0)
    # crypto/pk/FileMessage.kt
    encryptFileFor | finally | ikmE.fill(0)
    encryptFileForNameBytes | finally | record.fill(0)
    encryptFileForNameBytes | finally | nameBytes.fill(0)
    decryptFileFor | finally | plain0.fill(0)
    decryptFileFor | finally | window.fill(0)
    # crypto/pk/Message.kt
    encryptMessage | finally | ikmE.fill(0)
    encryptMessage | finally | chars.fill('\u0000')
    decryptMessage | finally | message.fill(0)
    # crypto/pk/Signatures.kt
    signText |  | text(Nucleo.conSecreto(text.toCharArray()) { chars -> me.conSuNumero(SIGNING_TEXT) { id -> NucleoPk.textoFirmar(id, chars) } })
    text | finally | utf8.fill(0)
    verifySignedText |  | val signed = Nucleo.conSecreto(block.toCharArray()) { chars -> Nucleo.llamar(CHECKING_TEXT) { NucleoPk.textoVerificar(chars, signerEd) } }
    readInto | finally | chunk.fill(0)
    # nucleo/Nucleo.kt
    conSecreto | finally | array.fill(0)
    conSecreto | finally | array.fill('\u0000')
    # vault/Attachments.kt
    add | finally | plain.fill(0)
    read |  | plain.fill(0)
    add | finally | key.fill(0)
    open |  | plain.fill(0)
    open | finally | key?.fill(0)
    # vault/BackupCheck.kt
    checkBackup | finally | key?.fill(0)
    # vault/BackupCheckSession.kt
    stop |  | master?.fill('\u0000')
    start | finally | password.fill('\u0000')
    # vault/Contacts.kt
    openIdentity | finally | seed.fill(0)
    newIdentityEntry | finally | seed.fill(0)
    renewedIdentityEntry | finally | seed.fill(0)
    # vault/FormHelpers.kt
    detectPasted |  | entropy.fill(0)
    # vault/PkActions.kt
    saveReceivedFile | finally | buffer.fill(0)
    # vault/TotpImport.kt
    totpKeyOf |  | base32Decode(secret)?.let { b -> hexLower(b).also { b.fill(0) } }
    # vault/Vault.kt
    openVersion |  | return Nucleo.conSecreto(plain) { version }
    sealData |  | Nucleo.conSecreto(plain) {
    createWithData | catch (e: Throwable) | dek.fill(0)
    read | finally | json.fill(0)
    readJson | finally | json.fill(0)
    changeMaster | catch (e: Throwable) | newDek.fill(0)
    # vault/VaultStore.kt
    commit |  | key.fill(0)
    opened |  | key.fill(0)
    opened |  | if (dek !== key) dek?.fill(0)
    creationFailed |  | key.fill(0)
    unlock |  | master.fill('\u0000')
    unlockLocked | catch (e: OutOfMemoryError) | key.fill(0)
    unlockLocked | catch (e: Throwable) | key.fill(0)
    unlockLocked |  | key.fill(0)
    unlockWithKey | catch (e: Throwable) | synchronized(opening) { if (dek !== key) key.fill(0) }
    unlockWithKeyLocked |  | val v = synchronized(opening) { vault } ?: return false.also { key.fill(0) }
    unlockWithKeyLocked |  | if (!active()) return false.also { key.fill(0) }
    unlockWithKeyLocked |  | key.fill(0)
    unlockWithKeyLocked |  | key.fill(0)
    unlockWithKeyLocked | catch (e: OutOfMemoryError) | key.fill(0)
    unlockWithKeyLocked |  | if (!active()) return false.also { key.fill(0) }
    unlockWithKeyLocked |  | key.fill(0)
    unlockWithKeyLocked | catch (e: OutOfMemoryError) | key.fill(0)
    unlockWithKeyLocked | catch (e: CryptoFailure) | key.fill(0)
    unlockWithKeyLocked |  | if (!active()) return false.also { key.fill(0) }
    confirmMasterLocked |  | key.fill(0)
    checkMasterToDelete | finally | key.fill(0)
    lock |  | dek?.fill(0)
    modifyData |  | val current = (_state.value as? VaultState.Unlocked)?.data ?: return@withLock false.also { key.fill(0) }
    modifyData | catch (e: Throwable) | key.fill(0)
    modifyData |  | key.fill(0)
    addAttachment | finally | plain.fill(0)
    openAttachment | catch (e: Throwable) | plain?.fill(0)
    openAttachment |  | opened.fill(0)
    changeMaster | finally | key.fill(0)
    changeMaster | finally | newKey.fill(0)
    replace | catch (e: OutOfMemoryError) | key.fill(0)
    replace | catch (e: Throwable) | key.fill(0)
    replace |  | key.fill(0)
    importedNotOpened |  | key.fill(0)
""".trimIndent()
