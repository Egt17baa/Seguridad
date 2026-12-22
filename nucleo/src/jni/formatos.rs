// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Las entradas de `SG1:` y `.sgenc` (tareas 2.4 y 2.5), las de `NucleoFormatos` en Kotlin.
//!
//! Cada una pasa por `super::entrada`, y un secreto entra y sale como dice `mod.rs`.

use core::ffi::c_void;

use jni::objects::{JByteArray, JCharArray, JClass};
use jni::sys::{jint, jlong};
use jni::{Env, EnvUnowned, NativeMethod, jni_str};
use zeroize::Zeroizing;

use super::{copiar_bytes_con_sitio, copiar_contrasena, copiar_fijo, copiar_utf16, entrada};
use crate::error::Codigo;
use crate::formato::cabecera::{Cabecera, Derivacion, Nonce, Secreta};
use crate::formato::texto;
use crate::prim::aead::Alg;
use crate::prim::contrasena::Uso;
use crate::prim::kdf::Coste;
use crate::secreto::Secreto;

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
    ]
}
