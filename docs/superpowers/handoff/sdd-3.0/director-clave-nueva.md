# El director: la clave de firma nueva

La decisión del dueño no se reabre: clave nueva, sin recuperar la antigua. Con ella retiro **R26** entero y la regla de **R20-2** («los secretos del repositorio no se borran hasta que una copia del dueño haya firmado con `746398ea…`»). RP-22 sigue.

Solo lectura: no he ejecutado nada ni he visto los ajustes de GitHub. Las órdenes de `keytool` no las he probado en Termux.

## R27-1. La clave

- **Tipo:** RSA de 4096 bits, almacén PKCS12 (una sola contraseña), alias `clavero`, 10 000 días, `-dname "CN=Egt17baa"` y nada más. La orden está en «Para el dueño»; las contraseñas las pide `keytool` por teclado.
- **Para que no se repita:** la contraseña se apunta **antes** de crear la clave, en dos sitios (su gestor y papel), y se teclea leyéndola del apunte. Así queda probado el apunte, no la memoria.
- **Copias:** dos del `.p12`, en dos sitios distintos, uno de ellos fuera del móvil. Cada una se comprueba con `sha256sum` y abriéndola con `keytool -list` con la contraseña leída del apunte.
- **Repetición:** `docs/PUBLICAR.md` §5 gana un paso antes de cada versión: «abre tu copia del almacén y mira la huella».
- **Porqué:** RSA 4096 es lo que ya dice PUBLICAR §4 y deja abierto Play. Lo que falló fue el apunte de la contraseña, no el archivo.
- **Coste si es un error:** otra clave nueva y otra mudanza de todos los usuarios.

## R27-2. El orden, y cuándo se cierra C-3

1. El dueño crea la clave, la comprueba y da la huella nueva, que es pública.
2. **Borra ya los cuatro `SEGURIDAD_*` del repositorio.** Es irreversible: nadie volverá a firmar con `746398ea…`, ninguna 2.1.x se podrá actualizar encima y se pierde para siempre la rotación de firma v3 (habría pedido una firma más con la clave antigua).
3. **Los secretos nuevos no se ponen todavía.** Irán solo al entorno `firma`, con su revisor y su regla de etiquetas, cuando la parte P esté cerrada y justo antes de la primera firma real. Hasta entonces GitHub no guarda ninguna clave.
4. **C-3 queda cerrado** cuando el paso 2 esté hecho y la comprobación del paso 7 (rama `claude/prueba-secretos`) dé `VACIO`.

- **Arreglo urgente de la 2.1.x antes de la 3.0:** se firmaría con la clave nueva, porque no habrá otra. Sus usuarios harían entonces la mudanza por copia, y la 3.0 se instalaría después encima.
- **Coste si es un error:** un arreglo urgente pide que el dueño ponga antes los secretos, unos diez minutos. Si copia mal un secreto, `comprobar-firma` falla sin publicar nada y se repite.

## R27-3. La huella

La cambia el implementador de la parte P, en una tarea propia y revisada, cuando el dueño dé la nueva. Llega a `main` con el PR de la 3.0. Desde ahora hay **dos** constantes:

- **La nueva**, para lo que se firme:
  - `UPLOAD_CERT_SHA256` (`.github/workflows/build-apk.yml:33`);
  - `WorkflowHardeningTest.kt:433`;
  - `scripts/publicar/bloque-notas.md:5`;
  - `docs/PUBLICAR.md` §1, el README y `CLAUDE.md`.
- **La antigua, con nombre propio**, donde es un hecho de lo ya publicado:
  - `scripts/emulador/apk-2.1.2.sh:18`, cuyo comentario dice hoy «la misma constante que en build-apk.yml» y dejará de ser verdad;
  - las comprobaciones de P.11 sobre `v2.1.3`;
  - un test que exija que las dos sean distintas.
- **Lo que no se toca:** las auditorías y los traspasos antiguos.
- **Textos:** PUBLICAR §4 se reescribe (solo hablaba de Play). PUBLICAR §1 y el README llevan las dos huellas y la fecha del cambio.

**Coste si es un error:** una constante sin cambiar hace fallar la firma, que es el lado seguro.

## R27-4. Quien ya tiene la app

**Garantías, todas puerta del cierre de la parte 3 y, otra vez, del APK final:**

- **Caso D nuevo en `scripts/emulador/subida.sh`.** Usa el APK publicado de la 2.1.2 tal cual, sin volver a firmarlo:
  1. crea una bóveda con entradas, un adjunto, papelera y un 2FA, más una segunda bóveda;
  2. exporta una copia de cada una y pasa «Comprobar una copia»;
  3. desinstala e instala el APK nuevo;
  4. importa la primera copia desde la pantalla sin bóveda y la segunda como bóveda nueva.

  Las dos vías de importación existen hoy (`ui/screens/VaultBackup.kt:195`, `VaultPickerScreen.kt:227`). El caso compara cuentas y contenido.
- **Copias de cada generación** (v2, v3 y v4, manuales, automáticas y las `seguridad-antes-de-…`) leídas por el lector de Rust. Es la regla de siempre, que ahora es el camino real.
- **Vuelta atrás:** los APK antiguos siguen en *Releases*, así que una copia que la 3.0 no leyera se importa en la 2.1.2.
- **Lo que se pierde,** con la lista exacta sacada del código por el implementador:
  - los ajustes;
  - la huella, que hay que activar otra vez;
  - las carpetas de la copia automática y su permiso;
  - la lista propia de copias: las viejas se quedan en la carpeta y la app nueva no las rota ni las borra.

**Textos:**

- **Notas de `v3.0.0` y README,** arriba del todo y con pasos numerados: Android no la instala encima; desinstalar **borra la bóveda**; antes, una copia de **cada** bóveda, comprobada, y la contraseña de la copia a mano.
- **Las copias automáticas sirven** para quien desinstaló sin exportar: va dicho en los mismos textos.
- **El porqué:** «La clave de firma cambió en la 3.0. No se debe a ninguna filtración conocida.»
- **La web y el manual** se repasan con lo mismo.
- **En la app,** ningún texto nuevo salvo que falte «Importar copia» en la primera pantalla.

**La 2.1.x no avisa.** Avisar pediría firmar con la clave que se borra, y la app no tiene canal. Bastan las notas, el README y la web; con tan pocos usuarios, el dueño puede decírselo en persona.

**Abogado:** una adenda corta ahora, sobre si el aviso de pérdida de datos pide algo más que las notas. No bloquea los pasos de la clave. Todos estos textos van a su revisión final.

**Coste si es un error:** alguien pierde su bóveda por desinstalar sin una copia válida de cada una.

**Pregunta al dueño, la única.** ¿Quieres que la 3.0 se instale **al lado** de la antigua, con otro `applicationId`?

- **Qué gana:** la mudanza deja de ser destructiva. Se exporta de la vieja, se importa en la nueva, se comprueba y solo entonces se borra la vieja.
- **Qué cuesta:** unas 80 apariciones mecánicas (flujos de Maestro, tests, `AppNameTest`), dos iconos durante un tiempo y un identificador nuevo para siempre.
- **Por qué se puede:** nada de fuera depende del actual. No está en Play, y `app/build.gradle.kts:34` dice que solo queda fijo al publicarse allí. El proveedor de archivos usa `${applicationId}` y no hay permisos propios.
- **Recomiendo que sí.** Es un gestor de contraseñas, y el primero en mudarse es él. Si dice que no, vale todo lo de arriba tal cual.

## R27-5. Lo ya hecho

- **`emulador-subida` (casos A, B y C)** y la copia `seguridad-antes-de-3-0-` se quedan como están, porque siguen probando el camino de instalar encima. Ningún usuario de un APK publicado pasará ya por él, así que dejan de ser la puerta que protege a los usuarios: lo es el caso D.
- **No se construye más sobre ese camino.** Lo que quede pendiente solo para la subida encima desde la 2.1.x vuelve a mí para recortarlo.
- **El control de firma de `subida.sh`** (un APK con otra clave no actualiza al publicado) pasa a describir lo que verá el usuario.
- **Parte 3:** su cierre añade el caso D y las copias de cada generación.

**Coste si es un error:** se mantiene código de un camino sin usuarios. Es barato y ya está hecho.

## R27-6. La clave antigua después

- **Dónde queda:** borrados los secretos, solo en la copia del dueño, cuya contraseña no conoce nadie.
- **Riesgo que queda:** que alguien la hubiera sacado antes (sin indicios) o rompiera esa copia. Podría firmar una actualización falsa para quien siga en la 2.1.x. Necesita además que la víctima instale un APK de fuera de *Releases*; contra quien esté en la 3.0 no sirve.
- **Qué se hace:**
  - el dueño borra también sus copias del almacén antiguo, que ya solo son un riesgo;
  - el README y PUBLICAR dicen que no habrá más APK con la huella antigua y que solo valen los de *Releases*.

**Coste si es un error:** ninguno nuevo. Conservar la copia antigua solo daría opciones que el dueño ya ha descartado.

## Revisiones

- **Revisión experto-seguridad-cripto:** borrar ya los secretos cierra C-3 en su forma más fuerte. La firma sigue siendo solo v2 (`scripts/publicar/firmar.sh:38`). La confianza en la huella nueva viene del repositorio y de la cuenta, no de una firma cruzada.
- **Revisión Ingeniero Móvil Senior:** con otra firma y el mismo `applicationId`, Android rechaza instalar encima con un mensaje que no explica nada; por eso las notas van arriba. `allowBackup="false"` (`AndroidManifest.xml:14`): la copia del sistema no ayuda.
- **Revisión Doctor Rust PhD:** sin cambios en el núcleo. El lector de copias de Rust (parte 3) pasa a ser el camino crítico de la mudanza.

## Para el dueño

1. Inventa una contraseña larga. Apúntala **antes** en tu gestor y en papel.
2. En una terminal, en una carpeta privada:
   ```
   cd ~
   keytool -genkeypair -v -storetype PKCS12 -keystore clavero-firma.p12 -alias clavero -keyalg RSA -keysize 4096 -sigalg SHA256withRSA -validity 10000 -dname "CN=Egt17baa"
   ```
   Teclea la contraseña leyéndola del papel. No la pongas nunca en la orden.
3. Saca la huella y la suma:
   ```
   keytool -list -v -keystore clavero-firma.p12 -alias clavero | grep 'SHA256:'
   sha256sum clavero-firma.p12
   ```
4. Copia `clavero-firma.p12` fuera del móvil. En **cada** copia repite el paso 3 con la contraseña del papel: tienen que salir la misma suma y la misma huella.
5. Dime la línea `SHA256:` (es pública).
6. En GitHub: *Settings → Secrets and variables → Actions → Repository secrets*, y borra los cuatro `SEGURIDAD_*`. **No pongas los nuevos todavía:** te aviso al cerrar la parte P.
7. Borra tus copias del almacén antiguo.
8. Contesta: ¿la 3.0 se instala al lado de la antigua, con otro identificador (recomendado), o en su sitio?

## Para `progress.md`

- **Decisión del dueño (23-12-2026):** clave de firma nueva; la antigua no se recupera. Distribución por GitHub.
- **R27-1 (director):** RSA 4096, PKCS12, alias `clavero`, `CN=Egt17baa`, 10 000 días. La contraseña se apunta antes y se teclea desde el apunte. Dos copias, comprobadas con `sha256sum` y `keytool -list`. PUBLICAR §5 gana el paso de abrir la copia antes de cada versión.
- **R27-2:** el dueño borra ya los cuatro `SEGURIDAD_*` del repositorio (irreversible). Los nuevos van solo al entorno `firma`, con la parte P cerrada y antes de la primera firma. C-3 se cierra con el borrado y el `VACIO` del paso 7. Un arreglo urgente de la 2.1.x se firmaría con la clave nueva. Quedan retirados R26 y la regla de R20-2; RP-22 sigue.
- **R27-3:** dos constantes. La nueva en `UPLOAD_CERT_SHA256`, sus tests, `bloque-notas.md`, PUBLICAR §1, README y `CLAUDE.md`; la antigua, con nombre propio, en `apk-2.1.2.sh` y en lo que compruebe lo ya publicado. PUBLICAR §4 se reescribe. Tarea propia de la parte P, cuando el dueño dé la huella.
- **R27-4:** la mudanza es por copia. Puerta de la parte 3 y del APK final: caso D en `subida.sh` (2.1.2 publicada, dos bóvedas, adjunto, exportar, comprobar, desinstalar, instalar e importar) y las copias de cada generación en el lector de Rust. Notas, README, web y manual con los pasos arriba y la lista de lo que se pierde. La 2.1.x no avisa. Adenda del Abogado ahora y textos a su revisión final.
- **Pregunta abierta al dueño:** `applicationId` nuevo para instalar al lado. El director lo recomienda.
- **R27-5:** `emulador-subida` y `seguridad-antes-de-3-0-` se quedan sin más trabajo. Lo pendiente solo para la subida encima vuelve al director.
- **R27-6:** el dueño borra sus copias del almacén antiguo. README y PUBLICAR dicen que no habrá más APK con la huella antigua.
- **Sin comprobar:** las órdenes en Termux, los ajustes del entorno `firma` y la lista exacta de lo que no va en una copia.
