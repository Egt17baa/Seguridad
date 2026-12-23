# 3.0, tarea P.6: el archivo de fuentes y la compilación reproducible (informe)

Encargo: `docs/superpowers/plans/2026-12-22-clavero-3.0-parte-P.md`, «Tarea P.6» (O-7, RP-25; O-1 y O-2 del dictamen del Abogado sobre las partes P y 0 bis).

## Qué hay

| Archivo | Qué hace |
|---|---|
| `scripts/publicar/fuentes.sh` | De un commit saca `Clavero-X.Y.Z-source.tar.gz`, su `.sha256`, `LICENSE.txt` y `NOTICE.txt`. Antes de darlo lo vuelve a leer: los archivos del commit y ninguno más, cada uno con su contenido y sus permisos, a nombre de `root` y con la fecha del commit. Si algo no cuadra, no da nada. `--control` prueba 21 casos (23 desde la ronda) |
| `scripts/publicar/comparar-apk.py` | Dice si dos APK son el mismo archivo. Si no: qué entradas faltan, sobran, cambian de orden o de contenido; en qué byte y en qué parte de la `.so` o del `.dex` empieza el cambio; los bytes de alrededor, y los textos que solo lleva uno, con las rutas primero. `--control` prueba 8 casos |
| `scripts/publicar/reproducir.sh` | Descomprime el archivo de fuentes en otra carpeta, compila con `CARGO_HOME` y `GRADLE_USER_HOME` vacíos y sin caché de compilación, y compara. Después mira las rutas en las tres `.so` y ejecuta los dos controles que tienen que fallar |
| `scripts/nucleo/comprobar-so.sh` | Rechaza además una `.so` con la ruta de `$HOME`, `$CARGO_HOME`, `$RUSTUP_HOME`, `$GITHUB_WORKSPACE` o `$RUNNER_TEMP`, estén donde estén. Antes solo miraba `/home/`, `/root/` y `/Users/` |
| Trabajo `reproducible` | Etiquetas `v*` y a mano. Sin secretos y de solo lectura. `firma` espera a que pase |

- **Una CI basta para saber por qué no sale igual:** el informe sale en el registro y en el resumen, y el APK recompilado queda en el artefacto `Clavero-recompilado`.
- **Lo que se publica es lo que se ha compilado:** el trabajo compila el mismo `.tar.gz` que deja en `Clavero-fuentes`, y no lo deja si el APK no sale igual. Su SHA-256 es la salida `fuentes` del trabajo, para que P.8 lo compare antes de publicar.
- **El artefacto descargado va a `$RUNNER_TEMP`** y se compara con la suma que dio `build`.

## Qué lleva el archivo de fuentes, y qué no

- Lleva el commit entero, que es lo que pide O-7. El control exige por su nombre la licencia, el `NOTICE`, `LICENSES/Apache-2.0.txt`, las licencias de terceros, las dos de la copia de Twofish y lo que hace falta para compilar.
- No lleva los crates ni las bibliotecas de Maven. Las notas de la versión dicen dónde están (O-1, en P.8).
- **Nada de fuera de Git:** ni archivos sin confirmar ni cambios sin confirmar. En las cabeceras solo van `root`, la fecha del commit y su hash. La configuración de Git de quien lo ejecuta (permisos, saltos de línea, atributos) no lo cambia, y un `.gitattributes` que quite o altere un archivo hace que se rechace.

## Cambios sobre el plan

1. **Un guion más, `reproducir.sh`.** El plan ponía esos pasos en el flujo. Así se puede ejecutar fuera de la CI, y es lo que he hecho.
2. **El paso 4 no es solo del trabajo `reproducible`:** está en `comprobar-so.sh`, que también usan `build` y `nucleo`.
3. `fuentes.sh` rechaza además un número de versión que no es el `versionName` de ese commit.

## Pruebas

- **Rojo antes:** 8 fallos de 31 en `FuentesTest`, `WorkflowHardeningTest` y `EarlyExitPipeTest`.
- **La reproducción, el 23-12-2026, en esta máquina:** `reproducir.sh` desde el archivo de fuentes de `0a2bea1c`, en otra carpeta de otra longitud y con el SDK en otra ruta, da **el mismo APK, byte a byte** (`0f8ee87e1a8a61bcbf7bde0ea411a16b6728384d0176b534ff50e2876b92ab21`). Tardó 13 min 26 s con los controles.
  - `GRADLE_USER_HOME` y `CARGO_HOME` estaban vacíos, pero Gradle leyó las dependencias ya descargadas de una caché de solo lectura (`GRADLE_RO_DEP_CACHE`). En la CI se descargan.
  - `0a2bea1c` es el commit anterior a esta tarea, que no cambia el código de la app ni su compilación.
- **El control que tiene que fallar, falla:** la `.so` de arm64 compilada sin `--remap-path-prefix` la rechaza `comprobar-so.sh`. Con esa `.so` metida en el APK, `comparar-apk.py` señala la biblioteca, el byte y las rutas que solo lleva una.
- **Controles:** `fuentes.sh --control`, 21 casos; `comparar-apk.py --control`, 8 casos.
- **Cambios a propósito:** 7 en `fuentes.sh` y 3 en `comparar-apk.py`, cazados.
- **Suite entera, con la ronda de P.5 ya puesta, el 23-12-2026:** `:app`, 3 185 tests sin fallos, con `assembleDebug`, `lintDebug`, `lintRelease` y las cuatro comprobaciones; `jvm-check`, 3 048 tests sin fallos.

## Ronda de la revisión (`tarea-P.6-revision.md`)

| Hallazgo | Qué se ha hecho |
|---|---|
| **P6-1** | `ReproducirTest`: `reproducir.sh` con un `gradlew`, un `cargo` y un `comprobar-so.sh` de mentira, y `comparar-apk.py` y `gradle-complementos.sh` de verdad. Once cambios a propósito, todos cazados: ignorar la comparación, comparar el APK consigo mismo, copiar el artefacto, las cachés de la máquina, la caché de compilación, las tres `.so` y el control de las rutas. |
| **P6-2** | README: `rustup` y `cargo-ndk` 4.1.2 en «Compilar», y el apartado «Repetir el APK publicado». Un test compara esas versiones con las de la CI. |
| **P6-3** | `build` y `reproducible` piden Temurin **21.0.13.1+2**, que es la que usó `build` en la CI #187 (su registro la da entera), y la dejan en el resumen. `jvm-check`, `prueba-abort` y `prueba-campo` siguen con `21`: de ellos no sale nada que se publique. |
| **P6-4** | En P.8: `publicar` saca los dos textos del `.tar.gz` ya comparado y vuelve a escribir los `.sha256`. |
| **P6-5** | `comparar-apk.py` dice qué entrada está dos veces, y en cuál de los dos, y nombra la zona de firma. |
| **P6-6** | `fuentes.sh` rechaza lo que vaya detrás del final del tar, si no son ceros, y lo que vaya detrás del gzip. Dos casos más en `--control`: 23. |
| **P6-7 y P6-8** | Límites escritos en el plan de P.10. |

**P6-3, comprobado con la acción de verdad:** `setup-java` en el mismo SHA que usa la CI, ejecutado aquí, acepta `21.0.13.1+2` y deja ese JDK. No lo toma de la caché de la máquina de GitHub, donde esa versión figura como `21.0.13+2`: lo descarga de Adoptium en cada ejecución (la acción compara su SHA-256 con el que da la API de Adoptium). Si esa descarga falla, `build` falla. Subir de parche pide cambiar el YAML, `exactJdk` y el README, y un test exige los tres.

**Pruebas de la ronda** (con la del repaso de P.5): rojo antes, 5 fallos de 39 en los cinco tests que cambian; después, 39 en verde. Las lagunas que solo eran de los tests se han visto cerradas estropeando los guiones a propósito: C16, C17 y C18 en `comprobar-firma.py`, y una contraseña al resumen y otra a un archivo junto al APK en `firmar.sh`; las cinco dan ya rojo. La suite entera, en `tarea-P.8-informe.md`.

## Lo que solo puede decir la CI

- Que sale igual entre **dos máquinas distintas**: **visto en la CI #187** (23-12-2026), con `build` y `reproducible` en verde, cada uno en la suya.
- Que el trabajo cabe en sus 60 minutos con las cachés vacías: en la #187 tardó 9 minutos.
- Con el JDK exacto de la ronda, las dos cosas están por ver en la CI siguiente.
- Que `firma` sigue saltándose en la rama.

## Lo que deja para P.8

- `publicar` descarga `Clavero-fuentes` en `$RUNNER_TEMP` y compara su SHA-256 con `needs.reproducible.outputs.fuentes`.

## Revisión experto-seguridad-cripto

- **Cadena de suministro:** el APK que se firma sale también, byte a byte, del código que se publica. Un cambio hecho solo en la máquina de `build` se vería, porque `firma` espera a `reproducible` (`WorkflowHardeningTest`, `reproducibleJob`).
- **Lo que no prueba:** las dos compilaciones usan la misma CI, el mismo flujo y las mismas herramientas. Si una de ellas estuviera alterada, las dos saldrían igual. No es una comprobación de terceros, y no se dice que lo sea (O-2).
- **Falla cerrado:** un archivo ilegible, uno que falta o un control que no se comporta como debe paran el trabajo.
- **Privacidad:** ni el archivo de fuentes ni las `.so` llevan rutas ni usuarios de la máquina.
- Ningún secreto ni permiso nuevo. Las sumas de las dependencias se comprueban como siempre.

## Revisión Ingeniero Móvil Senior

- Se compara el APK de `:app:assembleRelease` sin firmar, con R8 y con el perfil de arranque: es el que se firma.
- Se compila con `--no-build-cache`, un `GRADLE_USER_HOME` vacío y una carpeta de otra longitud. El SDK y el NDK son los fijados. El JDK no lo era: `java-version: 21` toma el parche que traiga cada máquina (P6-3, corregido en la ronda).
- `app/build.gradle.kts` no cambia.

## Revisión Doctor Rust PhD

- `nucleo/` no cambia, ni las opciones de compilación de `gradle/nucleo.gradle.kts`.
- `--remap-path-prefix` cubre `CARGO_HOME`, `RUSTUP_HOME` y la carpeta del núcleo. El control compila la `.so` de arm64 sin él y `comprobar-so.sh` la rechaza, así que la comprobación ve lo que tiene que ver.

## Textos para el Abogado Digital (revisión final)

- README, «Integración continua»: la viñeta de **reproducible**, la de **firma** y la tabla.
- El texto de O-2 para `PUBLICAR.md` va en P.10. No se ha adelantado nada de él.
- README, «Compilar» y «Repetir el APK publicado» (P6-2). Acaba en «el código publicado da el APK publicado. No dice nada más…» (P6-8).
- **Pregunta 1, la fuente de las dependencias (GPL-3.0, §1 y §6):** el archivo lleva todo lo propio y los guiones de compilación, pero no el código de los crates ni de las bibliotecas de Maven, solo sus versiones y sumas. ¿Basta con que las notas digan dónde está cada una, como hace O-1?
- **Pregunta 2, la información de instalación (GPL-3.0, §6):** el archivo no lleva la clave de firma. Quien modifique la app la instala firmada con su propia clave, después de desinstalar la original. ¿Conviene decirlo, y dónde?
