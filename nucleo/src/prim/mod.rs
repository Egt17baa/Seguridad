// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Las primitivas del núcleo (3.0, parte 1): solo componen las de `RustCrypto` (DC-3), nunca una propia.
//! Twofish es la copia de su crate con tablas (`terceros/twofish-tablas`, la única excepción).

use crate::error::Codigo;

pub(crate) mod aead;
pub(crate) mod autoprueba;
pub(crate) mod contrasena;
pub(crate) mod kdf;
pub(crate) mod resumen;

/// Reserva sitio para exactamente `n` elementos más en `v`, sin abortar si no cabe (§7.2, R-12): un `Vec` normal que
/// no cabe aborta el proceso, y esto da [`Codigo::SinMemoria`], que Kotlin convierte en `OutOfMemoryError` fuera de
/// una derivación. Toda reserva de una primitiva cuyo tamaño dependa de la entrada pasa por aquí.
pub(crate) fn reservar<T>(v: &mut Vec<T>, n: usize) -> Result<(), Codigo> {
    #[cfg(any(test, feature = "test-rng"))]
    if fallos::toca_fallar() {
        return Err(Codigo::SinMemoria);
    }
    v.try_reserve_exact(n).map_err(|_| Codigo::SinMemoria)
}

/// Solo en los tests (`test-rng`, nunca en la `.so` de *release*): hace fallar **una** reserva de [`reservar`] en
/// **este hilo**, la número `n` contando desde la siguiente (`NucleoNativo.probarReservaFalla`; Ruling del controlador
/// en la ronda de menores de la 1.3). Es por hilo para que los tests de Rust, que corren en paralelo, no se estorben;
/// una llamada JNI corre en el hilo de Java que la hace.
#[cfg(any(test, feature = "test-rng"))]
pub(crate) mod fallos {
    use core::cell::Cell;

    thread_local! {
        /// Cuántas reservas faltan para la que falla (contándola); 0 es ninguna.
        static CUENTA_ATRAS: Cell<u32> = const { Cell::new(0) };
        /// Cuántas faltan para la que, antes de hacerse, corre una función; 0 es ninguna.
        static AL_RESERVAR: Cell<(u32, fn())> = const { Cell::new((0, nada)) };
    }

    fn nada() {}

    /// Antes de la reserva número `n` de este hilo, contando desde la siguiente, corre `f`, que no reserva; 0 lo apaga. Da las que le
    /// faltaban a la de antes: 0 si ya corrió, o si no había.
    #[cfg(feature = "test-rng")]
    pub(crate) fn al_reservar(n: u32, f: fn()) -> u32 {
        AL_RESERVAR.replace((n, f)).0
    }

    /// La reserva número `n` de este hilo, contando desde la siguiente, falla; las anteriores y las posteriores salen
    /// bien, y 0 lo apaga. Si esa reserva no llega a hacerse, la cuenta sigue para las llamadas siguientes del hilo:
    /// quien la pone la apaga después con 0.
    pub(crate) fn fallar_la(n: u32) {
        CUENTA_ATRAS.set(n);
    }

    /// Si la reserva que se va a hacer es la que debe fallar; avanza la cuenta atrás.
    pub(crate) fn toca_fallar() -> bool {
        if let (n @ 1.., f) = AL_RESERVAR.get() {
            AL_RESERVAR.set((n - 1, f));
            if n == 1 {
                f();
            }
        }
        match CUENTA_ATRAS.get() {
            0 => false,
            1 => {
                CUENTA_ATRAS.set(0);
                true
            }
            n => {
                CUENTA_ATRAS.set(n - 1);
                false
            }
        }
    }
}

/// Hex (los espacios se saltan) a bytes; solo para los vectores de los tests.
#[cfg(test)]
pub(crate) fn hex(texto: &str) -> Vec<u8> {
    fn nibble(c: u8) -> u8 {
        match c {
            b'0'..=b'9' => c - b'0',
            b'a'..=b'f' => c - b'a' + 10,
            b'A'..=b'F' => c - b'A' + 10,
            _ => unreachable!("no es hex"),
        }
    }
    let b: Vec<u8> = texto.bytes().filter(|c| !c.is_ascii_whitespace()).collect();
    assert_eq!(b.len() % 2, 0);
    b.chunks(2)
        .map(|p| (nibble(p[0]) << 4) | nibble(p[1]))
        .collect()
}

#[cfg(test)]
mod tests {
    use super::{fallos, reservar};
    use crate::error::Codigo;

    #[test]
    fn una_reserva_que_no_cabe_es_sin_memoria() {
        let mut v: Vec<u8> = Vec::new();
        assert_eq!(reservar(&mut v, usize::MAX), Err(Codigo::SinMemoria));
        assert_eq!(reservar(&mut v, 16), Ok(()));
        assert!(v.capacity() >= 16);
    }

    /// Ruling del controlador (ronda de menores de la 1.3): `fallar_la(n)` hace fallar solo la reserva número `n`,
    /// contando desde la siguiente; las anteriores y las posteriores salen bien, y 0 lo apaga.
    #[test]
    fn falla_solo_la_reserva_pedida() {
        let mut v: Vec<u8> = Vec::new();
        fallos::fallar_la(2);
        assert_eq!(reservar(&mut v, 1), Ok(()));
        assert_eq!(reservar(&mut v, 1), Err(Codigo::SinMemoria));
        assert_eq!(reservar(&mut v, 1), Ok(()));
        fallos::fallar_la(1);
        assert_eq!(reservar(&mut v, 1), Err(Codigo::SinMemoria));
        assert_eq!(reservar(&mut v, 1), Ok(()));
        fallos::fallar_la(3);
        fallos::fallar_la(0);
        for _ in 0..4 {
            assert_eq!(reservar(&mut v, 1), Ok(()));
        }
    }
}
