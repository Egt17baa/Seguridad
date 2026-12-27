# 3.0: `scripts/jdk.sh`, el JDK de la CI fijado por su SHA-256 (informe)

Rama `local/jdk`, sobre `62c6effd`. Especificación: `director-parte-3-r74.md`, punto 1, y `director-parte-3-r72.md`, punto 5.

## Las dos sumas

Comprobadas el 27-12-2026, antes de fijarlas, con una petición por página. No se ha usado la API de Adoptium ni el `.sha256.txt` de la *release*.

| | x64 (`bb8a93f9…`) | arm64 (`8c72816a…`) |
|---|---|---|
| nixpkgs, `4b44042` | Coincide | Sigue en la versión anterior, como dice R74 |
| Dockerfile de `adoptium/containers`, `096c19a3` | Coincide | Coincide |
| La lista oficial de Docker fija ese *commit* | Sí | Sí |
| El archivo descargado aquí de la *release* | Coincide (207 869 899 bytes) | Coincide (206 031 041 bytes) |

## Qué hace

- **`scripts/jdk.sh <carpeta nueva>`**: elige x64 o arm64 con `uname -m`, hace una descarga de la *release* de Adoptium en GitHub y compara el SHA-256 antes de llamar a `tar`. Si no coincide, sale con error y no deja nada. No hay otra dirección.
  - La dirección tiene que ser la de esa versión y esa máquina, y dentro del archivo, `release` tiene que decir lo mismo.
  - `curl` repite como mucho tres veces una descarga cortada, a la misma dirección, igual que `android-sdk.sh`.
  - En la CI deja `JAVA_HOME`, `JAVA_HOME_21_X64` (en ARM, `JAVA_HOME_21_ARM64`) y el `PATH`.
- **`build-apk.yml`**: 18 trabajos llevan el mismo paso. Son los siete que tenían `setup-java`, `ensayo-firma`, `ensayo-publicar`, `firma`, `comprobar-firma`, `comprobar-publicada` y los seis de emulador (`sdkmanager`, `avdmanager` y `apksigner` son Java). No lo llevan `puerta`, `publicar`, `dependency-metadata` ni `nucleo`, que no ejecutan Java, ni `avisos.yml`.
- **`jvm-check` y `medidas-arm64`**: se añade `auto-detect=false`, para que Gradle no busque otro JDK 21 en la máquina.
- **Documentos**: el README («Repetir el APK publicado»), `docs/PUBLICAR.md` y la cabecera de `reproducir.sh` dicen cómo poner ese JDK.

## Pruebas

JUnit directo, por la cola, con las clases de la app de otro árbol cuyo `app/src/main` es idéntico al de esta rama.

- **Rojo, antes de escribir el guion y el flujo:** 15 fallos: `JdkFijadoTest` 7 de 7, `WorkflowHardeningTest` 6 de 39, `SdkFijadoTest` 1 de 11 y `PublicarTest` 1 de 19.
- **Verde:** 124 pruebas, 0 fallos: esas cuatro clases, `RegenerarMetadatosTest` (3), `LicenciaGplTest` (30) y `PublishedTextsTest` (15).
- **El byte cambiado:** en tres sitios del archivo y en las dos máquinas, el guion no llama a `tar`, no descarga otra vez y no deja nada. Sin la línea de la suma, ese mismo archivo entra: el control funciona.
- **La regla de los trabajos:** en cada uno de los 18, ocho copias alteradas del flujo dan error (sin el paso, con `setup-java`, con `if: false`, con `|| true`, después de usar Java, con otro `JAVA_HOME`…).
- **`jdk.sh` de verdad**, en una carpeta nueva: descarga, comprueba e instala; `java -version` dice Temurin 21.0.13.1+2. Para arm64, con `uname` simulado y el archivo ya descargado, instala un `java` de AArch64.
- **Gradle con ese JDK** (`-p jvm-check javaToolchains`): con las opciones de `jvm-check` y con las de `medidas-arm64` (en x64), es el único que ve. No se han repetido los tests de `jvm-check` ni compilado el APK con él.
- `check-cabeceras.sh`: salida 0. El YAML se lee bien.

## Sin contrastar

- La CI de verdad, que lanza el coordinador. En ella se verá también el trabajo de ARM: aquí el archivo de arm64 se ha comprobado y desempaquetado, pero su `java` no se ha ejecutado.
- `firma` con la clave real, que es de la parte 7.
- La compilación de Adoptium anterior al 18-11, como dice R74. La suma asegura que el archivo es el de noviembre, no que fuera bueno. Para `v3.0.0` sigue haciendo falta todo lo de R72.

## Desvíos y límites

- **Dos trabajos más de los que nombra R74**: `ensayo-publicar` y `comprobar-publicada`, porque ejecutan `apksigner` (y el primero, `keytool`).
- **La regla del test** reconoce Java por los nombres de las órdenes y de los guiones que las usan. Un programa de Java con otro nombre habría que añadirlo.
- Si GitHub no sirve el archivo, los 18 trabajos fallan. Es lo pedido.

## Ronda de la revisión

Sobre `2a62b187`. Cada test nuevo, en rojo antes de su arreglo.

- **B-1, arreglado.** En `emulador` y `emulador-canario`, el paso del JDK lleva `id: jdk` y el de `arrancar.sh` exige `steps.jdk.outcome == 'success'`. Los siguientes ya exigen el éxito del anterior.
  - La regla mira todos los trabajos: un paso que ejecuta Java con `cancelled()`, `always()` o `failure()` solo pasa con `!cancelled()` y el éxito del JDK, o el de un paso que tampoco corre sin él. En rojo señaló esos dos trabajos y ninguno más.
  - El `id` va solo en esos dos: `everyStepThatIsNamedHasItsId` no admite uno que nadie use.
- **B-2, arreglado.** Los dos documentos encadenan las órdenes con `&&`; el test pega el bloque en un `bash` con un `jdk.sh` que falla y comprueba que no se compila nada.
  - `reproducir.sh` pregunta al mismo `java` que usará `gradlew` y exige el Temurin de `jdkVersion`, leído del archivo de fuentes. Aquí, con el OpenJDK de Ubuntu, se para antes de compilar.
  - **Para la puerta de la etiqueta (R72):** la misma orden con `--otro-jdk` al final. Exige que el JDK **no** sea el fijado, para que la comparación no se haga sin querer con el mismo. En los dos casos dice en la salida y en el resumen qué JDK compiló.
- **I-1, arreglado.** Caen los cuatro casos:
  - `GITHUB_PATH` en cualquier paso, un nombre no previsto en `GITHUB_ENV` y un `PATH=` en un trabajo con Java;
  - cualquier `org.gradle.java.*` que no sea lo previsto, leído como lo lee Gradle, con sus escapes;
  - `gradle-daemon-jvm.properties`, en la raíz y en `jvm-check`;
  - `d8`, `java` sin guion, `/usr/bin/java`, `javac`, `jar` o `gradle` en un trabajo sin el paso.
- **I-2, puesto.** `auto-detect=false` y `auto-download=false` en el `gradle.properties` de la raíz. La app no pide ninguna *toolchain*, así que Gradle compila con el JDK que lo arranca, también en F-Droid.
  - En `jvm-check`, solo `auto-download=false`: pide Java 21, y quien arranque Gradle con otro JDK necesita que encuentre el suyo. La CI ya se lo quita por la línea de órdenes.
  - Comprobado aquí en la raíz, con esas dos líneas: `javaToolchains` solo ve el JDK que arranca Gradle, y `:app:compileDebugJavaWithJavac` (Kotlin y Java) termina bien. No se ha probado con las herramientas de F-Droid.

**Pruebas:** rojo, 5 fallos en la primera pasada y, con el `id` puesto y las condiciones aún sin cambiar, la regla de B-1 por su motivo. Verde, 128 pruebas dirigidas, 0 fallos (`JdkFijadoTest` 8, `ReproducirTest` 2, `WorkflowHardeningTest` 40, `SdkFijadoTest` 11, `PublicarTest` 19, `RegenerarMetadatosTest` 3, `LicenciaGplTest` 30 y `PublishedTextsTest` 15). `check-cabeceras.sh`: salida 0.

**Sin contrastar:** la CI de verdad, y una compilación entera de `reproducir.sh`, con el JDK fijado o con `--otro-jdk`.

### Los tres Info del repaso

Solo cambia `WorkflowHardeningTest`; ninguno tenía caso en el flujo.

- **N-1:** `success()` cuenta como función de estado: `if: ${{ success() || true }}` en un paso con Java cae.
- **N-2:** `PATH`, `JAVA_HOME`, `GRADLE_OPTS`, `JAVA_OPTS`, `_JAVA_OPTIONS`, `JAVA_TOOL_OPTIONS` y `JDK_JAVA_OPTIONS` caen en el `env:` del flujo, de un trabajo con Java o de un paso. `JAVA_HOME` ya caía.
- **N-3:** `--otro-jdk` en cualquier flujo cae.

En rojo los tres antes del cambio. Después, `WorkflowHardeningTest`: 41 de 41, con JUnit directo y fuera de la cola.

## Revisión experto-seguridad-cripto

- La suma se compara antes de desempaquetar (`scripts/jdk.sh`, la línea de `sha256sum`), y las descargas solo admiten HTTPS con TLS 1.2 o más.
- En `firma`, el JDK se instala antes del paso con los secretos y fuera del *checkout*. El paso no tiene ninguno, y `WorkflowHardeningTest` fija el trabajo línea a línea.
- Sale una acción de terceros (`setup-java`) de siete trabajos. No entra ningún permiso, secreto ni caché.

## Revisión Ingeniero Móvil Senior

- `build` y `reproducible` compilan con la misma versión exacta que antes (21.0.13.1+2). `prueba-abort`, `prueba-campo`, `canario`, `jvm-check` y `medidas-arm64` pasan del 21 de la máquina a esa.
- La app no cambia: ni código, ni dependencias, ni manifiesto.

## Revisión Doctor Rust PhD

- No toca `nucleo/`. `cargo-ndk` y las `.so` no usan el JDK. Los tests de la JVM que cargan la `.so` de linux corren ahora con el JDK fijado.

## Textos para el Abogado Digital (revisión final)

- README, «Repetir el APK publicado»: «Ese JDK lo descarga `scripts/jdk.sh` de la *release* de Adoptium en GitHub y comprueba su SHA-256, el de `sdk-versions.properties`, antes de desempaquetarlo.»
- `docs/PUBLICAR.md`: «…y el JDK exacto, Temurin 21.0.13.1+2, que descarga y comprueba `scripts/jdk.sh`:»
- El JDK no se distribuye con Clavero: solo se usa para compilar y firmar.
