# El director: la 3.0 al lado de la 2.x

Decisión del dueño (23-12-2026): la 3.0 se instala al lado, con otro `applicationId`, y su condición es poder abrir en la 3.0 las bóvedas de la 2.x. Adopto el dictamen del Abogado en su **variante A**, con O-1 a O-5. R27-1, R27-2, R27-3 y R27-6 siguen; R27-4 y R27-5 quedan como se dice aquí.

Solo lectura: he leído el dictamen, el manifiesto, `AutoBackup.kt`, `check-manifest.sh` y los guiones, y he comparado las etiquetas 2.x con `git diff`. No he compilado ni instalado nada.

## R28-1. El identificador

**`io.github.egt17baa.clavero`.**

- **Porqué:** conserva el prefijo de hoy, que es el dominio de GitHub Pages del seudónimo, y cambia solo el último tramo por el nombre que la app tiene desde la 1.3.0. No lleva datos personales ni número de versión, porque el identificador es para siempre.
- **No cambia:**
  - el paquete `app.seguridad`;
  - los formatos y los prefijos de las copias;
  - el alias del Keystore, que es por app y no choca;
  - la etiqueta del portapapeles «Seguridad»;
  - el nombre «Clavero» y `taskAffinity=""`;
  - los sufijos `.pruebaabort` y `.pruebacampo`.
- **Cambia con él:**
  - `app/build.gradle.kts:35`;
  - la autoridad del `FileProvider`, sola, porque es `${applicationId}.compartir` (`AndroidManifest.xml:56`);
  - el permiso `…DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` de androidx, que también sale del identificador (`scripts/check-manifest.sh:44-50`, y sus variantes en `:107-108`);
  - los literales de `AppContainer.kt:135` y `core/PickerPlaces.kt:73`, con sus tests;
  - `AppNameTest` (`:144`, `:159`);
  - los flujos de `.maestro/`;
  - `paquete=` en `scripts/emulador/` (`fa0-08.sh`, `fa0-10.sh`, `sonda-google.sh`, `campo.sh`);
  - los textos de O-5: política `:22`, README y PUBLICAR.
- **No se toca, porque ahí el antiguo es un hecho:**
  - la copia del oráculo (`app/src/test/java/app/seguridad/oraculo/`), que es código de la `v2.1.2`;
  - lo que habla del APK publicado de la 2.1.2 (`apk-2.1.2.sh` y `subida.sh`, que ahora necesitan los dos identificadores);
  - el registro de `docs/`.
- **Guarda nueva en `AppNameTest`:** el identificador antiguo solo aparece en una lista cerrada de archivos.
- **`CLAUDE.md`:** la línea «No cambian» se reescribe: identificador nuevo desde la 3.0, antiguo hasta la 2.1.x.
- **Coste si es un error:** si el nombre cambiara por una marca, el identificador se quedaría con «clavero», como pasó con «seguridad». Es inofensivo.

## R28-2. Las dos apps a la vez

- **Iconos:** no se cambian ni el nombre ni el icono (la 3.0 no trae aire nuevo). Las notas dicen cómo distinguirlas: la nueva empieza vacía, y la información de la app en Android dice la versión.
  - Equivocarse al desinstalar no pierde nada mientras la antigua siga instalada.
  - La 3.0 no mira si la antigua está instalada: pediría `<queries>` en el manifiesto.
- **Copias automáticas en la misma carpeta:** no hace falta cambiar código.
  - Una carpeta solo borra las copias completas que ella misma apuntó, por su id y nunca por el nombre. A6 hace lo mismo (`vault/AutoBackup.kt:98-102` y `:347-352`).
  - La app nueva verá las de la antigua como «copias sin apuntar» y las contará sin borrarlas.
  - **Límite con nombre:** los temporales `.tmp` sí se borran por nombre (`:98-99`, `:349-351`). Si las dos apps copian a la vez en la misma carpeta, una puede cortar la copia en curso de la otra, que falla y se repite. No se pierde ninguna copia completa.
  - Las notas recomiendan otra carpeta para la 3.0.
- **Compartir y abrir:** no hay dos candidatas. `MainActivity` solo declara `MAIN`/`LAUNCHER` (`AndroidManifest.xml:33-43`), así que Clavero no sale en «Abrir con» ni en «Compartir».
- **Permisos:** van por app. La cámara, la carpeta de copias y la huella se dan otra vez en la nueva.
- **Portapapeles:** las dos usan la etiqueta «Seguridad». Como mucho una borra antes un secreto copiado por la otra, que es el lado seguro.
- **Coste si es un error:** confusión entre dos iconos durante la mudanza, y alguien que siga apuntando contraseñas en la antigua. El texto de la variante A lo dice.

## R28-3. `seguridad-antes-de-3-0-` y `emulador-subida`

Con otro identificador, la 3.0 nunca encuentra en su carpeta un archivo de bóveda escrito por una 2.x: `allowBackup="false"`, y lo importado se escribe ya en el formato de hoy.

- **Se conserva el lector de las bóvedas antiguas.** Una copia lleva dentro el archivo de la bóveda tal cual (`vault.json` es `vault.bin`, `subida.sh:12`). Importarla es leer un `seguridad-vault` v2, v3 o v4 con el lector nuevo. Eso es la condición del dueño y la regla de «se leen para siempre».
- **Se retira `emulador-subida`, casos A, B y C.** No se pueden ejecutar: `adb install -r` instalaría al lado. El trabajo pasa a ser el **caso D**, la mudanza con las dos apps instaladas. Ya no hace falta volver a firmar la 2.1.2 con la clave de prueba; se usa el APK publicado, con su suma y su huella antigua.
- **Se retira el disparo de la subida en el sitio.** La copia `seguridad-antes-de-3-0-` (`vault/PendingCoreCopy.kt`) no puede dispararse en ninguna 3.0 publicada, y ninguna versión publicada escribió ese prefijo.
  - Ahora: congelado, sin trabajo nuevo y sin portarlo a Rust.
  - En la parte 3, que reescribe esa capa: se borra, con las revisiones de esa parte.
  - Antes de borrar, el implementador me trae la lista de lo que solo sirve para subir en el sitio un archivo de la 1.x o la 2.x. Como mínimo `PendingCoreCopy`; `PendingUpgrade`, si se confirma.
  - Los archivos `seguridad-antes-de-2-0-` que ya existen se siguen importando como copias.
- **Porqué:** con las dos apps instaladas, la bóveda antigua queda intacta hasta que el usuario la borra. Protege más que la copia previa, y no se porta ni se audita un camino sin usuarios.
- **Coste si es un error:** si un día hiciera falta subir en el sitio, se escribe entonces con su propio diseño.

## R28-4. Cuándo y quién

- **Un solo commit mecánico**, de un implementador, en la línea principal (`ccr-ad702c64-hbv0n0`).
- **Momento:** cuando P y la 0 bis estén unidas a ella, y como **puerta del inicio de la parte 3**. Choca sobre todo con ellas: `campo.sh`, `check-manifest.sh`, `AppNameTest`, `subida.sh`, `WorkflowHardeningTest`. Con los carriles de la parte 2 apenas choca.
- **Si alguna tarda más que el cierre de la parte 2,** entra entonces, y las ramas abiertas lo fusionan el mismo día.
- **Hasta entonces nadie cambia el identificador por su cuenta.** P deja ya de trabajar en los casos A, B y C.
- **Revisión:** la de una tarea normal, más tres comprobaciones:
  - `check-manifest.sh` sobre el APK construido: paquete, autoridad y permiso nuevos;
  - los trabajos del emulador en verde;
  - `AppNameTest` con la guarda nueva.
- **Abogado:** los textos de O-5, con la fecha de la política el día de la fusión en `main`.
- **Coste si es un error:** un literal olvidado. Lo paran la guarda de `AppNameTest` y los emuladores.

## R28-5. La condición del dueño

Qué prueba que la 3.0 abre las bóvedas de cualquier 2.x:

1. **El formato es uno solo en toda la 2.x.** `vault/VaultData.kt`, `Backup.kt`, `Vault.kt` y `Attachments.kt` son idénticos de `v2.0.0` a `v2.1.2` (`git diff` hecho hoy), y la 2.1.3 solo toca `ui/screens/VaultList.kt`. Entre versiones cambia qué datos puede haber (la red wifi desde la 2.1, los contactos), no cómo se escriben. Se apunta con su orden en `medidas` de la parte 3.
2. **Diferencial en la JVM, puerta de la parte 3.** El oráculo de la `v2.1.2` escribe bóvedas y copias con todo tipo de contenido:
   - cada plantilla, y la wifi;
   - 2FA en sus variantes;
   - adjuntos, carpetas y etiquetas;
   - papelera e historial;
   - contactos e identidad;
   - nombre y color;
   - una bóveda vacía y una con Argon2id más débil.

   El lector de Rust las importa y el resultado es igual, entrada por entrada, y los adjuntos byte a byte.
3. **Copias reales de cada APK publicado.** Una hecha por la 2.0.0, otra por la 2.1.0, otra por la 2.1.1 y otra por la 2.1.2, con datos inventados, guardadas como recurso de test. Se generan una vez con el caso D lanzado a mano con cada APK. Cubren lo que el oráculo de la JVM no ve: R8 y Android.
4. **Caso D en el emulador,** con la 2.1.2 publicada y siguiendo al pie de la letra los pasos de la variante A, incluido «Importar como bóveda nueva» para la segunda bóveda. Es puerta de la parte 3 y del APK final. Al terminar, la antigua sigue abriendo su bóveda, y la nueva sigue intacta tras desinstalar la antigua.
5. **La prueba del dueño, antes de la etiqueta.** Instala al lado el APK firmado de `main` e importa sus copias reales. Ya no arriesga nada.

**Las 1.x:** sus copias (v2 y v3) entran por la regla de siempre, con los datos reales que ya tiene la suite pasados por el lector de Rust, sin emulador. El camino aconsejado en las notas sigue siendo actualizar antes a la 2.1.2. Lo de CriptoPanel no se lee desde la 1.3.1.

**Coste si es un error:** una copia que la 3.0 no abre. Con la antigua instalada no se pierde nada, y además se importa en la 2.1.2 de *Releases*.

## Textos para el Abogado Digital (revisión final)

- La variante A de O-2, completada con la lista de lo que hay que volver a poner y con las dos líneas nuevas: cómo distinguir las dos apps y otra carpeta para la copia automática.
- O-1, O-3 y O-4 tal cual.
- O-5 con `io.github.egt17baa.clavero`.

**Pendiente de O-3, antes de publicar:** apuntar las ejecuciones que firmaron y quién tuvo permiso de escritura.

## Revisión experto-seguridad-cripto

Sin hallazgos. Las dos apps no comparten Keystore, proveedor ni permisos. El borrado de copias es por id (`AutoBackup.kt:347-352`). Retirar el camino de subida en el sitio quita superficie.

## Revisión Ingeniero Móvil Senior

La autoridad y el permiso de androidx salen de `${applicationId}`, así que no hay conflicto de instalación. No hay filtros de `VIEW` ni de `SEND` (`AndroidManifest.xml:33-43`). `allowBackup="false"` (`:14`).

## Revisión Doctor Rust PhD

El núcleo no cambia. La parte 3 no porta `PendingCoreCopy`. El lector de v2, v3 y v4 pasa a ser el camino crítico.

## Para `progress.md`

- **Decisión del dueño (23-12-2026):** la 3.0 se instala al lado de la 2.x, con otro `applicationId`. Su condición: abrir en la 3.0 las bóvedas de la 2.x.
- **R28-1 (director):** `io.github.egt17baa.clavero`. No cambian el paquete `app.seguridad`, los formatos, los prefijos, el alias del Keystore, la etiqueta del portapapeles ni el nombre. Cambian con él la autoridad del `FileProvider`, el permiso de androidx, `AppContainer.kt:135`, `PickerPlaces.kt:73`, `AppNameTest`, `check-manifest.sh`, Maestro, los guiones del emulador y los textos de O-5. El oráculo y lo que habla de la 2.1.2 publicada conservan el antiguo. Guarda nueva en `AppNameTest`. Se reescribe «No cambian» en `CLAUDE.md`.
- **R28-2:** sin cambios de nombre ni de icono; las notas dicen cómo distinguirlas. Las copias completas se borran solo por id, así que ninguna app borra las de la otra, ni A6. Límite con nombre: los `.tmp` de la otra app. Las notas recomiendan otra carpeta. No hay «Abrir con» ni «Compartir» hacia Clavero. Sin `<queries>`.
- **R28-3:** se retiran los casos A, B y C de `emulador-subida`; el trabajo pasa a ser el caso D con las dos apps. `PendingCoreCopy` y el disparo de la subida en el sitio quedan congelados, no se portan a Rust y se borran en la parte 3, con la lista traída antes al director. El lector de v2, v3 y v4 se conserva.
- **R28-4:** un solo commit en la línea principal, con P y la 0 bis ya unidas, como puerta del inicio de la parte 3. Si tardan más que el cierre de la parte 2, entra entonces y las ramas lo fusionan el mismo día. P deja ya los casos A, B y C.
- **R28-5:** pruebas de la condición: (1) formato único en la 2.x, por `git diff v2.0.0 v2.1.2`; (2) diferencial en la JVM con el oráculo; (3) copias reales de los APK 2.0.0, 2.1.0, 2.1.1 y 2.1.2 como recursos; (4) caso D con la 2.1.2 según la variante A; (5) el dueño importa sus copias en el APK firmado antes de la etiqueta. Las 1.x, por la regla de siempre.
- **Abogado:** variante A; O-1 a O-5 adoptadas. Pendiente de O-3: la revisión apuntada de las ejecuciones que firmaron y de quién tuvo permiso de escritura.
- **Sin comprobar:** nada compilado ni instalado; si `PendingUpgrade` queda sin uso lo confirma el implementador.
