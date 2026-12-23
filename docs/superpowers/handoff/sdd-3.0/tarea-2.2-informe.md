# 3.0, parte 2, tarea 2.2: la foto de los formatos de hoy contra la 2.1.2

22-12-2026. Encargo: plan de la parte 2, «Tarea 2.2», con R16-1 del dictamen del director (`director-parte-2-plan.md`). Solo tests y recursos nuevos: nada en `app/src/main` ni en `nucleo/`.

## Qué hay

En `app/src/test/java/app/seguridad/nucleo/formatos/`:

| Archivo | Qué es |
|---|---|
| `AleatorioFijo.kt` | `SecureRandom` con semilla (SHA-256 de un contador) que apunta cuánto se pide en cada llamada |
| `CasosHostiles.kt` | `Desenlace`, `desenlace`, `variantes` y `Foto`, que pasa cada caso por los dos lados, cuenta los errores vistos y falla si un barrido deja de llegar a uno |
| `Lado.kt`, `LadoHoy.kt`, `LadoDeLa212.kt` | Las operaciones de cada formato, con tipos neutros. El cuerpo de los dos lados es el mismo; solo cambian los `import` |
| `CaracterizacionTest.kt` | 12 tests: uno por formato (los nueve del plan), el de la diferencia encontrada y, de la ronda, `bovedaDatosAsociados` y `bovedaJson` |
| `EfectosDeFlujoTest.kt` (ronda) | 6 tests: qué se ve en los flujos de quien llama |
| `DatosFijosTest.kt` | 8 tests: los datos ya escritos, la bóveda con identidad y contactos, y la lista fija de `resources/formatos` |

`Lado*.kt` no estaban en el plan: evitan escribir cada caso dos veces.

En cada formato, hoy y la 2.1.2 dan el mismo desenlace (valor, o clase y texto del error) con:
- lo bueno, en los tamaños de los bordes, y lo escrito con el mismo aleatorio: los mismos bytes **y** las mismas peticiones, en el mismo orden;
- cada byte cambiado, cada truncado y cada zona a 00 y a FF, y los 256 valores de cada byte de la cabecera que elige algo;
- dos fallos a la vez, con el texto esperado escrito en el test: es lo que fija el orden;
- los topes por los dos lados: coste de Argon2id, nombre sellado de 1024 y 1025 bytes, mensaje de 64 KiB y un byte, 8 intentos al abrir, tarjeta de 4096 y 4097, texto de 1 MiB, copia de 2 000 y 2 001 archivos, 6 MB, 33 MiB, 100 MB y 110 MB leídos, 10 000 y 10 001 elementos o etiquetas de más, y 16 y 17 niveles de JSON;
- lo hostil bien sellado o bien firmado, armado a mano: datos asociados, etiquetas e `info` quedan escritos también en el test.

No se fija, a propósito, lo que el diseño admite que cambie: cuánto se ha escrito del último lote antes de un fallo (sí que sea un principio del contenido y, desde la ronda, que estén los lotes enteros anteriores), las firmas con claves de orden pequeño o mixto (tarea 2.0) y los nombres con caracteres nuevos de Unicode.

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

Esto es la primera entrega. La revisión enseñó que estas 54 cubren el orden, los topes y el azar, pero no el UTF-8, el Base64, los números ni los flujos: ver «Ronda de la revisión».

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

## Ejecución de la primera entrega

Sobre `aa04e06a`, sin cambiar nada de los tests para que salieran verdes salvo mis propias expectativas de texto (al escribirlos):

- `:app:testDebugUnitTest --tests 'app.seguridad.nucleo.formatos.*'` y los seis tests vecinos (licencia, nombres de modelos, inventario, datos anteriores, fuente del núcleo y `DialectTest`): 88 tests, 0 fallos. De ellos, 17 nuevos: `CaracterizacionTest` 10 en 16 s y `DatosFijosTest` 7 en 2 s. Bastante menos de los 90 s del criterio.
- La suite entera de `:app`, una vez: 3155 tests, 0 fallos.
- `scripts/check-cabeceras.sh`, bien.

Las alteraciones se ejecutaron con el compilador de Kotlin y JUnit directamente, sin Gradle, y con una `.so` de linux compilada antes de la tarea 2.1. No se han ejecutado `jvm-check`, lint ni la CI.

## Ronda de la revisión (22-12-2026)

Revisión: `tarea-2.2-revision.md`, M-1 a M-7 y B-1 a B-6. Todo hecho, solo en tests.

| Hallazgo | Qué se fija ahora | Dónde |
|---|---|---|
| M-1 | 26 secuencias de bytes (las ocho de la revisión y otras: sustitutos en pareja, cortadas, de más largo, con marca de orden), al principio, en medio y al final, con cuántos U+FFFD salen, en SG1, el nombre de `.sgenc` y el JSON. En el mensaje y el archivo para un contacto, que se rechazan | `sg1`, `sgenc`, `bovedaJson`, `mensaje`, `archivoParaContacto` |
| M-2 | La sal en cuatro formas (con y sin relleno, con y sin bits de sobra), selladas a mano: abrir, leer, guardar sin cambiar su texto y volver a envolver. Los datos, con los tres restos de tres | `bovedaDatosAsociados` |
| M-3 | Revisión y fecha con 0, negativos, 2^31, 2^32, 2^32 + 5, 2^53 + 1 y los dos extremos de 64 bits, y que cambiar solo el bit 32 no abre | `bovedaDatosAsociados` |
| M-4 | Cambiar la maestra desde una 2 y una 3, digan o no su versión: 16, 32, 16, 12 y 12 bytes al aleatorio | `bovedaDatosAsociados` |
| M-5 | En los seis casos de cifrar y abrir, y en el `.sgsig`: la entrada y la salida fallan en hasta 16 sitios con cuatro excepciones; sale la misma instancia; `flush` y `close`; lo escrito | `EfectosDeFlujoTest` |
| M-6 | La tabla de la revisión y más, en el archivo y en los datos | `bovedaJson` |
| M-7 | La clave que no es un punto, en el archivo (sin nada escrito), en el mensaje y en la firma de texto | `archivoParaContacto`, `mensaje`, `firmaDeTexto` |
| B-1 | «ñ» y «🔐» repetidos en los topes; sustituto suelto y texto largo a la vez | `mensaje`, `firmaDeTexto` |
| B-2 | Como está hoy: `read` abre los datos de una versión 5 bien sellada, y los de otro formato si se sellaron con él | `bovedaDatosAsociados` |
| B-3 | `.sgenc` con el coste fuera de rango, con la contraseña y con otro secreto | `sgenc` |
| B-4 | `Lado` presta los arrays (contraseña, clave, clave de los datos y semilla) y falla si vuelven cambiados, también tras un error | Todos |
| B-5 | Un fallo en el registro 35: tienen que estar escritos los 32 primeros. Se cuentan lotes de 16, el más grande que admite V2 | `losLotesDeAntesEstanEscritos` |
| B-6 | La lista exacta de `resources/formatos` | `cadaArchivoTieneSuTest` |

**M-4: la app no llega hoy a ese camino.** `VaultStore.changeMaster` se niega si hay una subida pendiente (`check(upgrade == null)`, `VaultStore.kt:1742`), y una 2 o una 3 abierta siempre la tiene: `unlockLocked` la abre con `upgraded` (`VaultStore.kt:866`) y solo la quita al guardar la 4 o al bloquear. La huella la rechaza (`BiometricRefusal.UPGRADE`, `Vault.kt:691`) y una copia importada se guarda ya como 4. Es una función pública que lo admite, y por eso se fija.

**Tres valores no son los de la revisión.** Se fija lo que hace la 2.1.2:
- La clave de quien firma que no es un punto da su propio error en el archivo, pero en el mensaje da «La firma del mensaje no es válida», y en el texto, la firma mala de siempre.
- No todo número que pasa de 64 bits se rechaza: `9223372036854775808` y `5e19`, sí; `18446744073709551621` (2^64 + 5) da la vuelta y se lee como 5. Es del lector de JSON, y la app nunca lo escribe.
- `wrappedKey` mide siempre 60 bytes, así que no tiene relleno ni bits de sobra: solo se prueba que un relleno de más se rechaza.

Además, el `EOFException` de `.sgenc` solo se cambia pasada la cabecera: al leer los 35 primeros bytes sale tal cual. Y la versión 5 se abre si sus datos son una lista, porque `read` solo lee la forma nueva con un 4.

**Diferencias nuevas entre hoy y la 2.1.2: ninguna.**

**Alteraciones: 80, y las 80 cazadas.** Son 23 de las que sobrevivían y 57 mías de las mismas familias. La revisión cuenta 24, pero no trae la lista ni el código: las 23 salen de los nombres que da y de sus descripciones, y falta por identificar una. En la primera pasada sobrevivieron dos mías, y los tests se ampliaron: quitar la marca de orden al principio de un SG1, y pasar la fecha por un número de coma flotante (faltaba 2^53 + 1).

| Familia | Alteraciones |
|---|---|
| UTF-8 (8) | leer como Rust, de forma estricta o sin la marca de orden, en SG1, `.sgenc` y el JSON; con reemplazos en el archivo para un contacto |
| Base64 y sal (7) | canónico (todo, o solo los datos), relleno obligatorio, sin bits de sobra, saltarse lo desconocido, sal recodificada o con el relleno completado |
| Enteros (5) | 32 bits, sin signo (revisión y fecha), 53 bits, revisión que falla al pasarse |
| Cambiar la maestra (3) | sin subir a la 4, la clave antes que la etiqueta, la misma revisión |
| Formato y versión (3) | formato fijo en la etiqueta o en el campo, exigir una versión conocida |
| JSON (20) | comillas, ceros, exponente, `4.0`, `+`, repetidos, 2^64 + 5, `null`, control crudo, sustituto suelto, booleano, enumerado, marca de orden y coma final |
| Flujos (20) | sin `flush`, de más o al fallar; cerrar la entrada o la salida; el fin inesperado sin cambiar, cambiado al cifrar, en la cabecera o en el archivo para un contacto; el disco envuelto; la excepción copiada; leer antes de escribir la cabecera; escribir todo al final |
| Clave que no es un punto (2), topes y su orden (6) y coste de `.sgenc` (1) | las de M-7, B-1 y B-3 |
| Arrays de quien llama (5) | borrar la contraseña, la clave, la maestra o la clave de los datos |

**Ejecución:** los 26 tests de `formatos.*` en verde en 18 s (`CaracterizacionTest` 12 en 15 s, `EfectosDeFlujoTest` 6 en 1 s y `DatosFijosTest` 8 en 2 s). Salen de la suite entera de `:app` (3171 tests, 0 fallos) que lanzó otro agente en este mismo árbol, con mis tests ya en su versión final y con el código de la 2.3 todavía sin confirmar; yo no la he repetido. Las alteraciones, con el compilador de Kotlin y JUnit, sin Gradle, sobre las clases de antes de la 2.1. `scripts/check-cabeceras.sh`, bien. No he ejecutado `jvm-check`, lint ni la CI.

**Límite:** cómo decodifica Java un UTF-8 roto se fija en la JVM. En el móvil lo decide Android, y por eso Rust tiene que devolver bytes: así no cambia lo que hace cada móvil. No lo he medido en un Android.

**Para el director, D-2.** La diferencia admitida 2 habla de un registro **dañado** de un `.sgenc`. Los tests toleran lo mismo, los registros buenos del mismo lote sin escribir, también cuando la entrada falla o está cortada, al cifrar, y en los archivos para un contacto. Con lotes no puede ser de otra forma, pero conviene que la diferencia lo diga.

El plan tiene la tabla «Lo que cada tarea tiene que respetar» en su §2.

## Revisión experto-seguridad-cripto

- Los datos asociados, las etiquetas y los `info` se prueban contra valores escritos a mano, no contra las funciones de la app: `aad` y `bovedaAMano`, `mensajeAMano`, `archivoAMano` y `tarjetaAMano` en `CaracterizacionTest.kt`. Un cambio igual al escribir y al leer también se caza.
- Un dato que falla nunca deja contenido que no sea un principio del claro (`principio`), y una copia que no se lee no deja archivos (`leerCopia`).
- Los topes se miran antes de derivar: con una clave en vez de contraseña el error del coste sale igual.
- Semillas, claves y contraseñas son inventadas y públicas. `AleatorioFijo` solo existe en los tests.
- Ronda: la AAD se arma a mano con el texto de la sal, los números de 64 bits, la versión y el formato que se quieran (`bovedaDatosAsociados`). Un archivo con el remitente mal puesto no deja nada escrito.
- No se mide el tiempo constante ni el borrado de la memoria: no es de esta tarea.

## Revisión Ingeniero Móvil Senior

- Sin Android: los tests corren en la JVM, también en `jvm-check`, que toma los mismos directorios.
- El montón se pasa a mano (`Lado.MONTON`), porque el de `:app` y el de `jvm-check` no son iguales; así el resultado no depende de la máquina.
- El ZIP lleva la hora de 2 en 2 segundos: al comparar los bytes de una copia se repite hasta cinco veces si cambia entre las dos escrituras.
- Ronda: la cancelación y el disco lleno llegan por los flujos, y se exige que salga la misma instancia, sin `flush` ni `close` (`EfectosDeFlujoTest`).
- `Desenlace` solo recoge `Exception`: un `AssertionError` o la falta de memoria no pasan por un error del formato.

## Revisión Doctor Rust PhD

- No se toca `nucleo/`. Los tests usan la `.so` de linux de `cargoHost`, por las mismas funciones públicas que llama la app, así que valen sin cambios cuando cada formato pase a Rust. Si una tarea cambia la firma de una de esas funciones, solo se adapta `LadoHoy.kt`.
- Para la 2.3 y siguientes: `pedidos` fija cuántas peticiones se hacen al aleatorio y en qué orden (por ejemplo, 16 y 12 en SG1, 64 y 7 en el archivo para un contacto). Pedirlo todo junto da los mismos bytes y falla.
- Ronda: `from_utf8_lossy`, el Base64 `STANDARD`, `i32` y `serde_json` cambiarían el resultado; las alteraciones los imitan en Kotlin, no son una medida de esos crates. El puente no puede borrar el array de quien llama ni envolver la excepción del flujo.
- Los 28 caracteres que `Char.isWhitespace` quita de un SG1 en la JVM quedan fijados por comparación. La lista de Android la mide la 2.4 en el emulador.

## Textos para el Abogado Digital (revisión final)

Ninguno: no cambia ningún texto de la app ni de la documentación publicada. Los datos de `resources/formatos` son inventados y los ha escrito el código propio.
