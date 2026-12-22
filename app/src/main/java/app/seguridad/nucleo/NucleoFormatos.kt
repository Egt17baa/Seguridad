// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

/**
 * The native methods of the texts `SG1:` and the files `.sgenc` (tasks 2.4 and 2.5 of part 2). The core registers them
 * in `JNI_OnLoad` (`nucleo/src/jni/formatos.rs`), like those of [NucleoNativo]: a declaration here and its line there
 * go together, with the same signature. Call them inside [Nucleo.llamar], which loads the core and translates its
 * codes; a handle is used only through [Nucleo.conManejador] (R16-8).
 */
internal object NucleoFormatos {
    /**
     * `SG1:` (task 2.4): encrypts [claro] and gives the token in ASCII. [tipo] says which secret comes: 0, [contrasena]; 1, [clave]
     * (32 bytes, and the cost is not used). [alg] is the `id` of `Aead`; [sal] is 16 bytes and [nonce] 12, from `SecureRandom`.
     * A password derives: the caller holds `KdfLock` (AD-07). The arrays are the caller's, never changed, and it wipes them.
     */
    @JvmStatic external fun textoCifrar(
        claro: ByteArray, tipo: Int, contrasena: CharArray?, clave: ByteArray?, alg: Int,
        memoriaKiB: Int, iteraciones: Int, paralelismo: Int, montonKiB: Long, sal: ByteArray, nonce: ByteArray,
    ): ByteArray

    /**
     * Opens an `SG1:` [token], with the white space a chat may have put in it: its bytes, which need not be UTF-8 and which the
     * caller wipes. The secret, as in [textoCifrar]; [montonKiB] bounds the cost the token asks for.
     */
    @JvmStatic external fun textoAbrir(token: CharArray, tipo: Int, contrasena: CharArray?, clave: ByteArray?, montonKiB: Long): ByteArray
}
