// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.pk.Card
import app.seguridad.crypto.pk.Identity
import app.seguridad.crypto.pk.cardNameOrNull
import app.seguridad.crypto.pk.newIdentitySeed
import app.seguridad.crypto.pk.parseCard
import app.seguridad.crypto.secureRandom
import app.seguridad.imports.compareKey
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import java.util.UUID

/*
 * La identidad y los contactos como entradas de la bóveda (diseño: «Identidad y contactos en la bóveda»). Solo existen en
 * una bóveda de la versión 3 o 4. Codificación, que se lee para siempre:
 *  - `identitySeed`: la semilla de 32 bytes en Base64 estándar con relleno (`java.util.Base64`);
 *  - `card`: los bytes canónicos de la tarjeta (`cardBytes`), también en Base64 estándar con relleno.
 *
 * Todo el código de aquí es sin estado: ningún campo guarda una [Identity] ni una semilla.
 */

private const val BAD_IDENTITY = "La identidad guardada no es válida"
private const val BAD_STORED_CARD = "La tarjeta guardada del contacto no se puede leer"
private const val CARD_MISMATCH = "La tarjeta no coincide con sus bytes"
private const val QR = "qr"

/**
 * 3.0, tarea 3.2: abrir la identidad, o usarla, sin memoria o con los 64 sitios del núcleo ocupados. No nombra la memoria: el núcleo
 * da el mismo código en los dos casos.
 */
const val PK_NOW_NOT = "Clavero no puede hacer esto ahora. Ciérralo del todo, vuelve a abrirlo e inténtalo otra vez."

private val encoder = Base64.getEncoder()
private val decoder = Base64.getDecoder()

/** La entrada de la identidad, o `null` si todavía no hay (solo puede haber una). */
fun List<VaultEntry>.identity(): VaultEntry? = firstOrNull { it.type == EntryType.IDENTITY }

/**
 * Una [Identity] nueva con la semilla de esta entrada **en cada llamada**: quien llama la cierra (`openIdentity().use { }`),
 * y cerrada, usarla lanza [IllegalStateException]. Lanza [CryptoFailure] si la entrada no es una identidad o su semilla no
 * es Base64 de 32 bytes. El array con la semilla se pone a cero antes de volver; el `String` de la entrada no se puede
 * borrar de la memoria (como las contraseñas del resto de entradas). Sin memoria, o sin sitio en el núcleo, [CryptoFailure]
 * con [PK_NOW_NOT].
 */
fun VaultEntry.openIdentity(): Identity {
    if (type != EntryType.IDENTITY) throw CryptoFailure(BAD_IDENTITY)
    val seed = try {
        decoder.decode(identitySeed)
    } catch (e: IllegalArgumentException) {
        throw CryptoFailure(BAD_IDENTITY)
    }
    try {
        sinMemoria(PK_NOW_NOT) { return Identity(seed) } // Lanza CryptoFailure si no mide 32 bytes.
    } finally {
        seed.fill(0)
    }
}

/**
 * La entrada de una identidad nueva: semilla de 32 bytes de [random] (el array se pone a cero al terminar) y un id
 * propio. Su título es «Mi identidad». Guardarla es cosa de `VaultStore.upsert`, que rechaza una segunda.
 */
fun newIdentityEntry(now: Long, random: SecureRandom = secureRandom): VaultEntry {
    val seed = newIdentitySeed(random)
    try {
        return VaultEntry(
            id = UUID.randomUUID().toString(),
            type = EntryType.IDENTITY,
            title = EntryType.IDENTITY.label,
            identitySeed = encoder.encodeToString(seed),
            createdAt = now,
            updatedAt = now,
        )
    } finally {
        seed.fill(0)
    }
}

/**
 * La misma identidad con una semilla nueva («Renovar identidad»): conserva el `id`, `createdAt` y el nombre de la tarjeta,
 * y pone `updatedAt` = [now]. La semilla sale de [random] como en [newIdentityEntry] (con `newIdentitySeed`, que luego
 * deriva las claves Ed25519 y X-Wing igual que al crearla), y el array se pone a cero al terminar. Las claves de antes
 * no se pueden recuperar de la entrada nueva: lo cifrado para ellas ya no se abre. Lanza [CryptoFailure] si [old] no es
 * una identidad. Guardarla es cosa de `VaultStore.upsert`, que sustituye la entrada por su `id`.
 */
fun renewedIdentityEntry(old: VaultEntry, now: Long, random: SecureRandom = secureRandom): VaultEntry {
    if (old.type != EntryType.IDENTITY) throw CryptoFailure(BAD_IDENTITY)
    val seed = newIdentitySeed(random)
    try {
        return old.copy(identitySeed = encoder.encodeToString(seed), updatedAt = now)
    } finally {
        seed.fill(0)
    }
}

/**
 * La entrada de un contacto con la tarjeta [card], que tiene que ser la que dicen sus bytes canónicos [cardBytes] (se
 * vuelve a leer con `parseCard`, firma incluida; si no coincide, [CryptoFailure]). Queda verificado solo si [viaQr]
 * (la tarjeta se escaneó en persona): `verifiedBy` = `"qr"`. Pegada como texto, no. El título es el nombre de la tarjeta
 * («Contacto» si no tiene), que quien la guarda puede cambiar.
 */
fun newContactEntry(card: Card, cardBytes: ByteArray, now: Long, viaQr: Boolean): VaultEntry {
    if (parseCard(cardBytes) != card) throw CryptoFailure(CARD_MISMATCH)
    return VaultEntry(
        id = UUID.randomUUID().toString(),
        type = EntryType.CONTACT,
        title = card.name.ifBlank { EntryType.CONTACT.label },
        card = encoder.encodeToString(cardBytes),
        createdAt = now,
        updatedAt = now,
        verified = viaQr,
        verifiedAt = if (viaQr) now else 0,
        verifiedBy = if (viaQr) QR else "",
    )
}

/**
 * La tarjeta guardada de este contacto, **siempre con `parseCard`** (firma incluida): nunca se arma una [Card] a mano.
 * Si lo guardado ya no se lee (Base64 roto, tarjeta dañada, firma que no cuadra), lanza [CryptoFailure]; nunca da una
 * tarjeta parcial.
 */
fun VaultEntry.contactCard(): Card {
    if (type != EntryType.CONTACT) throw CryptoFailure(BAD_STORED_CARD)
    val bytes = try {
        decoder.decode(card)
    } catch (e: IllegalArgumentException) {
        throw CryptoFailure(BAD_STORED_CARD)
    }
    return parseCard(bytes)
}

/** Quién firmó lo que se acaba de abrir. */
sealed interface Sender {
    /** La firma es de mi propia identidad. */
    data object Me : Sender

    /**
     * La firma es de este contacto (verificado o no: eso lo dice la entrada). [sameKeyCount] es cuántos contactos guardan
     * esa misma Ed25519 (A16a: con más de uno, la pantalla lo avisa).
     */
    data class Contact(val entry: VaultEntry, val sameKeyCount: Int = 1) : Sender

    /** La firma es válida, pero de una clave que no es mía ni de ningún contacto. */
    data object UnknownKey : Sender

    /** No lleva firma. */
    data object Unsigned : Sender
}

/**
 * Quién es el firmante con la Ed25519 [senderEd]: `null` es [Sender.Unsigned]; si coincide con mi identidad, [Sender.Me]
 * (tiene prioridad sobre un contacto con mis mismas claves); si coincide con uno o más contactos, [Sender.Contact] con
 * cuántos son ([sameKeyCount]). A16a: entre varios con la misma Ed25519 gana el verificado y, entre iguales, el de
 * `updatedAt` mayor (el más reciente); con todo igual, el primero de la lista. Si no, [Sender.UnknownKey]. Un contacto
 * cuya tarjeta no se lee, o una identidad rota, se saltan: nunca lanza por los datos. Las claves son públicas, así que se comparan con
 * `contentEquals`, sin tiempo constante (como en [checkIncomingCard]).
 */
fun senderOf(senderEd: ByteArray?, entries: List<VaultEntry>): Sender {
    if (senderEd == null) return Sender.Unsigned
    if (ownKeys(entries)?.first?.contentEquals(senderEd) == true) return Sender.Me
    val matches = contactsWithKey(senderEd, entries)
    var best = matches.firstOrNull() ?: return Sender.UnknownKey
    for (entry in matches) {
        val better = if (entry.verified != best.verified) entry.verified else entry.updatedAt > best.updatedAt
        if (better) best = entry
    }
    return Sender.Contact(best, matches.size)
}

/** Cuántos contactos (con tarjeta legible) guardan la Ed25519 [senderEd]; ni mi identidad ni otras entradas cuentan. */
fun sameKeyCount(senderEd: ByteArray, entries: List<VaultEntry>): Int = contactsWithKey(senderEd, entries).size

private fun contactsWithKey(senderEd: ByteArray, entries: List<VaultEntry>): List<VaultEntry> =
    entries.filter { readableCard(it)?.edPublic?.contentEquals(senderEd) == true }

/** Qué hacer con una tarjeta que llega (la lógica; los avisos son de la pantalla). */
sealed interface CardCheck {
    /** Nadie la tiene todavía: se puede añadir. */
    data class New(val card: Card) : CardCheck

    /**
     * Las dos claves son las de [entry]: ya está. Si [entry] es la identidad ([EntryType.IDENTITY]), es mi propia tarjeta.
     */
    data class Same(val entry: VaultEntry) : CardCheck

    /**
     * La clave X-Wing de la tarjeta es la de [entry] (un contacto o mi identidad) y la Ed25519 no: una de las dos tarjetas
     * copia la clave de cifrado de la otra (unknown key-share), y no se sabe cuál, porque la copia pudo llegar antes. Aviso
     * fuerte y neutro; no se debe añadir. La firma del remitente cubre la Ed25519 y la X-Wing del destinatario, así que
     * la copia no sirve para que lo firmado para una se tome por firmado para la otra.
     */
    data class SharedKem(val entry: VaultEntry, val card: Card) : CardCheck

    /**
     * Las claves de [entry] han cambiado: la tarjeta lleva su misma Ed25519 con otra X-Wing, o su mismo nombre
     * normalizado con otras claves.
     */
    data class KeysChanged(val entry: VaultEntry, val card: Card) : CardCheck

    /**
     * 2.1.2, R-24: la tarjeta lleva el nombre normalizado de mi identidad ([entry], su `username`) con otras claves. No es
     * un contacto, así que su aviso es propio (O-5 del Abogado); como [KeysChanged], solo se guarda como contacto nuevo.
     * Revisión final de la 2.1.2, B2-2: [alsoContact] es el primer contacto que además se llama así (su título o el
     * nombre de su tarjeta, como en el paso 5), o `null`; su huella guardada se enseña para comparar ([savedFingerprint]).
     */
    data class NameIsMine(val entry: VaultEntry, val card: Card, val alsoContact: VaultEntry? = null) : CardCheck

    /**
     * 3.0 (CR-1, R35-3): la tarjeta lleva el nombre de [entry], un contacto cuya tarjeta guardada no se lee, así que no hay
     * claves ni huella con que compararla: puede ser la suya, vuelta a enviar, o la de otra persona. Solo se guarda como
     * contacto nuevo.
     */
    data class UnreadableNamesake(val entry: VaultEntry, val card: Card) : CardCheck
}

/**
 * Compara [card] con mi identidad y con los contactos de [entries], en este orden de evaluación:
 *  1. [CardCheck.Same]: las dos claves son las de una entrada (un contacto o mi identidad);
 *  2. [CardCheck.SharedKem]: la X-Wing es la de una entrada (un contacto o mi identidad) y la Ed25519 no;
 *  3. [CardCheck.KeysChanged]: la Ed25519 es la de un contacto y la X-Wing no (aunque el nombre difiera);
 *  4. [CardCheck.NameIsMine] (2.1.2, R-24): el nombre, comparado como se ve ([contactNameKey]), es el de mi identidad
 *     (su `username`, el de mi tarjeta), con otras claves; si además es el de un contacto (como en el paso 5), ese
 *     contacto va en [CardCheck.NameIsMine.alsoContact] (revisión final, B2-2);
 *  5. [CardCheck.KeysChanged]: el nombre, con la misma clave, es el de un contacto (su título o el nombre de su tarjeta)
 *     con otras claves;
 *  6. [CardCheck.UnreadableNamesake] (3.0, R35-3): el nombre, con la misma clave, es el título de un contacto cuya tarjeta no
 *     se lee (por ejemplo, porque su nombre no está en el NFC del núcleo, R25);
 *  7. [CardCheck.New].
 * Un nombre vacío no coincide con nada. Los pasos 4 a 6 usan la misma clave: sin invisibles (ZWJ, ZWNJ…), en NFKC (las
 * letras de ancho completo son las normales), con cada tramo de espacios (también el de no separación) como uno solo y
 * sin distinguir mayúsculas, y al final en el NFC del núcleo (RZ2-1 y su repaso): el del móvil no ordena las marcas que su
 * Unicode no conoce, y el nombre de toda tarjeta que se lee viene en el del núcleo. Un nombre de persona no se trata como un dominio: «bea.ruiz» no es «Bea» (ronda de la tarea
 * 11, M-2). **Límite con nombre:** las letras parecidas de otra escritura (la «е» cirílica en «Bеa») y también las de
 * la latina (revisión final de la 2.1.2, B2-3: la «ı» sin punto, las versalitas como «ʀ» o «ᴀ», una «I» mayúscula por
 * una «l», «rn» por «m») siguen pasando como un nombre distinto (y entonces dan [CardCheck.New]); lo dice [SIMILAR_NAME_WARNING], en el aviso de las claves cambiadas
 * y en la ficha de cada contacto, y la defensa es la huella y la marca «sin verificar».
 * **Otro límite con nombre** (repaso de RZ2-1): si esa clave, en NFKC y en minúsculas, pasa de 64 bytes (por ejemplo, con U+FDFA),
 * el núcleo no la ordena. Un nombre así con marcas que el móvil tampoco ordena, escritas en otro orden, no coincide en los pasos 4
 * y 5, como en la 2.1.2; en el 6, sí, si el nombre sin cambiar cabe en 64 bytes.
 * En cada paso gana la primera entrada de la lista. Una identidad rota se salta. **Límite con
 * nombre:** de un contacto cuya tarjeta no se lee solo se compara el título, nunca las claves: los pasos 1 a 3 no lo ven.
 * Toda la comparación de claves es con `contentEquals`: son públicas. Sin memoria no hay veredicto: [CryptoFailure] con [PK_NOW_NOT].
 */
fun checkIncomingCard(card: Card, entries: List<VaultEntry>): CardCheck = sinMemoria(PK_NOW_NOT) { compara(card, entries) }

private fun compara(card: Card, entries: List<VaultEntry>): CardCheck {
    val ownEntry = entries.identity()
    val own = ownKeys(entries)?.let { (ed, kem) -> Known(ownEntry!!, ed, kem, null) }
    val known = entries.mapNotNull { e ->
        if (e === ownEntry) own else readableCard(e)?.let { Known(e, it.edPublic, it.kemPublic, it.name) }
    }
    val contacts = known.filter { it !== own }

    known.firstOrNull { it.ed.contentEquals(card.edPublic) && it.kem.contentEquals(card.kemPublic) }
        ?.let { return CardCheck.Same(it.entry) }
    known.firstOrNull { it.kem.contentEquals(card.kemPublic) }?.let { return CardCheck.SharedKem(it.entry, card) }
    contacts.firstOrNull { it.ed.contentEquals(card.edPublic) }?.let { return CardCheck.KeysChanged(it.entry, card) }
    val name = contactNameKey(card.name)
    if (name.isNotEmpty()) {
        // R-24: my own name with other keys is never a new card: it may be someone posing as me.
        val namesake = contacts.firstOrNull { contactNameKey(it.entry.title) == name || it.cardName?.let(::contactNameKey) == name }
        // B2-2: a contact with that name too (a namesake who changed phone) gives its saved fingerprint to compare.
        if (own != null && contactNameKey(own.entry.username) == name) return CardCheck.NameIsMine(own.entry, card, namesake?.entry)
        namesake?.let { return CardCheck.KeysChanged(it.entry, card) }
        entries.firstOrNull { e -> e.type == EntryType.CONTACT && known.none { it.entry === e } && titleIs(e.title, name) }
            ?.let { return CardCheck.UnreadableNamesake(it, card) }
    }
    return CardCheck.New(card)
}

/**
 * Si [title], el de un contacto que no se lee, se compara como [name] (ya en [contactNameKey]): tal cual, o puesto antes en el NFC del
 * núcleo (RZ2-1). Lo segundo solo hace falta si el nombre crece tanto en NFKC que el núcleo no admite su clave.
 */
private fun titleIs(title: String, name: String): Boolean =
    contactNameKey(title) == name || cardNameOrNull(title)?.let(::contactNameKey) == name

private class Known(val entry: VaultEntry, val ed: ByteArray, val kem: ByteArray, val cardName: String?)

/**
 * Un nombre de persona como se ve, para comparar (ronda de la tarea 11, I-1): [compareKey] (lo que enseña
 * `plainReportText`, en NFKC, sin invisibles y con los espacios seguidos como uno) en minúsculas. Sin quitar `www.` ni
 * el dominio, como hace `normalizeName` de «Salud» con los títulos (M-2). Solo compara: lo guardado no cambia.
 *
 * Repaso de RZ2-1: después de las minúsculas pasa por el NFC del núcleo, ya sin los invisibles, que podían separar dos marcas. En
 * ese orden (R40-2) la clave sale solo de la de la 2.1.2, y dos nombres que coincidían siguen coincidiendo. Si pasa de 64 bytes,
 * el núcleo no la admite y se queda como estaba. Llama al núcleo: fuera del hilo principal.
 */
internal fun contactNameKey(name: String): String =
    compareKey(name).lowercase(Locale.ROOT).let { cardNameOrNull(it) ?: it }

/** La Ed25519 y la X-Wing públicas de mi identidad, o `null` si no hay o no se lee. Cierra la [Identity] que abre. */
private fun ownKeys(entries: List<VaultEntry>): Pair<ByteArray, ByteArray>? {
    val entry = entries.identity() ?: return null
    return try {
        entry.openIdentity().use { it.edPublic to it.kemPublic }
    } catch (e: CryptoFailure) {
        if (e.message == PK_NOW_NOT) throw e // No es que no se lea: sin esto, lo mío saldría como de otra persona.
        null
    }
}

/** La tarjeta de [entry] si es un contacto y se lee; `null` en cualquier otro caso. */
private fun readableCard(entry: VaultEntry): Card? {
    if (entry.type != EntryType.CONTACT) return null
    return try {
        entry.contactCard()
    } catch (e: CryptoFailure) {
        null
    }
}
