# Abogado Digital: la parte 2, al principio

**Veredicto: visto bueno, con cambios.** Las licencias son compatibles y basta mi puerta: no hace falta decisión del dueño sobre ellas. Hay tres correcciones de fondo al plan:

1. En la `.so` entran **17 crates nuevos, no 15**. Faltan `num-traits` y `rand_core`.
2. A `curve25519-dalek` le falta un aviso, el de **The Go Authors**, que no está en su `LICENSE`.
3. El `README.md:111` deja de ser cierto en la 2.12, no en la parte 7.

**Para el director:**
- **DD-1:** la opción (b) no cabe en la regla de primitivas de hoy (punto 6).
- **«Del dueño: ninguna. Nada de esta parte cambia lo que ve»** no es exacto: DD-1 y el NFC pueden cambiar el resultado de una verificación (O-5).

## 1. Los crates

Resolví las dependencias de la 2.1 sobre una copia de `HEAD` y pasé `licencias-crates.sh` con las tres ABI. `cargo deny --locked check` da todo en verde sin tocar `deny.toml`.

**O-1. Son 17.** `num-traits` 0.2.19 entra por `module-lattice` ← `ml-kem`, y `rand_core` 0.10.1 por `crypto-common`, en las tres ABI. Ya estaban en `Cargo.lock` por `proptest`, y por eso no aparecen como añadidos. Hay que corregir la §4 del plan y DA-1. Además, `README.md:227` los da como «solo de los tests»: se quitan de esa lista en el commit de la 2.1.

| Crates | Licencia que se usa | Decisión |
|---|---|---|
| `ed25519`, `kem`, `ml-kem` 0.3.7, `module-lattice`, `shake`, `signature`, `turboshake`, `x-wing`, `hpke`, `num-traits`, `rand_core` | Apache-2.0 (también MIT) | Sí. Ninguno trae `NOTICE` |
| `tinyvec` 1.13.3 | Apache-2.0 (también MIT y Zlib) | Sí |
| `subtle`, `curve25519-dalek`, `ed25519-dalek`, `x25519-dalek` | BSD-3-Clause | Sí, con O-2 |
| `unicode-normalization` 0.1.26 | Apache-2.0 **y** Unicode-3.0 | Sí, con O-3 |
| Macros `zeroize_derive` y `curve25519-dalek-derive` | Apache-2.0 (también MIT) | Sí. Solo compilan; no van en la lista de la `.so` |

- Todas están en la lista de `CLAUDE.md`. La Apache-2.0 es compatible con la GPLv3, y la BSD-3-Clause y la Unicode-3.0 solo piden conservar avisos y no usar nombres para promocionar (compatibilidad, de memoria; textos de las licencias, leídos).
- `fiat-crypto` está en `Cargo.lock` y no se enlaza: no se atribuye.
- `ml-kem` 0.3.8 lleva la misma licencia: DD-2 no depende de mí.
- Si se activa la *feature* `lizard` de `curve25519-dalek`, vuelve a mí, porque trae código MIT de otro titular (Bas Westerbaan). Hoy está apagada.

## 2. Los avisos

**O-2. Cuatro archivos BSD, y el de `curve25519-dalek` con dos avisos** (cláusula 2 de la BSD-3-Clause). Cada uno lleva una línea de cabecera y su `LICENSE` sin cambios:

> BSD 3-Clause License: `<crate> <versión>`, a crate of the Rust core of Clavero (libclavero_nucleo.so), used under this licence.

En `bsd-3-clause-curve25519-dalek.txt`, después de su `LICENSE`, va este bloque:

> Portions of curve25519-dalek were originally derived from Adam Langley's Go ed25519 implementation, found at https://github.com/agl/ed25519/, under the following licence:

Le sigue, sin cambios, el texto que empieza por «Copyright (c) 2012 The Go Authors. All rights reserved.», copiado de `ACKNOWLEDGEMENTS.md` del crate. Su `LICENSE` no lo trae. El código derivado es `src/backend/serial/u32/field.rs:15` (32 bits, armv7) y `serial/curve_models.rs:106`.

**O-3. Unicode, en su propio archivo.** `unicode-3.0-normalization.txt` es el `LICENSE-UNICODE` sin cambios; dice «1991-2023» y los años no se corrigen. Su cabecera:

> Unicode License v3: data tables of unicode-normalization 0.1.26, a crate of the Rust core of Clavero (libclavero_nucleo.so).

**O-4. `NOTICE` y Licencias, en el commit de la 2.1.** `assets/licenses/notice.txt` cambia igual que `NOTICE`.

*`NOTICE`*
- El bloque «--- crates ---» gana las 17 líneas que da el script.
- El script deja `unicode-normalization` como «(MIT OR Apache-2.0) AND Unicode-3.0», sin elegir. La elección se apunta en el texto:

> unicode-normalization is used under Apache-2.0, and its data tables under Unicode-3.0 (unicode-3.0-normalization.txt). subtle, curve25519-dalek, ed25519-dalek and x25519-dalek are under BSD-3-Clause, each with its own notice (bsd-3-clause-*.txt); the one of curve25519-dalek includes the notice of The Go Authors.

*`LicensesScreen.kt:50`*
- Se añaden a la lista: `ed25519`, `hpke`, `kem`, `ml-kem`, `module-lattice`, `num-traits`, `rand_core`, `shake`, `signature`, `tinyvec`, `turboshake` y `x-wing`.
- La primera frase de la nota pasa a ser:

> Cifrados, derivación de claves, resúmenes y piezas de la clave pública del núcleo de Clavero (AES-GCM, ChaCha20-Poly1305, Serpent, Camellia, Argon2id, scrypt, PBKDF2, HKDF, HMAC, SHA-1, SHA-2, SHA-3, BLAKE2, BLAKE3, HPKE, ML-KEM y X-Wing).

El resto de la nota sigue siendo cierto.

*Entradas nuevas (título → nota)*
- «subtle (crate de Rust del núcleo)» → «Copyright (c) 2016-2017 Isis Agora Lovecruft, Henry de Valence. Copyright (c) 2016-2024 Isis Agora Lovecruft. All rights reserved.»
- «curve25519-dalek (crate de Rust del núcleo)» → «Copyright (c) 2016-2021 isis agora lovecruft. Copyright (c) 2016-2021 Henry de Valence. Copyright (c) 2025-2026 The Beneficial AI Foundation. Partes derivadas de la implementación de Ed25519 en Go: Copyright (c) 2012 The Go Authors. All rights reserved.»
- «ed25519-dalek (crate de Rust del núcleo)» → «Copyright (c) 2017-2019 isis agora lovecruft. All rights reserved.»
- «x25519-dalek (crate de Rust del núcleo)» → «Copyright (c) 2017-2021 isis agora lovecruft. Copyright (c) 2019-2021 DebugSteven. All rights reserved.»
- «unicode-normalization (crate de Rust del núcleo y sus tablas de Unicode)», con «Apache-2.0 y Unicode-3.0» → «Normalización de texto. El código se ofrece también con la licencia MIT; Clavero usa la Apache-2.0. Las tablas de datos van con la Unicode-3.0: Copyright © 1991-2023 Unicode, Inc.»

Las cuatro primeras son «BSD-3-Clause», cada una con su archivo. En la quinta, la pantalla enlaza `unicode-3.0-normalization.txt`; el texto de la Apache-2.0 ya está en las otras entradas.

**R-1.** `CrateLicensesTest` comprueba que el archivo de `curve25519-dalek` contiene «The Go Authors», para que una actualización no lo pierda. El barrido de cabeceras mira el código, no `ACKNOWLEDGEMENTS.md`, así que por sí solo no lo habría encontrado. En adelante se mira también ese archivo.

**Barrido de cabeceras.** Hecho sobre `src/` de los crates nuevos, salvo `num-traits` y `rand_core`, en los que solo busqué «copyright», «adapted» y «derived from». El único aviso ajeno que exige atribución es el de Go. «Portions Copyright 2017 Brian Smith» (`scalar.rs:6`) y «Copyright (c) 2019 Oleg Andreev» (`pippenger.rs:4`) remiten al `LICENSE` del propio crate: no hace falta otro aviso. Esos archivos se pueden apuntar en `avisos-revisados.txt`.

## 3. `libfuzzer-sys`

**Aceptado, sin decisión del dueño.** No se enlaza en la app ni se distribuye. Es el criterio que ya se siguió con JUnit (EPL-2.0). El `README` del crate dice que la carpeta `libfuzzer` es NCSA; en cambio, las cabeceras de sus fuentes dicen «Apache-2.0 WITH LLVM-exception». Las dos son permisivas.

Condiciones:
- Va solo en `nucleo/fuzz/`, con su propio `Cargo.lock`.
- La NCSA **no** se añade a `nucleo/deny.toml`.
- El binario de *fuzzing* no se sube como artefacto.
- Los archivos propios de esa carpeta llevan la cabecera SPDX.
- Se añade `libfuzzer-sys` a la frase de `README.md:227` sobre lo que solo se usa al probar.

## 4. Bouncy Castle

**Aprobada la nota de DA-5, en el commit de la 2.12 y no antes:**

> Operaciones criptográficas que aún no hace el núcleo en Rust; entre ellas, leer exportaciones cifradas de otras apps, el «Laboratorio de hashes» y «Repartir un secreto».

Es cierta con los `import` que el plan deja. Su línea de `NOTICE` y `bouncycastle.txt` siguen hasta que salga del APK.

**R-2.** `FinalLegalReviewTest` comprueba también que en `crypto/pk` no queda ningún `import org.bouncycastle`. Se puede añadir a la nota: «También lee los nombres de los certificados en la conexión para comprobar filtraciones.» (`net/DistrustedCertificates.kt`).

## 5. La regla de primitivas y X-Wing

**Entran en la lista aprobada:** `CLAUDE.md` nombra dalek y `hpke`, y `ml-kem` y `x-wing` son de RustCrypto. No hay que cambiar la regla. El plan B de S1 y S2 (componer X-Wing y HPKE desde su especificación) también cabe, por DC-3.

**X-Wing no es un estándar todavía** (consultado hoy en el Datatracker):

| Borrador | Vía | Estado |
|---|---|---|
| `draft-ietf-hpke-pq-05` (define el KEM `0x647a`) | Grupo de trabajo del IETF, «Standards Track» | Borrador; caduca el 7-1-2027 |
| `draft-connolly-cfrg-xwing-kem-11` | Envío independiente, «Informational» | Borrador; caduca el 27-3-2027 |

- «En proceso de estandarización» (`docs/ficha-google-play.md:39` y `:97`, `README.md:58`) **es cierto y se queda**, junto con «diseñado para resistir también a ordenadores cuánticos futuros» y «las firmas, no».
- Siguen prohibidos «estándar» aplicado a X-Wing y «a prueba de cuánticos». Tampoco se dice «certificado», «FIPS» ni «validado», aunque ML-KEM venga de FIPS 203.

**O-5. `README.md:111`, en la 2.12.** «Usan solo primitivas estándar de Bouncy Castle: …» será falso. Esto adelanta lo que dejé para la parte 7 en `abogado-3.0-inicio.md:64`. La frase final pasa a ser:

> Usan Ed25519 (RFC 8032), HPKE (RFC 9180), HKDF-SHA256 y ChaCha20-Poly1305 y, como intercambio de claves, X-Wing, publicado como borrador (`draft-ietf-hpke-pq`) y todavía no como estándar. Hasta la 2.1.x las hacía Bouncy Castle; desde la 3.0, los crates de RustCrypto, dalek y `hpke` del núcleo en Rust. Los formatos no cambian. Dos casos raros se comprueban de otra manera: una firma o una tarjeta fabricada a propósito con puntos especiales de la curva, que Clavero nunca crea, puede dejar de darse por válida; y un texto con caracteres más nuevos que el Unicode del móvil que lo firmó con la 2.1.x puede no verificarse.

Las dos últimas frases van también en las notas de la 3.0. El motivo es la regla de veracidad: ese párrafo promete que los formatos «se leerán siempre».

**R-3.** El *spike* usa la versión 04 del borrador y la vigente es la 05. Conviene comprobar que el vector A.5 no ha cambiado y apuntar la versión en `spike-dc3.md`.

## 6. DD-1: firmas fabricadas

**Apoyo la (a).** Ninguna norma obliga a aceptar esas firmas. La RFC 8032 §5.1.7 (leída) dice que comprobar sin cofactor es «sufficient, but not required». Basta con lo de O-5: ni aviso en la app ni aviso previo.

**La (b) no cabe en la regla de hoy.** `CLAUDE.md` solo deja escribir desde su especificación los esquemas que *no* tienen un crate aprobado, y Ed25519 lo tiene. Elegirla pediría cambiar la regla, con decisión del dueño y otro dictamen.

**R-4.** «La firma no es válida: el texto ha cambiado o no es de quien dice» (`Signatures.kt:60`, y `:62` para archivos) puede ser inexacto en los dos casos de O-5. En esta parte los errores no cambian, así que propongo decidirlo en la 6:

> La firma no es válida: el texto ha cambiado, no es de quien dice o no se puede comprobar en esta versión

## 7. Textos y política

- El plan no prevé más textos: los códigos 9 a 28 siguen dando los de hoy.
- **La política no cambia, ni su fecha.** No hay datos, red ni permisos nuevos.
- Bien la regla del plan de no decir en público que algo se borra de la memoria. «Sin auditoría independiente» se queda.
- **R-5.** Los vectores del borrador y los diferenciales con Bouncy Castle (R-4 del diseño) son pruebas propias: no se presentan como revisión de terceros.

## 8. Exportación

**No cambia nada de lo dicho.** Los algoritmos son los que la app usa desde la 1.2.0; cambia la biblioteca, que también es pública. El análisis de `docs/PUBLICAR.md:100` sigue valiendo (normas, citadas de memoria). Francia no se reabre.

**R-6.** En esa línea, «solo con algoritmos estándar y publicados» incluye a X-Wing. Más exacto:

> solo con algoritmos publicados: estándar (AES, ChaCha20-Poly1305, Twofish, Serpent, Camellia, Argon2id y, desde la 1.2.0, Ed25519, HPKE y HKDF) y el KEM híbrido X-Wing, publicado como borrador en el IETF

La frase «esta app usa únicamente primitivas estándar publicadas» pasa a «esta app usa únicamente criptografía publicada».

## Respuestas a DA-1 a DA-5

| | Respuesta |
|---|---|
| DA-1 | Sí, y son 17 (O-1) |
| DA-2 | Sí, cuatro archivos; el de `curve25519-dalek`, con el aviso de Go (O-2) |
| DA-3 | Sí (O-3) |
| DA-4 | Sí, con las condiciones del punto 3 |
| DA-5 | Sí, tal cual, en la 2.12 |

**Vuelve a mí** en la 2.1, con la lista de lo que haya entrado de verdad, y en la 2.15, con los textos.

## Qué he comprobado

- **En la fuente:** el campo `license` de los 17 crates y las dos macros. He leído enteros los `LICENSE` de los cuatro BSD y el de Unicode; de los de Apache y MIT, solo las cabeceras y los avisos de copyright. También los *imports* de Bouncy Castle de los cinco archivos que el plan deja, el estado de los dos borradores, la RFC 8032 y el paquete `libfuzzer-sys` 0.4.13.
- **De memoria:** las normas de exportación y la compatibilidad de las licencias con la GPLv3.
- **Sin comprobar:** no he compilado para Android ni repetido las 222 firmas de DD-1.

**Un descuido mío, ya corregido:** por un `cd` fallido, cuatro descargas (`hpq.html`, `xw.html`, `lf.crate` y `lf/`) estuvieron unos minutos sin seguimiento en la raíz de `/home/user/Seguridad`. Las he movido a `/tmp/claude-0/s/660241588741/scratchpad/ab2/dl`. No toqué ningún archivo del repositorio ni hice commits. Si alguien hizo `git add -A` hacia las 14:32 UTC, conviene mirar que no entraran. Los cambios sin confirmar de `WorkflowHardeningTest.kt` y `scripts/emulador/emulador.py` no son míos.
