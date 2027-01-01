// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El puente con Kotlin (JNI): `JNI_OnLoad`, `RegisterNatives` y las entradas.
//!
//! - Cada entrada pasa por [`entrada`], que al salir borra la pila (`pila.rs`), o por [`entrada_sin_borrar`]: un *panic* se captura y llega a Kotlin
//!   como `NucleoException(INTERNO)`; un `Err(c)`, como `NucleoException(c)`.
//!   El mensaje de un *panic* nunca sale de Rust.
//! - `JNI_OnLoad` instala un *hook* de *panic* vacío: nada se escribe en
//!   `stderr` ni en `logcat`. En Android instala además el cierre sin informe
//!   (`cierre.rs`).
//! - Un secreto entra con `Get*ArrayRegion` (una copia a memoria de Rust) y
//!   sale con `Set*ArrayRegion`; nunca con `Get*ArrayElements` ni un `jstring`.
//!   El array de Kotlin lo pone a cero quien lo creó, en su `finally`
//!   (`Nucleo.conSecreto` hace justo eso).
//! - Las entradas de los formatos van en un archivo por carril de la parte 2, cada uno con su clase de Kotlin:
//!   `formatos.rs`, `boveda.rs`, `pk.rs` y, desde la parte 3, `sesion.rs`. Aquí se quedan las de las primitivas (`NucleoNativo`) y lo común.

use core::any::Any;
use core::ffi::c_void;
use core::ops::RangeInclusive;
use std::panic::{AssertUnwindSafe, catch_unwind};
use std::sync::OnceLock;

use jni::exceptions::JOutOfMemoryError;
use jni::objects::{JByteArray, JCharArray, JClass, JString, JThrowable};
use jni::refs::{Global, LoaderContext, Reference};
use jni::sys::{JNI_ERR, JNI_VERSION_1_6, jboolean, jint, jlong, jsize};
use jni::{Env, EnvUnowned, JValue, JavaVM, NativeMethod, Outcome, jni_sig, jni_str};
use zeroize::Zeroizing;

use crate::error::Codigo;
use crate::pila::{SinSecreto, con_borrado};
use crate::prim::aead::{Alg, abrir, sellar};
use crate::prim::contrasena::Uso;
use crate::prim::kdf::{
    Coste, LARGO_SAL, SALIDA_ARGON2, SALIDA_OTRAS, argon2id_crudo, argon2id_del_puente, pbkdf2,
    scrypt,
};
use crate::prim::reservar;
use crate::prim::resumen::{Resumen, resumir, sha1_hex_contrasena};
use crate::secreto::Secreto;

mod boveda;
mod formatos;
mod pk;
mod sesion;

/// La clase de `NucleoException`, guardada en `JNI_OnLoad` (con el cargador de
/// clases de la app, que es el que ve `System.loadLibrary`).
static EXCEPCION: OnceLock<Global<JClass<'static>>> = OnceLock::new();

impl From<jni::errors::Error> for Codigo {
    /// La JVM sin sitio para un array nuevo (`NewByteArray`) es falta de
    /// memoria, no un fallo interno (CS-1); `jni` ya quitó su excepción.
    fn from(e: jni::errors::Error) -> Self {
        match e {
            jni::errors::Error::JniCall(jni::errors::JniError::NoMemory) => Codigo::SinMemoria,
            _ => Codigo::Interno,
        }
    }
}

/// Ejecuta una entrada: captura un *panic*, convierte un `Err` en una excepción de Kotlin y, pase lo que pase, borra la pila que ha usado
/// ([`con_borrado`]). Lo que devuelve con error es `R::default()`, que Kotlin no ve porque hay una excepción pendiente.
///
/// Es la de todas, menos las de [`entrada_sin_borrar`]. El cuerpo de una entrada es solo esta llamada: lo que se hiciera fuera quedaría en
/// un marco que nadie borra (`NucleoFuenteTest`).
#[allow(clippy::inline_always)] // Como `con_borrado`: su marco es el de la entrada.
#[inline(always)]
pub(crate) fn entrada<'local, R: Default + SinSecreto>(
    env: &mut EnvUnowned<'local>,
    f: impl FnOnce(&mut Env<'local>) -> Result<R, Codigo>,
) -> R {
    con_borrado(|| atender(env, f))
}

/// [`entrada`] sin borrar la pila: solo para las que no tocan ningún secreto. Cuáles son y por qué, en `scripts/nucleo/pila-entradas.sh`
/// (`entradas_que_no_borran`), que comparan `NucleoFuenteTest` y el examen de la `.so`.
pub(crate) fn entrada_sin_borrar<'local, R: Default>(
    env: &mut EnvUnowned<'local>,
    f: impl FnOnce(&mut Env<'local>) -> Result<R, Codigo>,
) -> R {
    atender(env, f)
}

/// Lo de las dos: el trabajo, el *panic* y la excepción.
fn atender<'local, R: Default>(
    env: &mut EnvUnowned<'local>,
    f: impl FnOnce(&mut Env<'local>) -> Result<R, Codigo>,
) -> R {
    let codigo = match env.with_env(f).into_outcome() {
        Outcome::Ok(r) => return r,
        Outcome::Err(c) => c,
        Outcome::Panic(carga) => {
            // El mensaje del *panic* se suelta sin leerlo.
            soltar(carga);
            Codigo::Interno
        }
    };
    // Si lanzar falla (no debería), la entrada devuelve el valor por defecto
    // y Kotlin ve la excepción que haya pendiente, si la hay.
    let _ = env.with_env(|env| lanzar(env, codigo)).into_outcome();
    R::default()
}

/// Suelta la carga de un *panic* sin dejar que otro *panic* (el de su `Drop`)
/// salga a la JVM, que abortaría el proceso. Si soltarla falla, la segunda
/// carga se olvida: son unos bytes de un fallo que no debería pasar.
fn soltar(carga: Box<dyn Any + Send>) {
    if let Err(otra) = catch_unwind(AssertUnwindSafe(move || drop(carga))) {
        core::mem::forget(otra);
    }
}

fn lanzar(env: &mut Env<'_>, codigo: Codigo) -> Result<(), Codigo> {
    // Una excepción de Java pendiente (una llamada JNI que falló) se cambia
    // por la nuestra; si es un `OutOfMemoryError` de la JVM, es `SinMemoria`.
    let mut codigo = codigo;
    if let Some(pendiente) = env.exception_occurred() {
        env.exception_clear();
        let sin_memoria = env
            .is_instance_of(&pendiente, jni_str!("java/lang/OutOfMemoryError"))
            .unwrap_or(false);
        if codigo == Codigo::Interno && sin_memoria {
            codigo = Codigo::SinMemoria;
        }
    }
    let clase = EXCEPCION.get().ok_or(Codigo::Interno)?;
    let objeto = env.new_object(clase, jni_sig!("(I)V"), &[JValue::Int(codigo.valor())])?;
    let excepcion = env.cast_local::<JThrowable>(objeto)?;
    env.throw(excepcion)?;
    Ok(())
}

extern "system" fn version<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
) -> JString<'local> {
    entrada_sin_borrar(&mut env, |env| Ok(env.new_string(crate::version())?))
}

/// Los bytes que se leen de un `byte[]` en cada `GetByteArrayRegion`: un trozo fijo en la pila, que se pone a cero.
const TROZO: usize = 16 * 1024;

/// Copia un `byte[]` de Kotlin a memoria de Rust que se pone a cero al soltarse. La copia se reserva entera una vez
/// con [`reservar`] ([`Codigo::SinMemoria`] si no cabe) y se llena por trozos con `GetByteArrayRegion`, sin `unsafe`
/// para pasar de `jbyte` a `u8`.
fn copiar_bytes(env: &Env<'_>, array: &JByteArray<'_>) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    copiar_bytes_con_sitio(env, array, 0)
}

/// [`copiar_bytes`], con sitio para `sitio` bytes más en la misma reserva: lo que crece al cifrar en el propio búfer.
fn copiar_bytes_con_sitio(
    env: &Env<'_>,
    array: &JByteArray<'_>,
    sitio: usize,
) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let n = array.len(env)?;
    let mut copia = Zeroizing::new(Vec::new());
    reservar(&mut copia, n.checked_add(sitio).ok_or(Codigo::SinMemoria)?)?;
    anadir_tramo(env, array, 0, n, &mut copia)?;
    Ok(copia)
}

/// Comprueba que en `copia` caben `n` bytes más sin volver a reservar. Si no, quien la reservó se equivocó
/// ([`Codigo::Interno`]): un `Vec` crece solo y, sin memoria, cierra el proceso.
fn hay_sitio(copia: &Vec<u8>, n: usize) -> Result<(), Codigo> {
    if copia.capacity() - copia.len() < n {
        return Err(Codigo::Interno);
    }
    Ok(())
}

/// Añade a `copia` los `n` bytes de `array` que hay desde `en`, por trozos. `copia` ya trae el sitio ([`hay_sitio`]):
/// aquí no se reserva.
///
/// Sin ponerse en línea, como [`escribir_tramo`]: así su búfer no se suma a lo más hondo de quien la llama (R71, R75). Que siga siendo así lo
/// mira `scripts/nucleo/comprobar-pila-so.sh`.
#[inline(never)]
fn anadir_tramo(
    env: &Env<'_>,
    array: &JByteArray<'_>,
    en: usize,
    n: usize,
    copia: &mut Vec<u8>,
) -> Result<(), Codigo> {
    hay_sitio(copia, n)?;
    let mut trozo = Zeroizing::new([0i8; TROZO]);
    let mut hechos = 0;
    while hechos < n {
        let k = (n - hechos).min(TROZO);
        let inicio = jsize::try_from(en + hechos).map_err(|_| Codigo::ArgumentoInvalido)?;
        array.get_region(env, inicio, &mut trozo[..k])?;
        copia.extend(trozo[..k].iter().map(|b| b.cast_unsigned()));
        hechos += k;
    }
    Ok(())
}

/// Deja `datos` en `array` desde `en`, por trozos y sin `unsafe`, como [`anadir_tramo`].
#[inline(never)]
fn escribir_tramo(
    env: &Env<'_>,
    array: &JByteArray<'_>,
    en: usize,
    datos: &[u8],
) -> Result<(), Codigo> {
    let mut trozo = Zeroizing::new([0i8; TROZO]);
    for (i, parte) in datos.chunks(TROZO).enumerate() {
        for (d, s) in trozo.iter_mut().zip(parte) {
            *d = s.cast_signed();
        }
        let inicio = jsize::try_from(en + i * TROZO).map_err(|_| Codigo::ArgumentoInvalido)?;
        array.set_region(env, inicio, &trozo[..parte.len()])?;
    }
    Ok(())
}

/// Copia un `char[]` (una contraseña, en UTF-16) a un [`Secreto`], con una sola reserva hecha con [`reservar`].
pub(crate) fn copiar_utf16(
    env: &Env<'_>,
    array: &JCharArray<'_>,
) -> Result<Secreto<Vec<u16>>, Codigo> {
    let n = array.len(env)?;
    let mut copia = Secreto::new(Vec::new());
    reservar(copia.exponer_mut(), n)?;
    copia.exponer_mut().resize(n, 0u16);
    array.get_region(env, 0, copia.exponer_mut())?;
    Ok(copia)
}

/// [`copiar_utf16`] de una contraseña que se va a derivar en una entrada que reserva además otras cosas: aquí quedarse
/// sin memoria es ya de la derivación ([`Codigo::KdfNoCabe`], como en `prim::kdf::derivar_contrasena`), y Kotlin dice el
/// texto de su coste en vez de dar un `OutOfMemoryError`.
fn copiar_contrasena(env: &Env<'_>, array: &JCharArray<'_>) -> Result<Secreto<Vec<u16>>, Codigo> {
    copiar_utf16(env, array).map_err(|e| match e {
        Codigo::SinMemoria => Codigo::KdfNoCabe,
        otro => otro,
    })
}

/// `NucleoNativo.resumen(alg, datos)`: el resumen `alg` ([`Resumen`]) de `datos`.
extern "system" fn resumen<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    alg: jint,
    datos: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let alg = Resumen::de(alg)?;
        let datos = copiar_bytes(env, &datos)?;
        let salida = resumir(alg, &datos)?;
        Ok(env.byte_array_from_slice(&salida)?)
    })
}

/// `NucleoNativo.sha1HexContrasena(chars)`: el SHA-1 de la contraseña en hex ASCII en mayúsculas. Su UTF-8 nunca sale
/// de Rust.
extern "system" fn sha1_hex_contrasena_entrada<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    chars: JCharArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let unidades = copiar_utf16(env, &chars)?;
        let hex = sha1_hex_contrasena(unidades.exponer())?;
        Ok(env.byte_array_from_slice(&hex)?)
    })
}

/// La memoria de la app que dice Kotlin; una negativa es ninguna. Una sola para todas las entradas: de ella
/// sale el tope de Argon2id.
fn monton(kib: jlong) -> u64 {
    u64::try_from(kib).unwrap_or(0)
}

/// Copia un `byte[]` de Kotlin de exactamente `N` bytes a un array fijo que se pone a cero al soltarse (una clave o un
/// *nonce*), sin reservar. Otro largo es [`Codigo::ArgumentoInvalido`] (en `aead`, Kotlin lo da como `CryptoFailure()`).
fn copiar_fijo<const N: usize>(
    env: &Env<'_>,
    array: &JByteArray<'_>,
) -> Result<Zeroizing<[u8; N]>, Codigo> {
    if array.len(env)? != N {
        return Err(Codigo::ArgumentoInvalido);
    }
    let mut leido = Zeroizing::new([0i8; N]);
    array.get_region(env, 0, &mut leido[..])?;
    let mut copia = Zeroizing::new([0u8; N]);
    for (d, s) in copia.iter_mut().zip(leido.iter()) {
        *d = s.cast_unsigned();
    }
    Ok(copia)
}

/// `NucleoNativo.aead(alg, cifrar, clave, nonce, aad, datos)`: el cifrado `alg` ([`Alg`]) de `datos` (el cifrado
/// seguido de la etiqueta) o lo que abre. La clave (32 bytes) y el *nonce* (12) se leen a arrays fijos, sin reservar;
/// las reservas, en este orden, son la AAD, los datos y la salida. Una etiqueta que no autentica es `AUTENTICACION`, y
/// ningún texto en claro sale de Rust, ni a medias.
extern "system" fn aead<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    alg: jint,
    cifrar: jboolean,
    clave: JByteArray<'local>,
    nonce: JByteArray<'local>,
    aad: JByteArray<'local>,
    datos: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let alg = Alg::de(alg)?;
        let clave = copiar_fijo::<32>(env, &clave)?;
        let nonce = copiar_fijo::<12>(env, &nonce)?;
        let aad = copiar_bytes(env, &aad)?;
        let datos = copiar_bytes(env, &datos)?;
        aead_y_entregar(alg, cifrar, &clave, &nonce, aad, datos, |salida| {
            Ok(env.byte_array_from_slice(salida)?)
        })
    })
}

/// Sella o abre `datos` y entrega la salida a `entregar` (en el puente, el array de Kotlin). Las copias de la AAD y de
/// los datos se sueltan **antes** de entregar (m-1 de la revisión de la 1.4): mientras se crea el array de Kotlin solo
/// vive la salida nativa, y el pico es de unos 3n (los dos arrays de Kotlin y la salida), no 4n.
fn aead_y_entregar<R>(
    alg: Alg,
    cifrar: bool,
    clave: &[u8; 32],
    nonce: &[u8; 12],
    aad: Zeroizing<Vec<u8>>,
    datos: Zeroizing<Vec<u8>>,
    entregar: impl FnOnce(&[u8]) -> Result<R, Codigo>,
) -> Result<R, Codigo> {
    let salida = if cifrar {
        Zeroizing::new(sellar(alg, clave, nonce, &aad, &datos)?)
    } else {
        abrir(alg, clave, nonce, &aad, &datos)?
    };
    drop(aad);
    drop(datos);
    entregar(&salida)
}

/// Una salida de `largo` bytes a cero, reservada con [`reservar`], que se pone a cero al soltarse. Un largo negativo o
/// fuera de `rango` (el de la derivación) es [`Codigo::ArgumentoInvalido`], **antes** de reservar nada (m-4 de la
/// revisión de la 1.5; decisión (a): los topes antes de reservar).
fn salida_de(largo: jint, rango: &RangeInclusive<usize>) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let largo = usize::try_from(largo).map_err(|_| Codigo::ArgumentoInvalido)?;
    if !rango.contains(&largo) {
        return Err(Codigo::ArgumentoInvalido);
    }
    let mut salida = Zeroizing::new(Vec::new());
    reservar(&mut salida, largo)?;
    salida.resize(largo, 0);
    Ok(salida)
}

/// `NucleoNativo.argon2id(contrasena, uso, sal, memoriaKiB, iteraciones, paralelismo, montonKiB, largo)`: Argon2id de
/// la contraseña (UTF-16) codificada para `uso` (0 nueva, 1 existente), en **una** llamada: su UTF-8 nunca sale de
/// Rust. La sal se lee a un array fijo de 16 bytes (otro largo es `ARGUMENTO_INVALIDO`); lo demás lo comprueba
/// [`argon2id_del_puente`], en el orden de `argon2id` de Kotlin. Los bloques se sueltan antes de crear el array de Kotlin.
extern "system" fn argon2id_entrada<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    contrasena: JCharArray<'local>,
    uso: jint,
    sal: JByteArray<'local>,
    memoria_kib: jint,
    iteraciones: jint,
    paralelismo: jint,
    monton_kib: jlong,
    largo: jint,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let uso = Uso::de_derivacion(uso)?;
        let sal = copiar_fijo::<LARGO_SAL>(env, &sal)?;
        let unidades = copiar_utf16(env, &contrasena)?;
        let salida = argon2id_del_puente(
            unidades.exponer(),
            uso,
            &sal,
            (memoria_kib, iteraciones, paralelismo),
            monton_kib,
            largo,
        )?;
        drop(unidades);
        Ok(env.byte_array_from_slice(&salida)?)
    })
}

/// `NucleoNativo.argon2idCrudo(contrasena, sal, secreto, ad, memoriaKiB, iteraciones, paralelismo, largo)`: Argon2id
/// en bruto ([`argon2id_crudo`]), para el vector de la RFC 9106.
extern "system" fn argon2id_crudo_entrada<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    contrasena: JByteArray<'local>,
    sal: JByteArray<'local>,
    secreto: JByteArray<'local>,
    ad: JByteArray<'local>,
    memoria_kib: jint,
    iteraciones: jint,
    paralelismo: jint,
    largo: jint,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let mut salida = salida_de(largo, &SALIDA_ARGON2)?;
        let coste = Coste::del_puente(memoria_kib, iteraciones, paralelismo)?;
        let contrasena = copiar_bytes(env, &contrasena)?;
        let sal = copiar_bytes(env, &sal)?;
        let secreto = copiar_bytes(env, &secreto)?;
        let ad = copiar_bytes(env, &ad)?;
        argon2id_crudo(&contrasena, &sal, &secreto, &ad, &coste, &mut salida)?;
        Ok(env.byte_array_from_slice(&salida)?)
    })
}

/// `NucleoNativo.scrypt(contrasena, sal, n, r, p, largo)`: scrypt (RFC 7914, [`scrypt`]). Un `n`, `r` o `p` negativo es
/// `ARGUMENTO_INVALIDO`.
extern "system" fn scrypt_entrada<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    contrasena: JByteArray<'local>,
    sal: JByteArray<'local>,
    n: jlong,
    r: jint,
    p: jint,
    largo: jint,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let n = u64::try_from(n).map_err(|_| Codigo::ArgumentoInvalido)?;
        let r = u32::try_from(r).map_err(|_| Codigo::ArgumentoInvalido)?;
        let p = u32::try_from(p).map_err(|_| Codigo::ArgumentoInvalido)?;
        let mut salida = salida_de(largo, &SALIDA_OTRAS)?;
        let contrasena = copiar_bytes(env, &contrasena)?;
        let sal = copiar_bytes(env, &sal)?;
        scrypt(&contrasena, &sal, n, r, p, &mut salida)?;
        Ok(env.byte_array_from_slice(&salida)?)
    })
}

/// `NucleoNativo.pbkdf2(alg, contrasena, sal, iteraciones, largo)`: PBKDF2 con HMAC-SHA256 (`alg` 2) o HMAC-SHA512
/// (3), los valores de [`Resumen`]; otro, o unas iteraciones negativas, es `ARGUMENTO_INVALIDO`.
extern "system" fn pbkdf2_entrada<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    alg: jint,
    contrasena: JByteArray<'local>,
    sal: JByteArray<'local>,
    iteraciones: jint,
    largo: jint,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let alg = Resumen::de(alg)?;
        let iteraciones = u32::try_from(iteraciones).map_err(|_| Codigo::ArgumentoInvalido)?;
        let mut salida = salida_de(largo, &SALIDA_OTRAS)?;
        let contrasena = copiar_bytes(env, &contrasena)?;
        let sal = copiar_bytes(env, &sal)?;
        pbkdf2(alg, &contrasena, &sal, iteraciones, &mut salida)?;
        Ok(env.byte_array_from_slice(&salida)?)
    })
}

/// `NucleoNativo.autoprueba()`: la autoprueba de respuestas conocidas ([`crate::prim::autoprueba`], Ruling R-C). Si
/// algún caso no da lo esperado, `NucleoException(INTERNO)`: Kotlin (`Nucleo.cargar`) no da el núcleo por cargado y la
/// app se queda en la pantalla de fallo del núcleo. Con `test-rng`, el caso que haya roto `probarRomperAutoprueba`.
extern "system" fn autoprueba_entrada<'local>(mut env: EnvUnowned<'local>, _: JClass<'local>) {
    entrada_sin_borrar(&mut env, |_: &mut Env<'local>| {
        #[cfg(feature = "test-rng")]
        let romper = crate::prim::autoprueba::romper::caso();
        #[cfg(not(feature = "test-rng"))]
        let romper = None;
        crate::prim::autoprueba::autoprueba(romper)
    });
}

/// Las entradas de las derivaciones (tarea 1.5), que `registrar` añade siempre.
fn metodos_kdf() -> [NativeMethod<'static>; 4] {
    [
        // SAFETY: (EnvUnowned, JClass, JCharArray, jint, JByteArray, jint, jint, jint, jlong, jint) -> JByteArray,
        // estático `([CI[BIIIJI)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("argon2id"),
                jni_str!("([CI[BIIIJI)[B"),
                argon2id_entrada as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JByteArray ×4, jint ×4) -> JByteArray, estático `([B[B[B[BIIII)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("argon2idCrudo"),
                jni_str!("([B[B[B[BIIII)[B"),
                argon2id_crudo_entrada as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JByteArray ×2, jlong, jint ×3) -> JByteArray, estático `([B[BJIII)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("scrypt"),
                jni_str!("([B[BJIII)[B"),
                scrypt_entrada as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jint, JByteArray ×2, jint ×2) -> JByteArray, estático `(I[B[BII)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("pbkdf2"),
                jni_str!("(I[B[BII)[B"),
                pbkdf2_entrada as *mut c_void,
            )
        },
    ]
}

/// Lanza el error `codigo`, o deja antes una excepción de Java pendiente (5 y 6). Solo en la `.so` de los tests de la JVM y en la de
/// la variante pruebaAbort, que lo prueba en ART con `CheckJNI` (Z2-2).
#[cfg(any(feature = "test-rng", feature = "prueba-abort"))]
extern "system" fn probar_error<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    codigo: jint,
) {
    entrada(&mut env, |env| match codigo {
        0 => Ok(()),
        2 => Err(Codigo::SinMemoria),
        3 => Err(Codigo::Bloqueada),
        4 => Err(Codigo::ArgumentoInvalido),
        // Una llamada JNI que falla con una excepción de Java pendiente.
        5 => {
            env.throw_new(jni_str!("java/lang/OutOfMemoryError"), jni_str!("prueba"))?;
            Err(Codigo::Interno)
        }
        6 => {
            env.throw_new(
                jni_str!("java/lang/IllegalStateException"),
                jni_str!("prueba"),
            )?;
            Err(Codigo::Interno)
        }
        _ => Err(Codigo::Interno),
    });
}

/// Tarea 3.8 de la parte 3: `largo` bytes de [`crate::azar::llenar`], 4 096 como mucho. Solo en la `.so` de la variante
/// pruebaAbort, que mira en ART que el sistema los da.
#[cfg(feature = "prueba-abort")]
extern "system" fn probar_azar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    largo: jint,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let mut b = Zeroizing::new([0u8; 4096]);
        let b = usize::try_from(largo)
            .ok()
            .and_then(|n| b.get_mut(..n))
            .ok_or(Codigo::ArgumentoInvalido)?;
        crate::azar::llenar(b)?;
        Ok(env.byte_array_from_slice(b)?)
    })
}

#[cfg(feature = "test-rng")]
mod prueba {
    //! Entradas que solo existen con `test-rng`: las usan los tests de Kotlin
    //! (`NucleoPuenteTest`) y nunca están en la `.so` de *release*.
    use core::ffi::c_void;
    use jni::objects::{JByteArray, JCharArray, JClass};
    use jni::sys::{jboolean, jint, jlong};

    use jni::{Env, EnvUnowned, NativeMethod, jni_str};

    use zeroize::Zeroizing;

    use super::{copiar_bytes, entrada, monton};
    use crate::azar::inyectado;
    use crate::bloque::{self, Parte};
    use crate::boveda::cambios::{Cambio, Maestra};
    use crate::boveda::forma::comprobar_forma;
    use crate::boveda::historial::con_version;
    use crate::boveda::json_escribir::escribir_datos;
    use crate::boveda::json_leer::{leer_archivo, leer_datos};
    use crate::boveda::limites::{
        BOVEDA, NoAjusta, ajustar_a, pasar_a_version_4, pasar_a_version_4_a, vaciar_caducadas,
    };
    use crate::boveda::modelo::{Datos, DatosRef, Estado};
    use crate::boveda::poner;
    use crate::boveda::sesion::{
        Sesion, Sucesos, abrir_con_clave_si, abrir_con_maestra_si, crear, importar_si,
    };
    use crate::boveda::texto::Texto;
    use crate::error::Codigo;
    use crate::prim::contrasena::{Uso, codificar};
    use crate::prim::kdf::{Coste, comprobar};
    use crate::prim::reservar;
    use crate::prim::resumen::hkdf_sha256;
    use crate::secreto::{BufferUtf16, Secreto};

    #[allow(clippy::panic)]
    pub(super) extern "system" fn probar_panico<'local>(
        mut env: EnvUnowned<'local>,
        _: JClass<'local>,
    ) {
        entrada(&mut env, |_: &mut Env<'local>| -> Result<(), Codigo> {
            panic!("dato-que-no-debe-salir")
        });
    }

    #[allow(clippy::panic)]
    pub(super) extern "system" fn probar_secreto<'local>(
        mut env: EnvUnowned<'local>,
        _: JClass<'local>,
        bytes: JByteArray<'local>,
    ) -> jint {
        entrada(&mut env, |env| {
            let n = bytes.len(env)?;
            let mut copia = Secreto::new(Vec::new());
            copia
                .exponer_mut()
                .try_reserve_exact(n)
                .map_err(|_| Codigo::SinMemoria)?;
            copia.exponer_mut().resize(n, 0i8);
            bytes.get_region(env, 0, copia.exponer_mut())?;
            // Fallar con el secreto ya copiado (foco 4): 0x7F, un *panic*;
            // 0x7E, un error. `copia` se pone a cero al soltarse en los dos.
            match copia.exponer().first() {
                Some(0x7F) => panic!("con-el-secreto-dentro"),
                Some(0x7E) => return Err(Codigo::ArgumentoInvalido),
                _ => {}
            }
            jint::try_from(copia.exponer().len()).map_err(|_| Codigo::ArgumentoInvalido)
        })
    }

    pub(super) extern "system" fn probar_copia_utf16<'local>(
        mut env: EnvUnowned<'local>,
        _: JClass<'local>,
        chars: JCharArray<'local>,
    ) -> jint {
        entrada(&mut env, |env| {
            let n = chars.len(env)?;
            let mut copia = Secreto::new(Vec::new());
            copia
                .exponer_mut()
                .try_reserve_exact(n)
                .map_err(|_| Codigo::SinMemoria)?;
            copia.exponer_mut().resize(n, 0u16);
            chars.get_region(env, 0, copia.exponer_mut())?;
            let mut buffer = BufferUtf16::nuevo();
            buffer.anadir(copia.exponer())?;
            jint::try_from(buffer.len()).map_err(|_| Codigo::ArgumentoInvalido)
        })
    }

    /// Tarea 1.3: la reserva número `n` de una primitiva en este hilo, contando desde la siguiente, falla con
    /// `SIN_MEMORIA`; las anteriores salen bien, y 0 lo apaga. Un valor negativo es `ARGUMENTO_INVALIDO`.
    pub(super) extern "system" fn probar_reserva_falla<'local>(
        mut env: EnvUnowned<'local>,
        _: JClass<'local>,
        n: jint,
    ) {
        entrada(&mut env, |_: &mut Env<'local>| {
            let n = u32::try_from(n).map_err(|_| Codigo::ArgumentoInvalido)?;
            crate::prim::fallos::fallar_la(n);
            Ok(())
        });
    }

    /// Tarea 3.12: la sesión se bloquea justo antes de una reserva de este hilo ([`super::sesion::prueba::bloquear_en`]).
    pub(super) extern "system" fn probar_bloquear_en_reserva<'local>(
        mut env: EnvUnowned<'local>,
        _: JClass<'local>,
        id: jlong,
        guardando: jboolean,
        n: jint,
    ) -> jint {
        entrada(&mut env, |_| {
            super::sesion::prueba::bloquear_en(id, guardando, n)
        })
    }

    /// Tarea 3.12: lo que no se ha puesto a cero en el último array que se ha retirado en este hilo; -1, ninguno.
    pub(super) extern "system" fn probar_sin_borrar<'local>(
        mut env: EnvUnowned<'local>,
        _: JClass<'local>,
    ) -> jlong {
        entrada(&mut env, |_| Ok(super::sesion::prueba::quedan()))
    }

    /// Tarea 2.6 (B-3): los bytes que el asignador ha puesto a cero en este hilo. La diferencia entre dos llamadas es lo
    /// que se ha reservado y soltado entre ellas.
    pub(super) extern "system" fn probar_borrados<'local>(
        mut env: EnvUnowned<'local>,
        _: JClass<'local>,
    ) -> jlong {
        entrada(&mut env, |_: &mut Env<'local>| {
            jlong::try_from(crate::asignador::cuenta::borrados()).map_err(|_| Codigo::Interno)
        })
    }

    /// Tarea 1.3: HKDF-SHA256 de `largo` bytes, para el test diferencial con el oráculo (`ResumenDiferencialTest`); una `sal`
    /// nula es «sin sal». En el APK ninguna clave derivada con HKDF sale de Rust.
    pub(super) extern "system" fn probar_hkdf_sha256<'local>(
        mut env: EnvUnowned<'local>,
        _: JClass<'local>,
        ikm: JByteArray<'local>,
        sal: JByteArray<'local>,
        info: JByteArray<'local>,
        largo: jint,
    ) -> JByteArray<'local> {
        entrada(&mut env, |env| {
            let largo = usize::try_from(largo).map_err(|_| Codigo::ArgumentoInvalido)?;
            if largo > 255 * 32 {
                return Err(Codigo::ArgumentoInvalido);
            }
            let ikm = copiar_bytes(env, &ikm)?;
            let sal = if sal.is_null() {
                None
            } else {
                Some(copiar_bytes(env, &sal)?)
            };
            let info = copiar_bytes(env, &info)?;
            let mut salida = Zeroizing::new(Vec::new());
            reservar(&mut salida, largo)?;
            salida.resize(largo, 0);
            hkdf_sha256(&ikm, sal.as_ref().map(|s| s.as_slice()), &info, &mut salida)?;
            Ok(env.byte_array_from_slice(&salida)?)
        })
    }

    /// Tarea 1.2: la contraseña de `chars` en UTF-8 para `uso` (0, nueva; 1, existente; 2, reemplazando), para
    /// el test diferencial con el oráculo (`ContrasenaDiferencialTest`). En el APK la codificación nunca sale de
    /// Rust: solo esta entrada de prueba la devuelve.
    pub(super) extern "system" fn probar_codificar_contrasena<'local>(
        mut env: EnvUnowned<'local>,
        _: JClass<'local>,
        chars: JCharArray<'local>,
        uso: jint,
    ) -> JByteArray<'local> {
        entrada(&mut env, |env| {
            let uso = match uso {
                0 => Uso::Nueva,
                1 => Uso::Existente,
                2 => Uso::Reemplazando,
                _ => return Err(Codigo::ArgumentoInvalido),
            };
            let n = chars.len(env)?;
            let mut copia = Secreto::new(Vec::new());
            copia
                .exponer_mut()
                .try_reserve_exact(n)
                .map_err(|_| Codigo::SinMemoria)?;
            copia.exponer_mut().resize(n, 0u16);
            chars.get_region(env, 0, copia.exponer_mut())?;
            let utf8 = codificar(copia.exponer(), uso)?;
            Ok(env.byte_array_from_slice(&utf8)?)
        })
    }

    /// Tarea 1.5: lo que dice `comprobar` (el `checkSane` de Rust) del coste `memoria_kib`, `iteraciones` y
    /// `paralelismo` con el montón `monton_kib` (negativo es 0, como en `argon2id`): 0 si lo acepta, o el valor de su
    /// código, sin excepción. Para la tabla de fronteras de `KdfRustTest`, sin derivar 128 MiB en cada caso bueno.
    pub(super) extern "system" fn probar_comprobar_kdf<'local>(
        mut env: EnvUnowned<'local>,
        _: JClass<'local>,
        memoria_kib: jint,
        iteraciones: jint,
        paralelismo: jint,
        monton_kib: jlong,
    ) -> jint {
        entrada(&mut env, |_: &mut Env<'local>| {
            let monton_kib = monton(monton_kib);
            let r = Coste::del_puente(memoria_kib, iteraciones, paralelismo)
                .and_then(|c| comprobar(&c, monton_kib));
            Ok(r.err().map_or(0, Codigo::valor))
        })
    }

    /// Tarea 1.8 (R-C): la autoprueba con el caso `romper` comprobado contra un valor cambiado: 0 si pasa (un
    /// `romper` negativo o fuera de la tabla no rompe nada), o el valor de su código, sin excepción.
    pub(super) extern "system" fn probar_autoprueba<'local>(
        mut env: EnvUnowned<'local>,
        _: JClass<'local>,
        romper: jint,
    ) -> jint {
        entrada(&mut env, |_: &mut Env<'local>| {
            let r = crate::prim::autoprueba::autoprueba(usize::try_from(romper).ok());
            Ok(r.err().map_or(0, Codigo::valor))
        })
    }

    /// Tarea 1.8 (R-C): rompe el caso `i` de las autopruebas siguientes de `NucleoNativo.autoprueba()` (un negativo no
    /// rompe ninguno), para probar en un proceso aparte que `Nucleo.cargar` da `false` y nada pasa por el núcleo.
    pub(super) extern "system" fn probar_romper_autoprueba<'local>(
        mut env: EnvUnowned<'local>,
        _: JClass<'local>,
        i: jint,
    ) {
        entrada(&mut env, |_: &mut Env<'local>| {
            crate::prim::autoprueba::romper::poner(i);
            Ok(())
        });
    }

    /// Tarea 3.8: lee los datos en claro de una bóveda de esa `version` y escribe lo leído, para el test diferencial con el
    /// oráculo (`JsonBovedaDiferencialTest`). Con la versión en negativo son los de una copia, y antes se mira su forma (tarea 3.9,
    /// `FormaCopiaDiferencialTest`).
    pub(super) extern "system" fn probar_json_leer<'local>(
        mut env: EnvUnowned<'local>,
        _: JClass<'local>,
        json: JByteArray<'local>,
        version: jint,
    ) -> JByteArray<'local> {
        entrada(&mut env, |env| {
            let json = copiar_bytes(env, &json)?;
            if version < 0 {
                comprobar_forma(&json)?;
            }
            let datos = leer_datos(&json, version.saturating_abs())?;
            Ok(env.byte_array_from_slice(&escribir_datos(&datos.prestados())?)?)
        })
    }

    /// Tarea 3.8: lee el archivo de una bóveda, sin abrirla, y da sus campos en un bloque: el formato; los números; los textos
    /// de la sal y de la clave envuelta; y, por cada Base64 (la sal, la clave y los datos), su código y sus bytes.
    pub(super) extern "system" fn probar_json_archivo<'local>(
        mut env: EnvUnowned<'local>,
        _: JClass<'local>,
        archivo: JByteArray<'local>,
    ) -> JByteArray<'local> {
        /// El código de un Base64, o 0; quedarse sin memoria no es suyo y sale de la entrada.
        fn codigo<T>(r: &Result<T, Codigo>) -> Result<[i64; 1], Codigo> {
            match r {
                Ok(_) => Ok([0]),
                Err(Codigo::SinMemoria) => Err(Codigo::SinMemoria),
                Err(c) => Ok([c.valor().into()]),
            }
        }
        entrada(&mut env, |env| {
            let archivo = copiar_bytes(env, &archivo)?;
            let a = leer_archivo(&archivo)?;
            let (memoria, pasadas, carriles) = a.kdf;
            let numeros = [
                a.version.into(),
                memoria.into(),
                pasadas.into(),
                carriles.into(),
                a.revisada,
                a.revision,
            ];
            let (sal, envuelta, datos) = (a.sal(), a.envuelta(), a.datos());
            let codigos = [codigo(&sal)?, codigo(&envuelta)?, codigo(&datos)?];
            let bloque = bloque::escribir(
                [
                    Parte::Bytes(&a.formato),
                    Parte::Numeros(&numeros),
                    Parte::Bytes(&a.sal_texto),
                    Parte::Bytes(&a.envuelta_texto),
                    Parte::Numeros(&codigos[0]),
                    Parte::Bytes(sal.as_deref().unwrap_or_default()),
                    Parte::Numeros(&codigos[1]),
                    Parte::Bytes(envuelta.as_ref().map_or(&[], |v| v.as_slice())),
                    Parte::Numeros(&codigos[2]),
                    Parte::Bytes(datos.as_ref().map_or(&[], |v| v.as_slice())),
                ]
                .into_iter(),
            )?;
            Ok(env.byte_array_from_slice(&bloque)?)
        })
    }

    /// Tarea 3.11: una operación de la sesión, para `SesionDiferencialTest`. Recibe un archivo y un bloque con los bytes que dará el azar
    /// (ninguno, los del sistema), un secreto y unos datos. Da el código (0, bien; -1, no había nada que cambiar), el detalle, si la
    /// maestra era buena y los sucesos (el coste mantenido, cuántas ha perdido la papelera, si se la ha saltado y si la clave se ha
    /// envuelto con más memoria o más pasadas), y el archivo que hay que escribir. Según `que`:
    ///
    /// - 4, abrir con la maestra: el montón, el coste, la hora y la marca;
    /// - 5, importar: el montón, el coste, la hora, si la etiqueta es nueva y si trae los archivos de los adjuntos;
    /// - 6, crear, con el nombre en los datos: el montón, el coste y la hora;
    /// - 7, abrir con la clave: la hora y la marca;
    /// - 8, abrir con la clave, descartar el mantenimiento y hacer un cambio: el cambio, la hora y, con la maestra, el montón y el coste. Los
    ///   cambios: 0, los datos enteros; de la primera entrada de los datos, 1, moverla a su carpeta, 2, usarla, 3, mandarla a la
    ///   papelera, 4, guardarla, y 6, ponerle a la que hay su último adjunto; y 5, otra maestra, que son los datos.
    fn probar_sesion(
        que: i64,
        mut numero: impl FnMut() -> Result<i64, Codigo>,
        archivo: &[u8],
        resto: &[u8],
    ) -> Result<([i64; 7], Vec<u8>), Codigo> {
        let [azar, secreto, datos] = bloque::leer_exacto(resto)?;
        let maestra = unidades(secreto);
        let mut hecho = [0; 7];
        let mut detalle = 0;
        let mut buena = false;
        let azar = || (!azar.is_empty()).then(|| azar.to_vec());
        inyectado::poner(azar());
        let coste = |numero: &mut dyn FnMut() -> Result<i64, Codigo>| {
            let monton = u64::try_from(numero()?).map_err(|_| Codigo::ArgumentoInvalido)?;
            let mut uno = || i32::try_from(numero()?).map_err(|_| Codigo::ArgumentoInvalido);
            Ok::<_, Codigo>((monton, Coste::del_puente(uno()?, uno()?, uno()?)?))
        };
        let libre = || Ok(());
        let clave = <&[u8; 32]>::try_from(secreto).map_err(|_| Codigo::ArgumentoInvalido);
        let mut hacer = || -> Result<(Sesion, Sucesos), Codigo> {
            match que {
                4 => {
                    let (monton, coste) = coste(&mut numero)?;
                    let (ahora, marca) = (numero()?, numero()?);
                    let b = &mut buena;
                    abrir_con_maestra_si(libre, archivo, &maestra, monton, coste, ahora, marca, b)
                }
                5 => {
                    let (monton, coste) = coste(&mut numero)?;
                    let (ahora, nueva, con) = (numero()?, numero()? != 0, numero()? != 0);
                    let (d, b) = (&mut detalle, &mut buena);
                    importar_si(
                        libre, archivo, &maestra, monton, coste, ahora, nueva, con, d, b,
                    )
                }
                6 => {
                    let (monton, coste) = coste(&mut numero)?;
                    let nombre = Texto::de_utf16le(datos)?;
                    let s = crear(&maestra, monton, coste, numero()?, nombre, &mut detalle)?;
                    Ok((s, Sucesos::default()))
                }
                7 => abrir_con_clave_si(libre, archivo, clave?, numero()?, numero()?),
                8 => {
                    let (cual, ahora) = (numero()?, numero()?);
                    // El azar puesto es solo para el cambio.
                    inyectado::poner(None);
                    let (mut s, sucesos) = abrir_con_clave_si(libre, archivo, clave?, 0, 0)?;
                    s.descartar(s.borrador());
                    inyectado::poner(azar());
                    let c = if cual == 5 {
                        let (monton, coste) = coste(&mut numero)?;
                        Cambio::Maestra(Maestra::nueva(&unidades(datos), monton, coste, ahora)?)
                    } else {
                        un_cambio(cual, leer_datos(datos, 4)?, archivo)?
                    };
                    s.preparar(c, ahora, &mut detalle)?;
                    Ok((s, sucesos))
                }
                _ => Err(Codigo::ArgumentoInvalido),
            }
        };
        let r = hacer();
        inyectado::poner(None);
        (hecho[1], hecho[2]) = (detalle, buena.into());
        match r {
            Err(c) => {
                hecho[0] = c.valor().into();
                Ok((hecho, Vec::new()))
            }
            Ok((mut s, sucesos)) => {
                let vaciadas = i64::try_from(sucesos.vaciadas).map_err(|_| Codigo::Interno)?;
                hecho[3] = sucesos.coste_mantenido.into();
                hecho[4] = vaciadas;
                hecho[5] = sucesos.saltada.into();
                hecho[6] = sucesos.subida.into();
                if s.borrador() == 0 {
                    hecho[0] = -1;
                    return Ok((hecho, Vec::new()));
                }
                let bytes = s.entregar(s.borrador())?;
                // Lo que se escribe se vuelve a abrir igual.
                s.confirmar(s.borrador())?;
                if !s.es_lo_guardado(&bytes)? {
                    return Err(Codigo::Interno);
                }
                Ok((hecho, bytes))
            }
        }
    }

    fn unidades(utf16le: &[u8]) -> Vec<u16> {
        let pares = utf16le.as_chunks().0.iter();
        pares.map(|p| u16::from_le_bytes(*p)).collect()
    }

    fn un_cambio(cual: i64, mut datos: Datos, archivo: &[u8]) -> Result<Cambio, Codigo> {
        if cual == 0 {
            let revision = leer_archivo(archivo)?.revision;
            return Ok(Cambio::Reemplazar { datos, revision });
        }
        let e = datos.almacen.first_mut().and_then(|h| h.0.take());
        let mut e = e.ok_or(Codigo::ArgumentoInvalido)?;
        let id = e.ficha.id.copiar()?;
        Ok(match cual {
            1 => Cambio::Mover {
                ids: vec![id],
                carpeta: e.ficha.carpeta,
            },
            2 => Cambio::Usada(id),
            3 => Cambio::Papelera(vec![id]),
            4 => Cambio::Guardar(e),
            6 => Cambio::AdjuntoNuevo {
                adjunto: e.adjuntos.pop().ok_or(Codigo::ArgumentoInvalido)?,
                entrada: id,
            },
            _ => return Err(Codigo::ArgumentoInvalido),
        })
    }

    /// Tarea 3.10: una regla de la bóveda, para `LimitesDiferencialTest`. Recibe un bloque con unos números y los datos, en JSON, de
    /// antes y los nuevos; los de antes pueden faltar. Da otro con sus números y los datos que quedan. Según el primer número:
    ///
    /// - 0, ajustar los nuevos: el tope de la bóveda (0, el de verdad) y, por cada entrada nueva, cuál de las de antes es, o -1 si no
    ///   es la misma. Da el límite que no se cumple, o 0;
    /// - 1, la primera entrada nueva en lugar de la primera de antes, con su versión: la hora;
    /// - 2, vaciar la papelera de los nuevos: la hora y la marca. Da cuántas ha quitado y si se la ha saltado;
    /// - 3, pasar los nuevos a la versión 4 (R87): la versión en la que están escritos y el tope de la bóveda (0, el de verdad). Los de
    ///   antes solo dan lo que no son entradas, que en una lista de la 2 o de la 3 no está: la etiqueta de la bóveda;
    /// - del 4 en adelante, la sesión: [`probar_sesion`].
    pub(super) extern "system" fn probar_reglas<'local>(
        mut env: EnvUnowned<'local>,
        _: JClass<'local>,
        bloque: JByteArray<'local>,
    ) -> JByteArray<'local> {
        entrada(&mut env, |env| {
            let bloque = copiar_bytes(env, &bloque)?;
            let [numeros, antes, nuevos] = bloque::leer_exacto(&bloque)?;
            let mut numeros = bloque::numeros(numeros)?;
            let mut numero = || numeros.next().ok_or(Codigo::ArgumentoInvalido);
            let que = numero()?;
            if que > 3 {
                let (hecho, archivo) = probar_sesion(que, numero, antes, nuevos)?;
                let partes = [Parte::Numeros(&hecho), Parte::Bytes(&archivo)];
                return Ok(env.byte_array_from_slice(&bloque::escribir(partes.into_iter())?)?);
            }
            let vacios = antes.is_empty();
            let antes = leer_datos(if vacios { b"{}" } else { antes }, 4)?;
            let version = if que == 3 { numero()? } else { 4 };
            let version = i32::try_from(version).map_err(|_| Codigo::ArgumentoInvalido)?;
            let mut nuevos = leer_datos(nuevos, version)?;
            if que == 3 {
                nuevos.organizacion = antes.organizacion;
                let tope = usize::try_from(numero()?).map_err(|_| Codigo::ArgumentoInvalido)?;
                // Con el tope de verdad, por la misma función que usa quien importa.
                if tope == 0 {
                    pasar_a_version_4(&mut nuevos)?;
                } else {
                    pasar_a_version_4_a(&mut nuevos, tope)?;
                }
                let json = escribir_datos(&nuevos.prestados())?;
                let partes = [Parte::Numeros(&[0; 2]), Parte::Bytes(&json)];
                return Ok(env.byte_array_from_slice(&bloque::escribir(partes.into_iter())?)?);
            }
            let mut almacen = antes.almacen;
            let antes = Estado::nuevo(antes.orden, antes.organizacion);
            let mut e = Estado::nuevo(nuevos.orden, nuevos.organizacion);
            let mut hecho = [0; 2];
            match que {
                0 => {
                    let tope = usize::try_from(numero()?).map_err(|_| Codigo::ArgumentoInvalido)?;
                    for (en, hueco) in e.orden.iter_mut().zip(nuevos.almacen) {
                        *en = if let Ok(cual) = usize::try_from(numero()?) {
                            *antes.orden.get(cual).ok_or(Codigo::ArgumentoInvalido)?
                        } else {
                            poner(&mut almacen, hueco)?;
                            u32::try_from(almacen.len() - 1).map_err(|_| Codigo::Interno)?
                        };
                    }
                    let tope = if tope == 0 { BOVEDA } else { tope };
                    let antes = (!vacios).then_some(&antes);
                    match ajustar_a(&mut almacen, &mut e, antes, tope) {
                        Ok(()) => {}
                        Err(NoAjusta::NoCabe(limite)) => hecho[0] = limite as i64,
                        Err(NoAjusta::SinMemoria) => return Err(Codigo::SinMemoria),
                        Err(NoAjusta::Interno) => return Err(Codigo::Interno),
                    }
                }
                1 => {
                    let mut primera = nuevos.almacen;
                    let nueva = primera.first_mut().and_then(|h| h.0.take());
                    let de_antes = almacen.first().and_then(|h| h.0.as_ref());
                    let (Some(nueva), Some(de_antes)) = (nueva, de_antes) else {
                        return Err(Codigo::ArgumentoInvalido);
                    };
                    let nueva = con_version(de_antes, nueva, numero()?)?;
                    primera.first_mut().ok_or(Codigo::Interno)?.0 = Some(nueva);
                    almacen = primera;
                }
                2 => {
                    almacen = nuevos.almacen;
                    let v = vaciar_caducadas(&mut almacen, &mut e, numero()?, numero()?)?;
                    let quitadas = i64::try_from(v.quitadas).map_err(|_| Codigo::Interno)?;
                    hecho = [quitadas, v.saltada.into()];
                }
                _ => return Err(Codigo::ArgumentoInvalido),
            }
            let json = escribir_datos(&DatosRef {
                almacen: &almacen,
                orden: &e.orden,
                organizacion: &e.organizacion,
            })?;
            let partes = [Parte::Numeros(&hecho), Parte::Bytes(&json)];
            Ok(env.byte_array_from_slice(&bloque::escribir(partes.into_iter())?)?)
        })
    }

    /// Las entradas de prueba, que `registrar` añade solo con `test-rng`.
    #[expect(clippy::too_many_lines, reason = "es la lista de los métodos")]
    pub(super) fn metodos() -> [NativeMethod<'static>; 15] {
        [
            // SAFETY: (EnvUnowned, JClass, JByteArray) -> JByteArray, estático `([B)[B`.
            unsafe {
                NativeMethod::from_raw_parts(
                    jni_str!("probarReglas"),
                    jni_str!("([B)[B"),
                    probar_reglas as *mut c_void,
                )
            },
            // SAFETY: (EnvUnowned, JClass, JByteArray, jint) -> JByteArray, estático `([BI)[B`.
            unsafe {
                NativeMethod::from_raw_parts(
                    jni_str!("probarJsonLeer"),
                    jni_str!("([BI)[B"),
                    probar_json_leer as *mut c_void,
                )
            },
            // SAFETY: (EnvUnowned, JClass, JByteArray) -> JByteArray, estático `([B)[B`.
            unsafe {
                NativeMethod::from_raw_parts(
                    jni_str!("probarJsonArchivo"),
                    jni_str!("([B)[B"),
                    probar_json_archivo as *mut c_void,
                )
            },
            // SAFETY: (EnvUnowned, JClass, JByteArray, JByteArray, JByteArray, jint) -> JByteArray, estático `([B[B[BI)[B`.
            unsafe {
                NativeMethod::from_raw_parts(
                    jni_str!("probarHkdfSha256"),
                    jni_str!("([B[B[BI)[B"),
                    probar_hkdf_sha256 as *mut c_void,
                )
            },
            // SAFETY: (EnvUnowned, JClass) -> (), estático `()V`.
            unsafe {
                NativeMethod::from_raw_parts(
                    jni_str!("probarPanico"),
                    jni_str!("()V"),
                    probar_panico as *mut c_void,
                )
            },
            // SAFETY: (EnvUnowned, JClass, JByteArray) -> jint, estático `([B)I`.
            unsafe {
                NativeMethod::from_raw_parts(
                    jni_str!("probarSecreto"),
                    jni_str!("([B)I"),
                    probar_secreto as *mut c_void,
                )
            },
            // SAFETY: (EnvUnowned, JClass, JCharArray) -> jint, estático `([C)I`.
            unsafe {
                NativeMethod::from_raw_parts(
                    jni_str!("probarCopiaUtf16"),
                    jni_str!("([C)I"),
                    probar_copia_utf16 as *mut c_void,
                )
            },
            // SAFETY: (EnvUnowned, JClass, JCharArray, jint) -> JByteArray, estático `([CI)[B`.
            unsafe {
                NativeMethod::from_raw_parts(
                    jni_str!("probarCodificarContrasena"),
                    jni_str!("([CI)[B"),
                    probar_codificar_contrasena as *mut c_void,
                )
            },
            // SAFETY: (EnvUnowned, JClass, jint) -> (), estático `(I)V`.
            unsafe {
                NativeMethod::from_raw_parts(
                    jni_str!("probarReservaFalla"),
                    jni_str!("(I)V"),
                    probar_reserva_falla as *mut c_void,
                )
            },
            // SAFETY: (EnvUnowned, JClass, jlong, jboolean, jint) -> jint, estático `(JZI)I`.
            unsafe {
                NativeMethod::from_raw_parts(
                    jni_str!("probarBloquearEnReserva"),
                    jni_str!("(JZI)I"),
                    probar_bloquear_en_reserva as *mut c_void,
                )
            },
            // SAFETY: (EnvUnowned, JClass) -> jlong, estático `()J`.
            unsafe {
                NativeMethod::from_raw_parts(
                    jni_str!("probarSinBorrar"),
                    jni_str!("()J"),
                    probar_sin_borrar as *mut c_void,
                )
            },
            // SAFETY: (EnvUnowned, JClass) -> jlong, estático `()J`.
            unsafe {
                NativeMethod::from_raw_parts(
                    jni_str!("probarBorrados"),
                    jni_str!("()J"),
                    probar_borrados as *mut c_void,
                )
            },
            // SAFETY: (EnvUnowned, JClass, jint ×3, jlong) -> jint, estático `(IIIJ)I`.
            unsafe {
                NativeMethod::from_raw_parts(
                    jni_str!("probarComprobarKdf"),
                    jni_str!("(IIIJ)I"),
                    probar_comprobar_kdf as *mut c_void,
                )
            },
            // SAFETY: (EnvUnowned, JClass, jint) -> jint, estático `(I)I`.
            unsafe {
                NativeMethod::from_raw_parts(
                    jni_str!("probarAutoprueba"),
                    jni_str!("(I)I"),
                    probar_autoprueba as *mut c_void,
                )
            },
            // SAFETY: (EnvUnowned, JClass, jint) -> (), estático `(I)V`.
            unsafe {
                NativeMethod::from_raw_parts(
                    jni_str!("probarRomperAutoprueba"),
                    jni_str!("(I)V"),
                    probar_romper_autoprueba as *mut c_void,
                )
            },
        ]
    }
}

fn registrar(env: &mut Env<'_>) -> Result<(), Codigo> {
    // Z2-1: con el montón de Java lleno, `jni` 0.22.4 busca esta clase para saber qué ha fallado; si la busca entonces por
    // primera vez, tampoco cabe, y se llama a sí mismo hasta agotar la pila. Buscada aquí se queda para todo el proceso, en
    // un `OnceLock` estático con una referencia global (`jni-macros`, `bind_java_type.rs`), y no solo para este hilo.
    // Solo en la prueba, y si se le pide, no se busca: es el control de que hace falta.
    #[cfg(feature = "prueba-abort")]
    let buscar = !crate::prueba_abort::sin_busqueda();
    #[cfg(not(feature = "prueba-abort"))]
    let buscar = true;
    if buscar {
        <JOutOfMemoryError as Reference>::lookup_class(env, &LoaderContext::None)?;
    }
    let clase = env.find_class(jni_str!("app/seguridad/nucleo/NucleoNativo"))?;
    let excepcion = env.find_class(jni_str!("app/seguridad/nucleo/NucleoException"))?;
    let excepcion = env.new_global_ref(excepcion)?;
    // La app tiene un solo cargador de clases; si otro cargara la `.so`, se
    // quedaría la clase del primero (y `System.loadLibrary` lo impide antes).
    let _ = EXCEPCION.set(excepcion);

    let mut metodos = vec![
        // SAFETY: `version` es `extern "system"` con la firma de un método
        // estático `()Ljava/lang/String;`: (EnvUnowned, JClass) -> JString.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("version"),
                jni_str!("()Ljava/lang/String;"),
                version as *mut c_void,
            )
        },
        // SAFETY: `resumen` es (EnvUnowned, JClass, jint, JByteArray) -> JByteArray, estático `(I[B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("resumen"),
                jni_str!("(I[B)[B"),
                resumen as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JCharArray) -> JByteArray, estático `([C)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sha1HexContrasena"),
                jni_str!("([C)[B"),
                sha1_hex_contrasena_entrada as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jint, jboolean, JByteArray ×4) -> JByteArray, estático `(IZ[B[B[B[B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("aead"),
                jni_str!("(IZ[B[B[B[B)[B"),
                aead as *mut c_void,
            )
        },
        // SAFETY: `autoprueba_entrada` es (EnvUnowned, JClass) -> (), estático `()V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("autoprueba"),
                jni_str!("()V"),
                autoprueba_entrada as *mut c_void,
            )
        },
    ];
    metodos.extend(metodos_kdf());
    #[cfg(feature = "test-rng")]
    metodos.extend(prueba::metodos());
    #[cfg(any(feature = "test-rng", feature = "prueba-abort"))]
    metodos.push(
        // SAFETY: `probar_error` es (EnvUnowned, JClass, jint) -> (), estático `(I)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarError"),
                jni_str!("(I)V"),
                probar_error as *mut c_void,
            )
        },
    );
    // Tarea 3.8 de la parte 3: igual.
    #[cfg(feature = "prueba-abort")]
    metodos.push(
        // SAFETY: `probar_azar` es (EnvUnowned, JClass, jint) -> JByteArray, estático `(I)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarAzar"),
                jni_str!("(I)[B"),
                probar_azar as *mut c_void,
            )
        },
    );
    // Tarea 1.6 (FA0-10): solo en la `.so` de la variante pruebaAbort.
    #[cfg(feature = "prueba-abort")]
    metodos.push(
        // SAFETY: `probar_abort` es (EnvUnowned, JClass, jint) -> (), estático `(I)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarAbort"),
                jni_str!("(I)V"),
                crate::prueba_abort::probar_abort as *mut c_void,
            )
        },
    );
    // Parte 0 bis (tarea 0b.3): solo en la `.so` de la variante pruebaCampo y en la de los tests de la JVM.
    #[cfg(feature = "prueba-campo")]
    metodos.extend(crate::prueba_campo::metodos());
    // SAFETY: cada `NativeMethod` de arriba apunta a una función con la firma
    // que declara (comprobado en su línea), y la clase es la que las declara.
    unsafe { env.register_native_methods(&clase, &metodos)? };
    #[cfg(feature = "canario")]
    crate::canario::registrar(env)?;
    registrar_carriles(env)
}

/// Busca la clase de cada carril de la parte 2, que si falta deja la app sin núcleo desde el arranque y no a mitad de un
/// uso, y registra sus métodos.
fn registrar_carriles(env: &mut Env<'_>) -> Result<(), Codigo> {
    let carriles = [
        (
            jni_str!("app/seguridad/nucleo/NucleoFormatos"),
            formatos::metodos_formatos(),
        ),
        (
            jni_str!("app/seguridad/nucleo/NucleoBoveda"),
            boveda::metodos_boveda(),
        ),
        (jni_str!("app/seguridad/nucleo/NucleoPk"), pk::metodos_pk()),
        (
            jni_str!("app/seguridad/nucleo/NucleoSesion"),
            sesion::metodos_sesion(),
        ),
    ];
    for (nombre, metodos) in carriles {
        let clase = env.find_class(nombre)?;
        // Con una lista vacía, ART escribe un aviso en `logcat`.
        if metodos.is_empty() {
            continue;
        }
        // SAFETY: cada `NativeMethod` de un carril apunta a una función con la firma que declara (comprobado en su
        // línea), y la clase es la que los declara.
        unsafe { env.register_native_methods(&clase, &metodos)? };
    }
    Ok(())
}

/// Lo llama la JVM al cargar la `.so` (`System.loadLibrary`).
///
/// Instala el *hook* de *panic* vacío y, en Android, el cierre sin informe
/// (`cierre.rs`), y registra las entradas.
#[unsafe(no_mangle)]
pub extern "system" fn JNI_OnLoad(vm: *mut jni::sys::JavaVM, _: *mut c_void) -> jint {
    let resultado = catch_unwind(AssertUnwindSafe(|| {
        std::panic::set_hook(Box::new(|_| {}));
        // R6-1: antes de registrar nada, así que antes de que entre un secreto.
        // Nunca en la `.so` de linux de los tests: la JVM de escritorio usa
        // `SIGSEGV`. Si una señal no se pudiera poner (con estas ocho,
        // `sigaction` no tiene por qué fallar), la app sigue como hasta la
        // 2.1.x: no arrancar sería peor que un informe.
        #[cfg(target_os = "android")]
        let _ = crate::cierre::instalar();
        if vm.is_null() {
            return Err(Codigo::Interno);
        }
        // SAFETY: la JVM pasa a `JNI_OnLoad` un puntero válido a sí misma.
        let vm = unsafe { JavaVM::from_raw(vm) };
        vm.attach_current_thread(registrar)
    }));
    match resultado {
        Ok(Ok(())) => JNI_VERSION_1_6,
        Ok(Err(_)) => JNI_ERR,
        Err(carga) => {
            soltar(carga);
            JNI_ERR
        }
    }
}

#[cfg(test)]
mod tests {
    use zeroize::Zeroizing;

    use super::{aead_y_entregar, hay_sitio};
    use crate::asignador::pruebas::borrados;
    use crate::error::Codigo;
    use crate::prim::aead::{Alg, sellar};

    /// m-1 de la revisión de la 1.4: cuando se entrega la salida (se crea el array de Kotlin), las copias de la AAD y de
    /// los datos ya se han soltado (el asignador de los tests cuenta los bytes que pone a cero al soltar, por hilo).
    #[test]
    fn las_copias_se_sueltan_antes_de_entregar() {
        const N: usize = 100_000;
        let clave = [1u8; 32];
        let nonce = [2u8; 12];
        let sellado =
            sellar(Alg::Aes256Gcm, &clave, &nonce, b"aad", &vec![7u8; N]).unwrap_or_default();
        for (cifrar, entrada) in [(true, vec![7u8; N]), (false, sellado)] {
            let largo = entrada.len();
            let antes = borrados();
            let r = aead_y_entregar(
                Alg::Aes256Gcm,
                cifrar,
                &clave,
                &nonce,
                Zeroizing::new(b"aad".to_vec()),
                Zeroizing::new(entrada),
                |salida| Ok((salida.len(), borrados() - antes)),
            );
            let (salida, soltados) = r.unwrap_or_default();
            assert_eq!(salida, if cifrar { N + 16 } else { N });
            assert!(
                soltados >= largo + 3,
                "cifrar={cifrar}: al entregar, {soltados} bytes soltados (la entrada mide {largo})"
            );
        }
    }

    /// B-1 de la revisión de la 2.8: lo que no cabe en lo reservado es un fallo del núcleo, no un `Vec` que crece.
    #[test]
    fn anadir_no_reserva() {
        let mut copia = Vec::with_capacity(10);
        copia.extend([0u8; 4]);
        let cabe = copia.capacity() - 4;
        assert_eq!(hay_sitio(&copia, 0), Ok(()));
        assert_eq!(hay_sitio(&copia, cabe), Ok(()));
        assert_eq!(hay_sitio(&copia, cabe + 1), Err(Codigo::Interno));
        assert_eq!(hay_sitio(&Vec::new(), 1), Err(Codigo::Interno));
    }

    /// Un fallo de `entregar` llega tal cual.
    #[test]
    fn un_fallo_al_entregar_llega() {
        let r: Result<(), Codigo> = aead_y_entregar(
            Alg::Aes256Gcm,
            true,
            &[0; 32],
            &[0; 12],
            Zeroizing::new(Vec::new()),
            Zeroizing::new(vec![1]),
            |_| Err(Codigo::SinMemoria),
        );
        assert_eq!(r, Err(Codigo::SinMemoria));
    }
}
