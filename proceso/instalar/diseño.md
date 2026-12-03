# Web de Clavero: descarga directa y «Cómo instalarla» — diseño

Fecha: 3-12-2026. Rama: `ccr-5066a9d8-e0t3z9-instalar`, desde `gh-pages` en `06c93cf` (PR #27). Estado: con el visto bueno del Abogado al principio («se puede seguir, con cambios», `proceso/instalar/abogado-inicio.md`, O-1 a O-6 y R-1 a R-6) y la revisión de `experto-seguridad-cripto` (`proceso/instalar/experto-seguridad.md`, S-1 a S-11), aplicados abajo. Decisiones del dueño (3-12-2026) en §9; diseño aprobado por el dueño (3-12-2026).

## 1. Qué es y por qué

Peticiones del dueño:

- **(2-12-2026, parte del 2-12-2026, §4.1)** Un apartado «Cómo instalarla» en la web, con el vídeo de instalar (`clavero-instalar.mp4`, rama `ccr-0aa27f95-u038cd-web`, `proceso/promo/`) alojado en la propia web, gratis; los mismos pasos por escrito, para quien no pueda verlo con sonido, y el enlace al capítulo 1 del manual.
- **(3-12-2026)** «Descargar el APK» descarga el APK directamente, sin pasar por la página de *Releases* de GitHub, y debajo, más pequeño, un enlace que descarga directamente el `.sha256`.
- **(3-12-2026)** El manual no se reescribe: basta un enlace que descargue el PDF directamente.

Por qué: quien llega desde el móvil hoy aterriza en la página de *Releases*, que es técnica, y tiene que buscar los dos archivos entre los «Assets». Y no hay ninguna ayuda para el paso que más falla: Android y las marcas bloquean la instalación de un APK.

## 2. Objetivos, no objetivos y antiobjetivos

**Objetivos**
- Un toque en «Descargar el APK» baja `Clavero-vX.Y.Z.apk`; un toque en el enlace de debajo baja `Clavero-vX.Y.Z.apk.sha256`.
- Quien no sabe instalar un APK lo consigue con el vídeo o con los pasos escritos, y deja el móvil protegido al acabar.

**No objetivos**
- Reescribir el manual o regenerar el PDF (su capítulo 1 sigue diciendo «Abre la página de descargas…», que sigue siendo válido).
- Rutas de otras marcas (Samsung, Xiaomi, OPPO…): no se inventan (dueño, 2-12-2026).
- Android 12 o anterior: no se mencionan (dueño, 2-12-2026).
- Cambiar cómo se publica la app (`main`, CI, nombres de los APK).
- Cambiar la política de privacidad ahora (Abogado, §1: «Esta web» sigue siendo cierto; R-1, para la próxima vez que se toque).

**Antiobjetivos**
- Que la web cargue algo de fuera o guarde algo: el vídeo se sirve desde la propia web y sigue sin haber scripts, cookies ni almacenamiento.
- Que el consejo de apagar la protección de la marca suene a «apágala y ya».
- Que un enlace directo apunte a una versión que no es la publicada.
- Que el vídeo haga pesada la página para quien no lo mira.
- Que la licencia del pie parezca cubrir el vídeo, cuya voz tiene sus propias condiciones.

## 3. Restricciones

- GitHub Pages desde `gh-pages` / `docs`, sin cabeceras propias: la CSP va en el `<meta>` y `check-textos` exige que sea exactamente la del diseño (`CSP` en `scripts/check-textos.mjs:43-44`).
- `comprobarVersionWeb`: toda versión que salga en el texto o en los enlaces de la web tiene que ser la `versionName` de `main`, y solo puede salir en «Descargar» y «Manual». La sección nueva no nombra ninguna versión.
- `comprobarNadaDeFuera`: solo URL absolutas al repositorio o al sitio; ningún `<video>`/`<source>` de fuera.
- `gh-pages` protegida: todo entra por un PR con el check «textos»; el despliegue lo aprueba el dueño.
- Reglas de textos del proyecto: palabras prohibidas, nombres de otras apps solo en las líneas de marcas, «Ilustración: …», ningún dato del dueño.
- La voz del vídeo (ElevenLabs, voz «Íñigo», plan gratuito, 2-12-2026): según la ayuda de ElevenLabs, el plan gratuito exige poner «elevenlabs.io» en el título al publicar y solo admite uso no comercial (Abogado, O-2; a confirmar por el dueño, §9).

## 4. Enfoques (descarga directa)

1. **Enlaces directos a los archivos de la versión** (`https://github.com/Egt17baa/Seguridad/releases/download/vX.Y.Z/Clavero-vX.Y.Z.apk` y `….apk.sha256`). GitHub los sirve con `Content-Disposition: attachment` (comprobado el 3-12-2026), así que el navegador descarga sin abrir ninguna página. Con cada versión se cambia el número, en el repaso que ya se hace (README de esta rama, «Con cada versión de la app»).
2. **Una copia con nombre fijo en cada *release*** (`Clavero.apk`) y el enlace `releases/latest/download/Clavero.apk`. La web no se tocaría por versión, pero cambia la publicación de la app y el `.sha256` nombraría otro archivo.
3. **El APK dentro de la web.** Duplica lo publicado en GitHub, pesa en `gh-pages` con cada versión y deja dos fuentes que mantener iguales.

**Elegido: 1 (dueño, 3-12-2026).** Es lo más simple, no toca la app ni la CI, y el nombre del archivo es el que dice el `.sha256`.

## 5. Cómo queda

### 5.1 «Descargar»

- «Clavero X.Y.Z para Android 8.0 o posterior, desde GitHub.» se queda (R-5).
- El botón «Descargar el APK» enlaza a `…/releases/download/vX.Y.Z/Clavero-vX.Y.Z.apk`, con `rel="noopener noreferrer"` y sin `download` (entre sitios el navegador lo ignora; la descarga la garantiza la cabecera de GitHub, S-6).
- Debajo, un enlace pequeño (no un botón primario): «Descargar su suma (`.sha256`)», a `…/releases/download/vX.Y.Z/Clavero-vX.Y.Z.apk.sha256`.
- «Ver el código» se queda, y un enlace discreto «Todas las versiones», a `…/releases` (propuesta de Claude; el Abogado lo ve bien, R-5).
- Paso 1: «el archivo `Clavero-vX.Y.Z.apk` con el botón, y su `Clavero-vX.Y.Z.apk.sha256` con el enlace de debajo» (en lugar de «de la misma página»).
- En «Cómo comprobar la descarga», tras la frase de la suma (S-4):
  > La suma viene del mismo sitio que el APK: si alguien cambiara los dos en GitHub, seguirían coincidiendo. Por eso cuenta también la firma, que solo puede poner quien tiene la clave del autor.

### 5.2 «Cómo instalarla» (sección nueva, `id="instalar"`, justo después de «Descargar»)

**El vídeo**, en un `<figure>`:
- Título visible y nombre accesible del `<video>` (`aria-labelledby`), O-2: «Vídeo: cómo instalar Clavero (1 minuto). Voz sintética hecha con elevenlabs.io.» («elevenlabs.io» como texto, sin enlace.)
- `<video controls preload="none" playsinline poster="assets/instalar-poster.png" width height>` con `<source src="assets/instalar.mp4" type="video/mp4">` y, dentro, un enlace de respaldo al mismo MP4. Sin `autoplay`, `crossorigin` ni `controlslist` (S-9).
- Subtítulos: una pista `<track kind="captions" srclang="es" src="assets/instalar.vtt" label="Español">` sacada del guion, con los tiempos de la voz (R-2; propuesta del Abogado que Claude hace suya: es poco trabajo y ayuda a quien no puede oírlo).
- Vertical (1080×1920 de origen), con un ancho máximo para que no ocupe toda la pantalla en un ordenador.
- Peso: se recomprime a 720×1280, H.264 y AAC, `-movflags +faststart`; objetivo ≤ 4 MB (hoy 8,5 MB). Sin metadatos heredados (`-map_metadata -1`, sin capítulos ni portadas del MP3 de la voz); solo pueden quedar `encoder` y, si se quiere, el `title` con la atribución (O-6, S-7).
- Póster: un fotograma sin la versión y que no sea la pantalla de Play Protect (O-1.4), exportado sin bloques de texto (`tEXt`, `iTXt`, `zTXt`, `eXIf`). Se repasan los fotogramas: sin hora real, operador, notificaciones, modelo del móvil ni número de compilación (S-7, O-6).

**Justo debajo del vídeo, a la vista** (O-5):
> Ilustración: tu móvil puede verse distinto. El nombre del archivo que sale en el vídeo es de ejemplo: descarga siempre el de esta página.
>
> Los pasos son los de Android 13 o posterior; los nombres y el sitio de cada opción cambian según la marca. Clavero funciona desde Android 8.0.

Con esto el vídeo no se rehace en cada versión; sí si cambia algo de lo que enseña.

**Los pasos escritos**, en una lista numerada visible (O-3 y O-4 del Abogado con S-1 a S-3 del experto; el paso 5 sigue al experto, ver §7):
1. Desde el móvil, toca «Descargar el APK» y, debajo, el enlace de su suma. Si puedes, comprueba la suma antes de seguir, por ejemplo desde un ordenador (lo explica «Cómo comprobar la descarga»).
2. Abre el APK desde «Descargas». La primera vez, Android te pide permiso: toca «Ajustes» y activa «Permitir de esta fuente» para la app con la que lo abriste.
3. Si aun así la instalación se bloquea, puede ser una protección propia de la marca de tu móvil. En un Honor, por ejemplo, está en Ajustes → Seguridad y privacidad → Protección avanzada → Protección del dispositivo, y te pedirá la huella. Si decides apagarla, que sea solo para instalar este APK: mientras está apagada, el móvil te protege menos, así que no abras ni instales nada más.
4. Toca «Instalar». Si sale Play Protect, toca «Analizar app»: el móvil envía el APK para que Play Protect lo analice. Si no encuentra nada, toca «Instalar». Si dice que la app es dañina, no la instales: borra el archivo y vuelve a descargarlo desde esta web.
5. Muy importante: en cuanto acabes, vuelve a encender esa protección y quita «Permitir de esta fuente» (en Ajustes, búscalo como «Instalar apps desconocidas»). Con cada actualización tendrás que darlo otra vez.

**Debajo de los pasos:**
> Si activaste la Protección avanzada del propio Android, no la apagues para instalar Clavero. (S-5)
>
> La suma solo prueba que el archivo llegó entero. Lo que prueba que es de Clavero es la firma: lo explica «Cómo comprobar la descarga». (S-4)

Y el enlace al manual (R-3): «Manual en PDF (la instalación está en el capítulo 1)», a `manual/clavero-manual.pdf`, con `download` (mismo sitio). No se reescribe ni se regenera.

Nunca sale «Google», «Google Play» ni «Google Play Protect» en los pasos (O-1.3), ni logotipos, iconos o colores de Google, Play Protect u Honor (O-1.4). No se dice ni se da a entender que el Honor sea el móvil del autor (O-6.4).

**Navegación:** una entrada «Instalar» en el menú de arriba (propuesta de Claude).

### 5.3 Pie

Dos líneas nuevas, sin tocar `LINEA_R3` ni `LINEA_R4` (que están también en el colofón del manual, que no se regenera):
- Después de `LINEA_R4` y su enlace (O-2.2):
  > El vídeo «Cómo instalarla» no entra en esa licencia: su voz sintética se hizo con el plan gratuito de elevenlabs.io y sigue las condiciones de ese servicio.
- Después de `LINEA_R3` (O-1.1):
  > Play Protect es una marca de Google LLC. Honor es una marca de su titular. Se nombran solo para explicar cómo instalar Clavero, y Clavero no tiene relación con ellas.

### 5.4 Comprobaciones

- `check-textos`:
  - la CSP nueva: la de ahora más `media-src 'self'`, en el `<meta>` y en la constante a la vez (S-8);
  - los dos enlaces directos de «Descargar» están y llevan la versión de la app (`comprobarVersionWeb` ya mira la versión);
  - la sección `instalar` existe, tiene los cinco pasos, la línea de S-5, los rótulos de O-5 y el título de O-2, y no nombra ninguna versión;
  - las dos líneas nuevas del pie, fijadas como constantes; la de marcas se quita del texto antes de buscar nombres de otras apps, como `LINEA_R3` (O-1.2);
  - el `.mp4`, el póster y el `.vtt` existen; el `.mp4` no pasa de 5 MB;
  - el MP4 y el PNG no llevan rutas (`/home/`, `/Users/`, `C:\`, `file://`), correos ni bloques de texto del PNG (O-6.3); el constructor elige cómo (sin añadir dependencias).
- `check-web`: los tipos `.mp4` y `.vtt` en su servidor; el vídeo no se pide al cargar la página; sin *scroll* horizontal de 320 a 1920 px con la sección nueva.
- README de esta rama, «Con cada versión de la app»: antes de fusionar, `curl -sIL` a los dos enlaces directos (200 y `attachment`) (S-6). Y apuntar el plan, la fecha y la voz del vídeo, con sus condiciones (O-2.4), y las fuentes y emojis con los que se dibujó, con su licencia (R-4).
- Tras desplegar: `curl -sI` del MP4 en Pages (`video/mp4`) y una petición `Range` (206), necesaria para Safari en iOS (S-9).

## 6. Revisión del Abogado al principio (resumen)

«Se puede seguir, con cambios» (`abogado-inicio.md`). O-1 marcas (§5.2, §5.3), O-2 voz sintética (§5.2, §5.3, §9), O-3 los pasos condicionales y con advertencia (§5.2), O-4 «Analizar app» sin afirmar qué datos envía (§5.2), O-5 rótulos del vídeo (§5.2), O-6 sin metadatos ni datos del dueño (§5.2, §5.4). Recomendados: R-1 la política, la próxima vez; R-2 subtítulos (sí); R-3 texto del enlace del manual (sí); R-4 fuentes del vídeo en el README (sí); R-5 «desde GitHub» y «Todas las versiones» (sí); R-6 la ruta de Honor, comprobada en un móvil real, con fecha (§9).

## 7. Revisión de `experto-seguridad-cripto` (resumen) y lo decidido entre los dos

S-1 orden y advertencia del paso 3; S-2 quitar el permiso de la fuente, recomendado y no «si quieres»; S-3 qué hacer si Play Protect avisa de una app dañina; S-4 la suma, «si puedes» y lo que no prueba; S-5 la Protección avanzada de Android; S-6 enlaces fijos (comprobarlos con `curl` en cada versión; al dueño, *releases* inmutables); S-7 metadatos; S-8 `media-src 'self'`, el mínimo; S-9 atributos del `<video>` y cabeceras de Pages; S-10 y S-11, para el dueño (llave de acceso en la cuenta; la verificación de desarrolladores de Android cuando llegue a España).

**Paso 5, texto común:** el Abogado proponía «Si quieres, quita también el permiso»; el experto ve un problema de seguridad (el permiso no caduca y es el riesgo que más dura, S-2). Según `CLAUDE.md`, punto 4, se busca un texto que satisfaga a los dos: el del experto, que es más prudente y no choca con ningún fundamento del Abogado. Queda para su revisión final.

## 8. Lo que decide el constructor

- El texto exacto del enlace de la suma y de «Todas las versiones», dentro de las reglas.
- El fotograma del póster y los parámetros de compresión, con el tope de peso.
- Cómo se comprueban los metadatos sin añadir dependencias.
- El estilo de la sección, con lo que ya tiene `web.css`.

## 9. Lo que decide el dueño

1. **La voz del vídeo (O-2). Decidido (dueño, 3-12-2026):** plan gratuito de ElevenLabs; se pone la atribución «elevenlabs.io» en el título y en el pie, y el vídeo queda fuera de Apache-2.0 y solo para uso no comercial (§5.2, §5.3).
2. **La frase 6 del vídeo («si quieres, quita el permiso»). Decidido (dueño, 3-12-2026):** el vídeo se queda como está. Riesgo con nombre: el vídeo dice «si quieres» y el paso 5 escrito lo recomienda; los pasos escritos son la versión completa (lo aceptaba el Abogado, O-3) y el rótulo de debajo del vídeo lo presenta como ilustración. Ampliado en la revisión final (I-1): la voz tampoco dice el «si aun así se bloquea» ni el «no abras nada más» del paso 3, ni qué hacer si Play Protect avisa de una app dañina, y enseña a comprobar la suma en el móvil; por eso, debajo del vídeo, una línea que dice en qué se queda corto (O-7 del Abogado al final) y un último subtítulo que remite a los pasos escritos (R-7). Rehacer la voz sigue siendo posible, si el dueño lo decide.
3. **La ruta de Honor (R-6):** comprobada en un móvil real y con fecha; si un día no coincide, se quita.
4. **Fuera de este cambio:** *releases* inmutables en GitHub (S-6) y llave de acceso en la cuenta (S-10).
