// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El registro del canario (feature `canario`), en su propio binario de tests: el
//! registro guarda los últimos 65 536 bloques de todo el proceso, y otros tests
//! en paralelo podrían echar el bloque antes de mirarlo (code-review de la parte 0).
//! Este binario solo tiene un test, así que nada más reserva mientras corre.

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
}
