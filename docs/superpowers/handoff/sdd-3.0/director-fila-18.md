# El director: la letra perdida en Android 13 (fila 18, CI #199)

Solo lectura. He leído `tarea-0b.10-android13.md`, mi `director-0b.10-veredicto.md`, el registro de la #199 (líneas 229 a 254), el test `Fila18Test`, y el código del campo y de los guiones que cito. No he ejecutado nada.

**Decisión: el veredicto A queda en suspenso.** No se retira ni se cambia. No se confirma hasta saber la causa, arreglarla y repetirlo. La 0 bis no se cierra. La parte 2 y el comienzo de la 3 siguen.

## Lo que he comprobado

- **El registro dice lo que dice el informe.** Controles bien; «Fila 18 en «Propio»: paso 4 de 4 (confirma): 4 unidades y tenían que ser 5», 1 de 3; «Propio vuelve al tocarlo»; 0 campos recuperados; B10 sin cierres.
- **El defecto seguro está en el código.**
  - Las lecturas contestan «» siempre, sin mirar el turno (`ConexionDelCampo.kt:53-55`).
  - La escritura se descarta si el pase no vale (`:66`; `TurnoDelTeclado.kt:40`, `:83`).
  - Al perder el foco se retiran todos los pases (`CampoSecretoView.kt:274-277`).
- **Un dato más, deducido y no medido.** Con el foco puesto, tocar el campo no pide otra conexión: solo `requestFocus` y `showSoftInput` (`CampoSecretoView.kt:255-257`). La conexión nueva se pide al **ganar** el foco (`:273`). Que bastara tocarlo apunta a que la vista estaba sin foco. Apoya la hipótesis del autor; no la prueba.
- **Dos causas que la eliminación no descarta:**
  - **La vista o la actividad se rehicieron.** `quitar()` también retira todos los pases (`CampoSecretoView.kt:107-108`), y una vista nueva nace sin foco. El texto se conservaría y el efecto sería el mismo.
  - **El foco lo quitó Compose.** El campo va dentro de Compose con `AndroidView` (`PruebaCampoActivity.kt:294`). La app de verdad lo alojará igual, así que importa para la parte 4.
- **No se puede decir que dependa de la versión.** 1 de 3 en Android 13 frente a 0 de 15 en Android 16 (las cinco pasadas que cita el informe; yo solo leí la #196). Si el fallo fuera igual de raro en las dos, que el único caiga en las 3 de Android 13 pasa 1 vez de cada 6.

## R37-1. El veredicto A, en suspenso

- **Por qué:**
  - R33-1 pedía que nada volviera a mí, y R33-3 decía qué volvía: que «Propio» falle en B1 con los controles válidos. Ha pasado, y en la versión mínima (R34).
  - Es una pérdida en silencio en un campo de contraseña. No es un matiz.
  - En R34-3, «sin bloquear» valía para una pasada que no llegara a medir. Un fallo medido con controles válidos sí bloquea. Lo aclaro aquí.
- **A se confirma si se cumple todo esto:**
  1. La causa está medida, no deducida.
  2. Hay un test que la fuerza: rojo antes del arreglo y verde después.
  3. El criterio nuevo de R37-4 se cumple.
  4. Las repeticiones de R37-3 salen limpias en Android 13 y en 16.
  5. La pasada entera (B1 a B10, 3 de 3) sale bien otra vez en las dos.
- **Pasa a C** (el campo de hoy, la salida ya prevista) si tras dos rondas de arreglo sigue fallando, o si la causa está fuera del campo y este no puede ni evitarla ni hacerla visible.
- **B no es salida:** el defecto va con el campo, esté en tres pantallas o en todas.
- **El dueño:**
  - Se le cuenta hoy, sin pedirle que decida. Eligió sabiendo que faltaba Android 13 a 15; ahora hay un dato de Android 13.
  - Se le vuelve a preguntar solo si no se llega a las repeticiones limpias, si el arreglo cambia algo que él vea, si queda una pérdida avisada como límite, o si hay que ir a C.
- **Coste si me equivoco:** unos días de la 0 bis abierta. Confirmar A sin esto sería arriesgar contraseñas guardadas incompletas.

## R37-2. Primero medir, sin cambiar lo que hace el campo; las lecturas nulas, después

- **Una ejecución solo de medida.** Solo cifras y frases fijas, como admite `campo.sh:43`.
  1. Al fallar, y antes de `retoma`: `foco` y `ventana`, que ya existen.
  2. Contadores en la app de prueba, leídos antes y después de **cada paso** de la fila, para saber en qué paso ocurre:
     - pérdidas de foco de la vista, en tres casillas: la ventana sin foco, otra vista con el foco, nadie con el foco;
     - ganancias de foco y reinicios pedidos al teclado;
     - conexiones pedidas;
     - órdenes descartadas por motivo: relevada por otra, de una tanda retirada, cerrada por Android;
     - veces que se creó la actividad, veces que se creó la vista y llamadas a `quitar()`.
  3. `espera_editor` apunta además si el campo tiene el foco. En esta tanda no cambia el criterio: solo apunta.
- **Cómo se lee:** lo que propone el informe, más un caso. Si sube la cuenta de vistas o de actividades, la causa es que se rehicieron, y se busca quién.
- **Los contadores no cambian el comportamiento.** Se comprueba en local: los 6 tests verdes siguen verdes y el rojo sigue rojo.
- **Las lecturas nulas van en el commit siguiente.** Si entran a la vez, cambia lo que contesta el teclado en el mismo paso que se diagnostica, y ya no se sabría a qué se debe un cambio en la frecuencia.
- **¿Puede empeorar algo el nulo con teclados reales?** Leído y razonado, no medido:
  - Solo cambia en una conexión retirada. La viva sigue dando «», así que B3 y las 16 secuencias no cambian.
  - Es lo que Android contesta por una conexión cerrada. Cualquier teclado ya lo recibe al cambiar de campo.
  - En el caso R-4 (una orden por la conexión tirada deja sorda a la buena), la buena pasaría a dar nulo. Ya estaba sorda; el nulo lo hace visible.
  - Lo que no sé: si Gboard reintenta, espera o reinicia su estado al recibirlo. Por eso las filas de Gboard se repiten con el nulo puesto, en Android 13 y en 16, antes de darlo por bueno.
- **El nulo no salva la letra.** Hace que el guion no diga `hecho`. No se cuenta como arreglo.
- **Coste si me equivoco:** una ejecución más de la CI.

## R37-3. Las repeticiones: valen, con estas reglas fijadas antes de medir

- **Diagnóstico:** 30 en Android 13 y 30 en Android 16, solo la fila 18, sin parar en el primer fallo.
  - Si en Android 13 no falla ninguna de las 30: otra tanda de 100.
  - Si tampoco: la causa no se puede medir repitiendo. El campo no se da por bueno «por no verlo»: se cierra solo con R37-4, probado forzando la pérdida de foco, y los contadores se quedan en el contrato.
- **Cierre:** 60 seguidas sin fallo en cada versión valen solo con la causa medida y con el test que la fuerza. Si el arreglo es a ciegas, 300 en Android 13. Con 60 limpias aún cabe un fallo de 1 de cada 20; con 300, de 1 de cada 100.
- **Si vuelve a fallar 1 vez:**
  - No hay «mejor de N» ni se repite hasta que salga.
  - La cuenta vuelve a cero solo tras un cambio en el código.
  - Cada fallo se mira con sus contadores. Si la causa es otra, es un hallazgo nuevo y vuelve a mí.
  - Dos rondas de arreglo y cierre fallidas llevan a C.
- **Una letra perdida pero avisada se cuenta aparte.** Más de 0 en 60 es un límite con nombre, y entonces se le pregunta al dueño.
- **Además, gratis:** los contadores se leen en toda la pasada, no solo en la fila 18. Las pérdidas de foco que el guion no pidió tienen que ser 0 o estar explicadas.
- **Coste si me equivoco:** tiempo de CI. Pedir de menos sería cerrar con un fallo que no hemos sabido ver.

## R37-4. Lo que ve la persona: nunca en silencio, sea cual sea la causa

- **Regla, y criterio nuevo B11 para la parte 4:** mientras el teclado sirve a este campo, o la letra entra, o la persona ve que no ha entrado. El guion lo mide: órdenes descartadas sin señal con el campo servido por el teclado, 0.
- **El mecanismo se elige tras medir.** Solo hay dos admitidos:
  1. **Con el foco puesto** y una orden descartada: el campo pide otra conexión, una vez.
  2. **Sin el foco** y con Android sirviéndolo todavía: el campo esconde el teclado en el momento de perder el foco, no al primer descarte. Así nadie teclea al vacío, y TalkBack lo anuncia.
- **Lo que no se hace:** tomar el foco por su cuenta, ni aceptar la letra sin foco. Eso abriría H-8.
- **Si el foco se pierde y vuelve en un instante,** esconder el teclado parpadearía. Entonces hay que arreglar a quien lo quita. Por eso se mide primero.
- **Aviso con texto: ahora no.** Solo si, con el arreglo hecho, aún puede descartarse una letra con el teclado a la vista. Sería un texto fijo, al Abogado. Borrador: «No se ha escrito lo último. Toca el campo y sigue.»
- **Coste si me equivoco:** si el teclado se esconde de más, molesta y se ve; es mejor que guardar una contraseña incompleta.

## R37-5. Qué bloquea

- **El cierre de la 0 bis: sí.** Su producto es el veredicto.
- **El cierre de la parte 2: no.** No tiene nada del campo.
- **El comienzo de la parte 3: no.** Tampoco los tres commits previos (R29-5, R34-1).
- **El plan de la parte 4: sí.** No se escribe con el veredicto en suspenso. Plazo: A o C decididos antes de cerrar la parte 3.
- **Puertas que se suman a R33-5 para la parte 4:**
  - B11;
  - la fila 18, 60 veces, con el APK de *release* y R8, en Android 13 y en la versión más alta;
  - si la causa depende de la versión, también en una intermedia (Android 14 o 15);
  - los contadores, en el móvil de verdad (DO-4).
- **Coste si me equivoco:** ninguno para las partes 2 y 3. La 4 no puede empezar a ciegas en ningún caso.

## Para el dueño, en palabras llanas

«En Android 13, una vez de tres, el campo nuevo perdió una letra justo después de cambiar de teclado a mitad de palabra, y no avisó. En Android 16 no ha pasado en quince intentos. Aún no sabemos la causa. El campo nuevo no se da por bueno hasta saberla, arreglarla y repetirlo 60 veces sin fallo en Android 13 y en 16. No tienes que decidir nada ahora. Te volveré a preguntar solo si no se puede arreglar del todo, si el arreglo cambia algo que veas (por ejemplo, que el teclado se esconda) o si hay que quedarse con el campo de hoy.»

## No comprobado

- Nada ejecutado.
- No he releído `ImeFocusController` ni `RemoteInputConnectionImpl` de Android 13; me apoyo en el informe.
- No sé qué hace Gboard con una lectura nula.
- Android 14 y 15, sin medir.

## Revisión experto-seguridad-cripto

- Es un fallo de integridad: una contraseña puede guardarse incompleta. No revela nada ni escribe en otro campo.
- R37-4 no relaja H-8 ni R-1: una conexión retirada sigue sin escribir (`TurnoDelTeclado.kt:40`, `:65-71`).
- El nulo no da más información que «».
- Los contadores son cifras; ningún texto sale de la app.

## Revisión Ingeniero Móvil Senior

- `CampoSecretoView.kt:270-280`: el foco manda sobre el turno. `:255-257`: tocar con foco no reinicia la entrada; es un hueco propio, que la medida dirá si cuenta.
- `ConexionDelCampo.kt:53-55` frente a `:66`: la lectura y la escritura no miran lo mismo.
- `PruebaCampoActivity.kt:294`: el campo vive dentro de Compose. Hay que medir el foco de la ventana, el de Compose y si la vista se rehace.
- `campo-contrato.sh:38`: `espera_editor` no comprueba el foco del campo.

## Revisión Doctor Rust PhD

- No toca `nucleo/` ni el puente. El núcleo no aparece como causa: el texto anterior se conservó y el campo siguió escribiendo.

## Textos para el Abogado Digital (revisión final)

- Ninguno ahora.
- Si R37-4 acaba en aviso: «No se ha escrito lo último. Toca el campo y sigue.»
- Si el teclado se esconde al perder el foco, va en las notas de la 3.0 con lo que cambia (O-6).
- Si queda una pérdida avisada como límite, va en «Lo que no protege».

## Para `progress.md`

- **R37-1 (director):** el veredicto A de la 0b.10 queda **en suspenso** por la fila 18 en Android 13 (CI #199: 1 de 3, controles válidos). Se confirma con la causa medida, un test que la fuerce, B11, las repeticiones limpias y la pasada entera en Android 13 y 16. Pasa a C tras dos rondas fallidas o si la causa no se puede evitar ni hacer visible. B no es salida. Al dueño se le cuenta hoy; se le pregunta solo si no se arregla del todo, si cambia algo que vea o si hay que ir a C.
- **R37-2:** primero una ejecución solo de medida (foco, ventana, contadores por paso, vistas y actividades creadas), sin cambiar lo que hace el campo. Las lecturas nulas en la conexión retirada, en el commit siguiente, con las filas de Gboard repetidas en 13 y 16. El nulo no es el arreglo.
- **R37-3:** 30 de diagnóstico en cada versión (100 más si no falla); cierre con 60 limpias y causa medida, o 300 si el arreglo es a ciegas. Un fallo no se repite hasta que salga; la cuenta vuelve a cero solo tras un cambio; una pérdida avisada se cuenta aparte.
- **R37-4:** criterio nuevo **B11**: ninguna orden descartada en silencio mientras el teclado sirve al campo. Mecanismos admitidos: pedir otra conexión con foco, o esconder el teclado al perderlo. Nunca tomar el foco ni aceptar la letra sin él (H-8). Aviso con texto, solo si hiciera falta y por el Abogado.
- **R37-5:** bloquea el cierre de la 0 bis y el plan de la parte 4 (A o C antes de cerrar la 3). No bloquea el cierre de la parte 2 ni el comienzo de la 3. Puertas nuevas de la parte 4: B11, la fila 18 sesenta veces con el APK de *release* en Android 13 y en la más alta, y los contadores en el móvil.
