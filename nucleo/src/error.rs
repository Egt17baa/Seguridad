// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Los códigos de error que cruzan el puente.
//!
//! Rust devuelve códigos, nunca frases: los textos viven en Kotlin (`NucleoTexts.kt`).

/// Un error del núcleo. Sus valores **no cambian nunca**: Kotlin los traduce
/// con `Codigo.de(valor)` y el 0 significa «bien» (no es una variante).
#[repr(i32)]
#[non_exhaustive]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Codigo {
    /// Un fallo interno (también un *panic* capturado en el puente).
    Interno = 1,
    /// No hay memoria para la operación (`try_reserve` falló).
    SinMemoria = 2,
    /// La bóveda se bloqueó mientras se hacía la operación.
    Bloqueada = 3,
    /// Un argumento que llega de Kotlin no es válido.
    ArgumentoInvalido = 4,
    /// Una etiqueta AEAD que no autentica: la clave o los datos no son los
    /// buenos (Kotlin: `CryptoFailure()`).
    Autenticacion = 5,
    /// Una contraseña que no es texto válido para su uso (Kotlin:
    /// `CryptoFailure(PASSWORD_NOT_TEXT)`).
    ContrasenaNoEsTexto = 6,
    /// Unos parámetros de derivación que `checkSane` no acepta (Kotlin:
    /// `CryptoFailure(KDF_PARAMS_INVALID)`).
    KdfParametrosInvalidos = 7,
    /// La memoria de la derivación no cabe en la de la app (Kotlin:
    /// `CryptoFailure(KDF_OUT_OF_MEMORY)`).
    KdfNoCabe = 8,
}

impl Codigo {
    /// El valor que cruza el puente.
    #[must_use]
    pub const fn valor(self) -> i32 {
        self as i32
    }
}

#[cfg(test)]
mod tests {
    use super::Codigo;

    #[test]
    fn codigos_estables() {
        assert_eq!(Codigo::Interno as i32, 1);
        assert_eq!(Codigo::SinMemoria as i32, 2);
        assert_eq!(Codigo::Bloqueada as i32, 3);
        assert_eq!(Codigo::ArgumentoInvalido as i32, 4);
        assert_eq!(Codigo::Autenticacion as i32, 5);
        assert_eq!(Codigo::ContrasenaNoEsTexto as i32, 6);
        assert_eq!(Codigo::KdfParametrosInvalidos as i32, 7);
        assert_eq!(Codigo::KdfNoCabe as i32, 8);
    }
}
