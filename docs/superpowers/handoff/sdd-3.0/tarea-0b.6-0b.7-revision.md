# Revisión de las tareas 0b.6 y 0b.7

De `1d7936c8` a `5181f81f`, con el repaso de la ronda `1d7936c8`. Registro verde: CI #188, `ci-51216464283-158210889580.log`. No he mirado lo que hay sin confirmar de la 0b.8.

## Veredicto

**Aprobadas con cambios.** Sin Críticos, Altos ni Medios: ocho Bajos y tres Info. Ninguno pide repetir la #188 para dar por medidos B1 a B5, B7 y R-24.

- **Antes de cerrar la 0 bis:** R-1, R-2, R-3 y R-5. Son de los guiones, del campo y de los documentos.
- **Escritos en la parte 4:** R-1 y R-4, si allí se reutiliza `TurnoDelTeclado`.
- **Para el director:** R-6. Las cuentas de Gboard no confirman la deducción sobre el gesto de borrar.

### Qué demuestra el registro

| Criterio | Lo que hay en la #188 | ¿Lo demuestra? |
|---|---|---|
| B1 | 16 de 16, 3 de 3, y las filas 17 a 22 en «Propio», 6 de 6. Cada paso se compara por longitud y SHA-256 (`emulador.py`, `juicio`) | Sí. El rojo anterior muestra que el guion falla de verdad: fila 18, 4 unidades en vez de 5, y arrastra las tres siguientes |
| B2 | `0x81 / 0x3000005` y `0x12 / 0x3000006`, sin texto inicial. Control: «De hoy sin marca» no pide la marca | Sí. Además se comprueba que el editor leído es el de ese campo (`campo-contrato.sh:127`) |
| B3 | «De hoy» deja leer 10 de 10; «Propio», 0 | Sí. Una conexión muerta daría `null` y «sin respuesta», no cinco ceros (`OrdenesDePrueba.kt`, `lineaDeLecturas`) |
| B4 | 12 órdenes con control en «Buscar»; menú «Pegar, Vaciar» | Sí, con el matiz de R-3 |
| B5 | 3 de 3, con teclas de Gboard tocadas | Sí |
| B7 | 3 de 3. «De hoy» se queda en el campo con Intro | Sí |
| R-24 | `0x81 0x3000005` | Sí: es lo que el campo pide, no lo que hace Gboard |
| R16-15 | 0 composiciones, 0 borrados, 0 retrocesos y 21 sitios rechazados | Sí. Los 21 cuadran: 3 por el gesto de borrar (1 × 3) y 18 por el de espacio (6 × 3) |
| H-8 | Por el teclado y en la app, 3 de 3 | La vía de la app es la que prueba el campo. La del teclado la puede parar Android antes, y el informe ya lo dice |

**Lecturas tardías:** 0 en los dos guiones. Las vueltas duran casi lo mismo: 29 a 30 s cada una en «Propio» y 203 s las de teclas segunda y tercera. Eso apunta a que no hubo recuperaciones calladas, pero es una deducción (R-2).

## Hallazgos

### R-1 (Bajo; en la parte 4, puerta). «Vaciar» no retira la conexión: una orden tardía puede devolver el texto borrado
- **Dónde:** `CampoSecretoView.kt:190-194`. `vaciar()` borra y pide `restartInput`, pero la conexión vieja sigue al mando hasta que Android la cierre o escriba la nueva.
- **Escenario:** el teclado compone «clave», se vacía el campo y llega un `setComposingText("clavero")` que ya estaba en camino. El campo queda con «clavero».
- **Evidencia:** lo ejecuté con el código real de `TurnoDelTeclado`, `LogicaDelCampo` y `LoteDeCambios`, y un búfer falso. El resultado es `clavero`. Si además la conexión nueva escribe «n» antes de que se cierre la vieja, `claveron`.
- **Alcance:** aquí la ventana es de milisegundos. Importa si en la parte 4 el bloqueo vacía el campo sin soltarlo. Con `soltar()` no pasa: ninguna de las dos conexiones escribe y el texto queda vacío (también ejecutado).
- **Arreglo:** `turno.retiraTodos()` antes de vaciar, y después `restartInput`. Con un test: orden por la vieja tras vaciar → texto vacío. En la parte 4, que el bloqueo use `soltar()` o retire antes.

### R-2 (Bajo). Las recuperaciones de `enfoca` no se cuentan
- **Dónde:** `campo.sh:131-150` pone `recuperado`, pero solo lo leen `una_fila` y `retoma`, a través de `como_vuelve` (`campo-contrato.sh:69`). No lo miran las llamadas de `campo-contrato.sh:151`, `:158` y `:161` ni `listo` en `campo-gboard.sh:71`.
- **Escenario:** un campo sordo como el de la fila 18 se arregla tocando otro campo. `campo-gboard.sh` lo recuperaría en `listo` y saldría verde. La segunda mirada de `b7` (`campo-gboard.sh:179`) y los reintentos de `enfoca_g` tampoco se cuentan.
- **Arreglo:** un contador de recuperaciones en la línea «Lecturas:». En «Propio», que tocar otro campo para recuperarlo sea un `fallo`.

### R-3 (Bajo). B4 no comprueba que la orden de copiar llegue a «Propio», ni que «Ver» esté puesto
- **Dónde:** `campo-gboard.sh:96-101` (todo con `|| true`) y `:127` (`pide "$ver" || true`).
- **Escenario:** si la orden se pierde, el portapapeles sigue en «prueba» y el texto no cambia, que es justo lo que se da por bueno. El control solo prueba que llega en «Buscar». El foco sí se comprueba justo antes, con `listo` y `escribe`, así que el riesgo es pequeño.
- **Arreglo:**
  - que un fallo de `adb` sea `fallo`;
  - tras las órdenes `tecla` o `menu` del teclado, exigir que haya respuesta. Un «rechazado» de `menu` en «Propio» es lo correcto;
  - exigir `hecho` en `pide ver`;
  - al final, escribir una letra por la misma vía y ver que entra.

### R-4 (Bajo). Una conexión pedida y no usada quitaría el sitio a la buena si llegara a escribir
- **Dónde:** `TurnoDelTeclado.kt`, `usa`: la primera orden de cualquier pase no retirado toma el mando.
- **Evidencia:** ejecutado. Con A al mando y C pedida y tirada, una orden por C entra y A queda sorda (`abX`).
- **Alcance:** en Android 16 no debería pasar: `startInputInner` abandona la conexión tirada antes de envolverla para el teclado. Lo leí en AOSP; no está medido en otras versiones ni en móviles de fabricante. El guion de H-8 en la app sí provoca este caso, y por eso necesita su `reinicia` (`campo-gboard.sh:248`).
- **Menor, mismo sitio:** `pedidos` crece con cada conexión tirada hasta que se pierde el foco.
- **Arreglo:** decirlo en el KDoc y repetir la fila 18 en Android 9 y en un móvil. No cambiaría la regla ahora.

### R-5 (Bajo). `0bis-medidas.md` se quedó en las CI #184 y #185
- **Dónde:** `0bis-medidas.md:7-32`. Aún dice «sin medir» de B2 y B3 en «Propio», y de las filas 19 a 22 y los avisos. También «se repite» de B1, B4 y las flechas.
- **Arreglo:** pasar todo a la #188 (`5181f81f`), con las cuentas por gesto de R-6.

### R-6 (Bajo, para el director). Las cuentas no confirman la deducción sobre el gesto de borrar
- **Qué decía el informe:** `tarea-0b.7-informe.md`, «Para el director», deduce que Gboard «elige hasta el final y escribe un texto vacío encima».
- **Qué dice la #188:** 1 sitio pedido, que llega hasta el final, y **0 textos vacíos**, 3 de 3. La primera mitad se confirma; la segunda, no.
- **Consecuencia:** no se sabe qué mandaría Gboard si el campo aceptara la selección. La condición que puso el propio informe para hacerlo en la parte 4 («si confirman la secuencia») no se cumple.
- **Recomendación:** dejarlo como diferencia conocida. Si se quiere el gesto, medir antes con un prototipo que acepte la selección. El rechazo no confunde a Gboard: la letra siguiente va al final y borrar después funciona, así que tampoco hace falta `restartInput`.

### R-7 (Bajo). El filtro de respuestas deja pasar letras
- **Dónde:** `campo.sh:34`, `[0-9a-zñóíá -]*`. El comentario dice que así nada más llega al registro. Probado: `data="casa secreta"` pasa.
- **Alcance:** hoy no se filtra nada. Las respuestas del código son cuentas y frases fijas (`OrdenesDePrueba.kt`, `PruebaCampoActivity.kt`), y los textos son inventados. Pero el filtro no es la barrera que dice ser, y `WorkflowHardeningTest` lo fija así.
- **Arreglo:** una lista cerrada de frases más el formato de números, o corregir el comentario.

### R-8 (Bajo). El resumen de B5 puede decir «bien» sin haber medido
- **Dónde:** `campo-gboard.sh`, `bien_en`, que busca los fallos por prefijo.
- **Escenario:** si `enfoca_g` falla, el fallo se llama «Gboard en «Propio»» y no empieza por «B5». Probado con ese fallo: imprime «B5: bien, 3 de 3 veces». Basta con que una vuelta haya leído las cuentas.
- **Alcance:** el paso sale rojo igual por `cuenta_fallos`. En la #188 no ocurrió.
- **Arreglo:** contar las vueltas medidas, o tratar «Gboard en» como fallo de B5.

### Info
- **I-1.** «De hoy» acaba en 3 unidades y no en 5 en la fila 17 (`restartInput` con una composición abierta). Encaja con que pierde lo que se componía, pero el registro no da el texto. Es del campo publicado hoy y no de estas tareas; conviene apuntarlo en la parte 4.
- **I-2.** «Palabras de la tira»: 0 también en «Buscar». No prueba nada; bien dicho en el informe.
- **I-3.** Si la conexión vieja se cierra con un lote abierto, el aviso pendiente se descarta (`lote.olvida()`; ejecutado: 0 avisos y texto correcto). El teclado nuevo puede tener una posición atrasada hasta el cambio siguiente. No se pierde texto.

## El arreglo de la conexión

| Punto | Estado |
|---|---|
| H-1, conexión nueva a mitad de composición | **Cerrado.** Filas 17 y 18 en el emulador. Ejecuté además dos conexiones vivas, una orden tardía de la vieja antes y después de que escriba la nueva (`abcdef` en los dos casos) y un turno nuevo sobre el mismo búfer, como tras un giro (`abcde`) |
| H-2, volver al mismo campo | **Cerrado por código y test** (`CampoSecretoView.kt:276`). En el emulador es de la 0b.8 |
| H-8, orden por la conexión vieja | **Cerrado.** Al perder el foco se retiran todas, también las no usadas |
| Cambio de teclado | **Cerrado**: fila 18, 3 de 3, roja antes del arreglo |
| Borrado con una conexión pendiente | Con `soltar()`, bien. Con `vaciar()`, R-1 |

`finishComposingText` como primera orden de la conexión nueva devuelve `false` y no termina la composición vieja. No se pierde nada: la termina la primera escritura o el cierre de la vieja.

## Repaso de la ronda `1d7936c8`

- **H-1, H-4 y H-8:** cerrados, con prueba en el emulador (17, 18, 19 y llegada tardía). H-1 y H-8 los cambió después `77bf7e1d`, y siguen cerrados.
- **H-3:** cerrado, ahora con las seis teclas exigidas y medidas en «Propio».
- **H-2, H-5, H-6, H-9 y H-10:** cerrados por código y por test. Lo que ve la accesibilidad es de la 0b.8 y la memoria, de la 0b.9.
- **H-7:** cerrado. `comprobar-dex.sh` da código 2 sin mapping o con uno ajeno, con `ComprobarDexTest`. No mira los `assets`, y lo dice.

## Fugas y APK publicado

- **Registro:** he leído las líneas de los dos guiones en la #188. Solo hay longitudes, cuentas, nombres fijos y valores de editor. «Clavero-93» y «casaprueba» no aparecen en todo el registro.
- **Artefactos:** `emulador-campo` no sube ninguno, y `WorkflowHardeningTest` lo exige.
- **Receptores:** piden el permiso `DUMP`. El teclado solo lo puede enlazar Android (`BIND_INPUT_METHOD`) y solo escribe en campos de su paquete.
- **APK publicado:** el código está solo en `app/src/pruebaCampo`; `app/src/main` no cambia en este rango. `build` y `build-firma` comparten los pasos y pasan `comprobar-dex.sh` y `check-manifest.sh --release`. El AAB de `play-bundle` solo pasa el del manifiesto; no lo veo necesario, porque sale de la misma fuente.

## Para la 0b.8 y la 0b.9

- Contar las recuperaciones (R-2) antes de medir el foco: H-2 trata justo de un campo que se queda sordo.
- «Vaciar» del menú con una composición abierta, y escribir después: solo lo nuevo.
- La fila 18 también en la pasada de Android 9.
- En un móvil de verdad: el teclado del fabricante, cambiar de teclado con su botón y mantener pulsado borrar.

## No comprobado

- No he lanzado Gradle, la CI ni el emulador. De los tests del repositorio solo ejecuté `emulador.py autoprueba`, en verde. Mis pruebas del turno usan un búfer falso en la JVM, no el núcleo ni una `View`.
- El comportamiento de `InputMethodManager` es lectura de Android 16; no de Android 8 a 15.
- El APK de la #188 no lo he abierto.
- B6, B8, B9 y B10 son de otras tareas.

## Revisión experto-seguridad-cripto

- Lo único con efecto sobre un secreto es R-1: tras vaciar, una orden en camino puede volver a escribirlo. Hay que cerrarlo antes de que el campo proteja contraseñas reales.
- El teclado no relee nada (B3), con un control que demuestra que la lectura funciona. Copiar y cortar no sacan nada por las 12 vías probadas; Mayús+Supr queda fuera porque no copia ni en el control.
- Ninguna salida lleva el texto del campo. El filtro del guion es más ancho de lo que dice (R-7).
- No cambia ningún formato, permiso de la app publicada ni primitiva.

## Revisión Ingeniero Móvil Senior

- Dar el mando con la primera orden, y no al pedir la conexión, es correcto para cómo Android pide y tira conexiones. La fila 18 pasó de rojo a verde con ese cambio.
- Al perder el foco o quitar la vista se retiran todas (`CampoSecretoView.kt:108` y `:279`). El campo no guarda una vista tras el giro.
- Los límites tienen holgura: 311 s de 30 minutos y 998 s de 40.
- El guion espera por lo que dice Android y no por el código de salida de `ime` (`comun.sh`, `pon_teclado`). Quedan R-2, R-3 y R-8.

## Revisión Doctor Rust PhD

- `nucleo/` no cambia en este rango: ni `unsafe`, ni funciones del puente, ni dependencias.
- Un búfer soltado rechaza las órdenes y la lógica devuelve `false` sin lanzar nada. Lo ejecuté con el búfer falso que imita ese contrato, no con la `.so`.

## Textos para el Abogado Digital (revisión final)

- «Teclado de prueba de Clavero (no usar)», solo en la app de prueba (`app/src/pruebaCampo/res/values/strings.xml`).
- README, líneas de `emulador-campo`: dice «el teclado de la imagen», sin nombrar ninguna app.
- Ningún texto revisado afirma que Gboard respete la marca de no aprender: solo lo que el campo pide. Que siga así al pasar las medidas de la #188.
