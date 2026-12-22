# Abogado Digital: la copia de `twofish` con tablas (3.0, parte 1, tarea 1.9 bis, paso 0)

- **Fecha de referencia:** 22-12-2026. Rama `ccr-ad702c64-hbv0n0`, en `8e6aaf1c`.
- **Skills:** `despacho-digital` y `propiedad-intelectual-ia`.
- **Encargo:** `director-1.9-cascada.md`, §2, §4 (R14-2 a R14-4) y §6, paso 0.
- **Hechos que doy por ciertos:** un particular sin ánimo de lucro, app gratuita y repositorio público. El dueño aprobó la excepción, solo para Twofish, y dijo sobre RustCrypto: «No ofrecerlo si no tengo obligación» (22-12-2026).

## 1. Veredicto

**Se puede hacer, con O-1 a O-8. El paso 0 queda cerrado: ya puede haber código en la rama.**

| Pregunta | Respuesta |
|---|---|
| 1. ¿Hay que ofrecer el cambio a RustCrypto? | **No.** Ninguna de las tres licencias lo pide. Se cumple la decisión del dueño |
| 2. ¿Qué licencia lleva? | **MIT OR Apache-2.0 en todo el directorio, también el parche.** Clavero lo usa con la Apache-2.0 |
| 3. Reglas de `CLAUDE.md` | Un texto en cada una (O-2) |
| 4. Avisos en la copia | `src/lib.rs`, `Cargo.toml` y `CAMBIOS.md` (O-3 y O-4) |
| 5. Atribución | `NOTICE` con su asset idéntico, y una entrada propia en Licencias (O-5 y O-6) |
| 6. Cabeceras | Ocho rutas exactas, sin comodín. `comprobar-twofish.sh` sí lleva la cabecera del proyecto (O-7) |
| 7. README | La frase de la parte 7 no cambia. Dejan de ser ciertas dos frases de hoy (O-8 y O-5) |

## 2. Análisis

### 2.1 No hay obligación aguas arriba

- **MIT:** solo pide conservar el aviso y el permiso (`twofish-0.8.0/LICENSE-MIT`).
- **Apache-2.0:** el art. 4 pide la licencia, los avisos de cambio y conservar los avisos. El art. 5 regula lo que alguien envía a propósito, no obliga a enviar nada. El párrafo «Contribution» del README del crate tampoco.
- **GPL-3.0:** obliga a dar el código fuente a quien recibe el binario (art. 6), no al autor de una dependencia. Se cumple como hasta ahora: la copia, el parche y el script están en el repositorio, en la etiqueta y en el archivo de fuentes de cada versión.
- **Reglamento (UE) 2024/2847 (CRA):** su art. 13.6 pide a los fabricantes avisar de una **vulnerabilidad** de un componente a quien lo mantiene y compartir el arreglo.
  - No se aplica: el proyecto no tiene actividad comercial (`abogado-3.0-inicio.md`, §5), y esto es un cambio de velocidad.
  - Su art. 13 empieza a aplicarse el 11-12-2027. Lo sé por fuentes secundarias; el texto oficial está **por confirmar**.
- **Lo que el dueño debe saber:** no ofrecerlo no lo hace secreto. El repositorio es público y RustCrypto, o cualquiera, puede coger el cambio con su licencia. No hay que hacer nada al respecto.

### 2.2 La licencia

| Opción | Qué exige | Valoración |
|---|---|---|
| **A. MIT OR Apache-2.0 en todo** | Los dos archivos de licencia en la copia, aviso en cada archivo cambiado (Apache-2.0, art. 4.b) y el texto de la Apache-2.0 en el APK (ya está) | **Elegida** |
| B. Solo una de las dos | Lo mismo, más quitar o anular la otra en la copia | Se aparta del original sin ganar nada |
| C. GPL-3.0-only para el parche | Lo de A, más `(MIT OR Apache-2.0) AND GPL-3.0-only`, avisos de qué línea es de quién dentro de `lib.rs`, una excepción GPL nueva en `deny.toml` y otra salida en `licencias-crates.sh` | Legal (Apache-2.0, art. 4, último párrafo), pero deja un archivo con dos licencias por unas 20 líneas |

- A vale aunque no se ofrezca el cambio. Es la más simple de cumplir y de vigilar, `deny.toml` no cambia, y el dueño conserva la opción de ofrecerlo un día.
- La MIT y la Apache-2.0 son compatibles con la GPL-3.0-only. La `.so` y la app siguen siendo GPL-3.0-only en su conjunto.
- **Hay que decirlo expresamente.** `NOTICE` aplica los términos de la sección 7 al «material written for Clavero by its copyright holder», y el parche lo es. Sin una frase, quedarían la GPL y esos términos sobre él, en contra de lo que diría la copia. Lo resuelve O-5.
- **La elección de la Apache-2.0** como licencia de uso no cambia. El binario no necesita el aviso MIT, así que `mit-rust.txt` no se toca. El crate no trae `NOTICE` (art. 4.d).

### 2.3 Comprobado en una copia temporal, ya borrada

- El crate publicado: SHA-256 del `.crate`, `0218ef702a91e18ba84dd516edf8df33a9f9fb4431d6ada13e6f9502c3bcb6fc`, igual que en `nucleo/Cargo.lock`. *Commit* de origen, `c69a235c1289b8743aa66db6e6ed1bdfcf1e956d`. Ningún archivo de `src/` ni de `tests/` tiene avisos de terceros.
- Con el `Cargo.toml` de O-4, `cargo deny check bans licenses sources` da `ok` **sin tocar `deny.toml`**, siempre que la dependencia lleve `path` y `version`. Sin `version` falla por *wildcard*.
- `tests/mod.rs` dice `use twofish::Twofish`. Para copiarlo sin cambios, la copia necesita `[lib] name = "twofish"`.

## 3. Obligatorio

### O-1. La licencia de la copia y del parche

- `nucleo/terceros/twofish-tablas/` y `nucleo/terceros/twofish-tablas.patch` se publican con **MIT OR Apache-2.0**, sin los términos de la sección 7. Clavero los usa con la Apache-2.0.
- `LICENSE-APACHE` y `LICENSE-MIT` se copian byte a byte. No se les añade ninguna línea.
- **No se abre nada en RustCrypto**: ni PR, ni incidencia, ni mensaje. Sustituye a R14-4 en lo de ofrecerlo; la condición de retirada sigue (O-2).
- El parche empieza con estas líneas, antes del primer `---`. `patch` las ignora:

```
SPDX-License-Identifier: MIT OR Apache-2.0
Changes made by Egt17baa for Clavero to the crate twofish 0.8.0 of RustCrypto (https://github.com/RustCrypto/block-ciphers).
Copyright (C) 2026 Egt17baa, for the changes. The original keeps its own notices: see twofish-tablas/LICENSE-MIT and
twofish-tablas/LICENSE-APACHE. Not published, reviewed or endorsed by RustCrypto.
```

### O-2. Las dos reglas de `CLAUDE.md`

No se cambia ninguna frase de hoy (los tests fijan varias). Se añade:

**En «Solo primitivas estándar»**, al final, después de «ningún algoritmo, modo ni construcción inventados.»:

> **Única excepción, solo para Twofish** (dueño, 22-12-2026; director, R14-2; dictamen `sdd-3.0/abogado-1.9bis-twofish.md`): el núcleo usa `nucleo/terceros/twofish-tablas/`, una copia del crate `twofish` 0.8.0 de RustCrypto con un solo cambio, en `src/lib.rs`, que calcula una vez por clave lo que el original repite en cada bloque. No cambia el algoritmo ni un byte del resultado, y las tablas las calculan las funciones del propio crate. La CI comprueba que la copia es el crate publicado más ese parche (`scripts/nucleo/comprobar-twofish.sh`), y los tests la comparan con el crate publicado. No sirve de precedente: otro algoritmo, otro cambio en la copia u otra versión del crate piden de nuevo la decisión del dueño y el dictamen del Abogado. La copia se retira, y se vuelve al crate de crates.io, cuando RustCrypto publique una versión que cumpla los objetivos O1 y O2 de `director-1.9-cascada.md`. Si RustCrypto publica un arreglo de seguridad de `twofish`, la copia se actualiza o se retira antes de la siguiente versión de Clavero.

**En «Licencia de la app y de sus dependencias»**, justo después de «con la biblioteca estándar de Rust y las piezas del NDK.»:

> La única excepción a «solo crates de crates.io» es `nucleo/terceros/twofish-tablas/` (regla anterior). Ese directorio y su parche, `nucleo/terceros/twofish-tablas.patch`, también en lo que ha escrito Egt17baa, llevan la licencia del original, MIT OR Apache-2.0, sin los términos adicionales de la sección 7; Clavero los usa con la Apache-2.0. Conservan sus dos licencias y dicen qué se ha cambiado. El cambio no se ofrece a RustCrypto (dueño, 22-12-2026); ninguna licencia obliga a hacerlo.

La frase de las cabeceras ya dice «lo de terceros» y no cambia.

### O-3. El aviso de modificación de `src/lib.rs`

Apache-2.0, art. 4.b. Son las primeras líneas del archivo, antes de `//! Pure Rust implementation…`, y forman parte del parche. `AAAA-MM-DD` es el día del cambio:

```rust
// SPDX-License-Identifier: MIT OR Apache-2.0
// MODIFIED FILE: src/lib.rs of the crate twofish 0.8.0 of RustCrypto (https://github.com/RustCrypto/block-ciphers),
// changed by Egt17baa for Clavero on AAAA-MM-DD. The values of the function g are computed once per key and kept in
// tables, instead of once per block. The algorithm and its output are the same. See CAMBIOS.md.
// Changes: Copyright (C) 2026 Egt17baa, under the same licences as the original (LICENSE-MIT and LICENSE-APACHE).
// This copy is not published, reviewed or endorsed by RustCrypto.

```

- Los archivos sin cambios (`consts.rs`, `tests.rs`, `tests/mod.rs`, `README.md`, `CHANGELOG.md` y las dos licencias) no llevan nada añadido.
- Si el parche cambia después, se cambian la fecha y `CAMBIOS.md`.
- El barrido encontrará «Copyright» en este aviso. **Doy por revisado** ese archivo, solo con este texto. En `scripts/nucleo/avisos-revisados.txt` se añade `twofish-tablas-0.8.0 src/lib.rs`, y en su cabecera:

```
#  - twofish-tablas-0.8.0 src/lib.rs: the notice of Clavero's own change to the crate twofish (abogado-1.9bis-twofish.md,
#    O-3); attributed in NOTICE and in Licencias.
```

### O-4. `Cargo.toml` y `CAMBIOS.md` de la copia

**`Cargo.toml`.** También es un archivo modificado, así que lo dice. Contenido legal mínimo: las dos líneas de comentario, `license`, `publish = false` y `description`. Sin `authors`, `repository`, `documentation` ni `homepage`, porque harían pasar la copia por la de RustCrypto; el origen está en la descripción y en `CAMBIOS.md`.

```toml
# SPDX-License-Identifier: MIT OR Apache-2.0
# MODIFIED FILE: the manifest of the crate twofish 0.8.0 of RustCrypto, changed by Egt17baa for Clavero. See CAMBIOS.md.
[package]
name = "twofish-tablas"
version = "0.8.0"
edition = "2024"
rust-version = "1.85"
license = "MIT OR Apache-2.0"
publish = false
description = "Modified copy, for Clavero, of the crate twofish 0.8.0 of RustCrypto. Not published, reviewed or endorsed by RustCrypto."
readme = "README.md"

[lib]
name = "twofish"
```

Las dependencias y la *feature* `zeroize`, como en el original. `version` se queda en `0.8.0` porque dice de qué versión sale.

**`CAMBIOS.md`:**

```markdown
# Cambios de esta copia

Este directorio es una **copia modificada** del crate `twofish` 0.8.0 de RustCrypto, hecha para el núcleo de Clavero. RustCrypto no la ha publicado, revisado ni avalado.

- **Origen:** https://crates.io/crates/twofish/0.8.0, del repositorio https://github.com/RustCrypto/block-ciphers (directorio `twofish`, commit `c69a235c1289b8743aa66db6e6ed1bdfcf1e956d`).
- **SHA-256 del archivo `.crate`:** `0218ef702a91e18ba84dd516edf8df33a9f9fb4431d6ada13e6f9502c3bcb6fc`.
- **Autores del original:** Copyright (c) 2017-2024 The RustCrypto Project Developers; Copyright (c) 2017 Alexander Krotov.
- **Autor de los cambios:** Copyright (C) 2026 Egt17baa.
- **Licencia, del original y de los cambios:** MIT o Apache-2.0, a elección de quien la use (`LICENSE-MIT` y `LICENSE-APACHE`). Clavero la usa con la Apache-2.0. Los términos adicionales de la sección 7 de la GPL que lleva Clavero no se aplican a este directorio.

## Qué cambia (AAAA-MM-DD)

- `src/lib.rs`: los valores de la función `g` se calculan una vez por clave, con las funciones del propio crate, y se guardan en tablas que se borran al soltar la clave (con `zeroize`). Antes se calculaban en cada bloque. El algoritmo y el resultado son los mismos. El cambio exacto está en `../twofish-tablas.patch`.
- `Cargo.toml`: escrito de nuevo, con otro nombre de paquete y sin publicar.
- No se han copiado `benches/`, `Cargo.lock`, `Cargo.toml.orig` ni `.cargo_vcs_info.json`.
- Este archivo es nuevo. Los demás son iguales a los del original, y `scripts/nucleo/comprobar-twofish.sh` lo comprueba en la CI.

`README.md` y `CHANGELOG.md` son los del original y hablan de él, no de esta copia.

## Cuándo se retira

Cuando RustCrypto publique una versión de `twofish` igual de rápida para Clavero (objetivos O1 y O2 de `docs/superpowers/handoff/sdd-3.0/director-1.9-cascada.md`): se borran este directorio y el parche, y se vuelve al crate publicado. Si RustCrypto publica antes un arreglo de seguridad, esta copia se actualiza o se retira antes de la siguiente versión de Clavero.
```

### O-5. `NOTICE` y `assets/licenses/notice.txt`

Los dos cambian en el mismo *commit* y quedan idénticos (hoy lo son).

**a)** La viñeta «these crates from crates.io…». Hoy diría algo falso de la copia. Sus primeras líneas pasan a:

```
  - these crates, all from crates.io except twofish-tablas, each with the licence Clavero uses for it (3.0, part 1 adds
    the crates of the cryptographic primitives: the RustCrypto crates aes, aes-gcm, chacha20poly1305, serpent, camellia,
    argon2, scrypt, pbkdf2, hkdf, hmac, sha1, sha2, sha3 and blake2, twofish-tablas (see below), and blake3 and subtle,
    with what they use; blake3 is used
```

El resto de la viñeta sigue igual, desde «under Apache-2.0, chosen among…».

**b)** Después de «…(Copyright (c) 2024 HPCrypt Contributors, Apache-2.0 and MIT).» y antes de «The MIT notices…»:

```
    twofish-tablas is not from crates.io: it is a modified copy of the crate twofish 0.8.0 of RustCrypto
    (Copyright (c) 2017-2024 The RustCrypto Project Developers, Copyright (c) 2017 Alexander Krotov), in
    nucleo/terceros/twofish-tablas/. Changed by Egt17baa for Clavero (changes: Copyright (C) 2026 Egt17baa): the values
    of the function g are computed once per key instead of once per block; the algorithm and its output are the same.
    The copy, its changes and the file nucleo/terceros/twofish-tablas.patch are available under MIT OR Apache-2.0,
    without the additional terms of section 7 above; Clavero uses them under Apache-2.0. RustCrypto has not published,
    reviewed or endorsed this copy.
```

**c)** En el bloque «--- crates ---», `twofish 0.8.0 Apache-2.0` pasa a `twofish-tablas 0.8.0 Apache-2.0`, en el mismo sitio (entre `thiserror` y `typenum`). `licencias-crates.sh` ya da esa línea sin tocar su código. El `twofish` publicado, que queda en `[dev-dependencies]`, no se atribuye: no va en la `.so`.

`LICENSES/` y los demás textos de `assets/licenses/` no cambian.

### O-6. La pantalla de Licencias (`LicensesScreen.kt`)

**a)** En «Crates de Rust del núcleo para las primitivas criptográficas (RustCrypto y otros)» se quita `twofish` del nombre y «Twofish, » de los algoritmos de la nota. Lo demás sigue igual.

**b)** Una entrada nueva, justo debajo:

```kotlin
    // 3.0, part 1 (task 1.9 bis; abogado-1.9bis-twofish.md, O-6): the only component of the .so that Clavero modifies.
    Component("twofish-tablas (copia modificada del crate twofish 0.8.0 de RustCrypto)", "Apache-2.0", "https://github.com/RustCrypto/block-ciphers", "apache-2.0.txt", "Cifrado Twofish del núcleo de Clavero. Copyright (c) 2017-2024 The RustCrypto Project Developers, Copyright (c) 2017 Alexander Krotov; cambios, Copyright (C) 2026 Egt17baa. Clavero ha cambiado el original para que calcule una sola vez por clave lo que repetía en cada bloque; el algoritmo y el resultado son los mismos. RustCrypto no ha publicado, revisado ni avalado esta copia. El original y los cambios se ofrecen también con la licencia MIT; Clavero usa la Apache-2.0. La copia y sus cambios están en el código fuente de Clavero, en nucleo/terceros/."),
```

**c)** `CrateLicensesTest`: `"twofish"` pasa a `"twofish-tablas"` en la lista de crates de la `.so`. Además, un test con tres comprobaciones: `NOTICE` y Licencias nombran la copia como modificada; las dos licencias están en la copia; `src/lib.rs` conserva «MODIFIED FILE».

### O-7. Las cabeceras

**a)** En `exceptuado()` de `scripts/check-cabeceras.sh`, **ruta por ruta, sin `*`**. Sustituye a la línea «Third-party files: none today…»:

```bash
        # Third-party files, each one by name, never a directory: a new file there fails until it is classified.
        # The modified copy of the crate twofish 0.8.0 of RustCrypto and its patch: MIT OR Apache-2.0, attributed in NOTICE
        # (Abogado, abogado-1.9bis-twofish.md, O-7). scripts/nucleo/comprobar-twofish.sh checks their content and mode.
        nucleo/terceros/twofish-tablas.patch | \
        nucleo/terceros/twofish-tablas/Cargo.toml | \
        nucleo/terceros/twofish-tablas/LICENSE-APACHE | \
        nucleo/terceros/twofish-tablas/LICENSE-MIT | \
        nucleo/terceros/twofish-tablas/src/consts.rs | \
        nucleo/terceros/twofish-tablas/src/lib.rs | \
        nucleo/terceros/twofish-tablas/src/tests.rs | \
        nucleo/terceros/twofish-tablas/tests/mod.rs) return 0 ;;
        # Any other third-party file is added here by name, with its licence (and attributed).
```

- Los tres `.md` de la copia no necesitan excepción: su tipo no lleva cabecera, y `CAMBIOS.md` no pone la etiqueta SPDX.
- **No** se añaden `patch`, `license-mit` ni `license-apache` a las listas generales.
- El mensaje final del script pasa a: `(the oracle, Gradle's files, the copy of twofish and docs/)`. Se ajusta `LicenciaGplTest`, que fija el de hoy.
- Dos casos nuevos en `LicenciaGplTest`: `nucleo/terceros/twofish-tablas/src/otro.rs` sin cabecera **falla**, y `nucleo/terceros/otro.patch` **falla**.

**b)** Esa función salta la ruta antes de mirar si es un enlace simbólico. Por eso `comprobar-twofish.sh` tiene que exigir que `git ls-files -s nucleo/terceros` dé **exactamente** los once archivos (los ocho de arriba, `CAMBIOS.md`, `README.md` y `CHANGELOG.md`), todos con modo `100644`. Parte del `.crate`, con su SHA-256 comprobado contra `Cargo.lock`, y compara también las dos licencias.

**c)** `scripts/nucleo/comprobar-twofish.sh` es código propio y **lleva la cabecera del proyecto** (GPL-3.0-only) en las líneas 2 y 3. No incluye trozos del crate ni del parche.

### O-8. El README

**a)** `README.md`, «El núcleo en Rust», viñeta de `deny.toml`: «solo admite crates de crates.io» deja de ser toda la verdad. Se añade al final de esa viñeta:

> La única excepción es Twofish: el núcleo usa una copia modificada del crate `twofish` 0.8.0 de RustCrypto, en `nucleo/terceros/twofish-tablas/`, que calcula una sola vez por clave lo que el original repite en cada bloque. El algoritmo y el resultado son los mismos. La copia y sus cambios se publican con la licencia MIT o la Apache-2.0, como el original; Clavero los usa con la Apache-2.0. RustCrypto no ha publicado, revisado ni avalado la copia. `scripts/nucleo/comprobar-twofish.sh`, en la CI, comprueba que es el crate publicado más el parche `nucleo/terceros/twofish-tablas.patch`, y los tests la comparan con el crate publicado.

**b) La parte 7.** `README.md:109` habla de los formatos de la 1.2.0, que no usan Twofish. La frase de O-3 del inicio sigue siendo cierta y **no cambia**: «Usan solo primitivas estándar, de las bibliotecas de RustCrypto, dalek y `hpke`: …». Si en la parte 7 se escribe una frase general sobre **todos** los cifrados de la app, es esta:

> Los cifrados, la derivación de claves, los resúmenes y las firmas son algoritmos estándar y publicados, de las bibliotecas de RustCrypto, dalek, BLAKE3 y `hpke`; el de Twofish es una copia de la de RustCrypto modificada por Clavero para que sea más rápida, sin cambiar el algoritmo ni el resultado.

## 4. Textos que dejan de ser ciertos, y los que no

| Texto | Estado |
|---|---|
| `README.md:215`, «solo admite crates de crates.io» | Se completa (O-8) |
| `NOTICE`, «these crates from crates.io» | Se cambia (O-5) |
| Licencias, `twofish` dentro del grupo de crates | Se cambia (O-6) |
| `nucleo/src/prim/mod.rs:3`, «solo componen las de `RustCrypto`… nunca una propia» | Comentario (R-2) |
| `nucleo/Cargo.toml:23` y `nucleo/deny.toml:5` («only crates.io») | Comentario (R-2) |
| Diseño, §10 (la fila de `twofish`) y R-14 | Una nota que cite este dictamen; R14-7 ya lo prevé |
| `README.md:52` y `:109`, `docs/PUBLICAR.md:100` («solo con algoritmos estándar y publicados») | Siguen siendo ciertos |
| La política, la ficha de Play y la web (`gh-pages`) | No nombran la biblioteca; no cambian |
| La entrada de Bouncy Castle en Licencias | Sigue igual hasta la parte 7 |

**Lo que ningún texto dice de la copia:** «de RustCrypto» a secas, «optimizada por RustCrypto», «auditada» ni «de tiempo constante». «RustCrypto» se usa solo para decir el origen (Apache-2.0, art. 6).

## 5. Recomendado

- **R-1. La descripción del PR de la parte 1** lleva esta línea, que fusiona Egt17baa: «Los cambios de `nucleo/terceros/twofish-tablas/` y su parche los publico, como titular, con la licencia MIT OR Apache-2.0, sin los términos adicionales de la sección 7».
- **R-2. Los comentarios de la §4.**
  - `prim/mod.rs:3`: «Las primitivas del núcleo (3.0, parte 1): solo componen las de `RustCrypto` (DC-3), nunca una propia. Twofish es la copia de su crate con tablas (`terceros/twofish-tablas`, la única excepción).»
  - En `Cargo.toml`, junto a la dependencia, y en `deny.toml`, tras «and only crates.io»: «The only exception is terceros/twofish-tablas, a modified copy of twofish 0.8.0 (CLAUDE.md; abogado-1.9bis-twofish.md)». No se cambia ninguna regla de `deny.toml`.
- **R-3. Las tareas de Gradle.** `cargoHost`, `cargoAndroid` y `checkCrateLicenses` (`gradle/nucleo.gradle.kts`) solo miran `nucleo/src` y los manifiestos. Conviene añadir `nucleo/terceros` a sus entradas. Si no, un cambio en la copia puede dejar una `.so` o una comprobación viejas, que ya no corresponden al código publicado.
- **R-4. Los avisos de seguridad.** `cargo audit` lee todo `Cargo.lock`, y el `twofish` publicado sigue ahí por `[dev-dependencies]`. Conviene comprobarlo una vez y decirlo en `CAMBIOS.md` o en el informe, porque la condición de retirada de O-2 depende de enterarse.
- **R-5. Si un día el proyecto encuentra un fallo de seguridad en el `twofish` original,** lo recomendable es avisar en privado a RustCrypto. No es una obligación, es otra cosa que ofrecer este cambio, y lo decide el dueño.

## 6. Cuándo vuelve a mí

- Si el parche toca algo más que `src/lib.rs`, o copia código o tablas de otra implementación de Twofish. En ese caso se para.
- Si cambian la versión de origen o la licencia, o entra otro archivo en `nucleo/terceros/`.
- En la revisión final, con los textos aplicados de O-2 a O-8 y el visto bueno de los tests a «el algoritmo y el resultado son los mismos». Si T1 a T3 no pasan, esa frase no se puede publicar.

Es un borrador profesional para el proyecto y no sustituye el criterio de un abogado colegiado si llega una reclamación.
