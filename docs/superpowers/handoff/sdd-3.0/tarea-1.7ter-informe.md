# Clavero 3.0, parte 1, tarea 1.7 ter: la alineación del núcleo con EgtKorin (informe del implementador)

Fecha: 19-12-2026. Rama `ccr-ad702c64-hbv0n0`, desde `5ee986d` («el repaso de la ronda de la 1.7 bis»). Dos commits, en local, sin subir (los sube el controlador):

1. `2daf7b9` «3.0, parte 1: los Info del repaso de la 1.7 bis» (Ruling del controlador: Info-1 a Info-4 de `tarea-1.7bis-revision.md`, último apartado, al principio de la 1.7 ter).
2. El commit de este informe, «3.0, parte 1: la alineación del núcleo con EgtKorin» (`director-1.7-y-plan.md`, parte C, filas 1 a 3, y RP-21).

Leído: `CLAUDE.md`; `experto-seguridad-cripto/SKILL.md`; `doctor-rust`, `seguridad-cripto-rust` y `rust-movil`; `director-1.7-y-plan.md` (§1, parte C y las revisiones), `compatibilidad-egtkorin.md` (§1 a §3) y `tarea-1.7bis-revision.md`. EgtKorin en `093ad8b`, solo lectura: `core/Cargo.toml:12` (`rust-version = "1.100"`), `core/crates/korin-jni/src/lib.rs:85-103` (la guarda y su comentario) y `core/deny.toml:16-19`. No se ha tocado nada de EgtKorin.

## 1. Commit 1: los Info del repaso de la 1.7 bis

| Info | Cambio | Evidencia |
|---|---|---|
| Info-1 | `en()` compara cada extensión y cada nombre **entero** con cada palabra de su lista, nunca por subcadena entre espacios. «x.md txt», «license notice» y «y.kt md» caen en «a kind of file this check does not know» | `scripts/check-cabeceras.sh:60-67` |
| Info-2 | Un archivo de las listas que llevan cabecera falla con un NUL en sus cinco primeras líneas. La lectura de la cabecera sigue quitando los NUL (`:95`), para que `bash` no avise con los binarios; la comprobación va después de clasificar, así que los tipos sin cabecera (`.jar`, `.keystore`…) no se miran | `:137-142` |
| Info-3 | La etiqueta se busca en minúsculas (`etiqueta`, `:34`) sobre `${l,,}`, y el resto de la línea se corta en la misma posición del original. Un segundo SPDX en otra caja también cuenta. La cabecera misma sigue siendo exacta (`:143-151`) | `:98-115` |
| Info-4 | «…pero ninguno puede declarar otra licencia SPDX, y la CI falla con un tipo de archivo que no conoce, hasta que se clasifica.» (texto provisional para el Abogado) | `CLAUDE.md:224` |
| Tests | `laComprobacionDeCabecerasComparaExtensionesYNombresEnteros`, `laComprobacionDeCabecerasFallaConUnNulEnLaCabecera`, `laEtiquetaSpdxSeBuscaSinDistinguirMayusculas` y la frase nueva en `claudeMdLlevaLaReglaNuevaYLaDeEgtKorin` | `LicenciaGplTest.kt:183`, `:479-509` |

**TDD.** Con los tests escritos y el script sin cambiar: `LicenciaGplTest` 29 tests, **4 fallos** (los tres nuevos y la frase de `CLAUDE.md`). Además, cada caso por separado contra el script anterior (`git show HEAD:scripts/check-cabeceras.sh`) y el nuevo, en un repositorio temporal:

```
== viejo.sh                                          == check-cabeceras.sh
'x.md txt'        espera falla -> pasa   DISTINTO    -> falla OK
'license notice'  espera falla -> pasa   DISTINTO    -> falla OK
'y.kt md'         espera falla -> falla  OK          -> falla OK   (guarda: ya fallaba)
'mi nota.md'      espera pasa  -> pasa   OK          -> pasa  OK
'n.kt' (NUL en la cabecera)    -> pasa   DISTINTO    -> falla OK
'o.kt' (NUL en la línea 4)     -> pasa   DISTINTO    -> falla OK
'p.xml' (NUL en la línea 3)    -> pasa   DISTINTO    -> falla OK
'q.kt' (NUL en la línea 7)     -> pasa   OK          -> pasa  OK
'r.jar' (binario, sin cabecera)-> pasa   OK          -> pasa  OK
's.md' (spdx-… en minúsculas)  -> pasa   DISTINTO    -> falla OK
't.kt' (Spdx-… en la línea 3)  -> pasa   DISTINTO    -> falla OK
'v.kt' (cabecera en minúsculas)-> falla  OK          -> falla OK   (guarda: ya fallaba)
'w.md' (otra caja, GPL-3.0-only)-> pasa  OK          -> pasa  OK
```

Después: `LicenciaGplTest` 29 tests, 0 fallos; `bash scripts/check-cabeceras.sh` sobre el repositorio, «544 files with the GPL-3.0-only header; 561 tracked files left out by name», salida 0 (los mismos números que tras la ronda de la 1.7 bis).

## 2. Commit 2: la alineación del núcleo (parte C, filas 1 a 3)

| Fila | Cambio | Evidencia |
|---|---|---|
| 1 | `#[cfg(panic = "abort")] compile_error!(…)` antes de los módulos, con el porqué en la documentación del crate («Estrategia de *panic*»: `catch_unwind` no atrapa nada con `abort`, no corre ningún `Drop` y los secretos se quedan sin borrar; diseño §7.2). El mensaje nombra `panic = "unwind"`, §7.2 y `[profile.release]` | `nucleo/src/lib.rs:5-16`, `:27-32`; perfil `nucleo/Cargo.toml:58-59` |
| 2 | `rust-version = "1.100"`, la versión menor de `rust-toolchain.toml` (1.100.1), como `core/Cargo.toml:12` de EgtKorin | `nucleo/Cargo.toml:7-9` |
| 3 | `unmaintained = "all"` y `unsound = "all"` en `[advisories]`, con su comentario. Nada más cambia: `[graph]` (los tres *targets* Android y `exclude-dev`), `[licenses]` (ni Zlib ni 0BSD), `[bans]` y `[sources]` quedan igual | `nucleo/deny.toml:13-19` |
| Tests | `unPanicConAbortNoCompila` (la guarda, una sola, sin *feature*, antes del primer `pub mod`, con su mensaje; `panic = "unwind"` en el perfil y ningún `panic = "abort"`), `laVersionMinimaDeRustEsLaDelToolchain` (en `[package]` y igual a la menor del *toolchain*) y `cargoDenyRechazaLoAbandonadoYLoUnsound` (`[advisories]` exacto; `[graph]` y `[sources]` exactos; los *bans* de siempre; ni Zlib, 0BSD, MPL, GPL-2.0 ni LGPL en `[licenses]`) | `app/src/test/java/app/seguridad/nucleo/NucleoFuenteTest.kt:191-235` |

Las cabeceras de licencia de los cuatro archivos tocados siguen en sus dos primeras líneas (`check-cabeceras.sh`, abajo). `Cargo.lock` no cambia (`git status --short nucleo/Cargo.lock` vacío).

**TDD.** Con los tests escritos y el núcleo sin cambiar: `NucleoFuenteTest` 12 tests, **3 fallos** («rust-version in [package] expected:<1.100> but was:<null>», «lib.rs has #[cfg(panic = "abort")] compile_error!(…)», «expected:<[yanked = "deny", unmaintained = "all", unsound = "all"]> but was:<[yanked = "deny"]>»). Después, 12 de 12.

**El arnés de la prueba de cierre (tarea 1.6) no choca.** La *feature* `prueba-abort` cierra con `std::process::abort()` (`nucleo/src/prueba_abort.rs:123`), no con la estrategia de *panic*; su `.so` se compila con el mismo perfil de *release* (`panic = "unwind"`). No ha hecho falta ningún `cfg` propio ni debilitar la regla. Comprobado: `cargo check --locked --release --features prueba-abort` pasa y `:app:cargoAndroidPruebaAbort` compila la `.so` de la variante.

## 3. Comprobaciones

| Comprobación | Resultado |
|---|---|
| `cargo fmt --check` | Salida 0 |
| `cargo clippy --all-targets --all-features -- -D warnings` | Salida 0. Un aviso de Cargo, anterior a esta tarea: «unused dependency `subtle`» (`nucleo/Cargo.toml:43`), que es AD-08 de la auditoría, abierto para la 1.10; sale igual con el árbol sin cambiar (comprobado con `git stash`) |
| `cargo test --locked` | 62 + 7 + 0 + 0 tests, 0 fallos |
| `cargo deny --locked check` (cargo-deny 0.22.3) | `advisories ok, bans ok, licenses ok, sources ok`, salida 0 (sigue el aviso anterior «unmatched license allowance» de `ISC`) |
| `CARGO_PROFILE_DEV_PANIC=abort cargo check --locked` | **No compila** (salida 101): «error: clavero_nucleo must be built with panic = "unwind": every JNI entry point relies on catch_unwind …» |
| `CARGO_PROFILE_RELEASE_PANIC=abort cargo check --locked --release` | No compila (101), el mismo error |
| `RUSTFLAGS="-C panic=abort" cargo check --locked` | No compila (101), el mismo error |
| `cargo check --locked` sin nada | Compila (0) |
| Estas cuatro, con `CARGO_TARGET_DIR` en la carpeta temporal de la sesión, para no tocar la caché de `nucleo/target` | — |
| Suite de la app (`CLAUDE.md`), más `:app:cargoAndroid`, `ANDROID_HOME=/home/user/android-sdk`, `--no-daemon --max-workers=1` | **BUILD SUCCESSFUL** en 6 min 29 s; `testDebugUnitTest` **3 014 tests, 0 fallos, 0 errores**; `checkCrateLicenses: 53 crates, the same as NOTICE`. `cargoAndroid` corrió (cargo-ndk y el NDK 30.0.16248370 están en el contenedor) y dejó las tres `.so` de *release*: el `compile_error!` no salta en el perfil de *release* de Android |
| `./gradlew -p jvm-check test`, después y nunca a la vez | **BUILD SUCCESSFUL**; **2 880 tests, 0 fallos, 0 errores** |
| `:app:cargoAndroidPruebaAbort` | Compila |
| `bash scripts/check-cabeceras.sh` | 544 con cabecera, 561 exceptuados, salida 0 |

## 4. Lo que queda abierto

- AD-08 (`subtle` declarado y sin usar) y AD-06 (Miri de `prim::kdf` en la CI) siguen para la 1.10, como dice la revisión del director.
- La guarda de compilación se comprueba aquí a mano y en el test por su texto; la CI no compila el núcleo con `abort` para ver que falla. Si se quiere, sería un paso de una línea en el trabajo `nucleo` (`! CARGO_PROFILE_DEV_PANIC=abort cargo check --locked`), que no se ha añadido porque la tarea no lo pide y toca la CI (RP-21: la parte 1 no se convierte en una reforma de la CI).
- La revisión semanal de avisos (`schedule`) es de la 1.10, paso 2.

## Revisión experto-seguridad-cripto

- **Ningún formato, secreto, permiso ni red cambia.** El commit 2 solo añade una guarda de compilación, una versión mínima y dos reglas de cargo-deny; el commit 1, el script de las cabeceras, sus tests y una frase.
- **La guarda refuerza una defensa existente** (§7.2; R-9 y R-12 del diseño siguen como riesgos con nombre: un *panic* dentro de un `Drop` y la falta de memoria fuera de `try_reserve` siguen abortando). Cubre las tres vías por las que se pide `abort` (perfil, `CARGO_PROFILE_*`, `-C panic=abort`), comprobadas una a una (§3). Está fuera de toda *feature*, así que ninguna combinación la quita (`NucleoFuenteTest.kt:199`).
- **Cadena de suministro (AD-09, la parte de configuración):** `unmaintained = "all"` y `unsound = "all"` en todo el grafo de la `.so` (`nucleo/deny.toml:18-19`); el resto, más estricto que EgtKorin, no se afloja y queda fijado por el test (`NucleoFuenteTest.kt:218-235`).
- **Las cabeceras ya no se pueden colar** con un nombre con espacio, un NUL en medio o la etiqueta en otra caja (`check-cabeceras.sh:60-67`, `:98-115`, `:137-142`). El script sigue solo leyendo, sin `eval` ni expansión de nombres: la lista de `en()` es literal y sin comodines, y el nombre se compara con `[ = ]`, sin patrones.
- Solo «Egt17baa»; ningún nombre de modelo ni dato del dueño; commits sin *trailers*.

## Revisión Ingeniero Móvil Senior

- La `.so` del APK se sigue compilando con `--release` y `panic = "unwind"` (`nucleo/Cargo.toml:58-59`; `gradle/nucleo.gradle.kts:59-62` no pasa ningún `-C panic`, ni la CI, `build-apk.yml:397`): `cargoAndroid` compila las tres ABI con la guarda dentro. La recomendación habitual de `panic = "abort"` para reducir la `.so` no se aplica a Clavero, a propósito (§7.2).
- La variante `pruebaAbort` (tarea 1.6) compila igual: su cierre es `std::process::abort()`, no un *panic*.
- `rust-version` no cambia el *toolchain* fijado (`nucleo/rust-toolchain.toml:4`, 1.100.1) ni `Cargo.lock`: la compilación de Android y la de los tests de la JVM son las mismas.
- Suite de la app y `jvm-check` en verde (§3). Maestro, sin ejecutar (no hay emulador en el contenedor); esta tarea no toca la interfaz.

## Revisión Doctor Rust PhD

- **Método:** `cargo fmt --check`, `clippy --all-targets --all-features -D warnings` (con `clippy::pedantic` del crate, `lib.rs:25`), `cargo test --locked` y `cargo deny --locked check`, todo en verde (§3). Sin `unsafe` nuevo, así que no hace falta Miri.
- **`compile_error!`:** el `cfg(panic = "abort")` es estable y lo evalúa el compilador con la estrategia efectiva del crate, por eso caza también `RUSTFLAGS`. Va en la raíz del crate, que es la que se compila en todos los perfiles y *targets*. La documentación del crate evita una palabra en CamelCase fuera de comillas invertidas (`clippy::doc_markdown`, que es pedantic y con `-D warnings` fallaba con la primera redacción).
- **`rust-version = "1.100"`:** con la edición 2024, el resolutor de Cargo prefiere versiones compatibles con esa MSRV en un `cargo update` futuro (efecto buscado, director §Revisión Doctor Rust PhD). Hoy `Cargo.lock` no cambia.
- **`deny.toml`:** la sintaxis vale con cargo-deny 0.22.3, la versión de la CI; `advisories ok` con los *targets* Android y `exclude-dev`.
- El aviso «unused dependency `subtle`» es anterior (AD-08, 1.10) y no lo trae esta tarea.

## Textos para el Abogado Digital (revisión final)

1. La frase nueva de `CLAUDE.md:224`: «…, y la CI falla con un tipo de archivo que no conoce, hasta que se clasifica.» (Info-4, provisional).
2. El mensaje nuevo del script: «a NUL in its first five lines» (`scripts/check-cabeceras.sh:140`).
3. El mensaje del `compile_error!` (`nucleo/src/lib.rs:29-31`) y la documentación del crate sobre la estrategia de *panic* (`:5-16`), que nombra el crate `korin-jni` de EgtKorin. No son textos de la interfaz ni van en el APK (el mensaje solo sale al compilar mal).
