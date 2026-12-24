// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El registro del canario (feature `canario`), en su propio binario de tests: el
//! registro guarda los últimos 65 536 bloques de todo el proceso, y otros tests
//! en paralelo podrían echar el bloque antes de mirarlo (code-review de la parte 0).
//! Este binario solo tiene un test, así que nada más reserva mientras corre.
//! También lo que atribuye el anillo (tarea 3.4 de la parte 3): de quién es una dirección, que el contador no satura y que cada
//! paso empieza de cero.

#[cfg(feature = "canario")]
#[test]
fn registro_ve_el_bloque() {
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

    use clavero_nucleo::asignador::{dueno_canario, paso_canario, sucesos_canario};
    let v = vec![7u8; 12_345];
    let dentro = v.as_ptr() as usize + 12_344;
    assert_eq!(dueno_canario(dentro), Some(true));
    assert_ne!(dueno_canario(dentro + 1), Some(true), "acaba donde acaba");
    drop(v);
    assert_eq!(dueno_canario(dentro), Some(false), "soltado");
    let antes = sucesos_canario();
    for _ in 0..70_000 {
        drop(std::hint::black_box(Vec::<u8>::with_capacity(16)));
    }
    assert!(
        sucesos_canario() - antes >= 140_000,
        "el contador pasa del tamaño del anillo"
    );
    assert_eq!(dueno_canario(dentro), None, "ya no cabe en el anillo");
    let v: Vec<u8> = Vec::with_capacity(99);
    paso_canario();
    assert_eq!(dueno_canario(v.as_ptr() as usize), None, "otro paso");
}
