//! Las primitivas del núcleo (3.0, parte 1): solo componen las de `RustCrypto` (DC-3), nunca una propia.

#[cfg_attr(
    not(any(test, feature = "test-rng")),
    expect(
        dead_code,
        reason = "tarea 1.2: solo la usa la entrada de prueba hasta las derivaciones de la tarea 1.5"
    )
)]
pub(crate) mod contrasena;
