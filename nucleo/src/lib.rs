// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El núcleo de Clavero (3.0).
//!
//! # Estrategia de *panic*
//!
//! Cada entrada del puente atrapa los *panics* con `catch_unwind` y los
//! traduce a `NucleoException(INTERNO)` (diseño §7.2). Eso solo funciona con
//! `panic = "unwind"`: con `abort`, `catch_unwind` no atrapa nada, un *panic*
//! cierra la app y los secretos se quedan en memoria sin borrar, porque no
//! corre ningún `Drop`. El perfil de *release* lo fija (`Cargo.toml`) y el
//! `compile_error!` de abajo impide compilar el crate si cualquier
//! configuración (el perfil, una variable `CARGO_PROFILE_*` o `-C panic=abort`
//! en los `rustflags`) lo cambia a `abort`, como el crate `korin-jni`. La
//! variante `pruebaAbort` no choca con él: cierra con `std::process::abort()`,
//! no con la estrategia de *panic*.
#![forbid(unsafe_op_in_unsafe_fn)]
#![deny(
    clippy::print_stdout,
    clippy::print_stderr,
    clippy::dbg_macro,
    clippy::undocumented_unsafe_blocks,
    missing_docs
)]
#![warn(clippy::pedantic)]

#[cfg(panic = "abort")]
compile_error!(
    "clavero_nucleo must be built with panic = \"unwind\": every JNI entry point relies on catch_unwind to turn a \
     panic into NucleoException(INTERNO), and with abort a panic closes the app with the secrets unwiped (design \
     section 7.2; [profile.release] in nucleo/Cargo.toml)"
);

pub mod asignador;
#[cfg(feature = "prueba-campo")]
pub mod campo;
// Con las señales de Linux; en otro sistema (los tests en macOS) no hay nada que instalar.
#[cfg(any(target_os = "android", target_os = "linux"))]
mod cierre;
pub mod error;
// Nadie los usa todavía fuera de los tests. `expect` y no `allow`: en cuanto un carril los use enteros, clippy obliga a
// quitar la línea.
#[cfg_attr(
    not(test),
    expect(
        dead_code,
        reason = "parte 2: los usan los carriles, desde la tarea 2.4"
    )
)]
mod formato;
mod jni;
#[cfg_attr(
    not(test),
    expect(
        dead_code,
        reason = "parte 2: lo usan los flujos (2.5) y las identidades (2.8)"
    )
)]
mod manejador;
mod marcadores;
pub mod prim;
#[cfg(feature = "prueba-abort")]
mod prueba_abort;
#[cfg(feature = "prueba-campo")]
mod prueba_campo;
pub mod secreto;

use std::alloc::System;

use asignador::AsignadorQueBorra;

/// Todo lo que reserva el núcleo pasa por aquí y se pone a cero al liberarse.
#[global_allocator]
static ASIGNADOR: AsignadorQueBorra<System> = AsignadorQueBorra::sobre(System);

/// La versión del núcleo (la de `Cargo.toml`).
#[must_use]
pub fn version() -> &'static str {
    env!("CARGO_PKG_VERSION")
}
