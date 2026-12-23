// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.nucleo

/** HKDF-SHA256 of the core, through [Nucleo.llamar]; a null [sal] is «no salt». In the app no key of HKDF leaves Rust. */
internal fun hkdfSha256(ikm: ByteArray, sal: ByteArray?, info: ByteArray, largo: Int): ByteArray =
    Nucleo.llamar(Nucleo.Contexto.OTRA) { NucleoNativo.probarHkdfSha256(ikm, sal, info, largo) }
