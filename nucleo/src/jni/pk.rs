// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Las entradas de las identidades, los mensajes, las firmas y las tarjetas (desde la tarea 2.8), las de `NucleoPk` en Kotlin.
//!
//! Cada una pasa por `super::entrada`, y un secreto entra y sale como dice `mod.rs`.

use jni::NativeMethod;

/// Los métodos de `NucleoPk`, que [`super::registrar`] registra.
pub(super) fn metodos_pk() -> Vec<NativeMethod<'static>> {
    Vec::new()
}
