# Web de Clavero y manual en PDF — plan de implementación (rama aparte)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Una web estática de una página y un manual paso a paso en PDF para Clavero 2.1.2, en la rama `gh-pages` (sin historia común con `main`), con el estilo claro del boceto aprobado; y en `main`, solo lo que es de la app (política, regla de `CLAUDE.md`, enlace del README).

**Architecture:** HTML y CSS a mano, sin JavaScript ni dependencias publicadas; efectos solo con CSS. El manual se escribe en `fuentes/manual/manual.html` y un script de Node con el Playwright preinstalado lo imprime a PDF. Las comprobaciones de textos son un script de Node sin dependencias que lee de `origin/main` lo que es de la app y corre en GitHub Actions; las del navegador y del PDF, en local.

**Tech Stack:** HTML5, CSS (capas, `oklch()`, `animation-timeline: view()` dentro de `@supports`), Node (scripts `.mjs` que salen con código 1 si algo falla), Playwright 1.63 y su Chromium preinstalados, `pdffonts`, `pdftotext` y `pdftoppm` (poppler); en `main`, JUnit 4 y Kotlin.

**Spec:** `proceso/diseño.md` (§10 manda donde choque con lo anterior), `proceso/abogado-inicio.md` (O-1 a O-8, R-1 a R-9, condiciones de la pregunta 1), el boceto `proceso/boceto/boceto.html` y la captura elegida `proceso/boceto/elegido-claro.png`, y `proceso/registro.md`.

**Dónde se trabaja:** las tareas 2 a 6 en el *worktree* `/home/user/clavero-web`, rama `ccr-0aa27f95-u038cd-web` (desde `gh-pages`). La tarea 1 en `/home/user/Seguridad`, rama `ccr-0aa27f95-u038cd` (desde `main`).

## Global Constraints

- Cada implementador y revisor lee `/home/user/Seguridad/CLAUDE.md` y `/home/user/Seguridad/.claude/skills/experto-seguridad-cripto/SKILL.md`; usa `ingeniero-web-phd` (`ingeniero-web`, más `construir-web`, `css-diseno-moderno`, `accesibilidad-web` y `seguridad-web` según la tarea) y cierra su informe con «Revisión experto-seguridad-cripto», «Revisión Ingeniero Móvil Senior» (con `archivo:línea` del código de la app) y «Textos para el Abogado Digital (revisión final)». Los informes van a `proceso/informes/tarea-N.md` (la tarea 1 también, en la web).
- Commits: `git -c user.name=Egt17baa -c user.email=Egt17baa@users.noreply.github.com commit -m "…" -- <rutas>` (un archivo nuevo, antes con `git add`), sin `Co-Authored-By`, con la línea final `Claude-Session: https://claude.ai/code/session_01RXPmRpQorc9heXvRtr6yFU`; sin `--amend` ni *force push*; push solo a la rama de su tarea. Ningún nombre de modelo en los archivos («el director»). Ningún dato del dueño: solo «Egt17baa».
- Nada de terceros en la web: sin `<script>`, sin fuentes descargadas (`system-ui`), sin cookies ni almacenamiento, sin peticiones fuera del propio sitio. CSP en `<meta http-equiv="Content-Security-Policy">`: `default-src 'none'; img-src 'self'; style-src 'self'; font-src 'none'; script-src 'none'; base-uri 'none'; form-action 'none'`, más `<meta name="referrer" content="no-referrer">`.
- *Revisión final (2-12-2026):* la CSP pierde `data:` en `img-src` (D10 del director; la web no usa imágenes `data:`), a la vez en `docs/index.html` y en `CSP` de `scripts/check-textos.mjs`. Las palabras del proyecto «externa» y «auditada» pasan a cubrir también el masculino y el plural (`extern[oa]s?` como palabra y la subcadena «auditad», CR-4). Las rutas antiguas (`docs/superpowers/…`, `web/manual/…`) que cite este plan tienen su equivalencia en la nota final de `proceso/diseño.md` §10 (CR-11).
- Estilo: el claro del boceto es el principal; con `prefers-color-scheme: dark`, los tokens oscuros del boceto.
- Palabras prohibidas (web y manual): las de `ForbiddenWords.kt` de `main` («anónim», «imposible», «100 %», «100%», «de verdad», «validez legal», «sospechos», «limpio/a/os/as» y «seguro/a/os/as» como palabras enteras salvo «no garantiza que … sea seguro», «garantiza» salvo tras «no», «no se» o «no lo») y las del proyecto: «auditoría de Cloudflare», «externa», «independiente» (solo en «Clavero no ha pasado una auditoría de seguridad independiente.»), «auditada», «sin vulnerabilidades», «más segura», «todos los fallos», «de grado militar», «irrompible», «Cloudflare»; y las afirmaciones absolutas de `PublishedTextsTest.absoluteClaims` de `main`.
- Nombres de otras apps (`names` de `ImportTextsTest.kt` de `main`, en cualquier caso y como parte de una palabra): ninguno en la web salvo la línea de marcas del pie (R-3), que nombra a Google LLC. En el manual, solo en `<section id="cap-7">` y en esa línea del colofón; dentro de `cap-7`, la línea «Los nombres de otras apps son marcas de sus titulares. Clavero no tiene relación con ellos.».
- Sin logotipos ajenos ni siluetas de un móvil de una marca. Datos de ejemplo inventados: `example.com`/`example.org`, tarjetas ocultas (`···· 0000`), wifi inventadas. Cada ilustración, con «Ilustración: la app real puede verse distinta.».
- Ningún texto público promete accesibilidad («accesible», «WCAG», «AA»). Ninguno dice ni sugiere que Clavero esté en Google Play.
- Versión: la de `versionName` en `origin/main:app/build.gradle.kts` (hoy `2.1.2`); Android 8.0 o posterior (`minSdk = 26`); huella del certificado `746398ea37065cf0f3b2aca223fb8cdb79167cb4c53b8d21efe3c0711793df9e` (`docs/PUBLICAR.md` de `main`).
- Los textos de la app se copian de `*Texts.kt` de `main` tal cual; cada afirmación técnica, con su `archivo:línea` en el informe.
- axe-core (MPL-2.0) y Chromium se usan desde una instalación temporal o la preinstalada y no se suben.

## Review Focus

- Un móvil estrecho (320 px) y la letra del sistema más grande: nada se sale ni hace *scroll* horizontal → `check-web.mjs`, `scrollWidth <= innerWidth` a 320 px y con el `html` al 150 % (tarea 3).
- Un navegador sin `animation-timeline`: las secciones que aparecen al bajar no se quedan invisibles → `check-web.mjs` con las animaciones anuladas comprueba `opacity` 1 en cada `section` (tarea 3).
- Quien pide menos movimiento: nada se mueve → con `reducedMotion: 'reduce'`, `document.getAnimations().length === 0` (tarea 3).
- El PDF generado en otro equipo deja su ruta o su usuario → la prueba de rutas de `check-pdf.mjs` (tarea 6).
- Una versión nueva de la app con el manual viejo, o la política cambiada en `main` sin copiarla → `check-textos.mjs` falla (tareas 2 y 6).

---

### Task 1 (en `main`): lo que es de la app

**Files (en `/home/user/Seguridad`, rama `ccr-0aa27f95-u038cd`):**
- Delete: `docs/superpowers/specs/2026-12-01-clavero-web-design.md`, `docs/superpowers/plans/2026-12-01-clavero-web.md`, `docs/superpowers/handoff/sdd-web/` (ya están en `proceso/` de la web)
- Modify: `docs/privacidad.html` (apartado «Esta web», sin cambiar la fecha: la pone el paso final), `CLAUDE.md` («Nombres de otras apps»: «… en el README, en las notas de la versión de GitHub y en el capítulo de importar del manual en PDF de la web», y una línea en «Estado actual»: la web vive en la rama `gh-pages`, no en `main`, decisión del dueño 1-12-2026), `README.md` (enlace a `https://egt17baa.github.io/Seguridad/`), `docs/PUBLICAR.md` (con cada versión: repasar la web y el manual de la rama `gh-pages`, como dice su README)
- Test: `app/src/test/java/app/seguridad/tools/PublishedTextsTest.kt`

- [ ] **Step 1: Write the failing test** `thePolicySaysWhatTheWebDoes`: `htmlText(read("docs/privacidad.html"))` contiene «Esta web», «GitHub Pages», «dirección IP», «No usa cookies» y «no tenemos acceso a esos registros».
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests 'app.seguridad.tools.PublishedTextsTest' --no-daemon --max-workers=1` → FAIL.
- [ ] **Step 3:** Leer la declaración de privacidad vigente de GitHub sobre GitHub Pages (agente `web-fetch`) y escribir el apartado con el texto de O-1, ajustado a lo leído, sin plazos ni detalles que no estén allí; apuntar la URL y la fecha de lectura en el informe. Después, los cambios de `CLAUDE.md`, `README.md` y `docs/PUBLICAR.md`, y borrar los archivos de la web.
- [ ] **Step 4:** La suite entera (`export ANDROID_HOME=/home/user/android-sdk`; `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:checkLicense :app:checkFragmentVersion :app:checkAssets --no-daemon --max-workers=1` y `./gradlew -p jvm-check test --no-daemon --max-workers=1`) → verde.
- [ ] **Step 5: Commit** y push a `ccr-0aa27f95-u038cd`.

### Task 2: las comprobaciones de textos y su CI

**Files:**
- Create: `scripts/lib/main.mjs`, `scripts/lib/palabras.mjs`, `scripts/check-textos.mjs`, `scripts/check-textos.test.mjs`, `.github/workflows/web.yml`

**Interfaces:**
- Produces:
  - `scripts/lib/main.mjs`: `deMain(ruta: string): string` (el contenido de `origin/main:<ruta>` con `git show`; si falla, lanza un error que dice «haz git fetch origin main»), `versionDeLaApp(): string` (de `versionName = "…"`), `nombresDeOtrasApps(): string[]` (de `private val names = listOf(…)` de `app/src/test/java/app/seguridad/imports/ImportTextsTest.kt`), `afirmacionesAbsolutas(): string[]` (de `absoluteClaims` de `app/src/test/java/app/seguridad/tools/PublishedTextsTest.kt`).
  - `scripts/lib/palabras.mjs`: `normalizar(texto: string): string` y `problemas(texto: string): string[]`, traducción a JS de `ForbiddenWords.kt` de `main` (mismas reglas), más las palabras del proyecto de Global Constraints; `textoDeHtml(html: string): string` (sin etiquetas ni entidades, como `htmlText` de `PublishedTextsTest`).
  - `scripts/check-textos.mjs`: `node scripts/check-textos.mjs` corre cada función de la lista `COMPROBACIONES` (cada una `() => string[]`), imprime cada fallo y sale con 1 si hay alguno. Las tareas 3 a 6 añaden funciones a esa lista.
- [ ] **Step 1: Write the failing tests** en `scripts/check-textos.test.mjs` (con `node:assert`; `node scripts/check-textos.test.mjs`): `problemas("es 100% seguro")` da dos; `problemas("no garantiza que el enlace sea seguro")` da cero; `problemas("Clavero no ha pasado una auditoría de seguridad independiente.")` da cero y `problemas("una revisión independiente")` da uno; `problemas("auditada")`, `problemas("Cloudflare")` y `problemas("limpia")` dan uno; `problemas("Limpiar foto")` da cero; `versionDeLaApp()` coincide con `/^\d+\.\d+\.\d+$/`; `nombresDeOtrasApps()` contiene `"bitwarden"` y `"google"`.
- [ ] **Step 2:** Correrlo → FAIL.
- [ ] **Step 3:** Escribir `main.mjs`, `palabras.mjs` y `check-textos.mjs` con una primera comprobación, `comprobarPolitica()`: `docs/privacidad.html` es idéntico byte a byte a `deMain("docs/privacidad.html")`.
- [ ] **Step 4:** `node scripts/check-textos.test.mjs && node scripts/check-textos.mjs` → todo bien.
- [ ] **Step 5:** `.github/workflows/web.yml`: en `push` y `pull_request` a `gh-pages` y a `ccr-0aa27f95-u038cd-web`; `permissions: contents: read`; `actions/checkout@fbc6f3992d24b796d5a048ff273f7fcc4a7b6c09 # v5` con `fetch-depth: 0`, `git fetch origin main`, y los dos comandos del Step 4 con el Node del *runner*.
- [ ] **Step 6: Commit** y push; comprobar que el flujo sale en verde (`gh api repos/Egt17baa/Seguridad/commits/<sha>/check-runs`).

### Task 3: la web (`docs/index.html`) y sus comprobaciones en el navegador

**Files:**
- Create: `docs/index.html`, `docs/assets/web.css`, `docs/assets/icono.png` (de `docs/play/icono-512.png` de `main`, a 192 px), `docs/assets/og.png` (1200×630, propia, generada con Playwright desde `fuentes/og/og.html`), `scripts/check-web.mjs`
- Modify: `scripts/check-textos.mjs`, `README.md` de la rama

**Interfaces:**
- Consumes: `palabras.mjs` y `main.mjs` (tarea 2).
- Produces: `docs/assets/web.css` con las capas `tokens, base, layout, parts, motion` y los tokens del boceto (`--bg`, `--ink`, `--ink-soft`, `--glass`, `--glass-line`, `--amber`, `--amber-ink`, `--blue`, `--violet`), que reutiliza el manual.

- [ ] **Step 1: Write the failing checks** en `check-textos.mjs`:
  - `comprobarPalabrasWeb()`: `problemas(textoDeHtml(index))` vacío; ninguna afirmación absoluta; la negación de «independiente», exactamente una vez.
  - `comprobarNombresWeb()`: ningún nombre de otra app en el texto de `index.html` salvo dentro de la línea de R-3.
  - `comprobarNadaDeFuera()`: sin `<script`; ningún `src=` ni `href=` de hoja de estilos o imagen a `http`; las URL absolutas solo empiezan por `https://github.com/Egt17baa/Seguridad` o `https://egt17baa.github.io/Seguridad`; la CSP exacta, en su `<meta>`.
  - `comprobarLoQuePideElAbogado()`: contiene «sin nube propia», «Clavero no ha pasado una auditoría de seguridad independiente. Las revisiones publicadas las ha hecho el propio proyecto.», «salvo mientras eliges un archivo o escaneas un QR para ella», «Android no deja hacer capturas ni grabaciones de la pantalla de la app», «Ilustración: la app real puede verse distinta.», la línea de R-1, la de R-3 y la de R-4; no contiene «auditoria-externa», «Google Play», «accesible» ni «WCAG».
  - `comprobarInformesEnlazados()`: los únicos enlaces a informes son `https://github.com/Egt17baa/Seguridad/blob/main/docs/auditorias/2026-11-21-auditoria-2.0.md`, `…/2026-11-17-ataque-2.0.md` y `…/2026-11-27-auditoria-2.1.1-security-audit.md`.
  - `comprobarVersionWeb()`: «Clavero <versionDeLaApp()>» sale en la sección de descarga y ninguna otra versión `\d+\.\d+\.\d+` sale en la web.
- [ ] **Step 2:** `node scripts/check-textos.mjs` → FAIL (no existe `docs/index.html`).
- [ ] **Step 3:** Escribir `docs/index.html` y `docs/assets/web.css` siguiendo la §5.1 y la §5.2 del diseño, el boceto y la captura elegida (estructura, efectos y tokens; los textos, los de la §5.1 con O-2 a O-4). Un solo `h1`; `header`/`nav`/`main`/`footer`; `<details>` para «Para quien quiera el detalle», la comprobación para avanzados y las preguntas frecuentes; `title`, `meta description`, Open Graph con `assets/og.png`, `theme-color` claro y oscuro, favicon. La ilustración del móvil, en HTML/CSS con `aria-hidden="true"` y el rótulo visible. La animación de aparición, solo dentro de `@media (prefers-reduced-motion: no-preference)` y `@supports (animation-timeline: view())`. Enlaces: descarga `https://github.com/Egt17baa/Seguridad/releases/latest`, manual `manual/clavero-manual.pdf`, política `privacidad.html`, código `https://github.com/Egt17baa/Seguridad`. Los términos técnicos del desplegable (Argon2id, AES-256-GCM, Android Keystore, k-anonimato), solo con su `archivo:línea` comprobado en el informe.
- [ ] **Step 4:** `node scripts/check-textos.mjs` → bien.
- [ ] **Step 5:** `scripts/check-web.mjs` (`node scripts/check-web.mjs <salida>`): sirve `docs/` con un servidor HTTP propio de Node en `127.0.0.1` y, con Playwright, falla si: alguna petición sale de `127.0.0.1`; hay errores en la consola; `context.cookies()` no está vacío o hay algo en `localStorage`, `sessionStorage` o IndexedDB; hay algún `<script>`; `scrollWidth > innerWidth` a 320, 375, 768, 1280 o 1920 px, o a 320 px con el `html` al 150 %; con `reducedMotion: 'reduce'`, `document.getAnimations().length > 0`; con las animaciones anuladas, alguna `section` tiene `opacity` distinta de 1; un enlace `#…` no tiene destino; un recurso propio da 404. Guarda capturas a esos anchos en claro y oscuro (`deviceScaleFactor: 1`) y una a 1280 px en claro a escala 2 para el dueño. axe-core: si existe `$AXE_DIR/node_modules/axe-core/axe.min.js` (instalado aparte con `npm i --prefix "$AXE_DIR" axe-core`), lo inyecta y falla con cualquier violación de `wcag2a`, `wcag2aa`, `wcag21aa` o `wcag22aa`; si no, lo dice y no falla.
- [ ] **Step 6:** `AXE_DIR=<scratchpad>/axe node scripts/check-web.mjs <scratchpad>/web` → sin fallos; mirar las capturas.
- [ ] **Step 7: Commit** y push.

### Task 4: el manual, capítulos 1 a 8

**Files:**
- Create: `fuentes/manual/manual.html`, `fuentes/manual/manual.css` (con los tokens de `docs/assets/web.css` copiados, sin `@import` remoto)
- Modify: `scripts/check-textos.mjs`

**Interfaces:**
- Produces: `manual.html` con `<section id="portada">`, `<nav id="indice">`, un `<section id="cap-N">` por capítulo (N de 1 a 16) y `<section id="colofon">`. Los capítulos 9 a 16 quedan con su título y «Pendiente» hasta la tarea 5.

- [ ] **Step 1: Write the failing checks:** `comprobarPalabrasManual()` (como en la web); `comprobarNombresManual()` (los nombres solo dentro de `cap-7` y de la línea de marcas del colofón; dentro de `cap-7`, la línea de marcas; `cap-7` sin «mejor que», «alternativa a» ni `<img`); `comprobarPortadaManual()` («Manual de Clavero <versión>», «diciembre de 2026», «Describe la versión <versión>. Si tu app es otra versión, algún texto o botón puede ser distinto.»); `comprobarEnlacesManual()` (todo `href` empieza por `#`, `https://egt17baa.github.io/Seguridad/` o `https://github.com/Egt17baa/Seguridad`).
- [ ] **Step 2:** `node scripts/check-textos.mjs` → FAIL.
- [ ] **Step 3:** Escribir `manual.css` (A4 con `@page` y márgenes, saltos de página por capítulo, `"DejaVu Sans"` en `@media print`, `break-inside: avoid` en ilustraciones y pasos) y los capítulos 1 a 8 de la §5.3 del diseño: pasos numerados (`<ol>`), «Qué verás», avisos y «Si algo sale mal». Cada etiqueta de botón, copiada de `*Texts.kt` de `main`; cada afirmación, con `archivo:línea` en el informe. El capítulo 7, con las condiciones de la pregunta 1 del Abogado. Ilustraciones pequeñas en HTML/CSS o SVG en línea, con su rótulo.
- [ ] **Step 4:** `node scripts/check-textos.mjs` → bien.
- [ ] **Step 5: Commit** y push.

### Task 5: el manual, capítulos 9 a 16

**Files:**
- Modify: `fuentes/manual/manual.html`, `scripts/check-textos.mjs`

- [ ] **Step 1:** `comprobarCapitulos()`: `cap-1` a `cap-16` existen, en orden, y ninguno contiene «Pendiente»; `cap-15` contiene los límites de O-4 (sin recuperación de la maestra; *malware*, *root* o desbloqueado; una foto con otra cámara; el portapapeles; lo que sacas; un dispositivo hardware dedicado para fondos importantes).
- [ ] **Step 2:** → FAIL.
- [ ] **Step 3:** Escribir los capítulos 9 a 16 de la §5.3, con las reglas de la tarea 4; el glosario (16), solo con las palabras técnicas que salen en el manual.
- [ ] **Step 4:** → bien.
- [ ] **Step 5: Commit** y push.

### Task 6: el PDF, sus comprobaciones y el mantenimiento

**Files:**
- Create: `scripts/manual-pdf.mjs`, `scripts/check-pdf.mjs`, `docs/manual/clavero-manual.pdf`, `docs/manual/fuente.sha256`
- Modify: `scripts/check-textos.mjs`, `README.md` de la rama, `proceso/registro.md`

**Interfaces:**
- Produces: `node scripts/manual-pdf.mjs` escribe `docs/manual/clavero-manual.pdf` y `docs/manual/fuente.sha256` (formato de `sha256sum`: `<hex>  fuentes/manual/manual.html` y `<hex>  fuentes/manual/manual.css`).

- [ ] **Step 1:** `comprobarPdfAlDia()`: `fuente.sha256` existe y sus dos sumas coinciden con las de `manual.html` y `manual.css`; el PDF existe y empieza por `%PDF-`; la versión de la portada es `versionDeLaApp()`.
- [ ] **Step 2:** → FAIL.
- [ ] **Step 3:** `manual-pdf.mjs`: abre `manual.html` desde un servidor HTTP local (no `file://`), `page.pdf({ format: 'A4', printBackground: true, tagged: true, outline: true, displayHeaderFooter: false })` (números de página con `@page` si Chromium los dibuja; si no, `displayHeaderFooter: true` con una plantilla que solo lleva `pageNumber`); `<title>` «Clavero: manual de la <versión>» y `<meta name="author" content="Egt17baa">`; después escribe `fuente.sha256`.
- [ ] **Step 4:** `check-pdf.mjs <pdf>`: falla si los bytes contienen `file://`, `/home/`, `/Users/`, `C:\`, `127.0.0.1`, `localhost`, `/JavaScript`, `/JS`, `/AcroForm`, `/EmbeddedFile` o `/Launch`; si `pdffonts` lista una fuente que no es DejaVu (las imprime); si `pdftotext` no da «Manual de Clavero <versión>» en la primera página o los títulos de los 16 capítulos en orden.
- [ ] **Step 5:** `node scripts/manual-pdf.mjs && node scripts/check-pdf.mjs docs/manual/clavero-manual.pdf && node scripts/check-textos.mjs` → bien. Mirar unas páginas con `pdftoppm -r 60`.
- [ ] **Step 6:** `README.md` de la rama: qué hay en cada carpeta; cómo regenerar el PDF; la fuente incrustada (DejaVu Sans, licencia Bitstream Vera, permite incrustarla; no se sube); las tres comprobaciones; con cada versión de la app: repasar la web y el manual, regenerar el PDF y copiar la política de `main`; que axe-core y Chromium no se suben. `proceso/registro.md`: una línea por tarea.
- [ ] **Step 7: Commit** y push.

### Después: revisión final y publicación (decisión del dueño, diseño §8.2 y §10)

1. `code-review` de la rama de la web (desde `gh-pages`) y de la tarea 1 (desde `main`).
2. `security-review` de la web con `seguridad-web`.
3. Revisión de veracidad: `experto-seguridad-cripto` e Ingeniero Móvil Senior, cada afirmación de la web y del manual con `archivo:línea`.
4. El director aprueba cada fase y sus rondas.
5. El Abogado final sobre los textos de la §5 de su dictamen, con sus cambios aplicados.
6. Clon limpio: la suite de `main` y las tres comprobaciones de la web.
7. Orden de publicación (O-1 del Abogado final; director, ronda 2). Los pasos (a), (b) y (c) se hacen **el mismo día**:
   - (a) la fecha de la política el día de la fusión y el PR de `main` cuando lo pida el dueño;
   - (b) copiar la política fusionada a `gh-pages`, idéntica, y el PR de la web a `gh-pages`;
   - (c) el dueño cambia *Settings → Pages* a `gh-pages` / `docs`;
   - (d) comprobar, ya publicada:
     - `curl` de `https://egt17baa.github.io/Seguridad/privacidad.html`, que tiene que ser idéntica, byte a byte, a `origin/main:docs/privacidad.html` (por ejemplo, `curl -fsS … | cmp - <(git show origin/main:docs/privacidad.html)`);
     - que `https://egt17baa.github.io/Seguridad/` responde y que el PDF (`…/manual/clavero-manual.pdf`) se descarga y su sha256 es el de la línea 3 de `docs/manual/fuente.sha256`;
     - que *Settings → Pages → Enforce HTTPS* está activado;
     - que `https://github.com/Egt17baa/Seguridad/releases/latest` es `v2.1.2`, con `Clavero-v2.1.2.apk` y `Clavero-v2.1.2.apk.sha256`;
   - (e) después, el dueño añade a `gh-pages` su conjunto de reglas (D11): sin borrado ni *force push*, con PR obligatorio y la comprobación `textos` obligatoria.
