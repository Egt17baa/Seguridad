# 2.1.3: revisión final del Abogado Digital (8-12-2026)

**Encargo:** revisión final de los textos de la 2.1.3 antes de publicar (`CLAUDE.md`, punto 4), sobre la rama `ccr-ad702c64-hbv0n0` frente a `origin/main`. Skill: `despacho-digital`. Fecha de referencia del análisis: 8-12-2026. Es una revisión del propio proyecto, para el dueño; no sustituye el consejo de un abogado colegiado.

**Hechos que doy por ciertos** (los mismos de mis dictámenes anteriores): desarrollador particular, seudónimo «Egt17baa», sin ánimo de lucro; app gratuita, sin anuncios, compras ni donaciones; no recibe datos de nadie (la única conexión es la consulta k-anónima a `api.pwnedpasswords.com`, que la 2.1.3 no toca); no se publica en Francia (con ultramar), Rusia ni Bielorrusia en Google Play.

## Veredicto

**Se puede publicar.** Las dos recomendaciones de abajo (R-1 y R-2) son de coherencia y no condicionan la publicación. La condición es la que ya ponen las notas y mi O-10: que pasen en la CI los tests (`SearchFocusSourceTest` incluido) y la prueba del dueño en el móvil («Pruebas de la 2.1.3»); si alguna no sale, la línea de las notas se revisa antes de publicar.

## Lo revisado

| Texto | Ubicación | Resultado |
|---|---|---|
| Párrafo «La 2.1.3» | `README.md:93` | Verdadero. Usa la línea de O-10 (con punto y coma en lugar de dos puntos, sin efecto). R-1. |
| «Pruebas de la 2.1.3.» | `README.md:531-539` | Correctas; F-1 de la auditoría aplicado (`:537`) y F-2 aplicado en parte (`:533`). R-2. |
| Notas de GitHub y «Novedades» de Play | `docs/superpowers/handoff/2026-12-08-clavero-2.1.3-notas.md` | Verdaderas; la línea es la de O-10, al pie de la letra. «Novedades»: 76 caracteres, por debajo del límite de 500 de Play. |
| «Textos para el Abogado Digital» | `docs/superpowers/handoff/sdd-2.1.3/final-audit.md:57-62` | Completa: coincide con lo que cambia la rama. |

## Veracidad respecto al código

- **«Al abrir la bóveda, la búsqueda ya no se activa sola»:** cierto. `ui/screens/VaultList.kt` ya no tiene `FocusRequester`, `focusRequester`, `requestFocus` ni el campo `focusedOpening` (búsqueda hecha hoy en el archivo: ninguna coincidencia); el campo «Buscar» (`item(key = "search")`) es un `OutlinedTextField` sin petición de foco. `SearchFocusSourceTest` lo fija.
- **«Se activa al tocarla»:** cierto; tocar un campo de texto de Compose le da el foco. Que el teclado se abra con ese toque lo comprueba la última prueba del README (`:539`); la línea no lo promete.
- **La línea no afirma** que «ya no sale el teclado» ni la causa del fallo, que sigue siendo una hipótesis (auditoría, «Límites»). Así lo pedí en O-10 y así está.
- **«No cambia ningún formato … No añade permisos, componentes exportados, conexiones ni dependencias»:** cierto. `git diff origin/main...HEAD --stat` no toca el manifiesto, `gradle/` ni ninguna otra parte del código que no sea `VaultList.kt` (5 líneas añadidas, 17 quitadas, todas de interfaz) y `versionName` (`app/build.gradle.kts:35`). Sin cambio de formato, «la 2.1.2 abre lo que escribe la 2.1.3» también es cierto.
- **«Clavero 2.1.3» en Acerca de:** sale de `BuildConfig.VERSION_NAME` (auditoría, `SettingsScreen.kt:814`).
- **Nada publicado queda falso:** ni el README, ni la ficha, ni la política describen el foco automático de la búsqueda como función (búsqueda de «foco», «buscador listo» y «búsqueda lista/activa» hoy: solo filas de pruebas de TalkBack y teclado físico, ajenas a esto).

## Deber de información y normas aplicables

- **Política (`docs/privacidad.html`), ficha e interfaz:** sin cambios en la rama (comprobado con `git diff origin/main...HEAD --stat`); ningún texto visible de la app cambia. Como la 2.1.3 no cambia ningún flujo de datos, la política no tiene que cambiar ni su fecha moverse.
- **RGPD (Reglamento (UE) 2016/679) y LOPDGDD:** el desarrollador sigue sin ser responsable de ningún tratamiento (art. 4.7 RGPD) y el uso en el móvil sigue en la excepción doméstica (art. 2.2.c). El cambio, si acaso, reduce lo que se expone en pantalla (art. 25 como criterio). Sin obligaciones nuevas.
- **LSSI (Ley 34/2002) y consumo (TRLGDCU, Directiva (UE) 2019/770):** sin contraprestación ni datos como contraprestación; las notas describen el cambio de forma objetiva, sin publicidad ni promesas, así que no hay riesgo de práctica engañosa (arts. 5 y 7 Ley 3/1991, de Competencia Desleal, como criterio de veracidad).
- **Accesibilidad (Directiva (UE) 2019/882 y Ley 11/2023):** como en mis dictámenes anteriores, no la veo exigible a un particular sin actividad económica; aun así, el cambio no empeora la accesibilidad y la prueba de TalkBack (`README.md:538`) lo comprueba. Pendiente de verificar vigencia a fecha de hoy, sin efecto en este veredicto.
- **Reglas del proyecto:** ningún texto revisado nombra otras apps, marcas de teclados o fabricantes, modelos de IA ni datos personales del dueño (búsqueda hecha en los textos nuevos y en los mensajes de commit de la rama; solo aparece el seudónimo). Sin palabras prohibidas.

## Recomendaciones (no condicionan la publicación)

**R-1. El párrafo del README, con la misma lista que las notas.**
- **Dónde:** `README.md:93`.
- **Motivo:** el README dice «No cambia ningún formato, permiso ni dependencia»; las notas añaden componentes exportados y conexiones, y el párrafo de la 2.1.2 (`README.md:91`) también. Lo que dice es cierto; solo se gana coherencia.
- **Texto propuesto:**
  > «**La 2.1.3** cambia una cosa: al abrir la bóveda, la búsqueda ya no se activa sola: se activa al tocarla. No cambia ningún formato de Clavero: la 2.1.3 abre lo mismo que la 2.1.2, y la 2.1.2 abre lo que escribe la 2.1.3. Tampoco añade permisos, componentes exportados, conexiones ni dependencias.»
- Si se prefiere no repetir los dos puntos en la frase, vale el punto y coma del texto actual.

**R-2. La fila del manifiesto, como proponía F-2 entero.**
- **Dónde:** `README.md:533`.
- **Motivo:** la frase «el manifiesto solo cambia en `versionName` y `versionCode`» puede leerse como algo que comprueba el script, que no compara con la 2.1.2 (auditoría, F-2). Es una lista de pruebas, no un texto de cara al público, pero conviene que no atribuya al script lo que no hace.
- **Texto propuesto:** «- [ ] 2.1.3, versión y permisos: Ajustes → Acerca de dice «Clavero 2.1.3», y `bash scripts/check-manifest.sh --release` sobre el APK firmado pasa con los mismos permisos de la 2.1.2; frente a la 2.1.2, el manifiesto solo cambia en `versionName` y en el `versionCode` (lo pone la CI).»

## Para la publicación

1. Publicar con las notas tal como están en `2026-12-08-clavero-2.1.3-notas.md` (con o sin R-1 y R-2).
2. Solo después de que pasen la CI y las pruebas del móvil. Si alguna de «abrir con la huella», «abrir con la maestra», «girar», «volver de otra app» o «TalkBack» no sale, la línea no se publica tal cual y vuelve a esta revisión.
3. Ni la ficha de Play ni sus «Novedades» nombran otras apps; las notas de GitHub tampoco lo necesitan esta vez.

— el Abogado Digital, 8-12-2026
