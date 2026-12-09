package app.seguridad.nucleo

/**
 * The only native methods of the app. The core registers them in `JNI_OnLoad` (`nucleo/src/jni.rs`), so their
 * names are not exported from the .so. The `probar*` methods exist here but are only registered in the .so built
 * for the JVM tests (feature `test-rng`); in the APK, calling them throws `UnsatisfiedLinkError`, and only the
 * tests call them. [probarAbort] is registered only in the .so of the test variant pruebaAbort (feature `prueba-abort`,
 * task 1.6 of part 1), which is never published; only that variant's screen calls it.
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

    /** HKDF-SHA256 (RFC 5869) of [largo] bytes, 0 to 8160; a null [sal] is «no salt», like `HKDFParameters(key, null, …)`. */
    @JvmStatic external fun hkdfSha256(ikm: ByteArray, sal: ByteArray?, info: ByteArray, largo: Int): ByteArray

    /**
     * The AEAD [alg] (task 1.4 of part 1; the `id` of `Aead` in `crypto/Crypto.kt`: 1 AES-256-GCM, 2 ChaCha20-Poly1305,
     * 3 Twofish-256-GCM, 4 Serpent-256-GCM, 5 Camellia-256-GCM, 6 the cascade) over [datos]: ciphertext ‖ tag when
     * [cifrar], the plaintext otherwise. [clave] is 32 bytes and [nonce] 12; another length, or another [alg], is
     * `ARGUMENTO_INVALIDO`. A tag that does not authenticate (or a ciphertext shorter than its tags) is `AUTENTICACION`,
     * and no plaintext leaves Rust, not even part of it. The cascade is this one call, with its three layers inside Rust.
     */
    @JvmStatic external fun aead(alg: Int, cifrar: Boolean, clave: ByteArray, nonce: ByteArray, aad: ByteArray, datos: ByteArray): ByteArray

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

    /** Writes invented patterns in the core's memory and aborts the process (nucleo/src/prueba_abort.rs). Never returns. */
    @JvmStatic external fun probarAbort()
}
