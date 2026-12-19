# El director: brief de la tarea 1.7 bis (el paso a GPL-3.0-only) y adenda a la parte B

Fecha: 19-12-2026. Rama `ccr-ad702c64-hbv0n0`, leída en `86dd35a`; al cerrar este documento la punta es `fd9b499` (dos commits más, solo de registro y de revisión) y hay trabajo sin confirmar del repaso de la 1.7, así que **P, el commit de la etiqueta, todavía no existe** (RB-3). Trabajo en solo lectura: este archivo es el único que se crea. EgtKorin se ha leído en `093ad8b` y `gh-pages` en `8346672` (con `git fetch`, sin tocar nada).

Completa y corrige la parte B de `director-1.7-y-plan.md`. Base: el dictamen `abogado-3.0-gplv3.md`, su adenda `abogado-3.0-gplv3-adenda.md` (O-1 a O-10) y las decisiones del dueño del final de `progress.md`, más la última que trae el controlador: **la web y el manual se cambian lo último, con la *release* de la 3.0 ya publicada**. Los Rulings de este documento se llaman RB-1 a RB-10.

## 0. Qué cambia respecto a `director-1.7-y-plan.md`

| Antes | Ahora |
|---|---|
| RP-16 (cabecera sin la §7) y R-19 | **Anulados.** Los términos de la §7 y la cabecera son los de EgtKorin, byte a byte salvo el nombre (RB-1) |
| RP-14 (la fecha de `NOTICE` es el día de L-1) | **Corregido** por la adenda: es el día de la fusión en `main` (RB-2) |
| RP-12, orden «la etiqueta la sube el controlador» | La etiqueta la sube **el dueño**, porque el proxy de la sesión no deja; el orden y la puerta, en RB-3 |
| RP-15 (`Signed-off-by`) | **Se mantiene**: lo añade el dueño al fusionar; ningún agente lo escribe |
| RP-17 (el oráculo, sin cabecera), RP-18 (el enlace por versión, en la parte 7), RP-19 (la preferencia de `licencias-crates.sh`), RP-20 (`blake3`) | **Se mantienen** |
| RP-4 (la política, en la parte 7) | **Se mantiene**, contra O-7 de la adenda, por la decisión nueva del dueño (RB-6) |
| O-3 a O-8 de la adenda (la web el día de la fusión) | **Aplazados** al final de la parte 7, después de publicar (RB-5) |

## 1. Los Rulings

**RB-1 (la §7 y la cabecera).** Ruling: `NOTICE` lleva el bloque de la §7 de la adenda (§2.2), y cada archivo propio, la cabecera de EgtKorin sin cambiar un byte. Vuelven las menciones a la §7 en Licencias, en el README y en los tests (O-2 de la adenda) — decisión del dueño, que sustituye a la anterior; así un archivo pasa de una app a otra sin tocarlo — coste si es un error: ninguno técnico; desaparece la única diferencia de formato que había con EgtKorin.

**RB-2 (la fecha de `NOTICE`).** Ruling: L-1 escribe en `NOTICE` la fecha del día de L-1, en el formato de EgtKorin (`AAAA-MM-DD`). El día en que el dueño fusione el PR de la parte 1, un último commit en la rama, «la fecha del cambio de licencia», la pasa a la de ese día (O-10 de la adenda) — la frase es cierta con las dos fechas: lo que se publique en la rama entre una y otra ya va marcado como GPL, y la frase solo habla de lo «no marcado con otra licencia». Por eso, si ese commit se olvidara, `NOTICE` no diría nada falso — coste si es un error: un commit de una línea el día del PR. Entra en la lista de ese día (§4.3).

**RB-3 (la etiqueta `apache-2.0-final`: qué commit, quién, cuándo y la puerta).** Ruling:
- **Qué commit:** el padre de L-1, es decir, la punta de `ccr-ad702c64-hbv0n0` en `origin` justo antes de L-1. Lo llamo **P**. Hoy no tiene hash: lo tendrá cuando se suba el último commit anterior a L-1 (este brief y lo que falte del registro incluidos). Desde ese momento la rama queda **congelada** hasta que entre L-1: nada se sube en medio. El hash de 40 caracteres que va en `NOTICE` es `git rev-parse L-1^`.
- **Quién:** el dueño, desde su ordenador, porque la sesión no puede subir etiquetas. El controlador le da el hash completo y las tres órdenes de §4.2.
- **Cuándo:** después de que yo lea L-1 en local y antes de subirlo. El controlador comprueba con `git ls-remote --tags origin 'apache-2.0-final*'` que salen dos líneas y que la de `^{}` es P. Entonces sube L-1 y L-2.
- **La puerta, mecánica:** L-1 añade `scripts/check-etiqueta-licencia.sh` y un paso en un trabajo obligatorio de la CI (propongo `jvm-check`). Lee el hash de `NOTICE` y falla si `git ls-remote --tags origin 'refs/tags/apache-2.0-final^{}'` no devuelve ese mismo hash. Sin la etiqueta anotada en `origin`, en ese commit, la comprobación obligatoria está en rojo y **el PR no se puede fusionar**.
- **Excepción, solo para no perder trabajo:** si el dueño no puede etiquetar mientras dura la sesión, L-1 y L-2 se suben ya leídos y la CI queda en rojo en ese paso, a propósito, hasta que la etiqueta exista. No se sigue con la 1.7 ter encima de un rojo sin apuntarlo en el registro.

— la adenda pide la etiqueta en `origin` antes de fusionar (O-10); una regla que depende de que alguien se acuerde se convierte así en una comprobación que bloquea sola. La excepción existe porque ya se perdió una vez trabajo sin subir con el contenedor (`progress.md`, tarea 1.7), y una rama de trabajo que cita unas horas una etiqueta que aún no está es menos grave que perder L-1 — coste si es un error: un rojo esperado en la CI durante esas horas. El paso sigue corriendo en cada PR futuro y avisa si alguien borra o mueve la etiqueta.

**RB-4 (L-1 se queda en local hasta que lo lea).** Ruling: se mantiene. Lo que miraré está en §2.6 — es el commit que cambia la licencia del proyecto: un error subido a una rama pública no se retira — coste si es un error: unas horas de espera.

**RB-5 (la web y el manual, al final).** Ruling: nada de `gh-pages` entra en la tarea 1.7 bis: ni `index.html`, ni el manual, ni su `LICENSE` ni su `NOTICE`. O-3 a O-8 de la adenda se hacen en un paso nuevo, **7.W, «la web después de publicar»**, el último de la parte 7, con la *release* `v3.0.0` ya publicada (§5) — decisión del dueño. Además es coherente: la web describe la versión que se descarga, que hasta ese día es la 2.1.x con Apache-2.0, y `CLAUDE.md` ya dice que la web solo se fusiona con la *release* publicada — coste si es un error: durante las partes 1 a 7, `main` dice GPL y la web dice Apache-2.0 de la versión publicada. Las dos frases son ciertas. Riesgo con nombre **R-20**: que alguien lea la web y crea que el código de `main` es Apache-2.0; lo corrige el `README` de `main`, que es lo que enseña el repositorio.

**RB-6 (la política, `docs/privacidad.html:25`).** Ruling: **no se toca en L-1.** Cambia en la parte 7, con el resto de los cambios de la política de la 3.0, y su copia a `gh-pages` va en el paso 7.W, el mismo día de la publicación y justo después de ella — la política de `main` se copia idéntica a `gh-pages`. Si cambiara en L-1, la regla de `CLAUDE.md` obligaría a copiarla a la web el día de la fusión de la parte 1, y eso es cambiar la web antes de publicar, que el dueño ha descartado. Dejarla sin copiar rompería la regla de la copia idéntica y pondría en rojo `check-textos` de la web. Y el texto de hoy, «su código es abierto (Apache-2.0)», es cierto de la versión publicada, que es de la que habla la política — coste si es un error: en `main` conviven unas semanas un `README` que dice GPL y una política que dice Apache-2.0. Va al Abogado al inicio de la parte 7, junto con el desvío que sigue.

Desvío con nombre, solo para la 3.0: la regla dice que la política se copia a `gh-pages` «el mismo día de cada fusión en `main` y antes de la etiqueta». En la 3.0 se copia **después de publicar**, dentro del PR de la web, para que portada y política cambien a la vez. Entre la fusión de la parte 7 y la publicación, la política de la web sigue siendo la de la 2.1.x, que es la versión publicada.

**Respuesta a la pregunta (4):** sí, cambiar la línea 25 mueve la fecha de «Última actualización» (se pone el día de la fusión, no antes) y obliga a copiarla a `gh-pages`. Por eso mismo no entra en L-1: en la 1.7 bis la política no cambia, su fecha no se mueve y no hay nada que copiar.

**RB-7 (la regla P-4 en `CLAUDE.md`).** Ruling: entra en L-1, con el texto de §2.4 — con la misma cabecera en las dos apps, traer un archivo es fácil, y lo fácil necesita límites escritos: la atribución de lo de terceros, la regla de primitivas y que EgtKorin no se toca — coste si es un error: ninguno; es una regla que restringe.

**RB-8 (los textos de licencia de Apache).** Ruling: `LICENSES/Apache-2.0.txt` es el texto canónico, idéntico al de EgtKorin (SHA-256 `cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30`), no un `git mv` del `LICENSE` de hoy, que tiene otra sangría. El *asset* `apache-2.0.txt` no se toca — igualdad byte a byte con EgtKorin y una suma que un test puede fijar — coste si es un error: ninguno; el texto es el mismo.

**RB-9 (la comprobación de cabeceras).** Ruling: un script propio, `scripts/check-cabeceras.sh`, con `git ls-files`, que corre en un trabajo obligatorio de la CI y se prueba a sí mismo con un archivo sin cabecera. No es un test de la JVM — tiene que mirar los archivos que git sigue, no las carpetas de compilación, y así corre igual en cada PR (R-5 del dictamen) — coste si es un error: un script más que mantener.

**RB-10 (lo que el dueño hace él).** Ruling: tres cosas no las hace ningún agente: subir las etiquetas, borrar las tres ramas antiguas y fusionar con su `Signed-off-by`. Las órdenes exactas están en §4.2 — la sesión no puede escribir otras referencias, y la firma es un acto del titular — coste si es un error: ninguno.

## 2. Brief de L-1: «3.0, parte 1: Clavero pasa a GPL-3.0-only»

**Antes de empezar:** leer `abogado-3.0-gplv3.md` (O-2, O-3, O-6, O-8 a O-10, O-12) y la adenda (§2.2, O-1, O-2, O-10). La ronda de la 1.7 cerrada y P subido. Un solo commit, sin subir. Mensaje en español, sin `Co-Authored-By` ni `Signed-off-by`.

### 2.1 Archivos

| Archivo | Qué se hace |
|---|---|
| `LICENSE` | Se sustituye por el texto literal de la GPL-3.0: 35 149 bytes, SHA-256 `3972dc9744f6499f0f9b2dbf76696f2ae7ad8af9b23dde66d6af86c9dfb36986` (el de EgtKorin y el de `/usr/share/common-licenses/GPL-3`) |
| `LICENSES/Apache-2.0.txt` | Nuevo (RB-8) |
| `app/src/main/assets/licenses/gpl-3.0.txt` | Nuevo, idéntico a `LICENSE` |
| `app/src/main/assets/licenses/notice.txt` | Nuevo, idéntico a `NOTICE` |
| `NOTICE` | Las líneas 1 a 4 se sustituyen por la cabecera y el bloque de §2.2. Desde «It includes third-party components…» no cambia nada, tampoco el bloque `--- crates ---` |
| `nucleo/Cargo.toml:5` | `license = "GPL-3.0-only"` |
| `nucleo/deny.toml` | En `[licenses]`, `exceptions = [{ crate = "clavero_nucleo", allow = ["GPL-3.0-only"] }]`, con un comentario como el de EgtKorin (la GPL solo por nombre, nunca en `allow`). El comentario de las líneas 1 a 3 pasa a «permissive by default (dictamen GPLv3, O-8)». Probado: sin la excepción, `licenses FAILED`; con ella, pasa |
| `scripts/nucleo/licencias-crates.sh:12` | Solo el comentario: quitar «(the app's own)» y decir que las dos son compatibles con la GPL-3.0-only y que la elección es la de la puerta de licencias de la parte 1. La línea 30 no cambia (RP-19) |
| `app/build.gradle.kts:145-146` | Solo el comentario: la app es GPL-3.0-only y `checkLicense` sigue exigiendo licencias permisivas a lo que va en el APK. `config/allowed-licenses.json` no cambia |
| `ui/screens/LicensesScreen.kt` | §2.3 |
| `ui/screens/SettingsScreen.kt:829` | §2.3 |
| `README.md` | §2.5 |
| `CLAUDE.md` | §2.4 |
| `.github/pull_request_template.md:10` | §2.5 |
| `.maestro/p20-version-y-licencias.yaml:32` | El `assertVisible` del texto de arriba de Licencias pasa al texto nuevo; se añade abrir «Clavero» y ver la GPL |
| `scripts/check-etiqueta-licencia.sh` y `.github/workflows/build-apk.yml` | Nuevo script y su paso (RB-3) |
| `app/src/test/java/app/seguridad/nucleo/NucleoFuenteTest.kt` | Solo el comentario de `blake3SinHexadecimalDeBlake3`: la razón pasa a «GPL-2.0 sin *or later* no es compatible con GPL-3.0-only; habría que elegir la MIT y atribuirla» (RP-20) |
| Tests | §2.6 |
| `docs/superpowers/specs/2026-12-08-clavero-3.0-nucleo-rust-design.md` | Una nota de corrección fechada donde habla de la licencia (O-2 del inicio), que remite al dictamen y a la adenda. El resto del documento no se reescribe |

**No entran en L-1:** `docs/privacidad.html`, `docs/ficha-google-play.md`, `docs/PUBLICAR.md`, nada de `gh-pages`, las cabeceras de los archivos (son L-2) y el enlace al código por versión (RP-18).

### 2.2 `NOTICE`: cabecera y términos de la §7

En inglés, como el resto del archivo. `[fecha]` es el día de L-1 (RB-2) y `[hash]`, los 40 caracteres de P (RB-3). Antes de escribir las versiones, comprobar en las *releases* de GitHub cuáles se publicaron como «Seguridad» y cuáles como «Clavero» (O-10 de la adenda).

```
Clavero (formerly Seguridad)
Copyright (C) 2026 Egt17baa

Clavero is free software: you can redistribute it and/or modify it under the
terms of the GNU General Public License as published by the Free Software
Foundation, version 3 of the License only (SPDX: GPL-3.0-only).

Clavero is distributed in the hope that it will be useful, but WITHOUT ANY
WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR
A PARTICULAR PURPOSE. See sections 15 to 17 of the GNU General Public License.

You should have received a copy of the GNU General Public License along with
Clavero (the file LICENSE, also shown in the app under Ajustes > Acerca de >
Licencias). If not, see <https://www.gnu.org/licenses/gpl-3.0.html>.

Source code: https://github.com/Egt17baa/Seguridad. The Corresponding Source of
each app release vX.Y.Z is its tag and the source archive attached to it.

Everything published in this repository before [fecha], on any branch, that
is not marked with another licence, including every commit up to and
including commit [hash] (tag apache-2.0-final) and the releases
Seguridad 1.0.2 to 1.2.2 and Clavero 1.3.0 to 2.1.3, is available under the
Apache License, Version 2.0. The text of the Apache License 2.0, which also
applies to the Apache-licensed components listed below, is in
LICENSES/Apache-2.0.txt.

Additional terms (GNU GPL version 3, section 7)
-----------------------------------------------
These terms supplement the GNU GPL version 3 for the material written for
Clavero by its copyright holder, as allowed by section 7 of that License:

(b) Every copy and every modified version must preserve, in this NOTICE file
    and in the app's Appropriate Legal Notices, the copyright notice, these
    additional terms, and the third-party notices and data source
    attributions that apply to the material it contains. Notices may be
    added.
(c) The origin of the material must not be misrepresented: a modified version
    must be marked in a reasonable way as different from the original and must
    not be presented as Clavero as released by Egt17baa.
(d) The names "Egt17baa" and "Clavero" may not be used for publicity purposes
    to promote or endorse a modified version without prior written permission.
(e) No rights are granted under trademark law to use the name "Clavero" or
    its logos.
```

El bloque de la §7 tiene que ser el de EgtKorin (`NOTICE:35-51` en `093ad8b`) cambiando solo «EgtKorin» por «Clavero»: se comprueba con `diff` antes del commit y el resultado va en el informe (R-1 de la adenda).

### 2.3 Textos de la app

**`LicensesScreen.kt`, el texto de arriba** (sustituye a «Clavero solo usa componentes de código abierto con licencia libre y gratuita.»):

> «Clavero es software libre con la Licencia Pública General de GNU, versión 3 (GPL-3.0-only), y se ofrece sin ninguna garantía, en la medida en que lo permita la ley aplicable (secciones 15 y 16 de la licencia). Aquí están su aviso legal (NOTICE), el texto completo de la licencia y las licencias y avisos del código y de los datos de terceros que usa.»

**Debajo, una línea** (RP-18; el enlace a la etiqueta de la versión llega en la parte 7):

> «Código fuente: https://github.com/Egt17baa/Seguridad»

**Una tarjeta para el aviso legal**, antes de la lista, que despliega `notice.txt` como texto plano:
- título: «Aviso legal de Clavero (NOTICE)»;
- botones: «Ver el aviso legal» y «Ocultar el aviso legal».

Estos tres textos son nuevos y provisionales, para el Abogado.

**La primera entrada de la lista:**
- nombre: «Clavero»;
- licencia: «GPL-3.0-only»;
- URL: `https://github.com/Egt17baa/Seguridad`;
- *asset*: `gpl-3.0.txt`;
- nota: «© 2026 Egt17baa. Términos adicionales de la sección 7 en NOTICE. Las versiones hasta la 2.1.3 se publicaron con la licencia Apache-2.0.»

La lectura de los dos *assets* nuevos, como la de los demás: texto plano, nunca un enlace que se abra solo ni nada interpretado.

**`SettingsScreen.kt:829`** pasa a:

> «La app es gratuita, sin anuncios ni compras, y es software libre: © 2026 Egt17baa, licencia GNU GPL v3 (GPL-3.0-only), sin ninguna garantía. Usa componentes de código abierto con sus propias licencias.»

### 2.4 `CLAUDE.md`

**La viñeta «Solo dependencias gratuitas y de licencia permisiva…» (línea 224) se sustituye por:**

> **Licencia de la app y de sus dependencias** (dictamen `sdd-3.0/abogado-3.0-gplv3.md` y su adenda, 19-12-2026, que sustituyen a O-2 del inicio de la 3.0 en lo que dice de la licencia de la app). Clavero se publica con licencia **GPL-3.0-only** desde el *commit* del cambio, con los términos adicionales de la sección 7 que están en `NOTICE`, los mismos que EgtKorin salvo el nombre; lo publicado antes, hasta la etiqueta `apache-2.0-final` (las versiones hasta la 2.1.3 incluidas), está disponible con Apache-2.0. Las dependencias tienen que ser gratuitas y compatibles con la GPL-3.0-only y, **por defecto, permisivas**: Apache-2.0 (también WITH LLVM-exception), MIT, BSD-2-Clause, BSD-3-Clause e ISC; para datos, CC BY y Unicode-3.0. Una dependencia *copyleft* compatible (LGPL-2.1, LGPL-3.0, GPL-2.0-or-later, GPL-3.0, MPL-2.0 sin «Incompatible With Secondary Licenses») entra solo con dictamen del Abogado Digital y decisión del dueño. Nunca entran: lo propietario o de pago, GPL-2.0-only, AGPL, SSPL, CDDL, EPL o EUPL sin licencia secundaria compatible, ODbL, OFL o CC BY-SA en código, cláusulas NC o ND, ni licencias con condiciones añadidas. En la `.so`, solo crates de crates.io, ningún crate de red y las licencias de `nucleo/deny.toml` (RA-1), donde la GPL-3.0-only solo se permite, por nombre, al crate propio; cada crate que entra se atribuye en el mismo PR (`NOTICE`, `app/src/main/assets/licenses/` y Licencias; O-4 del inicio). Cada archivo propio de código o de configuración empieza con `SPDX-License-Identifier: GPL-3.0-only` y `Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.`, idénticas a las de EgtKorin, y la CI lo comprueba (`scripts/check-cabeceras.sh`); las excepciones tienen nombre en ese script (los archivos de Gradle, lo de terceros, el registro de `docs/` y el oráculo, que es el código de la `v2.1.2` tal como se publicó). La etiqueta `apache-2.0-final` no se borra ni se mueve (`scripts/check-etiqueta-licencia.sh`). **Nunca se copia código**, tests ni archivos de prueba de otras apps ni de otros importadores, aunque su licencia lo permita.

**Y, a continuación, una viñeta nueva (P-4):**

> **Traer archivos de EgtKorin** (dueño, 19-12-2026; las dos apps son GPL-3.0-only y del mismo titular). Un archivo propio de EgtKorin puede entrar en Clavero con su cabecera tal cual, que es la misma. Condiciones: el commit dice de qué commit de EgtKorin sale; lo que el archivo traiga de terceros se atribuye en el mismo PR (`NOTICE`, `assets/licenses/` y Licencias); no entran sus archivos de datos propios (Apache-2.0) ni sus listas de terceros sin dictamen del Abogado; no entra nada que rompa la regla de primitivas ni las del puente (códigos y no frases, `RegisterNatives`), y pasa por las revisiones de siempre. EgtKorin no se toca desde este repositorio: lo que haya que cambiar allí se le pregunta al dueño.

**Además:** en «Estado actual», una línea con la decisión, el commit de L-1 y la etiqueta. En el punto 5 de «Skills: siempre juntas», que Google Play es opcional desde la 3.0. Estas dos las escribe el controlador.

### 2.5 `README.md` y la plantilla de PR

- **`README.md:7`** (O-10 del dictamen, con la §7):
  > «**Licencia: [GPL-3.0-only](LICENSE)** (Licencia Pública General de GNU, versión 3 únicamente). Se permite usar, estudiar, modificar y redistribuir el código según esa licencia, sin ninguna garantía (secciones 15 a 17). Los términos adicionales de su sección 7 y los avisos de terceros están en [NOTICE](NOTICE). El código fuente de cada versión publicada es el de su etiqueta `vX.Y.Z` y el archivo de fuentes adjunto a su *release*. Las versiones hasta la 2.1.3 (hasta la etiqueta `apache-2.0-final`) se publicaron con la licencia Apache-2.0 y siguen disponibles con ella. Las dependencias conservan sus propias licencias. Copyright (C) 2026 Egt17baa.»
- **`README.md:9`** (R-2 de la adenda, con el resto de O-10):
  > «**Nombre.** La GPL no da derechos sobre el nombre «Clavero» ni sobre sus logos (término (e) de `NOTICE`), que incluyen el icono de la app, el actual y los anteriores. Los archivos del icono se publican con la GPL-3.0-only, pero su dibujo identifica a Clavero. Las letras «C» y «L» del icono son contornos de Liberation Serif Bold (SIL Open Font License 1.1); la app no incluye la fuente. Si publicas una versión modificada, márcala como distinta y usa otro nombre y otro icono, y mejor también otro identificador de paquete, para que nadie la confunda con esta.»
- **Después de «Nombre», dos líneas nuevas** (O-12 y R-3):
  > «Por ahora no se aceptan contribuciones externas (*pull requests* de terceros).»

  > «La mayor parte del código de Clavero se escribe con ayuda de un asistente de IA, por encargo y bajo la dirección del titular, Egt17baa, que decide qué se publica.»
- **`README.md:192-194`** («Licencias»), provisional para el Abogado:
  > «Las dependencias tienen que ser gratuitas y, por defecto, de licencia permisiva. […] Apache-2.0, MIT, BSD-2-Clause, BSD-3-Clause, ISC y CC BY. Clavero se publica con GPL-3.0-only. Una dependencia *copyleft* compatible con ella (LGPL-2.1, LGPL-3.0, GPL-2.0-or-later, GPL-3.0 o MPL-2.0 sin «Incompatible With Secondary Licenses») solo entra con dictamen del Abogado Digital y decisión del dueño. Nunca se permiten GPL-2.0-only, AGPL, SSPL ni licencias propietarias o con condiciones añadidas.»

  En el paso 2 de esa lista, «Si es copyleft o propietaria, no la añadas: cambia de biblioteca» pasa a «Si no está en esa lista, no la añadas: cambia de biblioteca, o pide el dictamen que exige la regla de licencias».
- **`README.md:204`** (O-10):
  > «…Clavero no copia ni adapta código, tests ni archivos de prueba de esas apps ni de otros importadores, aunque sus licencias lo permitan: los lectores se escriben desde la documentación pública de cada formato.»

  Se quita «que no son compatibles con la Apache-2.0 de Clavero».
- **`README.md:211`**, una frase más: el crate propio, `clavero_nucleo`, es GPL-3.0-only y entra por una excepción con su nombre; la GPL no está en la lista de las dependencias. La línea 212 no cambia.
- **En esa misma sección, una línea sobre el oráculo** (RP-17, provisional para el Abogado):
  > «Los archivos de `app/src/test/java/app/seguridad/oraculo/` son el código de la `v2.1.2` tal como se publicó: solo se usan en los tests, no se cambian y no llevan cabecera.»
- **`.github/pull_request_template.md:10`**:
  > «Las dependencias nuevas son gratuitas, compatibles con la GPL-3.0-only y permisivas (Apache-2.0, MIT, BSD, ISC; CC BY o Unicode-3.0 para datos), o tienen el dictamen del Abogado Digital (O-8 de la GPLv3). Los archivos nuevos llevan la cabecera SPDX.»

### 2.6 Tests de L-1 y lo que leeré

**Tests nuevos o cambiados** (primero se ven fallar):
1. `LICENSE` tiene la suma de §2.1 y `gpl-3.0.txt` es idéntico; `notice.txt` es idéntico a `NOTICE`; `LICENSES/Apache-2.0.txt` tiene la suma de RB-8.
2. `NOTICE` empieza por la cabecera de §2.2, contiene el bloque de la §7 entero, lleva un hash de 40 hexadecimales junto a «tag apache-2.0-final» y una fecha `AAAA-MM-DD`, y conserva «It includes third-party components» y el bloque `--- crates ---`.
3. `nucleo/Cargo.toml` dice `GPL-3.0-only`; en `deny.toml`, la GPL **no** está en `allow` y la excepción nombra solo a `clavero_nucleo`.
4. Los textos de §2.3, fijados; ninguna cadena de `app/src/main/java` dice ya que la licencia de la app es Apache-2.0.
5. `FinalLegalReviewTest.kt:195`: el párrafo «Nombre» nuevo. Los demás textos del README de §2.5, fijados.
6. `CrateLicensesTest` sigue pasando sin tocar su lista de licencias permitidas (`:38`): la GPL no es una licencia de crates.
7. `check-etiqueta-licencia.sh`: se prueba que falla con un hash que no es el de la etiqueta.

**Comprobaciones antes de avisarme:** la suite de la app y `jvm-check` (nunca a la vez), `cargo fmt --check`, `clippy`, `cargo test --locked`, `cargo deny --locked check`, `:app:checkCrateLicenses`, `:app:checkAssets` y `:app:checkLicense`.

**Lo que leeré en el diff de L-1:**
- que no toca ningún archivo fuera de la tabla de §2.1;
- `LICENSE` y los *assets*, por sus sumas;
- `NOTICE`, palabra por palabra contra §2.2, y el `diff` del bloque de la §7 con el de EgtKorin;
- que `[hash]` es `git rev-parse HEAD^` y que ese commit está en `origin`;
- que no queda ninguna frase que diga que la app es Apache-2.0, salvo las que hablan de las versiones anteriores, de las dependencias, de la ficha y de la política;
- que no hay `Signed-off-by`, ni nombres de modelo, ni datos del dueño.

## 3. Brief de L-2: «3.0, parte 1: las cabeceras de licencia y su comprobación»

**La cabecera**, idéntica a la de EgtKorin, en el comentario de cada lenguaje:

| Archivos | Forma |
|---|---|
| `.kt`, `.kts`, `.rs`, `.java` | `// SPDX-License-Identifier: GPL-3.0-only` y, debajo, `// Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.`, en las líneas 1 y 2 |
| `.py`, `.sh`, `.yml`, `.yaml`, `.toml`, `.properties`, `.pro` | Las mismas dos líneas con `# `. Si hay `#!`, después de él |
| `.xml` | Después de `<?xml …?>`: `<!-- SPDX-License-Identifier: GPL-3.0-only -->` y `<!-- Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE. -->`, cada una en su línea |

**Alcance:** de los 697 archivos seguidos por git con esas extensiones, unos 540 la llevan.

**Excepciones con nombre**, escritas en el script con su motivo:
- `app/src/test/java/app/seguridad/oraculo/**` (149 archivos): el código de la `v2.1.2` tal cual; `OraculoTest.elOraculoNoCambia` fija sus sumas (RP-17);
- `gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.properties`: de Gradle;
- `gradle/verification-metadata.xml` y `jvm-check/gradle/verification-metadata.xml`: generados;
- `docs/**`: registro; no se toca (ahí están los cinco `.java` de `docs/superpowers/handoff/sdd-1.3.1/f3-evidence/`);
- `.claude/**`: herramientas del proceso, no parte de la app. Si llevan cabecera lo dice el Abogado en la revisión final;
- lo que no tiene esas extensiones no se mira: los *assets* de terceros, los datos de prueba, `Cargo.lock`.

Un archivo exceptuado que traiga una línea `SPDX-License-Identifier` con otra licencia se deja como está; uno no exceptuado con otra licencia falla.

**`scripts/check-cabeceras.sh`** (RB-9): recorre `git ls-files`, mira las tres primeras líneas, falla con la lista de los que no cumplen y lleva su propia cabecera. Un paso en `jvm-check` (o en `build`) lo corre, y otro prueba que detecta un archivo sin cabecera, como se hace con los marcadores de `comprobar-so.sh`.

**Cuidados:**
- las cabeceras se ponen con un script de un solo uso que no se guarda en el repositorio, y el diff se repasa por muestreo de cada tipo;
- ningún archivo cambia en otra cosa que esas dos líneas (`git diff --stat`: dos inserciones por archivo);
- `oraculo.sha256` no cambia;
- después: la suite de la app, `jvm-check`, el núcleo entero, `assembleDebug`, `lintDebug`, `check-manifest.sh` y los flujos de Maestro que se puedan pasar (`SourceTextsTest`, `NucleoFuenteTest`, `AppNameTest` y `PublishedFilesNameNoModelTest` leen el código fuente);
- la CI a mano, en verde y apuntada (R-B). El paso de la etiqueta estará en verde solo si la etiqueta ya está en `origin` (RB-3).

## 4. El orden, las etiquetas y lo que hace el dueño

### 4.1 Orden de la 1.7 bis

1. Se cierra la ronda de la 1.7 y se sube todo lo anterior a L-1, este brief incluido. Esa punta es **P**. La rama se congela.
2. El implementador hace L-1 en local, encima de P.
3. Yo leo L-1 (RB-4). Si pido cambios, se enmienda L-1, nunca P.
4. El dueño crea y sube la etiqueta en P (§4.2). El controlador la comprueba.
5. Se sube L-1. Se hace L-2, se sube y se lanza la CI a mano.
6. El controlador apunta en el registro el hash de L-1, el de P y la etiqueta. Sigue la 1.7 ter.

### 4.2 Lo que hace el dueño, desde su ordenador

**La etiqueta `apache-2.0-final`** (el controlador sustituye `<P>` por el hash completo). Es anotada, así que guarda públicamente el nombre y el correo de quien la crea: tienen que ser el seudónimo y la dirección `noreply` de GitHub.

```bash
git fetch origin
git -c user.name=Egt17baa -c user.email=<su dirección noreply de GitHub> \
  tag -a apache-2.0-final <P> -m "Clavero: último commit publicado con Apache-2.0"
git push origin apache-2.0-final
```

**Las tres ramas antiguas**, cuando quiera, mejor antes de fusionar el PR de la parte 1. Antes, las tres comprobaciones de O-9 de la adenda; las puntas ya están en `progress.md`.

```bash
git push origin --delete claude/seguridad-1.0.0 claude/seguridad-1.0.1 claude/seguridad-1.1.0
```

**La fusión del PR de la parte 1**, al final de la parte 1: con commit de fusión, la declaración que ya aprobó en la descripción y, en el mensaje de la fusión, su línea `Signed-off-by: Egt17baa`.

### 4.3 El día del PR de la parte 1

1. Un commit, «la fecha del cambio de licencia»: la fecha de `NOTICE` pasa a la de ese día (RB-2). La CI, en verde, con el paso de la etiqueta.
2. El dueño fusiona (§4.2).
3. Nada más: ni la política ni la web cambian ese día (RB-5, RB-6).

## 5. La web y el manual: el paso 7.W, después de publicar

Va en el plan de la parte 7, como su último paso. No en la parte P, que solo prepara el flujo de publicación.

**Cuándo:** el mismo día en que se publica la *release* `v3.0.0`, justo después.

**Cómo:** en un **PR aparte a `gh-pages`**, desde una rama de trabajo de la web que salga de `gh-pages` (no tiene historia común con `main`). Esta sesión no puede hacerlo: solo puede subir a su propia rama. Hace falta una **sesión abierta sobre `gh-pages`**, que la abre el dueño (o el controlador, si su herramienta le deja crear una sesión hija con esa base). Esa sesión recibe un brief propio, que se escribe con el plan de la parte 7.

**Qué lleva ese PR:**
- O-4 de la adenda: `LICENSE` y `NOTICE` de la rama y las cabeceras en sus archivos fuente;
- O-5: el pie, la línea de la fuente del manual, el colofón, `check-textos.mjs` y el README de la rama;
- O-6, opción B (dueño): el vídeo, su póster y sus subtítulos quedan fuera de la GPL;
- O-7: `index.html:72`;
- O-8: la frase de lo anterior, con la fecha de ese día y el hash de la punta anterior;
- R-4: la comprobación de cabeceras de la web;
- la copia de `docs/privacidad.html` de `main`, idéntica (RB-6);
- el manual puesto al día para la 3.0 y su PDF regenerado, con `fuente.sha256` (hace falta Playwright y Chromium en esa sesión; si no los hay, lo dice y el PDF lo regenera quien pueda).

**Qué hace el dueño ese día**, en este orden:
1. publica la *release* `v3.0.0`;
2. crea y sube la etiqueta anotada `web-apache-2.0-final` en la punta de `gh-pages` de ese momento (hoy es `8346672…`; el controlador le da el hash del día, que tiene que ser el mismo que cita el `NOTICE` de la web), con las mismas órdenes de §4.2. El registro dice que la crea el controlador: vale si su sesión puede subir etiquetas; si no, el dueño;
3. fusiona el PR de la web;
4. comprueba lo publicado (el paso d del plan de la web).

Entre que se prepara ese PR y se fusiona, no entra nada más en `gh-pages`, o el hash deja de valer.

**Para el plan** (lo apunta el controlador): en la lista de la parte 7 de `director-1.7-y-plan.md` (§E.3) se añade «7.W, la web después de publicar» y se quita de la parte 7 la copia de la política «el día de la fusión», que pasa a 7.W.

## Revisión experto-seguridad-cripto

- **Nada de la 1.7 bis toca código que cifre, formatos ni secretos.** L-1 cambia textos, licencias y configuración; L-2 añade dos líneas de comentario por archivo.
- **La excepción de `deny.toml` es por nombre:** un crate GPL de terceros sigue fallando, y la lista de primitivas aprobadas no cambia. Probado sobre una copia con cargo-deny 0.22.3.
- **El oráculo no se toca** (RP-17): `OraculoTest.elOraculoNoCambia` sigue fijando que es el Kotlin de la `v2.1.2`. Es lo que da valor a los diferenciales de la 1.8.
- **La regla de `blake3` se queda** (RP-20): solo cambia la razón de su comentario.
- **Privacidad del dueño:** una etiqueta anotada publica el nombre y el correo de quien la crea. Las órdenes de §4.2 fijan el seudónimo y la dirección `noreply`. Ningún agente escribe el `Signed-off-by`.
- **Los *assets* nuevos** (`gpl-3.0.txt`, `notice.txt`) se muestran como texto plano; `checkAssets` los cubre porque salen de `app/src/main/assets`.
- **Sin comprobar aquí:** la suite sobre `86dd35a` y la CI; L-1 no existe todavía.

## Revisión Ingeniero Móvil Senior

- **`SettingsScreen.kt:829`** dice hoy «licencia Apache-2.0» y `LicensesScreen.kt` no nombra la licencia de la app: los dos cambian en L-1, con `LICENSE`, para que ninguna compilación del árbol diga otra cosa que el árbol.
- **Maestro:** `.maestro/p20-version-y-licencias.yaml:32` afirma el texto viejo de Licencias; se cambia en el mismo commit.
- **El enlace al código por versión** sigue fuera hasta la parte 7 (`versionName` es 2.1.3, `app/build.gradle.kts:38`).
- **Cabeceras en XML:** después de `<?xml …?>`; se repasan `AndroidManifest.xml`, los once de `res/` y `check-manifest.sh` con el APK.
- **La CI:** dos scripts y dos pasos nuevos en un trabajo obligatorio. Un `schedule` no hace falta. El paso de la etiqueta necesita red a `origin`, que el trabajo ya tiene por el `checkout`.
- **La web** no se toca desde esta rama: `gh-pages` no comparte historia con `main` y sus comprobaciones (`check-textos`) comparan su política con la de `origin/main`. Por eso la política no cambia en `main` antes del paso 7.W.

## Revisión Doctor Rust PhD

- **`nucleo/Cargo.toml:5`** pasa a `GPL-3.0-only`; `publish = false` no cambia.
- **`nucleo/deny.toml`:** la excepción va dentro de `[licenses]`; `allow`, `exclude-dev`, los *targets*, los *bans* y los orígenes no se tocan. `unmaintained` y `unsound` son de la 1.7 ter, no de este commit.
- **`licencias-crates.sh`:** solo el comentario de la línea 12. Su salida tiene que seguir siendo igual al bloque `--- crates ---`: el crate propio no sale en esa lista.
- **Cabeceras en Rust:** dos líneas `//` antes de los `//!` del módulo; `cargo fmt --check` y `clippy` después de L-2. `Cargo.lock` no lleva cabecera.
- **No hay `unsafe` nuevo ni cambia ninguna dependencia:** `Cargo.lock` no se mueve en ninguno de los dos commits.

## Textos para el Abogado Digital (revisión final)

1. `NOTICE`: la cabecera con el hash y la fecha rellenos, la frase de O-10 con las versiones comprobadas y el bloque de la §7.
2. Licencias: el texto de arriba, la línea «Código fuente», la tarjeta del aviso legal con sus dos botones (nuevos) y la entrada «Clavero» con su nota.
3. `SettingsScreen.kt:829`.
4. El README: la línea 7, «Nombre», las dos líneas nuevas (contribuciones y asistente de IA), «Licencias» (provisional), la línea 204 y la del oráculo (provisional).
5. `CLAUDE.md`: la regla de licencias y la de traer archivos de EgtKorin.
6. La plantilla de PR.
7. La cabecera de los archivos y la lista de excepciones, con dos preguntas: qué licencia se declara para el oráculo y si `.claude/**` lleva cabecera.
8. El mensaje de la etiqueta `apache-2.0-final`.
9. RB-2: si la fecha de `NOTICE` se pasa al día de la fusión, como dice la adenda, o se queda en la de L-1.
10. Para el inicio de la parte 7: RB-6 (la política cambia con la 3.0 y su copia a la web va después de publicar, no el día de la fusión), R-20 y el brief del paso 7.W con todos los textos de O-4 a O-8 de la adenda.
