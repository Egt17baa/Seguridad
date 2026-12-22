# Clavero 3.0, parte 1, tarea 1.9: las medidas (informe del implementador)

22-12-2026, rama `ccr-ad702c64-hbv0n0`. Las cifras y cómo se tomaron están en `medidas-parte-1.md`.

## Para el director y el dueño

1. **La Cascada pasa el umbral relativo en x86_64:** 100 MB en 47,6 s al cifrar y 51,6 s al abrir, 17,5 y 16,3 veces la `v2.1.2` (el límite es 3). No pasa el de 60 s, por poco. El 94 % es Twofish. El umbral es de arm64, y ahí **no hay medida**. R-14 sigue abierto y la decisión es del dueño; aquí no se ha cambiado nada.
2. **Repartir los registros entre 4 CPU no bastaría** para bajar de 3 veces: dejaría unos 12 s, algo más de 4 veces. Es un cálculo, no una medida. Afecta a las mejoras propuestas para la parte 2.
3. **AES-256 tarda hasta 2,5 veces la `v2.1.2`** en x86_64, frente al AES de la JVM. Es 0,12 s por 100 MB, y el umbral no lo nombra. Hay que mirarlo en arm64 frente a Conscrypt.
4. **Lo demás está dentro:** Camellia-256, 0,95 y 0,97 veces (la regla fija del dueño no la saca); la autoprueba, 0,9 ms de 50 (R8-4); Argon2id no es más lento.
5. **Memoria (R-11 y AD-15):** `aead` usa dos veces la entrada, también en la Cascada, y Argon2id lo que dice su coste. El núcleo no pide más montón de Java. Una bóveda de 24 MiB gasta unos 52 MiB más en total, menos que lo que ya gasta Argon2id al desbloquear. Propuesta: no hace falta un Ruling; que el director lo confirme.
6. **AD-17:** borrar dos veces los bloques de Argon2 cuesta entre un 3 y un 5 %. Propuesta: dejarlo como está.

## Qué se ha hecho

| Punto del encargo | Dónde |
|---|---|
| El banco del núcleo: autoprueba, los seis cifrados, la Cascada por capas, Argon2id, AD-17 y el pico de memoria nativa | `nucleo/benches/medidas.rs` |
| La comparación con la `v2.1.2` por las funciones de la app, con la `.so` de *release* | `jvm-check/src/test/kotlin/app/seguridad/medidas/Medidas.kt` y la tarea `medidas` de `jvm-check/build.gradle.kts` |
| Las medidas, con el tamaño del APK | `medidas-parte-1.md` |
| Las pruebas del dueño: abrir la bóveda, el archivo grande en arm64 y la copia de antes de la 3.0 | `README.md`, «Pruebas de la 3.0, parte 1» |
| El trabajo de la CI en ARM de verdad | `.github/workflows/build-apk.yml`, `medidas-arm64`, en el último commit |

## Decisiones de esta tarea

- **El banco no abre nada en el núcleo.** `prim::aead` y `prim::kdf` son `pub(crate)`. En vez de una *feature* nueva, el banco compila los mismos archivos con `#[path]`. La `.so` del APK no cambia: `nucleo/src/` está igual y en `Cargo.toml` solo entra la sección `[[bench]]`.
- **`Medidas.kt` no es un test.** Tiene su `main` y una tarea aparte; ninguna suite lo ejecuta y no añade tests saltados. Está en `jvm-check/src`, así que `:app` no lo compila.
- **El trabajo de arm64 va en `build-apk.yml`,** porque un flujo nuevo que no está en `main` no se puede lanzar. Solo corre a mano y fuera de `main`, con `contents: read`, sin secretos, sin artefactos y con las mismas acciones fijadas que ya se usan. Lanzarlo pone en marcha también los demás trabajos de una ejecución a mano.

## Comprobaciones

- `cargo fmt --check`, `cargo clippy --all-targets --all-features -- -D warnings -W clippy::pedantic`, `cargo test --locked` (71 y 7, 0 fallos) y `cargo deny --locked check`: bien. Sigue el aviso de Cargo sobre `subtle`, que no se usa; no se ha tocado `subtle` y está pendiente de la 1.10.
- `scripts/check-cabeceras.sh`: bien.
- Los tests de `jvm-check` que leen lo cambiado (el flujo, el README, los documentos, `Cargo.toml` y las licencias): 183 pasan, 0 fallos.
- **No se ha ejecutado** la suite completa de la app: no cambia Kotlin de `app/`.
- **No se ha ejecutado** el trabajo `medidas-arm64`. Su YAML se ha leído con un analizador y pasa `WorkflowHardeningTest`. Está por comprobar que el repositorio tenga *runners* `ubuntu-24.04-arm` y que su imagen traiga `rustup` (si no, lo instala del paquete de Ubuntu).

## Abierto

- La medida en arm64, en la CI y en un móvil (R-14, puerta de la etiqueta).
- El contenedor se reinició a mitad de la tarea. La tabla de 100 MB y el tamaño del APK son de después del reinicio, y el resto, de antes; el modelo de procesador es el mismo.

## Revisión experto-seguridad-cripto

- **Datos:** las claves, las contraseñas y los datos de los bancos son inventados (`nucleo/benches/medidas.rs:91-93`; `Medidas.kt`, `clave` y `nonce`). El *nonce* se repite con la misma clave, algo que solo vale en un banco que no publica lo cifrado.
- **El núcleo publicado no cambia:** ni código, ni *features*, ni dependencias. El interruptor que apaga el borrado (`BORRA`) vive en el banco, no en `src/asignador.rs`.
- **Mismos bytes:** antes de medir una llamada de 16 MiB, `Medidas.kt` comprueba que el núcleo y el oráculo dan lo mismo en los seis cifrados.
- **Tiempo variable de Twofish (R-14) y Camellia (R-5):** no se ha medido la dependencia de la clave o de los datos. Estas medidas no dicen nada sobre el tiempo constante.
- **CI:** sin secretos, sin permisos de escritura y sin acciones nuevas.

## Revisión Ingeniero Móvil Senior

- La JVM de escritorio no es ART: no tiene Conscrypt, ni R8, ni la gestión de energía del móvil. Las proporciones son orientativas y los segundos no se trasladan.
- La autoprueba en el arranque no es un problema de tiempo aquí: 0,9 ms, fuera del hilo principal.
- Los archivos van en registros de 64 KiB (`crypto/FileCrypto.kt:20`), así que su memoria no depende del tamaño. El caso grande es la bóveda de 24 MiB.
- El APK crece 899 KB frente a la parte 0; con el AAB, un móvil arm64 recibe unos 229 KB más de `.so`.

## Revisión Doctor Rust PhD

- El perfil del banco es el de *release* (`lto = "fat"`, `codegen-units = 1`, `overflow-checks`), con `black_box` en cada resultado, calentamiento y mediana con mínimo y máximo.
- `unsafe`: solo la implementación de `GlobalAlloc` del contador, con sus `SAFETY`; delega en `System` con el mismo `Layout`. No va en la `.so`.
- `cfg_attr(test, allow(unused))`: `clippy --all-targets` mira el banco con `cfg(test)` y ve los módulos de tests de `src/`. No afecta al crate.
- La lentitud de Twofish está en el cifrado de bloque: es la misma por MB con 64 KiB que con 16 MiB, así que no viene de preparar la clave en cada registro.

## Textos para el Abogado Digital (revisión final)

- Las tres pruebas nuevas del README. No dan cifras ni dicen que la Cascada sea lenta (excepción de R-14).
- El aviso «Más lenta que las demás opciones» queda **confirmado en x86_64** frente a ChaCha20 (unas 240 veces) y Camellia-256 (unas 38 veces). En arm64, pendiente.
- La frase R-2 de las notas (la lentitud al abrir) sigue condicionada a la medida de arm64.
