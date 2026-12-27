# El director: Android 13 como mínimo en la 3.0 (R34)

Solo lectura; no he ejecutado nada del proyecto. La decisión del dueño no se reabre: aquí va cómo se aplica.

**Leído:**
- `minSdk = 26` está en `app/build.gradle.kts:30`.
- `cargo ndk --platform 26` está en cuatro sitios: `gradle/nucleo.gradle.kts:79`, `.github/workflows/build-apk.yml:930` y `:1005`, y `scripts/publicar/reproducir.sh:52`.
- Hay 34 usos de `SDK_INT` en `app/src/main`.
- Todos los emuladores de la CI son de Android 16 (`scripts/emulador/arrancar.sh:18-21`).
- Comprobado hoy en el repositorio de imágenes de Google: existen `system-images;android-33;aosp_atd;x86_64` y `…;android-33;google_apis;x86_64`.
- No hay bloque de `lint` propio, así que las ramas muertas darán avisos y no errores.

## R34-1. Cuándo entra: justo después del `applicationId`, antes de la parte 3

Tres commits seguidos, con una CI entera en la punta:
1. El `applicationId` nuevo (R28-4, R29-5), como estaba.
2. `minSdk = 33`, con una guarda que lo fije en el APK que se publica (en `check-manifest.sh` o en la puerta de la publicación) y el emulador del mínimo (R34-4). No se borra ninguna rama aquí.
3. `--platform 33` en los cuatro sitios, con un test que los ate al `minSdk`.

- **Por qué antes de la parte 3:** ni la bóveda en Rust ni el campo de la parte 4 deben escribirse ni medirse para versiones que ya no existen. Las medidas que son puerta de la etiqueta (tamaños, `reproducible`, FA0-10) tienen que tomarse sobre los binarios definitivos.
- **Por qué no en la 4 bis:** esa parte cambia el comportamiento (`targetSdk` 37). Esto solo cambia dónde se instala y qué ramas sobran.
- **Las `.so`:** el nivel del NDK nunca puede ser mayor que el `minSdk`, y lo recomendado es que sea igual. Va en commit aparte para poder deshacerlo solo.
  - Vuelve a mí si con él cambia `prueba-abort` (FA0-10), falla `reproducible` o crece alguna `.so`.
  - En ese caso se vuelve a 26, que sigue siendo válido, y el `minSdk` se queda.
- **Coste si me equivoco:** deshacer un commit.
- **Aviso:** la 4 bis sube a `targetSdk` 37 dentro de la 3.0, así que la firma v3.2 de R31-4 vuelve a mí en esa parte.

## R34-2. Qué se limpia: un bloque propio, antes de la parte 3, en dos commits

**Commit A, mecánico.** Cada comparación de `SDK_INT` con una versión de 33 o menos se sustituye por su valor y se simplifica; nada más.
- Archivos: `BiometricVault`, `HeifToJpeg`, `QrFromImage`, `RedactRender`, `MainActivity`, `Glass`, `Theme`, `Pickers`, las dos ramas de `Clipboard` y lo que cuelga de ellas en `AppearanceScreen`, `RedactScreen`, `PhotoCleanScreen` y `ToolTexts`.
- También la carpeta `mipmap-anydpi-v26`.
- **No se tocan** las ramas de Android 14 (`SecureWindow.kt`, «Transparente»).

**Commit B, el aviso A14 del portapapeles.** Va aparte porque quita una pantalla, un ajuste, textos, tests y flujos de Maestro.

- **Guarda nueva:** un test de código fuente que falle si en `app/src/main` queda una comparación de `SDK_INT` con una versión de 33 o menos.
- **Revisión:** una sola, con Ingeniero Móvil Senior y `experto-seguridad-cripto` (`BiometricVault` y `Clipboard`). El oráculo no se toca.
- **Por qué no «cada parte lo suyo»:** las ramas muertas se portarían y se revisarían varias veces, y llegarían a la auditoría final. En Android 13 o posterior ya no se ejecutan, así que quitarlas no cambia el comportamiento.
- No hay datos que migrar: con el `applicationId` nuevo, la 3.0 nace sin claves ni ajustes anteriores.
- Las dos líneas `minSdk=26` de `scripts/emulador/subida.py:273` y `:278` se miran al hacerlo: la que describe el APK publicado de la 2.1.2 se queda.
- **Coste si me equivoco:** una condición mal simplificada. La cazan los tests y los emuladores de los dos extremos.

## R34-3. La puerta 2 de R33-5 pasa a ser Android 13 (API 33)

- **R33-3 queda sin objeto:** no hay diagnóstico de Android 9. DD-5 pasa a decir Android 13.
- **Puerta 2, nueva:** la parte 4 mide el campo en los dos extremos, API 33 y la más alta, con controles válidos. En API 33 va todo lo que la imagen permita, no solo B1 a B3 y B7.
- La regla «no se usa por debajo de lo medido» ya no sirve, porque no hay nada por debajo. Si el campo falla en API 33 y no se arregla en las rondas de la parte 4, vuelve a mí.
- **Ahora, para la 0 bis:** una pasada reducida en API 33 (B1 a B3 y B7), **un solo intento**, con el modo `google33` en lugar de `google28`.
  - No bloquea el veredicto ni el cierre.
  - Si la imagen no arranca o los controles no valen, pasa a la parte 4 sin diagnóstico.
  - Si «Propio» falla con controles válidos, vuelve a mí.
- **La pregunta al dueño (DO-2 y DO-3) ya no espera.** En «qué no se ha probado» se escribe «Android 13 a 15», no «8 a 15».
- La pasada de cierre de la 0 bis sigue en Android 16.
- **Coste si me equivoco:** una ejecución corta de la CI.

## R34-4. La CI

- **El mínimo:** `emulador` y `prueba-abort` corren en dos extremos, API 33 (`aosp_atd`, modo nuevo en `arrancar.sh`) y API 36, con los mismos disparadores que hoy.
  - FA0-10 deja de estar «sin medir en Android 8 a 15»: se mide en 13 y queda sin medir en 14 y 15.
  - Un rojo de FA0-10 en API 33 vuelve a mí.
- `emulador-16k` sigue solo en 36: las páginas de 16 KB son de Android 15 o posterior.
- **`emulador-subida` y el caso D:** no cambian (R28-3), y siguen en la imagen de Android 16, donde ya está comprobado el selector de archivos. El APK publicado de la 2.1.2 se instala igual en Android 13 o posterior.
- **Lo nuevo es de textos, no de CI:** quien tenga la 2.x en un Android anterior pasa su bóveda con una copia `.sgbak` a otro móvil. Eso es «Importar copia», ya cubierto por las copias reales de la 2.x de R28-5; el formato no depende del Android que la hizo. **(Corregido por R81, 27-12-2026: en Android 13, una copia con adjuntos sale dañada.)**
- Las casillas del README para «Android 8 a 12» se marcan como «no aplica a la 3.0»; no se borra la historia.
- La tabla de R25 (NFC por versión de Android) se recorta a Android 13 y posteriores.
- **Coste si me equivoco:** minutos de CI.

## R34-5. armv7: se queda, con una puerta; quitarla es decisión del dueño

- **Sigue teniendo sentido.** Hay móviles de entrada con Android 13 y sistema de 32 bits. Sin esa `.so` la instalación falla sin explicación.
- **Pero nunca se ha ejecutado:** x86_64 corre en los emuladores y arm64 en `medidas-arm64`; armv7 solo se compila.
- **Puerta de la etiqueta:** los tests del núcleo (vectores y diferenciales) ejecutados en 32 bits ARM, en la CI. Cómo hacerlo lo propone el carril del núcleo; no lo he comprobado.
- **Regla:** no se publica una ABI que no se haya ejecutado nunca. Si antes de la etiqueta no se puede, armv7 sale del APK, con el visto bueno del dueño y con su texto.
- **Coste si me equivoco:** unos 0,4 MB de APK y un trabajo más de CI. O, si se quita, dejar fuera los móviles más baratos.

## R34-6. Dictamen corto del Abogado ahora

Es una decisión de diseño que deja usuarios fuera. Se le pide un dictamen corto «al principio», junto con los textos de `abogado-clave-nueva.md` (variante A), que ganan esta frase. Las tres preguntas están abajo.

## Para el dueño (armv7, en palabras llanas)

«¿La 3.0 debe poder instalarse también en móviles de 32 bits con Android 13, que suelen ser los de gama de entrada?»
- **Sí (recomendado):** el APK pesa unos 0,4 MB más y antes de publicar hay que ejecutar el núcleo en 32 bits. Hasta hoy solo se ha compilado. Si esa prueba no se puede hacer, te lo vuelvo a preguntar.
- **No:** en esos móviles la instalación falla y se quedan con la 2.1.2. Hay que decirlo en el README, la web y las notas.
- Dato que ayuda: qué hace EgtKorin con los 32 bits.

## Revisión experto-seguridad-cripto

- Las ramas de `BiometricVault` y `Clipboard` por debajo de 33 quedan como código muerto. Quitarlas no cambia lo que corre en Android 13 o posterior.
- El aviso A14 solo existía para Android 8 a 12 (`android/Clipboard.kt:47`).
- La guarda del `minSdk` en el APK firmado evita publicar por error uno que se instale en un Android donde ya no se prueba.

## Revisión Ingeniero Móvil Senior

- `app/build.gradle.kts:30`; `scripts/emulador/arrancar.sh:18-21`; `subida.py:273`, `:278`.
- Las ramas de Android 14 se quedan (`SecureWindow.kt`, `TRANSPARENT_MIN_SDK`).
- La web dice hoy «Android 8.0 o posterior» (`origin/gh-pages:docs/index.html:46`, `:150`, `:192`).

## Revisión Doctor Rust PhD

- `--platform` en `gradle/nucleo.gradle.kts:79`, `build-apk.yml:930` y `:1005`, y `reproducir.sh:52`: los cuatro iguales entre sí y al `minSdk`, con test.
- armv7 se compila en `nucleo.gradle.kts:80` y nunca se ejecuta.
- No he comprobado qué cambia en los binarios con el nivel 33.

## Textos para el Abogado Digital

**Preguntas:**
1. ¿Hay algún deber con quien usa hoy la 2.x en Android 8 a 12 (app gratuita, sin datos), más allá de decirlo claro?
2. ¿Cómo se ofrece la 2.1.2, que queda sin arreglos: se enlaza desde la web con aviso, o solo se dice que existe?
3. Cuándo cambia cada texto.

**Textos propuestos:**
- **README y notas de la 3.0:** «Clavero 3.0 necesita Android 13 o posterior. En un Android anterior no se puede instalar: puedes seguir con la 2.1.2, que no tendrá más versiones ni arreglos, tampoco de seguridad, o pasar tu bóveda con una copia a un móvil con Android 13 o posterior.»
- Las notas dicen también, sin rodeos, que la 2.1.2 no recibe los arreglos de la 3.0.
- **Web y manual:** las tres frases de `index.html` pasan a «Android 13 o posterior», solo cuando la *release* de la 3.0 esté publicada (regla de la web).
- **Ficha de Play (`docs/ficha-google-play.md:111`):** sobra «desde Android 12»; «desde Android 14, «Transparente»» se queda.
- **Se quitan de la app:** el aviso A14, los textos de HEIC y AVIF «en este Android», y «sin difuminar en Android 8 a 11».
- **Política:** se repasa por si nombra el aviso A14.
- **Si armv7 sale:** su frase en los tres sitios.

## Para `progress.md`

- **R34-1 (director):** `minSdk` 33 entra en tres commits seguidos antes de la parte 3: el `applicationId` (R29-5), `minSdk = 33` con su guarda en el APK publicado y el emulador del mínimo, y `--platform 33` en los cuatro sitios con un test que los ate. El tercero se puede deshacer solo; vuelve al director si cambia FA0-10, `reproducible` o el tamaño de una `.so`. La v3.2 (R31-4) vuelve en la parte 4 bis.
- **R34-2:** limpieza en un bloque propio antes de la parte 3. Commit A, mecánico (toda comparación de `SDK_INT` con 33 o menos, y `mipmap-anydpi-v26`); commit B, el aviso A14. Guarda de código fuente; una revisión; no se tocan las ramas de Android 14 ni el oráculo.
- **R34-3:** R33-3 queda sin objeto. La puerta 2 de R33-5 es API 33 y la más alta, con todo lo que la imagen permita; un fallo en 33 que no se arregle vuelve al director. Para la 0 bis, una pasada reducida en API 33, un intento, sin bloquear. DO-2 y DO-3 se preguntan ya, con «Android 13 a 15, sin probar».
- **R34-4:** `emulador` y `prueba-abort`, en API 33 y 36; `emulador-16k`, solo en 36; `emulador-subida` y el caso D, sin cambios y en Android 16. FA0-10 queda sin medir en 14 y 15. La tabla de R25 se recorta a Android 13 y posteriores.
- **R34-5:** armv7 se queda, con puerta de la etiqueta: los tests del núcleo ejecutados en 32 bits ARM. No se publica una ABI que no se haya ejecutado; si no se puede, sale del APK con decisión del dueño. Pregunta al dueño, con recomendación «sí, mantenerla».
- **R34-6:** dictamen corto del Abogado ahora, con los textos de la variante A: deberes con quien se queda en Android 8 a 12, cómo se ofrece la 2.1.2 y cuándo cambia cada texto.
- **Sin comprobar por el director:** que la imagen de API 33 arranque en el *runner* y traiga Gboard y TalkBack; qué cambia en las `.so` con el nivel 33; cómo ejecutar armv7 en la CI; si la política nombra el aviso A14.
