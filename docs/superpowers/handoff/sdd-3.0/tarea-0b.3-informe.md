# Clavero 3.0, parte 0 bis, tarea 0b.3: el puente, la variante y sus guardas

Encargo: `docs/superpowers/plans/2026-12-22-clavero-3.0-parte-0-bis.md`, «Tarea 0b.3». DO-1: sí. Todo es local: sin *push* ni CI.

## Qué se ha hecho

- **El puente** (`nucleo/src/prueba_campo.rs`): las diez entradas del plan, solo con la *feature* `prueba-campo` (`lib.rs:47`, `jni.rs:781`). Una sola `Tabla` estática (`:26`). El largo del array se compara con `TOPE` antes de copiar (`:31`), y un `borrar` negativo es `ARGUMENTO_INVALIDO`.
- **`con` dentro de `con`** da `INTERNO` al momento en lugar de esperar para siempre, con el mismo campo o con otro (`campo.rs:224` y `:241`): una marca por hilo que se quita al salir, también con un error o un *panic*.
- **La variante `pruebaCampo`** (`app/build.gradle.kts:92`, `app/src/pruebaCampo/`): identificador `.pruebacampo`, no depurable, clave pública de depuración, nombre «Prueba del campo de Clavero», sin `MainActivity`. Todavía no tiene pantalla: llega en la 0b.5.
- **`BuferNativo`** (`BuferDelCampo.kt:49`):
  - pone cada `CharArray` a cero siempre (`:57`, `:59`);
  - con 32 campos abiertos lanza `DemasiadosCampos`, distinto del error de un campo ya soltado (H-6 de la revisión de la 0b.2);
  - tras `INTERNO` suelta el campo, porque su texto seguía en memoria (`:84`).
- **Las guardas**: `comprobar-so.sh` (marcador y `cargo tree`), `check-manifest.sh` (los dos paquetes de prueba), la prueba de la CI de que la comprobación caza cada *feature*, y el trabajo `prueba-campo`, a mano, sin entorno ni secretos, con «No se publica».
- **La CI y `nucleo/README.md`**: `cargo test --features prueba-campo` y Miri sobre `campo` y `secreto`.

En un commit aparte, `d7471e21`, los arreglos de la revisión de la 0b.2 (H-3 y H-4). El test nuevo, `sin_memoria_no_cambia_nada`, falla si el borrado se mueve delante de la reserva: comprobado. `borrar` y la tabla de B1 no cambian (H-1 y H-2, del director).

## Rojo y verde

- **Rojo, Rust:** `con_dentro_de_con_da_interno_y_no_se_bloquea` daba `Timeout`: se quedaba bloqueado.
- **Rojo, Gradle:** fallaron 7 de 55. Seis por lo que faltaba. El séptimo, `theEmulatorJobIsManualReadOnlyAndHasItsControls`, no era de esta tarea: `scripts/emulador/` estaba a medio cambiar por otro trabajo (falló en `WorkflowHardeningTest.kt:546`); ya pasa.
- `BuferNativoTest` no se ejecutó antes de escribir `BuferNativo`: sin esa clase no compila. En su lugar, se pusieron defectos a propósito en el código ya escrito:
  - sin tope antes de copiar, sin soltar tras `INTERNO`, sin `DemasiadosCampos`, resumen en *big-endian* y `borrar` negativo aceptado: fallan 5 de 8, uno por defecto;
  - los mismos y, además, `soltar` sin efecto: fallan los 8, sin que se pueda separar cuál falla por qué.
  - No se ha puesto un defecto propio a `leer` (`tramo`).

| Prueba, con el código final | Resultado |
|---|---|
| `cargo test --locked` | 87, 0 fallos |
| `--features canario` / `prueba-abort` / `prueba-campo` / `--all-features` | 88 / 90 / 112 / 116, 0 fallos |
| Miri con `prueba-campo`, `--lib campo` y `--lib secreto` | 20 y 10, sin errores |
| `:app:testPruebaCampoUnitTest` (`pruebacampo`) | 8, 0 fallos |
| `:app:testPruebaAbortUnitTest` (`pruebaabort`) | 15, 0 fallos |
| `:app:testDebugUnitTest` | 3137, 0 fallos |
| `assembleDebug`, `lintDebug`, `checkLicense`, `checkFragmentVersion`, `checkAssets`, `checkCrateLicenses` | bien |
| `./gradlew -p jvm-check test` | 3002, 0 fallos, 0 omitidos |
| `scripts/check-cabeceras.sh`, `bash -n` de los dos guiones, YAML de la CI | bien |

## El APK publicado y su `.so` no cambian

- **`.so`:** las tres de *release* son iguales byte a byte (`cmp`) a las de antes de la tarea.
- **APK de *release*** (con la clave de prueba), comparado entrada a entrada con el de antes: 471 entradas en los dos, y cambian tres:
  - `classes.dex`: 432 bytes más. `dexdump` solo da de nuevo las diez declaraciones `probarCampo*` de `NucleoNativo`, que el plan pone ahí y que R8 conserva con las demás. R8 reordena además los parámetros de un método ya existente (`(ZIJ)Z` pasa a `(JIZ)Z`);
  - `baseline.prof`, que depende del dex;
  - `version-control-info.textproto`, que lleva el commit.
- Es decir: la `.so` no cambia; el dex sí, en esas diez declaraciones. Sin registrar, llamarlas daría `UnsatisfiedLinkError`, y nada las llama (`NucleoFuenteTest.kt:49`).
- `check-manifest.sh --release` acepta ese APK.

## Las guardas, probadas

| Qué | Resultado |
|---|---|
| `comprobar-so.sh` con las tres `.so` de *release*, con su *target* | OK |
| `comprobar-so.sh` con las tres `.so` de `prueba-campo` | rechazadas, «carries CLAVERO_FEATURE_PRUEBA_CAMPO» |
| El `comprobar-so.sh` anterior con la de arm64 de `prueba-campo` | la aceptaba |
| `comprobar-so.sh` en una copia con `default = ["prueba-campo"]` | rechazada por `cargo tree` |
| `check-manifest.sh` con el APK de `pruebaCampo` | sin `--release`, lo ignora y lo dice; con `--release`, falla: «nunca se publica» |
| El APK de `pruebaCampo` | paquete `….pruebacampo`, no depurable, firma `C0014DF6…1834`, sin `MainActivity`, y sus tres `.so`, las de `prueba-campo` |

## Desvíos del plan

1. **`emulador-campo` no se ha tocado**, por encargo: sus dos `needs` y sus dos descargas, y su parte de `WorkflowHardeningTest`, quedan para la 0b.6.
2. La CI ejecuta también los tests y Miri con la *feature* (decidido en el encargo). Miri sobre `campo` tarda aquí de 80 a 205 s, según la carga.
3. `BuferNativoTest` tiene ocho tests, no los cuatro del plan.
4. `BuferNativo` lanza un tipo propio, `DemasiadosCampos`, sin texto (H-6).

## Límites y dudas

- Un `BuferNativo` que nadie cierra ocupa uno de los 32 sitios y conserva su texto hasta que acaba el proceso. No hay *finalizer* a propósito: la 0b.5 tiene que cerrarlo en todos los caminos.
- `BuferNativo` es para un solo hilo (el de la interfaz): su marca `cerrado` no está sincronizada. La tabla de Rust sí admite varios.
- `leer` da el texto en un `CharArray` que borra quien llama: lo dice su KDoc y no lo puede garantizar la interfaz.

## Solo lo puede decir la CI

- El trabajo `prueba-campo` entero (a mano) y su artefacto.
- Los pasos nuevos de `nucleo` (tests, Miri y marcador) en su máquina, y el tiempo que añaden.
- `build` con `check-manifest.sh --release` sobre el APK de la CI (paso 6 del plan).
- La carga de la `.so` de la variante en Android: aquí se ha probado el puente con la de linux.

## Revisión experto-seguridad-cripto

- **I-1:** la *feature* no llega a lo publicado: `cfg` en `lib.rs:47` y `jni.rs:781`, marcador y `cargo tree` en `comprobar-so.sh:98`. Confirmado con `.so` reales.
- **I-2:** ningún secreto en `String`: entra y sale en `CharArray` (`NucleoNativo.kt:124` a `:148`). Los de entrada se borran también si la llamada falla (`BuferDelCampo.kt:57`, test `elArrayQuedaACeroAunqueFalle`). Confirmado.
- **Decisión (a):** el tope va antes de reservar (`prueba_campo.rs:32`). Confirmado: el test hace fallar la primera reserva y sigue dando `ARGUMENTO_INVALIDO`.
- La copia del teclado es un `Secreto`, y los bytes del resumen, `Zeroizing` (`prueba_campo.rs:31`, `:49`). Confirmado por lectura.
- `probarCampoResumen` da un SHA-256 sin sal del texto: solo vale para pruebas y no debe pasar al campo definitivo de la parte 4. Confirmado por lectura.
- Primitivas: SHA-256 del núcleo; nada nuevo. Sin dependencias, permisos ni red nuevos.

## Revisión Ingeniero Móvil Senior

- La variante no cambia `debug` ni `release`: cada una espera solo a su `.so` (`gradle/nucleo.gradle.kts:111`). Confirmado con los APK.
- Sin componentes exportados propios ni `MainActivity`: no se puede crear una bóveda en ella. Confirmado con `aapt2`.
- `close()` se puede llamar dos veces (`BuferDelCampo.kt:74`). Confirmado por test.
- MASVS: el APK de prueba va firmado con una clave pública, así que cualquiera puede hacer otro igual. No debe guardar datos reales; por eso no se publica.

## Revisión Doctor Rust PhD

- Diez entradas `extern "system"`, todas dentro de `entrada`, que atrapa los *panics*. Cada `from_raw_parts` lleva su `SAFETY` (`prueba_campo.rs:179`), y `NucleoFuenteTest` compara nombres y firmas con Kotlin. Confirmado.
- `leer` copia del búfer al array de Kotlin con el cerrojo del campo tomado y sin copia intermedia (`prueba_campo.rs:148`). No vuelve a entrar en Kotlin, así que no puede anidar. Confirmado por lectura.
- `Dentro` se suelta por RAII (`campo.rs:253`). Confirmado con Miri.
- `clippy::pedantic` con todas las *features* y sin ellas, sin avisos; `cargo fmt --check`, bien.
- El gancho de memoria de `asignador.rs:157` y `:164` es `#[cfg(test)]`: no está en la `.so` (`cmp`).

## Textos para el Abogado Digital (revisión final)

- Nombre de la app de prueba: «Prueba del campo de Clavero» (`app/src/pruebaCampo/res/values/strings.xml`).
- README, lista de trabajos de la CI: «**prueba-campo** (a mano, también desde `main`): la app de prueba de un campo de contraseña propio. Deja el artefacto `Clavero-prueba-campo`, con las mismas reglas que **prueba-abort**.» y la tabla de firmas.
- Resumen de la ejecución: «solo para las pruebas en el emulador (…). **No se publica.**»
- Ni la política, ni la ficha, ni la interfaz de Clavero cambian. Ninguna licencia nueva.

## Ronda de la revisión (`tarea-0b.3-revision.md`)

- **H-1:** dos tests en `BuferNativoTest` (`leerNoCambiaElCampo`, `leerNoArreglaLosSustitutos`) y dos directos de `tramo` en `prueba_campo.rs`. Los cinco defectos que se pueden ver desde Kotlin, puestos uno a uno, fallan ahora: terminar la composición, vaciar tras una lectura larga, 1 024 por llamada, U+FFFD y no partir un par. La copia intermedia sin borrar sigue sin verse desde un test, como dice la revisión.
- **H-2:** `soltar_libera_y_borra_el_bloque`, en `campo.rs`. Con `core::mem::forget` en lugar de `drop`, falla.
- **H-3:** `WorkflowHardeningTest.theStepsThatKeepTheTestCodeOutAreWhole` fija enteros el *wrapper*, los tests, la compilación y la comprobación de `prueba-campo`, y el bucle de marcadores de `nucleo`. En `prueba-campo`, además, la lista de pasos es exacta y ninguno puede llevar `if:`. Las alteraciones de la revisión están en el test.
- **H-4:** el mismo test fija el paso de `build` que pasa `comprobar-so.sh` por el APK, y `NucleoFuenteTest.cadaVarianteLlevaSuSo` fija qué directorio, qué *feature* y qué tarea tiene cada variante, y que `src/pruebaCampo` no entra en otra. La comprobación del dex va con la 0b.5.
- **H-5:** sin cambios, como se pidió.
