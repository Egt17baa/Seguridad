# 3.0, parte 2, tarea 2.1: los crates de la clave pública y del NFC

22-12-2026. Encargo: plan de la parte 2, «Tarea 2.1» (con R17), R16-1, R16-3, R17-2, R17-5 y el dictamen del Abogado (O-1 a O-4 y R-1). Solo dependencias, licencias y sus tests: ningún archivo de `nucleo/src` cambia y nada usa todavía los crates.

## Lo que entra (para la puerta del Abogado)

**17 crates nuevos en la `.so`, los mismos en las tres ABI.** De 52 a 69. La lista es la salida de `scripts/nucleo/licencias-crates.sh` (`cargo tree` por ABI), y es la de O-1 sin cambios.

| Crate | Versión | Licencia que se usa | Entra por |
|---|---|---|---|
| `curve25519-dalek` | 5.1.0 | BSD-3-Clause | directa |
| `ed25519` | 3.0.0 | Apache-2.0 | `ed25519-dalek` |
| `ed25519-dalek` | 3.0.0 | BSD-3-Clause | directa |
| `hpke` | 0.15.3 | Apache-2.0 | directa |
| `kem` | 0.3.0 | Apache-2.0 | `ml-kem`, `x-wing` |
| `ml-kem` | 0.3.7, con `=` | Apache-2.0 | directa |
| `module-lattice` | 0.2.7 | Apache-2.0 | `ml-kem` |
| `num-traits` | 0.2.19 | Apache-2.0 | `module-lattice` |
| `rand_core` | 0.10.1 | Apache-2.0 | directa (R17-2) |
| `shake` | 0.1.0 | Apache-2.0 | `hpke`, `ml-kem`, `x-wing` |
| `signature` | 3.0.0 | Apache-2.0 | `ed25519-dalek` |
| `subtle` | 2.6.1 | BSD-3-Clause | dalek, `hpke` |
| `tinyvec` | 1.13.3 | Apache-2.0 | `unicode-normalization` |
| `turboshake` | 0.7.1 | Apache-2.0 | `hpke` |
| `unicode-normalization` | 0.1.26 | (MIT OR Apache-2.0) AND Unicode-3.0 | directa |
| `x-wing` | 0.1.1 | Apache-2.0 | `hpke` |
| `x25519-dalek` | 3.0.0 | BSD-3-Clause | directa |

- **Solo al compilar:** las macros `zeroize_derive` 1.5.0 (tres ABI) y `curve25519-dalek-derive` 0.1.1 (solo x86_64).
- **Solo en `Cargo.lock`:** `fiat-crypto` 0.3.0. No se enlaza y no se atribuye.
- `Cargo.lock` solo añade: 18 paquetes nuevos y ninguna línea quitada. Ningún crate de antes cambia de versión.
- **`getrandom` no está** en el grafo de la `.so` en ninguna ABI (`cargo tree -e normal -i getrandom --target …`: nada). Sigue en `Cargo.lock` por `proptest`.
- **`rand_core` entra sin funciones** (`[]` en las tres ABI): solo sus *traits*. La 0.10 ya no tiene una función opcional para el aleatorio del sistema.

## Las funciones activadas y por qué

| Crate | Activas | Por qué |
|---|---|---|
| `hpke` | `mlkem` | X-Wing, el KEM de Clavero. Arrastra `shake` |
| | `x25519` | Sin ella X-Wing no se compila. Arrastra `hkdfsha2`, que es el KDF de Clavero |
| | `chacha` | ChaCha20-Poly1305, el AEAD de Clavero |
| | `alloc` | Pedida por el plan |
| `ml-kem` | `zeroize` | Borrar las claves al soltarlas. `x-wing` activa además `hazmat` |
| `ed25519-dalek` | `fast` | Tablas precalculadas (`precomputed-tables` de `curve25519-dalek`) |
| | `zeroize` | Borrar la clave de firma |
| | `digest` | Ed25519ph, la firma de los archivos. Arrastra `signature` |
| `x25519-dalek` | `static_secrets` | El sondeo de R17-1; la pide también `x-wing` |
| | `zeroize` | Borrar los secretos |
| `curve25519-dalek` | `zeroize` | Lo mismo. **`lizard`, apagada** |
| `unicode-normalization`, `rand_core` | ninguna | |

**Que no pedimos y activan otros:** `hazmat` en `x-wing` (la pide `hpke`), `const-generics` en `subtle`, `default` y `alloc` en `tinyvec`, `ctutils` en `module-lattice`.

**En crates que ya estaban:** `crypto-common` gana `rand_core`; `hybrid-array`, `ctutils` y `extra-sizes`; `zeroize`, `zeroize_derive`. Los tests del núcleo siguen en verde.

## Avisos de seguridad (22-12-2026)

- OSV, sobre los 104 crates de `Cargo.lock`: ninguno. El control sale como debe: `curve25519-dalek` 5.0.0 da RUSTSEC-2026-0620. `ml-kem` 0.3.8, consultada aparte, tampoco tiene avisos.
- RUSTSEC, con `cargo deny` (base `e333f655`, de hoy): `advisories ok, bans ok, licenses ok, sources ok`. Con las dependencias de los tests: `advisories ok`.
- `deny.toml`: `deny-multiple-versions` para `curve25519-dalek`, `ml-kem`, `subtle` y `x-wing`. La lista de licencias no cambia.

## Los textos

- Los cinco archivos de `assets/licenses/` son la cabecera del dictamen y los bytes del crate publicado. `losTextosDeLasLicenciasSonLosDeLosCrates` los compara byte a byte con el crate que fija `Cargo.lock`. Otra versión falla hasta que se copie otra vez.
- El aviso de The Go Authors sale de `ACKNOWLEDGEMENTS.md`, con la frase de O-2 delante. Se comprueba entero y, aparte, por su nombre (R-1).
- `NOTICE`, `notice.txt` y Licencias llevan los literales de O-4.
- `avisos-revisados.txt`: 78 archivos más, los que nombra el barrido.

## Tamaño por ABI

`cargo ndk` en *release*, con el NDK 30.0.16248370 y las opciones de `cargoAndroid`:

| ABI | Antes | Con la 2.1 |
|---|---|---|
| arm64-v8a | 695 672 | 695 672 |
| armeabi-v7a | 509 312 | 509 312 |
| x86_64 | 880 760 | 880 760 |

**No crece,** porque nada usa los crates y el LTO los quita. Lo que crecerá con ellos en uso es lo que midió el *spike*, entre 262 y 337 KB (R17-5), y se mide en la 2.14.

## Pruebas

- **Rojo:** `checkCrateLicenses` falló con los 17 crates que faltaban. `CrateLicensesTest`: 3 fallos de 13 (los dos tests nuevos y el barrido).
- **Control de los textos:** con un solo dígito cambiado en `unicode-3.0-normalization.txt`, falla `losTextosDeLasLicenciasSonLosDeLosCrates`.
- **Verde:** `:app:checkCrateLicenses` (69 crates), `:app:checkLicense`, `:app:checkAssets` y 330 tests (los que tocan estos archivos y todo `app.seguridad.nucleo`, con los de la 2.2 que había en el árbol, aún sin confirmar). No se ha pasado la suite entera ni `lint`.
- `cargo fmt --check`, `clippy --all-targets --all-features -D warnings -W clippy::pedantic` y `cargo test --locked` (77, 7 y 3), en verde. El barrido y `check-cabeceras.sh`, también.

## Desvíos

1. **`README.md`, licencias del núcleo:** además de quitar `num-traits` y `rand_core` (O-1), `autocfg` pasa a la lista de los *build scripts*, porque ahora lo usa también `num-traits` y ya no lo trae solo `proptest`; y las dos macros nuevas entran en la lista de macros. Sin eso la frase sería falsa. El Abogado no lo ha visto.
2. **Las comillas de código** de «`<crate> <versión>`» en la cabecera de los BSD se han leído como la marca del hueco: el archivo dice «subtle 2.6.1», sin ellas, como la cabecera de Unicode.
3. **`cargo` avisa** de tres dependencias sin usar (`ed25519-dalek`, `hpke` y `unicode-normalization`). Es un aviso del manifiesto: no falla ni con `-D warnings`. Se va con las tareas 2.8 a 2.12 y no se ha silenciado.

## Revisión experto-seguridad-cripto

- Sin aleatorio del sistema en la `.so`: `nucleo/Cargo.toml:60` y `CrateLicensesTest.losCratesDeLaClavePublicaYDelNfc`, que exige que `getrandom` y `rand` no estén en la lista.
- `curve25519-dalek` no puede bajar a la 5.0.0: mínimo 5.1.0 (`nucleo/Cargo.toml:58`) y una sola versión (`nucleo/deny.toml:81`).
- `ml-kem`, fija en la 0.3.7 (`nucleo/Cargo.toml:55`); una subida es un cambio a mano, con su revisión.
- `hazmat` de `ml-kem` y `x-wing` queda activa por `hpke`, y en estas versiones solo cambia si `encapsulate_deterministic` sale en la documentación. Esa función es pública **siempre**, y también lo es `hpke::danger::streaming_enc`: quitar `hazmat` no protegería nada. Lo que protege es `nucleo/clippy.toml` (corregido en la ronda, M-1).
- No se ha leído el código de los crates en busca de fallos. Sigue el riesgo con nombre R-4 del plan.

## Revisión Ingeniero Móvil Senior

- Las tres ABI compilan con el NDK fijado y la `.so` no crece. Sin cambios de permisos, manifiesto ni Gradle.
- La pantalla de licencias gana cinco entradas (`LicensesScreen.kt`), con el lector de siempre; los textos nuevos caben en su tope (`LicenseTextTest`).
- Sin ejecutar en un móvil ni en el emulador.

## Revisión Doctor Rust PhD

- `default-features = false` en las siete. Las versiones resuelven sin duplicados en la `.so`; `syn` sigue dos veces, solo al compilar, como antes.
- `ml-kem = "=0.3.7"` resuelve con `x-wing` (`^0.3`) y `hpke`.
- Sin `unsafe` nuevo propio. El de `curve25519-dalek` se mira en la 2.8 (R17-4 y plan).

## Textos para el Abogado Digital (revisión final)

- La tabla de arriba es lo que entró de verdad: los 17 de O-1.
- El desvío 1, en el README.
- `curve25519-dalek` `src/constants.rs:96` dice «Table adapted from <https://cr.yp.to/ecdh.html>». Son los puntos de orden pequeño, una lista pública de números. Su barrido no lo nombra: está en `avisos-revisados.txt` sin atribución, a confirmar.

## La ronda (22-12-2026)

Tras `tarea-2.1-revision.md` (aprobada, M-1 y M-2) y `abogado-2.1-puerta.md` (visto bueno). El desvío 1 y `constants.rs:96` quedan confirmados por el Abogado.

**M-1, el aleatorio elegido.**
- `nucleo/clippy.toml` prohíbe las tres funciones. Comprobado en una copia que llama a las tres, con la orden de la CI: salen tres errores, los dos de `hpke` incluidos, cada uno con su motivo. Sin el archivo, la misma copia pasa.
- La CI lo lee sin cambiar nada: su paso «Format and clippy» corre en `nucleo/`, donde está el archivo, y con `-D warnings` el aviso es un error.
- `NucleoFuenteTest.nadieUsaElAleatorioElegidoDeLosCrates`: `nucleo/src` no nombra esas funciones ni `hpke::danger`, y no apaga el aviso, tampoco por su grupo. Hace falta porque `clippy` en linux no mira el código que solo se compila en Android.
- Corregida la frase del informe sobre `hazmat`.

**M-2, las funciones activas.**
- `scripts/nucleo/funciones-crates.sh` saca de `cargo tree` las funciones de cada crate en las tres ABI y las compara con `funciones-revisadas.txt` (70 líneas: los 69 crates y el núcleo). `checkCrateLicenses` lo ejecuta y tiene los dos archivos como entrada.
- `CrateLicensesTest.lasFuncionesActivasSonLasRevisadas` lo ejecuta sobre copias de `nucleo/`: la copia sin cambios pasa, y rechaza `lizard` en `[target."cfg(unix)".dependencies]`, `legacy_compatibility` solo en armv7 y `getrandom` en `hpke`.
- Las tres ABI dan la misma lista, salvo `cpufeatures`, que no está en armv7.
- La lista de hoy se ha generado y leído. En los crates que ya estaban, `std` sigue activo en seis (`bytes`, `combine`, `memchr`, `simd_cesu8`, `simdutf8` y `thiserror`), todos por `jni`.

**Los textos y los planes.**
- La R-1 del Abogado, en `README.md:223`, y su línea, en `avisos-revisados.txt`.
- Su O-1, en la tarea 2.12, en lugar del párrafo anterior y de la frase pendiente. Su O-2, en los pendientes de la parte 7 del plan general, con las dos condiciones.
- N-1: pasos nuevos en la 2.8 (2 ter y 2 quáter) y en la 2.11 (1 ter). La pasada con `curve25519_dalek_backend="serial"` se escribe en la CI en la 2.8, cuando haya algo que probar. Aquí no se ha tocado `build-apk.yml`.

**Pruebas.**
- Rojo: los dos tests nuevos, antes de que existieran los archivos. Control: `checkCrateLicenses` falla con una función quitada de la lista.
- Verde: `checkCrateLicenses`, `checkLicense`, `checkAssets` y 209 tests; `cargo fmt`, `clippy` con *pedantic*, `cargo test --locked` y `cargo deny`. Sin pasar la suite entera, `jvm-check`, `lint` ni la CI.

**Fuera de la lista del encargo:** `clippy.toml` entra en los archivos que declaran como entrada los tests (`app/build.gradle.kts` y `jvm-check/build.gradle.kts`, una palabra en cada uno), para que un cambio suyo los vuelva a ejecutar. La 0b.3 también toca `app/build.gradle.kts`.

**Revisión experto-seguridad-cripto:** el único camino para el aleatorio elegido queda en `ikmE`, y cerrado por dos sitios (`nucleo/clippy.toml:7-11` y el test de fuente). **Ingeniero Móvil Senior:** la `.so` no cambia, porque no cambian ni `Cargo.toml`, ni `Cargo.lock`, ni `src`. **Doctor Rust PhD:** sin `unsafe` ni dependencias nuevas. **Textos para el Abogado:** ninguno nuevo; todos son literales suyos.
