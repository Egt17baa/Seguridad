// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Qué secretos deja cada operación del núcleo en la pila, y hasta dónde baja (3.0, parte 3, tarea 3.5; el método de AU1-2,
//! `final-audit-parte-1-1.md`):
//!
//! ```text
//! cargo test --locked --release --test pila                                   la tabla de medidas-parte-3-pila.md
//! ```
//!
//! - Cada operación corre en un hilo nuevo cuya pila es de este test y está pintada. El secreto está en el montón. Cuando la operación
//!   vuelve, el hilo se queda quieto y se busca el secreto en lo que ha dejado escrito.
//! - **Enteras** son las veces que está seguido. **A trozos**, cuántos de sus trozos de 8 bytes están, en cualquier sitio. **Al
//!   revés**, lo mismo con los bytes de cada palabra de 4 u 8 cambiados de orden, como los leen SHA-1 y SHA-2.
//! - **La profundidad** va desde quien llama hasta el byte más hondo que se ha escrito. Lo que se reserva y no se escribe no cuenta: ahí
//!   no hay ningún secreto. La copia más honda es la que tiene que alcanzar `borrar_pila` (tarea 3.12).
//! - **El control de la 3.12** ([`FILAS`]): cada fila de la tabla de AU1-2 tiene que encontrarse hoy, con todos sus trozos y en alguna de
//!   sus operaciones, en *release* y donde se ha visto ([`se_exige`]). Sin él, no encontrar nada después de borrar no probaría nada. No se fija cuántas copias ni en cuál: el
//!   mismo código deja otras en cuanto el compilador pone otra función en línea, y basta añadir un caso a este archivo para verlo.
//!   Por eso los cifrados se miden por el núcleo y también con el crate solo.
//! - Lo que no ve: otras formas del secreto (claves expandidas, tablas, escalares en otra base), los registros y lo que
//!   cambie al compilar la `.so`, con otras funciones en línea. A través del puente se mide en la variante canario.
//! - Compila los archivos de `src/` dentro de este binario (`#[path]`), como `benches/medidas.rs`: llega a lo que es `pub(crate)` sin
//!   abrir nada en el núcleo. Los secretos son inventados o de vectores públicos.
#![allow(dead_code, missing_docs, clippy::print_stdout, clippy::pedantic)]
// Entran los módulos de tests de `src/`, sin sus tests.
#![cfg_attr(test, allow(unused))]
// `aes_backend` es un `--cfg` de `RUSTFLAGS`, el de los crates.
#![allow(unexpected_cfgs)]

#[path = "../src/asignador.rs"]
mod asignador;
#[path = "../src/error.rs"]
mod error;
#[path = "../src/formato/mod.rs"]
mod formato;
#[path = "../src/pk/mod.rs"]
mod pk;
#[path = "../src/prim/mod.rs"]
mod prim;

use std::alloc::System;
use std::hint::black_box;

use aes_gcm::AesGcm;
use aes_gcm::aead::consts::{U12, U16};
use aes_gcm::aead::{AeadInOut, KeyInit};
use aes_gcm::aes::Aes256;
use aes_gcm::aes::cipher::{BlockCipherEncrypt, BlockSizeUser};
use asignador::AsignadorQueBorra;
use camellia::Camellia256;
use chacha20poly1305::ChaCha20Poly1305;
use curve25519_dalek::{EdwardsPoint, MontgomeryPoint, Scalar};
use ed25519_dalek::{Digest, Sha512, Signer, SigningKey};
use hpke::kem::XWingRejectNonContrib as XWing;
use hpke::{Deserializable, Kem, OpModeR, OpModeS, Serializable};
use ml_kem::kem::{Decapsulate, Encapsulate};
use ml_kem::ml_kem_768;
use pk::identidad::Identidad;
use pk::mensaje::{self, Destinatario};
use prim::aead::{Alg, Preparado, abrir, sellar};
use prim::contrasena::Uso;
use prim::kdf::{Coste, argon2id_del_puente};
use prim::resumen::{Resumen, hkdf_sha256, hmac_sha256, hmac_sha512, resumir, sha1_hex_contrasena};
use rand_core::{TryCryptoRng, TryRng};
use serpent::Serpent;
use twofish_tablas::Twofish;
use x25519_dalek::{PublicKey, StaticSecret};

/// El del núcleo: lo que se suelta se borra, como en la `.so`.
#[global_allocator]
static ASIGNADOR: AsignadorQueBorra<System> = AsignadorQueBorra::sobre(System);

/// Lo que hay en la pila antes de empezar.
const PINTURA: u8 = 0xC7;

/// Dónde se puede dar a un hilo una pila propia: `libc` solo entra en estos.
const SE_PUEDE: bool = cfg!(any(target_os = "linux", target_os = "android"));

/// Lo que queda de una operación: la pila desde el byte más hondo que se ha escrito, y a qué distancia de él está quien llama.
struct Resto {
    bytes: Vec<u8>,
    profundidad: usize,
}

/// La pila propia y el hilo que corre en ella.
#[cfg(any(target_os = "linux", target_os = "android"))]
mod hilo {
    use core::ffi::c_void;
    use core::ptr;
    use core::sync::atomic::{AtomicU32, AtomicUsize, Ordering};
    use std::hint::black_box;

    use super::{PINTURA, Resto};

    /// Lo que mide la pila: a ninguna operación le hace falta ni la cuarta parte.
    const PILA: usize = 4 << 20;

    /// El hilo ha acabado la operación, y ya puede irse.
    const ACABADA: u32 = 1;
    const VETE: u32 = 2;

    struct Encargo<'a> {
        operacion: &'a dyn Fn(),
        /// Dónde está la pila de quien llama a la operación.
        base: AtomicUsize,
        estado: AtomicU32,
    }

    extern "C" fn correr(encargo: *mut c_void) -> *mut c_void {
        // SAFETY: es el `Encargo` de `medir`, que no lo suelta hasta que este hilo acaba.
        let encargo = unsafe { &*encargo.cast::<Encargo<'_>>() };
        let marca = 0_u8;
        encargo
            .base
            .store(black_box(&raw const marca).addr(), Ordering::Relaxed);
        (encargo.operacion)();
        encargo.estado.store(ACABADA, Ordering::Release);
        // Quieto, sin llamar a nada que baje por la pila.
        while encargo.estado.load(Ordering::Acquire) != VETE {
            // SAFETY: no recibe nada ni toca memoria de nadie.
            unsafe { libc::sched_yield() };
        }
        ptr::null_mut()
    }

    /// Corre `operacion` en un hilo nuevo, con la pila pintada, y da lo que deja en ella.
    pub(super) fn medir(operacion: &dyn Fn()) -> Resto {
        let encargo = Encargo {
            operacion,
            base: AtomicUsize::new(0),
            estado: AtomicU32::new(0),
        };
        // SAFETY: pide memoria nueva, sin tocar la que ya hay; se comprueba que la da.
        let pila = unsafe {
            libc::mmap(
                ptr::null_mut(),
                PILA,
                libc::PROT_READ | libc::PROT_WRITE,
                libc::MAP_PRIVATE | libc::MAP_ANONYMOUS,
                -1,
                0,
            )
        };
        assert!(pila != libc::MAP_FAILED, "no hay sitio para la pila");
        // SAFETY: `pila` son `PILA` bytes nuestros, y todavía no los usa ningún hilo.
        unsafe { ptr::write_bytes(pila.cast::<u8>(), PINTURA, PILA) };

        // SAFETY: `pthread_attr_t` es un tipo de C para el que cero es un valor, y `pthread_attr_init` lo llena.
        let mut atributos: libc::pthread_attr_t = unsafe { core::mem::zeroed() };
        // SAFETY: lo mismo; `pthread_t` es un número o un puntero.
        let mut hilo: libc::pthread_t = unsafe { core::mem::zeroed() };
        // SAFETY: `atributos` vive hasta `pthread_attr_destroy`; `pila` está alineada a una página, mide `PILA` y sigue ahí hasta
        // después de `pthread_join`, como `encargo`, que el hilo solo lee.
        unsafe {
            assert_eq!(libc::pthread_attr_init(&raw mut atributos), 0);
            assert_eq!(
                libc::pthread_attr_setstack(&raw mut atributos, pila, PILA),
                0
            );
            let creado = libc::pthread_create(
                &raw mut hilo,
                &raw const atributos,
                correr,
                (&raw const encargo).cast_mut().cast(),
            );
            assert_eq!(creado, 0, "no se crea el hilo");
            libc::pthread_attr_destroy(&raw mut atributos);
        }
        while encargo.estado.load(Ordering::Acquire) != ACABADA {
            std::thread::yield_now();
        }

        // SAFETY: los `PILA` bytes son nuestros y están escritos desde el principio. El hilo está quieto en su bucle, y lo que
        // pueda escribir ahí está por encima de lo que ha dejado la operación. Volátil, para leer lo que hay y no lo que el
        // compilador crea que hay.
        let toda: Vec<u8> = (0..PILA)
            .map(|i| unsafe { ptr::read_volatile(pila.cast::<u8>().add(i)) })
            .collect();
        encargo.estado.store(VETE, Ordering::Release);
        // SAFETY: el hilo existe y nadie más lo espera; después ya no usa la pila, que se devuelve una vez.
        unsafe {
            assert_eq!(libc::pthread_join(hilo, ptr::null_mut()), 0);
            assert_eq!(libc::munmap(pila, PILA), 0);
        }

        let base = encargo.base.load(Ordering::Relaxed) - pila.addr();
        let fondo = toda
            .iter()
            .position(|&b| b != PINTURA)
            .expect("algo escribe");
        assert!(fondo > PILA / 4 * 3, "la pila se queda corta");
        Resto {
            bytes: toda[fondo..].to_vec(),
            profundidad: base - fondo,
        }
    }
}

#[cfg(not(any(target_os = "linux", target_os = "android")))]
mod hilo {
    pub(super) fn medir(_: &dyn Fn()) -> super::Resto {
        unreachable!("main lo mira antes")
    }
}

const AES: &str = "AES-256-GCM: la clave";
const CHACHA: &str = "ChaCha20-Poly1305: la clave";
const SERPENT: &str = "Serpent-256-GCM: la clave";
const CASCADA: &str = "Cascada: la clave de entrada";
const CASCADA_SERPENT: &str = "Cascada: la de la capa de Serpent";
const CASCADA_AES: &str = "Cascada: la de la capa de AES";
const HIBP: &str = "SHA-1 de HIBP: la contraseña";
const H0: &str = "Argon2id: H0";

/// Las filas de la tabla de AU1-2 en las que quedaba algo: el control de la 3.12.
const FILAS: [&str; 8] = [
    AES,
    CHACHA,
    SERPENT,
    CASCADA,
    CASCADA_SERPENT,
    CASCADA_AES,
    HIBP,
    H0,
];

/// Si la fila se ha visto con esta arquitectura y estos backends, y por eso se exige (`medidas-parte-3-pila.md`):
///
/// - la clave de AES, donde hay instrucciones de AES: por software, el crate la guarda con los bits repartidos y no aparece tal cual;
/// - H0, solo en x86_64, como en AU1-2.
fn se_exige(fila: &str) -> bool {
    match fila {
        AES => !cfg!(any(target_arch = "arm", aes_backend = "soft")),
        H0 => cfg!(target_arch = "x86_64"),
        _ => true,
    }
}

/// Un secreto que se busca.
struct Aguja {
    nombre: &'static str,
    bytes: Vec<u8>,
    /// La fila de [`FILAS`] a la que pertenece.
    fila: Option<&'static str>,
}

impl Aguja {
    fn nueva(nombre: &'static str, bytes: &[u8]) -> Self {
        assert!(bytes.len() >= 8, "{nombre} es muy corto");
        Self {
            nombre,
            bytes: bytes.to_vec(),
            fila: None,
        }
    }

    fn de(mut self, fila: &'static str) -> Self {
        assert!(FILAS.contains(&fila), "{fila}");
        self.fila = Some(fila);
        self
    }
}

/// Lo que se ha encontrado de una [`Aguja`].
#[derive(Clone, Copy, PartialEq)]
struct Hallazgo {
    enteras: usize,
    /// Trozos de 8 bytes que están, y los que hay.
    trozos: (usize, usize),
    al_reves: usize,
    /// A qué distancia de quien llama está el trozo más hondo, del derecho o del revés; 0 si no hay ninguno.
    honda: usize,
}

fn buscar(resto: &Resto, secreto: &[u8]) -> Hallazgo {
    let mut honda = 0;
    let mut estan = |bytes: &[u8]| {
        let (trozos, _) = bytes.as_chunks::<8>();
        trozos
            .iter()
            .filter(|t| {
                let donde = resto.bytes.windows(8).position(|v| v == t.as_slice());
                if let Some(i) = donde {
                    honda = honda.max(resto.profundidad.saturating_sub(i));
                }
                donde.is_some()
            })
            .count()
    };
    let derecho = estan(secreto);
    let al_reves = [4, 8]
        .map(|n| {
            let vuelto: Vec<u8> = secreto
                .chunks(n)
                .flat_map(|p| p.iter().rev().copied())
                .collect();
            estan(&vuelto)
        })
        .into_iter()
        .max()
        .unwrap_or(0);
    Hallazgo {
        enteras: resto
            .bytes
            .windows(secreto.len())
            .filter(|v| *v == secreto)
            .count(),
        trozos: (derecho, secreto.len() / 8),
        al_reves,
        honda,
    }
}

/// Una operación y los secretos que se le buscan.
struct Caso {
    nombre: &'static str,
    agujas: Vec<Aguja>,
    operacion: Box<dyn Fn()>,
}

fn caso(
    nombre: &'static str,
    agujas: impl Into<Vec<Aguja>>,
    operacion: impl Fn() + 'static,
) -> Caso {
    Caso {
        nombre,
        agujas: agujas.into(),
        operacion: Box::new(operacion),
    }
}

/// Deja `valor` sin soltar: soltarlo llama a otras funciones, que escriben encima de lo que se quiere mirar.
fn olvidar<T>(valor: T) {
    core::mem::forget(black_box(valor));
}

/// `n` bytes inventados, distintos para cada `nombre`.
fn inventado(nombre: &str, n: usize) -> Vec<u8> {
    (0_u8..)
        .flat_map(|i| {
            resumir(Resumen::Sha256, &[nombre.as_bytes(), &[i]].concat()).expect("cabe")[..]
                .to_vec()
        })
        .take(n)
        .collect()
}

/// `bytes` en el montón, con su largo en el tipo.
fn caja<const N: usize>(bytes: &[u8]) -> Box<[u8; N]> {
    bytes
        .to_vec()
        .into_boxed_slice()
        .try_into()
        .expect("mide lo que dice")
}

fn hex(texto: &str) -> Vec<u8> {
    (0..texto.len())
        .step_by(2)
        .map(|i| u8::from_str_radix(&texto[i..i + 2], 16).expect("hex"))
        .collect()
}

fn hkdf(ikm: &[u8], sal: Option<&[u8]>, info: &[u8]) -> Vec<u8> {
    let mut clave = vec![0; 32];
    hkdf_sha256(ikm, sal, info, &mut clave).expect("cabe");
    clave
}

/// La clave con el relleno de HMAC, que es como `hmac` la deja.
fn con_pad(clave: &[u8], pad: u8) -> Vec<u8> {
    clave.iter().map(|b| b ^ pad).collect()
}

fn unidades(texto: &str) -> Vec<u16> {
    texto.encode_utf16().collect()
}

// ---- Las filas de la tabla del plan general ----

const NONCE: [u8; 12] = *b"nonce de 12.";
const AAD: &[u8] = b"datos asociados";

/// Un cifrado: al sellar, al abrir y al preparar la clave para muchos mensajes (los archivos).
fn cifrado(
    (al_sellar, al_abrir, al_preparar): (&'static str, &'static str, &'static str),
    alg: Alg,
    clave: &[u8],
    nonce: [u8; 12],
    agujas: impl Fn() -> Vec<Aguja>,
) -> Vec<Caso> {
    let texto = inventado("texto en claro", 200);
    let clave: Box<[u8; 32]> = caja(clave);
    let sellado = sellar(alg, &clave, &nonce, AAD, &texto).expect("cifra");
    let (k1, k2, k3) = (clave.clone(), clave.clone(), clave);
    vec![
        caso(al_sellar, agujas(), move || {
            olvidar(sellar(alg, &k1, &nonce, AAD, &texto));
        }),
        caso(al_abrir, agujas(), move || {
            olvidar(abrir(alg, &k2, &nonce, AAD, &sellado).expect("autentica"));
        }),
        caso(al_preparar, agujas(), move || {
            olvidar(Preparado::nuevo(alg, &k3));
        }),
    ]
}

/// El GCM de `C` como lo hace `gcm` de `prim/aead.rs`, sin el resto del núcleo: construir el cifrado y sellar.
fn gcm<C>(nombre: &'static str, clave: &[u8], fila: Option<&'static str>) -> Caso
where
    C: BlockCipherEncrypt + BlockSizeUser<BlockSize = U16> + KeyInit + 'static,
{
    let mut aguja = Aguja::nueva("la clave", clave);
    aguja.fila = fila;
    let clave: Box<[u8; 32]> = caja(clave);
    caso(nombre, [aguja], move || {
        let cifrado = C::new_from_slice(&clave[..])
            .map(AesGcm::<C, U12>::from)
            .unwrap_or_else(|_| unreachable!("32 bytes"));
        let mut buf = vec![7; 200];
        let etiqueta = cifrado.encrypt_inout_detached(&NONCE.into(), AAD, (&mut buf[..]).into());
        olvidar((buf, etiqueta.expect("cabe")));
    })
}

/// Lo mismo con ChaCha20-Poly1305.
fn chacha(nombre: &'static str, clave: &[u8]) -> Caso {
    let aguja = Aguja::nueva("la clave", clave).de(CHACHA);
    let clave: Box<[u8; 32]> = caja(clave);
    caso(nombre, [aguja], move || {
        let cifrado = ChaCha20Poly1305::new_from_slice(&clave[..]).expect("32 bytes");
        let mut buf = vec![7; 200];
        let etiqueta = cifrado.encrypt_inout_detached(&NONCE.into(), AAD, (&mut buf[..]).into());
        olvidar((buf, etiqueta.expect("cabe")));
    })
}

fn cifrados() -> Vec<Caso> {
    let clave = inventado("clave de cifrado", 32);
    let sola = |fila: Option<&'static str>| {
        let clave = clave.clone();
        move || {
            let mut aguja = Aguja::nueva("la clave", &clave);
            aguja.fila = fila;
            vec![aguja]
        }
    };
    let mut casos = cifrado(
        (
            "AES-256-GCM, sellar",
            "AES-256-GCM, abrir",
            "AES-256-GCM, preparar",
        ),
        Alg::Aes256Gcm,
        &clave,
        NONCE,
        sola(Some(AES)),
    );
    // RFC 8439, §2.8.2: la clave de un solo uso de Poly1305 está en el vector.
    let de_la_rfc: Vec<u8> = (0x80..0xa0).collect();
    let mut nonce = [
        0x07, 0, 0, 0, 0x40, 0x41, 0x42, 0x43, 0x44, 0x45, 0x46, 0x47,
    ];
    let de_poly = hex("7bac2b252db447af09b67a55a4e955840ae1d6731075d9eb2a9375783ed553ff");
    casos.extend(cifrado(
        (
            "ChaCha20-Poly1305, sellar",
            "ChaCha20-Poly1305, abrir",
            "ChaCha20-Poly1305, preparar",
        ),
        Alg::ChaCha20Poly1305,
        &de_la_rfc.clone(),
        nonce,
        || {
            vec![
                Aguja::nueva("la clave", &de_la_rfc).de(CHACHA),
                Aguja::nueva("la de un solo uso de Poly1305", &de_poly),
            ]
        },
    ));
    casos.extend(cifrado(
        (
            "Twofish-256-GCM, sellar",
            "Twofish-256-GCM, abrir",
            "Twofish-256-GCM, preparar",
        ),
        Alg::Twofish256Gcm,
        &clave,
        NONCE,
        sola(None),
    ));
    casos.extend(cifrado(
        (
            "Serpent-256-GCM, sellar",
            "Serpent-256-GCM, abrir",
            "Serpent-256-GCM, preparar",
        ),
        Alg::Serpent256Gcm,
        &clave,
        NONCE,
        sola(Some(SERPENT)),
    ));
    casos.extend(cifrado(
        (
            "Camellia-256-GCM, sellar",
            "Camellia-256-GCM, abrir",
            "Camellia-256-GCM, preparar",
        ),
        Alg::Camellia256Gcm,
        &clave,
        NONCE,
        sola(None),
    ));
    casos.extend(cifrado(
        ("Cascada, sellar", "Cascada, abrir", "Cascada, preparar"),
        Alg::Cascada,
        &clave,
        NONCE,
        || {
            vec![
                Aguja::nueva("la clave de entrada", &clave).de(CASCADA),
                Aguja::nueva(
                    "la de la capa de AES",
                    &hkdf(&clave, None, b"seguridad-cascade-AES_256_GCM"),
                )
                .de(CASCADA_AES),
                Aguja::nueva(
                    "la de la capa de Twofish",
                    &hkdf(&clave, None, b"seguridad-cascade-TWOFISH_256_GCM"),
                ),
                Aguja::nueva(
                    "la de la capa de Serpent",
                    &hkdf(&clave, None, b"seguridad-cascade-SERPENT_256_GCM"),
                )
                .de(CASCADA_SERPENT),
            ]
        },
    ));
    casos.extend([
        gcm::<Aes256>("aes-gcm, el crate", &clave, Some(AES)),
        chacha("chacha20poly1305, el crate", &clave),
        gcm::<Twofish>("twofish en GCM, el crate", &clave, None),
        gcm::<Serpent>("serpent en GCM, el crate", &clave, Some(SERPENT)),
        gcm::<Camellia256>("camellia en GCM, el crate", &clave, None),
    ]);
    casos
}

fn contrasenas() -> Vec<Caso> {
    // 40 letras: 40 bytes en UTF-8.
    let texto = "una-frase-inventada-para-medir-la-pila-1";
    let (utf8, utf16) = (texto.as_bytes(), unidades(texto));
    let en_utf16: Vec<u8> = utf16.iter().flat_map(|u| u.to_le_bytes()).collect();
    let sal: Box<[u8; 16]> = caja(&inventado("sal", 16));
    let coste = Coste {
        memoria_kib: 1024,
        iteraciones: 2,
        paralelismo: 1,
    };
    let derivar = move |u: &[u16], sal: &[u8; 16]| {
        argon2id_del_puente(u, Uso::Existente, sal, (1024, 2, 1), 1 << 20, 32).expect("deriva")
    };
    let derivada = derivar(&utf16, &sal).to_vec();
    // RFC 9106, §3.2: H0.
    let numeros = |n: &[u32]| n.iter().flat_map(|v| v.to_le_bytes()).collect::<Vec<u8>>();
    let h0 = resumir(
        Resumen::Blake2b512,
        &[
            &numeros(&[1, 32, coste.memoria_kib, coste.iteraciones, 0x13, 2, 40])[..],
            utf8,
            &numeros(&[16]),
            &sal[..],
            &numeros(&[0, 0]),
        ]
        .concat(),
    )
    .expect("cabe");
    let otras = utf16.clone();
    vec![
        caso(
            "SHA-1 de HIBP",
            [
                Aguja::nueva("la contraseña en UTF-8", utf8).de(HIBP),
                Aguja::nueva("la contraseña en UTF-16", &en_utf16),
            ],
            move || olvidar(sha1_hex_contrasena(&otras)),
        ),
        caso(
            "Argon2id",
            [
                Aguja::nueva("H0", &h0).de(H0),
                Aguja::nueva("la contraseña en UTF-8", utf8),
                Aguja::nueva("la contraseña en UTF-16", &en_utf16),
                Aguja::nueva("la clave derivada", &derivada),
            ],
            move || olvidar(derivar(&utf16, &sal)),
        ),
    ]
}

// ---- Los resúmenes, HMAC y HKDF ----

fn resumenes() -> Vec<Caso> {
    let datos = inventado("datos de un resumen", 48);
    let mut casos: Vec<Caso> = [
        ("SHA-1", Resumen::Sha1),
        ("SHA-256", Resumen::Sha256),
        ("SHA-512", Resumen::Sha512),
        ("SHA3-256", Resumen::Sha3_256),
        ("BLAKE2b-512", Resumen::Blake2b512),
        ("BLAKE3-256", Resumen::Blake3_256),
    ]
    .into_iter()
    .map(|(nombre, alg)| {
        let datos = datos.clone();
        let da = resumir(alg, &datos).expect("cabe");
        caso(
            nombre,
            [
                Aguja::nueva("los datos", &datos),
                Aguja::nueva("el resumen", &da),
            ],
            move || olvidar(resumir(alg, &datos)),
        )
    })
    .collect();

    let clave = inventado("clave de HMAC", 32);
    let agujas = || {
        [
            Aguja::nueva("la clave", &clave),
            Aguja::nueva("la clave ⊕ ipad", &con_pad(&clave, 0x36)),
            Aguja::nueva("la clave ⊕ opad", &con_pad(&clave, 0x5c)),
        ]
    };
    let (k1, k2) = (clave.clone(), clave.clone());
    casos.push(caso("HMAC-SHA256", agujas(), move || {
        olvidar(hmac_sha256(&k1, AAD));
    }));
    casos.push(caso("HMAC-SHA512", agujas(), move || {
        olvidar(hmac_sha512(&k2, AAD));
    }));

    let ikm = inventado("material de HKDF", 32);
    let prk = hmac_sha256(&[0; 32], &ikm).expect("cabe");
    casos.push(caso(
        "HKDF-SHA256",
        [
            Aguja::nueva("el material", &ikm),
            Aguja::nueva("el PRK", &prk),
            Aguja::nueva("el PRK ⊕ ipad", &con_pad(&prk, 0x36)),
            Aguja::nueva("el PRK ⊕ opad", &con_pad(&prk, 0x5c)),
            Aguja::nueva("la clave derivada", &hkdf(&ikm, None, b"info")),
        ],
        move || {
            let mut clave = vec![0; 32];
            hkdf_sha256(&ikm, None, b"info", &mut clave).expect("cabe");
            olvidar(clave);
        },
    ));
    casos
}

// ---- La clave pública ----

/// Los bytes de `ikmE` hechos generador, como `Semilla` de `pk/hpke.rs`.
struct Dado(Vec<u8>);

impl TryRng for Dado {
    type Error = core::convert::Infallible;

    fn try_next_u32(&mut self) -> Result<u32, Self::Error> {
        unreachable!("no se le piden números")
    }

    fn try_next_u64(&mut self) -> Result<u64, Self::Error> {
        unreachable!("no se le piden números")
    }

    fn try_fill_bytes(&mut self, destino: &mut [u8]) -> Result<(), Self::Error> {
        destino.copy_from_slice(&self.0[..destino.len()]);
        Ok(())
    }
}

impl TryCryptoRng for Dado {}

fn ml_kem() -> Vec<Caso> {
    type Privada = ml_kem_768::DecapsulationKey;
    let semilla = inventado("semilla de ML-KEM", 64);
    let azar = inventado("azar de ML-KEM", 32);
    let privada = |s: &[u8]| Privada::from_seed(s.try_into().expect("64 bytes"));
    let yo = Box::new(privada(&semilla));
    let publica = Box::new(yo.encapsulation_key().clone());
    let (cifrado, acordado) = publica.encapsulate_with_rng(&mut Dado(azar.clone()));
    let cifrado = Box::new(cifrado);
    assert!(yo.decapsulate(&cifrado) == acordado);
    let (d, z) = semilla.split_at(32);
    let agujas = [
        Aguja::nueva("d (de la semilla)", d),
        Aguja::nueva("z (de la semilla)", z),
    ];
    let abrir = [
        Aguja::nueva("z (de la semilla)", z),
        Aguja::nueva("m", &azar),
        Aguja::nueva("el secreto acordado", &acordado),
    ];
    let sellar = [
        Aguja::nueva("m", &azar),
        Aguja::nueva("el secreto acordado", &acordado),
    ];
    vec![
        caso("ml-kem, la clave de su semilla", agujas, move || {
            olvidar(Box::new(privada(&semilla)));
        }),
        caso("ml-kem, encapsular", sellar, move || {
            olvidar(publica.encapsulate_with_rng(&mut Dado(azar.clone())));
        }),
        caso("ml-kem, desencapsular", abrir, move || {
            olvidar(yo.decapsulate(&cifrado));
        }),
    ]
}

/// Una privada de X-Wing inventada (el SHA-256 de «clavero pila xwing») y su SHAKE256 de 96 bytes, que es de donde salen la
/// semilla de ML-KEM y la privada de X25519 (`draft-connolly-cfrg-xwing-kem`). Los da `hashlib` de Python: el SHAKE del núcleo
/// no se puede llamar desde aquí. [`x_wing`] comprueba que son los del crate.
const XWING: &str = "ca74a6bd6d79a7f429004dc0e37556dfa266b96362ccefa0485688b88244cc85";
const XWING_EXPANDIDA: &str = "7449024dd5f406d4c5f3f6fb0e08b8e43ee26510ea54dfce6865578a000568bd\
    c003969869a79fb6b53f0d46e9793c3e28b454dadafc8a4d32365807f65dfb41\
    e69c45fe65a0083a26b77eb905ead295705dd9c8c388af6ed848b106ce8b6cf8";

/// Las privadas de dentro de X-Wing.
fn de_xwing() -> [Aguja; 4] {
    let dentro = hex(XWING_EXPANDIDA);
    [
        Aguja::nueva("la privada", &hex(XWING)),
        Aguja::nueva("d de ML-KEM", &dentro[..32]),
        Aguja::nueva("z de ML-KEM", &dentro[32..64]),
        Aguja::nueva("la privada de X25519", &dentro[64..]),
    ]
}

fn privada_de_xwing() -> <XWing as Kem>::PrivateKey {
    <XWing as Kem>::PrivateKey::from_bytes(&hex(XWING)).expect("32 bytes")
}

/// X-Wing, con el tipo con el que lo usa el núcleo (`pk/hpke.rs`), que es el del crate `x-wing`.
fn x_wing() -> Vec<Caso> {
    let yo = Box::new(privada_de_xwing());
    let publica = Box::new(XWing::sk_to_pk(&yo));
    // El control de XWING_EXPANDIDA: de ella salen las dos claves públicas.
    let dentro = hex(XWING_EXPANDIDA);
    let suya = publica.to_bytes();
    let de_ml_kem = ml_kem_768::DecapsulationKey::from_seed(dentro[..64].try_into().expect("64"));
    let de_x25519: [u8; 32] = dentro[64..].try_into().expect("32");
    assert!(ml_kem::KeyExport::to_bytes(de_ml_kem.encapsulation_key())[..] == suya[..1184]);
    assert!(PublicKey::from(&StaticSecret::from(de_x25519)).as_bytes()[..] == suya[1184..]);

    let azar = inventado("azar de X-Wing", 64);
    let (acordado, enc) =
        XWing::encap_with_rng(&publica, None, &mut Dado(azar.clone())).expect("cifra");
    let enc = Box::new(enc);
    let clave = hex(XWING);
    let mut abrir: Vec<Aguja> = de_xwing().into();
    abrir.push(Aguja::nueva("el secreto acordado", &acordado.0));
    let sellar = [
        Aguja::nueva("el azar para ML-KEM", &azar[..32]),
        Aguja::nueva("el azar para X25519", &azar[32..]),
        Aguja::nueva("el secreto acordado", &acordado.0),
    ];
    vec![
        caso("x-wing, la clave de sus bytes", de_xwing(), move || {
            olvidar(Box::new(
                <XWing as Kem>::PrivateKey::from_bytes(&clave).expect("32 bytes"),
            ));
        }),
        caso("x-wing, encapsular", sellar, move || {
            olvidar(XWing::encap_with_rng(
                &publica,
                None,
                &mut Dado(azar.clone()),
            ));
        }),
        caso("x-wing, desencapsular", abrir, move || {
            olvidar(XWing::decap(&yo, None, &enc));
        }),
    ]
}

/// Lo que HPKE en modo base sin PSK saca del secreto acordado con la etiqueta `que` (RFC 9180, §4 y §5.1): la clave con la que sella
/// («key», 32 bytes), para poder buscarla, o su primer *nonce* («base_nonce», 12).
fn de_hpke(acordado: &[u8], info: &[u8], que: &[u8], largo: u8) -> Vec<u8> {
    // «HPKE», X-Wing, HKDF-SHA256 y ChaCha20-Poly1305.
    const SUITE: &[u8] = b"HPKE\x64\x7a\x00\x01\x00\x03";
    let extraer = |sal: &[u8], etiqueta: &[u8], ikm: &[u8]| {
        let sal = if sal.is_empty() { &[0; 32][..] } else { sal };
        hmac_sha256(sal, &[b"HPKE-v1", SUITE, etiqueta, ikm].concat()).expect("cabe")
    };
    let contexto = [
        &[0][..],
        &extraer(b"", b"psk_id_hash", b""),
        &extraer(b"", b"info_hash", info),
    ]
    .concat();
    let secreto = extraer(acordado, b"secret", b"");
    let info = [&[0, largo][..], b"HPKE-v1", SUITE, que, &contexto].concat();
    let mut clave = vec![0; largo.into()];
    prim::resumen::hkdf_expand_sha256(&secreto, &info, &mut clave).expect("cabe");
    clave
}

fn hpke_entero() -> Vec<Caso> {
    use hpke::aead::{AeadCtxR, AeadCtxS, AeadTag, ChaCha20Poly1305};
    use hpke::kdf::HkdfSha256;
    type Emisor = AeadCtxS<ChaCha20Poly1305, HkdfSha256, XWing>;
    type Receptor = AeadCtxR<ChaCha20Poly1305, HkdfSha256, XWing>;
    const INFO: &[u8] = b"info de la medida";

    let yo = Box::new(privada_de_xwing());
    let publica = Box::new(XWing::sk_to_pk(&yo));
    let azar = inventado("azar de HPKE", 64);
    let texto = inventado("texto de HPKE", 48);
    let (acordado, _) =
        XWing::encap_with_rng(&publica, None, &mut Dado(azar.clone())).expect("cifra");
    let clave = de_hpke(&acordado.0, INFO, b"key", 32);

    let enviar = move |publica: &<XWing as Kem>::PublicKey, azar: &[u8], texto: &[u8]| {
        let (enc, mut emisor): (_, Emisor) =
            hpke::setup_sender_with_rng(&OpModeS::Base, publica, INFO, &mut Dado(azar.to_vec()))
                .expect("cifra");
        let mut sellado = texto.to_vec();
        let etiqueta = emisor
            .seal_inout_detached((&mut sellado[..]).into(), AAD)
            .expect("sella");
        let mut exportada = vec![0; 32];
        emisor.export(b"otra", &mut exportada).expect("cabe");
        (
            Box::new(enc),
            sellado,
            etiqueta.to_bytes().to_vec(),
            exportada,
        )
    };
    let (enc, sellado, etiqueta, exportada) = enviar(&publica, &azar, &texto);
    // El control de `de_hpke`: con esa clave y ese nonce sale lo mismo.
    let nonce = *caja(&de_hpke(&acordado.0, INFO, b"base_nonce", 12));
    assert_eq!(
        sellar(Alg::ChaCha20Poly1305, &caja(&clave), &nonce, AAD, &texto).expect("cifra"),
        [&sellado[..], &etiqueta].concat(),
        "la clave de HPKE"
    );

    let comunes = || {
        vec![
            Aguja::nueva("el secreto acordado", &acordado.0),
            Aguja::nueva("la clave de cifrar", &clave),
            Aguja::nueva("la clave exportada", &exportada),
            Aguja::nueva("el texto", &texto),
        ]
    };
    let mut abrir = comunes();
    abrir.extend(de_xwing());
    let mut sella = comunes();
    sella.push(Aguja::nueva("el azar para ML-KEM", &azar[..32]));
    sella.push(Aguja::nueva("el azar para X25519", &azar[32..]));
    let texto_claro = texto.clone();
    vec![
        caso("hpke, enviar, sellar y exportar", sella, move || {
            olvidar(enviar(&publica, &azar, &texto_claro));
        }),
        caso("hpke, recibir, abrir y exportar", abrir, move || {
            let mut receptor: Receptor =
                hpke::setup_receiver(&OpModeR::Base, &*yo, &*enc, INFO).expect("es para mí");
            let mut buf = sellado.clone();
            let etiqueta = AeadTag::from_bytes(&etiqueta).expect("16 bytes");
            receptor
                .open_inout_detached((&mut buf[..]).into(), AAD, &etiqueta)
                .expect("autentica");
            let mut exportada = vec![0; 32];
            receptor.export(b"otra", &mut exportada).expect("cabe");
            olvidar((buf, exportada));
        }),
    ]
}

fn curvas() -> Vec<Caso> {
    let semilla = inventado("semilla de Ed25519", 32);
    let expandida = Sha512::digest(&semilla);
    let mut escalar = expandida[..32].to_vec();
    escalar[0] &= 248;
    escalar[31] = escalar[31] & 63 | 64;
    let agujas = || {
        [
            Aguja::nueva("la semilla", &semilla),
            Aguja::nueva("el escalar", &escalar),
            Aguja::nueva("el prefijo de los nonces", &expandida[32..]),
        ]
    };
    let clave = Box::new(SigningKey::from_bytes(&caja(&semilla)));
    let (s1, s2): (Box<[u8; 32]>, Box<[u8; 32]>) = (caja(&semilla), caja(&escalar));

    let mia = inventado("privada de X25519", 32);
    let suya = PublicKey::from(&StaticSecret::from(*caja::<32>(&inventado(
        "otra privada",
        32,
    ))));
    let secreta = Box::new(StaticSecret::from(*caja::<32>(&mia)));
    let acordado = secreta.diffie_hellman(&suya).as_bytes().to_vec();
    let mut ajustada = mia.clone();
    ajustada[0] &= 248;
    ajustada[31] = ajustada[31] & 127 | 64;
    let (m1, m2): (Box<[u8; 32]>, Box<[u8; 32]>) = (caja(&mia), caja(&mia));
    let punto = MontgomeryPoint(suya.to_bytes());
    vec![
        caso(
            "ed25519-dalek, la clave de su semilla",
            agujas(),
            move || {
                olvidar(Box::new(SigningKey::from_bytes(&s1)));
            },
        ),
        caso("ed25519-dalek, firmar", agujas(), move || {
            olvidar(clave.sign(AAD));
        }),
        caso(
            "x25519-dalek, acordar",
            [
                Aguja::nueva("la privada", &mia),
                Aguja::nueva("la privada ajustada", &ajustada),
                Aguja::nueva("el secreto acordado", &acordado),
            ],
            move || {
                olvidar(StaticSecret::from(*m1).diffie_hellman(&suya));
            },
        ),
        caso(
            "curve25519-dalek, Montgomery",
            [
                Aguja::nueva("el escalar", &mia),
                Aguja::nueva("el escalar ajustado", &ajustada),
                Aguja::nueva("el punto", &acordado),
            ],
            move || {
                olvidar(punto.mul_clamped(*m2));
            },
        ),
        caso(
            "curve25519-dalek, Edwards por la base",
            [Aguja::nueva(
                "el escalar",
                &Scalar::from_bytes_mod_order(*s2).to_bytes(),
            )],
            move || {
                olvidar(EdwardsPoint::mul_base(&Scalar::from_bytes_mod_order(*s2)));
            },
        ),
    ]
}

/// Las mismas, por las funciones del núcleo que llama el puente.
fn identidades() -> Vec<Caso> {
    let semilla = inventado("semilla de una identidad", 32);
    let ed = hkdf(&semilla, None, b"seguridad-identity-ed25519-v1");
    let xwing = hkdf(&semilla, None, b"seguridad-identity-xwing-v1");
    let suyas = || {
        vec![
            Aguja::nueva("la semilla", &semilla),
            Aguja::nueva("la privada de Ed25519", &ed),
            Aguja::nueva("la privada de X-Wing", &xwing),
        ]
    };
    let yo = || Box::new(Identidad::desde_semilla(&caja(&semilla)).expect("vale"));
    let (quien, para) = (yo(), yo());
    let (ed_publica, kem_publica) = (Box::new(para.ed()), Box::new(para.kem()));
    let texto = inventado("texto", 24)
        .iter()
        .flat_map(|b| format!("{b:02x}").into_bytes())
        .collect::<Vec<u8>>();
    let ikm_e: Box<[u8; 64]> = caja(&inventado("ikmE", 64));
    let cifrar =
        move |texto: &[u8], ed: &[u8; 32], kem: &[u8; 1216], de: &Identidad, ikm: &[u8; 64]| {
            let para = Destinatario::leer(ed, kem).expect("vale");
            mensaje::cifrar(texto, &para, Some(de), ikm).expect("cifra")
        };
    let cifrado = cifrar(&texto, &ed_publica, &kem_publica, &quien, &ikm_e);
    let en_base64 = &cifrado[b"SGM1:".len()..];
    let mut datos = Vec::new();
    formato::base64::leer_canonico(
        en_base64.iter().map(|&c| c.into()),
        en_base64.len(),
        &mut datos,
    )
    .expect("es Base64url");
    let mut al_cifrar = suyas();
    al_cifrar.extend([
        Aguja::nueva("el texto", &texto),
        Aguja::nueva("el azar para ML-KEM", &ikm_e[..32]),
        Aguja::nueva("el azar para X25519", &ikm_e[32..]),
    ]);
    let mut al_abrir = suyas();
    al_abrir.push(Aguja::nueva("el texto", &texto));
    let de_identidad = suyas();
    let s: Box<[u8; 32]> = caja(&semilla);
    vec![
        caso("identidad, de su semilla", de_identidad, move || {
            olvidar(Box::new(Identidad::desde_semilla(&s).expect("vale")));
        }),
        caso("mensaje firmado, cifrar", al_cifrar, move || {
            olvidar(cifrar(&texto, &ed_publica, &kem_publica, &quien, &ikm_e));
        }),
        caso("mensaje firmado, abrir", al_abrir, move || {
            let mut datos = datos.clone();
            olvidar(mensaje::abrir(&para, &mut datos).expect("autentica"));
            olvidar(datos);
        }),
    ]
}

// ---- El control del propio método ----

/// Escribe `n` bytes de pila y deja `secreto` en el fondo, como lo dejaría un crate que no borra.
#[inline(never)]
fn dejar<const N: usize>(secreto: &[u8]) {
    let mut marco = [0x11_u8; N];
    marco[..secreto.len()].copy_from_slice(secreto);
    black_box(&mut marco);
}

/// El método encuentra lo que hay y no lo que no hay, y mide bien la profundidad.
fn control() {
    const MARCO: usize = 100_000;
    let secreto = inventado("control", 32);
    let de = |operacion: &dyn Fn()| {
        let resto = hilo::medir(operacion);
        (buscar(&resto, &secreto), resto.profundidad)
    };
    let (nada, _) = de(&|| {
        black_box(secreto.iter().fold(0_u8, |a, b| a ^ b));
    });
    assert!(nada.enteras == 0 && nada.trozos == (0, 4) && nada.al_reves == 0);
    let (entera, profundidad) = de(&|| dejar::<MARCO>(&secreto));
    assert!(entera.enteras >= 1 && entera.trozos == (4, 4));
    assert!(
        (MARCO..MARCO + 4096).contains(&profundidad),
        "{profundidad}"
    );
    assert!(
        (MARCO - 64..MARCO + 4096).contains(&entera.honda),
        "{}",
        entera.honda
    );
    // Tres de sus cuatro trozos, desordenados.
    let partido = [&secreto[16..24], &[0; 5], &secreto[..8], &secreto[24..]].concat();
    let (a_trozos, _) = de(&|| dejar::<256>(&partido));
    assert!(a_trozos.enteras == 0 && a_trozos.trozos == (3, 4));
    let vuelto: Vec<u8> = secreto
        .chunks(4)
        .flat_map(|p| p.iter().rev().copied())
        .collect();
    let (al_reves, _) = de(&|| dejar::<256>(&vuelto));
    assert!(al_reves.enteras == 0 && al_reves.trozos.0 == 0 && al_reves.al_reves == 4);
}

/// Las veces que se mide cada caso.
const VECES: usize = 5;

fn main() {
    if !SE_PUEDE {
        println!("pila: aquí no se mide, solo en Linux");
        return;
    }
    control();
    let casos: Vec<Caso> = [
        cifrados(),
        contrasenas(),
        resumenes(),
        ml_kem(),
        x_wing(),
        hpke_entero(),
        curvas(),
        identidades(),
    ]
    .into_iter()
    .flatten()
    .collect();
    println!(
        "| Operación | Profundidad (bytes) | Secreto | Enteras | A trozos | Al revés | La copia más honda (bytes) |"
    );
    println!("|---|---|---|---|---|---|---|");
    let mut vistas = Vec::new();
    for caso in &casos {
        let restos: Vec<Resto> = (0..VECES).map(|_| hilo::medir(&caso.operacion)).collect();
        let entre = |v: &[usize]| {
            let (a, b) = (v.iter().min().expect("hay"), v.iter().max().expect("hay"));
            if a == b {
                a.to_string()
            } else {
                format!("{a} a {b}")
            }
        };
        let profundidad = entre(&restos.iter().map(|r| r.profundidad).collect::<Vec<_>>());
        for aguja in &caso.agujas {
            let h: Vec<Hallazgo> = restos.iter().map(|r| buscar(r, &aguja.bytes)).collect();
            let de = |f: fn(&Hallazgo) -> usize| entre(&h.iter().map(f).collect::<Vec<_>>());
            let hay = h[0].trozos.1;
            println!(
                "| {} | {profundidad} | {} | {} | {} de {hay} | {} de {hay} | {} |",
                caso.nombre,
                aguja.nombre,
                de(|h| h.enteras),
                de(|h| h.trozos.0),
                de(|h| h.al_reves),
                de(|h| h.honda),
            );
            // De la contraseña de HIBP, en x86_64 solo quedan trozos; lo demás está todo.
            let bastan = if aguja.fila == Some(HIBP) { 1 } else { hay };
            if h.iter().all(|h| h.trozos.0 >= bastan) {
                vistas.extend(aguja.fila);
            }
        }
    }
    println!("pila: {} casos, {VECES} veces cada uno", casos.len());
    // Solo en *release*: es como se compila la `.so`, y otro perfil deja otras copias.
    let faltan: Vec<&str> = FILAS.into_iter().filter(|f| !vistas.contains(f)).collect();
    let mal: Vec<&str> = faltan.iter().copied().filter(|f| se_exige(f)).collect();
    println!("pila: filas de AU1-2 que no se ven aquí: {faltan:?}");
    assert!(
        cfg!(debug_assertions) || mal.is_empty(),
        "el control de la 3.12 ya no las encuentra: {mal:?}"
    );
}
