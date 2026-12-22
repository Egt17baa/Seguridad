# security-review de la parte 1

**Rango:** `0df4ac9..ad7247026ff92c8ae10d8f432bc364e3ec9846c7` (186 commits), rama `ccr-ad702c64-hbv0n0`. HEAD no ha cambiado durante la revisión.

## Resumen

- **No hay ninguna vulnerabilidad de confianza alta.** Quedan cuatro observaciones, ninguna explotable. Dos conviene mirarlas: OBS-1 y OBS-2.
- **La skill `security-review` no se cargó.** Falla con `ambiguous argument 'origin/HEAD...'`, porque el repositorio no tiene esa referencia. No la creé, para no tocar el repositorio. He aplicado a mano su método: candidatos, refutación y umbral de confianza.
- **Alcance real de la parte 1:**
  - Pasan a Rust los hashes, HKDF, Argon2id y los AEAD con la Cascada.
  - scrypt y PBKDF2 están en Rust, pero la app no los llama.
  - Ed25519, X25519 y HPKE siguen en Bouncy Castle.
  - X-Wing no ha entrado.
- **Nada modificado en el árbol principal.** Las pruebas corrieron en un clon dentro del scratchpad.

**Ejecutado en el clon, sobre HEAD:**

| Comprobación | Resultado |
|---|---|
| `cargo test --locked --release` | 87 tests, 0 fallos |
| `cargo clippy --locked --all-targets --all-features -- -D warnings` | Sin avisos |
| `cargo deny --all-features check` | avisos, prohibiciones, licencias y fuentes en verde; un aviso de una licencia permitida y no usada (ISC) |
| `comprobar-twofish.sh --tests` | OK: twofish 0.8.0 más el parche |
| `jvm-check`, filtrado a `vault`, `nucleo` y `crypto` | 1 448 tests, 0 fallos ni saltados; incluye `InternoTest`, con los casos de RBB-7 |
| `gradle-wrapper.jar` | Su SHA-256 coincide con el que publica Gradle para la 9.9.3 |

**CI:** la #171 está en verde, pero corrió sobre `1ab0722a`, no sobre HEAD. Después cambiaron `VaultStore.kt` y `LeakResults.kt`, además de tests y documentos; `nucleo/` y `.github/` no.

## Vulnerabilidades

Ninguna.

## Candidatos descartados

| Candidato | Por qué no |
|---|---|
| Longitudes o desbordamientos en el puente | El largo sale del propio array de la JVM y se copia por trozos (`nucleo/src/jni.rs:112,127`). Los de largo fijo exigen el exacto (`:196`). La salida se acota antes de reservar (`:263`; HKDF, `:176`). El tamaño del sellado usa `checked_add` (`nucleo/src/prim/aead.rs:220`) |
| Alias de búferes directos, manejadores de flujo, uso tras liberar | No existen en esta parte: no cruza ningún puntero, manejador ni `DirectByteBuffer`, solo copias |
| *Panic* que cruza la frontera | `with_env` de jni 0.22.4 captura (`src/env.rs:4801`). La carga del *panic* se suelta protegida (`jni.rs:74`) y `JNI_OnLoad` tiene su `catch_unwind` (`:782`) |
| Texto claro antes de comprobar la etiqueta | Comprobado en el código de los crates: `aes-gcm` 0.11.1 (`src/lib.rs:298-302`) y `chacha20poly1305` 0.11.0 (`src/cipher.rs:89-93`) comparan en tiempo constante y solo después descifran. En la Cascada, si falla una capa no sale nada |
| Truncar o reordenar un `.sgenc` | El contador y la marca de último van en el nonce (`crypto/FileCrypto.kt:143`). Cada trozo sale ya autenticado; si falta el final, falla. Ese código no cambia en el rango |
| Nonce compartido entre capas de la Cascada | Cada capa tiene su clave por HKDF, con un `info` distinto. El formato es el mismo de antes |
| KDF hostil leída de un archivo | Doble tope: `checkSane` al leer la cabecera y antes de derivar (`crypto/Crypto.kt:381,237`), y `comprobar` en Rust (`nucleo/src/prim/kdf.rs:76`), con cuentas que no desbordan |
| Comparación con `!=` en la autoprueba | Compara vectores públicos, no secretos |
| Un núcleo que no carga o falla su autoprueba sigue usándose | Falla cerrado: solo `LISTO` si carga y pasa la autoprueba (`nucleo/Nucleo.kt:69`), con un único intento por proceso |
| Validaciones de firmas o claves públicas perdidas | El código no ha migrado. El único cambio en `crypto/pk` deja pasar `NucleoException` en `openRecord` (`FileMessage.kt:349`): sigue sin entregar datos |
| `prueba-abort` en el APK de *release* | Bibliotecas nativas separadas por variante (`app/build.gradle.kts:92-94`). `comprobar-so.sh` rechaza los tres marcadores en el APK (`build-apk.yml:172`) y en el AAB (`:990`), y la CI comprueba que los rechaza por su motivo (`:617`). `check-manifest.sh --release` rechaza ese paquete |
| Secretos de firma al alcance de un PR | No hay `pull_request_target`. En `build` las expresiones de los secretos quedan vacías. Solo `build-firma` y `play-bundle` usan el entorno `firma`, y solo con una etiqueta `v*` o a mano desde `main`. `release-apk`, el único con `contents: write`, no recibe la clave |
| Copia de Twofish alterada | Manifiesto y suma fijados, comprobados aquí. Los accesos a tablas que dependen del secreto son R-14, ya decidido |

### `createLocked` y `creationFailed` (RBB-7)

He seguido cada salida (`vault/VaultStore.kt:668-717`):

- **Fallo antes de escribir:** la clave se borra y sigue en `NoVault`.
- **Fallo al guardar:** `commit` borra la clave y `creationFailed` la vuelve a borrar, sin efecto. El estado sale de lo que hay en el disco.
- **Fallo con el archivo ya escrito:** queda `Locked`, y la maestra la abre.
- **Bóveda ya abierta con esa clave:** no se toca (`:701`), así que nunca se pone a cero una clave en uso.
- **Bloqueo a mitad:** la época cambia y no se abre.

No encuentro ninguna salida que deje la clave viva sin una bóveda abierta, ni que pise una bóveda legible.

### Copia `seguridad-antes-de-3-0-`

- Es el archivo del disco tal cual, cifrado, con los adjuntos comprobados.
- Mientras espera, se rechazan los guardados, el cambio de maestra y las importaciones.
- Un bloqueo descarta la petición, y la próxima apertura vuelve a preguntar.
- Una elección hecha antes de un bloqueo no se aplica después: se compara la época (`:1825`).
- A6 borra también la copia automática. La exportada a mano no se borra, y el texto lo dice.

## Observaciones

**OBS-1 (Info). La marca de «copia hecha» se pone antes de apartar el archivo.** `VaultStore.kt:683-684`.
- `createLocked` llama a `coreCopyNotNeeded()` antes de `keepAside()` y de guardar.
- Para que importe tienen que coincidir tres fallos: un error de E/S al cargar una bóveda de la 2.1.x (`:483`), que `renameTo` falle (su resultado no se mira, `:497`) y que falle el guardado.
- Entonces la bóveda vieja sigue en su sitio, pero ya marcada, y no ofrecerá la copia de antes de la 3.0. No se pierde ni se expone nada.
- Arreglo posible: poner la marca justo después de `commit`. Antes hay que comprobar que nada la necesita ya puesta al abrir. Por lectura, sin reproducir.

**OBS-2 (Info, ya conocida). Falta de memoria al importar.** Figura como abierta en `branch-review-parte-1-ronda-informe.md` §8. Según ese informe, un `OutOfMemoryError` al guardar una importación con adjuntos puede dejar la clave sin borrar en el montón, y las pantallas no lo capturan. Es anterior a este cambio y solo la vería quien ya lea la memoria del proceso. No la he reproducido. Conviene darle una tarea para que no se pierda.

**OBS-3 (Info, decidida). scrypt y PBKDF2 sin tope de tiempo** (R-15 y RA-6). Hoy la app no los llama. Hay que cerrarlo antes de darles valores de un archivo importado (parte 5).

**OBS-4 (Info). Repetir la CI.** La última en verde no cubre los últimos cambios de `VaultStore.kt`. Hace falta una sobre el commit final del cierre.

## Contraste con las revisiones anteriores

Leídas al final, por sus hallazgos y sus cierres, no enteras:

- RBB-7 está cerrado en el código, con sus tests en verde aquí.
- RA-5 está cerrado: `build-firma` espera a `nucleo` y a `jvm-check`; `release-apk` y `play-bundle`, también a `build-firma`.
- Nada de lo que afirman contradice lo que he visto. De lo abierto solo queda OBS-2, y RA-6 pasa a la parte 5.

## No comprobado

- La app completa: ni `:app:testDebugUnitTest`, ni lint, ni un APK. El `jvm-check` fue parcial.
- Miri, *fuzzing* y sanitizadores. Miri no ejecuta `cierre.rs`.
- La `.so` de Android: no la he compilado ni inspeccionado; me baso en el script y en la CI #171.
- Nada en un móvil ni en un emulador. El cierre sin informe sigue sin medir en arm64, armv7 y Android 8 a 15, como dice la puerta FA0-10.
- El borrado real en memoria y el tiempo constante del binario: solo por lectura.
- La configuración de GitHub: protecciones del entorno `firma`, *rulesets* y secretos.
- El código interno de los crates, salvo el camino de abrir de los dos AEAD y `with_env`.

## Revisión experto-seguridad-cripto

- **Formatos y primitivas:** no cambia ningún formato; las primitivas son las de RustCrypto, con la única excepción autorizada (Twofish).
- **AEAD:** etiqueta antes que texto claro, comprobado en el código de los crates.
- **KDF:** topes en los dos lados. Argon2id sigue exigiendo una sal de 16 bytes (`Crypto.kt:235`).
- **Aleatoriedad:** sigue en `SecureRandom` (`Crypto.kt:216-218`); el núcleo no genera aleatorios.
- **Red:** la huella SHA-1 se hace y se borra en el mismo bloque de E/S, y solo sale el prefijo de 5 caracteres (`net/PwnedPasswords.kt`).
- **Lectura de lo antiguo:** Twofish y Serpent dejan de ofrecerse para cifrar, pero se siguen leyendo (`tools/cipher/CipherSessions.kt`).

## Revisión Ingeniero Móvil Senior

- **Manifiesto:** sin permisos ni componentes exportados nuevos en la app publicada. `check-manifest.sh` prohíbe ahora cualquier `uses-library` o `uses-native-library`.
- **Carga del núcleo:** una vez, fuera del hilo principal, y cerrada si falla.
- **Concurrencia:** la creación corre bajo el mutex y con `NonCancellable`. La comprobación de `creationFailed` y el borrado van dentro de `synchronized(opening)` (`VaultStore.kt:700`).
- **Errores internos:** «Cifrar texto», «¿Filtrada?» y «Comprobar filtraciones» ya los tratan sin cerrar la app ni culpar a la conexión.
- **Diálogo de la copia:** filtra los toques tapados y borra el documento si queda incompleto (`ui/screens/VaultUpgrade.kt`).

## Revisión Doctor Rust PhD

- **Frontera:** solo copias, `RegisterNatives` y *panics* capturados. Las firmas JNI coinciden con las de `NucleoNativo.kt`, comparadas a mano.
- **`unsafe` del cierre:** el manejador solo llama a `_exit`, que es segura en una señal (`nucleo/src/cierre.rs:64`).
- **Secretos:** búferes `Zeroizing` y un asignador que pone a cero al liberar. El límite de lo que `hmac` y `hkdf` dejan en la pila ya está decidido.
- **Dependencias:** 86 crates, todos de crates.io y con su suma; `cargo deny` en verde.
- **Pruebas:** `cargo test` y `clippy` en verde en x86_64. arm64 y armv7, solo por la CI con QEMU.

## Textos para el Abogado Digital (revisión final)

Esta revisión no añade textos. Los que he leído y tienen efecto en seguridad siguen provisionales en el código:

- **Copia antes de seguir** (`ui/screens/VaultUpgrade.kt`, constantes `CORE_COPY_*`). «Sin cambiar el cifrado ni su formato» y «Clavero no la apunta, así que no la borra» coinciden con el código.
- **A6** (`tools/ToolTexts.kt`, `PASSWORD_CHANGE_REPLACE_COPIES`), que ahora nombra las copias de antes de la 3.0. Es cierto para las automáticas.
- **Cascada** (`tools/cipher/CipherSessions.kt`): «Más lenta que las demás opciones…». No afirma que sea más segura.
- **Resultado de esta revisión:** es del propio proyecto. No se debe presentar como auditoría externa ni independiente.

---

## security-review como skill, parte 1

**La skill cargó a la primera, sin errores. No hay ninguna vulnerabilidad Alta ni Media, ni ningún candidato que llegue a la confianza de 8 sobre 10 que pide.**

- **Rango:** `0df4ac9f..dd966724` (`origin/HEAD...HEAD`), con el árbol limpio al empezar y al acabar.
- **Desvío del método:** la skill pide subtareas para buscar y para refutar. Aquí no tengo herramienta de subagentes, así que hice yo las dos cosas. La refutación no es de un segundo revisor.
- **Solo lectura:** no he ejecutado tests, Gradle, cargo ni scripts del proyecto, y no hice clon. No toqué el árbol principal ni la referencia, y borré mis temporales.

## Qué he leído

| Zona | Leído | Sin leer |
|---|---|---|
| Lo cambiado desde `07970ba2` | Entero en `app/src/main`, `nucleo/`, `.github/`, `scripts/` y Gradle | Sus tests (14 archivos) |
| `nucleo/` | `src/` (de `aead.rs`, `kdf.rs`, `resumen.rs` y demás, el código de producción), `Cargo.toml`, `deny.toml` y el parche de Twofish | `benches/`, la copia de Twofish fuera del parche y el final de la tabla de `autoprueba.rs`. De `Cargo.lock` solo miré los orígenes |
| `app/src/main` | Líneas cambiadas de `vault`, `crypto`, `net`, `imports`, `health`, `android`, `core`, `tools`, `settings` y `ui`; manifiesto y arranque | El final de `NucleoTexts.kt` y los textos de licencias |
| `.github/` | `avisos.yml` entero y el diff de `build-apk.yml` | La configuración de GitHub (entorno `firma`, *rulesets*) |
| `scripts/` | `comprobar-so`, `comprobar-twofish`, `comprobar-blake3`, `licencias-crates`, `barrido-cabeceras`, `check-etiqueta-licencia` y `emulador.py`; de `check-manifest`, su diff | `check-cabeceras.sh` (solo el principio) y los `.sh` de `scripts/emulador/` |
| Gradle | `app/`, `jvm-check/`, `nucleo.gradle.kts`, versiones, *wrapper* y ProGuard | `verification-metadata.xml` |
| Variante `pruebaAbort` | Su manifiesto | Su Kotlin (no se publica) |

Fuera del foco: `docs/`, `oraculo/`, los demás tests y `.maestro/`.

## Hallazgos

Ninguno.

## Candidatos descartados

| Candidato | Por qué no |
|---|---|
| `onDiskStill` (CS-2, nuevo) devuelve a memoria una bóveda borrada | `destroyLocked` llama antes a `lock()`, que lo restaura y lo olvida, y después pone `vault = null` (`VaultStore.kt:1106-1108`, `:2205-2225`). Un guardado con éxito también lo olvida (`:549`, `:561`) |
| Guardar o importar mientras espera la copia de antes de la 3.0 | Los guardados se rechazan. Importar lo mira otra vez justo antes de escribir y borra el documento vacío |
| Elegir en el diálogo antes de un bloqueo y que se aplique después | Se compara la época del bloqueo (`VaultUpgrade.kt:228-231`) y se filtran los toques tapados (`:260`) |
| Texto claro sin autenticar | Se descifra con la etiqueta aparte y el error no entrega datos (`nucleo/src/prim/aead.rs:131-134`). En la Cascada, si falla una capa no sale nada |
| Largos o firmas JNI | Las claves, *nonces* y sales exigen su largo exacto (`copiar_fijo`, `nucleo/src/jni.rs:202`). Los descriptores coinciden con las funciones |
| Argon2id hostil o rebajado desde un archivo | Tope en Kotlin (`Crypto.kt:49`, `:238`, `:382`) y otra vez en Rust (`kdf.rs:76`) |
| Seguir con un núcleo que no carga o falla su autoprueba | Solo queda `LISTO` si pasa las dos (`Nucleo.kt:69`). Si no, no se crea el contenedor de la app |
| La memoria de Twofish guarda datos entre claves | Las tablas se rellenan en cada `key_schedule` y se borran en `Drop`. Los accesos que dependen de la clave son R-14, ya decidido |
| `prueba-abort` en el APK publicado | Bibliotecas separadas por variante (`app/build.gradle.kts:92-94`). `comprobar-so.sh` rechaza los marcadores en el APK (`build-apk.yml:172`) y en el AAB (`:993`) |
| Secretos de firma al alcance de un PR o de los trabajos nuevos | No hay `pull_request_target`. En un PR las expresiones quedan vacías (`:124-127`). Los trabajos de ARM, `prueba-abort` y emulador son manuales y sin secretos |
| Inyección en scripts o en la CI | No encontré ninguna entrada de un tercero que llegue a un comando, en lo leído |
| Código ajeno en las dependencias | Las 86 entradas con origen de `Cargo.lock` son de crates.io. La suma del *wrapper* en disco es la que fija la CI (no la contrasté con Gradle) |
| Restos de claves en la pila | Hace falta leer la memoria del proceso. Es endurecimiento, y ya es un límite con nombre |

**Contraste, hecho después.** Leí `security-review-parte-1.md` y `complemento-revisiones-parte-1.md` casi enteros, y de `progress.md` solo los Rulings más recientes, recortados.
- Nada de lo que he visto los contradice.
- CS-1 y CS-2 están arreglados en el código (`nucleo/src/jni.rs:48`; `VaultStore.kt:383`, `:1885`).
- La falta de memoria al guardar ya está asignada a la parte 3, y scrypt y PBKDF2 sin tope de tiempo, a la parte 5. No los repito.

**No comprobado:** nada en ejecución, ni en un móvil ni en un emulador. No inspeccioné ninguna `.so` compilada ni el código interno de los crates.

## Revisión experto-seguridad-cripto

Leí su `SKILL.md`; no sus referencias. **Conforme.**
- No he visto ningún cambio de formato. Twofish y Serpent dejan de ofrecerse, pero se siguen leyendo (`tools/cipher/CipherSessions.kt`, `OFFERED_CIPHERS`).
- La autoprueba comprueba cada cifrado en los dos sentidos y con la etiqueta alterada (`nucleo/src/prim/autoprueba.rs`, `aead_ida_y_vuelta`).
- «¿Filtrada?» sigue enviando solo el prefijo de la huella.

## Revisión Ingeniero Móvil Senior

Criterio propio; no cargué sus skills. **Conforme.**
- El manifiesto no gana permisos ni componentes exportados, y quita las dos bibliotecas opcionales de `androidx.window`.
- Una exportación que falla, también por un `Error`, borra el documento incompleto (`VaultUpgrade.kt:248` y los `catch` de AU2-2 en `ui/`).
- Si falla el núcleo, «Cifrar texto» y «¿Filtrada?» dan un texto fijo y no cierran la app.

## Revisión Doctor Rust PhD

Criterio propio; no cargué sus skills. **Conforme.**
- Por el puente solo cruzan copias, los métodos se registran con `RegisterNatives` (`jni.rs:778`) y el *panic* de la carga se captura (`:788`).
- El manejador de señales solo llama a `_exit` (`cierre.rs:64`).
- El `asm!` y los punteros de la prueba de cierre viven solo en `prueba_abort.rs`, tras su *feature*.
- No he ejecutado `clippy`, `cargo test` ni Miri.
