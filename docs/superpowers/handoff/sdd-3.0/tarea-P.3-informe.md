# 3.0, tarea P.3: el SDK, las build-tools y el NDK, con su suma (informe)

22-12-2026. Rama `local/parte-P`. Código en `a5186afe`. Encargo: «Tarea P.3» de `docs/superpowers/plans/2026-12-22-clavero-3.0-parte-P.md` (AD-11) y R-4 del Abogado.

**Estado:** hecha. Falta verla en la CI.

## Las sumas

Descargados los tres zips de `dl.google.com` y calculadas de nuevo. El SHA-1 de cada uno es el de `repository2-3.xml`, canal estable, y el SHA-256 sale igual que en la tabla del plan.

| Paquete | SHA-1 (catálogo y zip) | SHA-256 |
|---|---|---|
| `platform-37.0_r02.zip` | `ed8ebf7f…7410` | `840b23e8…0e8d` |
| `build-tools_r37_linux.zip` | `70954e99…6ebe` | `01af1793…6060` |
| `android-ndk-r30-linux.zip` | `5107f898…dee9` | `753611f4…4df2` |

El NDK y la plataforma que instala el script son iguales, archivo a archivo, a los que instaló `sdkmanager` en esta máquina. Solo cambian `package.xml` y la marca `.sha256`.

## Qué hay

- `sdk-versions.properties` y `scripts/android-sdk.sh <carpeta> [--solo build-tools]`, con la línea de R-4 debajo de la cabecera.
- `build-apk.yml`: `build` (y `build-firma`, que comparte sus pasos), `nucleo`, `prueba-abort` y `play-bundle` instalan con el script en `$RUNNER_TEMP/android-sdk` y ponen `ANDROID_HOME`, `ANDROID_SDK_ROOT` y `ANDROID_NDK_HOME`. `apksigner` y `aapt2` salen de las 37.0.0 y ya no de «la más nueva que haya».
- `app/build.gradle.kts`: `buildToolsVersion = "37.0.0"`. `check-manifest.sh` usa el `aapt2` fijado y, si no está, para.
- `SdkFijadoTest` (10 tests) y la regla `pinnedSdk` de `WorkflowHardeningTest`, con seis copias alteradas por trabajo y dos más.

## Pruebas

- **Rojo:** los 10 de `SdkFijadoTest` y `whatCompilesTheAppUsesThePinnedSdk`, antes de escribir nada.
- **Verde:** en `:app:testDebugUnitTest`, 82 tests de 8 clases (las tocadas, `EarlyExitPipeTest`, `LicenciaGplTest`, `AppNameTest` y `PublishedFilesNameNoModelTest`), 0 fallos. En `jvm-check`, 40 de 4 clases, 0 fallos. `check-cabeceras.sh`, bien. No se ha pasado la suite entera.
- **El control (paso 4),** con los zips reales y un byte cambiado, primero en las build-tools y después en el NDK, que es el último: las dos veces sale 1, dice que el SHA-256 no cuadra y la carpeta queda vacía. `SdkFijadoTest` lo repite con cada uno de los tres.
- **La compilación (paso 5):** `:app:lintRelease :app:assembleRelease -PfirmaDePrueba=true` con el SDK recién instalado y el otro de la máquina tapado (un montaje vacío, solo para ese proceso): `BUILD SUCCESSFUL`. AGP no instaló nada: en el SDK solo apareció su archivo `.knownPackages`, de 16 bytes.
- Ese APK pasa `check-manifest.sh --release` y `comprobar-so.sh` en las tres ABI. El `aapt2` 36.0.0 y el 37.0.0 dan la misma salida sobre él.

## Cambios sobre el plan y sobre el script de EgtKorin

1. **Se comprueba todo antes de instalar nada.** El de EgtKorin instala uno a uno: con la suma del NDK mal, dejaba puestas la plataforma y las build-tools.
2. **Una suma que falta para el script.** En el de EgtKorin, `$(prop …)` va dentro de los argumentos y su fallo no lo para: una suma vacía coincidía con una marca que no existe y salía «ya instalado». Conviene mirarlo allí; no se ha tocado.
3. **No borra `cmdline-tools`** ni otras versiones de la carpeta.
4. `CrateLicensesTest` fijaba el orden de los pasos de `nucleo` y el nombre de uno: puesto al día.
5. `nucleo` baja también la plataforma y las build-tools, que no usa (unos 130 MB): la interfaz del plan no tiene una opción solo para el NDK.

## A tener en cuenta

- **AGP intenta instalar `platform-tools`** porque no está, y no puede porque en esa carpeta no hay ninguna licencia aceptada. Deja un aviso en el registro. En un SDK con la licencia aceptada sí lo bajaría, sin suma. Se puede cerrar del todo con `android.builder.sdkDownload=false` en `gradle.properties`; no estaba en el encargo.
- **`stripReleaseDebugSymbols` dice que no puede quitar símbolos,** porque AGP busca su NDK por defecto y no el 30. No cambia nada en este APK: ninguna de sus `.so` lleva `.symtab` ni `.debug`.
- **En el SDK compartido de esta máquina** (`/home/user/android-sdk`) se han añadido las build-tools 37.0.0 con el script y `--solo build-tools`: sin ellas, AGP las habría bajado sin comprobar la suma. Lo que había sigue igual.
- **El README (línea 119) y `docs/PUBLICAR.md` (línea 26)** no nombran las build-tools 37.0.0 o citan las 36.0.0. Propuesta: el primero en P.4, que ya repasa esa frase, y el segundo en P.10.
- **Riesgo con nombre (del plan):** el emulador, su imagen y `platform-tools` siguen sin suma. Los trabajos del emulador usan además las build-tools del *runner* (`comun.sh:32`). Son solo de prueba, sin secretos.

## Lo que solo puede decir la CI

- Que los cuatro trabajos compilan con el SDK de `$RUNNER_TEMP`. `play-bundle` y `build-firma` no corren en una rama: no se verán hasta una ejecución de confianza, o los sustituye P.5.
- El espacio en disco del *runner*: el SDK ocupa 2,6 GB, y mientras se instala hace falta además el zip del NDK (739 MB).

## Revisión experto-seguridad-cripto

- **Amenaza:** un zip cambiado en el camino o en el servidor, o un componente que el *runner* o AGP ponen sin que nadie lo mire. La suma se comprueba antes de descomprimir (`android-sdk.sh:75`), y nada llega a su sitio hasta que han pasado los tres (`:140`).
- **Origen de la confianza:** Google solo publica SHA-1. El SHA-256 fija los bytes vistos hoy por TLS; no prueba quién los hizo. Desde aquí, cualquier cambio falla.
- **Falla cerrado:** suma ausente, vacía, repetida o de otra longitud, otro servidor, `http:`, una versión con ruta y un zip de otra versión: todos paran, y los de valores mal puestos, antes de descargar.
- **La marca `.sha256`** dice qué instaló el script; no vuelve a comprobar los archivos ya puestos. En la CI la carpeta es nueva cada vez.
- Ningún secreto cambia de sitio (`signingSecretsOnlyInTrustedRuns`, en verde).

## Revisión Ingeniero Móvil Senior

- El `package.xml` (`android-sdk.sh:96`) hace falta para que AGP reconozca una plataforma con versión menor (37.0).
- Las dos variables apuntan a la misma carpeta: AGP rechaza dos rutas distintas, y el *runner* trae `ANDROID_SDK_ROOT` puesta.
- `compileSdk` sigue en 37 y `targetSdk` en 36. AGP usaba por defecto las build-tools 36.0.0: el APK se empaqueta ahora con las 37.0.0.

## Revisión Doctor Rust PhD

- `nucleo/` y el puente no cambian. El NDK es el mismo (30.0.16248370) y `ANDROID_NDK_HOME` sigue mandando en `gradle/nucleo.gradle.kts:56`.
- Las tres `.so` pasan `comprobar-so.sh`: páginas de 16 KB, solo `JNI_OnLoad` y las instrucciones de AES en arm64.

## Textos para el Abogado Digital (revisión final)

- La línea de R-4, literal, en `scripts/android-sdk.sh:4`. Los zips no se suben como artefactos.
- El script viene de EgtKorin, del mismo titular y con la misma licencia; el commit de origen está en el mensaje y en el propio script. No entra nada de terceros en el APK.
