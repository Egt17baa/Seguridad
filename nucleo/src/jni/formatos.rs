// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Las entradas de `SG1:` y `.sgenc` (tareas 2.4 y 2.5), las de `NucleoFormatos` en Kotlin.
//!
//! Cada una pasa por `super::entrada`, y un secreto entra y sale como dice `mod.rs`.

use jni::NativeMethod;

/// Los métodos de `NucleoFormatos`, que [`super::registrar`] registra.
pub(super) fn metodos_formatos() -> Vec<NativeMethod<'static>> {
    Vec::new()
}
