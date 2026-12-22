// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

/**
 * The native methods of the vault and its copies (task 2.6 of part 2). The core registers them in `JNI_OnLoad`
 * (`nucleo/src/jni/boveda.rs`), like those of [NucleoNativo]: a declaration here and its line there go together, with
 * the same signature. Call them inside [Nucleo.llamar], which loads the core and translates its codes; a handle is used
 * only through [Nucleo.conManejador] (R16-8).
 */
internal object NucleoBoveda {
    // Every method takes the fields in the open of the vault's file, which the core binds as associated data (task 2.6):
    // `campos` is version, memory (KiB), passes, lanes, revision and masterCheckedAt; `formato` and `salTexto` are the file's
    // own texts in UTF-8, as they are written. What is sealed is nonce ‖ ciphertext ‖ tag. The arrays are the caller's, never
    // changed (but [bovedaAbrirDatos]' `version`), and it wipes them.

    /**
     * Opens the data key [envuelta] with [maestra]: 32 bytes, which the caller wipes. [sal] is what [salTexto] says, 16 bytes;
     * [montonKiB] bounds the cost the file asks for. It derives: the caller holds `KdfLock` (AD-07).
     */
    @JvmStatic external fun bovedaAbrirClave(
        maestra: CharArray, sal: ByteArray, montonKiB: Long, campos: LongArray, formato: ByteArray, salTexto: ByteArray, envuelta: ByteArray,
    ): ByteArray

    /**
     * Wraps the data key [dek] with [maestra], for a file with these fields. [uso] is `Nucleo.usoDelPuente`; [sal] (16 bytes)
     * and [nonce] (12) come from `SecureRandom`. It derives too.
     */
    @JvmStatic external fun bovedaEnvolverClave(
        maestra: CharArray, uso: Int, sal: ByteArray, montonKiB: Long, campos: LongArray, formato: ByteArray, salTexto: ByteArray,
        dek: ByteArray, nonce: ByteArray,
    ): ByteArray

    /**
     * Opens the vault's data. [version] (one place) gets the version they open with: the file's or, if it says none (0), 3 or
     * 2. A [dek] of another length does not open them, like any other key.
     */
    @JvmStatic external fun bovedaAbrirDatos(
        dek: ByteArray, campos: LongArray, formato: ByteArray, salTexto: ByteArray, sellado: ByteArray, version: IntArray,
    ): ByteArray

    /** Seals the vault's data [claro] with [nonce] (12 bytes, from `SecureRandom`). */
    @JvmStatic external fun bovedaSellarDatos(
        dek: ByteArray, campos: LongArray, formato: ByteArray, salTexto: ByteArray, claro: ByteArray, nonce: ByteArray,
    ): ByteArray
}
