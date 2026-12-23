# 3.0, parte 2, tarea 2.10: la tarjeta en el núcleo

23-12-2026. Rama local `local/parte-2-pk`. Código: `6ad08c0f`. No cambia el formato de la tarjeta ni ningún texto. `CaracterizacionTest`, `EfectosDeFlujoTest` y `DatosFijosTest` no se han tocado. Ningún choque con un Ruling.

## Qué hay

- **`pk/tarjeta.rs`:** escribe y lee la tarjeta, con los errores en el orden de la 2.1.2.
- **`pk/hpke.rs`, `ClaveDestinatario::leer` (R17-1):** la única función que lee la clave X-Wing de otra persona. Sondea X25519 con una privada cualquiera y `was_contributory()`, y después el crate comprueba ML-KEM. Lo que devuelve lo usará la 2.11 para cifrar; hasta entonces su campo lleva un `expect(dead_code)`.
- **`Card.kt`:** `cardBytes` y `parseCard` llaman al núcleo, con la firma de hoy. Se quedan los textos de los errores, la forma para un chat o un QR y la lista de caracteres prohibidos de los nombres que se enseñan.

## Pruebas

| Criterio | Resultado |
|---|---|
| Lo que se escribe, igual byte a byte que la 2.1.2; los nombres malos, con el mismo error | pasa |
| La lista prohibida en los 1 114 112 puntos: Rust, Kotlin y la 2.1.2 | pasa |
| Once tarjetas bien firmadas, cada una con su fallo y los de detrás | pasa |
| Los 7 puntos de orden pequeño de X25519, con el bit alto a 0 y a 1 | pasa: se rechazan los 14 |
| Los 277 casos «clave» de `xwing-entradas-malas.txt`: las dos columnas recalculadas, y dentro de una tarjeta el mismo resultado y el mismo error que la 2.1.2 | pasa |
| `tarjetaGuardadaQueDejaDeLeerse` (R16-1) | pasa |
| `CardTest`, `ContactsTest`, `ContactsViewTest` y `ReceivedTest` | pasa |

- **`tarjetaGuardadaQueDejaDeLeerse`:** una tarjeta fabricada con una clave de orden mixto, que la 2.1.2 lee. Hoy ese contacto da «La firma de la tarjeta no es válida» y la pantalla dice el texto de siempre. Los demás contactos y la nota se leen, y tras guardar la bóveda y abrirla otra vez la entrada conserva los mismos bytes. El texto de la pantalla se comprueba en la fuente, no en un móvil.
- **El rojo:** `laListaProhibida`, sin el método nativo. Los otros cinco pasaban ya: comparan con lo que hacía Kotlin, y la regla estricta de la firma está desde la 2.8.
- **Mutaciones:** sobre `tarjeta.rs`, `hpke.rs` y `jni/pk.rs`, 7 con los tests de Rust y 8 con los de la JVM. Dos sobrevivieron, y ahora caen las dos:
  - `!=` por `<` en el largo de la tarjeta: hay un caso con un byte de más dentro de lo firmado;
  - otro código de error para ML-KEM fuera de rango: `claves_de_destinatario` y `clavesDeDestinatario` miran también el error.

## La suite entera de la 2.9 y la 2.10

- **`:app`:** `testDebugUnitTest`, 3 225 tests, 0 fallos; `assembleDebug`, `lintDebug`, las cuatro comprobaciones y `minifyReleaseWithR8`, bien.
- **`jvm-check`:** 3 089 tests, 0 fallos.
- **Entre las dos** solo cambió un test, `clavesDeDestinatario` (y su gemelo en Rust), para que mire también el error. En `:app` corrió la forma anterior; en `jvm-check`, la del commit.
- **Rust:** `fmt`, y `clippy` y `cargo test` sin *features*, con cada una y con todas (142, 142, 167 y 170 tests de la biblioteca). Los 19 de `pk`, también en aarch64 y armv7 con qemu y con `serial` en x86_64.
- **Miri:** `pk::archivo_firmado` (3 tests) y `pk::identidad` (2), sin avisos. `pk::texto_firmado` y `pk::tarjeta` se cortaron a los 25 minutos sin acabar. `jni::tests` lo paré a medias. Ni `texto_firmado` ni `tarjeta` tienen `unsafe`.
- **Las tres `.so`** compilan con las opciones de la CI y pasan `comprobar-so.sh`. `check-cabeceras.sh`, bien.
- **Java 17:** solo `FirmasDiferencialTest`, sin Gradle, 12 tests bien.

No ejecutado: la CI, un móvil o un emulador, `pruebaAbort`, y la suite entera de Rust con *software* o qemu.

## Desvíos y límites con nombre

- `escribir` recibe un `Nombre` ya comprobado y no unos bytes: así el nombre se mira antes que la identidad, como en la 2.1.2.
- El nombre de una tarjeta pasa por el NFC de Unicode 18.0 (R16-10, R25). La tarjeta de quien use una marca que su móvil no conocía puede dejar de leerse.
- La lista prohibida está dos veces, en Rust y en Kotlin. El test las compara enteras.
- Los bytes que salen al cifrar para las claves que valen son de la 2.11.

## Revisión experto-seguridad-cripto

La firma se comprueba antes que el nombre y la clave (`pk/tarjeta.rs`, `leer`). Una clave X25519 de orden pequeño se para al leer la tarjeta y no después, al cifrar. La privada de la sonda es una constante pública. No hay un segundo camino para leer una clave de destinatario: `soloUnArchivoNombraHpke` lo exige. Sin primitivas ni crates nuevos.

## Revisión Ingeniero Móvil Senior

MASVS-CODE: el tope de 4096 bytes se mira en Rust antes de copiar la tarjeta. Leer una tarjeta sigue en `Dispatchers.Default`.

## Revisión Doctor Rust PhD

`leer` no copia la tarjeta, solo el mensaje que se comprueba, con `reservar`. `Nombre` va en la pila. Dos entradas nuevas en `jni/pk.rs`, con su `SAFETY`; los registros de las firmas van en una función aparte para no pasar el límite de líneas de `clippy`. Ningún otro `unsafe`.

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo. El texto de `ContactDetailScreen.kt` para una tarjeta que ya no se lee sigue igual y es cierto en los dos casos (firma fabricada y nombre con marcas nuevas).
