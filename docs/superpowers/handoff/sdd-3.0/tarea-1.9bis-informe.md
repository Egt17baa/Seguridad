# Clavero 3.0, parte 1, tarea 1.9 bis: Twofish con tablas (informe del implementador)

22-12-2026, rama `ccr-ad702c64-hbv0n0`. Encargo: `director-1.9-cascada.md` §4 a §6 y `abogado-1.9bis-twofish.md` (O-1 a O-8, R-2 a R-4). No se ha subido nada ni se ha abierto nada en RustCrypto.

## Resultado

| 100 MB, x86_64 | Antes | Después | Veces la `v2.1.2` |
|---|---|---|---|
| Cascada, cifrar / abrir | 52,2 / 53,7 s | **1,99 / 1,93 s** | 0,58 / 0,64 (antes, 15,3 / 15,2) |
| Twofish-256, cifrar / abrir | 53,6 / 54,5 s | **0,77 / 0,73 s** | 0,50 / 0,56 (antes, 42,1 / 41,5) |

- **O1 y O2 se cumplen en x86_64.** Falta `medidas-arm64` en la CI. O3 es del móvil. Las cifras completas, en `medidas-parte-1.md`, «Tras la 1.9 bis».
- **Ningún byte esperado ha cambiado** y ninguna regla general se ha relajado.

## Para el director: una lectura de la parada 3

La parada 3 dice que el parche solo toca el `struct`, `key_schedule`, `g_func` y `Drop`. **El parche tiene además una línea en `new_from_slice`** (`t: [[0u32; 256]; 4],`, `src/lib.rs:216`): es la construcción del `struct`, y sin ella el campo `t` que pide el §6.2 no compila. No he parado porque el encargo no se puede cumplir sin esa línea; si la lectura no vale, dígase. Lo demás del parche es la cabecera de O-3 y la función privada `g_byte`, que el §6.2 pide.

## Los commits

| Hash | Qué |
|---|---|
| `26de6fff` | La copia, el parche, la comprobación, la CI, los tests, las licencias y las reglas |
| `0394a225` | Las medidas y R-14 en el diseño |

## Qué se ha hecho

- **La copia** (`nucleo/terceros/twofish-tablas/`, once archivos con el parche) y sus textos, literales del dictamen. `g_byte` es el cuerpo de `g_func` para un byte; `key_schedule` llena `t` al final, también con 128 y 192 bits.
- **La dependencia** se llama `twofish_tablas` en `Cargo.toml`, con `package`, `path` y `version`. Así `twofish` es siempre el crate publicado, `=0.8.0`, solo en `[dev-dependencies]`. `Cargo.lock` gana una entrada, `twofish-tablas`, y ningún crate del registro.
- **`scripts/nucleo/comprobar-twofish.sh`:** parte del `.crate`, con la suma de `Cargo.lock`, aplica el parche y exige la copia byte a byte. Exige también los once archivos con modo `100644`, que no haya nada más en el disco, y que las dependencias y las *features* de `Cargo.toml` sean las publicadas. Con `--tests` corre los tests del crate.
- **La CI** (trabajo `nucleo`, un paso nuevo antes de `cargo deny`): la comprobación, y catorce cambios que tiene que rechazar, cada uno por su motivo. El paso se ha ejecutado aquí tal cual.
- **Licencias:** O-1 a O-8 y R-2 a R-4 aplicados. `deny.toml` solo gana un comentario.
- **Diseño:** la fila de `twofish` de la §10 y R-14 reescrito (R14-7), con su límite con nombre.

## Los tests

| | Resultado |
|---|---|
| **T1**, los seis del crate, sobre la copia, con y sin `zeroize` | Pasan. Los corre el script con las versiones del `Cargo.lock` del propio crate, para que `hex-literal` y `blobby` no entren en el del núcleo |
| **T2**, `nucleo/tests/twofish.rs` | 12 000 casos al azar con claves de 16, 24 y 32 bytes, al cifrar y al descifrar; claves límite (ceros, FF, cada bit) y longitudes admitidas |
| **T3** | Todo lo que había, sin tocar un valor esperado; más `twofish_borra_sus_tablas_al_soltarse`, con su control |
| **T4**, cruzar `x[1]` y `x[2]` en `g_func` | Fallan T1 (los tres encadenados), T2 (los dos diferenciales) y T3 (`ecb_vectores_oficiales`, `vectores_largos` y dos de la autoprueba) |

- **En T4 no fallan** los tres tests de valores intermedios del crate: solo miran las subclaves y la clave S, no `g`. Tampoco `cascada_capas_independientes`, que compara la Cascada con sus propias capas.
- **Rojo:** el test del borrado falló con la copia sin tocar («tiene las tablas») y con las tablas puestas sin borrarlas en `Drop` (4 080 bytes sin borrar). T2 no puede salir en rojo con la copia sin tocar, porque es el mismo crate; su rojo es T4.

## Las comprobaciones

| Qué | Resultado |
|---|---|
| `cargo fmt --check`, `clippy` pedante | Bien. Sigue el aviso de `subtle`, pendiente de la 1.10 |
| `cargo test --locked`, dev y *release* | 72 + 7 + 3, 0 fallos en cada uno |
| Con `canario`; con `prueba-abort` | 72 + 7 + 1 + 3; 74 + 7 + 3 |
| *Backends* por software, aarch64 y armv7 con qemu | 72 + 7 + 3 en cada uno |
| `cargo deny --locked check` | `advisories`, `bans`, `licenses` y `sources` ok |
| App, la orden de `CLAUDE.md` | 3 057 tests, 0 fallos; lint, licencias y *assets* bien; `checkCrateLicenses`, 53 crates |
| `jvm-check`, después | 2 923 tests, 0 fallos |
| `check-cabeceras.sh`, `barrido-cabeceras.sh`, `comprobar-twofish.sh --tests` | Bien |
| APK de *release* con la clave de prueba | `comprobar-so.sh` en las tres ABI, `comprobar-blake3.sh` y `check-manifest.sh --release`, bien |

- Las suites de la app y de `jvm-check` corrieron antes de las medidas y de la reescritura de R-14. Después se repitieron los tests de `tools` y `NucleoFuenteTest` (640, 0 fallos), y los del núcleo tras el último comentario de `aead.rs`.
- **`cargo audit` (0.23.0) ve `twofish`:** limpio con la base de hoy y, con un aviso inventado sobre `twofish` en una copia de la base, lo encuentra. No hace falta un paso propio: ya está en la CI. `cargo deny` no lo ve (`exclude-dev`), y ninguna base conoce el nombre `twofish-tablas`; queda escrito en `dependencias-parte-1.md`.
- **Miri** no se ha corrido: no aplica (sin `unsafe` nuevo fuera de los tests).

## Desvíos

1. La línea de `new_from_slice` (arriba).
2. En `aead.rs`, además de los tres `twofish::`, cambian dos comentarios que dejaban de ser ciertos y entra el test del borrado.
3. T1 no corre en el propio directorio de la copia, sino en una copia temporal de ella: ahí `cargo` escribiría un `Cargo.lock`.
4. `nucleo/README.md` también decía «solo crates de crates.io». Se ha completado; no estaba en la lista del Abogado.
5. `nucleo/terceros` es también entrada de los tests de la app y de `jvm-check`, además de lo que pide R-3.

## Abierto

- **`medidas-arm64` en la CI** (O1 y O2 en arm64), que lanza el coordinador. El paso nuevo de la CI no se ha ejecutado en GitHub.
- **O3**, en el móvil.
- El Abogado final y las tres revisiones que pide el director.
- Al unir la rama del emulador: `Cargo.toml`, `Cargo.lock` y `build-apk.yml` cambian en sitios distintos. Después, repetir `cargo test --locked` y `checkCrateLicenses`.

## Revisión experto-seguridad-cripto

- **El algoritmo no cambia:** `sbox`, `gf_mult`, `mds_column_mult`, `h`, `rs_mult`, las rondas y `consts.rs` están intactos, y el script lo garantiza (`scripts/nucleo/comprobar-twofish.sh:76-86`). Las tablas las calcula el propio crate (`nucleo/terceros/twofish-tablas/src/lib.rs:144-153` y `:187-192`).
- **Canal lateral de caché:** las lecturas de `g_func` (`:155-161`) dependen de datos secretos, como en la `v2.1.2`. Desaparecen los saltos de `gf_mult` por bloque; quedan al preparar la clave. Es R-14, reescrito. Ningún texto dice «tiempo constante».
- **Borrado:** `Drop` pone a cero `t` (`:349`), comprobado en memoria (`nucleo/src/prim/aead.rs`, `twofish_borra_sus_tablas_al_soltarse`). Las copias que deja mover el cifrado (4 KiB) no se borran: límite con nombre en R-14.
- **Cadena de suministro:** la copia parte del `.crate` con la suma de `Cargo.lock`. Un `build.rs` sin seguimiento, un archivo de más o una dependencia nueva hacen fallar la CI.
- **Límite de la comprobación:** quien pueda cambiar a la vez la copia y el parche pasa el script. Lo que lo ve entonces son T1, T2 y la revisión del PR.

## Revisión Ingeniero Móvil Senior

- El puente, `FileCrypto.kt` y los formatos no cambian. La memoria de una llamada es la misma y las tablas son 4 KiB de pila, que caben de sobra en un hilo de Android.
- El APK crece 15,6 KB y las `.so` casi nada (de −1 056 a +1 360 B).
- Un cambio en `nucleo/terceros` vuelve a compilar la `.so` de la app y la de los tests (`gradle/nucleo.gradle.kts`, R-3).
- Las cifras son de un servidor x86_64 y de una JVM de escritorio; en el móvil hay que medir.

## Revisión Doctor Rust PhD

- Sin `unsafe` en la copia (`#![deny(unsafe_code)]`). Los índices son `u8` sobre `[u32; 256]`, así que no puede haber desbordamiento ni *panic* por índice.
- `ParBlocksSize` sigue en 1 y no se compone GCM a mano: el cifrado de bloque da unos 165 MB/s dentro de GCM con registros de 64 KiB, y ahora el cuello de botella de la Cascada es Serpent (60 %).
- Preparar la clave cuesta más (el director midió 63 µs frente a 13), una vez por registro. No se nota con registros de 64 KiB.
- `clippy` no mira la copia (no es miembro del *workspace*), y `rustfmt` la da por buena. No se ha tocado su estilo.
- Los `unsafe` del test del borrado son los que ya tenía `tras_soltar`; no hay ninguno nuevo.

## Textos para el Abogado Digital (revisión final)

- Los de O-2 a O-8, literales, con la fecha 2026-12-22. **«El algoritmo y el resultado son los mismos» se puede publicar:** T1 a T3 pasan.
- La frase nueva de `nucleo/README.md` (desvío 4) y R-14 en el diseño, que no son suyos.
- **El aviso de la Cascada** («Más lenta que las demás opciones. Con archivos grandes puede tardar bastante.»): la primera frase sigue siendo cierta (1,5 veces Camellia-256). La segunda, con unos 2 s por 100 MB en esta máquina, hay que mirarla con las cifras del móvil.
- **La frase R-2 de las notas**, sobre la lentitud al abrir, sobra en x86_64: abrir es más rápido que en la `v2.1.2`. Falta arm64.
- R-1: la línea del PR de la parte 1 sobre la licencia del parche.

## La ronda de arreglos (R14-12 a R14-15)

22-12-2026, sobre `3c18a692`. Encargo: `director-1.9bis-ronda.md`. No se han tocado el parche, los archivos de `nucleo/terceros`, `nucleo/src`, `Cargo.lock`, las reglas de `deny.toml` ni los textos literales del Abogado. **No se ha dado ninguna parada.**

| Hash | Qué |
|---|---|
| `2572126e` | El script, el flujo, `CrateLicensesTest`, los comentarios de `Cargo.toml` y `deny.toml`, el README del núcleo y `dependencias-parte-1.md` |
| `66c14dbc` | Las cifras de arm64, R-14, la fila de `twofish` del diseño y el comentario de `medidas.rs` |

### Rojo primero: qué aceptaba el script y qué hace ahora

Cada cambio, sobre una copia de `nucleo/` y con el script de antes y el de ahora:

| Cambio | Antes | Ahora, y por qué |
|---|---|---|
| `"build"` entre comillas; `[lib] path`; una tabla sangrada; `license`; `proc-macro` | Los aceptaba | Los rechaza: el manifiesto no es el fijado |
| `path` de `nucleo/Cargo.toml` hacia otra copia (vía 1) | La aceptaba | La rechaza: los crates por `path` |
| Un segundo crate por `path`, también opcional | Los aceptaba | Los rechaza: los crates por `path` |
| `.cargo/config.toml` seguido por git en `nucleo/`, en la raíz o en otro directorio; sin seguimiento en `nucleo/` o en la raíz (vía 2) | Los aceptaba | Los rechaza: configuración de cargo, en git o en el disco |
| Un `Cargo.toml` en la raíz con un *workspace* que incluye `nucleo` (vía nueva) | Lo aceptaba | Lo rechaza |
| Sin cambios | Lo aceptaba | Lo acepta |

- **Cada barrera, sola,** con una copia del script que lleva el SHA-256 rehecho. Un comentario pasa. `"build"`, `[lib] path` y `proc-macro` caen por los objetivos, y una dependencia nueva, por `secciones`. Los otros casos ya caen por una sola barrera.
- **Falla cerrado:** con un `python3` que falla, el script sale con 1.
- **`cargo metadata --no-deps` no escribe** ningún `Cargo.lock` en la copia: comprobado.
- **`CrateLicensesTest`:** en rojo con el flujo de antes, con otra `path` y con un segundo crate en `Cargo.lock`; en verde después.

### El paso de avisos (R14-13)

| Aviso inventado sobre `twofish` | `cargo deny` de siempre | El paso nuevo |
|---|---|---|
| *unsound* | ok (0) | **falla** (1) |
| *unmaintained* | ok (0) | **falla** (1) |

Con la base real (del 21-12-2026) da `advisories ok`. Si la línea de `deny.toml` cambia de forma, `grep` para el paso. Esto corrige lo que dice arriba este informe («No hace falta un paso propio»): solo era cierto para las vulnerabilidades. Una versión retirada no se ha probado.

### El límite con nombre (sustituye al de arriba)

Pasa el control quien cambie a la vez la copia y el parche, o el manifiesto y el script. Los dos se ven en el PR.

Tras el repaso (19B-10), el límite incluye también las órdenes y el entorno con que se llama a cargo (`--config`, `CARGO_HOME`). `CrateLicensesTest` comprueba que Gradle no usa `--config` y que en la CI solo lo usa `cargo deny`: visto en rojo con `--config` en `gradle/nucleo.gradle.kts`.

### Las comprobaciones

| Qué | Resultado |
|---|---|
| `cargo fmt --check` y `clippy` pedante | Bien (sigue el aviso de `subtle`, de la 1.10) |
| `cargo test --locked`, dev y *release* | 72 + 7 + 3, 0 fallos en cada uno |
| `cargo deny --locked check` y el paso nuevo | ok |
| `comprobar-twofish.sh --tests` y el paso de la CI, en local tal cual | Bien; el paso tarda unos 6 s con todo ya descargado |
| `check-cabeceras.sh`, `barrido-cabeceras.sh`, `checkCrateLicenses` | Bien |
| `tools.*` y `NucleoFuenteTest`, en la app y en `jvm-check` | 640 y 640 tests, 0 fallos |

Las suites enteras de la app y de `jvm-check` no se han corrido en local: las corre la CI.

### Desvíos

1. Entra un control que no se pedía: `nucleo/` es su propio *workspace* (`workspace_root`). Con un `Cargo.toml` en la raíz, cargo usaría el `Cargo.lock` de allí y no el que mira el script.
2. El grafo se lee con `--all-features`, para ver también un crate detrás de una *feature*.
3. En la CI, los casos corren el script de la propia copia, no el del árbol, para poder rehacer el SHA-256.
4. La `v2.1.2` de la tanda «antes» (19B-6) se conservaba en el registro de aquella medida: no se ha medido de nuevo.
5. `CrateLicensesTest` comprueba también el orden de los pasos (19B-3).

### Abierto

- El repaso del revisor y la CI entera sobre el último commit (R14-15). Los pasos cambiados no se han ejecutado en GitHub.
- O3, en el móvil.

### Revisión experto-seguridad-cripto

- El manifiesto se exige entero antes de que cargo lo lea, y la configuración de cargo se mira antes de llamar a cargo (`scripts/nucleo/comprobar-twofish.sh`). El oráculo `twofish` ya no se puede sustituir desde el árbol sin que se vea.
- El cifrado no cambia. R-14 nombra ahora los saltos de `gf_mult` al preparar la clave y las copias medidas en la pila.

### Revisión Ingeniero Móvil Senior

- El puente, los formatos y la app no cambian. En `nucleo/Cargo.toml` solo cambia un comentario.
- Las cifras de arm64 son de un servidor y se presentan así; la del móvil sigue siendo la puerta de la etiqueta.

### Revisión Doctor Rust PhD

- Los objetivos y el grafo los dice `cargo metadata`, no una lectura propia de TOML: por eso las comillas y la sangría ya no engañan. `--locked` impide que cambie `Cargo.lock`.
- Sin código de Rust nuevo; en `benches/medidas.rs` solo cambia un comentario.

### Textos para el Abogado Digital (revisión final)

- Ningún literal suyo cambia. «La CI comprueba que la copia es el crate publicado más ese parche» es ahora cierta también para el manifiesto, con el límite con nombre de arriba.
- No son suyos y cambian: la frase de `nucleo/README.md`, R-14 y la fila de `twofish` en el diseño, y `dependencias-parte-1.md`.
- La frase R-2 de las notas sobra también en arm64 (0,53 veces la `v2.1.2`). La segunda frase del aviso de la Cascada se decide con la cifra del móvil.
