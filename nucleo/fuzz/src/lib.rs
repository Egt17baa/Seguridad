// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Los analizadores del núcleo, compilados aquí desde `nucleo/src` (`#[path]`, como los bancos), para no abrir nada en él.
#![allow(dead_code)]

#[path = "../../src/asignador.rs"]
mod asignador;
#[path = "../../src/error.rs"]
mod error;
#[path = "../../src/formato/mod.rs"]
mod formato;
pub mod objetivos;
#[path = "../../src/pk/mod.rs"]
mod pk;
#[path = "../../src/prim/mod.rs"]
mod prim;
mod reservas;

pub use reservas::correr;
