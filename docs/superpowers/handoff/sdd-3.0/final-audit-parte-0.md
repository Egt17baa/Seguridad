# Auditoría completa de seguridad: Clavero 3.0, parte 0 (cimientos del núcleo en Rust)

**Fecha:** 8-12-2026. **Rama:** `ccr-ad702c64-hbv0n0`, rango `8cf53f0..cdae9f8` (8 commits, de `ae12749` a `cdae9f8`). Las líneas citadas son las de `cdae9f8`: durante la auditoría, el árbol de trabajo ya tenía cambios sin commit en `build-apk.yml`, `CLAUDE.md`, `README.md` y `CrateLicensesTest.kt`, que no se han revisado. **Solo lectura:** no se ha cambiado código ni se ha lanzado Gradle.

**Skills aplicadas:** `experto-seguridad-cripto` (SKILL.md, su formato de informe y `references/auditoria.md`), `ingeniero-movil-senior:auditoria-seguridad-movil` (OWASP MASVS v2), `anthropic-skills:auditoria-seguridad`, `doctor-rust-phd:revisar-codigo-rust`, `doctor-rust-phd:unsafe-ffi` y `doctor-rust-phd:seguridad-cripto-rust`. Referencias de `auditoria-seguridad` leídas: `severidad.md`, `cloud-contenedores.md` (CI/CD) y `movil.md`. Del diseño se han leído §7.2 a §8 y §18 (I-1 a I-6 y M-2 a M-14) y se han cotejado con el código; del plan, «Foco de la revisión» y la parte 0; y el registro entero.

**Fuera del alcance:** el contenido de `app/src/test/java/app/seguridad/oraculo/**` (copia de v2.1.2; solo se ha mirado su test de sumas, `OraculoTest`).

## Alcance y modelo de amenazas

La parte 0 no maneja todavía ningún secreto real. La `.so` de *release* registra una sola entrada nativa, `version()`. Las que reciben un `ByteArray` o un `CharArray` (`probarSecreto`, `probarCopiaUtf16`) solo existen con la *feature* `test-rng`. Por eso se pesan dos cosas: lo que la parte 0 expone hoy, y si los cimientos aguantan lo que vendrá en las partes 1 a 7.

| Activo | Amenaza | Actor |
|---|---|---|
| Los secretos que pasarán por el núcleo | Restos en el montón, en la pila o en copias de JNI; un *panic* que filtre texto a `logcat` o a `stderr` | Quien vuelque la memoria del proceso (root, depurador o *tombstone*) y quien lea los registros |
| La integridad de la `.so` y del APK | Una *feature* de prueba en *release*; un crate o *build script* malicioso | Cadena de suministro (crates.io, cargo-ndk o NDK) |
| La clave de subida | Un *build script* o una herramienta que corra en el mismo trabajo que la firma | Cadena de suministro en la CI |
| El cumplimiento de licencias (O-2 y O-4) | Un crate nuevo sin atribuir | Error humano en un PR |
| La disponibilidad | Que la app se cierre al cargar el núcleo o en un móvil sin `.so` | Un móvil x86 de 32 bits, R8 o una carga fallida |

**Lo que no se protege** (riesgos con nombre del diseño, que no se repiten aquí como hallazgos): J-1 a J-9 (copias de la JVM, del teclado y del Keystore, más las que deja el recolector de basura), R-8 (sin `mlock`), R-9 (un *panic* en un `Drop`), R-11, R-12 (una falta de memoria fuera de `try_reserve` aborta sin borrar) y R-13.

## Resumen

| Severidad | ID | Hallazgo | Ubicación |
|---|---|---|---|
| Media | FA0-01 | `checkCrateLicenses` no se ejecuta en la CI ni en el comando de `CLAUDE.md`: O-4 no se hace cumplir | `.github/workflows/build-apk.yml:105`, `gradle/nucleo.gradle.kts:105`, `CLAUDE.md:232` |
| Baja | FA0-02 | Los crates, `cargo-ndk` y sus *build scripts* se compilan en el mismo trabajo y en el mismo *runner* que la firma; la separación es solo por paso | `.github/workflows/build-apk.yml:98,109-110,115`; `:460,466-470` |
| Baja | FA0-03 | Sin núcleo, `onWindowFocusChanged` crea el contenedor (`clearStaleCopy` → `clearAfterMs`), y el test de fuente no lo ve | `MainActivity.kt:137-139`, `android/Clipboard.kt:31`, `NucleoFuenteTest.kt:56-62` |
| Baja | FA0-04 | La prueba de que `comprobar-so.sh` ve el marcador acepta cualquier fallo del script y no prueba `canario` | `.github/workflows/build-apk.yml:357-367` |
| Baja | FA0-05 | `NucleoFuenteTest.nadaDeJString` busca nombres de la API de `jni` 0.21 y de C, no los de la 0.22 | `app/src/test/java/app/seguridad/nucleo/NucleoFuenteTest.kt:24` |
| Baja | FA0-06 | Nada fija en un test la línea de `log` con `max_level_off`, ni comprueba en el binario que no se importa `__android_log_*` (Ruling de la tarea 0.8, pendiente del director) | `nucleo/Cargo.toml:16`, `scripts/nucleo/comprobar-so.sh` |
| Baja | FA0-07 | El foco 4 está cubierto a medias: ningún test hace fallar a Rust con un secreto dentro | `NucleoPuenteTest.kt:103-116` |
| Info | FA0-08 | Cualquier fallo de carga (también de `JNI_OnLoad` o de R8) se muestra como «procesador no compatible»; falta la prueba del foco 2 en un emulador y en el APK de *release* con R8 | `nucleo/Nucleo.kt:15-22`, `proguard-rules.pro` |
| Info | FA0-09 | Rutas de la máquina de compilación dentro de la `.so` (`/root/.cargo/registry/…`, `/root/.rustup/…`) | `.so` de *release*, `nucleo/Cargo.toml:32` |
| Info | FA0-10 | Las salidas por `abort` (falta de memoria fuera de `try_reserve`, doble *panic* o *panic* en un `Drop`) dejan un *tombstone* con registros y pila | `nucleo/Cargo.toml:29`, `nucleo/src/jni.rs:36-53` |
| Info | FA0-11 | Detalles menores de Rust y de FFI | varios (abajo) |

No hay hallazgos críticos ni altos. Ningún `unsafe` es *unsound* según la revisión manual y Miri.

## Comprobaciones ejecutadas

Todo con `CARGO_TARGET_DIR` en el *scratchpad*, para no tocar `nucleo/target` mientras corre la compilación de Gradle.

| Comando | Resultado |
|---|---|
| `cargo fmt --check` | OK |
| `cargo clippy --locked --all-targets --all-features -- -D warnings` | OK, sin avisos |
| `cargo test --locked` | 7 + 7 tests OK |
| `cargo test --locked --features canario` | 7 + 8 tests OK |
| `cargo deny --locked check` | `advisories ok, bans ok, licenses ok, sources ok` |
| `cargo +nightly-2026-11-15 miri test --locked --test asignador` | 6 OK, 1 ignorado (lee un archivo) |
| `cargo +nightly-2026-11-15 miri test --locked --lib secreto`, con el modelo por defecto y con `MIRIFLAGS=-Zmiri-tree-borrows` | 5 OK en los dos |
| `cargo ndk … build --release --locked` desde `cdae9f8` (las tres ABIs) y `comprobar-so.sh` en cada `.so` | OK: 3 LOAD alineados a 0x4000 y sin marcadores |
| `llvm-readelf -d`/`-l` y `llvm-nm -D` sobre las tres `.so` recompiladas desde `cdae9f8` | Solo exporta `JNI_OnLoad`; `NEEDED` solo `libdl.so` y `libc.so` (sin `liblog`); `BIND_NOW`, `GNU_RELRO` y pila no ejecutable; sin `socket`, `connect`, `__android_log_*` ni `dlopen` entre los importados |
| `zipalign -c -P 16 -v 4` sobre el `app-debug.apk` ya compilado | `libclavero_nucleo.so` sin comprimir y alineada a 16 KB en las tres ABIs |
| `.so` de *release* para el anfitrión con `--features test-rng,canario` frente a sin *features* | Con ellas, el marcador está (el `#[used]` sobrevive al enlazador); sin ellas, no está |
| `cargo tree -e normal --target <cada ABI>` | Los mismos crates en las tres ABIs (lo que da por bueno `licencias-crates.sh` al mirar solo aarch64) |
| `bash scripts/nucleo/licencias-crates.sh` frente a `NOTICE` | Coinciden: 11 crates |

**No ejecutado:** Gradle y los tests de la JVM (`NucleoPuenteTest`, `NucleoFuenteTest`, `CrateLicensesTest` y `OraculoTest`), por la instrucción de no lanzarlo. El registro (`progress.md`, tareas 0.4 a 0.9) apunta que pasan: 2 762 tests y 0 fallos. Tampoco `cargo audit` (lo corre el trabajo `nucleo` de la CI) ni la prueba en un emulador x86 de 32 bits.

## Hallazgos

### [Media] FA0-01: `checkCrateLicenses` nunca se ejecuta de forma automática

- **Dónde:** la tarea está en `gradle/nucleo.gradle.kts:73-105` y solo cuelga de `check` (`:105`). La CI lanza tareas sueltas, ninguna es `check` ni `checkCrateLicenses` (`.github/workflows/build-apk.yml:105`, `:141` y `:485`), y el comando de `CLAUDE.md:232` tampoco la nombra. `CrateLicensesTest.laListaEsLaDeCargo` (`app/src/test/java/app/seguridad/tools/CrateLicensesTest.kt`) solo comprueba que `NOTICE` está ordenado y que el archivo de Gradle nombra el script: nunca ejecuta `cargo metadata`. `jvm-check` aplica `nucleo.gradle.kts`, pero la tarea solo se engancha con `com.android.application`.
- **Qué pasa:** la regla O-4 del Abogado («cada crate que entra se atribuye en el mismo PR») depende de una tarea que nadie lanza. Un PR que suba `jni` a una versión con una dependencia nueva, o que añada un crate, pasa la CI con `NOTICE` y Licencias desfasados. `cargo deny` solo comprueba que la licencia sea de la lista, no que esté atribuida.
- **Impacto:** se publicaría un APK con código de terceros sin su aviso (MIT y BSD lo exigen). Es incumplimiento de licencia, no una vulnerabilidad. Se marca Media porque es un control que el proyecto da por puesto (README, «Licencias»; `nucleo/README.md`) y que no actúa.
- **Corrección:** añadir `:app:checkCrateLicenses` a `.github/workflows/build-apk.yml:105` (el paso sin secretos) y al comando de `CLAUDE.md`. Además, o en su lugar, un paso del trabajo `nucleo` que compare `bash scripts/nucleo/licencias-crates.sh` con el bloque de `NOTICE`. Y cambiar el nombre de `laListaEsLaDeCargo` o hacer que de verdad compare con Cargo.
- **Verificación:** en una rama, añadir un crate a `nucleo/Cargo.toml` sin tocar `NOTICE`: la CI tiene que fallar.

### [Baja] FA0-02: compilar el núcleo en el trabajo de la firma

- **Dónde:** `build-firma` reutiliza los pasos de `build` (`.github/workflows/build-apk.yml:209-213`): `cargo install cargo-ndk --version 4.1.2 --locked` (`:98`), `./gradlew :app:cargoAndroid` (`:109-110`) y después el paso con los secretos (`:115`). En `play-bundle` pasa igual (`:460`, `:466-467` y `:470`).
- **Qué pasa:** los secretos solo están en el entorno del paso de empaquetado, y la tarea 0.7 lo apunta como mejora. Pero los *build scripts* y las macros de los crates del núcleo, más los de las dependencias de `cargo-ndk`, se ejecutan en el mismo *runner* y antes que ese paso. Un proceso que deje vivo uno de ellos sigue vivo hasta el final del trabajo y puede leer el entorno del paso de la firma (`/proc/<pid>/environ` del Gradle de ese paso) o tocar `~/.gradle/init.d` o el `PATH`. El propio comentario del YAML (`:112-114`) reconoce este límite para Gradle; la parte 0 lo amplía a unos 30 crates más y a `cargo-ndk`. Además, `build-firma` no espera al trabajo `nucleo` (`cargo deny` y `cargo audit`), así que firma antes de que se hayan comprobado los avisos de seguridad. `release-apk` y `play-bundle` sí lo esperan.
- **Mitigantes:** `Cargo.lock` con sumas (`--locked`), `cargo-ndk` con su lockfile (`--locked`) y versiones fijadas. Solo afecta a una versión ya publicada y maliciosa, no a una nueva. Riesgo bajo.
- **Corrección (en orden de coste):**
  1. Añadir `needs: [nucleo]` a `build-firma`, para que no firme sin `deny` ni `audit`.
  2. Compilar las tres `.so` en un trabajo sin secretos (el de `nucleo` ya lo hace, `:344-354`), subirlas como artefacto con su SHA-256 y, en `build-firma` y `play-bundle`, descargarlas, comprobar la suma y empaquetar con `-x :app:cargoAndroid`. Así ningún código de crates.io corre en el *runner* que ve la clave.
- **Verificación:** en el registro de la ejecución de `build-firma` no aparece ningún `Compiling` de cargo ni `cargo install`.

### [Baja] FA0-03: sin núcleo, el contenedor se crea igualmente

- **Dónde:** `app/src/main/java/app/seguridad/MainActivity.kt:137-139` (`onWindowFocusChanged` → `clearStaleCopy(this)`, sin `if (!nucleoListo) return`) → `app/src/main/java/app/seguridad/android/Clipboard.kt:30-31` (`clearAfterMs` lee `(applicationContext as? SeguridadApp)?.container?.settings…`). El test `NucleoFuenteTest.laAppCargaElNucleoAntesQueNada` (`NucleoFuenteTest.kt:56-62`) solo busca la palabra `container` dentro del cuerpo de cada método, así que no ve un uso indirecto.
- **Qué pasa:** en la pantalla `NUCLEO_ABI`, si el portapapeles tiene una copia con la etiqueta propia (por ejemplo, de la 2.1.x antes de actualizar), al ganar el foco se crea `AppContainer` con su `init` (un colector en `appScope`, `AppContainer.kt:1053-1059`) y sus dependencias. Esto contradice lo que prometen `SeguridadApp.kt:24-26` («nothing else is created: no container, no settings, no files touched») y la Ruling de la tarea 0.6. Además, como `settings.load()` no se ha ejecutado, el portapapeles se borra con los 45 s por defecto y no con el tiempo de Ajustes. Es improbable (un móvil x86 de 32 bits que venga de la 2.1.x y con una copia pendiente) y no expone ningún secreto, pero rompe una invariante que las partes siguientes darán por buena (cuando el contenedor ya llame al núcleo, sería un `UnsatisfiedLinkError` y la app se cerraría).
- **Corrección:** no basta con poner `if (!nucleoListo) return` en `onWindowFocusChanged`: así tampoco se borraría la copia propia que haya quedado en el portapapeles. Mejor que `clearAfterMs` (`Clipboard.kt:30-33`) no toque el contenedor sin núcleo: `val app = context.applicationContext as? SeguridadApp; val seconds = if (app?.nucleoListo == true) app.container.settings.settings.value.clipboard.seconds else null`, con el `?: ClipboardClear.S45.seconds` de siempre. Revisar igual las otras dos lecturas del contenedor en `Clipboard.kt` (`:47` y `:65`) y `pickerPlaces` (`ui/screens/Pickers.kt:85`), aunque solo se llegue a ellas desde pantallas que no existen sin núcleo.
- **Verificación:** un test que, sin núcleo, ninguna función que se pueda llamar desde `MainActivity` cree el contenedor: por ejemplo, que cada `(… as? SeguridadApp)?.container` de `app/src/main/java` vaya detrás de una comprobación de `nucleoListo`, o una lista cerrada de los que pueden llegar desde la pantalla `NUCLEO_ABI`.

### [Baja] FA0-04: la prueba del vigilante de marcadores se aprueba por cualquier fallo

- **Dónde:** `.github/workflows/build-apk.yml:357-367`: `if bash ../scripts/nucleo/comprobar-so.sh "…/libclavero_nucleo.so"; then error; fi`.
- **Qué pasa:** cualquier salida distinta de 0 cuenta como «ha visto el marcador»: que no exista la `.so` (por ejemplo, si cambia la carpeta de salida de `cargo ndk`), que no haya `llvm-readelf` o que falle `awk`. La prueba del foco 3 puede quedar en verde con el vigilante roto. Tampoco se prueba `canario`, que es la *feature* que más pesa (registra cada bloque del asignador, `asignador.rs:92-136`).
- **Corrección:** capturar `stderr` y exigir el texto exacto `carries CLAVERO_FEATURE_TEST_RNG` (y, con `--features canario`, `carries CLAVERO_FEATURE_CANARIO`), además de una salida distinta de 0. Comprobar antes que el archivo existe.
- **Verificación:** quitar el `#[used]` de `marcadores.rs` en una rama de prueba: el paso tiene que fallar.

### [Baja] FA0-05: el test de fuente prohíbe nombres que la `jni` 0.22 ya no usa

- **Dónde:** `app/src/test/java/app/seguridad/nucleo/NucleoFuenteTest.kt:24` busca `get_string(`, `GetStringUTFChars`, `get_array_elements`, `GetByteArrayElements` y `GetCharArrayElements`.
- **Qué pasa:** en `jni` 0.22.4, los métodos que dan acceso directo o copias de la JVM a un array o a una cadena son `JPrimitiveArray::get_elements` y `get_elements_critical` (`jni-0.22.4/src/objects/jprimitive_array.rs:306`), y `mutf8_chars`, `try_to_string` y `get_string_unchecked` para las cadenas. Ninguno de esos está en la lista. La regla del puente («un secreto entra con `Get*ArrayRegion`, nunca con `Get*ArrayElements` ni un `jstring`», `jni.rs:8-10`) se puede romper sin que falle el test.
- **Corrección:** añadir a la lista `get_elements`, `mutf8_chars`, `try_to_string`, `get_string_unchecked`, `JString` como parámetro de una entrada (`JString<'local>,` en una firma) y `get_string`. Dejar los nombres de C para el futuro.
- **Verificación:** un mutante con `bytes.get_elements(…)` en `probar_secreto` hace fallar el test.

### [Baja] FA0-06: «sin `logcat`» se apoya en una línea que nada protege

- **Dónde:** `nucleo/Cargo.toml:16` (`log` con `max_level_off` y `release_max_level_off`); `deny.toml:31` (solo a través de `jni`); `NucleoFuenteTest.sinRegistrosEnElNucleo` solo mira `nucleo/src`. La Ruling de la tarea 0.8 lo deja pendiente del director.
- **Qué pasa:** hoy no hay ningún *logger* instalado y la `.so` no importa `__android_log_*` (comprobado). Pero si alguien quita esa línea, o en una parte posterior entra un crate que instale un *logger* de Android (que `deny.toml` prohíbe por nombre solo para `android_logger`), los registros de `jni` podrían volver a compilarse sin que falle nada.
- **Corrección:** (a) un test de fuente que exija las dos *features* en `nucleo/Cargo.toml`; (b) en `comprobar-so.sh`, fallar si los símbolos importados de la `.so` incluyen `__android_log` o `NEEDED liblog.so`. Lo segundo protege también de la `std` y de cualquier crate futuro. Con eso, la Ruling de la 0.8 queda cerrada con evidencia.

### [Baja] FA0-07: el foco 4 («también si Rust falla») está probado a medias

- **Dónde:** `NucleoPuenteTest.kt:103-116`. La lambda lanza una excepción de Kotlin **después** de que `probarSecreto` haya ido bien.
- **Qué pasa:** se prueba que `conSecreto` borra si falla Kotlin, pero no que el array queda a cero cuando el fallo sale de Rust (un `NucleoException` lanzado desde JNI con un secreto dentro). Por cómo está escrito `conSecreto` (`try/finally`, `Nucleo.kt:28-41`) funcionará, pero el foco lo pide de forma explícita.
- **Corrección:** una entrada de prueba (con `test-rng`) que reciba el array, lo copie y devuelva `Err(Codigo::ArgumentoInvalido)`, o que haga *panic* tras copiarlo; y un test que compruebe `NucleoException` y el array a cero.

### [Info] FA0-08: un fallo de carga cualquiera dice «procesador»

- **Dónde:** `app/src/main/java/app/seguridad/nucleo/Nucleo.kt:15-22`: cualquier `UnsatisfiedLinkError` da `false` y la pantalla `NUCLEO_ABI` («no funciona con el procesador de este móvil»). `JNI_OnLoad` devuelve `JNI_ERR` si falla `find_class` o `RegisterNatives` (`jni.rs:221-224`), y Android lo convierte en ese mismo error.
- **Qué pasa:** si R8 renombrara `NucleoNativo` (las reglas `proguard-rules.pro` están bien hoy) o si la `.so` estuviera dañada, todos los usuarios verían un mensaje falso, aunque la app falla cerrada (no crea nada). No hay en la CI ninguna comprobación del APK de *release* (con R8) que llame al puente, y el foco 2 del plan pide una prueba en un emulador que el registro no apunta como hecha.
- **Corrección:** para el dueño, antes del PR de la 3.0 entera: instalar el APK de *release* en un emulador x86 de 32 bits (debe salir `NUCLEO_ABI`) y en uno arm64 o x86_64 (debe arrancar). Opcional: en la CI, un `dexdump` del APK de *release* que confirme `Lapp/seguridad/nucleo/NucleoNativo;` con sus métodos nativos y `NucleoException.<init>(I)V`.

### [Info] FA0-09: rutas de la máquina de compilación en la `.so`

- **Dónde:** las cadenas de la `.so` de *release* incluyen `/root/.cargo/registry/src/…/jni-0.22.4/…` y `/root/.rustup/toolchains/…` (ubicaciones de *panic*). `strip = "symbols"` (`nucleo/Cargo.toml:32`) no las quita.
- **Qué pasa:** en la CI son las del *runner*. Si el dueño compila un APK en su ordenador y lo comparte, la `.so` llevaría su usuario del sistema, que la regla «Privacidad del dueño» de `CLAUDE.md` prohíbe. Además, impide que la compilación sea reproducible.
- **Corrección:** en `cargoAndroid` y en el trabajo `nucleo`, `--remap-path-prefix=$HOME/.cargo/registry/src=/cargo` y `--remap-path-prefix=$(rustc --print sysroot)=/rustc` en los `CARGO_TARGET_*_RUSTFLAGS` (o `[profile.release] trim-paths` cuando sea estable).

### [Info] FA0-10: lo que queda al abortar

- **Dónde:** `nucleo/Cargo.toml:29` (`panic = "unwind"`) y `jni.rs:36-53`.
- **Qué pasa:** el diseño lo nombra (R-9 y R-12): una falta de memoria fuera de `try_reserve`, un doble *panic* o un *panic* que salga de una función `extern "system"` (Rust lo convierte en `abort`, no en UB) cierran el proceso sin borrar. Además, `debuggerd` escribe un *tombstone* con los registros y un trozo de la pila (en un móvil sin root solo lo lee el sistema; en una compilación con `debuggable` o con `adb bugreport`, el dueño del móvil). No hay mensaje de *abort* (`android_set_abort_message` no está en la `.so`, comprobado).
- **Para las partes 1+:** ninguna entrada debe reservar sin `try_reserve` con un secreto vivo, y los secretos en la pila (arrays de claves) deben ir en `Zeroizing<[u8; N]>`, para que estén el menor tiempo posible.

### [Info] FA0-11: detalles de Rust y de FFI (sin riesgo hoy)

- `jni.rs:212`: `set_hook` va fuera del `catch_unwind`. No puede fallar (no hay *panic* en curso), pero, si fallara, sería un `abort` (`extern "system"`). Aceptable.
- `jni.rs:152`: `let _ = EXCEPCION.set(…)`. Si la `.so` se cargara con un segundo cargador de clases, se quedaría la clase del primero. En Android solo hay uno; se puede apuntar en un comentario.
- `jni.rs:46`: `drop(carga)` se ejecuta fuera del `catch_unwind`. Un *payload* con un `Drop` que haga *panic* (solo con `panic_any`) acabaría en `abort`. Teórico.
- `secreto.rs:27-29`: `exponer_mut` deja sacar el valor con `mem::take` y `mem::replace`, que lo saca del `Secreto` sin borrarlo. No es UB, pero conviene documentarlo como contrato («nunca mover el valor fuera») o dar solo `&mut [u8]` en las partes siguientes.
- `lib.rs`: falta `#![deny(clippy::undocumented_unsafe_blocks)]`. Hoy cada `unsafe` tiene su `SAFETY`, comprobado a mano, pero el lint lo mantendría.
- `[profile.release]` sin `overflow-checks = true`. Hoy no hay aritmética sobre datos de fuera que pueda desbordar (`anadir` usa `checked_add` y `saturating_mul`), así que no hace falta en la parte 0. Valorarlo cuando entren los formatos (partes 1 y 2).
- `scripts/nucleo/licencias-crates.sh:12` (filtro `aarch64`): comprobado que las tres ABIs tienen el mismo árbol. Si un crate futuro tiene dependencias por arquitectura, la lista se quedaría corta; basta con unir las tres plataformas.
- Que el trabajo `nucleo` sea un *required check* de `main` es una opción de GitHub (*rulesets*) que no se ve desde el repositorio: para el dueño.
- Las entradas `probar*` siguen en el `NucleoNativo` del APK (las conserva la regla `-keep … native <methods>`). Llamarlas da `UnsatisfiedLinkError`; no hay riesgo, solo código muerto.

## Revisión por zonas pedidas

### A. Rust y FFI

- **`asignador.rs`.** `alloc` y `alloc_zeroed` delegan (`:43-61`). `dealloc` pone a cero `layout.size()` bytes con `zeroize` sobre `[MaybeUninit<u8>]`, así que no hay lectura ni referencia a memoria sin iniciar (`:31-37`, `:63-68`). `realloc` (`:70-86`): el contrato de `GlobalAlloc::realloc` garantiza `new_size > 0` y que, redondeado a `align`, no pasa de `isize::MAX`, así que `from_size_align_unchecked` es correcto. Reserva con `self.alloc`, conserva la alineación (lo prueba `alineacion_grande` con 4096), copia `min(old, new)` sin solapes, libera el viejo con `self.dealloc` (lo pone a cero) y, si no hay memoria, devuelve null sin tocar el viejo, como pide el contrato. Tamaño cero: `GlobalAlloc` nunca recibe un `layout` de tamaño 0 (lo prueba `tamano_cero_no_se_llama`). La holgura de `malloc` más allá de `layout.size()` nunca la escribe Rust, porque no se delega en `System.realloc`. El canario usa un `Mutex` con `const new` y no reserva dentro del cerrojo (`:117-135`). Miri: OK.
- **`secreto.rs`.** `Secreto<T>` no implementa `Debug`, `Display` ni `Clone` (`assert_not_impl_any`) y borra en `Drop`. `BufferUtf16::anadir` comprueba con `checked_add`, reserva con `try_reserve_exact` (si falla, el búfer queda igual), copia y borra el bloque viejo entero, también su capacidad (`mover_y_borrar`, `:129-133`). `borrar_ultimo` respeta los pares sustitutos. El `unsafe` del test (`:170`) lee memoria que `zeroize` ya ha iniciado. Miri, con el modelo por defecto (Stacked Borrows) y con Tree Borrows: OK.
- **`jni.rs`.** Cada entrada pasa por `entrada` (`:36-53`) → `EnvUnowned::with_env`, que en `jni` 0.22.4 ya envuelve el cierre en `catch_unwind` (`env.rs:4801`). Un *panic* da `INTERNO` y el mensaje no se lee. `lanzar` limpia la excepción pendiente y lanza `NucleoException(I)V` con la clase global que guarda `JNI_OnLoad`. `EnvUnowned` (`env.rs:4766`), `JPrimitiveArray` (`jprimitive_array.rs:41`) y `JClass` y `JString` (generados por `bind_java_type!`, `jni-macros-0.22.4/src/bind_java_type.rs:1565`) son `repr(transparent)`, así que las firmas `extern "system"` de `RegisterNatives` (`:155-203`) casan con `()Ljava/lang/String;`, `()V`, `([B)I`, `(I)V` y `([C)I`. `JNI_OnLoad` comprueba el puntero nulo, va dentro de `catch_unwind` y devuelve `JNI_VERSION_1_6` o `JNI_ERR`. Un hilo que ya estaba unido a la JVM (el de `System.loadLibrary`) no se separa al acabar (`attach_current_thread_with_config`, `jni-0.22.4/src/vm/java_vm.rs:603`). Solo `JNI_OnLoad` se exporta. Los hilos: `EXCEPCION` es un `OnceLock` y no hay más estado global.
- **Hook de panic:** vacío y global para la `std` de esta `.so` (`jni.rs:212`). `elHookNoEscribe` lo prueba en un proceso hijo leyendo el descriptor 2 (`NucleoPuenteTest.kt:57-86`), y el registro dice que el mutante sin `set_hook` falla.

### B. Secretos en memoria

- `Nucleo.conSecreto` (`Nucleo.kt:28-41`) es `inline` con `try/finally`: el array queda a cero si `f` lanza, si Rust lanza `NucleoException` y si hay un `return` no local. Su prueba está a medias (FA0-07).
- La entrada copia con `get_region` (`GetByteArrayRegion` o `GetCharArrayRegion`) directo al búfer del montón de Rust (`jprimitive_array.rs:325`): no hay copias intermedias en Rust ni en la pila. Según el contrato de JNI, `Get<Tipo>ArrayRegion` copia en el búfer que da quien llama (no devuelve una copia de la JVM que haya que soltar, al contrario que `Get<Tipo>ArrayElements`); lo que haga ART por dentro no se ha comprobado. El `Vec` va en `Secreto` y, al soltarse, se borra dos veces (con `zeroize` y con el asignador).
- Lo que no se controla (el recolector de basura que movió el array antes, el teclado y el Keystore) está en el diseño (línea 16, J-1 a J-9 y R-7).

### C. Android y MASVS

- **MASVS-PLATFORM:** `NUCLEO_ABI` sale después de `secureWindow()` (`MainActivity.kt:49` y `:53-56`): `FLAG_SECURE` también en esa pantalla. Sin núcleo, `onStart`, `onStop`, `onPause`, `onResume` y `onTopResumedActivityChanged` paran antes de tocar el contenedor, salvo `onWindowFocusChanged` (FA0-03). No cambian el manifiesto, los permisos ni los componentes exportados.
- **MASVS-CODE:** la carga en `SeguridadApp.onCreate` (`:56-57`) va antes que cualquier uso del contenedor. `Nucleo.version()` va fuera del hilo principal, en `Dispatchers.IO` (I-2), con `runCatching`. `proguard-rules.pro` conserva `NucleoNativo` (sus métodos nativos) y `NucleoException.<init>(int)`, que es lo que buscan `RegisterNatives` y `new_object`.
- **Páginas de 16 KB:** las `.so` de `cdae9f8` tienen los LOAD a 0x4000 y van sin comprimir y alineadas a 16 KB en el APK (`zipalign -P 16`: OK).
- **Sin logcat:** la `.so` no importa `liblog` ni `__android_log_*`, el *hook* está vacío y `log` está apagado al compilar (FA0-06 para hacerlo comprobable).
- **MASVS-NETWORK:** el núcleo no tiene red: no importa `socket` ni `connect`, y `deny.toml` prohíbe `reqwest`, `hyper`, `ureq`, `openssl`, `rustls`, `native-tls` y `tokio`.
- **MASVS-STORAGE:** sin núcleo no se borran los temporales descifrados de `cacheDir` (`SeguridadApp.kt:61`, después del `return`). Están en la carpeta privada de la app y desaparecerán en la primera carga que vaya bien. Se acepta (Info, sin ID).

### D. Cadena de suministro y CI

- `nucleo/deny.toml`: licencias permisivas (O-2), solo crates.io, sin comodines, `yanked = "deny"`, sin crates de red ni de registros, y `log` solo a través de `jni`. `cargo deny`: OK.
- `Cargo.lock`: 11 crates en la `.so` (`bytes`, `cfg-if`, `combine`, `jni`, `jni-sys`, `log`, `memchr`, `simd_cesu8`, `simdutf8`, `thiserror` y `zeroize`); el resto son macros o de desarrollo (`proptest` y `static_assertions`, fuera de la `.so` por `exclude-dev`).
- `build-apk.yml`: el trabajo `nucleo`, sin secretos y con todo fijado (fmt, clippy, tests con y sin `canario`, `deny`, `audit`, Miri, las tres `.so` comprobadas y el resumen de `Cargo.lock` con `BASE` en `env`, no interpolado en el *script*). `release-apk` y `play-bundle` esperan a `nucleo`, `build-firma` no (FA0-02). Las *actions* siguen fijadas por SHA.
- `comprobar-so.sh`: LOAD ≥ 0x4000, marcadores y `cargo tree -e features`. Funciona (lo he comprobado con un marcador real), pero su autoprueba en la CI es débil (FA0-04).
- `licencias-crates.sh` y `checkCrateLicenses`: la lista coincide hoy, pero la tarea no corre en la CI (FA0-01).
- `OraculoTest.elOraculoNoCambia` compara el mapa completo de rutas y sumas: falla si sobra, falta o cambia un archivo.
- `scripts/nucleo/copiar-oraculo.sh`: solo se usa a mano y para los tests. Lee de `git show v2.1.2:` (no del árbol de trabajo), ejecuta Python con `-I` y solo borra su propia carpeta de destino (`:97-98`). Nada llega al APK.
- Cotejo con el diseño: I-1 (marcadores, `cargo tree` y *hook*), I-2 (`version()` en `Dispatchers.IO`), M-7, M-8 y M-13 se cumplen. La comparación de los crates con `NOTICE` que pide la §8 existe (`checkCrateLicenses`), pero no corre (FA0-01). «`cargo audit` en cada PR» se cumple en el trabajo `nucleo`.

## Lo que está bien

- Un solo símbolo exportado, `RegisterNatives` en vez de nombres `Java_…`, y las entradas de prueba fuera de la `.so` de *release*, con un marcador que se vigila en el binario.
- Un *panic* nunca cruza la frontera ni escribe nada, con una prueba en un proceso hijo que mira el descriptor 2.
- El asignador que pone a cero, con un `realloc` que nunca delega, probado con un espía y con Miri (también Tree Borrows en `secreto`).
- Endurecimiento del ELF (`BIND_NOW`, RELRO, pila no ejecutable, `strip`), 16 KB en el ELF y en el ZIP.
- Separación por pasos de los secretos en la CI, con la compilación del núcleo antes del paso de la firma.
- La pantalla `NUCLEO_ABI` falla cerrada, con `FLAG_SECURE`.

## Veredicto

**Se puede fusionar, con cambios.** No hay nada crítico, alto ni explotable en la parte 0. Por la regla de `CLAUDE.md` («Detalles menores: se arreglan todos»), antes de fusionar se arreglan FA0-01 (que `checkCrateLicenses` corra en la CI) y FA0-03 a FA0-07. De FA0-02, como mínimo el `needs: [nucleo]` de `build-firma`; mover la compilación de la `.so` a un trabajo sin secretos puede ir en el PR o quedar como riesgo con nombre con la decisión del dueño. FA0-08 (la prueba en el emulador) es del dueño. FA0-09 a FA0-11 se pueden arreglar aquí o en la parte 1, apuntándolo en el registro.

## Siguientes pasos

1. FA0-01: `:app:checkCrateLicenses` en `build-apk.yml:105` y en `CLAUDE.md`.
2. FA0-03: la guarda en `onWindowFocusChanged` y el test más estricto.
3. FA0-02: `needs: [nucleo]` en `build-firma`; decidir lo de la `.so` como artefacto.
4. FA0-04 a FA0-07: los tests y el *script* de la CI.
5. FA0-08: la prueba del APK de *release* en un emulador x86 de 32 bits y en uno de 64 bits (dueño).

## Revisión experto-seguridad-cripto

- No hay criptografía en la parte 0. La regla «solo primitivas estándar» se cumple: no entra ningún crate criptográfico, y `zeroize` es higiene de memoria (`nucleo/Cargo.toml:17`).
- Borrado de secretos: `zeroize` con barrera de compilador en `asignador.rs:31-37` y `secreto.rs:32-36`; `realloc` sin delegar (`asignador.rs:70-86`), con M-7 cumplido y probado (`nucleo/tests/asignador.rs:71-134`).
- Sin registros con datos: el *hook* está vacío (`jni.rs:212`), `log` apagado (`Cargo.toml:16`) y no se importa `liblog` en la `.so` (comprobado con `llvm-readelf` y `llvm-nm`). FA0-06 lo hace comprobable.
- Errores sin texto: `Codigo` (`error.rs:10-19`) y `NucleoException(codigo.name)` (`Codigo.kt:22-24`). Un *panic* no deja salir su mensaje (`jni.rs:43-47`; `NucleoPuenteTest.kt:46-55`).
- Cadena de suministro: `deny.toml:5-50`, `Cargo.lock` con sumas y versiones fijadas en la CI; hallazgos FA0-01 y FA0-02.
- No se rebaja ningún hallazgo para cerrar antes. FA0-01 es Media por ser un control de cumplimiento que no actúa.

## Revisión Ingeniero Móvil Senior

- Ciclo de vida: la carga va en `Application.onCreate` antes que el contenedor (`SeguridadApp.kt:56-57`). `MainActivity` falla cerrada con `FLAG_SECURE` (`MainActivity.kt:49`, `:53-56`). Hay un hueco: `onWindowFocusChanged` (`:137-139`), en FA0-03.
- Concurrencia: `Nucleo.cargar` está `synchronized` (`Nucleo.kt:15-22`) y `version()` va en `Dispatchers.IO` (`SeguridadApp.kt:59`), como pide I-2.
- R8: `proguard-rules.pro` conserva lo que nombra la `.so`. Sin una prueba de *release* en un dispositivo (FA0-08).
- Empaquetado: las tres ABIs, `.so` sin comprimir y 16 KB en el ELF y en el ZIP (`zipalign -c -P 16`: OK). `lib/x86` solo de AndroidX, lo que permite la pantalla `NUCLEO_ABI` en x86 de 32 bits (Ruling de la tarea 0.6).
- MASVS: STORAGE, PLATFORM, NETWORK y CODE, sin hallazgos por encima de Bajo. RESILIENCE no aplica en la parte 0.

## Revisión Doctor Rust PhD

- `cargo fmt`, `clippy -D warnings` (con `pedantic` en `lib.rs`), `cargo test` (con y sin `canario`), `cargo deny` y Miri (`--test asignador` y `--lib secreto`, también con `-Zmiri-tree-borrows`): todo OK.
- `unsafe`: `asignador.rs:34`, `:47`, `:57`, `:65`, `:67`, `:73`, `:75`, `:82` y `:84`; `jni.rs:158`, `:169`, `:177`, `:185`, `:193`, `:203` y `:218`; `secreto.rs:170` (test). Todos tienen `SAFETY` y ninguno es *unsound*. `#![forbid(unsafe_op_in_unsafe_fn)]` está en `lib.rs:2`. Falta `clippy::undocumented_unsafe_blocks` (FA0-11).
- FFI: firmas `extern "system"` con tipos `repr(transparent)`, ningún *panic* sale (`with_env` hace `catch_unwind`, y fuera de él Rust aborta), `JNI_OnLoad` comprueba el puntero nulo y devuelve `JNI_ERR`, y solo exporta `JNI_OnLoad`.
- `rust-movil`: `cargo-ndk 4.1.2`, NDK 29.0.14206865 y `--platform 26` (= `minSdk`), `max-page-size=16384` en las tres ABIs y comprobado.
- `seguridad-cripto-rust`: `zeroize` 1.9.2, `Secreto` sin `Debug` ni `Clone`; el aviso de que un `mem::take` sobre `exponer_mut` saca el valor sin borrarlo, en FA0-11.

## Textos para el Abogado Digital (revisión final)

- `NUCLEO_ABI`: «Esta versión de Clavero no funciona con el procesador de este móvil.» (`app/src/main/java/app/seguridad/nucleo/NucleoTexts.kt:6`). Ojo, FA0-08: hoy también sale si la `.so` no carga por otra causa. Si se separan los casos, hará falta un texto para «no se ha podido cargar una parte de la app».
- `NUCLEO_INTERNO`: «Algo ha fallado dentro de la app y no se ha terminado lo que estabas haciendo.» (`NucleoTexts.kt:9`).
- Las entradas nuevas de Licencias (`LicensesScreen.kt`, las cinco del núcleo) y `NOTICE`, ya vistas en `abogado-parte-0-licencias.md`, siguen en la revisión final.
