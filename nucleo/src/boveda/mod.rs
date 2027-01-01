// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! La bóveda descifrada (3.0, parte 3): sus tipos y su JSON, el de `vault/Vault.kt` y `vault/VaultData.kt` de `v2.1.2`.
//!
//! El JSON es dato hostil: el de una copia lo escribe quien la hace. Se lee sin recursión y toda reserva que depende de él
//! pasa por [`reservar`].
#![cfg_attr(
    not(test),
    expect(
        dead_code,
        reason = "los cambios que faltan llegan al puente con las tareas 3.17 y 3.19"
    )
)]

use crate::error::Codigo;
use crate::prim::reservar;

pub(crate) mod cambios;
pub(crate) mod forma;
pub(crate) mod historial;
pub(crate) mod json_escribir;
pub(crate) mod json_leer;
pub(crate) mod limites;
pub(crate) mod modelo;
pub(crate) mod sesion;
pub(crate) mod texto;

/// `Vec::push` sin abortar si no hay memoria. Al llenarse, el sitio se dobla.
pub(crate) fn poner<T>(v: &mut Vec<T>, valor: T) -> Result<(), Codigo> {
    if v.len() == v.capacity() {
        reservar(v, v.len().max(4))?;
    }
    v.push(valor);
    Ok(())
}
