// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Las identidades, los mensajes, las firmas y las tarjetas de Clavero (3.0, parte 2), byte a byte las de `v2.1.2`: de una semilla salen una clave de
//! Ed25519 (firmar) y una de X-Wing (recibir), y X-Wing es todavía un borrador (`draft-ietf-hpke-pq`).

use crate::error::Codigo;

pub(crate) mod archivo;
pub(crate) mod archivo_firmado;
pub(crate) mod autoprueba;
pub(crate) mod firma;
mod hpke;
pub(crate) mod identidad;
pub(crate) mod mensaje;
pub(crate) mod tarjeta;
pub(crate) mod texto_firmado;

/// Lo que mide la cabecera: `SG`, la versión 2, el [`Tipo`] y la suite 1.
const CABECERA: usize = 5;

/// Lo que mide una firma suelta: cabecera, clave de Ed25519 y firma.
pub(crate) const FIRMA_SUELTA: usize = CABECERA + 32 + 64;

/// Qué es un dato de clave pública (`PkKind`): el cuarto byte de su cabecera.
#[derive(Clone, Copy, PartialEq, Eq)]
enum Tipo {
    Tarjeta = 1,
    Mensaje = 2,
    Archivo = 3,
    FirmaDeTexto = 4,
    FirmaDeArchivo = 5,
}

/// Los tipos que existen.
const TIPOS: core::ops::RangeInclusive<u8> = Tipo::Tarjeta as u8..=Tipo::FirmaDeArchivo as u8;

const fn cabecera(tipo: Tipo) -> [u8; CABECERA] {
    [b'S', b'G', 2, tipo as u8, 1]
}

/// Mira solo los cinco primeros bytes de `datos`. Si faltan, o la marca, la versión o la suite no son las de esta versión, o el
/// tipo no existe, [`Codigo::FormatoNoCompatible`]; si es de otro tipo, [`Codigo::FormatoOtroTipo`].
fn comprobar_cabecera(datos: &[u8], tipo: Tipo) -> Result<(), Codigo> {
    match datos {
        [b'S', b'G', 2, t, 1, ..] if *t == tipo as u8 => Ok(()),
        [b'S', b'G', 2, t, 1, ..] if TIPOS.contains(t) => Err(Codigo::FormatoOtroTipo),
        _ => Err(Codigo::FormatoNoCompatible),
    }
}

/// Una firma suelta de `tipo`: cabecera, clave de quien firma y firma.
fn firma_suelta(tipo: Tipo, ed: &[u8; 32], firma: &[u8; 64]) -> [u8; FIRMA_SUELTA] {
    let mut suelta = [0; FIRMA_SUELTA];
    let (principio, resto) = suelta.split_at_mut(CABECERA);
    principio.copy_from_slice(&cabecera(tipo));
    resto[..32].copy_from_slice(ed);
    resto[32..].copy_from_slice(firma);
    suelta
}

/// La clave y la firma de una firma suelta. Si no mide [`FIRMA_SUELTA`], [`Codigo::Danado`].
fn partir(suelta: &[u8]) -> Result<([u8; 32], [u8; 64]), Codigo> {
    let resto = suelta.get(CABECERA..).ok_or(Codigo::Danado)?;
    let (ed, firma) = resto.split_first_chunk().ok_or(Codigo::Danado)?;
    Ok((*ed, firma.try_into().map_err(|_| Codigo::Danado)?))
}

#[cfg(test)]
mod tests;
