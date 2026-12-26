// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Las semillas del *fuzzing* (`nucleo/fuzz/semillas`, 3.0, parte 2, tarea 2.13), que pasan por los mismos objetivos en cada
//! `cargo test`. Un fallo que encuentre el *fuzzing* se guarda aquí antes de arreglarlo.
//!
//! Son inventadas. Las de partida salen de `objetivos::semillas`: `CLAVERO_HACER_SEMILLAS=1 cargo test --test semillas` las escribe, y
//! sin eso se comprueba que las guardadas son esas.
#![allow(dead_code, missing_docs, clippy::print_stdout, clippy::pedantic)]
// Compila los módulos de `src/` también con `cfg(test)`: entran los de tests, sin sus tests.
#![cfg_attr(test, allow(unused))]

#[path = "../src/asignador.rs"]
mod asignador;
/// El gancho de `formato/sobre.rs` con la *feature* `canario` (R66): aquí no apunta nada.
#[cfg(feature = "canario")]
mod canario {
    pub(crate) fn apuntar_claves(_: &[u8; 32], _: &[u8]) {}
}
#[path = "../src/bloque.rs"]
mod bloque;
#[path = "../src/boveda/mod.rs"]
mod boveda;
#[path = "../src/error.rs"]
mod error;
#[path = "../src/formato/mod.rs"]
mod formato;
#[path = "../fuzz/src/objetivos.rs"]
mod objetivos;
#[path = "../src/pk/mod.rs"]
mod pk;
#[path = "../src/prim/mod.rs"]
mod prim;
#[path = "../fuzz/src/reservas.rs"]
mod reservas;

use std::path::Path;

fn main() {
    let raiz = Path::new(env!("CARGO_MANIFEST_DIR")).join("fuzz/semillas");
    let hacer = std::env::var_os("CLAVERO_HACER_SEMILLAS").is_some();
    for (objetivo, nombre, datos) in objetivos::semillas() {
        let archivo = raiz.join(objetivo).join(format!("{nombre}.bin"));
        if hacer {
            std::fs::create_dir_all(raiz.join(objetivo)).expect("se crea");
            std::fs::write(&archivo, &datos).expect("se escribe");
        }
        let guardada = std::fs::read(&archivo).expect("falta una semilla");
        assert!(guardada == datos, "{objetivo}/{nombre} ha cambiado");
    }
    let mut total = 0;
    for (nombre, objetivo) in objetivos::TODOS {
        for archivo in std::fs::read_dir(raiz.join(nombre)).expect("hay semillas") {
            let archivo = archivo.expect("se lee").path();
            println!("{nombre}: {}", archivo.display());
            let vale = reservas::correr(objetivo, &std::fs::read(&archivo).expect("se lee"));
            let dice = archivo.file_name().expect("tiene").to_string_lossy();
            if dice.starts_with("vale") {
                assert!(vale, "tenía que aceptarse");
            } else if dice.starts_with("mal") {
                assert!(!vale, "no tenía que aceptarse");
            }
            total += 1;
        }
    }
    println!("semillas: {total}, sin fallos");
}
