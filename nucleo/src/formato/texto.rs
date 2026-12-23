// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! `SG1:` (`encryptText` y `decryptText` de `crypto/Crypto.kt`): el prefijo y, en Base64url sin relleno, la [`Cabecera`],
//! el cifrado y su etiqueta. La cabecera entera son los datos asociados.

use zeroize::Zeroizing;

use super::base64;
use super::cabecera::{Cabecera, Clase, LARGO_MAXIMO, Nonce, Secreta, derivar};
use crate::error::Codigo;
use crate::prim::aead;
use crate::prim::reservar;

/// Con lo que empieza todo texto cifrado (`TEXT_PREFIX`).
const PREFIJO: &[u8] = b"SG1:";

/// Si Kotlin quitaría `unidad` como espacio (`Char.isWhitespace`) **en Android**: los que meten los chats y los correos al
/// partir un texto. La lista es fija. Es la de la JVM más U+180E, que en Android también es un espacio y en la JVM no
/// (R35-1: manda Android). La variante `pruebaAbort` la compara con Android en las 65 536 unidades, y
/// `TextoDiferencialTest.espaciosDeKotlin`, con la JVM.
pub(crate) const fn es_espacio(unidad: u16) -> bool {
    matches!(
        unidad,
        0x09..=0x0D
            | 0x1C..=0x20
            | 0xA0
            | 0x1680
            | 0x180E
            | 0x2000..=0x200A
            | 0x2028
            | 0x2029
            | 0x202F
            | 0x205F
            | 0x3000
    )
}

/// Cifra `claro` y da el token en ASCII. Cifra en el propio `claro`, que tiene que venir con sitio para las etiquetas
/// ([`aead::Alg::etiquetas`]). Los errores, en el orden de hoy: el coste ([`Codigo::KdfParametrosInvalidos`]) y los de
/// [`derivar`].
pub(crate) fn cifrar(
    mut claro: Zeroizing<Vec<u8>>,
    cabecera: &Cabecera,
    secreta: &Secreta<'_>,
    monton_kib: u64,
) -> Result<Vec<u8>, Codigo> {
    let (bytes, n) = cabecera.escribir()?;
    let aad = &bytes[..n];
    let Nonce::Texto(nonce) = &cabecera.nonce else {
        return Err(Codigo::Interno);
    };
    let clave = derivar(cabecera, secreta, monton_kib)?;
    aead::sellar_en_sitio(cabecera.alg, &clave, nonce, aad, &mut claro)?;
    drop(clave);
    let caracteres = aad
        .len()
        .checked_add(claro.len())
        .and_then(base64::largo)
        .and_then(|c| c.checked_add(PREFIJO.len()))
        .ok_or(Codigo::SinMemoria)?;
    let mut token = Vec::new();
    reservar(&mut token, caracteres)?;
    token.extend_from_slice(PREFIJO);
    base64::escribir(&[aad, &claro], &mut token);
    Ok(token)
}

/// Lo que lleva un token, sin los espacios de fuera ni de dentro, tampoco los del prefijo: [`Codigo::SinPrefijo`] o
/// [`Codigo::Danado`] si no lo es. Va en `Zeroizing` porque [`abrir`] descifra en él.
pub(crate) fn decodificar(token: &[u16]) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let mut limpio = token.iter().copied().filter(|&u| !es_espacio(u));
    if !limpio
        .by_ref()
        .take(PREFIJO.len())
        .eq(PREFIJO.iter().map(|&b| u16::from(b)))
    {
        return Err(Codigo::SinPrefijo);
    }
    let mut sellado = Zeroizing::new(Vec::new());
    base64::leer_como_el_jdk(limpio, token.len(), &mut sellado)?;
    Ok(sellado)
}

/// Abre lo que da [`decodificar`], en el mismo búfer. Los errores, en el orden de hoy: los de [`Cabecera::leer`], más
/// corto que sus etiquetas ([`Codigo::Autenticacion`]), los de [`derivar`] y la etiqueta (el mismo que el segundo).
///
/// Los datos asociados son los bytes recibidos, no los que daría la cabecera al escribirla de nuevo: con una clave el
/// coste no se mira, y podría no ser cero. Los bytes que salen no tienen por qué ser UTF-8: eso lo decide Kotlin.
pub(crate) fn abrir(
    mut sellado: Zeroizing<Vec<u8>>,
    secreta: &Secreta<'_>,
    monton_kib: u64,
) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let (cabecera, n) = Cabecera::leer(&sellado, Clase::Texto, monton_kib)?;
    let Nonce::Texto(nonce) = &cabecera.nonce else {
        return Err(Codigo::Interno);
    };
    let mut aad = [0u8; LARGO_MAXIMO];
    let aad = &mut aad[..n];
    aad.copy_from_slice(&sellado[..n]);
    sellado.drain(..n);
    if sellado.len() < cabecera.alg.etiquetas() {
        return Err(Codigo::Autenticacion);
    }
    let clave = derivar(&cabecera, secreta, monton_kib)?;
    aead::abrir_en_sitio(cabecera.alg, &clave, nonce, aad, &mut sellado)?;
    Ok(sellado)
}

#[cfg(test)]
mod tests {
    use zeroize::Zeroizing;

    use super::{abrir, cifrar, decodificar, es_espacio};
    use crate::error::Codigo;
    use crate::formato::cabecera::{Cabecera, Derivacion, Nonce, Secreta};
    use crate::prim::aead::Alg;
    use crate::prim::contrasena::Uso;
    use crate::prim::fallos;
    use crate::prim::kdf::Coste;

    const MONTON: u64 = 1024 * 1024;
    const CLAVE: [u8; 32] = [7; 32];

    fn cabecera(alg: Alg, derivacion: Derivacion) -> Cabecera {
        Cabecera {
            alg,
            derivacion,
            sal: [1; 16],
            nonce: Nonce::Texto([2; 12]),
        }
    }

    fn con_sitio(datos: &[u8]) -> Zeroizing<Vec<u8>> {
        let mut v = Zeroizing::new(Vec::with_capacity(datos.len() + 48));
        v.extend_from_slice(datos);
        v
    }

    fn token(alg: Alg, datos: &[u8]) -> String {
        let c = cabecera(alg, Derivacion::Directa);
        let t = cifrar(con_sitio(datos), &c, &Secreta::Clave(&CLAVE), MONTON);
        String::from_utf8(t.unwrap_or_default()).unwrap_or_default()
    }

    fn abierto(token: &str, secreta: &Secreta<'_>) -> Result<Vec<u8>, Codigo> {
        let unidades: Vec<u16> = token.encode_utf16().collect();
        abrir(decodificar(&unidades)?, secreta, MONTON).map(|v| v.to_vec())
    }

    #[test]
    fn texto_de_ida_y_vuelta() {
        for alg in [Alg::Aes256Gcm, Alg::ChaCha20Poly1305, Alg::Cascada] {
            for n in [0usize, 1, 2, 3, 100] {
                let datos = vec![0xEE; n];
                let t = token(alg, &datos);
                assert!(t.starts_with("SG1:"));
                assert_eq!(abierto(&t, &Secreta::Clave(&CLAVE)), Ok(datos));
            }
        }
    }

    /// Los espacios se quitan de cualquier sitio; otra cosa delante, no.
    #[test]
    fn texto_con_espacios() {
        let t = token(Alg::ChaCha20Poly1305, b"hola");
        let partido: String = t
            .chars()
            .flat_map(|c| ['\u{3000}', c, '\r', '\n'])
            .collect();
        assert_eq!(
            abierto(&partido, &Secreta::Clave(&CLAVE)),
            Ok(b"hola".to_vec())
        );
        for malo in ["", "SG1", "sg1:AAAA", "\u{200B}SG1:AAAA", "SG2:AAAA"] {
            assert_eq!(
                abierto(malo, &Secreta::Clave(&CLAVE)),
                Err(Codigo::SinPrefijo),
                "{malo}"
            );
        }
    }

    /// R35-1: las 29, una a una. Otra más o una menos cambia qué textos se abren y qué se firma.
    #[test]
    fn texto_espacios_de_android() {
        let lista: Vec<u16> = (0..=u16::MAX).filter(|&u| es_espacio(u)).collect();
        assert_eq!(
            lista,
            [
                0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x1C, 0x1D, 0x1E, 0x1F, 0x20, 0xA0, 0x1680, 0x180E,
                0x2000, 0x2001, 0x2002, 0x2003, 0x2004, 0x2005, 0x2006, 0x2007, 0x2008, 0x2009,
                0x200A, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000
            ]
        );
    }

    /// Dos fallos a la vez: sale el del primero que se mira.
    #[test]
    fn texto_errores_en_orden() {
        let clave = Secreta::Clave(&CLAVE);
        let suelto = [0xD800u16];
        let contrasena = Secreta::Contrasena(&suelto, Uso::Existente);
        let t = token(Alg::Cascada, b"");
        for (cual, dado, espera) in [
            ("SG1:A+", &clave, Codigo::Danado),
            ("SG1:", &clave, Codigo::FormatoNoCompatible),
            // Le falta un byte de las tres etiquetas: antes que el tipo de secreto.
            (&t[..t.len() - 2], &contrasena, Codigo::Autenticacion),
            // El tipo de secreto, antes que la contraseña que no es texto.
            (&t[..], &contrasena, Codigo::PideClave),
        ] {
            assert_eq!(abierto(cual, dado), Err(espera), "{cual}");
        }
        let coste = |pasadas| {
            Derivacion::Argon2id(Coste {
                memoria_kib: 8,
                iteraciones: pasadas,
                paralelismo: 1,
            })
        };
        for (pasadas, espera) in [
            (0, Codigo::KdfParametrosInvalidos),
            (1, Codigo::ContrasenaNoEsTexto),
        ] {
            let c = cabecera(Alg::Aes256Gcm, coste(pasadas));
            let r = cifrar(
                con_sitio(b"x"),
                &c,
                &Secreta::Contrasena(&suelto, Uso::Nueva),
                MONTON,
            );
            assert_eq!(r.err(), Some(espera));
        }
    }

    /// El coste de una clave no se mira, pero autentica tal como llega.
    #[test]
    fn texto_datos_asociados_recibidos() {
        let t = token(Alg::ChaCha20Poly1305, b"hola");
        let unidades: Vec<u16> = t.encode_utf16().collect();
        let mut crudo = decodificar(&unidades).unwrap_or_default();
        crudo[6] = 1;
        assert_eq!(
            abrir(crudo, &Secreta::Clave(&CLAVE), MONTON).err(),
            Some(Codigo::Autenticacion)
        );
    }

    /// Las reservas de fuera de la derivación son `SinMemoria`: el texto leído y el token.
    #[test]
    fn texto_sin_memoria() {
        let clave = Secreta::Clave(&CLAVE);
        let c = cabecera(Alg::ChaCha20Poly1305, Derivacion::Directa);
        let t = token(Alg::ChaCha20Poly1305, b"hola");
        fallos::fallar_la(1);
        let r = cifrar(con_sitio(b"hola"), &c, &clave, MONTON).err();
        fallos::fallar_la(0);
        assert_eq!(r, Some(Codigo::SinMemoria));
        fallos::fallar_la(1);
        let r = abierto(&t, &clave).err();
        fallos::fallar_la(0);
        assert_eq!(r, Some(Codigo::SinMemoria));
    }
}
