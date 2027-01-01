// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Las entradas de la bóveda abierta (3.0, parte 3, tarea 3.12), las de `NucleoSesion` en Kotlin: los parámetros de cada una están allí.
//!
//! La tabla de las bóvedas es una sola, [`SESIONES`]. Lo que se deriva o se lee del archivo va antes de tomar el turno, y el array de
//! Kotlin se crea en uno de estos dos sitios (R90):
//!
//! - lo sellado, que no es secreto, dentro del turno ([`array_sellado`]): si no cabe, el borrador se descarta ahí mismo;
//! - lo que se ha leído, fuera, desde memoria de Rust que se borra ([`dar_leido`]): después se mira otra vez la marca y, si ya no vale, el array
//!   se pone a cero.

use core::ffi::c_void;

use jni::objects::{
    JByteArray, JCharArray, JClass, JIntArray, JLongArray, JPrimitiveArray, TypeArray,
};
use jni::sys::{jboolean, jint, jlong, jsize};
use jni::{Env, EnvUnowned, NativeMethod, jni_str};
use zeroize::Zeroizing;

use super::boveda::copiar_dek;
use super::{copiar_bytes, copiar_contrasena, entrada, entrada_sin_borrar, escribir_tramo, monton};
use crate::bloque::{self, Parte};
use crate::boveda::cambios::{Cambio, Maestra};
use crate::boveda::json_escribir::escribir_datos_para_kotlin;
use crate::boveda::json_leer::leer_datos;
use crate::boveda::limites::{BOVEDA, MARGEN};
use crate::boveda::modelo::VERSION;
use crate::boveda::poner;
use crate::boveda::sesion::{Sesion, Sesiones, Sucesos, a_la_vista, crear, nombre_con_maestra};
use crate::boveda::texto::Texto;
use crate::error::Codigo;
use crate::prim::kdf::Coste;

/// Las bóvedas abiertas de la app.
pub(super) static SESIONES: Sesiones = Sesiones::nueva();

/// Lo que puede medir un archivo: el `.json` más grande que admite hoy Kotlin, el de «Importar copia» (`VAULT_IMPORT_MAX_BYTES`).
const ARCHIVO: usize = 40 * 1024 * 1024;
/// Lo que pueden medir los datos de un cambio.
const DATOS: usize = 512 * 1024;
/// Lo que puede medir la bóveda entera que llega de Kotlin.
const JSON: usize = BOVEDA + MARGEN;

/// Los cambios de `sesionCambiar` que ya se hacen (§3.5 del plan). Los demás llegan con la tarea 3.17.
const A_LA_PAPELERA: jint = 4;
const USADA: jint = 11;

/// [`copiar_bytes`] con un tope, que se mira antes de reservar: [`Codigo::DemasiadoGrande`].
fn copiar_hasta(
    env: &Env<'_>,
    array: &JByteArray<'_>,
    tope: usize,
) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    if array.len(env)? > tope {
        return Err(Codigo::DemasiadoGrande);
    }
    copiar_bytes(env, array)
}

/// El coste que pide Kotlin: la memoria (KiB), las pasadas y los carriles.
fn copiar_coste(env: &Env<'_>, array: &JIntArray<'_>) -> Result<Coste, Codigo> {
    let mut v = [0; 3];
    if array.len(env)? != v.len() {
        return Err(Codigo::ArgumentoInvalido);
    }
    array.get_region(env, 0, &mut v)?;
    Coste::del_puente(v[0], v[1], v[2])
}

/// Pone a cero `array`, donde se van a dejar `n` números, si los mide. Va antes que nada: si la llamada falla, Kotlin no lee los de otra.
fn vaciar(env: &Env<'_>, array: &JLongArray<'_>, n: usize) -> Result<(), Codigo> {
    if array.len(env)? != n {
        return Err(Codigo::ArgumentoInvalido);
    }
    poner_a_cero(env, array, n)
}

/// Un array nuevo de Kotlin. En los tests puede fallar, como una reserva.
fn array_nuevo<'local, T: TypeArray>(
    env: &mut Env<'local>,
    n: usize,
) -> Result<JPrimitiveArray<'local, T>, Codigo> {
    #[cfg(feature = "test-rng")]
    if crate::prim::fallos::toca_fallar() {
        return Err(Codigo::SinMemoria);
    }
    Ok(JPrimitiveArray::new(env, n)?)
}

/// El array con los bytes sellados de un archivo. Se llama con el turno tomado, para que un fallo descarte el borrador.
fn array_sellado<'local>(
    env: &mut Env<'local>,
    bytes: &[u8],
) -> Result<JByteArray<'local>, Codigo> {
    let array = array_nuevo(env, bytes.len())?;
    escribir_tramo(env, &array, 0, bytes)?;
    Ok(array)
}

/// El array de Kotlin con lo que se ha leído de una sesión: `n` elementos, que pone `llenar`. Se llama **sin** el turno, que no debe
/// esperar a la JVM. Si al acabar la sesión ya no `vale`, o algo falla, el array se pone a cero antes de dar el error,
/// que es el suyo aunque borrarlo también falle.
fn dar_leido<'local, T: TypeArray + Copy + Default + PartialEq>(
    env: &mut Env<'local>,
    n: usize,
    llenar: impl FnOnce(&Env<'_>, &JPrimitiveArray<'_, T>) -> Result<(), Codigo>,
    vale: impl FnOnce() -> Result<(), Codigo>,
) -> Result<JPrimitiveArray<'local, T>, Codigo> {
    let array = array_nuevo(env, n)?;
    if let Err(e) = llenar(env, &array).and_then(|()| vale()) {
        let _ = poner_a_cero(env, &array, n);
        #[cfg(feature = "test-rng")]
        prueba::apuntar(env, &array, n)?;
        return Err(e);
    }
    Ok(array)
}

fn poner_a_cero<T: TypeArray + Copy + Default>(
    env: &Env<'_>,
    array: &JPrimitiveArray<'_, T>,
    n: usize,
) -> Result<(), Codigo> {
    let ceros = [T::default(); 1024];
    for en in (0..n).step_by(ceros.len()) {
        let parte = &ceros[..ceros.len().min(n - en)];
        array.set_region(env, inicio(en)?, parte)?;
    }
    Ok(())
}

fn inicio(en: usize) -> Result<jsize, Codigo> {
    jsize::try_from(en).map_err(|_| Codigo::Interno)
}

/// [`dar_leido`] de unos bytes.
fn dar_bytes<'local>(
    env: &mut Env<'local>,
    id: jlong,
    bytes: &[u8],
) -> Result<JByteArray<'local>, Codigo> {
    dar_leido(
        env,
        bytes.len(),
        |env, array| escribir_tramo(env, array, 0, bytes),
        || SESIONES.sigue(id),
    )
}

/// Las unidades UTF-16 que se escriben en cada `SetCharArrayRegion`.
const UNIDADES: usize = 8 * 1024;

/// Deja `texto` en `array`, en UTF-16 y por trozos. Aparte, como [`escribir_tramo`]: su búfer no se suma a lo más hondo (R71, R75).
#[inline(never)]
fn escribir_utf16(env: &Env<'_>, array: &JCharArray<'_>, texto: &str) -> Result<(), Codigo> {
    let mut trozo = Zeroizing::new([0u16; UNIDADES]);
    let mut unidades = texto.encode_utf16();
    let mut en = 0;
    loop {
        let mut n = 0;
        for (sitio, u) in trozo.iter_mut().zip(unidades.by_ref()) {
            *sitio = u;
            n += 1;
        }
        if n == 0 {
            return Ok(());
        }
        array.set_region(env, inicio(en)?, &trozo[..n])?;
        en += n;
    }
}

/// `NucleoSesion.archivoCabecera(archivo)`: un bloque con los números (versión, memoria, pasadas, carriles, revisión y hora de la maestra), el
/// formato y la sal, vacía si su Base64 está mal. Sin sesión.
extern "system" fn archivo_cabecera<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    archivo: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let archivo = copiar_hasta(env, &archivo, ARCHIVO)?;
        let a = a_la_vista(&archivo)?;
        let (memoria, pasadas, carriles) = a.kdf;
        let numeros = [
            a.version.into(),
            memoria.into(),
            pasadas.into(),
            carriles.into(),
            a.revision,
            a.revisada,
        ];
        let formato = core::str::from_utf8(&a.formato).map_err(|_| Codigo::Interno)?;
        let formato = Texto::de(formato.encode_utf16())?;
        let sal = match a.sal() {
            Ok(sal) => sal,
            Err(Codigo::SinMemoria) => return Err(Codigo::SinMemoria),
            Err(_) => Vec::new(),
        };
        let partes = [
            Parte::Numeros(&numeros),
            Parte::Texto(&formato),
            Parte::Bytes(&sal),
        ];
        Ok(env.byte_array_from_slice(&bloque::escribir(partes.into_iter())?)?)
    })
}

/// `NucleoSesion.sesionReservar()`: un número para la sesión que se va a abrir, crear o importar ([`Sesiones::reservar_numero`]).
extern "system" fn sesion_reservar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
) -> jlong {
    entrada(&mut env, |_| SESIONES.reservar_numero())
}

/// Lo común de abrir e importar: `abrir` da la sesión, `sucesos` recibe lo que ha pasado, también con un error, y `meter` la guarda. Da el
/// número del borrador que hay que escribir, o 0. Después de guardarla no puede fallar nada: Kotlin no sabría que está.
fn abrir_y_meter(
    env: &Env<'_>,
    id: jlong,
    sucesos: &JLongArray<'_>,
    abrir: impl FnOnce(&mut i64, &mut bool) -> Result<(Sesion, Sucesos), Codigo>,
    meter: impl FnOnce(&Sesiones, i64, Sesion) -> Result<(), Codigo>,
) -> Result<jlong, Codigo> {
    let (mut detalle, mut buena) = (0, false);
    let r = abrir(&mut detalle, &mut buena);
    let hubo = r.as_ref().map_or_else(|_| Sucesos::default(), |r| r.1);
    let vaciadas = i64::try_from(hubo.vaciadas).map_err(|_| Codigo::Interno)?;
    let numeros = [
        hubo.coste_mantenido.into(),
        vaciadas,
        hubo.saltada.into(),
        hubo.subida.into(),
        buena.into(),
        detalle,
    ];
    sucesos.set_region(env, 0, &numeros)?;
    let (sesion, _) = r?;
    let borrador = sesion.borrador();
    meter(&SESIONES, id, sesion)?;
    Ok(borrador)
}

/// Los números de `sucesos`.
const SUCESOS: usize = 6;

/// `NucleoSesion.sesionNuevaCreada(id, maestra, montonKiB, coste, ahora, datos)`: una bóveda nueva y vacía ([`crear`]).
extern "system" fn sesion_nueva_creada<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    maestra: JCharArray<'local>,
    monton_kib: jlong,
    coste: JIntArray<'local>,
    ahora: jlong,
    datos: JByteArray<'local>,
) -> jlong {
    entrada(&mut env, |env| {
        SESIONES.sigue_abriendo(id)?;
        let datos = copiar_hasta(env, &datos, DATOS)?;
        let [nombre] = bloque::leer_exacto(&datos)?;
        let nombre = Texto::de_utf16le(nombre)?;
        let coste = copiar_coste(env, &coste)?;
        let maestra = copiar_contrasena(env, &maestra)?;
        // El único límite que puede no cumplirse es el del nombre, y Kotlin no recibe cuál es.
        let (maestra, monton) = (maestra.exponer(), monton(monton_kib));
        let sesion = crear(maestra, monton, coste, ahora, nombre, &mut 0)?;
        let borrador = sesion.borrador();
        SESIONES.meter(id, sesion)?;
        Ok(borrador)
    })
}

/// `NucleoSesion.sesionNuevaMaestra(id, archivo, maestra, montonKiB, coste, ahora, marcaPapelera, sucesos)`: abre la bóveda con la
/// maestra ([`Sesiones::abrir_con_maestra`]).
extern "system" fn sesion_nueva_maestra<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    archivo: JByteArray<'local>,
    maestra: JCharArray<'local>,
    monton_kib: jlong,
    coste: JIntArray<'local>,
    ahora: jlong,
    marca_papelera: jlong,
    sucesos: JLongArray<'local>,
) -> jlong {
    entrada(&mut env, |env| {
        vaciar(env, &sucesos, SUCESOS)?;
        // No se mira si está bloqueada: antes hay que saber si la maestra era buena (§3.2).
        SESIONES.existe(id)?;
        let archivo = copiar_hasta(env, &archivo, ARCHIVO)?;
        let coste = copiar_coste(env, &coste)?;
        let maestra = copiar_contrasena(env, &maestra)?;
        abrir_y_meter(
            env,
            id,
            &sucesos,
            |_, buena| {
                SESIONES.abrir_con_maestra(
                    id,
                    &archivo,
                    maestra.exponer(),
                    monton(monton_kib),
                    coste,
                    ahora,
                    marca_papelera,
                    buena,
                )
            },
            Sesiones::meter_abierta,
        )
    })
}

/// `NucleoSesion.sesionNuevaClave(id, archivo, clave, ahora, marcaPapelera, sucesos)`: abre la bóveda con la clave de los datos, la que
/// guarda la huella ([`Sesiones::abrir_con_clave`]). Una que no mide 32 bytes no abre, como cualquier otra.
extern "system" fn sesion_nueva_clave<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    archivo: JByteArray<'local>,
    clave: JByteArray<'local>,
    ahora: jlong,
    marca_papelera: jlong,
    sucesos: JLongArray<'local>,
) -> jlong {
    entrada(&mut env, |env| {
        vaciar(env, &sucesos, SUCESOS)?;
        SESIONES.sigue(id)?;
        let archivo = copiar_hasta(env, &archivo, ARCHIVO)?;
        let clave = copiar_dek(env, &clave)?;
        abrir_y_meter(
            env,
            id,
            &sucesos,
            |_, _| SESIONES.abrir_con_clave(id, &archivo, &clave, ahora, marca_papelera),
            Sesiones::meter_abierta,
        )
    })
}

/// `NucleoSesion.sesionNuevaImportada(id, archivo, maestra, montonKiB, coste, ahora, etiquetaNueva, conAdjuntos, sucesos)`: la bóveda que
/// sale de una copia ([`Sesiones::importar`]).
extern "system" fn sesion_nueva_importada<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    archivo: JByteArray<'local>,
    maestra: JCharArray<'local>,
    monton_kib: jlong,
    coste: JIntArray<'local>,
    ahora: jlong,
    etiqueta_nueva: jboolean,
    con_adjuntos: jboolean,
    sucesos: JLongArray<'local>,
) -> jlong {
    entrada(&mut env, |env| {
        vaciar(env, &sucesos, SUCESOS)?;
        SESIONES.sigue_abriendo(id)?;
        let archivo = copiar_hasta(env, &archivo, ARCHIVO)?;
        let coste = copiar_coste(env, &coste)?;
        let maestra = copiar_contrasena(env, &maestra)?;
        abrir_y_meter(
            env,
            id,
            &sucesos,
            |detalle, buena| {
                SESIONES.importar(
                    id,
                    &archivo,
                    maestra.exponer(),
                    monton(monton_kib),
                    coste,
                    ahora,
                    etiqueta_nueva,
                    con_adjuntos,
                    detalle,
                    buena,
                )
            },
            Sesiones::meter,
        )
    })
}

/// `NucleoSesion.sesionBorrador(id, borrador)`: los bytes que hay que escribir, una sola vez ([`Sesion::entregar`]).
extern "system" fn sesion_borrador<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    borrador: jlong,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        SESIONES.con_y_termina(id, |s| {
            let bytes = s.entregar(borrador)?;
            array_sellado(env, &bytes)
        })
    })
}

/// `NucleoSesion.sesionConfirmar(id, borrador)`: lo escrito es lo que hay ([`Sesiones::confirmar`]).
extern "system" fn sesion_confirmar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    borrador: jlong,
) {
    entrada(&mut env, |_| {
        SESIONES.confirmar(id, borrador)?;
        Ok(())
    });
}

/// `NucleoSesion.sesionDescartar(id, borrador)`: no se ha escrito ([`Sesiones::descartar`]). Nunca lanza.
extern "system" fn sesion_descartar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    borrador: jlong,
) {
    entrada(&mut env, |_| {
        SESIONES.descartar(id, borrador);
        Ok(())
    });
}

/// `NucleoSesion.sesionBloquear(id, guardando)`: nadie más lee de ella ([`Sesiones::bloquear`]). Nunca lanza, ni espera, ni borra la pila: es la
/// única que corre en el hilo principal (D3-1), y no copia ningún secreto.
extern "system" fn sesion_bloquear<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    guardando: jboolean,
) {
    entrada_sin_borrar(&mut env, |_| {
        SESIONES.bloquear(id, guardando);
        Ok(())
    });
}

/// `NucleoSesion.sesionSoltar(id)`: la borra entera y deja libre su número ([`Sesiones::soltar`]). Nunca lanza.
extern "system" fn sesion_soltar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
) {
    entrada(&mut env, |_| {
        SESIONES.soltar(id);
        Ok(())
    });
}

/// `NucleoSesion.sesionEstado(id)`: los números de [`Sesion::estado`].
extern "system" fn sesion_estado<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
) -> JLongArray<'local> {
    entrada(&mut env, |env| {
        let estado = SESIONES.con(id, Sesion::estado)?;
        dar_leido(
            env,
            estado.len(),
            |env, array| Ok(array.set_region(env, 0, &estado)?),
            || SESIONES.sigue(id),
        )
    })
}

/// `NucleoSesion.sesionTextos(id)`: un bloque con el nombre de la bóveda y su etiqueta.
extern "system" fn sesion_textos<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let bloque = SESIONES.con(id, |s| {
            let o = s.confirmado()?.organizacion;
            bloque::escribir([Parte::Texto(&o.nombre), Parte::Texto(&o.etiqueta)].into_iter())
        })?;
        dar_bytes(env, id, &bloque)
    })
}

/// `NucleoSesion.sesionCopiaClave(id)`: la clave de los datos, para la huella ([`Sesion::copia_de_la_clave`]).
extern "system" fn sesion_copia_clave<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let clave = SESIONES.con(id, Sesion::copia_de_la_clave)?;
        dar_bytes(env, id, &clave[..])
    })
}

/// `NucleoSesion.sesionComprobarMaestra(id, maestra, montonKiB)`: si es la de la bóveda abierta. Deriva sin el turno.
extern "system" fn sesion_comprobar_maestra<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    maestra: JCharArray<'local>,
    monton_kib: jlong,
) -> jboolean {
    entrada(&mut env, |env| {
        let sobre = SESIONES.con(id, Sesion::sobre)?;
        let maestra = copiar_contrasena(env, &maestra)?;
        let es = sobre.es_su_maestra(maestra.exponer(), monton(monton_kib))?;
        SESIONES.sigue(id)?;
        Ok(es)
    })
}

/// `NucleoSesion.sesionNombreConMaestra(archivo, maestra, montonKiB)`: un bloque con el nombre que lleva dentro un archivo
/// ([`nombre_con_maestra`]). Sin sesión.
extern "system" fn sesion_nombre_con_maestra<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    archivo: JByteArray<'local>,
    maestra: JCharArray<'local>,
    monton_kib: jlong,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let archivo = copiar_hasta(env, &archivo, ARCHIVO)?;
        let maestra = copiar_contrasena(env, &maestra)?;
        let nombre = nombre_con_maestra(&archivo, maestra.exponer(), monton(monton_kib))?;
        let bloque = bloque::escribir([Parte::Texto(&nombre)].into_iter())?;
        Ok(env.byte_array_from_slice(&bloque)?)
    })
}

/// Lo común de guardar: prepara `cambio`, lo sella y da los bytes que hay que escribir; `None` si no hay nada que cambiar. `resultado`
/// recibe el número del borrador y, con [`Codigo::NoCabe`], el límite que no se cumple. Todo dentro del mismo turno: si algo falla, también
/// el array, no queda borrador.
fn guardar<'local>(
    env: &mut Env<'local>,
    id: jlong,
    cambio: Cambio,
    ahora: jlong,
    resultado: &JLongArray<'_>,
) -> Result<Option<JByteArray<'local>>, Codigo> {
    SESIONES.con_y_termina(id, |s| {
        let mut detalle = 0;
        let preparado = s.preparar(cambio, ahora, &mut detalle);
        resultado.set_region(env, 0, &[0, detalle])?;
        let Some(borrador) = preparado? else {
            return Ok(None);
        };
        let bytes = s.entregar(borrador)?;
        let array = array_sellado(env, &bytes)?;
        resultado.set_region(env, 0, &[borrador, 0])?;
        Ok(Some(array))
    })
}

/// Los números de `resultado`.
const RESULTADO: usize = 2;

/// `NucleoSesion.sesionCambiarMaestra(id, maestra, montonKiB, coste, ahora, resultado)`: otra maestra y otra clave de los datos. Deriva sin el
/// turno: antes mira que se pueda y, después, se vuelve a mirar todo.
extern "system" fn sesion_cambiar_maestra<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    maestra: JCharArray<'local>,
    monton_kib: jlong,
    coste: JIntArray<'local>,
    ahora: jlong,
    resultado: JLongArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        vaciar(env, &resultado, RESULTADO)?;
        SESIONES.con_y_termina(id, |s| s.admite_un_cambio())?;
        let coste = copiar_coste(env, &coste)?;
        let maestra = copiar_contrasena(env, &maestra)?;
        let nueva = Maestra::nueva(maestra.exponer(), monton(monton_kib), coste, ahora)?;
        drop(maestra);
        let bytes = guardar(env, id, Cambio::Maestra(nueva), ahora, &resultado)?;
        bytes.ok_or(Codigo::Interno)
    })
}

/// `NucleoSesion.sesionEsLoGuardado(id, archivo)`: si `archivo` es el que se escribió ([`Sesion::es_lo_guardado`]).
extern "system" fn sesion_es_lo_guardado<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    archivo: JByteArray<'local>,
) -> jboolean {
    entrada(&mut env, |env| {
        // Una bloqueada no copia el archivo.
        SESIONES.sigue(id)?;
        let archivo = copiar_hasta(env, &archivo, ARCHIVO)?;
        SESIONES.con(id, |s| s.es_lo_guardado(&archivo))
    })
}

/// `NucleoSesion.sesionSellar(id)`: el archivo de lo confirmado, sellado otra vez ([`Sesion::sellar`]).
extern "system" fn sesion_sellar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        SESIONES.con(id, |s| {
            let bytes = s.sellar(|| SESIONES.sigue(id))?;
            array_sellado(env, &bytes)
        })
    })
}

/// `NucleoSesion.sesionAdjuntos(id)`: un bloque con cuatro partes por adjunto, los de lo confirmado y los del borrador: su id, su SHA-256, su
/// tamaño y su nombre. Con un guardado en curso, solo si no hay nada confirmado (R5), y eso se mira también al acabar.
extern "system" fn sesion_adjuntos<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let bloque = SESIONES.con_adjuntos(id, |s| {
            bloque::escribir(s.adjuntos().flat_map(|a| {
                [
                    Parte::Texto(&a.id),
                    Parte::Texto(&a.sha256),
                    Parte::Numeros(core::slice::from_ref(&a.tamano)),
                    Parte::Texto(&a.nombre),
                ]
            }))
        })?;
        dar_leido(
            env,
            bloque.len(),
            |env, array| escribir_tramo(env, array, 0, &bloque),
            || SESIONES.con_adjuntos(id, |_| Ok(())),
        )
    })
}

/// El cambio `que` con sus datos, un bloque.
fn leer_cambio(que: jint, datos: &[u8]) -> Result<Cambio, Codigo> {
    match que {
        A_LA_PAPELERA => {
            let mut ids = Vec::new();
            for id in bloque::leer(datos)? {
                poner(&mut ids, Texto::de_utf16le(id)?)?;
            }
            Ok(Cambio::Papelera(ids))
        }
        USADA => {
            let [id] = bloque::leer_exacto(datos)?;
            Ok(Cambio::Usada(Texto::de_utf16le(id)?))
        }
        _ => Err(Codigo::ArgumentoInvalido),
    }
}

/// `NucleoSesion.sesionCambiar(id, que, datos, ahora, resultado)`: un cambio en la bóveda ([`guardar`]).
extern "system" fn sesion_cambiar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    que: jint,
    datos: JByteArray<'local>,
    ahora: jlong,
    resultado: JLongArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        vaciar(env, &resultado, RESULTADO)?;
        // Antes de copiar nada en claro: también si ya se entregó y la sesión no está.
        SESIONES.con_y_termina(id, |s| s.admite_un_cambio())?;
        let datos = copiar_hasta(env, &datos, DATOS)?;
        let cambio = leer_cambio(que, &datos)?;
        Ok(guardar(env, id, cambio, ahora, &resultado)?.unwrap_or_default())
    })
}

/// `NucleoSesion.entradasParaKotlinTemporal(id, revision)`: la bóveda entera en JSON, y su revisión. Solo hasta la tarea 3.20.
extern "system" fn entradas_para_kotlin_temporal<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    revision: JLongArray<'local>,
) -> JCharArray<'local> {
    entrada(&mut env, |env| {
        vaciar(env, &revision, 1)?;
        let (json, n) = SESIONES.con(id, |s| {
            Ok((escribir_datos_para_kotlin(&s.confirmado()?)?, s.revision()))
        })?;
        let texto = core::str::from_utf8(&json).map_err(|_| Codigo::Interno)?;
        revision.set_region(env, 0, &[n])?;
        dar_leido(
            env,
            texto.encode_utf16().count(),
            |env, array| escribir_utf16(env, array, texto),
            || SESIONES.sigue(id),
        )
    })
}

/// `NucleoSesion.reemplazarDatosTemporal(id, revision, json, ahora, resultado)`: la bóveda entera, tal como la deja Kotlin, si la confirmada
/// sigue siendo la de esa revisión ([`guardar`]). Solo hasta la parte 5.
extern "system" fn reemplazar_datos_temporal<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    revision: jlong,
    json: JByteArray<'local>,
    ahora: jlong,
    resultado: JLongArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        vaciar(env, &resultado, RESULTADO)?;
        // Antes de copiar nada en claro: también si ya se entregó y la sesión no está.
        SESIONES.con_y_termina(id, |s| s.admite_un_cambio())?;
        let json = copiar_hasta(env, &json, JSON)?;
        let datos = leer_datos(&json, VERSION)?;
        drop(json);
        let cambio = Cambio::Reemplazar { datos, revision };
        Ok(guardar(env, id, cambio, ahora, &resultado)?.unwrap_or_default())
    })
}

/// Los métodos de `NucleoSesion`, que registra `super::registrar_carriles`.
#[expect(clippy::too_many_lines, reason = "es la lista de los métodos")]
pub(super) fn metodos_sesion() -> Vec<NativeMethod<'static>> {
    vec![
        // SAFETY: (EnvUnowned, JClass, JByteArray) -> JByteArray, estático `([B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("archivoCabecera"),
                jni_str!("([B)[B"),
                archivo_cabecera as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass) -> jlong, estático `()J`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionReservar"),
                jni_str!("()J"),
                sesion_reservar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, JCharArray, jlong, JIntArray, jlong, JByteArray) -> jlong, estático `(J[CJ[IJ[B)J`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionNuevaCreada"),
                jni_str!("(J[CJ[IJ[B)J"),
                sesion_nueva_creada as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, JByteArray, JCharArray, jlong, JIntArray, jlong, jlong, JLongArray) -> jlong,
        // estático `(J[B[CJ[IJJ[J)J`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionNuevaMaestra"),
                jni_str!("(J[B[CJ[IJJ[J)J"),
                sesion_nueva_maestra as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, JByteArray, JByteArray, jlong, jlong, JLongArray) -> jlong, estático `(J[B[BJJ[J)J`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionNuevaClave"),
                jni_str!("(J[B[BJJ[J)J"),
                sesion_nueva_clave as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, JByteArray, JCharArray, jlong, JIntArray, jlong, jboolean, jboolean, JLongArray) -> jlong,
        // estático `(J[B[CJ[IJZZ[J)J`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionNuevaImportada"),
                jni_str!("(J[B[CJ[IJZZ[J)J"),
                sesion_nueva_importada as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, jlong) -> JByteArray, estático `(JJ)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionBorrador"),
                jni_str!("(JJ)[B"),
                sesion_borrador as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, jlong) -> (), estático `(JJ)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionConfirmar"),
                jni_str!("(JJ)V"),
                sesion_confirmar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, jlong) -> (), estático `(JJ)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionDescartar"),
                jni_str!("(JJ)V"),
                sesion_descartar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, jboolean) -> (), estático `(JZ)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionBloquear"),
                jni_str!("(JZ)V"),
                sesion_bloquear as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong) -> (), estático `(J)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionSoltar"),
                jni_str!("(J)V"),
                sesion_soltar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong) -> JLongArray, estático `(J)[J`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionEstado"),
                jni_str!("(J)[J"),
                sesion_estado as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong) -> JByteArray, estático `(J)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionTextos"),
                jni_str!("(J)[B"),
                sesion_textos as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong) -> JByteArray, estático `(J)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionCopiaClave"),
                jni_str!("(J)[B"),
                sesion_copia_clave as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, JCharArray, jlong) -> jboolean, estático `(J[CJ)Z`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionComprobarMaestra"),
                jni_str!("(J[CJ)Z"),
                sesion_comprobar_maestra as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JByteArray, JCharArray, jlong) -> JByteArray, estático `([B[CJ)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionNombreConMaestra"),
                jni_str!("([B[CJ)[B"),
                sesion_nombre_con_maestra as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, JCharArray, jlong, JIntArray, jlong, JLongArray) -> JByteArray, estático `(J[CJ[IJ[J)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionCambiarMaestra"),
                jni_str!("(J[CJ[IJ[J)[B"),
                sesion_cambiar_maestra as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, JByteArray) -> jboolean, estático `(J[B)Z`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionEsLoGuardado"),
                jni_str!("(J[B)Z"),
                sesion_es_lo_guardado as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong) -> JByteArray, estático `(J)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionSellar"),
                jni_str!("(J)[B"),
                sesion_sellar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong) -> JByteArray, estático `(J)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionAdjuntos"),
                jni_str!("(J)[B"),
                sesion_adjuntos as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, jint, JByteArray, jlong, JLongArray) -> JByteArray, estático `(JI[BJ[J)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("sesionCambiar"),
                jni_str!("(JI[BJ[J)[B"),
                sesion_cambiar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, JLongArray) -> JCharArray, estático `(J[J)[C`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("entradasParaKotlinTemporal"),
                jni_str!("(J[J)[C"),
                entradas_para_kotlin_temporal as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, jlong, JByteArray, jlong, JLongArray) -> JByteArray, estático `(JJ[BJ[J)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("reemplazarDatosTemporal"),
                jni_str!("(JJ[BJ[J)[B"),
                reemplazar_datos_temporal as *mut c_void,
            )
        },
    ]
}

/// Lo que solo usan los tests de Kotlin.
#[cfg(feature = "test-rng")]
pub(super) mod prueba {
    use core::cell::Cell;

    use super::{Codigo, Env, JPrimitiveArray, SESIONES, TypeArray, inicio, jint, jlong};
    use crate::prim::fallos;

    thread_local! {
        /// La sesión que bloquea [`bloquear`], y si es con un guardado en curso.
        static CUAL: Cell<(i64, bool)> = const { Cell::new((0, false)) };
        /// Cuántos elementos sin borrar ha dejado el último array que se ha puesto a cero; -1, no ha habido.
        static QUEDAN: Cell<i64> = const { Cell::new(-1) };
    }

    fn bloquear() {
        let (id, guardando) = CUAL.get();
        SESIONES.bloquear(id, guardando);
    }

    /// Antes de la reserva número `n` de este hilo, un array de Kotlin incluido, se bloquea la sesión `id`; 0 lo apaga. Da las que le faltaban a
    /// lo que se pidió antes.
    pub(crate) fn bloquear_en(id: jlong, guardando: bool, n: jint) -> Result<jint, Codigo> {
        let n = u32::try_from(n).map_err(|_| Codigo::ArgumentoInvalido)?;
        CUAL.set((id, guardando));
        QUEDAN.set(-1);
        jint::try_from(fallos::al_reservar(n, bloquear)).map_err(|_| Codigo::Interno)
    }

    pub(crate) fn quedan() -> jlong {
        QUEDAN.get()
    }

    pub(super) fn apuntar<T: TypeArray + Copy + Default + PartialEq>(
        env: &Env<'_>,
        array: &JPrimitiveArray<'_, T>,
        n: usize,
    ) -> Result<(), Codigo> {
        let mut quedan = 0;
        for en in 0..n {
            let mut uno = [T::default()];
            array.get_region(env, inicio(en)?, &mut uno)?;
            quedan += i64::from(uno[0] != T::default());
        }
        QUEDAN.set(quedan);
        Ok(())
    }
}
