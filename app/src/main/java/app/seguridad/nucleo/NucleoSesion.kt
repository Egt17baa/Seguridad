// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

/**
 * The native methods of the open vault (3.0, part 3, task 3.12). The core registers them in `JNI_OnLoad` (`nucleo/src/jni/sesion.rs`),
 * like those of [NucleoNativo]: a declaration here and its line there go together, with the same signature. Call them inside
 * [Nucleo.llamar], which loads the core and translates its codes, and off the main thread; those with an `id`, only through
 * `SesionBoveda`, which owns the number. [sesionBloquear] is the only one the main thread may call (D3-1).
 *
 * The vault itself stays in the core. Once it is locked, or its number is an old one, every method is BLOQUEADA, but for
 * [sesionDescartar], [sesionSoltar] and [sesionBloquear], which never throw, [sesionConfirmar] of what was already given to be written,
 * and, while the save under way ends, what that save needs.
 */
internal object NucleoSesion {
    // The arrays are the caller's, never changed but for `sucesos`, `resultado` and `revision`, where the core writes, and it wipes them,
    // the returned ones too. `archivo` is a whole file, of 40 MiB at most (DEMASIADO_GRANDE); `coste`, memory (KiB), passes and lanes;
    // [Bloque] reads and writes the blocks. Those that derive run under `KdfLock` (AD-07).
    //
    // `sucesos`, `resultado` and `revision` are set to zero first, so what is there after an error is of that call. `sucesos` (6 places)
    // gets, also when it throws: 1 if the file's cost was kept for lack of memory, how many entries left the trash
    // for good, 1 if the trash was not emptied because the clock looks ahead, 1 if the key was wrapped again at a higher cost, 1 if the master
    // was right, and the detail of the error: the limit of NO_CABE, or what is wrong in a copy, COPIA_CON_MALA_FORMA (`MalaCopia` in
    // `nucleo/src/boveda/limites.rs`). `resultado` (2 places) gets the number of the draft and the limit of NO_CABE, for [Nucleo.conSuLimite].
    //
    // The four `sesionNueva*` give the number of the draft to write, or 0 if there is none: it is not a handle.

    /**
     * What a file says in the open: a block with its numbers (version, memory, passes, lanes, revision and the time of the master), its format
     * and its salt, empty if it is not Base64. FORMATO_NO_COMPATIBLE if it is not a vault or a copy this version reads.
     */
    @JvmStatic external fun archivoCabecera(archivo: ByteArray): ByteArray

    /** A number for the vault about to be opened, created or imported. Only `SesionBoveda` asks for it. ARGUMENTO_INVALIDO with two open. */
    @JvmStatic external fun sesionReservar(): Long

    /**
     * A new and empty vault. [datos] is a block with its name, which may be empty. It derives. NO_CABE can only be the limit of the name (13),
     * so there is nowhere to say which.
     */
    @JvmStatic external fun sesionNuevaCreada(
        id: Long, maestra: CharArray, montonKiB: Long, coste: IntArray, ahora: Long, datos: ByteArray,
    ): Long

    /** Opens the vault of [archivo] with the master. [marcaPapelera] is `trashClockMark()`. It derives. */
    @JvmStatic external fun sesionNuevaMaestra(
        id: Long, archivo: ByteArray, maestra: CharArray, montonKiB: Long, coste: IntArray, ahora: Long, marcaPapelera: Long, sucesos: LongArray,
    ): Long

    /**
     * Opens it with the data key the fingerprint keeps. AUTENTICACION if it is not its key, whatever its length; DANADO if it is but what it
     * opens cannot be read.
     */
    @JvmStatic external fun sesionNuevaClave(
        id: Long, archivo: ByteArray, clave: ByteArray, ahora: Long, marcaPapelera: Long, sucesos: LongArray,
    ): Long

    /** The vault of the copy [archivo], with a new key. Nothing of it can be read until it is confirmed, but for [sesionAdjuntos]. It derives. */
    @JvmStatic external fun sesionNuevaImportada(
        id: Long, archivo: ByteArray, maestra: CharArray, montonKiB: Long, coste: IntArray, ahora: Long, etiquetaNueva: Boolean,
        conAdjuntos: Boolean, sucesos: LongArray,
    ): Long

    /** The sealed bytes of the draft [borrador], to be written. Only once: CAMBIO_MIENTRAS after that, or with another number. */
    @JvmStatic external fun sesionBorrador(id: Long, borrador: Long): ByteArray

    /** The draft [borrador] is on the disk. */
    @JvmStatic external fun sesionConfirmar(id: Long, borrador: Long)

    /** The draft [borrador] was not written. Nothing with another number. Never throws. */
    @JvmStatic external fun sesionDescartar(id: Long, borrador: Long)

    /**
     * Nobody else reads the vault. If a save is under way ([guardando]) it ends; if not, its key is wiped here or, if someone is using it, as
     * they end. It waits for nobody and never throws.
     */
    @JvmStatic external fun sesionBloquear(id: Long, guardando: Boolean)

    /** Wipes the whole vault and frees its number, once nobody is using it. Never throws. */
    @JvmStatic external fun sesionSoltar(id: Long)

    /**
     * Version, revision, time of the master, memory, passes, lanes, entries in use, entries in the trash, when a copy was last checked, and 1 if
     * it has an identity.
     */
    @JvmStatic external fun sesionEstado(id: Long): LongArray

    /** A block with the name of the vault and its tag. */
    @JvmStatic external fun sesionTextos(id: Long): ByteArray

    /** The data key, only to turn the fingerprint on. */
    @JvmStatic external fun sesionCopiaClave(id: Long): ByteArray

    /** Whether [maestra] is the master of the open vault. It derives. */
    @JvmStatic external fun sesionComprobarMaestra(id: Long, maestra: CharArray, montonKiB: Long): Boolean

    /** A block with the name inside [archivo], opened with its master: no vault is left open (CR-7). AUTENTICACION if it is not. It derives. */
    @JvmStatic external fun sesionNombreConMaestra(archivo: ByteArray, maestra: CharArray, montonKiB: Long): ByteArray

    /** Another master, and another data key: the bytes to write. Once confirmed, the vault is locked. It derives. */
    @JvmStatic external fun sesionCambiarMaestra(
        id: Long, maestra: CharArray, montonKiB: Long, coste: IntArray, ahora: Long, resultado: LongArray,
    ): ByteArray

    /** Whether [archivo] is the one that was last opened or confirmed. */
    @JvmStatic external fun sesionEsLoGuardado(id: Long, archivo: ByteArray): Boolean

    /** What is confirmed, sealed again: for a copy when the disk is damaged (R4). */
    @JvmStatic external fun sesionSellar(id: Long): ByteArray

    /** A block with four parts for each attachment, of what is confirmed and of the draft: id, SHA-256, size and name. */
    @JvmStatic external fun sesionAdjuntos(id: Long): ByteArray

    /**
     * Makes the change [que] and gives the bytes to write, or null if there is nothing to change. [datos] (512 KiB at most) is a block: with
     * 4 (to the trash), an id in each part; with 11 (used), one id. The other changes come in task 3.17: ARGUMENTO_INVALIDO until then.
     */
    @JvmStatic external fun sesionCambiar(id: Long, que: Int, datos: ByteArray, ahora: Long, resultado: LongArray): ByteArray?

    /**
     * The whole vault in JSON, with its lone surrogates escaped, and in [revision] (one place) the revision of its file. In chars, because
     * decoding bytes would leave the text in Android's native memory (R68-1). Only until task 3.20.
     */
    @JvmStatic external fun entradasParaKotlinTemporal(id: Long, revision: LongArray): CharArray

    /**
     * Puts [json] (24 MiB and 4 KiB at most) in place of the whole vault, if what is confirmed is still [revision]; if not, CAMBIO_MIENTRAS.
     * As [sesionCambiar]. Only until part 5.
     */
    @JvmStatic external fun reemplazarDatosTemporal(
        id: Long, revision: Long, json: ByteArray, ahora: Long, resultado: LongArray,
    ): ByteArray?
}
