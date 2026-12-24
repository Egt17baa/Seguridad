# Tarea 3.5, pasos 1 y 4: informe

24-12-2026. Rama `local/parte-3-b`, desde `e09ed02f`. Los pasos 2, 3, 5 y 6 no están hechos.

**En una línea:** la pila está medida (abrir un mensaje firmado baja unos 68 KB, así que la `ZONA` de la 3.12 rondaría los 104 KiB) y `PuenteSolo` llama ya a cada entrada del puente. **En ART no lo he ejecutado:** queda para la CI.

## Qué cambia

| Archivo | Qué |
|---|---|
| `nucleo/tests/pila.rs` (nuevo) | La medida: `mod hilo` (`:87`), la búsqueda (`fn buscar`), los 50 casos, el control del método (`fn control`) y el de la 3.12 (`FILAS` y `fn se_exige`) |
| `nucleo/Cargo.toml` | `[[test]] name = "pila"`, sin arnés, como `semillas`. Ninguna dependencia |
| `docs/superpowers/handoff/sdd-3.0/medidas-parte-3-pila.md` (nuevo) | Las cifras |
| `app/src/pruebaAbort/…/EntradasDelPuente.kt` (nuevo) | `ENTRADAS`, doce comprobaciones que llaman a las 43 entradas, y `comprobarEntradas` |
| `app/src/pruebaAbort/…/PuenteSolo.kt:27-31` | Las ejecuta después de `comprobarPuente`, si ese fue bien |
| `app/src/test/…/nucleo/CryptoInventarioTest.kt` | `puenteSoloLlamaACadaEntrada` |
| `app/src/testPruebaAbort/…/EntradasDelPuenteTest.kt` (nuevo) | La misma lista en la JVM, y de dónde sale cada resultado fijo |

`nucleo/src/` no se toca, tampoco `marcadores.rs`: no ha hecho falta. Por eso no he comparado las tres `.so` de Android ni la de `pruebaAbort`. Sí he compilado el `cdylib` de *release* de linux-x86_64 en el mismo directorio con el `Cargo.toml` de antes y con el nuevo: es idéntico, SHA-256 `6f3aedcef662e2b03584eac515dcf3d046a374fae2c33c9189626af6c743fc72`.

## Paso 1

Las cifras, en `medidas-parte-3-pila.md`. Lo que decide algo:

- **Las ocho filas de AU1-2 en las que quedaba algo se ven hoy en x86_64.** En arm64, siete: falta H0, como en AU1-2. Por software y en armv7 no se ve la clave de AES en AES-256-GCM.
- **No coinciden una a una con la tabla.** Al sellar con ChaCha20-Poly1305 en x86_64 quedan 2 de 4 trozos y no la clave entera, que solo aparece al prepararla para un archivo; y la clave de la capa de Serpent, al abrir la Cascada, solo se ve en arm64. El control exige cada fila con todos sus trozos en **alguna** de sus operaciones (de HIBP, al menos un trozo).
- **Qué copias quedan cambia con el binario.** La primera versión del test no encontraba la clave de Serpent; al añadir otros casos apareció entera, sin tocar el núcleo. Un 0 de este test, solo, no prueba que `borrar_pila` funcione: la 3.12 tiene que exigir a la vez que sin borrado se encuentre y con borrado no, en el mismo binario.

## Paso 4

- **El test lee las entradas de las cuatro clases** (todas las `external fun` salvo `probar*`, que la `.so` publicada no tiene) y pide una llamada de cada una en `EntradasDelPuente.kt`, sin contar comentarios. Lleva dos contrapruebas: una llamada comentada y una entrada nueva.
- **Límite:** es un test de código fuente. Ve que la llamada está escrita, no que se ejecute. Que se ejecutan todas lo enseña `EntradasDelPuenteTest`, porque cada comprobación pide todos sus resultados.
- **Resultados conocidos:** RFC 9106 y 7914, los resúmenes de «abc», un `SG1:` y un `.sgenc` de la 1.3.0, la bóveda de la 1.1.1 y los vectores de `seguridad-pk.json`. Lo sellado se vuelve a sellar con su sal y su *nonce* y tiene que dar los mismos bytes. Los seis cifrados, contra el oráculo de la v2.1.2.
- **`fa0-10.sh` no hay que cambiarlo**, leído contra el código: la salida buena es la misma (pid, seis pasos, `PUENTE_BIEN`, `salida 0`), los nombres de los fallos solo llevan letras y espacios, y lo nuevo va después de soltar el montón, así que no añade errores de memoria ni marcos. Ya se ejecuta con CheckJNI y sin él. No lo he ejecutado.
- `PUENTE_BIEN` («el montón lleno y las excepciones pendientes») no nombra las entradas. Está en `InformeDeCierre.kt`, fuera de mi alcance.

## Qué he ejecutado

| Orden | Resultado |
|---|---|
| `cargo test --locked --release --test pila` en x86_64, x86_64 por software, arm64 y armv7 (qemu) | Las cuatro, salida 0: 50 casos, 5 veces cada uno |
| `cargo fmt --check` | Sin cambios |
| `cargo clippy --locked --all-targets --all-features -- -D warnings` | Sin avisos |
| `cargo test --locked`, y otra vez con `--release` | Las dos, 173 tests, 0 fallos (163, 7 y 3), y `pila` y `semillas` |
| `:app:testPruebaAbortUnitTest --tests 'app.seguridad.pruebaabort.*'` | 21 tests, 0 fallos (4 nuevos) |
| `:app:testDebugUnitTest` con `CryptoInventarioTest`, `NucleoFuenteTest`, `SourceTextsTest`, `AppNameTest`, `PublishedFilesNameNoModelTest`, `WorkflowHardeningTest` y `LicenciaGplTest` | 139 tests, 0 fallos |
| `./gradlew -p jvm-check test`, entero | 3 237 tests, 0 fallos, ninguno saltado |
| `scripts/check-cabeceras.sh` | 709 archivos con la cabecera, sin errores |

`jvm-check` no incluye los tests de `src/testPruebaAbort`: esos solo los ejecuta la segunda orden de Gradle, que en la CI es del trabajo `prueba-abort`. No he compilado el APK de esa variante, solo su código.

**En rojo antes:** `puenteSoloLlamaACadaEntrada`, con 43 entradas sin llamar (12 tests, 1 fallo). Al leer solo `PuenteSolo.kt` cuenta también `aead`, que ya se llamaba desde `ComprobarArt.kt`: de verdad faltaban 42. El plan dice que faltaban «las de la clave pública y `tarjetaNombre`»; faltaban también las de los formatos, la bóveda y casi todas las primitivas.

## Sin medir

- **ART**, con CheckJNI y sin él, en las API 33 y 36: `prueba-abort` en la CI. Hasta entonces el paso 4 está escrito, no comprobado donde importa.
- La pila a través del puente, en la `.so` de verdad y en Android (paso 2). arm64 y armv7 son glibc con qemu.
- Lo demás, en «Lo que no dice» de las medidas.

## Dudas para el director

1. **La `ZONA`.** La regla da unos 104 KiB (100 en arm64), y lo impone X-Wing; sin la clave pública bastarían 52 KiB. ¿Una `ZONA` para todas las entradas, o dos? La 3.12 limita el coste a 20 µs por llamada en arm64, y está sin medir.
2. **La fila de ChaCha20-Poly1305 en arm64** se apoya solo en «preparar». ¿Vale como control para sellar y abrir?
3. **AU1-2 daba Camellia por no vista.** Deja la mitad de la clave, con los bytes del revés. ¿Entra en el control de la 3.12?

## Cómo preparar los otros pasos

- **2:** los casos y la búsqueda de `pila.rs` no dependen del hilo; en la variante canario cambia quién pinta la pila. ART pone sus marcos encima, y la profundidad se cuenta desde la entrada nativa.
- **3:** `pila` y `semillas` no tienen arnés y no escriben `test result`. El paso que busque binarios con 0 tests tiene que conocerlos por su nombre; `pila` acaba con «pila: 50 casos, 5 veces cada uno».
- **5 y 6:** nada nuevo.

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
- La pila se lee con el hilo parado en su bucle, sincronizado con `Acquire`/`Release`, y se devuelve después de `pthread_join`.
- `#![allow(unexpected_cfgs)]`, solo en este archivo, para leer `aes_backend`.
- Miri no lo ejecuta: no tiene sentido en una pila propia con `mmap`.

## Textos para el Abogado Digital (revisión final)

Ninguno: no cambia ningún texto de la app ni de la documentación publicada.
