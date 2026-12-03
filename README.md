# Clavero: web

Esta rama solo tiene la web de Clavero (`docs/`, publicada con GitHub Pages en <https://egt17baa.github.io/Seguridad/>), sus fuentes y sus comprobaciones. No tiene historia común con `main`, que es solo de la app.

`docs/privacidad.html` es una copia de la de `main`, que es la fuente: la política se cambia en `main` y después se copia aquí. La copia es un paso a mano (`docs/PUBLICAR.md` §5 de `main`, y el punto 3 de abajo), el mismo día en que se fusiona en `main`: nada la copia sola. **Riesgo con nombre (P3):** si la política cambia en `main` y no se copia, la de la web se queda atrás; `check-textos` lo detecta en la siguiente ejecución (en cada push y PR de esta rama, o a mano con *Actions → Web → Run workflow*), no al fusionar en `main`.

`docs/.nojekyll` (vacío) hace que GitHub Pages sirva `docs/` tal cual, sin pasarlo por Jekyll, como en `main`.

## La página y sus comprobaciones

- `docs/index.html` y `docs/assets/web.css`: la web, sin JavaScript, sin fuentes descargadas y sin nada de otros sitios (CSP en un `<meta>`).
- `docs/assets/icono.png`: el icono de la app (`docs/play/icono-512.png` de `main`) a 192 px. `docs/assets/og.png`: la imagen para compartir el enlace, generada desde `fuentes/og/og.html` con `node scripts/og.mjs`.
- `node scripts/check-textos.test.mjs && node scripts/check-textos.mjs`: los textos (también en la CI). Necesita `git fetch origin main`. También comprueba que cada `href` y `src` relativo de `docs/index.html` existe en `docs/` y que cada ancla tiene destino.
- El orden de publicación: `comprobarOrden`, la última, falla mientras la política de `origin/main` no diga «Esta web», «GitHub Pages», «dirección IP», «No usa cookies» y «no tenemos acceso a esos registros» (las cadenas de `thePolicySaysWhatTheWebDoes` de `main`). **Esta rama está en rojo hasta el paso (b), a propósito:** hasta el (a), el PR de `main`, falla el orden; entre el (a) y el (b), falla la copia de la política, que aún no es la nueva. En local, `node scripts/check-textos.mjs` lo corre todo; `--sin-orden` salta esa comprobación y `--solo-orden` corre solo ella. En la CI van en pasos separados: primero todo lo demás, después el PDF (corre aunque falle lo anterior) y, al final, el orden.
- `node scripts/check-web.mjs <carpeta>`: la página en un navegador (Playwright y su Chromium ya instalados en el equipo), servida en `127.0.0.1`: ninguna petición fuera, consola sin errores, sin cookies ni almacenamiento, sin `<script>`, sin *scroll* horizontal de 320 a 1920 px (y a 320 px con la letra al 150 %), nada se mueve con «menos movimiento», las secciones se ven sin animaciones, los enlaces internos tienen destino y los enlaces a archivos propios llevan a un archivo de `docs/` (si no, falla); deja capturas en claro y oscuro en `<carpeta>`.
- axe-core, opcional y fuera del repositorio (MPL-2.0, no se sube): `npm i --prefix "$AXE_DIR" axe-core` en una carpeta temporal y `AXE_DIR=… node scripts/check-web.mjs <carpeta>`. Playwright y Chromium tampoco se suben.

## El manual y su PDF

- `fuentes/manual/manual.html` y `manual.css`: el manual (16 capítulos), sin JavaScript y sin nada de otros sitios. Las ilustraciones son HTML y CSS, con datos inventados.
- `docs/manual/clavero-manual.pdf`: el PDF que descarga la web. `docs/manual/fuente.sha256` guarda, en el formato de `sha256sum`, las sumas del `manual.html` y del `manual.css` con los que se hizo y la del propio PDF (`sha256sum -c docs/manual/fuente.sha256` las comprueba; `check-textos` también).
- Regenerarlo: `node scripts/manual-pdf.mjs`. Necesita Playwright y su Chromium en tu ordenador (no se suben ni se añaden como dependencia). Sirve el manual desde `127.0.0.1` y no deja pasar ninguna petición de fuera. Chromium escribe la fecha de creación en el PDF, así que cada vez sale un archivo distinto aunque el manual sea el mismo.
- Metadatos: el PDF solo lleva el título («Clavero: manual de la <versión>») y las fechas que escribe Chromium; Chromium no copia el autor y no se añade ninguna dependencia para ello. El autor, Egt17baa (seudónimo), sale en la portada y en el colofón del manual.
- Fuente: DejaVu Sans (licencia Bitstream Vera, que permite incrustarla). Va incrustada en el PDF; el archivo de la fuente no se sube.
- `node scripts/check-pdf.mjs docs/manual/clavero-manual.pdf`: mira el PDF ya hecho (necesita `pdftotext`, `pdffonts` y `pdfinfo`, de poppler; sin ellos falla). Falla si los bytes (fuera de los flujos comprimidos, cada flujo descomprimido y lo que haya entre el final de un flujo comprimido y su `endstream`) llevan `file://`, rutas de un ordenador (`/home/`, `/Users/`, `C:\`), `127.0.0.1`, `localhost` o algo que se ejecute (`/JavaScript`, `/JS`, `/AcroForm`, `/EmbeddedFile`, `/Launch`…, también escritos con escapes `#xx`); si lleva `/Encrypt`, flujos de objetos (`/ObjStm`) o un filtro que no sea `/FlateDecode` o `/DCTDecode` (también en listas y con escapes `#xx`); si un enlace (`/URI`, como cadena literal con sus escapes o en hexadecimal, y cada URL que lista `pdfinfo -url`) no va al sitio o al repositorio; si hay una fuente que no sea DejaVu; si falta «Manual de Clavero <versión>» en la primera página o el título del PDF; o si los 16 capítulos no abren página en orden.
- Las tres comprobaciones de la web: `check-textos` (también mira que el PDF exista y que `fuente.sha256` coincida con el manual de ahora y con el PDF, así que falla si cambias el manual y no regeneras el PDF, o si cambias el PDF a mano; corre en la CI), `check-web` (la página) y `check-pdf` (el PDF; la CI instala poppler-utils y lo pasa, pero no lo regenera). `check-textos` también comprueba que el tamaño que dice la web («PDF, 1,4 MB») es el del PDF: si regeneras el PDF y cambia el redondeo, cambia ese texto de `docs/index.html`.

## El vídeo de instalar

`docs/assets/instalar.mp4` (con `instalar-poster.png` y los subtítulos `instalar.vtt`) es el vídeo «Cómo instalar Clavero» de la sección «Cómo instalarla». Su diseño y sus revisiones están en `proceso/instalar/`.

- **De dónde sale:** `proceso/promo/salida/clavero-instalar.mp4` de la rama `ccr-0aa27f95-u038cd-web` (su `README.md` explica cómo se hizo). Las imágenes son HTML y CSS (`proceso/promo/fuentes/instalar.html`), con las fuentes Inter y Noto Color Emoji (SIL Open Font License 1.1) y DejaVu Sans Mono (licencia Bitstream Vera), instaladas en el equipo; las fuentes no se incrustan ni se publican, solo se ven en los fotogramas. La música, sintetizada con `scripts/musica2.py` de esa rama.
- **La voz:** ElevenLabs, plan gratuito, voz «Íñigo», modelo `eleven_v4`, generada el 2-12-2026. Las condiciones de ese plan piden poner «elevenlabs.io» en el título al publicar y solo permiten el uso no comercial (dueño, 3-12-2026; Abogado, `proceso/instalar/abogado-inicio.md`, O-2). Por eso el título del vídeo en la web y en el propio MP4 lo dice, y el pie dice que el vídeo no entra en la licencia Apache-2.0. **No se usa en la ficha de Google Play ni en nada con ánimo de lucro.** Si eso cambia, se vuelve a mirar (plan de pago u otra voz).
- **Riesgo con nombre (dueño, 3-12-2026; ampliado en la revisión final, I-1):** el vídeo no se rehace y su voz (y sus subtítulos) dice menos que los pasos escritos: «si quieres, quita el permiso que diste» (los pasos lo recomiendan); «Apágala solo para instalar», sin el «si aun así se bloquea» ni el «no abras nada más»; «toca Analizar app y, cuando termine, Instalar», sin qué hacer si Play Protect avisa de una app dañina; y «puedes comprobar la suma», con una pantalla que la compara en el móvil. Los pasos escritos son la versión completa, y debajo del vídeo se dice en qué se queda corto (O-7 de `proceso/instalar/abogado-final.md`); el último subtítulo remite a los pasos escritos (R-7). Si algún día se rehace la voz, con los textos de S-1 a S-4 de `proceso/instalar/experto-seguridad.md`.
- **Cómo se rehace** (desde `origen.mp4`, con ffmpeg; sin metadatos heredados y con el título de la atribución):

  ```bash
  ffmpeg -i origen.mp4 -map_metadata -1 -map_chapters -1 -vf scale=720:1280 -c:v libx264 -crf 28 -preset slow \
    -pix_fmt yuv420p -c:a aac -b:a 96k -ac 1 -movflags +faststart \
    -metadata title="Cómo instalar Clavero. Voz sintética hecha con elevenlabs.io." docs/assets/instalar.mp4
  ffmpeg -ss 1.2 -i docs/assets/instalar.mp4 -frames:v 1 -map_metadata -1 \
    -vf "scale=540:-2,split[a][b];[a]palettegen=max_colors=64[p];[b][p]paletteuse=dither=sierra2_4a" docs/assets/instalar-poster.png
  ffprobe -v error -show_format -show_streams docs/assets/instalar.mp4 | grep TAG:   # solo encoder, title y los de las pistas
  ```

  El póster es un fotograma del principio, sin la versión ni la pantalla de Play Protect, con 64 colores para que pese menos de 80 KB (se baja siempre al cargar la página). Los subtítulos siguen el guion (`proceso/promo/guiones/instalar.txt`), con los tiempos de las pausas de la voz (`ffmpeg -i voz.mp3 -af silencedetect=noise=-35dB:d=0.25 -f null -`) más 0,8 s, que es cuando empieza la voz en el vídeo.
- `check-textos` (`comprobarMedios`) comprueba que los tres archivos existen, que el MP4 no pasa de 5 MB y el póster de 80 KB, que el tamaño que dice la web del MP4 es el suyo (con el redondeo de «PDF, 1,4 MB»), que ni el MP4 ni el PNG llevan rutas, correos ni bloques de texto (fuera de los datos comprimidos, `mdat` e `IDAT`, y en tramos legibles de 6 o más caracteres, como `strings`), y que los subtítulos pasan las mismas reglas que el texto de la web (de otras marcas, solo «Play Protect» y «Honor»).
- **La ruta de Honor** (Ajustes → Seguridad y privacidad → Protección avanzada → Protección del dispositivo) y los textos de Play Protect son un ejemplo y se repasan en cada versión. Última comprobación: pendiente (R-6 del Abogado). Si un día no coinciden, se quitan o se cambian, en la web y, si hace falta, en el vídeo.

## Publicar la web (la primera vez)

El orden completo está en `proceso/plan.md` («Después: revisión final y publicación», punto 7). En corto:

1. **El mismo día:** (a) el PR de `main` con la política nueva y su fecha; (b) copiar `docs/privacidad.html` de `main` aquí, idéntica, y fusionar el PR de la web en `gh-pages`; (c) *Settings → Pages* a `gh-pages` / `docs`.
2. **Comprobar (d):** que `curl -fsS https://egt17baa.github.io/Seguridad/privacidad.html` es idéntica, byte a byte, a `git show origin/main:docs/privacidad.html`; que el PDF se descarga y su sha256 es la línea 3 de `docs/manual/fuente.sha256`; que *Enforce HTTPS* está activado, y que *releases/latest* es `v2.1.2` con `Clavero-v2.1.2.apk` y su `.sha256`.
3. **Después (D11):** el dueño protege `gh-pages` con un conjunto de reglas: sin borrado ni *force push*, PR obligatorio y la comprobación `textos` obligatoria.

## Con cada versión de la app

La web se actualiza y se fusiona en `gh-pages` solo con la *release* ya publicada (el APK y su `.sha256` en GitHub), porque enlaza a ellos. Cuando `main` tiene un `versionName` nuevo y la web aún no, esta rama está en rojo (la versión de la web no es la de la app): es lo esperado hasta hacer estos pasos.

1. `git fetch origin main` y repasar la web (`docs/index.html`) y el manual (`fuentes/manual/`): versión, textos y pantallas que hayan cambiado, sin tocar lo que no cambió.
2. Regenerar el PDF (`node scripts/manual-pdf.mjs`) y pasar `check-pdf`, `check-textos` y `check-web`.
   Repasar también «Cómo instalarla»: que la ruta de Honor, los textos de Play Protect y lo que enseña el vídeo (pantallas de la app, la dirección de la web) siguen valiendo; si no, se cambian los pasos o se rehace el vídeo (README, «El vídeo de instalar»).
   Antes de fusionar, comprobar que los dos enlaces directos de «Descargar» (el APK y su `.sha256`, con la versión nueva) bajan el archivo: con cada URL, `curl -sIL <url> | grep -iE '^(HTTP|location|content-disposition)'` tiene que dar un `302` y una `location` con `response-content-disposition=attachment` y el nombre del archivo (el proxy de una sesión en la nube puede contestar `401` a la segunda petición: lo que cuenta es la redirección). `check-textos` exige que los enlaces lleven la versión de `main`, pero no puede saber si el archivo existe (S-6 de `proceso/instalar/experto-seguridad.md`).
3. Copiar `docs/privacidad.html` de `main` (debe quedar idéntico), el mismo día en que el cambio de la política se fusiona en `main`.
4. No se suben `node_modules`, Playwright, Chromium, axe-core ni capturas de pantalla.
