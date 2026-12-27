# Ruling R82 (27-12-2026): lo que la app escribe se lee de vuelta en Android de verdad

**En corto**
1. Sí a la regla, y con un test que la vigile: una regla solo escrita se olvida.
2. Falta una prueba importante: **ninguna copia con adjunto hecha por la 3.0 se prueba hoy en ningún Android**.
3. Sí a Android 14 y 15, solo para la ida y vuelta.
4. Barrido ya, en solo lectura y en paralelo. Adelanto cuatro sitios.
5. La regla va al plan, a la skill y a `CLAUDE.md`. Las dos últimas, con el sí del dueño.
6. **No se para ningún carril.** La 3.13 sigue esperando solo a lo de R81. Esto es puerta del tramo 1.

## 1. Por qué se escapó

Tu diagnóstico es correcto. Añado tres cosas:

- **El trabajo que lo habría visto ya existía.** El adjunto del caso D (`subida.sh:361`) cifrado mide 4 613 bytes, justo el tamaño que se rompe. Solo corría en Android 16.
- **En el caso D, el adjunto está en la copia de la 2.1.2.** La bóveda que crea la 3.0 es una nota sin adjunto (`la_30_por_su_cuenta`), igual que sus copias exportada y automática.
- **Se dio por hecho por escrito.** R34 decía que el formato no depende del Android, sin medirlo. Desde ahora, una afirmación sobre la plataforma lleva su medida o dice «sin medir».

**La medida de R81 ya responde** (tu `cinco33.txt`, Android 13, 40 veces por caso; la ejecución acabó cortada, `salida 124`):
- Solo se rompe el **primer** adjunto por orden de id. Si ese mide 400 bytes o menos, ninguno.
- Leída seguida, se pierde también lo que va detrás. Por el directorio central, no.
- En la 3.23 bis se quita «si la medida de R81 lo confirma».

## 2. La regla

**Plan general, «Restricciones globales»:**

> - **Lo que se escribe se lee de vuelta en Android (R82, dueño, 27-12-2026):** todo archivo, texto o ajuste que Clavero escribe para volver a leerlo tiene una prueba de ida y vuelta **en ART**, con el código de la app, en cada Android de la CI.
>   - Con contenido de verdad: vacío, pequeño, de 512 bytes, de varios KB y de cientos de KB; y uno y varios a la vez.
>   - Se compara byte a byte. Si es un archivo, lo lee además otro lector que no es de ese Android.
>   - Se ve antes en rojo, con un fallo puesto a propósito.
>   - Un formato nuevo, o un cambio en quien lo escribe, no se une sin ella. `targetSdk` no sube sin ella en verde en ese Android.
>   - Una afirmación sobre la plataforma lleva su medida o dice «sin medir».

**El test que la vigila, en la JVM y en cada *push*:** `todoLoQueSeEscribeVuelve`.

> Una tabla con cada sitio de `app/src/main` que escribe (`openOutputStream`, `FileOutputStream`, `outputStream()`, `writeBytes`, `writeBytesAtomically`, `writeTextAtomically`, `ZipOutputStream`, `.compress(` y `SharedPreferences`), por archivo y número de veces. Cada uno lleva el nombre de su ida y vuelta o el motivo de no tenerla. Un sitio que no está, o un nombre que la CI no ejecuta, da rojo.

Límite con nombre: no ve lo que escriba una biblioteca por dentro.

## 3. Inventario

| Qué | En ART hoy | Falta | Puerta |
|---|---|---|---|
| `.sgbak` | `copiaIdaYVuelta` (R81), en 13 y 16. Rojo visto en Android 13: 12 de 16 | 14 y 15; otro lector; que cada Android lea las copias reales de la 3.6 | Tramo 1 |
| `.sgbak` de la 3.0 por SAF, con adjunto | **Nada** | Caso D (§4) | Tramo 1 |
| Bóveda y adjuntos en disco, `vaults.json` y ajustes | Android 16, en un proceso nuevo (caso D). En 13, el canario abre y no compara | Caso D en Android 13 | Tramo 1 |
| `SG1:`, `.sgenc`, tarjetas, firmas, mensajes y archivos para un contacto | 13 y 16, en memoria (`PuenteSolo`) | 14 y 15; `.sgenc` y el archivo para un contacto, también por el flujo de Kotlin y en disco | Tramo 1 |
| Imágenes de «Tachar» y HEIC a JPEG | Nada | PNG igual fuera de los recuadros, negro dentro; JPEG, mismo tamaño y dentro negro con un margen | Cierre de la parte |
| QR enseñado y leído | Nada | Pintarlo y leerlo con `QrFromImage`, con «ñ» y un emoji | Cierre de la parte |
| Huella (preferencias y Keystore) | Nada | Ya está en la 3.24, en 13 y 16 | 3.24 |
| Último sitio de cada selector | Nada | No hace falta: si se pierde, no pasa nada | — |

- **No se codifica WEBP.** «Tachar» solo da PNG o JPEG, y «Limpiar foto» quita bloques sin volver a codificar, salvo HEIC. No hay ningún HEIC en los recursos de los tests: si el emulador no lo decodifica, queda como límite con nombre.
- **Releer en la app es solo para las copias** (3.23). Un `.sgenc` no borra nada anterior ni pasa por el `Deflater`.

## 4. Los Android de la CI y el caso D

**Android 14 y 15: sí, solo para esto.** Las imágenes, las que ya arrancaron aquí: `android-34;default` y `android-35;aosp_atd`. Sin canario, campo, FA0-10 ni caso D: el fallo que se busca es de las bibliotecas de Java. El tiempo de más está sin medir.

**Tarea nueva para el plan de la parte 3, tras la 3.6:**

> ### Tarea 3.6 bis: ida y vuelta en ART (R82)
>
> **Archivos:** `src/pruebaAbort`, `scripts/emulador/{ida-y-vuelta,arrancar,subida}.sh`, `build-apk.yml`, `WorkflowHardeningTest.kt`, el test de la tabla.
>
> - [ ] `ida-y-vuelta.sh` sale de `fa0-10.sh` y ejecuta `CopiaIdaYVuelta`, `PuenteSolo` y las respuestas de la plataforma. En 13 y 16, dentro de `emulador`; en 14 y 15, en un trabajo propio.
> - [ ] La copia escrita en cada Android la lee también `python3` en el runner, con el SHA-256 de cada entrada. Cada Android lee las copias reales de la 3.6.
> - [ ] Todo, otra vez con la región `ar-EG`.
> - [ ] `.sgenc` y el archivo para un contacto, por el flujo de Kotlin y en disco.
> - [ ] **Caso D:** la bóveda que crea la 3.0 lleva el adjunto grande, también en la copia automática. Se comparan sus bytes.
> - [ ] **Caso D en Android 13** (`google33`). El adjunto de la 2.1.2 mide ahí 200 bytes, que no dispara su fallo (medido con 100 y 400). Con la 3.23 bis se añade uno grande y se rescata: la prueba a mano de la puerta 4 pasa a la CI.
> - [ ] `todoLoQueSeEscribeVuelve`.
> - [ ] Antes del cierre de la parte: las imágenes y el QR, en los cuatro Android.

**Otros textos del plan:**

- **§8.1, fila nueva:**
  > | Que lo escrito se vuelve a leer | La ida y vuelta en ART, en Android 13, 14, 15 y 16, y el caso D en 13 y 16. La JVM no lo dice |
- **Puerta del tramo 1:**
  > - Ida y vuelta (3.6 bis) en verde en Android 13, 14, 15 y 16, y caso D en 13 y 16, con el adjunto en la bóveda de la 3.0. El barrido de la plataforma, revisado por el director. Un emulador que no arranca se repite; una ida y vuelta en rojo nunca se repite hasta que dé verde: vuelve al director.
- **§8.3:**
  > Ida y vuelta de las imágenes y del QR en los cuatro Android.
- **Plan general, puertas de la etiqueta:**
  > - [ ] **Ida y vuelta en los cuatro Android y caso D en 13 y 16** sobre el código final. En un móvil de verdad, con el APK firmado: exportar una copia con adjuntos y pasarle «Comprobar una copia» (R82).

`subida.sh` no se ha probado nunca en Android 13: el selector puede tener otros textos. Si solo falla el guion, vuelve al director y no frena la puerta él solo.

## 5. El barrido

- **Quién y cuándo:** un subagente en solo lectura, con las skills de siempre, ya.
- **Entrega:** una tabla en `barrido-plataforma.md` con el sitio, qué supone, qué dice la documentación de Android 13 a 16 (también las páginas de cambios de 14, 15 y 16), qué pasa si cambia y su prueba, o «no hace falta».
- **Orden:**
  1. lo que decide borrar, guardar o abrir;
  2. lo que deriva o compara secretos;
  3. lo que solo se enseña.
- **Lista de partida:** la tuya, más `ZipInputStream`, `ImageDecoder`, `java.net.IDN`, `DateTimeFormatter`, `format` sin región y Base64. `BreakIterator` no se usa.
- **No se arregla** el Kotlin que la parte 3 va a borrar.

**Cuatro sitios que ya he encontrado:**

| Sitio | Qué pasa |
|---|---|
| `\d` y `\s`, en al menos 16 expresiones | En Android cubren todo Unicode (documentación de `Pattern`); en la JVM, solo ASCII. Siete están en `AutoBackup.kt` y reconocen las copias propias. Arreglo: `[0-9]`. Mirar si alguna decide **sola** qué se borra |
| `Backup.kt:100`, `%04d` sin región | Con una región de otras cifras, el nombre propuesto puede llevarlas. Solo es el nombre. Arreglo: `Locale.ROOT` |
| `ZipInputStream` desde Android 14 | Lanza `ZipException` si un nombre lleva «..» o empieza por «/» (documentado). Comprobar en ART que una copia así da el texto de siempre |
| `Normalizer` | No sale en `crypto/`: no parece decidir ninguna clave. El barrido lo confirma, también en SLIP-0039 |

## 6. Dónde queda escrita

- **En el plan,** lo de arriba. Lo pega la coordinadora.
- **En la skill y en `CLAUDE.md`,** solo con el sí del dueño: las dos son instrucciones para los agentes. Una pregunta basta:
  > «¿Apunto la regla en `CLAUDE.md` y en la skill del proyecto, para que valga también después de la 3.0?»

**`CLAUDE.md`, «Reglas del proyecto»:**

> - **Lo que la app escribe se lee de vuelta en Android de verdad** (dueño, 27-12-2026; R82): todo archivo, texto o ajuste que Clavero escribe para volver a leerlo tiene una prueba de ida y vuelta en ART, con el código de la app y contenido de verdad, en cada Android de la CI. La JVM no basta. Ningún formato nuevo, ni un cambio en quien lo escribe, se une sin ella, y `targetSdk` no sube sin ella en verde.

**`SKILL.md`, «Trabajo conjunto con superpowers»:**

- Fila de test-driven-development, al final de los tests rojos:
  > ; y, en lo que se escribe para volver a leerlo, la ida y vuelta en la plataforma de verdad (en Android, ART, en cada versión de la CI)
- Fila de verification-before-completion, en la lista:
  > , ida y vuelta de lo que se escribe

## Coste si me equivoco

| Decisión | Coste |
|---|---|
| La regla y su test | Apuntar una línea cada vez que se añade un sitio que escribe |
| Android 14 y 15 | Más tiempo de CI y alguna imagen que no arranque |
| Caso D en Android 13 | Arreglar el guion. Es lo que más puede retrasar la puerta 1 |
| Imágenes y QR al cierre, no antes | Un fallo ahí se ve más tarde. No pierde la bóveda |
| No hacerlo | Otro formato que en algún Android se escribe roto y nadie lo ve |

**Sigue sin cubrir, con nombre:** arm64, armv7, ART actualizado por Google Play y los selectores de cada fabricante. Lo único que los toca es la prueba en el móvil, en la puerta de la etiqueta.

## Quién

| Qué | Quién |
|---|---|
| 3.6 bis | El carril V, al cerrar la 3.6. `build-apk.yml`, por turno |
| Barrido | Un subagente en solo lectura, ya |
| Arreglos del barrido | El carril V, en un *commit* propio |
| Textos del plan y la pregunta al dueño | La coordinadora |
| Revisar el barrido y la puerta 1 | El director |

## Revisiones

- **Revisión experto-seguridad-cripto:** es disponibilidad: una copia que no se lee es una pérdida. Ningún formato ni cifrado cambia.
- **Revisión Ingeniero Móvil Senior:** ART, ICU y SAF no son la JVM. `\d` y el ZIP de Android 14, contrastados con la documentación de Android; no ejecutados.
- **Revisión Doctor Rust PhD:** nada cambia en el núcleo. `PuenteSolo` gana dos versiones de Android.
- **Textos para el Abogado Digital (revisión final):** ninguno nuevo.

### Para `progress.md`

- **Ruling R82 (27-12-2026):** la regla que dura, por lo de Android 13. **(1)** Todo lo que Clavero escribe para volver a leerlo tiene ida y vuelta en ART, con el código de la app, en cada Android de la CI y vista antes en rojo; sin ella no se une un formato nuevo ni sube `targetSdk`. La vigila en la JVM `todoLoQueSeEscribeVuelve`. Una afirmación sobre la plataforma lleva su medida o dice «sin medir». **(2)** Hueco encontrado: ninguna copia con adjunto hecha por la 3.0 se prueba en ningún Android. **(3)** Tarea nueva 3.6 bis, del carril V: `ida-y-vuelta.sh` en Android 13, 14, 15 y 16, un segundo lector, la región `ar-EG`, y el caso D en 13 y 16 con el adjunto en la bóveda de la 3.0. Puerta del tramo 1; las imágenes y el QR, del cierre de la parte; la huella, de la 3.24; todo otra vez en la etiqueta, con una copia comprobada en un móvil. **(4)** Barrido de la plataforma en solo lectura, ya; lo revisa el director en la puerta 1. Primeros sitios: `\d` y `\s`, `%04d` sin región, `ZipInputStream` desde Android 14 y `Normalizer`. **(5)** La medida de R81: en Android 13 solo se rompe el primer adjunto por orden de id, y ninguno si ese mide 400 bytes o menos; por el directorio central se leen los demás. **(6)** La frase para `CLAUDE.md` y la skill, solo con el sí del dueño. No se para ningún carril.
