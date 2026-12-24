# 3.0, parte 2: la ronda única

23-12-2026. Rama local `local/parte-2-pk`, sobre `35f63e44`, con la punta de la rama unida en `f8def015`. Recoge el `code-review` (CR-1 a CR-6), las decisiones R35 y las dos zonas de la auditoría. Sin subir.

**Estado:** todo aplicado. Los tests dirigidos pasan en local. Las suites enteras, en la CI. **Nada de esta ronda se ha medido en Android.**

## Hallazgos

«En rojo» quiere decir que quité el arreglo en una copia, recompilé y el test falló.

| Hallazgo | Qué cambió | Test | En rojo | Commit |
|---|---|---|---|---|
| CR-1 (R35-3) | Un contacto que no se lee se compara por su título: aviso propio, con el texto del Abogado, y solo «Guardar como contacto nuevo» | `ContactsTest.unContactoQueNoSeLeeSeComparaPorSuTitulo`, `ContactsViewTest.unContactoQueNoSeLeeTieneSuAviso` | Sí, la comparación. El texto del aviso, no | `0b2da223` |
| CR-2, Z2-3 | `signText` y `verifySignedText` borran su copia del texto | `NucleoFuenteTest.ningunTextoSeCopiaSinBorrarse` | Sí | `e2e6181d` |
| CR-3, Z2-4 | Comentarios del puente y de los códigos, al día | No tiene: solo comentarios | — | `e2e6181d` |
| CR-4 | `streamNonce`, `pkHeader`, `hkdfSha256` y `labelPrefix` salen de la app; quedan en los tests | Los que ya los usaban | — | `e2e6181d` |
| CR-5 | Una sola `monton` para las tres clases del puente | `SobreDiferencialTest.elMismoTopeQueLosTextos` | Sí | `e2e6181d` |
| CR-6 | El KDoc de `senderOf` ya no dice «nunca lanza» | No tiene: solo comentario | — | `0b2da223` |
| U+180E (R35-1, Z1-2) | Es un espacio, como en Android | `elEspacioQueSoloQuitaAndroid`, en `TextoDiferencialTest` y en `FirmasDiferencialTest`; `espaciosDeKotlin` | Sí | `ed290f3a` |
| Inventario (R35-2) | Tabla en `tarea-2.4-informe.md`. `ComprobarArt` compara además Base64 y UTF-8 con lo que da la JVM | `InformeDeCierreTest.laPlataformaDeLaJvm` | No | `ed290f3a` |
| Z1-1 | Lista cerrada de los borrados (abajo) | `BorradosTest.ningunBorradoFalta` | Sí, los cuatro, uno a uno | `878b4733` |
| Z1-3 | El borrado entre registros de `decryptStream` está en la misma lista | El mismo | Sí | `878b4733` |
| Z2-1 | `registrar` busca `OutOfMemoryError` al cargar, y `Nucleo.llamar` trata el error de la JVM como `SIN_MEMORIA` | `NucleoPuenteTest.conElMontonLlenoNoSeCae`, `NucleoCargaTest.traduceCadaCodigo` | Sí, los dos | `e2e6181d` |
| Z2-2 | La limpieza de la excepción pendiente se vigila por texto. Los casos 5 y 6 de `probarError` van también en `pruebaAbort` | `NucleoFuenteTest.laExcepcionPendienteSeQuitaAntesDeCrearLaNuestra` | Sí | `e2e6181d`, `ed290f3a` |
| Z2-5 | El *fuzzing* compara firmante, texto, nombre y datos en el modo «a mano» | `tests/semillas.rs`, con dos semillas nuevas firmadas de verdad (38) | Sí en `mensaje`. No en `archivo_contacto` | `7fc5e251` |

## Los borrados que faltaban por vigilar

- **Era un problema general.** En la bóveda y en los archivos hay muchos más borrados que esos cuatro, y nada los contaba. `BorradosTest` fija todos los de `vault/`, `crypto/`, `Nucleo.kt` y `Streams.kt`: función, si va en un `finally` o en un `catch`, y qué se borra.
- Quitar uno falla. Añadir uno pide su fila.
- **Límite:** lee el código fuente. No ve un secreto nuevo que nadie borra.

## Z2-1, con el montón lleno

Proceso hijo, `-Xmx64m`, KiB libres al llamar. Son mis medidas de esta ronda.

| | 0 | 1 a 128 | 512 |
|---|---|---|---|
| Sin el arreglo, recolector por defecto | cae | cae | no cae |
| Sin el arreglo, Serial | cae | no cae | no cae |
| Con el arreglo, los dos | no cae | no cae | no cae |

- `jni` guarda la clase para todo el proceso, no por hilo (leído en `jni-macros`, `bind_java_type.rs`).
- El error es de `jni` 0.22.4. Avisar a ese proyecto es decisión del dueño.

## Qué he ejecutado

| Prueba, sobre `f8def015` | Resultado |
|---|---|
| `:app:testDebugUnitTest`, dirigidos (`nucleo`, `crypto`, contactos, campos y guardas) | 761, 0 fallos |
| `:app:testPruebaAbortUnitTest` | 16, 0 fallos |
| `:app:lintDebug` | Bien |
| `jvm-check`, dirigidos (`nucleo` y `ContactsTest`) | 284, 0 fallos |
| `cargo test --locked` | 173, 0 fallos; 38 semillas |
| `cargo fmt --check`, también en `fuzz` | Bien |
| `check-cabeceras.sh`, antes de unir la punta | Bien |

`clippy` con todas las *features* y `cargo test --all-features` pasaron antes de los commits, sobre el mismo código del núcleo.

## Qué no he comprobado

- **En ART, nada de la ronda.** Falta medir el montón lleno, los casos 5 y 6 con CheckJNI, Base64 y UTF-8, y la lista de espacios ya corregida. Todo va en el trabajo `emulador` que ya existe (`scripts/emulador/fa0-10.sh`), en la API 36. Ese guion solo ha pasado `bash -n`.
- **U+180E:** lo medido en Android 16 (CI #200) es la diferencia antes del arreglo. En Android 13 no se ha medido; `ComprobarArt` nombra los caracteres que difieran.
- Las suites enteras, arm64, armv7, Miri y un móvil de verdad.
- El *fuzzing* de 30 minutos por objetivo, que va después de los repasos. Aquí los objetivos nuevos solo han corrido con las semillas.

## Revisión experto-seguridad-cripto

- Ninguna primitiva ni formato cambia. U+180E solo afecta a qué espacios se quitan antes de leer un `SG1:` o un texto firmado (`nucleo/src/formato/texto.rs:28`), y los bytes que se autentican son los de antes.
- Un contacto que no se lee no enseña huella ni ofrece reemplazar (`app/src/main/java/app/seguridad/vault/Contacts.kt:258`). Límite con nombre: no se comparan sus claves.
- Las copias del texto que se firma se borran (`app/src/main/java/app/seguridad/crypto/pk/Signatures.kt:99` y `:138`).

## Revisión Ingeniero Móvil Senior

- Con el montón lleno la app recibe un error y no una caída (`app/src/main/java/app/seguridad/nucleo/Nucleo.kt:203`), en la JVM y en ART (abajo, «La CI #201»).
- Las comprobaciones nuevas viven en la variante `pruebaAbort`, fuera de lo que se publica (`app/src/pruebaAbort/java/app/seguridad/pruebaabort/ComprobarPlataforma.kt:26`).

## Revisión Doctor Rust PhD

- Ningún `unsafe` nuevo. La búsqueda de la clase va antes de registrar (`nucleo/src/jni/mod.rs:811`).
- `probar_error` solo se compila con `test-rng` o `prueba-abort` (`nucleo/src/jni/mod.rs:489`), que `comprobar-so.sh` rechaza en una `.so` publicada.

## Textos para el Abogado Digital (revisión final)

El aviso de CR-1 lleva su texto, sin cambios (`abogado-parte-2-aviso.md`). Ningún otro texto visible cambia. Los de `pruebaAbort` no se publican.

## Repaso de la zona 2: RZ2-1 (CR-1, segunda parte)

El aviso no salía cuando el contacto deja de leerse por marcas que el Unicode de la plataforma no conoce. Corregido.

- **Qué cambió:** el título de un contacto que no se lee se compara tal cual, como antes, y también en el NFC del núcleo (`titleIs`, en `vault/Contacts.kt`). `contactNameKey` y `compareKey` no cambian.
- **Por qué las dos formas:** solo con el NFC del núcleo se perdían avisos que ya salían, por ejemplo con un título que el núcleo no admite como nombre.
- **Entrada nueva del puente, `NucleoPk.tarjetaNombre`:** usa `Nombre::de`, sin identidad. Tope de 4096 bytes antes de copiar, códigos y no frases, registrada con las demás y en `CryptoInventarioTest`. Si el núcleo rechaza el nombre, se compara como antes.
- **Tests,** en `TarjetaDiferencialTest`: `elAvisoDelContactoQueNoSeLeePorSuNfc` (los cuatro casos, con tarjetas bien firmadas que la 2.1.2 lee y el núcleo no), `unTituloQueElNucleoRechazaSeComparaComoAntes` y `losErroresDelNombre`.
- **En rojo:** sin el arreglo, el primer test falla, y los cuatro casos, mirados uno a uno, dan `New`. Con solo el NFC del núcleo, falla el segundo.
- **También:** el comentario de `Contexto.OTRA`, en `Nucleo.kt`, ya no nombra HKDF.

**Ejecutado:** app, dirigidos, 533; `jvm-check`, dirigidos, 55; `cargo test --locked`, 173; `clippy` con todas las *features*. 0 fallos. En ART, sin medir.

### El repaso de RZ2-1: los tres casos que quedaban

Con las mismas marcas, tampoco avisaban una tarjeta con mi nombre (`NameIsMine`), un contacto legible con el título cambiado a mano ni un U+200D entre las marcas contra un contacto legible. Corregidos con el arreglo del repaso (`final-audit-parte-2-repaso-rz2-1.md`, apartado 3).

- **Qué cambió:** `contactNameKey` pasa por el NFC del núcleo después de `compareKey` y de las minúsculas (el orden, abajo), y `titleIs` conserva sus dos comparaciones. Lo que dice arriba «Qué cambió» de `contactNameKey` ya no vale.
- **Usos de `contactNameKey`:** solo `checkIncomingCard`, siempre en los dos lados de la comparación. No está en listas, búsqueda ni orden, y nadie la guarda. Su único uso en la app corre en `Dispatchers.Default` (`ContactAddScreen.kt`, `IncomingCardSection`).
- **Tests,** en `TarjetaDiferencialTest`, con tarjetas firmadas y los cuatro nombres: `elAvisoDeMiNombrePorSuNfc`, `elAvisoDelTituloCambiadoPorSuNfc` y `elAvisoConUnInvisibleEntreLasMarcas`, los tres en rojo antes. `laClaveDeUnNombreCorrienteNoCambia` compara con la fórmula de antes, también en nombres que el núcleo rechaza.
- **Por qué `titleIs` conserva las dos:** con la simple se perdía un aviso que `0c36231b` daba, el de un contacto que no se lee cuyo nombre cabe en 64 bytes, los pasa al ponerlo en NFKC (por ejemplo, con U+FDFA) y lleva esas marcas desordenadas. Lo fija `unNombreQueCreceDemasiadoAvisaSiElContactoNoSeLee`, en rojo con la simple.
- **Límite con nombre:** si la clave, ya en NFKC y en minúsculas, pasa de 64 bytes y lleva marcas en otro orden, el mío (paso 4) y el de un contacto que se lee (paso 5) siguen sin avisar, como con `0c36231b`. Está en el KDoc de `checkIncomingCard` y en `unNombreQueCreceDemasiadoNoAvisaEnLosDemas`.

**Ejecutado:** `jvm-check`, dirigidos: `TarjetaDiferencialTest`, `ContactsTest`, `ContactsViewTest`, `CryptoInventarioTest` y `NucleoFuenteTest`; 143 tests, 0 fallos. Con la segunda comparación de vuelta, los tres de tarjetas y contactos: 102, 0 fallos. En ART, sin medir.

**El orden (R40-2, `final-audit-parte-2-comprobacion-r40-2.md`).** `c69a0022` ponía las minúsculas después del núcleo, y se perdían avisos que la `v2.1.2` daba: «ẞ» ocupa tres bytes y «ß» dos, así que un nombre pasaba por el núcleo y el otro no; y «ẖ» tiene letra compuesta, pero «H̱» no. Ahora las minúsculas van antes: la clave sale solo de la de la `v2.1.2`, y dos nombres que coincidían siguen coincidiendo. `titleIs` no cambia.

- **Tests:** `loQueLa212VeIgualSigueAvisando` (paso 4) y `loQueLa212VeIgualSigueAvisandoPorElTitulo` (paso 5), con tarjetas firmadas, en los dos sentidos y con la `v2.1.2` al lado, los dos en rojo antes.
- **Ejecutado:** los mismos tres de tarjetas y contactos: 104 tests, 0 fallos. Con el orden anterior, los nueve casos dan `New` uno a uno, y fallan esos dos tests. En ART, sin medir.

## La CI #201: el puente «sin resultado» en ART

**Fallaba la comprobación, no el núcleo.** Lo he medido con ART de verdad: Android 16 x86_64 en un emulador por software, con la misma imagen y el mismo límite de 192 MB que la CI. Es mucho más lento, así que aquí valen los pasos y no los segundos.

| Hipótesis | Resultado |
|---|---|
| Llenar el montón es lento | **Sí.** No llegaba a llamar al núcleo. Se llenaba con listas de referencias, y ART revisa los 192 MB enteros en cada recolección, dos o tres por cada uno de los 19 tamaños: 13 s de media cada una, y 85 ms con bloques de bytes |
| Un bucle sin fin | No. Avanzaba tamaño a tamaño |
| La pantalla no puede pintar | No era la causa. Pero con menos del 1 % libre ART rechaza hasta 32 bytes, y los hilos de Android (los de los finalizadores) fallan y pueden **cerrar la app**. Lo he visto tres veces |
| Z2-1 en otra forma | No en la #201, porque no llegó. **Sí existe en ART:** ver el control |

Que en la CI pasara lo mismo es una deducción: allí no se guardó el registro.

**Qué cambia** (`ComprobarArt.kt`, `PuenteSolo.kt`, `fa0-10.sh`):
- Se llena con bloques de bytes, en dos tamaños y un resto, con un tope propio de 60 s que da su mensaje. La espera del guion no cambia.
- El montón se suelta antes de nada más. Los textos y la función de dentro se crean antes: ART crea la cadena de una constante la primera vez que se usa, y entonces no cabía.
- **Corre en un proceso de ART sin pantalla**, `PuenteSolo`, con el mismo APK, la misma `.so` y la memoria de una app. En la app pasó tres veces seguidas y a la cuarta la cerró Android: le llegó un mensaje de Android con el montón lleno, y es Android quien llama entonces a `FatalError`. Eso puede pasarle a cualquier app y no dice nada del núcleo. Reintentar habría podido tapar un fallo de verdad. El botón «Comprobar el puente» se quita.
- Los pasos salen por la salida del programa, y si falta el resultado el guion dice el último. **No mira la pantalla** (R1-3) ni lee los pasos del registro.
- El programa confirma si ART tiene CheckJNI, que ahora se pide con `-Xcheck:jni`.

**El control.** Con `debug.clavero.sinbusqueda` a 1, y solo en la `.so` de `prueba-abort`, no se busca antes la clase. La llamada no vuelve, y los marcos del núcleo en la pila crecen de cinco en cinco: de 4 a 149 en dos minutos y medio dentro de la app, y hasta 389 en cinco minutos en el proceso solo. Es la recursión de Z2-1, lenta porque cada vuelta espera varias recolecciones. En un móvil sería una app parada, que Android acaba cerrando. El guion exige ver 20 marcos o más; sin recursión son 4. `NucleoFuenteTest.laBusquedaDeOutOfMemoryErrorSoloFaltaEnLaPrueba` fija que en la versión publicada la búsqueda va siempre.

**Una lectura más de `logcat`** (`marcos_del_nucleo`, en `comun.sh`), para contar esos marcos: por el número del proceso de prueba, sin archivo, y solo pasan dos cifras. `WorkflowHardeningTest` fija la línea entera y sale en rojo con otra lectura, con la misma sin el proceso y con la misma sin el filtro. Clavero sigue sin escribir en el registro (`NucleoFuenteTest.nadaSeEscribeEnElRegistro`).

**Comando** (Android 16, API 36, `aosp_atd` x86_64, sin KVM): la sección 4 de `bash scripts/emulador/fa0-10.sh Clavero-prueba-abort.apk`, con `ANDROID_HOME`, `EMULADOR_SERIE` y `EMULADOR_ESPERA=300`.

| Pasada | Resultado |
|---|---|
| CheckJNI a 0 | Bien, en 66 s |
| CheckJNI a 1 | Bien, en 62 s |
| Sin la búsqueda | No vuelve en 302 s; 389 marcos del núcleo. El control vale |

**No mide:** los tiempos con KVM, arm64, Android 13 a 15, ni el guion entero (las secciones 1 a 3 no han cambiado). Eso lo dirá la CI en lo que cubre: x86_64 y API 36.

## El repaso de la zona 1

- **R1-1.** Reproducido: 13 y 15 procesos de 16 por defecto, y 0 de 16 con `-XX:UseAVX=2`, que es lo elegido (`gradle/nucleo.gradle.kts`). No es un error de Bouncy Castle: es el código que C2 genera para `verifySignedText` cuando mete dentro el de Bouncy Castle, que es el segundo compilador de la JVM. Excluir solo `rfc8032` **no** lo arregla (14 de 16). La tabla, en `tarea-2.14-informe.md`.
- **R1-2.** `BorradosTest` guarda el bloque de cada borrado, no cuenta lo que está en un comentario y marca lo que va detrás de un `throw`, un `return` o un `if` sin llaves. Las cinco alteraciones del repaso, y quitar el borrado, salen en rojo.
- **Los tres Info del repaso final** (`final-audit-parte-2-repaso-final-zona-1.md`):
  - **I-1:** corregido lo que se decía de Bouncy Castle, aquí y en `tarea-2.14-informe.md`.
  - **I-2:** un `break` o un `continue` justo delante de un borrado también se ven. Un `if` o un `throw` de varias líneas, no: es un límite escrito en `BorradosTest`.
  - **I-3:** `marcos_del_nucleo` empieza de nuevo cuando el número de marco no crece, así que no suma pilas si el registro pierde su primera línea. Seis pilas de 4 marcos daban 24 y ahora dan 4 (`WorkflowHardeningTest.theFramesOfTwoStacksAreNeverAdded`). Probado con registros simulados, también con one-true-awk, el programa del que sale el `awk` de Android; sin repetirlo en un emulador.
- **R1-3.** Dentro del arreglo de arriba, sin un `sleep`.
- **R1-4.** El UTF-8 no estricto está en el inventario, y también lo que la CI #201 midió bien en ART: los espacios con la lista corregida y las funciones de la plataforma.

**Tests** (dirigidos): app, 307, con todo `app.seguridad.nucleo` y la guarda del flujo; `pruebaAbort`, 16; `jvm-check`, 64; Rust, 173; `clippy` con todas las *features*, también para Android x86_64 y arm64, y `lint`. 0 fallos.

**Sin medir:** cuánto alarga R1-1 las suites. Con la opción, `jvm-check` entera suma 736 s de tests; falta la misma pasada sin ella. La CI dirá la diferencia con la #201.

### Revisión experto-seguridad-cripto
No cambia ninguna primitiva ni formato. La búsqueda previa solo puede faltar con la *feature* `prueba-abort` (`nucleo/src/jni/mod.rs`, `registrar`), que no va en la versión publicada.

### Revisión Ingeniero Móvil Senior
`PuenteSolo` y el control viven solo en la variante de prueba. La causa de la #201 y la del cierre por *binder* están medidas en ART, no supuestas.

### Revisión Doctor Rust PhD
Un `unsafe` nuevo, en `prueba_abort.rs` (`sin_busqueda`), con su `SAFETY`: búfer de `PROP_VALUE_MAX` y nombre acabado en cero. Solo en la prueba.

### Textos para el Abogado Digital (revisión final)
Ninguno que vea el usuario. Se quita un botón de la app de prueba, que no se publica.
