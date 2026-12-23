# 3.0, tarea P.8: el flujo entero (informe)

Encargo: `docs/superpowers/plans/2026-12-22-clavero-3.0-parte-P.md`, «Tarea P.8», con las puertas B-3 e I-3 de la revisión de P.5 y P6-4 de la de P.6. Nada se ha publicado, firmado ni empujado: ni etiquetas, ni *releases*, ni ajustes.

## Qué hay

Con una etiqueta `vX.Y.Z`: `build`, `nucleo`, `jvm-check` → `reproducible`, `ensayo-firma`, `ensayo-publicar`, `puerta` → **`firma` (primera aprobación)** → `comprobar-firma` → **`publicar` (segunda aprobación, entorno `publicacion`)** → `comprobar-publicada`.

| Pieza | Qué hace |
|---|---|
| `scripts/publicar/puerta.sh` y el trabajo `puerta` | Antes de pedir la aprobación. Siempre: el código es `GITHUB_SHA` y está en `main`. Con etiqueta: su orden (`check-tag-order.sh`), que sigue en ese commit, que es el `versionName`, que hay notas y que la *release* se puede hacer (`publicar.py --solo-mirar`). A mano desde `main` también corre |
| `ensayo-publicar` | `ensayo-publicar.py`, contra el GitHub de mentira, en todas las ejecuciones |
| `firma` | Ya no mira `main` ni la etiqueta: lo hace `puerta`, y `firma` la espera |
| `comprobar-firma` | Da el SHA-256 del APK **firmado** y repite `check-manifest.sh --release` donde no ha corrido Gradle |
| `publicar` | El único con `contents: write`. Solo con una etiqueta empujada, en el entorno `publicacion`, uno a la vez en todo el repositorio y sin cancelar el que está en marcha. Compara el APK firmado y el archivo de fuentes con las sumas de quien los comprobó, saca del archivo de fuentes `LICENSE.txt` y `NOTICE.txt`, escribe los `.sha256` y ejecuta `publicar.py` |
| `scripts/publicar/comprobar-publicada.sh` y su trabajo | Descarga los seis archivos sin testigo, repite sumas, textos y firma, y pide `gh release verify` y `verify-asset`. No puede deshacer nada: avisa |
| `bloque-notas.md` y `docs/versiones/README.md` | Lo que se añade a las notas (O-1) y cómo se escriben, con los textos listos de O-2 y R-1 |
| Todo el flujo | `timeout-minutes` en cada trabajo, salvo `prueba-campo`; artefactos solo a `$RUNNER_TEMP`; `release-apk` y la acción que publicaba, fuera |

**Por qué no se repite lo de la 2.1.3:** ningún otro trabajo ni guion puede escribir una *release* (`publishers()` en `WorkflowHardeningTest`), y `publicar.py` publica con la última petición, después de releer los seis archivos. Una etiqueta que ya tiene *release* se para en `puerta`, antes de firmar.

## Cambios sobre el plan

1. `comprobar-publicada.sh` es un guion aparte. El plan ponía esos pasos en el YAML; así se prueban sin GitHub.
2. `PuertaTest.kt`, nuevo: ejecuta los dos guiones sobre repositorios y un servidor inventados.
3. `puerta` avisa, sin parar, si `main` cambió `.github/workflows` después de la etiqueta.
4. `comprobar-publicada` pide además `attestations: read`.
5. `prueba-campo` sigue sin límite de tiempo: es del 0 bis, y P no lo toca.
6. La lista de nombres de otras apps de `ImportTextsTest` se comparte con `NotasDeVersionTest`.
7. El título «Sumas SHA-256 de los archivos» no estaba en O-1.

## Pruebas

- **Lo primero, la unión `9ccdb187`:** `app.seguridad.tools.*`, 679 en verde. Los tres conflictos estaban bien resueltos.
- **Rojo antes:** con los tests nuevos y el código de antes, 18 fallos de 46 en `WorkflowHardeningTest`, `PuertaTest`, `NotasDeVersionTest` y `AppNameTest`. Con el código, 0.
- **La cadena, en local:** los pasos de juntar y publicar, sacados del YAML, y `comprobar-publicada.sh`, con un APK de verdad firmado con la clave de prueba y el GitHub de mentira. Acaba bien con la huella de esa clave y mal con la de producción. `gh` era de mentira. Esa pasada fue antes de P6-4; después, el paso de juntar lo ejecuta `onlyWhatWasCheckedIsPublished`, con un `.tar.gz` de verdad.
- **`ensayo-publicar.py`:** 80 casos y 53 controles.
- **Suite entera,** con la ronda de P.5 y P.6 ya puesta: `jvm-check`, 3 065 tests, y `:app`, 3 202, sin fallos ni saltados, con `assembleDebug`, `lintDebug`, las cuatro comprobaciones y `check-manifest.sh` sobre el APK de depuración (23-12-2026, sobre `3142d896`).

## La ronda de la revisión (`tarea-P.8-revision.md`) y del director (R24)

| Hallazgo | Arreglo |
|---|---|
| P8-1, R24-3 | `firma` y `publicar` repiten `puerta.sh` en cuanto se aprueban, con toda la historia. Un solo grupo de `concurrency`. `PuertaTest`: `v3.0.0` con `v3.0.1` ya creada, rechazada |
| P8-2, R24-2 | `publicar` lleva el entorno `publicacion`. `puerta.sh --resumen` dice en la página del botón qué hace cada aprobación; el README, también (paso 3 bis) |
| P8-3 | `comprobar-publicada` corre aunque `publicar` falle, y distingue «no está publicada», «está y no cuadra» y «no se sabe». El mensaje de la segunda vez dice que se mire antes si está bien |
| P8-4 | `publicar.py --ya-publicada`, con testigo de lectura: exactamente los seis, inmutable, no borrador y con su etiqueta en `GITHUB_SHA` |
| P8-5 | `comprobar-firma` repite `fuentes.sh` y exige la misma suma |
| P8-6, P8-7 | README: los nombres del flujo viejo, el paso 7, la lista y la tabla de trabajos |
| Info y RO-2 | `PuertaTest`: notas que son un enlace, versión leída del commit y solo HTTPS. `FirmarTest`: `GITHUB_PATH`. `ComprobarFirmaTest`: los demás campos del final del ZIP. `ReproducirTest`: el `--control` que falla |
| README, paso 5 | La frase del `.jks` guardado en dos sitios |
| RO-1, R24-4 | No se hace ahora: puerta del PR final, en «Pendientes para la parte 7» |
| R24-5 | Las dos lecturas y el límite con nombre, en P.11 |

- **Rojo antes:** con los tests nuevos y el código de P.8, 6 fallos de 46 en las cinco clases que cambian (`PuertaTest`, 4; `WorkflowHardeningTest`, 2), y el caso `ya_publicada` del ensayo. Los de `FirmarTest`, `ReproducirTest` y `ComprobarFirmaTest` ya pasaban: solo añaden el control que faltaba.
- **`app.seguridad.tools.*`:** 702 en verde, 0 fallos (23-12-2026).
- **`ensayo-publicar.py`:** 81 casos y 57 controles.
- **Suite entera:** se pasa con P.10 encima, y su cifra está en `tarea-P.10-informe.md`.
- **Coste conocido de P8-5:** si `comprobar-firma` y `reproducible` caen en imágenes del corredor con otra versión de `gzip` o de Git, las sumas no coinciden y el trabajo falla sin publicar nada. Se repite la ejecución entera.
- **No comprobado:** cómo trata GitHub la cola de `concurrency` mientras un trabajo espera su aprobación. Por eso el README pide cancelar la ejecución de la versión anterior.

## Sin contrastar

- `gh release verify` y `verify-asset` contra una *release* de verdad: si basta con los permisos de lectura del trabajo y cuánto tarda la atestación en estar. Se reintenta 6 veces, cada 10 s. En esta sesión el proxy no deja probarlo.
- Todo lo que P.7 dejó por ver en la API real (DP-9): lo dirá la primera *release*.
- El flujo en la CI: ni `puerta` ni lo que va detrás ha corrido en GitHub. En una rama se saltan.

## Límites

- Entre la última pasada de `puerta.sh` y la petición que publica quedan unos segundos en los que podría aparecer otra versión (R24-3).
- `publicar`, `comprobar-publicada` y la aprobación de `publicacion` corren de verdad por primera vez con `v3.0.0` (R24-5).
- El test del flujo es una alarma para un cambio en revisión, no una barrera: quien cambia el YAML en su rama cambia también el test (C-3).

## Para el dueño (ajustes de GitHub, en P.10 y P.11)

- Entorno `firma`: él como revisor, solo `main` y `v*`, sin salto de administradores.
- *Releases* inmutables, activadas. *Workflow permissions* en lectura. El *ruleset* de `v*`.
- **Entorno `publicacion`, antes de la primera etiqueta:** crearlo a mano, con él como revisor, solo `v*`, sin salto de administradores y sin secretos. Si no existe, se crea solo y sin protección, y publicaría sin preguntar.
- Al publicar hay dos aprobaciones: `firma` firma, y `publicacion` publica sin vuelta atrás.

## Lo que deja

- **P.10:** las menciones a `release-apk` en el README, `PUBLICAR.md` y `CLAUDE.md`.
- **P.11:** `ensayo-publicar.py` aún no acepta archivos reales.

## Revisión experto-seguridad-cripto

- **Integridad:** cada archivo que se publica se compara con la suma que dio el trabajo que lo comprobó, exigida de 64 cifras y una sola línea. `LICENSE.txt` y `NOTICE.txt` salen del `.tar.gz` ya comparado (P6-4). `onlyWhatWasCheckedIsPublished` cambia cada archivo entre medias y exige que falle.
- **Mínimo privilegio:** la clave solo en `firma`, `contents: write` solo en `publicar`, y ninguno de los dos compila. El entorno de `publicar` no tiene secretos. El testigo va por el entorno, solo en su paso.
- **Descargas públicas sin testigo:** `comprobar-publicada.sh` lo quita del entorno de `curl`.
- **Falla cerrado:** cualquier fallo anterior a publicar se puede repetir. Después solo cabe avisar y sacar otra versión.
- Ninguna primitiva, formato, permiso de la app ni host nuevo.

## Revisión Ingeniero Móvil Senior

- El APK publicado es el que `comprobar-firma` miró: solo v2, un firmante, alineado a 16 KB, con el manifiesto de release y la huella de siempre. Se puede instalar encima de lo publicado.
- La etiqueta tiene que ser el `versionName`. Los nombres de los archivos siguen siendo `Clavero-vX.Y.Z.apk` y su `.sha256` (`AppNameTest`).
- No cambia el código de la app.

## Revisión Doctor Rust PhD

- `nucleo/` no cambia. `cargo-ndk`, la versión de Rust y las comprobaciones de la `.so` son las de P.6. No se ha ejecutado Miri: no hay `unsafe` nuevo.

## Textos para el Abogado Digital (revisión final)

- `scripts/publicar/bloque-notas.md`: O-1 literal, y el título nuevo «Sumas SHA-256 de los archivos».
- La ronda: el resumen de `puerta.sh --resumen`, los pasos 3, 3 bis, 5 y 7 del README y los avisos de `comprobar-publicada.sh` y `publicar.py --ya-publicada`.
- `docs/versiones/README.md`: entero; los textos de O-2 y R-1 son literales.
- Los avisos de `puerta.sh` y `comprobar-publicada.sh`, que se ven en la CI pública.
- Los cambios del README y las dos preguntas sobre la GPL-3.0 (fuente de las dependencias e información de instalación) están en `tarea-P.6-informe.md`.
