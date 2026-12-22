// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Las entradas de la bóveda y sus copias (tarea 2.6), las de `NucleoBoveda` en Kotlin.
//!
//! Cada una pasa por `super::entrada`, y un secreto entra y sale como dice `mod.rs`.

use core::ffi::c_void;

use jni::objects::{JByteArray, JCharArray, JClass, JIntArray, JLongArray};
use jni::sys::{jint, jlong};
use jni::{Env, EnvUnowned, NativeMethod, jni_str};
use zeroize::Zeroizing;

use super::{copiar_bytes, copiar_bytes_con_sitio, copiar_contrasena, copiar_fijo, entrada};
use crate::error::Codigo;
use crate::formato::sobre::{self, Campos};
use crate::prim::contrasena::Uso;

/// La copia de los campos a la vista de un archivo, que están en `campos` por este orden: la versión, la memoria (KiB),
/// las pasadas, los carriles, la revisión y `masterCheckedAt`.
struct Copia {
    numeros: [jlong; 6],
    formato: Zeroizing<Vec<u8>>,
    sal: Zeroizing<Vec<u8>>,
}

impl Copia {
    fn leer(
        env: &Env<'_>,
        campos: &JLongArray<'_>,
        formato: &JByteArray<'_>,
        sal_texto: &JByteArray<'_>,
    ) -> Result<Self, Codigo> {
        let mut numeros = [0; 6];
        if campos.len(env)? != numeros.len() {
            return Err(Codigo::ArgumentoInvalido);
        }
        campos.get_region(env, 0, &mut numeros)?;
        Ok(Self {
            numeros,
            formato: copiar_bytes(env, formato)?,
            sal: copiar_bytes(env, sal_texto)?,
        })
    }

    /// Los cuatro primeros son `Int` en Kotlin: uno que no cabe es [`Codigo::ArgumentoInvalido`].
    fn campos(&self) -> Result<Campos<'_>, Codigo> {
        let [version, memoria, pasadas, carriles, revision, revisada] = self.numeros;
        let entero = |n: jlong| i32::try_from(n).map_err(|_| Codigo::ArgumentoInvalido);
        Ok(Campos {
            formato: &self.formato,
            version: entero(version)?,
            kdf: (entero(memoria)?, entero(pasadas)?, entero(carriles)?),
            sal: &self.sal,
            revision,
            revisada,
        })
    }
}

/// La clave de los datos. Una que no mide 32 bytes (la que suelta la huella podría) no abre nada: es lo mismo que otra
/// clave, como decía `aead`.
fn copiar_dek(env: &Env<'_>, dek: &JByteArray<'_>) -> Result<Zeroizing<[u8; 32]>, Codigo> {
    copiar_fijo(env, dek).map_err(|e| match e {
        Codigo::ArgumentoInvalido => Codigo::Autenticacion,
        otro => otro,
    })
}

/// La memoria de la app que dice Kotlin; una negativa es ninguna.
fn monton(kib: jlong) -> u64 {
    u64::try_from(kib).unwrap_or(0)
}

/// `NucleoBoveda.bovedaAbrirClave(maestra, sal, montonKiB, campos, formato, salTexto, envuelta)`: la clave de los datos
/// ([`sobre::abrir_clave`]).
extern "system" fn boveda_abrir_clave<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    maestra: JCharArray<'local>,
    sal: JByteArray<'local>,
    monton_kib: jlong,
    campos: JLongArray<'local>,
    formato: JByteArray<'local>,
    sal_texto: JByteArray<'local>,
    envuelta: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let maestra = copiar_contrasena(env, &maestra)?;
        let sal = copiar_fijo(env, &sal)?;
        let copia = Copia::leer(env, &campos, &formato, &sal_texto)?;
        let envuelta = copiar_bytes(env, &envuelta)?;
        let dek = sobre::abrir_clave(
            maestra.exponer(),
            &sal,
            monton(monton_kib),
            &copia.campos()?,
            envuelta,
        )?;
        drop(maestra);
        Ok(env.byte_array_from_slice(&dek)?)
    })
}

/// `NucleoBoveda.bovedaEnvolverClave(maestra, uso, sal, montonKiB, campos, formato, salTexto, dek, nonce)`: la clave de
/// los datos, envuelta con la maestra ([`sobre::envolver_clave`]).
extern "system" fn boveda_envolver_clave<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    maestra: JCharArray<'local>,
    uso: jint,
    sal: JByteArray<'local>,
    monton_kib: jlong,
    campos: JLongArray<'local>,
    formato: JByteArray<'local>,
    sal_texto: JByteArray<'local>,
    dek: JByteArray<'local>,
    nonce: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let uso = Uso::de_derivacion(uso)?;
        let maestra = copiar_contrasena(env, &maestra)?;
        let sal = copiar_fijo(env, &sal)?;
        let copia = Copia::leer(env, &campos, &formato, &sal_texto)?;
        let dek = copiar_dek(env, &dek)?;
        let nonce = copiar_fijo(env, &nonce)?;
        let envuelta = sobre::envolver_clave(
            maestra.exponer(),
            uso,
            &sal,
            monton(monton_kib),
            &copia.campos()?,
            &dek,
            &nonce,
        )?;
        drop((maestra, dek));
        Ok(env.byte_array_from_slice(&envuelta)?)
    })
}

/// `NucleoBoveda.bovedaAbrirDatos(dek, campos, formato, salTexto, sellado, version)`: los datos en claro
/// ([`sobre::abrir_datos`]). `version[0]` recibe la versión con la que abren.
extern "system" fn boveda_abrir_datos<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    dek: JByteArray<'local>,
    campos: JLongArray<'local>,
    formato: JByteArray<'local>,
    sal_texto: JByteArray<'local>,
    sellado: JByteArray<'local>,
    version: JIntArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        if version.len(env)? != 1 {
            return Err(Codigo::ArgumentoInvalido);
        }
        let dek = copiar_dek(env, &dek)?;
        let copia = Copia::leer(env, &campos, &formato, &sal_texto)?;
        let sellado = copiar_bytes(env, &sellado)?;
        let (claro, abierta) = sobre::abrir_datos(&dek, &copia.campos()?, sellado)?;
        drop(dek);
        version.set_region(env, 0, &[abierta])?;
        Ok(env.byte_array_from_slice(&claro)?)
    })
}

/// `NucleoBoveda.bovedaSellarDatos(dek, campos, formato, salTexto, claro, nonce)`: los datos sellados
/// ([`sobre::sellar_datos`]).
extern "system" fn boveda_sellar_datos<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    dek: JByteArray<'local>,
    campos: JLongArray<'local>,
    formato: JByteArray<'local>,
    sal_texto: JByteArray<'local>,
    claro: JByteArray<'local>,
    nonce: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let dek = copiar_dek(env, &dek)?;
        let copia = Copia::leer(env, &campos, &formato, &sal_texto)?;
        let nonce = copiar_fijo(env, &nonce)?;
        let claro = copiar_bytes_con_sitio(env, &claro, sobre::SITIO)?;
        let sellado = sobre::sellar_datos(&dek, &copia.campos()?, claro, &nonce)?;
        drop(dek);
        Ok(env.byte_array_from_slice(&sellado)?)
    })
}

/// Los métodos de `NucleoBoveda`, que [`super::registrar`] registra.
pub(super) fn metodos_boveda() -> Vec<NativeMethod<'static>> {
    vec![
        // SAFETY: (EnvUnowned, JClass, JCharArray, JByteArray, jlong, JLongArray, JByteArray ×3) -> JByteArray, estático
        // `([C[BJ[J[B[B[B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("bovedaAbrirClave"),
                jni_str!("([C[BJ[J[B[B[B)[B"),
                boveda_abrir_clave as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JCharArray, jint, JByteArray, jlong, JLongArray, JByteArray ×4) -> JByteArray,
        // estático `([CI[BJ[J[B[B[B[B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("bovedaEnvolverClave"),
                jni_str!("([CI[BJ[J[B[B[B[B)[B"),
                boveda_envolver_clave as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JByteArray, JLongArray, JByteArray ×3, JIntArray) -> JByteArray, estático
        // `([B[J[B[B[B[I)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("bovedaAbrirDatos"),
                jni_str!("([B[J[B[B[B[I)[B"),
                boveda_abrir_datos as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JByteArray, JLongArray, JByteArray ×4) -> JByteArray, estático
        // `([B[J[B[B[B[B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("bovedaSellarDatos"),
                jni_str!("([B[J[B[B[B[B)[B"),
                boveda_sellar_datos as *mut c_void,
            )
        },
    ]
}
