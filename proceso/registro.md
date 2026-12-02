# Web de Clavero y manual en PDF: registro

- 1-12-2026. Diseño `docs/superpowers/specs/2026-12-01-clavero-web-design.md`, hoy `proceso/diseño.md` (enfoque A: HTML y CSS estáticos en `docs/`, PDF desde HTML con Chromium). Revisión del constructor hecha.
- 1-12-2026. Abogado al principio: «se puede seguir, con cambios» (`abogado-web-inicio.md`, hoy `proceso/abogado-inicio.md`); O-1 a O-8 y R-1 a R-9 aplicados al diseño; pregunta 1, opción (a) con sus condiciones.
- 1-12-2026. Owner decision: Clavero no está en Google Play; la web solo enlaza a GitHub.
- 1-12-2026. Owner decision: nombres de otras apps en el manual, «lo que diga el Abogado»: opción (a), solo en el capítulo 7.
- 1-12-2026. Owner decision: diseño aprobado y estilo del boceto (`boceto.html`, `boceto-escritorio-oscuro.png`).
- 1-12-2026. Owner decision: revisión final sin auditoría MASVS ni ataque (no se toca la app): `code-review`, `security-review` de la web, revisión de veracidad, el director y el Abogado final. Propio PR, sin cambiar `versionName`.
- 1-12-2026. Owner decision: se publica sin buscar anterioridades del logo y del nombre (R-5); riesgo aceptado.
- 1-12-2026. Owner decision: la web va en su propia rama, `gh-pages`, sin historia común con `main`, que es solo de la app; se trabaja en `ccr-0aa27f95-u038cd-web`. La política sigue en `main` y `gh-pages` lleva una copia idéntica. Diseño §10, plan rehecho (`proceso/plan.md`).
- 1-12-2026. Owner decision: estilo claro del boceto (`boceto/elegido-claro.png`); oscuro solo si el dispositivo lo pide (recomendación aceptada).
- 1-12-2026. Ejecución por subagentes (recomendación).
- 1-12-2026. Tarea 1 (en `main`, `ecb3b0c..0d0684a`): el apartado «Esta web» de la política de privacidad.
- 1-12-2026. Tarea 2 (`56948bd..604e53e`): comprobaciones de textos (`check-textos`, palabras prohibidas, hechos de la app leídos de `origin/main`) y su CI; dos rondas de arreglos.
- 1-12-2026. Tarea 3 (`604e53e..e20785e`): la página `docs/index.html`, sus estilos, el icono y la imagen para compartir, y `check-web` (navegador); arreglos de la revisión.
- 1-12-2026. Tarea 4 (`e20785e..07e15b6`): el manual, capítulos 1 a 8 y el capítulo 7 con los nombres de otras apps que permite el Abogado; sus comprobaciones y arreglos.
- 1-12-2026. Tarea 5 (`07e15b6..7c08df5`): el manual, capítulos 9 a 16 (con los límites del 15 iguales a los de la web) y sus comprobaciones; arreglos de la revisión.
- 1-12-2026. Tarea 6 (desde `7c08df5`): el PDF (`scripts/manual-pdf.mjs`, 54 páginas, solo DejaVu), `fuente.sha256`, `check-pdf` y `comprobarPdfAlDia` en `check-textos`; README de la rama con el mantenimiento por versión.
- Rutas antiguas de este registro y su equivalencia en esta rama: nota final de `proceso/diseño.md` §10 (CR-11).
- 2-12-2026. Revisión final (`code-review`, `security-review`, veracidad; el director, «aprobado con cambios»): ronda de arreglos de la rama de la web, puntos 1 a 14 con D1, D2, D7 a D10 (`.superpowers/sdd/plan/final-review-fixes.md`, informe `final-fixes-report.md`). La comprobación del orden (`comprobarOrden`) falla hasta el paso (a), a propósito.
