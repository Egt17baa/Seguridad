# Revisión de la tarea 1.9 bis (Twofish con tablas), Clavero 3.0, parte 1

22-12-2026. Rango `1d31682f..e1cb15c2`, rama `ccr-ad702c64-hbv0n0`. Solo lectura: no he cambiado nada en `/home/user/Seguridad`. Todo lo ejecutado fue en un clon de `e1cb15c2`, en `/tmp/claude-0/s/660241588741/scratchpad/rev-19bis`, con su propio `CARGO_TARGET_DIR` y sin Gradle.

## Veredicto

**Aprobada con cambios: 0 Críticos, 2 Importantes, 3 Menores y 4 Info.**

- **El criptográfico es correcto.** La copia es el crate publicado más el parche, da los mismos bytes y borra sus tablas.
- **Los dos Importantes son de los controles que vigilan la copia**, no del cifrado: `comprobar-twofish.sh` se puede engañar por `Cargo.toml`, y dos clases de avisos sobre `twofish` han dejado de parar la CI. Los dos arreglos son pequeños y conviene hacerlos antes de la 1.10.
- **O1 y O2 se cumplen también en arm64.** La ejecución #166 (`50985314723`, sobre `ecad86fb`, que solo añade `progress.md`) ya ha terminado `medidas-arm64`, `nucleo`, `build` y `jvm-check`, en verde.

| Id | Severidad | Hallazgo | Dónde |
|---|---|---|---|
| 19B-1 | Importante | La comprobación acepta un `Cargo.toml` que ejecuta un *script* de compilación o compila otro archivo | `scripts/nucleo/comprobar-twofish.sh:85-90` |
| 19B-2 | Importante | Un aviso *unsound* o *unmaintained* sobre `twofish` ya no hace fallar la CI; antes sí | `nucleo/deny.toml:12`, `nucleo/Cargo.toml:60`, `build-apk.yml:452-458` |
| 19B-3 | Menor | La CI compila y ejecuta la copia antes de comprobarla | `build-apk.yml:365-403` |
| 19B-4 | Menor | Nada limita cuántos crates por `path` pueden entrar | `nucleo/deny.toml:80-83` |
| 19B-5 | Menor | Textos que ya no son ciertos | varios, abajo |
| 19B-6 | Info | Cifras del informe que no están en las medidas | `tarea-1.9bis-informe.md:9-10` |
| 19B-7 | Info | R-14 no nombra los saltos que quedan al preparar la clave | diseño, `:346` |
| 19B-8 | Info | Las copias en la pila existen: medido | diseño, `:347` |
| 19B-9 | Info | Parada 3: la línea de `new_from_slice` | `src/lib.rs:216` |

## Hallazgos

### 19B-1 (Importante). `Cargo.toml` de la copia queda casi sin comprobar

- **Qué pasa.** El script compara solo `[dependencies]`, `[dev-dependencies]` y `[features]`. Las líneas de `[package]` y `[lib]` se saltan a propósito, y `build` se busca con una expresión que no ve la clave entre comillas, que en TOML es la misma.
- **Reproducido de extremo a extremo, con `--tests`, como en la CI:**
  - En `[package]`, `"build" = "CAMBIOS.md"`. `CAMBIOS.md` queda con su texto entre `/* */` y un `fn main()` detrás.
  - Resultado: `comprobar-twofish: OK` y los 6 tests del crate, bien. También pasan `cargo test --locked` (72 + 7 + 3), `cargo deny`, `check-cabeceras.sh` y `barrido-cabeceras.sh`.
  - **El `main` se ejecutó al compilar.** Cambian solo dos archivos y cuatro líneas.
- **Otros casos que el script acepta con código 0, sin `--tests`:**
  - `[lib] path = "../../src/otro.rs"`: se compila otro archivo y no `src/lib.rs`. En el árbol entero, solo la quita del borrado hizo fallar un test. Con `--tests` esta ruta falla, pero porque la copia temporal está a otra profundidad, no por un control.
  - `"build" = "../../x.rs"` (con `--tests` tampoco pasa).
  - Una tabla sangrada con un espacio, ` [build-dependencies]` o ` [target.….dependencies]` (`awk` solo mira `^\[`).
  - `license` cambiada a `MIT`, y `proc-macro = true`.
- **Impacto.** Hace falta un cambio en un PR, así que no es explotable por un tercero. Pero la cabecera del script, el paso de la CI y `CLAUDE.md` dicen «el crate publicado más ese parche» y «nothing else», y no lo garantiza. El informe solo reconoce como límite cambiar a la vez la copia y el parche. Aquí el parche y `src/` no se tocan, así que quien revise puede no mirar.
- **Arreglo.** El archivo es fijo (O-4 lo da literal): exigirlo entero.
  - Guardar en el script el SHA-256 de `Cargo.toml` y fallar si no coincide. Sustituye a `secciones` y a la búsqueda de `build`, o se suma a ellas.
  - Como segunda barrera, con `cargo metadata --locked`: los objetivos de `twofish-tablas` son exactamente `lib` en `src/lib.rs` y `test` en `tests/mod.rs`, sin `custom-build`, y su `manifest_path` es el de la copia.
  - Añadir a los casos de la CI: `"build"` entre comillas, `[lib] path` y una tabla sangrada.

### 19B-2 (Importante). Se han perdido dos clases de avisos sobre `twofish`

- **Qué pasa.** `deny.toml` tiene `unmaintained = "all"`, `unsound = "all"` y `yanked = "deny"`. Al pasar `twofish` a `[dev-dependencies]`, `exclude-dev = true` lo saca de esa regla. Queda `cargo audit`, que solo falla con vulnerabilidades y da lo demás como aviso, con código 0.
- **Reproducido** con un aviso inventado en una copia de la base de RustSec:

| Aviso sobre `twofish` | `cargo deny` en `1d31682f` | `cargo deny` en `e1cb15c2` | `cargo audit` en `e1cb15c2` |
|---|---|---|---|
| Vulnerabilidad | no probado | no probado | **falla** (1) |
| `unsound` | **falla** | ok | ok (0), «1 allowed warning» |
| `unmaintained` | **falla** | ok | ok (0), «1 allowed warning» |

  Una versión retirada (`yanked`) debería portarse igual; eso solo lo he leído.
- **Impacto.** El director pidió un paso propio si pasaba esto (§6, «Por comprobar»). El informe (`:62`) concluye que no hace falta, y solo es cierto para las vulnerabilidades. La regla de retirada de `CLAUDE.md` depende de enterarse.
- **Arreglo.** Un segundo paso en la CI, solo para los avisos y con las dependencias de desarrollo: `sed 's/^exclude-dev = true/exclude-dev = false/' deny.toml > "$RUNNER_TEMP/deny-dev.toml"` y `cargo deny --locked --config "$RUNNER_TEMP/deny-dev.toml" check advisories`.
  - Comprobado: con la base de hoy da `advisories ok`, y con los avisos inventados falla. No relaja nada de `deny.toml`.
  - Corregir `dependencias-parte-1.md`, «Tarea 1.9 bis».

### 19B-3 (Menor). El orden en la CI

- El paso está en `build-apk.yml:403`, después de `clippy` (`:369`) y de todos los tests (`:374-397`), que ya compilan y ejecutan la copia. `build`, `jvm-check` y `medidas-arm64` la compilan sin depender de `nucleo`.
- **Lo que sí está bien:** `build-firma` y `play-bundle` esperan a `nucleo`, así que nada se firma con la clave de subida sin esta comprobación.
- **Arreglo:** mover el paso justo después de instalar las herramientas, antes de «Format and clippy».

### 19B-4 (Menor). La excepción es única en el papel, no en un control

- `[sources]` de `cargo deny` no mira los crates por `path`: `twofish-tablas` pasa sin tocar ninguna regla, y otro crate local con licencia MIT también pasaría. `README.md:215`, `nucleo/README.md:31` y `deny.toml:6` dicen que la excepción es la única.
- **Arreglo:** un aserto en `CrateLicensesTest`: los paquetes de `nucleo/Cargo.lock` sin `source` son exactamente `clavero_nucleo` y `twofish-tablas`.
- Esto lo deduzco de lo ejecutado; no he añadido un segundo crate local.

### 19B-5 (Menor). Textos que ya no son ciertos

- `medidas-parte-1.md:9`, «En arm64 está sin medir», y `:164`, «No se ha ejecutado». Ya hay dos ejecuciones: la #165 (antes) y la #166 (después). También «Tras la 1.9 bis»: «En arm64 falta».
- `nucleo/benches/medidas.rs:325`: «Twofish tarda distinto según la clave (R-14)». Era del crate sin tablas, y R-14 ya no lo dice así.
- Diseño, `:293`: «`twofish` es lento y de tiempo variable: riesgo con nombre (R-14)», en presente. Contradice R-14 reescrito.
- La cabecera de `comprobar-twofish.sh` («nothing else») y las frases sobre lo que comprueba la CI vuelven a ser ciertas al arreglar 19B-1.

### Info

- **19B-6.** Las veces de «antes» del informe (15,3 / 15,2 y 42,1 / 41,5) no salen de ninguna tabla de `medidas-parte-1.md`, que no apunta la `v2.1.2` de esa tanda. Basta con añadirla.
- **19B-7.** `gf_mult` conserva saltos que dependen de la clave, una vez por clave, al llenar las tablas. El informe lo dice; R-14, no. «No es de tiempo constante» lo cubre, pero media frase lo haría completo.
- **19B-8.** El límite con nombre es real. Tras sellar y soltar el cifrado, con el mismo perfil de *release* en x86_64, encontré en la pila 261 trozos de 64 bytes de la clave expandida (son 66 por copia, unas cuatro copias). La frase de R-14 es correcta.
- **19B-9.** `t: [[0u32; 256]; 4]` en `new_from_slice` es la construcción del `struct`; sin ella no compila. Me parece dentro del espíritu de la parada 3. Lo confirma el director.

## Lo comprobado

**1. La copia (ejecutado).**
- El `.crate` del registro y el que he vuelto a bajar de crates.io tienen el SHA-256 `0218ef70…cb6fc`, el de `Cargo.lock`. El *commit* de origen coincide con `CAMBIOS.md`.
- `diff -r`: solo cambian `src/lib.rs` y `Cargo.toml`, se añade `CAMBIOS.md` y faltan los cuatro que se declaran.
- Rechaza bien: enlaces simbólicos (de archivo y de directorio), un archivo de más, `.gitignore`, `.cargo/config.toml` sin seguimiento, un nombre con salto de línea, CRLF, un parche que toca otro archivo, `[patch]` y una *feature* nueva.
- Acepta un cambio simultáneo en la copia y en el parche: es el límite declarado.

**2. La memoización (leído y ejecutado).**
- `key_schedule` calcula las subclaves con `h`, que no usa `g`; después `start`, después `S`, y al final llena `t`. Nada usa `g_func` antes. `x` es `u8` y el bucle es `0..=255`, así que no falta la entrada 255.
- Diferencial propio, aparte del suyo: 300 000 claves de 16, 24 y 32 bytes y 1 200 000 bloques, iguales al crate publicado al cifrar y al descifrar.
- `cargo test --locked`: 72 + 7 + 3, sin fallos. T1, 6 tests, con y sin `zeroize`.
- Mutaciones, todas detectadas:

| Mutación | T1 | T2 | Tests del núcleo |
|---|---|---|---|
| Cruzar `x[1]` y `x[2]` | falla | falla | falla |
| Falta la entrada 255 | falla | falla | falla |
| Falta la última tabla | falla | falla | falla |
| `start` fijo a 0 en la primera caja q | falla | falla | pasa |
| Desfase en el índice de `S` | falla | falla | pasa |
| `start` de 192 bits como el de 128 | falla | falla | pasa |
| No borrar `t`, `k` o `s` (tres) | pasa | pasa | falla el del borrado |

  Las que solo afectan a 128 y 192 bits no las ven los tests propios del núcleo, que usan 256: dependen de T1 y T2. Está bien cubierto.

**3. El borrado.** `Drop` pone a cero los cuatro campos. `Clone` se deriva, pero `aes-gcm` usa el cifrado por referencia y `aead.rs` no lo clona (leído). R-14, cierto (19B-8).

**4. Reglas y licencias (ejecutado).** `deny.toml` solo gana un comentario. `cargo deny check`, los cuatro ok. `licencias-crates.sh` da 53 crates, iguales al bloque de `NOTICE`. `barrido-cabeceras.sh`, `check-cabeceras.sh`, `fmt` y `clippy` pedante, bien. `Cargo.lock` gana solo `twofish-tablas`. La excepción, 19B-2.

**5. Los textos del Abogado (ejecutado, comparación literal).** Los nueve bloques de código y las citas de O-2 y O-8.a están tal cual, y en su sitio en `CLAUDE.md`. `NOTICE` y `notice.txt` son idénticos. O-8.b no está aplicada, y es correcto: es para la parte 7. «El algoritmo y el resultado son los mismos» es verdad. «La CI comprueba que la copia es el crate publicado más ese parche» lo será del todo con 19B-1.

**6. Las cifras.** Los cocientes de las tablas de «Tras la 1.9 bis» cuadran con sus tiempos y con el informe, salvo 19B-6. Mi tanda, con carga 3 a 4: Twofish 159 MB/s y Serpent 81 al cifrar 16 MiB; O1 se cumple.

**arm64, Neoverse-N2 (leído en el registro de la #166), para copiar a las medidas:**

| 100 MB | `v2.1.2`, cifrar / abrir | Núcleo, cifrar / abrir | Veces |
|---|---|---|---|
| Cascada | 2,85 / 2,84 s | **1,50 / 1,49 s** | **0,53 / 0,53** |
| Twofish-256 | 1,14 / 1,13 s | **0,62 / 0,61 s** | **0,55 / 0,54** |
| Serpent-256 | 1,65 / 1,65 s | 0,96 / 0,95 s | 0,58 / 0,58 |

- Núcleo solo, 16 MiB: Twofish 227 y 213 MB/s; Serpent 120 y 116. Con 64 KiB, 198 y 187 frente a 120 y 116. O1 se cumple en las cuatro.
- Indicador de O3: 1,6 veces Serpent (límite, 2,5). O3 sigue siendo del móvil.

**Sin hacer:** Gradle, qemu y Miri en local (en la #166 están en verde). Al mirarla, `prueba-abort` seguía en marcha.

## Revisión experto-seguridad-cripto

- El algoritmo no cambia; las tablas las calcula el propio crate (`nucleo/terceros/twofish-tablas/src/lib.rs:143-192`).
- El canal de caché es de la misma clase que en la `v2.1.2` y tiene nombre (R-14). Ningún texto publicado que haya leído afirma tiempo constante para Twofish.
- El nonce, el AAD, la etiqueta y las claves por capa no se tocan (`nucleo/src/prim/aead.rs:70-84`).
- Cadena de suministro: buen diseño, con dos huecos, 19B-1 y 19B-2.

## Revisión Ingeniero Móvil Senior

- El puente y los formatos no cambian. Los vectores fijos del oráculo pasan sin tocarse.
- `nucleo/terceros` es entrada de `cargoHost`, `cargoAndroid` y `checkCrateLicenses` (`gradle/nucleo.gradle.kts:22`, `:50`, `:119`) y de los tests: no quedan `.so` viejas.
- Las copias de 4 KiB en la pila caben de sobra. La firma espera a `nucleo` (`build-apk.yml:232`, `:801`).
- Queda la medida en el móvil (README, puerta de la etiqueta `v3.0.0`).

## Revisión Doctor Rust PhD

- Sin `unsafe` nuevo en producción; `#![deny(unsafe_code)]` sigue en la copia. Los índices son `u8` sobre `[u32; 256]`: no hay *panic* posible.
- El nombre `twofish_tablas` evita confundir la copia con el oráculo (`nucleo/Cargo.toml:35`, `:60`), y `=0.8.0` lo fija.
- El test del borrado tiene un control válido y detecta cada campo sin borrar (`nucleo/src/prim/aead.rs:755`).
- `Cargo.toml` es código a efectos de compilación (`build`, `[lib] path`): por eso 19B-1 pide fijarlo entero.

## Textos para el Abogado Digital (revisión final)

- O-2 a O-8.a, literales. La frase sobre lo que comprueba la CI (`CLAUDE.md`, `README.md:215`) depende de 19B-1.
- No son suyos y conviene que los lea: la frase nueva de `nucleo/README.md:31`, R-14 en el diseño y `dependencias-parte-1.md`, que cambiará con 19B-2.
- El aviso de la Cascada: «Más lenta que las demás opciones» sigue siendo cierto en x86_64 y arm64. «Con archivos grandes puede tardar bastante», con 1,5 s por 100 MB en un servidor arm64, se decide con la cifra del móvil.
- La frase R-2 de las notas, sobre la lentitud al abrir, sobra también en arm64 (0,53 veces la `v2.1.2`).
- R-1: la línea de la licencia del parche en la descripción del PR sigue pendiente.
