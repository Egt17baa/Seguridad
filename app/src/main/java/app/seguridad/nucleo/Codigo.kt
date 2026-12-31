// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

/**
 * The error codes of the Rust core (`nucleo/src/error.rs`). Their values never change: 0 is «fine» and is not a
 * code; an unknown value is [INTERNO]. From 9 on they are those of the formats (part 2), and each caller gives them their text with
 * [Nucleo.Contexto.Formato]; from 28 on, those of the vault (part 3).
 */
enum class Codigo(val valor: Int) {
    INTERNO(1),
    SIN_MEMORIA(2),
    BLOQUEADA(3),
    ARGUMENTO_INVALIDO(4),

    /** An AEAD tag that does not authenticate (what the Kotlin of v2.1.2 says with `CryptoFailure()`). */
    AUTENTICACION(5),

    /** A password that is not valid text for its use (`CryptoFailure(PASSWORD_NOT_TEXT)`). */
    CONTRASENA_NO_ES_TEXTO(6),

    /** Derivation parameters that `checkSane` refuses (`CryptoFailure(KDF_PARAMS_INVALID)`). */
    KDF_PARAMETROS_INVALIDOS(7),

    /** The derivation's memory does not fit in the app's (`CryptoFailure(KDF_OUT_OF_MEMORY)`). */
    KDF_NO_CABE(8),

    /** A header that is too short or does not start with «SG». */
    FORMATO_NO_COMPATIBLE(9),

    /** A format version other than 1. */
    FORMATO_VERSION(10),

    /**
     * A header of another kind (a file where a text goes, a text where a file goes, or a kind that does not exist). The code does
     * not say which: that is byte 3 of the header.
     */
    FORMATO_OTRO_TIPO(11),

    /** A cipher that is none of the six of `Aead`. */
    ALGORITMO_DESCONOCIDO(12),

    /** A key derivation other than 1 and 3 (the old 2 is refused too). */
    DERIVACION_DESCONOCIDA(13),

    /** A text without its format's prefix. */
    SIN_PREFIJO(14),

    /** A text whose Base64url is incomplete or damaged. */
    DANADO(15),

    /** It was encrypted with a password and a key was given. */
    PIDE_CONTRASENA(16),

    /** It was encrypted with a key and a password was given. */
    PIDE_CLAVE(17),

    /** The data passes its format's limit (a file with too many records, or a signed text that is too long). */
    DEMASIADO_GRANDE(18),

    /** The message or the file is for another identity. */
    NO_ES_PARA_TI(19),

    /** A message with flags this version does not know, or Base64url whose spare bits are not zero. */
    MARCAS_DESCONOCIDAS(20),

    /** A text that passes its format's limit. */
    DEMASIADO_LARGO(21),

    /** What was decrypted is not valid text. */
    TEXTO_NO_VALIDO(22),

    /** A signature that does not match that key and that content. */
    FIRMA_NO_VALIDA(23),

    /** A name that is not UTF-8 or not in NFC (a long one is [DEMASIADO_LARGO]; an empty one is accepted). */
    NOMBRE_NO_VALIDO(24),

    /** A name with characters that are not accepted. */
    NOMBRE_CARACTERES(25),

    /** A public key that is not valid. */
    CLAVE_PUBLICA_NO_VALIDA(26),

    /** There is text after the signature. */
    TEXTO_TRAS_LA_FIRMA(27),

    /** The data of a copy that pass its limits, or with a shape no version writes. */
    COPIA_CON_MALA_FORMA(28),

    /** What was going to be saved passes a limit of the vault; which one is in the detail (`VaultLimits`). */
    NO_CABE(29),

    /** The entry, the attachment or the folder is no longer in the vault. */
    YA_NO_ESTA(30),

    /** There is another draft, the draft is not the one named, or the revision is not the expected one. */
    CAMBIO_MIENTRAS(31);

    companion object {
        fun de(valor: Int): Codigo = entries.firstOrNull { it.valor == valor } ?: INTERNO
    }
}

/**
 * Thrown by the bridge when the core fails. The message is only the code's name: Rust never sends text, so no
 * secret and no panic message can reach a log through it. The `(int)` constructor is the one JNI calls.
 */
class NucleoException(val codigo: Codigo) : RuntimeException(codigo.name) {
    constructor(valor: Int) : this(Codigo.de(valor))
}
