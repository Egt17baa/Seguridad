# Clavero 3.0, parte 1: la puerta de licencias del Abogado Digital (O-4, tarea 1.1)

- **Fecha de referencia:** 8-12-2026.
- **Estado:** dictaminado (8-12-2026): «se puede fusionar, con cambios» (O-1 a O-3; ver «Dictamen del Abogado Digital»). Esto es la lista y la petición; la revisión la hace el Abogado Digital **antes de fusionar la parte 1**, como la puerta de la parte 0 (`abogado-parte-0-licencias.md`, O-4). Sus cambios se aplican siempre que `experto-seguridad-cripto` y el Ingeniero Móvil Senior no vean un problema técnico.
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

- **Fecha de referencia:** 8-12-2026. Rama `ccr-ad702c64-hbv0n0`, en `25575b7`.
- **Skills:** `despacho-digital` y `propiedad-intelectual-ia`.
- **Hechos que doy por ciertos:** los de mi dictamen inicial (`abogado-3.0-inicio.md`): un particular sin ánimo de lucro, app gratuita, Apache-2.0 y sin recibir datos. Además, `main` es pública y la CI deja el APK como artefacto, así que la `.so` se distribuye desde que se fusiona (O-4 del inicial).

### 1. Veredicto

**Se puede fusionar, con cambios.** Hay que aplicar O-1 a O-3 en este mismo PR. Son tres cambios de texto, sin tocar ningún crate.

- La lista cerrada está completa y es la de `cargo`.
- Cada licencia elegida está en la lista permitida y es compatible con la Apache-2.0 de Clavero y con la distribución del binario en Google Play.
- `subtle` lleva su aviso BSD completo.
- Falta un aviso MIT que no está en ningún archivo `NOTICE` ni `LICENSE`, sino en la cabecera del código de `polyval` (O-1). También hay dos frases que no son exactas (O-2 y O-3).

### 2. Lo comprobado (con los archivos reales)

- **La lista.** `bash scripts/nucleo/licencias-crates.sh` da 53 crates. Comparados por nombre y versión con `NOTICE:47-99`, son los mismos, sin diferencias.
- **Las licencias declaradas.** He leído el `license` del `Cargo.toml` de cada uno de los 53 en `~/.cargo/registry/src/index.crates.io-1949cf8c6b5b557f/`. Coinciden con la tabla de la §2: `blake3-1.8.9`, «CC0-1.0 OR Apache-2.0 OR Apache-2.0 WITH LLVM-exception»; `constant_time_eq-0.6.2`, «CC0-1.0 OR MIT-0 OR Apache-2.0»; `subtle-2.6.1`, «BSD-3-Clause»; `memchr-2.8.4`, «Unlicense OR MIT»; `bytes` y `combine`, MIT; los demás, «MIT OR Apache-2.0» o «Apache-2.0 OR MIT».
- **Archivos `NOTICE`, `AUTHORS` o `COPYRIGHT`.** Ninguno de los 42 nuevos trae uno, ni tampoco un `LICENSE` en un subdirectorio (búsqueda con `find`). `blake3` trae `LICENSE_A2`, `LICENSE_A2LLVM` y `LICENSE_CC0`, sin `NOTICE`.
- **`subtle`.** `app/src/main/assets/licenses/bsd-3-clause-subtle.txt:3-31` es igual a `subtle-2.6.1/LICENSE`, salvo un espacio al final de la última línea. Tiene las dos líneas de copyright, las tres condiciones y la exención de garantía.
- **`password-hash` 0.6.1 y `phc` 0.6.1.** `cargo tree --locked -e normal -i` no los encuentra en ninguna ABI. Además, los dos ofrecen la Apache-2.0 y la MIT.
- **`blake3` sin C.** En `cargo tree -e features`, `blake3` solo lleva las *features* `pure` y `zeroize` (`nucleo/Cargo.toml:32`).
- **El barrido de cabeceras del código fuente** de los 42 crates nuevos (`src/`, sin `tests/` ni `benches/`), buscando licencias, copyright y código adaptado o derivado de otro. Es lo nuevo de esta puerta, porque un aviso puede estar en la cabecera de un archivo aunque el crate no traiga `NOTICE`:
  - **`polyval-0.7.3/src/field_element/mul32.rs:1-6` y `mul64.rs:1-6`:** «Adapted from BearSSL's `ghash_ctmul32.c`» (y `ghash_ctmul64.c`), «Copyright (c) 2016 Thomas Pornin». No hay ninguna frase de relicenciamiento.
    - El `LICENSE.txt` de BearSSL (bearssl.org, consultado hoy) es MIT, con ese mismo aviso.
    - `field_element.rs:24-28` elige `mul32` o `mul64` según la arquitectura, así que una de las dos entra en cada ABI. Lo usan `ghash` y, por él, `aes-gcm`.
    - **No está atribuido** en `NOTICE` ni en `assets/licenses/` (O-1).
  - **`polyval-0.7.3/src/backend/intrinsics/x86.rs:2-3` y `armv8.rs:2-3`:** «Adapted from the implementation in the Apache 2.0 + MIT-licensed HPCrypt library, Copyright (c) 2024 HPCrypt Contributors». No he podido localizar ese proyecto para ver su licencia ni si trae un `NOTICE`: **referencia por confirmar** (R-1).
  - **`blake3-1.8.9/src/hex.rs:1-3`:** adaptado de `key_to_hex` y `key_from_hex` de `wireguard-tools/src/encoding.c`. La cabecera de ese archivo (consultada hoy) dice «SPDX-License-Identifier: GPL-2.0 OR MIT» y «Copyright (C) 2015-2026 Jason A. Donenfeld».
    - Es una alternativa: con la MIT no entra nada de copyleft.
    - Son unas pocas líneas de una técnica funcional (convertir a hexadecimal sin ramas), y solo se enlazan si el núcleo convierte un `blake3::Hash` a texto hexadecimal (`lib.rs:284-310`). Hoy `nucleo/src` no usa `blake3` (R-2).
  - **`keccak-0.2.2/src/backends/aarch64_sha3.rs:39` y `:53`:** adaptado de `KeccakP-1600-ARMv8Asha3.S` de XKCP/K12. Su cabecera (consultada hoy) renuncia a los derechos con CC0 («To the extent possible under law, the implementer has waived all copyright…»). La subrutina base es de cryptogams y está «Used with permission». No exige aviso.
  - **Los demás, sin nada que añadir:**
    - **`sha2-0.11.3/src/sha256/aarch64_sha2.rs:3` y `sha512/aarch64_sha3.rs:1`** («adapted from mbedtls»): Mbed TLS ofrece la Apache-2.0; que no traiga un `NOTICE` está **por confirmar** (R-1).
    - **`chacha20-0.10.2/src/backends/neon.rs:3-4`:** Crypto++ `chacha_simd`, de dominio público, según el propio archivo.
    - **`poly1305-0.9.1/src/backend/avx2.rs:3-12`:** derivado de un artículo y «extensively rewritten».
    - **Relicenciados con permiso, según el propio archivo:** `aes-0.9.4/src/backends/fixslice/mod.rs:14` («Relicensed as Apache 2.0+MIT with permission») y `base64ct-1.8.3/src/lib.rs:70-71` («with permission from Sc00bz»).
    - **Con doble licencia Apache-2.0 + MIT, según el propio archivo:** `cpubits-0.1.1/src/lib.rs:318`, `arrayvec-0.7.9/src/char.rs:1-7` y `poly1305-0.9.1/src/backend/soft.rs:3-7`.
    - **`blake3-1.8.9/src/rust_sse2.rs:109` y `rust_sse41.rs:109`:** de `stdsimd`, del Proyecto Rust, con doble licencia Apache-2.0 + MIT. Además, estos dos son solo de x86.

### 3. Respuestas al encargo (§5)

1. **La elección de licencia de cada crate.**
   - **Todas son correctas.** En las alternativas (`OR`) basta con que una esté permitida, y la elegida se apunta (O-4.2 del inicial). Para los RustCrypto, `blake3` y `constant_time_eq` se elige la Apache-2.0, que es la licencia de la app.
   - **`blake3`.** La Apache-2.0 es la que fija RA-3 (diseño, `docs/superpowers/specs/2026-12-08-clavero-3.0-nucleo-rust-design.md:427`, y plan, `:24`). La CC0 no entra en la regla. La opción «WITH LLVM-exception» no hace falta: sin `NOTICE` en el crate, la Apache-2.0 en forma objeto solo pide acompañar el texto de la licencia (art. 4.a), que ya está.
   - **`constant_time_eq`.** La Apache-2.0 es la única de sus tres opciones que está en la lista de `deny.toml`. La MIT-0 y la CC0 no se usan, y no hace falta añadirlas.
   - **`subtle`.** Solo ofrece la BSD-3-Clause, que ya estaba aprobada (O-2 del inicial). Es compatible con la Apache-2.0 y no impone condiciones a la distribución en Google Play.
2. **`subtle` y los Apache-2.0.**
   - **`bsd-3-clause-subtle.txt` y su entrada en Licencias (`LicensesScreen.kt:43`) cumplen la cláusula 2.** El aviso, las condiciones y la exención se reproducen en la documentación que acompaña al binario: la pantalla de licencias y `assets/licenses/`.
   - **La cláusula 3 también se cumple.** Ningún texto nuevo usa los nombres de Isis Agora Lovecruft ni de Henry de Valence para avalar la app, y su mención en `:43` es la del aviso.
   - **Los crates elegidos con la Apache-2.0** no necesitan más que el texto de la licencia (`apache-2.0.txt`): no traen `NOTICE` (art. 4.d), Clavero no modifica sus archivos (art. 4.b) y no se distribuye su código fuente (art. 4.c).
   - **La excepción es `polyval`:** la Apache-2.0 del crate no quita el aviso MIT del código de BearSSL que lleva dentro (O-1).
3. **`password-hash` y `phc`.** Es correcto no atribuirlos: no se compilan ni se enlazan, y la atribución sigue a lo que se distribuye. Si una *feature* los activa, entran en `cargo tree`, y `checkCrateLicenses` falla hasta que se atribuyen. Las dos licencias están permitidas. Que lo diga el README (R-4).
4. **Los textos.** `bsd-3-clause-subtle.txt` y la entrada de `subtle` están bien. Hay que corregir dos frases que no son exactas (O-2 y O-3). En el README, `:211` está bien y `:215` está incompleto (R-4).
5. **Otra ronda.** Las tareas 1.x vuelven a mí antes de fusionar si:
   - entra un crate o una versión que no ofrece la Apache-2.0 ni la MIT;
   - el barrido de cabeceras de la §2 da un aviso nuevo de código adaptado de terceros;
   - una *feature* activa una dependencia opcional con otra licencia;
   - `blake3` deja la *feature* `pure` (entraría código en C y ensamblador);
   - o cambia `deny.toml`.

   Fuera de esos casos, basta con la puerta automática (`checkCrateLicenses` y `CrateLicensesTest`) y con el barrido de cabeceras de R-3. Los crates de la clave pública de la parte 2 (`ed25519-dalek`, `x25519-dalek`, `curve25519-dalek`, `hpke`, `x-wing` y `ml-kem`) vuelven a mí en su propia puerta, porque cada BSD-3-Clause lleva su aviso.

### 4. Cambios obligatorios (O)

**O-1. El aviso MIT de BearSSL en `polyval`.**
- **Dónde:** `app/src/main/assets/licenses/mit-rust.txt`, después de `:7`; `NOTICE:44`; `LicensesScreen.kt:44`.
- **Motivo:**
  - `polyval-0.7.3/src/field_element/mul32.rs:1-6` y `mul64.rs:1-6` son código adaptado de BearSSL, que es MIT («Copyright (c) 2016 Thomas Pornin»), sin relicenciamiento.
  - La MIT pide que el aviso y el permiso vayan «in all copies or substantial portions of the Software», también en forma binaria. Es el mismo caso que `compiler_builtins` en la parte 0 (O-1 de aquel dictamen).
  - Elegir la Apache-2.0 para el crate no quita las condiciones de la licencia del código de origen.
- **Texto para `mit-rust.txt`** (una línea nueva después de `:7`; el texto del permiso de `:9-25` sirve tal cual):

```
polyval 0.7.3 (used under Apache-2.0; also in ghash and AES-GCM), the code adapted from BearSSL's ghash_ctmul32.c and ghash_ctmul64.c: Copyright (c) 2016 Thomas Pornin <pornin@bolet.org>
```

- **`NOTICE:44`:** «The MIT notices (including the BearSSL notice for the code of polyval adapted from it) are in…».
- **`LicensesScreen.kt:44`:** en el nombre de la entrada, «…y compiler_builtins y libm de la biblioteca estándar, y el código de polyval adaptado de BearSSL».
- **El test.** La línea empieza por `polyval`, que no es un crate MIT, así que no choca con la comprobación de `CrateLicensesTest.kt:45`. Para que no se pierda al actualizar, ver R-5.

**O-2. Licencias: la frase de la MIT en la entrada de las primitivas.**
- **Dónde:** `LicensesScreen.kt:42`.
- **Motivo:** dice «Se ofrecen también con la licencia MIT» de un grupo que incluye `blake3` (no ofrece la MIT) y `constant_time_eq` (ofrece la MIT-0, que es otra licencia). La frase siguiente lo matiza, pero la primera, tal como está, no es cierta. La pantalla de licencias es la documentación con la que se cumplen las licencias, y se aplica la regla de veracidad, como en O-3 de la parte 0.
- **Texto:** «Salvo blake3 y constant_time_eq, se ofrecen también con la licencia MIT; Clavero usa la Apache-2.0. blake3 se ofrece con…» (el resto igual).

**O-3. `NOTICE`: `blake3` y `subtle` no son de RustCrypto.**
- **Dónde:** `NOTICE:39-41`.
- **Motivo:** dice «part 1 adds the RustCrypto crates of the primitives: …, blake3 and subtle». `blake3` es del proyecto BLAKE3 y `subtle` es de dalek-cryptography. Atribuirlos a otro titular en el aviso de derechos no es exacto. `README.md:211` ya los separa y vale.
- **Texto:** «part 1 adds the crates of the cryptographic primitives: the RustCrypto crates aes, aes-gcm, chacha20poly1305, twofish, serpent, camellia, argon2, scrypt, pbkdf2, hkdf, hmac, sha1, sha2, sha3 and blake2, and blake3 and subtle, with what they use; …» (el resto igual).

### 5. Recomendaciones (R)

**R-1. HPCrypt y Mbed TLS: confirmar en su fuente.**
- **Dónde:** `polyval-0.7.3/src/backend/intrinsics/x86.rs:2-3` y `armv8.rs:2-3`, y `sha2-0.11.3/src/sha256/aarch64_sha2.rs:3`.
- **Qué hacer:**
  - **Si HPCrypt es «Apache-2.0 AND MIT»** (y no una alternativa) **o trae un `NOTICE`:** su aviso va a `mit-rust.txt` o a `NOTICE`. Por prudencia, se puede añadir ya la línea «polyval 0.7.3, the backends adapted from HPCrypt: Copyright (c) 2024 HPCrypt Contributors». Cuesta una línea.
  - **Mbed TLS:** basta con confirmar que no trae un `NOTICE` que obligue por el art. 4.d.

**R-2. `blake3`: no convertir el hash a hexadecimal con sus funciones.**
- **Dónde:** `blake3-1.8.9/src/hex.rs:1-3` y `lib.rs:284-310`.
- **Qué hacer:**
  - El núcleo no debería usar `Hash::to_hex`, `Hash::from_hex` ni el `Display` de `blake3::Hash`. Que trabaje con los bytes (`as_bytes`) y use su propia codificación, si la necesita.
  - Si un día los usa, se añade a `mit-rust.txt` el aviso MIT de wireguard-tools («Copyright (C) 2015-2026 Jason A. Donenfeld»), eligiendo la MIT de su «GPL-2.0 OR MIT». Así no queda duda sobre la regla de «nada copyleft».

**R-3. El barrido de cabeceras, en la puerta de cada crate nuevo.**
- **Dónde:** `scripts/nucleo/licencias-crates.sh` o la lista de comprobaciones de la puerta (`docs/PUBLICAR.md` o `README.md:211-213`).
- **Qué hacer:**
  - A «ningún crate trae `NOTICE`» se añade la búsqueda en el código fuente de «Copyright», «Adapted from», «derived from», «ported from» y «licen», sin `tests/` ni `benches/`.
  - Cada resultado se resuelve como en la §2.
  - Es lo que encontró O-1, y la puerta de la parte 0 no lo hacía.

**R-4. El README: lo que es solo de compilación y lo que no se compila.**
- **Dónde:** `README.md:215`.
- **Qué añadir:**
  - **Las dependencias de compilación nuevas:** `cc`, `find-msvc-tools`, `shlex`, `rustversion`, `semver`, `rustc_version`, `walkdir` y `same-file`, de los *build scripts* de `blake3`, `libc` y otros.
  - **Una frase:** «`password-hash` y `phc` están en `Cargo.lock` como dependencias opcionales de `argon2`, `scrypt` y `pbkdf2`, pero su *feature* está apagada, así que no se compilan ni van en la `.so`».

**R-5. Un test para el aviso de BearSSL.**
- **Dónde:** `app/src/test/java/app/seguridad/tools/CrateLicensesTest.kt`, cerca de `:74-75`.
- **Qué añadir:** una aserción como las de `compiler_builtins` y `libm`: que `mit-rust.txt` tiene una línea `^polyval\b.*Thomas Pornin` mientras `polyval` esté en el bloque de `NOTICE`.

### 6. Ley aplicable (lo que no cambia)

- **Ámbito.** Las licencias de los crates son autorizaciones de explotación de programas de ordenador: arts. 95-104 TRLPI y la Directiva 2009/24/CE. La parte 1 no cambia la tabla normativa de mi dictamen inicial (`abogado-3.0-inicio.md`, §5, `:202-216`).
- **Compatibilidad.** Apache-2.0, MIT y BSD-3-Clause son compatibles con la Apache-2.0 de Clavero. Ninguna añade condiciones al canal de distribución ni choca con las condiciones de Google Play: no hay copyleft ni cláusulas contra las restricciones técnicas, y la publicación fuera de Francia, Rusia y Bielorrusia no afecta a ninguna licencia.
- **Doble uso** (Reglamento (UE) 2021/821). Los algoritmos de la parte 1 (AES-GCM, ChaCha20-Poly1305, Twofish, Serpent, Camellia, las KDF y los resúmenes) son los mismos que la app ya lleva con Bouncy Castle, en código fuente público. La situación no cambia, y la referencia sigue **por confirmar**, como en el dictamen inicial.
- **Marcas.** «RustCrypto», «BLAKE3» y «Rust» se usan solo de forma descriptiva para identificar los componentes (R-2 y O-2.3 del inicial).
- **Límite.** Es un borrador profesional para el proyecto y no sustituye el criterio de un abogado colegiado si llega una reclamación. Las licencias de BearSSL, wireguard-tools y XKCP/K12 las he leído hoy en su fuente. Las de HPCrypt y Mbed TLS quedan **por confirmar** (R-1).

## Aplicado (8-12-2026, ronda de cambios de la tarea 1.1)

- **O-1:** `mit-rust.txt` lleva ahora la línea de BearSSL (Copyright (c) 2016 Thomas Pornin) para `polyval`; `NOTICE` y `LicensesScreen.kt` la nombran.
- **O-2:** la entrada de las primitivas dice «Salvo blake3 y constant_time_eq, se ofrecen también con la licencia MIT…».
- **O-3:** `NOTICE` separa los crates de RustCrypto de `blake3` y `subtle`.
- **R-1, comprobado en su fuente (hoy):**
  - **Mbed TLS** (`Mbed-TLS/mbedtls`, `LICENSE`): «dual Apache-2.0 OR GPL-2.0-or-later»; no tiene archivo `NOTICE` (la ruta da 404). Se usa con la Apache-2.0 (la de `sha2`): no hace falta más aviso.
  - **HPCrypt:** no he podido confirmarlo en su fuente. No existe en crates.io (la búsqueda `hpcrypt` da 0 crates) y el único repositorio de GitHub con ese nombre, `HiddenPrivacy/hpcrypt`, no es accesible desde esta sesión (la API devuelve «GitHub access … not enabled» y `raw.githubusercontent.com` da 404 para `LICENSE`, `LICENSE-MIT`, `LICENSE-APACHE` y `NOTICE`). Lo único comprobado es la cabecera de `polyval`: «Apache 2.0 + MIT-licensed HPCrypt library, Copyright (c) 2024 HPCrypt Contributors». Siguiendo tu advertencia, se aplica la medida prudente: la línea de copyright de HPCrypt va a `mit-rust.txt`, a `NOTICE` y a Licencias. **Sigue por confirmar** que el proyecto no trae un `NOTICE` propio; queda para el Abogado o el dueño.
- **R-2:** `NucleoFuenteTest.blake3SinHexadecimalDeBlake3` falla si un archivo de `nucleo/src` que menciona `blake3` usa `to_hex`, `from_hex`, `to_string(`, `format!(`, `write!(` o `writeln!(`, con el origen (wireguard-tools, GPL-2.0-OR-MIT) en su comentario. Visto fallar con un archivo de prueba.
- **R-3:** `scripts/nucleo/barrido-cabeceras.sh` busca en los comentarios de `src/**/*.rs` de los 53 crates «copyright», «adapted from», «derived from», «ported from» y «based on», y falla con cualquier archivo que no esté en `scripts/nucleo/avisos-revisados.txt` (crate, versión y ruta; 79 archivos hoy: los 42 de tu §2 y los de la parte 0, la mayoría descripciones de algoritmos). Lo ejecuta `checkCrateLicenses` (y por tanto la CI). Visto fallar al quitar `mul32.rs`. Los archivos de la parte 0 (`jni`, `log`, `memchr`, `libc`, `bytes`, `combine`, `simdutf8`) los he metido en la lista sin tu revisión (solo se han leído sus líneas coincidentes: descripciones de algoritmos y «based on» de ideas): **pido que el Abogado confirme** esa parte de la lista.
- **R-4:** el README (`:215`) nombra las dependencias de compilación nuevas y la frase de `password-hash` y `phc`, y el barrido.
- **R-5:** `CrateLicensesTest.elAvisoDeBearSslEstaMientrasPolyvalEste` (vista fallar antes).

## Textos para el Abogado Digital (revisión final)

1. `NOTICE`: el párrafo «these crates from crates.io…» y el bloque «--- crates ---».
2. `app/src/main/assets/licenses/bsd-3-clause-subtle.txt`.
3. `LicensesScreen.kt`: las entradas «Crates de Rust del núcleo para las primitivas criptográficas…» y «subtle…».
4. `README.md`, «Licencias»: el párrafo del núcleo (lista por ABI, avisos MIT y BSD, y la frase de las primitivas de RustCrypto).

## Confirmación del Abogado Digital (8-12-2026, sobre `64b34b1`)

**Veredicto final: se puede fusionar.** O-1 a O-3 y R-1 a R-5 están aplicados. Lo que queda abajo como R-6 es una recomendación y no detiene la fusión.

**Comprobado en `git show 64b34b1`:**
- **O-1.** `app/src/main/assets/licenses/mit-rust.txt:6` lleva el aviso de BearSSL. `NOTICE:43-46` y la entrada MIT de `LicensesScreen.kt` (la de «Código de Rust del núcleo con la licencia MIT») lo nombran. `CrateLicensesTest` lo exige.
- **O-2.** La entrada de las primitivas de `LicensesScreen.kt` dice ahora «Salvo blake3 y constant_time_eq…».
- **O-3.** `NOTICE:39-43` separa los crates de RustCrypto de `blake3` y `subtle`.
- **R-2.** `NucleoFuenteTest.blake3SinHexadecimalDeBlake3` hace que el núcleo no use las funciones de hexadecimal de `blake3`.
- **R-3.** El barrido de cabeceras (`scripts/nucleo/barrido-cabeceras.sh`) entra en `checkCrateLicenses` (`gradle/nucleo.gradle.kts:90` y `:116-120`).
- **R-4.** Lo pide `README.md:215` y está.

**Punto 1: HPCrypt.** **Basta.**
- `mit-rust.txt:7` reproduce el aviso que da la propia fuente (`polyval-0.7.3/src/backend/intrinsics/x86.rs:2-3` y `armv8.rs:2-3`): «Apache 2.0 + MIT», «Copyright (c) 2024 HPCrypt Contributors».
- Es lo más que se puede cumplir con lo que se sabe:
  - aunque fuera «Apache-2.0 AND MIT», las dos están cubiertas, con el texto de la Apache-2.0 en `apache-2.0.txt` y el aviso y el permiso MIT en `mit-rust.txt`;
  - lo único que no se puede descartar es un `NOTICE` de HPCrypt (art. 4.d de la Apache-2.0).
- El riesgo es bajo:
  - la cabecera la puso el titular del crate, que lo distribuye como «Apache-2.0 OR MIT»;
  - un `NOTICE` no comprobado obligaría, como mucho, a añadir texto, nunca a quitar código.
- **Condición:** si HPCrypt se localiza (por ejemplo, al subir de versión `polyval`) y trae un `NOTICE`, su contenido entra en el `NOTICE` de Clavero en ese PR. Hasta entonces la línea se queda, y la mención «Apache-2.0 and MIT, as its source header says» de `mit-rust.txt:7` es exacta.

**Punto 2: la lista permitida y los crates de la parte 0.** **Lo confirmo, con una precisión.** He leído cada línea que el barrido encuentra en los archivos de `scripts/nucleo/avisos-revisados.txt:8-86` que no estaban en mi §2.
- **Ninguno exige atribución:**
  - **`jni-0.22.4`** (`env.rs`, `lib.rs`, `macros.rs`, `refs/reference.rs`, `vm/java_vm.rs`), **`log-0.4.35`** (`kv/key.rs`, `kv/source.rs`, `lib.rs:25` y `:977`), **`memchr-2.8.4`** (los 14 archivos), **`bytes-1.12.2/src/bytes_mut.rs:69`**, **`thiserror-2.0.21/src/display.rs:54`**, **`scrypt-0.12.0/src/params.rs:86`**, **`universal-hash-0.6.1/src/lib.rs:98`**, **`polyval-0.7.3/src/field_element/mulx.rs:58`** y **`libc-0.2.191`** (`macros.rs:838`, `new/glibc/mod.rs:7`, `new/netbsd/utmpx_.rs:30`, `new/qurt/*`, `freebsd/mod.rs:573`, `nuttx/mod.rs:3`, `solarish/mod.rs:563`): son «based on» o «derived from» con el sentido de «según» o de un requisito de seguridad de punteros, o describen una plataforma. No copian código de nadie.
  - **`log-0.4.35/src/lib.rs:1-3` y `macros.rs:1-3`** («Copyright … The Rust Project Developers»), **`memchr-2.8.4/src/arch/all/twoway.rs:52`** (tomado de la biblioteca estándar de Rust) y **`arrayvec-0.7.9/src/char.rs:1-7`**: código del Proyecto Rust, con doble licencia Apache-2.0 + MIT, cubierto por la Apache-2.0 elegida. El Proyecto Rust no tiene un `NOTICE` que reproducir.
  - **`combine-4.6.10/src/lib.rs:1`** (inspirado en las bibliotecas de Haskell) y **`salsa20-0.11.0/src/xsalsa.rs:18`** (un artículo): ideas y algoritmos, que no son objeto de protección (art. 96.4 TRLPI; TJUE, C-406/10, *SAS Institute*).
  - **`simdutf8-0.1.5/src/lib.rs:22-23`** («based on the implementation from simdjson», portado por simd-json.rs y «heavily improved»): una reimplementación del algoritmo, cuyo resultado el autor publica como «MIT OR Apache-2.0». Su aviso MIT no se usa (se elige la Apache-2.0) y no hay `NOTICE`. No hace falta nada.
  - **`subtle-2.6.1/src/lib.rs:4`:** el aviso del propio crate, ya en `bsd-3-clause-subtle.txt`. Las líneas `:70-73` y `:109` citan los trabajos en los que se basa, como ideas.
- **La precisión, en `libc-0.2.191/src/unix/linux_like/mod.rs:1727`:** «adapted from … torvalds/linux … rust/kernel/ioctl.rs». Ese archivo del núcleo de Linux es GPL-2.0, y este bloque se compila para Android. **No exige atribución ni trae copyleft:**
  - son cinco funciones `const` de una línea (`_IOC`, `_IO`, `_IOR`, `_IOW` y `_IOWR`) que solo componen el número de un `ioctl` según la interfaz binaria del núcleo;
  - esa expresión está dictada por la interfaz, y la interfaz y la funcionalidad no se protegen (art. 96.4 TRLPI; C-406/10);
  - las cabeceras UAPI de Linux, de donde viene esa codificación, llevan la «Linux-syscall-note», que excluye de la GPL a los programas que usan esa interfaz;
  - además, son funciones `const` que el núcleo de Clavero no usa, así que no dejan código en la `.so`.
- **R-6 (recomendación, no detiene la fusión).** `scripts/nucleo/avisos-revisados.txt:4-7` dice que los demás «only describe an algorithm…, as the dictamen says». Debería nombrar el caso de `libc-0.2.191 src/unix/linux_like/mod.rs` (Linux, GPL-2.0, solo la codificación de la interfaz de `ioctl`, sin atribución, según esta confirmación) y el de `simdutf8`. Así, quien suba de versión `libc` sabrá por qué está permitido. Si una versión nueva de `libc` copia algo del núcleo de Linux que no sea esa interfaz, vuelve a mí.
