# El director: el *spike* de la parte 2

22-12-2026. Solo lectura. He leído `spike-dc3.md`, los vectores, los nombres que usa el código del *spike* y `Message.kt` y `FileMessage.kt`. No he repetido ninguna medida.

Los criterios se fijaron antes de medir: `00b2d881` es de las 14:41 y el resultado, de las 14:51.

**El *spike* queda aceptado. Se levantan la 2.1 y, con ella, el carril C.**

## R17-1. S3: basta el sondeo, pero en un solo sitio

- **Una sola función lee la clave X-Wing de un destinatario.** Hace el rechazo de ML-KEM y el sondeo de X25519 con `was_contributory()`, y devuelve un tipo propio. `enviar` recibe ese tipo, nunca los 1 216 bytes.
- **La tarjeta (2.10) y `enviar` (2.11 y 2.12) pasan por ella.** Así la comprobación está en los dos sitios sin escribirse dos veces, y no se puede encapsular sin pasarla.
- **Tests obligatorios:**
  1. Las 14 claves (7 puntos, con el bit alto a 0 y a 1) en una `Card` hecha a mano, para el mensaje y para el archivo. Tienen que dar lo mismo que el oráculo: «No se ha podido cifrar…» (`Message.kt:77`, `:128-130`; `FileMessage.kt:67`, `:146-148`). El archivo no deja nada escrito.
  2. El control: sin el sondeo, ese test falla. El *spike* ya lo midió.
  3. Los casos de S3 de clave pública y de `enc` entran en el repositorio como vectores propios, junto a `ed25519-frontera.txt`. El código del *spike* se tira y sin ellos se pierde la medida. Los tests recalculan las dos columnas.
  4. Un test de fuente: solo `pk/hpke.rs` nombra el crate `hpke`.
- **Porqué.** El sondeo es el mismo que ya hace `Card.kt:133`, y coincide con Bouncy Castle en los 277 casos. No hace falta componer X-Wing.
- **Coste si es un error.** Ninguno frente a hoy: no rechaza nada que la 2.1.2 acepte.

## R17-2. `rand_core`, dependencia directa: sí

- Sin funciones opcionales y sin el aleatorio del sistema. Ya estaba entre los 17, así que no hay licencia nueva.
- Solo lo nombra `pk/hpke.rs`, para el generador que entrega `ikmE`. Da 64 bytes una vez. Otra petición es `INTERNO`: ni *panic* ni bytes repetidos.
- **Coste si es un error:** ninguno nuevo. El aleatorio sigue viniendo de Kotlin (R16-6).

## R17-3. Qué se levanta

- **La 2.1, ya.** Su `Cargo.toml` no choca con la 0b.3.
- **El carril C,** cuando estén la 2.1 y la 2.3. La 2.3 sigue esperando a la 0b.3 cerrada (R16-12).

## R17-4. S4b: conforme

- Los 209 rechazados de más son todos de A o R de orden pequeño o mixto, y ninguno se acepta de más.
- Las categorías `normal` y `fuera-de-la-curva` solo describen casos. No mueven el criterio.
- **Para la 2.8:**
  - Leer una clave Ed25519 exige «canónica y no `is_weak()`». Es lo que coincide con Bouncy Castle en las 868.
  - El test de frontera recalcula las dos columnas y no se fía del archivo.
  - Los 80 casos no canónicos solo prueban que nadie los acepta. Queda como límite con nombre.
- La frase del README con «puede dejar de darse por válida» es exacta. Una A mixta sigue valiendo en los dos cuando k anula la torsión.

## R17-5. El tamaño: conforme

Entre 262 y 337 KB por ABI, con tope de 600. La 2.14 lo mide otra vez con el código de verdad y con el mismo tope.

## R17-6. El borrador: los textos nombran la 05

- Se escribe «`draft-ietf-hpke-pq-05`, un borrador», nunca «el estándar».
- Retiro el riesgo de congelar la *suite* en la 04 (R16-11): no hace falta.
- La autoprueba lleva el A.5 de la 05, y los tests, los dos.
- Si antes de la etiqueta sale una 06, se comprueba con sus vectores en la parte 7.

## R17-7. La autoprueba (2.14) incluye Ed25519ph

El caso de Ed25519 firma y verifica también en *ph*. Nada de esto se ha ejecutado en arm64 ni en armv7, que usan otro código de curvas. La autoprueba es lo único que lo ejecutará en un móvil antes de la medida de la etiqueta. Coste: microsegundos.

## Revisión experto-seguridad-cripto

- Sin R17-1 se perdería sin aviso la mitad clásica del híbrido para una `Card` hecha a mano. ML-KEM seguiría protegiendo.
- `XWingRejectNonContrib` sigue siendo obligatorio al abrir: `XWing` aceptó los 14 `enc` malos.

## Revisión Ingeniero Móvil Senior

- Las `.so` compilan para las tres ABI, pero no se han ejecutado. Sigue siendo puerta de la etiqueta.

## Revisión Doctor Rust PhD

- El tipo propio de R17-1 hace que el compilador impida encapsular con una clave sin comprobar.
- `curve25519-dalek` no se ha mirado en busca de `unsafe`. Queda para la revisión de la 2.8.

## Textos para el Abogado Digital (revisión final)

- El README puede decir `draft-ietf-hpke-pq-05`, como borrador.
- La frase de las firmas fabricadas es exacta con lo medido.

## Para `progress.md`

- Ruling (director, 22-12-2026, R17-1 a R17-7): **el *spike* de DC-3, aceptado.** Pasan S0, S1, S2, S4a, S4b, S4c y S5.
- S3 se cierra con el sondeo de X25519 (`was_contributory()`) en una sola función que lee la clave de un destinatario y devuelve un tipo propio. La usan la tarjeta (2.10) y `enviar` (2.11 y 2.12). Tests obligatorios: las 14 claves con una `Card` hecha a mano, en mensaje y en archivo, iguales al oráculo; su control; los casos de S3 como vectores en el repositorio; y un test de fuente.
- `rand_core`, dependencia directa en la 2.1, sin el aleatorio del sistema y solo en `pk/hpke.rs`.
- Se levanta la 2.1. El carril C empieza con la 2.1 y la 2.3 hechas; la 2.3 espera a la 0b.3 cerrada.
- S4b, conforme: 209 rechazados de más, todos con A o R de orden pequeño o mixto. Para la 2.8: clave «canónica y no `is_weak()`».
- Tamaño, conforme: entre 262 y 337 KB por ABI. Se mide otra vez en la 2.14.
- Los textos nombran `draft-ietf-hpke-pq-05` como borrador. Se retira el riesgo de congelar la 04 (R16-11).
- La autoprueba de la 2.14 lleva también Ed25519ph.
