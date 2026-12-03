# Web de Clavero, descarga directa y «Cómo instalarla»: plan de implementación

> **Para quien lo ejecute:** usar superpowers:subagent-driven-development (recomendado) o superpowers:executing-plans, tarea a tarea. Los pasos llevan casillas (`- [ ]`).

**Objetivo:** que «Descargar el APK» y su `.sha256` bajen directamente desde GitHub, y añadir la sección «Cómo instalarla» con el vídeo propio, sus subtítulos y los cinco pasos escritos.

**Arquitectura:** web estática en `docs/` (rama `gh-pages`), sin JavaScript. Las comprobaciones de textos (`scripts/check-textos.mjs`, funciones puras en `scripts/lib/*.mjs` con sus pruebas en `scripts/check-textos.test.mjs`) fijan cada texto obligatorio; `scripts/check-web.mjs` mira la página en Chromium.

**Tecnología:** HTML y CSS; Node (sin dependencias nuevas); ffmpeg y Playwright solo en la sesión, para preparar el vídeo y comprobar la página (no se suben).

**Diseño:** `proceso/instalar/diseño.md` (aprobado por el dueño el 3-12-2026), con `abogado-inicio.md` y `experto-seguridad.md`. Quien ejecute lee los tres.

## Restricciones globales

- Rama `ccr-5066a9d8-e0t3z9-instalar`. Commits como `Egt17baa <218530650+Egt17baa@users.noreply.github.com>` (`git -c user.name=… -c user.email=…`); el mensaje termina solo con `Claude-Session: https://claude.ai/code/session_01Bf3fT2hGmaP9oFxTtm9xPA`; **nunca** `Co-Authored-By` ni nombres de modelos. Sin `--amend` ni *force push*. Sin PR hasta que lo pida el dueño.
- Nada de pago, nada de fuera: sin scripts, cookies, almacenamiento ni recursos de otros sitios; sin dependencias nuevas en el repositorio.
- CSP exacta, en el `<meta>` y en la constante `CSP`: `default-src 'none'; img-src 'self'; media-src 'self'; style-src 'self'; font-src 'none'; script-src 'none'; base-uri 'none'; form-action 'none'`.
- Palabras prohibidas (`scripts/lib/palabras.mjs`), nunca «segura», «auditada», «externa», «independiente» (salvo `FRASE_O3`). «Google» solo en `LINEA_R3` y en la línea de marcas nueva.
- La sección `instalar` no nombra ninguna versión (`comprobarVersionWeb`).
- No se tocan `LINEA_R3`, `LINEA_R4`, el manual ni su PDF, ni `docs/privacidad.html`.
- Ningún dato del dueño en los archivos ni en sus metadatos.
- Textos fijos (copiados del diseño, §5):
  - `TITULO_VIDEO` = «Vídeo: cómo instalar Clavero (1 minuto). Voz sintética hecha con elevenlabs.io.»
  - `ROTULO_VIDEO` = «Ilustración: tu móvil puede verse distinto. El nombre del archivo que sale en el vídeo es de ejemplo: descarga siempre el de esta página.»
  - `ANDROID_VIDEO` = «Los pasos son los de Android 13 o posterior; los nombres y el sitio de cada opción cambian según la marca. Clavero funciona desde Android 8.0.»
  - `PASOS_INSTALAR` = los cinco pasos de §5.2, literales.
  - `LINEA_S5` = «Si activaste la Protección avanzada del propio Android, no la apagues para instalar Clavero.»
  - `LINEA_SUMA_INSTALAR` = «La suma solo prueba que el archivo llegó entero. Lo que prueba que es de Clavero es la firma: lo explica «Cómo comprobar la descarga».»
  - `FRASE_SUMA_FIRMA` = «La suma viene del mismo sitio que el APK: si alguien cambiara los dos en GitHub, seguirían coincidiendo. Por eso cuenta también la firma, que solo puede poner quien tiene la clave del autor.»
  - `LINEA_MARCAS_INSTALAR` = «Play Protect es una marca de Google LLC. Honor es una marca de su titular. Se nombran solo para explicar cómo instalar Clavero, y Clavero no tiene relación con ellas.»
  - `LINEA_LICENCIA_VIDEO` = «El vídeo «Cómo instalarla» no entra en esa licencia: su voz sintética se hizo con el plan gratuito de elevenlabs.io y sigue las condiciones de ese servicio.»
  - Enlace del manual: «Manual en PDF (la instalación está en el capítulo 1)».

## Lo que hay que vigilar en la revisión

1. **El texto que trae el `.vtt`**: es texto publicado (subtítulos). Debe pasar las palabras prohibidas y los nombres de otras apps (solo «Play Protect» y «Honor», cubiertos por la línea de marcas). Prueba en la tarea 1.
2. **Un enlace directo con otra versión, o con `V` mayúscula**: `enlacesDeDescarga(v)` construye las dos URL desde `versionDeLaApp()`; la comprobación exige esas dos exactas. Prueba en la tarea 2.
3. **«Google» que se cuela fuera de las líneas de marcas** (pasos, figcaption, `aria-label`): `comprobarNombresWeb` quita solo `LINEA_R3` y `LINEA_MARCAS_INSTALAR`. Prueba en la tarea 3.
4. **El vídeo se baja al cargar la página** (un `preload` distinto de `none` o un `autoplay`): `check-web` falla si hay una petición a `instalar.mp4` sin reproducir. Tarea 3.
5. **Metadatos con rutas o correos en el MP4 o bloques de texto en el PNG**: `problemasDeMetadatos` (tarea 1), probado con un PNG con `tEXt` y con bytes que contienen `/home/`.

---

### Tarea 1: el vídeo, el póster y los subtítulos, sin metadatos

**Archivos:**
- Crear: `docs/assets/instalar.mp4`, `docs/assets/instalar-poster.png`, `docs/assets/instalar.vtt`, `scripts/lib/medios.mjs`
- Modificar: `scripts/check-textos.mjs` (nueva `comprobarMedios` en `COMPROBACIONES`, antes de `comprobarOrden`), `scripts/check-textos.test.mjs`, `README.md` (sección nueva «El vídeo de instalar»)

**Interfaces:**
- Produce: `problemasDeMetadatos(bytes: Buffer, tipo: "mp4" | "png"): string[]` y `textoDeVtt(vtt: string): string` en `scripts/lib/medios.mjs`; `MAX_MP4 = 5 * 1024 * 1024` en `check-textos.mjs`.

- [ ] **Paso 1: pruebas que fallan** (en `check-textos.test.mjs`):

```js
import { problemasDeMetadatos, textoDeVtt } from "./lib/medios.mjs";
const png = (extra) => Buffer.concat([Buffer.from("89504e470d0a1a0a", "hex"), extra]);
const trozo = (tipo, datos) => { const d = Buffer.from(datos); const l = Buffer.alloc(4); l.writeUInt32BE(d.length);
  return Buffer.concat([l, Buffer.from(tipo), d, Buffer.alloc(4)]); };
assert.deepEqual(problemasDeMetadatos(png(Buffer.concat([trozo("IHDR", "x".repeat(13)), trozo("IEND", "")])), "png"), []);
assert.equal(problemasDeMetadatos(png(Buffer.concat([trozo("IHDR", "x".repeat(13)), trozo("tEXt", "Author\0x"), trozo("IEND", "")])), "png").length, 1);
assert.equal(problemasDeMetadatos(png(trozo("eXIf", "x")), "png").length, 1);
assert.equal(problemasDeMetadatos(Buffer.from("....ftypisom..../home/alguien/x.mp4"), "mp4").length, 1);
assert.equal(problemasDeMetadatos(Buffer.from("....C:\\Users\\x"), "mp4").length, 1);
assert.equal(problemasDeMetadatos(Buffer.from("....a@b.com...."), "mp4").length, 1);
assert.deepEqual(problemasDeMetadatos(Buffer.from("....ftypisom....Lavf61"), "mp4"), []);
assert.equal(textoDeVtt("WEBVTT\n\n00:00.800 --> 00:04.000\nUno.\n\n00:04.000 --> 00:06.000\nDos <b>x</b>.\n").trim(), "Uno. Dos x.");
```

- [ ] **Paso 2:** `node scripts/check-textos.test.mjs` → falla (no existe `./lib/medios.mjs`).
- [ ] **Paso 3: implementar `scripts/lib/medios.mjs`.** PNG: recorrer los trozos tras la firma y dar un fallo por cada `tEXt`, `iTXt`, `zTXt` o `eXIf`. MP4 (y también el PNG): buscar en los bytes como latin1 `/home/`, `/Users/`, `C:\`, `file://` y un correo (`/[\w.+-]+@[\w-]+\.[\w.]+/`). `textoDeVtt`: quitar la cabecera, las líneas de tiempos y de número de pista, las etiquetas, y unir con espacios.
- [ ] **Paso 4:** las pruebas pasan.
- [ ] **Paso 5: `comprobarMedios()`** en `check-textos.mjs`: existen los tres archivos; el MP4 pesa ≤ `MAX_MP4`; `problemasDeMetadatos` vacío para el MP4 y el póster; el texto del `.vtt` (`textoDeVtt`) sin `problemas()` ni nombres de otras apps salvo «play protect» y «honor» (se quitan esas dos palabras antes de buscar; «google» no puede salir).
- [ ] **Paso 6: preparar los archivos** desde `git show origin/ccr-0aa27f95-u038cd-web:proceso/promo/salida/clavero-instalar.mp4`:
  - `ffmpeg -i origen.mp4 -map_metadata -1 -map_chapters -1 -vf scale=720:1280 -c:v libx264 -crf 28 -preset slow -pix_fmt yuv420p -c:a aac -b:a 96k -ac 1 -movflags +faststart -metadata title="Cómo instalar Clavero. Voz sintética hecha con elevenlabs.io." docs/assets/instalar.mp4`; si pasa de 4 MB, subir el `-crf` de 2 en 2.
  - Póster: un fotograma de la escena de inicio («Instala Clavero sin tienda de apps»), que no enseñe la versión ni Play Protect: `ffmpeg -ss <s> -i docs/assets/instalar.mp4 -frames:v 1 -map_metadata -1 docs/assets/instalar-poster.png`. Mirar la imagen y unos cuantos fotogramas sueltos (pasos 1 a 5): ni hora real, ni operador, ni notificaciones, ni modelo de móvil.
  - `ffprobe -v error -show_format -show_streams docs/assets/instalar.mp4 | grep TAG:` → solo `encoder`, `title`, `handler_name`/`vendor_id` de las pistas.
  - `instalar.vtt`: los cues del guion (`git show origin/ccr-0aa27f95-u038cd-web:proceso/promo/guiones/instalar.txt`), una frase por cue, con los tiempos de la voz (empieza a 0,8 s; pausas con `ffmpeg -i docs/assets/instalar.mp4 -af silencedetect=noise=-35dB:d=0.3 -f null -`). Las cifras de los pasos («Uno.», «Dos.») se escriben como en el guion.
- [ ] **Paso 7: README de la rama**, sección «El vídeo de instalar»: de dónde sale (rama y ruta de arriba), cómo se recomprime (las órdenes del paso 6), la voz (ElevenLabs, plan gratuito del dueño, voz «Íñigo», modelo `eleven_v4`, generada el 2-12-2026; condiciones: atribución «elevenlabs.io» en el título y uso no comercial, decisión del dueño del 3-12-2026), que no se usa en la ficha de Google Play ni en nada con ánimo de lucro, la música (sintetizada, `scripts/musica2.py` de la rama de promo) y lo que se dibujó con HTML y CSS (fuentes del sistema y emojis de las fuentes de Chromium del equipo: apuntar cuáles y su licencia, mirando `fc-list` en la sesión). Y el riesgo con nombre: el vídeo dice «si quieres» en la frase del permiso y el paso 5 lo recomienda (dueño, 3-12-2026).
- [ ] **Paso 8:** `node scripts/check-textos.test.mjs && node scripts/check-textos.mjs --sin-orden` → `comprobarMedios` sin fallos (las demás pueden fallar aún solo por lo que hacen las tareas 2 y 3: ninguna, en esta tarea).
- [ ] **Paso 9: commit** («Web, instalar, tarea 1: vídeo, póster y subtítulos sin metadatos»).

### Tarea 2: descarga directa

**Archivos:**
- Modificar: `docs/index.html:146-175` (sección `descargar`), `docs/assets/web.css` (estilo del enlace pequeño), `scripts/check-textos.mjs`, `scripts/check-textos.test.mjs`, `README.md` («Con cada versión de la app», paso 2, y «Publicar»: el `curl`)

**Interfaces:**
- Produce: `enlacesDeDescarga(v: string): { apk: string, suma: string, todas: string }` y `FRASE_SUMA_FIRMA` exportados de `check-textos.mjs`.

- [ ] **Paso 1: prueba que falla:**

```js
import { enlacesDeDescarga } from "./check-textos.mjs";
assert.deepEqual(enlacesDeDescarga("2.1.2"), {
  apk: "https://github.com/Egt17baa/Seguridad/releases/download/v2.1.2/Clavero-v2.1.2.apk",
  suma: "https://github.com/Egt17baa/Seguridad/releases/download/v2.1.2/Clavero-v2.1.2.apk.sha256",
  todas: "https://github.com/Egt17baa/Seguridad/releases",
});
```

- [ ] **Paso 2:** falla (no existe la función).
- [ ] **Paso 3: `enlacesDeDescarga`** y **`comprobarDescargaDirecta()`** (en `COMPROBACIONES`, antes de `comprobarOrden`): en la sección `descargar`, con `v = versionDeLaApp()`, están los tres enlaces exactos; el del APK es el de un `<a class="btn primary">`; ninguno es `releases/latest`; ningún enlace de fuera lleva `download`; el texto tiene `FRASE_SUMA_FIRMA`; y no dice «de la misma página».
- [ ] **Paso 4:** la prueba pasa; `node scripts/check-textos.mjs --sin-orden` → `comprobarDescargaDirecta` falla (la web aún no cambia).
- [ ] **Paso 5: cambiar la sección `descargar`** (diseño §5.1): botón «Descargar el APK» al APK; debajo, enlace pequeño «Descargar su suma (.sha256)»; «Ver el código» y «Todas las versiones»; paso 1 («el archivo `Clavero-v2.1.2.apk` con el botón, y su `Clavero-v2.1.2.apk.sha256` con el enlace de debajo»); `FRASE_SUMA_FIRMA` tras la frase de la suma. Todos con `rel="noopener noreferrer"`.
- [ ] **Paso 6: README:** en «Con cada versión de la app», paso 2, añadir: antes de fusionar, `curl -sIL <url> | grep -iE '^(HTTP|content-disposition)'` a los dos enlaces directos, con `302`, `200` y `attachment`.
- [ ] **Paso 7:** `node scripts/check-textos.test.mjs && node scripts/check-textos.mjs --sin-orden` → sin fallos salvo los de la tarea 3 (ninguno aún) — todo verde. Comprobar los dos enlaces con el `curl` del paso 6.
- [ ] **Paso 8: commit** («Web, instalar, tarea 2: descarga directa del APK y de su suma»).

### Tarea 3: la sección «Cómo instalarla», la CSP y el pie

**Archivos:**
- Modificar: `docs/index.html` (CSP, menú, sección `instalar` tras `descargar`, pie), `docs/assets/web.css`, `scripts/check-textos.mjs`, `scripts/check-textos.test.mjs`, `scripts/check-web.mjs`

**Interfaces:**
- Consume: los archivos de la tarea 1; la sección `descargar` de la tarea 2 (ancla `#descargar`).
- Produce: las constantes de «Restricciones globales» exportadas de `check-textos.mjs`, y `quitarLineasDeMarcas(texto: string): string`.

- [ ] **Paso 1: pruebas que fallan:**

```js
import { CSP, quitarLineasDeMarcas, LINEA_MARCAS_INSTALAR, LINEA_R3, PASOS_INSTALAR } from "./check-textos.mjs";
assert.ok(CSP.includes("media-src 'self'") && !/media-src[^;]*(?:blob:|data:|https?:)/.test(CSP));
assert.ok(!quitarLineasDeMarcas(`a ${LINEA_R3} b ${LINEA_MARCAS_INSTALAR} c`).toLowerCase().includes("google"));
assert.ok(quitarLineasDeMarcas("toca Google Play Protect").toLowerCase().includes("google"));
assert.equal(PASOS_INSTALAR.length, 5);
assert.ok(PASOS_INSTALAR[4].includes("quita «Permitir de esta fuente»") && !PASOS_INSTALAR.join(" ").includes("Google"));
```

- [ ] **Paso 2:** fallan.
- [ ] **Paso 3:** constantes (literales del diseño, §5.2 y §5.3), `CSP` nueva, `quitarLineasDeMarcas` (quita `LINEA_R3` y `LINEA_MARCAS_INSTALAR` del texto normalizado) usada por `comprobarNombresWeb`, y **`comprobarInstalar()`** (en `COMPROBACIONES`, antes de `comprobarOrden`): existe `<section id="instalar">` justo después de `descargar`; tiene un `<video>` con `controls`, `preload="none"`, `playsinline`, `poster="assets/instalar-poster.png"`, un `<source src="assets/instalar.mp4" type="video/mp4">`, un `<track kind="captions" srclang="es" src="assets/instalar.vtt">`, sin `autoplay`; el `aria-labelledby` del vídeo apunta al elemento con `TITULO_VIDEO`; están `ROTULO_VIDEO`, `ANDROID_VIDEO`, los cinco `PASOS_INSTALAR` en un `<ol>` y en orden, `LINEA_S5`, `LINEA_SUMA_INSTALAR` y el enlace al manual con `download` y su texto; el pie tiene `LINEA_MARCAS_INSTALAR` después de `LINEA_R3` y `LINEA_LICENCIA_VIDEO` después de `LINEA_R4`; el menú enlaza `#instalar`.
- [ ] **Paso 4:** las pruebas pasan; `check-textos --sin-orden` falla en `comprobarNadaDeFuera` (CSP) y `comprobarInstalar`.
- [ ] **Paso 5: la web:** CSP nueva en el `<meta>`; entrada «Instalar» en el menú; la sección (`<figure>` con el título, el vídeo y un enlace de respaldo al MP4 dentro del `<video>`, los rótulos a la vista, la lista de pasos, las dos líneas y el enlace al manual); las dos líneas del pie; estilos en `web.css` reutilizando los que hay (`.card`, `.steps`, `.sub`), el vídeo con `max-width` para que no ocupe toda la pantalla en un ordenador y `width`/`height` reales para que no salte la página.
- [ ] **Paso 6: `check-web.mjs`:** tipos `.mp4` → `video/mp4` y `.vtt` → `text/vtt; charset=utf-8` en el servidor; nueva comprobación: al cargar la página (y al bajar hasta el final) no hay ninguna petición a `instalar.mp4`.
- [ ] **Paso 7:** `node scripts/check-textos.test.mjs && node scripts/check-textos.mjs` (todo, también el orden) y `node scripts/check-pdf.mjs docs/manual/clavero-manual.pdf` en verde; `node scripts/check-web.mjs <scratchpad>/capturas` sin fallos; mirar las capturas claro y oscuro a 375 y 1280 px; con axe-core en una carpeta temporal (README), sin fallos nuevos.
- [ ] **Paso 8: commit** («Web, instalar, tarea 3: sección «Cómo instalarla», CSP y pie»).

### Después: revisión final y publicación

1. Revisión de la rama (`code-review` y `security-review`), con las secciones «Revisión experto-seguridad-cripto» y «Revisión Ingeniero Móvil Senior».
2. **Abogado al final** sobre todos los textos nuevos y el vídeo (`proceso/instalar/abogado-final.md`), con sus cambios aplicados.
3. PR a `gh-pages` cuando lo pida el dueño; el check «textos» en verde; el dueño aprueba el despliegue.
4. Tras desplegar: `curl -sI https://egt17baa.github.io/Seguridad/assets/instalar.mp4` (`video/mp4`) y con `-H 'Range: bytes=0-99'` (206); `curl -sI …/assets/instalar.vtt` (`text/vtt`, o Firefox no enseña los subtítulos); los dos enlaces directos (302 → `attachment`); y apuntarlo en `proceso/instalar/registro.md`.
