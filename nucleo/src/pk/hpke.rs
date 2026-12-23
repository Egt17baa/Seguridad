// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Lo único del núcleo que nombra el crate `hpke` (R17-1) y su aleatorio (R17-2): cifrar para la clave de X-Wing de otra persona
//! con HPKE en modo base (RFC 9180 y `draft-ietf-hpke-pq-05`), HKDF-SHA256 y ChaCha20-Poly1305.
//!
//! El KEM es siempre [`XWingRejectNonContrib`]: `XWing` a secas abre lo encapsulado con un punto de X25519 de orden pequeño,
//! que Bouncy Castle rechaza. Nunca `derive_keypair`: Clavero saca la privada con su propia HKDF, y así son las de hoy.

use core::convert::Infallible;

use hpke::aead::{AeadCtxR, AeadCtxS, AeadTag, ChaCha20Poly1305};
use hpke::kdf::HkdfSha256;
use hpke::kem::XWingRejectNonContrib;
use hpke::{
    Deserializable, Kem, OpModeR, OpModeS, Serializable, setup_receiver, setup_sender_with_rng,
};
use rand_core::{TryCryptoRng, TryRng};
use x25519_dalek::{PublicKey, StaticSecret};

use crate::error::Codigo;

/// Lo que mide una encapsulación: ML-KEM-768 (1088 bytes) y X25519 (32).
pub(super) const ENC: usize = 1120;

/// Lo que mide la etiqueta de lo sellado.
pub(super) const ETIQUETA: usize = 16;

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
/// puede cifrar ([`enviar`]).
pub(crate) struct ClaveDestinatario(<XWingRejectNonContrib as Kem>::PublicKey);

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

/// Los 64 bytes de `ikmE` hechos generador, que es lo que pide el crate: los da una vez y enteros. Si le piden otra cosa da ceros y
/// lo recuerda, y [`enviar`] no entrega nada: ni un *panic* ni bytes repetidos.
struct Semilla<'a> {
    ikm: Option<&'a [u8; 64]>,
    mal: bool,
}

impl<'a> Semilla<'a> {
    fn nueva(ikm: &'a [u8; 64]) -> Self {
        Self {
            ikm: Some(ikm),
            mal: false,
        }
    }

    /// Si ha dado sus bytes, y nada más.
    fn gastada(&self) -> bool {
        !self.mal && self.ikm.is_none()
    }
}

impl TryRng for Semilla<'_> {
    type Error = Infallible;

    fn try_next_u32(&mut self) -> Result<u32, Infallible> {
        self.mal = true;
        Ok(0)
    }

    fn try_next_u64(&mut self) -> Result<u64, Infallible> {
        self.mal = true;
        Ok(0)
    }

    fn try_fill_bytes(&mut self, destino: &mut [u8]) -> Result<(), Infallible> {
        if let (Some(ikm), Some(destino)) = (self.ikm.take(), destino.as_mut_array::<64>()) {
            *destino = *ikm;
        } else {
            destino.fill(0);
            self.mal = true;
        }
        Ok(())
    }
}

impl TryCryptoRng for Semilla<'_> {}

type ContextoS = AeadCtxS<ChaCha20Poly1305, HkdfSha256, XWingRejectNonContrib>;
type ContextoR = AeadCtxR<ChaCha20Poly1305, HkdfSha256, XWingRejectNonContrib>;

/// Lo que comparte quien envía con quien recibe, del lado de quien envía. El crate borra sus claves al soltarlo.
pub(super) struct Emisor(ContextoS);

/// Lo mismo, del lado de quien recibe.
pub(super) struct Receptor(ContextoR);

/// Un secreto nuevo para `para`, y la encapsulación con la que solo su dueño lo saca. `ikm_e` es todo el azar: con los mismos bytes
/// sale lo mismo, así que Kotlin da unos nuevos cada vez.
pub(super) fn enviar(
    para: &ClaveDestinatario,
    info: &[u8],
    ikm_e: &[u8; 64],
) -> Result<([u8; ENC], Emisor), Codigo> {
    let mut semilla = Semilla::nueva(ikm_e);
    // La clave ya está comprobada: el crate no tiene por qué fallar.
    let (enc, contexto): (_, ContextoS) =
        setup_sender_with_rng(&OpModeS::Base, &para.0, info, &mut semilla)
            .map_err(|_| Codigo::Interno)?;
    if !semilla.gastada() {
        return Err(Codigo::Interno);
    }
    Ok((enc.to_bytes().into(), Emisor(contexto)))
}

/// El secreto de `enc` para la clave `yo`. [`Codigo::NoEsParaTi`] si su X25519 es de orden pequeño; con otra `enc` cualquiera, o con
/// la de otra persona, sale un secreto que no abre nada.
pub(super) fn recibir(yo: &Privada, enc: &[u8; ENC], info: &[u8]) -> Result<Receptor, Codigo> {
    let enc = <XWingRejectNonContrib as Kem>::EncappedKey::from_bytes(enc)
        .map_err(|_| Codigo::NoEsParaTi)?;
    setup_receiver(&OpModeR::Base, &yo.0, &enc, info)
        .map(Receptor)
        .map_err(|_| Codigo::NoEsParaTi)
}

impl Emisor {
    /// Sella `buf` en su sitio y le pone la etiqueta detrás, en lo que ya tiene reservado ([`Codigo::Interno`] si no cabe).
    pub(super) fn sellar(&mut self, aad: &[u8], buf: &mut Vec<u8>) -> Result<(), Codigo> {
        if buf.capacity() - buf.len() < ETIQUETA {
            return Err(Codigo::Interno);
        }
        let etiqueta = self
            .0
            .seal_inout_detached(buf.as_mut_slice().into(), aad)
            .map_err(|_| Codigo::Interno)?;
        buf.extend_from_slice(&etiqueta.to_bytes());
        Ok(())
    }

    /// Una clave para otra cosa, que sale del mismo secreto.
    #[cfg_attr(not(test), expect(dead_code, reason = "parte 2: lo usa la tarea 2.12"))]
    pub(super) fn exportar(&self, para: &[u8], clave: &mut [u8; 32]) -> Result<(), Codigo> {
        self.0.export(para, clave).map_err(|_| Codigo::Interno)
    }
}

impl Receptor {
    /// Abre `sellado` en su sitio y da lo que llevaba dentro. [`Codigo::NoEsParaTi`] si no autentica o no llega a una etiqueta.
    pub(super) fn abrir<'b>(
        &mut self,
        aad: &[u8],
        sellado: &'b mut [u8],
    ) -> Result<&'b mut [u8], Codigo> {
        let (texto, etiqueta) = sellado
            .split_last_chunk_mut::<ETIQUETA>()
            .ok_or(Codigo::NoEsParaTi)?;
        let etiqueta = AeadTag::from_bytes(etiqueta).map_err(|_| Codigo::Interno)?;
        self.0
            .open_inout_detached((&mut *texto).into(), aad, &etiqueta)
            .map_err(|_| Codigo::NoEsParaTi)?;
        Ok(texto)
    }

    /// La de [`Emisor::exportar`].
    #[cfg_attr(not(test), expect(dead_code, reason = "parte 2: lo usa la tarea 2.12"))]
    pub(super) fn exportar(&self, para: &[u8], clave: &mut [u8; 32]) -> Result<(), Codigo> {
        self.0.export(para, clave).map_err(|_| Codigo::Interno)
    }
}

#[cfg(test)]
mod tests {
    use rand_core::Rng;

    use super::*;

    /// R17-2: los 64 bytes, una vez y enteros. Con otra cantidad, otra vez o en números, ceros y [`Codigo::Interno`].
    #[test]
    fn la_semilla_se_da_una_vez() {
        let ikm = core::array::from_fn(|i| u8::try_from(i).expect("cabe") + 1);
        let mut s = Semilla::nueva(&ikm);
        assert!(!s.gastada(), "sin usar tampoco vale");
        let mut da = [0xff; 64];
        s.fill_bytes(&mut da);
        assert!(da == ikm && s.gastada());
        s.fill_bytes(&mut da);
        assert!(da == [0; 64] && !s.gastada(), "la segunda vez");
        for n in [0, 1, 32, 63, 65, 128] {
            let mut s = Semilla::nueva(&ikm);
            let mut da = vec![0xff; n];
            s.fill_bytes(&mut da);
            assert!(da.iter().all(|&b| b == 0) && !s.gastada(), "{n}");
        }
        for pide in [
            |s: &mut Semilla<'_>| u64::from(s.next_u32()),
            |s: &mut Semilla<'_>| s.next_u64(),
        ] {
            let mut s = Semilla::nueva(&ikm);
            assert_eq!(pide(&mut s), 0);
            s.fill_bytes(&mut da);
            assert!(!s.gastada());
        }
    }

    #[test]
    fn sellar_no_reserva() {
        let yo = Privada::de(&[7; 32]).expect("vale");
        let para = ClaveDestinatario::leer(&yo.publica()).expect("vale");
        let (_, mut emisor) = enviar(&para, b"", &[1; 64]).expect("cifra");
        let mut buf = Vec::with_capacity(ETIQUETA);
        buf.push(1);
        assert_eq!(emisor.sellar(b"", &mut buf), Err(Codigo::Interno));
        assert_eq!(buf, [1]);
    }
}
