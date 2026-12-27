# Tarea 3.5: informe

24-12-2026. Rama `local/parte-3-b`, desde `e09ed02f`, con la ronda de `tarea-3.5-revision.md` y `director-parte-3-r69.md` sobre `9a1f0f3d`. El 27-12-2026 se añaden los pasos 5, 2 y 3 y lo de R73-7, con la 3.8 (etapa 1) unida: están los seis pasos.

**En una línea:** la pila está medida (lo más hondo, abrir algo cifrado con X-Wing, baja unos 68 KB; con el puente, 70 640 bytes; la `ZONA` provisional sigue en 104 KiB, y se fija en la 3.12) y `PuenteSolo` llama ya a cada entrada del puente. **En ART no lo he ejecutado:** queda para la CI.

## Qué cambia

| Archivo | Qué |
|---|---|
| `nucleo/tests/pila.rs` (nuevo) | La medida: `mod hilo`, la búsqueda (`fn buscar`), los 77 casos, el control del método (`fn control`) y el de la 3.12 (`FILAS` y `fn se_exige`) |
| `nucleo/Cargo.toml` | `[[test]] name = "pila"`, sin arnés, como `semillas`. Ninguna dependencia |
| `docs/superpowers/handoff/sdd-3.0/medidas-parte-3-pila.md` (nuevo) | Las cifras |
| `app/src/pruebaAbort/…/EntradasDelPuente.kt` (nuevo) | `ENTRADAS`, doce comprobaciones que llaman a las 43 entradas, y `comprobarEntradas` |
| `app/src/pruebaAbort/…/PuenteSolo.kt:27-31` | Las ejecuta después de `comprobarPuente`, si ese fue bien |
| `app/src/test/…/nucleo/CryptoInventarioTest.kt` | `puenteSoloLlamaACadaEntrada` |
| `app/src/testPruebaAbort/…/EntradasDelPuenteTest.kt` (nuevo) | La misma lista en la JVM, y de dónde sale cada resultado fijo |

`nucleo/src/` no se toca, tampoco en la ronda, ni `marcadores.rs`: no ha hecho falta. Por eso no he comparado las tres `.so` de Android ni la de `pruebaAbort`. En la primera entrega sí compilé el `cdylib` de *release* de linux-x86_64 en el mismo directorio con el `Cargo.toml` de antes y con el nuevo: es idéntico, SHA-256 `6f3aedcef662e2b03584eac515dcf3d046a374fae2c33c9189626af6c743fc72`.

## La ronda

Todos los hallazgos se sostienen en el código. Ninguno se ha rechazado.

| Hallazgo | Qué se ha hecho |
|---|---|
| M-1, R69-1 | `fn boveda`, `fn otras_derivaciones`, `fn archivos` y `fn archivos_de_clave_publica` en `pila.rs`: 27 casos más con el de `argon2` solo, 77 en total. La bóveda y las dos de la identidad, en `FILAS`. Envolver no puede fallar por la maestra: el caso de la equivocada es solo el de abrir, y busca la clave que sale de ella |
| M-2 | `fueraDeLaLista`, en `CryptoInventarioTest.kt`: cada `private fun x(): Boolean` una vez, y solo una, en `ENTRADAS`. Contrapruebas: la línea quitada, comentada, repetida, y una función nueva sin ella |
| M-3, R69-3, R69-4 | El control es por operación (`fn main` y `fn se_exige`): 2 trozos o más, del derecho o del revés. ChaCha20-Poly1305 vale por su clave o por la de Poly1305. Camellia, en `FILAS`. El test imprime los pares «sin control». La cabecera está corregida |
| B-1 | `fn marcar` apunta dónde acaba el marco de la prueba, y lo que hay ahí se cuenta aparte. El punto 5 del documento estaba mal y se ha rehecho |
| B-2 | `.expect` en los ocho, y `decap` se compara con lo encapsulado |
| B-3 | El test imprime lo que baja una operación vacía |
| B-4 | El comentario; una llamada tras soltar, con `ARGUMENTO_INVALIDO`, en los cuatro tipos de manejador; el texto y el archivo con archivo de clave de la 1.3.0; y `DE_ABC` y la huella, contra el oráculo |
| I-1, I-2, I-3 | El hilo espera sin llamar a nada y no se lee por encima de `base`; `dyn Fn() + Sync`; 64 KiB sin permisos debajo de la pila |
| H-1 | En el documento, con la cuenta |

- **`version()` sigue valiendo con cualquier `n.n.n`.** No está en el arreglo mínimo de B-4. `NucleoPuenteTest.kt:44` ya la compara con la de Cargo.
- **La guarda de la `ZONA`** espera a la 3.12. El test imprime la línea «pila: la más honda baja … bytes; por 1,5, a 4 KiB: … KiB».

## El repaso de la ronda

N-1 (`mod canario` en `pila.rs`) lo ha arreglado la coordinación en la rama, ya unida aquí. Los demás se sostienen en el código. Quedan para la 3.12 los dos puntos que el repaso le deja: que el brazo que borra mire también `de_la_prueba`, y que cada par sin señal reciba su copia puesta adrede.

| Hallazgo | Qué se ha hecho | Visto en rojo |
|---|---|---|
| N-2 | `fn nucleo`, `#[inline(never)]`: todas las llamadas al núcleo pasan por ella, con los argumentos por valor hechos fuera y los `.expect` también. El control del método lo comprueba. Medidas repetidas | Con `#[inline(always)]`, falla el control |
| N-3 | Fila de «la clave del archivo», al crearlo y al empezar a abrirlo. En la bóveda cuenta solo la clave de la maestra, con la excepción escrita de envolver por software | Con otra aguja en su sitio, las dos operaciones sin señal; sin la fila de la bóveda, también |
| N-4 | `const ZONA`, 104 KiB, y su `assert!` en *release* | Con 96 KiB |
| N-5 | Toda función de primer nivel sin parámetros de `EntradasDelPuente.kt`, salvo `archivo`, tiene que estar en la lista | Las contrapruebas del test, con cinco formas de escribirla |
| N-6 | La frase dice ya que vale solo para el caso suelto del crate | |

## Paso 6: el UTF-8 que sustituye

- **`sustitucionDistinta`** (`ComprobarPlataforma.kt`) compara `String(bytes, UTF_8)` y `toByteArray(UTF_8)` con la regla escrita en `leerSustituyendo` y `escribirSustituyendo`: medio millón de secuencias, todos los sustitutos codificados y todas las unidades sueltas. `comprobarArt` la ejecuta en ART, así que un verde de `fa0-10.sh` en las API 33 y 36 quiere decir que las dos siguen la regla, y un rojo da los bytes y cuántos caracteres salieron.
- **La lista cerrada** en la que la JVM se aparta de la regla tiene un solo caso: `ED` seguido de `A0` a `BF`. Entero (`ED A0 80`) da uno en la JVM y tres en Android; cortado (`ED A0`), uno y dos. Lo segundo no estaba en R69-7. Lo he buscado en la JVM con todas las secuencias de dos bytes y todas las de tres y cuatro con los valores límite: no hay otra diferencia.
- **Al escribir** no hay diferencia: un sustituto suelto da `?`.
- **Falta que lo diga ART:** no lo he ejecutado. Hasta ese verde, la regla de la 3.8 no se congela.
- **`fa0-10.sh`:** una línea más en el registro, después del resultado de ART. No cambian el montón, los marcos ni ninguna condición.
- **Es la regla de `utf8_chunks`:** la he comparado aparte, en Java y en Rust, con 471 811 secuencias, y dan lo mismo. Esa comparación no queda en la suite; la hará el diferencial de la 3.8.

## Pasos 5, 2 y 3

| Archivo | Qué |
|---|---|
| `app/src/pruebaAbort/…/ResultadoSinSitio.kt` (nuevo) y su test | CS-1: con el montón lleno y sitio solo para la excepción, llega `SIN_MEMORIA` |
| `app/src/pruebaAbort/…/ComprobarPlataforma.kt`, `potenciasDeDiez` | R73-7 |
| `scripts/emulador/fa0-10.sh` | El bloque «CS-1», después del control del puente. El montón y los marcos no cambian |
| `nucleo/tests/direcciones.rs` (nuevo) y su `[[test]]` en `nucleo/Cargo.toml` | Los 64 MiB seguidos en 32 bits |
| `nucleo/src/canario/medida_pila.rs` (nuevo), `mod` y registro en `nucleo/src/canario.rs` | Pinta y lee la pila. Solo con la *feature* `canario` |
| `app/src/canario/…/PilaDelPuente.kt` y `scripts/emulador/pila.sh` (nuevos) | La medida en ART, para la CI |
| `scripts/nucleo/pila-puente.c` y `pila-puente.sh` (nuevos) | La misma medida en x86_64, arm64 y armv7 sin ART, a mano |
| `scripts/nucleo/todos-con-tests.sh` (nuevo) | Falla si un binario de tests no ejecuta ninguno, o si falta alguno |
| `.github/workflows/build-apk.yml` | La línea de armv7 pasa por ese guion, y el paso «The stack through the bridge» en `emulador-canario` |
| `NucleoFuenteTest`, `WorkflowHardeningTest` | Fijan lo anterior, con sus contrapruebas |

- **Paso 5, CS-1.** En la JVM da `SIN_MEMORIA`. En ART, sin ejecutar.
- **Paso 5, armv7.** Con las direcciones ocupadas, Argon2id cabe en un hueco de 64 MiB y 4 KiB. Con 16 huecos a los que les falta una página (1 024 MiB libres) da `KDF_NO_CABE`, sin cerrar el proceso. **No dice cómo están las direcciones en un móvil de 32 bits:** es puerta de la etiqueta.
- **R73-7.** `fa0-10.sh` escribe qué exponentes de `10.0.pow(n)` no dan el literal y con qué bits, sin fallar. Va en el proceso de `ResultadoSinSitio` y no en `comprobarArt`, porque el guion pide de este un texto exacto.
- **Paso 2.** Las cifras, en «A través del puente» de `medidas-parte-3-pila.md`. H-1 no se confirma en las entradas hondas; en los lotes el búfer cuenta, una vez en armv7 y dos en x86_64 y arm64. La autoprueba sale como «no borra» y queda fuera de la regla (R74).
- **Paso 3.** El registro de la CI #214 (armv7) enseña que corrían todos los binarios, `semillas` incluido. El guion lo exige desde ahora; `tests/canario.rs`, que necesita su *feature*, es la única excepción por nombre, con los tests de documentación.

## Paso 1

Las cifras, en `medidas-parte-3-pila.md`. Lo que decide algo:

- **La clave derivada de la maestra queda en la pila** en las cuatro configuraciones: entera con instrucciones de AES, y a trozos sin ellas.
- **La `ZONA`:** la regla da ahora 100 KiB por 101 bytes. En otra versión del test, un mensaje firmado pedía 104. No la bajo.
- **De 18 a 36 operaciones, según la configuración, no dejan ninguna señal** (Twofish, los lotes de Serpent y Camellia, HMAC…). En la 3.12 necesitan una copia puesta adrede.
- **Qué copias quedan cambia con el binario.** H0 dejó de verse y volvió durante la ronda sin tocar el núcleo. El control falla hacia el rojo.

## Paso 4

- **El test lee las entradas de las cuatro clases** (todas las `external fun` salvo `probar*`, que la `.so` publicada no tiene) y pide una llamada de cada una en `EntradasDelPuente.kt`, sin contar comentarios. Lleva dos contrapruebas: una llamada comentada y una entrada nueva. Pide también que cada comprobación esté en la lista que se ejecuta.
- **Límite:** es un test de código fuente. Ve que la llamada está escrita, no que se ejecute. Que se ejecutan todas lo enseña `EntradasDelPuenteTest`, porque cada comprobación pide todos sus resultados.
- **Resultados conocidos:** RFC 9106 y 7914, los resúmenes de «abc», dos `SG1:` y dos `.sgenc` de la 1.3.0 (con contraseña y con archivo de clave), la bóveda de la 1.1.1 y los vectores de `seguridad-pk.json`. Lo sellado se vuelve a sellar con su sal y su *nonce* y tiene que dar los mismos bytes. Los seis cifrados, contra el oráculo de la v2.1.2.
- **`fa0-10.sh` no hay que cambiarlo**, leído contra el código: la salida buena es la misma (pid, seis pasos, `PUENTE_BIEN`, `salida 0`), los nombres de los fallos solo llevan letras y espacios, y lo nuevo va después de soltar el montón, así que no añade errores de memoria ni marcos. Ya se ejecuta con CheckJNI y sin él. No lo he ejecutado.
- `PUENTE_BIEN` («el montón lleno y las excepciones pendientes») no nombra las entradas. Está en `InformeDeCierre.kt`, fuera de mi alcance.

## Qué he ejecutado

| Orden | Resultado |
|---|---|
| `cargo test --locked --release --test pila` en x86_64, x86_64 por software, arm64 y armv7 (qemu) | Las cuatro, salida 0: 77 casos, 5 veces cada uno |
| `cargo fmt --check` | Sin cambios |
| `cargo clippy --locked --all-targets --all-features -- -D warnings` | Sin avisos |
| `cargo test --locked`, y otra vez con `--release` | Las dos, 173 tests, 0 fallos (163, 7 y 3), y `pila` y `semillas` |
| `:app:testPruebaAbortUnitTest --tests 'app.seguridad.pruebaabort.*'` | 23 tests, 0 fallos (`EntradasDelPuenteTest`, 5) |
| `:app:testDebugUnitTest` con `CryptoInventarioTest`, `NucleoFuenteTest`, `SourceTextsTest`, `AppNameTest`, `PublishedFilesNameNoModelTest`, `WorkflowHardeningTest` y `LicenciaGplTest` | 140 tests, 0 fallos |
| `./gradlew -p jvm-check test`, entero | 3 238 tests, 0 fallos, ninguno saltado |
| `scripts/check-cabeceras.sh` | 709 archivos con la cabecera, sin errores |

`jvm-check` no incluye los tests de `src/testPruebaAbort`: esos solo los ejecuta la segunda orden de Gradle, que en la CI es del trabajo `prueba-abort`. No he compilado el APK de esa variante, solo su código.

La tabla es de la ronda anterior. **En el repaso y el paso 6**, con N-1 unido:

| Orden | Resultado |
|---|---|
| `pila` en *release*, en las cuatro configuraciones | Salida 0; 77 casos, 5 veces cada uno |
| `cargo fmt --check` | Sin cambios |
| `cargo clippy --locked --all-targets -- -D warnings -W clippy::pedantic`, con `--all-features` y sin él | Sin avisos |
| `cargo test --locked` | 173 tests, 0 fallos; con `canario`, 191; con `prueba-abort`, 176; con `prueba-campo`, 201; todos sin fallos |
| `scripts/check-cabeceras.sh` | 718 archivos con la cabecera, sin errores |
| `:app:testPruebaAbortUnitTest --tests 'app.seguridad.pruebaabort.*'` | 24 tests, 0 fallos |
| `:app:testDebugUnitTest`, las siete clases de arriba | 142 tests, 0 fallos |

`jvm-check` no lo he repetido: va entero al cerrar la tarea. `nucleo/src/`, `Cargo.toml` y `Cargo.lock` no cambian desde `9de1bacd`, así que no he vuelto a compilar las `.so`.

**En rojo, en el repaso y el paso 6.** Los de Rust, en la tabla del repaso. Los de Kotlin los escribí junto con el código, y el rojo es de después, con cambios puestos adrede: con la regla que da por bueno un sustituto, `elUtf8QueSustituye`; sin la línea en `comprobarArt`, `lasComprobacionesDeArt`; y con la expresión de antes, `puenteSoloLlamaACadaEntrada` (N-5).

**En rojo, en la ronda:**

- `pila`, sin `boveda()`: «filas ["Bóveda: la clave derivada de la maestra"]». Con Twofish en una fila: sus tres operaciones sin señal. Sin cambiarle nada, también cayó por operaciones que no daban la suya: la bóveda al envolver, por software, y los lotes de AES en arm64 y de ChaCha20 en armv7. A la primera se le añadió H0 (el repaso lo quitó y escribió la excepción); los lotes no entran en el control y salen como «sin control».
- `puenteSoloLlamaACadaEntrada`, sin la línea de «mensajes» en `ENTRADAS`.
- `EntradasDelPuenteTest`, al quitar los `…Soltar` de los flujos, las firmas de archivo y los contactos: «falla: archivos cifrados, archivos firmados, archivos para un contacto». Al quitar el de las identidades: fallan las cinco comprobaciones que abren una.
- El texto y el archivo con archivo de clave, `DE_ABC` y la huella pasaron a la primera: comparan con datos que ya estaban, y no los he visto en rojo.

**En rojo antes, en la primera entrega:** `puenteSoloLlamaACadaEntrada`, con 43 entradas sin llamar (12 tests, 1 fallo). Al leer solo `PuenteSolo.kt` cuenta también `aead`, que ya se llamaba desde `ComprobarArt.kt`: de verdad faltaban 42. El plan dice que faltaban «las de la clave pública y `tarjetaNombre`»; faltaban también las de los formatos, la bóveda y casi todas las primitivas.

## Los pasos 5, 2 y 3: qué he ejecutado

Sobre la unión:

| Orden | Resultado |
|---|---|
| `cargo fmt --check` | Sin cambios |
| `cargo clippy --locked --all-targets -- -D warnings -W clippy::pedantic`, con `--all-features`, sin él, con `canario`, y en armv7 | Sin avisos. En armv7 salieron dos en `direcciones.rs`, corregidos: la CI no lo ejecuta ahí |
| `cargo test --locked` | 203 tests, 0 fallos; con `canario`, 221; con `prueba-abort`, 206; con `prueba-campo`, 231; en *release*, 203 |
| `todos-con-tests.sh cargo test … --release` en armv7, con qemu | Salida 0: 193, 7, `direcciones` 1, `pila` 77, `semillas` 48 y `twofish` 3 |
| `direcciones` en armv7, tres veces | La misma línea las tres |
| `pila-puente.sh`, y `PilaDelPuente` en la JVM con CheckJNI y sin él | Acaban bien; las 5 veces dan lo mismo |
| `:app:testPruebaAbortUnitTest --tests 'app.seguridad.pruebaabort.*'` | 26 tests, 0 fallos |
| `:app:testDebugUnitTest`, las siete clases de siempre | 143 tests, 0 fallos |
| `:app:testCanarioUnitTest --tests 'app.seguridad.canario.*'` | 11 tests, 0 fallos |
| `./gradlew -p jvm-check test`, entero | 3 258 tests, 0 fallos, ninguno saltado |
| `scripts/check-cabeceras.sh` | 738 archivos con la cabecera, sin errores |

**Las cuatro `.so` son idénticas a las de la rama a la que se une** (`4eec1597`; lo unido después son documentos), compiladas las dos en la misma máquina. SHA-256:

| `.so` | SHA-256 |
|---|---|
| arm64 | `0eb0305417c4124fb483e8cd2aa2279253badfc643c71efac1f77363e5c6d76e` |
| armv7 | `966b4fd2723927b97c054fbecec353e9fb638be08d631defa43111d2b4816b96` |
| x86_64 | `555b70902451f6915663b2fb453c59b04536dc3b081bf9778e0de915b70d676f` |
| `prueba-abort`, x86_64 | `898210794cde6cdd330bb56f21c98a90e40960564c1f166aa06e00851f5b3bf9` |

Las dos de x86_64 cambian frente a `5fb8163c` por la 3.8, no por esta tarea.

**En rojo:**

- `ResultadoSinSitioTest`, con el núcleo cambiado adrede para dar `INTERNO`: «el núcleo dice otra cosa: INTERNO». Antes había fallado también sin el cambio, porque el programa cargaba clases con el montón ya lleno; está corregido, y el rojo que cuenta es el de después.
- `direcciones`, en su primera versión: `SinMemoria` en lugar de `KdfNoCabe`, porque llamaba a la autoprueba y no a la derivación.
- `todos-con-tests.sh`, a mano y en `aBinaryWithNoTestFailsTheRunOfTheCore`: un binario con 0, uno que falta y uno sin su línea dan 1, y un fallo de `cargo` conserva su código.
- `WorkflowHardeningTest`, porque `pila.sh` no estaba en la lista cerrada de guiones.
- `NucleoFuenteTest` y las fijaciones nuevas de `WorkflowHardeningTest` no los he visto en rojo antes: llevan contrapruebas.

## Los cuatro Bajos de la revisión de los pasos 2, 3 y 5

| Hallazgo | Qué se ha hecho | Visto en rojo |
|---|---|---|
| P-1 | `leer(todo)` da también la palabra más honda, sin filtro, y hay un segundo control, `disperso`. Los guiones exigen los dos | El control disperso, con filtro: 4 096 bytes de los 65 536 |
| P-2 | `PilaDelPuente.kt` y `pila-puente.c` miden las 43 entradas, también `version` y las de soltar: no hay ninguna excluida. `laPilaSeMideEnCadaEntrada`, en `CryptoInventarioTest`, lo exige en los dos | Las contrapruebas del test: la línea quitada, comentada o sin medir, y una entrada nueva |
| P-3 | `scripts/nucleo/pila-entradas.sh`: la lista exacta de nombres y los controles, para ART y para qemu | Sin «Mensaje, abrir», «falta Mensaje, abrir»; y en `theMeasureOfTheStackIsBelievedOnlyWhole`, sin cada una |
| P-4 | `todos-con-tests.sh` también en la ejecución con `canario`, que exige `tests/canario.rs` | Las contrapruebas de `aBinaryWithNoTestFailsTheRunOfTheCore`, con las dos órdenes |
| Informativo | `fa0-10.sh` escribe las potencias de diez antes de que CS-1 pueda fallar | No |

- **Ninguna cifra de las más hondas ha subido por quitar el filtro,** así que la `ZONA` no cambia. Las medidas nuevas no pasan de 35 KB.
- **`#[inline(never)]`** no se toca (R75), y `pila-puente.sh` sigue a mano.

**Qué he ejecutado,** con `40c510ba` unido:

| Orden | Resultado |
|---|---|
| `cargo fmt --check`; clippy pedantic con `--all-features`, sin él, con `canario`, y en armv7 con `canario` | Sin cambios ni avisos |
| `cargo test --locked` | 203 tests, 0 fallos; con `canario`, 221; con `prueba-abort`, 206; con `prueba-campo`, 231; en *release*, 203 |
| `todos-con-tests.sh`, con `canario` y en armv7 con qemu | Salida 0 las dos; `tests/canario.rs` ejecuta 1 |
| `pila-puente.sh`, en las tres ABI | Salida 0: 123 líneas en cada una |
| `PilaDelPuente` en la JVM, con CheckJNI y sin él | Acaba bien, con las 126 líneas |
| `:app:testDebugUnitTest`, las siete clases de siempre | 145 tests, 0 fallos |
| `:app:testPruebaAbortUnitTest` y `:app:testCanarioUnitTest`, dirigidos | 26 y 14 tests, 0 fallos |
| `scripts/check-cabeceras.sh` | 741 archivos con la cabecera, sin errores |

- **Las cuatro `.so` dan las mismas sumas de arriba,** antes y después, y lo unido después no toca `nucleo/`.
- **`jvm-check` entero no se ha repetido.**
- **Fallos que salieron al probar, ya corregidos:** `mal_la_pila` salía sin decir el motivo con `set -e` y `pipefail` cuando la lista no cuadraba, y `laPilaSeMideEnCadaEntrada` no leía bien las medidas dentro de un `for` ni la macro de C.

## Sin medir

- **ART, en las API 33 y 36, con CheckJNI y sin él:** las entradas del paso 4, CS-1, las potencias de diez, el UTF-8 del paso 6 y la pila a través del puente. Todo está en la CI y no lo he ejecutado.
- **Las direcciones de una app en un móvil de 32 bits** (puerta de la etiqueta).
- Android de verdad en arm64 y armv7: lo que hay es glibc con qemu.
- Lo demás, en «Lo que no dice» de las medidas.

## Dudas para el director

Ninguna abierta. La última, el `#[inline(never)]` que R74 daba por puesto en `anadir_tramo` y `escribir_tramo` y no lo estaba, está respondida en R75: se pone en la 3.12, con `borrar_pila`.

Las tres primeras están respondidas en R69-2, R69-3 y R69-4, y la cuarta, en R71 (se exige, y es trabajo de la 3.12):

- **Lo que está en el marco de la entrada.** Una privada recién abierta sale del núcleo por valor y pasa por el marco de quien llama. Un `borrar_pila` llamado desde esa misma función no lo alcanza. ¿Se exige que el trabajo vaya en una función que no se ponga en línea con la que borra?

## Revisión experto-seguridad-cripto

- Ningún formato, parámetro, borrado ni primitiva cambia. `app/src/main/` está intacto, y en `nucleo/src/` solo cambia lo que va detrás de la *feature* `canario`: las `.so` lo confirman.
- `medida_pila.rs` devuelve un número, nunca lo que ha leído de la pila; `pila.sh` rechaza cualquier línea que no sea un nombre y dos números.
- Los secretos del test son inventados o de vectores públicos (`pila.rs`, `fn inventado`), y la tabla imprime cuentas, nunca bytes.
- Los *nonces* fijos están solo en la variante que no se publica y en los tests (`EntradasDelPuente.kt`).
- `EntradasDelPuente.kt` llama al puente sin `KdfLock` ni `Nucleo.llamar`: corre solo, en un proceso sin bóveda.

## Revisión Ingeniero Móvil Senior

- Nada llega al APK publicado: el código está en `src/pruebaAbort` y `src/canario`.
- `PilaDelPuente` y `ResultadoSinSitio` corren solos, en un proceso sin bóveda ni actividad.
- Cada manejador se suelta en un `finally` (`con`, `archivosCifrados`, `archivosFirmados` y `archivosParaUnContacto`).
- Una excepción de Java en una comprobación sale con su nombre en la línea del resultado. Un uso malo de JNI con CheckJNI cierra el proceso: no hay línea, y el último paso es «fin de los pasos».

## Revisión Doctor Rust PhD

- El `unsafe` nuevo está en `mod hilo` de `pila.rs` y en `direcciones.rs`, que son tests, y en `src/canario/medida_pila.rs`, que no va en la `.so` publicada. Cada bloque lleva su `SAFETY`. El plan lo limita a `src/jni/` y `src/pila.rs`; lo de `canario` es una excepción de la variante, como ya lo era `canario.rs`.
- **Límite de `medida_pila.rs`:** escribe y lee por debajo de los marcos vivos, que para Rust no es memoria de nadie. Es una herramienta de medida: vale con este compilador y con el control de 64 KiB, que `pila.sh` exige en cada ejecución.
- La pila se lee con el hilo en un bucle que en *release* no escribe en ella, sincronizado con `Acquire`/`Release`, y se devuelve después de `pthread_join`. En *debug*, `spin_loop` es una llamada y escribe su dirección de retorno por debajo de `base`: queda esa carrera formal, y ese perfil no exige nada.
- La operación cruza al otro hilo como `dyn Fn() + Sync`: lo comprueba el compilador.
- `#![allow(unexpected_cfgs)]`, solo en este archivo, para leer `aes_backend`.
- Miri no lo ejecuta: no tiene sentido en una pila propia con `mmap`.

## Textos para el Abogado Digital (revisión final)

Ninguno: no cambia ningún texto de la app ni de la documentación publicada.
