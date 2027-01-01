# Informe: tarea 3.11 bis (el Base64 de la bóveda, por grupos)

Árbol `/home/user/clavero-parte-3`, rama `local/parte-3-s11b`, encima de `3c846107`. Sin subir.

**Resultado:** el lector está hecho y revisado. En x86_64, las cinco operaciones quedan por debajo de 1,25; la más alta, 1,18. **Del paso 4 falta `medidas-arm64`.**

## Qué cambia

| Dónde | Qué |
|---|---|
| `nucleo/src/formato/base64.rs:139` | `leer_por_grupos`: reserva una vez, lee los grupos llanos y deja lo demás al lector de siempre |
| … `:148` | `grupos_llanos`: cuatro bytes por la tabla `VALORES` (`:25`), sin contar el último grupo; se para en el primero que no es del alfabeto |
| … `:124`, `:171` | `leer_de_siempre`, el lector de hoy del alfabeto normal. Estaba en `json_leer.rs`; se trae para compararlo con el nuevo |
| … `:196` | `seguir`: el bucle de `leer` sin su reserva. Sin esto, pasar al lector de hoy contaba como otra reserva |
| `nucleo/src/boveda/json_leer.rs:172` | `de_utf8` va por grupos. Con escapes o algo que no es ASCII, todo por el de hoy (`:67`) |
| … `:77` | `datos_llanos`, para que el *fuzzing* vea el texto de los datos |
| `nucleo/fuzz/src/objetivos.rs:762` | `json_boveda` compara los dos lectores en los tres textos; dos semillas más largas |
| `nucleo/benches/medidas.rs:568`, `:669` | `bloqueo` con 20 muestras, y abrir con la maestra y con la huella |
| `jvm-check/…/medidas/Medidas.kt:305` | la sección `bloqueo`, con el `VaultStore` de la 2.1.2 |
| `JsonBovedaDiferencialTest.kt:365` | `elBase64PorGrupos` |

`leer_como_el_jdk` y `leer_canonico` no se tocan. Sin `unsafe`, sin crates, sin instrucciones de un procesador y sin cambios en la CI.

## El rojo

- **El tiempo:** con el lector de antes y la sección nueva, importar da 993 y 1 017 ms, frente a 613 y 676 de la 2.1.2: 1,62 y 1,50.
- **El lector:** sin él, los tests no compilan (`unresolved imports`). Con `grupos_llanos` vacío, `FAILED. 6 passed; 2 failed`: `por_grupos_es_como_hoy` y `por_grupos_al_azar`.
- **`elBase64PorGrupos`** pasa también con el lector de antes, así que se ha visto en rojo intercambiando en `VALORES` los valores de `A` y `B`, ya deshecho: `elBase64PorGrupos FAILED`, `java.lang.AssertionError`, con los bytes de los tres Base64 distintos: se esperaba `…69cafdcc0b2f…` y salió `…69cafdcc1b2f…`.

**Cambios a propósito:** 24, en una copia, con los tests de Rust. Caen 23: cinco en la tabla, dos en el último grupo, y los demás en dónde se para, el paso al lector de hoy, la reserva, el código de error y los escapes. El que aguanta es mandarlo todo al lector de hoy: da lo mismo, más despacio, y solo lo ve la medida.

## Pruebas

| Orden | Resultado |
|---|---|
| `cargo fmt --check` | bien |
| `cargo clippy --locked --all-targets -- -D warnings -W clippy::pedantic`, sin *features* y con `--all-features` | sin avisos |
| `cargo test --locked` | 343 de la biblioteca, 0 fallos; `semillas: 61, sin fallos` |
| … `canario` | 361, y 1 de la pila; 0 fallos |
| … `prueba-abort` | 346, 0 fallos |
| … `prueba-campo` | 371, 0 fallos |
| … `test-rng` | 343, 0 fallos |
| Miri, `--lib -- formato::base64` y los `el_base64…` y `sin_memoria…` de `json_leer` | `ok. 11 passed; 0 failed; 0 ignored; … finished in 715.47s` (es el reloj de Miri) |
| `scripts/nucleo/fuzz.sh json_boveda 1500` | `Done 7535148 runs in 1501 second(s)`, `no failure in: json_boveda` |
| `-p jvm-check test`, `JsonBovedaDiferencialTest` y `SesionDiferencialTest` | `BUILD SUCCESSFUL`, 35 tests, 0 fallos |
| `:app:testDebugUnitTest`, dirigido | `BUILD SUCCESSFUL`: `JsonBovedaDiferencialTest` 21, `SesionDiferencialTest` 14, `NucleoFuenteTest` 35, `PublishedFilesNameNoModelTest` 2; 0 fallos |
| `scripts/check-cabeceras.sh` | bien (753) |

- `losTresBase64MalosComoHoy`, `abrir_sin_memoria_en_cada_reserva` y el `sin_memoria_en_cada_reserva` de `json_leer` (11 reservas) pasan sin tocarlos.
- **Con Miri, `por_grupos_es_como_hoy` prueba menos casos** (6 de los 256 valores y 5 largos): entero no había acabado en media hora. Fuera de Miri va entero.

**Sin ejecutar:** la batería entera de `:app` y `jvm-check`, ART y `medidas-arm64`.

## Paso 4: las medidas

**La medida que vale** (1-1-2027, x86_64, `c22bfacf`): con los intrínsecos encendidos (`opciones de la JVM: -Xmx1g`), los dos lados seguidos y sin Gradle, cargo ni emuladores de otros. Medianas de 20, en ms. El núcleo, antes y después de la 2.1.2; en cada celda, las dos.

| Operación | 60 KB: 2.1.2 | 60 KB: ahora | Veces | 1 KB: 2.1.2 | 1 KB: ahora | Veces |
|---|---|---|---|---|---|---|
| Guardar una | 302 | 269 y 270 | 0,89 y 0,89 | 332 | 290 y 288 | 0,87 y 0,87 |
| `reemplazarDatosTemporal` | 302 | 335 y 346 | 1,11 y 1,14 | 332 | 381 y 393 | 1,15 y 1,18 |
| Otra maestra | 550 | 386 y 391 | 0,70 y 0,71 | 575 | 398 y 371 | 0,69 y 0,65 |
| Crear | 171 | 147 y 153 | 0,86 y 0,90 | 167 | 150 y 139 | 0,90 y 0,83 |
| **Importar** | 668 | 730 y 753 | 1,09 y 1,13 | 723 | 768 y 746 | 1,06 y 1,03 |
| Abrir con la maestra | 406 | 166 y 171 | 0,41 y 0,42 | 415 | 206 y 195 | 0,50 y 0,47 |
| Abrir con la huella | 463 | 171 y 170 | 0,37 y 0,37 | 477 | 208 y 206 | 0,44 y 0,43 |

`reemplazarDatosTemporal` no existe en la 2.1.2 y se compara con guardar una. Ninguna pide el barrido de `cadena()`.

### Con los intrínsecos apagados: no vale para el cierre

x86_64, medianas de 20, en ms. El núcleo se ha medido antes y después de la 2.1.2, sin Gradle, cargo ni emuladores de otros; en cada celda, las dos.

**Entradas de 60 KB**

| Operación | 2.1.2 | Lector de antes | Ahora | Ahora / 2.1.2 |
|---|---|---|---|---|
| Guardar una | 316 | 282 | 270 y 277 | 0,86 y 0,88 |
| `reemplazarDatosTemporal` | 316 | 335 | 341 y 342 | 1,08 y 1,08 |
| Otra maestra | 572 | 365 | 383 y 378 | 0,67 y 0,66 |
| Crear | 182 | 142 | 149 y 141 | 0,82 y 0,77 |
| **Importar** | **613** | **993** | **732 y 743** | **1,19 y 1,21** |
| Abrir con la maestra | 374 | 446 | 169 y 172 | 0,45 y 0,46 |
| Abrir con la huella | 432 | 448 | 169 y 175 | 0,39 y 0,40 |

**Entradas de 1 KB**

| Operación | 2.1.2 | Lector de antes | Ahora | Ahora / 2.1.2 |
|---|---|---|---|---|
| Guardar una | 326 | 293 | 298 y 302 | 0,91 y 0,92 |
| `reemplazarDatosTemporal` | 326 | 383 | 377 y 385 | 1,16 y 1,18 |
| Otra maestra | 611 | 377 | 388 y 393 | 0,64 y 0,64 |
| Crear | 184 | 148 | 138 y 148 | 0,75 y 0,80 |
| **Importar** | **676** | **1 017** | **736 y 778** | **1,09 y 1,15** |
| Abrir con la maestra | 406 | 489 | 208 y 218 | 0,51 y 0,54 |
| Abrir con la huella | 461 | 457 | 209 y 219 | 0,45 y 0,47 |

- **Cómo se mide la 2.1.2:** con su `VaultStore` y sin escribir en el disco. `lock()` llega en el primer bloque de la operación, ya copiada la clave; el final es la llamada que escribiría el archivo, tras la que borra la clave. Al importar, los bytes ya están leídos, como en el núcleo.
- `reemplazarDatosTemporal` no existe en la 2.1.2 y se compara con guardar una, como en la 3.11.
- **Al abrir,** el bloqueo llega tras mirar la marca y antes de descifrar. Aquí queda por debajo de 1,25.
- **Los intrínsecos de Base64:** este entorno los apaga en la JVM (`_JAVA_OPTIONS`), y eso solo puede frenar a la 2.1.2. Con ellos encendidos, pero con un emulador de otra tarea ocupando un núcleo, importar dio de 0,97 a 1,13, y `reemplazarDatosTemporal` con 1 KB, 1,23 y 1,19. Importar tendría que subir y baja: manda el ruido, y tampoco vale. `Medidas.kt` imprime ahora esas opciones.
- **Fuera de la medida del núcleo** queda el puente, que aún no existe: dos copias de unos 32 MiB. Hay que repetirla con él en la 3.12 o en la puerta 1.
- **El barrido de `cadena()` no se hace:** es solo si importar sigue por encima en la medida que vale.

**Para arm64 no hay que cambiar nada:** `medidas-arm64` lanza el banco y `medidas` enteros, y los dos llevan ya `bloqueo`. Aquí son unos 7 minutos más en un trabajo con 150 de tope. Entre los dos `bloqueo` corren otras secciones: si sale cerca de 1,25, se repiten solo los dos, seguidos. A mano:

```bash
(cd nucleo && CARGO_INCREMENTAL=0 cargo bench --locked --bench medidas -- bloqueo)
env -u _JAVA_OPTIONS ./gradlew -p jvm-check medidas -Pmedidas=bloqueo --no-daemon --max-workers=1
```

## Riesgos y decisiones pendientes

- **El margen es corto:** con los intrínsecos apagados, importar llega a 1,21, y `reemplazarDatosTemporal`, a 1,23 con ruido. En arm64 puede salir otra cosa. Si importar pasa, toca el barrido de `cadena()`; `reemplazarDatosTemporal` no lee el Base64 y no lo arregla esta tarea.
- La referencia de la 3.11 (733 y 812 ms al importar) era más alta que la de ahora, así que el punto de partida era peor de lo que decía: 1,62 y 1,50, no 1,33 y 1,23.

## Ronda de arreglos de la revisión

Veredicto: «se une con arreglos», sin cambios en la lógica del lector.

| Punto | Qué se ha hecho |
|---|---|
| M1.1 | pendiente: la medida de arriba |
| M1.2 | `Medidas.kt` imprime las opciones `-XX:` y las del montón, vengan de donde vengan; nunca las `-D`. Aquí: `-Xmx1g -XX:+UnlockDiagnosticVMOptions -XX:DisableIntrinsic=_base64_encodeBlock,_base64_decodeBlock` |
| B1 | visto en rojo: «El rojo» |
| B2 | `'?'` en lugar de un sustituto suelto, que ya llegaba como `?` |
| B3 | `leer_de_siempre` dice que no es de tiempo constante ni para secretos; la cabecera, que lo que pasa es público o está cifrado |
| B4 | `medidas.rs` dice que el puente queda fuera |
| B5 | corregidas las dos frases de `Medidas.kt` |

Pruebas: `cargo fmt --check` y clippy en las dos formas, bien; `cargo test --locked --lib -- formato::base64 boveda::json_leer`, `ok. 31 passed; 0 failed`; `JsonBovedaDiferencialTest` (21) y `PublishedFilesNameNoModelTest` (2), `BUILD SUCCESSFUL` en `jvm-check` y en `:app`.

## Revisión experto-seguridad-cripto

- Qué se acepta lo sigue decidiendo el lector de hoy: el último grupo, el relleno y todo desde el primer byte raro (`base64.rs:139`).
- No es de tiempo constante, y el comentario lo dice. Solo recibe la sal, la clave envuelta y los datos sellados (`json_leer.rs:58`, `:63`, `:67`), que son públicos o están cifrados.
- Un Base64 malo sigue dando `Autenticacion` (`json_leer.rs:179`), y lo decodificado va en `Zeroizing`.
- La única reserva es la misma de antes, y depende solo del largo del texto.

## Revisión Doctor Rust PhD

- `resize` no reserva: cabe siempre en lo reservado (`base64.rs:148`), y `por_grupos` falla si hay una segunda reserva.
- Sin índices que puedan salirse: la tabla tiene 256 y se indexa con un `u8`; los grupos salen de `as_chunks`.

## Textos para el Abogado Digital (revisión final)

Ninguno.
