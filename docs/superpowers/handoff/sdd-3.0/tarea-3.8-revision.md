# Revisión independiente: tarea 3.8, etapa 1 (`e226217b..7dd1fa41`)

## Veredicto: **se une**

- **Lector y escritor:** 2 546 570 casos míos contra el oráculo y **ninguna diferencia**. No he encontrado ninguna bóveda que la 2.1.2 abra y Rust no, ni al revés. Quedan aparte las dos diferencias ya decididas: `ED A0..BF` y el número entre comillas cortado.
- **Condición del director (R73-10): cumplida.** Con mis propias compilaciones, las dos `.so` de ARM son idénticas. En x86_64, las 956 instrucciones distintas apuntan a lo mismo que antes.
- **Lo que hay que mejorar son los tests, no el código.** No hay Críticos, Altos ni Medios. Los dos Bajos deben entrar en la etapa 2, antes de que la 3.11 use este código.

## Hallazgos

### Bajo

**B-1. La ida y vuelta no ve campos cruzados.** Comprobado con cambios a propósito en una copia; siguen en verde los 30 tests de `boveda` y `bloque` y las semillas.

- **Precondición:** alguien cruza dos campos al tocar `json_leer.rs:761-780`, `:1070-1106` o `json_escribir.rs`.
- **Solo en el lector:** cruzar `weak` con `noTotp`, o `favorites` con `expiringSoon`, pasa. La causa es que `boveda_completa` (`json_leer.rs:1589`) los pone todos a `true`.
- **En el lector y el escritor a la vez:** cruzar `usuario` con `contrasena` pasa. Ningún test mira el modelo, solo el JSON que sale. **`jsonComoElOraculo` tampoco lo verá**, porque también compara textos.
- **Consecuencia:** desde la 3.11, Kotlin recibiría la contraseña como usuario, con todos los tests del JSON en verde. **Hoy el código está bien**: lo he leído campo a campo.
- **Arreglo mínimo:**
  1. un test que lea `boveda_completa` y compruebe cada campo de `Ficha`, `Filtro`, `Organizacion`, `Totp`, `Campo`, `Adjunto`, `Carpeta`, `Vista` y `ContrasenaAntigua` por su nombre en Rust;
  2. los booleanos, uno a uno.

**B-2. Nombres y reglas sin ningún test en el repositorio.** Comprobado igual: estos cambios siguen en verde.

- **Enumerados mal escritos:** `WIFI`, `LICENSE`, `TOTP`, `IDENTITY`, `NUMBER`, `CREATED` y `YELLOW`. Por lectura, tampoco sale ningún otro nombre que no esté en `boveda_completa` ni en los casos: `CONTACT`, `PASSPORT`, `TEXT`, `UPDATED`, `ORANGE`.
- **Consecuencia de una errata:** una bóveda con una sola entrada de ese tipo no abriría entera. En `sort` se perdería el orden sin avisar. Los valores de `modelo.rs:328-380` son hoy los del oráculo: los he pasado todos.
- **Reglas sin caso:**
  - `null` repetido en `totp`, `expiresAt` y `parentId` (solo se prueban `folderId` y `deletedAt`);
  - `entry` repetida dentro de una versión;
  - una versión sin `savedAt` detrás de otra que sí lo tiene (`json_leer.rs:1040`): si no se reiniciara, heredaría la fecha de la anterior.
- **Arreglo mínimo:** en la etapa 2, que `jsonComoElOraculo` recorra `entries` de cada enumerado de Kotlin y, por cada campo, tres formas: valor sustituido, repetido antes y repetido después. Es lo que he hecho yo, y corre en segundos.

### Info

- **I-1. El *fuzzing* del archivo exterior solo comprueba que no se cae** y que el error es uno de dos. Su única comprobación de contenido, `a.campos().version == a.version`, es siempre cierta (`nucleo/fuzz/src/objetivos.rs`, modo 0). El de los datos sí comprueba más: que lo escrito se relee igual. Tampoco vería B-1.
- **I-2. Ningún test distingue si `Texto` lleva `Zeroizing`.** Al quitarlo, todo sigue en verde, porque `borrados()` cuenta lo que borra el asignador. No hay fuga, porque el asignador borra igual. Pero «y se borra» prueba el asignador, no el tipo. Basta un `assert_impl` de `ZeroizeOnDrop` o decirlo en el test.
- **I-3. `Bloque.kt:24`:** el largo de un `CharSequence` se toma al crear la `Parte`, y el texto se lee después, en `escribir`. Si entre medias encoge (un `StringBuilder` que se vacía), y es la última parte, el bloque sale con U+0000 al final y sin error. Leído, no ejecutado, y hoy nadie lo llama. Arreglo: `if (b.hasRemaining()) malo()` al acabar `escribir`, borrando antes el bloque.
- **I-4. `Bloque.leer(ff ff ff ff, -1)` devuelve una lista vacía** en vez de rechazarlo. `cuantas` es siempre una constante de quien llama, así que no importa. El test de `-1` pasa solo porque usa 8 bytes.
- **I-5. Comentario sin su caso** en `json_leer.rs:1478`: «Un sustituto escapado y otro en su sitio hacen un carácter», seguido de otra cosa. Quitarlo.
- **I-6. Un dato para R73-7.** En la JVM, `Math.pow` coincide con los 37 literales, pero **`StrictMath.pow` no**: difiere en 10^-17, 10^-11 y 10^-5. Así que la comprobación en ART hace falta de verdad. Solo afecta a números con exponente, que la app nunca escribe.

## La `.so` de x86_64 (condición R73-10.1)

Compiladas desde `git archive` de los dos *commits*, en directorios distintos, con el NDK 30.0.16248370 y las marcas de `cargoAndroid`.

| ABI | `e226217b` | `7dd1fa41` |
|---|---|---|
| arm64-v8a | `0eb0305417c4124f…` | idéntica |
| armeabi-v7a | `966b4fd2723927b9…` | idéntica |
| x86_64 | `2cf903e91b64b29c…` | `555b70902451f691…` |

Son las sumas del informe. En x86_64:

- **Tamaño y secciones:** mismo tamaño (1 357 208) y mismas secciones, con las mismas direcciones. Solo cambian `.text`, `.got`, `.rela.dyn` y `.relr.dyn`.
- **GOT:** 535 entradas en las dos, el mismo conjunto contando repeticiones y la clase de reubicación (488 relativas y 47 con símbolo). Fuera de la GOT, las reubicaciones son iguales.
- **Código:** 224 497 instrucciones en las mismas direcciones. **956 distintas, 956 con el mismo destino y la misma clase de reubicación, 0 a otra cosa.**
- **Lo contrario también:** las 6 870 referencias a la GOT de instrucciones que no cambian leen huecos que tampoco cambian. Fuera de las 956 no hay ningún byte de `.text` distinto.
- **Código nuevo:** no aparecen `lastCheckedBackupAt` ni `wrappedKey` en la `.so`.

No sé qué paso del compilador ordena así la GOT. El director ya dijo que no hace falta.

## Contra el oráculo

**Cómo:** escribí un generador en Kotlin que llama a las clases compiladas del oráculo y guarda entrada y resultado. Un test de Rust, en mi copia, compara si se acepta y los bytes que se escriben. Un millón setecientos mil casos son mutaciones por estructura (37 % aceptadas). Los otros 846 570 son estos:

- cada campo por unos 170 valores, sustituido y repetido por delante y por detrás;
- todos los enumerados;
- 400 000 números y 300 000 UTF-8 al azar;
- los exponentes de −330 a 330;
- 1 a 20 niveles de más.

**Un hueco que nadie había mirado:** la 2.1.2 publicada llevaba `kotlinx-serialization` **1.11.0**, y el oráculo corre con la **1.13.0**. Repetí 1 346 570 casos con la 1.11.0 y los archivos de resultados son **idénticos byte a byte**. El oráculo representa bien a la versión publicada. Conviene apuntarlo en el registro. El código del oráculo (`Vault.kt`, `VaultData.kt`, `VaultLimits.kt`, `Json.kt`, `Totp.kt`) es el de `v2.1.2`.

| Campos | Falta | `null` | Repetido | Igual |
|---|---|---|---|---|
| Archivo: `format`, `salt`, `wrappedKey`, `data`, `kdf` y sus tres | se rechaza | se rechaza | el último | sí |
| Archivo: `version`, `masterCheckedAt`, `revision` | 0 | no lo toca | el último | sí |
| Datos: `entries`, `folders`, `views`, `tagColors`, `name`, `vaultTag`, fechas, `trashPurgeSkipped`, `templatesVersion` (1) | por defecto | no lo toca | el último, entero, sin mezclar listas | sí |
| Entrada: `id`, `type`, `title`, `createdAt`, `updatedAt` | se rechaza | se rechaza | el último | sí |
| Entrada: textos, listas, `favorite`, `verified`, `verifiedAt` | por defecto | no lo toca | el último | sí |
| Entrada: `totp`, `folderId`, `deletedAt`, `expiresAt`, `rotateMonths`, `lastUsedAt`, `passwordChangedAt`; carpeta `parentId`; filtro `folderId` | `null` | **vale `null`** | el último, también `null` | sí |
| `notesFormat`, `sort` | por defecto | no lo toca, ni uno desconocido | el último conocido | sí |
| `type`, `kind`, colores, elementos de `types` | se rechaza | se rechaza, y uno desconocido también | — | sí |
| `totp`, `passwordHistory`, `attachments`, `fields`, `folders`, `views` y `filter` por dentro | según cada campo | ídem | ídem | sí |
| `history` | vacío | no lo toca | la última lista; sin historial ni adjuntos dentro | sí |
| `types`, `tags` del filtro, `tagColors` | vacío | no lo toca | posición de la primera; color de la última | sí |
| `Int` y `Long` | — | — | vueltas de 64 bits, comillas, exponentes, `-0`; un `Int` nunca se corta | sí |
| Clave desconocida | — | — | se salta **y se pierde al guardar**, como en la 2.1.2 | sí |
| BOM, coma final, basura detrás, 17 niveles | — | — | se rechazan | sí |

## Mirado y bien

- **Bloque:** los largos se suman con `checked_*` y no pasan de `i32`, así que en 32 bits no se desbordan. `leer` lo comprueba todo antes de dar nada y no reserva por el número de partes. El ejemplo de los dos lados es el mismo, byte a byte. No lleva campo de versión ni de tipo, y el contrato tampoco lo pide.
- **Datos hostiles, con 24 MiB en el PC** (tests optimizados): todo entre 48 y 1 171 ms. Incluye 8 millones de etiquetas iguales, prefijos comunes de 100 000 letras y campos repetidos. No hay tiempo cuadrático. El archivo exterior con 12 millones de niveles se acepta sin gastar pila.
- **Pánicos:** los índices de `json_leer.rs` y `bloque.rs` están acotados, sin `unwrap` fuera de los tests ni aritmética sin comprobar sobre datos de fuera. Toda reserva que depende de la entrada pasa por `reservar`; `sort_unstable` no reserva.
- **Secretos:** los textos se reservan una vez con el tamaño justo, sin copias por crecimiento. Las listas que crecen mueven punteros, no letras. Los errores son códigos y no hay `Debug` en los tipos con contenido. En la pila quedan como mucho 24 bytes con el nombre de un campo o de un enumerado, nunca un valor secreto.
- **Tests de Kotlin:** `BloqueTest` (5) y `JsonBovedaDiferencialTest` (12) pasan. Los corrí con JUnit directo, sobre las clases ya compiladas en el árbol del autor.

**Las nueve dudas:** la 4 es falsa, como dice R73: lo confirmo en `Vault.kt` (`jsonNestingWithin` va antes de `if (copy)`). A la 7 le falta el matiz de I-6. No veo otra más grave de lo descrito por R73. No repito el Base64 de `leer_archivo` ni el crecimiento de las listas.

## Lo que no he podido comprobar

- Nada en ART ni en un móvil: el UTF-8 malo de Android y `10^n` siguen leídos, no ejecutados.
- **No he pasado Gradle:** mi turno no llegó en unos 16 minutos y retiré mi petición de la cola. Por eso el generador se compiló con el compilador de Kotlin suelto.
- No he repetido Miri, el *fuzzing*, qemu, `clippy` ni `jvm-check`. Son del autor.
- No he medido el pico de memoria, solo el tiempo.
- En el árbol del autor ya hay cambios sin *commit* en `json_leer.rs`, `objetivos.rs` y `JsonBovedaDiferencialTest.kt`, posteriores a lo revisado. **Este veredicto vale solo para `7dd1fa41`.**

Mi copia y mis archivos temporales están borrados. No he tocado el árbol del autor.

## Revisión experto-seguridad-cripto

No cambian formatos, datos asociados ni primitivas. El JSON se trata como dato hostil: tope de 16 antes de construir (`json_leer.rs:70`), sin recursión (`:524`, `:824`) y repetidas sin coste cuadrático (`:938`). Los errores no llevan contenido. Lo que se pierde al guardar (claves desconocidas y sustitutos sueltos) es lo mismo que en la 2.1.2.

## Revisión Ingeniero Móvil Senior

`Bloque.kt` no usa `Charset`, hace una sola reserva y mira los topes antes de reservar (`:33-34`). Falta la guarda de I-3 antes de que lo use la sesión (3.12). El código nuevo no entra en ninguna de las tres `.so`.

## Revisión Doctor Rust PhD

Sin `unsafe` ni dependencias nuevas. `wrapping_*` solo donde el oráculo da la vuelta (`json_leer.rs:486`, `:492`), y `checked_neg` y `try_from` en lo demás. Medir y escribir comparten código (`json_escribir.rs:39-67`), y `Escrito` nunca crece. Lo pendiente es B-1: probar el modelo, no solo el texto.

## Textos para el Abogado Digital (revisión final)

Ninguno.


---

# Revisión de la 3.8, etapa 2 (`7dd1fa41..10391340`)

**Veredicto: se une.** No hay hallazgos Críticos, Altos ni Medios. Hay uno Bajo, solo de test, y tres informativos. La diferencia de las `.so` queda explicada, y no es un cambio de código.

Los *commits* sin fusiones son los ocho de la lista. No falta ninguno.

## Hallazgos

**B-1 (Bajo, test). El control de «ningún campo se queda fuera» mira solo el nombre del campo, no su clase.** `JsonBovedaDiferencialTest.kt:445` y `:460`.
- **Precondición:** falta en `DATOS` un campo opcional cuyo nombre existe también en otra clase. Hoy les pasa a `VaultData.name`, `ViewFilter.tags` y `ViewFilter.folderId`, y a cualquier campo futuro con nombre repetido.
- **Comprobado con cambios a propósito:**
  - sin `vaultTag` (nombre único), el test falla, como debe;
  - sin el `name` de la bóveda, pasan los 20 tests;
  - sin `tags` ni `folderId` del filtro, pasan los 20 tests.
- **Consecuencia:** hoy ninguna. Recorrí `DATOS` por clase y campo, y están los 76. El riesgo es que un campo futuro quede sin mutar sin que nadie lo vea.
- **Arreglo mínimo:** guardar en `vistos` y en `campos` la pareja `serialName.campo`. Puede ir en la 3.9.

**I-1 (Info). El DEX publicado lleva los nombres de las entradas de prueba.** `NucleoNativo.kt:174`, `:181` y `:187`, por la regla `-keep` de `app/proguard-rules.pro:17`.
- La implementación no está en la `.so` de *release*, así que llamarlas da `UnsatisfiedLinkError`.
- Ya pasaba: un APK de *release* anterior lleva 20 `probar…`. Lo exacto es «fuera de la `.so`; en el APK solo queda la declaración».
- No bloquea. Si se quiere limpiar, es otra tarea.

**I-2 (Info). El informe del autor tiene dos puntos abiertos que ya se pueden cerrar** (líneas 168 y 169): por qué cambian las `.so`. La fusión `775763f4` no es la causa. Texto propuesto al final del punto 5.

**I-3 (Info). La CI tardará más.** Miri con `boveda::` tardó 358 s aquí, con la máquina cargada, y el trabajo `nucleo` tiene un tope de 60 min. No sé cuánto margen queda: hay que mirarlo en la primera ejecución.

## Los seis puntos

### 1. Diferencial: bien, salvo B-1
- **Tests del autor:** compilé la clase del *commit* final y la ejecuté contra una `.so` compilada por mí. Pasan los 20.
- **Generador propio:** crea bóvedas y archivos enteros al azar desde los descriptores de la 2.1.2, no mutaciones de `DATOS`. **0 diferencias.**

| | Casos | Se leen |
|---|---|---|
| Datos (versiones 2, 3 y 4) | 731 132 | 470 929 |
| Archivos | 731 132 | 326 957 (157 386 con los tres Base64 bien) |

- **Qué varía:** orden y claves repetidas, claves escritas con escapes, campos desconocidos, `null`, números raros, sustitutos, cortes, y cada Base64 por separado.
- **Diferencias admitidas:** solo dos.
  - La 11 de la §2.2: 268 casos, todos cortados dentro de un número entre comillas. El test vuelve a lanzar cualquier otra excepción.
  - `ED A0..BF`, por R69-7 y R73. No está en la §2.2 porque es una diferencia entre la JVM y Android, no con la 2.1.2.
- **Lo que pedí en la etapa 1:**
  - B-2 está cubierto por `cada_campo_en_su_sitio` y `cada_booleano_en_su_sitio`.
  - I-3 e I-4 están arreglados en `Bloque.kt`.
  - Un Base64 malo da `Autenticacion` y no impide leer el archivo, como pide R73.

### 2. `azar.rs`: bien
- **Un fallo es siempre `Interno`,** también a medias (`azar.rs:27`). El búfer que recibe puede quedar escrito a medias, pero nunca sale con `Ok`. No lo borra `llenar`: es de quien llama. `probar_azar` lo tiene en `Zeroizing`; la 3.11 debe hacer lo mismo con las claves.
- **`inyectado`** solo existe en los tests y con `test-rng`. Si faltan bytes, falla sin completarlos con los del sistema.
- **Una sola fuente:** en las tres ABI, `cargo tree` da solo `getrandom` 0.4.4, sin *features*, y solo como dependencia directa del núcleo. No hay `rand`, `OsRng` ni otra lectura de azar en `src/`. En Android compila el camino de `getrandom(2)` con `/dev/urandom` como reserva.

### 3. Licencias: bien, todo en `abe8504f`
- **O-1:** `NOTICE:126`, `notice.txt` (idéntico byte a byte) y `LicensesScreen.kt:48`.
- **O-2 y R-2:** en el README, con el texto pedido.
- **O-3:** `avisos-revisados.txt`, `funciones-revisadas.txt` y `CrateLicensesTest`.
- **R-1:** `nadieEligeElMotorDeGetrandom` prueba además que detecta ocho sitios.
- **Ejecutado por mí:** `funciones-crates.sh`, `barrido-cabeceras.sh`, `check-cabeceras.sh`, `cargo deny` (licencias, *bans* y fuentes) y la lista de crates contra `NOTICE`. Todo bien.

### 4. Entradas de prueba: bien (con I-1)
Compilé las `.so` en *release* y pasé `comprobar-so.sh`:

| `.so` | Resultado |
|---|---|
| Las tres publicadas | Pasan; sin `probarJson…`, `probarAzar`, `getrandom` ni `urandom` |
| `test-rng` (x86_64) | Rechazada: el marcador y las dos entradas del JSON |
| `prueba-abort` (arm64 y x86_64) | Rechazada: el marcador y `probarAzar` |

### 5. Las `.so` de *release*: explicado
Reproduje byte a byte las sumas del autor en las tres ABI.

**Es el mismo código en otro orden:**
- Guardé el objeto exacto del que sale cada `.so` y lo comparé sección a sección: bytes, reubicaciones y a qué apunta cada una, sin usar nombres.
- Antes y después de `getrandom` hay las mismas piezas en las tres ABI (1 219, 1 206 y 1 251), con **0 distintas**. Solo cambian de sitio.
- El método detecta cambios: vio 12 de 12 bytes alterados y 12 de 12 destinos cruzados.
- Las publicadas no contienen ningún símbolo de `azar`, `getrandom`, `boveda` ni `bloque`.

**Por qué cambian con `getrandom`:** basta con declarar la dependencia. Con el código de `cebf6e1c` y solo `Cargo.toml` y `Cargo.lock` de `abe8504f`, sin `azar.rs`, salen exactamente las tres sumas nuevas. `azar.rs` no aporta ni un byte. La dependencia cambia el identificador del crate, que va en los nombres internos y mueve el orden. Como control, cambiar solo el número de versión del crate también cambia las tres.

**Por qué x86_64 pasó de `555b7090…` a `b9b8d1ef…`:**
- El *commit* es **`6c73bf70`** (R73). Su padre, `7dd1fa41`, da `555b…`; él, `86926713`, la fusión `775763f4` y `901897c6` dan `b9b8…`.
- También son las mismas piezas (1 251, 0 distintas).
- R73 añade `impl Archivo` (`json_leer.rs:51`) delante de `impl Iterator for Unidades` (`:217`). Eso renumera el nombre interno de `Unidades::next` (`_RNvXs_` pasa a `_RNvXs0_`), que cambia de sitio en el objeto. El enlazador descarta esa función, pero la GOT queda en otro orden. En la `.so` solo cambian la GOT y 386 bytes de `.text`.

**Texto para el informe:** «Las `.so` cambian solo de orden, comprobado pieza a pieza en las tres ABI. Con `getrandom`, por declarar la dependencia; la de x86_64, desde `6c73bf70`, por el `impl` nuevo de `json_leer.rs`».

### 6. Miri y CI: bien
- **Miri:** `azar` 3, `bloque::` 4 y 1 saltado (512 MiB), `boveda::` 30. Sin fallos.
- **CI:** los pasos nuevos comprueban el motivo del rechazo, no solo que lo haya. `CrateLicensesTest`, `WorkflowHardeningTest`, `NucleoFuenteTest` y `BloqueTest` pasan (92).

## Lo que no he comprobado
- `probarAzar` en ART ni los pasos nuevos en la CI real.
- El *fuzzing*: leí el objetivo nuevo, que ya compara el archivo campo a campo, pero no lo ejecuté.
- Nada pasó por Gradle: usé el compilador de Kotlin suelto y JUnit, con las clases de la app ya compiladas en el árbol del autor.

Quité mi copia y mis temporales. El árbol del autor sigue limpio en `10391340`. Sin *commits* ni subidas.

## Revisión experto-seguridad-cripto
El azar es solo el del sistema y falla cerrado, sin ceros ni bytes parciales dados por buenos (`azar.rs:15-28`). No hay generador propio ni segunda fuente. El error del Base64 no distingue la causa (R73). Pendiente para la 3.11: el búfer de cada clave, en `Zeroizing`.

## Revisión Ingeniero Móvil Senior
`Bloque.kt` limita cada parte a lo medido y borra el bloque si no cuadra. `azarBien` (`ComprobarArt.kt`) se ejecutará en ART dentro de `fa0-10.sh`. Queda I-1, la declaración en el DEX. La app publicada no cambia de comportamiento.

## Revisión Doctor Rust PhD
`getrandom` está fijado en `=0.4.4`, sin *features* y sin `getrandom_backend`. El `expect(dead_code)` de `azar.rs` avisará cuando la 3.11 lo use. Miri, limpio. Las entradas JNI nuevas llevan su `SAFETY` con la firma correcta. Las `.so` son reproducibles y su cambio, explicado.

## Textos para el Abogado Digital (revisión final)
Los de O-1, O-2 y R-2 están como los pidió. Ningún otro texto visible cambia. R-3 sigue siendo del dueño.
