// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Los vectores de Ed25519, Ed25519ph y X25519, y los casos frontera, también en Rust (N-1 de la revisión de la 2.1): los
//! diferenciales de Kotlin corren en `x86_64` con `simd`, y los móviles usan el código `serial` de `curve25519-dalek`, de 64 o de
//! 32 bits. La CI pasa esto en los tres.

use ed25519_dalek::{Digest, Sha512};
use x25519_dalek::{PublicKey, StaticSecret};

use super::firma::{verificar, verificar_ph};
use super::hpke::ClaveDestinatario;
use super::identidad::{Identidad, huella};
use crate::error::Codigo;
use crate::prim::hex;

const RFC_8032: &str = include_str!("../../../app/src/test/resources/vectors/rfc8032.txt");
const RFC_7748: &str = include_str!("../../../app/src/test/resources/vectors/rfc7748.txt");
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

/// Los casos «clave» de `xwing-entradas-malas.txt`: qué claves de un destinatario valen. La columna `bc` y otra vez la `rust`,
/// por el puente, las recalcula `TarjetaDiferencialTest`; los bytes que salen al cifrar, la tarea 2.11.
#[test]
fn claves_de_destinatario() {
    let mut buena = ENTRADAS_MALAS
        .lines()
        .filter_map(|l| l.strip_prefix("base clave "));
    let buena: [u8; 1216] = hex(buena.next().expect("la clave"))
        .try_into()
        .expect("1216 bytes");
    let mut casos = [0; 2];
    for linea in ENTRADAS_MALAS
        .lines()
        .filter(|l| !l.starts_with(['#', 'b']))
    {
        let campos: Vec<&str> = linea.split(' ').collect();
        let [nombre, tipo, _, cambio, bc, rust] = campos[..] else {
            panic!("{linea}")
        };
        if tipo != "clave" {
            continue;
        }
        let mut clave = buena.to_vec();
        if let Some(largo) = cambio.strip_prefix("largo:") {
            clave.resize(largo.parse().expect("un número"), 0);
        } else if cambio != "=" {
            let (desde, bytes) = cambio.split_once(':').expect("posición:hex");
            let (desde, bytes) = (desde.parse::<usize>().expect("un número"), hex(bytes));
            clave[desde..desde + bytes.len()].copy_from_slice(&bytes);
        }
        let fallo = clave
            .as_slice()
            .try_into()
            .ok()
            .map(|c| ClaveDestinatario::leer(c).err());
        let vale = fallo == Some(None);
        assert!(
            vale || fallo.is_none() || fallo == Some(Some(Codigo::ClavePublicaNoValida)),
            "{nombre}: {fallo:?}"
        );
        assert_eq!(vale, rust != "no", "{nombre}");
        assert_eq!(
            rust, bc,
            "{nombre}: con el sondeo, los dos lados dan lo mismo"
        );
        casos[usize::from(vale)] += 1;
    }
    assert_eq!(casos.iter().sum::<i32>(), 277, "{casos:?}");
    assert!(casos[0] >= 14, "{casos:?}");
}
