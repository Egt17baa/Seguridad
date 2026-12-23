// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! La prueba de la puerta FA0-10 (tarea 1.6 de la parte 1): solo con la *feature*
//! `prueba-abort`, que nunca va en la `.so` de *release* (la CI lo comprueba con
//! su marcador, `scripts/nucleo/comprobar-so.sh`). La usa solo la variante
//! `pruebaAbort` de la app, que no se publica.
//!
//! [`probar_abort`] pone unos datos inventados en los tres sitios que copia el
//! informe de fallo de Android (el *tombstone*: 256 bytes alrededor de cada
//! registro, también de `sp`, y el valor de cada registro) y cierra el proceso.
//! La pantalla de la variante busca después esos datos en el informe
//! (`ApplicationExitInfo.getTraceInputStream()`). Ningún dato es real (O-8).
//!
//! La `.so` de la variante lleva el cierre sin informe (`cierre.rs`) como la de
//! *release*. El modo [`CONTROL`] lo quita antes de abortar: el control y lo que
//! se mide salen del mismo binario (R6-4).
//!
//! Los patrones se construyen en ejecución, a partir de una semilla que pasa por
//! `black_box`: no están en `.rodata`, así que un acierto en el informe solo
//! puede venir de la memoria viva del proceso, no de la `.so`.

use core::hint::black_box;

use jni::sys::jint;

use crate::cierre;

/// El largo de cada patrón, en bytes. Corto y repetido: las ventanas del
/// informe son de 256 bytes y pueden empezar a mitad de una copia.
pub(crate) const LARGO: usize = 16;

/// El sitio de cada patrón: la pila del marco que aborta.
pub(crate) const PILA: u8 = 1;
/// El montón, con un puntero en un registro.
pub(crate) const MONTON: u8 = 2;
/// El valor de un registro (sus 8 primeros bytes, en *little endian*).
pub(crate) const REGISTRO: u8 = 3;

/// Los modos de [`probar_abort`], los mismos números que `InformeDeCierre.kt`:
/// abortar con los manejadores que había antes de la guarda.
pub(crate) const CONTROL: jint = 0;
/// Abortar con la guarda puesta.
pub(crate) const ABORTAR: jint = 1;
/// Escribir en la dirección cero, con la guarda puesta.
pub(crate) const NULO: jint = 2;
/// Ejecutar la trampa del compilador, con la guarda puesta.
pub(crate) const TRAMPA: jint = 3;

/// El patrón inventado de un `sitio`: `((i·59 + 17 + sitio·31) mod 256) xor 0xA5`.
/// La misma fórmula está en la variante (`app/src/pruebaAbort/…/InformeDeCierre.kt`),
/// y los dos tests fijan los mismos bytes.
pub(crate) fn patron(sitio: u8) -> [u8; LARGO] {
    let s = black_box(sitio).wrapping_mul(31);
    let mut p = [0u8; LARGO];
    for (i, b) in (0u8..).zip(p.iter_mut()) {
        *b = i.wrapping_mul(59).wrapping_add(17).wrapping_add(s) ^ 0xA5;
    }
    p
}

/// El control de Z2-1 (parte 2): si `debug.clavero.sinbusqueda` vale 1, `registrar` (`jni/mod.rs`) no busca antes la clase
/// `OutOfMemoryError`, y `fa0-10.sh` tiene que ver cómo se cierra el proceso con el montón lleno. Esa propiedad solo la pone `adb`.
pub(crate) fn sin_busqueda() -> bool {
    #[cfg(target_os = "android")]
    {
        let mut valor = [0u8; libc::PROP_VALUE_MAX as usize];
        // SAFETY: el nombre acaba en cero y `valor` mide `PROP_VALUE_MAX`, lo más que escribe, con su cero.
        let largo = unsafe {
            libc::__system_property_get(
                c"debug.clavero.sinbusqueda".as_ptr(),
                valor.as_mut_ptr().cast(),
            )
        };
        largo == 1 && valor[0] == b'1'
    }
    #[cfg(not(target_os = "android"))]
    false
}

/// El valor que va en un registro: los 8 primeros bytes del patrón [`REGISTRO`].
pub(crate) fn valor_registro() -> u64 {
    let p = patron(REGISTRO);
    u64::from_le_bytes([p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7]])
}

/// `NucleoNativo.probarAbort(modo)`: pone los patrones en la pila, en el montón y
/// en tres registros que el llamado conserva (x26 a x28 en arm64; r13 a r15 en
/// `x86_64`, el emulador) y provoca el cierre del `modo`. Solo vuelve, sin hacer
/// nada, con un modo que no existe o si el control no puede quitar la guarda.
///
/// El `asm!` va aquí y no en una función aparte: una función que escribe
/// registros que el llamado conserva los restaura al volver, y aquí no se
/// vuelve, así que siguen en esos registros cuando llega la señal.
/// En armeabi-v7a (registros de 32 bits) solo van la pila y el montón: el
/// control positivo se hace en arm64.
#[allow(clippy::needless_pass_by_value)]
pub(crate) extern "system" fn probar_abort<'local>(
    _: jni::EnvUnowned<'local>,
    _: jni::objects::JClass<'local>,
    modo: jint,
) {
    if !matches!(modo, CONTROL | ABORTAR | NULO | TRAMPA)
        || (modo == CONTROL && !cierre::restaurar())
    {
        return;
    }
    let pila = [patron(PILA); 1024 / LARGO];
    let m = patron(MONTON);
    let mut monton = Vec::with_capacity(4096);
    for _ in 0..4096 / LARGO {
        monton.extend_from_slice(&m);
    }
    let registro = valor_registro();
    // Que el compilador no quite las escrituras: el cierre no vuelve y nadie las lee.
    let pila = black_box(&pila);
    let monton = black_box(&monton);
    let registro = black_box(registro);
    #[cfg(target_arch = "aarch64")]
    // SAFETY: solo copia tres valores en x26, x27 y x28 y no desreferencia los
    // punteros ni toca la pila ni las banderas. Es sólido porque: x26-x28 son
    // registros que el llamado conserva (AAPCS64) y no están reservados en
    // Android (x18 sí, y no se toca); al declararlos `out`, el compilador sabe
    // que el bloque los machaca, no guarda nada vivo en ellos a través de él y,
    // como son del llamado, los guarda en el prólogo y los restaura en el
    // epílogo de esta función, así que quien llama no ve el cambio (aquí, además,
    // el proceso se cierra). Van como `out` y no como `lateout` para que el
    // compilador no pueda poner ninguna entrada (`{m}`, `{p}`, `{r}`) en ellos:
    // con `lateout` podría asignar, por ejemplo, `{p}` a x26, y el primer `mov`
    // la pisaría antes de leerla.
    unsafe {
        core::arch::asm!(
            "mov x26, {m}",
            "mov x27, {p}",
            "mov x28, {r}",
            m = in(reg) monton.as_ptr(),
            p = in(reg) pila.as_ptr(),
            r = in(reg) registro,
            out("x26") _,
            out("x27") _,
            out("x28") _,
            options(nostack, preserves_flags),
        );
    }
    #[cfg(target_arch = "x86_64")]
    // SAFETY: lo mismo que en aarch64: r13-r15 son registros que el llamado
    // conserva (System V AMD64), así que con `out` el compilador los guarda y
    // restaura en esta función y no deja nada vivo en ellos; `out` y no
    // `lateout`, para que ninguna entrada caiga en ellos y se pise. No
    // desreferencia los punteros ni toca la pila ni las banderas.
    unsafe {
        core::arch::asm!(
            "mov r13, {m}",
            "mov r14, {p}",
            "mov r15, {r}",
            m = in(reg) monton.as_ptr(),
            p = in(reg) pila.as_ptr(),
            r = in(reg) registro,
            out("r13") _,
            out("r14") _,
            out("r15") _,
            options(nostack, preserves_flags),
        );
    }
    #[cfg(not(any(target_arch = "aarch64", target_arch = "x86_64")))]
    black_box((monton.as_ptr(), pila.as_ptr(), registro));
    match modo {
        NULO => cierre::escribir_en_nulo(),
        TRAMPA => cierre::trampa(),
        _ => {}
    }
    // CONTROL y ABORTAR; detrás de los otros dos no se llega.
    std::process::abort();
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Los mismos bytes que fija `InformeDeCierreTest` en la variante.
    #[test]
    fn los_patrones_son_los_fijados() {
        assert_eq!(
            patron(PILA),
            [
                0x95, 0xCE, 0x03, 0x44, 0xB9, 0xF2, 0x37, 0x68, 0xAD, 0xE6, 0xDB, 0x1C, 0x51, 0x8A,
                0xCF, 0x00
            ]
        );
        assert_eq!(
            patron(MONTON),
            [
                0xEA, 0x2F, 0x60, 0xA5, 0x9E, 0xD3, 0x14, 0x49, 0x82, 0xC7, 0x38, 0x7D, 0xB6, 0xEB,
                0x2C, 0x61
            ]
        );
        assert_eq!(valor_registro(), 0xAE75_30FF_BA41_0CCB);
    }

    #[test]
    fn los_sitios_no_se_confunden() {
        assert_ne!(patron(PILA), patron(MONTON));
        assert_ne!(patron(MONTON), patron(REGISTRO));
        assert_ne!(patron(PILA), patron(REGISTRO));
    }
}
