# Web de Clavero y manual en PDF — diseño

Fecha: 1-12-2026. Rama: `ccr-0aa27f95-u038cd`, rehecha desde `main` en `9a994b0` (PR #25; la etiqueta `v2.1.2` ya está publicada en ese commit). Estado: con el visto bueno del Abogado al principio («se puede seguir, con cambios», `docs/superpowers/handoff/sdd-web/abogado-web-inicio.md`, O-1 a O-8 y R-1 a R-9 aplicados abajo) y la revisión del constructor; pendiente de la aprobación del dueño.

## 1. Qué es y por qué

El dueño quiere una web pública de Clavero que enseñe lo que es la app, a cualquiera, sin conocimientos técnicos. Hoy solo existe la política de privacidad (`docs/privacidad.html`, servida por GitHub Pages en `https://egt17baa.github.io/Seguridad/privacidad.html`) y el README, que es largo y técnico.

Peticiones del dueño (1-12-2026), literales en lo esencial:

- **Solo desde la 2.0 en adelante:** la web y el manual describen la app actual (2.x). Nada de la historia de la 1.x.
- **La web, solo lo más importante y necesario.**
- **El manual, paso a paso para cada función, para descargar en PDF.**
- **Agradable, con efectos, minimalista**, y que **se entienda todo, por todo el mundo**; las palabras técnicas, solo cuando hagan falta.
- Se trabaja con **Superpowers, ingeniero-web-phd y el Abogado Digital** (además de lo que fija `CLAUDE.md`: `experto-seguridad-cripto` e Ingeniero Móvil Senior para que todo lo que se dice de la app sea verdad en el código).
- **Clavero no está en Google Play** (dueño, 1-12-2026): la web solo enlaza a GitHub y no dice ni sugiere que esté en Play (O-6).
- **Nombres de otras apps en el manual:** «lo que diga el Abogado» (dueño); el Abogado da el visto bueno a la opción (a), con las condiciones de §5.3.

## 2. Objetivos, no objetivos y antiobjetivos

**Objetivos**
- Quien llega entiende en un minuto qué es Clavero, qué guarda, cómo lo protege y qué no protege, y sabe descargarla.
- Un manual en PDF que explica, paso a paso, cada función de la 2.x.
- Objetivos internos (O-8: no se anuncian en ningún texto público): WCAG 2.2 AA, desde 320 px de ancho, claro y oscuro, LCP ≤ 2,5 s y CLS ≤ 0,1.

**No objetivos**
- Historia de versiones, formatos internos o detalles de la 1.x.
- Reescribir la política de privacidad. **Sí cambia** en una cosa (O-1): un apartado nuevo «Esta web» y su fecha el día de la fusión. Darle el estilo de la web queda fuera.
- Traducciones: solo español, sin dirigirse a Francia (R-7).
- Dominio propio.

**Antiobjetivos** (lo que la haría un fracaso aunque funcione)
- Que la web cargue o guarde algo: nada de analítica, cookies, almacenamiento en el navegador, scripts, fuentes ni imágenes de terceros.
- Que prometa más de lo que hace la app (O-2 a O-4): nada de «la más segura», «sin vulnerabilidades», «auditada», «independiente» (salvo la negación de O-3), «externa», «de grado militar», «irrompible» ni nada que el código no respalde.
- Que parezca una plantilla genérica o que los efectos estorben para leer.

## 3. Restricciones

- **Alojamiento:** GitHub Pages, que ya publica `docs/` de `main`. Sin cabeceras HTTP propias: la CSP y la política de referencia van en `<meta>`.
- **Lo que ya publica Pages:** todo `docs/` es accesible por URL hoy. La web solo enlaza lo de §5.1.5 (O-3). Añadir una «Nota de origen» al informe de la 1.2.0 (R-8) es un cambio aparte, del dueño si quiere.
- **Textos públicos:** pasan por el Abogado al final (§9 de su dictamen). Valen las palabras prohibidas del proyecto.
- **Nombres de otras apps:** ninguno en la web. En el manual, solo en el capítulo 7 (§5.3, condiciones del Abogado). `CLAUDE.md` se actualiza con la regla ampliada (pregunta 1, condición 8).
- **Marcas ajenas (O-6):** ni el robot de Android, ni el logo de Play, ni el de GitHub, ni siluetas de un móvil de una marca concreta. «Android» y «GitHub», solo como palabras, con la línea de marcas en el pie (R-3).
- **Licencias:** web y manual, Apache-2.0 como la app (R-4); iconos propios o Material Symbols (Apache-2.0, apuntados en `NOTICE`). Las herramientas de prueba (Playwright, su Chromium, axe-core, que es MPL-2.0) se usan desde la instalación local y **no se suben** (R-9).
- **Privacidad del dueño:** solo «Egt17baa». El PDF no lleva rutas ni usuarios del equipo que lo genera (O-5).
- **Capturas reales imposibles:** `FLAG_SECURE` y sin emulador. Las imágenes de la app son **ilustraciones** en HTML/CSS/SVG con datos inventados y sin marcas (O-7: `example.com`, tarjetas que no pasan Luhn u ocultas, wifi inventadas), con el rótulo «Ilustración: la app real puede verse distinta» en la web y en el manual.

## 4. Enfoques considerados

| Enfoque | Qué da | Qué cuesta |
|---|---|---|
| **A. HTML y CSS estáticos en `docs/`, efectos solo con CSS; el PDF se genera desde un HTML del manual con el Chromium que ya hay (Playwright)** | Cero compilación y cero dependencias publicadas; el manual comparte estilos con la web; un solo script reproduce el PDF | Repetir a mano cabecera y pie si hubiera más páginas (aquí, una sola y el manual) |
| B. Astro (sitio estático) y el PDF igual que en A | Componentes y plantillas | Node y una compilación en la CI, dependencias que vigilar, para una web de una página |
| C. Web como A y el manual en Markdown con Pandoc y LaTeX | Tipografía de libro | Otra cadena de herramientas y licencias, estilos distintos a los de la web |

**Elegido: A** (recomendado y aceptado por el dueño al pedir «Crea»): lo mínimo suficiente para una página y un PDF, sin tocar la CI y sin cargar nada de terceros.

## 5. Qué se construye

### 5.1 La web: una sola página, `docs/index.html`

Una página larga con un índice fijo arriba (anclas). Orden e intención (los textos definitivos van al Abogado al final):

1. **Portada.** Logo de la app (el icono de la 2.1, SVG), nombre y la frase de O-2: «Tus contraseñas, tus códigos 2FA y tus archivos, cifrados en tu móvil. Sin cuentas, sin nube propia y sin anuncios.» Dos botones: «Descargar» (§5.1.7) y «Manual (PDF)». Ilustración de un móvil genérico con la bóveda, con el aspecto «Cristal» y su rótulo.
2. **Qué es, en tres frases.** Gratis, de código abierto (Apache-2.0), sin anuncios ni donaciones (sin «para siempre» ni promesas de futuro). «Clavero no recoge ni comparte tus datos.» «Lo que guardas se queda cifrado en tu móvil; solo sale lo que tú decides sacar (una copia, un archivo que compartes) y, si la pides, la comprobación de contraseñas filtradas.» Sobre la web: «Esta web no usa cookies ni analítica y no carga nada de otros sitios», con enlace a la política (O-1).
3. **Qué guarda: la bóveda.** Accesos, 2FA, notas, frases semilla, tarjetas, redes wifi, licencias y pasaportes; carpetas, etiquetas, favoritos, papelera e historial; hasta 10 bóvedas; huella; copias automáticas. Tarjetas cortas con icono y dos líneas.
4. **Qué más hace.** Seis tarjetas: códigos 2FA; cifrar texto y archivos; contactos (enviar cifrado a otra persona con Clavero, sin servidor); fotos (quitar la ubicación, tachar); Inspector de QR; herramientas (generador, PIN, laboratorios, repartir un secreto). Lenguaje llano y la referencia al capítulo del manual.
5. **Cómo la protege** (O-4), en palabras sencillas:
   - se cifra con tu contraseña maestra antes de guardarse; si la olvidas, nadie (tampoco el autor) puede recuperar tus datos;
   - «La única conexión es la que pides tú para comprobar si una contraseña aparece en filtraciones: se envían los 5 primeros caracteres de su huella, no la contraseña»;
   - «Android no deja hacer capturas ni grabaciones de la pantalla de la app»;
   - «Se bloquea al salir de la app, salvo mientras eliges un archivo o escaneas un QR para ella».
   - A la vista, fuera del desplegable (O-3): «Clavero no ha pasado una auditoría de seguridad independiente. Las revisiones publicadas las ha hecho el propio proyecto.»
   - Desplegable «Para quien quiera el detalle»: solo los términos técnicos que `experto-seguridad-cripto` confirme con `archivo:línea`, sin adjetivos; enlaces al README y a los tres informes de la 2.x, nombrados por su objeto: `docs/auditorias/2026-11-21-auditoria-2.0.md`, `2026-11-17-ataque-2.0.md` y `2026-11-27-auditoria-2.1.1-security-audit.md` (con su «Nota de origen»). Nunca el de la 1.2.0 ni «Cloudflare».
6. **Lo que no protege**, al mismo nivel y visible sin desplegar (O-4), desde textos ya aprobados: sin recuperación de la maestra; móvil con *malware*, con acceso *root* o desbloqueado en manos de otro; una foto de la pantalla con otra cámara; el portapapeles mientras dura y otros dispositivos que lo comparten; las copias y archivos que tú sacas; para fondos importantes, un dispositivo hardware dedicado.
7. **Descargar.** Botón a las *Releases* de GitHub (`Clavero-v2.1.2.apk`). «Android 8.0 o posterior» (`minSdk = 26`, `app/build.gradle.kts:31`). Comprobar la descarga (decisión propia, por la pregunta 1 del constructor), en dos niveles:
   - **para todos:** Android solo instala una actualización si está firmada con la misma clave que la app instalada, así que una vez instalada la buena, una falsa no puede sustituirla; y la primera vez, compara la suma del archivo `.sha256` con la del APK (en el ordenador, `certutil -hashfile` en Windows o `shasum -a 256` en macOS y Linux; en el móvil, con el «Laboratorio de hashes» de una Clavero ya instalada);
   - **para avanzados** (desplegable): la huella entera del certificado de firma, comprobada contra `docs/PUBLICAR.md:21`, con `apksigner verify --print-certs`.
   - Sin Google Play (no está publicada).
8. **Manual.** Qué trae, «Describe la versión 2.1.2», tamaño del archivo y botón de descarga.
9. **Preguntas frecuentes.** 5 a 8, con `<details>`: ¿es gratis?, ¿y si pierdo el móvil?, ¿y si olvido la contraseña?, ¿puedo pasar mis contraseñas de otra app? (sin nombrar ninguna), ¿por qué pide la cámara?, ¿funciona sin internet?
10. **Pie.**
    - «Hecha por Egt17baa (seudónimo), particular residente en España, sin ánimo de lucro. Contacto y privacidad: política de privacidad» (R-1; sin aviso legal, que no hace falta, pregunta 3 del Abogado).
    - Código en GitHub; «Textos, ilustraciones y código de esta web y del manual: Apache-2.0, como la app» (R-4).
    - «Android es una marca de Google LLC. GitHub es una marca de GitHub, Inc. Clavero no tiene relación con ellas.» (R-3; solo las marcas que salgan en la página).
    - Fecha de actualización.
    - Ninguna promesa de accesibilidad (O-8).

### 5.2 Diseño visual y efectos

- **Dirección:** minimalista y tranquila, con el lenguaje de la propia app: paneles de «cristal» translúcido sobre un fondo de luces suaves, mucho aire, titulares grandes. Colores de la paleta «Noche» de la app como tokens CSS en `oklch()` (`@layer tokens`), con modo oscuro por `prefers-color-scheme`.
- **Tipografía en la web:** la del sistema (`system-ui`), sin fuentes descargadas.
- **Efectos, solo CSS:**
  - aparición suave de cada sección al hacer *scroll* con `animation-timeline: view()` dentro de `@supports`; sin soporte, el contenido está visible sin animación;
  - un fondo de luces que se mueve muy despacio;
  - la ilustración del móvil con una ligera inclinación y reflejo;
  - las tarjetas se elevan un poco al pasar el ratón o al recibir el foco;
  - todo se apaga con `prefers-reduced-motion: reduce`.
- **JavaScript:** ninguno (la CSP lo prohíbe, §6).
- **Imágenes:** SVG en línea o en `docs/assets/`; un `og-image` PNG propio para cuando se comparta el enlace.

### 5.3 El manual en PDF

- **Fuente:** `web/manual/manual.html` (fuera de `docs/`), con los tokens de la web y estilos de impresión (`@page`, A4, numeración, índice).
- **Salida:** solo el de la versión actual: `docs/manual/clavero-manual.pdf` (dirección estable que enlazan la web y el README). Los de versiones anteriores no se guardan (decisión propia: el historial de git ya los guarda).
- **Generación:** `scripts/web/manual-pdf.mjs` con el Playwright 1.63 preinstalado: `page.pdf()` con `tagged: true` y `outline: true` (PDF etiquetado y con marcadores; decisión propia por la pregunta 5 del constructor, sin prometer accesibilidad, O-8), sin `displayHeaderFooter` que imprima la ruta; título «Clavero: manual de la 2.1.2», autor «Egt17baa». `scripts/web/README.md` explica cómo regenerarlo, la fuente incrustada y su licencia, y que axe-core y Chromium no se suben (R-9).
- **Datos del equipo (O-5.1):** enlaces absolutos (`https://egt17baa.github.io/Seguridad/…`, `https://github.com/Egt17baa/Seguridad/…`) o anclas internas. Una prueba lee el PDF y falla si contiene `file://`, `/home/`, `/Users/` o `C:\`.
- **Fuente incrustada (O-5.2):** en `@media print` se fija una familia con licencia que permite incrustarla (decisión propia: DejaVu Sans, licencia Bitstream Vera, ya usada por `scripts/aspecto-capturas`; si no está, Liberation o Noto, OFL-1.1). Se comprueba con `pdffonts` cuál acaba dentro y se apunta. Nada propietario.
- **El PDF no ejecuta nada (O-5.3):** sin JavaScript, formularios ni adjuntos.
- **Portada (R-6):** «Manual de Clavero 2.1.2 · diciembre de 2026» y «Describe la versión 2.1.2. Si tu app es otra versión, algún texto o botón puede ser distinto.» Colofón con la licencia (R-4) y la línea de marcas (R-3).
- **Contenido** (cada capítulo con pasos numerados, qué se ve, avisos y «si algo sale mal»):
  1. Instalar y comprobar la descarga.
  2. Primeros pasos: crear la bóveda, la contraseña maestra (qué pide y por qué), la guía, «Modo sencillo».
  3. La bóveda: añadir cada tipo de entrada, buscar, filtrar, carpetas, etiquetas, favoritos, papelera, historial, adjuntos, QR de una red wifi.
  4. Varias bóvedas.
  5. Huella y bloqueo.
  6. Copias: exportar, importar, copia automática y su calendario, «Comprobar una copia», qué pasa al cambiar la maestra.
  7. Importar de otra app, con las condiciones del Abogado (pregunta 1): nombres **solo aquí** y los mismos y escritos igual que `imports/ImportTexts.kt`; la línea de marcas al principio del capítulo y en el colofón; sin logotipos, iconos, capturas, colores ni comparaciones; los pasos dentro de la otra app en general («en los ajustes de esa app, busca la opción de exportar y elige el formato X») remitiendo a su ayuda oficial; «sin cifrar» solo si se exportó sin contraseña y la oferta de quitar el archivo con sus límites.
  8. Salud de la bóveda y comprobar filtraciones.
  9. Códigos 2FA: añadir por QR o a mano, exportar por QR.
  10. Cifrar texto y archivos.
  11. Contactos: tu identidad, añadir contactos, comprobar la huella, cifrar y abrir lo recibido.
  12. Herramientas: generador, PIN y códigos, laboratorios, repartir un secreto.
  13. Fotos: limpiar y tachar; Inspector de QR.
  14. Ajustes y aspecto.
  15. Lo que no protege (los límites de O-4) y qué hacer si pierdes el móvil o la contraseña.
  16. Glosario corto.
- **Exactitud:** cada paso se comprueba contra el código y los textos de la app (`*Texts.kt`); las etiquetas de los botones se copian tal cual.
- **El manual no va a Google Play** ni a la ficha ni a sus «Novedades»; sí se enlaza desde la web y el README.

### 5.4 La política (O-1)

Un apartado «Esta web» en `docs/privacidad.html`, con el texto propuesto por el Abogado; lo que diga de GitHub se comprueba antes contra su declaración de privacidad vigente y se cita sin plazos ni detalles no leídos allí. Fecha nueva el día de la fusión. El resto no cambia.

### 5.5 Mantenimiento con cada versión (decisión propia, por la pregunta 3 del constructor)

- Un test del proyecto falla si el manual (`web/manual/manual.html`) no dice el `versionName` de la app, y si la suma SHA-256 de `manual.html` no coincide con la apuntada en `docs/manual/fuente.sha256`, que escribe el script al generar el PDF. Así, subir de versión obliga a repasar y regenerar el manual, y el PDF no se desincroniza de su fuente.
- `docs/PUBLICAR.md` gana un paso: repasar la web y el manual, regenerar el PDF y cambiar su versión.
- La web nombra la versión solo en «Descargar» y «Manual», y el mismo test lo comprueba.

## 6. Seguridad y privacidad de la web

- CSP en `<meta>`: `default-src 'none'; img-src 'self'; style-src 'self'; font-src 'none'; script-src 'none'; base-uri 'none'; form-action 'none'` (se ajusta si algún efecto lo exige, nunca a terceros). *Revisión final (2-12-2026, D10 del director):* sin `data:` en `img-src`, porque la web no usa imágenes `data:`; cambia a la vez en `docs/index.html` y en la constante `CSP` de `scripts/check-textos.mjs`.
- `<meta name="referrer" content="no-referrer">`; enlaces externos con `rel="noopener noreferrer"`.
- Sin formularios, sin almacenamiento, sin peticiones a terceros. Los registros técnicos de GitHub Pages, en la política (O-1).

## 7. Cómo se comprueba

- Playwright: capturas a 375, 768, 1280 y 1920 px, en claro y oscuro, con y sin movimiento reducido; falla si sale alguna petición fuera del sitio; consola sin errores; teclado y foco visible; y (R-2) sin cookies (`context.cookies()` vacío), sin `localStorage`, `sessionStorage` ni IndexedDB, sin ningún `<script>`.
- axe-core desde la instalación local: cero fallos AA (objetivo interno).
- Validación del HTML.
- El PDF: `pdffonts`, la prueba de rutas (O-5.1), que no tiene JavaScript ni hace peticiones, y que el texto se extrae en orden.
- Tests del proyecto: `PublishedTextsTest` amplía su revisión a `docs/index.html` y `web/manual/manual.html` (palabras prohibidas; «independiente» solo en la negación; nada de «Cloudflare» ni del informe de la 1.2.0); una prueba como `ImportTextsTest` comprueba que los nombres de otras apps solo están en el capítulo 7 y son los de `ImportTexts.kt`; la de §5.5; y que `PublishedFilesNameNoModelTest` cubre los archivos nuevos.
- Lo técnico que afirman la web y el manual, revisado por `experto-seguridad-cripto` e Ingeniero Móvil Senior con `archivo:línea`.
- Revisión final (pregunta 2 del constructor, ver §8): `code-review`, `security-review`, la revisión de veracidad de arriba, el director y el Abogado final con sus cambios aplicados.

## 8. Decisiones del dueño (1-12-2026)

1. **Diseño aprobado**, y el **estilo del boceto** (`docs/superpowers/handoff/sdd-web/boceto.html`, con sus capturas): barra de cristal fija, lema con degradado dorado, violeta y azul, móvil inclinado que flota, tarjetas de cristal, «Lo que hace» y «Lo que no puede hacer» lado a lado, pasos numerados en «Descargar». Los textos del boceto son provisionales.
2. **Revisión final de un cambio que solo toca la web:** «como digas». Como no se toca la app, la auditoría completa (MASVS) se sustituye por la revisión de veracidad (§7) y la de seguridad de la web (`security-review` con `seguridad-web`); sin ataque; `code-review`, el director y el Abogado final siguen. En su propio PR, sin cambiar `versionName` ni etiqueta.
3. **Anterioridades del logo y del nombre (R-5): se publica sin esa búsqueda.** Riesgo aceptado por el dueño.

## 9. Lo que queda al constructor

El texto exacto de cada sección (dentro de §5.1 y con el Abogado al final), las ilustraciones, el número de preguntas frecuentes, el orden fino del manual y los detalles de los efectos, siempre dentro de §5.2 y §6.

## 10. La web en su propia rama (dueño, 1-12-2026; sustituye a lo anterior donde choque)

- **`main` es solo de la app.** La web vive en la rama `gh-pages`, sin historia común con `main`; se trabaja en `ccr-0aa27f95-u038cd-web` y entra en `gh-pages` con un PR cuando lo pida el dueño. GitHub Pages pasa a publicar `gh-pages` / carpeta `docs/` (paso del dueño en *Settings → Pages*, al final). Desde entonces, los demás documentos de `docs/` de `main` dejan de servirse en `egt17baa.github.io` (resuelve R-8 del Abogado); siguen en el repositorio.
- **Rutas en `gh-pages`:** lo publicado, en `docs/` (`index.html`, `assets/`, `manual/clavero-manual.pdf`, `privacidad.html`); las fuentes del manual, en `fuentes/manual/`; los scripts, en `scripts/`; diseño, plan, dictámenes, boceto y registro, en `proceso/` (no se publican).
- **La política sigue en `main`** (la app la enlaza y sus tests la comprueban). `gh-pages` lleva una copia idéntica en la misma dirección (`privacidad.html`), y una comprobación falla si no coincide con `origin/main:docs/privacidad.html`. El apartado «Esta web» (O-1) se añade en `main`, con su PR; después se copia.
- **En `main` solo cambian:** la política (O-1), `CLAUDE.md` (la regla de nombres de otras apps ampliada al capítulo 7 del manual y dónde vive la web) y un enlace a la web en el README.
- **Comprobaciones:** sin Gradle en `gh-pages`; los tests de textos de §7 pasan a `scripts/check-textos.mjs` (Node, sin dependencias), que lee de `origin/main` el `versionName`, los nombres de `ImportTextsTest` y la política. Un flujo de GitHub Actions en `gh-pages` lo corre en cada push y PR. Las del navegador y el PDF, en local.
- **Estilo (dueño, 1-12-2026):** la versión clara del boceto (`proceso/boceto/elegido-claro.png`) es la principal; la web pasa a oscuro solo si el dispositivo del visitante está en modo oscuro.

> **Nota de la revisión final (2-12-2026, CR-11): rutas antiguas.** Lo de arriba de §10 cita rutas de cuando el diseño vivía en `main`. Su equivalencia en esta rama: `docs/superpowers/specs/2026-12-01-clavero-web-design.md` → `proceso/diseño.md`; `docs/superpowers/plans/2026-12-01-clavero-web.md` → `proceso/plan.md`; `docs/superpowers/handoff/sdd-web/abogado-web-inicio.md` → `proceso/abogado-inicio.md`; `docs/superpowers/handoff/sdd-web/boceto.html` y sus capturas → `proceso/boceto/` (`boceto.html`, `elegido-claro.png`, `icono.png`; las demás capturas no se trajeron); `web/manual/manual.html` → `fuentes/manual/manual.html`; `web/manual-pdf.mjs` → `scripts/manual-pdf.mjs`; los tests de textos de `PublishedTextsTest` (§7) → `scripts/check-textos.mjs`. Las rutas de `docs/` (`docs/assets/`, `docs/manual/…`) son las mismas en `gh-pages`. Y, de la misma revisión, la CSP sin `data:` (§6, D10).
