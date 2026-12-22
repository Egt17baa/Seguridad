# La ronda de la revisión de la rama, parte 1: informe

22-12-2026, desde `1d39159e` (el remate, en su propio commit) y `f6cdff2b`. Encargo: `director-1.10-ronda-rama.md` (R14-17 a R14-23), con RA-3, RA-4 y RA-5 añadidos porque el arreglo del caso «pila» ya estaba en la rama. Rutas relativas a `app/src/main/java/app/seguridad/` si no se dice otra cosa.

**Resumen:** todos los hallazgos están arreglados. `nucleo/`, los formatos y `NUCLEO_INTERNO` no cambian. No se da ninguna parada. Hay tres desvíos (§5) y dos pasos que solo se pueden comprobar en GitHub (§6).

## 1. Estado de cada hallazgo

| Id | Estado | Qué se ha hecho | Test |
|---|---|---|---|
| RBB-1 | Hecho | «Cifrar texto» captura la cancelación (la relanza), cualquier otro fallo (texto fijo) y la falta de memoria (`KDF_NO_MEMORY_NOW`). `ui/screens/SecurityToolsScreen.kt:320-327` | `PlatformSourcesTest`, «3_0 a failure of the core never closes…» |
| RBB-2 | Hecho, **opción A** (§2) | Crear la bóveda ya no relee lo que acaba de guardar | `InternoTest`, los tres de crear |
| RBB-3 | Hecho | Un fallo interno sigue su camino en `vault/Attachments.kt:173` y `crypto/pk/FileMessage.kt:349` (§3) | `InternoTest`, los cuatro de adjuntos y archivos recibidos |
| RBB-4 | Hecho | «¿Filtrada?» lo dice sin culpar a la red; `LeakResults` tiene un final propio, `End.FAILED_INSIDE`. Los textos de red no cambian | `PlatformSourcesTest` y `LeakResultsTest.aFailureInsideTheCoreDoesNotBlameTheConnection` |
| RBB-5 y RA-2 | Hecho | Comentarios de `Crypto.kt`, `KdfLock.kt` y `NucleoNativo.kt`. El de `NucleoTexts.kt:19-22` vuelve a ser cierto con RBB-1 y no se toca | |
| RBB-6 | Hecho antes | El remate, `1d39159e` | |
| RA-1 | Hecho; sin ejecutar en GitHub | `.github/workflows/avisos.yml`, los miércoles a las 04:43 UTC y a mano (§4) | `WorkflowHardeningTest.theOtherWorkflowOnlyReadsTheAdvisoriesOnceAWeek` |
| RA-3 | Hecho | Miri ejecuta también `--lib borra` | `WorkflowHardeningTest`, el paso de Miri |
| RA-4 | Hecho | Cada orden de Miri falla si no ejecuta ningún test, también la de `asignador` | El mismo |
| RA-5 | Hecho | `build-firma` espera a `nucleo` y a `jvm-check`; el README lo dice | `WorkflowHardeningTest`, `secrets` |
| FA0-10 | Apuntado | Añadido por el coordinador: R-16 del diseño y la línea de la parte 1 de `CLAUDE.md` citan la CI #170 y la puerta cerrada, y dicen lo que sigue sin medir | |
| RA-6 | Apuntado | Una línea dentro de R-15, en el §13 del diseño. La decisión, antes de la parte 5 | |

**Rojo primero.** Antes de cambiar el código fallaban:
- los siete tests de `InternoTest`. En `siElNucleoFallaAlCrearNoHayBovedaNiArchivo` el fallo era del propio test (no cargaba el almacén): corregido, es un control que ya se cumplía. En `siCrearFallaLaClaveNuevaQuedaACero` fallaba solo la mitad de la falta de memoria;
- el de `LeakResultsTest` y el nuevo de `PlatformSourcesTest`;
- cuatro de `WorkflowHardeningTest`.

En `InternoTest` no hay ninguna puerta añadida a la app para los tests: el test pone el estado de `Nucleo` en «no cargado» por reflexión, y cada llamada da el `INTERNO` de verdad.

## 2. RBB-2: opción A

`VaultCrypto.createWithData` (`vault/Vault.kt:394`) devuelve el archivo, la clave y los datos. `create` la llama y conserva su firma. `createLocked` pasa esos datos a `commit`, que ya no relee nada: su parámetro `read` es obligatorio.

**Por qué A:** cabe en los límites. Son menos de 30 líneas en `main`, contando las que se quitan, y ningún test cambia un valor de comportamiento, un texto ni un byte. Dos tests que leen el código fuente sí cambian (§5).

**Qué se cierra:**
- la clave ya no puede quedarse sin borrar por un fallo al releer, porque no se relee;
- el estado y el disco dicen lo mismo: dentro de `commit`, crear solo puede fallar al guardar;
- de paso, una falta de memoria dentro de `create` también borra la clave nueva (antes el `catch` era solo de `Exception`).

**Lo que se pierde:** la relectura de comprobación al crear, como ya aceptó R14-18. Un test comprueba que lo que se enseña es lo que contiene el archivo.

## 3. RBB-3: la tabla de llamantes

Una `NucleoException(INTERNO)` que sale de las dos funciones, seguida hasta el final:

| Función | Llamante | Dónde acaba | Texto | Qué se limpia |
|---|---|---|---|---|
| `AttachmentStore.open` | `VaultStore.openAttachment` (`vault/VaultStore.kt`), el único | Sigue: solo captura la cancelación | | La clave del adjunto, en el `finally` de `open`; no hay texto en claro |
| | ↳ «Guardar» un adjunto, `ui/screens/VaultAttachments.kt` | `catch (e: Exception)` de la pantalla | «No se pudo guardar el adjunto.» | El documento vacío del destino (`discardDocumentNow`) |
| `openRecord` (registro 0, registros de datos y final) | `decryptFileFor` (`crypto/pk/FileMessage.kt`) | Sigue | | La clave y el registro 0, en su `finally` |
| | ↳ `decryptReceivedFileToTemp` (`vault/PkActions.kt:563`), el único | `catch (t: Throwable)`: limpia y relanza | | La carpeta temporal entera |
| | ↳ «Descifrar y guardar», `ui/screens/PkActionsScreen.kt` | `catch (e: Exception)` de la pantalla, con `openErrorMessage` | «No se ha podido abrir. Comprueba que está completo.» | El pendiente (`discardInBackground`) |

**No llaman a ninguna de las dos,** aunque el encargo pedía mirarlos:

| Camino | Por qué |
|---|---|
| Hacer una copia, la automática y la de antes de importar o de la 3.0 | Copian el archivo ya cifrado del adjunto (`vault/Backup.kt`), sin abrirlo |
| Importar una copia y «Comprobar una copia» | `attachmentInCopy` (`vault/BackupCheck.kt:329`) compara el SHA-256 del archivo cifrado |
| Recibir un texto y comprobar una firma | `decryptMessage` y `verifyFileAgainst` usan Bouncy Castle; cuando pasen al núcleo hay que repetir esta tabla |

Ningún llamante necesita un texto nuevo ni se queda sin `catch`.

## 4. El flujo de avisos

- Tiene los mismos pasos, versiones y órdenes que el trabajo `nucleo`, y el test los compara uno con otro. Solo lectura, sin secretos, entorno, caché ni artefactos.
- `WorkflowHardeningTest` aplica sus reglas generales a todos los archivos de `.github/workflows/`, y falla si aparece uno que no conoce.
- **El `schedule` desactivado, comprobado** en la documentación de GitHub, «Events that trigger workflows», apartado `schedule` (<https://docs.github.com/en/actions/reference/workflows-and-actions/events-that-trigger-workflows#schedule>, leída el 22-12-2026):
  - «Scheduled workflows will only run on the default branch.»
  - «In a public repository, scheduled workflows are automatically disabled when no repository activity has occurred in 60 days.»
  - «The `schedule` event can be delayed during periods of high loads… High load times include the start of every hour… some queued jobs may be dropped.» Por eso el minuto 43.
- La primera ejecución a mano, los 60 días y que ningún texto diga «cada semana» están en `docs/PUBLICAR.md`, §3.7.

## 5. Desvíos

1. **Los datos se ordenan justo después de `derive`, no dentro** (R14-18 decía dentro). `VaultStoreTest.sortRunsOnCompute` exige que cada orden del almacén vaya en un `withContext(compute)`; así ese test no cambia y el hilo es el mismo.
2. **Dos tests que leen el código fuente cambian,** porque comprobaban el texto de las líneas que la opción A quita o cambia:
   - `CryptoInventarioTest`: el inventario de derivaciones lista `createWithData` y la línea de `create` que la llama. La regla (toda derivación pasa por `KdfLock`) es la misma.
   - `PlatformSourcesTest`: exigía la línea de la relectura en `commit`. Ahora exige que no se relea y que lo creado se ordene en `compute`.

   Lo he tomado como parte de lo que pide el punto 2 y no como una parada. Si el director lo lee de otra forma, la opción B es volver a la relectura con su `catch`.
3. **El mapa de pendientes** del punto 7 no se toca: N-3, `avisos.yml` y RA-6 ya están en `progress.md`, que no edito.

## 6. Abierto

- **`avisos.yml`, sin ejecutar en GitHub.** No se puede antes de estar en `main`; es puerta del PR final. Sus órdenes de `cargo deny` pasan aquí. `cargo audit` no está instalado en este contenedor y lo ejecuta la CI.
- **El paso de Miri y `needs` de `build-firma`,** sin ejecutar en GitHub. El guion de Miri lo he ejecutado aquí tal cual.
- **RBB-1 y RBB-4 en pantalla:** comprobados por el código fuente, no en un móvil ni en un emulador.
- N-3 y la decisión de RA-6, como estaban.

## 7. Comprobaciones

| Comprobación | Resultado |
|---|---|
| La orden completa de la app de `CLAUDE.md` (tests, `assembleDebug`, `lintDebug` y las cuatro comprobaciones) | Bien: 3 072 tests, 0 fallos |
| `jvm-check`, después | Bien: 2 938 tests, 0 fallos |
| Núcleo: `fmt`, `clippy` pedante con todas las *features* y `cargo test --locked` | Bien: 87 tests, 0 fallos |
| `cargo deny --locked check`, `check advisories` y este con las dependencias de desarrollo | Bien |
| El guion nuevo de Miri, tal cual | Bien, 49 s: 6 (`asignador`, 1 omitido), 5 (`secreto`), 8 (`prim::kdf`, 8 omitidos) y 6 (`borra`) |
| El mismo guion con un filtro que no encuentra nada | Falla, con «Miri ran no test with…» |
| `check-cabeceras.sh`, con los archivos nuevos | Bien |

`cargo audit` y los tests de ARM bajo `qemu` no se han ejecutado aquí: el núcleo no cambia y los hace la CI. Tras las suites solo han cambiado textos de documentos.

## 8. Los remates de los dos repasos (RBB-7, RBB-8, RA-7 a RA-9)

| Id | Estado | Qué se hizo |
|---|---|---|
| RBB-7 | Hecho | `vault/VaultStore.kt`: un solo `try` en `createLocked`, desde que se ordenan los datos hasta el final, con `catch (e: Throwable)`. `creationFailed` borra la clave, salvo si la bóveda ya está abierta con ella |
| RBB-8 | Hecho | `health/LeakResults.kt`: un solo KDoc en `End` |
| RA-7 | Hecho | `WorkflowHardeningTest`: exactos en `avisos.yml` las claves de primer nivel, las líneas del trabajo (también después de los pasos) y el `checkout`. `write` se ve también entre comillas, en los dos flujos |
| RA-8 | Hecho | `docs/PUBLICAR.md` §3.7: el correo puede no llegar, y qué hacer el día de la fusión. La documentación de GitHub, leída el 22-12-2026, dice lo que cita el repaso |
| RA-9 | Hecho | `continue-on-error` y `defaults`, prohibidos en `nucleo` y `jvm-check` enteros y en el nivel del flujo. Las líneas del paso de `cargo deny`, fijadas |

**RBB-7, el estado final:**
- si falla antes de guardar, sigue en `NoVault`, sin archivo;
- si falla al guardar, se mira el disco: sin un archivo que se pueda leer, `NoVault`; con él, `Locked`, y la maestra la abre;
- la falta de memoria sale de `create` como `KDF_NO_MEMORY_NOW`, que ya existía y las dos pantallas de crear ya enseñan. No se usa `VAULT_NO_MEMORY` porque dice «La bóveda sigue guardada», que sería falso.

**`commit` con un `Error`:** en un guardado obligatorio borra la clave que recibe y lo relanza. Esa clave es siempre de quien llama: al cambiar una bóveda abierta es una copia, así que la abierta conserva la suya. Al apuntar un desbloqueo, que no es un guardado obligatorio, la falta de memoria se trata como un disco lleno y la bóveda se abre. `collectGarbage` tampoco falla ya por memoria, porque corre con todo guardado.

**Corrige el §2:** crear ya no «solo puede fallar al guardar»; con falta de memoria puede fallar en cualquier punto, y ahora está cubierto.

**Rojo primero:**
- `InternoTest`, seis casos nuevos. Fallaban cinco: ordenar, `beforeCreate`, guardar, guardar con el archivo ya escrito y apuntar el desbloqueo. El sexto, la clave de una bóveda abierta, ya se cumplía y queda como control;
- `WorkflowHardeningTest`, cuatro tests con las mutaciones nuevas, antes de cambiar las reglas.

**Desvíos:** los tests capturan la clave nueva cambiando por reflexión el generador de la app, sin ninguna puerta en el código. En RA-7 se comprueba también lo que va después de los pasos, que el repaso no pedía.

**Abierto, de antes y fuera de RBB-7:** un `OutOfMemoryError` al guardar un cambio en una bóveda abierta, o al guardar una importación ya comprobada, sale como `Error`, y las pantallas solo capturan `Exception`. Por lectura, sin reproducirlo en pantalla. En la importación, además, no se deshacen los ajustes ni se devuelven los adjuntos movidos, y con adjuntos la clave queda sin borrar.

**Comprobaciones, con todo aplicado:** la orden completa de la app de `CLAUDE.md`, 3 079 tests y 0 fallos; después, `jvm-check`, 2 945 tests y 0 fallos; `check-cabeceras.sh`, bien. `nucleo/` y `.github/` no cambian, así que no se han repetido sus comprobaciones.

## Revisión experto-seguridad-cripto

- Un fallo interno ya no se cuenta como dato dañado ni como fallo de red: `vault/Attachments.kt:173`, `crypto/pk/FileMessage.kt:349`, `ui/screens/SecurityToolsScreen.kt:1056`, `health/LeakResults.kt:176`. Un dato manipulado de verdad sigue dando el mismo texto que antes, sin decir qué comprobación falló.
- La clave nueva queda a cero en cualquier fallo de `createWithData` (`vault/Vault.kt:394-405`), también sin memoria.
- El nombre del código (`INTERNO`) no llega a ninguna pantalla: los textos nuevos son fijos.
- `build-firma` no firma si `jvm-check` o `nucleo` fallan (`.github/workflows/build-apk.yml:233`).
- No cambia ninguna primitiva, formato, permiso ni dependencia.

## Revisión Ingeniero Móvil Senior

- `TextCryptoViewModel.run` ya no deja salir ningún fallo del núcleo de `viewModelScope.launch`, y relanza la cancelación antes del `catch` general.
- Todos los errores nuevos pasan por `s.isCurrent(run)`: una pantalla vaciada mientras tanto no los enseña.
- El orden y la descripción de los hilos no cambian: la derivación y la orden van en `compute`, y el guardado en `io`.

## Revisión Doctor Rust PhD

- `nucleo/` no cambia. El contrato del puente (un *panic* llega como `INTERNO`) lo cumplen ya también los llamantes.
- Miri cubre ahora los `unsafe` de los tests de `aead.rs` que leen la memoria de un valor ya soltado: 6 de 6.
- `set -o pipefail` hace que un fallo de Miri no se pierda en el `tee`; probado con un filtro que no encuentra nada, que ahora falla.

## Textos para el Abogado Digital (revisión final)

1. «No se pudo cifrar el texto.», «No se pudo descifrar el texto.» y `KDF_NO_MEMORY_NOW` en «Cifrar texto».
2. «No se pudo comprobar.» y «No se pudo completar la comprobación (x de y).», cuando el fallo no es de red.
3. «No se ha podido abrir. Comprueba que está completo.» ya existía, pero ahora sale también con un fallo interno al abrir un archivo recibido. No dice que esté dañado, aunque sugiere mirarlo.
4. `KDF_OUT_OF_MEMORY` y `KDF_NO_MEMORY_NOW`: la memoria de Argon2id es nativa desde la 3.0. Decidir si deben hablar de otras apps.
5. `docs/PUBLICAR.md` §3.7 y el README (**build-firma**), que son documentación.
