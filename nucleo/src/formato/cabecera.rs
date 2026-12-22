// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! La cabecera de `SG1:` y `.sgenc` y la clave que sale de ella (`Header` y `keyForHeader` de `crypto/Crypto.kt`).
//!
//! ```text
//! "SG" | versión 1 | tipo | cifrado | derivación | memoria (4, big-endian) | pasadas | carriles | sal (16) | nonce
//!  0-1 |     2     |  3   |    4    |     5      |          6-9            |   10    |    11    |  12-27   | 28-
//! ```
//!
//! El *nonce* mide 12 bytes en un texto y 7 (el prefijo de STREAM) en un archivo.
//!
//! **Los datos asociados son los bytes recibidos, no los que daría [`Cabecera::escribir`]**: con una clave directa, los
//! seis bytes del coste se leen y no se miran, y una cabecera que los trajera distintos de cero tiene que autenticar (o
//! no) con lo que trae.

use zeroize::Zeroizing;

use crate::error::Codigo;
use crate::prim::aead::Alg;
use crate::prim::contrasena::{Uso, codificar};
use crate::prim::kdf::{Coste, argon2id, comprobar};
use crate::prim::resumen::hkdf_sha256;

/// La marca con la que empiezan todos (`Dialect.SEGURIDAD`).
const MARCA: [u8; 2] = *b"SG";
const VERSION: u8 = 1;
const TIPO_TEXTO: u8 = 1;
const TIPO_ARCHIVO: u8 = 2;
const ARGON2ID: u8 = 1;
/// Una clave directa, por HKDF-SHA256 con la sal de la cabecera. El 2 fue una clave usada tal cual y no se admite desde
/// la 1.3.1: nunca se reutiliza.
const CLAVE_DIRECTA: u8 = 3;
/// La `info` de HKDF de una clave directa.
const INFO_CLAVE_DIRECTA: &[u8] = b"seguridad-raw-key";
/// Lo que va antes del *nonce* (`Header.SIZE_BEFORE_NONCE`).
const ANTES_DEL_NONCE: usize = 28;
/// Lo más que mide una cabecera: la de un texto.
pub(crate) const LARGO_MAXIMO: usize = ANTES_DEL_NONCE + 12;

/// Qué se espera leer.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum Clase {
    /// Un `SG1:`.
    Texto,
    /// Un `.sgenc`.
    Archivo,
}

impl Clase {
    const fn tipo(self) -> u8 {
        match self {
            Self::Texto => TIPO_TEXTO,
            Self::Archivo => TIPO_ARCHIVO,
        }
    }
}

/// El *nonce* de la cabecera, que dice también de qué [`Clase`] es: así no se puede escribir una cabecera de texto con
/// el prefijo de un archivo ni al revés.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum Nonce {
    /// El *nonce* entero de un texto.
    Texto([u8; 12]),
    /// El prefijo de STREAM de un archivo.
    Archivo([u8; 7]),
}

impl Nonce {
    pub(crate) const fn clase(&self) -> Clase {
        match self {
            Self::Texto(_) => Clase::Texto,
            Self::Archivo(_) => Clase::Archivo,
        }
    }

    fn bytes(&self) -> &[u8] {
        match self {
            Self::Texto(n) => n,
            Self::Archivo(n) => n,
        }
    }
}

/// De dónde sale la clave.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum Derivacion {
    /// De una contraseña, con este coste.
    Argon2id(Coste),
    /// De una clave de 32 bytes, por HKDF-SHA256.
    Directa,
}

/// La cabecera leída. No tiene nada secreto.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) struct Cabecera {
    pub(crate) alg: Alg,
    pub(crate) derivacion: Derivacion,
    pub(crate) sal: [u8; 16],
    pub(crate) nonce: Nonce,
}

impl Cabecera {
    /// Lee la cabecera del principio de `bytes` y da cuántos ocupa (40 en un texto y 35 en un archivo). El primer fallo
    /// que se dice es el de `Header.parse`, en su orden: corta ([`Codigo::FormatoNoCompatible`]), la marca (el mismo),
    /// la versión ([`Codigo::FormatoVersion`]), el tipo ([`Codigo::FormatoOtroTipo`]), el cifrado
    /// ([`Codigo::AlgoritmoDesconocido`]), la derivación ([`Codigo::DerivacionDesconocida`]), el coste, solo con Argon2id
    /// ([`Codigo::KdfParametrosInvalidos`] y después [`Codigo::KdfNoCabe`]), y el *nonce* cortado
    /// ([`Codigo::Autenticacion`]). `monton_kib` es la memoria de la app, como en [`comprobar`].
    pub(crate) fn leer(
        bytes: &[u8],
        clase: Clase,
        monton_kib: u64,
    ) -> Result<(Self, usize), Codigo> {
        let Some((fijo, resto)) = bytes.split_first_chunk::<ANTES_DEL_NONCE>() else {
            return Err(Codigo::FormatoNoCompatible);
        };
        let [
            s,
            g,
            version,
            tipo,
            alg,
            derivacion,
            m3,
            m2,
            m1,
            m0,
            pasadas,
            carriles,
            sal @ ..,
        ] = *fijo;
        if [s, g] != MARCA {
            return Err(Codigo::FormatoNoCompatible);
        }
        if version != VERSION {
            return Err(Codigo::FormatoVersion);
        }
        if tipo != clase.tipo() {
            return Err(Codigo::FormatoOtroTipo);
        }
        let alg = Alg::de(i32::from(alg)).map_err(|_| Codigo::AlgoritmoDesconocido)?;
        let derivacion = match derivacion {
            ARGON2ID => {
                // Con signo, como el `getInt` de Kotlin: una memoria negativa no es válida, no es que no quepa.
                let coste = Coste::del_puente(
                    i32::from_be_bytes([m3, m2, m1, m0]),
                    i32::from(pasadas),
                    i32::from(carriles),
                )?;
                comprobar(&coste, monton_kib)?;
                Derivacion::Argon2id(coste)
            }
            CLAVE_DIRECTA => Derivacion::Directa,
            _ => return Err(Codigo::DerivacionDesconocida),
        };
        let nonce = match clase {
            Clase::Texto => resto.first_chunk().copied().map(Nonce::Texto),
            Clase::Archivo => resto.first_chunk().copied().map(Nonce::Archivo),
        }
        .ok_or(Codigo::Autenticacion)?;
        let cabecera = Self {
            alg,
            derivacion,
            sal,
            nonce,
        };
        Ok((cabecera, ANTES_DEL_NONCE + nonce.bytes().len()))
    }

    /// Los bytes de la cabecera (los primeros del array, tantos como dice el segundo valor): los que se escriben y, al
    /// cifrar, los datos asociados. Un coste fuera de las cotas de [`comprobar`] no se escribe nunca
    /// ([`Codigo::KdfParametrosInvalidos`]): sus pasadas o sus carriles no cabrían en su byte.
    pub(crate) fn escribir(&self) -> Result<([u8; LARGO_MAXIMO], usize), Codigo> {
        let (derivacion, memoria, pasadas, carriles) = match self.derivacion {
            Derivacion::Argon2id(coste) => {
                // Solo las cotas: si cabe en la memoria de la app lo dice la derivación.
                comprobar(&coste, u64::MAX)?;
                let byte = |v: u32| u8::try_from(v).map_err(|_| Codigo::KdfParametrosInvalidos);
                (
                    ARGON2ID,
                    coste.memoria_kib,
                    byte(coste.iteraciones)?,
                    byte(coste.paralelismo)?,
                )
            }
            Derivacion::Directa => (CLAVE_DIRECTA, 0, 0, 0),
        };
        let nonce = self.nonce.bytes();
        let largo = ANTES_DEL_NONCE + nonce.len();
        let mut b = [0u8; LARGO_MAXIMO];
        b[..2].copy_from_slice(&MARCA);
        b[2] = VERSION;
        b[3] = self.nonce.clase().tipo();
        b[4] = self.alg.id();
        b[5] = derivacion;
        b[6..10].copy_from_slice(&memoria.to_be_bytes());
        b[10] = pasadas;
        b[11] = carriles;
        b[12..ANTES_DEL_NONCE].copy_from_slice(&self.sal);
        b[ANTES_DEL_NONCE..largo].copy_from_slice(nonce);
        Ok((b, largo))
    }
}

/// Con qué se cifra o se abre (`Secret` de Kotlin).
pub(crate) enum Secreta<'a> {
    /// Una contraseña en UTF-16, tal como llega del puente.
    Contrasena(&'a [u16], Uso),
    /// Una clave de 32 bytes.
    Clave(&'a [u8; 32]),
}

/// La clave de los datos (`keyForHeader`). Primero se mira si el secreto es del tipo que pide la cabecera:
/// [`Codigo::PideContrasena`] o [`Codigo::PideClave`]. Después, con una contraseña y en el orden de `argon2id` de Kotlin,
/// los errores del coste ([`comprobar`]) y [`Codigo::ContrasenaNoEsTexto`].
///
/// Quedarse sin memoria **al derivar** es aquí [`Codigo::KdfNoCabe`], no [`Codigo::SinMemoria`]: las llamadas que la usan
/// reservan además los datos, y Kotlin tiene que decir `kdfOutOfMemoryText(p)` en el primer caso y dar un
/// `OutOfMemoryError` en el segundo. No se confunde con el «no cabe» de [`comprobar`], que solo sale por encima de
/// 64 MiB, donde los dos textos son el mismo.
pub(crate) fn derivar(
    c: &Cabecera,
    s: &Secreta<'_>,
    monton_kib: u64,
) -> Result<Zeroizing<[u8; 32]>, Codigo> {
    let mut clave = Zeroizing::new([0u8; 32]);
    match (&c.derivacion, s) {
        (Derivacion::Argon2id(coste), Secreta::Contrasena(unidades, uso)) => {
            comprobar(coste, monton_kib)?;
            codificar(unidades, *uso)
                .and_then(|utf8| argon2id(&utf8, &c.sal, coste, monton_kib, &mut clave[..]))
                .map_err(|e| match e {
                    Codigo::SinMemoria => Codigo::KdfNoCabe,
                    otro => otro,
                })?;
        }
        (Derivacion::Directa, Secreta::Clave(directa)) => {
            hkdf_sha256(
                &directa[..],
                Some(&c.sal),
                INFO_CLAVE_DIRECTA,
                &mut clave[..],
            )?;
        }
        (Derivacion::Argon2id(_), Secreta::Clave(_)) => return Err(Codigo::PideContrasena),
        (Derivacion::Directa, Secreta::Contrasena(..)) => return Err(Codigo::PideClave),
    }
    Ok(clave)
}

#[cfg(test)]
mod tests {
    use super::{Cabecera, Clase, Derivacion, Nonce, Secreta, derivar};
    use crate::error::Codigo;
    use crate::prim::aead::Alg;
    use crate::prim::contrasena::Uso;
    use crate::prim::fallos;
    use crate::prim::hex as h;
    use crate::prim::kdf::Coste;

    const MONTON: u64 = 256 * 1024;
    const BARATO: Coste = Coste {
        memoria_kib: 1024,
        iteraciones: 2,
        paralelismo: 3,
    };

    /// Una cabecera de texto buena, con contraseña, y los cambios que se le piden: (byte, valor).
    fn con(cambios: &[(usize, u8)]) -> Vec<u8> {
        let mut b = h(
            "5347 01 01 01 01 00000400 02 03 101112131415161718191a1b1c1d1e1f 202122232425262728292a2b",
        );
        for &(i, v) in cambios {
            b[i] = v;
        }
        b
    }

    fn leer(b: &[u8], clase: Clase) -> Result<(Cabecera, usize), Codigo> {
        Cabecera::leer(b, clase, MONTON)
    }

    /// `Header.parse` de Kotlin para una cabecera con sus dos fallos: siempre el primero que mira.
    #[test]
    fn cabecera_orden_de_errores() {
        use Codigo::{
            AlgoritmoDesconocido, Autenticacion, DerivacionDesconocida, FormatoNoCompatible,
            FormatoOtroTipo, FormatoVersion, KdfNoCabe, KdfParametrosInvalidos,
        };
        // Cada fallo solo, en el orden en que se miran. La memoria (bytes 6 a 9) de 128 MiB es 0x0002_0000 KiB.
        let fallos: [(&[(usize, u8)], Codigo); 7] = [
            (&[(1, 0)], FormatoNoCompatible),
            (&[(2, 9)], FormatoVersion),
            (&[(3, 2)], FormatoOtroTipo),
            (&[(4, 99)], AlgoritmoDesconocido),
            (&[(5, 2)], DerivacionDesconocida),
            (&[(10, 0)], KdfParametrosInvalidos),
            (&[(7, 2), (8, 0)], KdfNoCabe),
        ];
        // 160 MiB de montón: por encima de 64 MiB solo caben tres cuartos, 120 MiB, menos que los 128 de arriba.
        let leer = |b: &[u8]| Cabecera::leer(b, Clase::Texto, 160 * 1024).map(|(_, n)| n);
        assert_eq!(leer(&con(&[])), Ok(40));
        for (i, (uno, codigo)) in fallos.iter().enumerate() {
            assert_eq!(leer(&con(uno)), Err(*codigo), "{codigo:?} solo");
            // Con cualquiera de los de detrás a la vez, y con el nonce cortado.
            for (otro, _) in &fallos[i + 1..] {
                let b = con(&[*uno, *otro].concat());
                assert_eq!(leer(&b), Err(*codigo), "{codigo:?} y {otro:?}");
                assert_eq!(leer(&b[..39]), Err(*codigo), "{codigo:?}, {otro:?} y corta");
            }
            // Una cabecera de menos de 28 bytes no llega a mirar nada.
            assert_eq!(leer(&con(uno)[..27]), Err(FormatoNoCompatible));
        }
        // El nonce, lo último: de 28 a 39 bytes.
        for n in 28..40 {
            assert_eq!(leer(&con(&[])[..n]), Err(Autenticacion), "{n} bytes");
        }
        for n in 0..28 {
            assert_eq!(leer(&con(&[])[..n]), Err(FormatoNoCompatible), "{n} bytes");
        }
    }

    /// Los 256 valores de cada byte que elige algo: solo pasan los de siempre.
    #[test]
    fn cabecera_cada_valor_de_cada_campo() {
        let pasan = |byte: usize, clase: Clase| -> Vec<u8> {
            (0..=255)
                .filter(|&v| leer(&con(&[(byte, v)]), clase).is_ok())
                .collect()
        };
        assert_eq!(pasan(0, Clase::Texto), [b'S']);
        assert_eq!(pasan(1, Clase::Texto), [b'G']);
        assert_eq!(pasan(2, Clase::Texto), [1]);
        assert_eq!(pasan(3, Clase::Texto), [1]);
        assert_eq!(pasan(3, Clase::Archivo), [2]);
        assert_eq!(pasan(4, Clase::Texto), [1, 2, 3, 4, 5, 6]);
        assert_eq!(pasan(5, Clase::Texto), [1, 3]);
        assert_eq!(pasan(10, Clase::Texto), (1..=10).collect::<Vec<u8>>());
        assert_eq!(pasan(11, Clase::Texto), [1, 2, 3, 4]);
        // Un archivo con el coste fuera de rango dice lo mismo que un texto (revisión de la 2.2).
        assert_eq!(
            leer(&con(&[(3, 2), (10, 0)]), Clase::Archivo).err(),
            Some(Codigo::KdfParametrosInvalidos)
        );
        // La memoria es un entero con signo en Kotlin: una negativa son parámetros no válidos, no una enorme que no cabe.
        for v in [0x7f, 0x80, 0xff] {
            assert_eq!(
                leer(&con(&[(6, v)]), Clase::Texto).err(),
                Some(Codigo::KdfParametrosInvalidos)
            );
        }
    }

    /// Con una clave directa el coste se lee y no se mira: ni las cotas ni el montón, y se escribe a cero.
    #[test]
    fn cabecera_directa_no_mira_el_coste() {
        let b = con(&[(5, 3), (6, 0xff), (10, 0), (11, 0xff)]);
        let r = Cabecera::leer(&b, Clase::Texto, 0);
        let (c, _) = r.expect("se lee");
        assert_eq!(c.derivacion, Derivacion::Directa);
        let (escrita, n) = c.escribir().expect("se escribe");
        assert_eq!(&escrita[..6], &b[..6]);
        assert_eq!(&escrita[6..12], &[0; 6]);
        assert_eq!(&escrita[12..n], &b[12..]);
    }

    #[test]
    fn cabecera_ida_y_vuelta() {
        let algoritmos = [
            Alg::Aes256Gcm,
            Alg::ChaCha20Poly1305,
            Alg::Twofish256Gcm,
            Alg::Serpent256Gcm,
            Alg::Camellia256Gcm,
            Alg::Cascada,
        ];
        let nonces = [
            (Nonce::Texto([7; 12]), Clase::Texto, Clase::Archivo, 40),
            (Nonce::Archivo([9; 7]), Clase::Archivo, Clase::Texto, 35),
        ];
        for alg in algoritmos {
            for derivacion in [Derivacion::Argon2id(BARATO), Derivacion::Directa] {
                for (nonce, clase, otra, largo) in nonces {
                    let c = Cabecera {
                        alg,
                        derivacion,
                        sal: core::array::from_fn(|i| u8::try_from(i).unwrap_or(0)),
                        nonce,
                    };
                    assert_eq!(nonce.clase(), clase);
                    let (mut b, n) = c.escribir().expect("se escribe");
                    assert_eq!(n, largo);
                    assert_eq!(leer(&b[..n], clase), Ok((c, n)));
                    // Lo que va detrás no cambia nada, y falta un byte es el nonce cortado.
                    b[n..].fill(0xee);
                    assert_eq!(leer(&b, clase), Ok((c, n)));
                    assert_eq!(leer(&b[..n - 1], clase), Err(Codigo::Autenticacion));
                    assert_eq!(leer(&b[..n], otra), Err(Codigo::FormatoOtroTipo));
                }
            }
        }
    }

    /// Los bytes exactos, los de las cabeceras que escribió la 1.3.0 (`DialectTest`): un `SG1:` con contraseña y un
    /// `.sgenc` con una clave.
    #[test]
    fn cabecera_de_la_1_3_0() {
        let texto = h(
            "5347 01 01 01 01 00000400 01 01 101112131415161718191a1b1c1d1e1f 202122232425262728292a2b",
        );
        let archivo =
            h("5347 01 02 03 03 00000000 00 00 a0a1a2a3a4a5a6a7a8a9aaabacadaeaf b0b1b2b3b4b5b6");
        for (b, clase, alg) in [
            (texto, Clase::Texto, Alg::Aes256Gcm),
            (archivo, Clase::Archivo, Alg::Twofish256Gcm),
        ] {
            let (c, n) = leer(&b, clase).expect("se lee");
            assert_eq!((c.alg, n), (alg, b.len()));
            let (escrita, m) = c.escribir().expect("se escribe");
            assert_eq!(&escrita[..m], &b[..]);
        }
    }

    /// Un coste que no cabe en sus bytes no se escribe recortado.
    #[test]
    fn cabecera_no_escribe_un_coste_fuera_de_rango() {
        for (iteraciones, paralelismo, memoria_kib) in [(257, 1, 1024), (1, 257, 4096), (1, 1, 7)] {
            let c = Cabecera {
                alg: Alg::Aes256Gcm,
                derivacion: Derivacion::Argon2id(Coste {
                    memoria_kib,
                    iteraciones,
                    paralelismo,
                }),
                sal: [0; 16],
                nonce: Nonce::Texto([0; 12]),
            };
            assert_eq!(c.escribir(), Err(Codigo::KdfParametrosInvalidos));
        }
    }

    fn utf16(t: &str) -> Vec<u16> {
        t.encode_utf16().collect()
    }

    /// La clave de una cabecera real: con ella abren los `SG1:` de la 1.3.0 de `DialectTest` (AES-256-GCM con contraseña
    /// y la cascada con una clave).
    #[test]
    fn derivar_abre_lo_de_la_1_3_0() {
        let claro = "Texto de Clavero 1.3.0: ñ, € y 🔐\nsegunda línea";
        let pw = utf16("contraseña de prueba");
        let clave: [u8; 32] = core::array::from_fn(|i| u8::try_from(i).unwrap_or(0));
        let con_pw = h(CON_CONTRASENA);
        let con_clave = h(CON_CLAVE);
        for (b, s) in [
            (&con_pw, Secreta::Contrasena(&pw, Uso::Existente)),
            (&con_clave, Secreta::Clave(&clave)),
        ] {
            let (c, n) = leer(b, Clase::Texto).expect("se lee");
            let Nonce::Texto(nonce) = c.nonce else {
                panic!("es un texto")
            };
            let k = derivar(&c, &s, MONTON).expect("se deriva");
            let abierto = crate::prim::aead::abrir(c.alg, &k, &nonce, &b[..n], &b[n..]);
            assert_eq!(abierto.expect("autentica").as_slice(), claro.as_bytes());
        }
    }

    /// El secreto del otro tipo se dice antes que nada de la contraseña; y quedarse sin memoria al derivar es
    /// `KdfNoCabe` en cada reserva de la derivación.
    #[test]
    fn derivar_errores() {
        let cabecera = |derivacion| Cabecera {
            alg: Alg::Aes256Gcm,
            derivacion,
            sal: [1; 16],
            nonce: Nonce::Texto([2; 12]),
        };
        let argon = cabecera(Derivacion::Argon2id(BARATO));
        let directa = cabecera(Derivacion::Directa);
        let suelto = [0xD800_u16];
        let error = |c: &Cabecera, s: &Secreta<'_>| derivar(c, s, MONTON).err();
        assert_eq!(
            error(&argon, &Secreta::Clave(&[0; 32])),
            Some(Codigo::PideContrasena)
        );
        assert_eq!(
            error(&directa, &Secreta::Contrasena(&suelto, Uso::Nueva)),
            Some(Codigo::PideClave)
        );
        assert_eq!(
            error(&argon, &Secreta::Contrasena(&suelto, Uso::Nueva)),
            Some(Codigo::ContrasenaNoEsTexto)
        );
        // Al cifrar, el coste se mira antes que la contraseña, como en `argon2id` de Kotlin.
        let caro = cabecera(Derivacion::Argon2id(Coste {
            memoria_kib: 128 * 1024,
            ..BARATO
        }));
        assert_eq!(
            derivar(&caro, &Secreta::Contrasena(&suelto, Uso::Nueva), 1024).err(),
            Some(Codigo::KdfNoCabe)
        );
        let pw = utf16("contraseña");
        let mut fallidas = 0;
        for n in 1..10 {
            fallos::fallar_la(n);
            let r = error(&argon, &Secreta::Contrasena(&pw, Uso::Nueva));
            fallos::fallar_la(0);
            if r.is_none() {
                break;
            }
            assert_eq!(r, Some(Codigo::KdfNoCabe), "la reserva {n}");
            fallidas += 1;
        }
        assert!(fallidas >= 2, "la contraseña y los bloques: {fallidas}");
    }

    const CON_CONTRASENA: &str = "534701010101000004000101101112131415161718191a1b1c1d1e1f202122232425262728292a2bfaa68e1eb987e593 \
        10cd346968aa7bef66f8f5f2750a4ebfbd468686d8591896cf2cdef1a5eb6aa6d3ef789c1af7e247ccc1ea86132d0d59 \
        082dcd00b24df2628d6c64e643";
    const CON_CLAVE: &str = "534701010603000000000000404142434445464748494a4b4c4d4e4f505152535455565758595a5bb602238531afa3ae \
        d038cd8f1f8eb1b1803e6bda4ff5b2f6752d57653c0e9c24158abbd56caa409abd24bbef8970d3b37e1911e451215369 \
        a8d827dce20d2635c5fd44130077f0d09f7a05a1ecfa4a1f1e6095046da90e3fd1f8ce7bd0981b676ab502c7ae";
}
