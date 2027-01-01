// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Lo que se prueba de cada analizador. Los usan `fuzz_targets/` y, con las semillas, `nucleo/tests/semillas.rs`.
//!
//! El primer byte de la entrada elige el modo: en el 0 (y en `cabecera`) el resto es tal cual lo que llegaría de fuera. En los demás, el
//! objetivo cifra o firma con sus propias claves, para llegar a lo que hay detrás de la autenticación, que a ciegas no se pasa nunca.
//!
//! Cada uno da si ha aceptado la entrada. Las claves son inventadas y el coste de Argon2id es el mínimo.

use std::sync::LazyLock;

use hpke::aead::{AeadCtxS, ChaCha20Poly1305};
use hpke::kdf::HkdfSha256;
use hpke::kem::XWingRejectNonContrib;
use hpke::{Deserializable, Kem, OpModeS, Serializable, setup_sender_with_rng};
use zeroize::Zeroizing;

use crate::bloque::{self, Parte};
use crate::boveda::cambios::{Cambio, Maestra};
use crate::boveda::forma::{comprobar_forma, contar};
use crate::boveda::json_escribir::{escribir_archivo, escribir_datos};
use crate::boveda::json_leer::{leer_archivo, leer_datos};
use crate::boveda::modelo::{Adjunto, Archivo, Datos, Entrada, FORMATO};
use crate::boveda::sesion::{Sesion, Sesiones, abrir_con_maestra_si, crear};
use crate::boveda::texto::Texto;
use crate::error::Codigo;
use crate::formato::base64::{leer_de_siempre, leer_por_grupos};
use crate::formato::cabecera::{
    Cabecera, Clase, Derivacion, LARGO_ARCHIVO, Nonce, Secreta, derivar,
};
use crate::formato::flujo::{De, Flujo, REGISTRO, Sentido};
use crate::formato::sobre::{self, Campos};
use crate::formato::texto;
use crate::pk::archivo::{self, CABEZA};
use crate::pk::identidad::Identidad;
use crate::pk::mensaje::{self, Destinatario};
use crate::pk::tarjeta::{self, Nombre};
use crate::pk::texto_firmado;
use crate::prim::aead::ETIQUETA;
use crate::prim::contrasena::Uso;
use crate::prim::kdf::Coste;
use crate::reservas::pico;

pub const CLAVE: [u8; 32] = [7; 32];
const SEMILLA: [u8; 32] = [1; 32];
const IKM: [u8; 64] = [9; 64];
const MINIMO: Coste = Coste {
    memoria_kib: 8,
    iteraciones: 1,
    paralelismo: 1,
};

/// Quien recibe, y quien firma en los modos que firman.
static YO: LazyLock<Identidad> =
    LazyLock::new(|| Identidad::desde_semilla(&SEMILLA).expect("vale"));

/// El modo y el resto.
fn modo(datos: &[u8], cuantos: u8) -> (u8, &[u8]) {
    datos
        .split_first()
        .map_or((0, datos), |(&m, resto)| (m % cuantos, resto))
}

/// Los `N` primeros bytes, con ceros si faltan, y el resto.
fn tomar<const N: usize>(datos: &[u8]) -> ([u8; N], &[u8]) {
    let (a, resto) = datos.split_at(N.min(datos.len()));
    let mut b = [0; N];
    b[..a.len()].copy_from_slice(a);
    (b, resto)
}

/// Un texto en UTF-16: una unidad por byte, o por cada dos si `anchas`.
fn unidades(datos: &[u8], anchas: bool) -> Vec<u16> {
    if anchas {
        datos
            .as_chunks()
            .0
            .iter()
            .map(|p| u16::from_le_bytes(*p))
            .collect()
    } else {
        datos.iter().copied().map(u16::from).collect()
    }
}

/// Cambia un bit de `b`.
fn estropear(b: &mut [u8], donde: [u8; 4]) {
    let i = u32::from_le_bytes(donde) as usize % (b.len() * 8);
    b[i / 8] ^= 1 << (i % 8);
}

/// La cabecera de `SG1:` y `.sgenc`: lo que se lee se escribe igual.
pub fn cabecera(datos: &[u8]) -> bool {
    let (m, bytes) = modo(datos, 4);
    let clase = [Clase::Texto, Clase::Archivo][usize::from(m & 1)];
    let monton = [u64::MAX, 64 * 1024][usize::from(m >> 1)];
    let Ok((leida, n)) = Cabecera::leer(bytes, clase, monton) else {
        return false;
    };
    assert_eq!(leida.nonce.clase(), clase);
    let (escrita, m) = leida.escribir().expect("lo que se lee se puede escribir");
    let mut recibida = bytes[..n].to_vec();
    if leida.derivacion == Derivacion::Directa {
        recibida[6..12].fill(0); // con una clave, el coste no se mira
    }
    assert_eq!(escrita[..m], recibida);
    let (otra, _) = Cabecera::leer(&escrita[..m], clase, monton).expect("se vuelve a leer");
    assert_eq!(otra, leida);
    true
}

/// La clave de una cabecera ya leída, con el coste mínimo.
fn secreta(cabecera: &Cabecera) -> Secreta<'static> {
    match cabecera.derivacion {
        Derivacion::Directa => Secreta::Clave(&CLAVE),
        Derivacion::Argon2id(_) => Secreta::Contrasena(&[0x61, 0xe9, 0x31], Uso::Existente),
    }
}

/// Una cabecera cualquiera de las que se pueden escribir.
fn una_cabecera(que: [u8; 30], clase: Clase) -> Cabecera {
    let [alg, derivacion, resto @ ..] = que;
    let (sal, resto) = tomar(&resto);
    Cabecera {
        alg: crate::prim::aead::Alg::de(i32::from(alg % 6) + 1).expect("del 1 al 6"),
        derivacion: if derivacion.is_multiple_of(8) {
            Derivacion::Argon2id(MINIMO)
        } else {
            Derivacion::Directa
        },
        sal,
        nonce: match clase {
            Clase::Texto => Nonce::Texto(tomar(resto).0),
            Clase::Archivo => Nonce::Archivo(tomar(resto).0),
        },
    }
}

/// Un `SG1:`: decodificarlo y abrirlo, y la ida y vuelta.
pub fn texto_sg1(datos: &[u8]) -> bool {
    let (m, resto) = modo(datos, 4);
    let sellado = match m {
        0 | 1 => texto::decodificar(&unidades(resto, m == 1)),
        2 => Ok(Zeroizing::new(resto.to_vec())),
        _ => return texto_de_vuelta(resto),
    };
    let Ok(mut sellado) = sellado else {
        return false;
    };
    let Ok((leida, _)) = Cabecera::leer(&sellado, Clase::Texto, u64::MAX) else {
        return false;
    };
    if let Derivacion::Argon2id(_) = leida.derivacion {
        sellado[6..12].copy_from_slice(&[0, 0, 0, 8, 1, 1]);
    }
    let largo = sellado.len();
    texto::abrir(sellado, &secreta(&leida), u64::MAX)
        .is_ok_and(|claro| claro.len() + leida.alg.etiquetas() < largo)
}

fn texto_de_vuelta(datos: &[u8]) -> bool {
    let (que, resto) = tomar(datos);
    let (donde, claro) = tomar(resto);
    let cabecera = una_cabecera(que, Clase::Texto);
    let mut sitio = Zeroizing::new(Vec::with_capacity(claro.len() + cabecera.alg.etiquetas()));
    sitio.extend_from_slice(claro);
    let secreta = secreta(&cabecera);
    let token = texto::cifrar(sitio, &cabecera, &secreta, u64::MAX).expect("se cifra");
    // Partido por espacios, como lo deja un chat.
    let cada = usize::from(donde[0]) + 1;
    let partido: Vec<u16> = token
        .chunks(cada)
        .flat_map(|t| t.iter().copied().map(u16::from).chain([0x20, 0x0a]))
        .collect();
    let sellado = texto::decodificar(&partido).expect("se decodifica");
    let mut malo = sellado.clone();
    let abierto = texto::abrir(sellado, &secreta, u64::MAX).expect("se abre");
    assert_eq!(*abierto, claro);
    // Un bit cualquiera desde la sal: antes puede cambiar el coste.
    estropear(&mut malo[12..], donde);
    assert!(texto::abrir(malo, &secreta, u64::MAX).is_err());
    true
}

/// Un lote desde `entra`.
fn lote(f: &mut Flujo, entra: &[u8], ultimo: bool, sale: &mut Vec<u8>) -> Result<usize, Codigo> {
    let antes = sale.len();
    let r = f.lote(
        entra.len(),
        ultimo,
        usize::MAX,
        |en, n, buf| {
            buf.extend_from_slice(&entra[en..en + n]);
            Ok(())
        },
        |en, datos| {
            assert_eq!(en, sale.len() - antes);
            sale.extend_from_slice(datos);
            Ok(())
        },
    );
    match r {
        Ok(n) => assert_eq!(n, sale.len() - antes),
        Err(_) => assert_eq!(antes, sale.len(), "con un error no sale nada"),
    }
    r
}

/// Los datos de un archivo, en lotes de `por_lote` registros.
fn todos(
    f: &mut Flujo,
    datos: &[u8],
    etiquetas: usize,
    por_lote: usize,
) -> Result<Vec<u8>, Codigo> {
    let cada = por_lote * (REGISTRO + etiquetas);
    let mut sale = Vec::new();
    let mut quedan = datos;
    while quedan.len() > cada {
        let (este, resto) = quedan.split_at(cada);
        lote(f, este, false, &mut sale)?;
        quedan = resto;
    }
    lote(f, quedan, true, &mut sale)?;
    assert_eq!(
        lote(f, &[0; 64], true, &mut sale),
        Err(Codigo::ArgumentoInvalido),
        "nada detrás del último"
    );
    Ok(sale)
}

/// Datos de hasta tres registros y pico, sin gastar entrada.
fn relleno(largo: [u8; 3], con: u8) -> Vec<u8> {
    let largo = u32::from_le_bytes([largo[0], largo[1], largo[2], 0]) as usize;
    let largo = match largo % 4 {
        0 => (largo / 4) % 64,
        1 => (largo / 4 % 4) * REGISTRO,
        2 => {
            ((largo / 4 % 3 + 1) * REGISTRO).saturating_add_signed((largo / 16) as isize % 32 - 16)
        }
        _ => largo / 4 % (3 * REGISTRO),
    };
    vec![con; largo]
}

/// Lo que hay delante de los datos de un archivo: el largo del registro 0 y él.
fn registro_0(datos: &[u8]) -> Option<(&[u8], &[u8])> {
    let (largo, resto) = datos.split_first_chunk()?;
    resto.split_at_checked(u16::from_be_bytes(*largo).into())
}

/// Un `.sgenc` con clave o contraseña.
pub fn flujo_abrir(datos: &[u8]) -> bool {
    match modo(datos, 2) {
        (0, archivo) => abrir_sgenc(archivo).is_some(),
        (_, resto) => flujo_de_vuelta(resto),
    }
}

fn abrir_sgenc(archivo: &[u8]) -> Option<()> {
    let (leida, n) = Cabecera::leer(archivo, Clase::Archivo, u64::MAX).ok()?;
    assert_eq!(n, LARGO_ARCHIVO);
    let (cabeza, resto) = archivo.split_at(n);
    let mut f = flujo_de(&leida, cabeza, Sentido::Abrir);
    let (cero, resto) = registro_0(resto)?;
    f.nombre(De::Sgenc, cero).ok()?;
    todos(&mut f, resto, leida.alg.etiquetas(), 1).ok()?;
    Some(())
}

fn flujo_de(cabecera: &Cabecera, aad: &[u8], sentido: Sentido) -> Flujo {
    let mut barata = *cabecera;
    if let Derivacion::Argon2id(_) = barata.derivacion {
        barata.derivacion = Derivacion::Argon2id(MINIMO);
    }
    let clave = derivar(&barata, &secreta(&barata), u64::MAX).expect("sale");
    let Nonce::Archivo(prefijo) = barata.nonce else {
        panic!("es de un archivo")
    };
    Flujo::nuevo(De::Sgenc, sentido, barata.alg, &clave, prefijo, aad).expect("se crea")
}

fn flujo_de_vuelta(datos: &[u8]) -> bool {
    let (que, resto) = tomar(datos);
    let ([a, b, c, con, lotes], resto) = tomar(resto);
    let (donde, nombre) = tomar(resto);
    let nombre = &nombre[..nombre.len().min(1024)];
    let cabecera = una_cabecera(que, Clase::Archivo);
    let claro = relleno([a, b, c], con);
    let (cabeza, n) = cabecera.escribir().expect("vale");
    let cabeza = &cabeza[..n];
    let etiquetas = cabecera.alg.etiquetas();

    let mut f = flujo_de(&cabecera, cabeza, Sentido::Cifrar);
    let cero = f.nombre(De::Sgenc, nombre).expect("cabe");
    let sellado = todos(&mut f, &claro, 0, usize::from(lotes % 4) + 1).expect("sella");
    let registros = claro.len().div_ceil(REGISTRO).max(1);
    assert_eq!(sellado.len(), claro.len() + registros * etiquetas);

    let abrir = |sellado: &[u8]| {
        let mut f = flujo_de(&cabecera, cabeza, Sentido::Abrir);
        assert_eq!(*f.nombre(De::Sgenc, &cero).expect("abre"), nombre);
        todos(&mut f, sellado, etiquetas, usize::from(lotes / 4 % 4) + 1)
    };
    assert!(abrir(&sellado).as_ref() == Ok(&claro));
    let corte = u32::from_le_bytes(donde) as usize % sellado.len();
    assert!(abrir(&sellado[..corte]).is_err());
    let mut malo = sellado;
    estropear(&mut malo, donde);
    assert!(abrir(&malo).is_err());
    true
}

/// Una tarjeta de contacto: lo que se lee se escribe igual.
pub fn tarjeta(datos: &[u8]) -> bool {
    let (m, resto) = modo(datos, 4);
    match m {
        0 => tarjeta::leer(resto).is_ok(),
        1 => {
            // Un nombre cualquiera en una tarjeta con la firma buena.
            let nombre = &resto[..resto.len().min(255)];
            leer_y_escribir(&tarjeta_a_mano(&YO.kem(), nombre))
        }
        2 => {
            // La clave de X-Wing cambiada, también con la firma buena.
            let ([a, b, con], nombre) = tomar(resto);
            let mut kem = YO.kem();
            kem[usize::from(u16::from_le_bytes([a, b])) % 1216] ^= con;
            leer_y_escribir(&tarjeta_a_mano(&kem, &nombre[..nombre.len().min(255)]))
        }
        _ => {
            let Ok(nombre) = Nombre::de(resto) else {
                return false;
            };
            let escrita = tarjeta::escribir(&YO, &nombre).expect("se escribe");
            assert!(leer_y_escribir(&escrita));
            true
        }
    }
}

fn tarjeta_a_mano(kem: &[u8; 1216], nombre: &[u8]) -> Vec<u8> {
    let largo = [nombre.len().to_le_bytes()[0]];
    let cuerpo = [b"SG\x02\x01\x01", &YO.ed()[..], kem, &largo, nombre].concat();
    let firma = YO.firmar(&[b"seguridad-card-v1\0", &cuerpo[..]].concat());
    [&cuerpo[..], &firma].concat()
}

fn leer_y_escribir(bytes: &[u8]) -> bool {
    let Ok(leida) = tarjeta::leer(bytes) else {
        return false;
    };
    let nombre = Nombre::de(leida.nombre.as_bytes()).expect("el nombre leído se puede escribir");
    assert_eq!(*leida.ed, YO.ed());
    if *leida.kem == YO.kem() {
        assert_eq!(tarjeta::escribir(&YO, &nombre).expect("se escribe"), bytes);
    }
    true
}

/// Un mensaje para un contacto, ya decodificado: eso lo hace Kotlin.
pub fn mensaje(datos: &[u8]) -> bool {
    let (m, resto) = modo(datos, 4);
    match m {
        0 => mensaje::abrir(&YO, &mut resto.to_vec()).is_ok(),
        // Un interior cualquiera, bien sellado.
        1 => {
            let mut sellado = mensaje_a_mano(resto);
            let Ok(abierto) = mensaje::abrir(&YO, &mut sellado) else {
                return false;
            };
            // Quien firma es el de dentro, y sin firma no hay nadie (Z2-5).
            let (firmante, texto) = match resto[0] {
                0 => (None, &resto[1..]),
                _ => (resto[1..].first_chunk().copied(), &resto[97..]),
            };
            assert_eq!(abierto.firmante, firmante);
            assert_eq!(abierto.texto.as_bytes(), texto);
            true
        }
        _ => mensaje_de_vuelta(resto, m == 3),
    }
}

/// La cabecera, la encapsulación y `interior` sellado, hechos con el crate y no con `pk/hpke.rs`.
fn mensaje_a_mano(interior: &[u8]) -> Vec<u8> {
    struct Fijo;
    impl rand_core::TryRng for Fijo {
        type Error = core::convert::Infallible;
        fn try_next_u32(&mut self) -> Result<u32, Self::Error> {
            Ok(0)
        }
        fn try_next_u64(&mut self) -> Result<u64, Self::Error> {
            Ok(0)
        }
        fn try_fill_bytes(&mut self, b: &mut [u8]) -> Result<(), Self::Error> {
            b.fill(9);
            Ok(())
        }
    }
    impl rand_core::TryCryptoRng for Fijo {}
    type Contexto = AeadCtxS<ChaCha20Poly1305, HkdfSha256, XWingRejectNonContrib>;
    let para = <XWingRejectNonContrib as Kem>::PublicKey::from_bytes(&YO.kem()).expect("vale");
    let (enc, mut contexto): (_, Contexto) =
        setup_sender_with_rng(&OpModeS::Base, &para, b"seguridad-msg-v1", &mut Fijo)
            .expect("se crea");
    let mut todo = [b"SG\x02\x02\x01", &enc.to_bytes()[..]].concat();
    let mut dentro = interior.to_vec();
    let etiqueta = contexto
        .seal_inout_detached(dentro.as_mut_slice().into(), &todo)
        .expect("sella");
    todo.extend_from_slice(&dentro);
    todo.extend_from_slice(&etiqueta.to_bytes());
    todo
}

fn mensaje_de_vuelta(datos: &[u8], firmado: bool) -> bool {
    let (donde, resto) = tomar(datos);
    let Ok(claro) = mensaje::preparar(&unidades(resto, true)) else {
        return false;
    };
    let (ed, kem) = (YO.ed(), YO.kem());
    let para = Destinatario::leer(&ed, &kem).expect("vale");
    let de = firmado.then_some(&*YO);
    let token = mensaje::cifrar(&claro, &para, de, &IKM).expect("se cifra");
    let letras = token.strip_prefix(b"SGM1:").expect("empieza así");
    let mut bytes = Vec::new();
    crate::formato::base64::leer_canonico(
        letras.iter().copied().map(u16::from),
        letras.len(),
        &mut bytes,
    )
    .expect("se decodifica");
    let mut malo = bytes.clone();
    let abierto = mensaje::abrir(&YO, &mut bytes).expect("se abre");
    assert_eq!(abierto.texto.as_bytes(), &claro[..]);
    assert_eq!(abierto.firmante, firmado.then_some(ed));
    estropear(&mut malo, donde);
    assert!(mensaje::abrir(&YO, &mut malo).is_err());
    true
}

/// Un texto firmado: comprobarlo, y la ida y vuelta.
pub fn texto_firmado(datos: &[u8]) -> bool {
    let (m, resto) = modo(datos, 4);
    let unidades = unidades(resto, m & 1 == 1);
    if m < 2 {
        let Ok((_, mensaje)) = texto_firmado::verificar_texto(&unidades) else {
            return false;
        };
        str::from_utf8(texto_firmado::bloque(&mensaje)).expect("es UTF-8");
        return true;
    }
    let Ok(mut mensaje) = texto_firmado::preparar(&unidades) else {
        return false;
    };
    let texto = texto_firmado::bloque(&mensaje).to_vec();
    texto_firmado::firmar(&YO, &mut mensaje);
    let bloque = str::from_utf8(texto_firmado::bloque(&mensaje)).expect("es UTF-8");
    let recibido: Vec<u16> = bloque.encode_utf16().collect();
    let (ed, leido) = texto_firmado::verificar_texto(&recibido).expect("vale");
    assert_eq!(ed, YO.ed());
    assert_eq!(texto_firmado::bloque(&leido), texto);
    // Otra letra al final del texto, y ya no vale.
    let otro: Vec<u16> = [
        str::from_utf8(&texto).expect("es UTF-8"),
        "x",
        &bloque[texto.len()..],
    ]
    .concat()
    .encode_utf16()
    .collect();
    assert_eq!(
        texto_firmado::verificar_texto(&otro).err(),
        Some(Codigo::FirmaNoValida)
    );
    true
}

/// Un `.sgenc` para un contacto.
pub fn archivo_contacto(datos: &[u8]) -> bool {
    let (m, resto) = modo(datos, 3);
    match m {
        0 => abrir_archivo(resto).is_ok(),
        1 => {
            // Un registro 0, unos datos y un final cualesquiera, bien sellados.
            let ([largo, medio, fin], resto) = tomar(resto);
            let (cero, resto) = resto.split_at(resto.len().min(usize::from(largo)));
            let (medio, resto) = resto.split_at(resto.len().min(usize::from(medio)));
            let fin = &resto[..resto.len().min(usize::from(fin))];
            let Ok((dentro, sale)) = abrir_archivo(&archivo_a_mano(cero, medio, fin)) else {
                return false;
            };
            // La marca, quien firma y el nombre son los de dentro, y con la marca hay una firma (Z2-5).
            assert_eq!(dentro, cero);
            assert_eq!(sale, medio);
            assert_eq!(fin.len(), 64 * usize::from(cero[0]));
            true
        }
        _ => archivo_de_vuelta(resto),
    }
}

fn nuevo(firmado: bool) -> ([u8; CABEZA], Flujo) {
    let (ed, kem) = (YO.ed(), YO.kem());
    let para = Destinatario::leer(&ed, &kem).expect("vale");
    archivo::nuevo_cifrar(&para, firmado.then_some(ed), &IKM, [3; 7]).expect("se crea")
}

/// El archivo de sus piezas, con el largo del registro 0.
fn unir(cabeza: &[u8], cero: &[u8], datos: &[u8], fin: &[u8]) -> Vec<u8> {
    let largo = u16::try_from(cero.len()).expect("cabe").to_be_bytes();
    [cabeza, &largo, cero, datos, fin].concat()
}

fn archivo_a_mano(cero: &[u8], medio: &[u8], fin: &[u8]) -> Vec<u8> {
    let (cabeza, mut f) = nuevo(false);
    let cero = f.nombre(De::Contacto, cero).expect("cabe");
    let mut datos = Vec::new();
    if !medio.is_empty() {
        lote(&mut f, medio, true, &mut datos).expect("sella");
    }
    let mut buf = Vec::with_capacity(fin.len() + ETIQUETA);
    buf.extend_from_slice(fin);
    f.cerrar(&mut buf).expect("sella");
    unir(&cabeza, &cero, &datos, &buf)
}

/// Los pasos de `decryptFileFor`. El registro final se reconoce como allí: es lo que queda cuando ya no hay uno entero, y mide 16 u 80.
fn abrir_archivo(archivo: &[u8]) -> Result<(Vec<u8>, Vec<u8>), Codigo> {
    let (cabeza, resto) = archivo.split_at(archivo.len().min(CABEZA));
    let mut f = archivo::nuevo_abrir(&YO, archivo::comprobar(cabeza)?)?;
    let (cero, resto) = registro_0(resto).ok_or(Codigo::Danado)?;
    let cero = archivo::nombre(&mut f, cero)?.to_vec();
    let largo_fin = if cero[0] == 0 {
        ETIQUETA
    } else {
        ETIQUETA + 64
    };
    let hasta = resto.len().checked_sub(largo_fin).ok_or(Codigo::Danado)?;
    let (datos, fin) = resto.split_at(hasta);
    let mut claro = Vec::new();
    for r in datos.chunks(REGISTRO + ETIQUETA) {
        lote(&mut f, r, r.len() < REGISTRO + ETIQUETA, &mut claro)?;
    }
    assert!(
        archivo::por_firmar(&mut f)?.is_none(),
        "al abrir no se firma"
    );
    archivo::cerrar(&mut f, None, fin)?;
    assert!(archivo::cerrar(&mut f, None, fin).is_err(), "una sola vez");
    Ok((cero, claro))
}

fn archivo_de_vuelta(datos: &[u8]) -> bool {
    let ([a, b, c, con, firmado], resto) = tomar(datos);
    let (donde, nombre) = tomar(resto);
    let Ok(nombre) = str::from_utf8(&nombre[..nombre.len().min(1024)]) else {
        return false;
    };
    let firmado = firmado & 1 == 1;
    let claro = relleno([a, b, c], con);
    let (cabeza, mut f) = nuevo(firmado);
    let cero = archivo::nombre(&mut f, nombre.as_bytes()).expect("cabe");
    let mut sellado = Vec::new();
    for r in claro.chunks(REGISTRO) {
        lote(&mut f, r, r.len() < REGISTRO, &mut sellado).expect("sella");
    }
    let firma = archivo::por_firmar(&mut f)
        .expect("toca")
        .map(|falta| falta.firmar(&YO).expect("es quien dice"));
    assert_eq!(firma.is_some(), firmado);
    let fin = archivo::cerrar(&mut f, firma, b"").expect("cierra");
    let mut todo = unir(&cabeza, &cero, &sellado, &fin);

    let (dentro, sale) = abrir_archivo(&todo).expect("se abre");
    assert!(dentro.ends_with(nombre.as_bytes()) && sale == claro);
    assert_eq!(dentro.len(), 1 + 32 * usize::from(firmado) + nombre.len());
    let corte = u32::from_le_bytes(donde) as usize % todo.len();
    assert!(abrir_archivo(&todo[..corte]).is_err());
    estropear(&mut todo, donde);
    assert!(abrir_archivo(&todo).is_err());
    true
}

/// El sobre de la bóveda: los campos del archivo, tal como vengan, y lo sellado. El JSON y el Base64 son de Kotlin.
pub fn sobre(datos: &[u8]) -> bool {
    let (m, resto) = modo(datos, 3);
    let ([formato, sal, version], resto) = tomar(resto);
    let (numeros, resto) = tomar::<28>(resto);
    let (formato, resto) = resto.split_at(resto.len().min(usize::from(formato)));
    let (sal, resto) = resto.split_at(resto.len().min(usize::from(sal)));
    let n = |i: usize| i32::from_le_bytes(tomar(&numeros[4 * i..]).0);
    let grande = |i: usize| i64::from_le_bytes(tomar(&numeros[4 * i..]).0);
    let campos = Campos {
        formato,
        // De 0 a 5 casi siempre, y a veces cualquiera.
        version: if version < 0xf0 {
            i32::from(version % 6)
        } else {
            n(0)
        },
        kdf: (n(0), n(1), n(2)),
        sal,
        revision: grande(3),
        revisada: grande(5),
    };
    let dek = Zeroizing::new(CLAVE);
    match m {
        0 => sobre::abrir_datos(&dek, &campos, Zeroizing::new(resto.to_vec())).is_ok(),
        1 => datos_de_vuelta(&dek, campos, resto),
        _ => clave_de_vuelta(campos, resto),
    }
}

fn datos_de_vuelta(dek: &Zeroizing<[u8; 32]>, mut campos: Campos<'_>, resto: &[u8]) -> bool {
    let (donde, claro) = tomar(resto);
    // Uno que no dice su versión es de la 3 o de la 2.
    let dice = campos.version;
    if dice == 0 {
        campos.version = 2 + i32::from(donde[0] & 1);
    }
    let real = campos.version;
    let mut sitio = Zeroizing::new(Vec::with_capacity(claro.len() + sobre::SITIO));
    sitio.extend_from_slice(claro);
    let sellado = sobre::sellar_datos(dek, &campos, sitio, &tomar(claro).0).expect("sella");
    assert_eq!(sellado.len(), claro.len() + sobre::SITIO);
    campos.version = dice;
    let (abierto, version) = sobre::abrir_datos(dek, &campos, sellado.clone()).expect("se abre");
    assert_eq!((&abierto[..], version), (claro, real));
    let mut malo = sellado.clone();
    estropear(&mut malo, donde);
    assert!(sobre::abrir_datos(dek, &campos, malo).is_err());
    // Con cualquier número cambiado en el archivo, tampoco.
    match donde[1] % 6 {
        0 => campos.kdf.0 ^= 1,
        1 => campos.kdf.1 ^= 1,
        2 => campos.kdf.2 ^= 1,
        3 => campos.revision ^= 1,
        4 => campos.revisada ^= 1,
        _ => campos.version = real ^ 8,
    }
    assert!(sobre::abrir_datos(dek, &campos, sellado).is_err());
    true
}

fn clave_de_vuelta(mut campos: Campos<'_>, resto: &[u8]) -> bool {
    let (sal, resto) = tomar(resto);
    let (nonce, resto) = tomar(resto);
    let (donde, resto) = tomar(resto);
    campos.kdf = (8, 1, 1);
    campos.version = 2 + i32::from(donde[3] % 3);
    let maestra = unidades(resto, true);
    let envuelta = sobre::envolver_clave(
        &maestra,
        Uso::Nueva,
        &sal,
        u64::MAX,
        &campos,
        &CLAVE,
        &nonce,
    );
    let Ok(envuelta) = envuelta else {
        return false; // no es un texto
    };
    let envuelta = Zeroizing::new(envuelta);
    let abrir = |maestra: &[u16], envuelta: Zeroizing<Vec<u8>>| {
        sobre::abrir_clave(maestra, &sal, u64::MAX, &campos, envuelta)
    };
    assert_eq!(*abrir(&maestra, envuelta.clone()).expect("se abre"), CLAVE);
    let otra = [&maestra[..], &[0x78]].concat();
    assert!(abrir(&otra, envuelta.clone()).is_err());
    let mut mala = envuelta;
    estropear(&mut mala, donde);
    assert!(abrir(&maestra, mala).is_err());
    true
}

/// El bloque: en el 0, uno de fuera, que solo se escribe de una manera; en el 1, uno propio con partes de las tres clases.
pub fn bloque(datos: &[u8]) -> bool {
    let (m, resto) = modo(datos, 2);
    if m == 0 {
        let leido = bloque::leer(resto);
        if let Err(e) = &leido {
            assert_eq!(*e, Codigo::ArgumentoInvalido);
        }
        let Ok(partes) = leido else { return false };
        let otra = bloque::escribir(partes.map(Parte::Bytes)).expect("cabe");
        assert_eq!(**otra, *resto);
        return true;
    }
    let (corte, resto) = tomar::<1>(resto);
    let (a, b) = resto.split_at(resto.len().min(corte[0].into()));
    let texto = Texto::de(unidades(b, true).into_iter()).expect("cabe");
    let numeros: Vec<i64> = b
        .as_chunks()
        .0
        .iter()
        .map(|n| i64::from_le_bytes(*n))
        .collect();
    let partes = [
        Parte::Bytes(a),
        Parte::Texto(&texto),
        Parte::Numeros(&numeros),
    ];
    let escrito = bloque::escribir(partes.into_iter()).expect("cabe");
    let [bytes, letras, cifras] = bloque::leer_exacto(&escrito).expect("se lee");
    assert_eq!(bytes, a);
    let letras = Texto::de_utf16le(letras).expect("son unidades enteras");
    assert!(letras.unidades().eq(texto.unidades()));
    assert!(bloque::numeros(cifras).expect("son enteros").eq(numeros));
    let mut malo = escrito.to_vec();
    malo.pop();
    assert!(bloque::leer(&malo).is_err());
    true
}

/// Un archivo con los campos de `a`, en otro orden y sin escapes que no hagan falta. Los datos, vueltos a codificar.
fn archivo_escrito(a: &Archivo<'_>) -> Vec<u8> {
    let texto = |t: &[u8]| {
        let mut v = vec![b'"'];
        for &b in t {
            if matches!(b, b'"' | b'\\') {
                v.push(b'\\');
            }
            v.push(b);
        }
        v.push(b'"');
        v
    };
    let datos = a.datos().unwrap_or_default();
    let mut url = Vec::new();
    crate::formato::base64::escribir(&[&datos], &mut url);
    for b in &mut url {
        match b {
            b'-' => *b = b'+',
            b'_' => *b = b'/',
            _ => {}
        }
    }
    let (memoria, pasadas, carriles) = a.kdf;
    [
        format!(
            r#"{{"revision":{},"masterCheckedAt":{},"version":{},"kdf":{{"parallelism":{carriles},"iterations":{pasadas},"memoryKiB":{memoria}}},"data":"#,
            a.revision, a.revisada, a.version
        )
        .into_bytes(),
        texto(&url),
        b",\"wrappedKey\":".to_vec(),
        texto(&a.envuelta_texto),
        b",\"salt\":".to_vec(),
        texto(&a.sal_texto),
        b",\"format\":".to_vec(),
        texto(&a.formato),
        b"}".to_vec(),
    ]
    .concat()
}

/// El Base64 de un texto llano por los dos lectores: el mismo código, los mismos bytes y la misma capacidad.
fn base64_por_los_dos(texto: &[u8]) {
    let (mut uno, mut otro) = (Vec::new(), Vec::new());
    let hoy = leer_de_siempre(texto.iter().map(|&b| b.into()), texto.len(), &mut uno);
    assert_eq!(leer_por_grupos(texto, &mut otro), hoy);
    assert!(uno == otro && uno.capacity() == otro.capacity());
}

/// El JSON de la bóveda: en el 0, el archivo, con sus tres Base64 por los dos lectores; en el 1, los datos de la versión 4, y en el
/// 2, la lista de las de antes. Lo que se escribe se vuelve a leer y da los mismos bytes.
pub fn json_boveda(datos: &[u8]) -> bool {
    let (m, json) = modo(datos, 3);
    if m == 0 {
        return match leer_archivo(json) {
            Ok(a) => {
                [
                    Some(&a.sal_texto[..]),
                    Some(&a.envuelta_texto),
                    a.datos_llanos(),
                ]
                .into_iter()
                .flatten()
                .for_each(base64_por_los_dos);
                let otra = archivo_escrito(&a);
                let otra = leer_archivo(&otra).expect("lo escrito se lee");
                assert_eq!(a.formato, otra.formato);
                assert_eq!((a.version, a.kdf), (otra.version, otra.kdf));
                assert_eq!((a.revisada, a.revision), (otra.revisada, otra.revision));
                assert_eq!(a.sal_texto, otra.sal_texto);
                assert_eq!(a.envuelta_texto, otra.envuelta_texto);
                assert!(a.sal() == otra.sal() && a.envuelta() == otra.envuelta());
                assert!(a.datos().is_err() || a.datos() == otra.datos());
                let base64 = [a.sal().err(), a.envuelta().err(), a.datos().err()];
                assert!(base64.iter().flatten().all(|&e| e == Codigo::Autenticacion));
                base64.iter().all(Option::is_none)
            }
            Err(e) => {
                assert_eq!(e, Codigo::FormatoNoCompatible);
                false
            }
        };
    }
    let vuelta = |json: &[u8], version| {
        leer_datos(json, version).map(|d| escribir_datos(&d.prestados()).expect("se escribe"))
    };
    let una = match vuelta(json, if m == 1 { 4 } else { 3 }) {
        Ok(una) => una,
        Err(e) => {
            assert_eq!(e, Codigo::Danado);
            return false;
        }
    };
    assert!(std::str::from_utf8(&una).is_ok());
    let dos = vuelta(&una, 4).expect("lo escrito se lee");
    // Dos sustitutos sueltos distintos se escriben los dos con un «?», y dos etiquetas pueden pasar a ser la misma.
    let sueltos = json
        .windows(3)
        .any(|w| w[..2] == *b"\\u" && w[2].eq_ignore_ascii_case(&b'd'));
    assert!(sueltos || *una == *dos);
    assert!(*dos == *vuelta(&dos, 4).expect("lo escrito se lee"));
    true
}

/// La forma de una copia: en el 0, los datos de la versión 4; en el 1, la lista de las de antes. Lo que se acepta se lee sin reservar
/// más de lo contado.
pub fn forma_copia(datos: &[u8]) -> bool {
    let (m, json) = modo(datos, 2);
    if let Err(e) = comprobar_forma(json) {
        assert!(matches!(e, Codigo::CopiaConMalaForma | Codigo::Danado));
        return false;
    }
    let contado = contar(json).expect("se acepta");
    assert!(contado <= 262 << 20);
    let (leido, pico) = pico(|| leer_datos(json, if m == 0 { 4 } else { 3 }).map(|_| ()));
    assert!(
        pico as u64 <= contado,
        "{pico} bytes, y se contaron {contado}"
    );
    assert!(matches!(leido, Ok(()) | Err(Codigo::Danado)));
    leido.is_ok()
}

/// Una orden de [`cambios`]: qué y sus detalles.
const ORDEN: usize = 5;

/// La sesión de la bóveda: en el 0, abierta con la maestra; en el 1, importada, y en el 2, recién creada. Después de su número, tantas
/// órdenes, y el resto es el JSON de sus datos. Las órdenes preparan un cambio, lo confirman, lo descartan o bloquean, de las dos formas.
///
/// Tras cada una, lo que se lee es lo último confirmado, y sellado otra vez se abre y da lo mismo.
pub fn cambios(datos: &[u8]) -> bool {
    let (m, resto) = modo(datos, 3);
    let ([cuantas], resto) = tomar(resto);
    let (ordenes, json) = resto.split_at(resto.len().min(ORDEN * usize::from(cuantas)));
    // Dos vueltas: ya sin sustitutos sueltos, que al escribirse cambian.
    let vuelta = |json: &[u8]| {
        let d = leer_datos(json, 4).ok()?;
        Some(escribir_datos(&d.prestados()).expect("se escribe").to_vec())
    };
    let Some(json) = vuelta(json).and_then(|j| vuelta(&j)) else {
        return false;
    };
    let Some(mut p) = Prueba::nueva(m, &json) else {
        return false;
    };
    let mut confirmados = false;
    for orden in ordenes.chunks(ORDEN) {
        confirmados |= p.ordenar(tomar(orden).0, &json);
        p.comprobar();
    }
    p.tabla.soltar(p.id);
    assert_eq!(p.tabla.con(p.id, |_| Ok(())), Err(Codigo::Bloqueada));
    confirmados
}

/// Lo que se espera de una sesión.
struct Prueba {
    tabla: Sesiones,
    id: i64,
    /// El JSON de lo confirmado, si hay algo.
    disco: Option<Vec<u8>>,
    /// El borrador que hay, y el JSON de los bytes que ha dado, si ya los ha dado.
    borrador: Option<(i64, Option<Vec<u8>>)>,
    /// La maestra de lo confirmado y la del borrador.
    maestras: [u16; 2],
    /// Si el borrador es el de otra maestra: confirmarlo acaba la sesión, también si la maestra es la misma.
    termina: bool,
    /// Lo que se ha pedido al bloquear: nada, dejar acabar el guardado o todo.
    bloqueada: u8,
    acabada: bool,
}

/// Abre un archivo con esa maestra, y da el JSON de lo que hay en él.
fn lo_que_hay(archivo: &[u8], maestra: u16) -> Vec<u8> {
    let r = abrir_con_maestra_si(
        || Ok(()),
        archivo,
        &[maestra],
        u64::MAX,
        MINIMO,
        9,
        9,
        &mut false,
    );
    json_de(&r.expect("lo sellado se abre").0)
}

fn json_de(s: &Sesion) -> Vec<u8> {
    let d = s.confirmado().expect("hay algo confirmado");
    escribir_datos(&d).expect("se escribe").to_vec()
}

impl Prueba {
    fn nueva(m: u8, json: &[u8]) -> Option<Self> {
        let tabla = Sesiones::nueva();
        let id = tabla.reservar_numero().expect("hay sitio");
        let maestra = [0x61];
        let vacio = Texto::de(core::iter::empty()).expect("cabe");
        let sesion = if m == 2 {
            crear(&maestra, u64::MAX, MINIMO, 9, vacio, &mut 0).expect("se crea")
        } else {
            let archivo = archivo_sellado(json, &maestra);
            let r = if m == 0 {
                let buena = &mut false;
                tabla.abrir_con_maestra(id, &archivo, &maestra, u64::MAX, MINIMO, 9, 9, buena)
            } else {
                let (max, detalle) = (u64::MAX, &mut 0);
                tabla.importar(
                    id, &archivo, &maestra, max, MINIMO, 9, true, true, detalle, &mut false,
                )
            };
            match r {
                Ok((s, _)) => s,
                Err(e) => {
                    assert_eq!((m, e), (1, Codigo::CopiaConMalaForma));
                    return None;
                }
            }
        };
        let borrador = Some((sesion.borrador(), None));
        tabla.meter(id, sesion).expect("entra");
        Some(Self {
            tabla,
            id,
            disco: (m == 0).then(|| json.to_vec()),
            borrador,
            maestras: [maestra[0]; 2],
            termina: false,
            bloqueada: 0,
            acabada: false,
        })
    }

    /// Hace una orden, y dice si ha confirmado algo.
    fn ordenar(&mut self, [que, a, b, c, d]: [u8; ORDEN], json: &[u8]) -> bool {
        let n = self.borrador.as_ref().map_or(0, |b| b.0);
        // De vez en cuando, otro número.
        let numero = if a >= 0xf0 { n + 1 } else { n };
        match que % 11 {
            0..=6 => self.preparar(que % 11, [a, b, c, d], json),
            7 => self.entregar(numero),
            8 => {
                let r = self.tabla.confirmar(self.id, numero);
                return self.confirmado(numero, r);
            }
            9 => {
                self.tabla.descartar(self.id, numero);
                if numero == n && n != 0 {
                    self.borrador = None;
                    self.acabada |= self.disco.is_none();
                    // Su número se ha olvidado, entregado o no y bloqueada o no (R90).
                    let no = if self.bloqueada != 0 || self.acabada {
                        Codigo::Bloqueada
                    } else {
                        Codigo::CambioMientras
                    };
                    assert_eq!(self.tabla.confirmar(self.id, n), Err(no));
                }
            }
            _ => {
                let entregado = matches!(self.borrador, Some((_, Some(_))));
                let guardando = a & 1 == 1;
                self.tabla.bloquear(self.id, guardando);
                let pide = if guardando && !entregado { 1 } else { 2 };
                self.bloqueada = self.bloqueada.max(pide);
            }
        }
        false
    }

    /// Los cinco que preparan (R1): un cambio, los datos enteros, un adjunto, otra maestra y, al empezar, abrir, crear o importar.
    fn preparar(&mut self, que: u8, [a, b, c, d]: [u8; 4], json: &[u8]) {
        let revision = self.tabla.con_y_termina(self.id, |s| Ok(s.revision()));
        let mut datos = leer_datos(json, 4).expect("se ha leído antes");
        let una = una_entrada(&mut datos, [a, b, c]);
        let id = |e: &Entrada| e.ficha.id.copiar().expect("cabe");
        let maestra = u16::from(b'a' + c % 4);
        let cambio = match (que, una) {
            (0, una) => {
                datos
                    .almacen
                    .extend(una.map(|e| crate::boveda::modelo::Hueco(Some(e))));
                let cuantos = datos.orden.len();
                datos.orden.rotate_left(usize::from(b) % cuantos.max(1));
                datos
                    .orden
                    .truncate(cuantos - usize::from(a & 3).min(cuantos));
                if a & 4 != 0 && datos.almacen.len() > cuantos {
                    datos.orden.push(u32::try_from(cuantos).expect("cabe"));
                }
                let revision = revision.unwrap_or(0) + i64::from(a >= 0xf0);
                Cambio::Reemplazar { datos, revision }
            }
            (1, Some(e)) => Cambio::Guardar(e),
            (2, Some(e)) => {
                let i = usize::from(b);
                let carpetas = &datos.organizacion.carpetas;
                let carpeta = carpetas.get(i % carpetas.len().max(1));
                Cambio::Mover {
                    ids: vec![id(&e)],
                    carpeta: carpeta
                        .filter(|_| b < 0x80)
                        .map(|c| c.id.copiar().expect("cabe")),
                }
            }
            (3, Some(e)) => Cambio::Usada(id(&e)),
            (4, Some(e)) => Cambio::Papelera(vec![id(&e), id(&e)]),
            (5, Some(e)) => Cambio::AdjuntoNuevo {
                adjunto: Adjunto {
                    id: texto_de(b),
                    nombre: texto_de(c),
                    tamano: 1,
                    sha256: texto_de(b),
                    clave: texto_de(c),
                },
                entrada: id(&e),
            },
            _ => {
                let m = Maestra::nueva(&[maestra], u64::MAX, MINIMO, 10).expect("deriva");
                Cambio::Maestra(m)
            }
        };
        let es_maestra = matches!(cambio, Cambio::Maestra(_));
        let ahora = 1_000_000 * i64::from(d >> 1);
        let en_uno = d & 1 == 1;
        let r = self.tabla.con_y_termina(self.id, |s| {
            let n = s.preparar(cambio, ahora, &mut 0)?;
            let bytes = n.filter(|_| en_uno).map(|n| s.entregar(n)).transpose()?;
            Ok((n, bytes))
        });
        match r {
            Ok((Some(n), bytes)) => {
                assert!(self.borrador.is_none() && self.disco.is_some());
                assert!(self.bloqueada < 2 && !self.acabada);
                self.maestras[1] = if es_maestra {
                    maestra
                } else {
                    self.maestras[0]
                };
                self.termina = es_maestra;
                self.borrador = Some((n, None));
                if let Some(bytes) = bytes {
                    self.entregado(&bytes);
                }
            }
            Ok((None, _)) => assert!(self.borrador.is_none() && !es_maestra),
            Err(Codigo::Bloqueada) => assert!(self.bloqueada != 0 || self.acabada),
            Err(Codigo::CambioMientras) => {
                assert!(self.borrador.is_some() || self.disco.is_none() || a >= 0xf0);
            }
            Err(e) => assert!(matches!(
                e,
                Codigo::NoCabe | Codigo::YaNoEsta | Codigo::ArgumentoInvalido
            )),
        }
    }

    fn entregar(&mut self, numero: i64) {
        let r = self.tabla.con_y_termina(self.id, |s| s.entregar(numero));
        match r {
            Ok(bytes) => {
                assert!(matches!(self.borrador, Some((n, None)) if n == numero));
                self.entregado(&bytes);
            }
            Err(Codigo::Bloqueada) => assert!(self.bloqueada != 0 || self.acabada),
            Err(Codigo::ArgumentoInvalido) => {
                assert!(matches!(self.borrador, Some((n, Some(_))) if n == numero));
            }
            Err(e) => {
                assert_eq!(e, Codigo::CambioMientras);
                assert!(self.borrador.as_ref().is_none_or(|b| b.0 != numero));
            }
        }
    }

    fn entregado(&mut self, bytes: &[u8]) {
        let hay = lo_que_hay(bytes, self.maestras[1]);
        self.borrador.as_mut().expect("hay borrador").1 = Some(hay);
    }

    fn confirmado(&mut self, numero: i64, r: Result<(), Codigo>) -> bool {
        let entregado = matches!(self.borrador, Some((n, Some(_))) if n == numero);
        match r {
            // Lo ya confirmado, otra vez y ya bloqueada, también va bien.
            Ok(()) if !entregado => assert!(self.bloqueada != 0 || self.acabada),
            Ok(()) => {
                self.disco = self.borrador.take().and_then(|b| b.1);
                self.acabada |= self.termina;
                self.maestras[0] = self.maestras[1];
                return true;
            }
            Err(e) => {
                assert!(!entregado, "lo entregado siempre se confirma");
                assert!(match e {
                    Codigo::Bloqueada => self.bloqueada != 0 || self.acabada,
                    Codigo::ArgumentoInvalido => self.borrador.is_some(),
                    _ => e == Codigo::CambioMientras && self.bloqueada == 0,
                });
            }
        }
        false
    }

    /// Lo que se lee es lo confirmado, y sellado y abierto otra vez da lo mismo.
    fn comprobar(&self) {
        let r = self.tabla.con(self.id, |s| {
            let sellado = s.sellar(|| self.tabla.sigue(self.id))?;
            Ok((json_de(s), sellado))
        });
        if self.bloqueada != 0 || self.acabada {
            assert_eq!(r.err(), Some(Codigo::Bloqueada));
        } else if self.disco.is_none() {
            // Al crear y al importar aún no hay nada que leer (R5).
            assert_eq!(r.err(), Some(Codigo::CambioMientras));
        } else {
            let (hay, sellado) = r.expect("se lee");
            assert!(Some(&hay) == self.disco.as_ref());
            assert!(lo_que_hay(&sellado, self.maestras[0]) == hay);
        }
    }
}

fn texto_de(c: u8) -> Texto {
    Texto::de(core::iter::once(u16::from(c))).expect("cabe")
}

/// Una de las entradas de `datos`, cambiada o con otro id, según `que`.
fn una_entrada(datos: &mut Datos, [a, b, c]: [u8; 3]) -> Option<Entrada> {
    let i = usize::from(b & 0x7f) % datos.almacen.len().max(1);
    let e = datos.almacen.get(i)?.0.as_ref()?;
    let mut e = e.copiar(|_| true).expect("cabe");
    if a & 8 != 0 {
        e.ficha.contrasena = texto_de(c);
    }
    if a & 16 != 0 {
        e.ficha.titulo = texto_de(c);
    }
    if a & 32 != 0 {
        e.ficha.id = texto_de(c);
    }
    Some(e)
}

/// El archivo de una bóveda con esos datos.
fn archivo_sellado(json: &[u8], maestra: &[u16]) -> Vec<u8> {
    let sal = [3; 16];
    let base64 = |b: &[u8]| {
        let mut v = Vec::new();
        crate::formato::base64::escribir_con_relleno(b, &mut v);
        v
    };
    let sal_texto = base64(&sal);
    let campos = Campos {
        formato: FORMATO,
        version: 4,
        kdf: (8, 1, 1),
        sal: &sal_texto,
        revision: 5,
        revisada: 1,
    };
    let uso = Uso::Nueva;
    let clave = sobre::envolver_clave(maestra, uso, &sal, u64::MAX, &campos, &CLAVE, &[4; 12]);
    let mut claro = Zeroizing::new(Vec::with_capacity(json.len() + sobre::SITIO));
    claro.extend_from_slice(json);
    let sellado = sobre::sellar_datos(&Zeroizing::new(CLAVE), &campos, claro, &[5; 12]);
    let envuelta = base64(&clave.expect("se envuelve"));
    escribir_archivo(&campos, &envuelta, &sellado.expect("se sella")).expect("se escribe")
}

/// El interior de un mensaje firmado de verdad: el *fuzzing* no puede acertar una firma, y sin él nunca comprobaría quién firma en el
/// modo «a mano». Vale allí porque la encapsulación es la misma: sale del mismo aleatorio.
fn interior_firmado() -> Vec<u8> {
    let (ed, kem) = (YO.ed(), YO.kem());
    let para = Destinatario::leer(&ed, &kem).expect("vale");
    let token = mensaje::cifrar(b"hola", &para, Some(&*YO), &IKM).expect("se cifra");
    let mut bytes = Vec::new();
    crate::formato::base64::leer_canonico(
        token[5..].iter().copied().map(u16::from),
        token.len() - 5,
        &mut bytes,
    )
    .expect("se decodifica");
    // Se abre en el propio búfer.
    mensaje::abrir(&YO, &mut bytes).expect("se abre");
    bytes[5 + 1120..bytes.len() - ETIQUETA].to_vec()
}

/// La firma de un archivo con ese nombre y esos datos, con la cabeza de siempre.
fn firma_de_archivo(nombre: &[u8], datos: &[u8]) -> [u8; 64] {
    let (_, mut f) = nuevo(true);
    archivo::nombre(&mut f, nombre).expect("cabe");
    lote(&mut f, datos, true, &mut Vec::new()).expect("sella");
    let falta = archivo::por_firmar(&mut f).expect("toca").expect("firma");
    falta.firmar(&YO).expect("es quien dice")
}

/// El archivo de una bóveda inventada. Los datos van los últimos.
const ARCHIVO: &[u8] = br#"{"format":"seguridad-vault","version":4,"kdf":{"memoryKiB":65536,"iterations":3,"parallelism":1},"salt":"AQID\/w==","wrappedKey":"Zm9v","masterCheckedAt":1800000000000,"revision":7,"data":"Zm8="}"#;

/// [`ARCHIVO`] con ese Base64 en los datos, que es lo último.
fn archivo_con_datos(base64: &[u8]) -> Vec<u8> {
    [&ARCHIVO[..ARCHIVO.len() - 6], base64, b"\"}"].concat()
}

/// Unos datos con todos los campos.
const DATOS: &[u8] = br#"{"entries":[{"id":"i","type":"LOGIN","title":"t\u00e9","username":"u","password":"p","url":"l","notes":"n\n","seedWords":"s","totp":{"secret":"S","issuer":"e","account":"c","algorithm":"SHA256","digits":8,"period":60},"createdAt":1,"updatedAt":2,"favorite":true,"tags":["x","y"],"passwordHistory":[{"password":"v","changedAt":3}],"attachments":[{"id":"d","name":"f","size":4,"sha256":"h","key":"k"}],"identitySeed":"m","card":"b","verified":true,"verifiedAt":5,"verifiedBy":"qr","folderId":"c","fields":[{"id":"1","name":"2","kind":"HIDDEN","value":"3","expires":true}],"notesFormat":"LIMITED","history":[{"savedAt":11,"entry":{"id":"i","type":"NOTE","title":"a","createdAt":1,"updatedAt":2}}],"deletedAt":6,"expiresAt":7,"rotateMonths":8,"lastUsedAt":9,"passwordChangedAt":10}],"folders":[{"id":"c","name":"C","parentId":"d","order":3}],"views":[{"id":"v","name":"V","filter":{"text":"q","types":["CARD"],"tags":["z"],"folderId":"c","includeSubfolders":false,"favorites":true,"weak":true,"noTotp":true,"expiringSoon":true,"sort":"USED"}}],"tagColors":{"x":"RED"},"lastCheckedBackupAt":13,"lastUnlockAt":14,"trashPurgeSkipped":true,"vaultTag":"0a","templatesVersion":2,"name":"Casa"}"#;

/// Lo que se admite y no se escribe nunca así.
const TOLERANCIAS: &[u8] = br#" {"nueva":[1 {"a"},nada], "lastUnlockAt":"40e-1" "name":null,"trashPurgeSkipped":"TRUE","name":"\ud800","templatesVersion":18446744073709551621,"tagColors":{"a":"RED","a":"BLUE"},"views":[{"id":"","name":"","filter":{"types":["NOTE","NOTE"],"sort":"nada"}}]} "#;

/// Claves repetidas, versiones dentro de versiones y listas que crecen.
const REPETIDOS: &[u8] = br#"{"entries":[{"id":"i","type":"NOTE","title":"t","title":"u","createdAt":1,"updatedAt":2,"tags":["a","b","c","d","e"],"tags":["a"],"history":[{"savedAt":1,"entry":{"id":"i","type":"NOTE","title":"","createdAt":1,"updatedAt":2,"attachments":[{"id":"","name":"","size":1,"sha256":"","key":""}],"history":[{"savedAt":2,"entry":{"id":"i","type":"NOTE","title":"","createdAt":1,"updatedAt":2,"history":[{"savedAt":3,"entry":{"id":"i","type":"NOTE","title":"","createdAt":1,"updatedAt":2,"history":[]}}]}}]}}],"history":[]}],"entries":[],"folders":[{"id":"","name":""}],"views":[{"id":"","name":"","filter":{"tags":["a","b","a","c","d"]}}],"tagColors":{"a":"RED","b":"RED","a":"BLUE"}}"#;

const LISTA: &[u8] = br#"[{"id":"i","type":"NOTE","title":"t","createdAt":1,"updatedAt":2}]"#;

/// Unas semillas de cada objetivo, con su nombre. Las que empiezan por `vale` se aceptan.
pub fn semillas() -> Vec<(&'static str, &'static str, Vec<u8>)> {
    let con = |m: u8, datos: &[u8]| [&[m][..], datos].concat();
    let sesion = |m: u8, ordenes: &[[u8; ORDEN]]| {
        let cuantas = u8::try_from(ordenes.len()).expect("son pocas");
        [&[m, cuantas], ordenes.as_flattened(), BOVEDA].concat()
    };
    let sg = |clase: Clase, argon: bool| {
        let mut que = [5; 30];
        que[1] = u8::from(!argon);
        una_cabecera(que, clase)
    };
    let escrita = |c: &Cabecera| {
        let (b, n) = c.escribir().expect("vale");
        b[..n].to_vec()
    };
    let token = |argon| {
        let c = sg(Clase::Texto, argon);
        let mut claro = Zeroizing::new(Vec::with_capacity(64));
        claro.extend_from_slice(b"hola");
        texto::cifrar(claro, &c, &secreta(&c), u64::MAX).expect("se cifra")
    };
    let sgenc = {
        let c = sg(Clase::Archivo, false);
        let cabeza = escrita(&c);
        let mut f = flujo_de(&c, &cabeza, Sentido::Cifrar);
        let cero = f.nombre(De::Sgenc, b"a.txt").expect("cabe");
        let datos = todos(&mut f, b"hola", 0, 1).expect("sella");
        unir(&cabeza, &cero, &datos, b"")
    };
    let nombre = Nombre::de("Ana Ñu".as_bytes()).expect("vale");
    let tarjeta = tarjeta::escribir(&YO, &nombre).expect("se escribe");
    let mut firmado = texto_firmado::preparar(&unidades(b"hola\r\nadios", false)).expect("vale");
    texto_firmado::firmar(&YO, &mut firmado);
    let firmado = texto_firmado::bloque(&firmado);
    let ancho: Vec<u8> = firmado.iter().flat_map(|&b| [b, 0]).collect();
    // Un formato de 3 bytes, una sal de 4 y la versión 4 o ninguna; los números, 1.
    let campos = |version: u8| [&[3, 4, version][..], &[1; 28], b"abcQUJD"].concat();
    let ed_y_nombre = [&[1][..], &YO.ed(), b"a.txt"].concat();
    let uno = u8::try_from(ed_y_nombre.len()).expect("cabe");
    let interior_firmado = interior_firmado();
    let firma = firma_de_archivo(b"a.txt", b"hola");
    vec![
        (
            "cabecera",
            "vale-texto",
            con(0, &escrita(&sg(Clase::Texto, false))),
        ),
        (
            "cabecera",
            "vale-texto-argon2",
            con(0, &escrita(&sg(Clase::Texto, true))),
        ),
        (
            "cabecera",
            "vale-archivo",
            con(3, &escrita(&sg(Clase::Archivo, true))),
        ),
        ("cabecera", "mal-corta", con(0, b"SG\x01\x01")),
        ("texto_sg1", "vale-clave", con(0, &token(false))),
        ("texto_sg1", "vale-argon2", con(0, &token(true))),
        ("texto_sg1", "mal-prefijo", con(1, b"S\0G\0")),
        (
            "texto_sg1",
            "mal-sin-etiqueta",
            con(2, &escrita(&sg(Clase::Texto, false))),
        ),
        ("texto_sg1", "vale-vuelta", con(3, &[4; 60])),
        ("flujo_abrir", "vale-sgenc", con(0, &sgenc)),
        ("flujo_abrir", "vale-vuelta", con(1, &[7; 60])),
        (
            "flujo_abrir",
            "vale-vuelta-larga",
            con(1, &[[2; 30], [6; 30]].concat()),
        ),
        ("tarjeta", "vale-tarjeta", con(0, &tarjeta)),
        ("tarjeta", "vale-nombre", con(1, "Ana Ñu".as_bytes())),
        (
            "tarjeta",
            "mal-nombre-sin-nfc",
            con(1, "n\u{303}".as_bytes()),
        ),
        (
            "tarjeta",
            "mal-clave",
            con(2, &[1, 0, !YO.kem()[1] & 0x0f, b'a']),
        ),
        (
            "tarjeta",
            "vale-nombre-sin-nfc",
            con(3, "n\u{303}".as_bytes()),
        ),
        (
            "mensaje",
            "vale-mensaje",
            con(0, &mensaje_a_mano(b"\0hola")),
        ),
        ("mensaje", "vale-interior", con(1, b"\0hola")),
        (
            "mensaje",
            "vale-interior-firmado",
            con(1, &interior_firmado),
        ),
        ("mensaje", "mal-firma", con(1, &[1; 120])),
        ("mensaje", "vale-vuelta", con(2, b"\x10\0\0\0h\0o\0")),
        (
            "mensaje",
            "vale-vuelta-firmada",
            con(3, b"\x10\0\0\0h\0o\0"),
        ),
        ("texto_firmado", "vale-firmado", con(0, firmado)),
        ("texto_firmado", "vale-firmado-ancho", con(1, &ancho)),
        ("texto_firmado", "mal-suelto", con(1, b"\0\xd8SGS1:")),
        (
            "texto_firmado",
            "vale-vuelta",
            con(3, b" \0\r\0\n\0n\0\x03\x03\r\0"),
        ),
        (
            "archivo_contacto",
            "vale-archivo",
            con(0, &archivo_a_mano(b"\0a", b"hola", b"")),
        ),
        (
            "archivo_contacto",
            "vale-a-mano",
            con(1, b"\x02\x04\0\0ahola"),
        ),
        (
            "archivo_contacto",
            "vale-a-mano-firmado",
            con(
                1,
                &[&[uno, 4, 64][..], &ed_y_nombre, b"hola", &firma].concat(),
            ),
        ),
        (
            "archivo_contacto",
            "mal-firma",
            con(1, &[&[uno, 4, 64][..], &ed_y_nombre, &[8; 68]].concat()),
        ),
        (
            "archivo_contacto",
            "vale-vuelta",
            con(2, b"\x07\x01\x02x\0\x20\0\0\0a.txt"),
        ),
        (
            "archivo_contacto",
            "vale-vuelta-firmada",
            con(2, b"\x06\x01\x02x\x01\x20\0\0\0a.txt"),
        ),
        (
            "sobre",
            "mal-datos",
            con(0, &[&campos(4)[..], &[6; 40]].concat()),
        ),
        (
            "sobre",
            "vale-datos",
            con(1, &[&campos(4)[..], b"\x03\0\0\0{}"].concat()),
        ),
        (
            "sobre",
            "vale-datos-sin-version",
            con(1, &[&campos(0)[..], b"\x02\x05\0\0{}"].concat()),
        ),
        (
            "sobre",
            "vale-clave",
            con(2, &[&campos(4)[..], &[8; 32], b"h\0o\0"].concat()),
        ),
        (
            "sobre",
            "mal-maestra",
            con(2, &[&campos(4)[..], &[8; 32], b"\0\xd8"].concat()),
        ),
        (
            "bloque",
            "vale-dos-partes",
            con(0, b"\x02\0\0\0\x03\0\0\0abc\0\0\0\0"),
        ),
        ("bloque", "mal-sobra", con(0, &[0; 5])),
        ("bloque", "mal-falta", con(0, b"\x01\0\0\0\x02\0\0\0a")),
        (
            "bloque",
            "vale-vuelta",
            con(1, b"\x02ab\0\xd8\x01\x02\x03\x04\x05\x06"),
        ),
        ("json_boveda", "vale-archivo", con(0, ARCHIVO)),
        (
            "json_boveda",
            "vale-archivo-largo",
            con(0, &archivo_con_datos(&b"+/9zZm9v".repeat(6))),
        ),
        (
            "json_boveda",
            "mal-archivo-largo",
            con(0, &archivo_con_datos(b"+/9zZm9vZm9v-_9vZm9vZm9vZm8=")),
        ),
        (
            "json_boveda",
            "mal-archivo-base64",
            con(0, &[&ARCHIVO[..ARCHIVO.len() - 2], b"-\"}"].concat()),
        ),
        ("json_boveda", "vale-datos", con(1, DATOS)),
        ("json_boveda", "vale-tolerancias", con(1, TOLERANCIAS)),
        (
            "json_boveda",
            "mal-muy-hondo",
            con(
                1,
                &[&b"{\"z\":"[..], &[b'['; 16], &[b']'; 16], b"}"].concat(),
            ),
        ),
        ("json_boveda", "vale-lista", con(2, LISTA)),
        ("forma_copia", "vale-datos", con(0, DATOS)),
        ("forma_copia", "vale-tolerancias", con(0, TOLERANCIAS)),
        ("forma_copia", "vale-lista", con(1, LISTA)),
        (
            "forma_copia",
            "mal-nombre-con-escape",
            con(0, br#"{"tag\u0043olors":{"a":"RED"}}"#),
        ),
        ("forma_copia", "vale-repetidos", con(0, REPETIDOS)),
        ("cambios", "vale-abierta", sesion(0, TODAS)),
        ("cambios", "vale-importada", sesion(1, &TODAS[1..])),
        ("cambios", "vale-creada", sesion(2, &TODAS[1..])),
        (
            "cambios",
            "vale-otra-maestra",
            sesion(0, &[[9; 5], [6, 0, 0, 1, 1], [8, 0, 0, 0, 0]]),
        ),
        (
            "cambios",
            "vale-bloqueada",
            sesion(
                0,
                &[
                    [9; 5],
                    [1, 8, 0, 65, 0],
                    [10, 1, 0, 0, 0],
                    [7, 0, 0, 0, 0],
                    [10, 0, 0, 0, 0],
                    [8, 0, 0, 0, 0],
                ],
            ),
        ),
        ("cambios", "mal-sin-datos", con(0, b"\0[")),
    ]
}

/// Una bóveda que se puede importar, para [`cambios`].
const BOVEDA: &[u8] = br#"{"entries":[{"id":"a","type":"LOGIN","title":"t","password":"p","createdAt":1,"updatedAt":2,"folderId":"c"},{"id":"b","type":"NOTE","title":"u","createdAt":1,"updatedAt":2,"history":[{"savedAt":1,"entry":{"id":"b","type":"NOTE","title":"v","createdAt":1,"updatedAt":2}}]},{"id":"i","type":"IDENTITY","title":"i","createdAt":1,"updatedAt":2},{"id":"p","type":"NOTE","title":"p","createdAt":1,"updatedAt":2,"deletedAt":3}],"folders":[{"id":"c","name":"C"},{"id":"d","name":"D","parentId":"c"}],"lastUnlockAt":4,"name":"Casa"}"#;

/// Descarta el mantenimiento y hace cada cambio: unos, en una llamada, y otros, en dos.
const TODAS: &[[u8; ORDEN]] = &[
    [9, 0, 0, 0, 0],
    [7, 0, 0, 0, 0],
    [8, 0, 0, 0, 0],
    [0, 12, 1, 65, 1],
    [8, 0, 0, 0, 0],
    [1, 8, 0, 66, 0],
    [7, 0, 0, 0, 0],
    [8, 0xf0, 0, 0, 0],
    [8, 0, 0, 0, 0],
    [2, 0, 1, 0, 3],
    [9, 0, 0, 0, 0],
    [3, 0, 0, 0, 9],
    [8, 0, 0, 0, 0],
    [4, 0, 1, 0, 9],
    [8, 0, 0, 0, 0],
    [5, 0, 0, 67, 1],
    [8, 0, 0, 0, 0],
    [6, 0, 0, 1, 1],
    [8, 0, 0, 0, 0],
];

/// Lo que hace un objetivo con una entrada: si la acepta.
pub type Objetivo = fn(&[u8]) -> bool;

/// Los objetivos por su nombre.
pub const TODOS: [(&str, Objetivo); 12] = [
    ("cabecera", cabecera),
    ("texto_sg1", texto_sg1),
    ("flujo_abrir", flujo_abrir),
    ("sobre", sobre),
    ("tarjeta", tarjeta),
    ("mensaje", mensaje),
    ("texto_firmado", texto_firmado),
    ("archivo_contacto", archivo_contacto),
    ("bloque", bloque),
    ("json_boveda", json_boveda),
    ("forma_copia", forma_copia),
    ("cambios", cambios),
];
