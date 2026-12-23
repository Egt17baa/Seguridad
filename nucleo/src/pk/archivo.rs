// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Un archivo cifrado para un contacto (`encryptFileFor` y `decryptFileFor` de `crypto/pk/FileMessage.kt`, donde está el formato).
//!
//! Es un [`Flujo`] cuya clave sale del secreto de HPKE. El registro 0 lleva una marca, si va firmado la clave de quien firma, y el
//! nombre. Los de datos no van nunca marcados como el último: lo es solo el final, vacío o con la firma. Hasta que
//! [`cerrar`] vuelve bien no se sabe si el archivo está entero ni si la firma vale.

use sha2::{Digest, Sha512};
use zeroize::Zeroizing;

use super::firma::{es_clave, verificar_ph};
use super::hpke::{ENC, enviar};
use super::identidad::Identidad;
use super::mensaje::Destinatario;
use super::{CABECERA, Tipo, cabecera, comprobar_cabecera};
use crate::error::Codigo;
use crate::formato::cabecera::PREFIJO;
use crate::formato::flujo::{De, Firma, Flujo, Sentido};
use crate::prim::aead::{Alg, ETIQUETA};
use crate::prim::reservar;

const INFO: &[u8] = b"seguridad-file-v1";

/// Para qué se saca la clave del secreto.
const CLAVE: &[u8] = b"seguridad-file-key-v1";

/// El contexto de Ed25519ph. No es el de un `.sgsig`: una firma de uno no vale en el otro.
const CONTEXTO: &[u8] = b"seguridad-file-msg-sig-v1";

/// La marca de un archivo firmado. La de uno sin firmar es 0, y no hay otras.
const FIRMADO: u8 = 1;

const FIRMA: usize = 64;

/// La cabecera, la encapsulación y el prefijo de los *nonces*: el principio del archivo y los datos asociados de sus registros.
pub(crate) const CABEZA: usize = CABECERA + ENC + PREFIJO;

/// Lo primero que se firma: el principio del archivo y las dos claves de quien lo recibe.
fn firma(cabeza: &[u8; CABEZA], ed: &[u8; 32], kem: &[u8; 1216], de: Option<[u8; 32]>) -> Firma {
    let resumen = Sha512::new()
        .chain_update(cabeza)
        .chain_update(ed)
        .chain_update(kem);
    Firma {
        ed: de,
        resumen: Some(resumen),
    }
}

/// Un archivo nuevo para `para`, firmado por quien tiene la clave `de` si la hay, y su principio, que va tal cual en él. `ikm_e` y
/// `prefijo` son todo el azar.
pub(crate) fn nuevo_cifrar(
    para: &Destinatario<'_>,
    de: Option<[u8; 32]>,
    ikm_e: &[u8; 64],
    prefijo: [u8; PREFIJO],
) -> Result<([u8; CABEZA], Flujo), Codigo> {
    let (enc, emisor) = enviar(&para.clave, INFO, ikm_e)?;
    let mut cabeza = [0; CABEZA];
    let (principio, resto) = cabeza.split_at_mut(CABECERA);
    principio.copy_from_slice(&cabecera(Tipo::Archivo));
    let (medio, fin) = resto.split_at_mut(ENC);
    medio.copy_from_slice(&enc);
    fin.copy_from_slice(&prefijo);

    let mut clave = Zeroizing::new([0; 32]);
    emisor.exportar(CLAVE, &mut clave)?;
    let mut flujo = flujo(Sentido::Cifrar, &clave, &cabeza)?;
    if de.is_some() {
        flujo.firmar(firma(&cabeza, para.ed, para.kem, de));
    }
    Ok((cabeza, flujo))
}

/// El principio de un archivo, si es de uno para un contacto: los errores de [`comprobar_cabecera`], y [`Codigo::Danado`] si le falta
/// algo.
pub(crate) fn comprobar(cabeza: &[u8]) -> Result<&[u8; CABEZA], Codigo> {
    comprobar_cabecera(cabeza, Tipo::Archivo)?;
    cabeza.try_into().map_err(|_| Codigo::Danado)
}

/// El archivo que empieza por `cabeza`, para `yo`. [`Codigo::NoEsParaTi`] si su encapsulación no se admite; si es de otra persona, no se
/// sabe hasta el registro 0.
pub(crate) fn nuevo_abrir(yo: &Identidad, cabeza: &[u8; CABEZA]) -> Result<Flujo, Codigo> {
    let enc = cabeza[CABECERA..].first_chunk().ok_or(Codigo::Interno)?;
    let mut clave = Zeroizing::new([0; 32]);
    yo.recibir(enc, INFO)?.exportar(CLAVE, &mut clave)?;
    let mut flujo = flujo(Sentido::Abrir, &clave, cabeza)?;
    flujo.firmar(firma(cabeza, &yo.ed(), &yo.kem(), None));
    Ok(flujo)
}

fn flujo(sentido: Sentido, clave: &[u8; 32], cabeza: &[u8; CABEZA]) -> Result<Flujo, Codigo> {
    let prefijo = *cabeza.last_chunk().ok_or(Codigo::Interno)?;
    let alg = Alg::ChaCha20Poly1305;
    Flujo::nuevo(De::Contacto, sentido, alg, clave, prefijo, cabeza)
}

/// El registro 0. Al cifrar, `registro` es el nombre en UTF-8 y sale sellado; al abrir, es el sellado y sale lo de dentro, ya comprobado:
/// la marca, si va firmado la clave de quien firma, y el nombre.
///
/// Al abrir, los errores van en el orden de hoy: [`Codigo::NoEsParaTi`], [`Codigo::MarcasDesconocidas`], [`Codigo::Danado`] (no cabe la
/// clave o el nombre no es UTF-8) y [`Codigo::ClavePublicaNoValida`]. Con cualquiera el flujo queda terminado.
pub(crate) fn nombre(flujo: &mut Flujo, registro: &[u8]) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    match flujo.sentido() {
        Sentido::Cifrar => {
            let mut claro = Zeroizing::new(Vec::new());
            reservar(&mut claro, 1 + 32 + registro.len())?;
            if let Some(ed) = flujo.firma().as_ref().and_then(|f| f.ed) {
                claro.push(FIRMADO);
                claro.extend_from_slice(&ed);
            } else {
                claro.push(0);
            }
            claro.extend_from_slice(registro);
            let sellado = flujo.nombre(De::Contacto, &claro)?;
            if let Some(firma) = flujo.firma() {
                firma.datos(&claro)?;
            }
            Ok(sellado)
        }
        Sentido::Abrir => {
            let claro = flujo
                .nombre(De::Contacto, registro)
                .map_err(|codigo| match codigo {
                    Codigo::Autenticacion => Codigo::NoEsParaTi,
                    otro => otro,
                })?;
            match firmante(&claro) {
                Ok(None) => drop(flujo.firma().take()),
                Ok(Some(ed)) => {
                    let firma = flujo.firma().as_mut().ok_or(Codigo::Interno)?;
                    firma.datos(&claro)?;
                    firma.ed = Some(ed);
                }
                Err(codigo) => {
                    flujo.terminar();
                    return Err(codigo);
                }
            }
            Ok(claro)
        }
    }
}

/// La clave de quien firma, del registro 0 en claro.
fn firmante(claro: &[u8]) -> Result<Option<[u8; 32]>, Codigo> {
    let (&marcas, resto) = claro.split_first().ok_or(Codigo::Danado)?;
    let (ed, nombre) = match marcas {
        0 => (None, resto),
        FIRMADO => {
            let (ed, nombre) = resto.split_first_chunk().ok_or(Codigo::Danado)?;
            (Some(*ed), nombre)
        }
        _ => return Err(Codigo::MarcasDesconocidas),
    };
    str::from_utf8(nombre).map_err(|_| Codigo::Danado)?;
    if ed.is_some_and(|ed| !es_clave(&ed)) {
        return Err(Codigo::ClavePublicaNoValida);
    }
    Ok(ed)
}

/// Lo que falta por firmar de un archivo que se cifra. Es un paso aparte porque la identidad está en otra tabla de manejadores.
pub(crate) struct PorFirmar {
    ed: [u8; 32],
    resumen: Sha512,
}

impl PorFirmar {
    /// La firma de `yo`, que tiene que ser quien dice el registro 0 ([`Codigo::ArgumentoInvalido`]).
    pub(crate) fn firmar(self, yo: &Identidad) -> Result<[u8; FIRMA], Codigo> {
        if yo.ed() != self.ed {
            return Err(Codigo::ArgumentoInvalido);
        }
        yo.firmar_ph(CONTEXTO, self.resumen)
    }
}

/// Saca, una sola vez, lo que hay que firmar; `None` si el archivo se abre o va sin firmar. Después solo vale [`cerrar`].
/// [`Codigo::ArgumentoInvalido`] si no le toca, y el flujo no cambia.
pub(crate) fn por_firmar(flujo: &mut Flujo) -> Result<Option<PorFirmar>, Codigo> {
    if !flujo.se_puede_cerrar() {
        return Err(Codigo::ArgumentoInvalido);
    }
    if flujo.sentido() == Sentido::Abrir {
        return Ok(None);
    }
    let Some(firma) = flujo.firma() else {
        return Ok(None);
    };
    Ok(Some(PorFirmar {
        ed: firma.ed.ok_or(Codigo::Interno)?,
        resumen: firma.resumen.take().ok_or(Codigo::ArgumentoInvalido)?,
    }))
}

/// El registro final, y con él el archivo. Al cifrar, lleva `firma`, y sale sellado; tiene que ir firmado si y solo si el registro 0 lo
/// dice. Al abrir, `sellado` es el del archivo y no sale nada: [`Codigo::Autenticacion`] si no es el último, [`Codigo::Danado`] si no
/// mide lo que debe y [`Codigo::FirmaNoValida`].
pub(crate) fn cerrar(
    flujo: &mut Flujo,
    firma: Option<[u8; FIRMA]>,
    sellado: &[u8],
) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let mut buf = Zeroizing::new(Vec::new());
    reservar(&mut buf, sellado.len() + FIRMA + ETIQUETA)?;
    let sentido = flujo.sentido();
    match (sentido, &firma, flujo.firma()) {
        (Sentido::Cifrar, None, None) if sellado.is_empty() => {}
        (Sentido::Cifrar, Some(firma), Some(_)) if sellado.is_empty() => {
            buf.extend_from_slice(firma);
        }
        (Sentido::Abrir, None, _) => buf.extend_from_slice(sellado),
        _ => return Err(Codigo::ArgumentoInvalido),
    }
    flujo.cerrar(&mut buf)?;
    if sentido == Sentido::Cifrar {
        return Ok(buf);
    }
    match flujo.firma().take() {
        None if buf.is_empty() => Ok(buf),
        Some(Firma {
            ed: Some(ed),
            resumen: Some(resumen),
        }) if buf.len() == FIRMA => {
            if verificar_ph(&ed, CONTEXTO, resumen, &buf) {
                buf.clear();
                Ok(buf)
            } else {
                Err(Codigo::FirmaNoValida)
            }
        }
        _ => Err(Codigo::Danado),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::formato::flujo::REGISTRO;
    use crate::prim::fallos;

    const MAL: Codigo = Codigo::ArgumentoInvalido;
    const PREFIJO_DE_PRUEBA: [u8; 7] = [0x20, 0x21, 0x22, 0x23, 0x24, 0x25, 0x26];

    fn identidad(primero: u8) -> Identidad {
        let semilla = core::array::from_fn(|i| primero + u8::try_from(i).expect("cabe"));
        Identidad::desde_semilla(&semilla).expect("vale")
    }

    fn nuevo(para: &Identidad, de: Option<&Identidad>) -> ([u8; CABEZA], Flujo) {
        let ikm = core::array::from_fn(|i| 0x40 + u8::try_from(i).expect("cabe"));
        let (ed, kem) = (para.ed(), para.kem());
        let para = Destinatario::leer(&ed, &kem).expect("vale");
        nuevo_cifrar(&para, de.map(Identidad::ed), &ikm, PREFIJO_DE_PRUEBA).expect("se crea")
    }

    fn lote(f: &mut Flujo, entra: &[u8], ultimo: bool) -> Result<Vec<u8>, Codigo> {
        let mut sale = Vec::new();
        f.lote(
            entra.len(),
            ultimo,
            usize::MAX,
            |en, n, buf| {
                buf.extend_from_slice(&entra[en..en + n]);
                Ok(())
            },
            |_, datos| {
                sale.extend_from_slice(datos);
                Ok(())
            },
        )?;
        Ok(sale)
    }

    /// Lo que hace el puente en `contactoCerrar`.
    fn terminar(f: &mut Flujo, yo: Option<&Identidad>, sellado: &[u8]) -> Result<Vec<u8>, Codigo> {
        let firma = por_firmar(f)?
            .map(|falta| falta.firmar(yo.ok_or(MAL)?))
            .transpose()?;
        cerrar(f, firma, sellado).map(|sale| sale.to_vec())
    }

    /// El archivo por piezas: el principio, el registro 0, los de datos y el final.
    fn cifrado(para: &Identidad, de: Option<&Identidad>, datos: &[u8]) -> Vec<Vec<u8>> {
        let (cabeza, mut f) = nuevo(para, de);
        let mut piezas = vec![
            cabeza.to_vec(),
            nombre(&mut f, b"doc.pdf").expect("cabe").to_vec(),
        ];
        for trozo in datos.chunks(REGISTRO) {
            piezas.push(lote(&mut f, trozo, trozo.len() < REGISTRO).expect("sella"));
        }
        piezas.push(terminar(&mut f, de, b"").expect("cierra"));
        piezas
    }

    /// El registro 0 y los datos de unas piezas, si se abren.
    fn abierto(yo: &Identidad, piezas: &[Vec<u8>]) -> Result<(Vec<u8>, Vec<u8>), Codigo> {
        let [cabeza, cero, datos @ .., fin] = piezas else {
            panic!("faltan piezas")
        };
        let mut f = nuevo_abrir(yo, comprobar(cabeza)?)?;
        let cero = nombre(&mut f, cero)?.to_vec();
        let mut claro = Vec::new();
        for r in datos {
            claro.extend(lote(&mut f, r, r.len() < REGISTRO + ETIQUETA)?);
        }
        assert_eq!(terminar(&mut f, None, fin)?, []);
        assert_eq!(terminar(&mut f, None, fin), Err(MAL), "una sola vez");
        Ok((cero, claro))
    }

    /// Los dos archivos de la 1.2.0, byte a byte y abiertos.
    #[test]
    #[cfg_attr(miri, ignore = "tardaría demasiado, y los registros no miden lo mismo")]
    fn archivos_guardados() {
        const GUARDADOS: &str =
            include_str!("../../../app/src/test/resources/vectors/seguridad-pk.json");
        let (yo, ana) = (identidad(0), identidad(0xa0));
        let datos: Vec<u8> = (0..70_000u32)
            .map(|i| (i * 7 + 3).to_le_bytes()[0])
            .collect();
        for (clave, de) in [("file_signed_hex", Some(&yo)), ("file_unsigned_hex", None)] {
            let clave = format!("\"{clave}\": \"");
            let desde = GUARDADOS.find(&clave).expect("está") + clave.len();
            let guardado = crate::prim::hex(GUARDADOS[desde..].split('"').next().expect("fin"));
            let mut piezas = cifrado(&ana, de, &datos);
            let largo = u16::try_from(piezas[1].len()).expect("cabe").to_be_bytes();
            let mut todo = piezas.clone();
            todo.insert(1, largo.to_vec());
            assert!(todo.concat() == guardado);

            let marca = [
                &[u8::from(de.is_some())][..],
                &de.map_or(vec![], |yo| yo.ed().to_vec()),
            ];
            let cero = [&marca.concat()[..], b"doc.pdf"].concat();
            let sale = abierto(&ana, &piezas).expect("abre");
            assert!(sale.0 == cero && sale.1 == datos);
            assert_eq!(abierto(&yo, &piezas).err(), Some(Codigo::NoEsParaTi));
            let fin = piezas.last_mut().expect("hay");
            fin[0] ^= 1;
            assert_eq!(abierto(&ana, &piezas).err(), Some(Codigo::Autenticacion));
        }
    }

    /// El registro final quitado, repetido, o marcado antes; un registro de datos vacío; y el orden de los de en medio.
    #[test]
    fn registros_cambiados() {
        let (yo, ana) = (identidad(0), identidad(0xa0));
        let datos = vec![7; 2 * REGISTRO + 10];
        for de in [None, Some(&yo)] {
            let p = cifrado(&ana, de, &datos);
            assert!(abierto(&ana, &p).expect("bueno").1 == datos);
            assert_eq!(p.len(), 6);
            let falla = |orden: &[usize]| {
                let otras: Vec<_> = orden.iter().map(|&i| p[i].clone()).collect();
                abierto(&ana, &otras).err()
            };
            assert_eq!(falla(&[0, 1, 2, 3, 4]), Some(Codigo::Autenticacion));
            assert_eq!(falla(&[0, 1, 2, 3, 5]), Some(Codigo::Autenticacion));
            assert_eq!(falla(&[0, 1, 3, 2, 4, 5]), Some(Codigo::Autenticacion));
            assert_eq!(falla(&[0, 1, 2, 2, 3, 4, 5]), Some(Codigo::Autenticacion));
            assert_eq!(falla(&[0, 1, 5]), Some(Codigo::Autenticacion));
            // Tras el corto, ni datos ni otro corto: solo el final.
            assert_eq!(falla(&[0, 1, 2, 3, 4, 4, 5]), Some(MAL));
        }
        // Vacío: sellado con su contador, y aun así no vale.
        let (cabeza, mut c) = nuevo(&ana, None);
        let cero = nombre(&mut c, b"").expect("cabe");
        for (largo, espera) in [(0, MAL), (1, Codigo::Danado), (16, Codigo::Danado)] {
            let mut a = nuevo_abrir(&ana, &cabeza).expect("vale");
            nombre(&mut a, &cero).expect("abre");
            assert_eq!(lote(&mut a, &vec![0; largo], true), Err(espera), "{largo}");
            assert!(!a.se_puede_cerrar());
        }
    }

    /// Un registro 0 y un final hechos a mano, con la firma que se quiera: cada error, en su orden.
    #[test]
    fn mal_hechos_por_dentro() {
        let (yo, ana) = (identidad(0), identidad(0xa0));
        let cero = |claro: &[u8]| {
            let (cabeza, mut f) = nuevo(&ana, None);
            let sellado = f.nombre(De::Contacto, claro).expect("cabe");
            let mut a = nuevo_abrir(&ana, &cabeza).expect("vale");
            let r = nombre(&mut a, &sellado).map(|claro| claro.to_vec());
            assert_eq!(a.se_puede_cerrar(), r.is_ok(), "tras un error, nada");
            r.map(|sale| assert_eq!(sale, claro))
        };
        let mala = [0xff; 32];
        assert_eq!(cero(&[]), Err(Codigo::Danado));
        assert_eq!(
            cero(&[&[2][..], &mala].concat()),
            Err(Codigo::MarcasDesconocidas)
        );
        assert_eq!(cero(&[3]), Err(Codigo::MarcasDesconocidas));
        assert_eq!(cero(&[&[1][..], &mala[1..]].concat()), Err(Codigo::Danado));
        assert_eq!(
            cero(&[&[1][..], &mala, b"\xff"].concat()),
            Err(Codigo::Danado)
        );
        assert_eq!(
            cero(&[&[1][..], &mala, b"a"].concat()),
            Err(Codigo::ClavePublicaNoValida)
        );
        assert_eq!(cero(&[0, 0xff]), Err(Codigo::Danado));
        assert_eq!(cero(&[&[1][..], &yo.ed(), b"a"].concat()), Ok(()));
        assert_eq!(cero(&[0]), Ok(()));
        assert_eq!(cero(&[&[0][..], &[b'a'; 1056]].concat()), Ok(()));

        // El final de un archivo con ese registro 0 y sin datos.
        let fin = |claro: &[u8], fin: &[u8]| {
            let (cabeza, mut f) = nuevo(&ana, None);
            let sellado = f.nombre(De::Contacto, claro).expect("cabe");
            let mut buf = Vec::with_capacity(fin.len() + ETIQUETA);
            buf.extend_from_slice(fin);
            f.cerrar(&mut buf).expect("sella");
            abierto(&ana, &[cabeza.to_vec(), sellado.to_vec(), buf]).map(|_| ())
        };
        let firmado = [&[1][..], &yo.ed(), b"a"].concat();
        assert_eq!(fin(&[0], &[]), Ok(()));
        assert_eq!(fin(&[0], &[0]), Err(Codigo::Danado));
        assert_eq!(fin(&[0], &[0; 64]), Err(Codigo::Danado));
        for n in [0, 63, 65] {
            assert_eq!(fin(&firmado, &vec![0; n]), Err(Codigo::Danado), "{n}");
        }
        assert_eq!(fin(&firmado, &[0; 64]), Err(Codigo::FirmaNoValida));
    }

    #[test]
    fn el_principio() {
        let ana = identidad(0xa0);
        let (cabeza, _) = nuevo(&ana, None);
        let codigo = |b: &[u8]| comprobar(b).err();
        assert_eq!(codigo(&cabeza), None);
        assert_eq!(codigo(&cabeza[..CABEZA - 1]), Some(Codigo::Danado));
        assert_eq!(codigo(&cabeza[..5]), Some(Codigo::Danado));
        assert_eq!(codigo(&cabeza[..4]), Some(Codigo::FormatoNoCompatible));
        assert_eq!(codigo(&[]), Some(Codigo::FormatoNoCompatible));
        let mut otra = cabeza;
        otra[3] = 2;
        assert_eq!(codigo(&otra[..5]), Some(Codigo::FormatoOtroTipo));
        // El X25519 de la encapsulación, de orden pequeño: se sabe antes del registro 0.
        let mut otra = cabeza;
        otra[CABECERA + ENC - 32..CABECERA + ENC].fill(0);
        assert_eq!(nuevo_abrir(&ana, &otra).err(), Some(Codigo::NoEsParaTi));
    }

    /// I-1 e I-2: solo se cierra uno de un contacto y en su último paso; la firma se saca una vez y es de quien dice el registro 0, y
    /// después de sacarla no entra nada más ni sale el archivo sin firmar.
    #[test]
    fn cerrar_a_destiempo() {
        let (yo, ana) = (identidad(0), identidad(0xa0));
        let (_, mut f) = nuevo(&ana, Some(&yo));
        assert_eq!(terminar(&mut f, Some(&yo), b""), Err(MAL), "sin nombre");
        nombre(&mut f, b"a").expect("no ha cambiado");
        assert_eq!(cerrar(&mut f, None, b"").err(), Some(MAL), "sin firma");
        assert_eq!(cerrar(&mut f, Some([0; 64]), b"x").err(), Some(MAL));
        assert_eq!(terminar(&mut f, Some(&ana), b""), Err(MAL), "otra");
        assert_eq!(terminar(&mut f, Some(&yo), b""), Err(MAL), "ya sacada");
        assert_eq!(cerrar(&mut f, None, b"").err(), Some(MAL));
        assert_eq!(lote(&mut f, b"x", true), Err(MAL));

        let (_, mut f) = nuevo(&ana, None);
        nombre(&mut f, b"a").expect("cabe");
        assert_eq!(cerrar(&mut f, Some([0; 64]), b"").err(), Some(MAL));
        assert_eq!(terminar(&mut f, None, b"").expect("cierra").len(), ETIQUETA);
        assert_eq!(terminar(&mut f, None, b""), Err(MAL));
        assert_eq!(lote(&mut f, b"x", true), Err(MAL));

        // Uno de contraseña no se cierra aquí, y sigue como estaba.
        let alg = Alg::ChaCha20Poly1305;
        for sentido in [Sentido::Cifrar, Sentido::Abrir] {
            let nuevo = Flujo::nuevo(De::Sgenc, sentido, alg, &[3; 32], [0; 7], b"");
            let mut f = nuevo.expect("se crea");
            assert_eq!(nombre(&mut f, &[0; 20]).err(), Some(MAL));
            assert_eq!(terminar(&mut f, None, b""), Err(MAL));
            assert_eq!(cerrar(&mut f, None, b"").err(), Some(MAL));
            if sentido == Sentido::Cifrar {
                f.nombre(De::Sgenc, b"a").expect("sigue en el nombre");
                assert_eq!(terminar(&mut f, None, b""), Err(MAL));
                lote(&mut f, b"x", true).expect("sigue en los datos");
            }
        }
    }

    #[test]
    fn sin_memoria() {
        let ana = identidad(0xa0);
        let (cabeza, mut f) = nuevo(&ana, None);
        for n in 1..=2 {
            let (_, mut otro) = nuevo(&ana, None);
            fallos::fallar_la(n);
            assert_eq!(nombre(&mut otro, b"a").err(), Some(Codigo::SinMemoria));
        }
        fallos::fallar_la(1);
        assert_eq!(nuevo_abrir(&ana, &cabeza).err(), Some(Codigo::SinMemoria));
        fallos::fallar_la(0);
        nombre(&mut f, b"a").expect("cabe");
        fallos::fallar_la(1);
        assert_eq!(cerrar(&mut f, None, b"").err(), Some(Codigo::SinMemoria));
        fallos::fallar_la(0);
    }
}
