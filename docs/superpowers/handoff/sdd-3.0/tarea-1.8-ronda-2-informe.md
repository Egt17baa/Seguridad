# Clavero 3.0, parte 1: informe de la ronda 2 de la tarea 1.8

- **Fecha:** 22-12-2026. Base `8c0d3cf7`, código hasta `b5ce6b77`. Sin subir.
- **Encargo:** RR-1 a RR-5 del repaso (`tarea-1.8-revision.md`) y O-1, O-2, O-3, O-5, R-4 y el desplazamiento de `abogado-1.8-textos.md`.
- Ningún formato, primitiva, permiso, crate ni componente cambia. `Cargo.lock` no cambia.

## 1. Commits

| Commit | Asunto |
|---|---|
| `743f7701` | RR-1 y RR-3: el límite R-23 y un solo `poly1305` |
| `a99c3050` | RR-4: un cambio de bóveda junto con un fallo de la huella |
| `e5f354f4` | RR-5: el comentario de `MainActivity` |
| `f49796ca` | RR-2: el inventario de las derivaciones |
| `44456616` | O-1, O-2, O-3 y el desplazamiento |
| `b5ce6b77` | O-5 y R-4 |

## 2. Qué se ha hecho

- **RR-1.** La opción `zeroize` se queda. Se han corregido `nucleo/Cargo.toml:26-31`, los dos KDoc de `nucleo/src/prim/aead.rs`, `tarea-1.8-informe.md` y `tarea-1.8-ronda-informe.md`: se borra el estado que se suelta, no las copias que deja la biblioteca (R-23). El test pasa a llamarse `poly1305_borra_el_estado_que_suelta` (`aead.rs:739`), porque el nombre anterior también afirmaba de más.
- **RR-3.** `hay_un_solo_poly1305` (`aead.rs:758`) mira `Cargo.lock`, y `[bans]` lo exige también (`deny.toml:76`). La regla de `deny.toml` se probó en una copia con un crate que sí está duplicado (`syn`): `bans FAILED`.
- **RR-2.** El inventario ya no trabaja con las líneas del archivo:
  - `SinComentarios` (`CryptoInventarioTest.kt:61`) quita los comentarios, también los anidados, y respeta las cadenas y sus plantillas; `lineasDeCodigo` une la línea que sigue con `.`, `?.` o `::`.
  - `VaultCrypto` solo vale seguido de uno de sus miembros, que se leen del propio código. Así se ven `with`, `apply`, `let`, la extensión, el valor y el `typealias`. Importar un miembro se rechaza.
  - `SecretKeyFactory` y `PBEKeySpec` son motores. La única excepción es la línea exacta de `BiometricVault` que lee datos de una clave del Keystore.
  - Dentro de `Vault.kt` se ven también las llamadas sin nombre. Por eso hay una línea más en la lista.
  - `lasFormasDelRepasoSeVen` (`:439`) prueba 22 formas de derivación y 3 de `aead`, con todas las del repaso.
  - Es menos frágil: `unComentarioNoEsUnaLlamada` (`:476`) comprueba que un comentario, o una llamada de la lista partida en dos líneas, no lo ponen en rojo.
- **RR-4.** Se ha cambiado el código para que cumpla su KDoc: los tres `catch` (falta de memoria al comprobar y al leer, y entradas que no se decodifican) borran la clave y miran `active()` antes de lanzar (`VaultStore.kt:924`, `:956`, `:960`). Sin cambio de bóveda, los textos son los de antes.
- **RR-5.** El comentario nombra los tres textos.
- **Textos.** Copiados del dictamen por un script, no a mano. El KDoc de `NucleoTexts.kt` dice que `NO_CARGA` no demuestra que la copia esté dañada.
- **Desplazamiento.** `NucleoAbi.kt:38-41`: `safeDrawingPadding` y, dentro, `verticalScroll`. El texto sigue centrado si cabe.

## 3. TDD: lo que se vio en rojo

| Test | En rojo |
|---|---|
| `aSwitchTogetherWithAFailureSaysNothing` | «no memory in the check, switched true: texts expected 0 but was 1». El rojo se paró en el primer caso; los otros dos no se vieron fallar por separado |
| `lasFormasDelRepasoSeVen` | 21 de las 22 formas de derivación sin ver. La otra, «después de una cadena con //», ya se veía: protege al lector nuevo. La parte de `aead` no llegó a ejecutarse en rojo |
| `unComentarioNoEsUnaLlamada`, `elCodigoSeLeeSinComentariosYConLasLineasUnidas` | Los dos |
| `losTextosSonLosDelAbogado`, `laPantallaSinNucleoSeDesplazaDentroDeLasBarras`, el de las descripciones en `CryptoTest` | Los tres |
| `hay_un_solo_poly1305` | No: hoy solo hay uno. Lleva un control con dos versiones |

## 4. Resultados

Sobre `b5ce6b77`, en este orden:

| Orden | Resultado |
|---|---|
| La orden completa de la app de `CLAUDE.md` | Bien; **3 054 tests, 0 fallos** (3 048 en la 1.8 bis) |
| `./gradlew -p jvm-check test`, después | Bien; **2 920 tests, 0 fallos** (2 914) |
| `cargo fmt --check` y `clippy --all-targets --all-features -- -D warnings -W clippy::pedantic` | Bien |
| `cargo test --locked` y `--release` | 71 + 7 en cada uno |
| `cargo deny --locked check` | `advisories ok, bans ok, licenses ok, sources ok` |
| `scripts/check-cabeceras.sh` | Bien (555 archivos con cabecera) |

**No comprobado:** la pantalla sin núcleo en un móvil o emulador (el test mira el código, no el dibujo); Miri, arm64 y armv7, sin código nuevo fuera de los tests de Rust; la CI.

## 5. Desvíos

- El test de Poly1305 cambia de nombre. `tarea-1.8-revision.md` y la tabla de Miri de la primera ronda citan el anterior y se dejan como registro.
- RR-4 cubre también las entradas que no se decodifican, que el repaso no nombraba: el mismo KDoc prometía lo mismo.
- El inventario ve además las llamadas dentro de `VaultCrypto` y los nombres entre comillas invertidas.

## 6. Abierto

- R-23: límite con nombre.
- El inventario no ve la reflexión ni una derivación escrita a mano; lo dice su KDoc.
- Mirar la pantalla sin núcleo girada y con letra grande, en el emulador (FA0-08) o en el móvil.
- Del Abogado, para más tarde: O-4, R-1, R-2, R-3 y R-5.

## Revisión experto-seguridad-cripto

- CRY-A02: la huella solo se apaga si la clave no autentica y la bóveda sigue activa; nada nuevo la apaga (`VaultStore.kt:919-935`).
- CRY-A03: la clave de la huella se borra antes de cada salida nueva, comprobado en los tres casos. Para Poly1305, R-23.
- El silencio de RR-4 solo se da con la bóveda ya cambiada, y no se escribe nada (el archivo, byte a byte).
- AD-07 y AD-16: los dos inventarios, más estrictos; ninguna derivación nueva en la app.

## Revisión Ingeniero Móvil Senior

- `NucleoAbiScreen`: el margen va dentro del desplazamiento, así que el final del texto no queda bajo la barra de gestos. No carga nada ni guarda estado que importe.
- Sin cambios de manifiesto ni de ciclo de vida.

## Revisión Doctor Rust PhD

- Solo cambian tests, comentarios y `deny.toml`. Sin `unsafe` nuevo.
- `include_str!` ata el test al `Cargo.lock` que se compila.

## Textos para el Abogado Digital (revisión final)

`NUCLEO_ABI`, `NUCLEO_NO_CARGA`, `NUCLEO_AUTOPRUEBA` y las descripciones de AES-256 y de la Cascada, literales de `abogado-1.8-textos.md`. Ningún otro texto cambia.
