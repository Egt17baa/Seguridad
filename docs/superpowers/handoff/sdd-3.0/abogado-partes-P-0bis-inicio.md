# Dictamen del Abogado Digital: el inicio de las partes P y 0 bis

**Veredicto (22-12-2026, sobre los dos borradores):**
- **Parte P: visto bueno para empezar, con cinco cambios obligatorios (O-1 a O-5).** Ninguno frena P.1 a P.3. O-1 y O-2 entran antes de P.8; O-3 a O-5, en P.10.
- **Parte 0 bis: visto bueno para empezar, con dos cambios obligatorios (O-6 y O-7).** Ninguno frena 0b.1.

No he ejecutado nada del repositorio. Sí he comprobado la firma de los diez APK publicados de Clavero (O-3).

## Respuestas cortas

| | Respuesta |
|---|---|
| **AP-1** | Sí, se dice así (O-4). Queda un riesgo con nombre sobre Francia que el plan no recoge. |
| **AP-2** | Los seis archivos y sus nombres cumplen O-7. **La frase no basta:** le faltan el enlace a la etiqueta y dónde está el código de las dependencias (O-1). |
| **AP-3** | Sí, lo mismo que dice la política. Va una versión corta para las notas, solo si hablan de ello (R-1). Los metadatos de F-Droid, con nombre y sin trabajo. |
| **AP-4** | De acuerdo. Hoy, una línea en `PUBLICAR.md` (R-2). Nada en las notas. |
| **AP-5** | Dónde se avisa, sin plazos. Texto en O-3. |
| **AP-6** | De acuerdo: qué se comprueba y cómo repetirlo. Texto y límites en O-2. |
| **DA-1** | Correcto: no hace falta ningún texto ahora. Los del campo, en la parte 4. |
| **DA-2** | Sí, una línea en las notas. Pero choca con DO-4 del propio plan (O-7). |
| **DA-3** | Basta la licencia del SDK, con las condiciones de O-6. |

---

## Parte P

### Obligatorio

**O-1. El bloque fijo de las notas: el código fuente y la licencia** (P.8, paso 3).

**Motivo.** La GPL-3.0, §6(d), pide que junto al binario haya indicaciones claras de dónde está el código, y admite que esté en el servidor de un tercero. Los crates y las bibliotecas Maven van dentro del APK: son parte de la obra, no herramientas. El archivo de fuentes no los trae, así que hay que decir dónde están. Esto **corrige el motivo** que di en `abogado-3.0-gplv3.md:95`; la conclusión no cambia: no hace falta meterlos en el archivo. El titular no incumple su propia licencia, pero quien redistribuya el APK sí necesita esta indicación.

**Texto exacto**, que sustituye a la frase del plan:

> **Licencia:** GPL-3.0-only, sin ninguna garantía. Copyright (C) 2026 Egt17baa. El texto está en `LICENSE.txt`; los términos adicionales y los avisos de terceros, en `NOTICE.txt`.
>
> **Código fuente de esta versión:** la etiqueta [vX.Y.Z](https://github.com/Egt17baa/Seguridad/tree/vX.Y.Z) y el archivo `Clavero-X.Y.Z-source.tar.gz`. Las versiones exactas de las bibliotecas que usa están, dentro de ese archivo, en `nucleo/Cargo.lock` (crates.io) y en los archivos de Gradle (Google Maven y Maven Central).
>
> **Huella SHA-256 del certificado de firma:** `746398ea37065cf0f3b2aca223fb8cdb79167cb4c53b8d21efe3c0711793df9e`

Después van las sumas.

**Condiciones:**
- `NotasDeVersionTest` comprueba las notas **con el bloque ya añadido**, no solo el archivo de `docs/versiones/`.
- Las licencias de terceros siguen dentro del APK (`assets/licenses/`) y del archivo de fuentes. `fuentes.sh --control` exige que estén `LICENSES/Apache-2.0.txt`, `app/src/main/assets/licenses/` y `nucleo/terceros/twofish-tablas/` con sus dos licencias.

**O-2. Lo reproducible y la atestación, sin decir más de lo que hay** (P.6, P.8 y P.10).

**Motivo:** regla de veracidad del proyecto. El trabajo `reproducible` compara el APK **sin firmar**, y lo hace la **misma CI**. El propio plan dice que falta verlo entre dos máquinas distintas.

**Texto exacto para `PUBLICAR.md`** («Comprobar una versión») y, si se quiere, para las notas:

> La CI compila dos veces el APK sin firmar, la segunda desde el archivo de fuentes y en otra carpeta, y no sigue si no salen idénticos. El APK publicado es ese, con la firma añadida. Para repetirlo, compila el archivo de fuentes y compáralo con `scripts/publicar/comprobar-firma.py`.
>
> GitHub genera una atestación de cada *release* inmutable, con su etiqueta, su commit y sus archivos. Dice qué se publicó y que no ha cambiado; no dice que la app no tenga fallos.

**No se escribe** «compilación verificada», «certificada», «garantizada», «verificada por GitHub», «por terceros» ni «independiente». La primera frase solo sale con `reproducible` en verde **en esa misma etiqueta**.

**O-3. «Claves de firma» de `SECURITY.md`** (P.10, paso 2; AP-5).

**Comprobado hoy:** he descargado los diez APK de Clavero publicados (1.3.0 a 2.1.2). `apksigner` da la misma huella en todos.

**Texto exacto:**

> ## Claves de firma
>
> Los APK de Clavero que se publican en *Releases* están firmados con un certificado cuya huella SHA-256 es:
>
> `74:63:98:EA:37:06:5C:F0:F3:B2:AC:A2:23:FB:8C:DB:79:16:7C:B4:C5:3B:8D:21:EF:E3:C0:71:17:93:DF:9E`
>
> Para comprobarla: `apksigner verify --print-certs Clavero-vX.Y.Z.apk`. Si sale otra, no lo instales. Los APK de prueba de *Actions* llevan una clave de prueba pública: no son versiones de Clavero para usar.
>
> Si se supiera que la clave está comprometida, se avisaría en el README y en los avisos de seguridad de este repositorio en GitHub, con lo que hay que hacer. No se promete un plazo.

**Por qué no hace falta un plazo legal.** El Reglamento (UE) 2024/2847 obliga a notificar desde el 11-9-2026 (arts. 14 y 71.2), pero al fabricante que comercializa. Su considerando 18 dice que el suministro de software libre no monetizado por su fabricante no debe considerarse actividad comercial. Verificado en el texto oficial. Si algún día se monetiza, se revisa.

**O-4. Los países, en `PUBLICAR.md`** (P.10; AP-1).

**Lo verificado:**
- GitHub dice que GitHub.com no ofrece restringir el acceso a un repositorio por país, y que cumplir las normas de exportación corresponde al usuario.
- El decreto francés 2007-663, en su redacción original (JO de 4-5-2007, copia de la ARCEP), exime en el anexo 1, categoría 12.a, la importación para uso propio de quien importa, también por vía electrónica.
- **Esa exención es de quien descarga, no de quien suministra.** No he encontrado en el anexo 1 ninguna categoría que exima el suministro de una app como esta.
- Légifrance ha rechazado la conexión: no he visto la versión consolidada. El art. 30 de la Ley 2004-575 lo cito de memoria.

**Consecuencia.** No hay nada nuevo que impida seguir en GitHub, que ya era canal desde el principio. Pero ningún documento puede decir que publicar allí «cumple» en Francia ni que está exento. El análisis de exportación de la UE y de EE. UU. (código publicado) no cambia.

**Texto exacto:**

> **Países.** GitHub no permite limitar las descargas por país. Las exclusiones de Francia (con ultramar), Rusia y Bielorrusia son solo para Google Play, si algún día se publica allí. En Francia, la norma exime a quien importa un medio de cifrado para su propio uso (decreto 2007-663, anexo 1, categoría 12.a); no hemos encontrado una exención igual para quien lo publica. Es un riesgo conocido, aceptado por el dueño, y no se presenta como resuelto.

Va también al registro, como riesgo con nombre. **La aceptación es del dueño, no mía:** el coordinador tiene que confirmársela antes de escribir «aceptado por el dueño». Hasta entonces, la última frase dice «Es un riesgo conocido, pendiente de que lo decida el dueño». La otra salida es la declaración a la ANSSI, que el dueño ya descartó para Play.

**O-5. La verificación de desarrolladores de Android: el texto actual no es exacto** (`docs/PUBLICAR.md`, §2, «Verificación de desarrolladores Android»).

**Motivo:** dice que desde el 30-9-2026 los móviles de algunos países «solo instalan apps de desarrolladores verificados». La página oficial, leída hoy, lo limita a lo que se instala desde **tiendas participantes** en Brasil, Indonesia, Singapur y Tailandia. También manda registrar el APK en Play Console, y para quien publica solo fuera de Play existe otra consola.

**Texto exacto:**

> **Verificación de desarrolladores de Android.** Desde el 30-9-2026, Android la exige en Brasil, Indonesia, Singapur y Tailandia a las apps que se instalan desde tiendas participantes. Google anuncia que en 2027 la extenderá a todas las apps en los móviles certificados de todo el mundo. Quien publica solo fuera de Google Play se registra en Android Developer Console. Antes de 2027, el dueño decide si se registra y mira qué datos personales pide y cuáles se ven.

Es el asunto que más puede afectar al canal de GitHub, así que se queda en `PUBLICAR.md` y no pasa al documento de Play. Quedan por ver los datos exactos que pide.

### Recomendado

- **R-1. La consulta a Have I Been Pwned, si las notas la nombran** (AP-3). No hace falta en cada versión. Texto:
  > La app solo se conecta a internet si pulsas «¿Filtrada?» o «Comprobar filtraciones de los accesos». Envía a Have I Been Pwned (api.pwnedpasswords.com) los 5 primeros caracteres de la huella SHA-1 de cada contraseña, nunca la contraseña. Ese servicio ve además tu dirección IP y el nombre y la versión de la app.
- **R-2. Las firmas** (AP-4), en `PUBLICAR.md`:
  > Si algún día Clavero se publica en otra tienda que firme con su propia clave, su APK y el de GitHub no se podrán actualizar entre sí: habrá que exportar la bóveda, desinstalar e importarla.
- **R-3. Que nada se pierda al partir `PUBLICAR.md`** (P.10, paso 1). La lista de ocho apartados deja fuera cosas vigentes que no son de Play:
  - los pasos para pasar de la 1.1.0 o anterior, que el README enlaza (`README.md:23`, ancla `#2-descargar-el-apk-instalación-directa`), y el aviso de la 1.2.0;
  - de la §3.7: la marca, las anterioridades del logo y las verificaciones legales pendientes.

  Se quedan en `PUBLICAR.md`, en un apartado «Pendientes del dueño». Se arreglan los enlaces de `README.md:23` y `:179` y de `ficha-google-play.md:5`.
- **R-4. La licencia del SDK, en `android-sdk.sh`** (P.3). Al bajar los zips sin `sdkmanager` ya no se ve su aceptación. Usarlo es aceptarla (SDK License Agreement, §2.2, verificado). Comentario:
  > `# Using the SDK means accepting its licence: https://developer.android.com/studio/terms. Nothing from it is republished here.`

  Los zips del SDK, el NDK y el emulador no se suben como artefactos.
- **R-5. DP-8:** a favor de proteger `apache-2.0-final` (ya era mi R-7 de la parte 1).

**Sin objeción legal:** volver a firmar en la CI el APK de la 2.1.2 con la clave de prueba, porque es del titular y sigue con Apache-2.0 (no se sube como artefacto ni se publica); quitar `dependenciesInfo` y `vcsInfo`; traer scripts de EgtKorin con la regla vigente; DP-1, porque las notas ya van revisadas dentro de la etiqueta.

---

## Parte 0 bis

### Obligatorio

**O-6. La imagen con Gboard y TalkBack** (DA-3; 0b.1, 0b.7 y DD-4).

**Lo verificado hoy en la fuente de Google:**
- `system-images;android-36;google_apis;x86_64` y la de `android-28` llevan la licencia `android-sdk-license`, la misma que la `google_apis_ps16k` que ya usa el emulador de 16 KB (`scripts/emulador/arrancar.sh:16`). No hay ninguna licencia nueva que aceptar.
- §1.1: el SDK incluye los archivos del sistema y los complementos de las API de Google. §3.1: se puede usar solo para desarrollar apps para Android compatible. Probar Clavero entra ahí.
- §3.4: no se puede copiar, modificar, redistribuir, descompilar ni hacer ingeniería inversa.
- §3.7: no da derecho a usar marcas ni logotipos de Google.

**Condiciones, que se añaden a la §5 del plan:**

> - La imagen se descarga de Google en cada ejecución. Ni ella, ni sus APK, ni una instantánea del emulador se guardan en la caché de Actions, en artefactos o en el repositorio.
> - Gboard y TalkBack se usan tal cual: no se descompilan ni se modifican. En sus archivos solo se busca la palabra inventada de la prueba (0b.7, paso 6), y al registro va solo «aparece» o «no aparece».
> - Si se aprueban las capturas de DD-4, se hacen sin ningún teclado en pantalla y no se publican.

**O-7. Las notas no pueden callar lo que empeore** (DA-2 y DO-4). DO-4 dice que, si nadie lo prueba de oído, «las notas no dicen nada de accesibilidad», y DA-2 dice lo contrario. No se afirma nada bueno, pero lo que se sepa que empeora se dice. **Sustituye** a esa frase de DO-4:

> Si no hay nadie, R-25 se queda y las notas no afirman nada bueno sobre la accesibilidad. Lo que se sabe que empeora sí se dice.

**Textos para las notas** (van al dictamen de la parte 4, solo si el veredicto es A o B):
- Lo del cursor ya está en O-6 de `abogado-3.0-inicio.md`. Con el veredicto B, o con DO-1 aceptada, «Los campos de contraseña son nuevos» se ajusta a los campos que de verdad cambien.
- Si DO-2 acaba en «no»:
  > Con un lector de pantalla, estos campos ya no leen en voz alta lo escrito, tampoco con «Ver».
- Si DO-2 acaba en «sí», esa línea no sale.

**Por qué no hay más obligación.** La Ley 11/2023, art. 2, tiene una lista cerrada de productos y servicios (banca, comercio electrónico, transporte, libros electrónicos, redes sociales…) y un gestor de contraseñas no está. Verificado en el BOE. La Directiva (UE) 2019/882 la cito de memoria. No es una obligación legal, es la regla de veracidad. DO-2 en «sí» me parece la mejor opción para quien no ve la pantalla.

### Recomendado

- **R-6. R-24, una frase que se puede leer de más.** «No deja leer lo escrito» parece decir que el teclado no lo ve, y ve cada pulsación. Texto:
  > «…pide no aprender, no deja que el teclado relea lo escrito y no copia ni corta. El teclado sigue viendo cada tecla que pulsas. La parte 4 lo mide otra vez sobre la app.»

  R-25 está bien como está.
- **R-7. La variante, si su APK queda como artefacto.** Trae un teclado. Su nombre en Ajustes debe decir «Teclado de prueba de Clavero (no usar)», y el resumen de la ejecución, «No se publica», como `prueba-abort`.
- **R-8. B6 no sale a ningún texto público como «no deja la contraseña en la memoria».** Mide solo la JVM, con ese teclado y letra a letra. Lo que se pega y lo que se compone sí pasa por ella. Los textos sobre la memoria siguen en O-5 del inicio.

---

## Con nombre y sin trabajo ahora

- **F-Droid:** metadatos, receta y descripción de la consulta de red.
- **Google Play:** formularios, exclusión de países y su documento aparte, que solo se traslada.

## Para la revisión final

**Al cerrar la parte P:** `SECURITY.md` y `PUBLICAR.md` ya escritos, el bloque generado de las notas y la lista de R-3.

**Al cerrar la 0 bis:** solo si algún texto sale del diseño.

**Al final de la 3.0, antes de la etiqueta:**
- las notas enteras de `v3.0.0`, con el bloque, los procesadores y el aviso de x86, los campos nuevos, la Cascada y la licencia;
- la política, que todavía dice Apache-2.0 en `docs/privacidad.html:25`;
- la decisión del dueño sobre Francia (O-4) y, antes de 2027, sobre la verificación de Android (O-5).

**Pendiente de verificar:** la versión consolidada del decreto 2007-663 y el art. 30 de la Ley 2004-575, cuando Légifrance responda.

## Fuentes

**Verificadas hoy:**
- GPL-3.0, §§1, 4 y 6 (`LICENSE` del repositorio)
- [Licencia del SDK de Android](https://developer.android.com/studio/terms) y [catálogo de imágenes de Google](https://dl.google.com/android/repository/sys-img/google_apis/sys-img2-3.xml)
- [GitHub, controles comerciales](https://docs.github.com/en/site-policy/other-site-policies/github-and-trade-controls)
- [Reglamento (UE) 2024/2847](https://publications.europa.eu/resource/celex/32024R2847)
- [Ley 11/2023](https://www.boe.es/buscar/act.php?id=BOE-A-2023-11022)
- [Decreto 2007-663, texto original](https://www.arcep.fr/fileadmin/reprise/textes/decrets/d2007-663.pdf)
- [Verificación de desarrolladores de Android](https://developer.android.com/developer-verification)

**De memoria:** Directiva (UE) 2019/882 y art. 30 de la Ley francesa 2004-575.

**Tomado del plan, sin comprobar por mi cuenta:** lo que dice de las *releases* inmutables y de su atestación, y las medidas de reproducibilidad.
