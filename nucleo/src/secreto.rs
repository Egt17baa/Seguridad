// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Secretos que se ponen a cero al soltarse.
//!
//! [`Secreto`] envuelve cualquier valor que se pueda poner a cero y no
//! implementa `Debug`, `Display`, `Clone` ni `Serialize`: un secreto no se
//! imprime ni se copia sin querer. [`BufferUtf16`] guarda lo que se escribe en
//! un campo propio (unidades UTF-16, nunca un `String`).

use zeroize::{Zeroize, ZeroizeOnDrop, Zeroizing};

use crate::error::Codigo;

/// Un secreto que se pone a cero al soltarse.
pub struct Secreto<T: Zeroize>(T);

impl<T: Zeroize> Secreto<T> {
    /// Envuelve un valor.
    pub const fn new(valor: T) -> Self {
        Self(valor)
    }

    /// El valor, para leerlo.
    pub const fn exponer(&self) -> &T {
        &self.0
    }

    /// El valor, para cambiarlo.
    ///
    /// Lo que se saque de aquí por valor (`mem::take`, `mem::replace`…) ya no
    /// es de este `Secreto` y no se pone a cero al soltarlo: hay que dejarlo
    /// en otro `Secreto` o borrarlo a mano.
    pub const fn exponer_mut(&mut self) -> &mut T {
        &mut self.0
    }
}

impl<T: Zeroize> Drop for Secreto<T> {
    fn drop(&mut self) {
        self.0.zeroize();
    }
}

impl<T: Zeroize> ZeroizeOnDrop for Secreto<T> {}

/// Lo que se escribe en un campo propio, en unidades UTF-16.
///
/// Al crecer no deja copias: reserva un bloque nuevo, copia y pone a cero el
/// viejo antes de soltarlo (no usa `realloc`, que podría dejar el viejo
/// intacto).
pub struct BufferUtf16(Zeroizing<Vec<u16>>);

impl BufferUtf16 {
    /// Un búfer vacío.
    #[must_use]
    pub fn nuevo() -> Self {
        Self(Zeroizing::new(Vec::new()))
    }

    /// Añade unidades al final. Da [`Codigo::SinMemoria`] si no hay memoria.
    ///
    /// # Errors
    ///
    /// [`Codigo::SinMemoria`] si no se puede reservar el bloque nuevo; el
    /// búfer queda como estaba.
    pub fn anadir(&mut self, unidades: &[u16]) -> Result<(), Codigo> {
        let necesita = self
            .0
            .len()
            .checked_add(unidades.len())
            .ok_or(Codigo::SinMemoria)?;
        if necesita > self.0.capacity() {
            let capacidad = necesita.max(self.0.capacity().saturating_mul(2)).max(16);
            let mut nuevo: Vec<u16> = Vec::new();
            nuevo
                .try_reserve_exact(capacidad)
                .map_err(|_| Codigo::SinMemoria)?;
            mover_y_borrar(&mut self.0, &mut nuevo);
            // El viejo ya está a cero; `Zeroizing` vuelve a ponerlo a cero al soltarse.
            *self.0 = nuevo;
        }
        self.0.extend_from_slice(unidades);
        Ok(())
    }

    /// Quita la última unidad, o el último par sustituto completo.
    pub fn borrar_ultimo(&mut self) {
        let n = self.0.len();
        if n == 0 {
            return;
        }
        let quitar = if n >= 2 && es_baja(self.0[n - 1]) && es_alta(self.0[n - 2]) {
            2
        } else {
            1
        };
        self.0[n - quitar..].zeroize();
        self.0.truncate(n - quitar);
    }

    /// Lo pone todo a cero y lo deja vacío (conserva el bloque).
    pub fn vaciar(&mut self) {
        self.0.zeroize();
    }

    /// Cuántas unidades UTF-16 tiene.
    #[must_use]
    pub fn len(&self) -> usize {
        self.0.len()
    }

    /// Si está vacío.
    #[must_use]
    pub fn is_empty(&self) -> bool {
        self.0.is_empty()
    }

    /// Las unidades, para leerlas.
    #[must_use]
    pub fn unidades(&self) -> &[u16] {
        &self.0
    }
}

const fn es_alta(u: u16) -> bool {
    matches!(u, 0xD800..=0xDBFF)
}

const fn es_baja(u: u16) -> bool {
    matches!(u, 0xDC00..=0xDFFF)
}

/// Copia `viejo` al final de `nuevo` (que ya tiene sitio) y pone a cero todo
/// el bloque de `viejo`, también la capacidad sin usar, dejándolo vacío.
fn mover_y_borrar(viejo: &mut Vec<u16>, nuevo: &mut Vec<u16>) {
    debug_assert!(nuevo.capacity() - nuevo.len() >= viejo.len());
    nuevo.extend_from_slice(viejo);
    viejo.zeroize();
}

#[cfg(test)]
mod tests {
    use super::{BufferUtf16, Secreto};

    static_assertions::assert_not_impl_any!(Secreto<Vec<u8>>: core::fmt::Debug, core::fmt::Display, Clone);

    #[test]
    fn buffer_anade_y_borra_pares() {
        let mut b = BufferUtf16::nuevo();
        b.anadir(&[0x61]).unwrap();
        b.anadir(&[0xD83D, 0xDE00]).unwrap();
        assert_eq!(b.len(), 3);
        b.borrar_ultimo();
        assert_eq!(b.unidades(), &[0x61]);
    }

    #[test]
    fn buffer_borra_sustituto_suelto() {
        let mut b = BufferUtf16::nuevo();
        b.anadir(&[0xD83D]).unwrap();
        b.borrar_ultimo();
        assert!(b.is_empty());
    }

    #[test]
    fn buffer_al_crecer_borra_el_viejo() {
        let mut viejo: Vec<u16> = Vec::with_capacity(8);
        viejo.extend_from_slice(&[0xAAAA; 5]);
        let cap = viejo.capacity();
        let mut nuevo: Vec<u16> = Vec::with_capacity(32);
        super::mover_y_borrar(&mut viejo, &mut nuevo);
        assert_eq!(nuevo, [0xAAAA; 5]);
        assert_eq!(viejo, [0u16; 0]);
        // SAFETY: `zeroize` escribió ceros en toda la capacidad, así que está
        // inicializada; el puntero y la capacidad son los del propio `Vec`.
        let bloque = unsafe { core::slice::from_raw_parts(viejo.as_ptr(), cap) };
        assert!(
            bloque.iter().all(|&u| u == 0),
            "el bloque viejo queda a cero"
        );
    }

    #[test]
    fn buffer_crece_mucho() {
        let mut b = BufferUtf16::nuevo();
        for i in 0..1000u16 {
            b.anadir(&[i]).unwrap();
        }
        assert_eq!(b.len(), 1000);
        assert_eq!(b.unidades()[999], 999);
        b.vaciar();
        assert!(b.is_empty());
    }

    #[test]
    fn secreto_no_es_debug() {
        let s = Secreto::new(vec![1u8, 2, 3]);
        assert_eq!(s.exponer(), &[1, 2, 3]);
    }
}
