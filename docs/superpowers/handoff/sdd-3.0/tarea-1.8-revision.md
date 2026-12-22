# Repaso de la tarea 1.8 de la 3.0 (`crypto/` llama a Rust)

Alcance: `7345db1..c7a01fe` (`3664d06`, `a7ab050`, `c7a01fe`), 22-12-2026. Las afirmaciones de `tarea-1.8-informe.md` se han tratado como cosas por comprobar. Las mutaciones se hicieron en un *worktree* aparte, ya borrado; el código del árbol no se ha tocado.

## Veredicto

**Aprobable con cambios.** 0 Críticos, 1 Importante, 6 Menores, 5 Info.

No he encontrado ningún byte, error, límite ni comprobación distintos de los del oráculo, salvo las diferencias que el informe ya declara. Lo Importante (I-1) no es un fallo de cifrado, sino un hueco en la red que debía detectarlo: ni la autoprueba ni la CI de ARM recorren el código por lotes que cifra casi todos los datos reales en un móvil. Hay que cerrarlo antes de dar la 1.8 por terminada y, en todo caso, antes de entregar un APK.

## Hallazgos

| Id | Severidad | Resumen |
|---|---|---|
| I-1 | Importante | La autoprueba y la CI de ARM no prueban los caminos por lotes de AES y ChaCha20 |
| M-1 | Menor | `CryptoInventarioTest` se esquiva de siete maneras (demostrado) |
| M-2 | Menor | La clave de un solo uso de Poly1305 no se borra; el informe y un test dicen que sí |
| M-3 | Menor | Al abrir con huella, un descifrado de toda la bóveda corre en el hilo principal (P-1) |
| M-4 | Menor | Una falta de memoria pasajera en la autoprueba se enseña como copia dañada |
| M-5 | Menor | El test del *workflow* no ve `|| true` ni `continue-on-error` en el paso de R-C (demostrado) |
| M-6 | Menor | «Si falla, no se toca nada» solo se prueba leyendo el código fuente |
| N-1 | Info | P-2: el SHA-1 de «¿Filtrada?» en el hilo principal, coste despreciable |
| N-2 | Info | Un comentario cita `Algoritmo::de_id`, que no existe |
| N-3 | Info | `NUCLEO_INTERNO` no lo usa ninguna pantalla |
| N-4 | Info | Argon2 no tiene interruptor por software; en x86_64 su camino portable no se prueba |
| N-5 | Info | La procedencia NIST del vector de AES no se pudo contrastar con el archivo oficial |

### I-1 (Importante). Los caminos por lotes de ARM no los prueba nada

- **Dónde:** `nucleo/src/prim/autoprueba.rs:35` (`CASOS`) y sus vectores AEAD, de 32 bytes (AES), 114 (ChaCha20) y 41 (los demás); los tests de `nucleo/src/prim/aead.rs`, de 100 bytes como mucho (`:330`, `:482`, `:631`); `.github/workflows/build-apk.yml:378-397`. Los casos largos (hasta 70 000 bytes) están en `AeadDiferencialTest.kt`, que solo corre en x86_64.
- **Qué pasa:** en aarch64, `aes` 0.9.4 procesa 8 bloques a la vez (128 bytes) y `chacha20` 0.10.2, 8 bloques de 64 (512 bytes), con funciones distintas de las de un solo bloque. Ningún test que corra en ARM, ni la autoprueba, llega a ese tamaño.
- **Demostración:** con copias de los dos crates puestas por `[patch.crates-io]` y un bit cambiado en el bloque 5 de `encrypt_par_blocks` (AES, ARMv8) y de `gen_par_ks_blocks` (ChaCha20, NEON), `cargo test --release --target aarch64-unknown-linux-gnu` bajo `qemu-aarch64 -cpu max` **sigue pasando entero**, con `pasa_con_las_primitivas_de_verdad` incluido. Con la misma mutación, 1 000 bytes cifrados con cada algoritmo ya no coinciden con otra implementación. Control sin mutación: coinciden.
- **Escenario:** un procesador, un compilador o una versión nueva de un crate falla solo en el código por lotes. La autoprueba y la CI pasan; la app escribe la bóveda, los adjuntos (registros de 64 KiB) y las copias con bytes que ninguna otra versión ni ningún otro móvil abre. Es justo lo que R-C quería impedir y lo que afirman `autoprueba.rs:4-11` y el comentario de la CI. No hay indicios de que los *backends* actuales fallen.
- **Arreglo:** vectores largos (unos 1 100 bytes, con el último bloque incompleto) para los seis algoritmos, en la autoprueba y en los tests de Rust, sacados del oráculo. Basta con guardar la longitud del patrón y el SHA-256 de lo sellado; como el resumen se calcula con el propio núcleo, conviene comparar además la etiqueta. Lo mismo con un mensaje de varios bloques en cada resumen y más de 1 KiB en BLAKE3. Y un test que exija esa longitud mínima, para que no se acorte.

### M-1 (Menor). `CryptoInventarioTest` se esquiva

- **Dónde:** `app/src/test/java/app/seguridad/nucleo/CryptoInventarioTest.kt:62` (AD-16) y `:148-157` (AD-07).
- **Demostración:** con estas siete formas añadidas a la vez, los tres tests siguen en verde:
  1. `app.seguridad.crypto.aead(…, ByteArray(8), …)`;
  2. `Nucleo.aead(…, ByteArray(8), …)`;
  3. `import app.seguridad.crypto.aead as cifra`;
  4. `app.seguridad.crypto.argon2id(…)` sin cerrojo;
  5. `argon2id` importada con alias;
  6. `Nucleo.argon2id(…)` dentro de `imports/`, carpeta excluida entera;
  7. repetir en `BackupCheck.kt` una línea que ya está en la lista: `any { trozo in l }` la da por conocida e `indexOfFirst` solo mira la primera.

  La llamada directa, `aead(…, ByteArray(8), …)` tras importarla, sí se detecta.
- **Escenario:** alguien añade una derivación fuera de `KdfLock` en `imports/`: dos Argon2id a la vez, falta de memoria en un móvil modesto y ningún test rojo. La documentación del test dice que una llamada nueva lo pone en rojo.
- **Arreglo:** buscar `\baead\s*\(`, `::aead`, `\bargon2id\w*\s*\(` y `::argon2id` también cualificadas; prohibir los alias de esos nombres y las llamadas a `Nucleo.aead`/`Nucleo.argon2id` fuera de `crypto/`; quitar las dos carpetas excluidas y listar sus llamadas; exigir el **número** de apariciones de cada línea listada, y buscar la guarda en cada una.

### M-2 (Menor). La clave de Poly1305 se queda en memoria

- **Dónde:** `nucleo/Cargo.toml:25`; `nucleo/src/prim/aead.rs:664-675`; `tarea-1.8-informe.md:69`.
- **Qué pasa:** la opción `zeroize` de `chacha20poly1305` 0.11.0 activa la de `chacha20`, pero no la de `poly1305` 0.9.1. `cargo tree` da `poly1305 v0.9.1 []` en x86_64, aarch64 y armv7. `ChaCha20Poly1305` se declara `ZeroizeOnDrop` y el test, que solo comprueba ese *trait*, pasa.
- **Medida:** después del `Drop` de `Poly1305`, 142 de 576 bytes siguen distintos de cero; con su opción `zeroize`, 0. El asignador que borra no ayuda: el estado vive en la pila.
- **Impacto:** quien lea la memoria del proceso puede obtener la clave (r, s) de **un** mensaje y falsificar otro con el mismo nonce. No da la clave de cifrado ni texto en claro, y no afirmo que sea peor que la 2.1.2. Es Menor porque exige leer la memoria del proceso; el problema principal es que se da por hecho un borrado que no ocurre.
- **Arreglo:** `poly1305 = { version = "0.9.1", default-features = false, features = ["zeroize"] }` como dependencia directa (ya está en `Cargo.lock`; probado: compila y borra), con `assert_impl_all!` o el test de memoria sobre `Poly1305`, y corregir la frase del informe.

### M-3 (Menor). P-1: la huella descifra la bóveda en el hilo principal

- **Dónde:** `app/src/main/java/app/seguridad/vault/VaultStore.kt:916` (`VaultCrypto.authenticated`), llamado desde `VaultScreen.kt:455`.
- **Qué pasa:** confirmado. La bóveda se descifra dos veces, y la primera en el hilo principal. Ya era así en la 2.1.2.
- **Medida en este ordenador, no en un móvil:** abrir 24 MiB con AES-256-GCM tarda 34 ms con instrucciones AES y 281 ms por software. Un móvil armeabi-v7a sin ellas tardará más: con una bóveda muy grande, un tirón visible.
- **Arreglo:** `withContext(compute)` en esa llamada, borrando `key` si se cancela y volviendo a mirar el bloqueo al regresar, como en el resto del archivo.

### M-4 (Menor). Falta de memoria pasajera enseñada como copia dañada

- **Dónde:** `nucleo/src/prim/autoprueba.rs:319` (`.map_err(|_| Codigo::Interno)`); comentario de `Nucleo.kt:59`; `tarea-1.8-informe.md:19` y `:175`.
- **Qué pasa:** el informe dice que la autoprueba da `INTERNO` o `SIN_MEMORIA`, pero un `SinMemoria` de una primitiva se convierte en `Interno`. El resultado vale para todo el proceso.
- **Escenario:** el móvil arranca la app con la memoria agotada; sale «Esta copia de Clavero está incompleta o dañada. Vuelve a instalarla…» hasta cerrar el proceso. Quien haga caso y desinstale **pierde la bóveda** si no tiene copia. Es poco probable, porque las derivaciones de la autoprueba son diminutas.
- **Arreglo:** conservar `SinMemoria` en `autoprueba` y no fijar ese resultado, o darle un texto propio («No hay memoria suficiente. Cierra la app y vuelve a abrirla.»). En cualquier caso, que el texto no empuje a desinstalar (abajo, Textos).

### M-5 (Menor). El paso de R-C puede dejar de fallar sin que ningún test lo note

- **Dónde:** `app/src/test/java/app/seguridad/tools/WorkflowHardeningTest.kt:224` (`releaseSoftAndQemu`).
- **Demostración:** con `continue-on-error: true` en el paso y `|| true` tras el `cargo test` por software, `theCoreIsTestedInReleaseWithSoftwareBackendsAndUnderQemu` sigue en verde.
- **Hoy el paso falla de verdad:** `bash -e`, sin tuberías ni `continue-on-error`.
- **Arreglo:** exigir las líneas completas del paso y rechazar en él `continue-on-error`, `||`, `set +e` e `if:`, con sus dos alteraciones.

### M-6 (Menor). «No se toca nada» es una lectura del código

- **Dónde:** `NucleoFuenteTest.laAppCargaElNucleoAntesQueNada` y `AutopruebaTest.correAlCargarYFueraDelHiloPrincipal`.
- **Qué pasa:** quitar el `return` de `SeguridadApp` sí pone en rojo el primero, e ignorar el fallo de la autoprueba pone en rojo `siFallaNadaPasaPorElNucleo`. Pero ninguno observa que la bóveda, los ajustes y las copias sigan iguales tras un fallo. Leyendo `SeguridadApp.kt:62-68` y `MainActivity.kt` he comprobado que solo se borran los restos de `cacheDir`.
- **Arreglo:** una prueba en emulador, o una línea en las pruebas del README, con una `.so` de prueba cuya autoprueba falle y los archivos comparados antes y después.

### Info

- **N-1.** P-2 confirmado (`SecurityToolsScreen.kt:1026` → `PwnedPasswords.kt:30`): un SHA-1 de un texto corto. No hace falta cambiarlo.
- **N-2.** `app/src/test/java/app/seguridad/crypto/CryptoTest.kt:482` cita `Algoritmo::de_id`; es `Alg::de` (`nucleo/src/prim/aead.rs:43`).
- **N-3.** `NUCLEO_INTERNO` no se usa: las pantallas capturan `Exception` y dan su texto genérico. No se pierde seguridad; decidir en la 1.10 si se conecta o se quita (O-7 del Abogado).
- **N-4.** Es un límite que la CI ya declara: el camino portable de Argon2 solo se prueba bajo qemu.
- **N-5.** El valor es correcto según otra implementación; falta contrastar que sea el del archivo del NIST que se cita.

## Qué se ha comprobado y cómo

- **Equivalencia con el oráculo (lectura comparada):** `Crypto.kt` y `Hashes.kt` mantienen el orden de las validaciones y los textos; `FileCrypto.kt` es igual salvo la cabecera. Un nonce distinto de 12 y las claves AES de 16 o 24 bytes dan ahora `CryptoFailure`; ningún llamante los usa. Leídos los diferenciales de contraseñas `EXISTING`/`NEW`, KDF, AEAD y formatos.
- **`CryptoTest`:** los tests de borrado de Bouncy Castle quitados tienen sustituto en Rust, salvo lo dicho en M-2.
- **Mutaciones que sí se detectan:**
  - una iteración más en el Argon2id del puente: fallan los tres tests de archivos reales de `DatosAnterioresPorRustTest`, cuatro de `CryptoDiferencialTest` y cuatro de `KdfRustTest`;
  - ignorar el resultado de la autoprueba: falla `AutopruebaTest.siFallaNadaPasaPorElNucleo`. `laCargaExigeLaAutoprueba` sigue en verde, porque prueba `decidirCarga` y no su uso en `cargar`;
  - quitar el `return` de `SeguridadApp`: falla `NucleoFuenteTest`;
  - un nonce de 8 bytes en una llamada directa a `aead`: falla `CryptoInventarioTest`;
  - quitar el `black_box`: falla en *release* `la_sonda_dice_sin_memoria_si_el_sistema_no_la_da`.
- **KAT:** recalculados con otra implementación SHA-1, SHA-256, SHA-512, SHA3-256, BLAKE2b, los dos HMAC, HKDF, AES-256-GCM, ChaCha20-Poly1305, scrypt y PBKDF2. Argon2id coincide con la RFC 9106, §5.3. Twofish, Serpent, Camellia y la cascada son iguales a los de `CryptoTest`. BLAKE3 solo se comparó con su valor publicado.
- **Autoprueba:** corre en `Dispatchers.Default`, una vez por proceso, con el hilo principal esperando; no he visto ninguna carrera.
- **CI #161:** el registro muestra 67+7 tests en *release*, por software, aarch64 y armv7, con 0 fallos. Los `cfg` de software se aplican: 0 instrucciones AES, SHA y PCLMUL en ese binario, frente a las del normal. `keccak_backend="soft"` existe en el crate (`lib.rs:76`).
- **Hilo principal:** revisados los llamantes de `aead` y `argon2id`; no hay más trabajo pesado que M-3.

**No comprobado:** ningún móvil real (tiempos, *backends* ni falta de memoria); el archivo oficial del NIST; Miri; que el `black_box` tenga el mismo efecto en la `.so` de Android. No he repetido las suites completas: me apoyo en la CI #161.

## Revisión experto-seguridad-cripto

- Primitivas, etiquetas y límites sin cambios frente al oráculo; un fallo de autenticación no entrega texto (`nucleo/src/prim/aead.rs:482`). Etiquetas comparadas en tiempo constante por los crates.
- El riesgo principal es la disponibilidad de los datos: I-1.
- Vida de los secretos: M-2. Una derivación a la vez: se cumple hoy, con una guarda débil (M-1).

## Revisión Ingeniero Móvil Senior

- `SeguridadApp.kt:62-68` y las seis comprobaciones de `MainActivity.kt` (`:56`, `:90`, `:114`, `:120`, `:126`, `:146`) paran sin núcleo antes de crear el contenedor. Ningún componente exportado nuevo.
- Concurrencia: M-3. Arranque con poca memoria: M-4. MASVS-CRYPTO y MASVS-STORAGE sin regresiones vistas; MASVS-CODE, M-5.

## Revisión Doctor Rust PhD

- Puente (`nucleo/src/jni.rs:51-103`): atrapa los pánicos, limpia la excepción pendiente antes de lanzar la suya y traduce la falta de memoria de la JVM. Las copias de secretos van a memoria que se borra (`:195`) y las entradas se sueltan antes de crear el array de salida. Sin hallazgos en la frontera.
- `nucleo/src/prim/kdf.rs:277-280`: el `black_box` es necesario y tiene test en *release*. No he visto otra eliminación parecida: los borrados usan `zeroize`.
- Opciones de los crates: M-2. Cobertura por arquitectura: I-1 y N-4.

## Textos para el Abogado Digital (revisión final)

- `NUCLEO_NO_CARGA` («Esta copia de Clavero está incompleta o dañada. Vuelve a instalarla…»): puede salir también por falta de memoria (M-4) o por un procesador que calcula mal, casos en que no sería cierto. Conviene que avise de que desinstalar borra la bóveda y proponga antes cerrar y volver a abrir.
- `NUCLEO_INTERNO`: hoy no se enseña en ningún sitio (N-3).
- No conviene publicar que «la app comprueba su cifrado en tu móvil» sin matizar, al menos hasta cerrar I-1.

## Repaso de la ronda

Alcance: `cd423a4a..05edb8d9`, 22-12-2026. `tarea-1.8-ronda-informe.md` se ha tratado como afirmaciones por comprobar. Las pruebas se hicieron en un *worktree* aparte sobre `05edb8d9`, ya borrado; no se ha tocado código.

### Veredicto

**Aprobada con cambios menores.** 0 Críticos, 0 Importantes, 3 Menores, 2 Info. No hace falta volver al director (R8-22), si la CI sobre el último commit sale en verde. No he visto ninguna regresión de comportamiento. Lo que hay que corregir antes de seguir es una afirmación falsa: la clave de Poly1305 **sigue** quedando en la pila (RR-1).

### Hallazgos

| Id | Severidad | Resumen |
|---|---|---|
| RR-1 | Menor | M-2 está resuelto a medias: en arm64, la clave de un solo uso de Poly1305 sigue en la pila tras cifrar, y cuatro sitios dicen que se borra |
| RR-2 | Menor | El inventario de derivaciones se esquiva todavía de otras formas, algunas corrientes |
| RR-3 | Menor | Una versión nueva de `chacha20poly1305` puede dejar sin efecto la *feature* `zeroize`, con el test en verde |
| RR-4 | Info | Un cambio de bóveda que coincide con una falta de memoria en la comprobación de la huella sí enseña un error |
| RR-5 | Info | El comentario de `MainActivity.kt:55` solo nombra `NUCLEO_ABI` |

#### RR-1 (Menor). La clave de Poly1305 sigue en la pila

- **Dónde:** `nucleo/Cargo.toml:26-28` («se borra de la pila al soltarse»); `nucleo/src/prim/aead.rs:731-744`; `tarea-1.8-ronda-informe.md`, §3 (M-2), §5 y «CRY-A03»; `tarea-1.8-informe.md:69`.
- **Qué pasa:** el `Drop` de `Poly1305` borra **el objeto que suelta**, y eso es lo único que mira el test. En el camino real, `chacha20poly1305` pasa ese estado por valor (`Cipher::new`, `mac.finalize()`, `mac.verify()`), y quedan copias que ningún `Drop` toca.
- **Medida:** con `sellar` de ChaCha20-Poly1305 en *release* y la pila ya abandonada recorrida justo después, buscando los 16 bytes de `s` y los dos primeros limbos de `r`:

| Compilación | `s` entera | Limbos de `r` |
|---|---|---|
| arm64 bajo qemu, con la *feature* | **2 veces** | 1 |
| x86_64, *backends* por software, con la *feature* | **2 veces** | 1 |
| Igual, sin la *feature* (4 099 bytes) | 3 | 2 |
| x86_64 con AVX2, con la *feature* | 0 | 9 |
| Control: otra clave de ChaCha20 | 0 | 0 |

- **Escenario:** el mismo que M-2: quien lea la memoria del proceso obtiene la clave de **un** mensaje y puede falsificar otro con el mismo nonce. No da la clave de cifrado ni el texto. La *feature* mejora algo y debe quedarse, pero el borrado no es completo, y ARM es el caso de casi todos los móviles.
- **Arreglo:** corregir las frases y apuntarlo como límite con nombre, como el de `hmac` y `hkdf` (`nucleo/Cargo.toml`, m-1 de la 1.3): «se borra el estado al soltarlo; las copias que el crate deja en la pila al moverlo, no». Decir lo mismo en el KDoc del test. Limpiar la pila después de cada llamada sería de mejor esfuerzo; no lo pido.

#### RR-2 (Menor). El inventario de derivaciones aún se esquiva

- **Dónde:** `app/src/test/java/app/seguridad/nucleo/CryptoInventarioTest.kt:40` (los comentarios), `:52` (los alias) y `:244` (`inicioDeDerivacion`).
- **Demostración:** cada una de estas líneas, añadida a una copia de los fuentes, da **cero** problemas:
  1. `import app.seguridad.vault.VaultCrypto.unlock` y `unlock(v, m)`, con alias o sin él;
  2. `VaultCrypto` en una línea y `.unlock(v, m)` en la siguiente (también `.changeMaster` dentro de `VaultStore.kt`);
  3. `with(VaultCrypto) { unlock(v, m) }` o `VaultCrypto.apply { … }`;
  4. un `typealias` de `VaultCrypto`;
  5. `/* x */ argon2id(…)` o `/* x */ aead(…, ByteArray(8), …)`: la línea entera se toma por comentario; igual con una que empieza por `*`;
  6. `SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")`, fuera de los motores que se buscan.
- **Escenario:** la segunda sale sola al partir una línea larga. Una derivación de la bóveda sin `KdfLock` entra sin ningún test en rojo: dos Argon2id a la vez. Las siete formas del primer repaso sí se ven, y `aead` a través de `Nucleo` se ve también en dos líneas.
- **Arreglo:** quitar los comentarios antes de partir en líneas (`/*…*/` y `//`), unir las líneas que empiezan por `.` con la anterior, rechazar `import …VaultCrypto.`, `typealias … = VaultCrypto` y `VaultCrypto` sin un punto y uno de sus miembros detrás (salvo importaciones y la propia clase), y añadir `SecretKeyFactory` a los motores. La lista de líneas enteras es frágil al reformatear, pero el mensaje dice qué línea falta o sobra: no estorba demasiado.

#### RR-3 (Menor). La *feature* puede perder su efecto en silencio

- **Dónde:** `nucleo/Cargo.toml:28`; `nucleo/deny.toml` (`multiple-versions = "warn"`).
- **Escenario:** `chacha20poly1305` pasa a `poly1305` 0.10 y nuestra línea se queda en 0.9. Cargo enlaza las dos: `zeroize` se activa en la que nadie usa, `poly1305_borra_su_clave_al_soltarse` prueba esa misma y sigue en verde, y `cargo deny` solo avisa.
- **Arreglo:** un test que exija un único `name = "poly1305"` en `Cargo.lock`, o una entrada en `[bans]` con `deny-multiple-versions = true` para ese crate.

#### RR-4 y RR-5 (Info)

- **RR-4:** `VaultStore.kt:922-925` lanza `VAULT_NO_MEMORY` sin mirar antes `active()`, y el KDoc dice que con otra bóveda activa vuelve «without throwing». La lectura de más abajo ya hacía lo mismo. La clave se borra, la huella no se apaga y no se escribe nada: solo sale un texto de más. Basta con mirar `active()` también en el `catch`, o decirlo en el KDoc.
- **RR-5:** hoy son tres los textos posibles.

### Estado de cada Ruling

| Ruling | Estado |
|---|---|
| R8-1 | **Resuelto.** Orden de los rechazos igual; `active()` antes del veredicto. La clave se borra en cada salida, y la excepción que no se espera (por ejemplo `INTERNO`) la borra `unlockWithKey` (`VaultStore.kt:883-888`). Una cancelación no corta el salto (`NonCancellable`) ni deja la clave. `StaleBiometricKey` solo sale si la clave no autentica y la bóveda sigue activa. RR-4, Info |
| R8-2 | **Resuelto.** El resumen nace, se usa y se borra en el mismo bloque; `withContext` no vuelve antes de que acabe, así que el llamante no borra `pw` a mitad |
| R8-3 | **Resuelto.** Los dos tests de fuente, sin guarda en ejecución |
| R8-4 | Aprobado; sus condiciones son de la 1.9 y del emulador |
| R8-5 | **Resuelto.** Estado y texto propios; el fallo sigue cerrado y vale para todo el proceso; la pantalla solo lee el estado |
| R8-6, R8-7, R8-8, R8-12, R8-13 | Sin nada que hacer |
| R8-9 | **Resuelto** (`kdf.rs:279-282`) |
| R8-10 | **Resuelto.** El test ata la fórmula al núcleo en los dos sentidos, hasta 5 000 bytes |
| R8-11 | **Resuelto.** Falla antes de llamar al núcleo |
| R8-14 | **Resuelto.** Los dos valores de la autoprueba, recalculados aquí con otra implementación (OpenSSL): iguales. Acortar `LARGO` no compila; quitar esa aserción cambia los seis valores, y `VectoresLargosTest` los ata al oráculo con sus propios 4 099 bytes |
| R8-15, R8-16 | **Resueltos** |
| R8-17 | **Cumplido** para AD-16, salvo el comentario delante de la llamada (RR-2, 5) |
| R8-18 | **Resuelto.** Bóveda y copia descifradas y leídas enteras: datos inventados, nada personal, tampoco en los metadatos del zip. Coste 64 MiB y 3 pasadas. El README dice la verdad. R-22 sigue abierto |

### Estado de cada hallazgo del primer repaso

| Hallazgo | Estado |
|---|---|
| I-1 | **Resuelto** (R8-14). No he repetido las mutaciones de los crates |
| M-1 | **Resuelto** en sus siete formas; quedan otras (RR-2) |
| M-2 | **A medias** (RR-1, RR-3) |
| M-3, N-1 | **Resueltos** (R8-1, R8-2) |
| M-4 | **Resuelto** con el texto; el resultado sigue fijo hasta cerrar el proceso, y el texto lo dice |
| M-5 | **Resuelto:** la lista de líneas del paso es cerrada, y también se miran el trabajo y el flujo |
| M-6 | **Resuelto en la JVM;** en ART queda para FA0-08 |
| N-2 | **Resuelto** |
| N-3, N-4, N-5 | Abiertos, declarados |

`Arranque.kt`: el cuerpo de `borrarRestos` es el mismo y se llama en los mismos dos sitios. El desvío es correcto.

### Qué se ha ejecutado

- `CryptoInventarioTest` (con un test de sondas añadido), `DatosAnterioresPorRustTest`, `ActiveGateTest`, `AutopruebaTest`, `VectoresLargosTest`, `NucleoFuenteTest`, `WorkflowHardeningTest` y `SeedCryptoTest`: 63 tests, 0 fallos.
- La medida de RR-1, en *release*, en x86_64 (normal y por software) y en arm64 bajo qemu.

**No comprobado:** las suites enteras y la CI sobre `05edb8d9`; ningún móvil ni emulador; armv7 en RR-1; los valores largos de Twofish, Serpent, Camellia y la cascada fuera del oráculo; los dos de BLAKE3 contra el archivo oficial; `cargo deny` y Miri.

### Revisión experto-seguridad-cripto

- Ningún formato, primitiva ni etiqueta cambia. `Cargo.lock` solo gana dos líneas de dependencias, ningún crate.
- CRY-A02 se conserva (`VaultStore.kt:919-931`). CRY-A03 no se cumple del todo para Poly1305: RR-1.
- Fallo cerrado con un dialecto desconocido (`Crypto.kt:267`) y con la autoprueba fallida (`Nucleo.kt:57-82`).

### Revisión Ingeniero Móvil Senior

- Las dos llamadas nativas salen del hilo principal, dentro del mismo mutex y del mismo `NonCancellable` (`VaultStore.kt:919`), y en un solo bloque (`PwnedPasswords.kt:33`).
- Sin cambios de manifiesto, permisos ni componentes. `NucleoAbiScreen` no carga nada: el estado ya está fijado cuando se pinta.

### Revisión Doctor Rust PhD

- `unsafe` nuevo solo en un test (`aead.rs:717-729`), con su `SAFETY`; correcto mientras el `Drop` borre también el relleno, como dice.
- `LARGO` se comprueba al compilar y `entrada_larga` reserva sin *panic* (`autoprueba.rs:63-79`).
- RR-1: un `Drop` que borra no cubre los valores movidos. RR-3: unir *features* por una dependencia directa solo vale con una única versión del crate.

### Textos para el Abogado Digital (revisión final)

Sin textos nuevos además de los del informe de la ronda. `NUCLEO_AUTOPRUEBA` y `NUCLEO_NO_CARGA` son ciertos según el código: sin núcleo solo se borran restos de `cacheDir`, y `allowBackup` es `false`.
