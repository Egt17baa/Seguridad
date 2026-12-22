# El director: la tarea 1.8, P-1 y P-2, los diez rulings, los cierres de la auditoría, el encargo de la 1.8 bis y el orden de lo que queda

Fecha: 22-12-2026. Rama `ccr-ad702c64-hbv0n0`, leída en `2b7242f`. El código de la 1.8 es `7345db1..c7a01fe`. Trabajo en solo lectura: no he cambiado, confirmado ni subido nada.

Formato de las decisiones: «Ruling: qué — por qué — coste si es un error». Se llaman R8-1 a R8-22.

## 0. Resumen

**La 1.8 está bien hecha y se aprueba, con una ronda de arreglos antes de la 1.8 bis.** No hay ningún Crítico. Tres cosas pesan:

- **R-C no está cerrado del todo.** Ningún vector de respuesta conocida del lado de Rust pasa de 114 bytes. En arm64, el camino de varios bloques de AES (8 bloques, 128 bytes) y el de ChaCha20 (8 bloques, 512 bytes) no los ha ejecutado ningún test del proyecto, ni bajo qemu ni en la autoprueba (R8-14).
- **El texto que ve el usuario si falla la autoprueba es falso en el caso que la autoprueba busca.** Además manda reinstalar una app cuya desinstalación borra la bóveda (R8-5).
- **P-1 se arregla ahora.** Es un resto del hilo principal que contradice la §7.2 del diseño, y una falta de memoria en ese punto cierra la app (R8-1).

| Id | Asunto | Decisión |
|---|---|---|
| R8-1 | P-1, `authenticated` en el hilo principal | Se arregla ahora, en la ronda de la 1.8, en `VaultStore.unlockWithKeyLocked` |
| R8-2 | P-2, `sha1HexChars` en el hilo principal | Se arregla ahora, dentro de `PwnedPasswords.times` |
| R8-3 | Cómo se vigila la regla del hilo | Test de fuente ahora; la guarda en ejecución, con la fachada `suspend` |
| R8-4 | RP-1, `runBlocking` al arrancar | Aprobado, con dos condiciones |
| R8-5 | RP-2, `NUCLEO_NO_CARGA` si falla la autoprueba | Aprobado con cambio: texto propio |
| R8-6 | RP-3, tests de Bouncy Castle a `imports/` | Aprobado |
| R8-7 | RP-4, el crate propio a `opt-level = 3` en *dev* | Aprobado |
| R8-8 | RP-5, test de la sonda en 32 bits | Aprobado, con una nota para R-15 |
| R8-9 | RP-6, `black_box` en `sondear` | Aprobado, con una nota |
| R8-10 | RP-7, `cascadeKey` sin llamantes | Aprobado con cambio: sale de `main` y va a los tests, con un test que lo ata |
| R8-11 | RP-8, `dialect` con `@Suppress` | Aprobado con cambio: sin `@Suppress`, con una guarda |
| R8-12 | RP-9, `outOfMemoryAsFailure` a los tests | Aprobado |
| R8-13 | RP-10, vectores del oráculo | Aprobado |
| R8-14 | Cierre de R-C | Cumplido con una condición: vectores largos |
| R8-15 | La autoprueba llama a scrypt | R-15 y el inventario de FA0-10 lo dicen |
| R8-16 | Cierre de AD-07 | Cumplido; queda una cita a un archivo que no existe |
| R8-17 | Cierre de AD-16 | Cumplido |
| R8-18 | Cierre de AD-20 | Cumplido con una condición: un recurso v4 fijo; riesgo con nombre R-22 |
| R8-19 | Encargo de la 1.8 bis | §5 |
| R8-20 | El aviso de la Cascada | Una frase en «Cifrar texto», dos en «Cifrar archivo» |
| R8-21 | El orden | Sigue valiendo, con la ronda de la 1.8 delante y el emulador empezado ya |
| R8-22 | Cierre de la ronda | Sin otra vuelta por el director si el repaso no trae Importantes |

## 1. Lo que he leído y lo que he comprobado

**Leído:**
- `CLAUDE.md`.
- El plan de la parte 1: restricciones, foco y tareas 1.6 y 1.8 a 1.10.
- `progress.md`, «Parte 1» entera.
- `auditoria-director-3.0-hasta-1.5.md` y `director-1.7-y-plan.md`.
- `tarea-1.8-informe.md`.
- Las skills `experto-seguridad-cripto`, `desarrollo-movil-senior`, `doctor-rust` y `seguridad-cripto-rust`.

**Comprobado en el código:**
- El diff de `Crypto.kt`, `Hashes.kt`, `SeguridadApp.kt`, `Nucleo.kt`, `NucleoNativo.kt`, `ImportKdf.kt`, `nucleo/Cargo.toml`, `jni.rs`, `aead.rs`, `kdf.rs`, `resumen.rs` y `build-apk.yml`.
- `autoprueba.rs` entero.
- `VaultStore.kt:100-200` y `:840-1010`, `Vault.kt:454-538`, `PwnedPasswords.kt`.
- `SecurityToolsScreen.kt` en los puntos del selector, y `CipherSessions.kt`.
- `CryptoInventarioTest.kt` y `DatosAnterioresPorRustTest.kt`.
- El código de `aes` 0.9.4, `chacha20` 0.10.2 y `polyval` 0.7.3 en el registro de cargo.

**No ejecutado:** ninguna suite ni `cargo`. Los resultados son los del informe y la CI #161, en verde según el registro. No he leído los tests nuevos línea a línea: eso es del revisor.

## 2. P-1 y P-2

### P-1: `VaultCrypto.authenticated` en el hilo principal

Hechos, leídos en el código:

- `unlockWithKeyLocked` llama a `VaultCrypto.authenticated(v, key)` en el hilo del llamante (`VaultStore.kt:916`). El llamante es `rememberCoroutineScope()` de `UnlockVault` (`VaultScreen.kt:439`, `:455`), es decir, el hilo principal.
- La llamada abre con AES-GCM el bloque entero de la bóveda (`Vault.kt:508-516`).
- Tres líneas más abajo, `read` y `write` ya van en `withContext(compute)` (`VaultStore.kt:931-940`).
- La §7.2 del diseño dice «ninguna llamada nativa corre en el hilo principal» (`…-nucleo-rust-design.md:214`; I-2, `:453`). La revisión de la rama de la 2.0 ya pedía «nothing of it on the caller's thread» (`VaultStore.kt:629-630`).
- Esa línea queda fuera del `try` que convierte la falta de memoria en `VAULT_NO_MEMORY` (`VaultStore.kt:925-943`). `launchUnlockWithKey` solo captura `Exception` (`VaultStore.kt:135-154`).
- Consecuencia: un `OutOfMemoryError` ahí cierra la app. Con Rust es más fácil que antes, porque `aead` reserva en memoria nativa la copia de la entrada y la salida, y su falta se traduce a `OutOfMemoryError` (`Nucleo.kt:153`).

**R8-1.** Ruling: se arregla **ahora**, en la ronda de la 1.8, en su propio commit, dentro de `unlockWithKeyLocked`. `authenticated` pasa a `withContext(compute)` y su falta de memoria da `CryptoFailure(VAULT_NO_MEMORY)` — porque contradice el diseño y una regla ya escrita, la 1.8 es la primera tarea que pasa la clave de la bóveda por el puente, el arreglo son unas líneas junto a un patrón que ya está al lado, y los menores no se aplazan — coste si es un error: una regresión en el desbloqueo con huella (una clave sin borrar, o un veredicto de huella caducada donde no toca), que cubren los tests de abajo y los que ya hay (BOV-3, CRY-A02, R-7, RT-21 c, i-6). Si no se arregla: tirones de hasta cientos de milisegundos con bóvedas grandes y un cierre de la app por falta de memoria justo tras la huella.

Lo que hay que cuidar:

1. **El mutex y `NonCancellable`.** No cambian. El salto ocurre dentro de `mutex.withLock { withContext(NonCancellable) { … } }` (`VaultStore.kt:884`), como los de `read` y `write`. No se toma `KdfLock`: aquí no se deriva.
2. **El orden de los cinco rechazos** del KDoc (`VaultStore.kt:866-872`) no cambia: archivo no admitido, subida pendiente, regla de los 7 días y reloj, clave que no autentica, datos que no se decodifican. La regla de acceso sigue yendo antes de usar la clave.
3. **Un cambio de bóveda durante el salto.** Hoy no puede ocurrir entre `active()` (`:900`) y el veredicto, porque todo corre seguido en el hilo principal. Con el salto, sí. Por eso, al volver de `authenticated` y **antes** de lanzar `StaleBiometricKey`, se repite `if (!active()) return false.also { key.fill(0) }`. Sin esa línea, una huella que contesta tras un cambio de bóveda podría apagar la huella de una bóveda que ya no se enseña, y i-6 pide que nada de ella tenga efecto.
4. **La época del bloqueo.** `since` se sigue tomando antes del mutex (`:879`) y la comprueban `opened` y `commit` bajo `synchronized(opening)`. No hace falta nada nuevo: un bloqueo durante el salto deja la bóveda cerrada y la clave borrada, como ya pasa con un bloqueo durante `read`.
5. **La falta de memoria no es una huella caducada.** Da `VAULT_NO_MEMORY`, con la clave borrada y la huella conservada (RT-21 c). Nunca `StaleBiometricKey`.
6. **No se unen `authenticated` y `read` en un solo descifrado.** Distinguen «la clave no autentica» de «autentica y no se decodifica» (R-7, CRY-A02). Descifrar una sola vez es una mejora para la parte que lleve el formato a Rust.

Tests que pido:

- uno de fuente: `VaultCrypto.authenticated(` aparece una vez en `VaultStore.kt` y dentro de `withContext(compute)`;
- la falta de memoria en ese punto, con `probarReservaFalla`: `VAULT_NO_MEMORY`, bóveda cerrada, clave a cero y `onWrongKey` sin llamar;
- un cambio de bóveda durante `authenticated` con una clave que no autentica: vuelve sin lanzar, no escribe nada y no llama a `onWrongKey`;
- un bloqueo durante `authenticated`: queda cerrada y con la clave borrada.

### P-2: `sha1HexChars` en el hilo principal

`PwnedPasswords.times` calcula el resumen antes de su `withContext(Dispatchers.IO)` (`PwnedPasswords.kt:28-30`). «¿Filtrada?» lo llama desde `viewModelScope` (`SecurityToolsScreen.kt:1024-1026`). «Salud» ya llega desde `Dispatchers.IO`.

**R8-2.** Ruling: se arregla **ahora**, en la misma ronda, **dentro de `PwnedPasswords.times`** y no en la pantalla. Toda la función va en un solo `withContext(Dispatchers.IO)`, con el `sha1HexChars`, la petición y el `finally` que borra el resumen dentro del mismo bloque — porque es la misma regla que P-1, arreglarlo en `times` cubre a los dos llamantes y a los que vengan, y son microsegundos de trabajo pero una llamada nativa con la contraseña en el hilo principal — coste si es un error: ninguno; un cambio de hilo más en una operación que ya espera a la red.

Lo que hay que cuidar:

1. **El resumen no cruza la frontera del `withContext`.** Si se calculara en un `withContext` propio y se devolviera, un llamante cancelado lo dejaría sin borrar. Dentro de un solo bloque nace y se borra en el mismo sitio (CIFRADO-1).
2. **El llamante borra `pw` en su `finally`** (`SecurityToolsScreen.kt:1036-1037`). `withContext` no vuelve hasta que su bloque termina, así que el núcleo nunca lee un array ya borrado.
3. El `withContext(Dispatchers.IO)` interior deja de hacer falta.

Test: uno de fuente, que en `PwnedPasswords.kt` la llamada a `sha1HexChars(` quede dentro del `withContext(Dispatchers.IO)`.

**R8-3.** Ruling: los dos tests de fuente van en `CryptoInventarioTest`, junto a los de AD-07 y AD-16. Una guarda en ejecución (`Nucleo.llamar` rechazando el hilo principal) **no** entra ahora: se decide cuando la fachada pase a funciones `suspend` sobre su propio *dispatcher* (§7.2) — porque una guarda que lanza en *release* convierte un sitio olvidado en un fallo ante el usuario, y `onAndroidMainThread` (`KdfLock.kt:81`) usa reflexión, cara para llamar en cada trozo de un archivo — coste si es un error: un llamante nuevo en el hilo principal que el test de fuente no vea, hasta la revisión de la parte que lo traiga.

## 3. Los diez rulings propuestos

**R8-4 (RP-1, la autoprueba con `runBlocking(Dispatchers.Default)`).** Ruling: **aprobado**, con dos condiciones — porque nada puede crearse antes de saber si el núcleo vale, `SeguridadApp.onCreate` ya espera así a los ajustes (`SeguridadApp.kt:94-97`), y hacer el arranque asíncrono obligaría a rehacer la creación perezosa del contenedor y cada `if (!nucleoListo)` de `MainActivity`. No hay riesgo de bloqueo mutuo: `Nucleo.cargar` solo toma su propio cerrojo y no necesita el hilo principal. `System.loadLibrary` pasa a llamarse desde un hilo de `Default`; `JNI_OnLoad` sigue viendo las clases de la app, porque el cargador sale de la clase que llama, no del hilo — coste si es un error: unos milisegundos más de arranque en frío.

Condiciones:
1. La 1.9 mide `autoprueba` en *release*, con un banco en `nucleo/benches/`. Si pasa de 50 ms en la máquina de referencia, vuelve al director.
2. El emulador del cierre de la 1.6 (FA0-08) es la primera vez que esta carga corre en ART con R8. Hasta entonces, «arranca en ART» no está probado.

**R8-5 (RP-2, un fallo de la autoprueba enseña `NUCLEO_NO_CARGA`).** Ruling: **aprobado con cambio**. `NUCLEO_INTERNO` no encaja, de acuerdo. `NUCLEO_NO_CARGA` tampoco: la autoprueba fallida tiene su propio texto, y el estado de la carga distingue «no carga» de «la autoprueba falló».

Por qué:
- El caso que R-C busca es un *backend* que da otros bytes en ese procesador. Ahí la copia instalada no está «incompleta o dañada» (`NucleoTexts.kt:17`), y reinstalar no arregla nada. La regla de veracidad no deja afirmar algo falso sobre el código.
- «Vuelve a instalarla» puede acabar en una desinstalación, que borra la bóveda (`allowBackup="false"`, `AndroidManifest.xml:14`).
- Android no deja volver a la versión anterior sin desinstalar. Quien actualice a la 3.0 y vea esta pantalla solo conserva su bóveda si **no** desinstala.
- Dato del código: en Rust todo fallo de un caso es `INTERNO`, también la falta de memoria. El comentario de `Nucleo.kt:59` se ajusta.

Coste si es un error: un texto y un estado más para un caso que no debería darse nunca. Si no se hace y se da: una bóveda perdida por seguir la instrucción de la app.

Cómo:
- `Nucleo` guarda por qué no está listo (cargado, no carga, autoprueba fallida). `decidirCarga` ya distingue las dos ramas (`Nucleo.kt:54-66`).
- `textoSinNucleo` (`NucleoTexts.kt:23-24`) recibe ese estado, y `NucleoAbiScreen` (`NucleoAbi.kt:32`) lo enseña.
- Tests: `AutopruebaTest.siFallaNadaPasaPorElNucleo` comprueba además el texto; el test de textos fija la constante.

Texto provisional, para el Abogado (constante propuesta `NUCLEO_AUTOPRUEBA`):

> «Clavero comprueba su cifrado cada vez que arranca, y en este móvil la comprobación ha fallado. Por eso no se abre: no ha tocado tu bóveda, tus copias ni tus ajustes. No desinstales Clavero: al desinstalarlo se borra la bóveda de este móvil. Cierra la app del todo y ábrela otra vez; si sigue igual, instala encima una versión más nueva cuando la haya.»

En el mismo commit, `NUCLEO_NO_CARGA` gana la misma cautela, también provisional: «Esta copia de Clavero está incompleta o dañada. Vuelve a instalarla encima, sin desinstalarla antes: al desinstalarla se borra la bóveda de este móvil.» Es el mismo riesgo en un texto que ya vuelve al Abogado al final (`NucleoTexts.kt:5`).

**R8-6 (RP-3, los tests de los hechos de Bouncy Castle a `imports/ImportGcmTest`).** Ruling: **aprobado** — los importadores siguen con Bouncy Castle hasta la parte 5, y el `blockGcm` privado conserva el borrado (`ImportKdf.kt:267-284`) — coste si es un error: ninguno; en la parte 5 se van con él.

**R8-7 (RP-4, `[profile.dev.package.clavero_nucleo] opt-level = 3`).** Ruling: **aprobado**, como desvío de I-1 más allá del `"*"` del plan — porque la medida lo justifica (`StreamingMemoryTest`, de 222 s a 6 s), `debug-assertions` y `overflow-checks` siguen como en *dev*, y el binario de los tests se parece más al publicado (AD-03) — coste si es un error: compilaciones de prueba algo más lentas y peor depuración paso a paso del núcleo.

**R8-8 (RP-5, el test de la sonda en 32 bits).** Ruling: **aprobado** — `isize::MAX` en 32 bits son 2 GiB − 1, que qemu concede, y no existe un `Layout` mayor (`kdf.rs:697`) — coste si es un error: en armv7 ningún test vería que la sonda deja de sondear. Nota: esa falta entra en la decisión de R-15, antes de la parte 5.

**R8-9 (RP-6, `black_box` en `sondear`).** Ruling: **aprobado**. Es el hallazgo que justifica R-C por sí solo: la sonda de la 1.5 no hacía nada en el APK — coste si es un error: ninguno hoy, porque scrypt no tiene llamante con secretos. Nota: la documentación de `core::hint::black_box` dice que es «el mejor esfuerzo» y que no se puede depender de él para la corrección. Lo que sostiene la sonda es el test en *release* de la CI en 64 bits (x86_64 y aarch64, `build-apk.yml:384-397`), no la función. El comentario de `kdf.rs:277-279` lo dice con esas palabras.

**R8-10 (RP-7, `cascadeKey` sin llamantes en `main`).** Ruling: **aprobado con cambio**: `cascadeKey` sale de `main` y pasa a los tests, como `outOfMemoryAsFailure` en RP-9, con un test que la ata a lo que hace el núcleo.

- Por qué: en `main` nadie la llama (`Crypto.kt:245-246`). Una fórmula de claves que el código de producción no usa puede separarse de la real sin que nada falle. El único test que la usa solo comprueba que dos capas dan claves distintas (`SeedCryptoTest.kt:78-84`).
- El test que pido: por la fachada, `aead(CASCADE, cifrar)` da lo mismo que AES, Twofish y Serpent en ese orden, cada capa con su `cascadeKey`, y al revés para abrir. Es un diferencial de la cascada de Rust que no depende del oráculo.
- `CASCADE_LAYERS` se queda en `main`: lo usa `Aead.overhead`. El KDoc de `aead` ya dice las etiquetas.
- Es un desvío del plan, que nombraba `cascadeKey` entre las firmas que no cambian. Se apunta.
- Coste si es un error: ninguno; es `internal`.

**R8-11 (RP-8, `dialect` con `@Suppress("UNUSED_PARAMETER")`).** Ruling: **aprobado con cambio**: la firma no cambia, pero el `@Suppress` se quita y el parámetro se usa en una guarda, `check(dialect == Dialect.SEGURIDAD)`, con su test.

- Por qué: suprimir un aviso nuevo de Kotlin es lo que el Ruling de la BOM prohibió (`progress.md:126`).
- Además, hoy `aead` ignora el dialecto. Si un día hubiera otro, la cascada usaría las etiquetas `seguridad-cascade-…` sin avisar. Con la guarda, falla cerrado.
- `AppNameTest.kt:170` ya fija que solo existe `SEGURIDAD`.
- Coste si es un error: una comparación por llamada.

**R8-12 (RP-9, `outOfMemoryAsFailure` a los tests).** Ruling: **aprobado** — la memoria grande de Argon2 es ahora nativa y su falta llega como `SIN_MEMORIA`, que `Nucleo.traducir` convierte en el mismo texto (`Nucleo.kt:153`) — coste si es un error: un `OutOfMemoryError` de la JVM dentro de una derivación (un array de 32 bytes) ya no se traduciría; es despreciable.

**R8-13 (RP-10, los vectores de Twofish, Serpent, Camellia y la cascada salen del oráculo).** Ruling: **aprobado** — no hay vectores oficiales de esos cifrados en GCM, los bloques sí tienen los suyos (`aead.rs`, `ecb_vectores_oficiales`), y los del oráculo se comprobaron aparte — coste si es un error: un fallo compartido entre el oráculo y esa comprobación aparte, que también habría estado en todo lo cifrado desde la 1.0.

## 4. Los cierres de la auditoría

### R-C

Lo entregado cumple la letra: 19 casos, uno por primitiva, las dos direcciones y la etiqueta cambiada en cada AEAD (`autoprueba.rs:203-305`). Corre una vez tras cargar; si falla, nada se crea (`Nucleo.kt:42-66`, `SeguridadApp.kt:62-68`). La CI prueba *release*, los *backends* por software, aarch64 y armv7 (`build-apk.yml:378-397`). Y encontró un fallo real.

Lo que falta, comprobado en el código:

- El vector más largo de un AEAD del lado de Rust tiene **114 bytes** (`aead.rs:447-467`; los demás, 100 o menos; `autoprueba.rs:150-170`).
- En arm64, `aes` procesa de 8 en 8 bloques (`aes-0.9.4/src/backends/aarch64_aes.rs:17`): su camino en paralelo empieza en 128 bytes.
- `chacha20` usa NEON por defecto, de 8 en 8 bloques (`chacha20-0.10.2/src/backends/neon.rs:119`, `backends.rs:27`): empieza en 512 bytes.
- `polyval` va de 4 en 4 (`polyval-0.7.3/src/lib.rs:76`).
- Los diferenciales contra el oráculo llegan a 70 000 bytes, pero solo corren en x86_64.
- BLAKE3 solo se prueba hasta 1 023 bytes, un trozo (`resumen.rs:285-308`).

Conclusión: el código que cifra casi todos los bytes de un archivo en casi todos los móviles **no lo ha ejecutado ningún test del proyecto contra una respuesta conocida**, ni bajo qemu ni en la autoprueba.

**R8-14.** Ruling: R-C queda **cumplido con una condición**, en la ronda de la 1.8: vectores largos.

1. **En los tests de Rust**, para los seis `Alg`: una entrada de 4 099 bytes con un patrón fijo, con AAD, sellada y abierta. Se compara el SHA-256 de lo sellado con un valor fijo. Así corren en *release*, con los *backends* por software, en aarch64 y en armv7.
2. **En la autoprueba**, dos casos más (21 en total): AES-256-GCM y ChaCha20-Poly1305 con esa entrada. Son los dos con *backend* por procesador. Los otros cuatro no los tienen en su cifrado de bloque, y su GCM comparte `polyval` con el caso de AES. El coste al arrancar es de microsegundos.
3. **De dónde salen los valores:** del oráculo. Un test de Kotlin calcula lo mismo con el código de la `v2.1.2` y fija el mismo SHA-256 que la tabla de Rust. Los de AES y ChaCha20 se comprueban aparte, como hizo el implementador con los cortos.
4. **BLAKE3:** dos vectores oficiales de varios trozos en los tests de Rust, por ejemplo 2 049 y 8 193 bytes. Las longitudes se comprueban en el `test_vectors.json` oficial; las digo de memoria. A la autoprueba no va todavía: BLAKE3 no tiene llamante en la app en esta parte.

Por qué: R-C existe para cazar un *backend* que dé otros bytes, y hoy solo ejercita el camino de un bloque. Coste si es un error: unas decenas de líneas y dos casos. Si no se hace y el camino en paralelo fallara en algún procesador, la autoprueba pasaría y los archivos grandes saldrían mal cifrados.

**R8-15.** Ruling: la autoprueba es ahora un llamante de `scrypt` en cada arranque (`autoprueba.rs:183-187`: N = 16, 2 KiB, entrada vacía). La línea de R-15 en el registro y el inventario de `fa0-10-abort.md` §1 lo dicen: «salvo la autoprueba, con 2 KiB y sin ningún secreto vivo». `NucleoFuenteTest.nadieLlamaAlScryptDelNucleo` sigue valiendo para Kotlin — porque R-15 decía «ningún llamante» y el inventario de salidas por `abort` se repite en cada parte (R-D, punto 3). El `hex` de la autoprueba reserva con un `Vec` normal, también sin secretos vivos — coste si es un error: ninguno; es exactitud del registro.

### AD-07

**R8-16.** Ruling: **cumplido**. `CryptoInventarioTest.todaDerivacionPasaPorKdfLock` (`:145`) lista cada inicio de derivación con su cerrojo y falla con uno nuevo. Con él se cumple la condición (1) del Ruling de la guarda de Rust (`progress.md:122`). Queda un resto, para la ronda: el comentario de `nucleo/Cargo.toml` (hacia la línea 70) cita `director-1.5.md`, que no existe; pasa a «Ruling de la tarea 1.5, en el registro» — coste si es un error: ninguno.

Nota para la 1.8 bis: ese inventario contiene las líneas literales `encryptText(plainNow, secret, algNow, kdf)` y `encryptStream(…, secret, algNow, kdf)`. Si esas líneas cambian, el test falla.

### AD-16

**R8-17.** Ruling: **cumplido**. El mapa exacto de llamadas a `aead` por archivo, con el origen de cada *nonce* (`CryptoInventarioTest.kt:61`), y el rechazo de otros tamaños para los seis `Aead` en las dos direcciones (`:92`). Ningún formato trae *nonces* de otro tamaño: `Header.parse` lee 12, o el prefijo de 7 que `streamNonce` completa — coste si es un error: un dato antiguo con otro tamaño de *nonce* daría «Contraseña incorrecta o datos dañados». No conozco ninguno, y los recursos de la 1.0.2 a la 1.4.3 pasan.

### AD-20

Los recursos de la 1.0.2, la 1.1 y la 1.4.3 pasan por Rust (`DatosAnterioresPorRustTest.kt:51-129`). Lo de CriptoPanel sigue sin abrirse. El inventario falla con un archivo sin test.

Sobre la v4: en este proyecto, «real» significa «escrito por el código de la etiqueta», no «sacado de un móvil» (`app/src/test/resources/seguridad/README.txt`). El oráculo es ese código, fijado por su suma. Una v4 escrita por el oráculo es de la misma clase que `vault-1.4.3.json`. Para lo que cambia la 1.8, que es el cifrado, basta.

Lo que no hay es un archivo v4 **fijo**. La v4 es la bóveda de todos los usuarios de hoy, y es el único formato sin recurso.

**R8-18.** Ruling: AD-20 queda **cumplido con una condición**, en la ronda de la 1.8: se fija en `app/src/test/resources/seguridad/` una bóveda v4 y su copia `.sgbak`.

- Las escribe una sola vez el código de la `v2.1.2` (el oráculo), con datos inventados.
- Llevan el coste por defecto (64 MiB, 3 pasadas), que es el de las bóvedas reales.
- Tienen nombre, carpetas, una entrada en la papelera, historial de contraseñas y un adjunto.
- Su línea en `README.txt` dice lo que son: escritas por el código de la `v2.1.2` en la JVM, no en un móvil.
- Tienen su test por la ruta de Rust y su entrada en `cadaArchivoRealTieneSusTests`.

Por qué: un archivo fijo no depende de que el oráculo y el arnés del test estén bien a la vez; la parte 2, que lleva los formatos a Rust, lo necesita de todos modos; y la regla es no aplazar. Coste si es un error: un archivo de unos KB y un test de unos 0,2 s.

**Riesgo con nombre nuevo, R-22:** «Ninguna bóveda escrita por un APK publicado, en un móvil, ha pasado por el núcleo de Rust. La primera vez será con un APK de la 3.0. Mitigado con los diferenciales contra el código de la `v2.1.2`, la autoprueba y la copia `seguridad-antes-de-3-0-`.» No bloquea el PR de la parte 1. Es puerta de la etiqueta `v3.0.0`, por el mismo camino que la medida de arm64 (R-D, punto 6). Si el emulador del cierre de la 1.6 permite `adb root`, se intenta además sacar de él una bóveda creada por el APK publicado `v2.1.2`, con datos inventados (por comprobar).

## 5. El encargo de la 1.8 bis

**R8-19.** Ruling: el encargo es el de abajo. Va en su propio commit, «3.0, parte 1: los cifrados que se ofrecen para lo nuevo», después de la ronda de la 1.8 — porque es el Ruling del 9-12 (`progress.md:135-137`), comprobado hoy contra el código — coste si es un error: un selector con cuatro opciones en vez de seis; nada deja de leerse.

**Lo comprobado en el código, que corrige las líneas del Ruling del 9-12:**

- El selector es `AlgorithmPicker` (`SecurityToolsScreen.kt:125-141`); recorre `Aead.entries` en `:128`.
- «Cifrar texto»: `val algNow = s.alg` (`:277`), usado en `:287`; el selector, en `:442`.
- «Cifrar archivo»: `var alg by mutableStateOf(Aead.AES_256_GCM)` (`:608`), `val algNow = alg` (`:650`), usado en `:655`; el selector, en `:885`.
- El texto de la detección nombra los seis con `Aead.entries` (`:429`).
- No hay ninguna preferencia guardada. El algoritmo vive en `TextCryptoSession.alg` (`CipherSessions.kt:50-51`) y en el ViewModel de archivos, los dos en memoria. Nada de `settings/` nombra un algoritmo.
- Ningún otro sitio deja elegir algoritmo. La bóveda y los adjuntos usan AES fijo; las claves públicas, ChaCha20 fijo.
- Ningún flujo de Maestro nombra un cifrado.
- Los ViewModel de la pantalla son `private` (`:241`, `:599`): no se prueban desde la JVM; se usan tests de fuente.

**Archivos que se tocan:**

1. `tools/cipher/CipherSessions.kt`:
   - la lista ofrecida, en este orden: `AES_256_GCM`, `CHACHA20_POLY1305`, `CAMELLIA_256_GCM`, `CASCADE`;
   - la función «ofrecido o `AES_256_GCM`»;
   - el texto del aviso de la Cascada.
2. `ui/screens/SecurityToolsScreen.kt`:
   - `AlgorithmPicker` recorre la lista ofrecida, marca «ofrecido o AES» del valor que recibe, y pone el aviso bajo la Cascada;
   - en `:277` y `:650`, `algNow` sale de la función;
   - **las líneas `:287` y `:655` no cambian** (las fija `CryptoInventarioTest`);
   - el comentario de `:124` deja de decir «Every algorithm».
3. Tests nuevos, junto a `tools/cipher/CipherSessionsTest.kt`, y los de fuente donde están los de esa pantalla.

**Tests:**

1. La lista exacta y su orden. Cada elemento está en `Aead.entries`. `AES_256_GCM` está en la lista.
2. La función con los seis valores: Twofish y Serpent dan AES; los otros cuatro, ellos mismos.
3. De fuente, sobre `SecurityToolsScreen.kt`:
   - un solo `Aead.entries`, el del texto de `:429`;
   - el selector recorre la lista ofrecida;
   - las dos definiciones de `algNow` pasan por la función.
4. El texto del aviso, fijado; sale solo bajo la Cascada. `SourceTextsTest` ya le pasa las palabras prohibidas.
5. «Lo retirado se sigue leyendo», con ese nombre: un `SG1:` y un `.sgenc` de Twofish y de Serpent, con contraseña y con clave en bruto, se abren por `decryptText` y `decryptStream`, e `inspectText` los reconoce.
6. Todos los tests de lectura con los seis se quedan sin tocar (`CryptoDiferencialTest`, `AeadDiferencialTest`, `SeedCryptoTest`, `CryptoTest`, `DialectTest`).

**Lo que no se toca:**

- `crypto/` entero: el enum `Aead` (sus `id`, su orden, sus `label` y `detail`), `encryptText`, `encryptStream` y sus valores por defecto. El KDoc «Authenticated ciphers offered» (`Crypto.kt:25`) se corrige en el repaso de documentos de la 1.10.
- `nucleo/`, el oráculo y `app/src/test/resources`.
- El texto de `:429`: sigue nombrando los seis, y es cierto.
- Licencias y `NOTICE`: `twofish` y `serpent` siguen en la `.so`, para leer y para la Cascada.
- `README.md:52` y `docs/PUBLICAR.md:100`: describen la versión publicada y cambian en la parte 7. El Ruling del 9-12 decía `README:48`; hoy es la línea 52.
- La política, la ficha y la web.
- Ningún aviso ni migración: no hay nada guardado que migrar.

**R8-20.** Ruling: el aviso bajo la Cascada es «Más lenta que las demás opciones.» en «Cifrar texto», y «Más lenta que las demás opciones. Con archivos grandes puede tardar bastante.» en «Cifrar archivo». `AlgorithmPicker` recibe para cuál de las dos es — porque la segunda frase habla de archivos y el selector es común; la primera es cierta por construcción (la Cascada es AES más Twofish más Serpent) — coste si es un error: un parámetro más. Los dos textos son provisionales y van al Abogado.

**Textos para el Abogado que salen de la 1.8 bis:**
- los dos avisos;
- la frase de las notas y de «Novedades» del Ruling del 9-12;
- la confirmación de que `:429` sigue siendo cierto;
- `README.md:52`, `docs/PUBLICAR.md:100` y el capítulo del manual, para la parte 7 y el paso 7.W.

## 6. El orden de lo que queda

**R8-21.** Ruling: el orden **sigue valiendo**, con una ronda delante y el emulador empezado ya:

**ronda de la 1.8 → 1.8 bis → cierre de la 1.6 → 1.9 → 1.10 y PR.**

Por qué: nada de lo decidido hoy cambia las dependencias. La 1.8 bis no toca `crypto/` ni `nucleo/`. La 1.9 mide el código final. El cierre de la 1.6 sigue siendo la puerta del PR. Coste si es un error: reordenar tareas pequeñas.

| # | Qué | Contenido |
|---|---|---|
| 1 | **Ronda de la 1.8** | Un commit por asunto: P-1 (R8-1); P-2 y los tests de fuente (R8-2, R8-3); el texto y el estado de la autoprueba (R8-5); `cascadeKey` y `dialect` (R8-10, R8-11); los vectores largos (R8-14); el recurso v4 (R8-18); las notas de R8-9, R8-15 y R8-16; y lo que traiga el revisor |
| 2 | **1.8 bis** | §5 |
| 3 | **Cierre de la 1.6** | El emulador en la CI (R-D): FA0-10 con su control positivo, FA0-08, `zipalign -c -P 16`; Gboard y copiar y cortar, o riesgo con nombre. El mecanismo de FA0-10 vuelve al director |
| 4 | **1.9** | El plan, más: el banco de `autoprueba` (R8-4); AD-15 (el pico de memoria nativa, también con Argon2id a 128 MiB); AD-17; los seis cifrados con el desglose de la Cascada |
| 5 | **1.10 y PR** | Como en `director-1.7-y-plan.md` §E.1, fila 9; más Info-1 e Info-4 de la 1.7 ter, el KDoc de `Aead`, y R-22 en la lista de riesgos del PR |

**Lo que se puede hacer en paralelo:**

- **Ya, mientras dura la ronda de la 1.8:** la exploración del emulador en un *runner* de GitHub (si hay aceleración, si la imagen deja `adb root`). Es lo más incierto de lo que queda y solo toca `build-apk.yml`, sus *scripts* y `WorkflowHardeningTest`. Va en un árbol de trabajo aparte, y sus commits se ponen encima de la punta antes de subirlos; lo ya subido no se reescribe (RP-13). Su implementador solo ejecuta en local su clase de test, nunca una suite entera.
- **Mientras la CI del emulador corre**, el contenedor está libre: ahí cabe la 1.9 en x86_64. Los bancos no se miden con otra compilación en marcha.
- **La medida de arm64 (R-14):** un trabajo a mano en un *runner* de Linux arm64 da además los tests del núcleo en ARM de verdad, sin qemu. Que el repositorio disponga de esos *runners* está **por comprobar** con una ejecución. No es un móvil: la puerta de la etiqueta sigue.
- **El Abogado** puede leer ya los textos provisionales de R8-5 y R8-20. Es solo lectura.
- **No en paralelo:** la ronda de la 1.8 y la 1.8 bis en el mismo contenedor. Los archivos no chocan, pero las dos necesitan las suites enteras y no se ejecutan dos a la vez (`progress.md:127`). Solo si cada una tiene su máquina; entonces la ronda va primero y las suites se repiten sobre la punta unida.
- **No empieza:** la parte P, la parte 2 ni el diseño del estilo, por la parada del dueño (`progress.md:179`, `:190`).

**R8-22.** Ruling: la ronda de la 1.8 se da por aprobada si el repaso del revisor no encuentra ningún Importante y la CI lanzada a mano sobre su último commit está en verde y apuntada (R-B). Lo mismo la 1.8 bis. Si el revisor trae un Importante, o algo que choque con una decisión de este documento, vuelve al director — porque son rondas que siguen Rulings ya escritos — coste si es un error: un Importante que el repaso no vea llega a la revisión de la rama de la 1.10.

Siguen en pie: ningún APK con la 1.8 sale hasta cerrar R-C (con R8-14) y la 1.6 (R-F), y el dueño no aprueba ninguna ejecución del entorno `firma` (RP-22).

## 7. Líneas para el registro

- Ruling (director, 22-12-2026, dictamen de la 1.8, R8-1 a R8-22): la 1.8 aprobada con una ronda. P-1 y P-2 se arreglan ahora (R8-1, R8-2). RP-1, RP-3, RP-4, RP-5, RP-6, RP-9 y RP-10 aprobados; RP-2, RP-7 y RP-8 aprobados con cambio (R8-5, R8-10, R8-11). R-C cumplido con la condición de los vectores largos (R8-14). AD-07 y AD-16 cumplidos. AD-20 cumplido con un recurso v4 fijo (R8-18). Encargo de la 1.8 bis (R8-19, R8-20). Orden: ronda de la 1.8 → 1.8 bis → cierre de la 1.6 → 1.9 → 1.10 (R8-21).
- Riesgo con nombre R-22 (R8-18): el texto de arriba. Puerta de la etiqueta `v3.0.0`, no del PR.
- R-15, añadido (R8-15): «salvo la autoprueba, que llama a scrypt con 2 KiB y sin ningún secreto vivo».
- Desvío del plan (R8-10): `cascadeKey` sale de `main`.

## Revisión experto-seguridad-cripto

- **Ningún formato cambia.** `crypto/` solo cambia por dentro. Las etiquetas de HKDF siguen saliendo de `labelPrefix` para la clave en bruto (`Crypto.kt:326-327`), y las de la cascada están en el núcleo. R8-11 hace que un dialecto nuevo falle cerrado en vez de usar las etiquetas de otro.
- **Solo primitivas estándar.** `Crypto.kt` y `Hashes.kt` ya no importan Bouncy Castle ni `javax.crypto`. Nada de lo decidido añade una primitiva ni un crate.
- **La autoprueba no cubre el camino de varios bloques** (R8-14): `aead.rs:447-467` frente a `aarch64_aes.rs:17` y `neon.rs:119`. Es el hallazgo de seguridad de este dictamen; no hay evidencia de fallo, hay falta de prueba.
- **El fallo de la autoprueba falla cerrado** (`Nucleo.kt:54-66`, `:164`), pero su texto empuja a una acción que puede borrar la bóveda (R8-5). En una app de contraseñas, perder los datos también es un fallo de seguridad.
- **P-1:** la falta de memoria tras la huella cierra la app (`VaultStore.kt:916`, fuera del `try` de `:925-943`). Con R8-1 da `VAULT_NO_MEMORY` y conserva la huella. No se confunde nunca con una huella caducada (CRY-A02).
- **P-2:** el SHA-1 es el del protocolo de rangos de Have I Been Pwned, no una elección propia. El resumen completo no cruza ninguna frontera de hilo sin borrarse (R8-2).
- **Borrado:** las firmas no cambian y cada llamante sigue borrando lo suyo. La comprobación de `ZeroizeOnDrop` al compilar (`aead.rs:669-676`) es la forma correcta de fijarlo.
- **R-15** gana un llamante sin secretos (R8-15). **R-22** es nuevo (R8-18).
- **Sin comprobar por mí:** las suites y la CI; los tests nuevos línea a línea.

## Revisión Ingeniero Móvil Senior

- **Hilos:** dos llamadas nativas en el hilo principal (`VaultStore.kt:916`, `PwnedPasswords.kt:30`), contra la §7.2 del diseño. Se arreglan en el sitio que cubre a todos los llamantes (R8-1, R8-2).
- **Arranque:** `runBlocking(Dispatchers.Default)` en `Application.onCreate` (`SeguridadApp.kt:62`) es aceptable por lo que cuesta y por lo que protege. Queda por estrenar en ART con R8 (`proguard-rules.pro:17-18`): eso es FA0-08, en el emulador (R8-4).
- **Ciclo de vida:** sin núcleo, o con la autoprueba fallida, `MainActivity` solo enseña su pantalla (`MainActivity.kt:56-59`) y nada crea el contenedor. Los puntos de entrada del manifiesto son dos actividades y el `FileProvider`. `Clipboard.kt:36` ya comprueba `nucleoListo`.
- **Concurrencia de P-1:** el salto nuevo ocurre bajo el mismo mutex y el mismo `NonCancellable` que los que ya hay. Lo único nuevo es la ventana para un cambio de bóveda antes del veredicto, que se cierra repitiendo `active()` (R8-1, punto 3).
- **Estado de la 1.8 bis:** el algoritmo elegido solo vive en memoria (`CipherSessions.kt:50-51`, `SecurityToolsScreen.kt:608`). No hay migración que hacer.
- **Pruebas en dispositivo:** ninguna todavía en la 3.0. El emulador del cierre de la 1.6 es lo más incierto de lo que queda, y por eso empieza ya (R8-21).

## Revisión Doctor Rust PhD

- **Método:** el informe da `fmt`, `clippy` con `pedantic`, `cargo test` en seis configuraciones y `cargo deny` en verde, y la CI #161 lo confirma. No los he repetido.
- **`black_box`** (`kdf.rs:277-280`): correcto como arreglo, pero es del «mejor esfuerzo». La garantía es el test en *release* de la CI en 64 bits, y en armv7 no hay ninguna (R8-8, R8-9).
- **El único `unsafe` tocado** es ese; Miri de `prim::kdf` en la CI sigue siendo AD-06, en la 1.10.
- **Perfiles:** `[profile.dev.package."*"]` y el crate propio a `opt-level = 3` (`Cargo.toml:67-79`), con las aserciones de *dev*. Aprobado (R8-7).
- **La autoprueba** (`autoprueba.rs:312-325`): sin *panic*; todo fallo es `INTERNO`; la rotura de un caso solo existe con `test-rng`. Le faltan los casos de varios bloques (R8-14).
- ***Backends*:** `aes` 0.9.4 (8 bloques en aarch64), `chacha20` 0.10.2 (NEON por defecto, 8 bloques) y `polyval` 0.7.3 (4 bloques), leídos en el registro de cargo.
- **Dependencias:** ningún crate nuevo. `subtle` sigue sin usar (AD-08, 1.10).

## Textos para el Abogado Digital (revisión final)

1. **`NUCLEO_AUTOPRUEBA`**, nuevo y provisional (R8-5): el texto de arriba. Preguntas: si «al desinstalarlo se borra la bóveda de este móvil» es la forma adecuada de decirlo, y si la frase sobre instalar una versión más nueva promete algo.
2. **`NUCLEO_NO_CARGA`** con la cautela añadida (R8-5): «Vuelve a instalarla encima, sin desinstalarla antes: al desinstalarla se borra la bóveda de este móvil.»
3. **Los dos avisos de la Cascada** (R8-20).
4. **La frase de las notas y de «Novedades»** sobre los cifrados que se ofrecen (Ruling del 9-12, `progress.md:137`), y la confirmación de que el texto de la detección (`SecurityToolsScreen.kt:429`) sigue siendo cierto.
5. **Para la parte 7 y el paso 7.W:** `README.md:52`, `docs/PUBLICAR.md:100` y el capítulo del manual que nombra los cifrados.
6. **El riesgo con nombre R-22**, si llega al PR, y el añadido de R-15.
7. **La línea de `README.txt` de los recursos** sobre la bóveda v4 (R8-18): no se publica en la app, pero no debe decir «de un móvil».
8. **Ningún texto de este dictamen se publica** fuera de `docs/superpowers/handoff/`. Esta revisión la ha hecho el propio proyecto.
