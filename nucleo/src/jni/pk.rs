// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Las entradas de las identidades, los mensajes, las firmas y las tarjetas (desde la tarea 2.8), las de `NucleoPk` en Kotlin.
//!
//! Cada una pasa por `super::entrada` o, las tres que no tratan ningún secreto, por `super::entrada_sin_borrar`, y un secreto entra y sale como dice `mod.rs`.

use core::ffi::c_void;

use jni::objects::{JByteArray, JCharArray, JClass};
use jni::sys::{jboolean, jint, jlong};
use jni::{Env, EnvUnowned, NativeMethod, jni_str};
use zeroize::Zeroizing;

use super::{
    anadir_tramo, copiar_bytes, copiar_fijo, copiar_utf16, entrada, entrada_sin_borrar,
    escribir_tramo, formatos::FLUJOS,
};
use crate::error::Codigo;
use crate::manejador::Tabla;
use crate::pk::FIRMA_SUELTA;
use crate::pk::archivo;
use crate::pk::archivo_firmado::{self, ArchivoFirmado};
use crate::pk::firma::verificar;
use crate::pk::identidad::{Identidad, huella};
use crate::pk::mensaje::{self, Destinatario};
use crate::pk::tarjeta::{self, Nombre};
use crate::pk::texto_firmado;
use crate::prim::reservar;

/// Las identidades abiertas. Kotlin tiene el número (`Identity`) y lo suelta en su `close()`.
static IDENTIDADES: Tabla<Identidad> = Tabla::nueva();

/// Los archivos que se están leyendo para firmarlos o comprobar su firma (`signFile` y `verifyFileSignature`).
static FIRMAS_DE_ARCHIVO: Tabla<ArchivoFirmado> = Tabla::nueva();

/// Lo que se firma: `etiqueta` (que ya acaba en su byte 0) y `datos` detrás, en una sola reserva.
fn copiar_etiquetado(
    env: &Env<'_>,
    etiqueta: &JByteArray<'_>,
    datos: &JByteArray<'_>,
) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let (n, m) = (etiqueta.len(env)?, datos.len(env)?);
    let mut mensaje = Zeroizing::new(Vec::new());
    reservar(&mut mensaje, n.checked_add(m).ok_or(Codigo::SinMemoria)?)?;
    anadir_tramo(env, etiqueta, 0, n, &mut mensaje)?;
    anadir_tramo(env, datos, 0, m, &mut mensaje)?;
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

/// `NucleoPk.textoFirmar(id, texto)`: `texto` normalizado y firmado con la identidad `id`, en UTF-8 ([`texto_firmado`]). El
/// texto se prepara antes de entrar en la identidad: si está mal, se dice aunque ella esté cerrada.
extern "system" fn texto_firmar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    texto: JCharArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let mut mensaje = texto_firmado::preparar(copiar_utf16(env, &texto)?.exponer())?;
        IDENTIDADES.con(id, |identidad| {
            texto_firmado::firmar(identidad, &mut mensaje);
            Ok(())
        })?;
        Ok(env.byte_array_from_slice(texto_firmado::bloque(&mensaje))?)
    })
}

/// `NucleoPk.textoVerificar(texto, ed)`: el texto que firmó quien tiene la clave que se escribe en `ed`, normalizado y en UTF-8
/// ([`texto_firmado::verificar_texto`]).
extern "system" fn texto_verificar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    texto: JCharArray<'local>,
    ed: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        if ed.len(env)? != 32 {
            return Err(Codigo::ArgumentoInvalido);
        }
        // El tope, antes de copiar el texto.
        if texto.len(env)? > texto_firmado::MAXIMO {
            return Err(Codigo::DemasiadoGrande);
        }
        let (clave, mensaje) =
            texto_firmado::verificar_texto(copiar_utf16(env, &texto)?.exponer())?;
        ed.set_region(env, 0, &clave.map(u8::cast_signed))?;
        Ok(env.byte_array_from_slice(texto_firmado::bloque(&mensaje))?)
    })
}

/// `NucleoPk.firmaArchivoNueva()`: un archivo para firmarlo.
extern "system" fn firma_archivo_nueva<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
) -> jlong {
    entrada_sin_borrar(&mut env, |_| {
        FIRMAS_DE_ARCHIVO.meter(ArchivoFirmado::para_firmar())
    })
}

/// `NucleoPk.firmaArchivoNuevaVerificar(sgsig)`: un archivo para comprobar que `sgsig` es su firma.
extern "system" fn firma_archivo_nueva_verificar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    sgsig: JByteArray<'local>,
) -> jlong {
    entrada_sin_borrar(&mut env, |env| {
        // Un byte de más basta para ver que sobra, y la cabecera, que va antes, está en los cinco primeros.
        let mut suelta = [0i8; FIRMA_SUELTA + 1];
        let n = sgsig.len(env)?.min(suelta.len());
        sgsig.get_region(env, 0, &mut suelta[..n])?;
        let suelta = suelta.map(i8::cast_unsigned);
        FIRMAS_DE_ARCHIVO.meter(ArchivoFirmado::para_verificar(&suelta[..n])?)
    })
}

/// `NucleoPk.firmaArchivoDatos(id, bytes, largo)`: los `largo` primeros bytes de `bytes` son los siguientes del archivo `id`.
extern "system" fn firma_archivo_datos<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    bytes: JByteArray<'local>,
    largo: jint,
) {
    entrada(&mut env, |env| {
        let n = usize::try_from(largo).map_err(|_| Codigo::ArgumentoInvalido)?;
        if n > bytes.len(env)? {
            return Err(Codigo::ArgumentoInvalido);
        }
        let mut datos = Zeroizing::new(Vec::new());
        reservar(&mut datos, n)?;
        anadir_tramo(env, &bytes, 0, n, &mut datos)?;
        FIRMAS_DE_ARCHIVO.con(id, |archivo| archivo.datos(&datos))
    });
}

/// `NucleoPk.firmaArchivoFirmar(id, identidad)`: el `.sgsig` (101 bytes) del archivo `id`, que se termina. Un `con` no cabe
/// dentro de otro: primero sale el resumen, y después se entra en la identidad.
extern "system" fn firma_archivo_firmar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    identidad: jlong,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let resumen = FIRMAS_DE_ARCHIVO.con(id, ArchivoFirmado::terminar)?;
        let suelta = IDENTIDADES.con(identidad, |yo| archivo_firmado::firmar(yo, resumen))?;
        Ok(env.byte_array_from_slice(&suelta)?)
    })
}

/// `NucleoPk.firmaArchivoVerificar(id)`: la clave de quien firmó el archivo `id`, que se termina.
extern "system" fn firma_archivo_verificar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let ed = FIRMAS_DE_ARCHIVO.con(id, ArchivoFirmado::verificar)?;
        Ok(env.byte_array_from_slice(&ed)?)
    })
}

/// `NucleoPk.firmaArchivoSoltar(id)`: borra lo que se guarda del archivo.
extern "system" fn firma_archivo_soltar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
) {
    entrada(&mut env, |_| {
        FIRMAS_DE_ARCHIVO.soltar(id);
        Ok(())
    });
}

/// `NucleoPk.tarjetaEscribir(id, nombre)`: la tarjeta de la identidad `id` con `nombre` (en UTF-8). El nombre se comprueba antes
/// de entrar en la identidad.
extern "system" fn tarjeta_escribir<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    nombre: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let nombre = Nombre::de(&copiar_bytes(env, &nombre)?)?;
        let tarjeta = IDENTIDADES.con(id, |yo| tarjeta::escribir(yo, &nombre))?;
        Ok(env.byte_array_from_slice(&tarjeta)?)
    })
}

/// `NucleoPk.tarjetaNombre(nombre)`: `nombre` (en UTF-8) como iría en una tarjeta ([`Nombre::de`]), sin escribir ninguna.
extern "system" fn tarjeta_nombre<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    nombre: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        // El tope, antes de copiar: en NFC no cabrían de ninguna manera.
        if nombre.len(env)? > tarjeta::MAXIMO {
            return Err(Codigo::DemasiadoLargo);
        }
        let nombre = Nombre::de(&copiar_bytes(env, &nombre)?)?;
        Ok(env.byte_array_from_slice(nombre.bytes())?)
    })
}

/// `NucleoPk.tarjetaLeer(tarjeta, ed, kem)`: el nombre (en UTF-8) de una tarjeta que vale, y sus claves en `ed` (32) y `kem`
/// (1216) ([`tarjeta::leer`]).
extern "system" fn tarjeta_leer<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    bytes: JByteArray<'local>,
    ed: JByteArray<'local>,
    kem: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        if ed.len(env)? != 32 || kem.len(env)? != 1216 {
            return Err(Codigo::ArgumentoInvalido);
        }
        // El tope, antes de copiar.
        if bytes.len(env)? > tarjeta::MAXIMO {
            return Err(Codigo::DemasiadoGrande);
        }
        let copia = copiar_bytes(env, &bytes)?;
        let leida = tarjeta::leer(&copia)?;
        ed.set_region(env, 0, &leida.ed.map(u8::cast_signed))?;
        kem.set_region(env, 0, &leida.kem.map(u8::cast_signed))?;
        Ok(env.byte_array_from_slice(leida.nombre.as_bytes())?)
    })
}

/// `NucleoPk.huella(ed, kem)`: la huella de dos claves públicas, en ASCII ([`huella`]).
extern "system" fn huella_entrada<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    ed: JByteArray<'local>,
    kem: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada_sin_borrar(&mut env, |env| {
        let ed = copiar_fijo(env, &ed)?;
        let kem = copiar_fijo(env, &kem)?;
        Ok(env.byte_array_from_slice(&huella(&ed, &kem))?)
    })
}

/// `NucleoPk.mensajeCifrar(firmado, id, texto, ed, kem, ikmE)`: `texto` cifrado para quien tiene las claves `ed` y `kem`
/// ([`mensaje::cifrar`]), firmado por la identidad `id` si `firmado`. El texto y las claves se comprueban antes de entrar en la
/// identidad. `ikmE` es todo el azar y viene de Kotlin (R16-6).
extern "system" fn mensaje_cifrar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    firmado: jboolean,
    id: jlong,
    texto: JCharArray<'local>,
    ed: JByteArray<'local>,
    kem: JByteArray<'local>,
    ikm_e: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let texto = mensaje::preparar(copiar_utf16(env, &texto)?.exponer())?;
        let (ed, kem) = (copiar_bytes(env, &ed)?, copiar_bytes(env, &kem)?);
        let para = Destinatario::leer(&ed, &kem)?;
        let ikm_e = copiar_fijo(env, &ikm_e)?;
        let cifrado = if firmado {
            IDENTIDADES.con(id, |yo| mensaje::cifrar(&texto, &para, Some(yo), &ikm_e))
        } else {
            mensaje::cifrar(&texto, &para, None, &ikm_e)
        }?;
        Ok(env.byte_array_from_slice(&cifrado)?)
    })
}

/// `NucleoPk.mensajeAbrir(id, datos, firmante)`: el texto (en UTF-8) del mensaje ya decodificado `datos`, que es para la identidad
/// `id` ([`mensaje::abrir`]). `firmante` son 33 bytes: si va firmado, un 1 y la clave de quien lo firmó; si no, no se tocan.
extern "system" fn mensaje_abrir<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    datos: JByteArray<'local>,
    firmante: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        if firmante.len(env)? != 33 {
            return Err(Codigo::ArgumentoInvalido);
        }
        // El tope, antes de copiar.
        if datos.len(env)? > mensaje::MAXIMO {
            return Err(Codigo::NoEsParaTi);
        }
        let mut datos = copiar_bytes(env, &datos)?;
        let abierto = IDENTIDADES.con(id, |yo| mensaje::abrir(yo, &mut datos))?;
        if let Some(ed) = abierto.firmante {
            firmante.set_region(env, 1, &ed.map(u8::cast_signed))?;
            firmante.set_region(env, 0, &[1])?;
        }
        Ok(env.byte_array_from_slice(abierto.texto.as_bytes())?)
    })
}

/// `NucleoPk.contactoNuevoCifrar(ed, kem, firmante, ikmE, prefijo, cabeza)`: un archivo nuevo para quien tiene las claves `ed` y
/// `kem` ([`archivo::nuevo_cifrar`]), que firmará quien tiene la clave `firmante` si no es nula. Deja en `cabeza`
/// ([`archivo::CABEZA`] bytes) su principio.
extern "system" fn contacto_nuevo_cifrar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    ed: JByteArray<'local>,
    kem: JByteArray<'local>,
    firmante: JByteArray<'local>,
    ikm_e: JByteArray<'local>,
    prefijo: JByteArray<'local>,
    cabeza: JByteArray<'local>,
) -> jlong {
    entrada(&mut env, |env| {
        if cabeza.len(env)? != archivo::CABEZA {
            return Err(Codigo::ArgumentoInvalido);
        }
        let (ed, kem) = (copiar_bytes(env, &ed)?, copiar_bytes(env, &kem)?);
        let para = Destinatario::leer(&ed, &kem)?;
        let de = if firmante.is_null() {
            None
        } else {
            Some(*copiar_fijo(env, &firmante)?)
        };
        let (ikm_e, prefijo) = (copiar_fijo(env, &ikm_e)?, copiar_fijo(env, &prefijo)?);
        let (principio, flujo) = archivo::nuevo_cifrar(&para, de, &ikm_e, *prefijo)?;
        // Antes de meterlo en la tabla: si fallara después, nadie tendría su número.
        escribir_tramo(env, &cabeza, 0, &principio)?;
        FLUJOS.meter(flujo)
    })
}

/// `NucleoPk.contactoNuevoAbrir(id, cabeza)`: el archivo que empieza por `cabeza`, para la identidad `id`
/// ([`archivo::comprobar`] y [`archivo::nuevo_abrir`]).
extern "system" fn contacto_nuevo_abrir<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    cabeza: JByteArray<'local>,
) -> jlong {
    entrada(&mut env, |env| {
        if cabeza.len(env)? > archivo::CABEZA {
            return Err(Codigo::ArgumentoInvalido);
        }
        let cabeza = copiar_bytes(env, &cabeza)?;
        let cabeza = archivo::comprobar(&cabeza)?;
        FLUJOS.meter(IDENTIDADES.con(id, |yo| archivo::nuevo_abrir(yo, cabeza))?)
    })
}

/// `NucleoPk.contactoNombre(id, registro)`: [`archivo::nombre`].
extern "system" fn contacto_nombre<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    registro: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let registro = copiar_bytes(env, &registro)?;
        let sale = FLUJOS.con(id, |f| archivo::nombre(f, &registro))?;
        Ok(env.byte_array_from_slice(&sale)?)
    })
}

/// `NucleoPk.contactoCerrar(id, identidad, sellado)`: el registro final ([`archivo::cerrar`]), firmado por `identidad` si al crearlo se
/// dijo quién firma. Las dos tablas no se usan a la vez: una dentro de otra podría esperarse a sí misma.
extern "system" fn contacto_cerrar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
    identidad: jlong,
    sellado: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let sellado = copiar_bytes(env, &sellado)?;
        let firma = match FLUJOS.con(id, archivo::por_firmar)? {
            Some(falta) => Some(IDENTIDADES.con(identidad, |yo| falta.firmar(yo))?),
            None => None,
        };
        let sale = FLUJOS.con(id, |f| archivo::cerrar(f, firma, &sellado))?;
        Ok(env.byte_array_from_slice(&sale)?)
    })
}

/// `NucleoPk.contactoSoltar(id)`: [`Tabla::soltar`]. No comprueba nada: lo que no ha pasado por `contactoCerrar` no vale.
extern "system" fn contacto_soltar<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    id: jlong,
) {
    entrada(&mut env, |_| {
        FLUJOS.soltar(id);
        Ok(())
    });
}

/// Los de los archivos para un contacto.
fn metodos_contacto() -> [NativeMethod<'static>; 5] {
    [
        // SAFETY: (EnvUnowned, JClass, JByteArray ×6) -> jlong, estático
        // `([B[B[B[B[B[B)J`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("contactoNuevoCifrar"),
                jni_str!("([B[B[B[B[B[B)J"),
                contacto_nuevo_cifrar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, JByteArray) -> jlong, estático
        // `(J[B)J`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("contactoNuevoAbrir"),
                jni_str!("(J[B)J"),
                contacto_nuevo_abrir as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, JByteArray) -> JByteArray, estático
        // `(J[B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("contactoNombre"),
                jni_str!("(J[B)[B"),
                contacto_nombre as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, jlong, JByteArray) -> JByteArray, estático
        // `(JJ[B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("contactoCerrar"),
                jni_str!("(JJ[B)[B"),
                contacto_cerrar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong) -> (), estático `(J)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("contactoSoltar"),
                jni_str!("(J)V"),
                contacto_soltar as *mut c_void,
            )
        },
    ]
}

/// Los de los mensajes para un contacto.
fn metodos_mensajes() -> [NativeMethod<'static>; 2] {
    [
        // SAFETY: (EnvUnowned, JClass, jboolean, jlong, JCharArray, JByteArray ×3) -> JByteArray, estático
        // `(ZJ[C[B[B[B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("mensajeCifrar"),
                jni_str!("(ZJ[C[B[B[B)[B"),
                mensaje_cifrar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, JByteArray ×2) -> JByteArray, estático
        // `(J[B[B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("mensajeAbrir"),
                jni_str!("(J[B[B)[B"),
                mensaje_abrir as *mut c_void,
            )
        },
    ]
}

/// Los de los textos y los archivos firmados.
fn metodos_firmas() -> [NativeMethod<'static>; 8] {
    [
        // SAFETY: (EnvUnowned, JClass, jlong, JCharArray) -> JByteArray, estático
        // `(J[C)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("textoFirmar"),
                jni_str!("(J[C)[B"),
                texto_firmar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JCharArray, JByteArray) -> JByteArray, estático
        // `([C[B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("textoVerificar"),
                jni_str!("([C[B)[B"),
                texto_verificar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass) -> jlong, estático
        // `()J`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("firmaArchivoNueva"),
                jni_str!("()J"),
                firma_archivo_nueva as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JByteArray) -> jlong, estático
        // `([B)J`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("firmaArchivoNuevaVerificar"),
                jni_str!("([B)J"),
                firma_archivo_nueva_verificar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong, JByteArray, jint) -> (), estático
        // `(J[BI)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("firmaArchivoDatos"),
                jni_str!("(J[BI)V"),
                firma_archivo_datos as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong ×2) -> JByteArray, estático
        // `(JJ)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("firmaArchivoFirmar"),
                jni_str!("(JJ)[B"),
                firma_archivo_firmar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong) -> JByteArray, estático
        // `(J)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("firmaArchivoVerificar"),
                jni_str!("(J)[B"),
                firma_archivo_verificar as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jlong) -> (), estático
        // `(J)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("firmaArchivoSoltar"),
                jni_str!("(J)V"),
                firma_archivo_soltar as *mut c_void,
            )
        },
    ]
}

/// Los métodos de `NucleoPk`, que [`super::registrar`] registra.
pub(super) fn metodos_pk() -> Vec<NativeMethod<'static>> {
    let mut metodos = vec![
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
        // SAFETY: (EnvUnowned, JClass, jlong, JByteArray) -> JByteArray, estático
        // `(J[B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("tarjetaEscribir"),
                jni_str!("(J[B)[B"),
                tarjeta_escribir as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JByteArray) -> JByteArray, estático
        // `([B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("tarjetaNombre"),
                jni_str!("([B)[B"),
                tarjeta_nombre as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JByteArray ×3) -> JByteArray, estático
        // `([B[B[B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("tarjetaLeer"),
                jni_str!("([B[B[B)[B"),
                tarjeta_leer as *mut c_void,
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
    ];
    metodos.extend(metodos_firmas());
    metodos.extend(metodos_mensajes());
    metodos.extend(metodos_contacto());
    metodos
}
