# Clavero 3.0, parte 0: la puerta de licencias del Abogado Digital (O-4.5)

- **Fecha de referencia:** 8-12-2026.
- **Objeto:** la lista cerrada de lo que entra en `libclavero_nucleo.so` en la parte 0 de la 3.0 y su atribución, antes de fusionar la parte 0 en `main`. Es la puerta que fija mi dictamen inicial (`sdd-3.0/abogado-3.0-inicio.md`, O-4.5).
- **Skills:** `despacho-digital` y `propiedad-intelectual-ia` (licencias libres, compatibilidad y marcas).
- **Leídos (en el árbol de trabajo de la rama `ccr-ad702c64-hbv0n0`, sin confirmar todavía):**
  - `NOTICE` (sobre todo `:21-38`);
  - `app/src/main/assets/licenses/mit-rust.txt` (nuevo) y `apache-2.0.txt`;
  - `app/src/main/java/app/seguridad/ui/screens/LicensesScreen.kt:36-40`;
  - `nucleo/Cargo.toml`, `nucleo/Cargo.lock`, `nucleo/deny.toml` y `nucleo/rust-toolchain.toml` (Rust 1.97.0);
  - `scripts/nucleo/licencias-crates.sh`, `app/src/test/java/app/seguridad/tools/CrateLicensesTest.kt` y `checkCrateLicenses` en `gradle/nucleo.gradle.kts:73-105`;
  - `README.md:190-208` y la regla de licencias de `CLAUDE.md`;
  - el diseño de la 3.0 (§3, §4 y §10) y mi dictamen inicial (O-1, O-2, O-4, O-9, R-1 a R-3).
- **Comprobado hoy, con los archivos reales:**
  - **El grafo de la `.so`.** `cargo tree --locked -e normal` da el mismo grafo para los tres *targets* (`aarch64-linux-android`, `armv7-linux-androideabi` y `x86_64-linux-android`), y `scripts/nucleo/licencias-crates.sh` saca los mismos 11 crates que el bloque de `NOTICE:26-38`.
  - **Las licencias declaradas** (`Cargo.toml` de cada crate en `~/.cargo/registry/src/index.crates.io-*/`): `bytes` y `combine`, MIT; `memchr`, Unlicense OR MIT; `cfg-if`, `jni`, `jni-sys`, `log`, `simdutf8` y `thiserror`, MIT OR Apache-2.0; `simd_cesu8` y `zeroize`, Apache-2.0 OR MIT.
  - **Ninguno de los 11 trae un archivo `NOTICE`**, `AUTHORS` ni `COPYRIGHT` (buscado en todo su código fuente).
  - **Los avisos MIT.** Las líneas de copyright de `mit-rust.txt:3-5` son las de `bytes-1.12.2/LICENSE`, `combine-4.6.10/LICENSE` y `memchr-2.8.4/LICENSE-MIT`, y el texto de permiso coincide con el de los tres (comparado salvo espacios).
  - **La `.so` de release que se compiló aquí** (`nucleo/target/android/*/release/libclavero_nucleo.so`, con `.comment` «rustc version 1.97.0» y el LLD del NDK 29):
    - solo necesita `libc.so` y `libdl.so`, así que no lleva `libc++_shared`;
    - sus cadenas nombran `addr2line-0.25.1`, `gimli-0.32.3`, `miniz_oxide-0.8.9` y `rustc-demangle-0.1.27` (las dependencias de la biblioteca estándar para las trazas), `library/std/src/../../backtrace/src/backtrace/libunwind.rs` y `library/core/src/unicode/printable.rs`.
  - **Las tablas de Unicode.** La `.so` de depuración del ordenador (sin `strip`) tiene `core::unicode::unicode_data::grapheme_extend` (`nm -C`). La de Android, sin símbolos, no permite descartarlo, y el formateo `Debug` de cadenas, que está enlazado, usa esa tabla.
  - **`share/doc/rust/COPYRIGHT-library.html` de Rust 1.97.0:**
    - dice que la biblioteca estándar es «Apache-2.0 OR MIT»;
    - pone como excepción `library/core/src/unicode/unicode_data.rs`: **Unicode-3.0**, «Copyright: 1991-2024 Unicode, Inc»;
    - el texto de la licencia está en `share/doc/rust/licenses/Unicode-3.0.txt`;
    - **ese archivo no está completo:** no lista `addr2line`, `miniz_oxide`, `memchr`, `object`, `adler2` ni `compiler_builtins`, que sí se compilan con la biblioteca. No sirve como lista cerrada.
  - **Las dependencias de la biblioteca estándar.** El 1.97.0 instalado no trae `rust-src`, así que he mirado la estructura en el `rust-src` de una *nightly* posterior (`library/std/Cargo.toml` y `library/Cargo.lock`); las versiones exactas de la 1.97.0 están **por confirmar** con su propio `rust-src`.
    - Para Android, `std` depende de `alloc`, `core`, `cfg-if`, `hashbrown`, `libc`, `std_detect`, `unwind`, `panic_unwind`, `panic_abort`, `rustc-demangle`, `addr2line` (con `gimli`), `miniz_oxide` (con `adler2`) y `object` (con `memchr`). `alloc` depende de `compiler_builtins`.
    - Sus licencias: todas ofrecen la Apache-2.0, salvo dos. `memchr` es Unlicense OR MIT, y `compiler_builtins` es «MIT AND Apache-2.0 WITH LLVM-exception AND (MIT OR Apache-2.0)».
    - Según su `LICENSE.txt`, lo de `compiler_builtins` derivado de compiler-rt antes del 19-1-2019 es MIT, «Copyright (c) 2009-2016 by the contributors listed in CREDITS.TXT». Su módulo `math` viene de `libm`, que es MIT, con los avisos de musl (Rich Felker, et al.) y de FreeBSD en `libm/LICENSE.txt`.
    - Las dependencias con licencias fuera de la regla (`fortanix-sgx-abi`, MPL-2.0; `r-efi` y `r-efi-alloc`, con LGPL como opción; `foldhash`, Zlib; `dlmalloc` y los de WASI, Hermit, Motor y VEXos) solo se compilan para sus propios *targets* (`[target.'cfg(...)'.dependencies]` de `std`), y `rustlib/aarch64-linux-android/lib/` no tiene ninguna de ellas. **No entran en la `.so`.**
  - **El NDK 29.0.14206865 (`NOTICE.toolchain`).**
    - Las piezas de LLVM son Apache-2.0 WITH LLVM-exception (`:1834`, `:2040`). El texto de la excepción (el mismo que `share/doc/rust/licenses/LLVM-exception.txt` de Rust) exime, en forma objeto, de los apartados 4(a), 4(b) y 4(d) de la Apache-2.0.
    - **Pero no todo el código está ya bajo esa licencia.** El mismo archivo trae la «Legacy LLVM License»: la University of Illinois/NCSA, «Copyright (c) 2003-2019 University of Illinois at Urbana-Champaign» (`:2068-2108`), cuya segunda condición pide reproducir el aviso en la documentación de la forma binaria.
    - Trae también la de compiler-rt (`:2352-2420`): «dual licensed under both the University of Illinois "BSD-Like" license and the MIT license», con «Copyright (c) 2009-2015 by the contributors listed in CREDITS.TXT» en su MIT.
    - La excepción de LLVM no alcanza a lo que sigue bajo la licencia antigua.
    - Qué bloque es exactamente el de libunwind está **por comprobar**: `NOTICE.toolchain` no lo nombra.
- **Hechos que doy por ciertos:** los de mi dictamen inicial (particular sin ánimo de lucro, Apache-2.0, gratuita y sin recibir datos). Además, `main` es pública y la CI deja el APK como artefacto: desde que se fusione la parte 0, la `.so` se distribuye (O-4 del dictamen inicial).

## 1. Veredicto

**Se puede fusionar, con cambios** (O-1 a O-5, todos en este mismo PR).

La parte de los crates está bien hecha:
- la lista de los 11 crates es completa y es la de `cargo`;
- cada licencia elegida está en la lista permitida y es compatible con la Apache-2.0 de Clavero;
- los avisos MIT son los de cada crate;
- ningún crate trae un `NOTICE` que haya que reproducir;
- `deny.toml` aplica la regla de RA-1.

Lo que falta está en lo que `cargo deny` y `licencias-crates.sh` no ven, que es la **biblioteca estándar de Rust** y las **piezas del NDK**:
- O-4.4 de mi dictamen inicial pedía nombrarla **con su versión y sus dependencias internas**, y hoy solo se nombra como un todo;
- dos de esas dependencias no se pueden usar solo con la Apache-2.0 (`memchr` y `compiler_builtins`), así que «Apache-2.0» no es del todo cierto para la biblioteca entera;
- lleva tablas de Unicode con la licencia Unicode-3.0, que es justo el caso que preveía O-2.4;
- las piezas de LLVM del NDK tienen partes que siguen bajo la licencia antigua de LLVM (NCSA o MIT), que pide el aviso; la excepción de LLVM no las cubre (O-5).

Arreglarlo es cuestión de texto y de un archivo de licencia. No hay que cambiar ningún crate, y todo lo que entra sigue siendo compatible con la Apache-2.0.

Respuestas a los puntos del encargo, en corto:
1. **La lista y las licencias:** la de crates.io está completa y bien elegida (§3.1). De los crates MIT solo hace falta el aviso de copyright y el texto de permiso, que ya están; ninguno trae un `NOTICE`. Falta la biblioteca estándar por dentro (O-1).
2. **`memchr` con la MIT:** bien (§3.2). Su copia dentro de la biblioteca estándar, también con la MIT (O-1).
3. **La biblioteca estándar y el NDK:** no basta para ninguna de las dos (O-1, O-2 y O-3 para la biblioteca; O-5 para el NDK).
4. **Los crates de solo compilación:** no hay que atribuirlos (§3.4). Que lo diga el README (O-4).
5. **`log`:** no cambia nada en licencias (§3.5).
6. **Los textos de Licencias:** el uso de «Rust» y «LLVM» es descriptivo y vale (RA-2). Hay que corregir la línea de la biblioteca estándar (O-3) y la del NDK (O-5).

## 2. Cambios obligatorios (O)

**O-1. La biblioteca estándar de Rust, con su versión y con los crates de los que se compone. En `NOTICE` y en `mit-rust.txt`.**
- **Dónde:** `NOTICE:21-25` y `app/src/main/assets/licenses/mit-rust.txt:1-5`.
- **Motivo:**
  - O-4.4 de mi dictamen inicial: «la biblioteca estándar de Rust […] y sus dependencias internas, con la versión fijada en `rust-toolchain.toml`».
  - La `.so` lleva, como mínimo, `addr2line`, `gimli`, `miniz_oxide` y `rustc-demangle` (están sus rutas en las cadenas del binario), y con ellos los demás crates de los que se compila `std` para Android.
  - Casi todos se pueden usar con la Apache-2.0, cuyo texto ya está en la app y que no exige reproducir avisos de copyright en forma objeto (art. 4.a y 4.d, sin `NOTICE` que reproducir). Dos no:
    - **`memchr`** (Unlicense OR MIT): con la MIT hace falta su aviso, que es el mismo de `mit-rust.txt:5`;
    - **`compiler_builtins`** («MIT **AND** Apache-2.0 WITH LLVM-exception…»): la parte MIT exige su aviso.
  - La excepción de LLVM cubre su parte Apache, pero no la MIT. Lo que viene de `libm` (MIT, con los avisos de musl y de FreeBSD) solo cuenta si se enlaza alguna función de `math`, y en Android, con la `libm` del sistema, es probable que no se enlace ninguna. Como no se puede ver en una `.so` sin símbolos, se incluye salvo que se demuestre lo contrario: el coste es una línea.
- **Texto propuesto para `NOTICE`.** Sustituye a `NOTICE:21-25` y deja intactas las líneas `--- crates ---` y siguientes, porque `CrateLicensesTest` lee cada línea de ese bloque como tres campos:

```
- The Rust core (libclavero_nucleo.so, 3.0) includes:
  - the Rust standard library of Rust 1.97.0 (core, alloc, std and their
    in-tree parts, by The Rust Project Developers; Apache-2.0, also offered
    under MIT) and the crates it is built from for Android, as shipped with
    Rust 1.97.0: addr2line, adler2, cfg-if, gimli, hashbrown, libc,
    miniz_oxide, object and rustc-demangle (Apache-2.0, each also offered
    under other licences), memchr (MIT; also offered under the Unlicense) and
    compiler_builtins (MIT AND Apache-2.0 WITH LLVM-exception);
  - the Unicode data tables of the Rust standard library
    (library/core/src/unicode/unicode_data.rs), Copyright © 1991-2024
    Unicode, Inc., under the Unicode License v3 (Unicode-3.0), whose text is
    in app/src/main/assets/licenses/unicode-3.0.txt;
  - the LLVM libunwind and compiler-rt builtins of the Android NDK
    (Apache-2.0 WITH LLVM-exception; the parts still under the legacy LLVM
    licences, University of Illinois/NCSA and MIT, with their notices in
    app/src/main/assets/licenses/llvm-ndk.txt);
  - these crates from crates.io, each with the licence Clavero uses for it.
  The MIT notices are in app/src/main/assets/licenses/mit-rust.txt.
```

- **Texto propuesto para `mit-rust.txt:1-5`** (el texto de permiso de debajo no cambia):

```
MIT License: the Rust code of the Clavero core (libclavero_nucleo.so) that Clavero uses under the MIT licence.

bytes: Copyright (c) 2018 Carl Lerche
combine: Copyright (c) 2015 Markus Westerlind
memchr: Copyright (c) 2015 Andrew Gallant (the crates.io crate and the copy in the Rust 1.97.0 standard library)
compiler_builtins (Rust 1.97.0 standard library), the parts derived from LLVM's compiler-rt before 2019-01-19: Copyright (c) 2009-2016 by the contributors listed in CREDITS.TXT (https://github.com/llvm/llvm-project/blob/main/compiler-rt/CREDITS.TXT)
libm (the math module of compiler_builtins): Copyright © 2005-2020 Rich Felker, et al. (musl), and:
[los demás avisos de libm/LICENSE.txt, copiados tal cual; ver las condiciones]
```

- **Condiciones:**
  - **La lista** coincide con las bibliotecas que trae el propio Rust 1.97.0 para Android (`rustlib/aarch64-linux-android/lib/`: `addr2line`, `adler2`, `cfg_if`, `compiler_builtins`, `gimli`, `hashbrown`, `libc`, `memchr`, `miniz_oxide`, `object`, `rustc_demangle`, `std_detect`, `unwind` y las de la propia biblioteca; `getopts`, `test` y `proc_macro` son de los tests y de las macros y no se enlazan en la `.so`).
  - **Lo que hay que confirmar con el `rust-src` de la 1.97.0** (`rustup component add rust-src --toolchain 1.97.0`), porque yo lo he leído en una *nightly* posterior: las licencias de cada uno de esos crates en su versión de la 1.97.0 y los textos de los avisos de `compiler_builtins` y de `libm` (`library/compiler-builtins/LICENSE.txt` y `libm/LICENSE.txt`). Si alguno no ofrece la Apache-2.0 ni la MIT, o su aviso es otro, vuelve a mí.
  - **Los avisos de `libm`.** Si con la `.so` de Android sin `strip` (`strip = "none"` solo para esa comprobación) se demuestra que no se enlaza ninguna función de `math` de `compiler_builtins`, la línea de `libm` puede quitarse. Si no se comprueba, se queda. Donde pone el corchete se copian tal cual, del `rust-src` de la 1.97.0, los demás avisos de `libm/LICENSE.txt`. En la *nightly* que he leído son los de Sun Microsystems, David Schultz, Steven G. Kargl, Bruce D. Evans, Stephen L. Moshier y Arm Limited.
  - **Cada vez que cambie `nucleo/rust-toolchain.toml` o el NDK fijado** (`gradle/nucleo.gradle.kts:30`), se repasan estas líneas en el mismo PR (va en el README, O-4).

**O-2. Las tablas de Unicode de la biblioteca estándar: su licencia completa en la app (O-2.4 de mi dictamen inicial).**
- **Dónde:** nuevo `app/src/main/assets/licenses/unicode-3.0.txt`, `NOTICE` (la línea de O-1) y `LicensesScreen.kt` (después de `:40`).
- **Motivo:**
  - El `COPYRIGHT-library` de Rust 1.97.0 pone `core/src/unicode/unicode_data.rs` bajo Unicode-3.0.
  - No se puede descartar que esas tablas estén en la `.so` de Android, así que se tratan como presentes: la de `grapheme_extend` aparece en la `.so` del ordenador sin `strip`, y la usa el formateo `Debug` de las cadenas, que está enlazado. La de Android no tiene símbolos para comprobarlo.
  - La Unicode-3.0 permite distribuirlas si el aviso de copyright y el de permiso van con cada copia **o en la documentación que la acompaña**. La pantalla de licencias y `assets/licenses/` son esa documentación.
  - Es lo mismo que exige O-2.2 para `unicode-normalization` en su parte. Ese crate usará el mismo archivo, con su propio aviso de copyright si el que trae es distinto.
- **Qué se exige:**
  1. `app/src/main/assets/licenses/unicode-3.0.txt` es una copia, **sin cambios**, de `share/doc/rust/licenses/Unicode-3.0.txt` de la distribución de Rust 1.97.0 («UNICODE LICENSE V3 … Copyright © 1991-2024 Unicode, Inc. …»), con una primera línea que diga de dónde sale:

```
Unicode License v3: the Unicode data tables of the Rust 1.97.0 standard library (library/core/src/unicode/unicode_data.rs) in the Clavero core (libclavero_nucleo.so).

```

  2. Una entrada nueva en Licencias, justo después de la de la biblioteca estándar:

```kotlin
Component("Datos de Unicode (tablas de la biblioteca estándar de Rust)", "Unicode-3.0", "https://www.unicode.org/license.txt", "unicode-3.0.txt", "Tablas de caracteres de Unicode que usa la biblioteca estándar de Rust en el núcleo de Clavero. Copyright © 1991-2024 Unicode, Inc."),
```

  3. Ningún texto usa «Unicode» para promocionar la app (O-2.3). Esta entrada es un uso descriptivo y vale.
  4. Si `checkAssets` o algún test exige que cada archivo de `assets/licenses/` tenga su entrada, esta la tiene. Si no, conviene que `CrateLicensesTest` compruebe que `unicode-3.0.txt` existe y que Licencias la nombra (una línea).

**O-3. La entrada «Biblioteca estándar de Rust» de Licencias: la versión, lo que lleva y su licencia exacta.**
- **Dónde:** `LicensesScreen.kt:37` y `:39`.
- **Motivo:** hoy dice «Apache-2.0» y «Se ofrece también con la licencia MIT; Clavero usa la Apache-2.0». Para la biblioteca en sí es cierto, pero no para `memchr` ni para `compiler_builtins`, que van dentro y tienen avisos MIT. La pantalla de licencias es la documentación que cumple las licencias, y la regla de veracidad del proyecto pide que no afirme lo que no es.
- **Texto propuesto para `:37`:**

```kotlin
Component("Biblioteca estándar de Rust 1.97.0", "Apache-2.0", "https://www.rust-lang.org", "apache-2.0.txt", "En el núcleo de Clavero (libclavero_nucleo.so), con los crates de los que se compila: addr2line, adler2, cfg-if, gimli, hashbrown, libc, miniz_oxide, object y rustc-demangle, que se ofrecen también con otras licencias y que Clavero usa con la Apache-2.0, y memchr y compiler_builtins, cuyos avisos MIT están en «Código de Rust del núcleo con la licencia MIT». La biblioteca se ofrece también con la licencia MIT; Clavero usa la Apache-2.0. Sus tablas de Unicode tienen su propia entrada."),
```

- **Texto propuesto para `:39`** (el nombre cambia porque el archivo ya no es solo de crates de crates.io; `CrateLicensesTest` sigue encontrando `bytes`, `combine` y `memchr`):

```kotlin
Component("Código de Rust del núcleo con la licencia MIT: los crates bytes, combine y memchr, y compiler_builtins y libm de la biblioteca estándar", "MIT", "https://crates.io", "mit-rust.txt", "memchr se ofrece también con la Unlicense; Clavero usa la MIT. compiler_builtins se distribuye con la MIT y con la Apache-2.0 WITH LLVM-exception a la vez."),
```

- Si por O-1 se quita la línea de `libm` de `mit-rust.txt`, se quita también «y libm» de este nombre.

**O-4. El README, «Licencias»: lo que entra en la `.so` y cómo se comprueba (O-9 de mi dictamen inicial).**
- **Dónde:** `README.md`, al final de «Licencias», antes de «Lista de la EFF» (después de `:208`).
- **Motivo:**
  - O-9 dice que la documentación de las licencias cambia con cada parte, en el mismo PR.
  - Hoy el README dice que `:app:checkLicense` mira lo que va dentro del APK (`:192`) y no dice nada de la `.so`. Quien lea el repositorio creería que no hay más comprobación.
  - Es también el sitio que la R28 de la 1.4.0 usó para decir qué es solo de compilación.
  - No describe la 3.0 como publicada, como pide O-9.
- **Texto propuesto (párrafo nuevo):**

```markdown
**El núcleo en Rust (3.0, en construcción y sin publicar).** Desde la parte 0 de la 3.0, el APK que se compila desde `main` lleva `libclavero_nucleo.so`. Lo que entra en ella se comprueba aparte de `:app:checkLicense`:
- `nucleo/deny.toml` (`cargo deny --locked check`, en la CI) solo admite crates de crates.io con las licencias Apache-2.0, Apache-2.0 WITH LLVM-exception, MIT, BSD-2-Clause, BSD-3-Clause, ISC y, para datos, Unicode-3.0, y prohíbe los crates de red y de registro. Una licencia nueva no se añade sin la revisión del Abogado Digital.
- `checkCrateLicenses` (en `check`) falla si los crates que enlaza la `.so` (`scripts/nucleo/licencias-crates.sh`) no son exactamente los del bloque «--- crates ---» de `NOTICE`. Cuando un crate ofrece varias licencias, Clavero usa la Apache-2.0 si es una de ellas y, si no, la MIT. Los avisos MIT están en `assets/licenses/mit-rust.txt`.
- `cargo deny` no ve la biblioteca estándar de Rust ni las piezas del NDK (libunwind y los *builtins* de LLVM). Por eso se apuntan a mano en `NOTICE` y en la pantalla de licencias, con la versión de `nucleo/rust-toolchain.toml`, y se repasan cada vez que cambia esa versión o el NDK fijado.

Las macros procedurales y lo que solo usan ellas (`thiserror-impl`, `zeroize_derive`, `jni-macros`, `syn`, `quote`, `proc-macro2` y `unicode-ident`, este con la Unicode-3.0 entre sus licencias), `cargo-ndk` y las dependencias de los tests (`proptest`…) solo se usan al compilar o al probar y no van en la `.so`, como R8 y JUnit en el APK.
```

**O-5. Las piezas de LLVM del NDK: su licencia completa, con la parte antigua.**
- **Dónde:**
  - un archivo nuevo, `app/src/main/assets/licenses/llvm-ndk.txt`;
  - `LicensesScreen.kt:40`;
  - la línea del NDK en `NOTICE` (ya en el texto de O-1).
- **Motivo:**
  - Según el `NOTICE.toolchain` del NDK fijado, el código de LLVM que todavía no se ha vuelto a licenciar sigue bajo la «Legacy LLVM License».
  - Para compiler-rt, esa licencia es la NCSA o la MIT, a elección, con el aviso de «the contributors listed in CREDITS.TXT». Para lo demás de LLVM es la NCSA de la University of Illinois.
  - La NCSA pide reproducir el aviso en la documentación de la forma binaria, y la MIT, en las copias. La excepción de LLVM solo exime de las condiciones de la Apache-2.0.
  - No se puede saber qué partes de libunwind y de los *builtins* que quedan en la `.so` son antiguas, así que se reproducen los dos avisos. Además, hoy la entrada enlaza a `apache-2.0.txt`, que no trae ni la excepción ni los avisos.
- **Qué se exige:**
  1. **`llvm-ndk.txt`** tiene, sin cambios y copiado del `NOTICE.toolchain` del NDK 29.0.14206865, este orden:
     - la licencia del proyecto LLVM con su excepción (`:1834-2066`, de «The LLVM Project is under the Apache License v2.0 with LLVM Exceptions» al final de las excepciones);
     - la «Legacy LLVM License» (`:2068-2108`);
     - la sección de compiler-rt con la MIT y su aviso (`:2352-2420`).

     Si al comprobarlo resulta que libunwind tiene su propio bloque en ese archivo, se añade también. La primera línea dice de dónde sale:

```
LLVM libunwind and compiler-rt builtins of the Android NDK 29.0.14206865, linked in the Clavero core (libclavero_nucleo.so). From NOTICE.toolchain of that NDK, without changes.

```

  2. **La entrada de `LicensesScreen.kt:40`:**

```kotlin
Component("libunwind y builtins de LLVM (del NDK de Android)", "Apache-2.0 WITH LLVM-exception, y NCSA o MIT en sus partes antiguas", "https://llvm.org", "llvm-ndk.txt", "Enlazados en el núcleo de Clavero: el desenrollador de la pila y las funciones auxiliares del compilador. La excepción de LLVM permite distribuir dentro de un programa compilado lo que está bajo la Apache-2.0 sin acompañar su licencia; el código que sigue bajo las licencias antiguas de LLVM lleva sus avisos, que están en este texto."),
```

  3. `CrateLicensesTest.cadaCrateEstaEnLicencias` sigue pasando, porque comprueba «libunwind» y «LLVM-exception».
  4. **Cuando cambie el NDK fijado**, el archivo se vuelve a copiar de su `NOTICE.toolchain` en el mismo PR (va en el párrafo del README de O-4).

## 3. Análisis de los puntos del encargo

**3.1. La lista y la elección de cada licencia.**
- La lista de `NOTICE:27-37` es la de `cargo` para los tres *targets*, sin las macros, sin `[dev-dependencies]` y sin lo de compilación. Coincide con O-4.1: lo que se enlaza.
- Que algún crate del grafo apenas deje código tras el LTO (`log`, por ejemplo) no importa: atribuir de más no incumple nada, y atribuir lo que da el grafo es más seguro que adivinar lo que deja el enlazador.
- Las elecciones:
  - Apache-2.0 para los ocho que la ofrecen (la misma licencia de Clavero, y con licencia de patentes, art. 3);
  - MIT para `bytes` y `combine` (su única licencia) y para `memchr`.
- Todas son compatibles con la Apache-2.0 de Clavero: la obra conjunta puede distribuirse con la Apache-2.0 respetando las condiciones de cada componente.
- **Con la Apache-2.0, en forma objeto,** basta con el texto de la licencia (art. 4.a, en `apache-2.0.txt`) y con el `NOTICE` del crate si lo trae (art. 4.d). Ninguno lo trae. El art. 4.c (conservar los avisos) es para la forma fuente.
- **Con la MIT,** el aviso de copyright y el de permiso «in all copies or substantial portions». Están, y son los de cada crate.
- **`licencias-crates.sh`:**
  - Elige bien en todos los casos de hoy y en los que vienen: `blake3` saldrá con Apache-2.0 (R-3 de mi dictamen inicial), y una alternativa con la Unlicense, con MIT.
  - Una expresión con `AND` (`unicode-normalization`) sale entera, y `CrateLicensesTest` la rechaza porque no está en la lista. Es lo que conviene: obliga a decidir su atribución (O-2.2) y a que vuelva a mí.
  - Un crate sin licencia sale como `SIN-LICENCIA` y también falla. Bien.

**3.2. `memchr` con la MIT.** Bien. La Unlicense es una renuncia al dominio público con una licencia de respaldo. En España los derechos morales son irrenunciables (art. 14 TRLPI), así que su eficacia como renuncia es discutible, y no está en la lista de RA-1. La MIT es la elección segura. `deny.toml` la acepta porque basta con una alternativa permitida. La copia de `memchr` dentro de la biblioteca estándar es la misma situación y se resuelve igual (O-1).

**3.3. La biblioteca estándar y el NDK.**
- **La biblioteca estándar:** no basta con nombrarla como un todo (O-1, O-2 y O-3).
- **El NDK:**
  - En lo que está bajo la Apache-2.0, la excepción de LLVM exime, en forma objeto, de reproducir la licencia, los avisos de cambios y el `NOTICE` (art. 4.a, 4.b y 4.d), y para eso nombrarlas sería solo transparencia.
  - Pero el `NOTICE.toolchain` del NDK deja claro que una parte de LLVM, y en concreto de compiler-rt, sigue bajo las licencias antiguas (NCSA y MIT), que sí piden el aviso. Por eso no basta con cómo se nombran hoy en `NOTICE:22-23` y en `LicensesScreen.kt:40` (O-5).
  - Lo demás del NDK que podría acabar en la `.so` son los objetos de arranque de bionic (`crtbegin_so.o` y `crtend_so.o`), con avisos de tipo BSD del Android Open Source Project en el `NOTICE` del *sysroot* del NDK. Son objetos mínimos que lleva cualquier biblioteca nativa de Android, y la práctica común es no atribuirlos. Su licencia exacta está **por comprobar**. No bloquea la fusión (R-2).

**3.4. Los crates de solo compilación.** No hay que atribuirlos.
- La MIT, la Apache-2.0 y la Unicode-3.0 condicionan la distribución de copias del software o de partes sustanciales, y estos crates no se distribuyen: se ejecutan en el ordenador que compila.
- El código que generan las macros (`thiserror-impl`, `zeroize_derive`, `jni-macros`) es una implementación mecánica y funcional de un *trait* o de una conversión. No es una copia de la expresión original de la macro.
- Las tablas de `unicode-ident` sirven para que el compilador lea los identificadores y no pasan a la `.so`.
- Es el mismo criterio que con R8 y JUnit (R28 de la 1.4.0) y que con `cargo-ndk` (O-1.4 del dictamen inicial). Lo que sí conviene es decirlo en el README (O-4), para que nadie lo tome por un olvido.

**3.5. `log`.** No cambia nada en licencias. Es una dependencia normal de `jni` que está en el grafo de la `.so` y se atribuye con la Apache-2.0, como está. Que `max_level_off` quite las llamadas al compilar es una garantía técnica (y de privacidad: nada llega a logcat), no de licencia. Si algún día `jni` deja de depender de `log`, saldrá solo de la lista y de `NOTICE` en el PR que lo cambie, porque `checkCrateLicenses` lo exige. La regla de `deny.toml:29-31`, que solo deja entrar `log` a través de `jni` y del núcleo, es correcta.

**3.6. Los textos de Licencias.**
- **«Rust».** Se usa solo para nombrar lo que es («Biblioteca estándar de Rust», «Crates de Rust»), sin logotipo ni aval: es el uso descriptivo de RA-2 y vale (art. 37 Ley 17/2001; art. 14 RMUE). La política de marcas vigente de la Rust Foundation sigue **pendiente de verificar a fecha de hoy**, pero un uso así es el ejemplo típico de uso nominativo. «LLVM» y «Unicode», igual.
- **Veracidad:**
  - `:38` y `:39` dicen la verdad sobre las licencias de cada crate.
  - `:37` no la dice entera (O-3).
  - `:40` dice «La excepción de LLVM permite incluirlos en un programa sin repetir su aviso». Es cierto para lo que está bajo la Apache-2.0, pero no para lo que sigue bajo las licencias antiguas de LLVM, y enlaza a `apache-2.0.txt`, que no trae ni la excepción ni esos avisos (O-5).

**3.7. `deny.toml`.** Cumple RA-1:
- `allow` con la lista exacta, sin CC0, Zlib, Unlicense sola, MPL ni copyleft;
- `exclude-dev`, los tres *targets* de la `.so`;
- `sources`, solo crates.io;
- `bans` de red y de registro.

Le falta `rustls`, que nombraba la R-1 de mi dictamen inicial (aquí, R-1).

## 4. Cambios recomendados (R)

**R-1. `deny.toml`: `rustls` y los demás crates de TLS en `[bans]`.**
- **Dónde:** `nucleo/deny.toml`, después de `:40`.
- **Texto propuesto:**

```toml
    { crate = "rustls" },
    { crate = "native-tls" },
    { crate = "tokio" },
```

- **Motivo:** R-1 de mi dictamen inicial los nombraba. Hoy no entran, y prohibirlos sostiene lo que dice la política (`docs/privacidad.html:29` y `:60`): la red sigue solo en Kotlin.

**R-2. Los objetos de arranque del NDK: comprobar y, si hace falta, una línea.**
- **Dónde:** `NOTICE`, en la línea del NDK de O-1, y `LicensesScreen.kt:40`.
- **Recomendación:** antes de la parte 7, comprobar en el `NOTICE` del *sysroot* del NDK fijado la licencia de `crtbegin_so.o` y `crtend_so.o`. Si es una BSD con la cláusula de reproducir el aviso en forma binaria, añadir a la línea del NDK «and the bionic startup objects (crtbegin_so/crtend_so, The Android Open Source Project, BSD-style licence)» y su aviso a un archivo de `assets/licenses/`. No bloquea la parte 0.

**R-3. Que la comprobación de la biblioteca estándar no dependa de la memoria.**
- **Dónde:** `scripts/nucleo/licencias-crates.sh` o un test.
- **Recomendación:**
  - Un test que falle si `nucleo/rust-toolchain.toml` cambia de versión y la línea de la biblioteca estándar de `NOTICE` no dice la misma, por ejemplo comparando «Rust 1.97.0» con el `channel`.
  - Lo mismo con el NDK fijado, si se nombra su versión.
  - Así se cumple solo la condición de O-1 («cada vez que cambie…»).

## 5. Lo que no cambia

- **El mapa normativo de mi dictamen inicial (§5):** la parte 0 no trata datos ni abre conexiones.
- **La compatibilidad:** todo lo que entra en la `.so` es Apache-2.0, MIT, Apache-2.0 WITH LLVM-exception, NCSA (las partes antiguas de LLVM) o Unicode-3.0, y todas son permisivas y compatibles con la Apache-2.0 de Clavero. No entra nada MPL, LGPL ni GPL; lo de la biblioteca estándar que lo tiene es de otros *targets*, y lo he comprobado en el `rustlib` de Android.
- **La regla de `CLAUDE.md`:** la redacción nueva (O-2.1, con Unicode-3.0 y sin MPL) ya está y es la que pedí.
- **Mi visto bueno a la §10 del diseño:** sigue en pie para la parte 0, con O-1 a O-5 aplicados.

## 6. Para cerrar la puerta

Cuando estén aplicados O-1 a O-5 (con la lista de la biblioteca estándar sacada del `rust-src` de la 1.97.0), basta con que el implementador apunte en `sdd-3.0/progress.md`:
- el diff de `NOTICE`, `mit-rust.txt`, `unicode-3.0.txt`, `llvm-ndk.txt`, `LicensesScreen.kt` y el README;
- la lista de la biblioteca estándar que sacó, con la versión de cada crate;
- si `libm` se enlaza o no.

No hace falta otra ronda conmigo, salvo que aparezca una licencia fuera de la lista o un crate de la biblioteca estándar que no ofrezca la Apache-2.0 ni la MIT. En ese caso vuelve a mí antes de fusionar.

## Textos para el Abogado Digital (revisión final)

1. `NOTICE`, el bloque del núcleo (O-1), y `mit-rust.txt`.
2. `assets/licenses/unicode-3.0.txt` y su entrada en Licencias (O-2), y la de `unicode-normalization` cuando entre.
3. Las entradas de Licencias de la biblioteca estándar, del código MIT y del NDK (O-3, O-5) y `llvm-ndk.txt`.
4. El párrafo del README sobre el núcleo (O-4), que en la parte 7 deja de decir «en construcción y sin publicar».

— el Abogado Digital, 8-12-2026
