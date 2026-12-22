# Abogado Digital: la puerta de la 2.1

**Visto bueno a `fd7fb2bb`, sin cambios obligatorios.** Queda una recomendación de texto (R-1) y los literales finales para la 2.12 y las notas. La frase propuesta sobre las tarjetas necesita una corrección (punto 4).

## 1. O-1 a O-4 y R-1: aplicados

| | Comprobado |
|---|---|
| **O-1** | Los 69 crates de `NOTICE` son los que da `licencias-crates.sh` en mi resolución anterior; los 17 nuevos son los de O-1. `README.md:227` ya no da `num-traits` ni `rand_core` como «solo de los tests» |
| **O-2** | Los cuatro BSD llevan la cabecera y su `LICENSE` idéntico al del crate. El de `curve25519-dalek` añade la frase de O-2 y el aviso entero de The Go Authors |
| **O-3** | `unicode-3.0-normalization.txt`: idéntico a `LICENSE-UNICODE`, con su cabecera y «1991-2023» |
| **O-4** | `NOTICE` y `notice.txt` son iguales. El párrafo nuevo, los doce crates, la nota y las cinco entradas de `LicensesScreen.kt` son mis literales |
| **R-1** | `CrateLicensesTest` exige «The Go Authors» y compara cada texto con el crate publicado, más de lo que pedí |

- Comprobé los archivos y leí los tests, pero no los ejecuté.
- Completé el barrido de `num-traits` y `rand_core`, que en el dictamen anterior quedó a medias: ningún aviso ajeno. Ninguno de los otros crates nuevos trae un `ACKNOWLEDGEMENTS`.

## 2. Lo que el autor hizo por su cuenta: confirmado

- **`autocfg`, con los *build scripts*:** correcto. Lo usa `num-traits`, que ahora va en la `.so` (`cargo tree`).
- **Las dos macros:** correcto; solo se usan al compilar.
- **«subtle 2.6.1» sin comillas de código:** correcto. Las comillas solo marcaban el hueco.

**R-1 (recomendado).** `README.md:223` solo nombra los crates de la parte 1. Después de «se usan con la Apache-2.0.», añadir:

> Desde la parte 2 entran además los de la clave pública y la normalización de texto: `subtle`, `curve25519-dalek`, `ed25519-dalek` y `x25519-dalek`, con la BSD-3-Clause; `unicode-normalization`, con la Apache-2.0 y, para sus tablas, la Unicode-3.0; y los demás, con la Apache-2.0.

Puede ir en la 2.12.

## 3. `constants.rs:96`: no exige atribución

Mi barrido sí sacó esa línea, pero no la nombré en el dictamen: la omisión es mía.

- La tabla son los siete puntos de orden pequeño de X25519: valores que fija la propia curva, sin elección creativa. Los hechos y los resultados matemáticos no son obra protegida (art. 10 TRLPI y art. 1.2 de la Directiva 2009/24/CE, citados de memoria).
- El «adapted» describe de dónde salen los números. La codificación en Rust ya va cubierta por el aviso BSD del crate.
- La página de origen, leída hoy, publica los valores en su texto. La frase «public domain» que contiene habla de la biblioteca, no de la tabla: no me apoyo en ella.

Se queda en `avisos-revisados.txt` sin atribución. Conviene añadir a su comentario:

> curve25519-dalek src/constants.rs («Table adapted from cr.yp.to/ecdh.html»): the seven low order points of X25519, mathematical values; no attribution.

## 4. Los literales de la 2.12 y de las notas

**La frase propuesta no vale tal cual.** Dice que se arregla «pidiendo de nuevo la tarjeta». Si la otra persona sigue en la 2.1.x con el mismo Android, su app volverá a dar el mismo nombre y la tarjeta fallará igual. Lo mismo pasa al firmar otra vez el texto. Hay que hacerlo **con la 3.0**.

Además, la tarjeta de un contacto ya guardado puede fallar por los dos motivos, también por la firma fabricada.

**O-1. `README.md:111`, en la 2.12.** Desde «Usan solo primitivas estándar…» hasta el final del párrafo pasa a ser:

> Usan Ed25519 (RFC 8032), HPKE (RFC 9180), HKDF-SHA256 y ChaCha20-Poly1305 y, como intercambio de claves, X-Wing, publicado como borrador (`draft-ietf-hpke-pq-05`) y todavía no como estándar. Hasta la 2.1.x las hacía Bouncy Castle; desde la 3.0, los crates de RustCrypto, dalek y `hpke` del núcleo en Rust. Los formatos no cambian. Dos casos raros se comprueban de otra manera. Una firma o una tarjeta fabricada a propósito con puntos especiales de la curva, que Clavero nunca crea, puede dejar de darse por válida. Y un texto firmado, o el nombre de una tarjeta, con caracteres más nuevos que el Unicode del móvil que lo creó con la 2.1.x puede no comprobarse bien: la firma sale como no válida o la tarjeta no se puede leer, también la de un contacto ya guardado. En ese segundo caso se arregla con la 3.0 en el móvil de quien lo creó: firmando otra vez el texto o dando de nuevo la tarjeta.

**O-2. Las notas de la 3.0** (parte 7):

> **Firmas y contactos.** Los formatos no cambian: lo que firmaste o cifraste con versiones anteriores se sigue leyendo, salvo en dos casos raros.
> - Un texto firmado, o el nombre de una tarjeta, con caracteres muy nuevos que el móvil de quien lo creó aún no conocía puede salir como no válido, también en un contacto ya guardado. Se arregla cuando esa persona, con la 3.0, firma otra vez el texto o te da de nuevo su tarjeta.
> - Una firma o una tarjeta fabricada a propósito de una forma que Clavero nunca usa puede dejar de darse por válida.
>
> El cifrado entre contactos sigue usando X-Wing, publicado como borrador (`draft-ietf-hpke-pq-05`) y todavía no como estándar.

Son obligatorios por la regla de veracidad: el README promete que los formatos «se leerán siempre». Condiciones:
- Si antes de la etiqueta sale la 06, los dos textos nombran la versión que se haya comprobado (R17-6).
- Si `nfcComoLaJvm` encuentra una escritura de uso corriente (R16-10), «caso raro» deja de ser cierto y el texto vuelve a mí.

**La app no necesita texto nuevo:** `ContactDetailScreen.kt:115` ya dice «La tarjeta guardada de este contacto ya no se puede leer. Puedes borrarlo y volver a añadirlo.», y es cierto en los dos casos. Lo único que no dice es que la tarjeta nueva tiene que salir de la 3.0; eso queda en el README y en las notas.

Solo lectura: no he cambiado nada ni he hecho commits.
