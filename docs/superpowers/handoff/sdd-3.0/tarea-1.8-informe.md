# Clavero 3.0, parte 1, tarea 1.8: `crypto/` llama a Rust (informe del implementador)

Fecha: 19-12-2026. Rama `ccr-ad702c64-hbv0n0`, desde `1008233` (con `7345db1`, «la parada tras la 1.8», del controlador). Tres commits, en local, sin subir (los sube el controlador):

1. `3664d06` «3.0, parte 1: la autoprueba de respuestas conocidas del núcleo (R-C)».
2. `a7ab050` «3.0, parte 1: crypto/ cifra, deriva y resume con el núcleo de Rust» (pasos 1 a 7 del plan, con AD-07, AD-16 y AD-20).
3. El commit de este informe, «3.0, parte 1: la CI prueba el núcleo en release, con los backends por software y en ARM (R-C)».

Leído: `CLAUDE.md`; `experto-seguridad-cripto/SKILL.md` y sus referencias de cifrado, derivación y Android; `seguridad-criptografia-movil`, `desarrollo-movil-senior`, `doctor-rust`, `seguridad-cripto-rust`, `rust-movil` y `unsafe-ffi`; el plan de la parte 1 («Restricciones de esta parte», «Foco de la revisión» y la tarea 1.8); `auditoria-director-3.0-hasta-1.5.md` (R-C, R-F, AD-07, AD-16, AD-20 y el punto 2 de sus «Textos para el Abogado»); `director-1.7-y-plan.md` (fila 5); `progress.md` (los Rulings de las tareas 1.2 a 1.7 ter, la guarda de derivación de la 1.5 y la decisión del dueño sobre los cifrados, que es la 1.8 bis y **no** se ha hecho aquí); `tarea-1.7-informe.md` y `tarea-1.7ter-informe.md`.

Ningún formato cambia: el oráculo (`app/src/test/java/app/seguridad/oraculo/`) no se ha tocado, ni ningún archivo de `app/src/test/resources`.

## 1. Commit 1: la autoprueba (R-C)

| Qué | Cómo | Evidencia |
|---|---|---|
| Un vector fijo por primitiva | 19 casos: la codificación de la contraseña, SHA-1, SHA-256, SHA-512, SHA3-256, BLAKE2b-512 y BLAKE3 (vectores oficiales), HMAC-SHA256 y HMAC-SHA512 (RFC 4231, caso 2), HKDF-SHA256 (RFC 5869, caso 1), AES-256-GCM (NIST CAVP), ChaCha20-Poly1305 (RFC 8439 §2.8.2), Twofish, Serpent y Camellia en GCM y la cascada (los KAT del oráculo de `CryptoTest`, generados en `d0702a3` y comprobados por separado), Argon2id (RFC 9106 §5.3), scrypt (RFC 7914 §12) y PBKDF2-HMAC-SHA256 (RFC 7914 §11). Cada AEAD se prueba en las dos direcciones y con la etiqueta cambiada | `nucleo/src/prim/autoprueba.rs:35` (`CASOS`), `:203-305` (la tabla), `:312` (`autoprueba`) |
| Una vez tras cargar, fuera del hilo principal | `Nucleo.cargar()` carga la `.so` y llama a la autoprueba; `SeguridadApp` la llama con `runBlocking(Dispatchers.Default)` (el hilo principal espera; ver Ruling propuesto RP-1) | `app/src/main/java/app/seguridad/nucleo/Nucleo.kt:42-45`, `SeguridadApp.kt:62` |
| Si falla, nada se crea ni se toca | `decidirCarga` da `false` con `NucleoException` (la autoprueba da `INTERNO`, o `SIN_MEMORIA`), `LinkageError` o `SecurityException`; `SeguridadApp` vuelve sin crear el contenedor (ni bóveda, ni copias, ni ajustes) y `MainActivity` enseña su pantalla de fallo (`NUCLEO_NO_CARGA`) | `Nucleo.kt:54-66`, `SeguridadApp.kt:63-68` |
| Entrada JNI | `autoprueba` «()V», registrada con `RegisterNatives`; solo con `test-rng`, `probarAutoprueba` (I)I y `probarRomperAutoprueba` (I)V para forzar el fallo de un caso | `nucleo/src/jni.rs` (`autoprueba_entrada` y su registro), `NucleoNativo.kt:118-126` |
| Tests de Rust | `pasa_con_las_primitivas_de_verdad`, `cada_caso_cuenta` (romper cualquier caso da `INTERNO`), `un_caso_por_primitiva`, `el_hex_no_entra_en_panico` | `autoprueba.rs:353`, `:359`, `:375`, `:407` |
| Tests de la app | `pasaConElNucleoDeVerdad`, `cadaCasoCuenta` (los 19, con la `.so` de verdad), `laCargaExigeLaAutoprueba`, `siFallaNadaPasaPorElNucleo` (otra JVM: con un caso roto, `cargar()` da `false` dos veces y toda llamada al núcleo da `INTERNO`), `correAlCargarYFueraDelHiloPrincipal` (test de fuente de `SeguridadApp`) | `app/src/test/java/app/seguridad/nucleo/AutopruebaTest.kt:27`, `:35`, `:45`, `:61`, `:94` |

El HMAC deja de ser código muerto (se quita su `expect(dead_code)`, `nucleo/src/prim/resumen.rs`): lo usa la autoprueba.

**TDD.** Con los tests escritos y sin el registro JNI: `AutopruebaTest` 5 tests, **3 fallos** (`UnsatisfiedLinkError` en las tres que llaman al núcleo). Después, 5 de 5; el paquete `nucleo` de la app, 56 tests, 0 fallos.

**Coste.** 20 autopruebas en 14 ms con la `.so` de depuración (menos de 1 ms cada una): Argon2id, scrypt y PBKDF2 van con los parámetros mínimos de sus RFC.

## 2. Commit 2: `crypto/` con el núcleo (pasos 1 a 7)

| Función | Antes | Ahora | Evidencia |
|---|---|---|---|
| `argon2id` | Bouncy Castle | Los `require` y `checkSane()` de siempre, después `Nucleo.argon2id(…, appHeapKiB(), …)` | `app/src/main/java/app/seguridad/crypto/Crypto.kt:228-234` |
| `argon2idRaw` | Bouncy Castle | `Nucleo.argon2idCrudo` | `Crypto.kt:237-238` |
| `cascadeKey` | HKDF de Bouncy Castle | `Nucleo.hkdfSha256(key, null, "…-cascade-<capa>")`. Sin llamantes en `main` (la cascada va entera en Rust), se queda como enunciado de la fórmula (RP-7) | `Crypto.kt:245-246` |
| `aead` | `runAead`, `blockGcm` y `chaChaPoly` (BC y `javax.crypto`) | `Nucleo.aead(alg.id, encrypt, key, nonce, aad, input)`; `dialect` ya no se usa (RP-8) | `Crypto.kt:265-273` |
| `rawKeyHkdf` | HKDF de BC | `Nucleo.hkdfSha256(key, salt, "…-raw-key")` | `Crypto.kt:326-327` |
| `sha1HexChars` | `MessageDigest` | `Nucleo.sha1HexContrasena`, pasado a `CharArray` y con los bytes ASCII borrados en `finally` | `app/src/main/java/app/seguridad/crypto/Hashes.kt:36-40` |
| `blockGcm`, `runAead` | En `Crypto.kt` | `private` en `imports/ImportKdf.kt`, con Bouncy Castle, hasta la parte 5 | `app/src/main/java/app/seguridad/imports/ImportKdf.kt:242`, `:267` |
| `utf8Replacing`, `outOfMemoryAsFailure` | En `Crypto.kt` | Borrados de `main`: el primero sin llamantes; el segundo, a los tests (RP-9) | `app/src/test/java/app/seguridad/crypto/OutOfMemoryForTests.kt` |

`passwordUtf8` y `utf8Of` se quedan: los llama `imports/ImportKdf.kt` (`Crypto.kt:135`, `:189`). `crypto/Crypto.kt` y `crypto/Hashes.kt` ya no importan nada de `org.bouncycastle` ni de `javax.crypto` (`cryptoNoImportaBouncyCastle`).

**Cada secreto que va a Rust lo sigue borrando quien lo era antes.** Las firmas no cambian y los llamantes borran sus arrays como antes; el puente copia la clave a `Zeroizing` (`nucleo/src/jni.rs:111-115`, `:195`) y los cifrados borran la suya al soltarse (test nuevo, abajo).

### Tests del paso 1 y su TDD

| Test | Qué fija | Evidencia |
|---|---|---|
| `laBovedaQueEscribeRustLaAbreElOraculo` y `laQueEscribeElOraculoLaAbreRust` | Bóvedas v4 con dos adjuntos, en las dos direcciones | `app/src/test/java/app/seguridad/nucleo/CryptoDiferencialTest.kt:135`, `:152` |
| `sgEncYSg1EnLasDosDirecciones` | `SG1:` y `.sgenc` con cada `Aead`, con contraseña y con clave en bruto | `:171` |
| `igualByteAByteConSecureRandomDeSemillaFija` | Con un `SecureRandom` de semilla fija (`Semilla`, `:81`), Rust y el oráculo dan los mismos bytes | `:200` |
| `elFlujoDeFileMessageComoElOraculo` | El flujo de `crypto/pk/FileMessage.kt:336, 347` frente al oráculo | `:229` |
| `sha1HexCharsComoElOraculo` | `sha1HexChars` igual que el del oráculo | `:262` |
| `cryptoNoImportaBouncyCastle` | Test de fuente | `:276` |
| `aead is the core's, and builds nothing of its own` | `aead` solo llama a `Nucleo.aead` | `app/src/test/java/app/seguridad/crypto/CryptoTest.kt:473` |
| `los_cifrados_borran_su_clave_al_soltarse` | `AesGcm<Aes256|Twofish|Serpent|Camellia256, U12>`, `ChaCha20Poly1305` y `Zeroizing<[u8; 32]>` son `ZeroizeOnDrop` (comprobado al compilar) | `nucleo/src/prim/aead.rs:669` |

**TDD.** Con los tests escritos y `crypto/` sin cambiar: 15 tests, **5 fallos**. Tres eran los esperados (`cryptoNoImportaBouncyCastle`, «crypto/Crypto.kt imports org.bouncycastle…»; `unNonceDeOtroTamanoEsCryptoFailure`, Bouncy Castle aceptaba nonces de otro tamaño en GCM; `cadaLlamadaAAeadDaUnNonceDe12Bytes`, con las tres llamadas de `Crypto.kt` a `runAead`); los otros dos eran fallos de los propios tests (el oráculo lanza su propia `CryptoFailure`, y el inventario de `KdfLock` contaba sus propias definiciones), arreglados antes de seguir. Después del cambio, los paquetes `nucleo`, `crypto` e `imports`: 707 tests, 0 fallos.

### CRY-A03: cada test de Bouncy Castle y su sustituto

- CRY-A03 `bouncy castle KeyParameter keeps its own copy of the key and getKey returns that same array` → se queda, movido a `app/src/test/java/app/seguridad/imports/ImportGcmTest.kt:28` (los importadores siguen con Bouncy Castle hasta la parte 5).
- CRY-A03 `GCMBlockCipher keeps the same array as the KeyParameter as its last key` → movido a `ImportGcmTest.kt:39`; y `the imports' GCM wipes its key copy and its buffer` (`:53`, test de fuente del `blockGcm` privado: `kp.key.fill(0)` en `ImportKdf.kt:282` y el `alloc` de `Secrets`).
- CRY-A03 `GCM over Twofish, Serpent and Camellia wipes the KeyParameter it built` → `prim::aead::tests::los_cifrados_borran_su_clave_al_soltarse` (`aead.rs:669`), con `copiar_fijo` a `Zeroizing` (`jni.rs:195`) y la clave de cada capa en `Zeroizing` (`aead.rs:174`).
- CRY-A03 `GCM over Twofish, Serpent and Camellia wipes the KeyParameter it built also when the tag fails` → `los_cifrados_borran_su_clave_al_soltarse` + `prim::aead::tests::etiqueta_mala_no_da_texto` (`aead.rs:482`).
- CRY-A03 `ChaCha20-Poly1305 wipes the KeyParameter it built` → `los_cifrados_borran_su_clave_al_soltarse`.
- CRY-A03 `ChaCha20-Poly1305 keeps its own copy of the key and overwrites all three` → `los_cifrados_borran_su_clave_al_soltarse` para la clave y el estado de ChaCha20. **Corregido en la ronda (M-2, 22-12-2026):** este informe decía que la clave de un solo uso de Poly1305 también se borraba con `ChaCha20Poly1305`, que es `ZeroizeOnDrop`, y era falso: `chacha20poly1305` 0.11.0 no activa la *feature* `zeroize` de `poly1305`, y su estado se quedaba en la pila. Desde la ronda, la *feature* activada en `nucleo/Cargo.toml` borra el estado que ocupa el objeto al soltarse (`poly1305_borra_el_estado_que_suelta`), pero **no todas las copias**: las que `chacha20poly1305` deja en la pila al pasarlo por valor siguen ahí. Es el límite con nombre R-23 (RR-1 del repaso).
- CRY-A03 `a bad tag leaves no plaintext in the buffer` → `prim::aead::tests::etiqueta_mala_no_da_texto` (`aead.rs:482`) + `prim::aead::tests::tras_un_fallo_no_queda_texto_en_claro` (`aead.rs:628`).
- CRY-A03 `aead reaches the Bouncy Castle paths only through runAead` → `CryptoTest.aead is the core's, and builds nothing of its own` (`CryptoTest.kt:473`) + `CryptoDiferencialTest.cryptoNoImportaBouncyCastle` (`:276`).
- CRY-A03 `PasswordBytesTest` (`utf8Replacing` frente a `String.toByteArray`) → `PasswordBytesTest.theReplacingEncoderIsStringToByteArrayForEveryCharacter` ya compara `sha1HexChars` con el SHA-1 de `String.toByteArray(UTF_8)` (`PasswordBytesTest.kt:223`); en Rust, `prim::contrasena::tests::reemplazando_pone_interrogacion` (`nucleo/src/prim/contrasena.rs:222`) y `prim::resumen::tests::sha1_hex_de_la_contrasena` (`resumen.rs:354`), y `ContrasenaDiferencialTest`.

El controlador puede copiar estas líneas al registro (`progress.md`).

### Paso 4: inventario de hilos

**En el hilo principal (preguntas para el director; no se han cambiado):**

- **P-1.** `VaultStore.kt:916` `VaultCrypto.authenticated(v, key)`: abre con AES-GCM todo el bloque de datos de la bóveda tras la huella. Se llega por `unlockWithKey` (`VaultStore.kt:878-893`: el `mutex` y `NonCancellable`, sin cambiar de *dispatcher*) desde `launchUnlockWithKey` (`VaultStore.kt:135`), lanzado en `VaultScreen.kt:455` sobre `rememberCoroutineScope()` (`VaultScreen.kt:440`, `Dispatchers.Main`). Antes de la 1.8 ya era `javax.crypto` en el hilo principal: la 1.8 no lo empeora, pero ahora es una llamada JNI. ¿Se pasa a `withContext(compute)` en otra tarea?
- **P-2.** `SecurityToolsScreen.kt:1023-1026`: `viewModelScope.launch { pwned.times(pw) }` → `PwnedPasswords.kt:30` `sha1HexChars(password)`, que corre antes de su `withContext(IO)`, en `Dispatchers.Main.immediate`. Un SHA-1 de una contraseña: microsegundos. ¿Se deja así o se mueve el `sha1HexChars` dentro del `withContext`?

**Fuera del hilo principal:**

| Llamante | Primitiva | Hilo | Evidencia |
|---|---|---|---|
| `VaultStore.derive` (todas las derivaciones de la bóveda: crear, abrir, cambiar la maestra, importar copia) | `argon2id` | `KdfLock.derive(compute = Dispatchers.Default)` | `VaultStore.kt:186`, `:526` |
| `VaultStore`: leer y escribir la bóveda, copias | `aead` (`Vault.kt:264`, `:277`) | `withContext(compute)` | `VaultStore.kt:601`, `:931`, `:933`, `:940`, `:995`, `:1117`, `:1119` |
| Adjuntos | `aead` (`Attachments.kt:135`, `:165`) | `withContext(io)` | `VaultStore.kt:1610`, `:1641` |
| «Comprobar una copia» | `argon2id`, `aead` | `KdfLock.derive(compute)` y `compute` | `BackupCheck.kt:104`, `:111` |
| «Cifrar texto» | `argon2id` (`Crypto.kt:316`), `aead` (`:452`, `:494`) | `KdfLock.derive(Dispatchers.Default)` | `SecurityToolsScreen.kt:286` |
| «Cifrar archivo» | `argon2id`, `aead` (`FileCrypto.kt:84`, `:95`, `:133`, `:143`) | `withContext(IO)` + `KdfLock.deriveBlocking` | `SecurityToolsScreen.kt:655`, `:688`; `FileCrypto.kt:38` |
| Claves públicas: texto y archivo | `aead` (`FileMessage.kt:336`, `:347`) | `Dispatchers.Default` | `PkActionsScreen.kt:305`, `:309`, `:863`, `:865`; `PkActions.kt:570` |
| «Salud», «Comprobar filtraciones» | `sha1HexChars` | `appScope` en `Dispatchers.IO` | `HealthScreen.kt:197`, `AppContainer.kt:119` |
| «Importar de otra app» (copias de Clavero) | `argon2id`, `aead` | `KdfLock.derive(Dispatchers.Default, read)` | `ImportScreen.kt:318` |
| «Repartir un secreto» | (PBKDF2 de SLIP-0039, bajo el cerrojo) | `KdfLock.derive(work)` | `SecretShareRuns.kt:82` |

### AD-07: inventario de `KdfLock`

`CryptoInventarioTest.todaDerivacionPasaPorKdfLock` (`app/src/test/java/app/seguridad/nucleo/CryptoInventarioTest.kt:145`) recorre todo `app/src/main/java` con una expresión que caza cada llamada a `argon2id`, `argon2idRaw`, `deriveKey`, `EXISTING_DERIVE`/`derive`, `encryptStream`/`decryptStream`, `readImport` con contraseña y las derivaciones de SLIP-0039, y exige que cada una esté en su lista, con su guarda: `VaultStore` dentro de `derive { }` (`KdfLock.derive(compute)`), `BackupCheck` con `KdfLock.derive(compute) { key = unlock(incoming, master) }`, `SecurityToolsScreen` con `KdfLock.derive` y los flujos de archivo con `deriveBlocking` dentro de `FileCrypto`, `ImportScreen` con `readImport(bytes, pw)` dentro de `KdfLock.derive(Dispatchers.Default, read)` y `SecretShareRuns` con `KdfLock.derive(work)`. Una llamada nueva fuera de la lista hace fallar el test. Quedan fuera, por nombre, los archivos que solo definen (`Crypto.kt`, `FileCrypto.kt`, `Vault.kt`, `KdfLock.kt`, `Nucleo.kt`, `NucleoNativo.kt`). Resultado: **toda derivación de la app pasa antes por el cerrojo de Kotlin**; la guarda de derivación del núcleo (tarea 1.5) queda como segunda línea.

### AD-16: inventario de los *nonce*

Todos los llamantes de `aead` dan 12 bytes:

| Llamante | De dónde sale el *nonce* | Evidencia |
|---|---|---|
| `Crypto.kt:452`, `:494` (`SG1:` y `.sgenc` de texto) | `header.nonce`: `randomBytes(Header.nonceSize(kind))` al cifrar y `Header.parse` al leer, con `nonceSize` = `NONCE_BYTES` (12) salvo en los archivos, donde la cabecera solo lleva el prefijo de 7 y `FileCrypto` hace los 12 | `Crypto.kt:366`, `:382-383`, `:437` |
| `FileCrypto.kt:84`, `:95`, `:133`, `:143` | `streamNonce` = `ByteBuffer.allocate(NONCE_BYTES)`: prefijo de 7 + contador + último | `FileCrypto.kt:27-28` |
| `FileMessage.kt:336`, `:347` | `streamNonce(streamPrefix, …)`, prefijo comprobado | `FileMessage.kt:143` |
| `Attachments.kt:135`, `:165` | `randomBytes(NONCE_BYTES, random)` al cifrar; `sealed.copyOfRange(0, NONCE_BYTES)` al abrir, tras comprobar el tamaño | `Attachments.kt:134`, `:161` |
| `Vault.kt:264`, `:277` | igual | `Vault.kt:262`, `:276` |

Fijado por `CryptoInventarioTest.cadaLlamadaAAeadDaUnNonceDe12Bytes` (`:61`): el mapa exacto de llamadas por archivo (Crypto 2, FileCrypto 4, FileMessage 2, Attachments 2, Vault 2) y el patrón de origen de cada *nonce*; una llamada nueva lo hace fallar. Y `unNonceDeOtroTamanoEsCryptoFailure` (`:92`): con 0, 8, 11, 13, 16 y 24 bytes, cada `Aead` da `CryptoFailure` en las dos direcciones (Bouncy Castle aceptaba otros tamaños en GCM; el núcleo, solo 12).

### AD-20: los datos reales anteriores por la ruta de Rust

`app/src/test/java/app/seguridad/nucleo/DatosAnterioresPorRustTest.kt`, con el núcleo cargado:

- `laExportacionDeLa102` (`:51`): el `.sgenc` y el `SG1:` de la 1.0.2;
- `laBovedaDeLa11ConSuAdjunto` (`:64`): la bóveda y la copia de la 1.1, y su adjunto («hola»);
- `laBovedaDeLa143` (`:90`): la bóveda v3 de la 1.4.3, y su paso a v4 (`afterMasterUnlock`);
- `loDeCriptoPanelSigueSinAbrirse` (`:111`): `CP1:`, `.cpenc` y `criptopanel-vault` siguen con el error genérico;
- `cadaArchivoRealTieneSusTests` (`:129`): el inventario de `app/src/test/resources` con sus lectores; un archivo nuevo sin entrada hace fallar el test.

No hay ninguna bóveda v4 real en `app/src/test/resources`: la v4 se prueba con la que escribe el oráculo (`laQueEscribeElOraculoLaAbreRust`). Como antes de la 1.8, los tests de siempre de esos archivos (`BackupV3Test`, `VaultFormatTest` y los demás) pasan ahora por Rust, sin cambiar.

### Paso 6: la velocidad de la suite

| Medida | `testDebugUnitTest` (la orden de la suite) | `StreamingMemoryTest` | `jvm-check` |
|---|---|---|---|
| Referencia anterior (1.7 bis y 1.7 ter, con BC) | 6 min 29 s a 9 min 36 s | — | 3 min 23 s a 3 min 33 s (parte 0: 151 s) |
| 1.8, perfil *dev* sin optimizar | **20 min 3 s** (1 204 s), 3 030 tests, 0 fallos | 366 s | — |
| 1.8, `[profile.dev.package."*"] opt-level = 3` | 13 min 4 s (785 s), 3 031 tests, 0 fallos | 222 s | — |
| 1.8, y además el propio crate a `opt-level = 3` (lo que queda) | **4 min 47 s** (288 s), 3 031 tests, 0 fallos | 6 s | **3 min 56 s** (237 s), 2 897 tests, 0 fallos |

Con la suite entera por Rust, la orden pasó del doble de lo que tardaba: la regla del 25 % se cumple y se añade `[profile.dev.package."*"] opt-level = 3`, como dice el plan (desvío de I-1). Con solo las dependencias optimizadas, `StreamingMemoryTest` seguía en 222 s, porque lo lento es el bucle de bloques del propio crate (la cascada y el GCM por capas, `prim::aead`), que es `clavero_nucleo`; con el propio crate a `opt-level = 3`, `StreamingMemoryTest` baja a unos 6 s. Ver RP-4. Las *features*, `debug-assertions` y `overflow-checks` no cambian (`nucleo/Cargo.toml:63-79`). No hay una medida de la parte 0 para `testDebugUnitTest` con la misma orden (solo de `jvm-check`), así que la comparación es con las tareas 1.7 bis y 1.7 ter.

## 3. Commit 3: la CI de R-C

Un paso nuevo del trabajo `nucleo`, después de «Tests»: «Tests in release, with software backends and on aarch64 and armv7 (R-C)» (`.github/workflows/build-apk.yml:378-397`).

- `cargo test --locked --release`: el núcleo como lo compila el APK (LTO, `opt-level = 3`, `overflow-checks`).
- Los *backends* por software, con `RUSTFLAGS` y su propio `--target-dir target/soft`: `aes_backend`, `polyval_backend`, `chacha20_backend`, `poly1305_backend`, `sha1_backend`, `sha2_backend` y `keccak_backend` = `"soft"` (los nombres de los `cfg`, comprobados en el código de cada crate de `Cargo.lock`). Argon2 no tiene interruptor: su camino portable es el que corre bajo qemu.
- aarch64 y armv7 bajo `qemu-user` de Ubuntu (`apt-get`, sin ninguna acción de terceros), con el `gcc` cruzado de Ubuntu como enlazador: `qemu-aarch64 -cpu max` (que expone AES, PMULL, SHA-2 y SHA-3 de ARMv8, comprobado con un programa de prueba en el contenedor) y `qemu-arm -cpu max`.
- Test: `WorkflowHardeningTest.theCoreIsTestedInReleaseWithSoftwareBackendsAndUnderQemu` (`app/src/test/java/app/seguridad/tools/WorkflowHardeningTest.kt`, `releaseSoftAndQemu`): el paso existe, va después de «Tests», cada orden y cada `cfg` están, corren bajo qemu con `-cpu max`, qemu sale de los paquetes de Ubuntu y el paso no usa ninguna acción; con seis copias alteradas del YAML, cada una falla.

**Lo que encontró R-C antes de llegar a la CI** (los dos arreglados en este commit):

- **Un fallo real en *release*:** `prim::kdf::sondear` (la sonda de memoria de scrypt, R-15) pedía y soltaba un bloque sin usarlo, y LLVM quitaba el par `alloc`/`dealloc` con `opt-level = 3`: en el APK, la sonda no sondeaba nada. `cargo test --release` fallaba en `la_sonda_dice_sin_memoria_si_el_sistema_no_la_da`. Ahora el puntero pasa por `core::hint::black_box` (`nucleo/src/prim/kdf.rs:277-280`) y el test pasa en *release* (RP-6).
- **armv7:** el mismo test pide `isize::MAX` bytes, y en 32 bits eso son 2 GiB − 1, que qemu concede. El test sigue siendo estricto en 64 bits y en 32 acepta `Ok` o `SinMemoria` (`kdf.rs:697`, con su documentación; RP-5).

En el contenedor, las cuatro variantes pasan con 67 + 7 tests (abajo).

## 4. Comprobaciones

| Comprobación | Resultado |
|---|---|
| `cargo fmt --check` | Salida 0 |
| `cargo clippy --all-targets --all-features -- -D warnings -W clippy::pedantic` | Salida 0. Sigue el aviso anterior «unused dependency `subtle`» (AD-08, para la 1.10) |
| `cargo test --locked` | 67 + 7 tests, 0 fallos |
| `cargo test --locked --features canario` / `--features prueba-abort` | 67 + 7 + 1 / 69 + 7, 0 fallos |
| `cargo test --locked --release` | 67 + 7, 0 fallos (28 s) |
| Los *backends* por software, en *release* | 67 + 7, 0 fallos (29 s) |
| aarch64 bajo `qemu-aarch64 -cpu max`, en *release* | 67 + 7, 0 fallos (26 s) |
| armv7 bajo `qemu-arm -cpu max`, en *release* | 67 + 7, 0 fallos (tras RP-5) |
| `cargo deny --locked check` | `advisories ok, bans ok, licenses ok, sources ok`, salida 0 (con los avisos anteriores de duplicados y de `ISC`) |
| Suite de la app (`CLAUDE.md`), `ANDROID_HOME=/home/user/android-sdk`, `--no-daemon --max-workers=1` | **BUILD SUCCESSFUL** en 4 min 47 s; `testDebugUnitTest` **3 031 tests, 0 fallos, 0 errores, 0 saltados**; `checkCrateLicenses: 53 crates, the same as NOTICE` (ningún crate nuevo). `AutopruebaTest` 0,10 s, `CryptoDiferencialTest` 1,0 s, `CryptoInventarioTest` 0,15 s, `DatosAnterioresPorRustTest` 0,01 s, `WorkflowHardeningTest` 0,13 s (con el test nuevo de la CI) |
| `./gradlew -p jvm-check test`, después y nunca a la vez | **BUILD SUCCESSFUL** en 3 min 56 s; **2 897 tests, 0 fallos, 0 errores** (un 11 % sobre los 3 min 33 s de la 1.7 ter: dentro de la regla del 25 %) |
| `bash scripts/check-cabeceras.sh` | Tras el commit 2: «551 files with the GPL-3.0-only header; 563 tracked files left out by name», salida 0 (este informe va en `docs/`, exceptuado) |

## 5. Rulings propuestos

- **RP-1. La autoprueba con `runBlocking(Dispatchers.Default)` al arrancar** (`SeguridadApp.kt:62`). Corre fuera del hilo principal (I-2), pero el hilo principal la espera, porque nada se puede crear antes de saber si el núcleo vale. Cuesta menos de 1 ms (20 en 14 ms), como leer los ajustes.
- **RP-2. Un fallo de la autoprueba, también `SIN_MEMORIA`, enseña `NUCLEO_NO_CARGA`** («Esta copia de Clavero está incompleta o dañada. Vuelve a instalarla desde donde la descargaste.», `NucleoTexts.kt:17`). `NUCLEO_INTERNO` («…no se ha terminado lo que estabas haciendo») no encaja al arrancar, porque no se estaba haciendo nada. Como en la parte 0, `borrarRestos` sigue borrando lo descifrado que dejó un proceso anterior en `cacheDir` (`SeguridadApp.kt:64-66`); no toca la bóveda, las copias ni los ajustes.
- **RP-3. Los tests de los hechos de Bouncy Castle se mudan a `imports/ImportGcmTest`**, y el `blockGcm` privado se cubre con un test de fuente, porque los importadores siguen con Bouncy Castle hasta la parte 5.
- **RP-4. También el propio crate a `opt-level = 3` en *dev*** (`[profile.dev.package.clavero_nucleo]`, `nucleo/Cargo.toml:78-79`), más allá del `"*"` literal del plan: sin él, `StreamingMemoryTest` sigue en 222 s. No cambia `debug-assertions` ni `overflow-checks`, que es lo que los tests necesitan del perfil *dev*; Miri y `cargo test` del núcleo siguen igual.
- **RP-5. El test de la sonda, portable**: estricto en 64 bits, `Ok` o `SinMemoria` en 32 bits.
- **RP-6. `black_box` en `sondear`**: el arreglo de un fallo real de *release* que encontró R-C. La sonda de scrypt de la 1.5 no hacía nada en el APK hasta este commit (sin otro efecto: si la memoria faltaba, la derivación misma daba `SIN_MEMORIA` en su `try_reserve`).
- **RP-7. `cascadeKey` se queda sin llamantes en `main`**, como enunciado de la fórmula y para los tests que la comparan con el oráculo.
- **RP-8. El parámetro `dialect` de `aead`**, sin uso, con `@Suppress("UNUSED_PARAMETER")`, para no cambiar la firma (plan, «sin cambiar sus firmas»).
- **RP-9. `outOfMemoryAsFailure` pasa a los tests**: en `main` la traducción de `SIN_MEMORIA` la hace `Nucleo.traducir`, y el test de la falta de memoria comprueba que los dos textos son iguales.
- **RP-10. Los vectores de Twofish, Serpent, Camellia y la cascada** de la autoprueba son los KAT del oráculo de `CryptoTest` (no hay vectores oficiales de esos cifrados en GCM).

## 6. Lo que queda abierto

- **P-1 y P-2** (§2, inventario de hilos), para el director.
- La CI la lanza el controlador (R-B); ningún APK con la 1.8 llega al dueño hasta cerrar la 1.6 (R-F).
- La elección de los *backends* por software se ha comprobado por los nombres de los `cfg` en el código de los crates, no midiendo qué instrucciones corren. Argon2 no tiene interruptor (su camino por software es el de qemu).
- AD-08 (`subtle`) sigue para la 1.10.
- La 1.8 bis (los cifrados que se ofrecen) no se ha empezado, como dice el registro.

## Revisión experto-seguridad-cripto

- **Ningún formato cambia ni un byte:** `igualByteAByteConSecureRandomDeSemillaFija` (`CryptoDiferencialTest.kt:200`) fija que, con la misma aleatoriedad, Rust y el oráculo dan los mismos bytes; las dos direcciones con v4 y adjuntos (`:135`, `:152`), `SG1:` y `.sgenc` con cada `Aead` (`:171`), el flujo de `FileMessage` (`:229`) y los datos reales de la 1.0.2 a la 1.4.3 (`DatosAnterioresPorRustTest.kt:51-129`).
- **Solo primitivas estándar:** `crypto/` no importa Bouncy Castle ni `javax.crypto` (`CryptoDiferencialTest.kt:276`); el núcleo usa los crates de la lista aprobada; nada nuevo en `Cargo.lock`.
- **Los *nonce* (AD-16):** todos de 12 bytes (`CryptoInventarioTest.kt:61`), y un *nonce* de otro tamaño ya no se acepta en ningún `Aead` (`:92`); antes GCM de Bouncy Castle lo aceptaba.
- **El cerrojo (AD-07):** toda derivación pasa por `KdfLock` (`CryptoInventarioTest.kt:145`); la guarda del núcleo es la segunda línea.
- **Borrado:** los cifrados del núcleo son `ZeroizeOnDrop` (`aead.rs:669`); ningún texto en claro tras una etiqueta mala (`aead.rs:482`, `:628`); `sha1HexChars` borra sus bytes ASCII (`Hashes.kt:40`).
- **Autoprueba (R-C):** un vector por primitiva, con las dos direcciones y la etiqueta cambiada en cada AEAD (`autoprueba.rs:203-305`); si falla, la app no crea nada (`Nucleo.kt:54-66`, `SeguridadApp.kt:63-68`), probado con un caso roto en la `.so` de verdad (`AutopruebaTest.kt:61`).
- **R-C encontró un fallo real:** la sonda de scrypt desaparecía en *release* (`kdf.rs:277-280`, RP-6).
- Solo «Egt17baa»; ningún nombre de modelo ni dato del dueño; commits sin *trailers*.

## Revisión Ingeniero Móvil Senior

- **Hilos:** el inventario del paso 4 (§2). Dos llamantes en el hilo principal (P-1, P-2), sin cambiar, para el director; P-1 ya lo era con `javax.crypto`.
- **Arranque:** la autoprueba corre en `Dispatchers.Default` y el hilo principal la espera menos de 1 ms (`SeguridadApp.kt:62`, RP-1); sin núcleo, `MainActivity` solo enseña su pantalla (`SeguridadApp.kt:63-68`).
- **Memoria:** Argon2id sigue acotado por `checkSane(appHeapKiB())` antes de llamar al núcleo (`Crypto.kt:232-233`), aunque ahora la memoria sea nativa (la del proceso).
- **Suite:** con el núcleo optimizado en *dev*, la suite de la app vuelve a su tiempo (§2, paso 6). Maestro, sin ejecutar (no hay emulador en el contenedor); la tarea no toca la interfaz.

## Revisión Doctor Rust PhD

- **Método:** `fmt`, `clippy -W clippy::pedantic` con todas las *features*, `cargo test` (también en *release*, con los *backends* por software y en aarch64 y armv7 bajo qemu) y `cargo deny`, en verde (§4). El único `unsafe` tocado es el de `sondear` (`kdf.rs:280`), que solo añade `black_box` sobre el puntero; Miri de `prim::kdf` en la CI es AD-06, de la 1.10.
- **`ZeroizeOnDrop` comprobado al compilar** con `static_assertions::assert_impl_all!` (`aead.rs:669`), no en tiempo de ejecución, que no puede ver memoria ya soltada.
- **Perfil *dev*:** `opt-level = 3` en todas las dependencias y en el propio crate (`Cargo.toml:63-79`); `debug-assertions` y `overflow-checks` siguen como en *dev*.
- **Portabilidad:** el test de la sonda distingue 32 y 64 bits por `target_pointer_width` (`kdf.rs:697`).
- **CI sin acciones de terceros:** `qemu-user` y el `gcc` cruzado de Ubuntu; los *targets* con `rustup target add` sobre el *toolchain* fijado (`build-apk.yml:390-397`).

## Textos para el Abogado Digital (revisión final)

1. **Ningún texto nuevo de la interfaz.** Un fallo de la autoprueba reutiliza `NUCLEO_NO_CARGA` (`NucleoTexts.kt:17`), como pide el punto 2 de los «Textos para el Abogado» de la auditoría del director. Si la causa no es una instalación dañada (por ejemplo, un fallo del procesador o del sistema), el texto podría no ser exacto: «Esta copia de Clavero está incompleta o dañada» (RP-2).
2. Los textos de la derivación no cambian: la memoria de Argon2id ahora es nativa, pero sigue siendo la del proceso, así que lo que dicen sigue siendo cierto.
3. El comentario de la CI (`build-apk.yml:378-382`) y la documentación de `sondear` (`kdf.rs:277-279`) no van en el APK.
