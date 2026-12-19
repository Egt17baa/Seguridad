// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

/**
 * The error codes of the Rust core (`nucleo/src/error.rs`). Their values never change: 0 is «fine» and is not a
 * code; an unknown value is [INTERNO].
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
    KDF_NO_CABE(8);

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
