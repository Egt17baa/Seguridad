# 3.0, parte 2, tarea 2.4: `SG1:` en el núcleo, y la ronda de la revisión de la 2.3

22-12-2026. Encargo: plan de la parte 2, «Tarea 2.4», con R16 y R17, y la revisión de la 2.3 (`tarea-2.3-revision.md`). No cambia ningún formato ni ningún mensaje. `CaracterizacionTest`, `EfectosDeFlujoTest` y `DatosFijosTest` no se han tocado.

| Commit | Qué |
|---|---|
| `f693fced` | Miri por `--lib manejador` (CI y su test) y los tres carriles en `CryptoInventarioTest` |
| `b2b233b6` | La 2.4, con M-3 y B-1 |
| `45200f3d` | M-1, M-2, lo que quedaba de M-4, B-2 a B-4, `derivar_contrasena` y el plan |

## La 2.4

- **Rust:** `formato/texto.rs` (cifrar, decodificar y abrir), `formato/base64.rs` (dos lecturas: la del JDK y la canónica) y dos entradas, `textoCifrar` y `textoAbrir`. Se cifra y se descifra en el mismo búfer, y las reservas se hacen con `reservar`.
- **Kotlin:** `encryptText` y `decryptText` llaman al carril. `inspectText` sigue en Kotlin.
- **Código 11:** no dice si es un texto o un archivo. Kotlin lo lee del byte 3 de la cabecera, solo cuando falla. Un test por cada texto.
- **M-3:** `Contexto.Formato(coste, texto)`: el coste es obligatorio y `KDF_NO_CABE` dice siempre `kdfOutOfMemoryText(coste)`. Probado con 65 536 KiB, 65 537 KiB y sin coste.
- **B-1:** `copiar_contrasena` convierte el quedarse sin memoria en `KDF_NO_CABE`. La usan las entradas de los carriles. La que ya deriva (`argon2id`) daba y da el mismo texto por `Contexto.Derivacion` (`Nucleo.kt:185`).
- **Espacios:** 28 unidades fijas en Rust, comparadas con Kotlin en las 65 536. La misma comprobación, por SHA-256, está en la variante `pruebaAbort` (`ComprobarArt.kt`) para Android.

## La ronda

- **M-1:** `Nucleo.conManejador(crear, soltar, usar)`. `cadaManejadorSeSuelta` ya no busca un `finally`: lee cada uso del ayudante y rechaza todo lo demás. Las ocho formas de la tabla están como casos. La octava (`flujoAbrir`, sin «Nuevo») la caza `elPuenteRegistraLasCuatroClases`: un método que da `Long` tiene que llamarse como un manejador y tener su `…Soltar`.
- **M-2:** `…Cerrar` ya no suelta nada, ni en ese test ni en `SOLO_SUELTAN`.
- **M-4:** `problemasDeAead` lista también las llamadas a los carriles. Hay una guarda nueva, `NO_DERIVA`, que no admite un método con contraseña.
- **B-2:** `newHeader` llama a `checkSane()` cuando el secreto es una contraseña. Probado con 257 pasadas y con 257 carriles.
- **B-3:** se compara la función de Rust que hay detrás del puntero con la firma registrada, en los carriles y en `mod.rs`.
- **B-4:** las dos pruebas. Cada una falla con su mutación: `notify_one`, y liberar el sitio antes de borrar.
- **`derivar_contrasena`:** en `prim/kdf.rs`, extraída de `derivar`, que ahora la llama.
- **Plan:** `Formato` con coste y `conManejador` en la 2.3; I-1 e I-4 en la 2.5; `derivar_contrasena` e I-4 en la 2.6; I-3 en la 2.8; `firmaArchivoSoltar` e I-2 en la 2.9; `contactoSoltar`, I-1, I-2 e I-4 en la 2.12.

## Interfaces para el carril B

```rust
// prim/kdf.rs: comprueba el coste, codifica y deriva. Errores en el orden de hoy; sin memoria, KdfNoCabe
derivar_contrasena(unidades: &[u16], uso: Uso, sal: &[u8; 16], coste: &Coste, monton_kib: u64) -> Result<Zeroizing<[u8; 32]>, Codigo>
// jni/mod.rs, con `super::`
copiar_contrasena(env, &JCharArray) -> Result<Secreto<Vec<u16>>, Codigo>
copiar_bytes_con_sitio(env, &JByteArray, sitio) -> Result<Zeroizing<Vec<u8>>, Codigo>
// prim/aead.rs: en el mismo búfer
sellar_en_sitio(alg, &clave, &nonce, aad, &mut Vec<u8>) / abrir_en_sitio(…)
Alg::etiquetas() -> usize
```

```kotlin
Nucleo.Contexto.Formato(coste: () -> KdfParams?, texto: (Codigo) -> String?)
Nucleo.conManejador(crear: () -> Long, soltar: (Long) -> Unit, usar: (Long) -> T): T
```

- El Base64 de la bóveda es el normal, no el de URL. `base64::leer` sirve con otro alfabeto, pero hoy lo lleva fijo.
- Cada llamada a `NucleoBoveda` se apunta en las dos listas de `CryptoInventarioTest`. `bovedaAbrirDatos` y `bovedaSellarDatos`, con `Guarda.NO_DERIVA`.
- Un `CharArray` cuenta como contraseña salvo que se llame `token` o `texto`.
- Una entrada nueva registra su puntero como `nombre as *mut c_void`, y su función empieza por `EnvUnowned` y `JClass`. Otra forma hace fallar el test.

## Pruebas

Sobre `45200f3d`, salvo donde se dice:

- **`:app`:** `testDebugUnitTest`, 3 186 tests, 0 fallos; `assembleDebug`, `lintDebug`, las cuatro comprobaciones y `minifyReleaseWithR8`, bien.
- **`jvm-check`:** 3 051 tests, 0 fallos.
- **`pruebaAbort`:** compila y `InformeDeCierreTest` pasa, sobre el código de `b2b233b6`; no se ha repetido tras la ronda.
- **Rust:** `fmt` y `clippy -D warnings`, limpios; con pedantic, solo los avisos de los tres crates que aún no se usan (2.1). `cargo test --locked`: 110 tests de la biblioteca (113 con `prueba-abort`, 135 con `prueba-campo`), más los de integración, 0 fallos con cada *feature*.
- **Miri:** 16 de `manejador`, 4 de `formato::base64` y `texto_errores_en_orden`.
- **Tres ABI en *release*:** `comprobar-so.sh` da las tres por buenas. Tamaños: 708 056 (arm64), 517 392 (armv7) y 894 936 bytes (x86_64). Después de compilarlas solo cambió un comentario de Rust.
- **Rojo antes que verde, en la ronda:** `cadaManejadorSeSuelta`, `elPuenteRegistraLasCuatroClases`, `losCarrilesDelPuenteSeVen` y `unCosteQueNoCabeEnLaCabeceraNoLlegaAElla` fallaron antes del arreglo. Las dos de B-4 pasan con el código de hoy y fallan con su mutación. `elManejadorSeSueltaPaseLoQuePase` y los casos de `NO_DERIVA` se escribieron junto a su código.

## Desvíos

- El plan pedía juntar los espacios de Android con la P. Los he puesto en `ComprobarArt.kt` sin tocar `scripts/emulador/`.
- `conManejador` devuelve con `return try … finally`, no con el cuerpo literal del revisor. Hace lo mismo.
- He añadido `contactoSoltar` al plan de la 2.12: sin él, M-2 deja a los contactos sin forma de soltar.
- `newHeader` lanza ahora el error del coste antes de sacar la sal y el *nonce*, y antes de esperar a `KdfLock`. El mensaje es el mismo.

## Límites

- La comprobación de los espacios en Android **no se ha ejecutado** en ningún emulador: queda para la CI.
- Los tests unitarios de `base64.rs` y `texto.rs` se escribieron a la vez que el código, no antes. Lo compensan los diferenciales de Kotlin, que sí se vieron en rojo, y 13 mutaciones: 11 cazadas en Rust. Una de las vivas (reservar 2 bytes de menos) tiene ya su comprobación. La otra (`ArgumentoInvalido` por `Interno` en `Copia::leer`) no la ven los tests de Rust; la cubre `TextoDiferencialTest.argumentosQueNoValen`, contra el que no la he ejecutado.
- `cadaManejadorSeSuelta` lee el código, no lo ejecuta: no ve que alguien guarde el número fuera de `usar`, ni una llamada dentro de una plantilla de cadena.
- Con `Secret.RawKey` el coste no se comprueba, como hasta ahora: no se usa ni se escribe.
- En la rama `else` de `if (x is Secret.Password)`, el test se fía de esa condición.

## Corrección (23-12-2026): Android quita un carácter más

La CI #198 dio rojo en `emulador`: «ART falla con la guarda: espacios». La lista del núcleo es la de la JVM, y en Android `Character.isWhitespace` y `isSpaceChar` están escritos de otra manera.

- **Leído en AOSP:** Android quita también **U+180E** (separador de vocales mongol), y nada más. Las dos funciones son iguales, letra por letra, en Android 13, 14, 15 y 16. **Falta la medida en Android:** desde ahora `ComprobarArt` escribe qué caracteres cambian, así que la próxima CI lo dice. Seguirá en rojo hasta que se decida.
- **Qué supone,** con uno de esos caracteres dentro. La columna de la 2.1.2 sale de su código con la respuesta de Android puesta a mano, en la JVM:

| Dónde está el U+180E | 2.1.2 en Android | 3.0 de hoy |
|---|---|---|
| En cualquier sitio de un `SG1:` | Lo abre | Lo rechaza |
| Dentro o detrás de una firma, o en los extremos del bloque | Válida | La rechaza |
| Al principio o al final de un texto que **firma la 3.0** | **«La firma no es válida»** | Válida |
| Al principio o al final de un texto que firma la 2.1.2 | Válida | Válida |
| En medio de un texto firmado | Válida | Válida |

- **Los mensajes, las tarjetas, las claves en hex y los nombres de archivo no cambian:** ahí los espacios los sigue quitando Kotlin.
- **Propuesta al director (aplicada después, R35-1):** añadir U+180E a `es_espacio`. Con ese cambio, probado en una copia, los once casos dan lo mismo que la 2.1.2 en Android. No abre nada que la 2.1.2 no abra, y ese carácter no se ve.
- **Efecto en los tests:** fallan dos, y solo por ese carácter. `TextoDiferencialTest.espaciosDeKotlin` pasaría a esperar los de la JVM más U+180E. `CaracterizacionTest.sg1` compara las 65 536 unidades con el oráculo en la JVM y **no se toca sin su permiso**: hace falta esa excepción, con nombre.

### Decidido y aplicado (R35-1)

- U+180E está en `es_espacio` (`nucleo/src/formato/texto.rs`). La lista, de 29, queda fijada en `texto_espacios_de_android`.
- La excepción de la JVM es una constante con un solo valor (`EspaciosDeAndroid.kt`). La usan `CaracterizacionTest.sg1` y `TextoDiferencialTest.espaciosDeKotlin`, y falla sola si cambia uno de los dos lados.
- Los once casos de la tabla son tests: `elEspacioQueSoloQuitaAndroid`, en `TextoDiferencialTest` y en `FirmasDiferencialTest`. El oráculo no se ha tocado.
- **Medido en Android 16 (CI #200, emulador x86_64, sobre `35f63e44`, antes del arreglo):** «solo Android: U+180E; solo el núcleo: ninguno», en las 65 536 unidades. Se cumple la condición de R35-1.
- **Medido otra vez con la lista corregida (CI #201):** ninguna diferencia.
- **Sin medir en Android 13.** `ComprobarArt` nombra los caracteres que difieran, para verlo cuando corra en la API 33 (R34-4).

## Inventario de las funciones de la plataforma (R35-2, 23-12-2026)

Qué funciones de Java o de Android usaba la 2.1.2 en lo que hoy hace el núcleo, y cómo se sabe que en Android dan lo mismo. Sale de leer `Crypto.kt`, `FileCrypto.kt`, `pk/` y `Vault.kt` del oráculo.

| Función | Dónde la usaba la 2.1.2 | Comprobación en Android |
|---|---|---|
| `Char.isWhitespace`, `trim()` | Los espacios de un `SG1:` y de un texto firmado | `ComprobarArt`, las 65 536 unidades (`espaciosDistintos`) |
| `Base64.getUrlDecoder`, `getUrlEncoder` | `SG1:`, mensajes y firmas | `ComprobarArt` (`plataformaDistinta`): 100 000 textos inventados y lo que da la JVM |
| Lector de UTF-8 estricto (`CharsetDecoder`) | Tarjeta, mensaje, texto firmado y nombre de un archivo para un contacto | `plataformaDistinta`: todos los pares de bytes, y tres y cuatro bytes en torno a cada límite |
| Escritor de UTF-8 estricto (`CharsetEncoder`) | Lo mismo, al cifrar o firmar | `plataformaDistinta`: las 65 536 unidades y parejas enteras y rotas |
| `Normalizer` (NFC) | El nombre de la tarjeta y el texto firmado | **Sin comprobación aquí.** Android cambia de tablas con la versión, así que no hay «un Android»: es R16-10 y R25, con su lista cerrada en `FirmasDiferencialTest.nfcComoLaJvm` |
| Contraseña a UTF-8 | Todas las derivaciones | No hace falta: la 2.1.2 lo hacía a mano (`utf8Of`), sin la plataforma |
| `String.codePoints` | Los caracteres prohibidos de un nombre | No hace falta: solo junta parejas de sustitutos. La lista es fija y propia |
| `Int` y `Long` a texto, `padStart` | La huella y los datos asociados de la bóveda | No hace falta: `toString` de un entero no depende del idioma ni de la versión |
| `ByteBuffer` | Las cabeceras y los contadores | No hace falta: siempre el byte alto primero, por su contrato |
| `lastIndexOf`, `replace`, `substring` | El bloque firmado | No hace falta: comparan unidades, sin tablas |
| Cifrados, KDF, resúmenes y firmas | Todo | Fuera de la regla: son primitivas y tienen sus vectores |

Sigue en Kotlin, y por eso no puede cambiar: buscar el `SG1:` dentro de un texto, los espacios de mensajes, tarjetas y claves en hexadecimal, los nombres de archivo, el JSON y el Base64 de la bóveda. También el UTF-8 **no** estricto (`toByteArray` y `toString(UTF_8)`), que cambia lo que no vale en vez de rechazarlo: el texto de un `SG1:` (`Crypto.kt:443` y `:489`), el nombre de un `.sgenc` (`FileCrypto.kt:95` y `:167`) y los datos asociados de la bóveda (`Vault.kt:225`) (R1-4).

**Medido en Android 16 (CI #201, emulador x86_64):** bien las tres comprobaciones de `plataformaDistinta` y la de los espacios con la lista ya corregida. `fa0-10.sh` solo sigue si sale `ART_BIEN`, y `comprobarArt` solo lo da si las dos van bien. Las respuestas de la JVM están fijadas en `InformeDeCierreTest.laPlataformaDeLaJvm`. **Sin medir en Android 13**, después de la parte 2 (R34-4).

## Revisión experto-seguridad-cripto

- Sin primitivas nuevas ni cambios de formato. Los datos asociados son los bytes recibidos (`nucleo/src/formato/texto.rs:96`).
- El orden de los errores es el de antes, y una contraseña mala y unos datos dañados dan el mismo código (`nucleo/src/formato/texto.rs:87`).
- Topes antes de derivar (`nucleo/src/prim/kdf.rs:139`), y el coste, antes de escribirse en un byte (`app/src/main/java/app/seguridad/crypto/Crypto.kt:444`).
- Los secretos de quien llama no se cambian; el texto claro que vuelve se borra (`app/src/main/java/app/seguridad/crypto/Crypto.kt:509`). El `String` final no se puede borrar, como antes.
- `KdfLock` lo sigue tomando quien llama (`app/src/test/java/app/seguridad/nucleo/CryptoInventarioTest.kt`).

## Revisión Ingeniero Móvil Senior

- `conManejador` es `inline`: admite `return` y funciones `suspend` dentro, y suelta también entonces (`app/src/main/java/app/seguridad/nucleo/Nucleo.kt:216`; `NucleoCargaTest.elManejadorSeSueltaPaseLoQuePase`).
- La falta de memoria de una derivación es un aviso y no un cierre de la app (`app/src/main/java/app/seguridad/nucleo/Nucleo.kt:184`).
- Para el texto de un fallo se decodifican 16 caracteres, no el token entero (`app/src/main/java/app/seguridad/crypto/Crypto.kt:536`).

## Revisión Doctor Rust PhD

- `unsafe` nuevo: solo los dos registros, con su `SAFETY` (`nucleo/src/jni/formatos.rs:124` y `:133`); B-3 los compara con las funciones.
- Ninguna entrada se salta `entrada` (`nucleo/src/jni/formatos.rs:60` y `:100`).
- Una sola reserva por búfer, sin que `Vec` vuelva a pedir memoria (`nucleo/src/formato/base64.rs:90`).
- Queda un `expect(dead_code)` en `leer_canonico` (carril C) y otro en `mod manejador` (hasta la 2.5).

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo. Los mensajes son los de la 2.1.2.
