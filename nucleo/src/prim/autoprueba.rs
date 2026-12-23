// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! La autoprueba de respuestas conocidas (3.0, parte 1, tarea 1.8; Ruling R-C de la auditoría del director).
//!
//! Un vector fijo por primitiva, oficial o del oráculo (`v2.1.2`), que corre **una vez** tras cargar la `.so` y antes
//! de la primera operación con datos del usuario (`Nucleo.cargar` en Kotlin, fuera del hilo principal). Es la única
//! comprobación que corre en el procesador real de cada usuario: si el código de un *backend* de `RustCrypto` (AES-NI,
//! las instrucciones de `ARMv8`, `fixslice32` en armeabi-v7a, AVX2 en Argon2…) diera otros bytes en algún móvil, la app
//! se queda en la pantalla de fallo del núcleo sin crear ni tocar nada, en vez de escribir datos que ninguna otra
//! versión abre.
//!
//! - Cada AEAD se comprueba en los dos sentidos: sella el vector, abre lo sellado y rechaza lo sellado con un bit
//!   cambiado en la etiqueta ([`Codigo::Autenticacion`]).
//! - AES-256-GCM y ChaCha20-Poly1305, los dos que tienen un *backend* por procesador en su cifrado, llevan además un
//!   caso de [`LARGO`] bytes (R8-14): esos *backends* cifran varios bloques a la vez con funciones distintas de las de un
//!   bloque, y son las que cifran casi todos los bytes de un archivo. Los otros cuatro cifrados corren con la misma
//!   entrada en los tests de `prim::aead` (también en *release*, por software y en ARM bajo qemu, en la CI).
//! - Los tres de la clave pública (parte 2) están en [`crate::pk::autoprueba`].
//! - Los vectores son públicos o inventados: ningún secreto.
//! - Cualquier fallo, también uno de una primitiva, es [`Codigo::Interno`].

use crate::error::Codigo;
use crate::pk;
use crate::prim::aead::{Alg, abrir, sellar};
use crate::prim::contrasena::{Uso, codificar};
use crate::prim::kdf::{Coste, argon2id_crudo, pbkdf2, scrypt};
use crate::prim::reservar;
use crate::prim::resumen::{Resumen, hkdf_sha256, hmac_sha256, hmac_sha512, resumir};

/// Lo que calcula un caso con su entrada fija.
type Calculo = fn() -> Result<Vec<u8>, Codigo>;

/// Un caso: su nombre (solo para leerlo), lo que calcula y lo que debe dar, en hex.
struct Caso {
    #[cfg_attr(not(test), allow(dead_code))]
    nombre: &'static str,
    calcular: Calculo,
    esperado: &'static str,
}

/// Cuántos casos tiene la autoprueba (`AutopruebaTest` de Kotlin repite el número).
pub(crate) const CASOS: usize = 24;

/// `desde`, `desde + 1`, …: las claves y los *nonces* de los vectores que son una secuencia.
const fn secuencia<const N: usize>(desde: u8) -> [u8; N] {
    let mut a = [0u8; N];
    let mut v = desde;
    let mut i = 0;
    while i < N {
        a[i] = v;
        v = v.wrapping_add(1);
        i += 1;
    }
    a
}

/// El vector fijo de `CryptoTest` (`Kat`), el del oráculo: clave 00..1f, *nonce* a0..ab, 15 bytes de AAD y 41 de texto
/// (dos bloques enteros y uno a medias). Lo escribió el código de la app antes de la 1.3.1 y se comprobó aparte (GCM
/// compuesto a mano sobre AES y Camellia de OpenSSL y los motores de Bouncy Castle, y la cascada capa a capa).
const KAT_CLAVE: [u8; 32] = secuencia(0x00);
const KAT_NONCE: [u8; 12] = secuencia(0xA0);
const KAT_AAD: &[u8] = b"SG1-cabecera-13";
const KAT_TEXTO: &[u8] = b"Texto fijo de Clavero para probar CRY-A03";

/// Los bytes de la entrada de los vectores largos (R8-14). Un *backend* cifra por lotes desde 128 bytes (AES en `ARMv8`,
/// 8 bloques), 512 (`ChaCha20` con NEON, 8 bloques de 64) o 1 024 (AES con VAES y AVX-512, 64 bloques), y el resto, bloque a
/// bloque: 4 099 da varios lotes de todos y un final que no llena un bloque de 16 ni de 64.
pub(crate) const LARGO: usize = 4099;

/// Nadie los acorta: menos de cuatro lotes del mayor, o un final que cae justo en un bloque, no compila.
const _: () = assert!(LARGO >= 4 * 1024 && !LARGO.is_multiple_of(16));

/// La entrada larga: `(31·i + 7) mod 251`. 251 es primo, así que los bloques de un lote son distintos y uno en el
/// sitio de otro se nota.
fn entrada_larga() -> Result<Vec<u8>, Codigo> {
    let mut v = Vec::new();
    reservar(&mut v, LARGO)?;
    v.extend((0..LARGO).map(|i| u8::try_from((i * 31 + 7) % 251).unwrap_or(0)));
    Ok(v)
}

/// El vector largo de `alg`, con la clave, el *nonce* y la AAD del corto ([`kat`]), en los dos sentidos: el SHA-256 de lo
/// sellado seguido de su última etiqueta. La etiqueta va aparte para que el resultado no dependa solo de un resumen que
/// calcula este mismo núcleo.
pub(crate) fn largo(alg: Alg) -> Result<Vec<u8>, Codigo> {
    let sellado = aead_ida_y_vuelta(alg, &KAT_CLAVE, &KAT_NONCE, KAT_AAD, &entrada_larga()?)?;
    let etiqueta = sellado.last_chunk::<16>().ok_or(Codigo::Interno)?;
    let mut v = resumen(Resumen::Sha256, &sellado)?;
    v.extend_from_slice(etiqueta);
    Ok(v)
}

/// Hex a bytes, sin *panic*: un carácter que no es hex es [`Codigo::Interno`] (los vectores son constantes).
pub(crate) fn hex(texto: &str) -> Result<Vec<u8>, Codigo> {
    fn nibble(c: u8) -> Result<u8, Codigo> {
        match c {
            b'0'..=b'9' => Ok(c - b'0'),
            b'a'..=b'f' => Ok(c - b'a' + 10),
            _ => Err(Codigo::Interno),
        }
    }
    let b = texto.as_bytes();
    if !b.len().is_multiple_of(2) {
        return Err(Codigo::Interno);
    }
    b.as_chunks::<2>()
        .0
        .iter()
        .map(|[alto, bajo]| Ok((nibble(*alto)? << 4) | nibble(*bajo)?))
        .collect()
}

/// [`hex`], si mide justo `N` bytes.
pub(crate) fn hex_de<const N: usize>(texto: &str) -> Result<[u8; N], Codigo> {
    hex(texto)?.try_into().map_err(|_| Codigo::Interno)
}

/// [`Codigo::Interno`] si no es verdad.
pub(crate) fn cierto(que: bool) -> Result<(), Codigo> {
    if que { Ok(()) } else { Err(Codigo::Interno) }
}

/// Sella `datos` con `alg`, abre lo sellado (debe dar `datos`) y comprueba que lo sellado con el último bit cambiado
/// (la etiqueta) no autentica. Da lo sellado.
fn aead_ida_y_vuelta(
    alg: Alg,
    clave: &[u8; 32],
    nonce: &[u8; 12],
    aad: &[u8],
    datos: &[u8],
) -> Result<Vec<u8>, Codigo> {
    let sellado = sellar(alg, clave, nonce, aad, datos)?;
    if abrir(alg, clave, nonce, aad, &sellado)?.as_slice() != datos {
        return Err(Codigo::Interno);
    }
    let mut malo = sellado.clone();
    let ultimo = malo.last_mut().ok_or(Codigo::Interno)?;
    *ultimo ^= 1;
    if !matches!(
        abrir(alg, clave, nonce, aad, &malo),
        Err(Codigo::Autenticacion)
    ) {
        return Err(Codigo::Interno);
    }
    Ok(sellado)
}

fn kat(alg: Alg) -> Result<Vec<u8>, Codigo> {
    aead_ida_y_vuelta(alg, &KAT_CLAVE, &KAT_NONCE, KAT_AAD, KAT_TEXTO)
}

/// La regla de las contraseñas en los tres usos: la de Bouncy Castle 1.80 en `Existente` (un sustituto alto toma la
/// unidad que sigue), «?» en `Reemplazando`, UTF-8 de siempre en `Nueva`, y `Nueva` rechaza el sustituto suelto.
fn contrasena() -> Result<Vec<u8>, Codigo> {
    let mut v = codificar(&[0xD800, 0x0041], Uso::Existente)?.to_vec();
    v.extend_from_slice(&codificar(&[0x0061, 0xDC00], Uso::Reemplazando)?);
    v.extend_from_slice(&codificar(
        &[0x0061, 0x00E9, 0x20AC, 0xD83D, 0xDE00],
        Uso::Nueva,
    )?);
    if !matches!(
        codificar(&[0xD800, 0x0041], Uso::Nueva),
        Err(Codigo::ContrasenaNoEsTexto)
    ) {
        return Err(Codigo::Interno);
    }
    Ok(v)
}

fn resumen(alg: Resumen, datos: &[u8]) -> Result<Vec<u8>, Codigo> {
    resumir(alg, datos).map(|r| r.to_vec())
}

/// RFC 4231, caso 2.
const HMAC_CLAVE: &[u8] = b"Jefe";
const HMAC_DATOS: &[u8] = b"what do ya want for nothing?";

fn hkdf() -> Result<Vec<u8>, Codigo> {
    let mut okm = [0u8; 42];
    hkdf_sha256(
        &[0x0B; 22],
        Some(&secuencia::<13>(0x00)),
        &secuencia::<10>(0xF0),
        &mut okm,
    )?;
    Ok(okm.to_vec())
}

fn aes() -> Result<Vec<u8>, Codigo> {
    let clave: [u8; 32] = hex("37ccdba1d929d6436c16bba5b5ff34deec88ed7df3d15d0f4ddf80c0c731ee1f")?
        .try_into()
        .map_err(|_| Codigo::Interno)?;
    let nonce: [u8; 12] = hex("5c1b21c8998ed6299006d3f9")?
        .try_into()
        .map_err(|_| Codigo::Interno)?;
    aead_ida_y_vuelta(
        Alg::Aes256Gcm,
        &clave,
        &nonce,
        &hex("22ed235946235a85a45bc5fad7140bfa")?,
        &hex("ad4260e3cdc76bcc10c7b2c06b80b3be948258e5ef20c508a81f51e96a518388")?,
    )
}

fn chacha() -> Result<Vec<u8>, Codigo> {
    let nonce: [u8; 12] = hex("070000004041424344454647")?
        .try_into()
        .map_err(|_| Codigo::Interno)?;
    aead_ida_y_vuelta(
        Alg::ChaCha20Poly1305,
        &secuencia(0x80),
        &nonce,
        &hex("50515253c0c1c2c3c4c5c6c7")?,
        b"Ladies and Gentlemen of the class of '99: If I could offer you only one tip for the future, sunscreen would be it.",
    )
}

/// RFC 9106 §5.3: Argon2id con secreto y datos asociados (32 KiB, 3 pasadas, 4 carriles).
fn argon2id() -> Result<Vec<u8>, Codigo> {
    let mut salida = [0u8; 32];
    let coste = Coste {
        memoria_kib: 32,
        iteraciones: 3,
        paralelismo: 4,
    };
    argon2id_crudo(&[1; 32], &[2; 16], &[3; 8], &[4; 12], &coste, &mut salida)?;
    Ok(salida.to_vec())
}

/// RFC 7914 §12, el primer vector (N = 16: 2 KiB).
fn scrypt_rfc() -> Result<Vec<u8>, Codigo> {
    let mut salida = [0u8; 64];
    scrypt(b"", b"", 16, 1, 1, &mut salida)?;
    Ok(salida.to_vec())
}

/// RFC 7914 §11, el primer vector (PBKDF2-HMAC-SHA256, una iteración).
fn pbkdf2_rfc() -> Result<Vec<u8>, Codigo> {
    let mut salida = [0u8; 64];
    pbkdf2(Resumen::Sha256, b"passwd", b"salt", 1, &mut salida)?;
    Ok(salida.to_vec())
}

/// Los casos, uno por primitiva. Los valores oficiales son los mismos que fijan los tests de cada módulo; los del
/// oráculo, los de `CryptoTest` (`Kat`).
static TABLA: [Caso; CASOS] = [
    Caso {
        nombre: "contraseña",
        calcular: contrasena,
        esperado: "f0908181613f61c3a9e282acf09f9880",
    },
    Caso {
        nombre: "SHA-1 (FIPS 180-4)",
        calcular: || resumen(Resumen::Sha1, b"abc"),
        esperado: "a9993e364706816aba3e25717850c26c9cd0d89d",
    },
    Caso {
        nombre: "SHA-256 (FIPS 180-4)",
        calcular: || resumen(Resumen::Sha256, b"abc"),
        esperado: "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
    },
    Caso {
        nombre: "SHA-512 (FIPS 180-4)",
        calcular: || resumen(Resumen::Sha512, b"abc"),
        esperado: "ddaf35a193617abacc417349ae20413112e6fa4e89a97ea20a9eeee64b55d39a\
                   2192992a274fc1a836ba3c23a3feebbd454d4423643ce80e2a9ac94fa54ca49f",
    },
    Caso {
        nombre: "SHA3-256 (FIPS 202)",
        calcular: || resumen(Resumen::Sha3_256, b"abc"),
        esperado: "3a985da74fe225b2045c172d6bd390bd855f086e3e9d525b46bfe24511431532",
    },
    Caso {
        nombre: "BLAKE2b-512 (RFC 7693)",
        calcular: || resumen(Resumen::Blake2b512, b"abc"),
        esperado: "ba80a53f981c4d0d6a2797b69f12f6e94c212f14685ac4b74b12bb6fdbffa2d1\
                   7d87c5392aab792dc252d5de4533cc9518d38aa8dbf1925ab92386edd4009923",
    },
    Caso {
        nombre: "BLAKE3 (vectores oficiales, 0 bytes)",
        calcular: || resumen(Resumen::Blake3_256, b""),
        esperado: "af1349b9f5f9a1a6a0404dea36dcc9499bcb25c9adc112b7cc9a93cae41f3262",
    },
    Caso {
        nombre: "HMAC-SHA256 (RFC 4231, caso 2)",
        calcular: || hmac_sha256(HMAC_CLAVE, HMAC_DATOS).map(|m| m.to_vec()),
        esperado: "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843",
    },
    Caso {
        nombre: "HMAC-SHA512 (RFC 4231, caso 2)",
        calcular: || hmac_sha512(HMAC_CLAVE, HMAC_DATOS).map(|m| m.to_vec()),
        esperado: "164b7a7bfcf819e2e395fbe73b56e0a387bd64222e831fd610270cd7ea250554\
                   9758bf75c05a994a6d034f65f8f0e6fdcaeab1a34d4a6b4b636e070a38bce737",
    },
    Caso {
        nombre: "HKDF-SHA256 (RFC 5869, caso 1)",
        calcular: hkdf,
        esperado: "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
    },
    Caso {
        nombre: "AES-256-GCM (NIST CAVP, gcmEncryptExtIV256)",
        calcular: aes,
        esperado: "3b335f8b08d33ccdcad228a74700f1007542a4d1e7fc1ebe3f447fe71af29816\
                   1fbf49cc46f458bf6e88f6370975e6d4",
    },
    Caso {
        nombre: "ChaCha20-Poly1305 (RFC 8439 §2.8.2)",
        calcular: chacha,
        esperado: "d31a8d34648e60db7b86afbc53ef7ec2a4aded51296e08fea9e2b5a736ee62d63dbea45e8ca9671282fafb69da92728b\
                   1a71de0a9e060b2905d6a5b67ecd3b3692ddbd7f2d778b8c9803aee328091b58fab324e4fad675945585808b4831d7bc\
                   3ff4def08e4b7a9de576d26586cec64b6116\
                   1ae10b594f09e26a7e902ecbd0600691",
    },
    Caso {
        nombre: "Twofish-256-GCM (oráculo)",
        calcular: || kat(Alg::Twofish256Gcm),
        esperado: "7b314e77dfc1332256609ee15d2574c449a3031f230ce02e0679f981695b5a666e971b642035d25b3a55922da184d5d4a2a3df1b1f7ed0e253",
    },
    Caso {
        nombre: "Serpent-256-GCM (oráculo)",
        calcular: || kat(Alg::Serpent256Gcm),
        esperado: "fa2dec2e4fb0409c556aa3949209f9b4f67f99a263c8767f9a057102ff2627fdb21d82c7c501df4d5df45e3ed70993a4a71ed282a2c3f80b8b",
    },
    Caso {
        nombre: "Camellia-256-GCM (oráculo)",
        calcular: || kat(Alg::Camellia256Gcm),
        esperado: "b7f6d1473e2a7d21cb57d57d9e99f122094cdfa8ec1184e5daaa32222dfa3f934f3e6816a02e5c6ac6a60f5a92c13ada8d63dce7bece91f86e",
    },
    Caso {
        nombre: "Cascada (oráculo)",
        calcular: || kat(Alg::Cascada),
        esperado: "c6421f016baccdf026a5faf937c971750a0226a40557102ed7bf2eb4f5506a85ec474bc9f807de09e9925dac7b20ef2fbe60197ed0\
                   9356863500ebe0062d5d70acad06ae39c4c81b3972ddee7b377689e221882c86d57eb797",
    },
    Caso {
        nombre: "Argon2id (RFC 9106 §5.3)",
        calcular: argon2id,
        esperado: "0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659",
    },
    Caso {
        nombre: "scrypt (RFC 7914 §12)",
        calcular: scrypt_rfc,
        esperado: "77d6576238657b203b19ca42c18a0497f16b4844e3074ae8dfdffa3fede21442\
                   fcd0069ded0948f8326a753a0fc81f17e8d3e0fb2e0d3628cf35e20c38d18906",
    },
    Caso {
        nombre: "PBKDF2-HMAC-SHA256 (RFC 7914 §11)",
        calcular: pbkdf2_rfc,
        esperado: "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc\
                   49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783",
    },
    // Los largos (R8-14): los da el código de la v2.1.2 (`VectoresLargosTest`) y se comprobaron aparte con libgcrypt 1.10.3
    // y con `cryptography` (OpenSSL).
    Caso {
        nombre: "Largo: AES-256-GCM (oráculo, 4 099 bytes)",
        calcular: || largo(Alg::Aes256Gcm),
        esperado: "bf025fdb0e779789fc07102c9cf25f9710f510271aaa95cc2c2325faac6a98acafb1fcad3f18935de52ea6dca8bd2991",
    },
    Caso {
        nombre: "Largo: ChaCha20-Poly1305 (oráculo, 4 099 bytes)",
        calcular: || largo(Alg::ChaCha20Poly1305),
        esperado: "4547db6a1c8f09432e9e4e12fe3f181c77b3d23da4e5d4934bb9ae3d5ec18f6af86328ada4743b802db24b67ad1904aa",
    },
    Caso {
        nombre: "Ed25519 y Ed25519ph (RFC 8032, TEST 3 y TEST abc)",
        calcular: pk::autoprueba::ed25519,
        esperado: "6291d657deec24024827e69c3abe01a30ce548a284743a445e3680d7db5ac3ac\
                   18ff9b538d16f290ae67f760984dc6594a7c15e9716ed28dc027beceea1ec40a\
                   98a70222f0b8121aa9d30f813d683f809e462b469c7ff87639499bb94e6dae41\
                   31f85042463c2a355a2003d062adf5aaa10b8c61e636062aaad11c2a26083406",
    },
    Caso {
        nombre: "HPKE con X-Wing (draft-ietf-hpke-pq-05, A.5)",
        calcular: pk::autoprueba::hpke,
        esperado: "1797094252fe99a0326cf71b3a61448803efc34eef46ebec36d8ceeeb386c614\
                   17c35fe4c5c802e43349d7bc95c8b40c001449d3251c1d92ff6d5c3b08c4b27c\
                   a4ab74475a498ed725f685421f67c09a4783fe76f67bd251e1e73db8eb1452dfad4df3c645\
                   3f7edecc7bb055dde561e2efd54d73a3d4f1f2f02eac90ba1e9b84ded66d43aee6393524db\
                   14b64c194571a8e6fc16cb4d22754c79391081174b6001cd8050142f928defbb",
    },
    // «seguridad-text-sig-v1», un 0 y el texto; el NFC, calculado aparte con `unicodedata` de Python.
    Caso {
        nombre: "NFC de un texto firmado",
        calcular: pk::autoprueba::nfc,
        esperado: "7365677572696461642d746578742d7369672d763100\
                   c3a920c38520ed959c2071cca3cc8720e0a495e0a4bc20f09d8597f09d85a5",
    },
];

/// La autoprueba: todos los casos, en orden. El primero que no da lo esperado, o cuya primitiva falla, es
/// [`Codigo::Interno`]. El caso número `romper`, si lo hay, se compara con su valor esperado con el último bit
/// cambiado, para que los tests vean que cada caso se compara de verdad; en el APK siempre es `None`.
pub(crate) fn autoprueba(romper: Option<usize>) -> Result<(), Codigo> {
    for (i, caso) in TABLA.iter().enumerate() {
        let mut esperado = hex(caso.esperado)?;
        if romper == Some(i) {
            let ultimo = esperado.last_mut().ok_or(Codigo::Interno)?;
            *ultimo ^= 1;
        }
        let calculado = (caso.calcular)().map_err(|_| Codigo::Interno)?;
        if calculado != esperado {
            return Err(Codigo::Interno);
        }
    }
    Ok(())
}

/// Solo con `test-rng` (nunca en la `.so` de *release*): el caso que rompe las [`autoprueba`] siguientes del puente
/// (`NucleoNativo.probarRomperAutoprueba`), para probar en un proceso aparte que la app no carga el núcleo si falla.
/// −1 es ninguno.
#[cfg(feature = "test-rng")]
pub(crate) mod romper {
    use core::sync::atomic::{AtomicI32, Ordering};

    static CASO: AtomicI32 = AtomicI32::new(-1);

    /// Rompe el caso `i` de las autopruebas siguientes del puente; un negativo no rompe ninguno.
    pub(crate) fn poner(i: i32) {
        CASO.store(i, Ordering::SeqCst);
    }

    /// El caso roto, si lo hay.
    pub(crate) fn caso() -> Option<usize> {
        usize::try_from(CASO.load(Ordering::SeqCst)).ok()
    }
}

#[cfg(test)]
mod tests {
    use super::{CASOS, TABLA, autoprueba, entrada_larga, hex};
    use crate::error::Codigo;

    #[test]
    fn pasa_con_las_primitivas_de_verdad() {
        assert_eq!(autoprueba(None), Ok(()));
    }

    /// Cada caso se compara de verdad: con su valor esperado cambiado en un bit, la autoprueba falla.
    #[test]
    fn cada_caso_cuenta() {
        assert_eq!(TABLA.len(), CASOS);
        for (i, caso) in TABLA.iter().enumerate() {
            assert_eq!(
                autoprueba(Some(i)),
                Err(Codigo::Interno),
                "caso {i}: {}",
                caso.nombre
            );
        }
        assert_eq!(autoprueba(Some(CASOS)), Ok(()));
    }

    /// Un caso por primitiva: los nombres no se repiten y cubren las seis variantes de AEAD, los seis resúmenes, los
    /// dos HMAC, HKDF, las tres derivaciones y la codificación de las contraseñas; los dos largos, y los tres de la clave pública.
    #[test]
    fn un_caso_por_primitiva() {
        let nombres: Vec<&str> = TABLA.iter().map(|c| c.nombre).collect();
        for parte in [
            "contraseña",
            "SHA-1",
            "SHA-256",
            "SHA-512",
            "SHA3-256",
            "BLAKE2b-512",
            "BLAKE3",
            "HMAC-SHA256",
            "HMAC-SHA512",
            "HKDF-SHA256",
            "AES-256-GCM",
            "ChaCha20-Poly1305",
            "Twofish-256-GCM",
            "Serpent-256-GCM",
            "Camellia-256-GCM",
            "Cascada",
            "Argon2id",
            "scrypt",
            "PBKDF2-HMAC-SHA256",
            "Largo: AES-256-GCM",
            "Largo: ChaCha20-Poly1305",
            "Ed25519 y Ed25519ph",
            "HPKE con X-Wing",
            "NFC",
        ] {
            assert_eq!(
                nombres.iter().filter(|n| n.starts_with(parte)).count(),
                1,
                "{parte}"
            );
        }
    }

    /// R8-14: la entrada de los vectores largos llena varios lotes de cualquier *backend* y acaba a medio bloque.
    #[test]
    fn los_vectores_largos_son_largos() {
        let v = entrada_larga().unwrap_or_default();
        assert_eq!(v.len(), 4099);
        assert_eq!(v[..4], [7, 38, 69, 100]);
        let bloques: std::collections::HashSet<&[u8]> = v.chunks(16).collect();
        assert!(bloques.len() > 128, "los bloques de un lote son distintos");
    }

    #[test]
    fn el_hex_no_entra_en_panico() {
        assert_eq!(hex("00ff7a"), Ok(vec![0x00, 0xFF, 0x7A]));
        assert_eq!(hex("0"), Err(Codigo::Interno));
        assert_eq!(hex("0G"), Err(Codigo::Interno));
        assert_eq!(hex("AB"), Err(Codigo::Interno));
        // Todos los esperados son hex válido en minúsculas.
        for caso in &TABLA {
            assert!(hex(caso.esperado).is_ok(), "{}", caso.nombre);
        }
    }
}
