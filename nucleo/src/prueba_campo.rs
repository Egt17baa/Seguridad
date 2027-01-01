// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El puente del campo de contraseña de prueba (3.0, parte 0 bis, tarea 0b.3):
//! solo con la *feature* `prueba-campo`, que nunca va en la `.so` de *release*
//! (la CI lo comprueba con su marcador, `scripts/nucleo/comprobar-so.sh`). La
//! usa solo la variante `pruebaCampo` de la app, que no se publica.
//!
//! Kotlin tiene el número de cada campo, nunca un puntero. El texto entra en un
//! `char[]`, que Kotlin pone a cero, y solo sale con [`leer`], para pintarlo.

use core::ffi::c_void;

use jni::objects::{JByteArray, JCharArray, JClass};
use jni::sys::{jboolean, jint, jlong, jsize};
use jni::{Env, EnvUnowned, NativeMethod, jni_str};
use zeroize::Zeroizing;

use crate::campo::{Campo, TOPE, Tabla};
use crate::error::Codigo;
// Las del campo van en el hilo principal, donde no se borra la pila. Lo que queda en ella lo decide la parte 4, antes de que el campo entre en
// la app.
use crate::jni::{copiar_utf16, entrada_sin_borrar as entrada};
use crate::prim::reservar;
use crate::prim::resumen::{Resumen, resumir};
use crate::secreto::Secreto;

/// Los campos del proceso. Una sola tabla: así un número no se repite nunca.
static TABLA: Tabla = Tabla::nueva();

/// Copia lo que llega del teclado o del portapapeles. El largo se compara con
/// [`TOPE`] **antes** de copiar, que reserva lo que mida el array (decisión
/// (a)): lo que no cabría en ningún campo es [`Codigo::ArgumentoInvalido`].
fn copiar_del_teclado(env: &Env<'_>, array: &JCharArray<'_>) -> Result<Secreto<Vec<u16>>, Codigo> {
    if array.len(env)? > TOPE {
        return Err(Codigo::ArgumentoInvalido);
    }
    copiar_utf16(env, array)
}

/// Las unidades que se leen desde `desde` en un destino de `sitio` unidades:
/// las que haya, sin pasar de él. Desde el final justo no hay ninguna, y más
/// allá es [`Codigo::ArgumentoInvalido`].
fn tramo(unidades: &[u16], desde: jint, sitio: usize) -> Result<&[u16], Codigo> {
    let desde = usize::try_from(desde).map_err(|_| Codigo::ArgumentoInvalido)?;
    let resto = unidades.get(desde..).ok_or(Codigo::ArgumentoInvalido)?;
    Ok(&resto[..sitio.min(resto.len())])
}

/// El SHA-256 de las unidades en UTF-16LE. Los bytes intermedios se ponen a
/// cero al soltarse.
fn resumen_de(unidades: &[u16]) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let mut bytes = Zeroizing::new(Vec::new());
    reservar(&mut bytes, unidades.len() * 2)?;
    for u in unidades {
        bytes.extend_from_slice(&u.to_le_bytes());
    }
    resumir(Resumen::Sha256, &bytes)
}

/// `NucleoNativo.probarCampoCrear()`: abre un campo vacío y da su número. Con 32 abiertos, `ARGUMENTO_INVALIDO`.
extern "system" fn crear<'local>(mut env: EnvUnowned<'local>, _: JClass<'local>) -> jlong {
    entrada(&mut env, |_: &mut Env<'local>| TABLA.crear())
}

/// `NucleoNativo.probarCampoSoltar(id)`: cierra el campo y pone a cero su texto.
extern "system" fn soltar<'local>(mut env: EnvUnowned<'local>, _: JClass<'local>, id: jlong) {
    entrada(&mut env, |_: &mut Env<'local>| TABLA.soltar(id));
}

/// `NucleoNativo.probarCampoConfirmar(id, unidades)`: [`Campo::confirmar`].
extern "system" fn confirmar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    unidades: JCharArray<'local>,
) {
    entrada(&mut env, |env| {
        let unidades = copiar_del_teclado(env, &unidades)?;
        TABLA.con(id, |c| c.confirmar(unidades.exponer()))
    });
}

/// `NucleoNativo.probarCampoComponer(id, unidades)`: [`Campo::componer`].
extern "system" fn componer<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    unidades: JCharArray<'local>,
) {
    entrada(&mut env, |env| {
        let unidades = copiar_del_teclado(env, &unidades)?;
        TABLA.con(id, |c| c.componer(unidades.exponer()))
    });
}

/// `NucleoNativo.probarCampoTerminar(id)`: [`Campo::terminar`].
extern "system" fn terminar<'local>(mut env: EnvUnowned<'local>, _: JClass<'local>, id: jlong) {
    entrada(&mut env, |_: &mut Env<'local>| {
        TABLA.con(id, |c| {
            c.terminar();
            Ok(())
        })
    });
}

/// `NucleoNativo.probarCampoBorrar(id, antes, enPuntos)`: [`Campo::borrar`]. Un `antes` negativo es
/// `ARGUMENTO_INVALIDO`.
extern "system" fn borrar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    antes: jint,
    en_puntos: jboolean,
) {
    entrada(&mut env, |_: &mut Env<'local>| {
        let antes = usize::try_from(antes).map_err(|_| Codigo::ArgumentoInvalido)?;
        TABLA.con(id, |c| {
            c.borrar(antes, en_puntos);
            Ok(())
        })
    });
}

/// `NucleoNativo.probarCampoVaciar(id)`: [`Campo::vaciar`].
extern "system" fn vaciar<'local>(mut env: EnvUnowned<'local>, _: JClass<'local>, id: jlong) {
    entrada(&mut env, |_: &mut Env<'local>| {
        TABLA.con(id, |c| {
            c.vaciar();
            Ok(())
        })
    });
}

/// `NucleoNativo.probarCampoLargo(id, enPuntos)`: [`Campo::largo`].
extern "system" fn largo<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    en_puntos: jboolean,
) -> jint {
    entrada(&mut env, |_: &mut Env<'local>| {
        TABLA.con(id, |c| {
            jint::try_from(c.largo(en_puntos)).map_err(|_| Codigo::Interno)
        })
    })
}

/// `NucleoNativo.probarCampoLeer(id, desde, destino)`: copia en `destino` lo que quepa desde la unidad `desde`
/// ([`tramo`]) y da cuántas. Van del búfer al array de Kotlin sin otra copia en Rust; Kotlin pone `destino` a cero.
extern "system" fn leer<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    desde: jint,
    destino: JCharArray<'local>,
) -> jint {
    entrada(&mut env, |env| {
        let sitio = destino.len(env)?;
        TABLA.con(id, |c: &mut Campo| {
            let unidades = tramo(c.unidades(), desde, sitio)?;
            destino.set_region(env, 0, unidades)?;
            jsize::try_from(unidades.len()).map_err(|_| Codigo::Interno)
        })
    })
}

/// `NucleoNativo.probarCampoResumen(id)`: el SHA-256 de las unidades en UTF-16LE, para que las pruebas comparen dos
/// campos sin sacar el texto.
extern "system" fn resumen<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let resumen = TABLA.con(id, |c| resumen_de(c.unidades()))?;
        Ok(env.byte_array_from_slice(&resumen)?)
    })
}

/// Las entradas del campo, que `registrar` añade solo con `prueba-campo`.
pub(crate) fn metodos() -> [NativeMethod<'static>; 10] {
    [
        // SAFETY: (EnvUnowned, JClass) -> jlong, estático `()J`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarCampoCrear"),
                jni_str!("()J"),
                crear as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong) -> (), estático `(J)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarCampoSoltar"),
                jni_str!("(J)V"),
                soltar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, JCharArray) -> (), estático `(J[C)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarCampoConfirmar"),
                jni_str!("(J[C)V"),
                confirmar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, JCharArray) -> (), estático `(J[C)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarCampoComponer"),
                jni_str!("(J[C)V"),
                componer as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong) -> (), estático `(J)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarCampoTerminar"),
                jni_str!("(J)V"),
                terminar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, jint, jboolean) -> (), estático `(JIZ)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarCampoBorrar"),
                jni_str!("(JIZ)V"),
                borrar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong) -> (), estático `(J)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarCampoVaciar"),
                jni_str!("(J)V"),
                vaciar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, jboolean) -> jint, estático `(JZ)I`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarCampoLargo"),
                jni_str!("(JZ)I"),
                largo as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, jint, JCharArray) -> jint, estático `(JI[C)I`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarCampoLeer"),
                jni_str!("(JI[C)I"),
                leer as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong) -> JByteArray, estático `(J)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("probarCampoResumen"),
                jni_str!("(J)[B"),
                resumen as *mut c_void,
            )
        },
    ]
}

#[cfg(test)]
mod tests {
    use super::tramo;
    use crate::error::Codigo;

    /// Lo que hay desde `desde`, sin pasar del destino y sin tocar nada: ni un
    /// sustituto suelto ni un par partido por el final del destino.
    #[test]
    fn el_tramo_da_lo_que_cabe_tal_cual() {
        let u = [0x61, 0xD83D, 0xDE00, 0x62];
        assert_eq!(tramo(&u, 0, 4), Ok(&u[..]));
        assert_eq!(tramo(&u, 0, 9), Ok(&u[..]));
        assert_eq!(tramo(&u, 0, 2), Ok(&u[..2]), "parte el par");
        assert_eq!(tramo(&u, 2, 1), Ok(&u[2..3]), "la mitad de un par");
        assert_eq!(tramo(&u, 3, 5), Ok(&u[3..]));
        assert_eq!(tramo(&u, 0, 0), Ok(&[][..]));
        assert_eq!(tramo(&u, 4, 5), Ok(&[][..]), "desde el final justo");
        assert_eq!(tramo(&[], 0, 5), Ok(&[][..]));
        let largo = vec![0x61; crate::campo::TOPE];
        assert_eq!(tramo(&largo, 0, 5000), Ok(&largo[..]));
    }

    #[test]
    fn el_tramo_fuera_del_texto_se_rechaza() {
        for desde in [5, i32::MAX, -1, i32::MIN] {
            assert_eq!(
                tramo(&[1, 2, 3, 4], desde, 9),
                Err(Codigo::ArgumentoInvalido)
            );
        }
        assert_eq!(tramo(&[], 1, 0), Err(Codigo::ArgumentoInvalido));
    }
}
