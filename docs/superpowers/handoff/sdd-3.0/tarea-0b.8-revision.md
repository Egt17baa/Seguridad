# Revisión de la tarea 0b.8 y de la ronda de la 0b.6 y la 0b.7

`af319226` y `490f5f9e`, leídos en una copia de `23f1d4a1`. No he escrito en el árbol.

## Veredicto

**El código del campo: aprobado, con cambios Bajos. La 0b.8 no se puede cerrar todavía.**

- **B8, B9 y B10 están en rojo.** El paso de `campo-pantalla.sh` de la CI #190 (trabajo `158350379649`) **falló** a los 13 minutos (06:19:00 a 06:32:23 UTC). **No sé qué medida**: GitHub no da el registro hasta que acaba el trabajo, que seguía con Gboard. Hay que leerlo antes de dar nada por medido.
- **B1 a B3 siguen en verde con la ronda:** el paso del contrato pasó en la #190. También `build`, `jvm-check`, `nucleo`, `prueba-campo`, `prueba-abort`, `emulador` y `emulador-16k`.
- **Hallazgos:** ningún Crítico ni Alto, un Medio (S-1), cuatro Bajos y tres Info. S-1 y S-2 son verdes posibles sin haber medido. Conviene arreglarlos antes de lanzar otra CI.

## Hallazgos

### S-1 (Medio). La medida de los eventos puede salir en verde con una fuga, y la fuga cuenta como control bueno
- **Dónde:** `emulador.py`, `cuenta_eventos`, y `campo-pantalla.sh:99-118`. Un solo archivo recoge lo de «Propio del diálogo» y lo de «De Android», y se separan por la marca `Password: true`. Solo se miran los eventos de texto y de selección.
- **Evidencia, ejecutada con la función real:**
  - un evento bueno más otro con «Clavero-93» **sin** la marca da `(1, 0, 2, 0, 1, 1, 0)`: cero malos, y el que filtra pasa por el control «lleva el texto»;
  - un evento bueno más un `TYPE_ANNOUNCEMENT` con «Clavero-93» da `(1, 0, 2, 0, 0, 0, 0)`: no se ve.
- **Alcance:** leyendo el código, hoy el campo no filtra nada (véase abajo). Falla la prueba, y B8 es la puerta que lo tiene que demostrar.
- **Arreglo:** dos escuchas o un corte entre los dos campos. En la parte del propio, ningún evento de la app, **de cualquier tipo y con o sin la marca**, puede llevar en `Text`, `BeforeText` o `ContentDescription` algo que no sean puntos o nombres fijos. En la autoprueba, los dos casos de arriba.

### S-2 (Bajo). «Órdenes con el campo ya soltado» no comprueba que las órdenes lleguen
- **Dónde:** `campo-pantalla.sh:276-280`, todo con `|| true`.
- **Escenario:** si el teclado pierde la conexión al soltar, las seis órdenes dan «sin campo», no se cae nada y B10 sale bien sin haber medido.
- **Arreglo:** exigir «hecho» o «rechazado» en cada orden, con el `llega` de `campo-gboard.sh` llevado a `campo.sh`. Otra respuesta es «sin medir», y `fallo`.

### S-3 (Bajo). Un lote abierto sobrevive a retirar las conexiones
- **Dónde:** `retiraTodos()` en `TurnoDelTeclado.kt` no llama a `lote.olvida()`. Afecta a `vaciaSinTeclado`, al perder el foco y a `ponerTexto` (`CampoSecretoView.kt:419-423`).
- **Evidencia, ejecutada:** con un lote abierto, poner un texto por la accesibilidad deja al teclado con posición inicial 0, el campo con 6 unidades y **ningún aviso**. Una tecla física después tampoco avisa, hasta la primera orden de la conexión nueva.
- **Alcance:** no se pierde ni vuelve texto. El teclado cree vacío un campo que no lo está. Es raro.
- **Arreglo:** que retirar todas olvide también el lote, con su test.

### S-4 (Bajo). El emulador no prueba la orden tardía de R-1
- **Dónde:** `campo-pantalla.sh:169-179`. Tras «Vaciar» solo escribe por la conexión nueva, así que esa parte pasaría también sin el arreglo de R-1. La orden tardía solo la cubre la JVM (`trasVaciarLoQueVeniaDeCaminoNoVuelve`).
- **Arreglo:** la conexión `guarda` y `vieja` de H-8 ya existe: guardarla, componer, «Vaciar» y mandar `vieja`. El campo tiene que seguir vacío.

### S-5 (Bajo). `vaciaTodo` y «Medir» vacían sin retirar la conexión
- **Dónde:** `PruebaCampoActivity.kt:320` y `CamposViewModel.kt:80` y `:91` llaman a `logica.vaciar()` directamente.
- **Evidencia, ejecutada:** componer «clave», vaciar así y una orden tardía deja «clavero».
- **Alcance:** solo la app de prueba. Pero los guiones limpian con `vacia` (`enfoca`, `limpia_g`), así que podría dar un fallo falso. En la parte 4, dejar `LogicaDelCampo.vaciar()` a mano es repetir R-1.
- **Arreglo:** en la parte 4, que no se pueda vaciar un campo con vista sin pasar por el turno.

### Info
- **S-6.** Con una composición abierta, borrarla entera con Retroceso físico y recibir después una orden en camino la devuelve («clavero», ejecutado). Es la carrera normal entre dos teclados y la conexión sigue siendo válida. No pide cambio; se apunta para la parte 4.
- **S-7.** `listo` recurre a `enfoca`, que vuelve a tocar el mismo campo. Un campo sordo que revive así no cuenta como recuperado. Solo es fallo si hace falta tocar otro. Sugiero contarlo aparte cuando ya era el campo con el foco.
- **S-8.** El patrón ` reason=[456] ` de los cierres solo se ha probado con el `adb` falso. El control demuestra que hay registro, no que un cierre de verdad se reconozca. Una línea de ejemplo en la autoprueba lo mejora.

## R-1: caminos por los que podría volver el texto

| Camino | Resultado |
|---|---|
| «Vaciar» del menú: orden por la vieja, por una pedida y tirada, y por la vieja después de escribir la nueva | **Cerrado.** Ejecutado: las tres se rechazan y solo queda lo nuevo |
| `ACTION_SET_TEXT` de la accesibilidad | **Cerrado** por la misma vía. Queda S-3 |
| Cambiar de campo o perder el foco | **Cerrado.** Ejecutado: la vieja no escribe y la nueva sigue detrás |
| Girar | **Cerrado** por código: `quitar()` retira todas y la vista nueva tiene otro turno. En el emulador, pendiente del registro |
| Bloquear | El prototipo no tiene bloqueo. Con `soltar()`, ninguna conexión escribe (ejecutado). Es puerta de la parte 4 |
| La ventana pierde el foco sin que lo pierda la vista (persiana, diálogo) | La conexión sigue viva y una orden tardía escribe. Aquí es correcto, porque no se ha borrado nada. En la parte 4, si bloquear coincide con esto, hay que soltar y no solo tapar |

También busqué si retirar las conexiones con la ventana sin foco deja el campo sordo. Leyendo AOSP (Android 16), el sistema vuelve a pedir la entrada al recuperar el foco; no lo he medido.

Pruebas propias: código real de `TurnoDelTeclado`, `LoteDeCambios` y `LogicaDelCampo`, con un búfer falso en la JVM.

## Lo que recibe la accesibilidad

Leído en `CampoSecretoView.kt`; no he encontrado ninguna fuga.
- **Nodo:** nombre, puntos y selección al final. El texto no se lee: solo se cuenta.
- **Eventos:** `isPassword` siempre, puntos en `text` y en `beforeText`, y cuentas en puntos de código.
- **Con «Ver»:** el nodo y los eventos no cambian; siguen siendo puntos.
- **Descripción:** el campo no pone ninguna.
- **Longitud:** sí se da, en puntos de código (R19-1). Está decidido.
- **Acciones:** añade pegar y poner; ni copiar ni cortar.
- **Autorrelleno y captura de contenido:** excluidos (`:85-86`). No guarda estado (`:83`).

## El APK publicado

`app/src/main`, `nucleo`, `gradle` y `app/build.gradle.kts` no cambian entre `1d7936c8` y `23f1d4a1`. Lo nuevo está en `app/src/pruebaCampo`. `comprobar-dex.sh` corre en `build`, que está en verde en la #190. `emulador-campo` no sube artefactos.

## La ronda anterior

| | Estado |
|---|---|
| R-1 | Cerrado en el campo. Falta S-4 en el emulador |
| R-2 | Cerrado, con el matiz de S-7 |
| R-3 | Cerrado: la orden tiene que llegar, «Ver» tiene que responder y una letra por la misma vía tiene que entrar |
| R-4 | Cerrado: KDoc, y una cuenta en vez de una lista |
| R-5, R-6 | Cerrados. R-6, con R22-1 y R22-2 |
| R-7 | Cerrado: lista cerrada, con autoprueba |
| R-8 | Cerrado |

## Los cinco desvíos

1. **«De Android» como control: aceptado.** Es razonable que Compose calle si solo escucha `uiautomator`. Pero mezclarlo en el mismo archivo es lo que causa S-1.
2. **Autorrelleno sin puerta: aceptado.** Sin un servicio puesto no prueba nada. La garantía es el ajuste de la vista. Propongo apuntarlo para un móvil con un servicio puesto.
3. **4 095 unidades: aceptado.**
4. **Microsegundos hacia arriba: aceptado.** Nunca favorece al campo.
5. **El orden y el permiso de TalkBack: aceptado.** La respuesta de TalkBack de la sonda ya no se compara con la de la #185: hay que decirlo al apuntarla.

## No comprobado

- La causa del rojo de `campo-pantalla.sh` en la #190, y cómo acaban Gboard (B4, B5, B7 y R-24) y la sonda.
- No he lanzado Gradle, porque había otro en marcha. De los tests del repositorio solo ejecuté `emulador.py autoprueba`, en verde, antes de S-1.
- Lo que dice TalkBack de viva voz, otros servicios de accesibilidad y Android 8 a 15.

## Revisión experto-seguridad-cripto

- Ningún camino leído saca el secreto por la accesibilidad (`CampoSecretoView.kt:137-150` y `:390-405`). La medida que lo demuestra necesita S-1.
- Tras vaciar por el menú o por la accesibilidad, ninguna conexión anterior escribe (`TurnoDelTeclado.kt`, `vaciaSinTeclado`).
- El archivo de eventos lleva solo texto inventado y se borra (`campo-pantalla.sh:124-125`).
- No cambia ningún formato, permiso ni primitiva.

## Revisión Ingeniero Móvil Senior

- Vaciar, y solo después pedir otra conexión, es el orden correcto. Lo fija `vaciarRetiraAntesAlTeclado`.
- El lote debería caducar junto con las conexiones (S-3).
- «Medir» en `lifecycleScope` se cancela al destruir la actividad. Correcto.
- El límite de 50 minutos sobra por ahora: el paso duró 13, aunque acabó en rojo.

## Revisión Doctor Rust PhD

- `nucleo/` y el puente no cambian. No hay `unsafe` ni dependencias nuevas. `nucleo`, en verde en la #190.

## Textos para el Abogado Digital (revisión final)

- «De Android», solo en la app de prueba.
- La línea del README sobre `emulador-campo` no nombra ninguna otra app.
- Hasta tener B8 y B10 en verde, no escribir «no frena» ni que el campo «funciona con TalkBack».

## Para `progress.md`

- Task 0b.8 (`af319226`) y ronda de la 0b.6 y la 0b.7 (`490f5f9e`): revisadas. El código del campo, aprobado con cambios; **la 0b.8, sin cerrar**. R-1 a R-8, cerrados. Un Medio (S-1: los eventos pueden salir en verde con una fuga), cuatro Bajos (S-2 a S-5) y tres Info. Los cinco desvíos, aceptados.
- CI #190 (`51258754676`): B1 a B3, en verde con la ronda. **`campo-pantalla.sh` (B8, B9 y B10), en rojo**, causa sin leer. Gboard y la sonda, sin acabar al cerrar esta revisión.
- Siguiente: leer ese registro, arreglar su causa junto con S-1 a S-4, y otra CI. S-5 y S-6, a los pendientes de la parte 4.
