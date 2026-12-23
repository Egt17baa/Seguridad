# 3.0, parte 2, tarea 2.14: la autoprueba y las medidas

23-12-2026. Rama local `local/parte-2-pk`. V1 a V4 las mide el carril A (`medidas-parte-2.md`); aquí van la autoprueba, la bóveda de 24 MiB, la clave pública y el tamaño.

## La autoprueba

Tres casos más: 24 en total. Pasan por las mismas funciones que los mensajes, los archivos y las firmas.

| Caso | Vector | También comprueba |
|---|---|---|
| Ed25519 y Ed25519ph | RFC 8032, TEST 3 y TEST abc | Cada firma vale, y con un bit cambiado no |
| HPKE con X-Wing | A.5 de `draft-ietf-hpke-pq-05`: `enc`, lo sellado y la clave exportada | Se abre y da la misma clave; con un bit cambiado, `NO_ES_PARA_TI` |
| NFC | Un texto inventado; el resultado, calculado aparte con `unicodedata` de Python | Una marca compuesta, el ángstrom, coreano, dos marcas en otro orden y dos letras que nunca se componen |

- **Cada caso, con su valor esperado cambiado en un bit, falla** (`cada_caso_cuenta` y `AutopruebaTest.cadaCasoCuenta`).
- **Cinco cambios a propósito la hacen fallar:** dar por buena cualquier firma, otro contexto en *ph*, NFD en lugar de NFC, otra etiqueta al exportar y sellar sin los datos asociados.
- **Tests:** 162 de Rust, y 193 con todas las *features*; 33 de `AutopruebaTest` y `NucleoFuenteTest`, con JUnit sin Gradle. 0 fallos.
- **No hubo un paso en rojo aparte:** los tres casos acertaron con sus vectores a la primera. Lo suplen los cinco cambios.

- **Lo que tarda:** la primera de un proceso, 2,8 ms de mediana (de 2,5 a 3,3; 21 procesos). El tope es 50.

## El tamaño de las `.so`

Compiladas como en el APK (*release*, 16 KB, sin rutas), frente al cierre de la parte 1 (`cff93244`). `comprobar-so.sh` acepta las seis.

| | Parte 1 | Ahora | Crece | Tope |
|---|---|---|---|---|
| arm64-v8a | 695 672 B | 1 163 376 B | **467 704 B** (457 KB) | 614 400 B |
| armeabi-v7a | 509 312 B | 885 064 B | **375 752 B** (367 KB) | 614 400 B |
| x86_64 | 880 760 B | 1 416 328 B | **535 568 B** (523 KB) | 614 400 B |

Pasan. En el *spike* eran entre 262 y 337 KB: allí no estaban los formatos, el puente ni el NFC.

**El APK** (*release*, con la clave de prueba, sobre `ecd9c3a0`): 6 974 807 B, frente a 5 618 246 B de `cff93244`. Crece 1 356 561 B, un 24 %, casi todo por las tres `.so`, que van sin comprimir. El plan no pone tope al APK entero.

## Las medidas

Con la máquina tranquila, sobre `cd0eebb1`; el detalle, en `medidas-parte-2.md`, «Tarea 2.14». Cuántas veces lo que tarda la 2.1.2, por la mediana:

| Operación | Veces |
|---|---|
| Bóveda de 24 MiB, guardar | no vale en x86_64; **1,10** en arm64 |
| Bóveda de 24 MiB, leer | no vale en x86_64; **1,13** en arm64 |
| Abrir la identidad | 0,61 |
| Mensaje de 1 KB, cifrar | 0,83 |
| Mensaje de 1 KB, abrir | **1,33** |
| Archivo de 100 MB para un contacto, cifrar | no vale en x86_64; sin medir en arm64 |
| El mismo, abrir | no vale en x86_64; sin medir en arm64 |

Abrir un mensaje es más lento, unos 0,2 ms, con los rangos solapados. Nada de lo que vale llega a 1,5, salvo «Cifrar archivo» con AES en arm64 (1,61 y 1,75; en la parte 1, 2,3). Pasa el límite de V2, que se apunta y no bloquea (R23-3): la puerta es la del móvil.

**Corrección.** Este informe daba 0,34 y 0,32 para la bóveda, y 0,36 y 0,37 para el archivo de un contacto. Eran ciertos como tiempos, pero engañaban: comparaban el núcleo con el AES de la JVM en frío, y en un móvil ese AES es nativo. El núcleo no hace la bóveda tres veces más rápida; en arm64 tarda un 10 % más. El porqué y las cifras de arm64, en `medidas-parte-2.md`. Falta repetir la tabla de x86_64 con la máquina callada.

## El fallo del oráculo en arm64

En la CI #198, `medidas-arm64` acabó en rojo con «La firma del mensaje no es válida». Lo lanzó **el oráculo** (la `v2.1.2` con Bouncy Castle), 1,2 s después de empezar a abrir una y otra vez un mensaje que ya había abierto bien. **La causa no está confirmada.**

- **Lo que se sabe:** la etiqueta de HPKE casó, así que el mensaje llegó bien. Falló la verificación de Ed25519 del oráculo, o los bytes que se le dieron.
- **Descartado leyendo el código:** hay un solo hilo, la identidad del oráculo guarda y da copias, y nadie la cierra ni borra sus datos.
- **Se reproduce también en x86_64, sin el núcleo** (R1-1 del repaso de la zona 1, que corrige lo que decía aquí). Firmar y comprobar textos solo con el oráculo falla **una vez por proceso**, hacia la vuelta 5 000, si se meten espacios en la firma; un bucle simple no lo enseña. Con la misma JVM para arm64 bajo qemu no salió.
- **Dónde está en x86_64:** en el segundo compilador de la JVM (C2). No es un error de Bouncy Castle: es el código que C2 genera para `verifySignedText` cuando mete dentro el de Bouncy Castle (sin eso, 0 de 12 procesos fallan; repaso final de la zona 1, I-1). Otra función del oráculo podría sufrir lo mismo, y por eso la opción vale para todo el proceso. La JVM es la 21.0.13.1, con AVX-512:

| Opciones | Procesos que fallan |
|---|---|
| Por defecto (dos series) | 13 y 15 de 16 |
| **`-XX:UseAVX=2`** | **0 de 16** |
| `-XX:TieredStopAtLevel=1` (sin C2) | 0 de 16 |
| Sin C2 en `rfc8032` de Bouncy Castle | 14 de 16 |
| Sin C2 en `rfc7748` | 10 de 10 |
| Sin C2 en `verifySignedText` | 0 de 12 |
| La misma serie, por defecto | 4 de 12 |

- **Decidido:** los tests de la JVM, de `app` y de `jvm-check`, van con `-XX:UseAVX=2` en x86_64 y sin C2 en cualquier otra (`gradle/nucleo.gradle.kts`). Las medidas no: falsearía los tiempos, y ahí un fallo del oráculo sigue siendo «SIN MEDIR».
- **En arm64, probable y sin demostrar:** que sea el mismo compilador. AVX-512 no existe allí. Lo decide la sección `diagnostico` de `Medidas.kt`, que solo corre en arm64: repite el mismo mensaje en doce procesos nuevos, unos como siempre y otros sin SVE, sin vectorizar, sin el segundo compilador o sin compilar, y cuenta qué pieza falla.
- **La app no usa esta JVM.** Avisar a OpenJDK es decisión del dueño.
- **Desde ahora**, un fallo del oráculo se escribe, se cuenta al final y deja esa comparación en «SIN MEDIR». **Un fallo del núcleo sigue siendo rojo.** Comprobado rompiendo cada uno a propósito.
- **Qué depende de él:** en arm64, solo las proporciones de estas medidas. Los vectores del núcleo corren allí sin el oráculo, y los tests diferenciales corren en x86_64.

## Límites

- **No es un móvil.** Es una JVM de escritorio en x86_64. arm64 se mide con `medidas-arm64`, a mano.
- La autoprueba usa las funciones del núcleo, no el puente ni Kotlin.
- Los vectores de Ed25519 y HPKE son de sus especificaciones; el del NFC no tiene uno oficial tan corto. Las tablas enteras las comparan los diferenciales de la 2.9.

## Revisión experto-seguridad-cripto

- Los vectores son públicos o inventados: ninguna clave es de nadie (`nucleo/src/pk/autoprueba.rs`).
- La autoprueba comprueba lo que se rechaza, no solo lo que se acepta: una verificación que dijera siempre que sí no la pasa.
- `Identidad::con_claves` (`pk/identidad.rs`) ya no es solo de los tests: la usa la autoprueba. Es `pub(super)`, y el puente no la llama.

## Revisión Ingeniero Móvil Senior

La autoprueba sigue corriendo una vez, al cargar, fuera del hilo principal. No cambia ninguna pantalla ni ningún texto. Si falla uno de los tres casos nuevos, la app se queda en la pantalla de siempre y no toca nada.

## Revisión Doctor Rust PhD

Sin `unsafe` y sin *panic*: los vectores se leen con `hex_de`, que da un error si no miden lo que deben. Solo `pk/hpke.rs` nombra el crate `hpke` (R17-1). `cargo fmt` y `clippy --all-targets --all-features -D warnings`, limpios.

## Textos para el Abogado Digital (revisión final)

Ninguno.
