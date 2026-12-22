// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Argon2id, scrypt y PBKDF2 (3.0, parte 1, tarea 1.5), sobre `argon2`, `scrypt` y `pbkdf2`.
//!
//! - [`comprobar`] repite `KdfParams.checkSane` de `crypto/Crypto.kt:62-79` de `v2.1.2`, que Kotlin sigue aplicando a
//!   las cabeceras antes de leerlas.
//! - La memoria de Argon2 se reserva con [`reservar`] (M-6, DC-6): si no cabe, [`Codigo::SinMemoria`], nunca un aborto.
//! - **La guarda** ([`con_guarda`]): un cerrojo del proceso que **espera**, no falla. Lo decidió el inventario de la
//!   tarea 1.5 (los tests llaman a `argon2id` sin el `KdfLock` de Kotlin); el `KdfLock` de Kotlin sigue siendo el
//!   cerrojo de la app hasta la parte 6.

use std::alloc::{GlobalAlloc, Layout, System};
use std::sync::{Mutex, PoisonError};

use argon2::{Algorithm, Argon2, AssociatedData, Block, ParamsBuilder, Version};
use sha2::{Sha256, Sha512};
use zeroize::Zeroizing;

use crate::error::Codigo;
use crate::prim::contrasena::{Uso, codificar};
use crate::prim::reservar;
use crate::prim::resumen::Resumen;

/// La memoria de Argon2id por defecto, en KiB (`DEFAULT_KDF_MEMORY_KIB`, 64 MiB).
pub(crate) const MEMORIA_POR_DEFECTO_KIB: u32 = 64 * 1024;
/// La memoria más alta que puede pedir una cabecera, en KiB (`MAX_KDF_MEMORY_KIB`, 128 MiB).
pub(crate) const MEMORIA_MAXIMA_KIB: u32 = 128 * 1024;
/// La sal de `argon2id` (`SALT_BYTES`).
pub(crate) const LARGO_SAL: usize = 16;
/// Lo que puede medir la salida de `argon2id` (su `require(length in 4..1024)`).
pub(crate) const SALIDA_ARGON2: core::ops::RangeInclusive<usize> = 4..=1024;
/// Lo que puede medir la salida de scrypt y PBKDF2 (sin llamante en la app todavía: las partes 5 y 6).
pub(crate) const SALIDA_OTRAS: core::ops::RangeInclusive<usize> = 1..=1024;
/// El tope de memoria de scrypt, en bytes: el de `checkScrypt` (`imports/ImportKdf.kt`), 128 MiB, para 128·N·r y
/// para 128·r·p.
const SCRYPT_MAXIMO: u128 = 128 * 1024 * 1024;

/// El coste de Argon2id (`KdfParams`).
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) struct Coste {
    /// La memoria, en KiB.
    pub(crate) memoria_kib: u32,
    /// Las pasadas.
    pub(crate) iteraciones: u32,
    /// Los carriles.
    pub(crate) paralelismo: u32,
}

impl Coste {
    /// El coste que llega del puente (los `Int` de `KdfParams`). Un valor negativo es
    /// [`Codigo::KdfParametrosInvalidos`]: `checkSane` dice eso de él (fuera de `8·p..128 MiB`, `1..10` o `1..4`).
    pub(crate) fn del_puente(
        memoria_kib: i32,
        iteraciones: i32,
        paralelismo: i32,
    ) -> Result<Self, Codigo> {
        let uno = |v: i32| u32::try_from(v).map_err(|_| Codigo::KdfParametrosInvalidos);
        Ok(Self {
            memoria_kib: uno(memoria_kib)?,
            iteraciones: uno(iteraciones)?,
            paralelismo: uno(paralelismo)?,
        })
    }
}

/// `KdfParams.checkSane(heapKiB)` (`crypto/Crypto.kt:62-79`), con la misma fórmula y el mismo orden:
///
/// 1. fuera de las cotas duras (memoria en `8·p..=128 MiB`, iteraciones en `1..=10`, paralelismo en `1..=4`):
///    [`Codigo::KdfParametrosInvalidos`];
/// 2. por encima de 64 MiB y de ¾ de `monton_kib` (`Runtime.maxMemory() / 1024`, pasado desde Kotlin):
///    [`Codigo::KdfNoCabe`]. El coste por defecto siempre cabe.
///
/// En `u64` y `u128` nada desborda. En Kotlin, `8 * parallelism` desborda con un paralelismo enorme y `heapKiB * 3`
/// con un montón por encima de `Long.MAX_VALUE / 3`; lo primero no cambia nada (el paralelismo ya está fuera) y lo
/// segundo no llega nunca (`maxMemory() / 1024` es menor que 2^53).
pub(crate) fn comprobar(coste: &Coste, monton_kib: u64) -> Result<(), Codigo> {
    let m = u64::from(coste.memoria_kib);
    let p = u64::from(coste.paralelismo);
    let fuera = !(8 * p..=u64::from(MEMORIA_MAXIMA_KIB)).contains(&m)
        || !(1..=10).contains(&coste.iteraciones)
        || !(1..=4).contains(&coste.paralelismo);
    if fuera {
        return Err(Codigo::KdfParametrosInvalidos);
    }
    let no_cabe = coste.memoria_kib > MEMORIA_POR_DEFECTO_KIB
        && u128::from(m) > u128::from(monton_kib) * 3 / 4;
    if no_cabe {
        return Err(Codigo::KdfNoCabe);
    }
    Ok(())
}

/// La guarda de derivación: un cerrojo del proceso para las derivaciones de mucha memoria (Argon2id y scrypt).
///
/// - **Espera, no falla.** El `KdfLock` de Kotlin es el cerrojo de la app hasta la parte 6, y en `main` toda derivación
///   lo toma antes; esta guarda nunca tiene a nadie esperando allí. Pero los tests de la JVM llaman a `argon2id` sin él
///   (inventario de la tarea 1.5): una guarda que fallara rompería lo que hoy funciona.
/// - Un *panic* dentro no la envenena para siempre: se recupera con [`PoisonError::into_inner`], porque no protege
///   ningún dato, solo el turno.
/// - Nunca se llama a Kotlin con ella tomada, así que no puede bloquearse con el `KdfLock` de Kotlin.
static GUARDA: Mutex<()> = Mutex::new(());

/// Ejecuta `f` con la guarda tomada; se suelta al salir, también tras un *panic* (el `Drop` del `MutexGuard`).
pub(crate) fn con_guarda<R>(f: impl FnOnce() -> R) -> R {
    let _turno = GUARDA.lock().unwrap_or_else(PoisonError::into_inner);
    #[cfg(test)]
    let _dentro = dentro::Dentro::entrar();
    f()
}

/// Argon2id (RFC 9106, versión 0x13) de `contrasena` (ya codificada en UTF-8) en `salida`, como `argon2id` de
/// `crypto/Crypto.kt` de `v2.1.2`:
///
/// 1. la salida de 4 a 1024 bytes, o [`Codigo::ArgumentoInvalido`] (la sal de 16 bytes la exige el tipo);
/// 2. [`comprobar`];
/// 3. con la guarda, los bloques se reservan con [`reservar`] ([`Codigo::SinMemoria`]) y se derivan con
///    `hash_password_into_with_memory`. Se ponen a cero al soltarse, antes que la guarda.
pub(crate) fn argon2id(
    contrasena: &[u8],
    sal: &[u8; LARGO_SAL],
    coste: &Coste,
    monton_kib: u64,
    salida: &mut [u8],
) -> Result<(), Codigo> {
    if !SALIDA_ARGON2.contains(&salida.len()) {
        return Err(Codigo::ArgumentoInvalido);
    }
    comprobar(coste, monton_kib)?;
    derivar(contrasena, sal, &[], &[], coste, salida)
}

/// La clave de 32 bytes que sale de la contraseña `unidades` (UTF-16), codificada para `uso`, en una llamada que reserva
/// además otras cosas: los formatos y la bóveda. Los errores, en el orden de `argon2id` de Kotlin: los del coste
/// ([`comprobar`]) y [`Codigo::ContrasenaNoEsTexto`].
///
/// Quedarse sin memoria **aquí** es [`Codigo::KdfNoCabe`], no [`Codigo::SinMemoria`]: Kotlin tiene que decir
/// `kdfOutOfMemoryText(p)`, y dar un `OutOfMemoryError` si falta para lo demás de la llamada. No se confunde con el «no
/// cabe» de [`comprobar`], que solo sale por encima de 64 MiB, donde los dos textos son el mismo.
pub(crate) fn derivar_contrasena(
    unidades: &[u16],
    uso: Uso,
    sal: &[u8; LARGO_SAL],
    coste: &Coste,
    monton_kib: u64,
) -> Result<Zeroizing<[u8; 32]>, Codigo> {
    comprobar(coste, monton_kib)?;
    let mut clave = Zeroizing::new([0u8; 32]);
    codificar(unidades, uso)
        .and_then(|utf8| argon2id(&utf8, sal, coste, monton_kib, &mut clave[..]))
        .map_err(|e| match e {
            Codigo::SinMemoria => Codigo::KdfNoCabe,
            otro => otro,
        })?;
    Ok(clave)
}

/// `NucleoNativo.argon2id`: la contraseña `unidades` (UTF-16) se codifica para `uso` y se deriva en la misma llamada,
/// así que su UTF-8 nunca sale de Rust. Recibe los tipos del puente y los comprueba en el orden de `argon2id` de
/// Kotlin: la salida (de 4 a 1024 bytes, o [`Codigo::ArgumentoInvalido`]), el coste ([`Coste::del_puente`] y
/// [`comprobar`]), la contraseña ([`codificar`], [`Codigo::ContrasenaNoEsTexto`]) y, al final, las reservas. Un
/// `monton_kib` negativo es 0 (en Kotlin, `heapKiB * 3 / 4` es negativo y solo cabe el coste por defecto). La
/// contraseña codificada y los bloques se ponen a cero al soltarse; la salida, también si el llamante no la usa.
pub(crate) fn argon2id_del_puente(
    unidades: &[u16],
    uso: Uso,
    sal: &[u8; LARGO_SAL],
    (memoria_kib, iteraciones, paralelismo): (i32, i32, i32),
    monton_kib: i64,
    largo: i32,
) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let largo = usize::try_from(largo).map_err(|_| Codigo::ArgumentoInvalido)?;
    if !SALIDA_ARGON2.contains(&largo) {
        return Err(Codigo::ArgumentoInvalido);
    }
    let coste = Coste::del_puente(memoria_kib, iteraciones, paralelismo)?;
    let monton_kib = u64::try_from(monton_kib).unwrap_or(0);
    comprobar(&coste, monton_kib)?;
    let utf8 = codificar(unidades, uso)?;
    let mut salida = Zeroizing::new(Vec::new());
    reservar(&mut salida, largo)?;
    salida.resize(largo, 0);
    argon2id(&utf8, sal, &coste, monton_kib, &mut salida)?;
    Ok(salida)
}

/// Argon2id en bruto, con secreto y datos asociados, para el vector de la RFC 9106 (`argon2idRaw`, solo de los tests
/// en Kotlin). Está en la `.so` de *release* porque `argon2idRaw` vive en `main`, así que lleva las cotas duras de
/// [`comprobar`] (sin el montón: con un montón infinito solo quedan ellas). La sal, de 8 bytes o más, y los datos
/// asociados, de 32 o menos (los límites del crate), o [`Codigo::ArgumentoInvalido`].
pub(crate) fn argon2id_crudo(
    contrasena: &[u8],
    sal: &[u8],
    secreto: &[u8],
    ad: &[u8],
    coste: &Coste,
    salida: &mut [u8],
) -> Result<(), Codigo> {
    if !SALIDA_ARGON2.contains(&salida.len())
        || sal.len() < argon2::MIN_SALT_LEN
        || ad.len() > AssociatedData::MAX_LEN
    {
        return Err(Codigo::ArgumentoInvalido);
    }
    comprobar(coste, u64::MAX)?;
    derivar(contrasena, sal, secreto, ad, coste, salida)
}

/// La derivación de [`argon2id`] y [`argon2id_crudo`], con los argumentos ya comprobados.
fn derivar(
    contrasena: &[u8],
    sal: &[u8],
    secreto: &[u8],
    ad: &[u8],
    coste: &Coste,
    salida: &mut [u8],
) -> Result<(), Codigo> {
    let mut constructor = ParamsBuilder::new();
    constructor
        .m_cost(coste.memoria_kib)
        .t_cost(coste.iteraciones)
        .p_cost(coste.paralelismo);
    if !ad.is_empty() {
        constructor.data(AssociatedData::new(ad).map_err(|_| Codigo::ArgumentoInvalido)?);
    }
    let params = constructor.build().map_err(|_| Codigo::Interno)?;
    let argon = if secreto.is_empty() {
        Argon2::new(Algorithm::Argon2id, Version::V0x13, params)
    } else {
        Argon2::new_with_secret(secreto, Algorithm::Argon2id, Version::V0x13, params)
            .map_err(|_| Codigo::ArgumentoInvalido)?
    };
    // Como Bouncy Castle, el crate redondea la memoria hacia abajo a un múltiplo de 4·p bloques: se reserva justo eso.
    let n = argon.params().block_count();
    con_guarda(|| {
        let mut bloques: Zeroizing<Vec<Block>> = Zeroizing::new(Vec::new());
        reservar(&mut bloques, n)?;
        bloques.resize(n, Block::default());
        argon
            .hash_password_into_with_memory(contrasena, sal, salida, &mut bloques[..])
            .map_err(|_| Codigo::Interno)
    })
}

/// scrypt (RFC 7914) de `contrasena` y `sal` en `salida`. Sin llamante en la app todavía (partes 5 y 6).
///
/// - [`Codigo::ArgumentoInvalido`]: la salida fuera de 1 a 1024 bytes, `n` que no es potencia de 2 mayor que 1, `r` o
///   `p` a 0, o `n ≥ 2^(16·r)` (RFC 7914 §2; Bouncy Castle lo rechaza y el crate no, a propósito).
/// - [`Codigo::KdfParametrosInvalidos`]: 128·N·r o 128·r·p por encima de 128 MiB, el tope de `checkScrypt`.
/// - **Límite con nombre:** el crate reserva su memoria con `vec!` (`scrypt` 0.12.0, `src/lib.rs:119,133-134`) y no
///   deja dársela (`romix` es privado). Para no abortar, se sondea antes con [`sondear`] lo que va a pedir: lo pide
///   directamente al sistema y lo suelta sin escribirlo ([`Codigo::SinMemoria`] si no cabe); entre la sonda y su
///   reserva otro hilo podría agotar la memoria. Lo que reserva después el crate lo pone a cero al soltarlo el
///   asignador del núcleo (`src/asignador.rs`).
pub(crate) fn scrypt(
    contrasena: &[u8],
    sal: &[u8],
    n: u64,
    r: u32,
    p: u32,
    salida: &mut [u8],
) -> Result<(), Codigo> {
    if !SALIDA_OTRAS.contains(&salida.len()) || n < 2 || !n.is_power_of_two() || r == 0 || p == 0 {
        return Err(Codigo::ArgumentoInvalido);
    }
    if r < 4 && n >= 1u64 << (16 * r) {
        return Err(Codigo::ArgumentoInvalido);
    }
    let r128 = 128 * u128::from(r);
    if r128 * u128::from(n) > SCRYPT_MAXIMO || r128 * u128::from(p) > SCRYPT_MAXIMO {
        return Err(Codigo::KdfParametrosInvalidos);
    }
    let log_n = u8::try_from(n.trailing_zeros()).map_err(|_| Codigo::Interno)?;
    let params = scrypt::Params::new(log_n, r, p).map_err(|_| Codigo::ArgumentoInvalido)?;
    // Lo que el crate reserva a la vez: B (128·r·p), V (128·r·N) y T (128·r). Con los topes de arriba es como mucho
    // 256 MiB + 128·r (unos 320 MiB); cabe en el `usize` y el `isize` de 32 bits, y la conversión está comprobada.
    let sonda = usize::try_from(r128 * (u128::from(n) + u128::from(p) + 1))
        .map_err(|_| Codigo::SinMemoria)?;
    con_guarda(|| {
        sondear(sonda)?;
        scrypt::scrypt(contrasena, sal, &params, salida).map_err(|_| Codigo::ArgumentoInvalido)
    })
}

/// La sonda de [`scrypt`] (R-15): pide `bytes` al sistema y los devuelve **sin escribirlos** (m-1 de la revisión de la
/// 1.5). Va directa a [`System`], no al asignador del núcleo, que pondría a cero el bloque al soltarlo y tocaría así
/// todas sus páginas (con *overcommit*, unos 320 MiB de RSS y un `memset` antes de que el crate empiece). Lo que
/// comprueba es que hay **espacio de direcciones** para la reserva del crate, que en 32 bits (armeabi-v7a) se fragmenta
/// y puede faltar; con *overcommit*, no que haya memoria física. 0 bytes no reserva nada. Un tamaño que no cabe en un
/// [`Layout`] o que el sistema no da es [`Codigo::SinMemoria`]. El reservador de los tests ([`reservar`]) la alcanza.
fn sondear(bytes: usize) -> Result<(), Codigo> {
    #[cfg(any(test, feature = "test-rng"))]
    if crate::prim::fallos::toca_fallar() {
        return Err(Codigo::SinMemoria);
    }
    if bytes == 0 {
        return Ok(());
    }
    let layout = Layout::from_size_align(bytes, 1).map_err(|_| Codigo::SinMemoria)?;
    // SAFETY: `layout` tiene un tamaño distinto de cero (comprobado arriba) y una alineación válida (1), que es lo que
    // pide `GlobalAlloc::alloc`. El bloque no se lee ni se escribe: solo se devuelve abajo.
    //
    // `black_box` (tarea 1.8, R-C): sin él, con el perfil de *release* (el del APK) LLVM quita el par `alloc`/`dealloc`
    // de un bloque que nadie usa y la sonda siempre dice que sí; lo encontró `cargo test --release`
    // (`la_sonda_dice_sin_memoria_si_el_sistema_no_la_da`). Con él, el puntero «se usa» y la reserva se hace. No es una
    // garantía (R8-9): la documentación de `black_box` solo promete el mejor esfuerzo. Lo que sostiene la sonda es ese test,
    // que la CI corre en *release* en 64 bits, x86_64 y aarch64 (`build-apk.yml`, el paso de R-C): si un compilador nuevo
    // la vuelve a quitar, falla.
    let bloque = core::hint::black_box(unsafe { System.alloc(layout) });
    if bloque.is_null() {
        return Err(Codigo::SinMemoria);
    }
    // SAFETY: `bloque` no es nulo y lo acaba de dar `System.alloc` con este mismo `layout`; se libera una sola vez y no
    // se usa después. Nunca se escribió, así que no guarda ningún dato que borrar.
    unsafe { System.dealloc(bloque, layout) };
    Ok(())
}

/// PBKDF2 (RFC 8018) con HMAC-SHA256 ([`Resumen::Sha256`]) o HMAC-SHA512 ([`Resumen::Sha512`]) en `salida`. Otro
/// resumen, 0 iteraciones o una salida fuera de 1 a 1024 bytes es [`Codigo::ArgumentoInvalido`]. No reserva nada ni
/// toma la guarda (unos cientos de bytes en la pila). Sin llamante en la app todavía (partes 5 y 6).
pub(crate) fn pbkdf2(
    alg: Resumen,
    contrasena: &[u8],
    sal: &[u8],
    iteraciones: u32,
    salida: &mut [u8],
) -> Result<(), Codigo> {
    if iteraciones == 0 || !SALIDA_OTRAS.contains(&salida.len()) {
        return Err(Codigo::ArgumentoInvalido);
    }
    match alg {
        Resumen::Sha256 => pbkdf2::pbkdf2_hmac::<Sha256>(contrasena, sal, iteraciones, salida),
        Resumen::Sha512 => pbkdf2::pbkdf2_hmac::<Sha512>(contrasena, sal, iteraciones, salida),
        Resumen::Sha1 | Resumen::Sha3_256 | Resumen::Blake2b512 | Resumen::Blake3_256 => {
            return Err(Codigo::ArgumentoInvalido);
        }
    }
    Ok(())
}

/// Solo en los tests: cuántas derivaciones están dentro de la guarda a la vez, y el máximo visto.
#[cfg(test)]
mod dentro {
    use core::sync::atomic::{AtomicU32, Ordering};

    static AHORA: AtomicU32 = AtomicU32::new(0);
    static MAXIMO: AtomicU32 = AtomicU32::new(0);

    pub(super) struct Dentro;

    impl Dentro {
        pub(super) fn entrar() -> Self {
            let ahora = AHORA.fetch_add(1, Ordering::SeqCst) + 1;
            MAXIMO.fetch_max(ahora, Ordering::SeqCst);
            Self
        }
    }

    impl Drop for Dentro {
        fn drop(&mut self) {
            AHORA.fetch_sub(1, Ordering::SeqCst);
        }
    }

    /// El máximo de derivaciones a la vez dentro de la guarda desde que empezó el proceso de los tests.
    pub(super) fn maximo() -> u32 {
        MAXIMO.load(Ordering::SeqCst)
    }
}

#[cfg(test)]
mod tests {
    use std::alloc::Layout;
    use std::sync::mpsc;
    use std::thread;
    use std::time::Duration;

    use super::{
        Coste, LARGO_SAL, MEMORIA_MAXIMA_KIB, MEMORIA_POR_DEFECTO_KIB, argon2id, argon2id_crudo,
        argon2id_del_puente, comprobar, con_guarda, pbkdf2, scrypt, sondear,
    };
    use crate::error::Codigo;
    use crate::prim::contrasena::{Uso, codificar};
    use crate::prim::fallos;
    use crate::prim::hex;
    use crate::prim::resumen::Resumen;

    const fn coste(memoria_kib: u32, iteraciones: u32, paralelismo: u32) -> Coste {
        Coste {
            memoria_kib,
            iteraciones,
            paralelismo,
        }
    }

    /// Un montón grande: `comprobar` solo mira las cotas duras.
    const MONTON_GRANDE: u64 = 1 << 30;

    /// RFC 9106 §5.3: Argon2id con secreto y datos asociados.
    #[test]
    #[cfg_attr(miri, ignore = "un Argon2id entero es demasiado lento en Miri")]
    fn rfc_9106_argon2id() {
        let mut salida = [0u8; 32];
        argon2id_crudo(
            &[1; 32],
            &[2; 16],
            &[3; 8],
            &[4; 12],
            &coste(32, 3, 4),
            &mut salida,
        )
        .unwrap();
        assert_eq!(
            salida.to_vec(),
            hex("0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659")
        );
    }

    /// La tabla de fronteras de `checkSane` (`crypto/Crypto.kt:62-79`).
    #[test]
    fn comprobar_en_las_fronteras() {
        use Codigo::{KdfNoCabe, KdfParametrosInvalidos as Inv};
        /// Memoria, iteraciones, paralelismo, montón y lo que dice `checkSane`.
        type Caso = (u32, u32, u32, u64, Result<(), Codigo>);
        let casos: &[Caso] = &[
            // La memoria: 8·p - 1, 8·p, 131 072 y 131 073 KiB.
            (7, 1, 1, MONTON_GRANDE, Err(Inv)),
            (8, 1, 1, MONTON_GRANDE, Ok(())),
            (31, 1, 4, MONTON_GRANDE, Err(Inv)),
            (32, 1, 4, MONTON_GRANDE, Ok(())),
            (MEMORIA_MAXIMA_KIB, 1, 1, MONTON_GRANDE, Ok(())),
            (MEMORIA_MAXIMA_KIB + 1, 1, 1, MONTON_GRANDE, Err(Inv)),
            // Las iteraciones: 0, 1, 10 y 11.
            (1024, 0, 1, MONTON_GRANDE, Err(Inv)),
            (1024, 1, 1, MONTON_GRANDE, Ok(())),
            (1024, 10, 1, MONTON_GRANDE, Ok(())),
            (1024, 11, 1, MONTON_GRANDE, Err(Inv)),
            // El paralelismo: 0, 1, 4 y 5.
            (1024, 1, 0, MONTON_GRANDE, Err(Inv)),
            (1024, 1, 1, MONTON_GRANDE, Ok(())),
            (1024, 1, 4, MONTON_GRANDE, Ok(())),
            (1024, 1, 5, MONTON_GRANDE, Err(Inv)),
            // 65 537 KiB con un montón que no lo cabe (¾ de 87 381 es 65 535) y con uno que sí (¾ de 87 383 es 65 537).
            (MEMORIA_POR_DEFECTO_KIB + 1, 1, 1, 87_381, Err(KdfNoCabe)),
            (MEMORIA_POR_DEFECTO_KIB + 1, 1, 1, 87_383, Ok(())),
            // El coste por defecto cabe siempre, también sin montón; fuera de las cotas gana «no válidos».
            (MEMORIA_POR_DEFECTO_KIB, 3, 1, 0, Ok(())),
            (MEMORIA_MAXIMA_KIB, 1, 1, 0, Err(KdfNoCabe)),
            (MEMORIA_MAXIMA_KIB + 1, 1, 1, 0, Err(Inv)),
            (MEMORIA_MAXIMA_KIB, 0, 1, 0, Err(Inv)),
            // Un montón enorme no desborda (en Kotlin, `heapKiB * 3 / 4` es un Long; aquí, u128).
            (MEMORIA_MAXIMA_KIB, 1, 1, u64::MAX, Ok(())),
            // Un paralelismo enorme: 8·p no desborda en u64, y el paralelismo ya está fuera.
            (MEMORIA_MAXIMA_KIB, 1, u32::MAX, MONTON_GRANDE, Err(Inv)),
        ];
        for &(m, t, p, monton, esperado) in casos {
            assert_eq!(
                comprobar(&coste(m, t, p), monton),
                esperado,
                "m={m} t={t} p={p} montón={monton}"
            );
        }
    }

    /// Un valor negativo del puente es «no válidos», como en `checkSane`.
    #[test]
    fn negativos_del_puente() {
        assert_eq!(
            Coste::del_puente(-1, 1, 1),
            Err(Codigo::KdfParametrosInvalidos)
        );
        assert_eq!(
            Coste::del_puente(8, -1, 1),
            Err(Codigo::KdfParametrosInvalidos)
        );
        assert_eq!(
            Coste::del_puente(8, 1, -1),
            Err(Codigo::KdfParametrosInvalidos)
        );
        assert_eq!(
            Coste::del_puente(i32::MIN, i32::MIN, i32::MIN),
            Err(Codigo::KdfParametrosInvalidos)
        );
        assert_eq!(Coste::del_puente(8, 1, 1), Ok(coste(8, 1, 1)));
    }

    /// Lo que `argon2id` rechaza antes de nada (los `require` de Kotlin, `ARGUMENTO_INVALIDO`) y después `comprobar`.
    #[test]
    fn argon2id_rechaza_en_orden() {
        let sal = [0u8; LARGO_SAL];
        for largo in [0, 3, 1025] {
            let mut salida = vec![0u8; largo];
            // Un coste fuera de las cotas no gana a un largo malo, como en Kotlin.
            assert_eq!(
                argon2id(b"pw", &sal, &coste(0, 0, 0), MONTON_GRANDE, &mut salida),
                Err(Codigo::ArgumentoInvalido)
            );
        }
        let mut salida = [0u8; 32];
        assert_eq!(
            argon2id(b"pw", &sal, &coste(7, 1, 1), MONTON_GRANDE, &mut salida),
            Err(Codigo::KdfParametrosInvalidos)
        );
        assert_eq!(
            argon2id(
                b"pw",
                &sal,
                &coste(MEMORIA_POR_DEFECTO_KIB + 1, 1, 1),
                1024,
                &mut salida
            ),
            Err(Codigo::KdfNoCabe)
        );
    }

    /// El puente comprueba en el orden de Kotlin: el largo, el coste, la contraseña; y deriva lo mismo que `argon2id`
    /// sobre la contraseña codificada.
    #[test]
    #[cfg_attr(miri, ignore = "un Argon2id entero es demasiado lento en Miri")]
    fn del_puente_en_orden() {
        let sal = [5u8; LARGO_SAL];
        let suelto = [0x0061u16, 0xDC00];
        let malo = (-1, 1, 1);
        let bueno = (8, 1, 1);
        let monton = i64::from(u32::MAX);
        let error = |u: &[u16], uso, c, m, l| argon2id_del_puente(u, uso, &sal, c, m, l).err();
        assert_eq!(
            error(&suelto, Uso::Nueva, malo, monton, 3),
            Some(Codigo::ArgumentoInvalido)
        );
        assert_eq!(
            error(&suelto, Uso::Nueva, malo, monton, -1),
            Some(Codigo::ArgumentoInvalido)
        );
        assert_eq!(
            error(&suelto, Uso::Nueva, malo, monton, 32),
            Some(Codigo::KdfParametrosInvalidos)
        );
        assert_eq!(
            error(&suelto, Uso::Nueva, (65_537, 1, 1), -5, 32),
            Some(Codigo::KdfNoCabe)
        );
        assert_eq!(
            error(&suelto, Uso::Nueva, bueno, monton, 32),
            Some(Codigo::ContrasenaNoEsTexto)
        );
        // Con un montón negativo, el coste por defecto sigue cabiendo (no se deriva: la contraseña ya falla).
        assert_eq!(
            error(&suelto, Uso::Nueva, (65_536, 1, 1), -5, 32),
            Some(Codigo::ContrasenaNoEsTexto)
        );
        for uso in [Uso::Nueva, Uso::Existente] {
            let unidades: Vec<u16> = "contraseña ✓ 😀".encode_utf16().collect();
            let nuestra = argon2id_del_puente(&unidades, uso, &sal, bueno, monton, 32).unwrap();
            let mut esperada = [0u8; 32];
            let utf8 = codificar(&unidades, uso).unwrap();
            argon2id(&utf8, &sal, &coste(8, 1, 1), u64::MAX, &mut esperada).unwrap();
            assert_eq!(nuestra.as_slice(), &esperada[..]);
        }
        // EXISTENTE abre lo que NUEVA rechaza.
        assert!(argon2id_del_puente(&suelto[..1], Uso::Existente, &sal, bueno, monton, 32).is_ok());
    }

    /// Una derivación pequeña da lo que da el crate a pelo, y los dos largos de la frontera funcionan.
    #[test]
    #[cfg_attr(miri, ignore = "un Argon2id entero es demasiado lento en Miri")]
    fn argon2id_como_el_crate() {
        for largo in [4, 32, 1024] {
            let mut nuestra = vec![0u8; largo];
            argon2id(
                b"contrasena",
                &[7; LARGO_SAL],
                &coste(16, 2, 2),
                MONTON_GRANDE,
                &mut nuestra,
            )
            .unwrap();
            let params = argon2::Params::new(16, 2, 2, None).unwrap();
            let mut suya = vec![0u8; largo];
            argon2::Argon2::new(argon2::Algorithm::Argon2id, argon2::Version::V0x13, params)
                .hash_password_into(b"contrasena", &[7; LARGO_SAL], &mut suya)
                .unwrap();
            assert_eq!(nuestra, suya, "largo {largo}");
        }
    }

    /// Una reserva que falla (los bloques) da `SIN_MEMORIA`, sin abortar; la siguiente llamada funciona.
    #[test]
    #[cfg_attr(miri, ignore = "un Argon2id entero es demasiado lento en Miri")]
    fn sin_memoria_no_aborta() {
        let mut salida = [0u8; 32];
        fallos::fallar_la(1);
        assert_eq!(
            argon2id(
                b"pw",
                &[1; LARGO_SAL],
                &coste(MEMORIA_MAXIMA_KIB, 1, 1),
                MONTON_GRANDE,
                &mut salida
            ),
            Err(Codigo::SinMemoria)
        );
        fallos::fallar_la(1);
        assert_eq!(
            argon2id_crudo(
                b"pw",
                &[1; LARGO_SAL],
                &[],
                &[],
                &coste(8, 1, 1),
                &mut salida
            ),
            Err(Codigo::SinMemoria)
        );
        fallos::fallar_la(1);
        assert_eq!(
            scrypt(b"pw", b"sal", 16, 1, 1, &mut salida),
            Err(Codigo::SinMemoria)
        );
        fallos::fallar_la(0);
        assert_eq!(
            argon2id(
                b"pw",
                &[1; LARGO_SAL],
                &coste(8, 1, 1),
                MONTON_GRANDE,
                &mut salida
            ),
            Ok(())
        );
    }

    /// RFC 7914 §12, los dos primeros vectores.
    #[test]
    #[cfg_attr(miri, ignore = "scrypt entero es demasiado lento en Miri")]
    fn rfc_7914_scrypt() {
        let mut salida = [0u8; 64];
        scrypt(b"", b"", 16, 1, 1, &mut salida).unwrap();
        assert_eq!(
            salida.to_vec(),
            hex(
                "77d6576238657b203b19ca42c18a0497f16b4844e3074ae8dfdffa3fede21442\
                 fcd0069ded0948f8326a753a0fc81f17e8d3e0fb2e0d3628cf35e20c38d18906"
            )
        );
        scrypt(b"password", b"NaCl", 1024, 8, 16, &mut salida).unwrap();
        assert_eq!(
            salida.to_vec(),
            hex(
                "fdbabe1c9d3472007856e7190d01e9fe7c6ad7cbc8237830e77376634b373162\
                 2eaf30d92e22a3886ff109279d9830dac727afb94a83ee6d8360cbdfa2cc0640"
            )
        );
    }

    /// scrypt rechaza lo que no es RFC 7914 o pasa del tope de memoria, antes de reservar.
    #[test]
    fn scrypt_rechaza() {
        let mut salida = [0u8; 32];
        for (n, r, p) in [
            (0, 1, 1),
            (1, 1, 1),
            (15, 1, 1),
            (16, 0, 1),
            (16, 1, 0),
            (1 << 63, 1, 1),
        ] {
            assert_eq!(
                scrypt(b"", b"", n, r, p, &mut salida),
                Err(Codigo::ArgumentoInvalido),
                "{n} {r} {p}"
            );
        }
        // N < 2^(16·r) (RFC 7914 §2, como Bouncy Castle): con r = 1, 2^16 ya no.
        assert_eq!(
            scrypt(b"", b"", 1 << 16, 1, 1, &mut salida),
            Err(Codigo::ArgumentoInvalido)
        );
        // 128·N·r por encima de 128 MiB, y 128·r·p también.
        assert_eq!(
            scrypt(b"", b"", 1 << 18, 8, 1, &mut salida),
            Err(Codigo::KdfParametrosInvalidos)
        );
        assert_eq!(
            scrypt(b"", b"", 16, 1024, 1025, &mut salida),
            Err(Codigo::KdfParametrosInvalidos)
        );
        for largo in [0, 1025] {
            let mut salida = vec![0u8; largo];
            assert_eq!(
                scrypt(b"", b"", 16, 1, 1, &mut salida),
                Err(Codigo::ArgumentoInvalido)
            );
        }
    }

    /// m-1 de la revisión de la 1.5: la sonda pide la memoria al sistema y la devuelve sin escribirla. Un tamaño que no
    /// cabe en un [`Layout`] (por encima de `isize::MAX`) es `SIN_MEMORIA` sin llegar al sistema; 0 no reserva nada.
    /// Corre en Miri. Lo que el sistema no da (un nulo de `System.alloc`) lo recorre
    /// `la_sonda_dice_sin_memoria_si_el_sistema_no_la_da`, fuera de Miri.
    #[test]
    fn la_sonda_no_aborta() {
        assert_eq!(sondear(0), Ok(()));
        assert_eq!(sondear(1 << 20), Ok(()));
        assert_eq!(sondear(usize::MAX), Err(Codigo::SinMemoria));
        assert_eq!(
            sondear(isize::MAX.cast_unsigned() + 1),
            Err(Codigo::SinMemoria)
        );
        // El reservador de los tests también la alcanza (lo usa `sin_memoria_no_aborta` con scrypt).
        fallos::fallar_la(1);
        assert_eq!(sondear(16), Err(Codigo::SinMemoria));
        assert_eq!(sondear(16), Ok(()));
    }

    /// m-5 del repaso de la 1.5 (AD-12): `isize::MAX` bytes caben en un [`Layout`] con alineación 1, así que la sonda
    /// llega a `System.alloc`, y en 64 bits ningún sistema da tanto: el nulo es `SIN_MEMORIA`, no un aborto. Fuera de
    /// Miri, que trata una reserva así como agotamiento de recursos y para en lugar de devolver el nulo.
    ///
    /// Tarea 1.8 (R-C): en 32 bits (armeabi-v7a) `isize::MAX` son 2 GiB − 1, y un proceso de 32 bits sobre un núcleo de
    /// 64 (o `qemu-arm`, en la CI) puede tenerlos: allí solo se pide que no aborte. El nulo en 32 bits lo recorre el
    /// reservador de los tests en [`la_sonda_no_aborta`].
    #[test]
    #[cfg_attr(miri, ignore = "Miri para en vez de devolver un nulo")]
    fn la_sonda_dice_sin_memoria_si_el_sistema_no_la_da() {
        assert!(Layout::from_size_align(isize::MAX.cast_unsigned(), 1).is_ok());
        let respuesta = sondear(isize::MAX.cast_unsigned());
        if cfg!(target_pointer_width = "64") {
            assert_eq!(respuesta, Err(Codigo::SinMemoria));
        } else {
            assert!(matches!(respuesta, Ok(()) | Err(Codigo::SinMemoria)));
        }
    }

    /// PBKDF2-HMAC-SHA256: RFC 7914 §11.
    #[test]
    #[cfg_attr(miri, ignore = "80 000 iteraciones son demasiado lentas en Miri")]
    fn rfc_7914_pbkdf2_sha256() {
        let mut salida = [0u8; 64];
        pbkdf2(Resumen::Sha256, b"passwd", b"salt", 1, &mut salida).unwrap();
        assert_eq!(
            salida.to_vec(),
            hex(
                "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc\
                 49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783"
            )
        );
        pbkdf2(Resumen::Sha256, b"Password", b"NaCl", 80_000, &mut salida).unwrap();
        assert_eq!(
            salida.to_vec(),
            hex(
                "4ddcd8f60b98be21830cee5ef22701f9641a4418d04c0414aeff08876b34ab56\
                 a1d425a1225833549adb841b51c9b3176a272bdebba1d078478f62b397f33c8d"
            )
        );
    }

    /// PBKDF2 solo con SHA-256 y SHA-512, al menos una iteración y una salida de 1 a 1024 bytes.
    #[test]
    fn pbkdf2_rechaza() {
        let mut salida = [0u8; 32];
        for alg in [
            Resumen::Sha1,
            Resumen::Sha3_256,
            Resumen::Blake2b512,
            Resumen::Blake3_256,
        ] {
            assert_eq!(
                pbkdf2(alg, b"", b"", 1, &mut salida),
                Err(Codigo::ArgumentoInvalido)
            );
        }
        assert_eq!(
            pbkdf2(Resumen::Sha512, b"", b"", 0, &mut salida),
            Err(Codigo::ArgumentoInvalido)
        );
        for largo in [0, 1025] {
            let mut salida = vec![0u8; largo];
            assert_eq!(
                pbkdf2(Resumen::Sha256, b"", b"", 1, &mut salida),
                Err(Codigo::ArgumentoInvalido)
            );
        }
        assert_eq!(pbkdf2(Resumen::Sha512, b"", b"", 1, &mut salida), Ok(()));
    }

    /// La guarda **espera**: mientras otro la tiene, una derivación no falla ni corre; cuando la suelta, termina bien.
    /// Corre también en Miri (unos 12 s: un Argon2id de 8 KiB y una pasada), con su detector de carreras.
    #[test]
    fn la_guarda_espera() {
        let (tomada_tx, tomada_rx) = mpsc::channel();
        let (soltar_tx, soltar_rx) = mpsc::channel::<()>();
        let dueno = thread::spawn(move || {
            con_guarda(|| {
                tomada_tx.send(()).unwrap();
                soltar_rx.recv().unwrap();
            });
        });
        tomada_rx.recv().unwrap();
        let (hecho_tx, hecho_rx) = mpsc::channel();
        let otro = thread::spawn(move || {
            let mut salida = [0u8; 32];
            let r = argon2id(
                b"pw",
                &[3; LARGO_SAL],
                &coste(8, 1, 1),
                MONTON_GRANDE,
                &mut salida,
            );
            hecho_tx.send(r.map(|()| salida)).unwrap();
        });
        // Mientras la guarda está tomada, la derivación no ha terminado (ni con error).
        assert!(hecho_rx.recv_timeout(Duration::from_millis(300)).is_err());
        soltar_tx.send(()).unwrap();
        dueno.join().unwrap();
        let salida = hecho_rx.recv().unwrap().unwrap();
        otro.join().unwrap();
        let mut esperado = [0u8; 32];
        argon2id(
            b"pw",
            &[3; LARGO_SAL],
            &coste(8, 1, 1),
            MONTON_GRANDE,
            &mut esperado,
        )
        .unwrap();
        assert_eq!(salida, esperado);
    }

    /// Dos derivaciones nunca corren a la vez: con ocho hilos a la vez, como mucho una está dentro de la guarda.
    #[test]
    #[cfg_attr(miri, ignore = "un Argon2id entero es demasiado lento en Miri")]
    fn la_guarda_excluye() {
        let hilos: Vec<_> = (0u8..8)
            .map(|i| {
                thread::spawn(move || {
                    let mut salida = [0u8; 16];
                    argon2id(
                        &[i],
                        &[i; LARGO_SAL],
                        &coste(64, 1, 1),
                        MONTON_GRANDE,
                        &mut salida,
                    )
                    .unwrap();
                })
            })
            .collect();
        for h in hilos {
            h.join().unwrap();
        }
        assert_eq!(super::dentro::maximo(), 1);
    }

    /// Un *panic* con la guarda tomada no la deja envenenada: la siguiente derivación funciona.
    #[test]
    fn un_panico_no_envenena_la_guarda() {
        // `resume_unwind` no pasa por el *hook* de *panic*: la salida de los tests queda limpia.
        let r = thread::spawn(|| con_guarda(|| std::panic::resume_unwind(Box::new(())))).join();
        assert!(r.is_err());
        // El cerrojo quedó envenenado de verdad, y aun así la guarda se toma.
        assert!(super::GUARDA.is_poisoned());
        assert_eq!(con_guarda(|| 7), 7);
    }
}
