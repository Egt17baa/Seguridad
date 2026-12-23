# Revisión de las tareas 2.9 y 2.10 (y repaso de la ronda de la 2.8)

Rango `83a871e2..8b87716d`, en una copia propia ya borrada. No he usado Gradle: había otro en marcha al empezar y al volver a mirar. Compilé `jvm-check` y la `.so` por mi cuenta.

## Veredicto

**Aprobadas las dos, y la ronda de la 2.8 también.** No hay hallazgos Críticos, Altos ni Medios. Hay uno Bajo, de tests que faltan, y cuatro informativos.

- **Firmas y tarjetas:** Rust no acepta ninguna que la 2.1.2 rechace. Lo que rechaza de más es solo lo de la DD-1.
- **Errores:** los textos y el orden son los mismos.
- **`.sgsig` malo:** se rechaza sin leer el archivo.
- **Identificador:** no queda abierto tras un error, una cancelación o falta de memoria.
- **`clavesDeDestinatario`:** pasa en su forma final, con la JVM y con `cargo test`.

## Hallazgos

### B-1 (Bajo). Cuatro borrados que ningún test ve
El código borra bien. Lo que falta es que un cambio futuro que lo rompa haga fallar algo. Estas alteraciones sobreviven a los tests:

| Alteración | Dónde |
|---|---|
| `text()` no pone a cero los bytes que devuelve el núcleo | `Signatures.kt`, `text` |
| El bloque de 64 KiB del archivo no se pone a cero | `Signatures.kt`, `readInto` |
| El texto normalizado no se suelta si la firma no vale | `pk/texto_firmado.rs`, `verificar_texto` |
| La clave derivada de la semilla no se borra | `pk/identidad.rs:29`, `desde_semilla` |

**Arreglo:**
- **El bloque de 64 KiB:** un `InputStream` que guarde el array que recibe en `read` y mire al final que está a cero. Lo he probado con el código de hoy y funciona. Conviene mirarlo también cuando la lectura falla.
- **El texto normalizado:** añadir a `loFirmadoSeBorra` una firma mala, con el mismo mínimo de bytes borrados.
- **`text()` y `desde_semilla`:** ampliar el test de fuente `laSemillaSeBorra`, que hoy solo mira `identidad_nueva` y `copiar_fijo`.

### I-1 (Info). Cerrar la identidad mientras se firma un archivo da otro resultado
- **Qué cambia:** la 2.1.2 tomaba el firmador antes de leer y acababa la firma. Ahora sale `IllegalStateException` («La identidad está cerrada»), porque la identidad se usa al final. Lo he ejecutado en los dos lados.
- **Alcance:** la app no puede llegar. `withIdentity` abre una identidad propia por operación y la cierra al terminar. Además falla hacia el lado seguro.
- **Arreglo:** ninguno en el código. Decirlo en el informe de la 2.9, donde no está.

### I-2 (Info). Un comentario dice algo falso, por prudencia
- `texto_firmado.rs:80-81` y el informe de la 2.9 dicen que la memoria propia del crate de NFC «ni se borra». Sí se borra: el asignador del núcleo la pone a cero.
- **Medida:** firmar 200 000 bytes de letras borra 600 163 bytes. Con 200 000 bytes de marcas seguidas borra 6 194 339.
- Sí es cierto que no pasa por `reservar`: sin memoria ahí, el proceso se cierra. La 2.1.2 daba un `OutOfMemoryError`, que las pantallas tampoco capturan.
- **Arreglo:** quitar «ni se borra» y decir que sin memoria se cierra.

### I-3 (Info). «Escribe las claves solo si vale» no tiene test
- El KDoc de `tarjetaLeer` promete no tocar `ed` ni `kem` si la tarjeta es mala. Escribir `ed` antes de comprobar sobrevive a los tests, ahí y en `textoVerificar` (cuyo KDoc no lo promete).
- No tiene efecto: Kotlin descarta los dos arrays con la excepción.
- **Arreglo:** una línea por entrada, que mire que `ed` sigue a cero tras un error.

### I-4 (Info). Menores de texto
- `pk/identidad.rs:3` dice que las claves privadas «no salen de Rust». Vale para el objeto de Rust, pero hasta la 2.12 la JVM deriva las mismas. Es la I-4 de la 2.8 y se cierra sola en la 2.12.
- El punto «Abrir una identidad con las 64 ocupadas» del plan general debería nombrar también la tabla nueva de archivos firmados. Tiene otros 64 sitios y el mismo `OutOfMemoryError`.
- Hay cuatro líneas de KDoc sin partir: `Card.kt:107`, `:199`, `:210` e `Identity.kt:38`.

## Lo que he comprobado

**Firmas fabricadas, con generador y curva propios**
- 60 000 casos por las funciones de la app: 20 000 `.sgsig`, 20 000 textos y 20 000 tarjetas.
- A y R de orden primo, mixto y pequeño; escrituras no canónicas; S correcta, con L sumada, equivocada y con bits altos.
- 12 000 de ellos, con la aritmética de curvas de 32 bits en serie.
- La regla estricta, calculada aparte, acierta en todos.

Desglose de los 48 000 con la aritmética normal:

| Resultado | Casos |
|---|---|
| Normales, valen en los dos | 4 515 |
| Raras, valen en los dos | 2 342 |
| Las rechaza Rust de más, siempre con A o R de orden pequeño o mixto | 21 213 |
| No valen en ninguno, con el mismo error | 19 930 |
| **Las acepta solo Rust** | **0** |

**Entradas estropeadas:** mismo resultado, clase de excepción y texto que la 2.1.2 en todas:
- 40 000 textos: espacios raros, sustitutos sueltos, varios `SGS1:`, el último carácter cambiado y cabeceras de otro tipo;
- 14 000 tarjetas con el interior al azar, casi todas bien firmadas;
- 10 000 nombres al escribir la tarjeta;
- 10 000 `.sgsig`;
- los topes exactos de 1 MiB, al firmar y al comprobar.

**El desvío `firmaArchivoNuevaVerificar`**
- Con cabecera, tamaño o clave malos hay 0 lecturas del archivo. En los demás casos, el mismo número de lecturas que la 2.1.2.
- La lectura se cortó en sitios al azar con `IOException`, `CancellationException`, `SecurityException` y `OutOfMemoryError`. Sale la misma excepción y después caben otra vez 64 archivos y 64 identidades.
- Un bloqueo no tiene camino propio. La operación acaba, o se cancela en la siguiente lectura, y pasa por el mismo `finally`.

**Falta de memoria:** el fallo se inyectó en las reservas 1 a 15 de siete operaciones. Siempre sale `OutOfMemoryError` o el resultado bueno, y no queda nada abierto.

**Concurrencia:** 12 hilos y 1 800 rondas por ejecución, en dos ejecuciones, sin fallos ni pérdidas.

**Tiempo:** 480 KB de marcas alternas tardan 40 ms. La 2.1.2 tardaba 30 s en esta máquina, así que desaparece un bloqueo largo con un texto hostil.

**Alteraciones:** 27.
- 20 las ve algún test.
- 7 sobreviven: las cuatro de B-1, las dos de I-3 y una equivalente (el tope de la tarjeta, que se mira dos veces).

**Tests del repositorio**
- `cargo fmt` y `clippy` con todas las *features*, limpios.
- 31 de Rust: `pk`, `jni`, texto y Base64.
- 228 y 515 de la JVM, en dos tandas que se solapan en parte. Entran `CaracterizacionTest`, `EfectosDeFlujoTest` y `DatosFijosTest`.
- `check-cabeceras.sh`, bien.

## Estado de los hallazgos de la 2.8

| Hallazgo | Estado |
|---|---|
| B-1, `anadir_bytes` sin sitio | **Cerrado.** Con la reserva corta fallan 29 tests de mi selección |
| B-2, borrado de las copias del puente | **Cerrado.** `mem::forget` del mensaje, al firmar y al comprobar, y el de la semilla fallan |
| I-1, 64 identidades | **Abierto, bien apuntado** en la parte 3; falta nombrar la tabla de archivos |
| I-4, claves también en la JVM | **Abierto hasta la 2.12**, con su comprobación en la 2.15. Ningún texto publicado dice lo contrario |
| I-5, la línea de la DD-1 | **Abierto, como estaba previsto.** El literal está en el plan (README en la 2.12, notas en la parte 7) y la 2.15 lo comprueba. El README de este commit no lo lleva |

## No comprobado

- `:app`, `jvm-check` con Gradle, lint, R8 y la CI.
- Un móvil o un emulador, y el NFC de un Android de verdad.
- Java 17, aarch64 y armv7: son del autor.
- Miri. El del autor no terminó en `texto_firmado` ni en `tarjeta`, que no tienen `unsafe`.
- La pantalla de una tarjeta que ya no se lee: solo por el test de fuente.

## Revisión experto-seguridad-cripto

- La regla estricta es una sola (`pk/firma.rs`) y llega a textos, archivos y tarjetas. `es_clave` rechaza la clave antes de leer, y el contexto de Ed25519ph es el de la 2.1.2.
- El sondeo de X25519 está en un solo sitio (`pk/hpke.rs`, `ClaveDestinatario::leer`). Sin él fallan 2 tests de Rust y 5 de la JVM.
- El `.sgsig` se copia una vez, así que lo que se comprueba es lo que se usa.
- El NFC falla hacia el lado seguro (R25). He medido los mismos 80 puntos de código con Java 21.
- Sin primitivas ni crates nuevos.

## Revisión Ingeniero Móvil Senior

- `signFile` y `verifyFileSignature` sueltan siempre con `conManejador`. La cancelación llega por `CheckedInputStream` y sale tal cual.
- Los topes se miran antes de copiar: 1 MiB en el texto y 4 096 bytes en la tarjeta.
- MASVS-CRYPTO y MASVS-CODE, sin hallazgos nuevos. En MASVS-STORAGE, solo los tests de B-1.
- `toCharArray()` crea una copia más del texto en la JVM, que no se borra. No empeora lo de hoy, porque el texto ya es un `String`.

## Revisión Doctor Rust PhD

- Las diez entradas nuevas tienen la firma JNI que declara Kotlin y su `SAFETY`. No hay otro `unsafe`.
- `firma_archivo_datos` rechaza largos negativos o mayores que el array. El búfer fijo de 102 bytes basta para distinguir todos los errores.
- El resumen vive en un `Option` y se gasta una vez. Ningún `con` va dentro de otro.
- La medida de `Normalizado` y lo que escribe `anadir` coinciden, y sale en una sola reserva.
- Lo único fuera de `reservar` es la memoria del crate de NFC (I-2).

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo. Los literales O-1 y O-2 de `abogado-2.9-nfc.md` están en los planes. El README de este commit no los lleva todavía: entran con la 2.12.

## Para `progress.md`

- Revisión de la 2.9 y la 2.10, con la ronda de la 2.8: **aprobadas**, sin Medios. 60 000 firmas fabricadas y 74 000 entradas estropeadas contra la 2.1.2: Rust no acepta ninguna de más, solo rechaza de más lo de la DD-1, y los errores son los mismos.
- `.sgsig`: uno malo se rechaza con 0 lecturas. No queda ningún identificador abierto tras errores, cancelación o falta de memoria. `clavesDeDestinatario`, en su forma final, pasa en la JVM y en Rust.
- **B-1 (Bajo), en la siguiente ronda:** tests del borrado de `text()`, del bloque de 64 KiB, del texto cuya firma no vale y de la clave derivada en `desde_semilla`.
- **Info:** I-1, cerrar la identidad a mitad de un archivo da ahora un error (la app no llega). I-2, el comentario «ni se borra» es falso. I-3, un test de que las claves no se escriben tras un error. I-4, textos menores.
- **De la 2.8:** B-1 y B-2, cerrados. I-1, a la parte 3, nombrando también la tabla de archivos firmados. I-4 e I-5, abiertos hasta la 2.12 y la 2.15.
- **Sin comprobar por el revisor:** Gradle, la CI, Android, Java 17, ARM y Miri.
