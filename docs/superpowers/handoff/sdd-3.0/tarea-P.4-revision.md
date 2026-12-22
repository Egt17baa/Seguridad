# Revisión de la tarea P.4

**Veredicto: aprobada, con cambios menores.** No hay hallazgos Críticos, Altos ni Medios: hay 3 Bajos, 5 menores o informativos y una nota para P.5. Ninguno impide seguir con P.5. El código hace lo que dice, y lo que falta está sobre todo en los tests y en los textos.

He revisado `33f90dc0`, `7b455d9d` y `cbd3dceb` en un clon propio, sin tocar el árbol.

## Lo que he comprobado

**Compilación desde cero**
- Fue una sola ejecución de Gradle, con `GRADLE_USER_HOME` vacío, JDK 21 y sin el desvío del implementador. Duró 22 min y salió en verde, sin ningún 429.
- Incluía las tareas de `build`: los tests (filtrados a cuatro clases, 29 en verde), `lintRelease`, `checkLicense`, `checkFragmentVersion`, `checkAssets`, `checkCrateLicenses`, `cargoAndroid` y `assembleRelease`.
- **Las cuatro sumas quitadas no le hacen falta a `build`.**

**El APK que salió**
- Lleva `versionCode` 20103 y `versionName` 2.1.3, y pasa `--release`.
- En la zona de firma solo están los bloques `0x7109871a` (v2) y `0x42726577` (relleno).
- No contiene el commit del clon (busqué los hash cortos `cbd3dceb` y `33ea11dd`) ni la ruta de compilación.
- Las dos clases de *release* que miré (`MainActivity` y `BuildConfig`) son de versión 61, es decir, Java 17.

**El control con lo publicado**
- El APK de la 2.1.2 (`3ab35808…`) falla en `--release` por los cuatro motivos que da el informe.
- En ese APK, el bloque de Google va **detrás** del v2, y el guion lo encuentra.

**El `versionCode`**

| Caso | Resultado |
|---|---|
| Publicados | 130 (2.0.0), 135 (2.1.0), 139 (2.1.1) y 143 (2.1.2), leídos de los APK. El firmado de la 2.1.3 fue el 149, según el plan, y no se publicó |
| 3.0.0 | 30000, por encima de todo |
| Arreglo urgente 2.1.4 desde `main`, que aún no tiene P.4 | Llevará el número de ejecución (184 o más): sube desde 143 y queda por debajo de 30000. Al unir `main` en la rama, `VersionTest` obliga a 20104 |
| Una 2.1.x después de la 3.0.0 | La rechazan Android y `check-tag-order.sh` |
| `3.0.0-rc1` | No existe para `codigoDe` ni para las etiquetas |
| Un fallo en la 3.0.0 ya publicada | Obliga a sacar la 3.0.1 |

**Otras órdenes que usan sumas**
- `emulador`, `emulador-16k`, `emulador-subida`, `emulador-campo` y `avisos.yml` no ejecutan Gradle.
- `medidas-arm64` y `jvm-check` usan el otro archivo de sumas, que no cambia.
- No entra ninguna suma nueva: el diff solo quita cuatro.

**Trabajos que firman**
- `build-firma` comparte los pasos de `build`, y `play-bundle` pasa `--release` al AAB. En los dos, la comprobación va antes de subir el artefacto.

**Cambios malos: 29 copias alteradas, de las que 16 se cazan.** De las 13 que pasan:
- 9 están en los hallazgos de abajo.
- Otras 3 solo pasan `VersionTest`: un segundo `dependenciesInfo` a `true`, `vcsInfo` a `true` más abajo y el `versionCode` dentro de un comentario de bloque. `check-manifest.sh --release` mira esos datos en el APK final. Con la 2.1.2 real rechaza el código, el bloque y el commit; no compilé un APK con cada cambio.
- La última quita la exigencia de que la versión esté escrita en Gradle. La comparación con el APK la cubre salvo que falten las dos.

## Hallazgos

### B-1 (Bajo): `regenerar-metadatos.sh` no mira la configuración del archivo
- **Dónde:** `scripts/regenerar-metadatos.sh`, función `vacia`. Solo vacía `<components>` y conserva `<configuration>` tal como esté.
- **Escenario:** un commit pone `<verify-metadata>false` o un `<trusted-artifacts>` amplio y regenera las sumas con esa configuración. El guion compara dos archivos igual de relajados y dice «los dos archivos son los que salen de cero».
- **Evidencia:** con un `gradlew` falso, un archivo con `verify-metadata` a `false` y `<trust group=".*" regex="true"/>` da 0. Ningún test ni guion del repositorio mira `verify-metadata` ni `trusted-artifacts`. Hoy la configuración es correcta en los dos archivos.
- **Arreglo:** un test que exija el bloque `<configuration>` exacto en los dos archivos (`verify-metadata` a `true`, `verify-signatures` a `false` y nada más), con una copia alterada. Así corre en cada CI. El guion puede repetirlo y salir con 2.

### B-2 (Bajo): los tests de `check-manifest.sh` no cubren la zona de firma real
- **Dónde:** `EarlyExitPipeTest.kt:83-94` y `:139-152`. El APK inventado lleva un solo par en la zona de firma.
- **Escenario:** alguien cambia el bucle y solo se lee el primer par, o una zona ilegible deja de ser un error. El bloque de Google, que en un APK real va segundo, pasaría.
- **Evidencia:** con `break` en lugar de `i += 8 + n`, los 6 tests pasan. También pasan si se cambia por `true` el `fail "no se puede leer la zona de firma…"`.
- **Arreglo:** que `apk()` admita varios pares, y añadir dos casos rechazados: v2 seguido de `0x504b4453`, y una zona con el tamaño roto, que debe dar «no se puede leer la zona de firma».

### B-3 (Bajo): `docs/PUBLICAR.md:94` da un aviso de seguridad que ya no es verdad, y el informe no lo nombra
- **Qué pasa:** el informe apunta las líneas 26 y 90. La 94 («No bajar de versión») dice además que:
  - una ejecución a mano desde `main` tendría un `versionCode` mayor;
  - las compilaciones locales llevan el 1, «salvo con `-PversionCode`».
- **Impacto:** es justo el párrafo que explica cuándo una compilación vieja se instala encima de una bóveda nueva. Ahora el riesgo es otro: dos compilaciones de la misma versión llevan el mismo código, y la más vieja se instala encima sin aviso si la clave es la misma. Le afecta al dueño cuando pruebe varios APK firmados de la 3.0.0 con su bóveda.
- **Arreglo:** añadir la línea 94 a la lista de P.10, con el riesgo nuevo escrito. En P.11 o en la parte 7, decir que no se vuelve a un APK anterior de la misma versión con una bóveda real.

### Menores e informativos
- **m-1, `everyGradleRunsOnJdk21` mira el número y poco más** (`WorkflowHardeningTest.kt:1163-1175`).
  - Pasan tres cambios: `distribution: zulu` en `prueba-abort`; `if: false` en el `setup-java` de `build`, que dejaría el JDK del *runner*; y `jvmTarget` con `compileOptions` en 21.
  - El último contradice DP-4 (*bytecode* 17), y nada lo vigila.
  - Arreglo: comparar el paso de `setup-java` entero con un literal en cada trabajo que usa Gradle, y exigir `JVM_17` y `VERSION_17` en `app/build.gradle.kts`.
- **m-2, `VersionTest` une los dos números, pero no sabe si suben.**
  - `2.1.2` con `20102` pasa. Tampoco ve un `versionCode.set(…)` escrito en `gradle/nucleo.gradle.kts`; ese caso lo caza `check-manifest.sh` sobre el APK.
  - Hoy nada compara la etiqueta con `versionName`: una `v3.0.0` sin subir la versión saldría como `Clavero-v3.0.0.apk` con 20103.
  - Lo cierra `puerta.sh` (P.8, paso 2). No hace falta tocar P.4, pero conviene que P.8 tenga ese caso como copia alterada.
- **m-3, `regenerar-metadatos.sh`, casos de borde.** Lo real funciona: trabaja en un clon y no toca el árbol.
  - Un archivo sin `<components>` sale con 1 («hay diferencias»), aunque la cabecera reserva el 2 para «no se ha comparado». Por lectura, un `cp` que falla también saldría con 1.
  - Si la carpeta que se le pasa ya tenía `cache-app` o `cache-jvm`, no la rechaza: la usa como caché, que ya no estaría vacía, y la **borra** al salir. Lo comprobé con un archivo dentro. Arreglo: rechazar también esas dos carpetas, como hace con `clon`.
  - El test no nota que se quite el `trap` ni que se escriba en el árbol original. Faltan dos afirmaciones: `git status` limpio y `clon` borrado.
- **m-4, `README.md:180`.** «20103 para la 2.1.3» y «hasta la 2.1.3 era el número de ejecución» se contradicen: la etiqueta `v2.1.3` lleva el sistema viejo. Propuesta: «Las versiones publicadas hasta la 2.1.3 llevaban el número de ejecución de la CI. Desde la 3.0 está escrito en `app/build.gradle.kts`: mayor × 10000 + menor × 100 + parche (30000 para la 3.0.0)».
- **m-5, `InvisibleTest.kt:24-28`.** El comentario habla del «JDK 17 de la CI», que ya no existe. Con él se pierde la única ejecución con un Unicode antiguo (13.0). Es un coste de DP-4: basta corregir el comentario y dejarlo apuntado.

### Nota para P.5: la comprobación de `0x504b4453` se quedará sin objeto
El plan pasa `check-manifest.sh` al APK **sin firmar**, que no tiene zona de firma. `comprobar-firma.py`, tal como está descrito, mira los esquemas y las entradas del zip, no los demás bloques de esa zona. Conviene que exija que en el APK firmado solo estén `0x7109871a` y el relleno `0x42726577`, con un caso más en `ensayo-firma.sh`.

## Lo no comprobado
- **La CI:** el JDK de Temurin, `emulador-subida` con el salto de 143 a 20103, y `build-firma` y `play-bundle`.
- **El AAB:** no lo compilé; me baso en el informe y en los tests.
- **Las cuatro sumas en `assembleDebug`, `lintDebug`, `bundleRelease`, `prueba-abort` y `prueba-campo`:** solo consta la prueba del implementador.
- **`regenerar-metadatos.sh` con Gradle de verdad:** no lo ejecuté, por la cola. Como mi compilación desde cero no tuvo ningún 429, probablemente ya se puede repetir aquí sin el desvío. Recomiendo hacerlo antes de cerrar la parte P y no esperar a la parte 7.
- **R8:** no comparé el DEX hecho con el JDK 17 y con el 21. Solo sé que la compilación con R8 termina bien y que las clases que miré siguen en Java 17.
- **La suite entera:** no la repetí. El informe dice que tampoco se repitió tras corregir `RegenerarMetadatosTest`; lo dirá la CI.

## Revisión experto-seguridad-cripto
- **Cadena de suministro:** quitar sumas solo puede hacer fallar una compilación, nunca aceptar un archivo nuevo. No entra ninguna. El hueco es la configuración (B-1).
- **Falla cerrado:** la zona de firma ilegible se rechaza (`check-manifest.sh`, bloque de P.4), pero sin test que lo sujete (B-2).
- **Bajar de versión:** mejora entre versiones distintas. Entre compilaciones de una misma versión deja de haber orden (B-3).
- **Secretos:** los pasos que los reciben solo pierden el `versionCode`. `signingSecretsOnlyInTrustedRuns` sigue en verde.
- **Privacidad:** el APK ya no lleva el bloque cifrado para Google ni el commit.

## Revisión Ingeniero Móvil Senior
- **MASVS-CODE y PLATFORM:** `check-manifest.sh --release` da OK sobre el APK que compilé: permisos, componentes y `taskAffinity`, como se esperaba, y no es *debuggable*.
- **AGP:** `dependenciesInfo` (`app/build.gradle.kts:118-121`) y `vcsInfo` (`:81`) son opciones oficiales y tienen efecto en el APK real.
- **`versionCode`** (`:43`): un literal, muy por debajo del máximo de Android.
- **JDK 21:** los seis trabajos con pasos propios de Gradle usan el 21, y `build-firma` hereda los de `build`. El *bytecode* sigue en 17 (`:113-114` y `:139`), sin test que lo fije (m-1).

## Revisión Doctor Rust PhD
- `nucleo/`, `gradle/nucleo.gradle.kts` y el puente no cambian. No hay `unsafe` nuevo.
- `cargoAndroid` compiló las tres ABI dentro de la ejecución desde cero.

## Textos para el Abogado Digital (revisión final)
- `README.md`: «Compilar», el párrafo del `versionCode` (con la corrección de m-4) y «Verificación de dependencias».
- `docs/PUBLICAR.md`, líneas 26, 90 y 94, que se reescriben en P.10 (B-3).
- Ningún texto de la interfaz, la política ni la ficha cambia.

**Limpieza:** he borrado mi directorio de `mktemp`. Quedan en el scratchpad dos archivos míos fuera de él, `/tmp/claude-0/s/660241588741/scratchpad/p4-wf.yml` y `/tmp/claude-0/s/660241588741/scratchpad/p4rev.path`; se pueden borrar.
