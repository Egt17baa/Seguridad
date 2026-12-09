//! El puente con Kotlin (JNI): `JNI_OnLoad`, `RegisterNatives` y las entradas.
//!
//! - Cada entrada pasa por [`entrada`]: un *panic* se captura y llega a Kotlin
//!   como `NucleoException(INTERNO)`; un `Err(c)`, como `NucleoException(c)`.
//!   El mensaje de un *panic* nunca sale de Rust.
//! - `JNI_OnLoad` instala un *hook* de *panic* vacío: nada se escribe en
//!   `stderr` ni en `logcat`.
//! - Un secreto entra con `Get*ArrayRegion` (una copia a memoria de Rust) y
//!   sale con `Set*ArrayRegion`; nunca con `Get*ArrayElements` ni un `jstring`.
//!   Kotlin pone su array a cero al volver (`Nucleo.conSecreto`).

use core::any::Any;
use core::ffi::c_void;
use std::panic::{AssertUnwindSafe, catch_unwind};
use std::sync::OnceLock;

use jni::objects::{JClass, JString, JThrowable};
use jni::refs::Global;
use jni::sys::{JNI_ERR, JNI_VERSION_1_6, jint};
use jni::{Env, EnvUnowned, JValue, JavaVM, NativeMethod, Outcome, jni_sig, jni_str};

use crate::error::Codigo;

/// La clase de `NucleoException`, guardada en `JNI_OnLoad` (con el cargador de
/// clases de la app, que es el que ve `System.loadLibrary`).
static EXCEPCION: OnceLock<Global<JClass<'static>>> = OnceLock::new();

impl From<jni::errors::Error> for Codigo {
    fn from(_: jni::errors::Error) -> Self {
        Codigo::Interno
    }
}

/// Ejecuta una entrada: captura un *panic* y convierte un `Err` en una
/// excepción de Kotlin. Lo que devuelve con error es `R::default()`, que
/// Kotlin no ve porque hay una excepción pendiente.
fn entrada<'local, R: Default>(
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
    entrada(&mut env, |env| Ok(env.new_string(crate::version())?))
}

#[cfg(feature = "test-rng")]
mod prueba {
    //! Entradas que solo existen con `test-rng`: las usan los tests de Kotlin
    //! (`NucleoPuenteTest`) y nunca están en la `.so` de *release*.
    use jni::objects::{JByteArray, JCharArray, JClass};
    use jni::sys::jint;
    use jni::{Env, EnvUnowned, jni_str};

    use super::entrada;
    use crate::error::Codigo;
    use crate::prim::contrasena::{Uso, codificar};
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

    pub(super) extern "system" fn probar_error<'local>(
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
}

fn registrar(env: &mut Env<'_>) -> Result<(), Codigo> {
    let clase = env.find_class(jni_str!("app/seguridad/nucleo/NucleoNativo"))?;
    let excepcion = env.find_class(jni_str!("app/seguridad/nucleo/NucleoException"))?;
    let excepcion = env.new_global_ref(excepcion)?;
    // La app tiene un solo cargador de clases; si otro cargara la `.so`, se
    // quedaría la clase del primero (y `System.loadLibrary` lo impide antes).
    let _ = EXCEPCION.set(excepcion);

    #[cfg_attr(
        not(any(feature = "test-rng", feature = "prueba-abort")),
        allow(unused_mut)
    )]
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
    ];
    #[cfg(feature = "test-rng")]
    metodos.extend([
        // SAFETY: (EnvUnowned, JClass) -> (), estático `()V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarPanico"),
                jni_str!("()V"),
                prueba::probar_panico as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JByteArray) -> jint, estático `([B)I`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarSecreto"),
                jni_str!("([B)I"),
                prueba::probar_secreto as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jint) -> (), estático `(I)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarError"),
                jni_str!("(I)V"),
                prueba::probar_error as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JCharArray) -> jint, estático `([C)I`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarCopiaUtf16"),
                jni_str!("([C)I"),
                prueba::probar_copia_utf16 as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JCharArray, jint) -> JByteArray, estático `([CI)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarCodificarContrasena"),
                jni_str!("([CI)[B"),
                prueba::probar_codificar_contrasena as *mut c_void,
            )
        },
    ]);
    // Tarea 1.6 (FA0-10): solo en la `.so` de la variante pruebaAbort.
    #[cfg(feature = "prueba-abort")]
    metodos.push(
        // SAFETY: `probar_abort` es (EnvUnowned, JClass) -> (), estático `()V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarAbort"),
                jni_str!("()V"),
                crate::prueba_abort::probar_abort as *mut c_void,
            )
        },
    );
    // SAFETY: cada `NativeMethod` de arriba apunta a una función con la firma
    // que declara (comprobado en su línea), y la clase es la que las declara.
    unsafe { env.register_native_methods(&clase, &metodos)? };
    Ok(())
}

/// Lo llama la JVM al cargar la `.so` (`System.loadLibrary`).
///
/// Instala el *hook* de *panic* vacío y registra las entradas.
#[unsafe(no_mangle)]
pub extern "system" fn JNI_OnLoad(vm: *mut jni::sys::JavaVM, _: *mut c_void) -> jint {
    let resultado = catch_unwind(AssertUnwindSafe(|| {
        std::panic::set_hook(Box::new(|_| {}));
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
