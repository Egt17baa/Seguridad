// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! La firma de un archivo (`signFile` y `verifyFileSignature` de `crypto/pk/Signatures.kt`): 101 bytes, que son la cabecera, la
//! clave de Ed25519 de quien firma y su firma, Ed25519ph del archivo entero.

use ed25519_dalek::{Digest, Sha512};

use super::firma::{es_clave, verificar_ph};
use super::identidad::Identidad;
use super::{FIRMA_SUELTA, Tipo, comprobar_cabecera, firma_suelta, partir};
use crate::error::Codigo;

/// El contexto de Ed25519ph. No es el de la firma de dentro de un archivo para un contacto: si lo fuera, la firma de un archivo
/// preparado valdría como si quien lo firmó lo hubiera enviado cifrado.
const CONTEXTO: &[u8] = b"seguridad-file-sig-v1";

/// Un archivo que se está leyendo para firmarlo o para comprobar su firma.
pub(crate) struct ArchivoFirmado {
    /// El SHA-512 de lo leído. `None` cuando ya se ha terminado.
    resumen: Option<Sha512>,
    /// Al comprobar, la clave y la firma que tienen que cuadrar.
    firma: Option<([u8; 32], [u8; 64])>,
}

impl ArchivoFirmado {
    /// Para firmar.
    pub(crate) fn para_firmar() -> Self {
        Self {
            resumen: Some(Sha512::new()),
            firma: None,
        }
    }

    /// Para comprobar la firma `suelta` (un `.sgsig`). Lo que se ve en ella se mira aquí, antes de leer el archivo, y en el
    /// orden de hoy: [`comprobar_cabecera`], el largo ([`Codigo::Danado`]) y la clave ([`Codigo::ClavePublicaNoValida`]).
    pub(crate) fn para_verificar(suelta: &[u8]) -> Result<Self, Codigo> {
        comprobar_cabecera(suelta, Tipo::FirmaDeArchivo)?;
        let (ed, firma) = partir(suelta)?;
        if !es_clave(&ed) {
            return Err(Codigo::ClavePublicaNoValida);
        }
        Ok(Self {
            resumen: Some(Sha512::new()),
            firma: Some((ed, firma)),
        })
    }

    /// Los siguientes bytes del archivo. Después de terminar, [`Codigo::ArgumentoInvalido`].
    pub(crate) fn datos(&mut self, datos: &[u8]) -> Result<(), Codigo> {
        self.resumen
            .as_mut()
            .ok_or(Codigo::ArgumentoInvalido)?
            .update(datos);
        Ok(())
    }

    /// Termina el archivo y da su resumen, para [`firmar`]. Una segunda vez, o si era para comprobar,
    /// [`Codigo::ArgumentoInvalido`].
    pub(crate) fn terminar(&mut self) -> Result<Sha512, Codigo> {
        if self.firma.is_some() {
            return Err(Codigo::ArgumentoInvalido);
        }
        self.resumen.take().ok_or(Codigo::ArgumentoInvalido)
    }

    /// Termina el archivo y da la clave de quien lo firmó, o [`Codigo::FirmaNoValida`]. Una segunda vez, o si era para firmar,
    /// [`Codigo::ArgumentoInvalido`].
    pub(crate) fn verificar(&mut self) -> Result<[u8; 32], Codigo> {
        let (ed, firma) = self.firma.ok_or(Codigo::ArgumentoInvalido)?;
        let resumen = self.resumen.take().ok_or(Codigo::ArgumentoInvalido)?;
        if verificar_ph(&ed, CONTEXTO, resumen, &firma) {
            Ok(ed)
        } else {
            Err(Codigo::FirmaNoValida)
        }
    }
}

/// El `.sgsig` de un archivo, de su resumen ([`ArchivoFirmado::terminar`]).
pub(crate) fn firmar(quien: &Identidad, resumen: Sha512) -> Result<[u8; FIRMA_SUELTA], Codigo> {
    let firma = quien.firmar_ph(CONTEXTO, resumen)?;
    Ok(firma_suelta(Tipo::FirmaDeArchivo, &quien.ed(), &firma))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn firmado(quien: &Identidad, trozos: &[&[u8]]) -> [u8; 101] {
        let mut a = ArchivoFirmado::para_firmar();
        for t in trozos {
            a.datos(t).expect("abierto");
        }
        firmar(quien, a.terminar().expect("abierto")).expect("se firma")
    }

    fn comprobado(suelta: &[u8], datos: &[u8]) -> Result<[u8; 32], Codigo> {
        let mut a = ArchivoFirmado::para_verificar(suelta)?;
        a.datos(datos)?;
        a.verificar()
    }

    #[test]
    fn de_ida_y_vuelta_y_a_trozos() {
        let yo = Identidad::desde_semilla(&[5; 32]).expect("vale");
        let f = firmado(&yo, &[b"hola", b"", b" mundo"]);
        assert_eq!(f, firmado(&yo, &[b"hola mundo"]));
        assert_eq!(comprobado(&f, b"hola mundo"), Ok(yo.ed()));
        assert_eq!(comprobado(&f, b"hola mundo."), Err(Codigo::FirmaNoValida));
        assert_eq!(comprobado(&f, b""), Err(Codigo::FirmaNoValida));
    }

    #[test]
    fn lo_que_se_ve_antes_de_leer() {
        let yo = Identidad::desde_semilla(&[5; 32]).expect("vale");
        let f = firmado(&yo, &[]);
        let codigo = |f: &[u8]| ArchivoFirmado::para_verificar(f).err();
        let mut otra = f;
        otra[5..37].fill(0xff);
        assert_eq!(codigo(&otra), Some(Codigo::ClavePublicaNoValida));
        assert_eq!(codigo(&otra[..100]), Some(Codigo::Danado));
        assert_eq!(codigo(&[&otra[..], &[0]].concat()), Some(Codigo::Danado));
        otra[3] = 4;
        assert_eq!(codigo(&otra[..5]), Some(Codigo::FormatoOtroTipo));
        for (i, v) in [(3, 6), (3, 0), (0, 0), (1, 0), (2, 1), (4, 0)] {
            let mut otra = f;
            otra[i] = v;
            assert_eq!(codigo(&otra), Some(Codigo::FormatoNoCompatible), "{i}: {v}");
        }
        assert_eq!(codigo(&f[..4]), Some(Codigo::FormatoNoCompatible));
        assert_eq!(codigo(&[]), Some(Codigo::FormatoNoCompatible));
    }

    /// I-2: terminar un resumen lo gasta, y nada vale después.
    #[test]
    fn terminado_no_se_usa_mas() {
        let yo = Identidad::desde_semilla(&[5; 32]).expect("vale");
        let malo = Err(Codigo::ArgumentoInvalido);
        let mut a = ArchivoFirmado::para_firmar();
        assert_eq!(
            a.verificar(),
            Err(Codigo::ArgumentoInvalido),
            "es para firmar"
        );
        assert_eq!(a.datos(b"x"), Ok(()), "y sigue abierto");
        assert!(a.terminar().is_ok());
        assert_eq!(a.datos(b"x"), malo);
        assert!(a.terminar().is_err());
        let mut v = ArchivoFirmado::para_verificar(&firmado(&yo, &[b"x"])).expect("vale");
        assert!(v.terminar().is_err(), "es para comprobar");
        assert_eq!(v.datos(b"x"), Ok(()), "y sigue abierto");
        assert_eq!(v.verificar(), Ok(yo.ed()));
        assert_eq!(v.verificar(), Err(Codigo::ArgumentoInvalido));
        assert_eq!(v.datos(b"x"), malo);
    }
}
