# Descarga directa y «Cómo instalarla»: visto bueno final del Abogado Digital

- **Fecha de referencia:** 3-12-2026.
- **Objeto:** el cambio de la web de la rama `ccr-5066a9d8-e0t3z9-instalar` (hasta `442bf25`) sobre `06c93cf` (la `gh-pages` publicada): `git diff 06c93cf -- docs README.md`, con `docs/index.html`, `docs/assets/instalar.vtt`, `instalar.mp4`, `instalar-poster.png`, `web.css` y la sección «El vídeo de instalar» del README. Es la revisión final del punto 4 de «Skills: siempre juntas» de `CLAUDE.md`.
- **Skills:** `despacho-digital` (método), `propiedad-intelectual-ia` (marcas, la voz sintética y su licencia, el Reglamento de IA), `privacidad-proteccion-datos` (la política, los metadatos, la privacidad del dueño) y `regulacion-digital-ue` (accesibilidad, responsabilidad).
- **Leídos:** mi dictamen inicial `proceso/instalar/abogado-inicio.md`; `proceso/instalar/diseño.md` (§5, §7 y §9); `proceso/instalar/experto-seguridad.md` (S-1 a S-11); el registro `.superpowers/sdd/plan/progress.md` (líneas «Ruling:» y «Final:»); `docs/index.html:147-209` y `:260-268`; `docs/assets/instalar.vtt` entero; `docs/privacidad.html:63-64` (sin cambios); `scripts/check-textos.mjs:55`, `:471-523`; las reglas de `git show origin/main:CLAUDE.md` (sobre todo «Privacidad del dueño», línea 211, y «Nombres de otras apps»).
- **Comprobado a mano:** `ffprobe -show_format -show_streams docs/assets/instalar.mp4`: solo quedan `encoder` (`Lavf60.16.100`, `Lavc60.31.102 libx264`), `title` («Cómo instalar Clavero. Voz sintética hecha con elevenlabs.io.»), `major_brand`, `minor_version`, `compatible_brands` y, por pista, `language=und`, `handler_name` y `vendor_id` (técnicos, sin datos del dueño). Bloques del PNG: `IHDR`, `PLTE`, `tRNS`, `pHYs`, `IDAT`, `IEND` (ningún `tEXt`, `iTXt`, `zTXt` ni `eXIf`). El póster lo he visto: rótulo «Guía · Instalar Clavero · Android», «Instala Clavero sin tienda de apps», «En cinco pasos, en un minuto» y el icono de Clavero; sin versión, sin la pantalla de Play Protect y sin logotipos ajenos. «Google» solo sale en la web en `LINEA_R3` y en la línea de marcas nueva (`index.html:264-265`); en el `.vtt`, nunca.
- **Hechos que doy por ciertos (los del dictamen inicial):** particular sin ánimo de lucro, seudónimo Egt17baa, residente en España; app gratuita, sin anuncios, compras ni donaciones, Apache-2.0; web estática en GitHub Pages sin scripts, cookies ni recursos de fuera; la 2.1.2 solo en GitHub Releases, no en Google Play; la voz, del plan gratuito de ElevenLabs. Si cambia alguno (Play, donaciones, plan de pago, uso del vídeo fuera de esta web), este visto bueno no vale para lo que cambie.

## 1. Veredicto

**Se puede publicar, con cambios.**

Los seis obligatorios del principio están aplicados (tabla del §4). Quedan **dos obligatorios nuevos y pequeños** (O-7 y O-8: una línea de la web y dos frases del README) y **una condición previa del dueño** (C-1: leer las condiciones de ElevenLabs), más cuatro recomendados. Nada toca la app, sus formatos, la CSP ni la política.

## 2. Los puntos que me pidieron revisar

### 2.1 La frase de entrada

> Clavero se instala desde el archivo APK, sin pasar por una tienda de apps. El vídeo y los pasos de abajo te lo explican.

**Bien.** Es cierta con los hechos de hoy (la 2.1.2 solo está en GitHub Releases) y describe el método, no afirma «no está en ninguna tienda», que dejaría de ser cierto el día que salga en Play (Ruling de la tarea 3). Si un día se publica en Google Play, la frase se repasa: seguiría siendo cierta del método, pero podría leerse como la única vía.

### 2.2 La línea bajo el vídeo (I-1) y la voz que no se rehace

> Si el vídeo y los pasos escritos no coinciden, sigue los pasos escritos.

Acepto la decisión del dueño de no rehacer la voz. Pero la línea, tal como está, **no basta como advertencia**, por dos razones:

1. **Es genérica.** Pide a quien mira el vídeo que compare dos textos para descubrir dónde no coinciden; quien solo ve el vídeo (justo quien más lo necesita) no sabe que hay diferencias, ni cuáles.
2. **Una de las diferencias es una omisión de riesgo.** El vídeo dice «toca Analizar app y, cuando termine, Instalar» sin condición, y «Apágala solo para instalar» sin el «si aun así se bloquea» ni el «no abras ni instales nada más». En el deber de advertencia (art. 1902 CC; dictamen inicial, O-3) lo que cuenta es que el aviso llegue a quien sigue el consejo. Los pasos escritos lo tienen todo; basta con que la línea diga **qué** añaden. No hace falta rehacer el vídeo.

Por eso, **O-7** (abajo): una línea concreta en lugar de la genérica. Y, como refuerzo barato, **R-7**: un último subtítulo en el `.vtt` que remita a los pasos escritos.

### 2.3 El paso 5 (texto común con el experto)

> **Muy importante:** en cuanto acabes, vuelve a encender esa protección y quita «Permitir de esta fuente» (en Ajustes, búscalo como «Instalar apps desconocidas»). Con cada actualización tendrás que darlo otra vez.

**Lo confirmo.** Mi «Si quieres, quita también el permiso» buscaba no imponer un paso de más; el experto muestra (S-2) que el permiso no caduca y es el riesgo que más dura. Recomendarlo es más prudente y ningún fundamento mío lo contradice: el deber de advertencia del art. 1902 CC pide justo eso. «Con cada actualización tendrás que darlo otra vez» es cierto (el permiso se concede por app y, quitado, Android lo vuelve a pedir) y evita que la recomendación sorprenda. El nombre «Instalar apps desconocidas» cambia según la marca, pero lo cubre el rótulo «los nombres y el sitio de cada opción cambian según la marca». El paso 3 también lo confirmo: aplica O-3 con las mejoras S-1 y S-5.

La diferencia que queda entre el paso 5 y el vídeo («si quieres, quita el permiso») la cubre O-7.

### 2.4 Los subtítulos (`docs/assets/instalar.vtt`)

**Bien, con R-7.** Siguen el guion y la voz, que es lo que deben hacer unos subtítulos (no pueden «corregir» el audio sin dejar de ser subtítulos). Nombran «Honor» y «Play Protect» como palabras, para decir dónde está una opción y qué pantalla puede salir: uso descriptivo lícito (art. 37.1.b y c Ley 17/2001; art. 14.1.b y c RMUE), cubierto por la línea de marcas del pie (`index.html:265`); «Android», por `LINEA_R3`. No nombran «Google», no dan a entender relación con ninguna marca ni que el Honor sea el móvil de nadie («En un Honor, por ejemplo»). No llevan afirmaciones absolutas (lo comprueba `problemasDelVtt`, M-3).

### 2.5 Los textos cortos de «Descargar» y el vídeo

- **«Ver el vídeo (MP4, 2,5 MB)»**: bien. El archivo tiene 2 474 421 bytes; con el mismo redondeo que «PDF, 1,4 MB» (MB decimales) son 2,5 MB, y `problemaDelTamañoDelVideo` lo fija (M-1).
- **`label="Español"`** del `<track>`: bien.
- **«Descargar su suma (`.sha256`)»** y **«Todas las versiones»**: bien. Dicen lo que hacen (R-5 cumplido: «desde GitHub» sigue junto al botón, `index.html:150`).
- **Paso 1 de «Descargar»** («con el botón, y su … con el enlace de debajo»): bien.
- **La frase de la firma** en «Cómo comprobar la descarga»:
  > La suma viene del mismo sitio que el APK: si alguien cambiara los dos en GitHub, seguirían coincidiendo. Por eso cuenta también la firma, que solo puede poner quien tiene la clave del autor.

  **Bien.** Es cierta del esquema de firma de APK y no presenta la suma como prueba de autoría (S-4). El matiz de dónde vive esa clave (S-10: en la misma cuenta de GitHub, C-3) no tiene por qué ir en la web: la frase no promete que la firma proteja frente a cualquier ataque a la cuenta, solo que hace falta la clave. Lo mismo vale para «Lo que prueba que es de Clavero es la firma» (`index.html:205`): se lee con la huella publicada en «Para avanzados». Queda para el dueño S-10 (llave de acceso en la cuenta), que es lo que mantiene cierta la frase en la práctica.

### 2.6 `LINEA_LICENCIA_VIDEO`: el póster y el `.vtt`

> El vídeo «Cómo instalarla» no entra en esa licencia: su voz sintética se hizo con el plan gratuito de elevenlabs.io y sigue las condiciones de ese servicio.

- **El MP4** queda bien fuera de Apache-2.0: lleva la voz, que el dueño no puede licenciar para uso comercial (O-2).
- **El póster** es un fotograma sin voz, hecho con HTML y CSS propios y el icono de Clavero; **el `.vtt`** es el texto del guion, escrito para el proyecto (las condiciones de ElevenLabs se refieren al audio que genera, no al texto que se le da). Los dos **pueden** ir con Apache-2.0, como el resto de las ilustraciones y textos de la web.
- **Hoy hay ambigüedad**: «el vídeo» puede leerse como el MP4 o como el conjunto (MP4, póster y subtítulos). No es grave: una licencia ambigua se interpreta contra quien la redactó (art. 1288 CC), así que el riesgo es que alguien crea que tiene Apache-2.0 sobre el póster o el texto, cosa que el dueño puede conceder sin problema. El riesgo contrario (que alguien crea que el MP4 entra) no existe: la línea lo excluye expresamente.
- El icono de Clavero que sale en el póster: Apache-2.0 no da derechos de marca (sección 6 de la licencia), así que el nombre y el logo siguen siendo del dueño aunque el póster sea Apache-2.0.

Por eso lo dejo como **recomendado (R-8)**, con el texto que lo aclara.

### 2.7 La privacidad del dueño en el README de la rama

El README de `gh-pages` es público (el repositorio lo es). Dos frases chocan con la regla «Privacidad del dueño» de `CLAUDE.md` («nunca … el modelo de su móvil … las apps que usa») y con mi O-6.4 («no dar a entender que el Honor es su móvil»):

- «**ElevenLabs, plan gratuito del dueño**»: que la voz se hizo con el plan gratuito de ElevenLabs ya es público y obligatorio (la atribución de O-2). Lo que sobra es «del dueño»: dice que él tiene una cuenta personal en ese servicio. Es poco, pero la regla no distingue y quitarlo no cuesta nada.
- «**La ruta de Honor … y los textos de Play Protect los da el dueño (2-12-2026); falta apuntar aquí la fecha en que se comprobaron en un móvil**»: junto, se lee como «el dueño tiene un Honor y lo comprobó en el suyo». Es justo lo que O-6.4 pedía evitar. Mi R-6 decía «el dueño la comprobó en un móvil real», y la redacción en un documento público tiene que ser más neutra (corrijo aquí mi propio R-6).

Por eso, **O-8** (abajo). Lo mismo, como **R-9**, para `proceso/instalar/diseño.md` §9.3 y su línea 122 («comprobada por el dueño en un móvil real») y para mi `abogado-inicio.md` R-6, que también se publican en la rama.

### 2.8 Las condiciones de ElevenLabs, sin leer enteras

Desde esta sesión tampoco llego a `elevenlabs.io`. Lo que tengo sigue siendo el resumen que da el buscador de la página oficial de ayuda (atribución con «elevenlabs.io» u «11.ai» en el título; plan gratuito, solo no comercial). La web lo cumple tal como lo entiendo: «elevenlabs.io» va en el título visible del vídeo, en su nombre accesible, en el `title` del MP4 y en el pie; el uso es no comercial; y el vídeo queda fuera de Apache-2.0.

Pero publicar un contenido con una licencia de servicio que nadie ha leído entera es un riesgo contractual (arts. 1091 y 1258 CC) que no puedo cerrar yo. Queda como **condición previa (C-1)**, del dueño, antes de fusionar en `gh-pages`.

## 3. Obligatorios nuevos (O-n), recomendados (R-n) y condición (C-n)

### O-7. La línea bajo el vídeo dice en qué se queda corto

**Fundamento.** Art. 1902 CC (deber de advertencia en un consejo que puede causar daño: el aviso tiene que llegar a quien solo ve el vídeo); dictamen inicial, O-3; regla de veracidad del proyecto. Satisface I-1 sin rehacer la voz (decisión del dueño, `diseño.md` §9.2).

**Cambio.** En `docs/index.html:193`, sustituir
> Si el vídeo y los pasos escritos no coinciden, sigue los pasos escritos.

por
> El vídeo es un resumen. Los pasos escritos dicen además cuándo apagar la protección de la marca, qué hacer si Play Protect avisa de que la app es dañina y que quites «Permitir de esta fuente» al acabar: si no coinciden, sigue los pasos escritos.

Y la constante `LINEA_VIDEO_PASOS` de `scripts/check-textos.mjs:471` con el mismo texto (y su prueba). El constructor puede ajustar el orden de las palabras, no el contenido: tienen que estar las tres diferencias (cuándo apagar, Play Protect dañina, quitar el permiso) y el «sigue los pasos escritos». Si `check-textos` marca algo del texto (por ejemplo «Play Protect» fuera de lo permitido), se busca la redacción con el experto y se apunta.

Mientras la voz no se rehaga, cualquier cambio futuro de los pasos que aumente la diferencia con el vídeo se añade a esta línea.

### O-8. El README no dice que el dueño tenga la cuenta ni el móvil

**Fundamento.** Regla «Privacidad del dueño» de `CLAUDE.md` (`origin/main:CLAUDE.md:211`); dictamen inicial, O-6.4.

**Cambio en `README.md` («El vídeo de instalar»).**
1. «**La voz:** ElevenLabs, plan gratuito del dueño, voz «Íñigo»…» → «**La voz:** ElevenLabs, plan gratuito, voz «Íñigo»…». (El resto del párrafo se queda; «dueño, 3-12-2026» como autor de la decisión sí puede quedar, porque no dice nada de su vida.)
2. La última viñeta:
   > - **La ruta de Honor** (Ajustes → Seguridad y privacidad → Protección avanzada → Protección del dispositivo) y los textos de Play Protect los da el dueño (2-12-2026); falta apuntar aquí la fecha en que se comprobaron en un móvil (R-6 del Abogado). Si un día no coinciden, se quitan o se cambian, en la web y, si hace falta, en el vídeo.

   queda así:
   > - **La ruta de Honor** (Ajustes → Seguridad y privacidad → Protección avanzada → Protección del dispositivo) y los textos de Play Protect son un ejemplo y se repasan en cada versión. Última comprobación: pendiente (R-6 del Abogado). Si un día no coinciden, se quitan o se cambian, en la web y, si hace falta, en el vídeo.

   Cuando se compruebe, solo se cambia «pendiente» por la fecha. Nunca quién la comprobó, en qué móvil, modelo ni versión del sistema.

### C-1. Condición previa del dueño: las condiciones de ElevenLabs

**Fundamento.** Arts. 1091 y 1258 CC; O-2 del dictamen inicial.

Antes de fusionar en `gh-pages`, el dueño (o una sesión con acceso a `elevenlabs.io`) lee, en la versión vigente ese día:
1. las condiciones de uso de ElevenLabs (*Terms of Service*) y su política de uso prohibido;
2. la página de ayuda «Can I publish the content I generate on the platform?»;
3. si las tiene, las condiciones propias de la voz de biblioteca «Íñigo» (algunas voces de la biblioteca llevan condiciones del autor de la voz).

Y confirma cuatro cosas: (a) que el plan gratuito permite publicar el audio en una web sin ánimo de lucro; (b) que la atribución que se ha puesto («Voz sintética hecha con elevenlabs.io.» en el título visible, en el `title` del MP4 y en el pie) cumple la forma que piden; (c) que no exigen nada más (un enlace, otra fórmula, una licencia concreta para lo publicado); y (d) que nada impide alojar el MP4 en GitHub. El README apunta la fecha de la lectura y el resultado, sin datos de la cuenta. Si algo no coincide, se adapta la atribución o el uso, y vuelve a mí solo si cambia algún texto publicado.

### R-7. Un último subtítulo que remite a los pasos escritos

**Fundamento.** El mismo de O-7, para quien ve el vídeo a pantalla completa o fuera de la página.

En `docs/assets/instalar.vtt`, después del último subtítulo:
```
01:02.900 --> 01:05.000
Los pasos escritos de la web tienen todos los detalles.
```
(con el tiempo ajustado al final real del vídeo; si el vídeo acaba antes, se alarga el último subtítulo y se añade la frase en una segunda línea). Es el único texto que no dice la voz, y por eso es una remisión, no una corrección. Pasa las mismas reglas que el resto del `.vtt`.

### R-8. La línea de la licencia aclara el póster y los subtítulos

**Fundamento.** Art. 1288 CC (claridad de lo que se licencia); dictamen inicial, O-2.2.

Si el dueño quiere que el póster y el texto de los subtítulos sean Apache-2.0 (es lo coherente con el resto de la web), `LINEA_LICENCIA_VIDEO` (`index.html:263` y `check-textos.mjs:478`) pasa a:
> El vídeo «Cómo instalarla» (el archivo MP4) no entra en esa licencia: su voz sintética se hizo con el plan gratuito de elevenlabs.io y sigue las condiciones de ese servicio. Su imagen de portada y sus subtítulos sí son Apache-2.0.

Si prefiere dejar fuera los tres, la alternativa es:
> El vídeo «Cómo instalarla», con su imagen de portada y sus subtítulos, no entra en esa licencia: su voz sintética se hizo con el plan gratuito de elevenlabs.io y sigue las condiciones de ese servicio.

Cualquiera de las dos vale; la de ahora también es aceptable (§2.6).

### R-9. Los documentos de `proceso/` con la misma neutralidad que O-8

**Fundamento.** El de O-8: `proceso/` está en la rama `gh-pages`, que es pública.

En `proceso/instalar/diseño.md:122` y §9.3, y en mi `proceso/instalar/abogado-inicio.md`, R-6, cambiar «comprobada por el dueño en un móvil real» (o «el dueño la comprobó en un móvil real») por «comprobada en un móvil real, con fecha». No lo he tocado porque este encargo me limita a este archivo.

### R-10. La Protección avanzada de Android: decir qué pasa si está activada

**Fundamento.** Regla de veracidad y deber de advertencia (art. 1902 CC): «no la apagues para instalar Clavero» (`index.html:204`) deja a la persona sin saber qué hacer si la instalación no sigue.

Si el experto confirma que, con la Protección avanzada de Android activada, el móvil no deja instalar APK descargados (S-5, «a comprobar»), la frase puede pasar a:
> Si activaste la Protección avanzada del propio Android, no la apagues para instalar Clavero: con ella, el móvil no deja instalar apps descargadas fuera de una tienda, y es mejor que sigas así.

Si no se puede comprobar, la frase se queda como está; no es obligatoria.

## 4. Estado de lo que pedí al principio

| N.º | Qué pedía | Estado | Evidencia |
|---|---|---|---|
| O-1 | Línea de marcas para «Play Protect» y «Honor»; nunca «Google» ni «Google Play» en los pasos; sin logotipos | **Aplicado** | `index.html:265` (después de `LINEA_R3`, `:264`); `LINEA_MARCAS_INSTALAR` en `check-textos.mjs:476` y su orden en `:522`; los pasos (`:198-202`) y el `.vtt` no dicen «Google»; el póster no lleva logotipos ajenos ni la pantalla de Play Protect |
| O-2 | Atribución «elevenlabs.io» en el título y el vídeo fuera de Apache-2.0; uso no comercial; README con plan, fecha, voz y condiciones | **Aplicado**, salvo la lectura de las condiciones (C-1) y «del dueño» (O-8) | `index.html:185-186` (`figcaption` y `aria-labelledby`); `title` del MP4 (`ffprobe`); `index.html:263` y `check-textos.mjs:478,523`; README, «La voz» |
| O-3 | Pasos condicionales, con advertencia y la suma antes | **Aplicado**, con las mejoras S-1 a S-5 del experto | `index.html:198-202`; el paso 5 sigue al experto (§2.3, confirmado) |
| O-4 | «Analizar app» sin afirmar qué datos se envían | **Aplicado** | `index.html:201` («el móvil envía el APK para que Play Protect lo analice»); «no datos de quien la usa» no sale en `docs/` ni en el README |
| O-5 | Rótulos bajo el vídeo: ilustración, nombre de archivo de ejemplo, Android 13 sin contradecir Android 8.0 | **Aplicado** | `index.html:191-192`, a la vista; el póster, sin versión |
| O-6 | MP4 y póster sin metadatos del dueño; Honor solo como ejemplo | **Aplicado en los archivos y en la web**; en el README, O-8 | `ffprobe` y bloques del PNG (arriba); `comprobarMedios` en `check-textos`; «En un Honor, por ejemplo» |
| R-1 | La política nombra el vídeo y la descarga en su próxima actualización | **Pendiente, como estaba previsto** | `privacidad.html:64` sin cambios; sigue siendo cierta (el vídeo y el póster vienen del mismo sitio; el APK, de GitHub, como antes) |
| R-2 | Subtítulos, `controls`, sin `autoplay` ni `loop`, pasos visibles | **Aplicado** | `index.html:186-189` (`<track … default>`); pasos fuera de `<details>` |
| R-3 | El enlace al manual dice lo que descarga | **Aplicado** | `index.html:206` |
| R-4 | Fuentes y emojis del vídeo apuntados | **Aplicado** | README, «De dónde sale» (Inter y Noto Color Emoji, OFL-1.1; DejaVu Sans Mono, Bitstream Vera) |
| R-5 | «Desde GitHub» junto al botón y «Todas las versiones» | **Aplicado** | `index.html:150`, `:155` |
| R-6 | La ruta de Honor comprobada y fechada, sin modelo ni versión | **Pendiente (dueño)** | README, última viñeta: falta la fecha; su redacción, O-8 |

## 5. Lo que queda para el dueño

1. **C-1**: leer las condiciones vigentes de ElevenLabs (y de la voz «Íñigo») y apuntar la fecha y el resultado en el README, **antes de fusionar en `gh-pages`**.
2. **R-6**: comprobar en un móvil real la ruta de Honor y los textos de Play Protect y apuntar solo la fecha (O-8.2). Si no coinciden, se quita la ruta y se deja «busca en los ajustes de seguridad de tu móvil» antes que publicar una ruta falsa. Lo recomiendo antes de publicar; si se publica sin comprobar, el riesgo es bajo porque los rótulos dicen que los nombres cambian según la marca.
3. **R-8**: decidir si el póster y los subtítulos son Apache-2.0 o quedan fuera con el vídeo.
4. **Rehacer la voz** (opcional, `diseño.md` §9.2): si un día se hace, con los textos S-1 a S-4 del experto; entonces O-7 y R-7 se pueden quitar.
5. **Fuera de este cambio** (del experto): *releases* inmutables (S-6) y llave de acceso en la cuenta (S-10).
6. **Si cambian los hechos**: el vídeo con esta voz no va a la ficha de Google Play, a anuncios ni a nada con ánimo de lucro. Publicar en Play, aceptar donaciones o un patrocinio obliga a volver a mirar O-2 y la frase de entrada (§2.1).
7. **R-1**, con la próxima actualización de la política (PR a `main` y copia idéntica en `gh-pages`).

Después de aplicar O-7 y O-8, no hace falta que vuelva a revisarlo, salvo que C-1 cambie algún texto publicado.

## 6. Qué comprobé y qué no

**Comprobé:** todo lo que dice el encabezado; los textos nuevos uno a uno; los metadatos del MP4 con `ffprobe` y los bloques del PNG; el póster a la vista; que «Google» no sale en los pasos ni en el `.vtt`; que «no datos de quien la usa» no se publica; que `privacidad.html` sigue siendo cierta con el cambio.

**No comprobé:**
- Las condiciones de ElevenLabs enteras (C-1): `elevenlabs.io` no se abre desde esta sesión.
- El vídeo reproducido con su audio (me baso en el `.vtt`, el guion y lo que dicen el diseño y el registro).
- El titular exacto de la marca Honor (por eso «de su titular»), ni las guías de marca de Google para «Play Protect».
- La ruta de Honor y los textos de Play Protect en un móvil real (R-6), ni qué hace la Protección avanzada de Android con un APK (R-10).
- La vigencia del art. 50 del Reglamento (UE) 2024/1689 tras el paquete «Digital Omnibus»: pendiente de verificar a fecha de hoy; no cambia la conclusión, porque la atribución «voz sintética» ya da la transparencia.
- No ejecuté `check-textos`, `check-web` ni `check-pdf`, ni edité nada fuera de este archivo.

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo, salvo que la lectura de C-1 obligue a cambiar la atribución o la línea de la licencia del vídeo.
