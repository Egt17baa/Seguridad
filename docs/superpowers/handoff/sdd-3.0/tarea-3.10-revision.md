# Revisión de la tarea 3.10

**Veredicto: se une con arreglos.** Los dos arreglos son de tests. No he encontrado ningún fallo en el código: 306 635 casos míos dan lo mismo que la 2.1.2.

Revisado `47bd7557..63556bec`. No he tocado el árbol del autor (sigue limpio en `63556bec`) y mis copias y `target` están borrados.

## Hallazgos

Críticos, Altos y Medios: ninguno.

### B-1 (Bajo, comprobado). Los tests de «cada reserva» no ven una reserva que no pueda dar error
- **Dónde:** `historial.rs:279` y `:294` (`hechas >= 19`), `limites.rs:1030` y `:1069` (`n > 60`), `limites.rs:1249` y `:1267` (`n > 6`).
- **Causa:** hacen fallar las llamadas a `reservar`, no las del asignador. Si alguien quita un `reservar`, el `insert` o `push` siguiente reserva por su cuenta y los tests siguen en verde.
- **Comprobado:** quité uno cada vez y pasé sus 69 tests de `boveda::`.

| `reservar` quitado | Sus tests | Mi test del asignador |
|---|---|---|
| `historial.rs:36` | pasan | cierra el proceso (SIGABRT) |
| `limites.rs:359` (`por_id`) | pasan | cierra el proceso |
| `limites.rs:426` (`madres`) | pasan | cierra el proceso |
| `puestas`, en `sustituir` | cae uno | cierra el proceso |

- **Consecuencia:** hoy ninguna, porque el código está bien (punto 2). Una regresión así cerraría la app sin memoria al guardar, y nadie lo vería.
- **Arreglo mínimo:** en `asignador::pruebas` (junto a `asignador.rs:290`), una cuenta atrás que haga fallar la reserva número `n` del asignador. Los tres tests deben recorrerla hasta que salga bien.
- **En el informe:** «comprobado en cada reserva y no en una muestra» vale para cada `reservar`, no para cada reserva de memoria.

### B-2 (Bajo, comprobado). Ningún test fija que, con un id repetido en `antes`, valga la última
- **Dónde:** `limites.rs:363`, `.then(i.cmp(j))`. El comentario lo dice («vale la última, como en la 2.1.2»).
- **Comprobado:** con `j.cmp(i)` pasan sus 69 tests de Rust y las 5 000 secuencias de `LimitesDiferencialTest`. Mi diferencial da 404 diferencias.
- **Precondición para notarlo:** una bóveda dañada con dos entradas del mismo id, que ya pasen de un límite, y cambios que lleguen releídos.
- **Consecuencia si se rompiera:** se rechazaría un guardado que la 2.1.2 acepta, o al revés.
- **Arreglo mínimo:** un caso junto a `limites.rs:999`. Con `antes = [grande x, grande y]`, los dos con id `a`, releer `[grande y]` da `Ok` y releer `[grande x]` da `Limite::Entrada`.

### Informativos
- **I-1. Las firmas del plan** (línea 1120) no tienen `NoAjusta::Interno`. Conviene apuntarlo en el plan antes de la 3.11.
- **I-2. Lo que se recorta o caduca sigue en el almacén.** `ajustar` y `vaciar_caducadas` solo lo sacan de `orden`; se pone a cero cuando la sesión vacía el hueco. Es lo diseñado (§3.1), y el informe lo dice. La 3.11 necesita un test con nombre: tras `confirmar` y tras `descartar`, ningún hueco lleno queda fuera de los dos estados, también si `preparar` falla después de `ajustar`.

## Punto por punto

**1. Igual que la 2.1.2: sí.** Mi diferencial es por enumeración, no por secuencias al azar. Compara byte a byte el JSON, el límite y las cuentas; 0 diferencias.

| Qué | Casos |
|---|---|
| 260 bóvedas pequeñas, con **todos los topes uno a uno**, fechas repetidas y extremos de `i64` | 170 465 |
| De 18 a 23 versiones con empates; 64 KiB de historial de −3 a +3 bytes, con la que sobra en cada posición | 4 764 |
| `con_version`: todos los tipos por todas las claves (vacía, sustitutos sueltos, `?`), wifi con el campo repetido, y marca × historial × lista de la 1.4.3 × hora | 51 664 |
| Entradas conservadas: listas de hasta 3, con ids repetidos, el mismo objeto o releído | 9 014 |
| Los 1 296 grafos de 4 carpetas, 6 000 cadenas de 4 a 8, **1 024 combinaciones de límites a la vez** (con y sin `antes`) y los bordes 30, 100, 10 000, 500, 50, 200 y 64 KiB con cada escape | 10 728 |
| La papelera con horas al azar en todo `i64`, los bordes de 2 y 30 días ±1 ms y el reloj hacia atrás | 60 000 |

- `LimitesDiferencialTest`, con mi `.so`: 3 de 3.
- El recorte de toda la bóveda hace una sola pasada y la 2.1.2 repite. Es equivalente: lo que se cuenta por versión nunca pasa de lo que de verdad se libera.

**2. La memoria: bien.** Hice fallar **cada llamada al asignador**, no solo cada `reservar`.
- `ajustar` tuvo 952 reservas; `vaciar_caducadas`, 611; `con_version`, 25.
- Siempre sale `SinMemoria`, sin cierre. En los dos primeros, los estados quedan iguales y no queda ni un byte vivo de más, salvo el sitio del propio almacén.
- En `con_version`, `nueva` se suelta.

**3. Los secretos: bien.** Las copias son `Texto`, con reserva del tamaño justo. Además, el asignador pone a cero todo lo que se suelta o crece. Medir no escribe nada. Ni `Limite`, ni `NoAjusta`, ni `Vaciado` llevan contenido. Queda lo de I-2.

**4. `Texto::igual`: no veo un riesgo real.**
- Los dos lados salen de la misma bóveda ya abierta. Quien pueda medir esos tiempos dentro del proceso ya puede leerla.
- El largo y el primer campo que cambia no dan nada que probar por fuera, porque nadie de fuera elige uno de los lados y repite.
- Recorrer el texto entero cumple la decisión (b) y cuesta poco: `ajustar` sobre 22 MiB tarda unos 140 ms aquí con la comparación y unos 90 ms sin ella.
- Mi recomendación es dejarlo como está. La decisión es del director.

**5. `se_copia` y Miri.**
- **`se_copia` sí cae,** con tres cambios míos: perder el 0, cortar a dos unidades y cambiar los sustitutos sueltos. En el primero y el tercero es **el único** que cae. Vale la pena y se puede quitar la salvedad del informe.
- **Los 15 que salta Miri:** aceptable. En `boveda/` no hay `unsafe`, y esos tests pasan enteros en los demás modos. No los he ejecutado en Miri.

**6. `Limite` e `Interno`: sin ambigüedad.**
- El detalle solo vale con el código 29 y el 0 es «sin detalle». Los números coinciden con los textos, y el test de Kotlin los fija con al menos 20 casos cada uno.
- El 6 no puede salir. En la 3.12, la tabla de Kotlin debe tratar el 6, el 0 y cualquier número fuera de 1 a 13 como error interno, no como un texto de límite.
- `Interno` pasa a `Codigo::Interno`, sin detalle.

**7. `probarReglas` no llega a las `.so` de versión.** He compilado las tres de *release* desde `63556bec`. Las sumas son las del informe en arm64, armv7 y x86_64, y `probarReglas` no aparece en ninguna. Las listas de `comprobar-so.sh:69`, `build-apk.yml:1037`, `NucleoFuenteTest` y `WorkflowHardeningTest` coinciden.

**Cambios a propósito.** 33 míos. Contra los tests de Rust del autor caen 26 y pasan 7:
- 3 son B-1 y 1 es B-2.
- 2 no cambian el resultado: `niveles > len + 1` y `b >= ahora`.
- 1 es artificial: perder `caduca` al copiar una entrada sin `rotar_meses`. También pasa `LimitesDiferencialTest`. Es barato de cubrir con una entrada que solo tenga `expiresAt`.

**Coste** (en el ordenador, con un perfil sin optimizar). `ajustar` tarda como mucho 0,26 s con 380 000 entradas, con ids de 20 000 letras o con 290 000 versiones en una entrada; nada cuadrático. Con todas las entradas recortadas, en 22 MiB de JSON, quedan 45 MiB más hasta confirmar. Coincide con lo que avisa el informe.

## Qué no he podido comprobar
- Nada en ART, en un móvil ni en armv7. La cifra de qemu es del autor.
- No he repetido Miri, `clippy`, `jvm-check` entero ni sus 45 cambios.
- Que la sesión libere los huecos: es de la 3.11.

## Revisión experto-seguridad-cripto
- No se pierde nada que la 2.1.2 conserve, y una entrada vieja que pasa de un límite se sigue guardando (`limites.rs:339`).
- La papelera usa su propia marca y no se salta dos veces seguidas (`limites.rs:478`).
- Sin primitivas ni formatos nuevos. `json_escribir.rs` solo añade medir y el escritor no cambia, así que R82 no pide una prueba nueva en ART.
- Pendiente de la 3.11: I-2.

## Revisión Ingeniero Móvil Senior
- Una firma nativa nueva, solo de prueba, ausente de las tres `.so`.
- La falta de memoria llega como error y no cierra la app, comprobado reserva a reserva. Falta el test que lo proteja (B-1).
- Los números de `Limite` son estables para la fachada.

## Revisión Doctor Rust PhD
- Sin `unsafe` en `boveda/` ni recursión. Las restas de horas van con `wrapping_sub` (`limites.rs:478`).
- `sort_unstable` con el desempate en la clave es correcto: no reserva. El desempate de `limites.rs:363` está sin test (B-2).
- Nombrar todos los campos al copiar y al comparar obliga a decidir qué hacer con uno nuevo.
- `sustituir` (`limites.rs:280`) reserva antes de tocar `orden` y deshace bien en todos los fallos.

## Textos para el Abogado Digital (revisión final)
Ninguno.
