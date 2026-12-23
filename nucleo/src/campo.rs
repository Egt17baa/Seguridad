// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El texto del campo de contraseña propio (3.0, parte 0 bis): solo con la
//! *feature* `prueba-campo`, que nunca va en la `.so` de *release*.
//!
//! [`Campo`] guarda lo escrito en un [`BufferUtf16`] y sabe qué parte del final
//! está componiendo el teclado. [`Tabla`] da un número a cada campo: Kotlin
//! solo tiene ese número, nunca un puntero, y uno viejo da
//! [`Codigo::ArgumentoInvalido`] sin leer memoria soltada.
//!
//! El texto entra tal cual, unidad a unidad: sin normalizar, con los sustitutos
//! sueltos y con los saltos de línea (DD-6).

use std::cell::Cell;
use std::collections::BTreeMap;
use std::sync::{Arc, Mutex};

use crate::error::Codigo;
use crate::secreto::{BufferUtf16, es_alta, es_baja};

/// Las unidades UTF-16 que caben en un campo, con la composición.
pub const TOPE: usize = 4096;

/// Los campos que puede haber a la vez en una [`Tabla`].
const MAX_CAMPOS: usize = 32;

/// El texto de un campo: lo confirmado y, al final, lo que el teclado compone.
///
/// No tiene cursor: se escribe y se borra por el final (DO-1, solo secretos de
/// una línea). Se pone a cero al soltarse, como [`BufferUtf16`].
pub struct Campo {
    texto: BufferUtf16,
    /// Cuántas unidades del final están en composición; nunca más que `texto`.
    composicion: usize,
}

impl Campo {
    /// Un campo vacío.
    #[must_use]
    pub fn nuevo() -> Self {
        Self {
            texto: BufferUtf16::nuevo(),
            composicion: 0,
        }
    }

    /// Pone `u` en lugar de la composición y la termina. Sin composición, lo
    /// añade al final.
    ///
    /// # Errors
    ///
    /// [`Codigo::ArgumentoInvalido`] si no cabe en [`TOPE`] y
    /// [`Codigo::SinMemoria`] si no hay memoria. El campo queda como estaba,
    /// también la composición.
    pub fn confirmar(&mut self, u: &[u16]) -> Result<(), Codigo> {
        self.sustituir_composicion(u)?;
        self.composicion = 0;
        Ok(())
    }

    /// Pone `u` en lugar de la composición, y `u` pasa a ser la composición.
    ///
    /// # Errors
    ///
    /// Los de [`Campo::confirmar`].
    pub fn componer(&mut self, u: &[u16]) -> Result<(), Codigo> {
        self.sustituir_composicion(u)?;
        self.composicion = u.len();
        Ok(())
    }

    fn sustituir_composicion(&mut self, u: &[u16]) -> Result<(), Codigo> {
        if u.len() > TOPE - self.confirmadas() {
            return Err(Codigo::ArgumentoInvalido);
        }
        self.texto.sustituir_final(self.composicion, u)
    }

    /// Termina la composición: su texto se queda como confirmado.
    pub fn terminar(&mut self) {
        self.composicion = 0;
    }

    /// Borra lo anterior a la composición, que no se toca: `antes` unidades o,
    /// con `en_puntos`, `antes` puntos de código (un sustituto suelto cuenta
    /// como uno). Si hay menos, borra lo que haya.
    ///
    /// Nunca parte un par de lo confirmado: si la primera unidad que toca es su
    /// segunda mitad, borra también la primera. Si las dos mitades están a cada
    /// lado del principio de la composición, manda ese límite y cuentan como
    /// dos sustitutos sueltos.
    pub fn borrar(&mut self, antes: usize, en_puntos: bool) {
        let confirmado = &self.texto.unidades()[..self.confirmadas()];
        let empieza_dentro_de_un_par = |i: usize| {
            i > 0 && i < confirmado.len() && es_baja(confirmado[i]) && es_alta(confirmado[i - 1])
        };
        let mut desde = confirmado.len();
        if en_puntos {
            for _ in 0..antes.min(confirmado.len()) {
                desde = desde.saturating_sub(1);
                desde -= usize::from(empieza_dentro_de_un_par(desde));
            }
        } else {
            desde = desde.saturating_sub(antes);
            desde -= usize::from(empieza_dentro_de_un_par(desde));
        }
        let quitar = confirmado.len() - desde;
        self.texto.quitar_antes_de_la_cola(self.composicion, quitar);
    }

    /// Lo pone todo a cero y lo deja vacío, sin composición.
    pub fn vaciar(&mut self) {
        self.texto.vaciar();
        self.composicion = 0;
    }

    /// Cuánto tiene, con la composición: en unidades UTF-16 o, con
    /// `en_puntos`, en puntos de código (un sustituto suelto cuenta como uno).
    #[must_use]
    pub fn largo(&self, en_puntos: bool) -> usize {
        let u = self.texto.unidades();
        if en_puntos {
            let pares = u
                .windows(2)
                .filter(|p| es_alta(p[0]) && es_baja(p[1]))
                .count();
            u.len() - pares
        } else {
            u.len()
        }
    }

    /// Las unidades, con la composición, para leerlas.
    #[must_use]
    pub fn unidades(&self) -> &[u16] {
        self.texto.unidades()
    }

    /// Las unidades que hay antes de la composición.
    fn confirmadas(&self) -> usize {
        self.texto.len() - self.composicion
    }
}

/// Los campos abiertos, cada uno con su número.
///
/// Los números empiezan en 1 y no se repiten en la misma tabla: el proceso
/// tiene que usar una sola.
pub struct Tabla(Mutex<Campos>);

struct Campos {
    abiertos: BTreeMap<i64, Arc<Mutex<Campo>>>,
    ultimo: i64,
}

impl Tabla {
    /// Una tabla vacía.
    #[must_use]
    pub const fn nueva() -> Self {
        Self(Mutex::new(Campos {
            abiertos: BTreeMap::new(),
            ultimo: 0,
        }))
    }

    /// Abre un campo vacío y da su número.
    ///
    /// # Errors
    ///
    /// [`Codigo::ArgumentoInvalido`] si ya hay 32 abiertos y
    /// [`Codigo::Interno`] si el cerrojo está envenenado.
    ///
    /// Límite con nombre del prototipo: sin memoria no da un error, cierra el
    /// proceso (`Arc::new` y `BTreeMap::insert`). El campo definitivo lo evita
    /// con una tabla fija, que no reserva (`[Mutex<Hueco>; 32]`, parte 4).
    pub fn crear(&self) -> Result<i64, Codigo> {
        let mut campos = self.0.lock().map_err(|_| Codigo::Interno)?;
        if campos.abiertos.len() >= MAX_CAMPOS {
            return Err(Codigo::ArgumentoInvalido);
        }
        let id = campos.ultimo.checked_add(1).ok_or(Codigo::Interno)?;
        campos
            .abiertos
            .insert(id, Arc::new(Mutex::new(Campo::nuevo())));
        campos.ultimo = id;
        Ok(id)
    }

    /// Cierra un campo y pone a cero su texto. Si otro hilo lo está usando, se
    /// pone a cero cuando acaba. Vale también para un campo envenenado.
    ///
    /// # Errors
    ///
    /// [`Codigo::ArgumentoInvalido`] si ese número no está abierto y
    /// [`Codigo::Interno`] si el cerrojo de la tabla está envenenado.
    pub fn soltar(&self, id: i64) -> Result<(), Codigo> {
        let campo = self
            .0
            .lock()
            .map_err(|_| Codigo::Interno)?
            .abiertos
            .remove(&id);
        campo.map(drop).ok_or(Codigo::ArgumentoInvalido)
    }

    /// Usa un campo con `f`. El cerrojo de la tabla se suelta antes de tomar el
    /// del campo.
    ///
    /// Un hilo solo usa un campo a la vez: llamar a `con` dentro de `f` da
    /// [`Codigo::Interno`]. Con el mismo campo esperaría para siempre, y con
    /// otro, dos hilos podrían esperarse el uno al otro.
    ///
    /// # Errors
    ///
    /// Los de `f`; [`Codigo::ArgumentoInvalido`] si ese número no está abierto
    /// y [`Codigo::Interno`] si el cerrojo de la tabla o el del campo está
    /// envenenado (un *panic* anterior a mitad de una operación) o si se llama
    /// dentro de otra `con`.
    pub fn con<R>(
        &self,
        id: i64,
        f: impl FnOnce(&mut Campo) -> Result<R, Codigo>,
    ) -> Result<R, Codigo> {
        let _dentro = Dentro::entrar()?;
        let campo = {
            let campos = self.0.lock().map_err(|_| Codigo::Interno)?;
            Arc::clone(campos.abiertos.get(&id).ok_or(Codigo::ArgumentoInvalido)?)
        };
        let mut campo = campo.lock().map_err(|_| Codigo::Interno)?;
        f(&mut campo)
    }
}

std::thread_local! {
    /// Si este hilo está dentro de la `f` de [`Tabla::con`].
    static DENTRO: Cell<bool> = const { Cell::new(false) };
}

/// Marca que este hilo usa un campo. Se quita al soltarse, también si `f`
/// falla o da un *panic*.
struct Dentro;

impl Dentro {
    fn entrar() -> Result<Self, Codigo> {
        if DENTRO.replace(true) {
            Err(Codigo::Interno)
        } else {
            Ok(Self)
        }
    }
}

impl Drop for Dentro {
    fn drop(&mut self) {
        DENTRO.set(false);
    }
}

#[cfg(test)]
mod tests {
    use std::panic::{AssertUnwindSafe, catch_unwind};

    use proptest::prelude::*;

    use super::{Campo, MAX_CAMPOS, TOPE, Tabla};
    use crate::asignador::pruebas::{borrados, sin_memoria};
    use crate::error::Codigo;

    // Un campo no se imprime ni se copia sin querer.
    static_assertions::assert_not_impl_any!(Campo: core::fmt::Debug, core::fmt::Display, Clone);
    static_assertions::assert_impl_all!(Tabla: Send, Sync);

    const ALTA: u16 = 0xD83D;
    const BAJA: u16 = 0xDE00;

    fn utf16(texto: &str) -> Vec<u16> {
        texto.encode_utf16().collect()
    }

    fn campo_con(unidades: &[u16]) -> Campo {
        let mut c = Campo::nuevo();
        c.confirmar(unidades).unwrap();
        c
    }

    #[test]
    fn confirmar_sustituye_la_composicion() {
        let mut c = Campo::nuevo();
        c.componer(&utf16("ca")).unwrap();
        c.componer(&utf16("cañ")).unwrap();
        c.confirmar(&utf16("caña")).unwrap();
        assert_eq!(c.unidades(), utf16("caña"));
        assert_eq!(c.largo(false), 4);
        // La composición ha terminado: lo siguiente se añade detrás.
        c.confirmar(&utf16("s")).unwrap();
        assert_eq!(c.unidades(), utf16("cañas"));
    }

    #[test]
    fn terminar_conserva_el_texto() {
        let mut c = campo_con(&utf16("a"));
        c.componer(&utf16("bc")).unwrap();
        c.terminar();
        assert_eq!(c.unidades(), utf16("abc"));
        c.componer(&utf16("d")).unwrap();
        assert_eq!(c.unidades(), utf16("abcd"));
    }

    #[test]
    fn componer_vacio_quita_la_composicion() {
        let mut c = campo_con(&utf16("ab"));
        c.componer(&utf16("cd")).unwrap();
        c.componer(&[]).unwrap();
        assert_eq!(c.unidades(), utf16("ab"));
    }

    #[test]
    fn borrar_no_toca_la_composicion() {
        for en_puntos in [false, true] {
            let mut c = campo_con(&utf16("ab"));
            c.componer(&utf16("cd")).unwrap();
            c.borrar(1, en_puntos);
            assert_eq!(c.unidades(), utf16("acd"));
            // Más de lo que hay, también el máximo: solo lo anterior a la composición.
            c.borrar(usize::MAX, en_puntos);
            assert_eq!(c.unidades(), utf16("cd"));
            // Y la composición sigue siéndolo.
            c.confirmar(&utf16("e")).unwrap();
            assert_eq!(c.unidades(), utf16("e"));
        }
    }

    #[test]
    fn borrar_no_parte_un_par() {
        let mut c = campo_con(&[0x61, ALTA, BAJA]);
        c.borrar(0, false);
        assert_eq!(c.unidades(), [0x61, ALTA, BAJA]);
        c.borrar(1, false);
        assert_eq!(c.unidades(), [0x61]);

        // Dos unidades que caen en medio del par: se va entero.
        let mut c = campo_con(&[0x61, ALTA, BAJA, 0x62]);
        c.borrar(2, false);
        assert_eq!(c.unidades(), [0x61]);
    }

    #[test]
    fn borrar_en_puntos() {
        let mut c = campo_con(&[0x61, ALTA, BAJA, 0x62, ALTA, BAJA]);
        assert_eq!(c.largo(true), 4);
        assert_eq!(c.largo(false), 6);
        c.borrar(2, true);
        assert_eq!(c.unidades(), [0x61, ALTA, BAJA]);
        c.borrar(1, true);
        assert_eq!(c.unidades(), [0x61]);
    }

    #[test]
    fn un_sustituto_suelto_entra_y_se_borra() {
        for en_puntos in [false, true] {
            for suelto in [ALTA, BAJA] {
                let mut c = campo_con(&[0x61, suelto]);
                assert_eq!(c.unidades(), [0x61, suelto]);
                assert_eq!(c.largo(true), 2);
                c.borrar(1, en_puntos);
                assert_eq!(c.unidades(), [0x61]);
            }
            // Una baja detrás de un par también está suelta.
            let mut c = campo_con(&[ALTA, BAJA, BAJA]);
            assert_eq!(c.largo(true), 2);
            c.borrar(1, en_puntos);
            assert_eq!(c.unidades(), [ALTA, BAJA]);
        }
    }

    /// El límite de la composición manda: la mitad de un par que está en ella no se toca.
    #[test]
    fn un_par_repartido_con_la_composicion_son_dos_sueltos_al_borrar() {
        for en_puntos in [false, true] {
            let mut c = campo_con(&[0x61, ALTA]);
            c.componer(&[BAJA]).unwrap();
            assert_eq!(c.largo(true), 2);
            c.borrar(1, en_puntos);
            assert_eq!(c.unidades(), [0x61, BAJA]);
        }
    }

    #[test]
    fn mas_que_el_tope_no_cambia_nada() {
        let mut c = campo_con(&[0x61; TOPE]);
        assert_eq!(c.largo(false), TOPE);
        assert_eq!(c.confirmar(&[0x62]), Err(Codigo::ArgumentoInvalido));
        assert_eq!(c.componer(&[0x62]), Err(Codigo::ArgumentoInvalido));
        assert_eq!(c.unidades(), [0x61; TOPE]);
        c.confirmar(&[]).unwrap();

        // Con una composición a medias: 4 000 confirmadas y 10 componiéndose.
        let mut c = campo_con(&[0x61; 4000]);
        c.componer(&[0x62; 10]).unwrap();
        let antes = c.unidades().to_vec();
        assert_eq!(c.componer(&[0x63; 97]), Err(Codigo::ArgumentoInvalido));
        assert_eq!(c.confirmar(&[0x63; 97]), Err(Codigo::ArgumentoInvalido));
        assert_eq!(c.unidades(), antes);
        // La composición sigue: 96 la sustituyen y llegan justo al tope.
        c.confirmar(&[0x63; 96]).unwrap();
        assert_eq!(c.largo(false), TOPE);
        assert_eq!(c.unidades()[3999..4001], [0x61, 0x63]);
    }

    /// Soltar un campo libera su bloque, y el asignador lo pone a cero: sin eso el
    /// número dejaría de valer, pero el texto seguiría en memoria (H-2 de la
    /// revisión de la 0b.3).
    #[test]
    fn soltar_libera_y_borra_el_bloque() {
        let t = Tabla::nueva();
        let id = t.crear().unwrap();
        t.con(id, |c| c.confirmar(&[0x61; TOPE])).unwrap();
        let antes = borrados();
        t.soltar(id).unwrap();
        assert!(borrados() - antes >= TOPE * 2);
    }

    /// Sin memoria para crecer, ni el texto ni la composición cambian: se reserva antes de borrar nada.
    #[test]
    fn sin_memoria_no_cambia_nada() {
        let (confirmado, compuesto) = ([1; 10], [2; 6]);
        let mut c = campo_con(&confirmado);
        c.componer(&compuesto).unwrap();
        let antes = c.unidades().to_vec();
        for escribir in [Campo::confirmar, Campo::componer] {
            let r = sin_memoria(|| escribir(&mut c, &[3; 40]));
            assert_eq!(r, Err(Codigo::SinMemoria));
            assert_eq!(c.unidades(), antes);
        }
        // Las seis del final siguen en composición; y con memoria, el mismo texto entra.
        c.confirmar(&[3; 40]).unwrap();
        assert_eq!(c.unidades(), [&confirmado[..], &[3; 40]].concat());
    }

    #[test]
    fn vaciar_termina_la_composicion() {
        let mut c = campo_con(&utf16("ab"));
        c.componer(&utf16("cd")).unwrap();
        c.vaciar();
        assert_eq!(c.largo(false), 0);
        c.confirmar(&utf16("x")).unwrap();
        assert_eq!(c.unidades(), utf16("x"));
    }

    fn leer(t: &Tabla, id: i64) -> Result<Vec<u16>, Codigo> {
        t.con(id, |c| Ok(c.unidades().to_vec()))
    }

    #[test]
    fn dos_campos_no_se_mezclan() {
        let t = Tabla::nueva();
        let (uno, dos) = (t.crear().unwrap(), t.crear().unwrap());
        assert_eq!((uno, dos), (1, 2));
        t.con(uno, |c| c.confirmar(&utf16("uno"))).unwrap();
        t.con(dos, |c| c.componer(&utf16("dos"))).unwrap();
        t.con(uno, |c| c.confirmar(&utf16("!"))).unwrap();
        assert_eq!(leer(&t, uno), Ok(utf16("uno!")));
        assert_eq!(leer(&t, dos), Ok(utf16("dos")));
        t.soltar(uno).unwrap();
        assert_eq!(leer(&t, dos), Ok(utf16("dos")));
    }

    #[test]
    fn un_numero_soltado_es_argumento_invalido() {
        let t = Tabla::nueva();
        let id = t.crear().unwrap();
        t.soltar(id).unwrap();
        assert_eq!(leer(&t, id), Err(Codigo::ArgumentoInvalido));
        assert_eq!(t.soltar(id), Err(Codigo::ArgumentoInvalido));
        for otro in [0, -1, 99, i64::MIN, i64::MAX] {
            assert_eq!(leer(&t, otro), Err(Codigo::ArgumentoInvalido));
            assert_eq!(t.soltar(otro), Err(Codigo::ArgumentoInvalido));
        }
        // El número no se repite: una orden tardía no llega al campo siguiente.
        assert_eq!(t.crear(), Ok(2));
        assert_eq!(leer(&t, id), Err(Codigo::ArgumentoInvalido));
    }

    #[test]
    fn el_campo_33_se_rechaza() {
        assert_eq!(MAX_CAMPOS, 32);
        let t = Tabla::nueva();
        let ids: Vec<i64> = (0..32).map(|_| t.crear().unwrap()).collect();
        assert_eq!(t.crear(), Err(Codigo::ArgumentoInvalido));
        t.soltar(ids[0]).unwrap();
        // El rechazo no gasta ningún número.
        assert_eq!(t.crear(), Ok(33));
        assert_eq!(t.crear(), Err(Codigo::ArgumentoInvalido));
    }

    #[test]
    fn el_error_de_la_operacion_llega_tal_cual() {
        let t = Tabla::nueva();
        let id = t.crear().unwrap();
        let r: Result<(), Codigo> = t.con(id, |_| Err(Codigo::SinMemoria));
        assert_eq!(r, Err(Codigo::SinMemoria));
    }

    /// Mientras se usa un campo, la tabla está libre: se puede usar otro o soltar el mismo.
    #[test]
    fn con_suelta_la_tabla_antes_de_usar_el_campo() {
        let t = Tabla::nueva();
        let id = t.crear().unwrap();
        t.con(id, |c| {
            // `try_lock` y no `crear()`: si la tabla siguiera tomada, esto falla en vez de esperar para siempre.
            assert!(t.0.try_lock().is_ok());
            t.soltar(id)?;
            c.confirmar(&utf16("tarde"))
        })
        .unwrap();
        assert_eq!(leer(&t, id), Err(Codigo::ArgumentoInvalido));
    }

    /// `con` dentro de `con` falla con un código y no espera: con el mismo campo se bloquearía, y con otro, dos hilos
    /// podrían esperarse. Se comprueba en otro hilo y con un plazo, para que un bloqueo sea un fallo y no una espera.
    #[test]
    fn con_dentro_de_con_da_interno_y_no_se_bloquea() {
        static TABLA: Tabla = Tabla::nueva();
        let (avisa, espera) = std::sync::mpsc::channel();
        std::thread::spawn(move || {
            let (uno, otro) = (TABLA.crear().unwrap(), TABLA.crear().unwrap());
            let dentro = |id| TABLA.con(uno, |_| Ok(TABLA.con(id, |_| Ok(())))).unwrap();
            let r = (dentro(otro), dentro(uno));
            // La marca se quita al salir, también con un error o con un *panic*.
            assert_eq!(
                TABLA.con(uno, |_| Err::<(), _>(Codigo::SinMemoria)),
                Err(Codigo::SinMemoria)
            );
            let panico = catch_unwind(AssertUnwindSafe(|| {
                TABLA.con(uno, |_| -> Result<(), Codigo> { panic!("prueba") })
            }));
            assert!(panico.is_err());
            assert_eq!(TABLA.con(otro, |_| Ok(())), Ok(()));
            avisa.send(r).unwrap();
        });
        let r = espera.recv_timeout(std::time::Duration::from_secs(20));
        assert_eq!(r, Ok((Err(Codigo::Interno), Err(Codigo::Interno))));
    }

    #[test]
    fn un_cerrojo_envenenado_da_interno() {
        let t = Tabla::nueva();
        let (roto, sano) = (t.crear().unwrap(), t.crear().unwrap());
        let panico = catch_unwind(AssertUnwindSafe(|| {
            t.con(roto, |_| -> Result<(), Codigo> { panic!("prueba") })
        }));
        assert!(panico.is_err());
        assert_eq!(leer(&t, roto), Err(Codigo::Interno));
        // Solo ese campo: el otro sigue, y el roto se puede soltar (y se borra).
        assert_eq!(leer(&t, sano), Ok(vec![]));
        assert_eq!(t.soltar(roto), Ok(()));
        assert_eq!(leer(&t, roto), Err(Codigo::ArgumentoInvalido));

        let panico = catch_unwind(AssertUnwindSafe(|| {
            let _tabla = t.0.lock().unwrap();
            panic!("prueba")
        }));
        assert!(panico.is_err());
        assert_eq!(t.crear(), Err(Codigo::Interno));
        assert_eq!(leer(&t, sano), Err(Codigo::Interno));
        assert_eq!(t.soltar(sano), Err(Codigo::Interno));
    }

    #[test]
    fn varios_hilos_a_la_vez() {
        static TABLA: Tabla = Tabla::nueva();
        let comun = TABLA.crear().unwrap();
        std::thread::scope(|s| {
            for h in 0..4u16 {
                s.spawn(move || {
                    let propio = TABLA.crear().unwrap();
                    for _ in 0..25 {
                        TABLA.con(comun, |c| c.confirmar(&[0x61])).unwrap();
                        TABLA.con(propio, |c| c.confirmar(&[0x30 + h])).unwrap();
                    }
                    assert_eq!(leer(&TABLA, propio), Ok(vec![0x30 + h; 25]));
                    TABLA.soltar(propio).unwrap();
                });
            }
        });
        assert_eq!(leer(&TABLA, comun), Ok(vec![0x61; 100]));
    }

    #[derive(Clone, Debug)]
    enum Orden {
        Confirmar(Vec<u16>),
        Componer(Vec<u16>),
        Terminar,
        Borrar(usize, bool),
        Vaciar,
    }

    /// Lo mismo escrito de otra manera: la composición aparte, y borrar es quitar del final carácter a carácter.
    #[derive(Default)]
    struct Modelo {
        texto: Vec<u16>,
        composicion: Vec<u16>,
    }

    impl Modelo {
        fn todo(&self) -> Vec<u16> {
            [self.texto.as_slice(), &self.composicion].concat()
        }

        /// Da si se acepta, como `Ok` o `ArgumentoInvalido`.
        fn aplicar(&mut self, orden: &Orden) -> Result<(), Codigo> {
            match orden {
                Orden::Confirmar(u) | Orden::Componer(u) => {
                    if self.texto.len() + u.len() > TOPE {
                        return Err(Codigo::ArgumentoInvalido);
                    }
                    self.composicion.clone_from(u);
                    if matches!(orden, Orden::Confirmar(_)) {
                        self.texto.append(&mut self.composicion);
                    }
                }
                Orden::Terminar => self.texto.append(&mut self.composicion),
                Orden::Borrar(n, en_puntos) => {
                    let mut faltan = *n;
                    while faltan > 0 {
                        let Some(ultima) = self.texto.pop() else {
                            break;
                        };
                        let mut gasta = 1;
                        if (0xDC00..0xE000).contains(&ultima)
                            && matches!(self.texto.last(), Some(0xD800..0xDC00))
                        {
                            self.texto.pop();
                            gasta = if *en_puntos { 1 } else { 2 };
                        }
                        faltan = faltan.saturating_sub(gasta);
                    }
                }
                Orden::Vaciar => *self = Self::default(),
            }
            Ok(())
        }
    }

    /// Letras y muchos sustitutos, para que salgan pares, mitades sueltas y pares que se juntan al borrar.
    fn unidades(largo: impl Into<prop::collection::SizeRange>) -> impl Strategy<Value = Vec<u16>> {
        let unidad = prop_oneof![
            2 => 0x20u16..0x100,
            2 => 0xD800u16..0xDC00,
            2 => 0xDC00u16..0xE000,
            1 => any::<u16>(),
        ];
        prop::collection::vec(unidad, largo)
    }

    fn orden() -> impl Strategy<Value = Orden> {
        // Los largos, de una vez en cuando, llegan al tope.
        let escrito =
            || prop_oneof![9 => unidades(0..8), 1 => (1000usize..3000).prop_map(|n| vec![0x61; n])];
        prop_oneof![
            4 => escrito().prop_map(Orden::Confirmar),
            4 => escrito().prop_map(Orden::Componer),
            1 => Just(Orden::Terminar),
            4 => (0usize..6, any::<bool>()).prop_map(|(n, p)| Orden::Borrar(n, p)),
            1 => (any::<usize>(), any::<bool>()).prop_map(|(n, p)| Orden::Borrar(n, p)),
            1 => Just(Orden::Vaciar),
        ]
    }

    proptest! {
        #![proptest_config(ProptestConfig::with_cases(2000))]
        #[test]
        fn hace_lo_mismo_que_el_modelo(ordenes in prop::collection::vec(orden(), 0..40)) {
            let mut campo = Campo::nuevo();
            let mut modelo = Modelo::default();
            for o in &ordenes {
                let r = match o {
                    Orden::Confirmar(u) => campo.confirmar(u),
                    Orden::Componer(u) => campo.componer(u),
                    Orden::Terminar => { campo.terminar(); Ok(()) }
                    Orden::Borrar(n, p) => { campo.borrar(*n, *p); Ok(()) }
                    Orden::Vaciar => { campo.vaciar(); Ok(()) }
                };
                prop_assert_eq!(r, modelo.aplicar(o));
                let todo = modelo.todo();
                prop_assert_eq!(campo.unidades(), &todo[..]);
                prop_assert_eq!(campo.largo(false), todo.len());
                prop_assert_eq!(campo.largo(true), char::decode_utf16(todo).count());
            }
        }
    }
}
