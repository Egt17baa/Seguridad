# Clavero 3.0, parte 1: la puerta de licencias del Abogado Digital (O-4, tarea 1.1)

- **Fecha de referencia:** 8-12-2026.
- **Estado:** pendiente. Esto es la lista y la petición; la revisión la hace el Abogado Digital **antes de fusionar la parte 1**, como la puerta de la parte 0 (`abogado-parte-0-licencias.md`, O-4). Sus cambios se aplican siempre que `experto-seguridad-cripto` y el Ingeniero Móvil Senior no vean un problema técnico.
- **Objeto:** la lista cerrada de lo que entra de nuevo en `libclavero_nucleo.so` con la tarea 1.1 de la parte 1 (los crates de las primitivas) y su atribución.
- **Skills que se le piden:** `despacho-digital` y `propiedad-intelectual-ia` (licencias libres y compatibilidad con la Apache-2.0 de la app).

## 1. Qué cambia

- `nucleo/Cargo.toml`: 16 dependencias directas nuevas (`aes-gcm`, `chacha20poly1305`, `twofish`, `serpent`, `camellia`, `argon2`, `scrypt`, `pbkdf2`, `hkdf`, `hmac`, `sha1`, `sha2`, `sha3`, `blake2`, `blake3` y `subtle`), todas de crates.io. Son las primitivas estándar de RustCrypto (más `blake3` y `subtle`); el código del núcleo solo las compone, no escribe ninguna (regla de primitivas de `CLAUDE.md`).
- `nucleo/Cargo.lock`: los 76 paquetes que quedan (los de la tabla, más los de compilación, las macros y los opcionales apagados de abajo).
- `nucleo/deny.toml`: **sin cambios**. Las licencias que entran ya están en su lista (Apache-2.0, MIT, BSD-3-Clause); `cargo deny --locked check` da `advisories ok, bans ok, licenses ok, sources ok` y `cargo audit` no da ningún aviso.
- `NOTICE` (bloque «--- crates ---»), `app/src/main/assets/licenses/bsd-3-clause-subtle.txt` (nuevo), `LicensesScreen.kt` (dos entradas nuevas) y el párrafo del núcleo del `README.md`.
- `scripts/nucleo/licencias-crates.sh` mira ahora las **tres** ABI y las une (antes, solo aarch64), con `cargo tree`; `scripts/nucleo/comprobar-blake3.sh` (nuevo) y un paso de la CI comprueban que `blake3` no mete código en C.

## 2. La lista cerrada

Sale de `bash scripts/nucleo/licencias-crates.sh` (`cargo tree -e normal --no-dedupe --target <abi>` de cada ABI, unidos, sin las macros procedurales ni lo que solo ellas usan, que son de compilación). Total: **53 crates** (11 de la parte 0 y 42 nuevos). Ninguno tiene una licencia fuera de la lista de `deny.toml`.

| Crate | Versión | Licencia declarada | Elegida | ABI (A aarch64, R armv7, X x86_64) | |
|---|---|---|---|---|---|
| `aead` | 0.6.1 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `aes` | 0.9.4 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `aes-gcm` | 0.11.1 | Apache-2.0 OR MIT | Apache-2.0 | ARX | nuevo |
| `argon2` | 0.6.0 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `arrayvec` | 0.7.9 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `base64ct` | 1.8.3 | Apache-2.0 OR MIT | Apache-2.0 | ARX | nuevo |
| `blake2` | 0.11.0 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `blake3` | 1.8.9 | CC0-1.0 OR Apache-2.0 OR Apache-2.0 WITH LLVM-exception | Apache-2.0 | ARX | nuevo |
| `block-buffer` | 0.12.2 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `bytes` | 1.12.2 | MIT | MIT | ARX | parte 0 |
| `camellia` | 0.2.1 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `cfg-if` | 1.0.5 | MIT OR Apache-2.0 | Apache-2.0 | ARX | parte 0 |
| `chacha20` | 0.10.2 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `chacha20poly1305` | 0.11.0 | Apache-2.0 OR MIT | Apache-2.0 | ARX | nuevo |
| `cipher` | 0.5.2 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `cmov` | 0.5.4 | Apache-2.0 OR MIT | Apache-2.0 | ARX | nuevo |
| `combine` | 4.6.10 | MIT | MIT | ARX | parte 0 |
| `constant_time_eq` | 0.6.2 | CC0-1.0 OR MIT-0 OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `cpubits` | 0.1.1 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `cpufeatures` | 0.3.1 | MIT OR Apache-2.0 | Apache-2.0 | AX | nuevo |
| `crypto-common` | 0.2.2 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `ctr` | 0.10.1 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `ctutils` | 0.4.9 | Apache-2.0 OR MIT | Apache-2.0 | ARX | nuevo |
| `digest` | 0.11.3 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `ghash` | 0.6.0 | Apache-2.0 OR MIT | Apache-2.0 | ARX | nuevo |
| `hkdf` | 0.13.0 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `hmac` | 0.13.0 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `hybrid-array` | 0.4.15 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `inout` | 0.2.6 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `jni` | 0.22.4 | MIT OR Apache-2.0 | Apache-2.0 | ARX | parte 0 |
| `jni-sys` | 0.4.1 | MIT OR Apache-2.0 | Apache-2.0 | ARX | parte 0 |
| `keccak` | 0.2.2 | Apache-2.0 OR MIT | Apache-2.0 | ARX | nuevo |
| `libc` | 0.2.191 | MIT OR Apache-2.0 | Apache-2.0 | A | nuevo |
| `log` | 0.4.35 | MIT OR Apache-2.0 | Apache-2.0 | ARX | parte 0 |
| `memchr` | 2.8.4 | Unlicense OR MIT | MIT | ARX | parte 0 |
| `pbkdf2` | 0.13.0 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `poly1305` | 0.9.1 | Apache-2.0 OR MIT | Apache-2.0 | ARX | nuevo |
| `polyval` | 0.7.3 | Apache-2.0 OR MIT | Apache-2.0 | ARX | nuevo |
| `salsa20` | 0.11.0 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `scrypt` | 0.12.0 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `serpent` | 0.6.0 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `sha1` | 0.11.0 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `sha2` | 0.11.3 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `sha3` | 0.12.0 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `simd_cesu8` | 1.2.1 | Apache-2.0 OR MIT | Apache-2.0 | ARX | parte 0 |
| `simdutf8` | 0.1.5 | MIT OR Apache-2.0 | Apache-2.0 | ARX | parte 0 |
| `sponge-cursor` | 0.1.0 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `subtle` | 2.6.1 | BSD-3-Clause | BSD-3-Clause | ARX | nuevo |
| `thiserror` | 2.0.21 | MIT OR Apache-2.0 | Apache-2.0 | ARX | parte 0 |
| `twofish` | 0.8.0 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `typenum` | 1.20.1 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `universal-hash` | 0.6.1 | MIT OR Apache-2.0 | Apache-2.0 | ARX | nuevo |
| `zeroize` | 1.9.2 | Apache-2.0 OR MIT | Apache-2.0 | ARX | parte 0 |

- La unión importa: `cpufeatures` entra en aarch64 y x86_64 (no en armv7) y `libc` solo en aarch64 (es la `libc` de crates.io 0.2.191, aparte de la de la biblioteca estándar, 0.2.185, que ya estaba atribuida en la parte 0).
- `password-hash` y `phc` están en `Cargo.lock` pero **no se compilan** (la característica `password-hash` de `argon2`, `scrypt` y `pbkdf2` está apagada): `cargo tree` no los muestra y un `cargo check --target` de las tres ABI no los compila. No se atribuyen. (`cargo metadata` sí los lista como dependencia opcional; por eso el script ya no lo usa para el grafo.)
- `syn` (dos versiones, 2 y 3), `proc-macro2`, `quote`, `unicode-ident`, `jni-macros`, `jni-sys-macros` y `thiserror-impl` son de las macros de `jni` y `thiserror`: no van en la `.so`. `cc`, `find-msvc-tools`, `shlex`, `rustversion`, `semver`, `rustc_version` y `walkdir`/`same_file` son de compilación (`blake3`, `libc` y otros); tampoco.
- **Ningún crate trae un archivo `NOTICE`**, `AUTHORS` ni `COPYRIGHT` (buscado en el código de los 53).

## 3. Las licencias y las que se eligen

- Todos los crates nuevos ofrecen **Apache-2.0** (la de la app) salvo `subtle`, que es solo **BSD-3-Clause**. Los de RustCrypto son «MIT OR Apache-2.0» o «Apache-2.0 OR MIT»: se elige la Apache-2.0, como en la parte 0 (sin aviso de copyright que reproducir; la Apache-2.0 no lo exige sin un `NOTICE`, que no hay).
- **`blake3`** declara «CC0-1.0 OR Apache-2.0 OR Apache-2.0 WITH LLVM-exception»: se elige **Apache-2.0** (RA-3 del plan). Lleva `build.rs` con `cc` como dependencia de compilación; con `pure` no compila ni enlaza código en C (ver §4).
- **`constant_time_eq`** (que usa `blake3`) declara «CC0-1.0 OR MIT-0 OR Apache-2.0»: se elige **Apache-2.0**. Ni CC0-1.0 ni MIT-0 están en la lista de `deny.toml`, y no hacen falta: `cargo deny` acepta la expresión por la Apache-2.0.
- **`subtle` 2.6.1, BSD-3-Clause.** Es la única licencia nueva en la `.so` frente a la parte 0. La tercera condición (sin usar el nombre de los titulares para promocionar) y la segunda (reproducir el aviso en la documentación de la forma binaria) se cumplen con `assets/licenses/bsd-3-clause-subtle.txt` (copyright de Isis Agora Lovecruft y Henry de Valence, copiado de `subtle-2.6.1/LICENSE`) y su entrada en Licencias. BSD-3-Clause ya estaba en la lista que aprobó el dictamen inicial (O-2).
- **`memchr`** (MIT por el *Unlicense OR MIT*), `bytes` y `combine` (MIT): sus avisos siguen en `mit-rust.txt`, sin cambios.
- Los crates de la parte 0 (`cfg-if`, `jni`, `jni-sys`, `log`, `simd_cesu8`, `simdutf8`, `thiserror`, `zeroize`) no cambian de versión ni de licencia (las de la tabla marcadas «parte 0»).

## 4. Lo comprobado hoy

- `cargo check`, `cargo check --locked`, `cargo build --locked` y `cargo test --locked`, con Rust 1.97.0; en `cargo tree -e normal -d` solo sale `syn` (macros), con una sola versión de `cipher` (0.5) y de `digest` (0.11).
- `cargo deny --locked check`: `advisories ok, bans ok, licenses ok, sources ok`. `cargo audit` (0.23.0): sin avisos.
- Compilación de la `.so` de release de las tres ABI con el NDK 29.0.14206865 y `comprobar-so.sh` en verde en las tres (16 KB, sin marcadores de prueba, sin logcat, solo `JNI_OnLoad`).
- **`blake3` sin código en C:** la salida de su *build script* en las tres ABI no tiene ninguna línea `rustc-link-lib` ni `rustc-link-search` ni ningún `rustc-cfg` que acabe en `_ffi`.
- `:app:checkCrateLicenses` y `CrateLicensesTest`: fallaban antes de la atribución (nombrando los 42 crates sin atribuir) y pasan después.

## 5. Lo que se pide al Abogado

1. Confirmar la elección de licencia de cada crate de la tabla (en particular `blake3`, `constant_time_eq` y `subtle`).
2. Confirmar que `bsd-3-clause-subtle.txt` y su entrada de Licencias cumplen la BSD-3-Clause para `subtle`, y que para los crates elegidos con Apache-2.0 no hace falta más aviso que el texto de la licencia que ya lleva la app.
3. Confirmar que no atribuir `password-hash` y `phc` (en `Cargo.lock`, no compilados) es correcto.
4. Revisar los textos nuevos de `NOTICE`, de `LicensesScreen.kt` y del README (lista abajo).
5. Decir si hace falta otra ronda en tareas posteriores de la parte 1 (por ejemplo, si una tarea 1.x añade otro crate o una característica que active una dependencia opcional).

## Dictamen del Abogado Digital

Pendiente del Abogado Digital.

## Textos para el Abogado Digital (revisión final)

1. `NOTICE`: el párrafo «these crates from crates.io…» y el bloque «--- crates ---».
2. `app/src/main/assets/licenses/bsd-3-clause-subtle.txt`.
3. `LicensesScreen.kt`: las entradas «Crates de Rust del núcleo para las primitivas criptográficas…» y «subtle…».
4. `README.md`, «Licencias»: el párrafo del núcleo (lista por ABI, avisos MIT y BSD, y la frase de las primitivas de RustCrypto).
