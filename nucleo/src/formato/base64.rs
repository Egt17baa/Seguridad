// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Base64url (RFC 4648, §5) de los formatos de texto, y el de siempre (§4) para el archivo de la bóveda. Es
//! codificación, no cifrado: lo que pasa por aquí es público o ya está cifrado. Ningún lector es de tiempo constante.
//!
//! De Base64url hay dos lecturas, y no son intercambiables. [`leer_como_el_jdk`] acepta lo mismo que
//! `Base64.getUrlDecoder()` de Java, que es con lo que se han abierto siempre los `SG1:`. [`leer_canonico`] solo acepta la
//! forma única de cada dato, como `base64UrlDecode` de `crypto/pk/PkFormat.kt`.
//!
//! Del de siempre, una, la de `Base64.getDecoder()`: [`leer_de_siempre`] y, más deprisa y con el mismo resultado,
//! [`leer_por_grupos`].

use crate::error::Codigo;
use crate::prim::reservar;

const ALFABETO: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
/// El de siempre, el de la bóveda.
const ALFABETO_DE_SIEMPRE: &[u8; 64] =
    b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
const RELLENO: u16 = b'=' as u16;

/// Lo que da [`VALORES`] para un byte que no es del alfabeto: tiene bits que no tiene ningún valor.
const NO_ES: u8 = 0xFF;
/// El valor de cada byte en [`ALFABETO_DE_SIEMPRE`], para [`leer_por_grupos`].
static VALORES: [u8; 256] = {
    let mut valores = [NO_ES; 256];
    let mut i = 0u8;
    while i < 64 {
        valores[ALFABETO_DE_SIEMPRE[i as usize] as usize] = i;
        i += 1;
    }
    valores
};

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

/// Lee como `Base64.getDecoder().decode` de Java: el alfabeto de siempre, con las reglas de [`leer_como_el_jdk`].
///
/// Tampoco es de tiempo constante: [`valor`] va por ramas. **No se usa con un secreto,** como la clave de un adjunto.
pub(crate) fn leer_de_siempre(
    texto: impl Iterator<Item = u16>,
    cuantos: usize,
    salida: &mut Vec<u8>,
) -> Result<(), Codigo> {
    leer_como_el_jdk(a_base64url(texto), cuantos, salida)
}

/// [`leer_de_siempre`] de un texto con una unidad por byte, más deprisa: mismo resultado, y la misma y única reserva.
///
/// Los grupos de cuatro que son del alfabeto van por una tabla. El último, y todo desde el primero que tiene otra cosa, van por
/// el lector de siempre, que es quien decide qué vale.
///
/// No es de tiempo constante: la tabla y dónde se para dependen del texto. No hace falta, porque lo que se lee aquí es público o
/// está cifrado. **No se usa con un secreto.**
pub(crate) fn leer_por_grupos(texto: &[u8], salida: &mut Vec<u8>) -> Result<(), Codigo> {
    reservar(salida, sitio(texto.len()))?;
    let leidos = grupos_llanos(texto, salida);
    let quedan = texto[leidos..].iter().map(|&b| b.into());
    seguir(a_base64url(quedan), false, salida)
}

/// Añade a `salida`, que ya tiene el sitio, los bytes de los primeros grupos de `texto`: hasta el último sin contarlo, o hasta el
/// primero con algo que no es del alfabeto. Da cuántos caracteres ha leído.
fn grupos_llanos(texto: &[u8], salida: &mut Vec<u8>) -> usize {
    let desde = salida.len();
    // El último, entero o a medias, no se cuenta: es el único que puede llevar relleno.
    let enteros = texto.len().saturating_sub(1) / 4;
    salida.resize(desde + 3 * enteros, 0);
    let (grupos, _) = texto.as_chunks::<4>();
    let (sitios, _) = salida[desde..].as_chunks_mut::<3>();
    let mut leidos = 0;
    for (sitio, grupo) in sitios.iter_mut().zip(grupos) {
        let [a, b, c, d] = grupo.map(|b| VALORES[usize::from(b)]);
        if a | b | c | d == NO_ES {
            break;
        }
        let [a, b, c, d] = [a, b, c, d].map(u32::from);
        let [_, bytes @ ..] = ((a << 18) | (b << 12) | (c << 6) | d).to_be_bytes();
        *sitio = bytes;
        leidos += 1;
    }
    salida.truncate(desde + 3 * leidos);
    4 * leidos
}

/// Del alfabeto de siempre al de Base64url. Un `-` y un `_` no son del de siempre: cualquier otra unidad que tampoco lo sea.
fn a_base64url(texto: impl Iterator<Item = u16>) -> impl Iterator<Item = u16> {
    texto.map(|u| match u {
        0x2B => 0x2D,
        0x2F => 0x5F,
        0x2D | 0x5F => 0,
        u => u,
    })
}

/// Lo que se reserva para leer `cuantos` caracteres: cada cuatro, tres bytes; los que falten para cuatro dan como mucho dos.
fn sitio(cuantos: usize) -> usize {
    cuantos / 4 * 3 + 2
}

fn leer(
    texto: impl Iterator<Item = u16>,
    cuantos: usize,
    canonico: bool,
    salida: &mut Vec<u8>,
) -> Result<(), Codigo> {
    reservar(salida, sitio(cuantos))?;
    seguir(texto, canonico, salida)
}

/// Lee `texto` desde el principio de un grupo. No reserva: el sitio lo pone quien llama.
fn seguir(
    mut texto: impl Iterator<Item = u16>,
    canonico: bool,
    salida: &mut Vec<u8>,
) -> Result<(), Codigo> {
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
        ALFABETO_DE_SIEMPRE, escribir, escribir_con_relleno, grupos_llanos, largo,
        largo_con_relleno, leer_canonico, leer_como_el_jdk, leer_de_siempre, leer_por_grupos,
    };
    use crate::asignador::pruebas::fallando_la;
    use crate::error::Codigo;
    use proptest::prelude::*;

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

    /// Un texto llano, con los dos lectores: el mismo código, los mismos bytes y la misma capacidad, con una sola reserva. Y por
    /// grupos van justo los que hay antes del último y del primero que no es del alfabeto: lo demás lo decide el de siempre.
    fn por_grupos(t: &[u8]) -> Result<Vec<u8>, Codigo> {
        let mut hoy = Vec::new();
        let espera = leer_de_siempre(t.iter().map(|&b| b.into()), t.len(), &mut hoy);
        let mut v = Vec::new();
        let (da, ha_fallado) = fallando_la(2, || leer_por_grupos(t, &mut v));
        assert!(!ha_fallado, "una reserva: {}", t.escape_ascii());
        assert_eq!(da, espera, "{}", t.escape_ascii());
        assert_eq!(v, hoy, "{}", t.escape_ascii());
        assert_eq!(v.capacity(), hoy.capacity(), "{}", t.escape_ascii());
        assert_eq!(v.capacity(), t.len() / 4 * 3 + 2);

        let malo = t.iter().position(|b| !ALFABETO_DE_SIEMPRE.contains(b));
        let hasta = malo.unwrap_or(t.len()).min(t.len().saturating_sub(1)) / 4 * 4;
        let mut v = Vec::with_capacity(t.len());
        assert_eq!(grupos_llanos(t, &mut v), hasta, "{}", t.escape_ascii());
        assert_eq!(v, hoy[..hasta / 4 * 3], "{}", t.escape_ascii());
        da.map(|()| hoy)
    }

    #[test]
    fn por_grupos_es_como_hoy() {
        // Con Miri, unos cuantos: todos tardan más de media hora.
        let de_en = |todos| if cfg!(miri) { todos } else { 1 };
        // Todo el alfabeto, y con lo que hay detrás del último grupo entero.
        let todo = ALFABETO_DE_SIEMPRE.repeat(2);
        for (fin, sobran) in [("", 0), ("Zg", 1), ("Zg==", 1), ("Zm8", 2), ("Zm8=", 2)] {
            let t = [&todo[..], fin.as_bytes()].concat();
            assert_eq!(por_grupos(&t).map(|v| v.len()), Ok(96 + sobran));
        }
        // Los 256 valores en cada sitio del primer grupo, de uno de en medio, del penúltimo y del último.
        for fin in ["+/9z", "Zm8=", "Zg==", "Zm8", "Zg", "Z"] {
            let bueno = [b"AZaz09+/Zm9vYmFyQUJD", fin.as_bytes()].concat();
            for grupo in [0, 2, 4, 5] {
                for en in (4 * grupo..4 * grupo + 4).filter(|&en| en < bueno.len()) {
                    for b in (0..=255).step_by(de_en(51)) {
                        let mut t = bueno.clone();
                        t[en] = b;
                        // Los del último, según lo que queda detrás; en los demás, valen los del alfabeto y ninguno más.
                        let vale = por_grupos(&t).is_ok();
                        if grupo < 5 {
                            assert_eq!(vale, fin != "Z" && ALFABETO_DE_SIEMPRE.contains(&b));
                        }
                    }
                }
            }
        }
        // De 0 a 64, con uno o dos `=` en cada sitio, y sin ninguno.
        for n in (0..=64).step_by(de_en(13)) {
            for en in 0..=n {
                for cuantos in [1, 2] {
                    let mut t = todo[..n].to_vec();
                    t.iter_mut().skip(en).take(cuantos).for_each(|b| *b = b'=');
                    let vale = por_grupos(&t).is_ok();
                    let relleno = (n - en).min(cuantos);
                    let espera = match relleno {
                        0 => n % 4 != 1,
                        r => n % 4 == 0 && en + r == n,
                    };
                    assert_eq!(vale, espera, "{n}, {en}, {cuantos}");
                }
            }
        }
    }

    /// Con algo ya en `salida`, se añade detrás. Sin memoria, `SinMemoria` y nada escrito.
    #[test]
    fn por_grupos_anade_y_dice_sin_memoria() {
        let mut v = b"antes".to_vec();
        assert_eq!(leer_por_grupos(b"Zm9vYmFy", &mut v), Ok(()));
        assert_eq!(v, b"antesfoobar");
        let mut v = Vec::new();
        let (r, ha_fallado) = fallando_la(1, || leer_por_grupos(b"Zm9vYmFy", &mut v));
        assert_eq!((r, ha_fallado), (Err(Codigo::SinMemoria), true));
        assert_eq!(v, b"");
    }

    proptest! {
        #![proptest_config(ProptestConfig::with_cases(2000))]
        #[test]
        fn por_grupos_al_azar(
            sitios in prop::collection::vec(any::<prop::sample::Index>(), 0..300),
            cambios in prop::collection::vec((any::<prop::sample::Index>(), any::<u8>()), 0..3),
            relleno in 0..3usize,
        ) {
            let mut t: Vec<u8> = sitios.iter().map(|i| *i.get(ALFABETO_DE_SIEMPRE)).collect();
            t.extend_from_slice(&b"=="[..relleno]);
            for (en, b) in cambios.iter().filter(|_| !sitios.is_empty()) {
                let en = en.index(t.len());
                t[en] = *b;
            }
            _ = por_grupos(&t);
        }
    }
}
