# Revisión de las tareas 0b.4 y 0b.5

**Commits:** `d8ea12e4`, `0b9be4c7` y `6413f718`. Trabajé en una copia propia, ya borrada, y no escribí en el árbol principal.

## Veredicto

**Aprobadas con cambios.** No hay hallazgos Críticos ni Altos. Hay dos Medios que conviene arreglar **antes de medir en la 0b.6**:
- **H-1** pierde letras ya escritas sin avisar.
- **H-2** puede dejar el campo sin responder al teclado.

La ronda de tests de la 0b.3 (`d8ea12e4`) está bien y se cierra.

No encontré ningún camino por el que el teclado, el portapapeles, la accesibilidad o el estado guardado reciban el texto.

| # | Gravedad | Dónde | Qué |
|---|---|---|---|
| H-1 | **Media** | `CampoSecretoView.kt:140-155`, `:108-114` | Una conexión nueva a mitad de una composición hereda la composición vieja, y la siguiente letra la borra |
| H-2 | **Media** | `CampoSecretoView.kt:253-260` | Si el foco se va y vuelve sin pasar por otro `View`, la conexión queda retirada y el teclado no escribe |
| H-3 | Baja | `CampoSecretoView.kt:208-216` | Las flechas no se consumen y pueden mover el foco a otro campo |
| H-4 | Baja | `ConexionDelCampo.kt`, `CampoSecretoView.kt:122` | Los lotes no se respetan, y el teclado no se entera de una selección rechazada |
| H-5 | Baja | `CampoSecretoView.kt:316-347`; plan §2 | Con «Ver», cada grafema pintado copia **toda** la contraseña a memoria nativa |
| H-6 | Baja | `LogicaDelCampo.kt:85-101`, `:196` | Retroceso borra un punto de código, pero el círculo es por grafema: a veces borra y no se ve |
| H-7 | Baja | `scripts/comprobar-dex.sh:14`, `:35-38` | Sin `mapping.txt`, o con el de otra compilación, dice «OK» |
| H-8 | Baja | `ConexionDelCampo.kt` (falta `sendKeyEvent`) | Es la única orden que no mira `viva` |
| H-9 | Info | `LogicaDelCampo.kt:39-42`, `:22-23` | `insertar` sin sitio devuelve `false`, pero termina la composición |
| H-10 | Info | `CampoSecretoView.kt:310` | Oculto, cada pintado trae toda la contraseña a la JVM para contar círculos |

**Cómo lo probé.** Ejecuté las clases compiladas de la variante con la `.so` de linux y las clases reales de Android 15 (Robolectric 4.15.1). El gestor del teclado ahí está simulado. Lo que depende de él lo leí en AOSP, etiqueta `android-16.0.0_r1`.

## Hallazgos

### H-1 (Media). Una letra nueva borra lo que se estaba componiendo
- **Escenario:** el teclado compone «cd» detrás de «ab». Entonces cambias de teclado, algo llama a `restartInput` o giras la pantalla. La siguiente letra sustituye a «cd». La contraseña queda mal y solo se nota en el número de círculos.
- **Evidencia, ejecutada** (escribir «ab», componer «cd», abrir otra conexión, confirmar «e»):

| Caso | Resultado |
|---|---|
| Campo propio, tras reiniciar la conexión | `abe` |
| Campo propio, tras un giro (`quitar` y otra vista) | `abe` |
| `EditText`, tras reiniciar la conexión | `abcde` |

- **Causa:**
  - `InputMethodManager.startInputInner` pide la conexión nueva (línea 3455) antes de cerrar la vieja (3498).
  - La vieja termina la composición al cerrarse, pero aquí ya está retirada y `finishComposingText` no hace nada.
  - En el giro pasa lo mismo: `quitar()` retira la conexión y el búfer del `ViewModel` guarda la composición.
- **Arreglo:** al principio de `onCreateInputConnection`, antes de leer `largo()`: `logica.terminar()`. Una conexión nueva empieza siempre sin composición. Lo probé llamando a `terminar()` en ese punto y conserva el «cd».
- **Falta un test:** la batería de hoy no lo ve. Basta uno de fuente que fije esa línea y su orden, más el caso del emulador de abajo.

### H-2 (Media). El campo puede quedarse con el foco y sin teclado
- **Escenario:** el campo pierde el foco sin que lo gane otro `View` y luego lo recupera. Pasa, por ejemplo, con un `clearFocus()` seguido de un toque. El teclado sale, pero no escribe nada.
- **Causa:**
  - Al perder el foco se retira la conexión (`:258`).
  - Android no pide otra: `onViewFocusChangedInternal` no cambia el campo servido al perder el foco, y su comentario dice que es a propósito.
  - `checkFocusInternalLocked` no hace nada si el campo servido es el mismo (3795). `showSoftInput` tampoco lo arregla.
  - Android 9 y 11 siguen la misma regla.
- **Evidencia:** ejecuté el ida y vuelta. La misma conexión pasa de aceptar a devolver `false`. Que Android no cree otra es lectura de AOSP, no ejecución.
- **Alcance:** la pantalla de prueba no llama a `clearFocus`, y `app/src/main` tampoco. No he demostrado un camino en la pantalla de hoy. La parte 4 heredaría el defecto.
- **Arreglo:** en `onFocusChanged(true)`, después de `super`, si la conexión guardada está retirada, `teclado.restartInput(this)`. Necesita que la conexión deje leer si sigue viva.

### H-3 (Baja). Las flechas salen del campo
- **Escenario:** un teclado físico, o uno en pantalla que mueva el cursor con teclas de flecha porque no puede leer el texto. La flecha cambia de campo y lo siguiente se escribe allí, quizá en «Buscar», a la vista.
- **Evidencia:** `onKeyDown` devuelve `false` con las cuatro flechas, Inicio y Fin (ejecutado). `ViewRootImpl.performFocusNavigation` (8008) mueve el foco con las flechas no consumidas. No medí si Gboard manda esas teclas.
- **Arreglo:** consumir izquierda, derecha, Inicio y Fin, porque el cursor solo puede estar al final. Para arriba y abajo, hacer lo que haga el campo de hoy, que hay que medir.

### H-4 (Baja). Lotes y selección
- **Lotes:** `beginBatchEdit` y `endBatchEdit` devuelven `false`, y cada paso manda su `updateSelection`. Un teclado que cierre una composición y empiece otra en el mismo lote ve el estado de en medio y puede reiniciar lo suyo.
  - **Arreglo:** un contador que aplace `updateSelection` hasta cerrar el lote. No hay que aplazar el aviso a la accesibilidad.
- **Selección:** `setSelection` rechazada no deja rastro. `InputMethodManager.updateSelection` calla si los números son los de antes (4048), así que el teclado sigue creyendo que el cursor está donde pidió.
  - **Escenario:** seleccionar las dos últimas y confirmar vacío (deslizar sobre borrar) devuelve `false` y `true`, y no borra nada (ejecutado).
  - **Arreglo:** tras un rechazo, `restartInput`, si la 0b.7 ve que hace falta. Va con H-1 arreglado.

### H-5 (Baja). «Grafema a grafema» no evita la copia entera
- **Evidencia:** `Canvas.drawText(char[], …)` y `Paint.measureText(char[], …)` pasan por `ScopedCharArrayRO` (`android_graphics_Canvas.cpp:643`, `Paint.cpp:550` en adelante). Esa clase copia **el array entero**, no el trozo pedido: a la pila hasta 1 024 unidades, y con `GetCharArrayElements` por encima. Nadie borra esa copia.
- **Consecuencia:** la caché de Android sí recibe letras sueltas, pero la frase «keeps loose letters and not the password» (`:316-318`) y la fila «Ver» de la §2 del plan prometen de más. B6 no puede verlo, porque solo mide la JVM.
- **También queda** la lista de dibujo de la ventana, con las letras y sus posiciones, hasta el pintado siguiente. Es razonamiento, no lo comprobé.
- **Arreglo:** copiar cada grafema a un `CharArray` pequeño, medirlo y pintarlo desde ahí, y borrarlo en `finally`. Corregir la frase y la fila de la §2.

### H-6 (Baja). Borrar sin que se note
- **Evidencia, ejecutada:**
  - «a» y «n» + U+0303: 2 círculos antes de Retroceso y 2 después. Se ha ido solo la tilde.
  - 👩‍💻: los círculos tras cada Retroceso son 1, 1, 1, 0.
- **Por qué importa:** R16-16 acepta sus riesgos porque «se ve en la cuenta de círculos». En estos casos no se ve. Además, la accesibilidad cuenta unidades y la pantalla cuenta grafemas.
- **Arreglo propuesto, para el director:** oculto, un círculo por punto de código, que es lo que borra Retroceso. Los grafemas quedan solo para «Ver». El código actual cumple el plan, así que es una decisión.
- **Límites que siguen:** una bandera y un tono de piel son dos trozos, y un texto de derecha a izquierda se pinta al revés con «Ver».

### H-7 (Baja). Cómo se engaña a `comprobar-dex.sh`

| Entrada | Salida |
|---|---|
| APK de *release* con su `mapping.txt` | 0, «OK» |
| APK de prueba | 1, por el motivo correcto |
| `mapping.txt` que no existe, o ruta vacía | 2 |
| APK de *release* **sin** el segundo argumento | **0, «OK»**, sin avisar de que no vio las clases renombradas |
| `mapping.txt` inventado, de una línea | **0, «OK»** |
| APK con el dex de prueba dentro de `assets/` | **0, «OK»** |

- **La CI de hoy está bien:** `build` pasa los dos archivos y `WorkflowHardeningTest` fija el paso. El riesgo aparece si la parte P lo usa en `build-firma` sin `mapping.txt`.
- **Arreglo:** el dex de R8 lleva `~~R8{… "pg-map-id":"40f5e9fc…"}` y el `mapping.txt`, `# pg_map_id: 40f5e9fc…`. Lo comprobé con los archivos de hoy: coinciden. Si el dex tiene esa marca, exigir el `mapping.txt` y que el identificador sea el mismo. Lo de `assets/` puede quedar como límite escrito.

### H-8 (Baja). `sendKeyEvent` de una conexión retirada
- `BaseInputConnection.sendKeyEvent` (820) manda la tecla a la ventana, y la recibe quien tenga el foco. Una orden tardía de la conexión vieja escribiría en el campo nuevo.
- Android ya corta las conexiones cerradas (`RemoteInputConnectionImpl`, 884). Queda el rato entre que la retira la vista y la cierra el sistema.
- **Arreglo:** `override fun sendKeyEvent(event: KeyEvent?) = viva && super.sendKeyEvent(event)`. El KDoc de la clase dice que toda orden tardía se ignora, y hoy no es cierto para esta.

### H-9 (Info). `insertar` cuando no cabe
Con 4 096 unidades y «cd» en composición, `insertar("z")` da `false`, avisa y termina la composición (ejecutado). No se pierde texto. El KDoc promete que un `false` no cambia nada: basta con decir la excepción.

### H-10 (Info). La contraseña en la JVM en cada pintado
`conTexto` copia todo el texto a un `CharArray` también oculto, solo para contar círculos. Se borra en `finally`. En la parte 4, leer solo el final que cabe en pantalla lo evita, y también acorta H-5.

## Lo que está bien

- **Lecturas del teclado:** las cinco dan vacío o nulo. `takeSnapshot`, `clearMetaKeyStates` y `requestCursorUpdates` tampoco dan nada, porque no hay `Editable` (ejecutado).
- **Editor:** `inputType` 0x81 e `imeOptions` 0x3000006 (ejecutado).
- **Copiar y cortar:** Ctrl+C no escribe. Las órdenes de menú y de accesibilidad de copiar, cortar y seleccionar todo devuelven `false` (ejecutado).
- **Accesibilidad:** el nodo lleva solo puntos, también con «Ver». `ACTION_SET_TEXT` funciona.
- **Tras cerrar o soltar:** todo devuelve `false`, y una conexión nueva es nula.
- **Teclas muertas:** por lectura, hacen lo mismo que el campo de Compose.
- **`BuferNativo`** se cierra en los caminos que leí: fallo a mitad de abrir, «Soltar», `INTERNO` y `onCleared`. El hilo es siempre el principal. En segundo plano el texto sigue vivo, y eso lo decide la parte 4 con el bloqueo.
- **Coste de `grafemas`:** 4 096 unidades en 0,02 a 0,03 ms en la JVM de esta máquina.
- **`d8ea12e4`:** los 23 tests de Rust de `campo` pasan. `borrados()` cuenta por hilo, así que el test de `soltar` no depende de los demás.

## Lo que deben comprobar la 0b.6 a la 0b.9 y el plan no pide

**0b.6**
1. Con «cd» en composición, reiniciar la conexión y también cambiar de teclado, y confirmar «e»: tiene que dar `abcde` en los dos campos (H-1).
2. Un lote de terminar, componer y confirmar, y las órdenes que recibe el teclado (`onUpdateSelection`).
3. `setSelection` rechazada seguida de borrar y de confirmar vacío.
4. Pegar y una tecla física a mitad de una composición, y que el teclado siga después.

**0b.7**
1. En Gboard, deslizar sobre borrar y sobre la barra espaciadora, y mirar si el foco se mueve (H-3, H-4).
2. Las flechas, Inicio y Fin en «Propio» y en «De hoy».
3. «´» y vocal, «´» dos veces y «´» con «b», en los dos campos.

**0b.8**
1. El giro **con una composición abierta**, no solo con el texto terminado.
2. Quitar el foco, volver a tocar el mismo campo y escribir (H-2). Lo mismo tras cerrar el diálogo, bajar la persiana y volver de otra app.
3. «Medir» con la accesibilidad apagada. Encendida, cada cambio manda dos cadenas de 4 096 puntos, 2 000 veces, y puede llenar la cola del sistema.
4. «Medir» ocupa el hilo principal: con más de 5 ms de media, 1 000 vueltas pasan de 5 s y pueden dar un ANR aunque el p99 cumpla. Mejor en tandas.
5. «Medir» no incluye la pintura. Para decir «no frena», mirar también `dumpsys gfxinfo` con 4 096 unidades, oculto y con «Ver».
6. Si llega la selección a TalkBack: el campo no manda `TYPE_VIEW_TEXT_SELECTION_CHANGED`.

**0b.9**
1. Anotar que las copias nativas de H-5 no salen en B6.
2. Volcar también tras varias letras con «Ver» puesto.

**Solo en un móvil de verdad**
- El teclado del fabricante y otros: si componen en contraseñas, cómo borran sin poder leer, y qué mandan al deslizar.
- Un teclado físico con sus teclas muertas y AltGr.
- TalkBack de oído y una línea braille.
- El menú «Pegar» flotante y la letra grande, vistos por una persona.
- El rendimiento en un móvil lento de 32 bits.

## No comprobado

- La CI, la app en un emulador y ningún teclado real.
- La pantalla de Compose: el foco entre campos, `onRelease` en un giro real, el diálogo y el menú flotante.
- H-2 de principio a fin con el gestor de teclado real.
- No repetí las cifras de Gradle ni de jvm-check: había otro Gradle en marcha. Tampoco Miri ni `clippy`.
- No recompilé los APK. Usé los del árbol, y las clases son posteriores a unas fuentes idénticas a las de `6413f718`.
- Que las tres `.so` publicadas sean iguales byte a byte: lo dice el informe.

## Revisión experto-seguridad-cripto

- **Modelo de amenaza:** un teclado que relee, otra app con accesibilidad, el portapapeles y quien lee la memoria del proceso.
- **Integridad del secreto:** H-1 es el hallazgo principal. Una contraseña maestra mal guardada sin aviso puede dejar fuera al dueño.
- **Confidencialidad:** sin fugas por las vías del contrato. H-5 corrige una afirmación de más, no abre una vía nueva a otra app.
- **Decisión (a):** el tope se mira antes de reservar (`ConexionDelCampo.kt:27`).
- **Decisión (b):** las órdenes tardías se ignoran, salvo H-8.
- Sin primitivas, permisos, red ni dependencias nuevas.

## Revisión Ingeniero Móvil Senior

- **`InputConnection`:** H-1, H-2, H-4 y H-8 salen de retirar la conexión a mano, que Android no espera. Con los arreglos se puede conservar esa retirada.
- **Ciclo de vida:** el texto en el `ViewModel` y `deja()` por identidad (`CamposViewModel.kt:17`) son correctos. Falta terminar la composición al cambiar de vista (H-1).
- **Estado guardado, autorrelleno, captura de contenido y escritura a mano:** apagados (`CampoSecretoView.kt:84-88`).
- **Toques:** la llamada doble a `performClick` está bien acotada (`:234`). Por lectura.

## Revisión Doctor Rust PhD

- `d8ea12e4` no cambia código de producción: solo tests en `campo.rs` y `prueba_campo.rs`. 23 en verde.
- Los tests cubren los H-1 y H-2 de la revisión de la 0b.3: `tramo` directo y el borrado al soltar.
- El fallo de H-1 de hoy no es del núcleo: `campo.rs` hace lo que se le pide. Se arregla en la vista.
- Sin `unsafe` nuevo.

## Textos para el Abogado Digital (revisión final)

- Los de la app de prueba que ya lista `tarea-0b.5-informe.md`. No se publican.
- La línea del trabajo **build** en el README. Es exacta para la CI de hoy.
- La fila «Ver» de la §2 del plan, si llega al diseño o a algún texto público, no puede decir que solo quedan letras sueltas (H-5).
