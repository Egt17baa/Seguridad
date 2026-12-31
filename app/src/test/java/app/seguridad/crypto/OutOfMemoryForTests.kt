// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.crypto

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.ThreadContextElement
import java.security.SecureRandom
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.Continuation
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext

/**
 * For the tests that fake a derivation which runs out of memory: runs [block] and turns an [OutOfMemoryError] into the
 * [CryptoFailure] the screens show for the cost [p] ([kdfOutOfMemoryText]). Until 3.0 this was how `argon2id` itself
 * caught Bouncy Castle running out of heap; since task 1.8 the core says SIN_MEMORIA and [app.seguridad.nucleo.Nucleo]
 * translates it to the same text (CryptoTest.outOfMemoryTextFollowsTheCost pins that both agree).
 */
internal inline fun <T> outOfMemoryAsFailure(p: KdfParams, block: () -> T): T = try {
    block()
} catch (e: OutOfMemoryError) {
    throw CryptoFailure(kdfOutOfMemoryText(p))
}

/**
 * 3.0, task 3.2: runs in place; the hop number [en] from now does its work and fails as it comes back (0: none), so what it made
 * is not handed over. The caller gets the [IllegalStateException] of coroutines, not this error.
 */
internal class FallaAlVolver : CoroutineDispatcher() {
    var en = 0
    override fun dispatch(context: CoroutineContext, block: Runnable) {
        block.run()
        if (en > 0 && --en == 0) throw OutOfMemoryError("test")
    }
}

/**
 * 3.0, task 3.2: no memory as the function [en] of the app goes into a `withContext` that stays on the caller's dispatcher (the
 * ones with NonCancellable), before its block runs; the first [antes] of them go well, and the next [veces] fail. The error comes out of that
 * `withContext` as it is. Used as the context of the call: `withContext(FallaAlEntrar("commit")) { … }`.
 */
internal class FallaAlEntrar(private val en: String, private var antes: Int = 0, private var veces: Int = 1) : AbstractCoroutineContextElement(Clave), ThreadContextElement<Unit> {
    private companion object Clave : CoroutineContext.Key<FallaAlEntrar>

    private var propio: ContinuationInterceptor? = null

    /** It did fail, every time: the place is still there. */
    val fallo: Boolean get() = veces == 0

    override fun updateThreadContext(context: CoroutineContext) {
        val despachador = context[ContinuationInterceptor]
        if (propio == null) propio = despachador
        if (fallo || despachador !== propio) return
        val quien = Thread.currentThread().stackTrace.first { it.className.startsWith("app.seguridad.") && "FallaAlEntrar" !in it.className }
        if (quien.methodName != en || antes-- > 0) return
        veces--
        throw OutOfMemoryError("test")
    }

    override fun restoreThreadContext(context: CoroutineContext, oldState: Unit) = Unit
}

/**
 * 3.0, task 3.2: no memory for whoever changes a flow that is being collected with this as its context: once [falla] is set,
 * resuming the collector throws, once, out of the line that gives the flow its new value (the value is already there), after [antes].
 */
internal class FallaAlAvisar(private val antes: () -> Unit = {}) : AbstractCoroutineContextElement(ContinuationInterceptor), ContinuationInterceptor {
    @Volatile var falla = false

    /** It did fail. */
    @Volatile var fallo = false
        private set

    override fun <T> interceptContinuation(continuation: Continuation<T>): Continuation<T> = object : Continuation<T> {
        override val context get() = continuation.context
        override fun resumeWith(result: Result<T>) {
            if (falla) {
                falla = false
                fallo = true
                antes()
                throw OutOfMemoryError("test")
            }
            continuation.resumeWith(result)
        }
    }
}

/** 3.0, task 3.2: [block], with every array the app's own generator fills meanwhile, as it is afterwards (a new key among them). */
internal suspend fun conLoQuePideAlAzar(block: suspend () -> Unit): List<ByteArray> {
    val perezoso = Class.forName("app.seguridad.crypto.CryptoKt").getDeclaredField("secureRandom\$delegate").apply { isAccessible = true }.get(null)
    val deVerdad = secureRandom // Made already, so what is put back is it.
    val valor = perezoso.javaClass.getDeclaredField("_value").apply { isAccessible = true }
    val vistos = ArrayList<ByteArray>()
    valor.set(perezoso, object : SecureRandom() {
        override fun nextBytes(bytes: ByteArray) {
            deVerdad.nextBytes(bytes)
            vistos += bytes
        }
    })
    try {
        block()
    } finally {
        valor.set(perezoso, deVerdad)
    }
    return vistos
}
