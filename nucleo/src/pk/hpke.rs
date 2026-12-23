// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Lo único del núcleo que nombra el crate `hpke` (R17-1), y desde la tarea 2.11 su aleatorio (R17-2).
//!
//! El KEM es siempre [`XWingRejectNonContrib`]: `XWing` a secas abre lo encapsulado con un punto de X25519 de orden pequeño,
//! que Bouncy Castle rechaza. Nunca `derive_keypair`: Clavero saca la privada con su propia HKDF, y así son las de hoy.

use hpke::kem::XWingRejectNonContrib;
use hpke::{Deserializable, Kem, Serializable};

use crate::error::Codigo;

/// La clave privada de X-Wing de una identidad. El crate la borra al soltarla.
pub(super) struct Privada(<XWingRejectNonContrib as Kem>::PrivateKey);

impl Privada {
    /// La privada de sus 32 bytes.
    pub(super) fn de(bytes: &[u8; 32]) -> Result<Self, Codigo> {
        <XWingRejectNonContrib as Kem>::PrivateKey::from_bytes(bytes)
            .map(Self)
            .map_err(|_| Codigo::Interno)
    }

    /// Su pública: ML-KEM-768 (1184 bytes) y X25519 (32).
    pub(super) fn publica(&self) -> [u8; 1216] {
        XWingRejectNonContrib::sk_to_pk(&self.0).to_bytes().into()
    }
}
