// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El núcleo de Clavero (3.0).
#![forbid(unsafe_op_in_unsafe_fn)]
#![deny(
    clippy::print_stdout,
    clippy::print_stderr,
    clippy::dbg_macro,
    clippy::undocumented_unsafe_blocks,
    missing_docs
)]
#![warn(clippy::pedantic)]

pub mod asignador;
pub mod error;
mod jni;
mod marcadores;
pub mod prim;
#[cfg(feature = "prueba-abort")]
mod prueba_abort;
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
