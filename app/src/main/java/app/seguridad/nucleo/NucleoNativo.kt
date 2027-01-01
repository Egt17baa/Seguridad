// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

/**
 * The native methods of the primitives; those of the formats are in [NucleoFormatos], [NucleoBoveda] and [NucleoPk], and no
 * other class has any. The core registers them in `JNI_OnLoad` (`nucleo/src/jni/mod.rs`), so their
 * names are not exported from the .so. The `probar*` methods exist here but are only registered in the .so built
 * for the JVM tests (feature `test-rng`); in the APK, calling them throws `UnsatisfiedLinkError`, and only the
 * tests call them. [probarAbort] is registered only in the .so of the test variant pruebaAbort (feature `prueba-abort`,
 * task 1.6 of part 1), which is never published; only that variant's screen calls it. The `probarCampo*` methods, only in the
 * .so of the test variant pruebaCampo (feature `prueba-campo`, part 0 bis), never published either, and of the JVM tests.
 */
internal object NucleoNativo {
    @JvmStatic external fun version(): String

    /**
     * The digest [alg] of [datos] (task 1.3 of part 1): 1 SHA-1, 2 SHA-256, 3 SHA-512, 4 SHA3-256, 5 BLAKE2b-512 and
     * 6 BLAKE3-256 (`Resumen` in `nucleo/src/prim/resumen.rs`); another value is `ARGUMENTO_INVALIDO`.
     */
    @JvmStatic external fun resumen(alg: Int, datos: ByteArray): ByteArray

    /**
     * The SHA-1 of the password [chars] in UTF-8 (a lone surrogate is «?»), as uppercase hex in ASCII (what Have I Been
     * Pwned expects). The UTF-8 of the password never leaves Rust; the caller wipes the result.
     */
    @JvmStatic external fun sha1HexContrasena(chars: CharArray): ByteArray

    /**
     * The AEAD [alg] (task 1.4 of part 1; the `id` of `Aead` in `crypto/Crypto.kt`: 1 AES-256-GCM, 2 ChaCha20-Poly1305,
     * 3 Twofish-256-GCM, 4 Serpent-256-GCM, 5 Camellia-256-GCM, 6 the cascade) over [datos]: ciphertext ‖ tag when
     * [cifrar], the plaintext otherwise. [clave] is 32 bytes and [nonce] 12; another length, or another [alg], is
     * `ARGUMENTO_INVALIDO`. A tag that does not authenticate (or a ciphertext shorter than its tags) is `AUTENTICACION`,
     * and no plaintext leaves Rust, not even part of it. The cascade is this one call, with its three layers inside Rust.
     */
    @JvmStatic external fun aead(alg: Int, cifrar: Boolean, clave: ByteArray, nonce: ByteArray, aad: ByteArray, datos: ByteArray): ByteArray

    /**
     * Argon2id (RFC 9106, version 0x13; task 1.5 of part 1) of the password [contrasena], encoded in UTF-8 for [uso] (0
     * for `PasswordUse.NEW`, 1 for `PasswordUse.EXISTING`; another value is `ARGUMENTO_INVALIDO`), in this one call: its
     * UTF-8 never leaves Rust. [sal] is 16 bytes and [largo] 4 to 1024, or `ARGUMENTO_INVALIDO`; then the cost is checked
     * as `KdfParams.checkSane(montonKiB)` does (`KDF_PARAMETROS_INVALIDOS`, then `KDF_NO_CABE`), then the password
     * (`CONTRASENA_NO_ES_TEXTO`). Argon2's memory that does not fit is `SIN_MEMORIA`, never an abort. The caller wipes the
     * result, which is a key.
     */
    @JvmStatic external fun argon2id(
        contrasena: CharArray,
        uso: Int,
        sal: ByteArray,
        memoriaKiB: Int,
        iteraciones: Int,
        paralelismo: Int,
        montonKiB: Long,
        largo: Int,
    ): ByteArray

    /** Raw Argon2id with a secret and associated data (the RFC 9106 vector; `argon2idRaw`), within `checkSane`'s hard bounds. */
    @JvmStatic external fun argon2idCrudo(
        contrasena: ByteArray,
        sal: ByteArray,
        secreto: ByteArray,
        ad: ByteArray,
        memoriaKiB: Int,
        iteraciones: Int,
        paralelismo: Int,
        largo: Int,
    ): ByteArray

    /**
     * scrypt (RFC 7914) of [largo] bytes, 1 to 1024. [n] a power of 2 above 1 and under 2^(16·[r]), [r] and [p] from 1, or
     * `ARGUMENTO_INVALIDO`; 128·N·r or 128·r·p above 128 MiB is `KDF_PARAMETROS_INVALIDOS`. No caller in the app yet
     * (parts 5 and 6).
     */
    @JvmStatic external fun scrypt(contrasena: ByteArray, sal: ByteArray, n: Long, r: Int, p: Int, largo: Int): ByteArray

    /**
     * PBKDF2 (RFC 8018) with HMAC-SHA256 ([alg] 2) or HMAC-SHA512 (3), of [largo] bytes, 1 to 1024, with at least one
     * iteration; anything else is `ARGUMENTO_INVALIDO`. No caller in the app yet (parts 5 and 6).
     */
    @JvmStatic external fun pbkdf2(alg: Int, contrasena: ByteArray, sal: ByteArray, iteraciones: Int, largo: Int): ByteArray

    @JvmStatic external fun probarPanico()

    @JvmStatic external fun probarSecreto(bytes: ByteArray): Int

    @JvmStatic external fun probarError(codigo: Int)

    @JvmStatic external fun probarCopiaUtf16(chars: CharArray): Int

    /**
     * [chars] in UTF-8 as the core encodes a password for [uso] (0 new, 1 existing, 2 replacing; task 1.2 of part 1),
     * only for the differential test with the oracle. In the APK the encoding never leaves Rust.
     */
    @JvmStatic external fun probarCodificarContrasena(chars: CharArray, uso: Int): ByteArray

    /**
     * Allocation number [n] of a primitive on this thread, counting from the next one, fails with `SIN_MEMORIA`; the
     * earlier ones succeed, and 0 turns it off (task 1.3, the controller's ruling in its round of minors), so the tests
     * reach each out-of-memory path. If that allocation never happens, the count stays for the thread's next calls: the
     * test turns it off with 0 afterwards. Per thread, as a JNI call runs on the Java thread that makes it.
     */
    @JvmStatic external fun probarReservaFalla(n: Int)

    /**
     * Locks the vault [id] (`sesionBloquear` with [guardando]) just before allocation number [n] of this thread, an array for Kotlin
     * included; 0 turns it off. Gives how many were left of the one before: 0 if it did happen (task 3.12).
     */
    @JvmStatic external fun probarBloquearEnReserva(id: Long, guardando: Boolean, n: Int): Int

    /** What was not wiped in the last array the core withdrew on this thread since [probarBloquearEnReserva]; -1 if it withdrew none. */
    @JvmStatic external fun probarSinBorrar(): Long

    /**
     * The bytes the core's allocator has wiped on this thread so far. The difference between two calls is what was allocated
     * and freed in between: a test sees with it a copy too many of a big buffer (task 2.6, B-3), with no measure of the
     * process.
     */
    @JvmStatic external fun probarBorrados(): Long

    /**
     * What the core's `checkSane` (`comprobar` in `nucleo/src/prim/kdf.rs`) says of a cost with the heap [montonKiB]: 0
     * when it accepts it, otherwise the value of its code, with no exception (task 1.5, only for `KdfRustTest`).
     */
    @JvmStatic external fun probarComprobarKdf(memoriaKiB: Int, iteraciones: Int, paralelismo: Int, montonKiB: Long): Int

    /**
     * Writes invented patterns in the core's memory and closes the process in the way of [modo] (`nucleo/src/prueba_abort.rs`):
     * 0 aborts without the guard of `nucleo/src/cierre.rs` (the control); with it, 1 aborts, 2 writes to null and 3 runs the
     * compiler's trap. It returns only with another [modo], or if the control cannot take the guard away.
     */
    @JvmStatic external fun probarAbort(modo: Int)

    /**
     * The password field of the test variant pruebaCampo (`nucleo/src/prueba_campo.rs`): opens an empty one and returns its
     * number, which is never used twice. With 32 open it is `ARGUMENTO_INVALIDO`, like any call below with the number of a
     * closed field. Only `BuferNativo` of that variant calls these ten.
     */
    @JvmStatic external fun probarCampoCrear(): Long

    /** Closes the field and wipes its text. */
    @JvmStatic external fun probarCampoSoltar(id: Long)

    /** Writes [unidades] in place of the composition and ends it. Over 4096 units in all, `ARGUMENTO_INVALIDO` and no change. */
    @JvmStatic external fun probarCampoConfirmar(id: Long, unidades: CharArray)

    /** Writes [unidades] in place of the composition; they are the composition now. The same limit. */
    @JvmStatic external fun probarCampoComponer(id: Long, unidades: CharArray)

    @JvmStatic external fun probarCampoTerminar(id: Long)

    /** Deletes [antes] units, or code points when [enPuntos], before the composition; a negative one is `ARGUMENTO_INVALIDO`. */
    @JvmStatic external fun probarCampoBorrar(id: Long, antes: Int, enPuntos: Boolean)

    @JvmStatic external fun probarCampoVaciar(id: Long)

    @JvmStatic external fun probarCampoLargo(id: Long, enPuntos: Boolean): Int

    /** Copies to [destino] what fits from the unit [desde] on and returns how many; the caller wipes [destino]. */
    @JvmStatic external fun probarCampoLeer(id: Long, desde: Int, destino: CharArray): Int

    /** The SHA-256 of the units in UTF-16LE. */
    @JvmStatic external fun probarCampoResumen(id: Long): ByteArray

    /**
     * The core's known-answer self-test (task 1.8, R-C): returns if every primitive gives its fixed vector, otherwise
     * throws [NucleoException] with INTERNO. Only [Nucleo.estado] calls it, once per process, right after loading the .so.
     */
    @JvmStatic external fun autoprueba()

    /** HKDF-SHA256 (RFC 5869) of [largo] bytes, 0 to 8160; a null [sal] is «no salt». In the app no key of HKDF leaves the core: test-rng only. */
    @JvmStatic external fun probarHkdfSha256(ikm: ByteArray, sal: ByteArray?, info: ByteArray, largo: Int): ByteArray

    /** The self-test with case [romper] (0 to 23; -1 none) expected one bit off: 0 if it passes, else INTERNO's value. */
    @JvmStatic external fun probarAutoprueba(romper: Int): Int

    /** Makes the next [autoprueba] calls of this process expect case [i] one bit off (-1 undoes it): test-rng only. */
    @JvmStatic external fun probarRomperAutoprueba(i: Int)

    /**
     * 3.0, part 3, task 3.8: reads the data of a vault of that [version] and writes what it has read, for the differential test
     * with the oracle. With the [version] negated they are a copy's, and its shape is checked first (task 3.9). Only in the .so of
     * the JVM tests (test-rng).
     */
    @JvmStatic external fun probarJsonLeer(json: ByteArray, version: Int): ByteArray

    /**
     * Reads the file of a vault, without opening it, as a [Bloque] of ten parts: its format, its numbers (version, memory,
     * iterations, lanes, last check and revision), the texts of the salt and of the wrapped key and, for the salt, the key and the
     * data, the code of their Base64 (0 if it is right) and their bytes. Only with test-rng.
     */
    @JvmStatic external fun probarJsonArchivo(archivo: ByteArray): ByteArray

    /**
     * One rule of the vault, for the differential test with the oracle (task 3.10): the limits, the version of an entry, the
     * trash or a copy of before 2.0 taken to version 4. [bloque] is a [Bloque] of three parts, some numbers and the data of before
     * and the new ones, and it gives one of two, its numbers and the data that are left (`nucleo/src/jni/mod.rs` says which
     * numbers). Also one operation of the session (task 3.11): the file, and the data as another [Bloque]. Of what
     * happened when opening, the last number is 1 only if the key was wrapped again with more memory or more passes than the
     * file's: going from version 2 or 3 to 4 at the same cost does not count (R90). Only with test-rng.
     */
    @JvmStatic external fun probarReglas(bloque: ByteArray): ByteArray

    /**
     * [largo] random bytes (0 to 4096) from the core's own source, the system's (`nucleo/src/azar.rs`). If the system gives none it
     * is INTERNO, never zeros. Only in the .so of the test variant pruebaAbort, which checks it on ART.
     */
    @JvmStatic external fun probarAzar(largo: Int): ByteArray
}
