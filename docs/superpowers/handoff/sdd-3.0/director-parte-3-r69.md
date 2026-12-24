# Ruling R69 (24-12-2026): la medida de la pila, el borrado de la 3.12 y el comienzo de la 3.8

**Decisión.**
- Una sola `ZONA`, de 104 KiB, por ahora provisional.
- «Preparar» no vale como control de sellar y abrir, pero la tabla ya trae otro que sí.
- Camellia entra en el control.
- El aviso del autor se acepta, y la prueba de la 3.12 cambia.
- **La 3.8 puede empezar ya,** en dos etapas (R69-6).

He leído el informe, las medidas, `pila.rs`, `jni/mod.rs`, el plan y los árboles de trabajo. No he ejecutado nada.

## R69-1. Falta la clave más importante

`pila.rs` no mide la fila **«Bóveda, abrir o envolver su clave»** de la tabla del plan general. Ahí consta una copia entera de la KEK al abrir, y dos tras un fallo. El paso 1 pide «un caso por fila», así que **ese paso no está completo**.

Van en la ronda de la 3.5:
- `abrir_clave` y `envolver_clave`, bien y con la maestra equivocada;
- scrypt, PBKDF2 y los archivos por lotes;
- los archivos firmados y los que van para un contacto. Estos juntan la clave pública y la preparación de un cifrado: podrían bajar más que los 68 KB de hoy.

## R69-2. Duda 1: una `ZONA` para todas

- **104 KiB en las tres arquitecturas,** sin distinguir arm64: 4 KiB no justifican otro valor. La cifra se fija cuando estén los casos de R69-1.
- **Por qué no dos:** una entrada en la lista equivocada dejaría restos sin que nadie lo viera. Con una sola, ese error no existe.
- **Guarda:** `pila.rs` falla si alguna profundidad por 1,5 pasa de `ZONA`. Cada entrada nueva con secretos trae su caso.
- **Se escribe en palabras de 8 bytes** (`[u64; ZONA / 8]`). Byte a byte son unas 106 000 escrituras volátiles por llamada, y es fácil pasarse de 20 µs. Es un cálculo, no una medida.
- **Si en arm64 pasa de 20 µs,** primero se quita de las entradas sin secretos, como dice el plan. Si aun así pasa, vuelve a mí con la cifra, y ahí se decide lo de dos zonas.
- El borrado es **lo último** de la entrada, después de `lanzar`.

## R69-3. Duda 2: ChaCha20-Poly1305 en arm64

**No.** Encontrar la clave en «preparar» no dice nada de sellar ni de abrir.

El control ya está en la tabla. Al sellar y al abrir en arm64 quedan **3 de 4 trozos de la clave de un solo uso de Poly1305**; por software y en armv7, igual. En x86_64 quedan 2 de 4 de la clave.

**Regla:** el control es **por operación**, no por fila. Hoy `FILAS` se conforma con ver cada secreto en alguna de sus operaciones. Cada operación necesita una señal suya, aunque sea a trozos. La que no tenga ninguna, como Twofish, usa una copia puesta adrede a su profundidad (R69-5).

## R69-4. Duda 3: Camellia, sí

Entra con 2 de 4 trozos del revés, en las cuatro configuraciones y las tres operaciones. Son 128 de los 256 bits. La tabla del plan general se corrige con una nota («3.5: queda la mitad, con los bytes del revés»). El informe de auditoría no se reescribe.

## R69-5. El aviso del autor: aceptado, sin interruptor

Tiene razón: un 0 suelto no prueba nada. La 3.12 exige tres cosas, en el mismo binario:

1. **La zona entera a cero.** Tras la operación y `borrar_pila`, cada byte desde quien llama hasta `ZONA` vale 0, salvo los marcos del propio borrado y de la espera, medidos y con un tope. No depende de qué copias deje el compilador.
2. **Los dos brazos.** `operacion()` y `operacion(); borrar_pila()`, con la misma función y el mismo hilo pintado. Sin borrar se encuentra; borrando, 0. Hace falta además del punto 1, porque hay copias a unos 40 bytes de quien llama, justo donde quedan esos marcos.
3. **La profundidad cabe,** con la guarda de R69-2.

**Por qué no hace falta interruptor:** `pila.rs` compila los archivos de `src/` dentro de sí y llama a `borrar_pila` él mismo.

**A través del puente:** dos entradas solo de la *feature* `canario`. Dejan una copia con sello a varias profundidades y vuelven, una por la entrada que borra y otra por la que no. Ninguna de las dos formas de entrada cambia para la prueba. `NucleoFuenteTest` exige que la llamada a `borrar_pila` no lleve ningún `cfg` ni condición, salvo la de que quepa.

## R69-6. La 3.8, ya y en dos etapas

Los tres verdes están: `emulador (4k33)` en la #213, y en los dos intentos de la #214 (`c9f58421`), que he vuelto a mirar. La licencia de `getrandom` también. Va en su propio árbol, desde la cabeza de la rama. Es el tercer carril, y el tope es tres.

**Los enganches del canario aún no están en la rama.** Lo que hay es el Ruling y el plan (`cd8ff349`); el código sigue en `af52eadc`, sin unir. Por eso la 3.8 chocaría hoy en `jni/mod.rs`.

**Etapa 1, ahora:**
- `bloque.rs` y `boveda/{mod,texto,modelo,json_leer,json_escribir}.rs`, con sus tests de Rust y Miri;
- en `lib.rs`, solo las líneas `mod`;
- los dos objetivos de *fuzzing*, en `nucleo/fuzz/`;
- `Bloque.kt` y `BloqueTest.kt`;
- en `JsonBovedaDiferencialTest`, las reglas que se fijan antes **solo con el oráculo**.

**Etapa 2, cuando estén unidas la 3.4 y la 3.5 (pasos 1 y 4):**
- `azar.rs` y `getrandom`, con todo lo que va en ese mismo *commit*;
- las entradas de prueba y el diferencial contra Rust.

**No puede tocar hasta la etapa 2:**

| Archivos | Los tiene |
|---|---|
| `nucleo/src/jni/mod.rs`, `asignador.rs`, `canario.rs`, `formato/sobre.rs`, `comprobar-so.sh`, `build-apk.yml`, `README.md`, `app/build.gradle.kts`, `gradle/nucleo.gradle.kts`, `NucleoFuenteTest`, `SourceTextsTest`, `WorkflowHardeningTest`, `AppNameTest` | 3.4 |
| `nucleo/Cargo.toml`, `CryptoInventarioTest`, `PuenteSolo.kt`, `EntradasDelPuente.kt` | 3.5 |
| `ComprobarArt.kt` | 3.5, paso 5; la 3.8 entra después |

`NucleoNativo.kt` y `nucleo/Cargo.lock` también esperan: van con `jni/mod.rs` y `Cargo.toml`. En ninguna etapa toca `VaultStore.kt`, `VaultScreen.kt` ni sus tests (3.1), ni `Vault.kt`.

**Orden de unión:** 3.4 → 3.5 (1 y 4) → etapa 2 de la 3.8. El *fuzzing* de una hora no corre a la vez que las diez pasadas de la 3.4.

## R69-7. El UTF-8 malo: Android no hace lo que la JVM

Lo he visto en el código público de Android 13 y 16, que es igual en los dos (`StringFactory_newStringFromUtf8Bytes`). Para `ED A0 80`, **Android da tres U+FFFD; la JVM da uno,** como dice el plan.

- Por R35-2 manda Android: la 3.8 lo escribe así desde el principio. `utf8_chunks` de la biblioteca estándar sigue esa misma regla, así que no hace falta un decodificador propio.
- En el diferencial, los sustitutos codificados en UTF-8 van en la lista cerrada de diferencias.
- Es código leído, no ejecutado. **La regla no se congela hasta el paso 6 de la 3.5,** en ART.

## Coste si me equivoco

- **Una `ZONA`:** unos microsegundos de más por llamada. Pasar a dos después es una constante y una lista.
- **La 3.8 en dos etapas:** el diferencial contra Rust llega más tarde. Si falla, se corrige código que aún no usa nadie.
- **El UTF-8:** se cambia una función y su lista de casos.

## Quién

- **Autor de la 3.5:** los casos de R69-1, el control por operación, Camellia y la guarda, en la ronda de su revisión.
- **3.12:** R69-2 y R69-5.
- **3.8:** otro implementador.
- **Coordinadora:** en el plan, la regla de la 3.12, la línea de `ED A0 80` en la 3.8 y las dos etapas; en el plan general, la nota de Camellia.

## Revisiones

- **Experto-seguridad-cripto:** la prueba deja de depender de qué copias se vean. La KEK entra en la medida antes de fijar `ZONA`.
- **Ingeniero Móvil Senior:** 104 KiB caben en la pila fija de 1 MiB. El coste en un móvil real sigue sin medir.
- **Doctor Rust PhD:** sin interruptor ni `cfg` alrededor del borrado. `utf8_chunks` evita escribir otro decodificador.

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo. Los de `getrandom` van en la etapa 2 de la 3.8, literales.

### Para `progress.md`

**Ruling R69 (24-12-2026):** una sola `ZONA` de 104 KiB para las tres arquitecturas, provisional, escrita en palabras de 8 bytes y como último paso de la entrada; dos zonas, solo si en arm64 pasa de 20 µs tras quitarla de las entradas sin secretos. A `pila.rs` le falta la fila de la bóveda (la KEK al abrir y al envolver), y scrypt, PBKDF2 y los archivos por lotes, firmados y para un contacto: van en la ronda de la 3.5. El control es por operación: en arm64, ChaCha20-Poly1305 usa los 3 de 4 trozos de la clave de Poly1305; Camellia entra con 2 de 4 del revés. La 3.12 exige la zona entera a cero y los dos brazos en el mismo binario, sin interruptor en la `.so`; por el puente, dos entradas solo de `canario`. La 3.8 empieza ya en su árbol: etapa 1, los archivos nuevos de Rust, `Bloque.kt` y las reglas del oráculo; etapa 2, `jni/mod.rs`, `Cargo.toml`, `getrandom` y las entradas de prueba, tras unir la 3.4 y la 3.5 (1 y 4). `ED A0 80` da tres U+FFFD en Android 13 y 16 (leído, sin ejecutar) y uno en la JVM: manda Android, y se congela con el paso 6 de la 3.5.
