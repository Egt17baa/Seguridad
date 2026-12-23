# Tarea 0b.8: accesibilidad, diálogo, foco, giro y «Medir» (B8, B9 y B10)

Hecho el guion `scripts/emulador/campo-pantalla.sh` y lo que necesita de la app de prueba. Las medidas las da la CI a mano y se apuntan en `0bis-medidas.md`. **B8, B9 y B10 siguen sin cerrar**: la #190 salió en rojo por errores del guion, ya arreglados, y hay que repetirla.

## Qué mide

| Criterio | Tres veces cada uno | Su control |
|---|---|---|
| B8, el nodo | Oculto y con «Ver»: contraseña, enfocable, con su nombre, 10 puntos con `Clavero-93` y 2 con «x😀» (R19-1). La vista dice además sus acciones: pegar y poner, nunca copiar ni cortar | «Buscar» lleva el texto |
| B8, los eventos | En el diálogo, con `uiautomator events` escuchando: llega alguno, ninguno lleva algo que no sean puntos, y el último dice 9 tras borrar uno | «De Android», un `EditText` al lado, sí manda el texto |
| B8, TalkBack | Una sola sesión con TalkBack encendido. Llegar con Tabulador, escribir, borrar tres; sigue conectado y con el mismo proceso | Android dice que está conectado, antes y después |
| B9 | Escribir en el diálogo; volver al campo tras perder el foco de cuatro maneras (H-2); girar con «cd» en composición y seguir (H-1); «Siguiente» y Tabulador entre campos; el teclado no tapa ningún campo propio | Cada interrupción se comprueba antes de medir (la ventana con el foco, la orientación) |
| B10 | «Medir» con la accesibilidad apagada, p99 ≤ 16 ms; siete órdenes y teclas con los campos soltados; cerrar la pantalla y abrirla; ningún cierre ni ANR | Android tiene que tener apuntado el cierre que pide el propio guion |

Se apuntan, sin ser puerta: si se escribe al volver sin tocar el campo; cuántos tabuladores hacen falta; los fotogramas de 60 cambios con 4 095 unidades, oculto, con «Ver» y en «De hoy»; los eventos de texto y de selección; y las líneas de `dumpsys autofill`.

`campo-contrato.sh` y `campo-gboard.sh` miran también, al acabar, que Android no tenga apuntado ningún cierre.

## Pruebas

Sobre la ronda, con todo dentro:

| Qué | Tests | Fallos |
|---|---|---|
| App (`testDebugUnitTest`) | 3 146 | 0 |
| `pruebaAbort` | 15 | 0 |
| `pruebaCampo` | 59 | 0 |
| `jvm-check` | 3 010 | 0 |

También bien: `assembleDebug`, `assemblePruebaCampo`, los dos `lint`, las comprobaciones de licencias y *assets*, `check-cabeceras.sh` y la autoprueba de `emulador.py`.

**Rojo antes:** la autoprueba de `emulador.py` (sin `describe`), los tests `elVaivenEscribeYBorra`, `laMedidaVaEnMicrosegundos` y `losControlesSonLosDeLaApp`, y en la ronda `trasVaciarLoQueVeniaDeCaminoNoVuelve`. Los de `WorkflowHardeningTest` llevan sus copias alteradas, que tienen que fallar, pero no se vieron en rojo antes de escribir el guion.

**El guion, con el `adb` falso** (no es Android: solo dice que el guion juzga bien): sin fallos, salida 0 con las tres vueltas. Con cada uno de estos doce fallos, salida 1 y el nombre de su medida: una letra en un evento; ningún evento; el control de los eventos mudo; copiar entre las acciones; una letra en el nodo; el campo sordo tras la persiana; la composición perdida al girar; p99 de 20 ms; un cierre apuntado; ningún registro de cierres; el teclado encima; TalkBack que no se conecta. Los doce se pasaron con una vuelta en vez de tres. Los guiones del contrato y de Gboard, tras mover funciones a `campo.sh` y `comun.sh`, también salen bien.

**La app publicada no cambia:** `git diff --stat 2ad224a0 -- app/src/main nucleo gradle app/build.gradle.kts` sale vacío. Todo el código nuevo está en `app/src/pruebaCampo`, que `comprobar-dex.sh` busca en el APK.

## Lo que solo puede decir la CI

- Todo B8, B9 y B10, con el guion corregido.
- Que las rondas no rompen B1 a B5: cambian `TurnoDelTeclado` y lo común de los guiones.
- Si algún evento de la app dice un nombre que no está en la lista de `emulador.py` (`FIJOS`): saldría en rojo, con la clase del evento y sin su texto.
- Si `uiautomator events` recibe eventos de una ventana marcada como sensible. Si no llegan, el control lo dice y la medida no vale.
- Si con el permiso concedido antes, TalkBack ya no saca su pantalla encima.
- Cuánto tarda. El paso tiene 50 minutos y el trabajo sube de 120 a 180; no está medido.

## La medida de R22-1

`campo-gboard.sh` mantiene pulsada 3 s la tecla de borrar de Gboard con 60 letras, en «De hoy» y en «Propio», y apunta cuántas quedan. No pone el trabajo en rojo. Los pendientes de la parte 4 están en el plan general.

## La ronda de la revisión de la 0b.6 y la 0b.7 (en su commit)

| Hallazgo | Qué se ha hecho |
|---|---|
| R-1 | «Vaciar» retira todas las conexiones, borra y después pide otra (`vaciaSinTeclado`, `TurnoDelTeclado.kt`). Vale también para el texto que pone la accesibilidad. Rojo antes, con la orden tardía y con la conexión nueva escribiendo antes de cerrarse la vieja |
| R-2 | Los guiones cuentan los campos recuperados en «Lecturas:». Si «Propio» solo vuelve al tocar otro campo, es un fallo, y ningún criterio dice «bien». La segunda mirada de B7 cuenta como lectura tardía |
| R-3 | En B4, la orden tiene que llegar («hecho» o «rechazado»), «Ver» tiene que quedar puesto, y al final una letra por la misma vía tiene que entrar |
| R-4 | El KDoc dice el precio de la regla. Ya no se guarda una lista de conexiones, solo cuántas quedan, así que no crece. La regla no cambia. La fila 18 cuenta en la pasada de Android 9 |
| R-5 | `0bis-medidas.md`, pasado a la #188 (va en el commit de la 0b.8) |
| R-7 | Las respuestas de la app pasan por una lista cerrada de frases y cifras, y el guion la prueba antes de empezar: «casa secreta» no pasa |
| R-8 | Los fallos de Gboard se llaman «B5, …», y B5 se resume siempre |
| Lista para la 0b.8 | «Vaciar» del menú con «cd» en composición y escribir después: solo queda lo nuevo |
| Plan, parte 4 | R-1 y R-4 como puertas, I-1 y la fila 18 en un móvil |

En la pasada de Android 9, «ningún cierre» saldrá como sin medir: Android lo apunta desde la versión 11.

Con el `adb` falso, y una vuelta en vez de tres: los tres guiones salen bien; un campo sordo en la fila 18 sale ahora como fallo de «Propio»; si lo que se componía vuelve tras «Vaciar», falla B9; si «Propio» copia, falla B4.

## El rojo de `campo-pantalla.sh` en la CI #190 (en su commit)

Los cuatro fallos son del guion. El código del campo no cambia por ellos.

| Fallo (3 de 3 veces) | Causa | Arreglo |
|---|---|---|
| 1. Tras quitarle el foco, «Propio» no se ve (0 nodos) | La escucha de `uiautomator events` no se cerraba y duraba sus 60 s. Mientras tanto no se puede leer la pantalla. El `pkill` buscaba su clase, y ese proceso se cambia el nombre a «uiautomator» | `calla_eventos` (`comun.sh`) la busca por su nombre, y el guion exige después que la accesibilidad esté apagada |
| 2. «Propio» no recibía lo que se escribe hasta tocar otro campo | Consecuencia del 1: `enfoca` lo contaba aunque no hubiera llegado a tocar el campo | Solo cuenta si llegó a tocarse, y entonces sigue siendo fallo (`campo.sh`, `enfoca`) |
| 3. «De hoy» tiene 2 y no 1 | El guion escribía una letra tras cada Tabulador. El primero lleva a «Ver», que está dentro de «De hoy», y Compose da las teclas también a los padres de lo que tiene el foco | La letra va solo cuando el foco ya está en un campo propio, y tiene que ser «Propio 2» |
| 4. Con TalkBack, el texto en «Propio 2» | Si lo último usado fue una tecla, Android da el foco al primer campo al abrir la pantalla. El guion pulsaba Tabulador sin mirarlo, se iba de «Propio» y paraba en «Propio 2», sin comprobar cuál era | Se pregunta quién tiene el foco antes de cada Tabulador. Se escribe en «Propio» y luego en «Propio 2», y en cada uno solo puede haber lo suyo |

La app de prueba responde a una orden más, `foco`: cuál de los campos propios lo tiene.

**Qué se ha deducido, qué se ha ejecutado y qué lo decide en la próxima CI:**

| | Deducido | Ejecutado | La CI lo confirma si sale… | …y lo desmiente si sale |
|---|---|---|---|---|
| 1 | Del código de AOSP (Android 16): `Launcher.java`, `setArgV0`. En el registro, el volcado no da ni un nodo de la app | Nada en un Android | Ninguna línea «la escucha no se cierra» ni «0 nodos de la app» | «B8, los eventos: sin medir: la escucha no se cierra…», o «no se ve entre los 6 campos de texto» |
| 2 | Del código del guion y de las horas: sale 23 s después del 1, cuando vence la escucha, y una vez por vuelta. El registro no apunta cada intento | Nada en un Android | «Campos que han hecho falta recuperar: 0» en «Lecturas:» | «Propio: no recibía lo que se escribe hasta tocar otro campo». **Entonces es del campo** y vuelve al director |
| 3 | De `FocusOwnerImpl.dispatchKeyEvent` (Compose 1.12.1) | La pantalla real de la app de prueba, con Robolectric (véase abajo): con el foco en «Ver», la letra va a «De hoy», que se queda con 2; «Propio 2» recibe la suya | «Tabuladores de «De hoy» a «Propio 2»: 2 (3)», y ningún fallo «B9, de campo en campo» | Ese fallo, con el número de cada campo |
| 4 | De `ViewRootImpl.performTraversals` (Android 16) | Lo mismo: sin modo táctil, «Propio» tiene el foco al abrir y el tercer Tabulador llega a «Propio 2». Con modo táctil, nadie lo tiene y el primer Tabulador llega a «Propio». Sin TalkBack | «Con TalkBack, tabuladores hasta «Propio» al abrir la pantalla: 0 (3)» | Un número que no sea 0, o un fallo «llegar a «Propio»» o «escribir» |

**La ejecución de 3 y 4** se hizo en una copia fuera del repositorio, con Robolectric 4.18.1 y Android 16: corren de verdad `ViewRootImpl`, Compose y `CampoSecretoView`, pero no hay teclado ni TalkBack. Robolectric no entra en el proyecto. En cada paso, la letra fue al campo que tenía el foco, salvo con «Ver», que es de Compose y del campo de hoy.

Con el `adb` falso puesto a hacer lo de 1, 3 y 4, el guion anterior da los mismos mensajes que la CI, y el nuevo sale bien. Eso dice que la explicación cuadra, no que Android lo haga.

## La ronda de `tarea-0b.8-revision.md` (en su commit)

| Hallazgo | Qué se ha hecho | Rojo antes |
|---|---|---|
| S-1 | Una escucha por campo (`oye`). En la del propio, cualquier evento de la app, de la clase que sea, solo puede decir puntos o un nombre fijo; un cambio de texto sin la marca de contraseña, o un evento que no se entiende, también es fallo | La función anterior no veía ninguno de los dos casos de la revisión, que ahora están en la autoprueba |
| S-2 | Cada orden con el campo ya soltado tiene que llegar: «hecho» o «rechazado». `llega` pasa a `campo.sh` | Con el `adb` falso sin conexión tras soltar, el guion anterior daba B10 bien |
| S-3 | `TurnoDelTeclado` conoce el lote y lo olvida siempre que se va una conexión, también con `retiraTodos` | `retirarlasTodasCierraTambienElLote`, con el código anterior: el teclado no oía nada, y tenía que oír dos avisos |
| S-4 | Se guarda una conexión, se compone, se vacía y se manda una tecla por la vieja: el campo sigue vacío. Antes, el control: sin vaciar, esa tecla sí escribe | Con el `adb` falso dejando pasar la orden tardía, el guion anterior daba B9 bien |
| S-5, S-6 y el bloqueo con la ventana sin foco | A «Pendientes para la parte 4» del plan general | |
| S-7 | Un campo propio que ya tenía el foco y ha habido que tocar otra vez se cuenta aparte, en «Lecturas:» | |
| S-8 | `cuenta_cierres` pasa a `emulador.py`, con un registro de ejemplo en el formato de `ApplicationExitInfo.dump` | |

## El segundo repaso, `tarea-0b.8-repaso.md` (en su commit)

| Hallazgo | Qué se ha hecho | Rojo antes |
|---|---|---|
| T-1 | `enfoca` no toca otro campo hasta haber probado este. Un campo sordo es fallo también si la pantalla no se puede leer la primera vez | Sí: «da por bueno un campo sordo (1 lecturas de la pantalla fallidas)» |
| T-2 | `mira_cierres`: si el contador no responde, cuenta 0 y 0, que es fallo | Sí: «da por bueno lo que no se ha podido contar» |
| T-3 | Cada campo propio revivido sale en lo que se apunta, con la medida en que pasó | |
| T-4 | **Abierto.** El registro de la #192 no dice qué respondió cada orden tardía: el guion solo comprobaba que fuera `hecho` o `rechazado`. Ahora apunta la respuesta de cada una, y con la próxima CI se decide si se exige solo `hecho` | |

Los casos de T-1 y T-2 están en `autoprueba_de_lo_comun` (`campo.sh`). Corre antes de instalar la app en los guiones del campo, y usa las funciones reales con una pantalla y un Android inventados.

**La #192 no lleva esto, así que no confirma la causa 2 aunque salga verde.** La decide la siguiente.

## Desvíos del plan

1. **El control de los eventos es «De Android», no «Buscar».** Los campos de Compose no mandan eventos si solo escucha `uiautomator`. Está en el diálogo, no guarda su texto y pide al teclado que no aprenda. El plan queda corregido.
2. **`dumpsys autofill` se apunta y no es puerta.** El plan pedía que no nombrara ningún campo. Si no hay ningún servicio puesto, no nombrarlos no prueba nada; el guion dice si lo hay.
3. **La pintura se mide con 4 095 unidades y no con 4 096**, para que quepa la letra que se escribe y se borra.
4. «Medir» se juzga en microsegundos redondeados hacia arriba, con la misma función que el botón.
5. El orden del trabajo es contrato, pantalla, Gboard y sonda. La sonda enciende después TalkBack con el permiso ya concedido, así que su respuesta puede cambiar respecto a la #185.

## Dudas

- **El evento de selección.** El campo no manda `TYPE_VIEW_TEXT_SELECTION_CHANGED`. El guion cuenta los eventos, pero no oye lo que dice TalkBack: si se echa en falta, solo lo sabe quien lo escuche en un móvil.
- **`dumpsys autofill` nombra la app 20 veces en la #190**, con un servicio puesto. El guion no dice qué campo nombran, así que no prueba ni una cosa ni la otra. El campo propio se excluye en la vista (`CampoSecretoView.kt:85`).
- **«No frena».** Los fotogramas son de un emulador sin tarjeta gráfica: valen para comparar un campo con otro, no como cifras de un móvil.

## Revisión experto-seguridad-cripto

- El guion nunca imprime un texto de la pantalla: `emulador.py` solo da cuentas y palabras fijas (`emulador.py:217` y `:226`), y lo que responde la app pasa por el filtro de `campo.sh`.
- El archivo de los eventos lleva el texto inventado de «De Android». Se queda en la carpeta de trabajo, se borra al contar y también del emulador (`campo-pantalla.sh:90` y siguientes).
- La orden `nodo` devuelve atributos y un número; un texto con algo que no sean puntos sale como «otro texto» (`PruebaCampoActivity.kt:148`).
- R-1 era lo único con efecto sobre un secreto: cerrado en el prototipo (`TurnoDelTeclado.kt`, `vaciaSinTeclado`) y puerta en la parte 4.
- No cambia ningún formato, permiso, clave ni primitiva. `FLAG_SECURE` sigue puesto.

## Revisión Ingeniero Móvil Senior

- «Medir» corre en `lifecycleScope` y no en el ámbito de la pantalla de Compose, para que el botón y el guion usen lo mismo; si la actividad se destruye, se cancela (`PruebaCampoActivity.kt:171`).
- `acaba` cierra la actividad de verdad y deja el proceso: comprueba que cerrar y abrir da campos nuevos.
- Con TalkBack encendido no se usa `uiautomator`, que lo apagaría (`campo-pantalla.sh:303`). Al acabar se apaga siempre, aunque la medida falle.
- Riesgo que queda: tras girar, la página se desliza con coordenadas fijas para la pantalla de este emulador (`campo.sh`, `BAJA`).

## Revisión Doctor Rust PhD

- Esta tarea no toca `nucleo/`. No hay `unsafe`, función del puente ni dependencia nueva.
- «Medir» mide el puente entero, con el campo lleno; la pintura se mide aparte.

## Textos para el Abogado Digital (revisión final)

- Ninguno se publica con la app. `README.md:161` describe el trabajo de la CI, sin nombrar ninguna otra app.
- «De Android» es el nombre de un campo de la app de prueba, que no se publica.
