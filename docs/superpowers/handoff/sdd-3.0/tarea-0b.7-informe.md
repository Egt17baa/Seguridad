# Clavero 3.0, parte 0 bis, tarea 0b.7: teclas, copiar y cortar, y Gboard (B4, B5, B7, R-24 y H-8)

22-12-2026. El guion está escrito y probado con un `adb` falso. **En un Android de verdad no se ha ejecutado:** todo está sin medir hasta que corra `emulador-campo`. Va también, en su propio commit, el arreglo del fallo de la CI #183.

## Qué se ha hecho

- **`campo-gboard.sh`**, tres veces cada medida, con un resumen final que dice la medida, el campo y cuántas veces falló:
  - B4: ocho órdenes de copiar o cortar, seis de ellas por `adb` y por el teclado de prueba (14 en total). Antes, el control en «Buscar»: la que allí no cambia el portapapeles se quita y se dice. Después, el menú de la pulsación larga, que solo puede tener «Pegar» y «Vaciar»;
  - B7: escribir, Retroceso e Intro con `adb`, y a qué campo pasa el foco;
  - flechas, Inicio y Fin, y «´» con vocal, dos veces y con «b»;
  - H-8, de dos maneras (abajo);
  - Gboard en español, que el guion comprueba o pone (reinicia el emulador): «casa», «ñ» tocando «N, tilde», «7», borrar dos veces, pegar y otra letra; un retroceso sobre «x😀»; deslizar sobre borrar y sobre el espacio; lo que el campo pide a Gboard y las palabras de su tira.
- **`campo.sh`**: lo que comparten los dos guiones del campo, sacado de `campo-contrato.sh`.
- **`reinicia_en_espanol`** pasa de la sonda a `comun.sh`; la usan las dos.
- **`emulador-campo`**: el paso nuevo, y él y la sonda corren aunque el anterior acabe en rojo (el trabajo sigue en rojo). El límite sube de 120 a 190 minutos.
- **La variante** tiene órdenes nuevas al teclado y a la pantalla. El plan las lista.

## Es puerta y se apunta

| Es puerta (rojo si falla) | Solo se apunta |
|---|---|
| B4, B5 y B7 | Flechas arriba y abajo, y todas en «De hoy» |
| Izquierda, derecha, Inicio y Fin en «Propio»: la letra siguiente va al final | Teclas muertas, en los dos campos |
| Tras deslizar, el foco no cambia de campo; si el texto sigue igual, un borrado quita justo una letra | Qué deja cada deslizamiento |
| R-24, la parte de la app; H-8 | Palabras de la tira; «x😀» en «De hoy» |

**R16-15.** El campo cuenta los borrados y retrocesos que llegan con una composición abierta. La línea sale siempre. Si hay alguno, dice «VUELVE AL DIRECTOR (R16-15)», **sin poner el trabajo en rojo**: hay que leerla.

**R16-16.** Si un retroceso sobre «x😀» deja «Propio» vacío, B5 falla y nombra el arreglo.

## H-8, por su nombre

Con un teclado de verdad no se puede provocar a voluntad: depende de una carrera. Se provoca de dos maneras, y cada una comprueba antes que esa misma tecla, por esa misma conexión, sí escribe mientras está en uso:

1. **Por el teclado de prueba**, que guarda la conexión y la usa tras cambiar de campo. Android puede pararla antes de que llegue a la app, así que un «bien» aquí no prueba la guarda del campo.
2. **Dentro de la app**, por una conexión del campo guardada. Ahí solo puede pararla el campo: es la que la prueba.

## El fallo de la CI #183

**Causa, probable y sin confirmar:** Android registra un teclado a partir de un aviso que llega después de que acabe `adb install`, y el guion lo usaba enseguida. La CI lo dirá.

- **El identificador es correcto** (confirmado con `aapt2` en el APK): la clase `app.seguridad.pruebacampo.TecladoDePrueba` no cuelga del paquete `io.github.egt17baa.seguridad.pruebacampo`, así que Android lo escribe con la clase entera, como el guion. El servicio, su permiso, su acción y sus metadatos están en el manifiesto del APK.
- **`pon_teclado`** (`comun.sh:182`) espera hasta 90 s a que esté en `ime list -a -s`, lo activa y lo pone, con reintentos. Cada paso se da por hecho cuando lo dice Android (`ime list -s`, `default_input_method`), no por el código de salida de `ime`.
- **Si falla**, dice el paso, si está en la lista, cuál está puesto, si el paquete está instalado y se ve su servicio, y qué respondió `ime`.
- **Otros pasos con el mismo problema**, arreglados: Gboard tras reiniciar (antes se pedía una sola vez), la vuelta al teclado de prueba en la fila 18, abrir la pantalla recién instalada y el teclado que deja una instalación anterior. En la sonda, `prepara_gboard` usa ya la misma espera.

## Rojo y verde, confirmado

- `unaTeclaBajaYSube` y `cuentaLoQueHaceElTeclado`: en rojo antes del código. `elContenidoNuncaEsUnaCadena` paró un `joinToString` en `LogicaDelCampo`: las cuentas salen ahora como números.
- `theEmulatorJobIsManualReadOnlyAndHasItsControls`: en rojo antes del paso nuevo.
- Los dos casos del teclado (`ime_tarda`, `ime_nunca`): con el guion anterior daban el mismo mensaje que la CI #183.

### Los guiones, con un `adb` falso

El doble hace de app, de teclados y de Android. Prueba que el guion ve cada fallo y cómo lo cuenta, no cómo se portan Android ni Gboard.

| Provocado | Lo que dice `campo-gboard.sh` |
|---|---|
| Nada | Salida 0 |
| El propio deja copiar | 34 fallos de B4, cada uno con su orden |
| Intro no pasa de campo | B7 en «Propio», Intro |
| La flecha izquierda cambia de campo | Tecla izquierda en «Propio» |
| El menú tiene «Copiar» | B4, el menú, oculto y con «Ver» |
| Gboard no borra en el propio | B5 y los dos deslizamientos |
| Gboard borra con una composición abierta | Salida 0 y «VUELVE AL DIRECTOR (R16-15)» |
| La tecla tardía escribe, por el teclado o en la app | H-8, cada una por su nombre |
| Deslizar cambia de campo | «el foco ha cambiado» |
| Falta la marca de no aprender | R-24, con los números |
| No hay tecla «ñ» | «no se ve la tecla «ñ»», con las teclas de la fila y el nombre de la de borrar |
| El sistema no queda en español | «Gboard: SIN MEDIR» y rojo |
| El teclado tarda en salir en la lista | Salida 0, también en `campo-contrato.sh` |
| El teclado no sale nunca | El paso «ver», «en la lista de Android, no» y la respuesta de `ime`, en los dos guiones |

`campo-contrato.sh`, con lo común ya fuera: salida 0 sin fallos, y sigue viendo el de la fila 17.

### La suite

Una vez, sobre el código de `23cfe607`: app 3 146, pruebaAbort 15, pruebaCampo 50 y jvm-check 3 010, con 0 fallos. `lintDebug` y `lintPruebaCampo`, 0 errores. `check-cabeceras.sh`, licencias y *assets*, bien. Después solo cambió una frase del README.

## El APK publicado no cambia

`git diff --stat 2ad224a0 -- app/src/main nucleo gradle app/build.gradle.kts` está vacío. Todo el código de la app está en `app/src/pruebaCampo`.

## Lo que solo puede decir la CI

- Que el arreglo de la #183 basta, y todas las medidas.
- Si `input keycombination` llega a la app, si Alt+E da «´» en el teclado virtual y cómo se llama la barra espaciadora en Gboard (si no es ningún nombre de la lista, se busca la tecla más ancha de abajo).
- El tiempo. El paso de Gboard tiene 75 minutos; calculo unos 40, sin medir.
- Android 9: `campo-gboard.sh teclas` da salida 0 con el doble; no lo llama ningún trabajo hasta su tarea.

## Desvíos del plan

- El límite del trabajo y el orden: contrato, Gboard y sonda. La sonda corre así con el sistema ya en español; sus textos no dependen del idioma (leído, no ejecutado).
- Tras deslizar se escribe «ñ» y no «a», para distinguirla de las letras de «casa».
- La «x😀» entra pegada, no con el teclado de emojis de Gboard, que puede no ofrecerlos en una contraseña.
- Si «De hoy» sustituye la palabra elegida al pegar, se apunta y no es un fallo: la pulsación larga puede elegirla.

## Revisión experto-seguridad-cripto

- Ninguna pantalla, volcado ni texto sale al registro: solo longitudes, cuentas y nombres fijos. Un texto que no está en la lista es «otra cosa (N unidades)» (`emulador.py:208`), y una opción de menú desconocida, «otra opción» (`emulador.py:219`).
- La respuesta de la app se filtra antes de imprimirse (`campo.sh:34`). La de `ime` solo lleva identificadores de teclados y se corta a 200 caracteres.
- B4 no vale sin su control: si ninguna orden copia en «Buscar», el guion para (`campo-gboard.sh:105`).
- Las cuentas son seis números (cuatro hasta la CI #185), sin contenido, y se ponen a cero al leerlas (`LogicaDelCampo.kt:51`).
- Los textos de prueba son inventados. `FLAG_SECURE` no se toca. La imagen de Google no se guarda.

## Revisión Ingeniero Móvil Senior

- El estado del teclado se lee de Android y no del código de salida (`comun.sh:182` y `:209`).
- La conexión vieja dentro de la app sale de `onCreateInputConnection` (`PruebaCampoActivity.kt:104`). La respuesta de `vieja` no dice nada, porque `BaseInputConnection.sendKeyEvent` devuelve siempre `false`: lo dice el texto de los campos.
- Las teclas se envían como bajar y subir (`OrdenesDePrueba.kt:88`).
- Riesgo que queda: las coordenadas de las teclas de Gboard se leen al tocar el campo. Si Gboard cambia de tamaño a mitad, las siguientes caen en otra tecla y la medida falla como «otra cosa».

## Revisión Doctor Rust PhD

- `nucleo/` no cambia. No hay `unsafe`, función del puente ni dependencia nueva.
- R16-16 se mide aquí. Si Gboard cuenta el par de «😀» como dos borrados, el arreglo no se hace en esta tarea.

## Textos para el Abogado Digital (revisión final)

- Ninguno se publica con la app. `README.md:161` describe el trabajo de la CI y dice «el teclado de la imagen», sin nombrar ninguna app.
- En ningún texto se escribe que Gboard respete la marca de no aprender: solo lo que el campo pide.

## Después de la CI #185: la ronda

Gboard (B5), H-8 y lo que el campo le pide (R-24): bien, 3 de 3. No escribe en composición en «Propio», así que R16-15 no vuelve al director. Lo medido está en `0bis-medidas.md`.

1. **B4, el menú repetido: era del guion.** `uiautomator dump --windows` escribe cada ventana flotante dos veces, una dentro de la ventana de la app y otra suelta (`AccessibilityNodeInfoDumper.dumpWindowRec`, leído en AOSP). El guion cuenta ahora cada ventana una sola vez, por su `id`: dos menús de verdad seguirían saliendo repetidos y serían un fallo.
2. **B7, Intro en «De hoy».** Se quita `ConIntro`, el añadido de la 0b.5: no pasaba de campo (no he averiguado por qué) y hacía que «De hoy» no fuera el campo de hoy. El guion espera que Intro lo deje donde está y lo llama «Control de B7». B7 juzga solo «Propio».
3. **H-3.** «Propio» se queda también con arriba y abajo, con el cursor al final, y el guion lo exige. No es igual que «De hoy», donde arriba lleva el cursor al principio: aquí el cursor solo puede estar al final.
4. **Los límites:** el trabajo, 120 minutos; el contrato, 30; Gboard, 40. La #185 tardó 34 en total, con 14 y 16 en esos dos pasos.
5. «VUELVE AL DIRECTOR (R16-15)» sale también como aviso de Actions, sin poner el trabajo en rojo.

**Rojo antes:** la autoprueba de `emulador.py`, `loQueArregloLaRevision`, `losControlesSonLosDeLaApp` y `cuentaLoQueHaceElTeclado`. Con el `adb` falso, que ahora repite el menú como Android: sin fallos, salida 0; con dos menús de verdad, falla B4; si la flecha abajo sale del campo, falla esa tecla.

## Para el director: deslizar sobre la tecla de borrar

**Lo que pasa hoy.** En «De hoy», el gesto lo borra todo. En «Propio» no borra nada, y la letra siguiente va bien. Quien use el gesto lo notará.

**Lo que se ha visto de Gboard.** Pide otro sitio del cursor 21 veces en las tres vueltas, y todas se rechazan. Ese número suma los gestos sobre borrar y sobre el espacio, así que no dice cuántas son de cada uno. Como después no falta ni una letra, tras el rechazo no llega ningún borrado normal. Encaja con «elige hasta el final y escribe un texto vacío encima», que es lo que probó la revisión (H-4), pero **eso es una deducción**. La próxima CI lo dirá: el guion apunta, para cada gesto, cuántos sitios pide Gboard, cuántos eligen hasta el final y cuántos textos vacíos manda. Solo son cuentas; el campo se porta igual.

**¿Se puede admitir sin abrir una lectura?** Sí, si las cuentas confirman esa secuencia. Bastaría esto:

- aceptar solo una selección que **acabe en el final** y guardar cuántas unidades abarca; las que acaban antes se siguen rechazando;
- lo siguiente que escriba el teclado, aunque sea vacío, sustituye esas unidades; Retroceso las borra;
- cualquier otra orden, un cambio de foco, de conexión o de texto, o pedir el sitio del final, la anula sin borrar nada;
- nunca se parte un par, y las seis lecturas siguen dando nada. Al teclado solo se le devuelven los sitios que él mismo pidió, y la longitud ya la conoce.

**Los riesgos.** El peor es borrar de más: una selección olvidada haría que la letra siguiente sustituyera la contraseña. Por eso tiene que verse en pantalla y anularse con cualquier otra cosa. Además hay que cambiar el contrato (el cursor deja de estar siempre al final), avisar a la accesibilidad de lo elegido y añadir filas a B1. Copiar y cortar seguirían cerrados.

**Mi recomendación:** esperar a las cuentas de la próxima CI. Si confirman la secuencia, hacerlo en la parte 4, con sus tests, y no en el prototipo: hay otras maneras de borrar («Vaciar» y mantener pulsado borrar, esta última sin medir). Si Gboard no elige hasta el final en «Propio», porque no puede leer el texto, esto no serviría y se queda como una diferencia conocida.
