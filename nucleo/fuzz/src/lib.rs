// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Los analizadores del núcleo, compilados aquí desde `nucleo/src` (`#[path]`, como los bancos), para no abrir nada en él.
// `azar.rs`, `bloque.rs` y `boveda` dicen que en la app no los usa nadie todavía, y aquí sí.
#![allow(dead_code, unfulfilled_lint_expectations)]

#[path = "../../src/asignador.rs"]
mod asignador;
#[path = "../../src/azar.rs"]
mod azar;
#[path = "../../src/bloque.rs"]
mod bloque;
#[path = "../../src/boveda/mod.rs"]
mod boveda;
#[path = "../../src/error.rs"]
mod error;
#[path = "../../src/formato/mod.rs"]
mod formato;
#[path = "../../src/manejador.rs"]
mod manejador;
pub mod objetivos;
#[path = "../../src/pk/mod.rs"]
mod pk;
#[path = "../../src/prim/mod.rs"]
mod prim;
mod reservas;
#[path = "../../src/secreto.rs"]
mod secreto;

pub use reservas::correr;
