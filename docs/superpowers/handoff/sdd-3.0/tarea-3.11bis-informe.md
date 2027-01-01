# Informe: tarea 3.11 bis (el Base64 de la bóveda, por grupos)

Árbol `/home/user/clavero-parte-3`, rama `local/parte-3-s11b`, encima de `3c846107`. Sin subir.

**Resultado:** hecha en x86_64. Importar pasa de 1,62 y 1,50 veces la 2.1.2 a **1,21 y 1,15** en el peor caso de la sesión tranquila, y las cinco operaciones quedan por debajo de 1,25. Falta `medidas-arm64`, que es de la CI.

## Qué cambia

| Dónde | Qué |
|---|---|
| `nucleo/src/formato/base64.rs:137` | `leer_por_grupos`: reserva una vez, lee los grupos llanos y deja lo demás al lector de siempre |
| … `:146` | `grupos_llanos`: cuatro bytes por la tabla `VALORES` (`:25`), sin contar el último grupo; se para en el primero que no es del alfabeto |
| … `:122`, `:169` | `leer_de_siempre`, el lector de hoy del alfabeto normal. Estaba en `json_leer.rs`; se trae para compararlo con el nuevo |
| … `:194` | `seguir`: el bucle de `leer` sin su reserva. Sin esto, pasar al lector de hoy contaba como otra reserva |
| `nucleo/src/boveda/json_leer.rs:172` | `de_utf8` va por grupos. Con escapes o algo que no es ASCII, todo por el de hoy (`:67`) |
| … `:77` | `datos_llanos`, para que el *fuzzing* vea el texto de los datos |
| `nucleo/fuzz/src/objetivos.rs:762` | `json_boveda` compara los dos lectores en los tres textos; dos semillas más largas |
| `nucleo/benches/medidas.rs:565`, `:666` | `bloqueo` con 20 muestras, y abrir con la maestra y con la huella |
| `jvm-check/…/medidas/Medidas.kt:303` | la sección `bloqueo`, con el `VaultStore` de la 2.1.2 |
| `JsonBovedaDiferencialTest.kt:365` | `elBase64PorGrupos` |

`leer_como_el_jdk` y `leer_canonico` no se tocan. Sin `unsafe`, sin crates, sin instrucciones de un procesador y sin cambios en la CI.

## El rojo

- **El tiempo:** con el lector de antes y la sección nueva, importar da 993 y 1 017 ms, frente a 613 y 676 de la 2.1.2: 1,62 y 1,50.
- **El lector:** sin él, los tests no compilan (`unresolved imports`). Con `grupos_llanos` vacío, `FAILED. 6 passed; 2 failed`: `por_grupos_es_como_hoy` y `por_grupos_al_azar`.
- **`elBase64PorGrupos` no se ha visto en rojo:** el lector de hoy también lo cumple. Es una guarda contra Java.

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
- **Al abrir,** el bloqueo llega tras mirar la marca y antes de descifrar. Queda por debajo de 1,25: no hace falta llevarlo al director.
- **Los intrínsecos de Base64:** este entorno los apaga en la JVM (`_JAVA_OPTIONS`), y eso podía favorecernos. Medido otra vez con ellos encendidos, como en la CI, y con un emulador de otra tarea ocupando un núcleo: importar, de 0,97 a 1,13. Lo más alto es `reemplazarDatosTemporal` con 1 KB, 1,23 y 1,19.
- **El barrido de `cadena()` no se hace:** era solo si importar seguía por encima.

**Para arm64 no hay que cambiar nada:** `medidas-arm64` lanza el banco y `medidas` enteros, y los dos llevan ya `bloqueo`. Aquí son unos 7 minutos más en un trabajo con 150 de tope. Para repetirlo a mano:

```bash
(cd nucleo && CARGO_INCREMENTAL=0 cargo bench --locked --bench medidas -- bloqueo)
./gradlew -p jvm-check medidas -Pmedidas=bloqueo --no-daemon --max-workers=1
```

## Riesgos y decisiones pendientes

- **El margen es corto:** importar llega a 1,21, y `reemplazarDatosTemporal`, a 1,23 con ruido. En arm64 puede salir otra cosa. Si importar pasa, toca el barrido de `cadena()`; `reemplazarDatosTemporal` no lee el Base64 y no lo arregla esta tarea.
- La referencia de la 3.11 (733 y 812 ms al importar) era más alta que la de ahora, así que el punto de partida era peor de lo que decía: 1,62 y 1,50, no 1,33 y 1,23.

## Revisión experto-seguridad-cripto

- Qué se acepta lo sigue decidiendo el lector de hoy: el último grupo, el relleno y todo desde el primer byte raro (`base64.rs:137`).
- No es de tiempo constante, y el comentario lo dice. Solo recibe la sal, la clave envuelta y los datos sellados (`json_leer.rs:58`, `:63`, `:67`), que son públicos o están cifrados.
- Un Base64 malo sigue dando `Autenticacion` (`json_leer.rs:179`), y lo decodificado va en `Zeroizing`.
- La única reserva es la misma de antes, y depende solo del largo del texto.

## Revisión Doctor Rust PhD

- `resize` no reserva: cabe siempre en lo reservado (`base64.rs:146`), y `por_grupos` falla si hay una segunda reserva.
- Sin índices que puedan salirse: la tabla tiene 256 y se indexa con un `u8`; los grupos salen de `as_chunks`.

## Textos para el Abogado Digital (revisión final)

Ninguno.
