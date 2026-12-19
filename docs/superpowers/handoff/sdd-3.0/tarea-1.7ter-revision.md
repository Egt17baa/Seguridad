# Revisión de la tarea 1.7 ter (`git diff 5ee986d 08e1c06`)

Fecha: 19-12-2026. Solo lectura.

**Veredicto: aprobada.** Ningún Crítico, Importante ni Menor; cuatro Info.

## Lo comprobado

- **Info-1 a Info-4 de la 1.7 bis** bien hechos (`check-cabeceras.sh:61-67`, `:101-108`, `:137-142`; `CLAUDE.md:224`). El script, salida 0 con `C.UTF-8` y `LC_ALL=C` (544 con cabecera, 562 exceptuados tras `3c2e7b7`). `LicenciaGplTest` 29/29 y `NucleoFuenteTest` 12/12. En un repositorio temporal: UTF-8 inválido, `ȺȺ` con MIT, `f.`, `Makefile`, CRLF, NUL tras `#!`, `SPDX-License-Identifier:\0 MIT` fallan; `ȺȺ` con GPL, `e.KT`, `-n.md` pasan. Sin falsos positivos ni agujeros nuevos.
- **La guarda de `panic = "abort"`** (`nucleo/src/lib.rs:27-32`) falla con salida 101 por todas las vías: `CARGO_PROFILE_DEV_PANIC`, `RUSTFLAGS`, `CARGO_ENCODED_RUSTFLAGS`, `CARGO_BUILD_RUSTFLAGS`, los `RUSTFLAGS` por *target* (también Android), `--config profile.release.panic`, y `cargo ndk … --release` con `CARGO_PROFILE_RELEASE_PANIC=abort`. Sin ellas, compila (también `--features prueba-abort` para Android y `cargo ndk` con el NDK 30). La nightly 1.102 con `-C panic=immediate-abort` también la activa. La prueba de cierre (`prueba_abort.rs:123`, `std::process::abort()`) no depende de la estrategia de *panic*.
- **`rust-version = "1.100"`** (`nucleo/Cargo.toml:9`) coincide con `rust-toolchain.toml` (1.100.1); Miri usa una nightly posterior; `Cargo.lock` igual.
- **`deny.toml`**: `unmaintained`/`unsound = "all"` se leen de verdad (un valor falso da error en cargo-deny 0.22.3); `deny check` OK; nada se afloja.
- **`korin-jni`** en la documentación del crate: correcto (EgtKorin `093ad8b`, `core/crates/korin-jni/src/lib.rs:85-97`), redactado de nuevo y ampliado.
- Sin datos del dueño, modelos ni *trailers*; `fmt` y `clippy -W clippy::pedantic` en verde (solo el aviso conocido de `subtle`, AD-08).

## Hallazgos (Info)

- **Info-1** (`NucleoFuenteTest.kt:195-206`): `unPanicConAbortNoCompila` solo comprueba el texto; un `#[cfg(any())]` delante o un comentario de bloque lo dejarían sin efecto sin que el test lo note. Arreglo, en la 1.10 con AD-06 y AD-08, en el trabajo `nucleo`: `CARGO_PROFILE_DEV_PANIC=abort cargo check --locked 2>&1 | grep -q 'must be built with panic = "unwind"'`; y renombrar el test (por ejemplo, `laGuardaDeAbortEstaEnLaRaiz`).
- **Info-2** (`check-cabeceras.sh:101`): una `İ` en la etiqueta se trata distinto según la locale; el resultado es seguro en las dos. Nada que hacer.
- **Info-3** (`:108`): el valor se compara con mayúsculas exactas (más estricto que SPDX, a propósito). Nada que hacer.
- **Info-4** (`nucleo/src/lib.rs:10-11`): opcional, decir «sin borrar» como §7.2 y el mensaje del `compile_error!`.

## Revisión experto-seguridad-cripto

La guarda refuerza §7.2 por todas las vías y no depende de ninguna *feature*; R-9 sigue como riesgo con nombre. `unmaintained`/`unsound` cierran la parte de configuración de AD-09. El script sigue en solo lectura, sin `eval`. Sin cambios de formato, secretos, permisos ni red.

## Revisión Ingeniero Móvil Senior

`cargoAndroid` (`gradle/nucleo.gradle.kts:59-80`) y la CI (`build-apk.yml:396-399`) no pasan `-C panic`; la *release* de Android compila con la guarda. La `.so` no cambia.

## Revisión Doctor Rust PhD

`cfg(panic = "abort")` estable, en la raíz del crate (`cdylib` y `rlib`); Cargo ignora `panic` en el perfil `test`. `rust-version` con la edición 2024 guía las actualizaciones; el test lo une al *toolchain* (`NucleoFuenteTest.kt:209-217`). Sin `unsafe` nuevo.

## Textos para el Abogado Digital (revisión final)

1. `CLAUDE.md:224`, la frase de Info-4 de la 1.7 bis (provisional).
2. `scripts/check-cabeceras.sh:140`, «a NUL in its first five lines».
3. `nucleo/src/lib.rs:5-16` (nombra `korin-jni` de EgtKorin) y el mensaje del `compile_error!` (`:29-31`). Ninguno va en el APK.
