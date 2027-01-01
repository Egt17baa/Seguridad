// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Las medidas de la 3.0 (tarea 1.9 de la parte 1 y 2.5 de la parte 2), sin `criterion`:
//!
//! ```text
//! cargo bench --locked --bench medidas                    todo
//! cargo bench --locked --bench medidas -- argon2 cascada  solo esas secciones
//! ```
//!
//! Secciones: `autoprueba` (R8-4), `argon2` (con AD-17), `cifrados` (los seis), `cascada` (por capas, R-14) y `memoria`
//! (el pico de memoria nativa, AD-15 y R-11), `flujo` (V3 de la parte 2: un `.sgenc` por lotes) y `bloqueo` (tareas 3.11, 3.11 bis y 3.11 ter: de
//! bloquear a la clave borrada y al fin de soltar, con una bóveda de 24 MiB; `bloqueo` de `Medidas.kt` es lo mismo en la 2.1.2)
//! y `pila` (tarea 3.12: lo que cuesta borrarla al salir de cada entrada).
//!
//! - Compila los mismos archivos de `src/` dentro de este binario (`#[path]`), con el perfil de *release* del APK: así
//!   llega a lo que es `pub(crate)` sin abrir nada en el núcleo ni añadirle una *feature*.
//! - El asignador global es el del núcleo ([`AsignadorQueBorra`]), con un contador y un interruptor para medir cuánto
//!   cuesta (AD-17).
//! - **El ruido:** de cada muestra se mira cuánto estuvo el hilo listo y sin procesador (`/proc/thread-self/schedstat`).
//!   Si es más de un 2 % de su duración, se descarta y se repite; si no se consiguen bastantes limpias, la línea dice
//!   «CON RUIDO». Fuera de Linux no se puede saber, y no se descarta ninguna.
//! - Los datos y las claves son inventados. No mide un móvil: mide el procesador donde corre.
#![allow(
    dead_code,
    missing_docs,
    clippy::print_stdout,
    clippy::cast_precision_loss
)]
// `clippy --all-targets` mira este banco también con `cfg(test)`: entran los módulos de tests de `src/`, sin sus tests.
#![cfg_attr(test, allow(unused))]

#[path = "../src/asignador.rs"]
mod asignador;
#[path = "../src/azar.rs"]
mod azar;
#[path = "../src/boveda/mod.rs"]
mod boveda;
/// Los ganchos de `formato/sobre.rs` y `pila.rs` con la *feature* `canario` (R66): aquí no apuntan nada.
#[cfg(feature = "canario")]
mod canario {
    pub(crate) fn apuntar_claves(_: &[u8; 32], _: &[u8]) {}
    pub(crate) fn antes_de_borrar() {}
}
#[path = "../src/error.rs"]
mod error;
#[path = "../src/formato/mod.rs"]
mod formato;
#[path = "../src/manejador.rs"]
mod manejador;
#[path = "../src/pila.rs"]
mod pila;
#[path = "../src/pk/mod.rs"]
mod pk;
#[path = "../src/prim/mod.rs"]
mod prim;
#[path = "../src/secreto.rs"]
mod secreto;

use std::alloc::{GlobalAlloc, Layout, System};
use std::cell::Cell;
use std::hint::black_box;
use std::sync::atomic::{AtomicBool, AtomicUsize, Ordering};
use std::time::Instant;

use asignador::AsignadorQueBorra;
use boveda::cambios::{Cambio, Maestra};
use boveda::json_escribir::escribir_archivo;
use boveda::json_leer::leer_datos;
use boveda::modelo::{Entrada, FORMATO};
use boveda::sesion::{Sesiones, abrir_con_clave_si, abrir_con_maestra_si, crear};
use boveda::texto::Texto;
use error::Codigo;
use formato::flujo::{De, Flujo, Sentido};
use formato::sobre::{self, Campos};
use prim::aead::{Alg, abrir, sellar};
use prim::autoprueba::autoprueba;
use prim::contrasena::Uso;
use prim::kdf::{Coste, argon2id_del_puente};
use prim::resumen::hkdf_sha256;
use zeroize::Zeroizing;

/// Si el asignador pone a cero lo que suelta (como en el APK).
static BORRA: AtomicBool = AtomicBool::new(true);
static VIVOS: AtomicUsize = AtomicUsize::new(0);
static PICO: AtomicUsize = AtomicUsize::new(0);

/// El asignador del núcleo, que además cuenta los bytes vivos y puede dejar de borrar.
struct Contador;

static QUE_BORRA: AsignadorQueBorra<System> = AsignadorQueBorra::sobre(System);

// SAFETY: delega en `System`, directamente o por `AsignadorQueBorra`, que también reserva y libera en `System` con el
// mismo `Layout`; los contadores no tocan los bloques. `realloc` es el de por defecto: reserva, copia y suelta.
unsafe impl GlobalAlloc for Contador {
    unsafe fn alloc(&self, l: Layout) -> *mut u8 {
        // SAFETY: el contrato de `alloc` lo cumple quien llama.
        let p = unsafe { System.alloc(l) };
        if !p.is_null() {
            let vivos = VIVOS.fetch_add(l.size(), Ordering::Relaxed) + l.size();
            PICO.fetch_max(vivos, Ordering::Relaxed);
        }
        p
    }

    unsafe fn dealloc(&self, p: *mut u8, l: Layout) {
        VIVOS.fetch_sub(l.size(), Ordering::Relaxed);
        if BORRA.load(Ordering::Relaxed) {
            // SAFETY: `p` lo dio `System.alloc` con `l`, y se suelta una vez.
            unsafe { QUE_BORRA.dealloc(p, l) }
        } else {
            // SAFETY: lo mismo.
            unsafe { System.dealloc(p, l) }
        }
    }
}

#[global_allocator]
static ASIGNADOR: Contador = Contador;

const MIB: usize = 1024 * 1024;
/// Un registro de «Cifrar archivo» (`CHUNK_BYTES` de `FileCrypto.kt`).
const REGISTRO: usize = 64 * 1024;
const MUESTRAS: usize = 9;
/// Las de `bloqueo`, que se comparan con las de `Medidas.kt`: tantas como allí.
const MUESTRAS_BLOQUEO: usize = 20;
const CLAVE: [u8; 32] = [0x42; 32];
const NONCE: [u8; 12] = [0x24; 12];
const AAD: &[u8] = b"cabecera inventada";

const CIFRADOS: [(&str, Alg); 6] = [
    ("AES-256-GCM", Alg::Aes256Gcm),
    ("ChaCha20-Poly1305", Alg::ChaCha20Poly1305),
    ("Twofish-256-GCM", Alg::Twofish256Gcm),
    ("Serpent-256-GCM", Alg::Serpent256Gcm),
    ("Camellia-256-GCM", Alg::Camellia256Gcm),
    ("Cascada", Alg::Cascada),
];

/// Los ns que este hilo ha estado listo y sin procesador (`run_delay`), o 0 si no se puede saber.
fn espera() -> u64 {
    std::fs::read_to_string("/proc/thread-self/schedstat")
        .ok()
        .and_then(|s| s.split_whitespace().nth(1)?.parse().ok())
        .unwrap_or(0)
}

/// Unas muestras en segundos, ordenadas.
struct Medida {
    limpias: Vec<f64>,
    descartadas: usize,
    con_ruido: bool,
}

impl Medida {
    /// Las muestras limpias de varias medidas, juntas; si más de la mitad no lo son, todas, y lo dice.
    fn juntar(de: &[Self]) -> Self {
        let con_ruido = de.iter().filter(|m| m.con_ruido).count() * 2 > de.len();
        let mut limpias: Vec<f64> = de
            .iter()
            .filter(|m| con_ruido || !m.con_ruido)
            .flat_map(|m| m.limpias.iter().copied())
            .collect();
        limpias.sort_by(f64::total_cmp);
        Self {
            limpias,
            descartadas: de.iter().map(|m| m.descartadas).sum(),
            con_ruido,
        }
    }

    fn mediana(&self) -> f64 {
        self.limpias[self.limpias.len() / 2]
    }

    /// «mediana ms (mínimo a máximo, n)».
    fn texto(&self) -> String {
        format!(
            "{:.3} ms ({:.3} a {:.3}; n = {}, descartadas {}){}",
            self.mediana() * 1e3,
            self.limpias[0] * 1e3,
            self.limpias[self.limpias.len() - 1] * 1e3,
            self.limpias.len(),
            self.descartadas,
            if self.con_ruido { " CON RUIDO" } else { "" }
        )
    }
}

/// `MUESTRAS` muestras limpias de `f`, tras dos de calentamiento. Cada muestra repite `f` hasta unos 20 ms.
fn medir<R>(f: impl FnMut() -> R) -> Medida {
    medir_n(MUESTRAS, f)
}

fn medir_n<R>(muestras: usize, mut f: impl FnMut() -> R) -> Medida {
    black_box(f());
    let t = Instant::now();
    black_box(f());
    let una = t.elapsed().as_secs_f64().max(1e-9);
    let mut veces = 1u32;
    while f64::from(veces) * una < 0.02 {
        veces *= 2;
    }
    let mut m = Medida {
        limpias: Vec::new(),
        descartadas: 0,
        con_ruido: false,
    };
    let mut todas = Vec::new();
    while m.limpias.len() < muestras && todas.len() < 4 * muestras {
        let antes = espera();
        let t = Instant::now();
        for _ in 0..veces {
            black_box(f());
        }
        let total = t.elapsed().as_secs_f64();
        let sin_cpu = espera().saturating_sub(antes) as f64 / 1e9;
        todas.push(total / f64::from(veces));
        if sin_cpu <= 0.02 * total {
            m.limpias.push(total / f64::from(veces));
        } else {
            m.descartadas += 1;
        }
    }
    if m.limpias.len() < muestras {
        m.con_ruido = true;
        m.limpias = todas;
    }
    m.limpias.sort_by(f64::total_cmp);
    m
}

fn datos(n: usize) -> Vec<u8> {
    (0..n)
        .map(|i| u8::try_from((i * 31 + 7) % 251).unwrap_or(0))
        .collect()
}

fn mb_por_s(bytes: usize, m: &Medida) -> f64 {
    bytes as f64 / 1e6 / m.mediana()
}

/// La primera autoprueba de un proceso nuevo (como en la app) y las siguientes.
fn medir_autoprueba() {
    println!("\n## autoprueba (R8-4: vuelve al director si pasa de 50 ms)");
    let yo = std::env::current_exe().expect("la ruta de este binario");
    let mut primeras: Vec<f64> = (0..21)
        .map(|_| {
            let s = std::process::Command::new(&yo)
                .arg("una-autoprueba")
                .output()
                .expect("se lanza");
            let ns: f64 = String::from_utf8_lossy(&s.stdout)
                .trim()
                .parse()
                .expect("ns");
            ns / 1e6
        })
        .collect();
    primeras.sort_by(f64::total_cmp);
    println!(
        "la primera de un proceso: {:.3} ms ({:.3} a {:.3}; n = 21)",
        primeras[10], primeras[0], primeras[20]
    );
    println!(
        "las siguientes: {}",
        medir(|| autoprueba(None).expect("pasa")).texto()
    );
}

fn argon(memoria_kib: i32) {
    let contrasena: Vec<u16> = "una maestra inventada".encode_utf16().collect();
    let r = argon2id_del_puente(
        &contrasena,
        Uso::Nueva,
        &[7; 16],
        (memoria_kib, 3, 1),
        i64::from(i32::MAX),
        32,
    );
    black_box(r.expect("deriva"));
}

fn medir_argon2() {
    println!("\n## Argon2id, 3 pasadas, 1 carril");
    for mib in [64, 128] {
        // Intercaladas, con y sin: así una racha de ruido o un cambio de frecuencia toca a las dos por igual.
        let (mut con, mut sin) = (Vec::new(), Vec::new());
        for _ in 0..21 {
            con.push(medir_n(1, || argon(mib * 1024)));
            BORRA.store(false, Ordering::Relaxed);
            sin.push(medir_n(1, || argon(mib * 1024)));
            BORRA.store(true, Ordering::Relaxed);
        }
        let (con, sin) = (Medida::juntar(&con), Medida::juntar(&sin));
        println!(
            "{mib} MiB, como en el APK (se borra dos veces): {}",
            con.texto()
        );
        println!(
            "{mib} MiB, sin el borrado del asignador (AD-17): {}",
            sin.texto()
        );
        println!(
            "{mib} MiB, coste del segundo borrado: {:.1} ms ({:.1} %)",
            (con.mediana() - sin.mediana()) * 1e3,
            (con.mediana() / sin.mediana() - 1.0) * 100.0
        );
        let mut v = vec![1u8; usize::try_from(mib).expect("cabe") * MIB];
        let m = medir(|| {
            zeroize::Zeroize::zeroize(black_box(&mut v[..]));
        });
        println!(
            "{mib} MiB, un borrado suelto de memoria ya usada: {}",
            m.texto()
        );
    }
}

fn medir_cifrados() {
    println!("\n## Los seis cifrados (sin el puente)");
    for (n, que) in [(16 * MIB, "16 MiB"), (REGISTRO, "64 KiB")] {
        let claro = datos(n);
        for (nombre, alg) in CIFRADOS {
            let c = medir(|| sellar(alg, &CLAVE, &NONCE, AAD, &claro).expect("sella"));
            let sellado = sellar(alg, &CLAVE, &NONCE, AAD, &claro).expect("sella");
            let d = medir(|| abrir(alg, &CLAVE, &NONCE, AAD, &sellado).expect("abre"));
            println!(
                "{que}, {nombre}, cifrar: {}, {:.1} MB/s",
                c.texto(),
                mb_por_s(n, &c)
            );
            println!(
                "{que}, {nombre}, abrir: {}, {:.1} MB/s",
                d.texto(),
                mb_por_s(n, &d)
            );
        }
    }
}

fn medir_cascada() {
    println!("\n## La Cascada, capa a capa, al cifrar 16 MiB");
    let claro = datos(16 * MIB);
    let total = medir(|| sellar(Alg::Cascada, &CLAVE, &NONCE, AAD, &claro).expect("sella"));
    let mut suma = 0.0;
    let capas: [(&str, Alg, &[u8]); 3] = [
        ("AES-256", Alg::Aes256Gcm, b"seguridad-cascade-AES_256_GCM"),
        (
            "Twofish-256",
            Alg::Twofish256Gcm,
            b"seguridad-cascade-TWOFISH_256_GCM",
        ),
        (
            "Serpent-256",
            Alg::Serpent256Gcm,
            b"seguridad-cascade-SERPENT_256_GCM",
        ),
    ];
    for (nombre, alg, info) in capas {
        // La clave que la Cascada deriva para esta capa: se mide el mismo trabajo que hace ella.
        let mut clave = [0u8; 32];
        hkdf_sha256(&CLAVE, None, info, &mut clave).expect("deriva");
        let m = medir(|| sellar(alg, &clave, &NONCE, AAD, &claro).expect("sella"));
        suma += m.mediana();
        println!(
            "capa {nombre}: {}, {:.1} % de la Cascada",
            m.texto(),
            m.mediana() / total.mediana() * 100.0
        );
    }
    println!(
        "la Cascada entera: {}; la suma de las capas: {:.3} ms",
        total.texto(),
        suma * 1e3
    );
}

/// El pico de bytes que `f` tiene reservados a la vez, por encima de lo que ya había.
fn pico<R>(f: impl FnOnce() -> R) -> usize {
    let base = VIVOS.load(Ordering::Relaxed);
    PICO.store(base, Ordering::Relaxed);
    black_box(f());
    PICO.load(Ordering::Relaxed) - base
}

/// `aead` del puente (`jni/mod.rs`): una copia de la entrada en Rust, y el resultado, que pasa a un array de Java con la
/// copia de la entrada ya soltada.
fn como_el_puente(alg: Alg, cifrar: bool, de_java: &[u8]) {
    let entrada = zeroize::Zeroizing::new(de_java.to_vec());
    if cifrar {
        black_box(sellar(alg, &CLAVE, &NONCE, AAD, &entrada).expect("sella"));
    } else {
        black_box(abrir(alg, &CLAVE, &NONCE, AAD, &entrada).expect("abre"));
    }
}

fn medir_memoria() {
    println!("\n## El pico de memoria nativa de una llamada (AD-15, R-11)");
    let mostrar = |que: &str, n: usize, p: usize| {
        println!(
            "{que}: {p} B ({:.2} MiB, {:.3} veces la entrada)",
            p as f64 / MIB as f64,
            p as f64 / n as f64
        );
    };
    for (que, n) in [
        ("un adjunto de 5 MiB (MAX_ATTACHMENT_BYTES)", 5 * MIB),
        ("una bóveda de 24 MiB (VAULT_MAX_DATA_BYTES)", 24 * MIB),
    ] {
        let claro = datos(n);
        for (nombre, alg) in [("AES", Alg::Aes256Gcm), ("Cascada", Alg::Cascada)] {
            let sellado = sellar(alg, &CLAVE, &NONCE, AAD, &claro).expect("sella");
            mostrar(
                &format!("{que}, {nombre}, cifrar"),
                n,
                pico(|| como_el_puente(alg, true, &claro)),
            );
            mostrar(
                &format!("{que}, {nombre}, abrir"),
                n,
                pico(|| como_el_puente(alg, false, &sellado)),
            );
        }
    }
    for mib in [64, 128] {
        let n = usize::try_from(mib).expect("cabe") * MIB;
        mostrar(
            &format!("Argon2id de {mib} MiB"),
            n,
            pico(|| argon(mib * 1024)),
        );
    }
    mostrar(
        "la autoprueba (respecto a 1 MiB)",
        MIB,
        pico(|| autoprueba(None)),
    );
}

/// Un archivo de `total` bytes en claro por un [`Flujo`], en lotes de `registros`. `java` hace de los arrays de Kotlin: el
/// puente copia de él y a él, sin nada más en memoria nativa.
fn por_el_flujo(alg: Alg, total: usize, registros: usize, java: &std::cell::RefCell<Vec<u8>>) {
    let mut f = Flujo::nuevo(De::Sgenc, Sentido::Cifrar, alg, &CLAVE, [7; 7], AAD).expect("cabe");
    f.nombre(De::Sgenc, b"a.txt").expect("el nombre");
    let lote = registros * REGISTRO;
    let mut quedan = total;
    loop {
        let n = quedan.min(lote);
        quedan -= n;
        let sitio = java.borrow().len();
        let leer = |en: usize, n: usize, buf: &mut Vec<u8>| {
            buf.extend_from_slice(&java.borrow()[en..en + n]);
            Ok(())
        };
        let escribir = |en: usize, datos: &[u8]| {
            java.borrow_mut()[en..en + datos.len()].copy_from_slice(datos);
            Ok(())
        };
        f.lote(n, quedan == 0, sitio, leer, escribir)
            .expect("un lote");
        if quedan == 0 {
            break;
        }
    }
}

/// Con uno, que es lo que hace la app (`REGISTROS_POR_LLAMADA`), y con más, para comparar.
fn medir_flujo() {
    println!("\n## Un `.sgenc` por lotes, sin el puente (V3: el pico nativo, como mucho 1 MiB)");
    for registros in [1, 4, 16] {
        let java = std::cell::RefCell::new(datos(registros * (REGISTRO + 48)));
        for (nombre, alg) in CIFRADOS {
            // 1 GB, solo con los rápidos: el pico es el del primer lote.
            let mucho = matches!(alg, Alg::Aes256Gcm | Alg::ChaCha20Poly1305);
            let grande: usize = if mucho { 1_000_000_000 } else { 50_000_000 };
            let picos = [1, 1_000_000, grande]
                .map(|n| format!("{n} B: {}", pico(|| por_el_flujo(alg, n, registros, &java))));
            let m = medir(|| por_el_flujo(alg, 20_000_000, registros, &java));
            println!(
                "{registros} registros por lote, {nombre}: pico {}; {:.1} MB/s",
                picos.join(", "),
                mb_por_s(20_000_000, &m)
            );
        }
    }
}

/// El coste de una bóveda nueva.
const NORMAL: Coste = Coste {
    memoria_kib: 64 * 1024,
    iteraciones: 3,
    paralelismo: 1,
};
const MAESTRA: [u16; 4] = [0x61; 4];

/// El JSON de una bóveda de casi 24 MiB, con entradas de ese largo.
fn boveda_de_24_mib(notas: usize) -> String {
    let mut json = String::from(r#"{"entries":["#);
    let notas = "x".repeat(notas);
    for i in 0.. {
        let una = format!(
            r#"{{"id":"e{i}","type":"NOTE","title":"t{i}","notes":"{notas}","createdAt":1,"updatedAt":1}}"#
        );
        if json.len() + una.len() > 24 * MIB - 1024 {
            break;
        }
        if i > 0 {
            json.push(',');
        }
        json.push_str(&una);
    }
    json + r#"],"vaultTag":"00112233445566778899aabbccddeeff"}"#
}

fn sellada(json: &str) -> Vec<u8> {
    let base64 = |b: &[u8]| {
        let mut v = Vec::new();
        formato::base64::escribir_con_relleno(b, &mut v);
        v
    };
    let sal = base64(&[3; 16]);
    let campos = Campos {
        formato: FORMATO,
        version: 4,
        kdf: (64 * 1024, 3, 1),
        sal: &sal,
        revision: 5,
        revisada: 1,
    };
    let uso = Uso::Nueva;
    let clave = sobre::envolver_clave(&MAESTRA, uso, &[3; 16], u64::MAX, &campos, &CLAVE, &[4; 12]);
    let mut claro = Zeroizing::new(Vec::with_capacity(json.len() + sobre::SITIO));
    claro.extend_from_slice(json.as_bytes());
    let datos = sobre::sellar_datos(&Zeroizing::new(CLAVE), &campos, claro, &[5; 12]);
    let clave = base64(&clave.expect("se envuelve"));
    escribir_archivo(&campos, &clave, &datos.expect("se sella")).expect("cabe")
}

/// Mide `f`, que da sus propios tiempos, en segundos: las medianas de las muestras sin ruido.
fn medianas<const N: usize>(mut f: impl FnMut() -> [f64; N]) -> [Medida; N] {
    let mut todas = Vec::new();
    let mut limpias = Vec::new();
    f();
    while limpias.len() < MUESTRAS_BLOQUEO && todas.len() < 4 * MUESTRAS_BLOQUEO {
        let (antes, t) = (espera(), Instant::now());
        let tiempos = f();
        let sin_cpu = espera().saturating_sub(antes) as f64 / 1e9;
        todas.push(tiempos);
        if sin_cpu <= 0.02 * t.elapsed().as_secs_f64() {
            limpias.push(tiempos);
        }
    }
    let descartadas = todas.len() - limpias.len();
    let con_ruido = limpias.len() < MUESTRAS_BLOQUEO;
    let que = if con_ruido { &todas } else { &limpias };
    core::array::from_fn(|i| {
        let mut limpias: Vec<f64> = que.iter().map(|m| m[i]).collect();
        limpias.sort_by(f64::total_cmp);
        Medida {
            limpias,
            descartadas,
            con_ruido,
        }
    })
}

/// El peor caso: el bloqueo llega justo al empezar cada operación, y la clave cae cuando se han entregado sus bytes. Lo que se mide de
/// más es soltar el resto de la sesión, que va en la misma llamada.
///
/// Queda fuera el puente, que todavía no existe: al importar y al abrir, copiar el archivo de Java a Rust, y al entregar, crear el array
/// de Java con lo sellado, con la clave aún viva. Son unos 32 MiB cada uno. Tampoco se escribe en el disco.
///
/// «Reemplazar los datos» da dos cifras (R92, L-3.11b). La primera recibe los datos ya leídos: cuenta compararlos con los que hay, soltar
/// los que sobran, ajustar y sellar. «Con la lectura» cuenta además leer el JSON entero, que es lo que hará `reemplazarDatosTemporal`.
/// Tampoco es la operación completa: falta que Kotlin escriba ese JSON y que se copie a Rust, unos 24 MiB.
fn medir_bloqueo() {
    for (que, notas) in [("entradas de 60 KB", 60_000), ("entradas de 1 KB", 1_000)] {
        let json = boveda_de_24_mib(notas);
        let archivo = sellada(&json);
        println!("bloqueo, {que}: {} bytes de JSON", json.len());
        let abierta = || {
            let t = Sesiones::nueva();
            let id = t.reservar_numero().expect("hay sitio");
            let r = t.abrir_con_clave(id, &archivo, &CLAVE, 9, 9);
            t.meter(id, r.expect("se abre").0).expect("entra");
            t.descartar(id, 1);
            (t, id)
        };
        let [bloquear, soltar] = medianas(|| {
            let (t, id) = abierta();
            let empieza = Instant::now();
            t.bloquear(id, false);
            let clave = empieza.elapsed().as_secs_f64();
            t.soltar(id);
            [clave, empieza.elapsed().as_secs_f64()]
        });
        println!("  libre: clave borrada, {}", bloquear.texto());
        println!("  libre: fin de soltar, {}", soltar.texto());
        let una: fn(&str) -> Cambio = |_| {
            let mut e = nueva_entrada();
            e.ficha.notas = Texto::de("otra".encode_utf16()).expect("cabe");
            Cambio::Guardar(e)
        };
        let todos: fn(&str) -> Cambio = |json| {
            let mut datos = leer_datos(json.as_bytes(), 4).expect("se lee");
            datos.almacen[7] = boveda::modelo::Hueco(Some(nueva_entrada()));
            Cambio::Reemplazar { datos, revision: 5 }
        };
        for (nombre, cambio, lectura) in [
            ("guardar una", una, false),
            ("reemplazar los datos", todos, false),
            ("reemplazar los datos, con la lectura", todos, true),
        ] {
            let [clave, fin] = medianas(|| {
                let (t, id) = abierta();
                let ya = (!lectura).then(|| cambio(&json));
                let empieza = Instant::now();
                t.bloquear(id, true);
                let cambio = ya.unwrap_or_else(|| cambio(&json));
                let bytes = t.con_y_termina(id, |s| {
                    let n = s.preparar(cambio, 9, &mut 0)?.expect("cambia");
                    s.entregar(n)
                });
                let clave = empieza.elapsed().as_secs_f64();
                black_box(bytes.expect("se entrega"));
                t.soltar(id);
                [clave, empieza.elapsed().as_secs_f64()]
            });
            println!("  {nombre}: clave borrada, {}", clave.texto());
            println!("  {nombre}: fin de soltar, {}", fin.texto());
        }
        let [clave, fin] = medianas(|| {
            let (t, id) = abierta();
            let empieza = Instant::now();
            t.bloquear(id, true);
            let m = Maestra::nueva(&MAESTRA, u64::MAX, NORMAL, 9).expect("deriva");
            let bytes = t.con_y_termina(id, |s| {
                let n = s.preparar(Cambio::Maestra(m), 9, &mut 0)?.expect("cambia");
                s.entregar(n)
            });
            let clave = empieza.elapsed().as_secs_f64();
            black_box(bytes.expect("se entrega"));
            t.soltar(id);
            [clave, empieza.elapsed().as_secs_f64()]
        });
        println!("  otra maestra: clave borrada, {}", clave.texto());
        println!("  otra maestra: fin de soltar, {}", fin.texto());
        medir_bloqueo_sin_abrir(&archivo);
        medir_bloqueo_al_abrir(&archivo);
    }
}

/// Lo mismo al importar una copia y al crear una bóveda, que empiezan sin ninguna abierta.
fn medir_bloqueo_sin_abrir(archivo: &[u8]) {
    for importa in [false, true] {
        let [clave, fin] = medianas(|| {
            let t = Sesiones::nueva();
            let id = t.reservar_numero().expect("hay sitio");
            let empieza = Instant::now();
            t.bloquear(id, true);
            let max = u64::MAX;
            let s = if importa {
                let r = t.importar(
                    id, archivo, &MAESTRA, max, NORMAL, 9, true, true, &mut 0, &mut false,
                );
                r.expect("se importa").0
            } else {
                let nombre = Texto::de(core::iter::empty()).expect("cabe");
                crear(&MAESTRA, max, NORMAL, 9, nombre, &mut 0).expect("se crea")
            };
            t.meter(id, s).expect("entra");
            black_box(t.con_y_termina(id, |s| s.entregar(1)).expect("se entrega"));
            let clave = empieza.elapsed().as_secs_f64();
            t.soltar(id);
            [clave, empieza.elapsed().as_secs_f64()]
        });
        let nombre = if importa {
            "importar"
        } else {
            "crear (vacía)"
        };
        println!("  {nombre}: clave borrada, {}", clave.texto());
        println!("  {nombre}: fin de soltar, {}", fin.texto());
    }
}

/// Al abrir, el bloqueo llega justo después de mirar la marca antes de descifrar, que es lo que más tarda en notarse. Se apunta; no tiene
/// tope.
fn medir_bloqueo_al_abrir(archivo: &[u8]) {
    for con_maestra in [true, false] {
        let [clave] = medianas(|| {
            let t = Sesiones::nueva();
            let id = t.reservar_numero().expect("hay sitio");
            let empieza = Cell::new(None);
            let sigue = || {
                let r = t.sigue(id);
                if empieza.get().is_none() {
                    empieza.set(Some(Instant::now()));
                    t.bloquear(id, false);
                }
                r
            };
            let r = if con_maestra {
                let max = u64::MAX;
                abrir_con_maestra_si(sigue, archivo, &MAESTRA, max, NORMAL, 9, 9, &mut false)
            } else {
                abrir_con_clave_si(sigue, archivo, &CLAVE, 9, 9)
            };
            assert_eq!(r.map(drop), Err(Codigo::Bloqueada));
            [empieza.get().expect("se mira").elapsed().as_secs_f64()]
        });
        let con = if con_maestra {
            "la maestra"
        } else {
            "la huella"
        };
        println!("  abrir con {con}: clave borrada, {}", clave.texto());
    }
}

/// Lo que añade a cada entrada borrar su pila (R69-2: como mucho, 20 µs en arm64). La primera de un hilo cuenta además mirar dónde acaba su
/// pila y las páginas de la zona que nadie había tocado; las demás, solo el borrado.
fn medir_pila() {
    const SEGUIDAS: u32 = 1000;
    let [primera, demas] = medianas(|| {
        let hilo = std::thread::Builder::new().stack_size(1 << 20).spawn(|| {
            let t = Instant::now();
            pila::borrar_pila();
            let primera = t.elapsed().as_secs_f64();
            let t = Instant::now();
            for _ in 0..SEGUIDAS {
                pila::borrar_pila();
            }
            [primera, t.elapsed().as_secs_f64() / f64::from(SEGUIDAS)]
        });
        hilo.expect("hay hilo").join().expect("acaba")
    });
    assert_eq!(pila::NO_CABE.load(Ordering::Relaxed), 0);
    println!("pila: borrar {} KiB", pila::ZONA / 1024);
    for (que, m) in [("la primera de un hilo", primera), ("las demás", demas)] {
        let ruido = if m.con_ruido { ", CON RUIDO" } else { "" };
        println!(
            "  {que}: {:.2} µs ({:.2} a {:.2}{ruido})",
            m.mediana() * 1e6,
            m.limpias[0] * 1e6,
            m.limpias[m.limpias.len() - 1] * 1e6
        );
    }
}

/// La séptima, con otra nota.
fn nueva_entrada() -> Entrada {
    let json = r#"{"entries":[{"id":"e7","type":"NOTE","title":"t7","notes":"y","createdAt":1,"updatedAt":2}]}"#;
    let mut d = leer_datos(json.as_bytes(), 4).expect("se lee");
    d.almacen.remove(0).0.expect("está")
}

fn main() {
    let args: Vec<String> = std::env::args()
        .skip(1)
        .filter(|a| !a.starts_with("--"))
        .collect();
    if args.iter().any(|a| a == "una-autoprueba") {
        let t = Instant::now();
        autoprueba(None).expect("pasa");
        println!("{}", t.elapsed().as_nanos());
        return;
    }
    println!("arquitectura: {}", std::env::consts::ARCH);
    let secciones: [(&str, fn()); 8] = [
        ("autoprueba", medir_autoprueba),
        ("memoria", medir_memoria),
        ("flujo", medir_flujo),
        ("argon2", medir_argon2),
        ("cascada", medir_cascada),
        ("cifrados", medir_cifrados),
        ("bloqueo", medir_bloqueo),
        ("pila", medir_pila),
    ];
    for (nombre, seccion) in secciones {
        if args.is_empty() || args.iter().any(|a| a == nombre) {
            let carga = std::fs::read_to_string("/proc/loadavg").unwrap_or_default();
            seccion();
            println!("(carga al empezar: {})", carga.trim());
        }
    }
}
