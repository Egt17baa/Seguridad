// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Lo que se puede cambiar de una bóveda abierta: de lo confirmado sale otro estado, que la sesión sella y no se ve hasta que se
//! confirma (§3.1 del plan de la parte 3).
//!
//! Las entradas del almacén no se modifican: la que cambia ocupa un hueco libre. Si algo falla a medias, los huecos ocupados los vacía
//! la sesión.

use super::historial::{con_version, contrasena, fecha_que_queda};
use super::limites::{NoAjusta, ajustar, en, sustituir};
use super::modelo::{Adjunto, ContrasenaAntigua, Datos, Entrada, Estado, Hueco, Sobre, Tipo};
use super::texto::Texto;
use crate::error::Codigo;
use crate::prim::reservar;
use crate::secreto::Secreto;

/// Las contraseñas de la lista de la 1.4.3 que se conservan (`MAX_PASSWORD_HISTORY`).
const ANTIGUAS: usize = 5;
/// El uso de una entrada no se vuelve a apuntar antes de este tiempo (`MARK_USED_EVERY_MS`).
const CADA_USO: i64 = 60_000;

/// Un cambio. Los demás de `sesionCambiar`, desde la tarea 3.17.
#[expect(
    clippy::large_enum_variant,
    reason = "`Box::new` cierra la app si no hay memoria, y solo hay uno a la vez"
)]
pub(crate) enum Cambio {
    /// Una entrada nueva, o editada si su id ya está (`upsert`). El historial, los adjuntos, la carpeta, el último uso y las
    /// contraseñas de antes los pone la bóveda, diga lo que diga la que llega.
    Guardar(Entrada),
    /// Las entradas con esos ids, a esa carpeta o a ninguna (`moveEntries`).
    Mover {
        ids: Vec<Texto>,
        carpeta: Option<Texto>,
    },
    /// Se ha usado la entrada con ese id (`markUsed`).
    Usada(Texto),
    /// Las entradas con esos ids, a la papelera (`moveToTrash`).
    Papelera(Vec<Texto>),
    /// Un adjunto, ya cifrado, de la entrada con ese id (`addAttachment`). Cuántos caben lo mira quien lo cifra (tarea 3.19).
    AdjuntoNuevo { entrada: Texto, adjunto: Adjunto },
    /// La bóveda entera, tal como llega de Kotlin, si la confirmada sigue siendo la de esa `revision` (`reemplazarDatosTemporal`).
    Reemplazar { datos: Datos, revision: i64 },
    /// Otra maestra. Ni ajusta, ni mira límites, ni ordena, ni pone la etiqueta que falte (R87, R88).
    Maestra(Maestra),
}

/// Una clave de los datos nueva, envuelta ya con la maestra nueva: se deriva antes de tomar el turno de la sesión.
pub(crate) struct Maestra {
    pub(super) dek: Secreto<[u8; 32]>,
    pub(super) sobre: Sobre,
}

/// El estado que sale de un cambio.
pub(super) struct Nuevo {
    pub(super) estado: Estado,
    /// La clave con la que se sella, si no es la de la sesión.
    pub(super) clave: Option<Secreto<[u8; 32]>>,
    /// Al confirmarlo se acaba la sesión.
    pub(super) termina: bool,
}

impl Nuevo {
    pub(super) fn con(estado: Estado) -> Self {
        Self {
            estado,
            clave: None,
            termina: false,
        }
    }
}

/// Lo que queda de `disco` con el cambio; `None` si no hay nada que cambiar. `detalle` es el límite que no se cumple, con
/// [`Codigo::NoCabe`].
pub(super) fn hacer(
    c: Cambio,
    almacen: &mut Vec<Hueco>,
    disco: &Estado,
    ahora: i64,
    detalle: &mut i64,
) -> Result<Option<Nuevo>, Codigo> {
    let nuevo = match c {
        Cambio::Guardar(e) => guardar(e, almacen, disco, ahora)?,
        Cambio::Mover { ids, carpeta } => mover(ids, carpeta.as_ref(), almacen, disco)?,
        Cambio::Usada(id) => usada(&id, almacen, disco, ahora)?,
        Cambio::Papelera(ids) => papelera(ids, almacen, disco, ahora)?,
        Cambio::AdjuntoNuevo { entrada, adjunto } => {
            Some(adjuntar(&entrada, adjunto, almacen, disco, ahora)?)
        }
        Cambio::Reemplazar { datos, revision } => reemplazar(datos, revision, almacen, disco)?,
        Cambio::Maestra(Maestra { dek, sobre }) => {
            let mut estado = disco.siguiente()?;
            estado.sobre = sobre;
            return Ok(Some(Nuevo {
                estado,
                clave: Some(dek),
                termina: true,
            }));
        }
    };
    let Some(mut estado) = nuevo else {
        return Ok(None);
    };
    match ajustar(almacen, &mut estado, Some(disco)) {
        Ok(()) => Ok(Some(Nuevo::con(estado))),
        Err(NoAjusta::NoCabe(limite)) => {
            *detalle = limite as i64;
            Err(Codigo::NoCabe)
        }
        Err(NoAjusta::SinMemoria) => Err(Codigo::SinMemoria),
        Err(NoAjusta::Interno) => Err(Codigo::Interno),
    }
}

/// Pone entradas en los huecos libres, del primero al último.
struct Libres {
    desde: usize,
}

impl Libres {
    /// Con sitio para `cuantas`. De una vez, y sin doblar la tabla: cada hueco ocupa cientos de bytes, y hacerla crecer la copia entera.
    fn para(cuantas: usize, almacen: &mut Vec<Hueco>) -> Result<Self, Codigo> {
        let libres = almacen.iter().filter(|h| h.0.is_none()).count();
        if cuantas > libres {
            reservar(almacen, cuantas - libres)?;
        }
        Ok(Self { desde: 0 })
    }

    /// No reserva: hay sitio desde [`Libres::para`].
    fn poner(&mut self, almacen: &mut Vec<Hueco>, e: Entrada) -> Result<u32, Codigo> {
        while almacen.get(self.desde).is_some_and(|h| h.0.is_some()) {
            self.desde += 1;
        }
        let i = u32::try_from(self.desde).map_err(|_| Codigo::SinMemoria)?;
        if let Some(hueco) = almacen.get_mut(self.desde) {
            hueco.0 = Some(e);
        } else if almacen.len() < almacen.capacity() {
            almacen.push(Hueco(Some(e)));
        } else {
            return Err(Codigo::Interno);
        }
        Ok(i)
    }
}

/// Una lista para `n` elementos.
fn lista<T>(n: usize) -> Result<Vec<T>, Codigo> {
    let mut v = Vec::new();
    if n > 0 {
        reservar(&mut v, n)?;
    }
    Ok(v)
}

fn viva(e: &Entrada) -> bool {
    e.ficha.borrada.is_none()
}

fn guardar(
    nueva: Entrada,
    almacen: &mut Vec<Hueco>,
    disco: &Estado,
    ahora: i64,
) -> Result<Option<Estado>, Codigo> {
    let mut ficha = nueva.ficha;
    let mut guardada = None;
    // Las vivas con ese id: más de una, solo en un archivo hecho a mano.
    let (mut cuantas, mut otra_identidad) = (0, false);
    for i in &disco.orden {
        let e = en(almacen, *i)?;
        let la_misma = e.ficha.id.igual(&ficha.id);
        if la_misma && !viva(e) {
            // La pantalla se quedó abierta con una que ya está en la papelera: se recupera, no se escribe encima.
            return Ok(None);
        }
        if la_misma {
            cuantas += 1;
            guardada = guardada.or(Some(e));
        }
        let identidades = [ficha.tipo, e.ficha.tipo] == [Tipo::Identidad; 2];
        otra_identidad |= identidades && viva(e) && !la_misma;
    }
    if otra_identidad {
        return Err(Codigo::ArgumentoInvalido);
    }
    ficha.borrada = None;
    let queda = if ficha.tipo.es_personal() {
        ficha.contrasenas = Vec::new();
        ficha.carpeta = None;
        sola(ficha)
    } else if let Some(guardada) = guardada {
        // Con todas sus versiones y sus adjuntos; la ficha, la que llega, con lo que no es de quien edita.
        let mut e = guardada.copiar(|_| true)?;
        ficha.carpeta = e.ficha.carpeta.take();
        ficha.usada = e.ficha.usada;
        ficha.contrasenas = core::mem::take(&mut e.ficha.contrasenas);
        let de_acceso = [ficha.tipo, e.ficha.tipo] == [Tipo::Acceso; 2];
        let de_antes = &e.ficha.contrasena;
        if de_acceso && !de_antes.es_vacio() && !de_antes.igual(&ficha.contrasena) {
            ficha.contrasenas = con_la_de_antes(&mut ficha.contrasenas, de_antes, ahora)?;
        }
        e.ficha = ficha;
        con_version(guardada, e, ahora)?
    } else {
        ficha.contrasenas = Vec::new();
        let hay = |c: &Texto| {
            let mut carpetas = disco.organizacion.carpetas.iter();
            carpetas.any(|f| f.id.igual(c))
        };
        ficha.carpeta = ficha.carpeta.filter(hay);
        ficha.contrasena_cambiada = contrasena(&ficha).map(|_| ahora);
        sola(ficha)
    };

    let nueva = guardada.is_none();
    let mut estado = disco.siguiente()?;
    let mut orden = lista(estado.orden.len() + 1)?;
    let mut libres = Libres::para(cuantas.max(1), almacen)?;
    let i = libres.poner(almacen, queda)?;
    // Las vivas delante y la papelera detrás, como la escribe la 2.1.2; una nueva, la última de las vivas.
    let mut puesta = false;
    for j in &disco.orden {
        let e = en(almacen, *j)?;
        if !viva(e) {
            continue;
        }
        if !e.ficha.id.igual(&en(almacen, i)?.ficha.id) {
            orden.push(*j);
        } else if puesta {
            // La 2.1.2 cambia todas las de ese id.
            let otra = en(almacen, i)?.copiar(|_| true)?;
            orden.push(libres.poner(almacen, otra)?);
        } else {
            orden.push(i);
            puesta = true;
        }
    }
    if nueva {
        orden.push(i);
    }
    for j in &disco.orden {
        if !viva(en(almacen, *j)?) {
            orden.push(*j);
        }
    }
    estado.orden = orden;
    Ok(Some(estado))
}

/// Una entrada sin historial ni adjuntos.
fn sola(ficha: super::modelo::Ficha) -> Entrada {
    Entrada {
        ficha,
        adjuntos: Vec::new(),
        historial: Vec::new(),
    }
}

/// La lista `antiguas` con `de_antes` delante, sin las que ya no caben (`withNewPassword`).
fn con_la_de_antes(
    antiguas: &mut Vec<ContrasenaAntigua>,
    de_antes: &Texto,
    ahora: i64,
) -> Result<Vec<ContrasenaAntigua>, Codigo> {
    let quedan = antiguas.len().min(ANTIGUAS - 1);
    let mut otra = lista(quedan + 1)?;
    otra.push(ContrasenaAntigua {
        contrasena: de_antes.copiar()?,
        cambiada: ahora,
    });
    otra.extend(antiguas.drain(..quedan));
    Ok(otra)
}

/// Cambia las entradas vivas y no personales de `ids` que diga `toca`; `None` si no hay ninguna. Con `una_vez`, de las que tengan el
/// mismo id, solo la primera.
fn cambiar_las(
    mut ids: Vec<Texto>,
    una_vez: bool,
    almacen: &mut Vec<Hueco>,
    disco: &Estado,
    toca: impl Fn(&Entrada) -> bool,
    cambia: impl Fn(&mut Entrada) -> Result<(), Codigo>,
) -> Result<Option<Estado>, Codigo> {
    ids.sort_unstable_by(Texto::comparar);
    ids.dedup_by(|a, b| a.igual(b));
    let mut hechas = lista(ids.len())?;
    hechas.resize(ids.len(), false);
    let mut cuales = lista(disco.orden.len())?;
    let mut cuantas = 0;
    for i in &disco.orden {
        let e = en(almacen, *i)?;
        let id = ids.binary_search_by(|id| id.comparar(&e.ficha.id)).ok();
        let id = id.filter(|n| viva(e) && !e.ficha.tipo.es_personal() && toca(e) && !hechas[*n]);
        if let Some(n) = id {
            hechas[n] = una_vez;
            cuantas += 1;
        }
        cuales.push(id.is_some());
    }
    if cuantas == 0 {
        return Ok(None);
    }
    let mut estado = disco.siguiente()?;
    sustituir(almacen, &mut estado.orden, cuantas, |sitio, e| {
        if !cuales[sitio] {
            return Ok(None);
        }
        let mut copia = e.copiar(|_| true)?;
        cambia(&mut copia)?;
        Ok(Some(copia))
    })?;
    Ok(Some(estado))
}

/// Sin versión nueva ni otra hora de cambio: mover no cambia lo que hay dentro.
fn mover(
    ids: Vec<Texto>,
    carpeta: Option<&Texto>,
    almacen: &mut Vec<Hueco>,
    disco: &Estado,
) -> Result<Option<Estado>, Codigo> {
    if let Some(c) = carpeta {
        let mut carpetas = disco.organizacion.carpetas.iter();
        if !carpetas.any(|f| f.id.igual(c)) {
            return Err(Codigo::YaNoEsta);
        }
    }
    let fuera = |e: &Entrada| match (&e.ficha.carpeta, carpeta) {
        (Some(a), Some(b)) => !a.igual(b),
        (a, b) => a.is_some() != b.is_some(),
    };
    cambiar_las(ids, false, almacen, disco, fuera, |e| {
        e.ficha.carpeta = carpeta.map(Texto::copiar).transpose()?;
        Ok(())
    })
}

fn papelera(
    ids: Vec<Texto>,
    almacen: &mut Vec<Hueco>,
    disco: &Estado,
    ahora: i64,
) -> Result<Option<Estado>, Codigo> {
    cambiar_las(
        ids,
        true,
        almacen,
        disco,
        |_| true,
        |e| {
            e.ficha.borrada = Some(ahora);
            Ok(())
        },
    )
}

/// El sitio en el orden de la primera entrada viva con ese id.
fn sitio_de(id: &Texto, almacen: &[Hueco], disco: &Estado) -> Result<Option<usize>, Codigo> {
    for (sitio, i) in disco.orden.iter().enumerate() {
        let e = en(almacen, *i)?;
        if viva(e) && e.ficha.id.igual(id) {
            return Ok(Some(sitio));
        }
    }
    Ok(None)
}

/// Pone `e` en lugar de la que está en `sitio`.
fn cambiar_una(
    sitio: usize,
    e: Entrada,
    almacen: &mut Vec<Hueco>,
    disco: &Estado,
) -> Result<Estado, Codigo> {
    let mut estado = disco.siguiente()?;
    estado.orden[sitio] = Libres::para(1, almacen)?.poner(almacen, e)?;
    Ok(estado)
}

fn usada(
    id: &Texto,
    almacen: &mut Vec<Hueco>,
    disco: &Estado,
    ahora: i64,
) -> Result<Option<Estado>, Codigo> {
    let Some(sitio) = sitio_de(id, almacen, disco)? else {
        return Ok(None);
    };
    let e = en(almacen, disco.orden[sitio])?;
    // La resta da la vuelta, como en Kotlin: la hora puede ser la que sea.
    let hace_poco = |u: i64| ahora >= u && ahora.wrapping_sub(u) < CADA_USO;
    if e.ficha.usada.is_some_and(hace_poco) {
        return Ok(None);
    }
    let mut copia = e.copiar(|_| true)?;
    copia.ficha.usada = Some(ahora);
    cambiar_una(sitio, copia, almacen, disco).map(Some)
}

fn adjuntar(
    id: &Texto,
    adjunto: Adjunto,
    almacen: &mut Vec<Hueco>,
    disco: &Estado,
    ahora: i64,
) -> Result<Estado, Codigo> {
    let sitio = sitio_de(id, almacen, disco)?.ok_or(Codigo::YaNoEsta)?;
    let e = en(almacen, disco.orden[sitio])?;
    if e.ficha.tipo.es_personal() {
        return Err(Codigo::YaNoEsta);
    }
    let mut copia = e.copiar(|_| true)?;
    reservar(&mut copia.adjuntos, 1)?;
    copia.adjuntos.push(adjunto);
    copia.ficha.cambiada = ahora;
    copia.ficha.contrasena_cambiada = fecha_que_queda(e);
    cambiar_una(sitio, copia, almacen, disco)
}

/// Las entradas que llegan sin cambios se quedan en su hueco; las demás ocupan otro. Se guarda el orden que llega, pero si es lo único
/// que cambia no hay nada que guardar (R88).
fn reemplazar(
    mut datos: Datos,
    revision: i64,
    almacen: &mut Vec<Hueco>,
    disco: &Estado,
) -> Result<Option<Estado>, Codigo> {
    if revision != disco.revision {
        return Err(Codigo::CambioMientras);
    }
    let iguales = las_iguales(&datos, almacen, disco)?;
    let ninguna_cambia = iguales.len() == disco.orden.len() && iguales.iter().all(Option::is_some);
    if ninguna_cambia && datos.organizacion.igual(&disco.organizacion) {
        return Ok(None);
    }
    let mut estado = disco.siguiente()?;
    let mut orden = lista(iguales.len())?;
    let cambian = iguales.iter().filter(|i| i.is_none()).count();
    let mut libres = Libres::para(cambian, almacen)?;
    for (i, igual) in datos.orden.iter().zip(iguales) {
        orden.push(if let Some(hueco) = igual {
            hueco
        } else {
            let hueco = usize::try_from(*i).ok();
            let hueco = hueco.and_then(|i| datos.almacen.get_mut(i));
            let e = hueco.and_then(|h| h.0.take()).ok_or(Codigo::Interno)?;
            libres.poner(almacen, e)?
        });
    }
    estado.orden = orden;
    estado.organizacion = datos.organizacion;
    Ok(Some(estado))
}

/// Por cada entrada de `datos`, el hueco de la de `disco` que es igual a ella. Con un id repetido se comparan la primera con la
/// primera, la segunda con la segunda…: así ningún hueco sale dos veces, y son tantas comparaciones como entradas.
fn las_iguales(
    datos: &Datos,
    almacen: &[Hueco],
    disco: &Estado,
) -> Result<Vec<Option<u32>>, Codigo> {
    let mut iguales = lista(datos.orden.len())?;
    iguales.resize(datos.orden.len(), None);
    let viejas = por_id(almacen, &disco.orden)?;
    let nuevas = por_id(&datos.almacen, &datos.orden)?;
    let mut viejas = viejas.iter().peekable();
    for (nueva, sitio) in nuevas {
        while viejas
            .next_if(|(v, _)| v.ficha.id.comparar(&nueva.ficha.id).is_lt())
            .is_some()
        {}
        let vieja = viejas.next_if(|(v, _)| v.ficha.id.comparar(&nueva.ficha.id).is_eq());
        if let Some((vieja, en_disco)) = vieja
            && vieja.igual(nueva)
        {
            iguales[sitio] = Some(disco.orden[*en_disco]);
        }
    }
    Ok(iguales)
}

/// Las entradas de `orden`, cada una con su sitio, por su id y después por su sitio.
fn por_id<'a>(almacen: &'a [Hueco], orden: &[u32]) -> Result<Vec<(&'a Entrada, usize)>, Codigo> {
    let mut v = lista(orden.len())?;
    for (sitio, i) in orden.iter().enumerate() {
        v.push((en(almacen, *i)?, sitio));
    }
    v.sort_unstable_by(|(a, i), (b, j)| a.ficha.id.comparar(&b.ficha.id).then(i.cmp(j)));
    Ok(v)
}

#[cfg(test)]
mod tests {
    use super::Cambio;
    use crate::boveda::modelo::Adjunto;
    use crate::boveda::sesion::Sesion;
    use crate::boveda::sesion::pruebas::{abierta, entrada, escrita, json, nota};
    use crate::boveda::texto::Texto;
    use crate::error::Codigo;

    const AHORA: i64 = 100_000;

    fn texto(t: &str) -> Texto {
        Texto::de(t.encode_utf16()).expect("cabe")
    }

    fn textos(ids: &[&str]) -> Vec<Texto> {
        ids.iter().map(|t| texto(t)).collect()
    }

    /// Con dos carpetas, «c1» y «c2».
    fn con(entradas: &[String]) -> String {
        escrita(&format!(
            r#"{{"entries":[{}],"folders":[{{"id":"c1","name":"x"}},{{"id":"c2","name":"y"}}]}}"#,
            entradas.join(",")
        ))
    }

    fn intenta(s: &mut Sesion, c: Cambio) -> Result<Option<i64>, Codigo> {
        s.preparar(c, AHORA, &mut 0)
    }

    /// Lo que queda de `antes` con el cambio, o `None` si no cambia nada.
    fn queda(antes: &str, c: Cambio) -> Option<String> {
        let mut s = abierta(antes);
        let n = intenta(&mut s, c).expect("cabe")?;
        s.entregar(n).expect("se entrega");
        s.confirmar(n).expect("se confirma");
        Some(json(&s))
    }

    fn contacto(id: &str) -> String {
        nota(id, "").replace("NOTE", "CONTACT")
    }

    #[test]
    fn mover_solo_las_que_se_mueven() {
        let borrada = nota("d", r#","deletedAt":1"#);
        let antes = con(&[
            nota("a", ""),
            nota("b", r#","folderId":"c1""#),
            contacto("c"),
            borrada.clone(),
        ]);
        let mover = |ids: &[&str], carpeta: Option<&str>| Cambio::Mover {
            ids: textos(ids),
            carpeta: carpeta.map(texto),
        };
        let todas = &["b", "a", "c", "d", "no está", "a"];
        let en_c1 = r#","folderId":"c1""#;
        let espera = con(&[
            nota("a", en_c1),
            nota("b", en_c1),
            contacto("c"),
            borrada.clone(),
        ]);
        assert_eq!(queda(&antes, mover(todas, Some("c1"))), Some(espera));
        let espera = con(&[nota("a", ""), nota("b", ""), contacto("c"), borrada]);
        assert_eq!(queda(&antes, mover(todas, None)), Some(espera));
        // Ya está ahí, no se puede mover o no hay ninguna.
        assert_eq!(queda(&antes, mover(&["b"], Some("c1"))), None);
        assert_eq!(queda(&antes, mover(&["c", "d"], Some("c1"))), None);
        assert_eq!(queda(&antes, mover(&[], None)), None);
        let r = intenta(&mut abierta(&antes), mover(&["a"], Some("no está")));
        assert_eq!(r, Err(Codigo::YaNoEsta));
    }

    #[test]
    fn a_la_papelera_una_vez() {
        let antes = con(&[
            nota("a", ""),
            nota("a", r#","notes":"otra""#),
            contacto("c"),
        ]);
        let borrada = nota("a", r#","deletedAt":100000"#);
        let espera = con(&[borrada, nota("a", r#","notes":"otra""#), contacto("c")]);
        let tres = Cambio::Papelera(textos(&["c", "a", "a"]));
        assert_eq!(
            queda(&antes, tres),
            Some(espera),
            "de un id repetido, la primera"
        );
        assert_eq!(queda(&antes, Cambio::Papelera(textos(&["c"]))), None);
    }

    #[test]
    fn el_uso_se_apunta_cada_minuto() {
        let usada = |cuando: i64| con(&[nota("a", &format!(r#","lastUsedAt":{cuando}"#))]);
        let ahora = Some(usada(AHORA));
        let usar = || Cambio::Usada(texto("a"));
        assert_eq!(queda(&con(&[nota("a", "")]), usar()), ahora);
        assert_eq!(queda(&usada(AHORA - 60_000), usar()), ahora);
        assert_eq!(queda(&usada(AHORA - 59_999), usar()), None);
        assert_eq!(queda(&usada(AHORA), usar()), None);
        assert_eq!(queda(&usada(AHORA + 1), usar()), ahora, "en el futuro");
        // La resta da la vuelta, como en Kotlin: sale negativa, que es hace poco.
        assert_eq!(queda(&usada(i64::MIN), usar()), None);
        let borrada = con(&[nota("a", r#","deletedAt":1"#)]);
        assert_eq!(queda(&borrada, usar()), None);
        assert_eq!(queda(&borrada, Cambio::Usada(texto("z"))), None);
    }

    /// Editar conserva lo que no es de quien edita, y deja una versión y la contraseña de antes.
    #[test]
    fn guardar_una_que_ya_esta() {
        let adjunto = r#""attachments":[{"id":"x","name":"n","size":1,"sha256":"s","key":"k"}]"#;
        let acceso = |mas: &str| nota("a", mas).replace("NOTE", "LOGIN");
        let antiguas: Vec<_> = (0..5)
            .map(|i| format!(r#"{{"password":"p{i}","changedAt":{}}}"#, 9 - i))
            .collect();
        let vieja = acceso(&format!(
            r#","password":"p",{adjunto},"folderId":"c1","lastUsedAt":7,"passwordHistory":[{}]"#,
            antiguas.join(",")
        ));
        let version = acceso(r#","password":"p","folderId":"c1","lastUsedAt":7"#);
        let llega = r#","password":"q","folderId":"c2","deletedAt":4,"lastUsedAt":5"#;
        let c = Cambio::Guardar(entrada(&acceso(llega)));
        let espera = acceso(&format!(
            r#","password":"q",{adjunto},"folderId":"c1","lastUsedAt":7,"passwordChangedAt":100000,"passwordHistory":[{{"password":"p","changedAt":100000}},{}],"history":[{{"savedAt":100000,"entry":{version}}}]"#,
            antiguas[..4].join(",")
        ));
        // Las vivas van delante de la papelera.
        let borrada = nota("d", r#","deletedAt":1"#);
        let antes = con(&[borrada.clone(), vieja, nota("b", "")]);
        let espera = con(&[espera, nota("b", ""), borrada]);
        assert_eq!(queda(&antes, c), Some(espera));
    }

    #[test]
    fn guardar_una_nueva() {
        let borrada = nota("d", r#","deletedAt":1"#);
        let antes = con(&[nota("b", ""), borrada.clone()]);
        let acceso = |mas: &str| nota("a", mas).replace("NOTE", "LOGIN");
        let guardar = |e: &str| Cambio::Guardar(entrada(e));
        let llega = acceso(
            r#","password":"p","folderId":"c2","passwordHistory":[{"password":"z","changedAt":1}],"attachments":[{"id":"x","name":"n","size":1,"sha256":"s","key":"k"}]"#,
        );
        let queda_a = acceso(r#","password":"p","folderId":"c2","passwordChangedAt":100000"#);
        let espera = con(&[nota("b", ""), queda_a, borrada.clone()]);
        assert_eq!(queda(&antes, guardar(&llega)), Some(espera));
        // Una carpeta que no está se quita; sin contraseña no hay fecha.
        let llega = acceso(r#","folderId":"no está","passwordChangedAt":3"#);
        let espera = con(&[nota("b", ""), acceso(""), borrada]);
        assert_eq!(queda(&antes, guardar(&llega)), Some(espera));
        // La que está en la papelera no se escribe encima.
        assert_eq!(queda(&antes, guardar(&nota("d", ""))), None);
    }

    #[test]
    fn una_identidad_como_mucho() {
        let identidad = |id: &str, mas: &str| nota(id, mas).replace("NOTE", "IDENTITY");
        let antes = con(&[identidad("a", "")]);
        let guardar = |e: &str| Cambio::Guardar(entrada(e));
        let r = intenta(&mut abierta(&antes), guardar(&identidad("b", "")));
        assert_eq!(r, Err(Codigo::ArgumentoInvalido));
        let llega = identidad("a", r#","notes":"n","folderId":"c1""#);
        let espera = con(&[identidad("a", r#","notes":"n""#)]);
        assert_eq!(
            queda(&antes, guardar(&llega)),
            Some(espera),
            "sin carpeta ni versión"
        );
        let borrada = con(&[identidad("a", r#","deletedAt":1"#)]);
        assert!(queda(&borrada, guardar(&identidad("b", ""))).is_some());
    }

    #[test]
    fn un_adjunto_nuevo() {
        let adjunto = || Adjunto {
            id: texto("y"),
            nombre: texto("n"),
            tamano: 2,
            sha256: texto("s"),
            clave: texto("k"),
        };
        let uno = r#"{"id":"x","name":"n","size":1,"sha256":"s","key":"k"}"#;
        let dos = r#"{"id":"y","name":"n","size":2,"sha256":"s","key":"k"}"#;
        let acceso = |hora: i64, adjuntos: &[&str], mas: &str| {
            let adjuntos = adjuntos.join(",");
            format!(
                r#"{{"id":"a","type":"LOGIN","title":"t","password":"p","createdAt":1,"updatedAt":{hora},"attachments":[{adjuntos}]{mas}}}"#
            )
        };
        let antes = con(&[acceso(1, &[uno], ""), contacto("c")]);
        let nuevo = |id: &str| Cambio::AdjuntoNuevo {
            entrada: texto(id),
            adjunto: adjunto(),
        };
        // La contraseña no cambia: su fecha se queda en la última edición, no en la de ahora.
        let fecha = r#","passwordChangedAt":1"#;
        let espera = con(&[acceso(AHORA, &[uno, dos], fecha), contacto("c")]);
        assert_eq!(queda(&antes, nuevo("a")), Some(espera));
        for id in ["c", "no está"] {
            let r = intenta(&mut abierta(&antes), nuevo(id));
            assert_eq!(r, Err(Codigo::YaNoEsta));
        }
    }
}
