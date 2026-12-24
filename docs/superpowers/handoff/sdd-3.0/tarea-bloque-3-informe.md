# Bloque previo a la parte 3: informe

Encargo: R40-5 (`director-cierre-parte-2.md`). Rama local `local/bloque-3`, desde `114fe1d9`. Nada subido.

## 1. Los commits

| N.º | Commit | Qué lleva |
|---|---|---|
| 1 | `37705815` | `applicationId` a `io.github.egt17baa.clavero` y sus textos literales (R28-1) |
| 2 | `69bf186c` | **emulador-subida** pasa a ser el caso D (R28-3) |
| 3 | `2404a0bc` | `minSdk = 33`, su guarda, las API de los emuladores, la tabla de R25 y los textos del Abogado, menos los del soporte de la 2.x (R34-1, R34-4, R34-6) |
| 4 | `8f04906a` | `--platform 33` en los cuatro sitios, atado a `minSdk` por un test |
| 5 | `e562e8ed` | Limpieza A (R34-2) y su guarda |
| 6 | `26ebb5a2` | Limpieza B (R34-2), el aviso A14, y este informe |
| 7 | `264252cb` | Los arreglos de la revisión del bloque (§7) |
| 8 | `c6bf1a03` | La unión de la línea principal (`f7bce598`), sin conflictos |
| 9 | `05c5d4de` | El informe al día |
| 10 | `ad38af41` | `jvm-check` compila (R42-5, §8) |
| 11 | `7b4adfce` | El informe, con `jvm-check` |
| 12 | `b78b0759` | `comprobar-firma`, con `minSdk` 33 (§9) |

Entre el 1 y el 2, **emulador-subida** no puede salir en verde: el guion anterior actualizaba la 2.1.2 encima. La CI se lanza en la punta.

## 2. Qué cambia

- **Caso D** (`scripts/emulador/subida.sh:615`). El APK publicado de la 2.1.2 se usa sin volver a firmar, con su suma y su huella comprobadas. En él se crean dos bóvedas inventadas: una con una nota y un adjunto, la otra con un acceso y su contraseña. Se exportan, se instala la 3.0 al lado y se importan con los pasos del README, también «Importar como bóveda nueva». Comprueba que cada copia es su bóveda, byte a byte; que en la 3.0 está todo; que la 2.1.2 sigue abriendo las suyas; y que la 3.0 sigue abriendo las dos al desinstalar la 2.1.2. Imagen de Google con Android 16.
- **Guarda de `minSdk`** (`scripts/check-manifest.sh:59` y `:238`). Con `--release`, el APK que se publica tiene que decir 33: ni menos, ni más, ni nada.
- **Limpieza A.** Salen las ramas de Android 12 o anterior y lo que solo servía a esas ramas: el decodificador de Android 8 («Leer QR» y «Tachar»), `isAvif`, `legacyKeyLevel`, `photoUnsupportedText`, `onPause` y `onResume` de `MainActivity`, y la línea de Aspecto que decía que los colores del fondo de pantalla piden Android 12. `lookFor`, `shownStyle` y `offeredStyles` conservan su `sdk`, por «Transparente» (Android 14).
- **Guarda de la limpieza** (`PlatformSourcesTest.kt:1172`). Falla con una comparación de `SDK_INT`, o de un parámetro `sdk`, con 33 o menos en `app/src/main`; con un `@RequiresApi` de esas versiones; con una carpeta de recursos `-v33` o anterior; y con lo que no sabe leer (`in`, `when`, otro operando).
- **Limpieza B.** Salen el diálogo, la copia en espera, su ajuste, sus textos y sus tests. La copia se marca siempre como dato sensible (`Clipboard.kt:56`). El ajuste antiguo, si está en un `settings.json`, se pasa por alto al leer y no se vuelve a escribir (`PerVaultSettingsTest.kt:64` y `:70`). Ningún flujo de Maestro usaba el aviso, así que no hay nada que quitar en `.maestro/`.

No cambia ningún formato, parámetro criptográfico, firma JNI ni dependencia. El oráculo no se toca.

## 3. Tests retirados, con su decisión

- Las reglas de los casos A, B y C en `WorkflowHardeningTest`: R28-3. Las sustituyen las del caso D.
- `beforeApi31SecureHardwareIsStrongBoxOnlyIfCreatedThere`, `avifIsToldApartFromHeic`, `sampleSizeForAndroid8`, `sampleSizeIsTheSmallestPowerOfTwoThatFits` y lo de Android 8 a 12 en `KeyPlacementTest`, `PalettesTest`, `GlassContrastTest`, `CapsuleColorsTest` y `ToolTextsTest`: R34-2, limpieza A. Probaban funciones o ramas que ya no están.
- `ClipboardNoticeTest` entero y los tests del aviso en `SettingsTest` y `ToolTextsTest`: R34-2, limpieza B.
- `PublishedTextsTest`: la línea «Aspecto (2.1.1)» del README ya no es idéntica a la de las notas de la 2.1.1, porque pierde «desde Android 12». El test exige esa única diferencia.

## 4. Qué se ha ejecutado

Gradle, por la cola, el 24-12-2026. Cada rojo compila y falla en los tests nuevos o cambiados; el verde es con el código.

| Commit | Rojo | Verde |
|---|---|---|
| 1 | 4 fallos, todos de `AppNameTest` | BUILD SUCCESSFUL |
| 2 | 1 fallo de 32 | BUILD SUCCESSFUL |
| 3 | 6 fallos de 84 | BUILD SUCCESSFUL |
| 4 | 2 fallos de 40 | BUILD SUCCESSFUL |
| 5 | 4 fallos de 89 | BUILD SUCCESSFUL |
| 6 | 5 fallos de 88 | BUILD SUCCESSFUL |

Con los seis commits puestos:

- Las 97 clases de test que leen archivos del repositorio: 1259 tests, 0 fallos, 0 saltados.
- `:app:compilePruebaCampoKotlin` y `:app:testPruebaAbortUnitTest` (`app.seguridad.pruebaabort.*`, 16 tests): BUILD SUCCESSFUL.
- `:app:assembleDebug :app:lintDebug`: BUILD SUCCESSFUL. `scripts/check-manifest.sh` sobre ese APK: OK. Con `--release`, sobre el APK sin firmar de la rama: OK (§9).
- `scripts/check-cabeceras.sh`: 705 archivos con cabecera, sin fallos.

Antes de los verdes hubo cuatro fallos, corregidos en su commit: una ruta en mayúsculas en `DocumentUriTest` (1), los textos anteriores del README en `PublicarTest` (3) y el anexo de textos de la 1.3.0, que `ToolTextsTest` compara con la app (5 y 6). Por eso `docs/superpowers/specs/2026-10-27-seguridad-1.3.0-textos.md` pierde los textos retirados.

Al pasar del commit 4 al 5 en un árbol ya compilado, la compilación incremental no encontró el icono (`mipmap/ic_launcher`), por el cambio de nombre de la carpeta. Se arregló borrando los recursos fusionados de `app/build/intermediates`; un clon limpio no debería verlo.

## 5. Qué no se ha ejecutado

- **Nada en Android.** Faltan, para la CI de la punta: el caso D, **emulador** y **prueba-abort** en API 33 y 36 (con `ComprobarArt` y FA0-10 en API 33, nuevos ahí) y **emulador-16k** en 36.
- El caso D, con lo añadido en §7, solo tiene `bash -n`, la autoprueba de `subida.py` y un ensayo completo con las lecturas de pantalla y las órdenes a Android sustituidas: prueba el orden de los pasos, no que la pantalla los tenga. Es fácil que la primera pasada pida ajustes de textos o de esperas.
- **reproducible** y el tamaño de las `.so` con `--platform 33`. Si cambia FA0-10, **reproducible** o crece alguna `.so`, vuelve al director. El commit 4 se deshace solo: comprobado con `git apply -R --check` sobre la punta.
- La suite entera de `:app`, Miri y los tests del núcleo: el código de `nucleo/` no cambia. `jvm-check` entero, desde §8.
- `shellcheck`, que no está en esta máquina.

## 6. Dudas para el director

1. **Qué no mira el caso D.** Ninguna entrada con 2FA: su código cambia cada segundo y `uiautomator dump` necesita la pantalla quieta. Tampoco la papelera ni «Comprobar una copia», que pedía R27-4, anterior a R28. El 2FA y la papelera de una copia los cubre el diferencial de la JVM (R28-5.2). ¿Basta?
2. **Una sola entrada por bóveda:** «Añadir» no tiene nombre accesible en la 2.1.2, y el guion no pulsa a ciegas.
3. **`app/src/pruebaAbort` y `app/src/pruebaCampo`** conservan comparaciones con Android 12 y 13 (`PruebaAbortActivity.kt:97`, `CampoSecretoView.kt:89` y `:90`, `TecladoDePrueba.kt:106` y `:116`). R34-2 habla de `app/src/main`, y el campo es de la 0 bis. No se han tocado.
4. **`KEY_IN_STRONGBOX` se queda** (`BiometricVault.kt:625`): dice si la clave se creó en StrongBox aunque `KeyInfo` no se pueda leer. No es una comparación de versión.
5. **`res/xml/backup_rules.xml`** (`android:fullBackupContent`) solo vale para Android 11 o anterior. Sin efecto ya, pero no es de esta limpieza: se queda.

**`CLAUDE.md` se queda viejo** (no lo he tocado): el `applicationId` de «Nombre», la A14 del portapapeles (Android 8 a 12), las copias `seguridad-antes-de-3-0-` como paso de la subida y la subida encima de la 2.1.2.

## 7. Los arreglos de la revisión

| Punto | Qué se ha hecho |
|---|---|
| B-1 | `theFingerprintKeyKeepsItsThreeConditions` (`PlatformSourcesTest.kt:1136`): las tres llamadas con sus valores exactos, una vez cada una, en la única clave de la app. Las tres mutaciones pedidas, hechas en `BiometricVault.kt`, dan rojo; el test las repite sobre el texto, con cuatro más |
| B-2 | `espera_ver` y `pulsa`, enteras en `exactFunctions`. Sin cada una de las dos, su mutación (`return 0` al empezar) no se veía y el test da rojo |
| B-3 | `desde_cero` (`subida.sh:341`) borra las copias y los `Vuelto-*.txt`, y falla si queda alguno |
| B-4 | `la_30_por_su_cuenta` (`subida.sh:662`), al final del caso D: crea una bóveda en la 3.0 con una nota, la exporta, compara la copia con el archivo de la bóveda, la lee en un proceso nuevo, importa esa copia como otra bóveda y la mira, elige una carpeta, compara la copia automática con su bóveda y vuelve a abrir en otro proceso |
| I-1 | La búsqueda de `seguridad-antes-de-3-0-` pasa al final (`subida.sh:691`): esa bóveda ya tiene carpeta, así que ahí saldría la copia si la 3.0 la tomara por una de la 2.1.2 |
| I-2 | Se miran el nombre de la segunda bóveda (`subida.sh:578`) y el del adjunto (`:567`): una lectura más cada uno |
| I-3 | El límite de `oldVersionBranches`, en su KDoc (`PlatformSourcesTest.kt:1196`) |
| I-4 | `TrustedChain.kt:15` dice 33 |
| R-1 del Abogado | `README.md:91`, tal cual |

**El tiempo de `emulador-subida`.** Los topes sumaban 70 minutos (10, 15 y 45) de los 75 del trabajo. Lo medido es menos: el paso de los casos A, B y C tardó 13 min 12 s en la CI #200 y 14 min 6 s en la #207. En el ensayo esos casos hacen 205 lecturas de pantalla, unos 4 s cada una. El caso D hace 266, y 373 con lo de B-4: unos 26 minutos, estimados. Con 45 cabía, pero con poco margen para una máquina lenta: el paso sube a 60 y el trabajo, a 90. Va en el mismo paso porque sigue con la misma instalación.

**Tests de la ronda:** los rojos de arriba y el del guion anterior con el test nuevo, un fallo cada uno. Con todo, y tras unir la línea principal, las 97 clases que leen archivos del repositorio: 1260 tests, 0 fallos, 0 saltados. `:app:testPruebaCampoUnitTest` (`app.seguridad.pruebacampo.*`): BUILD SUCCESSFUL.

## 8. `jvm-check` (R42-5)

En la CI #211, `jvm-check` no compilaba: la guarda de versiones de `PlatformSourcesTest`, del commit 5, usaba `android.os.Build` y una constante de `ui/`, y esa suite no tiene ninguna de las dos. Lo dirigido se había pasado solo por `:app`, así que aquí no se vio.

`ad38af41` pone en el test una tabla de nombres a números (`PlatformSourcesTest.kt:1215`), de Android 8 a 16, y `TRANSPARENT_MIN_SDK` a 34, que ata `WallpaperWindowTest.kt:65`. Un nombre que no está se rechaza, como antes, y los ejemplos no cambian. Solo toca ese archivo.

- `./gradlew -p jvm-check test`, entero: 236 clases, 3231 tests, 0 fallos, 0 saltados. No había más fallos detrás.
- `:app`, `PlatformSourcesTest` y `WallpaperWindowTest`: 70 tests, 0 fallos.
- `scripts/check-cabeceras.sh`: 706 archivos, sin fallos.

## 9. `ensayo-firma` con `minSdk` 33

En la CI #211 falló el caso `con_v3`. El APK con v2 y v3 se rechazaba por sus tres motivos, pero el texto decía «v3» y no «v2, v3».

**La causa,** confirmada con `apksigner` 37.0.0 y APK de esta rama firmados con una clave de usar y tirar. `apksigner verify` parte del `minSdk` del APK. Con 33 y una firma v3, solo mira la v3: ni comprueba la v2 ni habla de ella. Con el `minSdk` 26 de antes miraba las dos.

**Ningún APK malo pasaba:** la zona de firma solo admite v2 y el relleno (`comprobar-firma.py:115`), y eso no depende de `apksigner`. Un APK solo con v2 se comprobaba con v2 también con 33.

**El arreglo:** `comprobar-firma.py` pide `--min-sdk-version 26` (`:25`), el mínimo de antes. El intervalo incluye Android 13 y posteriores, así que no se deja de pedir nada, y `apksigner` vuelve a informar de los dos esquemas. El texto que espera `con_v3` no cambia.

**Tests:** el ensayo tiene un caso más, `firma_v2_rota`: con un bit cambiado en la firma v2, solo `apksigner` lo ve, y lo rechaza. `ComprobarFirmaTest` exige ese argumento y rechaza un bloque v3 o v3.1 junto al v2, aunque `apksigner` solo hable de v2.

**Lo demás que usa `apksigner`:** `comprobar-publicada.sh` y `ensayo-publicar.py` pasan por `comprobar-firma.py`. `prueba-abort`, `prueba-campo` y los guiones del emulador solo leen la huella del certificado, y `firmar.sh` elige los esquemas por su nombre: no dependen de esto.

**Ejecutado,** con el APK sin firmar de `:app:assembleRelease`:

- `ensayo-firma.sh`: antes, 1 de 15 casos mal (`con_v3`, como en la CI); después, 16 casos, bien.
- `ensayo-publicar.py`, los casos y la cadena con los archivos reales: bien.
- `ComprobarFirmaTest`: 4 fallos de 5 antes del arreglo. Después, con las otras 7 clases que miran la publicación: 79 tests, 0 fallos.
- `./gradlew -p jvm-check test`, entero otra vez: 236 clases, 3231 tests, 0 fallos, 0 saltados.

## 10. El control del puente en Android 13 (CI #211)

**Causa: la prueba no llenaba el montón del todo.** Ni la protección es inocua en Android 13, ni el control estaba apagado. Medido con el mismo APK en un emulador de Android 13 (`aosp_atd` x86_64, sin KVM), con la búsqueda quitada:

| Llenado | Pasadas | Resultado |
|---|---|---|
| El de antes | 5 | 4 vuelven, como en la #211. **Una no vuelve en 300 s**, con 243 marcos del núcleo en la pila |
| El nuevo | 9 | Ninguna vuelve en 45 s, con 124 a 243 marcos |

- **Qué pasa.** Sin la búsqueda, `jni` pide 48 bytes (`NewStringUTF`, el nombre de la clase) cuando ya ha fallado la salida de 1 MiB. Si no caben, vuelve a buscar la misma clase para saber qué ha fallado, y se llama a sí mismo. Es la recursión de Android 16.
- **Por qué volvía.** Cada `OutOfMemoryError` ocupa memoria con su pila, y la recolección siguiente la devuelve. Quedaban de 0 a 144 bytes, según la pasada, y con unas migajas esos 48 caben.
- **La búsqueda hace falta en Android 13,** y la publicada la hace siempre. Aquella pasada buena era cierta, pero demostraba menos de lo que decía.

**El arreglo** (`ComprobarArt.kt`, `Lleno`): guarda los errores para que no dejen sitio, y el montón está lleno cuando el objeto más pequeño, de 16 bytes, no cabe cinco veces seguidas. El resultado esperado es **el mismo en todas las API**: no vuelve y se ven 20 marcos o más. Si falla, el mensaje dice ahora cuántos marcos hubo.

**Las pasadas buenas, con el llenado nuevo:** 7 de 7 (3 con CheckJNI), con 3 a 10 marcos.

**Sin medir:** Android 16 con el llenado nuevo, y Android 13 con KVM. Lo dirá la CI.

## 11. El toque sin respuesta (CI #212)

**La causa exacta no se puede saber:** el registro solo dice que el proceso seguía abierto a los 90 s. No la he reproducido: 6 toques nada más abrir la app llegaron los 6. Un toque perdido es lo más probable, y sigue siendo una hipótesis.

**Qué cambia** (`pulsa`, en `fa0-10.sh`; lo usan los cierres, «Leer el informe» y «Comprobar ART»):

- La app de prueba enseña «Ningún botón pulsado todavía.» hasta que recibe el primer toque. El guion exige verla antes de tocar.
- Repite el toque solo si una lectura entera de la pantalla, hecha después, tiene todavía esa línea y el botón, en el mismo proceso. Escribe cada toque perdido y cuántos hicieron falta.
- Si no se sabe, falla. El mensaje dice qué ventana tiene el foco, cuál recibiría el toque y qué textos se ven de la app de prueba, que son fijos.
- Si el toque llega y la app no se cierra, falla con otro mensaje. Así se distinguen las dos hipótesis.

**Probado en Android 13:** con un toque desviado, lo repite y lo escribe; con otra ventana encima, falla y la nombra. `WorkflowHardeningTest.aTapIsRepeatedOnlyWhenItIsSeenToBeLost` cubre los seis casos.

**En otros guiones:** `subida.sh` y `campo.sh` ya comprueban sus toques. **Tienen el mismo riesgo** `fa0-08.sh` y `abre_crea_tu_boveda` (`comun.sh`, para `sonda-google.sh`): tocan «Entendido» y el botón de saltar la guía una sola vez. No los he cambiado: un toque perdido allí da rojo, nunca un verde falso, y Clavero no tiene una línea como esa.

**Ejecutado para los puntos 10 y 11:**

- `fa0-10.sh`, sin cambios, no acaba en el emulador sin KVM: en una pasada DropBox no recibió el informe a tiempo, y en otra Android no se lo dio a la app. En la #211, con KVM, esa parte pasó.
- Una copia sin los tres controles: los 9 cierres con la guarda, bien. «Comprobar ART» no acabó en 120 s. La sección del puente se midió aparte, con el mismo programa y las mismas opciones.
- `WorkflowHardeningTest`, `NucleoFuenteTest` y `PublishedFilesNameNoModelTest`: 66 tests, 0 fallos. Los de `pruebaAbort`: 16, 0 fallos.
- `./gradlew -p jvm-check test`, entero: 236 clases, 3232 tests, 0 fallos, 0 saltados.

## 12. Los marcos de las pasadas buenas (R65-1)

Cada pasada buena del puente exige de 1 a 19 marcos y escribe el número. El caso, con 0, 1, 19 y 20, es `WorkflowHardeningTest.aGoodRunOfTheBridgeCountsItsFrames`, en rojo antes del cambio: ejecuta el bucle real del guion con funciones simuladas.

**En Android 13,** `marcos_del_nucleo` sobre los registros de las 7 pasadas buenas del punto 10 da como mucho 10, 10, 4 y 4 sin CheckJNI, y 10, 10 y 4 con él. El guion nuevo no se ha ejecutado en un emulador.

**Límite, para el director:** `marcos_del_nucleo` cuenta todo lo que está en `base.apk`, también el código de la app de prueba. Del núcleo son 4 como mucho en las siete; los otros 6, cuando salen, son de la app. Una pila con marcos de la app y ninguno del núcleo pasaría el mínimo de 1. No hay ninguna así en los 22 registros. Para cerrarlo habría que contar solo las líneas `base.apk (offset`, en `comun.sh`, que no se toca ahora.

## 13. Solo los marcos de la `.so` (R65-4)

`marcos_del_nucleo` cuenta solo las líneas `base.apk (offset <posición>)`, con la posición de la `.so` en el APK de esa ejecución (`emulador.py posicion`). Cierra el límite del punto 12. Los límites no cambian: de 1 a 19, y 20 o más.

**Los 22 registros ya no existen:** los borré con la carpeta del emulador, sin copia. **El recuento nuevo no se ha pasado por ellos.** En su lugar hay 12 pasadas nuevas en Android 13 (`aosp_atd` x86_64, sin KVM), con la sección del puente del guion nuevo, recortada en una copia. Que sustituyan a los 22 lo decide el director.

La `.so` está en `2598000` en ese APK, y es el único valor de `offset` en los 12 registros.

| Pasada | Recuento de antes (mín. y máx.) | Nuevo (mín. y máx.) | Resultado |
|---|---|---|---|
| Buenas sin CheckJNI, 3 | 9 y 10 en las tres | 3 y 4 en las tres | Bien |
| Buenas con CheckJNI, 3 | 9 y 10 en las tres | 3 y 4 en las tres | Bien |
| Control, 3 | 10 y 243 en los tres | 4 y 243 en los tres | No vuelve en 90 s |
| Con la app compilada, como en la CI: buena sin CheckJNI, buena con CheckJNI y control | 3 y 4; 3 y 4; 4 y 248 | 3 y 4; 3 y 4; 4 y 248 | Bien, bien y no vuelve |

Sin compilar, la app pone 6 marcos en cada pila, sin `offset`; compilada, ninguno. En Android 16 no se ha medido.

**Tests,** en rojo antes: la línea exacta y las dos llamadas (`theEmulatorJobIsManualReadOnlyAndHasItsControls`), las pilas de las dos formas y sin posición (`theFramesOfTheAppAreNotOfTheCore`), el bucle (`aGoodRunOfTheBridgeCountsItsFrames`) y que en esa posición empiezan los bytes de la `.so` (`thePlaceOfTheCoreIsWhereItsBytesBegin`). `fa0-08.sh` usa `mapeado`, que ahora saca la posición de la misma función; no se ha ejecutado.

## 14. El código de salida del control, y el toque perdido (R65-5)

- **Punto 3, hecho:** el mensaje del control del puente dice cuánto tardó y con qué código de salida acabó. Solo informa. Un 137 a los 90 s es el tope de tiempo; antes de ese tope, el proceso se acabó solo.
- **Punto 2, sin hacer: choca con una guarda.** `WorkflowHardeningTest.theEmulatorJobIsManualReadOnlyAndHasItsControls` falla con «fa0-10.sh uses logcat». Solo admite logcat en las funciones de la lista `detectors`, y de ellas solo salen números. Lo pedido saca líneas enteras, y eso lo decide el director.

**Propuesta:** admitir una sola función más, `por_que_se_perdio`, fijada letra a letra, solo en `fa0-10.sh` y con una única llamada, la del toque perdido. Lee solo la etiqueta `InputDispatcher`, como mucho 3 líneas de 200 caracteres. Añade la hora de cada línea y la actual, porque las tres últimas pueden ser de antes del toque. La lista `detectors` y su regla de los números no cambian.

**Límite:** la app de prueba ignora los toques con otra ventana encima, y ese descarte no pasa por `InputDispatcher`. «Android no dice que lo haya descartado» no prueba que la app lo recibiera.

El parche está probado fuera del *commit*: con él solo falla esa guarda, y su caso en `aTapIsRepeatedOnlyWhenItIsSeenToBeLost` sale en rojo sin el arreglo. Falta escribir la excepción de la guarda.

## 15. El toque perdido, contado por la app y por Android (R65-6)

- **La app de prueba** enseña siempre `Toques: 0; tapados: 0.`, contado en `dispatchTouchEvent` con `ACTION_DOWN`. Es la última línea de la pantalla, así que no mueve nada de lo que `fa0-10.sh` toca o lee; su texto no contiene ninguno de los que el guion busca, y un test lo comprueba.
- **`motivos_del_toque`** (`comun.sh`, en `detectors`) saca ocho números de logcat con el `awk` de R65-6. Sin ocho números, o sin líneas leídas, dice «no se lee». Hay una sola llamada, la del toque perdido, y la guarda lo exige.
- **Cambio de texto, no pedido:** el mensaje decía «no ha llegado a la app», y sería falso con `Toques: 1`. Ahora dice «no ha pulsado el botón», también en el fallo final.
- **Rojos vistos:** los tests nuevos antes del código; y el rechazo de `por_que_se_perdio`, con la guarda aflojada a propósito para `fa0-10.sh`. Los textos de Android de los tests salen de `InputDispatcher.cpp` de `android-13.0.0_r1` y `android-16.0.0_r1`.
- **Sin ejecutar en Android:** quedaban 14 GB y otra tarea iba a montar un emulador. La línea en pantalla, la cuenta con toques reales y el `awk` y el `date` de Android los verá la CI; `motivos_del_toque` solo corre si se pierde un toque.

## 16. El toque que llega y no pulsa: la medida (R67)

- **`pulsa`:** el mensaje del toque perdido dice dónde se tocó, a cuántos segundos de abrir la app y dónde está el botón en la lectura de después. Sin esperas ni lecturas nuevas.
- **App de prueba:** tres líneas más, de 40 caracteres como mucho, apuntadas en variables normales y enseñadas 300 ms después del `ACTION_DOWN`; el contador de antes, igual.
  - «Movidos» cuenta una vez por dibujo, aunque se muevan varios botones, y se para en el último toque.
  - «En un botón» usa el sitio que Compose da a los seis botones en ese momento.
- **`fa0-08.sh`:** dice cuánto se ha movido «Antes de empezar» entre sus dos primeras lecturas. Se calcula después de tocar, así que no retrasa el toque.

**Medida en local, Android 13 (24-12-2026): el fallo no sale.**

| Qué | Botón | Toques | Sin pulsar |
|---|---|---|---|
| Instalar de cero, abrir y tocar | El del control | 20 | 0 |
| Lo mismo, tras arrancar en frío con los datos borrados | El del control | 3 | 0 |
| Instalar de cero, para ver las líneas nuevas (no pedido) | «Leer el informe» | 3 | 0 |

En los tres últimos, las líneas dan lo mismo: `Toques: 1; tapados: 0.`, `Soltados: 1; anulados: 0.`, `En un botón: 1; con foco: 1.` y `Movidos: 0`, con el toque entre 9,9 y 14,8 s después del primer dibujo.

**No descarta ninguna hipótesis.** Sin KVM el emulador es mucho más lento, y entre el primer dibujo y el toque pasan esos segundos; un movimiento de la pantalla en los primeros instantes ya habría acabado. Como manda R67, `pulsa` no se ha arreglado y la medida va en la siguiente CI.

`motivos_del_toque`, el `awk` y el `date` de Android funcionan en el emulador: ocho números en las 26 veces, con líneas leídas y sin descartes. `fa0-08.sh` no se ha ejecutado en Android.

## Revisión experto-seguridad-cripto

- Clave de la huella: con Android 13, `setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG)` y `setIsStrongBoxBacked` se llaman igual que antes (`BiometricVault.kt:141` y `:142`); su nivel lo dice `securityLevel` (`:154`). Desde la revisión, un test fija sus tres condiciones (`PlatformSourcesTest.kt:1136`). Sin cambio de alias, cifrado ni preferencias.
- Portapapeles: un solo `setPrimaryClip`, siempre después de `EXTRA_IS_SENSITIVE` (`Clipboard.kt:56`), con su test (`PlatformSourcesTest.kt:821`). El borrado por tiempo no cambia. La marca depende de que el teclado la respete, y ahora Ajustes lo dice.
- Al salir la copia en espera, desaparece un secreto que quedaba en memoria hasta aceptar. El código 2FA se calcula al copiar (`Clipboard.kt:48`).
- Imágenes hostiles: queda un solo camino, `decodeBounded` (`BoundedImageDecoder.kt:29`), con el tope de la cabecera antes de descomprimir.
- Los datos del caso D son inventados, y el trabajo no sube artefactos.

## Revisión Ingeniero Móvil Senior

- `MainActivity.kt:112`: `onTopResumedActivityChanged` existe desde Android 10, así que `onPause` y `onResume` no hacían nada en Android 13.
- `Pickers.kt`: una sola consulta, con `ComponentInfoFlags`.
- Difuminado: sigue en una sola función de `Glass.kt`, y el primer fotograma, sin posición conocida, sigue más opaco.
- `mipmap-anydpi` sin `-v26`: los mismos dos archivos.
- Con otro `applicationId`, la 3.0 nace sin datos ni ajustes: no hay migración.

## Revisión Doctor Rust PhD

- Sin cambios en `nucleo/`: ni código, ni `unsafe`, ni `Cargo.lock`, ni firmas JNI.
- `cargo ndk --platform 33` en `gradle/nucleo.gradle.kts:84`, `scripts/publicar/reproducir.sh:52` y `.github/workflows/build-apk.yml:938` y `:1013`, atados a `minSdk` por `VersionTest.kt:87`. Las páginas de 16 KB y FA0-10 con ese nivel, por medir en la CI.

## Textos para el Abogado Digital (revisión final)

**Textos suyos que no entran, por decisión del dueño (24-12-2026): no se dice nada del soporte de la 2.x.** De `abogado-android-13.md`:

- O-2 entera: `SECURITY.md` no cambia.
- De O-1, en el README, las tres opciones para quien tiene un Android anterior. Queda «**Clavero 3.0 necesita Android 13 o posterior.** En un Android anterior no se puede instalar.» (`README.md:31`).
- De O-1, el texto nuevo para las notas de `v2.1.2` («Esta versión ya no recibe arreglos…»): `docs/PUBLICAR.md` conserva el que tenía.
- Por hacer el día de la publicación, y fuera de este bloque: los textos de la web y del manual que hablan de los arreglos de la 2.1.2 tampoco deberían entrar.

O-1 y O-2 salían del criterio de «no callar un daño previsible» (su dictamen, línea 18), así que conviene que lo sepa en la revisión final.

Los demás suyos (el requisito, el paso 3 del README, R-1, R-2 y los de la parte 2) van tal cual. El paso 3 conserva «en este móvil o en el nuevo», y el del texto con caracteres raros, «Si sigue con la 2.1.2…»: no hablan de soporte. Estos otros no tenían texto literal suyo:

1. `AppearanceScreen.kt:106`, `STYLE_MORE`: «… flota sobre el fondo de la app. Esa barra, las demás barras y los diálogos difuminan el fondo de la app que tienen detrás. «Degradado» tiene…». Salen «Desde Android 12» y «en Android 8 a 11 son más opacos».
2. `AppearanceScreen.kt:115`: «Usa los colores que Android calcula del fondo de pantalla.»
3. `ToolTexts.kt:670`, `CLIPBOARD_CLEAR_SHORT`: empieza por «Si no estás usando la app, vacía el portapapeles…», sin «Desde Android 10».
4. README, `:91`, `:103`, `:105` y `:108`: sin las versiones de Android 8 a 12.
5. README, `:25`, `docs/privacidad.html` (la línea de la fecha, que no cambia) y `docs/ficha-google-play.md:3`: el identificador nuevo.
6. README, `:214`, y `docs/PUBLICAR.md`: qué hace **emulador-subida**; en el README, también lo que hace al final con una bóveda de la 3.0.
7. `docs/ficha-google-play.md:101`: «Las fotos HEIC, HEIF y AVIF», con coma, al quitar los paréntesis de R-2; y su cuenta de caracteres (`:69`), 75 menos.

La política conserva «desde Android 9» y «desde Android 12»: su dictamen dice que no cambia.
