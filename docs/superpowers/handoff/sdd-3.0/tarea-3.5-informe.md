# Tarea 3.5, pasos 1, 4 y 6: informe

24-12-2026. Rama `local/parte-3-b`, desde `e09ed02f`, con la ronda de `tarea-3.5-revision.md` y `director-parte-3-r69.md` sobre `9a1f0f3d`. Hechos los pasos 1, 4 y 6, y el repaso (N-2 a N-6). Faltan el 2, el 3 y el 5.

**En una línea:** la pila está medida (lo más hondo, abrir algo cifrado con X-Wing, baja unos 68 KB; la `ZONA` provisional sigue en 104 KiB, y no se fija hasta el paso 2) y `PuenteSolo` llama ya a cada entrada del puente. **En ART no lo he ejecutado:** queda para la CI.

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

## Sin medir

- **ART**, con CheckJNI y sin él, en las API 33 y 36: `prueba-abort` en la CI. Hasta entonces el paso 4 está escrito, no comprobado donde importa.
- La pila a través del puente, en la `.so` de verdad y en Android (paso 2). arm64 y armv7 son glibc con qemu.
- Lo demás, en «Lo que no dice» de las medidas.

## Dudas para el director

Ninguna abierta. Las tres primeras están respondidas en R69-2, R69-3 y R69-4, y la cuarta, en R71 (se exige, y es trabajo de la 3.12):

- **Lo que está en el marco de la entrada.** Una privada recién abierta sale del núcleo por valor y pasa por el marco de quien llama. Un `borrar_pila` llamado desde esa misma función no lo alcanza. ¿Se exige que el trabajo vaya en una función que no se ponga en línea con la que borra?

## Cómo preparar los otros pasos

- **2:** los casos y la búsqueda de `pila.rs` no dependen del hilo; en la variante canario cambia quién pinta la pila. ART pone sus marcos encima, y la profundidad se cuenta desde la entrada nativa.
- **3:** `pila` y `semillas` no tienen arnés y no escriben `test result`. El paso que busque binarios con 0 tests tiene que conocerlos por su nombre; `pila` escribe «pila: 77 casos, 5 veces cada uno».
- **5:** nada nuevo.

## Revisión experto-seguridad-cripto

- Ningún formato, parámetro, borrado ni primitiva cambia: `nucleo/src/` y `app/src/main/` están intactos.
- Los secretos del test son inventados o de vectores públicos (`pila.rs`, `fn inventado`), y la tabla imprime cuentas, nunca bytes.
- Los *nonces* fijos están solo en la variante que no se publica y en los tests (`EntradasDelPuente.kt`).
- `EntradasDelPuente.kt` llama al puente sin `KdfLock` ni `Nucleo.llamar`: corre solo, en un proceso sin bóveda.

## Revisión Ingeniero Móvil Senior

- Nada llega al APK publicado: el código está en `src/pruebaAbort`.
- Cada manejador se suelta en un `finally` (`con`, `archivosCifrados`, `archivosFirmados` y `archivosParaUnContacto`).
- Una excepción de Java en una comprobación sale con su nombre en la línea del resultado. Un uso malo de JNI con CheckJNI cierra el proceso: no hay línea, y el último paso es «fin de los pasos».

## Revisión Doctor Rust PhD

- El `unsafe` nuevo está solo en `mod hilo` de `pila.rs`, un test, y cada bloque lleva su `SAFETY`. El plan lo limita a `src/jni/` y `src/pila.rs` para los módulos del núcleo; este no lo es.
- La pila se lee con el hilo en un bucle que en *release* no escribe en ella, sincronizado con `Acquire`/`Release`, y se devuelve después de `pthread_join`. En *debug*, `spin_loop` es una llamada y escribe su dirección de retorno por debajo de `base`: queda esa carrera formal, y ese perfil no exige nada.
- La operación cruza al otro hilo como `dyn Fn() + Sync`: lo comprueba el compilador.
- `#![allow(unexpected_cfgs)]`, solo en este archivo, para leer `aes_backend`.
- Miri no lo ejecuta: no tiene sentido en una pila propia con `mmap`.

## Textos para el Abogado Digital (revisión final)

Ninguno: no cambia ningún texto de la app ni de la documentación publicada.
