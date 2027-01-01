// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.File

/**
 * 3.0, part 2 (Z1-1, Z1-3 and R1-2 of its audit): every wipe of a key or of data in the open, in the vault, in the cryptography and
 * in what they use. A wipe that goes missing changes no result, so no other test sees it: that happened twice in the vault. Here the
 * list is closed, in the order of each file: which function wipes, inside which block (nothing if it is the function's own), and what.
 * A new wipe needs its row, and a row only goes when what it wiped is gone too. What is in a comment does not count, and a wipe right
 * after a `throw`, a `return`, a `break`, a `continue` or an `if` with no braces says so in its row, because it may never run; and
 * one after `return.`, `break.` or `continue.` in its own line, because it never does.
 *
 * Named limit (I-2 of the last review of zone 1): it reads line by line, so it does not see an `if` whose condition takes several
 * lines, nor a `throw` of several lines, right before the wipe.
 */
class BorradosTest {
    private val raiz = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "app/src/main/java/app/seguridad") }.first { it.isDirectory }

    private val borrado = Regex("""\.fill\((0|'\\u0000')\)|\bconSecreto\(|\.wipe\(\)""")
    private val funcion = Regex("""\bfun (?:<[^>]+> )?(?:\w+\.)?(\w+)\(""")
    private val salto = Regex("""^(throw|return|break|continue)\b""")
    private val inalcanzable = Regex("""\b(return|break|continue)(@\w+)?\s*\.""")
    private val conCondicion = Regex("""^(\} )?(else )?(if|while|for) \(""")

    private fun String.margen() = length - trimStart().length

    /** Whether it is an `if`, an `else` or a loop whose body, with no braces, is the next line. */
    private fun sinLlaves(linea: String): Boolean {
        if (linea.endsWith("else")) return true
        val desde = conCondicion.find(linea)?.range?.last ?: return false
        var hondo = 0
        val cierra = (desde until linea.length).first { i ->
            if (linea[i] == '(') hondo++ else if (linea[i] == ')') hondo--
            hondo == 0 || i == linea.length - 1
        }
        return cierra == linea.length - 1
    }

    /** [codigo] with its comments as spaces, so every line keeps its place. Kotlin's block comments nest. */
    private fun sinComentarios(codigo: String): String {
        val sale = StringBuilder()
        var i = 0
        var hondo = 0
        var cadena = ""
        while (i < codigo.length) {
            fun sigue(t: String) = codigo.startsWith(t, i)
            val toma = when {
                hondo > 0 && sigue("*/") -> { hondo--; "  " }
                hondo > 0 && sigue("/*") -> { hondo++; "  " }
                hondo > 0 -> if (codigo[i] == '\n') "\n" else " "
                cadena.isNotEmpty() && sigue(cadena) -> cadena.also { cadena = "" }
                cadena.isNotEmpty() && cadena.length == 1 && codigo[i] == '\\' -> codigo.substring(i, i + 2)
                cadena.isNotEmpty() -> codigo.substring(i, i + 1)
                sigue("/*") -> { hondo++; "  " }
                sigue("//") -> " ".repeat(codigo.indexOf('\n', i).let { if (it < 0) codigo.length else it } - i)
                sigue("\"\"\"") -> { cadena = "\"\"\""; cadena }
                codigo[i] == '"' || codigo[i] == '\'' -> { cadena = codigo.substring(i, i + 1); cadena }
                else -> codigo.substring(i, i + 1)
            }
            sale.append(toma)
            i += toma.length
        }
        return sale.toString()
    }

    private fun borrados(codigo: String): List<String> {
        val lineas = sinComentarios(codigo).lines()
        return lineas.indices.filter { borrado.containsMatchIn(lineas[it]) && "inline fun <T> conSecreto" !in lineas[it] }.map { i ->
            val donde = (i downTo 0).firstNotNullOfOrNull { funcion.find(lineas[it])?.groupValues?.get(1) }.orEmpty()
            val abre = (i - 1 downTo 0).map { lineas[it] }.firstOrNull { it.isNotBlank() && it.margen() < lineas[i].margen() }.orEmpty().trim()
            val bloque = when {
                "fun " in lineas[i] || "fun $donde(" in abre || abre.startsWith(")") -> ""
                else -> abre.removePrefix("} ").removeSuffix(" {")
            }
            val antes = (i - 1 downTo 0).map { lineas[it] }.firstOrNull { it.isNotBlank() }.orEmpty()
            val nunca = if (inalcanzable.containsMatchIn(lineas[i])) "INALCANZABLE: " else ""
            val sospecha = nunca + if (sinLlaves(antes.trim()) || (antes.margen() == lineas[i].margen() && salto.containsMatchIn(antes.trim()))) "TRAS «${antes.trim()}»: " else ""
            val que = lineas[i].trim()
            // Of a function with its body in the same line, only the body.
            "$donde | $bloque | $sospecha${if ("fun " in que) que.substringAfter(" = ") else que}"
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

    /** R1-2: written, but it does not run. Each one changes the row, or takes it away. */
    @Test
    fun unBorradoQueNoSeEjecutaSeVe() {
        fun de(cuerpo: String) = borrados("fun f() {\n$cuerpo\n}\n")
        val bien = listOf("f |  | k.fill(0)")
        assertEquals(bien, de("    k.fill(0)"))
        assertEquals(bien, de("    val t = \"image/*\"\n    if (a) f(b)\n    k.fill(0)"))
        for (cuerpo in listOf(
            "    throw e\n    k.fill(0)",
            "    return\n\n    // nota\n    k.fill(0)",
            "    break\n    k.fill(0)",
            "    continue\n    k.fill(0)",
            "    if (false)\n    k.fill(0)",
            "    if (false)\n        k.fill(0)",
            "    if (false) {\n        k.fill(0)\n    }",
            "    /*\n    k.fill(0)\n    */",
            "    /* a /* b */\n    k.fill(0) */",
        )) assertNotEquals(cuerpo, bien, de(cuerpo))
        // B-1 of the review of task 3.7: the wipe is in the line of the jump, after it. The row says so, so it cannot pass by
        // copying the line into the table; with a value to return, it runs before the return.
        for (salto in listOf("return", "return@f", "break", "continue@a", "val v = x ?: return")) {
            assertEquals(listOf("f |  | INALCANZABLE: $salto.also { k.fill(0) }"), de("    $salto.also { k.fill(0) }"))
        }
        for (vale in listOf("return false.also { k.fill(0) }", "return Nucleo.conSecreto(k) { it }")) assertEquals(listOf("f |  | $vale"), de("    $vale"))
    }
}

/** `function | block | what`, by file. */
private val BORRADOS = """
    # core/Streams.kt
     | finally | out.wipe()
    grow |  | data.fill(0)
    wipe |  | if (!handedOver) data.fill(0)
    # crypto/Bip39.kt
    checksumOk |  | entropyOf(list)?.also { it.fill(0) } != null
    entropyOf | try | hash.fill(0)
    entropyOf | if (checksum != expected) | entropy.fill(0)
    entropyOf | finally | idx.fill(0)
    phraseOf |  | hash.fill(0)
    phraseOf | finally | idx.fill(0)
    # crypto/Crypto.kt
    encryptText | val token = Nucleo.llamar(Nucleo.Contexto.Formato({ kdf }) { null }) | Nucleo.conSecreto(plain.toByteArray(Charsets.UTF_8)) {
    decryptText |  | return Nucleo.conSecreto(plain) { it.toString(Charsets.UTF_8) }
    # crypto/FileCrypto.kt
    encryptStream | finally | current.fill(0)
    encryptStream | finally | next.fill(0)
    decryptStream | while (true) | batch.fill(0)
    decryptStream | finally | batch.fill(0)
    # crypto/Hashes.kt
    sha1HexChars | finally | ascii.fill(0)
    # crypto/KdfLock.kt
    borraLaClave | when (hecho) | is ByteArray -> hecho.fill(0)
    borraLaClave | when (hecho) | is ConClave -> hecho.clave.fill(0)
    # crypto/OtpMigration.kt
    otpParameters | when (field) | 1 -> { expect(wire, 2); secret.fill(0); secret = bytes() }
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
    read | if (plain.size > MAX_ATTACHMENT_BYTES) | plain.fill(0)
    add | finally | key.fill(0)
    open | if (plain.size.toLong() != ref.size) | plain.fill(0)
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
    detectPasted | for ((bip, form) in seeds.readers) | entropy.fill(0)
    # vault/PkActions.kt
    saveReceivedFile | finally | buffer.fill(0)
    # vault/SesionBoveda.kt
    borrar | when (hecho) | is ByteArray -> hecho.fill(0)
    borrar | when (hecho) | is CharArray -> hecho.fill('\u0000')
    borrar | when (hecho) | is LongArray -> hecho.fill(0)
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
    sinClaveSiFalla | catch (e: Throwable) | synchronized(opening) { if (dek !== key) key.fill(0) }
    commit | if (mustSave || (e !is Exception && e !is OutOfMemoryError)) | key.fill(0)
    commit | if (_state.value !is VaultState.Unlocked) | key.fill(0)
    opened | if (data == null || epoch != since || !active()) | key.fill(0)
    opened | synchronized(opening) | if (dek !== key) dek?.fill(0)
    creationFailed | synchronized(opening) | key.fill(0)
    unlockLocked | catch (e: OutOfMemoryError) | key.fill(0)
    unlockLocked | catch (e: Throwable) | key.fill(0)
    unlockLocked | if (!active()) | key.fill(0)
    unlockLocked | catch (e: Throwable) | key.fill(0)
    unlockWithKey | catch (e: Throwable) | synchronized(opening) { if (dek !== key) key.fill(0) }
    unlockWithKeyLocked |  | val v = synchronized(opening) { vault } ?: return false.also { key.fill(0) }
    unlockWithKeyLocked |  | if (!active()) return false.also { key.fill(0) }
    unlockWithKeyLocked | if (!VaultCrypto.isCurrent(v)) | key.fill(0)
    unlockWithKeyLocked | VaultCrypto.biometricRefusal(v, now(), clockHighWater())?.let { refusal -> | key.fill(0)
    unlockWithKeyLocked | catch (e: OutOfMemoryError) | key.fill(0)
    unlockWithKeyLocked |  | if (!active()) return false.also { key.fill(0) }
    unlockWithKeyLocked | if (known == null) | key.fill(0)
    unlockWithKeyLocked | catch (e: OutOfMemoryError) | key.fill(0)
    unlockWithKeyLocked | catch (e: CryptoFailure) | key.fill(0)
    unlockWithKeyLocked |  | if (!active()) return false.also { key.fill(0) }
    confirmMasterLocked |  | key.fill(0)
    checkMasterToDelete | finally | key.fill(0)
    lock |  | dek?.fill(0)
    modifyData |  | val current = (_state.value as? VaultState.Unlocked)?.data ?: return@withLock false.also { key.fill(0) }
    modifyData | catch (e: Throwable) | key.fill(0)
    modifyData | if (next == null) | key.fill(0)
    addAttachment | finally | plain?.fill(0)
    openAttachment | catch (e: Throwable) | plain?.fill(0)
    openAttachment | if (epoch != since) | opened.fill(0)
    changeMaster | finally | key.fill(0)
    changeMaster | finally | newKey.fill(0)
    replace | catch (e: OutOfMemoryError) | key.fill(0)
    replace | catch (e: Throwable) | key.fill(0)
    replace | if (!written) | key.fill(0)
    importedNotOpened |  | key.fill(0)
""".trimIndent()
