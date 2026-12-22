# El *spike* de DC-3: la clave pública en Rust contra Bouncy Castle (tarea 2.0)

22-12-2026. Encargo: plan de la parte 2, «Tarea 2.0», con R16-1, R16-2, R16-3, R16-10 y R16-11 del director (`director-parte-2-plan.md`) y R-3 del Abogado (`abogado-parte-2-inicio.md`).

## 1. Criterios, fijados antes de medir

Este apartado entra en su propio commit, antes de escribir el código del *spike*, y no se cambia después. Bouncy Castle es siempre `bcprov-jdk18on` 1.87, el de la 2.1.2.

| # | Pasa si | Si no pasa |
|---|---|---|
| **S0** versiones | Con `ml-kem` `=0.3.7`, `hpke` 0.15.3, `x-wing` 0.1.1, `ed25519-dalek` 3.0.0, `x25519-dalek` 3.0.0, `curve25519-dalek` 5.1.0 y `unicode-normalization` 0.1.26 `cargo` resuelve, y ninguna de las versiones de la `.so` tiene hoy un aviso en OSV ni en RUSTSEC | Para y vuelve al director |
| **S1** X-Wing | El vector A.5 y 1 000 semillas al azar: misma clave pública (1 216 bytes), mismo `enc` (1 120) con el mismo `ikmE` y mismo secreto compartido, encapsulando uno y abriendo el otro, en las dos direcciones | Vuelve al director (el plan prevé componer X-Wing por DC-3; no lo hace el *spike*) |
| **S2** HPKE | Con esas 1 000: mismo cifrado con AAD de 0, 5 y 1 125 bytes, misma exportación de 32 bytes, y cada uno abre lo del otro | Igual |
| **S3** entradas malas | El mismo sí o no que Bouncy Castle **en la operación entera** (cifrar para esa clave; abrir ese `enc`): los 7 puntos de orden pequeño de X25519, en `enc` y en la clave pública, con el bit alto a 0 y a 1; coordenadas X25519 no canónicas que no son de orden pequeño; `enc` y clave de un byte menos y uno más; 100 claves ML-KEM con un coeficiente fuera de rango, y los límites 3 328, 3 329 y 4 095; `enc`, cifrado y AAD con un bit cambiado. Donde los dos aceptan, el mismo resultado byte a byte | Se dice qué comprobación falta; decide el director |
| **S4a** firmas del oráculo | 10 000 firmas puras y 10 000 *ph* de Bouncy Castle, de semillas y mensajes al azar: Rust firma lo mismo byte a byte y `verify_strict` (y su equivalente de *ph*) las acepta **todas** | **Una sola rechazada: para** |
| **S4b** frontera | En los casos frontera, puros y *ph*, `verify_strict` más clave canónica **nunca** acepta algo que Bouncy Castle rechace. Toda línea que Bouncy Castle acepta y Rust rechaza tiene A o R de orden pequeño o mixto, calculado sobre los puntos y no sacado del nombre del caso | Un caso de más, u otra categoría: para |
| **S4c** API de *ph* | `ed25519-dalek` 3.0.0 trae la verificación estricta de Ed25519ph con contexto | Para |
| **S5** compila | Las tres ABI de Android con el NDK fijado, sobre una copia de `nucleo/` que usa de verdad los crates; `cargo deny --locked check` en verde; la `.so` crece como mucho 600 KB (614 400 bytes) por ABI | Con más de 600 KB decide el director; si una ABI no compila, para |

**Se apunta, sin sí o no** (R16-11, R-3): qué versión de `draft-ietf-hpke-pq` da los bytes de la 2.1.2 y si la 05 los cambia.

**Fuera:** S6, la velocidad (R16-1).

---

## 2. Resultado

**S0, S1, S2, S4a, S4b, S4c y S5 pasan. S3 no pasa entero:** el crate cifra para una clave cuya parte X25519 es de orden pequeño, y Bouncy Castle se niega. No se ha arreglado nada: decide el director (§3).

| # | Resultado | Cifras |
|---|---|---|
| **S0** | **Pasa** | Resuelve a la primera con `ml-kem` 0.3.7 (`cargo` avisa de la 0.3.8). OSV: ningún aviso en los 104 crates del `Cargo.lock` de la copia de `nucleo/`. `cargo deny` (RUSTSEC): `advisories ok`. El control da lo que debe: `curve25519-dalek` 5.0.0 sale con RUSTSEC-2026-0620 |
| **S1** | **Pasa** | A.5 y 1 000 semillas de Bouncy Castle: clave, `enc` y secreto, 1 000 de 1 000. Otras 1 000 semillas de Rust, que Bouncy Castle abre y rehace byte a byte: 0 mal |
| **S2** | **Pasa** | 3 000 cifrados iguales (1 000 por cada AAD: 0, 5 y 1 125 bytes), 1 000 exportaciones iguales en cada extremo y 3 000 aperturas; en la otra dirección, 0 mal en las otras 1 000 |
| **S3** | **No pasa** | 622 de 636 entradas iguales. Las 14 distintas son la clave pública con X25519 de orden pequeño (7 puntos, con el bit alto a 0 y a 1) |
| **S4a** | **Pasa** | 10 000 puras y 10 000 *ph*: misma clave y misma firma byte a byte, y las 20 000 aceptadas por la verificación estricta |
| **S4b** | **Pasa** | 868 casos: 0 aceptados de más. 209 rechazados de más, todos con A o R de orden pequeño o mixto |
| **S4c** | **Pasa** | `VerifyingKey::verify_prehashed_strict(digest, Some(contexto), &firma)`, `ed25519-dalek-3.0.0/src/verifying.rs:432`; usada en los casos *ph* de S4a y S4b |
| **S5** | **Pasa** | Compilan las tres ABI; `cargo deny --locked check`: `advisories ok, bans ok, licenses ok, sources ok`. Crecimiento, abajo |

| ABI | Sin los crates | Con los crates | Crece (tope 614 400) |
|---|---|---|---|
| arm64-v8a | 695 672 | 999 544 | 303 872 |
| armeabi-v7a | 509 312 | 771 488 | 262 176 |
| x86_64 | 880 760 | 1 217 296 | 336 536 |

La copia llama de verdad a todo: clave pública, sellar, abrir, exportar, firmar y verificar (puro y *ph*), NFC y el sondeo de X25519. La cifra es la de la API; el código propio del carril C sumará algo.

## 3. S3 en detalle: lo que decide el director

| Entrada | Casos | Bouncy Castle | Rust |
|---|---|---|---|
| `enc` con X25519 de orden pequeño | 14 | No (`IllegalStateException`) | `XWingRejectNonContrib`: no. **`XWing`: sí, en los 14** |
| `enc` con X25519 no canónico que no es de orden pequeño (p+2 a p+18, con y sin bit alto) o la normal | 36 | Sí | Sí, misma exportación |
| `enc` de 0, 1 119 y 1 121 bytes | 3 | No | No |
| `enc` con un bit cambiado | 200 | Sí, con otro secreto | Sí, **el mismo** otro secreto (rechazo implícito de ML-KEM) |
| Abrir con un bit cambiado en `enc`, cifrado o AAD; cifrado truncado o de más | 105 | No | No |
| Abrir el bueno (control) | 1 | Sí | Sí, mismo texto |
| **Clave pública con X25519 de orden pequeño** | **14** | **No (`IllegalStateException` al encapsular)** | **Sí: cifra** |
| Clave pública con X25519 no canónico, o la normal | 36 | Sí | Sí, mismos bytes |
| Clave de 0, 1 215 y 1 217 bytes | 3 | No | No |
| 100 claves ML-KEM con un coeficiente de 3 329 a 4 095 | 100 | No | No |
| Límites en 6 posiciones: 3 327 y 3 328 / 3 329 y 4 095 | 24 | Sí / no | Sí, mismos bytes / no |
| Clave con un bit cambiado en ρ o en X25519 | 100 | Sí | Sí, mismos bytes |

**Qué falta.** `XWingRejectNonContrib` solo mira el resultado **al abrir**. Al encapsular usa el mismo código que `XWing` (`x-wing-0.1.1/src/lib.rs`, `encapsulate_deterministic`), que no llama a `was_contributory`.

**Qué pasa hoy en Clavero.** Hay dos barreras: `parseCard` rechaza esa tarjeta con su sondeo (`crypto/pk/Card.kt:133`) y, si una `Card` se construyera a mano, Bouncy Castle falla al cifrar (`Message.kt`, `FileMessage.kt:148`). Con el crate solo quedaría la primera. No rompe la confidencialidad por sí solo, porque queda ML-KEM, pero se perdería la mitad clásica del híbrido sin decirlo.

**Medido, sin adoptarlo.** Con el mismo sondeo de `parseCard` delante del crate (`StaticSecret` cualquiera y `was_contributory()`), los 277 casos de clave pública coinciden. El sondeo por sí solo también da lo mismo que `X25519.calculateAgreement` en los 274 de tamaño correcto.

**Propuesta para el director.** Que `enviar` (2.11, y por tanto también la 2.12) haga ese sondeo antes de encapsular y devuelva el error de hoy, además del de la tarjeta (2.10), con los 7 puntos en su test. El plan ya admite «la comprobación que falte se añade antes de llamar al crate», pero la 2.11 solo nombra el `enc` de orden pequeño y no la clave. No hace falta el plan B de X-Wing.

## 4. Ed25519: los 868 casos

`app/src/test/resources/vectors/ed25519-frontera.txt`: 596 puros y 272 *ph* con el contexto `seguridad-file-sig-v1`. La categoría se calcula sobre los puntos (`is_small_order`, `is_torsion_free`) y los bytes.

| Categoría | bc | rust | Casos |
|---|---|---|---|
| `normal` | sí | sí | 4 |
| `normal` (otro mensaje, la firma del otro modo, S = 0 y S = L−1) | no | no | 8 |
| `a-mixto` | sí | sí / **no** | 10 / **10** |
| `r-mixto` | sí | **no** | **10** |
| `a-mixto+r-mixto` | sí | sí / **no** | 41 / **58** |
| `r-orden-pequeno` | sí | **no** | **12** |
| `a-mixto+r-orden-pequeno` | sí | **no** | **119** |
| `a-orden-pequeno`, con cualquier R | no | no | 358 |
| `r-orden-pequeno+no-canonico` | no | no | 48 |
| `no-canonico` | no | no | 80 |
| `s-fuera-de-rango` | no | no | 42 |
| `fuera-de-la-curva` | no | no | 68 |

- **El `verify` corriente no vale:** acepta 138 de los 868 que Bouncy Castle rechaza.
- **La comprobación de clave canónica no cambió ningún resultado:** `verify_strict` a secas da lo mismo en los 868. Aun así hace falta al **leer** una clave: `VerifyingKey::from_bytes` acepta claves que Bouncy Castle no decodifica. «Canónica y no `is_weak()`» coincide con Bouncy Castle en las 868 claves; «canónica» sola, en 606 (Bouncy Castle ya rechaza al decodificar las de orden pequeño).
- **El aviso para la 2.8:** una clave A con componente de torsión sigue valiendo en los dos cuando k la anula. Los dos la aceptan igual: no es una diferencia con la 2.1.2.
- **Categorías añadidas** a las seis del plan: `normal` y `fuera-de-la-curva`, porque hay casos que no son de ninguna.
- **Límite:** no se puede fabricar una firma que cumpla la ecuación con una A o una R no canónica que *no* sea de orden pequeño (haría falta su logaritmo). Esos 80 casos llevan una firma que no vale y solo miran que ninguno la acepte.

## 5. El borrador de HPKE (R16-11, R-3)

Leídos hoy en `www.ietf.org/archive/id/`: `draft-ietf-hpke-pq-03`, `-04` y `-05`. La 06 no existe (404).

- **La 04 y la 05 dan los bytes de la 2.1.2.** El A.5 completo de cada una (clave, `enc`, secreto, 10 cifrados y 5 exportaciones) sale igual en Bouncy Castle 1.87 y en los crates.
- **La 05 no cambia nada para esta *suite*.** El vector A.5 sí es otro (otras semillas), pero la construcción es la misma. Comparado palabra a palabra, el cuerpo de las dos (de la introducción a las referencias) solo cambia en las referencias: TurboSHAKE ya es la RFC 9861, y suben las versiones de los borradores que cita.
- **No hace falta congelar la *suite* 1 en la 04.** Los textos pueden nombrar la 05.
- La 03 no sirve de prueba: no trae esta *suite* (su híbrido con HKDF-SHA256 va con AES-128-GCM) y su `enc` impreso mide 32 bytes.
- `hpke` 0.15.3 dice en su código que sigue la 03 (`src/kem/xwing.rs`); sus bytes son los de la 04 y la 05.
- El comentario de `Identity.kt` sobre `deriveKeyPair` habla de la 1.86. En la 1.87, `deriveKeyPair` ya da lo que dice el borrador. Clavero no lo usa y no cambia nada.

## 6. Los crates

- **17 nuevos en la `.so`, los mismos en las tres ABI,** como dice el Abogado: `curve25519-dalek` 5.1.0, `ed25519` 3.0.0, `ed25519-dalek` 3.0.0, `hpke` 0.15.3, `kem` 0.3.0, `ml-kem` 0.3.7, `module-lattice` 0.2.7, `num-traits` 0.2.19, `rand_core` 0.10.1, `shake` 0.1.0, `signature` 3.0.0, `subtle` 2.6.1, `tinyvec` 1.13.3, `turboshake` 0.7.1, `unicode-normalization` 0.1.26, `x-wing` 0.1.1 y `x25519-dalek` 3.0.0.
- `getrandom` no está en el grafo de ninguna ABI.
- `Cargo.lock` solo añade: ningún crate de hoy cambia de versión.
- La copia declara `rand_core` directamente, para el `CryptoRng` que da `ikmE`. **La lista de la 2.1 no lo tiene** y la 2.11 lo necesita (o usar el que reexporte otro crate): a mirar en la 2.1.
- `ml-kem` se fija declarándolo con `=0.3.7`, aunque lo traiga `hpke`.

## 7. Qué se ha ejecutado

x86_64, Rust 1.100.1, OpenJDK 21, NDK 30.0.16248370, `cargo-ndk` 4.1.2, `cargo-deny` 0.22.3. Sin Gradle. El jar es el de la caché de Gradle, con el SHA-256 de `gradle/verification-metadata.xml` (`12d2d3dd…65b9aa`).

- **El oráculo:** un programa de Java con las mismas llamadas que `crypto/pk` (`HPKE.setupBaseS` y `setupBaseR`, `Ed25519Signer`, `Ed25519phSigner`, `X25519.calculateAgreement`), más `XWingKEMExtractor` para el secreto.
- **Los datos salen de SHA-256(etiqueta ‖ contador de 8 bytes)**, con las etiquetas `clavero-spike-s1`, `-s1-rust`, `-s3`, `-s4a` y `-s4b`. No hay ninguna clave real.
- **Las órdenes:** `javac` y `java` por cada paso; `cargo build --release` y el programa de Rust; `cargo ndk --platform 26 -t arm64-v8a -t armeabi-v7a -t x86_64 build --release --locked` con las opciones de `build-apk.yml`, sobre dos copias de `nucleo/` (con y sin los crates); `cargo deny --locked check`; `cargo tree` por ABI; la API de OSV y la de crates.io; `scripts/check-cabeceras.sh`, en verde.
- `comprobar-so.sh` (arm64) da OK en la copia sin cambios. En la otra falla por la función que exporta el *spike* a propósito; no se ha llegado a pasar sin ella.

**No comprobado:**
- Nada en Android ni en ARM: las `.so` compilan, pero no se han ejecutado. El código de curvas de 32 bits (armv7) y el de NEON no se han probado contra el oráculo; aquí corre el de x86_64.
- La velocidad (fuera por R16-1).
- El NFC del crate contra el de la JVM (es de la 2.9): aquí solo se compila.
- Los mensajes y las tarjetas guardados en `seguridad-pk.json`: los vio el ensayo del plan y no se han repetido.
- El borrado de memoria de los crates: solo leído que `hpke` activa `zeroize` en `x-wing`, `ml-kem` y `x25519-dalek`.
- Que `verify_strict` nunca acepte de más está medido en 868 casos y leído en el código, no demostrado.

## Revisión experto-seguridad-cripto

- **Media, para la 2.11 y la 2.12:** falta el rechazo de una clave X25519 de orden pequeño al cifrar (§3). Hoy lo hace Bouncy Castle por debajo, y `crypto/pk/Card.kt:133` antes.
- `XWingRejectNonContrib` es obligatorio al abrir: `XWing` aceptó los 14 `enc` malos.
- `verify_strict` recalcula R y compara sus bytes (`ed25519-dalek-3.0.0/src/verifying.rs:367`), así que una R no canónica no pasa. S fuera de rango se rechaza antes.
- El rechazo implícito de ML-KEM es idéntico, así que un `enc` alterado falla en la etiqueta del AEAD y no antes, igual que hoy.
- Los vectores del borrador y los diferenciales son pruebas propias, no una auditoría (R-5 del Abogado).

## Revisión Ingeniero Móvil Senior

- Sin código de Android en esta tarea. La `.so` crece entre 262 y 337 KB por ABI, dentro del tope.
- La API mínima (26) y las páginas de 16 KB no dan problemas al compilar.
- Queda para la 2.14 y la puerta de la etiqueta: ejecutar los vectores en arm64 y armv7 reales. La autoprueba debería llevar uno de X-Wing y uno de Ed25519ph, porque armv7 usa otro código de curvas.

## Revisión Doctor Rust PhD

- Ningún `unsafe` en el código de `ml-kem` 0.3.7, `x-wing`, `hpke`, `ed25519-dalek` ni `module-lattice`, buscado con `grep` en `src/`. `curve25519-dalek` no se ha mirado.
- `setup_sender_with_rng` leyó exactamente 64 bytes en las 1 000 semillas: el generador del *spike* lo comprueba. En producción, pedir otra cantidad tiene que dar `INTERNO`, como dice la 2.11, y no un *panic*.
- `verify_prehashed_strict` solo mira el largo del contexto con `debug_assert!` (`verifying.rs:432`). Clavero usa contextos fijos y cortos; que sigan siendo constantes.
- El *spike* no ha pasado por `clippy` ni por Miri: se tira y no tiene `unsafe` propio, salvo la función que mide el tamaño.

## Textos para el Abogado Digital (revisión final)

- La frase del README de O-5 puede decir `draft-ietf-hpke-pq-05`: los bytes son los mismos (§5).
- «Una firma o una tarjeta fabricada a propósito con puntos especiales de la curva […] puede dejar de darse por válida» es exacta con lo medido.

## Para el director

1. **S3:** ¿se añade el sondeo de la clave en `enviar`, como propone la §3?
2. **`rand_core`** como dependencia directa en la 2.1 (§6).
3. El carril C y la 2.1 siguen parados hasta su Ruling.

## 8. El Ruling y los vectores de S3 (22-12-2026)

**El director acepta el *spike*** (`director-2.0-spike.md`, R17-1 a R17-7) y responde a las tres preguntas de arriba:

1. **S3 se cierra con el sondeo,** en una sola función que lee la clave de un destinatario y devuelve un tipo propio (R17-1). La usan la tarjeta y `enviar`.
2. **`rand_core`, dependencia directa: sí** (R17-2), sin el aleatorio del sistema y solo en `pk/hpke.rs`.
3. **Se levanta la 2.1.** El carril C empieza con la 2.1 y la 2.3 hechas (R17-3).

La tabla de la §2 no cambia: S3 no pasaba con el crate solo, y los criterios no se mueven.

**Los casos de S3 quedan en `app/src/test/resources/vectors/xwing-entradas-malas.txt`:** los 636 (277 de clave pública, 253 de `enc` y 106 de abrir), con lo que hace Bouncy Castle y lo que hace Rust con el sondeo delante. Cada línea dice qué cambia sobre una base común; la cabecera explica cómo se rehacen.

**Comprobado antes de borrar el código,** leyendo los dos archivos guardados y recalculando las dos columnas con Bouncy Castle 1.87 y con los crates:

| Archivo | Columnas recalculadas | Cifras |
|---|---|---|
| `xwing-entradas-malas.txt` | Iguales a las guardadas | Con el sondeo coinciden 636 de 636; con el crate solo, 622. Las 14 distintas son las claves de orden pequeño |
| `ed25519-frontera.txt` | Iguales a las guardadas | 868 casos (596 y 272): 0 aceptados de más y 209 rechazados de más, ninguno en otra categoría. `verify` corriente acepta 138 de más |

Las semillas de S1, S2 y S4a no se guardan: los diferenciales de la 2.8 y la 2.11 repiten esa comparación con sus propias cantidades. El código del *spike* se ha borrado.
