// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.pk.Card
import app.seguridad.crypto.pk.MAX_NAME_BYTES
import app.seguridad.crypto.pk.cardBytes
import app.seguridad.crypto.pk.cardQr
import app.seguridad.crypto.pk.cardText
import app.seguridad.crypto.pk.fingerprint
import app.seguridad.crypto.pk.hasForbiddenNameCharacter
import app.seguridad.crypto.pk.strictUtf8
import app.seguridad.imports.plainReportText
import java.nio.charset.CharacterCodingException
import java.text.Normalizer
import java.util.Locale

/*
 * La lógica de la pestaña «Contactos» que no es de pantalla (así se prueba en jvm-check): el aviso de cada tarjeta que
 * llega, la validación del nombre, el formato de la huella, la lista de contactos, la marca de verificado y los
 * mensajes de error. Las pantallas (`ui/screens/Contacts*.kt`, `IdentityScreen.kt`) solo dibujan lo que sale de aquí.
 *
 * Los nombres que salen de una tarjeta los elige otra persona: aquí son datos y la pantalla los dibuja siempre como
 * texto plano. Ningún texto de esta pestaña promete lo que la app no puede prometer (ni «imposible de descifrar», ni
 * «a prueba de cuánticos», ni «validez legal», ni «como Signal»): `ContactsViewTest` lo comprueba.
 */

// ---- Textos fijos ----

/** Lo que dice la pantalla de la identidad (una línea, del dictamen jurídico). */
const val IDENTITY_EXPLANATION =
    "Tu identidad sirve para que tus contactos te cifren mensajes y para firmar. Se guarda solo en tu bóveda cifrada y en tus copias."

/** Lo que no protege la identidad (dicho siempre, sin exagerar): si se pierde, lo antiguo se puede leer. */
const val IDENTITY_RISK = "Si alguien consiguiera tu identidad, podría leer lo que te enviaron antes y firmar en tu nombre."

/** Una tarjeta pegada o escaneada que no cabe (se rechaza sin guardarla ni decodificarla). */
const val TOO_BIG_CARD = "La tarjeta es demasiado grande"

/** Primer aviso al borrar la identidad (el del diseño). */
const val DELETE_IDENTITY_WARNING =
    "Los contactos tendrán que volver a añadirte y lo que te enviaron a esta identidad ya no se podrá abrir. Esto no se puede deshacer."

/** Segunda confirmación al borrar la identidad (O-1 del Abogado Digital, revisión final de la 2.0). */
const val DELETE_IDENTITY_CONFIRMATION =
    "Se borrará tu identidad de esta bóveda: no pasa por la papelera ni se puede deshacer. Las copias ya hechas " +
        "(automáticas o exportadas) pueden conservar la identidad que tenían."

/**
 * Revisión, CR-3: qué enseña un marco de «Contactos» con la bóveda abierta. Una bóveda de la versión 2 abierta con la
 * maestra deja la subida a la 4 pendiente, y entonces pedir la maestra no serviría de nada ([VaultStore.confirmMaster] no
 * la pasa a la 3): con la subida pendiente se enseña lo que espera, sin campo de contraseña. [ContactsGate.Master] queda
 * solo para [VaultStore.needsMasterForContacts] sin subida pendiente.
 */
sealed interface ContactsGate {
    data object Content : ContactsGate
    data object Master : ContactsGate
    data class Notice(val text: String) : ContactsGate
}

/** [needsMaster], [asking] y [copying]: `needsMasterForContacts`, `pendingUpgrade` y `upgradeCopying` del almacén. */
fun contactsGate(needsMaster: Boolean, asking: Boolean, copying: Boolean): ContactsGate = when {
    !needsMaster -> ContactsGate.Content
    asking -> ContactsGate.Notice(UPGRADE_PENDING)
    copying -> ContactsGate.Notice(UPGRADE_COPYING)
    else -> ContactsGate.Master
}

/**
 * La bóveda es de la versión 2 (abierta con la huella): hace falta la maestra una vez antes de guardar identidad o contactos.
 * R-4 del Abogado Digital (revisión final de la 2.0): sin «La bóveda se abrió con la huella», que no sería cierto si un
 * cambio futuro lo enseñara por otro camino.
 */
const val NEEDS_MASTER_NOTICE =
    "Para guardar tu identidad y tus contactos hace falta tu contraseña maestra, una sola vez."

/** Debajo de la huella de un contacto. */
const val FINGERPRINT_HELP = "Compárala con la que ve tu contacto en su móvil"

/** Lo que dice el detalle de un contacto sin verificar. */
const val UNVERIFIED_NOTICE =
    "Sin verificar: no sabes si esta tarjeta es de quien dice. Compara la huella con tu contacto en persona o por llamada y márcalo cuando coincida."

/**
 * Los nombres se pueden imitar (con letras de otro alfabeto que se ven igual): el aviso de «claves cambiadas» por nombre no
 * lo detecta. La defensa es la huella y la marca «sin verificar».
 */
const val SIMILAR_NAME_WARNING =
    "Un nombre se puede imitar con letras parecidas: lo que identifica a un contacto es su huella, y la marca «sin verificar» importa."

/** La pregunta antes de marcar a un contacto como verificado. */
const val VERIFY_QUESTION =
    "¿La huella que ves aquí es idéntica, cifra a cifra, a la que ve tu contacto en su móvil? Márcalo como verificado solo si la has comparado en persona o por llamada."

/** La bóveda se bloqueó mientras se guardaba (o ya estaba bloqueada). */
const val VAULT_CLOSED = "La bóveda está cerrada"

private const val UNKNOWN_CARD = "No se pudo leer la tarjeta"
private const val NOT_OPENED = "No se pudo abrir la bóveda"
private const val NOT_SAVED = "No se pudo guardar"
internal const val NOT_SAVED_STATE = "No se pudo guardar: hace falta la contraseña maestra o ya existe una identidad"
private const val NAME_EMPTY = "Escribe un nombre"
private const val NAME_NOT_TEXT = "El nombre no es texto válido"
private const val NAME_FORBIDDEN = "El nombre tiene caracteres de control, de dirección del texto, invisibles o no permitidos"
/**
 * CADENAS-4 (auditoría 1.3.0): un nombre que se parece a lo que la app escribe junto a un contacto («verificado», «sin
 * verificar», la ✓) o a la línea de mi propia firma («Firmado por ti»). Ver [imitatesTrustMark].
 */
const val NAME_IMITATES_MARK =
    "El nombre no puede parecerse a la marca de verificación («verificado», «sin verificar», ✓) ni a tu propia firma («ti», «tú»)"
private const val NEW_CONTACT_NAME = "Contacto nuevo"
private const val NEW_SUFFIX = " (nuevo)"

// ---- El aviso de una tarjeta que llega ----

/** Cómo de grave es un aviso: la pantalla elige el color. */
enum class NoticeLevel { INFO, WARNING, DANGER }

/**
 * Lo que la pantalla enseña de una tarjeta que llega. [title] y [body] van encima de la huella y [footer] debajo (puede
 * estar vacío). [saveLabel] es el texto del único botón que guarda, o `null` si **no se puede guardar** (sin botón).
 */
data class CardNotice(
    val level: NoticeLevel,
    val title: String,
    val body: String,
    val saveLabel: String?,
    val footer: String = "",
)

/**
 * El aviso de [check] (la comparación de la tarjeta con mi identidad y los contactos, `checkIncomingCard`). [viaQr] es
 * que la tarjeta se escaneó (queda verificada si se guarda) y no que se pegó (queda sin verificar).
 *
 * - [CardCheck.New]: se puede guardar.
 * - [CardCheck.Same]: «Ya lo tienes: <nombre guardado>», o «Es tu propia tarjeta» si es la de mi identidad. No se guarda.
 * - [CardCheck.SharedKem]: aviso fuerte y **sin botón para guardar**: dos tarjetas legítimas nunca comparten la clave de
 *   cifrado. El aviso es **neutro**: no dice cuál de las dos es la falsa, porque quien publica una tarjeta con una clave
 *   ajena puede haber llegado antes, y entonces la que se rechaza es la legítima. Desde que la firma del remitente cubre
 *   la identidad entera del destinatario, a quien copia la clave no le sirve para leer ni para hacerse pasar por nadie.
 *   **Con mi propia identidad** no hay neutralidad que guardar (la clave de cifrado es mía y solo yo tengo su clave
 *   privada): el texto dice que es una copia falsa de mi clave.
 * - [CardCheck.KeysChanged]: aviso, y solo «Guardar como contacto nuevo»: nunca sustituye al antiguo.
 * - [CardCheck.NameIsMine] (2.1.2, R-24): el mismo aviso y el mismo botón, con un título y un cuerpo propios: mi identidad
 *   no es un contacto que haya cambiado de móvil (O-5 del Abogado). Si además hay un contacto que se llama así y la
 *   pantalla enseña su huella ([otherFingerprintShown], la de [savedFingerprint]), el cuerpo lo dice al final (R-2 del
 *   Abogado final).
 * - [CardCheck.UnreadableNamesake] (3.0, R35-3): el mismo botón y el mismo pie, con el texto del Abogado y sin huella guardada
 *   que enseñar.
 *
 * Los nombres que salen de aquí son los **guardados** por el usuario (`VaultEntry.title`); el que trae la tarjeta no se usa.
 */
fun incomingCardNotice(check: CardCheck, viaQr: Boolean, otherFingerprintShown: Boolean = false): CardNotice = when (check) {
    is CardCheck.New -> if (viaQr) {
        CardNotice(
            NoticeLevel.INFO,
            NEW_CONTACT_NAME,
            "Se guardará como verificado porque has escaneado su QR. Eso solo vale si lo has escaneado delante de tu contacto.",
            "Guardar contacto",
        )
    } else {
        CardNotice(
            NoticeLevel.INFO,
            NEW_CONTACT_NAME,
            "Se guardará como sin verificar.",
            "Guardar contacto",
            footer = "Si te la han enviado por un chat, compara esta huella con tu contacto en persona o por llamada.",
        )
    }
    is CardCheck.Same ->
        if (check.entry.type == EntryType.IDENTITY) {
            CardNotice(NoticeLevel.INFO, "Es tu propia tarjeta", "No hace falta añadirla: es la de tu identidad.", null)
        } else {
            CardNotice(NoticeLevel.INFO, "Ya lo tienes: ${plainReportText(shownContactTitle(check.entry.title))}", "Esta tarjeta tiene las mismas claves que ese contacto.", null)
        }
    is CardCheck.SharedKem -> CardNotice(
        NoticeLevel.DANGER,
        "Clave de cifrado repetida",
        if (check.entry.type == EntryType.IDENTITY) {
            // La X-Wing es mía y solo yo tengo su clave privada: no hay duda de cuál es la copia.
            "Esta tarjeta usa la clave de cifrado de tu identidad con otra firma: es una copia falsa de tu clave. No se guarda."
        } else {
            "Esta tarjeta usa la misma clave de cifrado que ${plainReportText(shownContactTitle(check.entry.title))}, con otra firma. Una de las dos es falsa: " +
                "compara la huella con las dos personas, en persona o por llamada. No se guarda."
        },
        null,
    )
    // R-24 (O-5 del Abogado): the same level, button and footer as KeysChanged, with its own title and body (no «tu contacto»).
    is CardCheck.NameIsMine -> CardNotice(
        NoticeLevel.WARNING,
        "Esta tarjeta lleva tu nombre",
        "Esta tarjeta lleva el mismo nombre que tu identidad, pero trae otras claves: no es tu tarjeta. Puede ser de otra " +
            "persona que se llama igual o de alguien que intenta hacerse pasar por ti. Si la guardas, queda como un contacto " +
            "nuevo. Compara su huella con esa persona." +
            // R-2 of the Abogado's final ruling: only when the screen shows that contact's fingerprint ([savedFingerprint]).
            if (check.alsoContact != null && otherFingerprintShown) " $NAMESAKE_FINGERPRINT_SHOWN" else "",
        SAVE_AS_NEW_CONTACT,
        footer = savedAsNewFooter(viaQr),
    )
    is CardCheck.KeysChanged -> CardNotice(
        NoticeLevel.WARNING,
        "Las claves de este contacto han cambiado",
        "Esta tarjeta se parece a tu contacto «${plainReportText(check.entry.title)}», pero trae otras claves. Puede que haya cambiado de móvil o " +
            "de identidad, o que alguien intente hacerse pasar por él. No sustituye a tu contacto: si la guardas, queda como un " +
            "contacto nuevo. Compara las dos huellas con él.",
        SAVE_AS_NEW_CONTACT,
        footer = savedAsNewFooter(viaQr),
    )
    is CardCheck.UnreadableNamesake -> CardNotice(
        NoticeLevel.WARNING,
        "Ya tienes un contacto con este nombre",
        "Clavero no puede leer la tarjeta guardada de tu contacto «${plainReportText(check.entry.title)}», así que no puede compararla " +
            "con esta. Esta puede ser de la misma persona, de otra que se llama igual o de alguien que intenta hacerse pasar por " +
            "ella. Si la guardas, queda como un contacto nuevo. Compara su huella con esa persona. Si es la misma persona, " +
            "después puedes borrar el contacto antiguo.",
        SAVE_AS_NEW_CONTACT,
        footer = savedAsNewFooter(viaQr),
    )
}

private const val SAVE_AS_NEW_CONTACT = "Guardar como contacto nuevo"

/** R-2 of the Abogado's final ruling: why «Huella del contacto que ya tienes» shows with a card that has my name. */
private const val NAMESAKE_FINGERPRINT_SHOWN = "También tienes un contacto que se llama así: abajo ves su huella."

/** The footer of a card that can only be saved as a new contact ([CardCheck.KeysChanged], [CardCheck.NameIsMine], [CardCheck.UnreadableNamesake]). */
private fun savedAsNewFooter(viaQr: Boolean): String = (if (viaQr) {
    "Al haberla escaneado se guardará como verificado: solo vale si la has escaneado delante de tu contacto. "
} else {
    "Se guardará como sin verificar hasta que compares su huella en persona o por llamada. "
}) + SIMILAR_NAME_WARNING

/**
 * La huella de la entrada guardada con la que choca [check], para enseñarla junto a la de la tarjeta que llega: la del
 * contacto con las claves cambiadas ([CardCheck.KeysChanged]), o la del contacto o de mi identidad que usa la misma clave
 * de cifrado ([CardCheck.SharedKem], cuyo aviso pide comparar las dos). Con [CardCheck.NameIsMine], solo la del contacto
 * que además se llama así ([CardCheck.NameIsMine.alsoContact], revisión final de la 2.1.2, B2-2), nunca la de mi
 * identidad (no es la persona con quien comparar la huella). `null` con los demás resultados, o si la entrada no se lee.
 * Las huellas son públicas.
 */
fun savedFingerprint(check: CardCheck): String? = try {
    when (check) {
        is CardCheck.KeysChanged -> cardFingerprint(check.entry.contactCard())
        is CardCheck.SharedKem ->
            if (check.entry.type == EntryType.IDENTITY) check.entry.openIdentity().use { fingerprint(it.edPublic, it.kemPublic) }
            else cardFingerprint(check.entry.contactCard())
        is CardCheck.NameIsMine -> check.alsoContact?.let { cardFingerprint(it.contactCard()) }
        is CardCheck.New, is CardCheck.Same, is CardCheck.UnreadableNamesake -> null
    }
} catch (e: CryptoFailure) {
    null
}

/**
 * El nombre con el que se rellena el campo al guardar [check]: el de la tarjeta si es nueva; con las claves cambiadas,
 * con mi nombre ([CardCheck.NameIsMine]) o con el de un contacto que no se lee ([CardCheck.UnreadableNamesake]), el de la tarjeta más « (nuevo)» (para no tener dos con el mismo nombre). Si no
 * cabe en el límite, vacío (2.1.2, R-25): el nombre tal cual es el del contacto o el mío, y no se propone. Con cualquier
 * otro resultado (que no se guarda), vacío. También vacío si el nombre de la tarjeta imita la marca de verificación
 * ([imitatesTrustMark], CADENAS-4): la tarjeta se sigue leyendo, pero ese nombre no se propone.
 */
fun suggestedContactName(check: CardCheck): String = when (check) {
    // CADENAS-4: un nombre que imita la marca no se propone (el campo queda vacío y [imitatedCardNameText] lo enseña aparte).
    is CardCheck.New -> if (imitatesTrustMark(check.card.name)) "" else check.card.name
    is CardCheck.KeysChanged -> suggestedNewName(check.card)
    is CardCheck.NameIsMine -> suggestedNewName(check.card)
    is CardCheck.UnreadableNamesake -> suggestedNewName(check.card)
    is CardCheck.Same, is CardCheck.SharedKem -> ""
}

private fun suggestedNewName(card: Card): String {
    val candidate = if (card.name.isBlank()) NEW_CONTACT_NAME else card.name + NEW_SUFFIX
    return when {
        imitatesTrustMark(card.name) -> ""
        checkContactName(candidate) is ContactName.Valid -> candidate
        else -> "" // R-25: never the name as it is, which repeats the one it collides with.
    }
}

/**
 * CADENAS-4: lo que se dice, encima del campo del nombre, de una tarjeta que se puede guardar ([CardCheck.New],
 * [CardCheck.KeysChanged], [CardCheck.NameIsMine] o [CardCheck.UnreadableNamesake]) cuyo nombre imita la marca ([imitatesTrustMark]): el nombre va entero entre «», aparte, y el
 * campo queda vacío ([suggestedContactName]). `null` con cualquier otro nombre o resultado.
 */
fun imitatedCardNameText(check: CardCheck): String? {
    val card = when (check) {
        is CardCheck.New -> check.card
        is CardCheck.KeysChanged -> check.card
        is CardCheck.NameIsMine -> check.card
        is CardCheck.UnreadableNamesake -> check.card
        is CardCheck.Same, is CardCheck.SharedKem -> return null
    }
    return if (imitatesTrustMark(card.name)) cardNameImitatesText(card.name) else null
}

/** El texto de [imitatedCardNameText] con el nombre [name] de la tarjeta. */
fun cardNameImitatesText(name: String): String =
    "La tarjeta trae el nombre «$name», que se puede confundir con la marca de verificación o con tu propia firma: " +
        "escribe tú el nombre del contacto."

// ---- El nombre de un contacto ----

/** El resultado de [checkContactName]: el nombre ya normalizado y recortado, o el motivo (en español) de que no valga. */
sealed interface ContactName {
    data class Valid(val name: String) : ContactName

    data class Invalid(val message: String) : ContactName
}

/**
 * Si [raw] vale como nombre guardado de un contacto. Se normaliza a NFC y tiene que ser texto (sin sustitutos sueltos) y no
 * tener ningún carácter de la lista fija prohibida de las tarjetas (`hasForbiddenNameCharacter`, también en los extremos);
 * después se recortan los espacios de los extremos y tiene que quedar algo, de como mucho [MAX_NAME_BYTES] bytes en UTF-8
 * (bytes, no caracteres).
 * Es la misma regla que se aplica al nombre de una tarjeta al leerla, más una (CADENAS-4): el nombre no puede imitar la
 * marca de verificación ([imitatesTrustMark]). Esa solo vale para lo que se escribe ahora (al guardar un contacto nuevo,
 * al cambiar un nombre y en mi propio nombre): las tarjetas se siguen leyendo igual y un contacto ya guardado con un
 * nombre así se sigue leyendo; solo al cambiarle el nombre hay que poner otro.
 */
fun checkContactName(raw: String): ContactName {
    val normalized = Normalizer.normalize(raw, Normalizer.Form.NFC)
    // Antes de recortar: un carácter prohibido en los extremos (un salto de línea, un separador) se avisa, no se quita en silencio.
    try {
        strictUtf8(normalized)
    } catch (e: CharacterCodingException) {
        return ContactName.Invalid(NAME_NOT_TEXT)
    }
    if (hasForbiddenNameCharacter(normalized)) return ContactName.Invalid(NAME_FORBIDDEN)
    val name = normalized.trim()
    if (name.isEmpty()) return ContactName.Invalid(NAME_EMPTY)
    val size = strictUtf8(name).size
    if (size > MAX_NAME_BYTES) {
        return ContactName.Invalid("El nombre es demasiado largo: como máximo $MAX_NAME_BYTES bytes en UTF-8 (tiene $size)")
    }
    if (imitatesTrustMark(name)) return ContactName.Invalid(NAME_IMITATES_MARK)
    return ContactName.Valid(name)
}

/** Las marcas de verificación (✓ ✔ ☑ ✅ √ ⍻ 🗸 🗹 y la de Egeo): ninguna puede ir en un nombre. */
private val CHECK_MARKS = setOf(0x2713, 0x2714, 0x2611, 0x2705, 0x221A, 0x237B, 0x1F5F8, 0x1F5F9, 0x10102)

private val COMBINING_MARKS = Regex("\\p{M}+")

/**
 * Letras latinas que se leen como otra y que NFKD no pliega (revisión F5, M3): las versalitas («ᴠᴇʀɪꜰɪᴄᴀᴅᴏ ᴄᴏɴ ǫʀ»),
 * la i sin punto (ı), la ʋ y la ȷ, con la letra que parecen.
 */
private val LATIN_LOOK_ALIKES: Map<Char, Char> = mapOf(
    '\u1D00' to 'a', '\u0299' to 'b', '\u1D04' to 'c', '\u1D05' to 'd', '\u1D07' to 'e', '\uA730' to 'f',
    '\u0262' to 'g', '\u029C' to 'h', '\u026A' to 'i', '\u1D09' to 'i', '\u1D0A' to 'j', '\u1D0B' to 'k',
    '\u029F' to 'l', '\u1D0C' to 'l', '\u1D0D' to 'm', '\u0274' to 'n', '\u1D0E' to 'n', '\u1D0F' to 'o',
    '\u1D10' to 'o', '\u1D11' to 'o', '\u1D12' to 'o', '\u1D13' to 'o', '\u01EB' to 'o', '\u1D18' to 'p',
    '\uA7AF' to 'q', '\u0280' to 'r', '\u1D19' to 'r', '\u1D1A' to 'r', '\uA731' to 's', '\u1D1B' to 't',
    '\u1D1C' to 'u', '\u1D20' to 'v', '\u028B' to 'v', '\u1D21' to 'w', '\u028F' to 'y', '\u1D22' to 'z',
    '\u0131' to 'i', '\u0237' to 'j',
)

/**
 * Si [c] encierra una palabra como en «(tú)»: toda la puntuación de apertura y de cierre de Unicode y las comillas de
 * apertura y de cierre (categorías Ps, Pe, Pi y Pf: «( [ { « ‹ ⟨ ⟦ ⦇ ⸨ ❨ 〘 【 「…»), más «<», «>» y los techos y suelos
 * «⌈ ⌉ ⌊ ⌋», que Unicode da como símbolos matemáticos (Sm). Revisión F5, m2.
 */
private fun isBracket(c: Char): Boolean = when (Character.getType(c).toByte()) {
    Character.START_PUNCTUATION, Character.END_PUNCTUATION,
    Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION,
    -> true
    else -> c in "<>\u2308\u2309\u230A\u230B"
}

/**
 * Lo que sustituye a un signo de [isBracket] en el nombre plegado: un carácter de uso privado, que no es una letra y que
 * ningún nombre guardado puede llevar (la lista fija de las tarjetas lo prohíbe), así que no se confunde con nada.
 */
private const val BRACKET_MARK = '\uE000'

/** «tu» o «ti» entre dos signos de [isBracket] (ya cambiados por [BRACKET_MARK]), en cualquier sentido: «(tú)», «»tú«», «[ti]»… */
private val BRACKETED_YOU = Regex("\uE000t[iu]\uE000")

/** Lo que se lee como una «i» o una «o» en «ver1ficado», «ver!ficado», «verif|cado» o «verificad0»: solo para buscar «verifi». */
private fun digitOrSignAsLetter(c: Char): Char = when (c) {
    '1', '!', '|', '\u00A1', '\u01C0' -> 'i'
    '0' -> 'o'
    else -> c
}

/**
 * CADENAS-4 y CLAVE-PUBLICA-1 (auditoría 1.3.0): si [name] se puede confundir con lo que la app escribe junto al nombre
 * de un contacto («verificado», «sin verificar», la ✓) o con mi propia firma («Firmado por ti»).
 *
 * **Lo que detecta.** El nombre se pasa a NFKD, se le quitan las marcas combinantes (los acentos) y se pone en minúsculas;
 * las letras latinas de [LATIN_LOOK_ALIKES] se cambian por la que parecen. Entonces, sí, si:
 *  - lleva una marca de verificación ([CHECK_MARKS]: ✓ ✔ ☑ ✅ √ ⍻ 🗸 🗹 y la de Egeo);
 *  - con «1», «!», «|», «¡» y «ǀ» como «i» y «0» como «o», y quedándose solo con las letras, contiene «verifi».
 *    Así caen «verificado», «verificada», «sin verificar», «Verificado», «verificádo», «verified», «v e r i f i c a d o»,
 *    «ｖｅｒｉｆｉｃａｄｏ», «ᴠᴇʀɪꜰɪᴄᴀᴅᴏ», «verıfıcado», «ʋerificado», «ver1ficado», «verif1cado» y «ver!ficado». Las cifras
 *    solo cuentan como letras para esta búsqueda: «Lucía 10» vale;
 *  - solo con sus letras es «ti» o «tu» («tú», «Tú», «ᴛɪ»…);
 *  - lleva «tu» o «ti» entre dos signos de [isBracket], en cualquier sentido y con espacios o no: «(tú)», «[tú]»,
 *    «{ti}», ««tú»», «‹ti›», «⸨tú⸩», «❨tú❩», «⦇tú⦈», «⟦tú⟧», «〘tú〙», «⌈tú⌉», «<tú>».
 *
 * **Lo que no detecta** (se acepta: la línea del remitente pone el estado real delante y el nombre entre «», y en las
 * listas la marca real va debajo del nombre):
 *  - letras de otros alfabetos que se parecen a las latinas («vеrificado» con una е cirílica, «νerificado» con una ν
 *    griega, «ᴠᴇʀɪғɪᴄᴀᴅᴏ» con una ғ cirílica);
 *  - letras latinas que no están en [LATIN_LOOK_ALIKES] («ꝟerificado», «veꞃificado») y otras letras en lugar de la «i»
 *    («verlficado» con una ele);
 *  - «tu» o «ti» separados con otros signos («Ana - tú», «Ana: tú») y los emoji que no son una marca de verificación (👍).
 *
 * Es una regla para lo que se escribe o llega ahora ([checkContactName] y [suggestedContactName]); un contacto ya
 * guardado así se sigue leyendo y se enseña entre «» ([shownContactTitle]).
 */
fun imitatesTrustMark(name: String): Boolean {
    if (name.codePoints().anyMatch { it in CHECK_MARKS }) return true
    val decomposed = COMBINING_MARKS.replace(Normalizer.normalize(name, Normalizer.Form.NFKD), "")
    val folded = buildString(decomposed.length) {
        for (c in decomposed) {
            val lower = c.lowercaseChar()
            append(LATIN_LOOK_ALIKES[lower] ?: LATIN_LOOK_ALIKES[c] ?: if (isBracket(c)) BRACKET_MARK else lower)
        }
    }
    val letters = folded.filter { it.isLetter() }
    if ("verifi" in folded.map(::digitOrSignAsLetter).filter { it.isLetter() }.joinToString("")) return true
    if (letters == "ti" || letters == "tu") return true
    return BRACKETED_YOU.containsMatchIn(folded.filterNot { it.isWhitespace() })
}

/**
 * El nombre guardado [title] tal como se enseña en las listas, el detalle y los avisos: entre «» si imita la marca
 * ([imitatesTrustMark]; solo un contacto guardado antes de la 1.3.0 o que viene en una copia), para que no pase por la
 * marca real, que va aparte. Cualquier otro, tal cual.
 */
fun shownContactTitle(title: String): String = if (imitatesTrustMark(title)) "«$title»" else title

/** [checkContactName], pero un nombre en blanco vale (y es `""`): mi tarjeta puede ir sin nombre, y quien la recibe pone el suyo. */
fun checkOwnName(raw: String): ContactName = if (raw.isBlank()) ContactName.Valid("") else checkContactName(raw)

// ---- La huella ----

/** La huella de [card] (6 grupos de 5 cifras): la que ve su dueño en su móvil. No depende del nombre. */
fun cardFingerprint(card: Card): String = fingerprint(card.edPublic, card.kemPublic)

private val FINGERPRINT_FORMAT = Regex("(\\d{5} ){5}\\d{5}")

/**
 * La huella en dos filas de tres grupos (para leerla en voz alta y que quepa en cualquier pantalla). Una cadena que no
 * tiene el formato de [fingerprint] se devuelve tal cual, en una sola fila.
 */
fun fingerprintRows(fingerprint: String): List<String> {
    if (!FINGERPRINT_FORMAT.matches(fingerprint)) return listOf(fingerprint)
    val groups = fingerprint.split(' ')
    return groups.chunked(3).map { it.joinToString(" ") }
}

// ---- Mi tarjeta ----

/**
 * La tarjeta de mi identidad, calculada de una vez: los bytes, el texto para compartir (Base64url), el texto del QR
 * (Base45) y la huella. Es todo público; la [Identity] que la produjo ya está cerrada.
 */
class MyCard(val bytes: ByteArray, val text: String, val qrText: String, val fingerprint: String)

/**
 * La tarjeta de esta identidad, con el nombre que ella se ha puesto (`username`; vacío si no se ha puesto ninguno, y
 * quien la recibe escribe el suyo). Abre la identidad y la cierra antes de volver. Lanza [CryptoFailure] si la entrada no
 * es una identidad o el nombre no vale.
 */
fun VaultEntry.myCard(): MyCard = openIdentity().use { id ->
    val bytes = id.cardBytes(username)
    MyCard(bytes, cardText(bytes), cardQr(bytes), fingerprint(id.edPublic, id.kemPublic))
}

// ---- La lista de contactos ----

/**
 * Los contactos de [entries] cuyo nombre guardado contiene [text] (sin distinguir mayúsculas ni acentos, como la búsqueda
 * de la bóveda), por orden de nombre. Nunca la identidad ni otros tipos.
 */
fun contactsList(entries: List<VaultEntry>, text: String): List<VaultEntry> =
    entries.query(ListQuery(text = text, type = EntryType.CONTACT))

/** Lo que se escribe junto al nombre en la lista y en el detalle. */
fun verificationMark(entry: VaultEntry): String = when {
    !entry.verified -> "sin verificar"
    entry.verifiedBy == "qr" -> "verificado con QR"
    entry.verifiedBy == "fingerprint" -> "verificado con la huella"
    else -> "verificado"
}

/**
 * El contacto [entry] marcado como verificado por la huella en [now]. Si ya estaba verificado (por QR o por huella) se
 * devuelve igual, sin cambiar cómo se verificó. Solo vale para un contacto.
 */
fun markVerified(entry: VaultEntry, now: Long): VaultEntry {
    require(entry.type == EntryType.CONTACT) { "Solo se verifica un contacto" }
    if (entry.verified) return entry
    return entry.copy(verified = true, verifiedAt = now, verifiedBy = "fingerprint", updatedAt = now)
}

/**
 * El contacto [entry] con el nombre [name], que tiene que valer según [checkContactName] (si no, `IllegalArgumentException`);
 * se guarda el nombre ya normalizado. La tarjeta y la verificación no cambian.
 */
fun renamedContact(entry: VaultEntry, name: String, now: Long): VaultEntry {
    require(entry.type == EntryType.CONTACT) { "Solo se renombra un contacto" }
    val valid = checkContactName(name) as? ContactName.Valid ?: throw IllegalArgumentException("Nombre no válido")
    return entry.copy(title = valid.name, updatedAt = now)
}

// ---- Mensajes de error ----

/** El mensaje de una tarjeta que no se pudo leer: el de la [CryptoFailure] (ya en español) o uno genérico. */
fun cardReadErrorMessage(e: Throwable): String = (e as? CryptoFailure)?.message?.takeIf { it.isNotBlank() } ?: UNKNOWN_CARD

/**
 * Lo mismo que dice la pantalla de desbloqueo cuando falla la contraseña maestra ([masterUnlockErrorText]: lo que el
 * almacén distingue, tal cual; lo demás, «Contraseña incorrecta»), y un texto genérico para cualquier otro fallo.
 */
fun masterFailureMessage(e: Throwable): String = if (e is CryptoFailure) masterUnlockErrorText(e) else NOT_OPENED

/**
 * Qué decir de lo que devolvió `upsert` o `delete` (true si guardó; false si la bóveda estaba bloqueada), o `null` si todo fue bien.
 */
fun saveFailureMessage(result: Result<Boolean>): String? {
    val e = result.exceptionOrNull() ?: return if (result.getOrNull() == true) null else VAULT_CLOSED
    // Revisión, CR-6: los textos fijos del almacén (la subida pendiente, un tope, la maestra, una sola identidad) dicen
    // qué pasó; lo demás, como antes.
    return storeSaveErrorText(e, fallback = if (e is IllegalStateException) NOT_SAVED_STATE else NOT_SAVED)
}
