# Tarea 3.2: sin memoria, un texto y no un cierre. Informe

Rama `local/parte-3-k`, sobre `1d78c0c3`. Dos *commits* de código, sin subir: `e3a066ac` (D-3) y `1e12bdd4` (los textos).

## 1. Para el director

1. **`CryptoTest.outOfMemoryTextFollowsTheCost` sí cambia de valor.** El plan dice que no, porque usa la constante, pero sus líneas 73-78 llevaban la frase literal. Le he puesto la nueva: es, además, el «test del texto» que pide el paso 1. Falta el visto bueno del director.
2. **`confirmMaster` no tiene fila en la tabla.** Usa `KDF_NO_MEMORY_NOW`, que ya existía: no guarda nada.
3. **Sitios que aún pueden dejar salir `OutOfMemoryError`,** sin tocar porque la tabla no los nombra: `openAttachment` (`VaultStore.kt:1583`) y la tarjeta de un contacto en su ficha. ¿Entran en otra tarea? La lista completa, con su reparto, está en el punto 3 de `tarea-3.2-revision.md`. La copia manual **no** cierra la app: `ui/screens/VaultBackup.kt:99` usa `runCatching`, dice «No se pudo guardar la copia» y borra el documento. La lectura del documento en `addAttachment` se ha arreglado tras la revisión (§7).
4. **Guardado, y falla después.** Si falta memoria con el archivo ya escrito, sale `GUARDADO` y la bóveda sigue abierta con lo de antes: guardar otra vez lo pisaría. Es el estado que el plan deja hasta la 3.13 («Aquí la sesión no se bloquea todavía»). No se publica nada entre las dos.
5. **La copia automática ya hecha.** Si falta memoria al listar o al borrar las viejas, salen los textos de hoy («se hizo, pero no se pudieron borrar las antiguas») y no el nuevo, que sería falso.
6. **El borrado de la clave en `KdfLock.derive`** tiene una forma por defecto (`borraLaClave`). `CryptoInventarioTest` fija las llamadas literales y no está en la lista de tests que cambian.
7. **Falta de memoria al volver de otro hilo.** Las corrutinas la entregan como `IllegalStateException`, no como `OutOfMemoryError`, y ningún `catch` de esta tarea la convierte en texto. La clave se borra igual. Se ha visto con un despachador de pruebas, no en un móvil.

## 2. Qué cambia

Rutas desde `app/src/main/java/app/seguridad/`.

- **D-3:** `VaultStore.importada` (`vault/VaultStore.kt:314`, `:1853-1882`), `enum Escrito` (`:2088`), `save` y `saveBookkeeping` por pasos (`:528`, `:539`); en `AppContainer.kt`, `conserva` (`:717`, `:753`) y `quedaCerrada` (`:764`). `vaultWriteFile` (`:162`) es un parámetro solo para los tests.
- **Guardar y cambiar la maestra:** `conEscritura` (`VaultStore.kt:2103`), usada en `:1062` y `:1609`; `SAVE_NO_MEMORY` (`:2123`).
- **Abrir, confirmar y comprobar al borrar:** `sinMemoria` (`:2116`), en `:735`, `:842`, `:930` y `:952`. Si abrir falla tras derivar, la clave se borra.
- **Importar:** `conImportada` (`:1892`); `applyImport` pasa `IMPORT_NO_MEMORY`; `imports/ImportFlow.kt:60` y `:71` dejan pasar los tres textos.
- **Derivar:** `crypto/KdfLock.kt:58-103`. **Comprobar una copia:** `vault/BackupCheck.kt:139`. **Copia automática:** `vault/AutoBackup.kt:154`, `:946`, `:1090`, `:1286`, `:1340`.
- **Identidad:** `PK_NOW_NOT` (`vault/Contacts.kt:36`), con `ContactsView.kt`, `PkActions.kt` e `IdentityScreen.kt:194`. `Contacts.kt:304` y `ContactsView.kt:224` lo vuelven a lanzar: si no, una tarjeta mía saldría como de otra persona.
- **Textos:** `Sabido` (`nucleo/NucleoTexts.kt:67`) y `KDF_OUT_OF_MEMORY` (`crypto/Crypto.kt`).
- **Solo para tests:** `VaultCrypto.beforeEncode` (`vault/Vault.kt:670`), como `beforeDecode`.
- **Sin tocar:** `nucleo/` de Rust, formatos, dependencias, `.github/`, `scripts/`, `CLAUDE.md`.

## 3. El rojo

**D-3**, 41 tests y 2 fallos: `importarComoNuevaSinMemoriaAlAbrirSeQuedaCerrada` e `importarComoNuevaEnLaDudaSeQueda` (la lista tenía 1 bóveda y no 2). Los otros dos ya pasaban, como dice el plan: no cuentan.

**Los textos.** El código ya estaba escrito cuando se escribieron los tests: no fue «el test antes que el código». Se han visto en rojo quitando cada comportamiento, en dos pasadas.

Primera, con los `catch`, los borrados y el texto nuevo quitados: 24 tests en rojo.

| Tests | Por qué caen |
|---|---|
| Cinco de `NoMemoryTest`, `PkActionsTest.las64Identidades…` y los diez de `InternoTest` de la tabla del plan | Sale `OutOfMemoryError` sin capturar |
| Los dos de `AutoBackupTest` | «No se pudo hacer la copia automática», el texto genérico |
| `ErrorTextsTest.elTextoDeGuardar…`, `ImportFlowTest.sinMemoriaDice…`, `CryptoTest` | El texto genérico o el viejo |
| `NoMemoryTest.abrirSinMemoria…`, `comprobarUnaCopia…` y `KdfLockTest` | **No cuentan:** los paró el montaje. Se reescribieron |

Segunda, con los tests definitivos, sin los borrados y sin el `catch` de «Comprobar una copia»: 27 tests, 4 en rojo.

| Test | Por qué cae |
|---|---|
| `abrirSinMemoriaTrasDerivarQuedaCerradaYSinClave`, `laHuellaSinMemoria…`, `laClaveDerivadaSeBorraSiNoSePuedeDevolver` | La clave no está a cero |
| `comprobarUnaCopiaSinMemoriaTrasDerivarBorraLaClave` | `OutOfMemoryError` sin capturar. El borrado de la clave ya existía |

`ErrorTextsTest.losTextosDeQuedarseSinMemoria` fija constantes nuevas: no se ha visto en rojo.

## 4. Cada fila de la tabla, con su test

| Fila | Test |
|---|---|
| Abrir, tras derivar | `NoMemoryTest.abrirSinMemoriaTrasDerivarQuedaCerradaYSinClave`, `laHuellaSinMemoriaAlAbrirSigueActivadaYNoDejaLaClave` |
| Comprobar una copia | `NoMemoryTest.comprobarUnaCopiaSinMemoriaTrasDerivarBorraLaClave` |
| Guardar un cambio | `sinMemoriaAlHacerElTextoDiceQueSigueComoEstaba`, `sinMemoriaTrasEmpezarAEscribirNoDiceQueSigueComoEstaba`; la clave copiada, `InternoTest.unCambioQueFallaBorraSuCopiaDeLaClave` |
| Cambiar la maestra | Los dos primeros de la fila anterior. Se mira que la clave **nueva** está a cero; la copia de la actual, solo por `BorradosTest` |
| Importar una copia | `InternoTest`, los de `importarSinMemoria…` e `importarQueFalla…` |
| Importar de otra app | `NoMemoryTest.importarDeOtraAppSinMemoriaDaSuTexto`, `ImportFlowTest.sinMemoriaDiceElTextoDelAlmacen` |
| Copia automática | `AutoBackupTest.sinMemoriaParaLaCopiaLoDiceUnaVezYNoBorraNinguna`, `sinMemoriaAlBorrarLasViejasLaCopiaNuevaEstaHecha` |
| Identidad | `PkActionsTest.las64IdentidadesOcupadasNoCierranLaApp` |

Con el reloj o la apertura fallando tras la última comprobación de la maestra, el archivo no queda byte a byte igual: esa fecha ya se ha guardado. En los demás casos, sí se compara.

## 5. Tests de hoy que cambian

Los de `InternoTest` de la lista aprobada, con el valor que dice la tabla; `importarSinMemoriaAlApartarElArchivo…` se llama ahora `importarSinMemoriaAlPasarAGuardarDeshaceLosAjustes`. `VaultFileWritesSourceTest` cambia en el primer *commit*, que ya necesita `empieza`. `KdfRustTest.checkSaneComoElOraculo` compara el código en el coste que no cabe. `BorradosTest` gana cuatro filas. `TextoDiferencialTest` y `SobreDiferencialTest` no cambian en su archivo, pero sí en la ayuda que usan: `Foto.igual` (`nucleo/formatos/CasosHostiles.kt`) empareja la frase vieja de `KDF_OUT_OF_MEMORY`, entera, con la nueva. `ErrorCleanupSourceTest` no ha necesitado cambios. **Fuera de la lista:** `CryptoTest` (punto 1.1) y `MatrizDeGuardadoTest`, que sin memoria al escribir exige ahora `NO_SE_SABE`. El director da su visto bueno a los dos en R88-2.

## 6. Pruebas

Tras los arreglos de §7, §8 y §9, en la JVM, con `./gradlew -p jvm-check test --continue --tests …` (sin interfaz ni Android):

```
AppContainerVaultsTest 54, ErrorCleanupSourceTest 2, LastVaultTest 6, LeaveDuringNewVaultTest 6, DialectTest 7, KdfLockTest 9,
StreamingMemoryTest 2, BorradosTest 3, CryptoInventarioTest 13, InternoTest 31, NucleoFuenteTest 34, FlujoDiferencialTest 14,
RedTeam20VaultsTest 4, RedTeamSecondAttackTest 13, A6InFlightCopyTest 19, ActiveGateTest 8, AutoBackupTest 66,
BackupCheckSessionTest 8, BackupCheckTest 29, MatrizDeGuardadoTest 6, NoMemoryTest 26, UnlockErrorTextTest 10,
VaultFileWritesSourceTest 3, PublishedFilesNameNoModelTest 2, SourceTextsTest 15
390 tests, 0 saltados, 0 fallos, 0 errores
check-cabeceras: 745 files with the GPL-3.0-only header; 805 tracked files left out by name
```

La batería entera (`:app:testDebugUnitTest`) no se ha pasado con estos arreglos: se pasa al unir.

No se ha probado en un móvil ni en un emulador, ni ha pasado la CI.

## 7. Los arreglos de la revisión

Las líneas de §2 son las de `1e12bdd4`. Los hallazgos, en `tarea-3.2-revision.md`.

| Hallazgo | Arreglo | Test |
|---|---|---|
| A1 | `KdfLock.derive` apunta la clave con dos asignaciones, sin crear ningún objeto (para un manejador, ver «Límites») | `KdfLockTest.laClaveSeApuntaSinReservarNada`: lee el código, porque esa reserva no se puede hacer fallar a propósito |
| A2 | Cada paso de deshacer va por `alDeshacer`, y sale el primer fallo | `AppContainerVaultsTest.crearSinMemoriaNiParaDeshacer…`, `importarSinMemoriaNiParaCerrarla…`, `siNoSePuedeVolverALaDeAntes…` |
| A3 | `sinMemoria(SAVE_NO_MEMORY)` al leer el documento | `NoMemoryTest.sinMemoriaAlLeerElAdjunto…` |
| A4 | `importada = NO` solo con `IOException` o `SecurityException` | `AppContainerVaultsTest.importarComoNuevaConElArchivoEscritoYOtroFalloSeQueda` |
| T1 | `sinClaveSiFalla` alrededor de `commit` y `replace`; en `changeMaster`, el `finally` por fuera | `NoMemoryTest.sinMemoriaAlEntrar…`, los tres |
| T2 | `deriveBlocking` recibe `borrar`, y `FileCrypto` suelta el flujo | `KdfLockTest.elFlujoQueNoSePuedeDevolverSeSuelta`, `NucleoFuenteTest.cadaManejadorSeSuelta` |
| T4 | Sin memoria para el aviso del coste, la bóveda se abre y se avisa en el siguiente desbloqueo | `NoMemoryTest.sinMemoriaParaElAvisoDelCoste…` |
| T5 | Sin memoria para borrar la carpeta, vale el resultado de la comprobación; la carpeta se borra al arrancar | `NoMemoryTest.sinMemoriaAlBorrarLaCarpetaDeLaComprobacion…` |

**Añadido a A2, aceptado en R88-1.** `dropVault` intenta volver dos veces a la bóveda de antes. Si no puede, deja la nueva en la lista, cerrada. Con el arreglo literal, la app seguía con una bóveda en pantalla que ya no estaba en la lista: se podía rellenar, y `pruneOrphans` borra al arrancar las carpetas que no están en ella.

**El rojo.** Antes de los arreglos cayeron los tests de A1 a A4, `changeMaster` de T1, T2, T4 y T5, y los de fuentes que fijan la forma nueva. El resto se vio en rojo quitando el comportamiento: `commit` y `replace` de T1, la guarda de `dropVault` y los de código que ya estaba bien, que son el motivo `LEFT_APP`, la cabecera de la copia, el `finally` de `importStream`, `checkMasterToDelete` y `removed` de la copia automática.

**Límites.** El `OutOfMemoryError` de `switchTo` dentro de `quedaCerrada` lo recogen dos `catch`, el del paso y el de fuera: el test no distingue cuál. Y el número de un manejador (`Long`) se guarda en un objeto: si falta memoria justo para ese, el flujo no se apunta ni se suelta. Con una clave no pasa.

## 8. La última ronda: R88 y el repaso

| Punto | Cambio | Test, visto en rojo antes |
|---|---|---|
| C1 | `switchTo` se puede repetir si se cortó, y la que deja es siempre la que está a la vista. `quedaCerrada` lo intenta dos veces | `AppContainerVaultsTest.unCambioCortadoSePuedeRepetir`, en los dos sentidos. Con `slot(activeId)`, `lockEpoch` bajaba de 24 a 6 |
| H-1 | Si `switchTo` falla a medias, `activeId` vuelve a la que está a la vista | `unCambioQueFallaAMediasNoDejaActivaLaBorrada`: el fallo sale de dentro de `switchTo`, sin reflexión |
| C2 | La bóveda nueva se cierra antes de deshacer nada y fuera del bloque | `sinMemoriaNiParaEmpezarADeshacerLaNuevaSeCierra` |
| C3 | Importar como nueva, con el archivo escrito o en la duda, da `GUARDADO` o `NO_SE_SABE` | `importarComoNuevaYaEscritaDiceQueEstaGuardada`, `importarComoNuevaConElArchivoEscritoYOtroFalloSeQueda` |
| C4 | `runMarked` recoge la falta de memoria: `KDF_NO_MEMORY_NOW` | `unaAccionDeBovedasSinMemoriaLoDice` |
| C5 | `addAttachment` apunta lo leído antes de volver, y lo borra | `NoMemoryTest.elAdjuntoLeidoSeBorraSiSeCancelaAlVolver`, `BorradosTest` |

El rojo: `370 tests completed, 8 failed`, los siete de la tabla y la fila de `BorradosTest`. El segundo intento de `quedaCerrada` se vio en rojo aparte, dejando uno solo.

## 9. El cierre

Los cuatro tests, en `AppContainerVaultsTest`, cada uno en rojo con su mutación: `54 tests completed, 4 failed`.

| Punto | Cambio | Test |
|---|---|---|
| V-1 | Si un cambio de bóveda falla, la nueva se cierra: mientras duraba, su puerta dejaba abrirla | `laQueSeAbreDuranteUnCambioQueFallaSeCierra` |
| T-1 | Solo test: la falta de memoria de C3 | `importarComoNuevaSinMemoriaParaCambiarDiceQueEstaGuardada` |
| T-2 | Solo test: el motivo `MANUAL`, y que la activa es la que se ve | `importarComoNuevaYaEscritaDiceQueEstaGuardada`, `unCambioQueFallaYaALaVistaDejaActivaLaQueSeVe` |
| D-1 | El KDoc de `runVaultsAction` nombra `KDF_NO_MEMORY_NOW` y el límite | Ninguno |

**Límite con nombre, aceptado: la entrada de `runMarked`.** Si falta memoria al entrar en su `withContext`, antes de empezar la acción, la app se cierra, como antes de C4.

## Revisión experto-seguridad-cripto

- Ningún formato, coste ni primitiva cambia. Los `catch` nuevos que convierten en texto son de `OutOfMemoryError`; los de `Throwable` borran la clave y vuelven a lanzar.
- Las claves: `KdfLock.kt:69`, `commit` y `unlockLocked` en `VaultStore.kt`, y `confirmMaster`, que la borra antes de avisar al reloj.
- La huella no se desactiva por falta de memoria: sale un `CryptoFailure`, no `StaleBiometricKey`.
- Sin memoria no hay veredicto sobre una tarjeta ni una firma.

## Revisión Ingeniero Móvil Senior

- Los avisos de la escritura se apuntan con `@Volatile`, porque llegan desde el hilo de disco. `importada` se escribe con el mutex tomado.
- `quedaCerrada` corre en `NonCancellable`: salir de la pantalla no la corta.

## Revisión Doctor Rust PhD

No aplica: no se toca Rust ni el puente. Los 64 sitios del núcleo se han llenado de verdad en el test, y se sueltan al acabar.

## Textos para el Abogado Digital (revisión final)

- `SAVE_NO_MEMORY`, `AUTO_BACKUP_NO_MEMORY`, `PK_NOW_NOT` y `KDF_OUT_OF_MEMORY`, literales del plan.
- Las cuatro frases de `Sabido`. `GUARDADO` y `NO_SE_SABE` ya salen en pantalla; las otras dos, desde la 3.3.
- «No se pudo preparar tu tarjeta. Revisa el nombre o inténtalo de nuevo.» ya existía y no cambia.
