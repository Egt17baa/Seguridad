// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Lo que hay en una bóveda: `VaultFile` y `VaultData` de Kotlin, con los nombres de aquí. Al lado de cada campo, el suyo en el
//! JSON cuando no se parece.
//!
//! Ningún tipo tiene `Debug` ni `Clone`. Los textos se ponen a cero al soltarse; los números y las listas los borra el asignador.

use super::json_leer::Cadena;
use super::texto::Texto;
use crate::error::Codigo;
use crate::formato::sobre::Campos;
use crate::prim::reservar;

/// El formato de la bóveda (`VaultFile.FORMAT`).
pub(crate) const FORMATO: &[u8] = b"seguridad-vault";

/// La versión que se escribe, cuyos datos son un `VaultData` (`VaultFile.VERSION`); los de las anteriores son la lista de entradas.
pub(crate) const VERSION: i32 = 4;

/// El archivo de la bóveda, sin abrir (`VaultFile`). Su Base64 no está mirado: cada uno se decodifica al pedirlo, en su sitio del
/// orden de abrir, con `sal`, `envuelta` y `datos` (R73).
pub(crate) struct Archivo<'a> {
    /// `format`, en UTF-8.
    pub(crate) formato: Vec<u8>,
    /// 0 si el archivo no la dice.
    pub(crate) version: i32,
    /// La memoria (KiB), las pasadas y los carriles de Argon2id.
    pub(crate) kdf: (i32, i32, i32),
    /// El texto Base64 de la sal tal como viene: va así en los datos asociados, y dos textos pueden dar la misma sal.
    pub(crate) sal_texto: Vec<u8>,
    /// El de la clave de los datos, envuelta (`wrappedKey`): se vuelve a escribir tal como viene.
    pub(crate) envuelta_texto: Vec<u8>,
    /// El de los datos sellados (`data`), prestado del archivo.
    pub(super) datos_texto: Cadena<'a>,
    /// `masterCheckedAt`.
    pub(crate) revisada: i64,
    pub(crate) revision: i64,
}

impl Archivo<'_> {
    /// Los campos a la vista, para abrirlo ([`crate::formato::sobre`]).
    pub(crate) fn campos(&self) -> Campos<'_> {
        Campos {
            formato: &self.formato,
            version: self.version,
            kdf: self.kdf,
            sal: &self.sal_texto,
            revision: self.revision,
            revisada: self.revisada,
        }
    }
}

/// Un sitio del almacén de la sesión (§3.1 del plan de la parte 3); `None`, libre.
pub(crate) struct Hueco(pub(crate) Option<Entrada>);

/// Lo que se lee de unos datos (`VaultData`), con la forma de la sesión.
pub(crate) struct Datos {
    pub(crate) almacen: Vec<Hueco>,
    /// Los índices del almacén, en el orden de la bóveda y sin repetir: `pasar_a_version_4` cambia cada entrada en su sitio, y cuenta con
    /// pasar por ella una sola vez.
    pub(crate) orden: Vec<u32>,
    pub(crate) organizacion: Organizacion,
}

impl Datos {
    /// Prestados, para escribirlos.
    pub(crate) fn prestados(&self) -> DatosRef<'_> {
        DatosRef {
            almacen: &self.almacen,
            orden: &self.orden,
            organizacion: &self.organizacion,
        }
    }
}

/// Una bóveda tal como está, o como quedaría: sus entradas están en el almacén de la sesión, que comparten todos sus estados (§3.1
/// del plan de la parte 3). Una entrada del almacén no se modifica: un cambio ocupa otro hueco.
pub(crate) struct Estado {
    /// Los índices del almacén, en el orden de la bóveda.
    pub(crate) orden: Vec<u32>,
    pub(crate) organizacion: Organizacion,
    pub(crate) sobre: Sobre,
    /// `revision`: sube con cada guardado.
    pub(crate) revision: i64,
}

impl Estado {
    /// Uno con esos datos, todavía sin archivo.
    pub(crate) fn nuevo(orden: Vec<u32>, organizacion: Organizacion) -> Self {
        Self {
            orden,
            organizacion,
            sobre: Sobre::vacio(),
            revision: 0,
        }
    }

    /// Otro igual con la revisión siguiente, que da la vuelta como en Kotlin. Comparte las entradas.
    pub(crate) fn siguiente(&self) -> Result<Self, Codigo> {
        Ok(Self {
            orden: copiar(&self.orden, |i| Ok(*i))?,
            organizacion: self.organizacion.copiar()?,
            sobre: self.sobre.copiar()?,
            revision: self.revision.wrapping_add(1),
        })
    }
}

/// Lo que va a la vista en el archivo de una bóveda, menos la revisión. El formato y la versión son siempre [`FORMATO`] y
/// [`VERSION`].
pub(crate) struct Sobre {
    /// La memoria (KiB), las pasadas y los carriles de Argon2id.
    pub(crate) kdf: (i32, i32, i32),
    /// El texto de la sal, tal como vino en el archivo (R73): va en los datos asociados.
    pub(crate) sal_texto: Vec<u8>,
    /// El de la clave de los datos, envuelta. Puede no ser Base64: con la huella no se mira.
    pub(crate) envuelta_texto: Vec<u8>,
    /// `masterCheckedAt`.
    pub(crate) revisada: i64,
}

impl Sobre {
    pub(crate) fn vacio() -> Self {
        Self {
            kdf: (0, 0, 0),
            sal_texto: Vec::new(),
            envuelta_texto: Vec::new(),
            revisada: 0,
        }
    }

    pub(super) fn copiar(&self) -> Result<Self, Codigo> {
        Ok(Self {
            kdf: self.kdf,
            sal_texto: copiar(&self.sal_texto, |b| Ok(*b))?,
            envuelta_texto: copiar(&self.envuelta_texto, |b| Ok(*b))?,
            revisada: self.revisada,
        })
    }

    /// Los campos a la vista de un archivo con esta `revision`.
    pub(crate) fn campos(&self, revision: i64) -> Campos<'_> {
        Campos {
            formato: FORMATO,
            version: VERSION,
            kdf: self.kdf,
            sal: &self.sal_texto,
            revision,
            revisada: self.revisada,
        }
    }
}

/// Unos datos que se escriben sin copiar ninguna entrada.
#[derive(Clone, Copy)]
pub(crate) struct DatosRef<'a> {
    pub(crate) almacen: &'a [Hueco],
    pub(crate) orden: &'a [u32],
    pub(crate) organizacion: &'a Organizacion,
}

/// Todo lo de una bóveda que no son sus entradas.
pub(crate) struct Organizacion {
    pub(crate) carpetas: Vec<Carpeta>,
    pub(crate) vistas: Vec<Vista>,
    /// Los colores de las etiquetas, sin etiquetas repetidas y en su orden.
    pub(crate) colores: Vec<(Texto, Color)>,
    /// `lastCheckedBackupAt`; 0, nunca.
    pub(crate) copia_comprobada: i64,
    /// `lastUnlockAt`; 0, no se sabe.
    pub(crate) ultima_apertura: i64,
    /// `trashPurgeSkipped`.
    pub(crate) papelera_saltada: bool,
    /// `vaultTag`.
    pub(crate) etiqueta: Texto,
    /// `templatesVersion`.
    pub(crate) plantillas: i32,
    pub(crate) nombre: Texto,
}

impl Organizacion {
    /// `templatesVersion` si los datos no la dicen.
    pub(crate) const PLANTILLAS: i32 = 1;

    pub(crate) fn vacia() -> Self {
        Self {
            carpetas: Vec::new(),
            vistas: Vec::new(),
            colores: Vec::new(),
            copia_comprobada: 0,
            ultima_apertura: 0,
            papelera_saltada: false,
            etiqueta: Texto::vacio(),
            plantillas: Self::PLANTILLAS,
            nombre: Texto::vacio(),
        }
    }

    pub(crate) fn copiar(&self) -> Result<Self, Codigo> {
        Ok(Self {
            carpetas: copiar(&self.carpetas, |c| {
                Ok(Carpeta {
                    id: c.id.copiar()?,
                    nombre: c.nombre.copiar()?,
                    madre: c.madre.as_ref().map(Texto::copiar).transpose()?,
                    orden: c.orden,
                })
            })?,
            vistas: copiar(&self.vistas, |v| {
                Ok(Vista {
                    id: v.id.copiar()?,
                    nombre: v.nombre.copiar()?,
                    filtro: v.filtro.copiar()?,
                })
            })?,
            colores: copiar(&self.colores, |(etiqueta, color)| {
                Ok((etiqueta.copiar()?, *color))
            })?,
            copia_comprobada: self.copia_comprobada,
            ultima_apertura: self.ultima_apertura,
            papelera_saltada: self.papelera_saltada,
            etiqueta: self.etiqueta.copiar()?,
            plantillas: self.plantillas,
            nombre: self.nombre.copiar()?,
        })
    }

    pub(crate) fn igual(&self, otra: &Self) -> bool {
        let Self {
            carpetas,
            vistas,
            colores,
            copia_comprobada,
            ultima_apertura,
            papelera_saltada,
            etiqueta,
            plantillas,
            nombre,
        } = self;
        *copia_comprobada == otra.copia_comprobada
            && *ultima_apertura == otra.ultima_apertura
            && *papelera_saltada == otra.papelera_saltada
            && *plantillas == otra.plantillas
            && etiqueta.igual(&otra.etiqueta)
            && nombre.igual(&otra.nombre)
            && iguales(carpetas, &otra.carpetas, |a, b| {
                a.id.igual(&b.id)
                    && a.nombre.igual(&b.nombre)
                    && mismo(a.madre.as_ref(), b.madre.as_ref(), Texto::igual)
                    && a.orden == b.orden
            })
            && iguales(vistas, &otra.vistas, |a, b| {
                a.id.igual(&b.id) && a.nombre.igual(&b.nombre) && a.filtro.igual(&b.filtro)
            })
            && iguales(colores, &otra.colores, |(a, x), (b, y)| {
                a.igual(b) && x == y
            })
    }
}

/// Una entrada (`VaultEntry`): su ficha y lo que una versión antigua nunca tiene.
pub(crate) struct Entrada {
    pub(crate) ficha: Ficha,
    pub(crate) adjuntos: Vec<Adjunto>,
    pub(crate) historial: Vec<Version>,
}

/// Una versión anterior de una entrada (`EntryVersion`). Sin historial ni adjuntos, y no por una comprobación: no tiene dónde.
pub(crate) struct Version {
    pub(crate) guardada: i64,
    pub(crate) ficha: Ficha,
}

/// Los campos de una entrada, menos sus adjuntos y su historial.
pub(crate) struct Ficha {
    pub(crate) id: Texto,
    pub(crate) tipo: Tipo,
    pub(crate) titulo: Texto,
    pub(crate) usuario: Texto,
    pub(crate) contrasena: Texto,
    pub(crate) url: Texto,
    pub(crate) notas: Texto,
    /// `seedWords`.
    pub(crate) frase: Texto,
    pub(crate) totp: Option<Totp>,
    /// `createdAt`.
    pub(crate) creada: i64,
    /// `updatedAt`.
    pub(crate) cambiada: i64,
    pub(crate) favorita: bool,
    pub(crate) etiquetas: Vec<Texto>,
    /// `passwordHistory`, la más nueva delante.
    pub(crate) contrasenas: Vec<ContrasenaAntigua>,
    /// `identitySeed`, en Base64.
    pub(crate) semilla: Texto,
    /// `card`, en Base64.
    pub(crate) tarjeta: Texto,
    pub(crate) verificada: bool,
    /// `verifiedAt`.
    pub(crate) verificada_en: i64,
    /// `verifiedBy`.
    pub(crate) verificada_por: Texto,
    /// `folderId`.
    pub(crate) carpeta: Option<Texto>,
    pub(crate) campos: Vec<Campo>,
    pub(crate) formato_notas: FormatoNotas,
    /// `deletedAt`; `None` si no está en la papelera.
    pub(crate) borrada: Option<i64>,
    /// `expiresAt`.
    pub(crate) caduca: Option<i64>,
    /// `rotateMonths`.
    pub(crate) rotar_meses: Option<i32>,
    /// `lastUsedAt`.
    pub(crate) usada: Option<i64>,
    /// `passwordChangedAt`.
    pub(crate) contrasena_cambiada: Option<i64>,
}

impl Ficha {
    /// Una con los campos obligatorios de `VaultEntry` y los demás en su valor por defecto.
    pub(crate) fn nueva(id: Texto, tipo: Tipo, titulo: Texto, creada: i64, cambiada: i64) -> Self {
        Self {
            id,
            tipo,
            titulo,
            usuario: Texto::vacio(),
            contrasena: Texto::vacio(),
            url: Texto::vacio(),
            notas: Texto::vacio(),
            frase: Texto::vacio(),
            totp: None,
            creada,
            cambiada,
            favorita: false,
            etiquetas: Vec::new(),
            contrasenas: Vec::new(),
            semilla: Texto::vacio(),
            tarjeta: Texto::vacio(),
            verificada: false,
            verificada_en: 0,
            verificada_por: Texto::vacio(),
            carpeta: None,
            campos: Vec::new(),
            formato_notas: FormatoNotas::Plano,
            borrada: None,
            caduca: None,
            rotar_meses: None,
            usada: None,
            contrasena_cambiada: None,
        }
    }
}

/// Otra lista con lo que da `uno` de cada elemento, en una reserva del tamaño justo.
pub(super) fn copiar<T>(
    lista: &[T],
    uno: impl Fn(&T) -> Result<T, Codigo>,
) -> Result<Vec<T>, Codigo> {
    let mut copia = Vec::new();
    if !lista.is_empty() {
        reservar(&mut copia, lista.len())?;
    }
    for t in lista {
        copia.push(uno(t)?);
    }
    Ok(copia)
}

/// Si las dos listas tienen lo mismo y en el mismo orden.
fn iguales<T>(a: &[T], b: &[T], uno: impl Fn(&T, &T) -> bool) -> bool {
    a.len() == b.len() && a.iter().zip(b).all(|(a, b)| uno(a, b))
}

fn mismo<T>(a: Option<&T>, b: Option<&T>, uno: impl Fn(&T, &T) -> bool) -> bool {
    match (a, b) {
        (None, None) => true,
        (Some(a), Some(b)) => uno(a, b),
        _ => false,
    }
}

impl Entrada {
    /// Otra igual, con las versiones de su historial que diga `queda`.
    pub(crate) fn copiar(&self, queda: impl Fn(usize) -> bool) -> Result<Self, Codigo> {
        let versiones = || (0..).zip(&self.historial).filter(|(i, _)| queda(*i));
        let mut historial = Vec::new();
        let cuantas = versiones().count();
        if cuantas > 0 {
            reservar(&mut historial, cuantas)?;
        }
        for (_, v) in versiones() {
            historial.push(Version {
                guardada: v.guardada,
                ficha: v.ficha.copiar()?,
            });
        }
        Ok(Self {
            ficha: self.ficha.copiar()?,
            adjuntos: copiar(&self.adjuntos, |a| {
                Ok(Adjunto {
                    id: a.id.copiar()?,
                    nombre: a.nombre.copiar()?,
                    tamano: a.tamano,
                    sha256: a.sha256.copiar()?,
                    clave: a.clave.copiar()?,
                })
            })?,
            historial,
        })
    }

    /// Si no cambia nada.
    pub(crate) fn igual(&self, otra: &Self) -> bool {
        self.igual_salvo_sitio(otra)
            && self.ficha.mismo_sitio(&otra.ficha)
            && self.ficha.usada == otra.ficha.usada
    }

    /// Si solo cambia dónde está: su carpeta, su último uso o la papelera (`sameButPlace`).
    pub(crate) fn igual_salvo_sitio(&self, otra: &Self) -> bool {
        self.ficha.igual_salvo_sitio(&otra.ficha)
            && iguales(&self.adjuntos, &otra.adjuntos, |a, b| {
                let Adjunto {
                    id,
                    nombre,
                    tamano,
                    sha256,
                    clave,
                } = a;
                id.igual(&b.id)
                    && nombre.igual(&b.nombre)
                    && *tamano == b.tamano
                    && sha256.igual(&b.sha256)
                    && clave.igual(&b.clave)
            })
            && iguales(&self.historial, &otra.historial, |a, b| {
                a.guardada == b.guardada
                    && a.ficha.igual_salvo_sitio(&b.ficha)
                    && a.ficha.mismo_sitio(&b.ficha)
                    && a.ficha.usada == b.ficha.usada
            })
    }
}

impl Ficha {
    /// Otra igual.
    pub(crate) fn copiar(&self) -> Result<Self, Codigo> {
        let mut copia = self.copiar_sin_antiguas()?;
        copia.contrasenas = copiar(&self.contrasenas, |c| {
            Ok(ContrasenaAntigua {
                contrasena: c.contrasena.copiar()?,
                cambiada: c.cambiada,
            })
        })?;
        Ok(copia)
    }

    /// Otra igual, sin la lista de contraseñas de la 1.4.3: lo que guarda una versión (`asVersion`).
    pub(crate) fn copiar_sin_antiguas(&self) -> Result<Self, Codigo> {
        Ok(Self {
            id: self.id.copiar()?,
            tipo: self.tipo,
            titulo: self.titulo.copiar()?,
            usuario: self.usuario.copiar()?,
            contrasena: self.contrasena.copiar()?,
            url: self.url.copiar()?,
            notas: self.notas.copiar()?,
            frase: self.frase.copiar()?,
            totp: self.totp.as_ref().map(Totp::copiar).transpose()?,
            creada: self.creada,
            cambiada: self.cambiada,
            favorita: self.favorita,
            etiquetas: copiar(&self.etiquetas, Texto::copiar)?,
            contrasenas: Vec::new(),
            semilla: self.semilla.copiar()?,
            tarjeta: self.tarjeta.copiar()?,
            verificada: self.verificada,
            verificada_en: self.verificada_en,
            verificada_por: self.verificada_por.copiar()?,
            carpeta: self.carpeta.as_ref().map(Texto::copiar).transpose()?,
            campos: copiar(&self.campos, |c| {
                Ok(Campo {
                    id: c.id.copiar()?,
                    nombre: c.nombre.copiar()?,
                    clase: c.clase,
                    valor: c.valor.copiar()?,
                    caduca: c.caduca,
                })
            })?,
            formato_notas: self.formato_notas,
            borrada: self.borrada,
            caduca: self.caduca,
            rotar_meses: self.rotar_meses,
            usada: self.usada,
            contrasena_cambiada: self.contrasena_cambiada,
        })
    }

    /// Si solo cambian las fechas de uso y de cambio y lo que se sabe de sus contraseñas de antes: no hace falta una versión
    /// (`changedFrom`).
    pub(crate) fn igual_salvo_fechas(&self, otra: &Self) -> bool {
        self.mismo_contenido(otra) && self.mismo_sitio(otra)
    }

    fn igual_salvo_sitio(&self, otra: &Self) -> bool {
        self.mismo_contenido(otra)
            && self.cambiada == otra.cambiada
            && self.contrasena_cambiada == otra.contrasena_cambiada
            && iguales(&self.contrasenas, &otra.contrasenas, |a, b| {
                a.contrasena.igual(&b.contrasena) && a.cambiada == b.cambiada
            })
    }

    /// La misma carpeta y, si están en la papelera, desde la misma hora.
    fn mismo_sitio(&self, otra: &Self) -> bool {
        self.borrada == otra.borrada
            && mismo(self.carpeta.as_ref(), otra.carpeta.as_ref(), Texto::igual)
    }

    /// Todos los campos, menos los que se nombran con `_`, que mira quien llama.
    fn mismo_contenido(&self, otra: &Self) -> bool {
        let Self {
            id,
            tipo,
            titulo,
            usuario,
            contrasena,
            url,
            notas,
            frase,
            totp,
            creada,
            cambiada: _,
            favorita,
            etiquetas,
            contrasenas: _,
            semilla,
            tarjeta,
            verificada,
            verificada_en,
            verificada_por,
            carpeta: _,
            campos,
            formato_notas,
            borrada: _,
            caduca,
            rotar_meses,
            usada: _,
            contrasena_cambiada: _,
        } = self;
        let textos = [
            (id, &otra.id),
            (titulo, &otra.titulo),
            (usuario, &otra.usuario),
            (contrasena, &otra.contrasena),
            (url, &otra.url),
            (notas, &otra.notas),
            (frase, &otra.frase),
            (semilla, &otra.semilla),
            (tarjeta, &otra.tarjeta),
            (verificada_por, &otra.verificada_por),
        ];
        textos.iter().all(|(a, b)| a.igual(b))
            && *tipo == otra.tipo
            && *creada == otra.creada
            && *favorita == otra.favorita
            && *verificada == otra.verificada
            && *verificada_en == otra.verificada_en
            && *formato_notas == otra.formato_notas
            && *caduca == otra.caduca
            && *rotar_meses == otra.rotar_meses
            && mismo(totp.as_ref(), otra.totp.as_ref(), Totp::igual)
            && iguales(etiquetas, &otra.etiquetas, Texto::igual)
            && iguales(campos, &otra.campos, |a, b| {
                let Campo {
                    id,
                    nombre,
                    clase,
                    valor,
                    caduca,
                } = a;
                id.igual(&b.id)
                    && nombre.igual(&b.nombre)
                    && *clase == b.clase
                    && valor.igual(&b.valor)
                    && *caduca == b.caduca
            })
    }
}

/// Una cuenta TOTP (`TotpSecret`).
pub(crate) struct Totp {
    /// En Base32, como se escribió.
    pub(crate) secreto: Texto,
    pub(crate) emisor: Texto,
    pub(crate) cuenta: Texto,
    /// `None` es el valor por defecto, [`Totp::ALGORITMO`], sin gastar memoria en él.
    pub(crate) algoritmo: Option<Texto>,
    pub(crate) digitos: i32,
    pub(crate) periodo: i32,
}

impl Totp {
    pub(crate) const ALGORITMO: &str = "SHA1";
    pub(crate) const DIGITOS: i32 = 6;
    pub(crate) const PERIODO: i32 = 30;

    fn copiar(&self) -> Result<Self, Codigo> {
        Ok(Self {
            secreto: self.secreto.copiar()?,
            emisor: self.emisor.copiar()?,
            cuenta: self.cuenta.copiar()?,
            algoritmo: self.algoritmo.as_ref().map(Texto::copiar).transpose()?,
            digitos: self.digitos,
            periodo: self.periodo,
        })
    }

    fn igual(&self, otra: &Self) -> bool {
        let Self {
            secreto,
            emisor,
            cuenta,
            algoritmo,
            digitos,
            periodo,
        } = self;
        // El de por defecto puede venir escrito o no.
        let algoritmo = match (algoritmo, &otra.algoritmo) {
            (Some(a), Some(b)) => a.igual(b),
            (a, b) => a.iter().chain(b).all(|a| a.es(Self::ALGORITMO)),
        };
        algoritmo
            && secreto.igual(&otra.secreto)
            && emisor.igual(&otra.emisor)
            && cuenta.igual(&otra.cuenta)
            && *digitos == otra.digitos
            && *periodo == otra.periodo
    }
}

/// Una contraseña que ya no vale (`PasswordChange`).
pub(crate) struct ContrasenaAntigua {
    pub(crate) contrasena: Texto,
    pub(crate) cambiada: i64,
}

/// Un adjunto (`AttachmentRef`): su archivo va aparte, cifrado con `clave`.
pub(crate) struct Adjunto {
    pub(crate) id: Texto,
    pub(crate) nombre: Texto,
    pub(crate) tamano: i64,
    pub(crate) sha256: Texto,
    /// En Base64.
    pub(crate) clave: Texto,
}

/// Un campo que añade el usuario (`CustomField`).
pub(crate) struct Campo {
    pub(crate) id: Texto,
    pub(crate) nombre: Texto,
    pub(crate) clase: ClaseCampo,
    pub(crate) valor: Texto,
    pub(crate) caduca: bool,
}

/// Una carpeta (`Folder`).
pub(crate) struct Carpeta {
    pub(crate) id: Texto,
    pub(crate) nombre: Texto,
    /// `parentId`.
    pub(crate) madre: Option<Texto>,
    pub(crate) orden: i32,
}

/// Una vista guardada (`SavedView`).
pub(crate) struct Vista {
    pub(crate) id: Texto,
    pub(crate) nombre: Texto,
    pub(crate) filtro: Filtro,
}

/// Lo que filtra una vista (`EntryFilter`).
#[expect(
    clippy::struct_excessive_bools,
    reason = "son los del formato, cada uno por su lado"
)]
pub(crate) struct Filtro {
    pub(crate) texto: Texto,
    /// Sin repetir y en su orden.
    pub(crate) tipos: Vec<Tipo>,
    /// Sin repetir y en su orden.
    pub(crate) etiquetas: Vec<Texto>,
    pub(crate) carpeta: Option<Texto>,
    pub(crate) subcarpetas: bool,
    pub(crate) favoritas: bool,
    pub(crate) debiles: bool,
    pub(crate) sin_totp: bool,
    pub(crate) caducan: bool,
    pub(crate) orden: Orden,
}

impl Filtro {
    pub(crate) fn vacio() -> Self {
        Self {
            texto: Texto::vacio(),
            tipos: Vec::new(),
            etiquetas: Vec::new(),
            carpeta: None,
            subcarpetas: true,
            favoritas: false,
            debiles: false,
            sin_totp: false,
            caducan: false,
            orden: Orden::Nombre,
        }
    }

    fn copiar(&self) -> Result<Self, Codigo> {
        Ok(Self {
            texto: self.texto.copiar()?,
            tipos: copiar(&self.tipos, |t| Ok(*t))?,
            etiquetas: copiar(&self.etiquetas, Texto::copiar)?,
            carpeta: self.carpeta.as_ref().map(Texto::copiar).transpose()?,
            ..*self
        })
    }

    fn igual(&self, otro: &Self) -> bool {
        let Self {
            texto,
            tipos,
            etiquetas,
            carpeta,
            subcarpetas,
            favoritas,
            debiles,
            sin_totp,
            caducan,
            orden,
        } = self;
        texto.igual(&otro.texto)
            && *tipos == otro.tipos
            && iguales(etiquetas, &otro.etiquetas, Texto::igual)
            && mismo(carpeta.as_ref(), otro.carpeta.as_ref(), Texto::igual)
            && *subcarpetas == otro.subcarpetas
            && *favoritas == otro.favoritas
            && *debiles == otro.debiles
            && *sin_totp == otro.sin_totp
            && *caducan == otro.caducan
            && *orden == otro.orden
    }
}

/// Un enumerado que va por su nombre en el JSON.
macro_rules! enumerado {
    ($(#[$que:meta])* $tipo:ident { $($variante:ident = $nombre:literal,)+ }) => {
        $(#[$que])*
        #[derive(Clone, Copy, Debug, PartialEq, Eq)]
        pub(crate) enum $tipo { $($variante,)+ }

        impl $tipo {
            /// Todos, en su orden.
            pub(crate) const TODOS: &[Self] = &[$(Self::$variante,)+];

            /// Su nombre en el JSON.
            pub(crate) const fn nombre(self) -> &'static str {
                match self { $(Self::$variante => $nombre,)+ }
            }

            /// El de ese nombre, exacto.
            pub(crate) fn de(nombre: &str) -> Option<Self> {
                Self::TODOS.iter().copied().find(|t| t.nombre() == nombre)
            }
        }
    };
}

enumerado!(
    /// `EntryType`.
    Tipo {
        Acceso = "LOGIN",
        Frase = "SEED",
        Nota = "NOTE",
        Totp = "TOTP",
        Identidad = "IDENTITY",
        Contacto = "CONTACT",
        TarjetaBancaria = "CARD",
        Wifi = "WIFI",
        Licencia = "LICENSE",
        Pasaporte = "PASSPORT",
    }
);
impl Tipo {
    /// Una identidad o un contacto, que no llevan carpeta, historial ni adjuntos (`isPersonal`).
    pub(crate) const fn es_personal(self) -> bool {
        matches!(self, Self::Identidad | Self::Contacto)
    }
}

enumerado!(
    /// `FieldKind`.
    ClaseCampo {
        Texto = "TEXT",
        Oculto = "HIDDEN",
        Numero = "NUMBER",
        Fecha = "DATE",
    }
);
enumerado!(
    /// `NotesFormat`; por defecto, `Plano`.
    FormatoNotas {
        Plano = "PLAIN",
        Limitado = "LIMITED",
    }
);
enumerado!(
    /// `SortOrder`; por defecto, `Nombre`.
    Orden {
        Nombre = "NAME",
        Cambiada = "UPDATED",
        Creada = "CREATED",
        Usada = "USED",
    }
);
enumerado!(
    /// `TagColor`.
    Color {
        Rojo = "RED",
        Naranja = "ORANGE",
        Amarillo = "YELLOW",
        Verde = "GREEN",
        Turquesa = "TEAL",
        Azul = "BLUE",
        Morado = "PURPLE",
        Gris = "GRAY",
    }
);

#[cfg(test)]
mod tests {
    use super::{ClaseCampo, Color, Entrada, FormatoNotas, Orden, Tipo};
    use crate::boveda::json_leer::leer_datos;

    /// Con todos sus campos.
    const COMPLETA: &str = concat!(
        r#"{"id":"i","type":"LOGIN","title":"t","username":"u","password":"p","url":"w","notes":"n","seedWords":"s","#,
        r#""totp":{"secret":"GE","issuer":"i","account":"c","algorithm":"SHA256","digits":8,"period":60},"createdAt":3,"updatedAt":4,"#,
        r#""favorite":true,"tags":["x","y"],"passwordHistory":[{"password":"q","changedAt":5}],"#,
        r#""attachments":[{"id":"ai","name":"an","size":12,"sha256":"as","key":"ak"}],"identitySeed":"is","card":"cc","#,
        r#""verified":true,"verifiedAt":7,"verifiedBy":"vk","folderId":"c1","#,
        r#""fields":[{"id":"fi","name":"fn","kind":"DATE","value":"fv","expires":true}],"notesFormat":"LIMITED","#,
        r#""history":[{"savedAt":8,"entry":{"id":"i","type":"NOTE","title":"ht","createdAt":31,"updatedAt":41,"#,
        r#""passwordHistory":[{"password":"hq","changedAt":51}],"folderId":"c2","deletedAt":21,"lastUsedAt":101,"passwordChangedAt":111}}],"#,
        r#""deletedAt":2,"expiresAt":9,"rotateMonths":6,"lastUsedAt":10,"passwordChangedAt":11}"#
    );

    fn entrada(json: &str) -> Entrada {
        let json = format!(r#"{{"entries":[{json}]}}"#);
        let mut d = leer_datos(json.as_bytes(), 4).expect("se lee");
        d.almacen.remove(0).0.expect("está")
    }

    /// Cada campo cuenta al comparar, menos los que se dicen. Los de una versión cuentan todos.
    #[test]
    fn que_es_lo_mismo() {
        let una = entrada(COMPLETA);
        let copia = una.copiar(|_| true).expect("cabe");
        assert!(una.igual_salvo_sitio(&copia) && una.ficha.igual_salvo_fechas(&copia.ficha));
        // Cada uno, con lo que dicen `igual_salvo_sitio` e `igual_salvo_fechas`.
        for (de, a, sitio, fechas) in [
            (r#""folderId":"c1""#, r#""folderId":"c""#, true, false),
            (r#""folderId":"c1","#, "", true, false),
            (r#""deletedAt":2,"#, r#""deletedAt":3,"#, true, false),
            (r#""lastUsedAt":10,"#, r#""lastUsedAt":11,"#, true, true),
            (r#""updatedAt":4,"#, r#""updatedAt":5,"#, false, true),
            (r#""password":"q""#, r#""password":"r""#, false, true),
            (r#""changedAt":5}"#, r#""changedAt":6}"#, false, true),
            (
                r#""passwordChangedAt":11}"#,
                r#""passwordChangedAt":12}"#,
                false,
                true,
            ),
            (r#""id":"ai""#, r#""id":"a""#, false, true),
            (r#""an""#, r#""a""#, false, true),
            (r#""size":12"#, r#""size":13"#, false, true),
            (r#""as""#, r#""a""#, false, true),
            (r#""ak""#, r#""a""#, false, true),
            (r#""savedAt":8"#, r#""savedAt":9"#, false, true),
            (r#""ht""#, r#""h""#, false, true),
            (r#""updatedAt":41"#, r#""updatedAt":42"#, false, true),
            (r#""hq""#, r#""h""#, false, true),
            (r#""c2""#, r#""c""#, false, true),
            (r#""deletedAt":21"#, r#""deletedAt":22"#, false, true),
            (r#""lastUsedAt":101"#, r#""lastUsedAt":102"#, false, true),
            (
                r#""passwordChangedAt":111"#,
                r#""passwordChangedAt":112"#,
                false,
                true,
            ),
            (r#"{"id":"i""#, r#"{"id":"j""#, false, false),
            ("LOGIN", "SEED", false, false),
            (r#""t""#, r#""T""#, false, false),
            (r#""u""#, r#""U""#, false, false),
            (r#""p""#, r#""P""#, false, false),
            (r#""w""#, r#""W""#, false, false),
            (r#""n""#, r#""N""#, false, false),
            (r#""s""#, r#""S""#, false, false),
            ("GE", "GF", false, false),
            (r#""issuer":"i""#, r#""issuer":"j""#, false, false),
            (r#""account":"c""#, r#""account":"d""#, false, false),
            ("SHA256", "SHA512", false, false),
            ("SHA256", "SHA1", false, false),
            (r#""digits":8"#, r#""digits":7"#, false, false),
            (r#""period":60"#, r#""period":61"#, false, false),
            (r#""createdAt":3,"#, r#""createdAt":4,"#, false, false),
            (r#""favorite":true"#, r#""favorite":false"#, false, false),
            (r#"["x","y"]"#, r#"["y","x"]"#, false, false),
            (r#"["x","y"]"#, r#"["x"]"#, false, false),
            (r#""is""#, r#""i""#, false, false),
            (r#""cc""#, r#""c""#, false, false),
            (r#""verified":true"#, r#""verified":false"#, false, false),
            (r#""verifiedAt":7"#, r#""verifiedAt":8"#, false, false),
            (r#""vk""#, r#""v""#, false, false),
            (r#""fi""#, r#""f""#, false, false),
            (r#""fn""#, r#""f""#, false, false),
            ("DATE", "TEXT", false, false),
            (r#""fv""#, r#""f""#, false, false),
            (r#""expires":true"#, r#""expires":false"#, false, false),
            ("LIMITED", "PLAIN", false, false),
            (r#""expiresAt":9"#, r#""expiresAt":8"#, false, false),
            (r#""rotateMonths":6"#, r#""rotateMonths":7"#, false, false),
        ] {
            assert!(COMPLETA.contains(de), "{de}");
            let otra = entrada(&COMPLETA.replacen(de, a, 1));
            for (a, b) in [(&una, &otra), (&otra, &una)] {
                let dicen = (a.igual_salvo_sitio(b), a.ficha.igual_salvo_fechas(&b.ficha));
                assert_eq!(dicen, (sitio, fechas), "{de}");
            }
        }
        // El algoritmo de por defecto puede venir escrito o no. El lector los deja igual; aquí, a mano.
        let por_defecto = entrada(&COMPLETA.replace("SHA256", "SHA1"));
        let mut escrito = entrada(&COMPLETA.replace("SHA256", "SHA1"));
        let totp = escrito.ficha.totp.as_mut().expect("lo tiene");
        totp.algoritmo =
            Some(crate::boveda::texto::Texto::de("SHA1".encode_utf16()).expect("cabe"));
        assert!(escrito.igual_salvo_sitio(&por_defecto) && por_defecto.igual_salvo_sitio(&escrito));
    }

    /// Al copiar, un campo no depende de otro: también con uno solo de los dos de la caducidad.
    #[test]
    fn se_copia_sin_uno_de_la_caducidad() {
        for (sin, caduca, rotar_meses) in [
            (r#""rotateMonths":6,"#, Some(9), None),
            (r#""expiresAt":9,"#, None, Some(6)),
        ] {
            assert!(COMPLETA.contains(sin), "{sin}");
            let una = entrada(&COMPLETA.replacen(sin, "", 1));
            let copia = una.copiar(|_| true).expect("cabe");
            assert_eq!(
                (copia.ficha.caduca, copia.ficha.rotar_meses),
                (caduca, rotar_meses)
            );
            assert!(una.igual_salvo_sitio(&copia));
        }
    }

    /// Los nombres del JSON, todos: una errata en uno, y una bóveda con una sola entrada de ese tipo no abriría.
    /// `losEnumeradosDeLaApp`, en Kotlin, los compara con los de la 2.1.2.
    #[test]
    fn los_nombres_de_los_enumerados() {
        fn son<T: Copy + PartialEq + core::fmt::Debug>(
            todos: &[T],
            nombre: fn(T) -> &'static str,
            de: fn(&str) -> Option<T>,
            nombres: &str,
        ) {
            let hay: Vec<_> = todos.iter().map(|&t| nombre(t)).collect();
            assert_eq!(hay.join(" "), nombres);
            for &t in todos {
                assert_eq!(de(nombre(t)), Some(t));
            }
            assert_eq!(de(""), None);
        }
        son(
            Tipo::TODOS,
            Tipo::nombre,
            Tipo::de,
            "LOGIN SEED NOTE TOTP IDENTITY CONTACT CARD WIFI LICENSE PASSPORT",
        );
        son(
            ClaseCampo::TODOS,
            ClaseCampo::nombre,
            ClaseCampo::de,
            "TEXT HIDDEN NUMBER DATE",
        );
        son(
            FormatoNotas::TODOS,
            FormatoNotas::nombre,
            FormatoNotas::de,
            "PLAIN LIMITED",
        );
        son(
            Orden::TODOS,
            Orden::nombre,
            Orden::de,
            "NAME UPDATED CREATED USED",
        );
        son(
            Color::TODOS,
            Color::nombre,
            Color::de,
            "RED ORANGE YELLOW GREEN TEAL BLUE PURPLE GRAY",
        );
    }
}
