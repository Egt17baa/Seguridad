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
    /// La cabecera es más corta que lo fijo o no empieza por la marca «SG».
    FormatoNoCompatible = 9,
    /// La versión del formato no es la 1.
    FormatoVersion = 10,
    /// La cabecera es de otra clase de dato: un archivo donde se espera un
    /// texto, un texto donde se espera un archivo, o un tipo que no existe.
    /// Qué tipo trae lo dice el byte 3 de la cabecera, no este código.
    FormatoOtroTipo = 11,
    /// El cifrado de la cabecera no es ninguno de los seis.
    AlgoritmoDesconocido = 12,
    /// La derivación de la cabecera no es ni la 1 ni la 3 (la 2, antigua, tampoco
    /// se admite).
    DerivacionDesconocida = 13,
    /// El texto no empieza por el prefijo de su formato.
    SinPrefijo = 14,
    /// El Base64url del texto está incompleto o dañado.
    Danado = 15,
    /// Se cifró con una contraseña y se intenta abrir con una clave.
    PideContrasena = 16,
    /// Se cifró con una clave y se intenta abrir con una contraseña.
    PideClave = 17,
    /// El dato pasa del tope de su formato (un archivo con demasiados trozos).
    DemasiadoGrande = 18,
    /// El mensaje o el archivo es para otra identidad.
    NoEsParaTi = 19,
    /// El mensaje trae marcas que esta versión no conoce.
    MarcasDesconocidas = 20,
    /// El texto pasa del tope de su formato.
    DemasiadoLargo = 21,
    /// Lo descifrado no es texto válido.
    TextoNoValido = 22,
    /// La firma no corresponde a esa clave y ese contenido.
    FirmaNoValida = 23,
    /// El nombre no es UTF-8 o no está en NFC (el largo es [`Codigo::DemasiadoLargo`]; vacío se admite).
    NombreNoValido = 24,
    /// El nombre tiene caracteres que no se admiten.
    NombreCaracteres = 25,
    /// La clave pública no es válida.
    ClavePublicaNoValida = 26,
    /// Hay texto después de la firma.
    TextoTrasLaFirma = 27,
    /// Los datos de una copia pasan de sus topes o tienen una forma que ninguna versión escribe.
    CopiaConMalaForma = 28,
    /// Lo que se iba a guardar pasa de un límite de la bóveda; cuál, lo dice el detalle (`boveda::limites::Limite`).
    NoCabe = 29,
    /// La entrada, el adjunto o la carpeta ya no está en la bóveda.
    YaNoEsta = 30,
    /// Hay otro borrador, el borrador no es el que se dice o la revisión no es la esperada.
    CambioMientras = 31,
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
        assert_eq!(Codigo::FormatoNoCompatible as i32, 9);
        assert_eq!(Codigo::FormatoVersion as i32, 10);
        assert_eq!(Codigo::FormatoOtroTipo as i32, 11);
        assert_eq!(Codigo::AlgoritmoDesconocido as i32, 12);
        assert_eq!(Codigo::DerivacionDesconocida as i32, 13);
        assert_eq!(Codigo::SinPrefijo as i32, 14);
        assert_eq!(Codigo::Danado as i32, 15);
        assert_eq!(Codigo::PideContrasena as i32, 16);
        assert_eq!(Codigo::PideClave as i32, 17);
        assert_eq!(Codigo::DemasiadoGrande as i32, 18);
        assert_eq!(Codigo::NoEsParaTi as i32, 19);
        assert_eq!(Codigo::MarcasDesconocidas as i32, 20);
        assert_eq!(Codigo::DemasiadoLargo as i32, 21);
        assert_eq!(Codigo::TextoNoValido as i32, 22);
        assert_eq!(Codigo::FirmaNoValida as i32, 23);
        assert_eq!(Codigo::NombreNoValido as i32, 24);
        assert_eq!(Codigo::NombreCaracteres as i32, 25);
        assert_eq!(Codigo::ClavePublicaNoValida as i32, 26);
        assert_eq!(Codigo::TextoTrasLaFirma as i32, 27);
        assert_eq!(Codigo::CopiaConMalaForma as i32, 28);
        assert_eq!(Codigo::NoCabe as i32, 29);
        assert_eq!(Codigo::YaNoEsta as i32, 30);
        assert_eq!(Codigo::CambioMientras as i32, 31);
    }
}
