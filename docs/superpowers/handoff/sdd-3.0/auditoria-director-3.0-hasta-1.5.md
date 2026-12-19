# Auditoría del director: Clavero 3.0 hasta la tarea 1.5

**Fecha:** 19-12-2026. **Encargo:** decisión del dueño de hoy (`progress.md:146`): una auditoría de toda la 3.0 hecha hasta ahora.

**Rama y rango:** `ccr-ad702c64-hbv0n0`, `v2.1.3..451c3c3` (57 commits, 254 archivos, +43 911 y −1 378 líneas). El último commit con código es `2663954`; los cuatro posteriores solo tocan `docs/superpowers/handoff/sdd-3.0/`. La parte 0 está en `main` (PR #31, `0df4ac9`); de la parte 1 están las tareas 1.0, 1.1, 1.1 bis, 1.2, 1.3, 1.4 y 1.5, y los pasos 1 a 3 de la 1.6.

**Solo lectura.** No se ha cambiado ningún archivo del repositorio salvo este informe, ni se ha hecho ningún commit. Las compilaciones de `cargo` han ido a una carpeta temporal fuera del repositorio; `jvm-check` ha escrito solo en sus carpetas `build/` y `nucleo/target/`, que git ignora.

**Skills aplicadas:** `experto-seguridad-cripto` (su formato de informe y sus principios), las de Doctor Rust PhD (`doctor-rust`, `seguridad-cripto-rust`, `unsafe-ffi`, `rust-movil`, `revisar-codigo-rust`), las de Ingeniero Móvil Senior (`seguridad-criptografia-movil`, `auditoria-seguridad-movil`, `desarrollo-movil-senior`) y `auditoria-seguridad`.

**Leído entero:** `CLAUDE.md`, el diseño, los dos planes, el registro, los informes de `sdd-3.0/` (también los dos de hoy, `abogado-3.0-gplv3.md` y `compatibilidad-egtkorin.md`), todo `nucleo/` salvo la segunda mitad de los tests de `resumen.rs`, la fachada de Kotlin, `gradle/nucleo.gradle.kts`, `build-apk.yml`, los *scripts* de `scripts/nucleo/` y los tests de `app/src/test/java/app/seguridad/nucleo/`.

**Fuera del alcance:** el contenido de la copia del oráculo (`app/src/test/java/app/seguridad/oraculo/**`, 149 archivos de `v2.1.2` fijados por su suma) y el dictamen jurídico de la licencia, que es del Abogado.

## 1. Veredicto

**La 3.0 hecha hasta ahora está bien construida y se puede seguir, con cuatro cambios importantes antes de que la tarea 1.8 entregue un APK.** No hay ningún hallazgo crítico. No he encontrado ningún defecto en la criptografía, en el `unsafe` ni en el borrado de secretos.

Lo que pesa no está en el código, sino en la evidencia:

- La rama está **en rojo** desde hoy por una línea del registro (AD-01).
- La CI **no ha corrido** sobre ninguna de las tareas con criptografía (AD-02).
- Lo que se prueba **no es el binario que se publica**: ni su arquitectura, ni su perfil de compilación, ni ART (AD-03).
- Las puertas que piden un móvil **no tienen camino**, porque el dueño no puede instalar un APK descargado (AD-04).

Un hecho acota el riesgo de hoy: **la app todavía no usa Rust para cifrar nada.** `crypto/Crypto.kt` solo cambia dos líneas de comentario frente a `v2.1.2`, y la única llamada al núcleo desde `main` es `Nucleo.version()`. Las primitivas están detrás del puente y solo las ejercitan los tests. Ningún dato de usuario depende aún de ellas; empieza a depender en la tarea 1.8.

| Severidad | Número |
|---|---|
| Crítico | 0 |
| Importante | 4 |
| Menor | 9 |
| Info | 7 |

## 2. Resumen de hallazgos

| Severidad | ID | Hallazgo | Ubicación | Tarea |
|---|---|---|---|---|
| Importante | AD-01 | La rama está en rojo: una línea del registro nombra modelos y `PublishedFilesNameNoModelTest` falla | `docs/superpowers/handoff/sdd-3.0/progress.md:144` | Ya, antes de la 1.7 |
| Importante | AD-02 | La CI no ha corrido sobre las tareas 1.2 a 1.5; la última ejecución de la rama es anterior a toda la criptografía | `.github/workflows/build-apk.yml:3-11` | Ya, y en cada cierre de tarea |
| Importante | AD-03 | Lo que se prueba no es lo que se publica: solo x86_64 de escritorio, perfil `dev` y la JVM de escritorio | `gradle/nucleo.gradle.kts`, `build-apk.yml:343-374` | Antes del APK de la 1.8 |
| Importante | AD-04 | Las puertas que piden un móvil (FA0-10, Gboard, copiar y cortar, la medida de arm64, FA0-08) no tienen camino | `progress.md:128`, `:139`; `fa0-10-abort.md:200` | Ruling de este informe (§6) |
| Menor | AD-05 | Dos tests de proceso hijo fallan en cualquier máquina con `_JAVA_OPTIONS` | `NucleoCargaTest.kt:36-37`, `NucleoPuenteTest.kt:76-77` | Ronda de menores de la 1.7 |
| Menor | AD-06 | Miri en la CI no cubre el único `unsafe` nuevo de la parte 1 | `build-apk.yml:358-362`, `nucleo/src/prim/kdf.rs:273`, `:279` | 1.7 o 1.10 |
| Menor | AD-07 | Varios Rulings citan informes que ya no existen | `progress.md:122`, `:130`, `:131`; `nucleo/Cargo.toml:68` | 1.8 (inventario) |
| Menor | AD-08 | `subtle` no se usa, pero está atribuido y descrito en Licencias | `nucleo/Cargo.toml:38`, `NOTICE:43`, `LicensesScreen.kt:43` | 1.10 |
| Menor | AD-09 | Avisos de seguridad: `cargo audit` no falla con avisos y nada los mira entre un PR y otro | `build-apk.yml:354-356` | 1.10 |
| Menor | AD-10 | FA0-02 ha crecido de 11 a 53 crates en el *runner* de la firma | `build-apk.yml:98`, `:110-125`, `:637-655` | 1.10 (se adelanta de la parte 7) |
| Menor | AD-11 | El NDK y la plataforma se instalan sin suma fijada, contra la §8 del diseño | `build-apk.yml:99`, `:105`, `:334` | 1.10 |
| Menor | AD-12 | Dos comentarios de `kdf.rs` no dicen lo que hace el código | `nucleo/src/prim/kdf.rs:223`, `:661-662` | Ronda de menores de la 1.7 |
| Menor | AD-13 | El flujo de publicación sigue adjuntando a una *release* ya creada | `build-apk.yml:586`, `docs/PUBLICAR.md` §2 y §3.7 | Parte 7, puerta de `v3.0.0` |
| Info | AD-14 | Si falla el lanzamiento de la excepción, la entrada devuelve un valor por defecto | `nucleo/src/jni.rs:48-68`, `:76` | — |
| Info | AD-15 | La memoria de Argon2 ya no sale del montón de Java, pero `KdfNoCabe` sigue midiéndolo | `nucleo/src/prim/kdf.rs:74-89`, `:206-213` | 1.8 y 1.9 |
| Info | AD-16 | El núcleo solo acepta *nonces* de 12 bytes; Bouncy Castle aceptaba otros en GCM | `nucleo/src/prim/aead.rs` | 1.8 (inventario) |
| Info | AD-17 | Los bloques de Argon2 se ponen a cero dos veces | `nucleo/src/prim/kdf.rs:208-210`, `nucleo/src/asignador.rs:65-69` | 1.9 (medida) |
| Info | AD-18 | `deny.toml` permite dos licencias que ningún crate usa y avisa de versiones duplicadas | `nucleo/deny.toml:19`, `:21`, `:27` | Con el cambio de licencia |
| Info | AD-19 | Los restos de `hmac` y `hkdf` en la pila siguen sin borrarse (límite con nombre) | `nucleo/Cargo.toml:28-31` | Parte 3 (canario) |
| Info | AD-20 | Ningún dato real anterior ha pasado todavía por la ruta de Rust | plan de la parte 1, tarea 1.8 | 1.8 |

## 3. Comprobaciones ejecutadas

En este contenedor hay Rust (1.100.1, instalado por `rustup` desde `nucleo/rust-toolchain.toml`) y Java. **No hay SDK ni NDK de Android**: no he podido correr la suite de la app, compilar el APK, compilar las `.so` de Android ni lanzar `comprobar-so.sh`.

| Comando | Resultado |
|---|---|
| `cargo fmt --check` | Bien |
| `cargo clippy --locked --all-targets --all-features -- -D warnings` | Bien. Un aviso del manifiesto: `subtle` no se usa (AD-08) |
| `cargo test --locked` | 61 + 7 tests, 0 fallos |
| `cargo test --locked --features canario` | 61 + 7 + 1, 0 fallos |
| `cargo test --locked --features test-rng` | 61 + 7, 0 fallos |
| `cargo test --locked --features prueba-abort` | 63 + 7, 0 fallos |
| `cargo test --locked --release` (no está en la CI) | 61 + 7, 0 fallos |
| `cargo test --locked` con los *backends* por software de `aes`, `polyval`, `chacha20`, `poly1305`, `sha2`, `sha1` y `keccak` (`--cfg …_backend="soft"`; no está en la CI) | 61 + 7, 0 fallos |
| `cargo deny --locked check` (0.22.3) | `advisories ok, bans ok, licenses ok, sources ok` |
| `cargo audit` (0.23.0), 88 crates de `Cargo.lock` | 0 vulnerabilidades |
| Miri (`nightly-2026-11-15`): `--test asignador`, `--lib secreto`, `--lib prim::kdf` | 6 bien y 1 ignorado; 5 bien; 8 bien y 7 ignorados. Sin comportamiento indefinido |
| `bash scripts/nucleo/licencias-crates.sh` frente al bloque de `NOTICE` | Iguales: 53 crates (49 Apache-2.0, 3 MIT, 1 BSD-3-Clause) |
| `bash scripts/nucleo/barrido-cabeceras.sh` | Bien: 80 archivos con aviso, todos revisados |
| `./gradlew -p jvm-check test --no-daemon --max-workers=1 --continue` | **2 807 tests, 3 fallos** (AD-01 y los dos de AD-05) |
| Los mismos dos tests de AD-05 sin `_JAVA_OPTIONS` | 12 de 12 bien |
| `gh api …/actions/runs?branch=ccr-ad702c64-hbv0n0` | Tres ejecuciones; la última, la #153, del 9-12-2026 sobre `d8f0f91` (AD-02) |

**No ejecutado, y por qué:**

- `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:lintDebug`, `:app:checkLicense`, `:app:checkCrateLicenses` y `:app:checkAssets`: sin SDK.
- `cargo ndk … build --release`, `comprobar-so.sh` y `comprobar-blake3.sh` sobre las tres ABIs: sin NDK. El registro dice que pasaron en el contenedor anterior (`progress.md:138`); no lo he podido repetir.
- Ningún test en una arquitectura de 32 bits ni en ARM: no hay `qemu` ni compilador cruzado.
- Nada en un móvil ni en un emulador.

## 4. Hallazgos

### [Importante] AD-01: la rama está en rojo por una línea del registro

- **Dónde:** `docs/superpowers/handoff/sdd-3.0/progress.md:144`, añadida en `ffdce5e`.
- **Qué pasa:** la línea que apunta la decisión del dueño sobre quién hace cada papel escribe el nombre de dos modelos, y termina diciendo que en los archivos nunca se escribe el nombre de un modelo. `PublishedFilesNameNoModelTest.noPublishedFileNamesAModel` recorre `docs/` y falla: `expected:<[]> but was:<[docs/superpowers/handoff/sdd-3.0/progress.md:144]>` (ejecutado hoy).
- **Impacto:** `build` y `jvm-check` fallarían en el próximo PR o en una ejecución a mano. Además se rompe una regla del dueño («nunca el nombre de un modelo», decisiones de la 2.0). No se ha visto antes por AD-02.
- **Corrección:** reescribir la línea sin nombres: «Owner decision (19-12-2026), papeles: el director, el implementador y los demás papeles los hacen el asesor y el esfuerzo que eligió el dueño para cada uno; el detalle no se escribe en los archivos.» La configuración vive en la sesión, no en el repositorio.
- **Verificación:** `./gradlew -p jvm-check test --tests 'app.seguridad.PublishedFilesNameNoModelTest'` en verde.

### [Importante] AD-02: la CI no ha visto ninguna tarea con criptografía

- **Dónde:** `.github/workflows/build-apk.yml:3-11`. El flujo arranca con un `push` a `main` o a `claude/**`, con una etiqueta `v*`, con un PR o a mano. La rama de trabajo se llama `ccr-…` y no tiene PR abierto.
- **Qué pasa:** la última ejecución de la rama es la #153, a mano, del 9-12-2026 a las 07:47 UTC, sobre `d8f0f91` (la ronda de menores de la 1.6). Después hay 13 commits: nueve con las tareas 1.2, 1.3, 1.4 y 1.5 enteras (`0986389` a `2663954`) y cuatro de documentos, con 3 352 líneas nuevas entre `nucleo/`, `app/src/main`, `scripts/` y la CI.
- **Impacto:** toda la evidencia de esas cuatro tareas es local, de un contenedor que se perdió el 19-12 (`progress.md:133`). En particular, nunca han corrido en la CI con los crates de criptografía:
  - la suite de la app con el SDK;
  - las tres `.so` de Android y `comprobar-so.sh` (16 KB, un solo símbolo, sin `liblog`, las instrucciones `aese` y `pmull` en arm64);
  - `comprobar-blake3.sh`;
  - `cargo deny` y `cargo audit` del trabajo `nucleo`.

  Hoy he repetido lo que cabe aquí y sale bien (§3), pero la parte de Android sigue sin una segunda comprobación.
- **Corrección:** tras arreglar AD-01, lanzar *Actions → Build APK → Run workflow* sobre la rama y apuntar el número de ejecución en el registro. Desde ahora, cada tarea se cierra con una ejecución en verde (Ruling R-B, §6).
- **Verificación:** una ejecución de `build`, `jvm-check` y `nucleo` en verde sobre el HEAD de la rama.

### [Importante] AD-03: lo que se prueba no es lo que se publica

- **Dónde:** `gradle/nucleo.gradle.kts` (`cargoHost`: perfil `dev`, linux x86_64, con `test-rng`); `build-apk.yml:343-348` (los tests de Rust, sin `--release`); `build-apk.yml:365-374` (las `.so` de Android solo se miran por fuera).
- **Qué pasa:** la igualdad byte a byte con `v2.1.2` está demostrada de verdad, pero en un solo binario, que no es ninguno de los tres que van en el APK. Hay tres diferencias:
  1. **La arquitectura.** Los diferenciales corren en x86_64 de escritorio. `aes` 0.9.4 elige su código según la arquitectura (`aes-0.9.4/src/lib.rs:144-169`): AES-NI en x86, las instrucciones de ARMv8 en aarch64 y el código por software en lo demás. `polyval`, `sha2`, `keccak` y `chacha20` hacen lo mismo. El código de arm64 (el del móvil de casi todo el mundo) y el de 32 bits de armeabi-v7a (`fixslice32`, `mul32`, y un `usize` de 32 bits en Argon2 y scrypt) **no los ha ejecutado nunca ningún test del proyecto**.
  2. **El perfil.** Los tests usan el perfil `dev` (sin LTO, con las aserciones de depuración); el APK, `--release` con LTO.
  3. **La máquina virtual.** Todos los tests del puente corren en la JVM de escritorio. No consta que la `.so` se haya cargado nunca en ART: ni en un emulador ni en un móvil (FA0-08 sigue pendiente; no hay nada apuntado en el registro). `RegisterNatives` con las clases que deja R8, las páginas de 16 KB y CheckJNI están sin estrenar.
- **Impacto:** la probabilidad de que un *backend* de RustCrypto dé otros bytes es baja, porque sus autores los prueban. El impacto sería el peor posible en una app así: datos cifrados en un móvil que ninguna otra versión abre. Hoy he corrido los vectores con los *backends* por software y en `--release` (bien los dos), lo que reduce la duda pero no cubre ARM ni los 32 bits.
- **Corrección, por orden de coste:**
  1. En el trabajo `nucleo`: `cargo test --locked --release` y una pasada con los `--cfg …_backend="soft"` de §3.
  2. En el mismo trabajo: los tests de Rust bajo `qemu-user` para `aarch64-unknown-linux-gnu` y `armv7-unknown-linux-gnueabihf`. Que `qemu` anuncie las extensiones de AES y PMULL a `cpufeatures` con `-cpu max` está **por comprobar**; si no, el paso prueba el código por software de 64 y de 32 bits, que ya es más de lo que hay.
  3. **Una autoprueba de respuestas conocidas dentro del núcleo** (Ruling R-C, §6): un vector fijo por primitiva, ejecutado una vez tras cargar la `.so` y antes de la primera operación con datos del usuario. Si falla, la app no escribe nada. Es la única comprobación que corre en el móvil real de cada usuario.
  4. Un trabajo con emulador x86_64 que instale el APK de *release* y compruebe que arranca (cierra FA0-08 y sirve para AD-04).
- **Verificación:** un mutante que cambie un byte de una tabla de un *backend* por software hace fallar el paso 1; la autoprueba con un vector cambiado deja la app en la pantalla de fallo del núcleo.

### [Importante] AD-04: las puertas del móvil no tienen camino

- **Dónde:** `progress.md:139` (el dueño no puede instalar en su móvil un APK descargado) y `:128` (Gboard y copiar y cortar, puertas del PR de la parte 1); `fa0-10-abort.md:200` (resultado pendiente); `progress.md:129` (la medida de arm64, puerta de la etiqueta).
- **Qué pasa:** cinco comprobaciones piden un dispositivo y ninguna se puede hacer como estaba escrita:
  - FA0-10, el control positivo y el mecanismo;
  - Gboard con `NoLearningInput`;
  - copiar y cortar en los campos con secretos;
  - la medida de la Cascada en arm64 (R-14, tarea 1.9);
  - FA0-08, el APK de *release* en un emulador.

  El dueño delegó la decisión: «me fío del proceso y del director» (`progress.md:139`), con la condición de que lo que quede sin probar vaya al PR como riesgo con nombre y nunca como probado.
- **Impacto:** sin una decisión, la tarea 1.8 no puede entregar un APK ni la parte 1 puede tener PR (Ruling de la 1.6, `fa0-10-abort.md:5`).
- **Corrección:** el Ruling R-D de §6.

### [Menor] AD-05: dos tests fallan con `_JAVA_OPTIONS`

- **Dónde:** `app/src/test/java/app/seguridad/nucleo/NucleoCargaTest.kt:36-37` y `NucleoPuenteTest.kt:76-77`.
- **Qué pasa:** los dos lanzan una JVM hija y exigen que su salida de error esté vacía. Quitan `JAVA_TOOL_OPTIONS` y `JDK_JAVA_OPTIONS` del entorno, pero no `_JAVA_OPTIONS`, que este contenedor trae puesta. La JVM hija escribe «Picked up _JAVA_OPTIONS: …» y los tests fallan. Sin la variable pasan (12 de 12).
- **Impacto:** el código está bien, pero cualquier implementador verá dos rojos en este contenedor y puede perder tiempo o, peor, tocar el test por donde no es. `elHookNoEscribe` es el test que sostiene «un *panic* no escribe nada».
- **Corrección:** `pb.environment().remove("_JAVA_OPTIONS")` junto a las otras dos líneas, en los dos archivos. No filtrar la línea «Picked up»: el test tiene que seguir exigiendo una salida vacía.

### [Menor] AD-06: Miri en la CI no cubre `prim::kdf`

- **Dónde:** `build-apk.yml:358-362` solo lanza `--test asignador` y `--lib secreto`. El único `unsafe` nuevo de la parte 1 está en `nucleo/src/prim/kdf.rs:273` y `:279` (`sondear`).
- **Qué pasa:** el registro apunta que Miri pasó en `prim::kdf` en local (`progress.md:138`), y hoy lo he repetido (8 bien, 7 ignorados). Pero la CI no lo vigila.
- **Corrección:** añadir `cargo +nightly-2026-11-15 miri test --locked --lib prim::kdf` al paso. Regla para las partes siguientes: todo módulo con `unsafe` entra en ese paso en el mismo commit.

### [Menor] AD-07: Rulings que citan informes que ya no existen

- **Dónde:** `progress.md:122`, `:130` y `:131` y `nucleo/Cargo.toml:68` citan `director-1.5.md`; el diseño (`:347`) también. `dependencias-parte-1.md:309` y varias líneas del registro citan `.superpowers/sdd/2026-12-08-clavero-3.0-parte-1/…`. Ninguno está en el repositorio: se perdieron con el contenedor.
- **Qué pasa:** el Ruling de la guarda de derivación se apoya en un inventario de los llamantes de `KdfLock` que ya no se puede leer. El Ruling en sí está resumido en el registro y es coherente con el código (`kdf.rs:91-106`), así que no se invalida.
- **Corrección:** rehacer ese inventario dentro de la tarea 1.8, que es donde hace falta. Desde ahora, los dictámenes del director y los informes de tarea se guardan en `docs/superpowers/handoff/sdd-3.0/` en el mismo commit que la línea del registro que los cita.

### [Menor] AD-08: `subtle` está atribuido y descrito, pero no se usa

- **Dónde:** `nucleo/Cargo.toml:38`; `NOTICE:43` y `:47`; `app/src/main/assets/licenses/bsd-3-clause-subtle.txt`; `LicensesScreen.kt:43` («subtle (comparaciones en tiempo constante, crate de Rust del núcleo)»).
- **Qué pasa:** ningún archivo de `nucleo/src` usa `subtle` y ningún otro crate depende de él (`cargo tree -i subtle`). Con LTO, lo más probable es que no haya código suyo en la `.so`. La pantalla de Licencias dice que el núcleo lo lleva y para qué.
- **Impacto:** ninguno de seguridad. Es la regla de veracidad de los textos: Licencias describe algo que hoy no ocurre.
- **Corrección:** decidirlo en la 1.10, como estaba previsto (`progress.md:131`). Si para entonces ninguna comparación de secretos lo usa, se quita con sus tres atribuciones. Si se usa (las etiquetas las comparan ya los crates de AEAD; un candidato real es la comparación de códigos en las partes 5 y 6), se queda.

### [Menor] AD-09: los avisos de seguridad solo se miran cuando hay PR

- **Dónde:** `build-apk.yml:354-356` (`cargo audit` sin `--deny warnings`); el flujo no tiene `schedule`; `nucleo/deny.toml:11-12` solo fija `yanked`.
- **Qué pasa:** la 3.0 va a pasar semanas sin publicar (R-3 del diseño). Entre un PR y otro, nadie mira si sale un aviso de uno de los 53 crates. Además, `cargo audit` solo falla con vulnerabilidades, no con un crate sin mantener o no sólido.
- **Corrección:** `cargo audit --deny warnings` (o `unmaintained = "all"` y `unsound = "all"` en `deny.toml`) y una ejecución semanal solo de ese paso. `compatibilidad-egtkorin.md` (§10, puntos 5 y 6) propone lo mismo; se adopta.

### [Menor] AD-10: FA0-02 ha crecido

- **Dónde:** `build-apk.yml:98`, `:110-125` (`build-firma`) y `:637-655` (`play-bundle`).
- **Qué pasa:** el Ruling de la parte 0 aceptó hasta la parte 7 que los crates y `cargo-ndk` se compilen en el mismo *runner* que firma. Entonces eran 11 crates. Hoy son 53 en la `.so`, 88 en `Cargo.lock`, con los *scripts* de compilación de `blake3`, `constant_time_eq`, `jni`, `libc` y `thiserror` y tres crates de macros de procedimiento (`jni-macros`, `jni-sys-macros` y `thiserror-impl`). Todo ese código corre antes del paso que recibe la clave de subida.
- **Impacto:** la clave de subida es el activo más valioso del proyecto. Los mitigantes siguen (`Cargo.lock` con sumas, `--locked`, `needs: [nucleo]`), y el riesgo sigue siendo bajo, pero la superficie se ha multiplicado por cinco y volverá a crecer en la parte 2.
- **Corrección:** adelantar a la 1.10 la segunda opción de FA0-02: las tres `.so` se compilan en el trabajo `nucleo`, sin secretos, se suben como artefacto con su SHA-256, y `build-firma` y `play-bundle` las descargan, comprueban la suma y empaquetan sin `cargoAndroid` (Ruling R-E, §6).

### [Menor] AD-11: el NDK y la plataforma, sin suma

- **Dónde:** `build-apk.yml:99`, `:105`, `:334`, `:513`, `:638`, `:642`. La §8 del diseño pide el NDK «con la versión fijada y su suma».
- **Qué pasa:** `sdkmanager` instala `ndk;30.0.16248370` y `platforms;android-37.0` por versión. Las piezas del NDK (libunwind, los *builtins*) acaban dentro de la `.so`.
- **Corrección:** comprobar el SHA-256 del paquete del NDK tras instalarlo, o descargarlo como zip con la suma fijada, como hace EgtKorin (`compatibilidad-egtkorin.md`, §10, punto 7).

### [Menor] AD-12: dos comentarios de `kdf.rs` que no dicen lo que hace el código

- **Dónde:** `nucleo/src/prim/kdf.rs:661-662` (m-5 del repaso de la 1.5, ya apuntado: el KDoc de `la_sonda_no_aborta` promete una rama que ningún test recorre) y `:223` (la documentación de `scrypt` dice que sondea «con [`reservar`]», y desde la ronda de menores lo hace `sondear`, que va directa al sistema).
- **Corrección:** las dos en la ronda de menores de la 1.7, con el test de `sondear(isize::MAX.cast_unsigned())` que ya pide m-5.

### [Menor] AD-13: la publicación sigue con el flujo que falló en la 2.1.3

- **Dónde:** `build-apk.yml:586` (`softprops/action-gh-release` adjunta a una *release*); `docs/PUBLICAR.md` §2 y §3.7.
- **Qué pasa:** es el fallo conocido de `v2.1.3`. No afecta a la 3.0 hasta su etiqueta, pero la GPL añade una obligación nueva en ese mismo paso (el código fuente de cada versión, O-7 del Abogado).
- **Corrección:** crear la *release* al final de la cadena, con todos sus archivos, como propone `compatibilidad-egtkorin.md` (§10, punto 1). Puerta de `v3.0.0`, en la parte 7.

### Info

- **AD-14.** `entrada` (`nucleo/src/jni.rs:48-68`) devuelve `R::default()` (un array nulo) si `lanzar` (`:76`) no consigue lanzar `NucleoException`. Solo pasa si ya hay otra excepción de Java pendiente que no se pudo limpiar, y esa excepción se propaga al volver a Kotlin, así que el nulo no llega a usarse. Sin cambio.
- **AD-15.** `comprobar` (`kdf.rs:74-89`) replica `checkSane` con el montón de Java, como pide «mismas firmas». Pero los bloques de Argon2 ya salen de la memoria nativa (`:206-213`), que ese montón no limita. El texto `*_NO_MEMORY` solo sale si falla `try_reserve`; con memoria nativa de sobra en apariencia, el sistema puede matar el proceso después (R-11, ya con nombre). Medirlo en la 1.8 con el coste máximo (128 MiB) y en la 1.9 en arm64.
- **AD-16.** `sellar` y `abrir` rechazan un *nonce* que no sea de 12 bytes; Bouncy Castle aceptaba otros tamaños en GCM. Todos los llamantes de `main` que he mirado pasan 12 bytes. Se repite el inventario en la 1.8, llamante por llamante, antes de cambiar `Crypto.aead`.
- **AD-17.** Los bloques de Argon2 van en `Zeroizing<Vec<Block>>` y, al soltarse, los pone a cero también el asignador: 128 MiB escritos dos veces con el coste máximo. Es correcto; solo es tiempo. Entra en la medida de la 1.9.
- **AD-18.** `cargo deny` avisa de que `BSD-2-Clause` e `ISC` están permitidas y ningún crate las usa, y de dos versiones de `syn` (solo en macros). Se repasa cuando `deny.toml` cambie por la licencia.
- **AD-19.** Las copias de trabajo de `hmac` y `hkdf` en la pila no se borran (`nucleo/Cargo.toml:28-31`, límite con nombre de la 1.3). Sigue abierto hasta que el canario de la parte 3 mida las pilas (R-13).
- **AD-20.** Los tests comparan Rust con el oráculo sobre datos generados hoy. Ningún archivo real anterior (`SG1:`, `.sgenc`, una bóveda v2 a v4, una copia) ha pasado aún por Rust, porque la app todavía no lo usa. La regla «no romper datos existentes» exige esos tests en la 1.8, en el mismo commit que el cambio de `Crypto.kt`.

## 5. Revisión por zonas pedidas

### 5.1 Criptografía e igualdad con `v2.1.2`

- **Contraseñas** (`nucleo/src/prim/contrasena.rs:79`). `codificar` reproduce `utf8Of` de `v2.1.2`, con la regla de Bouncy Castle 1.80 en `Existente` y el rechazo en `Nueva`. `ContrasenaDiferencialTest` lo compara con el oráculo en los tres usos, con un 20 % de sustitutos sueltos y los casos límite.
- **Resúmenes, HMAC y HKDF** (`resumen.rs:93`, `:106`, `:136`, `:169`). Seis resúmenes frente a `HashLab` y `MessageDigest`, 1 000 casos y los bordes de bloque (`ResumenDiferencialTest.kt:47-65`). HKDF frente a `rawKeyHkdf` y `cascadeKey`, con las etiquetas escritas como literales en el test (`:126-150`). `hmac_sha256` y `hmac_sha512` no tienen llamante todavía.
- **AEAD y Cascada** (`aead.rs:73-82`, `:182-201`). Las etiquetas (`seguridad-cascade-AES_256_GCM`, `…TWOFISH_256_GCM`, `…SERPENT_256_GCM`), el orden (AES, Twofish, Serpent; al revés para abrir), el mismo *nonce* y los mismos datos asociados en cada capa son los de `Crypto.kt` de `v2.1.2` (oráculo, `crypto/Crypto.kt:332-336`, `:364`). `AeadDiferencialTest` compara los seis algoritmos en los dos sentidos (300 casos cada uno, hasta 70 000 bytes) y Serpent directamente contra `SerpentEngine`. `aes-gcm` 0.11.1 comprueba la etiqueta antes de descifrar (`aes-gcm-0.11.1/src/lib.rs:298-305`), y un fallo no deja texto en claro.
- **KDF** (`kdf.rs:116-212`, `:226-256`, `:286`). Argon2id versión 0x13 con el vector de la RFC 9106; `comprobar` igual que `checkSane`, también con montones negativos; scrypt con las comprobaciones de la RFC 7914 que el crate no hace; PBKDF2 con SHA-256 y SHA-512.
- **Primitivas de la lista aprobada.** Todo sale de RustCrypto, `blake3` y `zeroize`. El código propio solo compone: GCM genérico sobre Twofish, Serpent y Camellia (`AesGcm<C, U12>`), y la Cascada, que es el formato de `v2.1.2` y no una construcción nueva. No hay criptografía propia.

**Conclusión:** sin hallazgos en el código. La igualdad está demostrada en x86_64 de escritorio y solo ahí (AD-03).

### 5.2 La frontera JNI

- **`unsafe`.** Están todos documentados con su `SAFETY` (`lib.rs:2`, `:7` lo exigen). En el puente son las firmas de `NativeMethod` (`jni.rs:381-405`, `:579-627`, `:649-696`), `register_native_methods` (`:706`) y `JavaVM::from_raw` (`:721`). Fuera, el asignador (`asignador.rs:31-86`), `sondear` (`kdf.rs:273`, `:279`) y el arnés de la prueba (`prueba_abort.rs:85`, `:105`, solo con su *feature*). No he encontrado ninguno no sólido, y Miri no encuentra nada.
- ***Panics*.** Cada entrada pasa por `entrada` (`jni.rs:48`), con `catch_unwind`; `JNI_OnLoad` tiene el suyo (`:715`) y deja el *hook* vacío (`:716`). `soltar` atrapa el *panic* del `Drop` de la carga (`:70-71`).
- **Propiedad y borrado.** Los secretos entran con `Get*ArrayRegion` a un búfer propio (`copiar_bytes`, `:109`; `copiar_utf16`, `:124`; `copiar_fijo`, `:193`), nunca con un `jstring` ni con los elementos del array (`NucleoFuenteTest.nadaDeJString`). `aead_y_entregar` (`:238`) suelta los datos de entrada antes de entregar.
- **Memoria agotada.** `reservar` (`prim/mod.rs:13`) convierte el fallo en `SinMemoria`, y el inyector de fallos lo prueba en cada primitiva desde la JVM. La excepción es scrypt (R-15), sin llamante (`NucleoFuenteTest.kt:27-41`).
- **Abortos.** El inventario de `fa0-10-abort.md` §1 es correcto y sigue vigente para el código de hoy. Lo que falta es la prueba en un dispositivo (AD-04).

### 5.3 Cadena de suministro

- `Cargo.lock`: 88 crates, 53 en la `.so`; solo crates.io; `cargo deny` y `cargo audit` en verde hoy.
- `NOTICE` coincide con `cargo` (53 de 53) y el barrido de cabeceras pasa.
- CI: `permissions: contents: read` arriba (`build-apk.yml:14-15`); solo `release-apk` escribe (`:573-574`); las acciones, fijadas por SHA; las herramientas, por versión y con `--locked`; `build-firma`, `release-apk` y `play-bundle` esperan a `nucleo` (`:230`, `:570`, `:598`).
- Los secretos de la firma solo están en el paso de empaquetado, y solo con una etiqueta o a mano desde `main`.
- Pendiente: AD-09, AD-10 y AD-11. La `.so` (16 KB, símbolos, ABI) no la he podido comprobar aquí.

### 5.4 Reglas del proyecto y Rulings

- **«Mismas firmas» y «no romper datos existentes»:** `app/src/main/java/app/seguridad/crypto/` no cambia (dos líneas de comentario). Los demás cambios de `main` son el arranque del núcleo, la pantalla sin núcleo y ajustes mecánicos de Kotlin 2.5 (`val _ = runCatching { … }`).
- **Privacidad del dueño:** en el rango no hay correos, rutas de su máquina ni modelo de móvil. Los 57 commits no llevan `Co-Authored-By`.
- **Nombres de modelo:** una infracción (AD-01).
- **Manifiesto:** los dos `uses-library` de `androidx.window` se quitan y `check-manifest.sh` los rechaza; B-2 sigue siendo la única diferencia.
- **Textos:** ninguno publicado habla de la velocidad de Twofish ni de «tiempo constante» de los cifrados (Ruling de R-14). La única mención es la descripción de `subtle` (AD-08).

### 5.5 Calidad de los tests

- **Fallarían ante un cambio.** Los diferenciales usan semillas fijas, comparan en los dos sentidos y añaden vectores oficiales del lado de Rust, así que un error compartido con el oráculo no pasa inadvertido. Los tests de fuente incluyen su control positivo (por ejemplo, `NucleoFuenteTest.kt:38-40`).
- **Lo que falta probar:**
  1. otras arquitecturas, el perfil de *release* y ART (AD-03);
  2. datos reales anteriores por la ruta de Rust (AD-20);
  3. Miri en `prim::kdf` dentro de la CI (AD-06);
  4. entradas del tamaño máximo real (una bóveda o una copia en su tope) por `Nucleo.aead`, con la memoria medida (AD-15);
  5. `NucleoPuenteTest.elHookNoEscribe` lee la salida estándar entera antes que la de error; si un día la hija escribiera mucho en la de error, se quedaría bloqueada. `NucleoCargaTest` ya lo resuelve con un archivo.

### 5.6 Riesgos con nombre abiertos

| Riesgo | Estado | ¿Bloquea? |
|---|---|---|
| FA0-10 (lo que queda al abortar) | Sin prueba en dispositivo | Sí: el APK de la 1.8 y el PR de la parte 1, hasta cumplir R-D |
| Gboard; copiar y cortar | Sin prueba | Sí: el PR de la parte 1, hasta cumplir R-D |
| R-14 (Twofish lento y de tiempo variable) | Con nombre; medida de arm64 pendiente | La etiqueta `v3.0.0`, no el PR |
| R-15 (scrypt puede abortar) | Con nombre; sin llamante | No, hasta la parte 5 |
| R-11, R-12, R-9, R-13 | Con nombre | No. R-13 espera al canario de la parte 3 |
| R-4, R-5 (crates sin auditoría conocida) | Con nombre | No. R-5 gana peso: Camellia se ofrece para lo nuevo |
| FA0-02 (compilar en el *runner* de la firma) | Aceptado hasta la parte 7 | No, pero se adelanta (AD-10) |
| FA0-08 (el APK de *release* en un emulador) | Pendiente | El PR de la 3.0 entera; se adelanta con AD-03 |
| La BOM de Compose 2026.09.00 | Excepción con nombre | No |
| La parte 0 bis (el campo propio) | Pendiente | La parte 4 |
| C-3 (los `SEGURIDAD_*` en *Repository secrets*) | Heredado de la 2.0 | No; es del dueño |

## 6. Decisiones del director

- **Ruling R-A (AD-01):** la línea `progress.md:144` se reescribe sin nombres de modelo antes de cualquier otro commit — porque rompe una regla del dueño y deja `build` y `jvm-check` en rojo — coste si es un error: ninguno; la configuración de papeles no se pierde, vive en la sesión.
- **Ruling R-B (AD-02):** cada tarea de la 3.0 se cierra con una ejecución a mano de la CI en verde sobre la rama (`build`, `jvm-check` y `nucleo`), con su número en el registro; la primera, ahora — porque el contenedor se puede perder otra vez y la evidencia local se va con él — coste si es un error: unos minutos de CI por tarea.
- **Ruling R-C (AD-03):** antes de que la app escriba un solo dato cifrado por Rust (tarea 1.8), el núcleo lleva una autoprueba de respuestas conocidas, y la CI prueba el perfil de *release*, los *backends* por software y, si `qemu` lo permite, aarch64 y armv7. La autoprueba usa solo vectores oficiales o del oráculo, corre fuera del hilo principal y, si falla, deja la app en la pantalla de fallo del núcleo sin crear ni tocar nada — porque es la única comprobación que corre en el procesador real de cada usuario, y ni la CI ni el dueño pueden probar hoy un móvil — coste si es un error: unos milisegundos al arrancar y unas cien líneas de Rust con sus tests; si no se hace y un *backend* falla en algún móvil, datos que nadie más puede abrir.
- **Ruling R-D (AD-04), cómo se cierran las puertas del móvil sin el móvil del dueño:**
  1. **Primero, un emulador.** Un trabajo de CI a mano con un emulador x86_64 instala el APK de prueba de FA0-10 y lee el informe de cierre (la app ya lo sabe leer; en una imagen sin Play se puede leer además con `adb root`). Si el control positivo sale, FA0-10 tiene su «antes». El mismo trabajo cubre FA0-08. Que el *runner* de GitHub tenga aceleración suficiente está **por comprobar**.
  2. **No se instala ningún manejador de señales** (candidato B) sin un «después» medido en ese emulador. Un manejador sin probar puede romper ART y es peor que el riesgo que quiere tapar.
  3. **Se aplica ya el candidato A como regla:** con un secreto vivo, toda reserva pasa por `reservar`; los secretos de tamaño fijo van en `Zeroizing`; el inventario de salidas por `abort` de `fa0-10-abort.md` §1 se repite en cada parte.
  4. **Lo que quede sin medir va al PR como riesgo con nombre R-16:** «Si el núcleo se cierra por un `abort`, el informe de fallo del sistema guarda los registros y hasta 256 bytes de memoria alrededor de cada uno, y puede incluir parte de un secreto. Solo lo leen el sistema, quien tenga root y quien reciba un informe de errores del móvil.»
  5. **Gboard y copiar y cortar:** en un emulador con Gboard, en el ordenador del dueño si quiere (que un emulador sin su cuenta no tenga la misma restricción está **por comprobar**) o en la CI. Sin esa prueba, van al PR como riesgo con nombre, nunca como probadas.
  6. **La medida de arm64 (R-14)** sigue siendo puerta de la etiqueta y necesita un móvil real. Hay dos caminos, los dos **por comprobar** y de decisión del dueño: instalar por USB con `adb` desde su ordenador, o la pista de pruebas internas de Google Play con el AAB firmado.

  — porque el dueño delegó la decisión y pidió que nada sin probar se presente como probado — coste si es un error: un fragmento de secreto en un informe de fallo que solo lee quien ya tiene el móvil comprometido o recibe un informe de errores; hoy no hay ningún camino conocido que aborte con un secreto vivo (scrypt no tiene llamante).
- **Ruling R-E (AD-10):** la compilación de las `.so` sale del *runner* de la firma en la tarea 1.10, no en la parte 7 — porque la superficie se ha multiplicado por cinco y crecerá en la parte 2 — coste si es un error: medio día de trabajo en la CI adelantado.
- **Ruling R-F (orden):** la tarea 1.7 puede empezar ya desde `2663954`, tras R-A y R-B. La 1.8 puede escribir código y tests, pero no entrega APK hasta cumplir R-C y los puntos 1 a 4 de R-D — porque es la primera tarea en la que un dato del usuario depende de Rust — coste si es un error: unos días de espera en la entrega del APK de la parte 1.

## 7. Inventario para el paso a GPL-3.0-only

Solo es el inventario técnico de lo que ya está hecho. El dictamen es `abogado-3.0-gplv3.md` (O-1 a O-14) y el modelo, `compatibilidad-egtkorin.md` §9. Lo que sigue lo he comprobado en los archivos; marco lo que esos dos documentos no nombran.

| Qué | Dónde | Nota |
|---|---|---|
| El texto de la licencia | `LICENSE` | O-2 |
| La cabecera | `NOTICE:1-4` | O-3. Los términos de la §7 no se añaden (decisión del dueño, `progress.md:150`) |
| El crate propio | `nucleo/Cargo.toml:5` | O-9 |
| `cargo deny` rechazaría el crate propio | `nucleo/deny.toml:14-24` | O-9: una excepción solo para `clavero_nucleo`, sin añadir la GPL a `allow` |
| La elección entre licencias de cada crate | `scripts/nucleo/licencias-crates.sh` (prefiere Apache-2.0 y luego MIT) y `NOTICE:39-47` | **No nombrado.** La frase «with the licence Clavero uses for it» y el motivo de elegir Apache-2.0 («la de la app») cambian de sentido; lo decide el Abogado |
| El test de licencias de crates | `CrateLicensesTest.kt:38`, `:115` | O-9 |
| La regla de dependencias | `CLAUDE.md:224`, `README.md:194`, `.github/pull_request_template.md:10` | O-8. **La plantilla del PR no está nombrada** |
| El comentario de `checkLicense` | `app/build.gradle.kts:145-146`, `config/allowed-licenses.json` | O-9 |
| Licencias en la app | `LicensesScreen.kt:28-45`, `SettingsScreen.kt:829` | O-6 |
| El README | `README.md:7`, `:9`, `:204`, `:211` | O-10. La línea `:204` dice que las licencias GPL de otras apps «no son compatibles con la Apache-2.0»: pierde su motivo, pero la regla «nunca se copia código de otras apps» sigue |
| El diseño de la 3.0 | §2 (antiobjetivo «una dependencia con licencia copyleft»), §17 (O-1, O-2, RA-1, RA-3) | **No nombrado.** Lleva una nota de corrección, no se reescribe |
| Las puertas de licencias ya dictaminadas | `abogado-parte-0-licencias.md`, `abogado-parte-1-licencias.md` (R-2 sobre `blake3` y el código «GPL-2.0 OR MIT») | **No nombrado.** `NucleoFuenteTest.blake3SinHexadecimalDeBlake3` se queda; si esa regla sigue haciendo falta con la licencia nueva lo dice el Abogado |
| El oráculo | `app/src/test/java/app/seguridad/oraculo/**` | Código del propio dueño, publicado con Apache-2.0 en `v2.1.2`; es solo de tests |
| La publicación | `build-apk.yml:586`, `docs/PUBLICAR.md` | O-7 y AD-13: van juntos |
| La política y la ficha | `docs/privacidad.html:25` («su código es abierto (Apache-2.0)»); `docs/ficha-google-play.md` no nombra la licencia | O-10. Cambiar la política mueve su fecha (el día de la fusión) y obliga a copiarla a `gh-pages` el mismo día; la web y el manual de `gh-pages` no los he podido mirar desde esta rama |
| Los tests de textos | `FinalLegalReviewTest.kt`, `CrateLicensesTest.kt` y los que fijan `CLAUDE.md` y el README | O-9. Fallarán al cambiar los textos; se ajustan en el mismo commit |

**Una comprobación para el director del cambio:** hoy, las 53 licencias elegidas de la `.so` (Apache-2.0, MIT y BSD-3-Clause) y las de la biblioteca estándar y el NDK no impiden el cambio según el dictamen (§3 del Abogado). El cambio no toca ningún crate ni ningún formato.

## 8. Lo que está bien

- Ningún dato de usuario depende todavía de Rust: el orden del plan (primitivas, tests y después la app) deja margen para arreglar AD-03 antes de que importe.
- Un *panic* nunca cruza la frontera ni escribe nada, y hay un test en un proceso aparte que lo comprueba.
- El asignador que pone a cero no delega nunca en `realloc`, y `reservar` convierte la falta de memoria en un código en todas las primitivas menos scrypt, que está cercada por un test de fuente.
- Los diferenciales contra el oráculo están bien hechos: semillas fijas, dos sentidos, bordes de bloque y de trozo de JNI, y vectores oficiales del lado de Rust.
- Las decisiones difíciles están escritas con su coste (R-14, R-15) y ninguna se ha resuelto escribiendo criptografía propia.
- `NOTICE`, Licencias y `cargo` dicen lo mismo, y un *script* vigila los avisos en las cabeceras del código de terceros.
- La CI tiene los permisos mínimos y todo fijado.

## 9. Siguientes pasos, por orden

1. **AD-01:** reescribir `progress.md:144` (R-A).
2. **AD-02:** lanzar la CI sobre la rama y apuntar el número (R-B).
3. **AD-05 y AD-12:** en la ronda de menores de la 1.7, con m-5.
4. **Tarea 1.7**, desde `2663954`.
5. **AD-03:** `--release`, los *backends* por software y `qemu` en el trabajo `nucleo`; AD-06 en el mismo cambio.
6. **AD-04:** el trabajo del emulador (punto 1 de R-D), con FA0-10 y FA0-08.
7. **Tarea 1.8:** con la autoprueba (R-C), el inventario de `KdfLock` rehecho (AD-07), el de los *nonces* (AD-16), los datos reales anteriores (AD-20) y la medida de memoria (AD-15).
8. **Tarea 1.10:** AD-08, AD-09, AD-10 y AD-11.
9. **El cambio de licencia**, en su propio commit y con su etiqueta previa, según O-14 del Abogado; AD-18 con él.

## Revisión experto-seguridad-cripto

- **Modelo de amenaza:** el mismo de la auditoría de la parte 0 (`final-audit-parte-0.md`, «Alcance y modelo de amenazas»), más uno nuevo desde la parte 1: que el núcleo dé bytes distintos de los de `v2.1.2` y deje datos ilegibles.
- **Primitivas:** solo las de la lista aprobada (`nucleo/Cargo.toml:19-38`); el código propio compone y no inventa (`aead.rs:73-82`, `:86-94`). Sin hallazgos.
- **Igualdad con `v2.1.2`:** etiquetas, orden y *nonce* de la Cascada (`aead.rs:73-82`, `:201`) frente al oráculo (`crypto/Crypto.kt:332-336`); `comprobar` frente a `checkSane` (`kdf.rs:74-89`); `codificar` frente a `utf8Of` (`contrasena.rs:79`). Demostrada con 2 804 tests en verde hoy, en x86_64 (AD-03 para lo demás).
- **Autenticación antes de descifrar:** `aes-gcm-0.11.1/src/lib.rs:298-305`. Los seis algoritmos rechazan un bit cambiado en cualquier byte (`AeadDiferencialTest.kt:100-141`).
- **Tiempo constante:** las etiquetas las comparan los crates. Twofish (R-14) y Camellia (R-5) usan tablas indexadas por datos secretos; está con nombre y ningún texto dice lo contrario. `subtle` no se usa (AD-08).
- **Borrado:** `Zeroizing` y `Secreto` en cada copia del puente (`jni.rs:109`, `:124`, `:193`), más el asignador (`asignador.rs:65-69`). Límite con nombre: la pila de `hmac` y `hkdf` (AD-19).
- **Sin registros:** `log` apagado al compilar (`nucleo/Cargo.toml:16`), *hook* vacío (`jni.rs:716`), y `comprobar-so.sh` rechaza `liblog` (no ejecutado hoy).
- **Cadena de suministro:** `cargo deny` y `cargo audit` en verde hoy; AD-09, AD-10 y AD-11 abiertos.
- **No se rebaja nada para cerrar antes:** AD-03 y AD-04 son Importantes aunque hoy no haya ningún dato en riesgo, porque lo habrá en la tarea 1.8.

## Revisión Ingeniero Móvil Senior

- **Ciclo de vida:** la carga del núcleo va antes que el contenedor (`SeguridadApp.kt`, `MainActivity.kt:42`, `:54`, `:88-144`) y `Clipboard.kt:34` ya no lo crea sin núcleo (FA0-03, arreglado).
- **R8:** `app/proguard-rules.pro:15-16` conserva los métodos nativos de `NucleoNativo` y el constructor de `NucleoException`. Nunca se ha comprobado en ART (AD-03, punto 3).
- **Páginas de 16 KB y ABIs:** `cargoAndroid` enlaza con `max-page-size=16384` para las tres ABIs; la comprobación estática existe y no la he podido repetir. Falta la dinámica (un emulador).
- **Memoria (MASVS-RESILIENCE no aplica; MASVS-STORAGE y MASVS-CODE sí):** la memoria nativa no la limita el montón de Java (AD-15, R-11). A medir en arm64.
- **Concurrencia:** la guarda de Rust espera y no llama a Kotlin con el cerrojo tomado (`kdf.rs:91-106`), así que no puede bloquearse con `KdfLock`. El inventario de llamantes hay que rehacerlo (AD-07).
- **Manifiesto y permisos (MASVS-PLATFORM):** sin cambios salvo los dos `uses-library` quitados; la variante `pruebaAbort` quita `MainActivity`, tiene otro identificador y `check-manifest.sh --release` la rechaza.
- **Red (MASVS-NETWORK):** el núcleo no tiene red; `deny.toml:35-62` lo prohíbe por nombre.
- **Publicación:** AD-13 y la obligación nueva del código fuente (O-7) van en el mismo paso.
- **Pruebas en el dispositivo:** ninguna hecha en toda la 3.0 (AD-04); es la carencia mayor de esta zona.

## Revisión Doctor Rust PhD

- **Método:** `cargo fmt`, `clippy` con `pedantic` y `-D warnings`, `cargo test` en cinco configuraciones y Miri en tres módulos, todo en verde hoy (§3).
- **`unsafe` y FFI:** todo documentado (`lib.rs:2`, `:7`); `sondear` (`kdf.rs:262-281`) reserva y libera con el mismo `Layout` y no lee ni escribe el bloque; el `realloc` del asignador no delega (`asignador.rs:72-86`). Sin hallazgos de solidez. Falta Miri en la CI para `prim::kdf` (AD-06).
- ***Panics* y errores:** `overflow-checks = true` en *release* (`nucleo/Cargo.toml:56`), `catch_unwind` en cada entrada (`jni.rs:48`, `:715`), y los códigos son estables (`error.rs`, test `codigos_estables`).
- **Perfiles:** `[profile.dev.package.{twofish,argon2,blake2}]` con `opt-level = 3` (`nucleo/Cargo.toml:65-76`) solo afecta a la `.so` de los tests; es lo que hace que el binario probado se parezca aún menos al publicado (AD-03).
- **Dependencias:** `subtle` sin usar (AD-08); dos versiones de `syn`, solo en macros (AD-18).
- **Documentación:** dos comentarios desfasados (AD-12). `hmac_sha256` y `hmac_sha512` llevan `expect(dead_code)` hasta que tengan llamante.
- **Propuesta de `compatibilidad-egtkorin.md` que apoyo:** `rust-version` en el manifiesto y un `compile_error!` si alguien cambia a `panic = "abort"`, que rompería el foco 1 del diseño.

## Textos para el Abogado Digital (revisión final)

1. **El riesgo con nombre R-16** (§6, R-D, punto 4), si llega al PR: «Si el núcleo se cierra por un `abort`, el informe de fallo del sistema guarda los registros y hasta 256 bytes de memoria alrededor de cada uno, y puede incluir parte de un secreto. Solo lo leen el sistema, quien tenga root y quien reciba un informe de errores del móvil.»
2. **El texto que vería el usuario si falla la autoprueba** (R-C). Propuesta: reutilizar `NUCLEO_INTERNO` o `NUCLEO_NO_CARGA` («Esta copia de Clavero está incompleta o dañada. Vuelve a instalarla desde donde la descargaste.»), sin texto nuevo. Si hace falta uno nuevo, pasa por el Abogado antes.
3. **La entrada de `subtle` en Licencias** (`LicensesScreen.kt:43`), que describe un crate que hoy no se usa (AD-08).
4. **La línea del registro sobre los papeles** (AD-01), reescrita sin nombres.
5. **Los textos de la licencia que el dictamen no nombra** (§7): la frase de `NOTICE:39-47` sobre la licencia elegida para cada crate, la plantilla del PR (`.github/pull_request_template.md:10`), `README.md:204` y la nota de corrección del diseño.
6. **Ningún texto de este informe se publica** fuera de `docs/superpowers/handoff/`. Esta revisión la ha hecho el propio proyecto, y ningún texto publicado debe presentarla como hecha por terceros (O-1 de la 2.1.2).
