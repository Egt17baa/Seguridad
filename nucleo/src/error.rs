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
    }
}
