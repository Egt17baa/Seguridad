# `code-review` y `security-review` de la parte 2

**Rango:** `dc15843d..1d5b925d`, sin `docs/superpowers`, el oráculo ni los datos de prueba.

**Resultado:**
- `code-review`: 0 Críticos, 0 Altos, 0 Medios, 3 Bajos y 3 Info.
- `security-review`: ninguna vulnerabilidad.

**Todo sale de leer el código.** No he compilado nada ni he ejecutado ningún test, y no he usado Gradle ni ayudantes. No he cambiado, confirmado ni publicado nada. La copia de trabajo está borrada.

Las rutas son relativas a `/home/user/Seguridad`; las de Kotlin, a `app/src/main/java/app/seguridad`.

## 1. `code-review` (nivel `high`, sin `--fix` ni `--comment`)

### CR-1 · Bajo · Un contacto guardado que deja de leerse por el NFC nuevo pierde también el aviso de claves cambiadas
- **Dónde:** `nucleo/src/pk/tarjeta.rs:161` (`is_nfc`, Unicode 18.0), `vault/Contacts.kt:120-127` (`contactCard`), `:228-233` (`checkIncomingCard`) y `:271-278` (`readableCard`).
- **Qué pasa:** R16-10 y R25-1 aceptan que una tarjeta guardada deje de leerse, porque «falla hacia el lado seguro». En `checkIncomingCard` no es así: un contacto ilegible se salta entero, también su título.
- **Escenario:**
  1. Con la 2.1.2 se guarda el contacto «X». Su nombre lleva, en un orden que Unicode 18 considera no canónico, una de las marcas nuevas (los 80 puntos de código de R25 con Java 21, más en los Android viejos).
  2. Con la 3.0, `readableCard` da `null`.
  3. Llega una tarjeta con ese nombre y otras claves. La 2.1.2 daba `CardCheck.KeysChanged`, con la huella guardada para comparar. La 3.0 da `CardCheck.New`, sin aviso.
- **Por qué es Bajo:**
  - Hace falta un nombre muy raro, y quien ataca no puede provocar la situación.
  - El contacto nuevo sale «sin verificar» y la ficha del viejo dice que no se lee.
  - Saltarse las tarjetas ilegibles ya era así en la 2.1.2. Lo nuevo es que una tarjeta que era buena pase a serlo.
- **Arreglo:** en el paso 5, comparar también `contactNameKey(entry.title)` de los contactos ilegibles y avisar sin huella («ya tienes un contacto con ese nombre cuya tarjeta no se puede leer»). El texto nuevo pasaría al Abogado. Si no, aceptarlo con un Ruling que nombre este efecto, que los Rulings del NFC que he leído no mencionan.
- De paso, `crypto/pk/Card.kt:212-213` («cualquier endurecimiento posterior se hará solo al mostrar el nombre, nunca al leerlo») necesita la excepción del NFC.

### CR-2 · Bajo · El texto que se firma o se comprueba queda en un `CharArray` sin borrar
- **Dónde:** `crypto/pk/Signatures.kt:99` (`text.toCharArray()`) y `:138` (`block.toCharArray()`).
- **Regla que incumple:** «El array de Kotlin lo pone a cero quien lo creó, en su `finally`» (`nucleo/src/jni/mod.rs:13`). `encryptMessage` sí lo hace (`crypto/pk/Message.kt:143-150`), y la versión anterior de estas dos funciones borraba sus bytes en un `finally`.
- **Escenario:** se firma un texto privado y una copia entera queda en el montón hasta que pase el recolector. El efecto es pequeño, porque el `String` original tampoco se puede borrar.
- **Arreglo:** `Nucleo.conSecreto(text.toCharArray()) { … }` en los dos sitios.
- El `token.toCharArray()` de `decryptText` (`crypto/Crypto.kt:488`) es texto cifrado y no hace falta borrarlo.

### CR-3 · Bajo · Comentarios del puente que ya no son ciertos
Los dos primeros son los que más pueden confundir, porque describen quién borra o cambia un array.

| Sitio | Dice | Es |
|---|---|---|
| `nucleo/src/jni/mod.rs:14` | `Nucleo.conSecreto` «solo lo usan los tests» | Lo usan `Crypto.kt:443` y `:489`, y `Vault.kt:257` y `:261` |
| `nucleo/NucleoPk.kt:13` | Los arrays del que llama no se cambian, salvo `ed` y `kem` de `identidadNueva` | También escriben en ellos `textoVerificar` (`ed`), `tarjetaLeer` (`ed`, `kem`), `mensajeAbrir` (`firmante`) y `contactoNuevoCifrar` (`cabeza`) |
| `nucleo/NucleoNativo.kt:164` | `romper` va de 0 a 20 | De 0 a 23: `CASOS = 24` en `nucleo/src/prim/autoprueba.rs:42` |
| `nucleo/src/error.rs:66` y `nucleo/Codigo.kt:76` | `NombreNoValido`: «vacío o demasiado largo» | No es UTF-8 o no está en NFC (`tarjeta.rs:88`, `:160`, `:162`). El largo es `DemasiadoLargo` y el vacío se admite |
| `nucleo/Codigo.kt:58` | `DEMASIADO_GRANDE`: un archivo con demasiados registros | También lo da un texto firmado demasiado largo |
| `nucleo/Codigo.kt:64` | `MARCAS_DESCONOCIDAS`: marcas de un mensaje | También, los bits sobrantes de Base64url |

**Arreglo:** corregir cada línea.

### CR-4 · Info · Código de producción que ya solo usan los tests
- `crypto/FileCrypto.kt:37`, `streamNonce`. El núcleo tiene el suyo, y `CryptoInventarioTest.kt:238` sigue comprobando el de Kotlin, que ya no protege ningún archivo.
- `crypto/pk/PkFormat.kt:43`, `pkHeader`.
- `nucleo/Nucleo.kt:98`, `hkdfSha256`, con su entrada en `NucleoNativo.kt:30`. Al ir en `RegisterNatives`, sigue en la `.so`.
- `Dialect.labelPrefix` (`crypto/Crypto.kt:18`).

**Escenario:** alguien cambia o prueba `streamNonce` creyendo que es el que sella los `.sgenc`.

**Arreglo:** pasarlos a los tests, o apuntarlos para la parte 7 y decir en cada KDoc que solo los usan los tests.

### CR-5 · Info · Función repetida en el puente
- `fn monton(kib: jlong) -> u64` está dos veces: `nucleo/src/jni/formatos.rs:65` y `nucleo/src/jni/boveda.rs:71`. Decide el tope de memoria de Argon2id, así que un cambio en una sola copia haría que la bóveda y los textos aceptaran costes distintos.
- **Arreglo:** una sola en `jni/mod.rs`, que es «lo común» según su cabecera.

### CR-6 · Info · «Nunca lanza» ya no es del todo cierto en `senderOf`
- `vault/Contacts.kt:271-278` y `:261-267` solo capturan `CryptoFailure`. Un fallo INTERNO del núcleo sale ahora como `NucleoException` (RBB-3, decidido), y con las 64 identidades ocupadas puede salir un `OutOfMemoryError`. Sin embargo, el KDoc de `senderOf` promete «nunca lanza».
- **No he encontrado un cierre de la app por esto:** los usos que he mirado terminan en un `catch (e: Exception)`.
- **Arreglo:** cambiar la frase a «nunca lanza por los datos».

### Descartado
- **Identidades sin cerrar (tope de 64):** todos los `openIdentity()` de producción van con `use` (`PkActions.kt:351`, `:376`, `:569`; `ContactsView.kt:234`, `:453`; `Contacts.kt:264`), también con una excepción o una cancelación.
- **`Identity.close()` en el hilo principal:** los cierres van dentro de esos `use`. En las pantallas de «Contactos», «Añadir contacto» y «Mi identidad» corren en `Dispatchers.Default`.
- **Núcleo en el hilo principal (I-2):** `ContactAddScreen.kt:167` y `:239`, `ContactDetailScreen.kt:87` e `IdentityScreen.kt:183` van fuera de él. `inspectText`, dentro de un `remember` (`SecurityToolsScreen.kt:451`), es solo Kotlin.
- **`catch (CryptoFailure)` sin red para `NucleoException`:** en los sitios revisados hay detrás un `catch (Exception)` (`SecurityToolsScreen.kt:322` y `:733`, `ContactAddScreen.kt:176`, `PkActions.kt:361`).
- **`KekDerive` y `EXISTING_DERIVE`:** el nombre ya no describe bien lo que hacen, pero el plan lo decidió (línea 508).
- **`decodeStrictUtf8` y `hasForbiddenNameCharacter`:** parecían código muerto, pero los usan `PkActions.kt:475` y `ContactsView.kt:314`.
- **Flujo por registros:** por lectura, correctos el archivo vacío, el múltiplo exacto de 64 KiB, el último registro corto, el contador, el `flush` y el borrado de los búferes.
- **Manejadores (`Tabla`):** no he encontrado bloqueo mutuo, uso tras soltar ni tablas anidadas al cerrar.
- **Ya decidido:** DD-1, DD-5, R16-1, R16-10 en lo que no es CR-1, R17-1, R18-1, R23-1, R25 y RBB-3.

## 2. `security-review`

La skill cargó, pero toma por su cuenta la rama entera frente a `main`. Apliqué su criterio a mano, solo sobre el rango pedido y sin los subagentes que propone, por el límite del encargo.

**Ninguna vulnerabilidad de severidad Alta o Media con confianza de 8 o más, así que no hay SR-1.**

| Zona | Qué se comprobó |
|---|---|
| Azar y nonces | Todo sale de `SecureRandom`, en el mismo orden que antes. El nonce del flujo (prefijo, contador y marca de último) no se repite y el contador falla antes de dar la vuelta |
| Autenticación | Al abrir, no sale ningún byte sin autenticar. La firma de un archivo para un contacto se comprueba al final, antes de dar el remitente. `decryptReceivedFileToTemp` borra su carpeta con cualquier fallo |
| Firmas | `verify_strict`. La firma cubre la cabecera y las dos claves del destinatario. En un texto firmado, detrás de la firma solo puede haber espacios y saltos |
| Bóveda | Las comprobaciones de coste van antes de derivar |
| Puente JNI | Longitudes comprobadas antes de copiar, manejadores validados, *panic* contenido y errores como códigos, sin datos |
| Nombres recibidos | Siguen pasando por `sanitizeReceivedName`; no se ve una salida de la carpeta |
| CI y guiones | `build-apk.yml`, `check-cabeceras.sh` y `fuzz.sh` no usan entradas de terceros. En el rango no cambian el manifiesto ni `app/build.gradle.kts` |

**Descartado:**
- **CR-1 como vulnerabilidad:** quien ataca no puede provocarla (confianza 3 de 10). Se queda como fallo de corrección.
- **CR-2:** es endurecimiento de memoria, que la skill excluye.
- **Agotar los 64 sitios:** es denegación de servicio, también excluida, y no se ha visto ninguna fuga.

## 3. Qué no se miró
- Los tests del diff, salvo búsquedas sueltas.
- Del *fuzzing*, `nucleo/fuzz/src/objetivos.rs` a partir de la tarjeta, incluidos los objetivos de mensaje, texto firmado, archivo de contacto y sobre. `nucleo/benches/medidas.rs`, solo un trozo del diff, y `Medidas.kt`, nada.
- El código interno de los crates.
- La comparación a fondo de los formatos y de la clave pública con el oráculo, que llevan los otros dos auditores.
- Nada en ejecución: ni carreras reales, ni ART, ni arm64 o armv7.

## Para `progress.md`
- `code-review` de la parte 2 (`dc15843d..1d5b925d`, nivel alto, solo lectura, sin ejecutar tests): 0 Críticos, 0 Altos, 0 Medios, 3 Bajos y 3 Info.
  - CR-1 (Bajo): un contacto que deja de leerse por el NFC de Unicode 18 se salta en `checkIncomingCard`, y se pierde el aviso de claves cambiadas. **Pide Ruling:** avisar por el título, o aceptarlo con nombre.
  - CR-2 (Bajo): `signText` y `verifySignedText` no borran su `CharArray`.
  - CR-3 (Bajo): seis comentarios del puente y de los códigos que ya no son ciertos.
  - CR-4 (Info): `streamNonce`, `pkHeader`, `Nucleo.hkdfSha256` y `labelPrefix` solo los usan los tests.
  - CR-5 (Info): `monton` repetida en `jni/formatos.rs` y `jni/boveda.rs`.
  - CR-6 (Info): el KDoc de `senderOf` dice «nunca lanza».
- `security-review` de la parte 2: ninguna vulnerabilidad con confianza de 8 o más. Criterio de la skill aplicado a mano sobre el rango, porque ella toma la rama entera.
- Textos para el Abogado Digital: solo si CR-1 se arregla con un aviso nuevo.
