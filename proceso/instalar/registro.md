# Registro de «Cómo instalarla» y la descarga directa

Copia del registro de trabajo (decisiones «Ruling:», revisión final y Abogado). Tras desplegar se añaden las comprobaciones del plan («Después», punto 4).

Pre-flight: T3 consume los archivos de T1 (rutas assets/instalar.mp4, -poster.png, .vtt: coinciden) y el ancla #descargar de T2 (existe). Sin conflictos.
Ruling: los scripts task-start/task-done buscan «Task N» y el plan usa «Tarea N» — llevo el registro a mano con el mismo formato — ninguno.
Tarea 1: Ruling: problemasDeMetadatos en un MP4 mira solo las cajas de primer nivel fuera de mdat — los bytes comprimidos daban «C:\» y correos por azar (falso positivo con el vídeo real) — si un metadato se escondiera en mdat no se vería; ffprobe del README lo cubre a mano.
Tarea 1: Ruling: el póster es un fotograma a 540×960 (no 720×1280) — 199 KB en lugar de más; se ve a un ancho máximo — ninguno.
Tarea 1: complete (commits f19d1d8..3649f13, tests: node scripts/check-textos.test.mjs && node scripts/check-textos.mjs → todo bien, 18 comprobaciones)
Tarea 2: Ruling: el curl del README acepta el 302 con attachment como prueba, porque el proxy de la nube contesta 401 a la segunda petición — ninguno fuera de la nube.
Tarea 2: Ruling: los dos enlaces de debajo van en un <p class="mas-enlaces"> con padding para que el toque mida al menos 24 px — ninguno.
Tarea 2: complete (commits 3649f13..f82d2a3, tests: node scripts/check-textos.test.mjs && node scripts/check-textos.mjs → todo bien, 20 comprobaciones)
Tarea 3: Ruling: check-web recarga la página tras poner el oído a las peticiones del MP4 — abrir() ya la había cargado y la prueba no veía el preload=auto (comprobado en rojo con preload=auto) — ninguno.
Tarea 3: Ruling: frase de entrada nueva, «Clavero se instala desde el archivo APK, sin pasar por una tienda de apps. El vídeo y los pasos de abajo te lo explican.» (no «no está en ninguna tienda», que dejaría de ser cierto si se publica en Play) — para el Abogado al final.
Tarea 3: Ruling: <track default> (los subtítulos salen sin tocar nada) y enlace de respaldo «Ver el vídeo (MP4, 2,4 MB)» dentro del <video> — para quien no puede oírlo; el tamaño no lo fija ninguna comprobación (minor si cambia el vídeo).
Tarea 3: complete (commits f82d2a3..117fa03, tests: check-textos.test + check-textos (21) + check-pdf + check-web con axe → todo bien; axe: mismos 24 avisos de contraste «a revisar a mano» que antes)
Final review: revisor nuevo (opus), 0 Critical, 2 Important, 9 Minor. Según CLAUDE.md («Detalles menores: se arreglan todos»), los menores entran también en la pasada de arreglos.
Final: fixed I-1 (el vídeo dice menos que los pasos) — LINEA_VIDEO_PASOS bajo el vídeo, comprobada en comprobarInstalar (RED: falta la línea → GREEN); riesgo con nombre ampliado en README y diseño §9.2.
Final: Ruling: I-1 no rehace la voz — el dueño decidió el 3-12-2026 dejar el vídeo como está; se le vuelve a ofrecer — si no se rehace, quien solo vea el vídeo no oye qué hacer si Play Protect avisa.
Final: fixed I-2 (falsos positivos en el PNG) — trozosSinDatos salta IDAT y legible() exige tramos de 6+; pruebas IDAT con C:\ y moov con tramos cortos RED→GREEN; 0 de 18 pósteres fallan (antes 8 de 18).
Final: fixed M-1 — problemaDelTamañoDelVideo, «MP4, 2,5 MB» RED→GREEN.
Final: fixed M-2 — póster de 64 colores, 77 KB (antes 199 KB), MAX_POSTER 80 KB RED→GREEN.
Final: fixed M-3 — problemasDelVtt con afirmaciones absolutas; «independiente» ya lo marca problemas() RED→GREEN.
Final: fixed M-4 — atributosLegibles lee label RED→GREEN.
Final: fixed M-5 — el «todo bien» de las pruebas va al final.
Final: fixed M-6 — h3 id=comprobar y enlaces a #comprobar, comprobados en comprobarInstalar RED→GREEN.
Final: fixed M-7 — README: repaso de Honor, Play Protect y el vídeo en cada versión, y la fecha de Honor pendiente del dueño; plan: curl del .vtt tras desplegar.
Final: fixed M-8 — problemasDeDescargaDirecta: otra versión, V mayúscula y releases/latest en toda la página RED→GREEN.
Final: fixed M-9 — textoDeVtt por bloques (NOTE, STYLE, REGION) y entidades RED→GREEN.
Final: suite check-textos.test + check-textos (21) + check-pdf + check-web con axe → todo bien (442bf25).
Abogado final: «se puede publicar, con cambios» (proceso/instalar/abogado-final.md). Aplicados O-7 (línea bajo el vídeo que dice en qué se queda corto; LINEA_VIDEO_PASOS RED→GREEN), O-8 (README sin «del dueño» en la cuenta ni en el móvil), R-7 (último subtítulo, 63,0–66,5 s) y R-9 (neutralidad en diseño, plan y abogado-inicio). Pendientes del dueño: C-1 (leer las condiciones de ElevenLabs antes de fusionar), R-6 (fecha de la ruta de Honor), R-8 (licencia del póster y los subtítulos; la línea de ahora vale), R-10 (solo si el experto confirma qué hace la Protección avanzada de Android).
Suite: check-textos.test + check-textos (21) + check-pdf + check-web con axe → todo bien (6018366).
C-1 (3-12-2026): condiciones de ElevenLabs leídas desde la sesión (ayuda de publicar, Términos y Política de usos prohibidos, las dos del 09-10-2026, y la página de modelos). Coinciden con lo publicado: uso no comercial y «elevenlabs.io» en el título; eleven_v4 no es beta; nada impide GitHub Pages. Hallazgo: el MP3 trae un manifiesto C2PA con un identificador de la generación; no va en el MP4 (se perdió al mezclar y no se repone por privacidad). Lo permite la política porque no se quita para disimular: la voz sintética se dice a la vista. Apuntado en el README («El vídeo de instalar»).

## Publicado (3-12-2026)

PR #28 fusionado en `gh-pages` (`30bcca9`) y desplegado con la aprobación del dueño («pages build and deployment», `success`). Comprobado sobre https://egt17baa.github.io/Seguridad/ (plan, «Después», punto 4):

- `index.html`, `assets/instalar.mp4`, `assets/instalar.vtt`, `assets/instalar-poster.png`, `assets/web.css`, `manual/clavero-manual.pdf` y `privacidad.html`: iguales, byte a byte, a `gh-pages`; `privacidad.html`, igual a la de `main`.
- Tipos: `video/mp4`, `text/vtt; charset=utf-8` e `image/png`. `Range: bytes=0-99` al MP4 → `206` con `content-range: bytes 0-99/2474421`.
- Enlaces directos de «Descargar»: `302` con `response-content-disposition=attachment` y el nombre `Clavero-v2.1.2.apk` y `Clavero-v2.1.2.apk.sha256`.
- En un navegador (Chromium, 375 px) sobre la web publicada: ninguna petición fuera de `egt17baa.github.io`, consola sin errores, el MP4 no se pide al cargar ni al llegar a la sección y sí al reproducir; el vídeo avanza (67 s, 720×1280) y los subtítulos se ven (14 cues, `showing`). La CSP publicada lleva `media-src 'self'`.
- Sin comprobar aquí: la redirección de `http://` a `https://` (el proxy de la sesión no deja peticiones `http`); se comprobó el 2-12-2026 y no ha cambiado nada de *Settings → Pages*.

Pendientes del dueño, sin prisa: R-6 (fecha de la ruta de Honor), R-8 (licencia de la portada y los subtítulos, opcional) y, si quiere, rehacer la voz del vídeo.
