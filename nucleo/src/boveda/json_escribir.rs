// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! El escritor del JSON de la bóveda: los bytes de `encodeData` de la 2.1.2, con los campos en su orden, sin los que valen lo que
//! por defecto y con sus mismos escapes.
//!
//! Se recorre dos veces lo mismo, una para medir y otra para escribir ([`Salida`]): así hay una sola reserva, del tamaño justo.

use zeroize::Zeroizing;

use super::modelo::{
    Adjunto, Campo, Carpeta, ContrasenaAntigua, DatosRef, Entrada, Ficha, Filtro, FormatoNotas,
    Orden, Organizacion, Totp, Version, Vista,
};
use super::texto::Texto;
use crate::error::Codigo;
use crate::formato::base64::{escribir_con_relleno, largo_con_relleno};
use crate::formato::sobre::{Campos, SITIO};
use crate::prim::reservar;

/// El JSON de los datos, en la versión 4. Deja libre el [`SITIO`] que pide `sellar_datos` para sellarlo ahí mismo.
///
/// Un índice de `orden` sin entrada es [`Codigo::Interno`].
pub(crate) fn escribir_datos(d: &DatosRef<'_>) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let mut v = Zeroizing::new(Vec::new());
    let largo = medir_datos(d)?;
    reservar(&mut v, largo.checked_add(SITIO).ok_or(Codigo::SinMemoria)?)?;
    datos(&mut Escrito(&mut v), d)?;
    del_todo(v, largo)
}

/// Como [`escribir_datos`], para la lista temporal de Kotlin, y nunca para un archivo: un sustituto suelto va escapado (`\ud83d`) y no
/// cambiado por un `?`. No deja sitio para sellarlo.
pub(crate) fn escribir_datos_para_kotlin(d: &DatosRef<'_>) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    let mut medida = ConSueltos(Medida(0));
    datos(&mut medida, d)?;
    let largo = medida.0.0;
    let mut v = Zeroizing::new(Vec::new());
    reservar(&mut v, largo)?;
    datos(&mut ConSueltos(Escrito(&mut v)), d)?;
    del_todo(v, largo)
}

fn del_todo(v: Zeroizing<Vec<u8>>, largo: usize) -> Result<Zeroizing<Vec<u8>>, Codigo> {
    if v.len() == largo {
        Ok(v)
    } else {
        Err(Codigo::Interno)
    }
}

/// Lo que ocupan los datos (`jsonBytes`).
pub(super) fn medir_datos(d: &DatosRef<'_>) -> Result<usize, Codigo> {
    let mut m = Medida(0);
    datos(&mut m, d)?;
    Ok(m.0)
}

/// El archivo de la bóveda (`encodeFile`), con los datos ya sellados. Como los de los datos, los campos que valen lo que por defecto
/// no se escriben.
pub(crate) fn escribir_archivo(
    c: &Campos<'_>,
    envuelta_texto: &[u8],
    sellado: &[u8],
) -> Result<Vec<u8>, Codigo> {
    let mut medida = Medida(0);
    archivo(&mut medida, c, envuelta_texto, sellado)?;
    let mut v = Vec::new();
    reservar(&mut v, medida.0)?;
    archivo(&mut Escrito(&mut v), c, envuelta_texto, sellado)?;
    if v.len() == medida.0 {
        Ok(v)
    } else {
        Err(Codigo::Interno)
    }
}

fn archivo<S: Salida>(
    s: &mut S,
    c: &Campos<'_>,
    envuelta_texto: &[u8],
    sellado: &[u8],
) -> Result<(), Codigo> {
    let (memoria, pasadas, carriles) = c.kdf;
    let mut j = Objeto::abrir(s)?;
    j.utf8("format", c.formato)?;
    j.entero_si_no("version", c.version.into(), 0)?;
    let mut kdf = Objeto::abrir(j.campo("kdf")?)?;
    kdf.entero("memoryKiB", memoria.into())?;
    kdf.entero("iterations", pasadas.into())?;
    kdf.entero("parallelism", carriles.into())?;
    kdf.cerrar()?;
    // Los textos, tal como vinieron: con la huella no se ha mirado si son Base64.
    j.utf8("salt", c.sal)?;
    j.utf8("wrappedKey", envuelta_texto)?;
    let s = j.campo("data")?;
    s.pon(b"\"")?;
    s.pon_base64(sellado)?;
    s.pon(b"\"")?;
    j.entero_si_no("masterCheckedAt", c.revisada, 0)?;
    j.entero_si_no("revision", c.revision, 0)?;
    j.cerrar()
}

/// Lo que ocupa una versión del historial, sin escribirla.
pub(super) fn medir_version(v: &Version) -> Result<usize, Codigo> {
    #[cfg(test)]
    MEDIDAS.set(MEDIDAS.get() + 1);
    let mut m = Medida(0);
    version(&mut m, v)?;
    Ok(m.0)
}

/// Lo que ocupa una entrada sin su historial y, de eso, lo que es la fecha de su contraseña.
pub(super) fn medir_sin_historial(e: &Entrada) -> Result<(usize, usize), Codigo> {
    let mut m = Medida(0);
    ficha(&mut m, &e.ficha, &e.adjuntos, &[])?;
    let mut fecha = Medida(0);
    if let Some(n) = e.ficha.contrasena_cambiada {
        fecha.pon(b",\"passwordChangedAt\":")?;
        entero(&mut fecha, n)?;
    }
    Ok((m.0, fecha.0))
}

/// Lo que ocupan unos datos sin ninguna entrada.
pub(super) fn medir_organizacion(o: &Organizacion) -> Result<usize, Codigo> {
    let mut m = Medida(0);
    datos(
        &mut m,
        &DatosRef {
            almacen: &[],
            orden: &[],
            organizacion: o,
        },
    )?;
    Ok(m.0)
}

/// Lo que añade a un objeto que ya tiene algún campo una lista de `cuantos`, que suman `suma`, en el campo `nombre`.
pub(super) fn medir_lista(nombre: &str, cuantos: usize, suma: usize) -> usize {
    if cuantos == 0 {
        return 0;
    }
    // `,"nombre":[` y `]`, y una coma entre cada dos.
    suma.saturating_add(nombre.len() + 6 + cuantos - 1)
}

/// Cuántas versiones se han medido en este hilo: ninguna se mide dos veces (RT-29, `historyEncodings`).
#[cfg(test)]
pub(super) fn medidas() -> usize {
    MEDIDAS.get()
}

#[cfg(test)]
thread_local! {
    static MEDIDAS: core::cell::Cell<usize> = const { core::cell::Cell::new(0) };
}

/// A dónde va lo que se escribe.
trait Salida {
    fn pon(&mut self, bytes: &[u8]) -> Result<(), Codigo>;

    /// Los `bytes`, en Base64 con relleno.
    fn pon_base64(&mut self, bytes: &[u8]) -> Result<(), Codigo>;

    /// Un sustituto suelto. Un `?`, como lo que escribe Java al pasar a UTF-8.
    fn pon_suelto(&mut self, _: u16) -> Result<(), Codigo> {
        self.pon(b"?")
    }
}

/// Otra salida, con los sustitutos sueltos escapados.
struct ConSueltos<S>(S);

impl<S: Salida> Salida for ConSueltos<S> {
    fn pon(&mut self, bytes: &[u8]) -> Result<(), Codigo> {
        self.0.pon(bytes)
    }

    fn pon_base64(&mut self, bytes: &[u8]) -> Result<(), Codigo> {
        self.0.pon_base64(bytes)
    }

    fn pon_suelto(&mut self, unidad: u16) -> Result<(), Codigo> {
        let [a, b] = unidad.to_be_bytes().map(usize::from);
        self.pon(&[
            b'\\',
            b'u',
            HEX[a >> 4],
            HEX[a & 15],
            HEX[b >> 4],
            HEX[b & 15],
        ])
    }
}

const HEX: &[u8; 16] = b"0123456789abcdef";

/// Solo cuenta.
struct Medida(usize);

impl Salida for Medida {
    fn pon(&mut self, bytes: &[u8]) -> Result<(), Codigo> {
        self.0 = self.0.checked_add(bytes.len()).ok_or(Codigo::SinMemoria)?;
        Ok(())
    }

    fn pon_base64(&mut self, bytes: &[u8]) -> Result<(), Codigo> {
        let largo = largo_con_relleno(bytes.len()).and_then(|n| self.0.checked_add(n));
        self.0 = largo.ok_or(Codigo::SinMemoria)?;
        Ok(())
    }
}

/// Escribe en lo que ya está reservado.
struct Escrito<'a>(&'a mut Vec<u8>);

impl Salida for Escrito<'_> {
    fn pon(&mut self, bytes: &[u8]) -> Result<(), Codigo> {
        // Nunca crece: dejaría una copia y, sin memoria, cerraría la app.
        if self.0.capacity() - self.0.len() < bytes.len() {
            return Err(Codigo::Interno);
        }
        self.0.extend_from_slice(bytes);
        Ok(())
    }

    fn pon_base64(&mut self, bytes: &[u8]) -> Result<(), Codigo> {
        let libre = self.0.capacity() - self.0.len();
        if largo_con_relleno(bytes.len()).is_none_or(|n| libre < n) {
            return Err(Codigo::Interno);
        }
        escribir_con_relleno(bytes, self.0);
        Ok(())
    }
}

/// Un objeto a medio escribir.
struct Objeto<'a, S: Salida> {
    s: &'a mut S,
    vacio: bool,
}

impl<'a, S: Salida> Objeto<'a, S> {
    fn abrir(s: &'a mut S) -> Result<Self, Codigo> {
        s.pon(b"{")?;
        Ok(Self { s, vacio: true })
    }

    /// El nombre de un campo, y dónde poner su valor. El nombre es de los de aquí, sin nada que escapar.
    fn campo(&mut self, nombre: &str) -> Result<&mut S, Codigo> {
        self.s.pon(if self.vacio { b"\"" } else { b",\"" })?;
        self.vacio = false;
        self.s.pon(nombre.as_bytes())?;
        self.s.pon(b"\":")?;
        Ok(self.s)
    }

    fn texto(&mut self, nombre: &str, t: &Texto) -> Result<(), Codigo> {
        texto(self.campo(nombre)?, t)
    }

    /// Un texto que ya está en UTF-8.
    fn utf8(&mut self, nombre: &str, t: &[u8]) -> Result<(), Codigo> {
        let t = core::str::from_utf8(t).map_err(|_| Codigo::Interno)?;
        cadena(self.campo(nombre)?, t.chars().map(Ok))
    }

    /// Un texto que por defecto está vacío.
    fn texto_si_hay(&mut self, nombre: &str, t: &Texto) -> Result<(), Codigo> {
        if t.es_vacio() {
            Ok(())
        } else {
            self.texto(nombre, t)
        }
    }

    fn anulable(&mut self, nombre: &str, t: Option<&Texto>) -> Result<(), Codigo> {
        t.map_or(Ok(()), |t| self.texto(nombre, t))
    }

    fn entero(&mut self, nombre: &str, n: i64) -> Result<(), Codigo> {
        entero(self.campo(nombre)?, n)
    }

    fn entero_si_no(&mut self, nombre: &str, n: i64, defecto: i64) -> Result<(), Codigo> {
        if n == defecto {
            Ok(())
        } else {
            self.entero(nombre, n)
        }
    }

    fn entero_anulable(&mut self, nombre: &str, n: Option<i64>) -> Result<(), Codigo> {
        n.map_or(Ok(()), |n| self.entero(nombre, n))
    }

    fn si_no(&mut self, nombre: &str, valor: bool, defecto: bool) -> Result<(), Codigo> {
        if valor == defecto {
            return Ok(());
        }
        self.campo(nombre)?
            .pon(if valor { b"true" } else { b"false" })
    }

    /// Un enumerado, que tampoco tiene nada que escapar.
    fn enumerado(&mut self, nombre: &str, valor: &str) -> Result<(), Codigo> {
        entre_comillas(self.campo(nombre)?, valor)
    }

    /// Una lista que por defecto está vacía.
    fn lista<T>(
        &mut self,
        nombre: &str,
        lista: &[T],
        uno: impl Fn(&mut S, &T) -> Result<(), Codigo>,
    ) -> Result<(), Codigo> {
        if lista.is_empty() {
            return Ok(());
        }
        let s = self.campo(nombre)?;
        let mut antes: &[u8] = b"[";
        for t in lista {
            s.pon(antes)?;
            uno(s, t)?;
            antes = b",";
        }
        s.pon(b"]")
    }

    fn cerrar(self) -> Result<(), Codigo> {
        self.s.pon(b"}")
    }
}

fn entre_comillas<S: Salida>(s: &mut S, nombre: &str) -> Result<(), Codigo> {
    s.pon(b"\"")?;
    s.pon(nombre.as_bytes())?;
    s.pon(b"\"")
}

fn texto<S: Salida>(s: &mut S, t: &Texto) -> Result<(), Codigo> {
    let letras = char::decode_utf16(t.unidades());
    cadena(s, letras.map(|c| c.map_err(|e| e.unpaired_surrogate())))
}

/// Un texto entre comillas: sus caracteres, o la unidad de cada sustituto suelto.
fn cadena<S: Salida>(s: &mut S, t: impl Iterator<Item = Result<char, u16>>) -> Result<(), Codigo> {
    s.pon(b"\"")?;
    for c in t {
        let c = match c {
            Ok(c) => c,
            Err(suelto) => {
                s.pon_suelto(suelto)?;
                continue;
            }
        };
        match c {
            '"' => s.pon(b"\\\"")?,
            '\\' => s.pon(b"\\\\")?,
            '\n' => s.pon(b"\\n")?,
            '\r' => s.pon(b"\\r")?,
            '\t' => s.pon(b"\\t")?,
            '\u{8}' => s.pon(b"\\b")?,
            '\u{C}' => s.pon(b"\\f")?,
            '\0'..='\u{1F}' => {
                let c = c as usize;
                s.pon(&[b'\\', b'u', b'0', b'0', HEX[c >> 4], HEX[c & 15]])?;
            }
            c => s.pon(c.encode_utf8(&mut [0; 4]).as_bytes())?,
        }
    }
    s.pon(b"\"")
}

fn entero<S: Salida>(s: &mut S, n: i64) -> Result<(), Codigo> {
    /// Las cifras de 2^63.
    const CIFRAS: usize = 19;
    if n < 0 {
        s.pon(b"-")?;
    }
    let mut cifras = [b'0'; CIFRAS];
    let mut quedan = n.unsigned_abs();
    let mut desde = CIFRAS;
    loop {
        desde -= 1;
        cifras[desde] = b'0' + (quedan % 10).to_le_bytes()[0];
        quedan /= 10;
        if quedan == 0 {
            return s.pon(&cifras[desde..]);
        }
    }
}

fn datos<S: Salida>(s: &mut S, d: &DatosRef<'_>) -> Result<(), Codigo> {
    let o = d.organizacion;
    let mut j = Objeto::abrir(s)?;
    j.lista("entries", d.orden, |s, i| {
        let hueco = usize::try_from(*i).ok().and_then(|i| d.almacen.get(i));
        entrada(s, hueco.and_then(|h| h.0.as_ref()).ok_or(Codigo::Interno)?)
    })?;
    j.lista("folders", &o.carpetas, carpeta)?;
    j.lista("views", &o.vistas, vista)?;
    if !o.colores.is_empty() {
        colores(j.campo("tagColors")?, o)?;
    }
    j.entero_si_no("lastCheckedBackupAt", o.copia_comprobada, 0)?;
    j.entero_si_no("lastUnlockAt", o.ultima_apertura, 0)?;
    j.si_no("trashPurgeSkipped", o.papelera_saltada, false)?;
    j.texto_si_hay("vaultTag", &o.etiqueta)?;
    j.entero_si_no(
        "templatesVersion",
        o.plantillas.into(),
        Organizacion::PLANTILLAS.into(),
    )?;
    j.texto_si_hay("name", &o.nombre)?;
    j.cerrar()
}

fn colores<S: Salida>(s: &mut S, o: &Organizacion) -> Result<(), Codigo> {
    let mut antes: &[u8] = b"{";
    for (etiqueta, color) in &o.colores {
        s.pon(antes)?;
        texto(s, etiqueta)?;
        s.pon(b":")?;
        entre_comillas(s, color.nombre())?;
        antes = b",";
    }
    s.pon(b"}")
}

fn entrada<S: Salida>(s: &mut S, e: &Entrada) -> Result<(), Codigo> {
    ficha(s, &e.ficha, &e.adjuntos, &e.historial)
}

/// Una entrada, o la de una versión, que no tiene adjuntos ni historial.
fn ficha<S: Salida>(
    s: &mut S,
    f: &Ficha,
    adjuntos: &[Adjunto],
    historial: &[Version],
) -> Result<(), Codigo> {
    let mut j = Objeto::abrir(s)?;
    j.texto("id", &f.id)?;
    j.enumerado("type", f.tipo.nombre())?;
    j.texto("title", &f.titulo)?;
    j.texto_si_hay("username", &f.usuario)?;
    j.texto_si_hay("password", &f.contrasena)?;
    j.texto_si_hay("url", &f.url)?;
    j.texto_si_hay("notes", &f.notas)?;
    j.texto_si_hay("seedWords", &f.frase)?;
    if let Some(t) = &f.totp {
        totp(j.campo("totp")?, t)?;
    }
    j.entero("createdAt", f.creada)?;
    j.entero("updatedAt", f.cambiada)?;
    j.si_no("favorite", f.favorita, false)?;
    j.lista("tags", &f.etiquetas, texto)?;
    j.lista("passwordHistory", &f.contrasenas, contrasena_antigua)?;
    j.lista("attachments", adjuntos, adjunto)?;
    j.texto_si_hay("identitySeed", &f.semilla)?;
    j.texto_si_hay("card", &f.tarjeta)?;
    j.si_no("verified", f.verificada, false)?;
    j.entero_si_no("verifiedAt", f.verificada_en, 0)?;
    j.texto_si_hay("verifiedBy", &f.verificada_por)?;
    j.anulable("folderId", f.carpeta.as_ref())?;
    j.lista("fields", &f.campos, campo)?;
    if f.formato_notas != FormatoNotas::Plano {
        j.enumerado("notesFormat", f.formato_notas.nombre())?;
    }
    j.lista("history", historial, version)?;
    j.entero_anulable("deletedAt", f.borrada)?;
    j.entero_anulable("expiresAt", f.caduca)?;
    j.entero_anulable("rotateMonths", f.rotar_meses.map(i64::from))?;
    j.entero_anulable("lastUsedAt", f.usada)?;
    j.entero_anulable("passwordChangedAt", f.contrasena_cambiada)?;
    j.cerrar()
}

fn version<S: Salida>(s: &mut S, v: &Version) -> Result<(), Codigo> {
    let mut j = Objeto::abrir(s)?;
    j.entero("savedAt", v.guardada)?;
    ficha(j.campo("entry")?, &v.ficha, &[], &[])?;
    j.cerrar()
}

fn totp<S: Salida>(s: &mut S, t: &Totp) -> Result<(), Codigo> {
    let mut j = Objeto::abrir(s)?;
    j.texto("secret", &t.secreto)?;
    j.texto_si_hay("issuer", &t.emisor)?;
    j.texto_si_hay("account", &t.cuenta)?;
    j.anulable(
        "algorithm",
        t.algoritmo.as_ref().filter(|a| !a.es(Totp::ALGORITMO)),
    )?;
    j.entero_si_no("digits", t.digitos.into(), Totp::DIGITOS.into())?;
    j.entero_si_no("period", t.periodo.into(), Totp::PERIODO.into())?;
    j.cerrar()
}

fn contrasena_antigua<S: Salida>(s: &mut S, c: &ContrasenaAntigua) -> Result<(), Codigo> {
    let mut j = Objeto::abrir(s)?;
    j.texto("password", &c.contrasena)?;
    j.entero("changedAt", c.cambiada)?;
    j.cerrar()
}

fn adjunto<S: Salida>(s: &mut S, a: &Adjunto) -> Result<(), Codigo> {
    let mut j = Objeto::abrir(s)?;
    j.texto("id", &a.id)?;
    j.texto("name", &a.nombre)?;
    j.entero("size", a.tamano)?;
    j.texto("sha256", &a.sha256)?;
    j.texto("key", &a.clave)?;
    j.cerrar()
}

fn campo<S: Salida>(s: &mut S, c: &Campo) -> Result<(), Codigo> {
    let mut j = Objeto::abrir(s)?;
    j.texto("id", &c.id)?;
    j.texto("name", &c.nombre)?;
    j.enumerado("kind", c.clase.nombre())?;
    j.texto("value", &c.valor)?;
    j.si_no("expires", c.caduca, false)?;
    j.cerrar()
}

fn carpeta<S: Salida>(s: &mut S, c: &Carpeta) -> Result<(), Codigo> {
    let mut j = Objeto::abrir(s)?;
    j.texto("id", &c.id)?;
    j.texto("name", &c.nombre)?;
    j.anulable("parentId", c.madre.as_ref())?;
    j.entero_si_no("order", c.orden.into(), 0)?;
    j.cerrar()
}

fn vista<S: Salida>(s: &mut S, v: &Vista) -> Result<(), Codigo> {
    let mut j = Objeto::abrir(s)?;
    j.texto("id", &v.id)?;
    j.texto("name", &v.nombre)?;
    filtro(j.campo("filter")?, &v.filtro)?;
    j.cerrar()
}

fn filtro<S: Salida>(s: &mut S, f: &Filtro) -> Result<(), Codigo> {
    let mut j = Objeto::abrir(s)?;
    j.texto_si_hay("text", &f.texto)?;
    j.lista("types", &f.tipos, |s, t| entre_comillas(s, t.nombre()))?;
    j.lista("tags", &f.etiquetas, texto)?;
    j.anulable("folderId", f.carpeta.as_ref())?;
    j.si_no("includeSubfolders", f.subcarpetas, true)?;
    j.si_no("favorites", f.favoritas, false)?;
    j.si_no("weak", f.debiles, false)?;
    j.si_no("noTotp", f.sin_totp, false)?;
    j.si_no("expiringSoon", f.caducan, false)?;
    if f.orden != Orden::Nombre {
        j.enumerado("sort", f.orden.nombre())?;
    }
    j.cerrar()
}

#[cfg(test)]
mod tests {
    use super::{escribir_datos, escribir_datos_para_kotlin};
    use crate::asignador::pruebas::borrados;
    use crate::boveda::json_leer::leer_datos;
    use crate::boveda::modelo::{Datos, Ficha, Hueco, Tipo};
    use crate::boveda::texto::Texto;
    use crate::error::Codigo;
    use crate::formato::sobre::SITIO;
    use crate::prim::fallos;

    fn leer(json: &str) -> Datos {
        leer_datos(json.as_bytes(), 4).expect("se lee")
    }

    fn escrito(d: &Datos) -> String {
        let v = escribir_datos(&d.prestados()).expect("se escribe");
        String::from_utf8(v.to_vec()).expect("es UTF-8")
    }

    fn con_nombre(unidades: &[u16]) -> String {
        let mut d = leer("{}");
        d.organizacion.nombre = Texto::de(unidades.iter().copied()).expect("cabe");
        escrito(&d)
    }

    /// Los escapes de la 2.1.2: los controles, la comilla y la barra. Ni `/`, ni 7F, ni U+2028. Un sustituto suelto es un `?`.
    #[test]
    fn los_escapes_de_la_212() {
        let controles: Vec<u16> = (0..0x20)
            .chain([0x22, 0x5C, 0x2F, 0x7F, 0x80, 0x2028])
            .collect();
        assert_eq!(
            con_nombre(&controles),
            concat!(
                r#"{"name":"\u0000\u0001\u0002\u0003\u0004\u0005\u0006\u0007\b\t\n\u000b\f\r\u000e\u000f"#,
                r"\u0010\u0011\u0012\u0013\u0014\u0015\u0016\u0017\u0018\u0019\u001a\u001b\u001c\u001d\u001e\u001f",
                r#"\"\\/"#,
                "\u{7F}\u{80}\u{2028}\"}"
            )
        );
        assert_eq!(
            con_nombre(&[0xD800, 0xDC00, 0xDC00, 0xD800, 0x61]),
            "{\"name\":\"\u{10000}??a\"}"
        );
        assert_eq!(con_nombre(&[0xD800]), r#"{"name":"?"}"#);
    }

    /// Para Kotlin, lo mismo salvo los sustitutos sueltos, que al leerlo otra vez son los mismos.
    #[test]
    fn para_kotlin_los_sueltos_van_escapados() {
        let unidades = [0xD800, 0xDC00, 0xDC00, 0xD83D, 0x61, 0x22, 0x1F, 0xDFFF];
        let mut d = leer("{}");
        d.organizacion.nombre = Texto::de(unidades.into_iter()).expect("cabe");
        let json = escribir_datos_para_kotlin(&d.prestados()).expect("se escribe");
        let esperado = "{\"name\":\"\u{10000}\\udc00\\ud83da\\\"\\u001f\\udfff\"}";
        assert_eq!(core::str::from_utf8(&json), Ok(esperado));
        let otra = leer_datos(&json, 4).expect("se lee");
        assert!(otra.organizacion.nombre.unidades().eq(unidades));
        // Sin ninguno suelto, los mismos bytes que en el archivo.
        d.organizacion.nombre = Texto::de("añ€\u{1F511}\"\n".encode_utf16()).expect("cabe");
        let (a, b) = (d.prestados(), d.prestados());
        assert_eq!(
            **escribir_datos_para_kotlin(&a).expect("se escribe"),
            **escribir_datos(&b).expect("se escribe")
        );
    }

    /// El orden es el de `orden`, no el del almacén, y un índice que no lleva a ninguna entrada no se escribe callando.
    #[test]
    fn por_el_orden_y_no_por_el_almacen() {
        let mut d = leer("{}");
        for letra in ['a', 'b', 'c'] {
            let t = || Texto::de([letra as u16].into_iter()).expect("cabe");
            let ficha = Ficha::nueva(t(), Tipo::Nota, t(), 0, i64::MIN);
            d.almacen.push(Hueco(Some(crate::boveda::modelo::Entrada {
                ficha,
                adjuntos: Vec::new(),
                historial: Vec::new(),
            })));
        }
        d.almacen[1] = Hueco(None);
        d.orden = vec![2, 0];
        assert_eq!(
            escrito(&d),
            concat!(
                r#"{"entries":[{"id":"c","type":"NOTE","title":"c","createdAt":0,"updatedAt":-9223372036854775808},"#,
                r#"{"id":"a","type":"NOTE","title":"a","createdAt":0,"updatedAt":-9223372036854775808}]}"#
            )
        );
        for malo in [1, 3, u32::MAX] {
            d.orden = vec![0, malo];
            assert_eq!(
                escribir_datos(&d.prestados()).err(),
                Some(Codigo::Interno),
                "{malo}"
            );
        }
    }

    /// `el_json_se_reserva_una_vez`: con una bóveda grande, un solo bloque del tamaño justo y con sitio para sellarlo, y nada más
    /// que se haya reservado y soltado por el camino. Es el pico de escritura: el JSON y lo que ya hubiera.
    #[test]
    fn el_json_se_reserva_una_vez() {
        let megas = if cfg!(miri) { 0 } else { 24 };
        let una = |i: usize| {
            let notas = "ñ\\n€🔐 ".repeat(80);
            format!(
                r#"{{"id":"{i}","type":"NOTE","title":"t","notes":"{notas}","createdAt":1,"updatedAt":2}}"#
            )
        };
        let cuantas = (megas << 20) / una(0).len() + 2;
        let entradas: Vec<String> = (0..cuantas).map(una).collect();
        let json = format!(r#"{{"entries":[{}]}}"#, entradas.join(","));
        let d = leer(&json);
        assert_eq!(d.orden.len(), cuantas);

        fallos::fallar_la(1);
        assert_eq!(
            escribir_datos(&d.prestados()).err(),
            Some(Codigo::SinMemoria)
        );
        fallos::fallar_la(2);
        let antes = borrados();
        let v = escribir_datos(&d.prestados()).expect("no hay una segunda reserva");
        fallos::fallar_la(0);
        assert_eq!(borrados(), antes, "nada soltado por el camino");
        assert!(v.as_slice() == json.as_bytes());
        assert_eq!(v.capacity(), json.len() + SITIO);
        drop(v);
        assert_eq!(borrados() - antes, json.len() + SITIO, "y se borra entero");
    }
}
