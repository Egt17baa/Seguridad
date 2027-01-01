# Informe: tarea 3.11 ter (la comparación de textos y los nombres `.tmp`)

Rama `local/parte-3-ter`, encima de `fdff1467`. Sin subir. Los dos *commits* son `1e0c8f08` y `b7141e88`; la ronda de arreglos, al final, va en el *commit* que lleva este texto.

**Resultado:** los dos arreglos están hechos y probados. La medida de x86_64 pasa; falta la de arm64. Ningún test que ya existía cambia de valor esperado.

## Qué cambia

| Dónde | Qué |
|---|---|
| `nucleo/src/boveda/texto.rs`, `Texto::igual` | Los largos y, si coinciden, un solo `black_box` sobre lo acumulado |
| … `iguales_en_cada_sitio` | Largos de 0 a 70: un bit distinto en cada posición, y el mismo bit distinto en dos seguidas. El bit va rotando |
| `nucleo/benches/medidas.rs`, `medir_bloqueo` | «Reemplazar los datos» da dos cifras; la nueva, «con la lectura», lee el JSON dentro del reloj, después de bloquear |
| … `medir_bloqueo_sin_abrir` | Crear e importar, movidos sin cambios a su función: `medir_bloqueo` pasaba de las 100 líneas de clippy |
| `AutoBackup.kt`, `temps` | Si la lista enseña la copia nueva, por su id, con `.tmp`, no se borra ningún temporal (con A6, lo cambia la ronda de arreglos). El testigo y los nombres salen de la misma lista |
| `AutoBackupTest.kt` | Los dos tests de R92 |

## El rojo

- **`iguales_en_cada_sitio`**, con `^` en lugar de `|`: `2, 0 y 1`, `FAILED. 6 passed; 1 failed`. Sin la última unidad: `1, 0`, `FAILED. 5 passed; 2 failed` (también cae `iguales`). Con el código de antes pasa: el resultado no cambia, solo el tiempo.
- **`siLaNuevaSaleConNombreTemporalNoSeBorraNingunTemporal`**, sin la regla, cada caso por separado:
  - tras importar: `nothing asked to be deleted expected:<[]> but was:<[doc-0, doc-1, doc-2]>`;
  - con copias de otra bóveda: `… expected:<[]> but was:<[doc-1, doc-2]>`.
- **`cuandoLosNombresVuelvenSeLimpianLosRestos`**, sin la regla: `the targets went, the temporary one waits expected:<[seguridad-auto-20200101-000000.sgbak.tmp, seguridad-auto-20261026-100400.sgbak]> but was:<[seguridad-auto-20261026-100400.sgbak]>`.

## Pruebas

| Orden | Resultado |
|---|---|
| `cargo fmt --check` | bien |
| `cargo clippy --locked --all-targets -- -D warnings -W clippy::pedantic`, sin *features* y con `--all-features` | sin avisos |
| `cargo test --locked` | 344 de la biblioteca, 0 fallos; `semillas: 61, sin fallos` |
| … `canario` | 362, y 1 de la pila; 0 fallos |
| … `prueba-abort` | 347, 0 fallos |
| … `prueba-campo` | 372, 0 fallos |
| … `test-rng` | 344, 0 fallos |
| Miri, `--lib iguales_en_cada_sitio` | `ok. 1 passed; 0 failed`, en 2 min 40 s |
| `cargo bench --locked --bench medidas --no-run` | compila |
| `:app:testDebugUnitTest`, dirigido a 18 clases | `BUILD SUCCESSFUL`, 516 tests, 0 fallos; `AutoBackupTest`, 95, y `AutoBackupTargetsTest`, 59 |
| `scripts/check-cabeceras.sh` | bien (754) |

**Sin ejecutar:** la batería entera de `:app`, `lintDebug`, `jvm-check` y la medida, que pasó la sesión.

## La medida

x86_64, con la máquina tranquila y los intrínsecos puestos; la pasó la sesión. Clave borrada, en ms; «antes» es el `texto.rs` de `1e0c8f08^`. Entre paréntesis, las veces frente a «guardar una» de la 2.1.2: 307,24 con entradas de 60 KB y 311,74 con las de 1 KB.

| Operación | 60 KB: antes | 60 KB: ahora | 1 KB: antes | 1 KB: ahora |
|---|---|---|---|---|
| Reemplazar los datos | 331,60 (1,08) | 270,71 y 269,68 (0,88 y 0,88) | 392,15 (1,26) | 326,79 y 328,18 (1,05 y 1,05) |
| Con la lectura | 435,84 (1,42) | 354,14 y 344,55 (1,15 y 1,12) | 520,01 (1,67) | 449,33 y 451,22 (1,44 y 1,45) |

Ninguna pasa de 1,75. Lo demás no cambia: importar, de 0,97 a 1,09; el resto, por debajo de 1. Las de arm64, en la próxima CI con esta tarea.

## Riesgos

- Quedan los límites L-3.11b, L-3.3b-5 y L-3.3b-6, como en el plan.

**Revisión experto-seguridad-cripto:** sin cambios en primitivas, claves, formatos ni `zeroize`. `igual` sigue recorriendo todo el texto y no promete tiempo constante, como decía su comentario. La regla de los nombres solo quita borrados; los destinos de A6 se borran por su id, y A6 no se da por hecho si queda un destino.
**Revisión Ingeniero Móvil Senior:** sin estado, ajustes ni llamadas nuevas a la carpeta.
**Revisión Doctor Rust PhD:** sin `unsafe` ni crates. `black_box` sobre lo acumulado obliga a calcularlo entero en la práctica; no es una garantía del lenguaje.

**Decisiones pendientes:** ninguna.

## Ronda de arreglos (la revisión y la adenda a R92)

| Punto | Qué |
|---|---|
| R92-7 | `AutoBackup.kt`, `rotate`: si la lista de antes o la de después enseña la copia nueva con `.tmp`, los temporales sin apuntar no frenan A6 y cuentan como copias sin apuntar, por su nombre sin `.tmp`. `done` sigue pidiendo que no quede ningún destino |
| B-1 | Tercer caso: tras importar, con la carpeta compartida; A6 termina |
| B-2 | Resuelto al mirar las dos listas |
| B-3, B-4 | Los cuatro comentarios de la adenda, el de la medida y la cita de la tarea |
| B-5 | Con Miri, largos hasta 20: 11 s en lugar de 256, en el reloj de Miri |

Cambian de valor esperado solo los dos tests de R92. Nuevos: `conNombresViejosA6NoRepiteCopias` y `unDestinoSinBorrarDejaA6PendienteAunqueLosNombresNoValgan`.

**El rojo,** siempre con `AutoBackupTest` entero (97):

| Código | Caen |
|---|---|
| El de `b7141e88` | 3: `siLaNueva…`, `cuandoLosNombres…` y `conNombresViejos…` (`unlock 0 expected:<4> but was:<5>`) |
| Mirando solo la lista de antes | `cuandoLosNombres…` (`names of before in the second list`) |
| Mirando solo la de después | `cuandoLosNombres…` (`names of before in the first list`) |
| `done` sin mirar los destinos | `unDestinoSinBorrar…` |
| Borrando los temporales de la lista de antes | 3: `siLaNueva…`, `conNombresViejos…` y `cuandoLosNombres…` |
| Contando sin quitar `.tmp` | 2: `siLaNueva…` y `cuandoLosNombres…` |
| Con los recientes frenando A6 | `siLaNueva…`, solo el caso de la carpeta compartida (B-1) |

**Pruebas:** `cargo fmt --check`, bien; clippy `pedantic`, con y sin `--all-features`, sin avisos; `boveda::texto`, 7 y 0 fallos; Miri sobre `iguales_en_cada_sitio`, `ok. 1 passed; 0 failed`; las mismas 18 clases de `:app`, `BUILD SUCCESSFUL`, 518 tests, 0 fallos.

**Para el Abogado Digital (revisión final):** `autoBackupUnlistedText` cuenta ahora también archivos que la carpeta enseña con `.tmp`. El texto no cambia.
