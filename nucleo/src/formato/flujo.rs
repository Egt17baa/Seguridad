// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Un archivo cifrado por registros (`encryptStream` y `decryptStream` de `crypto/FileCrypto.kt`), por lotes.
//!
//! Es la construcción STREAM: el nombre es el registro 0 y los datos van detrás en registros de [`REGISTRO`] bytes, cada
//! uno sellado con el *nonce* prefijo (7) ‖ contador (4, *big-endian*) ‖ último (1). Así se ve un archivo cortado, con
//! registros cambiados de sitio o con uno de más.
//!
//! Un [`Flujo`] va siempre hacia delante: el nombre, los lotes y el último. Cada paso lo deja terminado hasta que acaba
//! bien, así que tras un error ya no procesa nada, y un lote que falla no entrega ni un byte.
//!
//! Los archivos para un contacto (`crypto/pk/FileMessage.kt`) van igual, con dos diferencias: ningún registro de datos va marcado como
//! el último, sino uno más que los cierra ([`Flujo::cerrar`]), y pueden llevar una firma de todo ([`Firma`]).

use core::mem::replace;

use sha2::{Digest, Sha512};
use zeroize::{Zeroize, Zeroizing};

use super::cabecera::PREFIJO;
use crate::error::Codigo;
use crate::prim::aead::{Alg, Preparado};
use crate::prim::reservar;

/// Los datos de un registro (`CHUNK_BYTES`). Con Miri, menos: sus tests tardarían demasiado, y ninguno depende del tamaño.
pub(crate) const REGISTRO: usize = if cfg!(miri) { 1024 } else { 64 * 1024 };
/// Los registros que admite un lote: 1 MiB, lo más que prevé el plan (R14-8).
pub(crate) const REGISTROS_MAXIMO: usize = 16;
/// Lo más que mide el nombre (`MAX_FILE_NAME_BYTES`).
const NOMBRE_MAXIMO: usize = 1024;

/// De qué archivo es un [`Flujo`]. Las dos clases comparten la tabla de manejadores, y cada entrada del puente dice la suya.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum De {
    /// Un `.sgenc` con contraseña o clave.
    Sgenc,
    /// Un `.sgenc` para un contacto.
    Contacto,
}

impl De {
    /// Lo más que mide el registro 0 en claro. El de un contacto lleva además la marca y la clave de quien firma.
    fn registro_0(self) -> usize {
        match self {
            Self::Sgenc => NOMBRE_MAXIMO,
            Self::Contacto => 1 + 32 + NOMBRE_MAXIMO,
        }
    }
}

/// Hacia dónde va un [`Flujo`].
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub(crate) enum Sentido {
    /// De los datos al archivo.
    Cifrar,
    /// Del archivo a los datos.
    Abrir,
}

/// La firma de un archivo para un contacto, a medias: lo que lleva firmado hasta ahora y de quién es la clave. Qué es lo primero que se
/// firma y qué se hace con ella lo sabe `pk/archivo.rs`; aquí solo entran los datos.
pub(crate) struct Firma {
    /// `None` al abrir, hasta que el registro 0 lo dice.
    pub(crate) ed: Option<[u8; 32]>,
    /// `None` cuando ya se ha sacado para firmar: nada más entra en él.
    pub(crate) resumen: Option<Sha512>,
}

impl Firma {
    /// Lo siguiente, en claro.
    pub(crate) fn datos(&mut self, datos: &[u8]) -> Result<(), Codigo> {
        self.resumen
            .as_mut()
            .ok_or(Codigo::ArgumentoInvalido)?
            .update(datos);
        Ok(())
    }
}

/// Lo siguiente que espera un [`Flujo`].
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum Paso {
    /// El registro 0.
    Nombre,
    /// El registro de datos con este contador.
    Datos(u32),
    /// Solo el registro final, con este contador: ya ha pasado el último de los datos de uno para un contacto.
    Final(u32),
    /// Nada: ya pasó el último, o algo falló.
    Terminado,
}

/// Con qué se sella o se abre cada registro: lo que no cambia de uno a otro.
struct Sellos {
    sentido: Sentido,
    preparado: Preparado,
    prefijo: [u8; PREFIJO],
    /// La cabecera del archivo, los datos asociados de todos los registros.
    aad: Vec<u8>,
}

/// Un archivo a medio cifrar o abrir. Dentro van las claves expandidas, que se borran al soltarlo, y nunca los datos de un
/// lote ya entregado.
pub(crate) struct Flujo {
    de: De,
    sellos: Sellos,
    etiquetas: usize,
    paso: Paso,
    /// Los búferes de un lote, uno por registro: se reservan una vez, cuando hacen falta, y cada lote los deja a cero.
    registros: Vec<Zeroizing<Vec<u8>>>,
    /// Solo en uno para un contacto: lo que se firma de él, que son sus datos en claro y lo que va delante.
    firma: Option<Firma>,
}

impl Flujo {
    /// Un flujo que empieza. `aad` es la cabecera tal como está en el archivo.
    pub(crate) fn nuevo(
        de: De,
        sentido: Sentido,
        alg: Alg,
        clave: &[u8; 32],
        prefijo: [u8; PREFIJO],
        aad: &[u8],
    ) -> Result<Self, Codigo> {
        let preparado = Preparado::nuevo(alg, clave)?;
        let mut propia = Vec::new();
        reservar(&mut propia, aad.len())?;
        propia.extend_from_slice(aad);
        Ok(Self {
            de,
            sellos: Sellos {
                sentido,
                preparado,
                prefijo,
                aad: propia,
            },
            etiquetas: alg.etiquetas(),
            paso: Paso::Nombre,
            registros: Vec::new(),
            firma: None,
        })
    }

    /// Desde aquí, los datos que pasen van también a `firma`.
    pub(crate) fn firmar(&mut self, firma: Firma) {
        self.firma = Some(firma);
    }

    /// Lo que se firma, si se firma.
    pub(crate) fn firma(&mut self) -> &mut Option<Firma> {
        &mut self.firma
    }

    pub(crate) fn sentido(&self) -> Sentido {
        self.sellos.sentido
    }

    /// Si es de un contacto y ha pasado el registro 0: lo que pide [`Flujo::cerrar`].
    pub(crate) fn se_puede_cerrar(&self) -> bool {
        self.de == De::Contacto && matches!(self.paso, Paso::Datos(_) | Paso::Final(_))
    }

    /// Lo deja como tras un error.
    pub(crate) fn terminar(&mut self) {
        self.paso = Paso::Terminado;
    }

    /// Lo que toca, para una entrada de `de`: con otra clase es [`Codigo::ArgumentoInvalido`] y el flujo no cambia. Si la
    /// clase es la suya, queda terminado hasta que quien lo pide diga cuál es el paso siguiente.
    fn tomar(&mut self, de: De) -> Result<Paso, Codigo> {
        if self.de == de {
            Ok(replace(&mut self.paso, Paso::Terminado))
        } else {
            Err(Codigo::ArgumentoInvalido)
        }
    }

    /// El registro 0: sella `nombre`, o abre el sellado. No se mira si es UTF-8. Uno de más de [`De::registro_0`] bytes es
    /// [`Codigo::ArgumentoInvalido`] al sellar y [`Codigo::Autenticacion`] al abrir, como uno más corto que sus etiquetas.
    pub(crate) fn nombre(&mut self, de: De, nombre: &[u8]) -> Result<Zeroizing<Vec<u8>>, Codigo> {
        let Paso::Nombre = self.tomar(de)? else {
            return Err(Codigo::ArgumentoInvalido);
        };
        let (maximo, sitio, largo_malo) = match self.sellos.sentido {
            Sentido::Cifrar => (de.registro_0(), self.etiquetas, Codigo::ArgumentoInvalido),
            Sentido::Abrir => (de.registro_0() + self.etiquetas, 0, Codigo::Autenticacion),
        };
        if nombre.len() > maximo {
            return Err(largo_malo);
        }
        let mut buf = Zeroizing::new(Vec::new());
        reservar(&mut buf, nombre.len() + sitio)?;
        buf.extend_from_slice(nombre);
        self.sellos.pasar(0, false, &mut buf)?;
        self.paso = Paso::Datos(1);
        Ok(buf)
    }

    /// Los `largo` bytes siguientes, en registros; da cuántos salen. Si no es el `ultimo`, son registros enteros (al abrir,
    /// con sus etiquetas); si lo es, el que queda puede ser corto, y al cifrar, vacío. Lo que no cumpla eso, más de
    /// [`REGISTROS_MAXIMO`] registros o un `sitio` donde no cabe lo que sale es [`Codigo::ArgumentoInvalido`].
    ///
    /// En uno para un contacto, `ultimo` es que no hay más datos: el registro no se marca, no puede ir vacío
    /// ([`Codigo::Danado`] al abrir) y detrás solo cabe [`Flujo::cerrar`], que también vale sin haber dado un `ultimo`.
    ///
    /// `leer(en, n, buf)` añade a `buf` los `n` bytes que hay desde `en`, y `escribir(en, datos)` deja `datos` desde `en`.
    /// No se escribe nada hasta que todos los registros del lote han salido bien: ningún byte de un registro sin
    /// autenticar llega a `escribir`, y la entrada y la salida pueden ser el mismo array.
    pub(crate) fn lote(
        &mut self,
        largo: usize,
        ultimo: bool,
        sitio: usize,
        leer: impl FnMut(usize, usize, &mut Vec<u8>) -> Result<(), Codigo>,
        escribir: impl FnMut(usize, &[u8]) -> Result<(), Codigo>,
    ) -> Result<usize, Codigo> {
        let Paso::Datos(contador) = self.tomar(self.de)? else {
            return Err(Codigo::ArgumentoInvalido);
        };
        let r = self.registros(contador, largo, ultimo, sitio, leer, escribir);
        // Bien o mal, aquí no se queda nada. `zeroize` de un `Vec` pone a cero toda su capacidad.
        self.registros.iter_mut().for_each(Zeroize::zeroize);
        let (salen, siguiente) = r?;
        self.paso = siguiente;
        Ok(salen)
    }

    /// El registro final de uno para un contacto, que es el único marcado como último: sella o abre `buf` en su sitio (al sellar, con
    /// el de la etiqueta ya reservado). Con otra clase es [`Codigo::ArgumentoInvalido`] y el flujo no cambia.
    pub(crate) fn cerrar(&mut self, buf: &mut Vec<u8>) -> Result<(), Codigo> {
        let (Paso::Datos(contador) | Paso::Final(contador)) = self.tomar(De::Contacto)? else {
            return Err(Codigo::ArgumentoInvalido);
        };
        self.sellos.pasar(contador, true, buf)
    }

    /// El cuerpo de [`Flujo::lote`]: cuántos bytes salen y el paso siguiente.
    fn registros(
        &mut self,
        mut contador: u32,
        largo: usize,
        ultimo: bool,
        sitio: usize,
        mut leer: impl FnMut(usize, usize, &mut Vec<u8>) -> Result<(), Codigo>,
        mut escribir: impl FnMut(usize, &[u8]) -> Result<(), Codigo>,
    ) -> Result<(usize, Paso), Codigo> {
        let entero = match self.sellos.sentido {
            Sentido::Cifrar => REGISTRO,
            Sentido::Abrir => REGISTRO + self.etiquetas,
        };
        let marca = ultimo && self.de == De::Sgenc;
        // El que va marcado puede no traer nada, y aun así es un registro.
        let cuantos = largo.div_ceil(entero).max(usize::from(marca));
        if cuantos == 0 || cuantos > REGISTROS_MAXIMO || (!ultimo && !largo.is_multiple_of(entero))
        {
            return Err(Codigo::ArgumentoInvalido);
        }
        let todas = cuantos * self.etiquetas;
        let salen = match self.sellos.sentido {
            Sentido::Cifrar => largo + todas,
            Sentido::Abrir => largo.saturating_sub(todas),
        };
        if salen > sitio {
            return Err(Codigo::ArgumentoInvalido);
        }
        // Un registro de datos vacío no lo hace nadie: sería otra forma de escribir el mismo archivo.
        if self.de == De::Contacto
            && self.sellos.sentido == Sentido::Abrir
            && largo - (cuantos - 1) * entero <= self.etiquetas
        {
            return Err(Codigo::Danado);
        }
        let faltan = cuantos.saturating_sub(self.registros.len());
        if faltan > 0 {
            reservar(&mut self.registros, faltan)?;
            for _ in 0..faltan {
                let mut buf = Zeroizing::new(Vec::new());
                reservar(&mut buf, REGISTRO + self.etiquetas)?;
                self.registros.push(buf);
            }
        }
        for i in 0..cuantos {
            let en = i * entero;
            let es_el_ultimo = marca && i + 1 == cuantos;
            let buf = &mut self.registros[i];
            leer(en, entero.min(largo - en), buf)?;
            if let (Some(firma), Sentido::Cifrar) = (&mut self.firma, self.sellos.sentido) {
                firma.datos(buf)?;
            }
            self.sellos.pasar(contador, es_el_ultimo, buf)?;
            if let (Some(firma), Sentido::Abrir) = (&mut self.firma, self.sellos.sentido) {
                firma.datos(buf)?;
            }
            if !es_el_ultimo {
                contador = contador_siguiente(contador)?;
            }
        }
        let mut en = 0;
        for buf in &self.registros[..cuantos] {
            escribir(en, buf)?;
            en += buf.len();
        }
        let siguiente = match (ultimo, self.de) {
            (false, _) => Paso::Datos(contador),
            (true, De::Sgenc) => Paso::Terminado,
            (true, De::Contacto) => Paso::Final(contador),
        };
        Ok((en, siguiente))
    }
}

impl Sellos {
    /// Sella o abre `buf` como el registro `contador`.
    fn pasar(&self, contador: u32, ultimo: bool, buf: &mut Vec<u8>) -> Result<(), Codigo> {
        let nonce = nonce(self.prefijo, contador, ultimo);
        match self.sentido {
            Sentido::Cifrar => self.preparado.sellar_en(&nonce, &self.aad, buf),
            Sentido::Abrir => self.preparado.abrir_en(&nonce, &self.aad, buf),
        }
    }
}

/// El contador del registro de detrás, que nunca vuelve a empezar. Como en la 2.1.2, `u32::MAX` no se usa:
/// [`Codigo::DemasiadoGrande`].
fn contador_siguiente(contador: u32) -> Result<u32, Codigo> {
    match contador.checked_add(1) {
        None | Some(u32::MAX) => Err(Codigo::DemasiadoGrande),
        Some(siguiente) => Ok(siguiente),
    }
}

/// El *nonce* de un registro: prefijo, contador y si es el último.
fn nonce(prefijo: [u8; PREFIJO], contador: u32, ultimo: bool) -> [u8; 12] {
    let mut n = [0; 12];
    let (a, resto) = n.split_at_mut(PREFIJO);
    a.copy_from_slice(&prefijo);
    resto[..4].copy_from_slice(&contador.to_be_bytes());
    resto[4] = u8::from(ultimo);
    n
}

#[cfg(test)]
mod tests {
    use zeroize::Zeroizing;

    use super::{De, Flujo, Paso, REGISTRO, REGISTROS_MAXIMO, Sentido, nonce};
    use crate::asignador::pruebas::borrados;
    use crate::error::Codigo;
    use crate::prim::aead::{Alg, sellar};
    use crate::prim::fallos;

    const CLAVE: [u8; 32] = [3; 32];
    const PREFIJO: [u8; 7] = [1, 2, 3, 4, 5, 6, 7];
    const AAD: &[u8] = b"una cabecera";
    const SELLADO: usize = REGISTRO + 16;

    fn flujo(sentido: Sentido) -> Flujo {
        Flujo::nuevo(
            De::Sgenc,
            sentido,
            Alg::ChaCha20Poly1305,
            &CLAVE,
            PREFIJO,
            AAD,
        )
        .expect("se crea")
    }

    /// Uno que ya ha pasado el nombre.
    fn en_los_datos(sentido: Sentido, contador: u32) -> Flujo {
        let mut f = flujo(sentido);
        f.paso = Paso::Datos(contador);
        f
    }

    /// Un lote sobre un `Vec`: lo que sale, y nada a medias si falla.
    fn lote(f: &mut Flujo, entra: &[u8], ultimo: bool) -> Result<Vec<u8>, Codigo> {
        let mut sale = Vec::new();
        let n = f.lote(
            entra.len(),
            ultimo,
            usize::MAX,
            |en, n, buf| {
                buf.extend_from_slice(&entra[en..en + n]);
                Ok(())
            },
            |en, datos| {
                assert_eq!(en, sale.len());
                sale.extend_from_slice(datos);
                Ok(())
            },
        );
        if n.is_err() {
            assert!(sale.is_empty(), "un lote que falla no entrega nada");
        }
        n.map(|n| {
            assert_eq!(n, sale.len());
            sale
        })
    }

    /// El registro `contador` de `datos`, sin el flujo.
    fn registro(contador: u32, ultimo: bool, datos: &[u8]) -> Vec<u8> {
        sellar(
            Alg::ChaCha20Poly1305,
            &CLAVE,
            &nonce(PREFIJO, contador, ultimo),
            AAD,
            datos,
        )
        .expect("sella")
    }

    #[test]
    fn el_nonce_es_prefijo_contador_y_ultimo() {
        assert_eq!(
            nonce(PREFIJO, 0x0102_0304, true),
            [1, 2, 3, 4, 5, 6, 7, 1, 2, 3, 4, 1]
        );
        assert_eq!(
            nonce(PREFIJO, 0, false),
            [1, 2, 3, 4, 5, 6, 7, 0, 0, 0, 0, 0]
        );
    }

    #[test]
    fn ida_y_vuelta_por_lotes() {
        let datos: Vec<u8> = (0..2 * REGISTRO + 9)
            .map(|i| u8::try_from(i % 251).expect("cabe"))
            .collect();
        let mut c = flujo(Sentido::Cifrar);
        let nombre = c.nombre(De::Sgenc, b"a.txt").expect("sella el nombre");
        assert_eq!(*nombre, registro(0, false, b"a.txt"));
        let mut sellado = lote(&mut c, &datos[..2 * REGISTRO], false).expect("dos enteros");
        sellado.extend(lote(&mut c, &datos[2 * REGISTRO..], true).expect("el último"));
        let espera = [
            registro(1, false, &datos[..REGISTRO]),
            registro(2, false, &datos[REGISTRO..2 * REGISTRO]),
            registro(3, true, &datos[2 * REGISTRO..]),
        ]
        .concat();
        assert!(sellado == espera, "los bytes de los registros sueltos");
        // Con otro reparto en lotes, lo mismo.
        for primero in [1, 2] {
            let mut a = flujo(Sentido::Abrir);
            assert_eq!(*a.nombre(De::Sgenc, &nombre).expect("abre"), b"a.txt");
            let (x, y) = sellado.split_at(primero * SELLADO);
            let mut claro = lote(&mut a, x, false).expect("abre");
            claro.extend(lote(&mut a, y, true).expect("abre"));
            assert!(claro == datos);
        }
    }

    #[test]
    fn contador_agotado() {
        for sentido in [Sentido::Cifrar, Sentido::Abrir] {
            let empieza = u32::MAX - 2;
            let entra = |contador, ultimo| match sentido {
                Sentido::Cifrar => vec![0; REGISTRO],
                Sentido::Abrir => registro(contador, ultimo, &vec![0; REGISTRO]),
            };
            // Quedan dos: el segundo solo puede ser el último.
            let mut f = en_los_datos(sentido, empieza);
            lote(&mut f, &entra(empieza, false), false).expect("queda uno");
            lote(&mut f, &entra(u32::MAX - 1, true), true).expect("el último posible");
            let mut f = en_los_datos(sentido, empieza);
            lote(&mut f, &entra(empieza, false), false).expect("queda uno");
            assert_eq!(
                lote(&mut f, &entra(u32::MAX - 1, false), false),
                Err(Codigo::DemasiadoGrande)
            );
            assert_eq!(lote(&mut f, &[], true), Err(Codigo::ArgumentoInvalido));
            // También a mitad de un lote, que no entrega nada.
            let mut f = en_los_datos(sentido, empieza);
            let tres = [
                entra(empieza, false),
                entra(u32::MAX - 1, false),
                entra(u32::MAX, true),
            ];
            assert_eq!(
                lote(&mut f, &tres.concat(), true),
                Err(Codigo::DemasiadoGrande)
            );
        }
    }

    /// I-1: otra clase, un paso fuera de orden, y nada después del último ni de un fallo.
    #[test]
    fn cada_entrada_mira_la_clase_y_el_estado() {
        const MAL: Codigo = Codigo::ArgumentoInvalido;
        let nada = |f: &mut Flujo| f.lote(0, true, 100, |_, _, _| Ok(()), |_, _| Ok(()));
        for sentido in [Sentido::Cifrar, Sentido::Abrir] {
            let nombre: &[u8] = match sentido {
                Sentido::Cifrar => b"a",
                Sentido::Abrir => &registro(0, false, b"a"),
            };
            // La clase: con otra no pasa nada, y el flujo sigue donde estaba.
            let mut f = flujo(sentido);
            assert_eq!(f.nombre(De::Contacto, nombre).map(|_| ()), Err(MAL));
            f.nombre(De::Sgenc, nombre).expect("sigue en el nombre");
            assert!(!f.se_puede_cerrar());
            assert_eq!(f.cerrar(&mut Vec::with_capacity(16)), Err(MAL));
            assert_eq!(f.paso, Paso::Datos(1));
            // El orden: los datos antes del nombre, y el nombre dos veces.
            let mut f = flujo(sentido);
            assert_eq!(nada(&mut f), Err(MAL));
            assert_eq!(f.nombre(De::Sgenc, nombre).map(|_| ()), Err(MAL));
            let mut f = flujo(sentido);
            f.nombre(De::Sgenc, nombre).expect("una vez");
            assert_eq!(f.nombre(De::Sgenc, nombre).map(|_| ()), Err(MAL));
            assert_eq!(nada(&mut f), Err(MAL));
        }
        // Tras el último.
        let mut f = en_los_datos(Sentido::Cifrar, 1);
        lote(&mut f, b"x", true).expect("el último");
        assert_eq!(lote(&mut f, b"x", true), Err(MAL));
        // Tras un registro que no autentica, ni el bueno.
        let mut f = en_los_datos(Sentido::Abrir, 1);
        assert_eq!(
            lote(&mut f, &registro(2, true, b"x"), true),
            Err(Codigo::Autenticacion)
        );
        assert_eq!(lote(&mut f, &registro(1, true, b"x"), true), Err(MAL));
    }

    #[test]
    fn largos_que_no_valen() {
        const MAL: Codigo = Codigo::ArgumentoInvalido;
        for (entero, sentido) in [(REGISTRO, Sentido::Cifrar), (SELLADO, Sentido::Abrir)] {
            for (largo, ultimo) in [
                (0, false),
                (1, false),
                (entero - 1, false),
                (entero + 1, false),
                ((REGISTROS_MAXIMO + 1) * entero, false),
                (REGISTROS_MAXIMO * entero + 1, true),
                (usize::MAX, true),
            ] {
                let mut f = en_los_datos(sentido, 1);
                let r = f.lote(
                    largo,
                    ultimo,
                    usize::MAX,
                    |_, _, _| panic!("no lee"),
                    |_, _| panic!("no escribe"),
                );
                assert_eq!(r, Err(MAL), "{sentido:?}, {largo}, {ultimo}");
                assert!(f.registros.is_empty(), "nada reservado");
            }
        }
        // El sitio justo, y uno menos.
        for (sitio, espera) in [(17, Ok(17)), (16, Err(MAL))] {
            let mut f = en_los_datos(Sentido::Cifrar, 1);
            let leer = |_, _, buf: &mut Vec<u8>| {
                buf.push(1);
                Ok(())
            };
            assert_eq!(f.lote(1, true, sitio, leer, |_, _| Ok(())), espera);
        }
        // Un resto más corto que su etiqueta.
        for resto in [0, 1, 15] {
            let mut f = en_los_datos(Sentido::Abrir, 1);
            let mut entra = registro(1, false, &vec![0; REGISTRO]);
            entra.resize(SELLADO + resto, 0);
            assert_eq!(lote(&mut f, &entra, true), Err(Codigo::Autenticacion));
        }
        // El nombre.
        for (n, espera) in [(0, Ok(16)), (1024, Ok(1040)), (1025, Err(MAL))] {
            let r = flujo(Sentido::Cifrar).nombre(De::Sgenc, &vec![b'n'; n]);
            assert_eq!(r.map(|b| b.len()), espera);
        }
        for (n, espera) in [
            (0, Ok(0)),
            (1024, Ok(1024)),
            (1025, Err(Codigo::Autenticacion)),
        ] {
            let r = flujo(Sentido::Abrir).nombre(De::Sgenc, &registro(0, false, &vec![b'n'; n]));
            assert_eq!(r.map(|b| b.len()), espera);
        }
        let r = flujo(Sentido::Abrir).nombre(De::Sgenc, &[0; 15]);
        assert_eq!(r.map(|_| ()), Err(Codigo::Autenticacion));
    }

    /// Los bytes de todo el bloque de un búfer del flujo, también los de detrás del final.
    fn bloque(b: &Zeroizing<Vec<u8>>) -> &[u8] {
        // SAFETY: el puntero y la capacidad son los del propio `Vec`, prestado mientras vive el resultado, y `zeroize` (al
        // final de cada lote) ha escrito toda la capacidad, así que está iniciada.
        unsafe { core::slice::from_raw_parts(b.as_ptr(), b.capacity()) }
    }

    #[test]
    fn el_flujo_borra_al_soltarse() {
        let entra = [
            registro(1, false, &vec![0xAB; REGISTRO]),
            registro(2, true, b"fin"),
        ]
        .concat();
        let mut f = en_los_datos(Sentido::Abrir, 1);
        lote(&mut f, &entra, true).expect("abre");
        // Entre dos llamadas no queda nada en claro, y los búferes siguen reservados.
        assert_eq!(f.registros.len(), 2);
        for b in &f.registros {
            assert!(b.is_empty() && b.capacity() == SELLADO);
            assert!(bloque(b).iter().all(|&b| b == 0));
        }
        // Tampoco si el segundo falla con el primero ya abierto.
        let mut malo = entra.clone();
        malo[SELLADO] ^= 1;
        let mut f2 = en_los_datos(Sentido::Abrir, 1);
        assert_eq!(lote(&mut f2, &malo, true), Err(Codigo::Autenticacion));
        assert!(bloque(&f2.registros[0]).iter().all(|&b| b == 0));
        // Al soltarlo, el asignador pone a cero las claves expandidas, la cabecera y los búferes.
        let todo = f.sellos.preparado.ocupa() + AAD.len() + 2 * SELLADO;
        let antes = borrados();
        drop(f);
        assert!(borrados() - antes >= todo, "{}", borrados() - antes);
    }

    #[test]
    fn sin_memoria() {
        let nuevo = || {
            Flujo::nuevo(
                De::Sgenc,
                Sentido::Cifrar,
                Alg::Cascada,
                &CLAVE,
                PREFIJO,
                AAD,
            )
        };
        for n in 1..=2 {
            fallos::fallar_la(n);
            assert!(matches!(nuevo(), Err(Codigo::SinMemoria)), "{n}");
        }
        // Los búferes del primer lote: la lista y los dos registros. El segundo lote ya no reserva.
        for n in 1..=3 {
            let mut f = en_los_datos(Sentido::Cifrar, 1);
            fallos::fallar_la(n);
            assert_eq!(
                lote(&mut f, &vec![0; REGISTRO + 1], true),
                Err(Codigo::SinMemoria)
            );
        }
        fallos::fallar_la(0);
        let mut f = en_los_datos(Sentido::Cifrar, 1);
        lote(&mut f, &vec![0; REGISTRO], false).expect("reserva");
        fallos::fallar_la(1);
        assert!(lote(&mut f, &vec![0; REGISTRO], false).is_ok());
        fallos::fallar_la(0);
    }
}
