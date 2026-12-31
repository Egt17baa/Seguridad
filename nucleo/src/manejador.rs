// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Los manejadores: lo que sigue vivo en Rust entre dos llamadas de Kotlin, con su clave dentro.
//!
//! Solo para los flujos y las identidades de la parte 2 (DD-7, R16-8). Kotlin tiene un número, nunca un puntero: uno
//! viejo o inventado es [`Codigo::ArgumentoInvalido`], sin leer memoria soltada.
//!
//! # Los turnos
//!
//! Cada elemento lo usa un hilo cada vez, y dos elementos distintos, a la vez sin estorbarse. El turno es la marca
//! `en_uso` de su sitio, bajo el único cerrojo de la [`Tabla`], y no un cerrojo por elemento: así buscar un número,
//! tomar su turno y ver que se está soltando es un solo paso, y no hay un orden de cerrojos que respetar. Con el cerrojo
//! tomado no corre nunca código de quien usa la tabla, ni el `Drop` de un elemento.
//!
//! Un hilo tiene como mucho un turno, de cualquier tabla y también de una bóveda ([`Dentro`]): un `con` dentro de otro
//! es [`Codigo::Interno`] en vez de un bloqueo mutuo. Quien necesite dos elementos (un resumen y una identidad) saca del
//! primero lo que haga falta, termina ese `con` y entra en el segundo.

use core::cell::Cell;
use core::mem::take;
use std::sync::{Condvar, Mutex, MutexGuard, PoisonError};

use crate::error::Codigo;
use crate::prim::reservar;

/// Los elementos que puede haber a la vez en una [`Tabla`].
pub(crate) const MAXIMO: usize = 64;

thread_local! {
    /// Si este hilo tiene un turno, de la tabla que sea.
    static DENTRO: Cell<bool> = const { Cell::new(false) };
}

/// La marca de que este hilo tiene un turno: una sola para estas tablas y la de las bóvedas ([`crate::boveda::sesion`]), porque dos hilos
/// que anidaran los dos en órdenes contrarios se esperarían para siempre. Se quita al soltarse, también con un error o un *panic*.
pub(crate) struct Dentro(());

impl Dentro {
    /// Marca el hilo; si ya lo estaba, [`Codigo::Interno`].
    pub(crate) fn entrar() -> Result<Self, Codigo> {
        if DENTRO.replace(true) {
            Err(Codigo::Interno)
        } else {
            Ok(Self(()))
        }
    }

    /// Si este hilo ya tiene un turno: no puede esperar otro.
    pub(crate) fn hay() -> bool {
        DENTRO.get()
    }
}

impl Drop for Dentro {
    fn drop(&mut self) {
        DENTRO.set(false);
    }
}

/// Un sitio de la tabla. Libre: `id` 0, sin elemento y las dos marcas quitadas.
struct Sitio<T> {
    id: i64,
    /// Uno, o ninguno mientras está en uso. En un `Vec` y no aquí mismo: se reserva con [`reservar`] (`Box::new` aborta
    /// si no hay memoria), el elemento no se mueve al usarlo, y al soltarlo el asignador pone su bloque a cero.
    elemento: Vec<T>,
    /// Lo tiene un hilo (un [`Turno`]).
    en_uso: bool,
    /// Se ha pedido soltarlo: ya no lo encuentra ningún `con`, y quien lo tenga lo suelta al terminar.
    soltado: bool,
}

impl<T> Sitio<T> {
    const LIBRE: Self = Self {
        id: 0,
        elemento: Vec::new(),
        en_uso: false,
        soltado: false,
    };
}

struct Sitios<T> {
    /// El último número dado; el siguiente es uno más.
    ultimo: i64,
    sitios: [Sitio<T>; MAXIMO],
}

/// Los elementos de un tipo, cada uno con su número. Es para un `static`: hacerla no reserva nada.
pub(crate) struct Tabla<T> {
    sitios: Mutex<Sitios<T>>,
    /// Avisa cuando un elemento termina su turno o se suelta.
    cambio: Condvar,
}

/// El turno de un elemento, que está fuera de su sitio. Al soltarse, el elemento vuelve si `vuelve` y nadie ha pedido
/// soltarlo; si no, se suelta y después queda libre el sitio. Un *panic* pasa por aquí con `vuelve` sin poner.
struct Turno<'a, T> {
    tabla: &'a Tabla<T>,
    sitio: usize,
    elemento: Vec<T>,
    vuelve: bool,
}

impl<T> Drop for Turno<'_, T> {
    fn drop(&mut self) {
        {
            let mut t = self.tabla.tomar();
            let sitio = &mut t.sitios[self.sitio];
            if self.vuelve && !sitio.soltado {
                sitio.elemento = take(&mut self.elemento);
                sitio.en_uso = false;
                drop(t);
                self.tabla.cambio.notify_all();
                return;
            }
            // Desde aquí ningún `con` lo encuentra, tampoco los que esperaban su turno.
            sitio.soltado = true;
        }
        // Primero se suelta, sin el cerrojo; el sitio queda libre después, y eso es lo que espera `soltar`. También si el
        // `Drop` del elemento entrara en *panic*.
        let _libera = Libera(self.tabla, self.sitio);
        drop(take(&mut self.elemento));
    }
}

/// Al soltarse, el sitio queda libre.
struct Libera<'a, T>(&'a Tabla<T>, usize);

impl<T> Drop for Libera<'_, T> {
    fn drop(&mut self) {
        self.0.tomar().sitios[self.1] = Sitio::LIBRE;
        self.0.cambio.notify_all();
    }
}

impl<T> Tabla<T> {
    /// Una tabla vacía, sin reservar nada.
    pub(crate) const fn nueva() -> Self {
        Self {
            sitios: Mutex::new(Sitios {
                ultimo: 0,
                sitios: [const { Sitio::LIBRE }; MAXIMO],
            }),
            cambio: Condvar::new(),
        }
    }

    /// El cerrojo, también envenenado: con él tomado no corre código de fuera, así que nada queda a medias.
    fn tomar(&self) -> MutexGuard<'_, Sitios<T>> {
        self.sitios.lock().unwrap_or_else(PoisonError::into_inner)
    }

    /// Espera a que algo cambie en la tabla.
    fn esperar<'a>(&self, t: MutexGuard<'a, Sitios<T>>) -> MutexGuard<'a, Sitios<T>> {
        self.cambio.wait(t).unwrap_or_else(PoisonError::into_inner)
    }

    /// Toma el turno del elemento de `sitio`, que nadie tiene. Al soltar el [`Turno`], el elemento también se suelta, salvo
    /// que se le ponga `vuelve`.
    fn usar(&self, t: &mut Sitios<T>, sitio: usize) -> Turno<'_, T> {
        t.sitios[sitio].en_uso = true;
        Turno {
            tabla: self,
            sitio,
            elemento: take(&mut t.sitios[sitio].elemento),
            vuelve: false,
        }
    }

    /// Guarda `t` y da su número: 1, 2, 3…, nunca uno ya usado. Si ya hay [`MAXIMO`], o no hay memoria,
    /// [`Codigo::SinMemoria`], y `t` se suelta. Se puede llamar dentro de un [`Tabla::con`].
    pub(crate) fn meter(&self, t: T) -> Result<i64, Codigo> {
        // `elemento` va antes que el cerrojo: si no cabe, se suelta después de él.
        let mut elemento = Vec::new();
        reservar(&mut elemento, 1)?;
        elemento.push(t);
        let mut tabla = self.tomar();
        let sitio = tabla.sitios.iter().position(|s| s.id == 0);
        let sitio = sitio.ok_or(Codigo::SinMemoria)?;
        let id = tabla.ultimo.checked_add(1).ok_or(Codigo::Interno)?;
        tabla.ultimo = id;
        tabla.sitios[sitio] = Sitio {
            id,
            elemento,
            ..Sitio::LIBRE
        };
        Ok(id)
    }

    /// Ejecuta `f` con el elemento `id`, y nadie más lo usa mientras tanto: otro `con` o un [`Tabla::soltar`] de otro
    /// hilo esperan. Un número que no existe o ya soltado es [`Codigo::ArgumentoInvalido`]; dentro de otro `con` del
    /// mismo hilo, [`Codigo::Interno`]. Un error de `f` llega tal cual y el elemento se queda; si `f` entra en *panic*,
    /// el elemento sale de la tabla y se suelta, y el *panic* sigue (lo atrapa el puente).
    pub(crate) fn con<R>(
        &self,
        id: i64,
        f: impl FnOnce(&mut T) -> Result<R, Codigo>,
    ) -> Result<R, Codigo> {
        let _dentro = Dentro::entrar()?;
        let mut turno = {
            let mut t = self.tomar();
            loop {
                // Se busca otra vez tras cada espera: ha podido soltarse, y su sitio, ser de otro.
                let sitio = t
                    .sitios
                    .iter()
                    .position(|s| s.id == id && s.id != 0 && !s.soltado)
                    .ok_or(Codigo::ArgumentoInvalido)?;
                if !t.sitios[sitio].en_uso {
                    break self.usar(&mut t, sitio);
                }
                t = self.esperar(t);
            }
        };
        let r = f(turno.elemento.first_mut().ok_or(Codigo::Interno)?);
        turno.vuelve = true;
        r
    }

    /// Suelta el elemento `id`. Si otro hilo lo está usando, espera a que termine: al volver ya está soltado, y su
    /// memoria, a cero. Un número que no existe o ya soltado no hace nada. Dentro de un [`Tabla::con`] no espera, porque
    /// podría esperarse a sí mismo: si el elemento está en uso, ningún otro `con` lo encuentra ya y lo suelta quien lo
    /// tiene, al terminar.
    pub(crate) fn soltar(&self, id: i64) {
        let mut t = self.tomar();
        let busca = |t: &Sitios<T>| t.sitios.iter().position(|s| s.id == id && s.id != 0);
        let Some(sitio) = busca(&t) else {
            return;
        };
        t.sitios[sitio].soltado = true;
        if !t.sitios[sitio].en_uso {
            let turno = self.usar(&mut t, sitio);
            drop(t);
            drop(turno);
            return;
        }
        if Dentro::hay() {
            return;
        }
        while busca(&t).is_some() {
            t = self.esperar(t);
        }
    }
}

#[cfg(test)]
pub(crate) mod pruebas {
    use std::sync::mpsc::{RecvTimeoutError, channel};
    use std::time::Duration;

    /// Corre `f` en otro hilo y falla si no termina: un bloqueo mutuo es un test rojo, no una suite parada.
    pub(crate) fn sin_bloqueo<R: Send + 'static>(f: impl FnOnce() -> R + Send + 'static) -> R {
        let (tx, rx) = channel();
        std::thread::spawn(move || tx.send(f()));
        rx.recv_timeout(Duration::from_secs(if cfg!(miri) { 3600 } else { 60 }))
            .unwrap_or_else(|e| match e {
                RecvTimeoutError::Timeout => panic!("bloqueado"),
                RecvTimeoutError::Disconnected => panic!("el hilo ha fallado"),
            })
    }
}

#[cfg(test)]
mod tests {
    use std::panic::{AssertUnwindSafe, catch_unwind};
    use std::sync::atomic::{AtomicUsize, Ordering};
    use std::sync::mpsc::channel;
    use std::sync::{Arc, Barrier};
    use std::thread::{sleep, spawn};
    use std::time::Duration;

    use super::pruebas::sin_bloqueo;
    use super::{MAXIMO, Tabla};
    use crate::asignador::pruebas::borrados;
    use crate::error::Codigo;
    use crate::prim::fallos;

    /// Lo más que se espera a algo que tiene que pasar: solo se agota si el test falla.
    const PLAZO: Duration = Duration::from_secs(20);

    /// Un elemento que cuenta cuántas veces se suelta.
    struct Testigo {
        valor: u64,
        sueltas: Arc<AtomicUsize>,
    }

    impl Drop for Testigo {
        fn drop(&mut self) {
            self.sueltas.fetch_add(1, Ordering::SeqCst);
        }
    }

    fn testigo(valor: u64) -> (Testigo, Arc<AtomicUsize>) {
        let sueltas = Arc::new(AtomicUsize::new(0));
        let t = Testigo {
            valor,
            sueltas: Arc::clone(&sueltas),
        };
        (t, sueltas)
    }

    fn cuantas(s: &AtomicUsize) -> usize {
        s.load(Ordering::SeqCst)
    }

    #[test]
    fn manejador_empieza_en_uno_y_no_se_repite() {
        let tabla = Tabla::nueva();
        assert_eq!(tabla.meter('a'), Ok(1));
        assert_eq!(tabla.meter('b'), Ok(2));
        tabla.soltar(1);
        tabla.soltar(2);
        assert_eq!(
            tabla.meter('c'),
            Ok(3),
            "el sitio se usa otra vez; el número, no"
        );
        assert_eq!(tabla.con(1, |c| Ok(*c)), Err(Codigo::ArgumentoInvalido));
        assert_eq!(tabla.con(3, |c| Ok(*c)), Ok('c'));
    }

    #[test]
    fn manejador_un_numero_que_no_existe() {
        let tabla = Tabla::nueva();
        let id = tabla.meter(5u8).expect("cabe");
        for otro in [0, -1, -id, id + 1, i64::MAX, i64::MIN] {
            tabla.soltar(otro);
            let r = tabla.con(otro, |_| -> Result<(), Codigo> { panic!("no debe entrar") });
            assert_eq!(r, Err(Codigo::ArgumentoInvalido), "{otro}");
        }
        assert_eq!(tabla.con(id, |v| Ok(*v)), Ok(5));
    }

    /// Lo que `f` cambia se queda, también si da un error; el error llega tal cual y el elemento sigue.
    #[test]
    fn manejador_con_cambia_y_un_error_no_lo_suelta() {
        let tabla = Tabla::nueva();
        let (t, sueltas) = testigo(1);
        let id = tabla.meter(t).expect("cabe");
        let r = tabla.con(id, |t| -> Result<(), Codigo> {
            t.valor = 9;
            Err(Codigo::Autenticacion)
        });
        assert_eq!(r, Err(Codigo::Autenticacion));
        assert_eq!(tabla.con(id, |t| Ok(t.valor)), Ok(9));
        assert_eq!(cuantas(&sueltas), 0);
    }

    #[test]
    fn manejador_soltar_dos_veces_y_usar_despues() {
        let tabla = Tabla::nueva();
        let (t, sueltas) = testigo(1);
        let id = tabla.meter(t).expect("cabe");
        tabla.soltar(id);
        assert_eq!(cuantas(&sueltas), 1);
        tabla.soltar(id);
        assert_eq!(cuantas(&sueltas), 1);
        assert_eq!(
            tabla.con(id, |t| Ok(t.valor)),
            Err(Codigo::ArgumentoInvalido)
        );
    }

    #[test]
    fn manejador_el_65_no_cabe() {
        let tabla = Tabla::nueva();
        let mut todas = Vec::new();
        let mut ids = Vec::new();
        for i in 0..MAXIMO {
            let (t, sueltas) = testigo(i as u64);
            ids.push(tabla.meter(t).expect("caben 64"));
            todas.push(sueltas);
        }
        let (t, sueltas) = testigo(64);
        assert_eq!(tabla.meter(t), Err(Codigo::SinMemoria));
        assert_eq!(cuantas(&sueltas), 1, "el que no cabe se suelta");
        tabla.soltar(ids[10]);
        let (t, _) = testigo(65);
        assert_eq!(tabla.meter(t), Ok(65), "el que no cupo no gasta un número");
        for (i, id) in ids.iter().enumerate().filter(|&(i, _)| i != 10) {
            assert_eq!(tabla.con(*id, |t| Ok(t.valor)), Ok(i as u64));
        }
        drop(tabla);
        assert!(todas.iter().all(|s| cuantas(s) == 1), "cada uno, una vez");
    }

    #[test]
    fn manejador_sin_memoria_al_meter() {
        let tabla = Tabla::nueva();
        let (t, sueltas) = testigo(1);
        fallos::fallar_la(1);
        let r = tabla.meter(t);
        fallos::fallar_la(0);
        assert_eq!(r, Err(Codigo::SinMemoria));
        assert_eq!(cuantas(&sueltas), 1);
        let (t, _) = testigo(2);
        assert_eq!(tabla.meter(t), Ok(1));
    }

    /// Un *panic* saca el elemento y lo suelta; los demás, y su sitio, siguen sirviendo.
    #[test]
    fn manejador_un_panico_dentro_lo_suelta() {
        let tabla = Tabla::nueva();
        let (t, sueltas) = testigo(1);
        let id = tabla.meter(t).expect("cabe");
        let (otro, otras) = testigo(2);
        let id_otro = tabla.meter(otro).expect("cabe");
        let r = catch_unwind(AssertUnwindSafe(|| {
            tabla.con(id, |_| -> Result<(), Codigo> { panic!("a propósito") })
        }));
        assert!(r.is_err());
        assert_eq!(cuantas(&sueltas), 1);
        assert_eq!(tabla.con(id, |_| Ok(())), Err(Codigo::ArgumentoInvalido));
        tabla.soltar(id);
        assert_eq!(cuantas(&sueltas), 1);
        assert_eq!(tabla.con(id_otro, |t| Ok(t.valor)), Ok(2));
        assert_eq!(cuantas(&otras), 0);
        // El sitio queda libre: caben otros 63.
        for i in 1..MAXIMO {
            assert!(tabla.meter(testigo(0).0).is_ok(), "{i}");
        }
        assert_eq!(tabla.meter(testigo(0).0), Err(Codigo::SinMemoria));
    }

    /// Un `con` dentro de otro (del mismo, de otro elemento o de otra tabla) es un error, no un bloqueo; y la marca se
    /// quita al salir, también con un error o un *panic*.
    #[test]
    fn manejador_con_dentro_de_con() {
        sin_bloqueo(|| {
            let (tabla, otra) = (Tabla::nueva(), Tabla::nueva());
            let id = tabla.meter(1u8).expect("cabe");
            let id2 = tabla.meter(2u8).expect("cabe");
            let id3 = otra.meter(3u8).expect("cabe");
            let r = tabla.con(id, |_| {
                assert_eq!(tabla.con(id, |v| Ok(*v)), Err(Codigo::Interno));
                assert_eq!(tabla.con(id2, |v| Ok(*v)), Err(Codigo::Interno));
                assert_eq!(otra.con(id3, |v| Ok(*v)), Err(Codigo::Interno));
                // Meter sí se puede: es lo que hace quien abre un flujo.
                assert_eq!(otra.meter(4u8), Ok(2));
                Ok(())
            });
            assert_eq!(r, Ok(()));
            assert_eq!(otra.con(id3, |v| Ok(*v)), Ok(3));
            let _ = tabla.con(id, |_| -> Result<(), Codigo> { Err(Codigo::Danado) });
            assert_eq!(tabla.con(id, |v| Ok(*v)), Ok(1));
            let _ = catch_unwind(AssertUnwindSafe(|| {
                tabla.con(id, |_| -> Result<(), Codigo> { panic!("a propósito") })
            }));
            assert_eq!(tabla.con(id2, |v| Ok(*v)), Ok(2));
        });
    }

    /// Soltar dentro de un `con` no puede esperar: el propio elemento se suelta al terminar, y otro que nadie usa, ya.
    #[test]
    fn manejador_soltar_dentro_de_con() {
        sin_bloqueo(|| {
            let tabla = Tabla::nueva();
            let (t, sueltas) = testigo(1);
            let id = tabla.meter(t).expect("cabe");
            let (otro, otras) = testigo(2);
            let id_otro = tabla.meter(otro).expect("cabe");
            let r = tabla.con(id, |t| {
                tabla.soltar(id);
                assert_eq!(cuantas(&sueltas), 0, "sigue en uso");
                tabla.soltar(id_otro);
                assert_eq!(cuantas(&otras), 1);
                Ok(t.valor)
            });
            assert_eq!(r, Ok(1));
            assert_eq!(cuantas(&sueltas), 1);
            assert_eq!(tabla.con(id, |_| Ok(())), Err(Codigo::ArgumentoInvalido));
        });
    }

    /// Dos hilos sobre el mismo elemento: uno espera al otro, y no se pierde ninguna suma.
    #[test]
    fn manejador_dos_hilos_sobre_el_mismo() {
        const VUELTAS: u64 = if cfg!(miri) { 20 } else { 2_000 };
        sin_bloqueo(|| {
            let tabla = Tabla::nueva();
            let id = tabla.meter(0u64).expect("cabe");
            let sumar = || {
                for _ in 0..VUELTAS {
                    let r = tabla.con(id, |v| {
                        let antes = *v;
                        std::thread::yield_now();
                        *v = antes + 1;
                        Ok(())
                    });
                    assert_eq!(r, Ok(()));
                }
            };
            std::thread::scope(|s| {
                s.spawn(sumar);
                s.spawn(sumar);
            });
            assert_eq!(tabla.con(id, |v| Ok(*v)), Ok(2 * VUELTAS));
        });
    }

    /// `soltar` mientras otro hilo está en un `con`: vuelve cuando ese termina, con el elemento ya soltado. Dos a la vez,
    /// lo mismo.
    #[test]
    fn manejador_soltar_espera_al_que_esta_dentro() {
        sin_bloqueo(|| {
            let tabla = Tabla::nueva();
            let (t, sueltas) = testigo(1);
            let id = tabla.meter(t).expect("cabe");
            let (entrado, espera) = channel();
            let terminado = AtomicUsize::new(0);
            std::thread::scope(|s| {
                s.spawn(|| {
                    let r = tabla.con(id, |_| {
                        let _ = entrado.send(());
                        std::thread::sleep(Duration::from_millis(50));
                        terminado.store(1, Ordering::SeqCst);
                        Ok(())
                    });
                    assert_eq!(r, Ok(()));
                });
                espera.recv().expect("entra");
                for _ in 0..2 {
                    s.spawn(|| {
                        tabla.soltar(id);
                        assert_eq!(cuantas(&terminado), 1, "ha esperado");
                        assert_eq!(cuantas(&sueltas), 1, "y ya está soltado");
                    });
                }
            });
        });
    }

    /// El caso cruzado: dentro de un `con` se suelta el que otro hilo está usando. No espera (podría ser un bloqueo
    /// mutuo), lo suelta el otro al terminar, y un `con` que esperaba su turno ya no lo encuentra.
    #[test]
    fn manejador_soltar_dentro_de_con_el_de_otro_hilo() {
        sin_bloqueo(|| {
            let tabla = Tabla::nueva();
            let mio = tabla.meter(testigo(1).0).expect("cabe");
            let (t, sueltas) = testigo(2);
            let ajeno = tabla.meter(t).expect("cabe");
            let (entrado, espera_entrar) = channel();
            let (seguir, espera_seguir) = channel::<()>();
            std::thread::scope(|s| {
                let (tabla, sueltas) = (&tabla, &sueltas);
                s.spawn(move || {
                    let r = tabla.con(ajeno, |t| {
                        entrado.send(()).expect("esperan");
                        espera_seguir.recv().expect("avisan");
                        assert_eq!(cuantas(sueltas), 0, "sigue en uso");
                        Ok(t.valor)
                    });
                    assert_eq!(r, Ok(2));
                    assert_eq!(cuantas(sueltas), 1);
                });
                espera_entrar.recv().expect("entra");
                let en_cola = s.spawn(move || tabla.con(ajeno, |t| Ok(t.valor)));
                // Casi siempre basta para que esté esperando; si no, el resultado es el mismo.
                std::thread::sleep(Duration::from_millis(20));
                let r = tabla.con(mio, |_| {
                    tabla.soltar(ajeno);
                    Ok(())
                });
                assert_eq!(r, Ok(()));
                // Ya no lo encuentra nadie, sin esperar a que el otro termine.
                let r = tabla.con(ajeno, |t| Ok(t.valor));
                assert_eq!(r, Err(Codigo::ArgumentoInvalido));
                seguir.send(()).expect("espera");
                let r = en_cola.join().expect("termina");
                assert_eq!(r, Err(Codigo::ArgumentoInvalido));
            });
        });
    }

    /// Muchos hilos metiendo, usando y soltando, a veces el mismo a la vez: cada elemento se suelta una vez, nadie ve
    /// el de otro y al final la tabla está vacía.
    #[test]
    fn manejador_hilos_metiendo_y_soltando() {
        const HILOS: u64 = 4;
        const VUELTAS: u64 = if cfg!(miri) { 5 } else { 500 };
        sin_bloqueo(|| {
            let tabla = Tabla::nueva();
            let sueltas = Arc::new(AtomicUsize::new(0));
            let compartido = std::sync::atomic::AtomicI64::new(0);
            let salida = Barrier::new(4);
            std::thread::scope(|s| {
                for h in 0..HILOS {
                    let (tabla, sueltas, compartido, salida) =
                        (&tabla, &sueltas, &compartido, &salida);
                    s.spawn(move || {
                        salida.wait();
                        for v in 0..VUELTAS {
                            let valor = h * VUELTAS + v;
                            let t = Testigo {
                                valor,
                                sueltas: Arc::clone(sueltas),
                            };
                            let id = tabla.meter(t).expect("cabe");
                            assert_eq!(tabla.con(id, |t| Ok(t.valor)), Ok(valor));
                            // El de otro hilo: puede estar vivo, en uso o soltado.
                            let ajeno = compartido.swap(id, Ordering::SeqCst);
                            let r = tabla.con(ajeno, |_| Ok(()));
                            assert!(matches!(r, Ok(()) | Err(Codigo::ArgumentoInvalido)));
                            tabla.soltar(ajeno);
                        }
                    });
                }
            });
            tabla.soltar(compartido.load(Ordering::SeqCst));
            assert_eq!(cuantas(&sueltas) as u64, HILOS * VUELTAS);
            for _ in 0..MAXIMO {
                assert!(tabla.meter(testigo(0).0).is_ok(), "está vacía");
            }
        });
    }

    /// Al soltarlo, el bloque del elemento se pone a cero antes de que `soltar` vuelva (H-2 de la revisión de la 0b.3):
    /// el asignador de los tests cuenta lo que borra este hilo.
    #[test]
    fn manejador_borra_lo_que_suelta() {
        let tabla = Tabla::nueva();
        let id = tabla.meter([0xAB_u8; 1000]).expect("cabe");
        let antes = borrados();
        tabla.soltar(id);
        assert!(borrados() - antes >= 1000, "{} bytes", borrados() - antes);
    }

    /// B-4 de la revisión de la 2.3: al terminar un turno se despierta a todos los que esperan, no a uno, que podría esperar
    /// a otro elemento. El que se despierta primero, si solo fuera uno, es el que lleva más tiempo esperando.
    #[test]
    fn manejador_al_terminar_se_enteran_todos() {
        let tabla = Arc::new(Tabla::nueva());
        let ids = [1u64, 2].map(|v| tabla.meter(v).expect("cabe"));
        let dentro = |id: i64| {
            let (tabla, (sigue, espera), (ha_entrado, entra)) =
                (Arc::clone(&tabla), channel::<()>(), channel::<()>());
            let hilo = spawn(move || {
                tabla.con(id, |_| {
                    let _ = ha_entrado.send(());
                    let _ = espera.recv();
                    Ok(())
                })
            });
            entra.recv_timeout(PLAZO).expect("entra");
            (sigue, hilo)
        };
        let ocupados = ids.map(dentro);
        let (llega, llegan) = channel();
        let esperando = ids.map(|id| {
            let (tabla, llega) = (Arc::clone(&tabla), llega.clone());
            let hilo = spawn(move || {
                let r = tabla.con(id, |v| Ok(*v));
                let _ = llega.send(id);
                r
            });
            // Que el del primer elemento empiece a esperar antes que el del segundo.
            sleep(Duration::from_millis(50));
            hilo
        });
        // Se libera el segundo, y es el que espera a ese quien tiene que entrar, aunque llegara el último.
        let [primero, segundo] = ocupados;
        drop(segundo.0);
        let visto = llegan.recv_timeout(PLAZO);
        drop(primero.0);
        assert_eq!(visto, Ok(ids[1]));
        assert_eq!(llegan.recv_timeout(PLAZO), Ok(ids[0]));
        for hilo in [primero.1, segundo.1] {
            assert_eq!(hilo.join().expect("sin panic"), Ok(()));
        }
        for (hilo, v) in esperando.into_iter().zip([1u64, 2]) {
            assert_eq!(hilo.join().expect("sin panic"), Ok(v));
        }
    }

    /// B-4: cuando `soltar` vuelve, el elemento ya se ha soltado entero, también si lo estaba usando otro hilo y su `Drop`
    /// tarda: el sitio queda libre después, no antes.
    #[test]
    fn manejador_soltar_espera_a_que_se_borre() {
        struct Lento(Arc<AtomicUsize>);
        impl Drop for Lento {
            fn drop(&mut self) {
                sleep(Duration::from_millis(100));
                self.0.store(1, Ordering::SeqCst);
            }
        }
        let borrado = Arc::new(AtomicUsize::new(0));
        let tabla = Arc::new(Tabla::nueva());
        let id = tabla.meter(Lento(Arc::clone(&borrado))).expect("cabe");
        let (ha_entrado, entra) = channel::<()>();
        let (sigue, espera) = channel::<()>();
        let otra = Arc::clone(&tabla);
        let hilo = spawn(move || {
            otra.con(id, |_| {
                let _ = ha_entrado.send(());
                let _ = espera.recv();
                Ok(())
            })
        });
        entra.recv_timeout(PLAZO).expect("entra");
        let suelta = spawn(move || {
            tabla.soltar(id);
            borrado.load(Ordering::SeqCst)
        });
        sleep(Duration::from_millis(50));
        drop(sigue);
        assert_eq!(
            suelta.join().expect("sin panic"),
            1,
            "soltar ha vuelto antes"
        );
        assert_eq!(hilo.join().expect("sin panic"), Ok(()));
    }
}
