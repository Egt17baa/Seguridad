# Tarea 3.11: verificación

## Veredicto: el código se une, y con él los tests del *commit* `cfa566d1`

- **El código aguanta.** No he encontrado ningún hilo parado, ningún resultado tardío ni ninguna clave sin borrar.
- **Las dos listas (R90-13 y repaso):** todos los mutantes caen con un test con nombre, menos uno, que es equivalente.
- **Los tests del autor tenían huecos.** De otros 52 mutantes míos, 9 rompen una regla y su suite queda en verde. En uno de ellos (P10), y casi siempre en otro (P9), la clave se queda viva en una bóveda ya bloqueada.
- **Según R90-13, un mutante vivo pide un test antes de unir.** Ya están escritos: los 9 caen ahora con un test dirigido.

**Entrega:** *commit* `cfa566d1`, en `local/verif-3.11`. Solo añade `nucleo/src/boveda/sesion/al_azar.rs` y tres líneas al final de `sesion.rs` (`#[cfg(test)] mod al_azar;`). El código de producción no cambia. El autor del *commit* es el de la configuración de git, el mismo que en el anterior de la rama.

## Hallazgos: huecos en los tests, no fallos del código

Todas las líneas son de `nucleo/src/boveda/sesion.rs`. Para repetir uno, se hace el cambio y se corre `cargo test --locked --lib -- boveda::sesion manejador`. El test nuevo está en `al_azar.rs`.

| | Cambio que la suite del autor no ve | Qué pasaría | Test que ahora lo tumba |
|---|---|---|---|
| **P10** Media | `:1207`, `descartar` sin `&& sitio.marca != Bloqueada` | Si el bloqueo llega mientras se descarta, la sesión vuelve a su sitio con la **clave viva** | `bloquear_a_mitad_de_confirmar_y_de_descartar` |
| **P9** Media | `:1174`, lo mismo en `confirmar` | Lo mismo. El autor lo ve por suerte: 1 de 3 pasadas | el mismo |
| **P23** Media | `:899`, sin `!s.en_uso` | Abrir otra bóveda libera el sitio de una que alguien está usando; al terminar, ese hilo escribe en el sitio de otra | `reservar_no_quita_la_que_esta_en_uso` |
| **P27** Media | `:1050`, `antes` se pregunta solo la primera vez | Un guardado que ya está en el disco da `BLOQUEADA`, si el bloqueo llega mientras `confirmar` espera | `bloquear_mientras_confirmar_espera_el_turno` |
| **P35** Media | `:823`, el turno se libera antes de borrar la sesión | `soltar` vuelve con la bóveda aún sin borrar | `soltar_vuelve_con_todo_borrado` |
| **P2** Media | `:932`, en `meter`, el cerrojo antes que la sesión | La que no entra se borra con el cerrojo tomado, y `bloquear` espera en el hilo principal | `la_que_no_entra_se_borra_sin_el_cerrojo` |
| **Q38** Media | `:1189`, `descartar` sin mirar `Dentro` | Un hilo se espera a sí mismo, o dos se esperan entre sí | `descartar_dentro_de_un_turno_no_hace_nada` (por plazo) |
| **P3** Baja | `:1092`, no mira la marca al entrar | Con `Cerrando`, una lectura corre sobre los datos aunque su resultado no salga | `bloqueada_no_se_lee_ni_para_nada` |
| **Q44** Baja | `:1161`, sin `n != 0` | Confirmar el 0 en una bloqueada da `Ok` sin haber escrito nada | `confirmar_el_cero_no_vale` |

El test de hilos también tumba los nueve menos Q38.

## Mutantes de las dos listas

Uno a uno, con el código restaurado entre uno y otro. Todos compilan. Los compilé con `opt-level=0` para el crate propio, por rapidez.

| Mutante | Línea | Cae con (tests del autor) |
|---|---|---|
| Borrar con el cerrojo, en `soltar` | 1267 | `bloquear_durante_soltar_24_mib` (tras agotar su espera interna de 1 s) |
| Borrar con el cerrojo, en `reservar_numero` | 901 | `bloquear_durante_reservar_24_mib` |
| `meter` no mira `tuvo` | 941 | `un_numero_no_admite_otra_sesion`, `los_numeros_que_no_son` |
| `meter` no pone `tuvo` | 944 | `una_acabada_no_ocupa_sitio` y 6 más |
| `reservar_numero` sin `tuvo` | 899 | `una_bloqueada_no_ocupa_sitio` |
| Ídem, con «conserva la sesión» en su lugar | 899 | `una_acabada_no_ocupa_sitio` |
| `terminar` sin `soltado` | 813 | `soltar_desde_su_turno_libera_el_sitio` |
| `Libera` sin `soltado` | 847 | el anterior y `un_turno_por_hilo` |
| Sin el descarte; solo lo entregado; solo lo preparado (3 mutantes) | 1098-1099 | `una_llamada_que_falla_no_cambia_nada` |
| Sin `entregado = 0` | 1194 | `lo_descartado_no_se_confirma`, `descartar_a_la_vez_que_bloquear` |
| `descartar` no baja `pendiente` | 1194 | `abrir_otra_no_pierde_lo_entregado`, `descartar_a_la_vez_que_bloquear` |
| `reservar_numero` sin `pendiente` | 899 | `abrir_otra_no_pierde_lo_entregado` |
| Cada `sigue()?` de `sellar` (3) | 313, 318, 323 | `sellar_se_corta_en_cada_tramo`, `la_marca_se_mira_en_cada_tramo_al_abrir` |
| Los otros `sigue()?` (4), y `con_borrador` sin preguntar al abrir y al importar (2) | 466, 550, 552, 602; 561, 640 | `la_marca_se_mira_en_cada_tramo_al_abrir` |
| Sin la marca final; con la marca de antes de `f` (2) | 1117; 1103 | `bloqueada_a_mitad_borra_el_resultado` y 8 más |
| Sin `borrar_clave` | 1241 | `dos_bloqueos_seguidos`, `el_numero_viejo_no_revive` y 3 más |
| `notify_one` en `terminar`, `Libera` y `quitar` | 817, 853, 924 | `quien_espera_el_turno_se_entera`, **solo por plazo** (60 s) |
| `notify_one` en `manejador.rs` | 112 | `manejador_al_terminar_se_enteran_todos` |
| `notify_one` en `manejador.rs` | 131 | `manejador_soltar_espera_al_que_esta_dentro`, **solo por plazo** |
| Dos `DENTRO` | 30 | `un_turno_por_hilo_entre_tablas` |
| `soltado` antes que `f` | 813 | **Vivo, equivalente** (abajo) |
| Sin la conversión de `confirmar` | 1180 | `lo_descartado_no_se_confirma`, `descartar_a_la_vez_que_bloquear` |
| `acabada` antes del descarte | 1101 | `una_llamada_que_falla_no_cambia_nada` |
| `con_borrador` sin `vaciar` | 166 | `un_borrador_no_deja_huecos_de_nadie` |

**Por qué `!sitio.soltado && f(sitio)` no se nota:**
- `soltar` pone `soltado` y `Bloqueada` bajo el mismo cerrojo.
- Con esa marca, `f` solo apuntaría cosas en un sitio que `Libera` deja en blanco enseguida.
- El resultado ya sale `Bloqueada`, y con `en_uso` puesto nadie más toma el sitio.
- No hace falta test.

**Los otros 52:** 42 caen con los tests del autor y 9 son los de arriba. El que queda es equivalente: reservar sin limpiar el sitio, que al estar libre siempre está ya en blanco.

## Test de cuatro hilos

- **Órdenes:** las de R90-13 y las cuatro del repaso, más leer, adjuntos, `sigue`, otra maestra y creaciones sin confirmar.
- **Qué exige:** lo de R90-13 y el repaso. Además, que cada llamada reciba su propia sesión, que no se pierda nada confirmado y que se pueda volver a guardar al final.
- **Tabla vacía:** la mitad de las vueltas acaba sin que nadie llame a `soltar`.
- **`sin_borrar()`:** es de cada hilo, así que se suma el de todos y tiene que dar 0.

| | Vueltas o semillas | Tiempo | Fallos |
|---|---|---|---|
| Nativo | 683 289 vueltas, desde la semilla 10 000 000 | 600,01 s | 0 |
| Miri, sellando de verdad | 64 semillas (1 a 64) | 22 a 68 s cada una, 37 de media | 0 |
| Los 9 tests, repetidos | 140 pasadas, 80 de ellas de cuatro en cuatro | | 0 |

- Una versión anterior del test pasó otras 64 semillas en Miri, sin fallos.
- Después de esas dos pasadas largas, `cuatro_hilos` solo cambió en avisos de clippy y comentarios.
- Mientras lo escribía dio seis rojos (semillas 11, 13, 3020, 101177, 201213 y 303495). Los atribuyo a mis apuntes, no al código: tras corregirlos no ha vuelto a fallar.
- En la suite normal, `cuatro_hilos` da 300 vueltas y tarda menos de 1 s. En el Miri de la CI, el archivo suma unos 36 s.

**Suite y estilo:** `cargo test --locked`, 340 tests de la biblioteca y los de integración, en verde. Pasan `cargo fmt --check`, `clippy -D warnings -W clippy::pedantic` con y sin `--all-features`, y `check-cabeceras.sh`.

## *Fuzzing*: `scripts/nucleo/fuzz.sh cambios 1500`

```
Done 1236028 runs in 1501 second(s)
stat::number_of_executed_units: 1236028
stat::average_exec_per_sec:     823
stat::new_units_added:          11491
stat::slowest_unit_time_sec:    0
stat::peak_rss_mb:              568
fuzz.sh: no failure in: cambios
```

Salida 0. Nunca coincidió con Miri.

## La `.so` de *release*

Compilada desde `eb6d854f` con las órdenes de `cargoAndroid`, y otra vez con `strip=false` para ver los símbolos.

| ABI | Símbolos sin quitar | `AlSoltar` | `comprobar-so.sh` |
|---|---|---|---|
| arm64-v8a | 6140 | 0 | OK |
| armeabi-v7a | 4592 | 0 | OK |
| x86_64 | 2362 | 0 | OK |

**Ese 0 prueba poco todavía.** Tampoco hay ningún símbolo de `sesion`: nadie la llama hasta la 3.12, y el enlazador la quita entera. La prueba que vale hoy es la `.rlib` de *release*: contiene `Sesiones` y `Borrador`, y ni `AlSoltar` ni `al_soltar`. **Conviene repetir la búsqueda en la 3.12.**

## Lo que no he podido comprobar

- Los modos `canario`, `prueba-abort`, `prueba-campo` y `test-rng` de `cargo test`, y la batería de Gradle.
- La tabla en ARM de verdad: solo x86_64 y Miri.
- Un *panic* dentro del borrado de la sesión. El repaso lo razona, y no lo he ejecutado.
- En nativo, la semilla repite las órdenes, no el reparto entre hilos. En Miri, con el mismo `-Zmiri-seed`, las dos cosas.
- `bloquear_a_mitad_de_confirmar_y_de_descartar` no corre en Miri, porque tardaría demasiado.

## Cierre

- **Archivos:** los dos del *commit*. `git status --short` está limpio en mi copia y en `/home/user/Seguridad`. He borrado lo compilado y las copias temporales.
- **Para repetir los mutantes:** `/tmp/claude-0/s/660241588741/scratchpad/mut.py` y su salida, `/tmp/claude-0/s/660241588741/scratchpad/mutantes.txt`. Esa salida no incluye los 17 últimos ni las repeticiones.
- **Riesgos:** ninguno nuevo en el código.
- **Decisión pendiente:** si entra `cfa566d1`. Sin él, los nueve huecos siguen abiertos justo antes de construir la 3.12 encima.

### Revisión experto-seguridad-cripto
- Con `Bloqueada` y el turno libre, la clave está siempre a cero o ya no está. Se mira durante todo el test de hilos y al final de cada vuelta.
- Tras un bloqueo total no sale nada con `Ok`, salvo confirmar lo ya entregado.
- Al acabar cada vuelta, todo lo reservado se ha soltado y puesto a cero.

### Revisión Doctor Rust PhD
- Miri no ve carreras de datos ni memoria mal usada en 64 repartos distintos de cuatro hilos.
- El test no usa `unsafe` ni dependencias nuevas. En Miri, por defecto, monta el borrador a mano para no sellar; las 64 semillas sí sellaron.

### Revisión Ingeniero Móvil Senior
- `bloquear` no se queda parado mientras otro hilo borra una sesión, tampoco cuando la borra `meter`, que no tenía test.
