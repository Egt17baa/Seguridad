# Tarea 0b.9: lo que se escribe, en la memoria de la JVM (B6)

Hecho el guion `scripts/emulador/campo-memoria.sh` y su buscador en `emulador.py`. **B6 está sin medir:** la tabla la da la CI. Aquí no hay emulador.

## Qué mide

Tres veces, y cada campo y cada manera de escribir en un proceso nuevo de la app: se escriben 24 letras y cifras al azar y se buscan en cuatro volcados del *heap*. Dos con el campo escrito (antes y después de recolectar la basura) y otros dos con el campo ya vacío.

| Campo | Cómo se escribe | Es puerta |
|---|---|---|
| «Propio» | Letra a letra | **Sí, B6:** ningún trozo de 8 o más caracteres seguidos en ninguno de los cuatro |
| «De hoy» | Letra a letra | **Es el control:** escrito, tiene que salir entero. Si no, el guion acaba en rojo |
| «Propio» | En composición, pegado, con «Ver» y con Gboard | No, se apunta. Con «Ver» hay un volcado más, a medio escribir (paso 6 bis) |

- **La basura** (R15-4): antes de cada volcado sin recolección, la app crea y suelta otra cadena. Si no se encuentra todas las veces, no es rojo: el guion dice que B6 vale solo para lo que sigue referenciado.
- **La app no recibe el patrón por ninguna otra vía.** Va en las órdenes al teclado de prueba, que es otro proceso; también para pegar, porque ahora es el teclado quien lo pone en el portapapeles.
- **El guion no pide el resumen de los campos mientras hay un patrón escrito**, porque el del campo de hoy lo copiaría. Que el propio tiene las 24 unidades se pregunta por su nodo, que solo da puntos.
- **Un volcado cortado no vale.** Diría «nada» de lo que le falta. Se recorren sus registros hasta el último, que tiene que ser el final que escribe Android.

## Pruebas

| Qué | Resultado |
|---|---|
| `emulador.py autoprueba`, con volcados inventados | Bien. Entero, a trozos y dos veces, en Latin-1 y en UTF-16 en los dos órdenes; cinco volcados cortados o falsos, rechazados. **En rojo antes** de escribir el buscador |
| `pruebaCampo` y `WorkflowHardeningTest` | 60 y 15 tests, 0 fallos. Compilados y ejecutados directamente con el compilador de Kotlin, porque la cola de Gradle no avanzaba; la pasada con Gradle está pedida |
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
- La tabla entera, que va luego a `0bis-medidas.md` y a la §2 del plan (paso 6, **pendiente**).

## Lo que esta medida no dice

Ni la memoria nativa, ni la pila, ni los procesos del teclado y del sistema. Con «Ver», las copias que Android hace para pintar son nativas (H-5) y **no salen aquí**: que no aparezca nada no quiere decir que no estén.

## Desvíos del plan

- El patrón para Gboard tiene solo letras: las cifras obligarían a cambiar de teclado a mitad.
- «Basura» se pide también con una orden, además del botón, para no tener que buscarlo en la pantalla.
- La velocidad no es de esta tarea en el plan: «Medir» es de la 0b.8 (B10).

## Dudas

- El campo de hoy ya vacío se apunta en la tabla, pero si ese volcado falla el guion acaba en rojo. Lo he dejado así porque va en la misma pasada que el control.

## Revisión experto-seguridad-cripto

- El patrón es nuevo en cada medida, sale de `secrets` y no se imprime (`emulador.py:485`). Si una tecla de Gboard no se ve, el motivo no dice cuál (`campo-memoria.sh:123`).
- Los volcados se borran del emulador y del *runner* en cuanto se buscan, también si algo falla (`campo-memoria.sh:27` y `:67`). No van a ningún artefacto.
- Ningún secreto real: todo lo escrito es inventado, y la app de prueba no se publica.
- B6 no permite decir «no deja la contraseña en la memoria» (R-8 del Abogado): el guion escribe al lado lo que no ve (`campo-memoria.sh:182`).

## Revisión Ingeniero Móvil Senior

- El proceso viejo se cierra por su número, no con `force-stop`, que acabaría también con el teclado de prueba y haría que Android eligiera otro (`campo-memoria.sh:41`).
- El teclado pone el texto en el portapapeles con la misma función que usa la pantalla (`OrdenesDePrueba.kt:72`, `TecladoDePrueba.kt:92`).
- Un proceso que cambia durante el volcado es fallo, no un resultado.

## Revisión Doctor Rust PhD

No toca `nucleo/` ni el puente: ni `unsafe`, ni función nueva, ni dependencia.

## Textos para el Abogado Digital (revisión final)

Ningún texto de la app publicada. En `build-apk.yml`, el nombre del paso es «What is typed, in the memory of the JVM (B6)». El resultado del guion sale en el resumen de la ejecución, que es público: dice «en el campo propio» y «letra a letra», y qué no mide.
