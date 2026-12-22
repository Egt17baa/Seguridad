# Revisión de la tarea 0b.2

**Commit revisado:** `6756a1f8`, en un clon aparte, ya borrado. No he tocado el árbol principal.

## Veredicto

**Aprobada.** No hay ningún hallazgo Crítico ni Alto en el código. No he conseguido que falle, que lea memoria soltada ni que deje un resto del secreto en los bloques del búfer.

**Antes de la 0b.6 hace falta una decisión del director (H-1).** Tal como está escrito, el criterio B1 no puede cumplirse en la fila 6. El campo de hoy y el búfer nuevo borran cosas distintas cuando hay texto en composición. El fallo está en el plan, no en este commit.

## Hallazgos

| # | Gravedad | Dónde | Qué |
|---|---|---|---|
| H-1 | **Media** (Important, del plan) | plan `:33`, `:443`, `:453`; `campo.rs:91` | La fila 6 da «acd» en el propio y «abc» en el de hoy |
| H-2 | Baja | `campo.rs:98-105` | Dos «borrar 1» sobre un emoji quitan también el carácter anterior; hoy no |
| H-3 | Baja | `campo.rs:172-183` | `crear` sin memoria cierra el proceso, y sí hay alternativa en Rust estable |
| H-4 | Baja | `secreto.rs:157-186`, `:316` | Ningún test ve si `sustituir_final` borra antes de reservar |
| H-5 | Baja | `build-apk.yml:480-482`, `comprobar-so.sh:56` | La CI no ejecuta estos tests ni conoce el marcador |
| H-6 | Info | `campo.rs:174` | El campo 33 y un número caducado dan el mismo código |

### H-1. Borrar con composición: el campo de hoy hace otra cosa
- **Escenario:** «ab» confirmado, «cd» en composición, borrar 1. El plan y el búfer dan `acd`.
- **Evidencia:** ejecuté las clases reales de Compose `ui-text` 1.12.1, la versión de la app, con sus propias órdenes de edición:

  | Orden | Campo de hoy | Campo propio |
  |---|---|---|
  | «ab», compone «cd», borra 1 (unidades o puntos) | **`abc`** | **`acd`** |
  | «x😀», borra 1 unidad | `x` + U+D83D suelto | `x` |
  | «x😀», borra 1 unidad, dos veces | `x` | vacío |
  | «x😀», borra 2, o 1 punto | `x` | `x` |
  | «a» + mitad alta, compone la mitad baja, borra 1 | `a` + la alta | `a` + la baja |

  - Compose borra desde el cursor, que está al final de la composición. `RecordingInputConnection`, la conexión que usa hoy el `OutlinedTextField` de `PasswordField`, crea esas mismas órdenes.
  - Por lo que conozco de `BaseInputConnection` de Android, esa salta la composición y da `acd`. No lo he ejecutado.
- **Consecuencia:** B1 exige que los dos campos den lo mismo y lo esperado. En la fila 6 eso es imposible, y B1 fallido lleva al veredicto C. La regla «manda el de hoy» solo cubre las filas 5 y 10. DD-2 prohíbe mover los criterios después de medir, así que se decide **antes**.
- **Arreglo recomendado:** dejar `acd` y dar a la fila 6 un valor propio por campo, como la 14: «Propio», `acd`; «De hoy», `abc`. Es lo que el teclado espera de la plataforma.
- **La otra opción:** imitar a Compose para que las mismas pulsaciones den la misma contraseña que hoy. Eso cambia `borrar`, sus tests y el plan.

### H-2. El emoji y el borrado por unidades
- **Escenario:** un teclado que no puede leer el campo y borra un emoji con dos órdenes de una unidad se lleva también el carácter anterior («x😀» queda vacío). Quien escribe solo ve un círculo menos.
- **Valoración:** «nunca parte un par» es lo que pide el plan, y es mejor que dejar medio emoji invisible. No cambiaría el código.
- **Arreglo:** sumar a la 0b.6 «x😀, borra 1» y «x😀, borra 1 dos veces», con valor propio por campo. En la 0b.7, probar el retroceso de Gboard sobre un emoji, que B5 no incluye.

**El desvío 3 del informe (el par partido por la composición) es aceptable.** Exige que el teclado mande las dos mitades de un emoji en órdenes distintas. Hoy también queda una mitad suelta, solo que la otra. No se borra de más y el resultado es estable. Está documentado y probado (`campo.rs:87-90`, `:342`).

### H-3. `Tabla::crear` sin memoria
- **Evidencia:** con un asignador que falla, sale «memory allocation of 56 bytes failed» y SIGABRT. El autor lo describe bien.
- **Choca** con «un fallo del núcleo nunca cierra la app desde el campo» (plan `:146`). Capturar `OutOfMemoryError` en Kotlin no lo evita.
- **«En Rust estable no hay versión que falle sin cerrar» no es exacto.** Como el tope es 32, basta una tabla fija `[Mutex<Hueco>; 32]` con el número y un `Option<Campo>`: no reserva nada. Lo comprobé con un boceto que abre 32 huecos con el asignador fallando.
- **Arreglo:** aceptarlo como límite con nombre en el prototipo, corregir esa frase y apuntar la tabla fija para el campo definitivo de la parte 4. En esa versión hay que volver a mirar el número después de tomar el cerrojo del hueco.

### H-4. El camino sin memoria no tiene test
- **Evidencia:** moví el borrado de `sustituir_final` delante de la reserva. Así, sin memoria, se perdería el texto. Los 100 tests de la biblioteca siguen en verde.
- **El código actual está bien:** con mi asignador que falla, 22 370 rechazos `SinMemoria` dejaron el texto y la composición intactos.
- **Arreglo:** `asignador.rs` ya tiene ganchos `#[cfg(test)]` (`pruebas::contar`). Uno más, «falla en este hilo», permite el test. Después hay que repetir el `cmp` de las `.so`.

### H-5. La CI
Confirmo lo que dice el informe: solo `clippy` compila este código en la CI, y `comprobar-so.sh` no conoce `CLAVERO_FEATURE_PRUEBA_CAMPO`. La propuesta del autor (`cargo test --locked --features prueba-campo` y Miri con la *feature*) debe ser **obligatoria en la 0b.3**, junto con la guarda del marcador, que ya está en su paso 4.

### H-6. El mismo código para dos casos
No hace falta cambiarlo en el prototipo. Que la 0b.3 no trate «32 abiertos» como «campo ya soltado».

## Lo que está bien

- **Contrato de edición:** 40 000 secuencias al azar de 30 órdenes contra un modelo mío, con otra forma de borrar. Llevaban sustitutos sueltos, saltos de línea, `usize::MAX`, largos de 4 090 a 4 200 y fallos de memoria. Hubo 87 997 rechazos por el tope y ninguna diferencia en el texto, la composición, los largos ni los errores.
- **Restos en memoria:** tras cada orden miré el bloque entero detrás del final, y cada bloque justo antes de liberarse. Ninguno llevaba texto, tampoco al soltar un campo envenenado. La capacidad nunca pasa de 4 096.
- **Números de campo:**
  - 3 000 carreras de tres hilos usando un campo y dos soltándolo. Siempre lo suelta uno solo, y el uso tardío da `ArgumentoInvalido`.
  - El número no se repite, y los negativos se rechazan.
- **Sin secreto en `Debug`, errores ni pánicos:** `Campo` no tiene `Debug`, `Display` ni `Clone`, los errores son códigos, y los pánicos posibles solo llevarían índices.
- **Con la *feature* apagada nada cambia:** compilé las tres ABI en *release*, con `cargo-ndk`, en el commit y en su padre. Son **iguales byte a byte**. Mis hashes no son los del informe porque no usé `--remap-path-prefix`. Con la *feature* sale el marcador en las tres; sin ella, en ninguna.
- **Cifras del informe, repetidas y correctas:**
  - tests: 87, 110 y 114, sin fallos;
  - `fmt` y `clippy` pedantic, limpios;
  - Miri, 28 tests sin errores.
- **Los demás desvíos (1, 2, 4, 5, 6 y 7), correctos.** El 1 (potencias de dos) hace falta para respetar el tope.

**Llamar a `con` dentro de `con`:** en este commit se bloquea para siempre, y el KDoc lo avisa para el mismo número. Con dos campos cruzados en dos hilos también pasaría. En el árbol principal la 0b.3 ya está añadiendo un test para que dé `Interno`; ese cambio no lo he revisado.

## No comprobado

- Gboard, TalkBack ni ningún teclado real: H-1 y H-2 salen de ejecutar las clases de Compose en la JVM.
- Miri con *Tree Borrows*, `NucleoFuenteTest`, `NucleoPuenteTest` y `check-cabeceras.sh`: no los he repetido.
- Las copias en pila y registros: siguen siendo el canario de la parte 3.
- El rechazo de números negativos en `borrar`, que es de la 0b.3.

## Revisión experto-seguridad-cripto

- **Modelo de amenaza:** alguien que lee la memoria del proceso, y un teclado con órdenes hostiles o tardías.
- **Borrado:** lo quitado, a cero (`secreto.rs:177`, `:196`). El bloque viejo se borra entero al crecer (`:135-139`). Lo sustituido no llega al bloque nuevo.
- **Entradas enormes (decisión (a)):** el tope se mira antes de reservar (`campo.rs:72`) y el rechazo es entero. La 0b.3 tiene que mirar el largo **antes** de `copiar_utf16` (`jni.rs:133-140`), que reserva lo que mida el array. Coincido con el autor.
- **Campo envenenado:** su texto sigue en memoria hasta `soltar`, que funciona y lo borra. Kotlin tiene que soltarlo también tras `INTERNO`.
- **Límite con nombre:** el bloque conserva su tamaño, a cero, hasta soltar el campo. Solo revela un largo aproximado.
- No hay primitivas nuevas ni comparaciones de secretos.

## Revisión Ingeniero Móvil Senior

- **Teclado:** `confirmar`, `componer` y `terminar` siguen el contrato de `InputConnection`. `borrar` difiere del campo de hoy (H-1, H-2).
- **Órdenes tardías:** dan `ArgumentoInvalido` y no caen en otro campo (`campo.rs:403-416`).
- **Hilo principal:** no toma `KdfLock`. Todo es lineal sobre 4 096 unidades como mucho, y `con` suelta la tabla antes de tomar el campo (`campo.rs:215-219`).
- **Para la 0b.4 y la 0b.5:** el círculo es por grafema y el retroceso por punto de código. Un emoji de familia pide varios retrocesos sin que cambie el círculo. Conviene decidirlo allí.

## Revisión Doctor Rust PhD

- **`unsafe`:** ninguno en `campo.rs` ni en las dos funciones nuevas. El del test (`secreto.rs:273`) tiene un `SAFETY` correcto, y Miri lo acepta.
- **Orden ante fallos:** comprueba y reserva antes de cambiar nada, y `extend_from_slice` ya no realoja. Falta el test (H-4).
- **Aritmética:** `TOPE - confirmadas()` y `len - composicion` no pueden pasar de cero. Lo recorrí con el modelo en cada paso, con comprobación de desbordamientos.
- **Concurrencia:** en `soltar`, el campo se suelta fuera del cerrojo de la tabla (`campo.rs:193-199`). Un pánico envenena solo ese campo.
- **Falta de memoria:** H-3.

## Textos para el Abogado Digital (revisión final)

Ninguno. No hay textos visibles, dependencias ni licencias nuevas.
