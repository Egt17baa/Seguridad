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
//! - **El marco de la prueba** es el de la función que llama al núcleo: los argumentos que se pasan por valor y lo que el núcleo
//!   devuelve por valor. Lo que hay ahí se cuenta aparte. Al núcleo se le llama con [`nucleo`], que no se pone en línea, para que ningún
//!   marco suyo acabe en ese.
//! - **El control de la 3.12** (R69-3) es por operación: cada una que tenga algún secreto de [`FILAS`] tiene que dejar hoy una señal
//!   suya, en *release* y donde se ha visto ([`se_exige`]). Una señal son [`SENAL`] trozos de 8 bytes, del derecho o del revés: no hace
//!   falta que esté entera. Además, cada fila exigida tiene que verse en alguna operación. Sin eso, no encontrar nada después de borrar no
//!   probaría nada, y por eso los pares de operación y secreto sin señal se imprimen como «sin control».
//! - No se fija cuántas copias hay ni dónde: el mismo código deja otras en cuanto el compilador pone otra función en línea, y basta
//!   añadir un caso a este archivo para verlo. Los casos «el crate» son el mismo cifrado sin el resto del núcleo, para comparar: no son
//!   operaciones de la app y no entran en el control.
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
/// El gancho de `formato/sobre.rs` con la *feature* `canario` (R66): aquí no apunta nada.
#[cfg(feature = "canario")]
mod canario {
    pub(crate) fn apuntar_claves(_: &[u8; 32], _: &[u8]) {}
}
#[path = "../src/error.rs"]
mod error;
#[path = "../src/formato/mod.rs"]
mod formato;
#[path = "../src/pk/mod.rs"]
mod pk;
#[path = "../src/prim/mod.rs"]
mod prim;

use core::sync::atomic::{AtomicUsize, Ordering};
use std::alloc::System;
use std::hint::black_box;
use std::sync::{Mutex, PoisonError};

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
use formato::flujo::{De, Flujo, REGISTRO, Sentido};
use formato::sobre::{Campos, abrir_clave, envolver_clave};
use hpke::kem::XWingRejectNonContrib as XWing;
use hpke::{Deserializable, Kem, OpModeR, OpModeS, Serializable};
use ml_kem::kem::{Decapsulate, Encapsulate};
use ml_kem::ml_kem_768;
use pk::archivo;
use pk::archivo_firmado::{self, ArchivoFirmado};
use pk::identidad::Identidad;
use pk::mensaje::{self, Destinatario};
use prim::aead::{Alg, Preparado, abrir, sellar};
use prim::contrasena::Uso;
use prim::kdf::{argon2id_del_puente, pbkdf2, scrypt};
use prim::resumen::{Resumen, hkdf_sha256, hmac_sha256, hmac_sha512, resumir, sha1_hex_contrasena};
use rand_core::{TryCryptoRng, TryRng};
use serpent::Serpent;
use twofish_tablas::Twofish;
use x25519_dalek::{PublicKey, StaticSecret};
use zeroize::Zeroizing;

/// El del núcleo: lo que se suelta se borra, como en la `.so`.
#[global_allocator]
static ASIGNADOR: AsignadorQueBorra<System> = AsignadorQueBorra::sobre(System);

/// Lo que borrará `borrar_pila` en cada entrada, en bytes. Provisional (R69-2, R71): se fija con la mayor de estas profundidades y las del
/// puente en ART, y en la 3.12 pasa a `src/pila.rs`.
const ZONA: usize = 104 * 1024;

/// Lo que hay en la pila antes de empezar.
const PINTURA: u8 = 0xC7;

/// Dónde se puede dar a un hilo una pila propia: `libc` solo entra en estos.
const SE_PUEDE: bool = cfg!(any(target_os = "linux", target_os = "android"));

/// Lo que queda de una operación: la pila desde el byte más hondo que se ha escrito, y a qué distancia de él está quien llama.
struct Resto {
    bytes: Vec<u8>,
    profundidad: usize,
    /// Cuánto de eso, por arriba, es de la prueba ([`marcar`]).
    marco: usize,
}

/// Hasta dónde baja el marco de la función de este archivo que llama al núcleo.
static MARCO: AtomicUsize = AtomicUsize::new(usize::MAX);

/// Apunta en [`MARCO`] dónde acaba el marco de quien la llama: está justo encima del suyo. Lo de más arriba (los argumentos, lo que
/// devuelve el núcleo por valor y lo que el compilador haya puesto en línea ahí) no lo puede borrar nadie desde dentro.
#[inline(never)]
fn marcar() {
    let aqui = 0_u8;
    MARCO.fetch_min(black_box(&raw const aqui).addr(), Ordering::Relaxed);
}

/// La pila propia y el hilo que corre en ella.
#[cfg(any(target_os = "linux", target_os = "android"))]
mod hilo {
    use core::ffi::c_void;
    use core::ptr;
    use core::sync::atomic::{AtomicU32, AtomicUsize, Ordering};
    use std::hint::black_box;

    use super::{MARCO, PINTURA, Resto};

    /// Lo que mide la pila: a ninguna operación le hace falta ni la cuarta parte.
    const PILA: usize = 4 << 20;
    /// Lo que hay debajo de la pila, sin permiso para nada: una operación que se saliera pararía ahí. Es un múltiplo de cualquier tamaño de
    /// página.
    const GUARDA: usize = 64 << 10;

    /// El hilo ha acabado la operación, y ya puede irse.
    const ACABADA: u32 = 1;
    const VETE: u32 = 2;

    struct Encargo<'a> {
        operacion: &'a (dyn Fn() + Sync),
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
        // Quieto, y sin llamar a nada: una llamada escribiría en la pila que se está leyendo. (En *debug* `spin_loop` es una
        // llamada, y escribe su dirección de retorno.)
        while encargo.estado.load(Ordering::Acquire) != VETE {
            core::hint::spin_loop();
        }
        ptr::null_mut()
    }

    /// Corre `operacion` en un hilo nuevo, con la pila pintada, y da lo que deja en ella.
    pub(super) fn medir(operacion: &(dyn Fn() + Sync)) -> Resto {
        MARCO.store(usize::MAX, Ordering::Relaxed);
        let encargo = Encargo {
            operacion,
            base: AtomicUsize::new(0),
            estado: AtomicU32::new(0),
        };
        // SAFETY: pide memoria nueva, sin tocar la que ya hay; se comprueba que la da.
        let todo = unsafe {
            libc::mmap(
                ptr::null_mut(),
                GUARDA + PILA,
                libc::PROT_READ | libc::PROT_WRITE,
                libc::MAP_PRIVATE | libc::MAP_ANONYMOUS,
                -1,
                0,
            )
        };
        assert!(todo != libc::MAP_FAILED, "no hay sitio para la pila");
        // SAFETY: son las primeras páginas de lo que se acaba de pedir, y nadie las usa.
        assert_eq!(unsafe { libc::mprotect(todo, GUARDA, libc::PROT_NONE) }, 0);
        // SAFETY: `GUARDA` está dentro de lo pedido.
        let pila = unsafe { todo.byte_add(GUARDA) };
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

        // SAFETY: son bytes nuestros, dentro de los `PILA`, y están escritos desde el principio. Se lee solo por debajo de la variable
        // local de `correr`; el hilo está en su bucle, que en *release* no escribe en la pila, así que nadie los cambia a la vez.
        // Volátil, para leer lo que hay y no lo que el compilador crea que hay.
        let base = encargo.base.load(Ordering::Relaxed) - pila.addr();
        let toda: Vec<u8> = (0..base)
            .map(|i| unsafe { ptr::read_volatile(pila.cast::<u8>().add(i)) })
            .collect();
        encargo.estado.store(VETE, Ordering::Release);
        // SAFETY: el hilo existe y nadie más lo espera; después ya no usa la pila, que se devuelve una vez.
        unsafe {
            assert_eq!(libc::pthread_join(hilo, ptr::null_mut()), 0);
            assert_eq!(libc::munmap(todo, GUARDA + PILA), 0);
        }

        let fondo = toda
            .iter()
            .position(|&b| b != PINTURA)
            .expect("algo escribe");
        assert!(fondo > PILA / 4 * 3, "la pila se queda corta");
        Resto {
            bytes: toda[fondo..].to_vec(),
            profundidad: base - fondo,
            // `usize::MAX` es que la operación no ha marcado: entonces todo es suyo.
            marco: base.saturating_sub(MARCO.load(Ordering::Relaxed).saturating_sub(pila.addr())),
        }
    }
}

#[cfg(not(any(target_os = "linux", target_os = "android")))]
mod hilo {
    pub(super) fn medir(_: &(dyn Fn() + Sync)) -> super::Resto {
        unreachable!("main lo mira antes")
    }
}

// Las filas de la tabla del plan general en las que quedaba algo.
const AES: &str = "AES-256-GCM";
const CHACHA: &str = "ChaCha20-Poly1305";
const SERPENT: &str = "Serpent-256-GCM";
const CAMELLIA: &str = "Camellia-256-GCM, del revés";
const CASCADA: &str = "Cascada: la clave de entrada";
const CASCADA_SERPENT: &str = "Cascada: la de la capa de Serpent";
const CASCADA_AES: &str = "Cascada: la de la capa de AES";
const HIBP: &str = "SHA-1 de HIBP: la contraseña";
const H0: &str = "Argon2id: H0";
const BOVEDA: &str = "Bóveda: la clave derivada de la maestra";
const ARCHIVO: &str = "Archivo para un contacto: su clave, al crearlo y al empezar a abrirlo";
const IDENTIDAD_ED: &str = "Abrir una identidad: la clave de Ed25519";
const IDENTIDAD_XWING: &str = "Abrir una identidad: la de X-Wing";

const ENVOLVER: &str = "bóveda, envolver su clave";

/// Todas: cada una tiene que tener algún secreto con ella.
const FILAS: [&str; 13] = [
    AES,
    CHACHA,
    SERPENT,
    CAMELLIA,
    CASCADA,
    CASCADA_SERPENT,
    CASCADA_AES,
    HIBP,
    H0,
    BOVEDA,
    ARCHIVO,
    IDENTIDAD_ED,
    IDENTIDAD_XWING,
];

/// Los trozos de 8 bytes, del derecho o del revés, que hacen señal. Uno solo ya no saldría por azar.
const SENAL: usize = 2;

/// Si la fila tiene que verse en esa operación de este binario. La regla (R77): una señal natural se exige solo donde sale con las dos
/// glibc, la 2.39 y la 2.43, y el mismo binario. Si cae por la máquina, se deja de exigir solo en esa arquitectura, con la causa
/// escrita y con su copia puesta adrede en la 3.12. Vuelve al director si cae en arm64, si ninguna de las cuatro formas la exige o si la
/// causa es otra.
fn se_exige(operacion: &str, fila: &str) -> bool {
    match fila {
        // En x86_64 depende de la glibc: el mismo binario deja 2 trozos de 5 con la 2.39 y ninguno con la 2.43 (CI #216).
        HIBP => !cfg!(target_arch = "x86_64"),
        // Por software, al envolver solo se ha visto un trozo de los cuatro: no llega a señal.
        BOVEDA if operacion == ENVOLVER => !cfg!(aes_backend = "soft"),
        // Con las instrucciones de AES del procesador, la clave pasa por la pila; por software, no.
        AES => !cfg!(target_arch = "arm") && !cfg!(aes_backend = "soft"),
        H0 => cfg!(target_arch = "x86_64"),
        _ => true,
    }
}

/// Un secreto que se busca.
struct Aguja {
    nombre: &'static str,
    bytes: Vec<u8>,
    /// La fila de [`FILAS`] de la que es señal en esa operación.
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
    /// Los que están, del derecho, en el marco de la prueba. No cuentan en lo demás.
    de_la_prueba: usize,
    /// A qué distancia de quien llama está el trozo más hondo, del derecho o del revés; 0 si no hay ninguno.
    honda: usize,
}

impl Hallazgo {
    /// Los trozos que cuentan para la señal.
    fn vistos(&self) -> usize {
        self.trozos.0.max(self.al_reves)
    }

    fn es_senal(&self) -> bool {
        self.vistos() >= SENAL
    }
}

fn buscar(resto: &Resto, secreto: &[u8]) -> Hallazgo {
    let (nucleo, prueba) = resto.bytes.split_at(resto.profundidad - resto.marco);
    let mut honda = 0;
    let mut estan = |bytes: &[u8]| {
        let (trozos, _) = bytes.as_chunks::<8>();
        trozos
            .iter()
            .filter(|t| {
                let donde = nucleo.windows(8).position(|v| v == t.as_slice());
                if let Some(i) = donde {
                    honda = honda.max(resto.profundidad - i);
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
    let (trozos, _) = secreto.as_chunks::<8>();
    Hallazgo {
        enteras: nucleo
            .windows(secreto.len())
            .filter(|v| *v == secreto)
            .count(),
        trozos: (derecho, trozos.len()),
        al_reves,
        de_la_prueba: trozos
            .iter()
            .filter(|t| prueba.windows(8).any(|v| v == t.as_slice()))
            .count(),
        honda,
    }
}

/// Una operación y los secretos que se le buscan.
struct Caso {
    nombre: String,
    agujas: Vec<Aguja>,
    /// La ejecuta una vez en su pila y da lo que queda.
    medir: Box<dyn Fn() -> Resto>,
}

fn caso(
    nombre: impl Into<String>,
    agujas: impl Into<Vec<Aguja>>,
    operacion: impl Fn() + Sync + 'static,
) -> Caso {
    Caso {
        nombre: nombre.into(),
        agujas: agujas.into(),
        medir: Box::new(move || hilo::medir(&operacion)),
    }
}

/// Un caso cuya operación gasta lo que usa: `preparar` lo hace antes de cada vez, en otra pila.
fn caso_con<E: Send>(
    nombre: impl Into<String>,
    agujas: impl Into<Vec<Aguja>>,
    preparar: impl Fn() -> E + 'static,
    operacion: impl Fn(&mut E) + Sync + 'static,
) -> Caso {
    Caso {
        nombre: nombre.into(),
        agujas: agujas.into(),
        medir: Box::new(move || {
            let estado = Mutex::new(preparar());
            hilo::medir(&|| operacion(&mut estado.lock().unwrap_or_else(PoisonError::into_inner)))
        }),
    }
}

/// Llama al núcleo en una función aparte. Sin ella, el compilador lo pone en línea en la clausura de la prueba, y lo que deja se
/// contaría como de la prueba (N-2 del repaso). Lo que devuelve por valor va directo al marco de quien llama; un `.expect` va fuera, para
/// que no deje otra copia aquí.
#[inline(never)]
fn nucleo<R>(operacion: impl FnOnce() -> R) -> R {
    operacion()
}

/// Deja `valor` sin soltar: soltarlo llama a otras funciones, que escriben encima de lo que se quiere mirar. Y apunta el marco de quien
/// llama ([`marcar`]): todas las operaciones acaban aquí.
#[inline(always)]
fn olvidar<T>(valor: T) {
    core::mem::forget(black_box(valor));
    marcar();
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
            olvidar(nucleo(|| sellar(alg, &k1, &nonce, AAD, &texto)).expect("cifra"));
        }),
        caso(al_abrir, agujas(), move || {
            olvidar(nucleo(|| abrir(alg, &k2, &nonce, AAD, &sellado)).expect("autentica"));
        }),
        caso(al_preparar, agujas(), move || {
            olvidar(nucleo(|| Preparado::nuevo(alg, &k3)).expect("cabe"));
        }),
    ]
}

/// El GCM de `C` como lo hace `gcm` de `prim/aead.rs`, sin el resto del núcleo: construir el cifrado y sellar.
fn gcm<C>(nombre: &'static str, clave: &[u8]) -> Caso
where
    C: BlockCipherEncrypt + BlockSizeUser<BlockSize = U16> + KeyInit + 'static,
{
    let aguja = Aguja::nueva("la clave", clave);
    let clave: Box<[u8; 32]> = caja(clave);
    caso(nombre, [aguja], move || {
        olvidar(nucleo(|| {
            let cifrado = C::new_from_slice(&clave[..])
                .map(AesGcm::<C, U12>::from)
                .unwrap_or_else(|_| unreachable!("32 bytes"));
            let mut buf = vec![7; 200];
            let etiqueta =
                cifrado.encrypt_inout_detached(&NONCE.into(), AAD, (&mut buf[..]).into());
            (buf, etiqueta.expect("cabe"))
        }));
    })
}

/// Lo mismo con ChaCha20-Poly1305.
fn chacha(nombre: &'static str, clave: &[u8]) -> Caso {
    let aguja = Aguja::nueva("la clave", clave);
    let clave: Box<[u8; 32]> = caja(clave);
    caso(nombre, [aguja], move || {
        olvidar(nucleo(|| {
            let cifrado = ChaCha20Poly1305::new_from_slice(&clave[..]).expect("32 bytes");
            let mut buf = vec![7; 200];
            let etiqueta =
                cifrado.encrypt_inout_detached(&NONCE.into(), AAD, (&mut buf[..]).into());
            (buf, etiqueta.expect("cabe"))
        }));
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
                Aguja::nueva("la de un solo uso de Poly1305", &de_poly).de(CHACHA),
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
        sola(Some(CAMELLIA)),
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
        gcm::<Aes256>("aes-gcm, el crate", &clave),
        chacha("chacha20poly1305, el crate", &clave),
        gcm::<Twofish>("twofish en GCM, el crate", &clave),
        gcm::<Serpent>("serpent en GCM, el crate", &clave),
        gcm::<Camellia256>("camellia en GCM, el crate", &clave),
    ]);
    casos
}

/// RFC 9106, §3.2: H0, con un carril, 32 bytes de salida, y sin clave ni datos asociados.
fn h0(contrasena: &[u8], sal: &[u8], (memoria_kib, pasadas): (u32, u32)) -> Vec<u8> {
    let numeros = |n: &[u32]| n.iter().flat_map(|v| v.to_le_bytes()).collect::<Vec<u8>>();
    let largo = |b: &[u8]| u32::try_from(b.len()).expect("cabe");
    let todo = [
        &numeros(&[1, 32, memoria_kib, pasadas, 0x13, 2, largo(contrasena)])[..],
        contrasena,
        &numeros(&[largo(sal)]),
        sal,
        &numeros(&[0, 0]),
    ];
    resumir(Resumen::Blake2b512, &todo.concat())
        .expect("cabe")
        .to_vec()
}

fn contrasenas() -> Vec<Caso> {
    // 40 letras: 40 bytes en UTF-8.
    let texto = "una-frase-inventada-para-medir-la-pila-1";
    let (utf8, utf16) = (texto.as_bytes(), unidades(texto));
    let en_utf16: Vec<u8> = utf16.iter().flat_map(|u| u.to_le_bytes()).collect();
    let sal: Box<[u8; 16]> = caja(&inventado("sal", 16));
    let derivar = move |u: &[u16], sal: &[u8; 16]| {
        argon2id_del_puente(u, Uso::Existente, sal, (1024, 2, 1), 1 << 20, 32).expect("deriva")
    };
    let derivada = derivar(&utf16, &sal).to_vec();
    let h0 = h0(utf8, &sal[..], (1024, 2));
    let (otras, sal_2) = (utf16.clone(), sal.clone());
    vec![
        caso(
            "SHA-1 de HIBP",
            [
                Aguja::nueva("la contraseña en UTF-8", utf8).de(HIBP),
                Aguja::nueva("la contraseña en UTF-16", &en_utf16),
            ],
            move || olvidar(nucleo(|| sha1_hex_contrasena(&otras)).expect("cabe")),
        ),
        caso(
            "Argon2id",
            [
                Aguja::nueva("H0", &h0).de(H0),
                Aguja::nueva("la contraseña en UTF-8", utf8),
                Aguja::nueva("la contraseña en UTF-16", &en_utf16),
                Aguja::nueva("la clave derivada", &derivada),
            ],
            move || olvidar(nucleo(|| derivar(&utf16, &sal))),
        ),
        caso("argon2, el crate", [Aguja::nueva("H0", &h0)], move || {
            use argon2::{Algorithm, Argon2, Params, Version};
            olvidar(nucleo(|| {
                let costes = Params::new(1024, 2, 1, Some(32)).expect("vale");
                let mut clave = vec![0; 32];
                Argon2::new(Algorithm::Argon2id, Version::V0x13, costes)
                    .hash_password_into(texto.as_bytes(), &sal_2[..], &mut clave)
                    .expect("deriva");
                clave
            }));
        }),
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
            move || olvidar(nucleo(|| resumir(alg, &datos)).expect("cabe")),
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
        olvidar(nucleo(|| hmac_sha256(&k1, AAD)).expect("cabe"));
    }));
    casos.push(caso("HMAC-SHA512", agujas(), move || {
        olvidar(nucleo(|| hmac_sha512(&k2, AAD)).expect("cabe"));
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
            olvidar(nucleo(|| {
                let mut clave = vec![0; 32];
                hkdf_sha256(&ikm, None, b"info", &mut clave).expect("cabe");
                clave
            }));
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
            olvidar(Box::new(nucleo(|| privada(&semilla))));
        }),
        caso("ml-kem, encapsular", sellar, move || {
            olvidar(nucleo(|| {
                publica.encapsulate_with_rng(&mut Dado(azar.clone()))
            }));
        }),
        caso("ml-kem, desencapsular", abrir, move || {
            olvidar(nucleo(|| yo.decapsulate(&cifrado)));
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
    assert!(XWing::decap(&yo, None, &enc).expect("abre").0 == acordado.0);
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
                nucleo(|| <XWing as Kem>::PrivateKey::from_bytes(&clave)).expect("32 bytes"),
            ));
        }),
        caso("x-wing, encapsular", sellar, move || {
            olvidar(
                nucleo(|| XWing::encap_with_rng(&publica, None, &mut Dado(azar.clone())))
                    .expect("cifra"),
            );
        }),
        caso("x-wing, desencapsular", abrir, move || {
            olvidar(nucleo(|| XWing::decap(&yo, None, &enc)).expect("abre"));
        }),
    ]
}

/// «HPKE», X-Wing, HKDF-SHA256 y ChaCha20-Poly1305 (RFC 9180, §5.1).
const SUITE: &[u8] = b"HPKE\x64\x7a\x00\x01\x00\x03";

/// Lo que HPKE en modo base sin PSK saca del secreto acordado con la etiqueta `que` (RFC 9180, §4 y §5.1): la clave con la que sella
/// («key», 32 bytes), para poder buscarla, o su primer *nonce* («base_nonce», 12).
fn de_hpke(acordado: &[u8], info: &[u8], que: &[u8], largo: u8) -> Vec<u8> {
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
            olvidar(nucleo(|| enviar(&publica, &azar, &texto_claro)));
        }),
        caso("hpke, recibir, abrir y exportar", abrir, move || {
            olvidar(nucleo(|| {
                let mut receptor: Receptor =
                    hpke::setup_receiver(&OpModeR::Base, &*yo, &*enc, INFO).expect("es para mí");
                let mut buf = sellado.clone();
                let etiqueta = AeadTag::from_bytes(&etiqueta).expect("16 bytes");
                receptor
                    .open_inout_detached((&mut buf[..]).into(), AAD, &etiqueta)
                    .expect("autentica");
                let mut exportada = vec![0; 32];
                receptor.export(b"otra", &mut exportada).expect("cabe");
                (buf, exportada)
            }));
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
                olvidar(Box::new(nucleo(|| SigningKey::from_bytes(&s1))));
            },
        ),
        caso("ed25519-dalek, firmar", agujas(), move || {
            olvidar(nucleo(|| clave.sign(AAD)));
        }),
        caso(
            "x25519-dalek, acordar",
            [
                Aguja::nueva("la privada", &mia),
                Aguja::nueva("la privada ajustada", &ajustada),
                Aguja::nueva("el secreto acordado", &acordado),
            ],
            move || {
                let secreta = StaticSecret::from(*m1);
                olvidar(nucleo(|| secreta.diffie_hellman(&suya)));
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
                let escalar = *m2;
                olvidar(nucleo(|| punto.mul_clamped(escalar)));
            },
        ),
        caso(
            "curve25519-dalek, Edwards por la base",
            [Aguja::nueva(
                "el escalar",
                &Scalar::from_bytes_mod_order(*s2).to_bytes(),
            )],
            move || {
                let escalar = Scalar::from_bytes_mod_order(*s2);
                olvidar(nucleo(|| EdwardsPoint::mul_base(&escalar)));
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
    let de_identidad = vec![
        Aguja::nueva("la semilla", &semilla),
        Aguja::nueva("la privada de Ed25519", &ed).de(IDENTIDAD_ED),
        Aguja::nueva("la privada de X-Wing", &xwing).de(IDENTIDAD_XWING),
    ];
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
    let s: Box<[u8; 32]> = caja(&semilla);
    vec![
        caso("identidad, de su semilla", de_identidad, move || {
            olvidar(Box::new(
                nucleo(|| Identidad::desde_semilla(&s)).expect("vale"),
            ));
        }),
        caso("mensaje firmado, cifrar", al_cifrar, move || {
            olvidar(nucleo(|| {
                cifrar(&texto, &ed_publica, &kem_publica, &quien, &ikm_e)
            }));
        }),
        caso("mensaje firmado, abrir", al_abrir, move || {
            let mut datos = datos.clone();
            olvidar(nucleo(|| mensaje::abrir(&para, &mut datos)).expect("autentica"));
            olvidar(datos);
        }),
    ]
}

// ---- La bóveda, las otras derivaciones y los archivos (R69-1) ----

/// La clave de la bóveda: abrirla, abrirla con una maestra que no es, y envolverla.
fn boveda() -> Vec<Caso> {
    const COSTE: (i32, i32, i32) = (1024, 2, 1);
    const MONTON: u64 = 1 << 20;
    const MIA: &str = "una-maestra-inventada-para-medir";
    const OTRA: &str = "otra-maestra-inventada-para-medir";
    /// El texto Base64 de la sal solo va en los datos asociados.
    fn campos() -> Campos<'static> {
        Campos {
            formato: b"seguridad-vault",
            version: 4,
            kdf: COSTE,
            sal: b"c2FsIGludmVudGFkYSAxNg==",
            revision: 3,
            revisada: 0,
        }
    }
    let maestra = unidades(MIA);
    let otra = unidades(OTRA);
    let sal: Box<[u8; 16]> = caja(&inventado("sal de la bóveda", 16));
    let dek: Box<[u8; 32]> = caja(&inventado("clave de los datos", 32));
    let kek = |maestra: &[u16]| {
        argon2id_del_puente(maestra, Uso::Existente, &sal, COSTE, 1 << 20, 32)
            .expect("deriva")
            .to_vec()
    };
    let (buena, mala) = (kek(&maestra), kek(&otra));
    let envolver = |sal: &[u8; 16], maestra: &[u16], dek: &[u8; 32]| {
        envolver_clave(maestra, Uso::Nueva, sal, MONTON, &campos(), dek, &NONCE).expect("envuelve")
    };
    let envuelta = envolver(&sal, &maestra, &dek);
    // El control de las agujas: esa es la clave con la que se envuelve, y lo de dentro, la de los datos.
    let aad = formato::sobre::aad_clave(&campos(), 4).expect("cabe");
    assert_eq!(
        sellar(Alg::Aes256Gcm, &caja(&buena), &NONCE, &aad, &dek[..]).expect("cifra"),
        envuelta[12..]
    );
    let agujas = |maestra: &str, kek: &[u8]| {
        [
            Aguja::nueva("H0", &h0(maestra.as_bytes(), &sal[..], (1024, 2))),
            Aguja::nueva("la clave derivada de la maestra", kek).de(BOVEDA),
            Aguja::nueva("la clave de los datos", &dek[..]),
        ]
    };
    let (al_abrir, al_fallar, al_envolver) = (
        agujas(MIA, &buena),
        agujas(OTRA, &mala),
        agujas(MIA, &buena),
    );
    let abrir = |sal: &[u8; 16], maestra: &[u16], envuelta: &[u8]| {
        let envuelta = Zeroizing::new(envuelta.to_vec());
        abrir_clave(maestra, sal, MONTON, &campos(), envuelta)
    };
    assert!(abrir(&sal, &maestra, &envuelta).expect("abre")[..] == dek[..]);
    let (s1, s2, m2, e2) = (sal.clone(), sal.clone(), maestra.clone(), envuelta.clone());
    vec![
        caso("bóveda, abrir su clave", al_abrir, move || {
            olvidar(nucleo(|| abrir(&s1, &m2, &e2)).expect("abre"));
        }),
        caso(
            "bóveda, abrir su clave con otra maestra",
            al_fallar,
            move || {
                let falla = nucleo(|| abrir(&s2, &otra, &envuelta)).err();
                assert_eq!(falla, Some(error::Codigo::Autenticacion));
                olvidar(falla);
            },
        ),
        caso(ENVOLVER, al_envolver, move || {
            olvidar(nucleo(|| envolver(&sal, &maestra, &dek)));
        }),
    ]
}

/// Las derivaciones que no son Argon2id, con el coste más bajo: el coste cambia las vueltas y no la pila.
fn otras_derivaciones() -> Vec<Caso> {
    let contrasena = inventado("contraseña de una importación", 40);
    let sal = inventado("sal", 16);
    type Deriva = fn(&[u8], &[u8], &mut [u8]) -> Result<(), error::Codigo>;
    let todas: [(&str, Deriva); 3] = [
        ("scrypt", |c, s, da| scrypt(c, s, 1024, 8, 1, da)),
        ("PBKDF2-SHA256", |c, s, da| {
            pbkdf2(Resumen::Sha256, c, s, 10, da)
        }),
        ("PBKDF2-SHA512", |c, s, da| {
            pbkdf2(Resumen::Sha512, c, s, 10, da)
        }),
    ];
    todas
        .into_iter()
        .map(|(nombre, deriva)| {
            let (contrasena, sal) = (contrasena.clone(), sal.clone());
            let mut derivada = vec![0; 32];
            deriva(&contrasena, &sal, &mut derivada).expect("deriva");
            let agujas = [
                Aguja::nueva("la contraseña", &contrasena),
                Aguja::nueva("la contraseña ⊕ ipad", &con_pad(&contrasena, 0x36)),
                Aguja::nueva("la contraseña ⊕ opad", &con_pad(&contrasena, 0x5c)),
                Aguja::nueva("la clave derivada", &derivada),
            ];
            caso(nombre, agujas, move || {
                let mut da = vec![0; 32];
                nucleo(|| deriva(&contrasena, &sal, &mut da)).expect("deriva");
                olvidar(da);
            })
        })
        .collect()
}

/// Un lote sobre `Vec`, sin los búferes de `jni/mod.rs`: esos solo están en la `.so`.
fn lote(f: &mut Flujo, entra: &[u8], sale: &mut Vec<u8>) {
    f.lote(
        entra.len(),
        true,
        usize::MAX,
        |en, n, buf| {
            buf.extend_from_slice(&entra[en..en + n]);
            Ok(())
        },
        |_, datos| {
            sale.extend_from_slice(datos);
            Ok(())
        },
    )
    .expect("pasa");
}

/// Los archivos cifrados con una contraseña, por piezas, como los pide el puente: el nombre y un lote de dos registros. La clave ya
/// está preparada (`Flujo::nuevo` es la fila «preparar» de cada cifrado).
fn archivos() -> Vec<Caso> {
    let clave: Box<[u8; 32]> = caja(&inventado("clave de un archivo", 32));
    let datos = inventado("datos", 32).repeat(REGISTRO / 32 + 10);
    let mut casos = Vec::new();
    for (nombre, alg) in [
        ("AES-256-GCM", Alg::Aes256Gcm),
        ("ChaCha20-Poly1305", Alg::ChaCha20Poly1305),
        ("Twofish-256-GCM", Alg::Twofish256Gcm),
        ("Serpent-256-GCM", Alg::Serpent256Gcm),
        ("Camellia-256-GCM", Alg::Camellia256Gcm),
        ("Cascada", Alg::Cascada),
    ] {
        let nuevo = {
            let clave = clave.clone();
            move |sentido| Flujo::nuevo(De::Sgenc, sentido, alg, &clave, [1; 7], AAD).expect("cabe")
        };
        let mut cifra = nuevo(Sentido::Cifrar);
        let sellado = cifra.nombre(De::Sgenc, b"doc.pdf").expect("cabe").to_vec();
        let mut registros = Vec::new();
        lote(&mut cifra, &datos, &mut registros);
        let agujas = || {
            let mut agujas = vec![Aguja::nueva("la clave", &clave[..])];
            if alg == Alg::Cascada {
                for (que, info) in [
                    ("la de la capa de AES", "AES_256_GCM"),
                    ("la de la capa de Twofish", "TWOFISH_256_GCM"),
                    ("la de la capa de Serpent", "SERPENT_256_GCM"),
                ] {
                    let info = format!("seguridad-cascade-{info}");
                    agujas.push(Aguja::nueva(que, &hkdf(&clave[..], None, info.as_bytes())));
                }
            }
            agujas
        };
        for (que, sentido, el_nombre, entra) in [
            (
                "cifrar",
                Sentido::Cifrar,
                b"doc.pdf".to_vec(),
                datos.clone(),
            ),
            ("abrir", Sentido::Abrir, sellado, registros),
        ] {
            let (nuevo, sitio) = (nuevo.clone(), entra.len() + 200);
            casos.push(caso_con(
                format!("archivo con {nombre}, {que} el nombre y un lote"),
                agujas(),
                move || (nuevo(sentido), Vec::with_capacity(sitio)),
                move |(f, sale): &mut (Flujo, Vec<u8>)| {
                    olvidar(nucleo(|| f.nombre(De::Sgenc, &el_nombre)).expect("pasa"));
                    nucleo(|| lote(f, &entra, sale));
                    olvidar(());
                },
            ));
        }
    }
    casos
}

/// Los archivos para un contacto, firmados, y las firmas de archivo.
fn archivos_de_clave_publica() -> Vec<Caso> {
    const PREFIJO: [u8; 7] = [2; 7];
    let semilla = inventado("semilla de una identidad", 32);
    let suyas = || {
        vec![
            Aguja::nueva("la semilla", &semilla),
            Aguja::nueva(
                "la privada de Ed25519",
                &hkdf(&semilla, None, b"seguridad-identity-ed25519-v1"),
            ),
            Aguja::nueva(
                "la privada de X-Wing",
                &hkdf(&semilla, None, b"seguridad-identity-xwing-v1"),
            ),
        ]
    };
    // La misma identidad envía y recibe. `Identidad` no se copia: cada caso tiene la suya.
    let yo = || Box::new(Identidad::desde_semilla(&caja(&semilla)).expect("vale"));
    let quien = yo();
    let (ed, kem): (Box<[u8; 32]>, Box<[u8; 1216]>) = (Box::new(quien.ed()), Box::new(quien.kem()));
    let ikm_e: Box<[u8; 64]> = caja(&inventado("ikmE de un archivo", 64));
    let datos = inventado("datos", 32).repeat(REGISTRO / 32 + 10);

    let nuevo = {
        let (ed, kem, ikm_e) = (ed.clone(), kem.clone(), ikm_e.clone());
        move || {
            let para = Destinatario::leer(&ed[..], &kem[..]).expect("vale");
            archivo::nuevo_cifrar(&para, Some(*ed), &ikm_e, PREFIJO).expect("se crea")
        }
    };
    let (cabeza, mut f) = nuevo();
    let cabeza = Box::new(cabeza);
    let nombre = archivo::nombre(&mut f, b"doc.pdf").expect("cabe").to_vec();
    let mut registros = Vec::new();
    lote(&mut f, &datos, &mut registros);
    let firma = archivo::por_firmar(&mut f)
        .expect("toca")
        .expect("va firmado");
    let firma = firma.firmar(&quien).expect("es suya");
    let fin = archivo::cerrar(&mut f, Some(firma), b"")
        .expect("cierra")
        .to_vec();

    // La clave del archivo: lo que HPKE exporta (RFC 9180, §5.3), del secreto acordado.
    let publica = <XWing as Kem>::PublicKey::from_bytes(&kem[..]).expect("vale");
    let (acordado, _) =
        XWing::encap_with_rng(&publica, None, &mut Dado(ikm_e.to_vec())).expect("cifra");
    let exportador = de_hpke(&acordado.0, b"seguridad-file-v1", b"exp", 32);
    let info = [
        &[0, 32][..],
        b"HPKE-v1",
        SUITE,
        b"sec",
        b"seguridad-file-key-v1",
    ]
    .concat();
    let mut clave = vec![0; 32];
    prim::resumen::hkdf_expand_sha256(&exportador, &info, &mut clave).expect("cabe");
    let mut nonce = [0; 12];
    nonce[..7].copy_from_slice(&PREFIJO);
    abrir(
        Alg::ChaCha20Poly1305,
        &caja(&clave),
        &nonce,
        &cabeza[..],
        &nombre,
    )
    .expect("esa es la clave del archivo");
    let con_la_clave = || {
        let mut agujas = suyas();
        agujas.push(Aguja::nueva("el secreto acordado", &acordado.0));
        agujas.push(Aguja::nueva("la clave del archivo", &clave));
        agujas
    };
    // Donde nace la clave: ahí se exige. En los demás pasos solo queda la que ya está preparada.
    let al_nacer = || {
        let mut agujas = con_la_clave();
        let ultima = agujas.pop().expect("la clave del archivo").de(ARCHIVO);
        agujas.push(ultima);
        agujas
    };

    // Ya con el nombre y los datos: falta el final.
    let (al_firmar, al_cerrar) = (yo(), yo());
    let (nuevo_2, datos_2) = (nuevo.clone(), datos.clone());
    let por_cerrar = move || {
        let (_, mut f) = nuevo_2();
        archivo::nombre(&mut f, b"doc.pdf").expect("cabe");
        lote(&mut f, &datos_2, &mut Vec::new());
        f
    };
    let (cabeza_2, nombre_2, registros_2) = (cabeza.clone(), nombre.clone(), registros.clone());
    let abierto = move || {
        let mut f = archivo::nuevo_abrir(&al_cerrar, &cabeza_2).expect("es para mí");
        archivo::nombre(&mut f, &nombre_2).expect("autentica");
        lote(&mut f, &registros_2, &mut Vec::new());
        f
    };
    let (cabeza_3, al_abrir, al_pasar) = (cabeza.clone(), yo(), yo());
    let (al_firmar_archivo, datos_3, datos_4) = (yo(), datos.clone(), datos.clone());
    let suelta = {
        let mut a = ArchivoFirmado::para_firmar();
        a.datos(&datos).expect("cabe");
        archivo_firmado::firmar(&quien, a.terminar().expect("toca")).expect("firma")
    };
    vec![
        caso("archivo para un contacto, crearlo", al_nacer(), {
            let nuevo = nuevo.clone();
            move || olvidar(nucleo(&nuevo))
        }),
        caso_con(
            "archivo para un contacto, cifrar el nombre y un lote",
            con_la_clave(),
            move || (nuevo().1, Vec::with_capacity(2 * REGISTRO)),
            move |(f, sale)| {
                olvidar(nucleo(|| archivo::nombre(f, b"doc.pdf")).expect("cabe"));
                nucleo(|| lote(f, &datos, sale));
                olvidar(());
            },
        ),
        caso_con(
            "archivo para un contacto, firmar y cerrar",
            con_la_clave(),
            por_cerrar,
            move |f| {
                olvidar(nucleo(|| {
                    let falta = archivo::por_firmar(f).expect("toca").expect("va firmado");
                    let firma = falta.firmar(&al_firmar).expect("es suya");
                    archivo::cerrar(f, Some(firma), b"").expect("cierra")
                }));
            },
        ),
        caso(
            "archivo para un contacto, empezar a abrirlo",
            al_nacer(),
            move || {
                olvidar(nucleo(|| archivo::nuevo_abrir(&al_abrir, &cabeza)).expect("es para mí"));
            },
        ),
        caso_con(
            "archivo para un contacto, abrir el nombre y un lote",
            con_la_clave(),
            move || {
                let f = archivo::nuevo_abrir(&al_pasar, &cabeza_3).expect("es para mí");
                (f, Vec::with_capacity(2 * REGISTRO))
            },
            move |(f, sale)| {
                olvidar(nucleo(|| archivo::nombre(f, &nombre)).expect("autentica"));
                nucleo(|| lote(f, &registros, sale));
                olvidar(());
            },
        ),
        caso_con(
            "archivo para un contacto, comprobar su firma",
            con_la_clave(),
            abierto,
            move |f| olvidar(nucleo(|| archivo::cerrar(f, None, &fin)).expect("vale")),
        ),
        caso("archivo firmado, firmar", suyas(), move || {
            olvidar(nucleo(|| {
                let mut a = ArchivoFirmado::para_firmar();
                a.datos(&datos_3).expect("cabe");
                let resumen = a.terminar().expect("toca");
                archivo_firmado::firmar(&al_firmar_archivo, resumen).expect("firma")
            }));
        }),
        caso("archivo firmado, comprobar", [], move || {
            olvidar(nucleo(|| {
                let mut a = ArchivoFirmado::para_verificar(&suelta).expect("vale");
                a.datos(&datos_4).expect("cabe");
                a.verificar().expect("vale")
            }));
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
    let de = |operacion: &(dyn Fn() + Sync)| {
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
    // Lo que deja quien llama se cuenta aparte, y lo que deja la función a la que llama, no.
    let (suya, _) = de(&|| {
        let copia: [u8; 32] = black_box(secreto[..].try_into().expect("32"));
        olvidar(copia);
    });
    assert!(suya.de_la_prueba == 4 && suya.enteras == 0);
    // Lo que se pone en línea al llamar con `nucleo` es del núcleo, no de quien llama.
    let (en_linea, _) = de(&|| {
        olvidar(nucleo(|| {
            let mut marco = [0x11_u8; 4096];
            marco[..32].copy_from_slice(&secreto);
            black_box(&marco)[40]
        }));
    });
    assert!(en_linea.de_la_prueba == 0 && en_linea.enteras >= 1);
    let (de_otra, _) = de(&|| {
        dejar::<4096>(&secreto);
        olvidar(());
    });
    assert!(de_otra.de_la_prueba == 0 && de_otra.enteras >= 1);
}

/// Las veces que se mide cada caso.
const VECES: usize = 5;

/// La glibc con la que corre, que cambia lo que queda en la pila (R77). Con `qemu`, la de su raíz.
fn glibc() -> String {
    #[cfg(all(target_os = "linux", target_env = "gnu"))]
    {
        // SAFETY: no pide nada, y da un texto fijo de la glibc acabado en cero.
        let version = unsafe { std::ffi::CStr::from_ptr(libc::gnu_get_libc_version()) };
        format!("glibc {}", version.to_string_lossy())
    }
    #[cfg(not(all(target_os = "linux", target_env = "gnu")))]
    "sin glibc".to_owned()
}

fn main() {
    if !SE_PUEDE {
        println!("pila: aquí no se mide, solo en Linux");
        return;
    }
    control();
    // Lo que ya escribe el hilo antes de empezar: por debajo de esa cifra la profundidad no es de la operación.
    let suelo = hilo::medir(&|| olvidar(())).profundidad;
    let casos: Vec<Caso> = [
        cifrados(),
        contrasenas(),
        resumenes(),
        ml_kem(),
        x_wing(),
        hpke_entero(),
        curvas(),
        identidades(),
        boveda(),
        otras_derivaciones(),
        archivos(),
        archivos_de_clave_publica(),
    ]
    .into_iter()
    .flatten()
    .collect();
    println!("pila: {}, {}", std::env::consts::ARCH, glibc());
    println!(
        "| Operación | Profundidad (bytes) | Secreto | Enteras | A trozos | Al revés | En el marco de la prueba | La copia más honda (bytes) |"
    );
    println!("|---|---|---|---|---|---|---|---|");
    let (mut vistas, mut sin_senal, mut justas) = (Vec::new(), Vec::new(), Vec::new());
    let (mut sin_control, mut sin_ninguna) = (Vec::new(), Vec::new());
    let mut mas_honda = (0, "");
    for caso in &casos {
        let restos: Vec<Resto> = (0..VECES).map(|_| (caso.medir)()).collect();
        let entre = |v: &[usize]| {
            let (a, b) = (v.iter().min().expect("hay"), v.iter().max().expect("hay"));
            if a == b {
                a.to_string()
            } else {
                format!("{a} a {b}")
            }
        };
        let hondas: Vec<usize> = restos.iter().map(|r| r.profundidad).collect();
        let profundidad = entre(&hondas);
        mas_honda = mas_honda.max((*hondas.iter().max().expect("hay"), caso.nombre.as_str()));
        if caso.agujas.is_empty() {
            println!(
                "| {} | {profundidad} | — | — | — | — | — | — |",
                caso.nombre
            );
        }
        // Lo que esta operación tiene que dejar ver, con lo que se ha visto la vez que menos: basta con que una cosa sea señal.
        let mut exigidas = Vec::new();
        let antes = sin_control.len();
        for aguja in &caso.agujas {
            let h: Vec<Hallazgo> = restos.iter().map(|r| buscar(r, &aguja.bytes)).collect();
            let de = |f: fn(&Hallazgo) -> usize| entre(&h.iter().map(f).collect::<Vec<_>>());
            let hay = h[0].trozos.1;
            let vistos = h.iter().map(Hallazgo::vistos).min().expect("hay");
            if aguja.fila.is_some_and(|f| se_exige(&caso.nombre, f)) {
                let honda = h.iter().map(|h| h.honda).max().expect("hay");
                exigidas.push((
                    vistos,
                    format!("{}: {vistos} de {hay} a {honda} bytes", aguja.nombre),
                ));
            }
            println!(
                "| {} | {profundidad} | {} | {} | {} de {hay} | {} de {hay} | {} de {hay} | {} |",
                caso.nombre,
                aguja.nombre,
                de(|h| h.enteras),
                de(|h| h.trozos.0),
                de(|h| h.al_reves),
                de(|h| h.de_la_prueba),
                de(|h| h.honda),
            );
            if h.iter().all(Hallazgo::es_senal) {
                vistas.extend(aguja.fila);
            } else {
                sin_control.push(format!("{}: {}", caso.nombre, aguja.nombre));
            }
        }
        // La de HIBP cuenta donde no se exige, aunque esta glibc la deje ver.
        let segun_la_glibc = |a: &Aguja| a.fila == Some(HIBP) && !se_exige(&caso.nombre, HIBP);
        if !caso.agujas.is_empty() && sin_control.len() - antes == caso.agujas.len()
            || caso.agujas.iter().any(segun_la_glibc)
        {
            sin_ninguna.push(caso.nombre.as_str());
        }
        if let Some(mejor) = exigidas.iter().map(|(vistos, _)| *vistos).max() {
            let vistas: Vec<String> = exigidas.into_iter().map(|(_, texto)| texto).collect();
            let linea = format!("«{}» ({})", caso.nombre, vistas.join("; "));
            match mejor {
                ..SENAL => sin_senal.push(linea),
                SENAL => justas.push(linea),
                _ => {}
            }
        }
    }
    println!("pila: {} casos, {VECES} veces cada uno", casos.len());
    println!(
        "pila: una operación vacía baja {suelo} bytes; por debajo de eso no se distingue nada"
    );
    let (bytes, operacion) = mas_honda;
    println!(
        "pila: la más honda baja {bytes} bytes («{operacion}»); por 1,5, a 4 KiB: {} KiB",
        (bytes * 3).div_ceil(2 * 4096) * 4
    );
    println!(
        "pila: {} pares sin control en este binario:",
        sin_control.len()
    );
    for par in &sin_control {
        println!("pila: sin control: {par}");
    }
    println!(
        "pila: {} operaciones sin ninguna señal, o solo con alguna glibc: en la 3.12 necesitan una copia puesta adrede: {sin_ninguna:?}",
        sin_ninguna.len()
    );
    // Solo en *release*: es como se compila la `.so`, y otro perfil deja otras copias.
    let faltan: Vec<&str> = FILAS.into_iter().filter(|f| !vistas.contains(f)).collect();
    println!(
        "pila: {} operaciones exigidas que se ven con lo justo, {SENAL} trozos:",
        justas.len()
    );
    for linea in &justas {
        println!("pila: con lo justo: {linea}");
    }
    let mal: Vec<&str> = faltan.iter().copied().filter(|f| se_exige("", f)).collect();
    println!("pila: filas que no se ven aquí: {faltan:?}");
    println!("pila: operaciones a las que les falta su señal: {sin_senal:?}");
    assert!(
        cfg!(debug_assertions) || (mal.is_empty() && sin_senal.is_empty()),
        "el control de la 3.12 ya no vale, se piden {SENAL} trozos: operaciones {sin_senal:?}, filas que no se ven en ninguna {mal:?}"
    );
    assert!(
        cfg!(debug_assertions) || bytes * 3 <= ZONA * 2,
        "«{operacion}» baja {bytes} bytes: por 1,5 no cabe en la ZONA de {ZONA}"
    );
}
