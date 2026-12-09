//! Las primitivas del núcleo (3.0, parte 1): solo componen las de `RustCrypto` (DC-3), nunca una propia.

use crate::error::Codigo;

pub(crate) mod contrasena;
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

/// Solo en los tests (`test-rng`, nunca en la `.so` de *release*): hace fallar las reservas siguientes de [`reservar`]
/// en **este hilo** (`NucleoNativo.probarReservaFalla`). Es por hilo para que los tests de Rust, que corren en paralelo,
/// no se estorben; una llamada JNI corre en el hilo de Java que la hace.
#[cfg(any(test, feature = "test-rng"))]
pub(crate) mod fallos {
    use core::cell::Cell;

    thread_local! {
        static PENDIENTES: Cell<u32> = const { Cell::new(0) };
    }

    /// Las `veces` reservas siguientes de este hilo fallan (0 lo apaga).
    pub(crate) fn fallar_las_siguientes(veces: u32) {
        PENDIENTES.set(veces);
    }

    /// Si la reserva que se va a hacer debe fallar; gasta una de las pendientes.
    pub(super) fn toca_fallar() -> bool {
        let n = PENDIENTES.get();
        if n == 0 {
            false
        } else {
            PENDIENTES.set(n - 1);
            true
        }
    }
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

    #[test]
    fn las_reservas_de_prueba_fallan_las_veces_pedidas() {
        let mut v: Vec<u8> = Vec::new();
        fallos::fallar_las_siguientes(2);
        assert_eq!(reservar(&mut v, 1), Err(Codigo::SinMemoria));
        assert_eq!(reservar(&mut v, 1), Err(Codigo::SinMemoria));
        assert_eq!(reservar(&mut v, 1), Ok(()));
    }
}
