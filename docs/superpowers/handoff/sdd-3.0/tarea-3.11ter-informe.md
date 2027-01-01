# Informe: tarea 3.11 ter (la comparación de textos y los nombres `.tmp`)

Rama `local/parte-3-ter`, encima de `fdff1467`. Sin subir. Primer *commit*, `1e0c8f08`; el segundo lleva este informe.

**Resultado:** los dos arreglos están hechos y probados. **Falta la medida.** Ningún test que ya existía cambia de valor esperado.

## Qué cambia

| Dónde | Qué |
|---|---|
| `nucleo/src/boveda/texto.rs`, `Texto::igual` | Los largos y, si coinciden, un solo `black_box` sobre lo acumulado |
| … `iguales_en_cada_sitio` | Largos de 0 a 70: un bit distinto en cada posición, y el mismo bit distinto en dos seguidas. El bit va rotando |
| `nucleo/benches/medidas.rs`, `medir_bloqueo` | «Reemplazar los datos» da dos cifras; la nueva, «con la lectura», lee el JSON dentro del reloj, después de bloquear |
| … `medir_bloqueo_sin_abrir` | Crear e importar, movidos sin cambios a su función: `medir_bloqueo` pasaba de las 100 líneas de clippy |
| `AutoBackup.kt`, `temps` | Si la lista enseña la copia nueva, por su id, con `.tmp`, no se borra ningún temporal, y los que se borrarían cuentan como recientes. El testigo y los nombres salen de la misma lista |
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

**Sin ejecutar:** la batería entera de `:app`, `lintDebug`, `jvm-check` y la medida.

## La medida, pendiente

`cargo bench --locked --bench medidas -- bloqueo`, en `nucleo/`, con la máquina tranquila.

**Para la de «antes»** se deshace solo `texto.rs`, con las dos cifras nuevas puestas: `git show 1e0c8f08^:nucleo/src/boveda/texto.rs > nucleo/src/boveda/texto.rs`. Después, `git restore nucleo/src/boveda/texto.rs`.

Clave borrada, en ms. «Veces» es frente a «guardar una» de la 2.1.2; por encima de 1,75 con la lectura, al director.

| Operación | 60 KB: 2.1.2 | Antes | Después | Veces | 1 KB: 2.1.2 | Antes | Después | Veces |
|---|---|---|---|---|---|---|---|---|
| Guardar una | | | | | | | | |
| Reemplazar los datos | | | | | | | | |
| Reemplazar los datos, con la lectura | | | | | | | | |

## Riesgos

- El *commit* no dice cuánto se gana: no está medido.
- `iguales_en_cada_sitio` entra en el Miri de la CI (`--lib boveda::`) y le suma esos 2 min 40 s. Si estorba, se pueden probar menos largos solo con Miri.
- Quedan los límites L-3.11b y L-3.3b-5, como en el plan.

**Revisión experto-seguridad-cripto:** sin cambios en primitivas, claves, formatos ni `zeroize`. `igual` sigue recorriendo todo el texto y no promete tiempo constante, como decía su comentario. La regla de los nombres solo quita borrados; los destinos de A6 se borran por su id, y A6 no se da por hecho si queda algún temporal.
**Revisión Ingeniero Móvil Senior:** sin estado, ajustes ni llamadas nuevas a la carpeta.
**Revisión Doctor Rust PhD:** sin `unsafe` ni crates. `black_box` sobre lo acumulado obliga a calcularlo entero en la práctica; no es una garantía del lenguaje.

**Decisiones pendientes:** ninguna.
