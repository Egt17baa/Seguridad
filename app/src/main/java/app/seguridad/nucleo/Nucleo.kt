// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

import app.seguridad.crypto.CryptoFailure
import app.seguridad.crypto.KDF_OUT_OF_MEMORY
import app.seguridad.crypto.KDF_PARAMS_INVALID
import app.seguridad.crypto.KdfParams
import app.seguridad.crypto.PASSWORD_NOT_TEXT
import app.seguridad.crypto.PasswordUse
import app.seguridad.crypto.kdfOutOfMemoryText
import app.seguridad.vault.ENTRY_TOO_BIG
import app.seguridad.vault.FIELD_NAME_TOO_LONG
import app.seguridad.vault.FIELD_VALUE_TOO_LONG
import app.seguridad.vault.FOLDERS_TOO_DEEP
import app.seguridad.vault.FOLDER_CYCLE
import app.seguridad.vault.ORGANIZE_DAMAGED
import app.seguridad.vault.TOO_MANY_FIELDS
import app.seguridad.vault.TOO_MANY_FOLDERS
import app.seguridad.vault.TOO_MANY_TAG_COLORS
import app.seguridad.vault.TOO_MANY_VIEWS
import app.seguridad.vault.VAULT_NAME_TOO_LONG
import app.seguridad.vault.VAULT_TOO_BIG
import org.jetbrains.annotations.VisibleForTesting

/** How loading the core ended ([Nucleo.estado]): only [LISTO] lets the app start; the others choose its only screen's text. */
enum class EstadoDelNucleo {
    /** Loaded, and its self-test passed. */
    LISTO,

    /** No .so for this processor, or one that is missing, damaged or does not register its methods. */
    NO_CARGA,

    /** Loaded, but the self-test did not give what it should: other bytes on this processor, or no memory to run it. */
    AUTOPRUEBA_FALLIDA,
}

/**
 * The Kotlin facade of the Rust core (3.0). Native calls go off the main thread (I-2), except those of the buffer
 * of a custom field (part 4).
 */
object Nucleo {
    private val cerrojo = Any()

    @Volatile
    private var cargado: EstadoDelNucleo? = null

    /**
     * How many times [cargar] really tried `System.loadLibrary` in this process: 1 after the first call, and it stays 1.
     * Only the tests read it (m-7 of the review of task 1.3).
     */
    @VisibleForTesting
    @Volatile
    internal var intentosDeCarga = 0
        private set

    /**
     * Loads `libclavero_nucleo.so` once and runs its known-answer self-test (task 1.8, Ruling R-C of the director's
     * audit: one fixed vector per primitive, `nucleo/src/prim/autoprueba.rs`). False if it does not load (no .so for
     * this device's processor, or a .so that is missing or fails) or if the self-test fails; [estado] says which. The app then
     * shows only [textoSinNucleo] and creates or touches nothing. Lazy and idempotent: every call of the facade calls it first
     * (task 1.3 of part 1), so code without an `Application`, like the JVM tests, loads the core on its first use;
     * after the first call it is one volatile read. The self-test derives (Argon2id, scrypt) with tiny costs: it takes
     * some milliseconds, and [app.seguridad.SeguridadApp] calls this off the main thread (I-2).
     */
    fun cargar(): Boolean = estado() == EstadoDelNucleo.LISTO

    /** [cargar], with why it failed (3.0, R8-5): the same single attempt, whose result stays for the whole process. */
    fun estado(): EstadoDelNucleo = cargado ?: synchronized(cerrojo) {
        cargado ?: run {
            intentosDeCarga++
            decidirCarga(cargarSo = { System.loadLibrary("clavero_nucleo") }, autoprueba = { NucleoNativo.autoprueba() })
        }.also { cargado = it }
    }

    /**
     * [EstadoDelNucleo.LISTO] only if [cargarSo] loads the core and then [autoprueba] passes; the self-test is never called
     * without the core. Apart from [estado], only the tests call it, to reach every path without a broken .so.
     */
    @VisibleForTesting
    internal fun decidirCarga(cargarSo: () -> Unit, autoprueba: () -> Unit): EstadoDelNucleo = try {
        cargarSo()
        autoprueba()
        EstadoDelNucleo.LISTO
    } catch (_: NucleoException) {
        // The self-test failed. In Rust every failure of a case is INTERNO, also no memory for one of its tiny
        // derivations; SIN_MEMORIA only comes from the bridge itself. The core is not used either way, and the text of the
        // screen is true in both ([NUCLEO_AUTOPRUEBA]: restart the phone and open the app again).
        EstadoDelNucleo.AUTOPRUEBA_FALLIDA
    } catch (_: LinkageError) {
        // UnsatisfiedLinkError, and what JNI_OnLoad can leave (NoClassDefFoundError, ExceptionInInitializerError).
        EstadoDelNucleo.NO_CARGA
    } catch (_: SecurityException) {
        EstadoDelNucleo.NO_CARGA
    }

    /** The core's version (the one in `nucleo/Cargo.toml`). */
    fun version(): String = llamar(Contexto.OTRA) { NucleoNativo.version() }

    /**
     * The digest [alg] of [datos] (1 SHA-1, 2 SHA-256, 3 SHA-512, 4 SHA3-256, 5 BLAKE2b-512, 6 BLAKE3-256). Out of
     * memory is an [OutOfMemoryError], as it was in the JVM.
     */
    internal fun resumen(alg: Int, datos: ByteArray): ByteArray = llamar(Contexto.OTRA) { NucleoNativo.resumen(alg, datos) }

    /** The SHA-1 of the password [chars] as uppercase hex in ASCII; the caller wipes the result (and its own [chars]). */
    internal fun sha1HexContrasena(chars: CharArray): ByteArray = llamar(Contexto.OTRA) { NucleoNativo.sha1HexContrasena(chars) }

    /**
     * The AEAD [alg] (the `id` of `Aead`) over [datos]: ciphertext ‖ tag when [cifrar], the plaintext otherwise. A tag
     * that does not authenticate, a truncated ciphertext and a key or nonce of the wrong length are `CryptoFailure()`;
     * out of memory is an [OutOfMemoryError]. The caller wipes its [clave] and, when it opens, the result.
     */
    internal fun aead(alg: Int, cifrar: Boolean, clave: ByteArray, nonce: ByteArray, aad: ByteArray, datos: ByteArray): ByteArray =
        llamar(Contexto.AEAD) { NucleoNativo.aead(alg, cifrar, clave, nonce, aad, datos) }

    /**
     * How a [PasswordUse] crosses the bridge (task 1.5 of part 1, the final form): 0 [PasswordUse.NEW] and 1
     * [PasswordUse.EXISTING] (`Uso::de_derivacion` in `nucleo/src/prim/contrasena.rs`). Written out, never the `ordinal`,
     * so reordering the enum cannot change a key.
     */
    internal fun usoDelPuente(uso: PasswordUse): Int = when (uso) {
        PasswordUse.NEW -> 0
        PasswordUse.EXISTING -> 1
    }

    /**
     * Argon2id of the password [contrasena] encoded for [uso], with the cost [p] checked against [montonKiB] as
     * `KdfParams.checkSane` does, in one native call (its UTF-8 never leaves Rust). The texts are today's: refused
     * parameters [KDF_PARAMS_INVALID], a cost that does not fit [KDF_OUT_OF_MEMORY], a password that is not text
     * [PASSWORD_NOT_TEXT], and memory that runs out [kdfOutOfMemoryText]. The caller wipes the result.
     */
    internal fun argon2id(contrasena: CharArray, uso: PasswordUse, sal: ByteArray, p: KdfParams, montonKiB: Long, largo: Int): ByteArray =
        llamar(Contexto.Derivacion(p)) {
            NucleoNativo.argon2id(contrasena, usoDelPuente(uso), sal, p.memoryKiB, p.iterations, p.parallelism, montonKiB, largo)
        }

    /** Raw Argon2id with [secreto] and [ad] (the RFC 9106 vector), in the same context as [argon2id]. */
    internal fun argon2idCrudo(contrasena: ByteArray, sal: ByteArray, secreto: ByteArray, ad: ByteArray, p: KdfParams, largo: Int): ByteArray =
        llamar(Contexto.Derivacion(p)) {
            NucleoNativo.argon2idCrudo(contrasena, sal, secreto, ad, p.memoryKiB, p.iterations, p.parallelism, largo)
        }

    /**
     * scrypt (RFC 7914). Out of memory is an [OutOfMemoryError] ([Contexto.OTRA]), which «Importar de otra app» already
     * turns into its own text (part 5).
     */
    internal fun scrypt(contrasena: ByteArray, sal: ByteArray, n: Long, r: Int, p: Int, largo: Int): ByteArray =
        llamar(Contexto.OTRA) { NucleoNativo.scrypt(contrasena, sal, n, r, p, largo) }

    /** PBKDF2 with HMAC-SHA256 ([alg] 2) or HMAC-SHA512 (3); out of memory is an [OutOfMemoryError]. */
    internal fun pbkdf2(alg: Int, contrasena: ByteArray, sal: ByteArray, iteraciones: Int, largo: Int): ByteArray =
        llamar(Contexto.OTRA) { NucleoNativo.pbkdf2(alg, contrasena, sal, iteraciones, largo) }

    /** Where a [NucleoException] happens, which decides what Kotlin throws for it ([traducir]). */
    internal sealed interface Contexto {
        /** `aead`: a key of the wrong length (ARGUMENTO_INVALIDO) is `CryptoFailure()`, as before. */
        data object AEAD : Contexto

        /** A derivation of cost [p]: out of memory is `CryptoFailure(kdfOutOfMemoryText(p))`. */
        data class Derivacion(val p: KdfParams) : Contexto

        /** Anything else (the digests, PBKDF2): out of memory is an [OutOfMemoryError]. */
        data object OTRA : Contexto

        /**
         * A format of part 2: [texto] gives the text of each code this caller can get, and it is asked before anything else. A
         * code without one is translated as in [OTRA], so those of the formats (9 on) stay the [NucleoException]. The exception is
         * KDF_NO_CABE, [kdfOutOfMemoryText] of [coste]: the core says it too when memory runs out in the derivation, and
         * SIN_MEMORIA (an [OutOfMemoryError]) only for the rest of the call. [coste] is the one that was asked for, read only
         * then; null if there is none, and the text blames no cost.
         */
        class Formato(val coste: () -> KdfParams?, val texto: (Codigo) -> String?) : Contexto
    }

    /**
     * What Kotlin throws for [e] in [contexto] (the table of «Restricciones» of part 1), so every screen keeps its text:
     * AUTENTICACION is `CryptoFailure()`, CONTRASENA_NO_ES_TEXTO [PASSWORD_NOT_TEXT], KDF_PARAMETROS_INVALIDOS
     * [KDF_PARAMS_INVALID], KDF_NO_CABE [KDF_OUT_OF_MEMORY], and SIN_MEMORIA [kdfOutOfMemoryText] in a derivation and an
     * [OutOfMemoryError] outside one (each `catch (e: OutOfMemoryError)` of today still gives its `*_NO_MEMORY`).
     * ARGUMENTO_INVALIDO is `CryptoFailure()` only in `aead`. The codes with no row (INTERNO, BLOQUEADA, those of the formats,
     * and ARGUMENTO_INVALIDO elsewhere) stay the [NucleoException] itself, with no new text. In [Contexto.Formato] a code with
     * its own text is a `CryptoFailure` with it, whatever its row.
     */
    internal fun traducir(e: NucleoException, contexto: Contexto): Throwable =
        (contexto as? Contexto.Formato)?.texto(e.codigo)?.let { CryptoFailure(it) } ?: porSuFila(e, contexto)

    private fun porSuFila(e: NucleoException, contexto: Contexto): Throwable = when (e.codigo) {
        Codigo.AUTENTICACION -> CryptoFailure()
        Codigo.CONTRASENA_NO_ES_TEXTO -> CryptoFailure(PASSWORD_NOT_TEXT)
        Codigo.KDF_PARAMETROS_INVALIDOS -> CryptoFailure(KDF_PARAMS_INVALID)
        Codigo.KDF_NO_CABE -> CryptoFailure(if (contexto is Contexto.Formato) kdfOutOfMemoryText(contexto.coste() ?: KdfParams()) else KDF_OUT_OF_MEMORY)
        Codigo.SIN_MEMORIA -> if (contexto is Contexto.Derivacion) CryptoFailure(kdfOutOfMemoryText(contexto.p)) else OutOfMemoryError()
        Codigo.ARGUMENTO_INVALIDO -> if (contexto == Contexto.AEAD) CryptoFailure() else e
        Codigo.INTERNO, Codigo.BLOQUEADA,
        Codigo.FORMATO_NO_COMPATIBLE, Codigo.FORMATO_VERSION, Codigo.FORMATO_OTRO_TIPO, Codigo.ALGORITMO_DESCONOCIDO,
        Codigo.DERIVACION_DESCONOCIDA, Codigo.SIN_PREFIJO, Codigo.DANADO, Codigo.PIDE_CONTRASENA, Codigo.PIDE_CLAVE,
        Codigo.DEMASIADO_GRANDE, Codigo.NO_ES_PARA_TI, Codigo.MARCAS_DESCONOCIDAS, Codigo.DEMASIADO_LARGO, Codigo.TEXTO_NO_VALIDO,
        Codigo.FIRMA_NO_VALIDA, Codigo.NOMBRE_NO_VALIDO, Codigo.NOMBRE_CARACTERES, Codigo.CLAVE_PUBLICA_NO_VALIDA,
        Codigo.TEXTO_TRAS_LA_FIRMA, Codigo.COPIA_CON_MALA_FORMA, Codigo.NO_CABE, Codigo.YA_NO_ESTA, Codigo.CAMBIO_MIENTRAS,
        -> e
    }

    /**
     * For the entries of the session, what [Codigo.NO_CABE] means with its [detalle], the number of `Limite` in
     * `nucleo/src/boveda/limites.rs`: the `CryptoFailure` with the text of that limit. Any other number (the 6, of the history, is never
     * given) is [Codigo.INTERNO], never the text of a limit. With another code the number says nothing, and [e] is returned.
     */
    internal fun conSuLimite(e: NucleoException, detalle: Long): Throwable {
        if (e.codigo != Codigo.NO_CABE) return e
        val texto = when (detalle) {
            1L -> VAULT_TOO_BIG
            2L -> ENTRY_TOO_BIG
            3L -> TOO_MANY_FIELDS
            4L -> FIELD_NAME_TOO_LONG
            5L -> FIELD_VALUE_TOO_LONG
            7L -> TOO_MANY_FOLDERS
            8L -> FOLDERS_TOO_DEEP
            9L -> FOLDER_CYCLE
            10L -> TOO_MANY_VIEWS
            11L -> TOO_MANY_TAG_COLORS
            12L -> ORGANIZE_DAMAGED
            13L -> VAULT_NAME_TOO_LONG
            else -> return NucleoException(Codigo.INTERNO)
        }
        return CryptoFailure(texto)
    }

    /**
     * Loads the core if it is not loaded yet, runs the native call [f] and translates its [NucleoException]
     * ([traducir]); an [OutOfMemoryError] of the JVM is SIN_MEMORIA. Without the core it is a [NucleoException] of [Codigo.INTERNO]: the app shows [textoSinNucleo]
     * before any screen can get here.
     */
    internal inline fun <T> llamar(contexto: Contexto, f: () -> T): T {
        if (!cargar()) throw NucleoException(Codigo.INTERNO)
        return try {
            f()
        } catch (e: NucleoException) {
            throw traducir(e, contexto)
        } catch (_: OutOfMemoryError) {
            // Z2-1: with no room even for our exception, the JVM's own arrives instead. It is the same failure.
            throw traducir(NucleoException(Codigo.SIN_MEMORIA), contexto)
        }
    }

    /**
     * The only way to use a handle of the core (R16-8, M-1 of the review of task 2.3): [crear] makes it, [usar] works with it
     * and [soltar] releases it whatever happens, with nothing in between that could fail and leave a key alive. [crear] is the
     * native call alone, inside [llamar] and, with a password, under `KdfLock`; [soltar] is the `…Soltar` of the same class and
     * kind, alone. What ends the cryptography and can fail (`contactoCerrar`) goes in [usar]. `NucleoFuenteTest` reads every use.
     */
    internal inline fun <T> conManejador(crear: () -> Long, soltar: (Long) -> Unit, usar: (Long) -> T): T {
        val id = crear()
        return try {
            usar(id)
        } finally {
            soltar(id)
        }
    }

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
