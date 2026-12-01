# Clavero: web

Esta rama solo tiene la web de Clavero (`docs/`, publicada con GitHub Pages en <https://egt17baa.github.io/Seguridad/>), sus fuentes y sus comprobaciones. No tiene historia común con `main`, que es solo de la app.

`docs/privacidad.html` es una copia de la de `main`, que es la fuente: la política se cambia en `main` y después se copia aquí.

## La página y sus comprobaciones

- `docs/index.html` y `docs/assets/web.css`: la web, sin JavaScript, sin fuentes descargadas y sin nada de otros sitios (CSP en un `<meta>`).
- `docs/assets/icono.png`: el icono de la app (`docs/play/icono-512.png` de `main`) a 192 px. `docs/assets/og.png`: la imagen para compartir el enlace, generada desde `fuentes/og/og.html` con `node scripts/og.mjs`.
- `node scripts/check-textos.test.mjs && node scripts/check-textos.mjs`: los textos (también en la CI). Necesita `git fetch origin main`.
- `node scripts/check-web.mjs <carpeta>`: la página en un navegador (Playwright y su Chromium ya instalados en el equipo), servida en `127.0.0.1`: ninguna petición fuera, consola sin errores, sin cookies ni almacenamiento, sin `<script>`, sin *scroll* horizontal de 320 a 1920 px (y a 320 px con la letra al 150 %), nada se mueve con «menos movimiento», las secciones se ven sin animaciones, los enlaces internos tienen destino; deja capturas en claro y oscuro en `<carpeta>`.
- axe-core, opcional y fuera del repositorio (MPL-2.0, no se sube): `npm i --prefix "$AXE_DIR" axe-core` en una carpeta temporal y `AXE_DIR=… node scripts/check-web.mjs <carpeta>`. Playwright y Chromium tampoco se suben.

## El manual y su PDF

- `fuentes/manual/manual.html` y `manual.css`: el manual (16 capítulos), sin JavaScript y sin nada de otros sitios. Las ilustraciones son HTML y CSS, con datos inventados.
- `docs/manual/clavero-manual.pdf`: el PDF que descarga la web. `docs/manual/fuente.sha256` guarda, en el formato de `sha256sum`, las sumas del `manual.html` y del `manual.css` con los que se hizo.
- Regenerarlo: `node scripts/manual-pdf.mjs`. Necesita Playwright y su Chromium en tu ordenador (no se suben ni se añaden como dependencia). Sirve el manual desde `127.0.0.1` y no deja pasar ninguna petición de fuera. Chromium escribe la fecha de creación en el PDF, así que cada vez sale un archivo distinto aunque el manual sea el mismo.
- Metadatos: el PDF solo lleva el título («Clavero: manual de la <versión>») y las fechas que escribe Chromium; Chromium no copia el autor y no se añade ninguna dependencia para ello. El autor, Egt17baa (seudónimo), sale en la portada y en el colofón del manual.
- Fuente: DejaVu Sans (licencia Bitstream Vera, que permite incrustarla). Va incrustada en el PDF; el archivo de la fuente no se sube.
- `node scripts/check-pdf.mjs docs/manual/clavero-manual.pdf`: mira el PDF ya hecho (necesita `pdftotext`, `pdffonts` y `pdfinfo`, de poppler). Falla si los bytes llevan `file://`, rutas de un ordenador (`/home/`, `/Users/`, `C:\`), `127.0.0.1`, `localhost` o algo que se ejecute (`/JavaScript`, `/JS`, `/AcroForm`, `/EmbeddedFile`, `/Launch`); si hay una fuente que no sea DejaVu; si falta «Manual de Clavero <versión>» en la primera página o el título del PDF; o si los 16 capítulos no abren página en orden.
- Las tres comprobaciones de la web: `check-textos` (también mira que el PDF exista y que `fuente.sha256` coincida con el manual de ahora, así que falla si cambias el manual y no regeneras el PDF; corre en la CI), `check-web` (la página) y `check-pdf` (el PDF; la CI instala poppler-utils y lo pasa, pero no lo regenera). `check-textos` también comprueba que el tamaño que dice la web («PDF, 1,4 MB») es el del PDF: si regeneras el PDF y cambia el redondeo, cambia ese texto de `docs/index.html`.

## Con cada versión de la app

1. `git fetch origin main` y repasar la web (`docs/index.html`) y el manual (`fuentes/manual/`): versión, textos y pantallas que hayan cambiado, sin tocar lo que no cambió.
2. Regenerar el PDF (`node scripts/manual-pdf.mjs`) y pasar `check-pdf`, `check-textos` y `check-web`.
3. Copiar `docs/privacidad.html` de `main` (debe quedar idéntico).
4. No se suben `node_modules`, Playwright, Chromium, axe-core ni capturas de pantalla.
