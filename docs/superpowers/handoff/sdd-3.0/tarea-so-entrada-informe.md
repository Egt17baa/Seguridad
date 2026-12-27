# 3.0: la `.so` de los tests, entrada de cada tarea `Test` (informe)

Rama `local/jdk`, sobre `504f443d`. La línea de la `.so` es la de R80, punto 4.

## El fallo y el arreglo

`gradle/nucleo.gradle.kts` solo ponía `dependsOn(cargoHost)` y la ruta en `java.library.path`. La ruta no cambia nunca, así que con un cambio solo en Rust los tests de la JVM salían `UP-TO-DATE`: un verde falso.

Ahora, para todas las tareas `Test`:

- `inputs.files(cargoHost)`, con `PathSensitivity.NONE`: la `.so` por su contenido, y con ella la dependencia de su tarea;
- **`nucleo/src`, añadido por quien escribe esto**: `NucleoFuenteTest` y otros leen esos archivos, y parte de ese código (el de Android, el del canario) no va en la `.so` de linux. Con la `.so` sola, un cambio ahí tampoco repite los tests.

`jvm-check` y la app aplican el mismo archivo, así que vale para los dos y para todas las variantes. `medidas` es un `JavaExec` sin salidas, que siempre se ejecuta.

## Pruebas

Con `OraculoTest`, sin parar entre medias. El cambio es un byte de una constante de `pk/archivo.rs`, y se ha deshecho.

| | Antes | Con el arreglo |
|---|---|---|
| `jvm-check`, sin cambios | `UP-TO-DATE` | `UP-TO-DATE` |
| `jvm-check`, un byte de Rust (la `.so` cambia) | **`UP-TO-DATE`** | Se repite |
| `jvm-check`, con la caché de configuración | | Se guarda, se reutiliza sin cambios (`UP-TO-DATE`) y se reutiliza con el byte (se repite) |
| `:app:testDebugUnitTest`, solo con la línea de la `.so`, un byte | | Se repite; sin cambios, `UP-TO-DATE` |
| `:app:testDebugUnitTest`, solo con la línea de la `.so`, una línea en `canario.rs` (la `.so` no cambia) | | **`UP-TO-DATE`**: por eso va también `nucleo/src` |
| Lo mismo, con las dos líneas | | Se repite; sin cambios, `UP-TO-DATE` |

- **Las variantes:** `testDebugUnitTest`, `testPruebaAbortUnitTest`, `testPruebaCampoUnitTest` y `testCanarioUnitTest` tienen las dos entradas, preguntado a Gradle. De ellas solo se ha ejecutado la primera.
- **La guarda:** `NucleoFuenteTest.laSoYElRustSonEntradaDeCadaTest`, en rojo con el archivo de antes, y con cinco copias alteradas. En verde, con `CrateLicensesTest`, `VersionTest` y `SdkFijadoTest` (en `jvm-check`).

**Sin contrastar:** la suite entera y la CI, que compila de cero y no cambia. En la app no se ha probado antes del arreglo, ni con la caché de configuración: el archivo es el mismo.

## Revisión experto-seguridad-cripto

No cambia nada de lo que va en el APK. Cierra un verde falso: un fallo en el cifrado de Rust podía no verse en local.

## Revisión Ingeniero Móvil Senior

Son archivos y un `TaskProvider`, sin leer nada al configurar: compatible con la caché de configuración (`gradle/nucleo.gradle.kts`, `tasks.withType<Test>()`). El coste es repetir los tests cuando cambia Rust, también si solo cambia un comentario.

## Revisión Doctor Rust PhD

`cargoHost` ya tenía sus entradas (`src`, `terceros`, `Cargo.toml`, `Cargo.lock` y la *toolchain*) y su salida. Con el mismo código, la `.so` vuelve a salir igual, byte a byte, así que no repite tests de más.

## Textos para el Abogado Digital (revisión final)

Ninguno.
