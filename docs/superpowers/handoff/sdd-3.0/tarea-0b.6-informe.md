# Clavero 3.0, parte 0 bis, tarea 0b.6: el teclado de prueba y el contrato (B1, B2 y B3)

22-12-2026. El guion está escrito y probado con un `adb` falso. **En un Android de verdad no se ha ejecutado todavía:** B1, B2 y B3 están sin medir hasta que corra `emulador-campo`.

## Qué se ha hecho

- **`TecladoDePrueba.kt`**, un teclado de verdad para Android, en el proceso `:teclado`. Escribe lo que mandan las órdenes de `am broadcast` y responde solo con cuentas y palabras fijas. La lógica que se puede probar sin Android está en `OrdenesDePrueba.kt`.
- **La pantalla** tiene su propio receptor: `resumen`, `vacia`, `pon` y `reinicia`. Los dos receptores piden `android.permission.DUMP`.
- **`emulador.py`**: `resumen`, `secuencias`, `juzga`, `quien` y `campo`. Los valores finales de las 16 filas están escritos a mano y un modelo pequeño da lo esperado tras cada paso. La autoprueba exige que los dos coincidan.
- **`campo-contrato.sh`**: los controles primero; después, tres pasadas de las 16 filas en «De hoy» y «Propio», con las seis de la revisión (17 a 22), las lecturas y el editor.
- **`emulador-campo`**: espera también a `prueba-campo`, baja su APK, corre el contrato antes de la sonda y tiene 120 minutos. `WorkflowHardeningTest` comprueba ahora también el nombre de cada artefacto que baja un trabajo del emulador.

## Rojo y verde, confirmado

- `TecladoDePruebaTest`: 6 de 6 en rojo con el esqueleto; `loteYSeleccion`, en rojo después, antes de escribir las dos órdenes.
- `AppNameTest` (el nombre y el servicio del teclado) y `theEmulatorJobIsManualReadOnlyAndHasItsControls`: en rojo antes de su cambio.
- `emulador.py autoprueba`: en rojo con un resumen de «Año» que no era el suyo.

### El guion, con un `adb` falso

El doble hace de app, de teclado y de Android. Dice si el guion ve un fallo y cómo lo cuenta, no cómo se porta Android.

| Fallo provocado | Lo que dice |
|---|---|
| Ninguno | `Contrato: 16 de 16 secuencias, 3 de 3 veces`; salida 0 |
| «De hoy» no deja leer | Falla el control y no sigue |
| «De hoy sin marca» lleva la marca | Falla el control y no sigue |
| Solo se ven 5 campos | Falla el control: «no se ven sus 6 campos de texto a la vez» |
| El propio deja leer | «Lecturas de «Propio»: el teclado lee: 10 0 0 10 10 sí (3 de 3 veces)» |
| Texto inicial en el editor | «texto inicial 10; tenía que ser…» |
| Reiniciar pierde la composición (H-1) | Fila 17, paso 3 de 4 |
| El reinicio no llega | «la conexión no se ha reiniciado» |
| Tres avisos en un lote (H-4) | Fila 19, paso 3 de 4 |
| Un sustituto suelto pasa a U+FFFD | Fila 10, con esa pista |
| No borra | Filas 5, 6, 15 y 16, «como antes de esta orden» |
| El toque cae en otro campo | «al escribir una letra tiene texto: Propio 2 1» |
| Una letra va a otro campo a mitad | «hay texto en «Propio 2» (3)» |
| El teclado se calla | Deja ese campo en esa fila y sigue; acaba en 8 minutos |
| La app se cierra | «se ha cerrado durante la tanda» |

Una tanda sin fallos son unas 1 070 órdenes, 530 resúmenes y 26 pantallas. El guion da esas cifras al final, con los resúmenes que llegaron tarde.

## La suite

Una vez, al final, con la ronda de la revisión y esta tarea juntas. Confirmado:

| Qué | Tests | Fallos |
|---|---|---|
| `:app:testDebugUnitTest` | 3 146 | 0 |
| `:app:testPruebaAbortUnitTest` (solo los suyos) | 15 | 0 |
| `:app:testPruebaCampoUnitTest` (solo los suyos) | 48 | 0 |
| `jvm-check` | 3 010 | 0 |

`lintDebug` y `lintPruebaCampo`, 0 errores. `checkLicense`, `checkFragmentVersion`, `checkAssets`, `checkCrateLicenses`, `check-cabeceras.sh` y la autoprueba de `emulador.py`, bien.

## El APK publicado y su `.so` no cambian

- Esta tarea no toca `app/src/main`, `nucleo/`, `gradle/` ni `app/build.gradle.kts`. Lo de la app está en `app/src/pruebaCampo` y en los tests. Confirmado con `git diff --stat`.
- `comprobar-dex.sh` y `check-manifest.sh`, en el trabajo **build** de la CI, siguen exigiendo que el APK publicado no lleve código ni servicios de la variante.

## Lo que solo puede decir la CI

- B1, B2 y B3, y si `enfoca` acierta con los campos en la imagen de Google.
- Si `cambia_de_teclado` encuentra otro teclado activado (Gboard) y Android vuelve a dar el campo al de prueba.
- Si reiniciar la conexión con `restartInput` mantiene el campo en «De hoy».
- Cuánto tarda cada orden. A 0,5 s por orden, el contrato son unos 15 minutos; su límite son 60.

## Desvíos y dudas

- El plan da `editor -> inputType, imeOptions y longitud`. Responde antes con cuántas veces se ha dado un campo al teclado: el guion lo necesita para saber que el toque ha llegado.
- La fila 13 se manda en ocho órdenes de 512 letras, para no llenar la cola de mensajes de Android.
- «Reiniciar» y «cambiar de teclado» terminan la composición en el modelo. En «De hoy» se apunta y no es puerta.
- El plan dice que, si las filas 5 o 10 difieren entre los campos, manda el de hoy. El guion falla y dice cuál difiere; cambiar el valor escrito es una decisión.
- El proceso `:teclado` ejecuta también `SeguridadApp.onCreate`, porque es la misma app. Solo pasa en la app de prueba.
- **Para la parte P:** el paso del dex (`comprobar-dex.sh` con su mapping) en `build-firma`, y el SDK fijado en `prueba-campo`, que se verá al unir.

## Revisión experto-seguridad-cripto

- **Nada del contenido en el registro:** la respuesta del teclado pasa por una lista cerrada de caracteres (`campo-contrato.sh:52`) y son cuentas, `sí` o `no` y palabras fijas (`OrdenesDePrueba.kt:91`). Los resúmenes SHA-256 se quedan en un archivo del trabajo y se borran. Lo que se escribe es inventado.
- **Los receptores** piden `DUMP` (`TecladoDePrueba.kt:44`, `PruebaCampoActivity.kt:101`): lo tiene `adb shell`, no otra app. El teclado solo escribe en campos de su propio paquete (`TecladoDePrueba.kt:85`).
- **`FLAG_SECURE` no se quita** y no hay ninguna captura. `WorkflowHardeningTest` prohíbe las formas simples de volcar la pantalla en el guion nuevo.
- **No encontrar nada no basta:** sin que «De hoy» deje leer sus 10 unidades, el guion falla antes de medir el propio.
- El servicio pide `BIND_INPUT_METHOD` (`AndroidManifest.xml:29`), solo en la variante.

## Revisión Ingeniero Móvil Senior

- **Otro proceso:** las lecturas de un teclado esperan al hilo principal de la app; en el mismo proceso se bloquearían (`AndroidManifest.xml:30`).
- **Las escrituras no esperan y las lecturas sí,** en la misma cola: tras cada orden se hace una lectura, y otra cada 64 letras (`OrdenesDePrueba.kt:85`).
- **Los receptores** se quitan en `onDestroy`; al girar, la pantalla registra el suyo otra vez.
- **Sin tiempos fijos como prueba:** el foco se confirma escribiendo una letra y mirando en qué campo aparece. Una segunda lectura, si la primera no cuadra, se cuenta como tardía y se dice.

## Revisión Doctor Rust PhD

- No cambia nada de `nucleo/` ni del puente. El resumen que da la pantalla para los campos propios es el de Rust, y el guion lo compara con el de Python, calculado aparte.

## Textos para el Abogado Digital (revisión final)

- «Teclado de prueba de Clavero (no usar)», el nombre del teclado en los ajustes de Android. Solo en la app de prueba, que no se publica.
- README, la línea nueva de **emulador-campo** y las dos menciones en las listas de trabajos.

## Después de la CI #184: el campo se quedaba sin teclado (fila 18)

**El fallo es del campo**, no del guion. Tras cambiar de teclado, «Propio» no recibía nada más, y tocarlo otra vez no lo arreglaba.

**La causa.** El código está leído en AOSP (`InputMethodManager` y `RemoteInputConnectionImpl`, `android-16.0.0_r1`) y la secuencia, reproducida en un test sin Android; que Android la siga así lo confirmará la CI:

1. Al irse el teclado viejo, Android cierra la conexión y pide otra, la A, que es la que recibe el teclado nuevo (`MSG_UNBIND`).
2. Cuando el teclado nuevo queda unido, Android **pide otra más, la B, y la tira**: sigue con la A (`startInputInner` con `BOUND_TO_IMMS`; «finished by someone else»).
3. Nuestra vista retiraba la anterior cada vez que Android pedía una. Retiró la A, la buena. La B, que nadie usa, parecía viva, así que tampoco actuaba el arreglo de H-2.

La fila 17 iba bien porque `restartInput` sí se queda con la nueva. No hace falta cambiar de teclado para verlo: por el código, también puede pasar con el primer campo que se toca, si el teclado aún no estaba unido.

**El arreglo** (`TurnoDelTeclado.kt`): pedir una conexión no cambia nada. Toma el turno la primera orden que llega por ella; entonces se retira la anterior y se cierra lo que dejó abierto, composición y lote (H-1). Sin foco se retiran todas, también las que no se han usado (H-8).

**Rojo antes.** Con las reglas de antes, `TurnoDelTecladoTest` fallaba en 3 de 5: `laQueAndroidPideYTiraNoDejaSinTeclado`, `pedirUnaNoTocaLaComposicion` y `cerrarUnaSinUsarNoTocaNada`. Los de H-1 y de H-2 con H-8 ya pasaban y siguen pasando.

**El guion.** Cada fila empieza escribiendo una letra para comprobar que el campo la recibe: que esté vacío no lo demuestra. Si no la recibe, lo toca; si no basta, toca antes otro campo, y dice cuál de las dos hizo falta. Con el fallo provocado en el doble, falla solo la fila 18 y se miden las demás. Lo esperado no ha cambiado.

**Avisos tras elegir un sitio que no es el final (H-4).** «De hoy» mueve el cursor y avisa: 1. «Propio» lo rechaza y no avisa: 0. El riesgo es que el teclado crea que el cursor sí se movió. Android no deja repetirle el mismo sitio con `updateSelection` (solo pasa los cambios), así que el único remedio es `restartInput`. **No hace falta con Gboard** (CI #185, 3 de 3): tras deslizar sobre el espacio o sobre borrar, la letra siguiente va al final y un borrado quita justo una. No se añade.

**La fila 17 en «De hoy».** Quedan 3 unidades y no 5: tras el reinicio, la letra nueva sustituye a lo que se estaba componiendo (sería `abe`, deducido del largo). Es el defecto H-1, que hoy tiene el campo de Compose y el propio no.
