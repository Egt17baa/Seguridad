// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.crypto

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * One key derivation of large memory at a time in the whole process (ruling R38, branch review B of 1.4.0, M-4).
 * [KdfParams.checkSane] lets one Argon2id take up to 128 MiB when it fits in three quarters of the heap: it is sized for
 * one derivation, and the core (3.0) keeps that bound with native memory. Two at once (a «Comprobar una copia» stopped
 * during its Argon2id, which cannot be cut, and the unlock with the master right after it) could run out of memory and
 * say [KDF_OUT_OF_MEMORY], which would not be true: the phone has the memory for one, and a retry works.
 *
 * Who takes it:
 * - every Argon2id of [app.seguridad.vault.VaultStore] (create, unlock, the master's confirmation, the rewrap after it,
 *   the change of the master and «Importar copia»), through its `derive`;
 * - the Argon2id of «Comprobar una copia» ([app.seguridad.vault.checkBackup]);
 * - «Importar de otra app» when it reads a file with a password: Argon2id and scrypt are memory-hard; PBKDF2 (Bitwarden,
 *   2FAS) needs a few hundred bytes, but it runs inside the same read, so it waits too;
 * - «Cifrar texto» (its Argon2id with a password, and the encryption of the text, which is short);
 * - «Cifrar archivo» (ruling R40): only the Argon2id of the file's key, through [deriveBlocking] in `FileCrypto.kt`
 *   (where the core's flow is made); the encryption of the stream runs outside the lock, so an unlock never waits for a whole file.
 *
 * - «Repartir un secreto» (2.1.2, R-10): SLIP-0039's PBKDF2 needs a few hundred bytes, but a split or a combine runs
 *   it for seconds with a high iteration exponent; its whole run takes the lock ([app.seguridad.tools.slip39.SecretShareRuns]),
 *   and a cancel still stops it at its next PBKDF2 round, which lets the lock go. It holds the lock for its whole run,
 *   up to a few seconds with the iteration exponent at 8: an unlock meanwhile waits for its next round (a cancel) or its
 *   end. An accepted cost, as rulings R38 and R40 accept it for the other derivations.
 *
 * Lock order, so nothing can deadlock: the vault's mutex, then this one ([app.seguridad.vault.VaultStore] holds its
 * mutex while it derives); «Comprobar una copia», «Importar de otra app», «Cifrar texto», «Cifrar archivo» and «Repartir
 * un secreto» take only this one, and their blocks never call the vault. A [derive] block is plain computation: it never suspends, never calls the vault, the settings,
 * `KeyOpsQueue` (the fingerprint's queue, which takes neither lock) or another [derive], since the lock is not
 * reentrant. «Importar de otra app» takes its own one-attempt ticket (`IMPORT_KDF_RUN`, which never waits) before this
 * lock. Waiting here suspends (no thread is blocked, the main thread neither) and [derive] runs its block on the
 * context it is given, `Dispatchers.Default` in the app, never on the main thread.
 *
 * [Mutex] is fair: callers get it in the order they asked.
 */
object KdfLock {
    private val mutex = Mutex()

    /** Whether a derivation holds the lock now (for the tests). */
    val isLocked: Boolean get() = mutex.isLocked

    /**
     * Runs [block] on [context] holding the lock. A caller cancelled while it waits never runs [block]. Once [block]
     * starts it runs to its end, the lock held until then even if the caller is cancelled meanwhile (neither the core's
     * derivations nor the ones still made with Bouncy Castle can be interrupted), and what it made is returned to the
     * caller all the same, so a key it derives always reaches the code that wipes it (BOV-3).
     */
    suspend fun <T> derive(context: CoroutineContext, block: () -> T): T = derive(context, ::borraLaClave, block)

    /**
     * [derive] with what wipes the result ([borrar]) when [block] made it and it cannot be handed back (no memory on the way,
     * 3.0, task 3.2): the caller never gets it, so nobody else could.
     */
    suspend fun <T> derive(context: CoroutineContext, borrar: (T) -> Unit, block: () -> T): T {
        // Two assignments: a key gets its note with no new object (a [Result] is one), so it never lacks memory for it. Not so a
        // handle: [block] gives its Long in an object, and without memory for that one there is no note, nor release.
        var valor: T? = null
        var hecho = false
        try {
            return mutex.withLock {
                withContext(NonCancellable) {
                    withContext(context) {
                        block().also {
                            valor = it
                            hecho = true
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            @Suppress("UNCHECKED_CAST")
            if (hecho) borrar(valor as T)
            throw e
        }
    }

    /** The [derive] of who does not say how: a key by itself, or in the pair or the [ConClave] that holds it. */
    private fun borraLaClave(hecho: Any?) {
        when (hecho) {
            is ByteArray -> hecho.fill(0)
            is Pair<*, *> -> {
                borraLaClave(hecho.first)
                borraLaClave(hecho.second)
            }
            is ConClave -> hecho.clave.fill(0)
        }
    }

    /**
     * [derive] for code that is not suspending and already runs off the main thread (`FileCrypto.kt`, which streams
     * on `Dispatchers.IO`): it blocks the calling thread while it waits for the lock and runs [block] on that thread.
     * Waiting cannot be cancelled (as the derivation itself). Refused on Android's main thread
     * ([IllegalStateException]): waiting there for another derivation would freeze the screen. Never from inside a
     * [derive] block (the lock is not reentrant).
     *
     * [borrar], as in [derive]: a handle of the core is a number, which nothing here knows how to release, so who makes one says
     * it. Only the tests give [isMainThread] (the JVM has no Android main thread) and [context] (to fail as the result comes back).
     */
    fun <T> deriveBlocking(
        isMainThread: () -> Boolean = ::onAndroidMainThread,
        context: CoroutineContext = EmptyCoroutineContext,
        borrar: (T) -> Unit = ::borraLaClave,
        block: () -> T,
    ): T {
        check(!isMainThread()) { "A key derivation must not wait on the main thread" }
        return runBlocking { derive(context, borrar, block) }
    }
}

/** What a derivation makes with a data key inside: [KdfLock.derive] wipes it if it cannot be handed back (3.0, task 3.2). */
internal interface ConClave {
    val clave: ByteArray
}

/**
 * Whether this is Android's main thread, read through reflection so this file stays plain Kotlin for the JVM tests:
 * there (no `android.os.Looper`) and in the Android unit tests (whose stubs throw) it is false.
 */
private fun onAndroidMainThread(): Boolean = try {
    val looper = Class.forName("android.os.Looper")
    val main = looper.getMethod("getMainLooper").invoke(null)
    main != null && looper.getMethod("getThread").invoke(main) === Thread.currentThread()
} catch (e: Exception) {
    false
}
