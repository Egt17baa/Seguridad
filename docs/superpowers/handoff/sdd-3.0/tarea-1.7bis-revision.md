# Revisión de la tarea 1.7 bis: L-2 `1522c86` (y lo que la lectura del director de L-1' `d018b54` no cubría)

Fecha: 19-12-2026. Solo lectura.

**Veredicto: L-2 se puede aprobar, con cuatro menores.** El cambio de los 540 archivos es correcto byte a byte y no rompe nada. Nada Crítico ni Importante.

## Lo comprobado

- **Cabeceras exactas:** para cada uno de los 540 archivos se rehízo el esperado desde `d018b54` (las dos líneas con el comentario de cada lenguaje, delante de todo o tras `#!`/`<?xml`) y su SHA-256 coincide con el de `1522c86`. Idénticas a las de EgtKorin `093ad8b` (`od -c`; `scripts/check_spdx_headers.py:21` de EgtKorin).
- **Ningún formato sensible cambia de significado:** ni *assets* ni recursos de test; `oraculo.sha256` y el oráculo sin cambios (`OraculoTest.kt:24-31`); sin directivas desplazadas (PEP 263, `%YAML`, `@file:`, `cargo-features`, *modelines*); ningún paso de la CI lee la línea 1 ni usa `hashFiles` sobre ellos.
- **El script** da en HEAD y en un *worktree* de `1522c86` «543 files with the GPL-3.0-only header; 564 tracked files left out by name», salida 0. `LicenciaGplTest`: 22 tests, 0 fallos. Nombres con espacios o saltos de línea: rechazados correctamente.
- **Commits** sin *trailers*, autor `Claude <noreply@anthropic.com>`, sin nombres de modelo ni datos del dueño.
- **CI** (`build-apk.yml:320-334`): orden correcto, el paso de la etiqueta sigue el último, `git add -N` y limpieza, sin secretos.

## Hallazgos

- **M-1 (Menor), `check-cabeceras.sh:59-69`:** deja pasar extensiones que no conoce (`C.KT` en mayúsculas, `.gradle`, `.aidl`, un script con `#!` sin extensión; mañana `.c`, `.js`, `.bash`, `.ps1`, `Makefile`). Arreglo: sin distinguir mayúsculas, más extensiones, cabecera `#` para todo archivo con `#!`, y mejor cerrar por defecto con una lista de lo que no lleva cabecera.
- **M-2 (Menor), `:52`:** se saltan sin aviso enlaces simbólicos, rutas del índice ausentes en disco y *gitlinks*. Hoy no hay ninguno. Arreglo: recorrer `git ls-files -s -z` y fallar con modo 120000/160000 o ruta ausente, salvo excepciones.
- **M-3 (Menor), `:64-66`, `:76`:** pasa un segundo SPDX en la línea 3 (`Apache-2.0`) y uno compuesto por subcadena (`GPL-3.0-only OR Apache-2.0`). Arreglo: en las primeras 5 líneas, toda aparición de `SPDX-License-Identifier:` debe ser exactamente `GPL-3.0-only`.
- **M-4 (Menor), `:36` y `CLAUDE.md:224`:** `.claude/*` exceptuado sin nombrarlo en `CLAUDE.md`; además `CLAUDE.md` dice «cada archivo propio de código o de configuración» y hay configuración sin cabecera que pasa solo porque su extensión no se mira (`.gitignore`, `config/allowed-licenses.json`, `scripts/nucleo/avisos-revisados.txt`, `.github/pull_request_template.md`). Arreglo: tras el Abogado, nombrar `.claude/` o quitar la excepción; ajustar la frase al alcance real.
- **I-1 (Info):** `tarea-1.7bis-informe.md:218` cita «542 files»; la salida real es 543.
- **I-2 (Info):** la excepción del oráculo es por prefijo, pero `OraculoTest.kt:26-31` la estrecha; `docs/*` incluye los `.java` de `f3-evidence`, como permite `CLAUDE.md`.
- **I-3 (Info):** con una subcarpeta como raíz, las excepciones no casarían (falla cerrado; hoy no se usa así).
- **I-4 (Info):** el paso de prueba de la CI solo ejerce `.kt`; el resto lo cubre `LicenciaGplTest`, donde deben entrar los casos de M-1 a M-3.

## Revisión experto-seguridad-cripto

Nada de cifrado, formatos, secretos, permisos ni red (comprobación por suma; `oraculo.sha256` igual). El script falla cerrado sin archivos (`:87`) y con CRLF o BOM; falla abierto en M-1 a M-3. CI sin secretos. Solo «Egt17baa»; sin modelos ni *trailers*.

## Revisión Ingeniero Móvil Senior

El prólogo XML sigue en la línea 1 en el manifiesto, `res/` y `pruebaAbort`; `aapt2` quita comentarios. En los `.kts`, los comentarios van antes de `plugins {}`. El *wrapper* de Gradle intacto y exceptuado (`:30`). Maestro sin ejecutar (sin emulador). CI en orden (`build-apk.yml:320-341`).

## Revisión Doctor Rust PhD

En los `.rs`, las líneas `//` van antes de `//!` y `#![...]`. Los TOML del núcleo con comentarios `#` válidos y contenido igual. `Cargo.lock` igual; sin `unsafe` ni dependencias nuevas. `barrido-cabeceras.sh` solo barre crates de terceros.

## Textos para el Abogado Digital (revisión final)

1. La cabecera (`check-cabeceras.sh:21-22`).
2. Las excepciones (`:24-38`): si `.claude/` lleva cabecera (M-4) y qué licencia se declara para el oráculo (RB-15).
3. La frase de `CLAUDE.md:224` frente a la configuración sin cabecera (M-4).
4. Los mensajes del script y de la CI (`:83-88`, `build-apk.yml:328-334`).
5. La cita de `tarea-1.7bis-informe.md:218` (I-1).

## Repaso de la ronda (`e0832e0`, 19-12-2026)

**Veredicto: se puede aprobar.** M-1, M-2, M-3, I-1, O-1, O-2, O-3 y R-1 bien arreglados y probados (`LicenciaGplTest` 26/26; el script, 544 con cabecera y 561 exceptuados, salida 0; `analisis_clasico.py` sigue funcionando tras el `#!`; la lista de `CLAUDE.md:224` coincide con `check-cabeceras.sh:30-32`, fijado por `claudeMdNombraLasMismasExtensionesQueElScript`). Nada Crítico, Importante ni Menor. Sin datos del dueño, modelos ni *trailers*.

Info, opcionales (sin dejar pasar código sin cabecera ni con otra licencia):
- **Info-1** (`check-cabeceras.sh:54`, `:116`): `en()` compara por subcadena entre espacios; un archivo `x.md txt` o `license notice` pasa. Arreglo: rechazar extensiones y nombres con espacio, o comparar con `case`.
- **Info-2** (`:82`): `tr -d '\000'` quita los NUL; una cabecera con un NUL en medio pasa. Arreglo: fallar con un NUL en las cinco primeras líneas de un archivo que lleva cabecera.
- **Info-3** (M-3): la etiqueta SPDX solo se reconoce con sus mayúsculas exactas. Arreglo: buscarla sin distinguir mayúsculas.
- **Info-4** (`CLAUDE.md:224`): añadir «y la CI falla con un tipo de archivo que no conoce, hasta que se clasifica» (texto para el Abogado).
