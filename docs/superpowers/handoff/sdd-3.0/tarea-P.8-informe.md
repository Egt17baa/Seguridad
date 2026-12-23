# 3.0, tarea P.8: el flujo entero (informe)

Encargo: `docs/superpowers/plans/2026-12-22-clavero-3.0-parte-P.md`, «Tarea P.8», con las puertas B-3 e I-3 de la revisión de P.5 y P6-4 de la de P.6. Nada se ha publicado, firmado ni empujado: ni etiquetas, ni *releases*, ni ajustes.

## Qué hay

Con una etiqueta `vX.Y.Z`: `build`, `nucleo`, `jvm-check` → `reproducible`, `ensayo-firma`, `ensayo-publicar`, `puerta` → **`firma` (la aprobación del dueño)** → `comprobar-firma` → `publicar` → `comprobar-publicada`.

| Pieza | Qué hace |
|---|---|
| `scripts/publicar/puerta.sh` y el trabajo `puerta` | Antes de pedir la aprobación. Siempre: el código es `GITHUB_SHA` y está en `main`. Con etiqueta: su orden (`check-tag-order.sh`), que sigue en ese commit, que es el `versionName`, que hay notas y que la *release* se puede hacer (`publicar.py --solo-mirar`). A mano desde `main` también corre |
| `ensayo-publicar` | `ensayo-publicar.py`, contra el GitHub de mentira, en todas las ejecuciones |
| `firma` | Ya no mira `main` ni la etiqueta: lo hace `puerta`, y `firma` la espera |
| `comprobar-firma` | Da el SHA-256 del APK **firmado** y repite `check-manifest.sh --release` donde no ha corrido Gradle |
| `publicar` | El único con `contents: write`. Solo con una etiqueta empujada, uno a la vez por etiqueta y sin cancelar el que está en marcha. Compara el APK firmado y el archivo de fuentes con las sumas de quien los comprobó, saca del archivo de fuentes `LICENSE.txt` y `NOTICE.txt`, escribe los `.sha256` y ejecuta `publicar.py` |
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

## Sin contrastar

- `gh release verify` y `verify-asset` contra una *release* de verdad: si basta con los permisos de lectura del trabajo y cuánto tarda la atestación en estar. Se reintenta 6 veces, cada 10 s. En esta sesión el proxy no deja probarlo.
- Todo lo que P.7 dejó por ver en la API real (DP-9): lo dirá la primera *release*.
- El flujo en la CI: ni `puerta` ni lo que va detrás ha corrido en GitHub. En una rama se saltan.

## Límites

- Si `publicar.py` falla **después** de publicar, `comprobar-publicada` se salta. Hay que mirar la *release* a mano (P.10, «Si algo falla»).
- El test del flujo es una alarma para un cambio en revisión, no una barrera: quien cambia el YAML en su rama cambia también el test (C-3).

## Para el dueño (ajustes de GitHub, en P.10 y P.11)

- Entorno `firma`: él como revisor, solo `main` y `v*`, sin salto de administradores.
- *Releases* inmutables, activadas. *Workflow permissions* en lectura. El *ruleset* de `v*`.
- Aprobar `firma` con una etiqueta es aprobar también la publicación: no hay otra pregunta después.

## Lo que deja

- **P.10:** las menciones a `release-apk` en el README, `PUBLICAR.md` y `CLAUDE.md`.
- **P.11:** `ensayo-publicar.py` aún no acepta archivos reales.

## Revisión experto-seguridad-cripto

- **Integridad:** cada archivo que se publica se compara con la suma que dio el trabajo que lo comprobó, exigida de 64 cifras y una sola línea. `LICENSE.txt` y `NOTICE.txt` salen del `.tar.gz` ya comparado (P6-4). `onlyWhatWasCheckedIsPublished` cambia cada archivo entre medias y exige que falle.
- **Mínimo privilegio:** la clave solo en `firma`, `contents: write` solo en `publicar`, y ninguno de los dos compila. `publicar` no tiene entorno ni secretos. El testigo va por el entorno, solo en su paso.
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
- `docs/versiones/README.md`: entero; los textos de O-2 y R-1 son literales.
- Los avisos de `puerta.sh` y `comprobar-publicada.sh`, que se ven en la CI pública.
- Los cambios del README y las dos preguntas sobre la GPL-3.0 (fuente de las dependencias e información de instalación) están en `tarea-P.6-informe.md`.
