//! Resúmenes, HMAC y HKDF (3.0, parte 1, tarea 1.3), sobre `sha1`, `sha2`, `sha3`, `blake2`, `blake3`, `hmac` y `hkdf`.

use hkdf::Hkdf;
use hmac::{Hmac, KeyInit, Mac};
use sha2::digest::{Digest, Output};
use sha2::{Sha256, Sha512};
use zeroize::{Zeroize, Zeroizing};

use crate::error::Codigo;
use crate::prim::contrasena::{Uso, codificar};
use crate::prim::reservar;

/// Los resúmenes del puente: los de `HashLab` (`tools/hashlab/HashLab.kt:25-38`) más SHA-1. Los valores son los que
/// cruzan el puente y no cambian.
#[repr(i32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum Resumen {
    /// SHA-1 (FIPS 180-4): solo para Have I Been Pwned, nunca para integridad frente a un adversario.
    Sha1 = 1,
    /// SHA-256 (FIPS 180-4).
    Sha256 = 2,
    /// SHA-512 (FIPS 180-4).
    Sha512 = 3,
    /// SHA3-256 (FIPS 202).
    Sha3_256 = 4,
    /// BLAKE2b-512 (RFC 7693).
    Blake2b512 = 5,
    /// BLAKE3 con 256 bits de salida.
    Blake3_256 = 6,
}

impl Resumen {
    /// El resumen de un valor del puente; otro valor es [`Codigo::ArgumentoInvalido`].
    pub(crate) fn de(valor: i32) -> Result<Self, Codigo> {
        Ok(match valor {
            1 => Self::Sha1,
            2 => Self::Sha256,
            3 => Self::Sha512,
            4 => Self::Sha3_256,
            5 => Self::Blake2b512,
            6 => Self::Blake3_256,
            _ => return Err(Codigo::ArgumentoInvalido),
        })
    }

    /// Cuántos bytes da.
    const fn largo(self) -> usize {
        match self {
            Self::Sha1 => 20,
            Self::Sha256 | Self::Sha3_256 | Self::Blake3_256 => 32,
            Self::Sha512 | Self::Blake2b512 => 64,
        }
    }
}

/// El resumen `D` de `datos`, escrito directamente en `salida` (que mide justo lo que da `D`). El estado de `D` se
/// borra al soltarse (`zeroize` de `sha1`, `sha2`, `sha3` y `blake2`).
fn con<D: Digest>(datos: &[u8], salida: &mut [u8]) -> Result<(), Codigo> {
    let destino = <&mut Output<D>>::try_from(salida).map_err(|_| Codigo::Interno)?;
    let mut d = D::new();
    Digest::update(&mut d, datos);
    d.finalize_into(destino);
    Ok(())
}

/// BLAKE3 de `datos` en `salida` (32 bytes). Se lee como XOF, que da los mismos 32 primeros bytes que el resumen: así
/// el valor de `blake3` nunca pasa por su tipo `Hash` ni por su texto (R-2 de la puerta de licencias).
fn blake3_en(datos: &[u8], salida: &mut [u8]) {
    let mut b3 = blake3::Hasher::new();
    b3.update(datos);
    let mut lector = b3.finalize_xof();
    lector.fill(salida);
    lector.zeroize();
    b3.zeroize();
}

fn resumir_en(alg: Resumen, datos: &[u8], salida: &mut [u8]) -> Result<(), Codigo> {
    match alg {
        Resumen::Sha1 => con::<sha1::Sha1>(datos, salida),
        Resumen::Sha256 => con::<Sha256>(datos, salida),
        Resumen::Sha512 => con::<Sha512>(datos, salida),
        Resumen::Sha3_256 => con::<sha3::Sha3_256>(datos, salida),
        Resumen::Blake2b512 => con::<blake2::Blake2b512>(datos, salida),
        Resumen::Blake3_256 => {
            blake3_en(datos, salida);
            Ok(())
        }
    }
}

/// El resumen `alg` de `datos`. La salida se reserva con [`reservar`] ([`Codigo::SinMemoria`] si no cabe) y se pone a
/// cero al soltarse, por si resume un secreto.
pub(crate) fn resumir(alg: Resumen, datos: &[u8]) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let mut salida = Zeroizing::new(Vec::new());
    reservar(&mut salida, alg.largo())?;
    salida.resize(alg.largo(), 0);
    resumir_en(alg, datos, &mut salida)?;
    Ok(salida)
}

const HEX_MAYUSCULAS: &[u8; 16] = b"0123456789ABCDEF";

/// El SHA-1 de la contraseña `unidades` (UTF-16) en hex ASCII en mayúsculas, lo que pide Have I Been Pwned
/// (`sha1HexChars` de `crypto/Hashes.kt` de `v2.1.2`): la contraseña se codifica con [`Uso::Reemplazando`] (un
/// sustituto suelto es «?», como siempre). La codificación, el resumen y el hex se ponen a cero al soltarse.
pub(crate) fn sha1_hex_contrasena(unidades: &[u16]) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let utf8 = codificar(unidades, Uso::Reemplazando)?;
    let mut resumen = Zeroizing::new([0u8; 20]);
    con::<sha1::Sha1>(&utf8, &mut resumen[..])?;
    drop(utf8);
    let mut hex = Zeroizing::new(Vec::new());
    reservar(&mut hex, 40)?;
    for &b in resumen.iter() {
        hex.push(HEX_MAYUSCULAS[usize::from(b >> 4)]);
        hex.push(HEX_MAYUSCULAS[usize::from(b & 0x0F)]);
    }
    Ok(hex)
}

/// HMAC-SHA256 (RFC 2104). Acepta la clave vacía, como el `HMac` de Bouncy Castle (`HashLab.kt:89`).
///
/// - Los núcleos interior y exterior del resumen se borran al soltarse (`zeroize` de `hmac`, que activa el de
///   `digest`).
/// - **Límite con nombre** (m-1 de la revisión de la 1.3): `hmac` 0.13 deja en la pila, sin borrar, el bloque
///   `clave ⊕ ipad` y `⊕ opad` con que arranca (`HmacCore::new_from_slice`, `get_der_key`). Es código del crate; no se
///   reescribe (DC-3). Bouncy Castle tampoco lo borraba en v2.1.2.
/// - La salida es `[u8; 32]` sin `Zeroizing`: una etiqueta no es una clave. Si un llamante la usa como material
///   secreto (un HMAC como derivación), la envuelve él.
#[cfg_attr(
    not(test),
    expect(
        dead_code,
        reason = "tarea 1.3: el plan pide HMAC aquí, pero ninguna entrada de la parte 1 lo usa todavía; su llamante llega en una parte posterior"
    )
)]
pub(crate) fn hmac_sha256(clave: &[u8], datos: &[u8]) -> Result<[u8; 32], Codigo> {
    let mut mac = <Hmac<Sha256> as KeyInit>::new_from_slice(clave).map_err(|_| Codigo::Interno)?;
    mac.update(datos);
    let mut salida = [0u8; 32];
    salida.copy_from_slice(&mac.finalize().into_bytes());
    Ok(salida)
}

/// HMAC-SHA512 (RFC 2104), con las mismas reglas y el mismo límite que [`hmac_sha256`] (la salida, `[u8; 64]`).
#[cfg_attr(
    not(test),
    expect(
        dead_code,
        reason = "tarea 1.3: el plan pide HMAC aquí, pero ninguna entrada de la parte 1 lo usa todavía; su llamante llega en una parte posterior"
    )
)]
pub(crate) fn hmac_sha512(clave: &[u8], datos: &[u8]) -> Result<[u8; 64], Codigo> {
    let mut mac = <Hmac<Sha512> as KeyInit>::new_from_slice(clave).map_err(|_| Codigo::Interno)?;
    mac.update(datos);
    let mut salida = [0u8; 64];
    salida.copy_from_slice(&mac.finalize().into_bytes());
    Ok(salida)
}

/// HKDF-SHA256 (RFC 5869): extrae el PRK de `ikm` con `sal` y lo expande con `info` en toda `salida`. `None` es «sin
/// sal» (32 ceros, como `HKDFParameters(key, null, …)` de Bouncy Castle), igual que la sal vacía. Más de 255 × 32
/// bytes de salida es [`Codigo::ArgumentoInvalido`]. El PRK se pone a cero al terminar.
///
/// **Límite con nombre** (m-1 de la revisión de la 1.3): dentro de `hkdf` 0.13 y `hmac` 0.13 quedan en la pila, sin
/// borrar, el bloque `clave ⊕ ipad/opad` de cada HMAC (la sal al extraer y el PRK al expandir, `get_der_key`) y cada
/// bloque T(i) de la expansión (`output` y `prev` de `expand_multi_info`). Con 32 bytes de salida, T(1) **es** la clave
/// derivada. Es código de los crates y no se reescribe (DC-3); Bouncy Castle tampoco lo borraba en v2.1.2. Solo se
/// leería con un volcado de la memoria del proceso.
pub(crate) fn hkdf_sha256(
    ikm: &[u8],
    sal: Option<&[u8]>,
    info: &[u8],
    salida: &mut [u8],
) -> Result<(), Codigo> {
    let (mut extraido, _) = Hkdf::<Sha256>::extract(sal, ikm);
    let mut prk = Zeroizing::new([0u8; 32]);
    prk.copy_from_slice(&extraido);
    extraido.as_mut_slice().zeroize();
    hkdf_expand_sha256(&prk[..], info, salida)
}

/// La expansión de HKDF-SHA256 (RFC 5869, §2.3) desde un `prk` de al menos 32 bytes. Un PRK más corto o más de
/// 255 × 32 bytes de salida es [`Codigo::ArgumentoInvalido`].
pub(crate) fn hkdf_expand_sha256(prk: &[u8], info: &[u8], salida: &mut [u8]) -> Result<(), Codigo> {
    Hkdf::<Sha256>::from_prk(prk)
        .map_err(|_| Codigo::ArgumentoInvalido)?
        .expand(info, salida)
        .map_err(|_| Codigo::ArgumentoInvalido)
}

#[cfg(test)]
mod tests {
    use super::{
        Resumen, hkdf_expand_sha256, hkdf_sha256, hmac_sha256, hmac_sha512, resumir,
        sha1_hex_contrasena,
    };
    use crate::error::Codigo;
    use crate::prim::fallos;

    /// Hex (sin espacios) a bytes; solo para los vectores de los tests.
    fn h(texto: &str) -> Vec<u8> {
        fn nibble(c: u8) -> u8 {
            match c {
                b'0'..=b'9' => c - b'0',
                b'a'..=b'f' => c - b'a' + 10,
                b'A'..=b'F' => c - b'A' + 10,
                _ => unreachable!("no es hex"),
            }
        }
        let b: Vec<u8> = texto.bytes().filter(|c| !c.is_ascii_whitespace()).collect();
        assert_eq!(b.len() % 2, 0);
        b.chunks(2)
            .map(|p| (nibble(p[0]) << 4) | nibble(p[1]))
            .collect()
    }

    fn r(alg: Resumen, datos: &[u8]) -> Vec<u8> {
        resumir(alg, datos).map_or_else(|_| Vec::new(), |v| v.to_vec())
    }

    const ABC: &[u8] = b"abc";
    /// El mensaje de dos bloques de 448 bits de los ejemplos de NIST para SHA-1 y SHA-256.
    const M448: &[u8] = b"abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq";
    /// El de 896 bits de los ejemplos de NIST para SHA-512.
    const M896: &[u8] = b"abcdefghbcdefghicdefghijdefghijkefghijklfghijklmghijklmnhijklmnoijklmnopjklmnopqklmnopqrlmnopqrsmnopqrstnopqrstu";

    /// FIPS 180-4: NIST CSRC, «Examples with Intermediate Values», SHA1.pdf (abc y dos bloques).
    #[test]
    fn sha1_fips_180_4() {
        assert_eq!(
            r(Resumen::Sha1, ABC),
            h("a9993e364706816aba3e25717850c26c9cd0d89d")
        );
        assert_eq!(
            r(Resumen::Sha1, M448),
            h("84983e441c3bd26ebaae4aa1f95129e5e54670f1")
        );
    }

    /// FIPS 180-4: SHA256.pdf de los mismos ejemplos (abc y dos bloques).
    #[test]
    fn sha256_fips_180_4() {
        assert_eq!(
            r(Resumen::Sha256, ABC),
            h("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        );
        assert_eq!(
            r(Resumen::Sha256, M448),
            h("248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1")
        );
    }

    /// FIPS 180-4: SHA512.pdf (abc y el de dos bloques, de 896 bits). El de 448 bits no está en los ejemplos de NIST:
    /// su valor se comprobó aparte con `hashlib` de Python.
    #[test]
    fn sha512_fips_180_4() {
        assert_eq!(
            r(Resumen::Sha512, ABC),
            h(
                "ddaf35a193617abacc417349ae20413112e6fa4e89a97ea20a9eeee64b55d39a\
               2192992a274fc1a836ba3c23a3feebbd454d4423643ce80e2a9ac94fa54ca49f"
            )
        );
        assert_eq!(
            r(Resumen::Sha512, M896),
            h(
                "8e959b75dae313da8cf4f72814fc143f8f7779c6eb9f7fa17299aeadb6889018\
               501d289e4900f7e4331b99dec4b5433ac7d329eeb6dd26545e96e55b874be909"
            )
        );
        assert_eq!(
            r(Resumen::Sha512, M448),
            h(
                "204a8fc6dda82f0a0ced7beb8e08a41657c16ef468b228a8279be331a703c335\
               96fd15c13b1b07f9aa1d3bea57789ca031ad85c7a71dd70354ec631238ca3445"
            )
        );
    }

    /// FIPS 202: SHA3-256_Msg0.pdf (vacío) y SHA3-256_1600.pdf (200 bytes 0xA3) de los ejemplos de NIST. «abc» no está
    /// en ellos: es el valor de siempre, comprobado aparte con `hashlib`.
    #[test]
    fn sha3_256_fips_202() {
        assert_eq!(
            r(Resumen::Sha3_256, b""),
            h("a7ffc6f8bf1ed76651c14756a061d662f580ff4de43b49fa82d80a4b80f8434a")
        );
        assert_eq!(
            r(Resumen::Sha3_256, &[0xA3; 200]),
            h("79f38adec5c20307a98ef76e8324afbfd46cfd81b22e3973c65fa1bd9de31787")
        );
        assert_eq!(
            r(Resumen::Sha3_256, ABC),
            h("3a985da74fe225b2045c172d6bd390bd855f086e3e9d525b46bfe24511431532")
        );
    }

    /// RFC 7693, apéndice A: BLAKE2b-512("abc").
    #[test]
    fn blake2b_512_rfc_7693() {
        assert_eq!(
            r(Resumen::Blake2b512, ABC),
            h(
                "ba80a53f981c4d0d6a2797b69f12f6e94c212f14685ac4b74b12bb6fdbffa2d1\
               7d87c5392aab792dc252d5de4533cc9518d38aa8dbf1925ab92386edd4009923"
            )
        );
    }

    /// `test_vectors/test_vectors.json` del repositorio de BLAKE3 (modo `hash`, los 32 primeros bytes): la entrada son
    /// los bytes 0, 1, …, 250, 0, 1, … de 0, 1 y 1023 bytes.
    #[test]
    fn blake3_vectores_oficiales() {
        let entrada =
            |n: usize| -> Vec<u8> { (0..n).map(|i| u8::try_from(i % 251).unwrap_or(0)).collect() };
        for (n, esperado) in [
            (
                0,
                "af1349b9f5f9a1a6a0404dea36dcc9499bcb25c9adc112b7cc9a93cae41f3262",
            ),
            (
                1,
                "2d3adedff11b61f14c886e35afa036736dcd87a74d27b5c1510225d0f592e213",
            ),
            (
                1023,
                "10108970eeda3eb932baac1428c7a2163b0e924c9a9e25b35bba72b28f70bd11",
            ),
        ] {
            assert_eq!(
                r(Resumen::Blake3_256, &entrada(n)),
                h(esperado),
                "BLAKE3 de {n} bytes"
            );
        }
    }

    #[test]
    fn los_valores_del_puente() {
        for (valor, alg) in [
            (1, Resumen::Sha1),
            (2, Resumen::Sha256),
            (3, Resumen::Sha512),
            (4, Resumen::Sha3_256),
            (5, Resumen::Blake2b512),
            (6, Resumen::Blake3_256),
        ] {
            assert_eq!(Resumen::de(valor), Ok(alg));
            assert_eq!(alg as i32, valor);
        }
        for valor in [0, 7, -1, i32::MAX] {
            assert_eq!(Resumen::de(valor), Err(Codigo::ArgumentoInvalido));
        }
    }

    /// La salida se reserva con `reservar`: si no cabe, `SinMemoria`. `resumir` reserva una sola vez (la salida); en
    /// `sha1_hex_contrasena`, la 1 es el UTF-8 de la contraseña y la 2 el hex.
    #[test]
    fn sin_memoria_en_la_salida() {
        fallos::fallar_la(1);
        assert_eq!(
            resumir(Resumen::Sha256, ABC).map(|v| v.to_vec()),
            Err(Codigo::SinMemoria)
        );
        assert_eq!(r(Resumen::Sha256, ABC).len(), 32);
        let unidades: Vec<u16> = "abc".encode_utf16().collect();
        for n in [1, 2] {
            fallos::fallar_la(n);
            assert_eq!(
                sha1_hex_contrasena(&unidades).map(|v| v.to_vec()),
                Err(Codigo::SinMemoria),
                "reserva {n}"
            );
        }
        fallos::fallar_la(3);
        assert!(sha1_hex_contrasena(&unidades).is_ok());
        fallos::fallar_la(0);
    }

    /// El SHA-1 de una contraseña en hex en mayúsculas (lo que pide Have I Been Pwned), con un sustituto suelto como «?».
    #[test]
    fn sha1_hex_de_la_contrasena() {
        let unidades: Vec<u16> = "password".encode_utf16().collect();
        assert_eq!(
            sha1_hex_contrasena(&unidades).map(|v| v.to_vec()),
            Ok(b"5BAA61E4C9B93F3F0682250B6CF8331B7EE68FD8".to_vec())
        );
        let suelto = sha1_hex_contrasena(&[0x61, 0xDC00]).map(|v| v.to_vec());
        let interrogacion = sha1_hex_contrasena(&[0x61, 0x3F]).map(|v| v.to_vec());
        assert!(suelto.is_ok());
        assert_eq!(suelto, interrogacion);
        // El vacío: SHA-1("") de FIPS 180-4 (da39a3ee…).
        assert_eq!(
            sha1_hex_contrasena(&[]).map(|v| v.to_vec()),
            Ok(b"DA39A3EE5E6B4B0D3255BFEF95601890AFD80709".to_vec())
        );
    }

    /// RFC 4231, casos 1 a 4 y 6 (el 5 trunca la salida y el 7 es otro tamaño de clave grande).
    #[test]
    fn hmac_rfc_4231() {
        let clave6 = [0xAAu8; 131];
        let casos: [(Vec<u8>, Vec<u8>, &str, &str); 5] = [
            (
                vec![0x0B; 20],
                b"Hi There".to_vec(),
                "b0344c61d8db38535ca8afceaf0bf12b881dc200c9833da726e9376c2e32cff7",
                "87aa7cdea5ef619d4ff0b4241a1d6cb02379f4e2ce4ec2787ad0b30545e17cde\
                 daa833b7d6b8a702038b274eaea3f4e4be9d914eeb61f1702e696c203a126854",
            ),
            (
                b"Jefe".to_vec(),
                b"what do ya want for nothing?".to_vec(),
                "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843",
                "164b7a7bfcf819e2e395fbe73b56e0a387bd64222e831fd610270cd7ea250554\
                 9758bf75c05a994a6d034f65f8f0e6fdcaeab1a34d4a6b4b636e070a38bce737",
            ),
            (
                vec![0xAA; 20],
                vec![0xDD; 50],
                "773ea91e36800e46854db8ebd09181a72959098b3ef8c122d9635514ced565fe",
                "fa73b0089d56a284efb0f0756c890be9b1b5dbdd8ee81a3655f83e33b2279d39\
                 bf3e848279a722c806b485a47e67c807b946a337bee8942674278859e13292fb",
            ),
            (
                (1u8..=25).collect(),
                vec![0xCD; 50],
                "82558a389a443c0ea4cc819899f2083a85f0faa3e578f8077a2e3ff46729665b",
                "b0ba465637458c6990e5a8c5f61d4af7e576d97ff94b872de76f8050361ee3db\
                 a91ca5c11aa25eb4d679275cc5788063a5f19741120c4f2de2adebeb10a298dd",
            ),
            (
                clave6.to_vec(),
                b"Test Using Larger Than Block-Size Key - Hash Key First".to_vec(),
                "60e431591ee0b67f0d8a26aacbf5b77f8e0bc6213728c5140546040f0ee37f54",
                "80b24263c7c1a3ebb71493c1dd7be8b49b46d1f41b4aeec1121b013783f8f352\
                 6b56d037e05f2598bd0fd2215d6a1e5295e64f73f63f0aec8b915a985d786598",
            ),
        ];
        for (i, (clave, datos, s256, s512)) in casos.iter().enumerate() {
            let a = hmac_sha256(clave, datos).map(|m| m.to_vec());
            assert_eq!(a, Ok(h(s256)), "HMAC-SHA256, caso {i}");
            let b = hmac_sha512(clave, datos).map(|m| m.to_vec());
            assert_eq!(b, Ok(h(s512)), "HMAC-SHA512, caso {i}");
        }
    }

    /// Las claves de los bordes del bloque, donde `hmac` cambia de camino (la clave se rellena o se resume): 64 y 65
    /// bytes para SHA-256 y 128 y 129 para SHA-512, más la vacía. La clave es `(i·7 + 3) mod 256` y los datos
    /// «Clavero HMAC borde». Los valores esperados se calcularon con `hmac` de Python 3 y se comprobaron con
    /// `openssl dgst -mac HMAC` (OpenSSL 3), salvo la clave vacía, que OpenSSL no acepta: solo Python.
    #[test]
    fn hmac_en_los_bordes_del_bloque() {
        let clave = |n: usize| -> Vec<u8> {
            (0..n)
                .map(|i| u8::try_from((i * 7 + 3) % 256).unwrap_or(0))
                .collect()
        };
        let datos = b"Clavero HMAC borde";
        for (n, s256, s512) in [
            (
                0,
                "33d14eb6baac96e6e1fa8340076bb6f114e38994dc6aaa66f396e02947c3ef73",
                "5c537bdeda2e144d26d5ddf4fa16af3fa32e0afd3d218029e7092068c6313f19\
                 4e1dd830e2890ccc31738b8c47994ddc7f8934ca5043992f34b00534fa54a4fb",
            ),
            (
                64,
                "832a93b1991f118fc6c5f53b6a3c86a138c12ef7d2ebe86663caf802f435cbd4",
                "2f1c10b2b61557fe725bc7cee74e7014aedbd90800d6e3cc919481f1c55ade00\
                 4c91abf560ad9c13a062ca137162bc786e5dd7f3c4db15a9e8d5939fb25694ce",
            ),
            (
                65,
                "15f5d621a2ce18cde4860840f30b8825c03977bd727f8933b09698d6d4fda2ce",
                "bac6dd21243990cd100f884df9aef7534a3f2b0f1258febb58643c1275c50f0b\
                 81c9b017719bfc5b180763077919f2b00bba884009b0a0192f933d533d4f7b09",
            ),
            (
                128,
                "6837a15d8620e2c09552e02f6a2ad958a75e866ae76cf161b35ecfd41bcc3086",
                "d3b24210aeec2d570d9dfd7a778c00bcd75676786238584c1d599a70944721df\
                 426b45a09e3393b45495793754ec6388775cf0aa11bc9e523b3784b310ecdfee",
            ),
            (
                129,
                "882208a3c39b5a0487225105f35e4c33dc68611f975265fa9ac7356180f246a9",
                "1569193851021e7bf78671f1341fb619a69a162dc24a96208d44f00d80bfd62e\
                 8e97ccf4480ad59de08c3c7f703aa5edb867c660e9c2eec11d768e24897e0f26",
            ),
        ] {
            let k = clave(n);
            assert_eq!(
                hmac_sha256(&k, datos).map(|m| m.to_vec()),
                Ok(h(s256)),
                "HMAC-SHA256, clave de {n} bytes"
            );
            assert_eq!(
                hmac_sha512(&k, datos).map(|m| m.to_vec()),
                Ok(h(s512)),
                "HMAC-SHA512, clave de {n} bytes"
            );
        }
    }

    /// La clave vacía se acepta, como el `HMac` de Bouncy Castle (`HashLab.kt:89`).
    #[test]
    fn hmac_con_la_clave_vacia() {
        assert!(hmac_sha256(&[], b"x").is_ok());
        assert!(hmac_sha512(&[], b"x").is_ok());
    }

    /// RFC 5869, apéndice A, casos 1 a 3 (el 3, sin sal: `None` y la sal vacía dan lo mismo).
    #[test]
    fn hkdf_rfc_5869() {
        let mut okm = [0u8; 42];
        let r1 = hkdf_sha256(
            &[0x0B; 22],
            Some(&h("000102030405060708090a0b0c")),
            &h("f0f1f2f3f4f5f6f7f8f9"),
            &mut okm,
        );
        assert_eq!(r1, Ok(()));
        assert_eq!(
            okm.to_vec(),
            h(
                "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865"
            )
        );

        let ikm: Vec<u8> = (0x00u8..=0x4F).collect();
        let sal: Vec<u8> = (0x60u8..=0xAF).collect();
        let info: Vec<u8> = (0xB0u8..=0xFF).collect();
        let mut okm2 = [0u8; 82];
        assert_eq!(hkdf_sha256(&ikm, Some(&sal), &info, &mut okm2), Ok(()));
        assert_eq!(
            okm2.to_vec(),
            h(
                "b11e398dc80327a1c8e7f78c596a49344f012eda2d4efad8a050cc4c19afa97c\
               59045a99cac7827271cb41c65e590e09da3275600c2f09b8367793a9aca3db71\
               cc30c58179ec3e87c14c01d5c1f3434f1d87"
            )
        );

        let esperado3 = h(
            "8da4e775a563c18f715f802a063c5a31b8a11f5c5ee1879ec3454e5f3c738d2d9d201395faa4b61a96c8",
        );
        for sal in [None, Some(&[][..])] {
            let mut okm3 = [0u8; 42];
            assert_eq!(hkdf_sha256(&[0x0B; 22], sal, &[], &mut okm3), Ok(()));
            assert_eq!(okm3.to_vec(), esperado3);
        }
    }

    /// RFC 5869, caso 1, solo la expansión desde su PRK.
    #[test]
    fn hkdf_expand_desde_el_prk() {
        let prk = h("077709362c2e32df0ddc3f0dc47bba6390b6c73bb50f9c3122ec844ad7c2b3e5");
        let mut okm = [0u8; 42];
        assert_eq!(
            hkdf_expand_sha256(&prk, &h("f0f1f2f3f4f5f6f7f8f9"), &mut okm),
            Ok(())
        );
        assert_eq!(
            okm.to_vec(),
            h(
                "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865"
            )
        );
        // Un PRK más corto que el resumen no es un PRK.
        assert_eq!(
            hkdf_expand_sha256(&prk[..31], b"", &mut okm),
            Err(Codigo::ArgumentoInvalido)
        );
    }

    /// Más de 255 × 32 bytes no se pueden expandir (RFC 5869, §2.3); 255 × 32 sí, y 0 también.
    #[test]
    fn hkdf_largo_maximo() {
        let mut maximo = vec![0u8; 255 * 32];
        assert_eq!(hkdf_sha256(b"k", None, b"", &mut maximo), Ok(()));
        let mut demasiado = vec![0u8; 255 * 32 + 1];
        assert_eq!(
            hkdf_sha256(b"k", None, b"", &mut demasiado),
            Err(Codigo::ArgumentoInvalido)
        );
        assert_eq!(hkdf_sha256(b"k", None, b"", &mut []), Ok(()));
    }
}
