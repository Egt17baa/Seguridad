# Auditoría única de la parte P (publicación), sobre `d4591231`

## Veredicto

**Sin Críticos, Altos ni Medios.** Hay 3 Bajos y 5 Info. La puerta 3 de R29-3 se cumple. Recomiendo arreglar AP-1 y AP-2 antes de la primera firma real; ninguno impide cerrar P.

CI #194 (`d4591231`), última consulta:
- **En verde:** `build`, `jvm-check`, `nucleo`, `ensayo-firma`, `ensayo-publicar`, `dependency-metadata` y `medidas-arm64`.
- **Saltado, como debe:** `puerta`.
- **En marcha:** `reproducible`, que es de R29-1. También los emuladores y las apps de prueba.

**Método:**
- `auditoria-seguridad` y su escáner: 2 pistas en `scripts/publicar`, las dos falsas (SHA-1 de objetos de Git), y 0 en `.github`.
- `code-review` alto: 3 notas menores, todas comprobadas. Son AP-4, AP-5 y un punto ya decidido (al final de los Info).
- `security-review` no se pudo cargar: falla porque el clon no tiene `origin/HEAD`. Apliqué su criterio a mano: secretos, inyección, permisos, artefactos y confianza entre trabajos.

| ID | Severidad | Hallazgo | Dónde |
|---|---|---|---|
| AP-1 | Bajo | Una etiqueta llamada `origin/main` engaña a la puerta | `scripts/publicar/puerta.sh:29` y `:60` |
| AP-2 | Bajo | Se instala el APK de la firma de prueba sin comprobar su suma | `docs/PUBLICAR.md:81`, `README.md` (Entorno de firma, paso 4) |
| AP-3 | Bajo | El paso de la etiqueta solo vale con ordenador | `docs/PUBLICAR.md:82` |
| AP-4 | Info | La plantilla de PR describe la firma antigua | `.github/pull_request_template.md:15` |
| AP-5 | Info | El alias sí va en los argumentos de `apksigner` | `scripts/publicar/firmar.sh:8` y `:36` |
| AP-6 | Info | La imagen `ubuntu-latest` puede cambiar entre trabajos | `.github/workflows/build-apk.yml` |
| AP-7 | Info | En *Actions* queda descargable un APK con la firma real | `build-apk.yml` (`firma`), `SECURITY.md:29` |
| AP-8 | Info | `publicacion` no impide publicar a quien ya puede escribir | `README.md`, paso 3 bis |

## Hallazgos confirmados

### AP-1 (Bajo). Una etiqueta `origin/main` engaña a `puerta.sh`
- **Evidencia (ejecutada), con un remoto local y el `puerta.sh` de verdad:**

| Caso | Resultado |
|---|---|
| `v3.0.0` en un commit fuera de `main` | Rechazada (salida 1) |
| Lo mismo, más una etiqueta `origin/main` en ese commit | **Aceptada (salida 0)**, solo con el aviso `refname 'origin/main' is ambiguous` |
| `v3.0.0` buena, con una etiqueta `origin/main` en un commit viejo | Rechazada: «no está en main» |
| El primer engaño, con el arreglo de abajo | Rechazada (salida 1) |

- **Por qué:** Git busca un nombre corto antes en `refs/tags/` que en `refs/remotes/`, y el checkout trae todas las etiquetas. El *ruleset* solo cubre `v*`, así que cualquiera que pueda escribir puede crear `origin/main`.
- **Impacto:**
  - Un commit que no está en `main` llega a la aprobación con la puerta en verde y los guiones sin tocar.
  - O una versión buena queda bloqueada con un motivo falso.
- **Por qué es Bajo:** crear la etiqueta `v*` pide el rol *Admin*. Quien lo tenga puede cambiar también el `puerta.sh` de su commit, y queda la aprobación del dueño. El propio guion dice que solo para errores honrados.
- **Arreglo:** `refs/remotes/origin/main` en las dos líneas. Añadir el caso a `PuertaTest`, con la etiqueta hostil en las dos direcciones.
- CWE-706.

### AP-2 (Bajo). El paso 3 instala `Clavero-apk` sin comparar su suma
- **Evidencia (leída):** el paso 3 dice «descarga, instálalo y pruébalo» y después «apunta los dos SHA-256». En ningún sitio dice que se calcule la suma de lo descargado.
- **Escenario 1, un error:** el dueño descarga `Clavero-apk-prueba` en vez de `Clavero-apk`. Lleva la clave pública. Si mete ahí sus copias, la 3.0 publicada no se instala encima y desinstalar borra la bóveda.
- **Escenario 2, un ataque (posible, sin probar):**
  - Al lanzar desde `main`, `prueba-abort` y `prueba-campo` compilan código de terceros en la misma ejecución, y `firma` no los espera. Uno comprometido podría sustituir el artefacto.
  - Es el escenario de B-3 de la revisión de P.5, cerrado para `publicar` pero no para el dueño.
  - Con el identificador nuevo no habrá una app instalada cuya firma lo frene, y el siguiente paso es importar sus copias con la maestra.
- **Arreglo:** en el paso 3 y en el README: «Antes de instalarlo, calcula el SHA-256 del `Clavero.apk` descargado: tiene que ser el del resumen de **comprobar-firma**. El artefacto es `Clavero-apk`, no `Clavero-apk-prueba`.» En el móvil sirve el «Laboratorio de hashes» de la 2.x o `sha256sum` en Termux. Fijarlo en `PublicarTest`.
- **Opcional:** que `prueba-abort` y `prueba-campo` no corran en `main`, como los emuladores.

### AP-3 (Bajo). El paso de la etiqueta no sirve para quien publica desde el móvil
- **Evidencia (leída):** el paso 4 dice «desde tu ordenador» y empieza con `git fetch origin`, que supone un clon. No hay camino desde el móvil. El dueño creó la clave con Termux (`director-clave-nueva.md`).
- **Escenario:** sin ordenador, lo que queda a mano es la web, y GitHub crea ahí la etiqueta al publicar una *release*. Es lo que pasó con la `v2.1.3`: `v3.0.0` quedaría vacía, inmutable y gastada. `puerta` lo ve tarde.
- **Atenuante:** el apartado 3 ya avisa de no usar la web.
- **Arreglo:** escribir el camino de Termux (instalar `git`, clonar, etiquetar y empujar), o decir «si no tienes ordenador ni Termux, no sigas: la web no sirve para este paso». Si hace falta un testigo de GitHub, que sea solo de este repositorio, con caducidad corta, y se borre después.

### Info
- **AP-4.** La casilla admite secretos «mientras sigan en el repositorio» y «en el paso que empaqueta». Hoy van solo en el entorno `firma` y en el paso de `firmar.sh`, que no compila. `WorkflowHardeningTest` pararía el cambio, pero la regla escrita lo aprobaría. **Arreglo:** «solo existen en el entorno `firma`, solo los lee el paso que ejecuta `firmar.sh` y nunca un trabajo que compila».
- **AP-5.** El comentario dice que las cuatro variables van «never in the arguments», pero el alias va en `--ks-key-alias`. El alias (`clavero`) está publicado en `PUBLICAR.md`: no hay fuga, solo un comentario falso. **Arreglo:** corregir el comentario.
- **AP-6.**
  - Las ejecuciones de hoy usan `ubuntu-26.04`, y el trabajo ARM sí está fijado (`ubuntu-24.04-arm`).
  - Entre `reproducible` y `comprobar-firma` puede haber días de espera. Si la imagen cambia y su `gzip` comprime distinto, la suma de las fuentes no cuadra y `comprobar-firma` falla después de firmar.
  - Falla del lado seguro. **Arreglo, si se quiere:** `ubuntu-26.04` en los trabajos de la cadena, y la imagen junto al JDK en «Repetir el APK».
- **AP-7.**
  - `Clavero-apk` lleva la clave real y el repositorio es público: quien tenga cuenta de GitHub puede descargarlo antes de publicar. Hoy los artefactos caducan a los 90 días (visto en la API).
  - `SECURITY.md:29` habla solo de los APK de *Actions* con clave de prueba.
  - **Arreglo:** añadir «El artefacto `Clavero-apk` lleva la firma real, pero no es una versión publicada», y un `retention-days` más corto. Que no baje de 30, por la espera de aprobación.
- **AP-8 (leído, sin probar).** Quien pueda subir una rama puede pedir `contents: write` en su propio flujo y crear una *release* sobre una etiqueta que ya exista, sin pasar por `publicacion`. Sin la clave no puede firmar un APK bueno, pero puede gastar el nombre. **Arreglo:** una línea en el README: ese entorno para los errores del flujo, no a quien ya puede escribir.
- **Ya decidido, no lo reabro:** `mira_entorno` no mira los patrones ni el salto de administradores (N-6 de P.11). `code-review` lo volvió a señalar.

## Lo revisado que aguanta
- **Secretos:** solo los recibe el paso *Sign*, en un trabajo que no compila. Las líneas de los trabajos de la cadena están fijadas por test.
- **Expresiones:** ningún `${{ }}` dentro de un `run:` recibe texto de fuera; todo pasa por `env`.
- **Disparadores y caché:** no hay `pull_request_target` ni caché. `contents: write`, solo en `publicar`.
- **Entre trabajos:** el APK sin firmar, el firmado y las fuentes se comparan con sumas de `outputs`. Los artefactos se descargan fuera del checkout en toda la cadena. Los emuladores sí los bajan al checkout, pero no llevan secretos ni son parte de ella.
- **Acciones:** los cuatro SHA son los de sus etiquetas (`git ls-remote`). Ningún test lo comprueba: hay que repetirlo al actualizar.
- **Gradle 9.9.3:** la distribución y el JAR del *wrapper* coinciden con las sumas de gradle.org.
- **build-tools 37.0.0**, las que tocan la clave: descargadas otra vez; coinciden el SHA-1 de Google y el SHA-256 del repositorio. De la plataforma y el NDK solo miré el SHA-1 publicado.
- **Repetir un trabajo conserva los artefactos:** en la ejecución #139, el segundo intento de `release-apk` usó el APK del primero. «Repite ese trabajo» es viable.
- **Huellas:** la nueva es la del flujo, y la antigua queda para lo ya publicado.

**Ajustes de GitHub que sí pude leer hoy:**
- `main`: omisión vacía, PR obligatorio, solo *Merge*, y las tres comprobaciones con origen GitHub Actions.
- `v*`: crear, mover y borrar restringidos, con *Admin* en omisión.
- `apache-2.0-final` **aún no tiene *ruleset***. Ya está en la lista del dueño (`PUBLICAR.md` §5).

## Ejecutado
- `ensayo-publicar.py`: 82 casos y 63 controles, bien.
- `fuentes.sh --control`: 23 casos, bien.
- `check-cabeceras.sh`: bien.
- Los cuatro casos de AP-1, las sumas de arriba y lecturas GET de GitHub.
- Mi copia está borrada y el árbol sigue limpio.

## No comprobado
- Los entornos, sus secretos y los permisos por defecto de Actions (el proxy lo impide).
- Crear, subir y publicar contra el GitHub real (límite R24-5).
- La sustitución de un artefacto entre trabajos (AP-2) y la *release* desde otra rama (AP-8).
- Que las órdenes de Git de AP-3 funcionen en Termux.
- Una a una, las sumas de `verification-metadata.xml`.
- Gradle y los tests de Kotlin: los pasa la CI.

## Revisión experto-seguridad-cripto
- La clave no convive con código de terceros (`build-apk.yml`, `firma`), y `firmar.sh` la borra al salir. La firma es solo v2, y otro trabajo la comprueba con la huella entera.
- AP-1 es un control que se podía saltar por ambigüedad de nombres (`puerta.sh:29`).
- La última barrera contra alguien con la cuenta del dueño es su aprobación. Está escrito así y es cierto.

## Revisión Ingeniero Móvil Senior
- `check-manifest.sh --release` fija el identificador, el `versionCode` y el `versionName`, también sobre el APK firmado.
- Con el `applicationId` nuevo hay que cambiar esa lista en el mismo commit (R28); si se olvida, la CI falla.
- AP-2 pesa más en una app nueva: no hay una firma anterior que compare Android.

## Revisión Doctor Rust PhD
- `cargo-ndk`, `cargo-deny` y `cargo-audit` van con versión exacta y `--locked`, y las órdenes de `avisos.yml` son las de `nucleo`.
- `cargo-ndk` corre junto a la compilación, nunca junto a la clave.
- No he revisado `nucleo/`: no era mi zona. Sin hallazgos.

## Textos para el Abogado Digital (revisión final)
- `docs/PUBLICAR.md` §3, paso 3, y README, paso 4: la comprobación de la suma (AP-2).
- `docs/PUBLICAR.md` §3, paso 4: el camino sin ordenador (AP-3).
- `SECURITY.md`, «Claves de firma»: la frase sobre `Clavero-apk` (AP-7).
- README, paso 3 bis: el límite de `publicacion` (AP-8).

## Para `progress.md`
- **Auditoría única de P (R29-4 a), sobre `d4591231`: sin Críticos, Altos ni Medios.** 3 Bajos y 5 Info. Cumplida la puerta 3 de R29-3; la 2 espera a que `reproducible` acabe en verde en la CI #194.
- **AP-1 (Bajo):** `puerta.sh:29` y `:60` usan `origin/main`, y una etiqueta con ese nombre las engaña (reproducido). Arreglo: `refs/remotes/origin/main` y su caso en `PuertaTest`.
- **AP-2 (Bajo):** comparar la suma de `Clavero-apk` antes de instalarlo, y no confundirlo con `Clavero-apk-prueba`.
- **AP-3 (Bajo):** `PUBLICAR.md` §3, paso 4, no tiene camino desde el móvil; la web gastaría el nombre, como en la `v2.1.3`.
- **AP-4 a AP-8 (Info):** plantilla de PR, comentario de `firmar.sh`, `ubuntu-latest`, artefacto con la firma real y límite de `publicacion`.
- `security-review` no carga sin `origin/HEAD`: criterio aplicado a mano. `code-review` alto, hecho.
- Ajustes leídos por la API (23-12-2026): `main` y `v*`, como dice el README; falta el *ruleset* de `apache-2.0-final` (dueño).
- En la parte 7, esta zona se audita solo por diferencia desde `d4591231`.
