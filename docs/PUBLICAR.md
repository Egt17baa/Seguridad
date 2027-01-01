# Firmar y publicar Clavero

Cómo se publica una versión en GitHub, desde la 3.0. Es el único sitio donde se publica. Lo de Google Play está aparte, sin fecha: [`PUBLICAR-PLAY.md`](PUBLICAR-PLAY.md).

Clavero se llamaba «Seguridad» hasta la 1.2.2. El nombre visible cambió en la 1.3.0. Los nombres de los secretos (`SEGURIDAD_*`) y el del flujo (`build-apk.yml`) siguen siendo los de siempre.

## 1. La clave y su huella

El APK de *Releases* se firma con la **clave de subida**: un almacén de claves y sus contraseñas, que en GitHub van en los cuatro secretos `SEGURIDAD_*` ([README](../README.md#firma)). Android solo instala una versión encima de otra si las firma la misma clave y son la misma app.

**La clave cambió el 23-12-2026, para la 3.0** (decisión del dueño). Huella SHA-256 del certificado de la nueva (es pública, no es un secreto):

```
45:62:1D:A9:61:89:D2:3D:3E:6B:25:D1:6A:24:85:4F:56:2E:C9:9B:D1:A0:01:25:5F:21:18:7C:D7:79:89:D8
```

Con `apksigner verify --print-certs` sale así: `V2 Signer: certificate SHA-256 digest: 45621da96189d23d3e6b25d16a24854f562ec99bd1a001255f21187cd77989d8`. Es también `UPLOAD_CERT_SHA256` en `.github/workflows/build-apk.yml`: la CI no da por buena ninguna otra, tampoco la antigua.

Los catorce APK publicados de la 1.1.1 a la 2.1.2 llevan la antigua (comprobado el 22 y el 23-12-2026):

```
74:63:98:EA:37:06:5C:F0:F3:B2:AC:A2:23:FB:8C:DB:79:16:7C:B4:C5:3B:8D:21:EF:E3:C0:71:17:93:DF:9E
```

Con la clave antigua no se firma ninguna versión más, y su huella solo sirve para comprobar esos APK. Si sale `C0:01:4D:F6:…:18:34`, el APK lleva la clave de prueba pública (`app/debug.keystore`) y no se distribuye: cualquiera puede firmar una «actualización» con esa clave.

La clave nueva es RSA de 4096 bits, en un almacén PKCS12 (`clavero-firma.p12`) con el alias `clavero` y una sola contraseña. Para ver su huella:

```bash
keytool -list -v -keystore clavero-firma.p12 -alias clavero | grep SHA256
```

### Dónde está la clave

- **Los cuatro `SEGURIDAD_*` del repositorio ya están borrados** (23-12-2026). Eran los de la clave antigua: no se recuperan, y no hace falta.
- **Los nuevos van solo al entorno `firma`,** nunca al repositorio, cuando la parte P de la 3.0 esté cerrada y justo antes de la primera firma. Hasta entonces, GitHub no guarda ninguna clave que sirva.
- **La contraseña se apunta antes de crear la clave,** en tu gestor de contraseñas y en papel, y se teclea leyéndola del apunte. Así se prueba el apunte y no la memoria.
- **Dos copias del almacén,** una de ellas fuera del móvil. En cada una, la suma (`sha256sum`) y la huella (la orden de arriba, con la contraseña del apunte) tienen que salir iguales.
- **Las copias del almacén antiguo se borran:** ya solo son un riesgo.

Un almacén **nunca** va a Git: `.gitignore` ya ignora `*.p12`, `*.jks` y `*.keystore` (salvo la clave de prueba).

## 2. Descargar el APK e instalarlo

1. En GitHub, abre el repositorio → *Releases* → la última versión.
2. Descarga `Clavero-vX.Y.Z.apk` (hasta la 1.2.2, `Seguridad-vX.Y.Z.apk`) y compruébalo (apartado 6).
3. En el móvil, permite instalar apps de esa fuente e instálalo. Después puedes volver a quitar ese permiso.

Solo se publican versiones con etiqueta. La `v2.1.3` está en *Releases* sin ningún archivo: se publicó antes de adjuntar el APK y ya no se puede cambiar. Los APK de *Actions* son para probar.

Un APK firmado con la clave de subida y otro firmado con la de prueba no se actualizan entre sí: Android pide desinstalar, y al desinstalar se borra la bóveda. Exporta antes una copia.

> Si algún día Clavero se publica en otra tienda que firme con su propia clave, su APK y el de GitHub no se podrán actualizar entre sí: habrá que exportar la bóveda, desinstalar e importarla.

**No instales una versión más vieja encima de otra más nueva.** Android rechaza un `versionCode` menor, pero dos compilaciones de la misma versión llevan el mismo, y entonces instala la más vieja encima de la nueva sin avisar si la clave es la misma. Una compilación más vieja puede borrar, al guardar, ajustes que no conoce. Para probar varias, usa una bóveda de prueba.

> **Verificación de desarrolladores de Android.** Desde el 30-9-2026, Android la exige en Brasil, Indonesia, Singapur y Tailandia a las apps que se instalan desde tiendas participantes. Google anuncia que en 2027 la extenderá a todas las apps en los móviles certificados de todo el mundo. Quien publica solo fuera de Google Play se registra en Android Developer Console. Antes de 2027, el dueño decide si se registra y mira qué datos personales pide y cuáles se ven.

### De la 2.x a la 3.0

La 3.0 se instala al lado de la 2.x, como una app aparte, y lo guardado pasa con una copia de cada bóveda. Los pasos están en el README, [Si ya usas Clavero: cómo pasar a la 3.0](../README.md#si-ya-usas-clavero-cómo-pasar-a-la-30). Van también arriba del todo en las notas de `v3.0.0`.

### Desde la 1.1.0 o anterior

**En la 1.1.1 cambia el identificador** (`app.seguridad` → `io.github.egt17baa.seguridad`). Para Android es otra app: no se actualiza encima de la anterior. Para pasar:

1. En la app antigua, si usas la copia automática, **desactívala** (Ajustes → Copia automática). Si las dos apps escriben copias en la misma carpeta, la rotación de cada una borra las copias de la otra.
2. Exporta la bóveda: en la 1.1.0, Ajustes → Exportar bóveda (archivo `.sgbak`, con los adjuntos); en la 1.0.x, la exportación es un `.json`. La nueva importa los dos.
3. Instala la nueva, importa la copia con la contraseña maestra y comprueba que se abre.
4. En la nueva, vuelve a configurar lo que no viaja en la copia: los ajustes (bloqueo, portapapeles, coste de Argon2id), la huella y la carpeta de la copia automática.
5. Desinstala la antigua.

**La 1.2.0 se instala encima de la 1.1.1** (mismo identificador y misma firma) y conserva la bóveda, pero después de abrirla con la 1.2 no se puede volver a la 1.1: la bóveda pasa a la versión 3 y la 1.1 no puede usarla (con la maestra no la abre y con la huella no puede guardar cambios; no se pierden datos). Conviene exportar una copia `.sgbak` antes de actualizar.

## 3. Publicar en GitHub, paso a paso

El flujo publica él solo, al final, y pide dos aprobaciones. **No abras *Releases* ni crees nada en la web:** con la `v2.1.3` se publicó la *release* a mano antes de que tuviera el APK, quedó inmutable y vacía, y ese nombre ya no se puede volver a usar.

1. **Las notas:** `docs/versiones/vX.Y.Z.md`, en la rama ([cómo se escriben](versiones/README.md)). El `versionName` y el `versionCode`, en `app/build.gradle.kts`.
2. **La fusión en `main`,** con un PR en verde. No firma ni publica nada.
3. **Una firma de prueba, sin etiqueta:** *Actions → Build APK → Run workflow*, desde `main`. Aprueba **firma** cuando te lo pida. Apunta los dos SHA-256: el del APK **sin firmar** (resumen de **build**) y el del firmado (resumen de **comprobar-firma**). Descarga el artefacto `Clavero-apk` y descomprímelo. Antes de instalarlo, calcula el SHA-256 del `Clavero.apk` descargado: tiene que ser el del resumen de **comprobar-firma**. El artefacto es `Clavero-apk`, no `Clavero-apk-prueba`. En el móvil sirve el «Laboratorio de hashes» de la 2.x, o `sha256sum` en Termux. Si no coincide, no lo instales. Después, instálalo en el móvil y pruébalo. Si algo falla, se arregla con otro PR y se repite.
4. **La etiqueta,** sobre ese mismo commit, desde un ordenador que ya tenga el repositorio. [Desde el móvil](#la-etiqueta-desde-el-móvil), con Termux. Desde la web no: ahí una etiqueta solo se crea con una *release*, que es lo que dejó vacía la `v2.1.3`. Si no tienes ordenador ni Termux, no sigas.

   ```bash
   git fetch origin
   git tag vX.Y.Z <commit>
   git push origin refs/tags/vX.Y.Z
   ```

   Solo vale `vX.Y.Z`, mayor que todas las anteriores y sobre un descendiente de sus commits. No pongas etiquetas de prueba ni `-rc`. Desde aquí y hasta que esté publicada, no fusiones en `main` nada que cambie `.github/workflows`: GitHub puede no dejar crear la *release*.
5. **Espera a que pida la primera aprobación.** Antes se han compilado y comprobado las mismas cosas que en el paso 3, y **puerta** ha mirado la etiqueta. En el resumen de la ejecución, comprueba que el SHA-256 del APK **sin firmar** es el que apuntaste. Si no lo es, recházala.
6. **Aprueba `firma`:** firma el APK y no publica nada.
7. **Con comprobar-firma en verde, aprueba `publicacion`: publica, y no tiene vuelta atrás.** Antes, mira que el SHA-256 del APK firmado también es el que apuntaste.
8. **Espera a comprobar-publicada,** que descarga lo publicado y lo compara. En verde, ya se puede anunciar.

Aprueba solo lo que hayas lanzado tú. Si el trabajo que pide la aprobación se llama **build-firma** o **play-bundle**, es el flujo de antes de la 3.0: recházalo.

Si mientras una versión espera una aprobación sale otra más nueva, cancela la ejecución de la anterior.

Si una ejecución desde `main` no arranca y dice `ambiguous object name: 'refs/remotes/origin/main'`, hay una etiqueta con ese nombre, que no debería existir. Si no la has creado tú, mira antes quién puede escribir en el repositorio (apartado 5) y no apruebes ninguna firma hasta saberlo. Después, bórrala con `git push origin --delete refs/tags/refs/remotes/origin/main` y vuelve a lanzarla.

> **Países.** GitHub no permite limitar las descargas por país. Las exclusiones de Francia (con ultramar), Rusia y Bielorrusia son solo para Google Play, si algún día se publica allí. En Francia, la norma exime a quien importa un medio de cifrado para su propio uso (decreto 2007-663, anexo 1, categoría 12.a); no hemos encontrado una exención igual para quien lo publica. Es un riesgo conocido, aceptado por el dueño, y no se presenta como resuelto.

### La etiqueta, desde el móvil

Con Termux, una terminal para Android. Cambia `<commit>` por el commit entero del paso 3 y `vX.Y.Z` por la versión. Ve de una en una y no sigas si algo no sale como dice aquí.

1. **Un testigo de GitHub para esto,** en la web: *Settings → Developer settings → Personal access tokens → Fine-grained tokens → Generate new token*. En *Expiration*, un día. En *Repository access*, *Only select repositories* y solo `Seguridad`. En *Permissions*, *Contents*: *Read and write*, y nada más. No cierres la página: el testigo solo se enseña una vez.
2. **Descargar el repositorio,** sin testigo, que es público:

   ```bash
   pkg install git
   git clone --no-checkout https://github.com/Egt17baa/Seguridad.git clavero-etiqueta
   cd clavero-etiqueta
   ```

3. **Mirar el commit.** La primera orden enseña el commit y su título. La segunda dice «está en main»; si no dice nada, para:

   ```bash
   git --no-pager log -1 --format='%H %s' <commit>
   git merge-base --is-ancestor <commit> refs/remotes/origin/main && echo "está en main"
   ```

4. **Poner la etiqueta,** que todavía está solo en el móvil. La segunda orden tiene que enseñar el mismo commit:

   ```bash
   git tag vX.Y.Z <commit>
   git rev-parse 'refs/tags/vX.Y.Z^{commit}'
   ```

   No añadas `-a`, `-s` ni `-m`: la etiqueta llevaría el nombre y el correo que tenga puestos Git, y serían públicos.

5. **Enviarla.** En *Username*, `Egt17baa`. En *Password*, pega el testigo: no se ve nada al pegarlo, y es normal. No lo escribas en una orden ni en la dirección, porque quedaría en el historial. `-c credential.helper=` hace que Git no lo guarde.

   ```bash
   git -c credential.helper= push origin refs/tags/vX.Y.Z
   ```

   Si GitHub la rechaza y habla de `workflow`, al testigo le falta el permiso *Workflows*: *Read and write*. Añádelo y repite solo esta orden.

   Si se corta o da otro error, no te fíes de `Everything up-to-date`: mira con la primera orden del paso 6. Si enseña la etiqueta con su commit, está puesta. Si no enseña nada, repite solo la orden de este paso. Para dejarlo o empezar de nuevo antes de enviarla: `cd ..`, `rm -rf clavero-etiqueta` y borra el testigo (paso 7).
6. **Comprobar y recoger.** La primera orden enseña la etiqueta con su commit:

   ```bash
   git ls-remote origin refs/tags/vX.Y.Z
   cd ..
   rm -rf clavero-etiqueta
   ```

7. **Borra el testigo** en la misma página de GitHub (*Delete*), aunque caduque solo. El testigo puede seguir en el portapapeles: copia otra cosa encima. No lo enseñes en una captura.

Sigue en el paso 5 de arriba.

## 4. Si algo falla

Antes de publicar, todo se puede repetir. Después, solo cabe otra versión.

| Dónde se paró | Qué ha pasado | Qué hacer |
|---|---|---|
| **build**, **nucleo**, **misma-so**, **miri**, **jvm-check**, **reproducible**, **ensayo-firma** o **ensayo-publicar** | Nada se ha firmado | Si fue la red, *Re-run failed jobs*. Si es el código, hace falta un arreglo en `main` y otra etiqueta mayor |
| **puerta** | La etiqueta no se puede publicar o un entorno no está bien, y dice por qué. Nada se ha firmado | Si la etiqueta está mal, bórrala y pon la buena. Si ya hay una *release* con ese nombre, saca otra versión. Si es un entorno, corrígelo (apartado 5) y repite el trabajo; si no se ha podido leer, repítelo |
| **firma** | No hay APK firmado | Mira qué secreto falta (el mensaje da su nombre, nunca su valor) y repite el trabajo |
| **comprobar-firma** | El APK firmado no es el que se comprobó, o la huella no es la de la clave nueva (apartado 1) | No apruebes `publicacion`. Si la huella es otra, revisa los secretos del entorno |
| **publicar**, y dice que el borrador está borrado | No se ha publicado nada | Repite ese trabajo |
| **publicar**, y dice que queda un borrador | No se ha publicado nada | En *Releases*, borra solo el borrador que nombra («INCOMPLETO, no publicar…») y repite ese trabajo |
| **publicar**, y dice que se pidió publicar y no se sabe si se ha hecho | Puede estar publicada | Mira *Releases* y el trabajo **comprobar-publicada** antes de repetir nada |
| **publicar**, y dice «publicada, pero…» | Está publicada y no se puede deshacer | Mira **comprobar-publicada**. Si dice «no inmutable», activa *Enable release immutability* (apartado 5) antes de la versión siguiente |
| Cancelaste la ejecución con **publicar** en marcha | Puede estar publicada, y **comprobar-publicada** no corre | Mira *Releases* antes de repetir nada |
| **comprobar-publicada** | Está publicada y algo no cuadra | Si es solo la atestación, repite el trabajo pasados unos minutos. Si cambia un archivo o la firma, avisa en el README y saca otra versión |

No borres una *release* inmutable: su etiqueta tampoco se podría volver a usar.

## 5. Ajustes de GitHub

Los pasos, uno a uno, están en el README, [Entorno de firma](../README.md#entorno-de-firma). Repásalos antes de la primera etiqueta de la 3.0 y después de cambiar cualquier ajuste. No se ven desde el repositorio: solo los puedes comprobar tú.

- [ ] **Tu copia de la clave se abre,** al cerrar cada parte de la 3.0 y antes de cada versión: abre el almacén con la contraseña del apunte y mira que la huella es la del apartado 1.
- [ ] **Nadie más puede escribir en el repositorio:** mira *Settings → Deploy keys* y *Settings → Integrations → GitHub Apps*, y apunta el resultado antes de publicar la 3.0. Si hay algo que no reconoces, no publiques: el texto de por qué cambia la clave tiene que volver antes al Abogado Digital.
- [ ] **Entorno `firma`:** tú como revisor, solo la rama `main` y las etiquetas `v*`, sin salto de administradores y con los cuatro `SEGURIDAD_*`.
- [ ] **Entorno `publicacion`, creado a mano:** tú como revisor, solo las etiquetas `v*`, sin salto de administradores y sin secretos. Si no existe, GitHub lo crea sin protección; por eso **puerta** se para si falta uno de los dos entornos, si no pide revisor o si no limita sus ramas y etiquetas.
- [ ] ***Releases* inmutables:** *Enable release immutability*, activado (*Settings → General → Releases*).
- [ ] ***Workflow permissions*** de Actions en solo lectura, sin crear ni aprobar PR.
- [ ] **El *ruleset* de las etiquetas `v*`,** activo: crear, mover y borrar, con su lista de omisión revisada.
- [ ] **La etiqueta `apache-2.0-final`,** protegida con un *ruleset* que impida borrarla, moverla y hacer *force push*, y lo mismo con `web-apache-2.0-final` cuando exista. La CI (`scripts/check-etiqueta-licencia.sh`) detecta el cambio, pero no lo impide.
- [ ] ***Secret scanning* y *push protection*,** activados (*Settings → Advanced Security*): sin ellos, ningún control pararía la subida de un secreto por error.
- [ ] **`main` protegida:** sin nadie en la lista de omisión, sin borrar ni *force push*, con PR obligatorio (0 aprobaciones, solo *Merge*) y con `build`, `jvm-check` y `nucleo` como comprobaciones obligatorias, con la fuente *GitHub Actions*.
- [ ] **`miri` obligatoria, al preparar el PR de la 3.0:** añade a mano a esas comprobaciones `miri (boveda)` y `miri (resto)`, con la misma fuente. Son dos nombres: uno que diga solo `miri` no llegaría nunca y bloquearía el PR. Añade también `misma-so`, igual. Antes no, porque en `main` esos trabajos aún no existen.
- [ ] **Ningún `SEGURIDAD_*` en los secretos del repositorio** (apartado 1).
- [ ] **La prueba de una rama** con `PRESENTE`/`VACIO` da `VACIO`, y un push directo a `main` se rechaza.

## 6. Comprobar una versión

Con los archivos de la *release* en una carpeta, y `apksigner` del SDK:

```bash
sha256sum --check Clavero-vX.Y.Z.apk.sha256 Clavero-X.Y.Z-source.tar.gz.sha256
apksigner verify --print-certs Clavero-vX.Y.Z.apk
```

La huella tiene que ser la del apartado 1 que le toca a esa versión: la nueva desde la 3.0 y la antigua de la 1.1.1 a la 2.1.2. Las sumas solo dicen que la descarga está entera: están en el mismo sitio que los archivos.

Con `gh`, la atestación de GitHub:

```bash
gh release verify vX.Y.Z -R Egt17baa/Seguridad
gh release verify-asset vX.Y.Z Clavero-vX.Y.Z.apk -R Egt17baa/Seguridad
```

> La CI compila dos veces el APK sin firmar, la segunda desde el archivo de fuentes y en otra carpeta, y no sigue si no salen idénticos. El APK publicado es ese, con la firma añadida. Para repetirlo, compila el archivo de fuentes y compáralo con `scripts/publicar/comprobar-firma.py`.
>
> GitHub genera una atestación de cada *release* inmutable, con su etiqueta, su commit y sus archivos. Dice qué se publicó y que no ha cambiado; no dice que la app no tenga fallos.

Para repetirlo, en Linux x86_64, con lo que pide el README en [Compilar](../README.md#compilar) y el JDK exacto, Temurin 21.0.13.1+2, que descarga y comprueba `scripts/jdk.sh`:

```bash
export ANDROID_HOME=/ruta/al/android-sdk
jdk="$(bash scripts/jdk.sh /ruta/a/otra/carpeta/nueva)" && export "$jdk" && \
  bash scripts/publicar/reproducir.sh Clavero-X.Y.Z-source.tar.gz Clavero-sin-firmar.apk /ruta/a/una/carpeta/nueva
python3 -I scripts/publicar/comprobar-firma.py --sin-firmar /ruta/a/una/carpeta/nueva/Clavero-recompilado.apk \
  --firmado Clavero-vX.Y.Z.apk --huella 45621da96189d23d3e6b25d16a24854f562ec99bd1a001255f21187cd77989d8
```

De dónde sale `Clavero-sin-firmar.apk`, y qué hacer si ya no está, lo dice el README en [Repetir el APK publicado](../README.md#repetir-el-apk-publicado).

**Lo que esto dice y lo que no.** Dice que el código publicado da el APK publicado. No dice que el APK no tenga fallos. Además:

- La suma del `.tar.gz` depende de la versión de `gzip`: si lo haces tú otra vez, puede salir otra suma con el mismo contenido.
- Las dos compilaciones de la CI usan el mismo flujo, las mismas acciones, imagen, SDK, complementos y sumas. Un complemento malo, con su suma aceptada, daría dos veces el mismo APK malo.
- Los guiones que comparan corren en la máquina donde acaba de correr Gradle.
- La segunda compilación solo corre con una etiqueta o a mano, no en cada PR.

## 7. Cambiar la clave y firmar en local

**Firmar en local:** con `scripts/publicar/firmar.sh`, como dice el README en [Firma](../README.md#firma). `assembleRelease` deja el APK sin firmar. Con `-PfirmaDePrueba=true` sale firmado con la clave de prueba pública, que no se debe distribuir.

**Si se pierde la clave o alguien la tiene,** hay que hacer otra, y todos los que tengan Clavero instalada tendrán que exportar la bóveda, desinstalar e instalar la nueva: Android no acepta otra firma encima. Es una decisión del dueño, con ese coste delante.

1. Crea la clave nueva, con la contraseña ya apuntada (apartado 1) y sin ponerla nunca en la orden:

   ```bash
   keytool -genkeypair -v -storetype PKCS12 -keystore clavero-firma.p12 -alias clavero \
     -keyalg RSA -keysize 4096 -sigalg SHA256withRSA -validity 10000 -dname "CN=Egt17baa"
   ```

2. Cambia los cuatro `SEGURIDAD_*` del entorno `firma`. En un almacén PKCS12 las dos contraseñas son la misma.
3. Cambia la huella, con un PR, en el apartado 1, en `UPLOAD_CERT_SHA256` de `.github/workflows/build-apk.yml`, en `scripts/publicar/bloque-notas.md`, en `SECURITY.md`, en el README y en `WorkflowHardeningTest`. La que deja de usarse se queda escrita como la de sus versiones. Sin eso, la CI no da por buena la firma.
4. Si alguien la tiene, avisa en el README y en los avisos de seguridad del repositorio, con lo que hay que hacer ([`SECURITY.md`](../SECURITY.md)).

## 8. La web, la política y la compilación local

**La web:** con cada versión, repasa la web y el manual de la rama `gh-pages`, como dice su README. Solo se fusiona con la *release* ya publicada.

**La política:** se escribe en `docs/privacidad.html` de `main`, y GitHub Pages la sirve desde una copia idéntica en `gh-pages`. Cuando cambie, pon su fecha el día de la fusión en `main` y copia el archivo a `gh-pages` cuando toque; hasta entonces, la web sigue sirviendo la anterior. Con la 3.0, la copia se hace después de publicar.

**Antes de cada versión,** en local:

```bash
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleRelease :app:checkLicense --no-daemon --max-workers=1
./gradlew -p jvm-check test --no-daemon --max-workers=1
```

Y la lista de comprobaciones manuales del [README](../README.md#comprobaciones-manuales-en-el-móvil), con el **APK de release** (con R8) en un móvil: crear la identidad, cifrar y abrir un mensaje y un archivo, y firmar y verificar.

## 9. Acciones pendientes del dueño

Lo que no se puede decidir ni hacer desde el repositorio:

- [ ] **Los dos emuladores, antes de fusionar el PR final de la 3.0** (auditoría de la parte 1, AU3-4, 22-12-2026): con `main` ya dentro de la rama y sobre su último commit, lanza el flujo a mano desde la rama (*Actions → Build APK → Run workflow*, con la rama elegida) y comprueba que **emulador**, **emulador-16k** y **emulador-subida**, el de la mudanza, salen en verde. El de la mudanza es el caso D, con la 2.1.2 y la 3.0 instaladas a la vez (R28-3). En `main` no corren, a propósito, así que después de fusionar ya no se pueden pasar. Si después entra otro commit en la rama, se repite. Si alguno falla, no se fusiona: R-16 del diseño dice qué se hace con la guarda.
- [ ] **El flujo semanal de avisos** (`.github/workflows/avisos.yml`; R14-21 del director, 22-12-2026): ejecuta `cargo deny check advisories` y `cargo audit` sobre los crates del núcleo y, desde la parte P, pregunta a OSV por los módulos de Gradle y por las acciones (`scripts/avisos-osv.py`). No se puede probar antes de fusionar la 3.0 en `main`, porque GitHub solo ejecuta un `schedule` desde la rama por defecto. El día de la fusión, lánzalo a mano (*Actions → Security advisories → Run workflow*) y comprueba que sale en verde: es una puerta del PR final. Si más adelante falla, el correo puede no llegarte: GitHub manda los avisos de un flujo programado a quien lo creó o a quien cambió después su `cron`, y si se desactiva y se vuelve a activar, a quien lo reactivó ([documentación de GitHub, avisos de los flujos](https://docs.github.com/en/actions/concepts/workflows-and-actions/notifications-for-workflow-runs)). Por eso, ese mismo día, desactívalo y vuelve a activarlo desde tu cuenta (*Actions → Security advisories → «…» → Disable workflow* y, después, *Enable workflow*), y comprueba en los ajustes de notificaciones de tu cuenta que las de Actions están activadas. Hasta entonces, los avisos se ven en el trabajo **nucleo** de cada ejecución de la CI, y ningún texto dice que se revisen cada semana. Después, dos límites de GitHub: en un repositorio público desactiva el `schedule` tras 60 días sin actividad, y hay que volver a activarlo a mano en *Actions*; y con mucha carga puede retrasarlo o saltárselo ([documentación de GitHub, `schedule`](https://docs.github.com/en/actions/reference/workflows-and-actions/events-that-trigger-workflows#schedule)).
- [ ] **Marca «Clavero»** (revisión final del Abogado Digital, P-1). Haz la búsqueda oficial en TMview, EUIPO, OEPM y WIPO, en la clase 9, por los riesgos CLAVIS y CLAVISTER. Decide si presentas una marca española en la clase 9 (la tasa electrónica que dio la propuesta de nombre es de 127,88 €). Mientras no esté registrada, no uses «®».
- [ ] **El logo de la 2.1, sigue pendiente** (O-4 del dictamen del Abogado sobre el icono, `docs/superpowers/handoff/sdd-2.1/abogado-2.1-logo-CL.md`; sustituye al logo de la 2.0 y a su O-C1): busca anterioridades por imagen con `docs/play/icono-512.png` y también con la imagen de referencia de la que sale, en TMview y en la WIPO Global Brand Database, con los códigos de Viena del dictamen, en las clases 9, 42 y 45, y en las tiendas de apps. Si sale algo cercano, se cambian detalles del logo antes de publicar, siempre con la llave atravesando el monograma (O-6). Mira también la marca CLAVERR del Reino Unido antes de Play (R-6). Apunta en `docs/superpowers/handoff/sdd-2.1/progress.md` que se hizo, cuándo y con qué resultado, sin datos tuyos.
- [x] **Antes de publicar por qué cambia la clave:** apuntar las ejecuciones que firmaron con la antigua, quién las lanzó y quién ha tenido permiso de escritura en el repositorio. Sin eso no se escribe «No hay indicios de que alguien la haya copiado o usado». Hecho el 23-12-2026: `docs/superpowers/handoff/sdd-3.0/ejecuciones-firma-antigua.md`.
- [ ] **Las notas de `v2.1.2`:** añadir arriba «**Para pasar a la 3.0 hace falta una copia de cada bóveda.** No desinstales esta versión sin leer antes los pasos en las notas de la 3.0.»
- [ ] **La web y el manual, el mismo día que la 3.0:** el aviso encima del botón de descarga, los pasos para pasar a la 3.0 y las dos huellas, cada una con sus versiones.
- [ ] **La fecha de la política** (O-7), el día de la fusión, y su copia a `gh-pages` (apartado 8).
- [ ] **Verificaciones pendientes de la revisión final** (§4 del dictamen): con acceso a EUR-Lex, Légifrance y eCFR, que no respondieron el 31-10-2026, confirmar los puntos marcados «pendiente de verificar»: el art. 2.2 de la Directiva (UE) 2024/2853 (DRPD) y sus fechas; el art. 69.3 y el calendario del Reglamento (UE) 2024/2847 (CRA); las fechas del AI Act; el Anexo I del Reglamento (UE) 2021/821; las EAR (§734.3(b)(3)); la exención 12.a del decreto 2007-663, y que Australia no tiene decisión de adecuación.
- [ ] **La verificación de desarrolladores de Android** (O-5): antes de 2027, decide si te registras (apartado 2). Es lo que más puede afectar a instalar Clavero desde GitHub.
- [x] **Francia** (O-4): el dueño sigue como hasta ahora y acepta el riesgo (22-12-2026; apartado 3, «Países»).

## 10. F-Droid y Google Play

Son opciones, sin fecha y sin nada empezado.

- **F-Droid:** aplazado. La compilación reproducible lo deja más cerca, pero faltan los metadatos y la receta.
- **Google Play:** [`PUBLICAR-PLAY.md`](PUBLICAR-PLAY.md). Sus trabajos ya no están en la CI y se rehacen desde el historial.
