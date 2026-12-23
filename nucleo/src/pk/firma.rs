// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Comprobar una firma de Ed25519 (RFC 8032), con la regla de la DD-1 (R16-2 y R17-4).

use ed25519_dalek::{Sha512, Signature, VerifyingKey};

/// La clave pública `ed`, si es la forma canónica de un punto de la curva que no es de orden pequeño: las mismas que admite
/// Bouncy Castle al leerlas. Quien tuviera una de orden pequeño en su tarjeta dejaría firmar por él a cualquiera.
fn clave(ed: &[u8]) -> Option<VerifyingKey> {
    let bytes: &[u8; 32] = ed.try_into().ok()?;
    let clave = VerifyingKey::from_bytes(bytes).ok()?;
    // `from_bytes` admite otras formas de escribir el mismo punto y las guarda tal cual: se vuelve a comprimir.
    let canonica = clave.to_edwards().compress().as_bytes() == bytes;
    (canonica && !clave.is_weak()).then_some(clave)
}

/// Si `ed` es una clave con la que se puede comprobar una firma ([`clave`]), para decirlo antes de leer un archivo.
pub(crate) fn es_clave(ed: &[u8]) -> bool {
    clave(ed).is_some()
}

/// Si `firma` es la de `mensaje` con la clave `ed` (Ed25519 puro). Una clave o una firma que no miden lo que deben o no
/// valen dan `false`. Es la única función de verificación del núcleo, con [`verificar_ph`]: ninguna otra llama al crate.
///
/// Diferencia admitida con `v2.1.2` (DD-1): se rechaza además una firma cuya clave o cuyo R tienen una parte de orden pequeño y
/// que solo cuadra multiplicando por el cofactor. Ninguna hecha por Clavero es así.
pub(crate) fn verificar(ed: &[u8], mensaje: &[u8], firma: &[u8]) -> bool {
    let (Some(clave), Ok(firma)) = (clave(ed), Signature::from_slice(firma)) else {
        return false;
    };
    clave.verify_strict(mensaje, &firma).is_ok()
}

/// [`verificar`] para Ed25519ph: `resumen` es el SHA-512 de los datos, sin terminar, y `contexto` va sin el byte 0 final.
pub(crate) fn verificar_ph(ed: &[u8], contexto: &[u8], resumen: Sha512, firma: &[u8]) -> bool {
    let (Some(clave), Ok(firma)) = (clave(ed), Signature::from_slice(firma)) else {
        return false;
    };
    // El largo se mira aquí porque el crate lo da por comprobado (`debug_assert`).
    contexto.len() <= 255
        && clave
            .verify_prehashed_strict(resumen, Some(contexto), &firma)
            .is_ok()
}

#[cfg(test)]
mod tests {
    use super::*;

    /// La regla de la clave por sí sola. Con una firma no se ve: `verify_strict` ya rechaza las de orden pequeño, y nadie
    /// puede fabricar una que cuadre con una clave no canónica (el límite con nombre de `FirmasDiferencialTest`).
    #[test]
    fn la_clave_es_canonica_y_no_de_orden_pequeno() {
        let mut del_crate = 0;
        // p + y, con y de 0 a 18, y los dos signos: lo que cabe en 255 bits sin ser canónico.
        for y in 0..=18 {
            for signo in [0x7f, 0xff] {
                let mut ed = [0xff; 32];
                (ed[0], ed[31]) = (0xed + y, signo);
                del_crate += usize::from(VerifyingKey::from_bytes(&ed).is_ok());
                assert!(clave(&ed).is_none(), "p + {y}, {signo:x}");
            }
        }
        assert!(del_crate > 10, "el crate admite {del_crate}");
        // El neutro (orden 1), y = -1 (orden 2) y los dos de y = 0 (orden 4), en su forma canónica.
        let neutro: [u8; 32] = core::array::from_fn(|i| u8::from(i == 0));
        let mut menos_uno = [0xff; 32];
        (menos_uno[0], menos_uno[31]) = (0xec, 0x7f);
        let mut cuatro = [0; 32];
        cuatro[31] = 0x80;
        for ed in [neutro, menos_uno, [0; 32], cuatro] {
            let k = VerifyingKey::from_bytes(&ed).expect("es un punto");
            assert_eq!(k.to_edwards().compress().as_bytes(), &ed, "canónica");
            assert!(clave(&ed).is_none());
        }
        let buena = ed25519_dalek::SigningKey::from_bytes(&[3; 32]).verifying_key();
        assert_eq!(clave(buena.as_bytes()), Some(buena));
    }
}
