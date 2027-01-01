// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Los textos de la bóveda.

use zeroize::Zeroizing;

use crate::error::Codigo;
use crate::prim::reservar;

/// Un texto de la bóveda, que se pone a cero al soltarse. Es una secuencia de unidades UTF-16, como un `String` de Kotlin,
/// porque admite sustitutos sueltos. Cómo se guarda no sale de este archivo.
///
/// No tiene `Debug`, `Clone` ni `==`: puede ser una contraseña. Para saber si dos son iguales está [`Texto::igual`], y para ordenar
/// ids y etiquetas, [`Texto::comparar`].
pub(crate) struct Texto(Zeroizing<Vec<u16>>);

impl Texto {
    /// El texto vacío, que no reserva nada.
    pub(crate) fn vacio() -> Self {
        Self(Zeroizing::new(Vec::new()))
    }

    /// El que dan `unidades`. Las recorre dos veces, para reservar una sola con el tamaño justo.
    pub(crate) fn de(unidades: impl Iterator<Item = u16> + Clone) -> Result<Self, Codigo> {
        let cuantas = unidades.clone().count();
        let mut v = Zeroizing::new(Vec::new());
        if cuantas > 0 {
            reservar(&mut v, cuantas)?;
            // `take`: nunca crece, aunque la segunda vuelta diera más.
            v.extend(unidades.take(cuantas));
        }
        Ok(Self(v))
    }

    /// El que está en `bytes` en UTF-16LE, como cruza el puente ([`crate::bloque`]).
    pub(crate) fn de_utf16le(bytes: &[u8]) -> Result<Self, Codigo> {
        let (pares, sobra) = bytes.as_chunks();
        if !sobra.is_empty() {
            return Err(Codigo::ArgumentoInvalido);
        }
        Self::de(pares.iter().map(|p| u16::from_le_bytes(*p)))
    }

    /// Sus unidades UTF-16.
    pub(crate) fn unidades(&self) -> impl ExactSizeIterator<Item = u16> + Clone {
        self.0.iter().copied()
    }

    /// Otro igual, con una reserva del tamaño justo; vacío, ninguna.
    pub(crate) fn copiar(&self) -> Result<Self, Codigo> {
        Self::de(self.unidades())
    }

    /// Si los dos son iguales, unidad a unidad. Recorre todo el texto aunque la primera ya no lo sea, porque pueden ser
    /// contraseñas. No promete tiempo constante: se notan los largos y, al comparar entradas, el primer campo distinto. Basta
    /// porque los dos son de la bóveda abierta. Una etiqueta, un MAC o una clave que llegan de fuera se comprueban con la
    /// verificación de su crate, no con esto.
    pub(crate) fn igual(&self, otro: &Self) -> bool {
        let distintas = || {
            let pares = self.unidades().zip(otro.unidades());
            // Sobre lo acumulado, no sobre el `== 0`: así hay que calcularlo entero, y el bucle se puede vectorizar.
            core::hint::black_box(pares.fold(0, |a, (x, y)| a | (x ^ y)))
        };
        self.0.len() == otro.0.len() && distintas() == 0
    }

    pub(crate) fn es_vacio(&self) -> bool {
        self.0.is_empty()
    }

    /// Si es exactamente `otro`. Se para en la primera diferencia: no es para comparar secretos.
    pub(crate) fn es(&self, otro: &str) -> bool {
        self.unidades().eq(otro.encode_utf16())
    }

    /// Un orden cualquiera, siempre el mismo. Se para en la primera diferencia: no es para comparar secretos.
    pub(crate) fn comparar(&self, otro: &Self) -> core::cmp::Ordering {
        self.0.cmp(&otro.0)
    }

    /// En UTF-8, como `toByteArray(Charsets.UTF_8)` de Kotlin: cada sustituto suelto es un `?`.
    pub(crate) fn utf8(&self) -> Result<Zeroizing<Vec<u8>>, Codigo> {
        let largo = caracteres(self.unidades()).map(char::len_utf8).sum();
        let mut v = Zeroizing::new(Vec::new());
        if largo > 0 {
            reservar(&mut v, largo)?;
        }
        for c in caracteres(self.unidades()) {
            v.extend_from_slice(c.encode_utf8(&mut [0; 4]).as_bytes());
        }
        Ok(v)
    }
}

/// Los caracteres de `unidades`, con un `?` por cada sustituto suelto: lo que escribe Java al pasar a UTF-8.
pub(super) fn caracteres(unidades: impl Iterator<Item = u16>) -> impl Iterator<Item = char> {
    char::decode_utf16(unidades).map(|c| c.unwrap_or('?'))
}

#[cfg(test)]
mod tests {
    use core::cmp::Ordering;

    use super::Texto;
    use crate::asignador::pruebas::borrados;
    use crate::error::Codigo;
    use crate::prim::fallos;
    use zeroize::Zeroizing;

    static_assertions::assert_not_impl_any!(Texto: core::fmt::Debug, core::fmt::Display, Clone, PartialEq);

    fn texto(t: &str) -> Texto {
        Texto::de(t.encode_utf16()).expect("cabe")
    }

    #[test]
    fn guarda_cualquier_unidad() {
        let unidades = [0x61, 0xD800, 0, 0xDC00, 0xDC00, 0xFFFF];
        let t = Texto::de(unidades.into_iter()).expect("cabe");
        assert!(t.unidades().eq(unidades));
        assert_eq!(t.unidades().len(), 6);
        // D800, 0: uno suelto. DC00, DC00: dos.
        assert_eq!(**t.utf8().expect("cabe"), *"a?\0??\u{FFFF}".as_bytes());
        let t = texto("ñ€🔐");
        assert_eq!(**t.utf8().expect("cabe"), *"ñ€🔐".as_bytes());
    }

    #[test]
    fn se_compara() {
        assert!(texto("SHA1").es("SHA1"));
        for otro in ["SHA", "SHA11", "sha1", ""] {
            assert!(!texto("SHA1").es(otro), "{otro}");
        }
        assert!(Texto::vacio().es("") && Texto::vacio().es_vacio() && !texto("a").es_vacio());
        assert_eq!(texto("a").comparar(&texto("a")), Ordering::Equal);
        assert_ne!(texto("a").comparar(&texto("b")), Ordering::Equal);
    }

    /// Iguales hasta la última unidad, con sustitutos sueltos y sin confundir lo que en UTF-8 sería el mismo `?`.
    #[test]
    fn iguales() {
        let t = |u: &[u16]| Texto::de(u.iter().copied()).expect("cabe");
        let uno = [0x61, 0xD800, 0x62];
        assert!(t(&uno).igual(&t(&uno)) && t(&[]).igual(&t(&[])));
        for otro in [
            &[0x61, 0xD801, 0x62][..],
            &[0x61, 0xD800, 0x63],
            &[0x63, 0xD800, 0x62],
            &uno[..2],
            &[],
        ] {
            assert!(
                !t(&uno).igual(&t(otro)) && !t(otro).igual(&t(&uno)),
                "{otro:?}"
            );
        }
    }

    /// Una sola diferencia se ve en cualquier sitio de cualquier largo, y dos iguales no se anulan. Hasta 70 unidades, para pasar por
    /// el bucle vectorizado y por lo que le sobra; con Miri, hasta 20, que ahí no hay nada más que ver y tarda minutos.
    #[test]
    fn iguales_en_cada_sitio() {
        let hasta = if cfg!(miri) { 20 } else { 70 };
        for largo in 0..=hasta {
            let uno: Vec<u16> = (0x61..).take(largo).collect();
            let t = |u: &[u16]| Texto::de(u.iter().copied()).expect("cabe");
            let a = t(&uno);
            assert!(a.igual(&t(&uno)), "{largo}");
            for i in 0..largo {
                let bit = 1 << ((largo + i) % 16);
                let mut otro = uno.clone();
                otro[i] ^= bit;
                let b = t(&otro);
                assert!(!a.igual(&b) && !b.igual(&a), "{largo}, {i}");
                if largo > 1 {
                    let j = (i + 1) % largo;
                    otro[j] ^= bit;
                    assert!(!a.igual(&t(&otro)), "{largo}, {i} y {j}");
                }
            }
        }
    }

    #[test]
    fn se_copia() {
        let unidades = [0x61, 0xD800, 0];
        let t = Texto::de(unidades.into_iter()).expect("cabe");
        let copia = t.copiar().expect("cabe");
        drop(t);
        assert!(copia.unidades().eq(unidades));
        fallos::fallar_la(1);
        assert!(Texto::vacio().copiar().expect("no reserva").es_vacio());
        assert_eq!(copia.copiar().err(), Some(Codigo::SinMemoria));
    }

    #[test]
    fn del_puente() {
        let t = Texto::de_utf16le(&[0x61, 0, 0x3D, 0xD8]).expect("vale");
        assert!(t.unidades().eq([0x61, 0xD83D]));
        assert!(Texto::de_utf16le(&[]).expect("vale").es_vacio());
        assert_eq!(
            Texto::de_utf16le(&[0x61, 0, 0]).err(),
            Some(Codigo::ArgumentoInvalido)
        );
    }

    /// Lo de dentro va en el tipo que se borra. El test de abajo no lo ve: el asignador también borra.
    const _: fn(&Texto) -> &Zeroizing<Vec<u16>> = |t| &t.0;

    /// Una sola reserva, del tamaño justo, que se borra entera; vacío, ninguna.
    #[test]
    fn reserva_una_vez_y_se_borra() {
        let antes = borrados();
        let t = texto("contraseña");
        assert_eq!(borrados(), antes, "no ha dejado ninguna copia");
        drop(t);
        assert_eq!(borrados() - antes, 2 * 10);
        fallos::fallar_la(1);
        assert!(Texto::de(core::iter::empty()).is_ok());
        assert_eq!(
            Texto::de([1].into_iter()).err(),
            Some(Codigo::SinMemoria),
            "la primera es esta"
        );
        let t = texto("a");
        fallos::fallar_la(1);
        assert_eq!(t.utf8().err(), Some(Codigo::SinMemoria));
    }
}
