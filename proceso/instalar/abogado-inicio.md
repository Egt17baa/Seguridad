# Descarga directa y «Cómo instalarla»: visto bueno del Abogado Digital al principio (sobre el diseño)

- **Fecha de referencia:** 3-12-2026.
- **Objeto:** `proceso/instalar/diseño.md` (en adelante, «el diseño»), antes de programar (punto 4 de «Skills: siempre juntas» de `CLAUDE.md`), y el vídeo que se va a alojar: `clavero-instalar.mp4` de la rama `ccr-0aa27f95-u038cd-web` (`proceso/promo/guiones/instalar.txt`, `proceso/promo/fuentes/instalar.html` y `proceso/promo/README.md`).
- **Skills:** `despacho-digital` (método), `propiedad-intelectual-ia` (marcas, la voz sintética y su licencia, el Reglamento de IA), `privacidad-proteccion-datos` (la política y los metadatos) y `regulacion-digital-ue` (accesibilidad, responsabilidad por productos, CRA).
- **Leídos:** el diseño entero; `docs/index.html` (`:6`, `:146-175`, `:226-231`); `docs/privacidad.html` (`:22`, `:63-64`, `:84`); mis dictámenes `proceso/abogado-inicio.md` y `proceso/abogado-final.md`; `scripts/check-textos.mjs` (`:24`, `:44-53`, `:87-92`, `:118-130`) y `scripts/lib/main.mjs:54` (la lista de nombres sale de `ImportTextsTest.kt:24-27` de `main`, que incluye «google»); `CLAUDE.md` de `origin/main` (reglas de textos, «Privacidad del dueño», nombres de otras apps).
- **Hechos que doy por ciertos (los de siempre):** el autor es un particular sin ánimo de lucro, con el seudónimo Egt17baa, residente en España; la app es gratuita, sin anuncios, compras ni donaciones, Apache-2.0; no recibe datos de nadie; la web es estática, en GitHub Pages, sin scripts, cookies, analítica ni recursos de terceros; la 2.1.2 está solo en GitHub Releases, no en Google Play. Y los del encargo: la voz del vídeo se generó con los **créditos gratuitos** de ElevenLabs (`proceso/promo/README.md`: «con los créditos gratis de ElevenLabs (voz «Íñigo»…)»); la música es propia (`scripts/musica2.py`); las imágenes son HTML y CSS propios. Si alguno cambia (plan de pago de ElevenLabs, Google Play, donaciones, un vídeo en la ficha de Play), este visto bueno no vale para lo que cambie.
- **Decisiones del dueño que no discuto** (no veo problema legal en ninguna): Android 13 o posterior sin hablar de Android 12; la protección de la marca se apaga solo para instalar y se vuelve a encender; en Play Protect, «Analizar app»; pasos genéricos con Honor como ejemplo; ninguna ruta inventada de otras marcas; descarga directa del APK y del `.sha256` desde GitHub Releases; el manual no se reescribe.

## 1. Conclusión

**Se puede seguir, con cambios.**

Mapa normativo, en corto:

- **Marcas (Ley 17/2001, art. 37.1.b y c; Reglamento (UE) 2017/1001, art. 14.1.b y c).** Nombrar «Play Protect» y «Honor» como palabras, para decir qué pantalla puede salir y dónde está una opción en un móvil de esa marca, es un uso descriptivo y referencial lícito, siempre que sea conforme a las prácticas leales: sin logotipos (ni el escudo de Play Protect ni el logo de Honor), sin colores o tipografías de marca, sin sugerir relación ni aval. El vídeo cumple: la pantalla simulada es un cuadro genérico con el estilo de Clavero (`instalar.html:296`, `:300`), sin iconos ni colores de Google. Falta la línea de marcas para estos dos nombres (O-1). Las frases que la pantalla reproduce («Se recomienda analizar la aplicación», «Analizar app», «Instalar sin analizar») son rótulos funcionales breves sin la originalidad que exige el art. 10 TRLPI; reproducirlos para explicar qué tocar es lícito.
- **La pantalla simulada de Play Protect.** No es una imitación problemática: va dentro de un vídeo, no se puede tocar, no pide nada, no lleva marca gráfica y está rotulada como ilustración («Ilustración: los textos cambian según el móvil», `instalar.html:303`). No hay riesgo de confusión (art. 34.2.b Ley de Marcas) ni de acto de imitación o de confusión (arts. 6 y 11 Ley 3/1991). Basta con que el rótulo de la web cubra el vídeo entero (O-5), porque las escenas 3 y 5 no llevan «Ilustración».
- **La voz sintética (condiciones de ElevenLabs y Reglamento de IA).**
  - **Condiciones del servicio.** Según el centro de ayuda oficial de ElevenLabs («Can I publish the content I generate on the platform?»), lo generado con el plan gratuito **solo puede usarse con fines no comerciales** y, si se publica, **hay que atribuirlo poniendo «elevenlabs.io» (u «11.ai») en el título**. Lo vi en el texto que devuelve el buscador para esa página oficial; no pude abrirla directamente desde esta sesión (la red no deja llegar a `elevenlabs.io`), así que queda **pendiente de leerla entera a fecha de hoy** antes de publicar. Esto tiene dos consecuencias: la atribución es obligatoria (contractual, no de cortesía), y el vídeo **no puede publicarse con la licencia Apache-2.0** del pie (`index.html:228`, `LINEA_R4`), que deja a cualquiera reutilizarlo con fines comerciales, cosa que el dueño no puede conceder sobre la voz (O-2). El uso del dueño (web sin ánimo de lucro de una app gratuita) es no comercial con los hechos de arriba.
  - **Reglamento (UE) 2024/1689 (AI Act), art. 50.** La obligación de marcar el audio sintético (art. 50.2) es del proveedor (ElevenLabs). La de avisar de una «ultrasuplantación» (art. 50.4, definición del art. 3.60) no se aplica: es una voz de narrador que no se presenta como la de una persona real ni como auténtica. Además, cabe discutir si el dueño es «responsable del despliegue», que excluye la actividad personal no profesional (art. 3.4). El art. 50 se aplica desde el 2-8-2026 (art. 113), salvo lo que haya cambiado el paquete «Digital Omnibus»: **pendiente de verificar vigencia a fecha de hoy**. En todo caso, la atribución de O-2 («voz sintética») da la transparencia que pide el espíritu del art. 50, sin coste.
  - **La voz de una persona real.** Si la voz de biblioteca «Íñigo» viene de un actor de doblaje, sus derechos sobre la voz (art. 7.6 LO 1/1982) los gestiona ElevenLabs con él; el usuario los recibe dentro de las condiciones del servicio. Otra razón para cumplirlas al pie de la letra (O-2).
- **Aconsejar apagar una protección del dispositivo (responsabilidad y deber de advertencia).** El dueño no es comerciante: no hay contrato de consumo (TRLGDCU) ni responsabilidad por productos (la Directiva (UE) 2024/2853, art. 2.2, deja fuera el software libre que no se suministra en el curso de una actividad comercial; el Reglamento (UE) 2024/2847 de ciberresiliencia tampoco se aplica a esta web). Lo que queda es la responsabilidad extracontractual general (art. 1902 CC) por un consejo negligente. El riesgo es bajo si el consejo es **cierto, condicional, mínimo y con sus advertencias**: apagarla solo si la instalación se bloquea, solo para instalar el APK de esta web, después de comprobarlo si se puede, sin instalar nada más mientras está apagada, y volver a encenderla enseguida. El diseño tiene el principio («solo para instalar», «vuelve a encenderla»), pero el texto de los pasos no dice que sea condicional ni qué riesgo hay mientras tanto, y la comprobación de la suma queda después (O-3).
- **«Analizar app».** Recomendar «Analizar app» es la opción que más protege y no plantea problema. Pero el diseño quiere decir que manda «la app a Google, no datos de quien la usa» (`diseño.md:84`). Eso no lo podemos afirmar: es un servicio de Google con sus propias condiciones, y no sabemos (ni nos corresponde decir) qué datos del móvil acompañan al envío. Se dice solo lo cierto y comprobable (O-4).
- **Política de privacidad (arts. 5.1.a y 13 RGPD).** No tiene que cambiar ahora. El vídeo y el póster se sirven desde el mismo sitio, con `preload="none"`, y el apartado «Esta web» (`privacidad.html:64`) sigue siendo cierto: no carga nada de otros sitios y GitHub registra la IP de cada petición, también la del vídeo. La descarga directa va a GitHub Releases, como ya iba el botón (`index.html:151`), y lo que GitHub haga con esa descarga lo cubre su declaración de privacidad; la web ya dice «desde GitHub» (`:149`). Recomiendo una mención en la próxima actualización de la política (R-1), no la exijo.
- **Veracidad (arts. 5 y 7 Ley 3/1991; regla del proyecto).** Tres puntos: el vídeo enseña `Clavero-v2.1.2.apk` y dejará de ser la versión publicada; «Para Android 13 o posterior» puede leerse como requisito de la app, que funciona desde Android 8.0 (`index.html:45`, `:149`); y el enlace «Manual, capítulo 1 (PDF)» descarga el manual entero (O-5, R-3).
- **Privacidad del dueño (`CLAUDE.md`, «Privacidad del dueño»).** El MP4, su audio y el póster no pueden llevar metadatos del equipo, de la cuenta de ElevenLabs ni del dueño (O-6). Que el ejemplo sea Honor es decisión del dueño; la web no debe decir ni dar a entender que es su móvil, ni nombrar un modelo o una versión del sistema (O-6).
- **Accesibilidad.** La Directiva (UE) 2019/882 (Ley 11/2023) y el RD 1112/2018 no se aplican (dictamen inicial, §1). Los pasos escritos visibles son una alternativa suficiente al vídeo; recomiendo subtítulos (R-2). Mi O-8 inicial sigue: ningún texto dice «accesible» ni «WCAG».
- **Códecs.** El diseño dice bien que el MP4 es un archivo y no se distribuye ningún códec. No hace falta decir nada en la web sobre licencias de H.264 o AAC (R-4).
- **Francia.** Nada cambia: la web sigue sin dirigirse allí (R-7 inicial).

Hay **seis obligatorios** (O-1 a O-6) y **seis recomendados** (R-1 a R-6). Ninguno toca la app ni sus formatos, ni la CSP más allá de `media-src 'self'`, ni la política. Dos afectan a `check-textos` (O-1 y O-2: líneas fijas nuevas, que hay que permitir como `LINEA_R3`).

## 2. Obligaciones (O-n)

### O-1. Línea de marcas para «Play Protect» y «Honor», y nunca «Google» ni «Google Play» en los pasos

**Fundamento.** Art. 37.1 Ley 17/2001 y art. 14.1 RMUE (uso descriptivo conforme a prácticas leales, sin sugerir relación); O-6 y R-3 del dictamen inicial; regla del proyecto sobre nombres de otras apps (la lista de `ImportTextsTest.kt:24-27` incluye «google», y `check-textos.mjs:128` prohíbe «google play»).

**Cambio al diseño.**
1. En el pie, una línea nueva **después** de `LINEA_R3` (`index.html:229`), sin tocarla (está fijada en la web y en el colofón del manual, que no se regenera):
   > Play Protect es una marca de Google LLC. Honor es una marca de su titular. Se nombran solo para explicar cómo instalar Clavero, y Clavero no tiene relación con ellas.

   «De su titular» para Honor, porque no he comprobado en EUIPO o TMview el nombre exacto del titular; si el constructor lo comprueba, puede poner su nombre.
2. `check-textos` la fija como constante (p. ej., `LINEA_MARCAS_INSTALAR`) y la quita del texto antes de buscar nombres de otras apps, igual que hace con `LINEA_R3` (`:91`). Es el único sitio de la web donde sale «Google» fuera de `LINEA_R3`.
3. Los pasos escritos dicen «Play Protect», nunca «Google Play Protect» ni «Google»: ni «Google Play» (prohibido por `:128`) ni la marca de la empresa como protagonista del paso.
4. Ningún logotipo, icono, color ni tipografía de Google, Play Protect u Honor en la web, el póster o el vídeo (ya se cumple en `instalar.html`; el póster no puede ser el fotograma de Play Protect si eso lo cambia).

### O-2. La voz sintética: atribución «elevenlabs.io» y el vídeo fuera de la licencia Apache-2.0

**Fundamento.** Condiciones de ElevenLabs para el plan gratuito (atribución con «elevenlabs.io» en el título; solo uso no comercial; §1, pendiente de leer la página entera); arts. 1091 y 1258 CC (lo pactado obliga); art. 50 AI Act (espíritu de transparencia); arts. 5 y 7 Ley 3/1991 (la licencia del pie no puede prometer lo que el dueño no puede dar).

**Cambio al diseño (§5.2).**
1. **Título del vídeo con la atribución.** El vídeo va en un `<figure>` con un título visible (en el `<figcaption>` o en un encabezado pegado al vídeo) y el mismo texto como nombre accesible del `<video>` (`aria-label` o `aria-labelledby`):
   > Vídeo: cómo instalar Clavero (1 minuto). Voz sintética hecha con elevenlabs.io.

   «elevenlabs.io» va como texto, sin enlace (no añade una URL de fuera ni toca `comprobarNadaDeFuera`). Si el dueño quiere más, también en el metadato `title` del MP4 (O-6 deja solo ese).
2. **Licencia.** En el pie, después de la línea de `LINEA_R4` y su enlace (`index.html:228`), sin tocarla:
   > El vídeo «Cómo instalarla» no entra en esa licencia: su voz sintética se hizo con el plan gratuito de elevenlabs.io y sigue las condiciones de ese servicio.

   `check-textos` la fija como constante. Sin esa frase, «Textos, ilustraciones y código de esta web…: Apache-2.0» se leería como si cubriera el vídeo.
3. **Uso no comercial.** El vídeo con esta voz no se usa en la ficha de Google Play, en anuncios ni en nada con ánimo de lucro. Si el dueño publica en Play con vídeo, o cambian los hechos (donaciones, patrocinio), se vuelve a mirar: o plan de pago con licencia comercial, o otra voz.
4. **`proceso/promo/README.md`** (o el README de la rama) apunta el plan usado, la fecha de generación, la voz y estas condiciones, para que se pueda demostrar si alguien pregunta.

### O-3. Apagar la protección de la marca: condicional, mínimo, con su advertencia y después de comprobar

**Fundamento.** Art. 1902 CC (diligencia en un consejo que puede causar daño); arts. 5 y 7 Ley 3/1991 (omitir el riesgo es una omisión engañosa); regla de veracidad; antiobjetivo del propio diseño (`diseño.md:29`).

**Cambio al diseño (§5.2, `:64-71`).** Los pasos escritos quedan así (el constructor puede ajustar las palabras, no el contenido):

> 1. Desde el móvil, toca «Descargar el APK» y el enlace de su suma, más abajo.
> 2. Si puedes, comprueba la suma antes de seguir (lo explica «Cómo comprobar la descarga»). Abre el APK desde «Descargas». La primera vez, Android te pide permiso: toca «Ajustes» y activa «Permitir de esta fuente».
> 3. Si aun así la instalación se bloquea, puede ser una protección propia de la marca de tu móvil. En un Honor, por ejemplo, está en Ajustes → Seguridad y privacidad → Protección avanzada → Protección del dispositivo, y te pedirá la huella. Si decides apagarla, que sea solo para instalar este APK: mientras está apagada, el móvil te protege menos, así que no abras ni instales nada más.
> 4. Toca «Instalar». Si sale Play Protect, toca «Analizar app» y, cuando termine, «Instalar».
> 5. Muy importante: en cuanto acabes, vuelve a encender esa protección. Si quieres, quita también el permiso que diste en el paso 2.

Y debajo, en vez de «Y una línea: antes de instalar, comprueba la suma…» (`:71`): el enlace al manual (R-3).

Qué cambia y por qué:
- **Condicional** («Si aun así la instalación se bloquea»): muchos móviles no la necesitan, y no se apaga una protección sin motivo.
- **Decisión del usuario y riesgo dicho** («Si decides apagarla», «el móvil te protege menos»): es el deber de advertencia. No digo qué deja de revisar exactamente porque no lo sabemos de cada marca.
- **Comprobar antes**: la suma se comprueba antes de apagar nada y antes de instalar; después ya no sirve para decidir. «Si puedes», porque en el propio móvil, sin Clavero, puede no haber cómo (la web ya da las órdenes para ordenador, `index.html:163-165`).
- **«En cuanto acabes»**: el tiempo con la protección apagada es el mínimo.
- El vídeo no se rehace: su voz dice lo mismo en lo esencial («Apágala solo para instalar», «Muy importante: al acabar, vuelve a encender esa protección», «Antes de instalar, puedes comprobar la suma»). Los pasos escritos son la versión completa, y no lo contradicen.

### O-4. «Analizar app»: decir solo lo que es cierto del envío

**Fundamento.** Arts. 5 y 7 Ley 3/1991; art. 5.1.a RGPD (no se puede afirmar nada sobre un tratamiento ajeno que no hemos comprobado); regla de veracidad.

**Cambio al diseño.**
1. La frase de `diseño.md:84` «que manda la app a Google, no datos de quien la usa» **no se publica** en ningún sitio (web, política, notas). No sabemos qué datos del móvil o de la cuenta acompañan al análisis; eso lo deciden las condiciones de Google.
2. Si el paso 4 quiere explicar el botón, la fórmula es:
   > Si sale Play Protect, toca «Analizar app»: el móvil envía el APK para que Play Protect lo analice. Cuando termine, toca «Instalar».

   Es lo mismo que dice la pantalla («Envía la app a Google para que la analice», `instalar.html:296`), sin la palabra «Google» (O-1). Si se quiere añadir algo de privacidad, solo: «Clavero no recibe nada de ese análisis». Es cierto.

### O-5. Los rótulos del vídeo: ilustración entera, nombre de archivo de ejemplo y Android 13 sin contradecir Android 8.0

**Fundamento.** Arts. 5 y 7 Ley 3/1991; O-7 del dictamen inicial (toda ilustración lleva su rótulo); `comprobarVersionWeb` (la sección nueva no nombra versiones, `diseño.md:36`).

**Cambio al diseño (§5.2, `:72`).** Justo debajo del vídeo, a la vista (no en un desplegable):
> Ilustración: tu móvil puede verse distinto. El nombre del archivo que sale en el vídeo es de ejemplo: descarga siempre el de esta página.
>
> Los pasos son los de Android 13 o posterior; los nombres y el sitio de cada opción cambian según la marca. Clavero funciona desde Android 8.0.

- La primera frase cubre todo el vídeo, también las escenas 3 y 5, que no llevan «Ilustración» dentro (`instalar.html`, escenas «Paso 3» y «Paso 5»).
- La segunda evita que `Clavero-v2.1.2.apk` engañe cuando salga otra versión, sin nombrar ninguna (así no choca con `comprobarVersionWeb`). Con ella **no hace falta rehacer el vídeo en cada versión**; sí hace falta rehacerlo si cambia algo de lo que enseña (los pasos, los textos de la app que salen, la dirección de la web).
- «Clavero funciona desde Android 8.0» no habla de Android 12 (decisión del dueño) y evita que «Android 13 o posterior» se lea como requisito de la app. Si el dueño prefiere no decirlo aquí, vale «Los pasos son los de Android 13 o posterior…» sin la última frase, siempre que no diga «Para Android 13 o posterior» a secas (que se lee como requisito).
- El póster, sin la versión (como ya quiere el diseño, `:61`). Si no se puede, el póster también queda cubierto por el rótulo.

### O-6. Ni el MP4 ni el póster llevan datos del dueño, de su equipo o de su cuenta

**Fundamento.** Regla «Privacidad del dueño» de `CLAUDE.md`; O-5 del dictamen inicial (el mismo criterio que con el PDF).

**Cambio al diseño (§5.2 y §5.3).**
1. Al recomprimir, sin metadatos heredados (`-map_metadata -1` en ffmpeg, y sin capítulos ni portadas de la voz descargada de ElevenLabs, que puede traer etiquetas ID3). Solo pueden quedar el `encoder` y, si se quiere, el `title` de O-2.1.
2. El póster PNG, sin bloques de texto (`tEXt`, `iTXt`, `zTXt`, `eXIf`): un fotograma exportado sin metadatos.
3. `check-textos` (o `check-web`) lee los metadatos del MP4 y del PNG (con `ffprobe -show_format -show_streams` y, para el PNG, buscando esos bloques) y falla si hay rutas (`/home/`, `/Users/`, `C:\`, `file://`), un correo, un nombre de usuario o cualquier campo distinto de los permitidos.
4. Honor es solo un ejemplo: ni la web ni el vídeo dicen ni dan a entender que es el móvil del autor, ni nombran un modelo, ni la versión de su sistema (MagicOS u otra). El vídeo ya cumple («Ejemplo en un Honor»).

## 3. Recomendaciones (R-n)

- **R-1. La política, en su próxima actualización, nombra el vídeo y la descarga.** Fundamento: art. 5.1.a RGPD (transparencia). No es necesario ahora: lo que dice «Esta web» sigue siendo cierto. Cambio, cuando la política se toque por otra razón (PR a `main`, fecha nueva y copia idéntica en `gh-pages`, como dice O-1 de `abogado-final.md`), en `privacidad.html:64`, sustituir «El manual en PDF se descarga del mismo sitio y no contiene nada que se conecte a Internet al abrirlo.» por:
  > El manual en PDF y el vídeo de instalación se descargan del mismo sitio; el PDF no contiene nada que se conecte a Internet al abrirlo. El APK y su suma se descargan de GitHub Releases (github.com), que trata esa descarga según la misma declaración de privacidad.

  Antes, mirar que no rompe `POLITICA_DE_LA_WEB` (`check-textos.mjs:24`) ni `PublishedTextsTest.thePolicySaysWhatTheWebDoes`.
- **R-2. Subtítulos y controles.** Fundamento: buena práctica (WCAG 1.2.2 como objetivo interno; O-8 inicial: no se promete). Cambio: un `<track kind="captions" srclang="es" label="Español" default>` con un `.vtt` sacado del guion (`instalar.txt`), servido desde `docs/assets/` (lo permite `media-src 'self'`); `controls`, sin `autoplay` ni `loop`; los pasos escritos, visibles y no dentro de un `<details>`. Los subtítulos no nombran a «Google» más que el audio.
- **R-3. El enlace al manual dice lo que descarga.** Fundamento: arts. 5 y 7 Ley 3/1991. «Manual, capítulo 1 (PDF)» descarga el manual entero. Texto: «Manual en PDF (la instalación está en el capítulo 1)», con el tamaño como en `index.html:182` si se quiere.
- **R-4. Las fuentes y los emojis del vídeo, apuntados.** Fundamento: TRLPI y regla de licencias. El vídeo se dibujó con `Inter, system-ui` y «DejaVu Sans Mono», y con emojis (📦, 👆, 🔒) de la fuente de emojis del equipo. En un vídeo quedan como imagen y las licencias habituales (OFL-1.1, Apache-2.0, Bitstream Vera) lo permiten, pero las fuentes de emojis de Apple o Microsoft no. Cambio: el README de la rama apunta qué fuentes salieron (en el contenedor, previsiblemente Noto Color Emoji, OFL-1.1) y su licencia. Sobre los códecs, nada en la web: el MP4 no distribuye ningún códec.
- **R-5. «Desde GitHub» se queda junto al botón.** Fundamento: art. 5.1.a RGPD y veracidad. Con la descarga directa, quien toca el botón ya no ve que el archivo viene de GitHub. La frase «Clavero 2.1.2 para Android 8.0 o posterior, desde GitHub.» (`index.html:149`) se mantiene, y el enlace «Todas las versiones» a `…/releases`, que propone el diseño, me parece bien (deja ver las notas de cada versión).
- **R-6. La ruta de Honor, comprobada y fechada.** Fundamento: veracidad. Ni yo ni el constructor podemos comprobarla. Cambio: el registro de la rama apunta que el dueño la comprobó en un móvil real y en qué fecha (sin modelo ni versión, O-6.4), y en cada repaso de la web («Con cada versión de la app») se vuelve a mirar. Si un día no coincide, se quita la ruta y se deja «busca en los ajustes de seguridad de tu móvil», antes que dejar una ruta falsa.

## 4. Respuesta a los puntos de la §6 del diseño

1. **«Play Protect» y «Honor», también en el vídeo y en la pantalla simulada:** sí, como uso descriptivo, con la línea de marcas nueva (O-1) y sin logotipos. La pantalla simulada no es problemática; basta el rótulo de O-5. «Envía la app a Google para que la analice» puede quedarse en el vídeo: describe lo que dice la pantalla real, y la línea de marcas lo cubre.
2. **Apagar la protección y «Analizar app»:** sí, con O-3 y O-4. No se publica «no datos de quien la usa».
3. **`Clavero-v2.1.2.apk` en el vídeo y el póster:** se acepta como ilustración, con la frase de O-5 («El nombre del archivo que sale en el vídeo es de ejemplo»). No hace falta rehacer el vídeo en cada versión, solo cuando cambie lo que enseña.
4. **La política:** no tiene que decir nada ahora; R-1 para la próxima actualización.

## 5. Qué comprobé y qué no

**Comprobé:**
- El diseño entero; `docs/index.html` y `docs/privacidad.html` en esta rama.
- El guion, los textos visibles de `instalar.html` (las cinco escenas, la pantalla de Play Protect, la ruta de Honor, los rótulos) y `proceso/promo/README.md`, desde `origin/ccr-0aa27f95-u038cd-web`.
- En `check-textos.mjs`: las líneas fijas, la lista de nombres de otras apps (de `ImportTextsTest.kt` de `main`, con «google») y la prohibición de «google play», para que los textos propuestos pasen.
- En la red, solo con el buscador (3-12-2026): el resumen de la página oficial de ElevenLabs «Can I publish the content I generate on the platform?» (atribución con «elevenlabs.io» u «11.ai» en el título; plan gratuito solo no comercial).

**No comprobé:**
- La página de ElevenLabs entera ni sus condiciones de uso vigentes: `elevenlabs.io` no se puede abrir desde esta sesión (hay que permitir ese host en la red de la sesión o que el dueño la lea). Pendiente antes de publicar.
- El titular exacto de la marca Honor (por eso «de su titular») ni las guías de marca de Google para «Play Protect».
- La vigencia del art. 50 del Reglamento de IA tras el «Digital Omnibus» (pendiente de verificar a fecha de hoy; no cambia la conclusión).
- Qué datos envía Play Protect a Google al analizar (por eso O-4).
- La ruta de Honor en un móvil real (R-6).
- No vi el vídeo renderizado: me baso en su fuente HTML y en su guion. No ejecuté pruebas ni edité nada fuera de este archivo.

## Textos para el Abogado Digital (revisión final)

Vuelven a mí con la web terminada:
- Los cinco pasos escritos (O-3, O-4) y la línea del manual (R-3).
- El título del vídeo con la atribución (O-2.1) y su nombre accesible.
- Los rótulos de debajo del vídeo (O-5).
- Las dos líneas nuevas del pie: la de marcas (O-1) y la de la licencia del vídeo (O-2.2).
- El texto del botón «Descargar el APK», del enlace de su suma, de «Todas las versiones», del paso 1 de «Descargar» (`index.html:155`, que deja de decir «de la misma página») y de la entrada «Instalar» del menú.
- El póster (que no sea la pantalla de Play Protect y no lleve la versión si se puede) y los metadatos del MP4 y del PNG (O-6), con la salida de `ffprobe`.
- Los subtítulos, si se hacen (R-2).
- La confirmación del dueño o del constructor de que leyó las condiciones vigentes de ElevenLabs (O-2) y de la ruta de Honor (R-6).
- Si se aplica R-1, el párrafo de la política y su fecha.
