// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El registro del canario (feature `canario`), en su propio binario de tests: el
//! registro guarda los últimos 1 048 576 sucesos de todo el proceso, y otros tests
//! en paralelo podrían echar el bloque antes de mirarlo (code-review de la parte 0).
//! Este binario solo tiene un test, así que nada más reserva mientras corre.
//! También lo que atribuye el anillo (tarea 3.4 de la parte 3): de quién es una dirección, y que cada paso empieza su cuenta de cero
//! sin olvidar los bloques.

#[cfg(feature = "canario")]
#[test]
fn registro_ve_el_bloque() {
    use clavero_nucleo::asignador::{
        desbordado_canario, dueno_canario, paso_canario, sucesos_canario,
    };

    let v: Vec<u8> = Vec::with_capacity(12_345);
    let p = v.as_ptr();
    assert!(
        clavero_nucleo::asignador::bloques_canario().any(|(q, n)| q == p && n == 12_345),
        "el registro del canario ve el bloque"
    );
    drop(v);
    assert!(
        clavero_nucleo::asignador::bloques_canario().any(|(q, n)| q == p && n == 12_345),
        "y lo sigue viendo liberado"
    );

    let v = vec![7u8; 12_345];
    let dentro = v.as_ptr() as usize + 12_344;
    assert_eq!(dueno_canario(dentro), Some(true));
    assert_ne!(dueno_canario(dentro + 1), Some(true), "acaba donde acaba");
    drop(v);
    assert_eq!(dueno_canario(dentro), Some(false), "soltado");

    // Un paso nuevo reinicia la cuenta y nada más (R68-9 del director). Hasta esa decisión vaciaba el anillo, y este test pedía
    // `None`: un bloque reservado al abrir la bóveda y vivo tras bloquearla salía como de fuera del núcleo.
    let viva = vec![9u8; 99];
    let suya = viva.as_ptr() as usize;
    assert!(sucesos_canario() > 2);
    paso_canario();
    assert_eq!(sucesos_canario(), 0, "la cuenta, de cero");
    assert_eq!(
        dueno_canario(suya),
        Some(true),
        "de un paso anterior y viva"
    );
    assert_eq!(dueno_canario(dentro), Some(false), "y la soltada, soltada");
    drop(viva);
    assert_eq!(dueno_canario(suya), Some(false));
    assert_eq!(sucesos_canario(), 1);

    // Cabe el recorrido entero, y con él lo que se soltó al principio.
    let muchas = || {
        for _ in 0..400_000 {
            drop(std::hint::black_box(Vec::<u8>::with_capacity(16)));
        }
    };
    muchas();
    assert!(!desbordado_canario());
    assert_eq!(dueno_canario(dentro), Some(false), "aún cabe");
    muchas();
    assert!(
        sucesos_canario() >= 1_600_000,
        "el contador pasa del tamaño del anillo"
    );
    assert!(desbordado_canario(), "y se dice");
    assert_eq!(dueno_canario(dentro), None, "ya no cabe en el anillo");
    paso_canario();
    assert!(desbordado_canario(), "otro paso no lo arregla");
}
