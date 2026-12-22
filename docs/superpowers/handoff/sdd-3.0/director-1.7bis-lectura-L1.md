# El director: lectura de L-1 (`464e148`, «3.0, parte 1: Clavero pasa a GPL-3.0-only»), RB-4

Fecha: 19-12-2026. Solo lectura. Padre P = `542cb62c45484e268e287f75f15f854c5c70abfb` (punta de `origin`, CI #157 en verde).

## Veredicto

**L-1 aprobado con cambios.** Lo que hace irreversible este commit está bien y no se toca: `LICENSE`, `NOTICE`, los dos *assets*, `deny.toml`, el script de la etiqueta y los textos de la app. Los cambios son una frase inexacta sobre el oráculo, un Ruling que se invierte (`checkAssets`) y unos menores.

- Todo se arregla en L-1 enmendado (L-1'), con padre P.
- Nada pasa a L-2, que sigue siendo dos inserciones por archivo.
- `NOTICE` y `notice.txt` no cambian en la enmienda.

## Lo comprobado

| Punto | Resultado | Evidencia |
|---|---|---|
| Padre y hash de `NOTICE` | Bien | `git rev-parse 464e148^` = `542cb62c…abfb` = `NOTICE:21` = punta de `origin/ccr-ad702c64-hbv0n0`. La etiqueta aún no está en `origin` |
| Fecha y frase de O-10 | Bien | `NOTICE:19-25`, `2026-12-19`; las versiones coinciden con las *releases*: «Seguridad» de `v1.0.2` a `v1.2.2`, «Clavero» de `v1.3.0` a `v2.1.3` |
| Bloque de la §7 | Igual que EgtKorin salvo el nombre | `diff` vacío, 17 líneas, contra `NOTICE:35-51` de EgtKorin en `093ad8b` |
| `LICENSE` | GPL-3.0 literal | 35 149 bytes, SHA-256 `3972dc97…6986` |
| Copias byte a byte | Bien | `gpl-3.0.txt` = `LICENSE`; `notice.txt` = `NOTICE` (`65a15572…86e8`); `LICENSES/Apache-2.0.txt` = `cfc7749b…3d30` |
| `deny.toml` | GPL solo para `clavero_nucleo` | `nucleo/deny.toml:15-23` sin GPL en `allow`; `:28` la excepción. cargo-deny 0.22.3: `licenses ok`; sin la línea 28, `licenses FAILED` |
| Lo aplazado a 7.W | Sin tocar | `docs/privacidad.html`, la ficha y `docs/PUBLICAR.md` fuera del diff; `gh-pages` en `8346672` |
| Datos del dueño, modelos, trailers | Nada | Solo «Egt17baa»; sin `Signed-off-by` ni `Co-Authored-By` |
| Tests | En verde | `LicenciaGplTest` 17, `LicenseTextTest` 4, `ClaudeMdTest`, `FinalLegalReviewTest` 14, `CrateLicensesTest` 10 |

`scripts/check-etiqueta-licencia.sh`, probado en un repositorio temporal: falla sin etiqueta, con etiqueta ligera, en otro commit, con dos refs, con hash en mayúsculas o de 42 caracteres y sin red; pasa con la anotada en el commit de `NOTICE`; las variables de prueba solo valen con `ETIQUETA_PRUEBA=1` exacto. Límites (no agujeros de RB-3): se fía del hash de `NOTICE`, no mira el tipo de objeto, depende de la red (falla cerrado).

## Cambios pedidos (todos en L-1')

| N.º | Archivo:línea | Cambio |
|---|---|---|
| C-1 | `README.md:218`, `CLAUDE.md:224`, `LicenciaGplTest.kt:351-352` | La frase del oráculo es inexacta (RB-15): párrafo propio en el README tras `:220`; en `CLAUDE.md`, «la copia del código de la `v2.1.2` que hace `scripts/nucleo/copiar-oraculo.sh`» |
| C-2 | `app/build.gradle.kts:223-257` | `checkAssets` exige `licenses/gpl-3.0.txt` y `licenses/notice.txt`; un test lo fija y se ve fallar (RB-14) |
| C-3 | `README.md:203`, `LicenciaGplTest.kt:346` | «Si no es una de esas licencias permisivas, no la añadas: cambia de biblioteca, o pide el dictamen que exige la regla de licencias.» |
| C-4 | `.maestro/p20-version-y-licencias.yaml:1,23`, `.maestro/README.md:132-138`, `LicenciaGplTest` | Versión por expresión regular; punto 6 en «Comprobaciones que faltan» (sin ejecutar) (RB-16) |
| C-5 | `app/build.gradle.kts:271-277`, `jvm-check/build.gradle.kts:59-65` | `textsReadByTests` con `LICENSE`, `LICENSES/Apache-2.0.txt`, `nucleo/Cargo.toml`, `nucleo/deny.toml` |
| C-6 | `NucleoFuenteTest.kt:62-64` | Volver a partir el KDoc, sin cambiar palabras |
| C-7 | `LicenciaGplTest.kt:216-218,252-255` | Quitar el parámetro `test` sin uso; fijar la guarda exacta del script |
| C-8 | `tarea-1.7bis-informe.md` | Sección «Ronda del director (RB-11 a RB-19)»; corregir «`checkAssets` los cubre» |

Texto de C-1 (provisional, para el Abogado): «**El oráculo de los tests (3.0).** Los archivos de `app/src/test/java/app/seguridad/oraculo/` son una copia del código de la `v2.1.2`, hecha con `scripts/nucleo/copiar-oraculo.sh`: solo cambian el nombre del paquete y sus referencias, y llevan una primera línea que dice de qué archivo sale cada uno. Solo se usan en los tests, no se editan y no llevan la cabecera de licencia.»

## Rulings

- **RB-11.** Ruling: L-1 se enmienda con C-1 a C-8, padre P, nada pasa a L-2 — enmendar en local no deja rastro en la historia pública del cambio de licencia — coste: repetir la suite y `jvm-check`.
- **RB-12.** Ruling: `README.md:208` sin «KeePassXC, por ejemplo», confirmado — O-10 da la frase sin él y no es un formato que Clavero lea — coste: ninguno.
- **RB-13.** Ruling: «con la biblioteca estándar de Rust y las piezas del NDK» en `CLAUDE.md:224`, confirmado — lo exigen O-4 del inicio y `CrateLicensesTest` — coste: ninguno.
- **RB-14.** Ruling: lectura con tope de 256 KiB y UTF-8 estricto confirmada; `checkAssets` exige los dos *assets* (C-2), corrigiendo la tabla §2.1 del brief — con la lectura estricta, un texto que falta deja el botón apagado sin aviso, y la GPL y el término (b) piden la licencia con el binario — coste: una compilación que falla con mensaje claro.
- **RB-15.** Ruling: «tal como se publicó» se corrige (C-1) — `copiar-oraculo.sh:9-10` cambia el paquete y añade una primera línea; además el oráculo no entra en la `.so` — coste: ninguno. Pregunta para el Abogado: licencia que se declara para esa copia modificada de código Apache-2.0.
- **RB-16.** Ruling: P-20 de Maestro se arregla en L-1' sin ejecutar y apuntado — los menores no se aplazan y el flujo se paraba en la línea 23 — coste: la versión ya no se comprueba exacta.
- **RB-17.** Ruling: `unused dependency subtle` no se toca; sigue como AD-08 en la 1.10 — ya salía en P y movería `Cargo.lock` — coste: un aviso de cargo unas tareas más.
- **RB-18.** Ruling: el script y su paso (último de `jvm-check`) se aprueban como la puerta de RB-3. Antes de subir L-1', el controlador comprueba que son el mismo hash: `git rev-parse L-1'^`, `NOTICE:21`, `git ls-remote origin refs/heads/ccr-ad702c64-hbv0n0` y `git ls-remote --tags origin 'refs/tags/apache-2.0-final^{}'`. Con la etiqueta puesta, la rama no se reescribe (RP-13) — coste si es un error: una etiqueta en el commit equivocado en una rama pública. Recomendación opcional para el dueño: un ruleset de etiquetas que impida borrar o mover `apache-2.0-final`.
- **RB-19.** Ruling: las referencias a `check-cabeceras.sh` antes de L-2 (`CLAUDE.md:224`, `.github/pull_request_template.md:10`) se aceptan si L-2 es el commit siguiente (solo puede ir antes el de registro), no se abre PR ni se empieza la 1.7 ter hasta que L-2 esté subido y la CI lanzada; si la sesión acaba antes, el registro lo apunta (riesgo con nombre **R-21**). L-1' no vuelve al director si `git diff 464e148 L-1'` solo trae C-1 a C-8, el padre es P, las sumas de `NOTICE`, `notice.txt` y `LICENSE` no cambian y las suites están en verde. Este informe y el registro se confirman después de L-1', nunca entre P y L-1'.

## Observaciones sin cambio

- P es del mismo 19-12-2026, así que «before 2026-12-19» no lo cubre por fecha; lo cubre el hash. La fecha no se cambia el día de la fusión (O-4 de `abogado-parte-1-textos.md`, 22-12-2026, que corrige lo que aquí se daba por obligatorio).
- `NOTICE:13-14` y `:46` nombran la misma pantalla de dos formas; es el texto del dictamen.
- `NOTICE:16-17` y `README.md:7` prometen el archivo de fuentes en cada *release*: hay que cumplirlo en la `v3.0.0` (O-7, partes P y 7).
- Un APK de este árbol dice «Clavero 2.1.3» y «GPL-3.0-only»; no se publica ninguno hasta la 3.0.

## Revisión experto-seguridad-cripto

Sin cambios en cifrado, formatos, secretos, red ni permisos. `LicensesScreen.kt:59-83` lee con tope antes de decodificar y muestra texto plano (`:113`, `:128`). La excepción de cargo-deny es por nombre (`nucleo/deny.toml:28`). El script corre sin secretos (`build-apk.yml:290-320`, `persist-credentials: false`) y falla cerrado. El oráculo no cambia. La etiqueta anotada publicará nombre y correo de quien la cree: seudónimo y `noreply`.

## Revisión Ingeniero Móvil Senior

`LicensesScreen.kt:98-115` y `SettingsScreen.kt:830` coherentes con `LICENSE`. `readLicenseText` vale desde `minSdk` 26. Rendimiento: unos 18 textos leídos al componer en el hilo principal; pasar a carga única fuera del hilo principal en la parte 7. Maestro, sin ejecutar (C-4). `release-apk` y `play-bundle` dependen de `jvm-check` (`build-apk.yml:577`, `:605`).

## Revisión Doctor Rust PhD

`nucleo/Cargo.toml:5` `GPL-3.0-only`, `publish = false`. `deny.toml:25-28` con la sintaxis de cargo-deny 0.22.3. `licencias-crates.sh:12-13` solo comentario. `subtle` sin usar: AD-08 (RB-17). Para L-2, el oráculo es excepción por ruta.

## Textos para el Abogado Digital (revisión final)

1. `NOTICE:1-43` (cabecera, O-10 con `2026-12-19`, hash de P, versiones, §7).
2. Licencias (`LicensesScreen.kt:33`, `:98-112`).
3. Ajustes (`SettingsScreen.kt:830`).
4. README `:7`, `:9`, `:11`, `:13`, `:196`, `:198`, `:203` (C-3), `:208`, `:215` y el párrafo del oráculo (C-1).
5. `CLAUDE.md:224-225`.
6. `.github/pull_request_template.md:10`.
7. La nota de corrección del diseño (`2026-12-08-clavero-3.0-nucleo-rust-design.md:417`).
8. Preguntas: licencia del oráculo (RB-15); la fecha de `NOTICE` (resuelta: se queda, O-4 de `abogado-parte-1-textos.md`, 22-12-2026); el mensaje de la etiqueta `apache-2.0-final`; si `.claude/**` lleva cabecera (L-2).
9. Para la parte 7: R-20, R-21, RB-6 y el brief de 7.W.
