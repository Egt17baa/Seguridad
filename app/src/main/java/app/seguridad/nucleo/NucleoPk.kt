// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

/**
 * The native methods of the identities, the messages, the signatures and the cards (from task 2.8 of part 2). The core
 * registers them in `JNI_OnLoad` (`nucleo/src/jni/pk.rs`), like those of [NucleoNativo]: a declaration here and its
 * line there go together, with the same signature. Call them inside [Nucleo.llamar], which loads the core and
 * translates its codes; a handle is used only through [Nucleo.conManejador] (R16-8), except the identity, which its
 * `Identity` closes.
 */
internal object NucleoPk {
    // The arrays are the caller's: never changed, but those where the core writes a result: `ed` and `kem` of
    // [identidadNueva] and [tarjetaLeer], `ed` of [textoVerificar], `firmante` of [mensajeAbrir] and `cabeza` of
    // [contactoNuevoCifrar]. The caller wipes its own.

    /**
     * Opens the identity of [semilla] (32 bytes) and gives its number, for [identidadFirmar] and [identidadSoltar]. Its public
     * keys are written in [ed] (32 bytes, Ed25519) and [kem] (1216, X-Wing); the private ones stay in the core. With 64 open,
     * SIN_MEMORIA.
     */
    @JvmStatic external fun identidadNueva(semilla: ByteArray, ed: ByteArray, kem: ByteArray): Long

    /** The Ed25519 signature (64 bytes) of [etiqueta] ‖ [datos]; [etiqueta] is `labeled(…)`. ARGUMENTO_INVALIDO if [id] is closed. */
    @JvmStatic external fun identidadFirmar(id: Long, etiqueta: ByteArray, datos: ByteArray): ByteArray

    /** Wipes the identity [id], after the signature being made with it, if there is one. Nothing if it is already closed. */
    @JvmStatic external fun identidadSoltar(id: Long)

    /** Whether [firma] is the signature of [etiqueta] ‖ [datos] by the key [ed]. False with a key or a signature that is not one. */
    @JvmStatic external fun firmaVerificar(ed: ByteArray, etiqueta: ByteArray, datos: ByteArray, firma: ByteArray): Boolean

    /**
     * Normalizes and signs [texto] with the identity [id], and gives the whole block in UTF-8: the text, a line break and
     * `SGS1:` with its signature. The caller wipes it. TEXTO_NO_VALIDO with a lone surrogate, then DEMASIADO_LARGO, and
     * ARGUMENTO_INVALIDO if [id] is closed.
     */
    @JvmStatic external fun textoFirmar(id: Long, texto: CharArray): ByteArray

    /**
     * Checks the signed text [texto] and gives, in UTF-8, the text that was signed, normalized; the caller wipes it. The key of
     * the one who signed is written in [ed] (32 bytes). In order: DEMASIADO_GRANDE, SIN_PREFIJO, DANADO (the signature is
     * incomplete or has a character that is not of Base64url), TEXTO_TRAS_LA_FIRMA, MARCAS_DESCONOCIDAS (its last character has
     * bits that must be zero), FORMATO_NO_COMPATIBLE or FORMATO_OTRO_TIPO, TEXTO_NO_VALIDO and FIRMA_NO_VALIDA.
     */
    @JvmStatic external fun textoVerificar(texto: CharArray, ed: ByteArray): ByteArray

    // A file is signed, or its signature checked, with a handle: made, fed with the whole file and ended once.

    /** Opens a file to sign it. With 64 open, SIN_MEMORIA. */
    @JvmStatic external fun firmaArchivoNueva(): Long

    /**
     * Opens a file to check that [sgsig] is its signature. What is wrong in [sgsig] itself is known here, before the file is read:
     * FORMATO_NO_COMPATIBLE or FORMATO_OTRO_TIPO, DANADO (it is not 101 bytes) and CLAVE_PUBLICA_NO_VALIDA.
     */
    @JvmStatic external fun firmaArchivoNuevaVerificar(sgsig: ByteArray): Long

    /** The next [largo] bytes of the file, the first ones of [bytes]. ARGUMENTO_INVALIDO if [id] has ended or is closed. */
    @JvmStatic external fun firmaArchivoDatos(id: Long, bytes: ByteArray, largo: Int)

    /** Ends the file and signs it with [identidad]: the `.sgsig` (101 bytes). ARGUMENTO_INVALIDO as above, or if it was opened to check. */
    @JvmStatic external fun firmaArchivoFirmar(id: Long, identidad: Long): ByteArray

    /** Ends the file and gives the key (32 bytes) of the one who signed it, or FIRMA_NO_VALIDA. ARGUMENTO_INVALIDO if it was opened to sign. */
    @JvmStatic external fun firmaArchivoVerificar(id: Long): ByteArray

    /** Wipes what was kept of the file. Nothing if it is already closed. */
    @JvmStatic external fun firmaArchivoSoltar(id: Long)

    /**
     * The card of the identity [id] with the name [nombre] (in UTF-8), which goes in NFC. NOMBRE_NO_VALIDO if it is not UTF-8,
     * then DEMASIADO_LARGO (over 64 bytes), NOMBRE_CARACTERES, and ARGUMENTO_INVALIDO if [id] is closed.
     */
    @JvmStatic external fun tarjetaEscribir(id: Long, nombre: ByteArray): ByteArray

    /**
     * The name [nombre] (in UTF-8) as it would go in a card, in the core's NFC, without writing one. DEMASIADO_LARGO if it is over
     * 4096 bytes, and then as [tarjetaEscribir].
     */
    @JvmStatic external fun tarjetaNombre(nombre: ByteArray): ByteArray

    /**
     * Reads and checks a card: gives its name in UTF-8 and writes its keys in [ed] (32 bytes) and [kem] (1216), only if it is
     * good. In order: DEMASIADO_GRANDE, FORMATO_NO_COMPATIBLE or FORMATO_OTRO_TIPO, DANADO (too short), DEMASIADO_LARGO (its name),
     * DANADO (another length), FIRMA_NO_VALIDA, NOMBRE_NO_VALIDO (not UTF-8, or not NFC), NOMBRE_CARACTERES and
     * CLAVE_PUBLICA_NO_VALIDA (the X-Wing one).
     */
    @JvmStatic external fun tarjetaLeer(tarjeta: ByteArray, ed: ByteArray, kem: ByteArray): ByteArray

    /**
     * Encrypts [texto] for whoever has the keys [ed] and [kem], and gives the whole message in ASCII, `SGM1:` included. If [firmado],
     * it is signed by the identity [id]; if not, [id] is not looked at. [ikmE] (64 bytes) is all its randomness: new ones for each
     * message, and the caller wipes them. In order: TEXTO_NO_VALIDO with a lone surrogate, DEMASIADO_LARGO,
     * CLAVE_PUBLICA_NO_VALIDA (of [kem], or a wrong size of either) and ARGUMENTO_INVALIDO if [id] is closed.
     */
    @JvmStatic external fun mensajeCifrar(firmado: Boolean, id: Long, texto: CharArray, ed: ByteArray, kem: ByteArray, ikmE: ByteArray): ByteArray

    /**
     * Opens for the identity [id] the message [datos], already decoded from Base64url, and gives its text in UTF-8; the caller
     * wipes it. If it is signed, and the signature is good, [firmante] (33 bytes, zeros) gets a 1 and the key of who signed it; if
     * not, it is not touched. In order: FORMATO_NO_COMPATIBLE or FORMATO_OTRO_TIPO, NO_ES_PARA_TI, MARCAS_DESCONOCIDAS, DANADO,
     * DEMASIADO_LARGO, FIRMA_NO_VALIDA and TEXTO_NO_VALIDO. ARGUMENTO_INVALIDO if [id] is closed.
     */
    @JvmStatic external fun mensajeAbrir(id: Long, datos: ByteArray, firmante: ByteArray): ByteArray

    /**
     * A new file for whoever has the keys [ed] and [kem]; if [firmante] (32 bytes) is not null, whoever has that key will sign it in
     * [contactoCerrar]. It leaves in [cabeza] (1132 bytes) the start of the file, as it goes in it. [ikmE] (64 bytes) and [prefijo] (7)
     * are all its randomness: new ones for each file. CLAVE_PUBLICA_NO_VALIDA of [kem], or a wrong size of either.
     *
     * The handle goes forward only: [contactoNombre], each `NucleoFormatos.flujoLote`, and [contactoCerrar]; after that, or any failure,
     * it does nothing more (ARGUMENTO_INVALIDO). Without [contactoCerrar] the file is not whole, and nothing of it is good.
     */
    @JvmStatic external fun contactoNuevoCifrar(ed: ByteArray, kem: ByteArray, firmante: ByteArray?, ikmE: ByteArray, prefijo: ByteArray, cabeza: ByteArray): Long

    /**
     * The same to open, for the identity [id], the file that starts with [cabeza]. In order: FORMATO_NO_COMPATIBLE or FORMATO_OTRO_TIPO;
     * DANADO if it has fewer than 1132 bytes; ARGUMENTO_INVALIDO if it has more or [id] is closed; and NO_ES_PARA_TI, which
     * [contactoNombre] also gives.
     */
    @JvmStatic external fun contactoNuevoAbrir(id: Long, cabeza: ByteArray): Long

    /**
     * Record 0, as the handle goes: seals the name [registro] (UTF-8), or opens the sealed record and gives what it has inside, which the
     * caller wipes: 1 and the key of who signs, or 0; and the name, in UTF-8. When it opens, in order: NO_ES_PARA_TI,
     * MARCAS_DESCONOCIDAS, DANADO and CLAVE_PUBLICA_NO_VALIDA (of who signs).
     */
    @JvmStatic external fun contactoNombre(id: Long, registro: ByteArray): ByteArray

    /**
     * The final record. To encrypt, [sellado] is empty, the identity [identidad] signs if there is who signs (if not, it is not looked at),
     * and the record comes out. To open, it checks the [sellado] of the file and its signature, and nothing comes out: AUTENTICACION,
     * DANADO or FIRMA_NO_VALIDA. ARGUMENTO_INVALIDO if [identidad] is closed or is not the one of [contactoNuevoCifrar].
     */
    @JvmStatic external fun contactoCerrar(id: Long, identidad: Long, sellado: ByteArray): ByteArray

    /** Releases a file and wipes its keys, and checks nothing; one that does not exist does nothing. */
    @JvmStatic external fun contactoSoltar(id: Long)

    /** The fingerprint of two public keys (32 and 1216 bytes): 6 groups of 5 digits with a space between them, in ASCII. */
    @JvmStatic external fun huella(ed: ByteArray, kem: ByteArray): ByteArray
}
