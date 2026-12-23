// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! La identidad de una persona: sus claves privadas, que salen de una semilla y no salen de Rust, y la huella de las públicas.

use ed25519_dalek::{Digest, Sha512, Signer, SigningKey};
use zeroize::Zeroizing;

use super::hpke::{ENC, Privada, Receptor, recibir};
use crate::error::Codigo;
use crate::prim::resumen::hkdf_sha256;

const INFO_ED: &[u8] = b"seguridad-identity-ed25519-v1";
const INFO_XWING: &[u8] = b"seguridad-identity-xwing-v1";
const ETIQUETA_HUELLA: &[u8] = b"seguridad-fingerprint-v1\0";

/// El identificador de la única suite: Ed25519 y X-Wing.
const SUITE: u8 = 1;

/// Las dos claves privadas de una identidad. No guarda la semilla. Las dos se borran al soltarse; al construirlas y moverlas
/// pueden quedar copias en la pila (R-23, I-5: parte 3).
pub(crate) struct Identidad {
    firma: SigningKey,
    kem: Privada,
}

impl Identidad {
    /// Las claves de `semilla`: HKDF-SHA256 sin sal, con un `info` para cada una. Con la misma salen siempre las mismas.
    pub(crate) fn desde_semilla(semilla: &[u8; 32]) -> Result<Self, Codigo> {
        let mut clave = Zeroizing::new([0; 32]);
        hkdf_sha256(semilla, None, INFO_ED, &mut *clave)?;
        let firma = SigningKey::from_bytes(&clave);
        hkdf_sha256(semilla, None, INFO_XWING, &mut *clave)?;
        let kem = Privada::de(&clave)?;
        Ok(Self { firma, kem })
    }

    /// Una identidad con las claves de un vector, que no salen de ninguna semilla de Clavero: solo para la autoprueba y los tests.
    pub(super) fn con_claves(ed: &[u8; 32], kem: &[u8; 32]) -> Result<Self, Codigo> {
        Ok(Self {
            firma: SigningKey::from_bytes(ed),
            kem: Privada::de(kem)?,
        })
    }

    #[cfg(test)]
    pub(super) fn con_clave_de_prueba(secreta: &[u8; 32]) -> Self {
        Self::con_claves(secreta, secreta).expect("32 bytes")
    }

    /// La clave pública de Ed25519.
    pub(crate) fn ed(&self) -> [u8; 32] {
        self.firma.verifying_key().to_bytes()
    }

    /// La clave pública de X-Wing.
    pub(crate) fn kem(&self) -> [u8; 1216] {
        self.kem.publica()
    }

    /// La firma de Ed25519 puro de `mensaje`, que ya lleva su etiqueta delante.
    pub(crate) fn firmar(&self, mensaje: &[u8]) -> [u8; 64] {
        self.firma.sign(mensaje).to_bytes()
    }

    /// La firma de Ed25519ph: `resumen` es el SHA-512 de los datos, sin terminar, y `contexto` (hasta 255 bytes) va sin el
    /// byte 0 final.
    pub(crate) fn firmar_ph(&self, contexto: &[u8], resumen: Sha512) -> Result<[u8; 64], Codigo> {
        self.firma
            .sign_prehashed(resumen, Some(contexto))
            .map(|firma| firma.to_bytes())
            .map_err(|_| Codigo::ArgumentoInvalido)
    }

    /// El secreto que alguien ha encapsulado para esta identidad en `enc` ([`recibir`]).
    pub(super) fn recibir(&self, enc: &[u8; ENC], info: &[u8]) -> Result<Receptor, Codigo> {
        recibir(&self.kem, enc, info)
    }
}

/// La huella para comparar dos tarjetas: seis grupos de cinco cifras con un espacio entre ellos, en ASCII. Cada grupo son
/// cinco bytes del SHA-512 de la etiqueta, la suite y las dos claves, como número sin signo, módulo 100 000.
pub(crate) fn huella(ed: &[u8; 32], kem: &[u8; 1216]) -> [u8; 35] {
    let resumen = Sha512::new()
        .chain_update(ETIQUETA_HUELLA)
        .chain_update([SUITE])
        .chain_update(ed)
        .chain_update(kem)
        .finalize();
    let mut texto = [b' '; 35];
    for (cifras, grupo) in texto.chunks_mut(6).zip(resumen.chunks(5)) {
        let mut valor = grupo.iter().fold(0, |v, &b| (v << 8) | u64::from(b)) % 100_000;
        for cifra in cifras[..5].iter_mut().rev() {
            *cifra = b"0123456789"[(valor % 10) as usize];
            valor /= 10;
        }
    }
    texto
}

#[cfg(test)]
mod tests {
    use core::mem::MaybeUninit;

    use super::*;

    /// La semilla `0, 1, …, 31` de los vectores de `v2.1.2` (`IdentityTest`, `seguridad-pk.json`).
    fn semilla() -> [u8; 32] {
        core::array::from_fn(|i| i.to_le_bytes()[0])
    }

    #[test]
    fn las_claves_de_una_semilla() {
        let id = Identidad::desde_semilla(&semilla()).expect("vale");
        assert_eq!(
            &huella(&id.ed(), &id.kem()),
            b"21415 99006 12148 39231 74939 41740"
        );
        // La semilla no es la clave de Ed25519: pasa por HKDF.
        let otra = SigningKey::from_bytes(&semilla());
        assert_ne!(otra.verifying_key().to_bytes(), id.ed());
    }

    /// Al soltarla no quedan en su sitio la clave de Ed25519 ni la de X-Wing. Dice algo de ese sitio, no de la pila (R-23).
    #[test]
    fn soltarla_borra_las_claves() {
        let mut claves = [[0; 32]; 2];
        for (info, clave) in [INFO_ED, INFO_XWING].into_iter().zip(&mut claves) {
            hkdf_sha256(&semilla(), None, info, clave).expect("cabe");
        }
        let mut sitio = MaybeUninit::<Identidad>::zeroed();
        sitio.write(Identidad::desde_semilla(&semilla()).expect("vale"));
        let esta = |sitio: &MaybeUninit<Identidad>, clave: &[u8; 32]| {
            let bytes: Vec<u8> = (0..size_of::<Identidad>())
                // SAFETY: los bytes son de `sitio`, que sigue vivo, y están escritos: una identidad son arrays y números
                // seguidos, sin relleno (Miri lo comprueba). `read_volatile`, para que no se dé por muerto lo soltado.
                .map(|i| unsafe { core::ptr::read_volatile(sitio.as_ptr().cast::<u8>().add(i)) })
                .collect();
            bytes.windows(32).any(|v| v == clave)
        };
        assert!(claves.iter().all(|c| esta(&sitio, c)), "antes están");
        // SAFETY: `sitio` tiene una identidad y se suelta una sola vez: `MaybeUninit` no la suelta.
        unsafe { sitio.assume_init_drop() };
        assert!(!claves.iter().any(|c| esta(&sitio, c)), "después no");
    }
}
