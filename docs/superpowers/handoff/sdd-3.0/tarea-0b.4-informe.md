# Clavero 3.0, parte 0 bis, tarea 0b.4: las reglas del campo, sin Android

Encargo: `docs/superpowers/plans/2026-12-22-clavero-3.0-parte-0-bis.md`, «Tarea 0b.4». Todo es local: sin *push* ni CI.

## Qué se ha hecho

`LogicaDelCampo` (`app/src/pruebaCampo/java/app/seguridad/pruebacampo/LogicaDelCampo.kt`) decide qué hace el campo con cada orden del teclado, sobre `BuferNativo`. Tiene las operaciones del plan. Además:

- `insertar` (`:39`): una tecla física o un pegado a mitad de una composición va detrás de ella. Con `confirmar` la sustituiría y se perdería lo escrito.
- `largo`, `conTexto` y `resumen` (`:128`, `:141`, `:156`): lo que la pantalla de la 0b.5 necesita leer. `conTexto` presta el texto en un `CharArray` y lo pone a cero al acabar, también si falla quien pinta.
- `Cambio.desde` y `Cambio.despues`, calculados, para los eventos de accesibilidad.
- `grafemas` (`:196`), para pintar un círculo por grafema (§2 y 0b.5 del plan).

Cómo se comporta:

- **Un fallo del núcleo nunca sale** (`:176`): devuelve `false`, no cambia nada y no avisa. Tras `INTERNO`, además, cierra el campo, porque su texto seguiría en memoria.
- **Tras `soltar`**, todo devuelve `false`, sin excepción. `soltar` cierra el búfer, no solo lo olvida.
- **El `CharArray` que entra queda a cero siempre**, también con el campo ya soltado, cuando el búfer no llega a verlo.
- **Borrar** sigue a R16-15 y R16-16: «ab» más la composición «cd», borrar 1, da `acd`; y nunca parte un par.

## Rojo y verde

- **Rojo:** con un esqueleto que compila y no hace nada, fallan los 12 tests. `insertar` se añadió después, con su test en rojo antes.
- **Verde:** `:app:testPruebaCampoUnitTest --tests 'app.seguridad.pruebacampo.*'`: 23, 0 fallos (13 de `LogicaDelCampoTest` y 10 de `BuferNativoTest`).
- La suite entera de `:app` y la de jvm-check se pasan una vez, al final de la 0b.5: las cifras están en `tarea-0b.5-informe.md`.

## Desvíos y límites

- Retroceso dentro de una composición la escribe otra vez, más corta, como haría el teclado: su `Cambio` da las cuentas de esa escritura, no «un borrado».
- `lineaNueva` termina la composición y devuelve si el campo sigue vivo. La acción la hace quien llama.
- `grafemas` sigue la definición del plan, no todas las reglas de Unicode: una bandera son dos círculos.
- La clase cuenta por su lado las unidades en composición, porque el núcleo no da manera de preguntarlas. La 0b.6 comprueba el resultado con el teclado de prueba.
- Es para un solo hilo, el de la interfaz.

## Revisión experto-seguridad-cripto

- **I-2:** ningún `String` del contenido en `LogicaDelCampo.kt`. Las copias que hace, la cola de una composición (`:85`) y la que se presta para pintar (`:141`), se ponen a cero en `finally`. Confirmado por test (`elArrayQuedaACero`) la segunda y por lectura la primera.
- **Decisión (a):** nada reserva más que el campo, de 4 096 unidades como mucho. Lo que no cabe se rechaza entero (`siNoCabeNoCambiaYNoAvisa`). Confirmado.
- **Decisión (b):** una orden tardía no hace nada (`trasSoltarTodoDevuelveFalse`). Confirmado.
- `Cambio` lleva solo cuentas, nunca texto. Confirmado por lectura.

## Revisión Ingeniero Móvil Senior

- Sin Android: se prueba en la JVM con el núcleo de verdad, no con uno simulado. Solo el test de los fallos usa un búfer que falla a propósito.
- El aviso va fuera de lo que se captura (`:176`): un error de la vista no se disfraza de fallo del núcleo. Confirmado por lectura.

## Revisión Doctor Rust PhD

- El núcleo no cambia en esta tarea. Las reglas usan `campo.rs` tal como quedó en la 0b.2 (R16-15 y R16-16).

## Textos para el Abogado Digital (revisión final)

Ninguno.
