package app.seguridad.nucleo

/**
 * The only native methods of the app. The core registers them in `JNI_OnLoad` (`nucleo/src/jni.rs`), so their
 * names are not exported from the .so. The `probar*` methods exist here but are only registered in the .so built
 * for the JVM tests (feature `test-rng`); in the APK, calling them throws `UnsatisfiedLinkError`, and only the
 * tests call them.
 */
internal object NucleoNativo {
    @JvmStatic external fun version(): String

    @JvmStatic external fun probarPanico()

    @JvmStatic external fun probarSecreto(bytes: ByteArray): Int

    @JvmStatic external fun probarError(codigo: Int)

    @JvmStatic external fun probarCopiaUtf16(chars: CharArray): Int
}
