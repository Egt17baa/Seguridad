// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El bloque: varias partes en un solo `ByteArray` del puente (§3.4 del plan de la parte 3). `Bloque.kt` es el otro lado.
//!
//! Un `u32` LE con el número de partes y, por parte, un `u32` LE con su largo y sus bytes. Un texto va en UTF-16LE, porque la
//! bóveda admite sustitutos sueltos, y los números, en `i64` LE.
#![cfg_attr(
    not(test),
    expect(
        dead_code,
        reason = "lo usan las entradas de la sesión, desde la tarea 3.12"
    )
)]

use zeroize::Zeroizing;

use crate::boveda::texto::Texto;
use crate::error::Codigo;
use crate::prim::reservar;

/// Los bytes de un número de partes o de un largo.
const LARGO: usize = 4;

/// Una parte que se va a escribir.
#[derive(Clone, Copy)]
pub(crate) enum Parte<'a> {
    Bytes(&'a [u8]),
    Texto(&'a Texto),
    Numeros(&'a [i64]),
}

impl Parte<'_> {
    fn largo(self) -> Option<usize> {
        match self {
            Self::Bytes(b) => Some(b.len()),
            Self::Texto(t) => t.unidades().len().checked_mul(2),
            Self::Numeros(n) => n.len().checked_mul(8),
        }
    }
}

/// Un bloque con `partes`. Las recorre dos veces, para reservar una sola con el tamaño justo. Va en el tipo que se borra, porque
/// puede llevar secretos.
///
/// Lo que no cabe en un `u32`, o no cabría en un `ByteArray`, es [`Codigo::DemasiadoGrande`].
pub(crate) fn escribir<'a>(
    partes: impl Iterator<Item = Parte<'a>> + Clone,
) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let mut cuantas = 0u32;
    let mut total = LARGO;
    for parte in partes.clone() {
        cuantas = cuantas.checked_add(1).ok_or(Codigo::DemasiadoGrande)?;
        total = parte
            .largo()
            .and_then(|n| n.checked_add(LARGO)?.checked_add(total))
            .filter(|&n| i32::try_from(n).is_ok())
            .ok_or(Codigo::DemasiadoGrande)?;
    }
    let mut v = Zeroizing::new(Vec::new());
    reservar(&mut v, total)?;
    v.extend_from_slice(&cuantas.to_le_bytes());
    for parte in partes {
        // Cabe: el total cabe en un `i32`.
        let largo = parte.largo().and_then(|n| u32::try_from(n).ok());
        v.extend_from_slice(&largo.ok_or(Codigo::Interno)?.to_le_bytes());
        match parte {
            Parte::Bytes(b) => v.extend_from_slice(b),
            Parte::Texto(t) => t
                .unidades()
                .for_each(|u| v.extend_from_slice(&u.to_le_bytes())),
            Parte::Numeros(n) => n.iter().for_each(|n| v.extend_from_slice(&n.to_le_bytes())),
        }
    }
    Ok(v)
}

/// Las partes de un bloque recibido, prestadas de él.
#[derive(Clone)]
pub(crate) struct Partes<'a> {
    /// Desde el largo de la siguiente. Ya se ha comprobado que cuadra.
    resto: &'a [u8],
    quedan: u32,
}

/// Lee un bloque. Si sus partes no cuadran con sus bytes, sobrando o faltando, es [`Codigo::ArgumentoInvalido`]. Se mira entero
/// aquí, sin reservar nada, diga las partes que diga.
pub(crate) fn leer(bloque: &[u8]) -> Result<Partes<'_>, Codigo> {
    let (cuantas, resto) = numero(bloque).ok_or(Codigo::ArgumentoInvalido)?;
    let partes = Partes {
        resto,
        quedan: cuantas,
    };
    let mut mira = partes.clone();
    let vistas = mira.by_ref().count();
    // `by_ref` se para en la primera que no cuadra: entonces quedan partes, o bytes.
    if mira.quedan == 0 && mira.resto.is_empty() && u32::try_from(vistas) == Ok(cuantas) {
        Ok(partes)
    } else {
        Err(Codigo::ArgumentoInvalido)
    }
}

/// [`leer`] un bloque que tiene que ser de `N` partes.
pub(crate) fn leer_exacto<const N: usize>(bloque: &[u8]) -> Result<[&[u8]; N], Codigo> {
    let mut partes = leer(bloque)?;
    let mut v = [&[][..]; N];
    for sitio in &mut v {
        *sitio = partes.next().ok_or(Codigo::ArgumentoInvalido)?;
    }
    if partes.next().is_none() {
        Ok(v)
    } else {
        Err(Codigo::ArgumentoInvalido)
    }
}

fn numero(bytes: &[u8]) -> Option<(u32, &[u8])> {
    let (n, resto) = bytes.split_first_chunk::<LARGO>()?;
    Some((u32::from_le_bytes(*n), resto))
}

impl<'a> Iterator for Partes<'a> {
    type Item = &'a [u8];

    fn next(&mut self) -> Option<&'a [u8]> {
        let quedan = self.quedan.checked_sub(1)?;
        let (largo, resto) = numero(self.resto)?;
        let (parte, resto) = resto.split_at_checked(usize::try_from(largo).ok()?)?;
        (self.resto, self.quedan) = (resto, quedan);
        Some(parte)
    }
}

/// Los números de una parte; si no son `i64` enteros, [`Codigo::ArgumentoInvalido`].
pub(crate) fn numeros(parte: &[u8]) -> Result<impl ExactSizeIterator<Item = i64>, Codigo> {
    let (numeros, sobra) = parte.as_chunks();
    if sobra.is_empty() {
        Ok(numeros.iter().map(|n| i64::from_le_bytes(*n)))
    } else {
        Err(Codigo::ArgumentoInvalido)
    }
}

#[cfg(test)]
mod tests {
    use super::{Parte, escribir, leer, leer_exacto, numeros};
    use crate::asignador::pruebas::borrados;
    use crate::boveda::texto::Texto;
    use crate::error::Codigo;
    use crate::prim::{fallos, hex};

    /// El mismo que `BloqueTest.kt`: unos bytes, un texto con un sustituto suelto, dos números y una parte vacía.
    const EJEMPLO: &str = "04000000 03000000 010203 06000000 6100 3dd8 e900 \
        10000000 ffffffffffffffff 0000000000000080 00000000";

    #[test]
    fn el_ejemplo_de_los_dos_lados() {
        let texto = Texto::de([0x61, 0xD83D, 0xE9].into_iter()).expect("cabe");
        let partes = [
            Parte::Bytes(&[1, 2, 3]),
            Parte::Texto(&texto),
            Parte::Numeros(&[-1, i64::MIN]),
            Parte::Bytes(&[]),
        ];
        let bloque = escribir(partes.into_iter()).expect("cabe");
        assert_eq!(**bloque, hex(EJEMPLO));
        let [bytes, letras, cifras, nada] = leer_exacto(&bloque).expect("vale");
        assert_eq!((bytes, nada), (&[1, 2, 3][..], &[][..]));
        let letras = Texto::de_utf16le(letras).expect("vale");
        assert!(letras.unidades().eq(texto.unidades()));
        assert!(numeros(cifras).expect("vale").eq([-1, i64::MIN]));
        assert!(numeros(bytes).is_err());
    }

    #[test]
    fn sin_partes() {
        assert_eq!(**escribir(core::iter::empty()).expect("cabe"), [0; 4]);
        assert_eq!(leer(&[0; 4]).expect("vale").count(), 0);
        assert!(leer_exacto::<0>(&[0; 4]).is_ok());
    }

    /// Cortado por cualquier sitio, con un byte de más, o con otro número de partes: nunca se lee.
    #[test]
    fn el_que_no_cuadra() {
        let bueno = hex(EJEMPLO);
        let mal = |b: &[u8]| assert_eq!(leer(b).err(), Some(Codigo::ArgumentoInvalido), "{b:?}");
        for n in 0..bueno.len() {
            mal(&bueno[..n]);
        }
        mal(&[&bueno[..], &[0]].concat());
        for (donde, valor) in [(0, 3), (0, 5), (3, 0x80), (4, 2), (4, 4), (7, 0xFF)] {
            let mut b = bueno.clone();
            b[donde] = valor;
            mal(&b);
        }
        mal(&[0xFF; 8]);
        assert_eq!(leer_exacto::<3>(&bueno), Err(Codigo::ArgumentoInvalido));
        assert_eq!(leer_exacto::<5>(&bueno), Err(Codigo::ArgumentoInvalido));
    }

    /// Lo que no cabe en un `ByteArray` se dice antes de reservar. Cuatro partes que son la misma no gastan memoria.
    #[test]
    #[cfg_attr(miri, ignore = "512 MiB")]
    fn el_que_no_cabe() {
        let medio = vec![0u8; 1 << 29];
        let partes = core::iter::repeat_n(Parte::Bytes(&medio), 4);
        assert_eq!(escribir(partes).err(), Some(Codigo::DemasiadoGrande));
    }

    #[test]
    fn una_sola_reserva() {
        let uno = [Parte::Bytes(&[7; 100])];
        fallos::fallar_la(1);
        assert_eq!(escribir(uno.into_iter()).err(), Some(Codigo::SinMemoria));
        let antes = borrados();
        let bloque = escribir(uno.into_iter()).expect("cabe");
        assert_eq!((borrados(), bloque.capacity()), (antes, 108));
        drop(bloque);
        assert_eq!(borrados() - antes, 108, "y se borra");
    }
}
