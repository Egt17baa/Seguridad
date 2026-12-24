# El Abogado Digital: `getrandom` 0.4.4 en la `.so`

**Veredicto: puede entrar**, con la atribución en el mismo commit (O-1 a O-3). No necesita licencia nueva, cambio en `nucleo/deny.toml` ni decisión sobre *copyleft*. Lo he mirado sobre `71a10926`, el 24-12-2026, sin tocar el repositorio.

## 1. Licencia y dependencias

- **Licencia:** `MIT OR Apache-2.0`, leída en el `Cargo.toml` y en los dos textos de licencia del crate publicado. No trae `NOTICE`. La suma de `Cargo.lock` coincide con la de crates.io, y la versión no está retirada.
- **Clavero usa la Apache-2.0**, como con los demás crates de doble licencia. Es compatible con la GPL-3.0-only en ese sentido (Apache-2.0 dentro de GPLv3; criterio de la FSF, citado de memoria).
- **Dependencias en Android:** solo `cfg-if` y `libc`, que ya están en la `.so` y atribuidas. Lo comprobé en una copia temporal con `getrandom = { version = "=0.4.4", default-features = false }`:
  - `cargo tree` en las tres ABI añade una sola línea, `getrandom v0.4.4 []`, y no activa ninguna *feature* en otro crate;
  - `cargo deny check licenses bans sources` da OK sin cambios.
- **`build.rs`:** solo mira si se compila con el saneador de memoria. No descarga ni genera nada.
- **Avisos en las cabeceras:** el barrido da seis archivos. Ninguno se compila para Android y ninguno pide atribución. Uno importa: `src/backends/rdrand.rs:53` dice «Adapted from Linux's test in arch/x86/kernel/cpu/rdrand.c», y ese archivo del kernel es GPL-2.0-only (de memoria), incompatible con la GPL-3.0-only si fuera código copiado. Solo entra con `--cfg getrandom_backend="rdrand"`, que hoy no aparece en `.github/`, `gradle/`, `scripts/` ni `nucleo/`.

## 2. Qué entra en el mismo commit

**O-1. Atribución** (Apache-2.0, sección 4, y la regla de licencias de `CLAUDE.md`):

- `NOTICE`, en `--- crates ---`, entre `ed25519-dalek` y `ghash`, y su copia idéntica `app/src/main/assets/licenses/notice.txt`:
  > `getrandom 0.4.4 Apache-2.0`
- `app/src/main/assets/licenses/`: **ningún archivo nuevo**; vale `apache-2.0.txt`.
- `LicensesScreen.kt:48`, título (la nota no cambia):
  > Crates de Rust del núcleo: cfg-if, getrandom, jni, jni-sys, log, simd_cesu8, simdutf8, thiserror y zeroize

  Va aquí y no en la fila de RustCrypto (`:50`): no es de RustCrypto ni una primitiva.

**O-2. `README.md:293`** (veracidad): quitar `getrandom` de «lo que solo trae `proptest`». Dejaría de ser cierto que «no va en la `.so`».

**O-3. Las listas revisadas** (si no, `checkCrateLicenses` falla, y con razón):

- `scripts/nucleo/avisos-revisados.txt`, comentario:
  > `#  - getrandom-0.4.4 (part 3): none of these files is compiled for Android, so no code is left in the .so; no attribution. src/backends/rdrand.rs says «Adapted from Linux's test in arch/x86/kernel/cpu/rdrand.c» (Linux kernel): it only enters with --cfg getrandom_backend="rdrand", which must never be set for the .so without a new review of the Abogado.`

  Y, en su sitio del orden alfabético:
  ```
  getrandom-0.4.4 src/backends/esp_idf.rs
  getrandom-0.4.4 src/backends/linux_raw.rs
  getrandom-0.4.4 src/backends/netbsd.rs
  getrandom-0.4.4 src/backends/rdrand.rs
  getrandom-0.4.4 src/backends/wasi_p1.rs
  getrandom-0.4.4 src/backends/wasm_js.rs
  ```
- `scripts/nucleo/funciones-revisadas.txt`, línea:
  > `getrandom 0.4.4 [] aarch64 armv7 x86_64`

  Y en su comentario de cabecera, en lugar de «`getrandom` and `sys_rng` (the random generator of the system)»:
  > `the features getrandom and sys_rng of any crate (the random generator of the system enters only as a direct dependency of the core, part 3)`
- `CrateLicensesTest.kt:151`: sacar `getrandom` de los que no están en la `.so` y comprobar que se usa con la Apache-2.0. Las líneas `:207` y `:241-245` se quedan: prohíben la *feature*, no el crate.

**R-1.** Un test que falle si aparece `getrandom_backend` en `.github/`, `gradle/`, `scripts/` (salvo el comentario de `avisos-revisados.txt`) o `nucleo/`, incluido `.cargo/config.toml`.

**R-2.** `README.md:289`, tras lo de la parte 2:
> Desde la parte 3 entra `getrandom`, que pide bytes aleatorios al sistema operativo; se usa con la Apache-2.0.

## 3. La regla de primitivas

**Encaja tal como está escrita.** La lista de primitivas (cifrados, KDF, hashes, MAC, firmas, intercambio de claves, KEM y HPKE) no incluye el azar del sistema. Tampoco es «criptografía propia»: en Android llama a `getrandom(2)` y, si no existe, lee `/dev/urandom`.

La regla calla sobre el azar, así que recomiendo una precisión, **solo si el dueño la aprueba**. No bloquea la 3.8:

**R-3.** En `CLAUDE.md`, tras «(RustCrypto, dalek y `hpke`; `Cargo.lock` y `deny.toml`).»:
> El azar del núcleo es el del sistema operativo, con el crate `getrandom`, sin generador propio.

La frase solo es cierta si ninguna clave ni *nonce* del núcleo sigue viniendo de Kotlin. Mientras convivan los dos caminos, no se escribe.

La política de privacidad no cambia por este crate.

## 4. Avisos de seguridad

**Ninguno conocido:**
- OSV: nada para `getrandom` (ni la 0.4.4 ni otra versión), `cfg-if` ni `libc`.
- RustSec, copia local con último commit del 22-12-2026: sin carpeta para ninguno de los tres.

Límites: no he ejecutado `cargo audit`. La 0.4.4 es del 7-12-2026, muy reciente, y que no haya avisos no prueba que no haya fallos. La CI lo seguirá mirando. El proyecto solo da arreglos de seguridad a su última versión, así que conviene seguirla.

## 5. Primer vistazo a R46 y R47

**Se pueden programar.** No veo nada falso si el código cumple esto:

| Texto | Solo es cierto si… |
|---|---|
| R46, Ajustes: «Solo se borran… nunca otros archivos de la carpeta» | la lista propia nunca contiene copias `seguridad-antes-de-2-0-` ni `-3-0-`; el nombre se conserva solo para contarlas |
| 3.1: «Sigue en su sitio, y no se ha creado ni importado nada» | apartar el archivo va antes de escribir nada |
| 3.2: «la bóveda sigue como estaba» | falla antes de empezar a escribir; después, `NO_SE_SABE` (ya lo dice el director) |
| `COPIA_HECHA_SIN_IMPORTAR` | la copia terminó y se confirmó, no solo empezó |
| `GUARDADO` | el guardado se confirmó; en la duda, `NO_SE_SABE` |

- El texto nuevo de `KDF_OUT_OF_MEMORY` (3.2, literal del plan) es **más exacto** que el actual: el tope lo pone lo que el móvil da a Clavero. Sin cambios.
- «Clavero no puede hacer esto ahora…» vale para las tres causas, porque no afirma ninguna.
- **Para la revisión final:** `docs/privacidad.html:46` cita entre comillas el botón antiguo («…y de antes de la 2.0»). Al publicar debe citar el nuevo: «Hacer una copia nueva y borrar las anteriores (automáticas y de antes de importar)». La línea 45, sobre la subida de formato, también se reescribe.

## Para `progress.md`

> **Puerta de licencia de `getrandom` 0.4.4 (Abogado Digital, 24-12-2026): puede entrar en la `.so`** (R43, D3-3, C-17). MIT OR Apache-2.0, usado con la Apache-2.0, sin *features*. En Android no trae ningún crate nuevo ni cambia `deny.toml`. En el mismo commit: O-1 (`NOTICE`, `notice.txt`, `LicensesScreen.kt:48`), O-2 (`README.md:293`) y O-3 (`avisos-revisados.txt`, seis archivos; `funciones-revisadas.txt`; `CrateLicensesTest.kt:151`). Nunca `--cfg getrandom_backend` sin nueva revisión (`rdrand.rs` dice estar adaptado del kernel de Linux; no se compila para Android). R-1 (test de ese `cfg`) y R-2 (README), recomendadas. La regla de primitivas no necesita cambio; R-3, una precisión de una línea, queda para el dueño y no bloquea. Sin avisos en OSV ni en RustSec (copia del 22-12-2026); `cargo audit`, en la CI. R46 y R47: nada falso a primera vista, con las condiciones del §5; `privacidad.html:45-46`, en la revisión final.
