// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.vault

/**
 * The associated data of a vault file, written by hand for the tests that seal their own files. Until task 2.6 of 3.0 this was
 * the app's own code; since then the core binds these fields (`nucleo/src/formato/sobre.rs`), so what these tests seal, and the
 * app opens, also checks it.
 */
private fun fieldsAad(label: String, f: VaultFile, version: Int, vararg extra: Any): ByteArray =
    (listOf(label, f.format, version, f.kdf.memoryKiB, f.kdf.iterations, f.kdf.parallelism, f.salt) + extra)
        .joinToString("\u0000").toByteArray(Charsets.UTF_8)

/** To wrap the real 1.1.1 fixture under the key Bouncy Castle 1.80 derived (`PasswordBytesTest`, review F5, m3). */
internal fun keyAad(f: VaultFile, version: Int) = fieldsAad("${f.format}-key-v2", f, version)

/** To seal entries that authenticate but do not decode (final review 1.3.1, F1). */
internal fun dataAad(f: VaultFile, version: Int) = fieldsAad("${f.format}-data-v2", f, version, f.revision, f.masterCheckedAt)
