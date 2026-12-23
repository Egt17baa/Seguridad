# 3.0, tarea P.4: lo que el APK dice de sí mismo, y el JDK (informe)

22-12-2026. Rama `local/parte-P`, desde `33ea11dd`. Encargo: «Tarea P.4» de `docs/superpowers/plans/2026-12-22-clavero-3.0-parte-P.md` (RP-24, DP-4 y DP-5) y R15-1, punto 6.

**Estado:** hecha. Falta verla en la CI.

## Qué hay

- **`versionCode = 20103`,** escrito junto a `versionName = "2.1.3"`. `VersionTest` los une con la fórmula de RP-24. Ningún flujo pasa ya un número de ejecución. **No tiene vuelta atrás:** Android rechaza un número menor.
- **Sin metadatos en el APK ni en el AAB:** `dependenciesInfo` y `vcsInfo`, apagados.
- **`check-manifest.sh --release`** exige la versión de `app/build.gradle.kts` y rechaza el bloque `0x504b4453`, `version-control-info.textproto` y, en el AAB, `dependencies.pb`.
- **JDK 21** en los cinco trabajos que usaban el 17: `build` (y `build-firma`, que comparte sus pasos), `jvm-check`, `prueba-abort`, `play-bundle` y **`prueba-campo`, que es de la 0 bis** (solo cambia el número). `emulador-campo` no usa JDK. `build` escribe `java -version`.
- **`scripts/regenerar-metadatos.sh`:** regenera desde cero los dos `verification-metadata.xml` y los compara. Sale 1 si hay diferencias y 2 si no ha podido comparar.
- **README:** JDK 21, build-tools 37.0.0, NDK, de dónde sale el `versionCode` y el guion nuevo.

## Pruebas

- **Rojo:** `VersionTest`, `EarlyExitPipeTest.aReleaseHasItsVersionAndNoMetadata` y `WorkflowHardeningTest.everyGradleRunsOnJdk21` fallan sobre el código anterior, cada uno por lo suyo.
- **Suite entera:** la orden de CLAUDE.md, con 3165 tests en `:app` y 3028 en `jvm-check`. El único fallo, en las dos, fue de `RegenerarMetadatosTest`: su expresión no admitía el espacio de `$(mktemp -d)`. Corregido, y pasa en las dos. La suite entera no se ha repetido después; solo cambiaron ese test y el guion que prueba.
- **Control real:** el APK publicado de la 2.1.2 (SHA-256 `3ab35808…`) no pasa `--release`, por `versionCode`, `versionName`, `version-control-info.textproto` y `0x504b4453`.
- **APK y AAB de *release*** compilados aquí con la clave de prueba: pasan `--release`.
- **`maxHeapSize = "1g"` basta** con el JDK 21: la suite entera no se queda sin memoria. No se toca.

## Los metadatos, desde cero

Una ejecución con cachés vacías, sobre un clon con un componente inventado:

| Archivo | Resultado |
|---|---|
| App | Caza el inventado. No falta ni cambia ninguna suma, y **sobraban cuatro**: los `.pom` de `lifecycle-common` y `lifecycle-runtime` 2.10.0, `savedstate` 1.4.0 y `kotlin-stdlib` 2.4.21, de octubre |
| `jvm-check` | Igual, salvo los `.pom` de los dos *plugins* de Kotlin, y eso es de esta ejecución (abajo) |

- **Las cuatro que sobraban, quitadas.** Antes se comprobó que no hacen falta: sin ellas, y con una caché vacía por trabajo, pasan las órdenes de `build`, `play-bundle`, `prueba-abort` y `prueba-campo`, y `assembleDebug` con `lintDebug`. En `build`, los tests se filtraron a uno: las dependencias son las mismas.
- **Con un desvío, solo en esta ejecución.** Maven Central respondía 429 a esta máquina. Un *init script* de usar y tirar mandó sus peticiones a su espejo de Google, que el proyecto ya declara y consulta antes. También desvió de su sitio los dos `.pom` de Kotlin, que el portal de Gradle genera por su cuenta. Las sumas del repositorio son las del portal: descargados de allí, coinciden.
- **Repetida sin el desvío** (22 y 23-12-2026, sobre `aa04d661`): **los dos archivos salen idénticos**, pero no en una sola ejecución del guion.
  - El guion tal cual hizo entera la mitad de la app, sin diferencias, y salió con 2 en `jvm-check` por un 429 del repositorio de Maven.
  - Esa mitad se repitió aparte, con la misma orden, el archivo vacío y una caché nueva cada vez: dos 429 más y, a la tercera, bien y sin diferencias.
  - Una ejecución de una vez, con salida 0, sigue pendiente para la parte 7 o para otra red.

## Cambios sobre el plan

1. `VersionTest` exige `versionCode > 10000` en lugar de `> 175`: la CI ya va por la 182.
2. `prueba-campo` y `play-bundle` pasan también al JDK 21. El plan no los nombraba, y `everyGradleRunsOnJdk21` lo exige en todos.
3. `check-manifest.sh` mira además `dependencies.pb` en el AAB, que es donde van allí esos datos.
4. `regenerar-metadatos.sh` distingue «hay diferencias» de «no se ha comparado». En el primer intento, un fallo de red salía con el mismo 1.
5. La plantilla de los PR ya no dice que el número de ejecución es el `versionCode`.

## A tener en cuenta

- **`docs/PUBLICAR.md` dice dos cosas que ya no son verdad** hasta la P.10, que lo reescribe: las build-tools 36.0.0 (línea 26) y que el `versionCode` es el número de ejecución (línea 90).
- **Todas las compilaciones de una versión llevan el mismo `versionCode`.** Android deja instalar una encima de otra, también una anterior con el mismo número: ya no ordena las pruebas de una misma versión.

## Lo que solo puede decir la CI

- El JDK 21 de Temurin: aquí es el 21.0.13.1 de Ubuntu.
- `emulador-subida` con el salto de 143 a 20103.
- `build-firma` y `play-bundle` no corren en una rama.

## Ronda de la revisión (`tarea-P.4-revision.md`)

| Hallazgo | Qué se ha hecho | Rojo antes |
|---|---|---|
| B-1 | `RegenerarMetadatosTest.theTwoFilesVerifyEverything` exige en los dos archivos la configuración exacta y nada más que sumas; tres copias relajadas fallan. El guion hace lo mismo y sale con 2 | El guion daba 0 con `verify-metadata` a `false` y con un `<trust>` amplio |
| B-2 | El APK inventado de `EarlyExitPipeTest` admite varios pares y una zona con dos tamaños distintos | Con `break` en el bucle, o sin el error de la zona ilegible, el test ahora falla |
| m-1 | `everyGradleRunsOnJdk21` compara el paso de `setup-java` entero y exige que vaya antes de cualquier Gradle. `theBytecodeStaysIn17` fija el *bytecode* | Copias con `zulu`, `if: false`, un Gradle antes del paso y `JVM_21` |
| m-3 | Sin `<components>`, sin un archivo o sin poder clonar sale 2. Rechaza `cache-app` y `cache-jvm` si ya estaban, y no las borra. El test mira que el árbol queda limpio y que no quedan ni el clon ni las cachés | Sin el `trap`, el test falla |
| m-4 | La frase del README, con el texto propuesto | — |
| m-5 | El comentario de `InvisibleTest`. **Se pierde la única ejecución con un Unicode antiguo (13.0)**: es el coste de DP-4 | — |
| B-3, m-2 | En el plan: P.10 (las líneas 26, 90 y 94 de `PUBLICAR.md`), P.11 (no volver a un APK anterior de la misma versión con una bóveda real) y P.8 (una etiqueta que no es la versión) | — |

## Añadido: la descarga de los complementos de Gradle

Dos veces el 22-12-2026 (`prueba-abort` en la CI #182 y `build` en la #184), un trabajo cayó a los 20 s porque el portal de Gradle no dio `dependency-license-report`, y los demás trabajos de esas ejecuciones siguieron bien.

- **Gradle 9.9 no tiene un ajuste oficial que lo cubra.** `org.gradle.internal.repository.max.tentatives` y `…initial.backoff` existen en su código, pero son internos: su manual solo documenta un reintento, el de S3. No se usan.
- **Lo que hay:** un paso, `scripts/gradle-complementos.sh`, justo después del SDK en los tres trabajos que cargan los complementos de la app (`build`, `prueba-abort` y `prueba-campo`). Ejecuta `./gradlew help`, que configura y no compila la app ni pasa tests. Lo intenta 3 veces como mucho, con 20 y 40 s de espera, y solo si Gradle dice que no encontró un complemento o que no pudo descargar algo. Una suma que no cuadra, u otro error, falla a la primera.
- **Lo que no cambia:** ni sumas, ni repositorios, ni acciones. Los pasos de compilar y de tests se ejecutan una sola vez, como antes.
- **Lo que no cubre:** `jvm-check` y `medidas-arm64`, que son otra compilación sin ese complemento, y una descarga que falle más tarde, como la de una biblioteca. Un complemento que de verdad no existe tarda un minuto más en fallar.
- **Tests:** `ComplementosTest` (con un `gradlew` de mentira) y `WorkflowHardeningTest.onlyTheDownloadOfThePluginsIsTriedAgain`, que fija el paso, su sitio y que nada más del flujo reintenta. Los dos, en rojo antes.
- **Con Gradle de verdad** (9.9.3 y un repositorio local que da un 404 la primera vez): el primer `help` falla con el mismo mensaje que la CI y el segundo vuelve a preguntar y sale bien. El guion, sobre este árbol, sale con 0.

## Revisión experto-seguridad-cripto

- **Cadena de suministro:** se quitan cuatro sumas y no entra ninguna. Un archivo sin suma se rechaza, así que quitarlas solo puede hacer fallar la compilación, nunca aceptar algo nuevo.
- **Falla cerrado:** una zona de firma que no se entiende es un error de `check-manifest.sh`, no un «no hay».
- **Privacidad:** el APK deja de llevar un bloque cifrado que solo podía leer Google.
- **No bajar de versión:** el `versionCode` sube con la versión, así que Android rechaza instalar una anterior encima. Con el número de ejecución, una versión vieja compilada hoy sí se instalaba.
- Ningún secreto cambia de sitio (`signingSecretsOnlyInTrustedRuns`, en verde).

## Revisión Ingeniero Móvil Senior

- El *bytecode* sigue en 17 (`compileOptions` y `jvmTarget`): cambia quien compila, no lo compilado.
- `dependenciesInfo` y `vcsInfo` son opciones de AGP, no parches sobre el APK. Google Play deja de avisar en su consola de dependencias vulnerables; ese aviso lo dan `cargo deny`, `cargo audit` y la P.9.
- El manifiesto solo cambia en `versionCode`: permisos y componentes, iguales.

## Revisión Doctor Rust PhD

- `nucleo/` y el puente no cambian. No hay `unsafe` nuevo.

## Textos para el Abogado Digital (revisión final)

- README, «Compilar», «Integración continua» y «Verificación de dependencias»: los párrafos del JDK, del `versionCode` y de `regenerar-metadatos.sh`.
- Ningún texto de la interfaz ni de la política.
