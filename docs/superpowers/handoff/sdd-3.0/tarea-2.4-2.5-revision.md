# Revisión de las tareas 2.4 y 2.5

He revisado `b2b233b6`, `45200f3d` y `bf36f4c6` en una copia propia, ya borrada. No he tocado el árbol ni lanzado Gradle, porque había otro en marcha.

## Veredicto

| Qué | Veredicto |
|---|---|
| 2.4, `SG1:` | **Aprobada** |
| 2.5, `.sgenc` | **Aprobada con cambios.** El código es correcto. Los cambios son la constante de registros, un test de Miri y dos textos |
| Ronda de la 2.3 | **Aprobada.** M-1 a M-4 y B-1 a B-5, cerrados |

No hay Críticos ni Altos. Hay un Medio (M-1), que decide el director.

**Mi recomendación principal: `REGISTROS_POR_LLAMADA = 1`.** Tarda casi lo mismo en x86_64 y desaparecen las dos diferencias con la 2.1.2: el error con dos fallos y la salida a medias.

## Hallazgos

### M-1 [Medio] Los lotes de 4 registros no aceleran y son la causa de las dos diferencias
- **Dónde:** `app/src/main/java/app/seguridad/crypto/FileCrypto.kt:28`.
- **La mejora no viene del lote.** Llamando al núcleo sin nada más, AES-256, ms de CPU por 100 MB (tres pasadas de 25 muestras):

| Registros por llamada | Abrir | Cifrar |
|---|---|---|
| 1 | 66,5 a 69,9 | 63,9 a 67,3 |
| 4 (hoy) | 65,3 a 69,6 | 64,0 a 67,5 |
| 8 | 67,6 a 71,1 | 66,0 a 69,2 |
| **16** | **76,9 a 80,6** | **73,2 a 77,7** |

- Con uno y con cuatro la diferencia es de un 2 % como mucho. Lo que mejora respecto a la parte 1 tiene que ser, sobre todo, expandir la clave una sola vez.
- **Con uno, el comportamiento es el de la 2.1.2.** Compilé `FileCrypto.kt` con ese valor y pasé 8 500 rondas de mi generador, con uno, dos y tres fallos a la vez:
  - 0 errores distintos.
  - En 2 500 de ellas comprobé además que la salida a medias mide exactamente lo mismo.
- **Qué se gana:** sobran la diferencia admitida 2 (R18-2) y la pregunta de los dos fallos, bajan los arrays de Java y la espera de una cancelación queda en un registro.
- **Arreglo:** poner 1 y dejar el código por lotes como está. Hay que ajustar los tests que fijan `LOTE` y repetir V1 a V4.
- **Condición:** confirmarlo en arm64 con ART, donde cruzar el puente cuesta distinto. No lo he medido.

### B-1 [Bajo] El plan B de velocidad empeora
- **Dónde:** `docs/superpowers/plans/2026-12-22-clavero-3.0-parte-2.md:466` y `:476`, y `2026-12-08-clavero-3.0.md:439`.
- Subir a 16 registros es entre un 14 y un 18 % más lento aquí. El banco `flujo`, sin puente, lo confirma: 2 125 MB/s con 4 y 1 586 con 16. Además supera V3 (1 053 682 bytes).
- **Arreglo:** cambiar esa frase. Si el móvil sale mal, lo que hay que mirar son las copias del puente y los borrados.

### B-2 [Bajo] Miri en `flujo` cuesta demasiado como está, y tiene arreglo fácil
- `el_flujo_borra_al_soltarse` ya entra en la CI por el filtro `--lib borra` (`.github/workflows/build-apk.yml:535`). Aquí tardó 466 s, con la máquina cargada y con pausas mías.
- **Arreglo:** en `nucleo/src/formato/flujo.rs:22`:

```rust
pub(crate) const REGISTRO: usize = if cfg!(miri) { 1024 } else { 64 * 1024 };
```

- Con eso, **los siete tests pasan en unos 2 minutos** con el modelo por defecto, y también con Tree Borrows.
- **¿Hacen falta los que faltaban?** No son imprescindibles: `flujo.rs` no tiene `unsafe` fuera de sus tests. Con este cambio salen baratos y conviene añadir `--lib flujo` a la CI y a `WorkflowHardeningTest`.

### B-3 [Bajo] El informe de la 2.5 no cuenta todos los casos de dos fallos
- Dice que al abrir gana siempre el error de la entrada. Falta otro caso: **la salida falla y un registro posterior del mismo lote está dañado**. La 2.1.2 daba el error de escritura y ahora sale «Contraseña incorrecta o datos dañados».
- **Arreglo:** con M-1 desaparece. Si se queda en 4, hay que añadirlo al informe y a la diferencia 2, que hoy dice «El error es el mismo», y fijarlo con un test.

### Informativos
- **I-1.** `tomaContrasena` (`NucleoFuenteTest.kt`) se fía del nombre: una contraseña en un parámetro llamado `texto` o `token` no se vería. Basta con mirarlo en cada carril.
- **I-2.** V3 se mide sin el puente. En `medidas-parte-2.md` conviene decirlo: no cuenta los 16 KiB de pila de cada copia ni la copia del nombre.

## Respuestas a lo que preguntabas

### 1. Contra el oráculo de la 2.1.2
- **`.sgenc`:** 12 000 rondas con generador propio, **0 diferencias** en bytes, en salida correcta y en clase y texto del error con un solo fallo.
  - Los seis cifrados, con clave y con contraseña; tamaños de 0 a 12 registros, en cada borde y ±2 bytes; lecturas de 0 bytes, a trozos y enteras.
  - Un bit cambiado, registros cambiados de orden, repetidos, quitados o de otro archivo con la misma clave, cortes, datos detrás del último y otra clave.
  - Entrada, salida y `flush` que fallan con `IOException`, `EOFException`, una excepción propia y `OutOfMemoryError`.
- **`SG1:`:** 400 000 textos, 0 diferencias. Incluye espacios raros, relleno, bits sobrantes, cabeceras al azar y el secreto del otro tipo.

### 2. Texto en claro y salida
- **Nunca sale nada sin autenticar.** En todas las rondas lo escrito fue un principio exacto del original, y nunca más que con la 2.1.2. En el código, se escribe después de abrir todo el lote (`nucleo/src/formato/flujo.rs:213`).
- **Los cuatro sitios que llaman borran** ante un `CryptoFailure`, una cancelación, otra excepción y un `Error`, incluida la falta de memoria. Leído, no ejecutado en Android:

| Operación | Dónde borra (en `app/src/main/java/app/seguridad/`) |
|---|---|
| Cifrar archivo | `ui/screens/SecurityToolsScreen.kt:685`, `:688`, `:691` |
| Abrir archivo | `ui/screens/SecurityToolsScreen.kt:728`, `:731`, `:734`, `:737`; al arrancar, `Arranque.kt` (`borrarRestos`) |
| Cifrar para un contacto | `ui/screens/PkActionsScreen.kt:317`, `:320`, `:323` |
| Abrir lo de un contacto | `vault/PkActions.kt:575` |

- La condición 4 de R18-2 se cumple.

### 3. Nonces y asas
- **Ninguno repetido.** Cinco hilos sobre la misma asa, 150 vueltas y 6 462 lotes buenos: 0 registros repetidos.
- Tras un fallo o el último registro, el flujo no procesa nada más. El contador agotado da error y `u32::MAX` no se usa, como en la 2.1.2.
- Soltar durante un lote y usar tras soltar dan `ARGUMENTO_INVALIDO`, y el array no cambia. El tope de 64 se respeta.
- **Cancelación:** 157 operaciones interrumpidas mientras derivaban o esperaban el cerrojo no perdieron ningún asa. Una cancelación a mitad de lote espera a que acabe ese lote.

### 4. Borrado
- **Kotlin:** guardé los arrays grandes que pasan por la entrada y la salida. Todos quedaron a cero en todas las rondas, con éxito, con fallo y sin memoria en cada reserva.
- **Rust:** los búferes se borran tras cada lote, y las claves al soltar el flujo.
- Las copias de clave en la pila siguen siendo el límite conocido R-23, de la parte 3.

### 5. Medidas
- **V2 (AES al abrir) se reproduce.** En 10 pares de procesos, la relación fue de 1,15 a 1,46, con el centro cerca de 1,4.
- **No es estable frente a 1,5.** En tres pares más dio 1,38, 1,43 y 1,12, porque las muestras saltan entre dos niveles, unos 57 y 70 ms. Cruzando el peor de un lado con el mejor del otro sale 1,59.
- Vale como medida apuntada, no como puerta automática. La decisión es la del móvil: allí la `v2.1.2` usa otro AES y la relación puede ser muy distinta.
- Cifrar con AES da entre 0,91 y 1,16. ChaCha20 y la Cascada, unas 0,27 y 0,65 veces la `v2.1.2`.
- **V3:** cifras idénticas a las suyas (266 770 y 275 794 bytes).
- **V1 y V4:** el método es razonable, pero no las he repetido.

### 6. Dos fallos en el mismo lote
- **Solo se nota al abrir un `.sgenc`:** cambia entre «No se pudo leer el archivo.» y «Contraseña incorrecta o datos dañados». Al cifrar, las dos excepciones llegan a la pantalla con el mismo texto.
- Los dos mensajes describen un fallo que ocurrió de verdad. No se pierde ningún dato y el temporal se borra.
- Una contraseña mala no se puede confundir con otra cosa: se detecta en el nombre, antes de los lotes.
- **Mi opinión:** el efecto es mínimo y sería admisible. Pero con un registro por llamada no hay nada que admitir, y casi no cuesta. Yo elegiría eso.

## Repaso de la ronda de la 2.3
- **M-1 y M-2:** `conManejador` es ahora la única forma de crear un flujo. El test tiene las ocho formas malas y las tres buenas que antes rechazaba.
- **M-3 y B-1:** el coste es obligatorio en `Formato`. Al derivar sale el texto de siempre, comprobado haciendo fallar cada reserva.
- **M-4, B-2, B-3 y B-4:** cerrados, cada uno con su test.
- Ejecuté 88 tests ya compilados del árbol (puente, fuentes, inventario, los dos diferenciales, caracterización, efectos y datos fijos): todos en verde.
- **Cinco mutaciones mías** en `flujo.rs` y `texto.rs` (borrado, clase, contador, largo mínimo y datos asociados): las cinco cazadas.

## Lo no comprobado
- Android, ART, arm64, armv7, emulador y móvil. Tampoco las `.so` de Android.
- La suite completa de `:app`, `jvm-check`, lint, `minify` y la CI.
- V1 y V4, y la variante de un registro con esas medidas.
- `medidas-arm64`, que sigue pendiente.
- `preparado_igual_que_sellar` con Miri: está en `prim/aead.rs` y no lo cubre `--lib flujo`.
- El borrado de los búferes internos de `BufferedInputStream` y `BufferedOutputStream`. No ha cambiado respecto a la 2.1.2.

## Revisión experto-seguridad-cripto
- STREAM correcto: prefijo, contador y marca de último (`nucleo/src/formato/flujo.rs`, función `nonce`). La cabecera recibida son los datos asociados.
- Cada archivo tiene su sal, así que también su clave, con contraseña y con clave en bruto.
- Los topes van antes de derivar y de reservar. No hay formatos ni primitivas nuevos.
- Una contraseña mala y unos datos dañados siguen dando el mismo error.

## Revisión Ingeniero Móvil Senior
- La derivación va bajo `KdfLock` y el cifrado fuera, así que un desbloqueo no espera a un archivo entero.
- Memoria constante, y sin asas perdidas por fallo o interrupción.
- Falta la medida en el móvil. Es la que decide sobre M-1 y V2.

## Revisión Doctor Rust PhD
- El único `unsafe` nuevo fuera de tests es el registro de métodos, y el test compara ahora cada función con su firma.
- `Preparado` reserva una vez, no realoja y borra al soltarse.
- Los siete tests de `flujo` pasan por Miri en los dos modelos con el cambio de B-2.
- El `expect(dead_code)` de `De::Contacto` y el de `leer_canonico` los tiene que quitar el carril C.

## Textos para el Abogado Digital (revisión final)
Ninguno nuevo. Los mensajes son los de la 2.1.2. Si el director mantiene 4 registros, conviene corregir la frase «El error es el mismo» de la diferencia 2 en el plan. No es un texto público.
