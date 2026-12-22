# Auditoría de la parte 1, zona 2: la app sobre el núcleo

## Rango

`0df4ac9..07970ba2` (commit C), en un clon propio. Rutas bajo `/home/user/Seguridad/app/src/main/java/app/seguridad/`, con las líneas de C.

## Resumen

**Ningún Crítico, Alto ni Medio. Un Bajo nuevo de la rama y un Info anterior a ella, los dos reproducidos.** Por esta zona no veo nada que impida cerrar la parte 1.

- **Suite de la app sobre C:** 3 103 tests, 0 fallos, 0 errores, 0 saltados.
- **Lint sobre C:** 0 errores y 13 avisos.
- **`assembleDebug`, `checkLicense`, `checkFragmentVersion`, `checkAssets` y `checkCrateLicenses`:** en verde.
- **CI #173 (sobre C):** todos los trabajos que corren, en verde, con `prueba-abort`, `emulador` y `emulador-16k`. `build-firma`, `play-bundle` y `release-apk` salen saltados, como toca en una rama.

## Hallazgos

| ID | Gravedad | Dónde | Origen |
|---|---|---|---|
| AU2-1 | Bajo | `vault/VaultStore.kt:1849-1875` (`completeCoreLocked`) | Nuevo de la rama |
| AU2-2 | Info | `vault/VaultStore.kt:1183` (`modifyData`) y `vault/Vault.kt:659` (`changeMaster`) | Anterior: la `v2.1.3` tiene los mismos `catch` (por lectura) |

### AU2-1 · Con el disco lleno se borran adjuntos que el archivo de la bóveda todavía nombra

- **Escenario:**
  1. La bóveda es de la 2.1.x y tiene en la papelera una entrada caducada con un adjunto.
  2. Al abrirla, espera la copia `seguridad-antes-de-3-0-`. El usuario elige (exporta o sigue sin copia), o la copia automática sale bien.
  3. Fallan a la vez la marca (`onCoreCopyDone`) y el apunte (`saveBookkeeping(held)`), por ejemplo por falta de espacio.
  4. Los dos fallos se capturan, y aun así se llama a `collectGarbage()`, que borra el adjunto. El archivo en disco sigue siendo el de antes y lo nombra.
- **Efecto en la siguiente apertura:** se vuelve a pedir la copia y «Exportar una copia antes» falla. El texto dice «quítalo de su entrada para poder hacer la copia», y el usuario no puede: esa entrada caducada ya no se enseña. Solo queda «Seguir sin copia». La copia automática lee los mismos adjuntos y debería fallar igual (por lectura).
- **Por qué es Bajo:** hacen falta dos fallos de escritura seguidos y una entrada caducada con adjunto. Esa entrada ya tocaba borrarla, y antes hubo una copia o una renuncia, así que I-6 no se incumple. Con «Seguir sin copia» la bóveda queda abierta y normal.
- **Evidencia:** test temporal en `CopiaAntesDe30Test`, con `writeFile` y la marca lanzando `IOException`.
  - Con el fallo: quedan 0 adjuntos y la marca sin poner; al reabrir, vuelve a pedir la copia y `exportBeforeCore` lanza `CryptoFailure: El adjunto «adjunto.txt» falta o está dañado…`; `completeCoreCopy` funciona.
  - Control sin fallo: marca puesta, no vuelve a preguntar.
- **Intento de refutarlo:** si la marca se guarda y solo falla el apunte, no se vuelve a pedir la copia. `commit` con `mustSave = false` tiene el mismo patrón desde antes; lo nuevo es la consecuencia sobre esta copia.
- **Arreglo:** en `completeCoreLocked`, llamar a `collectGarbage()` solo si `saveBookkeeping(held)` salió bien (o si `held` es nulo). La siguiente apertura los recoge. Conviene la misma regla en `commit`. El test de arriba sirve de regresión.

### AU2-2 · Un `OutOfMemoryError` deja sin borrar una copia de la clave de datos

- **Escenario:** los dos sitios borran la clave en un `catch (e: Exception)`, que no ve un `Error`. En la 3.0, el `SIN_MEMORIA` del núcleo fuera de una derivación también llega como `OutOfMemoryError`.
- **`modifyData`:** queda en el montón una copia de la clave de datos (DEK), que `lock()` no alcanza, hasta que el recolector reutilice esa memoria.
- **`changeMaster`:** queda la clave nueva, que en ese punto no protege nada guardado. Efecto real nulo; se arregla por coherencia.
- **Por qué es Info:** hace falta leer la memoria del proceso, y el JSON descifrado ya queda en el montón como `String`, que no se puede borrar.
- **Evidencia:**
  - `modifyData`: volcado del montón de la JVM, contando la DEK. Hay 1 copia al empezar, 1 tras 5 guardados que fallan con `IllegalStateException` y **6** tras 5 que fallan con `OutOfMemoryError`.
  - `changeMaster`: clave a cero con `IllegalStateException`, sin borrar con `OutOfMemoryError`.
  - Medido en HotSpot, no en ART.
- **Relación con lo ya anotado:** es el patrón de RBB-7 en dos sitios que quedaron fuera. La nota de la parte 3 habla de lo que ven las pantallas al guardar sin memoria, no de borrar la clave.
- **Arreglo:** `catch (e: Throwable)` en los dos. En `modifyData`, `key` es una copia propia, así que borrarla no toca la bóveda abierta.

## Dónde vive hoy cada secreto

| Secreto | Montón de Java | Memoria nativa | Quién lo borra |
|---|---|---|---|
| Contraseña maestra | Texto del campo de Compose (`String`) y `CharArray` | Copia del `CharArray` y su UTF-8, solo en Rust | El `CharArray`, la pantalla en su `finally`; lo nativo, Rust. El `String` no se puede borrar |
| Clave derivada de la maestra | `ByteArray` que devuelve Argon2id | Salida y bloques de Argon2id | `wrap` y `unlock` en Kotlin; Rust lo suyo |
| Clave de datos (DEK) | `dek` de `VaultStore` y copias por operación | Copia por llamada | `lock()` y cada operación, salvo AU2-2 |
| Bóveda descifrada | Bytes del JSON, su `String` y `VaultData` | Copia de entrada y de salida del AEAD | Los bytes, `read` y `seal`; el `String` y los objetos, solo el recolector |
| Adjuntos | Claro y clave en `ByteArray`; la clave, además, en Base64 dentro de `VaultData` | Copia por llamada | `AttachmentStore` y la pantalla; el Base64 no |
| Cifrar texto y archivo | Campos y resultado, texto claro y clave | Copia por llamada | Clave y búferes, en `finally` o tras cada trozo; los `String`, no |
| Contraseña consultada en «¿Filtrada?» | `CharArray` y SHA-1 en ASCII | UTF-8 y resumen | `PwnedPasswords` en `finally`. Solo salen 5 caracteres del SHA-1 |
| Clave que suelta la huella | `ByteArray` de `Cipher.doFinal` (javax) | Fuera del núcleo | `BiometricVault` hasta entregarla; después, `unlockWithKey` |
| Identidad (X25519, Ed25519, HPKE), TOTP, SLIP-0039, importar de otras apps | Bouncy Castle y javax, sin migrar | No, salvo el AEAD de los archivos | Como en la 2.1.3 |

El núcleo reduce las copias de claves en Java, pero **no saca los secretos del montón**. No he visto ningún texto de la app, la política o el README que diga lo contrario; `docs/privacidad.html` no cambia en el rango.

## MASVS

| Grupo | Resultado |
|---|---|
| STORAGE | `allowBackup="false"` y reglas de extracción, sin cambios. AU2-1 y AU2-2 |
| CRYPTO | AES-256-GCM en bóveda y adjuntos; formatos y topes de Argon2id sin cambios |
| AUTH | La huella solo se apaga si la clave no autentica; un fallo interno o de memoria la conserva |
| NETWORK | Mismo destino y mismo prefijo de 5 caracteres |
| PLATFORM | Sin permisos ni componentes nuevos; `FLAG_SECURE` antes de dibujar, también en la pantalla sin núcleo |
| CODE | Falla cerrado si el núcleo no carga; variante de prueba separada |
| RESILIENCE | Fuera del alcance de esta zona |
| PRIVACY | Sin datos nuevos |

## Lo comprobado y cómo

**Con una orden o un test:**
- Suite, lint y comprobaciones de licencias y *assets* sobre C.
- `check-manifest.sh` sobre el APK de depuración: OK. El único exportado de más es `PreviewActivity`, que solo se permite en depuración.
- `comprobar-so.sh` sobre las tres `.so` de ese APK: OK, sin marcadores de prueba y con páginas de 16 KB.
- Los dos hallazgos, con sus controles.

**Por lectura:**
- **Costura Kotlin→Rust.** La traducción de `Nucleo.traducir` es coherente en cada llamada. `INTERNO` no se convierte en «contraseña incorrecta» ni en «dañado» en la bóveda, los adjuntos, los archivos ni la huella.
- **`comprobar` frente a `checkSane`.** Mismas cotas, mismo orden y misma regla de ¾ del montón. `checkSane` corre antes en Kotlin.
- **`replace` frente a la `v2.1.3`.** Si no llega a escribir, borra la clave y devuelve adjuntos y ajustes; si ya escribió, no finge que no lo hizo. Conserva A8 y A11. No encuentro ninguna regresión.
- **Copia `seguridad-antes-de-3-0-`.** Nada escribe ni borra antes de la copia o de la renuncia, y un bloqueo a mitad no aplica la elección. La única grieta es AU2-1.
- **Lo antiguo se sigue leyendo.** Twofish y Serpent ya no se ofrecen, pero se abren; la bóveda se lee en sus versiones 2, 3 y 4.
- **`pruebaAbort`.** Paquete propio, no depurable y con su `.so` en otra carpeta.

## Filas de security-review muestreadas

| Fila | Resultado |
|---|---|
| KDF hostil leída de un archivo | Cierta: `Crypto.kt:237` y `:381`, y `comprobar` en `nucleo/src/prim/kdf.rs:76`, en `u64` y `u128` |
| Un núcleo que no carga falla cerrado | Cierta: solo `LISTO` si carga y pasa la autoprueba; `MainActivity` no crea nada más |
| `prueba-abort` en el APK de *release* | Cierta en lo mirado: `app/build.gradle.kts:92-94` y `build-apk.yml:172`. No he compilado un *release* |

## Riesgos con nombre contrastados

- **R-14:** cierto. La bóveda y los adjuntos usan AES-256-GCM. Matiz: «Twofish-256» ya solo se abre, no se ofrece.
- **R-15:** cierto en que scrypt no tiene llamante en la app; el resto es de la zona 1.
- **R-16:** sus límites (arm64, armv7 y Android 8 a 15 sin medir) están escritos y coinciden con el registro.
- **R-11, R-22, R-23 y R-24:** no veo en la app nada que los contradiga. No he repetido sus medidas.

## Lo no comprobado

- Nada en un móvil ni en un emulador propio; para eso me apoyo en la CI #173.
- La suite entera de `jvm-check` no la he ejecutado: solo mis cuatro tests. En la CI está en verde.
- No he comparado los 13 avisos de lint con los de la base.
- No he compilado el APK de *release* ni el de `pruebaAbort`.
- La copia automática fallida de AU2-1 es por lectura; lo reproducido es la exportación del diálogo.
- De los Rulings de «Parte 1» de `progress.md` he leído solo el principio, y de `experto-seguridad-cripto` no he leído las referencias `cripto-moderna.md` y `auditoria.md`.
- No he revisado la ficha de Google Play por separado.

**Limpieza:** borrados el clon y mis archivos del scratchpad. Sin commits, sin push y sin tocar el árbol principal. Al acabar había un Gradle de otro agente en marcha; no lo he parado.

## Revisión experto-seguridad-cripto

Primitivas estándar y formatos sin cambios. Etiqueta que no autentica, clave de huella caducada y fallo interno siguen siendo tres casos distintos (`Nucleo.kt:167-175`, `VaultStore.kt:880-1012`). Pendiente: AU2-2 (`VaultStore.kt:1183`, `Vault.kt:659`). **Conforme, con esos arreglos menores.**

## Revisión Ingeniero Móvil Senior

El trabajo pesado va fuera del hilo principal. El desbloqueo no se corta al salir de la pantalla y una bóveda abierta no cierra la app por falta de memoria en sus apuntes. Pendiente: AU2-1 (`VaultStore.kt:1849-1875`), un estado de disco incoherente tras dos escrituras fallidas. **Conforme, con ese arreglo.**

## Revisión Doctor Rust PhD

Solo la frontera vista desde Kotlin: solo cruzan copias, ningún puntero ni manejador, y los códigos se traducen en un único sitio (`Nucleo.kt:182-189`). `comprobar` no desborda (`kdf.rs:76`). El interior del núcleo es de la zona 1. **Conforme en lo que toca a esta zona.**

## Textos para el Abogado Digital (revisión final)

- **`KDF_OUT_OF_MEMORY` y `KDF_NO_MEMORY_NOW`** (`crypto/Crypto.kt:87-95`): «Cierra Clavero del todo» viene de cuando Argon2id usaba el montón de la app; ahora usa memoria nativa. El propio código ya lo deja para la revisión del final de la 3.0.
- **`attachmentUnusable`** («quítalo de su entrada para poder hacer la copia»): en AU2-1 pide algo que no se puede hacer. Si se arregla AU2-1, el texto puede quedarse.
- **Aviso para textos futuros:** no decir que con el núcleo en Rust los secretos «ya no están en la memoria de Java» ni que «se borran siempre».

---

## Repaso de la zona 2, parte 1

**Veredicto: aprobado sobre `708b55e4`. Nada reabre la ronda.** No he conseguido que un `onDiskStill` atrasado pise datos nuevos. Queda un caso residual de CS-2, que pide tres escrituras fallidas y no pierde datos: va a la parte 3 como **Z2R-1**.

## CS-2: el intento de romperlo

Una sonda temporal hizo unas 3 400 secuencias al azar de 45 pasos, con bóvedas v4 y v3. Mezclaba:
- cambios, adjuntos, papelera, «Recientes», bloqueos, huella y reinicios;
- las dos copias, el paso a v4, importar y cambiar la maestra;
- fallos de la marca y del guardado, y bloqueos antes, durante y justo después de escribir.

En cada apertura comparaba las entradas con todo lo que la app dijo haber guardado, y el oráculo importaba cada copia.

| Código | Resultado |
|---|---|
| El de la ronda | 0 pérdidas y 0 copias malas |
| `save` sin olvidar `onDiskStill` | Pierde un cambio guardado (semilla 5): la sonda ve el riesgo |
| `lock()` sin reponer el archivo | Copia que el oráculo rechaza (semilla 100210): la sonda ve CS-2 |

Borrar la bóveda tras el fallo no entraba en la sonda. Lo cubre `borrarTrasElApunteFallidoNoDevuelveElArchivoViejo`, y por lectura es correcto.

## Por hallazgo

| ID | Estado | Nota |
|---|---|---|
| AU2-1 | Cerrado | `completeCoreLocked` y `commit` solo recogen adjuntos si se guardó |
| AU2-2 | Cerrado | `Throwable` en `modifyData`, `changeMaster` y los demás sitios. He leído los `catch` cambiados: todos relanzan el `Error`, salvo `destroyLocked`, que sigue a propósito porque el archivo ya no está. No vi ningún hueco más; el detector pasa |
| CR-6 | Cerrado como límite | El texto es cierto: en `writeBytesAtomically` no hay nada que falle después de `Files.move` |
| CS-2 | Cerrado, con Z2R-1 | La matriz de R14-31 está entera. `VaultFileWritesSourceTest` cumple la condición |
| CS-3 | Cerrado | `Locked` va antes de soltar la copia. Una exportación a mitad da `false` o una pareja que cuadra |
| CS-4 | Cerrado | Los dos búferes y el trozo se borran en `finally` |
| CS-5 | Cerrado, por lectura | Sin test propio, como dice el informe |
| CS-6, R-9, O-6 | Cerrados | Literales de la adenda, cada uno en su diálogo. «Exportar» en Ajustes conserva el suyo |
| CS-7 | Cerrado | Los tres comentarios son ciertos |
| CS-8 | Cerrado | La copia sale igual, byte a byte, que la de la 2.1.2, en v3 y v4 |

## Para la parte 3, con nombre

**Z2R-1 (Menor, reproducido).** `commit` y `opened`, en `vault/VaultStore.kt:616-650`.
- **Escenario:**
  1. Fallan la marca y el apunte de la copia de antes de la 3.0.
  2. Con la bóveda aún abierta, falla también un apunte de «Recientes», y durante ese guardado llega un bloqueo.
  3. `lock()` repone el archivo del disco, pero `opened` vuelve a poner en `vault` el que no se guardó.
- **Efecto:** al abrir sin reiniciar, «Exportar una copia antes» dice que ha ido bien y el oráculo rechaza la copia («falta o no coincide el adjunto»). Tras reiniciar, la copia es buena. No se pierde nada.
- **Por qué no reabre:** R14-35 lo pide con un fallo o ninguno, y aquí hacen falta tres y un bloqueo a mitad.
- **Arreglo propuesto, sin probar:** en `commit`, si no se guardó y hubo un bloqueo desde `since`, borrar la clave y dejar `vault` como lo dejó `lock()`.

## Comprobaciones

- **`jvm-check` entero sobre `708b55e4`:** 2 999 tests, 0 fallos, 0 errores y 0 saltados.
- **Control de la sonda:** los dos cambios que estropean el código los hice solo en mi clon.

## Lo no comprobado

- La suite de la app con Gradle de Android y lint sobre `708b55e4`: no los he ejecutado. En ese commit el informe de la ronda aún tenía `@APP@` y `@JVM@` sin cifras. El registro del árbol principal ya cita la CI #174 en verde, pero no la he consultado.
- Carreras reales entre hilos: la sonda mete los bloqueos en puntos fijos, en un solo hilo.
- En la sonda, los guardados fallan antes de escribir. Un fallo después de escribir es CR-6.
- Nada en ART, en un móvil ni en un emulador. CS-1 es de la zona 1.

**Limpieza:** clon y archivos borrados, sin commits, sin push y sin tocar el árbol principal. Un bucle de espera mío llevaba `org.gradle` en su propia orden y siguió vivo unos 25 minutos: si otro agente esperaba con `pgrep -f org.gradle`, pudo quedarse parado por eso. Ya está cerrado.

## Revisión experto-seguridad-cripto

- El archivo y sus adjuntos salen de la misma foto al bloquear (`VaultStore.kt:1092-1110`) y al exportar (`:1809`, `:1902`), salvo en Z2R-1.
- Las claves se borran también ante un `Error` (`VaultStore.kt:1203`, `Vault.kt:659`, `Crypto.kt:448-461`). Ningún formato ni primitiva cambia.
- **Conforme.**

## Revisión Ingeniero Móvil Senior

- `onDiskStill` se pone y se repone bajo `opening`, y el desbloqueo lee `vault` bajo ese monitor (`VaultStore.kt:807`, `:955`).
- Si `lock()` cae entre la escritura y el olvido, el guardado repone después el archivo nuevo (`:650`, `:1758`, `:1884`). La sonda lo cubre.
- **Conforme, con Z2R-1 para la parte 3.**

## Revisión Doctor Rust PhD

- De Rust solo me tocaba el comentario de `nucleo/src/jni.rs:13-14`, que es cierto: `conSecreto` no tiene llamante en `app/src/main`.
- **Conforme.**

## Textos para el Abogado Digital (revisión final)

- O-3, R-9 y O-6 están como los dictó. No hay textos nuevos.
