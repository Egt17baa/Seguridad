# Informe: tarea 3.12, segunda mitad (la sesión por el puente)

Árbol `/home/user/clavero-parte-3`, rama `local/parte-3-12b`, encima de `8f8f6962`. Sin subir.

- `51861e25`: las entradas, en Rust.
- `eb59eea0`: el lado de Kotlin, los guardianes y las medidas de la pila.
- `2badf64a` y `7dafecaa`: arreglos de los tests y de la prueba de ART.
- El siguiente: un test sin carrera, las medidas, el plan y este informe.

**Resultado:** hecha, sin conectar: `VaultStore.kt` no cambia (es la 3.13). Las 23 entradas están y pasan en la JVM. **La `ZONA` sigue en 104 KiB,** con los mismos 261 bytes de margen. **Decisión pendiente:** `sesionCambiar` solo admite dos de sus cambios (abajo, 1). Faltan ART y arm64 real.

## Qué cambia

| Dónde | Qué |
|---|---|
| `nucleo/src/jni/sesion.rs:36` | la única tabla de sesiones y las 23 entradas, cada una con `entrada` como único cuerpo |
| … `:93`, `:536` | el array de lo sellado y `resultado`, dentro del turno; si algo falla, no queda borrador (R90) |
| … `:104` | el array de lo leído, fuera, desde memoria que se borra; después se mira la marca y, si ya no vale, se pone a cero (R90) |
| … `:39`, `:43` | los topes, antes de reservar: 40 MiB de archivo, 512 KiB de datos de un cambio y 24 MiB + 4 KiB de lista |
| `nucleo/src/boveda/sesion.rs:1022` | `meter_abierta`: lo que se abre no entra con `Cerrando`, porque abrir no es un guardado |
| `nucleo/src/boveda/json_escribir.rs:33` | la lista para Kotlin, con los sustitutos sueltos como `\uXXXX`, para que vuelvan iguales |
| `nucleo/src/pila.rs:49` | `SinSecreto` admite también `JCharArray` y `JLongArray` |
| `vault/SesionBoveda.kt:27`, `:47`, `:77` | `usar` borra lo devuelto si se cancela; `soltarLuego` tiene una cola que no reserva; `reservar` la vacía antes de pedir número |
| `nucleo/NucleoHilos.kt:17` | dos hilos propios, con 1 MiB de pila |
| `NucleoFuenteTest.kt:460`, `:522` | la sesión solo se llama en sus hilos, salvo `sesionBloquear`; los turnos y los arrays, donde manda R90 |
| `scripts/nucleo/pila-entradas.sh:17` | `sesionBloquear`, la sexta que no borra, con su motivo |

## Pruebas

| Qué | Salida |
|---|---|
| `fmt`, los dos `clippy` con `pedantic`, y `cargo test`, normal y con las cuatro *features* | 0 las ocho; «pasan 1865 fallan 0» |
| `cargo test --release --test pila`, solo x86_64 | salida 0; «tras borrar, 0 fallos»; «no cabe», 0 veces |
| `comprobar-so.sh`, las tres ABI | OK |
| `comprobar-pila-so.sh`, las tres ABI | OK: 66 entradas, 60 borran y 6 no, y el mismo `.text` (1 173 912, 916 596 y 1 503 619 bytes). Ninguna pareja nueva en `fundidas` |
| `pila-puente.sh`, las tres ABI | salida 0; «no cabe», 0; lo más hondo, 70 432, 69 264 y 70 608 |
| `PilaDelPuente` en la JVM, con CheckJNI y sin él | `FIN` y la puerta sin quejas; lo más hondo, 70 736. De la sesión, lo que más, 23 144 |
| `AlSoltar` y `al_soltar` en las tres `.so` de *release* y en las compiladas con símbolos | 0 veces |
| `SesionBovedaTest` | 14 tests, 0 fallos; también en `jvm-check`. 60 pasadas seguidas de la clase y 1000 de `cancelarNadaMasReservar`, 0 fallos |
| `NucleoFuenteTest` 38, `CryptoInventarioTest` 14, `BorradosTest` 3, `NucleoCargaTest` 6, `LimiteDelNucleoTest` 3, `BloqueTest` 6, `SesionDiferencialTest` 14 | 0 fallos |
| `EntradasDelPuenteTest` (pruebaAbort) 6, `JuicioTest` (canario) 16 | 0 fallos |
| `app.seguridad.tools.*`, con este informe escrito | `BUILD SUCCESSFUL`; con `SesionBovedaTest`, 760 tests, 0 fallos |
| `check-cabeceras.sh` | sin faltas |

**Sin ejecutar:** ART (`pila.sh`, `EntradasDelPuente` y el canario), arm64 real y el coste de `borrar_pila` allí, Miri, `pila.rs` por software y en arm64 y armv7, la batería entera, el resto de `jvm-check` y la CI.

## Rojos vistos

**El orden no fue siempre el de TDD:** buena parte del código se escribió antes que su test o a la vez. Lo que demuestra que cada test caza algo son estos mutantes, hechos en una copia:

| Cambio | Lo que falla |
|---|---|
| no poner a cero el array | `bloquearAlCrearElArrayLoBorra`: «lo que queda sin borrar», 8 |
| no mirar la marca al final | el mismo: sale `null` y no `BLOQUEADA` |
| el array de lo sellado, fuera del turno | `sinMemoriaAlEntregarElBorrador` y `bloquearEnCadaPuntoDeUnGuardado` |
| abrir como si fuera un guardado | `bloquearMientrasSeAbre` |
| `sesionSellar` con `Cerrando` | `cadaEntradaConNumeroViejo` |
| `sesionAdjuntos` con `Cerrando` y algo confirmado (D-6) | `loQuePasaMientrasSeCierra` y `bloquearAlCrearElArrayLoBorra`. Quitando solo la primera de sus dos comprobaciones no falla nada: la segunda la cubre |
| `sesionDescartar` no hace nada | siete tests, con `cancelarEntreCambiarYEscribir` |
| `usar` no borra lo devuelto | `cancelarBorraLoDevuelto`: quedan 32 bytes |
| `reservar` cancelada no suelta el número | `cancelarNadaMasReservar` |
| `reservar` no vacía la cola | `soltarLuegoSinPoderLanzar` |
| `soltarLuego` deja salir el error | el mismo: `OutOfMemoryError` |
| `usar` en el hilo de quien llama | `elHiloPrincipalNoLlamaAlNucleo`: «main» |
| `bloquear` espera en el hilo del núcleo | seis, con `elHiloPrincipalNoLlamaAlNucleo` |

Los guardianes de fuente llevan sus propios casos malos dentro del test.

## Decisiones pendientes

1. **`sesionCambiar` solo hace `A_LA_PAPELERA` (4) y `USADA` (11)** (`nucleo/src/jni/sesion.rs:641`); los demás dan `ARGUMENTO_INVALIDO`. El plan no fija cómo van los datos de cada uno y los lleva a la 3.17. El formato de estos dos (un bloque con un id por parte) también es elección mía: hay que confirmarlo.
2. **`SinSecreto` crece con dos tipos** (R71 la da cerrada). Lo piden las firmas del plan, y son referencias de Java, como `JByteArray`. Que lo confirme quien revise.

## Riesgos y lo que necesita la 3.13

- **`derivar` entrega su resultado aunque se cancele,** porque así lo hace `KdfLock.derive`: quien llama tiene que borrarlo. `cancelarBorraLoDevuelto` lo deja fijado.
- **El margen de la `ZONA` es el de antes:** si ART baja 262 bytes más que la JVM, toca 108 KiB.
- `reemplazarDatosTemporal` rechaza más de 24 MiB + 4 KiB con `DEMASIADO_GRANDE`, antes de mirar los límites: la 3.13 tiene que dar ahí el texto de siempre.
- `sesionNuevaCreada` no dice qué límite falla; solo puede ser el 13, el del nombre.
- `Nucleo.conSuLimite` ya se prueba con un `NO_CABE` de verdad, pero en la app nadie la llama aún.

## Plan

Marcado el paso 1, y D-6. Sin marcar: el 2, porque la señal natural con la glibc de la CI no la he visto; el 3, por la cifra de arm64; y el 4, que espera a las dos.

## Evidencias por especialista

**Revisión experto-seguridad-cripto.** Sin cambios de formato, parámetros ni dependencias (`Cargo.toml` y `Cargo.lock`, iguales). Lo que entra tiene tope antes de reservar (`jni/sesion.rs:39`). Un bloqueo a mitad no da un resultado tardío: probado antes de cada reserva de cuatro guardados y de las dos formas de abrir. La clave solo sale por `sesionCopiaClave`, para la huella.

**Revisión Doctor Rust PhD.** Ningún `unsafe` nuevo fuera del registro de los métodos, cada uno con su `SAFETY`. Los arrays de lo leído se crean sin el turno tomado; ningún `soltar` dentro de un `con` (`NucleoFuenteTest.kt:522`).

**Revisión Ingeniero Móvil Senior.** En el hilo principal solo `sesionBloquear`, que ni espera ni borra la pila. `soltarLuego` va en un ámbito del proceso y no lanza ni sin memoria (`SesionBoveda.kt:47`).
