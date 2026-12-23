// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
package app.seguridad.crypto.pk

/** `"SG" | 0x02 | tipo | 0x01`: los 5 bytes con los que empieza todo dato de clave pública. En la app solo los escribe el núcleo. */
internal fun pkHeader(kind: PkKind): ByteArray = byteArrayOf(0x53, 0x47, PK_VERSION, kind.id, SUITE_1)
