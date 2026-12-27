// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El asignador que mira cuánto se pide de una vez y cuánto hay a la vez. Lo usan los objetivos y `nucleo/tests/semillas.rs`.

use std::alloc::{GlobalAlloc, Layout, System};
use std::cell::Cell;
use std::sync::atomic::{AtomicUsize, Ordering};

/// Lo más que se ha pedido de una vez.
static MAYOR: AtomicUsize = AtomicUsize::new(0);

std::thread_local! {
    // Con inicio `const` y sin destructor: leerlos no reserva memoria.
    static VIVOS: Cell<usize> = const { Cell::new(0) };
    static PICO: Cell<usize> = const { Cell::new(0) };
}

/// Este hilo tiene `n` bytes más. Un bloque de otro hilo da la vuelta a la cuenta, y no importa: solo se miran diferencias.
fn mas(n: usize) {
    MAYOR.fetch_max(n, Ordering::Relaxed);
    let ahora = VIVOS.get().wrapping_add(n);
    VIVOS.set(ahora);
    if ahora.cast_signed() > PICO.get().cast_signed() {
        PICO.set(ahora);
    }
}

fn menos(n: usize) {
    VIVOS.set(VIVOS.get().wrapping_sub(n));
}

struct Vigia;

#[global_allocator]
static VIGIA: Vigia = Vigia;

// SAFETY: delega en `System` con los mismos argumentos; el contador no toca los bloques.
unsafe impl GlobalAlloc for Vigia {
    unsafe fn alloc(&self, l: Layout) -> *mut u8 {
        mas(l.size());
        // SAFETY: el contrato lo cumple quien llama.
        unsafe { System.alloc(l) }
    }

    unsafe fn alloc_zeroed(&self, l: Layout) -> *mut u8 {
        mas(l.size());
        // SAFETY: el contrato lo cumple quien llama.
        unsafe { System.alloc_zeroed(l) }
    }

    unsafe fn realloc(&self, p: *mut u8, l: Layout, nuevo: usize) -> *mut u8 {
        // Como el de la app, que siempre copia a un bloque nuevo antes de soltar el viejo.
        mas(nuevo);
        menos(l.size());
        // SAFETY: el contrato lo cumple quien llama.
        unsafe { System.realloc(p, l, nuevo) }
    }

    unsafe fn dealloc(&self, p: *mut u8, l: Layout) {
        menos(l.size());
        // SAFETY: el contrato lo cumple quien llama.
        unsafe { System.dealloc(p, l) }
    }
}

/// Lo que da `f` y lo más que este hilo ha tenido reservado a la vez dentro de ella, sin lo de antes.
pub fn pico<R>(f: impl FnOnce() -> R) -> (R, usize) {
    let antes = VIVOS.get();
    PICO.set(antes);
    let r = f();
    (r, PICO.get().wrapping_sub(antes))
}

/// Pasa `datos` por `objetivo` y da si los ha aceptado.
///
/// # Panics
///
/// Si algo pide de una vez más de cuatro veces la entrada y 1 MiB.
pub fn correr(objetivo: fn(&[u8]) -> bool, datos: &[u8]) -> bool {
    MAYOR.store(0, Ordering::Relaxed);
    let vale = objetivo(datos);
    let mayor = MAYOR.load(Ordering::Relaxed);
    assert!(
        mayor <= 4 * datos.len() + (1 << 20),
        "{mayor} bytes de una vez con {} de entrada",
        datos.len()
    );
    vale
}
