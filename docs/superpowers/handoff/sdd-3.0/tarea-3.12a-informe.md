# Informe: tarea 3.12, primera mitad (el borrado de la pila)

Árbol `/home/user/clavero-parte-3`, rama `local/parte-3-12`, encima de `7adda31f`. Sin subir.

- `0f082e0a`: el número de un límite de la bóveda solo vale con su código (casilla «De la revisión de la 3.10 (6)»).
- `c1c9785f`: la pila se borra al salir de cada entrada con secretos, con los búferes de 16 KiB aparte, el canario y la puerta de la medida del puente.
- `a6518bfb`: el examen de las tres `.so`, los dos pasos de la CI y el filtro de Miri.
- El siguiente: este informe y las medidas.

**Resultado:** hecha. **La `ZONA` es 104 KiB,** con solo 261 bytes de margen. Ningún caso ha tenido que volver al director. Faltan dos cifras que aquí no se pueden medir: la profundidad en ART y el coste en arm64.

## Qué cambia

| Dónde | Qué |
|---|---|
| `nucleo/src/pila.rs:54`, `:66`, `:73`, `:92` | `con_borrado` llama a `trabajo` y a `borrar_pila`; esta comprueba que cabe y la de dentro escribe con volátiles. No ha hecho falta el puntero volátil |
| … `:26`, `:30`, `:33`, `:41` | `ZONA`, 64 KiB de margen hasta el final de la pila, la cuenta de «no cabe» y `SinSecreto`, cerrado a nada, números y referencias de Java |
| `nucleo/src/jni/mod.rs:69`, `:78`, `:86` | `entrada` borra siempre; `entrada_sin_borrar`, para la lista. El error y el *panic* se tratan dentro del trabajo |
| … `:179`, `:201` | `anadir_tramo` y `escribir_tramo`, sin ponerse en línea; `TROZO` sigue en 16 KiB |
| `scripts/nucleo/pila-entradas.sh:10`, `:57` | las cinco que no borran, con su motivo, y la puerta de `ZONA`/1,5, que usan `pila-puente.sh` y `pila.sh` (ART) |
| `scripts/nucleo/comprobar-pila-so.sh` | el examen de las `.so` |
| `nucleo/src/canario/medida_pila.rs:114`, `:176`, `:184` | mide justo antes de borrar, apunta en qué hilo, y las dos entradas de control |
| `Juicio.kt:258`, `:261`, `canario.sh` | veredicto `pila`, exigido: «no cabe» 0 veces, la app ha borrado alguna y solo en los hilos de la lista |
| `Nucleo.kt:209` | `conSuLimite`: con el 29, de 1 a 13 menos el 6, el texto; cualquier otro número, `INTERNO` |
| `build-apk.yml:912`, `:948` | los dos pasos nuevos de `nucleo`, y `--lib pila` en `miri` |
| `nucleo/benches/medidas.rs:721` | el coste por llamada |

**Borran 38 de las 43 entradas publicadas.** No borran `version`, `autoprueba`, `huella`, `firmaArchivoNueva` y `firmaArchivoNuevaVerificar`: ninguna recibe ni hace un secreto. **Hilos:** `DefaultDispatch` (los de la app) y los dos de la prueba, `canario` y `recorrido`; nunca el principal.

`pila-puente.sh` toma `jni.h` del NDK, que ya se baja con su SHA-256. Así `nucleo` no necesita un JDK, que `WorkflowHardeningTest` no deja instalar en un trabajo que no ejecuta Java.

## Profundidades

Bytes, en la entrada que más baja de las que borran («Archivo para un contacto, empezar a abrir»). Por 1,5 y a 4 KiB, 104 KiB. El umbral son 70 997.

| | x86_64 | por software | arm64 (qemu) | armv7 (qemu) | JVM |
|---|---|---|---|---|---|
| A través del puente | 70 432 | — | 69 264 | 70 608 | **70 736** |
| `pila.rs` | 68 199 | 68 199 | 67 676 | 67 211 | — |
| La sesión (3.11), la que más (`pila.rs`) | 23 855 | 18 255 | 24 556 | 15 603 | — |

La autoprueba baja 76 688 en la JVM y no cuenta (R74). Todas, en `medidas-parte-3-pila.md`.

**Coste en x86_64, con la máquina cargada:** 2,63 µs por llamada (2,07 a 2,66); la primera de cada hilo, 27 µs (17 a 41).

## Pruebas

Sobre el código de `a6518bfb`:

| Qué | Salida |
|---|---|
| `cargo fmt --check`, los dos `clippy` con `pedantic`, `cargo test` y con cada una de las cuatro *features* | 0 las ocho; «pasan 1840 fallan 0» |
| `cargo test --release --test pila`: x86_64, por software, arm64 y armv7 | salida 0 en las cuatro; 84 casos; «tras borrar, 0 fallos»; «no cabe», 0 veces; 5 señales durante el borrado; «tras un panic, nada» |
| Miri, `--lib pila` | `3 passed; 0 failed; 2 ignored`. Del borrado son dos, y una recorre las escrituras; la otra es de `json_leer`, por el nombre. Las ignoradas miran la pila de verdad |
| `comprobar-so.sh`, las tres ABI | OK |
| `comprobar-pila-so.sh` | OK en las tres: 43 entradas, 38 borran y 5 no, y el mismo `.text` (746 340, 601 740 y 974 099 bytes) |
| `pila-puente.sh` | salida 0; en las tres, copias sin borrar 4, tras borrar 0, «no cabe» 0 |
| `PilaDelPuente` en la JVM, con CheckJNI y sin él | `FIN`, y la misma puerta sin quejas |
| `NucleoFuenteTest`, `LimiteDelNucleoTest`, `CryptoInventarioTest`, `NucleoCargaTest` | `BUILD SUCCESSFUL` |
| `JuicioTest` (`:app:testCanarioUnitTest`) | salida 0 |
| `app.seguridad.tools.*`, con este informe escrito | `BUILD SUCCESSFUL`; con `NucleoFuenteTest`, 780 tests, 0 fallos |
| `check-cabeceras.sh` | sin faltas |

**Sin ejecutar:** ART, `medidas-arm64`, la batería entera de `:app`, `jvm-check` y la CI.

## Rojos vistos

| Cambio | Lo que dice |
|---|---|
| sin borrar (`poner_a_cero` quitado) | 1411 fallos: «a 106496 bytes no está a cero», «4 trozos de la clave»… |
| lo mismo, con la señal | «solo 0 señales han llegado durante el borrado» |
| sin borrar, con un *panic* dentro del trabajo | «tras un panic: 106496 bytes, 2 trozos» |
| `ZONA` de 20 KiB | 207 fallos: las copias puestas en el fondo se ven |
| `ZONA` de 96 KiB | «baja 68199 bytes: por 1,5 no cabe en la ZONA de 98304» |
| borrar 320 bytes menos | falla: queda 1 trozo de la clave en «aes-gcm, el crate» |
| un margen que no cabe | 1411 fallos y «no cabe», 636 veces |
| `.so`: `trabajo` en línea; `bovedaAbrirClave` sin borrar | «llama a más: …» |
| `.so`: `anadir_tramo` en línea | «no está aparte, o flujo_lote no la llama» |
| `.so`: otro código que el del APK; sin `llvm-objdump` | «el .text con símbolos no es el de…»; «falta llvm-objdump» |
| `conSuLimite` y el veredicto `pila` sin escribir | 2 de 3 y 1 tests fallan |

Los cambios que `NucleoFuenteTest` (`:764`) y `WorkflowHardeningTest` tienen que ver van dentro de los propios tests.

## Riesgos y decisiones pendientes

1. **El margen de la `ZONA` es de 261 bytes.** Si ART pasa de 70 997, `pila.sh` falla en la CI. R74 ya lo prevé: se sube a 108 KiB con la cifra en el *commit*.
2. **La primera llamada de cada hilo podría pasar de 20 µs en arm64,** por las páginas nuevas y no por el borrado. `medidas-arm64` da las dos cifras. Entiendo que el límite es el de cada llamada; si es el de la primera, decide el director.
3. **Una señal durante el borrado puede guardar un registro con un secreto por debajo de la zona.** Se ha visto en el test, en x86_64, con una copia puesta adrede. Es el límite de los registros (R-13), con nombre en `pila.rs:12`.
4. **LLVM junta `flujoSoltar` y `contactoSoltar`,** que hacen lo mismo. El examen lo admite solo para ese par (`comprobar-pila-so.sh:30`). Si junta otro, falla y hay que mirarlo.
5. **Las entradas del campo propio (`prueba_campo.rs:22`) no borran:** van en el hilo principal. Lo decide la parte 4, antes de que el campo entre en la app.
6. `nucleo` tarda más en la CI: nueve compilaciones de `.so` y tres medidas. No sé cuánto allí.

## Para la segunda mitad

- Cada entrada de `jni/sesion.rs` usa `entrada(&mut env, …)` como único cuerpo; si devuelve otro tipo de Java, se añade a `SinSecreto` (`pila.rs:41`) y a su test.
- Cada una necesita su medida en `PilaDelPuente.kt`, en `pila-puente.c` y en `nombres_de_la_pila`, o `CryptoInventarioTest` falla. `comprobar-pila-so.sh` las coge solo.
- `sesionBloquear` **no borra:** lo dice el plan (`2026-12-24-clavero-3.0-parte-3.md:288`), y corre en el hilo principal. Usa `entrada_sin_borrar` y se suma, con su motivo, a `entradas_que_no_borran` y `medidas_que_no_borran` (`pila-entradas.sh`) y a los tests que fijan las cinco (`NucleoFuenteTest`, `WorkflowHardeningTest`).
- `conSuLimite` espera el detalle de `resultado[1]`. Las operaciones de la sesión ya tienen caso en `pila.rs:1293`, sin el puente.
- Recalcular la `ZONA` con ellas, y marcar los pasos 2 a 4 del plan, que son de las dos mitades.

## Revisión experto-seguridad-cripto

- Nada puede salir por valor con una clave: `SinSecreto` está cerrado (`pila.rs:41`). La búsqueda tras borrar no excluye ningún marco, e incluye una privada recibida por valor (`tests/pila.rs:1857`, `:2246`).
- Sin cambios de formatos, parámetros, primitivas ni dependencias. Los mensajes nuevos dan nombres de hilos y números, nunca un dato.
- La clave de los datos quedaba entera en la pila al abrir con la sesión. Con el borrado, 0.

## Revisión Ingeniero Móvil Senior

- El borrado no corre en el hilo principal, y una pila corta se queda como está y se cuenta (`pila.rs:73`). El margen de 64 KiB deja fuera las páginas que protege ART; en un móvil no se ha probado.
- `conSuLimite` (`Nucleo.kt:209`) no tiene todavía quien la llame.

## Revisión Doctor Rust PhD

- `unsafe` nuevo en lo publicado: la escritura volátil, siempre dentro de un marco propio (`pila.rs:98`), y las llamadas de `pthread` (`:125`), con su `SAFETY`. Miri pasa sobre la escritura; las de `pthread` no las puede mirar.
- `trabajo` es `extern "C"` para que la entrada no tenga camino de desenrollado (`pila.rs:66`). Solo la llama Rust, y el *panic* se atrapa antes.
- Que nada vaya en línea lo prueba la `.so`, no el atributo: el mismo `.text` byte a byte en las tres ABI.

## Arreglos de la revisión (`tarea-3.12a-revision.md`)

| | Arreglo | Visto en rojo |
|---|---|---|
| M-1 | `build` y `nucleo` dan el SHA-256 del `.text` de sus tres `.so` (`suma-text.sh`), y un trabajo nuevo, `misma-so`, exige que sean iguales; `firma` lo espera. No compila nada ni tiene permisos. Aquí, las de Gradle (fusionadas y sin símbolos, como van en el APK) son iguales a las examinadas en las tres ABI | sumas distintas, vacías, a medias o repetidas |
| B-1 | un hilo en el que cabe la zona y no su margen (`pila.rs`, `en_una_pila_corta_se_apunta`) | `MARGEN = 0`: antes pasaba; ahora, «sin margen» |
| B-2 | `o_nada`, función pura, y la guarda: el final tiene que quedar al menos 4 KiB por encima del principio de la región | «no se sabe» a 1 y la guarda sin sumar: antes pasaban; ahora caen |
| B-3 | `pila-saltos.sh`: cuentan los saltos internos, las condiciones y toda escritura en `pc` que no sea un retorno | `if … { borrar_pila() }` en Rust: el examen viejo lo daba por bueno en las tres ABI; el nuevo, no |
| B-4 | el marco de `poner_a_cero` mide al menos `ZONA` y escribe en un bucle, que no es el que toca las páginas nuevas | media zona («53248 bytes») y una sola palabra, en las tres ABI |
| m-1, m-2 | el comentario de `pk.rs`, y `sesionBloquear`, que no borra, en «Para la segunda mitad» | |

**Un dato nuevo:** en x86_64 el marco de `poner_a_cero` reserva 106 368 bytes, y los 128 que faltan hasta la `ZONA` son la zona roja de la ABI, que es de esa función aunque quede por debajo del puntero de pila. Las señales la respetan. El examen la cuenta y el comentario de `pila.rs` lo dice. En ARM no hay, y el marco es la `ZONA` entera.

**Las dos hipótesis:**

- `comprobar-blake3.sh target`, con `target/simbolos` y `target/pila-puente` dentro: pasa.
- `medidas-arm64` sí mide el borrado: ejecuta `medidas` sin filtro, con la sección `pila` y la primera llamada de cada hilo aparte. Compilada para arm64 corre (con qemu; el tiempo no vale). **Solo lo enseña en el resumen:** nada falla si pasa de 20 µs, y el trabajo solo va a mano.
