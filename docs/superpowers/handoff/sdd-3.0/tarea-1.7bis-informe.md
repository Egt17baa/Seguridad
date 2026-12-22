# Clavero 3.0, parte 1, tarea 1.7 bis: el paso a GPL-3.0-only, commit L-1 (informe del implementador)

Fecha: 19-12-2026. Rama `ccr-ad702c64-hbv0n0`. Padre de L-1 (**P**): `542cb62c45484e268e287f75f15f854c5c70abfb` («3.0, parte 1: los menores n-1 y n-2 del repaso de la ronda de la 1.7»), que ya está en `origin` (comprobado con `git fetch`: `origin/ccr-ad702c64-hbv0n0` = `542cb62`). L-1 queda **en local, sin subir**, hasta que el director lo lea y el dueño suba la etiqueta (RB-3, RB-4).

Manda el brief del director `director-1.7bis-brief.md` (§2, RB-1 a RB-10), con el dictamen `abogado-3.0-gplv3.md`, su adenda `abogado-3.0-gplv3-adenda.md`, la parte B de `director-1.7-y-plan.md` y las decisiones del dueño del 19-12-2026 (final de `progress.md`). Modelo, leído sin tocar: EgtKorin en `093ad8b` (`LICENSE`, `LICENSES/`, `NOTICE`, `core/deny.toml`).

Solo L-1. L-2 (las cabeceras y `scripts/check-cabeceras.sh`) no está hecho.

## 1. Qué hace

| Archivo | Cambio | Evidencia |
|---|---|---|
| `LICENSE` | El texto literal de la GPL-3.0 | 35 149 bytes, SHA-256 `3972dc97…6986`, igual que el de EgtKorin y que `/usr/share/common-licenses/GPL-3` |
| `LICENSES/Apache-2.0.txt` | Nuevo, el texto canónico de EgtKorin (RB-8) | SHA-256 `cfc7749b…3d30`. El *asset* `apache-2.0.txt` no cambia (`58d1e17f…d8bd`) |
| `app/src/main/assets/licenses/gpl-3.0.txt` | Nuevo, idéntico a `LICENSE` | Mismos bytes |
| `app/src/main/assets/licenses/notice.txt` | Nuevo, idéntico a `NOTICE` | Mismos bytes |
| `NOTICE` | Líneas 1 a 4 sustituidas por la cabecera, la frase de lo anterior y el bloque de la §7 de §2.2. Desde «It includes third-party components…» no cambia nada | `NOTICE:1-43` |
| `nucleo/Cargo.toml:5` | `license = "GPL-3.0-only"` | — |
| `nucleo/deny.toml` | Comentario de cabecera «permissive by default (dictamen GPLv3, O-8)» (`:2`); excepción por nombre (`:25-28`) | `allow` no cambia |
| `scripts/nucleo/licencias-crates.sh:12-13` | Solo el comentario (RP-19) | La línea de la elección (`:31`) no cambia |
| `app/build.gradle.kts:145-147` | Solo el comentario | `config/allowed-licenses.json` no cambia |
| `ui/screens/LicensesScreen.kt` | Texto de arriba, «Código fuente», tarjeta del aviso legal, entrada «Clavero» la primera, lectura con tope | `:33`, `:58-83`, `:98-115` |
| `ui/screens/SettingsScreen.kt:830` | El texto de §2.3 | — |
| `README.md` | Líneas 7, 9, 11 y 13; «Licencias» (`:196`, `:198`, `:203`); `:208`; `:215`; `:218` | §2.5 |
| `CLAUDE.md:224-225` | La regla de licencias (O-8) y la de traer archivos de EgtKorin (P-4) | §2.4 |
| `.github/pull_request_template.md:10` | La línea de §2.5 | — |
| `.maestro/p20-version-y-licencias.yaml` | El texto nuevo de arriba, el aviso legal y la GPL de «Clavero» | `:34-70` |
| `scripts/check-etiqueta-licencia.sh` y `.github/workflows/build-apk.yml:314-320` | Nuevo script y su paso, el último del trabajo obligatorio `jvm-check` (RB-3) | — |
| `NucleoFuenteTest.kt:59-71` | Solo el KDoc de `blake3SinHexadecimalDeBlake3` (RP-20) | — |
| `docs/superpowers/specs/2026-12-08-clavero-3.0-nucleo-rust-design.md:417` | Nota de corrección fechada en O-2 de la §17 | El resto no se reescribe |
| Tests | `LicenciaGplTest` (nuevo), `LicenseTextTest` (nuevo), `FinalLegalReviewTest`, `ClaudeMdTest` | §3 |

No se tocan `docs/privacidad.html`, `docs/ficha-google-play.md`, `docs/PUBLICAR.md`, nada de `gh-pages`, ninguna cabecera de archivo (L-2), `Cargo.lock` ni `config/allowed-licenses.json`. Las dos líneas de `CLAUDE.md` que escribe el controlador («Estado actual» y Google Play en el punto 5) no están.

### 1.1 `NOTICE`

- **Fecha:** `2026-12-19`, el día de L-1, en el formato de EgtKorin (RB-2). No se cambia el día del PR (O-4 de `abogado-parte-1-textos.md`, 22-12-2026).
- **Hash:** `542cb62c45484e268e287f75f15f854c5c70abfb`, que es `git rev-parse HEAD^` en L-1 y está en `origin`. Si el controlador sube algo antes que L-1, hay que rebasar L-1 y cambiar este hash (y el de `notice.txt`) por la nueva punta.
- **Versiones (O-10 de la adenda), comprobadas en las *releases*** (`gh api repos/Egt17baa/Seguridad/releases --paginate`): de `v1.0.2` a `v1.2.2` se publicaron como «Seguridad» (títulos «Seguridad 1.0.2», «Seguridad 1.1.0» y «Seguridad 1.1.1»; APK `Seguridad-v1.1.1.apk` a `Seguridad-v1.2.2.apk`; `v1.0.2` y `v1.1.0` solo con su `SHA256SUMS`). De `v1.3.0` a `v2.1.3`, como «Clavero» (APK `Clavero-v1.3.0.apk` en adelante; los títulos de `v2.0.0` a `v2.1.3` dicen «Clavero»; `v2.1.3` existe sin archivos). No hay `v1.0.0` ni `v1.0.1`. La frase queda «Seguridad 1.0.2 to 1.2.2 and Clavero 1.3.0 to 2.1.3», como en el brief.
- **Ajuste de forma:** con el hash real, la línea «including commit [hash] (tag apache-2.0-final) and the releases» pasaba de 80 columnas; se ha vuelto a partir el párrafo (el hash solo en su línea, como en EgtKorin) sin cambiar ninguna palabra. El test y el script comparan con los espacios normalizados.
- **El bloque de la §7, contra EgtKorin (R-1 de la adenda).** Orden:
  ```
  sed -n '/^Additional terms (GNU GPL version 3, section 7)$/,/its logos\.$/p' egtkorin-rama/NOTICE | sed 's/EgtKorin/Clavero/g' > s7-egtkorin.txt
  sed -n '/^Additional terms (GNU GPL version 3, section 7)$/,/its logos\.$/p' NOTICE > s7-clavero.txt
  diff s7-egtkorin.txt s7-clavero.txt
  ```
  Resultado: **diff vacío**, 17 líneas cada uno (EgtKorin en `093ad8b`, `NOTICE:35-51`).

### 1.2 Licencias

- Texto de arriba, la línea «Código fuente: https://github.com/Egt17baa/Seguridad» (RP-18: el repositorio, no la etiqueta de la versión) y la tarjeta «Aviso legal de Clavero (NOTICE)» con «Ver el aviso legal» y «Ocultar el aviso legal», que despliega `notice.txt` en monoespaciada.
- La entrada «Clavero» es la primera de la lista, con la GPL (`gpl-3.0.txt`) y la nota de §2.3.
- **Lectura de los textos** (B.3, punto 9, del plan del director): `readLicenseText` (`LicensesScreen.kt:66`) lee como mucho 256 KiB y decodifica UTF-8 estricto (`CodingErrorAction.REPORT`). Si un texto pasa del tope o no es UTF-8, no se enseña nada y el botón queda desactivado, en lugar de un texto cortado o con caracteres de reemplazo. Vale para todos los textos, como pide §2.3 («como la de los demás»). El más largo, la GPL, tiene 35 149 bytes. Todo se muestra como texto plano: nada se convierte en enlace ni se interpreta.

### 1.3 La comprobación de la etiqueta (RB-3)

`scripts/check-etiqueta-licencia.sh`:
- lee de `NOTICE` el único `commit <40 hex> (tag apache-2.0-final)`, con los espacios normalizados (falla si hay cero o más de uno distinto);
- pregunta `git ls-remote --tags origin 'refs/tags/apache-2.0-final^{}'` y falla si no hay línea (sin etiqueta, o una etiqueta ligera, con mensajes distintos), si hay más de una o si el *commit* no es el de `NOTICE`, nombrando los dos *hashes*;
- solo para su test, con `ETIQUETA_PRUEBA=1`, lee `ETIQUETA_NOTICE` y pregunta a `ETIQUETA_REMOTO`; sin esa variable, las dos se ignoran (como `BARRIDO_PRUEBA` en `barrido-cabeceras.sh`).

El paso va el **último** de `jvm-check`, para que los tests corran y den su resultado aunque la etiqueta falte. En el trabajo, `actions/checkout` deja `origin` apuntando al repositorio público, y `ls-remote` no necesita credenciales (`persist-credentials: false` no estorba).

Pruebas hechas aquí:
- contra `origin`, hoy: **falla, como se esperaba** — `check-etiqueta-licencia: the tag apache-2.0-final is not in origin yet. It goes on commit 542cb62c45484e268e287f75f15f854c5c70abfb, which NOTICE names, and is pushed by the owner (RB-3)`, salida 1;
- en positivo, con una etiqueta anotada **local y temporal** en `542cb62` y `ETIQUETA_PRUEBA=1 ETIQUETA_REMOTO=/home/user/Seguridad`: `OK, the tag apache-2.0-final in /home/user/Seguridad is annotated and on 542cb62…`, salida 0. Después, `git tag -d apache-2.0-final`; `git tag -l 'apache*'` y `git ls-remote --tags origin 'apache*'` no devuelven nada. **No se ha subido ninguna etiqueta.**

## 2. Decisiones del implementador (para que el director las confirme)

- **R-1.7bis-a, la frase de `README.md:208`:** el texto de §2.5 no lleva el ejemplo «(KeePassXC, por ejemplo)» que tenía la frase vieja. He seguido el brief al pie de la letra y el ejemplo ha caído. Si se quiere conservar, va al Abogado con el resto de la frase.
- **R-1.7bis-b, `CLAUDE.md:224`:** al texto de §2.4 le he añadido al final de la frase de la atribución «, con la biblioteca estándar de Rust y las piezas del NDK», que tenía la regla vieja. Sin ese trozo, la regla nueva dejaría de pedir esa atribución, que `CrateLicensesTest` sigue exigiendo.
- **R-1.7bis-c, la lectura con tope** (§1.2): es B.3, punto 9, del plan del director, que el brief no repite ni anula. No cambia nada de lo que se ve con los textos de hoy (`LicenseTextTest.cadaTextoDeLaAppCabeYSeLee`).
- **R-1.7bis-d, `checkAssets`:** el plan del director (B.3, punto 9) decía que `checkAssets` exige los dos *assets* nuevos en el APK, pero el brief limita `app/build.gradle.kts` al comentario. En L-1 no los añadí a su lista, y decir que estaban cubiertos era inexacto: `checkAssets` solo miraba las listas de palabras y los *assets* ajenos, y los tests comparan los bytes de los archivos de `app/src/main/assets`, no lo que va en el APK. Con la lectura estricta, un texto que falta dejaría el botón apagado sin aviso. **Corregido en L-1' (RB-14, C-2):** `checkAssets` exige `licenses/gpl-3.0.txt` y `licenses/notice.txt` (`app/build.gradle.kts:233`, `:250-256`).

## 3. Tests (TDD)

Primero en rojo: con los textos y los archivos viejos, `LicenciaGplTest` dio 17 fallos de 17, más `ClaudeMdTest.lasReglasDeLa30EstanEscritas` y `FinalLegalReviewTest.r8ToR10TheLicencesAndTheName` (19 de 32 en la ejecución de `jvm-check`). `LicenseTextTest` no compilaba sin `readLicenseText`.

`LicenciaGplTest` (`app/src/test/java/app/seguridad/tools/`, corre en las dos suites):
1. `laLicenciaEsLaGpl3Literal`, `elTextoDeApacheEstaEnLicensesYElAssetNoCambia`, `elAssetDelNoticeEsElNotice`: las sumas de §2.1 y RB-8 y la igualdad de los dos *assets* nuevos (punto 1 de §2.6).
2. `elNoticeEmpiezaPorSuCabecera`, `elNoticeDiceQueLoAnteriorEstaConApache`, `elNoticeLlevaLosTerminosDeLaSeccion7DeEgtKorin`, `elNoticeDelRepositorioTieneUnSoloHashParaLaComprobacion`: la cabecera exacta; la frase de O-10 con una fecha `AAAA-MM-DD` válida y un hash de 40, justo después de la cabecera; el bloque de la §7 byte a byte, una sola vez, después de esa frase y antes de «It includes third-party components»; el bloque `--- crates ---` (punto 2).
3. `elNucleoEsGplYDenySoloLaPermitePorNombre`: `Cargo.toml`, la GPL fuera de `allow`, una sola clave `exceptions` con solo `clavero_nucleo` y el comentario (punto 3).
4. `laPantallaDeLicenciasDiceLaLicenciaYMuestraElNotice`, `ajustesDiceLaLicencia`, `ningunTextoDeLaAppDiceQueSuLicenciaEsApache`: los textos de §2.3 como literales de Kotlin; «Clavero» la primera entrada; ningún literal de `app/src/main/java` fuera de las entradas de terceros de Licencias nombra Apache, y el único «licencia Apache-2.0» es la nota de las versiones hasta la 2.1.3 (punto 4).
5. `elReadmeDiceLaLicencia`, `claudeMdLlevaLaReglaNuevaYLaDeEgtKorin`, `laPlantillaDePrDiceLaRegla`, `elFlujoDeMaestroVeLaLicenciaNueva`: los textos de §2.4 y §2.5, y que los viejos ya no están (punto 5). `FinalLegalReviewTest.r8ToR10TheLicencesAndTheName` fija el párrafo «Nombre» nuevo.
6. `laCiCompruebaLaEtiqueta` y `laComprobacionDeLaEtiquetaFallaSinElHashDeLaEtiqueta`: el paso en `jvm-check` y el script contra un repositorio de prueba temporal. Pasa con una etiqueta anotada en el *commit* de `NOTICE`; falla sin etiqueta, con una ligera, con otro hash (nombrando los dos), sin hash en `NOTICE` y con dos distintos (punto 7).

`CrateLicensesTest` pasa **sin tocar** su lista de licencias (`:38`): el crate propio no sale en el bloque `--- crates ---` (punto 6). `ClaudeMdTest` cambia su aguja vieja («GPL, AGPL, LGPL ni MPL») por la regla nueva.

En L-1' (ronda del director) entran dos tests más en `LicenciaGplTest`, que pasa a 19, y se amplían otros:
7. `checkAssetsExigeLaGplYElNotice` (C-2, `LicenciaGplTest.kt:55`): los dos *assets* existen, `checkAssets` los tiene en `licenseTexts` y falla sin ellos. Rojo antes de tocar `app/build.gradle.kts` («checkAssets requires licenses/gpl-3.0.txt»). Con el árbol ya en verde, al quitar `notice.txt` a mano fallaron este test y `elAssetDelNoticeEsElNotice`, y `./gradlew :app:checkAssets` paró con «Al APK le faltarían textos de licencia: licenses/notice.txt. […]». Después se volvió a poner el archivo, con la misma suma.
8. `losTestsDeLicenciasSeRepitenSiCambiaUnoDeSusArchivos` (C-5, `:184`): `LICENSE`, `LICENSES/Apache-2.0.txt`, `nucleo/Cargo.toml` y `nucleo/deny.toml` están en `textsReadByTests` de las dos suites.
9. `elFlujoDeMaestroVeLaLicenciaNueva` (C-4): ninguna versión fija después de `---`, la expresión regular en `visible:` y el punto 6 de `.maestro/README.md`.
10. `elReadmeDiceLaLicencia` y `claudeMdLlevaLaReglaNuevaYLaDeEgtKorin` (C-1 y C-3): los textos nuevos están y no queda «tal como se publicó» ni «Si no está en esa lista».
11. `laComprobacionDeLaEtiquetaFallaSinElHashDeLaEtiqueta` (C-7): sin el parámetro `test`. Fija la guarda exacta `if [ "${ETIQUETA_PRUEBA:-}" = "1" ]; then`, que es la única línea de código del script que lee esa variable, y los valores por defecto (el `NOTICE` del repositorio y `origin`).

En rojo, antes de los cambios de L-1': 6 fallos de 19.

`LicenseTextTest` (`app/src/test/java/app/seguridad/ui/screens/`, solo en la suite de la app): el texto tal cual, el tope (justo en el tope sí, un byte más no), UTF-8 roto (truncado y byte inválido) y que cada texto de `assets/licenses/` cabe y se lee igual que con `readText`.

## 4. Suites

Sobre el árbol de L-1, una detrás de otra (nunca a la vez), con `ANDROID_HOME=/home/user/android-sdk`:

| Orden | Resultado |
|---|---|
| `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug :app:checkLicense :app:checkFragmentVersion :app:checkAssets :app:checkCrateLicenses --no-daemon --max-workers=1` | `BUILD SUCCESSFUL in 7m 51s`. 2 999 tests en 227 clases, 0 fallos, 0 errores, 0 saltados (`LicenciaGplTest` 17 y `LicenseTextTest` 4, en verde). `checkAssets`: «assets/: solo archivos de app/src/main/assets, con las cuatro listas de palabras». `checkCrateLicenses`: «53 crates, the same as NOTICE» |
| `./gradlew -p jvm-check test --no-daemon --max-workers=1` | `BUILD SUCCESSFUL in 3m 26s`. 2 865 tests, 0 fallos, 0 errores, 0 saltados |
| `cargo fmt --check` | Sin salida (bien) |
| `cargo clippy --all-targets --all-features -- -D warnings` | Termina bien. Sale un aviso del manifiesto, `unused dependency subtle` (`Cargo.toml:38`), que ya salía en `542cb62` sin este cambio (comprobado con `git stash`); no lo para `-D warnings` porque es un aviso de cargo, no de clippy. No es de esta tarea |
| `cargo test --locked` | 62 + 7 + 1 tests, 0 fallos |
| `cargo deny --locked check` (cargo-deny 0.22.3) | `advisories ok, bans ok, licenses ok, sources ok`. Sin la excepción de `clavero_nucleo`: `licenses FAILED` (probado y deshecho) |
| `bash scripts/check-etiqueta-licencia.sh` | Falla contra `origin`, como se esperaba: la etiqueta no existe todavía. En positivo, con una etiqueta local temporal, OK (§1.3) |

`Cargo.lock` no cambia.

**Sobre el árbol de L-1'** (ronda del director), una detrás de otra, con las mismas órdenes:
- **Suite de la app:** `BUILD SUCCESSFUL in 7m 45s`, con 3 001 tests en 227 clases y 0 fallos, errores o saltados. `checkAssets` dice «assets/: solo archivos de app/src/main/assets, con las cuatro listas de palabras, la GPL y el NOTICE»; `checkCrateLicenses` está `UP-TO-DATE`, porque nada de lo que lee ha cambiado.
- **`jvm-check`:** `BUILD SUCCESSFUL in 3m 33s`, con 2 867 tests en 200 clases y 0 fallos, errores o saltados.
- **El núcleo:** L-1' no toca nada de `nucleo/`, así que no se repite.

## 5. Inquietudes

1. **El hash de `NOTICE` depende de que nadie suba nada antes que L-1.** Si el controlador sube un commit de registro a la rama antes de L-1, P cambia: hay que rebasar L-1 y cambiar el hash en `NOTICE` y en `notice.txt`. Los tests solo fijan la forma (40 hexadecimales), no que sea `HEAD^`; lo comprueba el script en la CI cuando exista la etiqueta.
2. **`CLAUDE.md` y la plantilla de PR nombran `scripts/check-cabeceras.sh` y «la cabecera SPDX», que llegan con L-2.** Entre L-1 y L-2 hay una regla que todavía no se cumple. Si L-2 tarda, conviene que lo sepa el director.
3. **El flujo P-20 de Maestro ya fallaba antes de L-1**: esperaba «Clavero 1.4.3» en Acerca de y `versionName` es 2.1.3. **Arreglado en L-1' (RB-16, C-4):** la versión se comprueba por su forma (`.maestro/p20-version-y-licencias.yaml:24`) y queda como punto 6 de «Comprobaciones que faltan» (`.maestro/README.md:139`). El flujo no se ha ejecutado aquí porque no hay emulador en el contenedor. `assertVisible` es una expresión regular, por eso los paréntesis y los puntos van escapados con comillas simples.
4. **`docs/privacidad.html:25` y la ficha siguen diciendo Apache-2.0**, por RB-5 y RB-6 (riesgo con nombre R-20). Son ciertas de la versión publicada. Ninguna prueba de L-1 las mira.
5. **Lectura en el hilo principal:** los textos de Licencias se leen al componer la pantalla, como antes (ahora con tope). La GPL añade 35 KB. No es nuevo, pero si un día pesa, se puede pasar a `produceState` en `Dispatchers.IO`.

## 6. Ronda del director (RB-11 a RB-19)

Lectura del director: `sdd-3.0/director-1.7bis-lectura-L1.md`, que se confirma después de L-1' y no entra en este commit. L-1 se aprobó con cambios. L-1' enmienda L-1 en local con C-1 a C-8 (RB-11). Su padre sigue siendo P, `542cb62c45484e268e287f75f15f854c5c70abfb`, y no se ha subido nada.

| N.º | Qué se ha hecho | Evidencia |
|---|---|---|
| C-1 (RB-15) | La frase del oráculo era inexacta: el oráculo no es el código «tal como se publicó», porque `copiar-oraculo.sh:9-10` cambia el paquete y añade una primera línea. Ahora el README tiene un párrafo propio con el texto del director, y `CLAUDE.md` dice «la copia del código de la `v2.1.2` que hace `scripts/nucleo/copiar-oraculo.sh`» | `README.md:221`, `CLAUDE.md:224`, `LicenciaGplTest` (README_TEXTS y la aguja de `CLAUDE.md`) |
| C-2 (RB-14) | `checkAssets` exige la GPL y el NOTICE, con su mensaje de error. Se vio fallar al quitar un *asset* (§3, punto 7) | `app/build.gradle.kts:218-220`, `:233`, `:250-256`; `LicenciaGplTest.kt:55` |
| C-3 | El paso 2 de «Licencias» dice «Si no es una de esas licencias permisivas, no la añadas: […]» | `README.md:203` |
| C-4 (RB-16) | P-20 comprueba la versión por expresión regular (cabecera y `visible:`). Es el punto 6 de «Comprobaciones que faltan», sin ejecutar | `.maestro/p20-version-y-licencias.yaml:1`, `:23-24`; `.maestro/README.md:139` |
| C-5 | `textsReadByTests` lleva `LICENSE`, `LICENSES/Apache-2.0.txt`, `nucleo/Cargo.toml` y `nucleo/deny.toml` en las dos suites | `app/build.gradle.kts:287-288`, `jvm-check/build.gradle.kts:65-66` |
| C-6 | El KDoc de la razón RP-20 se ha vuelto a partir sin cambiar ninguna palabra (comparado palabra por palabra con L-1) | `NucleoFuenteTest.kt:62-65` |
| C-7 | Se quita el parámetro `test` que no se usaba y se fija la guarda exacta del script | `LicenciaGplTest` (§3, punto 11) |
| C-8 | Esta sección. Se corrigen R-1.7bis-d, la inquietud 3 y la revisión del Ingeniero Móvil Senior | Arriba y abajo |

- **RB-12 y RB-13** confirman R-1.7bis-a y R-1.7bis-b. No cambian nada.
- **RB-17:** `unused dependency subtle` no se toca. Sigue como AD-08 en la 1.10.
- **RB-18:** antes de subir L-1', el controlador comprueba que estos cuatro valores son el mismo hash: `git rev-parse L-1'^`, `NOTICE:21`, la rama en `origin` y la etiqueta en `origin`. Con la etiqueta puesta, la rama no se reescribe.
- **RB-19:** L-2 es el commit siguiente; solo puede ir antes el de registro (riesgo R-21). `NOTICE`, `notice.txt` y `LICENSE` no cambian ni un byte en la enmienda. Sus sumas antes y después:
  - `NOTICE` y `notice.txt`: `65a1557211699c2f3097c0a5e99a191b6c340268c6b0176646ed14465b4986e8`
  - `LICENSE`: `3972dc9744f6499f0f9b2dbf76696f2ae7ad8af9b23dde66d6af86c9dfb36986`
- `git diff 464e148 L-1'` solo trae los ocho archivos de C-1 a C-8 y este informe: `README.md`, `CLAUDE.md`, `app/build.gradle.kts`, `jvm-check/build.gradle.kts`, `.maestro/p20-version-y-licencias.yaml`, `.maestro/README.md`, `NucleoFuenteTest.kt`, `LicenciaGplTest.kt` y `tarea-1.7bis-informe.md`.

## Revisión experto-seguridad-cripto

- **Nada de L-1 toca cifrado, formatos, secretos, red ni permisos.** Los cambios de código son de textos (`LicensesScreen.kt:33`, `:98-115`; `SettingsScreen.kt:830`) y la lectura de los *assets* de licencias (`LicensesScreen.kt:58-83`).
- **Los dos *assets* nuevos se muestran como texto plano** (`Text(...)`, `LicensesScreen.kt:113`), sin enlaces automáticos ni marcado, con tope de 256 KiB antes de reservar más (`ByteArray(LICENSE_TEXT_MAX_BYTES + 1)`, lectura por partes, `:66-83`) y UTF-8 estricto. Son datos del propio APK, no de fuera; el tope es defensa en profundidad (decisión (a) de la 1.4.0: nada se lee entero sin tope).
- **La excepción de `deny.toml` es por nombre** (`nucleo/deny.toml:28`): la GPL no entra en `allow` (`:15-23`), así que un crate GPL de terceros sigue fallando. Probado con cargo-deny 0.22.3: sin la excepción, `licenses FAILED`; con ella, `licenses ok`. La lista de primitivas aprobadas no cambia y `Cargo.lock` no se mueve.
- **La regla de `blake3` se queda** (`NucleoFuenteTest.kt:59-71`): solo cambia la razón.
- **El oráculo no se toca:** ningún archivo de `app/src/test/java/app/seguridad/oraculo/` cambia; `oraculo.sha256` tampoco.
- **El script de la etiqueta** (`scripts/check-etiqueta-licencia.sh`) no lee secretos, se ejecuta en un trabajo sin secretos (`jvm-check`) y las variables de prueba solo valen con `ETIQUETA_PRUEBA=1` (`:18-21`). Falla cerrado: sin `NOTICE`, sin red, sin etiqueta, con etiqueta ligera, con varias o con otro *commit*.
- **Privacidad del dueño:** ningún archivo de L-1 lleva su nombre, su correo ni datos suyos; solo «Egt17baa». La etiqueta de prueba local se creó con un nombre y una dirección `example.invalid` y se borró. Sin nombres de modelo (`PublishedFilesNameNoModelTest` en verde).

## Revisión Ingeniero Móvil Senior

- **Compose:** la tarjeta del aviso legal sigue el patrón de las demás (`SectionCard`, `TextButton` desactivado si el texto está vacío, `rememberSaveable` solo para el booleano de abierto, `LicensesScreen.kt:107-115`). El estado guardado no lleva secretos.
- **`readLicenseText`** es una función pura con `InputStream`, sin `readNBytes` (API 33) para que funcione desde `minSdk` 26 (`app/build.gradle.kts:34`); cierra el flujo con `use`.
- **Textos:** el de Ajustes (`SettingsScreen.kt:830`) ya no dice «licencia Apache-2.0», en el mismo commit que `LICENSE`. El enlace al código por versión no entra (RP-18; `versionName` 2.1.3).
- **Maestro:** el flujo P-20 afirma el texto nuevo, abre el aviso legal, ve la §7, lo cierra, abre la GPL de «Clavero», sube y la cierra antes de seguir con Bouncy Castle (`.maestro/p20-version-y-licencias.yaml:34-70`). Sin ejecutar aquí (inquietud 3).
- **CI:** un paso nuevo al final de `jvm-check` (`build-apk.yml:314-320`); necesita red a `origin`, que el trabajo ya tiene por el *checkout*. No cambia el nombre ni el sitio del archivo.
- **Lint y APK:** en la suite (`lintDebug`, `assembleDebug`, `checkAssets`). Desde L-1', `checkAssets` para la compilación si al APK le faltan la GPL o el NOTICE (`app/build.gradle.kts:250-256`, RB-14). Antes solo miraba las listas de palabras y los *assets* ajenos.
- **Maestro (L-1'):** P-20 ya no se para en la versión, porque la comprueba con `'Clavero [0-9]+\.[0-9]+\.[0-9]+'` (`.maestro/p20-version-y-licencias.yaml:24`). Sigue sin ejecutar (punto 6 de `.maestro/README.md:139`).

## Revisión Doctor Rust PhD

- **`nucleo/Cargo.toml:5`** pasa a `license = "GPL-3.0-only"`; `publish = false` y lo demás no cambian. `Cargo.lock` no se mueve (`git diff --stat` no lo lista; `cargo test --locked` pasa).
- **`nucleo/deny.toml`:** la excepción va dentro de `[licenses]`, después de `confidence-threshold` (`:25-28`), con el comentario a la manera de EgtKorin (`core/deny.toml:6-14` en `093ad8b`). `allow`, `[graph]`, `[advisories]`, `[bans]` y `[sources]` no cambian; `unmaintained` y `unsound` son de la 1.7 ter.
- **`licencias-crates.sh`:** solo el comentario de las líneas 12 y 13; la preferencia «Apache-2.0 y, si no, MIT» (`:31`) se queda (RP-19). `checkCrateLicenses` pasa: el crate propio no está en el bloque `--- crates ---`.
- **Sin `unsafe` nuevo ni código de Rust nuevo.** `cargo fmt --check`, `clippy -D warnings`, `cargo test --locked` y `cargo deny --locked check`: resultados abajo.

## Textos para el Abogado Digital (revisión final)

Todos nuevos y provisionales:

1. **`NOTICE:1-43`**: la cabecera; la frase de O-10 con la fecha `2026-12-19`, el hash `542cb62c45484e268e287f75f15f854c5c70abfb` y las versiones comprobadas en las *releases* («Seguridad 1.0.2 to 1.2.2 and Clavero 1.3.0 to 2.1.3»), y el bloque de la §7 (diff vacío contra EgtKorin). El párrafo de O-10 se ha vuelto a partir en líneas de 80 columnas sin cambiar palabras.
2. **Licencias** (`LicensesScreen.kt`): el texto de arriba (`:99-102`); «Código fuente: https://github.com/Egt17baa/Seguridad» (`:106`); la tarjeta «Aviso legal de Clavero (NOTICE)» con «Ver el aviso legal» y «Ocultar el aviso legal» (`:111-112`); la entrada «Clavero», «GPL-3.0-only», con la nota «© 2026 Egt17baa. Términos adicionales de la sección 7 en NOTICE. Las versiones hasta la 2.1.3 se publicaron con la licencia Apache-2.0.» (`:33`).
3. **Ajustes** (`SettingsScreen.kt:830`): «La app es gratuita, sin anuncios ni compras, y es software libre: © 2026 Egt17baa, licencia GNU GPL v3 (GPL-3.0-only), sin ninguna garantía. Usa componentes de código abierto con sus propias licencias.»
4. **README:** la línea 7; «Nombre» (`:9`); las dos líneas nuevas, contribuciones (`:11`) y asistente de IA (`:13`); «Licencias» (`:196`, `:198` y el paso 2 en `:203`, con el texto de C-3); `:208` (sin el ejemplo de KeePassXC, R-1.7bis-a, confirmado en RB-12); la frase del crate propio en `:215`, y el párrafo «El oráculo de los tests (3.0)» (`:221`, texto del director en C-1).
5. **`CLAUDE.md:224-225`**: la regla de licencias (con el añadido de R-1.7bis-b y la frase del oráculo de C-1) y la de traer archivos de EgtKorin.
6. **La plantilla de PR** (`.github/pull_request_template.md:10`).
7. **La nota de corrección del diseño** (`docs/superpowers/specs/2026-12-08-clavero-3.0-nucleo-rust-design.md:417`).
8. **Para la revisión final, del brief:** el mensaje de la etiqueta `apache-2.0-final` («Clavero: último commit publicado con Apache-2.0»); RB-2 (resuelta: se queda la de L-1, O-4 de `abogado-parte-1-textos.md`, 22-12-2026); qué licencia se declara para el oráculo, que es una copia modificada de código Apache-2.0 (RB-15), y si `.claude/**` lleva cabecera (L-2).
9. **Nuevos de L-1'**: el mensaje de error de `checkAssets` («Al APK le faltarían textos de licencia: […]. Clavero es GPL-3.0-only y tiene que llevar la GPL y su NOTICE: no los quites ni los excluyas en androidResources.», `app/build.gradle.kts:253-254`; solo sale al compilar) y el punto 6 de `.maestro/README.md:139`. Para la parte 7: R-20, R-21, RB-6 y el brief de 7.W.

## 7. L-2: «3.0, parte 1: las cabeceras de licencia y su comprobación»

Este commit va encima de L-1' (`d018b54`). Sigue §3 del brief y RB-9. Es un commit nuevo, no una enmienda, y no se ha subido nada. `NOTICE`, `notice.txt`, `LICENSE`, el oráculo, `oraculo.sha256` y `Cargo.lock` no cambian.

### 7.1 Qué hace

- **La cabecera de EgtKorin, byte a byte, en 542 archivos propios.** Por tipo: 462 `.kt`, 26 `.yaml`, 15 `.rs`, 14 `.xml`, 8 `.sh`, 6 `.kts`, 4 `.toml`, 3 `.py`, 2 `.properties`, 1 `.yml` y 1 `.pro`.
  - De esos 542, 540 cambian en dos inserciones y nada más (`2 0` en `git diff --numstat`). Los otros dos, `build-apk.yml` y `LicenciaGplTest.kt`, llevan además los pasos nuevos de la CI y los tests.
  - Las cabeceras se pusieron con un script de un solo uso, fuera del repositorio. El script inserta dos líneas en la 1, o en la 2 si la primera es `#!` (10 archivos) o `<?xml …?>` (los 14 `.xml`).
  - Antes comprobé que ningún archivo tenía CRLF, BOM ni estaba vacío. Repasé el resultado con una muestra de cada tipo: `AndroidManifest.xml`, `check-manifest.sh`, `nucleo/src/lib.rs` (las dos líneas `//` antes del `//!` y del `#![forbid(…)]`), `MainActivity.kt`, un flujo de Maestro, `gradle.properties`, `proguard-rules.pro`, `nucleo/Cargo.toml` y los dos `.py`, con y sin `#!`.
- **`scripts/check-cabeceras.sh`** (nuevo, 100755, con su propia cabecera) recorre `git ls-files -z` (`:81`).
  - En los archivos `.kt/.kts/.rs/.java` exige las dos líneas exactas con `// `. En `.py/.sh/.yml/.yaml/.toml/.properties/.pro`, con `# `, después de `#!` si lo hay. En `.xml`, dentro de `<!-- … -->`, después de `<?xml`.
  - En cualquier otro archivo propio falla si una de las tres primeras líneas trae un `SPDX-License-Identifier:` que no es GPL-3.0-only.
  - También falla si no encuentra ningún archivo con cabecera, porque entonces la comprobación está rota, no limpia.
  - El texto de la cabecera está en `:21-22`.
- **Las excepciones, por nombre y con su motivo** (`exceptuado`, `:24-38`):
  - el oráculo, `app/src/test/java/app/seguridad/oraculo/*`, por ruta (149 archivos sin cabecera);
  - los archivos de Gradle: `gradlew`, `gradlew.bat` y `gradle/wrapper/gradle-wrapper.properties`;
  - los dos `verification-metadata.xml`, que genera Gradle;
  - `docs/*`, el registro, con los cinco `.java` de `f3-evidence`;
  - `.claude/*`, como dice el brief, que lo deja como pregunta para el Abogado;
  - lo de terceros con esas extensiones: hoy no hay nada; cada archivo así se añade por nombre.
- **En la CI** hay dos pasos nuevos en `jvm-check`, antes del de la etiqueta, que sigue siendo el último (`build-apk.yml:320-338`):
  - «Every own file carries the licence header» ejecuta `bash scripts/check-cabeceras.sh`.
  - «The header check catches a file without the header» crea `app/src/main/java/app/seguridad/SinCabecera.kt`, lo marca con `git add -N` y exige que el script falle nombrando ese archivo. Después lo quita. Lo ejecuté aquí tal cual: «check-cabeceras.sh rechaza el archivo sin cabecera, como debe», sin dejar nada.
- Al pasar el script por el repositorio sale: «check-cabeceras: 543 files with the GPL-3.0-only header; 564 tracked files left out by name (the oracle, Gradle's files, docs/ and .claude/)».

### 7.2 Tests (TDD)

`LicenciaGplTest` pasa a 22 tests, con tres nuevos:
- `laCiCompruebaLasCabeceras` (`:312`) comprueba los dos pasos en `jvm-check` y que el de la etiqueta sigue siendo el último.
- `laComprobacionDeCabecerasFallaConUnArchivoSinCabecera` (`:321`) usa un repositorio temporal.
  - Pasa con un `.kt`, un `.sh` con `#!`, un `.yml`, un `.xml` con prólogo, un archivo del oráculo, uno de `docs/` y otro de `.claude/` sin cabecera, `gradlew` y un `.md` sin SPDX.
  - Falla nombrando el archivo en cada uno de estos casos: un `.kt` sin cabecera, una línea de copyright incompleta, el comentario de otro lenguaje (`#` en un `.rs`), la cabecera fuera de las líneas 1 y 2, y un `.md` con `SPDX-License-Identifier: Apache-2.0`.
  - Un archivo exceptuado con otra licencia se deja como está.
- `cadaArchivoPropioLlevaLaCabeceraYElOraculoNo` (`:379`) pasa el script por el repositorio. Comprueba el texto de la cabecera y las cinco excepciones del brief, y que los 149 archivos del oráculo no llevan SPDX.

En rojo, sin el script: 3 fallos de 22 («No such file or directory» y «a required job runs the check»). Un fallo del propio test, que buscaba el último paso con `endsWith` y chocaba con el comentario del trabajo `nucleo`, se corrigió en el test.

### 7.3 Suites

Una detrás de otra, nunca a la vez, con `ANDROID_HOME=/home/user/android-sdk` y `--no-daemon --max-workers=1`:

| Orden | Resultado |
|---|---|
| Suite completa de la app (la orden de `CLAUDE.md`) | `BUILD SUCCESSFUL in 9m 36s`, con 3 004 tests en 227 clases y 0 fallos, errores o saltados. `checkAssets` OK, con la GPL y el NOTICE. `checkCrateLicenses`: «53 crates, the same as NOTICE» |
| `./gradlew -p jvm-check test` | `BUILD SUCCESSFUL in 3m 26s`, con 2 870 tests en 200 clases y 0 fallos |
| `cargo fmt --check` | OK |
| `cargo clippy --all-targets --all-features -- -D warnings` | OK, recompilando el crate. Sigue el aviso de cargo `unused dependency subtle` (AD-08, RB-17) |
| `cargo test --locked` | 62 + 7 + 0 (`canario`, sin su *feature*) + 0 *doc-tests*, sin fallos |
| `cargo deny --locked check` | `advisories ok, bans ok, licenses ok, sources ok` |
| `bash scripts/check-manifest.sh app/build/outputs/apk/debug/app-debug.apk` | `OK (… debug)` |
| Sintaxis | Los 27 YAML (Maestro y la CI) con `yaml.safe_load_all`, los 16 XML con `minidom`, los `.py` con `py_compile` y los `.sh` con `bash -n`: todo bien |

Los flujos de Maestro no se han ejecutado, porque no hay emulador en el contenedor. Solo cambian en sus dos primeras líneas, que son comentarios.

### 7.4 Inquietudes

1. **`CLAUDE.md:224` no menciona `.claude/`** entre las excepciones («los archivos de Gradle, lo de terceros, el registro de `docs/` y el oráculo»), y el script sí la excluye, como pide el brief. No lo he tocado: L-2 es cabeceras y la comprobación. Si el Abogado decide que `.claude/**` no lleva cabecera, conviene nombrarla en esa frase. Si decide que sí, se quita la excepción y se pone la cabecera a su único archivo afectado, `analisis_clasico.py`.
2. **Las líneas citadas en las secciones 1 a 6** son las de L-1'. Desde L-2, todo archivo con cabecera se desplaza dos líneas; por ejemplo, `nucleo/Cargo.toml:5` pasa a ser la `:7`.
3. **El paso de la etiqueta seguirá en rojo en la CI** hasta que el dueño suba `apache-2.0-final` (RB-3). El de las cabeceras no depende de la red.

### Revisión experto-seguridad-cripto (L-2)

- No cambia nada que cifre, ningún formato, secreto, permiso ni la red: solo se añaden dos líneas de comentario por archivo (`git diff --numstat`: `2 0`), más el script, sus dos pasos y sus tests.
- El oráculo no se toca (`oraculo.sha256` igual, `8b8f2769…c8dd`). La excepción del script es por ruta (`check-cabeceras.sh:28`).
- El script solo lee, usa `git ls-files -z` (nombres con espacios incluidos) y no sigue enlaces simbólicos. En la CI corre en un trabajo sin secretos (`persist-credentials: false`). El paso de prueba solo escribe un archivo temporal en el *checkout* y lo quita.
- Privacidad: la cabecera solo nombra «Egt17baa». No aparece el nombre de ningún modelo.

### Revisión Ingeniero Móvil Senior (L-2)

- **XML:** la cabecera va después de `<?xml …?>` en `AndroidManifest.xml`, en los once de `res/` y en los dos de `pruebaAbort`. `lintDebug` y `assembleDebug` pasan, y `check-manifest.sh` da OK con el APK; `aapt2` quita los comentarios.
- **Kotlin y Gradle:** el comentario va antes de `package`, de `@file:` y de `plugins {}`, que es válido; la compilación, R8 y las suites lo confirman. `gradle.properties`, `libs.versions.toml` y `proguard-rules.pro` con `#`.
- **Maestro:** dos comentarios al principio de cada flujo; los YAML se siguen leyendo. Sin ejecutar.
- **CI:** dos pasos más en `jvm-check` (`build-apk.yml:320-338`), que es obligatorio; el de la etiqueta sigue el último.

### Revisión Doctor Rust PhD (L-2)

- Las dos líneas `//` van antes de los `//!` y de los `#![…]` (`nucleo/src/lib.rs:1-4`), lo que rustc admite. Los `.toml` (`Cargo.toml`, `deny.toml`, `rust-toolchain.toml`) usan `#`. `Cargo.lock` no lleva cabecera ni cambia.
- `cargo fmt --check`, `clippy -D warnings` (con el crate recompilado), `cargo test --locked` y `cargo deny --locked check` pasan. No hay `unsafe` nuevo ni dependencias nuevas.
- `barrido-cabeceras.sh` mira las fuentes de los crates de terceros que enlaza la `.so`, no las del crate propio, así que el «Copyright (C) 2026 Egt17baa» no lo activa. `checkCrateLicenses` pasa.

### Textos para el Abogado Digital (revisión final, L-2)

1. **La cabecera** de cada archivo propio (`check-cabeceras.sh:21-22`), idéntica a la de EgtKorin.
2. **La lista de excepciones** y sus motivos (`check-cabeceras.sh:24-38`). Dos preguntas:
   - qué licencia se declara para el oráculo, que es una copia modificada de código Apache-2.0 (RB-15) y que hoy no lleva cabecera;
   - si `.claude/**` lleva cabecera. Hoy está exceptuado, como dice el brief; ver la inquietud 1 de §7.4.
3. **Los mensajes del script y de la CI**, que solo salen en la CI y en inglés o en español técnico, como los demás: «check-cabeceras: … file(s) without the licence header (CLAUDE.md, «Licencia de la app y de sus dependencias»)» y «check-cabeceras.sh rechaza el archivo sin cabecera, como debe.».

## 8. Ronda del repaso (M-1 a M-3, I-1) y dictamen del Abogado sobre las cabeceras (O-1 a O-4, R-1)

Base: el repaso `sdd-3.0/tarea-1.7bis-revision.md` (L-2 aprobable, con cuatro menores) y el dictamen `sdd-3.0/abogado-3.0-cabeceras.md`, que responde a M-4 y a RB-15. Este commit incluye ese dictamen, que no tenía seguimiento.

Es un commit nuevo encima de la punta de `origin` (`afe1739`, tras `git pull --ff-only`), sin *trailers* y sin subir. No cambian `NOTICE`, `notice.txt`, `LICENSE`, el oráculo, `oraculo.sha256`, `Cargo.lock` ni la cabecera de los 540 archivos de L-2. La etiqueta `apache-2.0-final` tampoco cambia (O-4).

### 8.1 Qué cambia

| N.º | Qué se ha hecho | Evidencia |
|---|---|---|
| M-1 | El script cierra por defecto. Compara extensiones y nombres sin distinguir mayúsculas, y añade `.aidl`, `.gradle`, `.c`, `.h`, `.cpp`, `.js` (con `//`) y `.bash` (con `#`). Todo archivo cuya línea 1 empiece por `#!` lleva la cabecera `#` detrás, aunque su tipo no la lleve. Falla con cualquier tipo que no esté en las listas de los que llevan cabecera (`con_barras`, `con_almohadilla`, `con_xml`) ni en las de los que no (`sin_cabecera_ext`, `sin_cabecera_nombre`) | `check-cabeceras.sh:30-35`, `:107`, `:108-121` |
| M-2 | Recorre `git ls-files -s -z`. Falla con el modo 120000 (enlace simbólico), con el 160000 (*gitlink*) y con las rutas del índice que no son un archivo normal en disco, salvo las exceptuadas | `:64-81`, `:131` |
| M-3 | En las cinco primeras líneas, cada `SPDX-License-Identifier:` tiene que decir exactamente `GPL-3.0-only`, en cualquier archivo propio. Falla con un segundo SPDX, con una expresión compuesta y con dos en la misma línea | `:85-100` (`:97-100`, el fallo) |
| I-1 | `tarea-1.7bis-informe.md:218` dice ahora 543, la salida real sobre L-2 | `:218` |
| O-1 | Se quita la excepción `.claude/*)`. `analisis_clasico.py` lleva la cabecera `#` en las líneas 2 y 3, detrás del `#!`; el *docstring* sigue siendo el del módulo (`ast.get_docstring`). Los `.md` de `.claude/` no la llevan: son `md`, de la lista sin cabecera. El mensaje final del script usa el texto del dictamen | `check-cabeceras.sh:37-52`, `:138`; `analisis_clasico.py:1-3` |
| O-2 | `CLAUDE.md:224` lleva la variante A, con la lista de extensiones igual a la del script tras M-1 («`.kt`, `.kts`, `.rs`, `.java`, `.aidl`, `.gradle`, `.c`, `.h`, `.cpp`, `.js`, `.py`, `.sh`, `.bash`, `.yml`, `.yaml`, `.toml`, `.properties`, `.pro` y `.xml`, y los que empiezan por `#!`»). El resto es el texto del dictamen. Un test compara las dos listas | `CLAUDE.md:224`; `LicenciaGplTest.claudeMdNombraLasMismasExtensionesQueElScript` |
| O-3 | Al final del párrafo del oráculo del README va la frase del dictamen | `README.md:221` |
| R-1 | El comentario de la excepción del oráculo lleva el texto del dictamen | `check-cabeceras.sh:39-41` |

- **Lo que no lleva cabecera** es lo que tiene hoy el repositorio fuera de las excepciones, comprobado con `git ls-files`: `md txt json csv pem 2fas sha256 sgbak cpenc lock keystore jar` y los nombres `.gitignore`, `LICENSE` y `NOTICE`.
  - `png`, `svg`, `html`, `bat` y `.nojekyll` solo aparecen en archivos exceptuados (`docs/` y `gradlew.bat`), así que no entran en la lista. Un archivo nuevo con una de esas extensiones fuera de esas rutas fallará hasta que se clasifique (el test lo comprueba con `j.png`).
  - Por eso no he puesto en la lista `bat`, `gradlew` ni el resto que citabas: ya están exceptuados por nombre.
- **El script sobre el árbol** dice: «check-cabeceras: 544 files with the GPL-3.0-only header; 561 tracked files left out by name (the oracle, Gradle's files and docs/)». Son 543 más `analisis_clasico.py`; las cuatro rutas de `.claude/` ya no se exceptúan, y el dictamen `abogado-3.0-cabeceras.md` es un archivo más de `docs/`. Tarda 1,4 s.
- **El paso de la CI** que prueba el script («The header check catches a file without the header») lo ejecuté aquí tal cual: sigue rechazando el archivo sin cabecera, sin dejar nada.

### 8.2 Tests (TDD)

`LicenciaGplTest` pasa de 22 a 26 tests:
- **Tres tests nuevos** con un repositorio temporal (`Repo` y `withRepo`, `:392-427`). Cada uno se vio fallar antes de tocar el script, los tres en la misma ejecución.
  - `laComprobacionDeCabecerasCierraPorDefectoConLoQueNoConoce` (M-1, `:430`) fallaba con «an extension in capitals is the same kind». Comprueba:
    - que los tipos sin cabecera pasan;
    - que fallan `C.KT`, cada extensión nueva sin cabecera, un `herramienta` con `#!` y un `.txt` con `#!`, ambos sin cabecera, `a.ps1`, `Makefile` y `j.png`;
    - que las extensiones nuevas con su cabecera pasan.
  - `laComprobacionDeCabecerasFallaConEnlacesYArchivosQueFaltan` (M-2, `:452`) fallaba con «a symbolic link fails». Comprueba que fallan un enlace, un *gitlink* y una ruta que falta en disco, y que un enlace dentro de `docs/` se deja como está.
  - `laComprobacionDeCabecerasSoloAdmiteGplEnLasCincoPrimerasLineas` (M-3, `:468`) fallaba con «a second SPDX in line 3». Comprueba que fallan un SPDX Apache en la línea 3, `GPL-3.0-only OR Apache-2.0` y un MIT en la línea 5, y que pasan uno en la línea 6 y uno exacto.
- **Un test nuevo para O-2:** `claudeMdNombraLasMismasExtensionesQueElScript` (`:479`) lee `con_barras`, `con_almohadilla` y `con_xml` del script y las extensiones de la frase de `CLAUDE.md`, y exige que sean el mismo conjunto, además de «y los que empiezan por `#!`».
- **Tests ajustados:**
  - `laComprobacionDeCabecerasFallaConUnArchivoSinCabecera`: `.claude/skills/x/a.py` sin cabecera ahora falla (O-1), y un `.md` de `.claude/` pasa.
  - `cadaArchivoPropioLlevaLaCabeceraYElOraculoNo`: la lista de excepciones sin `.claude/*)`, la cabecera de `analisis_clasico.py`, el comentario de R-1 y el mensaje final.
  - `claudeMdLlevaLaReglaNuevaYLaDeEgtKorin`: las dos frases nuevas de la variante A.
  - `README_TEXTS`: la frase de O-3.

### 8.3 Suites

Una detrás de otra, nunca a la vez, con `ANDROID_HOME=/home/user/android-sdk` y `--no-daemon --max-workers=1`:
- **Suite completa de la app:** `BUILD SUCCESSFUL in 6m 33s`, con 3 008 tests en 227 clases y 0 fallos, errores o saltados. `checkAssets` y `checkCrateLicenses` salieron `UP-TO-DATE`, porque nada de lo que leen ha cambiado.
- **`./gradlew -p jvm-check test`:** `BUILD SUCCESSFUL in 3m 23s`, con 2 874 tests en 200 clases y 0 fallos.
- **El núcleo:** esta ronda no toca `nucleo/`, así que no se repite.

### Revisión experto-seguridad-cripto (ronda del repaso)

- El script ya no deja pasar lo que no conoce (M-1), ni un SPDX de otra licencia escondido en las líneas 3 a 5 o en una expresión compuesta (M-3), ni enlaces, *gitlinks* o rutas que faltan (M-2) (`check-cabeceras.sh:64-121`). Sigue fallando cerrado si no encuentra ningún archivo con cabecera (`:137`).
- Lee cinco líneas por archivo con `head -n 5 | tr -d '\000'`, así que no hay avisos de bytes nulos en los binarios ni se carga el archivo entero. No sigue enlaces: el modo 120000 falla antes de leer nada.
- No cambia nada de cifrado, formatos, secretos, permisos ni red. El oráculo y `oraculo.sha256` siguen iguales. La skill solo gana dos líneas de comentario.
- Del dueño solo aparece «Egt17baa». No aparece el nombre de ningún modelo.

### Revisión Ingeniero Móvil Senior (ronda del repaso)

- `.aidl` y `.gradle` llevan cabecera `//` si algún día aparecen. Hoy no hay ninguno; el *build* es `.kts`.
- Un `.kts` con `#!` llevaría la cabecera `//` en las líneas 2 y 3, la forma válida en Kotlin, porque la lista de su extensión va antes que la regla de `#!` (`check-cabeceras.sh:108-115`).
- El paso de la CI no cambia (`build-apk.yml:320-338`), y su ejecución aquí sigue bien.
- La app no cambia. La suite, `lintDebug` y `assembleDebug` pasan.

### Revisión Doctor Rust PhD (ronda del repaso)

- No hay cambios en `nucleo/` ni en ningún `.rs`. Los `.c`, `.h` y `.cpp`, si algún día entran por el NDK, llevan cabecera `//`; un archivo C de terceros entraría exceptuado por su nombre, con su licencia (R-2 del dictamen).
- `Cargo.lock` sigue en la lista de los que no llevan cabecera (`lock`) y no cambia.

### Textos para el Abogado Digital (revisión final, ronda del repaso)

1. `CLAUDE.md:224`: la variante A de O-2, con la lista de extensiones ampliada a la del script tras M-1 («`.aidl`, `.gradle`, `.c`, `.h`, `.cpp`, `.js` […] `.bash` […], y los que empiezan por `#!`»). Es la única diferencia con el texto del dictamen y conviene que el Abogado la vea.
2. `README.md:221`: la frase de O-3.
3. `check-cabeceras.sh:39-41` (R-1) y el mensaje final (`:138`, O-1), con el texto del dictamen.
4. Los mensajes nuevos del script, que solo salen en la CI: «it is a symbolic link», «it is a gitlink (a submodule)», «it is in the index but not a regular file on disk», «an SPDX line that is not exactly GPL-3.0-only in its first five lines: «…»» y «a kind of file this check does not know: add it to a list that carries the header, or to one that does not».
