# 3.0, parte 2, tarea 2.6: el sobre de la bóveda en el núcleo

22-12-2026. Encargo: plan de la parte 2, «Tarea 2.6», y la tabla de la §2. No cambia el formato, ningún mensaje ni nada que vea el usuario. `CaracterizacionTest`, `EfectosDeFlujoTest` y `DatosFijosTest` no se han tocado, y `VaultStore.kt` tampoco.

## Qué hay

- **Rust:** `nucleo/src/formato/sobre.rs` (los datos asociados, abrir y envolver la clave, abrir y sellar los datos) y cuatro entradas en `nucleo/src/jni/boveda.rs`. Los datos se abren y se sellan en un solo búfer.
- **Kotlin:** `vault/Vault.kt` ya no deriva ni cifra: llama a `NucleoBoveda`. La KEK no sale de Rust. El Base64, el JSON, el aleatorio y qué versiones se admiten siguen en Kotlin.
- **Quien llama a `Vault.kt` no cambia:** `VaultStore` (crear, desbloquear, huella, guardar, cambiar la maestra e importar), `BackupCheck` («Comprobar una copia») y `AppContainer`.
- **Tests:** `SobreDiferencialTest` (10 casos, contra el Kotlin de la 2.1.2) y 12 en Rust.

## Resultados

| Qué | Resultado |
|---|---|
| `:app`, suite entera, `assembleDebug`, `lintDebug`, los cuatro `check*` y `minifyReleaseWithR8` | Bien: 3 196 tests, 0 fallos, en la segunda ejecución (ver abajo) |
| `jvm-check` | 3 061 tests, 0 fallos |
| `cargo fmt`, `clippy -D warnings` | Limpios |
| `cargo test --locked` | 122 de la biblioteca (125 con `prueba-abort`, 147 con `prueba-campo`) y los de integración, 0 fallos con cada *feature* |
| Miri (`--lib sobre`) | 7 de `formato::sobre`, bien. Los 5 que derivan se saltan, como en `prim::kdf`: un Argon2id entero es demasiado lento en Miri. La CI solo pasa por Miri `la_kek_se_borra` (con su filtro `borra`); no he tocado su lista |
| `comprobar-so.sh`, tres ABI en *release* | Las tres, bien, sobre las que compila Gradle: 727 888 (arm64), 532 056 (armv7) y 920 624 bytes (x86_64) |
| Pico de memoria nativa con 24 MiB de datos | 24,1 MiB en la segunda vuelta (25,8 como mucho, en la primera), al abrir y al sellar. Con `aead`, 48,1 a 48,6. Medido aparte, en la JVM de Linux, con `MALLOC_MMAP_THRESHOLD_` fijo; no queda como test |

**Primera ejecución de `:app`:** 3 196 tests, 1 fallo, `RedTeam20Recheck2Test.resistsALongTagOrTitleCostsTheListLinearly`. Mide tiempos de `SearchIndex`, que esta tarea no toca, y salió 4,07 veces con un tope de 4. La suite entera, repetida sin cambiar nada, pasó sin fallos. Otros agentes compilaban a la vez en la máquina.

**Mutaciones** (en Rust, solo contra los tests de Rust): 17; 14 cazadas a la primera. «Sin mirar el sitio» se cazó tras corregir `sellar_sin_sitio`, que no probaba un hueco de 1 a 27 bytes. Quedan dos vivas, y ninguna cambia un resultado: probar la 2 antes que la 3 (solo una de las dos puede autenticar) y mirar 12 bytes en vez de 28 (lo rechaza igual el AEAD).

## Desvíos del plan

1. **El formato cruza el puente** como un parámetro más en las cuatro entradas. Las firmas del plan no lo traían, pero la §2 y `bovedaDatosAsociados` piden que la AAD lleve el del archivo.
2. **El *nonce* de la clave se pide antes de derivar,** porque Rust deriva y sella en la misma llamada. El orden y los bytes son los de antes. Si la derivación falla, se han gastado 12 bytes aleatorios de más, y no se ve.
3. **`keyAad` y `dataAad` pasan a los tests** (`SobreAMano.kt`): los usan los que sellan un archivo a mano. En la app ya no hacen falta.
4. **`EXISTING_DERIVE` conserva el nombre,** aunque ahora envuelve y recibe el uso: así `VaultStore.kt` no cambia.
5. **La sonda «a line repeated» de `CryptoInventarioTest`** usa la línea nueva de sellar, porque la que copiaba ya no existe. En `cadaLlamadaAAeadDaUnNonceDe12Bytes`, `Vault.kt` ya no comprueba el largo mínimo (lo hace Rust) y sí que hay dos *nonces*, el de la clave y el de los datos.

Ninguno choca con un Ruling.

## Orden de TDD

- **Rust:** con los cuerpos de relleno fallaron 10 de los 12 tests. Los otros dos (`la_kek_se_borra` y `sellar_sin_sitio`) pasaban ya con el relleno; no los vi en rojo antes del código. `sellar_sin_sitio` falla ahora con su mutación; `la_kek_se_borra` no tiene ninguna.
- **Puente:** escribí las cuatro entradas antes de ver el rojo de Kotlin. Para verlo vacié su registro: fallaron 8 de los 10 casos, 7 con `UnsatisfiedLinkError` y `sinMemoria` por el recuento de reservas. `mismosBytes` y `laRevisionDaLaVuelta` pasaban con el Kotlin anterior, como tienen que hacer: comparan con el oráculo.

## Lo que no está probado

- Nada en Android: ni emulador ni móvil, ni arm64 ni armv7 en ejecución. El pico de memoria tampoco se ha medido ahí.
- Los que derivan, en Miri. Tampoco las entradas de JNI, que Miri no ejecuta.
- Con una bóveda grande, el tope de 25 MiB no lo vigila ningún test. Lo que está fijado es que los datos se reservan una vez (`un_solo_bufer` y `sinMemoria`).

## Ronda de la revisión (23-12-2026)

La revisión (`tarea-2.6-revision.md`) aprobó la tarea sin arreglos en el código. Lo de arriba se queda como estaba; esto es lo que cambia. Las líneas citadas abajo son de `ca8e4dda`.

- **B-1:** `abrir`, `sellar`, `abrir_datos` y `sellar_datos` piden la clave como `&Zeroizing<[u8; 32]>`. Sacar la KEK de su tipo, al abrir o al envolver, ya no compila (probado en los dos sitios). El comentario de `la_kek_se_borra` dice lo que prueba.
- **B-2:** `sealData` es `internal` y `SealDataTest` prueba los tres casos: bien, clave de 31 bytes y aleatorio que falla. `authenticated` y `resolve` borran con `conSecreto`, en `openVersion`; eso no lo vigila ningún test.
- **B-3, el tope:** `NucleoNativo.probarBorrados` da los bytes borrados en el hilo. Solo se registra con `test-rng`, así que no está en la `.so` del APK. `SobreDiferencialTest.unaSolaCopia` exige menos de 1,5 veces los datos con 1 MiB.
- **B-3, Miri:** `--lib formato::sobre` en la CI, en `WorkflowHardeningTest` y en el README. `un_solo_bufer` usa ahí 1 024 bytes en vez de 4 096: con menos, una copia de más no pasaría de su tope de 1 KiB. De 128 s a 95 s. Los más lentos son ahora `datos_con_su_version` (37 s) y `datos_cada_campo_cuenta` (31 s).
- **B-4:** el test de `SearchIndex` mide CPU del hilo, con 128 y 512 KiB alternados, el mínimo de 7 y tope 8. La memoria sigue con 256 y 512 KiB y su tope de 2,5.
- **I-1:** en los pendientes de la parte 3 del plan general, «Abrir sin memoria».

**Vistos en rojo, con el código cambiado a propósito:** `sealData` sin borrar (`SealDataTest`), una copia de más en la entrada de JNI (`unaSolaCopia`, 2 097 437 bytes con 1 MiB) y un coste cuadrático en `SearchIndex.build` (×19, con tope 8).

**Resultados:** `:app`, 3 198 tests, 0 fallos, con `assembleDebug`, `lintDebug`, los cuatro `check*` y `minifyReleaseWithR8`; `jvm-check`, 3 063, 0 fallos; `fmt`, `clippy` y `cargo test` con cada *feature*, bien; `comprobar-so.sh`, bien en las tres ABI, y `probarBorrados` no está en ninguna.

## Revisión experto-seguridad-cripto

- Sin primitivas ni dependencias nuevas: AES-256-GCM y Argon2id del núcleo (`nucleo/src/formato/sobre.rs:114`, `:132`, `:148`, `:166`).
- La AAD lleva el texto original de la sal y el formato del archivo, y los números con signo (`nucleo/src/formato/sobre.rs:62`; `app/src/main/java/app/seguridad/vault/Vault.kt:223`).
- Sin versión se prueban la 3 y la 2, nunca la 4 (`nucleo/src/formato/sobre.rs:108`; el caso, en `:410`).
- Una maestra mala, un archivo tocado y una clave de otro largo dan el mismo código (`nucleo/src/formato/sobre.rs:150`; `nucleo/src/jni/boveda.rs:63`).
- El orden de `unlock` es el de antes: versión, coste, Base64 de la sal, su largo, derivar y abrir. Un `wrappedKey` que no es Base64 se rechaza después de derivar, como antes (`app/src/main/java/app/seguridad/vault/Vault.kt:433`).
- *Nonces* de `SecureRandom`, uno por sellado (`app/src/main/java/app/seguridad/vault/Vault.kt:256`, `:409`).
- `KdfLock` lo sigue tomando quien llama (`app/src/test/java/app/seguridad/nucleo/CryptoInventarioTest.kt:313`).

## Revisión Ingeniero Móvil Senior

- Quedarse sin memoria no se confunde con «otra clave»: `authenticated` no dice que no, así que la huella no se borra por eso (`SobreDiferencialTest.kt:254`).
- El claro que se sella se borra siempre, también si falla (`app/src/main/java/app/seguridad/vault/Vault.kt:255`). El que se abre lo borra quien lo pide, como antes.
- El Keystore, la biometría, el manifiesto y los permisos no se tocan.
- Los arrays de quien llama no cambian, tampoco con un error (`SobreDiferencialTest.kt:226`).

## Revisión Doctor Rust PhD

- `unsafe` nuevo: los cuatro registros, con su `SAFETY` (`nucleo/src/jni/boveda.rs:193`, `:202`, `:211`, `:220`), y uno en el test `la_kek_se_borra` (`nucleo/src/formato/sobre.rs:487`).
- Las cuatro entradas pasan por `entrada`, que para los pánicos (`nucleo/src/jni/boveda.rs:88`, `:120`, `:153`, `:179`).
- Las reservas que dependen de la entrada pueden fallar sin cerrar la app, y los tamaños se suman con `checked_*` (`nucleo/src/formato/sobre.rs:67`).
- Una etiqueta que no autentica deja el búfer como estaba, y por eso la segunda versión se prueba sin otra copia (`nucleo/src/formato/sobre.rs:113`; el caso, en `:410`).
- El carril B no deja ningún `expect(dead_code)` (I-4). Los dos que quedan son de otros carriles (`nucleo/src/lib.rs:47`, `nucleo/src/formato/base64.rs:73`).

## Textos para el Abogado Digital (revisión final)

Ninguno. Los mensajes son los de la 2.1.2.
