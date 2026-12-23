// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Lo único del núcleo que nombra el crate `hpke` (R17-1), y desde la tarea 2.11 su aleatorio (R17-2).
//!
//! El KEM es siempre [`XWingRejectNonContrib`]: `XWing` a secas abre lo encapsulado con un punto de X25519 de orden pequeño,
//! que Bouncy Castle rechaza. Nunca `derive_keypair`: Clavero saca la privada con su propia HKDF, y así son las de hoy.

use hpke::kem::XWingRejectNonContrib;
use hpke::{Deserializable, Kem, Serializable};
use x25519_dalek::{PublicKey, StaticSecret};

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

/// La clave de X-Wing de otra persona, ya comprobada. Solo sale de [`ClaveDestinatario::leer`], y es lo único a lo que se
/// podrá cifrar (tarea 2.11).
pub(crate) struct ClaveDestinatario(
    #[expect(dead_code, reason = "parte 2: lo usa la tarea 2.11")]
    <XWingRejectNonContrib as Kem>::PublicKey,
);

impl ClaveDestinatario {
    /// Lee ML-KEM-768 (1184 bytes) y X25519 (32). [`Codigo::ClavePublicaNoValida`] si ML-KEM tiene un coeficiente fuera de rango
    /// (FIPS 203, §7.2) o X25519 es uno de los puntos de orden pequeño (RFC 7748, §6.1), con los que el secreto acordado sería cero.
    ///
    /// Lo segundo no lo mira el crate al leer la clave ni al cifrar, solo al abrir: se prueba aquí, y en ningún otro sitio
    /// (R17-1), con una privada cualquiera, que no es un secreto.
    pub(crate) fn leer(kem: &[u8; 1216]) -> Result<Self, Codigo> {
        const SONDA: [u8; 32] = [1; 32];
        let x25519: &[u8; 32] = kem.last_chunk().ok_or(Codigo::Interno)?;
        let acuerdo = StaticSecret::from(SONDA).diffie_hellman(&PublicKey::from(*x25519));
        if !acuerdo.was_contributory() {
            return Err(Codigo::ClavePublicaNoValida);
        }
        <XWingRejectNonContrib as Kem>::PublicKey::from_bytes(kem)
            .map(Self)
            .map_err(|_| Codigo::ClavePublicaNoValida)
    }
}
