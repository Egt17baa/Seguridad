// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Las entradas de `SG1:` y `.sgenc` (tareas 2.4 y 2.5), las de `NucleoFormatos` en Kotlin.
//!
//! Cada una pasa por `super::entrada`, y un secreto entra y sale como dice `mod.rs`.

use core::ffi::c_void;

use jni::objects::{JByteArray, JCharArray, JClass};
use jni::sys::{jboolean, jint, jlong};
use jni::{Env, EnvUnowned, NativeMethod, jni_str};
use zeroize::Zeroizing;

use super::{
    anadir_tramo, copiar_bytes, copiar_bytes_con_sitio, copiar_contrasena, copiar_fijo,
    copiar_utf16, entrada, escribir_tramo,
};
use crate::error::Codigo;
use crate::formato::cabecera::{
    Cabecera, Clase, Derivacion, LARGO_ARCHIVO, Nonce, Secreta, derivar,
};
use crate::formato::flujo::{De, Flujo, Sentido};
use crate::formato::texto;
use crate::manejador::Tabla;
use crate::prim::aead::Alg;
use crate::prim::contrasena::Uso;
use crate::prim::kdf::Coste;
use crate::secreto::Secreto;

/// Los archivos a medio cifrar o abrir, también los de un contacto (`super::pk`). Cada entrada dice de qué clase es el flujo que espera
/// (I-1), menos [`flujo_lote`], que vale para las dos.
pub(super) static FLUJOS: Tabla<Flujo> = Tabla::nueva();

/// La copia del secreto que llega de Kotlin (`tipo` 0, una contraseña; 1, una clave de 32 bytes). El array es de quien
/// llama: ni se cambia ni se borra.
enum Copia {
    Contrasena(Secreto<Vec<u16>>),
    Clave(Zeroizing<[u8; 32]>),
}

impl Copia {
    /// Otro `tipo`, el array que falta o una clave de otro largo es [`Codigo::ArgumentoInvalido`].
    fn leer(
        env: &Env<'_>,
        tipo: jint,
        contrasena: &JCharArray<'_>,
        clave: &JByteArray<'_>,
    ) -> Result<Self, Codigo> {
        match tipo {
            0 if !contrasena.is_null() => copiar_contrasena(env, contrasena).map(Self::Contrasena),
            1 if !clave.is_null() => copiar_fijo(env, clave).map(Self::Clave),
            _ => Err(Codigo::ArgumentoInvalido),
        }
    }

    fn para(&self, uso: Uso) -> Secreta<'_> {
        match self {
            Self::Contrasena(unidades) => Secreta::Contrasena(unidades.exponer(), uso),
            Self::Clave(clave) => Secreta::Clave(clave),
        }
    }
}

/// La memoria de la app que dice Kotlin; una negativa es ninguna.
fn monton(kib: jlong) -> u64 {
    u64::try_from(kib).unwrap_or(0)
}

/// `NucleoFormatos.textoCifrar(claro, tipo, contrasena, clave, alg, memoriaKiB, iteraciones, paralelismo, montonKiB, sal,
/// nonce)`: el token de `claro`, en ASCII ([`texto::cifrar`]).
extern "system" fn texto_cifrar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    claro: JByteArray<'local>,
    tipo: jint,
    contrasena: JCharArray<'local>,
    clave: JByteArray<'local>,
    alg: jint,
    memoria_kib: jint,
    iteraciones: jint,
    paralelismo: jint,
    monton_kib: jlong,
    sal: JByteArray<'local>,
    nonce: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let alg = Alg::de(alg)?;
        let copia = Copia::leer(env, tipo, &contrasena, &clave)?;
        let derivacion = match copia {
            Copia::Contrasena(_) => {
                Derivacion::Argon2id(Coste::del_puente(memoria_kib, iteraciones, paralelismo)?)
            }
            Copia::Clave(_) => Derivacion::Directa,
        };
        let cabecera = Cabecera {
            alg,
            derivacion,
            sal: *copiar_fijo(env, &sal)?,
            nonce: Nonce::Texto(*copiar_fijo(env, &nonce)?),
        };
        let claro = copiar_bytes_con_sitio(env, &claro, alg.etiquetas())?;
        let secreta = copia.para(Uso::Nueva);
        let token = texto::cifrar(claro, &cabecera, &secreta, monton(monton_kib))?;
        drop(copia);
        Ok(env.byte_array_from_slice(&token)?)
    })
}

/// `NucleoFormatos.textoAbrir(token, tipo, contrasena, clave, montonKiB)`: los bytes que guarda un token
/// ([`texto::decodificar`] y [`texto::abrir`]).
extern "system" fn texto_abrir<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    token: JCharArray<'local>,
    tipo: jint,
    contrasena: JCharArray<'local>,
    clave: JByteArray<'local>,
    monton_kib: jlong,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        // El token mide el doble en UTF-16: se suelta antes de derivar.
        let sellado = texto::decodificar(copiar_utf16(env, &token)?.exponer())?;
        let copia = Copia::leer(env, tipo, &contrasena, &clave)?;
        let claro = texto::abrir(sellado, &copia.para(Uso::Existente), monton(monton_kib))?;
        drop(copia);
        Ok(env.byte_array_from_slice(&claro)?)
    })
}

/// Lo común de `flujoNuevoCifrar` y `flujoNuevoAbrir`: lee la cabecera ([`Cabecera::leer`]), deriva la clave, expande las
/// del cifrado y da el número del flujo. La clave no sobrevive a la llamada; las expandidas, hasta `flujoSoltar`.
fn flujo_nuevo(
    env: &Env<'_>,
    sentido: Sentido,
    cabecera: &JByteArray<'_>,
    tipo: jint,
    contrasena: &JCharArray<'_>,
    clave: &JByteArray<'_>,
    monton_kib: jlong,
) -> Result<jlong, Codigo> {
    let aad = copiar_fijo::<LARGO_ARCHIVO>(env, cabecera)?;
    let monton = monton(monton_kib);
    let (cabecera, _) = Cabecera::leer(&aad[..], Clase::Archivo, monton)?;
    let Nonce::Archivo(prefijo) = cabecera.nonce else {
        return Err(Codigo::Interno);
    };
    let uso = match sentido {
        Sentido::Cifrar => Uso::Nueva,
        Sentido::Abrir => Uso::Existente,
    };
    let copia = Copia::leer(env, tipo, contrasena, clave)?;
    let clave = derivar(&cabecera, &copia.para(uso), monton)?;
    drop(copia);
    let flujo = Flujo::nuevo(De::Sgenc, sentido, cabecera.alg, &clave, prefijo, &aad[..])?;
    drop(clave);
    FLUJOS.meter(flujo)
}

/// `NucleoFormatos.flujoNuevoCifrar(cabecera, tipo, contrasena, clave, montonKiB)`: [`flujo_nuevo`] para cifrar.
extern "system" fn flujo_nuevo_cifrar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    cabecera: JByteArray<'local>,
    tipo: jint,
    contrasena: JCharArray<'local>,
    clave: JByteArray<'local>,
    monton_kib: jlong,
) -> jlong {
    entrada(&mut env, |env| {
        let sentido = Sentido::Cifrar;
        flujo_nuevo(
            env,
            sentido,
            &cabecera,
            tipo,
            &contrasena,
            &clave,
            monton_kib,
        )
    })
}

/// `NucleoFormatos.flujoNuevoAbrir(cabecera, tipo, contrasena, clave, montonKiB)`: [`flujo_nuevo`] para abrir.
extern "system" fn flujo_nuevo_abrir<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    cabecera: JByteArray<'local>,
    tipo: jint,
    contrasena: JCharArray<'local>,
    clave: JByteArray<'local>,
    monton_kib: jlong,
) -> jlong {
    entrada(&mut env, |env| {
        let sentido = Sentido::Abrir;
        flujo_nuevo(
            env,
            sentido,
            &cabecera,
            tipo,
            &contrasena,
            &clave,
            monton_kib,
        )
    })
}

/// `NucleoFormatos.flujoNombre(id, nombre)`: [`Flujo::nombre`] de un `.sgenc`.
extern "system" fn flujo_nombre<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    nombre: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let nombre = copiar_bytes(env, &nombre)?;
        let sale = FLUJOS.con(id, |f| f.nombre(De::Sgenc, &nombre))?;
        Ok(env.byte_array_from_slice(&sale)?)
    })
}

/// `NucleoFormatos.flujoLote(id, entrada, largo, ultimo, salida)`: [`Flujo::lote`], de cualquiera de las dos clases. `entrada` y `salida`
/// pueden ser el mismo array, y con un error `salida` no cambia.
extern "system" fn flujo_lote<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    entra: JByteArray<'local>,
    largo: jint,
    ultimo: jboolean,
    salida: JByteArray<'local>,
) -> jint {
    entrada(&mut env, |env| {
        let env = &*env;
        let largo = usize::try_from(largo).map_err(|_| Codigo::ArgumentoInvalido)?;
        if largo > entra.len(env)? {
            return Err(Codigo::ArgumentoInvalido);
        }
        let sitio = salida.len(env)?;
        let salen = FLUJOS.con(id, |f| {
            f.lote(
                largo,
                ultimo,
                sitio,
                |en, n, buf| anadir_tramo(env, &entra, en, n, buf),
                |en, datos| escribir_tramo(env, &salida, en, datos),
            )
        })?;
        jint::try_from(salen).map_err(|_| Codigo::Interno)
    })
}

/// `NucleoFormatos.flujoSoltar(id)`: [`Tabla::soltar`]. Al volver, las claves ya están borradas.
extern "system" fn flujo_soltar<'local>(mut env: EnvUnowned<'local>, _: JClass<'local>, id: jlong) {
    entrada(&mut env, |_| {
        FLUJOS.soltar(id);
        Ok(())
    });
}

/// Los métodos de `NucleoFormatos`, que [`super::registrar`] registra.
pub(super) fn metodos_formatos() -> Vec<NativeMethod<'static>> {
    vec![
        // SAFETY: (EnvUnowned, JClass, JByteArray, jint, JCharArray, JByteArray, jint ×4, jlong, JByteArray ×2) ->
        // JByteArray, estático `([BI[C[BIIIIJ[B[B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("textoCifrar"),
                jni_str!("([BI[C[BIIIIJ[B[B)[B"),
                texto_cifrar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JCharArray, jint, JCharArray, JByteArray, jlong) -> JByteArray, estático
        // `([CI[C[BJ)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("textoAbrir"),
                jni_str!("([CI[C[BJ)[B"),
                texto_abrir as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JByteArray, jint, JCharArray, JByteArray, jlong) -> jlong, estático `([BI[C[BJ)J`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("flujoNuevoCifrar"),
                jni_str!("([BI[C[BJ)J"),
                flujo_nuevo_cifrar as *mut c_void,
            )
        },
        // SAFETY: lo mismo, `([BI[C[BJ)J`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("flujoNuevoAbrir"),
                jni_str!("([BI[C[BJ)J"),
                flujo_nuevo_abrir as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, JByteArray) -> JByteArray, estático `(J[B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("flujoNombre"),
                jni_str!("(J[B)[B"),
                flujo_nombre as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, JByteArray, jint, jboolean, JByteArray) -> jint, estático `(J[BIZ[B)I`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("flujoLote"),
                jni_str!("(J[BIZ[B)I"),
                flujo_lote as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong) -> (), estático `(J)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("flujoSoltar"),
                jni_str!("(J)V"),
                flujo_soltar as *mut c_void,
            )
        },
    ]
}
