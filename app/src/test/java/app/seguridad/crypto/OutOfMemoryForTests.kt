// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.crypto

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
