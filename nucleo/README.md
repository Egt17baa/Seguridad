# El núcleo de Clavero en Rust (3.0, en construcción)

`clavero_nucleo` es el núcleo nuevo de Clavero. Se compila como `libclavero_nucleo.so` y la app lo carga con `System.loadLibrary` desde `app.seguridad.nucleo.Nucleo`. La 3.0 se hace por partes (diseño `docs/superpowers/specs/2026-12-08-clavero-3.0-nucleo-rust-design.md`, plan `docs/superpowers/plans/2026-12-08-clavero-3.0.md`). La parte 0 puso los cimientos y la parte 1, las primitivas:
- `src/error.rs`: los códigos que cruzan a Kotlin (`Codigo`), sin texto.
- `src/secreto.rs`: `Secreto<T>`, que se pone a cero al soltarse, y `BufferUtf16`.
- `src/asignador.rs`: el asignador global, que pone a cero cada bloque al liberarlo y al moverlo con `realloc`.
- `src/jni/mod.rs`: `JNI_OnLoad`, `RegisterNatives` y las entradas, que nunca dejan salir un *panic* a la JVM y no escriben nada en `logcat`.
- `src/jni/formatos.rs`, `src/jni/boveda.rs` y `src/jni/pk.rs`: las entradas de los formatos (parte 2), un archivo por carril, cada uno con su clase de Kotlin (`NucleoFormatos`, `NucleoBoveda` y `NucleoPk`).
- `src/formato/`: los formatos (parte 2); `cabecera.rs`, la cabecera de `SG1:` y `.sgenc` y la clave que sale de ella; `texto.rs`, los `SG1:` enteros, `flujo.rs`, los `.sgenc` por lotes, `base64.rs`, sus dos lecturas de Base64url (la del JDK y la canónica), y `sobre.rs`, la bóveda: la clave de los datos envuelta con la maestra, y los datos sellados.
- `src/manejador.rs`: la tabla de lo que sigue vivo entre dos llamadas (flujos e identidades, nada más). Kotlin tiene un número, y lo suelta en un `finally`.
- `src/cierre.rs`: el cierre sin informe (parte 1, tarea 1.6): en Android, ante un fallo nativo, el proceso se cierra con `_exit(128 + señal)` antes de que el sistema escriba su informe. Quien necesite la traza de un cierre: `adb shell setprop debug.ignoreappsignalhandler 1`, y volver a abrir la app.
- `src/prim/`: las primitivas (parte 1), sobre los crates de RustCrypto: `aead.rs` (los cifrados y la Cascada), `kdf.rs` (Argon2id, scrypt y PBKDF2, con la guarda que las pone en fila), `resumen.rs` (los resúmenes, HMAC y HKDF), `contrasena.rs` (la codificación de las contraseñas) y `autoprueba.rs` (la autoprueba al arrancar).
- `src/marcadores.rs`: las marcas de las *features* de prueba, que la CI busca en la `.so` de *release* (I-1).

## Compilar y probar

```bash
cargo fmt --check
cargo clippy --all-targets --all-features -- -D warnings
cargo test --locked
cargo test --locked --features canario
cargo test --locked --features prueba-abort
cargo test --locked --features prueba-campo
cargo +nightly-2026-11-15 miri test --locked --test asignador   # Miri, donde hay unsafe
cargo +nightly-2026-11-15 miri test --locked --lib secreto
cargo +nightly-2026-11-15 miri test --locked --lib prim::kdf
cargo +nightly-2026-11-15 miri test --locked --lib borra        # lo que queda de un cifrado al soltarlo, y de un manejador
cargo +nightly-2026-11-15 miri test --locked --lib manejador    # la tabla de manejadores entera, con sus hilos
cargo +nightly-2026-11-15 miri test --locked --lib flujo        # los archivos cifrados, por lotes
cargo +nightly-2026-11-15 miri test --locked --lib formato::sobre   # el sobre de la bóveda, salvo lo que deriva
export MIRIFLAGS="-Zmiri-env-set=PROPTEST_CASES=8 -Zmiri-env-set=PROPTEST_DISABLE_FAILURE_PERSISTENCE=true"   # para las seis siguientes
cargo +nightly-2026-11-15 miri test --locked --lib boveda::     # el texto y el JSON de la bóveda
cargo +nightly-2026-11-15 miri test --locked --lib bloque::
cargo +nightly-2026-11-15 miri test --locked --lib prim::contrasena
cargo +nightly-2026-11-15 miri test --locked --lib prim::resumen
cargo +nightly-2026-11-15 miri test --locked --features prueba-campo --lib campo
cargo +nightly-2026-11-15 miri test --locked --features prueba-campo --lib secreto
bash ../scripts/nucleo/comprobar-twofish.sh --tests   # la copia de twofish: el crate publicado más el parche, y sus tests
bash ../scripts/nucleo/fuzz.sh todos 1800        # el *fuzzing* de los analizadores, a mano (`fuzz/`); sus semillas pasan en cada `cargo test`
cargo deny --locked check                       # licencias, fuentes y crates prohibidos
```

Los tests de la JVM usan la `.so` de linux (tarea `cargoHost` de `gradle/nucleo.gradle.kts`, con `--features test-rng,prueba-campo`). La del APK la compila `cargoAndroid` con `cargo-ndk`, para arm64-v8a, armeabi-v7a y x86_64, con páginas de 16 KB; `scripts/nucleo/comprobar-so.sh` comprueba cada una.

La *feature* `prueba-abort` (tarea 1.6 de la parte 1, la puerta FA0-10) solo la usa la variante `pruebaAbort` de la app, que no se publica (`cargoAndroidPruebaAbort`); `comprobar-so.sh` la rechaza por su marcador. Véase `docs/superpowers/handoff/sdd-3.0/fa0-10-abort.md`. La *feature* `prueba-campo` (parte 0 bis) es lo mismo para la variante `pruebaCampo` (`cargoAndroidPruebaCampo`), el prototipo del campo de contraseña propio: `src/campo.rs`, el texto de cada campo, y `src/prueba_campo.rs`, sus entradas. Véase `docs/superpowers/plans/2026-12-22-clavero-3.0-parte-0-bis.md`.

## Reglas

- La versión de Rust la fija `rust-toolchain.toml`; el NDK, `gradle/nucleo.gradle.kts`. Si cambia alguna, se repasan `NOTICE`, la pantalla de licencias y `app/src/main/assets/licenses/` (`CrateLicensesTest` falla hasta entonces).
- Solo crates de crates.io con las licencias de `deny.toml`, y cada crate nuevo se atribuye en el mismo PR (`NOTICE`, bloque «--- crates ---», que comprueba `checkCrateLicenses`). La única excepción es `terceros/twofish-tablas/`, una copia modificada del crate `twofish` 0.8.0 (`CAMBIOS.md`, dentro): nunca se edita a mano sin el parche `terceros/twofish-tablas.patch`, y `scripts/nucleo/comprobar-twofish.sh` comprueba que son lo mismo, que su `Cargo.toml` es el de siempre, que el núcleo compila esa copia y que no entra ningún otro crate por `path` ni un `.cargo/`. Límite con nombre: pasa quien cambie a la vez la copia y el parche, o el `Cargo.toml` de la copia y el script, o las órdenes o el entorno con que se llama a cargo (`--config`, `CARGO_HOME`); lo que cambia en el repositorio se ve en el PR.
- Nada de red ni de registros: `deny.toml` prohíbe esos crates, y `log` solo entra a través de `jni`, apagado al compilar.
- Cada `unsafe` lleva su comentario `SAFETY`. Los del asignador, de `secreto.rs`, de `prim/kdf.rs` y de los tests de borrado de `prim/aead.rs` se prueban con Miri en la CI, que también pasa los tests de `prim/contrasena.rs` y `prim/resumen.rs`; los de `jni/mod.rs` hablan con la JVM, que Miri no puede ejecutar, y los cubren los tests de la JVM (`NucleoPuenteTest`). Los de `cierre.rs` instalan manejadores de señales, que Miri tampoco ejecuta: los cubren sus tests, con un proceso hijo, y el emulador (`scripts/emulador/fa0-10.sh`).
- Las primitivas criptográficas, solo de la lista aprobada (la regla de `CLAUDE.md`, «Solo primitivas estándar»).
