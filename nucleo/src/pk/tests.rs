// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Los vectores de Ed25519, Ed25519ph y X25519, y los casos frontera, también en Rust (N-1 de la revisión de la 2.1): los
//! diferenciales de Kotlin corren en `x86_64` con `simd`, y los móviles usan el código `serial` de `curve25519-dalek`, de 64 o de
//! 32 bits. La CI pasa esto en los tres.

use ed25519_dalek::{Digest, Sha512};
use sha2::Sha256;
use x25519_dalek::{PublicKey, StaticSecret};

use super::firma::{verificar, verificar_ph};
use super::hpke::{ClaveDestinatario, enviar};
use super::identidad::{Identidad, huella};
use super::mensaje::{self, Abierto, Destinatario};
use super::{Tipo, cabecera};
use crate::error::Codigo;
use crate::formato::base64;
use crate::prim::{fallos, hex};

const RFC_8032: &str = include_str!("../../../app/src/test/resources/vectors/rfc8032.txt");
const RFC_7748: &str = include_str!("../../../app/src/test/resources/vectors/rfc7748.txt");
const A5_04: &str = include_str!("../../../app/src/test/resources/vectors/hpke-pq-04-A5.txt");
const A5_05: &str = include_str!("../../../app/src/test/resources/vectors/hpke-pq-05-A5.txt");
const GUARDADOS: &str = include_str!("../../../app/src/test/resources/vectors/seguridad-pk.json");
const FRONTERA: &str = include_str!("../../../app/src/test/resources/vectors/ed25519-frontera.txt");
const ENTRADAS_MALAS: &str =
    include_str!("../../../app/src/test/resources/vectors/xwing-entradas-malas.txt");

/// El valor de `nombre` en un archivo de líneas `nombre=hex`.
fn valor(archivo: &str, nombre: &str) -> Vec<u8> {
    let linea = archivo
        .lines()
        .find_map(|l| l.strip_prefix(nombre)?.strip_prefix('='));
    hex(linea.unwrap_or_else(|| panic!("falta {nombre}")))
}

fn valor32(archivo: &str, nombre: &str) -> [u8; 32] {
    valor(archivo, nombre).try_into().expect("32 bytes")
}

fn sha512(datos: &[u8]) -> Sha512 {
    Sha512::new_with_prefix(datos)
}

#[test]
fn ed25519_rfc_8032() {
    for prueba in ["test1", "test2", "test3", "test1024", "sha-abc"] {
        let v = |campo: &str| valor(RFC_8032, &format!("ed25519-{prueba}.{campo}"));
        let id =
            Identidad::con_clave_de_prueba(&valor32(RFC_8032, &format!("ed25519-{prueba}.secret")));
        let (publica, mensaje, firma) = (v("public"), v("message"), v("signature"));
        assert_eq!(id.ed()[..], publica[..], "{prueba}");
        assert_eq!(id.firmar(&mensaje)[..], firma[..], "{prueba}");
        assert!(verificar(&publica, &mensaje, &firma), "{prueba}");
        // Un bit de cualquiera de los tres, y ya no vale.
        for i in 0..firma.len() {
            let mut otra = firma.clone();
            otra[i] ^= 1;
            assert!(!verificar(&publica, &mensaje, &otra), "{prueba}, {i}");
        }
        let mut otro = mensaje.clone();
        otro.push(0);
        assert!(!verificar(&publica, &otro, &firma), "{prueba}");
        let mut cambiada = publica.clone();
        cambiada[0] ^= 1;
        assert!(!verificar(&cambiada, &mensaje, &firma), "{prueba}");
    }
}

#[test]
fn ed25519ph_rfc_8032_y_con_contexto() {
    let id = Identidad::con_clave_de_prueba(&valor32(RFC_8032, "ed25519ph-abc.secret"));
    let publica = valor(RFC_8032, "ed25519ph-abc.public");
    assert_eq!(id.ed()[..], publica[..]);
    let datos = sha512(&valor(RFC_8032, "ed25519ph-abc.message"));
    let contextos = ["", "seguridad-file-sig-v1", "seguridad-file-msg-sig-v1"];
    let firmas = contextos.map(|c| {
        let punto = if c.is_empty() { "" } else { "." };
        valor(RFC_8032, &format!("ed25519ph-abc.signature{punto}{c}"))
    });
    for (i, contexto) in contextos.iter().enumerate() {
        let hecha = id
            .firmar_ph(contexto.as_bytes(), datos.clone())
            .expect("cabe");
        assert_eq!(hecha[..], firmas[i][..], "«{contexto}»");
        // Cada firma vale solo con su contexto, y nunca como Ed25519 puro, ni del resumen ni de los datos.
        for (j, firma) in firmas.iter().enumerate() {
            let vale = verificar_ph(&publica, contexto.as_bytes(), datos.clone(), firma);
            assert_eq!(vale, i == j, "«{contexto}», {j}");
        }
        assert!(!verificar(&publica, &datos.clone().finalize(), &firmas[i]));
        assert!(!verificar(&publica, b"abc", &firmas[i]));
        assert!(!verificar_ph(
            &publica,
            contexto.as_bytes(),
            sha512(b"abd"),
            &firmas[i]
        ));
    }
    // Un contexto de más de 255 bytes no existe en el RFC: ni se firma ni entra en *panic*.
    let largo = [b'a'; 256];
    assert!(id.firmar_ph(&largo, datos.clone()).is_err());
    assert!(!verificar_ph(&publica, &largo, datos, &firmas[0]));
}

#[test]
fn x25519_rfc_7748() {
    let x25519 = |escalar: [u8; 32], u: [u8; 32]| {
        *StaticSecret::from(escalar)
            .diffie_hellman(&PublicKey::from(u))
            .as_bytes()
    };
    let v = |nombre: &str| valor32(RFC_7748, nombre);
    for n in 1..=2 {
        let campo = |c: &str| v(&format!("x25519-{n}.{c}"));
        assert_eq!(x25519(campo("scalar"), campo("u")), campo("output"), "{n}");
    }
    let mut base = [0; 32];
    base[0] = 9;
    let (mut escalar, mut punto) = (base, base);
    for vuelta in 1..=1000 {
        (escalar, punto) = (x25519(escalar, punto), escalar);
        if vuelta == 1 {
            assert_eq!(escalar, v("x25519-iterated.1"));
        }
    }
    assert_eq!(escalar, v("x25519-iterated.1000"));
    let (a, b) = (v("x25519-dh.a.secret"), v("x25519-dh.b.secret"));
    assert_eq!(x25519(a, base), v("x25519-dh.a.public"));
    assert_eq!(x25519(b, base), v("x25519-dh.b.public"));
    assert_eq!(x25519(a, v("x25519-dh.b.public")), v("x25519-dh.shared"));
    assert_eq!(x25519(b, v("x25519-dh.a.public")), v("x25519-dh.shared"));
}

/// El A.5 de las dos versiones del borrador (R17-6): la clave pública, la encapsulación, sellar, abrir y exportar, en los dos
/// sentidos.
#[test]
fn xwing_a5() {
    for (version, a5) in [("04", A5_04), ("05", A5_05)] {
        let v = |nombre: &str| valor(a5, nombre);
        let (info, aad, claro, sellado) = (v("info"), v("aad"), v("pt"), v("ct"));
        let (contexto, exportada) = (v("exporter_context"), v("exported_value"));
        let yo = Identidad::con_clave_de_prueba(&valor32(a5, "skRm"));
        assert!(yo.kem()[..] == v("pkRm")[..], "{version}");
        let para = ClaveDestinatario::leer(&yo.kem()).expect("vale");
        let ikm = v("ikmE").try_into().expect("64 bytes");
        let (enc, mut emisor) = enviar(&para, &info, &ikm).expect("cifra");
        assert!(enc[..] == v("enc")[..], "{version}");
        let mut buf = Vec::with_capacity(claro.len() + 16);
        buf.extend_from_slice(&claro);
        emisor.sellar(&aad, &mut buf).expect("cabe");
        assert_eq!(buf, sellado, "{version}");
        let mut clave = [0; 32];
        emisor.exportar(&contexto, &mut clave).expect("cabe");
        assert_eq!(clave[..], exportada[..], "{version}");

        let recibir = || yo.recibir(&enc, &info).expect("vale");
        let mut clave = [0; 32];
        recibir().exportar(&contexto, &mut clave).expect("cabe");
        assert_eq!(clave[..], exportada[..], "{version}");
        assert_eq!(
            recibir().abrir(&aad, &mut sellado.clone()),
            Ok(&mut claro.clone()[..])
        );
        // Un bit de lo sellado, de los datos asociados o del `info`, y no se abre.
        let mut otro = sellado.clone();
        otro[0] ^= 1;
        assert_eq!(recibir().abrir(&aad, &mut otro), Err(Codigo::NoEsParaTi));
        let mut sellado = sellado.clone();
        assert_eq!(recibir().abrir(b"", &mut sellado), Err(Codigo::NoEsParaTi));
        assert_eq!(
            yo.recibir(&enc, b"")
                .expect("vale")
                .abrir(&aad, &mut sellado),
            Err(Codigo::NoEsParaTi)
        );
    }
}

/// La columna `rust` de los casos frontera, recalculada en los dos modos. La `bc`, y otra vez esta en Ed25519 puro por el
/// puente, las recalcula `FirmasDiferencialTest` en Kotlin.
#[test]
fn casos_frontera() {
    let mut casos = [0; 2];
    for linea in FRONTERA.lines().filter(|l| !l.starts_with('#')) {
        let campos: Vec<&str> = linea.split(' ').collect();
        let [nombre, categoria, ed, firma, mensaje, bc, rust] = campos[..] else {
            panic!("{linea}")
        };
        let (ed, firma, mensaje) = (hex(ed), hex(firma), hex(mensaje));
        let ph = nombre.starts_with("ph-");
        let vale = if ph {
            verificar_ph(&ed, b"seguridad-file-sig-v1", sha512(&mensaje), &firma)
        } else {
            verificar(&ed, &mensaje, &firma)
        };
        assert_eq!(vale, rust == "si", "{nombre}");
        assert!(bc == "si" || !vale, "{nombre}: de más");
        if bc == "si" && !vale {
            let admitida = ["a-mixto", "r-mixto", "a-orden-pequeno", "r-orden-pequeno"];
            assert!(
                categoria.split('+').any(|c| admitida.contains(&c)),
                "{nombre}: {categoria}"
            );
        }
        casos[usize::from(ph)] += 1;
    }
    assert_eq!(casos, [596, 272]);
}

/// Lo que no mide lo que debe no vale, y no entra en *panic*.
#[test]
fn otros_largos() {
    let id = Identidad::con_clave_de_prueba(&[7; 32]);
    let (ed, firma) = (id.ed(), id.firmar(b"hola"));
    assert!(verificar(&ed, b"hola", &firma));
    let larga = |b: &[u8]| [b, &[0]].concat();
    for (e, f) in [
        (&ed[..31], &firma[..]),
        (&larga(&ed), &firma),
        (&[], &firma),
        (&ed, &firma[..63]),
        (&ed, &larga(&firma)),
        (&ed, &[]),
    ] {
        assert!(!verificar(e, b"hola", f), "{} y {}", e.len(), f.len());
        assert!(!verificar_ph(e, b"", sha512(b"hola"), f));
    }
}

/// Solo una huella con ceros delante en algún grupo demuestra que se rellenan.
#[test]
fn huella_con_ceros_delante() {
    let mut ed = [0; 32];
    let grupos = (0..=255u8).flat_map(|i| {
        ed[0] = i;
        let h = huella(&ed, &[0; 1216]);
        assert!(h.iter().enumerate().all(|(n, c)| if n % 6 == 5 {
            *c == b' '
        } else {
            c.is_ascii_digit()
        }));
        h.chunks(6).map(|g| g[0]).collect::<Vec<_>>()
    });
    assert!(grupos.filter(|c| *c == b'0').count() > 50);
}

/// El valor `bueno` con el `cambio` de una línea de `xwing-entradas-malas.txt`: `=`, `largo:N` o `posición:hex`.
fn cambiado(bueno: &[u8], cambio: &str) -> Vec<u8> {
    let mut valor = bueno.to_vec();
    if let Some(largo) = cambio.strip_prefix("largo:") {
        valor.resize(largo.parse().expect("un número"), 0);
    } else if cambio != "=" {
        let (desde, bytes) = cambio.split_once(':').expect("posición:hex");
        let (desde, bytes) = (desde.parse::<usize>().expect("un número"), hex(bytes));
        valor[desde..desde + bytes.len()].copy_from_slice(&bytes);
    }
    valor
}

/// R17-1: la columna `rust` de los 636 casos de `xwing-entradas-malas.txt`, recalculada con lo que sale: cifrar para una clave,
/// sacar el secreto de una encapsulación y abrir. La `bc` la recalcula `MensajeDiferencialTest` en Kotlin. Sin el sondeo de
/// [`ClaveDestinatario::leer`] falla: el crate cifra para las 14 claves de orden pequeño.
#[test]
fn entradas_malas() {
    const INFO: &[u8] = b"seguridad-msg-v1";
    const EXPORTACION: &[u8] = b"seguridad-file-key-v1";
    let base = |nombre: &str| {
        let linea = ENTRADAS_MALAS
            .lines()
            .find_map(|l| l.strip_prefix("base ")?.strip_prefix(nombre));
        hex(linea.expect(nombre))
    };
    let resumen = |partes: &[&[u8]]| {
        let r = partes.iter().fold(Sha256::new(), Sha256::chain_update);
        r.finalize().to_vec()
    };
    let (clave, enc, cifrado, aad) = (base("clave "), base("enc "), base("cifrado "), base("aad "));
    let ikm = base("ikme ").try_into().expect("64 bytes");
    let yo = Identidad::con_clave_de_prueba(&base("privada ").try_into().expect("32 bytes"));
    assert!(yo.kem()[..] == clave[..]);

    let recibir = |enc: &[u8]| yo.recibir(enc.try_into().ok()?, INFO).ok();
    let mut casos = [[0; 2]; 3];
    for linea in ENTRADAS_MALAS
        .lines()
        .filter(|l| !l.starts_with(['#', 'b']))
    {
        let campos: Vec<&str> = linea.split(' ').collect();
        let [nombre, tipo, campo, cambio, bc, rust] = campos[..] else {
            panic!("{linea}")
        };
        let con = |este: &str, bueno: &[u8]| {
            if campo == este {
                cambiado(bueno, cambio)
            } else {
                bueno.to_vec()
            }
        };
        let (clave, enc) = (con("clave", &clave), con("enc", &enc));
        let mut exportada = [0; 32];
        let (n, sale) = match tipo {
            "clave" => {
                let leida = <&[u8; 1216]>::try_from(&clave[..]).map(ClaveDestinatario::leer);
                if let Ok(Err(codigo)) = leida {
                    assert_eq!(codigo, Codigo::ClavePublicaNoValida, "{nombre}");
                }
                let sale = leida.ok().and_then(Result::ok).map(|para| {
                    let (enc, emisor) = enviar(&para, INFO, &ikm).expect("cifra");
                    emisor.exportar(EXPORTACION, &mut exportada).expect("cabe");
                    resumen(&[&enc, &exportada])
                });
                (0, sale)
            }
            "enc" => {
                let sale = recibir(&enc).map(|receptor| {
                    let r = receptor.exportar(EXPORTACION, &mut exportada);
                    r.expect("cabe");
                    exportada.to_vec()
                });
                (1, sale)
            }
            "abrir" => {
                let (mut sellado, aad) = (con("cifrado", &cifrado), con("aad", &aad));
                let sale = recibir(&enc)
                    .and_then(|mut r| r.abrir(&aad, &mut sellado).ok().map(|t| resumen(&[t])));
                (2, sale)
            }
            _ => panic!("{linea}"),
        };
        assert_eq!(sale, (rust != "no").then(|| hex(rust)), "{nombre}");
        assert_eq!(
            rust, bc,
            "{nombre}: con el sondeo, los dos lados dan lo mismo"
        );
        casos[n][usize::from(sale.is_some())] += 1;
    }
    assert_eq!(casos.map(|[no, si]| no + si), [277, 253, 106], "{casos:?}");
    assert!(
        casos.iter().all(|[no, si]| *no >= 14 && *si > 0),
        "{casos:?}"
    );
}

/// Un valor de `seguridad-pk.json`, que lleva todos en su línea.
fn guardado(nombre: &str) -> &'static str {
    let clave = format!("\"{nombre}\": \"");
    let desde = GUARDADOS.find(&clave).expect(nombre) + clave.len();
    GUARDADOS[desde..]
        .split('"')
        .next()
        .expect("hasta la comilla")
}

/// La identidad de una semilla de números seguidos, como las de los vectores.
fn de_la_semilla(primero: u8) -> Identidad {
    let semilla = core::array::from_fn(|i| primero + u8::try_from(i).expect("cabe"));
    Identidad::desde_semilla(&semilla).expect("vale")
}

/// Un mensaje de Base64url a bytes.
fn decodificado(mensaje: &[u8]) -> Vec<u8> {
    let cuerpo = mensaje.strip_prefix(b"SGM1:").expect("el prefijo");
    let mut datos = Vec::new();
    let unidades = cuerpo.iter().map(|&c| u16::from(c));
    base64::leer_canonico(unidades, cuerpo.len(), &mut datos).expect("canónico");
    datos
}

/// Los dos mensajes que guardó la 1.2.0, byte a byte y abiertos.
#[test]
fn mensajes_guardados() {
    const TEXTO: &str = "Hola Ana, ¿quedamos mañana a las 10? 🔐";
    let (yo, ana) = (de_la_semilla(0), de_la_semilla(0xa0));
    let ikm = core::array::from_fn(|i| 0x40 + u8::try_from(i).expect("cabe"));
    let (ed, kem) = (ana.ed(), ana.kem());
    let para = Destinatario::leer(&ed, &kem).expect("vale");
    for (nombre, de) in [("message_signed", Some(&yo)), ("message_unsigned", None)] {
        let mensaje = guardado(nombre).as_bytes();
        let hecho = mensaje::cifrar(TEXTO.as_bytes(), &para, de, &ikm).expect("cifra");
        assert!(hecho == mensaje, "{nombre}");
        let mut datos = decodificado(mensaje);
        let espera = Abierto {
            texto: TEXTO,
            firmante: de.map(Identidad::ed),
        };
        assert_eq!(mensaje::abrir(&ana, &mut datos.clone()), Ok(espera));
        assert_eq!(
            mensaje::abrir(&yo, &mut datos),
            Err(Codigo::NoEsParaTi),
            "{nombre}"
        );
    }
}

/// Lo que se rechaza al abrir, en su orden: cada mensaje está bien sellado y tiene también los fallos de detrás.
#[test]
fn mensajes_mal_hechos() {
    let yo = de_la_semilla(0);
    let kem = yo.kem();
    let para = ClaveDestinatario::leer(&kem).expect("vale");
    let sellado = |interior: &[u8]| {
        let (enc, mut emisor) = enviar(&para, b"seguridad-msg-v1", &[3; 64]).expect("cifra");
        let datos = [&cabecera(Tipo::Mensaje)[..], &enc].concat();
        let mut buf = Vec::with_capacity(interior.len() + 16);
        buf.extend_from_slice(interior);
        emisor.sellar(&datos, &mut buf).expect("cabe");
        [datos, buf].concat()
    };
    let abre = |mut datos: Vec<u8>| mensaje::abrir(&yo, &mut datos).map(|a| a.texto.to_owned());
    let largo = vec![0xff; 64 * 1024 + 1];
    let casos: [(&[u8], &[u8], Codigo); 9] = [
        (&[], &[], Codigo::Danado),
        (&[2], &largo, Codigo::MarcasDesconocidas),
        (&[3], &[0; 95], Codigo::MarcasDesconocidas),
        (&[1], &[0; 95], Codigo::Danado),
        (&[1], &[0; 31], Codigo::Danado),
        (&[0], &largo, Codigo::DemasiadoLargo),
        (
            &[&[1][..], &[0; 96]].concat(),
            &largo,
            Codigo::DemasiadoLargo,
        ),
        (&[1], &[0xff; 97], Codigo::FirmaNoValida),
        (&[0], &[0xff], Codigo::TextoNoValido),
    ];
    for (i, (marca, resto, espera)) in casos.into_iter().enumerate() {
        assert_eq!(abre(sellado(&[marca, resto].concat())), Err(espera), "{i}");
    }
    assert_eq!(abre(sellado(b"\0hola")), Ok("hola".to_owned()));
    // Lo que va antes que lo de dentro.
    let bueno = sellado(b"\0hola");
    for (en, espera) in [
        (2, Codigo::FormatoNoCompatible),
        (4, Codigo::FormatoNoCompatible),
        (5, Codigo::NoEsParaTi),
        (1124, Codigo::NoEsParaTi),
        (bueno.len() - 1, Codigo::NoEsParaTi),
    ] {
        let mut otro = bueno.clone();
        otro[en] ^= 1;
        assert_eq!(abre(otro), Err(espera), "{en}");
    }
    let mut tarjeta = bueno.clone();
    tarjeta[3] = 1;
    assert_eq!(abre(tarjeta), Err(Codigo::FormatoOtroTipo));
    for n in [0, 4, 5, 1124, 1125, 1140] {
        let espera = if n < 5 {
            Codigo::FormatoNoCompatible
        } else {
            Codigo::NoEsParaTi
        };
        assert_eq!(abre(bueno[..n].to_vec()), Err(espera), "{n}");
    }
    // El X25519 de la encapsulación, de orden pequeño.
    let mut bajo = bueno;
    bajo[1125 - 32..1125].fill(0);
    assert_eq!(abre(bajo), Err(Codigo::NoEsParaTi));
}

/// El texto en UTF-8, con su tope justo, y cada reserva que falla es `SinMemoria`.
#[test]
fn preparar_y_reservar() {
    let utf16 = |t: &str| t.encode_utf16().collect::<Vec<u16>>();
    for texto in ["", "a", "ñ€🔐", &"€".repeat(21845), &"a".repeat(65536)] {
        let listo = mensaje::preparar(&utf16(texto)).expect("cabe");
        assert!(*listo == texto.as_bytes());
    }
    for largo in ["a".repeat(65537), "€".repeat(21846)] {
        let mal = mensaje::preparar(&utf16(&largo));
        assert_eq!(mal.err(), Some(Codigo::DemasiadoLargo));
        let mal = mensaje::preparar(&[&utf16(&largo)[..], &[0xd800]].concat());
        assert_eq!(mal.err(), Some(Codigo::TextoNoValido), "antes que el largo");
    }
    let yo = de_la_semilla(0);
    let (ed, kem) = (yo.ed(), yo.kem());
    let para = Destinatario::leer(&ed, &kem).expect("vale");
    let cifra = || mensaje::cifrar(b"hola", &para, Some(&yo), &[3; 64]);
    let datos = decodificado(&cifra().expect("cifra"));
    for n in 1..=3 {
        fallos::fallar_la(n);
        assert_eq!(cifra(), Err(Codigo::SinMemoria), "{n}");
    }
    for (n, espera) in [(1, Err(Codigo::SinMemoria)), (2, Ok(()))] {
        fallos::fallar_la(n);
        let abierto = mensaje::abrir(&yo, &mut datos.clone()).map(|_| ());
        assert_eq!(abierto, espera, "{n}");
    }
    fallos::fallar_la(1);
    assert_eq!(
        mensaje::preparar(&utf16("a")).err(),
        Some(Codigo::SinMemoria)
    );
    // Las claves de otro tamaño.
    for (ed, kem) in [(&ed[..31], &kem[..]), (&ed, &kem[..1215]), (&[], &kem)] {
        let mal = Destinatario::leer(ed, kem).err();
        assert_eq!(mal, Some(Codigo::ClavePublicaNoValida));
    }
}
