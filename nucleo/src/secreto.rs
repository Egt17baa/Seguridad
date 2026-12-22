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

pub(crate) const fn es_alta(u: u16) -> bool {
    matches!(u, 0xD800..=0xDBFF)
}

pub(crate) const fn es_baja(u: u16) -> bool {
    matches!(u, 0xDC00..=0xDFFF)
}

/// Copia `viejo` al final de `nuevo` (que ya tiene sitio) y pone a cero todo
/// el bloque de `viejo`, también la capacidad sin usar, dejándolo vacío.
fn mover_y_borrar(viejo: &mut Vec<u16>, nuevo: &mut Vec<u16>) {
    debug_assert!(nuevo.capacity() - nuevo.len() >= viejo.len());
    nuevo.extend_from_slice(viejo);
    viejo.zeroize();
}

/// Lo que necesita el campo propio (3.0, parte 0 bis). Va detrás de todo el
/// código publicado para que, sin la *feature*, ninguna línea de ese código
/// cambie de sitio y la `.so` salga igual.
#[cfg(feature = "prueba-campo")]
impl BufferUtf16 {
    /// Pone `unidades` en lugar de las `quitar` últimas. Lo quitado queda a
    /// cero, y al crecer no se copia al bloque nuevo.
    ///
    /// Los bloques son potencias de dos: para un largo que no pasa de una
    /// potencia de dos, el bloque tampoco pasa de ella.
    ///
    /// # Errors
    ///
    /// [`Codigo::ArgumentoInvalido`] si no hay tantas unidades que quitar y
    /// [`Codigo::SinMemoria`] si no se puede reservar el bloque nuevo. El
    /// búfer queda como estaba: se reserva antes de tocar nada.
    pub fn sustituir_final(&mut self, quitar: usize, unidades: &[u16]) -> Result<(), Codigo> {
        let queda = self
            .0
            .len()
            .checked_sub(quitar)
            .ok_or(Codigo::ArgumentoInvalido)?;
        let necesita = queda
            .checked_add(unidades.len())
            .ok_or(Codigo::SinMemoria)?;
        let mut nuevo: Vec<u16> = Vec::new();
        let crece = necesita > self.0.capacity();
        if crece {
            let capacidad = necesita
                .checked_next_power_of_two()
                .ok_or(Codigo::SinMemoria)?
                .max(16);
            nuevo
                .try_reserve_exact(capacidad)
                .map_err(|_| Codigo::SinMemoria)?;
        }
        self.0[queda..].zeroize();
        self.0.truncate(queda);
        if crece {
            mover_y_borrar(&mut self.0, &mut nuevo);
            // El viejo ya está a cero, como en `anadir`.
            *self.0 = nuevo;
        }
        self.0.extend_from_slice(unidades);
        Ok(())
    }

    /// Quita las `n` unidades anteriores a las `cola` últimas y junta la cola
    /// con lo que queda. Si hay menos de `n`, quita las que haya. Lo que sobra
    /// al final queda a cero.
    pub fn quitar_antes_de_la_cola(&mut self, cola: usize, n: usize) {
        let hasta = self.0.len().saturating_sub(cola);
        let desde = hasta.saturating_sub(n);
        let queda = self.0.len() - (hasta - desde);
        self.0.copy_within(hasta.., desde);
        self.0[queda..].zeroize();
        self.0.truncate(queda);
    }
}

#[cfg(test)]
mod tests {
    use super::{BufferUtf16, Secreto};
    #[cfg(feature = "prueba-campo")]
    use crate::error::Codigo;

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

    /// Las unidades del bloque hasta `hasta`, también las de detrás del final.
    /// `hasta` no puede pasar de lo que el búfer ha llegado a tener escrito en
    /// ese mismo bloque.
    #[cfg(feature = "prueba-campo")]
    fn bloque(b: &BufferUtf16, hasta: usize) -> Vec<u16> {
        assert!(hasta <= b.0.capacity());
        // SAFETY: el puntero es el del propio `Vec`, `hasta` cabe en su
        // capacidad y, por el contrato de arriba, esas unidades se escribieron
        // antes en este bloque, así que están inicializadas. Nadie lo cambia
        // mientras vive `b`.
        unsafe { core::slice::from_raw_parts(b.0.as_ptr(), hasta) }.to_vec()
    }

    #[cfg(feature = "prueba-campo")]
    #[test]
    fn sustituir_final_borra_lo_que_quita() {
        let mut b = BufferUtf16::nuevo();
        b.anadir(&[1, 2, 3, 4, 5, 6]).unwrap();
        b.sustituir_final(4, &[7]).unwrap();
        assert_eq!(b.unidades(), [1, 2, 7]);
        assert_eq!(bloque(&b, 6), [1, 2, 7, 0, 0, 0]);
        // Sin quitar nada, añade; quitándolo todo, lo deja vacío y a cero.
        b.sustituir_final(0, &[8]).unwrap();
        assert_eq!(b.unidades(), [1, 2, 7, 8]);
        b.sustituir_final(4, &[]).unwrap();
        assert!(b.is_empty());
        assert_eq!(bloque(&b, 6), [0; 6]);
    }

    #[cfg(feature = "prueba-campo")]
    #[test]
    fn sustituir_final_al_crecer_conserva_lo_de_antes() {
        let mut b = BufferUtf16::nuevo();
        b.anadir(&[9; 16]).unwrap();
        b.sustituir_final(6, &[5; 20]).unwrap();
        assert_eq!(b.unidades(), [&[9u16; 10][..], &[5; 20]].concat());
    }

    /// El campo tiene un tope de 4 096 unidades (`campo::TOPE`) y ningún bloque
    /// puede pasar de él (plan de la 0 bis, sección 5, I-2).
    #[cfg(feature = "prueba-campo")]
    #[test]
    fn sustituir_final_no_reserva_mas_del_tope() {
        let mut b = BufferUtf16::nuevo();
        b.sustituir_final(0, &[1; 3000]).unwrap();
        b.sustituir_final(0, &[2]).unwrap();
        assert!(b.0.capacity() <= 4096, "{}", b.0.capacity());
        b.sustituir_final(0, &[3; 1095]).unwrap();
        assert_eq!((b.len(), b.0.capacity()), (4096, 4096));
    }

    #[cfg(feature = "prueba-campo")]
    #[test]
    fn sustituir_final_que_falla_no_cambia_nada() {
        let mut b = BufferUtf16::nuevo();
        b.anadir(&[1, 2, 3]).unwrap();
        assert_eq!(b.sustituir_final(4, &[7]), Err(Codigo::ArgumentoInvalido));
        assert_eq!(b.unidades(), [1, 2, 3]);
    }

    #[cfg(feature = "prueba-campo")]
    #[test]
    fn quitar_antes_de_la_cola_borra_el_hueco() {
        let mut b = BufferUtf16::nuevo();
        b.anadir(&[1, 2, 3, 4, 5, 6]).unwrap();
        b.quitar_antes_de_la_cola(1, 2);
        assert_eq!(b.unidades(), [1, 2, 3, 6]);
        assert_eq!(bloque(&b, 6), [1, 2, 3, 6, 0, 0]);
        // Más de lo que hay: solo lo anterior a la cola. Una cola más larga que el texto no deja nada que quitar.
        b.quitar_antes_de_la_cola(9, 1);
        assert_eq!(b.unidades(), [1, 2, 3, 6]);
        b.quitar_antes_de_la_cola(1, usize::MAX);
        assert_eq!(b.unidades(), [6]);
        assert_eq!(bloque(&b, 6), [6, 0, 0, 0, 0, 0]);
    }
}
