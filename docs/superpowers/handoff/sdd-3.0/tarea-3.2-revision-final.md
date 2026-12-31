# Última revisión de la 3.2 (`9df9fb3e`)

## Veredicto: SE UNE CON ARREGLOS
C1 a C5 hacen lo que pide R88, y los tres casos de H-1 quedan cerrados. No hay ningún defecto que haga perder datos. Pido tres cosas pequeñas:
- **V-1:** una línea en el `catch` de `switchTo`.
- **T-1:** un test que falta, porque la rama de C3 para `OutOfMemoryError` no la prueba nadie.
- **T-2 y D-1:** dos aserciones y un comentario.

Solo he leído; no he ejecutado nada. AC = `/home/user/clavero-parte-3/app/src/main/java/app/seguridad/AppContainer.kt`, VS = `vault/VaultStore.kt`, TV = `/home/user/clavero-parte-3/app/src/test/java/app/seguridad/AppContainerVaultsTest.kt`.

## 1. `switchTo` (C1 y H-1)

**Finales de la tabla del repaso**

| Final | Ahora |
|---|---|
| Caso 1: la nueva en pantalla y la vuelta falla a medias | AC:623 devuelve `activeId` a la nueva. El segundo intento ya no sale en AC:597. Si también falla, queda la nueva, cerrada, en la lista y activa |
| Caso 2: el cambio a la nueva queda a medias | `activeId` vuelve a la de antes en el acto. `dropVault` no tiene a dónde volver y borra la nueva. La de antes se abre |
| Caso 3: `quedaCerrada` | Lo mismo |
| Fallo antes de poner `activeId` | Sin cambios: coherente |
| Fallo al avisar de `_activeVault` (AC:619), con el valor ya puesto | Se lee `_activeVault.value.id`, así que `activeId` queda en la nueva: coherente |

**¿Puede `lockEpoch` bajar o repetirse? No.**
- La que se deja es siempre la mostrada (AC:598), así que AC:617 suma sobre la cuenta que se veía, más 1.
- Un cambio fallido antes de AC:616 no toca la base. Solo cuenta el bloqueo de la vieja, si lo hubo.
- Con `id` igual a la mostrada también sube 1.
- El lector y el escritor comparten `epochLock`.

**Quién lee `activeId` entre el fallo y su vuelta atrás**
- **`active()` (AC:475).** Con la vieja, un desbloqueo no hace nada. Con la nueva, ver V-1.
- **`mayFillEmptySlot` (AC:710).** Lee el id una vez; no encuentro un camino que permita de más.
- **`newVaultLocked` (AC:753).** Lee sin `switching`. En la app no coincide con otro cambio: todos pasan por `launchVaultsAction`, de uno en uno.
- **`onMasterChanged` (AC:1066).** No abre el diálogo y lo dice con el aviso.
- **`masterChanged` (AC:1049, 1053).** Solo si no hay `masterChangedSlot`.
- **`destroyActive` (AC:824).** Lleva `switching`: no puede coincidir.
- **`activeVaultId`.** En la app no lo lee nadie más.

**V-1. Baja (teórica). Entre AC:606 y AC:619 la puerta deja abrir la nueva, que aún no es la visible.**
- **Precondición, todo a la vez:**
  - un desbloqueo tardío de esa bóveda (por ejemplo, una huella que contesta tarde) entra en esa ventana;
  - después el cambio falla por memoria, antes de AC:619.
- **Efecto:** `activeId` vuelve a la visible, pero la otra queda abierta, con su clave en memoria. `lockOnLeave` (AC:264) y `lockIfIdle` (AC:269) solo actúan sobre la visible. Al elegirla después, saldría ya abierta.
- **No es una regresión:** sin C1, la puerta de la otra quedaba abierta sin límite.
- **Arreglo mínimo,** tras AC:623 y en este orden: `if (_activeVault.value !== next.store) alDeshacer { next.store.lock() }`.
  - Solo corre en el `catch`.
  - No afecta a `lockEpoch`, porque `epochFrom` se relee en el siguiente cambio.
  - Con `activeId` ya devuelto, un desbloqueo que termine después ve cerrada la puerta (VS:649).

## 2. C2: correcto
- AC:764 es lo primero del `catch`, fuera del `withContext`, sin suspender y con el motivo bien calculado.
- El camino normal no cambia: solo se llega ahí con un fallo.
- Los bloqueos posteriores (AC:613, 839, 842) no pisan el motivo, porque VS:1005 solo lo escribe si estaba abierta.
- Sobre una nueva que nunca se abrió, `lock()` solo sube su cuenta.

## 3. C3: correcto, ninguna excepción se traga
- **Pasan tal cual:** todo si `importada` es `NO`; `CryptoFailure`; `CancellationException`; y un `Error` que no sea de memoria.
- **Se traducen:** las demás `Exception` y `OutOfMemoryError`, a `GUARDADO` o `NO_SE_SABE`.
- `copyFailureText` (`vault/BackupCheckTexts.kt:144`) deja pasar las dos frases, así que llegan a la pantalla.
- `importada` se lee tras cerrar y antes de deshacer: correcto.

## 4. C4: el hueco es real; se acepta como límite
- Si falla la entrada de AC:997, el `finally` de AC:1011 no llega a existir y `vaultsBusy` se queda en verdadero.
- **En la app no se nota.** El único que llama es `launchVaultsAction` (AC:1024-1028), en `appScope`. Ese `Error` va a `backgroundFailure` (AC:101-103), que lo pasa al manejador del hilo, y la app se cierra, como antes de C4. Al reabrir, la marca es nueva. `runVaultsAction` solo la usan los tests.
- **No recomiendo arreglarlo:**
  - Un `catch` por fuera también recogería fallos posteriores al `finally` (AC:1015-1020). Podría borrar la marca de otra acción ya empezada y decir «inténtalo otra vez» de algo ya hecho.
  - Hacerlo bien pide una marca de «ya entró», y aun así quedaría ese otro tramo.
- **D-1, comentarios:**
  - El KDoc de AC:985-990 aún dice que todo lo demás da `VAULT_FAILED`. Hay que añadir `KDF_NO_MEMORY_NOW` y este límite.
  - En `progress.md`, «`runMarked` ya no deja salir la falta de memoria» debe decir «dentro de la acción».

## 5. C5: correcto
- Los bytes se apuntan dentro de `io` (VS:1570). El `finally` (VS:1581) cubre la cancelación al volver, los límites, el bloqueo, el fallo al guardar y el éxito.
- No se borran antes de usarse: `attachments.add` corre dentro de `modifyData`, que termina antes del `finally`.
- Lo intermedio lo borran `readAtMost` (`core/Streams.kt:36-38`) y `Attachments.read` si pasa del tope.

## 6. Tests

| Se quita | ¿Cae? |
|---|---|
| Condición de AC:597 o `slot(shown)` | Sí, `unCambioCortadoSePuedeRepetir`, en los dos sentidos |
| El `catch` de `switchTo` | Sí, `unCambioQueFallaAMediasNoDejaActivaLaBorrada` |
| `repeat(2)` en `quedaCerrada` | Sí, `importarSinMemoriaNiParaCerrarlaDaElPrimerTexto` |
| C2, o meterlo dentro del bloque | Sí, `sinMemoriaNiParaEmpezarADeshacerLaNuevaSeCierra` |
| C3 entero, la excepción de la cancelación o la de otro `Error` | Sí |
| **C3 solo para `OutOfMemoryError`** | **No (T-1)** |
| C4 | Sí, dos tests |
| C5 | Sí, `elAdjuntoLeidoSeBorraSiSeCancelaAlVolver` y la fila de `BorradosTest` |

**T-1. Media (hueco de test, no fallo del código).**
- Con `e !is Exception` a secas en AC:783 no cae ningún test. Las faltas de memoria de los tests de importar salen de guardar, ya convertidas en `CryptoFailure`. El único `OutOfMemoryError` crudo es de `createVault`, donde `escrita` es `NO`.
- Es el caso que justifica C3: con el archivo escrito, saldría «inténtalo otra vez» y se crearía otra bóveda.
- **Test:** `FallaAlEntrar("switchTo")` con `importAsNewVault(…, "")`. Espera `CryptoFailure` con `GUARDADO`, dos bóvedas en la lista, y la primera activa y abierta. Hay que verlo en rojo con esa mutación.

**T-2. Baja. Dos cambios más que no caerían:**
- Poner siempre `LEFT_APP` en AC:764. Basta añadir `assertEquals(LockReason.MANUAL, c.vault.lastLockReason)` en `importarComoNuevaYaEscritaDiceQueEstaGuardada` (TV:1094).
- Poner `activeId = shown` en AC:623. Se ve con `FallaAlAvisar` recogiendo `c.activeVault`: `activeVaultId` tiene que ser igual a `c.vault.id`.

Si se añade V-1, su test es desbloquear la otra dentro de la ventana y comprobar que acaba `Locked`.

## Vectores teóricos que acepto como límite
- **Aviso a medias.** Si la memoria falta justo al avisar del bloqueo (VS:1008), el valor ya está puesto y la clave borrada, pero quizá no se entere algún observador. Antes la app se cerraba; con C4 sigue viva y podría dejar en pantalla lo ya mostrado hasta el siguiente cambio de estado. El texto ya pide cerrar Clavero. No he leído el código de `StateFlow`.
- **Fuera de este *commit*.** En `ui/screens/VaultPickerScreen.kt:407-409`, un fallo al cerrar el documento o al volver de `Dispatchers.IO`, con la importación ya terminada, aún daría `VAULT_FAILED`. C3 no llega ahí. Propongo apuntarlo para la 3.13, junto a «Manda `Escrito`».

## Para ejecutar
Desde `/home/user/clavero-parte-3`:
- `./gradlew :app:testDebugUnitTest --no-daemon --max-workers=1`
- `./gradlew -p jvm-check test --no-daemon --max-workers=1`

Espero 0 fallos, incluidos `LeaveDuringNewVaultTest`, `ActiveGateTest`, `LastVaultTest` y `RedTeam20VaultsTest`. `FallaAlEntrar` y `FallaAlAvisar` dependen de la pila y de cómo reanudan las corrutinas, así que solo se confirman ejecutando.

## Cierre
- **Archivos y cambios míos:** ninguno.
- **Riesgo principal:** T-1, porque una regresión de C3 pasaría sin que nadie la viera.
- **Decisión pendiente (director):** aceptar como límite el hueco de C4. Yo lo aceptaría.

**Revisión experto-seguridad-cripto:** no cambian primitivas, claves ni formatos. C2 (AC:764) y C5 (VS:1570, 1581) reducen el tiempo de los secretos en memoria. Queda V-1.
**Revisión Ingeniero Móvil Senior:** desaparece el estado sin salida (AC:597, 621-625). La cancelación y el bloqueo al salir se respetan (AC:764, 783).
**Revisión Doctor Rust PhD:** no toca. En `crypto/KdfLock.kt:65-66` solo cambia el comentario, y ahora es exacto.
**Textos para el Abogado Digital (revisión final):** ninguno nuevo. `KDF_NO_MEMORY_NOW` pasa a salir también en «Bóvedas».
