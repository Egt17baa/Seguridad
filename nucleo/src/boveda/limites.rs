// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Lo que cabe en una bóveda y lo que se quita para que quepa: `vault/VaultLimits.kt` y `purgedTrash` de `vault/Trash.kt` de la
//! 2.1.2. Los tamaños son los del JSON que se escribe, y los largos de los textos, en puntos de código.

use super::forma::{ETIQUETAS, LISTA};
use super::json_escribir::{
    medir_datos, medir_lista, medir_organizacion, medir_sin_historial, medir_version,
};
use super::modelo::{
    ContrasenaAntigua, Datos, DatosRef, Entrada, Estado, Ficha, Hueco, Organizacion, Tipo, Version,
};
use super::poner;
use super::texto::{Texto, caracteres};
use crate::error::Codigo;
use crate::prim::reservar;

/// Una entrada, sin su historial ni la fecha de su contraseña (`ENTRY_MAX_JSON_BYTES`).
const ENTRADA: usize = 64 * 1024;
/// El historial de una entrada (`HISTORY_MAX_BYTES`).
const HISTORIAL: usize = 64 * 1024;
/// `HISTORY_MAX_VERSIONS`.
const VERSIONES: usize = 20;
/// Los datos enteros, sin cifrar (`VAULT_MAX_DATA_BYTES`).
pub(crate) const BOVEDA: usize = 24 * 1024 * 1024;
/// `FIELDS_MAX`.
const CAMPOS: usize = 30;
/// `FIELD_NAME_MAX`.
const NOMBRE_DE_CAMPO: usize = 100;
/// `FIELD_VALUE_MAX`.
const VALOR_DE_CAMPO: usize = 10_000;
/// `FOLDERS_MAX`.
const CARPETAS: usize = 500;
/// `FOLDER_DEPTH_MAX`.
const NIVELES: usize = 5;
/// `VIEWS_MAX`.
const VISTAS: usize = 50;
/// `TAG_COLORS_MAX`.
const COLORES: usize = 200;
/// `VAULT_NAME_MAX`.
const NOMBRE: usize = 100;

/// Lo que los datos de una copia pueden pasar de [`BOVEDA`] (`COPY_DATA_MARGIN_BYTES`): lo que añade abrir una bóveda que está justa.
pub(crate) const MARGEN: usize = 4 * 1024;
/// El nombre de una carpeta o de una vista (`ORGANIZE_NAME_MAX`). En lo que ya está en la bóveda no se mira.
const NOMBRE_DE_CARPETA: usize = 60;
/// El id de una entrada, en unidades UTF-16 (`MAX_ENTRY_ID_CHARS`).
const ID: usize = 1024;
/// Un adjunto, sin cifrar (`MAX_ATTACHMENT_BYTES`).
const ADJUNTO: i64 = 5 * 1024 * 1024;
/// Todos los de una bóveda (`MAX_ATTACHMENTS_TOTAL_BYTES`).
const ADJUNTOS: i64 = 50 * 1024 * 1024;

const DIA: i64 = 24 * 60 * 60 * 1000;
/// Lo que está una entrada en la papelera (`TRASH_MS`).
const PAPELERA: i64 = 30 * DIA;
/// `TRASH_CLOCK_JUMP_MS`: un salto del reloj así se toma por un reloj adelantado.
const SALTO: i64 = 2 * DIA;

/// Por qué no se importa una copia: el detalle de [`Codigo::CopiaConMalaForma`], que cruza el puente y no cambia.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum MalaCopia {
    /// `COPY_DAMAGED`.
    Danada = 0,
    /// `SEVERAL_IDENTITIES`.
    Identidades = 1,
    /// `ATTACHMENTS_TOTAL_TOO_BIG`.
    Adjuntos = 2,
    /// `JSON_HAS_ATTACHMENTS`.
    SinArchivos = 3,
}

/// El límite que no se cumple. Su número es el detalle que cruza el puente, y no cambia; al lado, su texto de la 2.1.2.
///
/// El 6 es de `HISTORY_TOO_BIG`, que aquí no puede pasar: el historial se recorta antes de mirar nada.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum Limite {
    /// `VAULT_TOO_BIG`.
    Boveda = 1,
    /// `ENTRY_TOO_BIG`.
    Entrada = 2,
    /// `TOO_MANY_FIELDS`.
    Campos = 3,
    /// `FIELD_NAME_TOO_LONG`.
    NombreDeCampo = 4,
    /// `FIELD_VALUE_TOO_LONG`.
    ValorDeCampo = 5,
    /// `TOO_MANY_FOLDERS`.
    Carpetas = 7,
    /// `FOLDERS_TOO_DEEP`.
    Niveles = 8,
    /// `FOLDER_CYCLE`.
    CarpetaEnSiMisma = 9,
    /// `TOO_MANY_VIEWS`.
    Vistas = 10,
    /// `TOO_MANY_TAG_COLORS`.
    Colores = 11,
    /// `ORGANIZE_DAMAGED`: dos carpetas o dos vistas con el mismo id.
    Repetida = 12,
    /// `VAULT_NAME_TOO_LONG`.
    Nombre = 13,
}

/// Por qué no se puede guardar un estado. El estado y el almacén se quedan como estaban.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum NoAjusta {
    NoCabe(Limite),
    SinMemoria,
    /// Un índice que no lleva a ninguna entrada. No debe pasar.
    Interno,
}

impl From<Codigo> for NoAjusta {
    fn from(c: Codigo) -> Self {
        match c {
            Codigo::SinMemoria => Self::SinMemoria,
            _ => Self::Interno,
        }
    }
}

/// Lo que ha hecho [`vaciar_caducadas`].
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) struct Vaciado {
    /// Las entradas que han salido de la papelera para siempre.
    pub(crate) quitadas: usize,
    /// Si no se ha quitado ninguna porque el reloj parece adelantado.
    pub(crate) saltada: bool,
}

/// Deja `nuevo` como se puede guardar en lugar de `antes` (`fittedForSave`): quita del historial lo que no cabe, lo más viejo
/// primero, y mira los límites.
///
/// Los de una entrada no se miran en las que ya estaban igual en `antes`, o solo han cambiado de carpeta, de último uso o de
/// papelera: una entrada de la 1.4.3 puede pasar de 64 KiB, y su bóveda tiene que seguir guardándose.
pub(crate) fn ajustar(
    almacen: &mut Vec<Hueco>,
    nuevo: &mut Estado,
    antes: Option<&Estado>,
) -> Result<(), NoAjusta> {
    ajustar_a(almacen, nuevo, antes, BOVEDA)
}

/// [`ajustar`], con otro tope para la bóveda entera: con el suyo, los tests del borde serían de 24 MiB cada uno.
pub(crate) fn ajustar_a(
    almacen: &mut Vec<Hueco>,
    nuevo: &mut Estado,
    antes: Option<&Estado>,
    tope: usize,
) -> Result<(), NoAjusta> {
    let conservadas = conservadas(almacen, &nuevo.orden, antes)?;
    // El primer límite que no cumple una de las que se miran.
    let mut limite = None;
    let datos = DatosRef {
        almacen,
        orden: &nuevo.orden,
        organizacion: &nuevo.organizacion,
    };
    let recorte = Recorte::elegir(&datos, tope, false, |sitio, e, tamano| {
        if limite.is_none() && !conservadas[sitio] {
            limite = limite_de_ficha(&e.ficha, tamano);
        }
    })?;
    comprobar_organizacion(&nuevo.organizacion)?;
    if let Some(limite) = limite {
        return Err(NoAjusta::NoCabe(limite));
    }
    // Si sin historial cabe, lo que se ha quitado basta: o se ha llegado a lo que sobraba, o no queda ninguna versión.
    if recorte.sin_historial > tope {
        return Err(NoAjusta::NoCabe(Limite::Boveda));
    }
    let recortada = |sitio, e: &Entrada| (0..e.historial.len()).any(|n| !recorte.queda(sitio, n));
    let mut recortadas = 0;
    for (sitio, i) in nuevo.orden.iter().enumerate() {
        recortadas += usize::from(recortada(sitio, en(almacen, *i)?));
    }
    sustituir(almacen, &mut nuevo.orden, recortadas, |sitio, e| {
        if recortada(sitio, e) {
            e.copiar(|n| recorte.queda(sitio, n)).map(Some)
        } else {
            Ok(None)
        }
    })?;
    Ok(())
}

/// Pasa a la versión 4 los datos de una copia de antes de la 2.0, en el sitio: `upgraded`, sin la etiqueta de la bóveda, que pone antes
/// quien llama porque cuenta en el tamaño, y `fitted` (R87). Las contraseñas antiguas de una entrada sin historial pasan a ser sus
/// versiones, y del historial se quita lo que no cabe, lo más viejo primero.
///
/// No mira ningún límite ni rechaza nada: si ni sin historial cabe, lo deja sin historial, y lo dice después quien mira la copia. Solo
/// falla sin memoria, y entonces los `datos` pueden quedar a medias: quien llama los suelta.
pub(crate) fn pasar_a_version_4(datos: &mut Datos) -> Result<(), Codigo> {
    pasar_a_version_4_a(datos, BOVEDA)
}

/// [`pasar_a_version_4`], con otro tope para la bóveda entera, como [`ajustar_a`].
pub(crate) fn pasar_a_version_4_a(datos: &mut Datos, tope: usize) -> Result<(), Codigo> {
    // Se decide todo antes de crear ninguna versión: cada una copia los textos de su entrada.
    let recorte = Recorte::elegir(&datos.prestados(), tope, true, |_, _, _| {})?;
    for (sitio, i) in datos.orden.iter().enumerate() {
        let hueco = usize::try_from(*i).ok();
        let hueco = hueco.and_then(|i| datos.almacen.get_mut(i));
        let e = hueco.and_then(|h| h.0.as_mut()).ok_or(Codigo::Interno)?;
        let Some(antiguas) = sin_pasar(e) else {
            dejar(&mut e.historial, |n| recorte.queda(sitio, n))?;
            continue;
        };
        let quedan = || {
            (0..)
                .zip(antiguas)
                .filter(|(n, _)| recorte.queda(sitio, *n))
        };
        let mut historial = Vec::new();
        let cuantas = quedan().count();
        if cuantas > 0 {
            reservar(&mut historial, cuantas)?;
        }
        for (_, antigua) in quedan() {
            let mut version = sin_contrasenas_antiguas(&e.ficha)?;
            con_la_antigua(&mut version, antigua)?;
            historial.push(version);
        }
        e.historial = historial;
    }
    Ok(())
}

/// Las contraseñas antiguas que aún no están en el historial de `e`: si ya tiene uno, no se le añade nada.
fn sin_pasar(e: &Entrada) -> Option<&[ContrasenaAntigua]> {
    (e.historial.is_empty() && !e.ficha.contrasenas.is_empty()).then_some(&e.ficha.contrasenas)
}

/// La ficha de una entrada como versión, a falta de la contraseña y la fecha que le pone [`con_la_antigua`].
fn sin_contrasenas_antiguas(f: &Ficha) -> Result<Version, Codigo> {
    Ok(Version {
        guardada: 0,
        ficha: f.copiar_sin_antiguas()?,
    })
}

fn con_la_antigua(v: &mut Version, antigua: &ContrasenaAntigua) -> Result<(), Codigo> {
    v.guardada = antigua.cambiada;
    v.ficha.contrasena = antigua.contrasena.copiar()?;
    Ok(())
}

/// Qué versiones se quedan en el historial de unos datos para que quepan. Es lo que tienen en común [`ajustar`] y
/// [`pasar_a_version_4`], que hacen cada una lo suyo con ello (R87).
struct Recorte {
    versiones: Versiones,
    /// Dónde empiezan en `versiones` las de cada entrada.
    tramos: Vec<usize>,
    /// Lo que ocupan los datos sin ninguna versión.
    sin_historial: usize,
}

impl Recorte {
    /// Mide los datos y elige; con `pasar`, contando como versiones las contraseñas de [`sin_pasar`]. A `mira` le llega cada entrada con
    /// su sitio en el orden y lo que ocupa sin su historial ni la fecha de su contraseña.
    fn elegir(
        d: &DatosRef<'_>,
        tope: usize,
        pasar: bool,
        mut mira: impl FnMut(usize, &Entrada, usize),
    ) -> Result<Self, Codigo> {
        let antiguas = |e| if pasar { sin_pasar(e) } else { None };
        let mut cuantas = 0;
        for i in d.orden {
            let e = en(d.almacen, *i)?;
            cuantas += antiguas(e).map_or(e.historial.len(), <[_]>::len);
        }
        let mut versiones = Versiones::nuevas(cuantas)?;
        let mut tramos = Vec::new();
        if !d.orden.is_empty() {
            reservar(&mut tramos, d.orden.len())?;
        }
        // Lo que suman las entradas, sin su historial y con él.
        let (mut sin, mut con) = (0usize, 0usize);
        for (sitio, i) in d.orden.iter().enumerate() {
            let e = en(d.almacen, *i)?;
            let (tamano, fecha) = medir_sin_historial(e)?;
            tramos.push(versiones.medidas.len());
            let (quedan, suman) = match antiguas(e) {
                Some(antiguas) => versiones.anadir_antiguas(&e.ficha, antiguas)?,
                None => versiones.anadir_historial(&e.historial)?,
            };
            sin = sin.saturating_add(tamano);
            con = con
                .saturating_add(tamano)
                .saturating_add(medir_lista("history", quedan, suman));
            mira(sitio, e, tamano - fecha);
        }
        let resto = medir_organizacion(d.organizacion)?;
        let entera = |entradas| {
            let lista = medir_lista("entries", d.orden.len(), entradas);
            // Sin nada más en los datos (`{}`), la lista no lleva la coma de delante.
            let coma = usize::from(lista > 0 && resto == 2);
            lista.saturating_add(resto) - coma
        };
        versiones.quitar_viejas(entera(con).saturating_sub(tope));
        Ok(Self {
            versiones,
            tramos,
            sin_historial: entera(sin),
        })
    }

    /// Si se queda la versión `n` de la entrada que está en `sitio`.
    fn queda(&self, sitio: usize, n: usize) -> bool {
        self.versiones.medidas[self.tramos[sitio] + n].tamano > 0
    }
}

/// Quita del historial de `e`, que aún no está en ningún almacén, lo que no cabe en el de una entrada (`fittedHistory`).
pub(super) fn recortar_historial(e: &mut Entrada) -> Result<(), Codigo> {
    let mut versiones = Versiones::nuevas(e.historial.len())?;
    versiones.anadir_historial(&e.historial)?;
    dejar(&mut e.historial, |n| versiones.medidas[n].tamano > 0)
}

/// Deja en `historial` las versiones que diga `queda`. Si quita alguna, en otra lista del tamaño justo: `retain` dejaría reservado el
/// sitio de todas, y en una copia hecha a mano pueden ser miles por entrada.
fn dejar(historial: &mut Vec<Version>, queda: impl Fn(usize) -> bool) -> Result<(), Codigo> {
    let quedan = (0..historial.len()).filter(|n| queda(*n)).count();
    if quedan == historial.len() {
        return Ok(());
    }
    let mut otra = Vec::new();
    if quedan > 0 {
        reservar(&mut otra, quedan)?;
    }
    let todas = (0..).zip(core::mem::take(historial));
    otra.extend(todas.filter(|(n, _)| queda(*n)).map(|(_, v)| v));
    *historial = otra;
    Ok(())
}

/// Una versión del historial, medida. Su tamaño es 0 si se quita.
struct Medida {
    guardada: i64,
    tamano: usize,
}

/// Las versiones de una o de más entradas. Cada una se mide una vez, aquí, y sus tamaños dan los de las listas sin volver a
/// escribirlas (RT-29).
struct Versiones {
    medidas: Vec<Medida>,
    /// Los índices de `medidas`, cada entrada con los suyos seguidos y de la versión más vieja a la más nueva; con la misma fecha,
    /// en su orden.
    viejas: Vec<usize>,
}

impl Versiones {
    /// Con sitio para `cuantas`.
    fn nuevas(cuantas: usize) -> Result<Self, Codigo> {
        let (mut medidas, mut viejas) = (Vec::new(), Vec::new());
        if cuantas > 0 {
            reservar(&mut medidas, cuantas)?;
            reservar(&mut viejas, cuantas)?;
        }
        Ok(Self { medidas, viejas })
    }

    fn anadir_historial(&mut self, historial: &[Version]) -> Result<(usize, usize), Codigo> {
        let fechas = historial.iter().map(|v| v.guardada);
        self.anadir(fechas, |n| medir_version(&historial[n]))
    }

    /// Las que darían las contraseñas `antiguas` de `f`, sin crearlas: para medirlas basta una, a la que se le cambia la contraseña.
    fn anadir_antiguas(
        &mut self,
        f: &Ficha,
        antiguas: &[ContrasenaAntigua],
    ) -> Result<(usize, usize), Codigo> {
        let mut version = sin_contrasenas_antiguas(f)?;
        self.anadir(antiguas.iter().map(|c| c.cambiada), |n| {
            con_la_antigua(&mut version, &antiguas[n])?;
            medir_version(&version)
        })
    }

    /// Mide las de una entrada, que tienen esas `fechas`, y quita las que no caben en ella. Da cuántas quedan y lo que suman.
    fn anadir(
        &mut self,
        fechas: impl Iterator<Item = i64>,
        mut mide: impl FnMut(usize) -> Result<usize, Codigo>,
    ) -> Result<(usize, usize), Codigo> {
        let desde = self.medidas.len();
        for guardada in fechas {
            poner(&mut self.viejas, self.medidas.len())?;
            poner(
                &mut self.medidas,
                Medida {
                    guardada,
                    tamano: 0,
                },
            )?;
        }
        let medidas = &mut self.medidas;
        let viejas = &mut self.viejas[desde..];
        // Sin reservar: `sort_by_key`, que no cambia el orden de las iguales, reserva, y sin memoria cierra la app.
        viejas.sort_unstable_by_key(|&i| (medidas[i].guardada, i));
        let caben = &viejas[viejas.len().saturating_sub(VERSIONES)..];
        let (mut quedan, mut suman) = (caben.len(), 0usize);
        for &i in caben {
            medidas[i].tamano = mide(i - desde)?;
            suman = suman.saturating_add(medidas[i].tamano);
        }
        for &i in caben {
            // Los corchetes y las comas.
            if suman.saturating_add(quedan + 1) <= HISTORIAL {
                break;
            }
            suman -= medidas[i].tamano;
            medidas[i].tamano = 0;
            quedan -= 1;
        }
        Ok((quedan, suman))
    }

    /// Quita las más viejas de todas, sean de la entrada que sean, hasta soltar `sobra`. Cada una cuenta con una coma, también la
    /// última de su entrada, con la que se va además el nombre de la lista: así lo hace la 2.1.2.
    fn quitar_viejas(&mut self, mut sobra: usize) {
        let medidas = &mut self.medidas;
        if sobra > 0 {
            self.viejas
                .sort_unstable_by_key(|&i| (medidas[i].guardada, i));
        }
        for &i in &self.viejas {
            if sobra == 0 {
                break;
            }
            if medidas[i].tamano > 0 {
                sobra = sobra.saturating_sub(medidas[i].tamano + 1);
                medidas[i].tamano = 0;
            }
        }
    }
}

/// La entrada del hueco `i`.
pub(super) fn en(almacen: &[Hueco], i: u32) -> Result<&Entrada, Codigo> {
    let hueco = usize::try_from(i).ok().and_then(|i| almacen.get(i));
    hueco.and_then(|h| h.0.as_ref()).ok_or(Codigo::Interno)
}

/// Pone en `orden` lo que `copia` dé de cada entrada, en huecos del almacén que no son de ninguna, sin tocar las que había: son
/// `cuantas`. Todo se reserva antes de cambiar `orden`; si algo falla, los huecos ocupados quedan libres otra vez.
pub(super) fn sustituir(
    almacen: &mut Vec<Hueco>,
    orden: &mut [u32],
    cuantas: usize,
    mut copia: impl FnMut(usize, &Entrada) -> Result<Option<Entrada>, Codigo>,
) -> Result<(), Codigo> {
    if cuantas == 0 {
        return Ok(());
    }
    let huecos = almacen.len();
    let libres = almacen.iter().filter(|h| h.0.is_none()).count();
    // Cada sitio de `orden` que cambia, con su hueco nuevo.
    let mut puestas = Vec::new();
    reservar(&mut puestas, cuantas)?;
    if cuantas > libres {
        reservar(almacen, cuantas - libres)?;
    }
    let mut libre = 0;
    let mut una = |almacen: &mut Vec<Hueco>, sitio: usize, i: u32| {
        let Some(e) = copia(sitio, en(almacen, i)?)? else {
            return Ok(None);
        };
        while almacen.get(libre).is_some_and(|h| h.0.is_some()) {
            libre += 1;
        }
        let i = u32::try_from(libre).map_err(|_| Codigo::Interno)?;
        match almacen.get_mut(libre) {
            Some(hueco) => hueco.0 = Some(e),
            None => poner(almacen, Hueco(Some(e)))?,
        }
        Ok(Some(i))
    };
    let mut hecho = Ok(());
    for (sitio, i) in orden.iter().enumerate() {
        match una(almacen, sitio, *i) {
            Ok(None) => {}
            // Hay sitio: `copia` da `cuantas`.
            Ok(Some(i)) => puestas.push((sitio, i)),
            Err(c) => hecho = Err(c),
        }
        if hecho.is_err() {
            break;
        }
    }
    for (sitio, i) in puestas {
        if hecho.is_ok() {
            orden[sitio] = i;
        } else if let Some(hueco) = usize::try_from(i).ok().and_then(|i| almacen.get_mut(i)) {
            hueco.0 = None;
        }
    }
    if hecho.is_err() {
        almacen.truncate(huecos);
    }
    hecho
}

/// De cada entrada de `orden`, si no se le miran los límites porque en `antes` ya estaba igual, o solo ha cambiado de sitio. Con
/// un id repetido, basta con que una lo esté.
fn conservadas(
    almacen: &[Hueco],
    orden: &[u32],
    antes: Option<&Estado>,
) -> Result<Vec<bool>, Codigo> {
    let mut conservadas = Vec::new();
    if orden.is_empty() {
        return Ok(conservadas);
    }
    reservar(&mut conservadas, orden.len())?;
    let Some(antes) = antes.filter(|a| !a.orden.is_empty()) else {
        conservadas.resize(orden.len(), false);
        return Ok(conservadas);
    };
    let mut huecos = Vec::new();
    reservar(&mut huecos, antes.orden.len())?;
    huecos.extend_from_slice(&antes.orden);
    huecos.sort_unstable();
    // Por su id; con el mismo, por su sitio: vale la última, como en la 2.1.2.
    let mut por_id = Vec::new();
    reservar(&mut por_id, antes.orden.len())?;
    for (sitio, i) in antes.orden.iter().enumerate() {
        por_id.push((en(almacen, *i)?, sitio));
    }
    por_id.sort_unstable_by(|(a, i), (b, j)| a.ficha.id.comparar(&b.ficha.id).then(i.cmp(j)));
    let mut ids: Vec<&Texto> = Vec::new();
    reservar(&mut ids, orden.len())?;
    for i in orden {
        let e = en(almacen, *i)?;
        let id = &e.ficha.id;
        let conservada = huecos.binary_search(i).is_ok() || {
            let hasta = por_id.partition_point(|(a, _)| a.ficha.id.comparar(id).is_le());
            let ultima = hasta.checked_sub(1).map(|i| por_id[i].0);
            ultima.is_some_and(|a| e.igual_salvo_sitio(a))
        };
        conservadas.push(conservada);
        if conservada {
            ids.push(id);
        }
    }
    if ids.len() < orden.len() {
        ids.sort_unstable_by(|a, b| a.comparar(b));
        for (i, conservada) in orden.iter().zip(&mut conservadas) {
            let id = &en(almacen, *i)?.ficha.id;
            *conservada = *conservada || ids.binary_search_by(|a| a.comparar(id)).is_ok();
        }
    }
    Ok(conservadas)
}

/// En puntos de código, como `codePointCount`: un sustituto suelto es uno.
fn largo(t: &Texto) -> usize {
    caracteres(t.unidades()).count()
}

/// El límite de una entrada que no se cumple (`entryLimitProblem`), con su `tamano` ya medido, sin el historial ni la fecha de su
/// contraseña.
fn limite_de_ficha(f: &Ficha, tamano: usize) -> Option<Limite> {
    if f.campos.len() > CAMPOS {
        Some(Limite::Campos)
    } else if f.campos.iter().any(|c| largo(&c.nombre) > NOMBRE_DE_CAMPO) {
        Some(Limite::NombreDeCampo)
    } else if f.campos.iter().any(|c| largo(&c.valor) > VALOR_DE_CAMPO) {
        Some(Limite::ValorDeCampo)
    } else {
        (tamano > ENTRADA).then_some(Limite::Entrada)
    }
}

/// Todo lo que se mira de los datos de una copia ya pasados a la versión 4 (`checkCopyData`), en su orden: la estructura, el tamaño y
/// las entradas. No es lo que mira [`ajustar`] (R87): aquí no se recorta nada ni se miran los 64 KiB de una entrada.
///
/// Solo falla sin memoria; si la copia no vale, da por qué.
pub(crate) fn comprobar_copia(
    datos: &Datos,
    con_adjuntos: bool,
) -> Result<Option<MalaCopia>, Codigo> {
    let d = datos.prestados();
    let o = d.organizacion;
    match comprobar_organizacion(o) {
        Ok(()) => {}
        Err(NoAjusta::NoCabe(_)) => return Ok(Some(MalaCopia::Danada)),
        Err(NoAjusta::SinMemoria) => return Err(Codigo::SinMemoria),
        Err(NoAjusta::Interno) => return Err(Codigo::Interno),
    }
    let mut nombres = o.carpetas.iter().map(|c| &c.nombre);
    let mut de_vistas = o.vistas.iter().map(|v| &v.nombre);
    let largo_de_mas = |n: &Texto| largo(n) > NOMBRE_DE_CARPETA;
    if nombres.any(largo_de_mas)
        || de_vistas.any(largo_de_mas)
        || !(o.etiqueta.es_vacio() || es_etiqueta(&o.etiqueta))
        || medir_datos(&d)? > BOVEDA + MARGEN
    {
        return Ok(Some(MalaCopia::Danada));
    }
    let entradas = || d.orden.iter().map(|i| en(d.almacen, *i));
    // Las etiquetas que sobran se suman otra vez (R80): `comprobar_forma` no cuenta las del historial de una versión 3.
    let (mut sobran, mut identidades) = (0u64, 0usize);
    for e in entradas() {
        let e = e?;
        let fichas = core::iter::once(&e.ficha).chain(e.historial.iter().map(|v| &v.ficha));
        for f in fichas {
            sobran = sobran.saturating_add((f.etiquetas.len() as u64).saturating_sub(ETIQUETAS));
        }
        identidades += usize::from(e.ficha.tipo == Tipo::Identidad && e.ficha.borrada.is_none());
    }
    if sobran > LISTA {
        return Ok(Some(MalaCopia::Danada));
    }
    if identidades > 1 {
        return Ok(Some(MalaCopia::Identidades));
    }
    if entradas_danadas(&d)? {
        return Ok(Some(MalaCopia::Danada));
    }
    let mut suma = 0i64;
    let mut hay = false;
    for e in entradas() {
        for a in &e?.adjuntos {
            if !(0..=ADJUNTO).contains(&a.tamano) {
                return Ok(Some(MalaCopia::Danada));
            }
            suma = suma.saturating_add(a.tamano);
            hay = true;
        }
    }
    Ok(if suma > ADJUNTOS {
        Some(MalaCopia::Adjuntos)
    } else if hay && !con_adjuntos {
        Some(MalaCopia::SinArchivos)
    } else {
        None
    })
}

/// Si alguna entrada trae un id malo o repetido, algo que su tipo no lleva o unos campos que no valen.
fn entradas_danadas(d: &DatosRef<'_>) -> Result<bool, Codigo> {
    let mut ids = Vec::new();
    if !d.orden.is_empty() {
        reservar(&mut ids, d.orden.len())?;
    }
    for i in d.orden {
        let e = en(d.almacen, *i)?;
        let id = &e.ficha.id;
        let de_control = |u: u16| matches!(u, 0..=0x1F | 0x7F..=0x9F);
        if id.es_vacio() || id.unidades().len() > ID || id.unidades().any(de_control) {
            return Ok(true);
        }
        if e.ficha.tipo.es_personal() && !(e.adjuntos.is_empty() && e.ficha.contrasenas.is_empty())
        {
            return Ok(true);
        }
        if campos_danados(&e.ficha)? {
            return Ok(true);
        }
        for v in &e.historial {
            if campos_danados(&v.ficha)? {
                return Ok(true);
            }
        }
        ids.push(id);
    }
    ids.sort_unstable_by(|a, b| a.comparar(b));
    Ok(ids.windows(2).any(|p| p[0].comparar(p[1]).is_eq()))
}

/// Los topes de los campos y ningún id repetido (`fieldsDamaged`).
fn campos_danados(f: &Ficha) -> Result<bool, Codigo> {
    if f.campos.is_empty() {
        return Ok(false);
    }
    if limite_de_ficha(f, 0).is_some() {
        return Ok(true);
    }
    match por_id(f.campos.iter().map(|c| &c.id)) {
        Ok(_) => Ok(false),
        Err(NoAjusta::NoCabe(_)) => Ok(true),
        Err(NoAjusta::SinMemoria) => Err(Codigo::SinMemoria),
        Err(NoAjusta::Interno) => Err(Codigo::Interno),
    }
}

/// Si es una etiqueta de bóveda como las que escribe la app (`isVaultTag`): 32 cifras hexadecimales en minúsculas, de ASCII.
fn es_etiqueta(t: &Texto) -> bool {
    let cifra = |u: u16| matches!(u8::try_from(u), Ok(b'0'..=b'9' | b'a'..=b'f'));
    t.unidades().len() == 32 && t.unidades().all(cifra)
}

/// Los límites de las carpetas, las vistas, los colores y el nombre (`checkStructure`). Una carpeta cuya madre no está es de las
/// de arriba.
pub(super) fn comprobar_organizacion(o: &Organizacion) -> Result<(), NoAjusta> {
    for (cuantos, tope, limite) in [
        (o.carpetas.len(), CARPETAS, Limite::Carpetas),
        (o.vistas.len(), VISTAS, Limite::Vistas),
        (o.colores.len(), COLORES, Limite::Colores),
        (largo(&o.nombre), NOMBRE, Limite::Nombre),
    ] {
        if cuantos > tope {
            return Err(NoAjusta::NoCabe(limite));
        }
    }
    let carpetas = por_id(o.carpetas.iter().map(|c| &c.id))?;
    por_id(o.vistas.iter().map(|v| &v.id))?;
    // Dónde está la madre de cada una.
    let mut madres = Vec::new();
    if !carpetas.is_empty() {
        reservar(&mut madres, carpetas.len())?;
    }
    for c in &o.carpetas {
        let madre = c.madre.as_ref();
        let madre = madre.and_then(|m| carpetas.binary_search_by(|(id, _)| id.comparar(m)).ok());
        madres.push(madre.map(|i| carpetas[i].1));
    }
    let mut hondas = false;
    for c in 0..madres.len() {
        let (mut niveles, mut sube) = (1, madres[c]);
        while let Some(madre) = sube {
            niveles += 1;
            // Ha pasado por más de las que hay: da vueltas.
            if niveles > madres.len() {
                return Err(NoAjusta::NoCabe(Limite::CarpetaEnSiMisma));
            }
            sube = madres[madre];
        }
        hondas |= niveles > NIVELES;
    }
    if hondas {
        return Err(NoAjusta::NoCabe(Limite::Niveles));
    }
    Ok(())
}

/// Los `ids`, ordenados y cada uno con su sitio; si hay dos iguales, [`Limite::Repetida`].
fn por_id<'a>(
    ids: impl ExactSizeIterator<Item = &'a Texto>,
) -> Result<Vec<(&'a Texto, usize)>, NoAjusta> {
    let mut v = Vec::new();
    if ids.len() > 0 {
        reservar(&mut v, ids.len())?;
    }
    for (sitio, id) in ids.enumerate() {
        v.push((id, sitio));
    }
    v.sort_unstable_by(|(a, _), (b, _)| a.comparar(b));
    if v.windows(2).any(|p| p[0].0.comparar(p[1].0).is_eq()) {
        return Err(NoAjusta::NoCabe(Limite::Repetida));
    }
    Ok(v)
}

/// Al abrir a la hora `ahora`, quita las entradas que llevan más de 30 días en la papelera (`purgedTrash`) y apunta la apertura.
///
/// Si el reloj parece adelantado, porque `ahora` pasa en más de 2 días tanto de la última apertura como de `marca`, no quita
/// ninguna; pero nunca dos veces seguidas. Una borrada en el futuro cuenta desde `ahora`.
///
/// `marca` es la de la papelera (`trashClockMark`), nunca la de la huella: esa ya la ha subido el arranque de la app.
///
/// Las restas dan la vuelta, como en Kotlin: las horas pueden ser las que sean.
pub(crate) fn vaciar_caducadas(
    almacen: &mut Vec<Hueco>,
    e: &mut Estado,
    ahora: i64,
    marca: i64,
) -> Result<Vaciado, Codigo> {
    let salto = |desde: i64| ahora.wrapping_sub(desde) > SALTO;
    let saltada =
        salto(e.organizacion.ultima_apertura) && salto(marca) && !e.organizacion.papelera_saltada;
    let futura = |e: &Entrada| e.ficha.borrada.is_some_and(|b| b > ahora);
    let mut futuras = 0;
    for i in &e.orden {
        futuras += usize::from(futura(en(almacen, *i)?));
    }
    sustituir(almacen, &mut e.orden, futuras, |_, e| {
        if !futura(e) {
            return Ok(None);
        }
        let mut copia = e.copiar(|_| true)?;
        copia.ficha.borrada = Some(ahora);
        Ok(Some(copia))
    })?;
    // De aquí en adelante, nada falla.
    let habia = e.orden.len();
    if !saltada {
        e.orden.retain(|i| {
            let borrada = en(almacen, *i).ok().and_then(|e| e.ficha.borrada);
            borrada.is_none_or(|b| ahora.wrapping_sub(b) <= PAPELERA)
        });
    }
    e.organizacion.ultima_apertura = ahora;
    e.organizacion.papelera_saltada = saltada;
    Ok(Vaciado {
        quitadas: habia - e.orden.len(),
        saltada,
    })
}

#[cfg(test)]
mod tests {
    use super::{
        BOVEDA, DIA, Limite, NoAjusta, Vaciado, ajustar, ajustar_a, pasar_a_version_4,
        pasar_a_version_4_a, vaciar_caducadas,
    };
    use crate::asignador::pruebas::{borrados, fallando_la, sin_borrar};
    use crate::boveda::json_escribir::{escribir_datos, medidas};
    use crate::boveda::json_leer::leer_datos;
    use crate::boveda::modelo::{Datos, DatosRef, Estado, Hueco};
    use crate::error::Codigo;

    /// Un almacén y un estado suyo.
    struct Caso {
        almacen: Vec<Hueco>,
        estado: Estado,
    }

    fn leer(json: &str) -> Caso {
        let d = leer_datos(json.as_bytes(), 4).expect("se lee");
        Caso {
            almacen: d.almacen,
            estado: Estado::nuevo(d.orden, d.organizacion),
        }
    }

    impl Caso {
        /// Otro estado sobre el mismo almacén. Todas sus entradas ocupan huecos nuevos, como las que llegan en un JSON.
        fn otro(&mut self, json: &str) -> Estado {
            let otro = leer(json);
            let base = u32::try_from(self.almacen.len()).expect("cabe");
            self.almacen.extend(otro.almacen);
            let mut estado = otro.estado;
            estado.orden.iter_mut().for_each(|i| *i += base);
            estado
        }

        fn json(&self) -> String {
            escrito(&self.almacen, &self.estado)
        }

        fn ajustar(&mut self) -> Result<(), NoAjusta> {
            ajustar(&mut self.almacen, &mut self.estado, None)
        }

        /// Las fechas del historial de la entrada `n`.
        fn fechas(&self, n: usize) -> Vec<i64> {
            let en = usize::try_from(self.estado.orden[n]).expect("cabe");
            let e = self.almacen[en].0.as_ref().expect("está");
            e.historial.iter().map(|v| v.guardada).collect()
        }
    }

    fn escrito(almacen: &[Hueco], e: &Estado) -> String {
        let d = DatosRef {
            almacen,
            orden: &e.orden,
            organizacion: &e.organizacion,
        };
        let bytes = escribir_datos(&d).expect("se escribe");
        String::from_utf8(bytes.to_vec()).expect("es UTF-8")
    }

    fn nota(id: &str, mas: &str) -> String {
        format!(r#"{{"id":"{id}","type":"NOTE","title":"t","createdAt":0,"updatedAt":0{mas}}}"#)
    }

    fn notas(largo: usize) -> String {
        format!(r#","notes":"{}""#, "x".repeat(largo))
    }

    fn version(guardada: i64, largo: usize) -> String {
        format!(
            r#"{{"savedAt":{guardada},"entry":{}}}"#,
            nota("v", &notas(largo))
        )
    }

    /// Un historial con las `fechas` dadas, con versiones de `largo` caracteres de notas.
    fn historial(fechas: impl Iterator<Item = i64>, largo: usize) -> String {
        let versiones: Vec<_> = fechas.map(|f| version(f, largo)).collect();
        format!(r#","history":[{}]"#, versiones.join(","))
    }

    fn boveda(entradas: &[String]) -> String {
        format!(r#"{{"entries":[{}]}}"#, entradas.join(","))
    }

    fn no_cabe(json: &str) -> Limite {
        match leer(json).ajustar() {
            Err(NoAjusta::NoCabe(limite)) => limite,
            otro => panic!("{otro:?}"),
        }
    }

    /// `fittedTrimsOldestHistoryFirst`: 20 versiones por entrada, y se quedan las más nuevas, en su orden.
    #[test]
    fn veinte_versiones() {
        let mut c = leer(&boveda(&[
            nota("a", &historial((1000..1025).rev(), 1)),
            nota("b", &historial((1000..1020).rev(), 1)),
        ]));
        c.ajustar().expect("cabe");
        assert_eq!(c.fechas(0), (1005..1025).rev().collect::<Vec<_>>());
        assert_eq!(c.fechas(1), (1000..1020).rev().collect::<Vec<_>>());
        // La que se recorta ocupa otro hueco; la de antes puede ser del disco, y la otra ni se copia.
        assert_eq!((&c.estado.orden[..], c.almacen.len()), (&[2, 1][..], 3));
        // De las que tienen la misma fecha se va la primera, también al mirar la bóveda entera.
        let fechas = [7, 1, 9, 1, 8].into_iter().chain(20..36);
        let mut c = leer(&boveda(&[nota("a", &historial(fechas, 1))]));
        c.ajustar().expect("cabe");
        let quedan = [7, 9, 1, 8].into_iter().chain(20..36);
        assert_eq!(c.fechas(0), quedan.collect::<Vec<_>>());
        let json = boveda(&[
            nota("a", &historial([3, 3].into_iter(), 1)),
            nota("b", &historial([3].into_iter(), 1)),
        ]);
        let mut c = leer(&json);
        ajustar_a(&mut c.almacen, &mut c.estado, None, json.len() - 1).expect("cabe");
        assert_eq!((c.fechas(0).len(), c.fechas(1).len()), (1, 1));
    }

    /// 64 KiB de historial por entrada, justos.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn sesenta_y_cuatro_kib_de_historial() {
        let mut c = leer(&boveda(&[nota(
            "b",
            &historial((2000..2010).rev(), 10_000),
        )]));
        c.ajustar().expect("cabe");
        assert_eq!(c.fechas(0), (2004..2010).rev().collect::<Vec<_>>());
        for (de_mas, quedan) in [(0, 2), (1, 1)] {
            let base = version(1, 30_000).len() + version(2, 0).len() + 3;
            let versiones = [version(1, 30_000), version(2, 64 * 1024 - base + de_mas)];
            assert_eq!(versiones.join(",").len() + 2, 64 * 1024 + de_mas);
            let mut c = leer(&boveda(&[nota(
                "a",
                &format!(r#","history":[{}]"#, versiones.join(",")),
            )]));
            c.ajustar().expect("cabe");
            assert_eq!(c.fechas(0).len(), quedan, "{de_mas}");
        }
        // Una sola que no cabe se va, y no queda historial.
        let mut c = leer(&boveda(&[nota("a", &historial([1].into_iter(), 70_000))]));
        c.ajustar().expect("cabe");
        assert_eq!(c.json(), boveda(&[nota("a", "")]));
    }

    /// Si la bóveda entera no cabe, se van las versiones más viejas de todas, sean de la entrada que sean.
    #[test]
    fn la_boveda_entera() {
        let de = |fechas: &[i64]| historial(fechas.iter().copied(), 100);
        let json = boveda(&[
            nota("a", &de(&[50, 10])),
            nota("b", &de(&[40, 30, 20])),
            nota("c", ""),
        ]);
        let una = version(10, 100).len() + 1;
        for (sobra, quedan) in [
            (0, [vec![50, 10], vec![40, 30, 20]]),
            (1, [vec![50], vec![40, 30, 20]]),
            (una, [vec![50], vec![40, 30, 20]]),
            (una + 1, [vec![50], vec![40, 30]]),
            (3 * una, [vec![50], vec![40]]),
            (3 * una + 1, [vec![50], vec![]]),
            // Sin ninguna versión se gana además lo que ocupaba la lista.
            (5 * una + 2 * 12, [vec![], vec![]]),
        ] {
            let mut c = leer(&json);
            ajustar_a(&mut c.almacen, &mut c.estado, None, json.len() - sobra).expect("cabe");
            assert_eq!([c.fechas(0), c.fechas(1)], quedan, "{sobra}");
            assert!(c.json().len() <= json.len() - sobra);
        }
        let mut c = leer(&json);
        let tope = json.len() - (5 * una + 2 * 12) - 1;
        let antes = c.estado.orden.clone();
        let r = ajustar_a(&mut c.almacen, &mut c.estado, None, tope);
        assert_eq!(r, Err(NoAjusta::NoCabe(Limite::Boveda)));
        assert_eq!(
            (c.estado.orden, c.almacen.len()),
            (antes, 3),
            "y no toca nada"
        );
    }

    /// Los 24 MiB de verdad (`fittedTrimsOldestHistoryFirst` y `vaultOverLimitIsRefusedWithText`).
    #[test]
    #[cfg_attr(miri, ignore = "24 MiB")]
    fn los_24_mib() {
        let entradas: Vec<_> = (0..400)
            .map(|i| {
                nota(
                    &format!("e{i}"),
                    &historial((i * 10..i * 10 + 6).rev(), 10_600),
                )
            })
            .collect();
        let mut c = leer(&boveda(&entradas));
        assert!(c.json().len() > BOVEDA);
        c.ajustar().expect("cabe");
        let queda = c.json().len();
        assert!(queda <= BOVEDA && queda > BOVEDA - 11_000);
        let quedan: Vec<_> = (0..400).flat_map(|n| c.fechas(n)).collect();
        let vieja = quedan.iter().copied().min().expect("hay");
        let mas_nuevas = (0..400)
            .flat_map(|i| i * 10..i * 10 + 6)
            .filter(|f| *f >= vieja)
            .count();
        assert_eq!(quedan.len(), mas_nuevas, "solo se van las más viejas");
        let grandes: Vec<_> = (0..410)
            .map(|i| nota(&format!("e{i}"), &notas(64_000)))
            .collect();
        assert_eq!(no_cabe(&boveda(&grandes)), Limite::Boveda);
    }

    /// Lo que se calcula sin escribirlo es lo que ocupa el JSON: con el tope justo no se quita nada, y con uno menos, no cabe.
    #[test]
    fn lo_que_mide_es_lo_que_se_escribe() {
        let todo = r#""folders":[{"id":"c","name":"n"}],"lastUnlockAt":-9223372036854775808,"vaultTag":"\u0001ñ""#;
        for json in [
            "{}".to_owned(),
            format!("{{{todo}}}"),
            boveda(&[nota("a", "")]),
            boveda(&[
                nota("a", ""),
                nota("b", r#","passwordChangedAt":-10"#),
                nota("c", ""),
            ]),
            format!(
                r#"{{"entries":[{},{}],{todo}}}"#,
                nota("a", r#","deletedAt":1"#),
                nota("€🔐", "")
            ),
        ] {
            let mut c = leer(&json);
            assert_eq!(c.json(), json);
            let Caso { almacen, estado } = &mut c;
            assert_eq!(
                ajustar_a(almacen, estado, None, json.len()),
                Ok(()),
                "{json}"
            );
            let r = ajustar_a(almacen, estado, None, json.len() - 1);
            assert_eq!(r, Err(NoAjusta::NoCabe(Limite::Boveda)), "{json}");
        }
    }

    /// RT-29: una versión se mide una sola vez, y las que sobran de 20, ninguna.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn cada_version_se_mide_una_vez() {
        let mut c = leer(&boveda(&[
            nota("a", &historial(0..25, 10_000)),
            nota("b", &historial(0..7, 10)),
        ]));
        let antes = medidas();
        ajustar_a(&mut c.almacen, &mut c.estado, None, 40_000).expect("cabe");
        assert_eq!(medidas() - antes, 27);
    }

    fn campo(nombre: &str, valor: &str) -> String {
        format!(r#"{{"id":"f","name":"{nombre}","kind":"TEXT","value":"{valor}"}}"#)
    }

    /// `checkLimitsRejectsTooManyFields`, con sus largos en puntos de código.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn los_limites_de_una_entrada() {
        let con = |campos: &[String]| {
            boveda(&[nota("a", &format!(r#","fields":[{}]"#, campos.join(",")))])
        };
        let muchos = |n| vec![campo("n", "v"); n];
        let (n100, v10000) = ("ñ".repeat(100), "😀".repeat(10_000));
        for bien in [con(&muchos(30)), con(&[campo(&n100, &v10000)])] {
            assert_eq!(leer(&bien).ajustar(), Ok(()));
        }
        assert_eq!(no_cabe(&con(&muchos(31))), Limite::Campos);
        let (n101, v10001) = ("😀".repeat(101), "😀".repeat(10_001));
        assert_eq!(no_cabe(&con(&[campo(&n101, "")])), Limite::NombreDeCampo);
        assert_eq!(no_cabe(&con(&[campo("n", &v10001)])), Limite::ValorDeCampo);
        // En su orden: el número, los nombres de todos y después los valores.
        let mal = [campo("n", &v10001), campo(&n101, "")];
        assert_eq!(no_cabe(&con(&mal)), Limite::NombreDeCampo);
        let mut mal = mal.to_vec();
        mal.extend(muchos(29));
        assert_eq!(no_cabe(&con(&mal)), Limite::Campos);
    }

    /// Los 64 KiB de una entrada, justos, sin contar su historial ni la fecha de su contraseña (`anEntryOf143JustUnderTheEntryCap…`).
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn sesenta_y_cuatro_kib_por_entrada() {
        let hueco = 64 * 1024 - nota("a", &notas(0)).len();
        let justa = nota("a", &notas(hueco));
        assert_eq!(justa.len(), 64 * 1024);
        let fecha = r#","passwordChangedAt":-9223372036854775808"#;
        for mas in [
            String::new(),
            fecha.to_owned(),
            historial(1..4, 100) + fecha,
        ] {
            let (cabe, no) = (notas(hueco) + &mas, notas(hueco + 1) + &mas);
            assert_eq!(leer(&boveda(&[nota("a", &cabe)])).ajustar(), Ok(()));
            assert_eq!(no_cabe(&boveda(&[nota("a", &no)])), Limite::Entrada);
        }
    }

    fn carpeta(id: &str, madre: Option<&str>) -> String {
        let madre = madre.map_or(String::new(), |m| format!(r#","parentId":"{m}""#));
        format!(r#"{{"id":"{id}","name":"n"{madre}}}"#)
    }

    /// `checkLimitsRejectsDeepFolders`, `checkLimitsRejectsCycles` y las repetidas.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn los_limites_de_las_carpetas() {
        let con = |c: &[String]| format!(r#"{{"folders":[{}]}}"#, c.join(","));
        let cadena = |n: usize| {
            let una = |i: usize| {
                carpeta(
                    &format!("f{i}"),
                    (i > 0).then(|| format!("f{}", i - 1)).as_deref(),
                )
            };
            (0..n).map(una).collect::<Vec<_>>()
        };
        let sueltas = |n: usize| {
            (0..n)
                .map(|i| carpeta(&format!("f{i}"), None))
                .collect::<Vec<_>>()
        };
        // La que dice una madre que no está es de las de arriba.
        for bien in [cadena(5), sueltas(500), vec![carpeta("a", Some("no"))]] {
            assert_eq!(leer(&con(&bien)).ajustar(), Ok(()));
        }
        assert_eq!(no_cabe(&con(&cadena(6))), Limite::Niveles);
        assert_eq!(no_cabe(&con(&cadena(500))), Limite::Niveles);
        let al_reves: Vec<_> = cadena(6).into_iter().rev().collect();
        assert_eq!(no_cabe(&con(&al_reves)), Limite::Niveles);
        assert_eq!(no_cabe(&con(&sueltas(501))), Limite::Carpetas);
        let si_misma = vec![carpeta("a", Some("a"))];
        let dos = vec![carpeta("a", Some("b")), carpeta("b", Some("a"))];
        let bajo_una = [
            ("r", None),
            ("a", Some("c")),
            ("b", Some("a")),
            ("c", Some("b")),
        ];
        let bajo_una = bajo_una.map(|(id, madre)| carpeta(id, madre)).to_vec();
        // Con una cadena larga antes, sigue siendo lo primero que se dice.
        let tras_larga = [cadena(6), si_misma.clone()].concat();
        for mal in [si_misma, dos, bajo_una, tras_larga] {
            assert_eq!(no_cabe(&con(&mal)), Limite::CarpetaEnSiMisma);
        }
        let repetida = [cadena(6), sueltas(1)].concat();
        assert_eq!(no_cabe(&con(&repetida)), Limite::Repetida);
    }

    /// Las vistas, los colores, el nombre y el orden en que se dicen.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn los_limites_de_lo_demas() {
        let vistas = |n: usize, repetida: bool| {
            let una = |i: usize| {
                format!(
                    r#"{{"id":"v{}","name":"n","filter":{{}}}}"#,
                    if repetida { 0 } else { i }
                )
            };
            format!(
                r#""views":[{}]"#,
                (0..n).map(una).collect::<Vec<_>>().join(",")
            )
        };
        let colores = |n: usize| {
            let uno = |i: usize| format!(r#""t{i}":"RED""#);
            format!(
                r#""tagColors":{{{}}}"#,
                (0..n).map(uno).collect::<Vec<_>>().join(",")
            )
        };
        let nombre = |n: usize| format!(r#""name":"{}""#, "😀".repeat(n));
        let carpetas = |n: usize| {
            let una = |i: usize| carpeta(&format!("f{i}"), None);
            format!(
                r#""folders":[{}]"#,
                (0..n).map(una).collect::<Vec<_>>().join(",")
            )
        };
        let con = |partes: &[String]| format!("{{{}}}", partes.join(","));
        let bien = [carpetas(500), vistas(50, false), colores(200), nombre(100)];
        assert_eq!(leer(&con(&bien)).ajustar(), Ok(()));
        let mut mal = [carpetas(501), vistas(51, true), colores(201), nombre(101)];
        for (i, limite) in [
            Limite::Carpetas,
            Limite::Vistas,
            Limite::Colores,
            Limite::Nombre,
        ]
        .into_iter()
        .enumerate()
        {
            assert_eq!(no_cabe(&con(&mal)), limite);
            mal[i] = [carpetas(500), vistas(50, true), colores(200), nombre(100)][i].clone();
        }
        assert_eq!(no_cabe(&con(&mal)), Limite::Repetida);
    }

    /// Una entrada que ya pasaba de los límites se conserva mientras no cambie más que de sitio. También la que llega entera por
    /// `reemplazarDatosTemporal`: ocupa otro hueco, y solo se sabe que es la misma comparándola.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn la_que_ya_era_grande() {
        let mas = |notas: &str| {
            format!(r#","tags":["x"],"folderId":"c","lastUsedAt":5,"notes":"{notas}""#)
        };
        let grande = nota("a", &mas(&"x".repeat(70_000)));
        let mut c = leer(&boveda(&[grande.clone(), nota("b", "")]));
        assert_eq!(
            c.ajustar(),
            Err(NoAjusta::NoCabe(Limite::Entrada)),
            "sin nada antes"
        );
        // El mismo hueco.
        let mut igual = Estado::nuevo(
            c.estado.orden.clone(),
            crate::boveda::modelo::Organizacion::vacia(),
        );
        assert_eq!(ajustar(&mut c.almacen, &mut igual, Some(&c.estado)), Ok(()));
        let mut prueba = |entradas: &[String]| {
            let mut otro = c.otro(&boveda(entradas));
            ajustar(&mut c.almacen, &mut otro, Some(&c.estado))
        };
        let no = Err(NoAjusta::NoCabe(Limite::Entrada));
        assert_eq!(
            prueba(core::slice::from_ref(&grande)),
            Ok(()),
            "sin cambios"
        );
        for (de, a) in [
            (r#""folderId":"c","#, ""),
            (r#""folderId":"c""#, r#""folderId":"d""#),
            (r#""lastUsedAt":5"#, r#""lastUsedAt":6"#),
            (r#""tags""#, r#""deletedAt":7,"tags""#),
        ] {
            assert_eq!(
                prueba(&[nota("b", ""), grande.replace(de, a)]),
                Ok(()),
                "{a}"
            );
        }
        for (de, a) in [
            (r#""tags":["x"]"#, r#""tags":["y"]"#),
            (r#""tags":["x"]"#, r#""tags":["x","y"]"#),
            (r#""updatedAt":0"#, r#""updatedAt":1"#),
            (r#""title":"t""#, r#""title":"T""#),
            (r#""tags""#, r#""passwordChangedAt":7,"tags""#),
            (
                r#""tags""#,
                r#""history":[{"savedAt":1,"entry":{"id":"a","type":"NOTE","title":"t","createdAt":0,"updatedAt":0}}],"tags""#,
            ),
            (
                r#""tags""#,
                r#""attachments":[{"id":"a","name":"n","size":1,"sha256":"s","key":"k"}],"tags""#,
            ),
            (
                r#""tags""#,
                r#""passwordHistory":[{"password":"p","changedAt":1}],"tags""#,
            ),
            (r#""id":"a""#, r#""id":"z""#),
        ] {
            assert_eq!(prueba(&[grande.replacen(de, a, 1)]), no, "{a}");
        }
        // Con un id repetido manda el id, como en la 2.1.2: si una se conserva, la otra no se mira.
        let otra = grande.replacen("xxxx", "yyyy", 1);
        assert_eq!(prueba(&[otra.clone(), grande]), Ok(()));
        assert_eq!(prueba(&[otra]), no);
    }

    /// Si el id repetido está en `antes`, vale la última, como en la 2.1.2: solo se conserva la que es igual a ella.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn el_id_repetido_en_lo_de_antes() {
        let (x, y) = (
            nota("a", &notas(70_000)),
            nota("a", &notas(70_000).replace('x', "y")),
        );
        let mut c = leer(&boveda(&[x.clone(), y.clone()]));
        let mut prueba = |entrada: String| {
            let mut otro = c.otro(&boveda(&[entrada]));
            ajustar(&mut c.almacen, &mut otro, Some(&c.estado))
        };
        assert_eq!(prueba(y), Ok(()));
        assert_eq!(prueba(x), Err(NoAjusta::NoCabe(Limite::Entrada)));
    }

    /// El mismo hueco es la misma entrada aunque haya otra con su id: al buscar por el id saldría la última.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn el_mismo_hueco_con_el_id_repetido() {
        let grande = nota("a", &notas(70_000));
        let c = &mut leer(&boveda(&[grande.clone(), grande.replace('x', "y")]));
        let mut una = Estado::nuevo(vec![0], crate::boveda::modelo::Organizacion::vacia());
        assert_eq!(ajustar(&mut c.almacen, &mut una, Some(&c.estado)), Ok(()));
    }

    /// La bóveda entera se mira siempre, y lo que se conserva también se recorta.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn la_que_se_conserva_se_recorta() {
        let vieja = nota("a", &(notas(70_000) + &historial(0..30, 10)));
        let mut c = leer(&boveda(&[vieja]));
        let mut mismo = Estado::nuevo(
            c.estado.orden.clone(),
            crate::boveda::modelo::Organizacion::vacia(),
        );
        let r = ajustar_a(&mut c.almacen, &mut mismo, Some(&c.estado), 60_000);
        assert_eq!(r, Err(NoAjusta::NoCabe(Limite::Boveda)));
        assert_eq!(ajustar(&mut c.almacen, &mut mismo, Some(&c.estado)), Ok(()));
        assert_eq!(c.fechas(0).len(), 30, "la del disco no se toca");
        c.estado = mismo;
        assert_eq!(c.fechas(0), (10..30).collect::<Vec<_>>());
    }

    /// Falle la reserva del asignador que falle, `SinMemoria`, y el almacén y los dos estados quedan igual. Después, sale bien.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn ajustar_sin_memoria_en_cada_reserva() {
        let completa = concat!(
            r#","username":"u","password":"p","url":"w","notes":"n","seedWords":"s","totp":{"secret":"GE","issuer":"i","account":"c","#,
            r#""algorithm":"SHA256"},"tags":["x","y"],"passwordHistory":[{"password":"q","changedAt":1}],"identitySeed":"is","card":"cc","#,
            r#""attachments":[{"id":"a1","name":"n","size":1,"sha256":"s","key":"k"}],"verifiedBy":"vk","folderId":"c","#,
            r#""fields":[{"id":"f","name":"n","kind":"DATE","value":"v"}]"#
        );
        let con = |tipo: &str, a: core::ops::Range<i64>, c: core::ops::Range<i64>| {
            let json = boveda(&[
                nota("a", &format!("{completa}{}", historial(a, 5))),
                nota("b", "").replace("NOTE", tipo),
                nota("c", &historial(c, 5)),
            ]);
            let organizacion = r#""folders":[{"id":"c","name":"n"},{"id":"d","name":"n","parentId":"c"}],"views":[{"id":"v","name":"n","filter":{}}]"#;
            leer(&json.replacen('{', &format!("{{{organizacion},"), 1)).json()
        };
        let (vieja, nueva) = (con("NOTE", 0..22, -3..0), con("SEED", 0..22, -3..0));
        let queda = con("SEED", 2..22, -2..0);
        for n in 1.. {
            let mut c = leer(&vieja);
            let mut otro = c.otro(&nueva);
            // Un hueco libre, para que se use y se vuelva a dejar libre.
            c.almacen.insert(1, Hueco(None));
            for i in c
                .estado
                .orden
                .iter_mut()
                .chain(&mut otro.orden)
                .filter(|i| **i > 0)
            {
                *i += 1;
            }
            let tope = nueva.len() - 3 * version(0, 5).len();
            let (orden, huecos) = (otro.orden.clone(), c.almacen.len());
            let (r, ha_fallado) = fallando_la(n, || {
                ajustar_a(&mut c.almacen, &mut otro, Some(&c.estado), tope)
            });
            assert_eq!(c.json(), vieja);
            if !ha_fallado {
                assert_eq!(r, Ok(()));
                // Son 111 llamadas a `reservar`: la que hace crecer el almacén ya tiene el sitio que dejó el `insert` de arriba. Esa
                // falla en `vaciar_sin_memoria_en_cada_reserva`.
                assert_eq!(n - 1, 110, "todas las reservas, ni una más");
                // Y lo demás de las dos queda igual.
                assert_eq!(escrito(&c.almacen, &otro), queda);
                assert_eq!(
                    c.almacen.len(),
                    huecos + 1,
                    "una en el libre y otra al final"
                );
                return;
            }
            assert_eq!(r, Err(NoAjusta::SinMemoria), "la {n}");
            assert_eq!((&otro.orden, c.almacen.len()), (&orden, huecos), "la {n}");
            assert!(c.almacen[1].0.is_none(), "la {n}");
            assert_eq!(escrito(&c.almacen, &otro), nueva);
        }
    }

    /// Los datos de una copia de la versión 3: la lista de sus entradas.
    fn lista(entradas: &[String]) -> Datos {
        leer_datos(format!("[{}]", entradas.join(",")).as_bytes(), 3).expect("se lee")
    }

    fn json_de(d: &Datos) -> String {
        let bytes = escribir_datos(&d.prestados()).expect("se escribe");
        String::from_utf8(bytes.to_vec()).expect("es UTF-8")
    }

    /// Las contraseñas de antes, con las `fechas` dadas: `p` y su fecha.
    fn antiguas(fechas: impl Iterator<Item = i64>) -> String {
        let una = |f| format!(r#"{{"password":"p{f}","changedAt":{f}}}"#);
        let todas: Vec<_> = fechas.map(una).collect();
        format!(r#","passwordHistory":[{}]"#, todas.join(","))
    }

    /// Las fechas y las contraseñas del historial de la entrada `n`.
    fn versiones(d: &Datos, n: usize) -> Vec<(i64, String)> {
        let historial = &d.almacen[n].0.as_ref().expect("está").historial;
        let una = |v: &crate::boveda::modelo::Version| {
            let contrasena = v.ficha.contrasena.utf8().expect("cabe");
            let contrasena = String::from_utf8(contrasena.to_vec()).expect("es UTF-8");
            (v.guardada, contrasena)
        };
        historial.iter().map(una).collect()
    }

    fn de_las(fechas: impl Iterator<Item = i64>) -> Vec<(i64, String)> {
        fechas.map(|f| (f, format!("p{f}"))).collect()
    }

    /// `upgraded`: cada contraseña antigua, una versión, en su orden y con su fecha, que es la entrada sin adjuntos ni lista. La lista se
    /// queda, el tipo da igual y a la que ya trae historial no se le añade nada.
    #[test]
    fn las_contrasenas_antiguas_pasan_al_historial() {
        let ficha = concat!(
            r#""id":"a","type":"LOGIN","title":"t","username":"u","password":"ACTUAL","url":"w","notes":"n","createdAt":1,"updatedAt":2,"#,
            r#""favorite":true,"tags":["x"]"#
        );
        let (lista_vieja, adjuntos) = (
            antiguas([7, 5].into_iter()),
            r#","attachments":[{"id":"a1","name":"n","size":1,"sha256":"s","key":"k"}]"#,
        );
        let una = |f: i64| {
            let ficha = ficha.replace("ACTUAL", &format!("p{f}"));
            format!(r#"{{"savedAt":{f},"entry":{{{ficha}}}}}"#)
        };
        for tipo in ["LOGIN", "NOTE", "WIFI"] {
            let entra = format!("{{{ficha}{lista_vieja}{adjuntos}}}");
            let sale = format!(
                r#"{{{ficha}{lista_vieja}{adjuntos},"history":[{},{}]}}"#,
                una(7),
                una(5)
            );
            let mut d = lista(&[entra.replace("LOGIN", tipo)]);
            assert_eq!(pasar_a_version_4(&mut d), Ok(()));
            assert_eq!(json_de(&d), boveda(&[sale.replace("LOGIN", tipo)]));
        }
        let con_historial = nota("a", &(lista_vieja + &historial([9].into_iter(), 1)));
        let ninguna = nota("b", "");
        let mut d = lista(&[con_historial.clone(), ninguna.clone()]);
        assert_eq!(pasar_a_version_4(&mut d), Ok(()));
        assert_eq!(json_de(&d), json_de(&lista(&[con_historial, ninguna])));
        // Más de 20: se quedan las más nuevas, y de las de la misma fecha se va la primera.
        let fechas = || [3, 1, 1].into_iter().chain((4..26).rev());
        let mut d = lista(&[nota("a", &antiguas(fechas()))]);
        assert_eq!(pasar_a_version_4(&mut d), Ok(()));
        assert_eq!(versiones(&d, 0), de_las((6..26).rev()));
        let mut d = lista(&[nota("a", &antiguas([1, 2, 1].into_iter()))]);
        let tope = {
            let mut entera = lista(&[nota("a", &antiguas([1, 2, 1].into_iter()))]);
            assert_eq!(pasar_a_version_4(&mut entera), Ok(()));
            json_de(&entera).len() - 1
        };
        assert_eq!(pasar_a_version_4_a(&mut d, tope), Ok(()));
        assert_eq!(versiones(&d, 0), de_las([2, 1].into_iter()));
    }

    /// Al guardar un cambio, las contraseñas antiguas son solo una lista: ni pasan al historial ni cuentan como versiones.
    #[test]
    fn ajustar_no_pasa_las_contrasenas_antiguas() {
        let mut c = leer(&boveda(&[
            nota("a", &antiguas([9, 8].into_iter())),
            nota("b", &historial([1].into_iter(), 1)),
        ]));
        let (json, midio) = (c.json(), medidas());
        let r = ajustar_a(&mut c.almacen, &mut c.estado, None, json.len());
        assert_eq!((r, medidas() - midio), (Ok(()), 1));
        assert_eq!(c.json(), json);
    }

    /// Lo que `ajustar` no deja guardar, aquí entra: la 1.4.3 no tenía este límite (R87).
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn una_de_mas_de_64_kib_entra_como_esta() {
        let entradas = [
            nota("a", &(notas(70_000) + &antiguas([2, 1].into_iter()))),
            nota("b", ""),
            nota("c", &antiguas([1].into_iter())),
        ];
        let mut d = lista(&entradas);
        assert_eq!(pasar_a_version_4(&mut d), Ok(()));
        // Ninguna versión de la grande cabe en sus 64 KiB de historial.
        assert_eq!(
            (versiones(&d, 0), versiones(&d, 2)),
            (vec![], de_las([1].into_iter()))
        );
        let sin_la_ultima = |t: &str| t[..t.rfind(r#","history""#).expect("la de «c»")].to_owned();
        assert_eq!(
            sin_la_ultima(&json_de(&d)),
            json_de(&lista(&entradas)).trim_end_matches("}]}")
        );
        // De control: guardar un cambio con lo mismo, sin nada antes.
        let mut c = leer(&boveda(&entradas));
        assert_eq!(c.ajustar(), Err(NoAjusta::NoCabe(Limite::Entrada)));
    }

    #[test]
    fn la_que_solo_cabe_recortando_la_boveda_entera() {
        let entradas = [
            nota("a", &antiguas([50, 10].into_iter())),
            nota("b", &historial([40, 20].into_iter(), 5)),
            nota("c", &antiguas([30].into_iter())),
        ];
        let entera = {
            let mut d = lista(&entradas);
            assert_eq!(pasar_a_version_4(&mut d), Ok(()));
            assert_eq!(versiones(&d, 0), de_las([50, 10].into_iter()));
            json_de(&d).len()
        };
        let sin = boveda(&entradas).len() - historial([40, 20].into_iter(), 5).len();
        let la_10 = nota("a", r#","password":"p10""#);
        let una = format!(r#"{{"savedAt":10,"entry":{la_10}}}"#).len() + 1;
        for (tope, quedan) in [
            (entera, [vec![50, 10], vec![40, 20], vec![30]]),
            (entera - 1, [vec![50], vec![40, 20], vec![30]]),
            (entera - una, [vec![50], vec![40, 20], vec![30]]),
            (entera - una - 1, [vec![50], vec![40], vec![30]]),
            (sin, [vec![], vec![], vec![]]),
        ] {
            let mut d = lista(&entradas);
            assert_eq!(pasar_a_version_4_a(&mut d, tope), Ok(()));
            let hay = [0, 1, 2].map(|n| versiones(&d, n).iter().map(|v| v.0).collect::<Vec<_>>());
            assert_eq!(hay, quedan, "{tope}");
            assert!(json_de(&d).len() <= tope);
        }
    }

    /// Con la misma fecha en dos entradas se va la de la que está antes, sea una contraseña antigua o una versión que ya traía.
    #[test]
    fn el_empate_entre_una_convertida_y_una_propia() {
        let convertida = nota("a", &antiguas([5].into_iter()));
        let propia = nota("b", &historial([5].into_iter(), 1));
        for entradas in [[convertida.clone(), propia.clone()], [propia, convertida]] {
            let mut d = lista(&entradas);
            assert_eq!(pasar_a_version_4(&mut d), Ok(()));
            assert_eq!((versiones(&d, 0).len(), versiones(&d, 1).len()), (1, 1));
            let tope = json_de(&d).len() - 1;
            let mut d = lista(&entradas);
            assert_eq!(pasar_a_version_4_a(&mut d, tope), Ok(()));
            assert_eq!((versiones(&d, 0).len(), versiones(&d, 1).len()), (0, 1));
        }
    }

    /// Se queda sin historial, y lo demás, igual: que no cabe lo dice después quien mira la copia.
    #[test]
    fn la_que_ni_sin_historial_cabe_no_da_error() {
        let vieja = nota("a", &antiguas([2, 1].into_iter()));
        let otra = |mas: &str| nota("b", &(notas(100) + mas));
        let entradas = [vieja.clone(), otra(&historial([3].into_iter(), 1))];
        let mut d = lista(&entradas);
        assert_eq!(pasar_a_version_4_a(&mut d, 50), Ok(()));
        assert_eq!(json_de(&d), json_de(&lista(&[vieja, otra("")])));
    }

    /// Qué se queda se decide antes de crear ninguna versión: aquí cada una copia los textos que en Kotlin se comparten.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn no_crea_lo_que_no_se_queda() {
        const NOTAS: usize = 256 * 1024;
        let una = nota("a", &(notas(NOTAS) + &antiguas(0..20)));
        let mut d = lista(&vec![una; 8]);
        let (midio, solto) = (medidas(), borrados());
        assert_eq!(pasar_a_version_4(&mut d), Ok(()));
        assert_eq!(medidas() - midio, 160);
        // Una ficha de trabajo por entrada, en UTF-16. Con una por versión serían 160.
        let fichas = (borrados() - solto) / (2 * NOTAS);
        assert_eq!(fichas, 8);
        assert!((0..8).all(|n| versiones(&d, n).is_empty()));
        // De las que pasan de 20, no se mide ninguna más.
        let mut d = lista(&[nota("a", &antiguas(0..25))]);
        let midio = medidas();
        assert_eq!(pasar_a_version_4(&mut d), Ok(()));
        assert_eq!(medidas() - midio, 20);
    }

    /// Los mismos huecos y el mismo orden; lo que se quita se suelta aquí mismo, y soltarlo lo pone a cero (`asignador.rs`).
    #[test]
    fn recorta_en_el_sitio() {
        let mut d = lista(&[
            nota("a", &historial(0..25, 1_000)),
            nota("b", &antiguas(0..25)),
        ]);
        let sitio = |d: &Datos| d.almacen.as_ptr() as usize;
        let (antes, solto) = (sitio(&d), borrados());
        assert_eq!(pasar_a_version_4(&mut d), Ok(()));
        assert!(
            borrados() - solto >= 5 * 2 * 1_000,
            "las notas de las cinco"
        );
        assert_eq!(
            (sitio(&d), &d.orden[..], d.almacen.len()),
            (antes, &[0, 1][..], 2)
        );
        // Sin el sitio de las que se han ido: en una copia hecha a mano pueden ser miles.
        for hueco in &d.almacen {
            let h = &hueco.0.as_ref().expect("está").historial;
            assert_eq!((h.len(), h.capacity()), (20, 20));
        }
        let fechas = |n| versiones(&d, n).iter().map(|v| v.0).collect::<Vec<_>>();
        assert_eq!(
            (fechas(0), fechas(1)),
            ((5..25).collect(), (5..25).collect())
        );
    }

    /// Falle la reserva del asignador que falle, sale `SinMemoria`, sin *panic*, y al soltar los datos no queda nada vivo ni sin borrar.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn pasar_a_version_4_sin_memoria_en_cada_reserva() {
        let completa = concat!(
            r#","username":"u","password":"p","url":"w","notes":"n","seedWords":"s","totp":{"secret":"GE","issuer":"i","account":"c","#,
            r#""algorithm":"SHA256"},"tags":["x","y"],"identitySeed":"is","card":"cc","verifiedBy":"vk","folderId":"c","#,
            r#""fields":[{"id":"f","name":"n","kind":"DATE","value":"v"}]"#
        );
        for n in 1.. {
            let antes = sin_borrar();
            let mut d = lista(&[
                nota("a", &format!("{completa}{}", antiguas(0..3))),
                nota("b", &historial(0..22, 5)),
            ]);
            let (r, ha_fallado) = fallando_la(n, || pasar_a_version_4(&mut d));
            if !ha_fallado {
                assert_eq!(r, Ok(()));
                assert_eq!(n - 1, 99, "todas las reservas, ni una más");
                assert_eq!((versiones(&d, 0).len(), versiones(&d, 1).len()), (3, 20));
                return;
            }
            assert_eq!(r, Err(Codigo::SinMemoria), "la {n}");
            drop(d);
            assert_eq!(sin_borrar(), antes, "la {n}");
        }
    }

    #[test]
    fn un_indice_que_no_lleva_a_nada() {
        for malo in [1, u32::MAX] {
            let mut c = leer(&boveda(&[nota("a", "")]));
            c.almacen.push(Hueco(None));
            c.estado.orden.push(malo);
            assert_eq!(c.ajustar(), Err(NoAjusta::Interno));
            let r = vaciar_caducadas(&mut c.almacen, &mut c.estado, 0, 0);
            assert_eq!(r, Err(Codigo::Interno));
            let mut d = lista(&[nota("a", "")]);
            d.almacen.push(Hueco(None));
            d.orden.push(malo);
            assert_eq!(pasar_a_version_4(&mut d), Err(Codigo::Interno));
        }
    }

    const T0: i64 = 1_800_000_000_000;

    fn papelera(ultima: i64, saltada: bool, borradas: &[(&str, Option<i64>)]) -> Caso {
        let una = |(id, cuando): &(&str, Option<i64>)| {
            nota(
                id,
                &cuando.map_or(String::new(), |c| format!(r#","deletedAt":{c}"#)),
            )
        };
        let entradas: Vec<_> = borradas.iter().map(una).collect();
        leer(&format!(
            r#"{{"entries":[{}],"lastUnlockAt":{ultima},"trashPurgeSkipped":{saltada}}}"#,
            entradas.join(",")
        ))
    }

    impl Caso {
        fn vaciar(&mut self, ahora: i64, marca: i64) -> Vaciado {
            let v =
                vaciar_caducadas(&mut self.almacen, &mut self.estado, ahora, marca).expect("cabe");
            let o = &self.estado.organizacion;
            assert_eq!((o.ultima_apertura, o.papelera_saltada), (ahora, v.saltada));
            v
        }

        fn borradas(&self) -> Vec<Option<i64>> {
            let de = |i: &u32| self.almacen[usize::try_from(*i).expect("cabe")].0.as_ref();
            self.estado
                .orden
                .iter()
                .map(|i| de(i).expect("está").ficha.borrada)
                .collect()
        }
    }

    /// `TrashTest.purgeAfter30Days`, con sus valores (`:199-217`).
    #[test]
    fn a_los_30_dias() {
        let ahora = T0 + 100 * DIA;
        let hace = |dias: i64| Some(ahora - dias * DIA);
        let todas = [
            ("viejo", hace(31)),
            ("justo", hace(30)),
            ("nuevo", hace(29)),
            ("vivo", None),
            ("futuro", hace(-1)),
        ];
        let mut c = papelera(ahora - DIA, false, &todas);
        let v = c.vaciar(ahora, ahora - 10 * DIA);
        assert_eq!(
            v,
            Vaciado {
                quitadas: 1,
                saltada: false
            }
        );
        assert_eq!(c.borradas(), [hace(30), hace(29), None, Some(ahora)]);
        assert_eq!(c.almacen.len(), 6, "la del futuro ocupa otro hueco");
        assert_eq!(
            c.almacen[4].0.as_ref().and_then(|e| e.ficha.borrada),
            hace(-1),
            "y la del disco no cambia"
        );
        // Una sola de las dos señales de un salto: se vacía.
        let mut c = papelera(0, false, &todas);
        assert_eq!(c.vaciar(ahora, ahora - DIA).quitadas, 1);
    }

    /// `TrashTest.clockJumpDoesNotEmptyTrash`, y que no se salta dos veces seguidas.
    #[test]
    fn un_salto_del_reloj() {
        let quedan = |ahora: i64, marca: i64| {
            let mut c = papelera(T0, false, &[("x", Some(T0))]);
            c.vaciar(ahora, marca);
            c.estado.orden.len()
        };
        assert_eq!(quedan(T0 + 400 * DIA, T0), 1);
        assert_eq!(quedan(T0 + 33 * DIA, T0 + 3 * DIA), 1);
        assert_eq!(quedan(T0 + 31 * DIA, T0 + 30 * DIA), 0);
        // El salto es de más de 2 días, y la caducidad, de más de 30.
        assert_eq!(quedan(T0 + 40 * DIA, T0 + 38 * DIA), 0);
        assert_eq!(quedan(T0 + 40 * DIA, T0 + 38 * DIA - 1), 1);
        assert_eq!(quedan(T0 + 30 * DIA + 1, T0 + 30 * DIA), 0);
        let mut c = papelera(T0, false, &[("x", Some(T0))]);
        assert!(c.vaciar(T0 + 400 * DIA, T0).saltada);
        let v = c.vaciar(T0 + 800 * DIA, T0);
        assert_eq!(
            v,
            Vaciado {
                quitadas: 1,
                saltada: false
            },
            "la siguiente vacía, diga lo que diga el reloj"
        );
    }

    /// `laMarcaDeLaPapeleraNoEsLaDeLaHuella`: el arranque de la app sube la de la huella hasta ahora; con ella, un reloj adelantado
    /// vaciaría la papelera. Aquí solo entra la de la papelera, y decide.
    #[test]
    fn la_marca_de_la_papelera_no_es_la_de_la_huella() {
        let ahora = T0 + 400 * DIA;
        let (de_la_papelera, de_la_huella) = (T0, ahora);
        let mut c = papelera(T0, false, &[("x", Some(T0))]);
        assert_eq!(
            c.vaciar(ahora, de_la_papelera),
            Vaciado {
                quitadas: 0,
                saltada: true
            }
        );
        let mut c = papelera(T0, false, &[("x", Some(T0))]);
        assert_eq!(
            c.vaciar(ahora, de_la_huella),
            Vaciado {
                quitadas: 1,
                saltada: false
            }
        );
    }

    /// Las restas dan la vuelta, como en Kotlin. Una normal sería un *panic*, también en la `.so` que se publica.
    #[test]
    fn los_extremos_del_reloj() {
        let extremos = [i64::MIN, i64::MAX, T0, 0, -1, 1, i64::MIN + 1, i64::MAX - 1];
        let extremos = &extremos[..if cfg!(miri) { 3 } else { 8 }];
        for &ahora in extremos {
            for &ultima in extremos {
                for &marca in extremos {
                    for &borrada in extremos {
                        let mut c = papelera(ultima, false, &[("x", Some(borrada))]);
                        let v = c.vaciar(ahora, marca);
                        let salto = |de: i64| ahora.wrapping_sub(de) > 2 * DIA;
                        let adelantado = salto(ultima) && salto(marca);
                        let desde = borrada.min(ahora);
                        let caduca = !adelantado && ahora.wrapping_sub(desde) > 30 * DIA;
                        let espera = if caduca { vec![] } else { vec![Some(desde)] };
                        assert_eq!(
                            (c.borradas(), v.saltada),
                            (espera, adelantado),
                            "{ahora} {ultima} {marca} {borrada}"
                        );
                    }
                }
            }
        }
    }

    /// Falle la reserva del asignador que falle, el estado queda igual, con sus fechas y su papelera.
    #[test]
    fn vaciar_sin_memoria_en_cada_reserva() {
        for n in 1.. {
            let mut c = papelera(
                T0,
                true,
                &[
                    ("a", Some(T0)),
                    ("b", Some(T0 + 500 * DIA)),
                    ("c", None),
                    ("d", Some(T0 + 501 * DIA)),
                ],
            );
            let (antes, huecos) = (c.json(), c.almacen.len());
            let (r, ha_fallado) = fallando_la(n, || {
                vaciar_caducadas(&mut c.almacen, &mut c.estado, T0 + 400 * DIA, T0)
            });
            if !ha_fallado {
                assert!(r.is_ok());
                assert!(
                    n > 6,
                    "{n}: la lista, el almacén y los dos textos de cada una"
                );
                assert_eq!(
                    c.borradas(),
                    [Some(T0 + 400 * DIA), None, Some(T0 + 400 * DIA)]
                );
                return;
            }
            assert_eq!(
                (r, c.json(), c.almacen.len()),
                (Err(Codigo::SinMemoria), antes, huecos),
                "la {n}"
            );
        }
    }
}
