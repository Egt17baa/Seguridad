# Tarea 3.4: la variante canario. Informe del implementador (24-12-2026)

**Estado: hecha, con la ronda de arreglos de la revisión y de R68 (§0), a falta de Android 16, que queda para la CI.** En Android 13 los controles dan positivo y el recorrido sale en rojo, como se esperaba. Las cuatro `.so` son idénticas a las de `4f075843`.

**Sobre la app de hoy, lo más importante:** abrir la bóveda deja una copia entera de ella, en UTF-16, en la memoria nativa. Tras abrir y bloquear sin más, sigue ahí en 5 de 10 pasadas (§4).

## 0 quinquies. Sin las reservas del JSON, y cinco pasadas (R79, §3)

| Qué | Dónde |
|---|---|
| La propiedad a `"0"`, antes de crear `appJson`. No borra nada: deja los búferes al recolector | `app/src/main/java/app/seguridad/core/Json.kt` |
| El tope, en un cargador de clases aparte y con su control (sin `appJson`, la biblioteca sí guarda), y la guarda: solo `appJson` escribe JSON en `app/src/main` | `app/src/test/java/app/seguridad/core/JsonTest.kt` |
| El recorrido falla si el tope no es 0, y el guion si no consta | `Juicio.kt`, `sinReservas`; `canario.sh` |
| Un volcado más, tras el barrido de «abrir y bloquear sin más». `java` junta los dos | `Recorrido.kt`; `Juicio.kt`, `sobraEnJava` |
| `canario.sh <apk> [pasadas]`: una por defecto y cinco en la CI. Las hace todas, instala en cada una y sale en rojo si alguna lo está | `scripts/emulador/canario.sh`, `.github/workflows/build-apk.yml` |
| Fuera `SinReservas`, su proveedor, su test y `CANARIO_SIN_RESERVAS` | |

- **`java` sigue informativo.** Pasa a `exige` en otro *commit*, cuando la CI dé 5 de 5 en las dos API. Al final, el guion dice en cuántas ha dado BIEN.
- **La importación lee con el `Json` de la biblioteca,** no con `appJson` (`ImportJson.kt`, `ImportKdf.kt`). Solo lee, y la guarda no le deja escribir.
- **Los dos volcados los juzgan `java` y `claves-java`** (B-1 de la revisión; en la primera versión, solo `java`).

**En rojo:** el tope, sin la propiedad; la guarda, con un `Json` propio en `VaultLimits.kt`; `JuicioTest`, mirando solo el último volcado y aceptando cualquier tope; `WorkflowHardeningTest`, sin las cinco pasadas y con el guion que no se para en un fallo. El guion, además, con un `adb` de mentira: ocho casos, con un fallo en medio, sin poder instalar, con un volcado olvidado, sin la línea de las reservas y con un número que no vale.

| Orden | Resultado |
|---|---|
| `:app:testCanarioUnitTest` | 15 tests, 0 fallos |
| `:app:testDebugUnitTest`, dirigidos | 1 043 tests, 0 fallos |
| `./gradlew -p jvm-check test`, entero | 3 339 tests, 0 fallos |
| `:app:lintDebug`, `checkLicense`, `checkCrateLicenses`, `checkAssets`, `scripts/check-cabeceras.sh` | Bien |

`nucleo/` no cambia. **Registro:** `r79-android13.txt`, con las tres pasadas.

**Los arreglos de su revisión:**

| Punto | Qué se ha hecho |
|---|---|
| B-1 | `claves-java` junta los dos volcados: `sobraEnJava`, con `CLAVES_EN_JAVA` |
| B-2 | `canario.sh` ya no llama esperado a un `java` en MAL: avisa de que vuelve al director. Sigue informativo |
| B-3 | La guarda de `JsonTest` reconoce textos y comentarios con una sola expresión y no vacía los que llevan `${`. Llega a un nivel de textos o llaves dentro de la plantilla |
| I-1 | El guion falla si falta alguno de los dos volcados |
| I-2 | Una pasada en rojo no cuenta en «BIEN en N de 5», y se dice |

En rojo antes: el de `"image/*"` y el de la plantilla, cada uno por su lado, con la forma anterior de quitar textos y comentarios; `JuicioTest`, mirando solo el último volcado y sin mirar las claves; y `WorkflowHardeningTest`, con el volcado que falta solo dicho. El guion, otra vez con el `adb` de mentira, en cinco tandas. **No se ha repetido el emulador:** `Recorrido.kt` compila en el APK de la variante. Dirigidos: `:app:testCanarioUnitTest`, 15 tests, y `:app:testDebugUnitTest`, 831, 0 fallos en los dos; `check-cabeceras.sh`, bien.

**Textos para el Abogado Digital:** ninguno nuevo.

## 0 quater. La copia del portapapeles (R76, punto 2)

**Resultado:** en Android 13 el control pasa 3 de 3, y la copia real ha salido en la tercera pasada con su marca, también tras bloquear. Las cifras, en `medidas-parte-3.md`. **Falta Android 16,** que lo da la CI.

| Qué | Dónde |
|---|---|
| La marca de cada copia: ninguna, de control o de un `Parcel` de `ClipData`. Se lee por `/proc/self/mem`, sin `unsafe` nuevo | `nucleo/src/canario.rs`, `Marca` y `en_un_parcel` |
| Las cuatro condiciones | `Juicio.kt`, `delPortapapeles` y `sobraBloqueada` |
| El control, veredicto `portapapeles`, exigido | `Recorrido.kt`, `conUnParcel`; `Juicio.kt`, `controlDelParcel`; `scripts/emulador/canario.sh` |

- **La marca no añade una columna al informe:** la de control pasa de 0 o 1 a 0, 1 o 2. No puede ser las dos cosas, porque las dos van justo delante de la copia.
- **«Ninguna en el paso anterior»** se mira en la memoria nativa y en las pilas, con marca o sin ella. En el montón de Java la contraseña está siempre en UTF-8.
- **El control es lo último que se mide,** cuando todo lo demás ya está medido, y antes de escribir los veredictos: así `cobertura` cuenta también ese barrido.

**En rojo.** Los tests y el código se escribieron a la vez; se vieron caer estropeando el código:

- Rust, `la_marca_de_un_parcel`: 6 de 6 cambios (cada una de las cuatro partes, el relleno y sin mirar la marca).
- `JuicioTest`: 7 de 7 cambios. Uno, perdonar la copia de otro campo cuando hay una buena de la contraseña, no lo detectaba al principio: se añadió el caso.
- `WorkflowHardeningTest`: sin exigir `portapapeles`, y **la línea de I-1 del repaso**: con `env: CANARIO_SIN_RESERVAS: 1` en el paso del canario cae ella sola. Era lo que faltaba en la §0 ter.

| Orden | Resultado |
|---|---|
| `cargo fmt --check` y `cargo clippy --all-targets -- -D warnings`, con y sin `--all-features` | Sin avisos |
| `cargo test --locked`, sin y con `canario` | 203 y 222 tests, 0 fallos |
| `:app:testCanarioUnitTest` | 16 tests, 0 fallos |
| `:app:testDebugUnitTest`, dirigidos | 1 007 tests, 0 fallos |
| `scripts/check-cabeceras.sh` | Bien |

**Registros:** `r76-android13-1.txt` a `-3.txt`. El emulador está borrado.

## 0 ter. Las 30 pasadas de R68-5 (27-12-2026)

**Resultado: `java` da BIEN en las 30.** Sin las reservas de `kotlinx.serialization` no queda la semilla ni ninguna entrada en el volcado de Java. La causa de la semilla queda probada. La de la pasada con dos entradas queda sin explicar (R76, que retira la regla de R68-5). **La 3.13 puede poner la propiedad.** Las cifras, en `medidas-parte-3.md`.

| Qué | Dónde |
|---|---|
| La opción: solo si existe el archivo `sin-reservas` de la app de prueba. Va en un `ContentProvider` no exportado, que Android crea antes que la aplicación, porque la biblioteca lee la propiedad una sola vez | `app/src/canario/java/app/seguridad/canario/SinReservas.kt`, `app/src/canario/AndroidManifest.xml` |
| `CANARIO_SIN_RESERVAS=1`, solo a mano. El guion falla si el resultado es de la prueba que no se ha pedido | `scripts/emulador/canario.sh:32` y `:64` |
| Tests | `SinReservasTest` (3), `WorkflowHardeningTest` (el guion, que la CI no la pide y que el proveedor no se exporta) |

**En rojo:** los tests se escribieron después que el código, que ya se había guardado sin cerrar. Se vieron caer estropeándolo: los 3 de `SinReservasTest`, y el de `WorkflowHardeningTest` tres veces, por el guion, por el manifiesto y por un workflow que la pide. En esta última cae antes, en una comprobación que ya existía: la línea nueva, por sí sola, no se ha visto caer hasta R76 (§0 quater).

**Ejecutado, con `ccr-ad702c64-hbv0n0` unida:**

| Orden | Resultado |
|---|---|
| `:app:testCanarioUnitTest` | 14 tests, 0 fallos |
| `:app:testDebugUnitTest`, dirigidos | 1 194 tests, 0 fallos |
| `./gradlew -p jvm-check test`, entero | 3 257 tests, 0 fallos |
| `:app:lintDebug`, `checkLicense`, `checkCrateLicenses`, `checkAssets`, `scripts/check-cabeceras.sh` | Bien |
| `cargo fmt --check`, `cargo clippy --all-targets --all-features -- -D warnings` | Sin avisos |
| `cargo test --locked`, sin y con `canario` | 203 y 221 tests, 0 fallos |

**Las `.so` publicadas** no se han vuelto a comparar. Aquí no cambia nada de `nucleo/`, y la unión trae el código de la 3.8, que cambia la de x86_64 (R73, punto 10).

**Para la 3.13:** en 6 de las 30 pasadas, copiar la contraseña deja una o dos copias en UTF-8 en la memoria nativa, y en 2 sigue una tras bloquear. La excepción de R70 no está programada. La de la pasada 18 estaba en un bloque que el núcleo ya había soltado; volvió al director, y R76 retira esa condición y pide la marca del `Parcel` (§0 quater).

**Registros:** `sinreservas-android13-1.txt` a `-30.txt`, `sinreservas-cortada-20.txt` y `cierre-*.txt`, en la carpeta de siempre. El emulador está apagado.

## 0 bis. Los cinco puntos del repaso corto

| Punto | Qué se ha hecho | Dónde |
|---|---|---|
| N-1 | Se compara por forma: una que el testigo no deja es fallo. Hay un segundo testigo que solo sale en la ficha, para los campos que solo salen ahí. El título y el usuario se comparan con el primero | `Juicio.kt`, `sobraBloqueada` y `testigoDe` |
| N-2 | La clave del adjunto en Base64, en el veredicto `java`, que hoy informa (R70, B2) | `Juicio.kt`, `esDelVeredictoJava` |
| N-3 | `newIdentityEntry` y `totpCode`, en el principal; `query`, en `Dispatchers.Default`, donde la hace la lista (`VaultList.kt:308`) | `Recorrido.kt` |
| N-4 | Corregidos los dos textos | §4, `medidas-parte-3.md` |
| N-5 | De una pila ya no se dice de quién es el bloque | `Juicio.kt`, `lineas` |

**En rojo antes,** con el comportamiento de `a41ba404` y los tests nuevos: 4 de los 11 tests de `JuicioTest` (N-1, N-5 y el rastro de los testigos). Aparte, `loQueSobraBloqueada` cae si todos los campos usan el primer testigo, `cadaAgujaTieneSuNumero` si falta el segundo y `lasClavesEnJava` si `java` no juzga la clave en Base64. N-3 no tiene test: lo ejecuta el recorrido.

**Ejecutado:** `:app:testCanarioUnitTest`, 11 tests, 0 fallos; `:app:testDebugUnitTest` dirigidos, 1 176, 0 fallos; `jvm-check` entero, 3 239, 0 fallos. El Rust no ha cambiado.

**Las diez pasadas de `medidas-parte-3.md` son de antes de estos cinco puntos.** Las tres con este código y las 30 de R68-5 están al final de ese archivo y en la §0 ter.

Las secciones 1 a 6 son de la primera entrega (`af52eadc`), con las correcciones apuntadas donde tocan. Manda la §0.

## 0. La ronda de arreglos

Todos los hallazgos de `tarea-3.4-revision.md` se sostienen en el código. Ninguno se ha descartado.

| Punto | Qué se ha hecho | Dónde |
|---|---|---|
| M-1, R68-7 | Las llamadas a la bóveda, en el hilo principal. Inventar, apuntar y leer agujas, en el desechable. Control nuevo en la pila del principal. Un hilo sin nombre legible es «desconocido» | `Recorrido.kt:348`, `Juicio.kt:115`, `canario.rs:381` |
| M-2, R68-8 | Veredicto `cobertura`, en `exige`, para todos los barridos. Lista cerrada por nombre exacto. Lo que ya no está al volver a mirar `maps` se cuenta aparte. Una línea de `maps` que no se entiende es un error | `Juicio.kt:148`, `canario.rs:381` y `:570` |
| M-3, R68-3 | Veredicto `claves-java`, en `exige`, con las cuatro | `Juicio.kt:172` |
| H-1, R68-9 | Se quita el byte alto en 64 bits. El control en un bloque exige dueño «vivo» también en el dispositivo | `asignador.rs:187`, `Juicio.kt:115` |
| El anillo, R68-9 | Un paso reinicia solo la cuenta. Caben 1 048 576 sucesos. Desbordarse es MAL en `cobertura` | `asignador.rs:118`, `:125` y `:142` |
| H-2, R68-10 | Se espera a que salga el fotograma con ese texto y a que el portapapeles avise. Si no, ERROR. El portapapeles no se lee, porque leerlo dejaría copias de la prueba | `CanarioActivity.kt:104`, `Recorrido.kt:272` |
| R68-6 | Forma de cada copia, 2FA de la entrada 1 como nunca mostrado, texto testigo, paso «abrir y bloquear sin más» y la regla de lo mostrado | `Juicio.kt:156`, `Recorrido.kt` |
| B-1 | El test exige cero en zonas nativas, y que una copia añadida suba la cuenta a uno | `canario.rs`, `no_se_encuentra_a_si_mismo_y_ve_una_copia` |
| B-2 | La *feature* solo se puede nombrar en una línea `#[cfg(feature = "canario")]` entera | `NucleoFuenteTest.kt:612` |
| B-3 | `leerInforme` y `parejas` rechazan una aguja desconocida | `Juicio.kt` |
| B-4, I-4 | El listado tiene que contener `canario.txt`. Un BIEN inesperado avisa | `scripts/emulador/canario.sh` |
| B-5 | `repartir`, función pura, con sus tests. También `presentes` y `pagina_de` | `canario.rs:436`, `:470` y `:499` |
| I-1, I-2 | `c_ulong` en `prctl`; `black_box` en el bloque | `canario.rs:803` y `:828` |
| I-3, H-3, H-4 | Sin cambios en el código. El paso «abrir y bloquear sin más» cubre H-3; H-4 está en R-13 | |

**Tres cosas que he decidido y conviene mirar en el repaso:**

1. **El texto testigo va en medio de lo pintado, no al final.** En una pasada previa, al final, dejaba 1 copia nativa y los demás campos 2. En medio deja 2, como ellos. El último texto pintado deja otras 6 en Java, sea el que sea. Parece que Android reutiliza por párrafos los búferes en los que mide el texto.
2. **`addAttachment` y `exportBackup` salen del hilo principal y pasan a `Dispatchers.IO`,** que es lo que hacen sus pantallas (`VaultAttachments.kt:71`, `VaultBackup.kt:100`). Las demás se quedan en el principal.
3. **La clave del adjunto en Base64** tiene que dar cero en nativa y pilas, pero en el volcado de Java solo se contaba: R68 nombra la de bytes. En estas diez pasadas tampoco está. Desde el repaso la juzga el veredicto `java` (§0 bis).

**Los rojos.** Muchos tests nuevos se escribieron a la vez que su código, no antes. **Todos los nuevos o cambiados, y todos los que quedaban pendientes, se han visto en rojo** devolviendo el código a como estaba o estropeándolo:

- Rust: 22 cambios. El test del anillo no detectó al principio que volviera a su tamaño antiguo; se amplió y ya lo detecta.
- `JuicioTest`: 10 de 10 en rojo, en cinco tandas.
- `NucleoFuenteTest`, `SourceTextsTest` y `WorkflowHardeningTest`: 5 y 2 en rojo, en dos tandas, con los tres que quedaban pendientes.
- El guion, además, con un `adb` de mentira: listado que falla, listado vacío, volcado olvidado, `cobertura` en MAL y veredicto ausente fallan; un BIEN inesperado avisa.
- **Sin test propio:** I-1, I-2 y las esperas de H-2. Las esperas se ejecutan en cada pasada, pero no se ha provocado que fallen.

**Qué se ha ejecutado, con el código final:**

| Orden | Resultado |
|---|---|
| Diez pasadas en Android 13 | 10 de 10 acaban; `agujas`, `controles`, `contaminacion`, `cobertura` y `claves-java`, BIEN en las diez. Cifras en `medidas-parte-3.md` |
| `cargo fmt --check`, `cargo clippy --all-targets --all-features -- -D warnings` | Sin avisos |
| `cargo test --locked` | 163, 7 y 3 tests, 0 fallos |
| `cargo test --locked --features canario` | 180, 7, 1 y 3 tests, 0 fallos |
| `:app:testCanarioUnitTest` | 10 tests, 0 fallos |
| `:app:testDebugUnitTest`, dirigidos | 1 175 tests, 0 fallos |
| `:app:lintDebug`, `checkLicense`, `checkCrateLicenses`, `checkAssets` | Bien |
| `./gradlew -p jvm-check test`, entero | 3 238 tests, 0 fallos |
| `scripts/check-cabeceras.sh` | Bien, 715 archivos |

**Las cuatro `.so`,** compiladas otra vez con el código final: las mismas sumas que en la §3. El APK de *release* no se ha vuelto a comparar entero; `app/src/main` y Gradle no se han tocado en esta ronda.

**El anillo** gasta unos 14 500 sucesos por paso, y no 8 000. Con 262 144 sitios el recorrido casi lo llenaba, y por eso se amplió a 1 048 576.

**Las 30 pasadas de R68-5** se hicieron después de esta ronda (§0 ter).

**Registros:** `/home/user/Seguridad/.superpowers/sdd/registros-canario/ronda-android13-1.txt` a `-10.txt`, y `ronda-previa-testigo-al-final.txt`. Solo números y nombres de aguja.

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
3. **En 1 de las 10 primeras pasadas, dos entradas enteras nunca mostradas seguían en el volcado de Java** tras bloquear. No sé por qué. En las diez de la ronda no se ha repetido, ni en las 30 sin reservas (§0 ter).
4. **Lo pintado deja copias en la memoria nativa,** las mismas que el texto testigo, que no pasa por la bóveda: 2. Parece del dibujo de Android: el testigo lo indica, no lo prueba.
5. **Abrir deja la bóveda entera en la memoria nativa,** en una copia en UTF-16 (R68-1). Tras abrir y bloquear sin más, en 5 de 10 pasadas; tras el último bloqueo, en 3 de 10. Lo que se ve encaja con `String(bytes, UTF_8)` en `Vault.kt:469`; no he seguido la llamada dentro de Android.

## 5. Dudas para el director

**Respondidas en R68.** Se dejan como se hicieron.

1. **¿Puede la mira 2 llegar a cero con texto pintado?** El plan dice que cualquier copia nativa es fallo. Las del hallazgo 4 salen de enseñar una ficha, y pasar la bóveda a Rust no las quita. Propongo exigir cero en lo nunca mostrado y en las claves, y contar lo mostrado, como en la mira 3.
2. **¿Se juzgan en el volcado de Java las claves y la maestra?** El plan solo juzga las entradas nunca mostradas. He seguido el plan y las demás se cuentan. Propongo juzgarlas también: en estas diez pasadas ninguna de las cuatro (maestra, KEK, clave de los datos y clave del adjunto en bytes) aparece ahí.
3. **El hallazgo 2, ¿a qué tarea va?** Mientras quede JSON de la bóveda en Kotlin, seguirá.

## 6. Sin medir

- **De la ronda:** la atribución del anillo en arm64 real, que es puerta de la etiqueta (R68-9). La vía de `PR_SET_DUMPABLE` sigue sin ejecutarse.
- **Android 16,** en la CI: el trabajo `emulador-canario` no se ha ejecutado nunca en GitHub. «Se acepta si» pide los controles en las dos API, así que **esa condición sigue abierta**.
- arm64 y armv7: compilan y no se han ejecutado.
- La memoria de la GPU del emulador (9 588 KiB) no se deja leer. El informe lo dice en cada paso.
- El anillo dice que el núcleo «ya soltó» un bloque; otro puede estar usando ya ese sitio.
- El límite R-13, con la pila de la variante, que puede no ser la publicada (R66).

## Revisión experto-seguridad-cripto

- **R76:** la excepción pide las cuatro cosas a la vez y no toca claves, pilas ni bloques vivos (`Juicio.kt`, `delPortapapeles`). El control usa el texto testigo y no llega al portapapeles.
- Las agujas se guardan tapadas, byte a byte y sin copia intermedia (`canario.rs:71`, `:247`). Una lista llena no pisa nada y deja el recorrido sin informe.
- **Ronda:** los cambios endurecen la medida. Lo que no se mira, un anillo que no atribuye o una aguja desconocida ya no pueden dar verde. El testigo y la maestra se guardan tapados entre pasos (`Recorrido.kt`).
- Las agujas vacías o de menos de 8 bytes se rechazan. Un volcado de Java cortado también (`canario.rs:672`).
- Del núcleo a la app solo salen cuentas y nombres de zona. La única salvedad son las copias de control para el montón de Java, de datos inventados.
- No cambian formatos, parámetros criptográficos ni dependencias. `app/src/main` no se ha tocado.

## Revisión Ingeniero Móvil Senior

- **R76:** solo llamadas públicas (`Parcel.obtain`, `ClipData.writeToParcel`), y el `Parcel` se recicla en `finally`.
- **Ronda:** el recorrido usa la bóveda como las pantallas, con `Dispatchers.Main`, y ningún `runBlocking` corre en el principal. Los barridos no lo paran, salvo su control: de 1,5 a 2,5 s, sin ningún aviso de Android sobre esta app.
- La variante no tiene `MainActivity`, no es depurable y lleva otro identificador y la clave de prueba pública. `FLAG_SECURE` puesto.
- Cada paso corre en un hilo que acaba con él (`Recorrido.kt`), para que lo suyo no quede en una pila viva.
- El volcado y la copia se borran en `finally`, y `canario.sh` falla si queda alguno.

## Revisión Doctor Rust PhD

- **R76:** `en_un_parcel` lee por archivo, sin `unsafe`, y da «no» si no hay sitio o no se puede leer.
- **Ronda:** ningún `unsafe` nuevo. Quitar la etiqueta solo sirve para comparar direcciones; se libera el puntero original (`asignador.rs:201`).
- `unsafe`: `prctl` (`canario.rs:837`) y el registro JNI (`:1025`), cada uno con su `SAFETY`. La memoria se lee por archivo, sin punteros.
- Todas las entradas pasan por `entrada`, así que ningún *panic* cruza. `NucleoFuenteTest` compara sus firmas con las de Kotlin.
- El `static` del búfer se excluye del barrido y se borra al acabar.

## Textos para el Abogado Digital (revisión final)

- `README.md:213` y `:214` (la segunda, cambiada en la ronda), y la fila de los trabajos a mano.
- Los textos de la variante, que no se publica: `Juicio.kt` (`TITULO`, `EXPLICACION` y siguientes) y `app/src/canario/res/values/strings.xml` («Prueba de memoria de Clavero»).
