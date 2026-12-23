// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Un texto firmado (`signText` y `verifySignedText` de `crypto/pk/Signatures.kt`): el texto normalizado, un salto de línea y
//! `SGS1:` con 135 caracteres de Base64url, que son la cabecera, la clave de Ed25519 de quien firma y su firma.

use core::mem::replace;

use unicode_normalization::UnicodeNormalization;
use zeroize::Zeroizing;

use super::identidad::Identidad;
use super::{Tipo, comprobar_cabecera, firma_suelta, partir};
use crate::error::Codigo;
use crate::formato::base64;
use crate::formato::texto::es_espacio;
use crate::pk::firma::verificar;
use crate::prim::reservar;

/// Lo que va delante del texto en lo que se firma.
const ETIQUETA: &[u8] = b"seguridad-text-sig-v1\0";

/// Lo que va entre el texto y la firma.
const SEPARACION: &[u8] = b"\nSGS1:";

/// Con lo que empieza la firma (`SIGNATURE_PREFIX`), en UTF-16.
const PREFIJO: [u16; 5] = [0x53, 0x47, 0x53, 0x31, 0x3a];

/// Los caracteres de la firma: 101 bytes en Base64url sin relleno.
const CARACTERES: usize = 135;

/// Lo más que se lee, en unidades de UTF-16 (`MAX_TEXT_FILE_BYTES`).
pub(crate) const MAXIMO: usize = 1024 * 1024;

/// Lo más largo que puede ser el texto normalizado, en bytes: con su firma detrás cabe en [`MAXIMO`].
const MAXIMO_AL_FIRMAR: usize = MAXIMO - SEPARACION.len() - CARACTERES;

/// El texto que se firma y se comprueba: `unidades` en NFC, con `\r\n` y `\r` como `\n` y sin los espacios de los extremos, en
/// ese orden. Así no rompen la firma los cambios que suelen hacer los chats.
///
/// El NFC es el de las tablas del crate (Unicode 18.0), no el del móvil (R16-10). Solo cambia para un texto con marcas o letras
/// compuestas más nuevas que el Unicode del móvil que lo firmó con la 2.1.x: puede no verificarse, y no hay un segundo intento
/// sin NFC.
struct Normalizado<'a> {
    unidades: &'a [u16],
    /// Lo que mide en UTF-8.
    largo: usize,
}

impl<'a> Normalizado<'a> {
    /// Mide sin reservar en proporción al texto (véase [`caracteres`]). Un sustituto suelto es [`Codigo::TextoNoValido`].
    fn de(unidades: &'a [u16]) -> Result<Self, Codigo> {
        if char::decode_utf16(unidades.iter().copied()).any(|c| c.is_err()) {
            return Err(Codigo::TextoNoValido);
        }
        let (mut largo, mut leidos) = (0, 0);
        for c in caracteres(unidades) {
            leidos += c.len_utf8();
            if !espacio(c) {
                largo = leidos;
            }
        }
        Ok(Self { unidades, largo })
    }

    /// Añade el texto en UTF-8 a `salida`, que tiene que tener sitio para `largo` bytes.
    fn anadir(&self, salida: &mut Vec<u8>) {
        let fin = salida.len() + self.largo;
        for c in caracteres(self.unidades) {
            if salida.len() >= fin {
                break;
            }
            salida.extend_from_slice(c.encode_utf8(&mut [0; 4]).as_bytes());
        }
    }
}

/// Los caracteres del texto normalizado, con los espacios del final. Los sustitutos sueltos, que quien llama ya ha rechazado, se
/// saltan.
///
/// Límite con nombre: para ordenar una fila de marcas seguidas, el crate la guarda entera en memoria suya. El asignador la borra
/// al soltarla, pero no pasa por [`reservar`]: si ahí falta memoria, el proceso se cierra. En un texto de verdad son cuatro marcas
/// como mucho y no salen de la pila, donde no se borran.
fn caracteres(unidades: &[u16]) -> impl Iterator<Item = char> {
    let mut tras_retorno = false;
    char::decode_utf16(unidades.iter().copied())
        .filter_map(Result::ok)
        .nfc()
        .filter_map(move |c| match (replace(&mut tras_retorno, c == '\r'), c) {
            (true, '\n') => None,
            (_, '\r') => Some('\n'),
            _ => Some(c),
        })
        .skip_while(|&c| espacio(c))
}

/// Si el `trim` de Kotlin quita `c`. Todos caben en una unidad.
fn espacio(c: char) -> bool {
    u16::try_from(u32::from(c)).is_ok_and(es_espacio)
}

/// Lo que hay que firmar para el texto `unidades`, con sitio para el bloque entero: lo que recibe [`firmar`]. Los errores, en
/// el orden de hoy: [`Codigo::TextoNoValido`] y [`Codigo::DemasiadoLargo`].
pub(crate) fn preparar(unidades: &[u16]) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let texto = Normalizado::de(unidades)?;
    if texto.largo > MAXIMO_AL_FIRMAR {
        return Err(Codigo::DemasiadoLargo);
    }
    let mut mensaje = Zeroizing::new(Vec::new());
    reservar(
        &mut mensaje,
        ETIQUETA.len() + texto.largo + SEPARACION.len() + CARACTERES,
    )?;
    mensaje.extend_from_slice(ETIQUETA);
    texto.anadir(&mut mensaje);
    Ok(mensaje)
}

/// Firma con `quien` lo que da [`preparar`] y le pone la firma detrás: el bloque es lo que da [`bloque`].
pub(crate) fn firmar(quien: &Identidad, mensaje: &mut Vec<u8>) {
    let firma = quien.firmar(mensaje);
    mensaje.extend_from_slice(SEPARACION);
    base64::escribir(
        &[&firma_suelta(Tipo::FirmaDeTexto, &quien.ed(), &firma)],
        mensaje,
    );
}

/// El bloque firmado, en UTF-8, dentro de lo que ha firmado [`firmar`].
pub(crate) fn bloque(mensaje: &[u8]) -> &[u8] {
    mensaje.get(ETIQUETA.len()..).unwrap_or_default()
}

/// Comprueba el texto firmado `unidades` y da la clave de quien lo firmó y lo que firmó, del que [`bloque`] es el texto.
///
/// Los errores, en el orden de hoy: [`Codigo::DemasiadoGrande`], [`Codigo::SinPrefijo`], los de [`trozo_de_la_firma`], los de
/// [`comprobar_cabecera`], [`Codigo::TextoNoValido`] y [`Codigo::FirmaNoValida`]. Vale la última `SGS1:`: lo de antes es el texto,
/// aunque lleve otra.
pub(crate) fn verificar_texto(unidades: &[u16]) -> Result<([u8; 32], Zeroizing<Vec<u8>>), Codigo> {
    if unidades.len() > MAXIMO {
        return Err(Codigo::DemasiadoGrande);
    }
    let hasta = unidades
        .windows(PREFIJO.len())
        .rposition(|v| v == PREFIJO)
        .ok_or(Codigo::SinPrefijo)?;
    let suelta = trozo_de_la_firma(&unidades[hasta + PREFIJO.len()..])?;
    comprobar_cabecera(&suelta, Tipo::FirmaDeTexto)?;
    let (ed, firma) = partir(&suelta)?;
    let texto = Normalizado::de(&unidades[..hasta])?;
    let mut mensaje = Zeroizing::new(Vec::new());
    reservar(&mut mensaje, ETIQUETA.len() + texto.largo)?;
    mensaje.extend_from_slice(ETIQUETA);
    texto.anadir(&mut mensaje);
    if !verificar(&ed, &mensaje, &firma) {
        return Err(Codigo::FirmaNoValida);
    }
    Ok((ed, mensaje))
}

/// Los 101 bytes de la firma, que son los primeros 135 caracteres de `resto` sin contar los espacios que haya metido el chat.
/// Un carácter que no es de Base64url antes de completarlos, o que falten, es [`Codigo::Danado`]; después, algo que no sea un
/// espacio es [`Codigo::TextoTrasLaFirma`], porque quien lo lee creería que también está firmado; y si los bits que sobran no
/// son cero, [`Codigo::MarcasDesconocidas`] (Kotlin lo dice con otro texto que lo dañado, como hoy).
fn trozo_de_la_firma(resto: &[u16]) -> Result<Vec<u8>, Codigo> {
    let mut caracteres = [0; CARACTERES];
    let mut unidades = resto.iter().copied().filter(|&u| !es_espacio(u));
    for hueco in &mut caracteres {
        let es_de_base64 = |u: &u16| {
            u8::try_from(*u).is_ok_and(|c| c.is_ascii_alphanumeric() || c == b'-' || c == b'_')
        };
        *hueco = unidades.next().filter(es_de_base64).ok_or(Codigo::Danado)?;
    }
    if unidades.next().is_some() {
        return Err(Codigo::TextoTrasLaFirma);
    }
    let mut suelta = Vec::new();
    match base64::leer_canonico(caracteres.into_iter(), CARACTERES, &mut suelta) {
        Err(Codigo::Danado) => Err(Codigo::MarcasDesconocidas),
        otro => otro.map(|()| suelta),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn yo() -> Identidad {
        Identidad::desde_semilla(&[5; 32]).expect("vale")
    }

    fn utf16(t: &str) -> Vec<u16> {
        t.encode_utf16().collect()
    }

    fn firmado(t: &str) -> Result<String, Codigo> {
        let mut mensaje = preparar(&utf16(t))?;
        let sitio = mensaje.capacity();
        firmar(&yo(), &mut mensaje);
        assert_eq!(mensaje.capacity(), sitio, "una sola reserva");
        Ok(String::from_utf8(bloque(&mensaje).to_vec()).expect("UTF-8"))
    }

    fn comprobado(t: &[u16]) -> Result<String, Codigo> {
        let (ed, mensaje) = verificar_texto(t)?;
        assert_eq!(ed, yo().ed());
        Ok(String::from_utf8(bloque(&mensaje).to_vec()).expect("UTF-8"))
    }

    #[test]
    fn el_texto_que_viaja() {
        for (t, normal) in [
            ("", ""),
            (" \r\n\t ", ""),
            ("  uno\r\ndos\rtres\n\r\n ", "uno\ndos\ntres"),
            ("a\r\r\n\nb", "a\n\n\nb"),
            ("cafe\u{301} ", "café"),
            ("a\u{307}\u{323}", "\u{1ea1}\u{307}"),
            ("\u{1100}\u{1161}\u{11a8}", "각"),
            // Un espacio con una marca detrás no es del extremo, y U+0085 no es un espacio para Kotlin.
            (" \u{301}", "\u{301}"),
            ("\u{a0}x\u{85}\u{2028}", "x\u{85}"),
            ("SGS1:AAAA 🔐", "SGS1:AAAA 🔐"),
        ] {
            let b = firmado(t).expect("se firma");
            let (texto, firma) = b.rsplit_once("\nSGS1:").expect("la firma");
            assert_eq!((texto, firma.len()), (normal, 135), "{t:?}");
            assert_eq!(comprobado(&utf16(&b)), Ok(normal.into()));
            // Como lo devuelve un chat.
            let otro = format!(
                "\r\n {}\n{firma} \n",
                b[..b.len() - 135].replace('\n', "\r\n")
            );
            assert_eq!(comprobado(&utf16(&otro)), Ok(normal.into()));
        }
    }

    #[test]
    fn los_errores_en_su_orden() {
        let b = firmado("hola").expect("se firma");
        let con = |antes: &[u16], firma: &str| [antes, &utf16("SGS1:"), &utf16(firma)].concat();
        let firma = &b[b.len() - 135..];
        let hola = utf16("hola\n");
        assert_eq!(
            comprobado(&vec![0x78; MAXIMO + 1]),
            Err(Codigo::DemasiadoGrande)
        );
        assert_eq!(comprobado(&vec![0x78; MAXIMO]), Err(Codigo::SinPrefijo));
        assert_eq!(comprobado(&[]), Err(Codigo::SinPrefijo));
        for (f, codigo) in [
            (format!("*{firma} PD"), Codigo::Danado),
            (firma[1..].into(), Codigo::Danado),
            (String::new(), Codigo::Danado),
            (format!("{firma}."), Codigo::TextoTrasLaFirma),
            // Cada una lleva también los fallos de las siguientes: la cabecera cambiada y un bit que sobra.
            (format!("A{}_ PD", &firma[1..134]), Codigo::TextoTrasLaFirma),
            (format!("A{}_", &firma[1..134]), Codigo::MarcasDesconocidas),
            (format!("A{}", &firma[1..]), Codigo::FormatoNoCompatible),
        ] {
            assert_eq!(comprobado(&con(&[0xd800], &f)), Err(codigo), "{f}");
        }
        let mut otra = String::from(firma);
        otra.replace_range(80..81, if &firma[80..81] == "A" { "B" } else { "A" });
        assert_eq!(
            comprobado(&con(&[0xd800], &otra)),
            Err(Codigo::TextoNoValido)
        );
        assert_eq!(comprobado(&con(&hola, &otra)), Err(Codigo::FirmaNoValida));
        assert_eq!(comprobado(&con(&hola, firma)), Ok("hola".into()));
        // Vale la última firma, y la de antes es texto.
        assert_eq!(
            comprobado(&con(&utf16(&b), firma)),
            Err(Codigo::FirmaNoValida)
        );
    }

    #[test]
    fn al_firmar_primero_si_es_texto_y_despues_el_largo() {
        let mut largo = vec![0x61; MAXIMO_AL_FIRMAR];
        assert!(preparar(&largo).is_ok());
        largo.push(0x20);
        assert!(preparar(&largo).is_ok(), "el espacio del final no cuenta");
        largo.push(0x61);
        assert_eq!(preparar(&largo).err(), Some(Codigo::DemasiadoLargo));
        largo.push(0xdc00);
        assert_eq!(preparar(&largo).err(), Some(Codigo::TextoNoValido));
        assert_eq!(
            preparar(&vec![0xf1; MAXIMO / 2]).err(),
            Some(Codigo::DemasiadoLargo)
        );
    }

    #[test]
    fn sin_memoria() {
        use crate::prim::fallos::fallar_la;
        let b = utf16(&firmado("hola").expect("se firma"));
        fallar_la(1);
        assert_eq!(preparar(&utf16("hola")).err(), Some(Codigo::SinMemoria));
        for n in 1..=2 {
            fallar_la(n);
            assert_eq!(comprobado(&b), Err(Codigo::SinMemoria), "{n}");
        }
        fallar_la(3);
        assert!(comprobado(&b).is_ok());
        fallar_la(0);
    }
}
