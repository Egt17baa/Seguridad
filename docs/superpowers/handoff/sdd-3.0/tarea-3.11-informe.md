# Informe: tarea 3.11 (la sesión de la bóveda)

Árbol `/home/user/clavero-parte-3r`, rama `local/parte-3-s`, encima de `2abb4892`. Sin subir.

| *Commit* | Qué |
|---|---|
| `f2b684d0` | el aviso de la 3.10: `recortar_historial` no deja reservado el sitio de lo quitado |
| `fca3a72a` | paso 1: abrir, importar, crear, cambiar y guardar en dos fases; códigos 29 a 31 |
| `fd5411e9` | paso 2: la tabla de sesiones y `bloquear` |
| el siguiente | pasos 3 y 4: *fuzzing*, Miri, el banco y este informe |

**Resultado:** hecha. Están todos los tests con nombre de los pasos 1 y 2. Con el mismo azar, los archivos que escribe el núcleo son iguales byte a byte a los de la 2.1.2. **Una medida pasa de 1,25:** el bloqueo durante una importación, con entradas grandes, en este equipo (paso 4).

## Qué cambia

La app todavía no llama a nada de esto: lo hará el puente (3.12).

| Dónde | Qué |
|---|---|
| `nucleo/src/boveda/sesion.rs:45` | `Sesion`: el almacén de huecos, lo confirmado y el borrador |
| … `:119`, `:181`, `:191`, `:207` | preparar, entregar, confirmar y descartar |
| … `:478`, `:507`, `:567`, `:624` | abrir con la maestra, con la clave, importar y crear |
| … `:728` | `Sesiones`: números, turnos y marcas (§3.2) |
| … `:1035` | tomar el turno y mirar la marca antes y al terminar |
| … `:1174`, `:1203` | `bloquear`, sin esperar ni reservar, y `soltar` |
| `nucleo/src/boveda/cambios.rs:27` | los cambios sobre un borrador |
| `nucleo/src/boveda/limites.rs:582` | `comprobar_copia` (`checkCopyData`), con su detalle |
| `nucleo/src/formato/base64.rs` | escribir Base64 con relleno, el del archivo de la bóveda |
| `nucleo/src/error.rs`, `Codigo.kt`, `Nucleo.kt` | `NO_CABE` 29, `YA_NO_ESTA` 30 y `CAMBIO_MIENTRAS` 31 |
| `nucleo/src/jni/mod.rs:833` | más operaciones de `probarReglas`, solo con `test-rng`. No hay entradas nuevas en el puente |
| `SesionDiferencialTest.kt` | 13 tests contra la 2.1.2, con el mismo azar en los dos lados |
| `nucleo/fuzz/src/objetivos.rs:833` | el objetivo `cambios` y seis semillas |
| `nucleo/benches/medidas.rs:559` | la sección `bloqueo` |

Sin `unsafe`, dependencias ni formatos nuevos.

## Pruebas

| Orden | Resultado |
|---|---|
| `cargo fmt --check` | bien |
| `cargo clippy --locked --all-targets -- -D warnings -W clippy::pedantic`, sin *features* y con `--all-features` | sin avisos |
| `cargo test --locked` | 314 de la biblioteca, 0 fallos; las semillas del *fuzzing*, sin fallos |
| … `--features canario` | 332 y 1 de la pila, 0 fallos |
| … `--features prueba-abort` | 317, 0 fallos |
| … `--features prueba-campo` | 342, 0 fallos |
| … `--features test-rng` | 314, 0 fallos |
| Miri, `--lib -- boveda::sesion boveda::cambios` | `ok. 40 passed; 0 failed; 20 ignored; … finished in 448.80s`. Los saltados derivan, miden tiempo o tardarían demasiado, y corren en los demás |
| `scripts/nucleo/fuzz.sh cambios 1500` | `Done 940623 runs in 1501 second(s)`, `no failure in: cambios` |
| `:app:testDebugUnitTest`, dirigido | `BUILD SUCCESSFUL`: `SesionDiferencialTest` 13, `LimitesDiferencialTest` 9, `NucleoPuenteTest` 12, `NucleoCargaTest` 6, `NucleoFuenteTest` 34, `WorkflowHardeningTest` 43, `PublishedFilesNameNoModelTest` 2; 0 fallos |
| `scripts/check-cabeceras.sh` | bien |

**Sin ejecutar:** la batería entera de `:app` y `jvm-check`, `qemu`, ART, las `.so` de *release* y el canario. Tampoco nada en un móvil.

### El rojo

**No he seguido el orden del todo.** En `f2b684d0` los tests fallaron antes del arreglo. En los pasos 1 y 2, el código de la sesión y de la tabla estaba escrito antes que sus tests. Para comprobar que los tests ven los fallos he roto el código a propósito, de uno en uno, en una copia: 31 cambios.

- 27 los vio algún test a la primera, uno de ellos porque el test se quedaba esperando.
- 4 no los vio ninguno: derivar aunque la clave envuelta sea mala, recortar al importar una 3 (este sí lo veía el diferencial de Kotlin), no contar como entregado lo que no sale, y olvidar lo entregado en una llamada anterior. Los tests que faltaban están añadidos, y ahora los ven los cuatro.

### Lo que encontró cada prueba

- **El *fuzzing*** paró dos veces, y las dos eran fallos del propio objetivo, no de la sesión: no contaba con que cambiar la maestra por la misma también acaba la sesión, ni con que confirmar otra vez ese borrador va bien.
- **El diferencial** falló dos veces la primera vez, también por el test: esperaba un guardado cuando los datos enteros quedaban iguales, y sellaba mal un archivo sin versión.

## Paso 4: del bloqueo a la clave borrada

Con 24 MiB, en este equipo (x86_64, 4 núcleos). El bloqueo llega justo al empezar la operación, que es el peor caso. Medianas de 9, en ms. Se repite con `cargo bench --locked --bench medidas -- bloqueo`.

| Operación | Clave borrada, 60 KB por entrada | Fin de soltar | 2.1.2 | Clave borrada, 1 KB por entrada | Fin de soltar | 2.1.2 |
|---|---|---|---|---|---|---|
| Ninguna (turno libre) | 0,001 | 14 | menos de 0,1 | 0,001 | 36 | menos de 0,1 |
| Guardar una entrada | 277 | 283 | 312 | 331 | 336 | 352 |
| `reemplazarDatosTemporal` | 351 | 358 | 312 | 410 | 415 | 352 |
| Cambiar la maestra | 388 | 395 | 630 | 430 | 435 | 663 |
| Crear (vacía) | 157 | 157 | 232 | 160 | 160 | 204 |
| **Importar** | **978** | 978 | **733** | 996 | 996 | 812 |

- **Importar** sale a 1,33 veces con entradas grandes y a 1,23 con pequeñas. Lo que más pesa es leer el archivo y pasar su Base64 a bytes: de 370 a 420 ms. Es código de la 3.8 (`json_leer.rs`), que no he tocado. También lo paga abrir. **Convendría acelerarlo antes de la puerta 1.**
- `reemplazarDatosTemporal` no existe en la 2.1.2: lo comparo con guardar una entrada, 1,12 y 1,17 veces.
- **La 2.1.2** se ha medido en la JVM con el código del oráculo, sin escribir en el disco y con un test que no se ha guardado. Es ruidosa: en otras dos tandas, guardar una entrada grande dio 647 y 671.
- En la 3.0 los tiempos incluyen soltar el resto de la sesión, que va en la misma llamada.

## Desviaciones y cosas por confirmar

1. **`Sesiones` tiene métodos,** no funciones libres como en la §3.2: así cada test usa su tabla. El `static` que usará la app lo pone la 3.12.
2. **`sucesos[3]` (`subida`)** no está definido en el plan. Vale 1 si la clave se ha envuelto otra vez con un coste más alto (A8). `papeleraVaciada` es el número de entradas quitadas.
3. **Sin sitio en la tabla** (cuatro ocupados por bloqueadas que nadie ha soltado) sale `ARGUMENTO_INVALIDO`, como con una tercera abierta.
4. **Lo que autentica y no se puede leer** es `DANADO`, también con la maestra.
5. **Una segunda identidad** al guardar da `ARGUMENTO_INVALIDO`; la 2.1.2 lanza `IllegalStateException`. Mover a una carpeta que no está, o añadir un adjunto a una entrada que no está o es personal, da `YA_NO_ESTA`. La 3.17 puede cambiarlo.
6. **`AdjuntoNuevo` no mira cuántos adjuntos caben** ni los 50 MB: es de la 3.19.
7. **Si subir el coste no cabe en memoria,** el núcleo ya ha pedido un nonce que la 2.1.2 no pide. No cambia nada de lo que se escribe, salvo con el azar inyectado.

## Riesgos

- **La pila:** la sesión se mueve por valor al abrirla y deja restos de la clave en la pila del hilo. Los borra `borrar_pila`, que pone la 3.12.
- **Con un guardado en curso** la clave sigue en memoria hasta que se entregan sus bytes; es lo decidido (R-2), y lo que tarda está en el paso 4.
- **Miri en la CI:** estos tests alargan el paso `--lib boveda::`, dentro de un trabajo con 60 minutos de tope (`build-apk.yml:740`). Aquí son 7 minutos y medio más, después de aligerarlos: al principio eran 32. No sé cuánto le queda libre a ese trabajo.

## Revisión experto-seguridad-cripto

- El orden al abrir es el de la 2.1.2, y cada Base64 se mira en su sitio (`sesion.rs:326`; `losTresBase64MalosComoHoy`).
- La maestra nueva trae clave nueva, y la vieja no abre lo que se guarda después (`la_clave_vieja_no_abre_lo_guardado_despues`).
- El azar sale solo de `azar::llenar`; cada sellado pide su nonce (`sesion.rs:289`).
- La papelera usa su marca, no la de la huella (`sesion.rs:541`; `la_marca_es_la_de_la_papelera`).
- Lo importado se rechaza por su forma antes de construir nada, y no llega a tocar otra sesión: trabaja sobre su propio número.
- `huella` compara archivos cifrados, que no son secretos: no hace falta tiempo constante.

## Revisión Ingeniero Móvil Senior

- `bloquear` se podrá llamar desde el hilo principal: no espera el turno ni reserva (`bloquear_no_espera`, `bloquear_no_reserva`). Sí toma el cerrojo de la tabla, que solo se tiene un momento.
- En Kotlin solo cambian los tres códigos y el comentario de `probarReglas`. La app no los recibe todavía.

## Revisión Doctor Rust PhD

- Con el cerrojo tomado no corre código de quien llama ni el `Drop` de una sesión (`sesion.rs:1174`, `:1203`).
- Un *panic* pasa por el `Drop` del turno, que destruye la sesión y la marca `Bloqueada`.
- Preparar, abrir e importar con cada reserva fallando dan un error y no dejan memoria (`guardar_sin_memoria_en_cada_reserva`, `abrir_sin_memoria_en_cada_reserva`). Confirmar, descartar y bloquear no reservan.

## Textos para el Abogado Digital (revisión final)

Ninguno: los códigos nuevos aún no tienen texto.
