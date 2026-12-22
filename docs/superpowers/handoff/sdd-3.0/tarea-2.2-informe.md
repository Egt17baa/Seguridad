# 3.0, parte 2, tarea 2.2: la foto de los formatos de hoy contra la 2.1.2

22-12-2026. Encargo: plan de la parte 2, «Tarea 2.2», con R16-1 del dictamen del director (`director-parte-2-plan.md`). Solo tests y recursos nuevos: nada en `app/src/main` ni en `nucleo/`.

## Qué hay

En `app/src/test/java/app/seguridad/nucleo/formatos/`:

| Archivo | Qué es |
|---|---|
| `AleatorioFijo.kt` | `SecureRandom` con semilla (SHA-256 de un contador) que apunta cuánto se pide en cada llamada |
| `CasosHostiles.kt` | `Desenlace`, `desenlace`, `variantes` y `Foto`, que pasa cada caso por los dos lados, cuenta los errores vistos y falla si un barrido deja de llegar a uno |
| `Lado.kt`, `LadoHoy.kt`, `LadoDeLa212.kt` | Las operaciones de cada formato, con tipos neutros. El cuerpo de los dos lados es el mismo; solo cambian los `import` |
| `CaracterizacionTest.kt` | 10 tests: uno por formato (los nueve del plan) y el de la diferencia encontrada |
| `DatosFijosTest.kt` | 7 tests: los datos ya escritos, y la bóveda con identidad y contactos |

`Lado*.kt` no estaban en el plan: evitan escribir cada caso dos veces.

En cada formato, hoy y la 2.1.2 dan el mismo desenlace (valor, o clase y texto del error) con:
- lo bueno, en los tamaños de los bordes, y lo escrito con el mismo aleatorio: los mismos bytes **y** las mismas peticiones, en el mismo orden;
- cada byte cambiado, cada truncado y cada zona a 00 y a FF, y los 256 valores de cada byte de la cabecera que elige algo;
- dos fallos a la vez, con el texto esperado escrito en el test: es lo que fija el orden;
- los topes por los dos lados: coste de Argon2id, nombre sellado de 1024 y 1025 bytes, mensaje de 64 KiB y un byte, 8 intentos al abrir, tarjeta de 4096 y 4097, texto de 1 MiB, copia de 2 000 y 2 001 archivos, 6 MB, 33 MiB, 100 MB y 110 MB leídos, 10 000 y 10 001 elementos o etiquetas de más, y 16 y 17 niveles de JSON;
- lo hostil bien sellado o bien firmado, armado a mano: datos asociados, etiquetas e `info` quedan escritos también en el test.

No se fija, a propósito, lo que el diseño admite que cambie: cuánto se ha escrito antes de un fallo (solo que sea un principio del contenido), las firmas con claves de orden pequeño o mixto (tarea 2.0) y los nombres con caracteres nuevos de Unicode.

## La bóveda con identidad y contactos (R16-1)

`vault-2.1.2.json` no trae identidad ni contactos. Se ha escrito `boveda-v4-contactos.json` y su copia `.sgbak` con el oráculo, `AleatorioFijo(212)` y el coste mínimo. Lleva una identidad, dos contactos buenos (uno verificado) y dos con una tarjeta que ya no se lee: «Cea», bien firmada y con el nombre sin normalizar, y «Dea», que no es Base64.

**Cambio respecto al plan:** están en `app/src/test/resources/formatos/`, no en `resources/seguridad/`. `DatosAnterioresPorRustTest.cadaArchivoRealTieneSusTests` fija la lista exacta de esa carpeta, y el encargo no deja tocar tests que ya existen.

**Cómo se rehacen:** el `README.txt` de esa carpeta. `losDatosFijosSonLosDelOraculo` comprueba que son byte a byte los del generador (la copia, archivo a archivo, porque el ZIP lleva la hora).

`unaTarjetaGuardadaQueNoSeLeeSeQueda` comprueba, por `VaultStore`, que una tarjeta que no se lee no estorba: la bóveda se abre, la lista tiene los cuatro contactos, comprobar otra tarjeta la salta, y guardar otra entrada, cambiarle el nombre o hacer una copia la conservan.

## Diferencias encontradas entre hoy y la 2.1.2

**Una, y no se llega a ella desde la app.** La enseña `CaracterizacionTest.leerConUnaClaveQueNoMide32`. `VaultCrypto.read` con una clave de datos que no mide 32 bytes: la 2.1.2 abría lo sellado con 16 o 24 bytes (AES-128 y AES-192), y con una clave vacía lanzaba `IllegalArgumentException`; hoy el núcleo las rechaza todas con «Contraseña incorrecta o datos dañados». Es la AD-16 de la parte 1, documentada en el KDoc de `aead` (`Crypto.kt`). En los dos códigos `VaultCrypto.unlock` rechaza antes una clave que no mide 32, y de ahí sale la de la huella. No se ha tocado.

## Para el director

**D-1. El texto de la tarjeta guardada que no se lee.** El dictamen dice que da «La tarjeta guardada del contacto no se puede leer». Hoy, y en la 2.1.2, `contactCard()` solo da ese texto si no es Base64; si la rechaza `parseCard`, sale el texto de `parseCard` (en «Cea», «El nombre de la tarjeta no es válido»). La ficha del contacto enseña el suyo, «La tarjeta guardada de este contacto ya no se puede leer. Puedes borrarlo y volver a añadirlo.» (`ContactDetailScreen.kt:115`). El test fija lo que hace hoy. Si se quiere el texto del dictamen en los dos casos, es un cambio de comportamiento, y ese test tendría que cambiar con él.

## El control: alteraciones

Cada una se ha hecho en una copia de un archivo de `app/src/main`, fuera del árbol, y se ha ejecutado el test de ese formato contra ella. **54 alteraciones, 54 cazadas.**

| Formato | Alteraciones cazadas |
|---|---|
| Tarjeta (8) | **orden de dos comprobaciones de `parseCard`, dos veces** (largo y tamaño; NFC y caracteres), tope de 4095, sin la prueba de X25519, un carácter prohibido menos, otra etiqueta de firma, sin la comprobación de NFC, otro `info` de la identidad |
| SG1 (8) | orden de etiqueta y secreto, 5 carriles, memoria sin su mínimo por carril, nonce antes que la sal, las dos en una sola petición (los mismos bytes: solo lo caza `pedidos`), límite del montón, solo espacios ASCII, otro `info` de HKDF |
| .sgenc (3) | nombre de 1023, un byte escrito de más, otro texto para un archivo corto |
| Bóveda (7) | orden de sal y coste, datos asociados sin la fecha, etiqueta antes que la clave, 17 niveles, no probar la versión 2, 8 días de huella, clave de otro tamaño |
| Copia y adjuntos (13) | orden de forma y anidamiento, 1 999 archivos, 100 MB y uno, 220 MB leídos, adjunto de 33 MB, archivos que se quedan, dos bóvedas, etiquetas y listas de más, orden del aleatorio y datos asociados del adjunto, marca de una v4, versión de una v1 |
| Mensaje (5) | 7 y 9 intentos, orden de marcas y tamaño, orden de las claves firmadas, tope al abrir |
| Archivo para un contacto (4) | prefijo antes que la semilla, registro 0 más corto, registro vacío, otro contexto de firma |
| Firmas (4) | orden de cabecera y texto, tope al firmar, sin quitar los espacios de delante, orden de cabecera y tamaño del `.sgsig` |
| Contactos guardados (2) | una tarjeta ilegible que estorba, y otro texto para ella |

En la primera pasada sobrevivieron seis:
- tres enseñaron un hueco, y los tests se ampliaron: los topes de carriles y de memoria los repetía el núcleo, así que ahora se miran con otro secreto, y no se medía cuánto se lee de una copia sin fin;
- una la cazaba otro test (`boveda`), no el que se ejecutó;
- dos no cambiaban nada que se pueda ver, y se cambiaron por otras.

Además, con el recurso alterado (la revisión de la bóveda), fallan 4 de los 7 tests de `DatosFijosTest`.

## Ejecución

Sobre `aa04e06a`, sin cambiar nada de los tests para que salieran verdes salvo mis propias expectativas de texto (al escribirlos):

- `:app:testDebugUnitTest --tests 'app.seguridad.nucleo.formatos.*'` y los seis tests vecinos (licencia, nombres de modelos, inventario, datos anteriores, fuente del núcleo y `DialectTest`): 88 tests, 0 fallos. De ellos, 17 nuevos: `CaracterizacionTest` 10 en 16 s y `DatosFijosTest` 7 en 2 s. Bastante menos de los 90 s del criterio.
- La suite entera de `:app`, una vez: 3155 tests, 0 fallos.
- `scripts/check-cabeceras.sh`, bien.

Las alteraciones se ejecutaron con el compilador de Kotlin y JUnit directamente, sin Gradle, y con una `.so` de linux compilada antes de la tarea 2.1. No se han ejecutado `jvm-check`, lint ni la CI.

## Revisión experto-seguridad-cripto

- Los datos asociados, las etiquetas y los `info` se prueban contra valores escritos a mano, no contra las funciones de la app: `aad` y `bovedaAMano`, `mensajeAMano`, `archivoAMano` y `tarjetaAMano` en `CaracterizacionTest.kt`. Un cambio igual al escribir y al leer también se caza.
- Un dato que falla nunca deja contenido que no sea un principio del claro (`principio`), y una copia que no se lee no deja archivos (`leerCopia`).
- Los topes se miran antes de derivar: con una clave en vez de contraseña el error del coste sale igual.
- Semillas, claves y contraseñas son inventadas y públicas. `AleatorioFijo` solo existe en los tests.
- No se mide el tiempo constante ni el borrado de la memoria: no es de esta tarea.

## Revisión Ingeniero Móvil Senior

- Sin Android: los tests corren en la JVM, también en `jvm-check`, que toma los mismos directorios.
- El montón se pasa a mano (`Lado.MONTON`), porque el de `:app` y el de `jvm-check` no son iguales; así el resultado no depende de la máquina.
- El ZIP lleva la hora de 2 en 2 segundos: al comparar los bytes de una copia se repite hasta cinco veces si cambia entre las dos escrituras.
- `Desenlace` solo recoge `Exception`: un `AssertionError` o la falta de memoria no pasan por un error del formato.

## Revisión Doctor Rust PhD

- No se toca `nucleo/`. Los tests usan la `.so` de linux de `cargoHost`, por las mismas funciones públicas que llama la app, así que valen sin cambios cuando cada formato pase a Rust. Si una tarea cambia la firma de una de esas funciones, solo se adapta `LadoHoy.kt`.
- Para la 2.3 y siguientes: `pedidos` fija cuántas peticiones se hacen al aleatorio y en qué orden (por ejemplo, 16 y 12 en SG1, 64 y 7 en el archivo para un contacto). Pedirlo todo junto da los mismos bytes y falla.
- Los 28 caracteres que `Char.isWhitespace` quita de un SG1 en la JVM quedan fijados por comparación. La lista de Android la mide la 2.4 en el emulador.

## Textos para el Abogado Digital (revisión final)

Ninguno: no cambia ningún texto de la app ni de la documentación publicada. Los datos de `resources/formatos` son inventados y los ha escrito el código propio.
