// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! La tarjeta de contacto (`cardBytes` y `parseCard` de `crypto/pk/Card.kt`):
//!
//! ```text
//! "SG" 2 1 1 | clave de Ed25519 (32) | clave de X-Wing (1216) | largo del nombre (1) | nombre (0 a 64) | firma (64)
//! ```
//!
//! La firma, con la clave de la propia tarjeta, es de la etiqueta y todo lo anterior. Solo dice que quien tiene esa clave eligió
//! esa clave de X-Wing y ese nombre, que es una sugerencia.

use unicode_normalization::{UnicodeNormalization, is_nfc};

use super::firma::verificar;
use super::hpke::ClaveDestinatario;
use super::identidad::Identidad;
use super::{CABECERA, Tipo, cabecera, comprobar_cabecera};
use crate::error::Codigo;
use crate::prim::reservar;

/// Lo que va delante de la tarjeta en lo que se firma.
const ETIQUETA: &[u8] = b"seguridad-card-v1\0";

/// Lo más que se lee (`MAX_CARD_BYTES`). La mayor que vale mide 1382 bytes.
pub(crate) const MAXIMO: usize = 4096;

/// Lo más que mide el nombre, en NFC y en UTF-8.
const NOMBRE_MAXIMO: usize = 64;

/// Donde está el largo del nombre.
const LARGO_EN: usize = CABECERA + 32 + 1216;

/// Lo que mide la tarjeta sin nombre.
const MINIMO: usize = LARGO_EN + 1 + 64;

/// Lo que dice una tarjeta que vale.
#[derive(Debug, PartialEq)]
pub(crate) struct Tarjeta<'a> {
    pub(crate) ed: &'a [u8; 32],
    pub(crate) kem: &'a [u8; 1216],
    pub(crate) nombre: &'a str,
}

/// Si un nombre no puede llevar `c`: lo que no se ve, o hace que se lea otra cosa. La lista es la de `isForbiddenNameCodePoint`
/// (`Card.kt` dice qué es cada una) y es fija desde la 1.2.0: con una más larga dejarían de leerse tarjetas que ya valen.
/// Los sustitutos, que también están en ella, no caben en un `char`.
const fn prohibido(c: char) -> bool {
    matches!(
        c as u32,
        0x0000..=0x001F
            | 0x007F..=0x009F
            | 0x00AD
            | 0x034F
            | 0x061C
            | 0x115F..=0x1160
            | 0x17B4..=0x17B5
            | 0x180E
            | 0x200B
            | 0x200E
            | 0x200F
            | 0x2028..=0x2029
            | 0x202A..=0x202E
            | 0x2060..=0x206F
            | 0x3164
            | 0xE000..=0xF8FF
            | 0xFEFF
            | 0xFFA0
            | 0xFFF0..=0xFFFB
            | 0xFFFE
            | 0xFFFF
            | 0x1BCA0..=0x1BCA3
            | 0x1D173..=0x1D17A
            | 0xE0000..=0xE0FFF
            | 0xF0000..=0x0010_FFFF
    )
}

/// Un nombre que puede ir en una tarjeta: en NFC, con [`NOMBRE_MAXIMO`] bytes como mucho y sin nada [`prohibido`].
pub(crate) struct Nombre {
    bytes: [u8; NOMBRE_MAXIMO],
    largo: u8,
}

impl Nombre {
    /// De lo que ha escrito una persona, en UTF-8. Los errores, en el orden de hoy: [`Codigo::NombreNoValido`],
    /// [`Codigo::DemasiadoLargo`] y [`Codigo::NombreCaracteres`].
    pub(crate) fn de(escrito: &[u8]) -> Result<Self, Codigo> {
        let escrito = str::from_utf8(escrito).map_err(|_| Codigo::NombreNoValido)?;
        let mut nombre = Self {
            bytes: [0; NOMBRE_MAXIMO],
            largo: 0,
        };
        let mut hay_prohibidos = false;
        for c in escrito.nfc() {
            let desde = usize::from(nombre.largo);
            let hueco = nombre.bytes.get_mut(desde..desde + c.len_utf8());
            c.encode_utf8(hueco.ok_or(Codigo::DemasiadoLargo)?);
            nombre.largo += c.len_utf8().to_le_bytes()[0];
            hay_prohibidos |= prohibido(c);
        }
        if hay_prohibidos {
            Err(Codigo::NombreCaracteres)
        } else {
            Ok(nombre)
        }
    }

    pub(crate) fn bytes(&self) -> &[u8] {
        &self.bytes[..usize::from(self.largo)]
    }
}

/// La tarjeta de `quien` con `nombre`. Con el mismo nombre salen siempre los mismos bytes.
pub(crate) fn escribir(quien: &Identidad, nombre: &Nombre) -> Result<Vec<u8>, Codigo> {
    let mut mensaje = Vec::new();
    reservar(&mut mensaje, ETIQUETA.len() + MINIMO + nombre.bytes().len())?;
    mensaje.extend_from_slice(ETIQUETA);
    mensaje.extend_from_slice(&cabecera(Tipo::Tarjeta));
    mensaje.extend_from_slice(&quien.ed());
    mensaje.extend_from_slice(&quien.kem());
    mensaje.push(nombre.largo);
    mensaje.extend_from_slice(nombre.bytes());
    let firma = quien.firmar(&mensaje);
    mensaje.extend_from_slice(&firma);
    mensaje.drain(..ETIQUETA.len());
    Ok(mensaje)
}

/// Lee y comprueba una tarjeta. Los errores, en el orden de hoy: más de [`MAXIMO`] bytes ([`Codigo::DemasiadoGrande`]), los de
/// [`comprobar_cabecera`], corta ([`Codigo::Danado`]), el nombre largo ([`Codigo::DemasiadoLargo`]), que no mida lo que dice
/// ([`Codigo::Danado`]), la firma ([`Codigo::FirmaNoValida`]), el nombre que no es UTF-8 o no está en NFC
/// ([`Codigo::NombreNoValido`]), sus caracteres ([`Codigo::NombreCaracteres`]) y la clave de X-Wing ([`ClaveDestinatario::leer`]).
pub(crate) fn leer(bytes: &[u8]) -> Result<Tarjeta<'_>, Codigo> {
    if bytes.len() > MAXIMO {
        return Err(Codigo::DemasiadoGrande);
    }
    comprobar_cabecera(bytes, Tipo::Tarjeta)?;
    if bytes.len() < MINIMO {
        return Err(Codigo::Danado);
    }
    let largo = usize::from(bytes[LARGO_EN]);
    if largo > NOMBRE_MAXIMO {
        return Err(Codigo::DemasiadoLargo);
    }
    if bytes.len() != MINIMO + largo {
        return Err(Codigo::Danado);
    }
    let (cuerpo, firma) = bytes.split_at(bytes.len() - 64);
    let (ed, resto) = cuerpo[CABECERA..]
        .split_first_chunk()
        .ok_or(Codigo::Interno)?;
    let (kem, resto) = resto.split_first_chunk().ok_or(Codigo::Interno)?;
    let mut mensaje = Vec::new();
    reservar(&mut mensaje, ETIQUETA.len() + cuerpo.len())?;
    mensaje.extend_from_slice(ETIQUETA);
    mensaje.extend_from_slice(cuerpo);
    if !verificar(ed, &mensaje, firma) {
        return Err(Codigo::FirmaNoValida);
    }
    let nombre = str::from_utf8(&resto[1..]).map_err(|_| Codigo::NombreNoValido)?;
    if !is_nfc(nombre) {
        return Err(Codigo::NombreNoValido);
    }
    if nombre.chars().any(prohibido) {
        return Err(Codigo::NombreCaracteres);
    }
    ClaveDestinatario::leer(kem)?;
    Ok(Tarjeta { ed, kem, nombre })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn yo() -> Identidad {
        Identidad::desde_semilla(&[5; 32]).expect("vale")
    }

    /// Una tarjeta hecha a mano y bien firmada, con lo que se quiera dentro.
    fn a_mano(kem: &[u8], largo: u8, nombre: &[u8]) -> Vec<u8> {
        let mut t = [
            &cabecera(Tipo::Tarjeta),
            &yo().ed()[..],
            kem,
            &[largo],
            nombre,
        ]
        .concat();
        let firma = yo().firmar(&[ETIQUETA, &t].concat());
        t.extend_from_slice(&firma);
        t
    }

    fn escrita(nombre: &str) -> Result<Vec<u8>, Codigo> {
        escribir(&yo(), &Nombre::de(nombre.as_bytes())?)
    }

    #[test]
    fn de_ida_y_vuelta() {
        for (escrito, nombre) in [
            ("", ""),
            ("Cafe\u{301}", "Café"),
            ("👨\u{200d}👩", "👨\u{200d}👩"),
        ] {
            let t = escrita(escrito).expect("vale");
            assert_eq!(
                t,
                a_mano(
                    &yo().kem(),
                    nombre.len().to_le_bytes()[0],
                    nombre.as_bytes()
                )
            );
            let (ed, kem) = (yo().ed(), yo().kem());
            assert_eq!(
                leer(&t),
                Ok(Tarjeta {
                    ed: &ed,
                    kem: &kem,
                    nombre
                })
            );
        }
        assert!(escrita(&"á".repeat(32)).is_ok());
        assert!(escrita(&"a\u{301}".repeat(32)).is_ok(), "cuenta ya en NFC");
        assert_eq!(escrita(&"á".repeat(33)), Err(Codigo::DemasiadoLargo));
        assert_eq!(
            escrita(&format!("\n{}", "a".repeat(64))),
            Err(Codigo::DemasiadoLargo)
        );
        assert_eq!(escrita("a\nb"), Err(Codigo::NombreCaracteres));
        assert_eq!(Nombre::de(b"a\xff").err(), Some(Codigo::NombreNoValido));
    }

    #[test]
    fn los_errores_en_su_orden() {
        let kem = yo().kem();
        let mut mala = kem;
        mala[1184..].fill(0);
        let error = |t: &[u8]| leer(t).err();
        // Cada una lleva también los fallos de las siguientes.
        assert_eq!(error(&[0; MAXIMO + 1]), Some(Codigo::DemasiadoGrande));
        assert_eq!(error(&[0; MAXIMO]), Some(Codigo::FormatoNoCompatible));
        assert_eq!(
            error(&cabecera(Tipo::FirmaDeTexto)),
            Some(Codigo::FormatoOtroTipo)
        );
        let larga = a_mano(&mala, 65, b"\xff");
        assert_eq!(error(&larga[..MINIMO - 1]), Some(Codigo::Danado));
        assert_eq!(error(&larga), Some(Codigo::DemasiadoLargo));
        assert_eq!(error(&a_mano(&mala, 2, b"\xff")), Some(Codigo::Danado));
        assert_eq!(
            error(&a_mano(&kem, 1, b"ab")),
            Some(Codigo::Danado),
            "le sobra un byte firmado"
        );
        let mut firma = a_mano(&mala, 1, b"\xff");
        *firma.last_mut().expect("hay") ^= 1;
        assert_eq!(error(&firma), Some(Codigo::FirmaNoValida));
        assert_eq!(
            error(&a_mano(&mala, 2, b"\n\xff")),
            Some(Codigo::NombreNoValido)
        );
        assert_eq!(
            error(&a_mano(&mala, 4, "\ne\u{301}".as_bytes())),
            Some(Codigo::NombreNoValido)
        );
        assert_eq!(
            error(&a_mano(&mala, 1, b"\n")),
            Some(Codigo::NombreCaracteres)
        );
        assert_eq!(
            error(&a_mano(&mala, 1, b"a")),
            Some(Codigo::ClavePublicaNoValida)
        );
        assert_eq!(error(&a_mano(&kem, 1, b"a")), None);
        assert_eq!(error(&[]), Some(Codigo::FormatoNoCompatible));
    }
}
