// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El coste del asignador que pone a cero (R-6): 1 000 000 de reservas y
//! liberaciones de 64 B y de 64 KiB, con y sin él. Sin `criterion`.
#![allow(missing_docs, clippy::print_stdout)]

use std::alloc::{GlobalAlloc, Layout, System};
use std::hint::black_box;
use std::time::{Duration, Instant};

use clavero_nucleo::asignador::AsignadorQueBorra;

const VECES: u32 = 1_000_000;

fn medir<A: GlobalAlloc>(a: &A, size: usize) -> Duration {
    let l = Layout::from_size_align(size, 8).unwrap();
    let t = Instant::now();
    for _ in 0..VECES {
        // SAFETY: `l` no tiene tamaño cero; se libera con el mismo layout.
        unsafe {
            let p = black_box(a.alloc(l));
            p.write(1);
            a.dealloc(p, l);
        }
    }
    t.elapsed()
}

fn main() {
    let con = AsignadorQueBorra::sobre(System);
    for size in [64usize, 64 * 1024] {
        let sin = medir(&System, size);
        let borra = medir(&con, size);
        println!(
            "{size} B: System {:.1} ns, AsignadorQueBorra {:.1} ns por reserva y liberación ({:.2}×)",
            sin.as_secs_f64() * 1e9 / f64::from(VECES),
            borra.as_secs_f64() * 1e9 / f64::from(VECES),
            borra.as_secs_f64() / sin.as_secs_f64()
        );
    }
}
