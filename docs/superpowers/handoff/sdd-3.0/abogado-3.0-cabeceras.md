# Abogado Digital: las cabeceras, `.claude/`, el oráculo y la etiqueta (3.0, parte 1, tarea 1.7 bis)

Fecha: 19-12-2026. Rama `ccr-ad702c64-hbv0n0`. Responde a M-4 (`tarea-1.7bis-revision.md:20`), a RB-15 (`director-1.7bis-lectura-L1.md:50`) y a las preguntas del punto 8 de esa lectura. Completa el dictamen `abogado-3.0-gplv3.md` (O-5) y su adenda (O-2). Solo lectura: este archivo es lo único nuevo.

Fuentes leídas: `CLAUDE.md:224`, `NOTICE:1-45`, `scripts/check-cabeceras.sh:24-38`, `scripts/nucleo/copiar-oraculo.sh:4-13`, `README.md:221`, `app/src/test/java/app/seguridad/tools/LicenciaGplTest.kt:340` y `:388`, los seis archivos de `.claude/` (`git ls-files .claude`) y el objeto de la etiqueta (`git cat-file -p apache-2.0-final`).

## Resumen

| Punto | Dictamen |
|---|---|
| 1. `.claude/**` | **Sin excepción propia.** Son material propio del titular y van con GPL-3.0-only, como el resto del repositorio. El `.py` lleva la cabecera; los `.md` no, igual que cualquier documento. Se quita `.claude/*)` del script. |
| 2. La frase de `CLAUDE.md:224` | **Se cambia** para decir qué archivos llevan cabecera (los de las extensiones que mira el script) y que los demás quedan cubiertos por `LICENSE` y `NOTICE`. Texto en O-2. |
| 3. El oráculo | **GPL-3.0-only como el resto del repositorio. Además, el mismo código, tal como está en la etiqueta `v2.1.2`, sigue disponible con Apache-2.0.** Basta con una frase en el README; `NOTICE` no cambia. El §4(b) de Apache no obliga al titular, y la primera línea de cada archivo ya avisa. |
| 4. El mensaje de `apache-2.0-final` | **Vale tal cual.** No se borra ni se mueve. |

## Hechos

- Los seis archivos de `.claude/` son dos skills del proyecto: `experto-seguridad-cripto` (tres referencias `.md`, `SKILL.md` y `scripts/analisis_clasico.py`) y `advisor` (`SKILL.md`). Entraron en `437fae8`, `e34d026` y `982d0fa` (23-10 y 12-11-2026), escritas para Clavero. No llevan aviso de terceros (`grep -i licen` en `.claude/`: solo una mención de «licencias» como tarea de revisión, `SKILL.md:106`). Doy por hecho que son del titular. Si alguna saliera de un tercero, la conclusión cambia: se exceptúa por su nombre y con su licencia.
- `analisis_clasico.py` empieza con `#!/usr/bin/env python3` y, debajo, el *docstring*. No tiene línea de codificación (PEP 263) que se pueda desplazar.
- Los `SKILL.md` empiezan con el bloque YAML `---` en la línea 1. Las herramientas lo leen ahí.
- El oráculo son 149 archivos `.kt` copiados de `v2.1.2` por `copiar-oraculo.sh`. El script solo cambia la línea `package` y las referencias a los paquetes copiados, y añade una primera línea («Oráculo (3.0, M-11): copia de v2.1.2:… (scripts/nucleo/copiar-oraculo.sh). No se edita.»). `OraculoTest` fija sus sumas. No contiene código de terceros: la búsqueda de «copyright», «adapted from» y «ported from» solo encuentra la palabra clave «Copyright» de los PNG (`Png.kt:157`) y comentarios propios.
- La etiqueta anotada `apache-2.0-final` apunta a `542cb62`. La firma `Egt17baa` con la dirección `noreply`, y su mensaje es «Clavero: último commit publicado con Apache-2.0».
- `NOTICE:18-25` ya dice que todo lo publicado antes del 19-12-2026, en cualquier rama, incluida `542cb62`, está disponible con Apache-2.0.

## Análisis y dictamen

### 1. `.claude/**`

**Licencia.** No hay ninguna razón para darles otra licencia. Son material del titular, publicado en el repositorio, y `LICENSE` y `NOTICE` lo cubren: GPL-3.0-only desde `d018b54`, y Apache-2.0 para lo publicado hasta `apache-2.0-final` (`NOTICE:18-25`). No forman parte del APK ni de su «Corresponding Source» (GPLv3 §1). Eso no las saca de la licencia del repositorio, que es la que vale para quien las copie desde GitHub.

**Autoría con IA.** Si parte del texto se generó sin bastante aportación creativa humana, puede que esa parte no sea obra protegida (C-5/08 *Infopaq*). Eso no cambia nada aquí: la cabecera declara la licencia de lo que sí está protegido, y no afirma nada falso. El README ya dice que se usa un asistente de IA.

**¿Cabecera?** La regla del proyecto es «código y configuración propios» y el script mira por extensión. Lo coherente es:
- `analisis_clasico.py` es código y lleva la cabecera, en las líneas 2 y 3 (después del `#!`). Es inocuo: no hay ninguna directiva que se desplace y `criptoanalisis.md:14` lo cita por nombre, no por línea.
- Los `.md` no la llevan, igual que `README.md`, `SECURITY.md` o `docs/`. En los `SKILL.md` además estorbaría, porque el bloque YAML tiene que estar en la línea 1.

**Recomendación (O-1):** se quita la línea `.claude/*) return 0 ;;` y su comentario de `scripts/check-cabeceras.sh:35-36`. Se añade la cabecera a `analisis_clasico.py`. Se ajusta `LicenciaGplTest.kt:340` (hoy espera que `.claude/skills/x/a.py` pase sin cabecera) y la lista de `:388`, y el mensaje final del script deja de nombrar `.claude/`. Así `CLAUDE.md:224` no tiene que nombrar `.claude/`, y M-4 queda cerrado por el otro lado.

Si el equipo técnico prefiere no tocar la skill, también vale una excepción por nombre, pero entonces `CLAUDE.md` tiene que nombrarla. El texto alternativo está en O-2 (variante B). Recomiendo la primera opción.

### 2. La frase de `CLAUDE.md:224`

«Cada archivo propio de código o de configuración empieza con…» no es exacto. `.gitignore`, `config/allowed-licenses.json`, `scripts/nucleo/avisos-revisados.txt`, `.github/pull_request_template.md`, `.maestro/datos/.gitignore` y los documentos son propios y no la llevan, y el script no los mira. En el JSON no se puede poner un comentario. En los demás no aporta nada.

Jurídicamente basta. La GPL no exige un aviso en cada archivo: el aviso por archivo es la forma recomendada («How to Apply These Terms»). El §7, párrafo cuarto, pide el aviso de los términos adicionales «in the relevant source files», es decir, en el código fuente, y ese código ya lo lleva. El resto queda cubierto por `LICENSE` y `NOTICE`, en la raíz. Lo que sí importa es la otra garantía del script: un archivo no puede declarar otra licencia SPDX. Esa se mantiene y conviene decirla.

**Recomendación (O-2):** la frase dice qué extensiones llevan la cabecera, que el resto no la lleva y está cubierto por `LICENSE` y `NOTICE`, y que ninguno puede declarar otra licencia. Texto exacto abajo. Al mismo tiempo, la lista de excepciones de esa frase se corrige para el oráculo (O-3) y pierde `.claude/` (O-1).

### 3. El oráculo

**¿Quién está obligado por el §4 de Apache-2.0?** Las condiciones de redistribución del §4 (en concreto (b), avisos de modificación en los archivos cambiados) obligan al licenciatario. El titular no necesita licencia para su propia obra y puede volver a licenciarla. El código de `v2.1.2` es del titular, Egt17baa, y no contiene código de terceros (Hechos). Por eso:
- la copia modificada se puede publicar con **GPL-3.0-only**, como el resto del repositorio;
- el §4(b) no le obliga. Aun así, la primera línea de cada archivo ya cumple la función de ese aviso: dice de dónde sale y con qué script se hizo, y el script dice qué cambia. No hace falta tocar los archivos, y además `OraculoTest` lo impediría.

**¿Por qué no declarar Apache-2.0 para el oráculo?** Se podría, porque es del titular, pero mezclaría dos licencias en `main` sin ninguna ventaja. Quien quiera ese código con Apache-2.0 ya lo tiene en la etiqueta `v2.1.2`, y `NOTICE:18-25` lo garantiza. Lo exacto es decir las dos cosas.

**Sin cabecera.** No pasa nada: no hace falta un aviso en cada archivo (punto 2). La excepción tiene nombre en el script y en `CLAUDE.md`. Esos archivos no van en el APK ni en la `.so`.

**Dónde se declara.**
- En el **README**: una frase al final del párrafo «El oráculo de los tests (3.0)» (`README.md:221`). Texto abajo.
- En **`NOTICE`**: nada. No es material de terceros, y la frase de `:18-25` ya cubre lo publicado antes.
- En **`CLAUDE.md:224`**: la descripción del oráculo dentro de la lista de excepciones (O-2).

**Recomendación (O-3):** GPL-3.0-only, con la frase del README que dice que el mismo código sigue disponible con Apache-2.0 en `v2.1.2`. Nada más.

### 4. El mensaje de la etiqueta

«Clavero: último commit publicado con Apache-2.0» es cierto: `542cb62` es el último *commit* de la línea principal con `LICENSE` Apache-2.0, y su hijo `d018b54` cambia la licencia. Hay un matiz: otras ramas publicadas antes del 19-12-2026 (por ejemplo, `gh-pages`) pueden tener *commits* posteriores con la misma licencia. Pero el mensaje de una etiqueta es una etiqueta, no la declaración jurídica. Esa declaración está en `NOTICE:18-25`, que dice «on any branch». Además, borrar y volver a crear la etiqueta haría más daño, porque `NOTICE`, el README y `check-etiqueta-licencia.sh` la citan y se rompería la regla de no moverla.

**Recomendación (O-4):** se queda tal cual. Si un día se cita el mensaje en un documento, se cita junto con `NOTICE`.

## Observaciones (obligatorias) y recomendaciones

- **O-1.** Se quita la excepción `.claude/*` de `scripts/check-cabeceras.sh`. Se pone la cabecera en las líneas 2 y 3 de `.claude/skills/experto-seguridad-cripto/scripts/analisis_clasico.py`. Se ajustan `LicenciaGplTest.kt:340` y `:388` y el mensaje final del script (`:88`).
- **O-2.** Se cambia la frase de `CLAUDE.md:224` por el texto de abajo (variante A; la B solo si no se aplica O-1).
- **O-3.** Se añade al párrafo del oráculo del README la frase de la licencia. `NOTICE` no cambia.
- **O-4.** La etiqueta `apache-2.0-final` no se toca.
- **R-1.** El comentario de la excepción del oráculo en `check-cabeceras.sh:25-26` deja de decir «its licence is a question for the Abogado (RB-15)» y dice: «GPL-3.0-only like the rest of the repository; the same code at tag v2.1.2 stays available under Apache-2.0 (Abogado, abogado-3.0-cabeceras.md)».
- **R-2.** Si algún día se trae a `.claude/` una skill de un tercero, entra con su licencia, exceptuada por su nombre en el script y atribuida, como cualquier archivo de terceros.

Ninguna de estas observaciones cambia el comportamiento de la app, un formato ni un texto de la interfaz. Si el equipo técnico ve un problema en O-1 (por ejemplo, con las herramientas que leen la skill), vale la variante B de O-2.

## Textos para el Abogado Digital (revisión final)

**`CLAUDE.md:224`, variante A (con O-1).** Sustituye desde «Cada archivo propio de código o de configuración» hasta «`scripts/nucleo/copiar-oraculo.sh`)»:

> Cada archivo propio de código o de configuración que admite comentarios (`.kt`, `.kts`, `.rs`, `.java`, `.py`, `.sh`, `.yml`, `.yaml`, `.toml`, `.properties`, `.pro` y `.xml`) empieza con `SPDX-License-Identifier: GPL-3.0-only` y `Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.`, idénticas a las de EgtKorin, y la CI lo comprueba (`scripts/check-cabeceras.sh`). Los demás archivos propios (los documentos, el JSON, las listas de datos, los *assets*, los recursos de los tests, `.gitignore`, `Cargo.lock`…) no la llevan y quedan cubiertos por `LICENSE` y `NOTICE`, pero ninguno puede declarar otra licencia SPDX. Las excepciones tienen nombre en ese script: los archivos de Gradle, lo de terceros, el registro de `docs/` y el oráculo de los tests, que es la copia del código de la `v2.1.2` que hace `scripts/nucleo/copiar-oraculo.sh` y se publica con la GPL-3.0-only como el resto (ese código, tal como está en la etiqueta `v2.1.2`, sigue disponible con Apache-2.0).

**`CLAUDE.md:224`, variante B (sin O-1).** Igual que la A, pero la última frase dice:

> Las excepciones tienen nombre en ese script: los archivos de Gradle, lo de terceros, el registro de `docs/`, las skills del proyecto en `.claude/` (herramientas del proceso, que no van en la app y tienen la licencia del repositorio) y el oráculo de los tests, que es la copia del código de la `v2.1.2` que hace `scripts/nucleo/copiar-oraculo.sh` y se publica con la GPL-3.0-only como el resto (ese código, tal como está en la etiqueta `v2.1.2`, sigue disponible con Apache-2.0).

**README, al final del párrafo «El oráculo de los tests (3.0)» (`README.md:221`):**

> Es código del mismo titular y se publica con la GPL-3.0-only, como el resto del repositorio. El mismo código, tal como está en la etiqueta `v2.1.2`, sigue disponible con la licencia Apache-2.0.

**`scripts/check-cabeceras.sh:25-26` (R-1), comentario en inglés:**

> `# The oracle: the copy of the v2.1.2 code that scripts/nucleo/copiar-oraculo.sh makes. It never changes`
> `# (OraculoTest checks its sums; RP-17). GPL-3.0-only like the rest of the repository; the same code at tag v2.1.2`
> `# stays available under Apache-2.0 (Abogado, abogado-3.0-cabeceras.md).`

**Mensaje final del script (con O-1):**

> `check-cabeceras: $con files with the GPL-3.0-only header; $fuera tracked files left out by name (the oracle, Gradle's files and docs/)`

**La etiqueta `apache-2.0-final`:** sin cambios («Clavero: último commit publicado con Apache-2.0»).
