// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Los analizadores del núcleo, compilados aquí desde `nucleo/src` (`#[path]`, como los bancos), para no abrir nada en él.
// `bloque.rs` dice que en la app no lo usa nadie todavía, y aquí sí.
#![allow(dead_code, unfulfilled_lint_expectations)]

#[path = "../../src/asignador.rs"]
mod asignador;
#[path = "../../src/bloque.rs"]
mod bloque;
#[path = "../../src/boveda/mod.rs"]
mod boveda;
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
