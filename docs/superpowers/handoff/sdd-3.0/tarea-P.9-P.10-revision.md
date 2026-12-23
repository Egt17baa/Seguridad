# Revisión de la ronda de P.8, P.9, P.10 y la huella

Rango revisado: `5b6b2680..9a957901`. `24bd75a0` va después y solo cambia una cifra del informe de P.10. El autor tiene en el árbol cambios sin commit (`build-apk.yml`, `README.md` y tres tests): **no los he revisado**.

## Veredicto

| Parte | Veredicto |
|---|---|
| Ronda de P.8 (P8-1 a P8-7, RO-2, R24) | **Todo cerrado menos P8-2, cerrado solo en los documentos.** El flujo puede negarse a publicar y hoy no lo hace (H-1). |
| Huella nueva | **Aprobada en el código.** Falta `CLAUDE.md` (H-2). |
| P.9, excepción de GHSA-cggx-vw4r-j93f | **Confirmada.** Solo está en la compilación, no llega al APK y no afecta a lo que se firma. |
| P.10 | **Aprobada con cambios menores.** Siguiendo los pasos en orden no se pierden datos. |

No hay Críticos ni Altos. Hay 1 Medio, 5 Bajos y 6 Info.

R24-1 pide además la ejecución a mano en la rama. Es la #191 (`24bd75a0`) y al terminar esta revisión **seguía en curso**. En la última consulta, ningún trabajo había fallado. En verde: `build`, `nucleo`, `jvm-check`, `reproducible`, `ensayo-firma`, `ensayo-publicar`, `dependency-metadata`, `emulador-16k` y `medidas-arm64`. Saltados, como deben: `puerta`, `firma`, `comprobar-firma`, `publicar` y `comprobar-publicada`. En curso: `emulador-subida`, `prueba-abort` y `prueba-campo`.

## Respuesta: ¿puede el flujo negarse a publicar si `publicacion` no existe?

**Sí.**
- **Qué hace GitHub:** su documentación confirma que nombrar un entorno que no existe lo crea, sin reglas.
- **Cómo mirarlo:** `GET /repos/{o}/{r}/environments/{nombre}` devuelve `protection_rules`, con `type: required_reviewers` y sus `reviewers`, y `deployment_branch_policy`. Basta poder leer el repositorio, y el permiso fino es `Actions: read`. Hoy ningún guion lo consulta.
- **Prueba:** un guion de unas diez líneas contra un servidor local rechaza el entorno que no existe (404), el recién creado sin reglas y el que no tiene revisor. Solo pasa el bueno.

## Hallazgos

### H-1 (Medio). `publicar` no comprueba que su entorno pida aprobación
- **Dónde:** `.github/workflows/build-apk.yml:473`, `scripts/publicar/puerta.sh`. Solo lo dicen `docs/PUBLICAR.md:126` y `README.md:340`.
- **Escenario:** el dueño olvida el entorno, escribe mal el nombre o lo borra. Aprueba `firma`, que según el resumen «no publica nada», y la versión sale sola, inmutable y con la etiqueta gastada.
- **Arreglo:** en `puerta.sh`, leer `firma` y `publicacion`, y salir con 1 si:
  - no se pueden leer;
  - no tienen `required_reviewers` con alguien dentro;
  - `deployment_branch_policy.custom_branch_policies` no es `true`.
- **Dos detalles:**
  - Hacerlo **antes** de la salida de `refs/heads/main` (línea 31). Así se estrena en la ejecución a mano del paso 8 de P.11 y no el día de la etiqueta.
  - Dar `actions: read` a `puerta`, `firma` y `publicar`, y fijarlo en `WorkflowHardeningTest`.
- **Descarto** una variable propia del entorno: demuestra que alguien lo creó, no que pida aprobación.
- **Límite:** no protege de quien ya pueda cambiar los ajustes con la cuenta del dueño.

### H-2 (Bajo). `CLAUDE.md` conserva la huella y la regla antiguas
- `CLAUDE.md:180`: «La huella del certificado de subida se comprueba siempre (`746398ea…9df9e`)». Ya es falso.
- `CLAUDE.md:97`: C-3 dice que los `SEGURIDAD_*` «no se borran». Contradice R27-2 y el punto 5 de los pendientes del mismo archivo.
- El informe de la huella deja la nueva al coordinador, al unir la parte. R27-3 incluye `CLAUDE.md`, y todo agente lo lee como instrucción.
- **Arreglo:** corregir las dos líneas al unir. La línea 60 habla de la 1.3.1 y está bien. Ningún test lo vigila.

### H-3 (Bajo). La mudanza no avisa de que todas las copias se proponen con el mismo nombre
- `README.md:32`. La 2.1.2 propone `seguridad-boveda-AAAAMMDD.sgbak` para cualquier bóveda (`Backup.kt:98` de `v2.1.2`). Con dos bóvedas el mismo día es fácil confundir las copias o guardar una encima de otra.
- El orden evita la pérdida, porque la antigua sigue instalada hasta el paso 6, pero solo si en el paso 5 se miran **todas** las bóvedas.
- **Arreglo:**
  - paso 2: «Guarda cada copia con un nombre distinto: la app propone el mismo para todas.»;
  - paso 5: «Mira en la 3.0, **en cada bóveda**, que está todo…».

### H-4 (Bajo). El test de la mudanza no ve que falte un paso
- `PublicarTest.movingToThe30KeepsTheOldAppUntilTheEnd` sigue en verde si se quita entero el paso 1 o si el paso 5 pasa a ser «Sigue». El paso 5 es el que protege los datos.
- **Arreglo:** fijar los seis pasos literales y en orden.

### H-5 (Bajo). El paso 1 de la mudanza no vale para la 1.1.0 o anterior
- `README.md:31` dice «actualízalo antes a la 2.1.2». Hasta la 1.1.0 la app tenía otro identificador, así que la 2.1.2 se instala al lado y vacía. Quien crea que ha actualizado puede borrar la antigua.
- **Arreglo:** añadir «Si es la 1.1.0 o anterior, sigue antes [estos pasos]», con enlace a «Desde la 1.1.0 o anterior» de PUBLICAR §2.
- Desde la 1.1.1 el paso es correcto: he descargado la 1.1.1, la 1.2.0 y la 1.2.2, y llevan el mismo identificador y la misma clave que la 2.1.2.

### H-6 (Bajo). El plan de P.11 y PUBLICAR §9 no recogen la clave nueva ni el emulador de la mudanza
- Plan de la parte P, línea 515: «La actualización con la clave de subida en un móvil real» ya no es posible (R27, R28). Es la mudanza con las dos apps (caso D).
- Línea 511: los secretos ya no son «la clave de siempre».
- `docs/PUBLICAR.md:212` pide **emulador** y **emulador-16k** antes del PR final y no nombra `emulador-subida` ni el caso D que lo sustituye.

### Info
- **I-1.** `SECURITY.md:25` y `README.md:320` dan la huella antigua «de la 1.3.0 a la 2.1.2». También la llevan la 1.1.1, la 1.2.0 y la 1.2.2, y sus APK siguen en *Releases*. Mejor «de la 1.1.1 a la 2.1.2», después de mirar la 1.2.1, que no he descargado.
- **I-2.** `docs/PUBLICAR.md:17` dice que `apksigner` escribe `Signer #1 certificate…`. El fijado, 37.0.0, escribe `V2 Signer: certificate SHA-256 digest: …`.
- **I-3.** La huella de las órdenes `--huella` del README y de PUBLICAR §6 puede cambiarse por una inventada sin que falle ninguno de los tests que he pasado. Se cierra exigiendo que toda cifra de 64 hex tras `--huella` sea `UPLOAD_CERT_SHA256`.
- **I-4.** OSV no ve lo que trae Gradle por dentro. La distribución 9.9.3 lleva `bcprov` y `bcpg` 1.86, que ya tienen este arreglo. Conviene escribirlo como límite.
- **I-5.** Si el dueño cancela la ejecución justo después de la última petición, `comprobar-publicada` no corre, por `!cancelled()` (`build-apk.yml:534`). Una línea en PUBLICAR §4: mira *Releases*.
- **I-6.** El origen de `avisos-osv.py` es un identificador de 64 cifras, y un commit de GitHub tiene 40. Puede ser un repositorio SHA-256, pero no lo he podido comprobar. Mejor decir qué es.

## Cierre de la ronda de P.8

| Punto | Estado | Evidencia |
|---|---|---|
| P8-1, aprobación tardía | **Cerrado** | `firma` y `publicar` repiten `puerta.sh` con la historia completa. Con `v3.0.1` en marcha, `v3.0.0` se rechaza («no es mayor que v3.0.1»). Quitar ese paso de `firma` pone rojo el test. Un solo grupo de concurrencia. |
| P8-2, entorno propio | **Parcial** | Entorno, resumen y README, bien. Falta H-1. |
| P8-3, avisos de `comprobar-publicada` | **Cerrado** | Corre también si `publicar` falla. Distingue «no está», «está y no cuadra» y «no se sabe». |
| P8-4, los seis archivos exactos | **Cerrado** | `--ya-publicada` rechaza un séptimo archivo, uno que falte, una *release* no inmutable y una etiqueta en otro commit. |
| P8-5, el archivo de fuentes | **Cerrado** | `comprobar-firma` lo rehace sin compilar nada. En una copia sin historia, como la suya, sale la misma suma que en una completa. |
| P8-6 y P8-7 | **Cerrados** | README. |
| RO-2 | **Cerrado** en lo repetido | Notas como enlace, versión tomada del commit y solo HTTPS: cada una tiene su caso, y al quitarla el test falla. No he repetido una a una las de `GITHUB_PATH` y EOCD. |

Que una etiqueta más nueva bloquee a la anterior aunque no llegue a publicarse es correcto: falla del lado seguro.

## La huella
- **APK real de la 2.1.2** (descargado; suma `3ab35808…3dd4c`): rechazado, «la huella es 746398ea…, y se esperaba 45621da9…».
- **APK con la clave de prueba y con una de usar y tirar:** rechazados, salida 1. El segundo pasa solo con su propia huella.
- **Todas las escrituras** (mayúsculas, minúsculas, con dos puntos y abreviadas), fuera del registro histórico: la antigua solo está en `apk-2.1.2.sh`, `PublicarTest`, los textos que la llaman antigua y `CLAUDE.md` (H-2).
- **Alteraciones que ponen rojo algún test:** la antigua en la CI, la antigua u otra en `bloque-notas.md`, las dos cruzadas en `SECURITY.md` y la nueva en `apk-2.1.2.sh`.

## P.9: la excepción, confirmada
- **No llega al APK.** `sdkDependencies.txt` de una compilación de *release* del 22-12 da `bcprov` 1.87. Ninguno de los otros seis módulos con excepción está ahí.
- **Quién usa Bouncy Castle entre los `.jar` de la caché de Gradle:**
  - `KeystoreHelper` de AGP: solo crea una clave y firma su propio certificado; no verifica nada;
  - dos tareas PGP del plugin de Kotlin, que no se usan;
  - una clase de detección de OkHttp.
- **No toca la firma:** `apksigner` 37.0.0 no la contiene y corre en un trabajo sin Gradle. El fallo es de *verificación* RSA PKCS#1.
- **Es estrecha:** aviso, módulo y versión exactos.
- **Caduca:**
  - el día después de la caducidad, el guion sale con 1;
  - con una caducidad a más de 180 días, 1;
  - sin red, 2;
  - contra OSV de verdad, hoy: 411 módulos, 4 acciones, 9 avisos, todos aceptados, salida 0.
- **Límite:** la excepción no sabe *dónde* se usa la versión. Si alguien bajara la app a 1.80.2, OSV seguiría en verde y los tests que he pasado también. Lo pararía `jvm-check`, que comparte el catálogo y no tiene la suma de 1.80.2; lo deduzco de los archivos, no lo he ejecutado. Basta una línea en el comentario de `config/avisos-aceptados.txt`.

## P.10: pasos contrastados
- Las sumas del paso 3 tienen que volver a salir con la etiqueta: dos firmas del mismo APK con una clave RSA de 4096 bits dan el mismo archivo.
- `keytool … | grep SHA256` da la huella.
- Los botones de la mudanza existen con ese nombre en la 2.1.2.
- Los mensajes de la tabla del §4 que he buscado son los de `publicar.py`.
- El orden de borrado de los secretos es el de R27-2.
- «La 3.0 se instala como una app aparte» **aún no es cierto en el código**: `applicationId` sigue siendo `io.github.egt17baa.seguridad` (`app/build.gradle.kts:29`). Es lo previsto en R28, pero el texto no puede salir antes de ese cambio.

## Lo ejecutado
- 66 tests de ocho clases, sin Gradle: bien.
- `ensayo-publicar.py`: 81 casos y 57 controles, bien.
- `test_avisos_osv.py`: 69, bien.
- 18 alteraciones de los guiones y los textos.

## Lo no comprobado
- Los ajustes reales de los entornos: el proxy lo impide.
- Que la API de entornos responda al `GITHUB_TOKEN` de una ejecución real: se vería en la ejecución a mano desde `main`.
- Cómo trata GitHub el grupo de concurrencia mientras un trabajo espera la aprobación. La documentación consultada no lo dice. El README lo avisa sin afirmarlo.
- La mudanza en un móvil o en un emulador (caso D).
- La suite con Gradle: había otro en marcha.
- No he tocado el árbol, los ajustes ni la CI. Mi copia y sus claves de usar y tirar están borradas.

## Revisión experto-seguridad-cripto
- La huella se compara entera y falla cerrado: una constante olvidada impide publicar, nunca deja pasar.
- La clave sigue solo en el paso que firma. El `puerta.sh` añadido corre antes y sin secretos (`build-apk.yml`, trabajo `firma`).
- CVE-2026-12860 no es alcanzable en esta cadena.
- Queda H-1: un control sin vuelta atrás que depende de un ajuste que nadie comprueba.

## Revisión Ingeniero Móvil Senior
- La mudanza al lado no destruye nada hasta el paso 6. Mejoran H-3 y H-5.
- La firma sigue siendo solo v2.
- La copia y la importación entre las dos apps están sin probar: puerta de la parte 3 (caso D).

## Revisión Doctor Rust PhD
El rango no toca `nucleo/` ni el puente. `avisos.yml` conserva las órdenes de `cargo deny` y `cargo audit`, y `WorkflowHardeningTest` las compara con las de `nucleo`. Sin hallazgos.

## Textos para el Abogado Digital (revisión final)
- README, mudanza: los añadidos de H-3 y H-5, y los tres que ya señala el autor (ajustes y cámara, cómo distinguir las dos apps, otra carpeta).
- `SECURITY.md`, «Claves de firma»: el alcance de la huella antigua (I-1).
- `config/avisos-aceptados.txt`: los motivos.
- Siguen pendientes la web y el manual con la huella antigua, y el porqué del cambio (O-3), que espera al borrado de los secretos.

## Para `progress.md`
- P.8: ronda revisada. P8-1, P8-3 a P8-7 y RO-2 cerrados; P8-2 parcial. **H-1 (Medio), antes de cerrar la parte P:** `puerta.sh` lee los entornos `firma` y `publicacion` por la API y se niega si no existen o no piden aprobación. También en la ejecución desde `main`.
- P.9: aprobada. Excepción de GHSA-cggx-vw4r-j93f confirmada, solo compilación, hasta el 21-6-2027.
- P.10: aprobada con H-3 a H-6 (Bajos).
- Huella: aprobada en el código. Al unir, el coordinador corrige `CLAUDE.md:97` y `:180` (H-2).
- R24-1: falta que la CI #191 acabe en verde.
- El texto de la mudanza no se publica antes del cambio de `applicationId` (R28).
- Los cambios sin commit del autor no están en esta revisión.
