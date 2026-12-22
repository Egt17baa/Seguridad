# Clavero 3.0, parte 1: dictamen del Abogado Digital sobre los textos de la 1.8 y la 1.8 bis

- **Fecha de referencia:** 22-12-2026. Código leído en `a08913ba`; la 1.8 bis se está haciendo en el mismo árbol y no se ha revisado.
- **Objeto:** los textos de la pantalla sin núcleo (R8-5), los avisos de la Cascada (R8-20), la frase de las notas y de «Novedades» sobre los cifrados (Ruling del 9-12-2026) y el texto de detección de «Cifrar texto».
- **Alcance:** solo lectura del código y de los documentos. No se ha ejecutado nada ni se ha probado en un móvil. No es la revisión final de la 3.0: estos textos vuelven a pasar por ella.

## Veredicto

**Se pueden usar, con cambios.** Hay cinco obligatorios (O-1 a O-5) y cinco recomendados (R-1 a R-5).

- Los textos de la pantalla sin núcleo van en la buena dirección, pero dejan abiertas tres formas de perder la bóveda: borrar los datos de la app, bajar la copia de otro sitio y el texto de la ABI, que no avisa de nada.
- Los dos avisos de la Cascada valen tal cual.
- La frase de las notas necesita dos precisiones para ser cierta.
- El texto que nombra los seis cifrados sigue siendo cierto y no se toca.

## 1. Hechos comprobados en el código

| Hecho | Evidencia |
|---|---|
| Desinstalar borra las bóvedas: están en el almacenamiento privado, sin copia del sistema ni traspaso a otro móvil. Borrar los datos de la app desde Android hace lo mismo | `AndroidManifest.xml`, `allowBackup="false"`; `res/xml/data_extraction_rules.xml` |
| Las copias automáticas o exportadas a una carpeta del usuario siguen después | `SeguridadApp.kt`, `SafBackupTarget` |
| Puede haber hasta 10 bóvedas, no una | `CLAUDE.md`, decisiones de la 2.0 |
| Sin núcleo no se crea el contenedor. Solo se borran temporales de `cacheDir`, entre ellos la copia que se había compartido | `SeguridadApp.kt`, `onCreate`; `Arranque.kt`, `borrarRestos` |
| El resultado de la carga dura todo el proceso: volver a la app sin que el proceso muera enseña lo mismo | `Nucleo.kt`, `estado()` |
| La autoprueba también falla por falta de memoria | `Nucleo.kt`, `decidirCarga` |
| `NO_CARGA` sale con cualquier `LinkageError` o `SecurityException`. No demuestra que la copia esté dañada: también da ese error el sistema si no puede cargar la biblioteca por falta de memoria, o si la app se ejecuta como x86 en un dispositivo x86 que declara además ARM por traducción | `Nucleo.kt`, `decidirCarga`; `NucleoTexts.kt`, `textoSinNucleo` |
| El APK sí se instala en un móvil x86 de 32 bits, encima de una 2.1.x con su bóveda, y ahí enseña `NUCLEO_ABI` | `build-apk.yml:173-176`, que exige `lib/x86/`; `branch-review-parte-0.md:51` |
| El APK de GitHub y el de Google Play llevan firmas distintas: uno no se instala encima del otro | `docs/PUBLICAR.md` §3.3 |
| La Cascada es AES-256, Twofish-256 y Serpent-256, una capa tras otra | `aead.rs:73-85`; `Crypto.kt:32` |
| La detección lee el algoritmo de la cabecera y conoce los seis | `Crypto.kt`, `inspectText` y `Aead.of` |

## 2. Marco jurídico, en proporción

- Con los hechos que el proyecto da por ciertos (particular sin ánimo de lucro, app gratuita y libre, sin anuncios ni donaciones, sin recibir datos), ninguna norma impone una redacción concreta para estas pantallas.
- La normativa de contenidos digitales, la Directiva (UE) 2019/770 y su transposición en el TRLGDCU, parte de un empresario y de un precio o unos datos personales a cambio, y la propia Directiva excluye en ciertas condiciones el software libre y gratuito (art. 3.5.f). No parece aplicable. No se ha vuelto a consultar su vigencia en fuentes oficiales para este dictamen, y la conclusión no depende de ello.
- La exención de garantía de la GPL-3.0 (secciones 15 y 16) no es motivo para dejar un texto que induzca a un error previsible. En Derecho español, la responsabilidad por dolo no se puede excluir de antemano (art. 1102 CC), y una instrucción de la propia app que haga perder los datos es justo lo que hay que evitar.
- Por eso los **O-n** se exigen por la regla de veracidad del proyecto y por prudencia ante un daño irreversible, no por una obligación legal específica.

## 3. Obligatorios

### O-1. `NUCLEO_NO_CARGA`: no afirmar el daño y cerrar las salidas que borran la bóveda

**Motivos:**
- «Está incompleta o dañada» se afirma como un hecho y el código no lo sabe (§1).
- «Vuelve a instalarla encima» falla si el APK viene de otro sitio (la firma es distinta). Android rechaza la instalación, y la salida que le queda a la persona es desinstalar.
- Solo se avisa de desinstalar. Borrar los datos en los ajustes de Android, un remedio habitual cuando una app no abre, también borra las bóvedas.
- Reiniciar el móvil es la forma sencilla y sin peligro de asegurar un proceso nuevo.

**Texto:**

> Clavero no se abre porque no ha podido cargar una de sus partes. Puede que esta copia de la app esté incompleta o dañada. No desinstales Clavero ni borres sus datos, aunque Android te lo pida para instalar otra copia: se borrarían las bóvedas de este móvil y solo te quedarían las copias que hayas guardado fuera de la app. Reinicia el móvil y abre Clavero otra vez. Si sigue igual, instala encima la misma versión o una más nueva, descargada del mismo sitio que la que tienes.

### O-2. `NUCLEO_AUTOPRUEBA`: los mismos cierres

**Motivos:**
- Le faltan el aviso de no borrar los datos y el de «el mismo sitio».
- «Cierra la app del todo» no dice cómo. La forma segura de hacerlo, «Forzar detención», está en los ajustes de la app, cerca de la opción de borrar los datos.
- «En este móvil» atribuye el fallo al móvil, y puede ser una falta de memoria pasajera. «Esta vez» es cierto en los dos casos.
- «Tus copias» incluye en lenguaje corriente la copia de una foto que se estaba compartiendo, y esa sí se borra al arrancar. «Las copias de tus bóvedas» es exacto.
- «Cuando la haya» da por hecho que habrá una versión nueva que lo arregla. «Si sale» no lo promete.

**Texto:**

> Clavero comprueba su cifrado cada vez que arranca, y esta vez la comprobación ha fallado. Por eso no se abre. No ha cambiado tus bóvedas, las copias de tus bóvedas ni tus ajustes. No desinstales Clavero ni borres sus datos: se borrarían las bóvedas de este móvil y solo te quedarían las copias que hayas guardado fuera de la app. Reinicia el móvil y abre Clavero otra vez. Si sigue igual y sale una versión más nueva, instálala encima, descargada del mismo sitio que la que tienes.

### O-3. `NUCLEO_ABI`: también avisa de no desinstalar

**Motivo:** no estaba en el encargo, pero sale en la misma pantalla y tiene el mismo riesgo, sin ningún aviso. Quien actualice una 2.1.x en un dispositivo x86 de 32 bits tiene su bóveda dentro, lee que la app «no funciona» y lo normal es que la desinstale. La primera frase, la de O-7 del inicio, no cambia y sigue sin prometer otra versión.

**Texto:**

> Esta versión de Clavero no funciona con el procesador de este móvil. Si ya tenías aquí una bóveda, no desinstales Clavero ni borres sus datos: se borrarían las bóvedas de este móvil y solo te quedarían las copias que hayas guardado fuera de la app.

### O-4. Las notas y «Novedades»: «por separado» y dónde

**Motivos:**
- «Ya no se ofrecen Twofish-256 ni Serpent-256» se lee como que la app deja de usarlos para lo nuevo, y la Cascada los usa los dos.
- «Para cifrar textos y archivos nuevos» es demasiado amplio: cifrar para un contacto usa otro cifrado y no deja elegir. Hay que nombrar las dos herramientas.
- «Se sigue abriendo igual» no es seguro: Twofish es ahora bastante más lento (R-14). «Se puede seguir abriendo» sí es cierto.

**Texto para las notas de GitHub:**

> En «Cifrar texto» y «Cifrar archivo» se puede elegir entre AES-256, ChaCha20, Camellia-256 y Cascada. Twofish-256 y Serpent-256 ya no se ofrecen por separado, aunque la Cascada los sigue usando. Lo que cifraste con ellos se puede seguir abriendo con la misma contraseña o clave.

**Texto para «Novedades» de Google Play:**

> • «Cifrar texto» y «Cifrar archivo» ofrecen AES-256, ChaCha20, Camellia-256 y Cascada. Twofish-256 y Serpent-256 ya no salen por separado; lo cifrado con ellos se puede seguir abriendo.

**Condiciones:** sale si la lista de la etiqueta es exactamente esa. Si Camellia-256 deja de ofrecerse por la regla del dueño del 9-12-2026, se cambian la lista y la segunda frase. «Novedades» se cuenta entera al cerrar (menos de 500 caracteres, con las líneas de O-6 del inicio). Los textos no dicen que los dos cifrados sean inseguros ni explican el motivo, y así debe seguir.

### O-5. La descripción de AES-256 en el selector: «acelerado por el hardware del móvil»

**Motivo:** se vio al revisar el selector. La 3.0 se publica también para ARM de 32 bits (`armeabi-v7a`), y el crate `aes` 0.9.4 solo tiene para ARM la vía con instrucciones de AES en 64 bits (`aarch64`); en 32 bits va por software. En un móvil de 64 bits sin esas instrucciones, también. La frase es falsa en esos móviles, y además acompaña a un aviso que compara velocidades.

**Texto** (`Crypto.kt`, `detail` de `AES_256_GCM`):

> AES-256-GCM: el estándar mundial; muchos móviles lo aceleran por hardware

**Plazo:** antes de la etiqueta `v3.0.0`. No bloquea la 1.8 bis, que por su Ruling no toca `crypto/`.

## 4. Aprobados sin cambios

- **Aviso de la Cascada en «Cifrar texto»:** «Más lenta que las demás opciones.» Hace las tres capas, una de ellas AES-256. Frente a ChaCha20 y Camellia-256 no es cierto «por construcción», como dice R8-20, sino por lo lento de Twofish: lo confirma la medida de la 1.9. Si esa medida lo desmintiera, el aviso se cambia.
- **Aviso en «Cifrar archivo»:** «Más lenta que las demás opciones. Con archivos grandes puede tardar bastante.» Es claro, sale antes de elegir y no promete un tiempo. No hace falta una cifra.
- **Detección** (`SecurityToolsScreen.kt:430`): «No hace falta elegir el algoritmo: se detecta solo (AES-256, ChaCha20, Twofish-256, Serpent-256, Camellia-256, Cascada).» **Sigue siendo cierto** y tiene que nombrar los seis, porque habla de lo que se abre, no de lo que se ofrece. No debe pasar a la lista de cifrados ofrecidos.

## 5. Recomendados

- **R-1. Avisar antes de actualizar a quien tenga un x86 de 32 bits.** Cuando ve la pantalla ya no puede exportar ni volver a la versión anterior sin desinstalar. En las notas de GitHub, tras la frase de los procesadores de O-6 del inicio:
  > Si tu móvil o tablet tiene un procesador x86 de 32 bits, no actualices: la 3.0 no se abre ahí. Si vas a actualizar, exporta antes una copia de tu bóveda.

  Además, O-6 del inicio dice que «Play filtra los procesadores solo». Con `lib/x86/` en el paquete, eso no se puede dar por hecho: hay que comprobarlo en Play Console antes de publicar y, si no los filtra, excluir esos dispositivos.
- **R-2. Avisar de la lentitud al abrir**, solo si la medida de la 1.9 en arm64 la confirma frente a la 2.1.x. La Cascada y Twofish-256 también se abren más despacio, y ahí no hay ningún aviso. En las notas de GitHub:
  > Cifrar o abrir un archivo grande con la Cascada, y abrir uno cifrado con Twofish-256, puede tardar más que en la versión anterior.
- **R-3. Ajustar R-14 en el registro.** Dice que «ningún texto publicado habla de la velocidad de Twofish o de la cascada», y el aviso aprobado lo hace. Texto:
  > Excepción de R-14: los avisos de la Cascada en el selector (R8-20) y, si se usa, la frase de las notas de `abogado-1.8-textos.md`, R-2. Ninguno da cifras ni dice «tiempo constante».
- **R-4. La descripción de la Cascada**, «tres cifrados con claves independientes». Las tres claves se derivan de la misma contraseña o clave: son distintas, pero quien tenga esa contraseña las tiene todas. Texto para `Crypto.kt`, junto con O-5:
  > AES-256 → Twofish-256 → Serpent-256: tres cifrados seguidos, cada uno con su propia clave, derivada de la tuya
- **R-5. `README.md:52`, en la parte 7.** Texto:
  > **Cifrar y descifrar texto y archivos** con AES-256-GCM, ChaCha20-Poly1305, Camellia-256 o la Cascada (AES-256, Twofish-256 y Serpent-256), con contraseña (Argon2id) o con una clave AES-256 aleatoria. Lo cifrado antes con Twofish-256 o Serpent-256 se sigue pudiendo abrir.

  `docs/PUBLICAR.md:100` puede seguir como está: habla de los algoritmos que usa la app, y los usa todos. El manual se ajusta igual en el paso 7.W.

## 6. Para quien lo aplique

- Los tests que fijan los textos (`NucleoFuenteTest`, `AutopruebaTest`) cambian con ellos, y los comentarios KDoc de `NucleoTexts.kt` se ajustan: `NO_CARGA` no demuestra que la copia esté dañada.
- Los tres textos de la pantalla son más largos que los de ahora. Se acepta: son avisos, no explicación, y no van bajo «Más información». `NucleoAbiScreen` no tiene desplazamiento, así que en una pantalla pequeña, girada o con letra grande el final podría quedar cortado. Hace falta que se pueda desplazar (criterio técnico del Ingeniero Móvil Senior) para que el aviso se lea entero.
- Si `experto-seguridad-cripto` o el Ingeniero Móvil Senior ven un problema técnico en algún texto, se busca otro que satisfaga a todos y se apunta.
