# Informe: tarea 3.8 (el azar, el bloque, el texto y el JSON de la bóveda)

La etapa 1 y, desde «Etapa 2», la segunda.

Árbol `/home/user/clavero-parte-3r`, rama `local/parte-3-r`, desde `e226217b`. Sin subir. *Commits*: `63367cc2` (Rust), `2cb2f1ad` (*fuzzing*), `f965911e` (Kotlin), `ebf2d997` (el UTF-8 de un sustituto) y el de este informe.

**Resultado:** hecho lo de la etapa 1 (R69-6). Todo está en verde. Hay **nueve puntos para el director**; el 1 y el 2 conviene cerrarlos antes de la 3.11.

**La `.so` publicada:** arm64 y armv7 son idénticas byte a byte. La de x86_64 cambia: la misma GOT en otro orden. Está explicado abajo.

## Qué cambia

Nada de esto lo llama todavía la app.

| Archivo | Qué |
|---|---|
| `nucleo/src/lib.rs:35-36` | `mod bloque;` y `mod boveda;` |
| `nucleo/src/bloque.rs:26`, `:46`, `:87`, `:104`, `:135` | `Parte`, `escribir` (mide y reserva una vez), `leer` (comprueba el bloque entero sin reservar), `leer_exacto::<N>` y `numeros` |
| `nucleo/src/boveda/mod.rs:21` | `poner`: `push` con `reservar` |
| `nucleo/src/boveda/texto.rs:14` | `Texto`, sin `Debug`, `Clone` ni `PartialEq` |
| `nucleo/src/boveda/modelo.rs:14`, `:48-78`, `:116-129` | `Archivo`, `Hueco`, `Datos`, `DatosRef`, `Organizacion`, `Entrada`, `Version`, `Ficha` y los enumerados. Una `Version` no puede tener historial ni adjuntos: lo impide el tipo |
| `nucleo/src/boveda/json_leer.rs:42`, `:69` | `leer_archivo` y `leer_datos` |
| … `:94` | el tope de 16 niveles, antes de construir nada |
| … `:219` | los textos: escapes y UTF-8 malo, con `utf8_chunks` (R69-7) |
| … `:471`, `:562` | los enteros y su exponente, con la tabla de literales |
| … `:524`, `:824` | lo que se salta y las entradas, sin recursión |
| … `:938` | las repetidas de un conjunto o de un mapa, sin coste cuadrático |
| `nucleo/src/boveda/json_escribir.rs:22` | `escribir_datos`: mide, reserva una vez, con sitio para sellar encima (`sobre::SITIO`), y escribe |
| `nucleo/fuzz/` | los objetivos `bloque` y `json_boveda`, con diez semillas inventadas |
| `nucleo/tests/semillas.rs:14-17` | dos `mod`. No estaba en el encargo: hace falta porque compila el mismo `objetivos.rs` |
| `app/src/main/java/app/seguridad/nucleo/Bloque.kt` | el otro lado del bloque |
| `app/src/test/java/app/seguridad/nucleo/BloqueTest.kt` | 5 tests; el ejemplo es el mismo, byte a byte, que el de Rust |
| `app/src/test/java/app/seguridad/nucleo/formatos/JsonBovedaDiferencialTest.kt` | 12 tests, solo con el oráculo |

No hay `unsafe`, dependencias nuevas ni códigos nuevos. Los únicos avisos apagados son `expect(dead_code)` en `bloque.rs:7` y `boveda/mod.rs:7`, que avisan solos el día que sobren, y tres de conversiones en `por_potencia`, con su razón. En `nucleo/fuzz/src/lib.rs` se admite además que ese `expect` no se cumpla, porque allí el código sí se usa.

## Qué he ejecutado

| Orden | Resultado |
|---|---|
| `cargo fmt --check` | bien |
| `cargo clippy --all-targets --all-features --locked -- -D warnings` | sin avisos |
| `cargo test --locked` | 193 de la biblioteca (30 en mis módulos), 7, 0 y 3 de los demás; semillas, 48. 0 fallos |
| Mis tests en `--release`, y con `qemu` en armv7 y aarch64, con las semillas | 30 y 48 en cada uno, 0 fallos |
| Miri, `--lib -- boveda bloque::` | 29 bien y 1 saltado (`el_que_no_cabe`, por sus 512 MiB) |
| *Fuzzing* `json_boveda`, 3600 s | 14 592 016 entradas, sin fallos; lo leído se escribe y se vuelve a leer igual |
| *Fuzzing* `bloque`, 600 s | 12 449 679 entradas, sin fallos |
| `:app:testDebugUnitTest`, 10 clases dirigidas | 168 tests, 0 fallos: `BloqueTest` 5, `JsonBovedaDiferencialTest` 12, `CaracterizacionTest` 12, `NucleoFuenteTest` 31, `SourceTextsTest` 15, `AppNameTest` 12, `CryptoInventarioTest` 11, `PublishedFilesNameNoModelTest` 2, `WorkflowHardeningTest` 38 y `LicenciaGplTest` 30 |
| `./gradlew -p jvm-check test`, entero | 3 253 tests, 0 fallos. Corrió sobre `f965911e`; después solo cambiaron dos archivos de tests, que pasé con `cargo test` y `:app` |
| `scripts/check-cabeceras.sh` | bien |

**Rust contra el oráculo, a mano y sin subir.** Para no esperar a la etapa 2, pasé los mismos casos por el código de la 2.1.2 y por el de Rust: 1 010 000 al azar con la forma de una bóveda (campos, tipos, comas, claves repetidas y bytes cambiados) y 500 000 de números y UTF-8 malo. De ellos, 700 000 con el lector ya en su forma final. **Ninguna diferencia** en lo que se acepta, en lo que se rechaza ni en los bytes que se escriben, salvo 1 896 casos con `ED A0..BF`, que es la diferencia admitida (R69-7) y se excluyen. No sustituye a `jsonComoElOraculo`: no está en el repositorio y no ha corrido en ART.

**Las `.so` de *release***, compiladas con las marcas de `cargoAndroid`, SHA-256:

| ABI | En `e226217b` | Ahora |
|---|---|---|
| arm64-v8a | `0eb0305417c4124fb483e8cd2aa2279253badfc643c71efac1f77363e5c6d76e` | igual |
| armeabi-v7a | `966b4fd2723927b97c054fbecec353e9fb638be08d631defa43111d2b4816b96` | igual |
| x86_64 | `2cf903e91b64b29c2f6d31da414bf7583a62ec069aa12f8a8811324ebc882948` | `555b70902451f6915663b2fb453c59b04536dc3b081bf9778e0de915b70d676f` |

En x86_64:
- El tamaño es el mismo (1 357 208 bytes) y `.rodata` no cambia. No entra nada del código nuevo.
- La GOT tiene las mismas 535 entradas en otro orden. Por eso cambian 956 instrucciones, y las 956 apuntan a lo mismo que antes: lo he comprobado una por una.
- No es azar: cuatro compilaciones de cada versión dan siempre su mismo resultado. Con solo `boveda` ya cambia; con una función suelta sin usar, no.
- **No sé qué paso del compilador ordena así la GOT.** Es lo que falta por explicar.

## Los tests, en rojo

- **Sin implementar** (las funciones devuelven un error, `TODO` en Kotlin): fallan los 30 de Rust y los 5 de `BloqueTest`.
- **`JsonBovedaDiferencialTest`** no prueba código nuevo. Con el oráculo sustituido por «devuelve lo mismo que entra, byte a byte» fallan los 12.
- **Regla por regla:** 31 cambios sueltos en Rust, como quitar el tope, cortar un `Int` o sustituir el UTF-8 malo como la JVM. 29 los caza un test. Los otros dos no cambiaban nada, así que eran código de más y lo he quitado. En `Bloque.kt`, tres cambios juntos (bytes de sobra, el tope y leer con `Charset`) tumban 4 tests.
- Tres tests los escribí mal a la primera (el orden de los campos, los niveles y el número de reservas) y corregí el test, no el código.

## Lo que hace el oráculo y el plan no decía

Está todo fijado en los dos lados:

- Entre dos miembros de un objeto puede faltar la coma. En listas y en `tagColors`, no.
- Con la clave repetida, un `null` o un enumerado desconocido **no pone el valor por defecto: deja el anterior**. `"name":"x","name":null` da «x». En un campo que admite `null`, sí vale el último.
- Los booleanos valen en mayúsculas y entre comillas.
- `300000e-5`, que cita el plan, se rechaza: da 3.0000000000000004.
- En `types`, `tags` de un filtro y `tagColors`, queda la posición de la primera; en `tagColors`, con el valor de la última.
- **UTF-8 malo:** `ED` seguido de `A0..BF` da un U+FFFD en la JVM. En Rust, tres si está entero y dos si está cortado (`ED A0`), la regla de Android que trae la 3.5. El caso cortado no estaba en R69-7. Los dos lados lo fijan (`los_textos` y `elUtf8DeUnSustituto`). Falta verlo en ART.
- Al saltar un valor desconocido, dentro de una lista o de un objeto vale casi todo.

## Para la etapa 2

- `azar.rs`, `getrandom` y las entradas de prueba, con `comprobar-so.sh`.
- `jsonComoElOraculo` y `losEnterosComoElOraculo` contra Rust, con los casos de `JsonBovedaDiferencialTest` por los dos lados, y `unCampoDesconocidoMuyHondo`. `ED` seguido de `A0..BF`, entero o cortado, a la lista cerrada de diferencias.
- El paso de Miri para `boveda` y `bloque` en la CI y en `nucleo/README.md`: hoy la CI no lo pasa. Son unos cuatro minutos y medio aquí.
- El *fuzzing* no tiene paso en la CI, como el de la parte 2: sus semillas sí pasan en cada `cargo test`.

## Para el director

1. **El Base64 malo y el orden de abrir.** `leer_archivo` da `Danado` antes de que nadie mire la versión o el coste, como dice el contrato. Hoy se miran antes, y con un `data` malo la maestra buena sí abre la clave. La 3.11 pide «el orden de hoy»: para tenerlo, cada Base64 tendría que salir como su propio `Result`. ¿Se cambia el contrato?
2. **`null` con la clave repetida.** El plan dice «ese valor» y «la última». He seguido al oráculo. Conviene corregir el plan.
3. **Un número entre comillas que se acaba con los datos** (`"lastUnlockAt":"1`). La 2.1.2 lanza `StringIndexOutOfBoundsException`, que `VaultCrypto.read` no captura; Rust da `Danado`. Solo llega ahí un JSON sellado con la clave buena: una copia hostil con contraseña conocida. ¿Entra en las diferencias admitidas de la §2.2?
4. **La profundidad en la bóveda propia: aquí no hay diferencia; me equivoqué.** La 2.1.2 mira los 16 niveles siempre, también en la bóveda propia: `jsonNestingWithin` va antes de `if (copy)` (`Vault.kt:461-462` en `v2.1.2`). Lo fija `laProfundidadDeLosDatos` (R73).
5. **La memoria de unos datos hostiles.** Una entrada ocupa 592 bytes y su JSON más corto, unos 62: casi diez veces. Al crecer, la lista dobla su sitio y durante la copia conviven la vieja y la nueva. Si falta memoria da `SinMemoria`, sin cerrar la app. En una copia lo acota la 3.9, que debería contar ese doble. En la bóveda propia no hay tope.
6. **`Archivo` lleva un campo más, `sal_texto`** (`modelo.rs:14`). Los datos asociados usan el texto de la sal tal como viene, y de los bytes no se recupera siempre.
7. **Los exponentes en ART.** La tabla coincide con la JVM. Que Android redondee igual `10^n` no está comprobado; se puede mirar en el paso 6 de la 3.5.
8. **Un sustituto suelto se escribe como «?»**, igual que hoy: se pierde al guardar, y dos etiquetas distintas pueden quedar con el mismo nombre. No lo he cambiado.
9. **La condición de «24 MiB más el almacén».** `el_json_se_reserva_una_vez` lo demuestra en el PC con 24 MiB: una reserva del tamaño justo y nada más. En un móvil se mide en la puerta 1.

## Después de la revisión y de R73

Lo de arriba describe la etapa 1, `7dd1fa41`. Encima:

- **R73, 1 y 6.** `leer_archivo` ya no mira el Base64. `Archivo<'_>` guarda `sal_texto` y `envuelta_texto`, y `data` va prestado. `sal()`, `envuelta()` y `datos()` lo decodifican al pedirlo y, si está mal, dan `Autenticacion`. Uno malo no estorba a los otros (`el_base64_del_archivo`), y lo decodificado se borra también si falla a mitad (`el_base64_se_borra`).
- **R73, 2.** El código ya hacía lo del oráculo; se corrigió el plan.
- **R73, 3.** `vuelta`, en `JsonBovedaDiferencialTest`, cuenta como rechazo la `StringIndexOutOfBoundsException` solo si los datos se acaban dentro de un número entre comillas. `losDatosCortados` corta unos datos por cada sitio y comprueba que solo sale ahí.
- **R73, 8.** `dos_etiquetas_con_el_mismo_nombre`, en Rust y contra el oráculo.
- **B-1.** `cada_campo_en_su_sitio` y `cada_booleano_en_su_sitio` miran el modelo. Cruzar a propósito `username` con `password`, o `favorites` con `expiringSoon`, al leer y al escribir, los pone en rojo; `weak` con `noTotp` solo al leer, también.
- **B-2, la parte sin puente.** Los nombres de los cinco enumerados, en Rust y contra `entries` del oráculo, y las reglas sin caso. La de `savedAt` se ve en rojo si una versión hereda la fecha. Falta `jsonComoElOraculo`, que necesita las entradas de prueba.
- **I-1.** El *fuzzing* del archivo escribe lo leído, lo vuelve a leer y compara cada campo.
- **I-2.** Si `Texto` deja de llevar `Zeroizing`, sus tests no compilan.
- **I-3 e I-4.** En `Bloque.escribir`, cada parte solo tiene el sitio que se midió. Si el texto crece o encoge, se borra el bloque y da `ARGUMENTO_INVALIDO`. Un número de partes negativo se rechaza.
- **I-5.** Quitado.

## Etapa 2

*Commits*: `901897c6` (`clippy`), `cebf6e1c` (el diferencial contra Rust) y `abe8504f` (el azar), más el de este informe. Encima de `820d8dfc`, sin reescribirlo.

### Qué cambia

| Archivo | Qué |
|---|---|
| `nucleo/src/azar.rs` | `llenar`: pide los bytes al sistema con `getrandom::fill`; si falla, `Interno`. En los tests y con `test-rng`, `inyectado`: unos bytes puestos antes, por hilo; si no bastan, también falla y no los completa con los del sistema |
| `nucleo/src/jni/mod.rs`, `NucleoNativo.kt` | `probarJsonLeer` y `probarJsonArchivo` (solo `test-rng`) y `probarAzar` (solo `prueba-abort`) |
| `JsonBovedaDiferencialTest.kt` | cada caso pasa por los dos lados (`vuelta`, `archivo`). Nuevos: `jsonComoElOraculo`, `elArchivoComoElOraculo`, `losEnterosComoElOraculo` y `unCampoDesconocidoMuyHondo` |
| `ComprobarArt.kt` | `azarBien`, dentro de `comprobarPuente`, que `fa0-10.sh` corre con y sin CheckJNI. No va en `comprobarArt`, que también corre en la JVM, donde esa entrada no existe. `elAzarQueNoVale` prueba el control |
| `comprobar-so.sh`, `build-apk.yml` | la `.so` de *release* falla si lleva el nombre de una de las tres entradas, y la CI prueba que lo ve en la de `test-rng` y la de `prueba-abort`. Miri pasa también `boveda::` y `bloque::` |
| `NOTICE`, `notice.txt`, `LicensesScreen.kt`, `README.md`, `avisos-revisados.txt`, `funciones-revisadas.txt`, `CrateLicensesTest.kt` | O-1 a O-3, R-1 (`nadieEligeElMotorDeGetrandom`) y R-2 del Abogado, en el mismo *commit* que el crate |

**B-2.** `mutaciones` recorre los campos por el descriptor de la 2.1.2, y falla si alguno no está en el JSON de partida. En cada campo, y en cada elemento de lista, pone cada valor de su enumerado y otros 21 (`null`, tipos equivocados, fuera de rango…) de tres formas: sustituido, repetido antes y repetido después. Además, el campo cambiado por uno desconocido. Luego, 20 000 al azar con semilla fija para los datos, 2 000 para la lista de las versiones 2 y 3 y 20 000 para el archivo. Se exige que haya de los que se leen y de los que no.

**`ED A0..BF`.** No se excluye: se cambia por los U+FFFD que pone Android y se compara con lo que lee el oráculo de eso.

### Qué he ejecutado

| Orden | Resultado |
|---|---|
| `cargo fmt --check`; `clippy` con `-D warnings -W clippy::pedantic`, con todas las opciones, sin ninguna y con cada una | sin avisos |
| `cargo test --locked`, tests de la biblioteca | sin opciones 201, `canario` 218, `test-rng` 201, `prueba-abort` 204, `prueba-campo` 229 y `--release` 201; 0 fallos. Semillas, 48 |
| `qemu`, aarch64 y armv7 | 38 tests míos y 48 semillas en cada uno, 0 fallos |
| Miri | `boveda::` 30 (unos 6 minutos), `bloque::` 4 y 1 saltado, `azar` 3 |
| *Fuzzing*, repetido porque el lector cambió con R73 | `json_boveda`, 600 s: 1 318 938 entradas; `bloque`, 60 s: 612 642; sin fallos |
| `cargo deny --locked check`, `:app:checkCrateLicenses`, `check-cabeceras.sh` | bien |
| `:app`, 11 clases dirigidas, y los de `pruebaAbort` | 0 fallos |
| `./gradlew -p jvm-check test`, entero | 3 267 tests, 0 fallos y 0 saltados, con el código de `abe8504f` |
| `probarAzar` en la JVM, con `-Xcheck:jni` | 0, 32 y 4 096 bytes, dos llamadas distintas; −1 y 4 097 se rechazan |

**En rojo.** Los 20 tests del diferencial con la `.so` sin las entradas (`UnsatisfiedLinkError`). `el_azar_que_falla_no_da_ceros`, si se traga el error. Y diez cambios en el lector, cada uno visto por uno o más tests: 17 niveles, Base64url, `0e309`, el desbordamiento, un enumerado desconocido, una errata en `PASSPORT`, otra en `noTotp`, un `null` que devuelve el valor por defecto en los datos, otro en el archivo y el UTF-8 malo. Un undécimo, DEL en un valor desconocido, no lo veía ninguno: le he puesto su caso en `loQueSeSalta`, y ahora lo ve.

**`comprobar-so.sh`**, con la `.so` x86_64 de cada opción: ve las dos entradas del JSON en la de `test-rng`, `probarAzar` en la de `prueba-abort` y el marcador en las cuatro. Las tres de *release* pasan.

**Las `.so` de *release* cambian las tres**, aunque nadie llama al azar todavía:

| ABI | Antes de `getrandom` (`cebf6e1c`) | Con él (`abe8504f`) |
|---|---|---|
| arm64-v8a | `0eb0305417c4124fb483e8cd2aa2279253badfc643c71efac1f77363e5c6d76e` | `085ac6dd985158edbc1d67df6bb1647fc6533fff7d546560538e4ad457445fd4` |
| armeabi-v7a | `966b4fd2723927b97c054fbecec353e9fb638be08d631defa43111d2b4816b96` | `750e3c591ffba61751269c578c1fca87ed1eeae708107d6b86d896df805e0d26` |
| x86_64 | `b9b8d1efc0e75175195b83abf69b2c59af763f21f92b9889f3ed0e94a6aeeef2` | `38c16854741409c601eacb2ce6c7bf52b043c4b83d608732b9bd19ae9837dee6` |

- Miden lo mismo, importan y exportan los mismos símbolos, y ninguna lleva «getrandom» ni «/dev/urandom»: el código del crate no entra hasta que lo use la 3.11.
- En arm64 y x86_64 hay el mismo número de cada instrucción; en arm64 solo cambian 15 bytes de código. En armv7, compilada con símbolos, las 1 885 entradas de la tabla tienen los mismos nombres y tamaños.
- Las `.so` cambian solo de orden, comprobado pieza a pieza en las tres ABI. Con `getrandom`, por declarar la dependencia; la de x86_64, desde `6c73bf70`, por el `impl` nuevo de `json_leer.rs`. Lo ha comprobado el revisor.

### Lo que falta y no se puede hacer aquí

- `probarAzar` en Android 13 y 16, con y sin CheckJNI: lo hace `fa0-10.sh` en la CI. No se ha ejecutado en ART.
- El paso nuevo del control en la CI no se ha ejecutado allí; aquí he pasado el guion a mano con las mismas `.so`.
- R-3 del Abogado (una frase en `CLAUDE.md`) es del dueño.

## Revisión experto-seguridad-cripto

- **Dato hostil:** sin recursión (`json_leer.rs:524`, `:824`); 100 000 niveles con 64 KiB de pila (`la_profundidad_no_usa_pila`). Cada reserva del lector puede fallar y da `SinMemoria`: probadas las 99 de unos datos y las 9 de un archivo.
- **Coste:** 40 000 etiquetas repetidas de 200 letras no cuestan el cuadrado (`muchas_repetidas`).
- **Borrado:** los textos y el JSON van en `Zeroizing`. Con un error al final, se borra lo mismo que en una lectura buena (`sin_memoria_en_cada_reserva`). Los números, los booleanos y las clases de una entrada no van en `Zeroizing`: los borra el asignador al soltar el almacén.
- **Sin fugas:** ni `Texto` ni los tipos de la bóveda tienen `Debug`. Los errores son códigos.
- **Formatos y criptografía:** no cambia ninguno.
- **Azar (etapa 2):** solo el del sistema (`azar.rs`), sin motor elegido con `--cfg` (`nadieEligeElMotorDeGetrandom`). Un fallo es un error, nunca ceros. El generador inyectado y las entradas de prueba no están en la `.so` de *release*: `comprobar-so.sh` lo mira por su marcador y por su nombre. En el DEX del APK queda la declaración de las tres entradas, sin código detrás: llamarlas da un `UnsatisfiedLinkError`.
- **Límite:** esta es mi propia revisión. Falta la independiente, «completa y sola», que pide el plan.

## Revisión Ingeniero Móvil Senior

- `Bloque.kt` no usa Android, no copia de más y nunca pasa un texto por un `Charset`. `Bloque.letras` da un `CharArray` para poder borrar un secreto; `Bloque.texto` da un `String`, que no se puede borrar, y es solo para lo que no lo sea.
- Las partes leídas son vistas del bloque: dejan de valer cuando se borra. Lo dice su KDoc.
- Un número de partes enorme no reserva nada por él.
- En la etapa 1 no hay llamadas nativas nuevas. Las tres de la etapa 2 son de prueba: la app no las llama y su `.so` no las tiene. En el DEX sí queda su declaración, en `NucleoNativo`.

## Revisión Doctor Rust PhD

- `clippy::pedantic` sin avisos, edición 2024, sin `unsafe`, sin `unwrap` fuera de los tests.
- Las operaciones de los enteros usan `wrapping_*` donde la 2.1.2 da la vuelta, y `checked_*` o `saturating_*` en lo demás, porque `overflow-checks` está encendido.
- Miri, *release*, armv7 y aarch64 en verde.
- **Etapa 2:** las tres entradas pasan por `entrada`, con sus firmas de `RegisterNatives` comprobadas en su línea `SAFETY`. Todo el `unsafe` nuevo es ese registro.
- `Medida` y `Escrito` recorren el mismo código (`json_escribir.rs:39`), así que lo medido y lo escrito no pueden separarse sin que falle.

## Textos para el Abogado Digital (revisión final)

En la etapa 1, ninguno. En la 2, los de su dictamen de `getrandom`, puestos tal cual: `NOTICE` y `notice.txt`, el título de `LicensesScreen.kt:48` y dos frases del `README.md` (O-1, O-2 y R-2).
