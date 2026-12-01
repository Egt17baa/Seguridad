# Clavero: web

Esta rama solo tiene la web de Clavero (`docs/`, publicada con GitHub Pages en <https://egt17baa.github.io/Seguridad/>), sus fuentes y sus comprobaciones. No tiene historia común con `main`, que es solo de la app.

`docs/privacidad.html` es una copia de la de `main`, que es la fuente: la política se cambia en `main` y después se copia aquí.

## La página y sus comprobaciones

- `docs/index.html` y `docs/assets/web.css`: la web, sin JavaScript, sin fuentes descargadas y sin nada de otros sitios (CSP en un `<meta>`).
- `docs/assets/icono.png`: el icono de la app (`docs/play/icono-512.png` de `main`) a 192 px. `docs/assets/og.png`: la imagen para compartir el enlace, generada desde `fuentes/og/og.html` con `node scripts/og.mjs`.
- `node scripts/check-textos.test.mjs && node scripts/check-textos.mjs`: los textos (también en la CI). Necesita `git fetch origin main`.
- `node scripts/check-web.mjs <carpeta>`: la página en un navegador (Playwright y su Chromium ya instalados en el equipo), servida en `127.0.0.1`: ninguna petición fuera, consola sin errores, sin cookies ni almacenamiento, sin `<script>`, sin *scroll* horizontal de 320 a 1920 px (y a 320 px con la letra al 150 %), nada se mueve con «menos movimiento», las secciones se ven sin animaciones, los enlaces internos tienen destino; deja capturas en claro y oscuro en `<carpeta>`.
- axe-core, opcional y fuera del repositorio (MPL-2.0, no se sube): `npm i --prefix "$AXE_DIR" axe-core` en una carpeta temporal y `AXE_DIR=… node scripts/check-web.mjs <carpeta>`. Playwright y Chromium tampoco se suben.
