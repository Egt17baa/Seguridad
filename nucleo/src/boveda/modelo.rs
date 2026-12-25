// SPDX-License-Identifier: GPL-3.0-only
// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
//! Lo que hay en una bóveda: `VaultFile` y `VaultData` de Kotlin, con los nombres de aquí. Al lado de cada campo, el suyo en el
//! JSON cuando no se parece.
//!
//! Ningún tipo tiene `Debug` ni `Clone`. Los textos se ponen a cero al soltarse; los números y las listas los borra el asignador.

use super::json_leer::Cadena;
use super::texto::Texto;
use crate::formato::sobre::Campos;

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
    /// Los índices del almacén, en el orden de la bóveda.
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
    use super::{ClaseCampo, Color, FormatoNotas, Orden, Tipo};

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
