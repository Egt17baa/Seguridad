// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! La codificación de una contraseña en UTF-8 (copiada de `crypto/Crypto.kt:127-210` de `v2.1.2`).
//!
//! El texto válido da los bytes UTF-8 de siempre en los tres usos, byte a byte como cada versión de la app (y
//! `PasswordConverter.UTF8` de Bouncy Castle). Solo cambia lo que no es UTF-16 válido, según el [`Uso`]. La
//! codificación nunca sale de Rust en el APK: la usan las derivaciones dentro de la misma llamada nativa.

use zeroize::Zeroizing;

use crate::error::Codigo;
use crate::prim::reservar;

/// Para qué es una contraseña, que decide qué se hace con un sustituto suelto (`PasswordUse` de Kotlin).
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum Uso {
    /// Protege algo nuevo: un sustituto suelto se rechaza (`PasswordUse.NEW`, como Bouncy Castle 1.82 y siguientes).
    Nueva,
    /// Abre algo hecho antes: la regla de Bouncy Castle 1.80 (`PasswordUse.EXISTING`). Un sustituto alto toma
    /// **la unidad que siga** como pareja; un bajo suelto o un alto al final se rechazan.
    Existente,
    /// Cada sustituto suelto es «?», como `String(chars).toByteArray(UTF_8)` (`utf8Replacing`).
    Reemplazando,
}

impl Uso {
    /// El uso de una derivación tal como cruza el puente (tarea 1.5, la forma definitiva): 0 es [`Uso::Nueva`]
    /// (`PasswordUse.NEW`) y 1 [`Uso::Existente`] (`PasswordUse.EXISTING`). [`Uso::Reemplazando`] no deriva nada (solo
    /// el SHA-1 de Have I Been Pwned), así que no tiene número aquí: otro valor es [`Codigo::ArgumentoInvalido`].
    pub(crate) fn de_derivacion(valor: i32) -> Result<Self, Codigo> {
        match valor {
            0 => Ok(Self::Nueva),
            1 => Ok(Self::Existente),
            _ => Err(Codigo::ArgumentoInvalido),
        }
    }
}

/// Lo que da una posición de la entrada: un carácter o el «?» de un sustituto suelto.
enum Pieza {
    Caracter(char),
    Interrogacion,
}

const fn es_alta(u: u16) -> bool {
    matches!(u, 0xD800..=0xDBFF)
}

const fn es_baja(u: u16) -> bool {
    matches!(u, 0xDC00..=0xDFFF)
}

/// La pieza que empieza en `i` y cuántas unidades ocupa (1 o 2). `i` es menor que `unidades.len()`.
fn pieza(unidades: &[u16], i: usize, uso: Uso) -> Result<(Pieza, usize), Codigo> {
    let u = unidades[i];
    if !es_alta(u) && !es_baja(u) {
        // Fuera de los sustitutos, toda unidad es un carácter del plano básico.
        let c = char::from_u32(u32::from(u)).ok_or(Codigo::Interno)?;
        return Ok((Pieza::Caracter(c), 1));
    }
    if es_alta(u)
        && let Some(&sig) = unidades.get(i + 1)
        && (es_baja(sig) || uso == Uso::Existente)
    {
        // Para una pareja de verdad es `Character.toCodePoint`; en EXISTENTE, la aritmética de Bouncy Castle 1.80.
        // Siempre da de U+10000 a U+10FFFF, que nunca es un sustituto.
        let cp = (((u32::from(u) & 0x3FF) << 10) | (u32::from(sig) & 0x3FF)) + 0x1_0000;
        let c = char::from_u32(cp).ok_or(Codigo::Interno)?;
        return Ok((Pieza::Caracter(c), 2));
    }
    match uso {
        Uso::Reemplazando => Ok((Pieza::Interrogacion, 1)),
        Uso::Nueva | Uso::Existente => Err(Codigo::ContrasenaNoEsTexto),
    }
}

/// `unidades` (UTF-16) en UTF-8 para `uso`, en un `Vec` del tamaño exacto que se pone a cero al soltarse.
///
/// Una primera pasada mide (y rechaza con [`Codigo::ContrasenaNoEsTexto`] antes de reservar nada); la salida se
/// reserva una vez con [`reservar`] ([`Codigo::SinMemoria`] si no cabe) y no crece.
pub(crate) fn codificar(unidades: &[u16], uso: Uso) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let mut tamano = 0usize;
    let mut i = 0;
    while i < unidades.len() {
        let (p, ocupa) = pieza(unidades, i, uso)?;
        let n = match p {
            Pieza::Caracter(c) => c.len_utf8(),
            Pieza::Interrogacion => 1,
        };
        tamano = tamano.checked_add(n).ok_or(Codigo::SinMemoria)?;
        i += ocupa;
    }
    let mut salida = Zeroizing::new(Vec::new());
    reservar(&mut salida, tamano)?;
    salida.resize(tamano, 0);
    let mut o = 0;
    i = 0;
    while i < unidades.len() {
        let (p, ocupa) = pieza(unidades, i, uso)?;
        let resto = salida.get_mut(o..).ok_or(Codigo::Interno)?;
        o += match p {
            // Escribe directamente en la salida, sin búfer intermedio (el `char` vive en un local, como en el oráculo).
            Pieza::Caracter(c) if c.len_utf8() <= resto.len() => c.encode_utf8(resto).len(),
            Pieza::Interrogacion if !resto.is_empty() => {
                resto[0] = b'?';
                1
            }
            _ => return Err(Codigo::Interno),
        };
        i += ocupa;
    }
    if o == tamano {
        Ok(salida)
    } else {
        Err(Codigo::Interno)
    }
}

#[cfg(test)]
mod tests {
    use proptest::prelude::*;

    use super::{Uso, codificar};
    use crate::error::Codigo;

    const USOS: [Uso; 3] = [Uso::Nueva, Uso::Existente, Uso::Reemplazando];

    fn bytes(unidades: &[u16], uso: Uso) -> Result<Vec<u8>, Codigo> {
        codificar(unidades, uso).map(|b| b.to_vec())
    }

    proptest! {
        #![proptest_config(ProptestConfig::with_cases(2000))]
        #[test]
        fn valido_es_utf8_de_siempre(texto in prop::collection::vec(any::<char>(), 0..64).prop_map(String::from_iter)) {
            let unidades: Vec<u16> = texto.encode_utf16().collect();
            for uso in USOS {
                prop_assert_eq!(bytes(&unidades, uso), Ok(texto.as_bytes().to_vec()));
            }
        }
    }

    /// Tarea 1.5: el uso de una derivación en el puente, 0 nueva y 1 existente; reemplazando no deriva.
    #[test]
    fn uso_de_una_derivacion() {
        assert_eq!(Uso::de_derivacion(0), Ok(Uso::Nueva));
        assert_eq!(Uso::de_derivacion(1), Ok(Uso::Existente));
        for otro in [2, -1, 3, i32::MAX, i32::MIN] {
            assert_eq!(Uso::de_derivacion(otro), Err(Codigo::ArgumentoInvalido));
        }
    }

    #[test]
    fn vacio_es_vacio() {
        for uso in USOS {
            assert_eq!(bytes(&[], uso), Ok(Vec::new()));
        }
    }

    #[test]
    fn alto_seguido_de_cualquier_unidad_en_existente() {
        // ((0xD800 & 0x3FF) << 10 | (0x0041 & 0x3FF)) + 0x10000 = U+10041.
        assert_eq!(
            bytes(&[0xD800, 0x0041], Uso::Existente),
            Ok(vec![0xF0, 0x90, 0x81, 0x81])
        );
        // Dos altos: el segundo es la pareja del primero (U+10000).
        assert_eq!(
            bytes(&[0x0061, 0xD800, 0xD800], Uso::Existente),
            Ok(vec![0x61, 0xF0, 0x90, 0x80, 0x80])
        );
        // Un par de verdad sigue siendo un par de verdad: U+1F600.
        assert_eq!(
            bytes(&[0xD83D, 0xDE00], Uso::Existente),
            Ok(vec![0xF0, 0x9F, 0x98, 0x80])
        );
    }

    #[test]
    fn bajo_suelto_rechazado() {
        for uso in [Uso::Nueva, Uso::Existente] {
            assert_eq!(bytes(&[0xDC00], uso), Err(Codigo::ContrasenaNoEsTexto));
            assert_eq!(
                bytes(&[0x0061, 0xDFFF, 0x0062], uso),
                Err(Codigo::ContrasenaNoEsTexto)
            );
        }
        // En EXISTENTE, el bajo que queda cuando un alto tomó a otro alto como pareja.
        assert_eq!(
            bytes(&[0xD800, 0xD800, 0xDC00], Uso::Existente),
            Err(Codigo::ContrasenaNoEsTexto)
        );
    }

    #[test]
    fn alto_al_final_rechazado() {
        for uso in [Uso::Nueva, Uso::Existente] {
            assert_eq!(bytes(&[0xD800], uso), Err(Codigo::ContrasenaNoEsTexto));
            assert_eq!(
                bytes(&[0x0061, 0xDBFF], uso),
                Err(Codigo::ContrasenaNoEsTexto)
            );
        }
    }

    #[test]
    fn nueva_rechaza_lo_que_existente_acepta() {
        for unidades in [
            &[0xD800u16, 0x0041][..],
            &[0xD800, 0xD800],
            &[0xDBFF, 0xFFFF],
        ] {
            assert!(bytes(unidades, Uso::Existente).is_ok());
            assert_eq!(
                bytes(unidades, Uso::Nueva),
                Err(Codigo::ContrasenaNoEsTexto)
            );
        }
    }

    #[test]
    fn reemplazando_pone_interrogacion() {
        assert_eq!(
            bytes(&[0x0061, 0xDC00], Uso::Reemplazando),
            Ok(vec![0x61, 0x3F])
        );
        // Un alto antes de una unidad que no es baja, y uno al final: «?» y la unidad tal cual.
        assert_eq!(
            bytes(&[0xD800, 0x0041, 0xDBFF], Uso::Reemplazando),
            Ok(vec![0x3F, 0x41, 0x3F])
        );
        assert_eq!(
            bytes(&[0xD800, 0xD800, 0xDC00], Uso::Reemplazando),
            Ok(vec![0x3F, 0xF0, 0x90, 0x80, 0x80])
        );
    }

    proptest! {
        #![proptest_config(ProptestConfig::with_cases(2000))]
        /// Unidades cualesquiera (también U+FFFD propios): lo aceptado tiene justo el tamaño de la primera pasada
        /// (no crece), y REEMPLAZANDO nunca falla y es `char::decode_utf16` con cada sustituto suelto como «?».
        #[test]
        fn cualquier_unidad(unidades in prop::collection::vec(prop_oneof![any::<u16>(), 0xD800u16..0xE000, Just(0xFFFDu16)], 0..40)) {
            let esperado: String = char::decode_utf16(unidades.iter().copied())
                .map(|r| r.unwrap_or('?'))
                .collect();
            prop_assert_eq!(bytes(&unidades, Uso::Reemplazando), Ok(esperado.into_bytes()));
            for uso in USOS {
                if let Ok(b) = codificar(&unidades, uso) {
                    prop_assert_eq!(b.len(), b.capacity());
                }
            }
        }
    }
}
