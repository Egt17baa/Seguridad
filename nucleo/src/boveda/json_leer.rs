// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El lector del JSON de la bóveda (D3-2): propio, y solo para estos tipos. Acepta y rechaza lo mismo que la 2.1.2, que es
//! menos estricta que el estándar; `JsonBovedaDiferencialTest` y `CaracterizacionTest.bovedaJson` dicen qué.
//!
//! Va por los bytes, sin pasarlos antes a texto: todo lo que tiene significado en JSON es ASCII, y un byte ASCII nunca es
//! parte de otro carácter, tampoco en un UTF-8 malo. Solo se decodifica lo que se guarda, en [`Cadena::unidades`].
//!
//! Sin recursión: lo que se salta lleva una pila de un byte por nivel, y las entradas dentro de versiones de otras, la de
//! [`Marco`].

use core::str::{EncodeUtf16, Utf8Chunks};

use zeroize::Zeroizing;

use super::modelo::{
    Adjunto, Archivo, Campo, Carpeta, ClaseCampo, Color, ContrasenaAntigua, Datos, Entrada, Ficha,
    Filtro, FormatoNotas, Hueco, Orden, Organizacion, Tipo, Totp, VERSION, Version, Vista,
};
use super::poner;
use super::texto::Texto;
use crate::error::Codigo;
use crate::formato::base64::{leer_de_siempre, leer_por_grupos};
use crate::prim::reservar;

/// Lo que da el lector ante un JSON que no se lee. [`leer_archivo`] lo cambia por el suyo.
const MAL: Codigo = Codigo::Danado;

/// Cuántos `{` y `[` pueden estar abiertos a la vez en unos datos (`JSON_MAX_DEPTH`).
pub(super) const PROFUNDIDAD: usize = 16;

/// Lo menos que ocupa una entrada que se lee: `{"id":"""type":"NOTE""title":"""createdAt":1"updatedAt":1}`.
pub(super) const MINIMO_ENTRADA: usize = 58;

/// Y una versión: `{"savedAt":1"entry":…}`.
pub(super) const MINIMO_VERSION: usize = MINIMO_ENTRADA + 21;

/// Lo que se reserva mientras se lee, y no es de los datos: la pila de [`Marco`] al pasar de 4 a 8, y la de lo que se salta.
pub(super) const MARCOS: usize = 12 * size_of::<Marco>() + 2 * PROFUNDIDAD;

/// Un poco más de lo que mide el nombre más largo de un campo o de un valor de enumerado (19).
const NOMBRE: usize = 24;

/// Lee el archivo de la bóveda (`VaultCrypto.decodeFile`). No mira si el formato y la versión se conocen, si el coste vale ni si
/// el Base64 está bien. No tiene tope de profundidad. Si el JSON no se lee, da [`Codigo::FormatoNoCompatible`].
pub(crate) fn leer_archivo(archivo: &[u8]) -> Result<Archivo<'_>, Codigo> {
    let mut l = Lector::nuevo(archivo);
    l.archivo()
        .and_then(|a| l.fin().map(|()| a))
        .map_err(|e| match e {
            MAL => Codigo::FormatoNoCompatible,
            e => e,
        })
}

/// El Base64 de cada campo. Uno malo es [`Codigo::Autenticacion`], como en la 2.1.2: no se distingue de lo que no se abre (R73).
impl Archivo<'_> {
    pub(crate) fn sal(&self) -> Result<Vec<u8>, Codigo> {
        Ok(sin_borrar(de_utf8(&self.sal_texto)?))
    }

    /// La clave envuelta. Se abre en su sitio, y por eso va en el tipo que se borra; los datos, igual.
    pub(crate) fn envuelta(&self) -> Result<Zeroizing<Vec<u8>>, Codigo> {
        de_utf8(&self.envuelta_texto)
    }

    pub(crate) fn datos(&self) -> Result<Zeroizing<Vec<u8>>, Codigo> {
        if let Some(llano) = self.datos_llanos() {
            de_utf8(llano)
        } else {
            let c = &self.datos_texto;
            base64(c.unidades(), c.unidades().count())
        }
    }

    /// El texto de los datos, si es todo ASCII y sin escapes.
    pub(crate) fn datos_llanos(&self) -> Option<&[u8]> {
        self.datos_texto.llana.then_some(self.datos_texto.crudo)
    }
}

/// Lee los datos en claro de una bóveda de esa `version` (`VaultCrypto.read`, sin descifrar). Todo lo que no se lee es
/// [`Codigo::Danado`], también lo que pasa de [`PROFUNDIDAD`], que se mira antes de construir nada.
///
/// Las versiones del historial salen sin historial ni adjuntos, aunque los traigan (`withPlainVersions`).
pub(crate) fn leer_datos(json: &[u8], version: i32) -> Result<Datos, Codigo> {
    if !anida_hasta(json, PROFUNDIDAD) {
        return Err(MAL);
    }
    let mut l = Lector::nuevo(json);
    let mut almacen = Vec::new();
    let mut organizacion = Organizacion::vacia();
    if version == VERSION {
        l.boveda(&mut almacen, &mut organizacion)?;
    } else {
        almacen = l.entradas()?;
    }
    l.fin()?;
    let cuantas = u32::try_from(almacen.len()).map_err(|_| Codigo::SinMemoria)?;
    let mut orden = Vec::new();
    reservar(&mut orden, almacen.len())?;
    orden.extend(0..cuantas);
    Ok(Datos {
        almacen,
        orden,
        organizacion,
    })
}

/// Si nunca hay más de `tope` `{` y `[` abiertos fuera de los textos (`jsonNestingWithin`). No mira nada más.
pub(super) fn anida_hasta(json: &[u8], tope: usize) -> bool {
    // Los cierres de más restan, como en Kotlin: eso no es JSON y lo dice el lector.
    let mut abiertos = 0isize;
    let mut bytes = json.iter();
    while let Some(b) = bytes.next() {
        match b {
            b'"' => {
                while let Some(b) = bytes.next() {
                    match b {
                        b'\\' => _ = bytes.next(),
                        b'"' => break,
                        _ => {}
                    }
                }
            }
            b'{' | b'[' => {
                abiertos += 1;
                if abiertos > tope.cast_signed() {
                    return false;
                }
            }
            b'}' | b']' => abiertos -= 1,
            _ => {}
        }
    }
    true
}

/// Cuántos elementos tiene la lista que empieza en `json`, para reservarla justa antes de leerla: los de las entradas y las
/// versiones son grandes, y una que crece reserva el triple (R73). Se cuenta con [`Lector::salta`], que acepta todo lo que se lee;
/// si algo no se salta, tampoco se lee, y no hacen falta más. Con elementos que ocupan menos de `minimo` bytes, que no se leen,
/// nunca da más de los que caben.
pub(super) fn cuantos(json: &[u8], minimo: usize) -> Result<usize, Codigo> {
    let mut l = Lector::nuevo(json);
    let mut n = 0;
    let mut cuenta = || {
        l.abre(b'[')?;
        let mut primero = true;
        while l.otro(&mut primero, b']')? {
            l.salta()?;
            n += 1;
        }
        Ok(())
    };
    match cuenta() {
        Ok(()) | Err(MAL) => Ok(n.min(json.len() / minimo)),
        Err(e) => Err(e),
    }
}

/// [`leer_de_siempre`]. Un texto malo es [`Codigo::Autenticacion`].
fn base64(
    unidades: impl Iterator<Item = u16>,
    cuantas: usize,
) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let mut v = Zeroizing::new(Vec::new());
    leer_de_siempre(unidades, cuantas, &mut v).map_err(sin_distinguir)?;
    Ok(v)
}

/// Lo que dice un Base64 que va a la vista en el archivo, en UTF-8 ([`Archivo::sal`]).
pub(super) fn base64_del_archivo(texto: &[u8]) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    de_utf8(texto)
}

/// [`base64`] de un texto en UTF-8, por grupos. Lo que no es ASCII no es Base64, así que basta con ir por los bytes.
fn de_utf8(texto: &[u8]) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let mut v = Zeroizing::new(Vec::new());
    leer_por_grupos(texto, &mut v).map_err(sin_distinguir)?;
    Ok(v)
}

/// Un Base64 malo no se distingue de lo que no se abre (R73).
fn sin_distinguir(e: Codigo) -> Codigo {
    match e {
        Codigo::Danado => Codigo::Autenticacion,
        e => e,
    }
}

/// Un texto que está a la vista en el archivo, en UTF-8.
fn plano(c: &Cadena<'_>) -> Result<Vec<u8>, Codigo> {
    Ok(sin_borrar(c.texto()?.utf8()?))
}

/// Saca de su `Zeroizing` algo que no es secreto, sin copiarlo.
fn sin_borrar(mut v: Zeroizing<Vec<u8>>) -> Vec<u8> {
    core::mem::take(&mut *v)
}

/// Un texto del JSON, sin las comillas y sin decodificar. Sus escapes ya están comprobados.
#[derive(Clone, Copy)]
pub(super) struct Cadena<'a> {
    crudo: &'a [u8],
    /// Todo ASCII y sin escapes: cada byte es una unidad.
    llana: bool,
}

impl<'a> Cadena<'a> {
    /// Sus unidades UTF-16. Un `\u` da la suya, aunque sea un sustituto suelto, y el UTF-8 malo, un U+FFFD por cada trozo,
    /// con los trozos de `utf8_chunks` (R69-7: los sustitutos codificados en UTF-8 dan tres, como en Android).
    fn unidades(&self) -> Unidades<'a> {
        Unidades {
            resto: self.crudo,
            trozos: [].utf8_chunks(),
            bueno: "".encode_utf16(),
            malo: false,
        }
    }

    fn texto(&self) -> Result<Texto, Codigo> {
        if self.llana {
            Texto::de(self.crudo.iter().copied().map(u16::from))
        } else {
            Texto::de(self.unidades())
        }
    }

    /// El texto, si es ASCII y no pasa de [`NOMBRE`]; si no, uno vacío, que no es el nombre de nada.
    fn nombre<'b>(&self, sitio: &'b mut [u8; NOMBRE]) -> &'b str {
        let mut n = 0;
        for u in self.unidades() {
            let (Some(donde), Ok(b @ 0..0x80)) = (sitio.get_mut(n), u8::try_from(u)) else {
                return "";
            };
            *donde = b;
            n += 1;
        }
        str::from_utf8(&sitio[..n]).unwrap_or_default()
    }
}

/// Las unidades de una [`Cadena`].
#[derive(Clone)]
struct Unidades<'a> {
    /// Desde el siguiente escape, o vacío.
    resto: &'a [u8],
    /// Lo que queda antes de `resto`.
    trozos: Utf8Chunks<'a>,
    /// Lo que queda del trozo de ahora, y si acaba en unos bytes que no son UTF-8.
    bueno: EncodeUtf16<'a>,
    malo: bool,
}

impl Iterator for Unidades<'_> {
    type Item = u16;

    fn next(&mut self) -> Option<u16> {
        loop {
            if let Some(u) = self.bueno.next() {
                return Some(u);
            }
            if core::mem::take(&mut self.malo) {
                return Some(0xFFFD);
            }
            if let Some(trozo) = self.trozos.next() {
                self.bueno = trozo.valid().encode_utf16();
                self.malo = !trozo.invalid().is_empty();
                continue;
            }
            match *self.resto {
                [] | [b'\\'] => return None,
                [b'\\', b'u', a, b, c, d, ref resto @ ..] => {
                    self.resto = resto;
                    return Some(
                        [a, b, c, d]
                            .into_iter()
                            .fold(0, |n, c| (n << 4) | u16::from(hex(c).unwrap_or_default())),
                    );
                }
                [b'\\', c, ref resto @ ..] => {
                    self.resto = resto;
                    return Some(u16::from(escape(c).unwrap_or(c)));
                }
                _ => {
                    let hasta = self.resto.iter().position(|&b| b == b'\\');
                    let (llano, resto) = self.resto.split_at(hasta.unwrap_or(self.resto.len()));
                    self.trozos = llano.utf8_chunks();
                    self.resto = resto;
                }
            }
        }
    }
}

fn hex(c: u8) -> Option<u8> {
    match c {
        b'0'..=b'9' => Some(c - b'0'),
        b'a'..=b'f' => Some(c - b'a' + 10),
        b'A'..=b'F' => Some(c - b'A' + 10),
        _ => None,
    }
}

/// Lo que dice un escape de una letra.
fn escape(c: u8) -> Option<u8> {
    Some(match c {
        b'"' | b'\\' | b'/' => c,
        b'b' => 0x08,
        b'f' => 0x0C,
        b'n' => b'\n',
        b'r' => b'\r',
        b't' => b'\t',
        _ => return None,
    })
}

/// Si `b` puede ir en un valor sin comillas. No son los signos del JSON, los espacios ni los demás controles.
fn suelto(b: u8) -> bool {
    !matches!(
        b,
        0..=0x20 | b'"' | b',' | b':' | b'[' | b'\\' | b']' | b'{' | b'}'
    )
}

struct Lector<'a> {
    bytes: &'a [u8],
    /// Lo leído. Nunca pasa de `bytes.len()`.
    en: usize,
}

/// Lo que es igual para cualquier JSON.
impl<'a> Lector<'a> {
    fn nuevo(bytes: &'a [u8]) -> Self {
        Self { bytes, en: 0 }
    }

    fn resto(&self) -> &'a [u8] {
        &self.bytes[self.en..]
    }

    /// El siguiente byte que no es un espacio, sin pasarlo.
    fn mira(&mut self) -> Option<u8> {
        while let Some(&b) = self.bytes.get(self.en) {
            if !matches!(b, b' ' | b'\n' | b'\r' | b'\t') {
                return Some(b);
            }
            self.en += 1;
        }
        None
    }

    /// Pasa `b`, si es el siguiente.
    fn come(&mut self, b: u8) -> bool {
        let esta = self.mira() == Some(b);
        self.en += usize::from(esta);
        esta
    }

    fn pide(&mut self, b: u8) -> Result<(), Codigo> {
        if self.come(b) { Ok(()) } else { Err(MAL) }
    }

    /// Solo quedan espacios.
    fn fin(&mut self) -> Result<(), Codigo> {
        if self.mira().is_none() {
            Ok(())
        } else {
            Err(MAL)
        }
    }

    /// Un `{` o un `[`.
    fn abre(&mut self, b: u8) -> Result<(), Codigo> {
        self.pide(b)?;
        if self.mira() == Some(b',') {
            Err(MAL)
        } else {
            Ok(())
        }
    }

    /// Si empieza un valor.
    fn hay_valor(&mut self) -> bool {
        !matches!(self.mira(), None | Some(b',' | b':' | b']' | b'}'))
    }

    /// El siguiente miembro de un objeto, hasta sus dos puntos; `None` si se cierra. Entre dos miembros puede faltar la coma,
    /// como en la 2.1.2, pero no sobrar.
    fn miembro(&mut self) -> Result<Option<Cadena<'a>>, Codigo> {
        let coma = self.come(b',');
        if self.hay_valor() {
            let clave = self.cadena()?;
            self.pide(b':')?;
            return Ok(Some(clave));
        }
        if coma {
            return Err(MAL);
        }
        self.pide(b'}')?;
        Ok(None)
    }

    /// Si hay otro elemento antes de `cierre`, que pasa. Aquí la coma no puede faltar.
    fn otro(&mut self, primero: &mut bool, cierre: u8) -> Result<bool, Codigo> {
        let coma = self.come(b',');
        if !self.hay_valor() {
            return if coma {
                Err(MAL)
            } else {
                self.pide(cierre).map(|()| false)
            };
        }
        if core::mem::take(primero) || coma {
            Ok(true)
        } else {
            Err(MAL)
        }
    }

    /// Una lista, con `uno` para cada elemento.
    fn lista<T>(&mut self, uno: impl Fn(&mut Self) -> Result<T, Codigo>) -> Result<Vec<T>, Codigo> {
        self.lista_en(Vec::new(), uno)
    }

    /// Una lista, en `v`.
    fn lista_en<T>(
        &mut self,
        mut v: Vec<T>,
        uno: impl Fn(&mut Self) -> Result<T, Codigo>,
    ) -> Result<Vec<T>, Codigo> {
        self.abre(b'[')?;
        let mut primero = true;
        while self.otro(&mut primero, b']')? {
            poner(&mut v, uno(self)?)?;
        }
        Ok(v)
    }

    /// Un texto entre comillas, con los escapes comprobados. Admite controles sin escapar.
    fn cadena(&mut self) -> Result<Cadena<'a>, Codigo> {
        self.pide(b'"')?;
        let bytes = self.resto();
        let (mut i, mut llana) = (0, true);
        loop {
            i += match bytes.get(i..).unwrap_or_default() {
                [b'"', ..] => break,
                [b'\\', b'u', cuatro @ ..] => {
                    llana = false;
                    let cuatro = cuatro.first_chunk::<4>().ok_or(MAL)?;
                    if cuatro.iter().any(|&c| hex(c).is_none()) {
                        return Err(MAL);
                    }
                    6
                }
                [b'\\', c, ..] if escape(*c).is_some() => {
                    llana = false;
                    2
                }
                [] | [b'\\', ..] => return Err(MAL),
                [b, ..] => {
                    llana &= b.is_ascii();
                    1
                }
            };
        }
        self.en += i + 1;
        Ok(Cadena {
            crudo: &bytes[..i],
            llana,
        })
    }

    /// Pasa un `null`. Si trae algo pegado detrás, lo rechaza lo siguiente que se lea.
    fn nulo(&mut self) -> bool {
        self.mira();
        let esta = self.resto().starts_with(b"null");
        self.en += if esta { 4 } else { 0 };
        esta
    }

    /// `true` o `false`, con comillas o sin ellas y en mayúsculas o minúsculas.
    fn booleano(&mut self) -> Result<bool, Codigo> {
        let comillas = self.come(b'"');
        let empieza = |que: &[u8]| {
            let n = que.len();
            self.resto()
                .get(..n)
                .is_some_and(|b| b.eq_ignore_ascii_case(que))
        };
        let (valor, largo) = if empieza(b"true") {
            (true, 4)
        } else if empieza(b"false") {
            (false, 5)
        } else {
            return Err(MAL);
        };
        self.en += largo;
        self.cierra_comillas(comillas)?;
        Ok(valor)
    }

    /// Las de cierre, pegadas, si había de apertura.
    fn cierra_comillas(&mut self, habia: bool) -> Result<(), Codigo> {
        if habia {
            if self.resto().first() != Some(&b'"') {
                return Err(MAL);
            }
            self.en += 1;
        }
        Ok(())
    }

    /// Un entero, con comillas o sin ellas. Es el algoritmo de la 2.1.2, con sus vueltas de 64 bits: 2^64 + 5 es 5.
    fn entero(&mut self) -> Result<i64, Codigo> {
        let comillas = self.come(b'"');
        let desde = self.en;
        // Se acumula en negativo, que tiene uno más.
        let (mut v, mut exponente) = (0i64, 0i64);
        let mut negativo = false;
        // Con exponente, si es positivo. Cada signo lo cambia, vaya donde vaya.
        let mut positivo: Option<bool> = None;
        while let Some(&b) = self.bytes.get(self.en) {
            match (b, &mut positivo) {
                (b'e' | b'E', None) if self.en > desde => positivo = Some(true),
                (b'-', None) if self.en == desde => negativo = true,
                (b'-', Some(p)) => *p = false,
                (b'+', Some(p)) => *p = true,
                (b'0'..=b'9', None) => {
                    v = v.wrapping_mul(10).wrapping_sub(i64::from(b - b'0'));
                    if v > 0 {
                        return Err(MAL);
                    }
                }
                (b'0'..=b'9', Some(_)) => {
                    exponente = exponente.wrapping_mul(10).wrapping_add(i64::from(b - b'0'));
                }
                _ if suelto(b) => return Err(MAL),
                _ => break,
            }
            self.en += 1;
        }
        if self.en - desde <= usize::from(negativo) {
            return Err(MAL);
        }
        self.cierra_comillas(comillas)?;
        if let Some(positivo) = positivo {
            let n = if positivo {
                exponente
            } else {
                exponente.saturating_neg()
            };
            v = por_potencia(v, n).ok_or(MAL)?;
        }
        if negativo {
            Ok(v)
        } else {
            v.checked_neg().ok_or(MAL)
        }
    }

    fn entero32(&mut self) -> Result<i32, Codigo> {
        i32::try_from(self.entero()?).map_err(|_| MAL)
    }

    /// Pasa un valor cualquiera, el de una clave que no se conoce. Como en la 2.1.2, dentro de una lista o de un objeto solo se
    /// miran los textos y que cada cierre sea el suyo.
    fn salta(&mut self) -> Result<(), Codigo> {
        match self.mira().ok_or(MAL)? {
            b'"' => return self.cadena().map(|_| ()),
            b'{' | b'[' => {}
            b => {
                let largo = self.resto().iter().take_while(|&&b| suelto(b)).count();
                self.en += largo;
                return if suelto(b) { Ok(()) } else { Err(MAL) };
            }
        }
        let mut cierres = Vec::new();
        loop {
            match self.mira().ok_or(MAL)? {
                b'"' => {
                    self.cadena()?;
                    continue;
                }
                b'{' => poner(&mut cierres, b'}')?,
                b'[' => poner(&mut cierres, b']')?,
                b @ (b'}' | b']') if cierres.pop() != Some(b) => return Err(MAL),
                _ => {}
            }
            self.en += 1;
            if cierres.is_empty() {
                return Ok(());
            }
        }
    }
}

/// `v`, que es negativo o 0, por 10 elevado a `n`, si da un entero de 64 bits. En coma flotante, como la 2.1.2: por eso
/// 9007199254740993e0 es 9007199254740992, y 300000e-5 no es un entero.
#[expect(
    clippy::cast_precision_loss,
    clippy::cast_possible_truncation,
    clippy::float_cmp,
    reason = "se quiere el mismo redondeo que en Kotlin, y `d` ya está entre -2^63 y 0"
)]
fn por_potencia(v: i64, n: i64) -> Option<i64> {
    /// De 10^-18 a 10^18: literales, que cada compilador redondea igual.
    const POTENCIAS: [f64; 37] = [
        1e-18, 1e-17, 1e-16, 1e-15, 1e-14, 1e-13, 1e-12, 1e-11, 1e-10, 1e-9, 1e-8, 1e-7, 1e-6,
        1e-5, 1e-4, 1e-3, 1e-2, 1e-1, 1e0, 1e1, 1e2, 1e3, 1e4, 1e5, 1e6, 1e7, 1e8, 1e9, 1e10, 1e11,
        1e12, 1e13, 1e14, 1e15, 1e16, 1e17, 1e18,
    ];
    if v == 0 {
        // Desde 10^309, que en coma flotante es infinito, 0 por él no es un número.
        return (n <= 308).then_some(0);
    }
    if n <= -324 {
        return Some(0); // 10^n ya es 0.
    }
    // De -323 a -19 no llega a 1, y desde 19 no cabe.
    let potencia = usize::try_from(n.checked_add(18)?)
        .ok()
        .and_then(|i| POTENCIAS.get(i))?;
    let d = v as f64 * potencia;
    (d >= i64::MIN as f64 && d.floor() == d).then_some(d as i64)
}

/// Los valores de los campos.
impl Lector<'_> {
    fn texto(&mut self) -> Result<Texto, Codigo> {
        self.cadena()?.texto()
    }

    /// Un campo que puede ser `null`.
    fn anulable<T>(
        &mut self,
        lee: impl FnOnce(&mut Self) -> Result<T, Codigo>,
    ) -> Result<Option<T>, Codigo> {
        if self.nulo() {
            Ok(None)
        } else {
            lee(self).map(Some)
        }
    }

    /// Un campo con valor por defecto y que no puede ser `null`: un `null` no lo toca. Con la clave repetida se queda, pues, lo
    /// que hubiera, como en la 2.1.2.
    fn con_defecto<T>(
        &mut self,
        campo: &mut T,
        lee: impl FnOnce(&mut Self) -> Result<T, Codigo>,
    ) -> Result<(), Codigo> {
        if !self.nulo() {
            *campo = lee(self)?;
        }
        Ok(())
    }

    /// [`Lector::con_defecto`] de un enumerado: un nombre que no se conoce tampoco lo toca.
    fn enumerado_con_defecto<T>(
        &mut self,
        campo: &mut T,
        de: fn(&str) -> Option<T>,
    ) -> Result<(), Codigo> {
        if !self.nulo()
            && let Some(valor) = de(self.cadena()?.nombre(&mut [0; NOMBRE]))
        {
            *campo = valor;
        }
        Ok(())
    }

    /// Un enumerado sin valor por defecto: tiene que conocerse.
    fn enumerado<T>(&mut self, de: fn(&str) -> Option<T>) -> Result<T, Codigo> {
        de(self.cadena()?.nombre(&mut [0; NOMBRE])).ok_or(MAL)
    }

    /// Un objeto: `campo` lee el valor de cada nombre que conoce y dice si lo conocía; los demás se saltan.
    fn objeto(
        &mut self,
        mut campo: impl FnMut(&mut Self, &str) -> Result<bool, Codigo>,
    ) -> Result<(), Codigo> {
        self.abre(b'{')?;
        while let Some(clave) = self.miembro()? {
            if !campo(self, clave.nombre(&mut [0; NOMBRE]))? {
                self.salta()?;
            }
        }
        Ok(())
    }
}

/// Cada tipo de la bóveda. Un campo obligatorio que falta es [`MAL`].
impl<'a> Lector<'a> {
    fn archivo(&mut self) -> Result<Archivo<'a>, Codigo> {
        let (mut formato, mut kdf, mut sal, mut envuelta, mut datos) =
            (None, None, None, None, None);
        let (mut version, mut revisada, mut revision) = (0, 0, 0);
        // No usa `objeto`: los textos son prestados del archivo. Solo se copian al final, uno de cada.
        self.abre(b'{')?;
        while let Some(clave) = self.miembro()? {
            match clave.nombre(&mut [0; NOMBRE]) {
                "format" => formato = Some(self.cadena()?),
                "version" => self.con_defecto(&mut version, Self::entero32)?,
                "kdf" => kdf = Some(self.kdf()?),
                "salt" => sal = Some(self.cadena()?),
                "wrappedKey" => envuelta = Some(self.cadena()?),
                "data" => datos = Some(self.cadena()?),
                "masterCheckedAt" => self.con_defecto(&mut revisada, Self::entero)?,
                "revision" => self.con_defecto(&mut revision, Self::entero)?,
                _ => self.salta()?,
            }
        }
        let (formato, sal, envuelta) = (formato.ok_or(MAL)?, sal.ok_or(MAL)?, envuelta.ok_or(MAL)?);
        Ok(Archivo {
            formato: plano(&formato)?,
            version,
            kdf: kdf.ok_or(MAL)?,
            sal_texto: plano(&sal)?,
            envuelta_texto: plano(&envuelta)?,
            datos_texto: datos.ok_or(MAL)?,
            revisada,
            revision,
        })
    }

    fn kdf(&mut self) -> Result<(i32, i32, i32), Codigo> {
        let (mut memoria, mut pasadas, mut carriles) = (None, None, None);
        self.objeto(|l, nombre| {
            match nombre {
                "memoryKiB" => memoria = Some(l.entero32()?),
                "iterations" => pasadas = Some(l.entero32()?),
                "parallelism" => carriles = Some(l.entero32()?),
                _ => return Ok(false),
            }
            Ok(true)
        })?;
        Ok((
            memoria.ok_or(MAL)?,
            pasadas.ok_or(MAL)?,
            carriles.ok_or(MAL)?,
        ))
    }

    fn boveda(&mut self, almacen: &mut Vec<Hueco>, o: &mut Organizacion) -> Result<(), Codigo> {
        self.objeto(|l, nombre| {
            match nombre {
                "entries" => l.con_defecto(almacen, Self::entradas)?,
                "folders" => l.con_defecto(&mut o.carpetas, |l| l.lista(Self::carpeta))?,
                "views" => l.con_defecto(&mut o.vistas, |l| l.lista(Self::vista))?,
                "tagColors" => l.con_defecto(&mut o.colores, Self::colores)?,
                "lastCheckedBackupAt" => l.con_defecto(&mut o.copia_comprobada, Self::entero)?,
                "lastUnlockAt" => l.con_defecto(&mut o.ultima_apertura, Self::entero)?,
                "trashPurgeSkipped" => l.con_defecto(&mut o.papelera_saltada, Self::booleano)?,
                "vaultTag" => l.con_defecto(&mut o.etiqueta, Self::texto)?,
                "templatesVersion" => l.con_defecto(&mut o.plantillas, Self::entero32)?,
                "name" => l.con_defecto(&mut o.nombre, Self::texto)?,
                _ => return Ok(false),
            }
            Ok(true)
        })
    }

    fn entradas(&mut self) -> Result<Vec<Hueco>, Codigo> {
        let mut v = Vec::new();
        reservar(&mut v, cuantos(self.resto(), MINIMO_ENTRADA)?)?;
        self.lista_en(v, |l| l.entrada().map(|e| Hueco(Some(e))))
    }

    fn carpeta(&mut self) -> Result<Carpeta, Codigo> {
        let (mut id, mut nombre_, mut madre, mut orden) = (None, None, None, 0);
        self.objeto(|l, nombre| {
            match nombre {
                "id" => id = Some(l.texto()?),
                "name" => nombre_ = Some(l.texto()?),
                "parentId" => madre = l.anulable(Self::texto)?,
                "order" => l.con_defecto(&mut orden, Self::entero32)?,
                _ => return Ok(false),
            }
            Ok(true)
        })?;
        Ok(Carpeta {
            id: id.ok_or(MAL)?,
            nombre: nombre_.ok_or(MAL)?,
            madre,
            orden,
        })
    }

    fn vista(&mut self) -> Result<Vista, Codigo> {
        let (mut id, mut nombre_, mut filtro) = (None, None, None);
        self.objeto(|l, nombre| {
            match nombre {
                "id" => id = Some(l.texto()?),
                "name" => nombre_ = Some(l.texto()?),
                "filter" => filtro = Some(l.filtro()?),
                _ => return Ok(false),
            }
            Ok(true)
        })?;
        Ok(Vista {
            id: id.ok_or(MAL)?,
            nombre: nombre_.ok_or(MAL)?,
            filtro: filtro.ok_or(MAL)?,
        })
    }

    fn filtro(&mut self) -> Result<Filtro, Codigo> {
        let mut f = Filtro::vacio();
        self.objeto(|l, nombre| {
            match nombre {
                "text" => l.con_defecto(&mut f.texto, Self::texto)?,
                "types" => l.con_defecto(&mut f.tipos, Self::tipos)?,
                "tags" => l.con_defecto(&mut f.etiquetas, Self::sin_repetir)?,
                "folderId" => f.carpeta = l.anulable(Self::texto)?,
                "includeSubfolders" => l.con_defecto(&mut f.subcarpetas, Self::booleano)?,
                "favorites" => l.con_defecto(&mut f.favoritas, Self::booleano)?,
                "weak" => l.con_defecto(&mut f.debiles, Self::booleano)?,
                "noTotp" => l.con_defecto(&mut f.sin_totp, Self::booleano)?,
                "expiringSoon" => l.con_defecto(&mut f.caducan, Self::booleano)?,
                "sort" => l.enumerado_con_defecto(&mut f.orden, Orden::de)?,
                _ => return Ok(false),
            }
            Ok(true)
        })?;
        Ok(f)
    }

    /// Un conjunto de tipos: cada uno, donde sale la primera vez.
    fn tipos(&mut self) -> Result<Vec<Tipo>, Codigo> {
        let mut v = Vec::new();
        self.abre(b'[')?;
        let mut primero = true;
        while self.otro(&mut primero, b']')? {
            let tipo = self.enumerado(Tipo::de)?;
            // Diez como mucho.
            if !v.contains(&tipo) {
                poner(&mut v, tipo)?;
            }
        }
        Ok(v)
    }

    /// Un conjunto de textos: cada uno, donde sale la primera vez.
    fn sin_repetir(&mut self) -> Result<Vec<Texto>, Codigo> {
        let mut v = self.lista(Self::texto)?;
        juntar_iguales(&mut v, |t| t, |_, _, _| {})?;
        Ok(v)
    }

    /// El mapa de colores: cada etiqueta, donde sale la primera vez y con su último color.
    fn colores(&mut self) -> Result<Vec<(Texto, Color)>, Codigo> {
        let mut v = Vec::new();
        self.abre(b'{')?;
        let mut primero = true;
        while self.otro(&mut primero, b'}')? {
            let etiqueta = self.texto()?;
            self.pide(b':')?;
            poner(&mut v, (etiqueta, self.enumerado(Color::de)?))?;
        }
        juntar_iguales(
            &mut v,
            |(t, _)| t,
            |v, queda, sobra| v[queda].1 = v[sobra].1,
        )?;
        Ok(v)
    }

    /// Una entrada, con las que haya dentro de su historial. Solo se guarda un nivel de versiones: los demás, y sus adjuntos,
    /// se leen, porque pueden estar mal, y se sueltan.
    fn entrada(&mut self) -> Result<Entrada, Codigo> {
        // Un marco por entrada abierta. Son cinco como mucho, por `PROFUNDIDAD`.
        let mut pila = Vec::new();
        self.abre(b'{')?;
        poner(&mut pila, Marco::nuevo())?;
        loop {
            let marco = pila.last_mut().ok_or(Codigo::Interno)?;
            match marco.paso(self)? {
                Paso::Sigue => {}
                Paso::Abre => poner(&mut pila, Marco::nuevo())?,
                Paso::Cierra => {
                    let entrada = pila.pop().ok_or(Codigo::Interno)?.acabar()?;
                    let Some(fuera) = pila.last_mut() else {
                        return Ok(entrada);
                    };
                    fuera.version = Some(entrada.ficha);
                }
            }
        }
    }

    fn totp(&mut self) -> Result<Totp, Codigo> {
        let mut secreto = None;
        let mut t = Totp {
            secreto: Texto::vacio(),
            emisor: Texto::vacio(),
            cuenta: Texto::vacio(),
            algoritmo: None,
            digitos: Totp::DIGITOS,
            periodo: Totp::PERIODO,
        };
        self.objeto(|l, nombre| {
            match nombre {
                "secret" => secreto = Some(l.texto()?),
                "issuer" => l.con_defecto(&mut t.emisor, Self::texto)?,
                "account" => l.con_defecto(&mut t.cuenta, Self::texto)?,
                "algorithm" => l.con_defecto(&mut t.algoritmo, |l| {
                    Ok(Some(l.texto()?).filter(|a| !a.es(Totp::ALGORITMO)))
                })?,
                "digits" => l.con_defecto(&mut t.digitos, Self::entero32)?,
                "period" => l.con_defecto(&mut t.periodo, Self::entero32)?,
                _ => return Ok(false),
            }
            Ok(true)
        })?;
        t.secreto = secreto.ok_or(MAL)?;
        Ok(t)
    }

    fn contrasena_antigua(&mut self) -> Result<ContrasenaAntigua, Codigo> {
        let (mut contrasena, mut cambiada) = (None, None);
        self.objeto(|l, nombre| {
            match nombre {
                "password" => contrasena = Some(l.texto()?),
                "changedAt" => cambiada = Some(l.entero()?),
                _ => return Ok(false),
            }
            Ok(true)
        })?;
        Ok(ContrasenaAntigua {
            contrasena: contrasena.ok_or(MAL)?,
            cambiada: cambiada.ok_or(MAL)?,
        })
    }

    fn adjunto(&mut self) -> Result<Adjunto, Codigo> {
        let (mut id, mut nombre_, mut tamano, mut sha256, mut clave) =
            (None, None, None, None, None);
        self.objeto(|l, nombre| {
            match nombre {
                "id" => id = Some(l.texto()?),
                "name" => nombre_ = Some(l.texto()?),
                "size" => tamano = Some(l.entero()?),
                "sha256" => sha256 = Some(l.texto()?),
                "key" => clave = Some(l.texto()?),
                _ => return Ok(false),
            }
            Ok(true)
        })?;
        Ok(Adjunto {
            id: id.ok_or(MAL)?,
            nombre: nombre_.ok_or(MAL)?,
            tamano: tamano.ok_or(MAL)?,
            sha256: sha256.ok_or(MAL)?,
            clave: clave.ok_or(MAL)?,
        })
    }

    fn campo(&mut self) -> Result<Campo, Codigo> {
        let (mut id, mut nombre_, mut clase, mut valor, mut caduca) =
            (None, None, None, None, false);
        self.objeto(|l, nombre| {
            match nombre {
                "id" => id = Some(l.texto()?),
                "name" => nombre_ = Some(l.texto()?),
                "kind" => clase = Some(l.enumerado(ClaseCampo::de)?),
                "value" => valor = Some(l.texto()?),
                "expires" => l.con_defecto(&mut caduca, Self::booleano)?,
                _ => return Ok(false),
            }
            Ok(true)
        })?;
        Ok(Campo {
            id: id.ok_or(MAL)?,
            nombre: nombre_.ok_or(MAL)?,
            clase: clase.ok_or(MAL)?,
            valor: valor.ok_or(MAL)?,
            caduca,
        })
    }
}

/// Deja un solo elemento por clave, el primero, y llama antes a `junta(v, queda, sobra)` con cada repetido, en orden. Ordena los
/// índices en vez de comparar todos con todos: los datos son hostiles y las claves, del largo que quieran.
fn juntar_iguales<T>(
    v: &mut Vec<T>,
    clave: impl Fn(&T) -> &Texto,
    junta: impl Fn(&mut [T], usize, usize),
) -> Result<(), Codigo> {
    if v.len() < 2 {
        return Ok(());
    }
    let mut orden: Vec<usize> = Vec::new();
    reservar(&mut orden, v.len())?;
    orden.extend(0..v.len());
    // Sin reservar nada: la que conserva el orden sí lo hace, y aborta.
    orden.sort_unstable_by(|&a, &b| clave(&v[a]).comparar(clave(&v[b])).then(a.cmp(&b)));
    let mut sobran = Vec::new();
    reservar(&mut sobran, v.len())?;
    sobran.resize(v.len(), false);
    let mut queda = orden[0];
    for &i in &orden[1..] {
        if clave(&v[queda]).comparar(clave(&v[i])).is_eq() {
            sobran[i] = true;
            junta(v, queda, i);
        } else {
            queda = i;
        }
    }
    let mut sobran = sobran.into_iter();
    v.retain(|_| sobran.next() != Some(true));
    Ok(())
}

/// Dónde va la lectura de una entrada: entre sus campos, entre sus versiones o entre los campos de una de ellas.
#[derive(Clone, Copy)]
enum Donde {
    Entrada,
    Historial { primero: bool },
    Version,
}

/// Qué ha pasado al leer un poco más de una entrada.
enum Paso {
    Sigue,
    /// Empieza la entrada de una versión.
    Abre,
    /// Se ha cerrado.
    Cierra,
}

/// Una entrada a medio leer.
struct Marco {
    donde: Donde,
    id: Option<Texto>,
    tipo: Option<Tipo>,
    titulo: Option<Texto>,
    creada: Option<i64>,
    cambiada: Option<i64>,
    /// Los demás campos; los cinco de arriba se ponen en [`Marco::acabar`].
    ficha: Ficha,
    adjuntos: Vec<Adjunto>,
    historial: Vec<Version>,
    /// La versión de su historial que se está leyendo. Al cerrarla se vacían, y la siguiente no las hereda.
    guardada: Option<i64>,
    version: Option<Ficha>,
}

impl Marco {
    fn nuevo() -> Self {
        Self {
            donde: Donde::Entrada,
            id: None,
            tipo: None,
            titulo: None,
            creada: None,
            cambiada: None,
            ficha: Ficha::nueva(Texto::vacio(), Tipo::Nota, Texto::vacio(), 0, 0),
            adjuntos: Vec::new(),
            historial: Vec::new(),
            guardada: None,
            version: None,
        }
    }

    /// Lee el siguiente campo o la siguiente versión.
    fn paso(&mut self, l: &mut Lector<'_>) -> Result<Paso, Codigo> {
        let mut sitio = [0; NOMBRE];
        match self.donde {
            Donde::Entrada => {
                let Some(clave) = l.miembro()? else {
                    return Ok(Paso::Cierra);
                };
                match clave.nombre(&mut sitio) {
                    "history" if l.nulo() => {}
                    "history" => {
                        self.historial = Vec::new();
                        reservar(&mut self.historial, cuantos(l.resto(), MINIMO_VERSION)?)?;
                        l.abre(b'[')?;
                        self.donde = Donde::Historial { primero: true };
                    }
                    nombre => self.campo(l, nombre)?,
                }
            }
            Donde::Historial { mut primero } => {
                self.donde = if l.otro(&mut primero, b']')? {
                    l.abre(b'{')?;
                    Donde::Version
                } else {
                    Donde::Entrada
                };
            }
            Donde::Version => {
                let Some(clave) = l.miembro()? else {
                    let version = Version {
                        guardada: self.guardada.take().ok_or(MAL)?,
                        ficha: self.version.take().ok_or(MAL)?,
                    };
                    poner(&mut self.historial, version)?;
                    self.donde = Donde::Historial { primero: false };
                    return Ok(Paso::Sigue);
                };
                match clave.nombre(&mut sitio) {
                    "savedAt" => self.guardada = Some(l.entero()?),
                    "entry" => {
                        l.abre(b'{')?;
                        return Ok(Paso::Abre);
                    }
                    _ => l.salta()?,
                }
            }
        }
        Ok(Paso::Sigue)
    }

    /// Lee el valor del campo `nombre`, que no es `history`.
    fn campo(&mut self, l: &mut Lector<'_>, nombre: &str) -> Result<(), Codigo> {
        let f = &mut self.ficha;
        match nombre {
            "id" => self.id = Some(l.texto()?),
            "type" => self.tipo = Some(l.enumerado(Tipo::de)?),
            "title" => self.titulo = Some(l.texto()?),
            "username" => l.con_defecto(&mut f.usuario, Lector::texto)?,
            "password" => l.con_defecto(&mut f.contrasena, Lector::texto)?,
            "url" => l.con_defecto(&mut f.url, Lector::texto)?,
            "notes" => l.con_defecto(&mut f.notas, Lector::texto)?,
            "seedWords" => l.con_defecto(&mut f.frase, Lector::texto)?,
            "totp" => f.totp = l.anulable(Lector::totp)?,
            "createdAt" => self.creada = Some(l.entero()?),
            "updatedAt" => self.cambiada = Some(l.entero()?),
            "favorite" => l.con_defecto(&mut f.favorita, Lector::booleano)?,
            "tags" => l.con_defecto(&mut f.etiquetas, |l| l.lista(Lector::texto))?,
            "passwordHistory" => {
                l.con_defecto(&mut f.contrasenas, |l| l.lista(Lector::contrasena_antigua))?;
            }
            "attachments" => l.con_defecto(&mut self.adjuntos, |l| l.lista(Lector::adjunto))?,
            "identitySeed" => l.con_defecto(&mut f.semilla, Lector::texto)?,
            "card" => l.con_defecto(&mut f.tarjeta, Lector::texto)?,
            "verified" => l.con_defecto(&mut f.verificada, Lector::booleano)?,
            "verifiedAt" => l.con_defecto(&mut f.verificada_en, Lector::entero)?,
            "verifiedBy" => l.con_defecto(&mut f.verificada_por, Lector::texto)?,
            "folderId" => f.carpeta = l.anulable(Lector::texto)?,
            "fields" => l.con_defecto(&mut f.campos, |l| l.lista(Lector::campo))?,
            "notesFormat" => l.enumerado_con_defecto(&mut f.formato_notas, FormatoNotas::de)?,
            "deletedAt" => f.borrada = l.anulable(Lector::entero)?,
            "expiresAt" => f.caduca = l.anulable(Lector::entero)?,
            "rotateMonths" => f.rotar_meses = l.anulable(Lector::entero32)?,
            "lastUsedAt" => f.usada = l.anulable(Lector::entero)?,
            "passwordChangedAt" => f.contrasena_cambiada = l.anulable(Lector::entero)?,
            _ => l.salta()?,
        }
        Ok(())
    }

    fn acabar(self) -> Result<Entrada, Codigo> {
        Ok(Entrada {
            ficha: Ficha {
                id: self.id.ok_or(MAL)?,
                tipo: self.tipo.ok_or(MAL)?,
                titulo: self.titulo.ok_or(MAL)?,
                creada: self.creada.ok_or(MAL)?,
                cambiada: self.cambiada.ok_or(MAL)?,
                ..self.ficha
            },
            adjuntos: self.adjuntos,
            historial: self.historial,
        })
    }
}

#[cfg(test)]
mod tests {
    use std::fmt::Write as _;

    use super::{Lector, MINIMO_ENTRADA, MINIMO_VERSION, cuantos, leer_archivo, leer_datos};
    use crate::asignador::pruebas::borrados;
    use crate::boveda::json_escribir::escribir_datos;
    use crate::boveda::modelo::{ClaseCampo, Color, FormatoNotas, Orden, Tipo};
    use crate::boveda::texto::Texto;
    use crate::error::Codigo;
    use crate::prim::fallos;

    /// Lo que se escribe de lo que se lee, en la versión 4.
    fn vuelta(json: &[u8]) -> Option<String> {
        vuelta_de(json, 4)
    }

    fn vuelta_de(json: &[u8], version: i32) -> Option<String> {
        match leer_datos(json, version) {
            Ok(d) => {
                let v = escribir_datos(&d.prestados()).expect("se escribe");
                Some(String::from_utf8(v.to_vec()).expect("es UTF-8"))
            }
            Err(e) => {
                assert_eq!(e, Codigo::Danado);
                None
            }
        }
    }

    fn uno(campos: &str) -> String {
        format!(r#"{{"entries":[{{"id":"a","type":"NOTE","title":"t",{campos}}}]}}"#)
    }

    /// Cada caso, con lo que dan sus campos detrás de las dos fechas; `None` si no se lee.
    fn campos(casos: &[(&str, Option<&str>)]) {
        for (entra, sale) in casos {
            let sale = sale.map(|s| uno(&format!(r#""createdAt":1,"updatedAt":2{s}"#)));
            let entra = uno(&format!(r#""createdAt":1,"updatedAt":2,{entra}"#));
            assert_eq!(vuelta(entra.as_bytes()), sale, "{entra}");
        }
    }

    fn enteros(casos: &[(&str, Option<i64>)]) {
        for &(t, vale) in casos {
            let leido = Lector::nuevo(t.as_bytes()).entero();
            assert_eq!(leido.ok(), vale, "{t}");
            // En un `Int`, lo mismo si cabe, y nunca cortado.
            let json = format!(r#"{{"templatesVersion":{t}}}"#);
            let sale = vale.and_then(|n| i32::try_from(n).ok()).map(|n| match n {
                1 => "{}".into(),
                n => format!(r#"{{"templatesVersion":{n}}}"#),
            });
            assert_eq!(vuelta(json.as_bytes()), sale, "{t}");
        }
    }

    /// Los de `JsonBovedaDiferencialTest.losEnterosDeLaApp`, con lo que da el oráculo.
    #[test]
    fn los_enteros_como_la_212() {
        enteros(&[
            ("2147483648", Some(1 << 31)),
            ("2147483647", Some(i64::from(i32::MAX))),
            ("-2147483648", Some(i64::from(i32::MIN))),
            ("-2147483649", Some(-2_147_483_649)),
            ("4294967301", Some((1 << 32) + 5)),
            ("9223372036854775807", Some(i64::MAX)),
            ("9223372036854775808", None),
            ("-9223372036854775808", Some(i64::MIN)),
            ("-9223372036854775809", None),
            ("18446744073709551615", None),
            ("18446744073709551616", Some(0)),
            ("18446744073709551621", Some(5)),
            ("-18446744073709551621", Some(-5)),
            ("18446744075857035264", Some(1 << 31)),
            ("36893488147419103237", Some(5)),
            ("99999999999999999999", None),
            ("-99999999999999999999", None),
            ("\"5\"", Some(5)),
            ("\"-5\"", Some(-5)),
            ("\"4e0\"", Some(4)),
            ("007", Some(7)),
            ("-007", Some(-7)),
            ("-0", Some(0)),
            ("\"\"", None),
            ("\" 5\"", None),
            ("\"5 \"", None),
            ("\"5", None),
            ("-", None),
            ("+4", None),
            ("4.0", None),
            ("5-", None),
            ("5x", None),
            ("5~", None),
            ("0x4", None),
            ("true", None),
            ("null5", None),
            ("\u{663}", None),
        ]);
    }

    #[test]
    fn los_exponentes_como_la_212() {
        enteros(&[
            ("300000e-5", None), // 3.0000000000000004
            ("40e-1", Some(4)),
            ("4e1", Some(40)),
            ("4E1", Some(40)),
            ("4e", Some(4)),
            ("4e+", Some(4)),
            ("4e-", Some(4)),
            ("4e-+1", Some(40)),
            ("40e1-", Some(4)),
            ("4e1-", None),
            ("4e1e1", None),
            ("4e1.0", None),
            ("e5", None),
            ("-e", Some(0)),
            ("-e5", Some(0)),
            ("4e18446744073709551616", Some(4)),
            ("4e9223372036854775808", Some(0)),
            ("9007199254740993e0", Some(9_007_199_254_740_992)),
            ("9223372036854775000e0", Some(9_223_372_036_854_774_784)),
            ("9223372036854775807e0", None),
            ("-9223372036854775808e0", Some(i64::MIN)),
            ("1e18", Some(1_000_000_000_000_000_000)),
            ("92e17", Some(9_200_000_000_000_000_000)),
            ("93e17", None),
            ("-93e17", None),
            ("1e19", None),
            ("-1e19", None),
            ("0e308", Some(0)),
            ("0e309", None),
            ("0e-400", Some(0)),
            ("5e-19", None),
            ("1e-323", None),
            ("1e-324", Some(0)),
            ("1e-400", Some(0)),
            ("123456789e-5", None),
        ]);
    }

    #[test]
    fn los_booleanos() {
        let si = Some(r#","favorite":true"#);
        campos(&[
            (r#""favorite":true"#, si),
            (r#""favorite":TRUE"#, si),
            (r#""favorite":tRuE"#, si),
            (r#""favorite":"true""#, si),
            (r#""favorite":"TRUE""#, si),
            (r#""favorite":"false""#, Some("")),
            (r#""favorite":null"#, Some("")),
            (r#""favorite":true,"favorite":null"#, si),
            (r#""favorite":"true"#, None),
            (r#""favorite":true""#, None),
            (r#""favorite":"true ""#, None),
            (r#""favorite":truex"#, None),
            (r#""favorite":"null""#, None),
            (r#""favorite":nullx"#, None),
            (r#""favorite":fals"#, None),
            (r#""favorite":1"#, None),
        ]);
    }

    /// Un `null` y un enumerado que no se conoce, según el campo tenga valor por defecto, pueda ser `null` o sea obligatorio.
    #[test]
    fn el_null_y_los_enumerados() {
        let limitado = Some(r#","notesFormat":"LIMITED""#);
        campos(&[
            // Con la clave repetida, el `null` no quita lo que hubiera…
            (r#""tags":["x"],"tags":null"#, Some(r#","tags":["x"]"#)),
            (r#""notesFormat":"LIMITED","notesFormat":null"#, limitado),
            (r#""notesFormat":"LIMITED","notesFormat":"ZZ""#, limitado),
            (r#""notesFormat":"LIM\u0049TED""#, limitado),
            (r#""notesFormat":"LIMITED\u0000""#, Some("")),
            (r#""notesFormat":"limited""#, Some("")),
            (r#""notesFormat":7"#, None),
            (r#""notesFormat":LIMITED"#, None),
            (r#""notesFormat":[]"#, None),
            // … salvo que el campo pueda ser `null`.
            (r#""folderId":"x","folderId":null"#, Some("")),
            (r#""deletedAt":5,"deletedAt":null"#, Some("")),
            (r#""folderId":7"#, None),
            (r#""totp":null"#, Some("")),
            (r#""totp":{}"#, None),
            (r#""totp":[]"#, None),
            (r#""totp":{"secret":null}"#, None),
            (
                r#""fields":[{"id":"","name":"","kind":"NOPE","value":""}]"#,
                None,
            ),
            (
                r#""fields":[{"id":"","name":"","kind":null,"value":""}]"#,
                None,
            ),
            (
                r#""fields":[{"id":"","name":"","kind":"DATE","value":"","expires":null}]"#,
                Some(r#","fields":[{"id":"","name":"","kind":"DATE","value":""}]"#),
            ),
            (r#""totp":{"secret":"s"},"totp":null"#, Some("")),
            (r#""expiresAt":5,"expiresAt":null"#, Some("")),
            (r#""rotateMonths":5,"rotateMonths":null"#, Some("")),
            (r#""lastUsedAt":5,"lastUsedAt":null"#, Some("")),
            (
                r#""passwordChangedAt":5,"passwordChangedAt":null"#,
                Some(""),
            ),
            (r#""type":"note""#, None),
            (r#""type":null"#, None),
            (r#""title":null"#, None),
            (
                r#""rotateMonths":0,"expiresAt":0"#,
                Some(r#","expiresAt":0,"rotateMonths":0"#),
            ),
        ]);
    }

    #[test]
    fn el_totp() {
        for (entra, sale) in [
            (
                r#"{"secret":"s","digits":null,"period":30,"algorithm":"SHA1"}"#,
                r#"{"secret":"s"}"#,
            ),
            (
                r#"{"algorithm":"X","algorithm":"SHA1","secret":"s","digits":0}"#,
                r#"{"secret":"s","digits":0}"#,
            ),
            (
                r#"{"algorithm":"X","algorithm":null,"secret":"s"}"#,
                r#"{"secret":"s","algorithm":"X"}"#,
            ),
        ] {
            let json = |t: &str| {
                uno(r#""createdAt":1,"updatedAt":2"#)
                    .replace(r#""createdAt""#, &format!(r#""totp":{t},"createdAt""#))
            };
            assert_eq!(vuelta(json(entra).as_bytes()), Some(json(sale)), "{entra}");
        }
    }

    #[test]
    fn las_comas() {
        campos(&[
            // Entre dos miembros de un objeto puede faltar.
            (
                r#""favorite":True"tags":["b"]"#,
                Some(r#","favorite":true,"tags":["b"]"#),
            ),
            (
                r#""folderId":null"tags":["b"] "favorite":false"#,
                Some(r#","tags":["b"]"#),
            ),
            (r#""notes":"","#, None),
            (r#""notes":"",,"url":"""#, None),
            (r#""tags":["a","a"]"#, Some(r#","tags":["a","a"]"#)),
            (r#""tags":["a" "b"]"#, None),
            (r#""tags":[,"a"]"#, None),
            (r#""tags":["a",]"#, None),
            (r#""tags":["a",,"b"]"#, None),
            (r#""tags":[null]"#, None),
            (r#""tags":["a"}"#, None),
            (r#""tags":[1]"#, None),
        ]);
        for mal in [
            r#"{,"name":"x"}"#,
            r#"{"name":"x",}"#,
            r#"{"name" "x"}"#,
            r#"{"name":"x"]"#,
        ] {
            assert_eq!(vuelta(mal.as_bytes()), None, "{mal}");
        }
    }

    /// Lo de una clave que no se conoce: dentro de una lista o de un objeto, casi cualquier cosa.
    #[test]
    fn lo_que_se_salta() {
        for bien in [
            "nada",
            "1.5e400",
            "tré",
            "\"x\" ",
            "null",
            "[1 2 3]",
            "[,,:]",
            "{\"a\"}",
            "[a\\b]",
            "[\u{1}]",
            "[[],{}]",
            "[a\"b\"]",
            "[\"]\"]",
            "{\"\\\"}\":1}",
        ] {
            for sigue in [",", " "] {
                let json = format!(r#"{{"z":{bien}{sigue}"name":"q"}}"#);
                assert_eq!(
                    vuelta(json.as_bytes()).as_deref(),
                    Some(r#"{"name":"q"}"#),
                    "{json}"
                );
            }
        }
        for mal in [
            "",
            "\u{1}",
            "\\",
            "nada nada",
            "a\"b\"",
            "[}",
            "{]",
            "[",
            "[\"",
            "\"a\\x\"",
            "\"a\\ud8\"",
            "{\"a\":\"\\q\"}",
            "[]]",
        ] {
            let json = format!(r#"{{"z":{mal},"name":"q"}}"#);
            assert_eq!(vuelta(json.as_bytes()), None, "{json}");
        }
    }

    #[test]
    fn conjuntos_y_mapas() {
        let vista = |f: &str| format!(r#"{{"views":[{{"id":"v","name":"n","filter":{f}}}]}}"#);
        for (entra, sale) in [
            (
                r#"{"tagColors":{"a":"RED","b":"BLUE","a":"GREEN","c":"GRAY","b":"TEAL","a":"PURPLE"}}"#.into(),
                Some(r#"{"tagColors":{"a":"PURPLE","b":"TEAL","c":"GRAY"}}"#.into()),
            ),
            // Se comparan las unidades, no lo que se escribe de ellas.
            (
                r#"{"tagColors":{"\ud800":"RED","\ud801":"BLUE","?":"RED"}}"#.into(),
                Some(r#"{"tagColors":{"?":"RED","?":"BLUE","?":"RED"}}"#.into()),
            ),
            (
                r#"{"folders":[{"id":"","name":"","parentId":"x","parentId":null}]}"#.into(),
                Some(r#"{"folders":[{"id":"","name":""}]}"#.into()),
            ),
            (vista(r#"{"folderId":"x","folderId":null}"#), Some(vista("{}"))),
            (r#"{"tagColors":{}}"#.into(), Some("{}".into())),
            (r#"{"tagColors":{"a":"RED" "b":"BLUE"}}"#.into(), None),
            (r#"{"tagColors":{"a":"RED",}}"#.into(), None),
            (r#"{"tagColors":{"a":"NOPE"}}"#.into(), None),
            (r#"{"tagColors":{"a":null}}"#.into(), None),
            (r#"{"tagColors":{"a"}}"#.into(), None),
            (r#"{"tagColors":[]}"#.into(), None),
            (vista("{}"), Some(vista("{}"))),
            (vista("null"), None),
            (vista(r#"{"types":["ZZ"]}"#), None),
            (vista(r#"{"types":null,"tags":null,"folderId":null,"sort":null}"#), Some(vista("{}"))),
            (
                vista(r#"{"types":["SEED","NOTE","SEED"],"tags":["b","a","b","c","a"],"sort":"ZZ"}"#),
                Some(vista(r#"{"types":["SEED","NOTE"],"tags":["b","a","c"]}"#)),
            ),
        ] {
            let entra: String = entra;
            assert_eq!(vuelta(entra.as_bytes()), sale, "{entra}");
        }
    }

    /// Los textos: los escapes, los controles crudos y el UTF-8 malo, con los trozos de Android (R69-7).
    #[test]
    fn los_textos() {
        for (entra, sale) in [
            (&b"\\ud83d\\udd10\\/\\u00e9"[..], "\u{1F510}/é"),
            (b"a\nb\tc\0d", "a\\nb\\tc\\u0000d"),
            (b"\\ud800x", "?x"),
            (
                b"\xE2\x82|\xF0\x9F\x98|\xF0\x9F",
                "\u{FFFD}|\u{FFFD}|\u{FFFD}",
            ),
            (b"\xC0\x80\xFF\xFE", "\u{FFFD}\u{FFFD}\u{FFFD}\u{FFFD}"),
            // Lo que en UTF-8 sería un sustituto, entero y cortado. En la JVM, uno solo en los dos casos.
            (
                b"\xED\xA0\x80|\xED\xBF\xBF",
                "\u{FFFD}\u{FFFD}\u{FFFD}|\u{FFFD}\u{FFFD}\u{FFFD}",
            ),
            (
                b"\xED\xA0|\xED\xBF\\n\xED\xA0",
                "\u{FFFD}\u{FFFD}|\u{FFFD}\u{FFFD}\\n\u{FFFD}\u{FFFD}",
            ),
            (b"\xED|\xED\x9F|\xED\x9F\xBF", "\u{FFFD}|\u{FFFD}|\u{D7FF}"),
            (b"\xE1\x80\\n\xC3\xB1\xC3", "\u{FFFD}\\nñ\u{FFFD}"),
        ] {
            let json = [b"{\"name\":\"", entra, b"\"}"].concat();
            assert_eq!(
                vuelta(&json),
                Some(format!(r#"{{"name":"{sale}"}}"#)),
                "{entra:?}"
            );
        }
        for mal in [
            r"\x",
            r"\u12",
            r"\u+123",
            r"\",
            r"\u123g",
            "\\u12\u{663}",
            r"\U0041",
            r"\'",
        ] {
            assert_eq!(
                vuelta(format!(r#"{{"name":"{mal}"}}"#).as_bytes()),
                None,
                "{mal}"
            );
        }
    }

    #[test]
    fn el_principio_y_el_final() {
        for (entra, sale) in [
            ("{} ", Some("{}")),
            (" \t\r\n{\"n\\u0061me\":\"k\"}", Some(r#"{"name":"k"}"#)),
            (
                r#"{"NAME":"x","name\u0000":"x","":1,"name que no cabe en ningún sitio":2}"#,
                Some("{}"),
            ),
            (
                r#"{"entries":[],"entries":null,"name":"x","name":null}"#,
                Some(r#"{"name":"x"}"#),
            ),
            (r#"{"name":"uno","name":"dos"}"#, Some(r#"{"name":"dos"}"#)),
            ("", None),
            ("null", None),
            ("[]", None),
            ("{", None),
            ("{}{}", None),
            ("{}\0", None),
            ("{}//", None),
            ("\u{FEFF}{}", None),
            ("\u{A0}{}", None),
            ("{\"name\"", None),
            ("{\"name\":\"x", None),
            ("{\"name\":\"x\"", None),
            ("{name:\"x\"}", None),
            ("{'name':'x'}", None),
        ] {
            assert_eq!(vuelta(entra.as_bytes()).as_deref(), sale, "{entra}");
        }
    }

    /// Los datos de una 2 o una 3 son la lista de entradas.
    #[test]
    fn la_lista_de_antes() {
        let e = r#"{"id":"a","type":"NOTE","title":"t","createdAt":1,"updatedAt":2}"#;
        for version in [0, 2, 3] {
            let lista = format!("[{e},{e}]");
            assert_eq!(
                vuelta_de(lista.as_bytes(), version),
                Some(format!(r#"{{"entries":[{e},{e}]}}"#))
            );
            assert_eq!(vuelta_de(b" [ ] ", version).as_deref(), Some("{}"));
            for mal in ["{}", "null", "[null]", "[{}]", "[],"] {
                assert_eq!(vuelta_de(mal.as_bytes(), version), None, "{mal}");
            }
        }
        assert_eq!(vuelta(b"[]"), None);
    }

    /// Una entrada con todos los campos, para que ninguno se pierda por el camino.
    fn completa(historial: &str) -> String {
        format!(
            r#"{{"id":"i","type":"LOGIN","title":"t","username":"u","password":"p","url":"l","notes":"n","seedWords":"s","totp":{{"secret":"S","issuer":"e","account":"c","algorithm":"SHA256","digits":8,"period":60}},"createdAt":1,"updatedAt":2,"favorite":true,"tags":["x"],"passwordHistory":[{{"password":"v","changedAt":3}}],"attachments":[{{"id":"d","name":"f","size":4,"sha256":"h","key":"k"}}],"identitySeed":"m","card":"b","verified":true,"verifiedAt":5,"verifiedBy":"qr","folderId":"c","fields":[{{"id":"1","name":"2","kind":"HIDDEN","value":"3","expires":true}}],"notesFormat":"LIMITED",{historial}"deletedAt":6,"expiresAt":7,"rotateMonths":8,"lastUsedAt":9,"passwordChangedAt":10}}"#
        )
    }

    fn boveda_completa() -> String {
        let ultima = completa("").replacen(
            r#""attachments":[{"id":"d","name":"f","size":4,"sha256":"h","key":"k"}],"#,
            "",
            1,
        );
        let e = completa(&format!(
            r#""history":[{{"savedAt":11,"entry":{ultima}}},{{"savedAt":12,"entry":{ultima}}}],"#
        ));
        format!(
            r#"{{"entries":[{e}],"folders":[{{"id":"c","name":"C","parentId":"d","order":3}}],"views":[{{"id":"v","name":"V","filter":{{"text":"q","types":["CARD"],"tags":["z"],"folderId":"c","includeSubfolders":false,"favorites":true,"weak":true,"noTotp":true,"expiringSoon":true,"sort":"USED"}}}}],"tagColors":{{"x":"RED"}},"lastCheckedBackupAt":13,"lastUnlockAt":14,"trashPurgeSkipped":true,"vaultTag":"0a","templatesVersion":2,"name":"Casa"}}"#
        )
    }

    #[test]
    fn todos_los_campos() {
        let json = boveda_completa();
        assert_eq!(vuelta(json.as_bytes()).as_ref(), Some(&json));
        // Sin un obligatorio no se lee. `name` y `id` están en varios sitios: se quita el de cada uno.
        for campo in [
            r#""id":"i","#,
            r#""type":"LOGIN","#,
            r#""title":"t","#,
            r#""secret":"S","#,
            r#""createdAt":1,"#,
            r#""updatedAt":2,"#,
            r#""password":"v","#,
            r#","changedAt":3"#,
            r#""id":"d","#,
            r#""name":"f","#,
            r#""size":4,"#,
            r#""sha256":"h","#,
            r#","key":"k""#,
            r#""id":"1","#,
            r#""name":"2","#,
            r#""kind":"HIDDEN","#,
            r#""value":"3","#,
            r#""savedAt":11,"#,
            r#""id":"c","#,
            r#""name":"C","#,
            r#""id":"v","#,
            r#""name":"V","#,
        ] {
            assert!(json.contains(campo), "{campo}");
            assert_eq!(
                vuelta(json.replacen(campo, "", 1).as_bytes()),
                None,
                "{campo}"
            );
        }
        assert_eq!(
            vuelta(uno(r#""createdAt":1,"updatedAt":2,"history":[{"savedAt":1}]"#).as_bytes()),
            None
        );
    }

    fn son(textos: &[(&Texto, &str)]) {
        for (n, (t, dice)) in textos.iter().enumerate() {
            assert!(t.es(dice), "el {n}, que tenía que ser {dice}");
        }
    }

    /// Cada campo está en su sitio del modelo, no solo en el JSON que sale: dos cruzados al leer y al escribir darían el mismo.
    #[test]
    fn cada_campo_en_su_sitio() {
        fn uno<T>(v: &[T]) -> &T {
            assert_eq!(v.len(), 1);
            &v[0]
        }
        fn hay(t: Option<&Texto>) -> &Texto {
            t.expect("está")
        }
        let datos = leer_datos(boveda_completa().as_bytes(), 4).expect("se lee");
        assert_eq!(datos.orden, [0]);
        let entrada = uno(&datos.almacen).0.as_ref().expect("está");
        let guardadas: Vec<i64> = entrada.historial.iter().map(|v| v.guardada).collect();
        assert_eq!(guardadas, [11, 12]);
        for f in [
            &entrada.ficha,
            &entrada.historial[0].ficha,
            &entrada.historial[1].ficha,
        ] {
            son(&[
                (&f.id, "i"),
                (&f.titulo, "t"),
                (&f.usuario, "u"),
                (&f.contrasena, "p"),
                (&f.url, "l"),
                (&f.notas, "n"),
                (&f.frase, "s"),
                (uno(&f.etiquetas), "x"),
                (&f.semilla, "m"),
                (&f.tarjeta, "b"),
                (&f.verificada_por, "qr"),
                (hay(f.carpeta.as_ref()), "c"),
            ]);
            assert_eq!(
                (f.tipo, f.formato_notas),
                (Tipo::Acceso, FormatoNotas::Limitado)
            );
            assert_eq!((f.creada, f.cambiada, f.verificada_en), (1, 2, 5));
            assert_eq!(
                (f.borrada, f.caduca, f.rotar_meses),
                (Some(6), Some(7), Some(8))
            );
            assert_eq!((f.usada, f.contrasena_cambiada), (Some(9), Some(10)));
            assert!(f.favorita && f.verificada);
            let t = f.totp.as_ref().expect("está");
            son(&[
                (&t.secreto, "S"),
                (&t.emisor, "e"),
                (&t.cuenta, "c"),
                (hay(t.algoritmo.as_ref()), "SHA256"),
            ]);
            assert_eq!((t.digitos, t.periodo), (8, 60));
            let antigua = uno(&f.contrasenas);
            son(&[(&antigua.contrasena, "v")]);
            assert_eq!(antigua.cambiada, 3);
            let c = uno(&f.campos);
            son(&[(&c.id, "1"), (&c.nombre, "2"), (&c.valor, "3")]);
            assert_eq!((c.clase, c.caduca), (ClaseCampo::Oculto, true));
        }
        let a = uno(&entrada.adjuntos);
        son(&[
            (&a.id, "d"),
            (&a.nombre, "f"),
            (&a.sha256, "h"),
            (&a.clave, "k"),
        ]);
        assert_eq!(a.tamano, 4);

        let org = &datos.organizacion;
        son(&[(&org.etiqueta, "0a"), (&org.nombre, "Casa")]);
        assert_eq!((org.copia_comprobada, org.ultima_apertura), (13, 14));
        assert_eq!((org.papelera_saltada, org.plantillas), (true, 2));
        let (etiqueta, color) = uno(&org.colores);
        son(&[(etiqueta, "x")]);
        assert_eq!(*color, Color::Rojo);
        let c = uno(&org.carpetas);
        son(&[(&c.id, "c"), (&c.nombre, "C"), (hay(c.madre.as_ref()), "d")]);
        assert_eq!(c.orden, 3);
        let vista = uno(&org.vistas);
        let f = &vista.filtro;
        son(&[
            (&vista.id, "v"),
            (&vista.nombre, "V"),
            (&f.texto, "q"),
            (uno(&f.etiquetas), "z"),
            (hay(f.carpeta.as_ref()), "c"),
        ]);
        assert_eq!(
            (&f.tipos[..], f.orden),
            (&[Tipo::TarjetaBancaria][..], Orden::Usada)
        );
    }

    /// Los booleanos, uno a uno: solo cambia el suyo.
    #[test]
    fn cada_booleano_en_su_sitio() {
        let filtro = [
            "includeSubfolders",
            "favorites",
            "weak",
            "noTotp",
            "expiringSoon",
        ];
        for (n, nombre) in filtro.iter().enumerate() {
            let valor = n != 0; // el primero vale `true` si no está
            let json =
                format!(r#"{{"views":[{{"id":"","name":"","filter":{{"{nombre}":{valor}}}}}]}}"#);
            let d = leer_datos(json.as_bytes(), 4).expect("se lee");
            let f = &d.organizacion.vistas[0].filtro;
            let hay = [
                !f.subcarpetas,
                f.favoritas,
                f.debiles,
                f.sin_totp,
                f.caducan,
            ];
            assert_eq!(hay, core::array::from_fn(|i| i == n), "{nombre}");
            assert_eq!(vuelta(json.as_bytes()), Some(json));
        }
        for (n, nombre) in ["favorite", "verified"].iter().enumerate() {
            let json = uno(&format!(r#""createdAt":1,"updatedAt":2,"{nombre}":true"#));
            let d = leer_datos(json.as_bytes(), 4).expect("se lee");
            let f = &d.almacen[0].0.as_ref().expect("está").ficha;
            assert_eq!([f.favorita, f.verificada], [n == 0, n == 1], "{nombre}");
            assert_eq!(vuelta(json.as_bytes()), Some(json));
        }
    }

    /// Las versiones salen sin historial ni adjuntos (`withPlainVersions`), que se leen igual: si están mal, no se lee nada.
    #[test]
    fn las_versiones_de_las_versiones() {
        let e = |mas: &str| {
            format!(r#"{{"id":"a","type":"NOTE","title":"t","createdAt":1,"updatedAt":2{mas}}}"#)
        };
        let con = |dentro: &str| e(&format!(r#","history":[{{"savedAt":1,"entry":{dentro}}}]"#));
        let adjunto = r#","attachments":[{"id":"a","name":"n","size":1,"sha256":"s","key":"k"}]"#;
        let boveda = |e: &str| format!(r#"{{"entries":[{e}]}}"#);
        let limpia = boveda(&con(&e("")));
        assert_eq!(
            vuelta(boveda(&con(&con(&con(&e(adjunto))))).as_bytes()).as_ref(),
            Some(&limpia)
        );
        assert_eq!(
            vuelta(boveda(&con(&e(adjunto))).as_bytes()).as_ref(),
            Some(&limpia)
        );
        assert_eq!(
            vuelta(boveda(&con(&con(&e(r#","notes":1"#)))).as_bytes()),
            None
        );
        assert_eq!(vuelta(boveda(&con(&con("null"))).as_bytes()), None);
        // Con la entrada repetida, la última; y lo que le falta a una versión no lo toma de la anterior.
        let notas = e(r#","notes":"x""#);
        let vacia = e("");
        let varias = |v: &str| vuelta(boveda(&e(&format!(r#","history":[{v}]"#))).as_bytes());
        assert_eq!(
            varias(&format!(
                r#"{{"savedAt":1,"entry":{notas},"entry":{vacia}}}"#
            ))
            .as_ref(),
            Some(&limpia)
        );
        for segunda in [format!(r#"{{"entry":{vacia}}}"#), r#"{"savedAt":1}"#.into()] {
            let v = format!(r#"{{"savedAt":1,"entry":{vacia}}},{segunda}"#);
            assert_eq!(varias(&v), None, "{segunda}");
        }
        // El `null` no toca el historial que ya hubiera; otra lista, sí.
        let version = format!(r#","history":[{{"savedAt":1,"entry":{}}}]"#, e(""));
        assert_eq!(
            vuelta(boveda(&e(&format!(r#"{version},"history":null"#))).as_bytes()).as_ref(),
            Some(&limpia)
        );
        assert_eq!(
            vuelta(boveda(&e(&format!(r#"{version},"history":[]"#))).as_bytes()),
            Some(boveda(&e("")))
        );
    }

    fn anidado(niveles: usize) -> String {
        format!("{}{}", "[".repeat(niveles), "]".repeat(niveles))
    }

    /// Con 64 KiB de pila: los datos con 16 niveles, y el archivo, que no tiene tope, con 100 000.
    #[test]
    fn la_profundidad_no_usa_pila() {
        let hondo = if cfg!(miri) { 500 } else { 100_000 };
        let prueba = move || {
            let datos =
                |n: usize| format!(r#"{{"z":{},"name":"[[[[[[[[[[[[[[[[[["}}"#, anidado(n - 1));
            assert!(leer_datos(datos(16).as_bytes(), 4).is_ok());
            for n in [17, hondo] {
                assert_eq!(
                    leer_datos(datos(n).as_bytes(), 4).err(),
                    Some(Codigo::Danado)
                );
            }
            for (version, n, vale) in [(3, 15, false), (4, 15, true)] {
                let json = datos(n);
                assert_eq!(leer_datos(json.as_bytes(), version).is_ok(), vale);
            }
            let archivo =
                archivo("AA==").replacen('{', &format!(r#"{{"z":{},"#, anidado(hondo)), 1);
            assert!(leer_archivo(archivo.as_bytes()).is_ok());
        };
        let pila = if cfg!(miri) { 1 << 20 } else { 64 << 10 };
        std::thread::Builder::new()
            .stack_size(pila)
            .spawn(prueba)
            .expect("hay hilos")
            .join()
            .expect("no falla");
    }

    fn archivo(datos: &str) -> String {
        format!(
            r#"{{"format":"seguridad-vault","version":4,"kdf":{{"memoryKiB":65536,"iterations":3,"parallelism":1}},"salt":"+/\/+","wrappedKey":"Zg","data":"{datos}","masterCheckedAt":5,"revision":-6}}"#
        )
    }

    #[test]
    fn el_archivo() {
        let entero = archivo("Zm8=");
        let a = leer_archivo(entero.as_bytes()).expect("se lee");
        assert_eq!(
            (a.version, a.kdf, a.revisada, a.revision),
            (4, (65_536, 3, 1), 5, -6)
        );
        assert_eq!(
            (&a.formato[..], &a.sal_texto[..]),
            (&b"seguridad-vault"[..], &b"+//+"[..])
        );
        assert_eq!(
            (a.sal(), &a.envuelta_texto[..]),
            (Ok(vec![0xFB, 0xFF, 0xFE]), &b"Zg"[..])
        );
        assert!(a.envuelta().is_ok_and(|v| **v == *b"f"));
        assert!(a.datos().is_ok_and(|v| **v == *b"fo"));
        let c = a.campos();
        assert_eq!(
            (c.formato, c.version, c.kdf),
            (&b"seguridad-vault"[..], 4, (65_536, 3, 1))
        );
        assert_eq!((c.sal, c.revision, c.revisada), (&b"+//+"[..], -6, 5));

        // Los que tienen valor por defecto pueden faltar, o ser `null`.
        let corto = archivo("")
            .replace(r#""version":4,"#, "")
            .replace("5,", "null,")
            .replace(r#","revision":-6"#, "");
        let a = leer_archivo(corto.as_bytes()).expect("se lee");
        assert_eq!((a.version, a.revisada, a.revision), (0, 0, 0));
        assert!(a.datos().is_ok_and(|v| v.is_empty()));
        // Un formato con un sustituto suelto: en UTF-8, como `toByteArray`.
        let raro = archivo("").replace("seguridad-vault", "\\ud800ñ");
        assert_eq!(
            leer_archivo(raro.as_bytes()).expect("se lee").formato,
            "?ñ".as_bytes()
        );

        for (de, por) in [
            (r#""format":"seguridad-vault","#, ""),
            (r#""salt":"+/\/+","#, ""),
            (r#""wrappedKey":"Zg","#, ""),
            (r#""data":"","#, ""),
            (r#""iterations":3,"#, ""),
            ("65536", "4294968320"),
            ("\"version\":4", "\"version\":4294967300"),
            ("\"version\":4", "\"version\":4.0"),
            (r#""data":"""#, r#""data":null"#),
            ("-6}", "-6,}"),
            ("-6}", "-6}}"),
        ] {
            let malo = archivo("").replacen(de, por, 1);
            assert_ne!(malo, archivo(""), "{de}");
            assert_eq!(
                leer_archivo(malo.as_bytes()).err(),
                Some(Codigo::FormatoNoCompatible),
                "{malo}"
            );
        }
    }

    /// El Base64, con las reglas de `Base64.getDecoder()`: el alfabeto normal, y nunca espacios. No impide leer el archivo, y uno malo
    /// no estorba a los otros dos (R73).
    #[test]
    fn el_base64_del_archivo() {
        let con = |sal: &str, envuelta: &str, datos: &str| {
            let json = archivo("DATOS")
                .replace("\"Zg\"", &format!("\"{envuelta}\""))
                .replace(r"+/\/+", sal)
                .replace("DATOS", datos);
            let a = leer_archivo(json.as_bytes()).expect("el archivo se lee");
            let como = |r: Result<usize, Codigo>| match r {
                Ok(_) => true,
                Err(e) => {
                    assert_eq!(e, Codigo::Autenticacion);
                    false
                }
            };
            (
                como(a.sal().map(|v| v.len())),
                como(a.envuelta().map(|v| v.len())),
                como(a.datos().map(|v| v.len())),
            )
        };
        for bien in ["", "Zg", "Zg==", "Zh", "Zm8=", "Zm9v", "+/+/", r"\u005ag"] {
            assert_eq!(con(bien, bien, bien), (true, true, true), "{bien}");
        }
        for mal in [
            "Z",
            "Zg=",
            "Zg===",
            "=",
            "-_-_",
            "Zm9v Zm9v",
            r"Zm9v\n",
            "Zmñ",
            r"\u0000AAA",
            "Zm8=A",
            r"\ud800AAA",
        ] {
            assert_eq!(con(mal, "Zg", "Zg"), (false, true, true), "{mal}");
            assert_eq!(con("Zg", mal, "Zg"), (true, false, true), "{mal}");
            assert_eq!(con("Zg", "Zg", mal), (true, true, false), "{mal}");
        }
        // Mal el JSON y mal el Base64: el JSON.
        let malo = archivo("Z") + "x";
        assert_eq!(
            leer_archivo(malo.as_bytes()).err(),
            Some(Codigo::FormatoNoCompatible)
        );
    }

    /// Lo decodificado se borra entero al soltarlo, también lo que llevaba cuando se ve que está mal.
    #[test]
    fn el_base64_se_borra() {
        for (datos, vale) in [("Zm9v".repeat(50), true), ("Zm9v".repeat(50) + "-", false)] {
            let json = archivo(&datos);
            let a = leer_archivo(json.as_bytes()).expect("se lee");
            let antes = borrados();
            assert_eq!(a.datos().is_ok(), vale);
            assert_eq!(borrados() - antes, datos.len() / 4 * 3 + 2);
            fallos::fallar_la(1);
            assert_eq!(a.datos().err(), Some(Codigo::SinMemoria));
        }
    }

    /// Dos textos con un sustituto suelto se escriben igual, «?». Al volver a leerlos ya son el mismo: límite de la 2.1.2 (R73).
    #[test]
    fn dos_etiquetas_con_el_mismo_nombre() {
        let json = |a: &str, b: &str, filtro: &str, colores: &str| {
            format!(
                r#"{{"entries":[{{"id":"a","type":"NOTE","title":"t","createdAt":1,"updatedAt":2,"tags":["{a}","{b}"]}}],"views":[{{"id":"v","name":"n","filter":{{"tags":[{filtro}]}}}}],"tagColors":{{{colores}}}}}"#
            )
        };
        let una = json("?", "?", r#""?","?""#, r#""?":"RED","?":"BLUE""#);
        let dos = json("?", "?", r#""?""#, r#""?":"BLUE""#);
        let entra = json(
            r"\ud800",
            r"\udfff",
            r#""\ud800","\udfff""#,
            r#""\ud800":"RED","\udfff":"BLUE""#,
        );
        assert_eq!(vuelta(entra.as_bytes()).as_ref(), Some(&una));
        assert_eq!(vuelta(una.as_bytes()), Some(dos));
    }

    /// Falla cada reserva, una por una: siempre `SinMemoria`, y todo lo que ya se había leído se suelta borrado.
    #[test]
    fn sin_memoria_en_cada_reserva() {
        let json = boveda_completa().replace(
            r#""tags":["z"]"#,
            r#""tags":["z","z","y"],"nuevo":[[[["a"]]]]"#,
        );
        let archivo = archivo("Zm9v").replacen('{', r#"{"z":[[[[[]]]]],"#, 1);
        let todas = |que: &dyn Fn() -> Result<(), Codigo>| {
            for n in 1.. {
                fallos::fallar_la(n);
                match que() {
                    Ok(()) => {
                        fallos::fallar_la(0);
                        return n - 1;
                    }
                    Err(e) => assert_eq!(e, Codigo::SinMemoria, "la {n}"),
                }
            }
            0
        };
        assert_eq!(todas(&|| leer_datos(json.as_bytes(), 4).map(|_| ())), 103);
        assert_eq!(
            todas(&|| {
                let a = leer_archivo(archivo.as_bytes())?;
                a.sal()?;
                a.envuelta()?;
                a.datos()?;
                Ok(())
            }),
            11
        );
        // La última que falla suelta casi lo mismo que una lectura entera.
        let antes = borrados();
        drop(leer_datos(json.as_bytes(), 4));
        let entera = borrados() - antes;
        let sin_la_ultima = json.replace(r#""Casa""#, r#""Casa"x"#);
        let antes = borrados();
        assert!(leer_datos(sin_la_ultima.as_bytes(), 4).is_err());
        // Menos la lista `orden`, que se hace al final: un `u32`.
        assert_eq!(borrados() - antes, entera - 4);
    }

    /// Muchas etiquetas iguales y largas no cuestan el cuadrado, y salen las que tienen que salir.
    #[test]
    fn muchas_repetidas() {
        let cuantas = if cfg!(miri) { 60 } else { 40_000 };
        let mut etiquetas = String::new();
        for i in 0..cuantas {
            write!(etiquetas, r#""{}{}","#, "x".repeat(200), i % (cuantas / 2))
                .expect("se escribe");
        }
        let distintas = &etiquetas[..etiquetas.len() / 2 - 1];
        let vista =
            |t: &str| format!(r#"{{"views":[{{"id":"v","name":"n","filter":{{"tags":[{t}]}}}}]}}"#);
        let desde = std::time::Instant::now();
        let sale = vuelta(vista(etiquetas.trim_end_matches(',')).as_bytes());
        assert!(sale.is_some_and(|v| v == vista(distintas)));
        assert!(cfg!(miri) || desde.elapsed().as_secs() < 5);
    }

    /// Las dos listas de elementos grandes se reservan justas y de una vez, y con lo que no se lee, nunca más de lo que cabría.
    #[test]
    fn las_entradas_y_las_versiones_justas() {
        const MINIMA: &str = r#"{"id":"""type":"NOTE""title":"""createdAt":1"updatedAt":1}"#;
        assert_eq!(MINIMA.len(), MINIMO_ENTRADA);
        let version = format!(r#"{{"savedAt":1"entry":{MINIMA}}}"#);
        assert_eq!(version.len(), MINIMO_VERSION);
        let sin_cerrar = &MINIMA[..MINIMA.len() - 1];
        let con = |n: usize| {
            format!(
                r#"{sin_cerrar}"history":[{}]}}"#,
                vec![&*version; n].join(",")
            )
        };
        let lista = format!("[{}]", [con(0), con(1), con(5), con(9), con(3)].join(","));
        let d = leer_datos(lista.as_bytes(), 3).expect("se lee");
        assert_eq!((d.almacen.len(), d.almacen.capacity()), (5, 5));
        for (hueco, n) in d.almacen.iter().zip([0, 1, 5, 9, 3]) {
            let h = &hueco.0.as_ref().expect("está").historial;
            assert_eq!((h.len(), h.capacity()), (n, n));
        }
        let caben = |json: &str| cuantos(json.as_bytes(), MINIMO_ENTRADA);
        assert_eq!(caben(&lista), Ok(5));
        assert_eq!(caben(&format!("[{MINIMA}]")), Ok(1));
        assert_eq!(caben(&format!("[{}]", vec!["{}"; 580].join(","))), Ok(30));
        // Hasta lo primero que no se salta.
        let mal = format!("[{MINIMA},{MINIMA},{{]");
        assert_eq!(caben(&mal), Ok(2));
        assert_eq!(caben("{}"), Ok(0));
    }
}
