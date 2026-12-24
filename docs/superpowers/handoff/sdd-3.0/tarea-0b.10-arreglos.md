# Parte 0 bis: los arreglos de R39-3 y la pasada 2

Los tres cambios del campo, el test que fuerza la causa, la app de prueba de borde a borde y el guion de la pasada 2. **Nada ha corrido en Android.**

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
  - la ventana antigua pierde el foco **por quedarse sin alto** menos de 2 veces en 20;
  - en cualquier ventana, tras perder el foco el teclado sigue ahí, aunque la orden se quede sin respuesta;
  - en cualquier ventana, falta algo de lo escrito y el teclado dice `hecho`, o la fila falla sin que se pierda el foco;
  - en cualquier ventana, el campo no vuelve con un toque tras perder el foco, o el primer toque de la pantalla recién abierta le llega y no escribe;
  - queda algo sin medir. También si, antes de la fila, la ventana no ve el teclado: entonces no verlo después no probaría nada.
- **El teclado «se esconde»** solo si no se ve en dos miradas seguidas, separadas medio segundo al menos.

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
- **Tras la revisión:** 181 tests, 0 fallos (los de `app.seguridad.pruebacampo`, `WorkflowHardeningTest`, `PublishedFiles…` y `PlatformSourcesTest`).

## Lo aplicado de la revisión (`tarea-0b.10-revision-etapa-2.md`)

Todos los hallazgos eran ciertos. Las simulaciones son del guion de verdad con un `adb` falso: prueban los juicios, no los tiempos.

| Hallazgo | Qué se ha hecho | Antes | Ahora |
|---|---|---|---|
| I-1 | Se exige ver el teclado antes de la fila y no verlo dos veces seguidas después. Si sigue ahí, rojo, aunque la orden dé `sin respuesta` | Verde en 3 simulaciones: sigue ahí, `asoma` siempre 0, y 0 solo un instante | Rojo en las 3 |
| I-2 | Una letra callada es roja en cualquier ventana, con o sin pérdida de foco | Verde: en el diálogo (13 y 16) y en la ventana antigua | Rojo |
| M-2 | Un *shadow* apunta a quién se pide otra conexión, y hay un test de perder y recuperar el foco | Los dos fallos pasaban | Sin la llamada a `restartInput`, 4 tests rojos; sin la petición al ganar el foco, 2 |
| M-3 | El primer toque se mide solo, antes de cualquier cura. Si llega al campo y no escribe, rojo | Verde (13 y 16) | Rojo |
| M-4 | El control cuenta las filas con «sin alto» y pérdida a la vez | Verde con pérdidas de otra causa | Rojo: «la pasada no vale» |
| M-5 | Las cuatro líneas, y las nuevas, en la lista exacta, con 10 alteraciones que dan rojo | Verde | Rojo |
| M-6 | El comentario dice que mira los archivos por nombre | | |
| M-1 | **Sin cambiar.** Queda con nombre, abajo y en el KDoc | | |

Añadido por mi cuenta, en la línea de I-2: fuera de borde a borde, si la fila falla sin perder el foco, rojo. Antes solo se apuntaba, y una orden `sin respuesta` con el teclado a la vista habría salido verde.

**Riesgo de la pasada 2:** `asoma` no se ha leído nunca en el diálogo en un Android de verdad. Si esa ventana no recibe el aviso del teclado, el diálogo saldrá «sin medir: antes de la fila no se ve el teclado», en rojo. Sería la medida, no el campo.

## B8 en Android 13 (CI #209)

**Era la medida.** El guion lee el nombre del campo en el atributo `hint` del volcado de `uiautomator`, y Android 13 no lo escribe para ningún campo.

- **Las tres veces, no una.** `FALLA (vez 1)` solo sale la primera vez que se ve cada fallo; el resumen dice «3 de 3 veces».
- **Dónde se ve:** en `AccessibilityNodeInfoDumper.java`, ni `android-13.0.0_r83` ni `android-15.0.0_r1` tienen el atributo; `android-15.0.0_r36` y `android-16.0.0_r1`, sí.
- **El campo da su nombre:** en esa misma pasada, el nodo que da la vista llevaba nombre las tres veces. Pero esa comprobación solo pedía que no estuviera vacío.
- **Ahora:** el volcado sin nombres solo vale en Android 13; en otra versión es rojo. En todas, la vista tiene que dar justo su nombre y ser la de «Propio».
- **`NombreParaTalkBackTest`** (Android 13 y 16) mira el nombre de cada campo nada más abrir la pantalla, después de pasar por un `Parcel`, como le llega a un lector.
- **Visto en rojo:** el test, al quitar `info.hintText` de la vista (Android 13 y 16); el guion, con el `adb` simulado, sin `hint` en 16, con el `hint` vacío en 16 y con la vista sin nombre en 13. En verde, 13 sin `hint` y 16 con él.
- **Límites:** en Android 13 el nombre no se ve desde fuera de la app: lo dicen la propia vista y el test. Y nadie ha oído a TalkBack leerlo; falta en un móvil con Android 13.

## Límites

- **M-1, para el director antes de la parte 4.** Si Android tira una conexión sin cerrarla, el campo cree que aún tiene una y tocarlo no pide otra. Si además llega una orden por la tirada, la buena queda relevada y el campo no oye nada hasta perder y recuperar el foco. No se conoce un camino de Android que lo provoque. El arreglo sería pedir otra conexión en cada toque con foco, y cortaría la composición en cada uno.
- **La pérdida con la ventana sin foco no se avisa.** Por lectura, Android rehace la conexión al volver; sin medir.
- **Si el foco lo toma una vista sin editor,** como la de Compose, cuenta como «por otra vista» y el teclado se queda sin que nadie reciba lo escrito. B11 no lo cubre por diseño; para la parte 4.

- Robolectric no tiene un teclado de verdad: prueba que el campo pide esconderlo y pide otra conexión, no que Android lo haga. Eso lo dice la pasada 2.
- La causa se fuerza dando a la ventana los márgenes de un teclado que la ocupa entera.

## Robolectric (R38-3)

- **Solo en los tests de `pruebaCampo`** (`testPruebaCampoImplementation`). No llega a los demás tests ni a ningún APK.
- **Versión fija** (4.18.1), y todo lo que trae, con su SHA-256 en `verification-metadata.xml`: solo se añaden líneas.
- **Sin descargas al ejecutar:** las dos imágenes de Android las trae Gradle, comprobadas, y Robolectric va en modo sin red.
- **Bouncy Castle sigue en 1.87** en esos tests.
- **Las sumas que faltaban,** contrastadas con las que publica Maven Central (23-12-2026): por SHA-256, el POM de Tomcat, `guava-33.7.2-android.jar` y el POM de `snakeyaml` 2.7; por SHA-512, el `.jar` de Tomcat. Las cuatro coinciden con `verification-metadata.xml` (la del `.jar`, a través del archivo que tiene ese SHA-256).
- **Dos sumas que faltaban (CI #206).** Con la caché de Gradle ya llena, aquí no se veía: hay POM que Gradle no vuelve a leer y entonces no comprueba. En la CI, con la caché vacía, sí.
  - `bc-jdk18on-bom` 1.86.2 es la lista de versiones de Bouncy Castle que declara `robolectric` 4.18.1, no una biblioteca. `bcprov-jdk18on` se queda en 1.87. `guava-parent` 33.7.2-jre es el POM padre de la Guava que trae Robolectric.
  - Comparadas las 211 configuraciones de `:app` antes de Robolectric y ahora, solo cambian las de los tests de `pruebaCampo`. Ni el APK ni los demás tests cambian de versión.
  - Las dos sumas coinciden con el `.sha256` que publica Maven Central.
  - **Para que no vuelva a pasar:** `scripts/regenerar-metadatos.sh` y la orden del README, que son la receta con la caché vacía, no incluían las tareas de `pruebaCampo`; ahora sí. Después de tocar una dependencia, también solo de tests, se ejecuta esa receta antes de lanzar la CI.
  - Al probarla salió otro fallo, anterior: el guion vacía los dos archivos y `AvisosOsvTest` los lee, así que siempre acababa en rojo. Ahora corre solo un test de `debug`, uno de `jvm-check` y los del campo: las dependencias que resuelve son las mismas. Con esas órdenes, los dos archivos de sumas salen de cero idénticos, byte a byte (el de `jvm-check`, probado aparte).
- **Tiempo:** unos 50 s más de tests en `prueba-campo`, y la descarga de unos 550 MB, que aquí no se ha medido.
- `isIncludeAndroidResources` vale para todas las variantes: los tests de `debug` preparan también sus recursos. El APK no cambia.

## Revisión experto-seguridad-cripto

- B11 solo esconde el teclado (`CampoSecretoView.kt:311-320`): no acepta nada sin foco ni lo recupera, así que H-8 y R-1 siguen igual.
- Las lecturas dan vacío o nulo, nunca texto (`ConexionDelCampo.kt:57`).
- La orden nueva, `asoma`, contesta 1 o 0 (`PruebaCampoActivity.kt:196`).
- B8: `nodo` solo dice «nombre» si es el que la pantalla dio a ese campo (`PruebaCampoActivity.kt:232`); contesta la palabra fija, nunca el texto.

## Revisión Ingeniero Móvil Senior

- El foco se mira cuando Android ha terminado de moverlo, no al perderlo: si lo toma otra vista, o lo recupera el campo, el teclado se queda.
- Con la ventana sin foco no se hace nada: el teclado es de otra.
- La app de prueba va como `MainActivity` antes de pintar (`PruebaCampoActivity.kt:265`).
- El campo da su nombre en `hintText` (`CampoSecretoView.kt:437`), y solo Android 13 puede traer un volcado sin nombres (`campo-pantalla.sh:74-75`).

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
