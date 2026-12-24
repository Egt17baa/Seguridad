# Tarea 0b.10, pasos 3, 7 y 8: los documentos y lo que queda en `main`

24-12-2026, sobre `0729ab04`. Solo documentos: ningún cambio de código. El paso 4, la revisión y la auditoría, lo hace otra persona, y **la parte sigue abierta hasta entonces**.

## Paso 8: qué ha dejado la 0 bis en `app/src/main`

El rango empieza en `61c572b6`, el commit de los planes. `git diff --stat 61c572b6..0729ab04 -- app/src/main` da 75 archivos, casi todos de otros trabajos: la parte 2, el componente único de los campos de texto y el bloque previo a la parte 3. Por eso se han mirado los commits de la 0 bis uno a uno:

`git log --no-merges --grep='parte 0 bis' 61c572b6..0729ab04 -- app/src/main`

| Commit | Archivo | Qué |
|---|---|---|
| `70973be5` | `nucleo/NucleoNativo.kt` (+33, −1) | Las diez declaraciones `probarCampo*` y su comentario. Es lo que preveía el plan |
| `89339e48` | `ui/theme/Components.kt` (+4, −2) | Solo un comentario, el KDoc de `NoCopy`. **El plan no lo preveía** |

Fuera de esos comentarios y declaraciones, nada de `app/src/main` nombra la variante, su teclado ni sus clases. `app/src/debug` y `app/src/release`, tampoco.

## Lo que no debe entrar en la app publicada

Mirado en el APK de la CI #210 (`Clavero-apk-prueba`, `f7bce598`), que es el de *release* firmado con la clave de prueba. Al lado, el de `pruebaCampo` de la misma ejecución, como control.

| Qué se busca | En el de *release* | En el de `pruebaCampo` |
|---|---|---|
| El paquete `pruebacampo` en el dex | 0 | 171 |
| `CampoSecreto` y `TecladoDePrueba` en el dex | 0 y 0 | 20 y 7 |
| Clases de Robolectric en el dex | 0 | (no se mira) |
| El marcador de una *feature* de prueba en las tres `.so` | 0 | en las tres |
| `probarCampo` en las tres `.so` | 0 | en las tres |
| **Los nombres `probarCampo*` en el dex** | **10** | 10 |

**Lo único de la 0 bis que llega al dex publicado son esas diez declaraciones.** R8 las conserva porque `proguard-rules.pro:17` guarda todos los métodos nativos de `NucleoNativo`, igual que hace con los demás `probar*`. No tienen código detrás: la `.so` publicada no las registra, nada las llama y llamarlas daría `UnsatisfiedLinkError`. Ya estaba dicho en `tarea-0b.3-informe.md`. Se borran con el prototipo, en la parte 4 (DD-3), y queda apuntado en sus pendientes.

**Lo que lo vigila en cada CI:**
- `build` pasa por el APK de *release* `check-manifest.sh --release`, `comprobar-so.sh` y `comprobar-dex.sh`, este con el `mapping.txt` de R8 (`build-apk.yml:111`, `:124` y `:135`). En la #210, los tres dieron OK.
- `nucleo` comprueba que `comprobar-so.sh` rechaza una `.so` con `prueba-campo`, y por su marcador (`build-apk.yml:1011`).
- `prueba-campo` comprueba que las tres guardas rechazan la app de prueba (`build-apk.yml:1489`, `:1493` y `:1508`).
- `NucleoFuenteTest.elCampoDePruebaSoloConSuFeature` (`:75`) y `cadaVarianteLlevaSuSo` (`:587`).

**Límite:** el APK mirado es el de la #210. El del bloque previo a la parte 3 sale de la #211, que seguía en marcha.

## Paso 3: `0bis-medidas.md`

Al día con la #208 y la #210, en Android 13 y en Android 16, con los límites de R41-1. La columna «Por azar» de B6 ya está llena: como mucho 4, lo mismo que el trozo más largo de «Propio» escrito letra a letra.

## Paso 7: los documentos

- **Diseño, §11:** J-3 y J-4, con lo medido.
- **Diseño, §13:** R-2 con lo medido y lo que falta; la segunda parte de R-24, con el texto del plan; R-25, nuevo.
- **Plan general:** los pendientes de la 0 bis, marcados, y la revisión final como pendiente. En la parte 4 se añaden el campo que no reaccionaba en la #202 y borrar las diez declaraciones; las puertas de R41-4 ya estaban.
- **Plan de la 0 bis:** los pasos de la 0b.10, marcados, salvo el 4.
- **La §6 del diseño no se toca.** Lo de DO-2 lo cambia la parte 4, como dicen sus pendientes; `0bis-medidas.md` dice qué.

## Desvíos

- **El commit no se llama «cierre»,** como pedía el paso 8: falta el paso 4.
- **R-24 dice «dos emuladores (Android 13 y 16…)»** donde el texto propuesto decía «un emulador (Android 16…)». Es lo que se ha medido.

## Revisión experto-seguridad-cripto

- La `.so` publicada no lleva el campo ni su marcador, y el dex no lleva sus clases (tabla de arriba).
- Los documentos dicen lo que B6 no mide y que las letras sueltas quedan en orden hasta la recolección (`0bis-medidas.md`, «B6»). Ninguno dice que la contraseña no quede en la memoria (R-8).

## Revisión Ingeniero Móvil Senior

- Robolectric entra solo en los tests de la variante (`app/build.gradle.kts:155-156`).
- La variante hereda de la de depuración y no lleva R8: nada de lo medido vale para la app optimizada (R41-4).

## Revisión Doctor Rust PhD

- Sin cambios en `nucleo/`. `mod prueba_campo` y su registro solo se compilan con la *feature* (`nucleo/src/lib.rs:49-50` y `nucleo/src/jni/mod.rs:896-897`).

## Textos para el Abogado Digital (revisión final)

- **R-24 y R-25** (diseño, §13). R-25 va tal como lo aprobó. R-24 cambia solo en los emuladores y el número de la ejecución.
- **R-2** dice lo que empeora, que también va a las notas de la 3.0 (O-6 y O-7).
