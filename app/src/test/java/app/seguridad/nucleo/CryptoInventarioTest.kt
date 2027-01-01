// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import app.seguridad.crypto.Aead
import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.NONCE_BYTES
import app.seguridad.crypto.STREAM_PREFIX_BYTES
import app.seguridad.crypto.aead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * reference or through [Nucleo]; an import with another name is refused (M-1 of the review of task 1.8). They read the
 * code without comments and with a chain of calls in one line (RR-2 of the re-review), so neither hides a call.
 * [lasSieteFormasDeEsquivarloSeVen] and [lasFormasDelRepasoSeVen] try the ways round it that the two reviews found. The
 * function values that derive are looked for by their names (`kekDerive` and `vaultKekDerive` everywhere; `unlock` and `read`
 * only in the file that has each, [VALORES]; RB-1). A source check does not see a function value with a new name, reflection
 * nor a derivation written by hand.
 */
class CryptoInventarioTest {
    private val repo: File = generateSequence(File(".").absoluteFile) { it.parentFile }.first { File(it, "nucleo/Cargo.toml").isFile }
    private val main = File(repo, "app/src/main/java/app/seguridad")

    /** Every main source, by its path under app/seguridad. A test changes a copy to see that a new call is found. */
    private val fuentes: Map<String, String> =
        main.walk().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }.associate { it.relativeTo(main).path to it.readText() }

    private val leidos = HashMap<String, List<String>>()

    /**
     * Code lines of every main source, as `path:trimmed line`, in file order: without comments ([SinComentarios]) nor
     * blank lines, one statement a line, and a line that goes on with the member access of the one before joined to it.
     */
    private fun lineasDeCodigo(de: Map<String, String> = fuentes): List<Pair<String, String>> = de.flatMap { (ruta, texto) ->
        leidos.getOrPut(texto) {
            val lineas = mutableListOf<String>()
            for (l in SinComentarios(texto).leer().lines().map { it.trim() }.filter { it.isNotEmpty() }) {
                val sigue = lineas.isNotEmpty() && (Regex("""^(\?\.|\.|::)""").containsMatchIn(l) || Regex("""(\.|::)$""").containsMatchIn(lineas.last()))
                if (sigue) lineas[lineas.lastIndex] += l else lineas += l
            }
            lineas
        }.map { ruta to it }
    }

    /**
     * Kotlin source without its comments (nested ones too) nor backticks, and with each «;» as a line end. Strings and
     * characters stay as they are, with the code of their templates read as code: a «//» inside one is not a comment.
     */
    internal class SinComentarios(private val t: String) {
        private var i = 0
        private val out = StringBuilder()

        fun leer(): String {
            codigo(enPlantilla = false)
            return out.toString()
        }

        private fun copia(n: Int = 1) {
            out.append(t, i, minOf(i + n, t.length))
            i = minOf(i + n, t.length)
        }

        /** Up to the end or, in a template, up to its «}» (not copied). */
        private fun codigo(enPlantilla: Boolean) {
            var abiertas = 0
            while (i < t.length) {
                when {
                    t.startsWith("//", i) -> while (i < t.length && t[i] != '\n') i++
                    t.startsWith("/*", i) -> comentario()
                    t.startsWith("\"\"\"", i) -> cadena("\"\"\"")
                    t[i] == '"' -> cadena("\"")
                    t[i] == '\'' -> {
                        copia(if (t.startsWith("\\", i + 1)) 3 else 2)
                        while (i < t.length && t[i] != '\'') copia()
                        copia()
                    }
                    t[i] == '`' -> i++
                    t[i] == ';' -> {
                        out.append('\n')
                        i++
                    }
                    t[i] == '}' && enPlantilla && abiertas == 0 -> return
                    else -> {
                        if (t[i] == '{') abiertas++
                        if (t[i] == '}') abiertas--
                        copia()
                    }
                }
            }
        }

        private fun comentario() {
            var dentro = 0
            do {
                when {
                    t.startsWith("/*", i) -> { dentro++; i += 2 }
                    t.startsWith("*/", i) -> { dentro--; i += 2 }
                    else -> i++
                }
            } while (dentro > 0 && i < t.length)
            out.append(' ')
        }

        private fun cadena(comilla: String) {
            copia(comilla.length)
            while (i < t.length && !t.startsWith(comilla, i)) {
                when {
                    comilla.length == 1 && t[i] == '\\' -> copia(2)
                    t.startsWith("\${", i) -> {
                        copia(2)
                        codigo(enPlantilla = true)
                        copia()
                    }
                    else -> copia()
                }
            }
            copia(comilla.length)
            // A raw string may end in quotes of its own: «""""» is one and the end.
            while (comilla.length == 3 && i < t.length && t[i] == '"') copia()
        }
    }

    /** The core's own files declare the calls; what goes through them is looked for everywhere else. */
    private val delNucleo = (listOf("Nucleo", "NucleoNativo") + CARRILES.split("|")).map { "nucleo/$it.kt" }.toSet()

    /**
     * The ways a call could hide from a search by its name: an import with another name of anything an inventory looks for,
     * a member of [Nucleo] or of VaultCrypto imported by itself, VaultCrypto as a value (`with`, `apply`, a typealias, an
     * extension…: anything but the name of one of its members after it), and [Nucleo]'s AEAD and derivations, or the bridge,
     * used past `crypto/`. The lanes of part 2 are called from the formats themselves, so only their other names, their members
     * imported and their values hide a call; each call is listed ([inicioDeDerivacion]).
     */
    internal fun escondites(de: Map<String, String>): List<String> {
        val suelto = Regex("""(?<!\bobject )\bVaultCrypto\b(?!\s*(\.|::)\s*(${miembrosDeVaultCrypto(de).joinToString("|")})\b)""")
        return lineasDeCodigo(de).filter { it.first !in delNucleo }.mapNotNull { (ruta, l) -> escondite(ruta, l, suelto) }
    }

    private fun escondite(ruta: String, l: String, suelto: Regex): String? =
        when {
            Regex("""^import\s.*\bVaultCrypto\s*\.""").containsMatchIn(l) -> "$ruta: a member of VaultCrypto: $l"
            !l.startsWith("import ") && suelto.containsMatchIn(l) -> "$ruta: VaultCrypto as a value: $l"
            Regex("""^import\s+app\.seguridad\.\S*\.($NOMBRES|VaultCrypto|KdfLock|Nucleo|NucleoNativo|$CARRILES)\s+as\s""").containsMatchIn(l) -> "$ruta: another name: $l"
            Regex("""^import\s+app\.seguridad\.nucleo\.(Nucleo|NucleoNativo|$CARRILES)\.""").containsMatchIn(l) -> "$ruta: a member of the core: $l"
            Regex("""\bNucleoNativo\b""").containsMatchIn(l) -> "$ruta: the bridge: $l"
            !l.startsWith("import ") && Regex("""\b($CARRILES)\b(?!\s*(\.|::)\s*\w)""").containsMatchIn(l) -> "$ruta: a lane as a value: $l"
            !ruta.startsWith("crypto/") && Regex("""\bNucleo\s*(\.|::)\s*(aead|argon2id\w*|scrypt|pbkdf2)\b""").containsMatchIn(l) -> "$ruta: past crypto/: $l"
            else -> null
        }

    /** The names declared in `object VaultCrypto`. */
    private fun miembrosDeVaultCrypto(de: Map<String, String>): List<String> {
        val codigo = lineasDeCodigo(de).filter { it.first == "vault/Vault.kt" }.joinToString("\n") { it.second }
        val miembros = Regex("""\b(?:fun|val|var) (\w+)""").findAll(bloque(codigo, "\nobject VaultCrypto {")).map { it.groupValues[1] }.distinct().toList()
        assertTrue("the members of VaultCrypto are read", miembros.containsAll(DE_LA_BOVEDA.split("|") - "afterMasterUnlock\\w*"))
        return miembros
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

    /** Every line of the app that calls `aead` or a lane of the bridge (M-4 of the review of task 2.3), by file, and the source of its nonce (all 12 bytes). */
    private val llamadasAead = mapOf(
        // The facade itself: the nonce is its caller's, one of these. The texts seal in the core since task 2.4: newHeader
        // draws NONCE_BYTES and Rust takes no other size (TextoDiferencialTest.argumentosQueNoValen).
        "crypto/Crypto.kt" to listOf(
            "return Nucleo.aead(alg.id.toInt(), encrypt, key, nonce, aad, input)",
            "NucleoFormatos.textoCifrar(",
            "val plain = Nucleo.llamar(contexto) { NucleoFormatos.textoAbrir(token.toCharArray(), secret.tipo, secret.contrasena, secret.clave, heapKiB) }",
        ),
        // The files seal in the core since task 2.5: it makes each nonce from the prefix of the header and its own counter
        // (`nonce` in nucleo/src/formato/flujo.rs, el_nonce_es_prefijo_contador_y_ultimo); newHeader draws the prefix.
        "crypto/FileCrypto.kt" to listOf(
            flujoConCerrojo("Cifrar", "aad"), flujoSinCerrojo("Cifrar", "aad"), flujoConCerrojo("Abrir", "fixed"), flujoSinCerrojo("Abrir", "fixed"),
        ) + DEL_FLUJO,
        // The files for a contact seal in the core too (task 2.12), as those of FileCrypto.kt: the prefix is drawn here, and Rust takes no
        // other size.
        "crypto/pk/FileMessage.kt" to DE_LOS_ARCHIVOS,
        // The identity: its keys, a signature, its check and the fingerprint. No cipher and no nonce.
        "crypto/pk/Identity.kt" to DE_LA_IDENTIDAD,
        "crypto/pk/Card.kt" to DE_LAS_TARJETAS,
        // The signed texts and files (task 2.9): no cipher and no nonce either.
        "crypto/pk/Signatures.kt" to DE_LAS_FIRMAS,
        // The messages (task 2.11): their cipher is that of HPKE, which makes its own nonce, and each secret seals once.
        "crypto/pk/Message.kt" to DE_LOS_MENSAJES,
        // randomBytes(NONCE_BYTES), and the first NONCE_BYTES of a file of at least NONCE_BYTES + TAG_BYTES.
        "vault/Attachments.kt" to listOf(
            "val sealed = nonce + aead(Aead.AES_256_GCM, true, key, nonce, aad(id), plain)",
            "val plain = aead(Aead.AES_256_GCM, false, key, sealed.copyOfRange(0, NONCE_BYTES), aad(ref.id), sealed.copyOfRange(NONCE_BYTES, sealed.size))",
        ),
        // The vault seals in the core since task 2.6: Vault.kt draws NONCE_BYTES and Rust takes no other size
        // (SobreDiferencialTest.losCodigos); on opening, Rust takes the nonce from what is sealed.
        "vault/Vault.kt" to listOf(ABRIR_CLAVE, ENVOLVER_CLAVE, ABRIR_DATOS, SELLAR_DATOS),
        // The open vault (part 3, task 3.12): its nonces are the core's own, from the system's random bytes (`nucleo/src/boveda/sesion.rs`).
        "vault/SesionBoveda.kt" to listOf(RESERVAR, BLOQUEAR),
    )

    /** What is wrong with the calls of `aead` in [de]: one not listed, one gone or repeated, or a way to hide one. */
    private fun problemasDeAead(de: Map<String, String>): List<String> =
        escondites(de) + diferencias(
            llamadas(de, Regex("""\baead\s*\(|::\s*aead\b|$DE_UN_CARRIL""")),
            llamadasAead.flatMap { (ruta, lineas) -> lineas.map { ruta to it } }.associateWith { 1 },
        )

    @Test
    fun cadaLlamadaAAeadDaUnNonceDe12Bytes() {
        assertEquals("every call of aead is listed, with where its nonce comes from", emptyList<String>(), problemasDeAead(fuentes))
        // Where the nonces come from: 12 bytes each.
        assertEquals(12, NONCE_BYTES)
        assertEquals(7, STREAM_PREFIX_BYTES)
        // The one of each record of a file is the core's: `[u8; 12]` in nucleo/src/formato/flujo.rs, with its own tests.
        val crypto = File(main, "crypto/Crypto.kt").readText()
        assertTrue("a text's nonce is NONCE_BYTES", "fun nonceSize(kind: Byte) = if (kind == KIND_FILE) STREAM_PREFIX_BYTES else NONCE_BYTES" in crypto)
        assertTrue("and is drawn at that size", "nonce = randomBytes(Header.nonceSize(kind), random)" in crypto)
        assertTrue("and read at that size", "val nonce = ByteArray(nonceSize(kind)).also { buf.get(it) }" in crypto)
        val fileMessage = File(main, "crypto/pk/FileMessage.kt").readText()
        assertTrue("FileMessage checks its prefix", "streamPrefix.size != STREAM_PREFIX_BYTES) throw CryptoFailure(CANNOT_ENCRYPT_FILE)" in fileMessage)
        assertTrue("and draws it", "val streamPrefix = randomBytes(STREAM_PREFIX_BYTES, random)" in fileMessage)
        val adjuntos = File(main, "vault/Attachments.kt").readText()
        assertTrue("Attachments.kt draws NONCE_BYTES", "val nonce = randomBytes(NONCE_BYTES" in adjuntos)
        assertTrue("Attachments.kt checks the size before slicing", Regex("""size < NONCE_BYTES \+ TAG_BYTES""").containsMatchIn(adjuntos))
        val boveda = File(main, "vault/Vault.kt").readText()
        assertEquals("Vault.kt draws NONCE_BYTES for the key and for the data", 2, boveda.split("val nonce = randomBytes(NONCE_BYTES, random)").size - 1)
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

        /** In crypto/FileCrypto.kt: only the key of a password derives, where the flow is made. */
        FILE_KEY,

        /** In what calls it: this is a definition of `crypto/`, the vault or a reader, and every line that calls it is listed too. */
        EN_QUIEN_LA_LLAMA,

        /** Nowhere: a method of a lane that derives nothing. It cannot take a password (M-4 of the review of task 2.3). */
        NO_DERIVA,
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
        Derivacion("crypto/Crypto.kt", "encryptText(plain, Secret.Password(password), alg, kdf, random)", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("crypto/Crypto.kt", "fun decryptText(token: String, password: CharArray): String = decryptText(token, Secret.Password(password))", Guarda.EN_QUIEN_LA_LLAMA),
        // The texts, whole in the core (task 2.4): encryptText and decryptText, listed below where they are called.
        Derivacion("crypto/Crypto.kt", "NucleoFormatos.textoCifrar(", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("crypto/Crypto.kt", "val plain = Nucleo.llamar(contexto) { NucleoFormatos.textoAbrir(token.toCharArray(), secret.tipo, secret.contrasena, secret.clave, heapKiB) }", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("crypto/FileCrypto.kt", flujoConCerrojo("Cifrar", "aad"), Guarda.AQUI, "KdfLock.deriveBlocking("),
        Derivacion("crypto/FileCrypto.kt", flujoConCerrojo("Abrir", "fixed"), Guarda.AQUI, "KdfLock.deriveBlocking("),
        // With a key: the other branch of the same `if` (NucleoFuenteTest.cadaManejadorSeSuelta reads which one it is).
        Derivacion("crypto/FileCrypto.kt", flujoSinCerrojo("Cifrar", "aad"), Guarda.AQUI, "else"),
        Derivacion("crypto/FileCrypto.kt", flujoSinCerrojo("Abrir", "fixed"), Guarda.AQUI, "else"),
        Derivacion("crypto/FileCrypto.kt", ") = encryptStream(input, output, name, Secret.Password(password), alg, kdf, random)", Guarda.FILE_KEY),
        Derivacion("crypto/FileCrypto.kt", "decryptStream(input, output, Secret.Password(password))", Guarda.FILE_KEY),
        *DEL_FLUJO.map { Derivacion("crypto/FileCrypto.kt", it, Guarda.NO_DERIVA) }.toTypedArray(),
        // The vault's own: VaultCrypto, called only from VaultStore and BackupCheck (below).
        Derivacion("vault/Vault.kt", "val EXISTING_DERIVE: KekDerive = { m, use, s, p, f, dek, n -> wrapKey(m, use, s, p, f, dek, n) }", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("vault/Vault.kt", ENVOLVER_CLAVE, Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("vault/Vault.kt", ABRIR_CLAVE, Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("vault/Vault.kt", "derive: KekDerive = EXISTING_DERIVE,", Guarda.EN_QUIEN_LA_LLAMA, veces = 3),
        // The data, with the data key: nothing derives.
        Derivacion("vault/Vault.kt", ABRIR_DATOS, Guarda.NO_DERIVA),
        Derivacion("vault/Vault.kt", SELLAR_DATOS, Guarda.NO_DERIVA),
        *DE_LA_IDENTIDAD.map { Derivacion("crypto/pk/Identity.kt", it, Guarda.NO_DERIVA) }.toTypedArray(),
        *DE_LAS_TARJETAS.map { Derivacion("crypto/pk/Card.kt", it, Guarda.NO_DERIVA) }.toTypedArray(),
        *DE_LOS_ARCHIVOS.map { Derivacion("crypto/pk/FileMessage.kt", it, Guarda.NO_DERIVA) }.toTypedArray(),
        *DE_LOS_MENSAJES.map { Derivacion("crypto/pk/Message.kt", it, Guarda.NO_DERIVA) }.toTypedArray(),
        *DE_LAS_FIRMAS.map { Derivacion("crypto/pk/Signatures.kt", it, Guarda.NO_DERIVA) }.toTypedArray(),
        Derivacion("vault/Vault.kt", "): VaultFile = afterMasterUnlockWithData(file, dek, master, now, kdf, random, prepare, derive, onCostKept).file", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("vault/Vault.kt", "): Pair<VaultFile, ByteArray> = createWithData(master, now, kdf, random, name).let { it.file to it.dek }", Guarda.EN_QUIEN_LA_LLAMA),
        // The two defaults that only tests change: the Argon2id of VaultStore's wrap again, run inside its derive.
        Derivacion("vault/VaultStore.kt", "private val kekDerive: KekDerive = EXISTING_DERIVE,", Guarda.EN_EL_ARCHIVO, "val unlocked = derive {"),
        Derivacion("AppContainer.kt", "private val vaultKekDerive: app.seguridad.vault.KekDerive = app.seguridad.vault.EXISTING_DERIVE,", Guarda.EN_QUIEN_LA_LLAMA),
        // VaultStore.derive is KdfLock.derive(compute, block): create, unlock, confirm, delete, change, import.
        Derivacion("vault/VaultStore.kt", "private suspend fun <T> derive(block: () -> T): T = KdfLock.derive(compute, block)", Guarda.AQUI, "KdfLock.derive(compute, block)"),
        Derivacion("vault/VaultStore.kt", "val new = derive { VaultCrypto.createWithData(master, now(), kdf(), name = name) }", Guarda.AQUI, "derive { VaultCrypto.createWithData("),
        Derivacion("vault/VaultStore.kt", "val key = derive { VaultCrypto.unlock(v, master) }", Guarda.AQUI, "derive { VaultCrypto.unlock(", veces = 3),
        Derivacion("vault/VaultStore.kt", "derive { VaultCrypto.changeMaster(v, key, newMaster, now(), kdf()) }", Guarda.AQUI, "derive { VaultCrypto.changeMaster("),
        Derivacion("vault/VaultStore.kt", "val key = derive { VaultCrypto.unlock(incoming, master) }", Guarda.AQUI, "derive { VaultCrypto.unlock("),
        // Its wrap again (kekDerive) runs inside the derive of the line before.
        Derivacion("vault/VaultStore.kt", "VaultCrypto.afterMasterUnlockWithData(", Guarda.AQUI, "= derive {", veces = 2),
        Derivacion("vault/VaultStore.kt", "derive = kekDerive, onCostKept = { costKept = true },", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("vault/VaultStore.kt", "derive = kekDerive, onCostKept = { costKept = true }, copy = true,", Guarda.EN_QUIEN_LA_LLAMA),
        Derivacion("AppContainer.kt", "kekDerive = vaultKekDerive,", Guarda.EN_QUIEN_LA_LLAMA),
        // The open vault in the core (part 3, task 3.12): what derives runs in SesionBoveda.derivar, on the core's thread.
        Derivacion("vault/SesionBoveda.kt", "suspend fun <T> derivar(borrar: (T) -> Unit, block: (Long) -> T): T = KdfLock.derive(hilo, borrar) { block(id) }", Guarda.AQUI, "KdfLock.derive(hilo, borrar) {"),
        Derivacion("vault/SesionBoveda.kt", RESERVAR, Guarda.NO_DERIVA),
        Derivacion("vault/SesionBoveda.kt", BLOQUEAR, Guarda.NO_DERIVA),
        // «Comprobar una copia»: the default unlock, run inside KdfLock.derive(compute) { key = unlock(...) }.
        Derivacion("vault/BackupCheck.kt", "unlock: (VaultFile, CharArray) -> ByteArray = { file, pw -> VaultCrypto.unlock(file, pw) },", Guarda.EN_EL_ARCHIVO, "KdfLock.derive(compute) { key = unlock(incoming, master) }"),
        Derivacion("vault/BackupCheck.kt", "KdfLock.derive(compute) { key = unlock(incoming, master) }", Guarda.AQUI, "KdfLock.derive(compute) {"),
        // «Cifrar texto»: encryptText and decryptText inside KdfLock.derive(Dispatchers.Default).
        Derivacion("ui/screens/SecurityToolsScreen.kt", "val result = KdfLock.derive(Dispatchers.Default) {", Guarda.AQUI, "KdfLock.derive(Dispatchers.Default) {"),
        Derivacion("ui/screens/SecurityToolsScreen.kt", "if (encryptNow) encryptText(plainNow, secret, algNow, kdf) else decryptText(inputNow, secret)", Guarda.AQUI, "val result = KdfLock.derive(Dispatchers.Default) {"),
        // «Cifrar archivo»: the key of a password where the flow is made, KdfLock.deriveBlocking (never on the main thread).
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

    /**
     * Where a derivation can start, or its lock is taken: qualified or not, called or as a reference. Of a lane, any member but
     * those that only release a handle.
     */
    private val inicioDeDerivacion = Regex(
        """\bVaultCrypto\s*(\.|::)\s*($DE_LA_BOVEDA)\b|\b($DERIVAN)\s*\(|::\s*($DERIVAN)\b|\b(EXISTING_DERIVE|kekDerive|vaultKekDerive)\b|\bKdfLock\s*(\.|::)\s*(derive|deriveBlocking)\b|""" +
            DE_UN_CARRIL,
    )

    /** The same inside vault/Vault.kt, where VaultCrypto calls its own without its name. */
    private val inicioEnLaBoveda = Regex("""${inicioDeDerivacion.pattern}|\b($DE_LA_BOVEDA)\s*\(""")

    private fun derivacionesDe(de: Map<String, String>): Map<Pair<String, String>, Int> =
        de.keys.map { ruta ->
            val busca = when (ruta) {
                "vault/Vault.kt" -> inicioEnLaBoveda
                // RB-1: a value that derives, called by its name (not a member of something else: «input.read()»).
                in VALORES -> Regex("""${inicioDeDerivacion.pattern}|(?<![\w.])${VALORES[ruta]}\s*(\(|\.\s*invoke\b)""")
                else -> inicioDeDerivacion
            }
            llamadas(mapOf(ruta to de.getValue(ruta)), busca)
        }.fold(emptyMap()) { a, b -> a + b }

    /** What is wrong with the derivations in [de]: one not listed, gone or repeated, one without its lock, or a way to hide one. */
    private fun problemasDeDerivacion(de: Map<String, String>, derivaciones: List<Derivacion> = this.derivaciones): List<String> {
        val problemas = (escondites(de) + diferencias(derivacionesDe(de), derivaciones.associate { (it.ruta to it.linea) to it.veces })).toMutableList()
        for (d in derivaciones) {
            val lineas = lineasDeCodigo(de).filter { it.first == d.ruta }.map { it.second }
            for (i in lineas.indices.filter { lineas[it] == d.linea }) {
                val conGuarda = when (d.donde) {
                    Guarda.AQUI -> d.guarda in lineas[i] || d.guarda in lineas.getOrElse(i - 1) { "" }
                    Guarda.EN_EL_ARCHIVO -> lineas.any { d.guarda in it }
                    Guarda.FILE_KEY -> listOf(flujoConCerrojo("Cifrar", "aad"), flujoConCerrojo("Abrir", "fixed")).all { it in de.getValue("crypto/FileCrypto.kt") }
                    Guarda.EN_QUIEN_LA_LLAMA -> true
                    Guarda.NO_DERIVA -> sinContrasena(lineas[i], de)
                }
                if (!conGuarda) problemas += "${d.ruta}: «${d.linea}» does not run under «${d.guarda}»"
            }
        }
        // The engines of Bouncy Castle, only behind the functions listed above, and those of javax, nowhere: the only
        // SecretKeyFactory of the app reads what the Keystore says of a key (its plain import derives nothing).
        val motor = Regex("""\b(Argon2BytesGenerator|PKCS\w+ParametersGenerator|SCrypt|BCrypt|PBEKeySpec|SecretKeyFactory)\b""")
        val delKeystore = Regex("""^import javax\.crypto\.SecretKeyFactory$|\bSecretKeyFactory\.getInstance\(key\.algorithm, "AndroidKeyStore"\)""")
        val motores = lineasDeCodigo(de).filter { (_, l) -> motor.containsMatchIn(l) && !delKeystore.containsMatchIn(l) }.map { it.first }.toSet()
        if (motores != setOf("imports/ImportKdf.kt", "tools/slip39/Slip39.kt")) problemas += "the files with a key derivation engine: $motores"
        return problemas
    }

    /** Whether [linea] only calls methods of the lanes, all declared without a password. */
    private fun sinContrasena(linea: String, de: Map<String, String>): Boolean {
        val metodos = Regex(DE_UN_CARRIL).findAll(linea).map { it.value.split(Regex("""\s*(\.|::)\s*""")) }.toList()
        val soloCarriles = !Regex(inicioDeDerivacion.pattern.removeSuffix("|$DE_UN_CARRIL")).containsMatchIn(linea)
        return soloCarriles && metodos.isNotEmpty() && metodos.all { (clase, metodo) ->
            val entran = Regex("""external fun $metodo\(([^)]*)\)""").find(de.getValue("nucleo/$clase.kt"))?.groupValues?.get(1)
            entran != null && !entran.tomaContrasena()
        }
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
        for ((sentido, cabecera) in listOf("Cifrar" to "aad", "Abrir" to "fixed")) {
            val dos = listOf("if (secret is Secret.Password)", flujoConCerrojo(sentido, cabecera), "else", flujoSinCerrojo(sentido, cabecera), "},")
            assertTrue(sentido, dos.joinToString("\n") in fileCrypto.lines().joinToString("\n") { it.trim() })
        }
        val kdfLock = File(main, "crypto/KdfLock.kt").readText()
        assertTrue("check(!isMainThread()) { \"A key derivation must not wait on the main thread\" }" in kdfLock)
    }

    /** A copy of the sources with a new function in [ruta] that has [codigo], and [import] if any. */
    private fun con(ruta: String, codigo: String, import: String = ""): Map<String, String> {
        val texto = fuentes.getValue(ruta)
        val conImport = if (import.isEmpty()) texto else texto.replaceFirst("\nimport ", "\n$import\nimport ")
        assertTrue("the import goes in", import.isEmpty() || conImport != texto)
        return fuentes + (ruta to "$conImport\nprivate fun nueva() {\n    $codigo\n}\n")
    }

    /**
     * M-1 of the review of task 1.8: the seven ways it found to add a call without either inventory seeing it, each on a
     * copy of the sources, and three more of the same kind.
     */
    @Test
    fun lasSieteFormasDeEsquivarloSeVen() {
        val aead = mapOf(
            "1, qualified" to con("vault/Trash.kt", "app.seguridad.crypto.aead(alg, true, key, ByteArray(8), aad, plain)"),
            "2, the core's" to con("vault/Trash.kt", "Nucleo.aead(1, true, key, ByteArray(8), aad, plain)"),
            "3, another name" to con("vault/Trash.kt", "cifra(alg, true, key, ByteArray(8), aad, plain)", "import app.seguridad.crypto.aead as cifra"),
            "a reference" to con("vault/Trash.kt", "val cifra = ::aead"),
            "a line repeated" to con("vault/Vault.kt", SELLAR_DATOS),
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

    /** RR-2 of the re-review of task 1.8: the ways round it that were left, each on a copy of the sources, and some of the same kind. */
    @Test
    fun lasFormasDelRepasoSeVen() {
        val import = "import app.seguridad.vault.VaultCrypto"
        val derivacion = mapOf(
            "1, a member imported" to con("ui/screens/ImportScreen.kt", "unlock(v, m)", "$import.unlock"),
            "1, a member imported with another name" to con("ui/screens/ImportScreen.kt", "abre(v, m)", "$import.unlock as abre"),
            "2, in two lines" to con("vault/Trash.kt", "VaultCrypto\n        .unlock(v, m)"),
            "2, in two lines, after the dot" to con("vault/Trash.kt", "VaultCrypto.\n        unlock(v, m)"),
            "2, in two lines, in VaultStore" to con("vault/VaultStore.kt", "VaultCrypto\n        .changeMaster(v, key, m, 0L)"),
            "2, with a comment between" to con("vault/Trash.kt", "VaultCrypto // the vault's\n        .unlock(v, m)"),
            "3, with" to con("vault/Trash.kt", "with(VaultCrypto) { unlock(v, m) }"),
            "3, apply" to con("vault/Trash.kt", "VaultCrypto.apply { unlock(v, m) }"),
            "3, let" to con("vault/Trash.kt", "VaultCrypto.let { it.unlock(v, m) }"),
            "3, an extension" to con("vault/Trash.kt", "fun VaultCrypto.abre() = unlock(v, m)"),
            "3, a value" to con("vault/Trash.kt", "val c = VaultCrypto\n    c.unlock(v, m)"),
            "4, a typealias" to fuentes + ("vault/Trash.kt" to fuentes.getValue("vault/Trash.kt") + "\ntypealias Caja = app.seguridad.vault.VaultCrypto\n"),
            "5, after a comment" to con("vault/Trash.kt", "/* x */ argon2id(pw, salt, p, use = PasswordUse.EXISTING)"),
            "5, a comment inside the call" to con("vault/Trash.kt", "argon2id /* x */ (pw, salt, p)"),
            "5, a line that starts with *" to con("vault/Trash.kt", "val n = 2\n        * argon2id(pw, salt, p).size"),
            "5, after the end of a long comment" to con("vault/Trash.kt", "/*\n     * x\n     */ argon2id(pw, salt, p)"),
            "5, after a string with //" to con("vault/Trash.kt", "val u = \"https://x\"; argon2id(pw, salt, p)"),
            "6, SecretKeyFactory" to con("vault/Trash.kt", "javax.crypto.SecretKeyFactory.getInstance(\"PBKDF2WithHmacSHA256\")"),
            "6, SecretKeyFactory where the Keystore's is" to con("android/BiometricVault.kt", "SecretKeyFactory.getInstance(\"PBKDF2WithHmacSHA256\")"),
            "6, SecretKeyFactory with another name" to con("vault/Trash.kt", "F.getInstance(alg)", "import javax.crypto.SecretKeyFactory as F"),
            "a name in backticks" to con("vault/Trash.kt", "`argon2id`(pw, salt, p)"),
            "a new member of VaultCrypto" to fuentes + ("vault/Vault.kt" to fuentes.getValue("vault/Vault.kt").replaceFirst("object VaultCrypto {\n", "object VaultCrypto {\n    fun abre(v: VaultFile, m: CharArray) = unlock(v, m)\n")),
        )
        assertEquals("not seen", emptyList<String>(), derivacion.filter { (_, copia) -> problemasDeDerivacion(copia).isEmpty() }.keys.toList())
        val aead = mapOf(
            "5, after a comment" to con("vault/Trash.kt", "/* x */ aead(alg, true, key, ByteArray(8), aad, plain)"),
            "5, a line that starts with *" to con("vault/Trash.kt", "val n = 2\n        * aead(alg, true, key, ByteArray(8), aad, plain).size"),
            "the core's, in two lines" to con("vault/Trash.kt", "Nucleo\n        .aead(1, true, key, ByteArray(8), aad, plain)"),
        )
        assertEquals("not seen", emptyList<String>(), aead.filter { (_, copia) -> problemasDeAead(copia).isEmpty() }.keys.toList())
    }

    /**
     * RB-1 of the review of task 1.8 bis: a derivation started through a function value the app already has, by its name in
     * the file that has it, each on a copy of the sources. A function value with a new name is still not seen.
     */
    @Test
    fun losValoresFuncionQueDerivanSeVen() {
        val sondas = mapOf(
            "kekDerive" to con("vault/VaultStore.kt", "kekDerive(m, s, p)"),
            "kekDerive, invoke" to con("vault/VaultStore.kt", "kekDerive.invoke(m, s, p)"),
            "kekDerive, passed on" to con("vault/VaultStore.kt", "listOf(kekDerive).first()(m, s, p)"),
            "vaultKekDerive" to con("AppContainer.kt", "vaultKekDerive(m, s, p)"),
            "unlock" to con("vault/BackupCheck.kt", "unlock(v, m)"),
            "unlock, invoke" to con("vault/BackupCheck.kt", "unlock.invoke(v, m)"),
            "read" to con("ui/screens/ImportScreen.kt", "read()"),
            "read, invoke" to con("ui/screens/ImportScreen.kt", "read.invoke()"),
        )
        assertEquals("not seen", emptyList<String>(), sondas.filter { (_, copia) -> problemasDeDerivacion(copia).isEmpty() }.keys.toList())
        // Reading a stream is not a derivation.
        assertEquals(emptyList<String>(), problemasDeDerivacion(con("ui/screens/ImportScreen.kt", "input.read()")))
    }

    /**
     * 3.0, part 2: the lanes of the bridge (task 2.3) derive too, so every member of theirs that is used is listed, unless its
     * name says that it only releases a handle. A new one fails here until it is listed, whether it derives or not.
     */
    @Test
    fun losCarrilesDelPuenteSeVen() {
        val sondas = listOf("NucleoFormatos" to "textoAbrir", "NucleoBoveda" to "bovedaAbrirClave", "NucleoPk" to "loQueSea", "NucleoSesion" to "sesionNuevaMaestra").flatMap { (clase, metodo) ->
            val import = "import app.seguridad.nucleo.$clase"
            listOf(
                "called" to con("vault/Trash.kt", "$clase.$metodo(t, 0, pw)", import),
                "qualified" to con("vault/Trash.kt", "app.seguridad.nucleo.$clase.$metodo(t, 0, pw)"),
                "in crypto/" to con("crypto/Crypto.kt", "Nucleo.llamar(Nucleo.Contexto.OTRA) { $clase.$metodo(t, 0, pw) }"),
                "in the vault" to con("vault/Vault.kt", "$clase.$metodo(t, 0, pw)"),
                "in two lines" to con("vault/Trash.kt", "$clase\n        .$metodo(t, 0, pw)"),
                "a reference" to con("vault/Trash.kt", "val f = $clase::$metodo"),
                "another name" to con("vault/Trash.kt", "C.$metodo(t, 0, pw)", "$import as C"),
                "a member imported" to con("vault/Trash.kt", "$metodo(t, 0, pw)", "$import.$metodo"),
                "all its members imported" to con("vault/Trash.kt", "$metodo(t, 0, pw)", "$import.*"),
                "with" to con("vault/Trash.kt", "with($clase) { $metodo(t, 0, pw) }"),
                "run" to con("vault/Trash.kt", "$clase.run { $metodo(t, 0, pw) }"),
                "a value" to con("vault/Trash.kt", "val c = $clase\n    c.$metodo(t, 0, pw)"),
                "a typealias" to fuentes + ("vault/Trash.kt" to fuentes.getValue("vault/Trash.kt") + "\ntypealias Caja = app.seguridad.nucleo.$clase\n"),
            ).map { (forma, copia) -> "$clase, $forma" to copia }
        }
        assertEquals("not seen", emptyList<String>(), sondas.filter { (_, copia) -> problemasDeDerivacion(copia).isEmpty() }.map { it.first })
        // M-4 of the review of task 2.3: they cipher too.
        assertEquals("not seen by the ciphers", emptyList<String>(), sondas.filter { (_, copia) -> problemasDeAead(copia).isEmpty() }.map { it.first })
        // M-2: what ends a file for a contact checks its signature, and is no release.
        assertTrue("Cerrar", problemasDeDerivacion(con("vault/Trash.kt", "NucleoPk.contactoCerrar(id)")).isNotEmpty())
        // M-4: a method with a password is not one that derives nothing, whatever the list says.
        val carril = fuentes.getValue("nucleo/NucleoFormatos.kt")
        val otros = fuentes + ("nucleo/NucleoFormatos.kt" to carril.trimEnd().removeSuffix("}") +
            "    @JvmStatic external fun flujoLote(id: Long, a: ByteArray): Int\n    @JvmStatic external fun leer(token: CharArray): Int\n    @JvmStatic external fun otro(pw: CharArray?): Int\n}\n")
        fun apuntada(linea: String) = problemasDeDerivacion(
            otros + con("vault/Trash.kt", linea).filterKeys { it == "vault/Trash.kt" },
            derivaciones + Derivacion("vault/Trash.kt", linea, Guarda.NO_DERIVA),
        )
        for (l in listOf("NucleoFormatos.flujoLote(id, a)", "NucleoFormatos.leer(t)")) assertEquals(l, emptyList<String>(), apuntada(l))
        for (l in listOf("NucleoFormatos.textoAbrir(t, 0, pw)", "NucleoFormatos.otro(null)", "NucleoFormatos.noEsta(a)", "argon2id(NucleoFormatos.flujoLote(id, a))"))
            assertTrue(l, apuntada(l).isNotEmpty())
        // Releasing a handle derives nothing, and neither does the import.
        assertEquals(emptyList<String>(), problemasDeDerivacion(con("vault/Trash.kt", "NucleoFormatos.flujoSoltar(id)", "import app.seguridad.nucleo.NucleoFormatos")))
    }

    /**
     * Part 3, task 3.12: the entries of the open vault that derive are those with a master, and a line that calls one can never be listed as one
     * that derives nothing.
     */
    @Test
    fun lasDeLaSesionQueDerivan() {
        val carril = fuentes.getValue("nucleo/NucleoSesion.kt")
        val metodos = Regex("""external fun (\w+)\(([^)]*)\)""").findAll(carril).associate { it.groupValues[1] to it.groupValues[2] }
        val derivan = setOf("sesionNuevaCreada", "sesionNuevaMaestra", "sesionNuevaImportada", "sesionComprobarMaestra", "sesionNombreConMaestra", "sesionCambiarMaestra")
        assertEquals(derivan, metodos.filterValues { it.tomaContrasena() }.keys)
        assertEquals(23, metodos.size)
        // Releasing one is no call of a lane at all (SOLO_SUELTAN).
        for (m in metodos.keys - "sesionSoltar") assertEquals(m, m !in derivan, sinContrasena("s.usar({ }) { NucleoSesion.$m(it) }", fuentes))
    }

    /** What is not a call stays out: a comment that names one, and a listed call with a comment or in two lines. */
    @Test
    fun unComentarioNoEsUnaLlamada() {
        for (c in listOf("// argon2id(pw)", "/* VaultCrypto */", "/* a /* nested */ argon2id(pw) */", "val x = 1 // aead(alg)", "/**\n     * [VaultCrypto] and aead(alg)\n     */")) {
            assertEquals(c, emptyList<String>(), problemasDeDerivacion(con("vault/Trash.kt", c)) + problemasDeAead(con("vault/Trash.kt", c)))
        }
        val store = fuentes.getValue("vault/VaultStore.kt")
        val partida = store.replaceFirst("derive { VaultCrypto.unlock(v, master) }", "derive { VaultCrypto // the same call\n                .unlock(v, master) }")
        assertTrue("the call is split", partida != store)
        assertEquals(emptyList<String>(), problemasDeDerivacion(fuentes + ("vault/VaultStore.kt" to partida)))
    }

    /** The reader of the sources itself: strings stay whole, with their templates, and what looks like a comment in them. */
    @Test
    fun elCodigoSeLeeSinComentariosYConLasLineasUnidas() {
        val q = "\"\"\""
        val casos = mapOf(
            "a /* b /* c */ d */ e // f" to listOf("a   e"),
            "val u = \"http://x/*\" // y" to listOf("val u = \"http://x/*\""),
            "\"\\\"//\" + '\"' + '\\'' // z" to listOf("\"\\\"//\" + '\"' + '\\''"),
            "\"\${if (a) \"//\" else f(\"}\") /* c */}//\" // z" to listOf("\"\${if (a) \"//\" else f(\"}\")  }//\""),
            "$q//\"\n/*$q; g()" to listOf("$q//\"", "/*$q", "g()"),
            "a\n\n  // x\n  .b()\n  ?.c()\nd.\n  e()" to listOf("a.b()?.c()", "d.e()"),
        )
        for ((texto, lineas) in casos) assertEquals(texto, lineas, lineasDeCodigo(mapOf("x.kt" to texto)).map { it.second })
    }

    private companion object {
        /** The four calls of the vault to its lane (task 2.6), the whole lines. */
        const val ABRIR_CLAVE = "NucleoBoveda.bovedaAbrirClave(master, salt, appHeapKiB(), open.numbers, open.format, open.salt, wrapped)"
        const val ENVOLVER_CLAVE = "NucleoBoveda.bovedaEnvolverClave(master, Nucleo.usoDelPuente(use), salt, appHeapKiB(), open.numbers, open.format, open.salt, dek, nonce)"
        const val ABRIR_DATOS = "val plain = Nucleo.llamar(NO_DERIVATION) { NucleoBoveda.bovedaAbrirDatos(dek, open.numbers, open.format, open.salt, sealed, version) }"
        /** Task 2.8: HKDF of a seed of 32 random bytes, which has no password and no cost. */
        val DE_LA_IDENTIDAD = listOf(
            "manejador = Nucleo.llamar(Nucleo.Contexto.OTRA) { NucleoPk.identidadNueva(seed, edPublicBytes, kemPublicBytes) }",
            "return conSuNumero(Nucleo.Contexto.OTRA) { id -> NucleoPk.identidadFirmar(id, etiqueta, data) }",
            "return Nucleo.llamar(Nucleo.Contexto.OTRA) { NucleoPk.firmaVerificar(edPublic, etiqueta, data, sig) }",
            "return Nucleo.llamar(Nucleo.Contexto.OTRA) { NucleoPk.huella(edPublic, kemPublic) }.decodeToString()",
        )
        /** Task 2.10: the cards, which are signed and checked. */
        val DE_LAS_TARJETAS = listOf(
            "return conSuNumero(CARD) { id -> NucleoPk.tarjetaEscribir(id, nameBytes) }",
            "Nucleo.llamar(CARD) { NucleoPk.tarjetaNombre(nameBytes) }.decodeToString()",
            "val name = Nucleo.llamar(CARD) { NucleoPk.tarjetaLeer(bytes, edPublic, kemPublic) }",
        )

        /** Task 2.11: the messages for a contact. Their `CharArray` is the text. */
        val DE_LOS_MENSAJES = listOf(
            "val encrypt = { id: Long -> NucleoPk.mensajeCifrar(sender != null, id, chars, recipient.edPublic, recipient.kemPublic, ikmE) }",
            "me.conSuNumero(OPENING) { id -> NucleoPk.mensajeAbrir(id, raw, signer) }",
        )

        /** Task 2.12: the files for a contact, whose key comes from HPKE and stays in the core. */
        val DE_LOS_ARCHIVOS = listOf(
            "crear = { Nucleo.llamar(ENCRYPTING_FILE) { NucleoPk.contactoNuevoCifrar(recipient.edPublic, recipient.kemPublic, signerEd, ikmE, streamPrefix, header) } },",
            "val sealed0 = Nucleo.llamar(ENCRYPTING_FILE) { NucleoPk.contactoNombre(id, nameBytes) }",
            "val sealed = Nucleo.llamar(ENCRYPTING_FILE) { NucleoFormatos.flujoLote(id, record, n, last, record) }",
            "val close = { signer: Long -> NucleoPk.contactoCerrar(id, signer, ByteArray(0)) }",
            "crear = { me.conSuNumero(OPENING_FILE) { yo -> NucleoPk.contactoNuevoAbrir(yo, header) } },",
            "val plain0 = Nucleo.llamar(OPENING_FILE) { NucleoPk.contactoNombre(id, sealed0) }",
            "Nucleo.llamar(OPENING_FILE) { NucleoPk.contactoCerrar(id, 0, final) }",
            "val plain = Nucleo.llamar(OPENING_FILE) { NucleoFormatos.flujoLote(id, window, length, length < RECORD_BYTES, window) }",
        )

        /** Task 2.9: the signed texts and files. Their `CharArray` is a text to sign or to check, not a password. */
        val DE_LAS_FIRMAS = listOf(
            "text(Nucleo.conSecreto(text.toCharArray()) { chars -> me.conSuNumero(SIGNING_TEXT) { id -> NucleoPk.textoFirmar(id, chars) } })",
            "val signed = Nucleo.conSecreto(block.toCharArray()) { chars -> Nucleo.llamar(CHECKING_TEXT) { NucleoPk.textoVerificar(chars, signerEd) } }",
            "crear = { Nucleo.llamar(Nucleo.Contexto.OTRA) { NucleoPk.firmaArchivoNueva() } },",
            "me.conSuNumero(Nucleo.Contexto.OTRA) { yo -> NucleoPk.firmaArchivoFirmar(id, yo) }",
            "crear = { Nucleo.llamar(CHECKING_FILE) { NucleoPk.firmaArchivoNuevaVerificar(sig) } },",
            "Nucleo.llamar(CHECKING_FILE) { NucleoPk.firmaArchivoVerificar(id) }",
            "Nucleo.llamar(Nucleo.Contexto.OTRA) { NucleoPk.firmaArchivoDatos(id, chunk, n) }",
        )
        const val SELLAR_DATOS = "b64.encodeToString(Nucleo.llamar(NO_DERIVATION) { NucleoBoveda.bovedaSellarDatos(dek, open.numbers, open.format, open.salt, plain, nonce) })"

        /** The lines of vault/SesionBoveda.kt that call the core, but the release. */
        const val RESERVAR = "Nucleo.llamar(Nucleo.Contexto.OTRA) { conDueno(NucleoSesion.sesionReservar(), hilo) }.also { hecha = it }"
        const val BLOQUEAR = "fun bloquear(guarda: Boolean) = NucleoSesion.sesionBloquear(id, guarda)"

        /** The functions that derive a key from a password, or call one that does. */
        const val DERIVAN = "encryptText|decryptText|encryptStream|decryptStream|argon2id\\w*|scrypt\\w*|pbkdf2\\w*|" +
            "readImport|openAegis|openTwoFas|openBitwarden|splitSecret|combineShares|feistel"

        /** The classes of the bridge of parts 2 and 3, one per lane (task 2.3). */
        const val CARRILES = "NucleoFormatos|NucleoBoveda|NucleoPk|NucleoSesion"

        /** The members of a lane that release a handle, by the names NucleoFuenteTest asks for (`cadaManejadorSeSuelta`). */
        const val SOLO_SUELTAN = "\\w*[Ss]oltar"

        /** Any other member of a lane. */
        const val DE_UN_CARRIL = "\\b($CARRILES)\\s*(\\.|::)\\s*(?!$SOLO_SUELTAN\\b)\\w+"

        /** The members of VaultCrypto that derive. */
        const val DE_LA_BOVEDA = "create|createWithData|unlock|changeMaster|afterMasterUnlock\\w*"

        /** The function values that derive and have a common name, each in its file only. */
        val VALORES = mapOf("vault/BackupCheck.kt" to "unlock", "ui/screens/ImportScreen.kt" to "read")
        const val NOMBRES = "aead|$DERIVAN|EXISTING_DERIVE"

        /** The two lines of crypto/FileCrypto.kt that make a flow, with a password and with a key. */
        fun flujoSinCerrojo(sentido: String, cabecera: String) =
            "Nucleo.llamar(context) { NucleoFormatos.flujoNuevo$sentido($cabecera, secret.tipo, secret.contrasena, secret.clave, appHeapKiB()) }"
        fun flujoConCerrojo(sentido: String, cabecera: String) = "KdfLock.deriveBlocking(borrar = { NucleoFormatos.flujoSoltar(it) }) { ${flujoSinCerrojo(sentido, cabecera)} }"

        /** The lines of crypto/FileCrypto.kt that use a flow: its key is already in it. */
        val DEL_FLUJO = listOf(
            "val sealedName = Nucleo.llamar(context) { NucleoFormatos.flujoNombre(id, nameBytes) }",
            "val sealed = Nucleo.llamar(context) { NucleoFormatos.flujoLote(id, current, n, last, current) }",
            "val name = Nucleo.llamar(context) { NucleoFormatos.flujoNombre(id, sealedName) }.toString(Charsets.UTF_8)",
            "val plain = Nucleo.llamar(context) { NucleoFormatos.flujoLote(id, batch, n, last, batch) }",
        )
        const val IMPORTAR = "if (pw == null) withContext(Dispatchers.Default) { read() } else KdfLock.derive(Dispatchers.Default, read)"
    }

    // --- Part 3, task 3.5: every entry of the bridge runs on ART ---

    /** The functions of that file that take nothing and check nothing: they give the data of the others. */
    private val NO_COMPRUEBAN = setOf("archivo")

    /** The variant's file whose calls are counted: what `PuenteSolo` runs, with CheckJNI and without it (fa0-10.sh). */
    private val entradasDelPuente = File(repo, "app/src/pruebaAbort/java/app/seguridad/pruebaabort/EntradasDelPuente.kt")
    private val puenteSolo = File(repo, "app/src/pruebaAbort/java/app/seguridad/pruebaabort/PuenteSolo.kt")

    /** `Class.method` of each native method the bridge declares in [de], but the `probar*` ones, which the published .so does not have. */
    private fun entradas(de: Map<String, String> = fuentes): List<String> = lineasDeCodigo(de).filter { it.first in delNucleo }.flatMap { (ruta, l) ->
        Regex("""\bexternal fun (\w+)""").findAll(l).map { it.groupValues[1] }.filterNot { it.startsWith("probar") }.map { "${ruta.substringAfter('/').removeSuffix(".kt")}.$it" }
    }

    private fun sinLlamar(codigo: String, de: Map<String, String> = fuentes): List<String> {
        val lineas = lineasDeCodigo(mapOf("" to codigo)).map { it.second }.filterNot { it.startsWith("import ") }
        return entradas(de).filterNot { e -> lineas.any { Regex("""\b${Regex.escape(e)}\(""").containsMatchIn(it) } }
    }

    /**
     * The checks of [codigo] that are not once, and only once, in the list `ENTRADAS`: every function of the file itself (not in a class)
     * that takes nothing, whatever its visibility and with its type written or not, but those of [NO_COMPRUEBAN].
     */
    private fun fueraDeLaLista(codigo: String): List<String> {
        val lineas = lineasDeCodigo(mapOf("" to codigo)).map { it.second }
        val lista = lineas.dropWhile { !it.contains("val ENTRADAS") }.drop(1).takeWhile { it != ")" }
        // Not trimmed: what starts a line without spaces is the file's own.
        val comprueban = SinComentarios(codigo).leer().lines()
            .mapNotNull { Regex("""^(?:@\S+ +)*(?:\w+ +)*fun +(\w+)\( *\)""").find(it)?.groupValues?.get(1) } - NO_COMPRUEBAN
        assertTrue("the checks are read", comprueban.size > 10)
        return comprueban.filter { f -> lista.count { Regex("""::$f\b""").containsMatchIn(it) } != 1 }
    }

    @Test
    fun puenteSoloLlamaACadaEntrada() {
        assertTrue("the five classes are read", entradas().map { it.substringBefore('.') }.toSet() == setOf("NucleoNativo") + CARRILES.split("|"))
        val codigo = if (entradasDelPuente.isFile) entradasDelPuente.readText() else puenteSolo.readText()
        assertEquals("every entry of the bridge is called on ART", emptyList<String>(), sinLlamar(codigo))
        assertEquals("every check is in the list that runs", emptyList<String>(), fueraDeLaLista(codigo))
        val principal = lineasDeCodigo(mapOf("" to puenteSolo.readText())).map { it.second }
        assertEquals("PuenteSolo runs them", 1, principal.count { Regex("""\bcomprobarEntradas\(""").containsMatchIn(it) })
        // It would see one that is missing: a call in a comment, and a new entry of the bridge.
        assertEquals(listOf("NucleoPk.huella"), sinLlamar(codigo.replace("NucleoPk.huella(", "/* NucleoPk.huella( */ (")))
        val conOtra = fuentes + ("nucleo/NucleoPk.kt" to fuentes.getValue("nucleo/NucleoPk.kt").replace("@JvmStatic external fun huella(", "@JvmStatic external fun otra(a: Int)\n    @JvmStatic external fun huella("))
        assertEquals(listOf("NucleoPk.otra"), sinLlamar(codigo, conOtra))
        // And a check that nobody runs: its line taken away, commented out, or a new one without it.
        val linea = "    \"mensajes\" to ::mensajes,\n"
        assertTrue("the line is there", linea in codigo)
        for (otra in listOf("", "    // $linea", linea + linea)) assertEquals(listOf("mensajes"), fueraDeLaLista(codigo.replace(linea, otra)))
        for (nueva in listOf("private fun nueva(): Boolean = true", "private fun nueva() = true", "internal fun nueva(): Boolean {", "fun nueva() = conLosDos { a, b ->", "@Suppress(\"x\") internal inline fun nueva() = true")) {
            assertEquals(nueva, listOf("nueva"), fueraDeLaLista("$codigo\n$nueva\n"))
        }
        assertTrue("the ones left out are still there", NO_COMPRUEBAN.all { Regex("""(?m)^private fun $it\(\)""").containsMatchIn(codigo) })
    }

    /**
     * Of [codigo], without comments, only the functions that [primera] reaches (Q-1): a measure in one that nobody calls never runs.
     * [cabecera] is the first line of a function, and its group the name.
     */
    private fun loQueSeLlama(codigo: String, cabecera: Regex, primera: String): String {
        val inicios = cabecera.findAll(codigo).toList()
        val funciones = inicios.withIndex().associate { (i, m) -> m.groupValues[1] to codigo.substring(m.range.first, inicios.getOrNull(i + 1)?.range?.first ?: codigo.length) }
        assertEquals("no name twice", inicios.size, funciones.size)
        val vistas = mutableSetOf(primera)
        val faltan = ArrayDeque(vistas)
        while (faltan.isNotEmpty()) {
            val dentro = funciones.getValue(faltan.removeFirst()).lines().drop(1).joinToString("\n")
            for (f in funciones.keys) if (Regex("""\b$f\(""").containsMatchIn(dentro) && vistas.add(f)) faltan += f
        }
        return vistas.joinToString("\n") { funciones.getValue(it) }
    }
    private fun lineasQueMiden(codigo: String): List<String> = loQueSeLlama(SinComentarios(codigo).leer(), Regex("""(?m)^    (?:private )?fun (\w+)\("""), "todo").lines()
        .map { it.trim() }.filter { Regex("""^(for \(.*\) )?mide\(""").containsMatchIn(it) }
    private fun lineasQueMidenEnC(codigo: String): List<String> = loQueSeLlama(sinComentariosEnC(codigo), Regex("""(?m)^static [\w *]*?\b(\w+)\(.*\{"""), "medir").lines()
        .map { it.trim() }.filter { Regex("""^MIDE(_EN)?\(.*;$""").containsMatchIn(it) }

    /** The native methods that a measure of the stack calls: each `mide(` of PilaDelPuente.kt is one line whose last block has one call to the core. */
    private fun medidas(codigo: String): List<String> = lineasQueMiden(codigo).flatMap { l ->
        val llama = Regex("""\{ ([^{}]*) \}$""").find(l)?.groupValues?.get(1).orEmpty()
        val entradas = Regex("""\b(Nucleo\w+\.\w+)\(""").findAll(llama).map { it.groupValues[1] }.toList()
        assertEquals("one call to measure: $l", 1, entradas.size)
        entradas
    }

    /** C without its comments nor what `#if 0` leaves out; any other condition would need to be read here. */
    private fun sinComentariosEnC(codigo: String): String =
        codigo.replace(Regex("""(?s)/\*.*?\*/|//[^\n]*"""), "").replace(Regex("""(?ms)^\s*#\s*if\s+0\b.*?^\s*#\s*endif\b"""), "")
            .also { assertFalse("no other condition", Regex("""(?m)^\s*#\s*(if|else|elif)""").containsMatchIn(it)) }

    /** The same of pila-puente.c, where each `MIDE(` has one `LA(type, "method")`. */
    private fun medidasEnC(codigo: String): List<String> = lineasQueMidenEnC(codigo).map { l ->
        val entradas = Regex("""\bLA\(\w+, "(\w+)"\)""").findAll(l).map { it.groupValues[1] }.toList()
        assertEquals("one call to measure: $l", 1, entradas.size)
        entradas.single()
    }

    /**
     * Part 3, task 3.5 (P-2): the stack is measured in every entry of the published .so, on ART (PilaDelPuente.kt) and without it
     * (pila-puente.c). None is left out; one that has to be goes here by its name and with its reason.
     */
    @Test
    fun laPilaSeMideEnCadaEntrada() {
        val enArt = File(repo, "app/src/canario/java/app/seguridad/canario/PilaDelPuente.kt").readText()
        val enC = File(repo, "scripts/nucleo/pila-puente.c").readText()
        fun faltan(codigo: String, de: Map<String, String> = fuentes) = entradas(de) - medidas(codigo).toSet()
        fun faltanEnC(codigo: String) = entradas().map { it.substringAfter('.') } - medidasEnC(codigo).toSet()
        assertEquals(emptyList<String>(), faltan(enArt))
        assertEquals(emptyList<String>(), faltanEnC(enC))
        // It would see one that is missing: its line taken away or commented out, called but not measured, and a new entry of the bridge.
        val linea = "        mide(\"Huella\") { NucleoPk.huella(yo.ed, yo.kem) }\n"
        assertTrue("the line is there", linea in enArt)
        for (otra in listOf("", "// $linea", "        NucleoPk.huella(yo.ed, yo.kem)\n")) assertEquals(listOf("NucleoPk.huella"), faltan(enArt.replace(linea, otra)))
        val conOtra = fuentes + ("nucleo/NucleoPk.kt" to fuentes.getValue("nucleo/NucleoPk.kt").replace("@JvmStatic external fun huella(", "@JvmStatic external fun otra(a: Int)\n    @JvmStatic external fun huella("))
        assertEquals(listOf("NucleoPk.otra"), faltan(enArt, conOtra))
        val lineaEnC = enC.lines().single { "\"huella\"" in it }
        for (otra in listOf("", "// $lineaEnC", "/*\n$lineaEnC\n*/", "#if 0\n$lineaEnC\n#endif")) assertEquals(otra, listOf("huella"), faltanEnC(enC.replace(lineaEnC, otra)))
        // Q-1: and one that is written in a function nobody calls.
        assertTrue("the calls are there", "        firmas(yo)\n" in enArt && "    firmas(yo);\n" in enC)
        assertTrue("NucleoPk.huella" in faltan(enArt.replace("        firmas(yo)\n", "")))
        assertTrue("huella" in faltanEnC(enC.replace("    firmas(yo);\n", "")))
        // The names that the scripts ask for (pila-entradas.sh) are those of these measures: 146, and three more on ART.
        val p = ProcessBuilder("bash", "-c", "source scripts/nucleo/pila-entradas.sh; nombres_de_la_pila").directory(repo).redirectErrorStream(true).start()
        val nombres = p.inputStream.readBytes().decodeToString().trim().lines()
        val soloEnArt = File(repo, "scripts/emulador/pila.sh").readText().substringAfter("(mal_la_pila \"\$lineas\" ").substringBefore(")").split(" ")
        assertEquals("$nombres", listOf(0, 146, 149), listOf(p.waitFor(), nombres.toSet().size, (nombres + soloEnArt).toSet().size))
        fun sinNombre(codigo: String): Pair<List<String>, List<String>> {
            val medidas = lineasQueMiden(codigo).map { Regex("""\bmide\("([^"]*)"""").find(it)!!.groupValues[1] }
            val formas = medidas.associateWith { n -> Regex(n.split(Regex("""\$\w+""")).joinToString(".+") { Regex.escape(it) }) }
            val todos = nombres + soloEnArt
            return formas.filterValues { f -> todos.none(f::matches) }.keys.toList() to todos.filter { n -> formas.values.none { it.matches(n) } }
        }
        val nada = emptyList<String>()
        assertEquals(nada to nada, sinNombre(enArt))
        assertEquals(listOf("Otra") to listOf("Huella"), sinNombre(enArt.replace("mide(\"Huella\")", "mide(\"Otra\")")))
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
