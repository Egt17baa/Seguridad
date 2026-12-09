//! Las primitivas del núcleo (3.0, parte 1): solo componen las de `RustCrypto` (DC-3), nunca una propia.

#[cfg_attr(
    not(any(test, feature = "test-rng")),
    expect(
        dead_code,
        reason = "task 1.2: only the test entry uses it until the derivations of task 1.5"
    )
)]
pub(crate) mod contrasena;
