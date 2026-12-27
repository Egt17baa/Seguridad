# Revisión de `scripts/jdk.sh` (`2a62b187`)

**Veredicto sobre `2a62b187`: se une.** No hay hallazgos Críticos, Altos ni Medios. Hay dos Bajos y dos Informativos, y ninguno toca la clave. Recomiendo arreglar B-1 antes de lanzar la CI: es poco cambio y es el único sitio donde un trabajo sigue con el Java de la máquina.

## Hallazgos

**B-1 (Bajo). Si `jdk.sh` falla, dos trabajos de emulador siguen con el Java de la máquina.**
- **Dónde:** `.github/workflows/build-apk.yml:1248` (`emulador`) y `:1673` (`emulador-canario`).
- **Cómo se da:** el paso que ejecuta `arrancar.sh` lleva `if: ${{ !cancelled() }}`, así que corre aunque el paso del JDK haya fallado. `sdkmanager` y `avdmanager` (`scripts/emulador/arrancar.sh:46` y `:53`) usarían entonces el Java de la máquina.
- **Impacto:** el trabajo queda en rojo igualmente, sin secretos y solo en ejecuciones a mano fuera de `main`. Los APK tampoco se descargan, porque esos pasos sí se saltan. Pero incumple la condición 4 de R74, y el test no lo ve.
- **Corrección:** que ese `if` exija también que el JDK se instaló. Con `id: jdk` y `steps.jdk.outcome == 'success'` hay que cambiar `jdkStep` en el test, que compara el paso línea a línea. Conviene que `jdk()` rechace un `!cancelled()` o un `always()` sin esa condición en un paso que ejecute Java.
- **Los demás trabajos se paran:** los otros `!cancelled()` de pasos dependen del resultado del arranque o de `esperar.sh`. El `always()` de `firma` (`:432`) solo borra el almacén.

**B-2 (Bajo). La orden de los documentos sigue adelante si `jdk.sh` falla.**
- **Dónde:** `README.md:178` y `docs/PUBLICAR.md:216`, `export "$(bash scripts/jdk.sh …)"`.
- **Cómo se da:** lo he ejecutado con la carpeta ya creada. `export` da «not a valid identifier», `JAVA_HOME` se queda con el valor anterior y la línea siguiente se ejecuta. `reproducir.sh` compilaría con otro JDK sin avisar, porque no comprueba cuál usa.
- **Corrección:** `jdk="$(bash scripts/jdk.sh …)" && export "$jdk" && bash scripts/publicar/reproducir.sh …`, o que `reproducir.sh` exija la versión de `jdkVersion`.

**I-1 (Informativo). Huecos de `WorkflowHardeningTest`.** Estos cambios dejan en verde esa clase y `JdkFijadoTest`:
- `echo "/opt/java/bin" >> "$GITHUB_PATH"` en `build`, después del JDK;
- `org.gradle.java.home=/opt/java` en `gradle.properties`;
- un `gradle/gradle-daemon-jvm.properties` nuevo que pide otro Java;
- `d8` en el trabajo `nucleo`: la lista de `WorkflowHardeningTest.kt:2510` no incluye `d8` ni `java` sin guion detrás.

Hoy no se da ninguno. Los dos de Gradle se cierran con una comprobación corta de esos archivos.

**I-2 (Informativo). La raíz no lleva `auto-detect=false`.** Ahí Gradle ve también el JDK de Ubuntu y `Auto-download` sale activado. Hoy no afecta: la raíz no declara ninguna *toolchain* ni un sitio de descarga, y Gradle usa el de `JAVA_HOME`. `theBytecodeStaysIn17` cae si alguien añade `jvmToolchain` a la app.

## Comprobado

**1. `scripts/jdk.sh`**
- La descarga va a una carpeta temporal `0700`. La suma se compara antes de `tar`, y el paso final solo renombra.
- La suma cubre también lo que llegue por una redirección, y `--proto '=https'` la limita a HTTPS.
- Con un `curl` simulado se para, sin tocar `GITHUB_ENV` ni `GITHUB_PATH`, en estos casos:
  - descarga cortada, con y sin error de `curl`;
  - URL vacía, falta de versión, archivo con CRLF y falta del archivo de propiedades;
  - destino que aparece lleno, o como enlace, durante la descarga, y enlace roto previo;
  - SIGTERM.
- Si el destino aparece vacío durante la descarga, lo sustituye, sin riesgo. Con SIGKILL queda un `.jdk.XXXXXX` que nadie usa.
- **De verdad, x64:** descarga, instala y `java -version` dice Temurin 21.0.13.1+2.
- **De verdad, arm64** (con `uname` simulado): descarga e instala un `java` AArch64, que no he ejecutado.

**2. Flujos**
- Los 18 trabajos que ejecutan Java ponen el JDK antes del primer uso. Los he buscado yo, incluidos los guiones que llaman a `apksigner`, `keytool`, `sdkmanager` y `avdmanager`.
- `puerta`, `publicar`, `dependency-metadata`, `nucleo` y `avisos.yml` no ejecutan Java.
- `apksigner` toma el `java` del `PATH`, no de `JAVA_HOME`. El guion pone los dos.
- **`firma`:** el diff solo añade el paso del JDK, sin secretos, antes de «Sign» y fuera del *checkout*. Permisos, entorno, secretos y dependencias no cambian, y sigue sin compilar.
- **`publicar`:** no cambia.

**3. Gradle** (`javaToolchains`, por la cola, con ese JDK y el de Ubuntu instalados)
- Con las opciones de `jvm-check` y con las de `medidas-arm64` solo ve el Temurin fijado. Sin `auto-detect=false` ve también el de Ubuntu, así que la opción hace falta y funciona.
- `./gradlew --version` en la raíz: el lanzador y el *daemon* usan el fijado.

**4. Tests** (compilados y lanzados con JUnit, sin Gradle)
- `WorkflowHardeningTest`, `JdkFijadoTest`, `SdkFijadoTest` y `PublicarTest`: 76, 0 fallos.
- Caen, como deben, con estos cambios:
  - quitar el paso (`emulador-canario`);
  - ponerlo al final (`emulador`) o después de firmar (`firma`);
  - otra ruta (`canario`);
  - `setup-java` en `avisos.yml`;
  - Java en `puerta`, `publicar` o `dependency-metadata`;
  - un trabajo nuevo con Gradle;
  - `gradle` o `bash gradlew` antes del JDK (los cazan otras reglas, no la del JDK);
  - que `jdk.sh` avise de la suma mala sin parar (lo caza `JdkFijadoTest`).

**5. Las dos sumas**
- **nixpkgs `4b44042`:** coincide la de x64. No tiene la de arm64 de esta versión, como dice R74.
- **Dockerfile `21/jdk/ubuntu/resolute` de `adoptium/containers` en `096c19a3…`:** coinciden las dos.
- La lista oficial de Docker (rama `master`, hoy) fija ese *commit*.
- Los dos archivos que sirve hoy GitHub pasan la suma. No he usado la API de Adoptium ni el `.sha256.txt`.

**6. Textos.** Lo que dicen el README y `docs/PUBLICAR.md` es verdad. Solo falla la orden de B-2.

## Supuesto o sin comprobar
- La CI real no se ha lanzado. Que `!cancelled()` siga tras un fallo sale de la semántica de Actions y del comentario del propio flujo («The rest runs even if an earlier check fails»), no de una ejecución.
- No he compilado el APK ni pasado los tests de `jvm-check` con ese JDK.
- No he comprobado las fechas de los registros de noviembre; las tomo de R74. La suma prueba que es ese archivo, no que la compilación de Adoptium fuera buena. Las puertas de R72 para `v3.0.0` siguen igual.
- Las imágenes de los emuladores y las `cmdline-tools` siguen siendo las de `sdkmanager` y la máquina, sin SHA-256 propio. Ya era así.

He quitado el árbol de trabajo y borrado todo lo descargado y compilado. No he hecho commits, push ni tocado otros árboles.

## Revisión experto-seguridad-cripto
- Se comprueba antes de desempaquetar y no hay otra descarga de reserva: `scripts/jdk.sh`, las líneas de `curl`, `sha256sum` y `tar`.
- La clave ya no pasa por un Java sin comprobar: `build-apk.yml:399`, antes de «Sign» (`:422`).
- Quedan B-1, sin acceso a la clave, e I-1.

## Revisión Ingeniero Móvil Senior
- `build` y `reproducible` declaran la misma versión exacta que antes, 21.0.13.1+2. El *bytecode* sigue en 17. El *commit* no toca el código de la app, sus dependencias ni el manifiesto.
- `jvm-check` queda aislado de los JDK de la máquina (`build-apk.yml:705`), igual que `medidas-arm64` (`:1109`).
- Queda B-2, para quien repita el APK.

## Textos para el Abogado Digital (revisión final)
- `README.md:174`: «Ese JDK lo descarga `scripts/jdk.sh` de la *release* de Adoptium en GitHub y comprueba su SHA-256, el de `sdk-versions.properties`, antes de desempaquetarlo.» Es exacto.
- `docs/PUBLICAR.md:212`: «…y el JDK exacto, Temurin 21.0.13.1+2, que descarga y comprueba `scripts/jdk.sh`:» Es exacto.
- El JDK no se distribuye con Clavero.


---

# Repaso de la ronda (`6d68f0ca`)

**Repaso de `6d68f0ca`: se une.** B-1, B-2, I-1 e I-2 quedan cerrados. Hay tres Informativos nuevos: son huecos del test que hoy no se dan en ningún flujo y no bloquean.

## Comprobado

**1. B-1, cerrado**
- El arranque de `emulador` (`build-apk.yml:1250`) y el de `emulador-canario` (`:1677`) exigen que el JDK se instalara. En los demás trabajos, ningún paso con Java sigue si falla el JDK.
- La regla cae con mis cambios:
  - volver a `!cancelled()`;
  - un arranque que depende de una descarga que corre siempre;
  - una cadena de dos saltos en `emulador-16k`;
  - un `if` plegado con `always()`.

**2. B-2, cerrado**
- He ejecutado `reproducir.sh` con JDK de verdad y un Gradle simulado:

| JDK | Sin opción | Con `--otro-jdk` |
|---|---|---|
| OpenJDK de Ubuntu | Se para antes de Gradle | Sigue, y lo dice en la salida y en el resumen |
| Temurin fijado | Sigue | Se para |

- También se para con un `JAVA_HOME` roto, con la opción delante o con la opción en lugar de la carpeta.
- El bloque del README (`:178`) y de `docs/PUBLICAR.md` (`:216`) no compila nada si `jdk.sh` falla; lo prueba `JdkFijadoTest`.
- Ningún trabajo de la CI lleva `--otro-jdk`. Añadirlo a `reproducible` hace caer el test.

**3. I-1, cerrado.** Caen los cuatro casos: `GITHUB_PATH`, `org.gradle.java.home`, `gradle-daemon-jvm.properties` y `d8` en `nucleo`. También cae `java @args` antes del JDK.

**4. I-2, cerrado**
- **Raíz:** Gradle solo ve el JDK que lo arranca, y `:app:compileDebugJavaWithJavac` (Kotlin y Java) termina bien con el OpenJDK 21 de Ubuntu.
- **`jvm-check`:** está bien solo con `auto-download=false`. Con el Temurin arrancando Gradle, encuentra también el JDK 21 instalado y no descarga nada. La CI sigue quitando la detección por la línea de órdenes.

**Tests:** 80 con JUnit directo, 0 fallos (`WorkflowHardeningTest` 40, `JdkFijadoTest` 8, `SdkFijadoTest` 11, `PublicarTest` 19 y `ReproducirTest` 2).

## Informativos

- **N-1. `success()` no cuenta como función de estado** (`WorkflowHardeningTest.kt:2519`). Un paso con Java y `if: ${{ success() || true }}` en `prueba-abort` deja la clase en verde. Según las reglas de Actions, ese paso correría aunque fallara el JDK. Se arregla añadiendo `success` a la expresión.
- **N-2. `PATH` en el `env:` de un trabajo no se ve** (`:2539`). La regla solo mira los pasos; en `prueba-abort` queda en verde. En el `env:` del flujo sí cae. No he comprobado si en Actions llegaría a ganar al `PATH` de `jdk.sh`.
- **N-3. `--otro-jdk` en otro trabajo no se ve.** En `prueba-abort` queda en verde. No afecta a la publicación, que depende de `reproducible`, y ese está fijado línea a línea. Bastaría con exigir que la opción no aparezca en ningún flujo.

## Sin comprobar
- La CI real.
- Una compilación entera de `reproducir.sh`, con el JDK fijado o con otro.
- `jvm-check` arrancado con un JDK que no sea el 21: aquí no hay ninguno. Que encuentre el 21 lo deduzco de la detección de arriba.
- Las herramientas de F-Droid.

He quitado mi copia y borrado lo descargado. No he hecho *commits*, *push* ni lanzado la CI.

## Revisión experto-seguridad-cripto
Ningún paso con Java corre sin el JDK comprobado. La puerta de R72 no puede compararse por error con el mismo JDK. `firma` y `publicar` no cambian en esta ronda.

## Revisión Ingeniero Móvil Senior
La raíz compila con el JDK de quien la arranca, sin buscar ni descargar otro. No cambian el código de la app, las dependencias ni el manifiesto.

## Textos para el Abogado Digital (revisión final)
Ninguno nuevo. En el README y en `docs/PUBLICAR.md` solo cambia el bloque de órdenes.
