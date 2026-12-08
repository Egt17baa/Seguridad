// Oráculo (3.0, M-11): copia de v2.1.2:app/src/main/java/app/seguridad/vault/EntryForm.kt (scripts/nucleo/copiar-oraculo.sh). No se edita.
package app.seguridad.oraculo.vault

import app.seguridad.oraculo.crypto.MigrationResult
import app.seguridad.oraculo.crypto.TotpSecret
import app.seguridad.oraculo.tools.codes.CellFactory
import app.seguridad.oraculo.tools.qr.QR_WIFI_UNREADABLE
import app.seguridad.oraculo.tools.qr.WIFI_QR_NOT_ADDED
import app.seguridad.oraculo.tools.qr.WIFI_SCAN_NOT_WIFI
import app.seguridad.oraculo.tools.qr.WIFI_SCAN_NOT_WIFI_SIMPLE
import app.seguridad.oraculo.tools.qr.WifiConfig
import app.seguridad.oraculo.tools.qr.WifiQr
import app.seguridad.oraculo.tools.qr.WifiRead
import app.seguridad.oraculo.tools.qr.hiddenMarks
import app.seguridad.oraculo.tools.qr.visibleText
import app.seguridad.oraculo.tools.qr.wifiNotKeptText
import app.seguridad.oraculo.tools.qrBidi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.UUID

// The entry editor keeps a separate field for the LOGIN password and for the SEED's BIP-39 passphrase. With one shared
// field (1.0.0), a password generated under «Acceso» became the passphrase after switching to «Frase semilla», and a
// passphrase creates a different wallet: saved by mistake, it would point the user at an empty one.

/** What the field for [type] starts with: the saved password only when [existing] is of that same type. */
internal fun initialPassword(existing: VaultEntry?, type: EntryType): String =
    if (existing != null && existing.type == type) existing.password else ""

/** The `password` saved for an entry of [type]: the field of that type only, and nothing for NOTE and TOTP. */
internal fun passwordToSave(type: EntryType, loginPassword: String, seedPassphrase: String): String = when (type) {
    EntryType.LOGIN -> loginPassword
    EntryType.SEED -> seedPassphrase
    EntryType.NOTE, EntryType.TOTP, EntryType.IDENTITY, EntryType.CONTACT -> ""
    // 2.0, task 5: their secrets are hidden fields of the template ([fieldsToSave]), never the entry's password.
    EntryType.CARD, EntryType.WIFI, EntryType.LICENSE, EntryType.PASSPORT -> ""
}

// 2.0, task 5: the fields of the templates and the user's own (design «Plantillas», «Campos personalizados»).

/** A custom field with no name. */
const val FIELD_NEEDS_NAME = "Ponle un nombre a cada campo."

/** A date field whose value is not a date. */
fun fieldBadDate(name: String) = "La fecha de «$name» no es válida. Escríbela como DD/MM/AAAA."

/** A number field whose value is not a number. */
fun fieldBadNumber(name: String) = "«$name» solo admite números."

/** The entry's own date of expiry is not a date. */
const val EXPIRY_BAD_DATE = "La fecha de caducidad no es válida. Escríbela como DD/MM/AAAA."

private val NUMBER = Regex("[0-9 .,+-]*")

/**
 * Where the editor keeps what was typed in the template field [key] of [type]: one value per type, so switching type
 * while creating an entry never carries a card's number into a passport's (the same rule as the two passwords above).
 */
fun templateValueKey(type: EntryType, key: String) = "${type.name}:$key"

/** What the editor saves as [VaultEntry.fields]: the fields, or the fixed text of the first problem. */
sealed interface FormFields {
    data class Ok(val fields: List<CustomField>) : FormFields

    data class Problem(val text: String) : FormFields
}

private fun String.cpLength() = codePointCount(0, length)

/**
 * The fields saved for an entry of [type]: first the template's that were filled ([templateValues], by
 * [templateValueKey]; the empty ones are not kept, R-3), with the template's key as their id and [FieldKind.HIDDEN] for
 * its secrets, then the user's own ([custom]) in their order. Dates are kept as `AAAA-MM-DD` ([normalizeDateInput]) and
 * a number holds only digits, spaces and `.,+-`. The limits of one entry ([VaultLimits]) are said here with their
 * texts, before the store refuses them.
 */
fun fieldsToSave(type: EntryType, templateValues: Map<String, String>, custom: List<CustomField>): FormFields {
    val out = ArrayList<CustomField>()
    for (t in Templates.fieldsFor(type)) {
        val raw = templateValues[templateValueKey(type, t.key)].orEmpty()
        val typed = if (t.secret) raw else raw.trim()
        if (typed.isEmpty()) continue
        val value = when (t.kind) {
            FieldKind.DATE -> normalizeDateInput(typed, t.monthYear) ?: return FormFields.Problem(fieldBadDate(t.label))
            FieldKind.NUMBER -> typed.takeIf { NUMBER.matches(it) } ?: return FormFields.Problem(fieldBadNumber(t.label))
            else -> typed
        }
        out += CustomField(t.key, t.label, if (t.secret) FieldKind.HIDDEN else t.kind, value, t.expires)
    }
    for (f in custom) {
        val name = f.name.trim()
        if (name.isEmpty()) return FormFields.Problem(FIELD_NEEDS_NAME)
        if (name.cpLength() > VaultLimits.FIELD_NAME_MAX) return FormFields.Problem(FIELD_NAME_TOO_LONG)
        val value = when (f.kind) {
            FieldKind.DATE -> normalizeDateInput(f.value) ?: return FormFields.Problem(fieldBadDate(name))
            FieldKind.NUMBER -> f.value.trim().takeIf { NUMBER.matches(it) } ?: return FormFields.Problem(fieldBadNumber(name))
            else -> f.value
        }
        out += f.copy(name = name, value = value, expires = f.kind == FieldKind.DATE && f.expires)
    }
    if (out.size > VaultLimits.FIELDS_MAX) return FormFields.Problem(TOO_MANY_FIELDS)
    if (out.any { it.value.cpLength() > VaultLimits.FIELD_VALUE_MAX }) return FormFields.Problem(FIELD_VALUE_TOO_LONG)
    return FormFields.Ok(out)
}

/** The entry's own date of expiry as typed: null for none, or [EXPIRY_BAD_DATE]'s case as [Result.failure]. */
fun expiresAtToSave(text: String): Result<Long?> {
    val iso = normalizeDateInput(text) ?: return Result.failure(IllegalArgumentException(EXPIRY_BAD_DATE))
    return Result.success(if (iso.isEmpty()) null else parseFieldDate(iso)?.let(::expiresAtOf))
}

/**
 * The entry's own date of expiry saved for [type] (re-review N-2): only for a type that has one ([hasOwnExpiry]); for a
 * card, a licence or a passport «Caduca el» is not on screen, so it is never read (no error on a field not shown).
 */
fun entryExpiresAt(type: EntryType, text: String): Result<Long?> = if (hasOwnExpiry(type)) expiresAtToSave(text) else Result.success(null)

/** The reminders the editor offers, in months («No» is null). */
val ROTATE_CHOICES = listOf(3, 6, 12)

/** Whether «cambiar la contraseña cada N meses» applies to [type]: the types with a password that «Salud» reads. */
fun rotates(type: EntryType) = type == EntryType.LOGIN || type == EntryType.WIFI

/** The fields of the form a paste is looked at in. */
enum class FormSlot { TITLE, USERNAME, PASSWORD, URL, NOTES, SEED }

/**
 * A paste waiting for the user's answer: what it looks like ([kind]), the block pasted ([text], a secret), the field it
 * went into and what that field held before and after. Its [toString] never shows any of the texts.
 */
class PasteOffer(val kind: PastedKind, val text: String, val slot: FormSlot, val before: String, val after: String) {
    override fun toString() = "PasteOffer($kind, $slot)"
}

/** What [EntryEditSession.hasUnsavedChanges] compares; its [toString] shows none of the values (they hold secrets). */
private data class FormSnapshot(
    val title: String,
    val username: String,
    val loginPassword: String,
    val seedPassphrase: String,
    val url: String,
    val notes: String,
    val seed: String,
    val totp: TotpSecret,
    val favorite: Boolean,
    val tags: List<String>,
    val notesFormat: NotesFormat,
    val templateValues: Map<String, String>,
    val customFields: List<CustomField>,
    val expiresText: String,
    val rotateMonths: Int?,
) {
    override fun toString() = "FormSnapshot"
}

/** A Google Authenticator export waiting for the user's confirmation: the [entries] it would add and what it leaves out. */
data class PendingMigration(val result: MigrationResult, val entries: List<VaultEntry>, val leftOut: List<String>)

/**
 * 2.1, «Añadir → Red wifi»: a code read in the form that would replace what its four network fields hold, waiting for
 * the dialog ([EntryEditSession.confirmWifiReplace] or [EntryEditSession.cancelWifiReplace]). [typed]: the person
 * typed in those fields (the dialog says «¿Sustituir lo escrito?»); otherwise they hold what an earlier code brought.
 * Only in the session, in memory; its [toString] shows neither the name nor the password.
 */
class WifiReplace(val config: WifiConfig, val typed: Boolean) {
    override fun toString() = "WifiReplace(typed=$typed)"
}

/**
 * 2.1, task 2: when a reading of a wifi code (the camera or an image) started in the form ([EntryEditSession.beginWifiRead]):
 * which loading of the form it was ([generation], up with every clear) and the vault's lock epoch then. A result that
 * comes back with another one, after a lock (also one quickly opened again) or after the form was left, fills nothing.
 */
class WifiReadStart internal constructor(internal val generation: Long, internal val epoch: Int) {
    override fun toString() = "WifiReadStart"
}

/**
 * 2.1.2, R-8: when the 2FA scanner of the form opened ([EntryEditSession.beginOtpRead]), as [WifiReadStart]: which
 * loading of the form it was and the vault's lock epoch then. A scan that comes back with another one fills nothing.
 */
class OtpReadStart internal constructor(internal val generation: Long, internal val epoch: Int) {
    override fun toString() = "OtpReadStart"
}

/** The four network fields of a wifi entry as the form holds them; its [toString] shows none (the password is one). */
private data class WifiFormValues(val ssid: String, val password: String, val security: String, val hidden: String) {
    override fun toString() = "WifiFormValues"
}

/**
 * The four network fields as a new wifi starts: no name, no password, and the security and «hidden» either as
 * [EntryEditSession.load] sets them (WPA, not hidden) or empty, as they are when the wifi was reached through the row of
 * types (review of the branch, I-1: [EntryEditSession.changeType] leaves them empty, and what is saved does not change).
 */
private fun WifiFormValues.untouched() =
    ssid.isEmpty() && password.isEmpty() && (security == "" || security == "WPA") && (hidden == "" || hidden == "false")

/** 2.1, review of the branch (M-3): the two ways the form reads a wifi code, each with its own start. */
enum class WifiReadKind { CAMERA, IMAGE }

/**
 * The entry editor's state (M6 and concern 3 of the CR review), held by the screen's ViewModel for its navigation entry:
 * a rotation keeps every field (both passwords, the seed phrase and the 2FA secret included), the pending Google
 * Authenticator import, the texts on screen and one id for a new entry ([entryId], so a save cut short and tapped again
 * never makes a second entry). Never in saved state: the death of the process loses it, as ruled.
 *
 * It goes ([clear]) when the vault locks after the form was loaded ([vaultStateIs], from a collector not tied to the
 * lifecycle, so also in the background), when the screen is left without a configuration change and when the ViewModel
 * is cleared; [finish] on save and back, for good. Once cleared, the form starts again from the vault's entry
 * ([load]), never from what was typed. The QR inspector's text is applied once per session ([takeHandOver]).
 */
class EntryEditSession(
    cells: CellFactory,
    val id: String?,
    private val initialType: EntryType,
    private val newId: String,
    private val newFieldId: () -> String = { UUID.randomUUID().toString() },
    /** The vault's lock epoch (VaultStore.lockEpoch): a reading of a wifi code counts only within one ([beginWifiRead]). */
    private val lockEpoch: () -> Int = { 0 },
) {
    val existing = cells.cell<VaultEntry?>(null)
    val type = cells.cell(initialType)
    val title = cells.cell("")
    val username = cells.cell("")
    val loginPassword = cells.cell("")
    val seedPassphrase = cells.cell("")
    val url = cells.cell("")
    val notes = cells.cell("")
    val seed = cells.cell("")
    val totp = cells.cell(TotpSecret(""))
    val favorite = cells.cell(false)
    val tagsText = cells.cell("")
    val error = cells.cell<String?>(null)
    val info = cells.cell<String?>(null)
    val saving = cells.cell(false)
    val migration = cells.cell<PendingMigration?>(null)

    // 2.0, task 5. Secrets too (the hidden fields): only here, in memory, and gone with [clear].
    val notesFormat = cells.cell(NotesFormat.PLAIN)

    /** 2.1: a code read in «Añadir → Red wifi» that waits for the dialog before it replaces the fields ([scanWifi]). */
    val wifiReplace = cells.cell<WifiReplace?>(null)

    /** 2.1: the four network fields as the last code read in the form left them ([scanWifi]); null before one. */
    @Volatile private var lastWifiScan: WifiFormValues? = null

    /** 2.1, task 2: up with every [clear], so a reading started before it knows it is late ([WifiReadStart]). */
    @Volatile private var generation = 0L

    /**
     * 2.1, review of the branch (I-2): what the last reading of a wifi code said (refused, not wifi, no permission, no
     * code, an image too big or damaged…), shown under «Escanear QR» and «Elegir imagen»; never «Guardar»'s [error].
     * Fixed texts; only [qrWifiOtherSecurity] carries something of the code, its type of security, cleaned and cut
     * ([wifiNotKeptText]). Goes with a fill, a new reading, leaving wifi and [clear].
     */
    val wifiReadMessage = cells.cell<String?>(null)

    /**
     * 2.1, review of the branch (M-3): when the camera and the picker were opened ([beginWifiRead]), here in the session
     * (which outlives a re-created activity), so a result only takes back the start kept then ([finishWifiRead]).
     */
    private val wifiReads = java.util.concurrent.ConcurrentHashMap<WifiReadKind, WifiReadStart>()

    /** 2.1.2, R-8: the start of the 2FA scanner's reading, kept here as [wifiReads] are ([beginOtpRead]). */
    private val otpRead = java.util.concurrent.atomic.AtomicReference<OtpReadStart?>(null)

    /** What was typed in each template field, by [templateValueKey] (dates as the user writes them). */
    val templateValues = cells.cell<Map<String, String>>(emptyMap())

    /** The user's own fields, in their order (dates as the user writes them). */
    val customFields = cells.cell<List<CustomField>>(emptyList())

    /**
     * Review I-3: one key per row of [customFields], in the same order, that follows its field when one is removed or
     * moved and is never used twice in this session (so a «Ver» of one secret never shows another). Not the field's id.
     */
    private val customRows = cells.cell<List<Long>>(emptyList())

    @Volatile private var rowCounter = 0L

    private fun nextRow(): Long = ++rowCounter

    /** The key the editor composes the field at [index] under ([customRows]); "" when there is none. */
    fun rowKey(index: Int): String = customRows.value.getOrNull(index)?.let { "fila-$it" }.orEmpty()

    /** The entry's own date of expiry, as the user writes it. */
    val expiresText = cells.cell("")
    val rotateMonths = cells.cell<Int?>(null)

    /** Saved, or left with «Atrás»: the screen goes back, and nothing is loaded again. */
    val finished = cells.cell(false)

    /** The fields hold the vault's entry (or a new one's defaults) and what was typed since. */
    @Volatile var loaded = false
        private set

    @Volatile private var handedOver = false

    /** The id the entry is saved with: the existing one's, or one fixed for the whole session. */
    val entryId: String get() = existing.value?.id ?: id ?: newId

    /** Fills the fields from [entries] (the open vault) the first time, and again only after [clear]. */
    fun load(entries: List<VaultEntry>) {
        if (loaded || finished.value) return
        val e = id?.let { i -> entries.firstOrNull { it.id == i } }
        existing.value = e
        type.value = e?.type ?: initialType
        title.value = e?.title.orEmpty()
        username.value = e?.username.orEmpty()
        loginPassword.value = initialPassword(e, EntryType.LOGIN)
        seedPassphrase.value = initialPassword(e, EntryType.SEED)
        url.value = e?.url.orEmpty()
        notes.value = e?.notes.orEmpty()
        seed.value = e?.seedWords.orEmpty()
        totp.value = e?.totp ?: TotpSecret("")
        favorite.value = e?.favorite ?: false
        tagsText.value = e?.tags.orEmpty().joinToString(", ")
        notesFormat.value = e?.notesFormat ?: NotesFormat.PLAIN
        loadFields(e)
        expiresText.value = e?.expiresAt?.let(::expiryDay)?.let { displayDate(it.toString()) }.orEmpty()
        rotateMonths.value = e?.rotateMonths?.takeIf { it in 1..ROTATE_MONTHS_MAX }
        autoTitle.value = null
        baseline.value = snapshot()
        loaded = true
    }

    /**
     * The stored fields of [e]: those of its template (by id, the first of each) to [templateValues], the rest to
     * [customFields]. An id seen twice, or one of the template's on a field of the user's (a copy made elsewhere), gets a
     * new one, so each row of the editor is one field. Dates are shown as DD/MM/AAAA. A visible template field stored as
     * [FieldKind.HIDDEN] (only hostile or hand-made imported data does that) goes to [customFields], hidden, and the
     * template's field stays empty (2.1.2, R-26 and M-3 of its review).
     */
    private fun loadFields(e: VaultEntry?) {
        val values = HashMap<String, String>()
        val custom = ArrayList<CustomField>()
        val rows = ArrayList<Long>()
        val ids = HashSet<String>()
        val type = e?.type ?: initialType
        for (f in e?.fields.orEmpty()) {
            val t = Templates.templateField(type, f.id)
            val k = templateValueKey(type, f.id)
            // 2.1.2, R-26: a field stored as hidden never fills a visible field of the template: it stays one of the user's,
            // hidden and with an id of its own (below), whatever id it carried.
            val hiddenOnVisible = t != null && !t.secret && f.kind == FieldKind.HIDDEN
            if (t != null && !hiddenOnVisible && k !in values) {
                values[k] = when {
                    t.monthYear -> displayMonthYear(f.value)
                    t.kind == FieldKind.DATE -> displayDate(f.value)
                    else -> f.value
                }
            } else {
                val id = f.id.takeIf { t == null && ids.add(it) } ?: newFieldId().also { ids.add(it) }
                // Review I-1: a field with the id of a template's secret (a repeated one) stays hidden as one of the user's.
                val kind = if (t?.secret == true) FieldKind.HIDDEN else f.kind
                custom += f.copy(id = id, kind = kind, value = if (f.kind == FieldKind.DATE) displayDate(f.value) else f.value)
                rows += nextRow()
            }
        }
        // Ruling T5, ronda 1: a card, licence or passport offers no date of its own (M-4): the one a copy brought fills
        // the template's expiry when it is empty, so the next save keeps it there instead of losing it.
        val expiryField = Templates.fieldsFor(type).firstOrNull { it.expires }
        val own = e?.expiresAt?.let(::expiryDay)?.toString()
        if (expiryField != null && own != null && values[templateValueKey(type, expiryField.key)].isNullOrBlank()) {
            values[templateValueKey(type, expiryField.key)] = if (expiryField.monthYear) displayMonthYear(own) else displayDate(own)
        }
        // A new wifi starts as the most common network: WPA, not hidden.
        if (e == null && type == EntryType.WIFI) {
            values[templateValueKey(type, WIFI_SECURITY_KEY)] = "WPA"
            values[templateValueKey(type, WIFI_HIDDEN_KEY)] = "false"
        }
        templateValues.value = values
        customFields.value = custom
        customRows.value = rows
    }

    /**
     * The type chosen while creating an entry (re-review N-2). To a type whose template has its expiry (card, licence,
     * passport), a date typed in «Caduca el» goes to that field if it is empty, so it is not dropped silently; «Caduca
     * el» keeps it for a type with its own date.
     */
    fun changeType(to: EntryType) {
        type.value = to
        // 2.1: a code waiting to replace a wifi's fields goes when the entry stops being a wifi.
        if (to != EntryType.WIFI) {
            wifiReplace.value = null
            wifiReadMessage.value = null
        }
        val field = Templates.fieldsFor(to).firstOrNull { it.expires } ?: return
        val typed = expiresText.value.trim()
        if (typed.isNotEmpty() && templateValue(to, field.key).isBlank()) setTemplateValue(to, field.key, typed)
    }

    /** What was typed in the template field [key] of [type]. */
    fun templateValue(type: EntryType, key: String): String = templateValues.value[templateValueKey(type, key)].orEmpty()

    fun setTemplateValue(type: EntryType, key: String, value: String) {
        templateValues.value = templateValues.value + (templateValueKey(type, key) to value)
    }

    /**
     * Adds a field of the user's at the end: null, or the fixed text of why not (no name, a name too long, or no room
     * left: the 30 of an entry, counting the fixed fields of the type's template).
     */
    fun addField(name: String, kind: FieldKind, expires: Boolean): String? {
        val n = name.trim()
        if (n.isEmpty()) return FIELD_NEEDS_NAME
        if (n.codePointCount(0, n.length) > VaultLimits.FIELD_NAME_MAX) return FIELD_NAME_TOO_LONG
        if (customFields.value.size >= Templates.customFieldsRoom(type.value)) return TOO_MANY_FIELDS
        customFields.value = customFields.value + CustomField(newFieldId(), n, kind, "", expires = kind == FieldKind.DATE && expires)
        customRows.value = customRows.value + nextRow()
        return null
    }

    /** The value of the field of the user's at [index]. */
    fun setFieldValue(index: Int, value: String) {
        val list = customFields.value
        if (index in list.indices) customFields.value = list.toMutableList().also { it[index] = it[index].copy(value = value) }
    }

    /** Whether the date field at [index] is one the notices look at; nothing for a field that is not a date. */
    fun setFieldExpires(index: Int, expires: Boolean) {
        val list = customFields.value
        if (index in list.indices && list[index].kind == FieldKind.DATE) {
            customFields.value = list.toMutableList().also { it[index] = it[index].copy(expires = expires) }
        }
    }

    /** Moves the field at [index] one place up ([delta] -1) or down (+1); nothing past either end. */
    fun moveField(index: Int, delta: Int) {
        val list = customFields.value
        val to = index + delta
        if (index !in list.indices || to !in list.indices) return
        customFields.value = list.toMutableList().also { val f = it.removeAt(index); it.add(to, f) }
        customRows.value = customRows.value.toMutableList().also { if (index in it.indices && to in it.indices) it.add(to, it.removeAt(index)) }
    }

    fun removeField(index: Int) {
        val list = customFields.value
        if (index in list.indices) {
            customFields.value = list.toMutableList().also { it.removeAt(index) }
            customRows.value = customRows.value.toMutableList().also { if (index in it.indices) it.removeAt(index) }
        }
    }

    // 2.0, task 7 (design «Formulario»): the title from the URL, the question after a paste, and «¿Guardar los cambios?».

    /**
     * A paste that looks like a 2FA link or a seed phrase, waiting for the user's answer ([acceptPaste], [declinePaste]).
     * It holds what was pasted (a secret): only here, in memory, and gone with [clear].
     */
    val pasteOffer = cells.cell<PasteOffer?>(null)

    /** «Atrás» with changes: the dialog «¿Guardar los cambios?» is up. */
    val askingToLeave = cells.cell(false)

    /** The BIP-39 lists a paste is read with; null until the ViewModel has them (then no phrase is recognised). */
    @Volatile var seedLists: SeedLists? = null

    /** The title [titleFromUrl] filled; while the title is still it, it follows the URL. */
    private val autoTitle = cells.cell<String?>(null)

    /** What the form held right after [load]: [hasUnsavedChanges] compares with it. Null when nothing is loaded. */
    private val baseline = cells.cell<FormSnapshot?>(null)

    /**
     * What the form would save, as compared by [hasUnsavedChanges]: the texts that are trimmed on save, trimmed; the
     * template values that are not empty (an empty one is no value); not the type (a new entry that only changes its
     * type loses nothing) and not what is on screen only (errors, notices, dialogs).
     */
    private fun snapshot() = FormSnapshot(
        title.value.trim(), username.value.trim(), loginPassword.value, seedPassphrase.value, url.value.trim(), notes.value,
        seed.value.trim(), totp.value, favorite.value, normalizeTags(tagsText.value), notesFormat.value,
        templateValues.value.filterValues { it.isNotEmpty() }, customFields.value, expiresText.value.trim(), rotateMonths.value,
    )

    /**
     * Whether something changed since the form was loaded (from the vault, or a new entry's defaults): the dialog of
     * «Atrás» asks only then. Compared with the form as loaded, never with the vault's entry, so what the load tidies (the
     * dates shown as DD/MM/AAAA, a repeated field id, a copy's expiry in the template) is never a change.
     */
    val hasUnsavedChanges: Boolean get() = loaded && baseline.value.let { it != null && it != snapshot() }

    /** The cell of [slot]. */
    private fun slotCell(slot: FormSlot) = when (slot) {
        FormSlot.TITLE -> title
        FormSlot.USERNAME -> username
        FormSlot.PASSWORD -> loginPassword
        FormSlot.URL -> url
        FormSlot.NOTES -> notes
        FormSlot.SEED -> seed
    }

    /**
     * The field [slot] changed to [value] (its own change callback, the only caller). The URL fills an empty title
     * ([titleFromUrl]), and keeps it in step while the title is the one it filled. A block pasted at once ([pastedBlock])
     * that looks like a 2FA link or a seed phrase ([detectPasted]) is offered as that type ([pasteOffer]): only for a new
     * entry (an existing one keeps its type), and only when it is not that type already. The paste stays in the field as
     * pasted until the user answers.
     */
    fun typed(slot: FormSlot, value: String) {
        val cell = slotCell(slot)
        val before = cell.value
        cell.value = value
        if (slot == FormSlot.URL) followUrl(value)
        if (!loaded || existing.value != null) return
        val block = pastedBlock(before, value) ?: return
        val kind = detectPasted(block, seedLists) ?: return
        if ((kind == PastedKind.OTPAUTH && type.value == EntryType.TOTP) || (kind == PastedKind.SEED && type.value == EntryType.SEED)) return
        pasteOffer.value = PasteOffer(kind, block, slot, before, value)
    }

    private fun followUrl(value: String) {
        val current = title.value
        val auto = autoTitle.value
        if (current.isNotBlank() && current != auto) return
        val t = titleFromUrl(value)
        when {
            t != null -> {
                title.value = t
                autoTitle.value = t
            }
            auto != null && current == auto -> {
                title.value = ""
                autoTitle.value = null
            }
        }
    }

    /**
     * «Sí» to [pasteOffer]: the paste goes out of the field it was pasted in (back to what it held before, if the field
     * still holds the paste), and the type changes. A seed phrase goes to the phrase's field; a 2FA link is returned, for
     * the ViewModel to read as a scan (`applyOtpAuth`, where CRY-B02 is). Null, and nothing done, once the form was
     * cleared (a lock while the question was up).
     */
    fun acceptPaste(): String? {
        val offer = pasteOffer.value ?: return null
        pasteOffer.value = null
        if (!loaded) return null
        val cell = slotCell(offer.slot)
        if (cell.value == offer.after) {
            cell.value = offer.before
            if (offer.slot == FormSlot.URL) followUrl(offer.before)
        }
        return when (offer.kind) {
            PastedKind.SEED -> {
                changeType(EntryType.SEED)
                seed.value = offer.text.trim()
                null
            }
            PastedKind.OTPAUTH -> {
                changeType(EntryType.TOTP)
                offer.text.trim()
            }
        }
    }

    /** «No» to [pasteOffer]: everything stays as pasted. */
    fun declinePaste() {
        pasteOffer.value = null
    }

    /**
     * Where the form was going when «¿Guardar los cambios?» opened ([askToLeave]): a tab, or null for «Atrás» (the form
     * ends). Only a call, never text; gone with [clear], «Seguir editando» and a failed save.
     */
    @Volatile private var pendingLeave: (() -> Unit)? = null

    /** «Atrás» (the bar's arrow and the system's back): [askToLeave] with no other place to go. */
    fun back() = askToLeave(null)

    /**
     * Leaving the form towards [go] (another tab, review I-1 of task 7), or with «Atrás» when null. With changes, the
     * dialog opens, without an old error on it (m-1), and [go] waits for its answer; without changes, [go] runs (or the
     * form ends). While a save is under way nothing is asked (m-2): «Atrás» waits, since the screen goes by itself when
     * the save ends, and a tab waits for the save too (re-review N-1): it opens once the entry is saved ([takeLeave]),
     * and a save that fails keeps the form, with its error on screen, instead of losing it silently.
     */
    fun askToLeave(go: (() -> Unit)?) {
        when {
            saving.value -> if (go != null) pendingLeave = go
            hasUnsavedChanges -> {
                error.value = null
                pendingLeave = go
                askingToLeave.value = true
            }
            go != null -> go()
            else -> finish()
        }
    }

    /** «Seguir editando», or the dialog dismissed: back to the form, as it was, and nowhere to go. */
    fun keepEditing() {
        askingToLeave.value = false
        pendingLeave = null
    }

    /**
     * «Descartar»: nothing is saved. With «Atrás» the form ends ([finish]); towards a tab, what was typed goes first
     * ([clear]) and then the tab opens. Nothing while a save is under way (m-2: the save would happen all the same).
     */
    fun discard() {
        if (saving.value) return
        val go = pendingLeave
        pendingLeave = null
        askingToLeave.value = false
        if (go == null) {
            finish()
        } else {
            clear()
            go()
        }
    }

    /** «Guardar» of the dialog passed the checks: the dialog goes, and the place to go waits for the save ([takeLeave]). */
    fun savingToLeave() {
        askingToLeave.value = false
    }

    /** Where to go once the save of the dialog ended (or null); taken once. A failed save drops it the same way. */
    fun takeLeave(): (() -> Unit)? = pendingLeave.also { pendingLeave = null }

    /** A re-created activity: a place to go of the old one is not followed (its dialog goes, the form stays). */
    internal fun dropLeave() {
        if (pendingLeave != null) {
            pendingLeave = null
            askingToLeave.value = false
        }
    }

    /** The vault's state: open loads the form (if it was cleared), any other state after it was loaded clears it. */
    fun vaultStateIs(unlocked: Boolean, entries: List<VaultEntry>) {
        if (unlocked) load(entries) else if (loaded) clear()
    }

    /** The QR inspector's [text] the first time it is offered in this session; null afterwards (a rotation, a new unlock). */
    fun takeHandOver(text: String?): String? {
        if (text == null || handedOver) return null
        handedOver = true
        return text
    }

    /**
     * 2.0, task 9: a wifi code the QR inspector handed over ([takeHandOver]) fills a new wifi's fields: the name, the
     * password, the type of security and whether it is hidden, and the title when it has none (with the name, as it
     * came: shown through `plainReportText`, editable before saving). Nothing is saved: only the form's «Guardar» does,
     * with its checks and its `sinceLock`. A code the form cannot hold ([WifiQr.parse] null), or an existing entry of
     * another type, fills nothing and says so ([WIFI_QR_NOT_ADDED]). Nothing before the form is loaded (a lock cleared it).
     */
    fun applyWifiQr(text: String) {
        if (!loaded) return
        val c = WifiQr.parse(text)
        val other = existing.value?.let { it.type != EntryType.WIFI } == true
        if (c == null || other) {
            error.value = WIFI_QR_NOT_ADDED
            return
        }
        fillWifi(c)
    }

    /**
     * The network [c] in a wifi's four fields, and the title when it has none (with the name, as it came); remembered
     * as the last reading ([lastWifiScan]), so a second code knows those fields were not typed.
     */
    private fun fillWifi(c: WifiConfig) {
        if (existing.value == null) changeType(EntryType.WIFI)
        setTemplateValue(EntryType.WIFI, WIFI_SSID_KEY, c.ssid)
        setTemplateValue(EntryType.WIFI, WIFI_PASSWORD_KEY, c.password)
        setTemplateValue(EntryType.WIFI, WIFI_SECURITY_KEY, c.security)
        setTemplateValue(EntryType.WIFI, WIFI_HIDDEN_KEY, if (c.hidden) "true" else "false")
        if (title.value.isBlank()) title.value = c.ssid
        error.value = null
        wifiReadMessage.value = null
        lastWifiScan = wifiFormValues()
    }

    private fun wifiFormValues() = WifiFormValues(
        templateValue(EntryType.WIFI, WIFI_SSID_KEY), templateValue(EntryType.WIFI, WIFI_PASSWORD_KEY),
        templateValue(EntryType.WIFI, WIFI_SECURITY_KEY), templateValue(EntryType.WIFI, WIFI_HIDDEN_KEY),
    )

    /**
     * 2.1, «Añadir → Red wifi»: the text of a code read with the camera or from an image ([raw]), analysed here and never
     * kept: only the values it gives stay, in the fields. Through [WifiQr.read], the inspector's reader, with its rules:
     * - not a wifi code: nothing of it is shown, only [WIFI_SCAN_NOT_WIFI] (or [WIFI_SCAN_NOT_WIFI_SIMPLE] with
     *   «Modo sencillo» on, [simpleMode], where the inspector is not in «Herramientas»);
     * - one that cannot be read safely: [QR_WIFI_UNREADABLE]; one the vault does not keep (WPA3, SAE, …): why
     *   ([wifiNotKeptText]);
     * - one the form can hold fills the four network fields and the title when it has none ([fillWifi]) if they are as
     *   a new wifi starts; otherwise it waits in [wifiReplace] for the dialog, which says whether what is there was typed
     *   (it is not what the last code left).
     * Nothing is saved: only the form's «Guardar». Nothing before the form is loaded (a lock cleared it), and nothing on
     * an existing entry or a type other than wifi (the reader is only in «Añadir → Red wifi»).
     */
    fun scanWifi(raw: String, simpleMode: Boolean) {
        if (!loaded || existing.value != null || type.value != EntryType.WIFI) return
        when (val r = WifiQr.read(raw)) {
            null -> wifiReadMessage.value = if (simpleMode) WIFI_SCAN_NOT_WIFI_SIMPLE else WIFI_SCAN_NOT_WIFI
            WifiRead.Malformed -> wifiReadMessage.value = QR_WIFI_UNREADABLE
            is WifiRead.Unsupported -> wifiReadMessage.value = wifiNotKeptText(r.why, r.security)
            is WifiRead.Usable -> {
                val now = wifiFormValues()
                if (now.untouched()) {
                    fillWifi(r.config)
                } else {
                    error.value = null
                    wifiReadMessage.value = null
                    wifiReplace.value = WifiReplace(r.config, typed = now != lastWifiScan)
                }
            }
        }
    }

    /**
     * 2.1, task 2, and M-3 of the review of the branch: the camera or the picker ([kind]) opens, and the start of its
     * reading is kept here; false when the form is not loaded (nothing to fill, nothing opens). The message of an earlier
     * reading goes. Its result takes the start back with [finishWifiRead] and goes to [scanWifi] or [wifiReadFailed].
     */
    fun beginWifiRead(kind: WifiReadKind): Boolean {
        if (!loaded) return false
        wifiReads[kind] = WifiReadStart(generation, lockEpoch())
        wifiReadMessage.value = null
        return true
    }

    /**
     * The result of the reading [kind] arrived: the start kept when it opened, once; null when none is open (none began,
     * or a [clear] dropped it). The only way to a [WifiReadStart], so a result never takes a new one.
     */
    fun finishWifiRead(kind: WifiReadKind): WifiReadStart? = wifiReads.remove(kind)

    /** The camera or the picker ([kind]) could not open: its start goes, and [message] (a fixed text) says why. */
    fun wifiReadNotOpened(kind: WifiReadKind, message: String) {
        wifiReads.remove(kind)
        if (loaded) wifiReadMessage.value = message
    }

    /**
     * The form a reading started in ([since]) is still this one: loaded, not cleared since, no lock since, and still a
     * new wifi (as [scanWifi] asks), so a reading whose type was changed meanwhile says nothing.
     */
    private fun isCurrent(since: WifiReadStart) =
        loaded && since.generation == generation && since.epoch == lockEpoch() && existing.value == null && type.value == EntryType.WIFI

    /**
     * An image is about to be read for [since]: true, and the reading's message goes, only in the form the reading
     * started in; false otherwise (M-2: then the image is not read at all).
     */
    fun wifiReadBegan(since: WifiReadStart): Boolean {
        if (!isCurrent(since)) return false
        wifiReadMessage.value = null
        return true
    }

    /**
     * The code a reading brought ([raw]) as [scanWifi] reads it, only in the form the reading started in ([since]): a
     * result that comes late (after a lock, also one quickly opened again, or after the form was left) fills nothing.
     */
    fun scanWifi(raw: String, simpleMode: Boolean, since: WifiReadStart) {
        if (isCurrent(since)) scanWifi(raw, simpleMode)
    }

    /** Why a reading failed ([message], a fixed text), under the buttons ([wifiReadMessage]); nothing when it comes late ([since]). */
    fun wifiReadFailed(message: String, since: WifiReadStart) {
        if (isCurrent(since)) wifiReadMessage.value = message
    }

    /**
     * 2.1, review of the branch (M-5) and N-I1 of the director's recheck: while the name of a wifi network has characters
     * that are not seen or that change the order of the text, read or typed, the name as the inspector shows it, with
     * each of them marked ([visibleText]), and the inspector's alert ([qrBidi], with the marks of [hiddenMarks]), which
     * names those marks; the screen shows the name right above the alert (as RT-24 in the wifi QR screen). Null
     * otherwise, and on any other type. It follows the field, so it goes once the name is written again without them.
     */
    fun wifiNameAlert(): Pair<String, String>? {
        if (type.value != EntryType.WIFI) return null
        val name = templateValue(EntryType.WIFI, WIFI_SSID_KEY)
        val marks = hiddenMarks(name)
        return if (marks.isEmpty()) null else visibleText(name) to qrBidi(marks.joinToString(", "))
    }

    /**
     * «Sustituir» in the dialog: the code waiting in [wifiReplace] fills the fields. Nothing once a lock cleared it, nor
     * (as in [scanWifi]) on an existing entry or a type other than wifi.
     */
    fun confirmWifiReplace() {
        val r = wifiReplace.value ?: return
        wifiReplace.value = null
        if (!loaded || existing.value != null || type.value != EntryType.WIFI) return
        fillWifi(r.config)
    }

    /** «Cancelar» in the dialog: the code is dropped, and the fields stay as they were. */
    fun cancelWifiReplace() {
        wifiReplace.value = null
    }

    /**
     * 2.1.2, R-8: the 2FA scanner opens, and the start of its reading is kept here, as [beginWifiRead] does; false when
     * the form is not loaded (nothing to fill, the scanner does not open).
     */
    fun beginOtpRead(): Boolean {
        if (!loaded) return false
        otpRead.set(OtpReadStart(generation, lockEpoch()))
        return true
    }

    /** The scan came back: the start kept when the scanner opened, once; null when none is open (or a [clear] dropped it). */
    fun finishOtpRead(): OtpReadStart? = otpRead.getAndSet(null)

    /** The scanner could not open: its start goes. */
    fun otpReadNotOpened() {
        otpRead.set(null)
    }

    /** Whether a scan that started at [since] may fill this form: loaded, not cleared since and no lock since. */
    fun otpReadIsCurrent(since: OtpReadStart): Boolean = loaded && since.generation == generation && since.epoch == lockEpoch()

    /** Everything typed, the pending import and the texts go; [load] fills the form again from the vault. */
    fun clear() {
        existing.value = null
        type.value = initialType
        title.value = ""
        username.value = ""
        loginPassword.value = ""
        seedPassphrase.value = ""
        url.value = ""
        notes.value = ""
        seed.value = ""
        totp.value = TotpSecret("")
        favorite.value = false
        tagsText.value = ""
        notesFormat.value = NotesFormat.PLAIN
        templateValues.value = emptyMap()
        customFields.value = emptyList()
        customRows.value = emptyList()
        expiresText.value = ""
        rotateMonths.value = null
        error.value = null
        info.value = null
        saving.value = false
        migration.value = null
        pasteOffer.value = null
        wifiReplace.value = null
        wifiReadMessage.value = null
        wifiReads.clear()
        otpRead.set(null)
        lastWifiScan = null
        generation++
        askingToLeave.value = false
        pendingLeave = null
        autoTitle.value = null
        baseline.value = null
        loaded = false
    }

    /** Saved or left with «Atrás»: cleared for good, and the screen goes back ([finished]). */
    fun finish() {
        clear()
        finished.value = true
    }
}

/**
 * The ViewModel's wiring of this session (m6 of the CR re-review), here so it is tested: follows the vault's [state] in
 * [scope] (the ViewModel's, not tied to the lifecycle), so a lock clears the form at once even with no composition (the
 * app in the background), and the next unlock loads it again from the vault.
 */
fun EntryEditSession.followVault(state: Flow<VaultState>, scope: CoroutineScope): Job = scope.launch {
    state.collect { vaultStateIs(it is VaultState.Unlocked, (it as? VaultState.Unlocked)?.entries.orEmpty()) }
}

/** The screen left the composition: a rotation ([changingConfigurations]) keeps what was typed, any other way out clears it. */
fun EntryEditSession.left(changingConfigurations: Boolean) {
    if (!changingConfigurations) clear() else dropLeave()
}

/**
 * Review I-1 of task 7: the tabs of the app ask the open editor before they leave it. Only a Boolean ([hasChanges]) and
 * a call ([ask], with where to go) pass through it, never anything typed. The editor registers while it is on screen;
 * with none, or none with changes, [leave] goes at once.
 */
class LeaveGuard {
    private class Holder(val hasChanges: () -> Boolean, val ask: (go: () -> Unit) -> Unit)

    @Volatile private var holder: Holder? = null

    /** The editor on screen; the returned call takes it out again (only if it is still the one registered). */
    fun register(hasChanges: () -> Boolean, ask: (go: () -> Unit) -> Unit): () -> Unit {
        val h = Holder(hasChanges, ask)
        holder = h
        return { if (holder === h) holder = null }
    }

    /** Towards [go] (a tab): the editor's dialog first when it has changes. */
    fun leave(go: () -> Unit) {
        val h = holder
        if (h != null && h.hasChanges()) h.ask(go) else go()
    }
}

/** The editor's registration with [guard] ([LeaveGuard]): its changes, and its dialog ([EntryEditSession.askToLeave]). */
fun EntryEditSession.guardedBy(guard: LeaveGuard): () -> Unit = guard.register({ hasUnsavedChanges }) { go -> askToLeave(go) }

/** The ViewModel's onCleared: the navigation entry is gone for good. */
fun EntryEditSession.cleared() = clear()

/** 2.0, task 5: the title of a duplicate ([VaultStore.duplicate]). */
fun duplicateTitle(title: String) = "$title (copia)"

/** The card's «Duplicar». */
const val DUPLICATE = "Duplicar"

/** What the card says after «Duplicar» (design: «y lo dice»); [title] as shown. */
fun duplicatedText(title: String) = "Se ha creado «$title», sin adjuntos ni historial."

/** The button that opens the duplicate. */
const val DUPLICATE_OPEN = "Abrir la copia"
