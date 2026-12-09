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

    @JvmStatic external fun probarPanico()

    @JvmStatic external fun probarSecreto(bytes: ByteArray): Int

    @JvmStatic external fun probarError(codigo: Int)

    @JvmStatic external fun probarCopiaUtf16(chars: CharArray): Int

    /**
     * [chars] in UTF-8 as the core encodes a password for [uso] (0 new, 1 existing, 2 replacing; task 1.2 of part 1),
     * only for the differential test with the oracle. In the APK the encoding never leaves Rust.
     */
    @JvmStatic external fun probarCodificarContrasena(chars: CharArray, uso: Int): ByteArray

    /** Writes invented patterns in the core's memory and aborts the process (nucleo/src/prueba_abort.rs). Never returns. */
    @JvmStatic external fun probarAbort()
}
