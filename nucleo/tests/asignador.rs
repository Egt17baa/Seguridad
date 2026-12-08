//! El asignador que pone a cero (tarea 0.3, M-7).
//!
//! Se prueba una instancia propia de `AsignadorQueBorra` sobre un espía que
//! guarda una copia de cada bloque justo antes de liberarlo (no puede haber
//! dos asignadores globales; el global es el de la biblioteca).
#![allow(missing_docs)]

use std::alloc::{GlobalAlloc, Layout, System};
use std::cell::{Cell, RefCell};

use clavero_nucleo::asignador::AsignadorQueBorra;

thread_local! {
    static ULTIMO_LIBERADO: RefCell<Vec<u8>> = const { RefCell::new(Vec::new()) };
    static REALLOC_INTERIOR: Cell<usize> = const { Cell::new(0) };
}

/// Envuelve `System`: copia el bloque antes de liberarlo y cuenta los `realloc`.
struct Espia;

// SAFETY: delega en `System`; antes de `dealloc` solo lee el bloque, que es
// válido y de `layout.size()` bytes según el contrato de `GlobalAlloc`.
unsafe impl GlobalAlloc for Espia {
    unsafe fn alloc(&self, layout: Layout) -> *mut u8 {
        // SAFETY: mismo contrato que el llamante.
        unsafe { System.alloc(layout) }
    }

    unsafe fn dealloc(&self, ptr: *mut u8, layout: Layout) {
        // SAFETY: el bloque está vivo y tiene `layout.size()` bytes iniciados
        // (el asignador que pone a cero los acaba de escribir).
        let copia = unsafe { std::slice::from_raw_parts(ptr, layout.size()) }.to_vec();
        ULTIMO_LIBERADO.with(|u| *u.borrow_mut() = copia);
        // SAFETY: mismo contrato que el llamante.
        unsafe { System.dealloc(ptr, layout) }
    }

    unsafe fn realloc(&self, ptr: *mut u8, layout: Layout, new_size: usize) -> *mut u8 {
        REALLOC_INTERIOR.with(|c| c.set(c.get() + 1));
        // SAFETY: mismo contrato que el llamante.
        unsafe { System.realloc(ptr, layout, new_size) }
    }
}

static A: AsignadorQueBorra<Espia> = AsignadorQueBorra::sobre(Espia);

fn ultimo() -> Vec<u8> {
    ULTIMO_LIBERADO.with(|u| u.borrow().clone())
}

fn llenar(ptr: *mut u8, n: usize, byte: u8) {
    // SAFETY: `ptr` es un bloque vivo de al menos `n` bytes.
    unsafe { std::ptr::write_bytes(ptr, byte, n) };
}

#[test]
fn dealloc_deja_ceros() {
    let l = Layout::from_size_align(64, 1).unwrap();
    // SAFETY: `l` no tiene tamaño cero; el bloque se libera con el mismo `l`.
    unsafe {
        let p = A.alloc(l);
        assert!(!p.is_null());
        llenar(p, 64, 0xAA);
        A.dealloc(p, l);
    }
    let u = ultimo();
    assert_eq!(u.len(), 64);
    assert!(u.iter().all(|&b| b == 0), "el bloque liberado queda a cero");
}

#[test]
fn realloc_deja_ceros_el_viejo() {
    let l = Layout::from_size_align(16, 8).unwrap();
    let antes = REALLOC_INTERIOR.with(Cell::get);
    // SAFETY: tamaños distintos de cero; el bloque nuevo se libera con su layout.
    unsafe {
        let p = A.alloc(l);
        llenar(p, 16, 0xAA);
        let q = A.realloc(p, l, 4096);
        assert!(!q.is_null());
        let viejo = ultimo();
        assert_eq!(viejo.len(), 16);
        assert!(
            viejo.iter().all(|&b| b == 0),
            "el bloque viejo queda a cero"
        );
        assert!(
            std::slice::from_raw_parts(q, 16).iter().all(|&b| b == 0xAA),
            "los datos pasan al nuevo"
        );
        A.dealloc(q, Layout::from_size_align(4096, 8).unwrap());
    }
    assert_eq!(
        REALLOC_INTERIOR.with(Cell::get),
        antes,
        "nunca delega en el realloc de dentro (M-7)"
    );
}

#[test]
fn realloc_a_menos_tambien_borra() {
    let l = Layout::from_size_align(4096, 8).unwrap();
    // SAFETY: como arriba.
    unsafe {
        let p = A.alloc(l);
        llenar(p, 4096, 0x55);
        let q = A.realloc(p, l, 8);
        let viejo = ultimo();
        assert_eq!(viejo.len(), 4096);
        assert!(viejo.iter().all(|&b| b == 0));
        assert!(std::slice::from_raw_parts(q, 8).iter().all(|&b| b == 0x55));
        A.dealloc(q, Layout::from_size_align(8, 8).unwrap());
    }
}

#[test]
fn alineacion_grande() {
    let l = Layout::from_size_align(4096, 4096).unwrap();
    // SAFETY: como arriba.
    unsafe {
        let p = A.alloc(l);
        assert!(!p.is_null());
        assert_eq!(p as usize % 4096, 0);
        llenar(p, 4096, 0xAA);
        let q = A.realloc(p, l, 8192);
        assert_eq!(q as usize % 4096, 0, "el realloc conserva la alineación");
        assert!(ultimo().iter().all(|&b| b == 0));
        llenar(q, 8192, 0xBB);
        A.dealloc(q, Layout::from_size_align(8192, 4096).unwrap());
    }
    let u = ultimo();
    assert_eq!(u.len(), 8192);
    assert!(u.iter().all(|&b| b == 0));
}

#[test]
fn alloc_zeroed_da_ceros() {
    let l = Layout::from_size_align(256, 16).unwrap();
    // SAFETY: como arriba.
    unsafe {
        let p = A.alloc_zeroed(l);
        assert!(std::slice::from_raw_parts(p, 256).iter().all(|&b| b == 0));
        A.dealloc(p, l);
    }
}

#[test]
fn el_global_es_el_que_borra() {
    // Con el asignador global de la `.so`, un Vec que crece y se suelta no
    // rompe nada. Que lo ponga a cero lo comprueba el test de unidad
    // `el_global_pone_a_cero_al_soltar_y_al_crecer` (src/asignador.rs).
    let mut v: Vec<u8> = Vec::with_capacity(4);
    for i in 0..100_000u32 {
        v.push(u8::try_from(i % 251).unwrap());
    }
    assert_eq!(v.len(), 100_000);
    drop(v);
}

#[test]
#[cfg_attr(miri, ignore = "Miri no lee archivos con el aislamiento puesto")]
fn el_global_esta_instalado() {
    let lib = std::fs::read_to_string(concat!(env!("CARGO_MANIFEST_DIR"), "/src/lib.rs")).unwrap();
    assert!(lib.contains("#[global_allocator]"));
    assert!(lib.contains("AsignadorQueBorra<System> = AsignadorQueBorra::sobre(System)"));
}

#[cfg(feature = "canario")]
#[test]
fn registro_ve_el_bloque() {
    let v: Vec<u8> = Vec::with_capacity(12_345);
    let p = v.as_ptr();
    assert!(
        clavero_nucleo::asignador::bloques_canario().any(|(q, n)| q == p && n == 12_345),
        "el registro del canario ve el bloque"
    );
    drop(v);
    assert!(
        clavero_nucleo::asignador::bloques_canario().any(|(q, n)| q == p && n == 12_345),
        "y lo sigue viendo liberado"
    );
}
