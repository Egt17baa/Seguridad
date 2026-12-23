# Repaso de la ronda de R23 (`6bac3599..d92f0eaf`)

**Veredicto: aprobada.** Sin Críticos, Altos ni Medios. Con un registro por llamada, el error y la salida a medias son los de la 2.1.2 con uno, dos y tres fallos. Subir la constante a 2 o a 4 rompe siete tests. Hay dos Bajos, los dos de texto: B-1 se arregla antes de la 2.12, y B-2 cuando se toquen esos archivos.

## Las cuatro preguntas

**1. ¿Igual que la 2.1.2? Sí, con mi propia comparación.**
- He compilado `FileCrypto.kt` y la `.so` de `d92f0eaf` y los he enfrentado al oráculo con un generador mío, distinto del de `unoDosYTresFallos`.
- **Cubre** los 6 algoritmos, con clave y con contraseña, y de 0 a 9 registros más 5 bytes, en los bordes y dentro.
- **Fallos:** entrada, salida, `flush`, bit cambiado, corte, bytes de más y registros cambiados o repetidos. Las excepciones son de seis clases, con `EOFException`, `CancellationException` y `OutOfMemoryError`.
- **Compara** el error, que sea la misma excepción y no una copia, la salida exacta, los `flush`, los cierres y cuántos bytes se leen de la entrada.

| Fallos a la vez | Rondas | Acaban en error | Diferencias |
|---|---|---|---|
| 1 | 3 500 | 3 157 | 0 |
| 2 | 3 500 | 3 484 | 0 |
| 3 | 3 500 | 3 499 | 0 |

- Los 10 549 arrays grandes que vi pasar por los flujos en el código de hoy acaban a cero.
- **Control:** con la constante en 4, el mismo generador encuentra 680 diferencias en 1 500 rondas, así que las ve.

**2. ¿Falla un test si se sube la constante? Sí.** Ejecuté `FlujoDiferencialTest`, `CaracterizacionTest` y `EfectosDeFlujoTest` con JUnit directo, sin Gradle:

| Constante | Resultado |
|---|---|
| 1 | 32 de 32 en verde |
| 2 | 7 fallos |
| 4 | Los mismos 7 fallos |

Los siete son `unoDosYTresFallos`, `unaCancelacionEsperaUnRegistroComoMucho`, `unRegistroDeMas`, `cortadoEnCadaRegistro`, `registrosCambiadosDeSitio`, `laEntradaFallaEnCadaBorde` y `CaracterizacionTest.sgenc`. No depende de un solo test.

**3. ¿Se puede usar mal el código de lotes? No he encontrado cómo.**
- `flujo.rs:180` rechaza más de 16 registros, un lote vacío o uno no entero que no sea el último, antes de leer y de reservar. Lo prueban `largos_que_no_valen` y el test del puente.
- Un lote que falla no entrega nada y deja el flujo terminado.
- **Constante 0:** falla siempre, con `IndexOutOfBoundsException`, sin bucle.
- **Constante 17:** un archivo de 17 registros o más da `ARGUMENTO_INVALIDO`, con solo la cabecera y el nombre escritos. Uno corto sale bien. No hay salida incorrecta en ningún caso.
- Los tests de Rust siguen usando lotes de dos y tres registros (`ida_y_vuelta_por_lotes`, `contador_agotado`), y el puente se prueba con 16.

**4. ¿Dicen los planes lo que hace el código? Sí, salvo B-1 y los restos de B-2.** La constante, la diferencia 2 retirada, V2 (R23-3) y la frase de la parte 7 (R23-2, `2026-12-08-clavero-3.0.md:439`) coinciden con los Rulings.

## Hallazgos

**B-1 (Bajo; antes de la 2.12). El plan de la 2.12 no encaja con `flujoLote`, y no pide el test de R23-1.** Los números de línea del plan son de `2026-12-22-clavero-3.0-parte-2.md`. No es un fallo del código de hoy.
- **La clase del flujo.** El plan (línea 636) dice que los datos de un contacto van con `flujoLote`. El puente pasa siempre `De::Sgenc` (`nucleo/src/jni/formatos.rs:240`), así que rechazaría un flujo de contacto.
- **El último registro de datos.** En un archivo para un contacto puede ser corto y no va marcado como último (`crypto/pk/FileMessage.kt:189`; plan, línea 638). `flujo.rs:180` rechaza un lote no entero que no sea el último, y el plan (línea 453) fija esa misma regla.
- **El test.** La §2 (línea 81 y siguientes) exige en la 2.12 uno, dos y tres fallos contra el oráculo. Los pasos de la 2.12 no lo nombran, y `unoDosYTresFallos` solo prueba `.sgenc`.
- **Arreglo:** en la 2.12, escribir que:
  - el puente dice la clase, con una entrada propia o con un parámetro;
  - en `De::Contacto` se admite un registro corto sin marca, que cierra los datos: detrás solo vale `contactoCerrar`;
  - el paso 1 lleva el equivalente de `unoDosYTresFallos`, con y sin firma.

**B-2 (Bajo). Frases que se han quedado viejas:**
- `EfectosDeFlujoTest.kt:19-20` dice que lo escrito antes de un fallo «es lo único que puede cambiar al ir por lotes». Ya no puede cambiar. El test pide un mínimo y sigue siendo válido; la salida exacta la exigen los otros dos.
- Plan de la parte 2, línea 13: «una por lote de registros». Es una por registro.
- Plan, línea 471 (paso 1 de la 2.5): falta `unoDosYTresFallos` en la lista de tests.
- Plan, §2: dice que `CaracterizacionTest` y `EfectosDeFlujoTest` «siguen verdes sin tocarlos». `CaracterizacionTest` se tocó por R23-1, para hacerlo más estricto. Basta añadir «salvo por R23-1».

**Info.** `medidas-parte-2.md` todavía describe cuatro registros («Pasa con 4 registros»). Es lo esperado hasta que se repitan V1 a V4; que no se cierre la ronda sin cambiarlo.

## No comprobado
- V1 a V4, la suite entera, Gradle, lint, clippy y la CI.
- `WorkflowHardeningTest`: leído, no ejecutado. El YAML y el test añaden el mismo `"--lib flujo"`, con su caso negativo.
- Miri sobre `3594baf5`. En la revisión anterior pasó con un cambio equivalente mío (`REGISTRO` de 1 024). Ahora solo he ejecutado `cargo test --lib flujo` (7 de 7) y `cargo fmt --check`, los dos bien.
- ART y arm64.
- El árbol tiene un cambio sin commit en `nucleo/benches/medidas.rs`, que no es mío y queda fuera de este repaso.

No he escrito en el árbol, y mi copia está borrada.

## Revisión experto-seguridad-cripto
- Ningún byte de un registro sin autenticar llega a la salida: `flujo.rs` escribe después de abrir todo el lote, que ahora es un registro.
- El *nonce*, el contador y la marca del último no cambian. Un corte, un cambio de orden o un registro de más se rechazan como en la 2.1.2.
- Los búferes de Java se borran también cuando algo falla (`FileCrypto.kt`, los dos `finally`; 0 arrays sucios de 10 549).
- Bajar a un registro no cambia el formato ni quita ninguna comprobación.

## Revisión Ingeniero Móvil Senior
- Una cancelación espera un registro como mucho, y lo fija `unaCancelacionEsperaUnRegistroComoMucho`.
- La excepción de quien llama sale ella misma, sin envolver. La única conversión es la de `EOFException` al abrir, como en la 2.1.2.
- Los dos búferes de cifrado bajan de cuatro registros a uno cada uno. V4 está por medir.
- El KDoc de la constante (`FileCrypto.kt:24-29`) dice por qué es 1, quién decide subirla y qué test falla.

## Revisión Doctor Rust PhD
- El único cambio en Rust es `REGISTRO` con `cfg!(miri)` (`flujo.rs:22`). No llega a la `.so`, porque `cfg!(miri)` es falso fuera de Miri, y ningún test del módulo depende de los 64 KiB.
- No hay `unsafe` nuevo.
- Las cuentas de `registros` aguantan los límites: `usize::MAX`, 17 registros y 16 registros más un byte dan error antes de reservar.
- Para la 2.12, la regla del registro corto conviene ligarla a `De`, y no aflojarla para `.sgenc` (B-1).

## Textos para el Abogado Digital (revisión final)
Ninguno. La ronda no cambia textos de la app ni de la documentación pública.

## Para `progress.md`
- Repaso de la ronda de R23 (`6bac3599..d92f0eaf`): **aprobada**, sin Críticos, Altos ni Medios. 10 500 rondas propias contra el oráculo con uno, dos y tres fallos: 0 diferencias en el error, la salida a medias, el `flush`, el cierre y lo leído. Con la constante en 2 o en 4 fallan los mismos siete tests; con 1, 32 de 32.
- B-1, para el plan antes de la 2.12: `flujoLote` solo admite `.sgenc` y rechaza el último registro corto de un archivo para un contacto. Faltan en la 2.12 la clase del flujo, esa regla y el test de uno, dos y tres fallos.
- B-2, frases viejas: `EfectosDeFlujoTest.kt:19-20` y el plan de la parte 2 (líneas 13 y 471, y «sin tocarlos» de la §2).
- Pendiente de la ronda: V1 a V4 con un registro, `medidas-parte-2.md` al día, la suite entera y Miri en la CI.
