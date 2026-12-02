# Web de Clavero y manual en PDF: visto bueno final del Abogado Digital

- **Fecha de referencia:** 2-12-2026.
- **Objeto:** la rama `ccr-0aa27f95-u038cd-web` en `5267dec` (`docs/index.html`, `fuentes/manual/manual.html` y `docs/manual/clavero-manual.pdf`, `README.md`, `proceso/registro.md`) y la rama `ccr-0aa27f95-u038cd-politica` en `256beeb` (`docs/privacidad.html`, `README.md`, `docs/PUBLICAR.md`, `PublishedTextsTest.kt`, `CLAUDE.md`). Es la revisión final del punto 4 de `CLAUDE.md`, después de `proceso/abogado-inicio.md`.
- **Skills:** `despacho-digital` (método). Los criterios de `privacidad-proteccion-datos`, `propiedad-intelectual-ia` y `regulacion-digital-ue` son los mismos del dictamen inicial y no han cambiado.
- **Hechos que doy por ciertos:** los del encargo y los del dictamen inicial, §1:
  - el autor es un particular con el seudónimo Egt17baa, residente en España, sin ánimo de lucro, sin anuncios ni donaciones; la app es Apache-2.0 y no recibe datos;
  - la 2.1.2 está publicada solo en GitHub Releases, no en Google Play;
  - la web es estática, en GitHub Pages, sin scripts, cookies, analítica ni recursos de terceros;
  - los nombres de otras apps van en el capítulo 7 con la opción (a);
  - se publica sin la búsqueda de anterioridades (R-5 inicial), con el riesgo aceptado por el dueño.

  Si alguno de estos hechos cambia (dominio propio, analítica, formulario, donaciones, Google Play), este visto bueno no vale para lo que cambie.

## 1. Conclusión

**Se puede publicar, con cambios.**

**Cómo quedan las condiciones del dictamen inicial:**

- **O-1 (la política dice qué pasa en la web).** El apartado «Esta web» existe (`clavero-politica/docs/privacidad.html:63-64`), y la web lo enlaza (`docs/index.html:73` y `:227`).
- **O-2 (frases ciertas).**
  - Dice «sin nube propia» (`index.html:9`, `:15` y `:47`; la portada del manual).
  - Dice «Lo que guardas se queda cifrado en tu móvil; solo sale lo que tú decides sacar…» (`index.html:72`).
  - No hay ninguna promesa de futuro.
- **O-3 (revisiones del propio proyecto).**
  - El aviso «Clavero no ha pasado una auditoría de seguridad independiente…» está a la vista, fuera del desplegable (`index.html:143`), y se repite en los capítulos 2 y 15 del manual.
  - Solo se enlazan los informes de la 2.x, y cada enlace dice «hecha por el propio proyecto» (`index.html:125-127`).
  - No se enlaza el informe de la 1.2.0 y no aparece «Cloudflare» en la web ni en el manual.
- **O-4 (lo que protege y lo que no).**
  - «Cómo la protege» y «Lo que no puede hacer» están al mismo nivel (`index.html:107-141`).
  - La excepción del bloqueo está escrita (`:114`).
  - La conexión única se describe con el alcance de la política (`:112`).
  - La huella del certificado está entera (`:171`) y coincide con `746398ea…9df9e`.
  - Pone «Android 8.0 o posterior».
  - El capítulo 15 repite la lista de límites, palabra por palabra.
- **O-5 (el PDF).** Lo comprobé con `pdfinfo` y `pdffonts`:
  - no lleva JavaScript, formularios ni metadatos propios, y no tiene autor;
  - su título es «Clavero: manual de la 2.1.2»;
  - la única fuente es DejaVu (Sans, Sans-Bold y Sans Mono), incrustada en subconjunto;
  - las rutas locales las comprueba `check-pdf`.
- **O-6 (ningún logotipo ajeno).** No hay logotipos ajenos, no se nombra Google Play y la web no sugiere que la app esté allí.
- **O-7 (ilustraciones).**
  - Cada ilustración lleva su rótulo, en la web y en el manual.
  - Los datos son inventados: `ana@example.com` y una tarjeta «···· 0000».
- **O-8 (accesibilidad).** Ningún texto dice «accesible», «WCAG» ni «AA». La frase del contraste se trata en la pregunta 6.
- **Pregunta 1, opción (a).** Se cumplen las ocho condiciones (§4.1).
- **R-1, R-3, R-4, R-6 y R-7 del dictamen inicial:** aplicadas (pie de la web y colofón del manual).

**Lo que falta:** solo el orden de publicación y la fecha (O-1 y O-2). Lo que propongo en las recomendaciones (R-1 a R-6) son mejoras. Ninguna impide publicar.

**Riesgo de marcas.** El dueño decidió publicar sin buscar anterioridades del logo y del nombre (R-5 inicial). Ese riesgo de la Ley 17/2001 de Marcas y del Reglamento (UE) 2017/1001 sigue en pie. La web da más exposición al nombre y al logo, pero el riesgo no pasa a ser obligatorio mientras no haya registro ni Google Play. Recomiendo hacer la búsqueda antes de cualquiera de esos dos pasos.

## 2. Obligaciones (O-n)

### O-1. La web no se publica antes que su política

**Fundamento.** Art. 5.1.a RGPD (transparencia), arts. 5 y 7 de la Ley 3/1991 (veracidad) y la regla de veracidad del proyecto.

**Dónde.** `docs/index.html:73` dice «Esta web no usa cookies ni analítica… Lo cuenta la política de privacidad», y `:227` enlaza `privacidad.html`. Pero la copia de `gh-pages` en `5267dec` (`docs/privacidad.html`) **todavía no tiene** el apartado «Esta web» (`diff` con `clavero-politica/docs/privacidad.html`: faltan las líneas 63-65). Si la web se publicara así, enlazaría una política que no dice lo que la página asegura.

**Cambio.** No cambia ningún texto. El orden que ya prevé el README de la rama se cumple sin excepciones:
1. Se fusiona el PR de `main` con «Esta web» y la fecha nueva.
2. Ese mismo día se copia `docs/privacidad.html` a `gh-pages`, idéntica.
3. Solo después se fusiona la web.

`comprobarOrden` y `check-textos` lo vigilan. No se fuerza ni se salta.

### O-2. La fecha de la política, el día de la fusión

**Fundamento.** Art. 5.1.a RGPD; O-1 del dictamen inicial; O-7 de `abogado-2.1.2-inicio.md`.

**Dónde.** `clavero-politica/docs/privacidad.html:22`, que hoy dice «Última actualización: 1 de diciembre de 2026.».

**Cambio.** El día de la fusión en `main`, se pone «Última actualización: <día> de diciembre de 2026.» con la fecha real. La copia de `gh-pages` lleva la misma fecha.

## 3. Recomendaciones (R-n)

Ninguna toca las cadenas fijadas en `PublishedTextsTest.thePolicySaysWhatTheWebDoes`, en `POLITICA_DE_LA_WEB` (`scripts/check-textos.mjs:24`), en `LINEA_R3` (`:51`) ni en `LINEA_MARCAS_APPS` (`:201`). Si se aplica R-1 o R-2, la política cambia en `main` y se copia idéntica a `gh-pages`, como dice O-1.

### R-1. Citar la fuente de «por motivos de seguridad» y quitar «Como en cualquier servidor web» (pregunta 3)

**Fundamento.** Art. 5.1.a RGPD (transparencia), arts. 5 y 7 de la Ley 3/1991 y la regla de veracidad.

**Problema.**
- «Por motivos de seguridad» sale de la página de GitHub Pages («About GitHub Pages», «Data collection»: *"the visitor's IP address is logged and stored for security purposes"*). Hoy enlazamos solo la declaración general de privacidad, que no menciona Pages.
- «Como en cualquier servidor web» generaliza sobre servidores ajenos, y eso no se puede comprobar. No es falso sobre Clavero ni engaña, pero sobra.

**Dónde.** `clavero-politica/docs/privacidad.html:64`.

**Sustituir:**
> Como en cualquier servidor web, GitHub registra la dirección IP de cada visita por motivos de seguridad y la trata según su propia declaración de privacidad (`<a href="https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement">docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement</a>`).

**por:**
> GitHub registra la dirección IP de cada visita por motivos de seguridad, como dice su documentación de GitHub Pages (`<a href="https://docs.github.com/en/pages/getting-started-with-github-pages/about-github-pages">docs.github.com/en/pages/getting-started-with-github-pages/about-github-pages</a>`), y la trata según su propia declaración de privacidad (`<a href="https://docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement">docs.github.com/en/site-policy/privacy-policies/github-general-privacy-statement</a>`).

La frase parecida del apartado de Have I Been Pwned («Como en cualquier conexión, ese servicio y tu proveedor de red ven la dirección IP», `:61`) **se queda**: es cierta por cómo funciona la red, sin ninguna generalización.

### R-2. La línea de la cabecera de la política nombra también la web

**Fundamento.** Art. 5.1.a RGPD: el ámbito de la política tiene que estar claro, y ahora cubre también la web.

**Dónde.** `clavero-politica/docs/privacidad.html:22`.

**Sustituir:**
> App Android «Clavero», antes «Seguridad» (`<code>io.github.egt17baa.seguridad</code>`). Última actualización: …

**por:**
> App Android «Clavero», antes «Seguridad» (`<code>io.github.egt17baa.seguridad</code>`), y su web. Última actualización: …

Antes, hay que comprobar que ningún test fija esta línea entera. Busqué «App Android «Clavero»» en `app/src/test` y no salió nada.

### R-3. Una línea para las demás marcas que se citan (pregunta 1)

**Fundamento.** Art. 37.1 de la Ley 17/2001 y art. 14.1 RMUE (uso descriptivo leal). Esta línea no es obligatoria; aclara que no hay relación con esas marcas, como pedía la R-3 inicial para todas las que salieran.

**Dónde.**
- En `docs/index.html`, una línea nueva después de `:229`, sin tocar la de `LINEA_R3`.
- En `fuentes/manual/manual.html`, una línea nueva después de `:1375`. Después se regenera el PDF.

**Texto:**
> Los demás nombres de productos y servicios que se citan, como Windows, macOS, Linux o Have I Been Pwned, son de sus titulares y se nombran solo para explicar cómo se usa Clavero.

La línea no nombra «Apple» ni ninguna app de `ImportTexts.kt`, así que no choca con la comprobación de los nombres del colofón (`check-textos.mjs:252-254`).

### R-4. La licencia de la fuente incrustada, en el colofón

**Fundamento.** TRLPI y la regla de licencias del proyecto. El colofón dice que «Textos, ilustraciones y código… [son] Apache-2.0», pero el PDF lleva incrustada DejaVu Sans, que tiene su propia licencia (Bitstream Vera, más los cambios de DejaVu). Nombrarla evita que se lea la Apache-2.0 como si cubriera también la fuente.

**Dónde.** `fuentes/manual/manual.html`, una línea nueva después de `:1374` (la de la licencia). Después se regenera el PDF.

**Texto:**
> La fuente del PDF es DejaVu Sans, incrustada según su licencia (dejavu-fonts.github.io/License.html).

El enlace tiene que pasar la comprobación de `/URI` de `check-pdf`, que solo admite el sitio y el repositorio. Si no la pasa, se escribe como texto, sin enlace.

### R-5. La pregunta frecuente «¿Y si olvido la contraseña maestra?», igual que el capítulo 15

**Fundamento.** Art. 7 de la Ley 3/1991 (omisión) y la regla de veracidad. Hoy la web dice «Nadie puede recuperar lo guardado» sin más. El capítulo 15 dice, y es cierto, que con una huella que todavía funciona se puede poner una maestra nueva y no perder nada. Callarlo en la web puede llevar a alguien a borrar la bóveda sin necesidad.

**Dónde.** `docs/index.html:208`. No toco la lista de límites (`:134`), que está fijada igual que en el capítulo 15.

**Sustituir:**
> Nadie puede recuperar lo guardado, tampoco el autor. Elige una que recuerdes y, si la apuntas, guárdala en un sitio que solo tú conozcas.

**por:**
> Nadie puede recuperarla, tampoco el autor. Si aún abres la bóveda con tu huella, pon una nueva enseguida (manual, capítulo 15). Si no, lo guardado solo se recupera con una copia y la contraseña con la que se hizo. Elige una que recuerdes y, si la apuntas, guárdala en un sitio que solo tú conozcas.

### R-6. El ejemplo de la vista previa de Aspecto, con un dominio reservado (próxima versión de la app; pregunta 4)

**Fundamento.** Mi O-7 inicial (datos de ejemplo con dominios reservados por la RFC 2606 y la RFC 6761) y el art. 34 de la Ley 17/2001. `ejemplo.com` es un dominio registrado por un tercero. Lo que hace la app es mostrar ese texto, sin enlazarlo ni conectarse a él, así que el riesgo es mínimo y no bloquea nada.

**Dónde.** `Seguridad/app/src/main/java/app/seguridad/ui/screens/AppearanceScreen.kt:130`.

**Cambio, en la próxima versión que toque textos:**
- `internal const val PREVIEW_LINE = "usuario@ejemplo.com"` pasa a ser `internal const val PREVIEW_LINE = "usuario@example.com"`.
- Se actualizan los tests que la fijen.
- Se apunta en los textos de esa versión para el Abogado.

## 4. Respuestas a las preguntas

### 4.1. Opción (a) del capítulo 7: se cumplen las ocho condiciones

1. **Solo en el capítulo 7** (`manual.html:546-637`) y en las líneas de marcas del colofón. `check-textos` lo comprueba.
2. **Los mismos nombres que la pantalla de importar.** Son nueve: Chrome, Edge, Brave, Gestor de contraseñas de Google, Firefox, Apple, Bitwarden, Aegis, 2FAS y Google Authenticator. Están escritos igual que en `ImportTexts.kt` (líneas 55, 68, 69, 95 y 239).
3. **La línea de marcas** está al principio del capítulo (`:547`) y en el colofón (`:1376`).
4. **Sin logotipos, capturas ni comparaciones.** El «como el TXT de Aegis» de la línea `:556` es un ejemplo, no una comparación.
5. **Los pasos, en general.** «En los ajustes de esa app, busca la opción de exportar…», más «Los menús de cada app cambian con sus versiones… mira la ayuda oficial… Este manual no describe sus pantallas». Los rótulos de Bitwarden y lo que se dice de Google Authenticator son indicaciones funcionales breves, las mismas de `ImportTexts.kt`, con sus fuentes del 8-11-2026. No copian texto de ayuda ajeno (arts. 10 y 17 TRLPI).
6. **Los avisos de siempre:** «sin cifrar» solo si se exportó sin contraseña, y la oferta de quitar el archivo con sus límites.
7. **Google Play:** no hay ficha.
8. **`CLAUDE.md`** recoge la ampliación de la regla de los nombres (commit `256beeb`).

### 4.2. Las preguntas 1 a 7

**1. Las marcas fuera del capítulo 7.** Las menciones como están bastan.
- Windows, macOS y Linux solo dicen en qué sistema se escribe una orden, y Have I Been Pwned / Pwned Passwords nombra el servicio que la app usa de verdad.
- Es un uso descriptivo y necesario (art. 37.1.b y c de la Ley 17/2001; art. 14.1.b y c RMUE), sin logotipos ni ninguna sugerencia de relación.
- La línea de R-3 es una mejora, no una obligación.
- La línea de `LINEA_R3` no se toca.

**2. «no tenemos acceso a esos registros».** Se mantiene.
- Toda la política usa la primera persona del plural: «Qué datos recogemos», «No recibimos…», «Nosotros no recibimos nada de esa consulta», «Como no tratamos…».
- Y «Quién la desarrolla» deja claro que es un particular con seudónimo y sin empresa.
- Cambiar solo esta frase rompería la coherencia del texto, sin ganar nada en transparencia.
- Por eso no cambian las cadenas de `PublishedTextsTest` ni las de `check-textos`.

**3. La fuente de «por motivos de seguridad» y la frase «Como en cualquier servidor web».**
- Sí, conviene enlazar también la página de GitHub Pages, que es de donde sale la frase.
- «Como en cualquier servidor web» es una generalización que no se puede comprobar: se quita.
- El texto exacto está en R-1. Es una recomendación, porque la afirmación sobre GitHub es cierta y está documentada.

**4. `usuario@ejemplo.com` en Aspecto.** Sí, que cambie en la próxima versión que toque textos (R-6). No bloquea esta publicación.

**5. «Hecho por Egt17baa (seudónimo).» en la portada.** Está bien.
- El autor puede divulgar su obra con seudónimo (art. 14.2 TRLPI), y el seudónimo lo identifica (art. 6.2 TRLPI).
- Coincide con la política y con el pie de la web.
- Como la web no es una actividad económica, el art. 10 de la LSSI no se aplica y no exige más datos (dictamen inicial, §3).

**6. La frase del contraste en el capítulo 14.** Es aceptable con mi O-8.
- Va entre comillas como texto de la app y describe un comportamiento, no una conformidad: no dice «accesible», «WCAG» ni «garantizado».
- Lo que dice es cierto. `ui/theme/Palettes.kt:326` corrige cada color de texto hasta 4.5:1 (7:1 en «Alto contraste»), y `Theme.kt:26` lo documenta.
- Además, el capítulo la matiza con «Si te cuesta leer algo, prueba «Sólido» o «Alto contraste»».
- Sería una promesa si se convirtiera en «el contraste está garantizado» o en una mención a WCAG.

**7. La huella permite poner una maestra nueva sin conocer la anterior.** No veo ningún problema en publicarlo; al contrario, conviene.
- Es cierto: la pantalla de cambio solo pide «Nueva contraseña maestra» (`VaultBackup.kt:134`).
- Callar un límite de seguridad que importa para decidir si activar la huella sería una omisión engañosa (art. 7 de la Ley 3/1991).
- El código es abierto, así que no revela nada que un atacante no pueda leer.
- El capítulo 15 lo trata bien: como límite, con la salida («desactiva la huella»), y como forma de recuperarse, con sus condiciones (7 días, el reloj, una huella nueva).
- R-5 lleva lo mismo a la pregunta frecuente de la web.

## 5. Qué comprobé y qué no

**Comprobé:**
- Todo `docs/index.html`, línea a línea.
- El manual entero, desde `pdftotext` del PDF publicado y desde la fuente HTML (portada, índice, capítulos 1 a 16, glosario y colofón), con más atención a los capítulos 7, 11, 14 y 15.
- `README.md` y `proceso/registro.md` de la rama de la web.
- `git show 256beeb`: la política, el README, `PUBLICAR.md`, `PublishedTextsTest` y `CLAUDE.md`.
- La política entera, en su texto visible.
- Los metadatos y las fuentes del PDF (`pdfinfo` y `pdffonts`): solo título, sin JavaScript ni formularios, y solo DejaVu.
- Los nombres de otras apps contra `ImportTexts.kt`.
- Las cadenas fijadas en `check-textos.mjs` y en `PublishedTextsTest`.
- La diferencia entre la copia de la política de `gh-pages` y la de `main` (O-1).
- En el código: `Palettes.kt:326` y `Theme.kt:26` (contraste); `VaultBackup.kt:134` (cambio de la maestra); `AppearanceScreen.kt:114`, `:120` y `:130`.
- **En la red, hoy (2-12-2026)** pude leer las dos páginas de GitHub:
  - «About GitHub Pages», sección «Data collection»: *"When a GitHub Pages site is visited, the visitor's IP address is logged and stored for security purposes… regardless of whether the visitor has signed into GitHub or not"*. Coincide con la nota del 1-12-2026.
  - «GitHub General Privacy Statement», con fecha de efecto 27-4-2026: GitHub recoge datos de uso como la dirección IP y no menciona Pages. Nombra como responsables a «GitHub, Inc. or GitHub B.V.», sin decir cuál lo es para el EEE. Por eso no recomiendo nombrar al responsable más allá de «GitHub, Inc. (Estados Unidos)» como prestador del servicio, que es cierto.

**No comprobé:**
- En vivo, que `*.github.io` no ponga cookies. Me apoyo en `check-web`, que lo comprueba en local, y en la documentación de GitHub.
- Que los rótulos de Bitwarden en español («Protegida con contraseña», «Cuenta restringida») sean los de su versión actual. Son los de `ImportTexts.kt`, y el manual remite a la ayuda oficial.
- La exactitud técnica de cada paso del manual frente al código. Eso es de `experto-seguridad-cripto` y del Ingeniero Móvil Senior; me apoyo en la revisión de veracidad hecha.
- Las referencias normativas en EUR-Lex o BOE: son las del dictamen inicial, sin cambios. Lo que allí quedó «pendiente de verificar vigencia» (Francia y el Decreto 2007-663) sigue igual.
- No ejecuté ninguna prueba y no edité nada.

## Textos para el Abogado Digital (revisión final)

Si se aplican R-1 a R-5, vuelven a mí solo para confirmar que el texto coincide con el propuesto: la política (`privacidad.html:22` y `:64`), el pie de la web y su FAQ (`index.html:208` y la línea nueva tras `:229`) y el colofón (dos líneas nuevas), con el PDF regenerado. Aplicar R-6, en la próxima versión, se apunta en los textos de esa versión.
