// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! 3.0, parte 1, tarea 1.9 bis (T2 de `director-1.9-cascada.md`): la copia de `twofish` con tablas
//! (`terceros/twofish-tablas`), la que va en la `.so`, da los mismos bytes que el `twofish` 0.8.0 publicado en crates.io,
//! que aquí es el oráculo. Los tests del propio crate, con los vectores oficiales, los corre
//! `scripts/nucleo/comprobar-twofish.sh --tests` (T1).

use cipher::{Block, BlockCipherDecrypt, BlockCipherEncrypt, KeyInit};
use proptest::prelude::*;
use twofish::Twofish as Publicado;
use twofish_tablas::{Twofish as Copia, cipher};

fn cifrar<C: BlockCipherEncrypt>(c: &C, bloque: [u8; 16]) -> Vec<u8> {
    let mut b = Block::<C>::try_from(&bloque[..]).expect("bloque de 16 bytes");
    c.encrypt_block(&mut b);
    b.to_vec()
}

fn descifrar<C: BlockCipherDecrypt>(c: &C, bloque: [u8; 16]) -> Vec<u8> {
    let mut b = Block::<C>::try_from(&bloque[..]).expect("bloque de 16 bytes");
    c.decrypt_block(&mut b);
    b.to_vec()
}

/// Los dos crates dan lo mismo con `clave`, al cifrar y al descifrar cada uno de `bloques`, y la copia deshace lo suyo.
fn iguales(clave: &[u8], bloques: &[[u8; 16]]) {
    let publicado = Publicado::new_from_slice(clave).expect("clave válida");
    let copia = Copia::new_from_slice(clave).expect("clave válida");
    for &bloque in bloques {
        let cifrado = cifrar(&copia, bloque);
        assert_eq!(cifrado, cifrar(&publicado, bloque), "cifrar, {clave:02x?}");
        assert_eq!(
            descifrar(&copia, bloque),
            descifrar(&publicado, bloque),
            "descifrar, {clave:02x?}"
        );
        let vuelta: [u8; 16] = cifrado.try_into().expect("16 bytes");
        assert_eq!(descifrar(&copia, vuelta), bloque, "ida y vuelta");
    }
}

proptest! {
    #![proptest_config(ProptestConfig::with_cases(12_000))]

    /// Claves de 16, 24 y 32 bytes y bloques al azar.
    #[test]
    fn como_el_publicado(
        clave in any::<[u8; 32]>(),
        largo in prop::sample::select(vec![16_usize, 24, 32]),
        bloques in prop::collection::vec(any::<[u8; 16]>(), 1..4),
    ) {
        iguales(&clave[..largo], &bloques);
    }
}

/// Las claves límite: todo ceros, todo FF y cada una con un solo bit, con esos mismos tipos de bloque.
#[test]
fn como_el_publicado_en_los_limites() {
    let mut bloques = vec![[0; 16], [0xFF; 16]];
    bloques.extend((0..128).map(|bit| (1_u128 << bit).to_le_bytes()));
    for largo in [16, 24, 32] {
        iguales(&vec![0; largo], &bloques);
        iguales(&vec![0xFF; largo], &bloques);
        for bit in 0..largo * 8 {
            let mut clave = vec![0; largo];
            clave[bit / 8] = 1 << (bit % 8);
            iguales(&clave, &bloques[..4]);
        }
    }
}

/// Las longitudes de clave que se aceptan son las mismas.
#[test]
fn las_mismas_claves() {
    for largo in 0..=64 {
        let clave = vec![7; largo];
        assert_eq!(
            Copia::new_from_slice(&clave).is_ok(),
            Publicado::new_from_slice(&clave).is_ok(),
            "{largo} bytes"
        );
    }
}
