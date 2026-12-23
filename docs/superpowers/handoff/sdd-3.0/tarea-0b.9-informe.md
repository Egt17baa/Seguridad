# Tarea 0b.9: lo que se escribe, en la memoria de la JVM (B6)

Hecho el guion `scripts/emulador/campo-memoria.sh` y su buscador en `emulador.py`. **Las primeras cifras de B6 son de la #194** y están en `0bis-medidas.md`, sin veredicto: se midieron antes de la ronda de abajo. Aquí no hay emulador.

## Qué mide

Tres veces, y cada campo y cada manera de escribir en un proceso nuevo de la app: se escriben 24 letras y cifras al azar y se buscan en cuatro volcados del *heap*. Dos con el campo escrito (antes y después de recolectar la basura) y otros dos con el campo ya vacío.

| Campo | Cómo se escribe | Es puerta |
|---|---|---|
| «Propio» | Letra a letra | **Sí, B6:** ningún trozo de 8 o más caracteres seguidos en ninguno de los cuatro |
| «De hoy» | Letra a letra | **Es el control:** escrito, tiene que salir entero. Si no, el guion acaba en rojo |
| «Propio» | En composición, pegado, con «Ver» y con Gboard | No, se apunta. Con «Ver» hay un volcado más, a medio escribir (paso 6 bis) |

- **La basura** (R15-4): la app crea y suelta otra cadena antes de la primera letra, y otra antes de cada volcado sin recolección que no sea el primero (U-1, abajo). Si no se encuentra todas las veces, no es rojo: el guion dice que B6 vale solo para lo que sigue referenciado.
- **La app no recibe el patrón por ninguna otra vía.** Va en las órdenes al teclado de prueba, que es otro proceso; también para pegar, porque ahora es el teclado quien lo pone en el portapapeles.
- **El guion no pide el resumen de los campos antes de los volcados**, porque el del campo de hoy copiaría lo escrito. Que el propio tiene las 24 unidades se pregunta por su nodo, que solo da puntos; que son las del patrón, por el resumen, ya hechos los volcados (U-5, abajo).
- **Un volcado cortado no vale.** Diría «nada» de lo que le falta. Se recorren sus registros hasta el último, que tiene que ser el final que escribe Android.

## Pruebas

| Qué | Resultado |
|---|---|
| `emulador.py autoprueba`, con volcados inventados | Bien. Entero, a trozos y dos veces, en Latin-1 y en UTF-16 en los dos órdenes; cinco volcados cortados o falsos, rechazados. **En rojo antes** de escribir el buscador |
| `pruebaCampo` y `WorkflowHardeningTest` | 60 y 15 tests con Gradle, 0 fallos |
| El guion con el `adb` falso, sin fallos (una vuelta) | Salida 0, con los 25 volcados |
| Con un trozo largo en «Propio», escrito o ya vaciado; sin el patrón en «De hoy»; con el volcado cortado; si la app se cierra; si el proceso viejo no acaba | Salida 1, con su medida |
| Con trozos de 7, y sin la basura | Salida 0. En el segundo, con el aviso de que B6 vale solo para lo referenciado |
| `campo-gboard.sh`, tras mover sus funciones de Gboard a `campo.sh` | Salida 0 |

El `adb` falso no es Android: solo dice que el guion juzga bien. Los tests de `WorkflowHardeningTest` llevan copias alteradas que tienen que fallar, pero se escribieron después del guion. Las dos órdenes nuevas de la app de prueba no tienen test propio: las prueba la CI.

**La app publicada no cambia:** `git diff --stat 2ad224a0 -- app/src/main nucleo gradle app/build.gradle.kts` sale vacío.

## Leído en Android 16, sin ejecutar

- El volcado escribe las cadenas en Latin-1 si caben y los `char` con el byte alto primero, y su último registro es el `0x2C` (`hprof.cc`, `DumpHeapInstanceObject` y `ProcessBody`).
- Con `-g` se recolecta dos veces antes de volcar (`ActivityThread.handleDumpHeap`).
- `am dumpheap` espera a que acabe (`ActivityManagerShellCommand.runDumpHeap`).

## Lo que solo puede decir la CI

- Si `am dumpheap` funciona con esta app en esta imagen, y cuánto tarda. El paso tiene 45 minutos, y el trabajo sube de 180 a 230 para que quepan todos los topes.
- B6, su control y el de la basura.
- La tabla entera con los cambios de la ronda, que va luego a `0bis-medidas.md` y a la §2 del plan (paso 6, **pendiente**).

## Ronda de la revisión (`tarea-0b.9-revision.md`)

| Hallazgo | Qué se ha hecho |
|---|---|
| **U-1** | «Basura» se pide antes de la primera letra, y el primer volcado sin recolectar busca esa. El guion da su cuenta aparte |
| **U-2** | «No lo dice esta medida» nombra las letras sueltas. Una columna nueva dice cuántas salen seguidas y en su orden, sin ser puerta. Un trozo de 4 a 7 en «Propio» sale como aviso, «MIRAR ANTES DEL VEREDICTO», si es más largo que por azar (V-1, abajo) |
| **U-4** | Se cuentan las sesiones de autorrelleno nuevas, por su `id=`, en un proceso nuevo y tocando el campo. «Propio» tiene que dar 0. El control es un `EditText` normal en una pantalla propia de la app de prueba, `ControlActivity`: si no da 1 o más, el guion dice que no prueba nada |
| **U-5** | Tras los volcados de «escrito», se comprueba que «Propio» tiene el patrón exacto. En «letra a letra» es puerta; en lo demás, esa fila se apunta como «sin medir» |
| **U-6** | `vuelca_memoria`. Lo de R8, abajo |

**Qué se puede afirmar si B6 sale bien:** «en el montón de Java de la app, tras escribir letra a letra con el teclado de prueba, no hay ningún trozo seguido de 8 o más caracteres». Nada más.

- **R8 no quita la cadena de «Basura».** La variante `pruebaCampo` parte de `debug` (`app/build.gradle.kts`, `initWith`), que no activa la reducción, y tampoco la activa ella. Es lo que dice la configuración; que la cadena aparece lo dice la CI.
- **El buscador de letras sueltas cuenta también `char[]` de una letra**, y dos copias seguidas de la misma como una. Por eso el patrón ya no repite letra seguida.

**El repaso (`tarea-0b.9-repaso.md`):**
- **V-1:** en cada volcado se busca también un patrón al azar que nadie escribe, y su trozo máximo sale en la columna «Por azar». El aviso solo salta si el de «Propio» supera al más largo de todos los volcados. Comparado volcado a volcado, un 4 contra un 3 por puro azar lo haría saltar casi siempre.
- **V-2:** el 0 de «Propio» en el autorrelleno solo vale con el control en 1 o más, las tres veces. Lo lee quien dé el veredicto.
- **V-3:** la cabecera de `campo-memoria.sh`, corregida.

**T-4 de la 0b.8, cerrado:** el guion exige `hecho` a las seis órdenes tardías.

**Pruebas de la ronda.** Los casos de la autoprueba (letras sueltas, sesiones y patrón sin repetir) se vieron en rojo antes. Con el `adb` falso, una vuelta de cada:

| Caso | Resultado |
|---|---|
| Sin fallos: memoria, pantalla y Gboard | Salida 0; la basura de antes de la primera letra, 6 de 6 |
| El recolector pasa mientras se escribe | Salida 0 y aviso: 3 de 6, «no prueba nada» |
| Una tecla equivocada que deja 24 unidades | Salida 1, «no es el patrón» |
| Un trozo de 7 en «Propio» | Salida 0 y los avisos |
| Un montón con 600 000 letras y cifras al azar | Ningún aviso; antes del cambio de V-1, 17 |
| «Propio» abre una sesión de autorrelleno | Salida 1 |
| El control no abre ninguna | Salida 0 y «no prueba nada» |
| La pantalla del control no se abre | Salida 0 y «sin medir» |
| Una orden tardía da `rechazado` | Salida 1 (con el guion anterior, 0) |
| B6 roto, y un proceso viejo que no acaba | Salida 1 |

Con Gradle, `:app:testPruebaCampoUnitTest`: el paquete `pruebacampo`, `WorkflowHardeningTest`, `AppNameTest` y `SourceTextsTest`, 114 tests y 0 fallos. El test del control se vio en rojo sin `ControlActivity.kt`.

**Las guardas de esta ronda están en `WorkflowHardeningTest`.** Hay también una regla para todos los trabajos: cada `steps.X.` tiene que tener su paso con `id: X`, y antes si es una condición. Sin `id: listo` sale en rojo.

**La pasada de Android 9 (0b.10, paso 1)** está preparada: `arrancar.sh google28` y el cambio de `build-apk.yml`, sin aplicar. Al prepararla salió que **Android 9 no trae `getconf`** en la lista de sus órdenes, y `esperar.sh` habría gastado ahí el único intento. Ahora, si `getconf` no responde, lee el tamaño de página en `/proc/self/smaps` y lo exige igual (probado con un `adb` falso, en rojo antes).

## Un volcado fallido no es una pantalla sin la app (R33-3)

La #197 decía «0 nodos de la app» sin distinguir los dos casos. `uiautomator dump` puede volver sin error y sin archivo: si la pantalla no pasa un segundo sin eventos en 10 s, o si no hay ventana activa (`DumpCommand.java`, igual en Android 9 y en 16). El guion tiraba el mensaje, y un volcado cortado pasaba por leído.

- `pantalla` solo da por leída una pantalla entera. Si no, `$sin_pantalla` dice por qué, con palabras fijas; de una excepción solo sale su nombre, y nunca un texto de la pantalla.
- `sitio_de`, `ve_gboard`, `abre_menu` y dos medidas de `campo-pantalla.sh` separan «no se ha podido leer» de «no se ve». La línea «Lecturas» cuenta las que no se pudieron leer.

**Pruebas:** siete respuestas inventadas de `uiautomator`. Antes, un volcado cortado pasaba por leído y los otros cuatro fallos no decían nada; ahora los cinco dan su motivo.

**La causa de la #197 no se ha buscado:** el dueño ha pedido subir el Android mínimo, y Android 9 queda fuera.

## Lo que esta medida no dice

Ni las letras sueltas, que el teclado entrega una a una (solo se apuntan), ni la memoria nativa, ni la pila, ni los procesos del teclado y del sistema. Con «Ver», las copias que Android hace para pintar son nativas (H-5) y **no salen aquí**: que no aparezca nada no quiere decir que no estén.

## Desvíos del plan

- El patrón para Gboard tiene solo letras: las cifras obligarían a cambiar de teclado a mitad.
- «Basura» se pide también con una orden, además del botón, para no tener que buscarlo en la pantalla.
- La velocidad no es de esta tarea en el plan: «Medir» es de la 0b.8 (B10).

## Dudas

- El campo de hoy ya vacío se apunta en la tabla, pero si ese volcado falla el guion acaba en rojo. Lo he dejado así porque va en la misma pasada que el control.

## Revisión experto-seguridad-cripto

- El patrón es nuevo en cada medida, sale de `secrets` y no se imprime (`emulador.py`, `al_azar`). Si una tecla de Gboard no se ve, el motivo no dice cuál (`campo-memoria.sh:125`).
- Los volcados se borran del emulador y del *runner* en cuanto se buscan, también si algo falla (`campo-memoria.sh:28` y `:56`). No van a ningún artefacto.
- El resumen que compara el patrón se pide después de los volcados, y el del propio es una huella hecha en Rust (`campo-memoria.sh:156`).
- Ningún secreto real: todo lo escrito es inventado, y la app de prueba no se publica.
- B6 no permite decir «no deja la contraseña en la memoria» (R-8 del Abogado): el guion escribe al lado lo que no ve (`campo-memoria.sh:196`).

## Revisión Ingeniero Móvil Senior

- El proceso viejo se cierra por su número, no con `force-stop`, que acabaría también con el teclado de prueba y haría que Android eligiera otro (`campo.sh:288`).
- El teclado pone el texto en el portapapeles con la misma función que usa la pantalla (`OrdenesDePrueba.kt:72`, `TecladoDePrueba.kt:92`).
- El historial del autorrelleno se lee por pantalla y por sesiones nuevas, y no se guarda en ningún archivo (`campo-pantalla.sh`, `nuevas_sesiones`; `emulador.py`, `sesiones`). El control se quita solo al volver a la otra pantalla (`noHistory`). Los cierres de esta medida son seis más por pasada: con los demás siguen por debajo de los 16 que guarda Android, y `sigue_viva` mira antes de cada uno.
- Un proceso que cambia durante el volcado es fallo, no un resultado.

## Revisión Doctor Rust PhD

No toca `nucleo/` ni el puente: ni `unsafe`, ni función nueva, ni dependencia.

## Textos para el Abogado Digital (revisión final)

Ningún texto de la app publicada. En `build-apk.yml`, el nombre del paso es «What is typed, in the memory of the JVM (B6)». El resultado del guion sale en el resumen de la ejecución, que es público: dice «en el campo propio» y «letra a letra», y qué no mide.
