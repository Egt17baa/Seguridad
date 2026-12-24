# Tarea 3.4: la variante canario. Informe del implementador (24-12-2026)

**Estado: hecha, a falta de Android 16, que queda para la CI.** En Android 13 los controles dan positivo y el recorrido sale en rojo, como se esperaba. El APK de *release* es idéntico byte a byte al de `4f075843`.

**Hay cuatro hallazgos sobre la app de hoy** (§4) y tres dudas para el director (§5).

## 1. Qué ha cambiado

| Qué | Dónde |
|---|---|
| El módulo: agujas tapadas, barrido, controles y entradas JNI | `nucleo/src/canario.rs` |
| Los tres enganches de R66 | `nucleo/src/jni/mod.rs:902`, `nucleo/src/formato/sobre.rs:155` y `:175` |
| El anillo: contador que no satura, sueltas, reinicio por paso y de quién es una dirección | `nucleo/src/asignador.rs:130` |
| Un gancho vacío donde se compila `formato/` por su cuenta | `nucleo/tests/semillas.rs`, `nucleo/benches/medidas.rs` |
| La variante | `app/build.gradle.kts:91`, `gradle/nucleo.gradle.kts:117`, `app/src/canario/` |
| Qué se da por bueno, y sus tests | `app/src/canario/java/app/seguridad/canario/Juicio.kt`, `app/src/testCanario/` |
| El guion del emulador | `scripts/emulador/canario.sh` |
| Que no llegue a *release* | `scripts/check-manifest.sh:116`, `scripts/comprobar-dex.sh:38` y `:53` |
| Los trabajos `canario` y `emulador-canario` (Android 13 y 16) | `.github/workflows/build-apk.yml:1528` y `:1627` |
| Los trabajos, en la documentación | `README.md:213` |

**Tests ampliados:** `NucleoFuenteTest` (con `not(feature = "canario")`, los tres enganches y las firmas JNI, `:611`), `AppNameTest`, `SourceTextsTest`, `PublicarTest`, `ComprobarDexTest`, `WorkflowHardeningTest` y `FirmarTest`. Este último no estaba en la lista del plan: cuenta una firma de depuración por variante. Ninguno pierde una comprobación.

## 2. Los pasos del plan

- **Paso 0.** `/proc/self/mem` se abre sin más en la imagen de Android 13. El código prueba primero eso y solo si falla usa `PR_SET_DUMPABLE`. **Esa segunda vía no se ha ejecutado.**
- **Paso 1.** 63 de 63 patrones en el bloque, la pila, el montón de Java y su volcado, 10 de 10.
- **Paso 2.** Rojo en 2 y en 3, 10 de 10. Las cifras, en `medidas-parte-3.md`.
- **Paso 3.** Con la guarda de `cierre.rs` puesta, el barrido funciona. Después, `SIGABRT` cierra la app con `EXIT_SELF`, estado 134 y ningún *tombstone* (una vez).

**El trabajo de la CI** falla si falta una aguja, un control o el final del recorrido, o si hay contaminación. Las fugas solo las dice. La puerta de cada tramo pasa `bloqueada` y `java` de `informa` a `exige`, en `canario.sh`.

**Un fallo mío que encontraron los controles.** En una pasada de una versión anterior, uno de los 63 patrones no se vio en el bloque. `scudo` crece de 256 en 256 KiB en zonas contiguas y distintas, y una copia a caballo entre dos no estaba entera en ninguna. Comprobé que esas zonas existen; que fuera la causa de esa pasada es una deducción. Está arreglado, con su test, y las diez pasadas siguientes salen bien.

## 3. Qué se ha ejecutado

**La `.so` publicada (R66-2).** Mismo guion, misma ruta, compilado desde cero, `4f075843` frente al código final. Las cuatro son idénticas:

| `.so` | SHA-256 en los dos |
|---|---|
| arm64-v8a | `0eb0305417c4124fb483e8cd2aa2279253badfc643c71efac1f77363e5c6d76e` |
| armeabi-v7a | `966b4fd2723927b97c054fbecec353e9fb638be08d631defa43111d2b4816b96` |
| x86_64 | `2cf903e91b64b29c2f6d31da414bf7583a62ec069aa12f8a8811324ebc882948` |
| x86_64 de `pruebaAbort` | `965d1d158f4e9adc55248ba6566a30e3ea54c860fc4af2c2fdc78c98605f056d` |

**El APK de *release*,** con la clave de prueba: `ef4230eb41ef07a5064bed5d88a3cc93a4b6d3d171701bc80c05ae76c355766e` en los dos. `check-manifest.sh --release`, `comprobar-dex.sh` y `comprobar-so.sh` lo dan por bueno.

**La variante se rechaza:** `check-manifest.sh --release`, `comprobar-dex.sh` y `comprobar-so.sh` (en las tres ABI, por `CLAVERO_FEATURE_CANARIO`). El paso «Check the test app» del workflow se ha ejecutado aquí tal cual y acaba en 0.

| Orden | Resultado |
|---|---|
| `cargo fmt --check` y `cargo clippy --all-targets --all-features -- -D warnings` | Sin avisos |
| `cargo test --locked` | 163, 7 y 3 tests, 0 fallos |
| `cargo test --locked --features canario` | 173, 7, 1 y 3 tests, 0 fallos |
| `./gradlew -p jvm-check test`, entero | 3 237 tests, 0 fallos |
| `:app:testDebugUnitTest`, dirigidos | 1 174 tests, 0 fallos |
| `:app:testCanarioUnitTest` | 7 tests, 0 fallos |
| `:app:lintDebug`, `checkLicense`, `checkCrateLicenses`, `checkAssets` | Bien |
| `scripts/check-cabeceras.sh` | Bien, 715 archivos |

**TDD, en rojo antes:**

- Rust: 6 de los 9 primeros tests, con el cuerpo quitado a trozos, y el de las zonas contiguas antes de su arreglo. Los otros 3 y lo añadido a `tests/canario.rs` no se vieron en rojo.
- Los que ya existían, ampliados: 13 en rojo antes de escribir la variante, el workflow y los guiones. No se vieron en rojo `elCanarioSoloConSuFeature` (el núcleo ya estaba; lleva sus casos malos dentro) ni `SourceTextsTest`.
- `JuicioTest`: escrito a la vez que su código. Se vio en rojo después, 7 de 7, estropeando el código.

**Registros:** `/home/user/Seguridad/.superpowers/sdd/registros-canario/`, solo números. Para saber quién sujetaba la semilla saqué un volcado de Java del emulador al contenedor, con datos inventados; está borrado.

## 4. Hallazgos sobre la app de hoy (no se arreglan aquí)

1. **La clave de los datos sigue en las pilas tras bloquear.** De 3 a 7 copias en los hilos de `DefaultDispatcher`, 10 de 10; la del adjunto, 1 o 2; la KEK, 2 copias en 2 de 10. No sé qué función las deja.
2. **`kotlinx.serialization` guarda trozos de la bóveda.** Sus reservas de búferes son estáticas y no se borran. Tras bloquear, ahí sigue la semilla de la identidad, viva y sin cifrar. Es de la app, no del recorrido.
3. **En 1 de 10 pasadas, dos entradas enteras nunca mostradas seguían en el volcado de Java** tras bloquear. No sé por qué.
4. **Lo pintado deja copias en la memoria nativa,** de 1 a 3 por campo. Parece del dibujo de texto de Android, no del núcleo; no está probado.

## 5. Dudas para el director

1. **¿Puede la mira 2 llegar a cero con texto pintado?** El plan dice que cualquier copia nativa es fallo. Las del hallazgo 4 salen de enseñar una ficha, y pasar la bóveda a Rust no las quita. Propongo exigir cero en lo nunca mostrado y en las claves, y contar lo mostrado, como en la mira 3.
2. **¿Se juzgan en el volcado de Java las claves y la maestra?** El plan solo juzga las entradas nunca mostradas. He seguido el plan y las demás se cuentan. Propongo juzgarlas también: en estas diez pasadas ninguna de las cuatro (maestra, KEK, clave de los datos y clave del adjunto en bytes) aparece ahí.
3. **El hallazgo 2, ¿a qué tarea va?** Mientras quede JSON de la bóveda en Kotlin, seguirá.

## 6. Sin medir

- **Android 16,** en la CI: el trabajo `emulador-canario` no se ha ejecutado nunca en GitHub. «Se acepta si» pide los controles en las dos API, así que **esa condición sigue abierta**.
- arm64 y armv7: compilan y no se han ejecutado.
- La memoria de la GPU del emulador (9 588 KiB) no se deja leer. El informe lo dice en cada paso.
- El anillo dice que el núcleo «ya soltó» un bloque; otro puede estar usando ya ese sitio.
- El límite R-13, con la pila de la variante, que puede no ser la publicada (R66).

## Revisión experto-seguridad-cripto

- Las agujas se guardan tapadas, byte a byte y sin copia intermedia (`canario.rs:71`, `:247`). Una lista llena no pisa nada y deja el recorrido sin informe.
- Las agujas vacías o de menos de 8 bytes se rechazan. Un volcado de Java cortado también (`canario.rs:672`).
- Del núcleo a la app solo salen cuentas y nombres de zona. La única salvedad son las copias de control para el montón de Java, de datos inventados.
- No cambian formatos, parámetros criptográficos ni dependencias. `app/src/main` no se ha tocado.

## Revisión Ingeniero Móvil Senior

- La variante no tiene `MainActivity`, no es depurable y lleva otro identificador y la clave de prueba pública. `FLAG_SECURE` puesto.
- Cada paso corre en un hilo que acaba con él (`Recorrido.kt`), para que lo suyo no quede en una pila viva.
- El volcado y la copia se borran en `finally`, y `canario.sh` falla si queda alguno.

## Revisión Doctor Rust PhD

- `unsafe` nuevo: `prctl` (`canario.rs:764`) y el registro JNI (`:890`), cada uno con su `SAFETY`. La memoria se lee por archivo, sin punteros.
- Todas las entradas pasan por `entrada`, así que ningún *panic* cruza. `NucleoFuenteTest` compara sus firmas con las de Kotlin.
- El `static` del búfer se excluye del barrido y se borra al acabar.

## Textos para el Abogado Digital (revisión final)

- `README.md:213` y `:214`, y la fila de los trabajos a mano.
- Los textos de la variante, que no se publica: `Juicio.kt` (`TITULO`, `EXPLICACION` y siguientes) y `app/src/canario/res/values/strings.xml` («Prueba de memoria de Clavero»).
