// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Los 64 MiB seguidos de Argon2id en un proceso de 32 bits con las direcciones fragmentadas (3.0, parte 3, tarea 3.5, paso 5).
//!
//! En 64 bits las direcciones no se acaban y aquí no hay nada que medir. En armv7 (la CI, con qemu) se ocupan todas y se abren huecos
//! de un tamaño que se sabe:
//!
//! - con uno donde cabe, deriva y da la clave de siempre;
//! - con muchos en los que falta una página, dice [`Codigo::KdfNoCabe`], que en la app es un texto. No cierra el proceso y después sigue
//!   funcionando. Hay más de 1 GiB libre: lo que falta es sitio seguido, no memoria.
//!
//! **No dice cómo están las direcciones de una app en un móvil de 32 bits.** Eso queda como puerta de la etiqueta.
//! En su propio proceso y sin el arnés: cualquier otra cosa reservaría a la vez.
#![allow(dead_code, missing_docs, clippy::print_stdout, clippy::pedantic)]
// Entran los módulos de tests de `src/`, sin sus tests.
#![cfg_attr(test, allow(unused))]

#[path = "../src/asignador.rs"]
mod asignador;
/// El gancho de `formato/sobre.rs` con la *feature* `canario` (R66): aquí no apunta nada.
#[cfg(feature = "canario")]
mod canario {
    pub(crate) fn apuntar_claves(_: &[u8; 32], _: &[u8]) {}
}
#[path = "../src/error.rs"]
mod error;
#[path = "../src/formato/mod.rs"]
mod formato;
#[path = "../src/pk/mod.rs"]
mod pk;
#[path = "../src/prim/mod.rs"]
mod prim;

fn main() {
    #[cfg(all(target_pointer_width = "32", target_os = "linux"))]
    en_32_bits::medir();
    #[cfg(not(all(target_pointer_width = "32", target_os = "linux")))]
    println!("direcciones: solo se mide en 32 bits");
}

#[cfg(all(target_pointer_width = "32", target_os = "linux"))]
mod en_32_bits {
    use core::ffi::c_void;
    use core::ptr;
    use std::alloc::System;

    use crate::asignador::AsignadorQueBorra;
    use crate::error::Codigo;
    use crate::prim::contrasena::Uso;
    use crate::prim::kdf::{Coste, MEMORIA_POR_DEFECTO_KIB, derivar_contrasena};

    /// El del núcleo, como en la `.so`.
    #[global_allocator]
    static ASIGNADOR: AsignadorQueBorra<System> = AsignadorQueBorra::sobre(System);

    const MIB: usize = 1 << 20;
    const PAGINA: usize = 4096;
    /// Lo que reserva Argon2id con el coste por defecto, de una vez.
    const SEGUIDOS: usize = MEMORIA_POR_DEFECTO_KIB as usize * 1024;
    /// Los huecos que se abren, y lo que se aparta para ellos.
    const HUECOS: usize = 16;
    const APARTADO: usize = HUECOS * (SEGUIDOS + 4 * PAGINA);

    /// Ocupa `n` bytes de direcciones, sin memoria detrás, donde quiera el sistema.
    fn ocupar(n: usize) -> Option<*mut c_void> {
        // SAFETY: pide direcciones nuevas sin tocar las que ya hay; se comprueba que las da.
        let p = unsafe {
            libc::mmap(
                ptr::null_mut(),
                n,
                libc::PROT_NONE,
                libc::MAP_PRIVATE | libc::MAP_ANONYMOUS | libc::MAP_NORESERVE,
                -1,
                0,
            )
        };
        (p != libc::MAP_FAILED).then_some(p)
    }

    /// Deja libres `n` bytes desde `en`, dentro de `apartado`.
    fn abrir_hueco(apartado: *mut c_void, en: usize, n: usize) {
        assert!(en + n <= APARTADO && en.is_multiple_of(PAGINA) && n.is_multiple_of(PAGINA));
        // SAFETY: está dentro de lo que apartó `ocupar`, que no tiene nada y que nadie más usa.
        assert_eq!(unsafe { libc::munmap(apartado.byte_add(en), n) }, 0);
    }

    /// Vuelve a ocuparlo.
    fn cerrar_hueco(apartado: *mut c_void, en: usize, n: usize) {
        // SAFETY: son las direcciones que dejó libres `abrir_hueco`; `MAP_FIXED_NOREPLACE` falla si alguien las ha tomado.
        let p = unsafe {
            libc::mmap(
                apartado.byte_add(en),
                n,
                libc::PROT_NONE,
                libc::MAP_PRIVATE
                    | libc::MAP_ANONYMOUS
                    | libc::MAP_NORESERVE
                    | libc::MAP_FIXED_NOREPLACE,
                -1,
                0,
            )
        };
        assert_eq!(p, apartado.wrapping_byte_add(en));
    }

    /// La derivación de la bóveda con el coste por defecto y una sola pasada: aquí solo cuenta la memoria.
    fn derivar() -> Result<Vec<u8>, Codigo> {
        let clave: Vec<u16> = "contraseña inventada".encode_utf16().collect();
        let coste = Coste {
            memoria_kib: MEMORIA_POR_DEFECTO_KIB,
            iteraciones: 1,
            paralelismo: 1,
        };
        derivar_contrasena(&clave, Uso::Nueva, &[7; 16], &coste, 1 << 18).map(|c| c.to_vec())
    }

    pub(super) fn medir() {
        let clave = derivar().expect("con las direcciones libres cabe");

        let apartado = ocupar(APARTADO).expect("1 GiB de direcciones");
        let mut ocupado = 0;
        for n in [256 * MIB, 64 * MIB, 16 * MIB, 4 * MIB] {
            while ocupar(n).is_some() {
                ocupado += n;
            }
        }
        assert_eq!(derivar(), Err(Codigo::KdfNoCabe), "sin ningún hueco");

        // El hueco más pequeño en el que cabe: lo pedido y lo que añade el `malloc` del sistema.
        let justo = (0..4)
            .map(|p| SEGUIDOS + p * PAGINA)
            .find(|&n| {
                abrir_hueco(apartado, 0, n);
                let sale = derivar();
                cerrar_hueco(apartado, 0, n);
                assert!(matches!(sale, Err(Codigo::KdfNoCabe)) || sale.as_ref() == Ok(&clave));
                sale.is_ok()
            })
            .expect("cabe en un hueco de 64 MiB y tres páginas");

        // Todos los que caben en lo apartado, y a cada uno le falta una página.
        let corto = justo - PAGINA;
        for i in 0..HUECOS {
            abrir_hueco(apartado, i * (corto + PAGINA), corto);
        }
        for _ in 0..3 {
            assert_eq!(derivar(), Err(Codigo::KdfNoCabe), "a cada hueco le falta");
        }
        // Una página más en uno solo, y vuelve a caber.
        abrir_hueco(apartado, corto, PAGINA);
        assert_eq!(derivar().as_ref(), Ok(&clave));
        println!(
            "direcciones: cabe en un hueco de 64 MiB y {} KiB; con {HUECOS} huecos de una página menos ({} MiB libres), KDF_NO_CABE; ocupados además {} MiB",
            (justo - SEGUIDOS) / 1024,
            HUECOS * corto / MIB,
            ocupado / MIB,
        );
    }
}
