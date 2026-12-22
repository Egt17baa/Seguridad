# Revisión de P.2 y P.3

**Veredicto: aprobadas, con cambios menores.** No hay Críticos, Altos ni Medios: tres Bajos y tres Info. H-1 y H-2 conviene arreglarlos antes de P.4 y P.5, que añaden trabajos y firma. P.2 no se cierra hasta la ejecución a mano del emulador (su paso 2).

## Comprobado por mí
- **Sumas, correctas.** Bajé `repository2-3.xml` y los tres zips de `dl.google.com`. Los tres SHA-1 son los del catálogo (canal estable; `platforms;android-37.0` rev. 2, `build-tools;37.0.0`, `ndk;30.0.16248370`). Los tres SHA-256 son los de `sdk-versions.properties`. Ninguna entrada de los zips lleva `..` ni ruta absoluta.
- **El script falla cerrado.** Lo ejecuté con zips propios y un `curl` falso.

| Caso | Resultado |
|---|---|
| Zip truncado | Sale 1, nada instalado |
| `curl` cortado (código 18) | Sale 1, nada instalado |
| Entrada con `../../` | Sale 1, no escapa nada |
| El paquete es un enlace | Sale 1 |
| Escritura a través de un enlace | Sale 2, no escribe fuera |
| `ndk/<versión>` ya es un enlace a otra carpeta | Quita el enlace, no toca su destino |

  - Los casos de enlaces los paró en parte el `unzip` de esta máquina, que los guarda como archivos normales; el del *runner* puede no hacerlo. No cambia el veredicto: la suma se comprueba antes de descomprimir (`android-sdk.sh:75` y `:77`).
  - Una carpeta a medias sin marca se reemplaza. La marca `.sha256` se escribe aparte y llega con el `mv`, así que una interrupción no deja una instalación parcial marcada como buena (por lectura).
- **Los cuatro trabajos usan el SDK fijado.** `cargo-ndk` 4.1.2 mira primero `ANDROID_NDK_HOME` (`src/cli/mod.rs:121`), así que el `ANDROID_NDK_ROOT` del *runner* no manda.
- **`android.builder.sdkDownload=false` es correcto y basta para los componentes del SDK.** Leído en las fuentes de AGP 9.5.3, la versión del proyecto:
  - es una opción admitida, con `true` por defecto (`BooleanOption.kt:137`);
  - `SdkComponents.kt:112` pasa a `dontDownload()`, que cubre plataforma, build-tools, `platform-tools`, NDK y CMake (`SdkHandler.java:184`, `:317` y `:338`);
  - sin `platform-tools` solo da un aviso, no un error;
  - no cubre lo que viene por Maven (el `aapt2` de AGP), que va por la verificación de dependencias de Gradle.

## Hallazgos

**H-1 (Bajo). AGP puede bajar componentes sin suma si el SDK tiene la licencia aceptada.** `gradle.properties` (falta la línea).
- **Escenario:** en la CI de hoy no ocurre, porque la carpeta nueva no tiene `licenses/`. La protección es, por tanto, accidental. En un SDK local con licencias, o si un paso las copia, AGP baja lo que falte. Una copia alterada con `cp -r …/licenses "$RUNNER_TEMP/android-sdk/"` pasa `pinnedSdk`.
- **Arreglo:** añadir `android.builder.sdkDownload=false` a `gradle.properties`. En `WorkflowHardeningTest`, exigir esa línea y que ningún flujo nombre `sdkDownload`. Declarar `gradle.properties` como entrada de los tests en los dos `build.gradle.kts`, si no lo está.

**H-2 (Bajo). `pinnedSdk` deja pasar otras formas de compilar con el SDK del *runner*.** `WorkflowHardeningTest.kt:697` y `:704`.
- **Evidencia:** pasé la regla a Python y probé copias alteradas del flujo. No caza:
  - un paso que escribe `sdk.dir=/usr/local/lib/android/sdk` en `local.properties`, que AGP admite como ubicación del SDK (`SdkLocator.kt:81`);
  - un trabajo nuevo con `./gradlew assembleRelease`;
  - un trabajo nuevo con `./gradlew --no-daemon :app:assembleRelease`.
  
  Sí caza `./gradlew :app:…` en un trabajo nuevo y un `ANDROID_NDK_HOME` de más.
- **Arreglo:** tratar como compilación de la app toda línea con `gradlew` que no sea `./gradlew -p jvm-check`, en `first` y en `others`. Prohibir `local.properties` y `sdk.dir` en los flujos. Añadir las tres copias alteradas.

**H-3 (Bajo). `NucleoAbiSourceTest` solo caza el color propio si se llama «color».** `NucleoAbiSourceTest.kt:29`.
- **Evidencia:** cumple lo que pide el plan y algo más, pero con sus mismas expresiones pasan sin aviso:
  - `Modifier.background(Gris)`, con una constante importada;
  - `Surface(Modifier…, RectangleShape, Gris)`, posicional;
  - `CompositionLocalProvider(LocalContentColor provides Gris)`;
  - `.alpha(0.1f)`;
  - un segundo `MaterialTheme(esquemaPropio)`.
- **Escenario:** un cambio futuro deja el texto ilegible en un tema, y el emulador tampoco lo ve, porque busca el texto y no mide el contraste.
- **Arreglo:** comparar la lista exacta de `import` del archivo, o exigir un solo `MaterialTheme(` y prohibir `background`, `alpha(`, `LocalContentColor` y argumentos de más en `Surface(`. Añadir dos o tres de estas copias.

**H-4 (Info). El guion comprueba el ajuste de Android, no el tema con el que arranca la app.** `fa0-08.sh:48`.
- `cmd uimode night` devuelve el modo guardado. Con `force-stop` y una apertura nueva es razonable esperar que la app lo use, y el bucle falla si el modo no cambia o si el texto no sale. Es prueba suficiente de lo que pide el plan.
- Opcional: comprobar además la configuración aplicada con `am get-config` (`night` o `notnight`). No lo he probado.

**H-5 (Info). La marca `.sha256` se acepta sin mirar el contenido.** `android-sdk.sh:69`.
- Una carpeta `ndk/30.0.16248370` que solo tenía la marca dio «ya está» y salió 0. El autor lo declara. En la CI la carpeta es nueva, así que no afecta.
- Arreglo barato: exigir también que exista `source.properties` antes de dar el paquete por instalado.

**H-6 (Info). Los trabajos del emulador siguen con las build-tools del *runner*.** `comun.sh:32`.
- Riesgo con nombre ya aceptado, sin secretos. Pero `alineacion.sh` juzga con ese `zipalign` el APK de `build`. Se cerraría con `android-sdk.sh … --solo build-tools` en una carpeta propia y `herramienta` apuntando a ella. Puede ir en otra tarea.

## No comprobado
- La CI #177 y cualquier ejecución en emulador. P.2 no se ha visto nunca en uno, con ninguna de las dos imágenes.
- `build-firma` y `play-bundle` con el SDK nuevo: no corren en una rama.
- No he lanzado Gradle: los tests en verde y el `BUILD SUCCESSFUL` son los del informe del autor.
- El efecto real de `sdkDownload=false` en una compilación: solo leído en las fuentes.
- La comparación con los scripts originales de EgtKorin.

## Revisión experto-seguridad-cripto
- La suma se comprueba antes de descomprimir (`android-sdk.sh:75`) y nada se mueve a su sitio hasta que pasan los tres. Solo se admite `https://dl.google.com/android/repository/`, y `curl` va con `--proto '=https'`.
- El SHA-256 fija los bytes vistos por TLS que cuadran con el SHA-1 de Google; no es una firma. El texto del archivo lo dice bien.
- Los secretos no cambian de sitio. H-1 y H-2 son defensa en profundidad.

## Revisión Ingeniero Móvil Senior
- `compileSdk`, `buildToolsVersion` y el NDK cuadran con lo fijado, y `SdkFijadoTest.theyAreTheOnesGradleUses` lo exige.
- `ANDROID_HOME` y `ANDROID_SDK_ROOT` coinciden, como pide AGP.
- `apksigner` y `aapt2` salen de las 37.0.0, sin recurrir a «la más nueva».
- P.2: `force-stop` antes de abrir es lo correcto (`fa0-08.sh:49`).

## Revisión Doctor Rust PhD
- `nucleo/` y el puente no cambian. El NDK es el mismo, 30.0.16248370, y `cargoAndroid` lo toma de `ANDROID_NDK_HOME` (`gradle/nucleo.gradle.kts`). No hay `unsafe` nuevo.

## Textos para el Abogado Digital (revisión final)
- La línea de R-4 está literal en `scripts/android-sdk.sh:4`. No hay textos de interfaz nuevos.
- Pendiente, ya apuntado por el autor: el README y `docs/PUBLICAR.md` aún no dicen build-tools 37.0.0 (P.4 y P.10).

He trabajado en solo lectura sobre los árboles y he borrado mi directorio de pruebas.
