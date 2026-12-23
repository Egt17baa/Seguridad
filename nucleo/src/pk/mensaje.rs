// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Un mensaje cifrado para un contacto (`encryptMessage` y `decryptMessage` de `crypto/pk/Message.kt`): `SGM1:` y, en Base64url, la
//! cabecera, la encapsulación y el interior sellado. El interior es una marca, si va firmado la clave de quien firma y su firma,
//! y el texto en UTF-8.
//!
//! La cabecera y la encapsulación son los datos asociados. La firma las cubre, y también las dos claves de quien lo recibe: así
//! no se puede reenviar a otra persona como si fuera para ella.

use zeroize::Zeroizing;

use super::hpke::{ClaveDestinatario, ENC, ETIQUETA, enviar};
use super::identidad::Identidad;
use super::{CABECERA, Tipo, cabecera, comprobar_cabecera};
use crate::error::Codigo;
use crate::formato::base64;
use crate::pk::firma::verificar;
use crate::prim::reservar;

/// Con lo que empieza (`MESSAGE_PREFIX`).
const PREFIJO: &[u8] = b"SGM1:";

const INFO: &[u8] = b"seguridad-msg-v1";

/// Lo que va delante de lo que se firma.
const ETIQUETA_FIRMA: &[u8] = b"seguridad-msg-sig-v1\0";

/// La marca de un mensaje firmado. La de uno sin firmar es 0, y no hay otras.
const FIRMADO: u8 = 1;

/// La clave de quien firma y su firma.
const FIRMANTE: usize = 32 + 64;

/// La cabecera y la encapsulación, que son los datos asociados.
const ASOCIADOS: usize = CABECERA + ENC;

/// Lo más que mide el texto, en bytes de UTF-8 (`MAX_MESSAGE_BYTES`).
const TEXTO_MAXIMO: usize = 64 * 1024;

/// Lo más que mide un mensaje ya decodificado: firmado y con el texto más largo (`MAX_RAW_BYTES`).
pub(crate) const MAXIMO: usize = ASOCIADOS + 1 + FIRMANTE + TEXTO_MAXIMO + ETIQUETA;

/// Para quién se cifra: sus dos claves públicas, que van en la firma, y la de cifrar ya comprobada.
pub(crate) struct Destinatario<'a> {
    pub(super) ed: &'a [u8; 32],
    pub(super) kem: &'a [u8; 1216],
    pub(super) clave: ClaveDestinatario,
}

impl<'a> Destinatario<'a> {
    /// [`Codigo::ClavePublicaNoValida`] si alguna no mide lo que debe o con la de X-Wing no se puede cifrar
    /// ([`ClaveDestinatario::leer`]). La de Ed25519 no se usa para comprobar nada y no se mira.
    pub(crate) fn leer(ed: &'a [u8], kem: &'a [u8]) -> Result<Self, Codigo> {
        const MAL: Codigo = Codigo::ClavePublicaNoValida;
        let kem = kem.try_into().map_err(|_| MAL)?;
        Ok(Self {
            ed: ed.try_into().map_err(|_| MAL)?,
            kem,
            clave: ClaveDestinatario::leer(kem)?,
        })
    }
}

/// Lo que se firma: la etiqueta, los datos asociados, las claves de quien recibe y el texto.
fn a_firmar(
    asociados: &[u8; ASOCIADOS],
    ed: &[u8; 32],
    kem: &[u8; 1216],
    texto: &[u8],
) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let partes: [&[u8]; 5] = [ETIQUETA_FIRMA, asociados, ed, kem, texto];
    let mut todo = Zeroizing::new(Vec::new());
    reservar(&mut todo, partes.iter().map(|p| p.len()).sum())?;
    for parte in partes {
        todo.extend_from_slice(parte);
    }
    Ok(todo)
}

/// El texto `unidades` en UTF-8: lo que recibe [`cifrar`]. Los errores, en el orden de hoy: un sustituto suelto en cualquier
/// sitio ([`Codigo::TextoNoValido`]) y [`Codigo::DemasiadoLargo`].
pub(crate) fn preparar(unidades: &[u16]) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let caracteres = || char::decode_utf16(unidades.iter().copied());
    let mut largo = 0;
    for c in caracteres() {
        largo += c.map_err(|_| Codigo::TextoNoValido)?.len_utf8();
    }
    if largo > TEXTO_MAXIMO {
        return Err(Codigo::DemasiadoLargo);
    }
    let mut texto = Zeroizing::new(Vec::new());
    reservar(&mut texto, largo)?;
    for c in caracteres().flatten() {
        texto.extend_from_slice(c.encode_utf8(&mut [0; 4]).as_bytes());
    }
    Ok(texto)
}

/// Cifra `texto` para `para`, firmado por `de` si lo hay, y da el mensaje en ASCII.
pub(crate) fn cifrar(
    texto: &[u8],
    para: &Destinatario<'_>,
    de: Option<&Identidad>,
    ikm_e: &[u8; 64],
) -> Result<Vec<u8>, Codigo> {
    let (enc, mut emisor) = enviar(&para.clave, INFO, ikm_e)?;
    let mut asociados = [0; ASOCIADOS];
    let (principio, resto) = asociados.split_at_mut(CABECERA);
    principio.copy_from_slice(&cabecera(Tipo::Mensaje));
    resto.copy_from_slice(&enc);

    let mut interior = Zeroizing::new(Vec::new());
    reservar(&mut interior, 1 + FIRMANTE + texto.len() + ETIQUETA)?;
    if let Some(yo) = de {
        interior.push(FIRMADO);
        interior.extend_from_slice(&yo.ed());
        interior.extend_from_slice(&yo.firmar(&a_firmar(&asociados, para.ed, para.kem, texto)?));
    } else {
        interior.push(0);
    }
    interior.extend_from_slice(texto);
    emisor.sellar(&asociados, &mut interior)?;

    let largo = base64::largo(ASOCIADOS + interior.len()).ok_or(Codigo::SinMemoria)?;
    let mut mensaje = Vec::new();
    reservar(&mut mensaje, PREFIJO.len() + largo)?;
    mensaje.extend_from_slice(PREFIJO);
    base64::escribir(&[&asociados, &interior], &mut mensaje);
    Ok(mensaje)
}

/// Un mensaje abierto y comprobado.
#[derive(Debug, PartialEq, Eq)]
pub(crate) struct Abierto<'a> {
    pub(crate) texto: &'a str,
    /// La clave de Ed25519 de quien lo firmó, si va firmado. Nada dice que sea la de un contacto.
    pub(crate) firmante: Option<[u8; 32]>,
}

/// Abre para `yo` el mensaje ya decodificado `datos`, en su sitio.
///
/// Los errores, en el orden de hoy: los de [`comprobar_cabecera`]; [`Codigo::NoEsParaTi`], sin decir si es para otra persona o
/// está dañado; [`Codigo::MarcasDesconocidas`]; [`Codigo::Danado`] (falta la marca o no cabe la firma);
/// [`Codigo::DemasiadoLargo`]; [`Codigo::FirmaNoValida`], también si la clave no lo es; y [`Codigo::TextoNoValido`]. Uno con una
/// firma mala no se da nunca como si no fuera firmado.
pub(crate) fn abrir<'a>(yo: &Identidad, datos: &'a mut [u8]) -> Result<Abierto<'a>, Codigo> {
    comprobar_cabecera(datos, Tipo::Mensaje)?;
    let (asociados, sellado) = datos
        .split_first_chunk_mut::<ASOCIADOS>()
        .ok_or(Codigo::NoEsParaTi)?;
    let enc = asociados.last_chunk().ok_or(Codigo::Interno)?;
    let interior = &*yo.recibir(enc, INFO)?.abrir(asociados, sellado)?;

    let (&marcas, resto) = interior.split_first().ok_or(Codigo::Danado)?;
    let (firma, texto) = match marcas {
        0 => (None, resto),
        FIRMADO => {
            let (ed, resto) = resto.split_first_chunk::<32>().ok_or(Codigo::Danado)?;
            let (firma, resto) = resto.split_first_chunk::<64>().ok_or(Codigo::Danado)?;
            (Some((ed, firma)), resto)
        }
        _ => return Err(Codigo::MarcasDesconocidas),
    };
    if texto.len() > TEXTO_MAXIMO {
        return Err(Codigo::DemasiadoLargo);
    }
    if let Some((ed, firma)) = firma
        && !verificar(ed, &a_firmar(asociados, &yo.ed(), &yo.kem(), texto)?, firma)
    {
        return Err(Codigo::FirmaNoValida);
    }
    Ok(Abierto {
        texto: str::from_utf8(texto).map_err(|_| Codigo::TextoNoValido)?,
        firmante: firma.map(|(ed, _)| *ed),
    })
}
