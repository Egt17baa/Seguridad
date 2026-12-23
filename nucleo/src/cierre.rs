// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El «cierre sin informe» (tarea 1.6 de la parte 1, la puerta FA0-10; R6-1 del
//! director, `docs/superpowers/handoff/sdd-3.0/director-1.6-cierre.md`).
//!
//! Cuando un proceso de Android muere por una de las ocho señales de
//! [`SENALES`], `debuggerd` escribe un informe de cierre con los registros y la
//! memoria de alrededor, que puede ser un secreto del núcleo o de la JVM.
//! [`instalar`] cambia el manejador de esas señales por uno que solo cierra el
//! proceso con `_exit(128 + señal)`, antes de que exista el informe. Vale para
//! todo el proceso y está siempre puesto. No borra nada: la memoria se va con el
//! proceso.
//!
//! - **Solo `sigaction` de libc**, nunca la llamada al sistema: en Android la
//!   intercepta `libsigchain`, que pone delante los manejadores de ART (las
//!   comprobaciones implícitas de nulo, de pila y de suspensión, y el recolector).
//!   Saltárselo rompería ART.
//! - **Nunca `SIGQUIT` ni la señal 35**, que ART y `debuggerd` usan para las
//!   trazas de los ANR y los volcados a petición.
//! - **Solo en Android** (`JNI_OnLoad`, `src/jni/mod.rs`): la JVM de escritorio usa
//!   `SIGSEGV` para sus propias comprobaciones y no tiene `libsigchain`, así que
//!   la `.so` de linux de los tests no lo instala.
//!
//! No cubre un informe de GWP-ASan o de MTE en modo recuperable, que Android
//! escribe antes de llamar al manejador, ni un fallo anterior a la carga del
//! núcleo (R-16).
//!
//! Miri no ejecuta `sigaction` ni procesos hijos, así que este módulo queda
//! fuera de sus tests: lo prueban los de abajo, con un proceso hijo de verdad, y
//! el emulador (`scripts/emulador/fa0-10.sh`).
// En linux solo lo usan los tests (y la *feature* `prueba-abort`).
#![cfg_attr(not(target_os = "android"), allow(dead_code))]

use core::ffi::{c_int, c_void};
#[cfg(feature = "prueba-abort")]
use std::sync::OnceLock;

/// Las señales para las que `debuggerd` escribe un informe (AOSP,
/// `debuggerd/include/debuggerd/handler.h`).
const SENALES: [c_int; 8] = [
    libc::SIGABRT,
    libc::SIGBUS,
    libc::SIGFPE,
    libc::SIGILL,
    libc::SIGSEGV,
    libc::SIGSTKFLT,
    libc::SIGSYS,
    libc::SIGTRAP,
];

/// Los manejadores que había antes, para el control de la prueba FA0-10.
#[cfg(feature = "prueba-abort")]
static ANTERIORES: OnceLock<[libc::sigaction; SENALES.len()]> = OnceLock::new();

/// El manejador: una sola llamada, segura en una señal (POSIX, `_exit`). Sin
/// reservas, sin TLS, sin cerrojos y sin ningún *panic* posible: la suma no se
/// comprueba (`overflow-checks` está puesto en *release*).
///
/// No reenvía la señal: así no se repite el fallo, `libsigchain` no escribe la
/// pila en `logcat` y Android apunta una salida propia con el estado 128 + señal,
/// que dice que fue esta guarda.
extern "C" fn cerrar(senal: c_int, _: *mut libc::siginfo_t, _: *mut c_void) {
    // SAFETY: `_exit` no tiene precondiciones y no vuelve.
    unsafe { libc::_exit(senal.wrapping_add(128)) }
}

/// Pone el cierre sin informe en las ocho [`SENALES`], para todo el proceso.
/// Devuelve si las ocho se han podido poner. Lo llama solo `JNI_OnLoad`, una vez.
pub(crate) fn instalar() -> bool {
    // SAFETY: `libc::sigaction` es una estructura de C de enteros y un puntero
    // anulable (`sa_restorer`, un `Option`), para la que todo ceros es válido.
    let mut accion: libc::sigaction = unsafe { core::mem::zeroed() };
    accion.sa_sigaction = cerrar as *const () as libc::sighandler_t;
    // SA_ONSTACK: con la pila desbordada, el manejador corre en la pila aparte
    // que bionic pone a cada hilo.
    accion.sa_flags = libc::SA_SIGINFO | libc::SA_ONSTACK;
    // SAFETY: el puntero es a la máscara de `accion`, viva y propia.
    let mut bien = unsafe { libc::sigfillset(&raw mut accion.sa_mask) } == 0;
    #[cfg(feature = "prueba-abort")]
    let mut anteriores = [accion; SENALES.len()];
    #[cfg_attr(not(feature = "prueba-abort"), allow(unused_variables))]
    for (i, senal) in SENALES.into_iter().enumerate() {
        #[cfg(feature = "prueba-abort")]
        let anterior: *mut libc::sigaction = &raw mut anteriores[i];
        #[cfg(not(feature = "prueba-abort"))]
        let anterior: *mut libc::sigaction = core::ptr::null_mut();
        // SAFETY: `accion` está entera; con `SA_SIGINFO`, `cerrar` tiene la firma
        // de tres argumentos que espera el sistema, vive tanto como el proceso
        // (Android no descarga la `.so` de una app) y es segura en una señal.
        // `anterior` es nulo o apunta a un elemento vivo y propio.
        bien &= unsafe { libc::sigaction(senal, &raw const accion, anterior) } == 0;
    }
    #[cfg(feature = "prueba-abort")]
    let _ = ANTERIORES.set(anteriores);
    bien
}

/// Vuelve a poner los manejadores que había antes de [`instalar`]: el control de
/// la prueba FA0-10, solo en la variante que no se publica.
#[cfg(feature = "prueba-abort")]
pub(crate) fn restaurar() -> bool {
    let Some(anteriores) = ANTERIORES.get() else {
        return false;
    };
    let mut bien = true;
    for (senal, anterior) in SENALES.into_iter().zip(anteriores) {
        // SAFETY: `anterior` es lo que devolvió `sigaction` para esa señal, así
        // que es una acción válida; el último argumento puede ser nulo.
        bien &= unsafe { libc::sigaction(senal, anterior, core::ptr::null_mut()) } == 0;
    }
    bien
}

/// Escribe en la dirección cero con una instrucción de verdad: `SIGSEGV`.
#[cfg(any(test, feature = "prueba-abort"))]
pub(crate) fn escribir_en_nulo() {
    let nulo = core::hint::black_box(0usize);
    // SAFETY: provoca el fallo a propósito, solo en los tests y en la variante de
    // la prueba. Va en ensamblador porque escribir en un puntero nulo desde Rust
    // es comportamiento indefinido y el compilador podría quitarlo o cambiarlo.
    // La dirección cero no está mapeada en ningún proceso de linux o de Android,
    // así que la instrucción no escribe nada: llega la señal. No toca la pila.
    unsafe {
        #[cfg(target_arch = "x86_64")]
        core::arch::asm!("mov dword ptr [{0}], 0", in(reg) nulo, options(nostack));
        #[cfg(target_arch = "aarch64")]
        core::arch::asm!("str wzr, [{0}]", in(reg) nulo, options(nostack));
        #[cfg(target_arch = "arm")]
        core::arch::asm!("str {0}, [{0}]", in(reg) nulo, options(nostack));
    }
}

/// La trampa con la que el compilador corta un camino imposible: `ud2` en
/// `x86_64` (`SIGILL`), `brk #1` en arm64 (`SIGTRAP`) y `udf #254` en
/// armv7 (`SIGILL`).
#[cfg(any(test, feature = "prueba-abort"))]
pub(crate) fn trampa() {
    // SAFETY: solo ejecuta la instrucción de trampa, que no lee ni escribe
    // memoria, ni toca la pila ni los registros: llega la señal.
    unsafe {
        #[cfg(target_arch = "x86_64")]
        core::arch::asm!("ud2", options(nomem, nostack, preserves_flags));
        #[cfg(target_arch = "aarch64")]
        core::arch::asm!("brk #1", options(nomem, nostack, preserves_flags));
        #[cfg(target_arch = "arm")]
        core::arch::asm!("udf #254", options(nomem, nostack, preserves_flags));
    }
}

#[cfg(test)]
mod tests {
    use std::os::unix::process::ExitStatusExt;
    use std::process::{Command, ExitStatus, Stdio};

    use super::*;

    /// El modo del proceso hijo: `<guarda>-<fallo>`.
    const MODO: &str = "CLAVERO_PRUEBA_CIERRE";

    /// No es un test por sí solo: es lo que ejecuta el proceso hijo de los demás.
    /// Sin la variable no hace nada.
    #[test]
    fn hijo() {
        let Ok(modo) = std::env::var(MODO) else {
            return;
        };
        let Some((guarda, fallo)) = modo.split_once('-') else {
            return;
        };
        match guarda {
            "con" => assert!(instalar()),
            #[cfg(feature = "prueba-abort")]
            "quitada" => assert!(instalar() && restaurar()),
            _ => {}
        }
        match fallo {
            "abort" => std::process::abort(),
            "nulo" => escribir_en_nulo(),
            "trampa" => trampa(),
            "pila" => desbordar_la_pila(),
            otra => {
                let senal: c_int = otra.parse().unwrap_or_default();
                // SAFETY: `raise` solo manda la señal a este hilo.
                unsafe { libc::raise(senal) };
            }
        }
    }

    /// Desborda la pila de un hilo propio, con una zona prohibida puesta aquí.
    ///
    /// No vale la que pone glibc: desde la 2.42 la pide con
    /// `madvise(MADV_GUARD_INSTALL)`, y el modo usuario de QEMU (visto en 8.2.2 y
    /// en 10.2.1) contesta que bien sin ponerla. La pila del hilo queda sin
    /// guarda y la recursión sigue hacia abajo; con QEMU 10.2.1 y aarch64 suele
    /// pisar la pila del propio QEMU, que muere con la señal 11 antes de entregar
    /// ninguna al manejador (CI #169). QEMU sí respeta `mprotect`.
    fn desbordar_la_pila() {
        const PILA: usize = 1 << 20;
        // Múltiplo de cualquier página (4, 16 o 64 KB).
        const ZONA: usize = 64 << 10;
        let hilo = std::thread::Builder::new().stack_size(PILA).spawn(|| {
            let aqui = 0u8;
            let zona = ((&raw const aqui).addr() - PILA / 2) & !(ZONA - 1);
            // SAFETY: la zona está entera dentro de la pila de este hilo, unos
            // 512 KB por debajo del marco actual, donde todavía no hay nada.
            let r = unsafe {
                libc::mprotect(
                    core::ptr::without_provenance_mut(zona),
                    ZONA,
                    libc::PROT_NONE,
                )
            };
            assert_eq!(r, 0);
            core::hint::black_box(sin_fondo(0));
        });
        let _ = hilo.unwrap().join();
    }

    /// Gasta la pila hasta la zona prohibida.
    #[allow(unconditional_recursion)]
    fn sin_fondo(n: u64) -> u64 {
        let marco = core::hint::black_box([n; 128]);
        sin_fondo(n.wrapping_add(1)).wrapping_add(marco[7])
    }

    /// Lanza este mismo binario como proceso hijo. En la CI los tests de ARM corren con qemu (el *runner* de cargo),
    /// así que el hijo se lanza también con él.
    fn lanzar(modo: &str) -> ExitStatus {
        let exe = std::env::current_exe().unwrap();
        let runner = if cfg!(target_arch = "aarch64") {
            std::env::var("CARGO_TARGET_AARCH64_UNKNOWN_LINUX_GNU_RUNNER").ok()
        } else if cfg!(target_arch = "arm") {
            std::env::var("CARGO_TARGET_ARMV7_UNKNOWN_LINUX_GNUEABIHF_RUNNER").ok()
        } else {
            None
        };
        let runner = runner.unwrap_or_default();
        let mut palabras = runner.split_whitespace();
        let mut orden = if let Some(programa) = palabras.next() {
            let mut o = Command::new(programa);
            o.args(palabras).arg(exe);
            o
        } else {
            Command::new(exe)
        };
        orden
            .args(["--exact", "cierre::tests::hijo", "--test-threads=1"])
            .env(MODO, modo)
            .stdout(Stdio::null())
            .stderr(Stdio::null())
            .status()
            .unwrap()
    }

    #[test]
    fn son_las_ocho_de_debuggerd_y_ninguna_mas() {
        let mut s = SENALES;
        s.sort_unstable();
        assert_eq!(s, [4, 5, 6, 7, 8, 11, 16, 31]);
        assert!(!s.contains(&libc::SIGQUIT) && !s.contains(&35));
    }

    #[test]
    fn con_la_guarda_sale_con_128_mas_la_senal_y_sin_senal() {
        let trampa = if cfg!(target_arch = "aarch64") {
            128 + libc::SIGTRAP
        } else {
            128 + libc::SIGILL
        };
        for (fallo, codigo) in [
            ("abort", 134),
            ("nulo", 139),
            ("trampa", trampa),
            ("pila", 139),
        ] {
            let s = lanzar(&format!("con-{fallo}"));
            assert_eq!((s.code(), s.signal()), (Some(codigo), None), "{fallo}");
        }
    }

    #[test]
    fn con_la_guarda_las_ocho_senales() {
        for senal in SENALES {
            let s = lanzar(&format!("con-{senal}"));
            assert_eq!((s.code(), s.signal()), (Some(128 + senal), None), "{senal}");
        }
    }

    #[test]
    fn sin_la_guarda_muere_por_la_senal() {
        for (fallo, senal) in [("abort", libc::SIGABRT), ("nulo", libc::SIGSEGV)] {
            let s = lanzar(&format!("sin-{fallo}"));
            assert_eq!((s.code(), s.signal()), (None, Some(senal)), "{fallo}");
        }
    }

    /// El control de la prueba FA0-10: quitada la guarda, vuelve lo de antes.
    #[cfg(feature = "prueba-abort")]
    #[test]
    fn restaurar_quita_la_guarda() {
        for (fallo, senal) in [("abort", libc::SIGABRT), ("nulo", libc::SIGSEGV)] {
            let s = lanzar(&format!("quitada-{fallo}"));
            assert_eq!((s.code(), s.signal()), (None, Some(senal)), "{fallo}");
        }
    }
}
