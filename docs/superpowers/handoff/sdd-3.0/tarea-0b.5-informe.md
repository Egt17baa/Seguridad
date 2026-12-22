# Clavero 3.0, parte 0 bis, tarea 0b.5: el `View` y la pantalla de prueba

Encargo: `docs/superpowers/plans/2026-12-22-clavero-3.0-parte-0-bis.md`, «Tarea 0b.5», más lo que pide H-4 de `tarea-0b.3-revision.md`. Todo es local: sin *push* ni CI, y **sin haber abierto la pantalla en ningún Android**.

## Qué se ha hecho

En `app/src/pruebaCampo/java/app/seguridad/pruebacampo/`:

- **`ConexionDelCampo.kt`**: lo que recibe el teclado. Escribe, pero no lee ni copia. No guarda ningún texto.
- **`CampoSecretoView.kt`**: el campo. Teclado, teclas, tacto, menú de «Pegar» y «Vaciar», pintura y accesibilidad.
- **`CamposViewModel.kt`** (archivo que el plan no nombra): los cuatro búferes, que sobreviven al giro, y lo que se puede probar sin Android: abrir y cerrar los campos, «Medir», los percentiles y el patrón de «Basura».
- **`PruebaCampoActivity.kt`**: la pantalla, con los campos y botones del plan.

Además, `scripts/comprobar-dex.sh` y sus dos usos en la CI (abajo, «H-4»).

**El búfer se cierra en todos los caminos** (`CamposViewModel.kt:26`, `:64`, `:69`): al irse la pantalla de verdad, con «Soltar», tras un `INTERNO` y si falla la apertura de alguno, en la que se cierran los anteriores. Lo comprueban dos tests, que cuentan los 32 sitios de la tabla antes y después.

## Rojo y verde

- **Rojo:** sin las tres clases de Android y con seis defectos en `CamposViewModel.kt`, fallan los 11 tests que había de `CampoDePantallaTest`. El duodécimo (`elResumenDeUnaCadenaEsElDelNucleo`) se añadió después.
- **Defectos a propósito en el código terminado**, seis a la vez: fallan los seis tests que les corresponden y ninguno más. Son un `toString()` en la vista, una lectura que devuelve texto, aceptar la orden de copiar, quitar la marca de no aprender, cambiar las opciones de «Buscar» y los bytes del resumen al revés.

| Tanda final | Resultado |
|---|---|
| `:app:testDebugUnitTest` | 3 143, 0 fallos |
| `:app:testPruebaAbortUnitTest` | 15, 0 fallos |
| `:app:testPruebaCampoUnitTest` | 35, 0 fallos (10 de `BuferNativoTest`, 13 de `LogicaDelCampoTest`, 12 de `CampoDePantallaTest`) |
| `assembleDebug`, `lintDebug`, `checkLicense`, `checkFragmentVersion`, `checkAssets`, `checkCrateLicenses` | en verde |
| `:app:assemblePruebaCampo` y `:app:lintPruebaCampo` | en verde, sin avisos en el código de la variante |
| jvm-check | 3 008, 0 fallos |
| `cargo test --features prueba-campo --lib campo` | 23, 0 fallos |

## H-4: el APK publicado no lleva código de la variante

`scripts/comprobar-dex.sh` busca el paquete `app.seguridad.pruebacampo` en el dex y en el `mapping.txt` de R8. El dex solo no basta: R8 cambia casi todos los nombres, y una clase renombrada no se vería. Exige también encontrar `NucleoNativo` en los dos sitios, para que un archivo que no se puede leer no pase por bueno.

- **En `build` (de la parte P), un solo paso nuevo:** «No code of the test field in the APK» (`build-apk.yml:181`). Tiene que ir ahí porque es el trabajo que hace el APK de *release*.
- **El control, en `prueba-campo`:** el script tiene que rechazar la app de prueba, y por ese motivo.
- `WorkflowHardeningTest` fija los dos enteros, con sus alteraciones.
- **`build-firma` no lo lleva**: no se ha tocado, porque es de la parte P. El APK que se publica sale de ahí, así que conviene que P decida si lo añade.

Probado aquí: acepta el APK de *release* con su `mapping.txt`; rechaza el APK de prueba (salida 1) y un `mapping.txt` que nombra la variante (salida 1); y falla con un `mapping.txt` vacío y con un archivo que no es un APK (salida 2).

## El APK publicado y su `.so` no cambian

Frente a `8e97992a`, la unión de la 2.1:

- Las tres `.so` publicadas, compiladas con ese código y con el de ahora, son iguales byte a byte, y son las que lleva el APK de *release* hecho aquí.
- `app/src/main`, `app/build.gradle.kts` y los archivos de Gradle no tienen ningún cambio. De `nucleo/` solo cambian `campo.rs` y `prueba_campo.rs`, que no entran sin la *feature*.
- `check-manifest.sh --release` acepta el APK de *release* y rechaza el de prueba.
- No se ha compilado el APK entero de `8e97992a` para compararlo.

La app de prueba solo tiene como pantalla `PruebaCampoActivity`, no lleva `MainActivity` y no es depurable (`aapt2`).

## Lo que solo puede decir el emulador (0b.6 a 0b.9)

- **Que la pantalla se abre** y la `.so` con `prueba-campo` se carga en Android.
- **B1 a B3:** qué recibe y qué puede leer un teclado de verdad. Aquí las lecturas solo se comprueban en el código fuente.
- **B4 y B5:** el portapapeles con las órdenes de copiar, y Gboard entero.
- **B6:** qué queda en un volcado de memoria. «Basura» es su control: el guion repite la fórmula de `letraDeLaBasura` (`CamposViewModel.kt:104`), con i de 0 a 23: la letra `(i * 7 + 3) % 36` de `a`…`z` seguido de `0`…`9`.
- **B7:** las teclas, las teclas muertas y el Tabulador.
- **B8:** TalkBack, y si dice bien los cambios y el nombre.
- **B9:** el foco que pasa de Compose al `View` y vuelve, el giro, el diálogo y que el teclado no tape el campo.
- **B10:** el p99 de «Medir» y las órdenes que llegan después de «Soltar».
- Cómo se ve: la pintura, la letra grande y el menú flotante.

## Desvíos y dudas

- Hay un cuarto campo propio, «Propio del diálogo», que sale también en «Resumen».
- Los tests de fuente están en `CampoDePantallaTest.kt` y no en `LogicaDelCampoTest.kt`, que prueba otra cosa.
- «De hoy» pasa al campo siguiente con Intro por fuera (`ConIntro`), porque el `PasswordField` de la app no permite pedirlo. Con la tecla de acción de un teclado en pantalla puede no pasar: lo dirá B9.
- «Ver» está en un botón de la pantalla y solo afecta a «Propio».
- «Medir» incluye el aviso al teclado y a la accesibilidad, pero no la pintura, que viene después.
- `ACTION_SET_TEXT` vacía el campo y luego escribe. Un texto que no cabe se rechaza antes de vaciar.
- Un texto pegado como `Uri` o `Intent`, sin texto, no se pega: convertirlo abriría contenido de otra app.

## Revisión experto-seguridad-cripto

Confirmado por lectura y por tests de fuente; nada de esto se ha visto en un Android.

- **I-2:** ningún `String` del contenido en `ConexionDelCampo.kt`, `CampoSecretoView.kt` ni `LogicaDelCampo.kt`. Lo que entra va a un `CharArray` (`ConexionDelCampo.kt:25`) que `LogicaDelCampo` pone a cero, y lo que se pinta se presta y se borra (`CampoSecretoView.kt:310`).
- **Decisión (a):** el tope de 4 096 unidades se mira antes de reservar (`ConexionDelCampo.kt:25`), también al pegar y con `ACTION_SET_TEXT`.
- **Copiar y cortar:** se consumen antes que ninguna otra tecla (`CampoSecretoView.kt:183`). El menú del teclado solo pega (`ConexionDelCampo.kt:90`). El menú propio solo tiene «Pegar» y «Vaciar».
- **Accesibilidad:** solo puntos y cuentas (`CampoSecretoView.kt:118`, `:131`, `:360`), también con «Ver».
- **Órdenes tardías:** una conexión retirada o un campo soltado no hacen nada (`ConexionDelCampo.kt:49`).
- **Límites con nombre (J-3, J-4):** el texto que manda el teclado o el portapapeles es de quien lo manda y no se puede borrar. Los controles, «De hoy» y «Buscar», guardan `String`, como en la app.
- La pantalla pone `secureWindow()` antes de pintar (`PruebaCampoActivity.kt:68`), y el diálogo, `FilterObscuredTouches`.
- `PruebaCampoActivity` está exportada, con `taskAffinity=""`, solo en la app de prueba. No lee nada del *intent*.

## Revisión Ingeniero Móvil Senior

- **Ciclo de vida:** los campos son del `ViewModel`. La vista vieja de un giro deja de escuchar sin quitarle el sitio a la nueva (`CamposViewModel.kt:17`). Confirmado con `elAvisoLlegaSoloALaVistaPuesta`.
- **Nada en estado guardado:** `isSaveEnabled = false` en la vista y ningún `rememberSaveable`. Confirmado por test de fuente.
- **Versiones de Android:** lo que es de Android 11, 12, 13 o 14 va con su comprobación o con `@RequiresApi`. Confirmado por `lintPruebaCampo`.
- **Dos toques en uno:** el toque que da el foco no cuenta como pulsación en la clase base, así que solo en ese caso se llama a `performClick` (`CampoSecretoView.kt:228`). Por lectura.

## Revisión Doctor Rust PhD

- El núcleo no cambia en esta tarea. El resumen de Rust y el de la pantalla para los campos de hoy dan lo mismo, también con un sustituto suelto. Confirmado por test.
- Las tres `.so` publicadas son las mismas byte a byte. Confirmado.

## Textos para el Abogado Digital (revisión final)

Solo en la app de prueba, que no se publica (`PruebaCampoActivity.kt`):

- «App de prueba de un campo de contraseña. No escribas ninguna contraseña tuya.»
- «El núcleo no se ha cargado.» y «No se han podido abrir los campos.»
- Los nombres de los campos y de los botones.

En el README, la línea del trabajo **build**: comprueba «que el APK no lleva código de la app de prueba del campo de contraseña con `scripts/comprobar-dex.sh`».

## La ronda de la revisión de la 0b.4 y la 0b.5 (22-12-2026)

Revisión: `tarea-0b.4-0b.5-revision.md`. H-6 la decidió el director (R19-1, `director-0b-circulos.md`).

| Hallazgo | Arreglo | Dónde |
|---|---|---|
| H-1 | Una conexión nueva termina antes la composición: Android la pide antes de cerrar la vieja | `CampoSecretoView.kt:158` |
| H-2 | Al volver el foco con la conexión retirada, se pide otra | `CampoSecretoView.kt:275` |
| H-3 | El campo se queda con izquierda, derecha, Inicio y Fin. Arriba y abajo se miden en la 0b.7 | `CampoSecretoView.kt:216` |
| H-4 | Lotes con contador: dentro de un lote el teclado no oye nada; al cerrarlo, solo cómo queda. La accesibilidad sigue oyendo cada cambio | `LoteDeCambios.kt`, `ConexionDelCampo.kt:85` |
| H-5 | Con «Ver», cada grafema se mide y se pinta desde un array suyo que se borra. Corregidos el KDoc y la fila «Ver» de la §2 del plan | `CampoSecretoView.kt:356`, `:376` |
| H-6 y H-10 (R19-1) | Oculto, un círculo por punto de código sin leer el texto. El nodo y los eventos cuentan lo mismo; `updateSelection` sigue en UTF-16 | `CampoSecretoView.kt:117`, `:123`, `:133`, `:342`; `LogicaDelCampo.kt:30`, `:212` |
| H-7 | Un APK que pasó por R8 no se comprueba sin su `mapping.txt`, ni con el de otra compilación (`pg-map-id`) | `scripts/comprobar-dex.sh` |
| H-8 | `sendKeyEvent` no hace nada en una conexión retirada | `ConexionDelCampo.kt:93` |
| H-9 | El KDoc dice la excepción de `insertar`: termina la composición aunque lo nuevo no quepa | `LogicaDelCampo.kt` |
| «Medir» | 20 tandas de 50 con descanso entre ellas | `CamposViewModel.kt:97` |

**Rojo y verde, confirmado.** Con el esqueleto fallaron 7 tests: `loQueArregloLaRevision`, `medirDescansaEntreTandas`, `retrocesoEnComposicion`, `unLoteAvisaUnaVez`, `cadaRetrocesoQuitaUnCirculo`, `losPuntosDeCadaCambio` y `conR8PideSuMapping`. Con el arreglo pasan todos, y `lintPruebaCampo` también. Los cuatro casos de la tabla de R19-1 están en `cadaRetrocesoQuitaUnCirculo`, confirmados y en composición.

**Sin prueba en la JVM:** H-1, H-2, H-3 y H-8 tienen un test que lee la fuente, no uno que ejecute la vista. No se añade Robolectric. H-1 y H-4 se prueban en el emulador en la 0b.6; H-2, en la 0b.8; H-3, en la 0b.7.

**`comprobar-dex.sh`, probado con APK de verdad:** el de *release* con su mapping, correcto; el mismo sin mapping, código 2. Solo mira los dex que carga Android, no los `assets`.

**Planes:** la lista «Lo que deben comprobar la 0b.6 a la 0b.9» está repartida en esas cuatro tareas. «Solo en un móvil de verdad» está en los pendientes de la parte 4 del plan general.

### Revisión experto-seguridad-cripto

- El campo oculto ya no saca el texto del núcleo para pintarse (`CampoSecretoView.kt:333`). Confirmado por test de fuente.
- Con «Ver» quedan letras sueltas en la memoria nativa de Android, y sus posiciones hasta el pintado siguiente. Razonado, sin comprobar; escrito en el plan y para la 0b.9.
- El número de puntos no dice más que antes: la accesibilidad ya recibía la longitud.

### Revisión Ingeniero Móvil Senior

- `updateSelection` va al teclado una vez por lote (`LoteDeCambios.kt`). Una conexión nueva empieza fuera de cualquier lote (`CampoSecretoView.kt:155`). Confirmado por test.
- «Medir» suelta el hilo principal entre tandas: 1 000 seguidas podían ser un ANR.

### Revisión Doctor Rust PhD

- El núcleo no cambia: `largo(enPuntos = true)` ya existía en el puente. Ninguna `.so` cambia en esta ronda.

### Textos para el Abogado Digital (revisión final)

- «midiendo», en la app de prueba. Los errores nuevos de `comprobar-dex.sh` solo salen en la CI.
