# 3.0, parte 2, tarea 2.5: `.sgenc` por lotes en el núcleo

23-12-2026. Encargo: plan de la parte 2, «Tarea 2.5», con R14-8, R16 y R18-2. No cambia ningún formato ni ningún mensaje. `CaracterizacionTest`, `EfectosDeFlujoTest` y `DatosFijosTest` no se han tocado. Commit del código: `bf36f4c6`.

> **Actualizado con la ronda de R23** (última sección). Desde `d92f0eaf` va **un registro por llamada**: lo que dice abajo de lotes de cuatro, de la salida a medias por lotes, de las cifras de «Medidas» y de los dos fallos en el mismo lote describe `bf36f4c6`, y ya no vale.

## Qué se ha hecho

- **`prim/aead.rs`:** `Preparado`, con la interfaz del plan (`nuevo`, `sellar_en`, `abrir_en`). Expande las claves una vez por archivo. Las funciones de un solo uso no cambian.
- **`formato/flujo.rs`:** `Flujo`, con el nombre, los lotes y el último. Todo error lo deja terminado, y no se escribe nada de un lote hasta que han salido bien todos sus registros.
- **Puente:** `flujoNuevoCifrar`, `flujoNuevoAbrir`, `flujoNombre`, `flujoLote` y `flujoSoltar`, como en el plan.
- **Kotlin:** `encryptStream` y `decryptStream` pasan por el flujo, con cuatro registros por llamada. Fuera `keyForHeader`, `rawKeyHkdf` y `fileKey`, que ya no usaba nadie.
- **I-4:** `lib.rs` ya no lleva el `expect(dead_code)` de `mod manejador`.
- **La frase de la medida del móvil,** copiada en los pendientes de la parte 7 del plan general.

## Para el carril C

```rust
Preparado::nuevo(alg: Alg, clave: &[u8; 32]) -> Result<Preparado, Codigo>
Preparado::sellar_en(&self, nonce: &[u8; 12], aad: &[u8], buf: &mut Vec<u8>) -> Result<(), Codigo>   // y abrir_en
Flujo::nuevo(de: De, sentido: Sentido, alg, clave: &[u8; 32], prefijo: [u8; 7], aad: &[u8]) -> Result<Flujo, Codigo>
Flujo::nombre(de, nombre: &[u8]) -> Result<Zeroizing<Vec<u8>>, Codigo>
Flujo::lote(de, largo, ultimo, sitio, leer, escribir) -> Result<usize, Codigo>
// jni/formatos.rs: static FLUJOS: Tabla<Flujo>. jni/mod.rs: anadir_tramo y escribir_tramo
```

- Un flujo de un contacto usa `De::Contacto`, que lleva un `expect(dead_code)`: la 2.12 lo quita.
- `FLUJOS` es privada de `jni/formatos.rs`. La 2.12 tiene que abrirla con `pub(super)`.
- `buf` tiene que traer ya el sitio de las etiquetas: `Preparado` no reserva.
- La clase y el estado se comprueban en cada entrada (I-1). El sentido lo lleva el flujo: las dos entradas valen para los dos y ninguna lo recibe.

## R18-2, la salida a medias

1. **Nunca más bytes que la 2.1.2, y ninguno sin autenticar.** Al cifrar se lee un registro del lote siguiente antes de escribir el actual. `laEntradaFallaEnCadaBorde`, `registrosCambiadosDeSitio`, `cortadoEnCadaRegistro`, `falloAMitad`.
2. **Los lotes anteriores, completos y exactos.** Con diez registros, en los mismos tests.
3. **Una salida que falla** en el borde de cada lote, al vaciarla o al cerrarla da lo mismo que el oráculo, con el `use` y el búfer de quien llama: `laSalidaFallaEnCadaBordeAlVaciarOAlCerrar`.
4. **Los cuatro sitios que llaman siguen borrando la salida** (en `app/src/main/java/app/seguridad/`):

| Quien llama | Dónde borra |
|---|---|
| Cifrar un archivo | `ui/screens/SecurityToolsScreen.kt:685`, `:688` y `:691` |
| Abrir un archivo | `ui/screens/SecurityToolsScreen.kt:728`, `:731`, `:734` y `:737`; al arrancar, `Arranque.kt:25` |
| Cifrar para un contacto | `ui/screens/PkActionsScreen.kt:317`, `:320` y `:323` |
| Abrir lo de un contacto | `vault/PkActions.kt:575` |

## Medidas

En `medidas-parte-2.md`. En x86_64 pasan las cuatro; **arm64 está sin medir**.

- **V1:** de 0,51 a 0,96 veces lo de antes. La Cascada, 0,91 al cifrar y 0,92 al abrir.
- **V2:** AES-256, 1,07 veces la `v2.1.2` al cifrar y 1,41 al abrir.
- **V3:** 266 770 bytes de pico, igual con 1 MB que con 1 GB.
- **V4:** 5 MiB de montón mínimo, como antes.
- **Cancelación:** como mucho un lote sin mirar los flujos: 0,2 ms con AES y 4,7 con la Cascada (calculado).

## Pruebas

Sobre `bf36f4c6`, salvo donde se dice:

- **`:app`:** `testDebugUnitTest`, 3 199 tests, 0 fallos; `assembleDebug`, `lintDebug`, las cuatro comprobaciones y `minifyReleaseWithR8`, bien.
- **`jvm-check`:** 3 064 tests, 0 fallos.
- **Rust** (el mismo código, antes del commit)**:** `fmt` y `clippy -D warnings`, limpios, con los tres avisos de siempre por los crates sin usar (2.1). `cargo test --locked`: 118 tests de la biblioteca, 0 fallos (121 con `prueba-abort`, 143 con `prueba-campo`), más 10 de integración.
- **Miri:** cuatro de los siete tests de `flujo`: `el_flujo_borra_al_soltarse`, `largos_que_no_valen`, `cada_entrada_mira_la_clase_y_el_estado` y `el_nonce_es_prefijo_contador_y_ultimo`. Tarda 20 minutos. **Sin pasar por Miri:** `ida_y_vuelta_por_lotes`, `contador_agotado`, `sin_memoria` y `preparado_igual_que_sellar`. `manejador` no ha cambiado y no se ha repetido.
- **Tres ABI en *release*:** `comprobar-so.sh` las da por buenas: 735 504 (arm64), 534 376 (armv7) y 926 704 bytes (x86_64). Son entre 17 y 32 KB más que en la 2.4.
- **Mutaciones:** 14, todas cazadas. Nueve en `flujo.rs` (la marca de último, el contador, la clase, seguir tras un fallo, usar `u32::MAX`, no borrar, no mirar el sitio, 17 registros y escribir antes de tiempo) y cinco en `FileCrypto.kt` (leer el lote siguiente entero, no vaciar la salida, no borrar el lote, aceptar un archivo cortado y escribir pese al fallo).
- **Sin ejecutar:** nada en Android ni en arm64.

## La mutación pendiente de la 2.4

Cambiar `ArgumentoInvalido` por `Interno` en `Copia::leer` (`nucleo/src/jni/formatos.rs`) hace fallar `TextoDiferencialTest.argumentosQueNoValen`, y también el de `FlujoDiferencialTest`. Restaurada.

## Desvíos

- El plan habla de «dos arrays»: al cifrar son dos, y al abrir uno. En los dos casos la entrada y la salida son el mismo array.
- `Lado.kt`: `Salida` pasa a ser `open`, para los tests nuevos. No cambia nada más del banco.
- V1 y V2 se han medido con el tiempo de CPU del hilo y no con el reloj, porque la máquina estaba ocupada por otros trabajos.
- `medidas.rs` y `Medidas.kt` tienen una sección nueva cada uno (`flujo` y `memoria-archivo`). `medidas-arm64` ejecuta la primera sin cambiar el flujo de la CI, y tardará algo más. La segunda solo corre si se pide.

## Límites

- **Dos fallos en el mismo lote:** si un registro está dañado y además la entrada falla más adelante, dentro del mismo lote, sale el error de la entrada. La 2.1.2 daba el primero. Pasa lo mismo al cifrar si falla la salida y luego la entrada. En los dos casos hay error y quien llama borra. **R18-2 dice «el error es el mismo»: lo decide la revisión.** Evitarlo obliga a volver a un registro por llamada o a procesar el lote parcial cuando la entrada falla.
- **16 registros por llamada superan V3** por entre 5 y 15 KB. Afecta a la frase de la parte 7.
- `Preparado` guarda las claves expandidas mientras vive el flujo, y las borra al soltarlo. Al construirlo pueden quedar copias en la pila (R-23), como antes en cada registro.
- Los tests de Rust y `FlujoDiferencialTest` se escribieron con el código o después, no antes. Lo que prueba que miran algo son las mutaciones.
- `el_flujo_borra_al_soltarse` usa un `unsafe` para mirar la capacidad del búfer, solo en el test.

## Revisión experto-seguridad-cripto

- El *nonce* es prefijo, contador y marca de último (`nucleo/src/formato/flujo.rs:246`). El contador no se repite ni da la vuelta: agotado es `DEMASIADO_GRANDE` (`:238`).
- Ningún byte sin autenticar sale del núcleo: se escribe después del bucle que abre (`nucleo/src/formato/flujo.rs:165`).
- Un flujo con un fallo no procesa nada más (`nucleo/src/formato/flujo.rs:108`): no se puede volver a usar un contador.
- Los datos asociados son la cabecera tal como llega.
- Solo la derivación va bajo `KdfLock` (`app/src/main/java/app/seguridad/crypto/FileCrypto.kt:89` y `:154`), y `CryptoInventarioTest` lo exige.
- Los búferes en claro se borran por los dos lados: `FileCrypto.kt:121`, `:180` y `:188`; en Rust, tras cada lote.
- Topes antes de reservar: 16 registros, 1 024 bytes de nombre, y el sitio de la salida.

## Revisión Ingeniero Móvil Senior

- El manejador se crea y se suelta con `Nucleo.conManejador`, también con una cancelación. Cien fallos seguidos no dejan ninguno (`soltarEsSeguro`; la tabla tiene 64 sitios).
- Memoria constante, y un solo juego de arrays por archivo (`FileCrypto.kt:111`).
- Quedarse sin memoria en un lote es `OutOfMemoryError`, que las pantallas ya recogen; al derivar, el aviso de siempre (`sinMemoria`).

## Revisión Doctor Rust PhD

- `unsafe` nuevo fuera de los tests: solo los cinco registros, con su `SAFETY` (`nucleo/src/jni/formatos.rs:281` a `:313`), y B-3 los compara con las funciones.
- Copiar de Java y a Java no usa `unsafe` (`nucleo/src/jni/mod.rs:142` y `:162`). El precio es una copia más por trozo de 16 KiB, y V2 pasa con ella.
- Todas las entradas pasan por `entrada`, y las reservas, por `reservar`.
- Los búferes de un lote se reservan una vez y no crecen.

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo. Los mensajes son los de la 2.1.2.

## Archivos comunes tocados

`nucleo/src/lib.rs`, `nucleo/src/formato/mod.rs`, `nucleo/src/jni/mod.rs`, `nucleo/src/prim/aead.rs`, `nucleo/benches/medidas.rs`, `CryptoInventarioTest.kt`, `KdfLock.kt` (un comentario), `Medidas.kt` y el plan general.

## La ronda de R23

Encargo: `director-2.5-un-registro.md` (R23-1 a R23-3) y `tarea-2.4-2.5-revision.md`. Repaso, aprobado: `tarea-2.5-R23-repaso.md`.

| Commit | Qué |
|---|---|
| `3594baf5` | B-2 de la revisión: `REGISTRO` de 1 KiB con Miri, y `--lib flujo` en la CI y en `WorkflowHardeningTest` |
| `d92f0eaf` | Un registro por llamada, el test estricto, la salida exacta en `CaracterizacionTest` y los planes |
| El de este texto | V1 a V4 con un registro, y las frases viejas (B-2 del repaso) |

- **`REGISTROS_POR_LLAMADA = 1`** (`app/src/main/java/app/seguridad/crypto/FileCrypto.kt:29`). El código por lotes sigue, y sus tests de Rust también.
- **`unoDosYTresFallos`:** 900 vueltas con semilla fija, con uno, dos y tres fallos: mismo error, misma salida a medias, mismo `flush`.
- **Rojo con 4:** fallan 7 de 87 tests. El estricto encuentra 200 salidas a medias distintas y 40 errores distintos. **Verde con 1:** los 87.
- **Miri:** los siete tests de `flujo`, en 126 s. Queda sin pasar por Miri `preparado_igual_que_sellar`, que no tiene `unsafe`.
- **V1 a V4, con uno, sobre `b43f74f8` y con el reloj** (`medidas-parte-2.md`): V1, de 0,56 a 0,98 veces la parte 1. V2, mediana de diez parejas: 1,02 al cifrar y 1,35 al abrir (de 1,18 a 1,57), así que no vuelve al director. V3, 70 042 bytes (la Cascada, 78 970), sin contar el puente. V4, 5 MiB. Sin medir en un móvil ni en arm64.
- **Condición 4 de R18-2:** los cuatro sitios que borran la salida no han cambiado.
- **Retirado:** la diferencia admitida 2, y con ella el límite de los dos fallos en el mismo lote.
- **La suite entera** no se ha repetido en este árbol: es la del carril de la bóveda sobre `b43f74f8`, que lleva `d92f0eaf`: `:app` 3 217 tests y jvm-check 3 081, 0 fallos (cuentas del coordinador). La repite la CI. El commit de este texto va detrás: solo cambia un comentario de `EfectosDeFlujoTest`, el banco `medidas.rs` y documentos.

La revisión de seguridad, la de móvil y la de Rust de arriba siguen valiendo con un registro; los números de línea son los de `bf36f4c6`.
