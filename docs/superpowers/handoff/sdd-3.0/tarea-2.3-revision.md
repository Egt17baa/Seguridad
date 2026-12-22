# Revisión de la tarea 2.3

Commits `fdaff873`, `eb136838` y `a70075bf` de `/home/user/clavero-formatos`. Todo se probó en una copia propia, ya borrada. No he escrito en el árbol ni he lanzado Gradle.

## Veredicto

**Aprobada con cambios. No hay Críticos ni Altos.** El código de Rust está bien y la 2.4 puede seguir. Hay cuatro Medios, todos en las guardas o en las interfaces que usarán los carriles:
- **M-1** hay que cerrarlo antes de la 2.5.
- **M-2**, antes del carril C.
- **M-3**, antes de que un carril traduzca un error de derivación: ya afecta a la 2.4.
- **M-4**, ya cerrado.

Mientras revisaba entró `f693fced`, que cierra dos hallazgos míos (M-4 y B-5). He leído su diff y he pasado su `CryptoInventarioTest`: 11 tests en verde.

## Hallazgos

### M-1 [Medio, bloquea la 2.5] `cadaManejadorSeSuelta` rechaza la forma que pide el plan y acepta otras malas
- **Dónde:** `app/src/test/java/app/seguridad/nucleo/NucleoFuenteTest.kt:164-223`. El plan pide crear el flujo «bajo `KdfLock`» (`docs/superpowers/plans/2026-12-22-clavero-3.0-parte-2.md:442`).
- **Escenario:** el carril A crea el flujo bajo el cerrojo y el test falla. Tendría que aflojar la guarda o quitar el cerrojo.
- **Evidencia:** ejecuté la función real del test con estas entradas.

| Forma | Resultado |
|---|---|
| `val id = KdfLock.deriveBlocking { Nucleo.llamar(c) { …flujoNuevoCifrar(a) } }` + `try/finally` | rechazada |
| `Nucleo.llamar(c) { KdfLock.deriveBlocking { … } }` + `try/finally` | rechazada |
| `if (p) KdfLock.deriveBlocking {…} else …` (como `fileKey` hoy) | rechazada |
| La misma llamada **sin cerrojo** | aceptada |
| `finally { if (ok) …flujoSoltar(id) }` | aceptada |
| `finally { output.close(); …flujoSoltar(id) }` (si `close` lanza, no se suelta) | aceptada |
| `finally { NucleoPk.identidadSoltar(id) }` para un flujo | aceptada |
| `val id = NucleoFormatos.flujoAbrir(a)`, sin «Nuevo» en el nombre y sin soltar | aceptada |

- **Arreglo:** un único ayudante, y que el test solo acepte `…Nuevo…` dentro de su `crear`:

```kotlin
internal inline fun <T> conManejador(crear: () -> Long, soltar: (Long) -> Unit, usar: (Long) -> T): T {
    val id = crear()
    try { return usar(id) } finally { soltar(id) }
}
```

  - El test debe comprobar también que `soltar` es el de la misma clase y del mismo prefijo.
  - Todo `external fun` que devuelva `Long` debe declararse como manejador o como «no lo es».
  - No he compilado este ayudante.
- `KdfLock` no pierde el número si se cancela: entrega el valor de vuelta (leído, no probado).

### M-2 [Medio, antes del carril C] `…Cerrar` vale como «soltar», pero `contactoCerrar` termina y verifica
- **Dónde:** `NucleoFuenteTest.kt:193`. El ejemplo positivo de la línea 223 pone `contactoCerrar` en el `finally`. Plan, líneas 612-614: «no se da nada por bueno hasta `contactoCerrar`».
- **Escenario:** falla un registro o una escritura, y el `finally` ejecuta el cierre criptográfico. Su error sustituye al original; al cifrar, intentaría terminar un flujo a medias.
- **Arreglo:** aceptar solo `…Soltar` en el `finally`, con `contactoCerrar` dentro del `try`.
- Tras `f693fced`, `SOLO_SUELTAN` (`CryptoInventarioTest.kt`) también da `…Cerrar` por inocuo. Hay que quitarlo de ahí.
- El plan (línea 541) no lista ningún `firmaArchivoSoltar` para `firmaArchivoNueva`. Hay que añadirlo.

### M-3 [Medio] El texto del código 8 (y del 11) se puede olvidar sin que nada falle
- **Dónde:** `app/src/main/java/app/seguridad/nucleo/Nucleo.kt:164` y `:177-184`.
- **Qué pasa:** `Contexto.Formato(texto: (Codigo) -> String?)` admite `null`. Entonces `porSuFila` convierte `KDF_NO_CABE` en `KDF_OUT_OF_MEMORY`.
- **Escenario:** falta memoria con un coste de 64 MiB o menos. Hoy sale `KDF_NO_MEMORY_NOW`, por `kdfOutOfMemoryText(p)`. Si el carril olvida ese caso, el texto habla de un coste más alto que «Estándar», y es falso.
- **Además:** `textoAbrir` recibe el texto entero, así que Kotlin no conoce ni el coste ni el tipo. Para elegir el texto tiene que decodificar solo el principio del Base64, y solo cuando falla.
- **Arreglo:** que el coste sea obligatorio, por ejemplo `Formato(coste: () -> KdfParams?, texto: …)`, y que `porSuFila` use `kdfOutOfMemoryText`. Añadir un test con 64 MiB y otro por encima.
- `derivar` en sí es correcto: su 8 por límite solo sale por encima de 64 MiB, donde los dos textos coinciden.

### M-4 [Medio, cerrado en `f693fced`] `CryptoInventarioTest` no veía los tres carriles
- **Evidencia antes del arreglo:** ocho copias con una derivación escondida (llamada en una pantalla, en `crypto/`, en la bóveda, referencia, alias, miembro importado, `with` y método nuevo) dieron **cero** avisos.
- **Cómo queda cerrado:** todo miembro de un carril que se use, salvo los que solo sueltan, tiene que estar en la lista. Alias, miembros importados y clase como valor se rechazan. Es más estricto que mi propuesta y me vale.
- **Lo que queda:**
  1. Quitar `…Cerrar` de `SOLO_SUELTAN` (M-2).
  2. Que cada `external fun` con un `CharArray` de contraseña no pueda figurar como «no deriva». Hoy eso depende de quien rellena la lista.
  3. `problemasDeAead` no ve los carriles: una llamada a `flujoLote` desde `vault/Trash.kt` no da aviso ahí. Sí lo da ahora el inventario de derivaciones.

### Bajos
- **B-1. Quedarse sin memoria al copiar la contraseña.**
  - `copiar_utf16` (`nucleo/src/jni/mod.rs:139`) da `SIN_MEMORIA` fuera de `derivar`, y en Kotlin eso es `OutOfMemoryError`. Hoy, en `Contexto.Derivacion`, es `CryptoFailure(kdfOutOfMemoryText(p))`.
  - Según mi lectura, «Cifrar archivo» relanza un `Error`, así que la app se cerraría en vez de avisar.
  - Arreglo: en las entradas con contraseña, convertir también ese 2 en 8.
- **B-2. Coste truncado en `flujoNuevoCifrar(cabecera: ByteArray…)`.**
  - `Header.bytes()` guarda iteraciones y paralelismo en un byte, así que 257 pasa a ser 1. Hoy `checkSane` lo rechaza con el 7; Rust, al releer la cabecera, cifraría con una pasada.
  - Arreglo: `checkSane()` antes de `bytes()`, o pasar el coste como enteros. Con un test de 257.
- **B-3. El registro JNI no compara los tipos de Rust.**
  - `puentePorCarriles` (`NucleoFuenteTest.kt:98`) compara Kotlin con la firma registrada, pero no con los parámetros de la `extern "system" fn` ni con el puntero.
  - Comprobado: Kotlin `(J[BI)[B`, Rust `(id: jint) -> jint` y puntero a otra función pasa sin avisos. Eso sería comportamiento indefinido.
  - Arreglo: que el test traduzca `jlong`, `jint`, `JByteArray`… y exija `nombre as *mut c_void`.
- **B-4. Dos propiedades de `manejador.rs` sin test.** El código es correcto, pero estas mutaciones sobreviven a los 14 tests:
  - Línea 114, `notify_all` por `notify_one`: un hilo que espera se queda parado. Prueba que lo caza: dos hilos dentro de dos elementos, un segundo hilo esperando a cada uno, y soltar primero el que empezó a esperar el último.
  - Línea 103, liberar el sitio antes de borrar el elemento: `soltar` vuelve con el secreto aún en memoria. Prueba que lo caza: un `Drop` lento y comprobar que ya acabó cuando `soltar` vuelve.
  - Escribí las dos pruebas: pasan con el código actual (3 de 3) y fallan con su mutación.
  - También sobrevive quitar `soltado = true` en la línea 99. Leyéndolo, solo cambia que quien llega durante el borrado espera en vez de fallar enseguida. No escribí prueba.
- **B-5 [cerrado en `f693fced`].** Miri no pasaba por `--lib manejador` en la CI.

### Informativos
- **I-1.** `sgenc` y contactos comparten la tabla `Flujo`. Cada entrada debe comprobar la clase y el estado del flujo, porque un número del otro tipo existe y es válido.
- **I-2.** `con` da `&mut T`. Para consumir (terminar un SHA-512) hace falta un `Option::take` dentro de `T`. No obliga a rehacer nada.
- **I-3.** Una `Identity` cerrada dará el código 4, y hoy es `IllegalStateException`: hay que traducirlo en `Identity`. Además, el test solo mira que `close()` suelte. Hoy todos los usos llevan `.use {}`, pero ningún test lo exige.
- **I-4.** `expect(dead_code)` sobre módulos enteros tapa el código muerto hasta que todo se use. Hay que quitarlo al cerrar cada carril.

## Respuestas a lo que preguntabas

**`manejador.rs`**
- **¿Una operación lenta bloquea a otra ajena?** No. El `Mutex` no se tiene mientras corre `f` ni mientras se borra un elemento. Comprobado con un hilo parado dentro de uno: usar otro, meter y soltar siguen.
- **Soltar durante un `con`:** desde otro hilo espera; desde dentro no espera y se borra al salir.
- **Reentrada:** un `con` dentro de otro da `Interno`, también entre tablas distintas, así que no hay abrazo mortal.
- ***Panic* en `f`:** el elemento se quita, se borra y deja su sitio libre.
- **Identificadores y tope:** no se repiten. El 65.º da `SinMemoria` y se borra.
- **Prueba propia al azar:** 6 hilos, 2 tablas y 360 000 operaciones con *panics*. Metidos igual a soltados, 0 bloqueos, en debug y en release. Una versión corta pasó bajo Miri.
- **Cancelación y finalizadores:** no hay finalizador en Kotlin, así que un número perdido ocupa su sitio, con su clave, hasta que muera el proceso. Por eso importa M-1.

**`cabecera.rs` y `derivar`**
- **Diferencial propio de 1 004 000 casos:** 0 diferencias entre Rust, el Kotlin de hoy y el oráculo de la 2.1.2.
  - 1 000 000 de cabeceras al azar y en los límites (largo, cada campo, costes y montones frontera, signo): resultado, orden de error, bytes consumidos y reescritura. 287 522 válidas; el resto cubre los códigos 5 y 7 a 13.
  - 4 000 derivaciones: clave de 32 bytes, UTF-16 roto, `Uso` nuevo y existente, códigos 6, 16 y 17. Comparadas con el oráculo.
- Los límites de coste se miran antes de reservar. La clave y la contraseña van en memoria que se borra.
- Las cuatro mutaciones que probé aquí (límite de memoria, `comprobar`, la sal y el paso de 2 a 8) hacen fallar sus tests.

**Códigos, R8 y traslado**
- Los valores 1 a 27 coinciden en los dos lados. Los `when` son exhaustivos y sin `else`; un código desconocido da `INTERNO`.
- `seeds.txt` de una compilación anterior del árbol conserva las cuatro clases. No la hice yo ni sé de qué commit es.
- `nucleo/src/jni/mod.rs` en `fdaff873` es idéntico byte a byte al `jni.rs` anterior. Los tests de fuente leen la ruta nueva.

## Qué debe cambiar antes de los carriles

| Cuándo | Qué | ¿Obliga a rehacer si se deja? |
|---|---|---|
| Ya, en la 2.4 | M-3 y B-1 | Sí: cada llamada construye su `Formato` |
| Antes de la 2.5 (A) | M-1 y B-2; B-3 y B-4 en la misma ronda | Sí: la forma de crear el flujo |
| Antes de B | Extraer `derivar_contrasena(unidades, uso, sal, coste, monton)` de `derivar`, que hoy pide una `Cabecera` que la bóveda no tiene | Si no, B duplica el orden de límites y el paso de 2 a 8 |
| Antes de C | M-2, `firmaArchivoSoltar`, I-1 e I-3 | Sí: el cierre de los contactos |

`Tabla<T>`, `Cabecera` y `Codigo` valen para los tres carriles sin rehacerse.

## Lo no comprobado
- **Gradle:** no lo lancé porque había otro en marcha. Compilé y ejecuté los tests sin él. `NucleoFuenteTest` y `CryptoInventarioTest` pasan compilados por mí desde `a70075bf`, salvo un caso que las sondas ensuciaban. Además pasaron 64 de 65 de las clases del puente, las fuentes y los formatos ya compiladas en el árbol. El que falta es de `DatosFijosTest` y falló porque en mi *classpath* faltaba `kotlinx-coroutines-test`.
- La suite completa de la app, lint, `jvm-check` y la CI.
- `minify`, el APK, la `.so` de Android (ABI, 16 KB) y un móvil o emulador.
- El JNI de los carriles en marcha: están vacíos en estos commits.
- El cierre de la app de B-1 está deducido del código, no provocado.
- ThreadSanitizer y Loom. Miri corrió con 6 semillas y con sus dos modelos de memoria.
- No cargué `desarrollo-movil-senior`, `seguridad-criptografia-movil` ni `auditoria-seguridad-movil`: no estaban en el encargo.

## Revisión experto-seguridad-cripto
- **Entrada hostil:** el coste se valida al leer (`nucleo/src/formato/cabecera.rs:150`) y otra vez antes de derivar (`:229`), con el mismo orden de error que la 2.1.2.
- **Oráculos de error:** no aparece ninguna distinción nueva entre contraseña equivocada y datos dañados.
- **Riesgos abiertos:** M-1 (cerrojo y secretos sin soltar), M-2 (cierre que verifica) y B-2 (rebaja silenciosa del coste al cifrar).
- **`KdfLock`:** guarda cerrada con `f693fced`, salvo lo dicho en M-4.
- Sin primitivas nuevas ni cambios de formato.

## Revisión Ingeniero Móvil Senior
- **Errores:** traducción central y exhaustiva en `Nucleo.kt:177-184`; fallan los huecos de M-3 y B-1.
- **Ciclo de vida:** todo depende del `finally`, sin finalizador. Un ayudante único es más seguro que una expresión regular sobre el texto.
- **Concurrencia:** una operación larga de un flujo no para otra pantalla.
- **R8:** las cuatro reglas están y un test las exige (`NucleoFuenteTest.kt:102`).

## Revisión Doctor Rust PhD
- `cargo fmt --check` y `clippy --all-targets --all-features -D warnings`: limpios. `cargo test --locked`: 109 en verde.
- Miri (`nightly-2026-11-15`), `--lib manejador`: 16 en verde en cada semilla, con mis dos pruebas añadidas, con el modelo por defecto y con Tree Borrows.
- **`unsafe`:** `manejador.rs` y `cabecera.rs` no lo necesitan. El riesgo está en el registro JNI, donde el compilador no comprueba la firma (B-3).
- ***Panic*:** ninguna entrada de un carril puede saltarse `entrada`; lo exige el test de fuente.
- **Tests:** de 9 mutaciones, 6 cazadas y 3 vivas (B-4).

## Textos para el Abogado Digital (revisión final)
La tarea no añade ni cambia textos visibles, licencias ni dependencias. Un aviso: si M-3 no se arregla, la app podría enseñar `KDF_OUT_OF_MEMORY` donde hoy enseña `KDF_NO_MEMORY_NOW`, y sería una afirmación falsa sobre el coste elegido.
