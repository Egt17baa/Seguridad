// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! La forma de una copia (RT-21, RT-25 y RT-26): lo que se mira de sus datos antes de construir nada con ellos. Los de la
//! bóveda propia no pasan por aquí.
//!
//! Va por los signos del JSON, como `scanCopy` de la 2.1.2, y no mira si está bien: eso lo dice después el lector. Lo que cuenta
//! de memoria es lo que [`leer_datos`](super::json_leer::leer_datos) reservaría, con los tipos de aquí; nunca menos.

use super::json_leer::{MARCOS, MINIMO_ENTRADA, MINIMO_VERSION, PROFUNDIDAD, anida_hasta, cuantos};
use super::modelo::{
    Adjunto, Campo, Carpeta, Color, ContrasenaAntigua, Hueco, Tipo, Version, Vista,
};
use super::texto::Texto;
use crate::error::Codigo;

/// Lo más larga que puede ser una lista o un objeto, menos la lista de entradas (`COPY_LIST_MAX`). También, cuántas etiquetas
/// puede haber en total por encima de [`ETIQUETAS`].
pub(super) const LISTA: u64 = 10_000;

/// Las etiquetas que las pantallas dejan poner en una entrada (`MAX_TAGS`).
pub(super) const ETIQUETAS: u64 = 10;

/// Lo más que se puede tener reservado a la vez al leer los datos (`COPY_TREE_MAX_BYTES`).
const ARBOL: u64 = 262 * 1024 * 1024;

/// Qué es un objeto o una lista, según su sitio; si no es lo que toca ahí, el lector lo rechazará. Lo que no reserva nada, o solo textos, es [`Que::Otro`].
#[derive(Clone, Copy, PartialEq)]
enum Que {
    Otro,
    Raiz,
    Entradas,
    Entrada,
    Etiquetas,
    Antiguas,
    Adjuntos,
    Campos,
    Versiones,
    Version,
    Carpetas,
    Vistas,
    Vista,
    Filtro,
    Tipos,
    EtiquetasFiltro,
    Colores,
}

impl Que {
    /// Lo que se abre en el campo `nombre` de este objeto.
    fn campo(self, nombre: &[u8]) -> Self {
        match (self, nombre) {
            (Self::Raiz, b"entries") => Self::Entradas,
            (Self::Raiz, b"folders") => Self::Carpetas,
            (Self::Raiz, b"views") => Self::Vistas,
            (Self::Raiz, b"tagColors") => Self::Colores,
            (Self::Entrada, b"tags") => Self::Etiquetas,
            (Self::Entrada, b"passwordHistory") => Self::Antiguas,
            (Self::Entrada, b"attachments") => Self::Adjuntos,
            (Self::Entrada, b"fields") => Self::Campos,
            (Self::Entrada, b"history") => Self::Versiones,
            (Self::Version, b"entry") => Self::Entrada,
            (Self::Vista, b"filter") => Self::Filtro,
            (Self::Filtro, b"types") => Self::Tipos,
            (Self::Filtro, b"tags") => Self::EtiquetasFiltro,
            _ => Self::Otro,
        }
    }

    /// Lo que se abre como elemento de esta lista.
    fn elemento(self) -> Self {
        match self {
            Self::Entradas => Self::Entrada,
            Self::Versiones => Self::Version,
            Self::Vistas => Self::Vista,
            _ => Self::Otro,
        }
    }

    /// Lo que ocupa cada elemento en una lista que crece según se lee.
    fn ocupa(self) -> u64 {
        let ocupa = match self {
            Self::Etiquetas | Self::EtiquetasFiltro => size_of::<Texto>(),
            Self::Antiguas => size_of::<ContrasenaAntigua>(),
            Self::Adjuntos => size_of::<Adjunto>(),
            Self::Campos => size_of::<Campo>(),
            Self::Carpetas => size_of::<Carpeta>(),
            Self::Vistas => size_of::<Vista>(),
            Self::Tipos => size_of::<Tipo>(),
            Self::Colores => size_of::<(Texto, Color)>(),
            _ => 0,
        };
        ocupa as u64
    }
}

/// Un objeto o una lista sin cerrar.
#[derive(Clone, Copy)]
struct Nivel {
    objeto: bool,
    que: Que,
    /// Los elementos, o los miembros.
    cuantos: u64,
    /// Para cuántos hay sitio, si crece según se lee.
    sitio: u64,
    /// Lo que se abrirá en el campo de ahora.
    campo: Que,
    /// Las etiquetas sobrantes: en una entrada, solo las suyas; en lo demás, las de todo lo que tiene dentro.
    sobran: u64,
    /// En una entrada, las de su historial.
    sobran_antiguas: u64,
}

impl Nivel {
    fn nuevo(objeto: bool, que: Que) -> Self {
        Self {
            objeto,
            que,
            cuantos: 0,
            sitio: 0,
            campo: Que::Otro,
            sobran: 0,
            sobran_antiguas: 0,
        }
    }
}

/// Lo contado hasta ahora.
struct Cuenta {
    /// Lo reservado. Solo crece: lo que una clave repetida sustituye también cuenta. Es un límite con nombre (R80): con muchísimas
    /// claves repetidas, que ninguna versión escribe, puede rechazar una copia que la 2.1.2 acepta.
    bytes: u64,
    /// Lo más que se ha tenido además, y solo un momento: la lista vieja mientras se copia a la nueva. Los índices con los que se
    /// quitan las etiquetas repetidas ocupan siempre menos que esa lista o, si no ha crecido, que [`MARCOS`].
    un_momento: u64,
    /// Si una lista o un objeto pasa de [`LISTA`].
    larga: bool,
    niveles: [Nivel; PROFUNDIDAD],
    abiertos: usize,
}

impl Cuenta {
    fn dentro(&mut self) -> Option<&mut Nivel> {
        self.niveles.get_mut(self.abiertos.checked_sub(1)?)
    }

    /// Uno más en lo que está abierto: un elemento o un miembro. El sitio crece como en [`super::poner`].
    fn uno_mas(&mut self) {
        let Some(n) = self.dentro() else { return };
        n.cuantos += 1;
        let larga = n.cuantos > LISTA && n.que != Que::Entradas;
        let ocupa = n.que.ocupa();
        if ocupa > 0 && n.cuantos > n.sitio {
            let viejo = n.sitio;
            n.sitio += viejo.max(4);
            let mas = (n.sitio - viejo) * ocupa;
            self.bytes += mas;
            self.un_momento = self.un_momento.max(viejo * ocupa);
        }
        self.larga |= larga;
    }

    /// Empieza un valor: en una lista, es un elemento.
    fn valor(&mut self) {
        if self.dentro().is_some_and(|n| !n.objeto) {
            self.uno_mas();
        }
    }

    /// Se abre lo que hay en `json[en]`. `false` si no hay más niveles: han sobrado cierres antes, y eso no es JSON.
    fn abre(&mut self, json: &[u8], en: usize) -> Result<bool, Codigo> {
        self.valor();
        let objeto = json[en] == b'{';
        let que = match self.dentro() {
            None if objeto => Que::Raiz,
            // Los datos de antes de la versión 4 son la lista de entradas.
            None => Que::Entradas,
            Some(n) if n.objeto => n.campo,
            Some(n) => n.que.elemento(),
        };
        let nivel = Nivel::nuevo(objeto, que);
        self.bytes += match nivel.que {
            // Cada una y su sitio en el orden.
            Que::Entradas => {
                cuantos(&json[en..], MINIMO_ENTRADA)? as u64
                    * (size_of::<Hueco>() + size_of::<u32>()) as u64
            }
            Que::Versiones => {
                cuantos(&json[en..], MINIMO_VERSION)? as u64 * size_of::<Version>() as u64
            }
            _ => 0,
        };
        let Some(sitio) = self.niveles.get_mut(self.abiertos) else {
            return Ok(false);
        };
        *sitio = nivel;
        self.abiertos += 1;
        Ok(true)
    }

    fn cierra(&mut self) {
        let Some(&mut n) = self.dentro() else { return };
        // Antes de la versión 4 no había historial. Si lo trae, importarla lo recorta después, y aquí no se sabe con qué
        // versiones se queda.
        let con_historial = self.niveles[0].que == Que::Raiz;
        self.abiertos -= 1;
        let Some(fuera) = self.dentro() else {
            // Es la raíz, que hace falta al acabar.
            self.niveles[0] = n;
            return;
        };
        // En un objeto se sustituye, porque lo que vale es la última clave repetida.
        match n.que {
            Que::Etiquetas => fuera.sobran = n.cuantos.saturating_sub(ETIQUETAS),
            Que::Versiones => fuera.sobran_antiguas = n.sobran,
            Que::Entrada if fuera.que == Que::Version => fuera.sobran = n.sobran,
            Que::Entrada => {
                fuera.sobran += n.sobran + if con_historial { n.sobran_antiguas } else { 0 }
            }
            Que::Version => fuera.sobran += n.sobran,
            Que::Entradas => fuera.sobran = n.sobran,
            _ => {}
        }
    }

    /// Lo más que se ha tenido reservado a la vez.
    fn pico(&self) -> u64 {
        self.bytes + self.un_momento + MARCOS as u64
    }
}

/// Mira en una pasada los datos en claro de una copia (`checkCopyShape`), antes de [`leer_datos`](super::json_leer::leer_datos).
///
/// Da [`Codigo::CopiaConMalaForma`] si:
/// - una lista o un objeto que no es la lista de entradas pasa de [`LISTA`];
/// - leerlos reservaría más de [`ARBOL`];
/// - hay más de [`LISTA`] etiquetas por encima de [`ETIQUETAS`] en cada entrada y en cada versión (`copyExtraTags`);
/// - el nombre de un campo lleva un `\` (RT-26): ninguna versión lo escribe así.
///
/// Lo que pasa de [`PROFUNDIDAD`] es [`Codigo::Danado`], como al leerlo. Con cualquier otro JSON mal hecho puede dar que sí.
pub(crate) fn comprobar_forma(json: &[u8]) -> Result<(), Codigo> {
    contar(json).map(|_| ())
}

/// [`comprobar_forma`], con lo que ha contado que se reserva.
pub(crate) fn contar(json: &[u8]) -> Result<u64, Codigo> {
    if !anida_hasta(json, PROFUNDIDAD) {
        return Err(Codigo::Danado);
    }
    let mut c = Cuenta {
        bytes: 0,
        un_momento: 0,
        larga: false,
        niveles: [Nivel::nuevo(false, Que::Otro); PROFUNDIDAD],
        abiertos: 0,
    };
    // El último texto, que ante unos dos puntos es el nombre, y si lleva un `\`. Se mira una vez: puede haber muchos dos puntos.
    let mut ultimo: &[u8] = b"";
    let mut con_barra = false;
    let mut i = 0;
    while let Some(&b) = json.get(i) {
        let desde = i;
        i += 1;
        match b {
            b'"' => {
                i = fin_del_texto(json, i);
                ultimo = &json[desde + 1..i.min(json.len())];
                con_barra = ultimo.contains(&b'\\');
                i += 1;
                c.valor();
                let sigue = json.get(i..).unwrap_or_default().trim_ascii_start();
                let nombre = sigue.first() == Some(&b':')
                    && c.dentro()
                        .is_some_and(|n| n.objeto && n.que != Que::Colores);
                if !nombre {
                    // Dos bytes por unidad UTF-16, y nunca hay más unidades que bytes.
                    c.bytes += 2 * ultimo.len() as u64;
                }
            }
            b'{' | b'[' => {
                if !c.abre(json, desde)? {
                    return Ok(c.pico());
                }
            }
            b'}' | b']' => c.cierra(),
            b':' => {
                if let Some(n) = c.dentro().filter(|n| n.objeto) {
                    if n.que != Que::Colores && con_barra {
                        return Err(Codigo::CopiaConMalaForma);
                    }
                    n.campo = n.que.campo(ultimo);
                    c.uno_mas();
                }
            }
            b',' | b' ' | b'\t' | b'\n' | b'\r' => {}
            _ => {
                while json.get(i).is_some_and(|b| {
                    !matches!(
                        b,
                        b'"' | b'{'
                            | b'}'
                            | b'['
                            | b']'
                            | b':'
                            | b','
                            | b' '
                            | b'\t'
                            | b'\n'
                            | b'\r'
                    )
                }) {
                    i += 1;
                }
                c.valor();
            }
        }
        if c.larga || c.pico() > ARBOL {
            return Err(Codigo::CopiaConMalaForma);
        }
    }
    if c.niveles[0].sobran > LISTA {
        return Err(Codigo::CopiaConMalaForma);
    }
    Ok(c.pico())
}

/// Dónde están las comillas que cierran el texto que empieza en `i`, o el final si no las hay.
fn fin_del_texto(json: &[u8], mut i: usize) -> usize {
    loop {
        match json.get(i) {
            Some(b'\\') => i += 2,
            None | Some(b'"') => return i,
            _ => i += 1,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::super::json_leer::{MARCOS, MINIMO_ENTRADA, leer_datos};
    use super::super::modelo::{Hueco, Version};
    use super::{ARBOL, comprobar_forma, contar};
    use crate::error::Codigo;

    const MAL: Result<(), Codigo> = Err(Codigo::CopiaConMalaForma);

    /// `n` veces `uno`, con comas. Sin reservar por cada una: el canario se prueba a la vez, y el registro de reservas es finito.
    fn iguales(n: usize, uno: &str) -> String {
        let mut todas = format!("{uno},").repeat(n);
        todas.pop();
        todas
    }

    /// `n` entradas distintas con `mas`.
    fn entradas(n: usize, mas: &str) -> String {
        let todas: Vec<_> = (0..n).map(|i| entrada(i, mas)).collect();
        todas.join(",")
    }

    fn entrada(id: usize, mas: &str) -> String {
        format!(r#"{{"id":"{id}","type":"NOTE","title":"t","createdAt":1,"updatedAt":1{mas}}}"#)
    }

    fn boveda(entradas: &str) -> String {
        format!(r#"{{"entries":[{entradas}]}}"#)
    }

    fn etiquetas(n: usize) -> String {
        format!(r#","tags":[{}]"#, iguales(n, r#""a""#))
    }

    fn version(mas: &str) -> String {
        format!(r#"{{"savedAt":1,"entry":{}}}"#, entrada(0, mas))
    }

    fn da(json: &str) -> Result<(), Codigo> {
        comprobar_forma(json.as_bytes())
    }

    /// RT-21: ninguna lista ni ningún objeto pasa de 10 000, se conozca o no, salvo la lista de entradas.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn rt21_las_listas() {
        let en_la_entrada = |mas: &str| boveda(&entrada(0, mas));
        for (raiz, uno) in [
            (r#"{"tagColors":{~}}"#.into(), r#""a":"RED""#),
            (r#"{"folders":[~]}"#.into(), r#"{"id":"","name":""}"#),
            (
                r#"{"views":[~]}"#.into(),
                r#"{"id":"","name":"","filter":{}}"#,
            ),
            (
                r#"{"views":[{"id":"","name":"","filter":{"tags":[~]}}]}"#.into(),
                r#""a""#,
            ),
            (en_la_entrada(r#","history":[~]"#), &*version("")),
            (en_la_entrada(r#","nuevo":[~]"#), "1"),
            (en_la_entrada(r#","nuevo":{~}"#), r#""a":1"#),
            (r#"{"nuevo":{"entries":[~]}}"#.into(), "{}"),
            ("{~}".into(), r#""name":"""#),
        ] {
            let con = |n| raiz.replace('~', &iguales(n, uno));
            let justa = con(10_000);
            assert_eq!(da(&justa), Ok(()), "{raiz}");
            assert!(leer_datos(justa.as_bytes(), 4).is_ok(), "{raiz}");
            assert_eq!(da(&con(10_001)), MAL, "{raiz}");
        }
        let muchas = iguales(10_001, &entrada(0, ""));
        assert_eq!(da(&boveda(&muchas)), Ok(()));
        assert_eq!(da(&format!("[{muchas}]")), Ok(()));
    }

    /// El tope, con su número: los demás tests lo usan por su nombre y lo seguirían si cambiara.
    #[test]
    fn el_tope_del_arbol() {
        assert_eq!(ARBOL, 274_726_912);
    }

    /// M-1 de la revisión de la 3.9: cada byte se mira un número fijo de veces. Un texto de 500 kB y, detrás, otro tanto de cada
    /// signo, en objetos y listas que no llegan a 10 000 miembros.
    #[test]
    #[cfg_attr(miri, ignore = "1 MB")]
    fn un_texto_largo_no_cuesta_el_cuadrado() {
        let largo = "x".repeat(500_000);
        for mas in [":", "\":\":", ",", " ", "1 ", "\"\" ", "[]", "{}"] {
            for (abre, cierra) in [("{", "},"), ("[", "],")] {
                let uno = format!("{abre}{}{cierra}", mas.repeat(9_000));
                let muchos = uno.repeat(500_000 / uno.len() + 1);
                let json = format!(r#"{{"zz":["{largo}",{muchos}1]}}"#);
                let desde = std::time::Instant::now();
                assert_eq!(da(&json), Ok(()), "{abre}{mas}");
                // El lector, que va después, tampoco. La mayoría no son JSON.
                let _ = leer_datos(json.as_bytes(), 4);
                assert!(
                    desde.elapsed().as_secs() < 2,
                    "{abre}{mas}: {:?}",
                    desde.elapsed()
                );
            }
        }
    }

    /// Lo contado, exacto: cada entrada, su sitio en el orden, sus versiones y dos bytes por letra.
    #[test]
    fn lo_que_se_cuenta() {
        let una = entrada(7, &format!(r#","history":[{0},{0}]"#, version("")));
        let letras = 3 * "0NOTEt".len();
        let cada = size_of::<Hueco>() + size_of::<u32>() + 2 * size_of::<Version>() + 2 * letras;
        for json in [format!("[{una},{una}]"), boveda(&format!("{una},{una}"))] {
            assert_eq!(contar(json.as_bytes()), Ok((2 * cada + MARCOS) as u64));
        }
        // Las entradas que no se leen no reservan más que las que cabrían.
        let nada = format!("[{}]", iguales(20_000, "{}"));
        let caben = nada.len() / MINIMO_ENTRADA;
        assert!(contar(nada.as_bytes()).expect("cabe") < (700 * caben + MARCOS) as u64);
    }

    /// RT-21: el tope del árbol, con lo que de verdad ocupa cada cosa.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn rt21_el_arbol() {
        // 24 MiB de etiquetas vacías, y ninguna lista larga. En una vista no son sobrantes. Con punteros de 32 bits ocupan la
        // mitad, y hace falta el doble.
        let vista =
            r#"{"id":"","name":"","filter":{"tags":[~]}}"#.replace('~', &iguales(8_200, r#""""#));
        let vistas = 8_000 / size_of::<usize>();
        let json = format!(r#"{{"views":[{}]}}"#, iguales(vistas, &vista));
        assert_eq!(da(&json), MAL);
        // Un texto, a dos bytes por letra.
        let largo = |n: u64| {
            format!(
                r#"{{"name":"{}"}}"#,
                "x".repeat(usize::try_from(n).expect("cabe"))
            )
        };
        assert_eq!(da(&largo(ARBOL / 2)), MAL);
        assert_eq!(da(&largo(ARBOL / 2 - (1 << 20))), Ok(()));
        // El nombre de un campo no ocupa nada, y el de una etiqueta con color, sí.
        let nombre = |raiz: &str| {
            let largo = "x".repeat(1 << 20);
            contar(format!(r#"{{"{raiz}":{{"{largo}":"RED"}}}}"#).as_bytes()).expect("cabe")
        };
        assert!(nombre("nuevo") < 1 << 20);
        assert!(nombre("tagColors") > 2 << 20);
    }

    /// RT-25: las etiquetas por encima de diez, sumadas en las entradas y en sus versiones. Con una clave repetida vale la última.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado")]
    fn rt25_las_etiquetas_sobrantes() {
        let v4 = |cada: usize, mas: &str| boveda(&entradas(100, &(etiquetas(cada) + mas)));
        assert_eq!(da(&v4(110, "")), Ok(()));
        let una_mas = format!(
            r#","history":[{},{}]"#,
            version(&etiquetas(10)),
            version(&etiquetas(11))
        );
        assert_eq!(da(&v4(109, &una_mas)), Ok(()));
        assert_eq!(da(&v4(110, &una_mas)), MAL);
        assert_eq!(da(&v4(111, "")), MAL);
        assert_eq!(da(&v4(111, &etiquetas(0))), Ok(()));
        assert_eq!(da(&v4(111, r#","tags":null"#)), MAL);
        // Con el historial, la entrada de una versión o la lista de entradas repetidos, también la última.
        let muchas = etiquetas(200);
        let repetida = format!(
            r#"{{"savedAt":1,"entry":{},"entry":{}}}"#,
            entrada(0, &muchas),
            entrada(0, "")
        );
        for historial in [
            format!(r#","history":[{}],"history":[]"#, version(&muchas)),
            format!(r#","history":[{repetida}]"#),
        ] {
            assert_eq!(da(&boveda(&entradas(100, &historial))), Ok(()));
        }
        let muchas = entradas(100, &muchas);
        assert_eq!(
            da(&format!(r#"{{"entries":[{muchas}],"entries":[]}}"#)),
            Ok(())
        );
        assert_eq!(
            da(&format!(r#"{{"entries":[],"entries":[{muchas}]}}"#)),
            MAL
        );
        // Las de una versión dentro de otra se tiran al leer.
        let honda = version(&format!(r#","history":[{}]"#, version(&etiquetas(9_000))));
        assert_eq!(
            da(&boveda(&entradas(2, &format!(r#","history":[{honda}]"#)))),
            Ok(())
        );
        // Antes de la versión 4, las de las entradas sí; las del historial, no, porque importarla lo recorta después.
        let v3 = |cada: usize, mas: &str| format!("[{}]", entradas(100, &(etiquetas(cada) + mas)));
        assert_eq!(da(&v3(110, &una_mas)), Ok(()));
        assert_eq!(da(&v3(111, "")), MAL);
    }

    /// RT-26: un `\` en el nombre de un campo, a cualquier profundidad y también en lo que no se conoce.
    #[test]
    fn rt26_los_nombres_con_escapes() {
        for json in [
            r#"{"tag\u0043olors":{"a":"RED"}}"#.into(),
            r#"{"entr\/ies":[]}"#.into(),
            boveda(r#"{"ti\u0074le":"t"}"#),
            boveda(&entrada(0, r#","fields":[{"na\u006de":"n"}]"#)),
            r#"[{"created\u0041t":1}]"#.into(),
            r#"{"nuevo":{"a\n" :1}}"#.into(),
            r#"{"nuevo":{"tagColors":{"a\n":1}}}"#.into(),
        ] {
            assert_eq!(da(&json), MAL, "{json}");
        }
        for json in [
            boveda(&entrada(0, r#","notes":"\u0041\"","tags":["\n"]"#)),
            r#"{"tagColors":{"a\"b":"BLUE","x\\y":"RED","c\u0007":"RED"}}"#.into(),
        ] {
            assert_eq!(da(&json), Ok(()), "{json}");
            assert!(leer_datos(json.as_bytes(), 4).is_ok(), "{json}");
        }
    }

    /// Lo que no es JSON lo dice el lector, salvo la profundidad, que va antes que nada. Ninguno se sale de su sitio.
    #[test]
    fn lo_que_no_es_json() {
        let hondo = |n: usize| format!(r#"{{"x":{}{}}}"#, "[".repeat(n), "]".repeat(n));
        assert_eq!(da(&hondo(15)), Ok(()));
        assert_eq!(da(&hondo(16)), Err(Codigo::Danado));
        let sobran = format!("{}{}", "]".repeat(9), "[".repeat(25));
        for json in [
            "",
            "\"",
            "\"\\",
            "{\"a",
            ":",
            "[}",
            "]]",
            "{\"entries\":[",
            "[[",
            "5",
            &sobran,
        ] {
            assert_eq!(da(json), Ok(()), "{json}");
            assert_eq!(
                leer_datos(json.as_bytes(), 4).err(),
                Some(Codigo::Danado),
                "{json}"
            );
        }
    }
}
