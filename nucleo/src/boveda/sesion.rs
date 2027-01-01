// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! La bóveda abierta (3.0, parte 3, §3.1 y §3.3 del plan): lo que hay en el disco y, como mucho, un borrador con lo que se va a
//! escribir.
//!
//! Guardar son cuatro pasos: [`Sesion::preparar`] sella el borrador, [`Sesion::entregar`] da sus bytes una sola vez, Kotlin los escribe y
//! [`Sesion::confirmar`] lo pone en lugar de lo que había; si no se escribieron, [`Sesion::descartar`]. Todo lo que puede fallar por
//! memoria está en el primero. Hasta que se confirma, las lecturas no ven el borrador.

use core::mem::take;
use std::sync::{Condvar, Mutex, MutexGuard, PoisonError};

use zeroize::{Zeroize, Zeroizing};

use super::cambios::{Cambio, Maestra, Nuevo, hacer};
use super::forma::comprobar_forma;
use super::json_escribir::{escribir_archivo, escribir_datos};
use super::json_leer::{base64_del_archivo, leer_archivo, leer_datos};
use super::limites::{
    NoAjusta, comprobar_copia, comprobar_organizacion, en, pasar_a_version_4, vaciar_caducadas,
};
use super::modelo::{
    Adjunto, Archivo, Datos, DatosRef, Estado, FORMATO, Hueco, Organizacion, Sobre, Tipo, VERSION,
};
use super::texto::Texto;
use crate::azar;
use crate::error::Codigo;
use crate::formato::base64::{escribir_con_relleno, largo_con_relleno};
use crate::formato::sobre::{Campos, abrir_clave, abrir_datos, envolver_clave, sellar_datos};
use crate::manejador::Dentro;
use crate::prim::contrasena::Uso;
use crate::prim::kdf::{self, Coste, LARGO_SAL};
use crate::prim::reservar;
use crate::prim::resumen::{Resumen, resumir};
use crate::secreto::Secreto;

/// De quién es cada hueco: del disco, del borrador, de los dos o de ninguno.
const DEL_DISCO: u8 = 1;
const DEL_BORRADOR: u8 = 2;

/// Las versiones que se importan (`READ_VERSIONS`); 0, la de un archivo que no la dice. Suelta, solo se abre la [`VERSION`] (R46).
const DE_UNA_COPIA: &[i32] = &[0, 2, 3, VERSION];

/// Una bóveda abierta. Sin `Debug` ni `Clone`: tiene la clave. Al soltarse, todo se pone a cero.
pub(crate) struct Sesion {
    /// La de `disco`.
    dek: Secreto<[u8; 32]>,
    /// Las entradas de los dos estados, y ni una más: sin borrador, las de `disco`. Una entrada no se modifica: un cambio ocupa otro
    /// hueco. Lo que se quede de paso, como una entrada antes de recortarla, se vacía antes de sellar.
    almacen: Vec<Hueco>,
    /// Lo confirmado: es lo que se lee.
    disco: Estado,
    /// Si `disco` ya es algo. Al crear y al importar está vacío hasta el primer `confirmar` (R5).
    guardada: bool,
    borrador: Option<Borrador>,
    /// El SHA-256 del archivo de `disco`.
    huella: [u8; 32],
    /// El número del último borrador.
    ultimo: i64,
    /// El borrador cuyos bytes ha dado la llamada que tiene el turno.
    pub(super) entregado: Option<i64>,
    /// Ya no sirve: se ha confirmado otra maestra, o descartado lo que se creaba o importaba.
    pub(super) acabada: bool,
    /// Lo que hace un test al acabar de borrarla: es el último campo, y se suelta después de la clave y del almacén.
    #[cfg(test)]
    al_soltar: pruebas::AlSoltar,
}

/// Lo que se va a escribir, ya sellado.
struct Borrador {
    numero: i64,
    estado: Estado,
    huella: [u8; 32],
    /// Los bytes del archivo, hasta que se entregan.
    sellado: Option<Vec<u8>>,
    termina: bool,
    /// [`DEL_DISCO`] y [`DEL_BORRADOR`], por hueco. Se hace al preparar: vaciar los que sobran no reserva nada.
    de_quien: Vec<u8>,
}

/// Lo que ha pasado al abrir o importar, y se le dice a Kotlin.
#[derive(Clone, Copy, Debug, Default, PartialEq, Eq)]
pub(crate) struct Sucesos {
    /// No había memoria para envolver la clave con el coste pedido, y sigue con el del archivo (`onCostKept`).
    pub(crate) coste_mantenido: bool,
    /// Cuántas entradas han salido de la papelera para siempre.
    pub(crate) vaciadas: usize,
    /// La papelera no se ha vaciado: el reloj parece adelantado.
    pub(crate) saltada: bool,
    /// La clave se ha envuelto otra vez con más memoria o más pasadas que las del archivo (A8). Pasar de la versión 2 o 3 a la 4 sin subir
    /// el coste no cuenta, aunque también la envuelve. Solo es verdad si el borrador se confirma, como [`Sucesos::vaciadas`].
    pub(crate) subida: bool,
}

impl Sesion {
    /// Con los `datos` como lo que hay en el disco, o sin nada en él si `en_disco` es `None`.
    fn nueva(
        dek: &Zeroizing<[u8; 32]>,
        almacen: Vec<Hueco>,
        en_disco: Option<(Estado, [u8; 32])>,
    ) -> Self {
        let guardada = en_disco.is_some();
        let (disco, huella) = en_disco.unwrap_or_else(|| {
            let vacio = Estado::nuevo(Vec::new(), Organizacion::vacia());
            (vacio, [0; 32])
        });
        Self {
            dek: Secreto::new(**dek),
            almacen,
            disco,
            guardada,
            borrador: None,
            huella,
            ultimo: 0,
            entregado: None,
            acabada: false,
            #[cfg(test)]
            al_soltar: pruebas::AlSoltar(None),
        }
    }

    /// Hace el cambio en un borrador, lo sella y da su número; `None` si no hay nada que cambiar. Si falla, todo queda como estaba.
    ///
    /// `detalle` solo vale con [`Codigo::NoCabe`]: es el [`super::limites::Limite`] que no se cumple.
    pub(crate) fn preparar(
        &mut self,
        c: Cambio,
        ahora: i64,
        detalle: &mut i64,
    ) -> Result<Option<i64>, Codigo> {
        if !self.guardada {
            return Err(Codigo::CambioMientras);
        }
        self.con_borrador(
            || Ok(()),
            |almacen, disco| hacer(c, almacen, disco, ahora, detalle),
        )
    }

    /// Sella como borrador lo que da `f`. Si falla, o no da nada, los huecos que haya ocupado quedan libres.
    ///
    /// `sigue` se pregunta en cada tramo del sellado: al abrir y al importar, si se ha bloqueado. Un cambio y una bóveda nueva no
    /// preguntan: el guardado en curso tiene que acabar.
    fn con_borrador(
        &mut self,
        sigue: impl Fn() -> Result<(), Codigo>,
        f: impl FnOnce(&mut Vec<Hueco>, &Estado) -> Result<Option<Nuevo>, Codigo>,
    ) -> Result<Option<i64>, Codigo> {
        if self.borrador.is_some() {
            return Err(Codigo::CambioMientras);
        }
        let numero = self.ultimo.checked_add(1).ok_or(Codigo::Interno)?;
        let mut de_quien = Vec::new();
        apuntar(&mut de_quien, self.almacen.len(), &self.disco, DEL_DISCO)?;
        let r = f(&mut self.almacen, &self.disco).and_then(|nuevo| {
            let Some(nuevo) = nuevo else {
                return Ok(None);
            };
            apuntar(
                &mut de_quien,
                self.almacen.len(),
                &nuevo.estado,
                DEL_BORRADOR,
            )?;
            // Lo que no es de ninguno, como la entrada que se ha recortado al ajustar.
            vaciar(&mut self.almacen, &de_quien, DEL_DISCO | DEL_BORRADOR);
            let dek = nuevo.clave.as_ref().unwrap_or(&self.dek);
            let sellado = sellar(dek, &self.almacen, &nuevo.estado, sigue)?;
            let huella = huella(&sellado)?;
            Ok(Some((nuevo.estado, nuevo.termina, sellado, huella)))
        });
        // De aquí en adelante, nada falla.
        let Ok(Some((estado, termina, sellado, huella))) = r else {
            vaciar(&mut self.almacen, &de_quien, DEL_DISCO);
            return r.map(|_| None);
        };
        self.ultimo = numero;
        self.borrador = Some(Borrador {
            numero,
            estado,
            huella,
            sellado: Some(sellado),
            termina,
            de_quien,
        });
        Ok(Some(numero))
    }

    /// El número del borrador, o 0 si no hay.
    pub(crate) fn borrador(&self) -> i64 {
        self.borrador.as_ref().map_or(0, |b| b.numero)
    }

    /// Los bytes del borrador, una sola vez: la segunda es [`Codigo::ArgumentoInvalido`]. Con otro número,
    /// [`Codigo::CambioMientras`].
    pub(crate) fn entregar(&mut self, borrador: i64) -> Result<Vec<u8>, Codigo> {
        let b = self.borrador.as_mut().filter(|b| b.numero == borrador);
        let b = b.ok_or(Codigo::CambioMientras)?;
        let sellado = b.sellado.take().ok_or(Codigo::ArgumentoInvalido)?;
        self.entregado = Some(borrador);
        Ok(sellado)
    }

    /// Lo escrito pasa a ser lo que hay. No reserva. Con otro número, [`Codigo::CambioMientras`]; sin haber entregado sus bytes,
    /// [`Codigo::ArgumentoInvalido`].
    ///
    /// Tras confirmar otra maestra, la clave que queda aquí es la vieja, y no es la de `disco`: no se puede volver a sellar ni a preparar
    /// nada con ella. Por eso la sesión queda `acabada`, y la tabla la destruye en ese mismo turno.
    pub(crate) fn confirmar(&mut self, borrador: i64) -> Result<(), Codigo> {
        let b = self.borrador.take_if(|b| b.numero == borrador);
        let b = b.ok_or(Codigo::CambioMientras)?;
        if b.sellado.is_some() {
            self.borrador = Some(b);
            return Err(Codigo::ArgumentoInvalido);
        }
        vaciar(&mut self.almacen, &b.de_quien, DEL_BORRADOR);
        self.disco = b.estado;
        self.huella = b.huella;
        self.guardada = true;
        self.acabada |= b.termina;
        Ok(())
    }

    /// Deja la bóveda como estaba antes de prepararlo. Con otro número no hace nada.
    pub(crate) fn descartar(&mut self, borrador: i64) {
        if let Some(b) = self.borrador.take_if(|b| b.numero == borrador) {
            vaciar(&mut self.almacen, &b.de_quien, DEL_DISCO);
            self.acabada |= !self.guardada;
        }
    }

    /// Lo confirmado, para leerlo. Al crear y al importar, [`Codigo::CambioMientras`] hasta que se confirme.
    pub(crate) fn confirmado(&self) -> Result<DatosRef<'_>, Codigo> {
        if self.guardada {
            Ok(prestado(&self.almacen, &self.disco))
        } else {
            Err(Codigo::CambioMientras)
        }
    }

    /// La revisión de lo confirmado.
    pub(crate) fn revision(&self) -> i64 {
        self.disco.revision
    }

    /// Los adjuntos de lo confirmado y los del borrador (R6). Uno que está en los dos puede salir dos veces.
    pub(crate) fn adjuntos(&self) -> impl Iterator<Item = &Adjunto> + Clone {
        // Los huecos llenos son los de los dos estados, y ni uno más ([`Sesion::con_borrador`]).
        let entradas = self.almacen.iter().filter_map(|h| h.0.as_ref());
        entradas.flat_map(|e| &e.adjuntos)
    }

    /// Si `archivo` es, byte a byte, lo confirmado (R4).
    pub(crate) fn es_lo_guardado(&self, archivo: &[u8]) -> Result<bool, Codigo> {
        if !self.guardada {
            return Err(Codigo::CambioMientras);
        }
        Ok(huella(archivo)? == self.huella)
    }

    /// Otro archivo con lo confirmado, para una copia cuando el del disco está dañado (R4). `sigue` se pregunta en cada tramo largo.
    pub(crate) fn sellar(&self, sigue: impl Fn() -> Result<(), Codigo>) -> Result<Vec<u8>, Codigo> {
        if !self.guardada {
            return Err(Codigo::CambioMientras);
        }
        sellar(&self.dek, &self.almacen, &self.disco, sigue)
    }

    /// Lo que no es secreto de lo confirmado (`sesionEstado`): la versión, la revisión, la hora de la maestra, la memoria, las pasadas, los
    /// carriles, cuántas entradas vivas hay y cuántas en la papelera, cuándo se comprobó una copia y si hay una identidad viva.
    pub(crate) fn estado(&self) -> Result<[i64; 10], Codigo> {
        let d = self.confirmado()?;
        let (mut vivas, mut papelera, mut identidad) = (0, 0, false);
        for i in d.orden {
            let ficha = &en(d.almacen, *i)?.ficha;
            if ficha.borrada.is_some() {
                papelera += 1;
            } else {
                vivas += 1;
                identidad |= ficha.tipo == Tipo::Identidad;
            }
        }
        let (memoria, pasadas, carriles) = self.disco.sobre.kdf;
        Ok([
            VERSION.into(),
            self.disco.revision,
            self.disco.sobre.revisada,
            memoria.into(),
            pasadas.into(),
            carriles.into(),
            vivas,
            papelera,
            d.organizacion.copia_comprobada,
            identidad.into(),
        ])
    }

    /// Una copia de la clave de los datos, para guardarla con la huella. Es la de lo confirmado.
    pub(crate) fn copia_de_la_clave(&self) -> Result<Zeroizing<[u8; 32]>, Codigo> {
        self.confirmado()?;
        Ok(Zeroizing::new(*self.dek.exponer()))
    }

    /// Una copia de lo que hace falta para comprobar la maestra ([`Sobre::es_su_maestra`]) sin el turno.
    pub(crate) fn sobre(&self) -> Result<Sobre, Codigo> {
        self.confirmado()?;
        self.disco.sobre.copiar()
    }

    /// Si ahora se puede preparar un cambio; si no, [`Codigo::CambioMientras`]. Para no derivar ni copiar en balde: [`Sesion::preparar`]
    /// lo vuelve a mirar.
    pub(crate) fn admite_un_cambio(&self) -> Result<(), Codigo> {
        if self.guardada && self.borrador.is_none() {
            Ok(())
        } else {
            Err(Codigo::CambioMientras)
        }
    }

    /// Pone a cero la clave ahí mismo. Es lo único de la sesión que se borra al bloquear; el resto, al soltarla. No reserva.
    fn borrar_clave(&mut self) {
        self.dek.exponer_mut().zeroize();
    }
}

fn prestado<'a>(almacen: &'a [Hueco], e: &'a Estado) -> DatosRef<'a> {
    DatosRef {
        almacen,
        orden: &e.orden,
        organizacion: &e.organizacion,
    }
}

/// Apunta en `de_quien`, que pasa a tener `huecos`, los de `e`.
fn apuntar(de_quien: &mut Vec<u8>, huecos: usize, e: &Estado, cual: u8) -> Result<(), Codigo> {
    if huecos > de_quien.len() {
        reservar(de_quien, huecos - de_quien.len())?;
        de_quien.resize(huecos, 0);
    }
    for i in &e.orden {
        let i = usize::try_from(*i).map_err(|_| Codigo::Interno)?;
        *de_quien.get_mut(i).ok_or(Codigo::Interno)? |= cual;
    }
    Ok(())
}

/// Vacía los huecos que no son de `cual`; los de después de `de_quien`, tampoco lo son. No reserva.
fn vaciar(almacen: &mut [Hueco], de_quien: &[u8], cual: u8) {
    let de_quien = de_quien.iter().copied().chain(core::iter::repeat(0));
    for (hueco, de) in almacen.iter_mut().zip(de_quien) {
        if de & cual == 0 {
            hueco.0 = None;
        }
    }
}

/// El archivo de `e`, sellado con `dek`. El JSON en claro se cifra en su sitio.
fn sellar(
    dek: &Secreto<[u8; 32]>,
    almacen: &[Hueco],
    e: &Estado,
    sigue: impl Fn() -> Result<(), Codigo>,
) -> Result<Vec<u8>, Codigo> {
    sigue()?;
    let claro = escribir_datos(&prestado(almacen, e))?;
    let mut nonce = [0; 12];
    azar::llenar(&mut nonce)?;
    let campos = e.sobre.campos(e.revision);
    sigue()?;
    let sellado = {
        let dek = Zeroizing::new(*dek.exponer());
        sellar_datos(&dek, &campos, claro, &nonce)?
    };
    sigue()?;
    escribir_archivo(&campos, &e.sobre.envuelta_texto, &sellado)
}

fn huella(archivo: &[u8]) -> Result<[u8; 32], Codigo> {
    let resumen = resumir(Resumen::Sha256, archivo)?;
    <[u8; 32]>::try_from(resumen.as_slice()).map_err(|_| Codigo::Interno)
}

/// Lee la cabecera de un archivo de una de las `versiones`.
fn cabecera<'a>(archivo: &'a [u8], versiones: &[i32]) -> Result<Archivo<'a>, Codigo> {
    let a = leer_archivo(archivo)?;
    if a.formato == FORMATO && versiones.contains(&a.version) {
        Ok(a)
    } else {
        Err(Codigo::FormatoNoCompatible)
    }
}

/// La clave de los datos, con la maestra. El orden es el de la 2.1.2: el coste, la sal, derivar y la clave envuelta, y con esta mala se
/// deriva igual (R73). Una sal que no mide 16 bytes no es una maestra mala: es [`Codigo::ArgumentoInvalido`].
fn clave_de(
    campos: &Campos<'_>,
    envuelta_texto: &[u8],
    maestra: &[u16],
    monton: u64,
) -> Result<Zeroizing<[u8; 32]>, Codigo> {
    let (memoria, pasadas, carriles) = campos.kdf;
    kdf::comprobar(&Coste::del_puente(memoria, pasadas, carriles)?, monton)?;
    let sal = base64_del_archivo(campos.sal)?;
    let sal =
        <&[u8; LARGO_SAL]>::try_from(sal.as_slice()).map_err(|_| Codigo::ArgumentoInvalido)?;
    let envuelta = match base64_del_archivo(envuelta_texto) {
        Err(Codigo::Autenticacion) => Zeroizing::new(Vec::new()),
        r => r?,
    };
    let abierta = abrir_clave(maestra, sal, monton, campos, envuelta)?;
    let mut dek = Zeroizing::new([0; 32]);
    if abierta.len() != dek.len() {
        return Err(Codigo::Interno);
    }
    dek.copy_from_slice(&abierta);
    Ok(dek)
}

impl Sobre {
    /// Si `maestra` abre la clave de los datos. Deriva: se llama sin el turno de ninguna sesión.
    pub(crate) fn es_su_maestra(&self, maestra: &[u16], monton: u64) -> Result<bool, Codigo> {
        // La revisión no va en los datos asociados de la clave.
        match clave_de(&self.campos(0), &self.envuelta_texto, maestra, monton) {
            Ok(_) => Ok(true),
            Err(Codigo::Autenticacion) => Ok(false),
            Err(e) => Err(e),
        }
    }
}

/// El nombre que lleva dentro el archivo de una bóveda, con su maestra: la comprueba sin abrirla, para borrarla (CR-7). También el de las
/// versiones de antes, que no lo tienen: vacío.
pub(crate) fn nombre_con_maestra(
    archivo: &[u8],
    maestra: &[u16],
    monton: u64,
) -> Result<Texto, Codigo> {
    let a = cabecera(archivo, DE_UNA_COPIA)?;
    let dek = clave_de(&a.campos(), &a.envuelta_texto, maestra, monton)?;
    Ok(datos_de(&a, &dek, false)?.0.organizacion.nombre)
}

/// Lo que está a la vista en el archivo de una bóveda o de una copia, sin abrirlo.
pub(crate) fn a_la_vista(archivo: &[u8]) -> Result<Archivo<'_>, Codigo> {
    cabecera(archivo, DE_UNA_COPIA)
}

/// Envuelve `dek` con la maestra y una sal nueva.
fn envolver(
    dek: &[u8; 32],
    maestra: &[u16],
    uso: Uso,
    monton: u64,
    coste: Coste,
    ahora: i64,
) -> Result<Sobre, Codigo> {
    let entero = |n: u32| i32::try_from(n).map_err(|_| Codigo::KdfParametrosInvalidos);
    let mut sal = [0; LARGO_SAL];
    azar::llenar(&mut sal)?;
    let mut sobre = Sobre {
        kdf: (
            entero(coste.memoria_kib)?,
            entero(coste.iteraciones)?,
            entero(coste.paralelismo)?,
        ),
        sal_texto: base64(&sal)?,
        envuelta_texto: Vec::new(),
        revisada: ahora,
    };
    let mut nonce = [0; 12];
    azar::llenar(&mut nonce)?;
    // La revisión no va en los datos asociados de la clave.
    let campos: Campos<'_> = sobre.campos(0);
    let envuelta = envolver_clave(maestra, uso, &sal, monton, &campos, dek, &nonce)?;
    sobre.envuelta_texto = base64(&envuelta)?;
    Ok(sobre)
}

fn base64(bytes: &[u8]) -> Result<Vec<u8>, Codigo> {
    let mut v = Vec::new();
    reservar(
        &mut v,
        largo_con_relleno(bytes.len()).ok_or(Codigo::SinMemoria)?,
    )?;
    escribir_con_relleno(bytes, &mut v);
    Ok(v)
}

/// Una etiqueta de bóveda nueva (`newVaultTag`): 16 bytes al azar, en hexadecimal.
fn etiqueta() -> Result<Texto, Codigo> {
    let mut bytes = [0u8; 16];
    azar::llenar(&mut bytes)?;
    let cifras = bytes.into_iter().flat_map(|b| [b >> 4, b & 15]);
    Texto::de(cifras.map(|c| u16::from(if c < 10 { b'0' + c } else { b'a' + c - 10 })))
}

/// Abre los datos de `a` y los lee: con qué versión abren y lo que hay. El JSON en claro no sale de aquí. Si `copia`, se mira su forma
/// antes de construir nada.
fn datos_de(
    a: &Archivo<'_>,
    dek: &Zeroizing<[u8; 32]>,
    copia: bool,
) -> Result<(Datos, i32), Codigo> {
    let (json, version) = abrir_datos(dek, &a.campos(), a.datos()?)?;
    if copia {
        comprobar_forma(&json)?;
    }
    Ok((leer_datos(&json, version)?, version))
}

/// El coste con el que se envuelve otra vez, el mayor de los dos en cada cosa (A8), y si hace falta: solo si al del archivo le faltan
/// memoria o pasadas.
fn mas_alto(del_archivo: Coste, pedido: Coste) -> (Coste, bool) {
    let sube = del_archivo.memoria_kib < pedido.memoria_kib
        || del_archivo.iteraciones < pedido.iteraciones;
    let mayor = Coste {
        memoria_kib: del_archivo.memoria_kib.max(pedido.memoria_kib),
        iteraciones: del_archivo.iteraciones.max(pedido.iteraciones),
        paralelismo: del_archivo.paralelismo.max(pedido.paralelismo),
    };
    (mayor, sube)
}

/// Lo que hace falta para envolver otra vez la clave que se acaba de abrir.
struct Reenvoltura<'a> {
    maestra: &'a [u16],
    monton: u64,
    pedido: Coste,
    ahora: i64,
}

impl Reenvoltura<'_> {
    /// Pone en `sobre` la hora de la maestra y, si `obliga` o el coste pedido es más alto, la clave envuelta otra vez. Si subirlo no cabe
    /// en memoria, se queda el del archivo, que acaba de abrirse.
    fn hacer(
        &self,
        dek: &[u8; 32],
        sobre: &mut Sobre,
        obliga: bool,
        sucesos: &mut Sucesos,
        sigue: impl Fn() -> Result<(), Codigo>,
    ) -> Result<(), Codigo> {
        let (memoria, pasadas, carriles) = sobre.kdf;
        let del_archivo = Coste::del_puente(memoria, pasadas, carriles)?;
        let (mayor, sube) = mas_alto(del_archivo, self.pedido);
        sobre.revisada = self.ahora;
        if !sube && !obliga {
            return Ok(());
        }
        let con = |coste| {
            sigue()?;
            let uso = Uso::Existente;
            envolver(dek, self.maestra, uso, self.monton, coste, self.ahora)
        };
        match con(mayor) {
            Ok(otro) => {
                *sobre = otro;
                sucesos.subida = sube;
            }
            Err(Codigo::KdfNoCabe) if sube => {
                if obliga {
                    *sobre = con(del_archivo)?;
                }
                sucesos.coste_mantenido = true;
            }
            Err(e) => return Err(e),
        }
        Ok(())
    }
}

/// Abre el archivo de una bóveda con la maestra. Deja un borrador con lo que cambia al abrirla: la hora de la maestra, la papelera sin lo
/// caducado, la etiqueta si le falta y, si el coste pedido es más alto, la clave envuelta con él. Si no se escribe, la bóveda sigue
/// abierta con lo que hay en el disco.
///
/// `sigue` dice si se ha bloqueado mientras tanto. Se pregunta después de comprobar la maestra y antes de cada tramo largo: descifrar,
/// construir el borrador, derivar otra vez y los tres de sellar. Un archivo dañado da su error, bloqueada o no.
///
/// `marca` es la de la papelera, nunca la de la huella ([`vaciar_caducadas`]).
#[expect(
    clippy::too_many_arguments,
    reason = "son los de la entrada del puente"
)]
pub(crate) fn abrir_con_maestra_si(
    sigue: impl Fn() -> Result<(), Codigo>,
    archivo: &[u8],
    maestra: &[u16],
    monton: u64,
    coste: Coste,
    ahora: i64,
    marca: i64,
    maestra_buena: &mut bool,
) -> Result<(Sesion, Sucesos), Codigo> {
    let a = cabecera(archivo, &[VERSION])?;
    let dek = clave_de(&a.campos(), &a.envuelta_texto, maestra, monton)?;
    *maestra_buena = true;
    let reenvoltura = Reenvoltura {
        maestra,
        monton,
        pedido: coste,
        ahora,
    };
    abrir(&sigue, archivo, a, &dek, marca, ahora, |estado, sucesos| {
        if estado.organizacion.etiqueta.es_vacio() {
            estado.organizacion.etiqueta = etiqueta()?;
        }
        reenvoltura.hacer(&dek, &mut estado.sobre, false, sucesos, &sigue)
    })
}

/// Como [`abrir_con_maestra_si`], con la clave que guarda la huella: ni la hora de la maestra, ni la etiqueta, ni el coste cambian. La
/// clave envuelta no se mira (R73).
pub(crate) fn abrir_con_clave_si(
    sigue: impl Fn() -> Result<(), Codigo>,
    archivo: &[u8],
    clave: &[u8; 32],
    ahora: i64,
    marca: i64,
) -> Result<(Sesion, Sucesos), Codigo> {
    let a = cabecera(archivo, &[VERSION])?;
    let dek = Zeroizing::new(*clave);
    abrir(&sigue, archivo, a, &dek, marca, ahora, |_, _| Ok(()))
}

/// Lo que tienen en común las dos maneras de abrir; `mantener` cambia lo que cada una pone además en el borrador.
fn abrir(
    sigue: impl Fn() -> Result<(), Codigo>,
    archivo: &[u8],
    a: Archivo<'_>,
    dek: &Zeroizing<[u8; 32]>,
    marca: i64,
    ahora: i64,
    mantener: impl FnOnce(&mut Estado, &mut Sucesos) -> Result<(), Codigo>,
) -> Result<(Sesion, Sucesos), Codigo> {
    sigue()?;
    let (datos, _) = datos_de(&a, dek, false)?;
    sigue()?;
    let disco = Estado {
        orden: datos.orden,
        organizacion: datos.organizacion,
        revision: a.revision,
        sobre: sobre_de(a),
    };
    let mut s = Sesion::nueva(dek, datos.almacen, Some((disco, huella(archivo)?)));
    let mut sucesos = Sucesos::default();
    s.con_borrador(&sigue, |almacen, disco| {
        let mut estado = disco.siguiente()?;
        let v = vaciar_caducadas(almacen, &mut estado, ahora, marca)?;
        (sucesos.vaciadas, sucesos.saltada) = (v.quitadas, v.saltada);
        mantener(&mut estado, &mut sucesos)?;
        Ok(Some(Nuevo::con(estado)))
    })?;
    Ok((s, sucesos))
}

fn sobre_de(a: Archivo<'_>) -> Sobre {
    Sobre {
        kdf: a.kdf,
        sal_texto: a.sal_texto,
        envuelta_texto: a.envuelta_texto,
        revisada: a.revisada,
    }
}

/// Lee una copia y la deja en un borrador, sin nada confirmado (R5): la versión 4 o una de las de antes, que pasa a la 4. Su clave de los
/// datos sigue siendo la misma. No vacía la papelera ni ajusta (R87).
///
/// Lo que la copia trae mal es [`Codigo::CopiaConMalaForma`], y `detalle`, su [`super::limites::MalaCopia`]; se mira antes de derivar por
/// segunda vez. Con `etiqueta_nueva` es otra bóveda: ni su etiqueta ni la fecha en la que se comprobó su última copia son las de aquella.
#[expect(
    clippy::too_many_arguments,
    reason = "son los de la entrada del puente"
)]
pub(crate) fn importar_si(
    sigue: impl Fn() -> Result<(), Codigo>,
    archivo: &[u8],
    maestra: &[u16],
    monton: u64,
    coste: Coste,
    ahora: i64,
    etiqueta_nueva: bool,
    con_adjuntos: bool,
    detalle: &mut i64,
    maestra_buena: &mut bool,
) -> Result<(Sesion, Sucesos), Codigo> {
    let a = cabecera(archivo, DE_UNA_COPIA)?;
    let dek = clave_de(&a.campos(), &a.envuelta_texto, maestra, monton)?;
    *maestra_buena = true;
    sigue()?;
    let (mut datos, version) = datos_de(&a, &dek, true)?;
    if datos.organizacion.etiqueta.es_vacio() {
        // Antes de medir nada: cuenta en el tamaño.
        datos.organizacion.etiqueta = etiqueta()?;
    }
    if version != VERSION {
        pasar_a_version_4(&mut datos)?;
    }
    if let Some(mala) = comprobar_copia(&datos, con_adjuntos)? {
        *detalle = mala as i64;
        return Err(Codigo::CopiaConMalaForma);
    }
    if etiqueta_nueva {
        datos.organizacion.etiqueta = etiqueta()?;
        datos.organizacion.copia_comprobada = 0;
    }
    let mut estado = Estado {
        orden: datos.orden,
        organizacion: datos.organizacion,
        revision: a.revision.wrapping_add(1),
        sobre: sobre_de(a),
    };
    let mut sucesos = Sucesos::default();
    Reenvoltura {
        maestra,
        monton,
        pedido: coste,
        ahora,
    }
    .hacer(
        &dek,
        &mut estado.sobre,
        version != VERSION,
        &mut sucesos,
        &sigue,
    )?;
    let mut s = Sesion::nueva(&dek, datos.almacen, None);
    s.con_borrador(&sigue, |_, _| Ok(Some(Nuevo::con(estado))))?;
    Ok((s, sucesos))
}

/// Una bóveda nueva y vacía, con ese `nombre`, en un borrador y sin nada confirmado (R5). Del nombre solo se mira el largo
/// ([`Codigo::NoCabe`], con su `detalle`).
pub(crate) fn crear(
    maestra: &[u16],
    monton: u64,
    coste: Coste,
    ahora: i64,
    nombre: Texto,
    detalle: &mut i64,
) -> Result<Sesion, Codigo> {
    let mut organizacion = Organizacion::vacia();
    organizacion.nombre = nombre;
    match comprobar_organizacion(&organizacion) {
        Ok(()) => {}
        Err(NoAjusta::NoCabe(limite)) => {
            *detalle = limite as i64;
            return Err(Codigo::NoCabe);
        }
        Err(NoAjusta::SinMemoria) => return Err(Codigo::SinMemoria),
        Err(NoAjusta::Interno) => return Err(Codigo::Interno),
    }
    let mut dek = Zeroizing::new([0; 32]);
    azar::llenar(&mut dek[..])?;
    organizacion.etiqueta = etiqueta()?;
    let mut estado = Estado::nuevo(Vec::new(), organizacion);
    estado.sobre = envolver(&dek, maestra, Uso::Nueva, monton, coste, ahora)?;
    let mut s = Sesion::nueva(&dek, Vec::new(), None);
    s.con_borrador(|| Ok(()), |_, _| Ok(Some(Nuevo::con(estado))))?;
    Ok(s)
}

impl Maestra {
    /// Una clave de los datos nueva, envuelta con la maestra nueva. Deriva: se llama sin el turno de ninguna sesión.
    pub(crate) fn nueva(
        maestra: &[u16],
        monton: u64,
        coste: Coste,
        ahora: i64,
    ) -> Result<Self, Codigo> {
        let mut dek = Secreto::new([0; 32]);
        azar::llenar(dek.exponer_mut())?;
        let sobre = envolver(dek.exponer(), maestra, Uso::Nueva, monton, coste, ahora)?;
        Ok(Self { dek, sobre })
    }
}

/// Los sitios de la tabla, y cuántas bóvedas puede haber abiertas a la vez: la que se ve y la que se importa como nueva.
const SITIOS: usize = 4;
const ABIERTAS: usize = 2;

/// Lo que se ha pedido a una sesión. Solo avanza.
#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord)]
pub(crate) enum Marca {
    Libre,
    /// Se ha bloqueado con un guardado en curso: solo pasa ese guardado, y al entregar sus bytes se borra la sesión.
    Cerrando,
    Bloqueada,
}

/// Un sitio de la tabla. Libre: `id` 0.
#[expect(
    clippy::struct_excessive_bools,
    reason = "cada una cambia por su cuenta, y todas bajo el cerrojo"
)]
struct Sitio {
    id: i64,
    marca: Marca,
    /// Una, o ninguna si solo está reservado, si la tiene un hilo o si ya se ha borrado. En un `Vec`, como en
    /// [`crate::manejador`]: no se mueve al usarla.
    sesion: Vec<Sesion>,
    /// La tiene un hilo (un [`Turno`]).
    en_uso: bool,
    /// El último borrador entregado, o 0. Va aquí porque sobrevive a la sesión.
    entregado: i64,
    /// Lo entregado ni se ha confirmado ni se ha descartado.
    pendiente: bool,
    /// Ya tuvo su sesión, la conserve o no: no admite otra y, bloqueada, el sitio se recupera al reservar. Sin esto, su apertura puede
    /// seguir en marcha, y solo lo suelta quien reservó el número.
    tuvo: bool,
    /// Se ha pedido soltarlo sin poder esperar a quien tiene el turno: el sitio queda libre cuando termine.
    soltado: bool,
}

impl Sitio {
    const LIBRE: Self = Self {
        id: 0,
        marca: Marca::Libre,
        sesion: Vec::new(),
        en_uso: false,
        entregado: 0,
        pendiente: false,
        tuvo: false,
        soltado: false,
    };
}

struct Sitios {
    /// El último número dado; el siguiente es uno más.
    ultimo: i64,
    sitios: [Sitio; SITIOS],
}

impl Sitios {
    /// El sitio de `id`. Un número que no se ha dado nunca es [`Codigo::ArgumentoInvalido`]; uno viejo, [`Codigo::Bloqueada`].
    fn busca(&self, id: i64) -> Result<usize, Codigo> {
        if id <= 0 || id > self.ultimo {
            return Err(Codigo::ArgumentoInvalido);
        }
        let sitio = self.sitios.iter().position(|s| s.id == id);
        sitio.ok_or(Codigo::Bloqueada)
    }
}

/// Las bóvedas abiertas, cada una con su número (§3.2 del plan).
///
/// Como en [`crate::manejador`], el turno de cada una es una marca bajo el único cerrojo de la tabla, y con él tomado nunca se deriva,
/// se cifra, se entrega ni se suelta una sesión. Lo que cambia es que [`Sesiones::bloquear`] no espera el turno.
///
/// Un hilo tiene un turno como mucho, de esta tabla o de las de aquel módulo: la marca es la misma ([`Dentro`]). Dentro del `con` de
/// cualquiera de ellas, otra llamada es [`Codigo::Interno`], [`Sesiones::descartar`] no hace nada y [`Sesiones::soltar`] no espera.
/// Reservar un número, meter su sesión y bloquear no toman el turno de una lectura, y se pueden hacer.
pub(crate) struct Sesiones {
    sitios: Mutex<Sitios>,
    /// Avisa cuando alguien termina su turno o queda libre un sitio.
    cambio: Condvar,
}

/// Quién entra con [`Marca::Cerrando`]. Con [`Marca::Bloqueada`], nadie.
#[derive(Clone, Copy)]
enum Entra {
    /// Solo con [`Marca::Libre`].
    Leer,
    /// También lo del guardado en curso.
    Terminar,
    /// Solo si no hay nada confirmado: al crear y al importar (R5).
    SinConfirmar,
}

impl Entra {
    fn puede(self, marca: Marca, guardada: bool) -> bool {
        match marca {
            Marca::Libre => true,
            Marca::Cerrando => match self {
                Self::Leer => false,
                Self::Terminar => true,
                Self::SinConfirmar => !guardada,
            },
            Marca::Bloqueada => false,
        }
    }
}

/// El turno de una sesión, que está fuera de su sitio. Un *panic* pasa por su `Drop`, que la destruye.
struct Turno<'a> {
    tabla: &'a Sesiones,
    sitio: usize,
    sesion: Vec<Sesion>,
    devuelto: bool,
}

impl Turno<'_> {
    /// Termina el turno y dice la marca que había. `f` apunta en el sitio lo que haga falta y dice si la sesión vuelve a él; si no, o si
    /// se ha pedido soltarla, se borra sin el cerrojo, y el turno termina después.
    fn terminar(&mut self, f: impl FnOnce(&mut Sitio) -> bool) -> Marca {
        self.devuelto = true;
        let marca = {
            let mut t = self.tabla.tomar();
            let sitio = &mut t.sitios[self.sitio];
            let marca = sitio.marca;
            if f(sitio) && !sitio.soltado {
                sitio.sesion = take(&mut self.sesion);
                sitio.en_uso = false;
                drop(t);
                self.tabla.cambio.notify_all();
                return marca;
            }
            marca
        };
        // También si el `Drop` de la sesión entrara en *panic*.
        let _libera = Libera(self.tabla, self.sitio);
        drop(take(&mut self.sesion));
        marca
    }
}

impl Drop for Turno<'_> {
    fn drop(&mut self) {
        if !self.devuelto {
            self.terminar(|sitio| {
                sitio.marca = Marca::Bloqueada;
                false
            });
        }
    }
}

/// Al soltarse, nadie tiene el turno de ese sitio; si se ha pedido soltarlo, queda libre.
struct Libera<'a>(&'a Sesiones, usize);

impl Drop for Libera<'_> {
    fn drop(&mut self) {
        let mut t = self.0.tomar();
        let sitio = &mut t.sitios[self.1];
        if sitio.soltado {
            *sitio = Sitio::LIBRE;
        } else {
            sitio.en_uso = false;
        }
        drop(t);
        self.0.cambio.notify_all();
    }
}

impl Sesiones {
    /// Una tabla vacía, sin reservar nada.
    pub(crate) const fn nueva() -> Self {
        Self {
            sitios: Mutex::new(Sitios {
                ultimo: 0,
                sitios: [const { Sitio::LIBRE }; SITIOS],
            }),
            cambio: Condvar::new(),
        }
    }

    /// El cerrojo, también envenenado: con él tomado no corre nada que pueda quedarse a medias.
    fn tomar(&self) -> MutexGuard<'_, Sitios> {
        self.sitios.lock().unwrap_or_else(PoisonError::into_inner)
    }

    fn esperar<'a>(&self, t: MutexGuard<'a, Sitios>) -> MutexGuard<'a, Sitios> {
        self.cambio.wait(t).unwrap_or_else(PoisonError::into_inner)
    }

    /// Toma el turno de `sitio`, que nadie tiene.
    fn usar(&self, t: &mut Sitios, sitio: usize) -> Turno<'_> {
        t.sitios[sitio].en_uso = true;
        Turno {
            tabla: self,
            sitio,
            sesion: take(&mut t.sitios[sitio].sesion),
            devuelto: false,
        }
    }

    /// Un número nuevo, para la sesión que se va a abrir, crear o importar: 1, 2, 3…, nunca uno ya usado. Suelta antes las bloqueadas que
    /// ya tuvieron sesión, la conserven o no, salvo que alguien tenga su turno o falte confirmar lo que entregaron. Con dos abiertas, o sin
    /// sitio, [`Codigo::ArgumentoInvalido`]; lo segundo puede pasar de paso, con varias operaciones cortadas a la vez, y repetir vale.
    ///
    /// Un número bloqueado que nunca tuvo sesión no se recupera: aquí no se sabe si su apertura sigue en marcha.
    pub(crate) fn reservar_numero(&self) -> Result<i64, Codigo> {
        let mut t = self.tomar();
        while let Some(sitio) = t
            .sitios
            .iter()
            .position(|s| s.marca == Marca::Bloqueada && s.tuvo && !s.en_uso && !s.pendiente)
        {
            let turno = self.usar(&mut t, sitio);
            drop(t);
            self.quitar(turno);
            t = self.tomar();
        }
        let ocupados = t.sitios.iter().filter(|s| s.id != 0);
        if ocupados.filter(|s| s.marca != Marca::Bloqueada).count() >= ABIERTAS {
            return Err(Codigo::ArgumentoInvalido);
        }
        let sitio = t.sitios.iter().position(|s| s.id == 0);
        let sitio = sitio.ok_or(Codigo::ArgumentoInvalido)?;
        let id = t.ultimo.checked_add(1).ok_or(Codigo::Interno)?;
        t.ultimo = id;
        t.sitios[sitio] = Sitio { id, ..Sitio::LIBRE };
        Ok(id)
    }

    /// Suelta la sesión de un turno y deja libre su sitio.
    fn quitar(&self, mut turno: Turno<'_>) {
        let sitio = turno.sitio;
        drop(take(&mut turno.sesion));
        turno.devuelto = true;
        self.tomar().sitios[sitio] = Sitio::LIBRE;
        self.cambio.notify_all();
    }

    /// Guarda la sesión en el número que se reservó para ella. Si se ha bloqueado mientras tanto, la suelta y da [`Codigo::Bloqueada`];
    /// con [`Marca::Cerrando`], la guarda: es la de una creación o una importación en curso. Un número tiene una sesión como mucho: la
    /// segunda es [`Codigo::ArgumentoInvalido`], también si la primera ya se ha borrado.
    pub(crate) fn meter(&self, id: i64, s: Sesion) -> Result<(), Codigo> {
        self.guardar(id, s, Marca::Cerrando)
    }

    /// [`Sesiones::meter`] la de una bóveda que se ha abierto: con [`Marca::Cerrando`] tampoco entra, porque abrir no es un guardado.
    pub(crate) fn meter_abierta(&self, id: i64, s: Sesion) -> Result<(), Codigo> {
        self.guardar(id, s, Marca::Libre)
    }

    /// Guarda la sesión si la marca no pasa de `hasta`.
    fn guardar(&self, id: i64, s: Sesion, hasta: Marca) -> Result<(), Codigo> {
        // Va antes que el cerrojo: si no entra, se suelta después de él.
        let mut sesion = Vec::new();
        reservar(&mut sesion, 1)?;
        sesion.push(s);
        let mut t = self.tomar();
        let sitio = t.busca(id)?;
        let sitio = &mut t.sitios[sitio];
        if sitio.marca > hasta {
            return Err(Codigo::Bloqueada);
        }
        if sitio.tuvo {
            return Err(Codigo::ArgumentoInvalido);
        }
        sitio.tuvo = true;
        sitio.sesion = sesion;
        Ok(())
    }

    /// Que `id` es el número de una sesión que no se ha soltado, bloqueada o no: [`Codigo::Bloqueada`] si se soltó.
    pub(crate) fn existe(&self, id: i64) -> Result<(), Codigo> {
        self.tomar().busca(id).map(|_| ())
    }

    /// Para los tramos largos de una creación o una importación: [`Codigo::Bloqueada`] si ya no hay que seguir. Abrir no es ninguna de las
    /// dos, y mira [`Sesiones::sigue`]; un guardado mira [`Sesion::admite_un_cambio`].
    pub(crate) fn sigue_abriendo(&self, id: i64) -> Result<(), Codigo> {
        let t = self.tomar();
        if t.sitios[t.busca(id)?].marca == Marca::Bloqueada {
            return Err(Codigo::Bloqueada);
        }
        Ok(())
    }

    /// [`abrir_con_maestra_si`], mirando la marca de `id`, el número que se reservó.
    #[expect(
        clippy::too_many_arguments,
        reason = "son los de la entrada del puente"
    )]
    pub(crate) fn abrir_con_maestra(
        &self,
        id: i64,
        archivo: &[u8],
        maestra: &[u16],
        monton: u64,
        coste: Coste,
        ahora: i64,
        marca: i64,
        maestra_buena: &mut bool,
    ) -> Result<(Sesion, Sucesos), Codigo> {
        let sigue = || self.sigue(id);
        abrir_con_maestra_si(
            sigue,
            archivo,
            maestra,
            monton,
            coste,
            ahora,
            marca,
            maestra_buena,
        )
    }

    /// [`abrir_con_clave_si`], mirando la marca de `id`.
    pub(crate) fn abrir_con_clave(
        &self,
        id: i64,
        archivo: &[u8],
        clave: &[u8; 32],
        ahora: i64,
        marca: i64,
    ) -> Result<(Sesion, Sucesos), Codigo> {
        abrir_con_clave_si(|| self.sigue(id), archivo, clave, ahora, marca)
    }

    /// [`importar_si`], mirando la marca de `id`.
    #[expect(
        clippy::too_many_arguments,
        reason = "son los de la entrada del puente"
    )]
    pub(crate) fn importar(
        &self,
        id: i64,
        archivo: &[u8],
        maestra: &[u16],
        monton: u64,
        coste: Coste,
        ahora: i64,
        etiqueta_nueva: bool,
        con_adjuntos: bool,
        detalle: &mut i64,
        maestra_buena: &mut bool,
    ) -> Result<(Sesion, Sucesos), Codigo> {
        let sigue = || self.sigue_abriendo(id);
        importar_si(
            sigue,
            archivo,
            maestra,
            monton,
            coste,
            ahora,
            etiqueta_nueva,
            con_adjuntos,
            detalle,
            maestra_buena,
        )
    }

    /// Para los tramos largos de una lectura o de una apertura: [`Codigo::Bloqueada`] si se ha bloqueado, de la forma que sea.
    pub(crate) fn sigue(&self, id: i64) -> Result<(), Codigo> {
        let t = self.tomar();
        if t.sitios[t.busca(id)?].marca == Marca::Libre {
            Ok(())
        } else {
            Err(Codigo::Bloqueada)
        }
    }

    /// Espera el turno de `id` y lo toma. Con el cerrojo, `antes` puede acabar sin él: se le pregunta también tras cada espera.
    fn turno<R>(
        &self,
        id: i64,
        antes: impl Fn(&mut Sitio) -> Option<R>,
    ) -> Result<Result<Turno<'_>, R>, Codigo> {
        let mut t = self.tomar();
        loop {
            let i = t.busca(id)?;
            let sitio = &mut t.sitios[i];
            if let Some(r) = antes(sitio) {
                return Ok(Err(r));
            }
            if sitio.marca == Marca::Bloqueada {
                return Err(Codigo::Bloqueada);
            }
            if !sitio.en_uso {
                if sitio.sesion.is_empty() {
                    // Solo está reservado, o se borró al entregar.
                    return Err(match sitio.marca {
                        Marca::Libre => Codigo::ArgumentoInvalido,
                        _ => Codigo::Bloqueada,
                    });
                }
                return Ok(Ok(self.usar(&mut t, i)));
            }
            t = self.esperar(t);
        }
    }

    /// Ejecuta `f` con el turno tomado. La marca se mira antes y al terminar, bajo el mismo cerrojo con el que acaba el turno: si ya no
    /// podía, el resultado se suelta y sale [`Codigo::Bloqueada`].
    ///
    /// Si `f` da un error, el borrador que esta llamada haya preparado o entregado se descarta aquí mismo: una llamada que falla deja la
    /// bóveda como estaba, y Kotlin puede no saber ni su número. Lo que entregó una llamada anterior se queda, porque se está escribiendo.
    fn ejecutar<R>(
        &self,
        id: i64,
        entra: Entra,
        f: impl FnOnce(&mut Sesion) -> Result<R, Codigo>,
    ) -> Result<R, Codigo> {
        let _dentro = Dentro::entrar()?;
        let Ok(mut turno) = self.turno(id, |_| None::<()>)? else {
            return Err(Codigo::Interno);
        };
        let marca = {
            let t = self.tomar();
            t.sitios[turno.sitio].marca
        };
        let s = turno.sesion.first_mut().ok_or(Codigo::Interno)?;
        s.entregado = None;
        let habia = s.borrador();
        let r = if entra.puede(marca, s.guardada) {
            f(s)
        } else {
            Err(Codigo::Bloqueada)
        };
        let hay = s.borrador();
        if r.is_err() && (hay != habia || s.entregado == Some(hay)) {
            s.descartar(hay);
        }
        let (acabada, guardada) = (s.acabada, s.guardada);
        let entregado = s.entregado.filter(|_| r.is_ok());
        let marca = turno.terminar(|sitio| {
            let marca = sitio.marca;
            if marca == Marca::Bloqueada {
                return false;
            }
            if let Some(n) = entregado {
                (sitio.entregado, sitio.pendiente) = (n, true);
            }
            if acabada {
                sitio.marca = Marca::Bloqueada;
            }
            // Con los bytes entregados, el guardado ya no necesita la sesión.
            !acabada && (marca == Marca::Libre || entregado.is_none())
        });
        if entra.puede(marca, guardada) {
            r
        } else {
            Err(Codigo::Bloqueada)
        }
    }

    /// Lee la sesión `id`. Solo entra sin bloquear, y si se bloquea a mitad el resultado se suelta: [`Codigo::Bloqueada`]. Un error de `f`
    /// llega tal cual y la sesión se queda; un *panic* la destruye. Dentro de otra del mismo hilo, [`Codigo::Interno`].
    pub(crate) fn con<R>(
        &self,
        id: i64,
        f: impl FnOnce(&Sesion) -> Result<R, Codigo>,
    ) -> Result<R, Codigo> {
        self.ejecutar(id, Entra::Leer, |s| f(s))
    }

    /// Como [`Sesiones::con`], para el guardado en curso: también entra con [`Marca::Cerrando`], y entonces la sesión se borra en cuanto
    /// `f` ha entregado los bytes de un borrador.
    pub(crate) fn con_y_termina<R>(
        &self,
        id: i64,
        f: impl FnOnce(&mut Sesion) -> Result<R, Codigo>,
    ) -> Result<R, Codigo> {
        self.ejecutar(id, Entra::Terminar, f)
    }

    /// Como [`Sesiones::con_y_termina`], para los adjuntos: con [`Marca::Cerrando`], solo si no hay nada confirmado.
    pub(crate) fn con_adjuntos<R>(
        &self,
        id: i64,
        f: impl FnOnce(&Sesion) -> Result<R, Codigo>,
    ) -> Result<R, Codigo> {
        self.ejecutar(id, Entra::SinConfirmar, |s| f(s))
    }

    /// Confirma el borrador `n`. Si se entregó y después se bloqueó, va bien y no hace nada, exista o no la sesión: lo escrito está en el
    /// disco. Con lo entregado nunca da [`Codigo::Bloqueada`], hasta que ese número se descarta o la sesión se suelta: hay que confirmar
    /// antes de [`Sesiones::soltar`], y una sola vez.
    ///
    /// Uno que no es el que hay, o que se descartó, es [`Codigo::CambioMientras`] sin bloquear, y [`Codigo::Bloqueada`] si no.
    pub(crate) fn confirmar(&self, id: i64, n: i64) -> Result<(), Codigo> {
        let _dentro = Dentro::entrar()?;
        let turno = self.turno(id, |sitio| {
            let ya = n != 0 && sitio.entregado == n && sitio.marca != Marca::Libre;
            ya.then(|| sitio.pendiente = false)
        })?;
        let Ok(mut turno) = turno else {
            return Ok(());
        };
        let s = turno.sesion.first_mut().ok_or(Codigo::Interno)?;
        let r = s.confirmar(n);
        let acabada = s.acabada;
        let marca = turno.terminar(|sitio| {
            if r.is_ok() {
                sitio.pendiente = false;
            }
            let vuelve = !acabada && sitio.marca != Marca::Bloqueada;
            if acabada {
                sitio.marca = Marca::Bloqueada;
            }
            vuelve
        });
        if r == Err(Codigo::CambioMientras) && marca != Marca::Libre {
            return Err(Codigo::Bloqueada);
        }
        r
    }

    /// Descarta el borrador `n`, y su número se olvida: ya no se puede confirmar, bloqueada o no. Con otro número, o sin sesión, no hace
    /// nada; nunca falla. Dentro del turno que tenga este hilo, tampoco hace nada.
    pub(crate) fn descartar(&self, id: i64, n: i64) {
        let Ok(_dentro) = Dentro::entrar() else {
            return;
        };
        let turno = self.turno(id, |sitio| {
            if n != 0 && sitio.entregado == n {
                (sitio.entregado, sitio.pendiente) = (0, false);
            }
            None::<()>
        });
        let Ok(Ok(mut turno)) = turno else {
            return;
        };
        let mut acabada = false;
        if let Some(s) = turno.sesion.first_mut() {
            s.descartar(n);
            acabada = s.acabada;
        }
        turno.terminar(|sitio| {
            let vuelve = !acabada && sitio.marca != Marca::Bloqueada;
            if acabada {
                sitio.marca = Marca::Bloqueada;
            }
            vuelve
        });
    }

    /// Bloquea la sesión `id`: nadie más lee de ella. No espera el turno de nadie ni reserva. Un número que no está no hace nada.
    ///
    /// Con un guardado en curso (`guardando`) que aún no ha entregado sus bytes, lo deja acabar ([`Marca::Cerrando`]). Si no, la clave se
    /// borra aquí mismo o, si alguien tiene el turno, al terminarlo; el resto lo borra [`Sesiones::soltar`].
    pub(crate) fn bloquear(&self, id: i64, guardando: bool) {
        let mut turno = {
            let mut t = self.tomar();
            let Ok(i) = t.busca(id) else {
                return;
            };
            let sitio = &mut t.sitios[i];
            let marca = if guardando && !sitio.pendiente {
                Marca::Cerrando
            } else {
                Marca::Bloqueada
            };
            if sitio.marca >= marca {
                return;
            }
            sitio.marca = marca;
            if marca != Marca::Bloqueada || sitio.en_uso || sitio.sesion.is_empty() {
                return;
            }
            self.usar(&mut t, i)
        };
        if let Some(s) = turno.sesion.first_mut() {
            s.borrar_clave();
        }
        turno.terminar(|_| true);
    }

    /// Bloquea la sesión `id`, espera a que nadie la tenga y la borra entera; su sitio queda libre. Un número que no está no hace nada.
    ///
    /// Un hilo que ya tiene un turno no espera, porque podría esperarse a sí mismo: deja dicho que se suelte, y quien tenga el de `id` la
    /// borra y deja libre el sitio al terminar, sin que haga falta otra llamada.
    pub(crate) fn soltar(&self, id: i64) {
        let mut t = self.tomar();
        let turno = loop {
            let Ok(i) = t.busca(id) else {
                return;
            };
            t.sitios[i].marca = Marca::Bloqueada;
            if !t.sitios[i].en_uso {
                break self.usar(&mut t, i);
            }
            if Dentro::hay() {
                t.sitios[i].soltado = true;
                return;
            }
            t = self.esperar(t);
        };
        drop(t);
        self.quitar(turno);
    }
}

#[cfg(test)]
pub(super) mod pruebas {
    //! Archivos y sesiones para los tests, con una clave fija y sin derivar.

    use zeroize::Zeroizing;

    use super::{Sesion, base64};
    use crate::boveda::json_escribir::{escribir_archivo, escribir_datos};
    use crate::boveda::json_leer::leer_datos;
    use crate::boveda::modelo::{Entrada, Estado, FORMATO, Sobre, VERSION};
    use crate::formato::sobre::{Campos, SITIO, envolver_clave, sellar_datos};
    use crate::prim::contrasena::Uso;
    use crate::prim::kdf::Coste;

    /// Corre lo que lleve al soltarse, en el hilo que lo suelta: para mirar qué pasa mientras se borra una sesión.
    pub(crate) struct AlSoltar(pub(crate) Option<Box<dyn FnOnce() + Send>>);

    impl Drop for AlSoltar {
        fn drop(&mut self) {
            if let Some(f) = self.0.take() {
                f();
            }
        }
    }

    pub(crate) const DEK: [u8; 32] = [7; 32];
    pub(crate) const MAESTRA: &str = "maestra-de-prueba";
    /// Una clave envuelta que no es ni Base64.
    pub(crate) const MALA: &[u8] = b"\"no es\" Base64";
    pub(crate) const MONTON: u64 = 1024 * 1024;
    pub(crate) const MINIMO: Coste = Coste {
        memoria_kib: 8,
        iteraciones: 1,
        paralelismo: 1,
    };

    pub(crate) fn utf16(t: &str) -> Vec<u16> {
        t.encode_utf16().collect()
    }

    /// El archivo con esos datos, sellado con [`DEK`]. Sin `maestra`, su clave envuelta no es ni Base64.
    pub(crate) fn archivo(json: &str, version: i32, maestra: Option<&str>) -> Vec<u8> {
        let sal = base64(&[3; 16]).expect("cabe");
        let campos = Campos {
            formato: FORMATO,
            version,
            kdf: (8, 1, 1),
            sal: &sal,
            revision: 5,
            revisada: 1000,
        };
        let envuelta = maestra.map_or(MALA.to_vec(), |m| {
            let m = utf16(m);
            let uso = Uso::Existente;
            let e = envolver_clave(&m, uso, &[3; 16], MONTON, &campos, &DEK, &[4; 12]);
            base64(&e.expect("se envuelve")).expect("cabe")
        });
        let mut claro = Zeroizing::new(Vec::with_capacity(json.len() + SITIO));
        claro.extend_from_slice(json.as_bytes());
        let sellado = sellar_datos(&Zeroizing::new(DEK), &campos, claro, &[5; 12]);
        escribir_archivo(&campos, &envuelta, &sellado.expect("se sella")).expect("cabe")
    }

    /// La sesión de una bóveda con esos datos, como tras abrirla y descartar su mantenimiento. Sin descifrar nada: abrir tiene sus
    /// tests, y con Miri cada sellado tarda segundos.
    pub(crate) fn abierta(json: &str) -> Sesion {
        let d = leer_datos(json.as_bytes(), VERSION).expect("se lee");
        let disco = Estado {
            orden: d.orden,
            organizacion: d.organizacion,
            revision: 5,
            sobre: Sobre {
                kdf: (8, 1, 1),
                sal_texto: base64(&[3; 16]).expect("cabe"),
                envuelta_texto: MALA.to_vec(),
                revisada: 1000,
            },
        };
        let mut s = Sesion::nueva(&Zeroizing::new(DEK), d.almacen, Some((disco, [0; 32])));
        s.ultimo = 1;
        s
    }

    /// El JSON de lo que está confirmado.
    pub(crate) fn json(s: &Sesion) -> String {
        let bytes = escribir_datos(&s.confirmado().expect("hay algo")).expect("se escribe");
        String::from_utf8(bytes.to_vec()).expect("es UTF-8")
    }

    pub(crate) fn entrada(json: &str) -> Entrada {
        let mut d = leer_datos(format!(r#"{{"entries":[{json}]}}"#).as_bytes(), 4).expect("se lee");
        d.almacen.remove(0).0.expect("está")
    }

    pub(crate) fn nota(id: &str, mas: &str) -> String {
        format!(r#"{{"id":"{id}","type":"NOTE","title":"t","createdAt":1,"updatedAt":1{mas}}}"#)
    }

    /// Los datos con esas entradas, tal como se escriben.
    pub(crate) fn boveda(entradas: &[String]) -> String {
        escrita(&format!(r#"{{"entries":[{}]}}"#, entradas.join(",")))
    }

    /// `json`, con sus campos en el orden en el que se escriben.
    pub(crate) fn escrita(json: &str) -> String {
        let d = leer_datos(json.as_bytes(), VERSION).expect("se lee");
        let bytes = escribir_datos(&d.prestados()).expect("se escribe");
        String::from_utf8(bytes.to_vec()).expect("es UTF-8")
    }
}

#[cfg(test)]
mod tests {
    use core::cell::Cell;

    use zeroize::Zeroizing;

    use super::pruebas::{
        DEK, MAESTRA, MINIMO, MONTON, abierta, archivo, boveda, entrada, json, nota, utf16,
    };
    use super::{
        Sesion, Sesiones, Sucesos, VERSION, a_la_vista, abrir_con_clave_si, abrir_con_maestra_si,
        crear, huella, importar_si, nombre_con_maestra,
    };
    use crate::asignador::pruebas::{borrados, fallando_la, pico_de, sin_borrar};
    use crate::boveda::cambios::{Cambio, Maestra};
    use crate::boveda::json_leer::{leer_archivo, leer_datos};
    use crate::boveda::limites::{BOVEDA, Limite, MalaCopia};
    use crate::boveda::modelo::Hueco;
    use crate::boveda::texto::Texto;
    use crate::error::Codigo;
    use crate::formato::sobre::abrir_datos;
    use crate::prim::kdf::Coste;

    static_assertions::assert_not_impl_any!(Sesion: core::fmt::Debug, Clone);

    fn texto(t: &str) -> Texto {
        Texto::de(t.encode_utf16()).expect("cabe")
    }

    fn preparar(s: &mut Sesion, c: Cambio) -> Result<Option<i64>, Codigo> {
        s.preparar(c, 100_000, &mut 0)
    }

    /// Prepara, entrega y confirma: el archivo que se ha escrito.
    fn guardar(s: &mut Sesion, c: Cambio) -> Vec<u8> {
        let n = preparar(s, c).expect("se prepara").expect("cambia algo");
        let bytes = s.entregar(n).expect("se entrega");
        s.confirmar(n).expect("se confirma");
        bytes
    }

    fn llenos(s: &Sesion) -> usize {
        s.almacen.iter().filter(|h| h.0.is_some()).count()
    }

    fn tres() -> String {
        boveda(&[
            nota("a", r#","notes":"uno""#),
            nota("b", r#","notes":"dos""#),
            nota("c", ""),
        ])
    }

    fn reemplazar(json: &str) -> Cambio {
        Cambio::Reemplazar {
            datos: leer_datos(json.as_bytes(), VERSION).expect("se lee"),
            revision: 5,
        }
    }

    /// Los datos que hay en un archivo sellado con [`DEK`].
    fn leido(bytes: &[u8]) -> String {
        let a = leer_archivo(bytes).expect("se lee");
        let claro = abrir_datos(&Zeroizing::new(DEK), &a.campos(), a.datos().expect("vale"));
        String::from_utf8(claro.expect("se abre").0.to_vec()).expect("es UTF-8")
    }

    type UnCambio = (&'static str, fn() -> Cambio);

    /// Los cambios que se hacen sobre [`tres`], cada uno nuevo cada vez.
    ///
    /// Miri, que tarda minutos en cada uno, solo mira los dos primeros.
    fn cambios() -> impl Iterator<Item = UnCambio> {
        let todos: [UnCambio; 6] = [
            ("guardar", || {
                Cambio::Guardar(entrada(&nota("b", r#","notes":"otra""#)))
            }),
            ("añadir", || Cambio::Guardar(entrada(&nota("z", "")))),
            ("usada", || Cambio::Usada(texto("a"))),
            ("papelera", || {
                Cambio::Papelera(vec![texto("c"), texto("a")])
            }),
            ("reemplazar", || {
                reemplazar(&boveda(&[nota("a", ""), nota("n", "")]))
            }),
            ("maestra", || {
                Cambio::Maestra(Maestra {
                    dek: super::Secreto::new([9; 32]),
                    sobre: super::Sobre::vacio(),
                })
            }),
        ];
        todos.into_iter().take(if cfg!(miri) { 2 } else { 6 })
    }

    /// Falle la reserva que falle, también la que no pasa por `reservar`: sale `SinMemoria`, lo confirmado es lo mismo, no hay borrador,
    /// no queda reservado ni un byte de más y todo lo soltado está a cero.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn guardar_sin_memoria_en_cada_reserva() {
        for (cual, cambio) in cambios() {
            let mut s = abierta(&tres());
            // Los huecos que harán falta ya están: la tabla no crece, y la cuenta sale exacta.
            s.almacen.reserve_exact(3);
            s.almacen.extend([const { Hueco(None) }; 3]);
            let habia = json(&s);
            for n in 1.. {
                let antes = sin_borrar();
                let c = cambio();
                let (r, ha_fallado) = fallando_la(n, || preparar(&mut s, c));
                if !ha_fallado {
                    assert!(matches!(r, Ok(Some(_))), "{cual}");
                    assert!(n > 5, "{cual}");
                    break;
                }
                assert_eq!(r, Err(Codigo::SinMemoria), "{cual}, la {n}");
                assert_eq!(sin_borrar(), antes, "{cual}, la {n}");
                assert_eq!((s.borrador(), llenos(&s)), (0, 3), "{cual}, la {n}");
                assert_eq!(json(&s), habia, "{cual}, la {n}");
            }
        }
    }

    /// Un cambio que no cabe, que se rechaza después de ocupar huecos, tampoco deja nada.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn lo_que_no_cabe_no_deja_nada() {
        let mut s = abierta(&tres());
        let grande = Cambio::Guardar(entrada(&nota(
            "b",
            &format!(r#","notes":"{}""#, "x".repeat(70_000)),
        )));
        let mut detalle = 0;
        assert_eq!(s.preparar(grande, 1, &mut detalle), Err(Codigo::NoCabe));
        assert_eq!(detalle, Limite::Entrada as i64);
        assert_eq!((s.borrador(), llenos(&s)), (0, 3));
        assert_eq!(json(&s), tres());
    }

    #[test]
    fn descartar_deja_el_almacen_como_estaba() {
        for (cual, cambio) in cambios() {
            let mut s = abierta(&tres());
            let n = preparar(&mut s, cambio()).expect("cabe").expect("cambia");
            s.descartar(n + 1);
            assert_eq!(s.borrador(), n, "con otro número no hace nada");
            s.descartar(n);
            assert_eq!((s.borrador(), llenos(&s)), (0, 3), "{cual}");
            assert_eq!((json(&s), s.revision()), (tres(), 5), "{cual}");
            let primeros: Vec<_> = s.almacen.iter().map(|h| h.0.is_some()).take(3).collect();
            assert_eq!(primeros, [true; 3], "{cual}");
            // Y se puede volver a empezar, con otro número.
            assert_eq!(preparar(&mut s, cambio()), Ok(Some(n + 1)), "{cual}");
        }
    }

    /// Con un borrador, los huecos llenos son los de los dos estados y ni uno más, tampoco si al ajustar se ha recortado la que cambia.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn un_borrador_no_deja_huecos_de_nadie() {
        let version = format!(r#"{{"savedAt":1,"entry":{}}}"#, nota("a", ""));
        let historial = format!(r#","history":[{}]"#, [&*version; 20].join(","));
        let mut s = abierta(&boveda(&[nota("a", &historial), nota("b", "")]));
        let c = Cambio::Guardar(entrada(&nota("a", r#","notes":"otra""#)));
        preparar(&mut s, c).expect("cabe").expect("cambia");
        assert_eq!(llenos(&s), 3, "con su historial lleno");
        // Demasiado grande para guardar todas sus versiones: se recorta al ajustar.
        let grande = format!(r#","notes":"{}""#, "x".repeat(20_000));
        let version = format!(r#"{{"savedAt":1,"entry":{}}}"#, nota("a", &grande));
        let historial = format!(r#"{grande},"history":[{}]"#, [&*version; 20].join(","));
        let mut s = abierta(&boveda(&[nota("a", &historial), nota("b", "")]));
        preparar(&mut s, Cambio::Usada(texto("a")))
            .expect("cabe")
            .expect("cambia");
        assert_eq!(llenos(&s), 3, "recortada al ajustar");
        for (cual, cambio) in cambios() {
            let mut s = abierta(&tres());
            preparar(&mut s, cambio()).expect("cabe").expect("cambia");
            let b = s.borrador.as_ref().expect("hay");
            let suyos = b.de_quien.iter().filter(|de| **de != 0).count();
            assert_eq!(llenos(&s), suyos, "{cual}");
        }
    }

    /// Una pregunta que dice que no a partir de la vez `hasta`, y cuántas veces se ha hecho.
    fn hasta(hasta: u32, van: &Cell<u32>) -> impl Fn() -> Result<(), Codigo> {
        move || {
            van.set(van.get() + 1);
            if van.get() > hasta {
                Err(Codigo::Bloqueada)
            } else {
                Ok(())
            }
        }
    }

    /// Una bóveda bloqueada no se sigue sellando: se mira antes de escribir el JSON, antes de cifrarlo y antes de escribir el archivo.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn sellar_se_corta_en_cada_tramo() {
        let s = abierta(&tres());
        let habia = sin_borrar();
        for corta in 0..3 {
            let van = Cell::new(0);
            let r = s.sellar(hasta(corta, &van));
            assert_eq!((r.err(), van.get()), (Some(Codigo::Bloqueada), corta + 1));
            assert_eq!(sin_borrar(), habia, "lo sellado a medias se suelta");
        }
        let van = Cell::new(0);
        assert_eq!(leido(&s.sellar(hasta(3, &van)).expect("se sella")), tres());
        assert_eq!(van.get(), 3);
    }

    /// Corta `hace` en cada mirada, y dice cuántas son si no se corta en ninguna.
    fn miradas(hace: impl Fn(&dyn Fn() -> Result<(), Codigo>) -> Option<Codigo>) -> u32 {
        for corta in 0.. {
            let van = Cell::new(0);
            let r = hace(&hasta(corta, &van));
            if r.is_none() {
                assert_eq!(van.get(), corta);
                return corta;
            }
            assert_eq!((r, van.get()), (Some(Codigo::Bloqueada), corta + 1));
        }
        0
    }

    #[test]
    #[cfg_attr(miri, ignore = "deriva")]
    fn la_marca_se_mira_en_cada_tramo_al_abrir() {
        let bytes = archivo(&tres(), VERSION, Some(MAESTRA));
        let m = utf16(MAESTRA);
        let mas = Coste {
            memoria_kib: 16,
            ..MINIMO
        };
        let con_maestra = |coste| {
            miradas(|sigue| {
                let mut buena = false;
                let r = abrir_con_maestra_si(sigue, &bytes, &m, MONTON, coste, 9, 9, &mut buena);
                assert!(buena, "se mira después de comprobarla");
                r.err()
            })
        };
        // Antes de descifrar, tras leer, antes de derivar otra vez y los tres tramos de sellar.
        assert_eq!(con_maestra(mas), 6);
        assert_eq!(con_maestra(MINIMO), 5);
        let con_huella = miradas(|sigue| abrir_con_clave_si(sigue, &bytes, &DEK, 9, 9).err());
        assert_eq!(con_huella, 5);
        let importando = |coste| {
            miradas(|sigue| {
                let d = &mut 0;
                importar_si(
                    sigue, &bytes, &m, MONTON, coste, 9, true, false, d, &mut false,
                )
                .err()
            })
        };
        // Antes de descifrar, antes de derivar otra vez y los tres de sellar.
        assert_eq!((importando(mas), importando(MINIMO)), (5, 4));
    }

    /// Bloqueada mientras lee, un archivo dañado sigue dando su error.
    #[test]
    fn un_dato_malo_dice_lo_suyo_aunque_se_bloquee() {
        let bytes = archivo("{", VERSION, None);
        let (libre, bloqueada) = (Cell::new(0), Cell::new(0));
        let abre = |sigue| abrir_con_clave_si(sigue, &bytes, &DEK, 9, 9).err();
        let espera = abre(hasta(9, &libre));
        assert!(espera.is_some() && espera != Some(Codigo::Bloqueada));
        assert_eq!(abre(hasta(1, &bloqueada)), espera);
        assert_eq!((libre.get(), bloqueada.get()), (1, 1));
    }

    #[test]
    fn un_borrador_como_mucho() {
        let mut s = abierta(&tres());
        let n = preparar(&mut s, Cambio::Usada(texto("a"))).expect("cabe");
        for (cual, cambio) in cambios() {
            assert_eq!(
                preparar(&mut s, cambio()),
                Err(Codigo::CambioMientras),
                "{cual}"
            );
        }
        assert_eq!(Some(s.borrador()), n);
    }

    #[test]
    fn las_lecturas_no_ven_el_borrador() {
        let mut s = abierta(&tres());
        let bytes = guardar(&mut s, Cambio::Usada(texto("a")));
        let habia = json(&s);
        let nueva = nota(
            "b",
            r#","attachments":[{"id":"x","name":"n","size":1,"sha256":"s","key":"k"}]"#,
        );
        let datos = leer_datos(boveda(&[nueva]).as_bytes(), 4).expect("se lee");
        let revision = s.revision();
        let n = preparar(&mut s, Cambio::Reemplazar { datos, revision });
        assert!(matches!(n, Ok(Some(_))));
        assert_eq!((json(&s), s.revision()), (habia.clone(), revision));
        assert_eq!(s.es_lo_guardado(&bytes), Ok(true));
        assert_eq!(leido(&s.sellar(|| Ok(())).expect("se sella")), habia);
        // Menos los adjuntos, que salen de los dos: nadie borra el archivo de uno que está en el borrador (R6).
        assert_eq!(s.adjuntos().count(), 1);
        s.descartar(n.expect("cabe").expect("cambia"));
        assert_eq!(s.adjuntos().count(), 0);
    }

    /// Guardar una entrada en una bóveda de 24 MiB no pide más que el JSON, el archivo y la entrada.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn una_entrada_no_duplica_la_boveda() {
        let notas = format!(r#","notes":"{}""#, "x".repeat(60_000));
        let entradas: Vec<_> = (0..410).map(|i| nota(&format!("e{i}"), &notas)).collect();
        let datos = boveda(&entradas);
        assert!(datos.len() > BOVEDA - 1024 * 1024 && datos.len() < BOVEDA);
        let mut s = abierta(&datos);
        let c = Cambio::Guardar(entrada(&nota("e7", r#","notes":"y""#)));
        let (n, pico) = pico_de(|| preparar(&mut s, c));
        let n = n.expect("cabe").expect("cambia");
        let archivo = s.entregar(n).expect("se entrega").len();
        assert!(pico < datos.len() + archivo + 256 * 1024, "{pico}");
        assert!(
            pico > datos.len() + archivo - 256 * 1024,
            "{pico}: no se ha medido"
        );
    }

    #[test]
    fn confirmar_otro_borrador() {
        let mut s = abierta(&tres());
        assert_eq!(s.confirmar(1), Err(Codigo::CambioMientras), "no hay");
        let n = preparar(&mut s, Cambio::Usada(texto("a")));
        let n = n.expect("cabe").expect("cambia");
        assert_eq!(s.entregar(n + 1), Err(Codigo::CambioMientras));
        s.entregar(n).expect("se entrega");
        for otro in [0, n - 1, n + 1, -1] {
            assert_eq!(s.confirmar(otro), Err(Codigo::CambioMientras));
        }
        assert_eq!(json(&s), tres());
        assert_eq!(s.confirmar(n), Ok(()));
        assert_eq!(s.confirmar(n), Err(Codigo::CambioMientras));
    }

    /// Ni confirmar ni descartar piden memoria.
    #[test]
    fn confirmar_no_reserva() {
        for (cual, cambio) in cambios() {
            let mut s = abierta(&tres());
            let mut hazlo = |confirma: bool| {
                let n = preparar(&mut s, cambio()).expect("cabe").expect("cambia");
                s.entregar(n).expect("se entrega");
                let (r, ha_reservado) = fallando_la(1, || {
                    if confirma {
                        s.confirmar(n)
                    } else {
                        s.descartar(n);
                        Ok(())
                    }
                });
                assert_eq!((r, ha_reservado), (Ok(()), false), "{cual}");
            };
            hazlo(false);
            hazlo(true);
        }
    }

    #[test]
    fn los_bytes_se_entregan_una_vez() {
        let mut s = abierta(&tres());
        assert_eq!(s.entregar(1), Err(Codigo::CambioMientras));
        let n = preparar(&mut s, Cambio::Usada(texto("a")));
        let n = n.expect("cabe").expect("cambia");
        assert!(s.entregar(n).is_ok());
        assert_eq!(s.entregar(n), Err(Codigo::ArgumentoInvalido));
        assert_eq!(s.confirmar(n), Ok(()));
    }

    #[test]
    fn confirmar_sin_entregar() {
        let mut s = abierta(&tres());
        let n = preparar(&mut s, Cambio::Usada(texto("a")));
        let n = n.expect("cabe").expect("cambia");
        assert_eq!(s.confirmar(n), Err(Codigo::ArgumentoInvalido));
        assert_eq!((json(&s), s.borrador()), (tres(), n), "sigue como estaba");
        s.entregar(n).expect("todavía se puede");
        assert_eq!(s.confirmar(n), Ok(()));
    }

    /// Lo que se entrega sale sin copia: al soltarlo, en Rust queda lo mismo que si nunca se hubiera sellado.
    #[test]
    fn lo_entregado_no_queda_en_rust() {
        let mut s = abierta(&tres());
        let n = preparar(&mut s, Cambio::Usada(texto("a")));
        let n = n.expect("cabe").expect("cambia");
        let antes = sin_borrar();
        let bytes = s.entregar(n).expect("se entrega");
        assert_eq!(sin_borrar(), antes, "no se copia");
        let largo = bytes.capacity();
        drop(bytes);
        assert_eq!(antes.wrapping_sub(sin_borrar()), largo);
    }

    /// Lo que sobra al confirmar se borra ahí mismo, no cuando se cierre la bóveda.
    #[test]
    fn lo_borrado_no_queda_en_el_almacen() {
        let secreto = nota("a", &format!(r#","notes":"{}""#, "secreto".repeat(200)));
        let mut s = abierta(&boveda(&[secreto, nota("b", "")]));
        let c = reemplazar(&boveda(&[nota("b", "")]));
        let n = preparar(&mut s, c).expect("cabe").expect("cambia");
        s.entregar(n).expect("se entrega");
        assert_eq!(llenos(&s), 2, "hasta confirmar, sigue");
        let antes = borrados();
        s.confirmar(n).expect("se confirma");
        assert!(borrados() - antes >= 2_800);
        assert_eq!((llenos(&s), json(&s)), (1, boveda(&[nota("b", "")])));
    }

    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn mil_guardados_no_crecen() {
        let mut s = abierta(&tres());
        let mut uno = |i: i64| {
            let mut e = entrada(&nota("b", r#","notes":"igual de larga""#));
            e.ficha.cambiada = 1000 + i;
            guardar(&mut s, Cambio::Guardar(e));
            let otro = if i % 2 == 0 { "a" } else { "c" };
            let c = Cambio::Usada(texto(otro));
            let n = s.preparar(c, 1_000_000 * i, &mut 0);
            s.descartar(n.expect("cabe").expect("cambia"));
            (s.almacen.len(), llenos(&s))
        };
        uno(1);
        uno(2);
        let habia = sin_borrar();
        for i in 3..1000 {
            assert_eq!(uno(i), (4, 3));
        }
        assert_eq!(sin_borrar(), habia);
    }

    /// Lo que se escribe es lo que se confirma, y se vuelve a abrir.
    #[test]
    fn lo_escrito_es_lo_confirmado() {
        for (cual, cambio) in cambios() {
            if cual == "maestra" {
                continue;
            }
            let mut s = abierta(&tres());
            let bytes = guardar(&mut s, cambio());
            assert_eq!(leido(&bytes), json(&s), "{cual}");
            assert_eq!(s.revision(), 6);
            assert_eq!(s.es_lo_guardado(&bytes), Ok(true));
            assert_eq!(s.es_lo_guardado(&bytes[1..]), Ok(false));
            // La clave envuelta, que ni siquiera es Base64, sigue como vino (R73).
            let r = abrir_con_clave_si(|| Ok(()), &bytes, &DEK, 2000, 2000);
            assert_eq!(json(&r.expect("se abre").0), json(&s), "{cual}");
            let a = leer_archivo(&bytes).expect("se lee");
            assert_eq!(a.envuelta_texto, b"\"no es\" Base64");
        }
    }

    /// R88: se guarda el orden que llega, pero si es lo único que cambia no hay nada que guardar.
    #[test]
    fn el_orden_recibido_se_conserva() {
        let mut s = abierta(&tres());
        let (a, b, c) = (
            nota("a", r#","notes":"uno""#),
            nota("b", r#","notes":"dos""#),
            nota("c", ""),
        );
        for mismo in [
            tres(),
            boveda(&[c.clone(), a.clone(), b.clone()]),
            boveda(&[b.clone(), a.clone(), c.clone()]),
        ] {
            assert_eq!(preparar(&mut s, reemplazar(&mismo)), Ok(None));
            assert_eq!((s.borrador(), llenos(&s)), (0, 3));
        }
        let otro = boveda(&[c.clone(), nota("n", ""), a.clone(), b.clone()]);
        let bytes = guardar(&mut s, reemplazar(&otro));
        assert_eq!((leido(&bytes), json(&s)), (otro.clone(), otro));
        assert_eq!(llenos(&s), 4, "las que no cambian no se copian");
        // Abrir y cambiar la maestra tampoco lo tocan.
        let des = boveda(&[c, b, a]);
        assert_eq!(json(&abierta(&des)), des);
    }

    /// Con un id repetido, que solo trae un archivo hecho a mano, ningún hueco sale dos veces.
    #[test]
    fn reemplazar_con_ids_repetidos() {
        let (x, y) = (nota("a", r#","notes":"x""#), nota("a", r#","notes":"y""#));
        let dos = boveda(&[x.clone(), y.clone()]);
        let mut s = abierta(&dos);
        assert_eq!(preparar(&mut s, reemplazar(&dos)), Ok(None));
        for otras in [vec![y.clone(), x.clone()], vec![x.clone(); 3], vec![y]] {
            let otras = boveda(&otras);
            let mut s = abierta(&dos);
            guardar(&mut s, reemplazar(&otras));
            assert_eq!(json(&s), otras);
            let mut orden = s.disco.orden.clone();
            orden.sort_unstable();
            orden.dedup();
            assert_eq!(orden.len(), s.disco.orden.len());
        }
        // Quitar una de dos iguales sí es un cambio, y añadir otra también.
        let mut s = abierta(&boveda(&[x.clone(), x.clone()]));
        guardar(&mut s, reemplazar(&boveda(core::slice::from_ref(&x))));
        assert_eq!(json(&s), boveda(&[x]));
    }

    #[test]
    fn reemplazar_otra_revision() {
        let mut s = abierta(&tres());
        guardar(&mut s, Cambio::Usada(texto("a")));
        let c = reemplazar(&boveda(&[]));
        assert_eq!(preparar(&mut s, c), Err(Codigo::CambioMientras));
        assert_eq!(s.borrador(), 0);
    }

    /// Con una clave que no es, `Autenticacion`; con datos que autentican y no se leen, `Danado`: la huella no se desactiva.
    #[test]
    fn los_errores_de_abrir_con_la_huella() {
        let abre = |archivo: &[u8], clave: &[u8; 32]| {
            abrir_con_clave_si(|| Ok(()), archivo, clave, 1, 1).map(|_| ())
        };
        let bueno = archivo(&tres(), VERSION, None);
        assert_eq!(abre(&bueno, &DEK), Ok(()));
        assert_eq!(abre(&bueno, &[8; 32]), Err(Codigo::Autenticacion));
        let malo = archivo(r#"{"entries":[{}]}"#, VERSION, None);
        assert_eq!(abre(&malo, &DEK), Err(Codigo::Danado));
        for version in [0, 2, 3, 5] {
            let otro = archivo("[]", version, None);
            assert_eq!(abre(&otro, &DEK), Err(Codigo::FormatoNoCompatible));
        }
        let bloqueada = abrir_con_clave_si(|| Err(Codigo::Bloqueada), &bueno, &DEK, 1, 1);
        assert_eq!(bloqueada.err(), Some(Codigo::Bloqueada));
    }

    /// La papelera se vacía con su marca. Con la de la huella, que el arranque ya ha subido a la hora de ahora, el reloj adelantado no
    /// se notaría. Se abre con la maestra y con la clave.
    #[test]
    #[cfg_attr(miri, ignore = "deriva")]
    fn la_marca_es_la_de_la_papelera() {
        const DIA: i64 = 24 * 60 * 60 * 1000;
        let ahora = 100 * DIA;
        let datos = format!(
            r#"{{"entries":[{}],"lastUnlockAt":{}}}"#,
            nota("a", r#","deletedAt":1"#),
            10 * DIA
        );
        let bytes = archivo(&datos, VERSION, Some(MAESTRA));
        for (marca, vaciadas, saltada) in [(10 * DIA, 0, true), (ahora, 1, false)] {
            let espera = Sucesos {
                vaciadas,
                saltada,
                ..Sucesos::default()
            };
            let con_clave = abrir_con_clave_si(|| Ok(()), &bytes, &DEK, ahora, marca);
            let con_maestra = abrir_con_maestra_si(
                || Ok(()),
                &bytes,
                &utf16(MAESTRA),
                MONTON,
                MINIMO,
                ahora,
                marca,
                &mut false,
            );
            for r in [con_clave, con_maestra] {
                let (mut s, sucesos) = r.expect("se abre");
                assert_eq!(sucesos, espera);
                // Diferencia 6: hasta que se escribe, está como en el disco.
                assert_eq!(json(&s), datos);
                let n = s.borrador();
                s.entregar(n).expect("se entrega");
                s.confirmar(n).expect("se confirma");
                assert_eq!(s.confirmado().expect("hay").orden.len(), 1 - vaciadas);
                assert_eq!(llenos(&s), 1 - vaciadas);
            }
        }
    }

    /// R73: con la clave envuelta mal escrita se deriva igual, y no se nota en lo que tarda.
    #[test]
    #[cfg_attr(miri, ignore = "deriva")]
    fn con_la_envuelta_mala_se_deriva_igual() {
        let mal = archivo(&tres(), VERSION, None);
        let m = utf16(MAESTRA);
        let mut buena = false;
        let (r, pico) =
            pico_de(|| abrir_con_maestra_si(|| Ok(()), &mal, &m, MONTON, MINIMO, 9, 9, &mut buena));
        assert_eq!((r.err(), buena), (Some(Codigo::Autenticacion), false));
        assert!(pico >= 8 * 1024, "{pico}: la memoria del KDF");
    }

    /// Lo que cambia al abrir con la maestra y no con la huella: la etiqueta, la hora y el coste.
    #[test]
    #[cfg_attr(miri, ignore = "deriva")]
    fn abrir_con_la_maestra_la_pone_al_dia() {
        let bytes = archivo(&tres(), VERSION, Some(MAESTRA));
        let abre = |coste: Coste, monton| {
            let mut buena = false;
            let maestra = utf16(MAESTRA);
            let r =
                abrir_con_maestra_si(|| Ok(()), &bytes, &maestra, monton, coste, 9, 9, &mut buena);
            assert!(buena);
            r
        };
        let mas = Coste {
            memoria_kib: 16,
            ..MINIMO
        };
        let carriles = Coste {
            paralelismo: 2,
            memoria_kib: 16,
            ..MINIMO
        };
        let solo_carriles = Coste {
            paralelismo: 2,
            ..MINIMO
        };
        // Un coste que no cabe en la memoria de la app.
        let enorme = Coste {
            memoria_kib: 100 * 1024,
            ..MINIMO
        };
        for (coste, kdf, subida, mantenido) in [
            (MINIMO, (8, 1, 1), false, false),
            (mas, (16, 1, 1), true, false),
            (carriles, (16, 1, 2), true, false),
            // Solo más carriles no la envuelve otra vez.
            (solo_carriles, (8, 1, 1), false, false),
            (enorme, (8, 1, 1), false, true),
        ] {
            let (mut s, sucesos) = abre(coste, 64 * 1024).expect("se abre");
            assert_eq!(
                (sucesos.subida, sucesos.coste_mantenido),
                (subida, mantenido)
            );
            assert_eq!(s.disco.sobre.kdf, (8, 1, 1));
            let n = s.borrador();
            let escrito = s.entregar(n).expect("se entrega");
            let a = leer_archivo(&escrito).expect("se lee");
            assert_eq!((a.kdf, a.revisada, a.revision), (kdf, 9, 6));
            s.confirmar(n).expect("se confirma");
            let o = s.confirmado().expect("hay").organizacion;
            assert_eq!(o.etiqueta.unidades().len(), 32);
            // Lo escrito abre con la misma maestra y con la misma clave.
            let maestra = utf16(MAESTRA);
            let otra = abrir_con_maestra_si(
                || Ok(()),
                &escrito,
                &maestra,
                MONTON,
                MINIMO,
                9,
                9,
                &mut false,
            );
            assert_eq!(json(&otra.expect("se abre").0), json(&s));
            assert!(abrir_con_clave_si(|| Ok(()), &escrito, &DEK, 9, 9).is_ok());
        }
        // Con la huella, ni etiqueta ni hora.
        let (mut s, _) = abrir_con_clave_si(|| Ok(()), &bytes, &DEK, 9, 9).expect("se abre");
        let escrito = s.entregar(s.borrador()).expect("se entrega");
        let a = leer_archivo(&escrito).expect("se lee");
        assert_eq!((a.revisada, a.revision), (1000, 6));
        assert!(!leido(&escrito).contains("vaultTag"));
        // Un coste que no vale no se confunde con uno que no cabe.
        let malo = Coste {
            iteraciones: 11,
            ..MINIMO
        };
        assert_eq!(
            abre(malo, MONTON).err(),
            Some(Codigo::KdfParametrosInvalidos)
        );
    }

    /// Una bóveda nueva no se lee hasta que se confirma, y descartarla la acaba (R5).
    #[test]
    #[cfg_attr(miri, ignore = "deriva")]
    fn crear_no_tiene_nada_hasta_confirmar() {
        let crea = |nombre: &str, detalle: &mut i64| {
            let m = utf16(MAESTRA);
            crear(&m, MONTON, MINIMO, 7, texto(nombre), detalle)
        };
        let mut detalle = 0;
        assert_eq!(
            crea(&"n".repeat(101), &mut detalle).err(),
            Some(Codigo::NoCabe)
        );
        assert_eq!(detalle, Limite::Nombre as i64);
        let mut s = crea("Casa", &mut 0).expect("se crea");
        let no = Some(Codigo::CambioMientras);
        assert_eq!(s.confirmado().err(), no);
        assert_eq!(s.sellar(|| Ok(())).err(), no);
        assert_eq!(s.es_lo_guardado(&[]).err(), no);
        assert_eq!(preparar(&mut s, Cambio::Usada(texto("a"))).err(), no);
        let n = s.borrador();
        let bytes = s.entregar(n).expect("se entrega");
        s.confirmar(n).expect("se confirma");
        assert!(!s.acabada);
        assert!(json(&s).ends_with(r#","name":"Casa"}"#));
        let m = utf16(MAESTRA);
        let otra = abrir_con_maestra_si(|| Ok(()), &bytes, &m, MONTON, MINIMO, 9, 9, &mut false);
        assert_eq!(json(&otra.expect("se abre").0), json(&s));

        let mut s = crea("", &mut 0).expect("se crea");
        s.descartar(s.borrador());
        assert!(s.acabada);
    }

    /// Con la maestra nueva, la clave de los datos es otra: la vieja no abre nada de lo que se guarde después.
    #[test]
    #[cfg_attr(miri, ignore = "deriva")]
    fn la_clave_vieja_no_abre_lo_guardado_despues() {
        let mut s = abierta(&tres());
        let nueva = utf16("otra");
        let m = Maestra::nueva(&nueva, MONTON, MINIMO, 77).expect("deriva");
        let antes = s.preparar(Cambio::Maestra(m), 77, &mut 0);
        let n = antes.expect("cabe").expect("cambia");
        assert!(!s.acabada);
        let bytes = s.entregar(n).expect("se entrega");
        assert_eq!(json(&s), tres(), "hasta confirmar, la de antes");
        s.confirmar(n).expect("se confirma");
        assert!(s.acabada, "confirmarla destruye la sesión");
        let vieja = abrir_con_clave_si(|| Ok(()), &bytes, &DEK, 9, 9);
        assert_eq!(vieja.err(), Some(Codigo::Autenticacion));
        let abre = |m: &str| {
            let m = utf16(m);
            abrir_con_maestra_si(|| Ok(()), &bytes, &m, MONTON, MINIMO, 9, 9, &mut false)
        };
        assert_eq!(abre(MAESTRA).err(), Some(Codigo::Autenticacion));
        let (s, _) = abre("otra").expect("se abre");
        assert_eq!(json(&s), tres(), "ni la etiqueta que falta");
        assert_eq!((s.disco.sobre.revisada, s.revision()), (77, 6));
    }

    fn importa(bytes: &[u8], nueva: bool, detalle: &mut i64) -> Result<(Sesion, Sucesos), Codigo> {
        let m = utf16(MAESTRA);
        importar_si(
            || Ok(()),
            bytes,
            &m,
            MONTON,
            MINIMO,
            50,
            nueva,
            false,
            detalle,
            &mut false,
        )
    }

    /// Lo que se lee sin secretos, la clave y la maestra de una bóveda abierta. Con un cambio a medias, lo confirmado.
    #[test]
    fn lo_que_se_lee_de_la_sesion() {
        let identidad = r#"{"id":"i","type":"IDENTITY","title":"t","createdAt":1,"updatedAt":1}"#;
        let borrada = nota("b", r#","deletedAt":7"#);
        let entradas = [nota("a", ""), borrada, nota("c", "")].join(",");
        let datos = |mas: &str| {
            let fin = r#""lastCheckedBackupAt":77,"vaultTag":"e","name":"n""#;
            format!(r#"{{"entries":[{entradas}{mas}],{fin}}}"#)
        };
        let s = abierta(&datos(""));
        let esperado = [4, 5, 1000, 8, 1, 1, 2, 1, 77, 0];
        assert_eq!(s.estado(), Ok(esperado));
        let mut s = abierta(&datos(&format!(",{identidad}")));
        assert_eq!(s.estado(), Ok([4, 5, 1000, 8, 1, 1, 3, 1, 77, 1]));
        assert_eq!(*s.copia_de_la_clave().expect("la da"), DEK);
        // Una en la papelera no cuenta.
        let borrada = identidad.replace('}', r#","deletedAt":7}"#);
        let con_ella = abierta(&datos(&format!(",{borrada}")));
        assert_eq!(con_ella.estado(), Ok([4, 5, 1000, 8, 1, 1, 2, 2, 77, 0]));
        assert_eq!(s.admite_un_cambio(), Ok(()));
        let c = Cambio::Papelera(vec![texto("a")]);
        s.preparar(c, 9, &mut 0).expect("se prepara");
        assert_eq!(s.estado().map(|e| (e[1], e[6], e[7])), Ok((5, 3, 1)));
        assert_eq!(s.admite_un_cambio(), Err(Codigo::CambioMientras));
    }

    /// Al crear, nada confirmado: ni estado, ni clave, ni maestra, ni otro cambio.
    #[test]
    fn sin_confirmar_no_se_lee_nada() {
        let nombre = Texto::vacio();
        let s = crear(&utf16(MAESTRA), MONTON, MINIMO, 1, nombre, &mut 0).expect("se crea");
        let no = Codigo::CambioMientras;
        assert_eq!(s.estado(), Err(no));
        assert_eq!(s.copia_de_la_clave().err(), Some(no));
        assert_eq!(s.sobre().err(), Some(no));
        assert_eq!(s.admite_un_cambio(), Err(no));
    }

    /// La maestra se comprueba con una copia de lo que está a la vista, y el nombre, sin abrir la bóveda.
    #[test]
    fn comprobar_la_maestra() {
        let (buena, mala) = (utf16(MAESTRA), utf16("otra"));
        for version in [2, 3, 4] {
            let datos = if version == 4 {
                r#"{"name":"casa"}"#
            } else {
                "[]"
            };
            let bytes = archivo(datos, version, Some(MAESTRA));
            let n = nombre_con_maestra(&bytes, &buena, MONTON).expect("abre");
            let dice = if version == 4 { "casa" } else { "" };
            assert!(n.unidades().eq(dice.encode_utf16()), "{version}");
            let e = nombre_con_maestra(&bytes, &mala, MONTON).err();
            assert_eq!(e, Some(Codigo::Autenticacion));
            assert_eq!(a_la_vista(&bytes).map(|a| a.version), Ok(version));
        }
        let bytes = archivo("{}", 4, Some(MAESTRA));
        let (s, _) = abrir_con_clave_si(|| Ok(()), &bytes, &DEK, 9, 9).expect("se abre");
        let sobre = s.sobre().expect("se copia");
        assert_eq!(sobre.es_su_maestra(&buena, MONTON), Ok(true));
        assert_eq!(sobre.es_su_maestra(&mala, MONTON), Ok(false));
        let otra = archivo("{}", 9, None);
        assert_eq!(a_la_vista(&otra).err(), Some(Codigo::FormatoNoCompatible));
    }

    /// Lo que se rechaza al importar lleva su detalle.
    #[test]
    #[cfg_attr(miri, ignore = "deriva")]
    fn el_detalle_de_una_copia_mala() {
        let adjunto = |n: i64| {
            nota(
                "a",
                &format!(
                    r#","attachments":[{}]"#,
                    [r#"{"id":"x","name":"n","size":5242880,"sha256":"s","key":"k"}"#]
                        .repeat(usize::try_from(n).expect("cabe"))
                        .join(",")
                ),
            )
        };
        let identidad = |id: &str| nota(id, "").replace("NOTE", "IDENTITY");
        for (datos, espera) in [
            (boveda(&[nota("a", ""), nota("a", "")]), MalaCopia::Danada),
            (
                boveda(&[identidad("a"), identidad("b")]),
                MalaCopia::Identidades,
            ),
            (boveda(&[adjunto(11)]), MalaCopia::Adjuntos),
            (boveda(&[adjunto(10)]), MalaCopia::SinArchivos),
        ] {
            let mut detalle = -1;
            let r = importa(
                &archivo(&datos, VERSION, Some(MAESTRA)),
                false,
                &mut detalle,
            );
            assert_eq!(r.err(), Some(Codigo::CopiaConMalaForma));
            assert_eq!(detalle, espera as i64);
        }
        let borrada = identidad("b").replace(r#""title""#, r#""deletedAt":1,"title""#);
        let bien = boveda(&[identidad("a"), borrada]);
        let (s, _) = importa(&archivo(&bien, VERSION, Some(MAESTRA)), false, &mut 0).expect("vale");
        assert_eq!(s.confirmado().err(), Some(Codigo::CambioMientras));
        assert_eq!(s.borrador(), 1);
    }

    /// Importar no toca nada de la que está abierta, con un cambio a medio escribir, valga la copia o no: una de la versión 3 con 100 entradas
    /// de 40 versiones, que tras recortarlas suman justo 10 000 etiquetas de más, o una más.
    #[test]
    #[cfg_attr(miri, ignore = "deriva")]
    fn importar_con_otra_abierta() {
        let etiquetas = |n: usize| {
            let t: Vec<_> = (0..n).map(|i| format!(r#""t{i}""#)).collect();
            format!(r#","tags":[{}]"#, t.join(","))
        };
        let version = |i| {
            let e = nota("v", &etiquetas(13));
            format!(r#"{{"savedAt":{i},"entry":{e}}}"#)
        };
        let historial = (0..40).map(version).collect::<Vec<_>>().join(",");
        let copia = |de_mas| {
            let entradas = (0..100).map(|i| {
                let suyas = etiquetas(50 + if i == 0 { de_mas } else { 0 });
                nota(
                    &format!("e{i}"),
                    &format!(r#"{suyas},"history":[{historial}]"#),
                )
            });
            format!("[{}]", entradas.collect::<Vec<_>>().join(","))
        };
        let m = utf16(MAESTRA);
        for (de_mas, espera) in [(0, None), (1, Some(Codigo::CopiaConMalaForma))] {
            let bytes = archivo(&copia(de_mas), 3, Some(MAESTRA));
            let t = Sesiones::nueva();
            let abierta_ya = t.reservar_numero().expect("hay sitio");
            t.meter(abierta_ya, abierta(&tres())).expect("entra");
            let guardando = t.con_y_termina(abierta_ya, |s| {
                let n = preparar(s, Cambio::Usada(texto("a")))?.ok_or(Codigo::Interno)?;
                s.entregar(n)
            });
            let escrito = guardando.expect("se prepara");
            let id = t.reservar_numero().expect("hay sitio");
            let r = t.importar(
                id, &bytes, &m, MONTON, MINIMO, 50, true, false, &mut 0, &mut false,
            );
            assert_eq!(r.as_ref().err().copied(), espera);
            if let Ok((s, _)) = r {
                t.meter(id, s).expect("entra");
            }
            t.soltar(id);
            let queda = t.con(abierta_ya, |s| {
                assert_eq!(s.dek.exponer(), &DEK);
                Ok((json(s), s.revision(), s.borrador(), llenos(s)))
            });
            assert_eq!(queda, Ok((tres(), 5, 2, 4)));
            assert_eq!(t.confirmar(abierta_ya, 2), Ok(()));
            let es = t.con(abierta_ya, |s| s.es_lo_guardado(&escrito));
            assert_eq!(es, Ok(true));
        }
    }

    #[test]
    #[cfg_attr(miri, ignore = "deriva")]
    fn importar_como_nueva_borra_la_fecha_de_comprobacion() {
        let etiqueta = "0123456789abcdef".repeat(2);
        let datos = format!(r#"{{"lastCheckedBackupAt":9,"vaultTag":"{etiqueta}"}}"#);
        let bytes = archivo(&datos, VERSION, Some(MAESTRA));
        for nueva in [false, true] {
            let (mut s, _) = importa(&bytes, nueva, &mut 0).expect("vale");
            let escrito = leido(&s.entregar(1).expect("se entrega"));
            assert_eq!(escrito == datos, !nueva);
            assert_eq!(escrito.contains("lastChecked"), !nueva);
            assert_eq!(escrito.contains(&etiqueta), !nueva);
            assert!(escrito.contains("vaultTag"));
        }
    }

    /// Una versión 2 o 3 se envuelve otra vez aunque no suba el coste, porque la versión va en los datos asociados.
    #[test]
    #[cfg_attr(miri, ignore = "deriva")]
    fn importar_una_de_antes() {
        for version in [2, 3] {
            let una = format!(r#"{{"savedAt":1,"entry":{}}}"#, nota("a", ""));
            let historial = format!(r#","history":[{}]"#, [&*una; 25].join(","));
            let datos = format!("[{}]", nota("a", &historial));
            let bytes = archivo(&datos, version, Some(MAESTRA));
            let (mut s, sucesos) = importa(&bytes, false, &mut 0).expect("vale");
            assert_eq!(sucesos, Sucesos::default());
            let escrito = s.entregar(1).expect("se entrega");
            let m = utf16(MAESTRA);
            let r = abrir_con_maestra_si(|| Ok(()), &escrito, &m, MONTON, MINIMO, 9, 9, &mut false);
            let (s, _) = r.expect("se abre");
            assert_eq!(s.revision(), 6);
            // Pasa por `pasar_a_version_4`: se recorta.
            let e = s.almacen[0].0.as_ref().expect("está");
            assert_eq!(e.historial.len(), 20);
            assert_eq!(leer_archivo(&escrito).expect("se lee").version, VERSION);
        }
    }

    /// La clave, el JSON y lo demás se sueltan, y a cero: al acabar no queda más que la sesión.
    #[test]
    #[cfg_attr(miri, ignore = "deriva")]
    fn abrir_no_deja_nada_mas_que_la_sesion() {
        let bytes = archivo(&tres(), VERSION, Some(MAESTRA));
        let m = utf16(MAESTRA);
        let antes = sin_borrar();
        for _ in 0..2 {
            let r = abrir_con_maestra_si(|| Ok(()), &bytes, &m, MONTON, MINIMO, 9, 9, &mut false);
            drop(r.expect("se abre"));
            assert_eq!(sin_borrar(), antes);
            let r = importa(&bytes, true, &mut 0);
            drop(r.expect("se importa"));
            assert_eq!(sin_borrar(), antes);
        }
    }

    /// Falle la reserva que falle al abrir o al importar, sale `SinMemoria` y no queda nada.
    #[test]
    #[cfg_attr(miri, ignore = "deriva, y tardaría demasiado")]
    fn abrir_sin_memoria_en_cada_reserva() {
        let de_la_4 = archivo(&tres(), VERSION, Some(MAESTRA));
        let de_la_3 = archivo(&format!("[{}]", nota("a", "")), 3, Some(MAESTRA));
        let m = utf16(MAESTRA);
        for (cual, bytes) in [(0, &de_la_4), (1, &de_la_4), (2, &de_la_4), (3, &de_la_3)] {
            for n in 1.. {
                let antes = sin_borrar();
                let (r, ha_fallado) = fallando_la(n, || {
                    let r = match cual {
                        0 => abrir_con_clave_si(|| Ok(()), bytes, &DEK, 9, 9),
                        1 => abrir_con_maestra_si(
                            || Ok(()),
                            bytes,
                            &m,
                            MONTON,
                            MINIMO,
                            9,
                            9,
                            &mut false,
                        ),
                        _ => importar_si(
                            || Ok(()),
                            bytes,
                            &m,
                            MONTON,
                            MINIMO,
                            9,
                            true,
                            false,
                            &mut 0,
                            &mut false,
                        ),
                    };
                    r.map(drop)
                });
                assert_eq!(sin_borrar(), antes, "{cual}, la {n}");
                if !ha_fallado {
                    assert_eq!(r, Ok(()), "{cual}");
                    assert!(n > 20, "{cual}");
                    break;
                }
                // La que falla dentro del KDF dice que no cabe su memoria.
                let no_cabe = matches!(r, Err(Codigo::SinMemoria | Codigo::KdfNoCabe));
                assert!(no_cabe, "{cual}, la {n}: {r:?}");
            }
        }
    }

    #[test]
    fn la_huella_es_sha256() {
        let espera =
            crate::prim::hex("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        assert_eq!(huella(b"abc").map(Vec::from), Ok(espera));
    }
}

#[cfg(test)]
mod tests_de_la_tabla {
    use core::cell::Cell;
    use core::sync::atomic::{AtomicBool, Ordering};
    use std::panic::{AssertUnwindSafe, catch_unwind, resume_unwind};
    use std::sync::Barrier;
    use std::sync::mpsc::channel;
    use std::thread::{scope, yield_now};
    use std::time::{Duration, Instant};

    use super::pruebas::{
        DEK, MAESTRA, MINIMO, MONTON, abierta, archivo, boveda, json, nota, utf16,
    };
    use super::{
        Estado, Marca, Nuevo, Organizacion, SITIOS, Sesion, Sesiones, Texto, Turno, VERSION,
    };
    use crate::asignador::pruebas::{fallando_la, sin_borrar};
    use crate::boveda::cambios::{Cambio, Maestra};
    use crate::error::Codigo;
    use crate::manejador::Tabla;
    use crate::manejador::pruebas::sin_bloqueo;

    static_assertions::assert_impl_all!(Sesiones: Send, Sync);

    const DEMASIADO: Duration = Duration::from_millis(5);

    fn datos() -> String {
        boveda(&[nota("a", r#","notes":"uno""#), nota("b", "")])
    }

    fn meter(t: &Sesiones, s: Sesion) -> i64 {
        let id = t.reservar_numero().expect("hay sitio");
        t.meter(id, s).expect("entra");
        id
    }

    fn abrir(t: &Sesiones) -> i64 {
        meter(t, abierta(&datos()))
    }

    /// Como la de una creación o una importación: con un borrador y nada confirmado.
    fn sin_confirmar() -> Sesion {
        let mut s = Sesion::nueva(&zeroize::Zeroizing::new(DEK), Vec::new(), None);
        let estado = Estado::nuevo(Vec::new(), Organizacion::vacia());
        let n = s.con_borrador(|| Ok(()), |_, _| Ok(Some(Nuevo::con(estado))));
        assert_eq!(n, Ok(Some(1)));
        s
    }

    fn usar(s: &mut Sesion, ahora: i64) -> Result<i64, Codigo> {
        let id = Texto::de("a".encode_utf16())?;
        let n = s.preparar(Cambio::Usada(id), ahora, &mut 0)?;
        n.ok_or(Codigo::Interno)
    }

    /// Lo que hace `sesionCambiar`: prepara y entrega con el mismo turno.
    fn cambiar(t: &Sesiones, id: i64) -> Result<(i64, Vec<u8>), Codigo> {
        t.con_y_termina(id, |s| {
            let n = usar(s, 100_000)?;
            Ok((n, s.entregar(n)?))
        })
    }

    fn marca(t: &Sesiones, id: i64) -> Option<Marca> {
        let t = t.tomar();
        t.busca(id).ok().map(|i| t.sitios[i].marca)
    }

    /// Si la sesión sigue en su sitio, y si su clave está a cero.
    fn clave(t: &Sesiones, id: i64) -> Option<bool> {
        let t = t.tomar();
        let s = t.sitios[t.busca(id).ok()?].sesion.first()?;
        Some(*s.dek.exponer() == [0; 32])
    }

    fn lee(t: &Sesiones, id: i64) -> Result<(), Codigo> {
        t.con(id, |_| Ok(()))
    }

    /// Lo que se suelta avisa.
    struct Avisa<'a>(&'a Cell<bool>);

    impl Drop for Avisa<'_> {
        fn drop(&mut self) {
            self.0.set(true);
        }
    }

    #[test]
    #[cfg_attr(miri, ignore = "mide tiempo")]
    fn bloquear_no_espera() {
        sin_bloqueo(|| {
            for guardando in [false, true] {
                let mejor = (0..5).map(|_| {
                    let t = Sesiones::nueva();
                    let id = abrir(&t);
                    let (dentro, ya) = channel();
                    let (sal, puede) = channel::<()>();
                    scope(|h| {
                        let en = &t;
                        let lector = h.spawn(move || {
                            en.con(id, |_| {
                                dentro.send(()).expect("espera");
                                puede.recv().expect("avisa");
                                Ok(())
                            })
                        });
                        ya.recv().expect("entra");
                        let empieza = Instant::now();
                        t.bloquear(id, guardando);
                        let tarda = empieza.elapsed();
                        assert!(!lector.is_finished());
                        sal.send(()).expect("sale");
                        assert_eq!(lector.join().expect("acaba"), Err(Codigo::Bloqueada));
                        // Quien leía la borra al terminar, salvo que falte acabar un guardado.
                        assert_eq!(clave(&t, id), guardando.then_some(false));
                        tarda
                    })
                });
                let mejor = mejor.min().expect("cinco");
                assert!(mejor < DEMASIADO, "{mejor:?}");
            }
        });
    }

    #[test]
    fn bloquear_no_reserva() {
        for guardando in [false, true] {
            let t = Sesiones::nueva();
            let id = abrir(&t);
            let ((), ha_reservado) = fallando_la(1, || t.bloquear(id, guardando));
            assert!(!ha_reservado);
        }
    }

    #[test]
    fn el_numero_viejo_no_revive() {
        let t = Sesiones::nueva();
        let viejo = abrir(&t);
        t.bloquear(viejo, false);
        assert_eq!(
            (lee(&t, viejo), clave(&t, viejo)),
            (Err(Codigo::Bloqueada), Some(true))
        );
        let nuevo = abrir(&t);
        assert_eq!((viejo, nuevo), (1, 2));
        t.soltar(viejo);
        for _ in 0..2 {
            assert_eq!(lee(&t, viejo), Err(Codigo::Bloqueada));
            assert_eq!(cambiar(&t, viejo).err(), Some(Codigo::Bloqueada));
            assert_eq!(t.confirmar(viejo, 1), Err(Codigo::Bloqueada));
            assert_eq!(t.sigue(viejo), Err(Codigo::Bloqueada));
            t.descartar(viejo, 1);
            t.bloquear(viejo, false);
            t.soltar(viejo);
        }
        assert_eq!((lee(&t, nuevo), clave(&t, nuevo)), (Ok(()), Some(false)));
    }

    /// Los que no se han dado nunca, y los que aún no tienen sesión.
    #[test]
    fn los_numeros_que_no_son() {
        let t = Sesiones::nueva();
        let reservado = t.reservar_numero().expect("hay sitio");
        let no = Some(Codigo::ArgumentoInvalido);
        for id in [0, -1, i64::MIN, i64::MAX, reservado + 1, reservado] {
            assert_eq!(lee(&t, id).err(), no, "{id}");
            assert_eq!(cambiar(&t, id).err(), no, "{id}");
            assert_eq!(t.con_adjuntos(id, |_| Ok(())).err(), no, "{id}");
            assert_eq!(t.confirmar(id, 1).err(), no, "{id}");
            t.descartar(id, 1);
            if id != reservado {
                assert_eq!(t.meter(id, abierta(&datos())).err(), no, "{id}");
                assert_eq!(t.sigue(id).err(), no, "{id}");
                t.bloquear(id, false);
                t.soltar(id);
            }
        }
        for guardando in [true, false] {
            t.bloquear(reservado, guardando);
            assert_eq!(lee(&t, reservado), Err(Codigo::Bloqueada));
            assert_eq!(cambiar(&t, reservado).err(), Some(Codigo::Bloqueada));
        }
        t.soltar(reservado);
        assert_eq!(marca(&t, reservado), None);
        // Una sesión no se mete dos veces.
        let id = abrir(&t);
        assert_eq!(t.meter(id, abierta(&datos())).err(), no);
        assert_eq!(lee(&t, id), Ok(()));
    }

    #[test]
    fn un_panico_deja_la_clave_a_cero() {
        let t = Sesiones::nueva();
        let habia = sin_borrar();
        let id = abrir(&t);
        assert_ne!(sin_borrar(), habia);
        let r = catch_unwind(AssertUnwindSafe(|| {
            // Sin mensaje: el que escribe `panic!` se queda en la memoria de este hilo.
            t.con(id, |_| -> Result<(), Codigo> {
                resume_unwind(Box::new(()))
            })
        }));
        drop(r.expect_err("entra en panic"));
        assert_eq!(
            (clave(&t, id), marca(&t, id)),
            (None, Some(Marca::Bloqueada))
        );
        assert_eq!(sin_borrar(), habia, "todo lo suyo se ha soltado, y a cero");
        assert_eq!(lee(&t, id), Err(Codigo::Bloqueada));
        // El hilo puede entrar en otra.
        assert_eq!(lee(&t, abrir(&t)), Ok(()));
    }

    #[test]
    fn un_turno_por_hilo() {
        sin_bloqueo(|| {
            let t = Sesiones::nueva();
            let (a, b) = (abrir(&t), abrir(&t));
            let r = t.con(a, |_| {
                assert_eq!(lee(&t, b), Err(Codigo::Interno));
                assert_eq!(t.confirmar(b, 1), Err(Codigo::Interno));
                t.descartar(b, 1);
                // Soltarse a sí misma no espera, y la borra al salir.
                t.soltar(a);
                Ok(())
            });
            assert_eq!((r, clave(&t, a)), (Err(Codigo::Bloqueada), None));
            assert_eq!(lee(&t, b), Ok(()));
            assert_eq!(marca(&t, a), None, "sin soltarla otra vez");
        });
    }

    /// Lo que se estaba leyendo se suelta y no sale, con las dos marcas.
    #[test]
    fn bloqueada_a_mitad_borra_el_resultado() {
        for guardando in [false, true] {
            let t = Sesiones::nueva();
            let id = abrir(&t);
            let soltado = Cell::new(false);
            let r = t.con(id, |_| {
                assert_eq!(t.sigue(id), Ok(()));
                t.bloquear(id, guardando);
                assert_eq!(t.sigue(id), Err(Codigo::Bloqueada), "en cada tramo largo");
                Ok(Avisa(&soltado))
            });
            assert_eq!(r.err(), Some(Codigo::Bloqueada));
            assert!(soltado.get());
            assert_eq!(clave(&t, id), guardando.then_some(false));
        }
        // Un cambio que se bloquea del todo tampoco: sus bytes no salen, y no cuentan como entregados.
        let t = Sesiones::nueva();
        let id = abrir(&t);
        let r = t.con_y_termina(id, |s| {
            let n = usar(s, 100_000)?;
            let bytes = s.entregar(n)?;
            t.bloquear(id, false);
            Ok(bytes)
        });
        assert_eq!(r.err(), Some(Codigo::Bloqueada));
        assert_eq!(t.confirmar(id, 2), Err(Codigo::Bloqueada));
        assert_eq!(clave(&t, id), None);
    }

    #[test]
    fn bloquear_mientras_se_abre() {
        let t = Sesiones::nueva();
        let bytes = archivo(&datos(), VERSION, None);
        let id = t.reservar_numero().expect("hay sitio");
        let (s, _) = t.abrir_con_clave(id, &bytes, &DEK, 9, 9).expect("se abre");
        t.bloquear(id, false);
        let r = t.abrir_con_clave(id, &bytes, &DEK, 9, 9);
        assert_eq!(r.err(), Some(Codigo::Bloqueada));
        assert_eq!(t.meter(id, s), Err(Codigo::Bloqueada));
        assert_eq!(clave(&t, id), None);
        // Y si ya se ha soltado su número.
        let id = t.reservar_numero().expect("hay sitio");
        t.soltar(id);
        assert_eq!(t.meter(id, abierta(&datos())), Err(Codigo::Bloqueada));
        let r = t.abrir_con_clave(id, &bytes, &DEK, 9, 9);
        assert_eq!(r.err(), Some(Codigo::Bloqueada));
    }

    fn con_la_maestra(maestra: &str) -> (Option<Codigo>, bool) {
        let t = Sesiones::nueva();
        let bytes = archivo(&datos(), VERSION, Some(MAESTRA));
        let id = t.reservar_numero().expect("hay sitio");
        t.bloquear(id, false);
        let mut buena = false;
        let m = utf16(maestra);
        let r = t.abrir_con_maestra(id, &bytes, &m, MONTON, MINIMO, 9, 9, &mut buena);
        (r.err(), buena)
    }

    #[test]
    #[cfg_attr(miri, ignore = "deriva")]
    fn bloquear_al_abrir_con_la_maestra_buena_lo_dice() {
        assert_eq!(con_la_maestra(MAESTRA), (Some(Codigo::Bloqueada), true));
    }

    #[test]
    #[cfg_attr(miri, ignore = "deriva")]
    fn con_la_mala_no_lo_dice() {
        assert_eq!(con_la_maestra("otra"), (Some(Codigo::Autenticacion), false));
    }

    /// Abrir no es un guardado: con [`Marca::Cerrando`] se corta igual que con la otra, en cuanto se sabe si la maestra era buena.
    #[test]
    #[cfg_attr(miri, ignore = "deriva")]
    fn abrir_se_corta_con_las_dos_marcas() {
        let bytes = archivo(&datos(), VERSION, Some(MAESTRA));
        let m = utf16(MAESTRA);
        for guardando in [false, true] {
            let t = Sesiones::nueva();
            let id = t.reservar_numero().expect("hay sitio");
            t.bloquear(id, guardando);
            let buena = &mut false;
            let r = t.abrir_con_maestra(id, &bytes, &m, MONTON, MINIMO, 9, 9, buena);
            assert_eq!((r.err(), *buena), (Some(Codigo::Bloqueada), true));
            let r = t.abrir_con_clave(id, &bytes, &DEK, 9, 9);
            assert_eq!(r.err(), Some(Codigo::Bloqueada));
        }
    }

    /// La de una bóveda que se ha abierto no entra con ninguna de las dos marcas.
    #[test]
    fn una_abierta_no_entra_bloqueada() {
        for (marca, entra) in [
            (None, Ok(())),
            (Some(true), Err(Codigo::Bloqueada)),
            (Some(false), Err(Codigo::Bloqueada)),
        ] {
            let t = Sesiones::nueva();
            let id = t.reservar_numero().expect("hay sitio");
            if let Some(guardando) = marca {
                t.bloquear(id, guardando);
            }
            assert_eq!(t.meter_abierta(id, abierta("{}")), entra);
        }
    }

    /// Importar mira la marca igual; si es la de un guardado en curso, sigue, y la sesión entra.
    #[test]
    #[cfg_attr(miri, ignore = "deriva")]
    fn importar_con_su_numero() {
        let bytes = archivo(&datos(), VERSION, Some(MAESTRA));
        let m = utf16(MAESTRA);
        for guardando in [false, true] {
            let t = Sesiones::nueva();
            let id = t.reservar_numero().expect("hay sitio");
            t.bloquear(id, guardando);
            let buena = &mut false;
            let r = t.importar(
                id, &bytes, &m, MONTON, MINIMO, 9, true, false, &mut 0, buena,
            );
            assert!(*buena);
            if !guardando {
                assert_eq!(r.err(), Some(Codigo::Bloqueada));
                continue;
            }
            t.meter(id, r.expect("sigue").0).expect("entra");
            let bytes = t.con_y_termina(id, |s| s.entregar(1));
            assert!(bytes.is_ok());
            assert_eq!((t.confirmar(id, 1), clave(&t, id)), (Ok(()), None));
        }
    }

    /// Para el borrado de una sesión a mitad y mira que, mientras tanto, la tabla sigue libre: `bloquear` corre en el hilo principal. Si
    /// `suelta` la borrara con el cerrojo tomado, `bloquear` esperaría a que la espera del borrado se agotara.
    fn bloquear_mientras(datos: &str, antes: fn(&Sesiones, i64), suelta: fn(&Sesiones, i64)) {
        let mejor = (0..3).map(|_| {
            let t = Sesiones::nueva();
            let (dentro, ya) = channel();
            let (sal, puede) = channel::<()>();
            let mut s = abierta(datos);
            s.al_soltar.0 = Some(Box::new(move || {
                dentro.send(()).expect("espera");
                // Con un plazo, por el fallo que se busca.
                let _ = puede.recv_timeout(Duration::from_secs(1));
            }));
            let id = meter(&t, s);
            antes(&t, id);
            scope(|h| {
                h.spawn(|| suelta(&t, id));
                ya.recv().expect("la borra");
                let empieza = Instant::now();
                t.bloquear(id, false);
                t.bloquear(id, true);
                let tarda = empieza.elapsed();
                assert_eq!(marca(&t, id), Some(Marca::Bloqueada), "sigue borrándose");
                assert_eq!(lee(&t, id), Err(Codigo::Bloqueada));
                // Y no estorba a quien abre otra.
                assert!(t.reservar_numero().is_ok());
                sal.send(()).expect("sigue");
                tarda
            })
        });
        let mejor = mejor.min().expect("tres");
        assert!(mejor < DEMASIADO, "{mejor:?}");
    }

    fn de_24_mib() -> String {
        let notas = format!(r#","notes":"{}""#, "x".repeat(60_000));
        let entradas: Vec<_> = (0..400).map(|i| nota(&format!("e{i}"), &notas)).collect();
        boveda(&entradas)
    }

    #[test]
    #[cfg_attr(miri, ignore = "mide tiempo")]
    fn bloquear_durante_soltar_24_mib() {
        sin_bloqueo(|| bloquear_mientras(&de_24_mib(), |_, _| {}, Sesiones::soltar));
    }

    /// Reservar también borra sesiones: las bloqueadas.
    #[test]
    #[cfg_attr(miri, ignore = "mide tiempo")]
    fn bloquear_durante_reservar_24_mib() {
        sin_bloqueo(|| {
            bloquear_mientras(
                &de_24_mib(),
                |t, id| t.bloquear(id, false),
                |t, _| assert!(t.reservar_numero().is_ok()),
            );
        });
    }

    /// Y al acabar un turno, que es donde se borra si se bloqueó a mitad.
    #[test]
    #[cfg_attr(miri, ignore = "mide tiempo")]
    fn bloquear_mientras_la_borra_quien_la_tenia() {
        sin_bloqueo(|| {
            bloquear_mientras(
                &datos(),
                |_, _| {},
                |t, id| {
                    let r = t.con(id, |_| {
                        t.bloquear(id, false);
                        Ok(())
                    });
                    assert_eq!(r, Err(Codigo::Bloqueada));
                },
            );
        });
    }

    /// Prepara y entrega el cambio de la maestra.
    fn otra_maestra(t: &Sesiones, id: i64) -> Result<Vec<u8>, Codigo> {
        t.con_y_termina(id, |s| {
            let m = Maestra {
                dek: super::Secreto::new([9; 32]),
                sobre: super::Sobre::vacio(),
            };
            let n = s.preparar(Cambio::Maestra(m), 9, &mut 0)?;
            s.entregar(n.ok_or(Codigo::Interno)?)
        })
    }

    /// Su número ya no vale, así que la siguiente apertura la suelta, aunque nadie haya llamado a `soltar`.
    #[test]
    fn una_acabada_no_ocupa_sitio() {
        type Acaba = fn(&Sesiones) -> i64;
        let maneras: [(&str, Acaba); 4] = [
            ("bloqueo a mitad", |t| {
                let id = abrir(t);
                let r = t.con(id, |_| {
                    t.bloquear(id, false);
                    Ok(())
                });
                assert_eq!(r, Err(Codigo::Bloqueada));
                id
            }),
            ("panic", |t| {
                let id = abrir(t);
                let r = catch_unwind(AssertUnwindSafe(|| {
                    t.con(id, |_| -> Result<(), Codigo> {
                        resume_unwind(Box::new(()))
                    })
                }));
                assert!(r.is_err());
                id
            }),
            ("otra maestra", |t| {
                let id = abrir(t);
                assert!(otra_maestra(t, id).is_ok());
                assert_eq!(t.confirmar(id, 2), Ok(()));
                id
            }),
            ("creación descartada", |t| {
                let id = meter(t, sin_confirmar());
                t.descartar(id, 1);
                id
            }),
        ];
        // Miri tarda segundos en cada sellado.
        for (cual, acaba) in maneras.into_iter().take(if cfg!(miri) { 2 } else { 4 }) {
            let t = Sesiones::nueva();
            for vez in 0..=SITIOS {
                let id = acaba(&t);
                assert_eq!(marca(&t, id), Some(Marca::Bloqueada), "{cual}, {vez}");
                assert_eq!(clave(&t, id), None, "{cual}, {vez}");
            }
        }
    }

    /// Quien no puede esperar deja dicho que se suelte: el sitio queda libre al terminar el turno, lo tenga quien lo tenga.
    #[test]
    fn soltar_desde_su_turno_libera_el_sitio() {
        sin_bloqueo(|| {
            let t = Sesiones::nueva();
            for entrega in [false, true] {
                let id = abrir(&t);
                if entrega {
                    assert_eq!(cambiar(&t, id).map(|r| r.0), Ok(2));
                }
                let r = t.con(id, |_| {
                    t.soltar(id);
                    assert_eq!(marca(&t, id), Some(Marca::Bloqueada), "sigue en uso");
                    Ok(())
                });
                assert_eq!((r, marca(&t, id)), (Err(Codigo::Bloqueada), None));
                assert_eq!(t.confirmar(id, 2), Err(Codigo::Bloqueada));
            }
            // El turno lo tiene `bloquear` en otro hilo, que devolvería la sesión a su sitio, y también falta confirmar.
            let habia = sin_borrar();
            let (id, otra) = (abrir(&t), abrir(&t));
            drop(cambiar(&t, id));
            let mut turno = {
                let mut sitios = t.tomar();
                let i = sitios.busca(id).expect("está");
                sitios.sitios[i].marca = Marca::Bloqueada;
                t.usar(&mut sitios, i)
            };
            let r = t.con(otra, |_| {
                t.soltar(id);
                Ok(())
            });
            assert_eq!(r, Ok(()), "no espera");
            turno.terminar(|_| true);
            drop(turno);
            assert_eq!(marca(&t, id), None);
            t.soltar(otra);
            assert_eq!(sin_borrar(), habia, "todo se ha soltado, y a cero");
        });
    }

    /// Un número tiene una sesión como mucho, también si la suya ya se ha borrado.
    #[test]
    fn un_numero_no_admite_otra_sesion() {
        let t = Sesiones::nueva();
        let id = abrir(&t);
        t.bloquear(id, true);
        let (n, _) = cambiar(&t, id).expect("pasa");
        assert_eq!(clave(&t, id), None);
        assert_eq!(
            t.meter(id, abierta(&datos())),
            Err(Codigo::ArgumentoInvalido)
        );
        assert_eq!(t.confirmar(id, n), Ok(()));
        t.bloquear(id, false);
        assert_eq!(t.meter(id, abierta(&datos())), Err(Codigo::Bloqueada));
    }

    /// El error sale tal cual, y la bóveda queda como si no se hubiera llamado.
    #[test]
    fn una_llamada_que_falla_no_cambia_nada() {
        let falla = |t: &Sesiones, id, entrega| {
            t.con_y_termina(id, |s| {
                let n = usar(s, 100_000)?;
                if entrega {
                    s.entregar(n)?;
                }
                Err::<(), _>(Codigo::SinMemoria)
            })
        };
        for (entrega, guardando) in [(false, false), (true, false), (false, true), (true, true)] {
            let t = Sesiones::nueva();
            let id = abrir(&t);
            if guardando {
                t.bloquear(id, true);
            }
            assert_eq!(falla(&t, id, entrega), Err(Codigo::SinMemoria));
            let queda = |s: &mut Sesion| Ok((s.borrador(), s.revision(), json(s)));
            assert_eq!(t.con_y_termina(id, queda), Ok((0, 5, datos())));
            // Se puede volver a guardar, con otro número.
            let (n, _) = cambiar(&t, id).expect("se prepara");
            assert_eq!((n, t.confirmar(id, n)), (3, Ok(())));
            if cfg!(miri) {
                return;
            }
        }
        // Lo que preparó otra llamada, si es esta la que lo entrega.
        let t = Sesiones::nueva();
        let id = abrir(&t);
        assert_eq!(t.con_y_termina(id, |s| usar(s, 100_000)), Ok(2));
        let entrega = |s: &mut Sesion| {
            let n = s.borrador();
            s.entregar(n)?;
            Err::<(), _>(Codigo::SinMemoria)
        };
        assert_eq!(t.con_y_termina(id, entrega), Err(Codigo::SinMemoria));
        assert_eq!(t.confirmar(id, 2), Err(Codigo::CambioMientras));
        assert!(cambiar(&t, id).is_ok());
        // Al crear o importar no había nada antes: se acaba.
        for guardando in [false, true] {
            let t = Sesiones::nueva();
            let id = meter(&t, sin_confirmar());
            if guardando {
                t.bloquear(id, true);
            }
            assert_eq!(t.con_y_termina(id, entrega), Err(Codigo::SinMemoria));
            assert_eq!(
                (clave(&t, id), marca(&t, id)),
                (None, Some(Marca::Bloqueada))
            );
            assert_eq!(t.confirmar(id, 1), Err(Codigo::Bloqueada));
        }
    }

    /// Mientras Kotlin escribe lo entregado, que falle otra llamada no lo descarta.
    #[test]
    fn un_fallo_no_toca_lo_ya_entregado() {
        let t = Sesiones::nueva();
        let id = abrir(&t);
        let (n, _) = cambiar(&t, id).expect("cambia");
        assert_eq!(cambiar(&t, id).err(), Some(Codigo::CambioMientras));
        let otra_vez = t.con_y_termina(id, |s| s.entregar(n));
        assert_eq!(otra_vez, Err(Codigo::ArgumentoInvalido));
        let falla = t.con_y_termina(id, |_| Err::<(), _>(Codigo::NoCabe));
        assert_eq!(falla, Err(Codigo::NoCabe));
        assert_eq!(t.con_y_termina(id, |s| Ok(s.borrador())), Ok(n));
        assert_eq!(t.confirmar(id, n), Ok(()));
        assert_eq!(t.con(id, |s| Ok(s.revision())), Ok(6));
    }

    #[test]
    fn lo_descartado_no_se_confirma() {
        let (mientras, bloqueada) = (Err(Codigo::CambioMientras), Err(Codigo::Bloqueada));
        // Descartado sin bloquear, y bloqueada después, de las dos formas.
        for (guardando, espera) in [
            (None, mientras),
            (Some(false), bloqueada),
            (Some(true), bloqueada),
        ] {
            let t = Sesiones::nueva();
            let id = abrir(&t);
            let (n, _) = cambiar(&t, id).expect("cambia");
            t.descartar(id, n);
            if let Some(g) = guardando {
                t.bloquear(id, g);
            }
            assert_eq!(t.confirmar(id, n), espera, "{guardando:?}");
        }
        // Bloqueada antes de descartarlo: con la sesión en su sitio, y ya borrada al entregar.
        for antes in [false, true] {
            let t = Sesiones::nueva();
            let id = abrir(&t);
            if antes {
                t.bloquear(id, true);
            }
            let (n, _) = cambiar(&t, id).expect("cambia");
            t.bloquear(id, false);
            assert_eq!(t.confirmar(id, n), Ok(()));
            t.descartar(id, n);
            assert_eq!(t.confirmar(id, n), bloqueada, "{antes}");
        }
    }

    /// La marca es una para esta tabla y las de [`crate::manejador`]: dos hilos no pueden esperarse uno a otro.
    #[test]
    fn un_turno_por_hilo_entre_tablas() {
        sin_bloqueo(|| {
            let (t, otras) = (Sesiones::nueva(), Tabla::nueva());
            let id = abrir(&t);
            let otra = otras.meter(1u8).expect("cabe");
            let r = t.con(id, |_| {
                assert_eq!(otras.con(otra, |v| Ok(*v)), Err(Codigo::Interno));
                Ok(())
            });
            assert_eq!(r, Ok(()));
            let r = otras.con(otra, |_| {
                assert_eq!(lee(&t, id), Err(Codigo::Interno));
                assert_eq!(cambiar(&t, id).err(), Some(Codigo::Interno));
                assert_eq!(t.confirmar(id, 1), Err(Codigo::Interno));
                // Meter sí: es lo que hace quien crea una identidad.
                t.soltar(id);
                assert_eq!(marca(&t, id), None, "nadie la tenía");
                Ok(abrir(&t))
            });
            let id = r.expect("entra");
            // Ya fuera, los dos valen.
            assert_eq!(otras.con(otra, |v| Ok(*v)), Ok(1));
            assert_eq!(lee(&t, id), Ok(()));
        });
    }

    /// Leer no puede preparar ni entregar: lo impide el tipo.
    #[test]
    fn leer_no_cambia_la_sesion() {
        fn leen<R>(t: &Sesiones, id: i64, f: impl Fn(&Sesion) -> Result<R, Codigo>) -> [bool; 2] {
            [t.con(id, &f).is_ok(), t.con_adjuntos(id, &f).is_ok()]
        }
        let t = Sesiones::nueva();
        let id = abrir(&t);
        assert_eq!(leen(&t, id, |s| Ok(s.revision())), [true; 2]);
    }

    /// Los que esperaban el turno se enteran todos de que ya no lo van a tener, termine como termine quien lo tenía.
    #[test]
    fn quien_espera_el_turno_se_entera() {
        type Termina = fn(&Sesiones, Turno<'_>, i64);
        let maneras: [(&str, Termina); 3] = [
            ("la sesión vuelve", |t, mut turno, id| {
                // Lo que hace `bloquear` con la sesión en su sitio.
                t.bloquear(id, false);
                turno.sesion[0].borrar_clave();
                turno.terminar(|_| true);
            }),
            ("la sesión se borra", |t, mut turno, id| {
                t.bloquear(id, false);
                turno.terminar(|_| false);
            }),
            ("el sitio queda libre", |t, turno, _| t.quitar(turno)),
        ];
        for (cual, termina) in maneras {
            sin_bloqueo(move || {
                let t = Sesiones::nueva();
                let id = abrir(&t);
                let turno = {
                    let mut sitios = t.tomar();
                    let i = sitios.busca(id).expect("está");
                    t.usar(&mut sitios, i)
                };
                scope(|h| {
                    let esperan = [
                        h.spawn(|| lee(&t, id)),
                        h.spawn(|| cambiar(&t, id).map(drop)),
                        h.spawn(|| t.confirmar(id, 2)),
                        h.spawn(|| t.con_adjuntos(id, |_| Ok(()))),
                    ];
                    let descarta = h.spawn(|| t.descartar(id, 2));
                    // Para que lleguen a esperar; si alguno no llega, sale igual.
                    std::thread::sleep(Duration::from_millis(100));
                    termina(&t, turno, id);
                    for e in esperan {
                        assert_eq!(e.join().expect("acaba"), Err(Codigo::Bloqueada), "{cual}");
                    }
                    descarta.join().expect("acaba");
                });
                assert_ne!(clave(&t, id), Some(false), "{cual}");
            });
        }
    }

    /// Lo mismo, si llega `soltar` mientras otros esperan: espera también, y al volver no queda nada.
    #[test]
    fn soltar_con_otros_esperando() {
        sin_bloqueo(|| {
            let t = Sesiones::nueva();
            let id = abrir(&t);
            let (dentro, ya) = channel();
            let (sal, puede) = channel::<()>();
            scope(|h| {
                let en = &t;
                let tiene = h.spawn(move || {
                    en.con(id, |_| {
                        dentro.send(()).expect("espera");
                        puede.recv().expect("avisa");
                        Ok(())
                    })
                });
                ya.recv().expect("entra");
                let espera = h.spawn(|| lee(&t, id));
                let sueltan = [0; 2].map(|_| {
                    h.spawn(|| {
                        t.soltar(id);
                        marca(&t, id)
                    })
                });
                while marca(&t, id) != Some(Marca::Bloqueada) {
                    yield_now();
                }
                std::thread::sleep(Duration::from_millis(50));
                assert!(sueltan.iter().all(|s| !s.is_finished()));
                sal.send(()).expect("sale");
                for s in sueltan {
                    assert_eq!(s.join().expect("acaba"), None);
                }
                for r in [tiene, espera] {
                    assert_eq!(r.join().expect("acaba"), Err(Codigo::Bloqueada));
                }
            });
        });
    }

    /// En cualquier orden, lo descartado no se confirma y la sesión no se queda a medias.
    #[test]
    fn descartar_a_la_vez_que_bloquear() {
        sin_bloqueo(|| {
            for i in 0..if cfg!(miri) { 4 } else { 400 } {
                let t = Sesiones::nueva();
                let id = abrir(&t);
                let (n, _) = cambiar(&t, id).expect("cambia");
                let guardando = i % 2 == 0;
                let empieza = Barrier::new(2);
                scope(|h| {
                    h.spawn(|| {
                        empieza.wait();
                        t.bloquear(id, guardando);
                    });
                    empieza.wait();
                    t.descartar(id, n);
                });
                assert_eq!(t.confirmar(id, n), Err(Codigo::Bloqueada));
                // Si se descarta antes, no había nada entregado: con un guardado en curso, espera.
                let cerrando = marca(&t, id) == Some(Marca::Cerrando);
                assert!(!cerrando || guardando);
                assert_eq!(clave(&t, id) == Some(false), cerrando);
                t.bloquear(id, false);
                assert_ne!(clave(&t, id), Some(false));
                assert!(t.reservar_numero().is_ok());
                assert_eq!(marca(&t, id), None, "la suelta la siguiente");
            }
        });
    }

    #[test]
    fn una_bloqueada_no_ocupa_sitio() {
        let t = Sesiones::nueva();
        let no = Err(Codigo::ArgumentoInvalido);
        let mut abiertas = [abrir(&t), abrir(&t)];
        let habia = sin_borrar();
        for i in 0..if cfg!(miri) { 2 } else { 3 * SITIOS } {
            assert_eq!(t.reservar_numero(), no, "una tercera");
            t.bloquear(abiertas[i % 2], false);
            abiertas[i % 2] = abrir(&t);
            assert_eq!(sin_borrar(), habia, "la bloqueada se ha borrado entera");
        }
        // Cuentan las que guardan y los números reservados; los reservados y bloqueados los suelta quien los reservó.
        t.bloquear(abiertas[0], true);
        assert_eq!(t.reservar_numero(), no);
        t.soltar(abiertas[0]);
        let reservado = t.reservar_numero().expect("hay sitio");
        assert_eq!(t.reservar_numero(), no);
        t.soltar(abiertas[1]);
        t.bloquear(reservado, false);
        for _ in 1..SITIOS {
            let otro = t.reservar_numero().expect("hay sitio");
            t.bloquear(otro, false);
        }
        assert_eq!(t.reservar_numero(), no);
        assert_eq!(marca(&t, reservado), Some(Marca::Bloqueada));
        t.soltar(reservado);
        assert!(t.reservar_numero().is_ok());
    }

    #[test]
    fn tras_bloquear_solo_pasa_el_guardado_en_curso() {
        let t = Sesiones::nueva();
        let id = abrir(&t);
        t.bloquear(id, true);
        let no = Some(Codigo::Bloqueada);
        assert_eq!(lee(&t, id).err(), no);
        assert_eq!(t.sigue(id).err(), no);
        assert_eq!(t.con_adjuntos(id, |s| Ok(s.adjuntos().count())).err(), no);
        // Lo que no entrega bytes la deja como está: puede volver a tomar el turno.
        assert_eq!(t.con_y_termina(id, |s| Ok(s.revision())), Ok(5));
        assert_eq!(
            t.con_y_termina(id, |_| Err::<(), _>(Codigo::NoCabe)),
            Err(Codigo::NoCabe)
        );
        assert_eq!(clave(&t, id), Some(false));
        let (n, _) = cambiar(&t, id).expect("pasa");
        assert_eq!(clave(&t, id), None);
        assert_eq!(cambiar(&t, id).err(), no);
        assert_eq!(t.confirmar(id, n + 1).err(), no);
        assert_eq!(t.confirmar(id, n), Ok(()));
        // Si no hay nada confirmado, los adjuntos sí (R5).
        let id = meter(&t, sin_confirmar());
        t.bloquear(id, true);
        assert_eq!(t.con_adjuntos(id, |s| Ok(s.adjuntos().count())), Ok(0));
        let r = t.con_adjuntos(id, |_| {
            t.bloquear(id, false);
            Ok(())
        });
        assert_eq!((r.err(), clave(&t, id)), (no, None));
        // Y si se bloquea mientras se leen los de una confirmada, no salen.
        let id = abrir(&t);
        let r = t.con_adjuntos(id, |_| {
            t.bloquear(id, true);
            Ok(())
        });
        assert_eq!((r.err(), clave(&t, id)), (no, Some(false)));
    }

    #[test]
    fn la_clave_cae_al_entregar() {
        let t = Sesiones::nueva();
        let habia = sin_borrar();
        let id = abrir(&t);
        t.bloquear(id, true);
        assert_eq!(clave(&t, id), Some(false), "la necesita para sellar");
        let (n, bytes) = cambiar(&t, id).expect("pasa");
        assert_eq!(clave(&t, id), None);
        assert_eq!(sin_borrar().wrapping_sub(habia), bytes.capacity());
        assert_eq!(marca(&t, id), Some(Marca::Cerrando));
        assert_eq!(t.confirmar(id, n), Ok(()));
        // También si el bloqueo llega mientras los prepara.
        let t = Sesiones::nueva();
        let id = abrir(&t);
        let r = t.con_y_termina(id, |s| {
            let n = usar(s, 100_000)?;
            t.bloquear(id, true);
            s.entregar(n)?;
            Ok(n)
        });
        assert_eq!(clave(&t, id), None);
        assert_eq!(t.confirmar(id, r.expect("salen")), Ok(()));
    }

    #[test]
    fn bloquear_con_los_bytes_entregados() {
        for guardando in [true, false] {
            let t = Sesiones::nueva();
            let id = abrir(&t);
            let (n, _) = cambiar(&t, id).expect("cambia");
            t.bloquear(id, guardando);
            assert_eq!(marca(&t, id), Some(Marca::Bloqueada));
            assert_eq!(clave(&t, id), Some(true), "ahí mismo");
            assert_eq!(t.confirmar(id, n + 1), Err(Codigo::Bloqueada));
            assert_eq!((t.confirmar(id, n), t.confirmar(id, n)), (Ok(()), Ok(())));
        }
        // Después de confirmar ya no hay nada en curso, pero lo que se diga con `guardando` se respeta.
        let t = Sesiones::nueva();
        let id = abrir(&t);
        let (n, _) = cambiar(&t, id).expect("cambia");
        assert_eq!(t.confirmar(id, n), Ok(()));
        t.bloquear(id, true);
        assert_eq!(marca(&t, id), Some(Marca::Cerrando));
    }

    /// Solo cuenta lo que ha entregado esa llamada, y solo si ha salido.
    #[test]
    fn lo_que_no_sale_no_se_ha_entregado() {
        let t = Sesiones::nueva();
        let id = abrir(&t);
        let r = t.con_y_termina(id, |s| {
            let n = usar(s, 100_000)?;
            s.entregar(n)?;
            Err::<(), _>(Codigo::SinMemoria)
        });
        assert_eq!(r, Err(Codigo::SinMemoria));
        t.bloquear(id, true);
        assert_eq!(marca(&t, id), Some(Marca::Cerrando), "falta el guardado");
        t.descartar(id, 2);
        // Lo de una llamada de antes no borra la sesión en otra que no entrega nada.
        let id = abrir(&t);
        let (n, _) = cambiar(&t, id).expect("cambia");
        assert_eq!(t.confirmar(id, n), Ok(()));
        t.bloquear(id, true);
        assert_eq!(t.con_y_termina(id, |_| Ok(())), Ok(()));
        assert_eq!(clave(&t, id), Some(false));
    }

    #[test]
    fn dos_bloqueos_seguidos() {
        for (primero, segundo, queda) in [
            (true, false, Marca::Bloqueada),
            (false, true, Marca::Bloqueada),
            (false, false, Marca::Bloqueada),
            (true, true, Marca::Cerrando),
        ] {
            let t = Sesiones::nueva();
            let id = abrir(&t);
            t.bloquear(id, primero);
            t.bloquear(id, segundo);
            assert_eq!(marca(&t, id), Some(queda));
            assert_eq!(clave(&t, id), Some(queda == Marca::Bloqueada));
            assert_eq!(cambiar(&t, id).is_ok(), queda == Marca::Cerrando);
        }
    }

    /// Con una guardando y su guardado parado, se abre otra: el guardado acaba bien.
    #[test]
    fn abrir_no_suelta_la_que_guarda() {
        sin_bloqueo(|| {
            let t = Sesiones::nueva();
            let id = abrir(&t);
            let (dentro, ya) = channel();
            let (sal, puede) = channel::<()>();
            scope(|h| {
                let en = &t;
                let guarda = h.spawn(move || {
                    en.con_y_termina(id, |s| {
                        dentro.send(()).expect("espera");
                        puede.recv().expect("avisa");
                        let n = usar(s, 100_000)?;
                        Ok((n, s.entregar(n)?))
                    })
                });
                ya.recv().expect("entra");
                t.bloquear(id, true);
                let otra = abrir(&t);
                assert_eq!(lee(&t, otra), Ok(()));
                sal.send(()).expect("sale");
                let (n, _) = guarda.join().expect("acaba").expect("sale bien");
                assert_eq!(clave(&t, id), None);
                assert_eq!(t.confirmar(id, n), Ok(()));
                assert_eq!(lee(&t, otra), Ok(()));
            });
        });
    }

    #[test]
    fn abrir_otra_no_pierde_lo_entregado() {
        let t = Sesiones::nueva();
        let id = abrir(&t);
        let (n, _) = cambiar(&t, id).expect("cambia");
        t.bloquear(id, false);
        let otras = [abrir(&t), abrir(&t)];
        assert_eq!(t.confirmar(id, n), Ok(()));
        // Ya no falta nada: la siguiente la suelta.
        t.bloquear(otras[0], false);
        abrir(&t);
        assert_eq!(marca(&t, id), None);
        // Descartarlo es lo mismo.
        t.bloquear(otras[1], false);
        let id = abrir(&t);
        let (n, _) = cambiar(&t, id).expect("cambia");
        t.bloquear(id, false);
        t.descartar(id, n);
        abrir(&t);
        assert_eq!(marca(&t, id), None);
    }

    /// Descartar lo que se creaba, o confirmar otra maestra, la acaba: queda bloqueada y sin clave.
    #[test]
    fn la_que_acaba_se_borra() {
        let t = Sesiones::nueva();
        let habia = sin_borrar();
        let id = meter(&t, sin_confirmar());
        t.descartar(id, 7);
        assert_eq!(clave(&t, id), Some(false), "con otro número, nada");
        t.descartar(id, 1);
        assert_eq!(
            (clave(&t, id), marca(&t, id)),
            (None, Some(Marca::Bloqueada))
        );
        assert_eq!(sin_borrar(), habia);
        let id = abrir(&t);
        assert!(otra_maestra(&t, id).is_ok());
        assert_eq!(clave(&t, id), Some(false));
        assert_eq!(t.confirmar(id, 2), Ok(()));
        assert_eq!(
            (clave(&t, id), marca(&t, id)),
            (None, Some(Marca::Bloqueada))
        );
    }

    /// Un guardado y un bloqueo a la vez, en cualquier orden: o no salen los bytes, o confirmarlos va bien.
    #[test]
    fn confirmar_lo_entregado_nunca_da_bloqueada() {
        sin_bloqueo(|| {
            for i in 0..if cfg!(miri) { 4 } else { 400 } {
                let t = Sesiones::nueva();
                let id = abrir(&t);
                let empieza = AtomicBool::new(false);
                scope(|h| {
                    h.spawn(|| {
                        while !empieza.load(Ordering::Acquire) {
                            yield_now();
                        }
                        t.bloquear(id, i % 2 == 0);
                        t.bloquear(id, false);
                        if i % 4 == 3 {
                            t.soltar(id);
                        }
                    });
                    empieza.store(true, Ordering::Release);
                    match cambiar(&t, id) {
                        Ok((n, _)) if i % 4 != 3 => assert_eq!(t.confirmar(id, n), Ok(())),
                        Ok(_) => {}
                        Err(e) => assert_eq!(e, Codigo::Bloqueada),
                    }
                });
                assert_ne!(clave(&t, id), Some(false));
                t.soltar(id);
                assert_eq!(marca(&t, id), None);
            }
        });
    }

    /// Muchos hilos sobre dos sesiones: cada uno ve la suya entera, y ninguno se queda esperando.
    #[test]
    fn los_turnos_se_reparten() {
        sin_bloqueo(|| {
            let t = Sesiones::nueva();
            let ids = [abrir(&t), abrir(&t)];
            let vueltas = if cfg!(miri) { 2 } else { 200 };
            scope(|h| {
                for i in 0..4 {
                    let (t, id) = (&t, ids[i % 2]);
                    h.spawn(move || {
                        for _ in 0..vueltas {
                            assert_eq!(t.con(id, |s| Ok(json(s))), Ok(datos()));
                        }
                    });
                }
            });
        });
    }
}

#[cfg(test)]
mod al_azar;
