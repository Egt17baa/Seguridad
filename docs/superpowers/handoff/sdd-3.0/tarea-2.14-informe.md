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
| Bóveda de 24 MiB, guardar | 0,34 |
| Bóveda de 24 MiB, leer | 0,32 |
| Abrir la identidad | 0,61 |
| Mensaje de 1 KB, cifrar | 0,83 |
| Mensaje de 1 KB, abrir | **1,33** |
| Archivo de 100 MB para un contacto, cifrar | 0,36 |
| El mismo, abrir | 0,37 |

Abrir un mensaje es lo único más lento, unos 0,2 ms, con los rangos solapados. Nada llega a 1,5, así que nada va al director.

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
