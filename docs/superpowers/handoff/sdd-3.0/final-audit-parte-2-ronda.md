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

- Con el montón lleno la app recibe un error y no una caída (`app/src/main/java/app/seguridad/nucleo/Nucleo.kt:203`), en la JVM. En ART, sin medir.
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

**Queda, para decidir.** Con las mismas marcas, otros dos avisos tampoco salen (visto con los cuatro nombres), y no los he tocado porque el encargo era solo este:
- el de una tarjeta con **mi nombre** y otras claves (`NameIsMine`), si lo escribí con las marcas en otro orden;
- el de un contacto **que sí se lee**, si su título se cambió a mano y es lo único que coincide.

Se arreglan con la misma comparación en los pasos 4 y 5 de `checkIncomingCard`.
