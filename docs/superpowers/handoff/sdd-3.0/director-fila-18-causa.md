# El director: la fila 18 con la causa medida (CI #202 y #203)

Solo lectura. He leído `tarea-0b.10-fila18-causa.md`, las entradas de `progress.md` de la #202 y la #203, y los cuatro registros. No he ejecutado nada.

**Decisión: el veredicto A sigue en suspenso, pero cambia lo que falta.** La causa es de Android, no del campo: al campo de hoy le pasa igual. Faltan tres cosas, todas del campo propio: que no descarte en silencio (B11), saber por qué se quedó sordo en la #202, y una pasada con contraste.

## Lo que he comprobado en los registros

- **#202, Android 13, las dos pasadas:**
  - «Propio» cae en la vez 1. En el paso 3, «pérdidas de foco sin que lo tenga nadie +1»; en el paso 4, «órdenes descartadas por tanda retirada +1»; la ventana, con foco.
  - Después, «no vuelve: al escribir una letra tiene texto: nadie», y cinco veces sin poder empezar.
  - Un dato que acota: «el foco de «Propio» tras tocarlo: lo tiene (3); no lo tiene, ni otro de los propios (18)». Los toques no le devolvían el foco.
- **#203, Android 13:**
  - «De hoy» cae 3 de 4, con el rastro `View.sizeChange` → `clearFocus` y «la pantalla se queda sin alto».
  - Vuelve al primer toque: «toques que llegan a la pantalla +2, a la vista +1, ganancias de foco +1».
  - «Propio» y «Propio» de borde a borde, 0 de 4 cada uno, sin pérdidas.
  - En el momento de leerla, la ventana del teclado solo se queda con los toques de su rectángulo (`mTouchableInsets=3`, región `0,1749,1080,2400`).
- **#203, Android 16:** 0 fallos de 12 y ninguna pérdida de foco.
- **Lo que eso no prueba,** como dices:
  - El rastro en el emulador es de «De hoy». Para «Propio» hay los contadores de la #202 y el forzado en local.
  - El 0 de 4 de borde a borde no tiene contraste.
  - El estado sordo no se ha repetido. La #203 no apoya que el teclado se quede con toda la pantalla, pero tampoco lo midió en ese estado.

## Un límite que añado, leído en Clavero

- **Ir de borde a borde no cubre todo.** `View.sizeChange` quita el foco a cualquier vista que se quede con alto o ancho 0, y el campo propio es una vista de verdad dentro de Compose.
- **Las pantallas con desplazamiento están a salvo por lectura.** Las que usan `imePadding()` lo llevan junto a `verticalScroll` (`VaultEntryScreen.kt:739`, `CodesScreen.kt:306`, `PkActionsScreen.kt:338`, `IdentityScreen.kt:118`, `ContactAddScreen.kt:126`). Ahí los hijos conservan su alto. La app de prueba hace lo mismo (`PruebaCampoActivity.kt:263`).
- **Quedan dos sitios:**
  - los diálogos, que son ventanas flotantes y no van de borde a borde en ninguna versión; los de Clavero usan las propiedades por defecto (`Components.kt:263`);
  - cualquier diseño sin desplazamiento que deje al campo sin alto mientras tiene el foco.

## R39-1. El veredicto: sigue en suspenso, con condiciones más cortas

- **Cambio a R37-1:** C deja de ser la salida para esta causa. El campo de hoy pierde el foco igual (3 de 4), así que C no arregla nada. C queda solo para el caso de que el campo propio no pueda cumplir B11 o resulte que se queda sordo por sí mismo.
- **La suspensión se levanta con todo esto:**
  1. B11 hecho y medido (R39-3).
  2. El campo sordo, explicado o descartado (R39-4).
  3. El contraste de borde a borde (R39-2).
  4. El test que fuerza la causa, en el repositorio, en SDK 33 y 36. Entra con Robolectric, que ya está decidido para los tests del campo.
  5. Las repeticiones y la pasada entera de R39-6.
- **Por qué no se levanta ya:** la causa medida explica que se pierda el foco. No explica el silencio ni el campo sordo, y los dos son del campo o están sin atribuir.
- **Al dueño, hoy, en una línea:** «La letra perdida no es un defecto del campo nuevo: en Android 13, al cambiar de teclado, Android quita el foco un instante, y al campo de hoy le pasa igual. Falta que el nuevo lo haga visible en vez de callarlo y aclarar una cosa más. No tienes que decidir nada.»
- **Coste si me equivoco:** unos días más con la 0 bis abierta.

## R39-2. La app de prueba pasa a ir de borde a borde, con la ventana antigua como control fijo

- **Sí,** porque Clavero va así (`MainActivity.kt:60`, `:72`) y la app de prueba debe parecerse a Clavero. La razón queda escrita antes de medir: es por parecido, no porque salga verde.
- **Para que no sea ajustar la prueba:**
  1. **La ventana antigua se queda en Android 13 como control que debe fallar.** Tiene que dar «la pantalla se queda sin alto» al menos 3 veces en 30. Si no, la pasada no vale y se repite.
  2. **El criterio de borde a borde es el contador de la causa:** «sin alto» 0 y pérdidas de foco no pedidas 0. No basta con que la fila salga.
  3. **Los casos van intercalados y alternando cuál va primero.** Los tres fallos de «Propio» fueron en la vez 1; el orden importa.
  4. **En Android 16 no hay control posible:** con `targetSdk` 36 la ventana ya va de borde a borde. Se dice así en el registro.
- **Coste si me equivoco:** si el control no falla lo bastante, se repite. Sin control, un verde no diría nada.

## R39-3. Sí hace falta arreglo en el campo: tres cambios, cada uno en su commit

1. **B11: al perder el foco sin que lo tome nadie, con la ventana con foco, el campo esconde el teclado.**
   - Es el mecanismo 2 de R37-4. La medida dice que el foco no vuelve solo y que Android sigue sirviendo al campo; ese es justo el caso.
   - No toma el foco por su cuenta. El campo de hoy también pide un toque, y H-8 sigue intacta.
   - Si otra vista toma el foco, no hace nada: Android ya cambia de campo.
2. **Las lecturas de una conexión retirada dan nulo** (R37-2). Pone en verde el test rojo y cambia `CampoDePantallaTest.lasCincoLecturasNoDanNada`. Las filas de Gboard se repiten en 13 y 16.
3. **Tocar un campo con foco y sin conexión pide otra.** Hoy `performClick` solo hace `requestFocus` y `showSoftInput` (`CampoSecretoView.kt:255-257`), y la conexión nueva solo se pide al ganar el foco (`:273`). Se cierra ese hueco, explique o no la #202.
- **«Recuperar la conexión al volver el foco» ya existe** (`:273`). No se añade nada más ahí.
- **Coste si me equivoco:** que el teclado se esconda alguna vez de más. Se ve, y es mejor que una contraseña incompleta.

## R39-4. El campo sordo de la #202: bloquea, y se mide en la primera pasada

- **Por qué bloquea:** si tras la pérdida el campo no vuelve ni tocándolo, en la pantalla de la maestra no se podría escribir hasta salir de ella. Hay que saber si es del campo.
- **Medida mínima,** en la misma pasada de R39-6:
  - «Propio» en la ventana antigua, **sin reabrir la pantalla** tras la pérdida, como en la #202.
  - Con unas 30 veces y la tasa vista, la pérdida debe salir varias veces.
- **En cada pérdida, antes de cualquier cura:**
  - los contadores «al volver, con N toques» que ya existen;
  - el alto y el ancho de la vista, y si su colocación está pendiente;
  - si el teclado sirve a esa vista.
  - Solo cifras y frases fijas.
- **Después, tres curas en orden,** con un toque tras cada una: nada más, matar el proceso del teclado de prueba, reabrir la pantalla. El registro dice cuál la cura.
- **Cómo se lee:**

| Lo que sale | De quién es | Qué pasa |
|---|---|---|
| Los toques no llegan a la pantalla | De otra ventana; se apunta cuál | No bloquea. Pasa a la parte 4 con Gboard en Android 13 |
| Llegan a la pantalla y no a la vista | Del sitio o del alto | Se compara con «De hoy» en el mismo estado |
| Llegan a la vista y no gana el foco | Del campo o de su colocación | Bloquea; arreglo antes de A |
| Gana el foco y no hay conexión | Del campo | Lo cubre el cambio 3 de R39-3; se vuelve a medir |
| No se repite en ninguna pérdida | Sin atribuir | No bloquea; límite con nombre; se vigila en cada pasada |

- **Coste si me equivoco:** nada añadido; va en una pasada que hace falta igual.

## R39-5. Los diálogos: se miden ahora, y no bloquean por sí solos

- **Ahora,** porque es donde la causa puede seguir viva en Clavero, y la app de prueba ya tiene «Propio del diálogo» en un `Dialog` de Compose con las propiedades por defecto (`PruebaCampoActivity.kt:284`).
- **Qué:** la fila 18 en «Propio del diálogo», 10 veces, en Android 13 y en 16. En 16 también, porque el borde a borde obligado es de las actividades y no he leído que alcance a los diálogos.
- **No bloquea el veredicto,** salvo que en el diálogo falle B11 o el campo se quede sordo.
- **A la parte 4, como puerta:**
  - cada tipo de ventana que lleve un campo propio (pantalla, diálogo, hoja) pasa la fila 18 y B11 en Android 13 y en la versión más alta;
  - ningún campo propio va en un diseño que pueda dejarlo sin alto con el foco puesto. Se prueba forzando que el teclado ocupe toda la ventana.
- **Coste si me equivoco:** 20 filas más de CI.

## R39-6. Repeticiones: dos pasadas

**Pasada 1: medir, sin tocar el campo. Puede salir ya.** Solo Android 13.
- 30 parejas «Propio» en ventana antigua y de borde a borde, intercaladas y alternando el orden.
- En cada pérdida de la antigua, la medida de R39-4, sin reabrir.
- 10 de «Propio del diálogo».
- Unos 25 minutos, por los 20 s por fila de la #203; más lo que tarde cada campo sordo.

**Después, los tres cambios de R39-3 y el test forzado.**

**Pasada 2: cierre.**
- **Android 13:**
  - 60 de «Propio» de borde a borde: 0 letras perdidas, 0 «sin alto», 0 descartes en silencio.
  - 20 de control en la ventana antigua, con al menos 2 pérdidas. En cada una el teclado se esconde, o la orden da `sin respuesta`, y nunca `hecho` con la letra descartada.
  - 10 del diálogo, con B11.
- **Android 16:** 30 de «Propio» y 10 del diálogo. Bastan 30 y no 60: ya hay 42 limpias, la causa no puede darse ahí, y la pasada entera cubre las regresiones del arreglo.
- **La pasada entera** (B1 a B10, 3 de 3) en las dos versiones, con las filas de Gboard.

**Reglas de R37-3 que siguen:** no hay «mejor de N»; la cuenta vuelve a cero solo tras un cambio de código; una pérdida avisada se cuenta aparte; un control que no falla invalida la pasada.

**Qué bloquea cada cosa:**

| Cosa | Bloquea |
|---|---|
| Pasada 1 | Nada; es previa a los cambios |
| Campo sordo sin atribuir al campo | Nada; queda como límite |
| Campo sordo del campo, o B11 sin cumplir | El veredicto |
| El veredicto | El cierre de la 0 bis y el plan de la parte 4 (A o C antes de cerrar la 3) |
| Nada de esto | El cierre de la parte 2 ni el comienzo de la 3 |

- **Coste si me equivoco:** con 60 limpias cabe aún un fallo de 1 de cada 20. Lo acota el contador de la causa, que es más sensible que la fila, y el control.

## No comprobado

- Nada ejecutado.
- No he releído `View.sizeChange` ni `PhoneWindow`; me apoyo en el informe y en el rastro de la #203.
- No sé si el borde a borde obligado de Android 16 alcanza a los diálogos.
- No sé por qué los toques no devolvían el foco en la #202.

## Revisión experto-seguridad-cripto

- Sigue siendo integridad y disponibilidad. Nada revela texto ni escribe en otro campo.
- B11 con «esconder el teclado» no relaja H-8 ni R-1: sin foco no se acepta nada y una conexión retirada no escribe.
- Las medidas nuevas son cifras y frases fijas. El rastro solo lleva nombres de `android.` y `androidx.compose.`

## Revisión Ingeniero Móvil Senior

- La causa vale para cualquier `View` con alto 0. Por eso el borde a borde no basta en diálogos ni en diseños que se cierren.
- `CampoSecretoView.kt:255-257` frente a `:273`: el hueco del toque con foco, que cierra el cambio 3.
- Los diálogos de Clavero con propiedades por defecto (`Components.kt:263`) se encogen con el teclado. La parte 4 decide si los que lleven campo propio cambian eso.
- La ventana antigua como control solo sirve en Android 13.

## Revisión Doctor Rust PhD

- Nada en `nucleo/` ni en el puente. El texto anterior a la pérdida se conserva en todas las pasadas.

## Textos para el Abogado Digital (revisión final)

- Ninguno ahora.
- Si B11 queda en «el teclado se esconde», va en las notas de la 3.0 con lo que cambia (O-6).
- Si el campo sordo queda como límite con nombre, va en «Lo que no protege» o en las notas, con lo medido.

## Para `progress.md`

- **R39-1 (director):** el veredicto A sigue en suspenso. La causa de la fila 18 es de Android 13 (`View.sizeChange` → `clearFocus` al quedarse el contenido sin alto) y afecta igual al campo de hoy (#203, 3 de 4), así que C deja de ser salida para esta causa. Se levanta con B11 medido, el campo sordo de la #202 explicado o descartado, el contraste de borde a borde, el test forzado en el repositorio y las repeticiones de R39-6.
- **R39-2:** la app de prueba va de borde a borde, como Clavero. La ventana antigua queda en Android 13 como control que debe fallar (al menos 3 «sin alto» en 30); casos intercalados; el criterio es el contador de la causa.
- **R39-3:** tres cambios en el campo, uno por commit: esconder el teclado al perder el foco sin que lo tome nadie (B11), lecturas nulas en la conexión retirada, y pedir otra conexión al tocar un campo con foco y sin ella.
- **R39-4:** el campo sordo bloquea solo si es del campo. Se mide en la pasada 1, sin reabrir la pantalla, con toques, tamaño de la vista y tres curas en orden.
- **R39-5:** los diálogos se miden ahora (10 veces en 13 y en 16). No bloquean salvo que falle B11 o haya campo sordo. Puertas para la parte 4: cada tipo de ventana con campo propio, y ningún campo en un diseño que lo deje sin alto con el foco.
- **R39-6:** pasada 1, de medida, solo Android 13 (30 parejas y 10 del diálogo). Pasada 2, de cierre: Android 13 con 60 de borde a borde, 20 de control y 10 del diálogo; Android 16 con 30 y 10; y la pasada entera en las dos. No bloquea la parte 2 ni el comienzo de la 3.
