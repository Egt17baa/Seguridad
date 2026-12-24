# El director: R50 a R54, dudas del plan de la parte 3

Para guardar como `docs/superpowers/handoff/sdd-3.0/director-parte-3-r50.md`. 24-12-2026. Líneas del plan en `1b940c7a`. Solo lectura: no he tocado el repositorio ni lanzado Gradle, cargo o CI. Para R50 y R53 he ejecutado, fuera del repositorio, programas de Java contra los `.jar` de kotlinx y `java.net.IDN`.

| | Decisión |
|---|---|
| **R50** | Los números enteros se leen como hoy, vuelta de 64 bits incluida, sin distinguir por campo |
| **R51** | El borrador guarda los bytes sellados, los entrega una sola vez y los suelta |
| **R52** | Los dos archivos se quedan, con condiciones. `TotpImport.kt` hoy lee todos los 2FA: hace falta una entrada más. `WifiQr.kt` sale de la lista |
| **R53** | En Rust, solo descodificar Punycode, en un sentido. Sin IDNA, sin crate y sin Kotlin |
| **R54** | Las cinco consecuencias valen; tres llevan un cambio |

---

## R50. Los números enteros: imitar

**Me corrijo.** Mi regla de C-17 («nunca da la vuelta») era falsa para el paso de 64 bits. Solo vale para el de 64 a 32.

**Qué hace hoy la 2.1.2.** El lector es el mismo en el archivo exterior y dentro de la bóveda: `consumeNumericLiteral`, y después, si el campo es `Int`, mira que quepa.

| Número | `Int` | `Long` |
|---|---|---|
| Fuera de 32 bits, dentro de 64 (`2147483648`, `4294967300`) | Rechaza | Acepta |
| De 2^63 a 2^64 − 1 | Rechaza | Rechaza |
| 2^64 + 4, 2^65 + 4, `184467440737095516164` | **4** | **4** |
| 2^64 + 2^31 | Rechaza | 2147483648 |
| `99999999999999999999` | Rechaza | Rechaza |

- La 2.1.2 lleva kotlinx 1.11.0 y el oráculo corre con la 1.13.0. En los números, su código es idéntico y dan lo mismo.
- **El núcleo de la parte 2 no lee ese JSON** (`sobre.rs:7`). Recibe números ya leídos, y un `Int` que no cabe da `ARGUMENTO_INVALIDO` (`jni/boveda.rs:51`). Con 2^64 + 4 le llega un 4.

**La línea 588 también es falsa.** Con exponente se calcula en coma flotante: `300000e-5` se rechaza aunque es 3, `9007199254740993e0` da …992, `4e` vale 4 y `1e-400` vale 0.

**Porqué.**
- El test no se toca, y una excepción obligaría a filtrar el diferencial.
- No abre nada. En la cabecera cuenta el valor, que va autenticado: ya se acepta `04`. Dentro solo escribe quien tiene la clave.
- Mientras Kotlin y Rust lean la misma cabecera, dos reglas serían dos lecturas del mismo archivo.

**Coste si me equivoco:** se abre un archivo que ninguna versión escribe.

**Literal. Sustituye las líneas 588 a 590 y la nota de la 599:**

> - **números enteros,** todos igual (`Int` y `Long`, con comillas o sin ellas, en el archivo y en los datos). Es el algoritmo de kotlinx, paso a paso:
>   1. Por cada cifra, `v = v·10 − cifra` en `i64`, con `wrapping_mul` y `wrapping_sub`. Si `v > 0` tras una cifra, se rechaza. No vale leerlo en `i128` y truncar: aceptaría `99999999999999999999`.
>   2. `-` solo al principio y con algo detrás. Fuera del exponente, `+` y `.` se rechazan.
>   3. Tras la primera `e` o `E`, que no puede ir la primera: por cada cifra, `e = e·10 + cifra`, también con vuelta; cada `+` o `-` fija el signo, vaya donde vaya; puede no haber cifras.
>   4. Con exponente, `n` es `e` con su signo (`saturating_neg`). Si `v` es 0: vale 0 con `n ≤ 308` y se rechaza por encima. Si no: con `n > 18` se rechaza; con `n ≤ −324` vale 0; con `n` de −323 a −19 se rechaza; con los demás, `d = v as f64 * 10^n`, se rechaza si `d < −2^63` o si no es entero, y `v = d as i64`. `10^n` sale de una tabla de literales (`1e-18` a `1e18`), nunca de `powi`, `powf` ni una división.
>   5. Sin `-` delante, `i64::MIN` se rechaza y el valor es `−v`.
>   6. Un `Int` pasa después por `i32::try_from`; nunca `as i32`.
>
>   Con `overflow-checks`, una operación sin `wrapping_` sería un *panic*.

He contrastado esa regla con el lector de kotlinx 1.13.0: 3 000 029 números, 0 distintos.

**Línea 595, otra diferencia que he visto al probar.** «Profundidad máxima 16» no es lo de hoy: un campo desconocido se salta a cualquier profundidad (probado con 100 000 niveles en las dos versiones). Queda:

> - sin recursión y sin tope de profundidad: el de 16 es de la forma de una copia (3.9). Lo que se salta lleva una pila de un byte por nivel, con `reservar`; cadenas y listas también crecen con `reservar`. Es la razón…

**Línea 632, añadir al paso 1:**

> `losEnterosComoElOraculo`, sin tocar `CaracterizacionTest`: en cada `Int` y cada `Long`, del archivo y de los datos: 2^31, 2^32 + n, 2^63, 2^64 − 1, 2^64 + n, 2^64 + 2^31, 2^65 + n, `99999999999999999999`, sus negativos, con comillas, `300000e-5`, `9007199254740993e0`, `4e`, `1e-400`, `0e309` y `4e18446744073709551616`. Más `unCampoDesconocidoMuyHondo` (100 000 niveles).

La §2.2 no cambia.

---

## R51. Los bytes del borrador

**Decisión:** un campo, y se entregan una vez. Volver a sellar, nunca.

**Porqué.** `sesionCambiar` ya devuelve los bytes en su propia llamada. Solo los guardan un momento las cuatro `sesionNueva*` y el adjunto. Al entregarlos, el pico es el de cualquier guardado: el `Vec` y el array de Java a la vez mientras se copian. Después Rust no tiene nada, tampoco mientras Kotlin escribe.

**Coste si me equivoco:** bajo, es una función interna.

**Literal:**

- **Línea 153:** `struct Borrador { numero: i64, estado: Estado, huella: [u8; 32], sellado: Option<Vec<u8>>, termina: bool }`
- **Línea 161, en lugar de la nota:**

> **Los bytes sellados se entregan una sola vez.** `preparar` sella y los deja en el borrador; `entregar` los saca. `sesionCambiar`, `sesionCambiarMaestra` y `reemplazarDatosTemporal` hacen las dos cosas en la misma llamada. Tras una `sesionNueva*` o `adjuntoNuevoSellar`, los da `sesionBorrador`. Pedirlos otra vez, o confirmar un borrador sin entregar, es `ARGUMENTO_INVALIDO`. No son secretos.

- **Tabla de la §3.2, fila nueva:** `| Bloqueo entre preparar y sesionBorrador | BLOQUEADA. No se ha escrito nada |`
- **Línea 688:**

```rust
pub(crate) fn preparar(&mut self, c: Cambio, ahora: i64) -> Result<Option<i64>, Codigo>;   // sella; None si no hay nada que cambiar
pub(crate) fn entregar(&mut self, borrador: i64) -> Result<Vec<u8>, Codigo>;               // los bytes, una sola vez
```

- **Línea 702, tests:** `los_bytes_se_entregan_una_vez`, `confirmar_sin_entregar` y `lo_entregado_no_queda_en_rust` (con el asignador).
- **Línea 874:** «Kotlin pide el adjunto y `vault.bin` antes de escribir ninguno de los dos».

---

## R52. Quién se queda con la lista temporal

**Los dos se quedan, pero C-22 estaba mal en tres cosas:**

1. **`TotpImport.kt` no solo crea.** `totpImportEntries` recibe todas las entradas y mira el secreto 2FA de cada una para no repetir (`TotpImport.kt:19-20`; la llama `VaultEntryScreen.kt:442`). Desde el tramo 3 no tendría de dónde leerlas.
2. **`WifiQr.kt:334` no crea: lee.** `wifiConfigOf` saca los datos de una entrada para el QR, y solo la usa `WifiQrScreen.kt:134`. Se va en la 3.18, que compone ese texto en Rust.
3. **`VaultStore.kt` no es solo importar.** `upsert` y `addAll` reciben entradas del formulario y de los que crean.

**Coste si me equivoco:** medio. Sin esto, la 3.18 se para a mitad, o la lista temporal se queda para un uso que nadie había contado.

**Literal:**

- **Línea 75:**

> | Tramo 4 y la parte | Solo estos, por nombre. **Definiciones:** `Vault.kt`, `VaultData.kt`. **Formulario (parte 4):** `EntryForm.kt`, `VaultEntryScreen.kt`. **Importar (parte 5):** `ImportMemory.kt`, `ImportModel.kt`, `ImportSession.kt`, `MergePlan.kt`. **Los que crean (parte 6):** `CodesSession.kt`, `InventedAnswers.kt`, `RecoveryCodes.kt`, `TotpImport.kt`. **`VaultStore.kt`,** solo en `upsert`, `addAll`, `importSnapshot`, `applyImport` y `VaultSnapshot`: el test lo mira por función. Otro nombre vuelve al director |

- **Línea 79:** la nota se quita.
- **Línea 65:** sale `WifiQr.kt:334`, que pasa a la línea 60 (ficha y secretos, 3.18).
- **Línea 53:** `Templates.kt` sale en la 3.21, con el último uso de `passwordForHealth`.
- **§3.5, `NucleoEntrada`, entrada nueva, que apruebo aquí:**

```kotlin
external fun totpRepetidos(id: Long, claves: ByteArray): ByteArray   // bloque de claves 2FA ya decodificadas; un byte por clave: 1 si ya está
```

- **Línea 863, 3.18:**

> `totpImportEntries` deja de recibir las entradas: pregunta con `totpRepetidos`, que compara la clave decodificada con la de todas las entradas vivas, de cualquier tipo, sin la papelera, como hoy. Los repetidos dentro del mismo lote los sigue viendo Kotlin. Los bytes que cruzan se borran en su `finally`. `TotpImportTest` cambia la llamada, no los valores esperados.

- **Línea 865, test:** `totpRepetidosComoHoy`: con espacios, guiones y minúsculas; uno que no se decodifica; uno en un acceso; uno en la papelera.

---

## R53. El host internacional

**Decisión:** en Rust, y mucho menos de lo que pedía la nota. **Codificar no hace falta.** Hoy el índice solo guarda la forma Unicode (`MergePlan.kt:615`, `searchHost`). La nota salió de mi «las dos formas» de C-23.

- **Host escrito en Unicode:** basta con lo que la búsqueda ya hace (NFKC, minúsculas) y pasar U+0345 a `ι`. Comparado con la forma que da `java.net.IDN` en 130 831 etiquetas de una letra o cifra, sola y entre dos letras: 0 distintas. Sin lo de U+0345, 128, todas en griego.
- **Host escrito con `xn--`:** descodificar Punycode, RFC 3492 §6.2, unas 40 líneas. Un prototipo da lo mismo que `java.net.IDN` en las 361 116 etiquetas que este descodifica. Descodifica alguna más, y eso solo encuentra de más.

**Lo que descarto:**
- **Kotlin con `java.net.IDN`:** el índice se hace en Rust, así que los hosts de entradas nunca mostradas cruzarían a la JVM. Es justo lo que el canario prohíbe. Además dependería de cada Android.
- **Solo la forma guardada:** se pierde lo que hoy se encuentra al buscar «españa» si la dirección está guardada como `xn--…`.

**Coste si me equivoco:** bajo: una entrada de más o de menos en una búsqueda.

**Literal:**

- **Línea 108, diferencia 7:**

> 7. Una entrada cuyo host está escrito con `xn--` se encuentra también por lo escrito, y por su forma Unicode aunque Android no la descodifique. Puede cambiar de sitio entre los resultados. Nunca deja de encontrarse lo que hoy se encuentra.

- **Línea 788:**

```rust
pub(crate) struct Host { escrito: Texto, unicode: Option<Texto> }                      // `unicode`, solo si alguna etiqueta es `xn--`
pub(crate) fn enlace(url: &[u16]) -> Result<Option<Host>, Codigo>;                     // searchHost de hoy; solo para el índice
fn punycode(etiqueta: &[u8]) -> Option<([char; 59], usize)>;                           // RFC 3492, §6.2
```

- **Líneas 795 y 798, juntas:**

> - `enlace(url)` lee el host como `searchHost`: los puntos ideográficos, la IPv4 en su forma canónica, sin `www.`, y nada si no se ve nada. Una etiqueta ASCII va en minúsculas; otra, en NFKC, en minúsculas y con U+0345 como `ι`. **No codifica a `xn--` ni aplica IDNA.**
> - Una etiqueta `xn--` de 63 caracteres como mucho se descodifica con `punycode`, en un arreglo fijo y con aritmética `checked_`. Si sobra, se corta, se desborda o da un sustituto, solo queda la escrita.
> - `punycode` se escribe desde el pseudocódigo de la RFC, sin copiar el C de su apéndice. **Su resultado solo entra en el índice:** no sale por el puente ni se enseña, porque no pasa las reglas de IDNA y podría parecerse a otro nombre.
> - `parseLink` y `java.net.IDN` siguen en Kotlin para importar, los QR y el título sugerido. `searchHost` se borra en la 3.16 con `EntryQuery.kt`.

- **Línea 800, añadir:** «los ejemplos de la §7.1 de la RFC 3492; cada letra y cifra, sola y entre dos letras, frente al oráculo; y etiquetas `xn--` cortadas, de 64 caracteres y al azar, sin *panic*».
- **Línea 822:** las semillas de `consulta` llevan URL hostiles.

---

## R54. Las cinco consecuencias

| Consecuencia | |
|---|---|
| Firmas de la 3.11 con el número del borrador | **Vale,** con las de R51 |
| La excepción de `cadaManejadorSeSuelta` pasa a `sesionReservar` | **Vale, con un cambio** (1) |
| Copiar el usuario con `entradaFicha` | **Vale.** Añadir en la línea 863: «la ficha no corta ningún texto» |
| «Abierta» del canario, solo contada hasta la 3.12 | **Vale, con un cambio** (2) |
| Las notas sobre `serde_json`, limitadas a la bóveda | **Valen, con un cambio** (3) |

1. **Un número reservado se puede perder.** `sesionReservar` corre en otro hilo, y si se cancela en ese instante, `withContext` tira el resultado. Solo hay cuatro sitios: con cuatro perdidos, la app no abre hasta reiniciarla. Literal, línea 732:

> La reserva va en `NonCancellable` y queda con dueño antes de poder cancelarse: `val s = withContext(NonCancellable) { SesionBoveda.reservar() }`, y justo después el `try` cuyo `finally` la suelta si no se publicó. Test `cancelarNadaMasReservar`: cinco veces seguidas, y la sexta abre.

2. **Es fallo desde la 3.13, no desde la 3.12.** En la 3.12 existe el puente, pero la app aún no lo usa. Línea 486: «solo se cuenta; es fallo desde la puerta 1». Línea 767: «Canario: abierta y en reposo, ninguna copia nativa fuera de la sesión; tras bloquear, 0…».

3. **La parte 5 hereda el problema.** Plan general, «Pendientes para la parte 5», casilla nueva:

> - [ ] **El JSON de otras apps (R43, D3-2; R54):** las reservas de `serde_json` abortan sin memoria, y ahí el archivo es hostil. Decidir el lector antes de empezar.

---

## Tareas

| Tarea | A quién | Cuándo |
|---|---|---|
| Pegar los literales | El autor | Ya; R50, antes de la 3.8 |
| Cotejarlos | El revisor del cotejo, en la misma pasada | Después |

Con esto no queda ninguna nota «pendiente del director». La parte 3 no cambia de orden ni de número de tareas.

## No comprobado

- `java.net.IDN` y las potencias de diez, en Android: he usado la JVM. Lo dicen la lista de hosts de la 3.6 y ART.
- De kotlinx 1.11.0 y 1.13.0 he comparado el lector de caracteres (igual) y los números (iguales). `StreamingJsonDecoder` difiere en unas líneas que no he analizado.
- Mi réplica de la normalización de la búsqueda no incluye `plainReportText`. El diferencial de la 3.14 usa la de verdad.
- El pico de memoria de R51: es un razonamiento, no una medida.
- **CI #211, a las 13:59 UTC:** `emulador-subida` (caso D), `nucleo`, `build`, `reproducible`, `dependency-metadata`, `emulador-16k` y `ensayo-publicar`, en verde. `jvm-check`, `medidas-arm64` y `ensayo-firma`, en rojo. `prueba-abort` y `prueba-campo`, en marcha. No he mirado las causas.

## Revisiones

- **Experto-seguridad-cripto:** ninguna primitiva nueva. R50 no cambia lo que se autentica, porque los datos asociados llevan el valor. R52 evita que todos los secretos 2FA sigan en Kotlin tras el tramo 3 (`TotpImport.kt:20`).
- **Ingeniero Móvil Senior:** la cancelación tras reservar (R54, 1) agota los cuatro sitios.
- **Doctor Rust PhD:** con `overflow-checks = true` (`nucleo/Cargo.toml:90`), la aritmética con vuelta es explícita. `punycode` no reserva, y el tope de 63 evita su coste cuadrático.

## Textos para el Abogado Digital (revisión final)

- La línea de las notas de la 3.0 sobre hosts internacionales, según la diferencia 7. Ninguno más.

## Para `progress.md`

- **R50** (`director-parte-3-r50.md`): los enteros del JSON se leen como hoy, con la vuelta de 64 bits, y un `Int` pasa después por `i32::try_from`. Corrige C-17. Regla literal contrastada con kotlinx: 3 000 029 números, 0 distintos. Un campo desconocido se salta a cualquier profundidad. La §2.2 no cambia.
- **R51:** `Borrador` lleva `sellado: Option<Vec<u8>>`; `entregar` da los bytes una vez y los suelta. Confirmar sin entregar es `ARGUMENTO_INVALIDO`.
- **R52:** `VaultStore.kt` (por función) y `TotpImport.kt` se quedan hasta la parte 6; `WifiQr.kt` sale en la 3.18. Entrada nueva `totpRepetidos`, porque importar de Google Authenticator leía el 2FA de todas las entradas. Corrige C-22.
- **R53:** del host internacional, solo se descodifica Punycode en Rust (RFC 3492, §6.2), para el índice y sin enseñarlo. Sin codificar, sin IDNA y sin crate. Corrige C-23; diferencia 7 reescrita.
- **R54:** las cinco consecuencias valen. La reserva de una sesión va en `NonCancellable`; «Abierta» es fallo desde la puerta 1; la parte 5 decide su lector de JSON.
