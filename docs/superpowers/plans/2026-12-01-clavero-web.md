# Web de Clavero y manual en PDF — plan de implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Una web estática de una página en `docs/index.html` (GitHub Pages) y un manual paso a paso en `docs/manual/clavero-manual.pdf`, para Clavero 2.1.2, con el estilo del boceto aprobado.

**Architecture:** HTML y CSS a mano, sin JavaScript ni dependencias publicadas; efectos solo con CSS. El manual se escribe en `web/manual/manual.html` y un script de Node con el Playwright preinstalado lo imprime a PDF. Las comprobaciones de textos van en tests de JUnit del módulo `app`, que corre la CI; las del navegador y del PDF, en un script local que no corre en la CI.

**Tech Stack:** HTML5, CSS (capas, `oklch()`, `animation-timeline: view()` dentro de `@supports`), Node con Playwright 1.63 y su Chromium preinstalados, `pdffonts` y `pdftotext` (poppler), JUnit 4 y Kotlin en `app/src/test`.

**Spec:** `docs/superpowers/specs/2026-12-01-clavero-web-design.md`. Además: `docs/superpowers/handoff/sdd-web/abogado-web-inicio.md` (O-1 a O-8, R-1 a R-9 y las condiciones de la pregunta 1), el boceto aprobado `docs/superpowers/handoff/sdd-web/boceto.html` y el registro `docs/superpowers/handoff/sdd-web/progress.md`.

## Global Constraints

- Cada implementador y revisor lee `CLAUDE.md` y `SKILL.md` de `.claude/skills/experto-seguridad-cripto/`; usa `ingeniero-web-phd` (`ingeniero-web`, más `construir-web`, `css-diseno-moderno`, `accesibilidad-web` y `seguridad-web` según la tarea) y cierra su informe con «Revisión experto-seguridad-cripto», «Revisión Ingeniero Móvil Senior» (con `archivo:línea`) y «Textos para el Abogado Digital (revisión final)».
- Commits: `git -c user.name=Egt17baa -c user.email=Egt17baa@users.noreply.github.com commit -m "…" -- <rutas>`, sin `Co-Authored-By`, con la línea final `Claude-Session: https://claude.ai/code/session_01RXPmRpQorc9heXvRtr6yFU`; sin `--amend` ni *force push*; solo a `ccr-0aa27f95-u038cd`. Ningún nombre de modelo en los archivos («el director»).
- Nada de terceros en la web: sin `<script>`, sin fuentes descargadas (`system-ui`), sin cookies ni almacenamiento, sin peticiones fuera del propio sitio. CSP en `<meta>`: `default-src 'none'; img-src 'self' data:; style-src 'self'; font-src 'none'; script-src 'none'; base-uri 'none'; form-action 'none'`, más `<meta name="referrer" content="no-referrer">`.
- Palabras prohibidas en la web y el manual: las de `ForbiddenWords` y las del proyecto: «auditoría de Cloudflare», «externa», «independiente» (solo en «Clavero no ha pasado una auditoría de seguridad independiente.»), «auditada», «sin vulnerabilidades», «más segura», «todos los fallos», «de grado militar», «irrompible», «Cloudflare», y las afirmaciones absolutas de `PublishedTextsTest.absoluteClaims`.
- Sin nombres de otras apps en la web. En el manual, solo en el capítulo 7 y solo los de `imports/ImportTexts.kt`, escritos igual; con la línea «Los nombres de otras apps son marcas de sus titulares. Clavero no tiene relación con ellos.» al principio del capítulo y en el colofón.
- Sin logotipos ajenos ni siluetas de un móvil de una marca. Datos de ejemplo inventados: `example.com`/`example.org`, tarjetas que no pasan Luhn u ocultas (`···· 0000`), wifi inventadas. Cada ilustración, con «Ilustración: la app real puede verse distinta.».
- Ningún texto público promete accesibilidad («accesible», «WCAG», «AA»).
- Versión: `2.1.2` (`versionName`, `app/build.gradle.kts:35`); Android 8.0 o posterior (`minSdk = 26`); huella del certificado `746398ea37065cf0f3b2aca223fb8cdb79167cb4c53b8d21efe3c0711793df9e` (`docs/PUBLICAR.md`). Sin Google Play.
- Los textos de la app se copian de `*Texts.kt` tal cual; cada afirmación técnica, con su `archivo:línea`.
- axe-core (MPL-2.0) y Chromium se usan desde una instalación temporal o la preinstalada y no se suben.

## Review Focus

- Un móvil estrecho (320 px) y la fuente del sistema más grande: nada se sale ni hace *scroll* horizontal → captura a 320 px en `check-web.mjs` y la comprobación `scrollWidth <= innerWidth` (tarea 1).
- Un navegador sin `animation-timeline`: las secciones que aparecen al bajar se ven igual, sin quedarse invisibles → `check-web.mjs` abre la página con la animación anulada y comprueba que cada `section` tiene `opacity` 1 (tarea 1).
- Quien pide menos movimiento: nada se mueve → con `reducedMotion: 'reduce'`, `getAnimations()` vacío (tarea 1).
- El PDF generado en otro equipo deja su ruta o su usuario → la prueba de rutas en `check-pdf.mjs` (tarea 5).
- Una versión nueva de la app con el manual viejo → `WebTextsTest.theManualAndTheWebSayTheAppVersion` y `thePdfMatchesItsSource` fallan (tarea 5).

---

### Task 1: La web (`docs/index.html`) y sus comprobaciones

**Files:**
- Create: `docs/index.html`, `docs/assets/web.css`, `docs/assets/icono.png` (copia de `docs/play/icono-512.png` reducida a 192 px), `docs/assets/og.png` (1200×630, propia)
- Create: `scripts/web/check-web.mjs`, `scripts/web/README.md`
- Create: `app/src/test/java/app/seguridad/web/WebTextsTest.kt`

**Interfaces:**
- Produces: `docs/assets/web.css` con las capas `tokens, base, layout, parts, motion` y los tokens del boceto (`--bg`, `--ink`, `--ink-soft`, `--glass`, `--glass-line`, `--amber`, `--amber-ink`, `--blue`, `--violet`), que reutiliza el manual (tarea 3). `WebTextsTest` con `private fun repo(): File` y `private fun htmlText(html: String): String` (como en `PublishedTextsTest`), que amplían las tareas 2 y 5.

- [ ] **Step 1: Write the failing tests** en `WebTextsTest`:
  - `theWebUsesNoForbiddenWord`: `ForbiddenWords.problems(htmlText(index))` vacío; ninguna de la lista de Global Constraints salvo la negación exacta, que debe estar una vez.
  - `theWebMakesNoAbsoluteClaim`: ninguna de `absoluteClaims` (hacer la lista `internal` en un `companion object` de `PublishedTextsTest` para compartirla).
  - `theWebNamesNoOtherApp`: ninguno de los nombres de `ImportTextsTest.names` (hacerla `internal` igual) en el texto de `index.html`.
  - `theWebLoadsNothingFromOutside`: en `index.html` no hay `<script`, ni `src=`/`href=` de CSS o imágenes a `http`, y las únicas URL absolutas empiezan por `https://github.com/Egt17baa/Seguridad` o `https://egt17baa.github.io/Seguridad`; la CSP exacta de Global Constraints está en un `<meta http-equiv="Content-Security-Policy">`.
  - `theWebSaysWhatTheLawyerAsked`: contiene «sin nube propia», «Clavero no ha pasado una auditoría de seguridad independiente. Las revisiones publicadas las ha hecho el propio proyecto.», «salvo mientras eliges un archivo o escaneas un QR para ella», «Android no deja hacer capturas ni grabaciones de la pantalla de la app», «Ilustración: la app real puede verse distinta.», la línea de R-1, la de R-3 y la de R-4; no contiene «auditoria-externa», «Google Play» ni «accesible».
  - `theWebLinksOnlyThe2xReports`: los únicos enlaces a `docs/auditorias/` son los tres de la §5.1.5 del diseño.
- [ ] **Step 2:** `./gradlew :app:testDebugUnitTest --tests 'app.seguridad.web.WebTextsTest' --no-daemon --max-workers=1` → FAIL (no existe `docs/index.html`).
- [ ] **Step 3:** Escribir `docs/index.html` y `docs/assets/web.css` siguiendo la §5.1 y la §5.2 del diseño y el boceto (estructura, efectos y tokens; los textos, los de la §5.1 con las O-2 a O-4). Un solo `h1`; `header`/`nav`/`main`/`footer`; `<details>` para «Para quien quiera el detalle», la comprobación para avanzados y las preguntas frecuentes; `title`, `meta description`, Open Graph con `og.png`, `theme-color` claro y oscuro, favicon. La ilustración del móvil, en HTML/CSS con `aria-hidden="true"` y el rótulo visible. La animación de aparición, solo dentro de `@media (prefers-reduced-motion: no-preference)` y `@supports (animation-timeline: view())`. Enlaces de descarga: `https://github.com/Egt17baa/Seguridad/releases/latest`; manual: `manual/clavero-manual.pdf`; política: `privacidad.html`. Los términos técnicos del desplegable (Argon2id, AES-256-GCM, Android Keystore, k-anonimato) solo con su `archivo:línea` comprobado en el informe.
- [ ] **Step 4:** Volver a correr el Step 2 → PASS.
- [ ] **Step 5:** Escribir `scripts/web/check-web.mjs` (`node scripts/web/check-web.mjs <salida>`): sirve `docs/` con un servidor HTTP propio de Node en `127.0.0.1`, y con Playwright:
  - capturas a 320, 375, 768, 1280 y 1920 px, en claro y oscuro, con `reducedMotion: 'reduce'` (y una a 1280 sin reducir);
  - falla si: alguna petición sale de `127.0.0.1`; hay errores en la consola; `context.cookies()` no está vacío o hay algo en `localStorage`, `sessionStorage` o IndexedDB; hay algún `<script>`; `document.documentElement.scrollWidth > innerWidth` en algún ancho; con `reducedMotion: 'reduce'`, `document.getAnimations().length > 0`; con las animaciones anuladas (hoja `*{animation:none!important}`), alguna `section` tiene `opacity` distinta de 1; algún enlace interno `#…` no tiene destino;
  - axe-core: si existe `$AXE_DIR/node_modules/axe-core/axe.min.js` (instalado aparte con `npm i --prefix "$AXE_DIR" axe-core`), lo inyecta y falla con cualquier violación de las etiquetas `wcag2a`, `wcag2aa`, `wcag21aa`, `wcag22aa`; si no existe, lo dice y no falla.
  `scripts/web/README.md`: cómo correrlo, que axe-core (MPL-2.0) y Chromium no se suben (R-9).
- [ ] **Step 6:** `AXE_DIR=<scratchpad>/axe node scripts/web/check-web.mjs <scratchpad>/web` → sin fallos; mirar las capturas.
- [ ] **Step 7: Commit** de `docs/index.html docs/assets scripts/web app/src/test/java/app/seguridad/web/WebTextsTest.kt` y los dos tests compartidos.

### Task 2: La política dice qué pasa en la web (O-1)

**Files:**
- Modify: `docs/privacidad.html` (un apartado «Esta web», sin cambiar la fecha: la pone el paso final, el día de la fusión)
- Test: `app/src/test/java/app/seguridad/web/WebTextsTest.kt`

**Interfaces:**
- Consumes: `WebTextsTest.repo()` y `htmlText()` (tarea 1).

- [ ] **Step 1: Write the failing test** `thePolicySaysWhatTheWebDoes`: el texto de `privacidad.html` contiene «Esta web», «GitHub Pages», «dirección IP», «No usa cookies» y «no tenemos acceso a esos registros»; y `thePolicyAndTheListingUseNoForbiddenWord` de `PublishedTextsTest` sigue en verde.
- [ ] **Step 2:** Correrlo → FAIL.
- [ ] **Step 3:** Leer la declaración de privacidad vigente de GitHub sobre GitHub Pages (con la herramienta de leer páginas web) y escribir el apartado con el texto propuesto en O-1 del Abogado, ajustado a lo leído, sin plazos ni detalles que no estén allí; apuntar en el informe la URL y la fecha de lectura.
- [ ] **Step 4:** Correrlo → PASS, y `PublishedTextsTest` entero en verde.
- [ ] **Step 5: Commit** de `docs/privacidad.html` y el test.

### Task 3: El manual, capítulos 1 a 8

**Files:**
- Create: `web/manual/manual.html`, `web/manual/manual.css` (importa los tokens de `docs/assets/web.css` copiándolos, no con `@import` remoto)
- Test: `app/src/test/java/app/seguridad/web/WebTextsTest.kt`

**Interfaces:**
- Consumes: los tokens de la tarea 1.
- Produces: `manual.html` con un `<section id="cap-N">` por capítulo (N de 1 a 16), una portada `<section id="portada">`, un índice `<nav id="indice">` y un colofón `<section id="colofon">`. Los capítulos 9 a 16 quedan como `<section id="cap-N">` con su título y «Pendiente» hasta la tarea 4.

- [ ] **Step 1: Write the failing tests:**
  - `theManualUsesNoForbiddenWord` y `theManualMakesNoAbsoluteClaim`, como en la tarea 1, sobre `htmlText(manual.html)`.
  - `otherAppNamesOnlyInChapter7`: los nombres de `ImportTextsTest.names` no salen fuera de `<section id="cap-7">…</section>`; dentro, solo esos; la línea de marcas está dentro de `cap-7` y en `colofon`; `cap-7` no contiene «mejor que», «alternativa a» ni `<img`.
  - `theManualCoverSaysItsScope`: la portada contiene «Manual de Clavero 2.1.2», «diciembre de 2026» y «Describe la versión 2.1.2. Si tu app es otra versión, algún texto o botón puede ser distinto.».
  - `theManualLinksAreAbsoluteOrInternal`: todo `href` empieza por `#`, `https://egt17baa.github.io/Seguridad/` o `https://github.com/Egt17baa/Seguridad`.
- [ ] **Step 2:** Correrlos → FAIL.
- [ ] **Step 3:** Escribir `manual.css` (A4 con `@page`, márgenes, números de página con `counter(page)` en `@page` si Chromium lo dibuja o en el pie del script de la tarea 5, saltos de página por capítulo, la familia `"DejaVu Sans"` en `@media print`, ilustraciones con `break-inside: avoid`) y los capítulos 1 a 8 de la §5.3 del diseño: pasos numerados (`<ol>`), «Qué verás», avisos y «Si algo sale mal». Cada etiqueta de botón, copiada de `*Texts.kt`; cada afirmación, con `archivo:línea` en el informe. El capítulo 7, con las condiciones de la pregunta 1 del Abogado. Ilustraciones pequeñas en HTML/CSS o SVG en línea, con su rótulo.
- [ ] **Step 4:** Correrlos → PASS.
- [ ] **Step 5: Commit.**

### Task 4: El manual, capítulos 9 a 16

**Files:**
- Modify: `web/manual/manual.html`

**Interfaces:**
- Consumes: la estructura de la tarea 3.

- [ ] **Step 1:** Añadir a `theManualHasEveryChapter` (nuevo test): cada `cap-1` a `cap-16` existe y ninguno contiene «Pendiente»; `cap-15` contiene los límites de O-4 (sin recuperación de la maestra, *malware*/*root*/desbloqueado, foto con otra cámara, portapapeles, lo que sacas, un dispositivo hardware dedicado para fondos importantes).
- [ ] **Step 2:** Correrlo → FAIL.
- [ ] **Step 3:** Escribir los capítulos 9 a 16 de la §5.3, con las mismas reglas que la tarea 3; el glosario (16) solo con las palabras técnicas que salen en el manual.
- [ ] **Step 4:** Correr `WebTextsTest` entero → PASS.
- [ ] **Step 5: Commit.**

### Task 5: El PDF, sus comprobaciones y el mantenimiento

**Files:**
- Create: `scripts/web/manual-pdf.mjs`, `scripts/web/check-pdf.mjs`, `docs/manual/clavero-manual.pdf`, `docs/manual/fuente.sha256`
- Modify: `scripts/web/README.md`, `docs/PUBLICAR.md` (paso nuevo), `README.md` (enlace a la web y al manual), `CLAUDE.md` (regla «Nombres de otras apps»: «… en el README, en las notas de la versión de GitHub y en el capítulo de importar del manual en PDF», decisión del dueño y visto bueno del Abogado, 1-12-2026), `docs/superpowers/handoff/sdd-web/progress.md`
- Test: `app/src/test/java/app/seguridad/web/WebTextsTest.kt`

**Interfaces:**
- Consumes: `web/manual/manual.html` (tareas 3 y 4), `versionName` de `app/build.gradle.kts`.
- Produces: `node scripts/web/manual-pdf.mjs` escribe `docs/manual/clavero-manual.pdf` y `docs/manual/fuente.sha256` (una línea: el SHA-256 en hex de `manual.html` y de `manual.css`, `<hex>  web/manual/manual.html` y `<hex>  web/manual/manual.css`, formato de `sha256sum`).

- [ ] **Step 1: Write the failing tests:**
  - `theManualAndTheWebSayTheAppVersion`: el `versionName` leído de `app/build.gradle.kts` está en la portada del manual, en la sección de descarga de `index.html` («Clavero <versión>») y en la del manual; ninguna otra versión `\d+\.\d+\.\d+` sale en la web.
  - `thePdfMatchesItsSource`: `docs/manual/fuente.sha256` existe y sus dos sumas coinciden con las de `manual.html` y `manual.css`; `docs/manual/clavero-manual.pdf` existe y empieza por `%PDF-`.
- [ ] **Step 2:** Correrlos → FAIL.
- [ ] **Step 3:** `manual-pdf.mjs`: abre `manual.html` desde un servidor HTTP local (no `file://`), `page.pdf({ format: 'A4', printBackground: true, tagged: true, outline: true, displayHeaderFooter: false })`; título «Clavero: manual de la 2.1.2», autor «Egt17baa» (con `<title>` y `<meta name="author">`); después escribe `fuente.sha256`.
- [ ] **Step 4:** `check-pdf.mjs <pdf>`: falla si los bytes del PDF contienen `file://`, `/home/`, `/Users/`, `C:\`, `127.0.0.1`, `localhost`, `/JavaScript`, `/JS`, `/AcroForm`, `/EmbeddedFile` o `/Launch`; `pdffonts` solo lista fuentes DejaVu (las muestra); `pdftotext` saca «Manual de Clavero 2.1.2» en la primera página y los títulos de los 16 capítulos en orden.
- [ ] **Step 5:** `node scripts/web/manual-pdf.mjs && node scripts/web/check-pdf.mjs docs/manual/clavero-manual.pdf` → sin fallos; correr los tests del Step 1 → PASS. Mirar el PDF (capturas de algunas páginas con `pdftoppm`).
- [ ] **Step 6:** `scripts/web/README.md`: regenerar el PDF, la fuente incrustada (DejaVu Sans, licencia Bitstream Vera, permite incrustarla; no se sube la fuente) y las dos comprobaciones. `docs/PUBLICAR.md`: con cada versión, repasar la web y el manual, cambiar la versión, regenerar el PDF y correr las dos comprobaciones. `README.md`: enlace a `https://egt17baa.github.io/Seguridad/` y al manual. `CLAUDE.md`: la regla ampliada. `progress.md`: una línea por tarea.
- [ ] **Step 7:** La suite entera del proyecto (`./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:checkLicense :app:checkFragmentVersion :app:checkAssets --no-daemon --max-workers=1` y `./gradlew -p jvm-check test --no-daemon --max-workers=1`) → verde.
- [ ] **Step 8: Commit.**

### Después de las tareas: revisión final (decisión del dueño, diseño §8.2)

1. `code-review` de la rama desde `9a994b0`.
2. `security-review` de la web con `seguridad-web`.
3. Revisión de veracidad: `experto-seguridad-cripto` e Ingeniero Móvil Senior, cada afirmación de la web y del manual con `archivo:línea`.
4. El director aprueba cada fase y sus rondas.
5. El Abogado final sobre los textos de la §5 de su dictamen, con sus cambios aplicados.
6. Clon limpio con la suite entera y `check-web.mjs` y `check-pdf.mjs`.
7. La fecha de la política el día de la fusión, y el PR cuando lo pida el dueño.
