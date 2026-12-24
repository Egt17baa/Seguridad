# Director, parte 3: R64 (ocho encajes de R55 a R63)

Para guardar en `docs/superpowers/handoff/sdd-3.0/director-parte-3-r64.md`. Mirado sobre el plan en `9e66f4de` y el código de esa rama. Solo lectura: nada compilado ni ejecutado.

**Resumen:** sí a los ocho. Cinco llevan un cambio mío (1, 3, 4, 5 y 6). Los puntos 1, 5 y 6 corrigen huecos de mis literales de R55, R61 y R63. Las tres frases, confirmadas; la tercera, con una condición.

## R64

### 1. Falta memoria al releer tras un mantenimiento: sí, con la lista marcada como vieja

Conservar la lista sin más no basta. El mantenimiento ya ha subido `Estado.revision` (§3.5, «Las tres revisiones»), así que `reemplazarDatosTemporal` daría `CAMBIO_MIENTRAS` en todos los guardados siguientes.

Literal para la 3.13. Sustituye a «si falla tras un mantenimiento, se bloquea sin texto»:

> Si falla tras un mantenimiento, la bóveda sigue abierta con la lista de antes, marcada como vieja, y la operación da su resultado normal, porque está escrita. Quien vaya a calcular sobre una lista vieja la vuelve a leer antes. Si no puede, da el texto de guardar sin memoria, no escribe nada y la bóveda sigue abierta. Una lista vieja nunca llega a `reemplazarDatosTemporal`.

La frase anterior de esa regla pasa a: «Si falta memoria al releerla **tras un cambio del usuario**, el cambio ya está guardado: la sesión se bloquea y sale `GUARDADO`».

Literal de la diferencia 10:

> Hasta la 3.20, si falta memoria al releer la lista tras guardar un cambio del usuario, la bóveda se bloquea con `GUARDADO`. El cambio está guardado. Tras una escritura de mantenimiento, sigue abierta.

Al abrir no hay lista anterior: sigue `VAULT_NO_MEMORY`.

Test `sinMemoriaAlReleerTrasUnMantenimientoSigueAbierta`: sigue abierta, y el cambio siguiente se guarda y conserva el último uso.

### 2. Los sitios y `Cerrando`: sí

Literal para L178:

> Dos bóvedas abiertas como mucho y cuatro sitios en total. Cuentan como abiertas las `Libre`, las `Cerrando` y los números reservados sin bloquear; las `Bloqueada`, no. Abrir solo suelta antes las `Bloqueada` que tengan sesión y el turno libre. Nunca suelta una `Cerrando` ni un número reservado: los suelta su propia operación. El número se reserva con el `mutex` de su bóveda ya tomado.

Siguen después el porqué de que sean dos y la frase de la tercera, como están.

Dos bastan. En una misma bóveda, la segunda operación espera el `mutex`, y `acabar` ya ha pasado la anterior a `Bloqueada`. Entre dos bóvedas, el cambio espera con `awaitIdle()`.

Test `abrirNoSueltaLaQueGuarda`: con una `Cerrando` y su guardado parado, se abre otra, y el guardado de la primera acaba bien.

### 3. `con` y `con_y_termina`: sí, y falta decir cuándo borra

`sesionCambiarMaestra` toma el turno dos veces, antes y después de derivar. Si la primera fuera `con`, un bloqueo temprano perdería la maestra nueva. Si `con_y_termina` borrara siempre al salir, la segunda no encontraría la sesión.

> `con` solo entra con `Libre`; con `Cerrando` o `Bloqueada`, `BLOQUEADA`. `con_y_termina` entra con `Libre` o `Cerrando`. La usan solo `sesionCambiar`, `sesionCambiarMaestra` (en sus dos tomas del turno), `reemplazarDatosTemporal`, `adjuntoNuevoSellar`, `sesionAdjuntos`, `sesionBorrador` y `sesionConfirmar`; un test de fuente fija la lista. Con `Cerrando`, borra la sesión solo cuando la llamada ha entregado los bytes de un borrador; si no, la deja como está. `sesionNuevaCreada` y `sesionNuevaImportada` no usan ninguna de las dos: trabajan sobre el número reservado y miran la marca al guardar la sesión.

Fila L192:

> Un número reservado que aún no tiene sesión | `con` y `con_y_termina` dan `ARGUMENTO_INVALIDO`; con `Cerrando` o `Bloqueada`, `BLOQUEADA`

`bloquearMientrasSeDerivaAlCambiarLaMaestra` añade el bloqueo **antes** de la primera toma del turno.

### 4. `sesionAdjuntos` al importar: sí, y el borrador se entrega antes de tocar nada

Hoy el orden es: comprobar los adjuntos, `beforeReplace()`, `keepAside()`, `moveIn` y `save` (`VaultStore.kt:2041-2078`). Literal para el paso 3 de la 3.13:

> El orden es: `sesionNuevaImportada`; `sesionAdjuntos`, una vez; comprobar los adjuntos; `sesionBorrador`; y después, como hoy, los ajustes, apartar, mover, escribir y confirmar. La lista de `sesionAdjuntos` la guarda Kotlin, y con ella mueve. Si falta memoria en `sesionBorrador`, sale `COPY_NO_MEMORY` y no hay nada que deshacer.

Con un bloqueo a mitad, la clave cae antes de mover los adjuntos, y no después. No cambian los saltos a `io` que cuentan los tests de CR-3 y CR-4 (`InternoTest.kt`, `importarConElArchivoYaEscritoNoSeDeshace` y el siguiente): `sesionBorrador` va en el hilo de la sesión.

### 5. Publicar el estado: sí, y mi literal olvidaba `active()`

El código de hoy también lo mira (`VaultStore.kt:656`). Sin él, importar como bóveda nueva publicaría una que no es la activa.

> **Publicar el estado.** `preparada` pasa a `abierta` bajo `opening` solo si `epoch == since` y `active()`; si no, el estado es `Locked`. Al crear e importar, solo con el borrador confirmado. Al abrir, también si no había nada que escribir (la entrada da 0) o si el mantenimiento se descartó: `disco` es lo leído.

Y una frase más, detrás:

> Quien se bloquea a sí mismo (maestra nueva, la duda, la relectura tras un cambio del usuario) pone `guardando` a nulo y llama a `lock()` en el mismo `synchronized(opening)`: así la marca es `Bloqueada`, nunca `Cerrando`.

### 6. El hilo inyectable: sí, y también en `AppContainer`

Corrige R63. En la app, `compute` es `Dispatchers.Default` y sigue calculando en Kotlin; la sesión tiene sus dos hilos de pila fija. `LeaveDuringNewVaultTest` y `AppContainerVaultsTest` paran `vaultCompute` desde `AppContainer`, así que con el parámetro solo en `VaultStore` dejarían de parar el trabajo de la sesión.

> `VaultStore` recibe `hiloSesion: CoroutineDispatcher = NucleoHilos.sesion` y lo pasa a `SesionBoveda`. `AppContainer` recibe `vaultHiloSesion`, con el mismo valor por defecto, y se lo pasa. En los tests que inyectan `compute` o `vaultCompute`, los dos parámetros reciben el mismo. `SeguridadApp` no pasa ninguno (test de fuente).

Sustituye a la línea de la 3.13 «En los tests, el hilo de la sesión es el `compute` que se inyecta» (se conserva su porqué, el de `VaultStoreTest.kt:342-359`) y al comentario de `SesionBoveda` en la 3.12: «`hilo`: el `hiloSesion` de `VaultStore`».

### 7. `compararNoReserva`: sí

> `compararNoReservaUnBufer`: `enElDisco` lee con `FileInputStream` sobre `trozo`. En la fuente no hay `readBytes`, `readText`, `buffered` ni `copyTo`, y lo que reserva no crece al pasar de un archivo de 1 MiB a uno de 24 MiB.

Si falla al abrir el archivo por falta de memoria, `NO_SE_SABE`, como ya dice R3. **No consta** cuánto reserva abrir un archivo en la JVM ni en ART.

### 8. Las firmas de la 3.11: sí

```rust
pub(crate) fn importar(id: i64, archivo: &[u8], maestra: &[u16], monton: u64, coste: Coste, ahora: i64, etiqueta_nueva: bool, con_adjuntos: bool, detalle: &mut i64) -> Result<(Sesion, Sucesos), Codigo>;
pub(crate) fn preparar(&mut self, c: Cambio, ahora: i64, detalle: &mut i64) -> Result<Option<i64>, Codigo>;
```

> `detalle` solo vale con `COPIA_CON_MALA_FORMA` o `NO_CABE`. El puente lo pone a 0 antes de llamar y lo escribe en `sucesos[5]` o `resultado[1]` antes de lanzar.

## Las tres frases

- **Diferencia 1, confirmada.** Añade, tras «Un cambio del usuario»: «(también cambiar la maestra o importar)». Al importar, con lo que dice R60.
- **Cambiar la maestra (L1040), confirmada.** Es lo que fija hoy `VaultStoreTest.failedChangeMasterKeepsVaultUnlockedAndUnchanged` (:313). En ese caso `masterChanges` no sube. Si además llegó un bloqueo, queda `Locked`.
- **`cadaManejadorSeSuelta` con `soltarLuego()`, confirmada,** con esta condición, que va detrás:

> `soltarLuego()` nunca lanza, tampoco sin memoria: corre dentro de `lock()`, en el hilo principal, y un error ahí dejaría sin bloquear la `preparada`. Se lanza en un ámbito del proceso, no en el de la pantalla ni en el `scope` del `Slot`, que se cancela al borrar la bóveda. Si no se puede lanzar, la clave ya cayó en `bloquear`, y la siguiente apertura suelta el sitio.

## Coste si me equivoco

- **2:** cortar un guardado que el usuario dio por hecho. Es el mayor; lo cubre `abrirNoSueltaLaQueGuarda`.
- **3:** leer datos tras un bloqueo, o perder la maestra nueva. Lo cubren la lista cerrada, `cadaEntradaConNumeroViejo` y el caso añadido.
- **1:** un guardado que falla con su texto y se puede repetir. No se pierde nada.
- **4 a 8:** bajo; se ve al programar, en los tests de hoy.

## Tareas

| Qué | Quién |
|---|---|
| Pegar los literales en §2.2, §3.2, §3.3 y las tareas 3.11 a 3.13 | Autor del plan |
| Repaso corto de lo pegado de R55, R59, R60 y R64, antes de empezar la 3.11 | Revisor del plan |

Nada nuevo espera al director ni al dueño. Las tareas anteriores a la 3.11 no esperan ese repaso.

## Revisiones

- **Revisión experto-seguridad-cripto:** la clave cae al entregar los bytes, ahora antes de mover los adjuntos (`VaultStore.kt:2041-2078`); no se lee nada con `Cerrando` fuera de la lista cerrada. Ninguna primitiva ni formato cambia.
- **Revisión Ingeniero Móvil Senior:** se conserva la puerta `active()` (`VaultStore.kt:656`); `lock()` sigue síncrona y sin poder lanzar; los tests que paran `vaultCompute` siguen valiendo (`AppContainer.kt:152-153, 438`).
- **Revisión Doctor Rust PhD:** `con_y_termina` distingue entregar de soltar el turno; `detalle` es un parámetro de salida, sin reserva. Sin `unsafe` nuevo.

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo.

## Para `progress.md`

- **Ruling R64 (24-12-2026):** encajes de R55 a R63 (`director-parte-3-r64.md`). Sin memoria al releer tras un mantenimiento, sigue abierta con la lista marcada como vieja, que se relee antes del siguiente cambio. `Cerrando` cuenta como abierta y abrir otra nunca la suelta. `con_y_termina` borra solo al entregar los bytes. Al importar, el borrador se entrega tras comprobar los adjuntos y antes de tocar nada. Publicar exige también `active()`. El hilo de la sesión es un parámetro propio en `VaultStore` y en `AppContainer` (corrige R63). `compararNoReservaUnBufer`. `detalle` sale en las firmas de la 3.11. `soltarLuego()` nunca lanza. Antes de la 3.11, repaso corto del revisor de lo pegado de R55, R59, R60 y R64.
