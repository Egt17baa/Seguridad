# Repaso de la ronda de la 1.9 bis

22-12-2026, sobre `5c27da7e` (rango `ecad86fb..5c27da7e`). Solo lectura: no he cambiado nada en `/home/user/Seguridad`. Las pruebas, en clones propios bajo `/tmp/claude-0/s/660241588741/scratchpad/rev-19bis`, sin Gradle.

## Veredicto

**Aprobada.** 19B-1 a 19B-8 están cerrados. Queda un hallazgo nuevo, Menor (19B-10): el límite con nombre no menciona las órdenes con que se llama a cargo. Sin Críticos ni Importantes, así que por R14-15 no vuelve al director.

**Falta para cerrar:** la CI #167 (`50990508049`, sobre `babda7a7`, que solo añade `progress.md`). Al mirarla estaban en verde `nucleo`, `jvm-check`, `dependency-metadata` y `medidas-arm64`; **`build` y `prueba-abort` seguían en marcha**. Los dos pasos nuevos del trabajo `nucleo` ya han pasado en GitHub.

## Estado de cada hallazgo

| Id | Estado | Evidencia |
|---|---|---|
| 19B-1 | **Cerrado** | Todas mis evasiones fallan ahora (tabla de abajo) |
| 19B-2 | **Cerrado** | El paso nuevo falla con los cuatro tipos de aviso |
| 19B-3 | **Cerrado** | El paso va justo tras instalar las herramientas y antes de «Format and clippy»; `CrateLicensesTest` fija el orden |
| 19B-4 | **Cerrado** | Lo exigen el script, con el grafo de cargo, y `CrateLicensesTest`, con `Cargo.lock` |
| 19B-5 | **Cerrado** | Notas con fecha en `medidas-parte-1.md`, comentario de `medidas.rs:325` y fila de `twofish` del diseño |
| 19B-6 | **Cerrado** | La `v2.1.2` de «antes» está en las medidas; 15,3 / 15,2 y 42,1 / 41,5 cuadran |
| 19B-7 | **Cerrado** | R-14 nombra los saltos de `gf_mult` al preparar la clave |
| 19B-8 | **Cerrado** | R-14 dice «unas cuatro, en x86_64», que es lo que medí |

## 1 y 2. El script (ejecutado, con `--tests`)

| Cambio | Resultado |
|---|---|
| Sin cambios | pasa |
| `"build"` entre comillas, `[lib] path`, tabla sangrada, `license`, `proc-macro` | falla: el manifiesto no es el fijado |
| Vía 1: `path` a otra copia, dentro o fuera del repositorio | falla: los crates por `path` |
| Vía 2: `.cargo` seguido por git en `nucleo/` o en `app/`; sin seguimiento en la raíz | falla: configuración de cargo |
| *Workspace* en la raíz | falla: cargo no lee solo el manifiesto de la copia |
| `package.workspace` hacia otro directorio | falla, por lo mismo |
| `[patch]` y `[replace]` de `cipher` por `path` | falla: los crates por `path` |
| `[patch]` de `cipher` por git | el script pasa, pero `cargo deny check sources` **falla**: cubierto |
| El `twofish` publicado, solo para Android, con el mismo nombre | falla: cargo no lo admite |
| `path` por un enlace simbólico a la propia copia | el script pasa; compila la misma copia, y `CrateLicensesTest` fija la línea |
| `python3` que falla | falla: cerrado |
| **`--config` en la orden de cargo** | **pasa: 19B-10** |

El paso de la CI, extraído del flujo y ejecutado tal cual, termina bien en unos 8 s, y cada caso cae por su motivo.

## 3. El paso de avisos (ejecutado)

| Caso | `cargo deny` de siempre | Paso nuevo |
|---|---|---|
| Base real | ok | ok |
| Aviso inventado: vulnerabilidad, *unsound* y *unmaintained* | ok en los tres | **falla** en los tres |
| Versión retirada de verdad (`base16ct` 0.0.0, como dependencia de desarrollo) | ok | **falla**, `error[yanked]` |

- **Falla cerrado:** sale con 1 si la línea de `exclude-dev` pierde los espacios, gana un comentario, se sangra, va entre comillas, se quita, o se comenta y se repite de otra forma.
- La frase de `dependencias-parte-1.md` sobre las versiones retiradas, que el implementador no había probado, es cierta.

## 4. Las cifras de arm64

Comparadas las 12 filas de la tabla de 100 MB con `arm64-165.log` («antes») y `arm64-166.log` («después» y `v2.1.2`): medianas, extremos y cocientes son correctos con su redondeo. También las de O1, el reparto por capas y el 1,6 del indicador de O3.

## 5. Lo que no se toca

- `nucleo/terceros`, `nucleo/src`, `nucleo/tests`, `Cargo.lock`, `CLAUDE.md`, `NOTICE`, `README.md` y `app/src/main` no tienen ningún cambio en el rango.
- En `nucleo/Cargo.toml`, `deny.toml` y `medidas.rs` solo cambian comentarios.
- Pasan `cargo fmt --check`, `cargo test --locked` (72 + 7 + 3), `cargo deny check`, `check-cabeceras.sh` y `barrido-cabeceras.sh`. `clippy` no lo he repetido en local; en la #167 pasa.

## Nuevo

### 19B-10 (Menor). `--config` en la orden de cargo sustituye la copia y el script no lo ve

- **Dónde:** las órdenes de `gradle/nucleo.gradle.kts:17` y `:76` y las de `build-apk.yml`. Límite con nombre, en `scripts/nucleo/comprobar-twofish.sh:25-26` y `nucleo/README.md:31`.
- **Reproducido:** con otra copia modificada en `nucleo/otra` y sin tocar nada más:
  - `comprobar-twofish.sh --tests` da OK;
  - `cargo build --locked --config 'paths=["otra"]'` compila `otra/src/lib.rs` en lugar de la copia, sin error.
- **Lo que no lo para:** el script lee el grafo con su propia orden, no con la que compila la `.so`. He buscado en los tests y ninguno fija las órdenes de compilación. Una configuración en `CARGO_HOME` sería de la misma clase; eso no lo he ejecutado.
- **Impacto:** hace falta un cambio en un PR, y se ve en la orden de compilación. Es la misma clase que los límites aceptados, pero el texto dice que solo pasan dos combinaciones, y hay una tercera. No bloquea.
- **Arreglo, pequeño:**
  - Un aserto en `CrateLicensesTest`: `gradle/nucleo.gradle.kts` no contiene `--config`, y en `build-apk.yml` la única línea con `--config` es la de `cargo deny`.
  - Añadir al límite con nombre: «o las órdenes o el entorno con que se llama a cargo».

## Revisión experto-seguridad-cripto

- El cifrado no cambia. El manifiesto se compara entero antes de que cargo lo lea, y la configuración de cargo se busca antes de llamarlo (`scripts/nucleo/comprobar-twofish.sh:63-74`).
- El oráculo ya no se puede sustituir con un `.cargo` ni con un `[patch]` dentro del árbol. Queda la vía de 19B-10.

## Revisión Ingeniero Móvil Senior

- El puente, los formatos y la app no cambian. La firma sigue esperando a `nucleo`.
- La medida en el móvil (O3) sigue siendo la puerta de la etiqueta `v3.0.0`.

## Revisión Doctor Rust PhD

- Leer los objetivos y el grafo con `cargo metadata`, y no con una lectura propia de TOML, es lo correcto: cierra las comillas, la sangría, `[patch]` y `[replace]` a la vez.
- `--all-features` cubre también los crates opcionales, y el grafo incluye los de todas las plataformas.

## Textos para el Abogado Digital (revisión final)

- Ningún literal suyo ha cambiado. «La CI comprueba que la copia es el crate publicado más ese parche» es cierta.
- Si se aplica 19B-10, cambia una frase de `nucleo/README.md`, que no es suya.

## Nota sobre el entorno

Una comprobación de seguridad bloqueó una orden mía que borraba mis clones temporales. No la repetí: seguí en directorios nuevos. Quedan restos en `/tmp/claude-0/s/660241588741/scratchpad/rev-19bis`, fuera del repositorio, que se pueden borrar a mano.
