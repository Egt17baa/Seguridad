# Informe: tarea 3.9 (la forma de una copia)

Árbol `/home/user/clavero-parte-3r`, rama `local/parte-3-r`, encima de `10391340`. Sin subir.

- `8a92a6a7`: el *commit* corto de la 3.8 (B-1, I-1 e I-2 de su revisión).
- `0e7729bd`: la forma de una copia. El siguiente, un test que en ARM de 32 bits esperaba lo que no era, y este informe.

**Resultado:** hecha. Ninguna de las formas medidas a 24 MiB pasa del tope: la que más reserva se queda en 229,6 MB de 274,7, así que no hace falta encoger la `Entrada`. La `.so` publicada no cambia. Había **tres puntos para el director**, abajo; los contesta R80, conforme con los tres. Los arreglos de la revisión, al final.

## Qué cambia

Nada de esto lo llama todavía la app. Lo llamará importar.

| Archivo | Qué |
|---|---|
| `nucleo/src/boveda/forma.rs:239` | `comprobar_forma(json)`: una pasada por los bytes, sin construir nada ni reservar por lo que lee, salvo la pila de lo que se salta al contar |
| … `:18`, `:21`, `:24` | los topes de hoy: 10 000 por lista u objeto (menos la lista de entradas), 10 etiquetas y 262 MiB |
| … `:80` | lo que ocupa cada elemento, con `size_of` de los tipos de verdad |
| … `:146` | cada lista crece como en `poner` (4, 8, 16…), con la lista vieja contada a la vez que la nueva |
| … `:199` | las etiquetas sobrantes (RT-25). Con una clave repetida vale la última, como al leer |
| `nucleo/src/boveda/json_leer.rs:141`, `:759`, `:1071` | `cuantos`: las listas de entradas y de versiones se cuentan antes, con `salta`, y se reservan justas y una vez. Vale también para la bóveda propia |
| … `:36`, `:39` | el tope de esa reserva: lo menos que ocupa una entrada que se lee (58 bytes) y una versión (79) |
| `nucleo/src/error.rs:75`, `Codigo.kt:89`, `Nucleo.kt:188` | `COPIA_CON_MALA_FORMA`, 28. Sin texto propio: lo pone quien importe |
| `nucleo/src/jni/mod.rs:754`, `NucleoNativo.kt` | `probarJsonLeer` (solo `test-rng`) con la versión en negativo mira antes la forma. Así no hace falta otra entrada de prueba, ni tocar la CI ni `comprobar-so.sh` |
| `nucleo/fuzz/` | el objetivo `forma_copia`, con cinco semillas inventadas, y `reservas::pico`: lo más que un hilo tiene reservado a la vez, copiando al crecer como el asignador de la app |
| `nucleo/tests/semillas.rs:71`, `:113` | las listas que crecen y las once formas de 24 MiB, medidas |
| `FormaCopiaDiferencialTest.kt` | 6 tests contra la v2.1.2 |
| `JsonBovedaDiferencialTest.kt` | `alAzar` y sus datos, compartidos con el nuevo |

No hay `unsafe` nuevo en el núcleo, dependencias ni avisos apagados. En `nucleo/fuzz` solo cambia el asignador de medida, que ya existía.

## La memoria, medida

24 MiB y 4 KiB de datos, lo más que la app acepta al importar. Antes de mirar eso, en crudo caben más: 24,75 MiB en un `.sgbak` y unos 30 en un JSON suelto (I-3 de la revisión). Con ids distintos de tres letras. «Reservado» lo mide el asignador al leer; «contado» es lo que dice `forma.rs`. Tope: 274 726 912 bytes.

| Forma | Entradas | Reservado | Contado |
|---|---|---|---|
| Entradas mínimas | 381 362 | 229 579 924 | 232 645 732 |
| Con 1 versión | 153 475 | 177 417 100 | 179 887 612 |
| Con 3 versiones | 74 910 | 169 596 240 | 172 008 272 |
| Con 17 versiones | 16 344 | 163 766 880 | 166 135 328 |
| Con 1 etiqueta | 318 606 | 223 024 200 | 225 587 960 |
| Con 5 etiquetas | 264 946 | 213 016 584 | 215 151 160 |
| Con 9 etiquetas | 226 755 | 227 662 020 | 229 491 164 |
| Con 10 etiquetas | 218 868 | 220 181 208 | 221 947 256 |
| Con 1 campo propio | 206 310 | 190 217 820 | 193 533 692 |
| Con 1 contraseña antigua | 216 981 | 158 396 130 | 160 146 890 |
| Con notas de 60 000 letras | 418 | 50 414 924 | 50 429 892 |

Son bytes pedidos al asignador. No cuentan lo que Android redondea en cada bloque (punto 1).

## Qué he ejecutado

| Orden | Resultado |
|---|---|
| `cargo fmt --check` (núcleo y *fuzzing*) | bien |
| `cargo clippy --locked --all-targets … -D warnings -W clippy::pedantic`, con todas las *features*, sin ellas y con cada una | sin avisos |
| `cargo test --locked` | 208 de la biblioteca; con `--all-features`, 256; con `test-rng`, 208; en *release*, 208; semillas, 53. 0 fallos |
| `qemu`, `boveda::` y semillas | aarch64, 37; armv7, 37, después de arreglar `rt21_el_arbol` (daba por hecho punteros de 64 bits). Las once formas pasan en los dos |
| Miri, `--lib boveda::` | 34 bien y 3 saltados por lentos |
| *Fuzzing* `forma_copia` | 3600 s, 15 787 455 entradas, sin fallos: lo reservado al leer nunca pasa de lo contado |
| `:app`, tests dirigidos | BUILD SUCCESSFUL; `FormaCopiaDiferencialTest` 6 y `JsonBovedaDiferencialTest` 20, 0 fallos. Fue antes de simplificar `forma.rs`; con el código final los pasó `jvm-check` (aviso, abajo) |
| `./gradlew -p jvm-check test`, entero, sobre `0e7729bd` | 3 273 tests, 0 fallos. Después solo cambió un test de Rust |
| `scripts/check-cabeceras.sh` | bien (733) |

**Las `.so` de *release*,** de `10391340` y de `0e7729bd`, compiladas igual: **idénticas** en las tres ABI.

| ABI | SHA-256 |
|---|---|
| arm64-v8a | `085ac6dd985158edbc1d67df6bb1647fc6533fff7d546560538e4ad457445fd4` |
| armeabi-v7a | `750e3c591ffba61751269c578c1fca87ed1eeae708107d6b86d896df805e0d26` |
| x86_64 | `38c16854741409c601eacb2ce6c7bf52b043c4b83d608732b9bd19ae9837dee6` |

No ejecutado: nada en ART ni en un móvil.

## Lo que he visto en rojo

El código se escribió antes que sus tests, así que cada rojo es quitando después lo que el test protege:

- Con `comprobar_forma` vacía caen los cinco tests de Rust que había entonces y cinco de los seis de Kotlin. El sexto, `ningunaCopiaBuenaSeRechaza`, cae si la lista de entradas tiene tope.
- Sin contar antes las entradas, o las versiones, cae `las_entradas_y_las_versiones_justas` y la medida de 24 MiB pasa de lo contado o del tope.
- 24 cambios más en `forma.rs`, uno a uno (cada tope con uno de más o de menos, la lista vieja, el primer hueco de 4, cada clave repetida, la versión 3, los escapes, lo que ocupa cada cosa): caen todos. Falta uno que aquí no se probó: ningún test fijaba el número de los 262 MiB (B-1, abajo).
- De la 3.8 (B-1): sin el `name` de la bóveda cae `jsonComoElOraculo` con `VaultData.name`; sin `tags` y sin `folderId` del filtro, con `EntryFilter.tags` y `EntryFilter.folderId`.

**Un fallo mío, arreglado:** mis primeros tests reservaban tanto que el registro del asignador se llenaba y el test del canario `no_se_encuentra_a_si_mismo_y_ve_una_copia`, que corre a la vez, fallaba 6 de 40 veces. Ahora, 0 de 60.

## Decisiones que conviene conocer

- **La profundidad:** el plan dice que ya la ha mirado `leer_datos`, pero la forma va antes. `comprobar_forma` la mira ella misma, primero, y da `Danado`, como la v2.1.2.
- **Sin la versión:** la firma del plan no la lleva. Si la raíz es una lista, son datos de antes de la 4.
- **Un JSON mal hecho** puede pasar la forma; lo rechaza después el lector con `Danado`, como en la v2.1.2.
- **Lo que se acepta y hoy no:** solo por la memoria calculada (diferencia 4). Ejemplo en los tests: 2 000 vistas con 1 500 etiquetas cada una.

## Para el director

1. **El tope no cuenta lo que Android redondea en cada bloque.** El plan pide lo que se reserva, y eso se mide. Pero un texto de una letra pide 2 bytes y, por lo que sé de su asignador, ocupa unos 32. Calculado, no medido: las entradas con 10 etiquetas pasarían de 220 MB a unos 290. Contarlo rechazaría copias que hoy se aceptan, así que no lo cuento. Propongo medirlo en la puerta 1, con la bóveda de 24 MiB.
2. **Queda un caso, solo a mano, en que el núcleo rechazaría lo que hoy se acepta.** Haría falta una exportación JSON como las de la 1.0 (hasta 40 MiB, no una `.sgbak`) con unas 381 000 entradas mínimas y, además, entre unas 440 000 y 530 000 claves repetidas. La revisión lo ha probado, y es más amplio: no solo `tags`, también una lista `entries` repetida de 80 000 en la versión 4 (I-1). Es porque cuento también lo que una clave repetida sustituye. Ninguna versión lo escribe. Queda como límite con nombre (R80, punto 2).
3. **RT-25 en una versión 3 o anterior:** no cuento las etiquetas de su historial, porque importarla lo recorta después a 20 versiones y contarlas antes rechazaría copias que hoy pasan. **Quien importe tiene que volver a sumarlas después de ajustar**, como `checkCopyEntries`. Lo mismo el resto de esa función (identidades, ids, campos y adjuntos), que no es de esta tarea.

## Para la 3.10 y las siguientes

- El detalle del 28 (varias identidades, más de 50 MB, JSON con adjuntos) lo escribe el puente, como dice el plan.
- Al importar: `comprobar_forma` antes de `leer_datos`, y solo con copias.
- **Aviso, de antes de esta tarea:** `:app:testDebugUnitTest` se da por hecho aunque cambie la `.so` de los tests, porque no es una entrada suya. Si solo se toca Rust, hay que forzarlo (`--rerun`) o fiarse de `jvm-check`. No lo he tocado.

- **Para la 3.11 (I-2 de la revisión):** en unos datos que rechazan los dos, el código no siempre es el mismo: el núcleo da a veces `Danado` donde la 2.1.2 dice mala forma. Quien escriba los textos de importar tiene que contar con ello.

## Arreglos de la revisión

- **M-1, `forma.rs`:** ante cada `:` se buscaba un `\` en el último texto, entero. Con un texto largo y muchos objetos llenos de `:`, 2 MB que la 2.1.2 lee en 0,08 s tardaban 58,9 s (medido por la revisión). Ahora se mira una vez, al leer el texto. `un_texto_largo_no_cuesta_el_cuadrado`, con 1 MB y ocho signos en objetos y en listas, y también con `leer_datos`: en rojo, 13,3 s en la primera forma; con el arreglo, menos de 2 s cada una.
- **Otros recorridos así:** he repasado `forma.rs`, `json_leer.rs` y `bloque.rs` y no he visto ninguno. Lo que se mira por adelantado (los espacios tras un texto, `cuantos`, los nombres de los campos) se mira una vez, o una por nivel.
- **El *fuzzing* con una semilla grande:** no la he puesto. Con el tope de 25 s que ya tiene por entrada, haría falta una de más de 1 MB en git, y `libFuzzer` pasaría a probar entradas de ese tamaño, muchas menos por segundo. El test hace lo mismo en cada `cargo test`.
- **B-1:** `el_tope_del_arbol` fija 274 726 912.
- **I-1 e I-3:** corregidos arriba, y el límite, también en el comentario de `Cuenta.bytes`.

## Revisión experto-seguridad-cripto

- La forma se mira antes de reservar nada que dependa de los datos (`forma.rs:244`). Los topes son los de la v2.1.2.
- Lo contado nunca es menos que lo reservado: lo comprueba el asignador en las semillas, en las once formas y en el *fuzzing*.
- Reservar por lo contado no abre otra puerta: con `[{},{},…]` la reserva se limita por los bytes (`json_leer.rs:141`), también en la bóveda propia.
- **Corregido tras la revisión:** aquí decía que no había coste cuadrático, y lo había (M-1, abajo). Ahora cada byte se mira un número fijo de veces, y contar pasa por él una vez más por nivel de historial, 16 como mucho.
- El 28 no lleva ningún dato de la copia. No cambia ningún formato, primitiva ni borrado.

## Revisión Ingeniero Móvil Senior

- Ninguna llamada nativa nueva ni cambio de firma. La prueba va por `probarJsonLeer`, que no está en la `.so` de *release*.
- El pico de leer una bóveda grande baja: la lista de entradas ya no se copia al crecer (R73 calculaba 466 MB; ahora, 230).
- Contar es una pasada más por los datos. No la he cronometrado en un móvil.
- `FormaCopiaDiferencialTest` tarda unos 22 s, casi todo en las formas de 24 MiB.

## Revisión Doctor Rust PhD

- Sin `unsafe`, recursión ni `Box`. Una pila fija de 16 niveles (`forma.rs:128`); si sobran cierres, no se sale de ella.
- Las cuentas van en `u64`, también en 32 bits.
- La falta de memoria al contar sale como `SinMemoria`, no como una lista corta (`json_leer.rs:141`). `sin_memoria_en_cada_reserva` pasa de 99 a 103 reservas, todas con su error.
- Tres tests de `forma.rs` se saltan en Miri por lentos. No tienen `unsafe` detrás.

## Textos para el Abogado Digital (revisión final)

Ninguno. No hay textos visibles nuevos.
