// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El canario (3.0, parte 3, tarea 3.4; R66 del director): busca en la memoria del proceso los secretos inventados que la variante
//! `canario` de la app mete en una bóveda. Solo con la *feature* `canario`, que nunca va en la `.so` de *release* (la CI lo
//! comprueba con su marcador, `scripts/nucleo/comprobar-so.sh`).
//!
//! - Una **aguja** es un secreto con un número; sus **patrones**, las formas en las que puede estar: los bytes tal cual, UTF-8,
//!   UTF-16 y Latin-1. Se guardan tapados ([`mascara`]) y sin copia intermedia: así el buscador no se encuentra a sí mismo.
//! - [`barrer`] lee lo escribible de `/proc/self/maps` por `/proc/self/mem`. Su búfer es fijo, se salta y se borra al acabar.
//! - Lo que sale es un informe de números, nunca un dato: `aguja forma zona región dueño marca cuenta` ([`Marca`]).
//! - Un **control** es una copia dejada adrede, con [`SELLO`] delante: así se sabe que lo que se ha visto es esa copia y no otra.
//! - Una copia que ha escrito el portapapeles de Android se reconoce por lo que lleva alrededor ([`en_un_parcel`]; R76 del director).
//!
//! **Lo que no ve (límite R-13):** las claves expandidas de AES, las tablas de GHASH, los *pads* de HMAC, los bloques de Argon2id,
//! los registros y lo que guarda el sistema. Y mide la variante: el gancho toma la dirección de la KEK, así que su pila puede no ser
//! igual que la de la `.so` publicada.

mod medida_pila;

pub(crate) use medida_pila::antes_de_borrar;

#[cfg(target_os = "android")]
use core::ffi::c_ulong;
use core::ffi::c_void;
use core::fmt::Write as _;
use core::hint::black_box;
use std::ffi::OsStr;
use std::fs::File;
use std::os::unix::ffi::OsStrExt;
use std::os::unix::fs::FileExt;
use std::sync::{Mutex, MutexGuard, PoisonError};

use jni::objects::{JByteArray, JCharArray, JClass, JIntArray};
use jni::sys::jint;
use jni::{Env, EnvUnowned, NativeMethod, jni_str};
use zeroize::{Zeroize, Zeroizing};

use crate::asignador::{desbordado_canario, dueno_canario, paso_canario, sucesos_canario};
use crate::error::Codigo;
// Sin borrar: sus controles dejan copias en la pila adrede, también en la del hilo principal.
use crate::jni::{copiar_utf16, entrada_sin_borrar as entrada};

/// Las dos agujas que apunta el gancho de `formato/sobre.rs`; las demás las numera Kotlin (`Aguja`, desde el 3).
const AGUJA_KEK: i32 = 1;
const AGUJA_DEK: i32 = 2;

/// Los patrones que caben. Uno de más no se guarda ni pisa a otro: la lista queda llena, y con ella llena no hay informe.
const TOPE_PATRONES: usize = 256;
/// Lo más que mide un patrón, y lo menos: algo más corto saldría por azar.
const LARGO_MAXIMO: usize = 128;
const LARGO_MINIMO: usize = 8;

/// Lo que se lee de una vez.
const BUFER: usize = 256 * 1024;
/// La página más pequeña de Android; con las de 16 KB, [`pagina`] da la suya.
const PAGINA_MINIMA: usize = 4096;

/// Cómo está escrita la aguja en un patrón: el número va en el informe.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
enum Forma {
    Bytes = 0,
    Utf8 = 1,
    /// Sin el último byte, que es un cero (todo el texto es Latin-1): así vale en los dos órdenes, y ART escribe el de un `char` al
    /// revés en el `hprof`.
    Utf16 = 2,
    Latin1 = 3,
}

#[derive(Clone, Copy)]
struct Patron {
    aguja: i32,
    forma: Forma,
    largo: usize,
    tapado: [u8; LARGO_MAXIMO],
}

/// El byte que tapa el que está en la posición `i`.
#[allow(clippy::cast_possible_truncation)] // Es un resto.
fn mascara(i: usize) -> u8 {
    (i as u8).wrapping_mul(59).wrapping_add(0x9D)
}

impl Patron {
    const VACIO: Self = Self {
        aguja: 0,
        forma: Forma::Bytes,
        largo: 0,
        tapado: [0; LARGO_MAXIMO],
    };

    fn byte(&self, i: usize) -> u8 {
        self.tapado[i] ^ mascara(i)
    }

    fn esta_en(&self, datos: &[u8]) -> bool {
        datos.len() >= self.largo
            && (0..self.largo).all(|i| datos[i] ^ mascara(i) == self.tapado[i])
    }
}

/// Los patrones de las agujas, en memoria fija.
struct Lista {
    patrones: [Patron; TOPE_PATRONES],
    cuantos: usize,
    llena: bool,
}

impl Lista {
    #[allow(clippy::large_stack_arrays)] // Es el valor de un `static`.
    const fn nueva() -> Self {
        Self {
            patrones: [Patron::VACIO; TOPE_PATRONES],
            cuantos: 0,
            llena: false,
        }
    }

    fn todos(&self) -> &[Patron] {
        &self.patrones[..self.cuantos]
    }

    /// Apunta los `bytes`, uno a uno y ya tapados. Vacía, corta o larga de más es [`Codigo::ArgumentoInvalido`]; sin sitio, la lista
    /// queda llena para siempre y es [`Codigo::SinMemoria`]. El mismo patrón otra vez no cuenta.
    fn apuntar(
        &mut self,
        aguja: i32,
        forma: Forma,
        bytes: impl Iterator<Item = u8>,
    ) -> Result<(), Codigo> {
        if self.cuantos == TOPE_PATRONES {
            self.llena = true;
            return Err(Codigo::SinMemoria);
        }
        let sitio = &mut self.patrones[self.cuantos];
        *sitio = Patron {
            aguja,
            forma,
            ..Patron::VACIO
        };
        for (i, b) in bytes.enumerate() {
            if i == LARGO_MAXIMO {
                return Err(Codigo::ArgumentoInvalido);
            }
            sitio.tapado[i] = b ^ mascara(i);
            sitio.largo = i + 1;
        }
        if sitio.largo < LARGO_MINIMO {
            return Err(Codigo::ArgumentoInvalido);
        }
        let nuevo = *sitio;
        let repetido = self
            .todos()
            .iter()
            .any(|p| p.aguja == aguja && p.largo == nuevo.largo && p.tapado == nuevo.tapado);
        if !repetido {
            self.cuantos += 1;
        }
        Ok(())
    }

    /// Un texto, en las tres formas. Fuera de Latin-1 es [`Codigo::ArgumentoInvalido`]: el UTF-16 no valdría en los dos órdenes.
    fn apuntar_texto(&mut self, aguja: i32, unidades: &[u16]) -> Result<(), Codigo> {
        if unidades.iter().any(|&u| u == 0 || u > 0xFF) {
            return Err(Codigo::ArgumentoInvalido);
        }
        #[allow(clippy::cast_possible_truncation)] // Ninguna pasa de 0xFF.
        let latin1 = || unidades.iter().map(|&u| u as u8);
        self.apuntar(
            aguja,
            Forma::Utf8,
            latin1().flat_map(|b| {
                let (alto, bajo) = (0xC0 | (b >> 6), 0x80 | (b & 0x3F));
                let dos = b >= 0x80;
                dos.then_some(alto)
                    .into_iter()
                    .chain([if dos { bajo } else { b }])
            }),
        )?;
        self.apuntar(
            aguja,
            Forma::Utf16,
            latin1()
                .flat_map(|b| [b, 0])
                .take((unidades.len() * 2).saturating_sub(1)),
        )?;
        self.apuntar(aguja, Forma::Latin1, latin1())
    }

    /// Lo que hay escrito en `unidades` con el alfabeto `valor`, de `bits` bits por letra: Base64 o Base32. Los bytes van
    /// directos a su patrón. Las letras de relleno (`=`) se acaban ahí.
    fn apuntar_base(
        &mut self,
        aguja: i32,
        unidades: &[u16],
        bits: u32,
        valor: fn(u16) -> Option<u32>,
    ) -> Result<(), Codigo> {
        let fin = unidades
            .iter()
            .position(|&u| u == u16::from(b'='))
            .unwrap_or(unidades.len());
        let (letras, relleno) = unidades.split_at(fin);
        if relleno.iter().any(|&u| u != u16::from(b'='))
            || letras.iter().any(|&u| valor(u).is_none())
        {
            return Err(Codigo::ArgumentoInvalido);
        }
        let (mut resto, mut quedan) = (0u32, 0u32);
        self.apuntar(
            aguja,
            Forma::Bytes,
            letras.iter().filter_map(|&u| {
                resto = (resto << bits) | valor(u).unwrap_or_default();
                quedan += bits;
                (quedan >= 8).then(|| {
                    quedan -= 8;
                    let b = resto >> quedan;
                    resto &= (1 << quedan) - 1;
                    b.to_le_bytes()[0]
                })
            }),
        )
    }
}

fn base64(u: u16) -> Option<u32> {
    let c = u8::try_from(u).ok()?;
    Some(u32::from(match c {
        b'A'..=b'Z' => c - b'A',
        b'a'..=b'z' => c - b'a' + 26,
        b'0'..=b'9' => c - b'0' + 52,
        b'+' => 62,
        b'/' => 63,
        _ => return None,
    }))
}

fn base32(u: u16) -> Option<u32> {
    let c = u8::try_from(u).ok()?;
    Some(u32::from(match c {
        b'A'..=b'Z' => c - b'A',
        b'2'..=b'7' => c - b'2' + 26,
        _ => return None,
    }))
}

static LISTA: Mutex<Lista> = Mutex::new(Lista::nueva());

fn lista() -> MutexGuard<'static, Lista> {
    LISTA.lock().unwrap_or_else(PoisonError::into_inner)
}

/// El gancho de `formato/sobre.rs`: la KEK y la clave de los datos, cada vez que la bóveda deriva una. No puede decir que ha
/// fallado: si no cabe, la lista queda llena y no hay informe.
pub(crate) fn apuntar_claves(kek: &[u8; 32], dek: &[u8]) {
    let mut l = lista();
    let _ = l.apuntar(AGUJA_KEK, Forma::Bytes, kek.iter().copied());
    if l.apuntar(AGUJA_DEK, Forma::Bytes, dek.iter().copied())
        .is_err()
    {
        l.llena = true;
    }
}

/// Lo que va delante de una copia de control, con [`mascara`] puesta.
const LARGO_SELLO: usize = 16;
const SELLO_TAPADO: [u8; LARGO_SELLO] = *b"canario-control!";

fn sello(i: usize) -> u8 {
    black_box(SELLO_TAPADO[i]) ^ mascara(i)
}

/// Escribe la copia de control de `p` en `sitio`, y da lo que ocupa.
fn copiar_control(p: &Patron, sitio: &mut [u8]) -> usize {
    for (i, b) in sitio[..LARGO_SELLO].iter_mut().enumerate() {
        *b = sello(i);
    }
    for (i, b) in sitio[LARGO_SELLO..][..p.largo].iter_mut().enumerate() {
        *b = p.byte(i);
    }
    LARGO_SELLO + p.largo
}

/// Lo que ocupan las copias de control de todos.
fn largo_de_los_controles(l: &Lista) -> usize {
    l.todos().iter().map(|p| LARGO_SELLO + p.largo).sum()
}

fn copiar_controles(l: &Lista, sitio: &mut [u8]) {
    let mut en = 0;
    for p in l.todos() {
        en += copiar_control(p, &mut sitio[en..]);
    }
}

/// Busca todos los patrones a la vez: un mapa de bits de los cuatro primeros bytes descarta casi todo, y lo que queda se compara.
struct Buscador<'a> {
    lista: &'a Lista,
    mapa: Vec<u8>,
    mas_largo: usize,
}

impl<'a> Buscador<'a> {
    fn nuevo(lista: &'a Lista) -> Self {
        let mut mapa = vec![0u8; 8192];
        for p in lista.todos() {
            let h = Self::cubo([p.byte(0), p.byte(1), p.byte(2), p.byte(3)]);
            mapa[h >> 3] |= 1 << (h & 7);
        }
        let mas_largo = lista.todos().iter().map(|p| p.largo).max().unwrap_or(1);
        Self {
            lista,
            mapa,
            mas_largo,
        }
    }

    fn cubo(cuatro: [u8; 4]) -> usize {
        (u32::from_le_bytes(cuatro).wrapping_mul(0x9E37_79B1) >> 16) as usize
    }

    /// Los que empiezan en las `hasta` primeras posiciones de `datos`: la posición y el patrón.
    fn buscar(&self, datos: &[u8], hasta: usize, mut visto: impl FnMut(usize, &Patron)) {
        for (i, v) in datos.windows(4).take(hasta).enumerate() {
            let cuatro = [v[0], v[1], v[2], v[3]];
            if cuatro == [0; 4] {
                continue;
            }
            let h = Self::cubo(cuatro);
            if self.mapa[h >> 3] & (1 << (h & 7)) != 0 {
                for p in self.lista.todos() {
                    if p.esta_en(&datos[i..]) {
                        visto(i, p);
                    }
                }
            }
        }
    }
}

/// Dónde está lo que se encuentra.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
enum Zona {
    Nativa,
    Pila,
    Jvm,
    /// Un archivo: el `hprof`.
    Archivo,
}

impl Zona {
    fn letra(self) -> char {
        match self {
            Self::Nativa => 'n',
            Self::Pila => 'p',
            Self::Jvm => 'j',
            Self::Archivo => 'h',
        }
    }
}

/// Un tramo de `/proc/self/maps` que se puede escribir.
struct Tramo {
    desde: usize,
    hasta: usize,
    compartido: bool,
    zona: Zona,
    region: String,
}

/// Un nombre para el informe: corto, de letras, cifras y `:._-`, y sin las cifras del final (el número de un hilo o de un archivo).
fn limpio(nombre: &str) -> String {
    let n: String = nombre
        .chars()
        .map(|c| match c {
            'a'..='z' | 'A'..='Z' | '0'..='9' | ':' | '.' | '_' | '-' => c,
            _ => '_',
        })
        .take(40)
        .collect();
    let n = n.trim_end_matches(|c: char| c.is_ascii_digit() || c == '-');
    if n.is_empty() { "-" } else { n }.to_owned()
}

/// Una línea de `maps`: `None` si no se puede escribir en ella. Una que no se entiende es [`Codigo::Interno`]: no se sabría qué ha
/// quedado sin mirar.
fn tramo(linea: &str) -> Result<Option<Tramo>, Codigo> {
    let leida = (|| {
        let mut campos = linea.splitn(6, ' ');
        let (desde, hasta) = campos.next()?.split_once('-')?;
        let permisos = campos.next()?.as_bytes();
        let nombre = campos.nth(3).unwrap_or_default().trim();
        let desde = usize::from_str_radix(desde, 16).ok()?;
        let hasta = usize::from_str_radix(hasta, 16).ok()?;
        let &[_, b'w' | b'-', _, b'p' | b's'] = permisos else {
            return None;
        };
        (desde < hasta).then_some((desde, hasta, permisos, nombre))
    })();
    let (desde, hasta, permisos, nombre) = leida.ok_or(Codigo::Interno)?;
    if permisos[1] != b'w' {
        return Ok(None);
    }
    let sin_marco = nombre.trim_start_matches("[anon:").trim_end_matches(']');
    let (zona, region) = if let Some(hilo) = sin_marco.strip_prefix("stack_and_tls:") {
        // El nombre del hilo lo pone el código, nunca el usuario. El hilo puede haber acabado ya.
        let suyo = std::fs::read_to_string(format!("/proc/self/task/{hilo}/comm"));
        (
            Zona::Pila,
            limpio(suyo.as_deref().unwrap_or("desconocido").trim()),
        )
    } else if nombre == "[stack]" {
        (Zona::Pila, "principal".to_owned())
    } else if nombre.contains("dalvik-") || nombre.contains("jit-cache") {
        (Zona::Jvm, limpio(sin_marco))
    } else {
        (
            Zona::Nativa,
            limpio(sin_marco.rsplit('/').next().unwrap_or_default()),
        )
    };
    Ok(Some(Tramo {
        desde,
        hasta,
        compartido: permisos[3] == b's',
        zona,
        region,
    }))
}

/// Los tramos de `maps` en los que se puede escribir.
fn tramos(maps: &str) -> Result<Vec<Tramo>, Codigo> {
    maps.lines().filter_map(|l| tramo(l).transpose()).collect()
}

fn tramos_de_ahora() -> Result<Vec<Tramo>, Codigo> {
    tramos(&std::fs::read_to_string("/proc/self/maps").map_err(|_| Codigo::Interno)?)
}

/// Las páginas de un tramo privado que no están ni en la memoria ni en el intercambio son ceros o lo que dice su archivo: no hay nada
/// que leer. Da los trozos que sí están. Sin `/proc/self/pagemap`, el tramo entero.
fn presentes(mapa: Option<&File>, tramo: &Tramo, pagina: usize) -> Vec<(usize, usize)> {
    let entero = vec![(tramo.desde, tramo.hasta)];
    let Some(mapa) = mapa.filter(|_| !tramo.compartido) else {
        return entero;
    };
    let mut trozos: Vec<(usize, usize)> = Vec::new();
    let mut leido = [0u8; 4096];
    let mut p = tramo.desde / pagina;
    let fin = tramo.hasta / pagina;
    while p < fin {
        let n = (fin - p).min(leido.len() / 8);
        if mapa
            .read_exact_at(&mut leido[..n * 8], p as u64 * 8)
            .is_err()
        {
            return entero;
        }
        for (i, e) in leido[..n * 8].as_chunks::<8>().0.iter().enumerate() {
            // Bits 63 (presente) y 62 (en el intercambio) de Documentation/admin-guide/mm/pagemap.rst.
            if e[7] & 0xC0 != 0 {
                let a = (p + i) * pagina;
                match trozos.last_mut() {
                    Some(u) if u.1 == a => u.1 = a + pagina,
                    _ => trozos.push((a, a + pagina)),
                }
            }
        }
        p += n;
    }
    trozos
}

/// Lo que se va a leer de los `presentes` de un tramo: el búfer propio, `mio`, parte en dos el que lo tiene, y el que empieza donde
/// acabó el último, también si era de otro tramo, va `pegado`.
fn repartir(
    presentes: &[(usize, usize)],
    mio: (usize, usize),
    leido_hasta: &mut usize,
) -> Vec<Trozo> {
    let mut trozos = Vec::new();
    for &(desde, hasta) in presentes {
        for (desde, hasta) in [(desde, hasta.min(mio.0)), (desde.max(mio.1), hasta)] {
            if desde < hasta {
                let pegado = desde == *leido_hasta;
                trozos.push(Trozo {
                    desde,
                    hasta,
                    pegado,
                });
                *leido_hasta = hasta;
            }
        }
    }
    trozos
}

/// La página de este sistema, de `KernelPageSize` en `smaps`, que la dice sin `libc`. Con otra se leería mal `pagemap`, así que si no
/// está es un error.
fn pagina() -> Result<usize, Codigo> {
    let f = File::open("/proc/self/smaps").map_err(|_| Codigo::Interno)?;
    pagina_de(std::io::BufReader::new(f)).ok_or(Codigo::Interno)
}

fn pagina_de(smaps: impl std::io::BufRead) -> Option<usize> {
    let linea = smaps
        .lines()
        .map_while(Result::ok)
        .find(|l| l.starts_with("KernelPageSize:"))?;
    let k = linea.split_whitespace().nth(1)?.parse::<usize>().ok()?;
    (k.is_power_of_two() && k >= 4).then_some(k * 1024)
}

/// Qué lleva alrededor una copia: su número va en el informe. No puede ser las dos cosas, porque las dos van justo delante.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
enum Marca {
    Ninguna = 0,
    /// Una de control: el [`SELLO_TAPADO`] delante.
    Control = 1,
    /// Lo que escribe un `Parcel` de `ClipData`.
    Parcel = 2,
}

/// Lo que se ha encontrado, sumado.
struct Hallazgo {
    aguja: i32,
    forma: Forma,
    zona: Zona,
    region: String,
    /// `v`, un bloque vivo del núcleo; `s`, uno que ya soltó; `-`, el anillo no lo sabe.
    dueno: char,
    marca: Marca,
    cuenta: u32,
}

/// Lo que da un barrido.
struct Informe {
    hallazgos: Vec<Hallazgo>,
    leidos: u64,
    /// Lo que no se ha dejado leer y sigue ahí, por región: la memoria de un dispositivo (la de la GPU, por ejemplo).
    sin_leer: Vec<(String, u64)>,
    /// Los bytes que ya no estaban al ir a leerlos: la pila de un hilo que acaba a mitad del barrido, por ejemplo.
    idos: u64,
}

impl Informe {
    const fn nuevo() -> Self {
        Self {
            hallazgos: Vec::new(),
            leidos: 0,
            sin_leer: Vec::new(),
            idos: 0,
        }
    }

    fn sumar(&mut self, p: &Patron, zona: Zona, region: &str, dueno: char, marca: Marca) {
        let mismo = self.hallazgos.iter_mut().find(|h| {
            (h.aguja, h.forma, h.zona, h.dueno, h.marca) == (p.aguja, p.forma, zona, dueno, marca)
                && h.region == region
        });
        if let Some(h) = mismo {
            h.cuenta = h.cuenta.saturating_add(1);
        } else {
            self.hallazgos.push(Hallazgo {
                aguja: p.aguja,
                forma: p.forma,
                zona,
                region: region.to_owned(),
                dueno,
                marca,
                cuenta: 1,
            });
        }
    }

    fn no_se_lee(&mut self, region: &str, cuanto: u64) {
        match self.sin_leer.iter_mut().find(|(r, _)| r == region) {
            Some((_, n)) => *n += cuanto,
            None => self.sin_leer.push((region.to_owned(), cuanto)),
        }
    }

    /// Reparte lo que no se ha dejado leer de `region`: `ahora` son los tramos de después de intentarlo. Lo que ya no está se cuenta
    /// aparte, y lo que sigue, aunque sea en parte o con otro nombre, no se ha mirado.
    fn no_leidos(&mut self, region: &str, fallos: &[(usize, usize)], ahora: &[Tramo]) {
        for &(desde, hasta) in fallos {
            let siguen: usize = ahora
                .iter()
                .map(|t| t.hasta.min(hasta).saturating_sub(t.desde.max(desde)))
                .sum();
            self.idos += (hasta - desde - siguen) as u64;
            if siguen > 0 {
                self.no_se_lee(region, siguen as u64);
            }
        }
    }

    /// Una línea por hallazgo, otra por región que no se ha podido leer y una última: lo leído, lo que no se ha podido leer, lo que ya
    /// no estaba, los sucesos del asignador en este paso y si el anillo se ha desbordado.
    fn texto(&self) -> String {
        let mut t = String::new();
        for h in &self.hallazgos {
            let _ = writeln!(
                t,
                "{} {} {} {} {} {} {}",
                h.aguja,
                h.forma as u8,
                h.zona.letra(),
                h.region,
                h.dueno,
                h.marca as u8,
                h.cuenta
            );
        }
        for (region, n) in &self.sin_leer {
            let _ = writeln!(t, "sinleer {region} {n}");
        }
        let _ = writeln!(
            t,
            "leido {} {} {} {} {}",
            self.leidos,
            self.sin_leer.iter().map(|(_, n)| n).sum::<u64>(),
            self.idos,
            sucesos_canario(),
            u8::from(desbordado_canario())
        );
        t
    }
}

/// El búfer de lo leído: fijo, para saltárselo, y con cerrojo, porque es uno.
static LEIDO: Mutex<[u8; BUFER]> = Mutex::new([0; BUFER]);

/// Unos bytes seguidos que se leen. `pegado`: lo de justo antes también se ha leído, en otro trozo. Pasa con dos zonas contiguas de
/// `maps`, como las de scudo, que crece de 256 en 256 KiB: una copia a caballo entre las dos no está entera en ninguna.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
struct Trozo {
    desde: usize,
    hasta: usize,
    pegado: bool,
}

/// Lee `[desde, hasta)` de `de` a trozos que se solapan lo justo, y busca. Da lo que no se ha dejado leer.
fn barrer_tramo(
    b: &Buscador<'_>,
    de: &File,
    Trozo {
        desde,
        hasta,
        pegado,
    }: Trozo,
    bufer: &mut [u8],
    informe: &mut Informe,
    mut visto: impl FnMut(&mut Informe, usize, &Patron, Marca),
) -> Vec<(usize, usize)> {
    let mut fallos: Vec<(usize, usize)> = Vec::new();
    // Pegado, empieza un poco antes, y de ahí solo cuenta lo que cruza: lo demás ya se contó.
    let mut en = if pegado {
        desde.saturating_sub(b.mas_largo - 1)
    } else {
        desde
    };
    while en < hasta {
        let pedido = (hasta - en).min(bufer.len());
        let n = match de.read_at(&mut bufer[..pedido], en as u64) {
            Ok(n) if n > 0 => n,
            _ => {
                // Una página que no se deja leer (la zona de un dispositivo): se apunta, y se sigue detrás.
                let salto = pedido.min(PAGINA_MINIMA - en % PAGINA_MINIMA);
                match fallos.last_mut() {
                    Some(u) if u.1 == en => u.1 = en + salto,
                    _ => fallos.push((en, en + salto)),
                }
                en += salto;
                continue;
            }
        };
        // Lo del final se vuelve a leer con lo que sigue; si es lo último, se mira entero.
        let ultimo = en + n >= hasta || n < b.mas_largo;
        let avanza = if ultimo { n } else { n - (b.mas_largo - 1) };
        b.buscar(&bufer[..n], avanza, |i, p| {
            if en + i + p.largo <= desde {
                return;
            }
            let control = i >= LARGO_SELLO
                && (0..LARGO_SELLO).all(|k| bufer[i - LARGO_SELLO + k] == sello(k))
                || i < LARGO_SELLO && con_sello_antes(de, en + i);
            let marca = if control {
                Marca::Control
            } else if en_un_parcel(de, en + i, p.largo) {
                Marca::Parcel
            } else {
                Marca::Ninguna
            };
            visto(informe, en + i, p, marca);
        });
        informe.leidos += (en + avanza).saturating_sub(en.max(desde)) as u64;
        en += avanza;
    }
    fallos
}

/// Si justo antes de `en` está el sello: el que cae en el trozo anterior.
fn con_sello_antes(de: &File, en: usize) -> bool {
    let mut antes = Zeroizing::new([0u8; LARGO_SELLO]);
    let Some(desde) = en.checked_sub(LARGO_SELLO) else {
        return false;
    };
    de.read_exact_at(&mut antes[..], desde as u64).is_ok()
        && (0..LARGO_SELLO).all(|k| antes[k] == sello(k))
}

/// Si la copia de `largo` bytes que empieza en `en` está como la escribe un `Parcel` de `ClipData`, que es como va al portapapeles
/// (`TextUtils.writeToParcel`, `writeString8` y el `mHtmlText` nulo): delante, un 1 y el largo; detrás, un cero, más ceros hasta un
/// múltiplo de 4, y el −1 del nulo. Cada número, en 4 bytes *little endian*.
fn en_un_parcel(de: &File, en: usize, largo: usize) -> bool {
    let (Some(desde), Ok(n)) = (en.checked_sub(8), u32::try_from(largo)) else {
        return false;
    };
    let ceros = 4 - largo % 4;
    let mut antes = Zeroizing::new([0u8; 8]);
    let mut detras = Zeroizing::new([0u8; 8]);
    de.read_exact_at(&mut antes[..], desde as u64).is_ok()
        && de
            .read_exact_at(&mut detras[..ceros + 4], (en + largo) as u64)
            .is_ok()
        && antes[..4] == 1u32.to_le_bytes()
        && antes[4..] == n.to_le_bytes()
        && detras[..ceros].iter().all(|&b| b == 0)
        && detras[ceros..ceros + 4] == [0xFF; 4]
}

/// El barrido de la memoria del proceso. Con la lista llena no hay informe ([`Codigo::SinMemoria`]).
fn barrer(l: &Lista) -> Result<Informe, Codigo> {
    if l.llena {
        return Err(Codigo::SinMemoria);
    }
    let b = Buscador::nuevo(l);
    let memoria = File::open("/proc/self/mem").map_err(|_| Codigo::Interno)?;
    let paginas = File::open("/proc/self/pagemap").ok();
    let pagina = pagina()?;
    let mut leido = LEIDO.lock().unwrap_or_else(PoisonError::into_inner);
    let mio = {
        let r = leido.as_ptr_range();
        (r.start as usize, r.end as usize)
    };
    let mut informe = Informe::nuevo();
    let mut leido_hasta = 0;
    for t in tramos_de_ahora()? {
        let presentes = presentes(paginas.as_ref(), &t, pagina);
        let mut fallos = Vec::new();
        for trozo in repartir(&presentes, mio, &mut leido_hasta) {
            fallos.extend(barrer_tramo(
                &b,
                &memoria,
                trozo,
                &mut leido[..],
                &mut informe,
                |inf, en, p, marca| {
                    let dueno = match dueno_canario(en) {
                        Some(true) => 'v',
                        Some(false) => 's',
                        None => '-',
                    };
                    inf.sumar(p, t.zona, &t.region, dueno, marca);
                },
            ));
        }
        if !fallos.is_empty() {
            informe.no_leidos(&t.region, &fallos, &tramos_de_ahora()?);
        }
    }
    leido.zeroize();
    Ok(informe)
}

/// Si `f` es un `hprof` de ART entero: sus registros, uno tras otro, hasta el último (0x2C) y nada detrás, con objetos dentro.
fn hprof_entero(f: &File, largo: u64) -> bool {
    let mut cabeza = [0u8; 32];
    if f.read_exact_at(&mut cabeza, 0).is_err() || !cabeza.starts_with(b"JAVA PROFILE ") {
        return false;
    }
    let Some(fin) = cabeza.iter().position(|&b| b == 0) else {
        return false;
    };
    let mut en = fin as u64 + 13;
    let (mut etiqueta, mut objetos) = (0, false);
    let mut registro = [0u8; 9];
    while en + 9 <= largo {
        if f.read_exact_at(&mut registro, en).is_err() {
            return false;
        }
        etiqueta = registro[0];
        let n = u32::from_be_bytes([registro[5], registro[6], registro[7], registro[8]]);
        objetos |= etiqueta == 0x1C && n > 0;
        en += 9 + u64::from(n);
    }
    en == largo && etiqueta == 0x2C && objetos
}

/// Busca en un `hprof`. Uno que no está entero es [`Codigo::ArgumentoInvalido`]: diría «nada» de lo que no tiene.
fn barrer_hprof(l: &Lista, ruta: &OsStr) -> Result<Informe, Codigo> {
    if l.llena {
        return Err(Codigo::SinMemoria);
    }
    let f = File::open(ruta).map_err(|_| Codigo::Interno)?;
    let largo = f.metadata().map_err(|_| Codigo::Interno)?.len();
    if !hprof_entero(&f, largo) {
        return Err(Codigo::ArgumentoInvalido);
    }
    let hasta = usize::try_from(largo).map_err(|_| Codigo::ArgumentoInvalido)?;
    let b = Buscador::nuevo(l);
    let mut leido = LEIDO.lock().unwrap_or_else(PoisonError::into_inner);
    let mut informe = Informe::nuevo();
    let fallos = barrer_tramo(
        &b,
        &f,
        Trozo {
            desde: 0,
            hasta,
            pegado: false,
        },
        &mut leido[..],
        &mut informe,
        |inf, _, p, marca| {
            inf.sumar(p, Zona::Archivo, "hprof", '-', marca);
        },
    );
    leido.zeroize();
    if !fallos.is_empty() {
        return Err(Codigo::Interno);
    }
    Ok(informe)
}

/// Dónde deja [`controlar`] las copias: en un bloque del núcleo.
const EN_BLOQUE: jint = 0;
/// En la pila del hilo que llama.
const EN_PILA: jint = 1;
/// Lo que cabe en la pila.
const SITIO_EN_LA_PILA: usize = 32 * 1024;

/// Deja una copia de cada patrón en `donde`, barre con ellas puestas y las borra.
#[allow(clippy::large_stack_arrays)] // La pila es donde tiene que estar la copia.
fn controlar(l: &Lista, donde: jint) -> Result<Informe, Codigo> {
    let n = largo_de_los_controles(l);
    match donde {
        EN_BLOQUE => {
            let mut sitio = Zeroizing::new(vec![0u8; n]);
            copiar_controles(l, &mut sitio);
            black_box(&sitio);
            let informe = barrer(l);
            black_box(&sitio);
            informe
        }
        EN_PILA if n <= SITIO_EN_LA_PILA => {
            let mut sitio = Zeroizing::new([0u8; SITIO_EN_LA_PILA]);
            copiar_controles(l, &mut sitio[..]);
            black_box(&sitio);
            let informe = barrer(l);
            black_box(&sitio);
            informe
        }
        _ => Err(Codigo::ArgumentoInvalido),
    }
}

/// Que se pueda abrir `/proc/self/mem` (paso 0 del plan): 0, sin tocar nada; 1, después de `PR_SET_DUMPABLE`. Una app que no es
/// *debuggable* nace sin él, y sus archivos de `/proc` son de `root`. Solo en esta variante: `cierre.rs` no cambia.
fn preparar() -> Result<jint, Codigo> {
    if File::open("/proc/self/mem").is_ok() {
        return Ok(0);
    }
    #[cfg(target_os = "android")]
    {
        // Es variádica y lee cuatro `unsigned long`: con enteros de 32 bits, la mitad alta no estaría definida.
        let (si, no): (c_ulong, c_ulong) = (1, 0);
        // SAFETY: `PR_SET_DUMPABLE` solo toma enteros, de este tamaño, y no toca la memoria del proceso.
        let _ = unsafe { libc::prctl(libc::PR_SET_DUMPABLE, si, no, no, no) };
    }
    File::open("/proc/self/mem").map_err(|_| Codigo::Interno)?;
    Ok(1)
}

extern "system" fn preparar_entrada<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
) -> jint {
    entrada(&mut env, |_: &mut Env<'local>| preparar())
}

/// Cómo viene la aguja de Kotlin: un texto, o un texto con unos bytes escritos en Base64 o en Base32.
const DE_TEXTO: jint = 0;
const DE_BASE64: jint = 1;
const DE_BASE32: jint = 2;

extern "system" fn apuntar_entrada<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    aguja: jint,
    como: jint,
    texto: JCharArray<'local>,
) {
    entrada(&mut env, |env| {
        if texto.len(env)? > LARGO_MAXIMO || aguja <= AGUJA_DEK {
            return Err(Codigo::ArgumentoInvalido);
        }
        let texto = copiar_utf16(env, &texto)?;
        match como {
            DE_TEXTO => lista().apuntar_texto(aguja, texto.exponer()),
            DE_BASE64 => lista().apuntar_base(aguja, texto.exponer(), 6, base64),
            DE_BASE32 => lista().apuntar_base(aguja, texto.exponer(), 5, base32),
            _ => Err(Codigo::ArgumentoInvalido),
        }
    });
}

extern "system" fn patrones_entrada<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
) -> JIntArray<'local> {
    entrada(&mut env, |env| {
        let pares: Vec<jint> = {
            let l = lista();
            if l.llena {
                return Err(Codigo::SinMemoria);
            }
            l.todos()
                .iter()
                .flat_map(|p| [p.aguja, p.forma as jint])
                .collect()
        };
        let salida = env.new_int_array(pares.len())?;
        salida.set_region(env, 0, &pares)?;
        Ok(salida)
    })
}

extern "system" fn paso_entrada<'local>(mut env: EnvUnowned<'local>, _: JClass<'local>) {
    entrada(&mut env, |_: &mut Env<'local>| {
        paso_canario();
        Ok(())
    });
}

extern "system" fn barrer_entrada<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let texto = barrer(&lista())?.texto();
        Ok(env.byte_array_from_slice(texto.as_bytes())?)
    })
}

extern "system" fn controlar_entrada<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    donde: jint,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let texto = controlar(&lista(), donde)?.texto();
        Ok(env.byte_array_from_slice(texto.as_bytes())?)
    })
}

/// La copia de control del patrón `cual`, para que Kotlin la deje en el montón de Java.
extern "system" fn copia_entrada<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    cual: jint,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let l = lista();
        let p = usize::try_from(cual)
            .ok()
            .and_then(|i| l.todos().get(i))
            .ok_or(Codigo::ArgumentoInvalido)?;
        let mut copia = Zeroizing::new([0u8; LARGO_SELLO + LARGO_MAXIMO]);
        let n = copiar_control(p, &mut copia[..]);
        Ok(env.byte_array_from_slice(&copia[..n])?)
    })
}

extern "system" fn barrer_hprof_entrada<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
    ruta: JByteArray<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        let ruta = env.convert_byte_array(&ruta)?;
        let texto = barrer_hprof(&lista(), OsStr::from_bytes(&ruta))?.texto();
        Ok(env.byte_array_from_slice(texto.as_bytes())?)
    })
}

/// `NucleoCanario.borrados()`: en qué hilos se ha borrado la pila y cuántas veces no cabía la zona ([`medida_pila::borrados`]).
extern "system" fn borrados_entrada<'local>(
    mut env: EnvUnowned<'local>,
    _: JClass<'local>,
) -> JByteArray<'local> {
    entrada(&mut env, |env| {
        Ok(env.byte_array_from_slice(medida_pila::borrados().as_bytes())?)
    })
}

/// Registra los métodos de `app.seguridad.canario.NucleoCanario`, que solo está en la variante. Sin esa clase, `JNI_OnLoad` falla.
pub(crate) fn registrar(env: &mut Env<'_>) -> Result<(), Codigo> {
    let clase = env.find_class(jni_str!("app/seguridad/canario/NucleoCanario"))?;
    let metodos = [
        // SAFETY: (EnvUnowned, JClass) -> jint, estático `()I`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("preparar"),
                jni_str!("()I"),
                preparar_entrada as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jint, jint, JCharArray) -> (), estático `(II[C)V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("apuntar"),
                jni_str!("(II[C)V"),
                apuntar_entrada as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass) -> JIntArray, estático `()[I`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("patrones"),
                jni_str!("()[I"),
                patrones_entrada as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass) -> (), estático `()V`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("paso"),
                jni_str!("()V"),
                paso_entrada as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass) -> JByteArray, estático `()[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("barrer"),
                jni_str!("()[B"),
                barrer_entrada as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jint) -> JByteArray, estático `(I)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("controlar"),
                jni_str!("(I)[B"),
                controlar_entrada as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, jint) -> JByteArray, estático `(I)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("copia"),
                jni_str!("(I)[B"),
                copia_entrada as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass, JByteArray) -> JByteArray, estático `([B)[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("barrerHprof"),
                jni_str!("([B)[B"),
                barrer_hprof_entrada as *mut c_void,
            )
        },
        // SAFETY: (EnvUnowned, JClass) -> JByteArray, estático `()[B`.
        unsafe {
            NativeMethod::from_raw_parts(
                jni_str!("borrados"),
                jni_str!("()[B"),
                borrados_entrada as *mut c_void,
            )
        },
    ];
    // SAFETY: cada método apunta a una función con la firma que declara (comprobado en su línea), y la clase es la que los declara.
    unsafe { env.register_native_methods(&clase, &metodos)? };
    medida_pila::registrar(env)
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Un texto que no está escrito en ningún sitio: se hace al usarlo.
    fn unidades(semilla: u8) -> Vec<u16> {
        (0..24u8)
            .map(|i| u16::from(b'a' + black_box(i).wrapping_mul(7).wrapping_add(semilla) % 26))
            .chain([0xF1])
            .collect()
    }

    fn cuentas(i: &Informe, aguja: i32, control: bool) -> u32 {
        i.hallazgos
            .iter()
            .filter(|h| h.aguja == aguja && (h.marca == Marca::Control) == control)
            .map(|h| h.cuenta)
            .sum()
    }

    #[test]
    fn las_formas_de_un_texto() {
        let mut l = Lista::nueva();
        l.apuntar_texto(9, &unidades(1)).unwrap();
        let claros: Vec<(Forma, Vec<u8>)> = l
            .todos()
            .iter()
            .map(|p| (p.forma, (0..p.largo).map(|i| p.byte(i)).collect()))
            .collect();
        let texto = String::from_utf16(&unidades(1)).unwrap();
        let mut u16le: Vec<u8> = unidades(1).iter().flat_map(|u| u.to_le_bytes()).collect();
        assert_eq!(u16le.pop(), Some(0));
        let latin1: Vec<u8> = unidades(1).iter().map(|u| u.to_le_bytes()[0]).collect();
        assert_eq!(
            claros,
            [
                (Forma::Utf8, texto.clone().into_bytes()),
                (Forma::Utf16, u16le),
                (Forma::Latin1, latin1)
            ]
        );
        // Los bytes que van a Argon2id son los de UTF-8: la maestra no necesita otra forma.
        let uso = crate::prim::contrasena::Uso::Nueva;
        let clave = crate::prim::contrasena::codificar(&unidades(1), uso).unwrap();
        assert_eq!(*clave, texto.into_bytes());
        // En ASCII, UTF-8 y Latin-1 son lo mismo, y se apunta una vez.
        let mut l = Lista::nueva();
        l.apuntar_texto(9, &unidades(1)[..24]).unwrap();
        assert_eq!(l.cuantos, 2);
    }

    #[test]
    fn base64_y_base32() {
        let de = |s: &str| s.encode_utf16().collect::<Vec<u16>>();
        let mut l = Lista::nueva();
        // RFC 4648, §10, con texto suficiente.
        l.apuntar_base(3, &de("Zm9vYmFyZm9vYg=="), 6, base64)
            .unwrap();
        l.apuntar_base(4, &de("MZXW6YTBOJTG633C"), 5, base32)
            .unwrap();
        for p in l.todos() {
            let claro: Vec<u8> = (0..p.largo).map(|i| p.byte(i)).collect();
            assert_eq!(claro, b"foobarfoob", "{}", p.aguja);
        }
        for malo in ["Zm9vYmFyZm9v-g==", "Zm9v=mFyZm9vYg", ""] {
            assert!(l.apuntar_base(5, &de(malo), 6, base64).is_err(), "{malo}");
        }
        assert_eq!(l.cuantos, 2);
    }

    #[test]
    fn una_aguja_que_no_vale_no_entra() {
        let mut l = Lista::nueva();
        assert!(l.apuntar_texto(9, &[]).is_err());
        assert!(l.apuntar_texto(9, &unidades(1)[..7]).is_err());
        assert!(l.apuntar_texto(9, &[0x20AC; 20]).is_err());
        assert!(
            l.apuntar(9, Forma::Bytes, core::iter::repeat_n(1, LARGO_MAXIMO + 1))
                .is_err()
        );
        assert_eq!((l.cuantos, l.llena), (0, false));
    }

    #[test]
    fn llena_no_pisa_nada_y_no_hay_informe() {
        let mut l = Lista::nueva();
        let una = |i: usize| (0..8u8).map(move |k| i.to_le_bytes()[usize::from(k & 1)] ^ k);
        for i in 0..TOPE_PATRONES {
            l.apuntar(9, Forma::Bytes, una(i)).unwrap();
            // Otra vez la misma no ocupa.
            if i + 1 < TOPE_PATRONES {
                l.apuntar(9, Forma::Bytes, una(i)).unwrap();
            }
        }
        assert_eq!((l.cuantos, l.llena), (TOPE_PATRONES, false));
        assert!(l.apuntar(9, Forma::Bytes, una(999)).is_err());
        assert!(l.llena && l.patrones[0].byte(0) == una(0).next().unwrap());
        assert_eq!(barrer(&l).err(), Some(Codigo::SinMemoria));
    }

    #[test]
    #[cfg_attr(miri, ignore = "Miri no tiene /proc/self/mem")]
    fn no_se_encuentra_a_si_mismo_y_ve_una_copia() {
        let mut l = Lista::nueva();
        {
            let mut u = Zeroizing::new(unidades(3));
            l.apuntar_texto(9, &u).unwrap();
            u.zeroize();
        }
        let l = Box::new(l);
        let en_bloque = controlar(&l, EN_BLOQUE).unwrap();
        assert_eq!(cuentas(&en_bloque, 9, true), 3);
        assert!(
            en_bloque
                .hallazgos
                .iter()
                .filter(|h| h.marca == Marca::Control)
                .all(|h| h.dueno == 'v'),
            "es del núcleo"
        );
        let en_pila = controlar(&l, EN_PILA).unwrap();
        assert_eq!(cuentas(&en_pila, 9, true), 3);
        // Borradas las copias, y con un barrido hecho, no queda ninguna fuera de las pilas: ni control ni de las otras, así que el
        // buscador no se ve a sí mismo.
        let nativas = |i: &Informe, control| {
            i.hallazgos
                .iter()
                .filter(|h| h.zona == Zona::Nativa && (h.marca == Marca::Control) == control)
                .map(|h| h.cuenta)
                .sum::<u32>()
        };
        let nada = barrer(&l).unwrap();
        assert_eq!((nativas(&nada, true), nativas(&nada, false)), (0, 0));
        assert!(nada.leidos > 0);
        // Una copia cualquiera se ve, y no es un control.
        let copia: Vec<u8> = unidades(3).iter().flat_map(|u| u.to_le_bytes()).collect();
        let con_ella = barrer(&l).unwrap();
        assert_eq!(
            (nativas(&con_ella, true), nativas(&con_ella, false)),
            (0, 1)
        );
        black_box(copia);
    }

    /// Un patrón a caballo entre dos lecturas se ve, una sola vez, y su sello también.
    #[test]
    #[cfg_attr(miri, ignore = "Miri no lee archivos con el aislamiento puesto")]
    fn entre_dos_trozos() {
        let mut l = Lista::nueva();
        l.apuntar_texto(9, &unidades(5)[..24]).unwrap();
        let mut copia = vec![0u8; LARGO_SELLO + LARGO_MAXIMO];
        let n = copiar_control(&l.patrones[0], &mut copia);
        let ruta = std::env::temp_dir().join(format!("canario-{}", std::process::id()));
        for antes in 0..=n + 2 {
            let mut datos = vec![0u8; 64];
            datos.resize(antes, 0);
            datos.extend_from_slice(&copia[..n]);
            datos.resize(datos.len() + 100, 0);
            std::fs::write(&ruta, &datos).unwrap();
            let f = File::open(&ruta).unwrap();
            let mut informe = Informe::nuevo();
            let mut bufer = [0u8; 80];
            let b = Buscador::nuevo(&l);
            barrer_tramo(
                &b,
                &f,
                Trozo {
                    desde: 0,
                    hasta: datos.len(),
                    pegado: false,
                },
                &mut bufer,
                &mut informe,
                |i, _, p, c| i.sumar(p, Zona::Archivo, "x", '-', c),
            );
            assert_eq!(
                (cuentas(&informe, 9, true), cuentas(&informe, 9, false)),
                (1, 0),
                "{antes}"
            );
            assert_eq!(informe.leidos, datos.len() as u64);
        }
        std::fs::remove_file(ruta).unwrap();
    }

    /// Lo que rodea a una copia en un `Parcel` de `ClipData`, con cada relleno posible. Con un byte distinto, o sin sitio, ya no lo es.
    #[test]
    #[cfg_attr(miri, ignore = "Miri no lee archivos con el aislamiento puesto")]
    fn la_marca_de_un_parcel() {
        let ruta = std::env::temp_dir().join(format!("canario-c-{}", std::process::id()));
        for largo in 21..=24u32 {
            let texto = &unidades(8)[..largo as usize];
            let mut l = Lista::nueva();
            l.apuntar_texto(9, texto).unwrap();
            let mut parcel = 1u32.to_le_bytes().to_vec();
            parcel.extend(largo.to_le_bytes());
            parcel.extend(texto.iter().map(|u| u.to_le_bytes()[0]));
            let relleno = [4, 3, 2, 1][largo as usize % 4];
            parcel.extend(std::iter::repeat_n(0, relleno));
            parcel.extend([0xFF; 4]);
            assert_eq!(parcel.len() % 4, 0, "{largo}");
            let marcas = |datos: &[u8]| {
                std::fs::write(&ruta, datos).unwrap();
                let f = File::open(&ruta).unwrap();
                let trozo = Trozo {
                    desde: 0,
                    hasta: datos.len(),
                    pegado: false,
                };
                let mut informe = Informe::nuevo();
                let b = Buscador::nuevo(&l);
                barrer_tramo(&b, &f, trozo, &mut [0; 64], &mut informe, |i, _, p, m| {
                    i.sumar(p, Zona::Archivo, "x", '-', m);
                });
                let vistas: Vec<_> = informe
                    .hallazgos
                    .iter()
                    .map(|h| (h.marca, h.cuenta))
                    .collect();
                (vistas, informe.texto())
            };
            // En cualquier sitio, también a caballo entre dos lecturas.
            for antes in 0..90 {
                let mut datos = vec![7u8; antes];
                datos.extend(&parcel);
                datos.extend([7; 20]);
                let (vistas, texto) = marcas(&datos);
                assert_eq!(vistas, [(Marca::Parcel, 1)], "{largo} {antes}");
                assert!(texto.starts_with("9 1 h x - 2 1\n"), "{texto}");
            }
            let del_texto = 8..8 + largo as usize;
            for i in (0..parcel.len()).filter(|i| !del_texto.contains(i)) {
                let mut otro = parcel.clone();
                otro[i] ^= 1;
                assert_eq!(marcas(&otro).0, [(Marca::Ninguna, 1)], "{largo} {i}");
            }
            assert_eq!(marcas(&parcel[1..]).0, [(Marca::Ninguna, 1)]);
            assert_eq!(marcas(&parcel[..parcel.len() - 1]).0, [(Marca::Ninguna, 1)]);
        }
        std::fs::remove_file(ruta).unwrap();
    }

    /// Lo mismo entre dos zonas contiguas, y lo que está entero en una no se cuenta otra vez.
    #[test]
    #[cfg_attr(miri, ignore = "Miri no lee archivos con el aislamiento puesto")]
    fn entre_dos_zonas_pegadas() {
        let mut l = Lista::nueva();
        l.apuntar_texto(9, &unidades(7)[..24]).unwrap();
        let mut copia = vec![0u8; LARGO_SELLO + LARGO_MAXIMO];
        let n = copiar_control(&l.patrones[0], &mut copia);
        let mut datos = vec![0u8; 200];
        datos[70..][..n].copy_from_slice(&copia[..n]);
        let ruta = std::env::temp_dir().join(format!("canario-z-{}", std::process::id()));
        std::fs::write(&ruta, &datos).unwrap();
        let f = File::open(&ruta).unwrap();
        for corte in 1..200 {
            for pegado in [true, false] {
                let mut informe = Informe::nuevo();
                let mut bufer = [0u8; 90];
                let b = Buscador::nuevo(&l);
                let partes = [(0, corte, false), (corte, 200, pegado)];
                for (desde, hasta, pegado) in partes {
                    let trozo = Trozo {
                        desde,
                        hasta,
                        pegado,
                    };
                    barrer_tramo(&b, &f, trozo, &mut bufer, &mut informe, |i, _, p, c| {
                        i.sumar(p, Zona::Archivo, "x", '-', c);
                    });
                }
                let partida = corte > 70 + LARGO_SELLO && corte < 70 + n;
                let esperadas = u32::from(pegado || !partida);
                assert_eq!(cuentas(&informe, 9, true), esperadas, "{corte} {pegado}");
                assert_eq!(cuentas(&informe, 9, false), 0, "{corte} {pegado}");
                assert_eq!(informe.leidos, 200, "{corte}");
            }
        }
        std::fs::remove_file(ruta).unwrap();
    }

    #[test]
    #[cfg_attr(miri, ignore = "Miri no lee archivos con el aislamiento puesto")]
    fn un_hprof_cortado_no_vale() {
        let mut l = Lista::nueva();
        l.apuntar_texto(9, &unidades(6)).unwrap();
        let registro = |e: u8, c: &[u8]| {
            let mut r = vec![e, 0, 0, 0, 0];
            r.extend_from_slice(&u32::try_from(c.len()).unwrap().to_be_bytes());
            r.extend_from_slice(c);
            r
        };
        // Como lo escribe ART: un `char`, con el byte alto delante.
        let texto: Vec<u8> = unidades(6).iter().flat_map(|u| u.to_be_bytes()).collect();
        let mut bien = b"JAVA PROFILE 1.0.3\0".to_vec();
        bien.extend_from_slice(&[0; 12]);
        bien.extend(registro(0x01, b"nombre"));
        bien.extend(registro(0x1C, &texto));
        bien.extend(registro(0x2C, b""));
        let ruta = std::env::temp_dir().join(format!("canario-h-{}", std::process::id()));
        std::fs::write(&ruta, &bien).unwrap();
        let i = barrer_hprof(&l, ruta.as_os_str()).unwrap();
        assert_eq!(cuentas(&i, 9, false), 1);
        assert!(i.texto().starts_with("9 2 h hprof - 0 1\nleido "));
        for malo in [
            &bien[..bien.len() - 9],
            &bien[..bien.len() - 20],
            b"",
            &texto,
        ] {
            std::fs::write(&ruta, malo).unwrap();
            let r = barrer_hprof(&l, ruta.as_os_str());
            assert_eq!(r.err(), Some(Codigo::ArgumentoInvalido));
        }
        std::fs::remove_file(ruta).unwrap();
    }

    #[test]
    fn las_zonas() {
        let de = |s: &str| {
            let t = tramo(s).unwrap();
            t.map(|t| (t.zona, t.region, t.compartido))
        };
        let caso = |z, r: &str, c| Some((z, r.to_owned(), c));
        assert_eq!(
            de("7000-8000 rw-p 00000000 00:00 0    [anon:dalvik-main space (region space)]"),
            caso(Zona::Jvm, "dalvik-main_space__region_space_", false)
        );
        assert_eq!(
            de("7000-8000 rw-s 00000000 00:01 77   /memfd:jit-cache (deleted)"),
            caso(Zona::Jvm, "_memfd:jit-cache__deleted_", true)
        );
        assert_eq!(
            de("7000-8000 rw-p 00000000 00:00 0    [stack]"),
            caso(Zona::Pila, "principal", false)
        );
        assert_eq!(
            de("7000-8000 rw-p 00000000 00:00 0    [anon:scudo:primary]"),
            caso(Zona::Nativa, "scudo:primary", false)
        );
        assert_eq!(
            de("7000-8000 rw-p 00003000 fd:01 99   /data/app/x/base.apk"),
            caso(Zona::Nativa, "base.apk", false)
        );
        assert_eq!(
            de("7000-8000 rw-p 00000000 00:00 0"),
            caso(Zona::Nativa, "-", false)
        );
        // La de un hilo que ya no está no es la del principal.
        assert_eq!(
            de("7000-8000 rw-p 00000000 00:00 0    [anon:stack_and_tls:0]"),
            caso(Zona::Pila, "desconocido", false)
        );
        assert!(de("7000-8000 r--p 00000000 00:00 0    [anon:x]").is_none());
        assert!(de("7000-8000 r-xp 00000000 00:00 0    /x.so").is_none());
    }

    /// Una línea que no se entiende no es «nada que mirar».
    #[test]
    fn una_linea_de_maps_que_no_se_entiende_es_un_error() {
        for mala in [
            "",
            "7000 rw-p 00000000 00:00 0",
            "7000-80g0 rw-p 00000000 00:00 0",
            "7000-8000",
            "7000-8000 rw 00000000 00:00 0",
            "7000-8000 r?-p 00000000 00:00 0",
            "7000-8000 rw-x 00000000 00:00 0",
            "8000-8000 rw-p 00000000 00:00 0",
        ] {
            assert_eq!(tramo(mala).err(), Some(Codigo::Interno), "{mala}");
        }
        let buena = "7000-8000 rw-p 00000000 00:00 0 \n8000-9000 r--p 00000000 00:00 0\n";
        assert_eq!(tramos(buena).unwrap().len(), 1);
        assert!(tramos(&format!("{buena}otra cosa\n")).is_err());
    }

    /// Lo que no se deja leer se dice con su región, y lo que ya no está, aparte.
    #[test]
    fn lo_que_no_se_lee_y_lo_que_ya_no_esta() {
        let mut i = Informe::nuevo();
        let ahora =
            tramos("2000-6000 rw-s 00000000 00:01 7 /dev/x\n9000-9800 rw-p 00000000 00:00 0\n")
                .unwrap();
        i.no_leidos("gpu", &[(0x2000, 0x3000), (0x5000, 0x5800)], &ahora);
        i.no_leidos("hilo", &[(0x7000, 0x8000)], &ahora);
        assert!(
            i.texto()
                .starts_with("sinleer gpu 6144\nleido 0 6144 4096 ")
        );
        // De una zona que se ha encogido, sin mirar es lo que queda.
        i.no_leidos("hilo", &[(0x9000, 0xA000)], &ahora);
        assert!(
            i.texto()
                .starts_with("sinleer gpu 6144\nsinleer hilo 2048\nleido 0 8192 6144 ")
        );
    }

    /// Lo que falla al leer sale con sus límites. Un archivo que acaba antes hace de zona que no se deja leer.
    #[test]
    #[cfg_attr(miri, ignore = "Miri no lee archivos con el aislamiento puesto")]
    fn los_fallos_de_lectura_se_dan() {
        let mut l = Lista::nueva();
        l.apuntar_texto(9, &unidades(4)).unwrap();
        let ruta = std::env::temp_dir().join(format!("canario-f-{}", std::process::id()));
        std::fs::write(&ruta, vec![1u8; 6000]).unwrap();
        let f = File::open(&ruta).unwrap();
        let mut informe = Informe::nuevo();
        let trozo = Trozo {
            desde: 0,
            hasta: 20_000,
            pegado: false,
        };
        let b = Buscador::nuevo(&l);
        let fallos = barrer_tramo(&b, &f, trozo, &mut [0; 8192], &mut informe, |_, _, _, _| ());
        let (desde, hasta) = fallos[0];
        assert_eq!((fallos.len(), hasta), (1, 20_000));
        assert!((5000..=6000).contains(&desde), "{desde}");
        std::fs::remove_file(ruta).unwrap();
    }

    /// Qué páginas se leen: las presentes y las del intercambio, y todas si `pagemap` no se lee o el tramo es compartido.
    #[test]
    #[cfg_attr(miri, ignore = "Miri no lee archivos con el aislamiento puesto")]
    fn las_paginas_presentes() {
        const P: usize = 4096;
        let mut mapa = vec![0u8; 700 * 8];
        // La 3 presente, la 4 en el intercambio, la 6 presente, y dos a los lados del trozo de 512 con el que se lee.
        for (i, bits) in [(3, 0x80), (4, 0x40), (6, 0x80), (513, 0x80), (514, 0x80)] {
            mapa[i * 8 + 7] = bits;
        }
        // Los demás bits altos no dicen que esté.
        mapa[5 * 8 + 7] = 0x3F;
        let ruta = std::env::temp_dir().join(format!("canario-p-{}", std::process::id()));
        std::fs::write(&ruta, &mapa).unwrap();
        let f = File::open(&ruta).unwrap();
        let de = |a: usize, z: usize, tipo: &str| {
            let linea = format!("{:x}-{:x} rw-{tipo} 0 00:00 0", a * P, z * P);
            let t = tramos(&linea).unwrap().remove(0);
            presentes(Some(&f), &t, P)
                .iter()
                .map(|&(a, z)| (a / P, z / P))
                .collect::<Vec<_>>()
        };
        assert_eq!(de(2, 600, "p"), [(3, 5), (6, 7), (513, 515)]);
        assert_eq!(de(4, 7, "p"), [(4, 5), (6, 7)]);
        assert_eq!(de(2, 600, "s"), [(2, 600)], "compartido");
        assert_eq!(de(650, 800, "p"), [(650, 800)], "pagemap no llega");
        std::fs::remove_file(ruta).unwrap();
    }

    /// El reparto: lo contiguo va pegado, también de un tramo al siguiente, y el búfer propio no se lee.
    #[test]
    fn el_reparto_en_trozos() {
        let trozo = |desde, hasta, pegado| Trozo {
            desde,
            hasta,
            pegado,
        };
        let mut hasta = 0;
        let lejos = (900, 950);
        assert_eq!(
            repartir(&[(10, 20), (30, 40)], lejos, &mut hasta),
            [trozo(10, 20, false), trozo(30, 40, false)]
        );
        // El tramo siguiente empieza donde acabó el anterior.
        assert_eq!(
            repartir(&[(40, 50), (60, 70)], lejos, &mut hasta),
            [trozo(40, 50, true), trozo(60, 70, false)]
        );
        assert_eq!(repartir(&[], lejos, &mut hasta), []);
        // El búfer en medio, al principio, al final y ocupándolo todo. Lo de detrás del búfer no va pegado a nada leído.
        for (mio, espera) in [
            (
                (120, 130),
                vec![trozo(100, 120, false), trozo(130, 200, false)],
            ),
            ((90, 130), vec![trozo(130, 200, false)]),
            ((180, 210), vec![trozo(100, 180, false)]),
            ((100, 200), vec![]),
        ] {
            assert_eq!(repartir(&[(100, 200)], mio, &mut 0), espera, "{mio:?}");
        }
        // Lo anterior acabó donde empieza el búfer: entre los dos trozos está él.
        let mut hasta = 120;
        assert_eq!(
            repartir(&[(120, 200)], (120, 130), &mut hasta),
            [trozo(130, 200, false)]
        );
    }

    #[test]
    fn la_pagina_de_smaps() {
        let de = |s: &str| pagina_de(s.as_bytes());
        assert_eq!(
            de("Size: 8 kB\nKernelPageSize:       16 kB\nKernelPageSize: 4 kB\n"),
            Some(16384)
        );
        for mala in [
            "",
            "Size: 4 kB\n",
            "KernelPageSize: x kB\n",
            "KernelPageSize: 0 kB\n",
        ] {
            assert_eq!(de(mala), None, "{mala}");
        }
    }

    /// Los ganchos de `formato/sobre.rs`: crear una bóveda y abrirla apuntan su KEK y su clave de los datos, y ninguna más.
    #[test]
    fn los_ganchos_apuntan_las_dos_claves() {
        use crate::formato::sobre::{Campos, abrir_clave, envolver_clave};
        use crate::prim::contrasena::Uso;
        let campos = Campos {
            formato: b"seguridad-vault",
            version: 4,
            kdf: (8, 1, 1),
            sal: b"AAAAAAAAAAAAAAAAAAAAAA==",
            revision: 1,
            revisada: 1,
        };
        let dek: [u8; 32] = core::array::from_fn(|i| mascara(i + 77));
        let nonce = [3; 12];
        let (sal, monton) = ([0; 16], 1 << 20);
        let maestra = unidades(8);
        let mias = || {
            let l = lista();
            let dek_vista = l
                .todos()
                .iter()
                .any(|p| p.aguja == AGUJA_DEK && p.esta_en(&dek));
            let kek = crate::prim::kdf::derivar_contrasena(
                &maestra,
                Uso::Nueva,
                &sal,
                &crate::prim::kdf::Coste::del_puente(8, 1, 1).unwrap(),
                monton,
            )
            .unwrap();
            let kek_vista = l
                .todos()
                .iter()
                .filter(|p| p.aguja == AGUJA_KEK && p.esta_en(&kek[..]))
                .count();
            (dek_vista, kek_vista)
        };
        assert_eq!(mias(), (false, 0));
        let envuelta =
            envolver_clave(&maestra, Uso::Nueva, &sal, monton, &campos, &dek, &nonce).unwrap();
        assert_eq!(mias(), (true, 1));
        abrir_clave(&maestra, &sal, monton, &campos, Zeroizing::new(envuelta)).unwrap();
        assert_eq!(mias(), (true, 1));
    }
}
