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

    /**
     * `.sgenc` (task 2.5): a file to encrypt, after its header [cabecera] (35 bytes, already with its salt and its nonce prefix).
     * The secret, as in [textoCifrar]; a password derives here and nowhere else, so only this call holds `KdfLock`. The handle
     * keeps the expanded keys until [flujoSoltar]. It goes forward only: [flujoNombre], then each [flujoLote]; after its last
     * batch, or any failure, it does nothing more (ARGUMENTO_INVALIDO).
     */
    @JvmStatic external fun flujoNuevoCifrar(cabecera: ByteArray, tipo: Int, contrasena: CharArray?, clave: ByteArray?, montonKiB: Long): Long

    /** The same to decrypt the file that starts with [cabecera], whose cost is checked against [montonKiB]. */
    @JvmStatic external fun flujoNuevoAbrir(cabecera: ByteArray, tipo: Int, contrasena: CharArray?, clave: ByteArray?, montonKiB: Long): Long

    /** Record 0, the name of the file: seals or opens [nombre], as the handle goes. The bytes that come out need not be UTF-8. */
    @JvmStatic external fun flujoNombre(id: Long, nombre: ByteArray): ByteArray

    /**
     * Seals or opens the first [largo] bytes of [entrada] as the next records, leaves what comes out at the start of [salida]
     * (which may be [entrada] itself) and gives how many bytes. Whole records, 16 at most; only with [ultimo], which flags the
     * last record of the file, may the last one be short. If any record fails, [salida] is not touched.
     *
     * A file for a contact (`NucleoPk.contactoNuevoCifrar`) goes the same, but none of its data records is flagged: there [ultimo] is
     * needed only for a short one, which cannot be empty, and `NucleoPk.contactoCerrar` ends the file.
     */
    @JvmStatic external fun flujoLote(id: Long, entrada: ByteArray, largo: Int, ultimo: Boolean, salida: ByteArray): Int

    /** Releases a handle and wipes its keys; one that does not exist does nothing. */
    @JvmStatic external fun flujoSoltar(id: Long)
}
