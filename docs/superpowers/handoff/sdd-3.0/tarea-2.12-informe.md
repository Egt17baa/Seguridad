# 3.0, parte 2, tarea 2.12: los archivos para un contacto en el núcleo

23-12-2026. Rama local `local/parte-2-pk`. Código: `ae34aca0`; la ronda de la 2.9 y la 2.10, aparte, en `840f2e6b`. No cambia el formato. `CaracterizacionTest`, `EfectosDeFlujoTest` y `DatosFijosTest` no se han tocado. Ningún choque con un Ruling.

## Qué hay

- **`pk/archivo.rs`:** crea, abre y cierra el archivo. La clave es la exportación `seguridad-file-key-v1` y no sale de Rust.
- **`formato/flujo.rs`:** el mismo flujo del `.sgenc`. En uno de contacto ningún registro de datos va marcado como último; lo es solo el final. La firma se calcula con lo que pasa por él.
- **El puente:** `contactoNuevoCifrar`, `contactoNuevoAbrir`, `contactoNombre`, `contactoCerrar` y `contactoSoltar`. Los datos van con `flujoLote`, un registro por llamada (R23-1).
- **`FileMessage.kt`:** se quedan los flujos, los tamaños, los textos de los errores y el azar.
- **Bouncy Castle** ya no está en `crypto/pk`. Quedan los cinco archivos que dice el plan, y `FinalLegalReviewTest` comprueba la lista. Los `expect(dead_code)` de la parte han desaparecido.
- **La 2.5:** `c5244140` une `local/parte-2` en `6bac3599`. `a29d77ae` une después su ronda (`d92f0eaf`, un registro por llamada).

## Pruebas

| Criterio | Resultado |
|---|---|
| Los dos archivos guardados, byte a byte, y abiertos | pasa |
| 53 tamaños, con y sin firma y leídos a trozos: con el mismo azar sale lo mismo, y cada lado abre lo del otro | pasa |
| 832 archivos cambiados, cortados, con el final quitado, repetido o de otro archivo: el mismo error y lo mismo escrito | pasa |
| El final marcado antes, o un registro de datos vacío | pasa (Rust y `CaracterizacionTest`) |
| Uno, dos y tres fallos a la vez de la entrada, la salida y los datos: el mismo error y lo mismo escrito que la 2.1.2, sin envolver el del flujo | pasa |
| Uno, dos y tres fallos al azar (entrada, salida, `flush`, un bit y el largo), 900 rondas, con y sin firma: el mismo error, la misma excepción, no una copia, y la misma salida a medias (`unoDosYTresFallos`) | pasa |
| Con la firma cambiada, el final quitado o un fallo de lectura, no queda nada en el temporal | pasa |
| Las 14 claves de orden pequeño: «No se ha podido cifrar el archivo para este contacto», y no se escribe nada | pasa |
| Las 250 encapsulaciones: 14 rechazadas y 236 abiertas con el secreto de la 2.1.2; cortadas, el mismo error | pasa |
| Un `.sgenc` en `contactoNombre` o `contactoCerrar`, y uno de contacto en `flujoNombre`: `ARGUMENTO_INVALIDO` | pasa |
| Un archivo firmado no se cierra nunca sin firma ni con otra identidad | pasa |
| Lo que queda en claro en Kotlin y en Rust se borra, también si falla | pasa |

- **El control de R17-1:** sin el sondeo de X25519 fallan `noSeCifraParaUnaClaveMala` y dos más.
- **El control de R23-1:** si `FileMessage.kt` escribe los registros por pares, al cifrar o al abrir, fallan `unoDosYTresFallos`, `variosFallos` y `loQueSeBorra`.
- **El rojo:** no hay uno propio. Los tests se escribieron con el código delante, y lo que demuestra que miran son las mutaciones. Es un desvío del plan.
- **Mutaciones en Rust** (`archivo.rs`, `flujo.rs`, `hpke.rs` y `jni/pk.rs`): 27. Caen 26 con los tests de Rust o con los de la JVM. La que vivía, el tope del principio en `contactoNuevoAbrir`, tiene ahora su caso en `losArgumentosDelPuente`.
- **Borrados quitados uno a uno**, con los de la ronda de la 2.9 y la 2.10: 10 en Kotlin y 4 en Rust. Caen los 14. También caen quitar el `flush`, no mirar que la identidad esté abierta antes de escribir y las dos de I-3 (escribir la clave antes de comprobar).

## Las suites

- **La suite entera de `:app` y `jvm-check` no han corrido en local** sobre la 2.11 y la 2.12: las pasa la CI al unir los carriles.
- **Dirigidos con Gradle,** sobre la unión con la bóveda (`e84057e0`): 192 tests, 0 fallos. Antes, 508 (los de `crypto.pk`, contactos, caracterización, efectos, datos fijos, inventarios, fuentes y textos), 0 fallos.
- **ARM y 32 bits** (`pk::`, con `840f2e6b`): 38 tests en aarch64, 38 en armv7, los dos con qemu, y 38 con el código `serial`; 0 fallos.
- **Las tres `.so` de *release*:** `comprobar-so.sh` las acepta.
- **Miri de `pk::archivo` y `pk::mensaje`:** no terminado, y no hace falta (I-1).

## La ronda de la revisión (los cuatro Info)

- **I-1:** `pk::archivo` no va a Miri en la CI.
- **I-2:** los tres tests, cada uno visto en rojo al quitar su comprobación: la cabeza de 1 133 bytes en `losArgumentosDelPuente`, `elNombreTieneTope` y `soloLoQueNoEsParaTiPruebaOtraUnion` (de fuente).
- **I-3:** se queda, apuntada en lo que se repasa al subir `hpke`.
- **I-4:** el plan de la 2.12, al día. `variosFallos` y `unoDosYTresFallos` comparan también los bytes leídos. Ejecutados con JUnit, sin Gradle: 38 tests con los de `NucleoFuenteTest`, 0 fallos.

## Desvíos y límites con nombre

- **`contactoNombre`** es una función más que las cuatro del plan. Sin ella no sale el orden de errores de la 2.1.2 entre una encapsulación mala y un archivo cortado.
- **Cerrar la identidad mientras se cifra un archivo firmado** da `IllegalStateException` y el archivo queda sin final; la 2.1.2 lo terminaba. La app no llega: cada operación abre su identidad y la cierra al acabar.
- `streamNonce` ya solo lo usan los tests. Se queda, porque es de `FileCrypto.kt`, del carril A.
- `pk::archivo` no va a Miri en la CI (I-1 de `tarea-2.11-2.12-revision.md`): pasa de 26 minutos y no tiene `unsafe`; lo cubre `--lib flujo`.
- La comprobación de que la semilla efímera se ha gastado (`hpke.rs`, `enviar`) no tiene un test que falle si se quita: con el crate fijado no se alcanza (I-3). Está en la lista de lo que se repasa al subir `hpke`, en la parte 7 del plan general.

## Los tres puntos de B-1 (`tarea-2.5-R23-repaso.md`)

1. **La clase del flujo.** Ya estaba, sin parámetro ni entrada nueva: la guarda el `Flujo` desde que se crea (`De`, `formato/flujo.rs`), `flujoLote` aplica la regla de la suya y `flujoNombre`, `contactoNombre` y `contactoCerrar` dicen cuál esperan. La regla de `.sgenc` es la misma de antes.
2. **El último registro corto.** Ya estaba: en `De::Contacto` va sin marca, no puede estar vacío y deja el flujo en `Paso::Final`, donde solo vale `contactoCerrar` (`registros_cambiados`, `cerrar_a_destiempo`).
3. **Uno, dos y tres fallos.** `variosFallos` cubría la entrada, la salida y los datos, con y sin firma y con la salida exacta, pero no un `flush` que falla ni más de dos a la vez al cifrar. Lo cubre ahora `unoDosYTresFallos`. Siempre un registro por llamada.

El plan de la 2.12 dice ya las tres cosas.

## Revisión experto-seguridad-cripto

Nada se da por bueno hasta `contactoCerrar`, y la firma se saca una sola vez (`Option::take`): después de sacarla no entra nada más ni sale el archivo sin firmar (`pk/archivo.rs`, `por_firmar` y `cerrar`; `cerrar_a_destiempo`). El contexto de Ed25519ph no es el de un `.sgsig`. La firma cubre la cabecera, las dos claves de quien lo recibe, el registro 0 y los datos. El prefijo lo saca Kotlin, y el contador, Rust. Un registro sin autenticar no llega a la salida. Sin primitivas ni crates nuevos.

## Revisión Ingeniero Móvil Senior

`Nucleo.conManejador` suelta siempre el flujo, también con una cancelación; la excepción de la entrada o de la salida sale tal cual. La memoria no crece con el archivo. MASVS-STORAGE: el temporal a medias se borra (`nadaQuedaAMedias`). MASVS-CODE: los tamaños del registro 0 se miran antes de reservar.

## Revisión Doctor Rust PhD

Cinco entradas nuevas en `jni/pk.rs`, con su `SAFETY`; ningún otro `unsafe`. `contactoCerrar` usa las dos tablas una detrás de otra y nunca una dentro de otra. `Firma` vive en `flujo.rs` porque el banco de medidas incluye ese archivo por su ruta. Lo que se reserva pasa por `reservar` (`sin_memoria`).

## Textos para el Abogado Digital (revisión final)

- Con sus literales: la nota de Bouncy Castle en Licencias, el párrafo de los formatos del README y los dos cambios de `docs/PUBLICAR.md`. En el primero de estos he puesto una coma detrás de «en el IETF», porque la frase sigue con «para proteger datos del propio usuario».
- **Para la parte P (R28):** `README.md`, casilla «3.0, parte 1, abrir la bóveda», dice «instalado encima de la 2.1.3», que deja de valer con otro identificador. No la he tocado.
