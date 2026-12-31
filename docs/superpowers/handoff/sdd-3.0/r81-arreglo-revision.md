# Revisión del arreglo de R81

**Veredicto: se une con arreglos.** El arreglo es correcto y no hay nada Crítico, Alto ni Medio. Hay un Bajo, una comprobación que se pierde en `CaracterizacionTest`, y cuatro Informativos.

**Condición aparte (R81 §2, R82 §2 y `CLAUDE.md`):** `copiaIdaYVuelta` tiene que salir en verde en Android 13 y 16 antes de unir. No he visto esa ejecución: `progress.md:1018` dice que la CI #218 va «sin R81».

**Cómo se ha revisado:** solo lectura, sin ejecutar nada. Rutas relativas a `/home/user/clavero-r81/`. No he podido usar git. He leído los archivos del árbol y coinciden con el diff.

## Hallazgos

| Severidad | Hallazgo | Dónde |
|---|---|---|
| Baja | Con adjuntos ya no se comparan los metadatos, el directorio central ni el final del ZIP | `CaracterizacionTest.kt:701-707` |
| Informativo | `nadieCambiaElNivelDelZip` se puede esquivar, y una de sus ramas no caza nada | `NucleoFuenteTest.kt:1049` |
| Informativo | La mutación de `WorkflowHardeningTest` prueba que el texto está, no que se ejecuta | `WorkflowHardeningTest.kt:1651, 2089` |
| Informativo | La ida y vuelta en ART solo corre en una ejecución manual fuera de `main` | `build-apk.yml:1133, 1228` |
| Informativo | La diferencia 13 del plan ya describe el *commit* siguiente | plan de la parte 3, línea 113; `CaracterizacionTest.kt:689-690` |

### B-1 (Baja, comprobado). Se pierde una comprobación en las copias con adjuntos

- **Antes:** `assertArrayEquals(a, b)` fijaba el archivo entero.
- **Ahora, con adjuntos:** se comparan nombres, orden, número de entradas y contenido. Todo se lee con `ZipInputStream`, que recorre las cabeceras locales y para al llegar al directorio central.
- **Lo que deja de mirarse:**
  - de cada `att/…`: la hora, el método, el campo extra y el comentario;
  - el directorio central con adjuntos;
  - lo que haya detrás del final.
- **Lo que sigue cubierto:** el caso «sin adjuntos» sigue byte a byte, así que cubre la marca, `vault.json` y la estructura general.
- **Precondición:** un cambio futuro en `Backup.kt:176`. Por ejemplo, poner `time = file.lastModified()` en la entrada dejaría sin cifrar, dentro de la copia, la fecha de cada adjunto. Ningún test de los que he leído lo vería. Hoy no pasa: `ZipEntry("att/$id.bin")` no lleva nada más.
- **Por qué importa ahora:**
  - la 3.23 bis leerá los adjuntos por el directorio central;
  - R83 quitará también la comparación byte a byte del caso sin adjuntos.
- **Arreglo mínimo:** abrir `a` y `b` con `ZipFile` y comparar, en orden:
  - nombre, tamaño, CRC, método, extra y comentario de cada entrada, y el comentario del ZIP;
  - que la hora de cada entrada de `b` sea la de escribir, con 2 s de margen;
  - que el archivo acabe justo en su registro final (22 bytes sin comentario).
- **De paso:** con adjuntos, `a.contentEquals(b)` nunca se cumple, así que el bucle de `:696-700` da siempre las cinco vueltas. No es un fallo, pero el comentario de `:690` ya no vale para ese caso.

### I-1 (Informativo). El test de fuente se puede esquivar

- **Hoy no hay ningún caso (comprobado).** En `app/src/main` solo `Backup.kt:15-18` y `Png.kt:6` (`CRC32`) importan `java.util.zip`.
- **No ve:**
  - `setStrategy(`, que en `Deflater` lleva al mismo `deflateParams` (lo sé por OpenJDK; no lo he leído aquí en el código de Android);
  - `` `setLevel`(0) `` con acentos graves;
  - `getMethod("setLevel")`.
- **La rama `.level =` no caza nada real:** ni `Deflater` ni `ZipOutputStream` tienen `getLevel`, así que Kotlin no ofrece esa propiedad y `deflater.level = 0` no compila. En cambio, daría rojo con cualquier `x.level = …` ajeno.
- **Arreglo mínimo:** buscar `\bset(Level|Strategy)\b` en el código sin comentarios y quitar la rama `.level`.
- **Para la 3.6 bis:** el test que lo sustituye prohíbe `Deflater` y `DEFLATED`, pero `zip.setLevel(0)` no contiene ninguna de las dos palabras. Conviene conservar también esta prohibición.

### I-2 (Informativo). La mutación del guion

- **Sí caza:** quitar el `|| falla`, poner `true ||` delante o cambiar la clase que se ejecuta.
- **No caza:** meter el bloque en `if false; then`, un `exit 0` antes, o calcular `bien` a partir de `salida`.
- Es el límite de todo `emulatorScripts`, no de este *commit*.
- **Arreglo:** ninguno obligatorio. Si se quiere cerrar aquí, fijar el bloque entero, de `que=` a `di "$bien"`, como un solo texto.

### I-3 (Informativo). Cuándo corre en ART

- `prueba-abort` y `emulador` piden `workflow_dispatch` y no estar en `main`. Un *push* o un PR solo pasan el test de fuente.
- **Arreglo:** ninguno en el código. Lanzar la CI a mano sobre este *commit* y apuntar su número en `progress.md`.

### I-4 (Informativo). El texto de la diferencia 13

- El plan dice ya «guarda sus archivos sin comprimir». Este *commit* los comprime con el nivel de siempre.
- Se corrige solo al entrar `STORED`. Si `STORED` no se une, hay que volver al texto de R81.

## Respuestas a las siete preguntas

1. **Caminos a `deflateParams`: ninguno en el código propio (comprobado).**
   - Hay un solo `ZipOutputStream`, en `Backup.kt:160`, sin `setLevel`, `setMethod` ni subclase. No hay ningún `Deflater` ni GZIP propio.
   - La única llamada de la app a `writeBackup` está en `VaultStore.kt:1627`.
   - Que eso baste en Android 13 lo apoya la causa leída en `barrido-plataforma.md` §2. No he leído el interior de las bibliotecas.
2. **`copiaIdaYVuelta` es válida (comprobado).**
   - Usa el `writeBackup` y el `BackupReader` de la app, y compara `vault.json`, los ids y los bytes de cada adjunto.
   - Una excepción cuenta como caso malo. Un `Error` no se captura: no sale la frase y el guion falla.
   - La frase buena se escribe una sola vez, al final. El test de la JVM fija que son 16 casos y prueba cuatro roturas.
   - **El rojo cuadra:** R82 apunta 12 de 16 en Android 13. Los que no fallan son los que tienen de primero el adjunto de 100 bytes: dos por cada bóveda, cuatro en total.
   - Faltan el adjunto vacío, el de 5 MiB y otro lector. R82 y R83 los dejan para la 3.6 bis.
3. **El bloque de `fa0-10.sh:279-284` falla de verdad (comprobado leyendo).**
   - Exige que la salida entera sea la frase y `salida 0`. Da rojo si no arranca, se corta (137), no imprime nada, imprime de más, acaba con otro código, falla `mkdir` o se cuelga `adb`.
   - El `|| true` no lo tapa, porque la comparación va después.
   - Corre en las dos API: `imagen: [4k33, 4k]` (`build-apk.yml:1237`), fijado en `WorkflowHardeningTest.kt:909` y con mutaciones en `:2022`.
   - Si falla un paso anterior del guion, este no se ejecuta, pero el trabajo ya queda en rojo.
4. **`CaracterizacionTest`:** nombres, orden, número de entradas y contenido se conservan. Metadatos, directorio central y final, no (B-1).
5. **Se pueden esquivar:** I-1 e I-2.
6. **La 2.1.2 y el oráculo:**
   - `CaracterizacionTest.kt:706` lee la copia de hoy con el lector de la 2.1.2 y con el actual, y compara resúmenes de los datos y de cada adjunto. Es en la JVM; con la 2.1.2 en Android no lo he visto probado.
   - El oráculo no está en el diff y conserva su `setLevel` (`oraculo/vault/Backup.kt:164`). Lo vigilan `OraculoTest.kt:22-32` y `build-apk.yml:1051-1056`.
   - El tope de lectura sigue holgado: `aCopyAtTheLimitsIsStillRead` pasa ahora por el código nuevo, con 1 998 adjuntos al azar.
7. **Nada de `pruebaAbort` llega al APK publicado (comprobado).**
   - El código está solo en `src/pruebaAbort`, un tipo de compilación propio (`build.gradle.kts:73-78`). La CI publica desde `assembleRelease` (`build-apk.yml:106`).
   - `check-manifest.sh:113-122` rechaza ese paquete con `--release`. Se aplica al APK sin firmar y al firmado (`build-apk.yml:111, 498`).
   - `CopiaIdaYVuelta` no añade permisos ni componentes, y solo usa datos inventados.

**Alcance:** `STORED` no está en este *commit*, como pide R83 §5. El arreglo de `Backup.kt:167` es, palabra por palabra, el que pide R81.

## Supuesto o sin verificar

- Que los tests de la JVM estén en verde: no los he ejecutado ni he visto su salida.
- El rojo de Android 13, que solo conozco por R82, y el verde de Android 13 y 16.
- arm64, armv7, ART actualizado por Google Play y Android 14, 15 y 17.
- Cuánto tarda en un móvil comprimir los adjuntos con el nivel normal. R81 ya lo deja «sin medir».

## Revisión experto-seguridad-cripto

- El fallo era de disponibilidad. No cambian el formato, el cifrado, los topes ni la comprobación del SHA-256 al escribir (`Backup.kt:185-191`).
- Comprimir no filtra nada nuevo: los adjuntos ya entran cifrados (`VaultStore.kt:1602-1604`).
- El lector sigue cerrando ante un ZIP roto y borra lo escrito (`Backup.kt:277-284`).
- B-1 es la única pérdida: una fuga futura de metadatos sin cifrar pasaría sin que nadie la viera.

## Revisión Ingeniero Móvil Senior

- La prueba está donde debe: en ART, en un proceso propio, con la memoria de una app y el código real.
- La variante no pasa por R8 (`initWith(debug)`, `build.gradle.kts:74`), así que no necesita reglas para conservar la clase. A cambio, no prueba el código ya optimizado por R8. El fallo de R81 está en la plataforma, así que aquí no resta valor.
- Escribe en memoria y no por SAF. Ese hueco ya tiene tarea: el caso D de la 3.6 bis.

## Revisión Doctor Rust PhD

- El diff no toca `nucleo/`, el puente JNI ni ningún `unsafe`.
- `CopiaIdaYVuelta` no carga el núcleo: pasa `vaultVersion`, y así `writeBackup` no decodifica la bóveda (`Backup.kt:148`).
- No hay cambios en crates, `Cargo.lock` ni `deny.toml`.

## Textos para el Abogado Digital (revisión final)

- Ningún texto nuevo a la vista de quien usa la app. `COPIAS_BIEN` y `COPIAS_MAL` solo salen en la app de prueba y en el registro de la CI.
- El aviso público sobre Android 13 ya está puesto (`progress.md:1008`) y este *commit* no lo cambia.
