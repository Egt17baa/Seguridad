# Web de Clavero, «Descarga directa» y «Cómo instalarla»: revisión de `experto-seguridad-cripto`

Fecha: 3-12-2026. Rama: `ccr-5066a9d8-e0t3z9-instalar`. Revisa la §7 de `proceso/instalar/diseño.md`, con `docs/index.html` (la web actual) y el guion `proceso/promo/guiones/instalar.txt` de la rama `ccr-0aa27f95-u038cd-web`. Solo revisión de diseño: no hay código ni archivos nuevos que mirar todavía.

**Alcance y modelo de amenaza.** Activo: que la persona instale el APK que publicó el autor y deje el móvil tan protegido como estaba. Atacantes: (a) quien cambie el APK en el camino o en un espejo; (b) quien tome la cuenta de GitHub y cambie los archivos de una *release*; (c) otra web o archivo malicioso que la persona abra mientras tiene apagada la protección de la marca o concedido «Permitir de esta fuente»; (d) la propia web, si cargara algo de fuera. No se protege frente a un móvil ya comprometido (lo dice la web, `docs/index.html:135`). Lo que no se ha podido comprobar en el móvil ni en la red va marcado «a comprobar».

## Resumen

| Id | Severidad | Hallazgo | Dónde |
|---|---|---|---|
| S-1 | Media | El paso 3 no acota la ventana con la protección apagada (orden de los pasos, nada más mientras tanto) | `diseño.md:67`, guion línea 4 |
| S-2 | Media | Quitar «Permitir de esta fuente» va como «si quieres»: es el riesgo que más dura | `diseño.md:69`, guion línea 6 |
| S-3 | Media | Falta qué hacer si Play Protect dice que la app es dañina | `diseño.md:68`, guion línea 5 |
| S-4 | Baja | «Comprueba la suma antes de instalar» no se puede hacer en un móvil sin Clavero; y la suma no prueba quién hizo el APK | `diseño.md:71`, `index.html:161` |
| S-5 | Baja | «Protección avanzada» se confunde con la del propio Android, que no hay que apagar | `diseño.md:67` |
| S-6 | Baja | URL fijas por versión: archivos de la *release* que se pueden sustituir y enlaces que se quedan viejos o dan 404 | `diseño.md:43,53-54` |
| S-7 | Baja | Metadatos y fotogramas del vídeo y del póster (privacidad del dueño) | `diseño.md:61-62` |
| S-8 | Info | CSP: `media-src 'self'` es el mínimo correcto | `index.html:6`, `scripts/check-textos.mjs:43-44,111` |
| S-9 | Info | Atributos del `<video>`, tipo MIME y peticiones `Range` en Pages | `diseño.md:61,79` |
| S-10 | Info | La firma depende de la misma cuenta de GitHub que el APK y la web | `index.html:167-171`; CLAUDE.md, C-3 |
| S-11 | Info | La verificación de desarrolladores de Android (2026-2027) puede cambiar estos pasos | — |

## Hallazgos

### S-1 [Media] El paso 3 no acota la ventana con la protección apagada

- **Dónde:** `proceso/instalar/diseño.md:67`; guion, línea 4 («Apágala solo para instalar»).
- **Qué pasa:** el consejo es correcto en su intención («solo para instalar» y «vuelve a encenderla», `diseño.md:29,69`), pero no dice *cuándo* apagarla ni qué no hacer mientras tanto. Tal como está, se apaga antes de saber si hace falta (el paso 3 va antes de «Instalar») y no avisa de que, mientras está apagada, cualquier APK que se abra puede instalarse con un toque.
- **Impacto:** mientras la protección de la marca está apagada y la fuente tiene permiso, el único filtro es Play Protect (si está activo) y el toque de la persona. Un enlace o un archivo que llegue en ese rato (mensajería, otra pestaña) se instala sin el aviso de la marca. La probabilidad es baja porque la ventana es corta, pero el olvido de volver a encenderla la hace indefinida.
- **Corrección (orden que reduce el riesgo):** 1) descargar y, si se puede, comprobar la suma; 2) dar el permiso de la fuente; 3) apagar la protección **solo si Android no deja instalar**, justo antes de tocar «Instalar»; 4) no abrir ni instalar nada más mientras tanto; 5) encenderla y quitar el permiso **en cuanto termine**, antes de abrir Clavero. Texto exacto, abajo («Los cinco pasos propuestos»).
- **Referencia:** OWASP MASTG, MASVS-RESILIENCE (contexto: instalación lateral); CWE-1188 (estado inseguro por defecto, aquí dejado por el usuario).

### S-2 [Media] Quitar el permiso de la fuente debe ser recomendado, no «si quieres»

- **Dónde:** `diseño.md:69` («y, si quieres, quita el permiso que diste»); guion, línea 6.
- **Qué pasa:** el permiso «Permitir de esta fuente» (`REQUEST_INSTALL_PACKAGES` concedido a una app: el navegador o el gestor de archivos) **no caduca**. La protección de la marca la vuelve a encender el paso 5; el permiso, no.
- **Impacto:** semanas después, un APK que esa app descargue o abra (una web engañosa, un adjunto) se puede instalar con el diálogo normal, sin volver a pasar por «Ajustes». Es el riesgo que más dura de todo el proceso, más que la protección apagada.
- **Corrección:** recomendarlo sin «si quieres», decir **a qué app** se le quita (la que abrió el APK, que puede ser el gestor de archivos y no el navegador) y cómo encontrarlo sin inventar rutas de marca: buscar «Instalar apps desconocidas» en Ajustes. Añadir que con cada actualización se vuelve a dar: es el coste, y es pequeño. El guion (línea 6) y el audio del vídeo dicen «si quieres»: o se rehace esa frase del vídeo, o la web dice el texto más estricto y el vídeo queda como ilustración (decisión del dueño; mi recomendación es rehacer esa frase para que no se contradigan).
- **Referencia:** Android, «Install unknown apps» (permiso por app desde Android 8.0); MASVS-PLATFORM.

### S-3 [Media] Falta qué hacer si Play Protect avisa de que es dañina

- **Dónde:** `diseño.md:68`; guion, línea 5 («toca Analizar app y, cuando termine, Instalar»).
- **Qué pasa:** el texto da por hecho que el análisis sale bien y lleva a «Instalar». Con un APK cambiado (atacante (a) o (b)), Play Protect es la única comprobación que la persona ve en el móvil, y el texto le enseña a tocar «Instalar» después de todos modos.
- **Corrección:** «Si no encuentra nada, toca «Instalar». Si dice que la app es dañina, no la instales, borra el archivo y descárgalo otra vez desde esta web.» Y no proponer nunca «Instalar de todos modos» si el aviso es de app dañina (sí es normal que avise de que la app es desconocida o poco descargada; eso no es un hallazgo de malware). A comprobar por el dueño en el móvil el texto exacto de los botones de Play Protect en Android 13 a 16.
- **Referencia:** Google Play Protect, «Escaneo de apps instaladas desde fuera de Play» (comportamiento con fecha: verificar).

### S-4 [Baja] La comprobación de la suma: cuándo se puede hacer y qué prueba

- **Dónde:** `diseño.md:71` («antes de instalar, comprueba la suma»), `docs/index.html:156,161,165`; guion, línea 7.
- **Qué pasa, dos cosas:**
  1. *Comprobarla ANTES de apagar la protección* es el orden correcto, pero en un móvil sin Clavero no hay manera integrada de calcular un SHA-256: la web solo ofrece Windows, macOS/Linux o «un móvil que ya tiene Clavero» (`index.html:163-165`). Para la primera instalación desde el móvil, el paso es imposible tal como se escribe; un texto que lo exige sin dar cómo empuja a saltárselo sin saberlo, o a buscar una app de hashes cualquiera (otro APK más, justo con la protección relajada).
  2. El `.sha256` viene del mismo sitio que el APK (`github.com/…/releases/download/…`). Solo prueba que la descarga llegó entera y que es lo que hay publicado en esa *release*; si alguien cambia los dos archivos en GitHub, coinciden. La web lo dice bien («llegó entero y coincide con lo publicado en GitHub», `index.html:161`), pero el apartado nuevo y el botón directo pueden hacer creer que la suma es una prueba de autenticidad. Lo que no se falsifica sin la clave de firma es la firma (`index.html:167-171`).
- **Corrección:** decir «si puedes» y «desde un ordenador», y no pedirla en el móvil; añadir una frase sobre lo que la suma no prueba. Textos exactos en el paso 1 y en «Cómo comprobar la descarga», abajo. No recomendar ninguna app de hashes de terceros.
- **Referencia:** NIST SP 800-107 (uso de hashes para integridad, no para autenticidad sin un canal aparte); OWASP ASVS 5.0, V10 (integridad de lo que se descarga).

### S-5 [Baja] «Protección avanzada»: la de la marca no es la de Android

- **Dónde:** `diseño.md:67` (ruta de Honor «Protección avanzada → Protección del dispositivo»).
- **Qué pasa:** Android 16 tiene su propio modo «Protección avanzada» (para personas con un riesgo especial: periodistas, activistas), que entre otras cosas impide instalar apps de fuera de las tiendas. Se llama igual que el menú de Honor. Quien lo tenga activo y lea «Protección avanzada… apágala» puede apagar el de Android, que es justo lo que no debe hacer alguien en su situación. A comprobar por el dueño: el nombre en español en su versión de Android y si su Honor lo muestra en el mismo menú.
- **Corrección:** una línea bajo los pasos: «Si activaste la Protección avanzada del propio Android, no la apagues para instalar Clavero.» Y mantener la ruta completa de Honor (hasta «Protección del dispositivo»), que es lo que la distingue. No se inventan rutas de otras marcas (`diseño.md:23`).

### S-6 [Baja] URL fijas por versión

- **Dónde:** `diseño.md:43,53-54`; hoy `docs/index.html:151` enlaza a `releases/latest`.
- **Qué pasa y qué riesgo tiene:**
  1. **Sustitución de archivos:** el enlace fijo apunta a un nombre, no a un contenido. Si alguien con acceso a la cuenta borra y vuelve a subir `Clavero-vX.Y.Z.apk` y su `.sha256` en la misma *release*, el enlace de la web sirve lo nuevo. No es peor que hoy (`releases/latest` tiene el mismo problema), pero el botón directo quita el último momento en que la persona veía la página de la *release*. Mitigación de GitHub: las *releases* inmutables (*immutable releases*), que impiden cambiar los archivos y la etiqueta de una *release* publicada y añaden una atestación. Recomendado al dueño, para las siguientes *releases* (no cambia la app ni la CI; es un ajuste del repositorio; a comprobar en su panel, la función tiene fecha).
  2. **Enlace viejo o roto:** si la web queda con la versión anterior, baja un APK viejo (sin los arreglos); si la etiqueta se mueve o se borra, da 404. `comprobarVersionWeb` (`scripts/check-textos.mjs:166-183`) ya exige que la versión del texto y de los enlaces sea la `versionName` de `main`; falta que exista de verdad. Recomendado: en «Con cada versión de la app» (README de esta rama, paso 2), comprobar los dos enlaces con `curl -sIL <url> | grep -iE '^(HTTP|content-disposition|content-length)'` (200 y `attachment`) antes de fusionar. Ojo con la etiqueta `V2.1.0` en mayúscula que sigue pendiente de borrar: las URL distinguen mayúsculas.
  3. La redirección a `release-assets.githubusercontent.com` (u otro host de GitHub) no afecta a la CSP: es una navegación, no un recurso de la página. `rel="noopener noreferrer"` y el `<meta name="referrer" content="no-referrer">` (`index.html:7`) ya evitan el *Referer*. No añadir `download` (lo ignora el navegador entre orígenes, `diseño.md:57`): correcto.
- **Referencia:** OWASP Top 10 2025, A08 (fallos de integridad del software y de los datos); SLSA, procedencia de artefactos.

### S-7 [Baja] Privacidad en el vídeo y en el póster

- **Dónde:** `diseño.md:61-62` (recompresión del MP4 y fotograma del póster).
- **Qué pasa:** un MP4 grabado o editado lleva metadatos (fecha de creación, programa, a veces el dispositivo o la ruta del proyecto), y un PNG puede llevar `tEXt`/`eXIf`. Además, los fotogramas pueden enseñar la barra de estado (hora, operador, notificaciones), el modelo exacto del móvil o un número de compilación. La regla «Privacidad del dueño» de CLAUDE.md prohíbe publicar el modelo de su móvil. El ejemplo de Honor ya deja ver la marca (decisión del dueño, que la eligió; no el modelo).
- **Corrección:** al recomprimir, `ffmpeg … -map_metadata -1 -map_chapters -1 -movflags +faststart` (el `faststart` además permite empezar a reproducir sin bajar el archivo entero); póster sin fragmentos de metadatos (`exiftool -all=` o re-guardarlo); comprobar con `ffprobe -show_format -show_streams` y `exiftool` que no queda nada. Repasar los fotogramas buscando modelo, número de compilación, nombres o notificaciones. Que `check-textos` compruebe el tope de 5 MB (`diseño.md:78`) está bien; podría comprobar también que el MP4 no tiene la etiqueta `creation_time` (opcional).

### S-8 [Info] CSP: `media-src 'self'` es el mínimo correcto

- **Dónde:** `docs/index.html:6`; `scripts/check-textos.mjs:43-44` (constante `CSP`) y `:111` (la compara exacta).
- **Análisis:** con `default-src 'none'`, un `<video src>` o `<source src>` necesita `media-src`; el `poster` se carga como imagen y lo cubre `img-src 'self'` (ya está); un `<track>` de subtítulos WebVTT, si se añade, también lo cubre `media-src 'self'`. No hace falta nada más: ni `blob:` ni `data:` (no hay scripts ni MSE), ni `connect-src`, ni `'unsafe-inline'`. Quedaría:

  ```
  default-src 'none'; img-src 'self'; media-src 'self'; style-src 'self'; font-src 'none'; script-src 'none'; base-uri 'none'; form-action 'none'
  ```

  El orden de las directivas no importa para el navegador, pero `check-textos` compara la cadena exacta: la constante y el `<meta>` tienen que cambiar igual y a la vez (`diseño.md:63`).
- **Lo que una CSP en `<meta>` no puede** (ya lo era antes): `frame-ancestors` no vale en `<meta>`, así que la página se puede enmarcar en otro sitio. Con un `<video>` y botones de descarga el riesgo de *clickjacking* sigue siendo bajo (no hay acciones con estado); no cambia con este diseño. GitHub Pages no deja poner cabeceras propias (`diseño.md:35`): aceptado.
- **Referencia:** W3C CSP Level 3, §6.1 (`media-src`, `img-src` para `poster`).

### S-9 [Info] El `<video>`: atributos, tipo y `Range`

- **Atributos recomendados:** `<video controls preload="none" playsinline poster="assets/instalar-poster.png" width="360" height="640">` con un `<source src="assets/instalar.mp4" type="video/mp4">` y, dentro, un texto de respaldo con un enlace al mismo MP4 (mismo sitio). `width`/`height` evitan saltos al cargar. Sin `autoplay`, sin `muted`, sin `loop`. Sin `crossorigin` (mismo origen). `controlslist="nodownload"` o `disablepictureinpicture` no son controles de seguridad (no impiden bajar el archivo y no son estándar en todos los navegadores): no hacen falta. Una pista de subtítulos `<track kind="captions" srclang="es" src="assets/instalar.vtt">` ayudaría a quien no puede oírlo (los pasos escritos ya lo cubren; decisión de accesibilidad, no de seguridad).
- **`preload="none"`:** cumple el antiobjetivo de `diseño.md:31`. Algunos navegadores lo tratan como una pista; `check-web` (`diseño.md:79`) debe comprobar que no se pide el MP4 al cargar, como ya prevé. Bien.
- **Tipo MIME y `Range` en Pages:** a comprobar tras el despliegue, con `curl -sI https://egt17baa.github.io/Seguridad/assets/instalar.mp4` (esperado `content-type: video/mp4`) y `curl -s -o /dev/null -D - -r 0-1 <misma URL>` (esperado `206 Partial Content` y `content-range`). Safari en iOS no reproduce un vídeo sin `Range`. Si `x-content-type-options: nosniff` no viene en la respuesta, no cambia nada aquí: el tipo es correcto por la extensión.

### S-10 [Info] La firma y la cuenta de GitHub

- **Dónde:** `docs/index.html:167-171`; CLAUDE.md, riesgo con nombre C-3.
- **Qué pasa:** la defensa real frente a un APK cambiado es la firma: Android solo actualiza sobre la misma clave (`index.html:167`) y la huella del certificado está publicada (`index.html:171`). Pero la huella se publica en la misma cuenta de GitHub, y la CI firma con secretos de esa misma cuenta (entorno `firma` y, hasta resolver C-3, los `SEGURIDAD_*` del repositorio). Quien tome la cuenta podría, en teoría, lanzar una firma válida. No es nuevo ni lo introduce este diseño; lo menciono para que no se presente la huella como algo que no depende de GitHub.
- **Corrección:** nada en la web. Al dueño: autenticación de la cuenta con llave de acceso (*passkey*) o llave física, entorno `firma` con aprobación obligatoria (ya está) y las *releases* inmutables de S-6.

### S-11 [Info] Verificación de desarrolladores en Android

- Google anunció en 2025 que los móviles certificados solo instalarán apps de desarrolladores verificados, también fuera de Play, empezando en algunos países en 2026 y en todo el mundo en 2027, con una vía para usuarios avanzados. Es un dato con fecha: a comprobar por el dueño cuando llegue a España. Si llega, estos pasos cambiarán (otra pantalla, o el registro del desarrollador). No afecta a este diseño ahora.

## Los cinco pasos propuestos (sustituyen a `diseño.md:65-71`)

1. **Desde el móvil, toca «Descargar el APK» y, debajo, el enlace de su suma.** Si tienes un ordenador a mano, comprueba ahí la suma antes de seguir (más abajo, en «Cómo comprobar la descarga»).
2. **Abre el APK desde «Descargas».** La primera vez, Android te pide permiso: toca «Ajustes» y activa «Permitir de esta fuente» para la app con la que lo abriste.
3. **Si aun así no te deja instalar,** puede que tu marca añada una protección propia. En un Honor, por ejemplo, está en Ajustes → Seguridad y privacidad → Protección avanzada → Protección del dispositivo, y te pedirá la huella. Apágala solo para instalar Clavero y, mientras esté apagada, no abras ni instales nada más.
4. **Toca «Instalar».** Si sale Play Protect, toca «Analizar app»; si no encuentra nada, toca «Instalar». Si dice que la app es dañina, no la instales: borra el archivo y vuelve a descargarlo desde esta web.
5. **Muy importante: en cuanto termine, vuelve a encender esa protección y quita «Permitir de esta fuente»** (búscalo en Ajustes como «Instalar apps desconocidas»). Con cada actualización tendrás que darlo otra vez.

Debajo, en lugar de la línea de `diseño.md:71`:

> Si activaste la Protección avanzada del propio Android, no la apagues para instalar Clavero.
>
> La suma solo prueba que el archivo llegó entero. Lo que prueba que es de Clavero es la firma: más arriba, en «Cómo comprobar la descarga», y en el manual, capítulo 1.

Y en «Cómo comprobar la descarga», tras `docs/index.html:161`, una frase:

> La suma viene del mismo sitio que el APK: si alguien cambiara los dos en GitHub, seguirían coincidiendo. Por eso cuenta también la firma, que solo puede poner quien tiene la clave del autor.

(«solo puede poner quien tiene la clave» es cierto del esquema de firma; ver S-10 para el matiz de dónde vive esa clave, que no va en la web.)

El paso 1 de «Descargar» (`index.html:155`, «de la misma página») pasa a: «el archivo `Clavero-vX.Y.Z.apk` con el botón, y su `Clavero-vX.Y.Z.apk.sha256` con el enlace de debajo.» Coincide con `diseño.md:56`.

Si el vídeo no se rehace, su línea 6 («si quieres, quita el permiso») contradice el paso 5: recomiendo rehacer esa frase (S-2).

## Lo que está bien

- La CSP actual es muy estricta y `check-textos` la exige exacta (`scripts/check-textos.mjs:43-44,111`); `comprobarNadaDeFuera` ya mira `<video>` y `<source>` (`:101`).
- Sin `download` en los enlaces de otro origen y con `rel="noopener noreferrer"` y `no-referrer` (`index.html:7,151`).
- La web ya explica la regla de la misma clave para actualizar y publica la huella del certificado (`index.html:167-171`).
- `preload="none"`, vídeo servido desde la propia web, sin scripts ni cookies (`diseño.md:28,61-62`).
- El antiobjetivo «que no suene a apágala y ya» (`diseño.md:29`) es el correcto; los cambios de arriba lo cumplen del todo.

## Siguientes pasos

1. Aplicar los cinco pasos y las dos frases (S-1 a S-5), con el visto bueno del Abogado.
2. Decidir si se rehace la frase 6 del vídeo (S-2).
3. Recomprimir sin metadatos y repasar fotogramas (S-7).
4. Cambiar la CSP y la constante a la vez (S-8); tras desplegar, los `curl` de S-6 y S-9.
5. Al dueño: *releases* inmutables y llave de acceso en la cuenta (S-6, S-10).

## Revisión experto-seguridad-cripto

- Modelo de amenaza escrito arriba; el riesgo principal no es criptográfico sino de procedimiento: la ventana con la protección relajada (S-1, `diseño.md:67`) y el permiso que no caduca (S-2, `diseño.md:69`).
- Integridad frente a autenticidad: el `.sha256` del mismo origen solo prueba integridad del transporte (`diseño.md:43,54`; `index.html:161`); la autenticidad la da la firma APK v2/v3 y la regla de la misma clave (`index.html:167-171`). Los textos propuestos no presentan la suma como prueba de autenticidad (S-4).
- CSP: `media-src 'self'` es la única directiva nueva necesaria; el póster va por `img-src` (`index.html:6`; `scripts/check-textos.mjs:43-44,111`). Sin `blob:`, `data:` ni `'unsafe-inline'` (S-8).
- Cadena de suministro de la publicación: URL fijas y archivos sustituibles (S-6); la clave de firma vive en la misma cuenta (S-10, CLAUDE.md C-3).
- Ningún texto propuesto usa «segura», «auditada», «externa» ni «independiente», ni promete lo que la app o Android no hacen.

## Revisión Ingeniero Móvil Senior

- `REQUEST_INSTALL_PACKAGES` («Instalar apps desconocidas») se concede por app desde Android 8.0 y no caduca: por eso el paso 5 lo quita y dice a qué app (`diseño.md:66,69`; S-2). Si el APK se abre desde el gestor de archivos, el permiso es de ese gestor y no del navegador.
- La regla de actualización por la misma firma (comprobación del certificado en `PackageManager`) es la defensa tras la primera instalación (`index.html:167`); la primera instalación es de confianza al primer uso, apoyada en HTTPS de GitHub y Play Protect (S-3, S-4).
- Android 13+ marca las apps instaladas de fuera con «ajustes restringidos» (accesibilidad, lector de notificaciones). Clavero no los pide, así que no hace falta un paso más (permisos de la app, sin cambios respecto a la 2.1; CLAUDE.md, «Estado actual»).
- «Protección avanzada» de Android 16 frente a la de la marca (S-5); verificación de desarrolladores, con fecha (S-11). Ambos a comprobar por el dueño en el móvil.
- Vídeo: H.264 + AAC en MP4 con `faststart` y `playsinline` reproduce en Chrome de Android y en Safari de iOS si Pages responde a `Range` (S-9, a comprobar).

## Textos para el Abogado Digital (revisión final)

- Los cinco pasos propuestos y sus dos frases de debajo (sección «Los cinco pasos propuestos»), en particular:
  - «Si dice que la app es dañina, no la instales: borra el archivo y vuelve a descargarlo desde esta web.»
  - «Si activaste la Protección avanzada del propio Android, no la apagues para instalar Clavero.» (nombra una función de Android; «Android» ya está en la línea de marcas, `index.html:229`).
  - «busca en Ajustes “Instalar apps desconocidas”» (texto de Android, no de una marca).
- La frase nueva de «Cómo comprobar la descarga»: «La suma viene del mismo sitio que el APK: si alguien cambiara los dos en GitHub, seguirían coincidiendo. Por eso cuenta también la firma, que solo puede poner quien tiene la clave del autor.»
- «Analizar app» manda el APK a Google (no datos de quien usa Clavero): ya está en `diseño.md:84`; los pasos propuestos no lo ocultan.
- «Honor» y «Play Protect» en la web y en el vídeo (`diseño.md:83`); la marca Honor como ejemplo es elección del dueño (S-7, sobre su privacidad).
- Si el vídeo no se rehace, la diferencia entre su frase 6 («si quieres») y el paso 5 escrito (S-2).
