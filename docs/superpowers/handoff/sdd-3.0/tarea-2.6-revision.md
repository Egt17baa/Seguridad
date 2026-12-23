# Revisión de la tarea 2.6

**Veredicto: aprobada.** 0 críticos, 0 altos, 0 medios, 4 bajos y 4 informativos. El código no tiene ningún fallo que arreglar. Los cuatro bajos son huecos de los tests, de la CI y un test inestable anterior; conviene cerrarlos en la ronda de esta tarea.

- El sobre da los mismos bytes, los mismos errores y el mismo orden que la 2.1.2 en todo lo comparado, con una excepción que la app no alcanza (I-2).
- Ningún fallo de memoria inyectado dejó una bóveda peor que antes.
- No hay ningún nonce repetido con la misma clave.

Revisado: `ca8e4dda`, con el informe en `24ee7a11`. No he tocado el árbol y he borrado mi copia.

## Hallazgos

### B-1 (Bajo) · `la_kek_se_borra` no vigila el sobre
- **Dónde:** `nucleo/src/formato/sobre.rs:487` (el test); `:148` y `:166` (la KEK).
- **Escenario:** alguien saca la KEK de su `Zeroizing` en `abrir_clave` o en `envolver_clave`, y ningún test avisa.
- **Evidencia:** el autor tenía razón al dudar. Hice dos alteraciones y las dos pasan todos los tests ejecutados (los `sobre` de Rust y tres clases de la JVM):
  - `let kek = *derivar_contrasena(…)` al abrir;
  - la KEK dentro de `ManuallyDrop` al envolver.

  El test solo prueba que `Zeroizing<[u8; 32]>` se borra al soltarlo; no llama a ninguna de las dos funciones. También sobrevive `ManuallyDrop` en el búfer de la clave envuelta, pero ahí el resultado final ya es cifrado: solo importaría en un camino de error.
- **Arreglo:** que lo exija el tipo. `abrir` (`:94`) y `sellar` (`:123`) reciben `&Zeroizing<[u8; CLAVE]>` en lugar de `&[u8; CLAVE]`, y `abrir_datos` y `sellar_datos` reciben así su `dek`. `copiar_dek` ya da ese tipo; `envolver_clave` no necesita cambiarlo.
  - Lo probé a medias: con el cambio, la primera alteración añade un error de tipos. Mi copia tenía además otro error, porque cambié de más `envolver_clave`. No llegué a compilar la versión final limpia.
  - No caza `ManuallyDrop`, que nadie escribe por descuido.
  - El test puede quedarse, con un comentario que diga lo que prueba.

### B-2 (Bajo) · Ningún test ve que el texto en claro se borra en la JVM
- **Dónde:** `app/src/main/java/app/seguridad/vault/Vault.kt:255` (`sealData`) y `:510` (`authenticated`).
- **Escenario:** se pierde el `conSecreto(plain)` o el `json.fill(0)`, y el JSON entero de la bóveda queda en el montón hasta que pase el recolector.
- **Evidencia:** quité cada borrado por separado y pasaron los 1155 tests ejecutados (los de `vault.*` y los del sobre). El código de hoy sí borra, también si falla el sorteo del nonce, cosa que antes no hacía.
- **Arreglo:** hacer `sealData` `internal` y probarla con un array propio en tres casos: bien, con una `dek` de 31 bytes y con un `SecureRandom` que lanza. En los tres, `plain` tiene que quedar a cero. Para `authenticated` (`:510`) y `resolve` (`:518`) basta un test de fuente o usar `conSecreto`.

### B-3 (Bajo) · El tope de memoria y Miri
- **Dónde:** `nucleo/src/jni/boveda.rs:159`; `.github/workflows/build-apk.yml:535`; `WorkflowHardeningTest.kt:314`.
- **Tope de memoria: sí hace falta un test, pequeño.** `un_solo_bufer` caza una copia de más dentro de `sobre.rs`. Una copia de más en la entrada JNI (`Zeroizing::new(sellado.to_vec())`) pasa todos los tests, y son 24 MiB más de memoria nativa con una bóveda grande.
  - Un test que mida la memoria del proceso sería inestable. Mejor contar bytes: el asignador ya lleva `borrados()`.
  - Propuesta: una entrada solo de pruebas que lo exponga, como `probarReservaFalla`. Al abrir y sellar 1 MiB desde la JVM, los bytes borrados tienen que quedar por debajo de 1,5 veces los datos.
- **Miri: sí, añadir `--lib formato::sobre`.** Hoy la CI solo pasa `la_kek_se_borra`, por el filtro `borra`. `sobre.rs` no tiene `unsafe` fuera de los tests, pero la lista actual no nombra `prim::aead`, así que serían las pruebas de Miri que abren y sellan con AES-GCM.
  - Resultado en mi copia: 7 bien y 5 saltados (los que derivan), en 128 s; unos 4 min con la compilación, en una máquina cargada.
  - Sin `datos_cada_campo_cuenta` sigue costando 97 s. Se podría probar a bajar `un_solo_bufer` de 4096 a 256 bytes con Miri; no medí cada test por separado.
  - Hay que cambiar a la vez la lista de `WorkflowHardeningTest`.

### B-4 (Bajo, anterior a esta tarea) · `resistsALongTagOrTitleCostsTheListLinearly` es ruido
- **Dónde:** `RedTeam20Recheck2Test.kt:438-457`, y `median` en `:107`.
- **Evidencia:** solo mide `SearchIndex.build`, que este commit no toca. Lo medí con una carga de 9 a 10 en 4 núcleos (dos ejecuciones, 80 medidas por forma):

| Forma de medir | Mediana | Extremos |
|---|---|---|
| Etiqueta, como hoy (reloj, mediana de 3) | 2,26 y 2,41 | 0,69 a 7,81; **11 de 80 pasan de 4** |
| Título, como hoy | 2,32 y 2,34 | 1,42 a 3,81; 0 de 80 |
| CPU del hilo, mínimo de 7 alternadas, tamaño ×2 | 2,01 a 2,06 | 1,83 a 2,39 |
| Lo mismo, tamaño ×4 | 4,07 a 4,23 | 3,88 a 4,81 |

- Hoy además vigila poco: con el doble de tamaño, un coste cuadrático da justo ×4, que es el tope.
- **Arreglo:**
  - tiempo de CPU del hilo (`ThreadMXBean.currentThreadCpuTime`);
  - 128 y 512 KiB, alternados, con el mínimo de 7;
  - tope 8. Lineal da unas 4 y cuadrático, 16.

  Es más estricto que hoy, no menos. El tope de memoria (2,5) no cambia.

### Informativos
- **I-1 · Una falta de memoria al abrir puede salir como `OutOfMemoryError`** (`VaultStore.kt:820`, `:1049`, `:1067`, `:2012`; `BackupCheck.kt`). `VaultScreen.kt` solo captura `Exception`, así que cerraría la app.
  - Es anterior: con el código de antes hay 3 puntos de fallo así al abrir, y ahora 4. Al cambiar la maestra, 9 y ahora 12. La bóveda queda intacta en todos.
  - Son reservas muy pequeñas (claves, sal, datos asociados). Propongo sumarlo a la tarea con nombre de la parte 3: envolver también `derive { VaultCrypto.unlock(…) }`.
- **I-2 · Clave de datos de 0 bytes:** la 2.1.2 lanza `IllegalArgumentException` y hoy sale `CryptoFailure`. No se alcanza: una DEK abierta mide siempre 32 bytes. El error de hoy es mejor. No hay que hacer nada.
- **I-3 · Quedan copias de la KEK en la pila nativa.** En *release* vi 1 copia entera tras abrir o envolver, y 2 tras un fallo. Con solo derivar ya queda 1. Es el límite con nombre que R16 deja para la parte 3; esta tarea no lo crea.
- **I-4 · Probar primero la 2 y luego la 3 sin versión** no lo ve ningún test, y es correcto: la versión va en los datos asociados, así que el resultado es el mismo.

## Lo que he comprobado

**Diferencial propio** contra el oráculo de la 2.1.2: 4 semillas de 20 000 casos, en unos 11 s la que cronometré, sin diferencias salvo I-2, que retiré del generador tras verla.
- Cubre las dos direcciones, versiones 2, 3, 4, sin versión y desconocidas, sal y Base64 raros, enteros con signo y en los límites, cada campo de la AAD, y datos vacíos y truncados.
- Compara abrir la clave, leer, autenticar, guardar, cambiar la maestra y subir a v4: bytes, clase y texto del error.
- Con datos de 1, 16 323, 16 384, 16 385, 32 768 y 1 000 000 bytes, y de 24 MiB: bytes idénticos, y cada lado abre lo del otro.

**El aleatorio**
- La única diferencia es la del desvío 2: si la derivación falla, se han pedido 12 bytes de más. Se gastan y no se reutilizan.
- Cada envoltura saca sal y nonce nuevos, y cada sellado, su nonce. Al repetir con el coste de antes se sacan otros.
- Tres alteraciones que repetían o fijaban un nonce fueron cazadas.

**Fallos a mitad:** hice fallar la reserva nativa número 1 a 60 en 9 operaciones: crear, abrir, abrir subiendo el coste, huella, guardar, cambiar la maestra, confirmar, importar y comprobar una copia (540 casos).
- El archivo siguió abriendo siempre, con el contenido de antes o con el nuevo entero.
- La misma prueba con el código anterior da los mismos resultados, salvo el número de puntos de fallo.

**Alteraciones:** 21 en Rust y JNI, y 12 en `Vault.kt`.
- En Rust y JNI, 16 fueron cazadas. Sobreviven las tres de borrado (B-1), la copia de JNI (B-3) y la equivalente (I-4).
- En `Vault.kt`, 9 fueron cazadas por el comportamiento. Sobreviven las dos de B-2. La duodécima solo rompió tests que leen el fuente, así que no la cuento como cazada.
- Los dos textos de falta de memoria están bien fijados: `sinMemoria` caza cada cambio.

**Memoria nativa con 24 MiB:** 23,9 MiB al abrir y al sellar, frente a 47,8 y 48,0 con el código anterior. Cuadra con lo que dice el autor.

**Suites**
- Rust: `cargo test --lib sobre`, 13 bien; `clippy -D warnings` y `fmt`, limpios.
- JVM: 1155 tests de `vault.*` y del sobre, y 196 de `redteam.*` y `AppContainer*`, 0 fallos. Ejecutados sin Gradle, con las clases ya compiladas del árbol y mi `.so`.

## Lo no comprobado
- **Gradle:** no lo usé, porque había otro en marcha. No repetí `:app:testDebugUnitTest`, lint, R8 ni el APK.
- **Android:** nada en ART, en un emulador ni en las ABI de ARM. `KdfLock`, la cancelación y el hilo principal los comprobé leyendo y con los tests existentes.
- **Copias automáticas:** leídas y con sus tests, sin inyectar fallos en ellas. Una importación con adjuntos, tampoco.
- **Muerte del proceso a mitad de escribir:** no la simulé. Este commit no cambia la escritura del archivo.
- **Los arreglos propuestos:** ninguno está aplicado ni probado entero.

## Revisión experto-seguridad-cripto
- Formato intacto: los datos asociados son los de la 2.1.2, con el texto de la sal tal como viene (`nucleo/src/formato/sobre.rs`, `aad_clave` y `aad_datos`).
- Sin versión se prueban la 3 y la 2, nunca la 4. Añadir la 4 hace fallar tests en Rust y en la JVM.
- No se abre con menos comprobaciones que antes: `Vault.kt:425` conserva el orden formato, coste, sal, derivación y autenticación. Una maestra mala y un archivo tocado dan el mismo error.
- La KEK ya no llega a la JVM, y eso es una mejora real. Pendiente: B-1.

## Revisión Ingeniero Móvil Senior
- MASVS-CRYPTO y STORAGE: conforme. Las claves se borran también en los errores que leí, y el archivo solo se escribe con el `VaultFile` nuevo ya completo.
- MASVS-CODE: I-1 puede cerrar la app sin perder datos, y es anterior.
- `derive` sigue pasando por `KdfLock` en `compute` (`VaultStore.kt:820`, `:1049`, `:1067`, `:2012`). El inventario ve los carriles nuevos.
- La mitad de memoria nativa al guardar bóvedas grandes ayuda en móviles modestos. Pendientes: B-2 y B-4.

## Revisión Doctor Rust PhD
- `unsafe` nuevo: cuatro registros JNI con su `SAFETY`, cuyas firmas coinciden con `NucleoBoveda.kt`, y el del test `la_kek_se_borra`. `sobre.rs` no tiene otro.
- Frontera: los enteros se convierten con `try_from` y un montón negativo vale 0. La versión solo se escribe tras abrir. Las alteraciones de los tres puntos fueron cazadas.
- Todo pasa por `entrada`, con `catch_unwind` y una excepción pendiente tratada.
- Los índices de `abrir` (`:94`) van tras comprobar el largo; `sellar` (`:123`) no vuelve a reservar.
- Pendientes: B-1 (el tipo) y B-3 (el contador de bytes y Miri).

## Textos para el Abogado Digital (revisión final)
Ninguno. No cambia ningún texto visible ni hay dependencias nuevas.
