# El director: la parada 3 de la 1.9 bis y la memoria de la 1.9 (R14-10, R14-11)

22-12-2026, sobre `ecad86fb` (rama `ccr-ad702c64-hbv0n0`). Solo lectura: no he cambiado nada, ni he lanzado tests, Gradle ni `comprobar-twofish.sh`.

**Resumen:** la línea de `new_from_slice` se acepta y no vuelve al Abogado. La memoria medida basta, sin cambio de código. El orden de lo que queda no cambia. La 1.9 bis no está cerrada: faltan su revisión independiente y la CI con `medidas-arm64`.

## Lo comprobado

- **La copia frente al crate.** La he comparado con el `twofish-0.8.0` del registro local de cargo (`diff -rq`):
  - Solo difieren `src/lib.rs` y `Cargo.toml`, y `CAMBIOS.md` es nuevo.
  - Faltan `benches/`, `Cargo.lock`, `Cargo.toml.orig` y `.cargo_vcs_info.json`, como dice `CAMBIOS.md`.
  - `src/lib.rs` cambia en seis sitios, los mismos seis del parche.
- **El uso de la tabla.** `g_func` solo se llama desde las rondas (`lib.rs:257-264` y `:305-312`). `key_schedule` llena las 1 024 entradas antes de volver (`:187-192`), y `new_from_slice` es el único constructor (`:212-219`).

## Rulings

**R14-10. La línea `t: [[0u32; 256]; 4],` de `new_from_slice` (`lib.rs:216`) se acepta. No vuelve al Abogado.**

- **Por qué se acepta:**
  - El fallo es de mi lista de la parada 3 (`director-1.9-cascada.md:140`). El §6.2 pedía un campo nuevo, y en Rust un campo no existe sin su valor inicial en el único constructor.
  - La línea no tiene lógica: pone ceros, igual que `s` y `k` en las líneas de al lado.
  - La parada protegía el algoritmo, y lo que no se podía tocar está intacto (`sbox`, `gf_mult`, `mds_column_mult`, `h`, `rs_mult`, las rondas y `consts.rs`).
  - Evitar la línea con `Default` o `MaybeUninit` sería más parche, y peor.
- **El implementador hizo bien en seguir.** El encargo no se podía cumplir de otro modo, y lo declaró al principio de su informe.
- **La lista permitida queda en seis sitios de `src/lib.rs`:** la cabecera, el campo del `struct`, su valor inicial en `new_from_slice`, `g_byte` con `g_func`, el relleno al final de `key_schedule` y `Drop`. Cualquier otro cambio en la copia para, como dice `CLAUDE.md`.
- **Por qué no vuelve al Abogado:**
  - Su condición es de archivo: «si el parche toca algo más que `src/lib.rs`» (`abogado-1.9bis-twofish.md:266`). El parche solo toca ese archivo.
  - El texto de la excepción («un solo cambio, en `src/lib.rs`») y el de `CAMBIOS.md` siguen siendo ciertos.
  - Lo verá igualmente en su revisión final.
- **Coste si es un error:** ninguno técnico. Una tabla a medio llenar la verían T1 a T3. Si el Abogado final leyera su condición de otro modo, es una consulta, sin tocar código.

**R14-11. La memoria medida basta. No hay cambio de código ni puerta nueva.**

- **Por qué:**
  - La condición del plan no se da. Pedía un Ruling si el pico pasaba de lo que aguanta la JVM. El montón mínimo es igual o menor que en la `v2.1.2` en todos los casos.
  - Solo sube el total de una bóveda en su tope de 24 MiB con AES: 195 MiB residentes frente a 143. Son los 48 MiB nativos de dos veces la entrada.
  - Ese pico es menor que el de Argon2id (64 o 128 MiB nativos), que ya ocurre en cada desbloqueo y no a la vez.
  - Con la Cascada el total baja: 196 MiB frente a 251.
  - Las tablas de Twofish no cambian nada: 4 KiB en la pila.
- **Lo que se confirma:**
  - **AD-15:** `comprobar` se queda como está. Sigue exigiendo que Argon2id quepa en ¾ del montón aunque ya no lo use. Da el mismo resultado que la `v2.1.2` y es la defensa de R-11. Relajarlo sería un cambio de comportamiento, para la 3.1+ y con decisión.
  - **AD-17:** los dos borrados se quedan. Cuestan entre un 3 y un 5 %.
- **R-11 sigue como riesgo con nombre, con estas cifras.**
  - Queda sin medir lo que hacen ART y `lmkd`: las medidas son de una JVM de escritorio.
  - En el plan y en el diseño se corrige «la cascada tiene dos intermedios», que ya no es cierto. Va en la 1.10, con los documentos.
- **Vuelve al director si:**
  - una parte posterior hace coincidir dos `aead` grandes, o un `aead` con Argon2id;
  - la tarea de R14-8 agrupa registros sin un tope de memoria nativa por llamada;
  - en el móvil, abrir o guardar una bóveda grande cierra la app.
- **Coste si es un error:** en un móvil con poca memoria, Android cierra la app al abrir o guardar una bóveda cerca del tope. No se pierden datos, porque los guardados son atómicos. El arreglo sería cifrar en el sitio (una vez la entrada en lugar de dos), sin cambiar el formato.

## Qué resultado hace volver el asunto al director

**La revisión independiente de la 1.9 bis.** Vuelve si:
- hay un Crítico o un Importante;
- un hallazgo pide cambiar el parche fuera de los seis sitios. Fuera de `src/lib.rs` va además al Abogado y al dueño;
- duda de «el algoritmo y el resultado son los mismos»: por ejemplo, que T2 no cubra el descifrado o las claves de 128 y 192 bits;
- encuentra una forma de pasar `comprobar-twofish.sh` sin cambiar a la vez la copia y el parche.

No vuelve por menores e Info que no tocan el parche: van en una ronda corta, como en R8-22. Un texto que no sea literal del dictamen va al Abogado final.

**La CI con `medidas-arm64`.** Vuelve si:
- O1 u O2 fallan en arm64 (parada 4). Las tablas fijas de q y MDS serían otro cambio en la copia, y piden otra vez el sí del dueño y el dictamen del Abogado antes de cualquier código;
- falla un test del núcleo en ARM;
- el paso nuevo `comprobar-twofish` falla en GitHub por algo que no sea del entorno, o acepta alguno de sus catorce cambios;
- deja de estar en verde alguna de las obligatorias (`build`, `jvm-check`, `nucleo`).

No vuelve si O1 y O2 se cumplen. Entonces las cifras van a «Tras la 1.9 bis» y a `progress.md`, y la frase R-2 de las notas y la segunda frase del aviso de la Cascada van al Abogado final con ellas. Un *runner* que no arranca se relanza. AES sigue en R14-8.

## El orden de lo que queda

No cambia.

1. **Cerrar la 1.9 bis:** revisión aprobada y CI en verde con `medidas-arm64` sobre su último commit.
2. **Cerrar la 1.6** (R6-1 a R6-13). Puede seguir en su árbol mientras tanto.
   - La rama del emulador se une después del verde de la 1.9 bis.
   - Tras unirla se repiten `cargo test --locked`, `checkCrateLicenses` y `comprobar-twofish.sh`.
   - El «después» de FA0-10 se mide sobre el árbol unido, que es la `.so` que se publicará.
   - `medidas-arm64` solo se repite si la 1.6 toca `prim/`, el perfil de *release* o las dependencias de la `.so`.
3. **La 1.10, cierre de la parte 1,** sin PR. Su primer commit lleva RB-1 a RB-4, el aviso de `subtle` y las correcciones de documentos de R14-10 y R14-11. La puerta FA0-10 la sigue bloqueando (R-F).

## Para `progress.md`

- Ruling (director, 22-12-2026, R14-10): la línea `t: [[0u32; 256]; 4],` de `new_from_slice` se acepta; es el valor inicial del campo que pedía el §6.2 y la lista de la parada 3 la olvidó. La lista permitida del parche queda en seis sitios de `src/lib.rs` (cabecera, campo, su valor inicial, `g_byte` con `g_func`, el relleno en `key_schedule` y `Drop`). No vuelve al Abogado: su condición es que el parche no toque más que `src/lib.rs`, y se cumple — coste si es un error: ninguno técnico; una consulta al Abogado final.
- Ruling (director, 22-12-2026, R14-11): la memoria medida en la 1.9 basta. El núcleo no pide más montón que la `v2.1.2`, y el pico nativo de `aead` (dos veces la entrada, 48 MiB con una bóveda de 24 MiB) es menor que el de Argon2id y no coincide con él. `comprobar` (AD-15) y el doble borrado (AD-17) se quedan. R-11 sigue con nombre, sin medir en ART — coste si es un error: un cierre de la app con una bóveda en su tope en un móvil con poca memoria, sin pérdida de datos; arreglo, cifrar en el sitio.
- La 1.9 bis sigue pendiente de su revisión independiente y de la CI con `medidas-arm64`. El orden no cambia: 1.9 bis, cierre de la 1.6, 1.10.

## Revisión experto-seguridad-cripto

- El algoritmo no cambia. Las tablas las calcula `g_byte` con `sbox` y `mds_column_mult` del propio crate (`nucleo/terceros/twofish-tablas/src/lib.rs:144-153`), y se llenan enteras antes de usarse (`:187-192`).
- `Drop` borra la tabla (`:349`). Las copias de 4 KiB que deja mover el cifrado son el límite con nombre de R14-7.
- No he ejecutado T1 a T4: los valido por el informe. La revisión independiente los repite.

## Revisión Ingeniero Móvil Senior

- La memoria es de una JVM de escritorio con SerialGC (`medidas-parte-1.md:118-146`), no de ART. `lmkd` no se ve ahí.
- El puente, `FileCrypto.kt` y los formatos no cambian con ninguno de los dos Rulings.

## Revisión Doctor Rust PhD

- La línea aceptada es la forma idiomática y la única sin `unsafe` (`lib.rs:212-217`). El campo está en `:52`.
- `#[derive(Clone)]` (`:47`) es del original y ahora copia también los 4 KiB. Cada copia tiene su `Drop`.
- Los índices son `u8` sobre `[u32; 256]` (`:155-161`): no puede haber *panic* por índice.

## Textos para el Abogado Digital (revisión final)

- Ninguno nuevo. Recordatorio: el parche tiene seis sitios en `src/lib.rs`, uno más que la lista de la parada 3. El texto de la excepción y `CAMBIOS.md` no cambian.
