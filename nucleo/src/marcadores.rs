//! Marcadores de las *features* de prueba (I-1).
//!
//! Con `test-rng` o `canario`, la `.so` lleva estas cadenas; la CI
//! (`scripts/nucleo/comprobar-so.sh`) falla si aparece alguna en la `.so` de
//! *release*. `#[used]` impide que el enlazador las quite.

/// Está en la `.so` solo si se compiló con `test-rng`.
#[cfg(feature = "test-rng")]
#[used]
pub static TEST_RNG: [u8; 24] = *b"CLAVERO_FEATURE_TEST_RNG";

/// Está en la `.so` solo si se compiló con `canario`.
#[cfg(feature = "canario")]
#[used]
pub static CANARIO: [u8; 23] = *b"CLAVERO_FEATURE_CANARIO";
