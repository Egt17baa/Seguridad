// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Las entradas de la bóveda y sus copias (tarea 2.6), las de `NucleoBoveda` en Kotlin.
//!
//! Cada una pasa por `super::entrada`, y un secreto entra y sale como dice `mod.rs`.

use jni::NativeMethod;

/// Los métodos de `NucleoBoveda`, que [`super::registrar`] registra.
pub(super) fn metodos_boveda() -> Vec<NativeMethod<'static>> {
    Vec::new()
}
