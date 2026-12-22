# code-review de la parte 1

**Rango:** `0df4ac9..ad7247026ff92c8ae10d8f432bc364e3ec9846c7`. Es el HEAD que anoté al empezar. Durante la revisión la rama avanzó a `0febbcca`, que solo añade `security-review-parte-1.md` y una línea en `progress.md`. Los números de línea valen para los dos.

## Resumen

- **0 Críticos, 0 Importantes, 2 Menores.** Los dos están reproducidos con tests, son de `vault/VaultStore.kt` y ninguno pierde datos ni expone claves.
- **CR-1 es nuevo.** Al apuntar lo que retuvo la copia `seguridad-antes-de-3-0-`, una falta de memoria no se captura. Es el mismo caso que RBB-7 ya cubrió en `commit`.
- **CR-2 es la OBS-1 de `security-review`**, que esperaba a esta ronda. Allí era solo por lectura; ahora está reproducida.
- **RBB-7 aguanta.** No encuentro ningún fallo en `createLocked`, `creationFailed`, `writtenVault` ni `commit`, salvo el orden de la marca (CR-2).
- **Sin hallazgos** en el núcleo de Rust, el puente, los flujos y los scripts.
- **Método:** cargué la skill `code-review` con «high» y el rango. Dio un solo candidato, CR-1, con gravedad «important». Los demás ángulos los hice yo.
- **Árbol principal sin tocar.** Los tests corrieron en un clon dentro del scratchpad, ya borrado.

## Hallazgos

Las rutas son relativas a `/home/user/Seguridad/app/src/main/java/app/seguridad/`.

| Id | Gravedad | Dónde | Qué pasa | Estado | Origen |
|---|---|---|---|---|---|
| CR-1 | Menor | `vault/VaultStore.kt:1843-1845` (`completeCoreLocked`) | Un `OutOfMemoryError` al apuntar la apertura, ya hecha o rechazada la copia, sale de `unlock` y de `completeCoreCopy` y cierra la app | **Confirmado** con test en el almacén; el cierre en pantalla, por lectura | Nuevo de la rama |
| CR-2 | Menor | `vault/VaultStore.kt:683` y `:2027` | La marca «copia hecha» se pone antes de guardar la bóveda nueva. Si crear falla y la de la 2.1.x sigue en su sitio, ya no se pide su copia | **Confirmado** con test al crear; al importar, por lectura | Nuevo de la rama (OBS-1) |

### CR-1. Sin memoria, la app se cierra justo después de la copia

**Escenario**
1. Una bóveda grande de la 2.1.x se abre por primera vez con la 3.0, con poco montón libre.
2. La copia se hace, o se elige «Seguir sin copia».
3. `completeCoreLocked` suelta la puerta, pone la marca y llama a `saveBookkeeping(held)`.
4. `VaultCrypto.encodeFile` codifica la bóveda entera y lanza `OutOfMemoryError`. El `catch` de `:1845` solo captura `Exception`.

**Resultado del test**, con `writeFile` lanzando `OutOfMemoryError`:

| Camino | Qué sale | Marca | Estado |
|---|---|---|---|
| Copia automática (`unlock`) | `OutOfMemoryError` | puesta | `Unlocked` |
| Diálogo (`completeCoreCopy`) | `OutOfMemoryError` | puesta | `Unlocked` |
| Control: marca ya puesta, va por `commit` | nada; la bóveda se abre | — | `Unlocked` |

**Por qué cierra la app** (por lectura; no lo he visto en un móvil). Ningún llamante captura un `Error`:
- `ui/screens/VaultScreen.kt:480` solo tiene `catch` de `CryptoFailure` y de `Exception`.
- `launchUnlockWithKey` (`vault/VaultStore.kt:135-157`), lo mismo.
- En `CoreCopyDialog` (`ui/screens/VaultUpgrade.kt:226`), `complete()` queda fuera del `runCatching`.

**Alcance:**
- No se pierden datos: el archivo sigue siendo el de antes. En la siguiente apertura la marca está puesta y va por `commit`, que tolera el fallo.
- El efecto es un cierre inesperado, sin mensaje, una vez. Por eso lo dejo en Menor.
- No contradice el Ruling de la parte 3, que habla de guardar un cambio o una importación. Esto es contabilidad, y el comentario de `:1841` promete «As [commit] with mustSave false».

**Arreglo:** añadir `catch (e: OutOfMemoryError)` junto al de `:1845` y seguir. Así también se hacen `vault = held`, `collectGarbage()` y, si toca, el paso a v4. Probado en el clon: los dos tests pasan a verde.

**Al lado, anterior a la rama:** `completeUpgradeLocked` (`:872`) tiene el mismo `catch` de solo `Exception` en el paso a v4. Por lectura, sin reproducir. Conviene arreglarlo en el mismo cambio, devolviendo `false` como con un disco lleno.

### CR-2. La marca se pone antes de guardar la bóveda nueva

**Escenario reproducido**
1. `vault.bin` de la 2.1.x no se puede leer al arrancar (`IOException`), así que sale «Crea tu bóveda» (`:483`).
2. Al crear, `coreCopyNotNeeded()` pone la marca (`:683`).
3. El `renameTo` de `keepAside` falla. Su resultado no se mira (`:497`).
4. El guardado falla. `writtenVault` lee la bóveda antigua y la deja en `Locked`, que es lo correcto.
5. Al abrirla con su maestra no se pide la copia, y la 3.0 escribe el archivo directamente.

**Resultado del test:** `crear=IOException`, `marca=true`, `estado=Locked`; después de abrir la antigua, `pregunta=false` y el archivo ya reescrito.

**Alcance:**
- Hacen falta tres fallos a la vez, o uno de lectura y que el proceso muera entre `:683` y `:684`.
- No se pierde ningún dato, pero se salta la garantía de I-6 («una copia más, nunca una menos»).
- Al importar en un hueco vacío (`:2027`) el orden es el mismo. Por lectura, el `undo` que conecta `AppContainer` solo cubre los ajustes de las copias automáticas, no esta marca.

**Arreglo:** llamar a `coreCopyNotNeeded()` solo con la bóveda ya guardada.
- En `createLocked`, después del `try`.
- Al importar, después de `commit(...)` (camino sin adjuntos) y antes de `onClockReset` (camino con adjuntos).
- Si el proceso muere entre medias, solo se pide una copia de más.
- Nada necesita la marca antes: `coreCopyDoneNow()` solo se lee al desbloquear.

**Probado en el clon** junto con CR-1: `marca=false`, y la copia se pide. Con los dos arreglos, `app.seguridad.vault.*` e `InternoTest` en `jvm-check` dan 0 fallos (1 082 líneas «PASSED»), incluidos `unaBovedaNuevaNoPide` e `importadaEnHuecoVacioNoPide`.

## Lo que miré sin encontrar nada

**Bóveda**
- **`createLocked` y `creationFailed`:** la clave se borra en todo fallo, salvo si la bóveda ya está abierta con ella. El estado sale de la revisión y del disco. Un bloqueo a mitad deja `Locked`, y la cancelación no corta nada (`NonCancellable`).
- **`commit`:** con un guardado obligatorio borra la clave ante cualquier `Throwable`. Sin él, tolera el disco lleno y la falta de memoria.
- **La copia y sus esperas:**
  - `refs` sale de los datos del disco, antes de vaciar la papelera;
  - la época se comprueba antes de soltar la puerta;
  - un llamante cancelado no deja la puerta cerrada, y el tope de 120 s lleva al diálogo;
  - primero va la copia de la 3.0 y después la del paso a v4;
  - la falta de memoria durante la copia sí se captura (`vault/AutoBackup.kt`, `copyBeforeNow`, `catch (e: Throwable)`);
  - un adjunto añadido mientras espera se rechaza antes de escribir su archivo (`modifyData`).

**Cripto en Kotlin**
- **`crypto/Crypto.kt`, `KdfLock` y `FileCrypto.kt`:** formatos, contadores, marca de último trozo y borrado de claves, sin cambios de comportamiento.
- **`PwnedPasswords`:** el hash se hace y se borra en el mismo bloque.

**Rust**
- **AEAD:** la etiqueta se comprueba antes de descifrar.
- **KDF:** los topes van antes de reservar.
- **`JNI_OnLoad`:** captura los *panics* e instala la guarda antes de registrar nada. Las firmas de `registrar` coinciden con las funciones.
- **`cierre.rs`:** el manejador solo sale con `_exit`.
- **Parche de Twofish:** calcula lo mismo que el original; las tablas se llenan después de `s` y `start`, y se borran con `zeroize`.
- **R8:** conserva las dos clases que busca el puente.

**CI y scripts**
- **`build-apk.yml`:** los secretos solo están en el paso que empaqueta. La firma y la publicación esperan a `nucleo` y a `jvm-check`. Las tuberías que importan usan `pipefail`.
- **Comprobaciones:** los controles negativos exigen el motivo exacto del rechazo.
- **Emulador:** `emulador` y `emulador-16k` nunca reciben un APK con la clave de subida. Un recuento que no se puede leer falla, no cuenta como cero.

**Contraste final:** leí las revisiones A y B y sus repasos al final. CR-1 no está en ellas; CR-2 solo en `security-review`, como OBS-1.

## No comprobado

- La app completa: `:app:testDebugUnitTest`, lint, un APK y el resto de `jvm-check`.
- `cargo test`, `clippy`, Miri y `cargo deny`: no los he ejecutado. Lo de Rust es por lectura.
- Una falta de memoria real en un móvil: el test la lanza a mano. No he medido con qué tamaño de bóveda ocurre.
- Los flujos y los scripts del emulador, solo leídos. No he mirado el resultado de ninguna ejecución de la CI sobre este HEAD.
- Nada en un móvil: huella, TalkBack, giro.
- El plan de la parte 1 y la skill `experto-seguridad-cripto`, leídos solo en parte.

## Revisión experto-seguridad-cripto

- No cambia ninguna primitiva ni formato por estos hallazgos. Ninguno deja una clave nueva sin borrar.
- La clave de datos se borra al fallar la creación: `vault/VaultStore.kt:687-689` y `:699-708`; en `commit`, `:599-603`.
- CR-1 (`:1843-1845`) afecta a la disponibilidad. CR-2 (`:683`, `:2027`) afecta a la garantía de la copia de antes de la 3.0.
- Mientras espera la copia se rechazan los guardados (`modifyData`) y las importaciones (`checkCanReplace`).

## Revisión Ingeniero Móvil Senior

- CR-1 es un `Error` sin capturar en una corrutina lanzada desde Compose: `ui/screens/VaultScreen.kt:480`, `ui/screens/VaultUpgrade.kt:226`.
- Mejor arreglarlo en el almacén que en cada pantalla: ahí está la regla de `commit`, y cubre los tres caminos.
- El ámbito de las copias tiene `SupervisorJob` (`AppContainer.kt:119` y `:434`): un fallo de la copia no tumba las demás.

## Revisión Doctor Rust PhD

- Sin hallazgos, por lectura. Cada `unsafe` de `nucleo/src/jni.rs` (`registrar`, `JNI_OnLoad`) lleva su SAFETY y coincide con la firma registrada.
- `nucleo/src/lib.rs` impide compilar con `panic = "abort"`, y la CI comprueba que lo impide.
- `nucleo/src/prueba_abort.rs` solo entra con su *feature*. `scripts/nucleo/comprobar-so.sh` rechaza su marcador en *release*.
- `nucleo/terceros/twofish-tablas/src/lib.rs`: los índices son bytes sobre tablas de 256, así que no hay acceso fuera de rango.

## Textos para el Abogado Digital (revisión final)

Ninguno. Los dos arreglos no cambian textos visibles, licencias ni la política.
