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
#[path = "../src/azar.rs"]
mod azar;
#[path = "../src/bloque.rs"]
mod bloque;
#[path = "../src/boveda/mod.rs"]
mod boveda;
#[path = "../src/error.rs"]
mod error;
#[path = "../src/formato/mod.rs"]
mod formato;
#[path = "../src/manejador.rs"]
mod manejador;
#[path = "../fuzz/src/objetivos.rs"]
mod objetivos;
#[path = "../src/pk/mod.rs"]
mod pk;
#[path = "../src/prim/mod.rs"]
mod prim;
#[path = "../fuzz/src/reservas.rs"]
mod reservas;
#[path = "../src/secreto.rs"]
mod secreto;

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
    las_listas_que_crecen();
    ninguna_copia_buena_se_rechaza();
}

/// Cada lista que crece según se lee, justo después de crecer, que es cuando más hay a la vez. Lo comprueba el objetivo.
fn las_listas_que_crecen() {
    const FICHA: &str = r#""id":"a","type":"NOTE","title":"","createdAt":1,"updatedAt":1"#;
    let entrada = |campo: &str| format!(r#"{{"entries":[{{{FICHA},"{campo}":[~]}}]}}"#);
    let formas = [
        (entrada("tags"), r#""%""#),
        (
            entrada("passwordHistory"),
            r#"{"password":"%","changedAt":1}"#,
        ),
        (
            entrada("attachments"),
            r#"{"id":"%","name":"","size":1,"sha256":"","key":""}"#,
        ),
        (
            entrada("fields"),
            r#"{"id":"%","name":"","kind":"TEXT","value":""}"#,
        ),
        (r#"{"folders":[~]}"#.into(), r#"{"id":"%","name":""}"#),
        (
            r#"{"views":[~]}"#.into(),
            r#"{"id":"%","name":"","filter":{}}"#,
        ),
        (
            r#"{"views":[{"id":"","name":"","filter":{"tags":[~]}}]}"#.into(),
            r#""%""#,
        ),
        (r#"{"tagColors":{~}}"#.into(), r#""%":"RED""#),
    ];
    for (raiz, uno) in formas {
        for n in [1, 4, 5, 129, 8_193] {
            let todos: Vec<_> = (0..n).map(|i| uno.replace('%', &i.to_string())).collect();
            let json = raiz.replace('~', &todos.join(","));
            assert!(
                objetivos::forma_copia(&[b"\0", json.as_bytes()].concat()),
                "{n}: {raiz}"
            );
        }
    }
}

/// Las formas que más reservan, a 24 MiB, el tope de una bóveda (R73): se aceptan, y leerlas no pasa del tope ni de lo contado.
/// `FormaCopiaDiferencialTest`, en Kotlin, compara las que caben en una copia con la v2.1.2.
fn ninguna_copia_buena_se_rechaza() {
    const TOPE: usize = (24 << 20) + 4096;
    let ficha = |id: &str, mas: &str| {
        format!(r#"{{"id":"{id}","type":"NOTE","title":"","createdAt":1,"updatedAt":1{mas}}}"#)
    };
    let historial = |n: usize| {
        let version = format!(r#"{{"savedAt":1,"entry":{}}}"#, ficha("a", ""));
        format!(r#","history":[{}]"#, vec![version; n].join(","))
    };
    let lista =
        |campo: &str, uno: &str, n: usize| format!(r#","{campo}":[{}]"#, vec![uno; n].join(","));
    let formas = [
        ("entradas mínimas", String::new()),
        ("con 1 versión", historial(1)),
        ("con 3 versiones", historial(3)),
        ("con 17 versiones", historial(17)),
        ("con 1 etiqueta", lista("tags", r#""a""#, 1)),
        ("con 5 etiquetas", lista("tags", r#""a""#, 5)),
        ("con 9 etiquetas", lista("tags", r#""a""#, 9)),
        ("con 10 etiquetas", lista("tags", r#""a""#, 10)),
        (
            "con 1 campo",
            lista(
                "fields",
                r#"{"id":"","name":"","kind":"TEXT","value":""}"#,
                1,
            ),
        ),
        (
            "con 1 contraseña antigua",
            lista("passwordHistory", r#"{"password":"","changedAt":1}"#, 1),
        ),
        ("con notas", format!(r#","notes":"{}""#, "x".repeat(60_000))),
    ];
    for (nombre, mas) in formas {
        let mut json = String::with_capacity(TOPE);
        json.push_str(r#"{"entries":["#);
        let mut cuantas = 0u32;
        loop {
            // Sin repetir y lo más cortos que se puede: tres letras de 85.
            let id: String = [cuantas / 85 / 85, cuantas / 85 % 85, cuantas % 85]
                .map(|c| char::from(b'(' + u8::try_from(c).expect("cabe")))
                .iter()
                .map(|&c| if c == '\\' { '!' } else { c })
                .collect();
            let una = ficha(&id, &mas);
            if json.len() + una.len() + 3 > TOPE {
                break;
            }
            if cuantas > 0 {
                json.push(',');
            }
            json.push_str(&una);
            cuantas += 1;
        }
        json.push_str("]}");
        let contado = boveda::forma::contar(json.as_bytes());
        let (leido, pico) = reservas::pico(|| boveda::json_leer::leer_datos(json.as_bytes(), 4));
        let leidas = leido.expect("se lee").orden.len();
        println!("{nombre}: {cuantas} entradas, {pico} bytes a la vez, {contado:?} contados");
        assert_eq!(leidas, cuantas as usize);
        assert!(pico <= 262 << 20 && pico as u64 <= contado.expect("se acepta"));
    }
}
