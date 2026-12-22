# Revisión de la rama, parte 1, zona B

**Rango:** `0df4ac9..62814cdd`, leído en un clon. Rutas relativas a `app/src/main/java/app/seguridad/` si no se dice otra cosa.

**Qué he ejecutado:** solo un arnés de Java temporal, ya borrado, sin Gradle porque había otro en marcha. Usaba clases compiladas del árbol de trabajo (`a1faec6e` más cambios sin guardar, no `62814cdd` exacto) y la `.so` de `nucleo/target/jvm/debug`. No he ejecutado la suite, `lint`, `jvm-check` ni nada en un móvil. Lo demás sale de leer el código.

## Resumen

| Id | Severidad | Hallazgo | Sitio |
|---|---|---|---|
| RBB-1 | **Importante** | «Cifrar texto» solo captura `CryptoFailure`: un `INTERNO` cierra la app | `ui/screens/SecurityToolsScreen.kt:314` |
| RBB-2 | Menor | Crear la bóveda: un `INTERNO` al releerla deja la clave de datos sin borrar y dice que no se creó, con el archivo ya escrito | `vault/VaultStore.kt:602` y `:685-690` |
| RBB-3 | Menor | Un `INTERNO` se cuenta como «adjunto dañado» o «No es para ti o está dañado» | `vault/Attachments.kt:171-173`, `crypto/pk/FileMessage.kt:345-350` |
| RBB-4 | Menor | Un `INTERNO` al calcular el SHA-1 dice «Revisa la conexión» | `ui/screens/SecurityToolsScreen.kt:1047`, `health/LeakResults.kt:174` y `:223` |
| RBB-5 | Info | Comentarios que ya no son ciertos | `crypto/Crypto.kt`, `crypto/KdfLock.kt`, `nucleo/NucleoNativo.kt:124`, `nucleo/NucleoTexts.kt:19-22` |
| RBB-6 | Info | README: puertas y APK «de la parte 1», incompatibles con el PR único | `README.md:554-563` |

No hay críticos. **No conozco ningún dato de entrada que provoque un `INTERNO`:** hace falta un pánico del núcleo. RBB-1 a RBB-4 son la última defensa, no fallos que se vean hoy.

## Foco del director (R14-16): `INTERNO` en cada `catch (e: CryptoFailure)`

`Nucleo.traducir` deja pasar `INTERNO` y `BLOQUEADA` como `NucleoException`, una `RuntimeException`. En la app solo llegan al núcleo:
- `aead`, `argon2id` y `rawKeyHkdf`;
- el SHA-1 de «¿Filtrada?»;
- la autoprueba y la versión.

HPKE, Ed25519 y X-Wing (tarjetas, mensajes y firmas) y toda «Importar de otra app» siguen en Bouncy Castle. De `crypto/pk`, solo los registros de `FileMessage` usan el núcleo.

Son **32 `catch`**: 8 con un `catch` general detrás y 24 sin él.

### Con `catch` general detrás (8): correctos

| Sitio | Con `INTERNO` |
|---|---|
| `AppContainer.kt:943` | `VAULT_FAILED`, «No se pudo hacer. Inténtalo de nuevo.» |
| `crypto/pk/Message.kt:315` (`bouncy`) | No se alcanza: dentro solo hay Bouncy Castle |
| `ui/screens/ImportScreen.kt:411` | No se alcanza: exportar copia bytes ya cifrados |
| `ui/screens/SecurityToolsScreen.kt:712` (descifrar archivo) | «No se pudo leer el archivo.»; clave borrada y temporal eliminado |
| `ui/screens/VaultAttachments.kt:106` | La pantalla está bien, pero el texto le llega ya cambiado: **RBB-3** |
| `ui/screens/VaultBackup.kt:201` | «No se pudo importar la copia» |
| `ui/screens/VaultScreen.kt:476` | «No se pudo abrir la bóveda», nunca «Contraseña incorrecta» |
| `vault/BackupCheckSession.kt:131` | «No se pudo comprobar la copia» |

### Sin `catch` general detrás (24)

| Sitio | Con `INTERNO` | Resultado |
|---|---|---|
| `AppContainer.kt:1131` (`copyRefusal`) | Pasa, y `runMarked` lo captura: `VAULT_FAILED`. La bóveda a medias se quita (`newVault`, `catch Throwable`) | Bien |
| `AppContainer.kt:1138` (`masterRefusal`) | Pasa a `runMarked`: `VAULT_FAILED`. No borra nada | Bien |
| `crypto/pk/Card.kt:179`, `:183`, `:191` | Base64, Base45 y análisis de la tarjeta | No se alcanza |
| `crypto/pk/FileMessage.kt:328` | Solo lee 5 bytes | No se alcanza |
| `crypto/pk/Message.kt:193`, `:198` | Base64 y cabecera | No se alcanza |
| `crypto/pk/Received.kt:88` | Base64 | No se alcanza |
| `imports/ImportKdf.kt:93` | `checkSane`, Kotlin puro | No se alcanza |
| `imports/ImportKdf.kt:140` | `passwordUtf8`, Kotlin puro | No se alcanza |
| `imports/ImportKdf.kt:227` | GCM de Bouncy Castle | No se alcanza (revisar en la parte 5) |
| `ui/screens/SecurityToolsScreen.kt:314` | Nadie lo captura | **Falla: RBB-1** |
| `vault/Backup.kt:95` | Solo analiza JSON | No se alcanza |
| `vault/Contacts.kt:265`, `:275` | Claves con Bouncy Castle | No se alcanza (revisar cuando `pk/` pase a Rust) |
| `vault/ContactsView.kt:239` | Lo mismo | No se alcanza (lo mismo) |
| `vault/Vault.kt:238` (`openAny`) | Sale del bucle: no prueba otra versión ni acaba en `CryptoFailure()`. `unlock` borra la KEK en su `finally` | Bien |
| `vault/Vault.kt:511` (`authenticated`) | Sale: no se toma por una huella caducada y la huella se conserva | Bien |
| `vault/Vault.kt:613` (volver a envolver) | Sale; KEK borrada en `wrap` y DEK en `unlockLocked` o `replace` | Bien |
| `vault/VaultStore.kt:479` (`load`) | Solo analiza JSON: un fallo del núcleo no aparta la bóveda | No se alcanza |
| `vault/VaultStore.kt:602` (`commit`) | Sale sin borrar `key` | **Falla: RBB-2** |
| `vault/VaultStore.kt:947` | Sale, sin decir «los datos no se leen» | Bien |
| `vault/VaultStore.kt:958` | Sale; borra la clave el `catch Throwable` de `unlockWithKey` (`:886`), y el texto es `BIOMETRIC_UNLOCK_FAILED` | Bien |

**Conclusión:** ninguno acaba en «Contraseña incorrecta o datos dañados». Fallan dos: `SecurityToolsScreen.kt:314` y `VaultStore.kt:602`.

El problema contrario está fuera de esa lista: `catch` generales que cambian el `INTERNO` por una causa falsa (RBB-3 y RBB-4). También he comprobado que sus pantallas capturan `Exception` en guardar, borrar, cambiar la maestra, confirmarla y cifrar para un contacto.

## Hallazgos

### [Importante] RBB-1. «Cifrar texto»: un fallo interno cierra la app
- **Dónde:** `ui/screens/SecurityToolsScreen.kt:300-326` (`TextCryptoViewModel.run`), con el `catch` en `:314`.
- **Escenario:** se cifra o descifra un `SG1:` y el núcleo devuelve `INTERNO`. La excepción sale de `viewModelScope.launch` sin nadie que la capture y Android cierra la app. Se pierde el texto escrito, que puede ser una semilla. El `finally` sí borra `secret` antes, y `encryptText` y `decryptText` borran su clave: no queda ninguna de esas claves sin borrar.
- **Por qué importa:** es la única pantalla que llama al núcleo sin `catch` general. Contradice la §7.2 del diseño, el KDoc de `NUCLEO_INTERNO` («No screen shows it: they catch the exception…») y N-3 de la revisión de la 1.8.
- **Reproducido en parte:** sin la `.so`, `encryptText` lanza `NucleoException: INTERNO`, que no es `CryptoFailure`. El cierre se deduce del código; no lo he visto en un móvil.
- **Arreglo:** detrás del `catch` actual, `catch (e: CancellationException) { throw e }` y `catch (e: Exception)` con un texto fijo, por ejemplo «No se pudo cifrar el texto.» o «No se pudo descifrar el texto.», según `encryptNow` y solo si `s.isCurrent(run)`. Sin conectar `NUCLEO_INTERNO`. Añadir un test de fuente en `PlatformSourcesTest`.
- **Al lado:** `SIN_MEMORIA` en `aead` da `OutOfMemoryError`, que tampoco se captura ahí. Un `OutOfMemoryError` de Bouncy Castle tampoco lo capturaba ese `catch`, así que no es un caso nuevo. Se puede cubrir en el mismo cambio con `KDF_NO_MEMORY_NOW`.

### [Menor] RBB-2. Crear la bóveda: clave sin borrar y un «no se creó» que no es cierto
- **Dónde:** `vault/VaultStore.kt:600-608` (`commit`) y `:685-690` (`createLocked`).
- **Escenario:** al crear, `commit` guarda el archivo y después lo relee, porque `createLocked` es el único que lo llama sin `read`. Solo captura `CryptoFailure` y `OutOfMemoryError`. Con un `INTERNO`:
  - `key`, la clave de datos, se queda en memoria sin borrar;
  - el estado vuelve a `NoVault` con el comentario «Nothing was written», pero el archivo está escrito;
  - la pantalla dice «No se pudo crear la bóveda».
- **Reproducido** con `beforeDecode`, que lanza `NucleoException(INTERNO)`: `create` lanza, el estado queda en `NoVault` y `vault.bin` existe. Un almacén nuevo sobre ese archivo lo carga como `Locked` y se abre con esa maestra. Que la clave no se borra se ve en el código; no lo he medido.
- **Alcance:** no se pierden datos, porque la bóveda está vacía y un segundo intento la aparta como `.bad-…`. Al añadir una bóveda, `dropVault` la quita.
- **Arreglo mínimo:** `catch (e: Exception) { key.fill(0); throw e }` en la relectura. Mejor aún: que `VaultCrypto.create` devuelva también los datos y `createLocked` los pase en `read`, como hacen las demás llamadas; así desaparece la relectura. Test con `beforeDecode` que compruebe estado y archivo.

### [Menor] RBB-3. Un fallo interno se cuenta como un dato dañado
- **Dónde:**
  - `vault/Attachments.kt:171-173`: todo pasa a «El adjunto está dañado o se ha cambiado».
  - `crypto/pk/FileMessage.kt:345-350` (`openRecord`): «No es para ti o está dañado» o «El archivo está dañado o incompleto».
- **Escenario:** con un adjunto sano y un `INTERNO`, la app dice que está dañado, y el usuario puede borrarlo.
- **Reproducido** el del adjunto: creado con el núcleo y abierto sin él, da `CryptoFailure` con ese texto. El de `openRecord` es por lectura.
- **Arreglo:** en los dos, `catch (e: NucleoException) { throw e }` antes del `catch (e: Exception)`. Las pantallas ya tienen su texto genérico («No se pudo guardar el adjunto.» y `GENERIC_OPEN_ERROR`).
- **Sin cambios:** `sealRecord` (`:334-339`) dice «No se ha podido cifrar el archivo para este contacto», que es cierto.

### [Menor] RBB-4. «Revisa la conexión» cuando falla el núcleo
- **Dónde:** `ui/screens/SecurityToolsScreen.kt:1047-1048`; `health/LeakResults.kt:174`, con el texto en `:223`.
- **Escenario:** desde la 1.8 el SHA-1 lo calcula el núcleo dentro de `PwnedPasswords.times`. Un `INTERNO` ocurre antes de usar la red, pero el texto culpa a la conexión. La primera frase es cierta y la segunda no. No reproducido.
- **Arreglo:** para `NucleoException`, «No se pudo comprobar.» y «No se pudo completar la comprobación (x de y).», sin la segunda frase.

### [Info] RBB-5. Comentarios que ya no son ciertos
- `crypto/Crypto.kt:53-58`: «Bouncy Castle's Argon2 takes memoryKiB of the heap».
- `crypto/Crypto.kt:83`: «Argon2id takes Clavero's own heap». La memoria ya es nativa, y ese es el motivo que se da para no decir «cierra otras apps». El Abogado y el director pueden mirar si sigue valiendo; el texto visible no es falso.
- `crypto/KdfLock.kt:17` («run out of heap») y `:54-55` («Bouncy Castle's derivations cannot be interrupted»): ya solo valen para importar de otra app.
- `nucleo/NucleoNativo.kt:124`: «case 0 to 18». Son 21 casos, de 0 a 20 (`nucleo/src/prim/autoprueba.rs:40`).
- `nucleo/NucleoTexts.kt:19-22`: falso mientras siga abierto RBB-1.

### [Info] RBB-6. README, pruebas de la parte 1
En `62814cdd`, `README.md:554-563` habla de «puerta del PR de la parte 1» y del «APK firmado desde `main`» en la parte 1, que ya no existen con el PR único. **Se está arreglando:** hay un cambio sin guardar en el árbol de trabajo. Solo falta comprobar que entra. Hay también cambios sin guardar en `PkActionsScreen.kt` y `VaultOrganize.kt`, donde estaba el patrón de TalkBack de RB-3; no los he revisado.

## Costuras comprobadas sin hallazgos

- **Arranque:** sin núcleo o con la autoprueba fallida no se crea el contenedor. `Nucleo.llamar` pasa siempre por `cargar()`: ninguna operación empieza sin autoprueba.
- **Hilos:** todas las llamadas a `aead` y `argon2id` van fuera del hilo principal. `KdfLock` cubre el Argon2id de la bóveda, las copias, los textos y los archivos.
- **Copia `seguridad-antes-de-3-0-`:**
  - guardar, cambiar la maestra e importar esperan a que se haga o se rechace;
  - va antes de la subida a v4;
  - un bloqueo la suelta sin guardar nada;
  - la marca es por bóveda;
  - una carpeta sin permiso pasa a la siguiente o al diálogo.
- **Datos:** hay lectura con archivos fijos de la 1.0.2, 1.1.1, 1.4.3 y 2.1.2, y el oráculo relee lo que sella Rust. Twofish y Serpent se siguen leyendo; para lo nuevo no se ofrecen y se cambian por AES-256.
- **Huella:** un `INTERNO` o la falta de memoria no la desactivan.
- **R8 y manifiesto:** se conservan `NucleoNativo` y el constructor `(int)` de `NucleoException`, el que usa JNI. `pruebaAbort` quita `MainActivity`, tiene su propio `applicationId` y su `.so` no entra en las otras variantes.
- **Licencias:** `NOTICE` y `assets/licenses/notice.txt` son idénticos.
- **Tests:** los que he leído prueban algo, y `NucleoFuenteTest` lleva controles negativos en sus comprobaciones de scrypt y del cierre sin informe. **Hueco:** ninguno cubría que un `INTERNO` llegue bien a la pantalla; por eso no salieron RBB-1 a RBB-4.
- **Pendientes ya decididos, no son hallazgos:** `README.md:52` nombra Twofish y Serpent (parte 7). La ficha y `docs/privacidad.html:25` dicen Apache-2.0 hasta publicar la 3.0. FA0-10 sigue abierta.

## Veredicto

**La zona B se puede cerrar con cambios.** RBB-1 se arregla antes de cerrar la parte. RBB-2, RBB-3 y RBB-4 entran en la misma ronda, porque fallan el criterio de R14-16 y son cambios de pocas líneas. RBB-5 y RBB-6, con ella. Después: un test por sitio, la suite completa y un repaso corto del diff.

## Revisión experto-seguridad-cripto

- Un fallo interno no se confunde con una clave incorrecta: `nucleo/Nucleo.kt` (`traducir`), `vault/Vault.kt:234-243` y `:506-514`, `ui/screens/VaultScreen.kt:476-481`.
- Las claves se borran también con `INTERNO`: `crypto/Crypto.kt:453-456` y `:499-501`, `crypto/FileCrypto.kt` (`finally` de los dos flujos), `vault/Vault.kt:428-430` y `:444-446`, `vault/VaultStore.kt:886-888`. **Excepción:** `vault/VaultStore.kt:602` (RBB-2).
- El mensaje de la excepción es solo el nombre del código, sin datos (`nucleo/Codigo.kt`), y ninguna pantalla de las revisadas lo enseña.

## Revisión Ingeniero Móvil Senior

- Excepción sin capturar en `viewModelScope`: `ui/screens/SecurityToolsScreen.kt:314` (RBB-1). Es la única que he encontrado en una pantalla que usa el núcleo.
- Estado y disco en desacuerdo: `vault/VaultStore.kt:685-690` (RBB-2).
- El selector de cifrado es un solo control por fila, con papel de botón de opción y 48 dp de alto; la pantalla sin núcleo se desplaza dentro de las barras (`ui/NucleoAbi.kt`). TalkBack, el giro y Gboard sobre Compose 1.12 siguen sin probarse en un móvil.

## Revisión Doctor Rust PhD

- El puente traduce los códigos en un solo sitio y no pasa frases (`nucleo/Codigo.kt`, `nucleo/Nucleo.kt`). `INTERNO` llega a Kotlin como excepción, con `panic = "unwind"` fijado y una guarda contra `abort` (`NucleoFuenteTest.laGuardaDeAbortEstaEnLaRaiz`).
- El contrato «un pánico no cierra la app» se cumple en el puente y se rompe en un llamante (RBB-1).
- No he revisado `nucleo/` por dentro (zona A) ni ejecutado `cargo`.

## Textos para el Abogado Digital (revisión final)

1. RBB-1, textos nuevos: «No se pudo cifrar el texto.» y «No se pudo descifrar el texto.»
2. RBB-4: «No se pudo comprobar.» y «No se pudo completar la comprobación (x de y).» para un fallo que no es de la conexión.
3. RBB-3: sin textos nuevos. Un fallo interno deja de decir que el adjunto o el archivo recibido están dañados.
4. `NUCLEO_INTERNO` sigue sin mostrarse, para la parte 3 (R14-16).
5. `KDF_OUT_OF_MEMORY` y `KDF_NO_MEMORY_NOW`: «Cierra Clavero del todo…» se escribió cuando la memoria salía del montón de Java. No es falso; el Abogado decide si debe hablar también de otras apps abiertas.
6. `README.md:554-563` (RBB-6), cuando entre su arreglo.
