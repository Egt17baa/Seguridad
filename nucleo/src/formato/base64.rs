// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Base64url (RFC 4648, §5) de los formatos de texto, y el de siempre (§4) para el archivo de la bóveda. Es
//! codificación, no cifrado: lo que pasa por aquí es público.
//!
//! Hay dos lecturas, y no son intercambiables. [`leer_como_el_jdk`] acepta lo mismo que `Base64.getUrlDecoder()` de
//! Java, que es con lo que se han abierto siempre los `SG1:`. [`leer_canonico`] solo acepta la forma única de cada dato,
//! como `base64UrlDecode` de `crypto/pk/PkFormat.kt`.

use crate::error::Codigo;
use crate::prim::reservar;

const ALFABETO: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
/// El de siempre, para [`escribir_con_relleno`].
const ALFABETO_DE_SIEMPRE: &[u8; 64] =
    b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
const RELLENO: u16 = b'=' as u16;

/// Cuántos caracteres ocupan `n` bytes, sin relleno. `None` si no cabe en un `usize`.
pub(crate) fn largo(n: usize) -> Option<usize> {
    (n / 3)
        .checked_mul(4)?
        .checked_add([0, 2, 3].get(n % 3).copied()?)
}

/// Añade a `salida` las `partes` seguidas, en Base64url sin relleno. No reserva: el sitio ([`largo`]) lo pone quien
/// llama, con [`reservar`].
pub(crate) fn escribir(partes: &[&[u8]], salida: &mut Vec<u8>) {
    let mut grupo = 0u32;
    let mut llevo = 0u32;
    for &b in partes.iter().copied().flatten() {
        grupo = (grupo << 8) | u32::from(b);
        llevo += 1;
        if llevo == 3 {
            caracteres(grupo, 4, salida);
            (grupo, llevo) = (0, 0);
        }
    }
    if llevo > 0 {
        caracteres(grupo << (8 * (3 - llevo)), llevo + 1, salida);
    }
}

/// Los primeros `n` caracteres de los 24 bits de `grupo`.
fn caracteres(grupo: u32, n: u32, salida: &mut Vec<u8>) {
    for i in 0..n {
        salida.push(ALFABETO[(grupo >> (18 - 6 * i)) as usize & 63]);
    }
}

/// Cuántos caracteres ocupan `n` bytes con relleno.
pub(crate) fn largo_con_relleno(n: usize) -> Option<usize> {
    n.div_ceil(3).checked_mul(4)
}

/// Añade `bytes` a `salida` en Base64 con relleno, como `Base64.getEncoder()` de Java: el de la bóveda. No reserva: el sitio
/// ([`largo_con_relleno`]) lo pone quien llama.
pub(crate) fn escribir_con_relleno(bytes: &[u8], salida: &mut Vec<u8>) {
    let letra = |grupo: u32, i: u32| ALFABETO_DE_SIEMPRE[(grupo >> (18 - 6 * i)) as usize & 63];
    let (grupos, resto) = bytes.as_chunks::<3>();
    salida.extend(grupos.iter().flat_map(|&[a, b, c]| {
        let grupo = u32::from_be_bytes([0, a, b, c]);
        [0, 1, 2, 3].map(|i| letra(grupo, i))
    }));
    let (grupo, cuantos) = match *resto {
        [a] => (u32::from_be_bytes([0, a, 0, 0]), 2),
        [a, b] => (u32::from_be_bytes([0, a, b, 0]), 3),
        _ => return,
    };
    salida.extend([0, 1, 2, 3].map(|i| if i < cuantos { letra(grupo, i) } else { b'=' }));
}

fn valor(unidad: u16) -> Option<u32> {
    let c = u8::try_from(unidad).ok()?;
    Some(match c {
        b'A'..=b'Z' => u32::from(c - b'A'),
        b'a'..=b'z' => u32::from(c - b'a') + 26,
        b'0'..=b'9' => u32::from(c - b'0') + 52,
        b'-' => 62,
        b'_' => 63,
        _ => return None,
    })
}

/// Lee como `Base64.getUrlDecoder().decode` de Java: sin relleno, o con el que toca exactamente (`=` tras tres
/// caracteres y `==` tras dos), y sin mirar los bits que sobran en el último carácter. Lo demás es [`Codigo::Danado`].
/// `cuantos` es el tope de unidades que va a dar `texto`, para la única reserva.
pub(crate) fn leer_como_el_jdk(
    texto: impl Iterator<Item = u16>,
    cuantos: usize,
    salida: &mut Vec<u8>,
) -> Result<(), Codigo> {
    leer(texto, cuantos, false, salida)
}

/// Lee solo la forma canónica: sin relleno y con los bits que sobran a cero, así que cada dato tiene un único texto.
pub(crate) fn leer_canonico(
    texto: impl Iterator<Item = u16>,
    cuantos: usize,
    salida: &mut Vec<u8>,
) -> Result<(), Codigo> {
    leer(texto, cuantos, true, salida)
}

fn leer(
    mut texto: impl Iterator<Item = u16>,
    cuantos: usize,
    canonico: bool,
    salida: &mut Vec<u8>,
) -> Result<(), Codigo> {
    // Cada cuatro caracteres, tres bytes; los que falten para cuatro dan como mucho dos.
    reservar(salida, cuantos / 4 * 3 + 2)?;
    let mut grupo = 0u32;
    let mut llevo = 0u32;
    while let Some(unidad) = texto.next() {
        if let Some(v) = valor(unidad) {
            grupo = (grupo << 6) | v;
            llevo += 1;
            if llevo == 4 {
                salida.extend_from_slice(&grupo.to_be_bytes()[1..]);
                (grupo, llevo) = (0, 0);
            }
        } else {
            // Solo puede ser el relleno, entero y al final.
            let entero = match llevo {
                2 => texto.next() == Some(RELLENO),
                3 => true,
                _ => false,
            };
            if canonico || unidad != RELLENO || !entero || texto.next().is_some() {
                return Err(Codigo::Danado);
            }
            break;
        }
    }
    // Los 6·llevo bits, arriba del todo de 24.
    let ultimos = (grupo << (6 * (4 - llevo) % 24)).to_be_bytes();
    let (bytes, sobra) = match llevo {
        0 => return Ok(()),
        2 => (1, ultimos[2]),
        3 => (2, ultimos[3]),
        _ => return Err(Codigo::Danado),
    };
    if canonico && sobra != 0 {
        return Err(Codigo::Danado);
    }
    salida.extend_from_slice(&ultimos[1..=bytes]);
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::{
        escribir, escribir_con_relleno, largo, largo_con_relleno, leer_canonico, leer_como_el_jdk,
    };
    use crate::error::Codigo;

    fn texto(partes: &[&[u8]]) -> String {
        let mut v = Vec::new();
        escribir(partes, &mut v);
        String::from_utf8(v).unwrap_or_default()
    }

    fn jdk(t: &str) -> Result<Vec<u8>, Codigo> {
        let mut v = Vec::new();
        leer_como_el_jdk(t.encode_utf16(), t.len(), &mut v).map(|()| v)
    }

    fn canonico(t: &str) -> Result<Vec<u8>, Codigo> {
        let mut v = Vec::new();
        leer_canonico(t.encode_utf16(), t.len(), &mut v).map(|()| v)
    }

    /// Los de la RFC 4648 (§10), con relleno, y los dos caracteres que cambian en Base64url.
    #[test]
    fn con_relleno_vectores() {
        for (bytes, t) in [
            (&b""[..], ""),
            (b"f", "Zg=="),
            (b"fo", "Zm8="),
            (b"foo", "Zm9v"),
            (b"foob", "Zm9vYg=="),
            (b"fooba", "Zm9vYmE="),
            (b"foobar", "Zm9vYmFy"),
            (&[0xfb, 0xff, 0xbf], "+/+/"),
            (&[0xff], "/w=="),
        ] {
            let mut v = Vec::new();
            escribir_con_relleno(bytes, &mut v);
            assert_eq!(v, t.as_bytes());
            assert_eq!(largo_con_relleno(bytes.len()), Some(t.len()));
        }
        assert_eq!(largo_con_relleno(usize::MAX), None);
    }

    /// Los de la RFC 4648 (§10), sin relleno, y los dos caracteres que cambian en Base64url.
    #[test]
    fn base64_vectores() {
        for (bytes, t) in [
            ("", ""),
            ("f", "Zg"),
            ("fo", "Zm8"),
            ("foo", "Zm9v"),
            ("foob", "Zm9vYg"),
            ("fooba", "Zm9vYmE"),
            ("foobar", "Zm9vYmFy"),
        ] {
            assert_eq!(texto(&[bytes.as_bytes()]), t);
            assert_eq!(largo(bytes.len()), Some(t.len()));
            assert_eq!(jdk(t), Ok(bytes.as_bytes().to_vec()));
            assert_eq!(canonico(t), Ok(bytes.as_bytes().to_vec()));
        }
        assert_eq!(texto(&[&[0xfb, 0xff]]), "-_8");
        assert_eq!(largo(usize::MAX), None);
    }

    /// Partirlo en trozos no cambia el texto, y lo escrito se lee con las dos lecturas y sin pasar de lo reservado.
    #[test]
    fn base64_en_partes_y_de_vuelta() {
        let datos: Vec<u8> = (0..=255).collect();
        for n in 0..datos.len() {
            let entero = texto(&[&datos[..n]]);
            assert_eq!(largo(n), Some(entero.len()));
            for corte in [0, 1, 2, n / 2, n].map(|c| c.min(n)) {
                assert_eq!(texto(&[&datos[..corte], &[], &datos[corte..n]]), entero);
            }
            assert_eq!(jdk(&entero).as_deref(), Ok(&datos[..n]));
            assert_eq!(canonico(&entero).as_deref(), Ok(&datos[..n]));
            // La única reserva basta: `extend_from_slice` no vuelve a pedir memoria, que sería abortar si no la hay.
            let mut salida = Vec::new();
            leer_como_el_jdk(entero.encode_utf16(), entero.len(), &mut salida).expect("vale");
            assert_eq!(salida.capacity(), entero.len() / 4 * 3 + 2);
        }
    }

    /// Lo que el JDK acepta y la forma canónica no: el relleno justo y los bits que sobran.
    #[test]
    fn base64_lo_que_solo_acepta_el_jdk() {
        for (t, bytes) in [
            ("Zg==", "f"),
            ("Zm8=", "fo"),
            ("Zh", "f"),
            ("Zm9", "fo"),
            ("Zv==", "f"),
        ] {
            assert_eq!(jdk(t), Ok(bytes.as_bytes().to_vec()), "{t}");
            assert_eq!(canonico(t), Err(Codigo::Danado), "{t}");
        }
    }

    /// Lo que no acepta ninguna.
    #[test]
    fn base64_danado() {
        for t in [
            "A",
            "=",
            "==",
            "Z=",
            "Z==",
            "Zg=",
            "Zg=A",
            "Zg===",
            "Zm8==",
            "Zm8=A",
            "Zm9v=",
            "Zm9vA",
            "Zm+v",
            "Zm/v",
            "Zm 9",
            "Zmñ",
            "Zm\u{141}v",
            "ZmĀv",
            "Z=g=",
        ] {
            assert_eq!(jdk(t), Err(Codigo::Danado), "{t}");
            assert_eq!(canonico(t), Err(Codigo::Danado), "{t}");
        }
    }
}
