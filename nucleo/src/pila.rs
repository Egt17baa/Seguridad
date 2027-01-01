// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El borrado de la pila al salir de cada entrada del puente (3.0, parte 3, tarea 3.12; R69, R71 y R74).
//!
//! Los crates de cifrado dejan copias de las claves en la pila, y nadie más que la entrada puede borrarlas. [`con_borrado`] hace el trabajo
//! en su propia función, [`trabajo`], y cuando vuelve llama a [`borrar_pila`], que pone a cero la [`ZONA`] que queda justo debajo: todos
//! los marcos del trabajo, también los de un error o un *panic*, que se atrapan dentro.
//!
//! `#[inline(never)]` solo se le pide al compilador. Lo que lo prueba es `tests/pila.rs`, que busca los secretos después, y
//! `scripts/nucleo/comprobar-pila-so.sh`, que mira en cada `.so` a quién llama cada entrada.
//!
//! **Límites con nombre (R-13):** los registros, y lo que una señal guarde de ellos por debajo de la zona; los marcos por encima de la
//! entrada, que son de quien la llama; las pilas de otros hilos; y una pila en la que la zona no cabe, que se queda como está y se cuenta
//! en [`NO_CABE`].

use core::cell::Cell;
use core::mem::MaybeUninit;
use core::sync::atomic::{AtomicU32, Ordering};

use jni::objects::{JByteArray, JCharArray, JLongArray, JString};
use jni::sys::{jboolean, jint, jlong};

/// Lo que se borra, en bytes: una para todas las entradas y arquitecturas (R69-2). Es la mayor profundidad de las entradas que borran, por
/// 1,5, redondeada a 4 KiB hacia arriba (R74). Por encima de 128 KiB lo decide el director. `scripts/nucleo/pila-entradas.sh` la lee de
/// aquí.
pub(crate) const ZONA: usize = 104 * 1024;

/// Lo que tiene que sobrar debajo de la zona: las páginas que ART protege al final de cada pila, y el marco de una señal que llegue
/// durante el borrado.
const MARGEN: usize = 64 * 1024;

/// Las veces que la zona no cabía en la pila del hilo y no se ha borrado. El canario exige que sean cero.
pub(crate) static NO_CABE: AtomicU32 = AtomicU32::new(0);

mod cerrado {
    pub trait Cerrado {}
}

/// Lo que puede devolver una entrada: nada, un número o una referencia de Java. Está cerrado a estos tipos, para que una clave no pueda
/// salir por valor al marco que nadie borra.
pub(crate) trait SinSecreto: cerrado::Cerrado {}

macro_rules! sin_secreto {
    ($($tipo:ty),*) => {$(
        impl cerrado::Cerrado for $tipo {}
        impl SinSecreto for $tipo {}
    )*};
}
sin_secreto!(
    (),
    jlong,
    jint,
    jboolean,
    JByteArray<'_>,
    JString<'_>,
    JCharArray<'_>,
    JLongArray<'_>
);

/// Hace `f` y borra la pila que ha usado. `f` no puede dejar salir un *panic*: lo atrapa ella (`jni::entrada`).
#[allow(clippy::inline_always)] // En línea en la entrada: su marco, que no se borra, es el de quien solo llama a estas dos.
#[inline(always)]
pub(crate) fn con_borrado<R: SinSecreto>(f: impl FnOnce() -> R) -> R {
    let r = trabajo(f);
    borrar_pila();
    r
}

/// El trabajo de una entrada, en su propio marco: lo que haya en él queda dentro de la zona.
///
/// `extern "C"` para que de aquí no salga un *panic* (cerraría el proceso, como en la entrada): así la entrada no tiene nada más que estas
/// dos llamadas. Solo la llama Rust.
#[allow(improper_ctypes_definitions)]
#[inline(never)]
extern "C" fn trabajo<R: SinSecreto>(f: impl FnOnce() -> R) -> R {
    f()
}

/// Pone a cero los [`ZONA`] bytes de pila que hay debajo de quien llama, si caben. Son dos funciones: en una sola, la pila ya se habría
/// reservado, y tocado, al comprobarlo.
#[inline(never)]
pub(crate) extern "C" fn borrar_pila() {
    #[cfg(feature = "canario")]
    crate::canario::antes_de_borrar();
    let aqui = 0_u8;
    if cabe((&raw const aqui).addr(), suelo()) {
        poner_a_cero();
    } else {
        NO_CABE.fetch_add(1, Ordering::Relaxed);
    }
}

/// Si entre `aqui` y el final de la pila caben la zona y su margen.
fn cabe(aqui: usize, suelo: usize) -> bool {
    aqui.checked_sub(suelo)
        .is_some_and(|queda| queda >= ZONA + MARGEN)
}

/// El borrado: un marco propio de [`ZONA`] bytes, escrito palabra a palabra. Nunca se escribe por debajo del puntero de pila, salvo los 128
/// bytes de la zona roja de `x86_64`, que su ABI da a una función que no llama a otra (las señales la respetan).
#[inline(never)]
fn poner_a_cero() {
    let mut zona = MaybeUninit::<[u64; ZONA / 8]>::uninit();
    let palabras = zona.as_mut_ptr().cast::<u64>();
    for i in 0..ZONA / 8 {
        // SAFETY: `i` es menor que las palabras de `zona`, que es de este marco y está alineada. Volátil, para que el compilador no la
        // quite: nadie la lee después.
        unsafe { palabras.add(i).write_volatile(0) };
    }
}

thread_local! {
    /// El final de la pila de este hilo, o 0 si no se ha mirado.
    static SUELO: Cell<usize> = const { Cell::new(0) };
}

/// Hasta qué dirección llega la pila de este hilo, sin sus páginas de guarda. Se mira una vez por hilo. Si no se sabe, `usize::MAX`: no
/// cabe nada.
fn suelo() -> usize {
    let guardado = SUELO.try_with(Cell::get).unwrap_or(0);
    if guardado != 0 {
        return guardado;
    }
    let mirado = mirar_suelo();
    if let Some(suelo) = mirado {
        // Si el hilo ya está soltando lo suyo, se vuelve a mirar la próxima vez.
        let _ = SUELO.try_with(|s| s.set(suelo));
    }
    o_nada(mirado)
}

/// Lo que se ha mirado o, si no se sabe, el final más alto que hay: no cabe nada.
fn o_nada(mirado: Option<usize>) -> usize {
    mirado.unwrap_or(usize::MAX)
}

/// El final de una pila que empieza en `base`. Su guarda puede estar dentro o fuera de lo que dice `base`, según la libc: se cuenta como
/// dentro.
#[cfg(any(test, all(any(target_os = "android", target_os = "linux"), not(miri))))]
fn sin_la_guarda(base: usize, guarda: usize) -> usize {
    base.saturating_add(guarda)
}

#[cfg(all(any(target_os = "android", target_os = "linux"), not(miri)))]
#[cold]
#[inline(never)]
fn mirar_suelo() -> Option<usize> {
    let mut atributos = MaybeUninit::<libc::pthread_attr_t>::uninit();
    // SAFETY: `pthread_self` es este hilo, que está vivo, y `atributos` es sitio para lo que escribe.
    if unsafe { libc::pthread_getattr_np(libc::pthread_self(), atributos.as_mut_ptr()) } != 0 {
        return None;
    }
    let mut base = core::ptr::null_mut();
    let (mut largo, mut guarda) = (0, 0);
    // SAFETY: `pthread_getattr_np` ha llenado `atributos`, que se sueltan una vez, al final; lo demás son variables de aquí.
    let bien = unsafe {
        let bien = libc::pthread_attr_getstack(atributos.as_ptr(), &raw mut base, &raw mut largo)
            == 0
            && libc::pthread_attr_getguardsize(atributos.as_ptr(), &raw mut guarda) == 0;
        libc::pthread_attr_destroy(atributos.as_mut_ptr());
        bien
    };
    (bien && !base.is_null()).then(|| sin_la_guarda(base.addr(), guarda))
}

/// Miri no tiene pilas de verdad: cabe siempre. En otro sistema no se sabe, y no se borra; el núcleo solo se publica para Android.
#[cfg(not(all(any(target_os = "android", target_os = "linux"), not(miri))))]
#[allow(clippy::unnecessary_wraps)]
fn mirar_suelo() -> Option<usize> {
    cfg!(miri).then_some(1)
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Lo que entra en la pila y en la cuenta, en su propio hilo.
    fn en_un_hilo<R: Send + 'static>(pila: usize, f: impl FnOnce() -> R + Send + 'static) -> R {
        let hilo = std::thread::Builder::new().stack_size(pila).spawn(f);
        hilo.expect("hay hilo").join().expect("acaba")
    }

    #[test]
    fn solo_si_cabe() {
        let suelo = 0x10_0000;
        assert!(cabe(suelo + ZONA + MARGEN, suelo));
        assert!(!cabe(suelo + ZONA + MARGEN - 1, suelo));
        assert!(!cabe(suelo, suelo));
        assert!(!cabe(suelo - 1, suelo), "por debajo del final");
        assert!(!cabe(usize::MAX - 1, o_nada(None)), "no se sabe");
        assert_eq!(o_nada(Some(suelo)), suelo);
        assert_eq!(sin_la_guarda(suelo, 4096), suelo + 4096, "la guarda");
        assert_eq!(sin_la_guarda(usize::MAX - 1, 4096), usize::MAX);
    }

    /// En una pila corta no se borra, no se sale de ella y se cuenta; en una larga, se borra y no se cuenta. Un solo test: la cuenta es de
    /// todo el proceso.
    #[test]
    #[cfg_attr(miri, ignore = "Miri no tiene pilas de verdad")]
    fn en_una_pila_corta_se_apunta() {
        let cuenta = || NO_CABE.load(Ordering::Relaxed);
        let antes = cuenta();
        en_un_hilo(1 << 20, || {
            for _ in 0..3 {
                con_borrado(|| ());
            }
        });
        assert_eq!(cuenta(), antes);
        assert_eq!(en_un_hilo(96 * 1024, || con_borrado(|| 7_i32)), 7);
        assert_eq!(cuenta(), antes + 1);
        // La zona sí cabría; su margen, no. Es lo que la aparta de las páginas que protege ART.
        en_un_hilo(ZONA + 48 * 1024, || con_borrado(|| ()));
        assert_eq!(cuenta(), antes + 2, "sin margen");
    }

    /// El final que se mira es el de la pila de este hilo: por debajo de este marco, en su misma región del mapa del proceso y con sitio para
    /// casi todo lo que se ha pedido. Nada más exacto vale siempre: la región puede llevar dentro la guarda y la pila de al lado (glibc 2.43
    /// con un Linux nuevo), y la pila puede ser la de otro hilo que acabó, más grande.
    #[test]
    #[cfg(target_os = "linux")]
    #[cfg_attr(miri, ignore = "Miri no tiene pilas de verdad")]
    fn el_final_es_el_de_este_hilo() {
        en_un_hilo(1 << 20, || {
            let aqui = 0_u8;
            let aqui = (&raw const aqui).addr();
            let mapa = std::fs::read_to_string("/proc/self/maps").expect("se lee");
            let empieza = mapa.lines().find_map(|l| {
                let (desde, resto) = l.split_once('-')?;
                let hasta = usize::from_str_radix(resto.split_once(' ')?.0, 16).ok()?;
                let desde = usize::from_str_radix(desde, 16).ok()?;
                (desde..hasta).contains(&aqui).then_some(desde)
            });
            let suelo = suelo();
            assert!(empieza.expect("está en una región") <= suelo);
            assert!(suelo < aqui && aqui - suelo > 512 * 1024, "{aqui} {suelo}");
            assert_eq!(SUELO.get(), suelo, "se guarda");
        });
    }

    /// También con Miri: las escrituras son todas de la zona, y lo que devuelve el trabajo llega.
    #[test]
    fn lo_que_devuelve_llega() {
        assert_eq!(con_borrado(|| 1_i64 << 40), 1 << 40);
        assert!(con_borrado(|| true));
        poner_a_cero();
    }
}
