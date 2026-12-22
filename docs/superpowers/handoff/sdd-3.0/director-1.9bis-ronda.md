# El director: la ronda de arreglos de la 1.9 bis

22-12-2026, sobre `d2fa969b` (rama `ccr-ad702c64-hbv0n0`). Solo lectura: no he cambiado ni ejecutado nada; lo que sigue lo he comprobado leyendo el código.

**Resumen:** los dos Importantes son ciertos y se arreglan como propone la revisión, con dos vías más que he encontrado para 19B-1. Todo, 19B-1 a 19B-8, va en una sola ronda. El parche, la copia y `nucleo/src` no se tocan, así que no hace falta otra `medidas-arm64` ni volver al Abogado. La 1.9 bis sigue abierta hasta el repaso y la CI de la ronda.

## Lo comprobado

- **19B-1, cierto.**
  - `secciones` salta `[package]` y `[lib]`, y solo ve las tablas que empiezan en la columna 1 (`scripts/nucleo/comprobar-twofish.sh:84`).
  - La búsqueda de `build` no ve la clave entre comillas (`:88`).
- **19B-2, cierto.**
  - `exclude-dev = true` (`nucleo/deny.toml:12`) saca de la regla a `twofish`, que ahora es dependencia de desarrollo (`nucleo/Cargo.toml:60`).
  - `cargo audit` va sin opciones (`build-apk.yml:458`), así que solo falla con vulnerabilidades.
- **Dos vías más para 19B-1**, leídas y no ejecutadas. Ninguna cambia la copia ni el parche:
  1. **Otra ruta en `nucleo/Cargo.toml:35`.** Se cambia `path` a otro directorio con un crate del mismo nombre, versión y licencia.
     - `Cargo.lock` no guarda la ruta, así que `--locked` pasa.
     - `cargo deny` no mira los crates por `path`, y las licencias van por nombre y versión (`scripts/nucleo/licencias-crates.sh:22-25`).
     - El script solo mira `nucleo/terceros` y daría OK. Ningún test fija esa línea (`CrateLicensesTest.kt:175-194`).
     - El aserto de 19B-4 sobre `Cargo.lock` tampoco lo ve, porque el nombre no cambia.
  2. **Configuración de cargo en el árbol.** Un `.cargo/config.toml` en la raíz o en `nucleo/` puede sustituir un crate (`paths`, `[source]`, `[patch]`). Podría sustituir incluso al oráculo `twofish`, y T2 compararía la copia consigo misma. Hoy git no sigue ninguno y nada lo vigila.
- **Vías ya cubiertas:** `build.rs` y otros archivos de más, `[patch]` sobre `twofish` (el `Cargo.lock` pierde la suma y falla `:53-54`), y `include!` o `#[path]`, que exigen tocar `lib.rs`.

## Rulings

**R14-12 (19B-1). El manifiesto entero, el grafo y la configuración de cargo.** Basta con lo propuesto más las dos vías de arriba.

- **a) El manifiesto fijo.**
  - El SHA-256 de `twofish-tablas/Cargo.toml` va en el script y se exige entero.
  - `secciones` se queda: ata las dependencias al crate publicado.
  - La búsqueda de `build` sale.
- **b) Los objetivos, con `cargo metadata --no-deps` sobre el manifiesto de la copia.**
  - Son exactamente `lib` `twofish` en `src/lib.rs` y `test` en `tests/mod.rs`, dentro de la copia.
  - No hay `custom-build`, `bin`, `example`, `bench` ni `proc-macro`.
- **c) El grafo, con `cargo metadata --locked` sobre `nucleo/`.**
  - Los paquetes sin `source` son exactamente `clavero_nucleo` y `twofish-tablas`.
  - El `manifest_path` de `twofish-tablas` es el de la copia, por ruta real.
  - Esto cierra la vía 1 y 19B-4 en la CI.
- **d) La configuración.** Git no sigue ningún `.cargo/`, y no hay ninguno en disco en la raíz ni en `nucleo/`.
- **Límite con nombre, nuevo texto:** pasa el control quien cambie a la vez la copia y el parche, o el manifiesto y el script. Los dos se ven en el PR.
- **Por qué:** las frases «el crate publicado más ese parche» y «nothing else» son de `CLAUDE.md` y del script, y tienen que ser verdad.
- **Coste si es un error:** un falso rojo de la CI al cambiar un comentario del manifiesto, que se arregla con el SHA nuevo.

**R14-13 (19B-2). Un paso propio de avisos con las dependencias de desarrollo.**

- Va justo después del `cargo deny` de siempre, con una copia temporal de `deny.toml` y solo `check advisories`.
- **Falla cerrado:** tras el `sed`, se exige con `grep -qx` que la copia diga `exclude-dev = false`. Si la línea cambiara de forma, el paso pasaría sin mirar nada.
- `deny.toml` no cambia ninguna regla; como mucho, su comentario.
- **Alcance, aceptado a sabiendas:** mira todas las dependencias de desarrollo, no solo `twofish`.
- **Por qué:** la retirada de la copia depende de enterarse, y mi §6 ya pedía este paso.
- **Coste si es un error:** un día la CI para por un crate de tests sin mantenimiento. Eso vuelve al director; nunca se añade un `ignore` sin Ruling.

**R14-14 (19B-3 a 19B-8). Todos en la misma ronda,** por la regla del dueño.

- **Por qué:** son pequeños, tocan los mismos archivos que los dos Importantes, y el cierre de la parte 1 revisa licencias y medidas una sola vez.
- **Coste si es un error:** ninguno.
- **19B-9** quedó cerrado con R14-10.

**R14-15. El repaso y la CI que cierran la ronda.**

- **Quién repasa:** el mismo revisor independiente.
  - Repite sus pruebas de 19B-1 y 19B-2, que ahora tienen que fallar.
  - Prueba las vías 1 y 2 de arriba.
  - Busca una evasión más.
- **Vuelve al director** si hay un Crítico o un Importante, o si se toca el parche o la copia. Si no, se cierra sin volver, como en R8-22.
- **La CI:** una ejecución entera sobre el último commit de la ronda, con `build`, `jvm-check` y `nucleo` en verde, y los demás trabajos que arranque.
- **`medidas-arm64` no hace falta otra vez.** La ronda no toca `nucleo/src`, `nucleo/terceros`, `nucleo/Cargo.toml`, `Cargo.lock` ni el perfil, así que vale la #166. Si la ejecución a mano la lanza igualmente, se apunta; solo vuelve si O1 u O2 fallaran.
- **La #166** no se da por verde hasta que termine `prueba-abort`.
- **Coste si es un error:** una ejecución más de la CI.

## El encargo para el implementador

**No se toca:** el parche, los once archivos de `nucleo/terceros`, `nucleo/src`, `Cargo.lock`, las reglas de `deny.toml` ni los textos literales del Abogado (O-2 a O-8).

**Rojo primero:** cada caso nuevo se ve aceptado por el script de hoy antes del arreglo, y se apunta en el informe.

1. **`scripts/nucleo/comprobar-twofish.sh`** (R14-12, a a d).
   - El JSON de `cargo metadata` se lee con `python3 -I`, como los otros scripts.
   - El script sigue sin escribir en la copia. Hay que comprobar que `cargo metadata` no deja un `Cargo.lock` en ella; si lo deja, se corre sobre la copia temporal.
   - Falla cerrado si falta algo. La cabecera se reescribe con lo que comprueba de verdad.
2. **`build-apk.yml`, trabajo `nucleo`.**
   - El paso de la copia sube a justo después de instalar las herramientas, antes de «Format and clippy» (19B-3).
   - `copia()` pasa a llevar lo que necesite c): `nucleo/` sin `target`.
   - Casos nuevos, cada uno rechazado por su motivo:
     - `"build"` entre comillas;
     - `[lib] path`;
     - una tabla sangrada;
     - `license` cambiada;
     - `path` de `nucleo/Cargo.toml` hacia una copia en otro directorio;
     - un segundo crate por `path`;
     - `nucleo/.cargo/config.toml`.
   - Cada barrera, probada sola al menos una vez. Para b), se usa una copia del script con el SHA del manifiesto cambiado.
   - El paso nuevo de R14-13.
3. **`CrateLicensesTest`.**
   - Los paquetes de `Cargo.lock` sin `source` son exactamente esos dos (19B-4).
   - La línea de `twofish_tablas` de `nucleo/Cargo.toml` es la de hoy, literal.
   - El flujo conserva el paso de avisos con `exclude-dev = false` y los casos nuevos.
4. **Textos** (19B-5 a 19B-8).
   - **`medidas-parte-1.md`:**
     - Lo de antes no se reescribe. Se añade una nota con fecha en `:9` y en `:164`, con las ejecuciones #165 y #166.
     - En «Tras la 1.9 bis» entra la tabla de arm64, copiada del registro de la #166 y no de la revisión, y sale «En arm64 falta».
     - La `v2.1.2` de la tanda «antes» (19B-6): si no se conserva, las veces de «antes» salen del informe y no se mide de nuevo.
   - **`nucleo/benches/medidas.rs:325`:** el comentario.
   - **Diseño `:293`:** en presente y como R-14.
   - **R-14 (`:346-347`):**
     - Media frase: al preparar la clave quedan saltos que dependen de ella (`gf_mult`), una vez por clave.
     - Las copias en la pila, «medido en la revisión de la 1.9 bis».
   - **`dependencias-parte-1.md`:** `:332` (qué avisos ve cada herramienta y el paso nuevo) y `:219` (son dos paquetes sin `source`).
   - **Comentarios:** `nucleo/Cargo.toml:59` y `deny.toml:11`.
   - **Informe y `nucleo/README.md`:** el límite con nombre de R14-12, y el README si describe el control.
5. **Comprobaciones:**
   - `cargo fmt`, `clippy` pedante y `cargo test --locked` en dev y en *release*;
   - `cargo deny` y el paso nuevo;
   - `comprobar-twofish.sh --tests` y el paso de la CI ejecutado en local tal cual;
   - `check-cabeceras.sh`;
   - los tests de `tools` y los de `jvm-check` que leen el flujo y los documentos.

**Parada.** Vuelve al director si:
- un arreglo pide tocar algo de «No se toca»;
- el paso de R14-13 falla hoy con la base real;
- una barrera no se puede hacer fallar cerrada;
- un test existente cambia un valor esperado.

El informe cierra con las tres secciones de revisión y los textos para el Abogado.

## Para `progress.md`

- Task 1.9 bis: revisión independiente (`tarea-1.9bis-revision.md`, `d2fa969b`): aprobada con cambios, 0 Críticos, 2 Importantes (19B-1, 19B-2), 3 menores y 4 Info. El cifrado, sin hallazgos. CI #166 (`50985314723`): O1 y O2 se cumplen en arm64 (Cascada 0,53 veces la `v2.1.2`; Twofish-256 0,55); `prueba-abort` seguía en marcha.
- Ruling (director, 22-12-2026, R14-12): 19B-1 se arregla exigiendo el manifiesto de la copia entero (SHA-256 en el script), sus objetivos y el grafo con `cargo metadata` (sin `source`, solo `clavero_nucleo` y `twofish-tablas`, este en su ruta) y que no haya `.cargo/` en el árbol. Dos vías más halladas por el director: otra `path` en `nucleo/Cargo.toml` y la configuración de cargo. Límite con nombre: quien cambie a la vez la copia y el parche, o el manifiesto y el script — coste si es un error: un falso rojo de la CI.
- Ruling (R14-13): 19B-2, un paso de la CI con una copia de `deny.toml` con `exclude-dev = false`, solo `check advisories`, que falla cerrado. Mira todas las dependencias de desarrollo; un `ignore` pide Ruling — coste: la CI puede parar por un crate de tests.
- Ruling (R14-14, R14-15): 19B-3 a 19B-8, en la misma ronda. La repasa el mismo revisor y no vuelve al director sin Críticos ni Importantes. La cierra una CI entera en verde sobre su último commit. `medidas-arm64` no se repite, porque no se tocan el parche, la copia ni `nucleo/src`. No vuelve al Abogado.

## Revisión experto-seguridad-cripto

- El cifrado no entra en la ronda. Los huecos son de la cadena de suministro: `comprobar-twofish.sh:84-88` y `nucleo/Cargo.toml:35`.
- La vía 2 afecta también al oráculo: con el `twofish` publicado sustituido, T2 no probaría nada.
- No he ejecutado las pruebas de concepto; las de 19B-1 y 19B-2 las reprodujo el revisor, y las de las vías 1 y 2 quedan para el rojo del implementador.

## Revisión Ingeniero Móvil Senior

- La `.so`, el puente y el APK no cambian: la ronda toca un script, el flujo, un test y documentos.
- `build-firma` y `play-bundle` esperan a `nucleo` (`build-apk.yml:232`, `:801`). Los trabajos sin secretos pueden compilar la copia antes, y se acepta: las tres comprobaciones son obligatorias para `main`.

## Revisión Doctor Rust PhD

- El manifiesto es código a efectos de compilación (`build`, `[lib] path`, `proc-macro`), y `Cargo.lock` no ata un crate por `path` a su directorio. Por eso hacen falta el SHA y `cargo metadata`.
- `cargo metadata --no-deps` no debería resolver ni escribir. Se comprueba, no se supone.

## Textos para el Abogado Digital (revisión final)

- Ningún literal suyo cambia. «La CI comprueba que la copia es el crate publicado más ese parche» pasa a ser cierta del todo con R14-12.
- No son suyos y cambian: R-14 y la fila de `twofish` en el diseño, `dependencias-parte-1.md` y la cabecera del script.
- Con arm64 medido, la frase R-2 de las notas sobra, y la segunda frase del aviso de la Cascada se decide con la cifra del móvil.
