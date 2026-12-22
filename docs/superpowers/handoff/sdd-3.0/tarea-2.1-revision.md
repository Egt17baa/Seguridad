# Revisión de la tarea 2.1

**Veredicto: aprobada.** Sin Críticos ni Importantes. Hay dos Menores, que no obligan a rehacer el commit: M-1 debe estar antes de cerrar la 2.8 y M-2 puede ir en la misma ronda. Además, tres notas.

Revisado `fd7fb2bb` en una copia propia, ya borrada. El árbol queda como estaba.

## Comprobado
- **Funciones activas** (`cargo tree`, tres ABI). Son las que dice el informe.
  - `getrandom`, `rand` y `fiat-crypto` no están en el grafo normal de ninguna ABI. `serde` ni siquiera está en `Cargo.lock`.
  - `lizard`, apagada. Ningún crate nuevo activa `std`: el `num-traits/std` que se ve en el árbol completo viene de `proptest`.
  - `rand_core` entra con `[]`.
- **Crates anteriores.** Ninguna línea quitada en `Cargo.lock` y ninguna versión cambiada. Sí cambian las funciones activas de tres crates, como declara el informe:
  - `crypto-common` gana `rand_core`; `hybrid-array`, `ctutils` y `extra-sizes`; `zeroize`, `zeroize_derive`.
  - En su código fuente, esas funciones solo añaden *traits*, tamaños y una macro. Los crates de cifrado de la parte 1 conservan sus funciones activas.
- **`deny.toml`.** Solo añade cuatro `deny-multiple-versions`. `cargo deny --locked check`: todo ok.
- **Avisos (OSV, hoy).** `hpke` 0.15.3, `ml-kem` 0.3.7 y `curve25519-dalek` 5.1.0, sin avisos. El control 5.0.0 da RUSTSEC-2026-0620.
- **`build.rs` nuevos, dos.** No usan la red ni escriben fuera de lo normal.
  - `curve25519-dalek`: lee variables de Cargo y la versión de `rustc`, y elige el código de curvas.
  - `num-traits`: `autocfg` compila una expresión de prueba.
- **Macros nuevas, dos.** `zeroize_derive` y `curve25519-dalek-derive` (esta, solo en x86_64). No usan `std::fs`, `env`, `process` ni `net`.
- **NOTICE.** Igual que `licencias-crates.sh`: 69 crates. Los cinco textos nuevos coinciden con los de los crates. El barrido, en verde.
- **Tests de Rust.** 77, 7 y 3, en verde.
- **Tamaño.** `.so` antes y después, con el NDK 30:

| ABI | Antes | Después |
|---|---|---|
| arm64 | 695 896 | 695 896 |
| armv7 | 509 520 | 509 536 |
| x86_64 | 881 000 | 881 000 |

No aparece ninguna cadena de los crates nuevos. No crece porque nada los usa, como dice el informe. Mis cifras absolutas difieren de las suyas porque no usé las opciones de `cargoAndroid`; los 16 bytes de armv7 no los he investigado.

## `CrateLicensesTest`, probado con cambios a propósito
Ejecuté la clase ya compilada del árbol (13 tests, en verde sin cambios). «Lista» es la misma comparación que hace `checkCrateLicenses`, hecha con `diff`, sin Gradle.

| Cambio | Test | Lista |
|---|---|---|
| Falta `kem` (uno de los 17) | falla | falla |
| Falta `cmov` (no fijado por nombre) | **pasa** | falla |
| Sobra `zeroize_derive` | falla | falla |
| Sobra un crate inventado | falla, por el orden y por el aviso MIT | falla |
| Otra versión de `ml-kem` en NOTICE | **pasa** | falla |
| Un byte de `subtle`, sin The Go Authors, o un espacio de más en Unicode | falla | no lo mira |

El test caza los textos cambiados. Un crate cualquiera que falta o una versión distinta los caza la tarea de Gradle, no el test. La pareja cubre los tres casos, y la CI ejecuta ambos (`CrateLicensesTest.laListaEsLaDeCargo` exige que la CI llame a la tarea).

## Hallazgos

### M-1 (Menor). Falta una guarda contra la encapsulación con aleatorio elegido
- **Dónde:** `ml-kem-0.3.7/src/encapsulation_key.rs:43-45` y `x-wing-0.1.1/src/lib.rs:109-111`. No existe `nucleo/clippy.toml`.
- **Qué pasa:** el informe dice que `hazmat` «abre funciones de bajo nivel». No es exacto: en estas versiones solo cambia si `encapsulate_deterministic` sale en la documentación. La función es pública **siempre**, así que quitar `hazmat` no protegería nada.
- **Qué expone de verdad:** en los dos crates, solo esa función. `x-wing` no es dependencia directa, así que el núcleo no puede nombrarlo. Aparte, `hpke::danger::streaming_enc` también es pública siempre: crea contextos con clave y *nonce* puestos a mano.
- **Escenario:** en la 2.8 o la 2.11, alguien llama a `encapsulate_deterministic` con bytes fijos o repetidos. Compila y pasa los vectores.
- **Arreglo:** sí conviene la guarda, en `nucleo/clippy.toml` (con la cabecera SPDX):
  ```toml
  disallowed-methods = [
    { path = "ml_kem::EncapsulationKey::encapsulate_deterministic", reason = "el aleatorio elegido solo entra por ikmE, en pk/hpke.rs" },
    { path = "hpke::danger::streaming_enc::create_sender_context", reason = "clave y nonce a mano" },
    { path = "hpke::danger::streaming_enc::create_receiver_context", reason = "clave y nonce a mano" },
  ]
  ```
- **Evidencia:** probé la primera línea. El núcleo actual pasa `clippy -D warnings` y una llamada de prueba falla con `disallowed_methods`. Las dos de `hpke` no las he probado.
- **Además:** un test de fuente que no permita `encapsulate_deterministic`, `hpke::danger` ni `allow(clippy::disallowed_methods)` en `nucleo/src`. Y corregir la frase del informe (línea 99).

### M-2 (Menor). Ningún test fija las funciones activas de verdad
- **Dónde:** `CrateLicensesTest.kt`, `losCratesDeLaClavePublicaYDelNfc`. Solo mira las líneas de `[dependencies]`.
- **Evidencia:** con `lizard` en esa línea, falla. Con `lizard` en una sección `[target."cfg(unix)".dependencies]`, el test y la lista **pasan**.
- **Escenario:** una sección por plataforma, o la subida de un crate intermedio, enciende `lizard` u otra función sin traer un crate nuevo. `lizard` lleva código MIT de otro titular, y su puerta es el Abogado.
- **Arreglo:** una lista fija, revisada a mano, de `cargo tree --locked -e normal,no-proc-macro --prefix none -f '{p} {f}'` por ABI, comparada en `checkCrateLicenses`. Como mínimo, exigir que `lizard`, `getrandom`, `serde` y `legacy_compatibility` no estén activas.

## Notas
- **N-1, para la 2.8 y la 2.11: el código de curvas no es el mismo en los móviles.** `curve25519-dalek` elige `simd` en x86_64 y `serial` en ARM (64 bits en arm64, 32 en armv7), según la salida de su `build.rs`. Los diferenciales de la JVM en linux no prueban el código de los móviles. La CI ya pasa `cargo test` en aarch64 y armv7 con qemu (`build-apk.yml:489-508`), así que los vectores de Ed25519ph, X25519 y X-Wing tienen que estar en `cargo test`, no solo en Kotlin. Opcional: añadir `--cfg curve25519_dalek_backend="serial"` a la pasada «soft»; ese `cfg` funciona.
- **N-2: `unsafe` ajeno.** Los crates nuevos con `unsafe` son `curve25519-dalek` (33 líneas), `unicode-normalization` (5), `subtle` (2) y `num-traits` (1). `ml-kem`, `hpke` y `x-wing`, ninguno.
- **N-3: los tres avisos de «unused dependency»** salen como dice el informe y no fallan. Conviene comprobar en la 2.12 que han desaparecido.

## Lo no comprobado
- Gradle (`checkCrateLicenses` como tarea, la suite, `lint`), la CI, el emulador y un móvil.
- El código de los crates en busca de fallos o de tiempo constante. Sigue el riesgo R-4 del plan.
- OSV, solo para los tres crates nombrados; los demás, con `cargo deny`.
- Las licencias y sus textos como cuestión legal: son del Abogado.

## Revisión experto-seguridad-cripto
- Sin aleatorio del sistema en la `.so` (`nucleo/Cargo.toml:60`; `cargo tree -i getrandom`, vacío en las tres ABI).
- `curve25519-dalek` 5.1.0 como mínimo y una sola versión (`nucleo/Cargo.toml:58`, `nucleo/deny.toml:81`). `ml-kem`, fija en la 0.3.7 (`nucleo/Cargo.toml:55`).
- Pendiente: M-1.

## Revisión Ingeniero Móvil Senior
- Las tres ABI compilan con el NDK 30.0.16248370 y la `.so` no crece de forma apreciable.
- El commit no toca el manifiesto, los permisos ni Gradle.
- Los *assets* y NOTICE son entradas declaradas de los tests (`app/build.gradle.kts:283-297`), así que un texto cambiado vuelve a ejecutarlos.

## Revisión Doctor Rust PhD
- `default-features = false` en las siete, sin duplicados nuevos en la `.so` y sin `unsafe` propio nuevo.
- `cargo test --locked` y `clippy -D warnings` (solo `--lib`), en verde con Rust 1.100.1. No repetí `fmt`, Miri ni `clippy::pedantic` por línea de órdenes.
- Pendiente: M-2.

## Textos para el Abogado Digital (revisión final)
- Ninguno nuevo mío. Siguen los del informe: el cambio del README sobre `autocfg` y las macros, que es técnicamente correcto (`num-traits` lo usa ahora en su `build.rs`), y `curve25519-dalek` `src/constants.rs:96`.
- Si M-2 se deja sin arreglar, conviene que sepa que la puerta de `lizard` solo mira `[dependencies]`.
