// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! AEAD y la cascada (3.0, parte 1, tarea 1.4), sobre `aes-gcm`, `chacha20poly1305`, `serpent`, `camellia` y
//! la copia de `twofish` con tablas (`terceros/twofish-tablas`). Los mismos bytes que `aead` de `crypto/Crypto.kt` de `v2.1.2` (el oráculo).

use aes_gcm::AesGcm;
use aes_gcm::aead::consts::{U12, U16};
use aes_gcm::aead::{AeadCore, AeadInOut, KeyInit, Nonce, Tag};
use aes_gcm::aes::Aes256;
use aes_gcm::aes::cipher::{BlockCipherEncrypt, BlockSizeUser};
use camellia::Camellia256;
use chacha20poly1305::ChaCha20Poly1305;
use serpent::Serpent;
use twofish_tablas::Twofish;
use zeroize::Zeroizing;

use crate::error::Codigo;
use crate::prim::reservar;
use crate::prim::resumen::hkdf_sha256;

/// Los cifrados autenticados del puente: los `id` de `Aead` en `crypto/Crypto.kt:42-49`, que la cabecera guarda. Los
/// valores no cambian.
#[repr(i32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum Alg {
    /// AES-256-GCM (NIST SP 800-38D).
    Aes256Gcm = 1,
    /// ChaCha20-Poly1305 (RFC 8439).
    ChaCha20Poly1305 = 2,
    /// Twofish-256 en GCM.
    Twofish256Gcm = 3,
    /// Serpent-256 en GCM (el `SerpentEngine` de Bouncy Castle, no `TnepresEngine`).
    Serpent256Gcm = 4,
    /// Camellia-256 en GCM.
    Camellia256Gcm = 5,
    /// AES-256-GCM, Twofish-256-GCM y Serpent-256-GCM, cada capa con su clave (HKDF-SHA256).
    Cascada = 6,
}

impl Alg {
    /// El cifrado de un valor del puente; otro valor es [`Codigo::ArgumentoInvalido`].
    pub(crate) fn de(valor: i32) -> Result<Self, Codigo> {
        Ok(match valor {
            1 => Self::Aes256Gcm,
            2 => Self::ChaCha20Poly1305,
            3 => Self::Twofish256Gcm,
            4 => Self::Serpent256Gcm,
            5 => Self::Camellia256Gcm,
            6 => Self::Cascada,
            _ => return Err(Codigo::ArgumentoInvalido),
        })
    }

    /// Su byte en una cabecera (el `id` de `Aead`), el inverso de [`Alg::de`].
    pub(crate) const fn id(self) -> u8 {
        self as u8
    }

    /// Lo que miden todas sus etiquetas (`Aead.overhead`): lo que crece lo cifrado.
    pub(crate) fn etiquetas(self) -> usize {
        self.capas().len() * ETIQUETA
    }

    /// Sus capas: una con la clave tal cual, o las tres de la cascada.
    fn capas(self) -> &'static [Capa] {
        match self {
            Self::Aes256Gcm => &[(Self::Aes256Gcm, None)],
            Self::ChaCha20Poly1305 => &[(Self::ChaCha20Poly1305, None)],
            Self::Twofish256Gcm => &[(Self::Twofish256Gcm, None)],
            Self::Serpent256Gcm => &[(Self::Serpent256Gcm, None)],
            Self::Camellia256Gcm => &[(Self::Camellia256Gcm, None)],
            Self::Cascada => &CASCADA,
        }
    }
}

/// Los bytes de una etiqueta (128 bits, como `TAG_BYTES` de `crypto/Crypto.kt`).
pub(crate) const ETIQUETA: usize = 16;

/// Una capa: el cifrado y, en la cascada, la `info` de HKDF con que se deriva su clave (`None`: la clave tal cual).
type Capa = (Alg, Option<&'static [u8]>);

/// Las capas de la cascada en el orden de cifrar (`crypto/Crypto.kt:332-339` de `v2.1.2`): HKDF-SHA256 de la clave,
/// sin sal, con estas `info`. Al descifrar, al revés. El mismo *nonce* vale en las tres porque cada una tiene su clave.
const CASCADA: [Capa; 3] = [
    (Alg::Aes256Gcm, Some(b"seguridad-cascade-AES_256_GCM")),
    (
        Alg::Twofish256Gcm,
        Some(b"seguridad-cascade-TWOFISH_256_GCM"),
    ),
    (
        Alg::Serpent256Gcm,
        Some(b"seguridad-cascade-SERPENT_256_GCM"),
    ),
];

/// GCM con *nonce* de 96 bits y etiqueta de 128 sobre un cifrado de bloque de 128 bits. Se construye desde el cifrado
/// (`AesGcm::from`) porque `serpent` 0.6.0 declara una clave de 16 bytes y `new_from_slice` de `AesGcm` no acepta 32.
/// La clave expandida del cifrado y la subclave H de GHASH se borran al soltarse (`zeroize` de `aes-gcm`, que llega a
/// `aes`, `ghash` y `polyval`, y el de `twofish`, `serpent` y `camellia`). Límite con nombre (R-23): eso es el objeto que
/// se suelta. Al construirlo y moverlo quedan en la pila copias de la clave de cifrado que ningún `Drop` borra (medido con
/// AES, `ChaCha20`, Serpent y la Cascada); la parte 3 tiene que borrarlas (I-5).
fn gcm<C>(clave: &[u8; 32]) -> Result<AesGcm<C, U12>, Codigo>
where
    C: BlockCipherEncrypt + BlockSizeUser<BlockSize = U16> + KeyInit,
{
    C::new_from_slice(clave)
        .map(AesGcm::from)
        .map_err(|_| Codigo::Interno)
}

/// Una capa sobre `buf`, en su sitio. Al cifrar, la etiqueta se añade dentro de la capacidad que ya tiene `buf` (nunca
/// se realoja: si no cabe, [`Codigo::Interno`]). Al descifrar, la etiqueta se comprueba **antes** de descifrar
/// (`aes-gcm` 0.11.1, `src/lib.rs:296-307`; `chacha20poly1305` 0.11.0, `src/cipher.rs:84-97`), así que una etiqueta
/// que no autentica da [`Codigo::Autenticacion`] con `buf` sin tocar; si autentica, `buf` se corta al texto en claro.
fn capa<A>(
    cifrado: &A,
    cifrar: bool,
    nonce: &[u8; 12],
    aad: &[u8],
    buf: &mut Vec<u8>,
) -> Result<(), Codigo>
where
    A: AeadInOut + AeadCore<NonceSize = U12, TagSize = U16>,
{
    let nonce = Nonce::<A>::from(*nonce);
    if cifrar {
        if buf.capacity() - buf.len() < ETIQUETA {
            return Err(Codigo::Interno);
        }
        let etiqueta = cifrado
            .encrypt_inout_detached(&nonce, aad, buf.as_mut_slice().into())
            .map_err(|_| Codigo::Interno)?;
        buf.extend_from_slice(&etiqueta);
    } else {
        let n = buf
            .len()
            .checked_sub(ETIQUETA)
            .ok_or(Codigo::Autenticacion)?;
        let (texto, etiqueta) = buf.split_at_mut(n);
        let etiqueta = Tag::<A>::try_from(&*etiqueta).map_err(|_| Codigo::Interno)?;
        cifrado
            .decrypt_inout_detached(&nonce, aad, texto.into(), &etiqueta)
            .map_err(|_| Codigo::Autenticacion)?;
        buf.truncate(n);
    }
    Ok(())
}

/// Una capa de `alg` (que no es la cascada) con `clave`.
fn una_capa(
    alg: Alg,
    cifrar: bool,
    clave: &[u8; 32],
    nonce: &[u8; 12],
    aad: &[u8],
    buf: &mut Vec<u8>,
) -> Result<(), Codigo> {
    match alg {
        Alg::Aes256Gcm => capa(&gcm::<Aes256>(clave)?, cifrar, nonce, aad, buf),
        Alg::ChaCha20Poly1305 => {
            let cifrado = ChaCha20Poly1305::new_from_slice(clave).map_err(|_| Codigo::Interno)?;
            capa(&cifrado, cifrar, nonce, aad, buf)
        }
        Alg::Twofish256Gcm => capa(&gcm::<Twofish>(clave)?, cifrar, nonce, aad, buf),
        Alg::Serpent256Gcm => capa(&gcm::<Serpent>(clave)?, cifrar, nonce, aad, buf),
        Alg::Camellia256Gcm => capa(&gcm::<Camellia256>(clave)?, cifrar, nonce, aad, buf),
        Alg::Cascada => Err(Codigo::Interno),
    }
}

/// `capas` sobre `buf` en el orden dado, cada una con su clave: la de HKDF si tiene `info`, que se pone a cero al
/// terminar la capa (también si falla), o `clave` tal cual.
fn en_orden<'a>(
    capas: impl Iterator<Item = &'a Capa>,
    cifrar: bool,
    clave: &[u8; 32],
    nonce: &[u8; 12],
    aad: &[u8],
    buf: &mut Vec<u8>,
) -> Result<(), Codigo> {
    for &(alg, info) in capas {
        match info {
            None => una_capa(alg, cifrar, clave, nonce, aad, buf)?,
            Some(info) => {
                let mut de_capa = Zeroizing::new([0u8; 32]);
                hkdf_sha256(clave, None, info, &mut de_capa[..])?;
                una_capa(alg, cifrar, &de_capa, nonce, aad, buf)?;
            }
        }
    }
    Ok(())
}

/// Una capa con su clave ya expandida.
#[expect(
    clippy::large_enum_variant,
    reason = "vive en el `Vec` de `Preparado`, tres como mucho; una caja por variante sería una reserva que aborta"
)]
enum Listo {
    Aes(AesGcm<Aes256, U12>),
    ChaCha(ChaCha20Poly1305),
    Twofish(AesGcm<Twofish, U12>),
    Serpent(AesGcm<Serpent, U12>),
    Camellia(AesGcm<Camellia256, U12>),
}

impl Listo {
    /// `alg` (que no es la cascada) con `clave`.
    fn nuevo(alg: Alg, clave: &[u8; 32]) -> Result<Self, Codigo> {
        Ok(match alg {
            Alg::Aes256Gcm => Self::Aes(gcm(clave)?),
            Alg::ChaCha20Poly1305 => {
                Self::ChaCha(ChaCha20Poly1305::new_from_slice(clave).map_err(|_| Codigo::Interno)?)
            }
            Alg::Twofish256Gcm => Self::Twofish(gcm(clave)?),
            Alg::Serpent256Gcm => Self::Serpent(gcm(clave)?),
            Alg::Camellia256Gcm => Self::Camellia(gcm(clave)?),
            Alg::Cascada => return Err(Codigo::Interno),
        })
    }

    /// [`capa`] con este cifrado.
    fn pasar(
        &self,
        cifrar: bool,
        nonce: &[u8; 12],
        aad: &[u8],
        buf: &mut Vec<u8>,
    ) -> Result<(), Codigo> {
        match self {
            Self::Aes(c) => capa(c, cifrar, nonce, aad, buf),
            Self::ChaCha(c) => capa(c, cifrar, nonce, aad, buf),
            Self::Twofish(c) => capa(c, cifrar, nonce, aad, buf),
            Self::Serpent(c) => capa(c, cifrar, nonce, aad, buf),
            Self::Camellia(c) => capa(c, cifrar, nonce, aad, buf),
        }
    }
}

/// Un [`Alg`] con las claves de todas sus capas ya expandidas, para muchos mensajes con la misma clave (los registros de un
/// archivo): los mismos bytes que [`sellar_en_sitio`] y [`abrir_en_sitio`], sin expandirlas cada vez. No guarda la clave
/// de la que salen. Al soltarse, cada cifrado borra las suyas, y el asignador, el bloque entero; el límite R-23 de
/// [`gcm`] (las copias de la pila al construirlo) vale también aquí.
pub(crate) struct Preparado {
    capas: Vec<Listo>,
}

impl Preparado {
    /// Expande las claves: una sola reserva, con [`reservar`].
    pub(crate) fn nuevo(alg: Alg, clave: &[u8; 32]) -> Result<Self, Codigo> {
        let mut capas = Vec::new();
        reservar(&mut capas, alg.capas().len())?;
        for &(alg, info) in alg.capas() {
            capas.push(match info {
                None => Listo::nuevo(alg, clave)?,
                Some(info) => {
                    let mut de_capa = Zeroizing::new([0u8; 32]);
                    hkdf_sha256(clave, None, info, &mut de_capa[..])?;
                    Listo::nuevo(alg, &de_capa)?
                }
            });
        }
        Ok(Self { capas })
    }

    /// Los bytes de su bloque, para ver en un test que se borran.
    #[cfg(test)]
    pub(crate) fn ocupa(&self) -> usize {
        size_of_val(&self.capas[..])
    }

    /// [`sellar_en_sitio`]: `buf` trae sitio para las etiquetas ([`Alg::etiquetas`]).
    pub(crate) fn sellar_en(
        &self,
        nonce: &[u8; 12],
        aad: &[u8],
        buf: &mut Vec<u8>,
    ) -> Result<(), Codigo> {
        self.capas
            .iter()
            .try_for_each(|c| c.pasar(true, nonce, aad, buf))
    }

    /// [`abrir_en_sitio`]: una etiqueta que no autentica es [`Codigo::Autenticacion`], y `buf` se queda sin texto en claro.
    pub(crate) fn abrir_en(
        &self,
        nonce: &[u8; 12],
        aad: &[u8],
        buf: &mut Vec<u8>,
    ) -> Result<(), Codigo> {
        self.capas
            .iter()
            .rev()
            .try_for_each(|c| c.pasar(false, nonce, aad, buf))
    }
}

/// Sella `buf` en su sitio, capa a capa en el orden de `capas`. `buf` ya tiene la capacidad de todas las etiquetas.
fn sellar_en(
    capas: &[Capa],
    clave: &[u8; 32],
    nonce: &[u8; 12],
    aad: &[u8],
    buf: &mut Vec<u8>,
) -> Result<(), Codigo> {
    en_orden(capas.iter(), true, clave, nonce, aad, buf)
}

/// Abre `buf` en su sitio, capa a capa en el orden inverso de `capas`. Si una capa no autentica, `buf` se queda con lo
/// que esa capa recibió: el cifrado de las capas interiores, nunca texto en claro.
fn abrir_en(
    capas: &[Capa],
    clave: &[u8; 32],
    nonce: &[u8; 12],
    aad: &[u8],
    buf: &mut Vec<u8>,
) -> Result<(), Codigo> {
    en_orden(capas.iter().rev(), false, clave, nonce, aad, buf)
}

/// Sella `buf` en su sitio con `alg`: queda el cifrado seguido de sus etiquetas. `buf` tiene que traer sitio para ellas
/// ([`Alg::etiquetas`]); si no, [`Codigo::Interno`]. Si falla, lo que quede en `buf` lo borra su dueño.
pub(crate) fn sellar_en_sitio(
    alg: Alg,
    clave: &[u8; 32],
    nonce: &[u8; 12],
    aad: &[u8],
    buf: &mut Vec<u8>,
) -> Result<(), Codigo> {
    sellar_en(alg.capas(), clave, nonce, aad, buf)
}

/// Abre `buf` en su sitio con `alg`: queda el texto en claro. Una etiqueta que no autentica, o un `buf` más corto que
/// sus etiquetas, es [`Codigo::Autenticacion`], y `buf` se queda sin texto en claro.
pub(crate) fn abrir_en_sitio(
    alg: Alg,
    clave: &[u8; 32],
    nonce: &[u8; 12],
    aad: &[u8],
    buf: &mut Vec<u8>,
) -> Result<(), Codigo> {
    abrir_en(alg.capas(), clave, nonce, aad, buf)
}

/// Cifra `datos` con `alg`: da el cifrado seguido de la etiqueta (en la cascada, de las tres, la de Serpent al final).
/// Una sola reserva con [`reservar`] (los datos y todas las etiquetas; [`Codigo::SinMemoria`] si no cabe); cada capa
/// cifra en ese búfer, así que no hay resultados intermedios sueltos. Si algo falla, el búfer (con los datos) se pone a
/// cero al soltarse.
pub(crate) fn sellar(
    alg: Alg,
    clave: &[u8; 32],
    nonce: &[u8; 12],
    aad: &[u8],
    datos: &[u8],
) -> Result<Vec<u8>, Codigo> {
    let total = datos
        .len()
        .checked_add(alg.etiquetas())
        .ok_or(Codigo::SinMemoria)?;
    let mut buf = Zeroizing::new(Vec::new());
    reservar(&mut buf, total)?;
    buf.extend_from_slice(datos);
    sellar_en_sitio(alg, clave, nonce, aad, &mut buf)?;
    Ok(core::mem::take(&mut *buf))
}

/// Descifra `sellado` (el cifrado seguido de la etiqueta) con `alg`. Una sola reserva, del tamaño de `sellado`; cada
/// capa descifra en ese búfer. Una etiqueta que no autentica, o un `sellado` más corto que sus etiquetas, es
/// [`Codigo::Autenticacion`], y el búfer, que no tiene texto en claro, se pone a cero al soltarse.
pub(crate) fn abrir(
    alg: Alg,
    clave: &[u8; 32],
    nonce: &[u8; 12],
    aad: &[u8],
    sellado: &[u8],
) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    if sellado.len() < alg.etiquetas() {
        return Err(Codigo::Autenticacion);
    }
    let mut buf = Zeroizing::new(Vec::new());
    reservar(&mut buf, sellado.len())?;
    buf.extend_from_slice(sellado);
    abrir_en_sitio(alg, clave, nonce, aad, &mut buf)?;
    Ok(buf)
}

#[cfg(test)]
mod tests {
    use super::{Alg, CASCADA, Capa, Preparado, abrir, abrir_en, sellar, sellar_en};
    use crate::error::Codigo;
    use crate::prim::autoprueba::largo;
    use crate::prim::fallos;
    use crate::prim::hex as h;
    use aes_gcm::aes::cipher::{Block, BlockCipherDecrypt, BlockCipherEncrypt, KeyInit};
    use camellia::Camellia256;
    use serpent::Serpent;
    use twofish_tablas::Twofish;

    const TODOS: [Alg; 6] = [
        Alg::Aes256Gcm,
        Alg::ChaCha20Poly1305,
        Alg::Twofish256Gcm,
        Alg::Serpent256Gcm,
        Alg::Camellia256Gcm,
        Alg::Cascada,
    ];

    fn clave(texto: &str) -> [u8; 32] {
        h(texto).try_into().unwrap_or([0; 32])
    }

    fn nonce(texto: &str) -> [u8; 12] {
        h(texto).try_into().unwrap_or([0; 12])
    }

    fn abierto(r: Result<zeroize::Zeroizing<Vec<u8>>, Codigo>) -> Result<Vec<u8>, Codigo> {
        r.map(|v| v.to_vec())
    }

    /// `(i·a + b) mod 256` para `i` en `0..n`: las entradas de `SerpentVectoresTest` (Kotlin).
    fn patron(n: usize, a: usize, b: usize) -> Vec<u8> {
        (0..n)
            .map(|i| u8::try_from((i * a + b) % 256).unwrap_or(0))
            .collect()
    }

    /// Clave, *nonce*, AAD, datos y el cifrado seguido de la etiqueta, en hex.
    type Vector = (Vec<u8>, Vec<u8>, Vec<u8>, Vec<u8>, &'static str);

    /// Paso 1, la puerta: Serpent-256-GCM da lo mismo que `GCMBlockCipher` con `SerpentEngine` de Bouncy Castle 1.86
    /// (`blockGcm` del oráculo). Las entradas y los resultados son los de `SerpentVectoresTest`, que los fija en Kotlin
    /// contra Bouncy Castle; aquí se copian. Vacío, solo AAD, un bloque, un bloque y un byte, y varios bloques con AAD.
    #[test]
    fn serpent_como_bouncy_castle() {
        let casos: [Vector; 5] = [
            (
                patron(32, 1, 0),
                patron(12, 1, 0x40),
                vec![],
                vec![],
                "4c3fa218d85582d0309618a2ce2ccc0a",
            ),
            (
                patron(32, 3, 7),
                patron(12, 5, 1),
                patron(20, 7, 2),
                vec![],
                "e94530c2378c7575a1d8f38f8069b229",
            ),
            (
                patron(32, 11, 13),
                patron(12, 3, 9),
                vec![],
                patron(16, 17, 5),
                "273019549c9059ff79d0b71bb3f649ead9fdd6f133e21464e4f77f05967fc5aa",
            ),
            (
                patron(32, 29, 31),
                patron(12, 7, 3),
                patron(13, 19, 1),
                patron(17, 23, 11),
                "4021568d15129cea872954a60911786d777e8a588b6c9c2101038d7dfccb52abb5",
            ),
            (
                patron(32, 37, 41),
                patron(12, 9, 2),
                patron(33, 43, 47),
                patron(100, 53, 59),
                "1da50a88fde85a0e29cd315d054243b6482317d341b0f089b0fcbe4ce01501a04669bc49869c549d847fd5f53860a0451629a3342cc1\
                 ead484596bd0e896af2f016709e649e11403b0cb62fd31e63acba9b24cb7823c82fd1973077bc2549e4b66d4f207c374ac28daf420c6f2\
                 0c13365c75359a",
            ),
        ];
        for (i, (cl, nc, aad, datos, esperado)) in casos.iter().enumerate() {
            let cl: [u8; 32] = cl.clone().try_into().unwrap_or([0; 32]);
            let nc: [u8; 12] = nc.clone().try_into().unwrap_or([0; 12]);
            let sellado = sellar(Alg::Serpent256Gcm, &cl, &nc, aad, datos);
            assert_eq!(sellado, Ok(h(esperado)), "Serpent, caso {i}");
            assert_eq!(
                abierto(abrir(Alg::Serpent256Gcm, &cl, &nc, aad, &h(esperado))),
                Ok(datos.clone()),
                "Serpent, caso {i}, al abrir"
            );
        }
    }

    /// m-3 de la revisión de la 1.4: un vector ECB oficial por cifrado de bloque, sobre el crate que va en la `.so`
    /// (el de Twofish, la copia con tablas), para no depender solo del oráculo al subir de versión. Los tres se comprobaron aparte: Twofish y Serpent con
    /// `TwofishEngine` y `SerpentEngine` de Bouncy Castle 1.86, y Camellia con `cryptography` (Python).
    /// - Twofish-256: `ecb_tbl.txt` del envío de Twofish a AES (Schneier et al.), I=1: clave y texto a cero.
    /// - Serpent-256: NESSIE, Set 1, vector 0: clave 80 00…00, texto a cero.
    /// - Camellia-256: RFC 3713, apéndice A (el ejemplo de 256 bits).
    #[test]
    fn ecb_vectores_oficiales() {
        fn ida_y_vuelta<C: BlockCipherEncrypt + BlockCipherDecrypt + KeyInit>(
            clave: &str,
            texto: &str,
            esperado: &str,
        ) -> (Vec<u8>, Vec<u8>) {
            let c =
                C::new_from_slice(&h(clave)).unwrap_or_else(|_| unreachable!("clave de 32 bytes"));
            let mut bloque = Block::<C>::try_from(&h(texto)[..]).unwrap_or_default();
            c.encrypt_block(&mut bloque);
            let cifrado = bloque.to_vec();
            let mut vuelta = Block::<C>::try_from(&h(esperado)[..]).unwrap_or_default();
            c.decrypt_block(&mut vuelta);
            (cifrado, vuelta.to_vec())
        }
        let ceros = "00000000000000000000000000000000";
        let (c, d) =
            ida_y_vuelta::<Twofish>(&ceros.repeat(2), ceros, "57ff739d4dc92c1bd7fc01700cc8216f");
        assert_eq!(
            (c, d),
            (h("57ff739d4dc92c1bd7fc01700cc8216f"), h(ceros)),
            "Twofish"
        );
        let clave = format!("80{}", "00".repeat(31));
        let (c, d) = ida_y_vuelta::<Serpent>(&clave, ceros, "a223aa1288463c0e2be38ebd825616c0");
        assert_eq!(
            (c, d),
            (h("a223aa1288463c0e2be38ebd825616c0"), h(ceros)),
            "Serpent"
        );
        let texto = "0123456789abcdeffedcba9876543210";
        let (c, d) = ida_y_vuelta::<Camellia256>(
            "0123456789abcdeffedcba987654321000112233445566778899aabbccddeeff",
            texto,
            "9acc237dff16d76c20ef7c919e3a7509",
        );
        assert_eq!(
            (c, d),
            (h("9acc237dff16d76c20ef7c919e3a7509"), h(texto)),
            "Camellia"
        );
    }

    /// NIST CAVP, `gcmEncryptExtIV256.rsp` (`Keylen` 256, `IVlen` 96, `PTlen` 256, `AADlen` 128, `Taglen` 128): los tres
    /// primeros casos con AAD y texto. Copiados de `tests/aes256gcm.rs` de `aes-gcm` 0.11.1, que los toma de ese
    /// archivo, y comprobados aparte con `AESGCM` de `cryptography` (Python).
    #[test]
    fn aes_256_gcm_nist() {
        for (cl, nc, aad, datos, cifrado, etiqueta) in [
            (
                "37ccdba1d929d6436c16bba5b5ff34deec88ed7df3d15d0f4ddf80c0c731ee1f",
                "5c1b21c8998ed6299006d3f9",
                "22ed235946235a85a45bc5fad7140bfa",
                "ad4260e3cdc76bcc10c7b2c06b80b3be948258e5ef20c508a81f51e96a518388",
                "3b335f8b08d33ccdcad228a74700f1007542a4d1e7fc1ebe3f447fe71af29816",
                "1fbf49cc46f458bf6e88f6370975e6d4",
            ),
            (
                "2c11470e6f136bec73351619288f819fb2bbba451857aadfb78384074612778a",
                "4e6cc2bcc15a46d51e88958d",
                "05d29369922fdac1a7b37f07953fe175",
                "3b3186a02475f536d80d8bd326ecc8b33dd04f66f8ba1d20917952410b05c2ed",
                "6380945a08977e87b294b9e412a26aebeeb8960c512439bac36636763cd91c0c",
                "1029a3c4be1d90123c1b404513efde53",
            ),
            (
                "df25ea377c784d743846555a10cfaa044936535649e94da21811bad9cea957b5",
                "35f5f8e950c1f57ad3dfb1fa",
                "28eb4677110ccb6edc8d2013dc8f46ec",
                "98941a807ac8f16eef0b3d3c7bbdfd55d01736c5b3360d92b4358a5a8919380b",
                "24a07532e981aaf3106eab8dfbb2d2078342e2eaee027e148f06aca68f6a1c50",
                "131373ed4a0e3f584ae978d42daa6f3a",
            ),
        ] {
            let mut esperado = h(cifrado);
            esperado.extend(h(etiqueta));
            let (cl, nc, aad, datos) = (clave(cl), nonce(nc), h(aad), h(datos));
            assert_eq!(
                sellar(Alg::Aes256Gcm, &cl, &nc, &aad, &datos),
                Ok(esperado.clone())
            );
            assert_eq!(
                abierto(abrir(Alg::Aes256Gcm, &cl, &nc, &aad, &esperado)),
                Ok(datos)
            );
        }
    }

    /// RFC 8439, §2.8.2 (también en `tests/lib.rs` de `chacha20poly1305` 0.11.0; comprobado aparte con
    /// `ChaCha20Poly1305` de `cryptography`).
    #[test]
    fn chacha20_poly1305_rfc_8439() {
        let cl: [u8; 32] = core::array::from_fn(|i| 0x80 + u8::try_from(i).unwrap_or(0));
        let nc = nonce("070000004041424344454647");
        let aad = h("50515253c0c1c2c3c4c5c6c7");
        let datos = b"Ladies and Gentlemen of the class of '99: If I could offer you only one tip for the future, sunscreen would be it.";
        let esperado = h(
            "d31a8d34648e60db7b86afbc53ef7ec2a4aded51296e08fea9e2b5a736ee62d63dbea45e8ca9671282fafb69da92728b\
             1a71de0a9e060b2905d6a5b67ecd3b3692ddbd7f2d778b8c9803aee328091b58fab324e4fad675945585808b4831d7bc\
             3ff4def08e4b7a9de576d26586cec64b6116\
             1ae10b594f09e26a7e902ecbd0600691",
        );
        assert_eq!(
            sellar(Alg::ChaCha20Poly1305, &cl, &nc, &aad, datos),
            Ok(esperado.clone())
        );
        assert_eq!(
            abierto(abrir(Alg::ChaCha20Poly1305, &cl, &nc, &aad, &esperado)),
            Ok(datos.to_vec())
        );
    }

    /// R8-14 (I-1 de la revisión de la 1.8): una entrada de 4 099 bytes por cifrado, en los dos sentidos, para que corra el
    /// código por lotes de cada *backend*, distinto del de un bloque: el SHA-256 de lo sellado seguido de la última
    /// etiqueta. Los valores son los del código de la v2.1.2 (`VectoresLargosTest`, en Kotlin) y se comprobaron aparte con
    /// libgcrypt 1.10.3, los seis, y con `cryptography` (OpenSSL), AES y `ChaCha20`.
    #[test]
    fn vectores_largos() {
        for (alg, esperado) in [
            (
                Alg::Aes256Gcm,
                "bf025fdb0e779789fc07102c9cf25f9710f510271aaa95cc2c2325faac6a98acafb1fcad3f18935de52ea6dca8bd2991",
            ),
            (
                Alg::ChaCha20Poly1305,
                "4547db6a1c8f09432e9e4e12fe3f181c77b3d23da4e5d4934bb9ae3d5ec18f6af86328ada4743b802db24b67ad1904aa",
            ),
            (
                Alg::Twofish256Gcm,
                "cf1ce1758d8e2b3326f5b849ca22dafd3295012dd4a0b303ef79a81be72ffef96a74a5733561f4f796cc61b2ca8d5a0b",
            ),
            (
                Alg::Serpent256Gcm,
                "ef10505c3cd96dde6e5389fe952fb3eff2022b2d1034f18fd9e41d9ad0e9284443991579d9bf7733e0afe7babf4065ed",
            ),
            (
                Alg::Camellia256Gcm,
                "98a0271623ce0a84893c44e2ac587141f58176fb0d03a9495ecfad1ad612f0e3d7ca8516e589471aad9df9ec1354a92c",
            ),
            (
                Alg::Cascada,
                "8fc611699b6aa57fa4b8bf063518e9894f5398a0bfd4d902a030d67a0835dbb44a28b825a1bbd9ebdfac9537b2a5a6f9",
            ),
        ] {
            assert_eq!(largo(alg), Ok(h(esperado)), "{alg:?}");
        }
    }

    #[test]
    fn los_valores_del_puente() {
        for (valor, alg) in (1..=6).zip(TODOS) {
            assert_eq!(Alg::de(valor), Ok(alg));
            assert_eq!(alg as i32, valor);
        }
        for valor in [0, 7, -1, i32::MAX, i32::MIN] {
            assert_eq!(Alg::de(valor), Err(Codigo::ArgumentoInvalido));
        }
    }

    /// Un bit cambiado en el cifrado, en la AAD o en la etiqueta: `Autenticacion`, en las seis variantes (en la
    /// cascada, en cada capa: el primer byte cae en el cifrado y los últimos 48, en las tres etiquetas).
    #[test]
    fn etiqueta_mala_no_da_texto() {
        let cl = [7u8; 32];
        let nc = [9u8; 12];
        let aad = b"cabecera".to_vec();
        let datos = patron(70, 5, 3);
        for alg in TODOS {
            let sellado = sellar(alg, &cl, &nc, &aad, &datos).unwrap_or_default();
            assert_eq!(
                abierto(abrir(alg, &cl, &nc, &aad, &sellado)),
                Ok(datos.clone()),
                "{alg:?}"
            );
            for i in 0..sellado.len() {
                let mut malo = sellado.clone();
                malo[i] ^= 1 << (i % 8);
                assert_eq!(
                    abierto(abrir(alg, &cl, &nc, &aad, &malo)),
                    Err(Codigo::Autenticacion),
                    "{alg:?}, byte {i}"
                );
            }
            for i in 0..aad.len() {
                let mut mala = aad.clone();
                mala[i] ^= 0x80;
                assert_eq!(
                    abierto(abrir(alg, &cl, &nc, &mala, &sellado)),
                    Err(Codigo::Autenticacion),
                    "{alg:?}, AAD {i}"
                );
            }
            let mut clave_mala = cl;
            clave_mala[31] ^= 1;
            assert_eq!(
                abierto(abrir(alg, &clave_mala, &nc, &aad, &sellado)),
                Err(Codigo::Autenticacion),
                "{alg:?}, otra clave"
            );
            let mut nonce_malo = nc;
            nonce_malo[0] ^= 1;
            assert_eq!(
                abierto(abrir(alg, &cl, &nonce_malo, &aad, &sellado)),
                Err(Codigo::Autenticacion),
                "{alg:?}, otro nonce"
            );
        }
    }

    /// Cifrados de 0 a 15 bytes (en la cascada, de 0 a 47): `Autenticacion`, nunca `ArgumentoInvalido` ni un *panic*.
    #[test]
    fn cifrado_truncado() {
        let cl = [1u8; 32];
        let nc = [2u8; 12];
        for alg in TODOS {
            let minimo = if alg == Alg::Cascada { 48 } else { 16 };
            let sellado = sellar(alg, &cl, &nc, b"", b"").unwrap_or_default();
            assert_eq!(sellado.len(), minimo, "{alg:?}");
            for largo in 0..minimo {
                assert_eq!(
                    abierto(abrir(alg, &cl, &nc, b"", &sellado[..largo])),
                    Err(Codigo::Autenticacion),
                    "{alg:?}, {largo} bytes"
                );
                assert_eq!(
                    abierto(abrir(alg, &cl, &nc, b"", &vec![0u8; largo])),
                    Err(Codigo::Autenticacion),
                    "{alg:?}, {largo} ceros"
                );
            }
        }
    }

    /// Cada reserva de `sellar` y de `abrir` (una: la salida) da `SinMemoria` si no cabe.
    #[test]
    fn sin_memoria() {
        let cl = [3u8; 32];
        let nc = [4u8; 12];
        for alg in TODOS {
            let sellado = sellar(alg, &cl, &nc, b"a", b"datos").unwrap_or_default();
            fallos::fallar_la(1);
            assert_eq!(
                sellar(alg, &cl, &nc, b"a", b"datos"),
                Err(Codigo::SinMemoria),
                "{alg:?}"
            );
            fallos::fallar_la(1);
            assert_eq!(
                abierto(abrir(alg, &cl, &nc, b"a", &sellado)),
                Err(Codigo::SinMemoria),
                "{alg:?}"
            );
            fallos::fallar_la(2);
            assert_eq!(
                abierto(abrir(alg, &cl, &nc, b"a", &sellado)),
                Ok(b"datos".to_vec()),
                "{alg:?}: una sola reserva"
            );
            fallos::fallar_la(0);
        }
    }

    /// Las capas de la cascada son independientes: abrirla con las capas en otro orden (o sellarla en otro orden y
    /// abrirla bien) falla. Y la cascada es exactamente las tres capas, cada una con su clave de HKDF.
    #[test]
    fn cascada_capas_independientes() {
        let cl = [5u8; 32];
        let nc = [6u8; 12];
        let datos = patron(40, 3, 1);
        let sellado = sellar(Alg::Cascada, &cl, &nc, b"x", &datos).unwrap_or_default();
        let [aes, tw, se] = CASCADA;
        for orden in [
            [aes, se, tw],
            [tw, aes, se],
            [tw, se, aes],
            [se, aes, tw],
            [se, tw, aes],
        ] {
            let mut buf = sellado.clone();
            assert_eq!(
                abrir_en(&orden, &cl, &nc, b"x", &mut buf),
                Err(Codigo::Autenticacion),
                "{orden:?}"
            );
            let mut otro = datos.clone();
            otro.reserve(48);
            assert_eq!(sellar_en(&orden, &cl, &nc, b"x", &mut otro), Ok(()));
            assert_eq!(
                abierto(abrir(Alg::Cascada, &cl, &nc, b"x", &otro)),
                Err(Codigo::Autenticacion),
                "{orden:?}"
            );
        }
        // A mano: AES, Twofish y Serpent, cada uno con su clave HKDF-SHA256(clave, sin sal, info).
        let mut buf = datos.clone();
        for (alg, info) in CASCADA {
            let mut capa = [0u8; 32];
            let r =
                crate::prim::resumen::hkdf_sha256(&cl, None, info.unwrap_or_default(), &mut capa);
            assert_eq!(r, Ok(()));
            buf = sellar(alg, &capa, &nc, b"x", &buf).unwrap_or_default();
        }
        assert_eq!(buf, sellado);
    }

    /// Tras una etiqueta que no autentica, el búfer no tiene texto en claro: si falla la primera capa que se abre,
    /// queda igual; si falla una interior de la cascada, queda el cifrado de esa capa.
    #[test]
    fn tras_un_fallo_no_queda_texto_en_claro() {
        let cl = [8u8; 32];
        let nc = [9u8; 12];
        let datos = patron(50, 7, 2);
        for alg in TODOS {
            let capas: &[Capa] = if alg == Alg::Cascada {
                &CASCADA
            } else {
                &[(alg, None)]
            };
            let mut malo = sellar(alg, &cl, &nc, b"", &datos).unwrap_or_default();
            malo[0] ^= 1;
            let mut buf = malo.clone();
            assert_eq!(
                abrir_en(capas, &cl, &nc, b"", &mut buf),
                Err(Codigo::Autenticacion),
                "{alg:?}"
            );
            assert_eq!(buf, malo, "{alg:?}: el búfer no cambia");
        }
        // Twofish (interior) mal y Serpent (exterior) bien: tras abrir Serpent queda el cifrado de Twofish, no datos.
        let mut buf = datos.clone();
        buf.reserve(48);
        assert_eq!(sellar_en(&CASCADA[..2], &cl, &nc, b"", &mut buf), Ok(()));
        buf[0] ^= 1;
        let interior = buf.clone();
        assert_eq!(sellar_en(&CASCADA[2..], &cl, &nc, b"", &mut buf), Ok(()));
        assert_eq!(
            abrir_en(&CASCADA, &cl, &nc, b"", &mut buf),
            Err(Codigo::Autenticacion)
        );
        assert_eq!(buf, interior);
    }

    /// CRY-A03 (tarea 1.8): lo que sustituye a los tests de Kotlin que fijaban cómo Bouncy Castle guardaba y borraba su
    /// copia de la clave (`KeyParameter`, `GCMBlockCipher.lastKey`, la copia, las palabras de clave y la de Poly1305 de
    /// `ChaCha20Poly1305`). Cada cifrado que construye [`una_capa`] borra al soltarse su clave expandida (y GCM su
    /// subclave H), y lo dice su tipo: si una versión nueva de un crate dejara de hacerlo, esto no compilaría. La copia
    /// de la clave que llega por el puente es `Zeroizing` (`copiar_fijo` de `jni/mod.rs`), y las claves de capa de la
    /// cascada también ([`en_orden`]). `ChaCha20Poly1305` declara `ZeroizeOnDrop` sin contar la clave de un solo uso de
    /// Poly1305, que no se borra del todo (R-23, en [`poly1305_borra_el_estado_que_suelta`]). Esto prueba el tipo, no la
    /// pila: las copias de la clave de cifrado que quedan ahí al construir y mover el cifrado siguen (R-23).
    #[test]
    fn los_cifrados_borran_su_clave_al_soltarse() {
        // Con rutas enteras: la macro hace un `const` que no ve los `use` de esta función.
        static_assertions::assert_impl_all!(aes_gcm::AesGcm<aes_gcm::aes::Aes256, aes_gcm::aead::consts::U12>: zeroize::ZeroizeOnDrop);
        static_assertions::assert_impl_all!(aes_gcm::AesGcm<twofish_tablas::Twofish, aes_gcm::aead::consts::U12>: zeroize::ZeroizeOnDrop);
        static_assertions::assert_impl_all!(aes_gcm::AesGcm<serpent::Serpent, aes_gcm::aead::consts::U12>: zeroize::ZeroizeOnDrop);
        static_assertions::assert_impl_all!(aes_gcm::AesGcm<camellia::Camellia256, aes_gcm::aead::consts::U12>: zeroize::ZeroizeOnDrop);
        static_assertions::assert_impl_all!(chacha20poly1305::ChaCha20Poly1305: zeroize::ZeroizeOnDrop);
        static_assertions::assert_impl_all!(zeroize::Zeroizing<[u8; 32]>: zeroize::ZeroizeOnDrop);
    }

    /// Los bytes que ocupaba un `T` después de soltarlo ahí mismo.
    fn tras_soltar<T>(valor: T) -> Vec<u8> {
        let mut sitio = core::mem::MaybeUninit::<T>::zeroed();
        sitio.write(valor);
        // SAFETY: `sitio` tiene un `T` válido, recién escrito, y se suelta una sola vez: `MaybeUninit` no lo suelta.
        unsafe { sitio.assume_init_drop() };
        // SAFETY: los `size_of::<T>()` bytes son de `sitio`, que sigue vivo, y `u8` no pide alineación. Están escritos: un
        // `Drop` que borra los pone todos a cero, también los de relleno (`zeroize_flat_type`), y si no borra siguen como
        // los dejaron `zeroed` y `write`. `read_volatile` impide que el compilador dé por muerto lo soltado.
        (0..size_of::<T>())
            .map(|i| unsafe { core::ptr::read_volatile(sitio.as_ptr().cast::<u8>().add(i)) })
            .collect()
    }

    /// M-2 de la revisión de la 1.8 (CRY-A03): al soltar un `Poly1305` se borra el estado que ocupa ese objeto, con la
    /// clave de un solo uso (r, s) del mensaje. `chacha20poly1305` 0.11.0 no activa la *feature* `zeroize` de `poly1305`:
    /// la activa `Cargo.toml`. `Poly1305` no declara `ZeroizeOnDrop`, así que se mira su memoria.
    ///
    /// Límite con nombre (R-23, RR-1 del repaso): esto es todo lo que se comprueba, y la clave no se borra del todo.
    /// `chacha20poly1305` pasa ese estado por valor, y las copias que deja en la pila al moverlo no las borra ningún
    /// `Drop`. Sirven para falsificar la etiqueta de ese mensaje. No son la clave de cifrado, que también queda en la pila,
    /// por su lado (R-23).
    #[test]
    fn poly1305_borra_el_estado_que_suelta() {
        // El control: algo que no se borra se ve.
        assert_eq!(tras_soltar([0x5A_u8; 32]), [0x5A; 32]);
        let clave = poly1305::Key::from(core::array::from_fn(|i| u8::try_from(i + 1).unwrap_or(0)));
        let mut mac = poly1305::Poly1305::new(&clave);
        poly1305::universal_hash::UniversalHash::update_padded(&mut mac, &[0xA5; 100]);
        let quedan = tras_soltar(mac).iter().filter(|b| **b != 0).count();
        assert_eq!(quedan, 0, "bytes sin borrar");
    }

    /// Tarea 1.9 bis (T3): Twofish guarda sus tablas (4 × 256 `u32`, sacadas de la clave) dentro del cifrado, y al
    /// soltarlo se borran con las subclaves.
    ///
    /// Límite con nombre (R14-7): es la memoria de ese objeto. Las copias que quedan en la pila al moverlo, ahora de
    /// 4 KiB, no las borra ningún `Drop`, como las de sus subclaves antes de las tablas y las de Poly1305 (R-23).
    #[test]
    fn twofish_borra_sus_tablas_al_soltarse() {
        let cifrado = || {
            <Twofish as KeyInit>::new_from_slice(&[0x5A; 32])
                .unwrap_or_else(|_| unreachable!("clave de 32 bytes"))
        };
        assert!(size_of::<Twofish>() >= 4 * 256 * 4, "tiene las tablas");
        // El control: el mismo objeto sin su `Drop` conserva casi todos sus bytes (uno de cada 256 es cero por azar).
        let sin_soltar = tras_soltar(core::mem::ManuallyDrop::new(cifrado()));
        assert!(sin_soltar.iter().filter(|b| **b != 0).count() > 4000);
        let quedan = tras_soltar(cifrado()).iter().filter(|b| **b != 0).count();
        assert_eq!(quedan, 0, "bytes sin borrar");
    }

    /// Cuántas versiones del crate `nombre` hay en un `Cargo.lock`.
    fn versiones(lock: &str, nombre: &str) -> usize {
        let linea = format!("name = \"{nombre}\"");
        lock.lines().filter(|l| *l == linea).count()
    }

    /// RR-3 del repaso de la 1.8: con dos versiones de `poly1305`, `Cargo.toml` activaría `zeroize` en una y
    /// `chacha20poly1305` podría usar la otra, con el test de arriba en verde. `deny.toml` ([bans]) también lo rechaza.
    #[test]
    fn hay_un_solo_poly1305() {
        assert_eq!(
            versiones(include_str!("../../Cargo.lock"), "poly1305"),
            1,
            "versiones de poly1305 en Cargo.lock"
        );
        // El control: dos versiones se ven.
        let dos = "[[package]]\nname = \"poly1305\"\nversion = \"0.9.1\"\n\n[[package]]\nname = \"poly1305\"\nversion = \"0.10.0\"\n";
        assert_eq!(versiones(dos, "poly1305"), 2);
    }

    /// Lo mismo que de una vez, con los seis y en varios mensajes seguidos; y uno que falla no estropea los siguientes.
    #[test]
    fn preparado_igual_que_sellar() {
        let clave = [0x5A; 32];
        for id in 1..=6 {
            let alg = Alg::de(id).expect("existe");
            let p = Preparado::nuevo(alg, &clave).expect("se prepara");
            for (i, n) in [0usize, 1, 15, 16, 17, 1000].into_iter().enumerate() {
                let nonce = [u8::try_from(i).expect("cabe"); 12];
                let datos = vec![7u8; n];
                let mut buf = Vec::with_capacity(n + alg.etiquetas());
                buf.extend_from_slice(&datos);
                p.sellar_en(&nonce, b"aad", &mut buf).expect("sella");
                assert_eq!(
                    buf,
                    sellar(alg, &clave, &nonce, b"aad", &datos).expect("sella")
                );
                let mut malo = buf.clone();
                malo[n] ^= 1;
                assert_eq!(
                    p.abrir_en(&nonce, b"aad", &mut malo),
                    Err(Codigo::Autenticacion)
                );
                if n > 15 {
                    assert!(!malo.windows(n).any(|v| v == datos), "sin texto en claro");
                }
                p.abrir_en(&nonce, b"aad", &mut buf).expect("abre");
                assert_eq!(buf, datos);
            }
            // Sin sitio para las etiquetas no se realoja: es un error de quien llama.
            let mut justo = vec![0; 16];
            assert_eq!(p.sellar_en(&[0; 12], b"", &mut justo), Err(Codigo::Interno));
        }
        fallos::fallar_la(1);
        assert!(matches!(
            Preparado::nuevo(Alg::Cascada, &clave),
            Err(Codigo::SinMemoria)
        ));
        fallos::fallar_la(0);
    }
}
