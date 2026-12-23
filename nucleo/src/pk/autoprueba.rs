// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Lo que calculan los tres casos de la clave pública de la autoprueba ([`crate::prim::autoprueba`]). Pasan por las mismas
//! funciones que los mensajes, los archivos y las firmas, y las firmas y HPKE comprueban también lo que hay que rechazar. Los vectores
//! son públicos o inventados: ninguna clave es de nadie.

use ed25519_dalek::{Digest, Sha512};

use super::firma::{verificar, verificar_ph};
use super::hpke::{ClaveDestinatario, ETIQUETA, enviar};
use super::identidad::Identidad;
use super::texto_firmado;
use crate::error::Codigo;
use crate::prim::autoprueba::{cierto, hex, hex_de};
use crate::prim::reservar;
use crate::prim::resumen::{Resumen, resumir};

/// La firma de Ed25519 (RFC 8032, TEST 3) y, detrás, la de Ed25519ph (TEST abc, sin contexto). Cada una se comprueba, y con un
/// bit cambiado se rechaza.
pub(crate) fn ed25519() -> Result<Vec<u8>, Codigo> {
    let yo = Identidad::con_claves(
        &hex_de("c5aa8df43f9f837bedb7442f31dcb7b166d38535076f094b85ce3a2e0b4458f7")?,
        &[1; 32],
    )?;
    let mensaje = [0xaf, 0x82];
    let pura = yo.firmar(&mensaje);
    cierto(verificar(&yo.ed(), &mensaje, &pura))?;
    cierto(!verificar(&yo.ed(), &mensaje, &con_un_bit(pura)))?;

    let yo = Identidad::con_claves(
        &hex_de("833fe62409237b9d62ec77587520911e9a759cec1d19755b7da901b96dca3d42")?,
        &[1; 32],
    )?;
    let datos = Sha512::new_with_prefix(b"abc");
    let ph = yo.firmar_ph(b"", datos.clone())?;
    cierto(verificar_ph(&yo.ed(), b"", datos.clone(), &ph))?;
    cierto(!verificar_ph(&yo.ed(), b"", datos, &con_un_bit(ph)))?;
    Ok([pura, ph].concat())
}

fn con_un_bit(mut firma: [u8; 64]) -> [u8; 64] {
    firma[0] ^= 1;
    firma
}

/// HPKE con X-Wing: el vector A.5 de `draft-ietf-hpke-pq-05`, por los dos lados. Da el SHA-256 de la encapsulación, sus últimos
/// 32 bytes (la parte de X25519), lo sellado y la clave exportada. Lo que se ha sellado se abre y da la misma clave, y con un bit
/// cambiado no se abre.
pub(crate) fn hpke() -> Result<Vec<u8>, Codigo> {
    let info =
        hex("34663634363532303666366532303631323034373732363536333639363136653230353537323665")?;
    let ikm_e = hex_de(
        "c82228383c9fb887f7d8b332c28262024eda5b6b0ecd2325fe662daffc0594fa\
         d4990e7c8d13812137d06ba7017453de675ab0388d418853617f3ca58cc5daf3",
    )?;
    let aad = hex("436f756e742d30")?;
    let texto = hex(
        "34323635363137353734373932303639373332303734373237353734363832633230\
         373437323735373436383230363236353631373537343739",
    )?;
    let para_exportar = hex("70736575646f72616e646f6d30")?;
    let yo = Identidad::con_claves(
        &[1; 32],
        &hex_de("b6bfa0299b955e85224df2e468f29eeab377ff3b96d4462b39447a22d32b91be")?,
    )?;

    let (enc, mut emisor) = enviar(&ClaveDestinatario::leer(&yo.kem())?, &info, &ikm_e)?;
    let mut sellado = Vec::new();
    reservar(&mut sellado, texto.len() + ETIQUETA)?;
    sellado.extend_from_slice(&texto);
    emisor.sellar(&aad, &mut sellado)?;
    let mut clave = [0; 32];
    emisor.exportar(&para_exportar, &mut clave)?;

    let mut receptor = yo.recibir(&enc, &info)?;
    let mut suya = [0; 32];
    receptor.exportar(&para_exportar, &mut suya)?;
    cierto(suya == clave)?;
    cierto(receptor.abrir(&aad, &mut sellado.clone())? == texto)?;
    let mut malo = sellado.clone();
    malo[0] ^= 1;
    cierto(yo.recibir(&enc, &info)?.abrir(&aad, &mut malo) == Err(Codigo::NoEsParaTi))?;

    let resumen = resumir(Resumen::Sha256, &enc)?;
    Ok([&resumen[..], &enc[enc.len() - 32..], &sellado, &clave].concat())
}

/// Lo que se firma de un texto que el NFC cambia: una letra con su tilde, el ángstrom, una sílaba coreana, dos marcas en otro orden
/// y dos letras que nunca se componen, una de ellas fuera del plano básico.
pub(crate) fn nfc() -> Result<Vec<u8>, Codigo> {
    let texto = "e\u{301} \u{212b} \u{1112}\u{1161}\u{11ab} q\u{307}\u{323} \u{958} \u{1d15e}";
    let unidades: Vec<u16> = texto.encode_utf16().collect();
    texto_firmado::preparar(&unidades).map(|v| v.to_vec())
}
