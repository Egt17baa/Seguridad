# Tarea 3.2: sin memoria, un texto y no un cierre. Informe

Rama `local/parte-3-k`, sobre `1d78c0c3`. Dos *commits* de código, sin subir: `e3a066ac` (D-3) y `1e12bdd4` (los textos).

## 1. Para el director

1. **`CryptoTest.outOfMemoryTextFollowsTheCost` sí cambia de valor.** El plan dice que no, porque usa la constante, pero sus líneas 73-78 llevaban la frase literal. Le he puesto la nueva: es, además, el «test del texto» que pide el paso 1. Falta el visto bueno del director.
2. **`confirmMaster` no tiene fila en la tabla.** Usa `KDF_NO_MEMORY_NOW`, que ya existía: no guarda nada.
3. **Sitios que aún pueden dejar salir `OutOfMemoryError`,** sin tocar porque la tabla no los nombra: `openAttachment` (`VaultStore.kt:1583`), la copia manual `exportBackup` (`:1655`), la lectura del documento en `addAttachment` (`:1547`) antes de guardar, y la tarjeta de un contacto en su ficha. ¿Entran en otra tarea?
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

Los de `InternoTest` de la lista aprobada, con el valor que dice la tabla; `importarSinMemoriaAlApartarElArchivo…` se llama ahora `importarSinMemoriaAlPasarAGuardarDeshaceLosAjustes`. `VaultFileWritesSourceTest` cambia en el primer *commit*, que ya necesita `empieza`. `KdfRustTest.checkSaneComoElOraculo` compara el código en el coste que no cabe. `BorradosTest` gana cuatro filas. `TextoDiferencialTest`, `SobreDiferencialTest` y `ErrorCleanupSourceTest` no han necesitado cambios. **Fuera de la lista:** `CryptoTest` (punto 1.1).

## 6. Pruebas

@PRUEBAS@

No se ha probado en un móvil ni en un emulador, ni ha pasado la CI.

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
