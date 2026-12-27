// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.crypto

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import java.security.SecureRandom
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
