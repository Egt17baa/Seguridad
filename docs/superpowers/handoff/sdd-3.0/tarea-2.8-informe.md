# 3.0, parte 2, tarea 2.8: la identidad y las firmas en el núcleo

23-12-2026. Rama local `local/parte-2-pk`, desde `24ee7a11`. Encargo: plan de la parte 2, «Tarea 2.8», con R16 y R17 (`director-2.0-spike.md`). No cambia ningún formato ni ningún texto. `CaracterizacionTest`, `EfectosDeFlujoTest` y `DatosFijosTest` no se han tocado. Ningún choque con un Ruling.

## Qué hay

- **Rust:** `pk/identidad.rs` (las claves de la semilla, firmar y la huella), `pk/firma.rs` (la única verificación) y `pk/hpke.rs` (el único que nombra el crate `hpke`, siempre `XWingRejectNonContrib`). `jni/pk.rs` da cinco entradas: `identidadNueva`, `identidadFirmar`, `identidadSoltar`, `firmaVerificar` y `huella`.
- **La regla de la clave (DD-1, R17-4):** 32 bytes, canónica, no `is_weak()`, y `verify_strict`. La misma para Ed25519ph, que todavía no está en el puente (lo pone la 2.9).
- **Kotlin:** `Identity.sign`, `verify` y `fingerprint` llaman al núcleo. `Identity` guarda un número y `close()` lo suelta.
- **I-3:** si el cierre cae entre la comprobación de Kotlin y la llamada, `ARGUMENTO_INVALIDO` pasa a `IllegalStateException("La identidad está cerrada")`. Lo prueba `cerrarAMitad`, con 300 rondas y dos hilos firmando.
- **I-2:** `ContactAddScreen` calculaba la huella en la composición, en el hilo principal. Ahora la calcula con la lectura de la tarjeta, en `Dispatchers.Default`. `ScreenSourcesTest` lo exige en todas las pantallas. Se ve lo mismo.

## Lo que sigue con Bouncy Castle

`fileSigner`, `fileVerifier`, `kemKeyPair` y `hpkeSuite` siguen, porque los usan `Signatures.kt` (hasta la 2.9), `Card.kt` (2.10), `Message.kt` (2.11) y `FileMessage.kt` (2.12). Consecuencias, hasta esas tareas:

- Cada `Identity` tiene también las claves en objetos de Bouncy Castle, que no se pueden borrar. La frase del plan «viven solo en Rust» no es verdad todavía.
- La firma de un archivo (Ed25519ph) se comprueba con la regla de la 2.1.2, no con la DD-1.
- `IdentityTest` sigue probando esas funciones de la app. Los demás tests de `crypto/pk` que hacían algo a mano con ellas usan ya las del oráculo.

## Pruebas

| Criterio | Resultado |
|---|---|
| RFC 8032: TEST 1, 2, 3, 1024 y SHA(abc), en Rust y en Kotlin | pasa |
| Ed25519ph: RFC 8032 y los dos contextos de Clavero, en Rust | pasa |
| X25519, RFC 7748: los dos vectores, 1 y 1 000 iteraciones y Diffie-Hellman, en Rust | pasa |
| 500 semillas contra la v2.1.2: claves, firma y huella, en las dos direcciones | pasa |
| La tarjeta guardada de la 1.2.0 | pasa |
| 868 casos frontera: ninguno de más; 209 rechazados de más, todos con A o R de orden pequeño o mixto | pasa |
| Un bit cambiado en la firma (512) y en la clave (256), igual que la v2.1.2 | pasa |
| `cerrarAMitad`, `cadaIdentidadSeCierra`, `soloUnArchivoNombraHpke`, `soloUnArchivoVerificaFirmas` | pasa |

- **El rojo:** con los cuerpos vacíos fallaron 6 de los 7 tests de Rust (X25519 solo prueba el crate) y 4 de los de Kotlin contra el puente. `FirmasDiferencialTest` recalcula las dos columnas de `ed25519-frontera.txt`: la `bc` entera, y la `rust` de Ed25519 puro por el puente. La `rust` de Ed25519ph se recalcula en `cargo test`.
- **Mutaciones en Kotlin:** sin la traducción de I-3 falla `cerrarAMitad`; sin soltar en `close()` fallan `cerrarAMitad` y `cadaManejadorSeSuelta`.
- **Mutaciones en Rust:** `verify` en lugar de `verify_strict`, en los dos modos; sin el tope de 255 del contexto; el `info` de Ed25519 para X-Wing; sin la comprobación de clave canónica; sin `is_weak()`. Fallan las seis. Las dos últimas no las veía ningún test, porque `verify_strict` ya rechaza las claves de orden pequeño y nadie puede fabricar una firma con una no canónica; las prueba ahora un test directo de la clave.

Ejecutado sobre el código de `206c8880`:

- **`:app`:** `testDebugUnitTest`, 3 210 tests, 0 fallos; `assembleDebug`, `lintDebug`, las cuatro comprobaciones y `minifyReleaseWithR8`, bien.
- **`jvm-check`:** 3 074 tests, 0 fallos.
- **Rust:** `fmt`, `clippy` y `cargo test` con cada *feature* (131 tests de la biblioteca sin ninguna). Solo los tests de `pk`: en *release* con `serial` en x86_64 (antes de añadir el de la clave), y en aarch64 y armv7 con qemu.
- **Miri:** `--lib pk::identidad`, 2 tests, 95 s.
- **Las tres `.so`** compilan y pasan `comprobar-so.sh`. `check-cabeceras.sh`, bien.

No ejecutado: la CI, un móvil o un emulador, `pruebaAbort`, y la suite entera de Rust con *software* o qemu. No he medido cuánto tarda abrir una identidad: hoy deriva las claves dos veces, en Rust y en Bouncy Castle, hasta la 2.12 (la medida es de la 2.14).

## Para quien siga

- **Las identidades en los tests:** caben 64 abiertas en todo el proceso y los tests lo comparten. `IdentidadesDePrueba` es una regla de JUnit que las cierra al acabar cada test: `ids.de(semilla)`, y `ids.oraculoDe(identidad)` da la de la v2.1.2.
- **`jni/mod.rs`:** se ha sacado `anadir_bytes` de `copiar_bytes_con_sitio`, sin cambiar lo que hace. Sirve para copiar varios arrays en una sola reserva.
- **`firmar_ph` y `verificar_ph`** existen y están probadas, con `expect(dead_code)`: la 2.9 tiene que quitarlo.
- **De la revisión de la 2.3:** I-3, hecho aquí. M-2 e I-1 y `firmaArchivoSoltar` son de los manejadores de archivo: siguen para la 2.9 y la 2.12, donde el plan ya los tiene.
- **CI:** la pasada con *software* lleva `curve25519_dalek_backend="serial"` (el código de los móviles) y Miri pasa también por `pk::identidad` (unos 95 s aquí). `WorkflowHardeningTest` fija las dos cosas.

## Límites con nombre

- Los 80 casos no canónicos que no son de orden pequeño solo prueban que nadie los acepta.
- `soltarla_borra_las_claves` mira el sitio de la identidad, no la pila (R-23, parte 3).
- Los tests de fuente leen texto: `cadaIdentidadSeCierra` exige `.use` detrás de cada `openIdentity()`.
- Con 64 identidades abiertas a la vez, la siguiente es un `OutOfMemoryError`. La app abre una por operación y la cierra.

## Revisión experto-seguridad-cripto

- Las primitivas son de los crates aprobados; no hay ningún crate nuevo ni criptografía propia. HKDF sin sal y los dos `info`, los de siempre (`nucleo/src/pk/identidad.rs`, `desde_semilla`).
- Nunca `derive_keypair` de HPKE ni `XWing` a secas: `NucleoFuenteTest.soloUnArchivoNombraHpke`.
- La etiqueta va delante con su byte 0 y los contextos de Ed25519ph sin él. Una firma de un modo no vale en el otro (`nucleo/src/pk/tests.rs`).
- El núcleo no cambia ni borra el array de la semilla, que es de quien llama; su copia es `Zeroizing`.
- Lo que cambia frente a la 2.1.2 está en la DD-1: se rechaza de más solo lo que nadie puede hacer con Clavero.

## Revisión Ingeniero Móvil Senior

- Nada nativo en el hilo principal: repasados todos los usos de `openIdentity`, `verify` y `fingerprint`; el único que fallaba era `ContactAddScreen`.
- La llamada nativa es la última del constructor de `Identity`: si algo falla antes, no queda ninguna abierta.
- `close()` se puede llamar dos veces y desde otro hilo; espera a la firma en curso (`manejador.rs`).

## Revisión Doctor Rust PhD

- `clippy` sin avisos con todas las features, `fmt`, y Miri sobre `pk::identidad`. En producción, el único `unsafe` nuevo son los cinco registros de `jni/pk.rs`, y `NucleoFuenteTest` compara cada puntero con su firma. En los tests, uno que lee la memoria soltada.
- **El `unsafe` de `curve25519-dalek` 5.1.0:** fuera de `src/backend/vector/` hay uno solo, `src/constants.rs:85`, un cambio de tipo de referencia entre dos tipos `repr(transparent)`; es correcto y la app no usa esa tabla (es de Ristretto). El código vectorial es solo para x86_64: AVX2, que se elige al ejecutar con `cpufeatures` (`src/backend.rs`), y AVX-512, que no se compila sin pedir esas instrucciones al compilador, y Clavero no las pide. Los móviles ARM usan `serial`, sin `unsafe`. No he revisado línea a línea el vectorial: solo corre en un emulador o un dispositivo x86_64, y ahí lo cubren los tests diferenciales.
- `ed25519-dalek` 3.0.0 prohíbe el `unsafe` (`src/lib.rs:246`); en `x25519-dalek`, `x-wing`, `hpke` y `ml-kem` no aparece.

## Textos para el Abogado Digital (revisión final)

Ninguno. No cambia ningún texto visible.
