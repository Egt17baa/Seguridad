// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El asignador que pone a cero (M-7).
//!
//! Envuelve otro asignador (en la `.so`, `System`): antes de liberar un bloque
//! lo pone a cero, y `realloc` nunca delega en el de dentro (que podría mover
//! el bloque y dejar el viejo intacto): reserva uno nuevo, copia y libera el
//! viejo, que así también se pone a cero.
//!
//! Lo que no cubre: la pila, los registros y la memoria que no pasa por aquí
//! (la de la JVM, la del sistema). Eso lo dicen J-1 a J-9 del diseño.

use core::alloc::{GlobalAlloc, Layout};
use core::mem::MaybeUninit;

use zeroize::Zeroize;

/// Un asignador que pone a cero cada bloque al liberarlo.
pub struct AsignadorQueBorra<A: GlobalAlloc>(A);

impl<A: GlobalAlloc> AsignadorQueBorra<A> {
    /// Envuelve el asignador `interior`.
    pub const fn sobre(interior: A) -> Self {
        Self(interior)
    }
}

/// Pone a cero `size` bytes desde `ptr`, sin que el compilador lo quite.
///
/// # Safety
///
/// `ptr` apunta a un bloque vivo de al menos `size` bytes escribibles.
unsafe fn poner_a_cero(ptr: *mut u8, size: usize) {
    // SAFETY: lo garantiza el llamante; `MaybeUninit<u8>` admite bytes sin
    // iniciar, así que no se crea ninguna referencia a memoria inválida.
    let bloque = unsafe { core::slice::from_raw_parts_mut(ptr.cast::<MaybeUninit<u8>>(), size) };
    // `zeroize` escribe con una barrera que el optimizador no puede quitar.
    bloque.zeroize();
    #[cfg(any(test, feature = "test-rng"))]
    cuenta::borrar(size);
}

// SAFETY: cumple el contrato de `GlobalAlloc` delegando en `A` para reservar y
// liberar; `realloc` reserva con `alloc` y libera con `dealloc` (de este mismo
// asignador), así que todos los bloques salen y vuelven a `A` con su layout.
unsafe impl<A: GlobalAlloc> GlobalAlloc for AsignadorQueBorra<A> {
    unsafe fn alloc(&self, layout: Layout) -> *mut u8 {
        #[cfg(test)]
        pruebas::contar();
        #[cfg(test)]
        if pruebas::toca_fallar() {
            return core::ptr::null_mut();
        }
        // SAFETY: mismo contrato que el llamante.
        let p = unsafe { self.0.alloc(layout) };
        #[cfg(test)]
        pruebas::reservado(p, layout.size());
        #[cfg(feature = "canario")]
        canario::apuntar(p, layout.size(), canario::Suceso::Reserva);
        p
    }

    unsafe fn alloc_zeroed(&self, layout: Layout) -> *mut u8 {
        #[cfg(test)]
        pruebas::contar();
        #[cfg(test)]
        if pruebas::toca_la_pedida() {
            return core::ptr::null_mut();
        }
        // SAFETY: mismo contrato que el llamante.
        let p = unsafe { self.0.alloc_zeroed(layout) };
        #[cfg(test)]
        pruebas::reservado(p, layout.size());
        #[cfg(feature = "canario")]
        canario::apuntar(p, layout.size(), canario::Suceso::Reserva);
        p
    }

    unsafe fn dealloc(&self, ptr: *mut u8, layout: Layout) {
        // SAFETY: `ptr` es un bloque vivo de este asignador con `layout`.
        unsafe { poner_a_cero(ptr, layout.size()) };
        // Antes de soltarlo: después, otro hilo podría recibir y apuntar ya la misma dirección.
        #[cfg(feature = "canario")]
        canario::apuntar(ptr, layout.size(), canario::Suceso::Suelta);
        // SAFETY: mismo contrato que el llamante.
        unsafe { self.0.dealloc(ptr, layout) };
    }

    unsafe fn realloc(&self, ptr: *mut u8, layout: Layout, new_size: usize) -> *mut u8 {
        // SAFETY: el contrato de `realloc` garantiza que `new_size`, redondeado
        // a `layout.align()`, no desborda `isize`, y que no es cero.
        let nuevo_layout = unsafe { Layout::from_size_align_unchecked(new_size, layout.align()) };
        // SAFETY: `nuevo_layout` es válido y no tiene tamaño cero.
        let nuevo = unsafe { self.alloc(nuevo_layout) };
        if nuevo.is_null() {
            // El bloque viejo sigue vivo y sin tocar, como pide el contrato.
            return nuevo;
        }
        // SAFETY: los dos bloques están vivos, no se solapan (el nuevo acaba
        // de reservarse) y tienen al menos el menor de los dos tamaños.
        unsafe { core::ptr::copy_nonoverlapping(ptr, nuevo, layout.size().min(new_size)) };
        // SAFETY: `ptr` es un bloque vivo de este asignador con `layout`.
        unsafe { self.dealloc(ptr, layout) };
        nuevo
    }
}

/// Los bloques que ha dado el asignador, vivos y liberados (solo con la
/// *feature* `canario`, que nunca va en la `.so` de *release*). Guarda los
/// últimos 1 048 576 sucesos (una reserva o una suelta) desde que carga.
#[cfg(feature = "canario")]
pub fn bloques_canario() -> impl Iterator<Item = (*const u8, usize)> {
    canario::bloques()
}

/// Cuántos sucesos ha habido desde [`paso_canario`].
#[cfg(feature = "canario")]
#[must_use]
pub fn sucesos_canario() -> u64 {
    canario::total()
}

/// Empieza otro paso: solo reinicia la cuenta de [`sucesos_canario`]. El anillo no se vacía: un bloque de un paso anterior puede
/// seguir vivo, y sin su reserva parecería de fuera del núcleo.
#[cfg(feature = "canario")]
pub fn paso_canario() {
    canario::paso();
}

/// Si ha habido más sucesos de los que caben en el anillo: desde ahí, `None` en [`dueno_canario`] ya no dice que no sea del núcleo.
#[cfg(feature = "canario")]
#[must_use]
pub fn desbordado_canario() -> bool {
    canario::desbordado()
}

/// De quién es `direccion` según el anillo: `Some(true)`, un bloque vivo del núcleo; `Some(false)`, uno que ya soltó; `None`, no se
/// sabe (no es del núcleo, o el anillo se ha desbordado). Solo sirve para atribuir: que no lo sepa no dice que no haya nada.
#[cfg(feature = "canario")]
#[must_use]
pub fn dueno_canario(direccion: usize) -> Option<bool> {
    canario::dueno(direccion)
}

#[cfg(feature = "canario")]
mod canario {
    use std::sync::{Mutex, MutexGuard, PoisonError};

    /// Todo el recorrido, con sitio de sobra: son unos 15 000 sucesos por paso, casi todos del propio barrido.
    const ENTRADAS: usize = 1 << 20;

    #[derive(Clone, Copy, PartialEq, Eq)]
    pub(super) enum Suceso {
        // A cero, el registro vacío no ocupa sitio en la `.so`.
        Suelta = 0,
        Reserva = 1,
    }

    struct Registro {
        sucesos: [(usize, usize, Suceso); ENTRADAS],
        /// Los que ha habido: no satura, y el sitio del siguiente es su resto.
        total: u64,
        /// Los que había al empezar este paso.
        antes: u64,
    }

    impl Registro {
        /// Del más nuevo al más viejo de los que quedan.
        fn desde_el_ultimo(&self) -> impl Iterator<Item = (usize, usize, Suceso)> {
            let quedan = usize::try_from(self.total).map_or(ENTRADAS, |n| n.min(ENTRADAS));
            let fin = sitio(self.total);
            (1..=quedan).map(move |i| self.sucesos[(fin + ENTRADAS - i) % ENTRADAS])
        }
    }

    // `Mutex::new` es `const` y no reserva memoria: el registro no vuelve a
    // entrar en el asignador.
    static REGISTRO: Mutex<Registro> = Mutex::new(Registro {
        sucesos: [(0, 0, Suceso::Suelta); ENTRADAS],
        total: 0,
        antes: 0,
    });

    fn registro() -> MutexGuard<'static, Registro> {
        REGISTRO.lock().unwrap_or_else(PoisonError::into_inner)
    }

    #[allow(clippy::cast_possible_truncation)] // El resto es menor que ENTRADAS.
    fn sitio(total: u64) -> usize {
        (total % ENTRADAS as u64) as usize
    }

    /// La dirección como la dice `/proc/self/maps`. En arm64, Android etiqueta el byte alto de los punteros de `malloc` y el procesador
    /// no lo mira: con él puesto, el anillo no reconocería ningún bloque. Ninguna dirección de una app de 64 bits llega a ese byte.
    const fn sin_etiqueta(direccion: usize) -> usize {
        if usize::BITS == 64 {
            direccion & (usize::MAX >> 8)
        } else {
            direccion
        }
    }

    pub(super) fn apuntar(p: *mut u8, size: usize, suceso: Suceso) {
        if p.is_null() {
            return;
        }
        let mut r = registro();
        let i = sitio(r.total);
        r.sucesos[i] = (sin_etiqueta(p as usize), size, suceso);
        r.total = r.total.wrapping_add(1);
    }

    pub(super) fn total() -> u64 {
        let r = registro();
        r.total - r.antes
    }

    pub(super) fn paso() {
        let mut r = registro();
        r.antes = r.total;
    }

    pub(super) fn desbordado() -> bool {
        registro().total > ENTRADAS as u64
    }

    pub(super) fn dueno(direccion: usize) -> Option<bool> {
        let direccion = sin_etiqueta(direccion);
        registro()
            .desde_el_ultimo()
            .find(|&(p, n, _)| direccion >= p && direccion - p < n)
            .map(|(_, _, s)| s == Suceso::Reserva)
    }

    pub(super) fn bloques() -> impl Iterator<Item = (*const u8, usize)> {
        // Se reserva fuera del cerrojo: reservar dentro volvería a entrar en él.
        let mut copia: Vec<(usize, usize)> = Vec::with_capacity(ENTRADAS);
        let r = registro();
        copia.extend(
            r.desde_el_ultimo()
                .filter(|&(_, _, s)| s == Suceso::Reserva)
                .map(|(p, n, _)| (p, n)),
        );
        drop(r);
        copia.into_iter().map(|(p, n)| (p as *const u8, n))
    }

    #[cfg(test)]
    #[test]
    #[cfg(target_pointer_width = "64")]
    fn la_etiqueta_del_puntero_no_cuenta() {
        let limpia = 0x007B_1234_5678_9ABC_usize;
        for etiqueta in [0x00, 0x01, 0xB4, 0xFF] {
            assert_eq!(sin_etiqueta(limpia | etiqueta << 56), limpia, "{etiqueta}");
        }
        // Y de punta a punta: apuntado con etiqueta, se reconoce sin ella y con otra.
        apuntar((limpia | 0xB4 << 56) as *mut u8, 100, Suceso::Reserva);
        assert_eq!(dueno(limpia + 99), Some(true));
        assert_eq!(dueno(limpia | 0x12 << 56), Some(true));
        assert_eq!(dueno(limpia + 100), None);
    }
}

/// Los bytes que cada hilo ha puesto a cero al soltarlos: en los tests y, con `test-rng` (nunca en la `.so` de
/// *release*), para `NucleoNativo.probarBorrados`.
#[cfg(any(test, feature = "test-rng"))]
pub(crate) mod cuenta {
    use std::cell::Cell;

    std::thread_local! {
        // Con inicio `const` y sin destructor: leerlo no reserva memoria.
        static BORRADOS: Cell<usize> = const { Cell::new(0) };
    }

    pub(super) fn borrar(size: usize) {
        BORRADOS.with(|c| c.set(c.get().wrapping_add(size)));
    }

    /// Los de este hilo, desde que empezó.
    pub(crate) fn borrados() -> usize {
        BORRADOS.with(Cell::get)
    }
}

#[cfg(test)]
pub(crate) mod pruebas {
    use std::cell::Cell;

    // También lo usan los tests de `jni/mod.rs` y de `formato/sobre.rs`.
    pub(crate) use super::cuenta::borrados;

    std::thread_local! {
        // Con inicio `const` y sin destructor: leerlo no reserva memoria.
        static RESERVAS: Cell<usize> = const { Cell::new(0) };
        /// Los bytes que ha dado el asignador.
        static RESERVADOS: Cell<usize> = const { Cell::new(0) };
        /// Lo más que ha llegado a dar [`sin_borrar`] desde que empezó [`pico_de`].
        static PICO: Cell<usize> = const { Cell::new(0) };
        static SIN_MEMORIA: Cell<bool> = const { Cell::new(false) };
        /// Cuántas reservas faltan para la que falla (contándola); 0 es ninguna.
        static CUENTA_ATRAS: Cell<usize> = const { Cell::new(0) };
    }

    pub(super) fn toca_fallar() -> bool {
        toca_la_pedida() || SIN_MEMORIA.with(Cell::get)
    }

    /// Si la reserva que se va a hacer es la de [`fallando_la`]; avanza la cuenta atrás.
    pub(super) fn toca_la_pedida() -> bool {
        let faltan = CUENTA_ATRAS.with(Cell::get);
        CUENTA_ATRAS.with(|c| c.set(faltan.saturating_sub(1)));
        faltan == 1
    }

    /// Ejecuta `f` con la reserva número `n` (desde 1) de este hilo fallando en el propio asignador, y dice también si ha llegado
    /// a hacerse. A diferencia de `prim::fallos`, que solo ve las llamadas a `reservar`, alcanza también a la que se hace sin ella:
    /// esa no puede devolver un error, y cierra el proceso de los tests.
    pub(crate) fn fallando_la<R>(n: usize, f: impl FnOnce() -> R) -> (R, bool) {
        CUENTA_ATRAS.with(|c| c.set(n));
        let r = f();
        let ha_fallado = CUENTA_ATRAS.with(Cell::get) == 0;
        CUENTA_ATRAS.with(|c| c.set(0));
        (r, ha_fallado)
    }

    /// Ejecuta `f` con toda reserva nueva de este hilo fallando (`alloc` y `realloc`; no `alloc_zeroed`), como si no
    /// hubiera memoria. Dentro de `f` solo cabe lo que devuelve un error: lo demás cerraría el proceso.
    #[cfg(feature = "prueba-campo")]
    pub(crate) fn sin_memoria<R>(f: impl FnOnce() -> R) -> R {
        SIN_MEMORIA.with(|c| c.set(true));
        let r = f();
        SIN_MEMORIA.with(|c| c.set(false));
        r
    }

    pub(super) fn reservado(p: *const u8, size: usize) {
        if !p.is_null() {
            RESERVADOS.with(|c| c.set(c.get().wrapping_add(size)));
            let hay = sin_borrar();
            if hay.cast_signed() > PICO.with(Cell::get).cast_signed() {
                PICO.with(|c| c.set(hay));
            }
        }
    }

    /// Lo que da `f` y lo más que ha tenido reservado a la vez, sin contar lo que ya había.
    pub(crate) fn pico_de<R>(f: impl FnOnce() -> R) -> (R, usize) {
        let habia = sin_borrar();
        PICO.with(|c| c.set(habia));
        let r = f();
        (r, PICO.with(Cell::get).wrapping_sub(habia))
    }

    /// Los bytes reservados en este hilo que no se han soltado, o que se han soltado sin ponerlos a cero. Solo dice algo la diferencia
    /// entre dos momentos: si es la misma, todo lo reservado entre medias se ha soltado y borrado.
    pub(crate) fn sin_borrar() -> usize {
        RESERVADOS.with(Cell::get).wrapping_sub(borrados())
    }

    pub(super) fn contar() {
        RESERVAS.with(|c| c.set(c.get() + 1));
    }

    /// El asignador global de los tests es el de la `.so` (`lib.rs`): soltar un
    /// bloque y hacerlo crecer pasa por `poner_a_cero` con todos sus bytes.
    #[test]
    fn el_global_pone_a_cero_al_soltar_y_al_crecer() {
        // Con `black_box`, para que el compilador no quite una reserva que no se usa.
        let antes = borrados();
        let v = core::hint::black_box(vec![0xA5u8; 1000]);
        drop(v);
        assert!(
            borrados() - antes >= 1000,
            "soltar pone a cero el bloque entero"
        );
        let mut v = core::hint::black_box(vec![0x5Au8; 1000]);
        let antes = borrados();
        core::hint::black_box(&mut v).reserve_exact(1_000_000);
        assert!(
            borrados() - antes >= 1000,
            "crecer pone a cero el bloque viejo"
        );
        drop(v);
    }

    #[test]
    fn falla_solo_la_reserva_pedida() {
        let tres = || {
            let mut a: Vec<u8> = Vec::new();
            let mut b: Vec<u8> = Vec::new();
            // La segunda hace crecer el bloque de la primera.
            [
                a.try_reserve_exact(1).is_ok(),
                a.try_reserve_exact(100).is_ok(),
                b.try_reserve_exact(1).is_ok(),
            ]
        };
        assert_eq!(fallando_la(1, tres), ([false, true, true], true));
        assert_eq!(fallando_la(2, tres), ([true, false, true], true));
        assert_eq!(fallando_la(3, tres), ([true, true, false], true));
        assert_eq!(fallando_la(4, tres), ([true; 3], false));
        assert_eq!(tres(), [true; 3], "y después, ninguna");
        // La que pide el bloque a cero, también. Se le pide directamente, porque un `vec!` cerraría el proceso; y con `black_box`,
        // para que el compilador no quite una reserva que no se usa.
        let bloque = core::alloc::Layout::new::<u64>();
        let (p, ha_fallado) = fallando_la(1, || {
            // SAFETY: el tamaño no es cero.
            core::hint::black_box(unsafe { std::alloc::alloc_zeroed(bloque) })
        });
        assert!(p.is_null() && ha_fallado);
    }

    #[test]
    fn lo_que_sigue_sin_borrar() {
        // Da la vuelta: el hilo del test también suelta lo que reservó otro.
        let antes = sin_borrar();
        let hay = || sin_borrar().wrapping_sub(antes);
        let mut v = vec![0xA5u8; 100];
        assert_eq!(hay(), 100);
        v.reserve_exact(200);
        assert_eq!(hay(), 300, "al crecer, solo el nuevo");
        let ceros = vec![0u8; 50];
        assert_eq!(hay(), 350);
        let mut otro: Vec<u8> = Vec::new();
        // Sin `black_box`, el compilador quita una reserva que no se usa.
        let (r, _) = fallando_la(1, || core::hint::black_box(&mut otro).try_reserve_exact(9));
        assert!(r.is_err());
        assert_eq!(hay(), 350, "la que falla no cuenta");
        drop((v, ceros));
        assert_eq!(hay(), 0);
        let ((), pico) = pico_de(|| {
            drop(core::hint::black_box(vec![1u8; 70]));
            drop(core::hint::black_box((vec![1u8; 40], vec![1u8; 50])));
        });
        assert_eq!(pico, 90);
    }

    fn reservas() -> usize {
        RESERVAS.with(Cell::get)
    }

    #[test]
    fn tamano_cero_no_se_llama() {
        let antes = reservas();
        let v: Vec<u8> = Vec::new();
        let s = String::new();
        let b: Box<[u8]> = Box::default();
        drop((v, s, b));
        assert_eq!(reservas(), antes, "lo vacío no llega al asignador");
        let v: Vec<u8> = core::hint::black_box(Vec::with_capacity(1));
        drop(v);
        assert_eq!(reservas(), antes + 1, "y lo demás sí");
    }
}
