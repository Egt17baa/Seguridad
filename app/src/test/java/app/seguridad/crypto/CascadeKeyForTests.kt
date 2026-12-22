// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.crypto

import app.seguridad.nucleo.Nucleo

/** The layers of [Aead.CASCADE] in the order they encrypt; opening goes backwards. */
internal val CASCADE_ORDER = listOf(Aead.AES_256_GCM, Aead.TWOFISH_256_GCM, Aead.SERPENT_256_GCM)

/**
 * The statement of the cascade's formula (3.0, R8-10): an independent 256-bit key per layer from the one key, HKDF-SHA256
 * without salt and with the info «<labelPrefix>-cascade-<layer>». In the app only the core has it
 * (`nucleo/src/prim/aead.rs`, `CASCADA`); SeedCryptoTest ties the two.
 */
internal fun cascadeKey(key: ByteArray, layer: String, dialect: Dialect): ByteArray =
    Nucleo.hkdfSha256(key, null, "${dialect.labelPrefix}-cascade-$layer".toByteArray(), KEY_BYTES)
