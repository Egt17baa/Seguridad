# Clavero 2.1.2: auditoría completa (revisión final)

Fecha: 1-12-2026. Rama `ccr-0aa27f95-u038cd`. Punto 6 de `CLAUDE.md`, después de la revisión de la rama, del `code-review` y del `security-review` (`security-review.md`). Auditor: el auditor. Skills: `experto-seguridad-cripto`, `ingeniero-movil-senior:auditoria-seguridad-movil` (MASVS v2), `auditoria-seguridad:auditoria-seguridad` e `ingeniero-movil-senior:desarrollo-movil-senior`.

## Resumen

| Parte | Alcance | Resultado |
|---|---|---|
| A | Criptografía, formatos, almacenamiento, concurrencia y las pruebas de concepto de la revisión de seguridad de la 2.1.1 hecha con la skill pública `security-audit`; `0a08629..99c4ffb` | FA-01 (Bajo) y FA-02 (Info), arreglados |
| B | MASVS v2 grupo a grupo, ciclo de vida, suplantación visual, manifiesto, CI y textos publicados; `0a08629..99c4ffb` | FB-1 (Info, = CR-5) y FB-2 (Info), arreglados |
| E | La ronda de arreglos de `code-review`, `99c4ffb..9240ab5` | Ningún fallo nuevo; E-1 a E-3 (documentación), arreglados |
| Re-comprobación | La ronda de arreglos de la auditoría, `9240ab5..f614ba7` | Aprobada; RC-A1 (Info, redacción del README), para el Abogado |

Ningún hallazgo Crítico, Alto ni Medio.

- **FA-01 (Bajo), arreglado en `2b200a5`:** el arreglo de C-2 comparaba `masterChanges` solo justo después de `copyTo`. Si la maestra cambiaba durante la rotación, la copia en curso no entraba en A6 y A6 terminaba con una copia que abre con la maestra antigua (prueba de concepto confirmada). Ahora, después de apuntar la copia, se vuelve a comparar y, si cambió, la copia se trata como de la maestra antigua (`keepOld`, a `replaceTargets` si hay una petición guardada, `tellOldPassword`); lo mismo en la copia de antes de importar. Tests: `A6InFlightCopyTest.changeMasterDuringTheRotationStillJoinsA6`, `changeMasterDuringTheRotationJoinsASavedRequest` y `changeMasterWhileTheImportCopyIsListedStillJoinsA6` (fallan sin el arreglo).
- **FA-02 (Info), arreglado en `764386c`:** `PlatformSourcesTest.safBackupTargetPassesEveryNewUriThroughDocumentOfTree` fija las dos comprobaciones de V-1 en `SafBackupTarget`.
- **FB-1 (Info):** el comentario del paso de la CI que comprueba la etiqueta; arreglado con CR-5 (`851fc32`).
- **FB-2 (Info), arreglado en `a0667c0`:** «Pruebas de la 2.1.2» del README separa el APK firmado (encima de la 2.1.1) del de depuración (sin la versión firmada, solo con datos de prueba).
- **E-1 a E-3, arreglados en `f614ba7`:** KDoc y comentarios.

**Pruebas de concepto de la 2.1.1:** V-1 (`BackupFolderTest`, `AutoBackupTest.refusedDocumentFromTheProviderRecordsNoCopy`), C-1 (`LeaveDuringNewVaultTest`, `PlatformSourcesTest`), C-2 (`A6InFlightCopyTest`), C-3 (`FolderNameCostTest`) y C-4 (`MergePlanJoinerTest`, `LinkSignalsTest`) tienen su test invertido, reproducen el escenario real y pasan. V-2 no cambia (decisión del dueño).

**Tests:** `jvm-check` completo en `99c4ffb` (2 734, 0 fallos); tras la ronda, `jvm-check` 2 740 y `:app:testDebugUnitTest` sin fallos en `f614ba7`; la re-comprobación, 228 tests de `A6InFlightCopyTest`, `PlatformSourcesTest` y `AutoBackup*`, 0 fallos.

Los informes de cada parte siguen, tal cual.

---

## Auditoría completa de la 2.1.2, parte A: criptografía, formatos, almacenamiento y pruebas de concepto

**Auditor:** el auditor (parte A). **Rango:** `0a08629..99c4ffb` (rama `ccr-0aa27f95-u038cd`). **Fecha:** 01-12-2026.

### 1. Alcance y método

- **Qué se miró.**
  - Las pruebas de concepto de la revisión de seguridad de la 2.1.1 hecha con la skill pública `security-audit` (V-1, C-1 a C-4, más V-2, que no cambia por decisión del dueño): su test de regresión invertido en `app/src/test`, si reproduce el escenario de verdad y su ejecución.
  - El diff `0a08629..99c4ffb` en:
    - SAF y copias automáticas (`SafBackupTarget`, `BackupFolder`, `AutoBackup`, A6, `replaceTargets`, `importCopies`);
    - `VaultStore` (época `sinceLock`, `openAttachment`, `completeUpgrade`, `destroy`) y `AppContainer` (`newVault`, `destroyActive`, el orden `changingVaults` → `switching` → mutex);
    - `VaultRegistry.pruneOrphans`, `AtomicFile`, `KdfLock`, SLIP-0039 (`Slip39`, `SecretShareRuns`), `crypto/` y `Generator.kt`;
    - los importadores (`folderWithinCap`, `folderNames`, Bitwarden `fieldName`, CSV, `MergePlan` y `ImportMemory`), `BackupCheck`, `Jpeg` y `Png`, y `BiometricVault`/`KeyOpsQueue`.
- **Qué no.** La plataforma, MASVS, la CI y los textos son de la parte B. La ronda de `code-review` en curso es de la parte E.
- **Ya decidido (no se informa otra vez):** CR-1 a CR-5, el KDoc de A-3, y los límites con nombre B1-3, A-4 y A-6.
- **Modelo de amenaza:** el de `audit-common.md`. Aquí pesan sobre todo:
  - un proveedor de documentos hostil;
  - archivos y copias preparados;
  - el bloqueo, la salida de la app y el cambio de maestra a mitad de una operación;
  - la muerte del proceso.
- **Método:**
  - lectura del diff y del código que lo rodea;
  - ejecución de `jvm-check` completo en `/home/user/audit-212` (detached en `99c4ffb`);
  - una prueba de concepto propia para FA-01, compilada en un proyecto Gradle aparte, en la carpeta temporal de la sesión, contra las fuentes del *worktree*. El *worktree* no se tocó (`git status` limpio).
- **Skills aplicadas:** `experto-seguridad-cripto` (SKILL y `references/auditoria.md`, `cripto-moderna.md`), `ingeniero-movil-senior:auditoria-seguridad-movil`, `auditoria-seguridad:auditoria-seguridad` e `ingeniero-movil-senior:desarrollo-movil-senior`.

### 2. Resumen

| ID | Severidad | Hallazgo | Dónde |
|---|---|---|---|
| FA-01 | Bajo | El arreglo de C-2 deja una ventana. Si la maestra cambia entre la comprobación de `masterChanges` y el apunte de la copia (durante la rotación), A6 responde «hecho» y en la carpeta queda una copia que abre con la maestra anterior. Reproducido con una prueba de concepto. | `vault/AutoBackup.kt:902-967`; `AppContainer.kt:971`; `vault/MasterChanged.kt:62` |
| FA-02 | Info | Ningún test fija que `SafBackupTarget.create` y `rename` llamen a `documentOfTree` (V-1). Se prueban la función pura y el efecto de una excepción, pero no la conexión. | `android/SafBackupTarget.kt:48`, `:87`; `app/src/test` |

No hay hallazgos de severidad media, alta ni crítica. Las cinco pruebas de concepto tienen su test invertido, reproducen el escenario de la revisión de la 2.1.1 y pasan.

### 3. Hallazgos

### FA-01 (Bajo): la ventana de C-2 se estrecha, pero no se cierra; ahora está en la rotación

- **Dónde:**
  - `app/src/main/java/app/seguridad/vault/AutoBackup.kt:902`: `val master = store.masterChanges`, leído antes de la instantánea.
  - `:904-907`: la única comparación, justo después de `copyTo`.
  - `:917`: `rotate(...)`, que hace llamadas al proveedor (`list`, `delete`).
  - `:965`: `onResult(recorded)`, el apunte de la copia en `copies`.
  - `:967`: `leftOld`, que solo se rellena en la rama `oldPassword`.
  - `AppContainer.kt:971`: el diálogo de A6 lee `listedCopies` al abrirse.
  - `MasterChanged.kt:62`: `changed()` fija esa lista.
  - `VaultStore.kt:1496`: `_masterChanges += 1`.
- **Qué pasa:**
  1. La copia automática se escribe y se comprueba (`masterChanges` no ha cambiado).
  2. Mientras `rotate` lista la carpeta o borra las copias sobrantes, el usuario guarda una maestra nueva. Con un proveedor en la nube, cada llamada tarda lo que tarda la red.
  3. `ChangeMaster` abre el diálogo de A6 (`onMasterChanged` → `changed()`). El diálogo lee `listedCopies` en ese momento, sin la copia nueva, porque `onResult` aún no ha corrido.
  4. La rotación termina y apunta la copia como una más. No se vuelve a mirar `masterChanges`, `leftOld` queda en `null` y `addOldCopy` no se llama.
  5. Tras desbloquear con la maestra nueva, «Borrar…» borra solo la lista del diálogo y responde sin error.
  6. La copia de la instantánea anterior, cifrada con la maestra antigua, sigue en la carpeta hasta que la rotación por «conservar N» la quite.
- **La copia antes de importar (`AutoBackup.kt:808-824`)** tiene la misma forma, entre la comparación y `onImportCopy`. Ahí la ventana es solo la escritura de los ajustes, y la importación se rechaza igual por R66 (`Stale`).
- **Impacto:** es el mismo de C-2 (Bajo): quien lea la carpeta y conozca la maestra antigua abre esa copia, aunque A6 dijo que había terminado. La ventana ya no dura toda la subida de la copia, sino la rotación, más corta. Hacen falta un cambio de maestra justo en ese momento y un proveedor lento. Severidad baja: probabilidad baja e impacto medio, como C-2.
- **Prueba de concepto (verificada):**
  - Archivo: `FaRotationWindowPocTest` (fuera del repositorio, en la carpeta temporal de la sesión). Copia el `Setup` de `A6InFlightCopyTest` con una carpeta en memoria cuyo primer `list()` después de una escritura llama a `changeMaster` y a `dialog.changed()`: es el `list` de `rotate`, porque `copyTo` solo lista antes de crear.
  - Resultado sobre `99c4ffb`, con el test escrito con la propiedad segura, que **falla**:
    - el gancho corrió;
    - `dialog.replace()` respondió con `answerError == null`;
    - en la carpeta quedó `seguridad-auto-20261026-100100.sgbak`, que `importReplace` abre con la maestra antigua (`AssertionError: copies under the old password left after A6: [seguridad-auto-20261026-100100.sgbak]`).
- **Arreglo propuesto (pequeño, sin campos nuevos):**
  - En `attempt`, después de `onResult(recorded)`, si `store.masterChanges != master` y la copia quedó apuntada (`recorded.copies` contiene `written.id`): `keepOld(uri, written.id)` y `tellOldPassword(uri, written.id)`.
    - `addOldCopy` la añade al diálogo abierto.
    - `withOld` la añade a la siguiente petición de A6 del proceso.
    - Si el diálogo se abrió después de `onResult`, ya la lee de `listedCopies`.
  - Si además hay una petición guardada pendiente, se añade a `replaceTargets`, como hace `oldPassword`.
  - Lo mismo en `copyBeforeNow`, después de `onImportCopy`, con `oldPassword = true`.
  - Otra opción: comparar `masterChanges` dentro del mismo paso que apunta la copia (bajo `settings.update`). Pero `changeMaster` no toma ese cerrojo, así que la comprobación posterior es la que cierra la carrera, en el orden «apuntar y después comprobar».
- **Test:** `A6InFlightCopyTest.changeMasterDuringTheRotationStillJoinsA6`, con la carpeta de la prueba (gancho en el primer `list` tras la escritura). Al final, A6 responde sin error y ninguna copia abre con la maestra antigua. Uno igual para la copia antes de importar, con el gancho en `onImportCopy`.

### FA-02 (Info): falta el test de que V-1 está conectado en `SafBackupTarget`

- **Dónde:** `app/src/main/java/app/seguridad/android/SafBackupTarget.kt:48` (`create`) y `:87` (`rename`). En `app/src/test` solo `BackupFolderTest` prueba `documentOfTree`, y `AutoBackupTest.refusedDocumentFromTheProviderRecordsNoCopy` prueba el efecto de una `FileNotFoundException` simulada.
- **Qué pasa:** `SafBackupTarget` es solo de Android: `jvm-check` no lo compila y no hay test con Robolectric. Si un cambio futuro quitara la llamada a `documentOfTree`, ningún test fallaría. Hoy el código es correcto (ver §4).
- **Arreglo propuesto:** un test sobre el código fuente, como `PlatformSourcesTest`, que exija:
  - en `create`, `documentOfTree(tree.toString(), checked)` entre `createDocument` y `Created(Uri.parse(checked))`;
  - en `rename`, la llamada antes de `doc = Uri.parse(renamed)`.

### 4. Lo comprobado sin hallazgo

**Pruebas de concepto de la revisión de la 2.1.1**

| Hallazgo | Test invertido | ¿Reproduce el escenario real? | Resultado |
|---|---|---|---|
| V-1 | `vault/BackupFolderTest` (8 tests) y `AutoBackupTest.refusedDocumentFromTheProviderRecordsNoCopy` | La revisión no tenía una prueba ejecutable (hacía falta un emulador). Cubre `file:///data/user/0/io.github.egt17baa.seguridad/files/vault/vault.bin`, otra autoridad, otros esquemas, `CONTENT:`, `x@`, `auth@otra`, `:puerto`, la forma de documento (A-2) y un árbol que no lo es. | 8/8 y 1/1 PASS |
| C-1 | `LeaveDuringNewVaultTest` (5) | Sí. «Importar como bóveda nueva» con la salida simulada en la primera lectura de la copia (el escenario de la revisión). «Bóveda nueva» con el cambio aparcado tras un guardado de la bóveda anterior (`GateDispatcher`) y durante `made` (A-5). Exige `Locked` con `LEFT_APP`, que siga bloqueada tras `lockIfIdle()` y el nombre conservado (O-4). Lo complementa `PlatformSourcesTest:1255` (`MainActivity.onStop` llama a `lockOnLeave()`). | 5/5 PASS |
| C-2 | `vault/A6InFlightCopyTest` (15) | Sí, con el escenario completo: el cambio de maestra durante la escritura de la copia. `inFlightCopyThatCannotBeDeletedJoinsA6` comprueba que la copia en curso abre con la maestra antigua (no es una versión debilitada). Al final, ninguna copia de la carpeta abre con la antigua. También cubre la copia antes de importar, la petición guardada, el proveedor que se niega a borrar y la copia fuera del árbol (A-3). No cubre la ventana de FA-01. | 15/15 PASS |
| C-3 | `imports/FolderNameCostTest` (9) | Sí. Una exportación de Aegis con un grupo de 2 000 000 de caracteres compartido por 20 entradas, con la medida de tiempo contra un nombre corto (la revisión medía unos 42 ms por entrada). También: cancelar un plan de 8 000 elementos grandes en `Dispatchers.Default` y la memoria de `importTags`. Cubre todos los lectores: `folderNames` (Aegis, Bitwarden JSON y 2FAS), el `group` antiguo de Aegis y el CSV con `folder` y `collections`. | 9/9 PASS |
| C-4 | `imports/MergePlanJoinerTest` (5) y `tools/qr/LinkSignalsTest` (`zwnjHostIsNotThePlainOne`, `zwjLatinHostIsNotBanco`, 42 en total) | Sí. El dominio persa con ZWNJ de la revisión y «ban‍co.es» con ZWJ: ya no son duplicados de los de sin él, la fila marca «⟨U+200C⟩» y «⟨U+200D⟩», el mismo host con ZWNJ sigue siendo duplicado y un guion blando sigue desapareciendo. | 5/5 y 42/42 PASS |
| V-2 | Ninguno, a propósito | El Generador no cambia (decisión del dueño). Su KDoc lo dice (tarea 13, I-1). | — |

**Concurrencia y ciclo de vida**
- `newVault` (`AppContainer.kt:705-724`): sigue el orden `changingVaults` → `switching` (en `switchTo`) → mutex de la bóveda (`awaitIdle`). `made` corre siempre y `store.lock(LEFT_APP)` va justo después (`:719`). Si falla, `dropVault` va en `NonCancellable`. El punto en que se lee `leavesAtStart` es CR-1, ya en curso.
- `destroyActive` (`AppContainer.kt:739-747`):
  - va en `NonCancellable`, con `changingVaults` → `switching` → el mutex (en `destroy`);
  - comprueba `activeId` y la identidad del `store` antes de `before()` (la huella y los lugares de los selectores);
  - `VaultStore.destroy` comprueba otra vez `active()` bajo su mutex.

  `before()` solo llama a `KeyOpsQueue`, que no toma ninguno de esos cerrojos (KDoc de `KdfLock`), así que no hay inversión de cerrojos.
- `openAttachment` (`VaultStore.kt:1453-1471`):
  - la época se lee antes que nada;
  - si cambió tras descifrar, los bytes se borran y da `null`;
  - si se cancela, también se borran: `plain` se asigna dentro de `withContext(io)`, así que una cancelación al volver también la ve.
- `completeUpgrade(since)` (`VaultStore.kt:680-695`): con la época del momento en que se enseñó el diálogo (`VaultUpgrade.kt:102`). El diálogo sale de la composición al bloquear (`AppNavHost.kt:301-305`), así que una apertura nueva lleva su propia época.
- `sinceLock` (R-4 y B1-2): se lee al pulsar y se compara bajo el mutex en `modifyData`. El valor por defecto (`epoch`) se lee al llamar, antes del mutex, así que nunca es más nuevo que la pulsación.
- `SecretShareRuns` (R-10):
  - con `CoroutineStart.ATOMIC`, el `finally` (`cleanup` y el borrado de `produced`) corre siempre;
  - `derive` comprueba el trabajo de la propia ejecución dentro de `KdfLock.derive`, cuyo bloque no se puede cancelar, y vuelve a comprobarlo al salir, así que un secreto que llega tarde se borra (`SecretShareRuns.kt:78-81`, `:103-106`);
  - el orden de cerrojos (solo `KdfLock`) cumple el KDoc.
- `masterChanges` (`VaultStore.kt:1496`): se escribe bajo el mutex, antes del `lock()`. A8 y la subida a v4 no lo mueven. La comparación de `attempt` y `copyBeforeNow` borra la copia o la añade a las listas de A6 (`oldPassword`, `removed`, `keepOld`, `withOld`, `withImportCopy(oldPassword = true)`). Salvo FA-01, correcto.

**Proveedor de documentos (V-1, R-19)**
- `documentOfTree` (`BackupFolder.kt:63`, `:80-84`): el grupo de la autoridad, `[^/?#@]+`, admite `\`. `Uri.parse` de Android corta la autoridad en `\`, pero entonces el grupo de la expresión ya no es igual a la autoridad del árbol, así que se rechaza. Es el lado seguro.
  - Un prefijo `10@` se acepta como en `treeKey`, pero Android exige `INTERACT_ACROSS_USERS`, que Clavero no tiene.
  - Se usa la cadena comprobada (`Uri.parse(checked)`), no el objeto `Uri` del otro proceso (decisión (b)).
- `delete(id)` solo borra ids que están en `children()`. `open` usa la URI del permiso que coincide (`folderGrant`).

**Almacenamiento y borrado**
- `AtomicFile.writeBytesAtomically` (R-18): borra el `.tmp` si falla la escritura o el `move`, también con `CancellationException` o un `Error`, y vuelve a lanzar el error original. No toca una carpeta que esté en su lugar.
- `VaultRegistry.pruneOrphans` (R-17):
  - solo con la lista leída entera de su archivo (`whole`);
  - solo carpetas con nombre de id y fuera de la lista, nunca `files/vault/`;
  - bajo el mutex del registro y, desde `forgetOrphanVaults`, bajo `changingVaults`, el mismo cerrojo que `newVault` y `deleteVault`. No hay carrera con una creación: `create` escribe la lista antes de que exista la carpeta.
- `BiometricVault.clear` con `commit = true` (R-15), como `disable`.
- La rotación (R-16 y B1-4):
  - solo borra el temporal propio de esta copia, o los de más de 24 h, o cualquiera si ninguna otra bóveda usa la carpeta;
  - un nombre cuya fecha no se lee nunca se borra;
  - un temporal reciente que queda mantiene la petición de A6.

**Topes ante entradas hostiles (decisión (a))**
- `folderWithinCap`: aplicado en todos los lectores con carpetas (`grep folderNames|folderWithinCap`).
- `planMerge` comprueba `checkCancelled` por cada entrada y cada elemento, y `importTags` se calcula una vez por lista de carpetas. Un repetido se cuenta antes de medirlo.
- `planMergeOrNoMemory` deja salir la `CancellationException` y solo captura `OutOfMemoryError`.
- Bitwarden `fieldName` (R-23): queda en una línea, con el tope `MAX_TITLE`, sin partir un par sustituto, y un nombre mal formado sigue marcándose `BROKEN`.
- `Jpeg` y `Png` (R-21): contador `MAX_IMAGE_PIECES` antes de leer cada pieza.
- `Slip39` (R-22): `groupIndex < groupCount`.
- `attachmentNotInCopy` (R-20): `plainReportText` con 120 unidades.

**Criptografía y formatos**
- `crypto/`: solo cambian KDoc (`SecretKeySpec`, `decryptStream`, `FileMessage`). Ningún algoritmo, parámetro, AAD ni formato cambia (`SG1:`, `.sgenc`, `seguridad-vault`, `seguridad-backup`, ajustes).
- `Generator.kt` (R-31): el auditor comprobó las cifras del KDoc calculando la entropía exacta de la regla «uno de cada tipo» con los cuatro conjuntos (26 + 26 + 10 + 27): diferencias de 1,099, 0,546 y 0,232 bits a 8, 12 y 20 caracteres, como dice el KDoc (1,1, 0,5 y 0,2). En `eff_large_wordlist.txt` (7 776 palabras) solo «drop-down», «felt-tip», «t-shirt» y «yo-yo» llevan guion, y «drop», «felt», «tip», «t» y «yo» no son palabras de la lista. La frase se lee de una sola manera, como dice el KDoc.
- `KdfLock`: un solo cerrojo justo en todo el proceso, con el bloque en `NonCancellable`. SLIP-0039 entra sin llamar a la bóveda.
- `LinkSignals` (C-4): ZWNJ y ZWJ nunca pasan por `IDN`, `normalizeLabel` los conserva y quita los demás invisibles, y `PUNYCODE` y `HIDDEN_CHARS` saltan.

### 5. Tests ejecutados

| Comando (en `/home/user/audit-212`, `99c4ffb`, `ANDROID_HOME=/home/user/android-sdk`) | Resultado |
|---|---|
| `./gradlew -p jvm-check test --no-daemon --max-workers=1` (completo) | BUILD SUCCESSFUL en 7 min 10 s: 2 734 PASSED, 0 FAILED. Entre ellos, los de las pruebas de concepto: `LeaveDuringNewVaultTest` 5/5, `A6InFlightCopyTest` 15/15, `FolderNameCostTest` 9/9, `MergePlanJoinerTest` 5/5, `BackupFolderTest` 8/8, `LinkSignalsTest` 42/42, `AutoBackupTest.refusedDocumentFromTheProviderRecordsNoCopy` 1/1, `PlatformSourcesTest` (incluido `lockOnLeave`) |
| Prueba de concepto de FA-01: un proyecto Gradle aparte en la carpeta temporal, con `app/src/main/java` del *worktree* y `OneTargetBackup.kt` copiado, ejecutado con `./gradlew -p <carpeta> test` | 1 test, FAILED con la propiedad segura, que confirma FA-01 (`copies under the old password left after A6: [seguridad-auto-20261026-100100.sgbak]`) |

`:app:testDebugUnitTest` no se ejecutó en esta parte (no se pidió). Los tests de las pruebas de concepto son todos de `jvm-check`.

### Revisión experto-seguridad-cripto

- **Cifrado:** sin cambios en primitivas, parámetros ni formatos. AES-256-GCM, Argon2id, PBKDF2 de SLIP-0039 y HPKE siguen igual (`crypto/Crypto.kt:372-378`, solo un comentario). La limitación de `SecretKeySpec` queda documentada y se acepta.
- **Borrado de secretos:**
  - `openAttachment` borra los bytes tras un bloqueo o una cancelación (`VaultStore.kt:1458-1469`);
  - `SecretShareRuns` borra lo que llega tarde (`:103-106`);
  - `AtomicFile` borra el temporal con los datos nuevos (`core/AtomicFile.kt:27-33`).
- **Proveedor hostil (V-1):** se cierra el camino a los propios archivos de la app y a otra autoridad (`SafBackupTarget.kt:48`, `:87`; `BackupFolder.kt:80-84`). Queda A-3/A-4 como límite con nombre.
- **C-2:** arreglado en el camino de la escritura (`AutoBackup.kt:902-908`). FA-01 deja una ventana menor en la rotación, con el mismo impacto: el aviso de A6 dice «hecho» y queda una copia que abre con la maestra antigua (prueba de concepto verificada).
- **Entradas hostiles:** topes antes de trabajar (`ImportJson.kt:353`, `:369`; `Jpeg.kt:80-81`; `Png.kt:95-96`; `Slip39.kt:173`; `BitwardenJson.kt:158-168`) y plan cancelable (`MergePlan.kt:137`, `:150`, `:173`; `ImportMemory.kt:24-31`).

### Revisión Ingeniero Móvil Senior

- **Corrutinas:**
  - `NonCancellable` solo donde un corte deja un estado roto: `destroyActive` (`AppContainer.kt:739`), `destroy` (`VaultStore.kt:1798`) y `dropVault`, como antes;
  - `ATOMIC` en `SecretShareRuns` para garantizar la limpieza;
  - `ensureActive` del que llama en el plan.
- **Orden de cerrojos:** el mismo en todos los caminos, `changingVaults` → `switching` → mutex de la bóveda → `KdfLock` (`AppContainer.kt:736-737`; `KdfLock.kt:34-37`). `KeyOpsQueue` no toma ninguno.
- **Ciclo de vida:**
  - `MainActivity.onStop` pasa por `lockOnLeave()` con la misma condición que antes (`MainActivity.kt:146`);
  - el diálogo de la subida sale de la composición al bloquear (`AppNavHost.kt:301-305`);
  - los selectores ponen `keepOpenOnce = false` al volver (`VaultAttachments.kt:64`, `:85`; `VaultUpgrade.kt:109`).
- **Rendimiento:**
  - la memoria de `importTags` hace el plan lineal;
  - `folderInUseByAnother` recorre como mucho 10 × 3 destinos por rotación;
  - `pruneOrphans` corre una vez al arrancar, fuera del hilo principal (`SeguridadApp.kt:81`, `Dispatchers.IO`).
- **Testabilidad:** FA-02. `SafBackupTarget` no tiene test de la conexión con V-1.

### Textos para el Abogado Digital (revisión final)

- Esta parte no añade ni cambia textos.
- El arreglo propuesto de FA-01 no necesita textos nuevos. Usa los de A6 que ya existen; la copia solo se une a sus listas.
- Para tenerlo presente: si FA-01 se arregla después de la revisión del Abogado, la promesa de C-2 de las notas de la 2.1.2 («la copia hecha con la maestra que se acaba de cambiar se borra») solo es del todo cierta con el arreglo. Si no se arregla, debería decir que queda un caso más estrecho.

---

## Auditoría completa de la 2.1.2, parte B: MASVS v2 grupo a grupo y la plataforma

**Auditor:** el auditor (parte B). **Rango:** `git diff 0a08629..99c4ffb` (rama `ccr-0aa27f95-u038cd`). Solo lectura: sin Gradle (la parte A usa el *worktree*), sin commits ni cambios de código.

### 1. Alcance y método

- **Qué se ha mirado:** los 140 archivos del rango, con foco en lo que toca la plataforma: el ciclo de vida y el bloqueo (`MainActivity`, `AppContainer.lockOnLeave`/`newVault`/`destroyActive`, `QrHandoff`, `QrInspectScreen`, `OtpQrScreen`, `CodesSession`, `PhotoCleanScreen`, `RedactScreen`, `CipherSessions`, `ClipboardNotice`, `TwoStepCopy`, todos los selectores con `VaultLock.keepOpenOnce`), la suplantación visual (`LinkSignals`, `QrView`, `MergePlan.markJoiners`, `FormHelpers.titleFromUrl`, `Contacts.checkIncomingCard`, `ContactsView`, `EntryForm.loadFields`), el almacenamiento (`SafBackupTarget`, `BackupFolder`, `AtomicFile`, `VaultRegistry.pruneOrphans`, `BiometricVault.clear`, `AutoBackup` C-2/R-13/R-16), el manifiesto, los recursos y Gradle, la CI (`.github/workflows/build-apk.yml`, `scripts/check-tag-order.sh`, `scripts/check-manifest.sh`) y los textos publicados del rango (`README.md`, `docs/privacidad.html`, `docs/PUBLICAR.md`; `docs/ficha-google-play.md` no cambia).
- **Qué no:** la criptografía y los formatos a fondo (parte A), la ronda de `code-review` en curso (parte E). Lo ya decidido (CR-1 a CR-5, A-3 KDoc, B1-3, A-4, A-6) no se informa.
- **Modelo de amenaza:** el de `audit-common.md` (móvil desbloqueado tras el bloqueo; otra app, también un proveedor de documentos hostil y una que dibuja encima; quien mira la pantalla; archivos, copias, QR y tarjetas preparados; la red hasta HIBP; la muerte del proceso; bloqueo, cambio de bóveda e importación a mitad; la CI con etiquetas preparadas).
- **Método:** lectura del diff archivo por archivo con las listas de `experto-seguridad-cripto` (`references/auditoria.md`), MASVS v2 (`auditoria-seguridad-movil`), `auditoria-seguridad` y `desarrollo-movil-senior`; búsqueda de patrones en las líneas añadidas (`Log.`, `println`, `Intent(`, `startActivity`, `exported`, `WebView`, `MODE_WORLD`, `rememberSaveable`, `SavedStateHandle`, `Bundle`, `FLAG_SECURE`: ninguna coincidencia); y una ejecución de `scripts/check-tag-order.sh` en un repositorio git de prueba (§5).

### 2. Resumen

| ID | Severidad | Hallazgo | Dónde |
|---|---|---|---|
| FB-1 | Info | El comentario del paso «Check that the tag is the newest version» dice que el commit desciende del de la etiqueta más nueva, pero el script (B2-1) exige el de **todas** | `.github/workflows/build-apk.yml:67-73` |
| FB-2 | Info | «Pruebas de la 2.1.2» propone instalar el APK de depuración «encima de la 2.1.1», lo que Android rechaza si la 2.1.1 instalada es la firmada | `README.md:499` (y `:502`, `:517`) |

Ningún hallazgo Crítico, Alto, Medio ni Bajo en la parte B.

### 3. Hallazgos

### FB-1 (Info) — Comentario del workflow desfasado respecto a B2-1

- **Dónde:** `.github/workflows/build-apk.yml:67-73` (en `99c4ffb`): «a v* tag is signed only if it is exactly vX.Y.Z, newer than every other vX.Y.Z tag (…) and on a descendant of the newest one's commit».
- **Qué pasa:** tras B2-1, `scripts/check-tag-order.sh:46-52` comprueba que el commit desciende del de **cada** `vX.Y.Z` anterior (`for t in $earlier; … git merge-base --is-ancestor "$t^{commit}" "$sha"`), no solo del de la más nueva. El código es más estricto que el comentario; `README.md` y `docs/PUBLICAR.md` ya dicen «todas».
- **Impacto:** ninguno en la seguridad (el comportamiento es el correcto y más estricto); solo puede confundir a quien revise el workflow.
- **Arreglo propuesto:** «… and on a descendant of the commit of every earlier vX.Y.Z tag (final review, B2-1)».
- **Test:** no hace falta; si se quiere, `WorkflowHardeningTest` puede fijar la frase.

### FB-2 (Info) — La prueba en el móvil con el APK de depuración «encima de la 2.1.1»

- **Dónde:** `README.md:499`: «Con el APK de depuración de la rama o, mejor, con el firmado de la 2.1.2 (…), en el móvil, instalado encima de la 2.1.1 con una bóveda de prueba». `app/build.gradle.kts:59-61` dice lo contrario para el caso habitual: «A debug APK still never updates a signed one: Android refuses an update with another certificate.»
- **Qué pasa:** con la 2.1.1 firmada instalada (la publicada), el APK de depuración no se instala encima (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`); solo valdría sobre una 2.1.1 de depuración. A la vez, la prueba de `README.md:517` («con el APK de depuración y `adb`») necesita el de depuración para `run-as`. El texto no afirma nada falso sobre el código de la app, pero la instrucción no se puede seguir tal cual en el caso normal, y `:502` («encima de la 2.1.1: se abre con la maestra y, si estaba activada, con la huella») solo tiene sentido con el firmado.
- **Impacto:** ninguno en la seguridad; riesgo de que el dueño desinstale la 2.1.1 (y pierda la bóveda de prueba o la real, si no exportó) para poder instalar el de depuración.
- **Arreglo propuesto:** «Con el APK firmado de la 2.1.2 (…), instalado encima de la 2.1.1 (…). Las pruebas que dicen “con el APK de depuración” van aparte, sobre una instalación de depuración (el de depuración no se instala encima de una versión firmada).»
- **Test:** no aplica (documentación).

### 4. Lo comprobado sin hallazgo

### MASVS-STORAGE
- **Escritura atómica (R-18):** `core/AtomicFile.kt:20-35` borra el `.tmp` (solo si es archivo) ante cualquier `Throwable` de la escritura o del `move`, y relanza el primero. Correcto.
- **Huella (R-15):** `android/BiometricVault.kt:212-213`, `edit(commit = true)` antes de borrar la clave: un proceso muerto no deja el blob sin su clave.
- **Carpetas huérfanas (R-17):** `vault/VaultRegistry.kt:156-169` solo borra `files/vaults/<id>` con `VAULT_ID` y si la lista se leyó entera del archivo (`fromFile`, `Read.whole`); `AppContainer.forgetOrphanVaults` la llama bajo `changingVaults`, el mismo cerrojo que `newVault`, así que una bóveda a medio crear nunca se toma por huérfana. B1-3 (`files/vault/`) es límite con nombre.
- **Copias en la carpeta compartida (R-16, B1-4, C-2):** `vault/AutoBackup.kt` solo borra temporales con los nombres propios (`TEMP_STAMP`) y, con otra bóveda en la carpeta, solo los de más de 24 h; la copia hecha con la maestra anterior se borra si está listada (`removed`, que exige verla antes en la carpeta, A-3) y si no se puede, queda en `copies`/`importCopies` y en `oldLeft` para A6. Coincide con lo que dicen `README.md` y `docs/privacidad.html` («la app la borra al terminar … si no puede, la deja apuntada para que la quiten la rotación o, si lo pides, el reemplazo»).
- **Secretos en memoria:** el nombre del archivo descifrado pasa al `FileCryptoSession` (`tools/cipher/CipherSessions.kt:118-134`) en una celda de `ComposeCells` (`ui/screens/ScreenGuardWiring.kt:28-38`, `mutableStateOf`, nunca un `Bundle`) y `wipe()` lo olvida (R-12). `PhotoCleanScreen.kt:183-199` y `RedactScreen.kt:273-297` ponen a cero los bytes leídos en `finally` (R-33); comprobado que la copia limpia es siempre un arreglo nuevo (`Jpeg.kt:35`, `Png.kt:27`, `Webp.kt:144-145,190`, `heifToJpeg`), así que el `fill(0)` no estropea lo que se guarda. `CodesSession.kt:222-236` no guarda un `failedWrite` si hubo un `wipe` desde `beginWrite` (R-11).
- **Portapapeles (R-7):** `tools/ClipboardNotice.kt:96-114` y `tools/TwoStepCopy.kt:44-99` comparan la época y además `VaultStore.generation` (sube con «Importar copia» sobre la bóveda abierta). `AppContainer.kt` (bloque de `clipboardNotice`/`twoStepCopy`) pasa `vault.generation` de la bóveda activa; un cambio de bóveda ya sube la época.
- Sin `Log.`, `println`, `rememberSaveable` ni `Bundle` nuevos en `app/src/main` (búsqueda sobre las líneas añadidas del diff).

### MASVS-CRYPTO (solo plataforma)
- No cambia ningún uso de Keystore ni de StrongBox salvo el `commit` de R-15. `crypto/Crypto.kt`, `FileCrypto.kt`, `pk/FileMessage.kt` y `Generator.kt` solo cambian en KDoc (decisiones de diseño §6, R-31). `KdfLock` incorpora SLIP-0039 (R-10): `tools/slip39/SecretShareRuns.kt:56-83` lanza con `CoroutineStart.ATOMIC`, comprueba la cancelación con el `Job` de la ejecución dentro del bloque no cancelable del cerrojo, y `combine` pone a cero el secreto producido si la ejecución se canceló (`produced`).

### MASVS-AUTH
- **C-1:** `AppContainer.lockOnLeave` (`AppContainer.kt:254-257`) cuenta la salida antes de bloquear; `MainActivity.onStop` lo llama con las mismas condiciones que antes (`!keepOpenOnce && !isChangingConfigurations`). `newVault` lee `leavesAtStart` (CR-1 ya trata el orden respecto a `changingVaults`) y, si hubo salida, bloquea la nueva con `LEFT_APP` tras `made`. Una salida después de la comprobación ya cae sobre la bóveda nueva, que es la activa. README «Pruebas de la 2.1.2, C-1» describe eso.
- **R-3/B1-1:** `AppContainer.destroyActive` comprueba que la bóveda sigue siendo la activa bajo `changingVaults` + `switching`, en `NonCancellable`, y solo entonces desactiva la huella y olvida los lugares de los selectores (`VaultScreen.kt` «Borrar bóveda»).
- **R-5:** todos los selectores que ponen `keepOpenOnce = true` lo quitan en su *callback* (lista completa en §5: `VaultBackup`, `ImportScreen`, `BackupCheckScreen`, `VaultUpgrade`, `VaultAttachments`, `VaultPickerScreen`, `PkActionsScreen`, `SettingsScreen`, `VaultEntryScreen`, `QrInspectScreen`, `ContactAddScreen`); además `MainActivity.onStart` lo pone a `false` siempre. Los selectores de herramientas que no tocan la bóveda (Hashes, Limpiar foto, Tachar, Cifrar texto/archivo, imagen de QR) no lo ponen, así que salir hacia ellos bloquea, como antes. El texto nuevo del README («Bloqueo: … como muy tarde al volver a Clavero y antes de enseñar nada») es cierto: `MainActivity.onStart` llama a `vault.lockIfIdle()` antes de nada y `AWAY_BACKSTOP_MS` es 2 min (`VaultStore.kt:1906`).
- **R-8:** `EntryEditSession.beginOtpRead/finishOtpRead/otpReadIsCurrent` (`vault/EntryForm.kt:800-819`) y su uso en `VaultEntryScreen.kt:679-683,818-827`: un escaneo tras un bloqueo o tras `clear()` no rellena el formulario.
- **Época del toque (R-4, B1-2):** cada acción sobre entradas lee `store.lockEpoch` en el `onClick` y la pasa al almacén (`ContactAddScreen`, `ContactDetailScreen`, `IdentityScreen`, `VaultEntryScreen`, `EntryHistoryScreen`, `VaultAttachments`, `CodesScreen`, `VaultUpgrade` con `shownAt`).

### MASVS-NETWORK
- Ningún archivo de `net/` en el rango; manifiesto sin cambios (abajo), sin `networkSecurityConfig` nuevo (C-6 sigue como riesgo con nombre). El único host sigue siendo `api.pwnedpasswords.com`.

### MASVS-PLATFORM
- **Manifiesto, recursos y Gradle:** `git diff 0a08629..99c4ffb -- app/src/main/AndroidManifest.xml app/src/main/res gradle/ build.gradle.kts settings.gradle.kts` vacío; `app/build.gradle.kts` solo cambia `versionName` (2.1.2) y un comentario. Sin permisos, componentes exportados ni dependencias nuevas; `FLAG_SECURE` intacto (`MainActivity.onCreate`, `secureWindow()`).
- **Proveedor de documentos hostil (V-1):** `android/SafBackupTarget.kt:37-49,83-97` solo usa la URI devuelta si `documentOfTree` (`vault/BackupFolder.kt:80-84`) la acepta: esquema `content`, autoridad del árbol (sin el prefijo `<usuario>@`) y forma de documento; y usa la cadena comprobada (`Uri.parse(checked)`), no el objeto del otro proceso. Un `file:` o una autoridad ajena da `FileNotFoundException`. Un prefijo de otro usuario en la misma autoridad lo rechaza Android (falta `INTERACT_ACROSS_USERS`). A-2, A-3 y A-4, ya tratados.
- **Permisos de carpeta (R-19):** `SafBackupTarget.open` usa la URI del permiso concedido (`folderGrant`), y `releaseFolder` suelta también las grafías equivalentes, solo cuando `folderInUse` (con `sameFolder`) dice que ningún destino de ninguna bóveda la usa.
- **QR (R-9, R-6):** `QrHandoff.claim/clearUnclaimed` (`tools/qr/QrHandoff.kt:21-51`) y el `DisposableEffect` del inspector (`QrInspectScreen.kt:139-144`, que respeta `isChangingConfigurations`). Cada destino toma o reclama el texto en su primera composición (`ContactAddScreen.kt:107` con `remember`, `PkActionsScreen.kt:589` `claim`, y los `ViewModel` de 2FA y wifi construyen `QrPendingText` en su `init`, `QrInspectScreen.kt:366-372,443-449`), antes del `onDispose` del inspector. `OtpQrScreen.kt:76-77` oculta el QR en `ON_STOP`.
- **Suplantación visual (C-4):** `LinkSignals.mapLabel/normalizeLabel` (`tools/qr/LinkSignals.kt:169-219`) conservan ZWNJ/ZWJ en la etiqueta, así que el host deja de ser «banco.es», salta `PUNYCODE` y el inspector los marca (`QrView.kt:254-262`, `visibleText`). `MergePlan.shownUrl` los marca en la fila del duplicado (`markJoiners`, `imports/MergePlan.kt:699-718`) y, como `urlHost` usa el mismo `parseLink`, una URL con ZWJ ya no es duplicado de la entrada sin él (lo que dice el README). `titleFromUrl` es CR-2 (ya en curso).
- **Contactos (R-24, R-25, B2-2, B2-3):** `checkIncomingCard` (`vault/Contacts.kt:226-247`) compara con `contactNameKey` (`compareKey` en NFKC, sin invisibles, en minúsculas) y da `NameIsMine` antes que el homónimo; la huella que se enseña es la del contacto homónimo, nunca la propia (`ContactsView.kt:221-228`); el nombre propuesto que no cabe queda vacío (`suggestedNewName`). Las letras parecidas son límite con nombre (`SIMILAR_NAME_WARNING`).
- **Formulario (R-26):** `EntryForm.loadFields` (`vault/EntryForm.kt:340-356`) nunca pone un campo `HIDDEN` en un campo visible de la plantilla: va a los campos propios, oculto.

### MASVS-CODE
- **Entradas hostiles (C-3, R-21 a R-23):** `folderWithinCap` (`imports/ImportJson.kt:354`, `MAX_TITLE` = 1024 en `ImportLimits.kt:15`) en todos los lectores con carpetas (`folderNames` para Bitwarden JSON, Aegis y 2FAS; la columna `folder`/`collections` del CSV; el `group` antiguo de Aegis); `planMerge` comprueba la cancelación por cada entrada y elemento y memoriza `importTags` (`MergePlan.kt:120-178,234-251`); `fieldName` pone en una línea y corta el nombre de un campo propio (`BitwardenJson.kt:158-168`); topes de piezas en JPEG/PNG (`Jpeg.kt:77-81`, `Png.kt:92-96`, `MAX_IMAGE_PIECES` = 65 536); índice de grupo en SLIP-0039 (`Slip39.kt:172-173`).
- Dependencias: `gradle/` sin cambios (verification-metadata y catálogo iguales).

### MASVS-RESILIENCE y MASVS-PRIVACY
- Sin cambios en R8, en la ofuscación ni en la detección de entorno. Sin datos nuevos recogidos ni enviados; la política (`docs/privacidad.html`) solo añade la frase de la copia hecha con la maestra anterior, que coincide con el código (STORAGE, arriba). La fecha de la política, el día de la fusión (O-7).

### CI
- **Inyección:** el nombre de la etiqueta llega al script por `GITHUB_REF_NAME` (variable de entorno, no `${{ }}` en `run:`), y se valida con `^v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$` antes de usarlo; el bucle sobre `$earlier` solo ve etiquetas que cumplen esa expresión (sin espacios ni comodines). `release-apk` usa `${{ github.ref_name }}` solo en `with:`.
- **Permisos y secretos:** `permissions: contents: read` global; los dos pasos nuevos no leen secretos y van antes de compilar o firmar (`build-firma` por el ancla `&build-steps`, con `github.job != 'build'`; `play-bundle` antes del *wrapper*). `git fetch --tags --force` va con `persist-credentials: false`: en un repositorio público funciona sin credenciales; si fallara, el paso falla y no se firma (cerrado ante el fallo).
- **Mayúsculas:** `startsWith()` de GitHub no distingue mayúsculas, así que una `V2.1.0` que dispare el flujo entra en `build-firma` y el script la rechaza (la expresión exige `v` minúscula). Lo dice `docs/PUBLICAR.md`.
- **AAB (R-29):** `check-manifest.sh` exige un solo módulo `base`, saca su manifiesto proto y `resources.pb` a un APK proto temporal (borrado con `trap … EXIT`) y le pasa las mismas comprobaciones; un fallo de `unzip` da salida 2. En `play-bundle` va después de borrar el almacén y antes de subir el artefacto.
- Una ejecución a mano desde `main` no pasa por la comprobación de la etiqueta: documentado en `README.md` y `docs/PUBLICAR.md` §3.

### Textos publicados del rango
- Las afirmaciones nuevas de `README.md` (2.1.2: C-1, C-2, C-3, C-4, V-1, «no cambia ningún formato», «el manifiesto solo cambia en `versionName` y en el `versionCode`», el bloqueo con el selector), de `docs/privacidad.html` y de `docs/PUBLICAR.md` se han contrastado con el código citado arriba: ninguna es falsa. El README describe la revisión como «hecha por el propio proyecto con un método público (no es una auditoría independiente)», conforme a O-1. Única salvedad, FB-2 (una instrucción de prueba, no una afirmación sobre el código).

### 5. Tests ejecutados y resultado

- Sin Gradle (instrucción de la parte B).
- `scripts/check-tag-order.sh` ejecutado contra un repositorio git de prueba en el *scratchpad* (etiquetas `v2.1.0`, `v2.1.1`, `V2.1.9`, `v2.1.5-rc1`, una rama lateral):
  - `v2.1.2` en un descendiente de `main` → 0 (firma);
  - `v2.1.1` repetida (no mayor) → 1;
  - `v2.1.3` en una rama que no desciende de `v2.1.1` → 1;
  - `V2.1.3`, `v2.1.3-rc1`, `v2.01.3`, `vprueba` → 1;
  - `v2.1.2` con una `v9.0.0` suelta en otra rama → 1 (lo que `docs/PUBLICAR.md` pide: borrar la etiqueta rechazada antes de la siguiente).
  `V2.1.9` y `v2.1.5-rc1` no cuentan como anteriores (la `v2.1.2` pasa con ellas presentes).
- Búsqueda de patrones de riesgo en las líneas añadidas de `app/src/main`: ninguna coincidencia.

### Revisión experto-seguridad-cripto

- Modelo de amenaza aplicado por grupos MASVS; cada control nuevo tiene su evidencia `archivo:línea` en §4. Ningún hallazgo de seguridad confirmado en la parte B; FB-1 y FB-2 son de documentación.
- Proveedor hostil (V-1): la validación usa la cadena comprobada, no el `Uri` del otro proceso (TOCTOU cerrado, decisión (b)); autoridad comparada sin el prefijo de usuario (`vault/BackupFolder.kt:80-84`).
- Comparaciones de nombres para suplantación (`compareKey`, `contactNameKey`) solo comparan, no cambian lo guardado (R9, R10); las letras parecidas quedan como límite con nombre (CWE-1007, documentado).
- CI: sin inyección de expresiones (CWE-78/CWE-94 descartados: `GITHUB_REF_NAME` validado antes de usarlo), mínimo privilegio, comprobación antes de cualquier secreto (`.github/workflows/build-apk.yml:74-77,314-318`).
- Secretos en memoria: puesta a cero en `finally` (R-33) sin afectar a la salida (arreglos nuevos verificados).

### Revisión Ingeniero Móvil Senior

- Ciclo de vida: `MainActivity.onStop` (`MainActivity.kt:131-147`) sigue respetando `isChangingConfigurations` y `keepOpenOnce`; el bloqueo pasa por `AppContainer.lockOnLeave`. `DisposableEffect` del inspector y `LifecycleEventEffect(ON_STOP)` en `OtpQrScreen` usados correctamente; el estado secreto vive en `ViewModel`/sesiones con `mutableStateOf`, nunca en estado guardado.
- Concurrencia: `destroyActive` y `newVault` con el orden de cerrojos documentado (`changingVaults` → `switching` → el de la bóveda), en `NonCancellable`; `SecretShareRuns` con `CoroutineStart.ATOMIC` para que el `finally` de limpieza corra siempre; `planMerge` cancelable (`ensureActive` por elemento).
- Compose: `key(h.changedAt)` en las contraseñas anteriores (R-27) para que «Mostrar» siga a su fila; `remember { QrHandoff.take(...) }` para tomar en la primera composición.
- Compilación y publicación: manifiesto, recursos y dependencias sin cambios; `check-manifest.sh` también sobre el AAB.

### Textos para el Abogado Digital (revisión final)

- `README.md:499` (encabezado de «Pruebas de la 2.1.2»): si se aplica FB-2, la frase cambia («Con el APK firmado de la 2.1.2 … Las pruebas que dicen “con el APK de depuración” van aparte, sobre una instalación de depuración»).
- Sin textos nuevos de la interfaz en la parte B más allá de los ya listados por las tareas (`IMPORT_COPY_MASTER_CHANGED`, el aviso de `NameIsMine` «Esta tarjeta lleva tu nombre», `QR_*` sin cambios); todos se han contrastado con el código y son ciertos.

---

## Re-revisión de la ronda de arreglos de `code-review` (2.1.2) y auditoría, parte E (el diff de la ronda)

**Rango:** `99c4ffb..9240ab5` (`791ff55`, `9d677ae`, `da4b453`, `851fc32`, `5650bd6`, `9240ab5`; `420b9d8` es el informe de `security-review`, solo documento). Solo lectura: no se ejecutó Gradle ni ningún test (otro agente compila en el mismo árbol); lo de los tests se apoya en `cr-fixes-report.md` y en la lectura del código.

**Modelo de amenaza:** el de `audit-common.md`: quien tiene el móvil desbloqueado tras el bloqueo; otra app (proveedor de documentos hostil, una que dibuja encima); un enlace o un archivo preparados; el bloqueo, la salida de la app o el cambio de bóveda a mitad de una operación; la CI con etiquetas preparadas.

### Veredicto

**Con hallazgos, solo menores.** CR-1 a CR-5 y el KDoc de A-3 están hechos como se pidió y son ciertos. La ronda no abre ningún fallo nuevo de concurrencia, de orden de cerrojos ni de época. Los dos textos reutilizados (`SAVE_LOCKED`, `HISTORY_ALL_LOCKED`) son ciertos en cada sitio nuevo. Quedan dos menores de documentación (KDoc) y un nit de comentario; por la regla «Detalles menores: se arreglan todos», conviene arreglarlos antes del PR. Ninguno cambia el comportamiento.

## §2 Resumen

| ID | Severidad | Hallazgo | Dónde |
|---|---|---|---|
| E-1 | Bajo (documentación) | El KDoc de `storeSaveErrorText` queda suelto: `lockedSinceText` se insertó entre él y su función, así que `storeSaveErrorText` se queda sin KDoc y `lockedSinceText` tiene dos bloques seguidos | `app/src/main/java/app/seguridad/vault/VaultStore.kt:1845-1858` |
| E-2 | Info (documentación) | Los KDoc de `SAVE_LOCKED` («The editor's save found the vault locked») y `HISTORY_ALL_LOCKED` («The vault locked before the history was cleared») solo nombran su uso de antes; ahora también salen al mover entradas y al borrar una carpeta | `app/src/main/java/app/seguridad/vault/TrashTexts.kt:123`, `:149` |
| E-3 | Info (comentario) | El comentario de CR-1 dice que el mutex lo retienen «forgetOrphanVaults or pruneOrphans». `pruneOrphans` toma el mutex del registro, no `changingVaults`; corre dentro de `forgetOrphanVaults`, que sí lo toma | `app/src/main/java/app/seguridad/AppContainer.kt:706-708` (ver `:857-860` y `VaultRegistry.kt:156`) |

## §3 Hallazgos

### E-1 (Bajo, documentación): KDoc suelto de `storeSaveErrorText`
- **Dónde:** `VaultStore.kt:1845-1850` (el KDoc «2.0, re-review N-1 of task 3…» de `storeSaveErrorText`), `:1851-1855` (el KDoc nuevo), `:1856` (`lockedSinceText`), `:1858` (`storeSaveErrorText`).
- **Qué pasa:** Kotlin une a una declaración solo el último KDoc que la precede. El de `storeSaveErrorText` queda como un comentario suelto delante del de `lockedSinceText`, y `storeSaveErrorText` se queda sin documentación.
- **Impacto:** ninguno en el comportamiento. Quien lea el código ve dos KDoc seguidos para una función de una línea, y `storeSaveErrorText` (filtro de qué mensajes llegan a la pantalla, N-1 y CR-6 de la 2.0) pierde su explicación.
- **Arreglo propuesto:** mover `lockedSinceText` con su KDoc delante del KDoc de `storeSaveErrorText`, o detrás de la función. Es un cambio de sitio, sin cambiar el código.
- **Test:** no hace falta.

### E-2 (Info, documentación): los KDoc de los textos reutilizados
- **Dónde:** `TrashTexts.kt:123` (`/** The vault locked before the history was cleared: nothing changed. */`) y `:149` (`/** The editor's save found the vault locked. */`).
- **Qué pasa:** desde CR-3 los dos textos también salen en `VaultOrganize.kt:172`, `:181`, `:415`, `VaultEntryScreen.kt:377` y `VaultList.kt:457`. Los textos son ciertos ahí (ver §4), pero su KDoc no lo dice, y quien cambie la frase pensando solo en el historial o en el editor puede volverla falsa para borrar una carpeta o mover entradas.
- **Arreglo propuesto:** añadir a cada KDoc «también al mover entradas (code-review CR-3)» y «también al borrar una carpeta (code-review CR-3)».

### E-3 (Info, comentario): quién retiene `changingVaults`
- **Dónde:** `AppContainer.kt:706-708`.
- **Qué pasa:** «held, for instance, by forgetOrphanVaults or pruneOrphans at the start». `forgetOrphanVaults` (`:857`) toma `changingVaults` y llama a `registry.pruneOrphans()` (`:860`); `pruneOrphans` por sí solo toma `VaultRegistry.mutex` (`VaultRegistry.kt:156`). También lo retienen `destroyActive` (`:751`) y `deleteVault` (`:797`).
- **Arreglo propuesto:** «held, for instance, by forgetOrphanVaults (with its pruneOrphans) at the start, or by a deletion».

## §4 Lo comprobado sin hallazgo

### CR-1: `newVault` lee `leaves` antes de esperar `changingVaults`
- `AppContainer.kt:709` lee `leaves.get()` fuera del mutex; `:710` entra en `changingVaults.withLock`; el cuerpo (`newVaultLocked`, `:714-736`) es el de antes, entero bajo el mutex; la comparación sigue en `:730`, después de `made`.
- `lockOnLeave` (`:254-257`) incrementa `leaves` antes de bloquear, siempre. Así, una salida en cualquier momento posterior a la lectura, también mientras se espera el mutex, hace que `leaves.get() != leavesAtStart` y la bóveda nueva quede bloqueada con `LEFT_APP`.
- **Caso real:** con otra bóveda con archivo, una salida mientras se espera bloquea la de antes, y `canAddVault()` (`:678`, comprobado en `:720`) rechaza con `VAULT_NEW_NEEDS_OPEN` al entrar: no se crea nada. Es lo mismo que pasaba con una salida antes de la lectura, y es lo que dice el comentario. Ninguna bóveda queda abierta.
- **Orden de cerrojos:** no cambia. `newVault` solo toma `changingVaults`, y lo de dentro (`registry.create`, `switchTo`, `store.lock`) va en el mismo orden que antes. `AtomicInteger` no es un cerrojo.
- **El test reproduce la carrera de verdad** (`LeaveDuringNewVaultTest.kt:213`): retiene `changingVaults` por reflexión (`getDeclaredField("changingVaults")`, el campo `private val` de `:577`), lanza `createVault` en `Dispatchers.IO`, comprueba que no ha terminado y llama a `lockOnLeave` mientras espera. Después suelta el mutex. Sin ningún archivo de bóveda, `canAddVault` deja pasar. Con el código de antes, la lectura dentro del mutex ya veía la salida y la bóveda quedaba `Unlocked`, así que el test falla. Con el arreglo, queda `Locked` con su nombre, también después de `lockIfIdle`.
- **Límite del test, aceptable:** el test supone que, tras `delay(200)`, la corrutina ya está esperando el mutex (y por tanto ya leyó `leaves`). En una máquina muy lenta esto puede fallar en rojo, nunca dar un verde falso. No es un hallazgo.
- El uso normal sigue cubierto: `importAsNewVaultWithoutLeavingOpensIt` (`:113`) y `createVaultWithoutLeavingOpensIt` (`:245`).

### CR-2: ningún título de un host con U+200C o U+200D
- `titleFromUrl` (`FormHelpers.kt:43-56`) tiene un solo camino al título: el texto con esquema o el dominio sin esquema (`BARE_DOMAIN`) pasan los dos por `parseLink` (`:51`), y el control de `:53` va antes de `removePrefix` y `plainReportText` (`:54`). No hay otra salida con título.
- `parseLink` descodifica el `%XX` del host antes de asignarlo (`LinkSignals.kt:114`, `percentDecode`), así que un `%E2%80%8C` también llega como U+200C a `parsed.host` y lo ve el control. `mapLabel` y `normalizeLabel` (`LinkSignals.kt:158-161`, `:198-209`) son los únicos que conservan los dos *joiners*; cualquier otro carácter de formato se quita antes (UTS #46 / nameprep), así que el host ya es el que se conecta y `plainReportText` no esconde nada más.
- `titleFromUrl` solo se llama desde `EntryForm.followUrl` (`EntryForm.kt:519`), que con `null` deja el título vacío y borra el que había puesto antes (`:524-527`).
- El test `noTitleFromAHostWithAJoiner` (`FormHelpersTest.kt:53`) cubre ZWJ, ZWNJ, el dominio sin esquema, el host persa y un host normal que sigue dando «Banco.es».

### CR-3: mover o borrar una carpeta que el bloqueo deja sin hacer
- `lockedSinceText` (`VaultStore.kt:1856`) da el texto solo con `!done && lockEpoch != since`. `epoch` solo cambia en `lock()` (`VaultStore.kt:842-843`, el único `epoch++`), así que un aviso «La bóveda se bloqueó…» solo sale si de verdad hubo un bloqueo desde el toque: **el aviso solo sale si el bloqueo cambió algo**. Sin bloqueo, un 0 o un `false` (la entrada ya estaba en esa carpeta, o la carpeta ya no existe) no dice nada y se comporta como antes.
- `moveEntries` (`:1185-1195`) es un solo guardado y da 0 o el número movido; `deleteFolder` (`:1178`) da `false` sin guardar. Con un bloqueo, los dos no guardan nada (`modifyData(sinceLock)`).
- **Sitios:**
  - `VaultOrganize.kt:172` (`MoveEntry`) y `:181` (`MoveSelected`): `throw OrganizeRefused(it)`. `FolderPicker` lo captura (`VaultOrganize.kt:333-338`) y enseña `storeSaveErrorText(e)`, que devuelve el mensaje de `OrganizeRefused` (`VaultStore.kt:1862`). El selector se queda abierto. En `MoveSelected`, la selección no se borra y no sale «0 movidas».
  - `VaultOrganize.kt:412-420` (`DeleteFolderDialog`): `error = it; return@launch` dentro del `try`; el `finally` pone `busy = false`; el filtro de la lista no se toca y el diálogo no se cierra.
  - `VaultEntryScreen.kt:375-377`: `moveError` toma el texto o `null`, como antes con el éxito.
  - `VaultList.kt:455-457`: el aviso sale por `message`, y `movedTo` solo si se movió.
- **Textos (pregunta 2 del encargo):**
  - `SAVE_LOCKED`, «La bóveda se bloqueó: no se ha guardado» (`TrashTexts.kt:150`), al mover desde «Mover a», la selección, la ficha o el arrastre: cierto, porque un movimiento es un guardado de la bóveda y `modifyData` no guardó nada.
  - `HISTORY_ALL_LOCKED`, «La bóveda se bloqueó: no se ha borrado nada.» (`TrashTexts.kt:124`), al borrar una carpeta: cierto con las dos opciones de `FolderDeletion`, porque ni la carpeta se borra ni sus entradas van a la papelera ni a la carpeta de arriba.
  - Caso límite: si la operación falló por otra razón (la carpeta ya no existe) y además hubo un bloqueo, el texto sigue siendo cierto, porque no se guardó ni se borró nada.
- **Concurrencia:** `lockEpoch` es la lectura de un `@Volatile` (`VaultStore.kt:366`, `:369`), sin cerrojo nuevo. La época se toma al pulsar en los cinco sitios (`FolderPicker` `:332`, `DeleteFolderDialog` `:410`, `VaultList` `:452`, la ficha a través de `EntryFolderPicker`). Nada se guarda en estado guardado.
- El test `aChangeUndoneByALockSaysSo` (`VaultStoreSinceLockTest.kt:313`) cubre el movimiento y el borrado deshechos por un bloqueo, uno hecho y uno sin nada que cambiar. Las pantallas no tienen test de Compose (como el resto de CR-3 de la 2.1.2).

### CR-4: la expresión prohibida por O-1
- `docs/superpowers/plans/2026-11-27-clavero-2.1.2.md:1`, `:65` y `:358` ya no la llevan. El plan solo nombra Cloudflare en `:54`, para decir que no participó.
- Con `grep -rniI "auditor[ií]a de cloudflare"` en todo el árbol (sin `.git`, `build` ni `.superpowers`), solo quedan citas literales de la regla O-1 y de sus motivos: `CLAUDE.md:39`, `docs/superpowers/specs/2026-11-27-clavero-2.1.2-design.md:213`, `docs/superpowers/handoff/sdd-2.1.2/abogado-2.1.2-inicio.md:36` y `:97`, `docs/superpowers/handoff/sdd-2.1.2/progress.md:6` y `docs/superpowers/handoff/2026-11-28-clavero-2.1.2-parte.md:7`. También `PublishedTextsTest.kt:183` y `:201`, que la prohíben.
- Las demás apariciones de «auditada» o «auditoría externa» son anteriores y de otro sentido: `final-audit.md` de la 1.4.1 y la 1.4.2 («Rama … auditada en»), «sin auditoría independiente» y las reglas de la ficha. Ninguna presenta la revisión de la 2.1.1 como auditoría.

### CR-5: el comentario de la CI y `docs/PUBLICAR.md`
- `build-apk.yml:67-71` dice que el commit tiene que descender «of the commit of every earlier vX.Y.Z (all of them, not only the newest)» y que una etiqueta rechazada se borra antes de la siguiente. Es lo que hace `scripts/check-tag-order.sh` (bucle `for t in $earlier` con `merge-base --is-ancestor`).
- `docs/PUBLICAR.md:19` («todas las `vX.Y.Z` anteriores, no solo de la mayor. Si una etiqueta se rechaza, se borra antes de poner la siguiente») y `:92` («del commit de todas las anteriores») ya lo decían. Ningún paso de la CI cambia.

### A-3: KDoc (director)
- `BackupFolder.kt:76-80` y `AutoBackup.kt:1011-1016` dicen ahora que una copia escrita fuera del árbol:
  - no cuenta como borrada (`removed`, `AutoBackup.kt:1018-1021`: `false` si su id nunca salió en la lista);
  - entra en `copies`, en las listas de A6 y en el diálogo (`oldPassword`, `:997-1002`: `keepOld`, `copies + written.id`, `replaceTargets + written.id`; y `copyBeforeNow`, `:809-818`);
  - la rotación siguiente (o A6) la olvida, porque `others` solo guarda los ids listados (`AutoBackup.kt:1173`, `owned.filter { it in ids … }`), así que A6 puede terminar sin haberla borrado.
- Los tres puntos son ciertos frente al código. La línea A-3 de `docs/superpowers/handoff/sdd-2.1.2/progress.md:50` dice lo mismo. El comportamiento no cambia: el diff de los dos archivos solo toca comentarios.

### Auditoría, parte E: nada nuevo
- **Concurrencia y cerrojos:** el único cambio de concurrencia es una lectura atómica sacada fuera de un `Mutex` (CR-1), y la corrige. No hay cerrojos nuevos ni cambia ningún orden (`changingVaults`, después `switching`, `KdfLock`, igual que antes).
- **Época:** `lockedSinceText` solo lee la época y no decide si se guarda: lo sigue decidiendo `modifyData(sinceLock)`.
- **Textos falsos:** ninguno (ver CR-3). CR-2 deja de proponer un título que se lee como otro dominio. Los mensajes de la CI no cambian.
- **Formatos, permisos, hosts y dependencias:** sin cambios. Los tests usan solo datos inventados. El nuevo `security-review.md` no nombra ningún modelo ni dato del dueño y no usa la expresión prohibida.

## §5 Tests
- No se ejecutaron aquí (solo lectura; otro agente compila en el árbol).
- Según `cr-fixes-report.md`, en `5650bd6`: `:app:testDebugUnitTest` y lo demás de la batería, 2 864 tests y 0 fallos; `jvm-check`, 2 736 tests y 0 fallos.
- La lectura confirma que los tres tests nuevos o cambiados comprueban lo que dicen: `LeaveDuringNewVaultTest.kt:213`, `FormHelpersTest.kt:53` y `VaultStoreSinceLockTest.kt:313`.

### Revisión experto-seguridad-cripto
- **CR-1 (decisión (b), carrera entre comprobar y usar):** la marca se toma antes de cualquier espera (`AppContainer.kt:709`), y una salida en cualquier punto posterior bloquea la bóveda nueva (`:730`). Con otra bóveda con archivo, `canAddVault` rechaza antes de crear nada (`:678`, `:720`). No se toca ninguna clave, KDF ni formato.
- **CR-2 (R9, R10, suplantación):** un host con ZWNJ o ZWJ (también escrito con `%XX`, que `parseLink` descodifica en `LinkSignals.kt:114`) ya no da un título que en texto plano se lee como otro dominio (`FormHelpers.kt:53`). Lo que se guarda en la URL no cambia, y las señales del Inspector (PUNYCODE, HIDDEN_CHARS) siguen igual.
- **CR-3:** solo cambia lo que dice la interfaz. Un bloqueo sigue impidiendo el guardado en el almacén (R-4, `VaultStore.kt:1178`, `:1185`). El aviso depende de `epoch`, que solo sube en `lock()` (`:842-843`).
- **CR-5:** el comentario ya dice lo mismo que el script (`build-apk.yml:67-71`, `check-tag-order.sh`). La puerta de la firma no cambia.
- **A-3:** el límite del proveedor que guarda fuera de la carpeta queda descrito con verdad (`AutoBackup.kt:1011-1016`, `:1173`; `BackupFolder.kt:76-80`). Es un límite con nombre: sigue sin borrarse una copia que el proveedor esconde fuera del árbol.
- **Hallazgos:** E-1 a E-3, solo de documentación.

### Revisión Ingeniero Móvil Senior
- **Corrutinas:** la lectura de `AtomicInteger` fuera del `Mutex` y el cuerpo entero bajo `withLock` (`AppContainer.kt:704-736`) son correctos. El test usa su propio `CoroutineScope(SupervisorJob() + Dispatchers.IO)`, lo cancela en `finally` y espera con `withTimeout` (`LeaveDuringNewVaultTest.kt:213-240`).
- **Compose:**
  - `return@launch` dentro del `try` sigue pasando por el `finally` (`VaultOrganize.kt:412-424`);
  - `OrganizeRefused` usa el mismo canal de error que ya tenía `FolderPicker` (`:333-338`);
  - en el arrastre, `message` se lee con `rememberUpdatedState` (`VaultList.kt:449`);
  - no hay estado nuevo en `rememberSaveable`.
- **Ciclo de vida:** si el bloqueo cierra la pantalla, el error se asigna a un estado que ya no se ve. La corrutina de `rememberCoroutineScope` se cancela al salir de la composición. Es inofensivo.
- **Calidad:** E-1 (KDoc suelto) y el orden de los `import`, que no es alfabético en los tres archivos de pantalla. Lint pasa; los `import` son solo de estilo y no se informan como hallazgo.

### Textos para el Abogado Digital (revisión final)
- **Textos que salen en sitios nuevos (CR-3); no hay ningún texto nuevo:**
  - «La bóveda se bloqueó: no se ha guardado» (`SAVE_LOCKED`), al mover una o varias entradas («Mover a», la selección, la ficha o el arrastre a una carpeta) cuando un bloqueo deja el movimiento sin hacer. Revisado: es cierto.
  - «La bóveda se bloqueó: no se ha borrado nada.» (`HISTORY_ALL_LOCKED`), al borrar una carpeta en ese caso. Revisado: es cierto con las dos opciones (a la carpeta de arriba o a la papelera).
- **CR-2:** con un dominio que lleva un ZWNJ o un ZWJ, el campo «Título» ya no se rellena solo desde la URL y queda vacío. Si algún texto publicado (README o política) dice que el título siempre se rellena desde el dominio, hay que matizarlo; no se ha encontrado ninguno en esta ronda.
- **CR-4:** el plan ya no usa la expresión prohibida por O-1. Es un documento técnico, no un texto publicado.

---

## Re-comprobación de la ronda de arreglos de la auditoría (parte A), `9240ab5..f614ba7`

**El auditor (parte A).** 01-12-2026. Material revisado: `review-9240ab5..f614ba7.diff`, `audit-fixes.md` y `audit-fixes-report.md`. No he cambiado código ni he hecho commits. Las mutaciones de prueba se hicieron en el *worktree* desechable `/home/user/audit-212` y se deshicieron después.

### Veredicto

**Aprobado.** FA-01 y FA-02 quedan cerrados, FB-2 es cierto y E-1 a E-3 son ciertos. Solo queda una observación Info sobre la redacción del README, que no bloquea nada.

| ID | Severidad | Hallazgo | Dónde |
|---|---|---|---|
| RC-A1 | Info | «Quitarla obliga a desinstalarla» es redundante: quitar una app instalada *es* desinstalarla. Se entiende, pero se puede decir más claro. | `README.md:499` |

### 1. FA-01: cerrado, sin abrir otra ventana

**Rotación (`attempt`).**
- La copia se apunta con `onResult(recorded)` (`vault/AutoBackup.kt:986`). Después se vuelve a comparar `masterChanges` con el `master` leído antes de la instantánea (`:994`). Si cambió y `recorded.copies` contiene la copia, entra `oldAfterListed` (`:1006-1022`), que hace cuatro cosas:
  - `keepOld`;
  - `copiedRevision.remove(uri)`, para que el estado actual se vuelva a copiar con la maestra nueva;
  - la copia se une a `replaceTargets` si hay una petición guardada;
  - `tellOldPassword`.
- El orden es «apuntar y después comprobar», y cubre todos los casos:
  - **El cambio sube `masterChanges` antes de la comprobación:** se detecta. Si el diálogo ya está abierto, lo recibe por `addOldCopy`. Si se abre después, la lee de `listedCopies`, porque `onResult` ya escribió los ajustes: `recordAutoBackup` es un `settings.update` que se espera (`AppContainer.kt:486`, `:1068-1077`).
  - **El cambio llega después de la comprobación:** el diálogo se abre con la copia ya apuntada.
  - **`onOldPasswordCopy` se llama antes de `onMasterChanged`:** no pasa nada, porque el diálogo está cerrado, y al abrirse la lee de la lista. Nunca se pierde.
- `checked` solo se pone en la rama normal con `rotation.mine != null`. Eso incluye el `catch` de `rotate`, que devuelve `owned + written.id`. Las ramas `stale` y `oldPassword` ya tenían su propio trato.

**Copia antes de importar (`copyBeforeNow`).**
- `onImportCopy(..., false)` y después la comparación (`:834`). Si la maestra cambió, se hace esto:
  - `keepOld`;
  - `onImportCopy(..., true)`: `withImportCopy` no repite el id en `importCopies` y lo une a una petición guardada con destinos (`Settings.kt` `withImportCopy`);
  - `tellOldPassword`;
  - `Failed(IMPORT_COPY_MASTER_CHANGED)`.
- El texto es cierto, y la importación ya se rechazaba por R66.

**Cerrojos y cancelación.**
- No hay cerrojos nuevos. Todo va bajo el `lock` de `AutoBackup`, el mismo que toman `replaceNow`, `waitForUnlock` y `copyBefore*`, así que no se cuela una petición entre los dos `onResult`.
- `changeMaster` no toma ese cerrojo, y por eso el orden «apuntar y después comprobar» es el que cierra la carrera.
- Las llamadas nuevas vuelven a lanzar `CancellationException` y solo capturan `Exception` (`:836-841`, `:1012-1017`).
- Si el ámbito se cancela dentro del primer `onResult`, la comprobación no llega a correr. Eso solo pasa cuando la app o la bóveda se están cerrando, y entonces la copia queda en `copies`, que A6 lee al abrirse. Es aceptable.

**La duda del implementador: ¿un segundo `onResult` o una retrollamada propia?** Basta el segundo `onResult`. Lo he repasado con `withResult`, `recording` y `replaceAfter` (`settings/Settings.kt:404-458`), con `recorded` de `attempt`, que nunca lleva `replaceRequested` (ese solo sale de `waitForUnlock`, `AutoBackup.kt:741`):
- **Rama `writtenAt` + `copies`:** escribe otra vez los mismos `lastError`, `lastAt`, `copies`, `copiedMark` e `importCopies`.
- **`replaceAfter`:**
  - con `replaced` verdadero no hay segunda llamada, porque `saved` exige `replacePending`;
  - con `newRequest`, `replaceRequest` es el mismo y `replaceTold` queda en `[toldKey]` las dos veces;
  - sin él, `toldKey` no se repite;
  - solo `replaceTargets` cambia, a `saved + id`. `saved` se lee después del primer `onResult`, así que parte de los destinos que dejó la rotación.
- **Generación cambiada entre las dos llamadas:** el resultado se trata como `stale` y no escribe listas. Es la misma protección CADENAS-3 que la primera llamada, y la ventana entre las dos es de microsegundos.
- **En la app, `onResult` solo escribe ajustes** (`AppContainer.kt:486`). Los avisos salen del `recorded` que devuelve `attempt`, no de la segunda escritura, así que nada se anuncia dos veces.

Una retrollamada «solo destinos» sería más explícita, pero no hace falta. El KDoc de `oldAfterListed` deja claro el uso.

**Prueba de concepto en el repositorio.**
- `A6InFlightCopyTest.changeMasterDuringTheRotationStillJoinsA6` (`:474`) es la prueba de concepto del auditor, con el mismo gancho: el primer `list()` tras la escritura. Se rearma al ponerlo, que era necesario para que no saltara en el `list` de `copyTo` de la copia siguiente.
- Hay dos más: `changeMasterDuringTheRotationJoinsASavedRequest` (`:496`) y `changeMasterWhileTheImportCopyIsListedStillJoinsA6` (`:518`), con el gancho en `onImportCopy`, antes de que se apunte la copia, que es justo la ventana.
- **Mutación:** con `AutoBackup.kt` de `9240ab5` sobre los tests de `f614ba7`, fallan esos tres y los otros 15 pasan (`18 tests completed, 3 failed`). Con el arreglo, 18 de 18 en verde.

### 2. FA-02: cerrado

`PlatformSourcesTest.safBackupTargetPassesEveryNewUriThroughDocumentOfTree` (`PlatformSourcesTest.kt:1542-1560`) fija:
- en `create`, el orden `createDocument` → `documentOfTree(tree.toString(), checked)` con `throw` → `Created(Uri.parse(checked))`, con un solo `Created(`;
- en `rename`, el orden `renameDocument` → la comprobación → `throw` → `doc = Uri.parse(renamed)`, con una sola asignación;
- exactamente dos llamadas a `documentOfTree(`.

**Mutaciones** en `/home/user/audit-212`, una cada vez y después restauradas:
- quitar la comprobación de `create`: el test falla;
- cambiar la de `rename` por `if (false)`: el test falla.

### 3. FB-2: cierto y claro

- `README.md:499`:
  - el APK firmado de la 2.1.2 se instala encima de la 2.1.1 para probar la actualización, la huella y los ajustes;
  - el de depuración lleva otro certificado y no se instala encima, así que va aparte, sin la versión firmada;
  - desinstalar borra los datos, y por eso se pide hacerlo solo con datos de prueba.

  Es cierto: la compilación de depuración comparte el `applicationId` y se firma con otra clave, así que Android rechaza la actualización.
- `README.md:517`: «con el APK de depuración (aparte, sin la versión firmada) y `adb`». Es coherente con lo anterior y es la única prueba de la 2.1.2 que lo pide.
- No tiene palabras prohibidas.
- **RC-A1 (Info):** «Quitarla obliga a desinstalarla» es redundante. Propuesta: «Para eso hay que desinstalar la versión firmada, y eso borra sus datos: hazlo solo con datos de prueba.»

### 4. E-1 a E-3: ciertos

- **E-1** (`VaultStore.kt:1845-1858`): el KDoc de `storeSaveErrorText` vuelve a estar delante de su función, y `lockedSinceText` conserva el suyo. Solo cambia el orden y no hay ningún cambio de comportamiento.
- **E-2** (`TrashTexts.kt:123`, `:149`):
  - `HISTORY_ALL_LOCKED` también se usa al borrar una carpeta (`VaultOrganize.kt:415`, con `lockedSinceText`);
  - `SAVE_LOCKED` también se usa al mover entradas (`VaultOrganize.kt:172`, `:181`; `VaultList.kt:457`; `VaultEntryScreen.kt:377`).
- **E-3** (`AppContainer.kt:706-709`):
  - `forgetOrphanVaults` toma `changingVaults` y llama a `pruneOrphans` con él tomado;
  - `destroyActive` y `deleteVault` también lo toman (`AppContainer.kt`, `destroyActive` y `deleteVault`).

### Tests ejecutados

| Comando | Resultado |
|---|---|
| `./gradlew :app:testDebugUnitTest --rerun --tests '*A6InFlightCopyTest*' --tests '*PlatformSourcesTest*' --tests '*AutoBackup*' --no-daemon --max-workers=1` en `/home/user/Seguridad` (`f614ba7`, `ANDROID_HOME=/home/user/android-sdk`) | BUILD SUCCESSFUL. 228 tests y 0 fallos: `A6InFlightCopyTest` 18, `AutoBackupTest` 62, `AutoBackupTargetsTest` 53, `AutoBackupF3Test` 20, `AutoBackupImportCopyTest` 17, `PlatformSourcesTest` 58 |
| Mutación FA-01 (`AutoBackup.kt` de `9240ab5`): `./gradlew -p jvm-check test --tests 'app.seguridad.vault.A6InFlightCopyTest'` en el *worktree* | 18 tests, 3 fallan: los tres nuevos de FA-01 |
| Mutaciones FA-02 (sin la comprobación de `create`, y después sin la de `rename`): `PlatformSourcesTest` | 1 fallo en cada caso: el test nuevo |

### Revisión experto-seguridad-cripto

- La propiedad «A6 dice que ha terminado y no queda ninguna copia que abra con la maestra antigua» se comprueba descifrando de verdad cada archivo de la carpeta (`A6InFlightCopyTest.kt:474-494`, `:518-537`). Con la mutación, falla.
- La comparación va después de apuntar la copia (`AutoBackup.kt:986-994`, `:824-834`), así que no queda hueco entre comprobar y apuntar. En caso de fallo va al lado seguro: la copia sigue en `copies` o en `importCopies` y en `oldLeft` (`:836-841`, `:1012-1017`).
- No cambia ningún formato, primitiva ni campo de los ajustes. V-1 queda fijado por un test de fuente probado con mutaciones (`PlatformSourcesTest.kt:1542`).

### Revisión Ingeniero Móvil Senior

- No hay cerrojos nuevos. Todo va bajo el `lock` de `AutoBackup` y `CancellationException` se respeta (`AutoBackup.kt:836-841`, `:1012-1017`).
- `copiedRevision.remove` (`:1009`) evita que la regla M-4 se salte la copia con la maestra nueva. Si el usuario pide A6, la sustitución escribe primero una copia nueva.
- Los tests usan los despachadores de la clase. El gancho se rearma al ponerlo (`A6InFlightCopyTest.kt:45-50`), lo que impide que el test pase sin el arreglo.

### Textos para el Abogado Digital (revisión final)

- `README.md:499`, el párrafo nuevo de «Pruebas de la 2.1.2». Con RC-A1: si se acepta, cambiar «Quitarla obliga a desinstalarla, y eso borra sus datos» por «Para eso hay que desinstalar la versión firmada, y eso borra sus datos».
- `README.md:517`: «con el APK de depuración (aparte, sin la versión firmada) y `adb`».
- `IMPORT_COPY_MASTER_CHANGED` no cambia de texto. Ahora sale también cuando la maestra cambia mientras se apunta la copia, y sigue siendo cierto: no se importa nada.

---

