// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import app.seguridad.crypto.KDF_PARAMS_INVALID
import app.seguridad.crypto.KDF_NO_MEMORY_NOW
import app.seguridad.crypto.KDF_OUT_OF_MEMORY
import app.seguridad.core.appJson
import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.KEY_BYTES
import app.seguridad.crypto.KdfParams
import app.seguridad.crypto.NONCE_BYTES
import app.seguridad.crypto.PasswordUse
import app.seguridad.crypto.SALT_BYTES
import app.seguridad.crypto.TotpSecret
import app.seguridad.crypto.appHeapKiB
import app.seguridad.crypto.randomBytes
import app.seguridad.crypto.secureRandom
import app.seguridad.nucleo.Nucleo
import app.seguridad.nucleo.NucleoBoveda
import kotlinx.serialization.Serializable
import java.security.SecureRandom
import java.util.Base64

@Serializable
enum class EntryType(
    val label: String,
    /** 2.0: only a version-4 vault holds it (the templates of task 5); no earlier version knows it. */
    val v4Only: Boolean = false,
) {
    LOGIN("Acceso"),
    SEED("Frase semilla"),
    NOTE("Nota"),
    TOTP("Código 2FA"),

    /** The one identity of this person for public-key encryption and signatures (see `Contacts.kt`); version-3 vaults only. */
    IDENTITY("Mi identidad"),

    /** Someone else's card, to encrypt for them and to know who signed what; version-3 vaults only. */
    CONTACT("Contacto"),

    /**
     * 2.0, the templates of task 5 ([Templates]): their fixed fields are in [VaultEntry.fields]. Abogado Digital, R-4:
     * «Tarjeta bancaria» (a «tarjeta» is also a contact's card) and «wifi» in lower case, never the brand «Wi-Fi».
     */
    CARD("Tarjeta bancaria", v4Only = true),
    WIFI("Red wifi", v4Only = true),
    LICENSE("Licencia", v4Only = true),
    PASSPORT("Pasaporte", v4Only = true),
    ;

    /** [IDENTITY] and [CONTACT]: they live in the vault but have their own tab, with no passwords, attachments, history or health. */
    val isPersonal: Boolean get() = this == IDENTITY || this == CONTACT
}

/**
 * The types the password list and the entry form offer: everything but [EntryType.isPersonal]. 2.0, task 5: the
 * templates too ([EntryType.v4Only]; every vault the app saves is version 4).
 */
val VAULT_ENTRY_TYPES: List<EntryType> = EntryType.entries.filterNot { it.isPersonal }

@Serializable
data class VaultEntry(
    val id: String,
    val type: EntryType,
    val title: String,
    val username: String = "",
    val password: String = "",
    val url: String = "",
    val notes: String = "",
    /** Wallet recovery words, space separated. */
    val seedWords: String = "",
    val totp: TotpSecret? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val favorite: Boolean = false,
    /** Lowercase labels, see [normalizeTags]. */
    val tags: List<String> = emptyList(),
    /**
     * Previous LOGIN passwords, newest first, at most [MAX_PASSWORD_HISTORY]; kept by [withNewPassword]. 2.0 (task 3,
     * ruling T3 I-2): written as in 1.4.3, besides [history], so trimming the history never drops an old password;
     * [oldPasswords] reads both, and «Borrar historial» empties both.
     */
    val passwordHistory: List<PasswordChange> = emptyList(),
    /** Encrypted files kept in files/vault/att/ (see [AttachmentStore]); the store keeps them across edits. */
    val attachments: List<AttachmentRef> = emptyList(),
    /**
     * [EntryType.IDENTITY] only: the 32-byte identity seed in standard Base64 with padding. The `String` cannot be
     * wiped from memory (like every password in these entries): `Contacts.kt` decodes it into a short-lived array it
     * zeroes at once, and callers close each `Identity` they open.
     */
    val identitySeed: String = "",
    /** [EntryType.CONTACT] only: the canonical card bytes (`cardBytes`) in standard Base64 with padding. Read with `contactCard()`. */
    val card: String = "",
    /** [EntryType.CONTACT] only: the user compared the card in person (QR) or its fingerprint by phone. */
    val verified: Boolean = false,
    val verifiedAt: Long = 0,
    /** `"qr"` or `"fingerprint"` when [verified]; empty otherwise. */
    val verifiedBy: String = "",
    // 2.0 (format v4): all with a default, so an entry of version 2 or 3 reads the same and is written the same.
    /** The [Folder.id] it is in; null for none. */
    val folderId: String? = null,
    /** Fields the user added ([VaultLimits]: at most 30). */
    val fields: List<CustomField> = emptyList(),
    val notesFormat: NotesFormat = NotesFormat.PLAIN,
    /** Earlier versions of this entry ([fitted] keeps it within its limits), each without history or attachments. */
    val history: List<EntryVersion> = emptyList(),
    /** When it went to the trash; null when it is not there. */
    val deletedAt: Long? = null,
    val expiresAt: Long? = null,
    /** Change the password every this many months; null for no reminder. */
    val rotateMonths: Int? = null,
    val lastUsedAt: Long? = null,
    /**
     * 2.0, task 5 (review M-1): when the password ([passwordForHealth]: a login's, a wifi's) was last set, the store's
     * own mark: [withVersion] sets it when the password changes and keeps it otherwise, a new entry with a password
     * gets its creation and «Duplicar» copies it. Null for an entry of before; [lastPasswordChange] then reads its
     * history. Review fixes, CR-1: any edit that keeps the password (a version, «Borrar historial», an attachment added
     * or removed, «Duplicar») freezes it first ([frozenPasswordMark]), so an entry of before gets its date fixed then. What «Salud» («Antigua») and «cambiar cada N meses» count from.
     */
    val passwordChangedAt: Long? = null,
)

/**
 * One encrypted attachment: its file is files/vault/att/<[id]>.bin (format v1 in [AttachmentStore]). Its own
 * random [key] lives only here, inside the entries the data key encrypts and authenticates.
 */
@Serializable
data class AttachmentRef(
    /** 16 random bytes, lowercase hex. */
    val id: String,
    /** Name to save it under ([app.seguridad.crypto.safeFileName]). */
    val name: String,
    /** Size of the content in plain. */
    val size: Long,
    /** SHA-256 of the encrypted file, lowercase hex. */
    val sha256: String,
    /** The attachment's AES-256 key, Base64. */
    val key: String,
)

@Serializable
data class PasswordChange(val password: String, val changedAt: Long)

@Serializable
data class VaultKdf(val memoryKiB: Int, val iterations: Int, val parallelism: Int) {
    fun params() = KdfParams(memoryKiB, iterations, parallelism)
}

/**
 * What lives in files/vault/vault.bin (and in an exported backup). A random data key (DEK) encrypts the entries;
 * the DEK itself is stored wrapped by a key derived from the master password with Argon2id. All with AES-256-GCM.
 * Nothing in here is readable without the master password (or the device's biometric key, kept elsewhere).
 */
@Serializable
data class VaultFile(
    /**
     * [FORMAT] in every file this app writes ([VaultCrypto] always sets it). No default, on purpose: a file without
     * it is not a vault of this app, and [VaultCrypto.decodeFile] refuses it as «No es una bóveda compatible» before
     * any key is derived. Until 1.3.0 a missing key meant CriptoPanel's vault, which is no longer read (owner's
     * decision, 1-11-2026); this app never left it out ([VaultCrypto] has written it since its first version).
     */
    val format: String,
    /**
     * 2: every field is authenticated (see [VaultCrypto]). 3: the same binding (the version number is one of the bound
     * fields, so a 2 cannot pass for a 3 or the other way round) and the first that may hold [EntryType.IDENTITY]
     * and [EntryType.CONTACT] entries. 4 (2.0): the same binding again, and the data blob is a [VaultData] instead of a
     * list of entries. This app always writes it: 2 (1.0 and 1.1), 3 (1.2 to 1.4.3) or 4. A file without it
     * ([VERSION_UNKNOWN], edited by hand) is tried as 3 and as 2, never as 4 (a 4 always says it): the version whose
     * associated data opens the blobs is the right one (see [VaultCrypto.resolve]).
     */
    val version: Int = VERSION_UNKNOWN,
    val kdf: VaultKdf,
    /** Base64 salt for the master password. */
    val salt: String,
    /** Base64 nonce ‖ DEK encrypted with the master key. */
    val wrappedKey: String,
    /** Base64 nonce ‖ entries JSON encrypted with the DEK. */
    val data: String,
    /** Last unlock with the master password (biometrics stop working 7 days after it). */
    val masterCheckedAt: Long = 0,
    /** Bumped on every save, and authenticated with the data: an older data blob cannot be spliced in. */
    val revision: Long = 0,
) {
    companion object {
        const val FORMAT = "seguridad-vault"

        /**
         * The version this app writes (2.0). 1.2 to 1.4.3 read only 2 and 3: a 4 gets «No es una bóveda compatible»
         * with the master password and no fingerprint ([BiometricRefusal.UNSUPPORTED]), and nothing changes. That only
         * happens if an earlier version is installed over 2.0, which Android does not allow for a published app without
         * uninstalling it first; the unlock screen says so before the upgrade (Abogado Digital, O-3).
         */
        const val VERSION = 4

        /**
         * What 1.2 to 1.4.3 wrote. Version 1.1 only reads [VERSION_2] and loses nothing: with the master password it
         * says "No es una bóveda compatible"; opened with the fingerprint, a 3 without an identity or contacts shows its
         * entries, every save fails and the file does not change, except that changing the master password rewrites it as
         * a 2 holding the same entries (all of them types 1.1 knows); a 3 with an identity gives "Contraseña incorrecta o
         * datos dañados". 2.0 reads it and passes it to [VERSION] at the first unlock with the master password.
         */
        const val VERSION_3 = 3

        /** What 1.1 wrote: no identity or contacts. 2.0 reads it and passes it to [VERSION] as a 3. */
        const val VERSION_2 = 2
        const val VERSION_UNKNOWN = 0
    }
}

private val b64 = Base64.getEncoder()
private val unb64 = Base64.getDecoder()

/**
 * 3.0, task 2.6: the fields in the open of a file as they cross to the core, which binds them as associated data
 * (`nucleo/src/formato/sobre.rs`, `aad_clave` and `aad_datos`): changing any of them makes opening fail. The label comes from
 * the file's own [format] ("seguridad-vault-key-v2", "seguridad-vault-data-v2"), and [salt] is the text of the file as it is
 * written, never encoded again. The wrapped key binds the format, the version, the Argon2id cost and the salt: the version
 * number inside is what tells 2, 3 and 4 apart, so wrapping again under a 4 needs the master password. The data bind also the
 * revision and the last master check: a phone with root can neither stretch the 7-day biometric window nor mix an older data
 * blob into the current file.
 */
private class OpenFields(f: VaultFile) {
    val numbers = longArrayOf(f.version.toLong(), f.kdf.memoryKiB.toLong(), f.kdf.iterations.toLong(), f.kdf.parallelism.toLong(), f.revision, f.masterCheckedAt)
    val format = f.format.toByteArray(Charsets.UTF_8)
    val salt = f.salt.toByteArray(Charsets.UTF_8)
}

/** What [VaultCrypto] can open: a [VaultFile.FORMAT] file of version 2, 3 or 4, or one that does not say its version. */
private fun supported(f: VaultFile) = f.format == VaultFile.FORMAT && f.version in READ_VERSIONS

private val READ_VERSIONS = setOf(VaultFile.VERSION_UNKNOWN, VaultFile.VERSION_2, VaultFile.VERSION_3, VaultFile.VERSION)

/** The data are sealed with the data key itself: nothing derives, and every code says what it says everywhere. */
private val NO_DERIVATION = Nucleo.Contexto.Formato({ null }) { null }

/**
 * The data of [f] in the open, which the caller wipes, and the version they authenticate under: its own, or 3 and then 2 when
 * the file does not say (never 4, which always says it). Trying the 2 after the 3 is no downgrade: the version is one of the
 * bound fields, so a blob only opens under the version it was sealed with. [CryptoFailure] for anything that does not open.
 */
private fun openData(f: VaultFile, dek: ByteArray): Pair<ByteArray, Int> {
    val sealed = try {
        unb64.decode(f.data)
    } catch (e: IllegalArgumentException) {
        throw CryptoFailure()
    }
    val open = OpenFields(f)
    val version = IntArray(1)
    val plain = Nucleo.llamar(NO_DERIVATION) { NucleoBoveda.bovedaAbrirDatos(dek, open.numbers, open.format, open.salt, sealed, version) }
    return plain to version[0]
}

/** Only the version the data of [f] authenticate under ([openData]); the data are wiped. */
private fun openVersion(f: VaultFile, dek: ByteArray): Int {
    val (plain, version) = openData(f, dek)
    return Nucleo.conSecreto(plain) { version }
}

/** Seals [plain] as the data of [f], under the version [f] says, and then wipes it, also if it fails. Internal only for `SealDataTest`. */
internal fun sealData(f: VaultFile, dek: ByteArray, plain: ByteArray, random: SecureRandom): String = Nucleo.conSecreto(plain) {
    val nonce = randomBytes(NONCE_BYTES, random)
    val open = OpenFields(f)
    b64.encodeToString(Nucleo.llamar(NO_DERIVATION) { NucleoBoveda.bovedaSellarDatos(dek, open.numbers, open.format, open.salt, plain, nonce) })
}

/** What [VaultCrypto] says of a file it cannot open; the unlock screen shows it, not «Contraseña incorrecta» (F2). */
internal const val NOT_A_VAULT = "No es una bóveda compatible"

/** What [VaultCrypto.readAsImported] gives: the file with its version resolved ([known]), its data as read and as imported. */
internal class AsImported(val known: VaultFile, val read: VaultData, val imported: VaultData)

/** The frozen words of a master password that does not open the vault (1.3.1); also «Contactos»' check of it. */
const val WRONG_MASTER = "Contraseña incorrecta"

/**
 * RT-21, part c: the phone ran out of memory opening the vault (with the master password or the fingerprint): it stays
 * locked and saved as it was, the fingerprint stays on, and «Contraseña incorrecta» is never said ([masterUnlockErrorText]).
 */
const val VAULT_NO_MEMORY =
    "Este móvil no tiene memoria suficiente para abrir esta bóveda. La bóveda sigue guardada: cierra Clavero del todo, " +
        "vuelve a abrirlo e inténtalo otra vez; si sigue igual, este móvil no puede abrirla."

/**
 * RT-25 (round 2 of the fixes of the attack), part a: the phone ran out of memory working out the list of the open vault
 * (its search index, its tags, «Salud»'s marks): the list and «Códigos» show this instead of the rows, and the vault stays
 * open (it can be locked, or exported from Ajustes). Word for word as the director's ruling says it. Round 2, point 9:
 * also «Salud» (health/HealthView.kt, `healthView`), instead of its missions and counts.
 */
const val LIST_NO_MEMORY =
    "Este móvil no tiene memoria suficiente para enseñar esta bóveda. La bóveda sigue guardada: cierra Clavero del todo, " +
        "vuelve a abrirlo e inténtalo otra vez; si sigue igual, este móvil no puede enseñarla."

/**
 * 2.0, task 10, phase C, ronda 1 (I-2): what the gate says when [VaultStore.unlock] fails with [e]. Said as it is, as
 * none of them is a forgotten password and «He olvidado la contraseña maestra» deletes the vault:
 * - [NOT_A_VAULT]: a file this version cannot open, before any key is tried;
 * - [KDF_PARAMS_INVALID]: a header out of bounds ([KdfParams.checkSane]), before any derivation;
 * - [KDF_OUT_OF_MEMORY]: the derivation cannot run on this phone (its cost is more than the heap gives, from checkSane,
 *   or Argon2id ran out of memory). Branch review, row 45: wrapping the key again at a higher cost chosen in Ajustes
 *   ([VaultCrypto.afterMasterUnlock]) with no memory no longer fails: the vault opens with the file's cost
 *   ([KDF_COST_KEPT]). Branch review, row 38: [KDF_NO_MEMORY_NOW] when the cost that ran out of memory was the default
 *   or less.
 * Anything else is [WRONG_MASTER], word for word (AES-GCM cannot tell a wrong password from a damaged wrapped key). A
 * closed list: never the message of any other exception. «Contactos» checks the master password through it too.
 */
fun masterUnlockErrorText(e: CryptoFailure): String = when (val m = e.message) {
    NOT_A_VAULT, KDF_OUT_OF_MEMORY, KDF_NO_MEMORY_NOW, KDF_PARAMS_INVALID, VAULT_NO_MEMORY -> m
    else -> WRONG_MASTER
}

/** RT-21, part a: what [VaultCrypto.afterMasterUnlockWithData] wrote ([file]) and the data in it ([data], decoded once). */
data class MasterUnlocked(val file: VaultFile, val data: VaultData)

/**
 * Wraps a vault's data key with a master password: (master, its use, salt, cost, the file it is for, data key, nonce) to
 * nonce ‖ wrapped key ‖ tag. 3.0, task 2.6: the key that Argon2id derives never leaves the core, so this is the wrap itself and
 * not its derivation alone. The file's cost is the cost given, and its salt the text of the salt.
 */
typealias KekDerive = (CharArray, PasswordUse, ByteArray, KdfParams, VaultFile, ByteArray, ByteArray) -> ByteArray

/** [KekDerive] of today, in the core; only tests pass another ([VaultCrypto.afterMasterUnlock]). */
val EXISTING_DERIVE: KekDerive = { m, use, s, p, f, dek, n -> wrapKey(m, use, s, p, f, dek, n) }

private fun wrapKey(master: CharArray, use: PasswordUse, salt: ByteArray, cost: KdfParams, file: VaultFile, dek: ByteArray, nonce: ByteArray): ByteArray {
    val open = OpenFields(file)
    return Nucleo.llamar(Nucleo.Contexto.Formato({ cost }) { null }) {
        NucleoBoveda.bovedaEnvolverClave(master, Nucleo.usoDelPuente(use), salt, appHeapKiB(), open.numbers, open.format, open.salt, dek, nonce)
    }
}

/** 2.0: the unlock screen's line for [BiometricRefusal.UPGRADE] (design «Formato v4»). */
const val UPGRADE_NEEDS_MASTER = "Clavero 2.0 necesita la maestra una vez para pasar la bóveda al formato nuevo."

/**
 * [bytes] as lower-case hex, by hand: never through the default locale (round 3, row 63, the owner's decision), so the
 * app's own tags always pass [isVaultTag], whatever the phone's language. The same output as `"%02x"` in a Latin locale.
 */
private fun hex(bytes: ByteArray): String {
    val digits = "0123456789abcdef"
    val out = CharArray(bytes.size * 2)
    for ((i, b) in bytes.withIndex()) {
        val v = b.toInt() and 0xff
        out[2 * i] = digits[v ushr 4]
        out[2 * i + 1] = digits[v and 0x0f]
    }
    return String(out)
}

/**
 * 2.0, the upgrade to v4: each LOGIN's [VaultEntry.passwordHistory] also becomes [VaultEntry.history], one
 * [EntryVersion] per old password, with its date (the entry as it is, with that password; without history or
 * attachments). [VaultEntry.passwordHistory] is kept as a read-only legacy list (task 3, M-4): [oldPasswords] reads both,
 * so an old password whose version [fitted] trims still shows. A missing [VaultData.vaultTag] is made (16 random bytes in hex).
 */
private fun VaultData.upgraded(random: SecureRandom): VaultData = copy(
    entries = entries.map { e ->
        if (e.passwordHistory.isEmpty() || e.history.isNotEmpty()) {
            e
        } else {
            val base = e.copy(history = emptyList(), attachments = emptyList(), passwordHistory = emptyList())
            e.copy(history = e.passwordHistory.map { EntryVersion(it.changedAt, base.copy(password = it.password)) })
        }
    },
    vaultTag = vaultTag.ifEmpty { newVaultTag(random) },
)

private fun newVaultTag(random: SecureRandom): String = hex(randomBytes(16, random))

/**
 * Round 3 of the fixes of the attack, row 63: whether [tag] is a [VaultData.vaultTag] as the app writes it ([newVaultTag]):
 * exactly 32 characters of ASCII `0-9a-f`. No other digit, no upper case, no full-width letter.
 */
internal fun isVaultTag(tag: String): Boolean = tag.length == 32 && tag.all { it in '0'..'9' || it in 'a'..'f' }

object VaultCrypto {
    /** 2.0, task 8 (D-12): a new [VaultData.vaultTag] (16 random bytes in hex), for a vault imported as a new one. */
    fun newTag(): String = newVaultTag(secureRandom)

    /** A new vault: fresh DEK wrapped with [master]. Returns the file and the open DEK (caller keeps it while unlocked). */
    fun create(
        master: CharArray,
        now: Long,
        kdf: KdfParams = KdfParams(),
        random: SecureRandom = secureRandom,
        name: String = "",
    ): Pair<VaultFile, ByteArray> = createWithData(master, now, kdf, random, name).let { it.file to it.dek }

    /** [create], with the [data] the new file holds: [VaultStore] shows it without reading back what it has just saved. */
    internal class NewVault(val file: VaultFile, val dek: ByteArray, val data: VaultData)

    internal fun createWithData(master: CharArray, now: Long, kdf: KdfParams, random: SecureRandom = secureRandom, name: String = ""): NewVault {
        // 2.0, task 2: the name goes inside the encrypted blob, with the rest of the vault's data.
        VaultData(name = name).checkStructure()
        val dek = randomBytes(KEY_BYTES, random)
        try {
            val data = VaultData(vaultTag = newVaultTag(random), name = name)
            return NewVault(wrap(dek, data, master, PasswordUse.NEW, now, kdf, random), dek, data)
        } catch (e: Throwable) { // An OutOfMemoryError too: the key never stays behind.
            dek.fill(0)
            throw e
        }
    }

    /**
     * A [VaultFile.FORMAT] version-4 file holding [data] under [dek], with [dek] wrapped by [master] (fresh salt). [use]
     * is [PasswordUse.NEW] for a new vault or a new master password, and [PasswordUse.EXISTING] when wrapping again under
     * the master that has just opened the file (review F5, M1: a 1.0.x/1.1.x master must keep working after the upgrade).
     */
    private fun wrap(
        dek: ByteArray, data: VaultData, master: CharArray, use: PasswordUse, now: Long, kdf: KdfParams, random: SecureRandom, revision: Long = 0,
        derive: KekDerive = EXISTING_DERIVE,
    ): VaultFile {
        val salt = randomBytes(SALT_BYTES, random)
        val nonce = randomBytes(NONCE_BYTES, random)
        val plain = VaultFile(
            format = VaultFile.FORMAT, // Required (no default), so it is always written out.
            version = VaultFile.VERSION, // Always written out, so it is never ambiguous again.
            kdf = VaultKdf(kdf.memoryKiB, kdf.iterations, kdf.parallelism),
            salt = b64.encodeToString(salt),
            wrappedKey = "",
            data = "",
            masterCheckedAt = now,
            revision = revision,
        )
        val wrapped = b64.encodeToString(derive(master, use, salt, kdf, plain, dek, nonce)) // The open DEK stays in use.
        return plain.copy(wrappedKey = wrapped, data = sealData(plain, dek, encodeData(data), random))
    }

    /** The DEK, or [CryptoFailure] for a wrong master password or a damaged or altered file. */
    fun unlock(file: VaultFile, master: CharArray, heapKiB: Long = appHeapKiB()): ByteArray {
        if (!supported(file)) throw CryptoFailure(NOT_A_VAULT)
        val kdf = file.kdf.params().also { it.checkSane(heapKiB) }
        val salt = try {
            unb64.decode(file.salt)
        } catch (e: IllegalArgumentException) {
            throw CryptoFailure()
        }
        require(salt.size == SALT_BYTES) { "Argon2id salt must be 16 bytes" }
        val wrapped = try {
            unb64.decode(file.wrappedKey)
        } catch (e: IllegalArgumentException) {
            ByteArray(0) // The core derives first, as always, and then says that it does not open.
        }
        val open = OpenFields(file)
        return Nucleo.llamar(Nucleo.Contexto.Formato({ kdf }) { null }) {
            NucleoBoveda.bovedaAbrirClave(master, salt, appHeapKiB(), open.numbers, open.format, open.salt, wrapped)
        }
    }

    /**
     * The vault's data: a [VaultData] for a version-4 file, and `VaultData(entries = list)` for one of version 2 or 3
     * (or without a version). [CryptoFailure] for a key that does not open it, or data that does not decode: also JSON
     * nested deeper than [VaultLimits.JSON_MAX_DEPTH], refused before it is decoded. The versions in
     * [VaultEntry.history] come back without history or attachments of their own, whatever the file says.
     *
     * RT-21, part b: with [copy] (the data of a copy: «Importar copia», «Importar como bóveda nueva», a JSON export of
     * 1.0 and «Comprobar una copia»), [checkCopyShape] runs on the bytes before any of them is decoded: a list of more
     * than [COPY_LIST_MAX] or a tree over [COPY_TREE_MAX_BYTES] is [COPY_DAMAGED]. The vault's own file never has those
     * bounds: it opens as it is if there is memory.
     */
    fun read(file: VaultFile, dek: ByteArray, copy: Boolean = false): VaultData {
        val (json, version) = openData(file, dek)
        try {
            if (!jsonNestingWithin(json)) throw CryptoFailure()
            if (copy) checkCopyShape(json, version)
            decodes.incrementAndGet()
            beforeDecode()
            val text = json.toString(Charsets.UTF_8)
            val data = if (version == VaultFile.VERSION) {
                appJson.decodeFromString(VaultData.serializer(), text)
            } else {
                VaultData(entries = appJson.decodeFromString<List<VaultEntry>>(text))
            }
            return data.withPlainVersions()
        } catch (e: kotlinx.serialization.SerializationException) {
            throw CryptoFailure()
        } catch (e: IllegalArgumentException) {
            throw CryptoFailure() // A value the serializer refused (kotlinx's own errors are of this kind too).
        } finally {
            json.fill(0)
        }
    }

    /** RT-21, part c: runs right before [read] decodes; only tests change it (an [OutOfMemoryError] made by hand). */
    @Volatile internal var beforeDecode: () -> Unit = {}

    /** RT-21: how many times [read] decoded a vault's data (after its checks) in this process; only tests read it. */
    internal val decodes = java.util.concurrent.atomic.AtomicInteger()

    /** The data's JSON exactly as stored (decrypted, not decoded): for tests that check what was really written. */
    internal fun readJson(file: VaultFile, dek: ByteArray): String {
        val json = openData(file, dek).first
        try {
            return json.toString(Charsets.UTF_8)
        } finally {
            json.fill(0)
        }
    }

    /** True if this version can open [file] at all (its format and version); nothing is decrypted. */
    fun opens(file: VaultFile): Boolean = supported(file)

    /**
     * [file] with its real version if [dek] authenticates its entries under one of the candidate versions (AES-256-GCM
     * only: the JSON is not decoded and the decrypted bytes are wiped), or null if it authenticates under none: the key
     * is another vault's, or the blob is damaged (AES-GCM cannot tell those two apart). What the fingerprint needs to
     * tell a stale key from entries this version cannot decode ([VaultStore.unlockWithKey], F1).
     */
    fun authenticated(file: VaultFile, dek: ByteArray): VaultFile? {
        val version = try {
            openVersion(file, dek)
        } catch (e: CryptoFailure) {
            return null
        }
        return file.copy(version = version)
    }

    /** [file] with its real version, found by which associated data opens its entries. */
    fun resolve(file: VaultFile, dek: ByteArray): VaultFile {
        if (file.version != VaultFile.VERSION_UNKNOWN) return file
        return file.copy(version = openVersion(file, dek))
    }

    /**
     * Re-encrypts [data] with a fresh nonce and the next revision: a [VaultFile.FORMAT] file of version 4 only. Throws
     * [IllegalStateException] for any other file: a 2 or a 3 passes to 4 only with the master password, which wraps the
     * key again ([afterMasterUnlock]), so this app never writes a 2 or a 3 again. [data] is written as it is: the store
     * fits it first ([fittedForSave]).
     */
    fun write(file: VaultFile, dek: ByteArray, data: VaultData, random: SecureRandom = secureRandom): VaultFile {
        check(file.format == VaultFile.FORMAT && file.version == VaultFile.VERSION) {
            "Old vault format: unlock with the master password first"
        }
        val next = file.copy(revision = file.revision + 1)
        return next.copy(data = sealData(next, dek, encodeData(data), random))
    }

    /**
     * After the master password opened [file]: records the check (re-sealing, since it is authenticated) and always
     * gives a version-4 file. A file of version 2 or 3 (or without a version) passes to 4, which needs the master password
     * once more to wrap the key with the new binding, and its data is [upgraded] (the old passwords also in the history,
     * a [VaultData.vaultTag]) and [fitted]. The data key stays the same (a fingerprint set up with it keeps working) and
     * the revision goes up by one. No limit of [VaultLimits] refuses it: an old vault always passes. A
     * version-4 file is only re-sealed, unless its Argon2id is cheaper than [kdf] in memory or passes: then the key is
     * wrapped again with the cost asked, same data key, revision + 1. That happens at any unlock with the master
     * password, on purpose: after an import of a copy made with a lower cost (A8), and also after a higher cost was
     * chosen in Ajustes, which takes effect at the next unlock with the master password (that unlock then runs Argon2id
     * twice: once to open with the old cost, once to wrap with the new one). If saving that fails ([VaultStore] opens
     * anyway), the vault in memory already has the new cost and any later save writes it; only if no save ever succeeds
     * does the next start do it again, never silently lowering anything. [VaultStore.confirmMaster] (a check inside an
     * open session) does not do it: it only checks, so a save the user is waiting for is not delayed by a second
     * Argon2id; the next unlock does it. [VaultStore.unlock] keeps a 4 made from a 3 in memory until the copy before it is
     * made or declined ([VaultStore.pendingUpgrade]).
     *
     * 2.0, task 3: [prepare] gets the data about to be written (upgraded and fitted, for an old file) and gives what is
     * written instead: [VaultStore.unlock] records the unlock and empties the trash there ([purgedTrash]); an import
     * passes nothing, so a copy keeps its trash.
     *
     * Whatever is wrapped again never costs less than the file did on any axis (CR-2): memory, passes and parallelism
     * are each the higher of the file's and [kdf]'s. A lower parallelism alone is not «cheaper»: Argon2id's cost to an
     * attacker is its memory and its passes (the lanes split that work across threads, RFC 9106 §4), so it is not a reason to
     * wrap again, but it is never lowered when wrapping for another reason.
     *
     * Branch review, row 45 (option B): when raising the cost runs out of memory ([KDF_OUT_OF_MEMORY], [KDF_NO_MEMORY_NOW]),
     * the file is kept with its own cost (a v4 re-sealed; a 2 or a 3 wrapped with exactly the file's cost) and
     * [onCostKept] is told. [derive] is that wrap, with its Argon2id; only tests pass another one.
     */
    fun afterMasterUnlock(
        file: VaultFile,
        dek: ByteArray,
        master: CharArray,
        now: Long,
        kdf: KdfParams = KdfParams(),
        random: SecureRandom = secureRandom,
        prepare: (VaultData) -> VaultData = { it },
        derive: KekDerive = EXISTING_DERIVE,
        onCostKept: () -> Unit = {},
    ): VaultFile = afterMasterUnlockWithData(file, dek, master, now, kdf, random, prepare, derive, onCostKept).file

    /**
     * RT-21, part a: [afterMasterUnlock] and the data it wrote, decoded once ([read] runs once): what [prepare] gave is
     * what is sealed and what the caller shows (decision (b)). [prepare] runs before any write or wrap, so a check in it
     * that throws (a copy refused) spends no second Argon2id.
     */
    fun afterMasterUnlockWithData(
        file: VaultFile,
        dek: ByteArray,
        master: CharArray,
        now: Long,
        kdf: KdfParams = KdfParams(),
        random: SecureRandom = secureRandom,
        prepare: (VaultData) -> VaultData = { it },
        derive: KekDerive = EXISTING_DERIVE,
        onCostKept: () -> Unit = {},
        copy: Boolean = false,
    ): MasterUnlocked {
        val opened = readAsImported(file, dek, copy, random)
        val known = opened.known
        val old = known.version != VaultFile.VERSION
        val data = prepare(opened.imported)
        val weaker = known.kdf.memoryKiB < kdf.memoryKiB || known.kdf.iterations < kdf.iterations
        // Whatever is wrapped again never costs less than the file did on any axis (a stronger old file keeps its strength).
        val cost = KdfParams(
            maxOf(known.kdf.memoryKiB, kdf.memoryKiB),
            maxOf(known.kdf.iterations, kdf.iterations),
            maxOf(known.kdf.parallelism, kdf.parallelism),
        )
        if (known.format == VaultFile.FORMAT && !old && !weaker) return MasterUnlocked(write(known.copy(masterCheckedAt = now), dek, data, random), data)
        return try {
            MasterUnlocked(wrap(dek, data, master, PasswordUse.EXISTING, now, cost, random, known.revision + 1, derive), data)
        } catch (e: CryptoFailure) {
            // Branch review, row 45 (option B): raising the cost to Ajustes' ran out of memory (it is retried at every
            // unlock with the master password, and failed at each, with no way out but the fingerprint). Kept with the
            // cost the file has, which has just opened it: a v4 as it is; a 2, a 3 or another format wrapped with exactly
            // its own cost. Never lower than the file on any axis. Any other failure, or none to raise, fails as before.
            if (!weaker || (e.message != KDF_OUT_OF_MEMORY && e.message != KDF_NO_MEMORY_NOW)) throw e
            val kept = if (known.format == VaultFile.FORMAT && !old) {
                write(known.copy(masterCheckedAt = now), dek, data, random)
            } else {
                wrap(dek, data, master, PasswordUse.EXISTING, now, known.kdf.params(), random, known.revision + 1, derive)
            }
            onCostKept()
            MasterUnlocked(kept, data)
        }
    }

    /**
     * Round 2 of the fixes of the attack, point 8 (R5): [file]'s data, decoded once ([read], with [copy] for the data of a
     * copy), as [AsImported.read] and as [AsImported.imported]: what opening it with the master password or importing it
     * seals. A version 2, 3 or unknown one is upgraded to v4 and fitted ([upgraded], [fitted]); a version 4 gets a
     * [VaultData.vaultTag] only if it has none. [afterMasterUnlockWithData] and «Comprobar una copia» ([checkBackup]) both
     * use it, so the check holds exactly what the import would seal.
     */
    internal fun readAsImported(file: VaultFile, dek: ByteArray, copy: Boolean = false, random: SecureRandom = secureRandom): AsImported {
        val known = resolve(file, dek)
        val read = read(known, dek, copy)
        val imported = if (known.version != VaultFile.VERSION) read.upgraded(random).fitted() else read.copy(vaultTag = read.vaultTag.ifEmpty { newVaultTag(random) })
        return AsImported(known, read, imported)
    }

    /**
     * Same data under a new master password, new salt and a **new data key**, as a version-4 file: an old export plus
     * the old (maybe leaked) password must not open anything saved after the change. Returns the file and the new open DEK.
     */
    fun changeMaster(file: VaultFile, dek: ByteArray, newMaster: CharArray, now: Long, kdf: KdfParams = KdfParams(), random: SecureRandom = secureRandom): Pair<VaultFile, ByteArray> {
        val read = read(file, dek)
        val data = if (resolve(file, dek).version == VaultFile.VERSION) read else read.upgraded(random).fitted()
        val newDek = randomBytes(KEY_BYTES, random)
        try {
            return wrap(newDek, data, newMaster, PasswordUse.NEW, now, kdf, random, file.revision + 1) to newDek
        } catch (e: Throwable) { // An [Error] too (AU2-2).
            newDek.fill(0)
            throw e
        }
    }

    private fun encodeData(data: VaultData): ByteArray = appJson.encodeToString(VaultData.serializer(), data).toByteArray(Charsets.UTF_8)

    fun encodeFile(file: VaultFile): String = appJson.encodeToString(VaultFile.serializer(), file)

    fun decodeFile(text: String): VaultFile = try {
        appJson.decodeFromString(VaultFile.serializer(), text)
    } catch (e: Exception) {
        throw CryptoFailure(NOT_A_VAULT)
    }

    /**
     * Whether a biometric unlock may proceed: only for a version-4 file, within 7 days of the last master check and never
     * with a date in the future. A file [unlock] would open but of version 2 or 3, or without a version, is
     * [BiometricRefusal.UPGRADE], before the clock and the 7 days: passing it to 4 wraps the key again, which needs the
     * master password (2.0, design «Formato v4»). Any other format or version (1, 5…) is
     * [BiometricRefusal.UNSUPPORTED]: the unlock screen offers no fingerprint and shows no notice for it, the key is
     * never tried on it, and the master password then gets «No es una bóveda compatible» ([NOT_A_VAULT]) instead of
     * «Contraseña incorrecta». [highWater] is the highest time the app ever saw (a mark that only rises): a clock set
     * back more than [CLOCK_SLACK_MS] behind it asks for the master password, so setting the clock back no longer
     * stretches the 7 days.
     */
    fun biometricAllowed(file: VaultFile, now: Long, highWater: Long = 0): Boolean = biometricRefusal(file, now, highWater) == null

    /** Why [biometricAllowed] says no, or null when it says yes; the screen words the reasons differently. */
    fun biometricRefusal(file: VaultFile, now: Long, highWater: Long = 0): BiometricRefusal? = when {
        !supported(file) -> BiometricRefusal.UNSUPPORTED
        file.version != VaultFile.VERSION -> BiometricRefusal.UPGRADE
        now < file.masterCheckedAt || now < highWater - CLOCK_SLACK_MS -> BiometricRefusal.CLOCK
        now - file.masterCheckedAt >= MASTER_RECHECK_MS -> BiometricRefusal.MASTER_DUE
        else -> null
    }
}

/**
 * Why the fingerprint is refused: the master password is due (7 days), the clock went backwards, this version cannot
 * open the file (its format or version; the screen shows no notice for it), or the file is of an earlier version and
 * passes to v4 with the master password once ([UPGRADE_NEEDS_MASTER]).
 */
enum class BiometricRefusal { MASTER_DUE, CLOCK, UNSUPPORTED, UPGRADE }

/** How far behind the highest time seen the clock may be before the fingerprint asks for the master password. */
const val CLOCK_SLACK_MS = 5 * 60_000L

/** Biometrics need the master password again after this long. */
const val MASTER_RECHECK_MS = 7L * 24 * 60 * 60_000

/** Words in a seed phrase, and whether the count is one BIP-39 allows. */
fun seedWordCount(words: String): Pair<Int, Boolean> {
    val n = words.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
    return n to (n in setOf(12, 15, 18, 21, 24))
}
