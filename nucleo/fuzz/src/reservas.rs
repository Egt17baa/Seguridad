// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El asignador que mira cuánto se pide de una vez. Lo usan los objetivos y `nucleo/tests/semillas.rs`.

use std::alloc::{GlobalAlloc, Layout, System};
use std::sync::atomic::{AtomicUsize, Ordering};

/// Lo más que se ha pedido de una vez.
static MAYOR: AtomicUsize = AtomicUsize::new(0);

struct Vigia;

#[global_allocator]
static VIGIA: Vigia = Vigia;

// SAFETY: delega en `System` con los mismos argumentos; el contador no toca los bloques.
unsafe impl GlobalAlloc for Vigia {
    unsafe fn alloc(&self, l: Layout) -> *mut u8 {
        MAYOR.fetch_max(l.size(), Ordering::Relaxed);
        // SAFETY: el contrato lo cumple quien llama.
        unsafe { System.alloc(l) }
    }

    unsafe fn alloc_zeroed(&self, l: Layout) -> *mut u8 {
        MAYOR.fetch_max(l.size(), Ordering::Relaxed);
        // SAFETY: el contrato lo cumple quien llama.
        unsafe { System.alloc_zeroed(l) }
    }

    unsafe fn realloc(&self, p: *mut u8, l: Layout, nuevo: usize) -> *mut u8 {
        MAYOR.fetch_max(nuevo, Ordering::Relaxed);
        // SAFETY: el contrato lo cumple quien llama.
        unsafe { System.realloc(p, l, nuevo) }
    }

    unsafe fn dealloc(&self, p: *mut u8, l: Layout) {
        // SAFETY: el contrato lo cumple quien llama.
        unsafe { System.dealloc(p, l) }
    }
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
