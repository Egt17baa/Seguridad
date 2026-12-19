# Clavero 3.0, paso a GPL-3.0-only: adenda del Abogado Digital (términos de la §7, web y manual, ramas antiguas)

- **Fecha de referencia:** 19-12-2026. Rama revisada: `ccr-ad702c64-hbv0n0`; `main` en `0df4ac9`; `gh-pages` en `8346672` (leída con `git fetch origin gh-pages` y `git show`).
- **Emisor:** el Abogado Digital del proyecto (skills `despacho-digital` y `propiedad-intelectual-ia`). Es un borrador profesional y no sustituye la firma de un abogado colegiado.
- **Completa a:** `sdd-3.0/abogado-3.0-gplv3.md` (en adelante, «el dictamen»). Lo que esta adenda no cambia sigue igual. También tiene en cuenta la parte B de `sdd-3.0/director-1.7-y-plan.md` y las decisiones del dueño del 19-12-2026 que cierran `sdd-3.0/progress.md`.
- **Modelo:** la rama de trabajo de EgtKorin en `093ad8b` (`NOTICE`, `LICENSE`, `LICENSES/` y `docs/legal/dictamenes/2026-12-11-cambio-a-gpl-3.0-only.md`), leída sin tocar nada.
- **Solo lectura:** solo he escrito este archivo. Para leer las ramas he hecho `git fetch` de `gh-pages`, de las tres ramas antiguas y de la historia completa de `main` (`--unshallow`). No he cambiado nada en el árbol de trabajo ni en `origin`.

## 1. Veredicto

1. **Términos de la §7:** se aplica O-4 del dictamen con el **texto de EgtKorin, cambiando solo el nombre**. Eso incluye «third-party notices and data source attributions» en (b) y «its logos» en (e). Mi texto anterior («attributions», «icons, current or former») queda sustituido (O-1). La cabecera de los archivos es la de EgtKorin, byte a byte (O-2). RP-16 y R-19 del director dejan de aplicarse, como ya dice el registro.
2. **Web y manual con GPL-3.0-only: se puede, con cambios (O-3 a O-8).** Una web y un PDF pueden llevar la GPL-3.0. Hay que resolver cuatro cosas:
   - el PDF es una forma «no fuente», y su fuente correspondiente es el HTML, el CSS y el script que lo generan;
   - la rama `gh-pages` necesita su propio `LICENSE` y su propio `NOTICE`;
   - el vídeo con voz sintética no puede pasar a GPL;
   - la fuente tipográfica incrustada conserva su licencia.
3. **Las tres ramas antiguas: se pueden borrar, y lo recomiendo (O-9, R-5).** Las tres están enteras en `main` y dentro de etiquetas publicadas. Ninguna *release* se hizo desde ellas. Borrarlas no pierde nada, y se pueden restaurar con su *hash*. Lo que de verdad cierra el «sin licencia» es la frase del `NOTICE` (O-10), no el borrado.

## 2. Los términos de la §7: el texto final

### 2.1 Las dos diferencias con mi propuesta

**(b) «third-party notices and data source attributions».** El texto de EgtKorin es el mejor también para Clavero. Clavero lleva datos de terceros con licencias que exigen atribución:
- la lista larga de la EFF, con CC BY 3.0 US y adaptada; la atribución y la indicación del cambio son condición de esa licencia;
- las listas BIP-39 en inglés y en español, y la de SLIP-0039, con MIT;
- las tablas Unicode de la biblioteca estándar de Rust, con Unicode-3.0.

Que Clavero no tenga *datos propios* con otra licencia no importa: (b) se refiere a las atribuciones de las fuentes de datos *de terceros*, y esas sí las tiene. Como en EgtKorin, esas atribuciones no son términos del titular. Las exige la licencia de cada fuente, y (b) solo recuerda que hay que conservarlas.

**(e) «its logos» en lugar de «its icons, current or former».** Recomiendo «its logos», como EgtKorin, por tres razones:
- En el derecho de marcas, el icono de la app es un signo figurativo, es decir, un logo. «Logos» lo cubre, y cubre también los iconos anteriores, porque el término no distingue épocas.
- El §7(e) es solo una declaración: no crea derechos de marca, solo dice que la GPL no los da, y la GPL no los da en ningún caso. Añadir «current or former» no protege más.
- El texto queda igual al de EgtKorin salvo el nombre, que es lo que pidió el dueño, y una comprobación automática puede comparar los dos bloques.

La explicación de que eso incluye el icono actual y los anteriores va en el párrafo «Nombre» del README (O-10 del dictamen), que no es un término de la licencia.

**El nombre antiguo «Seguridad» no va en (d) ni en (e).** Es una palabra genérica y descriptiva para una app de seguridad (art. 5.1 b) y c) de la Ley de Marcas), así que no puede funcionar como marca. Nombrarla daría a entender un derecho que no existe.

### 2.2 Texto final del bloque de la §7 (sustituye al de O-4 del dictamen)

Va en `NOTICE`, justo después de la cabecera de O-3 del dictamen y antes de «It includes third-party components…». Es igual que el de EgtKorin en `093ad8b`, cambiando «EgtKorin» por «Clavero»:

```
Additional terms (GNU GPL version 3, section 7)
-----------------------------------------------
These terms supplement the GNU GPL version 3 for the material written for
Clavero by its copyright holder, as allowed by section 7 of that License:

(b) Every copy and every modified version must preserve, in this NOTICE file
    and in the app's Appropriate Legal Notices, the copyright notice, these
    additional terms, and the third-party notices and data source
    attributions that apply to the material it contains. Notices may be
    added.
(c) The origin of the material must not be misrepresented: a modified version
    must be marked in a reasonable way as different from the original and must
    not be presented as Clavero as released by Egt17baa.
(d) The names "Egt17baa" and "Clavero" may not be used for publicity purposes
    to promote or endorse a modified version without prior written permission.
(e) No rights are granted under trademark law to use the name "Clavero" or
    its logos.
```

## 3. La web y el manual con GPL-3.0-only

### 3.1 Qué hay en `gh-pages` (8346672)

- **Publicado (`docs/`):** `index.html`, `privacidad.html`, `assets/web.css`, `assets/icono.png`, `assets/og.png`, `assets/instalar.mp4`, `assets/instalar-poster.png`, `assets/instalar.vtt` y `manual/clavero-manual.pdf`, con `manual/fuente.sha256`.
- **Fuentes y herramientas:** `fuentes/manual/manual.html` y `manual.css`, `fuentes/og/og.html`, `scripts/*.mjs` (generan y comprueban; Playwright, Chromium y axe-core no se suben) y `.github/workflows/web.yml`.
- **Registro:** `proceso/`, que no se publica en la web pero está en la rama pública.
- **Sin `LICENSE` ni `NOTICE`.** La licencia solo se declara en el pie (`index.html:262`) y en el colofón (`manual.html:1374`), con un enlace a `main/LICENSE`.
- **Menciones de Apache-2.0 que hay que cambiar:**
  - `docs/index.html:72`, sobre la app;
  - `docs/index.html:262` y `fuentes/manual/manual.html:1374`, sobre la web y el manual;
  - el PDF, que se regenera con su `fuente.sha256`;
  - `scripts/check-textos.mjs:55` (`LINEA_R4`) y `:525`, el mensaje «después de la de Apache-2.0»;
  - `README.md:33` de la rama, «no entra en la licencia Apache-2.0».

  `docs/privacidad.html:25` va aparte (O-7).
- **Material de terceros:**
  - **DejaVu Sans y DejaVu Sans Mono, incrustadas en el PDF.** Su licencia es la de Bitstream Vera con los cambios de DejaVu, y permite incrustarlas.
  - **Los contornos de Liberation Serif Bold en el icono** (OFL 1.1). El dibujo del logo no queda bajo la OFL (dictamen, §3).
  - **Inter, Noto Color Emoji y DejaVu Sans Mono en los fotogramas del vídeo y del póster.** Las fuentes se instalaron en el equipo y solo se ven como imagen; no se incrustan ni se publican.
  - **La voz del MP4**, del plan gratuito de ElevenLabs, que solo permite el uso no comercial.
  - **Los iconos en SVG en línea de `index.html`.** El diseño dice que son «propios o Material Symbols (Apache-2.0, apuntados en `NOTICE`)», y hoy no hay ninguna atribución de Material Symbols, así que se dan por propios. Si alguno viene de Material Symbols, su atribución con Apache-2.0 va en el `NOTICE` de la rama (O-4).

### 3.2 ¿Plantea algo especial la GPL en una web y en un PDF?

**La GPL vale para obras que no son programas.** Se aplica a cualquier «work of authorship» que se pueda licenciar (§0, «The Program»). La FSF prefiere la GFDL para manuales, pero no exige usarla. El dueño elige la GPL por coherencia con la app, y es válido.

**La fuente correspondiente (§1 y §6):**
- **Las páginas HTML y el CSS son su propia fuente.** Están escritos a mano, sin minificar ni generar, y son la forma preferida para modificarlos. Quien descarga la página ya tiene la fuente. No hace falta nada más que la licencia y los avisos.
- **El PDF es una forma «no fuente».** Su fuente correspondiente es `fuentes/manual/manual.html` y `manual.css`, más los scripts que controlan la generación (`scripts/manual-pdf.mjs` y `scripts/lib/`). Chromium, Playwright y DejaVu no entran: son programas y fuentes de uso general, libres y disponibles para cualquiera, que se usan sin modificar (§1, último inciso de «Corresponding Source»). La fuente ya está en la misma rama y `fuente.sha256` la une con el PDF. Falta lo que pide el §6(d): **indicaciones claras, junto al binario, de dónde está la fuente**. Van en el colofón del PDF y junto a los enlaces de descarga del manual en la web (O-5).
- **Las imágenes generadas** (`og.png` y `instalar-poster.png`) también son formas «no fuente»:
  - la fuente de `og.png` (`fuentes/og/og.html` y `scripts/og.mjs`) ya está en la rama;
  - la fuente del póster está en otra rama, `ccr-0aa27f95-u038cd-web`, en `proceso/promo/fuentes/instalar.html`. Hay que traerla a `gh-pages` o dejar el póster fuera de la GPL (O-6).
  - `icono.png` es una exportación del icono de la app, cuya fuente vectorial está en `main` (`app/src/main/res/drawable/ic_launcher_*.xml`). Basta con decirlo en el `NOTICE` de la rama.
- **Lo que no cambia en la práctica:** quien imprima el manual y reparta copias en papel tendrá que acompañarlas de la licencia y de la forma de obtener la fuente (§6). Es la carga normal de la GPL y no le afecta al dueño.

**La fuente tipográfica incrustada.** DejaVu no pasa a GPL ni tiene por qué. En el PDF es una obra independiente que conserva su licencia, y el texto y el diseño del manual no derivan de ella. El colofón ya lo dice (R-4 del dictamen final de la web). Se mantiene esa línea y se deja claro que la GPL no la cubre (O-5). No hace falta ninguna «excepción de fuentes»: esa excepción sirve para fuentes con GPL que se incrustan en documentos, y aquí pasa lo contrario.

**El vídeo.** El MP4 **no puede** pasar a GPL. La GPL permite el uso comercial (§10, sin restricciones adicionales), y el dueño no tiene ese derecho sobre la voz (condiciones del plan gratuito de ElevenLabs). Si lo licenciara, concedería algo que no tiene. Se queda fuera, como hoy. Junto a la web GPL no da problemas: es un agregado (§5, último párrafo), un archivo independiente que solo se enlaza.

**Las cabeceras y la §7.** Quien añade términos de la §7 tiene que poner «in the relevant source files» el texto de esos términos o un aviso de dónde están (§7, párrafo cuarto). Si los términos (b) a (e) tienen que valer también para la web, y el dueño dijo «como la app», los archivos fuente de la rama llevan la cabecera y la rama lleva su `NOTICE` (O-4).

**Lo ya publicado de la web.** Las versiones anteriores de la web y del manual se publicaron con Apache-2.0 y siguen con esa licencia (O-11 del dictamen). El historial de `gh-pages` no se reescribe.

## 4. Las tres ramas antiguas

### 4.1 Hechos comprobados

| Rama | Punta | ¿En `main`? | Primera etiqueta que la contiene | ¿*Release* propia? | PR |
|---|---|---|---|---|---|
| `claude/seguridad-1.0.0` | `fae64ea` (23-10-2026, `versionName` 1.0.0) | Sí (`git merge-base --is-ancestor`, con la historia completa) | `v1.0.2` | No | #1, fusionado el 23-10-2026 (`a3b7a30`, mismo árbol `fa39352`) |
| `claude/seguridad-1.0.1` | `f959b86` (24-10-2026, `versionName` 1.0.1) | Sí | `v1.0.2` | No | #2, fusionado el 24-10-2026 (`a06ec79`, mismo árbol `9e4b5a5`) |
| `claude/seguridad-1.1.0` | `1f01e95` (24-10-2026) | Sí, es un *commit* de `main` | `v1.1.0` | No | Ninguno |

- **Las *releases* de GitHub empiezan en `v1.0.2`** (publicada el 26-10-2026 como «Seguridad 1.0.2»). No hay etiquetas ni *releases* `v1.0.0` ni `v1.0.1`.
- **Desde la creación hubo una licencia.** El repositorio es público desde que se creó (23-10-2026). `LICENSE` con Apache-2.0 llegó en `3d42191` (25-10-2026), y todas las etiquetas desde `v1.0.2` la llevan.
- **El periodo sin licencia.** Las puntas de las tres ramas son de antes de `3d42191`: su árbol no tiene `LICENSE`. Ese código fue visible unos dos días sin licencia, es decir, con todos los derechos reservados (art. 17 TRLPI). Es el mismo código que, ampliado, se publicó con Apache-2.0 en `v1.0.2` y `v1.1.0`.
- **Privacidad del dueño.** Los autores y *committers* de las tres ramas son la dirección `noreply` de GitHub del dueño, la del asistente y la de GitHub. Ninguna dirección personal, así que el borrado no es necesario por ese motivo.
- **No hay PR abiertos.** `gh api …/pulls?state=open` no devuelve ninguno.
- **Dos documentos antiguos las nombran:**
  - `docs/superpowers/specs/2026-10-23-seguridad-design.md:162,227` y `docs/superpowers/plans/2026-10-23-seguridad-1.0.0-extraccion.md:249`, como historia;
  - `docs/superpowers/handoff/sdd-2.0/final-audit-a.md:213`, con un `git show origin/claude/seguridad-1.0.0:…`, que tras el borrado se reproduce con `a3b7a30`, el mismo árbol.

### 4.2 Las opciones

- **Dejarlas.** Es posible y casi no tiene riesgo jurídico una vez que el `NOTICE` diga que todo lo anterior al cambio está disponible con Apache-2.0 (O-10). Pero siguen siendo tres entradas visibles con un árbol sin `LICENSE` que llevan a error.
- **Añadirles algo (un `LICENSE`).** No lo recomiendo. Crea *commits* nuevos en ramas cerradas y no cambia el árbol que ya se vio. Además, obliga a decidir qué licencia poner en una rama de antes del cambio y mezcla la historia. La frase del `NOTICE` resuelve lo mismo sin tocarlas.
- **Borrarlas.** **No se pierde nada.** Todos sus *commits* son alcanzables desde `main` y desde las etiquetas `v1.0.2` y `v1.1.0`, y GitHub conserva los de los PR #1 y #2 en sus referencias. Los riesgos:
  - se rompen los enlaces externos a la rama, si los hubiera;
  - se rompe el `git show origin/claude/…` del documento antiguo citado arriba.

  Las dos cosas se pueden deshacer: `git push origin <hash>:refs/heads/<rama>` o el botón «Restore branch» del PR.

**Dictamen: borrar las tres (O-9).** Las condiciones están en O-9.

## 5. Obligaciones (O-n)

**O-1. El bloque de la §7.** El `NOTICE` de Clavero lleva el texto del §2.2, igual que el de EgtKorin en `093ad8b` salvo el nombre. Sustituye al de O-4 del dictamen. Un test fija el bloque. Para la comparación con EgtKorin, ver R-1.

**O-2. La cabecera de los archivos.** Las dos líneas de O-5 del dictamen, byte a byte como en EgtKorin, en el estilo de comentario de cada lenguaje:
```
SPDX-License-Identifier: GPL-3.0-only
Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
```
Con las excepciones de O-5 del dictamen.

Se recuperan las menciones a la §7 que dependían de O-4 y que RP-16 había quitado:
- la nota de Clavero en Licencias (O-6 del dictamen: «Términos adicionales de la sección 7 en NOTICE.»);
- el `README.md:7` de O-10 («Los términos adicionales de su sección 7 y los avisos de terceros están en NOTICE»);
- el párrafo «Nombre» del README, que vuelve a citar el término (e).

El test de O-9 del dictamen vuelve a fijar que `NOTICE` **sí** contiene «Additional terms» y el bloque de O-1.

**O-3. Cuándo cambia la web.** La web y el manual pasan a GPL-3.0-only **el día en que el cambio de licencia se fusione en `main`**, no el día del *commit* en la rama. Ese día:
1. se fusiona el PR que lleva L-1 en `main`;
2. se fusiona el PR de `gh-pages` con O-4 a O-7.

La razón es que el pie y el colofón enlazan `main/LICENSE`. Antes de la fusión, ese enlace muestra Apache. Después, muestra la GPL.

**O-4. `LICENSE`, `NOTICE` y cabeceras en `gh-pages`.**
- `LICENSE`, en la raíz de la rama: el texto literal de la GPL-3.0, idéntico al de `main` (O-2 del dictamen). La rama es pública y es la forma en que se reparte la fuente de la web, así que tiene que llevar la licencia (§4).
- `NOTICE`, en la raíz de la rama, con:
  - una cabecera propia: «Clavero website and manual», «Copyright (C) 2026 Egt17baa», la declaración GPL-3.0-only y la renuncia a la garantía de O-3 del dictamen, con «the file LICENSE» y el enlace a la licencia;
  - la frase de las versiones anteriores de O-8;
  - el bloque de la §7 de O-1, **sin cambiar nada**, porque «the material written for Clavero» también cubre la web, y «the app's Appropriate Legal Notices» no estorba;
  - «Third-party material»: DejaVu Sans y DejaVu Sans Mono, incrustadas en el PDF con su licencia (dejavu-fonts.github.io/License.html), que no queda bajo la GPL; los contornos de Liberation Serif Bold del icono (SIL OFL 1.1, sin la fuente); que `docs/assets/icono.png` es una exportación del icono de la app, con su fuente vectorial en `main`, y que su dibujo queda sujeto al término (e); los iconos de Material Symbols con Apache-2.0, si hay alguno; y el vídeo (O-6).
- La cabecera de O-2 en los archivos fuente propios de la rama:
  - `scripts/**/*.mjs` y `.github/workflows/web.yml`, como comentario;
  - `fuentes/manual/manual.html`, `manual.css`, `fuentes/og/og.html`, `docs/index.html` y `docs/assets/web.css`, como comentario HTML o CSS.

  Excepción: **`docs/privacidad.html` no la lleva**, porque tiene que ser idéntica byte a byte a la de `main` y la política no está en la lista de O-5 del dictamen. `proceso/` es registro y no se toca. Si `check-web.mjs` o la CSP rechazan un comentario, se ajusta la comprobación, no la cabecera.

**O-5. Los textos de la licencia de la web y del manual.**
- **`docs/index.html:262`**, el pie:
  > «[Código en GitHub]. Textos, ilustraciones y código de esta web y del manual: GPL-3.0-only, como la app, con los términos adicionales de su sección 7 ([licencia] y [avisos]). Su código fuente, también el del manual en PDF, está en la rama `gh-pages` del repositorio. Hasta el [fecha de la fusión], esta web y el manual se publicaron con la licencia Apache-2.0.»

  [licencia] enlaza `…/blob/main/LICENSE` o `…/blob/gh-pages/LICENSE`, que son idénticos. [avisos] enlaza `…/blob/gh-pages/NOTICE`.
- **Junto a cada enlace de descarga del PDF** (`index.html:51`, `:206` y `:216`) basta una indicación en la sección del manual, cerca del botón (§6(d)):
  > «La fuente del manual (HTML, CSS y el script que genera el PDF) está en la carpeta `fuentes/manual/` de la rama `gh-pages`.»
- **`fuentes/manual/manual.html:1374`**, el colofón, se sustituye por:
  > «Textos, ilustraciones y código de esta web y del manual: GPL-3.0-only, como la app, con los términos adicionales de su sección 7 que están en NOTICE (licencia: github.com/Egt17baa/Seguridad/blob/main/LICENSE). La fuente de este PDF (su HTML, su CSS y el script que lo genera) está en las carpetas `fuentes/manual/` y `scripts/` de la rama `gh-pages` del repositorio, y su suma en `docs/manual/fuente.sha256`. Hasta el [fecha de la fusión], el manual se publicó con la licencia Apache-2.0.»

  La línea siguiente (`:1375`, DejaVu) pasa a decir:
  > «Las fuentes del PDF son DejaVu Sans y DejaVu Sans Mono, incrustadas según su licencia (dejavu-fonts.github.io/License.html), que no es la GPL.»

  Después se regenera el PDF y `fuente.sha256`, y `check-pdf.mjs` tiene que pasar.
- **`scripts/check-textos.mjs`:** `LINEA_R4` y el mensaje de `:525` pasan al texto nuevo, y se comprueba también la línea de la fuente del manual.
- **`README.md:33` de la rama:** «el pie dice que el vídeo no entra en la licencia de la web (GPL-3.0-only)».
- **Sin «© Todos los derechos reservados»** en la web ni en el manual. Contradiría la licencia (R-4 del dictamen inicial de la web).

**O-6. El vídeo y su póster.** El MP4 **queda fuera de la GPL** (§3.2). La línea del pie (`index.html:263`, `LINEA_LICENCIA_VIDEO`) cambia según lo que se haga con el póster:
- **Opción A (recomendada):** el póster y los subtítulos pasan a GPL-3.0-only. Entonces se copia la fuente del póster (`proceso/promo/fuentes/instalar.html` y lo que use) de `ccr-0aa27f95-u038cd-web` a `gh-pages`, en `fuentes/instalar/`, con su cabecera. El pie dice:
  > «El vídeo «Cómo instalarla» (el archivo MP4) no entra en esa licencia: su voz sintética se hizo con el plan gratuito de elevenlabs.io y sigue las condiciones de ese servicio. Su imagen de portada y sus subtítulos sí entran.»
- **Opción B:** el MP4, el póster y los subtítulos quedan fuera:
  > «El vídeo «Cómo instalarla», con su imagen de portada y sus subtítulos, no entra en esa licencia: su voz sintética se hizo con el plan gratuito de elevenlabs.io y sigue las condiciones de ese servicio.»

Lo decide el dueño. Mientras no decida, se aplica la B, que no exige traer ninguna fuente.

**O-7. La app en la web y en la política, el mismo día.** Sustituye en parte a O-14 del dictamen, que dejaba la política para la 3.0.
- **`docs/index.html:72`** pasa a decir:
  > «Clavero es una app para Android, gratis y de código abierto (GPL-3.0-only; las versiones hasta la 2.1.3, Apache-2.0), sin anuncios ni donaciones.»

  Es verdad ese día: la versión que se descarga, la 2.1.2, es Apache-2.0, y el código de `main`, GPL.
- **`docs/privacidad.html:25`** cambia **en el mismo PR de L-1**, con la fórmula de O-10 del dictamen: «su código es abierto (GPL-3.0-only; las versiones hasta la 2.1.3, Apache-2.0)». La fecha de «Última actualización» se pone el día de la fusión, y se copia a `gh-pages` el mismo día, idéntica byte a byte. Si no, el mismo sitio diría dos cosas distintas de la misma app (la portada «GPL», la política «Apache»), y ese día la política diría algo falso del código de `main`. El resto de los cambios de la política (el prefijo de la copia de la 3.0, RP-4 del director) siguen en la parte 7.
- La ficha de Google Play no cambia hasta que se publique allí una versión con GPL (Play es opcional desde la 3.0).

**O-8. Lo anterior de la web no se reescribe.** No se cambia el historial de `gh-pages` ni los registros de `proceso/`, que dicen «Apache-2.0» porque lo era. El `NOTICE` de la rama dice:
> «Versions of this website and manual published before [fecha de la fusión] (up to commit [hash de la última punta de `gh-pages` con Apache-2.0]) were released under the Apache License, Version 2.0, and remain available under it, except material marked with another licence, such as the video.»

**O-9. El borrado de las tres ramas.** Lo hace el dueño, o el controlador con su permiso expreso, y solo después de comprobar en ese momento:
1. que siguen en estas puntas (`git ls-remote origin refs/heads/claude/seguridad-*`): `fae64eaba7df133a87c6ce345be733bb72e6eefd` (1.0.0), `f959b86c9a4c93b876439d882101135144481a7a` (1.0.1) y `1f01e95b55d8dec5626b40726b2817630eaddf6c` (1.1.0);
2. que cada punta es antecesora de `origin/main` (`git merge-base --is-ancestor <hash> origin/main`, con la historia completa, no en un clon superficial) y está en una etiqueta (`git tag --contains <hash>`: `v1.0.2` y `v1.1.0`);
3. que no hay ningún PR abierto desde ellas.

Si alguna punta ha cambiado o falla una comprobación, esa rama no se borra y vuelve a mí. El borrado se apunta en `progress.md` con los tres *hashes*, para poder restaurarlas. No hace falta esperar al cambio de licencia, pero conviene hacerlo antes, o el mismo día, para que el repositorio no tenga ramas sin licencia cuando se anuncie la GPL. El ruleset «Proteger» no debería cubrir estas ramas; si las cubre, el dueño decide.

**O-10. La frase de lo anterior en el `NOTICE` de `main`** (sustituye al último párrafo de la cabecera de O-3 del dictamen). Cubre también los *commits* anteriores a `3d42191`, que nunca tuvieron licencia, y lo publicado en cualquier rama:

```
Everything published in this repository before [date of the merge], on any
branch, that is not marked with another licence, including every commit up to
and including commit [hash] (tag apache-2.0-final) and the releases
Seguridad 1.0.2 to 1.2.2 and Clavero 1.3.0 to 2.1.3, is available under the
Apache License, Version 2.0. The text of the Apache License 2.0, which also
applies to the Apache-licensed components listed below, is in
LICENSES/Apache-2.0.txt.
```

Esto **concede** la Apache-2.0 sobre lo que estuvo publicado sin licencia (las ramas antiguas y los *commits* de antes del 25-10-2026). El titular lo puede hacer, y así nada queda en un limbo aunque alguien guardara una copia de esas ramas. Se dice «is available», no «were released», porque esos *commits* no tenían licencia cuando se publicaron. Lo contrario sería afirmar un hecho falso (O-11 del dictamen).

Antes de rellenar las versiones, el implementador comprueba en las *releases* qué versiones se publicaron como «Seguridad» y cuáles como «Clavero» (el nombre cambió en la 1.3.0). La etiqueta `apache-2.0-final` sigue sin estar en `origin` (`git ls-remote --tags origin`, 19-12-2026). Tiene que estar antes de fusionar (O-3 del dictamen).

## 6. Recomendaciones (R-n)

- **R-1.** Un test de Clavero que fije el bloque de la §7 de O-1, y un script de comprobación (no un test de la CI, porque EgtKorin no se clona en la CI) que compare el bloque de Clavero con el de EgtKorin después de cambiar «Clavero» por «EgtKorin». Si EgtKorin cambia el suyo, se ve la diferencia y se decide.
- **R-2.** En el README, el párrafo «Nombre» de O-10 del dictamen, ajustado a (e):
  > «**Nombre.** La GPL no da derechos sobre el nombre «Clavero» ni sobre sus logos (término (e) de `NOTICE`), que incluyen el icono de la app, el actual y los anteriores. […el resto, igual…]»
- **R-3.** Una etiqueta anotada `web-apache-2.0-final` en la última punta de `gh-pages` con Apache-2.0, subida a `origin` antes de fusionar el PR de la web. `apache-2.0-final` solo marca `main`, y `gh-pages` no comparte historia con ella.
- **R-4.** Que la comprobación de cabeceras de L-2 (O-5 del dictamen y R-5) tenga una versión para `gh-pages` en `scripts/`, con las excepciones de O-4 (`privacidad.html`, `proceso/` y los binarios).
- **R-5.** Las otras ramas viejas de `origin` (`ccr-*` ya fusionadas) tienen `LICENSE` con Apache-2.0 y no plantean el problema de las tres. Su limpieza es una cuestión de orden, no jurídica. Si el dueño la quiere, se aplica el mismo criterio de O-9: que estén en `main` o en una etiqueta, y apuntar los *hashes*.
- **R-6.** Los documentos antiguos que nombran las ramas no se reescriben, porque son historia. Si se quiere, una nota en `final-audit-a.md:213` con el *hash* equivalente (`a3b7a30`).

## 7. Textos para la revisión final del Abogado Digital

- El `NOTICE` de `main` con la cabecera, O-10 y el bloque de O-1, con los corchetes rellenados.
- El `LICENSE` y el `NOTICE` de `gh-pages` (O-4 y O-8).
- El pie de la web, la línea de la fuente del manual, la línea del vídeo y `index.html:72` (O-5 a O-7).
- El colofón del manual y el PDF regenerado (`pdftotext` y `pdffonts`).
- `docs/privacidad.html:25`, con su fecha (O-7).
- El párrafo «Nombre» del README (R-2).
- La línea de `progress.md` con el borrado de las ramas y sus *hashes* (O-9).
