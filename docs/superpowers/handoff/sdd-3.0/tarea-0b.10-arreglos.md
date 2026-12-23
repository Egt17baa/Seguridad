# Parte 0 bis: los arreglos de R39-3 y la pasada 2

Los tres cambios del campo, el test que fuerza la causa, la app de prueba de borde a borde y el guion de la pasada 2. **Nada ha corrido en Android.** Está en la rama local `local/0b-campo` y no entra en la de la 3.0 hasta que se lea la pasada 1.

## Qué hay, un commit por cosa

| Commit | Qué |
|---|---|
| `8126f191` | El test que fuerza la causa con las vistas de verdad, en Android 13 y 16 (Robolectric) |
| `e0b11408` | **B11:** si nadie toma el foco y la ventana lo tiene, el campo esconde el teclado. Nunca toma el foco por su cuenta |
| `a9450136` | Una conexión que ya no puede escribir contesta nulo a las lecturas: el teclado puede saber que lo escrito no llega |
| `d161847b` | Tocar el campo con foco y sin conexión pide otra |
| `0ca00f4b` | La app de prueba, de borde a borde como `MainActivity`; la ventana antigua, solo al pedirla; y la pasada 2 |
| `89339e48` | El KDoc de `NoCopy` (`Components.kt`), solo comentario |

## La pasada 2

`gh api -X POST repos/{owner}/{repo}/actions/workflows/build-apk.yml/dispatches -f ref=<rama> -f 'inputs[fila_18]=60'`

- **Android 13:** 60 de borde a borde, 20 en la ventana antigua y 10 del diálogo.
- **Android 16:** 30 de borde a borde y 10 del diálogo. No hay control: allí todas las actividades van de borde a borde.
- **Es roja si:**
  - de borde a borde falla algo, aunque sea una vez;
  - la ventana antigua pierde el foco menos de 2 veces en 20;
  - en cualquier caso, una pérdida no se avisa: el teclado sigue ahí y la orden no se queda sin respuesta, o dice `hecho` con lo escrito perdido;
  - en cualquier caso, tras perder el foco el campo no vuelve con un toque (el campo sordo);
  - queda algo sin medir.

**El campo sordo de la #202.** En la pasada 1 (CI #204) no se repite: las 8 pérdidas vuelven con un toque. No he podido atribuirlo al guion:
- busca el campo y lo toca igual en `e24acc65` (#202) que ahora (`campo.sh`, `sitio_de` y `toca_campo`);
- no fue leer la pantalla con el teclado a medio volver: en cada una de las dos pasadas, 18 lecturas sin foco en unos 8 minutos;
- la #202 no contaba los toques, así que no se sabe si llegaban.

Lo que sí cambia es que la #202 no volvía a abrir la pantalla, y ahora cada caso empieza con ella recién abierta. No prueba nada por sí solo. Sigue como límite con nombre.

**La pasada entera** (B1 a B10) es la misma orden sin `fila_18`. `emulador-campo` corre ahora en Android 13 y 16, así que tarda lo mismo pero gasta el doble.

## Lo probado aquí

- **En rojo antes:** de `CampoConFocoTest`, 4 de 7 tests en cada versión; los otros 3 dicen cuándo no se esconde el teclado y ya pasaban. De los de la app y el guion, 4.
- **En verde después:** los 84 tests de `app.seguridad.pruebacampo`; `WorkflowHardeningTest`, `PublicarTest`, `PublishedFilesNameNoModelTest`, `NoCopyMenuTest`, `PlatformSourcesTest` y `SourceTextsTest`; `checkLicense`, `checkCrateLicenses` y `checkAssets`.
- **El guion con un `adb` falso:** sin pérdidas (roja por el control), con pérdidas avisadas (verde), con pérdidas calladas (roja), con una pérdida de borde a borde (roja) y en Android 16 (verde).
- **Sin correr:** las suites enteras, `jvm-check`, `shellcheck`, y los otros guiones del campo con la app de borde a borde.

## Límites

- Robolectric no tiene un teclado de verdad: prueba que el campo pide esconderlo y pide otra conexión, no que Android lo haga. Eso lo dice la pasada 2.
- El tercer cambio mira si el campo se quedó sin conexiones. Si Android tiró una sin cerrarla, el campo no lo sabe y no pide otra al tocarlo.
- La causa se fuerza dando a la ventana los márgenes de un teclado que la ocupa entera.

## Robolectric (R38-3)

- **Solo en los tests de `pruebaCampo`** (`testPruebaCampoImplementation`). No llega a los demás tests ni a ningún APK.
- **Versión fija** (4.18.1), y todo lo que trae, con su SHA-256 en `verification-metadata.xml`: solo se añaden líneas.
- **Sin descargas al ejecutar:** las dos imágenes de Android las trae Gradle, comprobadas, y Robolectric va en modo sin red.
- **Bouncy Castle sigue en 1.87** en esos tests.
- **Tiempo:** unos 50 s más de tests en `prueba-campo`, y la descarga de unos 550 MB, que aquí no se ha medido.
- `isIncludeAndroidResources` vale para todas las variantes: los tests de `debug` preparan también sus recursos. El APK no cambia.

## Revisión experto-seguridad-cripto

- B11 solo esconde el teclado (`CampoSecretoView.kt:307-314`): no acepta nada sin foco ni lo recupera, así que H-8 y R-1 siguen igual.
- Las lecturas dan vacío o nulo, nunca texto (`ConexionDelCampo.kt:57`).
- La orden nueva, `asoma`, contesta 1 o 0 (`PruebaCampoActivity.kt:196`).

## Revisión Ingeniero Móvil Senior

- El foco se mira cuando Android ha terminado de moverlo, no al perderlo: si lo toma otra vista, o lo recupera el campo, el teclado se queda.
- Con la ventana sin foco no se hace nada: el teclado es de otra.
- La app de prueba va como `MainActivity` antes de pintar (`PruebaCampoActivity.kt:265`).

## Revisión Doctor Rust PhD

- Sin cambios en `nucleo/` ni en el puente. Cada versión de Android va en su proceso (`forkEvery = 1`), porque la `.so` solo se carga una vez en cada uno.

## Textos para el Abogado Digital (revisión final)

- **Las notas de la 3.0,** si B11 se queda así: al perder el foco, el campo esconde el teclado y hay que tocarlo otra vez.
- **Licencias nuevas, solo de tests y sin distribuir** (las que declara cada POM):
  - MIT: Robolectric 4.18.1, 12 piezas.
  - Apache-2.0: `tomcat-annotations-api` 9.0.125, las dos imágenes de Android (`android-all-instrumented`), `nativeruntime-dist-compat`, `sqlite4java`, `conscrypt-openjdk-uber`, `snakeyaml`, Guava y su `failureaccess`, `auto-value-annotations`, `error_prone_annotations`, `j2objc-annotations`, `jspecify`, `test-parameter-injector`, `androidx.test:monitor` y `espresso-idling-resource`.
  - BSD-3-Clause: ASM, 3 piezas. Unicode-3.0: ICU4J.
  - **Fuera, `javax.annotation-api`** (CDDL o GPL 2), por la O-1 de `abogado-robolectric.md`, salida A. La sustituye la pieza de Tomcat, que trae `javax/annotation/Priority.class`; con ella Robolectric arranca y los tests pasan.
  - Contrastadas también las tres que faltaban: `failureaccess` 1.0.3 lleva la Apache-2.0 dentro (`META-INF/LICENSE`), y su POM padre la declara; `asm-tree` y `asm-commons` 9.11.1 declaran BSD-3-Clause en el POM y en el manifiesto.
  - O-2: `WorkflowHardeningTest.theArtifactsAreTheseFilesAndNoOther` fija, uno a uno, lo que sube la CI.
  - Las imágenes de Android declaran Apache-2.0, pero llevan dentro código con otras licencias. No se ha mirado cuáles.
