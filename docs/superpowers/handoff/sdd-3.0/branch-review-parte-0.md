# Clavero 3.0, parte 0: revisión de la rama

- **Rama:** `ccr-ad702c64-hbv0n0`, rango `8cf53f0..cdae9f8` (8 commits).
- **Fecha:** 8-12-2026.
- **Método:** `requesting-code-review` (revisor de la rama, solo lectura), con `experto-seguridad-cripto`, `revisar-codigo-rust`, `unsafe-ffi`, `rust-movil` y `desarrollo-movil-senior`.
- **Fuera de la lectura:** el contenido de `app/src/test/java/app/seguridad/oraculo/**`. Solo se miraron su script y su test, y además se recalcularon las sumas contra `v2.1.2` (abajo).
- **Gradle no se ejecutó:** había otra compilación en marcha.

## Lo que se ejecutó

Todo con un `CARGO_TARGET_DIR` propio, en el directorio temporal de la sesión.

| Comando | Resultado |
|---|---|
| `cargo fmt --check` | ok |
| `cargo clippy --locked --all-targets --all-features -- -D warnings -W clippy::pedantic` | ok, sin avisos |
| `cargo test --locked` | 7 + 7 ok |
| `cargo test --locked --features canario` | 7 + 8 ok |
| `cargo +nightly-2026-11-15 miri test --locked --test asignador` | 6 ok, 1 ignorado (`el_global_esta_instalado`, que lee un archivo) |
| `cargo +nightly-2026-11-15 miri test --locked --lib secreto` | 5 ok |
| `cargo deny --locked check` | advisories, bans, licenses y sources ok |
| `cargo build --release --features test-rng,canario` (linux) y `grep -a` | Los dos marcadores siguen en la `.so` de *release* con LTO y `strip`. `#[used]` funciona y el enlazador no los quita. |
| `llvm-readelf` sobre las tres `.so` de `app/build/nucleoJniLibs/` (NDK 29.0.14206865) | Tres `LOAD` a `0x4000` en cada ABI. Solo exportan `JNI_OnLoad`. No hay marcadores. Ninguna importa `__android_log_*`: solo importan libc. |
| `bash scripts/nucleo/licencias-crates.sh` comparado con el bloque de `NOTICE` | Idénticos (11 crates) |
| `cargo metadata --filter-platform` para las tres ABIs | aarch64 y armv7 dan los mismos nodos. x86_64 añade `cpufeatures 0.3.1`, que según `cargo tree -e normal -i` es solo de desarrollo. Las tres `.so` tienen las mismas dependencias, como supone el script. |
| Recálculo del oráculo desde `git show v2.1.2:` (cabecera y cambio de paquete como en `copiar-oraculo.sh`) | Los 149 archivos coinciden con `oraculo.sha256` y con el disco |
| `grep` de `eprintln!`/`println!`/`stderr` en `jni-0.22.4/src` | Solo en `errors/policy.rs:366` y `:377`, dentro de un `TestCustomPolicy` de sus tests, más comentarios de `char_encoding_windows.rs`. Nada de eso llega a la `.so`. |
| `javap` de `AbstractExecTask` (Gradle 9.6.0) | `getEnvironment()` y `getCommandLine()` son `@Internal`; `getArgs()` y `getExecutable()` son `@Input`. Los secretos del entorno del paso de firma no cambian el estado *up-to-date* de `cargoAndroid`. |

## Puntos fuertes

- **El puente.** `jni.rs` no tiene ninguna entrada sin `entrada()`. `EnvUnowned::with_env` de `jni` 0.22.4 envuelve la clausura en `catch_unwind` (`jni-0.22.4/src/env.rs:4801`), y `JNI_OnLoad` tiene su propio `catch_unwind` (`nucleo/src/jni.rs:213`). La clase de la excepción se guarda en `JNI_OnLoad` con el cargador de la app. Solo se exporta `JNI_OnLoad`.
- **El asignador.** Cumple M-7 al pie de la letra: `realloc` reserva, copia y libera por el propio `dealloc` (`nucleo/src/asignador.rs:70-86`). La puesta a cero pasa por `[MaybeUninit<u8>]`, sin referencias a memoria sin iniciar, y `zeroize` 1.9.2 escribe en bloque con una barrera (`zeroize_byte_ptr`). Miri pasa limpio.
- **El test del *hook*.** `elHookNoEscribe` lee el descriptor 2 de un proceso hijo. Con el *hook* quitado, falla (lo dice el registro).
- **La vigilancia de I-1.** La CI compila cada vez una `.so` de *release* con `test-rng` y exige que la comprobación la rechace. Así se ve que la comprobación funciona.
- **Los secretos de firma.** La `.so` se compila en un paso propio, antes del paso con los secretos. He comprobado que `cargoAndroid` sigue *up-to-date* en ese paso, y además los *fingerprints* de cargo evitarían volver a ejecutar los *build scripts* (`jni` y `thiserror` tienen `build.rs`).
- **El oráculo.** Su copia es fiel: lo he comprobado aparte, contra `v2.1.2`.

## Hallazgos

### Critical

Ninguno.

### Important

#### I-1. Con el foco de la ventana se crea `AppContainer` sin el núcleo; el test que debía impedirlo no lo ve

- **Dónde:** `app/src/main/java/app/seguridad/MainActivity.kt:137-140` (`onWindowFocusChanged` → `clearStaleCopy(this)`), que no tiene guarda; `app/src/main/java/app/seguridad/android/Clipboard.kt:127` → `clearAfterMs` → `:31` `(context.applicationContext as? SeguridadApp)?.container`; el `by lazy` de `SeguridadApp.kt` crea entonces el contenedor.
- **Escenario:**
  1. Un móvil x86 de 32 bits (sin `.so`) tiene en el portapapeles una copia con la etiqueta propia «Seguridad». Por ejemplo, una contraseña copiada con la 2.1.x justo antes de actualizar: la actualización mata el proceso y su temporizador de borrado.
  2. Se abre la 3.0: `NucleoAbiScreen` toma el foco, `clearStaleCopy` lee `primaryClipDescription`, la etiqueta coincide y se llama a `clearAfterMs`.
  3. Se construye `AppContainer`: ajustes, carpetas y demás.
- **Efecto hoy:** no se cierra la app, pero es falso lo que dicen `SeguridadApp.kt:24-26` («nothing else is created: no container, no settings, no files touched») y el Ruling de la tarea 0.6.
- **Efecto más adelante:** cuando el contenedor use el núcleo (partes 1 a 7), en ese camino saltará un `UnsatisfiedLinkError`.
- **Por qué no lo ve el test:** `NucleoFuenteTest.laAppCargaElNucleoAntesQueNada` (`NucleoFuenteTest.kt:56-58`) solo revisa los métodos cuyo cuerpo contiene el texto `container`, así que no ve un acceso indirecto.
- **Arreglo:**
  - poner `if (!nucleoListo) return` también en `onWindowFocusChanged`, o dejar `clearStaleCopy` sin depender del contenedor, con el tiempo por defecto;
  - mejor aún, cerrar la puerta en su origen: un `container` que falle de inmediato (`check(nucleoListo)`) cuando no hay núcleo. Así cualquier camino indirecto falla en las pruebas en lugar de crear el contenedor en silencio;
  - un test que lo compruebe por comportamiento, no por texto.

#### I-2. `checkCrateLicenses` no se ejecuta en ningún sitio: O-4 no está vigilado en la CI

- **Dónde:**
  - `gradle/nucleo.gradle.kts:105` solo cuelga la tarea de `check`;
  - `.github/workflows/build-apk.yml:105` ejecuta tareas sueltas (`:app:testDebugUnitTest :app:lintRelease :app:checkLicense :app:checkFragmentVersion :app:checkAssets`), nunca `check`;
  - la orden de `CLAUDE.md` («Compilar y probar») tampoco la incluye.
- **Qué otra cosa podría verlo:**
  - `cargo deny` mira las licencias, no la atribución;
  - `CrateLicensesTest` compara `NOTICE` con la pantalla de licencias, no con `Cargo.lock`;
  - nada compara `Cargo.lock` con `NOTICE` en la CI.
- **Escenario:** la parte 1 añade `subtle` a `Cargo.toml` y no toca `NOTICE`. `cargo deny` pasa (BSD-3-Clause está permitida), `CrateLicensesTest` pasa y la CI queda en verde. El APK sale con un crate sin atribuir, en contra de O-4, que pide la atribución «en el mismo PR».
- **Lo que dice el README:** «`checkCrateLicenses` (en `check`) falla si…». Es cierto, pero da a entender una vigilancia que nadie ejecuta.
- **Arreglo:** añadir `:app:checkCrateLicenses` a la línea 105 del flujo (o ejecutar `scripts/nucleo/licencias-crates.sh` y su comparación en el trabajo `nucleo`) y a la orden de `CLAUDE.md`. El plan (tarea 0.8) tiene el mismo hueco: solo pedía que `check` dependiera de la tarea.

#### I-3. `NUCLEO_ABI` sale ante cualquier fallo de carga, no solo cuando falta la ABI

- **Dónde:** `app/src/main/java/app/seguridad/nucleo/Nucleo.kt:15-22` convierte cualquier `UnsatisfiedLinkError` en `false`; `NucleoTexts.kt:6` y `MainActivity.kt:53-57`.
- **Escenarios en un procesador admitido:**
  - `JNI_OnLoad` devuelve `JNI_ERR` porque `RegisterNatives` falla. Por ejemplo, una regla de R8 que se rompe, o una firma que cambia en una parte posterior. ART lanza entonces `UnsatisfiedLinkError`.
  - Una instalación desde Play (AAB) de la que se copió solo `base.apk`, sin la división `config.arm64_v8a`.
  - Una `.so` dañada.

  En los tres casos, un móvil arm64 dice «Esta versión de Clavero no funciona con el procesador de este móvil.», que es falso.
- **Por qué es Important:** el proyecto ya trató un caso así como obligatorio (O-1 de la 1.3.1, `FINGERPRINT_STALE`, «Puede deberse a»). Además, un fallo de registro en la CI o en la prueba del dueño se confundiría con un problema de ABI.
- **Arreglo:** distinguir los dos casos con `Build.SUPPORTED_ABIS`.
  - Si ninguna ABI de la lista está entre `arm64-v8a`, `armeabi-v7a` y `x86_64`, `NUCLEO_ABI`.
  - Si alguna está y la carga falla, otro texto (para el Abogado), o dejar que falle de forma visible en depuración.

  El texto nuevo va a la lista de textos del final.

#### I-4. `nadaDeJString` se escribió con los nombres de otra versión de `jni` y no vería el uso prohibido con la API de la 0.22

- **Dónde:** `app/src/test/java/app/seguridad/nucleo/NucleoFuenteTest.kt:22-28`.
- **Qué busca:** `get_string(`, `GetStringUTFChars`, `get_array_elements`, `GetByteArrayElements` y `GetCharArrayElements`, solo en `jni.rs`.
- **Qué no ve:** en `jni` 0.22.4, la manera normal de leer los elementos de un array es `JPrimitiveArray::get_elements` y `get_elements_critical` (`jni-0.22.4/src/objects/jprimitive_array.rs:205` y `:306`), y la de leer un `JString` es `mutf8_chars` y `try_to_string` (`objects/jstring.rs:200` y `:235`). Ninguno de esos nombres está en la lista.
- **Escenario:** la parte 1 añade `nucleo/src/puente/boveda.rs` con `bytes.get_elements(env, ReleaseMode::NoCopyBack)` sobre la maestra. El test pasa, aunque es justo lo que prohíbe §7.2 del diseño: una copia de la JVM que no se borra.
- **Severidad:** según `experto-seguridad-cripto`, un defecto en la vigilancia de un control de secretos es Important como mínimo.
- **Arreglo:** añadir `get_elements(`, `get_elements_critical(`, `mutf8_chars(`, `try_to_string(` y `JavaStr`, y recorrer todo `nucleo/src`, no solo `jni.rs`.

### Minor

1. **Al no cargar el núcleo, no se borran los restos en claro de `cacheDir`.**
   - `SeguridadApp.kt:56` vuelve antes de borrar `DECRYPT_TMP_PREFIX*.tmp` (líneas 59-60), lo temporal de «Abrir lo recibido», `shareTemp` y `comprobar/`.
   - En un móvil sin `.so` que viene de la 2.1.x con un descifrado a medias (el proceso murió), esos archivos en claro quedan hasta desinstalar.
   - El de `DECRYPT_TMP_PREFIX` no necesita el contenedor y podría ir antes del `return`. Choca con «no files touched», así que lo decide el director o el dueño. Es raro: hace falta una ABI no admitida y además restos.
2. **La prueba de la vigilancia comprueba que `comprobar-so.sh` falla, no por qué falla** (`build-apk.yml:357-366`).
   - Si `llvm-readelf` faltara o cambiara la alineación, el paso daría por buena la comprobación sin que el marcador se hubiera visto.
   - **Arreglo:** guardar `stderr` y exigir `carries CLAVERO_FEATURE_TEST_RNG`, y hacer lo mismo con `canario`.
3. **El tercer criterio de `comprobar-so.sh` solo puede ver una *feature* por defecto** (`scripts/nucleo/comprobar-so.sh:9` y `:50`).
   - `cargo tree -e features` sin `--features` solo muestra las *features* `default`, así que no ve un `--features test-rng` puesto en la orden de compilación (eso lo ve el marcador).
   - El comentario de la línea 9 promete más. Hay que decir que vigila `default` y nada más.
4. **El *payload* del *panic* se suelta fuera de `catch_unwind`** (`nucleo/src/jni.rs:45`).
   - `jni` lo protege en su propio código (`errors/policy.rs:217`). Aquí, un *payload* cuyo `Drop` entra en pánico aborta el proceso: desde Rust 1.81, `extern "system"` no desenrolla, así que no hay UB, pero se pierde el borrado.
   - Ningún código del núcleo usa `panic_any`, y el diseño prohíbe los *panics* en `Drop`. Es un endurecimiento barato: `let _ = catch_unwind(AssertUnwindSafe(|| drop(carga)));`.
5. **`cargoAndroid` no tiene como entradas el NDK ni los `RUSTFLAGS`** (`gradle/nucleo.gradle.kts:37-48`).
   - Con `environment(...)` como `@Internal`, cambiar `nucleoNdkFijado` o `ANDROID_NDK_HOME` deja en local una `.so` vieja que Gradle da por *up-to-date*.
   - La CI siempre compila desde cero, así que no le afecta.
   - **Arreglo:** `inputs.property("ndk", ndk)` e `inputs.property("rustflags", …)`.
6. **La protección de los secretos en el paso de firma depende de algo implícito** (`build-apk.yml:115-141` y `:470`): que `cargoAndroid` siga *up-to-date*. Hoy se cumple (lo comprobé con `javap`, y cargo no vuelve a ejecutar los `build.rs`), pero nada lo comprueba. Pasar `-x cargoAndroid` a `assembleRelease` y a `bundleRelease` lo haría explícito y fallaría si faltara la `.so`.
7. **El test de `elArrayQuedaACeroAunqueFalle` no hace fallar a Rust** (`NucleoPuenteTest.kt:104-116`).
   - El fallo es un `IllegalStateException` de Kotlin después de volver de Rust. El foco 4 pide también el caso en que Rust falla.
   - El `finally` es el mismo, pero conviene un segundo caso: `Nucleo.conSecreto(array) { NucleoNativo.probarSecreto(it); NucleoNativo.probarError(4) }`, o mejor, una entrada de prueba que copie y devuelva `Err`.
8. **`el_global_es_el_que_borra` no comprueba que se borre nada** (`nucleo/tests/asignador.rs:148-157`).
   - Su nombre promete más de lo que hace: solo comprueba que el asignador global no rompe nada. Miri sí recorre ese camino buscando UB, y el Ruling 0.3 deja la prueba real para el canario de la parte 3.
   - Basta con renombrarlo (`el_global_no_rompe_nada`) o con decirlo en su comentario.
9. **`medidas-parte-0.md:14` subestima el coste de 256 MiB.**
   - Pasa a 256 MiB los 58 GB/s medidos con el bloque en la caché («del orden de 5 ms»). 256 MiB no caben en la caché: con el ancho de banda de memoria de un servidor son unos 15-25 ms, y en un móvil bastante más.
   - El documento ya avisa de ARM, pero la cifra hay que darla con la memoria principal.
   - Además, faltan las otras dos medidas de la tarea 0.10: el tamaño del APK por ABI frente a la 2.1.2 (R-10) y el tiempo de `jvm-check`. Hay que hacerlas antes del PR.
10. **`proptest` está en `dev-dependencies` (`nucleo/Cargo.toml:20`) y no lo usa ningún test.**
    - El plan lo pide, pero no le da ningún test en la parte 0, así que solo añade crates que auditar (`cargo audit`) y tiempo de compilación.
    - O se usa (por ejemplo, una propiedad de `BufferUtf16`: añadir y `borrar_ultimo` nunca deja un sustituto alto suelto al final de un par completo), o sale hasta que haga falta.
11. **La lista de crates de red de `deny.toml` es corta** (`nucleo/deny.toml:29-45`). No están `curl`, `isahc`, `attohttpc`, `h2`, `mio`, `socket2`, `async-std` ni `smol`. La regla dice «ningún crate de red». Hay que completar la lista y apuntar que es una lista cerrada que se repasa en cada parte.
12. **`Secreto::exponer_mut` deja sacar el valor sin borrarlo** (`nucleo/src/secreto.rs:27`): `core::mem::take(s.exponer_mut())`. Es inherente a la API que pide el plan. Basta con una línea en su documentación: lo que se mueve fuera ya no lo cubre `Secreto`, aunque el asignador lo pone a cero al liberarlo si está en el montón.

## Los cinco focos de la revisión

1. **Un *panic* dentro de una llamada nativa.** Cumplido.
   - Hay `catch_unwind` en `with_env` (`jni` 0.22.4) y en `JNI_OnLoad`.
   - El *hook* vacío está en `jni.rs:212`, y el *payload* se suelta sin leerlo.
   - Lo comprueban `unPanicoLlegaComoInterno` y `elHookNoEscribe`, este con un proceso hijo.
   - Queda el endurecimiento del Menor 4.
2. **Un móvil con una ABI sin `.so`.** La rama existe y la prueba de fuente pasa.
   - Hay un camino que se salta la guarda (I-1), y el texto también sale en móviles que sí están admitidos (I-3).
   - La prueba en un emulador x86 es de la tarea 0.10, paso 3 (del dueño) y sigue pendiente.
   - Depende de que AndroidX siga trayendo `lib/x86/` (Ruling 0.6). Recomiendo una comprobación en la CI que falle si el APK deja de traer `lib/x86/`, para que el foco no cambie en silencio de «sale la pantalla» a «no se instala».
3. **Las *features* de prueba en la `.so` de *release*.** Cumplido.
   - He comprobado que los marcadores sobreviven a LTO y a `strip`, y que no están en las tres `.so` de verdad.
   - La CI fuerza el caso positivo. Quedan los Menores 2 y 3.
4. **Un secreto que entra en Rust.**
   - Se usa `get_region` (`Get*ArrayRegion`) en `jni.rs` y `conSecreto` borra el array en un `finally`.
   - El test del fallo no hace fallar a Rust (Menor 7).
   - La vigilancia de la fuente tiene el hueco de I-4.
5. **El asignador que pone a cero.** Cumplido.
   - Los tests de `dealloc`, `realloc` (al crecer y al encoger), la alineación de 4096, `alloc_zeroed` y el tamaño cero pasan, y Miri también.
   - `realloc` nunca delega en el asignador de dentro (`REALLOC_INTERIOR`).

## Los Rulings del registro

| Ruling | Veredicto |
|---|---|
| 0.2, `mover_y_borrar` probado directamente | De acuerdo: Miri lo cubre y el asignador lo refuerza. |
| 0.3, `AsignadorQueBorra<A>` genérico | De acuerdo. El global solo se comprueba de forma indirecta (Menor 8). |
| 0.3, contador por hilo en `cfg(test)` | De acuerdo: TLS con inicio `const` y sin destructor, así que no vuelve a entrar en el asignador. |
| 0.3, *nightly* `2026-11-15` | De acuerdo. Ejecutada aquí. |
| 0.4, sin `entrada_captura_panico` en Rust | De acuerdo: lo cubren los tests de la JVM, también con el proceso hijo. |
| 0.4, `with_env` y `Outcome` | De acuerdo: he comprobado el `catch_unwind` en `env.rs:4801`. |
| 0.5, `target/jvm` | De acuerdo. |
| 0.6, `cargoAndroid` colgado de `merge*JniLibFolders` | De acuerdo. |
| 0.6, `lib/x86` de AndroidX | De acuerdo, con la comprobación en la CI que recomiendo en el foco 2. |
| 0.6, las guardas del ciclo de vida, «método a método» | **No del todo**: I-1. |
| 0.6, `runCatching { Nucleo.version() }` | De acuerdo para la parte 0. Se pierde la señal si el puente falla. |
| 0.7, la prueba positiva dentro de la CI en lugar de una rama | De acuerdo, con el Menor 2. |
| 0.7, la `.so` se compila antes del paso con los secretos | De acuerdo. Comprobado; lo refuerza el Menor 6. |
| 0.7, `needs: … nucleo` | De acuerdo. |
| **0.8, `log` solo a través de `jni` (pendiente del director)** | **De acuerdo.** Hay tres pruebas: `max_level_off` y `release_max_level_off` quitan cada llamada al compilar; el único `eprintln!` de `jni` está en un módulo de sus tests; y las tres `.so` no importan `__android_log_*`. Recomendación: un paso de `comprobar-so.sh` que falle si la `.so` importa `__android_log` o `android_set_abort_message`. Así lo comprueba el binario, no la línea de `Cargo.toml`. |
| 0.8, `libm`, `std_detect`, `compiler_builtins` y `llvm-ndk.txt` | No los juzgo: son del Abogado. |
| 0.9, sin v4 en el oráculo; tests después de la copia | De acuerdo. Además, el oráculo coincide con `v2.1.2` según mi recálculo aparte. |

## Declined to judge

- **El contenido del oráculo** (por encargo). Solo se recalcularon las sumas contra `v2.1.2`.
  - Recomendación aparte: hoy `OraculoTest` solo prueba que el oráculo no ha cambiado desde que corrió el script, no que sea `v2.1.2`.
  - Un paso de la CI con `fetch-depth: 0` que vuelva a ejecutar `copiar-oraculo.sh` y haga `git diff --exit-code` lo cerraría.
- **Los textos legales:** `NOTICE`, `mit-rust.txt`, `llvm-ndk.txt`, `unicode-3.0.txt`, las entradas de Licencias y el alcance de la excepción de LLVM. Son del Abogado y tienen su puerta (`abogado-parte-0-licencias.md`).
- **El contenido de `CLAUDE.md`** (tarea 0.1), salvo que `ClaudeMdTest` lo vigila.
- **El aborto por un *panic* doble y el de la falta de memoria** (`rtabort` escribe en `stderr` sin el *payload*). Son R-12 del diseño, aceptado. En Android, `stderr` no llega a `logcat`.
- **Miri sobre `jni.rs`:** no se puede (M-8). Lo cubren los tests de la JVM.
- **El rendimiento en ARM:** se vuelve a medir en la parte 3.
- **La alineación de 16 KB de la `.so` dentro del ZIP del APK** (`zipalign -c -P 16`). AGP 9.5 la hace por defecto y la CI no la comprueba. Es un posible paso más de la CI, no un fallo.
- **R-2 (`crtbegin_so` y `crtend_so`):** aplazado por el Abogado hasta la parte 7.
- **Lo frágil de `CrateLicensesTest`, que busca `\blog\b` y `\bbytes\b` en todo el texto de la pantalla.** Hoy cada nombre aparece una sola vez y en su entrada. Solo se apunta.

## Veredicto

**¿Se puede fusionar?** Con arreglos.

Lo de Rust es sólido. Lo he comprobado con clippy *pedantic*, los tests, Miri y `cargo deny`, y lo he leído contra el contrato de `GlobalAlloc` y la API de `jni` 0.22.4. Los cuatro Important están en lo de alrededor, y cada uno se arregla en pocas líneas:
- el ciclo de vida sin el núcleo (I-1);
- una vigilancia de O-4 que la CI no ejecuta (I-2);
- un texto que puede ser falso (I-3);
- una prueba de fuente escrita para otra versión de `jni` (I-4).

## Revisión experto-seguridad-cripto

- **Modelo de amenaza de la parte 0:**
  - que un *panic* o un registro saquen datos;
  - que un secreto se quede en una copia de la JVM o de Rust;
  - que una `.so` de prueba llegue a *release*;
  - que se cuele un crate sin vigilar;
  - que los *build scripts* corran junto a la clave de firma.
- **Puesta a cero:** `zeroize` 1.9.2 con barrera (`nucleo/src/asignador.rs:31-37`). `realloc` sin delegar (`:70-86`). `BufferUtf16` copia y pone a cero el bloque viejo (`nucleo/src/secreto.rs:60-78`, `:129-133`). Correcto.
- **Lo que cruza el puente:** solo `get_region` (`nucleo/src/jni.rs`, `probar_secreto` y `probar_copia_utf16`), y Kotlin borra el array (`Nucleo.kt:28-41`). La vigilancia tiene el hueco de I-4.
- **Registros:** no hay ninguna importación de `__android_log*` en las tres `.so`; el *hook* está vacío (`jni.rs:212`); la excepción solo lleva el nombre del código (`Codigo.kt:22`).
- **Cadena de suministro:**
  - `deny.toml` permite solo crates.io y licencias permisivas (`cargo deny` ok);
  - las herramientas de la CI tienen versión fijada y se instalan con `--locked`;
  - O-4 no está vigilado en la CI (I-2);
  - la lista de crates de red está incompleta (Menor 11).
- **Separación de los secretos de firma:** comprobada (`build-apk.yml:109-141` y `:466-485`). Lo refuerza el Menor 6.
- **Criptografía:** la parte 0 no añade ninguna primitiva. Se cumple O-3.

## Revisión Ingeniero Móvil Senior

- **Ciclo de vida sin el núcleo:** cada método con `container` tiene su guarda (`MainActivity.kt:88`, `:112`, `:118`, `:124` y `:144`), salvo `onWindowFocusChanged` (`:137-140`), que llega por `clearStaleCopy` (I-1).
- **La pantalla de `NUCLEO_ABI`:**
  - `FLAG_SECURE` se aplica antes (`secureWindow()`);
  - al girar, `onCreate` vuelve a pintar la misma pantalla;
  - el tema claro u oscuro es el del sistema (`ui/NucleoAbi.kt:25`).
- **La carga:**
  - `System.loadLibrary` va en el hilo principal, en `Application.onCreate` (`SeguridadApp.kt:55`). Es aceptable: `JNI_OnLoad` solo registra.
  - La primera llamada va en `Dispatchers.IO` (I-2 del diseño).
  - `Nucleo.cargar` está sincronizado y guarda el resultado (`Nucleo.kt:15-22`).
- **R8:** se conservan `NucleoNativo` (sus métodos `native`) y `NucleoException.<init>(int)` (`app/proguard-rules.pro`). Coinciden con lo que busca `registrar` (`jni.rs`, `find_class`).
- **Empaquetado:** tres ABIs con páginas de 16 KB, comprobadas en el APK y en el AAB. NDK ≥ 28, con un mensaje claro si falta.
- **Pendiente:** la prueba del dueño en un emulador x86 y en el móvil (tarea 0.10, paso 3), y las medidas R-10 y del tiempo de `jvm-check` (Menor 9).

## Revisión Doctor Rust PhD

- **Herramientas:** `cargo fmt`, clippy `-D warnings -W clippy::pedantic`, `cargo test` (también con `canario`), Miri (`--test asignador` y `--lib secreto`) y `cargo deny`. Todo en verde. `cargo audit` no está instalado aquí: lo ejecuta la CI.
- **`unsafe`:**
  - cada bloque tiene su `// SAFETY:` (`asignador.rs:31-86`, `jni.rs:156-205` y `:217-218`);
  - hay `#![forbid(unsafe_op_in_unsafe_fn)]` (`lib.rs:2`);
  - `from_size_align_unchecked` en `realloc` es válido por el contrato de `GlobalAlloc::realloc`;
  - las firmas de `NativeMethod::from_raw_parts` coinciden con sus `extern "system" fn`, y los tipos de `jni` son `repr(transparent)`.
- **FFI:**
  - ningún *panic* cruza la frontera (`with_env` y `JNI_OnLoad`), y `extern "system"` aborta si algo se escapara (Rust ≥ 1.81);
  - el único hueco es el `drop` del *payload* (Menor 4);
  - `EXCEPCION: OnceLock<Global<JClass>>` es correcto para usarlo desde otros hilos.
- **Asignador:**
  - no vuelve a entrar en sí mismo (el `Mutex` del canario no reserva memoria, y `bloques()` reserva fuera del cerrojo);
  - ningún `unwrap` dentro de `GlobalAlloc`.
- **API:** `Codigo` es `#[non_exhaustive]` con `repr(i32)`, y sus valores tienen test. `Secreto` no implementa `Debug` ni `Clone` (`assert_not_impl_any!`). Sobre `exponer_mut`, el Menor 12.
- **Móvil:** `cargo-ndk` 4.1.2, `--platform 26` (el `minSdk`), `max-page-size=16384` en las tres ABIs y `panic = "unwind"` en *release*, como pide el diseño. La `.so` solo exporta `JNI_OnLoad`.

## Textos para el Abogado Digital (revisión final)

- `NUCLEO_ABI` (`app/src/main/java/app/seguridad/nucleo/NucleoTexts.kt:6`): «Esta versión de Clavero no funciona con el procesador de este móvil.»
  - Según I-3, hoy también sale cuando el procesador sí está admitido.
  - Si se separan los casos, hará falta un texto nuevo para «la app está incompleta o dañada; reinstálala desde la tienda».
- `NUCLEO_INTERNO` (`NucleoTexts.kt:9`): «Algo ha fallado dentro de la app y no se ha terminado lo que estabas haciendo.»
- Las entradas nuevas de Licencias (`app/src/main/java/app/seguridad/ui/screens/LicensesScreen.kt:37-42`), en especial la frase sobre la excepción de LLVM («permite distribuir … sin acompañar su licencia»).
- El párrafo nuevo del README (licencias del núcleo) y `nucleo/README.md` («nunca dejan salir un *panic* a la JVM y no escriben nada en `logcat`»): cierto para la parte 0, con el límite de R-12.
- `docs/superpowers/handoff/sdd-3.0/medidas-parte-0.md:14` («del orden de 5 ms»): es documento interno, pero si pasa a algo publicado, ver el Menor 9.
