// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Los bytes aleatorios del núcleo (3.0, parte 3): los del sistema operativo, que en Android pide `getrandom` a su núcleo.
#![cfg_attr(
    not(any(test, feature = "test-rng", feature = "prueba-abort")),
    expect(
        dead_code,
        reason = "lo usa la sesión, que el puente no llama hasta la tarea 3.12"
    )
)]

use crate::error::Codigo;

/// Llena `b` de bytes aleatorios. Si el sistema no los da, es [`Codigo::Interno`] y `b` no vale: nunca se sigue con ceros ni
/// con lo que hubiera.
///
/// En los tests y con `test-rng` (nunca en la `.so` de *release*), los de [`inyectado`] si se han puesto.
pub(crate) fn llenar(b: &mut [u8]) -> Result<(), Codigo> {
    #[cfg(any(test, feature = "test-rng"))]
    if let Some(r) = inyectado::llenar(b) {
        return r;
    }
    llenar_de(b, getrandom::fill)
}

fn llenar_de<E>(
    b: &mut [u8],
    fuente: impl FnOnce(&mut [u8]) -> Result<(), E>,
) -> Result<(), Codigo> {
    fuente(b).map_err(|_| Codigo::Interno)
}

/// El generador de los tests: unos bytes puestos de antemano, para comparar con lo que escribe la v2.1.2 con los mismos. Es de
/// cada hilo, como [`crate::prim::fallos`].
#[cfg(any(test, feature = "test-rng"))]
pub(crate) mod inyectado {
    use core::cell::RefCell;

    use crate::error::Codigo;

    thread_local! {
        static BYTES: RefCell<Option<Vec<u8>>> = const { RefCell::new(None) };
    }

    /// Los que darán las llamadas siguientes de este hilo, en orden; `None` vuelve a los del sistema.
    pub(crate) fn poner(bytes: Option<Vec<u8>>) {
        BYTES.set(bytes);
    }

    /// `None` si no hay nada puesto. Si no quedan bastantes, falla: nunca los completa con los del sistema.
    pub(super) fn llenar(b: &mut [u8]) -> Option<Result<(), Codigo>> {
        BYTES.with_borrow_mut(|bytes| {
            let bytes = bytes.as_mut()?;
            let n = b.len();
            if bytes.len() < n {
                return Some(Err(Codigo::Interno));
            }
            for (sitio, byte) in b.iter_mut().zip(bytes.drain(..n)) {
                *sitio = byte;
            }
            Some(Ok(()))
        })
    }
}

#[cfg(test)]
mod tests {
    use super::{inyectado, llenar, llenar_de};
    use crate::error::Codigo;

    #[test]
    fn el_azar_del_sistema() {
        let (mut uno, mut otro) = ([0u8; 32], [0u8; 32]);
        assert_eq!((llenar(&mut uno), llenar(&mut otro)), (Ok(()), Ok(())));
        assert!(uno != otro && uno != [0; 32] && otro != [0; 32]);
        assert_eq!(llenar(&mut []), Ok(()));
    }

    /// Que el sistema falle, también a medias, es un error: quien llama no llega a usar esos bytes.
    #[test]
    fn el_azar_que_falla_no_da_ceros() {
        let mut b = [0u8; 32];
        let falla = |_: &mut [u8]| Err(getrandom::Error::UNEXPECTED);
        assert_eq!(llenar_de(&mut b, falla), Err(Codigo::Interno));
        let a_medias = |b: &mut [u8]| {
            b[..16].fill(7);
            Err(getrandom::Error::UNSUPPORTED)
        };
        assert_eq!(llenar_de(&mut b, a_medias), Err(Codigo::Interno));
    }

    #[test]
    fn el_azar_inyectado() {
        inyectado::poner(Some(vec![1, 2, 3, 4, 5]));
        let (mut dos, mut cuatro) = ([0u8; 2], [0u8; 4]);
        assert_eq!((llenar(&mut dos), dos), (Ok(()), [1, 2]));
        // Quedan tres.
        assert_eq!(llenar(&mut cuatro), Err(Codigo::Interno));
        assert_eq!(llenar(&mut cuatro[..3]), Ok(()));
        assert_eq!(
            (cuatro, llenar(&mut dos)),
            ([3, 4, 5, 0], Err(Codigo::Interno))
        );
        inyectado::poner(None);
        assert_eq!(llenar(&mut dos), Ok(()));
    }
}
