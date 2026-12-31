# Informe: tarea 3.10 (los límites, el historial y la papelera)

Árbol `/home/user/clavero-parte-3r`, rama `local/parte-3-r`, encima de `47bd7557` (trae la 3.7, la 3.9 y la entrada de Gradle). Sin subir.

- `42a6e5a0`: el código y sus tests. El siguiente solo marca los tests que Miri salta por lentos, y el último es este informe.

**Resultado:** hecha. En 5 000 secuencias de cambios al azar, el núcleo deja el mismo JSON que la 2.1.2 o dice el mismo límite. Las `.so` publicadas no cambian. Hay **una elección para confirmar**, abajo; ninguna contradicción entre el plan y el oráculo.

**Corregido tras la revisión** (`tarea-3.10-revision.md`, B-1 y B-2; `director-parte-3-r86.md`). El primer informe daba por comprobadas tres cosas que no lo estaban: van abajo, en «Lo que el primer informe decía de más».

## Qué cambia

Nada de esto lo llama todavía la app. Lo llamará la sesión (3.11).

| Archivo | Qué |
|---|---|
| `nucleo/src/boveda/limites.rs:109` | `ajustar` (`fittedForSave`): recorta el historial y mira los límites |
| … `:50` | `Limite`, con un número fijo por texto de la 2.1.2 |
| … `:358`, `:398` | las 20 versiones y los 64 KiB de cada entrada; después, las más viejas de toda la bóveda hasta que quepa |
| … `:424` | lo recortado va a huecos nuevos. Las entradas que había no se tocan, y si algo falla los huecos quedan libres |
| … `:483` | qué entradas no se miran: las del mismo hueco y las que solo cambian de sitio |
| … `:554` | carpetas, vistas, colores y nombre (`checkStructure`) |
| … `:622` | `vaciar_caducadas` (`purgedTrash`) |
| … `:166` | `pasar_a_version_4` (`upgraded`, sin la etiqueta, y `fitted`), de R87 |
| … `:238` | `Recorte`, lo que tienen en común `ajustar` y `pasar_a_version_4`: medir y elegir |
| `nucleo/src/boveda/historial.rs:18` | `con_version` (`withVersion`) |
| … `:63`, `:71` | la fecha de la contraseña (`frozenPasswordMark`, `lastPasswordChange`) |
| `nucleo/src/boveda/modelo.rs:72`, `:244`, `:273`, `:354` | `Estado`; copiar una entrada y compararla, campo a campo |
| `nucleo/src/boveda/json_escribir.rs:39` | medir sin escribir |
| `nucleo/src/boveda/texto.rs:50`, `:58` | copiar un texto y saber si dos son iguales |
| `nucleo/src/jni/mod.rs:825`, `NucleoNativo.kt` | `probarReglas`, solo con `test-rng` |
| `comprobar-so.sh`, `build-apk.yml`, `NucleoFuenteTest`, `WorkflowHardeningTest` | `probarReglas`, en la lista de entradas que no pueden estar en la `.so` publicada |
| `LimitesDiferencialTest.kt` | 9 tests contra la 2.1.2 |

No hay `unsafe` nuevo fuera de registrar `probarReglas`, ni dependencias ni avisos apagados.

## Cómo va

- **Se decide todo antes de copiar nada.** Se mide, se eligen las versiones que se van, se miran los límites y solo entonces se copian las entradas recortadas.
- **Cada versión se mide una vez** (RT-29), y las que sobran de 20, ninguna. El tamaño de la bóveda sale de sumar lo medido, sin volver a escribirla.
- **Los números de `Limite`** van del 1 al 13 en el orden de los textos de `VaultLimits.kt`, y el test de Kotlin los fija. El 0 queda para «sin detalle». El 6, `HISTORY_TOO_BIG`, no existe en Rust: el historial se recorta antes de mirarlo. El diferencial comprueba que tampoco sale en Kotlin.

## Qué he ejecutado

Esta tabla es la del primer informe. Lo de después está en «R87».

| Orden | Resultado |
|---|---|
| `cargo fmt --check` (núcleo y *fuzzing*) | bien |
| `cargo clippy --locked --all-targets … -D warnings -W clippy::pedantic`, con todas las *features*, sin ellas y con cada una | sin avisos |
| `cargo test --locked` | 240 de la biblioteca; con `--all-features`, 289; con `test-rng`, 240; en *release*, 240; semillas, 53. 0 fallos |
| `qemu`, `boveda::` y semillas | aarch64, 69; armv7, 69; 0 fallos |
| Miri, `--lib boveda::` | 54 bien y 15 saltados por lentos, en dos tandas. Los de los límites que salta no los prueba Miri, tampoco `ajustar_sin_memoria_en_cada_reserva`, que sí corre entero en los demás; y los extremos del reloj van con 3 horas en vez de 8 |
| `:app`, tests dirigidos | BUILD SUCCESSFUL; `LimitesDiferencialTest` 3, 0 fallos |
| `./gradlew -p jvm-check test`, entero | BUILD SUCCESSFUL, 3 277 tests, 0 fallos |
| `scripts/check-cabeceras.sh` | bien (747) |
| `comprobar-so.sh` con las tres `.so` de *release* | OK las tres; ninguna lleva `probarReglas`. Con una de `test-rng` la rechaza y la nombra |

**Las `.so` de *release*,** idénticas a las de `10391340` en las tres ABI:

| ABI | SHA-256 |
|---|---|
| arm64-v8a | `085ac6dd985158edbc1d67df6bb1647fc6533fff7d546560538e4ad457445fd4` |
| armeabi-v7a | `750e3c591ffba61751269c578c1fca87ed1eeae708107d6b86d896df805e0d26` |
| x86_64 | `38c16854741409c601eacb2ce6c7bf52b043c4b83d608732b9bd19ae9837dee6` |

No ejecutado: nada en ART ni en un móvil. No hay *fuzzing* nuevo, porque el plan no lo pide aquí. No he medido lo que tarda ni la memoria con 24 MiB.

## El diferencial

- **5 000 secuencias** de tres cambios, siempre las mismas, desde bóvedas al borde de cada límite: 64 KiB por entrada, 20 versiones, 64 KiB de historial, campos, carpetas, vistas, colores y nombre. Los cambios incluyen ids repetidos, entradas releídas enteras (como con `reemplazarDatosTemporal`) y bóvedas que ya pasaban de un límite.
- El test falla si alguno de los doce límites, o alguno de los demás resultados, sale menos de 20 veces.
- **El tope de la bóveda** se prueba en las secuencias con uno pequeño, que se pasa por la entrada de prueba, contra `fitted(limit)`. Con los 24 MiB de verdad van ocho casos aparte: uno menos, justos, uno más y 30 000 más, con historial y sin él.
- **La papelera,** además, con todas las combinaciones de once horas, extremos de `i64` incluidos.
- Uno de cada diez casos va también contra el Kotlin de la app, que importar usa hasta la parte 5. Los de la papelera en los extremos, todos.

## Lo que he visto en rojo

Esta vez los tests fueron antes que el código.

- **Rust:** con las funciones vacías fallaron los 26 tests que había. 25, por su razón. `ajustar_sin_memoria_en_cada_reserva` fallaba por un error del propio test, que arreglé; sin el código que libera los huecos, cae por lo suyo.
- **Kotlin:** los 3, con una `.so` compilada con las funciones vacías. La ejecuté después de escribir el código, porque la primera vez el test no compilaba.
- **45 cambios en el código, uno a uno:** caen todos. En la primera pasada vivían 11. Para tres faltaban tests, y están puestos (el desempate de dos versiones con la misma fecha, el mismo hueco con el id repetido y las carpetas en orden inverso). Uno de los cambios no cambiaba nada y lo sustituí. Los otros siete eran un fallo de la pasada, que compartía directorio con otra compilación: repetida entera y sola, caen.
- `que_es_lo_mismo`, `iguales` y `se_copia` se escribieron después de su código. Los dos primeros caen con los cambios anteriores; a `se_copia` lo vio caer la revisión, con tres cambios.

## R87: una copia de antes de la 2.0 pasa a la versión 4

- **`pasar_a_version_4`** convierte las contraseñas antiguas en versiones y recorta el historial, en el sitio. No rechaza por ningún límite: solo falla sin memoria, o con `Interno` si un índice no lleva a nada. La etiqueta de la bóveda la pone antes quien llama, porque cuenta en el tamaño.
- **Elige antes de copiar.** Para medir usa una ficha de trabajo por entrada, y solo crea las versiones que se quedan. Ocho entradas de 256 KiB con 20 contraseñas: 160 medidas, 8 fichas y ninguna versión.
- **`ajustar` no cambia.** Sus tests de Rust y del diferencial siguen con los mismos valores, incluidas sus 110 reservas. El control da `NoCabe(Entrada)`.

| Prueba | Resultado |
|---|---|
| Rojo, con la función vacía | caen los 8 tests de Rust de R87 que había entonces y los 3 de Kotlin, por la diferencia de datos |
| `cargo fmt --check`; `clippy` con `pedantic`, con y sin `--all-features` | bien, sin avisos |
| `cargo test --locked`, la biblioteca | 253; con `canario`, 271; `prueba-abort`, 256; `prueba-campo`, 281; `test-rng`, 253; semillas, 53. 0 fallos |
| `cargo test --release --locked --lib boveda::` | 80, 0 fallos: las cuentas exactas de reservas son las mismas |
| Miri, `boveda::limites`, antes de los arreglos del repaso | 14 bien y 15 saltados por lentos, entre ellos los dos de cada reserva de `ajustar` y `pasar_a_version_4` |
| `LimitesDiferencialTest`, `NucleoFuenteTest` y `WorkflowHardeningTest` | 9, 33 y 42; 0 fallos. El último, antes de los arreglos del repaso |

- **El diferencial de R87:** 1 500 listas de las versiones 2 y 3 al azar, cada una con los 24 MiB y con un tope pequeño, contra `readAsImported(...).imported`; dos copias de casi 24 MiB, con 5 y con 20 contraseñas por entrada; y los cuatro archivos de verdad, `backup-1.1.sgbak` incluido. Uno de cada diez casos al azar, la copia grande de 5 y los archivos van también contra el Kotlin de la app.
- **Cambios a propósito en el código de R87:** ocho. Siete caían; el que hacía que `ajustar` contara las contraseñas antiguas vivía en Rust, y ahora lo caza `ajustar_no_pasa_las_contrasenas_antiguas`. Ese test se escribió después del código, y se ha visto caer con el cambio.
- **No ejecutado:** `jvm-check`, ART, `qemu` ni las `.so` de *release*, cuyas sumas de abajo son de antes de R87. La memoria de una copia de 24 MiB en el móvil es la medida de R87-10.

**Arreglos del repaso** (`tarea-3.10-repaso-r87.md`):

- **B-1:** si se quita alguna versión de un historial propio, las que quedan pasan a otra lista del tamaño justo. Antes seguía reservado el sitio de todas (25 para 20, visto en rojo). Son 99 reservas, una más.
- **B-2:** con los 24 MiB, el diferencial llama a `pasar_a_version_4`, no a la variante con tope. Con `usize::MAX` en lugar de `BOVEDA`, cae `pasarUnaCopiaDeVeinticuatroMegas`.
- **El empate de fecha** entre una versión convertida y otra propia tiene su caso con nombre, en Rust y contra la 2.1.2, en los dos órdenes.
- **Lo que queda tras un fallo:** `asignador::pruebas::sin_borrar` lleva los bytes reservados menos los puestos a cero al soltarlos. Tras cada fallo de `pasar_a_version_4` y soltar los datos, vuelve a lo de antes. El test cae si se deja una versión sin soltar y si `dealloc` no borra.
- **Un hueco repetido en `orden` puede dar un *panic*,** o convertir mal una entrada sin avisar, en `pasar_a_version_4`. `leer_datos` no los repite, y una copia hostil no puede hacerlo: repite ids, no índices. En la `.so`, `entrada` lo convierte en `Interno`. El invariante está escrito en `Datos`. En la 3.11, `importar` la llama dentro de `entrada` y antes de tocar la sesión.

## Casos con nombre que faltaban

| Caso | Dónde |
|---|---|
| `PasswordMarkTest`: los cambios que no tocan la contraseña, guardar sin cambios, sin contraseña, contraseña nueva y los dos de la entrada al borde de 64 KiB | aquí, `laFechaDeLaContrasenaNoSePierde` |
| … el archivo de la 1.4.3 | aquí la regla (`losArchivosDeVerdad`); importarlo entero, 3.11 |
| … borrar el historial, y duplicar | 3.17 |
| … la copia con una entrada al borde y su fecha | 3.11 al importar y 3.23 al comprobar |
| … lo que dicen «Salud» y el aviso de cambiarla | 3.21 y 3.15 |
| `FittedHistoryTest`, los archivos de verdad | aquí, `losArchivosDeVerdad` |
| Los sustitutos sueltos | aquí, `losSustitutosSueltos` y las secuencias al azar |

## Lo que el primer informe decía de más

- **«Comprobado en cada reserva y no en una muestra».** Los tests hacían fallar cada llamada a `reservar`, no cada reserva del asignador: al quitar un `reservar`, seguían en verde (B-1). Ahora falla la reserva n-ésima del propio asignador (`asignador::pruebas::fallando_la`), y una que no pueda dar error cierra el proceso de los tests. El número de reservas está fijado: 25 en `con_version` y 110 en `ajustar`, cuyos datos llevan ya carpetas y vistas, que antes no llegaban a `madres` ni a `por_id`.
- **`lo_que_no_se_guarda_se_borra`** no prueba que las copias se borren en los caminos de error. Falla la primera reserva, cuando aún no hay ninguna copia. Solo prueba que `nueva` se suelta, y con eso el asignador la pone a cero. Que lo copiado a medias se borre sale de los tipos (`Texto`) y del asignador, no de ese test. La revisión sí contó los bytes vivos tras cada fallo de `ajustar` y `vaciar_caducadas`: ninguno de más.
- **`la_marca_de_la_papelera_no_es_la_de_la_huella`** no prueba que la papelera reciba su marca. Prueba que la hora que se le pasa decide, con dos valores distintos. Quien elige cuál pasar es la sesión: hace falta un test en la 3.11.

**Tests nuevos de esta ronda:** el id repetido en lo de antes (B-2), copiar una entrada con solo una de las dos fechas de la caducidad, `laFechaDeLaContrasenaNoSePierde` (los casos de `PasswordMarkTest` que solo piden estas reglas) y `losSustitutosSueltos`. Las secuencias al azar llevan ahora sustitutos sueltos; antes, el propio test los cambiaba por `?` antes de dárselos al núcleo.

**Cambios a propósito de esta ronda,** uno a uno: sin el `reservar` del historial, el de `por_id` de `conservadas`, el de `madres` o el de los ids de carpetas y vistas, el proceso de los tests se cierra (SIGABRT); con el desempate por id al revés, cae `el_id_repetido_en_lo_de_antes`.

## Para el director

- **`Texto::igual`:** confirmado en R86. Se queda como está, y su comentario dice hasta dónde llega.

## Para la 3.11

- **`Estado` lleva solo `orden` y `organizacion`.** `sobre` y `revision` los añade la sesión, que es donde se define `Sobre`.
- **`NoAjusta` tiene un caso más que el plan, `Interno`:** un índice que no lleva a ninguna entrada. No debe pasar.
- **Los huecos:** `ajustar` y `vaciar_caducadas` ocupan primero los libres. Los que dejan de usar los dos estados los libera la sesión al confirmar o descartar.
- **La memoria:** solo se copian las entradas que se recortan. En el peor caso, una bóveda en la que se recortan todas, están las dos versiones a la vez hasta confirmar. Conviene que la medida de los 24 MiB lo incluya.
- `vaciar_caducadas` da cuántas ha quitado y si se la ha saltado: lo que piden `sucesos[1]` y `sucesos[2]`.

## Revisión experto-seguridad-cripto

- Nada se pierde sin querer: solo se quita historial, y si falta memoria el estado queda como estaba (`sustituir`, en `limites.rs`), comprobado haciendo fallar cada reserva del asignador.
- La papelera no se salta dos veces seguidas (`vaciar_caducadas`). Que reciba su marca y no la de la huella depende de quien llame, y se comprueba en la 3.11.
- Las copias van en los mismos tipos que se borran al soltarse; por los tipos, no por un test propio.
- No cambia ningún formato, primitiva ni texto.

## Revisión Ingeniero Móvil Senior

- Una firma nativa nueva, `probarReglas`, que no está en la `.so` de *release*.
- Los límites, las fechas y el orden son los de hoy, así que una bóveda vieja que pasa de un límite se sigue guardando.
- `LimitesDiferencialTest` tarda alrededor de minuto y medio, casi todo en las secuencias.

## Revisión Doctor Rust PhD

- Sin recursión ni `Box`. Toda reserva que depende de los datos pasa por `reservar`.
- Se ordena sin reservar: el orden estable de la biblioteca reserva y, sin memoria, cierra el proceso. El desempate va en la clave (`limites.rs:377`).
- Las restas de horas dan la vuelta (`limites.rs:628`, `:649`). Con `overflow-checks`, una normal sería un *panic*.
- Copiar y comparar una ficha nombra todos sus campos: uno nuevo no compila hasta que se decide qué hacer con él.
- Las carpetas se recorren por índices, 500 por 500 pasos como mucho.

## Textos para el Abogado Digital (revisión final)

Ninguno. No hay textos visibles nuevos.
