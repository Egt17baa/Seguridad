// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Marcadores de las *features* de prueba (I-1).
//!
//! Con `test-rng`, `canario`, `prueba-abort` o `prueba-campo`, la `.so` lleva estas cadenas; la CI
//! (`scripts/nucleo/comprobar-so.sh`) falla si aparece alguna en la `.so` de
//! *release*. `#[used]` impide que el enlazador las quite.

/// Está en la `.so` solo si se compiló con `test-rng`.
#[cfg(feature = "test-rng")]
#[used]
pub static TEST_RNG: [u8; 24] = *b"CLAVERO_FEATURE_TEST_RNG";

/// Está en la `.so` solo si se compiló con `canario`.
#[cfg(feature = "canario")]
#[used]
pub static CANARIO: [u8; 23] = *b"CLAVERO_FEATURE_CANARIO";

/// Está en la `.so` solo si se compiló con `prueba-abort` (la variante
/// `pruebaAbort` de la app, tarea 1.6 de la parte 1).
#[cfg(feature = "prueba-abort")]
#[used]
pub static PRUEBA_ABORT: [u8; 28] = *b"CLAVERO_FEATURE_PRUEBA_ABORT";

/// Está en la `.so` solo si se compiló con `prueba-campo` (la variante
/// `pruebaCampo` de la app, parte 0 bis de la 3.0).
#[cfg(feature = "prueba-campo")]
#[used]
pub static PRUEBA_CAMPO: [u8; 28] = *b"CLAVERO_FEATURE_PRUEBA_CAMPO";
