# Parte del 2-12-2026: Clavero 2.1.2, la web y los vídeos

Este parte es para seguir en otra sesión. Resume dónde está todo y qué falta. Manda lo que diga el dueño; las reglas del proyecto, en el `CLAUDE.md` de `main` (más nuevo que el de esta rama).

## 1. Clavero 2.1.2: publicada

- PR #25 fusionado en `main` (`9a994b0`), etiqueta `v2.1.2` y *release* con `Clavero-v2.1.2.apk` y su `.sha256`.
- Historia y revisiones: `docs/superpowers/handoff/sdd-2.1.2/` y el parte `docs/superpowers/handoff/2026-11-28-clavero-2.1.2-parte.md`.
- **Para la próxima versión de la app (R-6 del Abogado de la web):** en la vista previa de la app, `PREVIEW_LINE` dice `usuario@ejemplo.com`; debe decir `usuario@example.com`.

## 2. La web de Clavero: publicada

- Dirección: **https://egt17baa.github.io/Seguridad/** (gratis, sin dominio propio: decisión del dueño). Cambiar el repositorio a «Clavero» es una idea para el futuro (necesita una versión de transición de la app, mantener viva la URL vieja de la política y el Abogado).
- Una página y un manual en PDF (55 páginas), en la rama `gh-pages`, que no comparte historia con `main`. Pages sirve `gh-pages` / `docs`.
- Rama de trabajo: `ccr-0aa27f95-u038cd-web`. Su carpeta `proceso/` guarda el diseño, el plan, el registro (`.superpowers/sdd/plan/progress.md`) y los dictámenes del Abogado (`abogado-inicio.md`, `abogado-final.md`).
- Orden en que se publicó (2-12-2026):
  1. PR #26: la política con el apartado «Esta web», desde la rama `ccr-0aa27f95-u038cd-politica`. Fusionado en `main` (`1ac2684`), con la fecha del día.
  2. Copia idéntica de la política en la rama de la web.
  3. PR #27: la web, fusionada en `gh-pages` (`06c93cf`).
  4. El dueño cambió *Settings → Pages* y aprobó el despliegue.
  5. Se comprobó lo publicado: la página, la política byte a byte, el PDF, la redirección a https y la última *release*.
- **`gh-pages` protegida** con el ruleset del dueño (id 28538247): no se borra ni se fuerza, todo entra por un PR y exige el check «textos».
- **Cada despliegue de Pages necesita que el dueño lo apruebe** (entorno `github-pages`).
- **Con cada versión nueva de la app:**
  - se repasan la web y el manual (`docs/PUBLICAR.md`, §5);
  - la web solo se fusiona con la *release* ya publicada;
  - si cambia la política en `main`, se copia a `gh-pages` el mismo día.

## 3. Material de difusión: hecho

Todo es gratis y en español, y se hizo sin Higgsfield: su conector solo lista modelos y créditos.

| Qué | Archivo |
|---|---|
| Tres historias de Instagram y WhatsApp | `clavero-historia-1.png`, `-2.png`, `-3.png` |
| Vídeo de 14 s | `clavero-video-con-voz.mp4` |
| Resumen de 50 s | `clavero-resumen.mp4` |
| El manual en 1 min 53 s (más técnico: toques simulados, varias tomas, capítulos y barra de progreso) | `clavero-manual.mp4` |
| Cómo instalar el APK sin tienda de apps, en 1 min 07 s | `clavero-instalar.mp4` |

- Fuentes, guiones, voces y vídeos: en la rama `ccr-0aa27f95-u038cd-web`, carpeta **`proceso/promo/`**. Su `README.md` explica cómo rehacer cada vídeo: fotogramas con Playwright, música sintetizada y mezcla con ffmpeg.
- **La voz:** ElevenLabs, voz «Íñigo», con los créditos gratis del mes del dueño. Gastados el 2-12-2026: unos 4 360 de 10 000.
- **Descargar la voz:** Claude no puede descargarla (el clasificador lo bloquea; no se insiste). El dueño la descarga desde ElevenLabs y la sube a la sesión.
- **Contenido del vídeo de instalar** (decisiones del dueño, 2-12-2026):
  - Android 13 o posterior, sin hablar de Android 12.
  - La protección propia de la marca se apaga solo para instalar y se vuelve a encender al acabar.
  - En la pantalla de Play Protect, «Analizar app».
  - Los pasos son genéricos, con Honor como ejemplo: Ajustes → Seguridad y privacidad → Protección avanzada → Protección del dispositivo, que pide la huella.
  - No se inventan las rutas de Samsung, Xiaomi u OPPO.

## 4. Lo que falta

1. **La web: un apartado «Cómo instalarla»** (propuesta, pendiente de que el dueño diga «empieza»):
   - el vídeo de instalar, alojado en la propia web, gratis;
   - los mismos pasos por escrito, para quien no pueda verlo con sonido;
   - el enlace al capítulo 1 del manual.

   Sigue el proceso del proyecto:
   - superpowers: diseño, plan y tareas;
   - **Abogado al principio**, sobre los textos nuevos: «Play Protect», «Honor» y el consejo de apagar y volver a encender la protección;
   - `experto-seguridad-cripto`, sobre ese mismo consejo;
   - el trabajo, en una rama nueva desde `gh-pages`, con un PR a `gh-pages` cuando lo pida el dueño;
   - **Abogado al final**;
   - el dueño aprueba el despliegue.

   Antes de añadir el vídeo, comprobar la CSP de la web (`media-src`) y su peso.
2. **Los commits viejos de la rama `ccr-0aa27f95-u038cd`.** Son `fc20b68`, `784241e`, `ecb3b0c`, `b20ffbd` y `0d0684a`: el diseño y la tarea 1 de la web, ya sustituidos por la rama de la web y por el PR #26. No están en `main` y esta rama sigue con ellos. Lo que se haga con ellos lo decide el dueño:
   - reiniciar la rama desde `main`, que necesita *force push*;
   - o dejarla así.

   No se tocan sin su permiso.
3. **Del dueño, sin prisa** (lista completa en `CLAUDE.md`, «Pendientes, del dueño»):
   - Google Play, si quiere;
   - las marcas;
   - la copia de la clave de subida;
   - las pruebas en el móvil que quedan.

## 5. Reglas que no hay que olvidar

- **Siempre en español** con el dueño.
- **Nada de pago.**
- Los commits se firman como «Egt17baa», con la dirección `noreply`, sin `Co-Authored-By` y sin nombres de modelos en los archivos.
- Ningún dato personal del dueño.
- Nunca «segura», «auditoría de Cloudflare», «externa», «independiente» ni «auditada».
- Los PR, solo cuando los pida el dueño. Sin *force push* ni `--amend` sin su permiso.
- Los nombres de otras apps, solo donde dice `CLAUDE.md`.
