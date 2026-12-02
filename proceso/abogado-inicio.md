# Web de Clavero y manual en PDF: visto bueno del Abogado Digital al principio (sobre el diseño)

- **Fecha de referencia:** 1-12-2026.
- **Objeto:** `docs/superpowers/specs/2026-12-01-clavero-web-design.md` (en adelante, «el diseño»), antes de programar (punto 4 de «Skills: siempre juntas» de `CLAUDE.md`).
- **Skills:** `despacho-digital`, `privacidad-proteccion-datos`, `regulacion-digital-ue` y `propiedad-intelectual-ia`.
- **Leídos:** `CLAUDE.md` (punto 4 y «Reglas del proyecto»); el diseño entero; `docs/privacidad.html`; `docs/ficha-google-play.md` (`:3`, `:23`, `:63`, `:126`); `README.md` (`:39`, `:77`, `:200`); `docs/PUBLICAR.md` (`:99`, `:105`); mis dictámenes `sdd-2.1.2/abogado-2.1.2-inicio.md` y `abogado-2.1.2.md`; la cabecera de `docs/auditorias/2026-10-27-auditoria-externa-1.2.0.md` y de `docs/auditorias/2026-11-27-auditoria-2.1.1-security-audit.md`.
- **Código mirado para comprobar lo que el diseño quiere decir:** `MainActivity.kt:146` (`lockOnLeave`), `tools/ToolTexts.kt:536` y `:691` (el texto del bloqueo al salir), `app/build.gradle.kts:31` (`minSdk = 26`, Android 8.0).
- **Hechos que doy por ciertos (los de siempre):** el autor es un particular sin ánimo de lucro, con el seudónimo Egt17baa, residente en España; la app es gratuita, sin anuncios, compras ni donaciones, Apache-2.0 y de código abierto; no recibe datos de nadie (única conexión: la consulta k-anonimizada a `api.pwnedpasswords.com` a petición del usuario); se reparte por GitHub y quizá por Google Play («no comerciante»), fuera de Francia (con ultramar), Rusia y Bielorrusia. Y los del diseño: una sola página estática en GitHub Pages, sin JavaScript, sin cookies, sin almacenamiento, sin formularios y sin recursos de terceros (`:28`, `:75`, `:82`, `:111-113`). Si alguno cambia (por ejemplo, un dominio propio, analítica, un formulario de contacto, donaciones), este visto bueno no vale para lo que cambie.

## 1. Conclusión

**Se puede seguir, con cambios.**

Mapa normativo, en corto:

- **RGPD (Reglamento (UE) 2016/679) y LOPDGDD (LO 3/2018).** La web no recoge nada por sí misma: sin cookies, sin almacenamiento, sin formularios, sin scripts ni recursos de terceros. El único tratamiento es el registro técnico de acceso que hace el alojador (GitHub Pages: dirección IP y datos de la petición), que GitHub decide y usa para sus propios fines de seguridad y servicio, y al que el dueño no tiene acceso ni puede configurar. Con la doctrina de corresponsabilidad (TJUE C-210/16 *Wirtschaftsakademie*; C-40/17 *Fashion ID*) cabría discutir que el dueño participa en ese tratamiento al elegir el alojador; el riesgo es bajo, porque no determina fines ni medios de esos registros y no obtiene nada de ellos. Una web pública no está en la excepción doméstica (art. 2.2.c RGPD; TJUE C-101/01 *Lindqvist*), así que no me apoyo en ella. Conclusión: no hay obligación clara del art. 13 RGPD para el dueño, pero la **regla de veracidad del proyecto** y la prudencia (art. 5.1.a RGPD, transparencia) piden decirlo, porque la web va a prometer «no recogemos datos» (O-1).
- **LSSI (Ley 34/2002), art. 22.2 (cookies) y art. 5.3 de la Directiva 2002/58/CE:** no se aplican mientras la web no escriba ni lea nada en el equipo del visitante. El diseño ya lo garantiza; pido que se compruebe en la prueba (R-2).
- **LSSI, art. 10 (información general / «aviso legal»):** no se aplica. Obliga a los *prestadores de servicios de la sociedad de la información*, y el Anexo, letra a), de la LSSI solo incluye los servicios no remunerados «en la medida en que constituyan una actividad económica para el prestador». Una web personal, gratuita, sin anuncios, donaciones ni venta, que describe una app gratuita, no es una actividad económica. No hace falta un aviso legal ni romper el seudónimo; basta con la identificación mínima que ya da la política (R-1). Si algún día hay anuncios, donaciones, venta o patrocinio, el art. 10 sí se aplica y exige nombre o denominación, NIF y domicilio: eso rompe el seudónimo y hay que revisarlo antes.
- **Publicidad y veracidad.** El TRLGDCU (RDL 1/2007) y la Directiva 2005/29/CE exigen un *comerciante*: no se aplican. La Ley 3/1991 de Competencia Desleal es más amplia: se aplica a cualquier persona que participe en el mercado (art. 3.1) con fines concurrenciales (art. 2), y una web que promociona un gestor de contraseñas frente a otros podría encajar, aunque sea gratuito. El riesgo de una acción es bajo, pero sus arts. 5 (actos de engaño) y 7 (omisiones engañosas) coinciden con la regla de veracidad del proyecto y con las palabras prohibidas de la ficha (`docs/ficha-google-play.md:3`), así que los aplico como obligación (O-2 a O-4).
- **Accesibilidad.** La Directiva (UE) 2019/882 (Ley Europea de Accesibilidad), transpuesta por la Ley 11/2023, se aplica a operadores económicos que prestan a consumidores los servicios que enumera (comercio electrónico, banca, comunicaciones, libros electrónicos, transporte), y el RD 1112/2018 solo al sector público. Ninguno se aplica a esta web ni al manual. El objetivo WCAG 2.2 AA del diseño es voluntario y bueno, pero no se puede publicar como promesa (O-8).
- **DSA (Reglamento (UE) 2022/2065):** el dueño no es intermediario: publica contenido propio. No se aplica.
- **Marcas (Ley 17/2001 y Reglamento (UE) 2017/1001):** el uso de «Android», «Google Play» y «GitHub» como palabras, para decir dónde funciona o dónde se descarga la app, es un uso descriptivo lícito (art. 37.1 Ley de Marcas; art. 14.1 RMUE) si se hace conforme a las prácticas leales: sin logotipos ajenos y sin sugerir relación ni aval (O-6, R-3). Los nombres de otras apps en el manual, en la §3 (pregunta 1).
- **Propiedad intelectual y licencias:** las ilustraciones, el logo y los textos son propios. Lo que el diseño no ha visto es la **fuente que Chromium incrusta en el PDF** y los **datos que el PDF lleva dentro** (O-5).
- **Francia:** la web no cambia la situación de hoy. Las *Releases* de GitHub ya se pueden descargar desde Francia, y `docs/PUBLICAR.md:99` recoge el análisis (art. 30 de la Ley 2004-575; uso propio exento por la categoría 12.a del anexo 1 del Decreto 2007-663, **pendiente de verificar en Légifrance**). La web no debe dirigirse a Francia (R-7).

Hay **ocho obligatorios** (O-1 a O-8) y **nueve recomendados** (R-1 a R-9). Ninguno toca el código de la app ni sus formatos. Uno cambia un «no objetivo» del diseño (O-1 pide un párrafo nuevo en la política, que el diseño dejaba intacta, `:26`).

## 2. Obligaciones (O-n)

### O-1. La política de privacidad dice qué pasa en la web (registros de GitHub Pages)

**Fundamento.** Arts. 5.1.a y 13 RGPD (transparencia, por prudencia: §1); arts. 5 y 7 Ley 3/1991; regla de veracidad del proyecto. La web dirá que no recoge datos (`:28`, `:62`) y es cierto de la web, no del alojador, que registra la dirección IP de cada visita. La política (`docs/privacidad.html:29`) solo habla de la app.

**Cambio al diseño.**
1. En §2 («No objetivos», `:26`): la política **sí cambia**, solo para añadir un apartado sobre la web. El resto de su contenido no se toca. Como toda modificación de la política, lleva su fecha nueva el día de la fusión (como O-7 de `abogado-2.1.2-inicio.md`) y vuelve a mí en la revisión final.
2. Texto propuesto (el constructor lo ajusta; lo que diga de GitHub se comprueba antes contra la declaración de privacidad vigente de GitHub y se cita sin plazos ni detalles que no se hayan leído allí):
   > **Esta web.** La web de Clavero (`egt17baa.github.io/Seguridad`) es una página estática alojada en GitHub Pages, un servicio de GitHub, Inc. (Estados Unidos). No usa cookies, analítica, publicidad ni formularios, no guarda nada en tu navegador y no carga nada de otros sitios. Como cualquier servidor web, GitHub registra datos técnicos de cada visita, como la dirección IP, y los trata según su propia declaración de privacidad. Nosotros no tenemos acceso a esos registros ni recibimos ningún dato de la web. El manual en PDF se descarga del mismo sitio y no contiene nada que se conecte a internet al abrirlo.
3. En la web, §5.1.2 y §5.1.10: la promesa se formula sobre lo que es cierto («La web no usa cookies ni analítica y no carga nada de otros sitios») y el pie enlaza la política. Nunca «esta web no recoge ningún dato» sin matiz.
4. En §6 (`:113`): sustituir «la política ya lo dice o el Abogado dirá si hay que decirlo» por «la política lo dice (O-1 del Abogado)».

### O-2. Las frases de la portada y de «Qué es» dicen solo lo cierto

**Fundamento.** Arts. 5.1 y 7 Ley 3/1991; regla de veracidad; coherencia con la ficha de Play (`docs/ficha-google-play.md:23`: «Sin cuentas, nube propia, analítica ni anuncios»).

**Cambio al diseño.**
- §5.1.1 (`:61`): «sin nube» → **«sin nube propia»**. La app deja guardar copias en una carpeta sincronizada con la nube (`docs/privacidad.html:44`); «sin nube» a secas induce a error. Frase propuesta: «Tus contraseñas, tus códigos 2FA y tus archivos, cifrados en tu móvil. Sin cuentas, sin nube propia y sin anuncios.»
- §5.1.2 (`:62`): «todo se queda en el móvil» no es cierto sin matiz (las copias que exportas, lo que compartes y la consulta de filtraciones salen del móvil). Fórmula: «Lo que guardas se queda cifrado en tu móvil; solo sale lo que tú decides sacar (una copia, un archivo que compartes) y, si la pides, la comprobación de contraseñas filtradas». «No recoge ni comparte datos» puede quedarse, en la forma de la política: «Clavero no recoge ni comparte tus datos».
- «Gratis» y «sin anuncios ni donaciones» son ciertos; no se añade «para siempre» ni ninguna promesa de futuro.

### O-3. Las revisiones se presentan como del propio proyecto, el aviso «sin auditoría independiente» está a la vista y no se enlaza el informe de la 1.2.0

**Fundamento.** Arts. 5.1 y 7 Ley 3/1991 (engaño sobre las características y la existencia de avales); O-1 de `abogado-2.1.2-inicio.md`; palabras prohibidas del proyecto («auditoría de Cloudflare», «externa», «independiente», «auditada», «sin vulnerabilidades», «más segura», «todos los fallos»); `docs/privacidad.html` («La app no ha pasado una auditoría de seguridad independiente») y la ficha (`:63`, `:126`).

**Cambio al diseño.**
1. §5.1.5 (`:65`) o §5.1.6: una línea **fuera del desplegable**, a la vista: «Clavero no ha pasado una auditoría de seguridad independiente. Las revisiones publicadas las ha hecho el propio proyecto.» Es la única negación con «independiente» que se permite, como en `PublishedTextsTest.kt:184-211`.
2. Los enlaces a informes, solo de la 2.x, por su objeto: `docs/auditorias/2026-11-21-auditoria-2.0.md`, `2026-11-17-ataque-2.0.md` y `2026-11-27-auditoria-2.1.1-security-audit.md` (este último, con su «Nota de origen» intacta). El texto del enlace dice qué es («Revisión de seguridad de la 2.0, hecha por el propio proyecto»), nunca «auditoría externa», «auditada» ni el nombre de una empresa.
3. **Nunca** se enlaza `docs/auditorias/2026-10-27-auditoria-externa-1.2.0.md` ni su `-por-validar` (su nombre de archivo dice «externa» y su método nombra a una empresa sin la nota de origen); además el dueño excluye la 1.x.
4. Ningún texto de la web ni del manual habla de «Cloudflare» (salvo, si se reproduce, la frase de la política sobre la infraestructura de Have I Been Pwned, tal cual).

### O-4. «Cómo la protege» dice lo que hace el código, con sus límites, y «Lo que no protege» pesa lo mismo

**Fundamento.** Arts. 5 y 7 Ley 3/1991 (una omisión de un límite esencial es engañosa); regla de veracidad.

**Cambio al diseño (§5.1.5 y §5.1.6, `:65-66`).**
- «Se bloquea al salir» → con su excepción, como la app (`tools/ToolTexts.kt:536`, `MainActivity.kt:146`): «Se bloquea al salir de la app, salvo mientras eliges un archivo o escaneas un QR para ella».
- «No deja capturas de pantalla» → «Android no deja hacer capturas ni grabaciones de la pantalla de la app» (no protege de una foto con otra cámara; eso va en «Lo que no protege»).
- «La app solo usa internet para…» → «La única conexión es la que pides tú para comprobar si una contraseña aparece en filtraciones: se envían los 5 primeros caracteres de su huella, no la contraseña», con el mismo alcance que `docs/privacidad.html` (sección «La única conexión a Internet»).
- «Nadie (ni el autor) puede recuperarla»: cierto; se dice junto a la consecuencia («si la olvidas, nadie puede recuperar tus datos»).
- «Lo que no protege» es una sección del mismo nivel que «Cómo la protege», visible sin desplegar, y sale de textos ya aprobados (app, README, ficha `:63`, `:125-126`): sin recuperación de la maestra; móvil con *malware*, con acceso *root* o desbloqueado en manos de otro; el portapapeles mientras dura y otros dispositivos que lo comparten; las copias y archivos que el usuario saca; para fondos importantes, un dispositivo hardware dedicado.
- El desplegable técnico (Argon2id, AES-256-GCM, Keystore, k-anonimato) solo nombra lo que `experto-seguridad-cripto` confirme con `archivo:línea`, y sin adjetivos («de grado militar», «irrompible», «a prueba de cuánticos»…; lista de `docs/ficha-google-play.md:3`).
- En «Descargar» (`:67`): la huella del certificado se escribe **entera** y se comprueba contra `docs/PUBLICAR.md:21`; «Android 8.0 o posterior» se comprueba contra `minSdk` (`app/build.gradle.kts:31`).

### O-5. El PDF no lleva datos del equipo que lo genera y su fuente tiene licencia conocida

**Fundamento.** Regla «Privacidad del dueño» de `CLAUDE.md`; regla de licencias del proyecto (solo permisivas; nada copyleft); arts. 17 y ss. TRLPI (la fuente es un programa/obra con su licencia).

**Cambio al diseño (§5.3, `:87-89`).**
1. **Metadatos y enlaces:** el PDF no lleva rutas locales ni nombres de usuario. Chromium convierte los enlaces relativos en `file:///…/web/manual/…` y, generado en el ordenador del dueño, dejaría su usuario del sistema. Los enlaces del manual son absolutos (`https://egt17baa.github.io/Seguridad/…` o `https://github.com/Egt17baa/Seguridad/…`) o anclas internas; `displayHeaderFooter` no imprime la URL del archivo; el título del documento es «Clavero: manual de la 2.1.2» y el autor, si se pone, «Egt17baa». Una prueba lee el PDF generado y falla si contiene `file://`, `/home/`, `/Users/` o `C:\`.
2. **Fuente incrustada:** `system-ui` en la web no descarga nada y no plantea licencia, pero en el PDF Chromium **incrusta** la fuente del sistema que tenga a mano, y cambia de un equipo a otro. Se fija una familia concreta en `@media print`, se comprueba con `pdffonts` (o equivalente) qué fuente acaba en el PDF y se apunta su licencia en `scripts/web/README`. Aceptables: Apache-2.0 (p. ej., Roboto) o, por ser una licencia de fuentes que permite expresamente incrustarlas en documentos, SIL OFL-1.1 (p. ej., Noto, Liberation) o la licencia de Bitstream Vera/DejaVu. Si es OFL o Bitstream Vera, que no están en la lista del proyecto, el constructor lo deja apuntado como decisión: es una fuente incrustada en un documento, no una dependencia del APK ni código copyleft. Nada propietario (ni fuentes de Windows o macOS).
3. **El PDF no ejecuta nada:** sin JavaScript, formularios ni adjuntos incrustados.

### O-6. Ningún logotipo ajeno; «Android», «Google Play» y «GitHub», solo como palabras

**Fundamento.** Art. 34 y 37.1 Ley 17/2001 de Marcas; art. 14 RMUE (uso descriptivo conforme a prácticas leales, sin sugerir relación); guías de marca de los titulares (pendientes de verificar a la fecha del enlace).

**Cambio al diseño.**
- Ni el robot de Android, ni el logo de Google Play, ni el de GitHub (Octocat ni su marca), ni capturas o siluetas reconocibles de un móvil de una marca concreta.
- Si el dueño confirma que la app está en Play (pregunta 2) y quiere la insignia «Disponible en Google Play», se usa la oficial, sin modificar y con las condiciones de sus guías vigentes, servida desde `docs/assets/` (nunca cargada desde Google, por §6 y O-1). Si no, un enlace de texto, que es lo recomendado.
- Si la app no está en Play, la web no dice ni sugiere que lo esté.

### O-7. Las ilustraciones y los ejemplos usan solo datos inventados y sin marcas

**Fundamento.** O-9 de la 2.0 (ficha: sin marcas de tarjetas, bancos ni otras apps); regla «Privacidad del dueño»; art. 34 Ley de Marcas; arts. 5 y 7 Ley 3/1991 (una ilustración presentada como captura engaña).

**Cambio al diseño (§3 `:43`, §5.1.1, §5.2, §5.3).**
- Cada ilustración lleva su rótulo «Ilustración: la app real puede verse distinta» (ya previsto) en la web **y en el manual**.
- Datos de ejemplo: nombres y cuentas inventados con dominios reservados (`example.com`, `example.org`), números de tarjeta que no pasan la comprobación de Luhn o con todos los dígitos ocultos, sin logotipos de tarjetas, bancos, redes sociales, correos ni otras apps; nombres de wifi inventados. Ningún dato del dueño.
- Las etiquetas de botones que se copian de `*Texts.kt` (`:107` del diseño) son de la propia app: se pueden copiar.

### O-8. La web y el manual no prometen accesibilidad ni conformidad

**Fundamento.** O-C6 de la 2.0 (`docs/ficha-google-play.md:3`: sin decir «accesible», «cumple WCAG» ni que el contraste está garantizado); arts. 5 y 7 Ley 3/1991; §1 (la Directiva 2019/882 y el RD 1112/2018 no obligan, así que tampoco hay una declaración de accesibilidad que publicar).

**Cambio al diseño.** El objetivo WCAG 2.2 AA (`:22`) y la prueba con axe-core (`:118`) se quedan como objetivo interno. Los textos públicos no dicen «accesible», «cumple WCAG» ni «AA». Si el dueño quiere decir algo, solo: «Si algo de esta web no se puede leer o usar con tu lector de pantalla o tu teclado, escríbenos», con el contacto de la política.

## 3. Respuesta a las preguntas de la §8

### Pregunta 1: nombres de otras apps en el manual en PDF

**Visto bueno a la opción (a)**, con estas condiciones, que son obligatorias si se elige (a):

1. **Solo en el capítulo 7** («Importar de otra app») y solo para decir qué formato lee Clavero y qué opción de exportar buscar en esa app; el resto del manual y toda la web siguen sin nombres (como dice el diseño, `:40`). Una prueba como `ImportTextsTest` comprueba que los nombres solo están en ese capítulo.
2. **Los mismos nombres que la pantalla de importar** (`imports/ImportTexts.kt`): ni uno más, y escritos igual.
3. **La línea de marcas**, al principio del capítulo y en el colofón: «Los nombres de otras apps son marcas de sus titulares. Clavero no tiene relación con ellos.» (`README.md:39`).
4. **Sin logotipos, iconos, capturas ni colores de esas apps**, y sin comparaciones («mejor que», «como», «alternativa a»): eso ya no es uso descriptivo (art. 37.1 Ley de Marcas; art. 4.1 de la Directiva 2006/114/CE y art. 10 Ley 3/1991, publicidad comparativa).
5. **Los pasos dentro de la otra app, en general y remitiendo a su ayuda oficial** («en los ajustes de esa app, busca la opción de exportar y elige el formato X»), sin copiar sus textos de ayuda (arts. 10 y 17 TRLPI) ni prometer que el menú sea así: esas apps cambian y la regla de veracidad lo exige. Con la fecha del manual en la portada.
6. **Los avisos de siempre** junto a cada formato: «Sin cifrar» solo si se exportó sin contraseña (R33 de la 1.4.0) y la oferta de quitar el archivo con sus límites (`docs/ficha-google-play.md:125`).
7. **El manual no se sube a Google Play** ni se enlaza desde la ficha ni desde sus «Novedades» (regla R31 y O-9). Enlazarlo desde la web y desde el README sí.
8. **`CLAUDE.md` se actualiza** con la ampliación de la regla (en «Reglas del proyecto», «Nombres de otras apps»: «… en el README, en las notas de la versión de GitHub y en el capítulo de importar del manual en PDF»), como decisión del dueño, para que no la contradiga la regla escrita.

Si el dueño prefiere no ampliar la regla, la opción (b) es también válida y tiene menos riesgo; lo que no vale es una mezcla (nombres en otros capítulos o en la web).

### Pregunta 3: aviso legal y registros de GitHub Pages

- **Aviso legal (art. 10 LSSI): no hace falta.** El dueño no es prestador de servicios de la sociedad de la información porque la web no es una actividad económica (Anexo, letra a), LSSI). Se mantiene el seudónimo. Recomiendo, sin ser obligatorio, una línea de identificación mínima en el pie (R-1). Si cambian los hechos (anuncios, donaciones, venta, patrocinio, un formulario que recoja datos), hay que revisarlo antes, y el art. 10 obligaría a dar nombre, NIF y domicilio.
- **Registros de GitHub Pages: sí, la política debe mencionarlos**, en los términos de O-1. No por una obligación clara del art. 13 RGPD para el dueño (§1), sino porque la web promete no recoger datos y, sin esa mención, la promesa sería incompleta.

(Pregunta 2: es un hecho del dueño. Mi condición, en O-6: si no está en Play, la web no lo sugiere; si lo está, enlace de texto o insignia oficial servida desde el propio sitio.)

## 4. Recomendaciones (R-n)

- **R-1. Identificación mínima en el pie.** Fundamento: buena práctica de transparencia (art. 5.1.a RGPD; espíritu del art. 10 LSSI, aunque no se aplique). Cambio (§5.1.10, `:70`): quitar «aviso legal si el Abogado lo pide» y poner «Hecha por Egt17baa (seudónimo), particular residente en España, sin ánimo de lucro. Contacto y privacidad: [política de privacidad]». El correo no hace falta repetirlo: está en la política. Nada de nombre real.
- **R-2. La prueba comprueba lo que la web promete.** Fundamento: art. 22.2 LSSI; O-1. Cambio (§7, `:117`): además de «ninguna petición fuera del sitio», que Playwright compruebe que la página no deja cookies (`context.cookies()` vacío), ni `localStorage`, `sessionStorage` o IndexedDB, y que no hay ningún `<script>`; y que el PDF no hace peticiones al abrirse (O-5.3).
- **R-3. Línea de marcas en el pie.** Fundamento: art. 37 Ley de Marcas (deja claro que no hay relación ni aval). Cambio: «Android y Google Play son marcas de Google LLC. GitHub es una marca de GitHub, Inc. Clavero no tiene relación con ellas.» (solo las que salgan en la página). En el manual, en el colofón.
- **R-4. Licencia de la web y del manual.** Fundamento: TRLPI; regla de licencias. Cambio: en el pie y en el colofón del PDF, «Textos, ilustraciones y código de esta web y del manual: Apache-2.0, como la app». Si se usan iconos de Material Symbols (Apache-2.0), se apuntan en `NOTICE`; cualquier otro icono o ilustración, propio. Sin «© Todos los derechos reservados», que contradice la licencia. El logo, como en la app (`README`, nota de marca de Apache-2.0 §6).
- **R-5. Anterioridades del logo y del nombre antes de publicar la web.** Fundamento: O-5 de la 2.0 y pendiente 7 de `CLAUDE.md` (búsqueda de CLAVERO, CLAVIS y CLAVISTER en la clase 9). La web da al logo y al nombre una exposición pública mayor que el APK. Cambio: en el plan, como paso del dueño antes de fusionar la web, no como tarea del constructor.
- **R-6. El manual, fechado y con alcance.** Fundamento: art. 5 Ley 3/1991 (engaño por desfase). Cambio (§5.3): portada con «Manual de Clavero 2.1.2 · diciembre de 2026», y una línea «Describe la versión 2.1.2. Si tu app es otra versión, algún texto o botón puede ser distinto.»; el capítulo 15 repite los límites de O-4.
- **R-7. Francia.** Fundamento: art. 30 Ley 2004-575 (pendiente de verificar a fecha de hoy) y `docs/PUBLICAR.md:99`. Cambio: la web, solo en español y sin dirigirse a Francia (ni textos ni enlaces pensados para allí). No hace falta una línea sobre países.
- **R-8. Lo que Pages ya publica de `docs/`.** Fundamento: regla de veracidad. Con la web en la raíz, el sitio será más visible, y `docs/auditorias/2026-10-27-auditoria-externa-1.2.0.md` (y su `-por-validar`) sigue accesible por URL con «externa» en el nombre y una empresa nombrada como método sin nota de origen. No lo exige esta web (O-3 impide enlazarlo), pero recomiendo al dueño, en un cambio aparte, añadirle una «Nota de origen» como la de `2026-11-27-auditoria-2.1.1-security-audit.md:1` sin renombrar el archivo (los enlaces antiguos se mantienen).
- **R-9. Herramientas de prueba con licencia no permisiva, fuera del repositorio.** Fundamento: regla de licencias (nada copyleft). axe-core es MPL-2.0 (copyleft débil por archivo), y su obligación nace al distribuirlo. El diseño ya dice «sin subirlo» (`:118`); cambio: el script lo carga desde la instalación local, no se copia a `scripts/` ni a `docs/`, y `scripts/web/README` lo dice. Lo mismo para el Chromium de Playwright.

## 5. Textos para la revisión final

Vuelven a mí, con la web y el PDF terminados: todos los textos de `docs/index.html`; el manual entero (con especial atención al capítulo 7, a «Cómo la protege», «Lo que no protege» y al glosario); el párrafo nuevo de la política (O-1) y su fecha; el pie (R-1, R-3, R-4); los rótulos de las ilustraciones; el texto de los enlaces a las revisiones (O-3); el `og-image` y el `<title>`/`<meta name="description">` de la página (lo que se ve al compartir el enlace); y el cambio de `CLAUDE.md` si se elige la opción (a).
