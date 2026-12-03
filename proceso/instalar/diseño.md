# Web de Clavero: descarga directa y «Cómo instalarla» — diseño

Fecha: 3-12-2026. Rama: `ccr-5066a9d8-e0t3z9-instalar`, desde `gh-pages` en `06c93cf` (PR #27). Estado: borrador, pendiente del visto bueno del Abogado al principio, de `experto-seguridad-cripto` y de la aprobación del dueño.

## 1. Qué es y por qué

Peticiones del dueño:

- **(2-12-2026, parte del 2-12-2026, §4.1)** Un apartado «Cómo instalarla» en la web, con el vídeo de instalar (`clavero-instalar.mp4`, rama `ccr-0aa27f95-u038cd-web`, `proceso/promo/`) alojado en la propia web, gratis; los mismos pasos por escrito, para quien no pueda verlo con sonido, y el enlace al capítulo 1 del manual.
- **(3-12-2026)** «Descargar el APK» descarga el APK directamente, sin pasar por la página de *Releases* de GitHub, y debajo, más pequeño, un enlace que descarga directamente el `.sha256`.
- **(3-12-2026)** El manual no se reescribe: basta un enlace que descargue el PDF directamente.

Por qué: quien llega desde el móvil hoy aterriza en la página de *Releases*, que es técnica, y tiene que buscar los dos archivos entre los «Assets». Y no hay ninguna ayuda para el paso que más falla: Android y las marcas bloquean la instalación de un APK.

## 2. Objetivos, no objetivos y antiobjetivos

**Objetivos**
- Un toque en «Descargar el APK» baja `Clavero-vX.Y.Z.apk`; un toque en el enlace de debajo baja `Clavero-vX.Y.Z.apk.sha256`.
- Quien no sabe instalar un APK lo consigue con el vídeo o con los pasos escritos, y vuelve a dejar el móvil protegido al acabar.

**No objetivos**
- Reescribir el manual o regenerar el PDF (su capítulo 1 sigue diciendo «Abre la página de descargas…», que sigue siendo válido).
- Rutas de otras marcas (Samsung, Xiaomi, OPPO…): no se inventan (dueño, 2-12-2026).
- Android 12 o anterior: no se mencionan (dueño, 2-12-2026).
- Cambiar cómo se publica la app (`main`, CI, nombres de los APK).

**Antiobjetivos**
- Que la web cargue algo de fuera o guarde algo: el vídeo se sirve desde la propia web y sigue sin haber scripts, cookies ni almacenamiento.
- Que el consejo de apagar la protección de la marca suene a «apágala y ya»: siempre «solo para instalar» y «vuelve a encenderla al acabar».
- Que un enlace directo apunte a una versión que no es la publicada.
- Que el vídeo haga pesada la página para quien no lo mira.

## 3. Restricciones

- GitHub Pages desde `gh-pages` / `docs`, sin cabeceras propias: la CSP va en el `<meta>` y `check-textos` exige que sea exactamente la del diseño (`CSP` en `scripts/check-textos.mjs`).
- `comprobarVersionWeb`: toda versión que salga en el texto o en los enlaces de la web tiene que ser la `versionName` de `main`, y solo puede salir en «Descargar» y «Manual». El apartado nuevo no nombra ninguna versión.
- `comprobarNadaDeFuera`: solo URL absolutas al repositorio o al sitio; ningún `<video>`/`<source>` de fuera.
- `gh-pages` protegida: todo entra por un PR con el check «textos»; el despliegue lo aprueba el dueño.
- Reglas de textos del proyecto (palabras prohibidas, nombres de otras apps solo donde diga el Abogado, «Ilustración: …»).

## 4. Enfoques (descarga directa)

1. **Enlaces directos a los archivos de la versión** (`https://github.com/Egt17baa/Seguridad/releases/download/vX.Y.Z/Clavero-vX.Y.Z.apk` y `….apk.sha256`). GitHub los sirve con `Content-Disposition: attachment` (comprobado el 3-12-2026), así que el navegador descarga sin abrir ninguna página. Con cada versión se cambia el número, en el repaso que ya se hace (README de esta rama, «Con cada versión de la app»).
2. **Una copia con nombre fijo en cada *release*** (`Clavero.apk`) y el enlace `releases/latest/download/Clavero.apk`. La web no se tocaría por versión, pero cambia la publicación de la app y el `.sha256` nombraría otro archivo.
3. **El APK dentro de la web.** Duplica lo publicado en GitHub, pesa en `gh-pages` con cada versión y deja dos fuentes que mantener iguales.

**Elegido: 1 (dueño, 3-12-2026).** Es lo más simple, no toca la app ni la CI, y el nombre del archivo es el que dice el `.sha256`.

## 5. Cómo queda

### 5.1 «Descargar»

- El botón «Descargar el APK» enlaza a `…/releases/download/vX.Y.Z/Clavero-vX.Y.Z.apk`.
- Debajo, un enlace pequeño (no un botón primario): «Descargar su suma (`.sha256`)», a `…/releases/download/vX.Y.Z/Clavero-vX.Y.Z.apk.sha256`.
- «Ver el código» se queda. Se añade un enlace discreto «Todas las versiones», a `…/releases`, para quien quiera la página de GitHub (propuesta de Claude: sin él, ya no hay camino a versiones anteriores ni a las notas).
- El paso 1 deja de decir «de la misma página» y dice que se descargan con el botón y con el enlace de debajo.
- Un `download` en un enlace a otro sitio no lo respeta el navegador, así que no se pone; la descarga la garantiza la cabecera de GitHub.

### 5.2 «Cómo instalarla» (sección nueva, `id="instalar"`, justo después de «Descargar»)

- **El vídeo**: `<video controls preload="none" poster="…" playsinline>` con `docs/assets/instalar.mp4` y una imagen de portada `docs/assets/instalar-poster.png` (un fotograma del vídeo, sin la versión en lo posible). Vertical (1080×1920 de origen), mostrado con un ancho máximo para que no ocupe toda la pantalla en un ordenador.
- **Peso**: se recomprime a 720×1280 con H.264 y AAC (licencias de los códecs: el MP4 es un archivo, no se distribuye ningún códec); objetivo ≤ 4 MB (hoy 8,5 MB). `preload="none"`: nada se baja hasta que alguien le da a reproducir.
- **CSP**: se añade `media-src 'self'` (y la constante `CSP` de `check-textos.mjs` cambia igual). Nada más cambia.
- **Los pasos escritos** (los mismos del guion, `proceso/promo/guiones/instalar.txt`), en una lista numerada visible:
  1. Desde el móvil, toca «Descargar el APK» y el enlace de su suma.
  2. Abre el APK desde «Descargas». La primera vez, Android pide permiso: toca «Ajustes» y activa «Permitir de esta fuente».
  3. Algunas marcas añaden una protección propia que bloquea la instalación. En un Honor, por ejemplo, está en Ajustes → Seguridad y privacidad → Protección avanzada → Protección del dispositivo, y pide la huella. Apágala solo para instalar.
  4. Toca «Instalar». Si sale Play Protect, toca «Analizar app» y, cuando termine, «Instalar».
  5. Muy importante: al acabar, vuelve a encender esa protección y, si quieres, quita el permiso que diste.
  
  Y una línea: antes de instalar, comprueba la suma (enlace a «Cómo comprobar la descarga», `#descargar`) y el manual, capítulo 1.
- **Avisos**: «Ilustración: tu móvil puede verse distinto.» y «Para Android 13 o posterior; los nombres y el sitio de cada opción cambian según la marca.» (texto a revisar por el Abogado).
- **El manual**: enlace «Manual, capítulo 1 (PDF)» a `manual/clavero-manual.pdf`, con el atributo `download` (mismo sitio, el navegador lo respeta). No se reescribe ni se regenera.
- **Navegación**: una entrada «Instalar» en el menú de arriba (propuesta de Claude).

### 5.3 Comprobaciones

- `check-textos`: la CSP nueva; los dos enlaces directos de «Descargar» existen y llevan la versión de la app (`comprobarVersionWeb` ya los mira; se añade que estén); la sección `instalar` tiene los cinco pasos y no nombra ninguna versión; el `.mp4` y el póster existen y el `.mp4` no pasa de un tope (5 MB).
- `check-web`: el tipo `.mp4` en su servidor, el vídeo no se pide al cargar la página (`preload="none"`), sin *scroll* horizontal de 320 a 1920 px con la sección nueva.

## 6. Textos para el Abogado (al principio)

- «Play Protect» y «Honor» en la web (texto de los pasos y dentro del vídeo, incluida la pantalla simulada de Play Protect: «Envía la app a Google para que la analice»). Si hace falta, ampliar la línea de marcas.
- El consejo de apagar la protección de la marca y volver a encenderla, y «Analizar app» (que manda la app a Google, no datos de quien la usa).
- Que el vídeo y el póster enseñan `Clavero-v2.1.2.apk`: con cada versión, o se rehace el vídeo o se acepta como ilustración («Ilustración: tu móvil puede verse distinto»).
- Si la política tiene que decir algo del vídeo (se sirve desde la propia web, como el PDF; no cambia nada de lo que dice «Esta web»).

## 7. Para `experto-seguridad-cripto`

- El consejo de apagar la protección de la marca «solo para instalar» y volver a encenderla: ¿es correcto y suficiente? ¿Qué riesgo queda mientras está apagada?
- Descarga directa: el `.sha256` viene del mismo sitio que el APK, así que solo prueba que la descarga llegó entera; la defensa frente a un APK cambiado sigue siendo la firma (ya lo dice la web). Que no se pierda ese matiz.
- `media-src 'self'`: el cambio mínimo de la CSP.

## 8. Lo que decide el constructor

- El texto exacto del enlace de la suma y de «Todas las versiones», dentro de las reglas.
- El fotograma del póster y los parámetros de compresión, con el tope de peso.
- El estilo de la sección, con lo que ya tiene `web.css`.
