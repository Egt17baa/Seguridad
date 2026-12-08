package app.seguridad.nucleo

/**
 * The Kotlin facade of the Rust core (3.0). Native calls go off the main thread (I-2), except those of the buffer
 * of a custom field (part 4).
 */
object Nucleo {
    private val cerrojo = Any()
    private var cargado: Boolean? = null

    /**
     * Loads `libclavero_nucleo.so` once. False if it does not load (no .so for this device's processor, or a .so that
     * is missing or fails): the app then shows only [textoSinNucleo].
     */
    fun cargar(): Boolean = synchronized(cerrojo) {
        cargado ?: try {
            System.loadLibrary("clavero_nucleo")
            true
        } catch (_: LinkageError) {
            // UnsatisfiedLinkError, and what JNI_OnLoad can leave (NoClassDefFoundError, ExceptionInInitializerError).
            false
        } catch (_: SecurityException) {
            false
        }.also { cargado = it }
    }

    /** The core's version (the one in `nucleo/Cargo.toml`). */
    fun version(): String = NucleoNativo.version()

    /** Runs [f] with a secret [array] and always leaves the array at zero afterwards, also if [f] fails. */
    internal inline fun <T> conSecreto(array: ByteArray, f: (ByteArray) -> T): T =
        try {
            f(array)
        } finally {
            array.fill(0)
        }

    /** The same for a [CharArray] (what a custom field holds). */
    internal inline fun <T> conSecreto(array: CharArray, f: (CharArray) -> T): T =
        try {
            f(array)
        } finally {
            array.fill('\u0000')
        }
}
