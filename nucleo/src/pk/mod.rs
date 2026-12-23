// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Las identidades y las firmas de Clavero (3.0, parte 2), byte a byte las de `v2.1.2`: de una semilla salen una clave de
//! Ed25519 (firmar) y una de X-Wing (recibir), y X-Wing es todavía un borrador (`draft-ietf-hpke-pq`).

pub(crate) mod firma;
mod hpke;
pub(crate) mod identidad;

#[cfg(test)]
mod tests;
