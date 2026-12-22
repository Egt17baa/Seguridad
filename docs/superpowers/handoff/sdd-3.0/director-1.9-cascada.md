# El director: la velocidad de la Cascada (R-14)

22-12-2026, sobre `59fde25a` (rama `ccr-ad702c64-hbv0n0`). Solo lectura: no he cambiado nada en el repositorio. Los experimentos fueron en una copia temporal, ya borrada.

**Resumen:** la lentitud es toda del crate `twofish` 0.8.0, que recalcula sus cajas S y su matriz MDS en cada bloque. Con tablas calculadas una vez por clave, la Cascada pasa de 47,6 s a unos 1,9 s por 100 MB (medido en x86_64, sin el puente), más rápida que la `v2.1.2`. Hacerlo exige una excepción con nombre a dos reglas de `CLAUDE.md`, que deciden el dueño y el Abogado; hasta entonces no hay código.

## 1. De dónde sale la lentitud

Medido en x86_64 (4 CPU, una ocupada por el emulador de otro trabajo; carga 0,9 a 1,3). Mismas versiones que `nucleo/Cargo.lock` y mismo perfil de *release*. Cada cifra es el mínimo de 5 muestras con menos del 2 % de espera de procesador. Las variantes dan los mismos bytes que el crate en 384 000 bloques con 3 000 claves.

| Variante de Twofish | Bloque suelto | Ciclos/byte | GCM, 100 MB |
|---|---|---|---|
| `twofish` 0.8.0, tal cual | 2,16 MB/s | ≈ 970 | 49,3 s |
| + MDS con tablas fijas | 5,3 MB/s | ≈ 390 | 21,7 s |
| + q0 y q1 con tablas fijas | 32 MB/s | ≈ 65 | 3,4 s |
| **Tablas con la clave (4 × 256 `u32`)** | **193 MB/s** | ≈ 11 | **0,57 s** |
| `serpent` 0.6.0 (referencia) | 94 MB/s | ≈ 22 | 1,07 s |
| AES (referencia) | 1 166 MB/s | ≈ 1,8 | 0,09 s |

- **La causa** (`twofish-0.8.0/src/lib.rs`): cada bloque llama 32 veces a `g_func`. Son 640 cajas q calculadas por medios bytes y 256 multiplicaciones en GF(2⁸) hechas bit a bit, con saltos que dependen de los datos (`gf_mult`, `while a > 0`). La MDS es el 60 % del tiempo, las cajas q el 34 % y el resto el 6 %.
- **Ya es de tiempo variable:** el mismo bloque tarda de 6,0 a 8,2 µs según la clave y los datos (37 % de diferencia).
- **Lo que no es:**
  - Opciones de compilación: sin `overflow-checks` da los mismos 2,14 MB/s; el perfil ya tiene `lto = "fat"` y `opt-level = 3`.
  - El CTR bloque a bloque y GHASH: con tablas, GCM va a 174 MB/s frente a 193 del bloque suelto, un 10 %.
  - Preparar la clave en cada registro: 13 µs de los 28 ms de un registro de 64 KiB.
  - Copias entre capas: no hay, las tres cifran en el mismo búfer.
  - El puente (8 a 12 ms por 16 MiB) y el doble borrado (unos 3 ms por 16 MiB).
- GCM solo usa la dirección de cifrar del bloque; `decrypt_block` solo lo usan los tests.

**arm64** (CI #165, ejecución 50961961686, Neoverse-N2, un servidor y no un móvil): la Cascada tarda 38,3 s frente a 2,84 s, 13,5 veces al cifrar y al abrir. Twofish, 37,4 s, 33 veces, 2,7 MB/s, y es el 97,7 % de la Cascada. Serpent 0,58 veces, Camellia 0,66, ChaCha20 0,80. El umbral de R-14 (3 veces) se pasa también en arm64. Es la misma causa: los ciclos por byte no dependen de la arquitectura.

## 2. Las opciones

| | Opción | Cascada, 100 MB (x86_64) | Veredicto |
|---|---|---|---|
| a | Otra versión, opción o crate | — | No existe en la lista aprobada |
| b | Aguas arriba y esperar | 47,6 s hasta que publiquen | Se prepara, no se espera |
| c1 | Twofish propio desde la especificación | ≈ 1,9 s | Rechazada |
| **c2** | **Copia del crate de RustCrypto con un parche que memoriza `g`** | **1,88 s medido en fila, sin el puente** | **Elegida** |
| d | Registros en paralelo, sin tablas | 16,8 a 18,5 s solo Twofish, con 3 CPU libres | No cumple (≈ 6 veces la `v2.1.2`) |
| d′ | CTR por trozos dentro de un registro | Mismo techo que d | Rechazada |
| e | Las tres capas en tres hilos, sin tablas | 42 s (medido) | Inútil: el 94 % es una capa |
| f | c2 + d o c2 + e | ≈ 0,8 s estimado o 1,22 s medido | No compensa en la 3.0 |

- **a.** `twofish` 0.8.0 es la última versión, su única *feature* es `zeroize`, y la rama principal de RustCrypto (14-12-2026) tiene el mismo `lib.rs`. Hay otros Twofish en crates.io (`lsx`, de 2020 y con licencia Zlib; `tc_twofish`, con 83 descargas; `glomar`, `cryptokit`), de un solo autor y fuera de la lista. No los he medido. Adoptar uno sería peor cadena de suministro que 20 líneas propias comprobadas contra RustCrypto.
- **b.** No hay forma de usar la mejora antes de que se publique sin tocar una regla:
  - `[patch]` con git lo rechaza `deny.toml` (`unknown-git = "deny"`).
  - Publicar un *fork* propio en crates.io cumple la letra y no el espíritu: es código propio escondido tras un crate, fuera de la lista y publicado para siempre a nombre del dueño.
  - Una copia en el árbol es c2.
- **c.** La regla dice que los cifrados «son los de los crates de la lista aprobada», y la de licencias, «en la `.so`, solo crates de crates.io». Tanto c1 como c2 las incumplen al pie de la letra, y el Ruling del 9-12-2026 rechazó «escribir las tablas en código propio». Hace falta que el dueño y el Abogado aprueben una excepción con nombre.
  - c2 es la menor posible: el algoritmo sigue siendo el código de RustCrypto. El parche guarda, una vez por clave, lo que `g_func` daría para cada byte, calculado con las funciones del propio crate; ninguna tabla se escribe a mano.
  - La CI puede comprobar que la copia es el crate publicado, con la suma de `Cargo.lock`, más ese parche. Un Twofish escrito desde la especificación no ofrece esa garantía.
  - El riesgo es un índice mal puesto: es determinista y lo ve el diferencial contra el crate publicado.
- **d.** Con tablas, dos hilos bajan la capa de Twofish de 0,54 a 0,30 s. A cambio hay N registros vivos en memoria, un escritor que ordena, cancelación y borrado de lo que esté en vuelo, y `FileCrypto.kt` deja de ser una llamada por registro. `KdfLock` no se ve afectado: solo lo toma la derivación.
- **d′.** Obliga a componer GCM a mano con `ctr` y `ghash`. Es un modo propio.
- **EgtKorin:** no tiene Twofish ni Serpent; no hay nada que traer.

## 3. El canal lateral de caché

- **La `v2.1.2` ya usaba tablas con la clave.** `TwofishEngine` de Bouncy Castle 1.80.2 llena `gSBox` (1 024 enteros) en `setKey` y lo indexa con bytes del estado en `Fe32_0`; lo he comprobado desensamblando el jar.
- **Frente a la 3.0 de hoy mejora una cosa y cambia otra.** Desaparecen los saltos que dependen de datos secretos, y con ellos la diferencia del 37 %. A cambio las lecturas pasan de tablas de 16 bytes a una de 4 KiB, como en la `v2.1.2`.
- **Frente a lo publicado no es una regresión:** es la misma clase de fuga que tienen todas las versiones hasta la 2.1.3.
- **Quién podría explotarlo.** Hace falta código nativo en el mismo móvil, a la vez que el usuario cifra o abre, midiendo la caché compartida.
  - Las tablas están en memoria privada de Clavero, así que no vale la técnica de páginas compartidas.
  - No hay vía remota: la app no ofrece cifrado por red.
  - El atacante conoce las entradas del CTR (el *nonce* va en la cabecera), no las salidas. No conozco un ataque práctico publicado contra Twofish con tablas de clave; es teórico, no imposible.
- **En la Cascada** solo expondría la clave de la capa de Twofish. AES va por instrucciones del procesador y `serpent` está hecho por cortes de bits, sin tablas. Las tres claves salen de HKDF, así que una no da las otras.
- **En «Twofish-256» solo** (solo lectura en la 3.0) expondría esa clave al abrir, igual que siempre.
- Ningún texto dice «tiempo constante». Eso no cambia.

## 4. Rulings

- **R14-1.** La causa es el cálculo de `g` en cada bloque dentro de `twofish` 0.8.0, no el núcleo, el puente, el perfil ni el troceo — por las medidas de la §1 — coste si es un error: ninguno, se vuelve a medir tras el arreglo.
- **R14-2, la opción elegida: c2.** Twofish pasa a una copia del crate `twofish` 0.8.0 en `nucleo/terceros/twofish-tablas/`, con un solo parche que memoriza `g` en 4 × 256 `u32` por clave. El `twofish` 0.8.0 de crates.io se queda en `[dev-dependencies]` como oráculo.
  - Cifra esperada en x86_64: la capa de Twofish, de 44,9 s a unos 0,6 s por 100 MB; la Cascada, de 47,6 s a unos 1,9 o 2,0 s, unas 0,7 veces la `v2.1.2`.
  - En el Neoverse-N2, unos 1,8 s y 0,65 veces. Es una estimación, no una medida.
  - Motivo: es la única opción que cumple el umbral, y la de menos código propio.
  - Coste: una excepción con nombre a dos reglas y una copia que vigilar.
  - Coste si es un error: un fallo determinista que ven el diferencial y el oráculo. El formato no cambia ni un byte.
- **R14-3.** El Ruling del 9-12-2026 se mantiene para c1: no se escribe Twofish ni tablas a mano desde la especificación. Se levanta solo para c2, y solo con el sí del dueño y el dictamen del Abogado al principio — porque cambia el texto de dos reglas de `CLAUDE.md` y O-3 es del Abogado; «el cómo, el director» no alcanza para cambiar una regla — coste: una pregunta al dueño.
- **R14-4, aguas arriba.** El parche se guarda en formato de RustCrypto (`nucleo/terceros/twofish-tablas.patch`). Abrir el PR es un acto público a nombre del dueño: lo decide él, y la 3.0 no lo espera. La copia se retira cuando RustCrypto publique una versión con tablas, y la condición queda escrita en la copia.
- **R14-5.** Rechazadas a, c1, d′, el `[patch]` con git y el *fork* publicado, por lo dicho en la §2.
- **R14-6.** d, e y f no entran en la 3.0 — sin tablas no cumplen, y con tablas ahorran menos de 1 s por 100 MB a cambio de concurrencia en el camino de los secretos — coste: si un móvil real pasa de 10 s por 100 MB con tablas, vuelve en la 3.1+.
- **R14-7, R-14 se reescribe al cerrar la tarea.** Sale «lento». Queda: «Twofish usa tablas indexadas por datos secretos, como la `v2.1.2`; no es de tiempo constante».
  - Límite nuevo con nombre: al mover el cifrado quedan en la pila copias de la clave expandida, ahora de 4 KiB, que no se borran. Es la misma clase que R-23, y el crate de hoy ya lo hace con sus subclaves.
- **R14-8, AES no se toca.** Tarda 2,3 y 2,4 veces la `v2.1.2` en arm64, y 1,9 y 2,5 en x86_64. No es R-14.
  - Es el más rápido en términos absolutos: 100 MB en 0,15 s.
  - El cifrado ya usa las instrucciones del procesador: el núcleo solo va a 2 259 MB/s con registros de 64 KiB en el N2. El camino de la app va a 656 MB/s; atribuyo la diferencia al puente y a `FileCrypto.kt` (una llamada, dos copias y dos borrados por registro), pero no la he perfilado.
  - El rival de esa medida es el AES de una JVM de escritorio, no el de Android.
  - Se mide en el móvil con las pruebas de la puerta de la etiqueta. Si allí AES pasa de 2 veces la 2.1.x o baja de 100 MB/s, una tarea de la parte 2 agrupa varios registros por llamada del puente, sin cambiar el formato.
  - Abrir es más lento que cifrar (1 305 frente a 2 114 MB/s) porque autentica antes de descifrar. Es una propiedad que se queda.
- **R14-9, los textos.** El aviso de la Cascada sigue siendo cierto con tablas: sería la opción ofrecida más lenta, unas 1,5 veces Camellia y 15 veces AES. La frase R-2 de las notas, sobre la lentitud al abrir, previsiblemente sobra. Las dos van al Abogado final con las medidas nuevas.

## 5. El objetivo medible

- **O1**, en x86_64 y en `medidas-arm64`, con el banco del núcleo (64 KiB y 16 MiB, cifrar y abrir): Twofish-256-GCM va al menos tan rápido como Serpent-256-GCM. Hoy son 2,0 frente a 78 a 94 MB/s en x86_64 y 2,7 frente a 120 en arm64. Se esperan unos 170 frente a 93.
- **O2**, mismas máquinas, `Medidas.kt` con 100 MB: la Cascada y Twofish-256 tardan como mucho 1,0 veces la `v2.1.2`. Hoy son 17,5 y 13,5 la Cascada, y 40 y 33 Twofish. Se esperan unas 0,7 y 0,55.
- **O3**, en el móvil: el umbral de R-14 no cambia (3 veces la 2.1.x y 60 s por 100 MB) y sigue siendo la puerta de la etiqueta `v3.0.0`. Indicador que vale en cualquier máquina: la Cascada tarda como mucho 2,5 veces Serpent sola. Hoy son 37 y 40 veces; se esperan 1,8.

## 6. El encargo: tarea 1.9 bis

**Paso 0, bloqueante.** El sí del dueño (§8) y el dictamen del Abogado al principio, en `sdd-3.0/abogado-1.9bis-twofish.md`, sobre:
- el texto de la excepción en «Solo primitivas estándar» y en «en la `.so`, solo crates de crates.io»;
- la atribución de un archivo modificado (Apache-2.0, art. 4.b; la licencia elegida de `twofish` en `NOTICE` es Apache-2.0);
- la licencia del parche (MIT OR Apache-2.0, para poder ofrecerlo aguas arriba) y la excepción de «terceros», por nombre, en `check-cabeceras.sh`;
- la frase de primitivas del README para la parte 7 y la pantalla de Licencias.

**Archivos:**
1. `nucleo/terceros/twofish-tablas/`: copia byte a byte del `twofish` 0.8.0 del registro de cargo (`src/`, `tests/`, las dos licencias, README y CHANGELOG).
   - `Cargo.toml` propio: nombre `twofish-tablas`, `publish = false`, sin *benches*.
   - `CAMBIOS.md`: de qué versión y suma sale, qué cambia y cuándo se retira.
2. El parche, solo en `src/lib.rs`:
   - un campo `t: [[u32; 256]; 4]`;
   - el cuerpo actual de `g_func` para un byte pasa a una función privada que llena `t` al final de `key_schedule`, para 128, 192 y 256 bits;
   - `g_func` queda en cuatro lecturas y tres XOR;
   - `Drop` borra `t`;
   - el aviso de modificación en la cabecera.
   - No se tocan `sbox`, `gf_mult`, `mds_column_mult`, `h`, `rs_mult`, las rondas ni `consts.rs`. Sin `unsafe`.
3. `nucleo/terceros/twofish-tablas.patch` y `scripts/nucleo/comprobar-twofish.sh`, en el trabajo `nucleo` de la CI. El script toma el crate del registro, aplica el parche y exige que sea igual a la copia, salvo `Cargo.toml` y `CAMBIOS.md`. Falla cerrado.
4. `nucleo/Cargo.toml`: `twofish-tablas` por `path`, con `zeroize`; `twofish = "=0.8.0"` pasa a `[dev-dependencies]`. `Cargo.lock` no gana ningún crate del registro. En `nucleo/src/prim/aead.rs` solo cambia el `use`.
5. Lo que acompaña: `NOTICE`, `assets/licenses/notice.txt`, Licencias, `licencias-crates.sh`, `checkCrateLicenses`, `check-cabeceras.sh`, `comprobar-so.sh` si lista crates, `dependencias-parte-1.md`, las dos reglas de `CLAUDE.md` con el texto del Abogado, y el diseño (§10 y R-14).
   - **Por comprobar:** que `cargo deny` acepte el crate por `path` sin relajar `[sources]`, y que los avisos de seguridad de `twofish` se sigan mirando aunque sea dependencia de desarrollo (`exclude-dev = true` podría sacarlo; si es así, un paso propio).

**Tests**, primero en rojo donde se pueda:
- **T1.** Los del crate sin tocar, con `cargo test` sobre la copia: los tres de valores intermedios del documento de Twofish y los encadenados de `tests/mod.rs`. Son los vectores oficiales. No se añaden archivos de datos de terceros; el KAT completo, solo con dictamen del Abogado.
- **T2.** Un diferencial en `nucleo` contra el `twofish` 0.8.0 publicado. Con `proptest`: claves de 16, 24 y 32 bytes y bloques al azar, `encrypt_block` y `decrypt_block` iguales, al menos 10 000 casos, más las claves límite (todo ceros, todo FF, un solo bit).
- **T3.** Todo lo existente sin cambiar un byte esperado:
  - `ecb_vectores_oficiales`, `vectores_largos`, `cascada_capas_independientes` y los vectores del oráculo de Twofish-GCM y de la Cascada;
  - `los_cifrados_borran_su_clave_al_soltarse`, ampliado a la tabla y con su control;
  - la autoprueba, sin cambios (alcance de R8-14);
  - las suites enteras de la app y de `jvm-check`, con «lo retirado se sigue leyendo» y la comprobación de mismos bytes de `Medidas.kt`.
- **T4.** Una mutación: intercambiar dos índices de `t` en `g_func` tiene que hacer fallar T1, T2 y T3. Se apunta en el informe.
- Lo de siempre: `cargo fmt`, `clippy` pedante, `cargo test --locked` en dev y en *release*, `cargo deny`, `check-cabeceras.sh`. Miri no aplica.

**Medidas.** Antes y después, en la misma tanda y en esta máquina: `cargo bench --bench medidas` y `./gradlew -p jvm-check medidas`. Después, `medidas-arm64` en la CI. Van a una sección «Tras la 1.9 bis» de `medidas-parte-1.md`, sin borrar las de antes, con el tamaño de las `.so`.

**Parada.** El implementador para y vuelve al director si:
1. falta el paso 0: entonces no hay código en la rama;
2. un test existente necesita cambiar un byte esperado;
3. el parche necesita tocar algo fuera del `struct`, `key_schedule`, `g_func` y `Drop`; *[ampliada el 22-12-2026 por R14-10 (`director-1.9bis-parada-3.md`): son seis sitios de `src/lib.rs`: la cabecera, el campo del `struct`, su valor inicial en `new_from_slice`, `g_byte` con `g_func`, el relleno al final de `key_schedule` y `Drop`]*
4. no se cumplen O1 u O2 (el siguiente paso sería poner q y MDS como tablas fijas, que deja preparar la clave en 9 µs en vez de 63);
5. `cargo deny` o `checkCrateLicenses` no quedan en verde sin relajar una regla general;
6. en ningún caso se abre nada aguas arriba.

El informe cierra con las tres secciones de revisión y los textos para el Abogado. Lo revisan `revisar-codigo-rust`, `seguridad-cripto-rust` y `experto-seguridad-cripto`.

## 7. Cuándo

**Ahora, como tarea 1.9 bis, antes de la 1.10.** El cierre de la parte 1 ya revisa `prim/`, las licencias y las medidas, así que la cubre sin reabrir nada después. Mientras llegan el sí del dueño y el dictamen del Abogado, sigue lo de la 1.10 que no toca `prim/` ni las licencias (RB-1 a RB-4). La puerta FA0-10 no depende de esto.

## 8. Lo que decide el dueño

1. **Necesaria:** ¿aprueba la excepción con nombre para Twofish? Sería una copia del crate de RustCrypto con un parche de velocidad que no cambia el algoritmo ni un byte, vigilada por la CI y retirable. Recomiendo que sí.
   - Si dice que no, R-14 sigue con nombre y la única mejora dentro de las reglas es d, en la parte 2: unos 12 a 17 s por 100 MB en 4 núcleos, que no cumple el umbral y carga todos los núcleos.
2. **Opcional, no bloquea:** si ofrece el parche a RustCrypto con su cuenta, y cuándo. El texto pasaría antes por el Abogado. Está por comprobar la política de ese proyecto sobre contribuciones.

## 9. Qué cambiaría con otras cifras

- **arm64 de la CI ya está y no cambia nada:** 13,5 veces, misma causa y mismo remedio.
- **Si tras el parche O1 falla en arm64 o en `armeabi-v7a`,** vuelve al director: primero las tablas fijas, y después d en la 3.1+.
- **Si el móvil pasa de 60 s o de 3 veces con tablas,** la etiqueta se para y d entra antes de etiquetar.
- **Si AES sale mal en el móvil frente a la 2.1.x,** se aplica la tarea de R14-8 en la parte 2.

## Para `progress.md`

- Ruling (director, 22-12-2026, R14-1 a R14-9): la lentitud de la Cascada es el cálculo de `g` en cada bloque de `twofish` 0.8.0 (≈ 970 ciclos/byte; medido). Se elige una copia del crate con un parche que memoriza `g` por clave (tarea 1.9 bis, antes de la 1.10), con el sí del dueño y el dictamen del Abogado al principio, porque es una excepción con nombre a «Solo primitivas estándar» y a «solo crates de crates.io». Esperado: la Cascada, de 47,6 s a unos 1,9 s por 100 MB en x86_64, unas 0,7 veces la `v2.1.2`. Sin hilos en la 3.0. AES no se toca y se mide en el móvil. arm64 (CI #165): 13,5 veces, misma causa.
