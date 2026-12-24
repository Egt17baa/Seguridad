# El director: el campo propio, veredicto A, y el bloque previo a la parte 3 (R41 y R42)

24-12-2026. Archivo sugerido: `docs/superpowers/handoff/sdd-3.0/director-campo-y-bloque-3.md`. Solo lectura: no he editado, compilado ni lanzado nada.

**En breve:**
- **Campo propio:** se levanta la suspensión de R39. **Veredicto A, firme.** La 0 bis no está cerrada: falta su revisión final.
- **Bloque previo:** las cuatro dudas, resueltas.
- **Aviso: `jvm-check` de la CI #211 está en rojo.** Es un error de compilación en un test del propio bloque, no de la app. **La parte 3 no empieza hasta arreglarlo.** Son dos líneas (R42-5).

**Qué he comprobado yo:**
- **CI:** los registros de `emulador-campo` de la #208 y la #210 en las dos versiones, los 15 trabajos de la #210 y el fallo de `jvm-check` de la #211.
- **Código:** `CampoSecretoView.kt`, `TurnoDelTeclado.kt`, `ConexionDelCampo.kt`, `FocoSinAltoTest.kt`, `campo-contrato.sh`, `subida.sh`, `BackupCheck.kt`, `BiometricVault.kt`, `PlatformSourcesTest.kt`, los dos `build.gradle.kts` y los XML de copia del sistema.
- **El campo medido es el de hoy:** entre `f7bce598` (#210) y `4d3bd9dc` (#211), el bloque no toca `pruebaCampo`, sus tests ni `nucleo/`. En los guiones del campo solo cambia el nombre del paquete (`campo.sh:8`).

---

# A. El campo propio

## R41-1. Se levanta la suspensión: veredicto A, firme

**Decisión.** El campo propio va en todos los secretos de una línea (DO-3). La salida C queda como repuesto y no se escribe mientras no falle una puerta.

| Lo que pedía R39-1 | Qué hay |
|---|---|
| Al perder el foco, el teclado se esconde (B11) | Medido en Android 13: 7 de 7 pérdidas (#208). Un toque lo devuelve |
| El campo que no reaccionaba tras una pérdida (#202) | No se ha repetido en 15 pérdidas (8 en la #204, 7 en la #208). **Sigue sin causa**: límite con nombre |
| Contraste entre ventanas | Android 13: borde a borde, 0 de 60; ventana antigua, 7 de 20 (#208). Android 16: 0 de 40, diálogo incluido |
| Un test que fuerza la causa | `FocoSinAltoTest`, en SDK 33 y 36 |
| La pasada entera | #210: B1 a B10 y el contrato, 3 de 3 en Android 13 y 16. En el campo propio, ninguna pérdida de foco no pedida |

**Porqué.** La causa es conocida: en Android 13, `View.sizeChange` quita el foco a una vista que se queda sin alto. La app definitiva usa borde a borde, donde no ha pasado ninguna vez. Además, si pasa, ahora se nota.

**Alcance.** Dos emuladores x86_64 con Gboard y sin R8. No consta nada de un móvil, arm64, teclados de fabricante, Android 14 o 15, ni la app optimizada.

**Coste si me equivoco:** la parte 4 lo descubre tarde. Lo acotan sus puertas (R41-4) y la salida C.

## R41-2. I-1 estricta: ratificada

**Decisión.** B11 exige que el teclado **deje de verse**: dos miradas seguidas y, antes, el control de haberlo visto. Sustituye a la letra de R39-6. Que la orden quede «sin respuesta» no basta.

**Porqué.** Quien escribe no ve una orden sin respuesta. Ve un teclado que no hace nada. El guion ya lo juzga así, y las 7 pérdidas lo cumplen.

**Límite.** En el diálogo no hubo ninguna pérdida, así que **B11 no se ha visto actuar en un diálogo**. Pasa a puerta de la parte 4.

**Coste si me equivoco:** algún rojo de más en una medida que no frena otras partes.

## R41-3. M-1, la conexión caída que no se cura tocando

**Decisión.**
1. **El prototipo no se toca.** Es el código medido. M-1 queda como límite con nombre: no se conoce un camino real hasta él, y en las filas de la #208 no hubo ninguna orden «relevada».
2. **No se pide otra conexión en cada toque.** Cortaría una palabra a medias.
3. **El campo definitivo lleva dos curas acotadas:**
   - **a)** Tocar un campo que ya tenía el foco y en el que nadie manda (`alMando` nulo) pide otra conexión. Sin nadie al mando no hay composición que cortar.
   - **b)** Con el foco puesto, una orden descartada de una conexión relevada pide otra, **una sola vez**. Es el mecanismo 1 de R37-4, que **no está escrito**: hoy `usa(pase)` solo cuenta y devuelve falso.
4. Los dos tests de quien hizo la revisión (`tiradaSinCerrar`, `relevadaPorLaTirada`) entran primero, en rojo. Después se repiten la fila 18, H-8 y las filas de Gboard en Android 13 y en el más alto.

**Porqué.** Android no cierra las conexiones que tira, así que `seQuedoSin` puede no activarse nunca. Lo deduzco del código, no está medido. Las dos curas están razonadas, no probadas: si no salen, vuelven al director.

**Coste si me equivoco:** una letra perdida y un campo que pide salir y volver a entrar. No se guarda nada mal sin que se vea al pulsar «Ver».

## R41-4. Las puertas que quedan

**Parte 4 (plan y cierre):**
- **B1 a B10 con R8 y sobre el APK de *release*.** Hoy `pruebaCampo` hereda de *debug* y no lleva R8 (`app/build.gradle.kts:82-87`). El APK de *release* no tiene contadores ni órdenes de prueba. El plan dice qué se mide en cada uno, con una variante con R8 si hace falta.
- **B11 estricta**, en pantalla, diálogo y hoja inferior. En el diálogo, con la pérdida **forzada**.
- **Fila 18, sesenta veces**, en Android 13, en el más alto y en **Android 14**. La causa depende de la versión (`FocoSinAltoTest.kt:89`: deja de pasar en Android 15). Si no hay imagen de Android 14 o no arranca, el test en SDK 34 y un límite con nombre.
- Ningún diseño deja el campo sin alto mientras tiene el foco.
- Qué pasa con el teclado cuando el foco se va a una vista de Compose sin editor. El KDoc del campo lo deja fuera de B11.
- **DO-2 en tres estados:** oculta, con «Ver» y otra vez oculta. Con «Ver», el nodo **no** va marcado como contraseña: ya está decidido (corrección a R33), aunque el plan general lo dé por abierto.
- Un solo componente, y las dos curas de R41-3.

**Un móvil de verdad (arm64), en cuanto el campo esté en la primera pantalla:**
- El teclado del fabricante, y la fila 18. El plan dice cómo se leen allí los contadores.
- TalkBack de oído. En Android 13 hizo falta 1 tabulador hasta «Propio» (3 de 3) y en Android 16 ninguno: hay que mirar si molesta.
- Teclado físico, menú «Pegar» y letra grande.

**La etiqueta:**
- El APK firmado, probado en el móvil (R-22 y R-24).
- R-25: sin prueba de TalkBack de oído, las notas no dicen nada bueno de la accesibilidad.
- En las notas, lo que empeora y que el teclado se esconde si se pierde el foco (O-6 y O-7, con el Abogado).
- El campo que no reaccionaba, como límite con nombre, si no aparece su causa.
- Ningún texto dice que la contraseña no queda en la memoria (R-8).

**Coste si me equivoco:** un fallo de un teclado concreto llegaría a la etiqueta. Por eso el móvil va en la primera pantalla y no al final.

## R41-5. La 0 bis sigue abierta

**Decisión.** Faltan cuatro cosas de la tarea 0b.10:
- **Paso 3:** `0bis-medidas.md` está viejo. Dice «Android 13, sin medir todavía» y «falta la pasada de cierre». Se pone al día con la #208 y la #210.
- **Paso 4:** la revisión de la rama y la auditoría, en una pasada y por alguien que no sea quien lo escribió, más `code-review` y `security-review` (condición 2 de R33-1). **No consta hecha.** La de la etapa 2 cubre solo `f0852d22..92ab629e`.
- **Pasos 7 y 8:** los documentos y la comprobación del diff de `main`.

No frena la parte 3. **Sí frena la primera tarea de la parte 4.** Un hallazgo Medio o mayor se arregla y vuelve al director.

**Coste si me equivoco:** un día de revisión, frente a un prototipo sin revisar que sirve de base al campo definitivo.

---

# B. El bloque previo a la parte 3

## R42-1. El caso D sin 2FA, papelera ni «Comprobar una copia»

**Decisión.** **Basta para empezar la parte 3.** No basta para cerrarla: el caso D gana un paso, «Comprobar una copia» en la 3.0 de *release*.

- La copia ya existe: `app/src/test/resources/seguridad/backup-2.1.2.sgbak`. Lleva un acceso, un 2FA, una cartera y una nota **en la papelera**, con historial, carpetas y un adjunto.
- Se espera «4 entradas», una de cada tipo, el adjunto coincide y ningún problema. `BackupCheck.kt:126-128` cuenta también la papelera.
- La pantalla no cambia cada segundo, así que el guion puede leerla.
- **No se importa para mirar la papelera.** Esa nota tiene fecha fija, 15-1-2027, y la app la borraría 30 días después: el test caducaría solo.
- La red wifi, los contactos y la identidad los cubren el diferencial (R28-5, punto 2) y las copias reales de cada APK (punto 3), que siguen siendo puerta. Esas copias llevan además una entrada con 2FA y algo en la papelera.
- Una sola entrada por bóveda: aceptado.

**Porqué.** El diferencial de la JVM prueba el formato. Lo que no ve es a R8 y a Android leyendo esos tipos, y este paso lo ve sin una pantalla nueva que pelear.

**Coste si me equivoco:** unos minutos de CI. Al revés, un tipo de entrada que solo falla en la app optimizada.

## R42-2. Las comparaciones de versión en `pruebaAbort` y `pruebaCampo`

**Decisión.** Se dejan: `PruebaAbortActivity.kt:97`, `CampoSecretoView.kt:89` y `:90`, y `TecladoDePrueba.kt:106` y `:116`.

**Porqué.** R34-2 habla de `app/src/main`, y esas variantes no van en el APK publicado. Además, no se toca el campo que se acaba de medir. Las del campo se van cuando la parte 4 escriba el definitivo en `main`, donde la guarda las caza. La de `pruebaAbort`, cuando alguien abra ese archivo por otra razón.

**Coste si me equivoco:** cinco líneas muertas.

## R42-3. `KEY_IN_STRONGBOX` y `backup_rules.xml`

**Decisión.** **Se quedan los dos.**

- **`KEY_IN_STRONGBOX`** no compara versiones. Recuerda dónde se creó la clave cuando `KeyInfo` no se puede leer, y de eso depende atribuir bien un fallo a StrongBox (`BiometricVault.kt:625`).
- **`backup_rules.xml`** solo lo lee Android 11 o anterior, así que hoy no hace nada. Lo que protege es `allowBackup="false"` y `data_extraction_rules.xml`, y ninguno se toca. Conservarlo cuesta un archivo y cubre un cambio futuro del mínimo.

**Coste si me equivoco:** un archivo sin uso.

## R42-4. Qué de la CI #211 es puerta

**Tiene que estar en verde antes de la primera tarea de la parte 3:** `build`, `jvm-check`, `nucleo`, `dependency-metadata`, `reproducible`, `emulador` en API 33 y 36, `prueba-abort` y `emulador-16k`.

**El caso D (`emulador-subida`) también es puerta, con un matiz:**

| Rojo | Qué pasa |
|---|---|
| De la app: la 3.0 no abre o pierde algo, o la 2.1.2 cambia | **Se para todo** |
| Del guion (un texto, una espera), con la causa vista | No frena lo que no toca `vault/`, los formatos ni las copias. Tiene que estar en verde **antes del primer commit que los toque** |

Es la primera vez que ese guion corre en Android. Un rojo del guion es probable.

**Vuelve al director:**
- FA0-10 en rojo en API 33.
- `reproducible` en rojo, o una `.so` que crezca con `--platform 33`. Se deshace solo `8f04906a`, y el mínimo de Android 13 se queda. Se apuntan los tres tamaños frente a la #210.
- Un cambio en la lista cerrada de R35-1 o en el inventario.
- Un criterio B1 a B11 en rojo con sus controles válidos.

**No frena la parte 3:**
- `emulador-campo`, por medidas del campo.
- `medidas-arm64`, por «La firma del mensaje no es válida» (R1-1): una repetición, apuntada.
- Una descarga con error 429: se repite.
- `ensayo-firma` y `ensayo-publicar`: se arreglan en paralelo y son puerta de publicar.

Repetir sobre el commit 4 (R40-5) solo si el rojo no se explica por sí mismo.

**Coste si me equivoco:** empezar la parte 3 sobre una base con un fallo tapado. Por eso el matiz del caso D no llega a nada que toque la bóveda.

## R42-5. `jvm-check` de la #211, en rojo: qué es y qué se hace

**Qué pasa.** `:compileTestKotlin` no compila. En `PlatformSourcesTest.kt`, la línea 1213 usa `app.seguridad.ui.theme.TRANSPARENT_MIN_SDK` y la 1215, `android.os.Build`. `jvm-check` no compila `ui/` ni tiene las clases de Android. Entró en `e562e8ed`, el commit de la limpieza A.

**Por qué no se vio.** Las 97 clases se pasaron por `:app`, que sí tiene Android. El informe (`:67`) dice que no se pasaron las suites enteras, y la revisión (`:106`), que no pasó `jvm-check`. Los dos lo dijeron; nadie lo cerró antes de unir.

**Decisión.**
1. **El arreglo:** una tabla de nombres a números dentro del test (`S` 31, `S_V2` 32, `TIRAMISU` 33, `UPSIDE_DOWN_CAKE` 34, `VANILLA_ICE_CREAM` 35…, y `TRANSPARENT_MIN_SDK` 34, que ya ata `WallpaperWindowTest.kt:65`). Un nombre que no esté en la tabla se rechaza, como ahora. Sus ejemplos buenos y malos no cambian. No se mueve a `ui/`: la guarda tiene que seguir en las dos suites.
2. **Antes de subirlo,** `./gradlew -p jvm-check test` **entero**. Ese trabajo no llegó a ejecutar ningún test, así que puede haber más fallos detrás.
3. **La #211 no se cancela.** Ningún emulador ni `reproducible` depende de `jvm-check`, y sus resultados siguen valiendo si el arreglo solo toca `app/src/test`.
4. **La CI después del arreglo:**
   - si el resto de la #211 sale en verde, basta una ejecución corta sobre el arreglo, con `fila_18` a 1: corren `build`, `jvm-check`, `nucleo` y `reproducible`, sin los demás emuladores. Se apunta el `git diff --stat` que prueba que solo cambia el test;
   - si hay que tocar algo más (el caso D, por ejemplo), todo junto y una CI entera en la punta.
5. **Regla desde hoy:** quien toque `app/src/test` fuera de `ui/` pasa `jvm-check` antes de unir. Ningún bloque se une con esa suite en «no ejecutado».

**Coste si me equivoco:** una ejecución corta de más. Al revés, la parte 3 empezaría sin su suite principal.

## R42-6. El plan general, al día

**Decisión.** En `docs/superpowers/plans/2026-12-08-clavero-3.0.md`:
- **Parte 4:** añadir las puertas de R41-4 que faltan: B11, la fila 18 sesenta veces, Android 14, los tipos de ventana, el campo sin alto, el foco en Compose y M-1. En DO-2, cambiar «Decidir si con «Ver» el nodo sigue marcado…» por lo ya decidido.
- **Parte 3:** añadir R28-5, puntos 1 a 3, y el paso de R42-1. Hoy la lista solo lleva R28-3 y R28-4. El borrador del plan de la parte 3 ya recoge R28-5; le falta «Comprobar una copia» en el caso D.
- Las casillas del bloque previo se marcan con la CI de R42-5 en verde, no antes.

**Coste si me equivoco:** ninguno técnico. Si no se hace, esas puertas se pierden al cerrar la parte.

---

# Tareas que salen

| # | Tarea | A quién | Cuándo |
|---|---|---|---|
| 1 | Arreglar `PlatformSourcesTest.kt:1213` y `:1215`, y `jvm-check` entero (R42-5) | Quien hizo el bloque previo | **Ya** |
| 2 | Leer el resto de la #211 y clasificar cada rojo con R42-4; apuntar los tamaños de las `.so` | La sesión coordinadora | Cuando acabe |
| 3 | La CI que diga R42-5, punto 4 | La sesión coordinadora | Tras 1 y 2 |
| 4 | `0bis-medidas.md` al día, y los pasos 7 y 8 de la 0b.10 | Quien lleva la 0 bis | En paralelo |
| 5 | Revisión y auditoría de la 0 bis, `code-review` y `security-review` | Alguien que no la haya escrito | Antes de la parte 4 |
| 6 | El plan general (R42-6) | La sesión coordinadora | Con el registro |
| 7 | «Comprobar una copia» en el caso D (R42-1) | El plan de la parte 3 le da tarea | Antes de cerrar la parte 3 |
| 8 | El plan de la parte 4, con R41-3 y R41-4 | Quien lo escriba | Tras la parte 3 |

# Para el dueño (sin nada que decidir)

> El campo nuevo de contraseña queda aprobado para seguir. La letra que se perdía era cosa de Android 13: ahora, si pasa, el teclado se esconde y basta con tocar el campo. Está probado solo en emuladores, con Android 13 y 16. Falta probarlo en tu móvil, y eso será cuando esté en la primera pantalla. Antes de empezar la parte 3 hay que arreglar un test que no compila; la app no tiene ese fallo.

# No comprobado

- **La #211 sigue en marcha** (13:17 UTC): `build`, `nucleo` y `medidas-arm64`, corriendo; los emuladores, el caso D y `reproducible`, sin empezar.
- Si detrás del error de compilación hay tests en rojo en `jvm-check`.
- Las dos curas de M-1, y que las conexiones tiradas impidan de verdad activar `seQuedoSin`.
- Que haya una imagen de Android 14 que arranque en la CI.
- Un móvil, arm64 con teclado, teclados de fabricante, Android 14 y 15, y el campo con R8.
- No he leído enteros los `director-*.md` de las partes 1, 2 y P, salvo los de R28, R34 y R40. Tampoco he revisado el plan de la parte 3: solo he buscado en él qué puertas recoge.

# Revisión experto-seguridad-cripto

- Ninguna decisión cambia un formato, un parámetro criptográfico ni la clave de la huella.
- B6 en la #210: el teclado lee 0 unidades del campo propio y 10 de 10 del de hoy. No permite decir que la contraseña no queda en la memoria: letra a letra aparecen trozos de hasta 4 (Android 13) y 3 (Android 16), y en composición o pegado sale entera 1 vez antes de recolectar.
- La copia del sistema sigue cerrada (`AndroidManifest.xml:14-16`), y `NucleoFuenteTest.kt:801` lo fija.

# Revisión Ingeniero Móvil Senior

- La causa de la fila 18 es de Android y cambia con la versión (`FocoSinAltoTest.kt:89`): por eso entra Android 14.
- `pruebaCampo` sin R8 (`app/build.gradle.kts:82-87`): las cifras de la #210 no valen para la app publicada.
- `jvm-check/build.gradle.kts` excluye `ui/` y `android/`: un test fuera de `ui/` no puede nombrar esas clases.

# Revisión Doctor Rust PhD

- El bloque no cambia `nucleo/` ni el puente. Queda por medir el tamaño de las `.so` con `--platform 33`.
- La parte 4 mantiene la tabla fija de campos y la regla propia de su manejador, ya escritas en el plan general.

# Textos para el Abogado Digital (revisión final)

- Notas de la 3.0: si el campo pierde el foco, el teclado se esconde y hay que tocarlo otra vez.
- Notas de la 3.0: lo que empeora del campo (O-6 y O-7) y, si sigue sin causa, el campo que no reaccionaba, como límite.

# Para `progress.md`

- **R41-1** (`director-campo-y-bloque-3.md`): se levanta la suspensión de R39; **veredicto A, firme**. B11, 7 de 7 (#208); borde a borde, 0 de 60 en Android 13; B1 a B10 y el contrato, 3 de 3 en 13 y 16 (#210). Solo emuladores x86_64 y sin R8. C, de repuesto.
- **R41-2:** I-1 estricta, ratificada: B11 exige que el teclado deje de verse. No se ha visto actuar en un diálogo: puerta de la parte 4.
- **R41-3:** M-1 es un límite con nombre; el prototipo no se toca ni se pide conexión en cada toque. El campo definitivo lleva dos curas acotadas, con sus dos tests primero en rojo. El mecanismo 1 de R37-4 no estaba escrito.
- **R41-4:** puertas. Parte 4: R8 y *release*, B11 por tipo de ventana, fila 18 sesenta veces también en Android 14, foco en Compose, DO-2 en tres estados. Móvil arm64, desde la primera pantalla. Etiqueta: R-22, R-24, R-25, O-6 y O-7.
- **R41-5:** la 0 bis sigue abierta: faltan `0bis-medidas.md`, la revisión y auditoría con `code-review` y `security-review` (paso 4) y los pasos 7 y 8. No frena la parte 3; sí la primera tarea de la 4.
- **R42-1:** el caso D basta para empezar la parte 3. Para cerrarla gana «Comprobar una copia» en la 3.0 de *release* con `backup-2.1.2.sgbak` (2FA, papelera, historial y adjunto). El diferencial y las copias reales de R28-5 siguen siendo puerta.
- **R42-2:** las cinco comparaciones de versión de `pruebaAbort` y `pruebaCampo` se dejan; las del campo se van con la parte 4.
- **R42-3:** `KEY_IN_STRONGBOX` y `backup_rules.xml` se quedan.
- **R42-4:** puerta de la parte 3 en la CI #211: `build`, `jvm-check`, `nucleo`, `dependency-metadata`, `reproducible`, `emulador`, `prueba-abort`, `emulador-16k` y el caso D. Un rojo del guion del caso D solo deja avanzar lo que no toca `vault/`, formatos ni copias. No frenan `emulador-campo`, R1-1, un 429 ni los ensayos de publicar.
- **R42-5:** `jvm-check` de la #211, en rojo: `PlatformSourcesTest.kt:1213` y `:1215` (de `e562e8ed`) nombran clases de `ui/` y de Android y no compilan ahí. Es del test, no de la app. Se arregla con una tabla de versiones, se pasa `jvm-check` entero y la #211 no se cancela. Desde hoy, nada se une sin esa suite.
- **R42-6:** el plan general recoge las puertas de R41-4, R28-5 (puntos 1 a 3) y R42-1, y corrige la línea de DO-2 ya decidida.
