// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El sobre de la bóveda (`VaultCrypto` de `vault/Vault.kt`), de las versiones 2 a 4: la clave de los datos (DEK),
//! envuelta con la que sale de la maestra (KEK), y los datos, sellados con la DEK. Todo con AES-256-GCM, y cada sellado es
//! *nonce* ‖ cifrado ‖ etiqueta. La KEK nace y se borra aquí.
//!
//! El JSON del archivo y el Base64 de sus campos son de Kotlin. Lo que está a la vista en el archivo va en los datos
//! asociados ([`aad_clave`] y [`aad_datos`]) tal como lo trae, sin volver a escribirlo: el texto de la sal, el formato y la
//! versión, aunque no se conozcan. Quien mira si se conocen es `unlock`, en Kotlin.

use std::io::Write;

use zeroize::Zeroizing;

use crate::error::Codigo;
use crate::prim::aead::{Alg, abrir_en_sitio, sellar_en_sitio};
use crate::prim::contrasena::Uso;
use crate::prim::kdf::{Coste, LARGO_SAL, derivar_contrasena};
use crate::prim::reservar;

/// Los bytes de una clave (`KEY_BYTES`).
const CLAVE: usize = 32;
/// Los bytes del *nonce* que va delante (`NONCE_BYTES`).
const NONCE: usize = 12;
/// Los de la etiqueta de AES-256-GCM (`TAG_BYTES`).
const ETIQUETA: usize = 16;
/// Lo que crecen unos datos al sellarlos: el sitio con el que tienen que llegar a [`sellar_datos`].
pub(crate) const SITIO: usize = NONCE + ETIQUETA;

/// La versión de un archivo que no la dice (`VERSION_UNKNOWN`).
const SIN_VERSION: i32 = 0;

/// Los campos a la vista de un `VaultFile`.
pub(crate) struct Campos<'a> {
    /// El formato, tal cual en UTF-8.
    pub(crate) formato: &'a [u8],
    /// La versión que dice el archivo, o [`SIN_VERSION`].
    pub(crate) version: i32,
    /// La memoria (KiB), las pasadas y los carriles de Argon2id.
    pub(crate) kdf: (i32, i32, i32),
    /// El texto Base64 de la sal, tal cual en UTF-8.
    pub(crate) sal: &'a [u8],
    /// `revision`.
    pub(crate) revision: i64,
    /// `masterCheckedAt`.
    pub(crate) revisada: i64,
}

/// Los datos asociados de la clave envuelta, como si el archivo fuera de la versión `version` (`keyAad`).
pub(crate) fn aad_clave(c: &Campos<'_>, version: i32) -> Result<Vec<u8>, Codigo> {
    aad(c, b"-key-v2", version, &[])
}

/// Los de los datos, que llevan además la revisión y la última vez que se vio la maestra (`dataAad`).
pub(crate) fn aad_datos(c: &Campos<'_>, version: i32) -> Result<Vec<u8>, Codigo> {
    aad(c, b"-data-v2", version, &[c.revision, c.revisada])
}

/// Los campos, unidos por un byte 0: el formato con `que` detrás, el formato, la versión, el coste, el texto de la sal y
/// `mas`. Los números van en decimal y con signo, como `toString` de Kotlin. Una sola reserva, que basta siempre: lo que
/// mide el archivo lo decide quien lo escribe.
fn aad(c: &Campos<'_>, que: &[u8], version: i32, mas: &[i64]) -> Result<Vec<u8>, Codigo> {
    /// Lo más que ocupa un número con su 0 delante (`i64::MIN`, 20).
    const NUMERO: usize = 21;
    let (memoria, pasadas, carriles) = c.kdf;
    // El 0 de delante del formato y el de la sal, los cuatro primeros números y los de `mas`.
    let largo = c
        .formato
        .len()
        .checked_mul(2)
        .and_then(|n| n.checked_add(que.len() + 2 + NUMERO * (4 + mas.len())))
        .and_then(|n| n.checked_add(c.sal.len()))
        .ok_or(Codigo::SinMemoria)?;
    let mut v = Vec::new();
    reservar(&mut v, largo)?;
    v.extend_from_slice(c.formato);
    v.extend_from_slice(que);
    v.push(0);
    v.extend_from_slice(c.formato);
    for n in [version, memoria, pasadas, carriles] {
        write!(v, "\0{n}").map_err(|_| Codigo::Interno)?;
    }
    v.push(0);
    v.extend_from_slice(c.sal);
    for n in mas {
        write!(v, "\0{n}").map_err(|_| Codigo::Interno)?;
    }
    Ok(v)
}

/// Abre `sellado` en su sitio con `clave` y la primera versión del archivo que lo autentica, que da: la que dice, sea la
/// que sea, y sin ella la 3 y la 2 (`candidates`), nunca la 4, que siempre se dice. Lo que no abre es
/// [`Codigo::Autenticacion`], también lo más corto que un *nonce* y una etiqueta. La clave se pide en el tipo que se borra,
/// aquí y en [`sellar`]: sacarla de él no compila.
fn abrir(
    clave: &Zeroizing<[u8; CLAVE]>,
    c: &Campos<'_>,
    aad: fn(&Campos<'_>, i32) -> Result<Vec<u8>, Codigo>,
    sellado: &mut Vec<u8>,
) -> Result<i32, Codigo> {
    if sellado.len() < SITIO {
        return Err(Codigo::Autenticacion);
    }
    let mut nonce = [0u8; NONCE];
    nonce.copy_from_slice(&sellado[..NONCE]);
    sellado.drain(..NONCE);
    let dicha = [c.version];
    let versiones: &[i32] = if c.version == SIN_VERSION {
        &[3, 2]
    } else {
        &dicha
    };
    for &version in versiones {
        // Una etiqueta que no autentica deja el búfer como estaba: se prueba la siguiente sin otra copia.
        match abrir_en_sitio(Alg::Aes256Gcm, clave, &nonce, &aad(c, version)?, sellado) {
            Err(Codigo::Autenticacion) => {}
            r => return r.map(|()| version),
        }
    }
    Err(Codigo::Autenticacion)
}

/// Sella `claro` en su sitio con `clave` y le pone el *nonce* delante. `claro` tiene que venir con [`SITIO`] libre.
fn sellar(
    clave: &Zeroizing<[u8; CLAVE]>,
    nonce: &[u8; NONCE],
    aad: &[u8],
    claro: &mut Vec<u8>,
) -> Result<(), Codigo> {
    if claro.capacity() - claro.len() < SITIO {
        return Err(Codigo::Interno);
    }
    sellar_en_sitio(Alg::Aes256Gcm, clave, nonce, aad, claro)?;
    claro.extend_from_slice(nonce);
    claro.rotate_right(NONCE);
    Ok(())
}

/// La clave de los datos (`unlock`): deriva la KEK de la maestra y abre `envuelta` con ella. Los errores, en el orden de
/// hoy: los de [`derivar_contrasena`] y, después, [`Codigo::Autenticacion`], que es el de una maestra mala, el de un
/// archivo tocado y el de una clave que no mide [`CLAVE`] bytes.
pub(crate) fn abrir_clave(
    maestra: &[u16],
    sal: &[u8; LARGO_SAL],
    monton_kib: u64,
    c: &Campos<'_>,
    mut envuelta: Zeroizing<Vec<u8>>,
) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let kek = derivar_contrasena(maestra, Uso::Existente, sal, &coste(c)?, monton_kib)?;
    abrir(&kek, c, aad_clave, &mut envuelta)?;
    if envuelta.len() != CLAVE {
        return Err(Codigo::Autenticacion);
    }
    #[cfg(feature = "canario")]
    crate::canario::apuntar_claves(&kek, &envuelta);
    Ok(envuelta)
}

/// Envuelve `dek` con la KEK de la maestra (`wrap`) para un archivo con los campos `c`.
pub(crate) fn envolver_clave(
    maestra: &[u16],
    uso: Uso,
    sal: &[u8; LARGO_SAL],
    monton_kib: u64,
    c: &Campos<'_>,
    dek: &[u8; CLAVE],
    nonce: &[u8; NONCE],
) -> Result<Vec<u8>, Codigo> {
    let kek = derivar_contrasena(maestra, uso, sal, &coste(c)?, monton_kib)?;
    let mut buf = Zeroizing::new(Vec::new());
    reservar(&mut buf, CLAVE + SITIO)?;
    buf.extend_from_slice(dek);
    sellar(&kek, nonce, &aad_clave(c, c.version)?, &mut buf)?;
    #[cfg(feature = "canario")]
    crate::canario::apuntar_claves(&kek, dek);
    // Ya es cifrado: sale del `Zeroizing` sin otra copia.
    Ok(core::mem::take(&mut *buf))
}

/// Los datos en claro, en el mismo búfer, y la versión con la que abren ([`abrir`]).
pub(crate) fn abrir_datos(
    dek: &Zeroizing<[u8; CLAVE]>,
    c: &Campos<'_>,
    mut sellado: Zeroizing<Vec<u8>>,
) -> Result<(Zeroizing<Vec<u8>>, i32), Codigo> {
    let version = abrir(dek, c, aad_datos, &mut sellado)?;
    Ok((sellado, version))
}

/// Sella los datos en su propio búfer, que tiene que venir con [`SITIO`] libre ([`Codigo::Interno`] si no).
pub(crate) fn sellar_datos(
    dek: &Zeroizing<[u8; CLAVE]>,
    c: &Campos<'_>,
    mut claro: Zeroizing<Vec<u8>>,
    nonce: &[u8; NONCE],
) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    sellar(dek, nonce, &aad_datos(c, c.version)?, &mut claro)?;
    Ok(claro)
}

fn coste(c: &Campos<'_>) -> Result<Coste, Codigo> {
    let (memoria, pasadas, carriles) = c.kdf;
    Coste::del_puente(memoria, pasadas, carriles)
}

#[cfg(test)]
mod tests {
    use zeroize::Zeroizing;

    use super::{
        Campos, SITIO, aad_clave, aad_datos, abrir_clave, abrir_datos, envolver_clave, sellar_datos,
    };
    use crate::asignador::pruebas::borrados;
    use crate::error::Codigo;
    use crate::prim::contrasena::Uso;
    use crate::prim::{fallos, hex};

    const MONTON: u64 = 1024 * 1024;
    const DEK: [u8; 32] = [7; 32];
    const NONCE: [u8; 12] = [9; 12];

    /// Los de `vault-1.1.json` (versión 2) y `vault-2.1.2.json` (versión 4), de `app/src/test/resources/seguridad`.
    fn de_la_11() -> Campos<'static> {
        Campos {
            formato: b"seguridad-vault",
            version: 2,
            kdf: (1024, 1, 1),
            sal: b"i/l9M+iEMMvShkbvqo34XA==",
            revision: 3,
            revisada: 1_790_000_000_000,
        }
    }

    fn de_la_212() -> Campos<'static> {
        Campos {
            formato: b"seguridad-vault",
            version: 4,
            kdf: (65_536, 3, 1),
            sal: b"zlpBT1v+pXBY8dm3jB3Rww==",
            revision: 1,
            revisada: 1_800_000_000_000,
        }
    }

    fn clave() -> Zeroizing<[u8; 32]> {
        Zeroizing::new(DEK)
    }

    fn maestra(texto: &str) -> Vec<u16> {
        texto.encode_utf16().collect()
    }

    fn con_sitio(datos: &[u8]) -> Zeroizing<Vec<u8>> {
        let mut v = Zeroizing::new(Vec::with_capacity(datos.len() + SITIO));
        v.extend_from_slice(datos);
        v
    }

    fn sellados(c: &Campos<'_>, datos: &[u8]) -> Zeroizing<Vec<u8>> {
        sellar_datos(&clave(), c, con_sitio(datos), &NONCE).unwrap_or_default()
    }

    /// Los datos asociados de los dos archivos, sacados de ellos con otro programa.
    #[test]
    fn aad_como_la_212() {
        for (c, clave, datos) in [
            (
                de_la_11(),
                "7365677572696461642d7661756c742d6b65792d7632007365677572696461642d7661756c74003200313032340031003100692f6c394d2b69454d4d7653686b6276716f333458413d3d",
                "7365677572696461642d7661756c742d646174612d7632007365677572696461642d7661756c74003200313032340031003100692f6c394d2b69454d4d7653686b6276716f333458413d3d00330031373930303030303030303030",
            ),
            (
                de_la_212(),
                "7365677572696461642d7661756c742d6b65792d7632007365677572696461642d7661756c74003400363535333600330031007a6c70425431762b7058425938646d336a42335277773d3d",
                "7365677572696461642d7661756c742d646174612d7632007365677572696461642d7661756c74003400363535333600330031007a6c70425431762b7058425938646d336a42335277773d3d00310031383030303030303030303030",
            ),
        ] {
            assert_eq!(aad_clave(&c, c.version), Ok(hex(clave)));
            assert_eq!(aad_datos(&c, c.version), Ok(hex(datos)));
        }
    }

    /// Los números con signo, la sal y el formato que trae el archivo, y una sola reserva que basta también con los más
    /// largos.
    #[test]
    fn aad_en_los_limites() {
        let c = Campos {
            formato: "otro ñ".as_bytes(),
            version: 5,
            kdf: (i32::MIN, i32::MIN, i32::MIN),
            sal: b"A",
            revision: i64::MIN,
            revisada: i64::MIN,
        };
        let (n, l) = (i32::MIN, i64::MIN);
        let clave = format!("otro ñ-key-v2\0otro ñ\0{n}\0{n}\0{n}\0{n}\0A");
        assert_eq!(aad_clave(&c, n).as_deref(), Ok(clave.as_bytes()));
        let antes = borrados();
        let datos = aad_datos(&c, n).unwrap_or_default();
        assert_eq!(borrados(), antes, "no ha vuelto a pedir memoria");
        let espera = format!("otro ñ-data-v2\0otro ñ\0{n}\0{n}\0{n}\0{n}\0A\0{l}\0{l}");
        assert_eq!(datos, espera.as_bytes());
    }

    /// La clave envuelta de `vault-1.1.json`, que escribió la 1.1.1: la versión que dice, o ninguna.
    #[test]
    #[cfg_attr(miri, ignore = "un Argon2id entero es demasiado lento en Miri")]
    fn abre_la_clave_de_la_11() {
        let sal = <[u8; 16]>::try_from(hex("8bf97d33e88430cbd28646efaa8df85c")).unwrap_or_default();
        let envuelta = hex(
            "de14c8152fffd97a0a32187929a3e17affe1f41650e9b1ecb21db1182ee6c0d6819f8266f4e676d94d25a16eaac5db1923f19f0e445d738f14a4e2f5",
        );
        let abrir = |c: &Campos<'_>, clave: &str, e: &[u8]| {
            abrir_clave(&maestra(clave), &sal, MONTON, c, Zeroizing::new(e.to_vec()))
                .map(|v| v.to_vec())
        };
        let dek = abrir(&de_la_11(), "maestra-de-prueba", &envuelta);
        assert_eq!(dek.as_ref().map(Vec::len), Ok(32));
        let con = |version| Campos {
            version,
            ..de_la_11()
        };
        assert_eq!(abrir(&con(0), "maestra-de-prueba", &envuelta), dek);
        for version in [1, 3, 4, 5, -1] {
            let r = abrir(&con(version), "maestra-de-prueba", &envuelta);
            assert_eq!(r, Err(Codigo::Autenticacion), "versión {version}");
        }
        for (clave, e) in [
            ("maestra-de-prueb", &envuelta[..]),
            ("maestra-de-prueba", &envuelta[..59]),
            ("maestra-de-prueba", &envuelta[..27]),
            ("maestra-de-prueba", &[]),
        ] {
            assert_eq!(abrir(&de_la_11(), clave, e), Err(Codigo::Autenticacion));
        }
    }

    #[test]
    #[cfg_attr(miri, ignore = "un Argon2id entero es demasiado lento en Miri")]
    fn clave_de_ida_y_vuelta() {
        let c = Campos {
            kdf: (8, 1, 1),
            ..de_la_212()
        };
        let sal = [3; 16];
        let m = maestra("m");
        let e = envolver_clave(&m, Uso::Nueva, &sal, MONTON, &c, &DEK, &NONCE).unwrap_or_default();
        assert_eq!((e.len(), &e[..12]), (32 + SITIO, &NONCE[..]));
        let dek = abrir_clave(&m, &sal, MONTON, &c, Zeroizing::new(e.clone())).unwrap_or_default();
        assert_eq!(dek[..], DEK);
        // La sal no entra dos veces: con otra derivada y el mismo texto, no abre.
        let r = abrir_clave(&m, &[4; 16], MONTON, &c, Zeroizing::new(e)).err();
        assert_eq!(r, Some(Codigo::Autenticacion));
    }

    /// Una clave bien envuelta que no mide 32 bytes no es una clave: se dice como unos datos dañados.
    #[test]
    #[cfg_attr(miri, ignore = "un Argon2id entero es demasiado lento en Miri")]
    fn una_clave_de_otro_largo() {
        let c = Campos {
            kdf: (8, 1, 1),
            ..de_la_212()
        };
        let m = maestra("m");
        let kek = crate::prim::kdf::derivar_contrasena(
            &m,
            Uso::Existente,
            &[3; 16],
            &crate::prim::kdf::Coste {
                memoria_kib: 8,
                iteraciones: 1,
                paralelismo: 1,
            },
            MONTON,
        )
        .unwrap_or_default();
        let aad = aad_clave(&c, 4).unwrap_or_default();
        for (n, espera) in [(0, false), (31, false), (32, true), (33, false)] {
            let mut e = NONCE.to_vec();
            let alg = crate::prim::aead::Alg::Aes256Gcm;
            e.extend(
                crate::prim::aead::sellar(alg, &kek, &NONCE, &aad, &vec![1; n]).unwrap_or_default(),
            );
            let r = abrir_clave(&m, &[3; 16], MONTON, &c, Zeroizing::new(e));
            assert_eq!(r.is_ok(), espera, "{n} bytes");
            assert_eq!(r.err(), (!espera).then_some(Codigo::Autenticacion));
        }
    }

    /// Los errores, en el orden de `unlock`: el coste, la contraseña que no es texto y, al final, lo sellado.
    #[test]
    #[cfg_attr(miri, ignore = "un Argon2id entero es demasiado lento en Miri")]
    fn clave_errores_en_orden() {
        let suelto = [0xD800u16];
        let con = |kdf| Campos { kdf, ..de_la_212() };
        for (kdf, monton, espera) in [
            ((-1, 1, 1), MONTON, Codigo::KdfParametrosInvalidos),
            ((8, 0, 1), MONTON, Codigo::KdfParametrosInvalidos),
            ((65_537, 1, 1), 1024, Codigo::KdfNoCabe),
        ] {
            let abrir = abrir_clave(&suelto, &[3; 16], monton, &con(kdf), Zeroizing::default());
            assert_eq!(abrir.err(), Some(espera));
        }
        let c = con((8, 1, 1));
        let nueva = envolver_clave(&suelto, Uso::Nueva, &[3; 16], MONTON, &c, &DEK, &NONCE);
        assert_eq!(nueva.err(), Some(Codigo::ContrasenaNoEsTexto));
        let abrir = abrir_clave(&suelto, &[3; 16], MONTON, &c, Zeroizing::default());
        assert_eq!(abrir.err(), Some(Codigo::ContrasenaNoEsTexto));
        // Un sustituto alto con algo detrás solo sirve para abrir (`PasswordUse.EXISTING`): lo que falla es lo sellado.
        let par = [0xD800, 0x61];
        let nueva = envolver_clave(&par, Uso::Nueva, &[3; 16], MONTON, &c, &DEK, &NONCE);
        assert_eq!(nueva.err(), Some(Codigo::ContrasenaNoEsTexto));
        let abrir = abrir_clave(&par, &[3; 16], MONTON, &c, Zeroizing::default());
        assert_eq!(abrir.err(), Some(Codigo::Autenticacion));
    }

    /// La versión con la que abre: la que dice el archivo, sea la que sea, y sin ella la 3 y la 2, nunca la 4.
    #[test]
    fn datos_con_su_version() {
        let con = |version| Campos {
            version,
            ..de_la_212()
        };
        for sellada in [-1, 1, 2, 3, 4, 5] {
            let s = sellados(&con(sellada), b"datos");
            assert_eq!(s.len(), 5 + SITIO);
            for dice in [-1, 0, 1, 2, 3, 4, 5] {
                let r = abrir_datos(&clave(), &con(dice), s.clone());
                if dice == sellada || (dice == 0 && [2, 3].contains(&sellada)) {
                    let (claro, version) = r.unwrap_or_default();
                    assert_eq!((&claro[..], version), (&b"datos"[..], sellada));
                } else {
                    assert_eq!(r.err(), Some(Codigo::Autenticacion), "{sellada} y {dice}");
                }
            }
        }
    }

    /// Cambiar cualquier campo a la vista, un byte de lo sellado o su largo hace fallar los datos.
    #[test]
    fn datos_cada_campo_cuenta() {
        let s = sellados(&de_la_212(), b"datos");
        let otros = [
            Campos {
                formato: b"otro",
                ..de_la_212()
            },
            Campos {
                version: 3,
                ..de_la_212()
            },
            Campos {
                kdf: (65_537, 3, 1),
                ..de_la_212()
            },
            Campos {
                kdf: (65_536, 2, 1),
                ..de_la_212()
            },
            Campos {
                kdf: (65_536, 3, 2),
                ..de_la_212()
            },
            // Los mismos 16 bytes, escritos sin relleno.
            Campos {
                sal: b"zlpBT1v+pXBY8dm3jB3Rww",
                ..de_la_212()
            },
            Campos {
                revision: 0,
                ..de_la_212()
            },
            Campos {
                revisada: 1_800_000_000_001,
                ..de_la_212()
            },
        ];
        for (i, c) in otros.iter().enumerate() {
            let r = abrir_datos(&clave(), c, s.clone()).err();
            assert_eq!(r, Some(Codigo::Autenticacion), "campo {i}");
        }
        for i in 0..s.len() {
            let mut malo = s.clone();
            malo[i] ^= 1;
            let corto = Zeroizing::new(s[..i].to_vec());
            for (como, v) in [("tocado", malo), ("cortado", corto)] {
                let r = abrir_datos(&clave(), &de_la_212(), v).err();
                assert_eq!(r, Some(Codigo::Autenticacion), "{como} en {i}");
            }
        }
    }

    /// Que el tipo que da la derivación borra su sitio entero al soltarse. No llama a [`abrir_clave`] ni a
    /// [`envolver_clave`]: que ellas no saquen la KEK de ese tipo lo exigen `abrir` y `sellar`, que no admiten otro.
    #[test]
    fn la_kek_se_borra() {
        let coste = crate::prim::kdf::Coste {
            memoria_kib: 8,
            iteraciones: 1,
            paralelismo: 1,
        };
        let r = super::derivar_contrasena(&[97], Uso::Existente, &[1; 16], &coste, MONTON);
        let mut sitio = core::mem::MaybeUninit::<Zeroizing<[u8; 32]>>::zeroed();
        assert!(sitio.write(r.unwrap_or_default()).iter().any(|&b| b != 0));
        // SAFETY: `sitio` tiene la clave recién escrita y se suelta una sola vez: `MaybeUninit` no la suelta.
        unsafe { sitio.assume_init_drop() };
        for i in 0..32 {
            // SAFETY: los 32 bytes son de `sitio`, que sigue vivo, y están escritos.
            let b = unsafe { core::ptr::read_volatile(sitio.as_ptr().cast::<u8>().add(i)) };
            assert_eq!(b, 0, "byte {i}");
        }
    }

    /// Los datos se sellan y se abren en su propio búfer: con 1 MiB, lo demás que se pide no llega a 1 KiB. Y lo que
    /// falla se suelta borrado.
    #[test]
    fn un_solo_bufer() {
        // Con Miri, lo justo para que una copia de más pase del tope de 1 KiB.
        const N: usize = if cfg!(miri) { 1024 } else { 1024 * 1024 };
        let claro = con_sitio(&vec![5; N]);
        let donde = claro.as_ptr();
        let antes = borrados();
        let s = sellar_datos(&clave(), &de_la_212(), claro, &NONCE).unwrap_or_default();
        assert_eq!((s.len(), s.as_ptr()), (N + SITIO, donde));
        let otra = s.clone();
        let (claro, _) = abrir_datos(&clave(), &de_la_212(), s).unwrap_or_default();
        assert_eq!((claro.len(), claro.as_ptr()), (N, donde));
        assert!(borrados() - antes < 1024, "{}", borrados() - antes);
        let antes = borrados();
        assert!(abrir_datos(&Zeroizing::new([0; 32]), &de_la_212(), otra).is_err());
        assert!(borrados() - antes >= N);
    }

    /// Sin sitio para la etiqueta y el *nonce* no se sella, ni se vuelve a pedir memoria.
    #[test]
    fn sellar_sin_sitio() {
        for sitio in [0, 16, SITIO - 1] {
            let mut justo = Vec::new();
            justo.reserve_exact(4 + sitio);
            justo.extend_from_slice(b"hola");
            let r = sellar_datos(&clave(), &de_la_212(), Zeroizing::new(justo), &NONCE);
            assert_eq!(r.err(), Some(Codigo::Interno), "{sitio}");
        }
    }

    /// Quedarse sin memoria al derivar es [`Codigo::KdfNoCabe`]; en lo demás, [`Codigo::SinMemoria`].
    #[test]
    #[cfg_attr(miri, ignore = "un Argon2id entero es demasiado lento en Miri")]
    fn sobre_sin_memoria() {
        let c = Campos {
            kdf: (8, 1, 1),
            ..de_la_212()
        };
        let m = maestra("m");
        let cada = |f: &dyn Fn() -> Option<Codigo>| -> Vec<Codigo> {
            (1..)
                .map_while(|n| {
                    fallos::fallar_la(n);
                    let r = f();
                    fallos::fallar_la(0);
                    r
                })
                .take(20)
                .collect()
        };
        let (kdf, oom) = (Codigo::KdfNoCabe, Codigo::SinMemoria);
        let sal = [3; 16];
        let e = envolver_clave(&m, Uso::Nueva, &sal, MONTON, &c, &DEK, &NONCE).unwrap_or_default();
        let s = sellados(&c, b"datos");
        assert_eq!(
            cada(&|| envolver_clave(&m, Uso::Nueva, &sal, MONTON, &c, &DEK, &NONCE).err()),
            [kdf, kdf, oom, oom]
        );
        assert_eq!(
            cada(&|| abrir_clave(&m, &sal, MONTON, &c, Zeroizing::new(e.clone())).err()),
            [kdf, kdf, oom]
        );
        assert_eq!(
            cada(&|| sellar_datos(&clave(), &c, con_sitio(b"datos"), &NONCE).err()),
            [oom]
        );
        assert_eq!(cada(&|| abrir_datos(&clave(), &c, s.clone()).err()), [oom]);
    }
}
