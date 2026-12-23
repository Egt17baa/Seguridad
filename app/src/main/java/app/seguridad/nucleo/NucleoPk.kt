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
    // The arrays are the caller's: never changed (but `ed` and `kem` of [identidadNueva]), and it wipes its own.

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

    /** The fingerprint of two public keys (32 and 1216 bytes): 6 groups of 5 digits with a space between them, in ASCII. */
    @JvmStatic external fun huella(ed: ByteArray, kem: ByteArray): ByteArray
}
