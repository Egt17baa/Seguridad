# 3.0, parte 0 bis, tarea 0b.2: el búfer del campo en Rust

22-12-2026, rama `ccr-ad702c64-hbv0n0`, desde `9e7a8555`. Código en `6756a1f8`. Sin *push* y sin CI.

## 1. Qué hay

- `nucleo/src/campo.rs`: `Campo` (lo confirmado y la composición, al final) y `Tabla` (un número por campo, 32 como mucho), con las firmas del plan. Sin `unsafe` y sin dependencias nuevas.
- `BufferUtf16`: `sustituir_final` y `quitar_antes_de_la_cola`, en un `impl` aparte y con la *feature* (`secreto.rs:144`).
- La *feature* `prueba-campo` (`Cargo.toml:76`) y su marcador (`marcadores.rs:29`).

## 2. Rojo y verde

- **Rojo, dos veces:** la *feature* no existía; y con un esqueleto que no hace nada, 22 de los 23 tests nuevos fallaban. El que pasaba, `el_error_de_la_operacion_llega_tal_cual`, solo pide que `con` devuelva el error de la operación, y el esqueleto ya lo hacía.
- **Defectos puestos a propósito:** 13 cambios en el código. Los tests ven 12. El otro mira la misma unidad por otro camino y no cambia nada.

| Comprobación (sobre lo que está en `6756a1f8`) | Resultado |
|---|---|
| `cargo fmt --check`; `clippy --all-targets --all-features -- -D warnings -W clippy::pedantic` | Sin avisos |
| `cargo test --locked` | 87, 0 fallos: los mismos nombres que antes, ni uno más |
| `cargo test --locked --features prueba-campo` | 110, 0 fallos (23 nuevos: 18 de `campo` y 5 de `secreto`) |
| `cargo test --locked --all-features` | 114, 0 fallos |
| Miri (`nightly-2026-11-15`), `campo` y `secreto` con la *feature* | 18 y 10, 0 errores; con *Tree Borrows*, igual. La propiedad, con 8 casos (2 000 sin Miri), como en la CI |
| `NucleoFuenteTest` y `NucleoPuenteTest` (JVM) | 15 y 10, 0 fallos |
| `check-cabeceras.sh` | OK, 575 archivos |

**La `.so` publicada sale igual, byte a byte.** Compilada antes y después para las tres ABI con las opciones de `cargoAndroid`, y comparada con `cmp`:

| ABI | SHA-256, antes y después |
|---|---|
| arm64-v8a | `eef29fb3…966f64` |
| armeabi-v7a | `d5c490f7…2982c5` |
| x86_64 | `b20ce494…0d626c` |

Con la *feature*, las tres llevan el marcador; sin ella, ninguna. `comprobar-so.sh` acepta la de arm64.

No se han ejecutado la suite entera de la app, `jvm-check` ni el núcleo en *release*.

## 3. Lo que el plan no decía y cómo ha quedado

1. **El tamaño de los bloques.** Crecer al doble, como `anadir`, pasaría del tope: con 3 000 unidades y una más, 6 000. La sección 5 del plan lo prohíbe. `sustituir_final` reserva la potencia de dos siguiente (`secreto.rs:170`), así que un campo nunca tiene un bloque de más de 4 096 unidades. `anadir` no cambia.
2. **Los rechazos sin código en el plan.** El campo 33 y quitar más unidades de las que hay dan `ArgumentoInvalido`. `quitar_antes_de_la_cola` no devuelve nada: si hay menos, quita lo que haya.
3. **Un par partido por el límite de la composición** (la primera mitad confirmada y la segunda en composición). «Nunca parte un par» y «no toca la composición» chocan. Manda no tocar la composición, y cuentan como dos sueltos (`campo.rs:91`).
4. **«Sin repetir en el proceso»** lo cumple cada `Tabla` por separado: en 0b.3 tiene que haber una sola, `static`.
5. **`unsafe` solo en un test:** una función que lee el bloque detrás del final (`secreto.rs:273`), como el test que nombra el plan. Pasa Miri.
6. `es_alta` y `es_baja` pasan a `pub(crate)`. No cambia la `.so`.
7. **Diez tests más** que los del plan, por ejemplo: la tabla libre mientras se usa un campo, el cerrojo envenenado y varios hilos.

## 4. Para la 0b.3

- **La guarda del marcador falta hasta entonces.** `comprobar-so.sh` todavía no conoce `CLAVERO_FEATURE_PRUEBA_CAMPO`: hoy aceptaría una `.so` con la *feature*. Es del paso 4 de la 0b.3. El comentario de `marcadores.rs` ya habla de los cuatro marcadores.
- **La CI no prueba este código todavía.** Sus tests y Miri corren sin la *feature*; solo `clippy` lo mira. El plan no lo pide en ninguna tarea. Propongo sumar en la 0b.3 `cargo test --locked --features prueba-campo` y Miri sobre `campo` y `secreto` con ella (unos 2,5 min aquí), más la línea en `nucleo/README.md`.
- **Mirar el largo antes de copiar.** `copiar_utf16` (`jni.rs:133`) reserva lo que mida el array. Las entradas del campo tienen que comparar antes con `TOPE`, o un pegado enorme reserva memoria para luego rechazarse.
- Dentro de `Tabla::con` no se puede llamar a `con`: con el mismo número esperaría para siempre.

## Revisión experto-seguridad-cripto

- **Lo que se quita queda a cero:** al sustituir (`secreto.rs:177`) y al borrar en medio (`:196`). Los tests leen el bloque detrás del final (`:278`, `:325`).
- **Al crecer,** lo quitado se borra antes de copiar y no llega al bloque nuevo; el viejo se pone a cero (`mover_y_borrar`, `:135`).
- **Al soltar,** `Zeroizing` borra el texto, también el de un campo envenenado (`campo.rs:192`). Si otro hilo lo usa, se borra cuando acaba. Que el bloque liberado esté a cero lo prueban los tests del asignador, no uno de esta tarea.
- **Entradas enormes:** 4 096 unidades, comprobadas antes de reservar (`campo.rs:71`); lo que no cabe se rechaza entero y el campo no cambia (`:353`). Como mucho 32 campos.
- **Sin copias de más:** `Campo` no tiene `Debug`, `Display` ni `Clone` (`campo.rs:234`), y contar puntos de código no descodifica el texto (`:119`).
- **El texto entra tal cual:** sin normalizar, con sustitutos sueltos y saltos de línea (DD-6).
- **Límites con nombre:** el tiempo de cada operación depende del largo y de los sustitutos, no se compara ningún secreto. Las copias en registros y en la pila no se borran: es el canario de la parte 3.

## Revisión Ingeniero Móvil Senior

- **I-2:** ninguna operación toma `KdfLock` ni espera a otra que no sea del mismo campo. La tabla se suelta antes de tomar el campo (`campo.rs:210`, probado en `:440`).
- **Una orden tardía del teclado** da `ArgumentoInvalido`, y nunca cae en el campo siguiente, porque el número no se repite (`:403`). Es el foco 1 de la sección 6.
- **Borrar** se comporta como espera un teclado con `deleteSurroundingText` y su versión en puntos de código, salvo que aquí un par nunca se parte (`:298`).
- Nada de Kotlin, del manifiesto ni de la variante cambia.

## Revisión Doctor Rust PhD

- **Sin `unsafe`** en `campo.rs` ni en las dos funciones nuevas. El único nuevo es el del test, con su `SAFETY` (`secreto.rs:269`).
- **Primero lo que puede fallar:** `sustituir_final` comprueba y reserva antes de tocar nada (`secreto.rs:157`), y después `extend_from_slice` ya tiene sitio y no realoja. El fallo por falta de memoria no tenía test; lo tiene desde los arreglos de la revisión (H-4): `sin_memoria_no_cambia_nada`, con un gancho `#[cfg(test)]` en `asignador.rs`.
- **Las restas no pueden pasar de cero:** la composición nunca es mayor que el texto, ni lo confirmado mayor que el tope. La propiedad lo recorre contra un modelo escrito de otra forma, con pares, mitades sueltas y textos largos (`campo.rs:564`).
- **Cerrojos:** un *panic* dentro de `con` envenena solo ese campo, que da `Interno` y se puede soltar (`:454`). Si se envenenara la tabla, sus campos no se podrían soltar; bajo ese cerrojo no hay código que pueda dar un *panic*, salvo la falta de memoria.
- **Límite con nombre:** `crear` usa `Arc::new` y `BTreeMap::insert`, que ante la falta de memoria cierran el proceso en lugar de dar `SinMemoria`. Son unos pocos cientos de bytes por campo. Sí hay alternativa en Rust estable (H-3 de la revisión): una tabla fija `[Mutex<Hueco>; 32]`, que no reserva nada. El prototipo se queda como está y la tabla fija va al campo definitivo (plan general, «Pendientes para la parte 4»).

## Textos para el Abogado Digital (revisión final)

Ninguno. No hay textos visibles, dependencias ni licencias nuevas.
