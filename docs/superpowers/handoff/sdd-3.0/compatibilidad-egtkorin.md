# Clavero y EgtKorin: inventario de compatibilidad (19-12-2026)

Encargo del coordinador para el director. El dueño (Egt17baa) quiere que Clavero sea «en todo lo que sea posible, 100 % compatible con EgtKorin». Este documento es un inventario técnico: qué tiene cada una, si se puede alinear y qué costaría hacerlo **en Clavero**. EgtKorin se ha leído en solo lectura y no se propone ningún cambio en ella. Lo que EgtKorin podría tomar de Clavero se apunta solo para el dueño (§12).

**Fuentes leídas:**
- **Clavero:** `/home/user/Seguridad`, rama `ccr-ad702c64-hbv0n0` (último commit `ffdce5e`; `main` en `0df4ac9`, con la parte 0 de la 3.0).
- **EgtKorin, referencia principal:** la rama de trabajo `claude/android-antimalware-app-mzchz4` (`b26a714`), en el *worktree* `/home/user/egt17baa/egtkorin-rama`. Lleva 720 commits más que `main` y ya es GPL-3.0-only.
- **EgtKorin `main`** (`5fb3eb0`, todavía Apache-2.0), en `/home/user/egt17baa/egtkorin`. Solo se cita para ver de dónde viene algo.

En las rutas, «EK» es la rama de EgtKorin y «CL» es Clavero. «EK-main» es el `main` de EgtKorin.

## 0. Tabla resumen

| # | Tema | Estado | Qué haría falta en Clavero | Coste / riesgo |
|---|---|---|---|---|
| 1 | Rust 1.100.1, edición 2024, `panic = "unwind"` | **Compatible** (son iguales) | Declarar `rust-version = "1.100"` | Mínimo |
| 1 | Perfil de release (LTO fat, `overflow-checks`, `strip`, `codegen-units = 1`) | Diferente; Clavero es más estricto | Nada | — |
| 1 | NDK 30.0.16248370, cargo-ndk 4.1.2, AGP 9.5.3, Kotlin 2.5.0, Gradle 9.9.3 (misma suma) | **Compatible** | Nada | — |
| 1 | compileSdk 37 frente a 37.2, targetSdk 36 frente a 37, build-tools sin fijar frente a 37.0.0, Compose BOM 2026.09 frente a 2026.12 | Alineable | Subir a 37.2/37, fijar build-tools 37.0.0 y subir el BOM | Medio: subir `targetSdk` obliga a repetir las pruebas en el móvil (N-04) |
| 1 | JDK 17 frente a 21 | Alineable | JDK 21 para compilar, manteniendo el *bytecode* 17 | Bajo |
| 1 | minSdk 26 frente a 34 | **No alineable** | — | Clavero dejaría fuera a quien usa Android 8 a 13 |
| 1 | SDK con `sdkmanager` frente a zips fijados con SHA-256 | Alineable | Un `android-sdk.sh` con SHA-256 y `sdk-versions.properties` | Medio |
| 2 | Puente JNI a mano con `jni` 0.22.4, sin UniFFI | **Compatible** (misma decisión) | — | — |
| 2 | `RegisterNatives` (un solo símbolo exportado) frente a `Java_*` exportados; códigos frente a mensajes | No alineable hacia EgtKorin | — | Rompería reglas de Clavero (D-3.0 §3 y §7.2) |
| 2 | `compile_error!` si `panic = "abort"` | Lo tiene EgtKorin y Clavero no | Añadirlo en `nucleo/src/lib.rs` | Mínimo |
| 2 | 16 KB: `readelf` de la `.so` frente a, además, `zipalign -c -P 16` y un emulador `ps16k` | Alineable | El `zipalign -P 16` y, si se quiere, el emulador de 16 KB | Bajo (zipalign) y medio (emulador) |
| 2 | ABIs: las tres en las dos apps; Clavero exige además `lib/x86/` (de AndroidX) y EgtKorin la quita | Diferente a propósito | Nada (Ruling de la tarea 0.6) | — |
| 3 | Crates en común (49) | **Compatible**: las mismas versiones, una a una | — | — |
| 3 | `deny.toml` | Diferente; Clavero es más estricto en los *bans* y los orígenes, EgtKorin en los avisos | Añadir `unmaintained`/`unsound = "all"`, la revisión semanal y la excepción GPL de `clavero_nucleo` | Bajo |
| 3 | Avisos de seguridad de Maven (OSV semanal) | Lo tiene EgtKorin y Clavero no | Adoptar el equivalente de `gradle-advisories.py` | Medio |
| 4 | Primitivas: SHA-256 (`sha2` 0.11.3), Ed25519 RFC 8032 | Compatibles en el estándar; crates de Ed25519 distintos | Nada (Clavero se queda con `ed25519-dalek`, lista O-3) | — |
| 4 | Formatos y claves | **Sin solape**; no se comparten | Nada | Romperían reglas de las dos |
| 5 | Firma: claves y certificados distintos | **No alineable** | — | Cambiar la clave rompe las actualizaciones y Play |
| 5 | Firma fuera de Gradle, puerta de esquemas y de huella, ensayo con clave desechable | Alineable en parte | Una puerta tipo `check_apk_cert.py` (v2+v3, sin v1, un firmante, la huella del README) | Medio |
| 5 | Publicación: EgtKorin crea la *release* al final con `gh release create`; Clavero la adjunta a una ya creada | Alineable | **Adoptar** (resuelve el fallo de `v2.1.3` con las *releases* inmutables) | Medio, alto valor |
| 5 | Compilación reproducible comprobada en la CI | Lo tiene EgtKorin y Clavero no | Un trabajo `reproducible` | Medio |
| 6 | SPDX y copyright en cada archivo, comprobado | Lo tiene EgtKorin y Clavero no | Cabecera en unos 694 archivos y su comprobación | Medio (cambio mecánico grande) |
| 6 | Carpetas (`android/`+`core/` frente a `app/`+`nucleo/`), objetos de git SHA-256 frente a SHA-1, idioma de los commits | No alineable / no compensa | — | Alto y sin beneficio |
| 7 | Las dos instaladas a la vez | **Compatibles**: ningún conflicto | Nada obligatorio | — |
| 8 | Licencia: las dos GPL-3.0-only | **Compatible** en cuanto Clavero cambie | Seguir el modelo de EgtKorin (§9) | Lo dictamina el Abogado |

**Las diez cosas más importantes, en orden:**
1. **La licencia (§9).** EgtKorin ya tiene hecho el paso a GPL-3.0-only, con un dictamen de 1 006 líneas, y sirve de plantilla casi literal.
2. **La publicación con `gh release create`** al final de la cadena, con el archivo de fuentes, `LICENSE.txt` y `NOTICE.txt`. Resuelve a la vez el fallo de la 2.1.3 y la obligación de ofrecer el código fuente correspondiente de la GPL.
3. **La pantalla de Licencias y los textos completos de terceros en el APK** (`cargo-about` y `third_party_licenses.py`). El dictamen de EgtKorin (§4.8) encontró que faltaban, y Clavero puede tener la misma carencia.
4. **Las cabeceras SPDX con la remisión a los términos del §7**, comprobadas por un script.
5. **La alineación de versiones de Android:** compileSdk 37.2, targetSdk 37, build-tools 37.0.0, Compose BOM 2026.12.00 y JDK 21.
6. **El SDK y el NDK descargados como zips con SHA-256 fijado**, en lugar de `sdkmanager`.
7. **Más comprobaciones del APK:** `zipalign -c -P 16`, la puerta de esquemas de firma, la compilación reproducible y el emulador de 16 KB (sirve también para el canario de la §9.4).
8. **Los avisos de seguridad:** en `deny.toml`, `unmaintained` y `unsound`, y una revisión semanal; para Maven, la revisión OSV semanal.
9. **El `compile_error!` contra `panic = "abort"` y `rust-version`.**
10. **Lo que no se alinea y por qué:** minSdk, las claves de firma, el puente con códigos y `RegisterNatives`, los formatos y la estructura de carpetas. Entre las apps instaladas no hay ningún conflicto. Hay dos fricciones leves que se resuelven en EgtKorin, así que son decisión del dueño (§8).

---

## 1. Toolchain y versiones

| Elemento | Clavero (CL) | EgtKorin (EK) | Veredicto |
|---|---|---|---|
| Rust | `1.100.1`, perfil `minimal`, con los 3 *targets* en el propio archivo (`nucleo/rust-toolchain.toml:2-5`) | `1.100.1` (`core/rust-toolchain.toml:4`); los *targets* los añade la CI. EK-main estaba en 1.97 | Compatible |
| Edición | 2024 (`nucleo/Cargo.toml:4`) | 2024 (workspace, `core/Cargo.toml`) | Compatible |
| MSRV | Sin declarar (el diseño, §7.1, dice que es «la fijada») | `rust-version = "1.100"` (`core/Cargo.toml:12`) | Alineable: añadir `rust-version = "1.100"` en `nucleo/Cargo.toml` |
| `panic` | `unwind` (`nucleo/Cargo.toml:54`) | `unwind`, con su porqué (`core/Cargo.toml:13-22`) | Compatible |
| Perfil de release | `overflow-checks = true`, `lto = "fat"`, `codegen-units = 1`, `strip = "symbols"`, `opt-level = 3` (`nucleo/Cargo.toml:53-60`); `opt-level = 3` en dev solo para `twofish`, `argon2` y `blake2` | Los valores por defecto (sin LTO ni `strip`) | Diferente; Clavero es más estricto y no baja |
| 16 KB al enlazar | Variables `CARGO_TARGET_*_RUSTFLAGS` desde Gradle y la CI, más `--remap-path-prefix` (`gradle/nucleo.gradle.kts:57-64`) | `core/.cargo/config.toml` por *target*, y Gradle borra `RUSTFLAGS` (`android/app/build.gradle.kts`, `cleanCargoEnvironment`) | Diferente pero equivalente. La de Clavero además quita las rutas de la máquina (FA0-09). Se queda |
| NDK | 30.0.16248370 (`gradle/nucleo.gradle.kts:32`; CI `build-apk.yml:99`) | 30.0.16248370 (`android/sdk-versions.properties:20`) | Compatible |
| cargo-ndk | 4.1.2 (`build-apk.yml:98`) | 4.1.2 (`sdk-versions.properties:25`) | Compatible |
| `--platform` de cargo-ndk | 26 (`nucleo.gradle.kts:71`) | `minSdk` (34) | Diferente por el minSdk (abajo) |
| AGP / Kotlin / Gradle | 9.5.3 / 2.5.0 / 9.9.3 con `distributionSha256Sum` `4f2135b7…` (`gradle/libs.versions.toml:2-3`, `gradle/wrapper/gradle-wrapper.properties:3-4`) | Las mismas, con la misma suma (`android/gradle/libs.versions.toml`, `android/gradle/wrapper/gradle-wrapper.properties`) | Compatible |
| compileSdk | `37` (`app/build.gradle.kts:29`; la CI instala `platforms;android-37.0`, `build-apk.yml:105`) | 37 con menor 2 (`android-37.2` r02, `sdk-versions.properties:4-8`) | Alineable: pasar a 37.2 (`compileSdk { version = release(37) { minorApiLevel = 2 } }`), que hace falta para Compose 1.13 |
| targetSdk | **36** (`app/build.gradle.kts:35`) | 37 (`sdk-versions.properties:7`) | Alineable con coste: `CLAUDE.md` pide repetir en el móvil «¿Filtrada?» y «Comprobar filtraciones» en cada subida (N-04), además de revisar los cambios de conducta de la API 37 |
| minSdk | 26 (`app/build.gradle.kts:34`) | **34** (`sdk-versions.properties:10`; README: «Requiere Android 14 o posterior», decisión del dueño del 11-12-2026) | **No alineable.** Subirlo dejaría sin actualizaciones a quien usa Android 8 a 13 y tiene la bóveda en Clavero. Clavero publica en Play, y la regla «no romper datos existentes» lo desaconseja |
| build-tools | Sin fijar: lo que elija AGP. La CI usa `build-tools/36.0.0/apksigner` o la más alta (`build-apk.yml:193-195`) | 37.0.0, fijado con su SHA-256 (`sdk-versions.properties:11`) | Alineable: `buildToolsVersion = "37.0.0"` y la ruta fija en la CI |
| Compose BOM | 2026.09.00 (`gradle/libs.versions.toml:9`) | 2026.12.00 | Alineable. `libs.versions.toml:8` pide repetir la prueba de Gboard (`NoLearningInput`) al subir Compose |
| activity, lifecycle, coroutines, junit | 1.13.0, 2.11.1, 1.11.0, 4.13.2 | Las mismas | Compatible |
| JDK | 17 (`app/build.gradle.kts:94-95, 114`; CI `java-version: 17`, `build-apk.yml:91`) | 21 (`jvmToolchain(21)`, `android/app/build.gradle.kts:161`; CI `"21"`) | Alineable: compilar con JDK 21 y dejar `jvmTarget` en 17. Riesgo bajo; hay que medir el `maxHeapSize = "1g"` de los tests (`app/build.gradle.kts:266-269`, que menciona JDK 17) |
| Cómo se instala el SDK y el NDK | `sdkmanager` del *runner* con la versión fijada (`build-apk.yml:99, 105`). `sdkmanager` comprueba SHA-1, pero Clavero no fija ninguna suma propia | `scripts/android-sdk.sh` y `build-tools.sh` descargan los zips de dl.google.com y fallan si el SHA-256 no coincide (`sdk-versions.properties:12-22`). Sin `sdkmanager` ni la carpeta `licenses/` | Alineable, y **EgtKorin lo hace mejor**. Coste medio: un script y un `.properties`, y que `nucleo.gradle.kts` lea el NDK de ahí. Riesgo: la caché de la CI |
| Linters de Kotlin | Solo `lint` | detekt 1.23.8 y ktlint (plugin 15.0.0, CLI 1.8.0) | Diferente. Adoptarlos supone un cambio de estilo grande en unos 620 archivos. No se recomienda ahora |

## 2. Arquitectura del puente

| Elemento | Clavero | EgtKorin | Veredicto |
|---|---|---|---|
| Mecanismo | Crate `jni` 0.22.4 a mano, sin UniFFI (decisión L-1: UniFFI es MPL-2.0) | `jni` 0.22.4 a mano, sin UniFFI «por licencias» (EK-main `docs/superpowers/specs/2026-12-04-egtkorin-v1-design.md`, §12) | **Compatible:** la misma decisión, por el mismo motivo |
| Registro de las funciones nativas | `RegisterNatives` en `JNI_OnLoad`. La `.so` solo exporta `JNI_OnLoad`, y la CI lo comprueba (`scripts/nucleo/comprobar-so.sh`, paso 3) | Símbolos `Java_io_github_egt17baa_egtkorin_core_KorinNative_*` con `#[unsafe(no_mangle)]` (`core/crates/korin-jni/src/lib.rs:418-481`) y reglas `-keep` de R8 | No alineable hacia EgtKorin: Clavero expone menos (§7.2 del diseño 3.0) |
| Errores | Un `Codigo` numérico, y una única `NucleoException(int)`. Los textos viven en Kotlin (`nucleo/src/jni.rs:1-95`; diseño §3: «Rust devuelve códigos, nunca frases») | `KorinException(String)` con el mensaje en inglés (EK-main `docs/formats.md:395-405`) | No alineable: es una regla de Clavero |
| *Panic* | `catch_unwind` en cada entrada (`jni.rs:46-74`), y un *hook* de *panic* vacío en `JNI_OnLoad` (`jni.rs:715-716`): nada sale a `stderr` ni a `logcat` | `catch_unwind` doble (`with_env` y `entry`), con el mensaje fijo `internal error (panic in native code)` y sin *hook* | Compatible en lo esencial. Clavero es más estricto con el *hook* |
| Guarda de compilación | **No tiene** un `compile_error!` si `panic = "abort"` | `#[cfg(panic = "abort")] compile_error!(…)` (`korin-jni/src/lib.rs:93`) y otro para una feature de test en Android (`lib.rs:99`) | **EgtKorin lo hace mejor.** Añadir en `nucleo/src/lib.rs` `#[cfg(panic = "abort")] compile_error!("clavero_nucleo necesita panic = \"unwind\" (§7.2)");`. Coste mínimo y sin riesgo. Las features de test ya las caza la CI de Clavero por sus marcadores (`comprobar-so.sh`, paso 2) |
| Memoria agotada | `try_reserve` y `SinMemoria` sin abortar (`nucleo/src/prim/mod.rs:10-11`; `prim/kdf.rs:5`) | Lo acepta: «allocation failure still aborts» (`core/Cargo.toml:21`), con reservas pequeñas | Diferente. Clavero se queda con lo suyo, porque guarda secretos |
| Asignador global | Pone a cero cada bloque al liberarlo, en todas las compilaciones (`nucleo/src/asignador.rs`) | Contador solo en la `.so` de depuración (`korin-jni/src/heap.rs`, feature `heap-stats`) | Diferente: sirven para cosas distintas |
| Secretos en el puente | `Get*ArrayRegion` a memoria que se borra; nunca `Get*ArrayElements` ni `jstring` (`jni.rs:1-10, 100-130`) | Lectura por trozos de 64 KiB para hashear sin copiar (EK-main `formats.md:383-392`) | Compatible en la técnica (`GetByteArrayRegion` por trozos) |
| Carga | `System.loadLibrary("clavero_nucleo")` (`app/.../nucleo/Nucleo.kt:40`), con un error claro si falta la ABI (`NUCLEO_ABI`) | `NativeLoader` y `System.loadLibrary("korin_jni")` | Compatible. Los nombres son distintos y no chocan (§7) |
| ABIs | arm64-v8a, armeabi-v7a, x86_64. La CI **exige** además `lib/x86/` de AndroidX, para que un móvil x86 de 32 bits instale y vea `NUCLEO_ABI` (`build-apk.yml:174-178`, Ruling de la tarea 0.6) | Las mismas tres, con `abiFilters` exacto para que nunca haya un `lib/x86/` sin el motor (`android/app/build.gradle.kts:25-35, 93`) | Diferente a propósito: cada una decidió lo contrario por su motivo. No se cambia sin reabrir el Ruling de la 0.6 |
| Comprobación de la `.so` | `comprobar-so.sh`: alineación LOAD ≥ 0x4000, marcadores de features de test, nada de `liblog`/`__android_log`, solo `JNI_OnLoad`, sin rutas de la máquina, features por defecto e instrucciones AES/PMULL en arm64 | `check_apk_native.sh`: `zipalign -c -P 16 -v 4` del APK, LOAD ≥ 0x4000 y las ABIs exactas (`scripts/check_apk_native.sh:5-52`), más `check_apk_engine.py` (la `.so` no cambia al firmar) | Alineable en parte. Clavero **no comprueba el `zipalign -c -P 16` del APK**: añadirlo cuesta poco |
| Prueba en el dispositivo | No hay en la CI: la `.so` la prueba el dueño en su móvil. El canario (§9.4) está por decidir | Emuladores API 34, 37.0 y 37.2 `ps16k`, con `getconf PAGE_SIZE` comprobado (`.github/workflows/android.yml:547-690`) | Alineable, coste medio: el trabajo de emulador de EgtKorin daría a Clavero la prueba con 16 KB y un sitio para el canario |
| Tests de la JVM con la `.so` del ordenador | `cargoHost`: `cargo build` de dev con `test-rng` y `java.library.path` (`nucleo.gradle.kts:10-28`) | `buildHostKorinJni`: `cargo build --release` | Compatible en la idea |

## 3. Dependencias, `deny.toml` y avisos de seguridad

**Crates en común.** Hay 49 nombres en los dos `Cargo.lock`, **todos con la misma versión**. Entre ellos están `jni` 0.22.4, `jni-sys` 0.4.1, `sha2` 0.11.3, `digest` 0.11.3, `getrandom` 0.4.4, `zeroize` 1.9.2, `log` 0.4.35, `libc` 0.2.191, `proptest` 1.12.0, `thiserror` 2.0.21 y `hybrid-array` (comparación hecha con los dos `Cargo.lock`). En EK-main, `sha2` era 0.10.

**Solo en Clavero:** las primitivas de RustCrypto (`aes-gcm`, `chacha20poly1305`, `twofish`, `serpent`, `camellia`, `argon2`, `scrypt`, `pbkdf2`, `hkdf`, `hmac`, `sha1`, `sha3`, `blake2`, `blake3`, `subtle`).

**Solo en EgtKorin:** `ed25519-compact`, `serde`/`serde_json`, `zip` (=9.9.0), `flate2`, `zlib-rs`, `rustix` y `hex`.

| `deny.toml` | Clavero (`nucleo/deny.toml`) | EgtKorin (`core/deny.toml`) |
|---|---|---|
| Licencias permitidas | Apache-2.0, Apache-2.0 WITH LLVM-exception, MIT, BSD-2/3, ISC, Unicode-3.0 (`:15-23`), umbral 0,93 | MIT, Apache-2.0, BSD-2/3, ISC, **Zlib, 0BSD**, Unicode-3.0, umbral 0,9 |
| GPL propia | — (hoy `license = "Apache-2.0"`, `nucleo/Cargo.toml:5`) | `exceptions`: GPL-3.0-only solo para `korin-core`, `korin-cli` y `korin-jni`, nunca en la lista global (`core/deny.toml:10-14`) |
| Grafo | Solo los *targets* Android, `exclude-dev = true` (`:5-9`) | Todo el grafo, incluidas las dependencias de desarrollo |
| Avisos | `yanked = "deny"` | `yanked = "deny"`, `unmaintained = "all"`, `unsound = "all"` (`:17-19`) |
| *Bans* | Crates de red, TLS, `async` y registro, y `log` solo a través de `jni` (`:26-63`) | Ninguno |
| Orígenes | Solo crates.io, por URL (`:65-68`) | Sin registro ni git desconocidos |
| CI | `cargo deny --locked check` y `cargo audit` en cada PR (`build-apk.yml:350-356`) | `cargo-deny-action` en cada *push* y PR, y **los lunes** `check advisories` (`.github/workflows/core.yml`, `cron '17 3 * * 1'`), más el mismo en arm64 (`core-arm64`) |
| Licencias directas | `checkCrateLicenses` compara `NOTICE` con `cargo metadata` (`gradle/nucleo.gradle.kts:107-150`) y `barrido-cabeceras.sh` | `check_direct_licenses.py`: las dependencias directas solo MIT o Apache-2.0 |

**Veredicto:** diferente pero alineable. Clavero es más estricto en los *bans*, el grafo y los orígenes, y **no debe aflojar**. Conviene tomar de EgtKorin:
- `unmaintained = "all"` y `unsound = "all"`;
- una ejecución semanal `cargo deny check advisories` (un `schedule` en `build-apk.yml`). Coste bajo, pero sale en rojo sin que cambie nada en el repositorio cuando aparece un aviso nuevo, como en EgtKorin, donde es a propósito;
- con la GPL, la excepción por nombre `{ crate = "clavero_nucleo", allow = ["GPL-3.0-only"] }`, porque si no `cargo deny` fallaría con el propio crate.

**Zlib y 0BSD:** no se añaden a la lista mientras Clavero no tenga ningún crate con esas licencias (O-2 del Abogado).

**Maven.** Clavero solo tiene `verification-metadata.xml` y el resumen de sus cambios. EgtKorin tiene además `dependencies.yml`: una revisión semanal contra OSV de cada componente de `verification-metadata.xml` y de cada *Action* fijada (`scripts/gradle-advisories.py`), con excepciones razonadas (`android/advisory-exceptions.txt`). **EgtKorin lo hace mejor.** Coste medio: copiar o adaptar el script. Es código del mismo titular y, con las dos apps en GPL-3.0-only, se puede reutilizar con su cabecera.

**Licencias de Gradle:** Clavero usa jk1 `license-report` con `config/allowed-licenses.json` (`app/build.gradle.kts:147-151`) y EgtKorin, `app.cash.licensee` 1.14.1. Son diferentes, pero equivalentes en la función. Solo compensa cambiar si se adopta `third_party_licenses.py`, que lee el informe de `licensee` (§9).

## 4. Criptografía, formatos y claves

| Elemento | Clavero | EgtKorin | Veredicto |
|---|---|---|---|
| Hash | SHA-1/2/3, BLAKE2b y BLAKE3 (RustCrypto) | SHA-256 (`sha2` 0.11.3) | Compatibles: el mismo crate y la misma versión |
| Firmas | Ed25519 de RFC 8032 para `SGS1:`/`.sgsig` (hoy con Bouncy Castle; en la parte 2, `ed25519-dalek` 3, BSD-3, diseño §10) | Ed25519 con `ed25519-compact` 2.6.1 (MIT) para `manifest.json` | Compatibles en el estándar (RFC 8032). No se alinea el crate: `ed25519-compact` no está en la lista aprobada de Clavero (O-3: RustCrypto, dalek y `hpke`), y no hay ninguna necesidad de cambiarlo |
| Aleatorio | `getrandom` 0.4.4 (el del sistema; `test-rng` solo en los tests) | `getrandom` 0.4.4 | Compatible |
| Borrado | `zeroize` 1.9.2 en todo el núcleo y `Secreto<T>` | `zeroize` 1.9.2, indirecto (lo trae `zip`) | Compatible |
| Formatos | `SG1:`, `.sgenc`, `seguridad-vault` v2 a v4, `seguridad-backup` (`.sgbak`, que es un **ZIP**: `vault/Backup.kt:155, 272`), `SGK1:`, `SGM1:`, `SGS1:`/`.sgsig` | KFL2 (dominios), KHS1 (hashes), `manifest.json` y `manifest.sig` firmados con el prefijo `EgtKorin manifest v1\0` (EK-main `docs/formats.md:95-128`), `trackers.json` | **Sin solape.** Ninguna lee los archivos de la otra, y no debe: la firma de EgtKorin separa dominios a propósito, y los formatos de Clavero se leen para siempre y no cambian |
| Claves | La clave de subida a Play (certificado `746398EA…3DF9E`, `build-apk.yml:34`) y la clave de depuración pública | La clave de las listas (Ed25519, `data/keys/lists.pub` `a169380b…2080`), la clave de la APK (`7F:AA:6B:25…A5:58`) y la clave de prueba (entorno `prueba`) | No se comparten, y es lo correcto: son claves independientes con fines distintos (EK `docs/claves.md`, «Reglas comunes») |

**Relación de custodia.** EgtKorin guarda en Clavero sus secretos de firma. EK `docs/claves.md:10, 449-465` pide crear en Clavero la entrada «EgtKorin – clave de prueba de la APK», con el `.p12` como adjunto, la contraseña y el alias. Es la dependencia real entre las dos apps. Clavero ya la cumple: adjuntos de hasta el tope de la bóveda y campos ocultos.

**Una función posible para la 3.1 en adelante** (no se propone para la 3.0): que «Laboratorio de hashes» o «Firmar/verificar» de Clavero verificaran un `manifest.sig` de EgtKorin con su clave pública. Exigiría un formato de entrada nuevo (la clave en hex y el prefijo de contexto) y la aprobación del dueño y del Abogado. Hoy no aporta nada.

## 5. CI, firma, publicación y reproducibilidad

| Elemento | Clavero (`.github/workflows/build-apk.yml`) | EgtKorin (`android.yml`, `release.yml`, `core.yml` y `dependencies.yml`) | Veredicto |
|---|---|---|---|
| *Checkout* | `actions/checkout` fijado por SHA | Manual, porque el repositorio usa objetos de git **SHA-256** y `actions/checkout` no puede (`core.yml:24-35`) | No alineable ni necesario (§6) |
| *Actions* | Fijadas por SHA; `upload-artifact` v4 y `download-artifact` v4 | Fijadas por SHA; `upload-artifact` v7.0.2, `download-artifact` v8.0.2 y `wrapper-validation` v6.4.1 | Alineable: subir de versión las de artefactos. Clavero valida el *wrapper* con una suma fija (`build-apk.yml:85-86`), que es equivalente |
| Quién firma | AGP, con `signingConfig` y los secretos `SEGURIDAD_*` en el entorno `firma` (solo `main` y `v*`), y la huella comprobada con `apksigner`/`keytool` (`build-apk.yml:186-216, 688-708`) | Gradle compila **sin firmar**; un trabajo `sign` aparte (entorno `release`, solo `v*`, `release.yml:238`) firma con `apksigner` v2+v3 sin v1, sin NDK ni Gradle. `check_apk_cert.py` exige un firmante, v2 y v3, ni v1 ni v3.1, la huella fija (`scripts/check_apk_cert.py:31`) y la misma huella en el README | **EgtKorin aísla mejor la clave.** En Clavero, Gradle y los *build scripts* de los crates corren en el mismo trabajo que la clave; la `.so` se compila antes, sin secretos (`build-apk.yml:112-114`), lo que reduce el riesgo pero no lo quita. Alinear: compilar sin firmar y firmar en otro trabajo. Coste medio. El AAB de Play necesita firma JAR (`jarsigner`), así que la puerta de esquemas solo vale para el APK. Una puerta tipo `check_apk_cert.py`, que compruebe también la huella de `docs/PUBLICAR.md`, cuesta poco |
| Ensayo | — | `sign-dry-run`: firma con una clave desechable y comprueba que la puerta la acepta con su huella y la rechaza para publicar | Adoptable, coste bajo |
| Publicación | `release-apk` adjunta el APK a la *release* de la etiqueta con `softprops/action-gh-release` (`build-apk.yml:566-591`). Con «release immutability» activado, la `v2.1.3` se publicó a mano antes, quedó inmutable y sin APK (`CLAUDE.md`, 2.1.3) | `publish` crea la *release* **al final**, con `gh release create --verify-tag` (falla si ya existe: nunca sustituye), después de `sign` y `verify-signed` (`release.yml:620-651`). Adjunta el APK, su `.sha256`, `EgtKorin-X.Y.Z-source.tar.gz` (`git archive` del commit compilado), `LICENSE.txt` y `NOTICE.txt`, con las notas de la huella, la licencia y el código fuente (`release.yml:176-192, 643-651`) | **Adoptar.** Resuelve el «flujo de publicación con borrador» pendiente (`docs/PUBLICAR.md`, §2 y §3.7) y cumple el §6(d) de la GPL (§9). Coste medio; riesgo bajo si se prueba con un ensayo |
| versionCode | `github.run_number` (`app/build.gradle.kts:37`); `versionName` escrito a mano | Sale de la etiqueta: `major*10000 + minor*100 + patch` (`scripts/release_version.py`) | Alineable con cuidado: 3.0.0 daría 30000, por encima de los *run numbers* de hoy, así que se puede cambiar **una vez** y nunca volver atrás. Play exige que el número suba |
| Reproducibilidad | `--remap-path-prefix` en la `.so` y sin rutas de la máquina (FA0-09), pero ninguna comprobación de que dos compilaciones den el mismo APK | Trabajo `reproducible`: `git archive` en dos directorios con rutas de distinta longitud, dos `assembleRelease` y el mismo SHA-256 (`android.yml:429-520`) | **Adoptar**, coste medio. Ayuda a cumplir la GPL (código fuente correspondiente verificable) y a F-Droid, si algún día se quiere |
| `verification-metadata.xml` | Resumen de sus cambios en el PR | La CI lo regenera y exige `git diff --exit-code` | Alineable, coste bajo |
| Manifiesto | `scripts/check-manifest.sh --release` (B-2, `<uses-library>`) | `check_apk_manifest.py` con la lista exacta de permisos y de componentes exportados (`android/expected-permissions.txt`, `android/expected-exported.txt`) | Equivalentes. Clavero ya fija su diferencia con la 1.4.3 |
| `dependenciesInfo` | Por defecto (va en el APK y el AAB) | `includeInApk/Bundle = false` para F-Droid (`android/app/build.gradle.kts:135`) | Solo importa si Clavero va a F-Droid. Play lo usa: no cambiar sin decidirlo |

## 6. Convenciones del proyecto

| Elemento | Clavero | EgtKorin | Veredicto |
|---|---|---|---|
| Carpetas | `app/`, `nucleo/` y `jvm-check/` en la raíz | `android/` (proyecto Gradle), `core/` (workspace con 3 crates), `data/`, `fixtures/`, `LICENSES/` y `scripts/` | No alineable: mover `app/` rompe rutas en tests (`AppNameTest`, `SourceTextsTest` e `inputs` de `app/build.gradle.kts:270-292`), en la CI y en Maestro. Coste alto y ningún beneficio |
| Paquete | `namespace = "app.seguridad"`, distinto del `applicationId` (fijado por `AppNameTest`) | `namespace` igual al `applicationId` (`io.github.egt17baa.egtkorin`) | No alineable (regla de `CLAUDE.md`) |
| SPDX y copyright | **Ninguno** en el código | En todos los archivos fuente y de configuración: `SPDX-License-Identifier: GPL-3.0-only` y `Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.`, comprobados por `scripts/check_spdx_headers.py` | Alineable con la GPL (§9.4). Son unos **694 archivos** (`git ls-files` de `.kt/.kts/.rs/.py/.sh/.yml/.toml/.properties/.pro/.xml`; 620 en `app/src`) |
| `NOTICE` | Apache-2.0, con un bloque `--- crates ---` comprobado | GPL con los términos del §7 (§9.1) | Ver §9 |
| Idioma | Documentos en español; comentarios de Kotlin y de la CI en inglés; identificadores de Rust en español (`entrada`, `soltar`, `Codigo`); commits en español («3.0, parte 1: …») | Documentos en español; código, identificadores y commits en inglés (`docs(legal): …`, `fix(app): …`) | No compensa alinear |
| Proceso | superpowers: `docs/superpowers/{specs,plans,handoff}`, `sdd-*/progress.md`, el director, el Abogado al principio y al final | superpowers: las mismas tres carpetas; el Abogado en `docs/legal/dictamenes/` y el director con sus «decisiones» numeradas | Compatibles. Para buscar mejor, Clavero podría copiar dictámenes a `docs/legal/dictamenes/`, pero sus reglas apuntan a `sdd-*`. No se propone |
| Git | Objetos SHA-1 | Objetos **SHA-256** (`git rev-parse --show-object-format`) | No alineable: exigiría un repositorio nuevo, perder los hashes citados en todos los documentos y dejar `actions/checkout`. Se apunta |
| Privacidad | Solo el seudónimo Egt17baa y la dirección `noreply` (`CLAUDE.md`, «Privacidad del dueño») | Solo el seudónimo Egt17baa; certificado `CN=Egt17baa` | Compatible |
| `SECURITY.md` | Sí | Sí, con una sección «Claves de firma» para los avisos de revocación | Alineable: Clavero podría añadir esa sección, a coste mínimo |

## 7. Las dos apps en el mismo móvil

| Elemento | Clavero | EgtKorin | ¿Hay conflicto? |
|---|---|---|---|
| `applicationId` | `io.github.egt17baa.seguridad` (y `.pruebaabort`, que no se publica) | `io.github.egt17baa.egtkorin` (y `.prueba`) | No |
| `.so` | `libclavero_nucleo.so` | `libkorin_jni.so` | No (cada app tiene la suya) |
| Autoridad del `FileProvider` | `io.github.egt17baa.seguridad.compartir`, no exportado | Ninguna exportada (un *provider* nunca puede estar en `expected-exported.txt`) | No |
| Componentes exportados | Solo el lanzador (`AndroidManifest.xml:31-41`) | El lanzador; `ShareActivity` (SEND y SEND_MULTIPLE de `*/*`); y servicios y receptores de WorkManager y `profileinstaller`, protegidos (`android/expected-exported.txt`) | No. Al compartir una foto con «Compartir» de Clavero, EgtKorin aparece en el selector y solo puede analizarla en modo lectura. No hace falta nada |
| Permisos | `INTERNET` y `CAMERA` | `INTERNET`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE(_SPECIAL_USE)`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `WAKE_LOCK`, `QUERY_ALL_PACKAGES`, `REQUEST_DELETE_PACKAGES` y `MANAGE_EXTERNAL_STORAGE` (`expected-permissions.txt`), más un `VpnService` (solo DNS) | No hay conflicto, pero sí relación (abajo) |
| Firmas | Certificados distintos | — | Ningún permiso de firma ni `sharedUserId` en común. Ninguna puede llamar a la otra con privilegios. Bien así |
| `allowBackup` y `taskAffinity` | `false` y `""` | `false` y `""` | Iguales |

**Cómo se ven una a la otra:**
- **El filtro DNS de EgtKorin.** Con la VPN encendida, la consulta DNS de `api.pwnedpasswords.com` (para «¿Filtrada?» y «Comprobar filtraciones» de Clavero) pasa por el filtro. Hoy ese dominio no está en `data/never-block.txt` de EgtKorin, que sí protege `github.com` y `cloudflare-dns.com`. Si una lista lo incluyera algún día, Clavero diría que no hay red. El bloqueo de eMudhra y TLS de Clavero no se ven afectados, porque EgtKorin no descifra TLS en la v1. **Recomendación para el dueño:** añadir `api.pwnedpasswords.com` a `never-block.txt` de EgtKorin. Es un cambio en EgtKorin, así que lo decide él.
- **El antivirus de apps de EgtKorin.** Clavero no tiene accesibilidad, superposición, SMS ni administrador del dispositivo, así que no debería salir como «riesgo». Si se instaló desde el APK de GitHub, EgtKorin dirá «no ha podido comprobar que la instalara una tienda que reconoce» (EK `README.md`, «Límites conocidos»). Instalada desde Play, no. Que EgtKorin reconozca el certificado de Clavero sería un cambio en EgtKorin.
- **El antimalware de archivos de EgtKorin.** Con `MANAGE_EXTERNAL_STORAGE` puede leer en Descargas las copias `.sgbak` de Clavero, que son ZIP cifrados por dentro, y los `.sgenc`. Solo compara hashes y revisa los comprimidos, todo en el móvil. Riesgo: que una `.sgbak` grande (hasta 1 998 adjuntos; unos 110 MB como mucho, `Backup.kt:61-71`, corregido el 19-12-2026 con la nota del coordinador de EgtKorin, que lo midió) salte un tope del inspector de ZIP y aparezca como «riesgo». **No se cambia el formato de Clavero** (se lee para siempre). Hay que probarlo con las dos apps instaladas, y si sale ese falso positivo, se ajusta en EgtKorin (decisión del dueño).
- **Lo que Clavero exporta sin contraseña** (la exportación de la bóveda sin cifrar) también lo puede leer EgtKorin. Todo se queda en el móvil, y la política de privacidad de Clavero ya dice que ese archivo está sin cifrar.

## 8. Licencia (solo se anota; dictamina el Abogado)

- **EgtKorin:** es GPL-3.0-only desde el 11-12-2026 en su rama de trabajo, que llegará a `main` con la PR final de su v1. Lo anterior sigue con Apache-2.0 hasta el commit marcado con la etiqueta `apache-2.0-final` (`NOTICE:19-22`). Sus datos propios siguen con Apache-2.0 (`NOTICE:24-28`).
- **Clavero:** hoy es Apache-2.0 en `LICENSE`, `NOTICE:4`, `README.md:7`, `nucleo/Cargo.toml:5` y `CLAUDE.md` («la app se publica con licencia Apache-2.0»). El dueño decidió el 19-12-2026 que sea GPL-3.0-only desde la 3.0.
- **Compatibilidad:** todas las dependencias permisivas de Clavero (Apache-2.0, MIT, BSD, ISC, Unicode-3.0, Apache-2.0 WITH LLVM-exception) se pueden usar en una obra GPLv3. Con las dos apps en GPL-3.0-only y del mismo titular, el código de una se puede reutilizar en la otra.
- **Puntos para el Abogado:**
  1. **La EFF Long Wordlist con CC BY 3.0 US**, como *asset* del APK. Hay que confirmar que es compatible con la GPLv3 o que cuenta como un agregado de datos.
  2. **Los contornos de Liberation Serif Bold (OFL 1.1)** en el icono (`README.md:9`).
  3. **La frase de `CLAUDE.md`** «nada copyleft… compatible con Apache-2.0», que habrá que reescribir: las dependencias siguen siendo solo permisivas, pero la obra pasa a ser GPL.
  4. **Google Play:** el AAB se distribuye desde Play, y el código fuente correspondiente tiene que ofrecerse igual (enlace a la etiqueta en la ficha y en la pantalla de Licencias).
  5. **La titularidad.** Los autores de los commits de Clavero son solo Egt17baa y el asistente; no hay contribuciones de otras personas (`git log --format=%an`). El análisis de EgtKorin (dictamen §4.1) se aplica igual.

## 9. Cómo lo hace EgtKorin: modelo para el paso de Clavero a GPL-3.0-only

Base: el dictamen `docs/legal/dictamenes/2026-12-11-cambio-a-gpl-3.0-only.md` de EK (1 006 líneas) y los commits `0378c9b`, `5dc873b`, `8a8e94c`, `dd1f24a`, `5238ecb`, `2e1e30d`, `eca849b` y `01d4a4e`.

### 9.1 Los archivos
- **`LICENSE`:** el texto literal de la GPLv3 de la FSF, **sin tocar**, para que GitHub y las herramientas lo reconozcan (dictamen §4.7).
- **`NOTICE`** (EK `NOTICE:1-51`), en este orden:
  1. el aviso de copyright `Copyright (C) 2026 Egt17baa`;
  2. «version 3 of the License only (SPDX: GPL-3.0-only)»;
  3. la ausencia de garantía (§15 a §17) y dónde ver la licencia (el archivo y la app);
  4. el código fuente: «The Corresponding Source of each app release vX.Y.Z is its tag and the source archive attached to it»;
  5. lo anterior sigue con Apache-2.0 hasta la etiqueta `apache-2.0-final`;
  6. los datos propios siguen con Apache-2.0;
  7. dónde están los textos completos de terceros;
  8. los **términos adicionales del §7**: (b) conservar los avisos, (c) no falsear el origen y marcar las versiones modificadas, (d) no usar «Egt17baa» ni el nombre de la app para promocionar versiones modificadas, (e) sin derechos de marca. Sin (a) ni (f) (dictamen §4.7);
  9. los avisos de terceros, los de solo desarrollo y los de datos.
- **`LICENSES/`:** `Apache-2.0.txt` (para los datos propios y los componentes Apache), `third-party-rust.txt` (979 líneas) y `third-party-android.txt` (408 líneas), con los textos completos y las líneas de copyright de cada componente.

### 9.2 Las herramientas y las comprobaciones
- **`scripts/third_party_licenses.py`.** Genera, y con `--check` comprueba, los dos `third-party-*.txt`:
  - el de Rust, con el JSON de `cargo-about` 0.9.3 (`core/about.toml`: solo los *targets* Android, sin dependencias de compilación ni de desarrollo, y la GPL solo para los crates propios);
  - el de Android, con el informe de `licensee` y `android/third-party-notices/` para lo que no es Apache.

  La CI falla si lo confirmado no coincide con lo generado.
- **`scripts/check_direct_licenses.py`:** las dependencias directas solo MIT o Apache-2.0, o una disyunción que las ofrezca.
- **`scripts/check_spdx_headers.py`:** cabecera de dos líneas en cada archivo, con excepciones por nombre (datos propios con Apache, los archivos de Gradle y el `verification-metadata.xml` generado). Así una rama tardía no vuelve a meter Apache.
- **`scripts/check_notice_covers.py`:** `NOTICE` atribuye cada fuente de las listas que lo pide. En Clavero, lo equivalente es que `NOTICE` cubra las listas de palabras.
- **`deny.toml` y `about.toml`:** la GPL-3.0-only solo para los crates propios, **por nombre**, nunca en la lista global (EK `core/deny.toml:10-14`).

### 9.3 La app
- **La tarea `copyNotice`** (EK `android/app/build.gradle.kts:534-544, 624`) copia byte a byte `NOTICE`, `LICENSE` y `LICENSES/*` a los *assets* de cada variante, y la CI los compara con `cmp`.
- **La pantalla de Licencias** (EK `ui/settings/LicensesScreen.kt`, `Notice.kt` y `LicensesViewModel.kt`) muestra las «Appropriate Legal Notices» del §0 y el §5(d):
  - la introducción (`licenses_intro`): software libre con GPL-3.0-only y sin garantía, en la medida que permita la ley (§15 y §16);
  - la versión;
  - «Código fuente de esta versión: <enlace>»;
  - el texto completo de la GPL, el de Apache y el `NOTICE` entero, que se puede seleccionar.

  `Notice` lee como mucho 256 KiB, con una decodificación estricta.

### 9.4 La publicación
- **En cada release** (EK `release.yml:176-192, 643-651`): `git archive` del commit compilado (`EgtKorin-X.Y.Z-source.tar.gz`, sin `export-ignore`), con `LICENSE.txt` y `NOTICE.txt` adjuntos. Las notas dicen «Licencia: GPL-3.0-only … Código fuente correspondiente: <tree/etiqueta> y el archivo adjunto (SHA-256 …)».
- **Regla:** no borrar nunca las etiquetas `v*` ni los archivos de fuentes publicados.

### 9.5 Lo que tendría que cambiar Clavero (propuesta para el director y el Abogado; nada se ha tocado)
1. **`LICENSE`:** pasa a ser el texto literal de la GPLv3. Etiqueta `apache-2.0-final` en el último commit de `main` con Apache, que hoy es `0df4ac9` o el que preceda al PR del cambio. Se menciona en el README y en `NOTICE`.
2. **`NOTICE`:** la cabecera GPL, con los términos (b) a (e) del §7. Clavero ya tiene en el README la cláusula del nombre y del icono (`README.md:9`), que encaja en (d) y (e). Se conserva el bloque `--- crates ---` que comprueba `checkCrateLicenses`.
3. **`nucleo/Cargo.toml`:** `license = "GPL-3.0-only"`. En `nucleo/deny.toml`, la excepción por nombre para `clavero_nucleo`.
4. **Los textos completos de terceros.** Clavero lleva hoy textos genéricos (`app/src/main/assets/licenses/`: `apache-2.0.txt`, `mit-rust.txt`, `bsd-3-clause-subtle.txt`…). El Abogado tiene que comprobar si reproduce el aviso de copyright de **cada** crate MIT y BSD, que es lo que el dictamen de EgtKorin (§4.8) encontró que faltaba. Si no lo hace, adoptar `cargo-about` y un generador como `third_party_licenses.py`, comprobado en la CI. Esta herramienta se puede integrar con `checkCrateLicenses` y `CrateLicensesTest`.
5. **El *asset* `LICENSE`** (la GPL) junto a `NOTICE`, copiado byte a byte, y en la pantalla de Licencias (`ui/screens/LicensesScreen.kt`): la introducción GPL sin garantía, la versión y el enlace al código fuente de esa versión. Son textos visibles, así que el Abogado los revisa al principio y al final.
6. **Las cabeceras SPDX y de copyright** en unos 694 archivos, con un `check_spdx_headers.py`, o un test de la JVM si se prefiere Kotlin para seguir el estilo de `SourceTextsTest`. **Riesgo:** los tests que leen el código fuente sin comentarios no deberían verse afectados, pero hay que pasar la suite entera.
7. **La publicación:** `gh release create` al final, con `Clavero-X.Y.Z-source.tar.gz`, `LICENSE.txt` y `NOTICE.txt` (punto de la §5). En la ficha de Play y en la política de privacidad, la mención de la licencia y del código fuente (Abogado).
8. **`CLAUDE.md`, «Reglas del proyecto»:** reescribir la frase de las licencias (§8, punto 3).

## 10. Lo que EgtKorin hace mejor y Clavero podría adoptar (por valor y coste)

1. La publicación con `gh release create` al final y el archivo de fuentes (§5 y §9.4). **Alto valor, coste medio.**
2. Los textos completos de terceros generados y comprobados (§9.2). **Alto valor, en cuanto haya GPL.**
3. El `compile_error!` contra `panic = "abort"` y `rust-version` (§1 y §2). **Coste mínimo.**
4. `zipalign -c -P 16` en el APK (§2). **Coste bajo.**
5. `unmaintained` y `unsound`, y la revisión semanal de avisos de cargo-deny (§3). **Coste bajo.**
6. La revisión OSV semanal de Maven y de las *Actions* (§3). **Coste medio.**
7. El SDK, el NDK y build-tools descargados con SHA-256 fijado (§1). **Coste medio.**
8. Firmar en un trabajo aparte, con la puerta de esquemas y de huella y el ensayo con una clave desechable (§5). **Coste medio.**
9. La compilación reproducible comprobada (§5). **Coste medio.**
10. El emulador con páginas de 16 KB en la CI, que valdría también para el canario de la §9.4 (§2). **Coste medio o alto** (tiempo de CI).
11. La sección «Claves de firma» en `SECURITY.md` (§6). **Coste mínimo.**

## 11. Lo que no se alinea, y por qué

- **minSdk 34:** dejaría fuera a usuarios de Clavero con una bóveda.
- **Las claves y certificados de firma:** cambiarlos rompe las actualizaciones; la clave de subida es la de Play.
- **El puente con mensajes en texto y `Java_*` exportados:** van contra las reglas de Clavero (códigos, no frases; superficie mínima; secretos).
- **Que la memoria agotada aborte:** Clavero da `SinMemoria` para no dejar secretos sin borrar.
- **Los formatos:** son de las dos apps y se leen para siempre.
- **Las carpetas, el paquete Kotlin, los objetos de git SHA-256 y el idioma de los commits:** cuestan mucho y no aportan nada.
- **Quitar `lib/x86/`:** el Ruling de la tarea 0.6 de Clavero lo exige.
- **Zlib y 0BSD en `deny.toml`:** no se añaden sin un crate que lo pida y sin el Abogado.

## 12. Lo que Clavero hace mejor (para el dueño; no se propone tocar EgtKorin)

- **La `.so` exporta solo `JNI_OnLoad`** (con `RegisterNatives`) y la CI lo comprueba. No lleva `liblog`, rutas de la máquina (`--remap-path-prefix`) ni marcadores de test.
- **El perfil de release** con LTO fat, `overflow-checks`, `strip` y `codegen-units = 1`.
- **Un *hook* de *panic* vacío** (nada a `stderr`).
- **`try_reserve`** en las reservas grandes.
- **En `deny.toml`:** *bans* de red y de registro, `exclude-dev`, solo los *targets* Android y orígenes por URL.
- **`cargo audit`, además de `cargo deny`, en cada PR, y Miri** en el asignador y los secretos.
- **La comprobación de las instrucciones AES/PMULL** en la `.so` de arm64.
- **Para el uso conjunto:** añadir `api.pwnedpasswords.com` a `data/never-block.txt` de EgtKorin, y, si se quiere, que EgtKorin reconozca el certificado de Clavero (`746398EA…3DF9E`) para no mostrar el motivo «tienda no reconocida» cuando Clavero viene de GitHub (§7).

## Revisión experto-seguridad-cripto
- **Las primitivas compartidas son las mismas versiones** (`sha2` 0.11.3, `getrandom` 0.4.4, `zeroize` 1.9.2: los dos `Cargo.lock`). No se propone compartir claves ni formatos (§4): la firma de las listas lleva separación de dominios (EK-main `docs/formats.md:97-101`), y mezclarla con Clavero la debilitaría.
- **Ed25519:** se mantiene `ed25519-dalek` (O-3); `ed25519-compact` no está en la lista aprobada.
- **El aislamiento de la clave de firma** de EgtKorin (§5) reduce lo que un *build script* comprometido podría leer. En Clavero, la mitigación es parcial: la `.so` se compila sin secretos (`build-apk.yml:112-114`), pero Gradle corre con la clave.
- **Ningún cambio propuesto toca un formato ni un secreto.** El `compile_error!` refuerza §7.2 (un `abort` cerraría con los secretos sin borrar).

## Revisión Ingeniero Móvil Senior
- **Subir targetSdk 36 → 37 y compileSdk 37 → 37.2** exige las pruebas en el móvil de N-04 y la prueba de Gboard al subir Compose (`gradle/libs.versions.toml:8`).
- **minSdk 26** se mantiene.
- **Las dos apps instaladas a la vez no chocan** en `applicationId`, autoridades, nombres de `.so` ni componentes exportados (`AndroidManifest.xml:31-60`; EK `android/expected-exported.txt`).
- **El falso positivo posible** de `.sgbak` en el inspector de ZIP de EgtKorin hay que probarlo en un dispositivo con las dos apps.
- **El trabajo de emulador `ps16k`** es la manera razonable de llevar a la CI la prueba de 16 KB y el canario.

## Revisión Doctor Rust PhD
- **Compatibles:** `nucleo/rust-toolchain.toml:2` y EK `core/rust-toolchain.toml:4` (1.100.1), y la edición 2024. Falta `rust-version` en `nucleo/Cargo.toml`.
- **Falta en Clavero el `#[cfg(panic = "abort")] compile_error!`** (EK `korin-jni/src/lib.rs:93`); `nucleo/src/lib.rs` no lo tiene.
- **`deny.toml`:** añadir `unmaintained`/`unsound = "all"` y la excepción por nombre para la GPL propia (EK `core/deny.toml:10-19`).
- **`cargo-about`**, como herramienta de compilación con su versión fijada, para los textos de terceros.
- **Las diferencias del puente** (`RegisterNatives`, códigos, `try_reserve` y el asignador que pone a cero) son decisiones de diseño de Clavero que no se deben deshacer para parecerse a EgtKorin.

## Textos para el Abogado Digital (revisión final)
- **Los textos nuevos de la licencia:** `NOTICE` (cabecera GPL y términos (b) a (e) del §7), el README («Licencia» y «Nombre»), la introducción, la versión y el «Código fuente de esta versión» de la pantalla de Licencias, las notas de la *release* («Licencia: GPL-3.0-only … Código fuente correspondiente …»), y las menciones en la ficha de Play y en `docs/privacidad.html`.
- **Las preguntas abiertas de la §8:** la EFF con CC BY 3.0 US; la OFL del icono; la frase de licencias de `CLAUDE.md`; el código fuente correspondiente para lo que se distribuye por Play; y si faltan avisos de copyright de terceros en el APK (§9.5, punto 4).
