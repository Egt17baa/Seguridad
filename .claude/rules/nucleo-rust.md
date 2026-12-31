---
paths:
  - "nucleo/**"
  - "app/src/*/java/app/seguridad/nucleo/**"
  - "gradle/nucleo.gradle.kts"
  - "scripts/nucleo/**"
  - "app/src/{canario,pruebaAbort,pruebaCampo,testCanario,testPruebaAbort,testPruebaCampo}/**"
  - "app/src/test/java/app/seguridad/oraculo/**"
---

# El núcleo en Rust y el puente con Kotlin

**Skills:** las de Doctor Rust PhD que toquen, no todas:

   - `doctor-rust` marca el método: código comprobado con `cargo check`, `clippy -W clippy::pedantic`, `cargo test` y Miri donde haya `unsafe`;
   - `rust-movil` se ocupa del puente JNI, `cargo-ndk` y las páginas de 16 KB;
   - `seguridad-cripto-rust`, junto a `experto-seguridad-cripto`, de RustCrypto, `zeroize`, el tiempo constante y `cargo-deny`;
   - `unsafe-ffi` revisa la frontera;
   - `revisar-codigo-rust` entra en las revisiones.

`experto-seguridad-cripto` (`SKILL.md`), siempre que haya código; `references/cripto-moderna.md`, si toca una primitiva, una clave, un secreto en memoria o un formato.

## Reglas del núcleo

- El oráculo es el Kotlin de `v2.1.2`: mismo resultado, byte a byte, o una decisión del director que diga por qué no. Su copia en los tests (`oraculo/`) no se edita a mano: la hace `scripts/nucleo/copiar-oraculo.sh`.
- El puente devuelve códigos y no frases, y registra sus funciones con `RegisterNatives`.
- Un cambio en `unsafe`, el JNI, `zeroize`, un formato o una primitiva lo revisa `security-ffi-reviewer`, que lee el código y no solo el informe.
- Antes de unir algo de Rust: `cargo fmt --check`; `cargo clippy --locked --all-targets -- -D warnings -W clippy::pedantic`, con y sin `--all-features`; y `cargo test --locked`, normal y con `canario`, `prueba-abort`, `prueba-campo` y `test-rng`.
- El diseño, sus decisiones (D-1 a D-10, DC-1 a DC-6) y las partes: `docs/superpowers/specs/2026-12-08-clavero-3.0-nucleo-rust-design.md` y `docs/superpowers/plans/2026-12-08-clavero-3.0.md`.
