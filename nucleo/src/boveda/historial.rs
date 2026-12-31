// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El historial de una entrada y la fecha de su contraseña: `vault/EntryHistory.kt` de la 2.1.2.

use super::limites::recortar_historial;
use super::modelo::{Entrada, Ficha, Tipo, Version};
use super::texto::Texto;
use crate::error::Codigo;
use crate::prim::reservar;

/// El campo de una wifi que lleva su contraseña (`WIFI_PASSWORD_KEY`).
const CONTRASENA_WIFI: &str = "password";

/// `nueva`, que va a sustituir a `antes`, tal como se guarda (`withVersion`): con la fecha de su contraseña y, si cambia algo más
/// que su uso, con `antes` delante de su historial.
///
/// Si no hay memoria, `nueva` se borra al soltarse.
pub(crate) fn con_version(
    antes: &Entrada,
    mut nueva: Entrada,
    ahora: i64,
) -> Result<Entrada, Codigo> {
    // Lo que diga quien llama de la fecha no cuenta.
    nueva.ficha.contrasena_cambiada = if misma_contrasena(&nueva.ficha, &antes.ficha) {
        fecha_que_queda(antes)
    } else {
        Some(ahora)
    };
    if nueva.ficha.igual_salvo_fechas(&antes.ficha) {
        return Ok(nueva);
    }
    let version = Version {
        guardada: ahora,
        ficha: antes.ficha.copiar_sin_antiguas()?,
    };
    reservar(&mut nueva.historial, 1)?;
    nueva.historial.insert(0, version);
    recortar_historial(&mut nueva)?;
    Ok(nueva)
}

/// La contraseña de una ficha que tiene fecha y se mira en «Salud» (`passwordForHealth`); `None`, ninguna o vacía.
pub(super) fn contrasena(f: &Ficha) -> Option<&Texto> {
    let contrasena = match f.tipo {
        Tipo::Acceso => Some(&f.contrasena),
        Tipo::Wifi => {
            let mut campos = f.campos.iter();
            campos.find(|c| c.id.es(CONTRASENA_WIFI)).map(|c| &c.valor)
        }
        _ => None,
    };
    contrasena.filter(|c| !c.es_vacio())
}

fn misma_contrasena(a: &Ficha, b: &Ficha) -> bool {
    match (contrasena(a), contrasena(b)) {
        (Some(a), Some(b)) => a.igual(b),
        (a, b) => a.is_none() && b.is_none(),
    }
}

/// La fecha de la contraseña de `antes`, para que un cambio que no la toca no la pierda (`frozenPasswordMark`).
pub(super) fn fecha_que_queda(antes: &Entrada) -> Option<i64> {
    let f = &antes.ficha;
    f.contrasena_cambiada
        .or_else(|| contrasena(f).map(|_| ultimo_cambio(antes)))
}

/// Cuándo se puso la contraseña de una entrada que no lo dice (`lastPasswordChange`): cuando dejó de estar la de antes, por su
/// historial o por la lista de la 1.4.3; si no se sabe, en su última edición.
fn ultimo_cambio(e: &Entrada) -> i64 {
    let mut versiones = e.historial.iter();
    let otra = versiones.find(|v| !misma_contrasena(&v.ficha, &e.ficha));
    let lista = e.ficha.contrasenas.iter().map(|c| c.cambiada).max();
    let lista = lista.filter(|_| e.ficha.tipo == Tipo::Acceso);
    let fecha = otra.map(|v| v.guardada).max(lista);
    fecha.unwrap_or(e.ficha.cambiada)
}

#[cfg(test)]
mod tests {
    use super::con_version;
    use crate::asignador::pruebas::borrados;
    use crate::asignador::pruebas::{fallando_la, sin_borrar};
    use crate::boveda::json_escribir::escribir_datos;
    use crate::boveda::json_leer::leer_datos;
    use crate::boveda::modelo::{DatosRef, Entrada, Hueco, Organizacion};
    use crate::error::Codigo;
    use crate::prim::fallos;

    /// Una entrada, con los `campos` que se digan, en el orden del JSON.
    fn entrada(campos: &str) -> Entrada {
        let json = format!(r#"{{"entries":[{{{campos}}}]}}"#);
        let mut datos = leer_datos(json.as_bytes(), 4).expect("se lee");
        datos.almacen.remove(0).0.expect("está")
    }

    fn json(e: Entrada) -> String {
        let bytes = escribir_datos(&DatosRef {
            almacen: &[Hueco(Some(e))],
            orden: &[0],
            organizacion: &Organizacion::vacia(),
        })
        .expect("se escribe");
        let todo = String::from_utf8(bytes.to_vec()).expect("es UTF-8");
        let dentro = todo.strip_prefix(r#"{"entries":[{"#);
        dentro
            .and_then(|t| t.strip_suffix("}]}"))
            .expect("es una")
            .to_owned()
    }

    fn pasa(antes: &str, nueva: &str, ahora: i64) -> String {
        json(con_version(&entrada(antes), entrada(nueva), ahora).expect("cabe"))
    }

    const FICHA: &str =
        r#""id":"a","type":"LOGIN","title":"t","password":"p","createdAt":1,"updatedAt":2"#;

    /// La versión es la entrada de antes sin adjuntos, historial ni la lista de contraseñas de la 1.4.3; lo demás, igual, y la más
    /// nueva delante.
    #[test]
    fn lo_que_guarda_una_version() {
        let antes = concat!(
            r#""id":"a","type":"LOGIN","title":"t","password":"p","totp":{"secret":"GE","issuer":"i","digits":8},"createdAt":1,"#,
            r#""updatedAt":2,"tags":["x"],"passwordHistory":[{"password":"q","changedAt":1}],"#,
            r#""attachments":[{"id":"a1","name":"n","size":1,"sha256":"s","key":"k"}],"folderId":"c","#,
            r#""fields":[{"id":"f","name":"n","kind":"DATE","value":"v","expires":true}],"#,
            r#""history":[{"savedAt":5,"entry":{"id":"a","type":"LOGIN","title":"vieja","createdAt":1,"updatedAt":1}}],"#,
            r#""lastUsedAt":9,"passwordChangedAt":3"#
        );
        let nueva = antes.replace(r#""title":"t""#, r#""title":"nuevo""#);
        let version = concat!(
            r#"{"savedAt":100,"entry":{"id":"a","type":"LOGIN","title":"t","password":"p","totp":{"secret":"GE","issuer":"i","digits":8},"#,
            r#""createdAt":1,"updatedAt":2,"tags":["x"],"folderId":"c","#,
            r#""fields":[{"id":"f","name":"n","kind":"DATE","value":"v","expires":true}],"lastUsedAt":9,"passwordChangedAt":3}},"#
        );
        let espera = nueva.replace(r#""history":["#, &format!(r#""history":[{version}"#));
        assert_eq!(pasa(antes, &nueva, 100), espera);
    }

    /// El uso, la hora del cambio, los adjuntos, el historial y las contraseñas de antes no hacen una versión. La carpeta, sí.
    #[test]
    fn lo_que_no_es_un_cambio() {
        let marcada = format!(r#"{FICHA},"passwordChangedAt":2"#);
        assert_eq!(
            pasa(FICHA, FICHA, 100),
            marcada,
            "ni la fecha de la contraseña"
        );
        for nueva in [
            FICHA.replace(r#""updatedAt":2"#, r#""updatedAt":7"#),
            format!(r#"{FICHA},"lastUsedAt":7"#),
            format!(r#"{FICHA},"passwordHistory":[{{"password":"q","changedAt":1}}]"#),
            format!(
                r#"{FICHA},"attachments":[{{"id":"a1","name":"n","size":1,"sha256":"s","key":"k"}}]"#
            ),
        ] {
            assert!(!pasa(FICHA, &nueva, 100).contains("history"), "{nueva}");
        }
        for nueva in [
            format!(r#"{FICHA},"folderId":"c""#),
            format!(r#"{FICHA},"deletedAt":7"#),
            FICHA.replace("LOGIN", "NOTE"),
        ] {
            assert!(
                pasa(FICHA, &nueva, 100).contains(r#""history":[{"savedAt":100,"#),
                "{nueva}"
            );
        }
    }

    /// `PasswordMarkTest`: una contraseña nueva se fecha ahora; si no cambia, se queda con la fecha que se le conocía, y sin
    /// contraseña no hay fecha.
    #[test]
    fn la_fecha_de_la_contrasena() {
        let fecha = |antes: &str, nueva: &str| {
            let e = con_version(&entrada(antes), entrada(nueva), 100).expect("cabe");
            e.ficha.contrasena_cambiada
        };
        assert_eq!(fecha(FICHA, FICHA), Some(2), "la última edición");
        assert_eq!(
            fecha(FICHA, &FICHA.replace(r#""p""#, r#""otra""#)),
            Some(100)
        );
        assert_eq!(
            fecha(FICHA, &FICHA.replace(r#""password":"p","#, "")),
            Some(100)
        );
        // La que dice quien llama no vale; la de antes, sí.
        let puesta = format!(r#"{FICHA},"passwordChangedAt":50"#);
        assert_eq!(fecha(FICHA, &puesta), Some(2));
        assert_eq!(fecha(&puesta, FICHA), Some(50));
        let sin = FICHA.replace(r#""password":"p","#, "");
        assert_eq!(fecha(&sin, &sin), None);
        assert_eq!(fecha(&sin, FICHA), Some(100));
        // De la lista de la 1.4.3, la más nueva, y solo en un acceso.
        let lista = format!(
            r#"{FICHA},"passwordHistory":[{{"password":"q","changedAt":7}},{{"password":"r","changedAt":8}}]"#
        );
        assert_eq!(fecha(&lista, FICHA), Some(8));
        // Del historial, la primera versión que tenía otra; y de las dos, la más nueva.
        let version = |cuando: i64, contrasena: &str| {
            format!(
                r#"{{"savedAt":{cuando},"entry":{{"id":"a","type":"LOGIN","title":"t","password":"{contrasena}","createdAt":1,"updatedAt":1}}}}"#
            )
        };
        let historial = format!(
            "{},{},{}",
            version(30, "p"),
            version(20, "x"),
            version(25, "y")
        );
        assert_eq!(
            fecha(&format!(r#"{FICHA},"history":[{historial}]"#), FICHA),
            Some(20)
        );
        let las_dos = lista.replace(r#""changedAt":8"#, r#""changedAt":21"#);
        assert_eq!(
            fecha(&format!(r#"{las_dos},"history":[{historial}]"#), FICHA),
            Some(21)
        );
    }

    /// La de una wifi está en su campo «password», la primera que haya; la de los demás tipos no cuenta (`passwordForHealth`).
    #[test]
    fn la_contrasena_de_cada_tipo() {
        let fecha = |antes: &str, nueva: &str| {
            let e = con_version(&entrada(antes), entrada(nueva), 100).expect("cabe");
            e.ficha.contrasena_cambiada
        };
        let wifi = |valor: &str| {
            format!(
                r#""id":"a","type":"WIFI","title":"t","password":"nada","createdAt":1,"updatedAt":2,"passwordHistory":[{{"password":"q","changedAt":7}}],"fields":[{{"id":"ssid","name":"n","kind":"TEXT","value":"red"}},{{"id":"{}","name":"n","kind":"HIDDEN","value":"{valor}"}}]"#,
                super::CONTRASENA_WIFI
            )
        };
        assert_eq!(
            fecha(&wifi("p"), &wifi("p")),
            Some(2),
            "sin mirar la lista de un acceso"
        );
        assert_eq!(fecha(&wifi("p"), &wifi("q")), Some(100));
        assert_eq!(fecha(&wifi(""), &wifi("")), None);
        for tipo in ["NOTE", "SEED", "CARD"] {
            let otra = FICHA.replace("LOGIN", tipo);
            assert_eq!(
                fecha(&otra, &otra.replace(r#""p""#, r#""q""#)),
                None,
                "{tipo}"
            );
        }
    }

    /// Con el historial lleno, la versión nueva entra y sale la más vieja por su fecha, esté donde esté.
    #[test]
    fn el_historial_no_pasa_de_20() {
        let version = |n: i64| {
            format!(
                r#"{{"savedAt":{n},"entry":{{"id":"a","type":"NOTE","title":"v","createdAt":1,"updatedAt":1}}}}"#
            )
        };
        let llena: Vec<_> = (0..20).map(|n| version((n + 7) % 20)).collect();
        let antes = format!(r#"{FICHA},"history":[{}]"#, llena.join(","));
        let e = con_version(
            &entrada(&antes),
            entrada(&antes.replace(r#""t""#, r#""u""#)),
            100,
        )
        .expect("cabe");
        let fechas: Vec<_> = e.historial.iter().map(|v| v.guardada).collect();
        let espera: Vec<_> = core::iter::once(100)
            .chain((0..20).map(|n| (n + 7) % 20).filter(|&n| n != 0))
            .collect();
        assert_eq!(fechas, espera);
        assert_eq!(e.historial.capacity(), 20, "sin el sitio de la quitada");
        // Si no cabe ni la más nueva, no queda nada reservado.
        let grande = format!(r#"{FICHA},"notes":"{}""#, "x".repeat(70_000));
        let e = con_version(&entrada(&grande), entrada(FICHA), 100).expect("cabe");
        assert_eq!((e.historial.len(), e.historial.capacity()), (0, 0));
    }

    /// Falle la reserva del asignador que falle, sale `SinMemoria`, sin *panic* y con todo soltado.
    #[test]
    fn sin_memoria_en_cada_reserva() {
        let antes = concat!(
            r#""id":"a","type":"LOGIN","title":"t","username":"u","password":"p","url":"w","notes":"n","seedWords":"s","#,
            r#""totp":{"secret":"GE","issuer":"i","account":"c","algorithm":"SHA256"},"createdAt":1,"updatedAt":2,"tags":["x","y"],"#,
            r#""identitySeed":"is","card":"cc","verifiedBy":"vk","folderId":"c","#,
            r#""fields":[{"id":"f","name":"n","kind":"DATE","value":"v"}]"#
        );
        let version = r#"{"savedAt":1,"entry":{"id":"a","type":"NOTE","title":"v","createdAt":1,"updatedAt":1}}"#;
        let llena = format!(r#"{antes},"history":[{}]"#, [version; 20].join(","));
        // Con el historial lleno, una más: la lista sin la que se quita.
        for (antes, todas) in [(antes, 25), (&*llena, 26)] {
            for n in 1.. {
                let (vieja, nueva) = (entrada(antes), entrada(&antes.replace(r#""t""#, r#""u""#)));
                let habia = sin_borrar();
                let (hecho, ha_fallado) = fallando_la(n, || con_version(&vieja, nueva, 100));
                if !ha_fallado {
                    assert!(hecho.is_ok());
                    assert_eq!(n - 1, todas, "todas las reservas, ni una más");
                    break;
                }
                assert_eq!(hecho.err(), Some(Codigo::SinMemoria), "la {n}");
                // `nueva` se ha soltado, así que hay menos que antes.
                assert!(sin_borrar().wrapping_sub(habia).cast_signed() < 0);
            }
        }
    }

    /// `nueva` se borra también cuando no hay memoria para su versión.
    #[test]
    fn lo_que_no_se_guarda_se_borra() {
        let vieja = entrada(FICHA);
        let notas = "secreto".repeat(100);
        let nueva = entrada(&format!(
            r#""id":"a","type":"LOGIN","title":"t","password":"p","notes":"{notas}","createdAt":1,"updatedAt":2"#
        ));
        let antes = borrados();
        fallos::fallar_la(1);
        assert_eq!(
            con_version(&vieja, nueva, 100).err(),
            Some(Codigo::SinMemoria)
        );
        assert!(borrados() - antes >= 1400);
    }
}
