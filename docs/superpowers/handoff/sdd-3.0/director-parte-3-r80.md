# Ruling R80 (27-12-2026): las tres dudas de la 3.9

Leído en `local/parte-3-r` (`f22792f5`) y en el Kotlin de hoy. No he ejecutado nada.

**En corto:** 1, sí, con dos formas más y un criterio. 2, límite con nombre. 3, conforme: queda en la **3.11** y la 3.23 la reutiliza; ni la 3.17 ni la parte 5. Nada de esto frena la unión de la 3.9, que espera a su revisión independiente.

## 1. El redondeo de Android: sí, se mide en la puerta 1

- El tope sigue contando los bytes pedidos, y los 262 MiB no se tocan. Contar el redondeo rechazaría copias buenas (la de 10 etiquetas, calculado).
- Que haya un código `SinMemoria` no basta. Android suele cerrar el proceso antes de que una reserva falle, así que la medida tiene que mirar si la app sigue viva.
- El tope solo vale para copias: se mide **importando**, no solo abriendo y guardando.
- Falta una forma peor que la del autor, y sale de la duda 3. En una copia de la versión 3 o anterior, lo único que frena las etiquetas del historial antes de construir es el tope del árbol.
  - Con etiquetas de una letra, una exportación de 40 MiB contaría unos 204 MB y ocuparía unos 440. Una `.sgbak`, unos 169 y 363.
  - Es cálculo mío, con los mismos 32 bytes por texto que supone el autor.
  - La 2.1.2 la rechaza antes de construir. La 3.0 la construiría y la rechazaría después.
  - Exige una copia hecha a mano y que alguien la importe con su contraseña. No se escribe nada.

**Fila nueva en la §8.2:**

> | Importar una copia de 24 MiB en Android 13 y 16, sin bóveda y con otra de 24 MiB abierta: entradas mínimas, entradas con 10 etiquetas de una letra y, hecha a mano, una versión 3 con el historial lleno de etiquetas de una letra (R80). Se apunta el pico residente del proceso (`VmHWM`), también en la 2.1.2 | Las dos primeras: si la 2.1.2 la importa ahí, la 3.0 también. La tercera: `COPY_DAMAGED`. En las tres, la app sigue viva y la bóveda, intacta | Puerta 1 |

- Si el pico pasa del de la 2.1.2, vuelve a mí en la puerta 1. Como límite obliga desde la puerta 3, igual que la fila de al lado.
- Si la tercera cierra la app, el arreglo ya está decidido: en una versión 3 o anterior, `forma.rs` suma 32 bytes por cada etiqueta del historial a partir de la undécima. No rechaza ninguna copia real, porque esas versiones no escribían historial.
- Si cierran la app las otras dos y la 2.1.2 las importa, vuelve a mí.

**Coste si me equivoco:** que un móvil con poca memoria cierre la app al importar una copia enorme. No se pierde nada, porque se escribe después de comprobar.

## 2. El rechazo nuevo: límite con nombre, no se arregla

- El mecanismo está comprobado: `Cuenta.bytes` solo crece, y el lector construye la lista nueva antes de soltar la vieja (`con_defecto`). Mi cuenta da unas 429 000 claves, del orden de las 440 000 del informe.
- Arreglarlo pide llevar lo contado de cada campo en cada nivel, dentro de un código que hoy nunca cuenta de menos. No compensa por un archivo que ninguna versión escribe y que solo cabe en una exportación JSON.
- El plan promete de más en dos sitios. Textos nuevos:

**§2.2, diferencia 4:**

> 4. La forma de una copia se mide sobre el árbol de Rust: puede aceptar alguna copia que hoy se rechaza por memoria. No rechaza ninguna que haya escrito una versión de la app. Límite con nombre (R80): una exportación JSON hecha a mano, con unas 381 000 entradas mínimas y más de unas 430 000 claves `tags` repetidas, hoy entra y aquí da `COPY_DAMAGED`, porque también se cuenta lo que una clave repetida sustituye. Calculado, no probado.

**Tarea 3.9, cuarta regla, primera frase:**

> - Ninguna copia que haya escrito una versión de la app se rechaza, ni ninguna otra que hoy se acepta, salvo la de la diferencia 4 de la §2.2.

El resto de la regla queda igual. El límite se apunta también en el comentario de `Cuenta.bytes`, en una línea. No hace falta test.

**Coste si me equivoco:** una copia hecha a mano que hoy entra dejaría de entrar. Se vería con un texto y sin tocar nada.

## 3. RT-25 en la versión 3 o anterior: conforme

- Es lo que hace hoy la app: `readAsImported` pasa los datos a la versión 4 y los ajusta, y `checkCopyEntries` suma las etiquetas después.
- Lo hace `importar`, en la **3.11**. La 3.13 solo la usa desde `VaultStore`, y «Comprobar una copia» (**3.23**) llama a la misma función. La parte 5 es para «Importar de otra app».

**Tarea 3.11, primera regla, segunda frase (sustituye a la de ahora):**

> `importar` va así: `comprobar_forma`, `leer_datos`, la etiqueta de la bóveda si le falta, `ajustar` si no era de la versión 4 y, sobre lo ya ajustado, `checkCopyData` entera: estructura, tamaño y entradas (otra vez las etiquetas sobrantes de RT-25, las identidades, los ids, los campos y los adjuntos). La etiqueta nueva, después (R80). Las etiquetas se vuelven a sumar siempre, también en una versión 4: en una 3, `comprobar_forma` no cuenta las del historial.

**Tarea 3.11, paso 1, un test más:**

> `importar_una_v3_suma_las_etiquetas_despues_de_ajustar`: 100 entradas con 50 etiquetas y 40 versiones de 13 pasan (quedan 20 versiones y 10 000 sobrantes justas); con una etiqueta más en una sola entrada, `COPIA_CON_MALA_FORMA` con `detalle` 0 y la sesión abierta intacta. Las dos, contra `readAsImported` y `checkCopyData` del oráculo.

**Coste si me equivoco:** ninguno en lo guardado; el test lo fija.

## 4. De paso

- **La profundidad:** conforme con que `comprobar_forma` la mire ella y vaya antes de `leer_datos`. El plan dice lo contrario en dos sitios.
  - En la 3.9: «la profundidad la mira `comprobar_forma`, que va antes de `leer_datos`, y da `Danado`».
  - En la 3.8: quitar «y antes de `comprobar_forma`».
- **Un verde falso en local:** `:app:testDebugUnitTest` no se repite si solo cambia la `.so` de los tests. Es cierto: `gradle/nucleo.gradle.kts` declara la dependencia, pero no la entrada. No he visto caché de compilación en `build-apk.yml` ni en `gradle.properties`, así que en la CI no debería pasar. Se arregla ya, en un *commit* propio, dentro de `tasks.withType<Test>().configureEach`:

```kotlin
inputs.files(cargoHost).withPropertyName("nucleoHostSo").withPathSensitivity(PathSensitivity.NONE)
```

  Se comprueba así: con un cambio solo en Rust, la tarea se repite; sin cambios, sale `UP-TO-DATE`. Hasta entonces, `--rerun`.
- **`ZONA`:** 70 656 no llega a 70 998, así que sigue en 104 KiB y se fija en la 3.12. La CI #217, conforme.

## Quién

| Qué | Quién |
|---|---|
| Textos del plan (§2.2, §8.2, 3.8, 3.9 y 3.11) | La coordinadora |
| La línea de `Cuenta.bytes` y la entrada de Gradle | Quien ha llevado la 3.9, junto a los arreglos de su revisión |
| `importar` y su test | Quien lleve la 3.11 |
| La medida de importar | Quien lleve la 3.13, antes de la puerta 1 |

## Revisiones

- **Revisión experto-seguridad-cripto:** el tope se comprueba antes de construir (`forma.rs`, `comprobar_forma`). Lo que no acota, el redondeo, queda dicho, con medida y con el arreglo elegido. Todo exige una copia hecha a mano y su contraseña.
- **Revisión Ingeniero Móvil Senior:** la medida se hace en ART, importando y con otra bóveda abierta, y mira que el proceso siga vivo. Un móvil de verdad sigue sin medirse.
- **Revisión Doctor Rust PhD:** contar de más es la cota segura, y no se complica por un archivo que nadie escribe. Falta la revisión independiente del código.
- **Textos para el Abogado Digital (revisión final):** ninguno nuevo; `COPY_DAMAGED` ya existe.

### Para `progress.md`

- **Ruling R80 (27-12-2026):** las tres dudas de la 3.9. **(1)** El tope de 262 MiB cuenta lo pedido, no lo que Android redondea; se mide en la puerta 1 **importando** 24 MiB en Android 13 y 16, sin bóveda y con otra abierta, con entradas mínimas, con 10 etiquetas y con una versión 3 hecha a mano con el historial lleno de etiquetas de una letra (calculado, unos 440 MB ocupados); la app sigue viva y, si el pico pasa del de la 2.1.2, vuelve al director. Si la tercera la cierra, 32 bytes más por etiqueta del historial desde la undécima. **(2)** Límite con nombre: la exportación JSON hecha a mano con unas 381 000 entradas mínimas y más de unas 430 000 claves `tags` repetidas; se corrigen la diferencia 4 de la §2.2 y la regla de la 3.9. **(3)** Conforme: en una versión 3 o anterior, las etiquetas se vuelven a sumar después de ajustar, en `importar` (**3.11**, con su test), y la 3.23 usa la misma función; ni la 3.17 ni la parte 5. Además: `comprobar_forma` mira ella la profundidad y va antes de `leer_datos`; la `.so` de los tests pasa a ser entrada de las tareas de test en Gradle; `ZONA` sigue en 104 KiB hasta la 3.12.
