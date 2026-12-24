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

---

# Director, parte 3: R64, segunda parte (D-1 a D-7)

Para añadir al final de `docs/superpowers/handoff/sdd-3.0/director-parte-3-r64.md`. Responde a `repaso-corto-r55.md`. Comprobado en el código de `/home/user/clavero-parte-3` y en la etiqueta `v2.1.3`. Solo lectura: nada compilado ni ejecutado. VS = `VaultStore.kt`, AC = `AppContainer.kt`.

## Resumen

- **Los siete defectos son ciertos.** D-1, D-2, D-6 y D-7 se corrigen como propone el repaso. En D-3, D-4 y D-5 cambio algo.
- **D-3 pasa hoy, también en la 2.1.3.** Va en la **3.2**, como primer *commit*, porque esa tarea añade frases que lo empeoran. No pide una versión 2.x.
- **D-5:** en la duda se desactiva la huella y **no** se ofrece A6.
- **No hace falta otra pasada de papel.**

## D-1. Una sola función de publicar: sí

Hoy solo un sitio pone `Unlocked` (VS:674), detrás de `epoch` y `active()` (VS:656). Sustituye en la §3.2 a «Publicar el estado» (también al literal del punto 5 de R64) y al punto de la `abierta` de antes:

```kotlin
/** El único sitio que pone Unlocked: abrir, crear, importar y guardar. Con el mutex. Falso: queda Locked. */
private fun publicar(s: SesionBoveda, datos: VaultData?, since: Int): Boolean = synchronized(opening) {
    val puede = datos != null && epoch == since && active() && (s === preparada || s === abierta)
    val estado = if (puede) VaultState.Unlocked(datos!!) else VaultState.Locked
    if (puede) { lastUse = elapsed(); onClockSeen(now()) }        // lo que puede fallar, antes de mover nada
    if (!puede || abierta !== s) {
        abierta?.let { it.bloquear(guarda = false); it.soltarLuego() }   // la de antes, o esta si no puede seguir abierta
        abierta = null
    }
    if (puede) { abierta = s; if (preparada === s) preparada = null }
    _state.value = estado
    puede
}
```

> - Al crear e importar se llama solo con el borrador confirmado. Al abrir, también si no había nada que escribir o si el mantenimiento se descartó. Al guardar, después de releer. `datos` es nulo si la bóveda se bloqueó antes de releer: `BLOQUEADA` ahí no es un error, el cambio está guardado y la operación da su resultado normal.
> - La cabecera a la vista pasa a ser la de lo escrito **antes** de publicar, también si queda `Locked`, como hoy (VS:650).
> - La lista cuenta como vieja (R64, punto 1) desde `sesionConfirmar` hasta que `publicar` la cambia.
> - Al abrir, `active()` se mira además antes de empezar, al volver de `sesionNuevaMaestra` o `sesionNuevaClave` y justo antes de escribir el mantenimiento. Si no es la activa: no se escribe nada, no baja la marca del reloj, queda `Locked` y no sale ningún error. Con la huella tampoco sale `StaleBiometricKey`, que desactivaría la de una bóveda que ya no se ve. `ActiveGateTest` no cambia.

En la 3.13, «cambiar el estado» pasa a ser «`publicar`».

**Tests:** `soloPublicarPoneUnlocked` (de fuente), `bloquearEntreReleerYPublicarNoReabre` e `importarComoNuevaNoSeAbreHastaSerLaActiva`. `LeaveDuringNewVaultTest` sigue igual.

## D-2. La clave, tras confirmar: sí

> Justo después de `sesionConfirmar` y antes de releer:
> ```kotlin
> private fun confirmado(s: SesionBoveda, since: Int) = synchronized(opening) {
>     if (guardando === s) guardando = null
>     if (epoch != since) s.bloquear(guarda = false)
> }
> ```

Fila nueva en la tabla de la §3.2:

> Bloqueo después de confirmar, mientras se relee o se recogen adjuntos | `Bloqueada`: la clave cae ahí mismo. `guardando` ya es nulo

**Test:** `bloquearTrasConfirmarBorraLaClaveEnElActo`, con la relectura parada y con la recolección parada.

## D-3. Una bóveda nueva ya escrita no se borra: sí al importar, no al crear

**Pasa hoy.** `importAsNewVault` escribe la copia y después llama a `store.unlock(master)` (AC:659-660). Si ahí falta memoria, sale `VAULT_NO_MEMORY`: «La bóveda sigue guardada…» (`Vault.kt:280`). `newVaultLocked` la borra (AC:737-739) y `copyFailureText` deja pasar ese texto. En la 2.1.3 es igual (AC:732-734, VS:631-633, `Vault.kt:291`).

**Alcance.** Hace falta quedarse sin memoria justo al abrir lo que se acaba de leer. La app no toca la copia del usuario. El daño llega si, creyendo el texto, borra su copia.

**Una 2.x:** no la pide. El dueño ya decidió no sacar la 2.1.4. Si sale un arreglo urgente por otro motivo, este entra con él.

**Dónde.** En la 3.2, antes que `GUARDADO` y `NO_SE_SABE`, que `replace` empieza a dar en esa tarea. Se añaden `AppContainer.kt` y `AppContainerVaultsTest.kt` a sus archivos, y `enum class Escrito` se adelanta a la 3.2.

```kotlin
// VaultStore: solo lo escribe `replace`; solo lo lee AppContainer.newVaultLocked
@Volatile internal var importada: Escrito = Escrito.NO
    private set

// AppContainer.newVaultLocked; `conserva` es cierto solo desde importAsNewVault
} catch (e: Throwable) {
    withContext(NonCancellable) {
        if (conserva && store.importada != Escrito.NO) quedaCerrada(store, previous, leavesAtStart) else dropVault(info.id, previous)
    }
    throw e
}

/** Escrita, o no se sabe: no se borra. En la lista y cerrada; si el cambio no llegó a hacerse, sigue la de antes. */
private suspend fun quedaCerrada(store: VaultStore, previous: String, leavesAtStart: Int) {
    store.lock(if (leaves.get() != leavesAtStart) LockReason.LEFT_APP else LockReason.MANUAL)
    if (_activeVault.value !== store) try { switchTo(previous) } catch (e: Exception) { /* como en dropVault */ }
}
```

> `replace` pone `NO` al entrar, `NO_SE_SABE` con `empieza` y `SI` con `written`. Una `Exception` de `save` sin `written` vuelve a `NO`: el movimiento es lo último que puede fallar (`AtomicFile.kt`). Desde la 3.13, el valor es el que da `save`.

**Crear se deshace como hoy, en los tres casos.** La bóveda está vacía, `create` da `KDF_NO_MEMORY_NOW`, que pide repetir y no dice que esté guardada, y conservarla dejaría dos.

**Tests**, en `AppContainerVaultsTest`:

| Test | Qué exige |
|---|---|
| `importarComoNuevaSinMemoriaAlAbrirSeQuedaCerrada` (rojo hoy) | `VAULT_NO_MEMORY`; en la lista, activa y `Locked`; después abre con su maestra y su adjunto se abre |
| `importarComoNuevaEnLaDudaSeQueda` | En la lista y `Locked`; la de antes sigue activa y abierta |
| `importarComoNuevaConElDiscoLlenoNoDejaNada` | Como hoy |
| `crearUnaNuevaQueFallaNoDejaNada` | Como hoy |

`AppContainer` no recibe hoy un `writeFile`. Si los tests lo necesitan, entra como parámetro solo para ellos.

**Límite hasta la 3.13:** en la duda, `putBack` sigue quitando los adjuntos (CR-6). No se publica nada entre las dos tareas.

## D-4. El `NO` falso: sí, pero con `Files.notExists`

El defecto es cierto. No uso `Files.newInputStream`: lee por un canal y puede pedir otro búfer, y R64 (punto 7) exige `FileInputStream`. `Files.notExists` da cierto solo cuando consta que el archivo no está; si no se puede saber, da falso. Eso es su documentación, no una prueba mía.

> `enElDisco(bytes, trozo, habia)`; `habia` dice si antes de escribir había bóveda (`cabecera != null`). Compara solo lo leído en cada vuelta.
> - Igual de principio a fin: `SI`.
> - Se lee y es distinto: `NO`.
> - `FileNotFoundException`, con `habia` falso y `Files.notExists(file.toPath())` cierto: `NO`.
> - Cualquier otro caso, también un fallo de `notExists`: `NO_SE_SABE`. Si había bóveda, que falte el archivo es `NO_SE_SABE`: el movimiento nunca lo deja sin ninguno.

Sustituye en R3 a «No hay archivo, o no es igual de principio a fin: `NO`».

**Test:** `noPoderAbrirloNoEsQueNoEste`: un directorio en su sitio, y que falte con `habia` cierto. Los dos dan `NO_SE_SABE`.

## D-5. Cambiar la maestra

**Con `SI`: sí.** Se sabe que está escrita, así que ha ido bien. Es la regla de CR-3 al importar (VS:2077-2081).

**En la duda: huella fuera y A6 no.** El diálogo se titula «Contraseña maestra cambiada» y dice que las copias de antes se abren con la contraseña anterior (`ToolTexts.kt:499-500`). En la duda puede ser falso.

Fila de la tabla de la §3.3:

> Cambiar la maestra | `NO`: abierta con la de antes | `SI`: termina como si nada hubiera fallado. `Locked`, `masterChanges` sube y `changeMaster` da `true`; la pantalla desactiva la huella y ofrece A6 | `NO_SE_SABE`: `Locked` sin cabecera, `masterChanges` sube y sale `NO_SE_SABE`. La pantalla desactiva la huella y no ofrece A6

> `VaultBackup.kt` lee `store.masterChanges` antes de llamar. Si sale un error y ha subido, desactiva la huella; si no puede, sigue.

**Riesgo con nombre:** si la maestra sí cambió, las copias listadas siguen con la anterior hasta que la rotación las quite o el usuario vuelva a cambiarla, que ofrece A6 con todas las listadas.

**Tests:** `cambiarLaMaestraYaEscritaDaTrue` y `enLaDudaAlCambiarLaMaestraSeDesactivaLaHuella`.

## D-6. `sesionAdjuntos` con `Cerrando`: sí

Para la §3.2, la §3.5 y la 3.11:

> `sesionAdjuntos`, con `Cerrando`, solo si `disco` está vacío (crear e importar, R5); si no, `BLOQUEADA`. Se mira con el turno tomado, antes de copiar nada, y otra vez al acabar. Quien recoge adjuntos nunca lee `BLOQUEADA` como «ningún id vivo»: no recoge nada.

`cadaEntradaConNumeroViejo` añade ese caso.

## D-7. Los dos detalles: sí

- **La `abierta` antigua:** resuelto en `publicar`, en el mismo `synchronized`.
- **La cabecera:**

> En la duda al importar o al cambiar la maestra queda siempre sin cabecera, también si había bóveda. Se anula **después** de `lock()`, en el mismo `synchronized(opening)`, porque `lock()` solo cambia el estado si la hay; después, `Locked` se pone siempre. En la duda de un cambio normal se conserva: la sal, el coste y la clave son los mismos en los dos archivos posibles, y la huella sigue valiendo.

En el paso 3 de la 3.13, «(sin cabecera, si no había bóveda)» pasa a «sin cabecera».

## Qué puede empezar

| Tarea | Condición |
|---|---|
| 3.2 | Con D-3 como primer *commit*. Si ya está empezada, entra antes de su revisión |
| 3.11 | Con los puntos 2, 3 y 8 de R64 y D-6 pegados |
| 3.12 | Con los puntos 2, 3 y 6 de R64 pegados |
| 3.13 | Con D-1, D-2, D-4, D-5 y D-7 pegados, y la 3.2 cerrada |

**Sin otra pasada de papel.** Basta con que el autor pegue estos literales tal cual. A cambio, la revisión de la 3.13, que ya es completa y sola, lleva una tabla con D-1 a D-7: su test, y que falla si se quita el arreglo. Si al programar un literal no encaja, vuelve al director solo ese punto.

## Coste si me equivoco

- **D-1 y D-2:** una bóveda abierta tras salir de la app, o la clave viva unos instantes. Lo cubren sus tests.
- **D-3:** una bóveda de más en la lista, que el usuario puede borrar. Lo contrario es perder una importada.
- **D-4:** un bloqueo de más.
- **D-5:** copias con la contraseña anterior sin aviso, en un caso muy raro.

## No comprobado

- `Files.notExists` y `FileInputStream` en ART, sin descriptores o sin memoria.
- Si la 3.2 ya está empezada.
- He leído los tests de `AppContainerVaultsTest` por su nombre y dos enteros. No he visto ninguno que exija borrar una bóveda ya escrita. Si aparece, su cambio vuelve a mí.

## Revisiones

- **Revisión experto-seguridad-cripto:** un solo sitio publica, con las condiciones de VS:656. La clave cae al bloquear también después de confirmar (VS:1094). Con `Cerrando`, ningún guardado normal lee datos en claro.
- **Revisión Ingeniero Móvil Senior:** en `publicar`, lo que puede fallar va antes de mover nada; `InternoTest.importarQueFallaAlAbrirQuedaBloqueadaConLaImportada` sigue valiendo, con el `lock()` de CR-5. D-3 usa el mismo camino de vuelta que `dropVault` (AC:762-780).
- **Revisión Doctor Rust PhD:** solo D-6 toca Rust, y es una condición con el turno tomado. Sin `unsafe` nuevo.

## Textos para el Abogado Digital (revisión final)

Ningún texto nuevo. Para su revisión: `VAULT_NO_MEMORY` dice «La bóveda sigue guardada», y no es cierto al importar como bóveda nueva hasta que entre D-3 (3.2).

## Para `progress.md`

En la línea de R64, la última frase («Antes de la 3.11, repaso corto…») se sustituye por: «El repaso corto está hecho; sus siete defectos, en la segunda parte de R64».

- **Ruling R64, segunda parte (24-12-2026):** D-1 a D-7 de `repaso-corto-r55.md`, ciertos los siete. Una sola función `publicar`, bajo `opening`, con `epoch`, `active()` y la `abierta` antigua soltada en el mismo paso. `guardando` se limpia al confirmar. **D-3 pasa hoy, también en la 2.1.3:** importar como bóveda nueva y quedarse sin memoria al abrirla la borra y dice que sigue guardada. Se arregla en la 3.2, primer *commit*, sin versión 2.x; crear se deshace como hoy. `enElDisco` da `NO` sin archivo solo con `Files.notExists` y si antes no había bóveda. Cambiar la maestra ya escrita da `true`; en la duda se desactiva la huella y no se ofrece A6 (riesgo con nombre). `sesionAdjuntos` en `Cerrando`, solo con `disco` vacío. En la duda al importar o al cambiar la maestra, siempre sin cabecera. La 3.11 y la 3.12 empiezan con sus literales pegados; la 3.13, con los suyos y la 3.2 cerrada. Sin otra pasada de papel: la revisión de la 3.13 lleva la tabla D-1 a D-7 con su test.

---

# Director, parte 3: R64, dos encajes finales

Mirado sobre el plan en `c973851b` y el código. Solo lectura, nada ejecutado.

## 1. D-3 en la 3.2: sí

Con esto **se lee al abrir, sin reiniciar**. La fila «`unlockLocked`, sin cabecera» de la 3.1 vuelve a leer el disco: con `Hay` sigue con ella y con `NoHay` pasa a `NoVault`. `load()` no estorba, porque solo lee en `Loading` (`VaultStore.kt:489`), y `lock()` sin cabecera deja el `Locked` como está.

Literal, en la 3.2:

> En `replace`, si la importación falla en la duda y no había cabecera, el estado pasa a `Locked` sin cabecera:
> ```kotlin
> if (importada == Escrito.NO_SE_SABE && vault == null) synchronized(opening) { _state.value = VaultState.Locked }
> ```
> Vale también al importar en «Crea tu bóveda». Con `NO`, el estado no cambia. Si había cabecera, tampoco, hasta la 3.13.

- `importarComoNuevaEnLaDudaSeQueda` prueba los dos casos **sin reiniciar**. Con el archivo escrito, abre con su maestra. Sin él, abrir da `NoVault`, y el hueco se puede borrar.
- Ese test no exige los adjuntos hasta la 3.13 (CR-6).
- `InternoTest:437` no cambia: falla antes de `empieza`, así que es `NO` y sigue `NoVault`.

## 2. `sesionConfirmar`: sí, con dos precisiones

Con `Libre` hay que confirmar de verdad. Además, el sitio no puede soltarse antes de confirmar. Eso puede pasar si se bloquea la abierta mientras escribe y a la vez se importa otra como nueva: son dos `mutex` distintos.

Literal, en la §3.2:

> El número entregado se guarda en el sitio, no en la sesión. `sesionConfirmar` lo mira bajo el cerrojo de la tabla, y otra vez al tomar el turno. Si es el entregado y la marca no es `Libre`, va bien y no hace nada, aunque la sesión ya no exista. Con `Libre`, confirma.

En L178, la frase de soltar pasa a:

> Abrir solo suelta antes las `Bloqueada` que tengan sesión, el turno libre y ningún número entregado sin confirmar.

Test en la 3.11: `abrir_otra_no_pierde_lo_entregado`. Con una `Bloqueada` y sus bytes entregados, se abre otra, y confirmar la primera va bien.

## Los dos ajustes: confirmados

- **`habia = cabecera != null` en la llamada de `save`:** sí. La cabecera solo cambia con el `mutex` tomado y después de `save`, así que en ese punto sigue siendo la de antes de escribir.
- **`ui/screens/VaultBackup.kt` en los archivos de la 3.13:** sí.

No queda nada más del director. La 3.2, la 3.11 y la 3.12 pueden empezar con esto pegado.

## Para `progress.md`

- **R64, encajes finales (24-12-2026):** al importar en la duda y sin cabecera, `replace` deja `Locked` sin cabecera ya en la 3.2, y abrir vuelve a leer el disco sin reiniciar. `sesionConfirmar` del número entregado va bien con cualquier marca; ese número vive en el sitio, y abrir otra bóveda no lo suelta hasta confirmarlo. Confirmados `habia = cabecera != null` y `VaultBackup.kt` en la 3.13.
