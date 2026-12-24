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
- `:app:assembleDebug :app:lintDebug`: BUILD SUCCESSFUL. `scripts/check-manifest.sh` sobre ese APK: OK. Con `--release` no se ha pasado a ningún APK de publicación: la guarda de `minSdk` solo está probada con los APK simulados de `EarlyExitPipeTest`.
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
