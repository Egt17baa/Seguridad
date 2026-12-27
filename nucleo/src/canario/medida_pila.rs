// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Cuánto baja la pila en cada entrada del puente (3.0, parte 3, tarea 3.5, paso 2; R71): solo en la variante `canario`.
//!
//! `tests/pila.rs` mide el núcleo sin el puente. Aquí se mide la `.so`, con sus entradas y con lo que baja Android dentro de cada
//! llamada de JNI. Kotlin (`PilaDelPuente.kt`) llama, desde la misma función y seguidas, a [`pintar`], a la entrada y a [`leer`]: las
//! tres empiezan a la misma altura, y [`leer`] da los bytes que hay desde ahí hasta el marco más hondo que la entrada ha escrito, o,
//! si se le pide, hasta la palabra más honda.
//!
//! La altura se toma dentro del marco de [`pintar`], unas pocas palabras por debajo de quien llama: eso es lo que se mide de menos.
//!
//! No busca secretos ni cambia ninguna entrada. El hilo tiene que tener una pila de más de 1 MiB (`PilaDelPuente.kt` pide 4).

use core::ffi::c_void;
use core::hint::black_box;
use core::mem::MaybeUninit;
use core::ptr;
use core::sync::atomic::{AtomicUsize, Ordering};

use jni::objects::{JByteArray, JClass};
use jni::sys::{jboolean, jint};
use jni::{Env, EnvUnowned, NativeMethod, jni_str};

use crate::error::Codigo;
use crate::jni::entrada;

/// Lo que se pinta debajo de quien llama. La mayor profundidad conocida no llega a la cuarta parte.
const VENTANA: usize = 512 * 1024;
/// Lo que no se pinta, justo debajo: ahí están los marcos de [`pintar`] y de [`leer`]. Una profundidad menor sale como esta.
const MARGEN: usize = 4096;
const PALABRA: usize = size_of::<usize>();
const PINTURA: usize = usize::from_ne_bytes([0xC7; PALABRA]);
/// Cuántas palabras distintas hacen falta, en las [`JUNTAS`] siguientes, para que sean marcos. `HotSpot` escribe una en cada página de
/// las que hay debajo de cada método, para ver si queda pila, y caen varias cerca. ART solo las lee, y ahí vale también la medida sin
/// este filtro: un marco hondo que escriba pocas palabras no lo pasa, y se mediría de menos.
const DISTINTAS: usize = 16;
const JUNTAS: usize = 128;

/// La altura a la que se pintó.
static ALTURA: AtomicUsize = AtomicUsize::new(0);

/// `NucleoPila.pintar()`: pinta la pila de este hilo por debajo de aquí.
extern "system" fn pintar<'local>(_: EnvUnowned<'local>, _: JClass<'local>) {
    let aqui = 0usize;
    let altura = ptr::from_ref(black_box(&aqui)).expose_provenance();
    ALTURA.store(altura, Ordering::Relaxed);
    let mut en = altura - VENTANA;
    while en < altura - MARGEN {
        // SAFETY: `en` está alineada, porque `altura` es la dirección de un `usize` y `VENTANA` es múltiplo de su tamaño. Está en la pila
        // de este hilo, que mide más que `VENTANA`, y por debajo de todos los marcos vivos: el de esta función y el de la escritura caben en
        // `MARGEN`. Nadie guarda nada ahí.
        unsafe { ptr::with_exposed_provenance_mut::<usize>(en).write_volatile(PINTURA) };
        en += PALABRA;
    }
}

/// `NucleoPila.leer(todo)`: los bytes desde donde se pintó hasta el marco más hondo que se ha escrito después, o, con `todo`, hasta la
/// palabra más honda, sin filtro; [`MARGEN`] si no llega.
extern "system" fn leer<'local>(_: EnvUnowned<'local>, _: JClass<'local>, todo: jboolean) -> jint {
    let altura = ALTURA.load(Ordering::Relaxed);
    let fin = altura - MARGEN;
    let distinta = |en: usize| {
        // SAFETY: lo mismo que en `pintar`, que ha escrito antes todas estas palabras.
        en < fin && unsafe { ptr::with_exposed_provenance::<usize>(en).read_volatile() } != PINTURA
    };
    let mut en = altura - VENTANA;
    while en < fin {
        if distinta(en) {
            let mut n = 0;
            let mut i = 0;
            while i < JUNTAS {
                n += usize::from(distinta(en + i * PALABRA));
                i += 1;
            }
            if todo || n >= DISTINTAS {
                break;
            }
        }
        en += PALABRA;
    }
    jint::try_from(altura - en).unwrap_or(-1)
}

/// Lo que ocupan en su marco las cuatro que siguen, para que lo que baja Android quede por debajo de [`MARGEN`].
const LASTRE: usize = 2 * MARGEN;

/// Llama a `f` con [`LASTRE`] bytes ocupados por encima.
fn con_lastre<R>(f: impl FnOnce() -> Result<R, Codigo>) -> Result<R, Codigo> {
    let lastre = [0u8; LASTRE];
    black_box(&lastre);
    let sale = f()?;
    black_box(&lastre);
    Ok(sale)
}

/// `NucleoPila.vacia()`: una entrada que no hace nada. Lo que las otras tres bajen de más es de su llamada de JNI.
extern "system" fn vacia<'local>(mut env: EnvUnowned<'local>, _: JClass<'local>) {
    entrada(&mut env, |_| con_lastre(|| Ok(())));
}

/// `NucleoPila.region(array)`: un solo `GetByteArrayRegion`, de 16 bytes.
extern "system" fn region<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    array: JByteArray<'local>,
) {
    entrada(&mut env, |env| {
        con_lastre(|| {
            let mut trozo = [0i8; 16];
            array.get_region(env, 0, &mut trozo)?;
            black_box(&trozo);
            Ok(())
        })
    });
}

/// `NucleoPila.ponerRegion(array)`: un solo `SetByteArrayRegion`, de 16 bytes.
extern "system" fn poner_region<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    array: JByteArray<'local>,
) {
    entrada(&mut env, |env| {
        con_lastre(|| Ok(array.set_region(env, 0, black_box(&[1i8; 16]))?))
    });
}

/// `NucleoPila.nuevo()`: un solo `NewByteArray` y su copia, de 16 bytes: como sale un resultado.
extern "system" fn nuevo<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        con_lastre(|| Ok(env.byte_array_from_slice(black_box(&[1u8; 16]))?))
    })
}

/// Lo que ocupa [`fondo`].
const FONDO: usize = 64 * 1024;

/// `NucleoPila.fondo()`: el control. Baja [`FONDO`] bytes, y eso tiene que dar [`leer`].
extern "system" fn fondo<'local>(_: EnvUnowned<'local>, _: JClass<'local>) {
    #[allow(clippy::large_stack_arrays)] // Es lo que se quiere.
    black_box(&mut [0x5Au8; FONDO]);
}

/// `NucleoPila.disperso()`: el otro control. Baja [`FONDO`] bytes y solo escribe en el fondo una palabra: [`leer`] solo la ve sin filtro.
extern "system" fn disperso<'local>(_: EnvUnowned<'local>, _: JClass<'local>) {
    let mut hueco = MaybeUninit::<[usize; FONDO / PALABRA]>::uninit();
    let fondo = black_box(&mut hueco).as_mut_ptr().cast::<usize>();
    // SAFETY: la primera palabra de `hueco`, alineada y dentro de él.
    unsafe { fondo.write_volatile(1) };
}

/// Registra los métodos de `app.seguridad.canario.NucleoPila`, que solo está en la variante.
pub(super) fn registrar(env: &mut Env<'_>) -> Result<(), Codigo> {
    let clase = env.find_class(jni_str!("app/seguridad/canario/NucleoPila"))?;
    let metodos = [
        // SAFETY: (EnvUnowned, JClass) -> (), estático `()V`.
        unsafe {
            NativeMethod::from_raw_parts(jni_str!("pintar"), jni_str!("()V"), pintar as *mut c_void)
        },
        // SAFETY: (EnvUnowned, JClass, jboolean) -> jint, estático `(Z)I`.
        unsafe {
            NativeMethod::from_raw_parts(jni_str!("leer"), jni_str!("(Z)I"), leer as *mut c_void)
        },
        // SAFETY: (EnvUnowned, JClass) -> (), estático `()V`.
        unsafe {
            NativeMethod::from_raw_parts(jni_str!("vacia"), jni_str!("()V"), vacia as *mut c_void)
        },
        // SAFETY: (EnvUnowned, JClass, JByteArray) -> (), estático `([B)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("region"),
                jni_str!("([B)V"),
                region as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JByteArray) -> (), estático `([B)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("ponerRegion"),
                jni_str!("([B)V"),
                poner_region as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass) -> JByteArray, estático `()[B`.
        unsafe {
            NativeMethod::from_raw_parts(jni_str!("nuevo"), jni_str!("()[B"), nuevo as *mut c_void)
        },
        // SAFETY: (EnvUnowned, JClass) -> (), estático `()V`.
        unsafe {
            NativeMethod::from_raw_parts(jni_str!("fondo"), jni_str!("()V"), fondo as *mut c_void)
        },
        // SAFETY: (EnvUnowned, JClass) -> (), estático `()V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("disperso"),
                jni_str!("()V"),
                disperso as *mut c_void,
            )
        },
    ];
    // SAFETY: cada método apunta a una función con la firma que declara (comprobado en su línea), y la clase es la que los declara.
    unsafe { env.register_native_methods(&clase, &metodos)? };
    Ok(())
}
