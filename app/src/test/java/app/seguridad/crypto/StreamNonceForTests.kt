// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.crypto

import java.nio.ByteBuffer

/** STREAM nonce: prefix (7) ‖ counter (4, big-endian) ‖ last-record flag (1). In the app only the core has it (`nucleo/src/formato/flujo.rs`, `nonce`). */
internal fun streamNonce(prefix: ByteArray, counter: Int, last: Boolean): ByteArray =
    ByteBuffer.allocate(NONCE_BYTES).put(prefix).putInt(counter).put(if (last) 1 else 0).array()
