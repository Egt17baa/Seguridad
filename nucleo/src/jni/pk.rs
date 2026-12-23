// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Las entradas de las identidades, los mensajes, las firmas y las tarjetas (desde la tarea 2.8), las de `NucleoPk` en Kotlin.
//!
//! Cada una pasa por `super::entrada`, y un secreto entra y sale como dice `mod.rs`.

use core::ffi::c_void;

use jni::objects::{JByteArray, JClass};
use jni::sys::{jboolean, jlong};
use jni::{Env, EnvUnowned, NativeMethod, jni_str};
use zeroize::Zeroizing;

use super::{anadir_bytes, copiar_bytes, copiar_fijo, entrada};
use crate::error::Codigo;
use crate::manejador::Tabla;
use crate::pk::firma::verificar;
use crate::pk::identidad::{Identidad, huella};
use crate::prim::reservar;

/// Las identidades abiertas. Kotlin tiene el número (`Identity`) y lo suelta en su `close()`.
static IDENTIDADES: Tabla<Identidad> = Tabla::nueva();

/// Lo que se firma: `etiqueta` (que ya acaba en su byte 0) y `datos` detrás, en una sola reserva.
fn copiar_etiquetado(
    env: &Env<'_>,
    etiqueta: &JByteArray<'_>,
    datos: &JByteArray<'_>,
) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let (n, m) = (etiqueta.len(env)?, datos.len(env)?);
    let mut mensaje = Zeroizing::new(Vec::new());
    reservar(&mut mensaje, n.checked_add(m).ok_or(Codigo::SinMemoria)?)?;
    anadir_bytes(env, etiqueta, n, &mut mensaje)?;
    anadir_bytes(env, datos, m, &mut mensaje)?;
    Ok(mensaje)
}

/// `NucleoPk.identidadNueva(semilla, ed, kem)`: el número de la identidad de `semilla` (32 bytes). Escribe sus claves
/// públicas en `ed` (32) y `kem` (1216) antes de guardarla: si algo falla, no queda ninguna.
extern "system" fn identidad_nueva<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    semilla: JByteArray<'local>,
    ed: JByteArray<'local>,
    kem: JByteArray<'local>,
) -> jlong {
    entrada(&mut env, |env| {
        if ed.len(env)? != 32 || kem.len(env)? != 1216 {
            return Err(Codigo::ArgumentoInvalido);
        }
        let semilla = copiar_fijo(env, &semilla)?;
        let identidad = Identidad::desde_semilla(&semilla)?;
        drop(semilla);
        ed.set_region(env, 0, &identidad.ed().map(u8::cast_signed))?;
        kem.set_region(env, 0, &identidad.kem().map(u8::cast_signed))?;
        IDENTIDADES.meter(identidad)
    })
}

/// `NucleoPk.identidadFirmar(id, etiqueta, datos)`: la firma de Ed25519 (64 bytes) de `etiqueta ‖ datos`.
extern "system" fn identidad_firmar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    etiqueta: JByteArray<'local>,
    datos: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let mensaje = copiar_etiquetado(env, &etiqueta, &datos)?;
        let firma = IDENTIDADES.con(id, |identidad| Ok(identidad.firmar(&mensaje)))?;
        drop(mensaje);
        Ok(env.byte_array_from_slice(&firma)?)
    })
}

/// `NucleoPk.identidadSoltar(id)`: borra la identidad. Espera a la firma que esté en curso.
extern "system" fn identidad_soltar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
) {
    entrada(&mut env, |_| {
        IDENTIDADES.soltar(id);
        Ok(())
    });
}

/// `NucleoPk.firmaVerificar(ed, etiqueta, datos, firma)`: si `firma` es la de `etiqueta ‖ datos` con la clave `ed`
/// ([`verificar`]).
extern "system" fn firma_verificar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    ed: JByteArray<'local>,
    etiqueta: JByteArray<'local>,
    datos: JByteArray<'local>,
    firma: JByteArray<'local>,
) -> jboolean {
    entrada(&mut env, |env| {
        let ed = copiar_bytes(env, &ed)?;
        let firma = copiar_bytes(env, &firma)?;
        let mensaje = copiar_etiquetado(env, &etiqueta, &datos)?;
        Ok(verificar(&ed, &mensaje, &firma))
    })
}

/// `NucleoPk.huella(ed, kem)`: la huella de dos claves públicas, en ASCII ([`huella`]).
extern "system" fn huella_entrada<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    ed: JByteArray<'local>,
    kem: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let ed = copiar_fijo(env, &ed)?;
        let kem = copiar_fijo(env, &kem)?;
        Ok(env.byte_array_from_slice(&huella(&ed, &kem))?)
    })
}

/// Los métodos de `NucleoPk`, que [`super::registrar`] registra.
pub(super) fn metodos_pk() -> Vec<NativeMethod<'static>> {
    vec![
        // SAFETY: (EnvUnowned, JClass, JByteArray ×3) -> jlong, estático
        // `([B[B[B)J`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("identidadNueva"),
                jni_str!("([B[B[B)J"),
                identidad_nueva as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, JByteArray ×2) -> JByteArray, estático
        // `(J[B[B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("identidadFirmar"),
                jni_str!("(J[B[B)[B"),
                identidad_firmar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong) -> (), estático
        // `(J)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("identidadSoltar"),
                jni_str!("(J)V"),
                identidad_soltar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JByteArray ×4) -> jboolean, estático
        // `([B[B[B[B)Z`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("firmaVerificar"),
                jni_str!("([B[B[B[B)Z"),
                firma_verificar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JByteArray ×2) -> JByteArray, estático
        // `([B[B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("huella"),
                jni_str!("([B[B)[B"),
                huella_entrada as *mut c_void,
            )
        },
    ]
}
