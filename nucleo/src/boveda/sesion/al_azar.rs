// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Cuatro hilos con órdenes al azar sobre una sola [`Sesiones`] (R90-13), y los casos que sus tests dejaban pasar.
//!
//! Lo que se exige sale de lo que cada hilo apunta **antes** de llamar (lo que ya puede haber pasado) y **después** de que la llamada
//! vuelva (lo que ya ha pasado), así que vale en cualquier orden. Al fallar sale la semilla.
//!
//! Con hilos de verdad, la semilla repite qué orden toca en cada paso de cada hilo, pero no su reparto en el tiempo ni, por eso, sobre qué
//! bóveda y qué borrador cae: depende de los que haya entonces. Con Miri se repite todo si se repiten también `-Zmiri-seed` y el filtro de
//! los tests: un rojo de la CI, que corre `--lib boveda::`, puede no salir con `cuatro_hilos` solo.
//!
//! `CLAVERO_AZAR_SEMILLA` es la primera semilla y `CLAVERO_AZAR_SEGUNDOS`, cuánto dura; sin ellas, unas pocas vueltas desde la 0. Miri da
//! una vuelta y no sella de verdad, porque tarda segundos cada vez; con `CLAVERO_AZAR_SELLA`, sí.
//!
//! ```text
//! CLAVERO_AZAR_SEGUNDOS=600 cargo test --locked --lib -- cuatro_hilos
//! MIRIFLAGS="-Zmiri-seed=7 -Zmiri-env-set=CLAVERO_AZAR_SEMILLA=7 -Zmiri-env-set=CLAVERO_AZAR_SELLA=1" \
//!     cargo +nightly-2026-11-15 miri test --locked --lib -- cuatro_hilos
//! ```
//!
//! Los demás tests fijan, uno a uno, lo que antes de este solo se notaba por casualidad.

use core::cell::Cell;
use core::sync::atomic::{AtomicBool, AtomicI64, AtomicUsize, Ordering::SeqCst};
use std::panic::{AssertUnwindSafe, catch_unwind, resume_unwind};
use std::sync::mpsc::{RecvTimeoutError, channel};
use std::sync::{Arc, Barrier};
use std::thread::{ScopedJoinHandle, scope, sleep, spawn, yield_now};
use std::time::{Duration, Instant};

use zeroize::Zeroizing;

use super::pruebas::{DEK, abierta, boveda, entrada, nota};
use super::{
    Borrador, DEL_BORRADOR, DEL_DISCO, Estado, Marca, Nuevo, Organizacion, Sesion, Sesiones, Texto,
    VERSION, apuntar,
};
use crate::asignador::pruebas::sin_borrar;
use crate::boveda::cambios::{Cambio, Maestra};
use crate::boveda::json_leer::leer_datos;
use crate::error::Codigo;
use crate::manejador::pruebas::sin_bloqueo;

const HILOS: usize = 4;
const ORDENES: usize = 40;
/// Los números y los borradores que caben en los apuntes.
const TOPE: usize = HILOS * ORDENES + 8;
/// Cada sesión lleva su número en la revisión: así se ve si una llamada recibe la de otra.
const PASO: i64 = 10_000;

macro_rules! exige {
    ($p:expr, $si:expr, $($t:tt)+) => {
        if !$si {
            panic!("semilla {}: {}", $p.semilla, format_args!($($t)+));
        }
    };
}

/// Lo que se sabe de un borrador.
#[derive(Default)]
struct Papel {
    /// Se han dado sus bytes, aunque la llamada aún no haya vuelto.
    entregado: AtomicBool,
    /// La llamada que lo entregó ha vuelto bien: hay que poder confirmarlo.
    en_kotlin: AtomicBool,
    /// Preparado por una llamada que ha vuelto bien.
    preparado: AtomicBool,
    maestra: AtomicBool,
    /// Cuántas veces se ha empezado a confirmar.
    confirman: AtomicUsize,
    /// Se ha empezado a confirmar con sus bytes ya en Kotlin: una de esas veces tiene que ir bien.
    con_bytes: AtomicBool,
    confirmado: AtomicBool,
    descartan: AtomicBool,
    descartado: AtomicBool,
}

impl Papel {
    /// Kotlin lo está escribiendo, y nadie ha empezado ni a confirmarlo ni a descartarlo.
    fn pendiente(&self) -> bool {
        self.en_kotlin.load(SeqCst)
            && self.confirman.load(SeqCst) == 0
            && !self.descartan.load(SeqCst)
    }

    /// Está en el disco y nadie lo ha descartado, pero no consta que se haya confirmado.
    fn sin_confirmar(&self) -> bool {
        self.en_kotlin.load(SeqCst) && !self.confirmado.load(SeqCst) && !self.descartan.load(SeqCst)
    }
}

/// Lo que se sabe de un número. Los que acaban en `n` se ponen antes de llamar; los demás, después.
#[derive(Default)]
struct Numero {
    dado: AtomicBool,
    metida: AtomicBool,
    /// Es la de una creación: sin nada confirmado al empezar.
    creada: AtomicBool,
    bloquean: AtomicBool,
    sueltan: AtomicBool,
    /// Cuántas llamadas pueden haberla acabado, o lo han hecho.
    acaban: AtomicUsize,
    /// Bloqueada, de la forma que sea.
    algo: AtomicBool,
    /// No puede salir nada más de ella.
    todo: AtomicBool,
    confirmados: AtomicI64,
    papeles: Vec<Papel>,
}

impl Numero {
    /// Si hay una razón para que diga `Bloqueada`.
    fn causa(&self) -> bool {
        self.bloquean.load(SeqCst) || self.sueltan.load(SeqCst) || self.acaban.load(SeqCst) > 0
    }

    fn guardada(&self) -> bool {
        !self.creada.load(SeqCst) || self.confirmados.load(SeqCst) > 0
    }
}

/// Lo que se sabía de un número antes de llamar.
#[expect(
    clippy::struct_excessive_bools,
    reason = "son apuntes, y cada uno va por su cuenta"
)]
struct Antes {
    algo: bool,
    todo: bool,
    metida: bool,
    guardada: bool,
    revision: i64,
}

struct Prueba {
    semilla: u64,
    t: Arc<Sesiones>,
    numeros: Vec<Numero>,
    ultimo: AtomicI64,
    reloj: AtomicI64,
    /// Por número, si su sesión existe: desde que se hace hasta que se ha borrado entera.
    vivas: Arc<Vec<AtomicBool>>,
    datos: String,
    /// Si los borradores se sellan de verdad.
    sella: bool,
}

/// `SplitMix64`: solo para que la semilla repita las órdenes.
struct Dado(u64);

impl Dado {
    /// Uno nuevo para cada paso de cada hilo: cuántas veces se tira en uno depende de cómo salga, y no puede cambiar los siguientes.
    fn de(semilla: u64, hilo: u64, paso: u64) -> Self {
        let mut d = Self(semilla);
        for n in [hilo, paso] {
            d.0 = d.tira(u64::MAX).wrapping_add(n);
        }
        d
    }

    fn tira(&mut self, caras: u64) -> u64 {
        self.0 = self.0.wrapping_add(0x9e37_79b9_7f4a_7c15);
        let mut z = self.0;
        z = (z ^ (z >> 30)).wrapping_mul(0xbf58_476d_1ce4_e5b9);
        z = (z ^ (z >> 27)).wrapping_mul(0x94d0_49bb_1331_11eb);
        (z ^ (z >> 31)) % caras
    }

    /// Un rato corto, para que los hilos se crucen en sitios distintos.
    fn para(&mut self) {
        match self.tira(6) {
            0 => yield_now(),
            1 => (0..self.tira(400)).for_each(|_| core::hint::spin_loop()),
            // Bastante para que otro llegue a esperar el turno.
            2 if self.tira(16) == 0 => sleep(Duration::from_micros(20)),
            _ => {}
        }
    }
}

/// Un borrador con lo mismo que hay y la hora cambiada; si no se sella, [`a_mano`].
fn prepara(p: &Prueba, s: &mut Sesion, maestra: bool) -> Result<i64, Codigo> {
    let ahora = p.reloj.fetch_add(100_000, SeqCst);
    if !p.sella {
        if s.borrador.is_some() || !s.guardada {
            return Err(Codigo::CambioMientras);
        }
        return a_mano(s, maestra);
    }
    let cambio = if maestra {
        Cambio::Maestra(Maestra {
            dek: super::Secreto::new([9; 32]),
            sobre: super::Sobre::vacio(),
        })
    } else if s.disco.orden.is_empty() {
        Cambio::Guardar(entrada(&nota("a", "")))
    } else {
        Cambio::Usada(Texto::de("a".encode_utf16())?)
    };
    s.preparar(cambio, ahora, &mut 0)?.ok_or(Codigo::Interno)
}

/// El borrador, como lo deja [`Sesion::con_borrador`] y sin sellar nada: para Miri.
fn a_mano(s: &mut Sesion, termina: bool) -> Result<i64, Codigo> {
    let estado = s.disco.siguiente()?;
    let mut de_quien = Vec::new();
    apuntar(&mut de_quien, s.almacen.len(), &s.disco, DEL_DISCO)?;
    apuntar(&mut de_quien, s.almacen.len(), &estado, DEL_BORRADOR)?;
    s.ultimo += 1;
    s.borrador = Some(Borrador {
        numero: s.ultimo,
        estado,
        huella: [0; 32],
        sellado: Some(vec![7; 64]),
        termina,
        de_quien,
    });
    Ok(s.ultimo)
}

impl Prueba {
    fn nueva(semilla: u64) -> Self {
        let papeles = || (0..TOPE).map(|_| Papel::default()).collect();
        let numero = |_| Numero {
            papeles: papeles(),
            ..Numero::default()
        };
        Self {
            semilla,
            t: Arc::new(Sesiones::nueva()),
            numeros: (0..TOPE).map(numero).collect(),
            ultimo: AtomicI64::new(0),
            reloj: AtomicI64::new(1_000_000),
            vivas: Arc::new((0..TOPE).map(|_| AtomicBool::new(false)).collect()),
            datos: boveda(&[nota("a", r#","notes":"uno""#), nota("b", "")]),
            sella: !cfg!(miri) || std::env::var_os("CLAVERO_AZAR_SELLA").is_some(),
        }
    }

    fn numero(&self, id: i64) -> &Numero {
        &self.numeros[usize::try_from(id).expect("es suyo")]
    }

    fn papel(&self, id: i64, n: i64) -> &Papel {
        &self.numero(id).papeles[usize::try_from(n).expect("es suyo")]
    }

    fn antes(&self, id: i64) -> Antes {
        let u = self.numero(id);
        // La revisión de una creación no sube con su primera confirmación.
        let confirmados = u.confirmados.load(SeqCst) - i64::from(u.creada.load(SeqCst));
        Antes {
            algo: u.algo.load(SeqCst),
            todo: u.todo.load(SeqCst),
            metida: u.metida.load(SeqCst),
            guardada: u.guardada(),
            revision: PASO * id + confirmados.max(0),
        }
    }

    /// Lo que se exige dentro de cualquier turno: no estaba bloqueada, es la suya, con su clave, y no se ha perdido nada confirmado.
    fn es_suya(&self, id: i64, antes: &Antes, s: &Sesion) {
        exige!(self, !antes.todo, "{id}: alguien entra tras bloquear");
        let r = s.revision();
        exige!(self, r / PASO == id, "{id} recibe la de {}", r / PASO);
        exige!(
            self,
            r >= antes.revision,
            "{id}: ha vuelto a la revisión {r}"
        );
        exige!(self, *s.dek.exponer() == DEK, "{id}: la clave, a cero");
    }

    /// Lo que se exige de cualquier resultado que pide un turno.
    fn sale<R>(&self, que: &str, id: i64, antes: &Antes, dentro: bool, r: &Result<R, Codigo>) {
        let u = self.numero(id);
        match r {
            Ok(_) => {
                exige!(self, !antes.todo, "{que} de {id} sale tras bloquear");
                exige!(self, !dentro, "{que} de {id} sale, bloqueada a mitad");
            }
            Err(Codigo::Bloqueada) => exige!(self, u.causa(), "{que}: {id} no se ha bloqueado"),
            Err(Codigo::ArgumentoInvalido) => {
                exige!(self, !antes.metida, "{que}: {id} ya tenía su sesión");
            }
            Err(e) => panic!("semilla {}: {que} de {id} da {e:?}", self.semilla),
        }
    }

    /// Los sitios de la tabla, en cualquier momento.
    fn mira(&self) {
        let t = self.t.tomar();
        for s in &t.sitios {
            let clave = s.sesion.first().map(|s| *s.dek.exponer());
            if s.id == 0 {
                let libre = s.marca == Marca::Libre && clave.is_none() && !s.en_uso;
                let marcas = s.pendiente || s.tuvo || s.soltado || s.entregado != 0;
                exige!(self, libre && !marcas, "un sitio libre no lo está");
                continue;
            }
            let id = s.id;
            exige!(self, !s.en_uso || clave.is_none(), "{id}: dos la tienen");
            // El guardado en curso ya ha dado sus bytes: la clave ha caído con él.
            let guardada = s.marca == Marca::Cerrando && s.pendiente;
            exige!(
                self,
                !guardada || clave.is_none(),
                "{id}: sigue tras entregar"
            );
            exige!(
                self,
                !s.soltado || s.en_uso,
                "{id}: soltada y ocupa el sitio"
            );
            if s.en_uso {
                continue;
            }
            let fuera = s.marca == Marca::Bloqueada || self.numero(id).todo.load(SeqCst);
            match clave {
                Some(c) if fuera => exige!(self, c == [0; 32], "{id}: bloqueada y con su clave"),
                Some(c) => exige!(self, c == DEK && s.tuvo, "{id}: abierta y sin clave"),
                None => {}
            }
        }
    }

    fn viva(&self, id: i64) -> bool {
        self.vivas[usize::try_from(id).expect("es suyo")].load(SeqCst)
    }

    fn esta(&self, id: i64) -> bool {
        self.t.tomar().busca(id).is_ok()
    }

    /// La sesión que se va a meter en `id`. Al soltarse toma el cerrojo, y nada más: si quien la borra lo tiene, se queda parada. No llama
    /// a `bloquear`, que con lo entregado por confirmar subiría la marca de `Cerrando` a `Bloqueada`.
    fn sesion(&self, id: i64, creada: bool) -> Sesion {
        let mut s = if creada {
            let mut s = Sesion::nueva(&Zeroizing::new(DEK), Vec::new(), None);
            let estado = Estado::nuevo(Vec::new(), Organizacion::vacia());
            if self.sella {
                let n = s.con_borrador(|| Ok(()), |_, _| Ok(Some(Nuevo::con(estado))));
                assert_eq!(n, Ok(Some(1)));
            } else {
                a_mano(&mut s, false).expect("se prepara");
            }
            s.borrador.as_mut().expect("hay").estado.revision = PASO * id;
            s
        } else {
            abierta(&self.datos)
        };
        s.disco.revision = PASO * id;
        let i = usize::try_from(id).expect("es suyo");
        self.vivas[i].store(true, SeqCst);
        let (t, vivas) = (Arc::clone(&self.t), Arc::clone(&self.vivas));
        s.al_soltar.0 = Some(Box::new(move || {
            drop(t.tomar());
            vivas[i].store(false, SeqCst);
        }));
        s
    }

    fn abrir(&self, d: &mut Dado) {
        let id = match self.t.reservar_numero() {
            Ok(id) => id,
            Err(e) => {
                exige!(self, e == Codigo::ArgumentoInvalido, "reservar da {e:?}");
                return;
            }
        };
        let u = self.numero(id);
        let creada = d.tira(3) == 0;
        // Antes de darlo: desde entonces, otro hilo puede elegirlo.
        u.creada.fetch_or(creada, SeqCst);
        u.papeles[1].preparado.fetch_or(creada, SeqCst);
        exige!(self, !u.dado.swap(true, SeqCst), "{id}, dado dos veces");
        self.ultimo.fetch_max(id, SeqCst);
        d.para();
        let s = self.sesion(id, creada);
        d.para();
        let todo = u.todo.load(SeqCst);
        match self.t.meter(id, s) {
            Ok(()) => {
                exige!(self, !todo, "{id} entra tras bloquear");
                u.metida.store(true, SeqCst);
            }
            Err(e) => {
                exige!(self, e == Codigo::Bloqueada && u.causa(), "meter da {e:?}");
                // Como hará Kotlin: de un número que no ha tenido sesión solo responde quien lo reservó.
                self.soltar(id);
                return;
            }
        }
        if d.tira(8) == 0 {
            let r = self.t.meter(id, abierta(&self.datos));
            exige!(self, r.is_err(), "{id} admite dos sesiones");
        }
    }

    /// Prepara un cambio y, si `entrega`, da sus bytes con el mismo turno. Si `falla`, da un error después.
    fn cambiar(&self, d: &mut Dado, id: i64, entrega: bool, maestra: bool, falla: bool) {
        let (u, antes) = (self.numero(id), self.antes(id));
        let (numero, dentro) = (Cell::new(0), Cell::new(false));
        let r = self.t.con_y_termina(id, |s| {
            self.es_suya(id, &antes, s);
            let n = prepara(self, s, maestra)?;
            let hay = u.papeles.iter().any(Papel::pendiente);
            exige!(self, !hay, "{id} prepara con otro a medio escribir");
            let b = self.papel(id, n);
            b.maestra.store(maestra, SeqCst);
            numero.set(n);
            if falla {
                b.descartan.store(true, SeqCst);
            }
            d.para();
            let bytes = if entrega {
                b.entregado.store(true, SeqCst);
                Some(s.entregar(n)?)
            } else {
                None
            };
            d.para();
            dentro.set(u.todo.load(SeqCst));
            if falla {
                return Err(Codigo::SinMemoria);
            }
            Ok(bytes)
        });
        let n = numero.get();
        if falla && n != 0 {
            exige!(self, r.is_err(), "{id}: ha fallado y sale bien");
            self.papel(id, n).descartado.store(true, SeqCst);
        }
        match r {
            Err(Codigo::CambioMientras) => {}
            Err(Codigo::SinMemoria) if falla => {
                exige!(self, !dentro.get(), "{id}: bloqueada a mitad y no lo dice");
            }
            r => {
                self.sale("cambiar", id, &antes, dentro.get(), &r);
                let Ok(bytes) = r else {
                    return;
                };
                self.papel(id, n).preparado.store(true, SeqCst);
                if bytes.is_some() {
                    self.ha_entregado(id, n, &antes);
                    if d.tira(2) == 0 {
                        self.confirmar(id, n);
                    }
                }
            }
        }
    }

    fn ha_entregado(&self, id: i64, n: i64, antes: &Antes) {
        let ya = self.papel(id, n).en_kotlin.swap(true, SeqCst);
        exige!(self, !ya, "{id}: el {n}, entregado dos veces");
        self.mira();
        if antes.algo {
            // Era el guardado en curso: la clave cae con él.
            let t = self.t.tomar();
            let queda = t.busca(id).is_ok_and(|i| !t.sitios[i].sesion.is_empty());
            drop(t);
            exige!(self, !queda, "{id}: sigue tras entregar");
            self.numero(id).todo.store(true, SeqCst);
        }
    }

    /// Entrega lo que preparó otra llamada. Si `falla`, da un error después.
    fn entregar(&self, d: &mut Dado, id: i64, falla: bool) {
        let (u, antes) = (self.numero(id), self.antes(id));
        let (numero, dentro, acaba) = (Cell::new(0), Cell::new(false), Cell::new(false));
        let ha_entrado = Cell::new(false);
        let r = self.t.con_y_termina(id, |s| {
            self.es_suya(id, &antes, s);
            ha_entrado.set(true);
            let n = s.borrador();
            if s.borrador.as_ref().is_some_and(|b| b.sellado.is_some()) {
                numero.set(n);
                let b = self.papel(id, n);
                b.entregado.store(true, SeqCst);
                if falla {
                    acaba.set(!s.guardada);
                    b.descartan.store(true, SeqCst);
                    u.acaban.fetch_add(usize::from(!s.guardada), SeqCst);
                }
            }
            let bytes = s.entregar(n)?;
            d.para();
            dentro.set(u.todo.load(SeqCst));
            if falla {
                return Err(Codigo::SinMemoria);
            }
            Ok(bytes)
        });
        let n = numero.get();
        if n == 0 {
            exige!(self, r.is_err(), "{id}: entrega dos veces");
            // Dentro, no había nada que entregar o ya se había entregado; si no ha entrado, tiene que haber otra razón.
            let nada = matches!(r, Err(Codigo::CambioMientras | Codigo::ArgumentoInvalido));
            if !(nada && ha_entrado.get()) {
                self.sale("entregar", id, &antes, dentro.get(), &r);
            }
            return;
        }
        if falla {
            exige!(self, r.is_err(), "{id}: ha fallado y sale bien");
            self.papel(id, n).descartado.store(true, SeqCst);
            u.todo.fetch_or(acaba.get(), SeqCst);
        }
        if falla && r == Err(Codigo::SinMemoria) {
            exige!(self, !dentro.get(), "{id}: bloqueada a mitad y no lo dice");
            return;
        }
        self.sale("entregar", id, &antes, dentro.get(), &r);
        if r.is_ok() {
            self.ha_entregado(id, n, &antes);
        }
    }

    fn confirmar(&self, id: i64, n: i64) {
        let (u, b, antes) = (self.numero(id), self.papel(id, n), self.antes(id));
        let (en_kotlin, descartado) = (b.en_kotlin.load(SeqCst), b.descartado.load(SeqCst));
        b.confirman.fetch_add(1, SeqCst);
        b.con_bytes.fetch_or(en_kotlin, SeqCst);
        // Si aún no se sabe de quién es ese número, puede acabar siendo el de otra maestra. En este orden: `maestra` se
        // apunta antes que `preparado`.
        let acaba = !b.preparado.load(SeqCst) || b.maestra.load(SeqCst);
        u.acaban.fetch_add(usize::from(acaba), SeqCst);
        let r = self.t.confirmar(id, n);
        if acaba && !(r.is_ok() && b.maestra.load(SeqCst)) {
            // No la ha acabado: deja de ser una razón.
            u.acaban.fetch_sub(1, SeqCst);
        }
        if r.is_ok() {
            exige!(
                self,
                b.entregado.load(SeqCst),
                "{id}: confirma el {n}, sin dar"
            );
            exige!(self, !descartado, "{id}: confirma el {n}, descartado");
            if !b.confirmado.swap(true, SeqCst) {
                u.confirmados.fetch_add(1, SeqCst);
            }
            u.todo.fetch_or(b.maestra.load(SeqCst), SeqCst);
            return;
        }
        if en_kotlin {
            // Lo entregado se confirma, salvo que se descarte, se suelte o ya se haya confirmado.
            let otra = b.confirman.load(SeqCst) > 1;
            let excusa = otra || b.descartan.load(SeqCst) || u.sueltan.load(SeqCst);
            exige!(self, excusa, "{id}: el {n}, entregado, da {r:?}");
        }
        match r {
            Err(Codigo::CambioMientras) => {
                let no = antes.algo || antes.todo;
                exige!(
                    self,
                    !no,
                    "{id}: confirmar el {n}, bloqueada, dice que ha cambiado"
                );
            }
            Err(Codigo::ArgumentoInvalido) => {
                exige!(self, !antes.metida || !en_kotlin, "{id}: el {n}, sin dar");
            }
            r => self.sale("confirmar", id, &antes, false, &r),
        }
    }

    fn descartar(&self, id: i64, n: i64) {
        let (u, b) = (self.numero(id), self.papel(id, n));
        let habia = b.preparado.load(SeqCst) && u.metida.load(SeqCst);
        // Ya confirmado, descartarlo no la acaba.
        let crea = n == 1 && u.creada.load(SeqCst) && !b.confirmado.load(SeqCst);
        b.descartan.store(true, SeqCst);
        u.acaban.fetch_add(usize::from(crea), SeqCst);
        self.t.descartar(id, n);
        if habia {
            b.descartado.store(true, SeqCst);
            // Descartar lo que se creaba la acaba, si nadie lo ha confirmado antes.
            let acabada = crea && b.confirman.load(SeqCst) == 0;
            u.todo.fetch_or(acabada, SeqCst);
        }
    }

    fn bloquear(&self, id: i64, guardando: bool) {
        let u = self.numero(id);
        u.bloquean.store(true, SeqCst);
        // Con los bytes ya en Kotlin, el guardado no necesita la sesión: se bloquea del todo.
        let escribe = u.papeles.iter().find(|b| guardando && b.pendiente());
        self.t.bloquear(id, guardando);
        u.algo.store(true, SeqCst);
        if !guardando || escribe.is_some_and(Papel::pendiente) {
            u.todo.store(true, SeqCst);
        }
    }

    fn soltar(&self, id: i64) {
        let u = self.numero(id);
        let metida = u.metida.load(SeqCst);
        u.sueltan.store(true, SeqCst);
        self.t.soltar(id);
        exige!(self, !self.esta(id), "{id} sigue tras soltarla");
        exige!(self, !metida || !self.viva(id), "{id}: soltada sin borrar");
        u.algo.store(true, SeqCst);
        u.todo.store(true, SeqCst);
    }

    /// Suelta `otra` desde dentro del turno de `id`, que puede ser la misma.
    fn soltar_dentro(&self, id: i64, otra: i64) {
        let (u, antes, ha_entrado) = (self.numero(otra), self.antes(id), Cell::new(false));
        let r = self.t.con(id, |s| {
            self.es_suya(id, &antes, s);
            ha_entrado.set(true);
            u.sueltan.store(true, SeqCst);
            self.t.soltar(otra);
            u.algo.store(true, SeqCst);
            u.todo.store(true, SeqCst);
            Ok(())
        });
        self.sale(
            "soltar dentro",
            id,
            &antes,
            ha_entrado.get() && id == otra,
            &r,
        );
        if ha_entrado.get() && id == otra {
            exige!(self, !self.esta(id), "{id} sigue tras soltarse a sí misma");
        }
    }

    fn panico(&self, d: &mut Dado, id: i64) {
        let (u, antes, ha_entrado) = (self.numero(id), self.antes(id), Cell::new(false));
        let r = catch_unwind(AssertUnwindSafe(|| {
            self.t.con_y_termina(id, |s| -> Result<(), Codigo> {
                self.es_suya(id, &antes, s);
                ha_entrado.set(true);
                u.acaban.fetch_add(1, SeqCst);
                if d.tira(2) == 0
                    && let Ok(n) = prepara(self, s, false)
                {
                    self.papel(id, n).descartan.store(true, SeqCst);
                    let _ = s.entregar(n);
                }
                d.para();
                resume_unwind(Box::new(()))
            })
        }));
        exige!(
            self,
            r.is_err() == ha_entrado.get(),
            "{id}: el panic no sale"
        );
        match r {
            Err(_) => u.todo.store(true, SeqCst),
            Ok(r) => self.sale("panic", id, &antes, false, &r),
        }
    }

    fn leer(&self, d: &mut Dado, id: i64) {
        let (u, antes) = (self.numero(id), self.antes(id));
        let dentro = Cell::new(false);
        let adjuntos = d.tira(3) == 0;
        let bloquea = d.tira(6);
        let no = antes.algo && (!adjuntos || antes.guardada);
        let lee = |s: &Sesion| {
            exige!(self, !no, "{id}: se lee tras bloquear");
            self.es_suya(id, &antes, s);
            d.para();
            if bloquea < 2 {
                self.bloquear(id, bloquea == 0);
            }
            // Los de una creación sin confirmar salen también con el guardado en curso.
            dentro.set(u.todo.load(SeqCst) || (u.algo.load(SeqCst) && (!adjuntos || s.guardada)));
            Ok(())
        };
        let r = if adjuntos {
            self.t.con_adjuntos(id, lee)
        } else {
            self.t.con(id, lee)
        };
        self.sale("leer", id, &antes, dentro.get() || no, &r);
    }

    fn sigue(&self, id: i64) {
        let (u, antes) = (self.numero(id), self.antes(id));
        match self.t.sigue(id) {
            Ok(()) => exige!(self, !antes.algo && !antes.todo, "{id}: sigue, bloqueada"),
            Err(e) => exige!(self, e == Codigo::Bloqueada && u.causa(), "sigue: {e:?}"),
        }
    }

    /// Un número, casi siempre de los últimos.
    fn uno(&self, d: &mut Dado) -> Option<i64> {
        let ultimo = self.ultimo.load(SeqCst);
        let atras = if d.tira(8) == 0 { 8 } else { 2 };
        let id = ultimo - i64::try_from(d.tira(atras)).expect("cabe");
        (id > 0 && self.numero(id).dado.load(SeqCst)).then_some(id)
    }

    /// Un borrador de `id`: casi siempre, el que se está escribiendo.
    fn papel_de(&self, d: &mut Dado, id: i64) -> i64 {
        let papeles = &self.numero(id).papeles;
        let i = match d.tira(8) {
            0 => usize::try_from(d.tira(6)).ok(),
            1 => papeles.iter().rposition(|b| b.preparado.load(SeqCst)),
            _ => papeles.iter().position(Papel::pendiente),
        };
        i64::try_from(i.unwrap_or(1)).expect("cabe")
    }

    fn ordenar(&self, d: &mut Dado) {
        let orden = d.tira(32);
        let Some(id) = self.uno(d) else {
            return self.abrir(d);
        };
        match orden {
            0..=4 => self.abrir(d),
            5..=9 => self.cambiar(d, id, true, false, false),
            10 => self.cambiar(d, id, false, false, false),
            11 => self.cambiar(d, id, true, true, false),
            12 => self.cambiar(d, id, false, false, true),
            13 => self.cambiar(d, id, true, false, true),
            14 | 15 => self.entregar(d, id, false),
            16 => self.entregar(d, id, true),
            17..=19 => self.confirmar(id, self.papel_de(d, id)),
            20 | 21 => self.descartar(id, self.papel_de(d, id)),
            22 => self.bloquear(id, true),
            23 => self.bloquear(id, false),
            24 => self.soltar(id),
            25 => self.soltar_dentro(id, id),
            26 => self.soltar_dentro(id, self.uno(d).unwrap_or(id)),
            27 => self.panico(d, id),
            28 | 29 => self.leer(d, id),
            30 => self.sigue(id),
            _ => self.mira(),
        }
    }

    /// Todo lo entregado que no se ha descartado ni soltado está confirmado o se confirma ahora, siga o no su número en la tabla.
    fn todo_confirmado(&self) {
        for id in 1..=self.ultimo.load(SeqCst) {
            let u = self.numero(id);
            if u.sueltan.load(SeqCst) {
                continue;
            }
            for (n, b) in (0..).zip(&u.papeles) {
                if b.sin_confirmar() && !b.con_bytes.load(SeqCst) {
                    self.confirmar(id, n);
                }
                exige!(self, !b.sin_confirmar(), "{id}: el {n} se ha perdido");
            }
        }
    }

    /// Con los hilos ya parados: nada se ha quedado a medias, y la tabla se vacía.
    fn acaba(&self, d: &mut Dado) {
        self.mira();
        self.todo_confirmado();
        let ids = || (1..=self.ultimo.load(SeqCst)).filter(|id| self.esta(*id));
        for id in ids() {
            let u = self.numero(id);
            exige!(
                self,
                !u.sueltan.load(SeqCst),
                "{id}: soltada, y sigue en su sitio"
            );
            for (n, b) in (0..).zip(&u.papeles) {
                if b.preparado.load(SeqCst) && !b.descartado.load(SeqCst) {
                    self.descartar(id, n);
                }
            }
            let abierta = {
                let t = self.t.tomar();
                let i = t.busca(id).expect("está");
                t.sitios[i].marca == Marca::Libre
            };
            if abierta {
                // Si no se puede guardar, alguna llamada ha dejado un borrador que nadie conoce.
                let r = self.t.con_y_termina(id, |s| {
                    let n = prepara(self, s, false)?;
                    s.entregar(n)?;
                    Ok(n)
                });
                exige!(self, r.is_ok(), "{id}: ya no se puede guardar, {r:?}");
                exige!(
                    self,
                    self.t.confirmar(id, r.unwrap_or(0)).is_ok(),
                    "{id}: ni confirmar"
                );
            }
        }
        if d.tira(2) == 0 {
            // Bloqueadas, y sin nada por confirmar: las suelta quien abre otra, sin que nadie llame a `soltar`.
            for id in ids() {
                self.bloquear(id, false);
            }
            self.mira();
            let nuevos = [0; 2].map(|_| self.t.reservar_numero());
            for r in nuevos {
                exige!(self, r.is_ok(), "no queda sitio: {r:?}");
                self.t.soltar(r.unwrap_or(0));
            }
        } else {
            for id in ids() {
                self.soltar(id);
            }
        }
        self.mira();
        let t = self.t.tomar();
        let vacia = t.sitios.iter().all(|s| s.id == 0);
        drop(t);
        exige!(self, vacia, "la tabla no ha quedado vacía");
        for id in 1..=self.ultimo.load(SeqCst) {
            exige!(self, !self.viva(id), "{id}: su sesión no se ha soltado");
        }
    }
}

/// Lo que hace `f` en este hilo, y cuánto cambia con ello [`sin_borrar`], que es de cada hilo.
fn midiendo(f: impl FnOnce()) -> usize {
    let habia = sin_borrar();
    f();
    sin_borrar().wrapping_sub(habia)
}

fn una_vuelta(semilla: u64) {
    let p = Prueba::nueva(semilla);
    let salida = Barrier::new(HILOS);
    let hilos = scope(|h| {
        let hilos = [0, 1, 2, 3].map(|i| {
            let (p, salida) = (&p, &salida);
            h.spawn(move || {
                salida.wait();
                midiendo(|| {
                    for paso in 0..ORDENES {
                        let mut d = Dado::de(semilla, i, paso as u64);
                        p.ordenar(&mut d);
                        d.para();
                    }
                })
            })
        });
        hilos.map(ScopedJoinHandle::join)
    });
    let mut suma = 0usize;
    for r in hilos {
        match r {
            Ok(n) => suma = suma.wrapping_add(n),
            Err(e) => resume_unwind(e),
        }
    }
    suma = suma.wrapping_add(midiendo(|| {
        p.acaba(&mut Dado::de(semilla, HILOS as u64, 0));
    }));
    // Entre todos los hilos, lo reservado se ha soltado, y a cero.
    let queda = suma.cast_signed();
    exige!(p, queda == 0, "quedan {queda} bytes sin borrar");
}

fn del_entorno(nombre: &str) -> Option<u64> {
    std::env::var(nombre)
        .ok()
        .map(|v| v.parse().expect("un número"))
}

#[test]
fn cuatro_hilos_al_azar() {
    let primera = del_entorno("CLAVERO_AZAR_SEMILLA").unwrap_or(0);
    let segundos = del_entorno("CLAVERO_AZAR_SEGUNDOS").map(Duration::from_secs);
    let vueltas = if cfg!(miri) { 1 } else { 300 };
    let plazo = Duration::from_secs(if cfg!(miri) { 3600 } else { 60 });
    let empieza = Instant::now();
    let mut semilla = primera;
    while segundos.map_or(semilla - primera < vueltas, |s| empieza.elapsed() < s) {
        let (avisa, espera) = channel();
        let hilo = spawn(move || {
            una_vuelta(semilla);
            let _ = avisa.send(());
        });
        match espera.recv_timeout(plazo) {
            Ok(()) => {}
            Err(RecvTimeoutError::Timeout) => panic!("semilla {semilla}: se ha quedado parada"),
            Err(RecvTimeoutError::Disconnected) => panic!("semilla {semilla}: ha fallado"),
        }
        hilo.join().expect("ha acabado");
        semilla += 1;
    }
    if segundos.is_some() {
        // Para el registro de una pasada larga, que nunca es la de la CI.
        let van = semilla - primera;
        let carpeta = concat!(env!("CARGO_MANIFEST_DIR"), "/target");
        std::fs::create_dir_all(carpeta).expect("se crea");
        std::fs::write(
            format!("{carpeta}/al-azar.txt"),
            format!(
                "{van} vueltas desde la {primera}, {:?}\n",
                empieza.elapsed()
            ),
        )
        .expect("se escribe");
    }
}

fn marca(t: &Sesiones, id: i64) -> Option<Marca> {
    let t = t.tomar();
    t.busca(id).ok().map(|i| t.sitios[i].marca)
}

/// Tras bloquear con un guardado en curso, la sesión sigue en su sitio, y una lectura ni siquiera empieza: no basta con que su resultado
/// no salga.
#[test]
fn bloqueada_no_se_lee_ni_para_nada() {
    let t = Sesiones::nueva();
    let id = t.reservar_numero().expect("hay sitio");
    t.meter(id, abierta(&boveda(&[nota("a", "")])))
        .expect("entra");
    t.bloquear(id, true);
    let ha_leido = Cell::new(false);
    let lee = |_: &Sesion| {
        ha_leido.set(true);
        Ok(())
    };
    assert_eq!(t.con(id, lee), Err(Codigo::Bloqueada));
    assert_eq!(t.con_adjuntos(id, lee), Err(Codigo::Bloqueada));
    assert!(!ha_leido.get());
}

/// La sesión que no entra porque se ha bloqueado mientras se abría se borra sin el cerrojo: `bloquear` corre en el hilo principal, y son
/// hasta 24 MiB.
#[test]
fn la_que_no_entra_se_borra_sin_el_cerrojo() {
    let t = Arc::new(Sesiones::nueva());
    for soltada in [false, true] {
        let id = t.reservar_numero().expect("hay sitio");
        if soltada {
            t.soltar(id);
        } else {
            t.bloquear(id, false);
        }
        let libre = Arc::new(AtomicBool::new(false));
        let mut s = abierta(&boveda(&[nota("a", "")]));
        let (en, apunta) = (Arc::clone(&t), Arc::clone(&libre));
        s.al_soltar.0 = Some(Box::new(move || {
            apunta.store(en.sitios.try_lock().is_ok(), SeqCst);
        }));
        assert_eq!(t.meter(id, s), Err(Codigo::Bloqueada));
        assert!(libre.load(SeqCst), "con el cerrojo tomado");
    }
}

/// Si el bloqueo llega mientras se confirma o se descarta, la sesión no vuelve a su sitio con la clave: la borra quien tenía el turno.
#[test]
#[cfg_attr(miri, ignore = "tardaría demasiado")]
fn bloquear_a_mitad_de_confirmar_y_de_descartar() {
    sin_bloqueo(|| {
        let notas = format!(r#","notes":"{}""#, "x".repeat(50_000));
        let grande: Vec<_> = (0..100).map(|i| nota(&format!("e{i}"), &notas)).collect();
        // Confirmar borra lo que había, y descartar, lo que iba a haber: con 100 entradas grandes, da tiempo a bloquear a mitad.
        let (grande, vacia) = (boveda(&grande), boveda(&[]));
        for (confirma, hay, nueva) in [(true, &grande, &vacia), (false, &vacia, &grande)] {
            let a_mitad = (0..100).any(|_| {
                let t = Sesiones::nueva();
                let id = t.reservar_numero().expect("hay sitio");
                t.meter(id, abierta(hay)).expect("entra");
                let datos = leer_datos(nueva.as_bytes(), VERSION).expect("se lee");
                let n = t.con_y_termina(id, |s| {
                    let cambio = Cambio::Reemplazar { datos, revision: 5 };
                    let n = s.preparar(cambio, 9, &mut 0)?.ok_or(Codigo::Interno)?;
                    s.entregar(n)?;
                    Ok(n)
                });
                let n = n.expect("se prepara");
                let en_uso = || t.tomar().sitios.iter().any(|s| s.id == id && s.en_uso);
                let a_mitad = scope(|h| {
                    let acaba = h.spawn(|| {
                        if confirma {
                            assert_eq!(t.confirmar(id, n), Ok(()));
                        } else {
                            t.descartar(id, n);
                        }
                    });
                    while !en_uso() && !acaba.is_finished() {
                        core::hint::spin_loop();
                    }
                    t.bloquear(id, false);
                    en_uso()
                });
                let sitios = t.tomar();
                let sitio = sitios.sitios.iter().find(|s| s.id == id).expect("está");
                let clave = sitio.sesion.first().map(|s| *s.dek.exponer());
                assert_eq!(sitio.marca, Marca::Bloqueada);
                assert!(clave.is_none_or(|c| c == [0; 32]), "sigue con su clave");
                a_mitad
            });
            assert!(a_mitad, "nunca ha llegado a mitad");
        }
    });
}

/// Abrir otra no quita de su sitio a una bloqueada que alguien aún tiene: al terminar escribiría en el sitio de la nueva.
#[test]
fn reservar_no_quita_la_que_esta_en_uso() {
    let t = Sesiones::nueva();
    let id = t.reservar_numero().expect("hay sitio");
    t.meter(id, abierta(&boveda(&[nota("a", "")])))
        .expect("entra");
    let otra = Cell::new(0);
    let r = t.con(id, |_| {
        t.bloquear(id, false);
        otra.set(t.reservar_numero()?);
        assert!(t.tomar().busca(id).is_ok(), "sigue siendo suyo");
        Ok(())
    });
    assert_eq!(r, Err(Codigo::Bloqueada));
    let s = abierta(&boveda(&[nota("b", "")]));
    assert_eq!(t.meter(otra.get(), s), Ok(()), "la nueva entra en el suyo");
    assert_eq!(t.con(otra.get(), |_| Ok(())), Ok(()));
}

/// Se confirma lo entregado mientras otro hilo lee, y el bloqueo llega durante la espera: va bien, porque ya está en el disco.
#[test]
fn bloquear_mientras_confirmar_espera_el_turno() {
    sin_bloqueo(|| {
        let t = Sesiones::nueva();
        let id = t.reservar_numero().expect("hay sitio");
        t.meter(id, abierta(&boveda(&[nota("a", "")])))
            .expect("entra");
        let n = t.con_y_termina(id, |s| {
            let id = Texto::de("a".encode_utf16())?;
            let n = s.preparar(Cambio::Usada(id), 100_000, &mut 0)?;
            let n = n.ok_or(Codigo::Interno)?;
            s.entregar(n)?;
            Ok(n)
        });
        let n = n.expect("se prepara");
        let (dentro, ya) = channel();
        let (sal, puede) = channel::<()>();
        scope(|h| {
            let en = &t;
            let lee = h.spawn(move || {
                en.con(id, |_| {
                    dentro.send(()).expect("espera");
                    puede.recv().expect("avisa");
                    Ok(())
                })
            });
            ya.recv().expect("entra");
            let (llama, llamado) = channel();
            let confirma = h.spawn(move || {
                llama.send(()).expect("espera");
                en.confirmar(id, n)
            });
            // Desde que va a llamar, para que llegue a esperar el turno. Si no llega, sale igual, y este test no prueba nada.
            llamado.recv().expect("va a llamar");
            sleep(Duration::from_millis(100));
            // Con algo por confirmar, las dos formas de bloquear son la misma.
            t.bloquear(id, true);
            sal.send(()).expect("sale");
            assert_eq!(lee.join().expect("acaba"), Err(Codigo::Bloqueada));
            assert_eq!(confirma.join().expect("acaba"), Ok(()));
        });
    });
}

/// Al volver `soltar`, la sesión ya se ha borrado entera, también si la borra otro hilo al terminar su turno y tarda.
#[test]
fn soltar_vuelve_con_todo_borrado() {
    sin_bloqueo(|| {
        let t = Sesiones::nueva();
        let id = t.reservar_numero().expect("hay sitio");
        let borrada = Arc::new(AtomicBool::new(false));
        let mut s = abierta(&boveda(&[nota("a", "")]));
        let apunta = Arc::clone(&borrada);
        s.al_soltar.0 = Some(Box::new(move || {
            sleep(Duration::from_millis(100));
            apunta.store(true, SeqCst);
        }));
        t.meter(id, s).expect("entra");
        let (dentro, ya) = channel();
        let (sal, puede) = channel::<()>();
        scope(|h| {
            let en = &t;
            let lee = h.spawn(move || {
                en.con(id, |_| {
                    dentro.send(()).expect("espera");
                    puede.recv().expect("avisa");
                    Ok(())
                })
            });
            ya.recv().expect("entra");
            let suelta = h.spawn(|| {
                t.soltar(id);
                borrada.load(SeqCst)
            });
            // `soltar` pone la marca y se queda esperando sin dejar el cerrojo entre medias.
            while marca(&t, id) != Some(Marca::Bloqueada) {
                yield_now();
            }
            sal.send(()).expect("sale");
            assert!(suelta.join().expect("acaba"), "ha vuelto antes");
            assert_eq!(lee.join().expect("acaba"), Err(Codigo::Bloqueada));
        });
    });
}

/// Descartar desde dentro de un turno, el suyo o el de la otra, no hace nada: ni espera, ni toca lo que se está escribiendo.
#[test]
fn descartar_dentro_de_un_turno_no_hace_nada() {
    sin_bloqueo(|| {
        let t = Sesiones::nueva();
        let [id, otra] = [0; 2].map(|_| {
            let id = t.reservar_numero().expect("hay sitio");
            t.meter(id, abierta(&boveda(&[nota("a", "")])))
                .expect("entra");
            id
        });
        let n = t.con_y_termina(id, |s| {
            let id = Texto::de("a".encode_utf16())?;
            let n = s.preparar(Cambio::Usada(id), 100_000, &mut 0)?;
            let n = n.ok_or(Codigo::Interno)?;
            s.entregar(n)?;
            Ok(n)
        });
        let n = n.expect("se prepara");
        for dentro in [otra, id] {
            let r = t.con(dentro, |_| {
                t.descartar(id, n);
                Ok(())
            });
            assert_eq!(r, Ok(()));
            // Se mira en cada vuelta: si lo hiciera, en la primera lo descartaría, y en la segunda se esperaría a sí mismo.
            let hay = t.con_y_termina(id, |s| Ok(s.borrador()));
            assert_eq!(hay, Ok(n), "lo ha descartado");
        }
        assert_eq!(t.confirmar(id, n), Ok(()));
    });
}

/// El 0 es «no hay borrador»: confirmarlo no vale, tampoco en una bloqueada que no ha entregado nada.
#[test]
fn confirmar_el_cero_no_vale() {
    for (guardando, espera) in [
        (None, Codigo::CambioMientras),
        (Some(true), Codigo::Bloqueada),
        (Some(false), Codigo::Bloqueada),
    ] {
        let t = Sesiones::nueva();
        let id = t.reservar_numero().expect("hay sitio");
        t.meter(id, abierta(&boveda(&[nota("a", "")])))
            .expect("entra");
        if let Some(g) = guardando {
            t.bloquear(id, g);
        }
        assert_eq!(t.confirmar(id, 0), Err(espera), "{guardando:?}");
    }
}
