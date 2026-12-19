# Clavero 3.0, parte 1, tarea 1.7: revisión de la copia `seguridad-antes-de-3-0-`, su puerta y la ronda de menores

Fecha: 19-12-2026. Rama `ccr-ad702c64-hbv0n0`, rango `2677dac..60576e6` (`6cb7ab7`, la tarea; `60576e6`, m-5, AD-05 y AD-12). Revisión en solo lectura: no se tocó el código. Material leído: el informe del implementador (`tarea-1.7-informe.md`), la tarea 1.7 del plan de la parte 1, I-6 del diseño, la auditoría del director (AD-05, AD-12, R-F), `CLAUDE.md` (CR-2, D-1, A6, fila 104 y «No romper datos existentes») y las skills `experto-seguridad-cripto`, `desarrollo-movil-senior`, `seguridad-criptografia-movil`, `auditoria-seguridad-movil` y `revisar-codigo-rust`.

## Veredicto

**Se puede seguir con un Importante y cinco menores, que se arreglan antes de la 1.8.** La copia es fiel, la puerta cierra todos los caminos de escritura que pide el plan y no hay carreras en el camino principal. Pero hay un camino lateral que el plan quería cerrar: mientras se hace la copia automática, **«Exportar una copia» de Ajustes escribe una copia que no se puede restaurar** (I-1, comprobado con un test).

| Severidad | Id | Hallazgo | Dónde |
|---|---|---|---|
| Importante | I-1 | Durante la copia automática, `exportBackup` junta el archivo de antes de purgar con los adjuntos de después: la copia nombra un adjunto que no lleva, y la 2.1.2 la rechaza entera | `VaultStore.kt:1784-1805`, `:609`, `:634`, `:776-781` |
| Menor | m-1 | Faltan los tests de «Comprobar una copia» con la copia de la 3.0, y del oráculo con la de una v3 (pasan; comprobado) | `CopiaAntesDe30Test.kt` |
| Menor | m-2 | Sin test: el llamante cancelado (R-1.7-b), el tope de 120 s (D-1) y la guarda de `attempt` | `VaultStore.kt:680-695`, `PendingCoreCopy.kt:84-106`, `AutoBackup.kt:953` |
| Menor | m-3 | `completeCoreLocked` pone la marca antes de la segunda comprobación de la época: su KDoc dice «nothing saved, and the choice stays» y no es del todo así | `VaultStore.kt:1757-1767` |
| Menor | m-4 | `exportBeforeCore` repite el tope por versión en lugar de usar `backupMaxEntryBytes` | `VaultStore.kt:1719-1720`, `Backup.kt:58` |
| Menor | m-5 | Dos textos provisionales que conviene afinar antes del Abogado: «cómo se cifra» y la «y … o» del botón de A6 | `VaultUpgrade.kt:175-177`, `ToolTexts.kt:510` |

## 1. La copia es fiel

- **El archivo, del disco.** `exportBeforeCore` lee `file` bajo el mutex con tope antes de reservar (`VaultStore.kt:1716-1722`, `readAtMost(max + 1)`, decisión (a)) y comprueba que el texto da los mismos bytes antes de usarlo (`:1724-1726`). No se codifica otra vez desde memoria. Mientras la copia espera no corre ningún guardado (`:1079`, `:1641`, `:1825`), así que el archivo leído es el que se abrió.
- **Los adjuntos, de antes de purgar.** La lista sale dentro de `prepare`, antes de `purgedTrash`, con la maestra (`:744-753`) y con la huella (`:918`). Pasa por `opened(... core = onDisk ...)` a `PendingCoreCopy.refs` (`PendingCoreCopy.kt:60-67`). Cada archivo se comprueba con su SHA-256 mientras se escribe (`writeCopy`, `:1734-1742`, sobre `writeBackup`, `Backup.kt:165-180`).
- **Se abre:**
  - con el oráculo de la 2.1.2 (`elOraculoAbreLaCopia`, `laCopiaLlevaLosAdjuntosDeLaPapeleraCaducada`);
  - con «Importar copia» de esta versión (`importadaEnHuecoVacioNoPide` importa la copia de la 3.0).
  - Lo he comprobado aparte, en un *worktree* temporal ya borrado: «Comprobar una copia» (`checkBackup`) sobre la copia de la 3.0 de una v4 con un adjunto en la papelera caducada da `attachmentsOk=1` y ninguna incidencia. Sobre la de una v3 (`vault-1.4.3.json`) da `version=2` y ninguna incidencia, y el oráculo la importa. Estos tests no están en la suite (m-1).

## 2. Carreras

**Lo que cierra la puerta** (`coreCopies.pending`, bajo el mutex):
- `modifyData`: todos los guardados, el adjunto nuevo y los borrados (`VaultStore.kt:1079-1083`). `addAttachment` escribe su archivo dentro del bloque, así que la puerta llega antes (`:1591`);
- `changeMaster` (`:1641`);
- las importaciones (`:1825`);
- la contabilidad, que se salta (`:1080`, `markUsed`) o se guarda en `held` (`:776-781`, `:928-932`);
- `collectGarbage`, que se aplaza (`:794`, `:1779`);
- la subida a v4, como última defensa (`:824`).

**Las copias automáticas y la rotación:**
- esperan en las dos pasadas (`AutoBackup.kt:542`, `:584`);
- y otra vez dentro del cerrojo, con la guarda de RC-2 (`:953`).

Una pasada que quedó esperando y se suelta con un bloqueo llega a `attempt` con la bóveda bloqueada y se aplaza (`:953`). A6 no puede pedirse, porque `changeMaster` está cerrado.

**Bloqueo, cancelación, muerte del proceso y reintento:**
- **Bloqueo.** `lock` suelta la puerta (`:1004`). `completeCoreLocked` mira la época dos veces (`:1759`, `:1766`) y una elección vieja no se aplica (`unBloqueoDejaLaEleccionParaLaProximaVez`).
- **Cancelación.** `waiting` y `waits` se asignan dentro del bloque `NonCancellable` y `afterOpening` corre en un `finally` también `NonCancellable` (`:680-695`, `:861-872`). La copia corre en el `scope` de `AutoBackup` (`:824`) y el tope de 120 s solo corta la espera (`PendingCoreCopy.kt:92-97`). Bien, pero sin test (m-2).
- **Muerte del proceso.** No hay nada escrito hasta la copia. Un `.tmp` cortado lo recoge la rotación (`TEMP_STAMP` y `CORE_TEMP_NAME`, `AutoBackup.kt:136-145`, `:1291-1293`). Una copia completa sin marca da otra copia en la siguiente apertura: una de más, nunca una de menos.
- **Reintento.** El diálogo permite «Exportar una copia antes» las veces que haga falta. Cada apertura sin marca vuelve a intentar la copia automática.

**Con la de la 2.0, en las v2 y v3:**
- primero la de la 3.0 (`afterOpening`, `:712-720`) y la de la subida solo cuando la de la 3.0 se hizo o se rechazó (`afterCoreCopy`, `:723-727`, también desde `completeCoreCopy`, `:1750-1754`);
- tests: `lasDosCopiasEnOrden`, `antesQueLaDeLa20` y `nadaSeEscribeAntesDeLaCopiaEnLaSubidaAV4`.

`collectGarbage` corre en `completeCoreLocked` antes de la copia de la 2.0. Es lo mismo que ya hacía la 2.0, y una v2 o v3 no tiene papelera que purgar.

**Lo que no cierra la puerta: I-1, abajo.**

### [Importante] I-1: «Exportar una copia» durante la copia automática da una copia que no se restaura

- **Dónde:** `export()` (`VaultStore.kt:1784-1805`) toma `json = VaultCrypto.encodeFile(v)` con `v = vault` y `refs` de `_state.value.data`. En el camino nuevo de la v4, `opened(v, …, read = shown, core = onDisk, held = checked)` (`:776-781`) deja `vault = v`, el archivo de antes de purgar (`:609`), y el estado con `shown`, los datos ya purgados (`:634`). Hasta `completeCoreLocked`, `vault` y el estado no coinciden.
- **Qué pasa:** durante la copia automática (hasta 120 s con una carpeta lenta) no hay diálogo: `openingItem` solo lo enseña con `asking` (`Opening.kt:68`). El usuario puede ir a Ajustes y pulsar «Exportar una copia» (`VaultBackup.kt:98`). Con una entrada caducada en la papelera que tenga un adjunto, el archivo nombra ese adjunto pero la copia no lo lleva. Pasa lo mismo con la copia de antes de importar de «Importar de otra app» (`ImportScreen.kt:384`), aunque ahí la importación se rechace después.
- **Comprobado:** un test temporal (`oldVault(attachment = true, trashed = true)`, 31 días después, copia automática retenida con `gate`, y `exportBackup` mientras tanto). La copia sale con `[seguridad-backup, vault.json]`, sin `att/`. El oráculo de la 2.1.2 la rechaza: «La copia está incompleta o dañada: falta o no coincide el adjunto «adjunto.txt»». Es el fallo que el plan pedía evitar («la copia podría nombrar en el archivo de la bóveda adjuntos que no lleva, y no se restauraría»), por otro camino.
- **Impacto:** una copia que la app da por buena y que no se restaura. La 2.1.x rechaza la copia entera.
- **Corrección propuesta** (la más pequeña y fiel): en `export()`, mientras la copia espera, emparejar `vault` (que entonces es el archivo del disco) con la lista del disco:
  ```kotlin
  refs = coreCopies.refs ?: (_state.value as? VaultState.Unlocked)?.data?.entries?.flatMap { it.attachments } ?: return false
  ```
  La otra opción es rechazarla con `CORE_COPY_COPYING`. Con cualquiera de las dos, un test como el de arriba en `CopiaAntesDe30Test` (`laExportacionDeAjustesDuranteLaCopiaSeRestaura`), que pase la copia por el oráculo.
- **Referencia:** CWE-367 (TOCTOU entre dos lecturas de estado), decisión (b) de la 1.4.0.

## 3. La marca

- **Por bóveda:** `VaultSettings.copiaAntesDe30` (`Settings.kt:202`), leída y puesta por `id` (`AppContainer.kt:471-473`). Un `settings.json` de la 2.1.x no la tiene y da `false`, así que se pide la copia. Una marca que no se puede leer cuenta como no puesta (`VaultStore.kt:438-442`).
- **Bóveda nueva:** `createLocked` la pone (`:663`; `unaBovedaNuevaNoPide`). La pone antes de `commit`, así que una creación que falla deja la marca en un hueco sin archivo de la 2.1.x: no hace daño.
- **Importada en un hueco vacío:** `importText` la pone (`:1946`; `importadaEnHuecoVacioNoPide`). En un hueco ocupado la importación exige la bóveda abierta y sin puerta (`:1825`), así que la marca ya estaba puesta.
- **Al borrar la bóveda,** sus ajustes se van con ella (`withoutVault`), y un hueco reutilizado empieza de cero.

## 4. Los textos

Los reviso aquí por veracidad; el Abogado da su visto bueno al final.

- **A6.** La copia de la 3.0 se apunta con las de antes de importar (`onImportCopy`, `a6BorraLaCopia`) y cuenta entre las sin apuntar (`CORE_COPY_NAME`, `AutoBackup.kt:1336`). Por eso dicen la verdad todos los textos que la nombran: `AUTO_BACKUP_REPLACED`, `AUTO_BACKUP_REPLACED_SEVERAL`, `autoBackupUnlistedText`, `a6PartialText`, `a6UnlistedInDoneText`, `PASSWORD_CHANGE_REPLACE_COPIES` y la nota de Ajustes (`SettingsScreen.kt:403-407`). Ampliar más allá de `:406` era necesario para que dijeran la verdad (inquietud 1). El anexo de textos los marca como provisionales.
- **El diálogo:**
  - «Hasta que elijas, la bóveda se puede ver pero no se guarda ningún cambio»: cierto (§2);
  - «cifrada con tu contraseña maestra»: cierto, es el archivo tal cual;
  - el texto de la bóveda que no cabe: cierto (`unaBovedaQueNoCabePideElDialogo`).
  - Ver m-5 para «cómo se cifra».
- **`CORE_COPY_COPYING`.** «con su copia automática si la hay» también es cierto sin carpeta, en el instante antes del diálogo.

### [Menor] m-5: dos textos que afinar antes del Abogado

- `CORE_COPY_BODY` (`VaultUpgrade.kt:175-177`): «cambia por dentro cómo se cifra la bóveda, sin cambiar su formato» se puede leer como que cambia el cifrado, y lo que cambia es el código que cifra (mismo AES-256-GCM y mismo Argon2id; regla de veracidad). Propuesta: «Esta versión cambia por dentro el código que cifra la bóveda, sin cambiar el cifrado ni su formato. Antes de guardar nada, exporta una copia de la bóveda tal como está.»
- `PASSWORD_CHANGE_REPLACE_COPIES` (`ToolTexts.kt:510`): «de antes de importar y de antes de la 2.0 o de la 3.0» mezcla «y» con «o». En `AUTO_BACKUP_REPLACED` pone «y de la 3.0». Propuesta: «(automáticas, de antes de importar y de antes de la 2.0 y de la 3.0)».

## 5. Formatos y la 2.1.x

- **No cambia ningún formato.** La copia la escribe `writeBackup` con `vaultVersion = v.version` (`VaultStore.kt:1737`): marcador 3 para una v4 y marcador 2 para una v2 o v3, como la copia de la 2.0. `vault.json` lleva los bytes del disco. Los prefijos de siempre no cambian (`AppNameTest`).
- **`settings.json`.** El campo nuevo lo ignora la 2.1.x, porque `appJson` tiene `ignoreUnknownKeys = true` también en `v2.1.2` (`core/Json.kt:6-10`). Si la 2.1.x reescribe los ajustes y se pierde la marca, al volver a la 3.0 sale una copia de más, nunca una de menos.
- **Una bóveda abierta y no confirmada** sigue en disco tal como la dejó la 2.1.x, y la 2.1.x la abre igual.

## 6. Los tests y la ronda de menores

- **Suite.** He ejecutado `CopiaAntesDe30Test` sobre `60576e6`: en verde.
- **Las dos mutaciones del implementador** son verosímiles:
  - `laCopiaLlevaLosAdjuntosDeLaPapeleraCaducada` comprueba, al crear el documento, que la carpeta de adjuntos está intacta, y que la copia lleva `att/` y la importa el oráculo;
  - `lasCopiasAutomaticasEsperan` cuenta los documentos creados.
- **Otras mutaciones, razonadas:**
  - quitar la puerta de `modifyData` hace fallar `nadaSeEscribeAntesDeLaCopiaConUnAdjuntoUnBorradoOLaContabilidad`;
  - quitar `held` y guardar en el desbloqueo hace fallar los `nadaSeEscribe…`;
  - quitar la espera de `afterCoreCopy` hace fallar `antesQueLaDeLa20`.
- **Sin cubrir:** la guarda `|| store.coreCopyBlocking.value` de `attempt` (`AutoBackup.kt:953`), el llamante cancelado y el camino de D-1 (m-2).
- **AD-05.** `pb.environment().remove("_JAVA_OPTIONS")` en `NucleoCargaTest.kt:39` y `NucleoPuenteTest.kt:80`, sin filtrar la salida: es lo que pedía la auditoría.
- **AD-12 y m-5 (`nucleo/src/prim/kdf.rs`).**
  - La documentación de `scrypt` nombra `sondear` (`:222-226`). El KDoc de `la_sonda_no_aborta` ya no promete lo que no recorre (`:663-667`).
  - El test nuevo `la_sonda_dice_sin_memoria_si_el_sistema_no_la_da` (`:681-690`) primero fija que `isize::MAX` cabe en un `Layout` con alineación 1. Así llega de verdad a `System.alloc`, y un aborto en lugar del nulo lo haría fallar.
  - `CUENTA_ATRAS` es por hilo (`prim/mod.rs:42-52`), así que otro test no puede adelantar el `SinMemoria`.
  - Que ignore Miri es correcto.

### [Menor] m-1: tests de «Comprobar una copia» y del oráculo con la v3

Añadir a `CopiaAntesDe30Test`:
- `checkBackup` sobre la copia de la 3.0 de una v4 con un adjunto en la papelera caducada: `problems` vacío y `attachmentsOk == 1`;
- `checkBackup` y el oráculo sobre la copia de la 3.0 de `vault-1.4.3.json`.

Los he escrito y pasan; la tarea pide las dos aperturas de forma explícita.

### [Menor] m-2: tres caminos sin test

- **R-1.7-b:** lanzar `unlock` en un `async`, cancelarlo en cuanto la bóveda está `Unlocked` y comprobar que la copia se hace (o se pregunta) igual y que `coreCopyBlocking` no se queda en `true`.
- **D-1:** una copia retenida más de `UPGRADE_COPY_WAIT_MS`. Debe dar `coreAutoCopyNotDone`, preguntar, y, si la copia termina tarde, quedar apuntada sin poner la marca (`PendingCoreCopy.kt:92-104`).
- **La guarda de `attempt`** (`AutoBackup.kt:953`): una pasada que pasó la espera con la bóveda bloqueada, retenida en el cerrojo mientras otra apertura empieza la copia, se aplaza. Es el análogo de RC-2 de la 2.0.

### [Menor] m-3: la marca y la segunda comprobación de la época

`completeCoreLocked` llama a `onCoreCopyDone()` (`VaultStore.kt:1760`) entre la primera comprobación (`:1759`) y la segunda (`:1766`). Si un bloqueo llega en ese instante, la marca queda puesta y `held` no se guarda. No se pierde nada: la elección ya se hizo y el archivo es el de antes. Pero el KDoc de `completeCoreCopy` (`:1744-1749`) dice «nothing saved, and the choice of that new opening stays». Hay dos arreglos posibles:
- mover `onCoreCopyDone()` detrás del bloque `synchronized` que suelta la puerta, porque es `suspend` y no puede ir dentro;
- o decir en el KDoc que la marca puede quedar puesta.

### [Menor] m-4: el tope repetido

`exportBeforeCore` calcula `if (v4) BACKUP_V3_MAX_ENTRY_BYTES else BACKUP_MAX_ENTRY_BYTES` (`VaultStore.kt:1719-1720`), y eso ya existe como `backupMaxEntryBytes(version)` (`Backup.kt:58`). Una sola fuente evita que un cambio futuro de los topes deje la copia de la 3.0 atrás.

## 7. Los Rulings de la §2 y las inquietudes

- **R-1.7-a (la copia tras derivar y antes de escribir):** de acuerdo. La lista de adjuntos necesita las entradas descifradas, y no cuesta una derivación más. Con I-1 arreglado, el invariante «nada lee `vault` con el estado purgado mientras espera» queda cerrado.
- **R-1.7-b (resiste la cancelación):** de acuerdo, y el código lo hace (`:680-695`, `:861-872`, `:1750`). Falta su test (m-2).
- **R-1.7-c (sin línea de «copia hecha»):** de acuerdo. La de la 2.0 existía porque las versiones anteriores dejaban de abrir la bóveda (O-3), y aquí el formato no cambia. El README (parte 1) y la política (parte 7) deben decir que aparece un `seguridad-antes-de-3-0-…` en la carpeta.
- **R-1.7-d (`CORE_COPY_PENDING` con las palabras de `UPGRADE_PENDING`):** de acuerdo. Es verdad en los dos casos, y `CORE_COPY_COPYING` es nuevo y va al Abogado.
- **R-1.7-e (`destroy` fuera de la puerta):** de acuerdo. Borrar pide la maestra y el nombre (CR-7), no escribe nada que la copia deba conservar y no borra copias de la carpeta.
- **R-1.7-f (`exportBeforeCore` aparte):** de acuerdo, con m-4. I-1 está en `export()`, no en la función nueva.
- **Inquietud 1 (A6 más allá de `:406`):** necesario por veracidad. Las redacciones, con m-5.
- **Inquietud 2 (la política y el README):** la política espera a la parte 7 (O-9). El README debería nombrar el prefijo en el repaso de documentos de la parte 1, junto a «Pruebas de la 3.0», no después.
- **Inquietud 3:** como R-1.7-c.
- **Inquietud 4 (Contactos):** no hace falta cambiarlo. `needsMasterForContacts` solo es verdad con una v2, que también espera la subida, así que «preparando el paso de la bóveda al formato nuevo» (`UPGRADE_COPYING`) es cierto en ese momento. Además la puerta rechaza el guardado con su propio texto.
- **Inquietud 5 (las copias automáticas esperan también mientras se pregunta):** es lo que pide el plan («ninguna copia automática cifrada con Rust sale, ni se rota una de la 2.1.x»), y es más seguro que la regla de la 2.0. El diálogo no se puede cerrar y un bloqueo lo suelta, así que no hay bloqueo indefinido. Que el director lo apunte como diferencia aceptada.
- **Inquietud 6 (el orden de la ronda de menores):** no cambia nada. Son independientes y van en un commit aparte.
- **Inquietud 7 (Miri en el contenedor):** solo del contenedor. AD-06, Miri de `prim::kdf` en la CI, sigue abierto para la 1.10.

## Revisión experto-seguridad-cripto

- **Ninguna primitiva ni cifrado nuevos.** La copia lleva los bytes del disco (`VaultStore.kt:1716-1726`) y el SHA-256 de cada adjunto se comprueba al escribirlo (`:1734-1742`, `Backup.kt:165-180`). Nada se deriva ni se cifra otra vez.
- **Modelo de amenaza:** lo que se protege es la disponibilidad de los datos de la 2.1.x ante un fallo del núcleo nuevo. La puerta cumple en todos los caminos de escritura (§2), salvo I-1, que estropea una copia hecha a mano: es un fallo de integridad de la copia (CWE-367), no de confidencialidad.
- **Decisión (a):** tope antes de leer (`:1721-1722`) y la fila 104 con su texto (`unaBovedaQueNoCabePideElDialogo`).
- **Decisión (b):** la época se mira dos veces (`:1759`, `:1766`) y el archivo se lee una sola vez bajo el mutex. I-1 es justo una violación de (b): dos lecturas de estado que no se corresponden.
- **A6:** la copia guarda la maestra anterior, queda apuntada y se borra tras cambiarla (`a6BorraLaCopia`). Los textos lo dicen.
- **MASVS-STORAGE:** la copia va solo a la carpeta elegida o al documento que crea el usuario con `PickerPlace.EXPORT_COPY` (`VaultUpgrade.kt:225`), y no hay registros con datos.

## Revisión Ingeniero Móvil Senior

- **Concurrencia.** El estado vive en `PendingCoreCopy` (`StateFlow` y `@Volatile`, cambiado bajo `synchronized(opening)`, `PendingCoreCopy.kt:60-70`). `afterOpening` y `completeCoreCopy` van en `NonCancellable`. La copia corre en el `scope` de `AutoBackup` y no se espera a sí misma (`AutoBackup.kt:824`, `lasDosPasadasEsperanALaCopiaAntesQueALaDeLa20`).
  - La huella se lanza con `launchUnlockWithKey` en el `scope` de la pantalla (`VaultStore.kt:132-152`), no en `KeyOpsQueue`, así que esperar hasta 120 s no retiene la fila de `BiometricVault`.
- **Interfaz.** El diálogo no se puede cerrar (`onDismissRequest = {}`), va delante del de la 2.0 y solo con la bóveda abierta (`Opening.kt:68`, `OpeningTest`). `FilterObscuredTouches` está, y el resultado de la exportación se borra si falla (`discardDocumentNow`).
  - El texto de error de una exportación cancelada por un bloqueo cae en una composición que ya no está: es el mismo patrón que `VaultUpgradeDialog` y no hace daño.
- **Estado.** Nada secreto en `remember`: solo `busy`, `error` y la época.
- **Ciclo de vida.** La muerte del proceso a mitad no deja nada escrito (§2). Lo que guarda `held` (la última comprobación de la maestra para la regla de los 7 días) se pierde si el proceso muere antes de elegir. Es aceptable: como mucho, la huella pide la maestra antes.

## Revisión Doctor Rust PhD

- La tarea 1.7 no toca `nucleo/` ni el puente.
- La ronda de menores sí toca `nucleo/src/prim/kdf.rs`:
  - `:222-226` (documentación de `scrypt`) y `:663-667` (KDoc de la sonda): ahora dicen lo que hace el código;
  - `:681-690`, el test nuevo: recorre la rama `bloque.is_null()` de `sondear` (`:275-277`) con un `Layout` válido. Los dos bloques `unsafe` y sus `SAFETY` (`:272-273`, `:278-280`) no cambian y siguen siendo ciertos;
  - `cast_unsigned` es estable y limpio con `clippy::pedantic`;
  - la cuenta atrás de fallos es por hilo (`prim/mod.rs:42-52`), así que el test no puede pasar por casualidad en paralelo.
- `use std::alloc::Layout` solo en el módulo de tests (`:339`).
- Sin hallazgos. AD-06 (Miri de `prim::kdf` en la CI) sigue para la 1.10.

## Textos para el Abogado Digital (revisión final)

Todos provisionales; los de A6 están marcados en el anexo `docs/superpowers/specs/2026-10-27-seguridad-1.3.0-textos.md`.

1. **El diálogo** (`ui/screens/VaultUpgrade.kt:174-195`):
   - el título;
   - el cuerpo, con la propuesta de m-5 («cambia por dentro el código que cifra la bóveda, sin cambiar el cifrado ni su formato»);
   - «Más información»;
   - los botones;
   - los cuatro errores;
   - el texto de la bóveda que no cabe.
2. **`CORE_COPY_PENDING`** (las palabras de `UPGRADE_PENDING`) y **`CORE_COPY_COPYING`**, nuevo (`vault/VaultStore.kt:2103-2112`).
3. **Los textos de A6 con «de la 3.0»:**
   - la nota de Ajustes;
   - `AUTO_BACKUP_REPLACED` y `AUTO_BACKUP_REPLACED_SEVERAL`;
   - `autoBackupUnlistedText` (4 variantes);
   - `a6PartialText`;
   - `a6UnlistedInDoneText`;
   - `PASSWORD_CHANGE_REPLACE_COPIES`, con la propuesta de m-5 («y de antes de la 2.0 y de la 3.0»).
4. **Pendiente para la parte 7 (O-9) y el README de la parte 1:** decir que la primera apertura con la 3.0 deja un `seguridad-antes-de-3-0-…sgbak` en la carpeta de las copias, con la contraseña de entonces, y que A6 lo borra tras cambiarla.

## Repaso de la ronda de arreglos

Fecha: 19-12-2026. Commits `a9b73d0` (código y tests) y `86dd35a` (informe). Rango revisado: `git diff 9f27395..86dd35a -- ':!docs/superpowers/handoff/sdd-3.0/progress.md'`. Material: la sección «Ronda de arreglos» de `tarea-1.7-informe.md` y la parte A de `director-1.7-y-plan.md` (RP-1 a RP-11). Solo lectura salvo esta sección.

**Tests ejecutados** sobre `86dd35a`, sin la suite entera: `CopiaAntesDe30Test`, `OpeningTest`, `ImportFlowTest`, `CopiaAntesDe30TextosTest` y `ToolTextsTest`, con 39, 10, 9, 1 y 22 tests, todos en verde. La CI de `86dd35a` estaba en curso al escribir esto: `dependency-metadata` en verde y `build`, `jvm-check` y `nucleo` sin terminar.

### Veredicto

**Ningún Crítico ni Importante; dos menores.** Según RP-11, la ronda queda aprobada en cuanto la CI salga en verde y se apunte en el registro. Los dos menores se arreglan como todos, sin otra vuelta por el director.

| Severidad | Id | Hallazgo | Dónde |
|---|---|---|---|
| Menor | n-1 | En el camino del selector de «Importar de otra app», la pregunta de RP-2 sale antes de `copy()`, así que el documento vacío que ya creó el selector no se borra | `ui/screens/ImportScreen.kt:373-381`, `imports/ImportFlow.kt:36-40` |
| Menor | n-2 | El KDoc de `sinAvisoConSeguirSinCopia` dice que cubre «una exportación fallida» y el test no la prueba | `CopiaAntesDe30Test.kt` (`sinAvisoConSeguirSinCopia`) |

### Punto por punto

- **I-1 (RP-1), arreglado en la raíz.**
  - `export()` toma ahora `refs = coreCopies.refs ?: <las del estado> ?: return false`, bajo el mutex (`VaultStore.kt:1828`).
  - `coreCopies.refs` no es nulo exactamente mientras `vault` es el archivo del disco: lo pone `opened(... core = onDisk ...)` y lo quita `completeCoreLocked`. Este hace `drop()` dentro de `synchronized(opening)` y pone `vault = held` sin soltar el mutex en ningún momento (`:1777-1805`), así que `export()` nunca ve el par a medias.
  - Los archivos de esos adjuntos siguen en disco hasta `collectGarbage`, que va después.
  - Sirve igual para la v2 o v3 que espera la subida: `vault` es el archivo v2 o v3 del disco y `refs` sale de sus datos.
  - **Tests:**
    - `laExportacionDeAjustesDuranteLaCopiaSeRestaura` es el mismo caso con el que reproduje I-1, y ahora el oráculo de la 2.1.2 importa la copia con el adjunto de la papelera;
    - el camino de importar (`laCopiaDeAntesDeImportarDuranteLaEsperaSeRestauraYNoSeImporta`): copia válida y ningún guardado;
    - la versión v3 de los dos (`…ConUnaV3`), por el oráculo. Una v3 no tiene papelera, así que ahí se comprueba la coherencia, no el fallo de I-1. Basta para RP-1.
- **m-1.** `comprobarUnaCopiaDaPorBuenaLaCopia` (v4 con un adjunto en la papelera caducada: `attachmentsOk == 1`, sin incidencias) y `comprobarUnaCopiaYElOraculoConUnaV3`. Son los dos tests que yo había escrito aparte.
- **m-2.**
  - El llamante cancelado, con carpeta y sin ella: `unlockHook` cancela el trabajo dentro del bloque `NonCancellable`, y la copia o la pregunta llegan igual.
  - D-1 (`unaCarpetaQueNoContestaDejaLaEleccion`): justo antes de los 120 s no pregunta y justo después sí. La copia tardía queda apuntada, no pone la marca y no se avisa.
  - La guarda de `attempt` (`unaPasadaQueEsperoAlCerrojoSeAplaza`): una pasada que esperaba el cerrojo se aplaza y la siguiente copia es la de antes de la 3.0.
  - Las tres mutaciones que cuenta el informe son coherentes con lo que fijan estos tests.
- **m-3 (RP-8).**
  - Orden nuevo: se comprueba la época, se suelta la puerta dentro del monitor, se pone la marca fuera de él y se vuelve a mirar la época antes de guardar (`VaultStore.kt:1777-1805`).
  - Un bloqueo después de la elección devuelve `true` con la marca puesta y no escribe nada. La siguiente apertura, ya con marca, rehace la contabilidad y la recogida de adjuntos por el camino de siempre (`commit`).
  - Un bloqueo antes de soltar la puerta devuelve `false` y no pone la marca.
  - Ya no queda ninguna ventana en la que la marca esté puesta sin la elección aplicada.
  - El KDoc de `completeCoreCopy` dice la verdad. Test: `unBloqueoAlPonerLaMarcaNoGuardaDespues`.
- **m-4.** `backupMaxEntryBytes(version)` (`:1736-1738`).
- **m-5.** Los dos textos llevan la redacción aprobada, también en el anexo, y los fijan `CopiaAntesDe30TextosTest` y `ToolTextsTest`.
- **m-6 (RP-2).** `coreCopyRefusal()` (`VaultStore.kt:442`) se pregunta antes de la copia, tanto con la carpeta (`ImportScreen.kt:350`, dentro de `NonCancellable`) como con el selector (`ImportFlow.refusal`). Ver n-1.
- **RP-6.** D-3.0-1 queda apuntada en el KDoc de `PendingCoreCopy.blocking` y en el registro.
- **El aviso «Copia hecha» (RP-9 y RP-10):**
  - *Orden:* `NOTICE, CORE_COPY, CORE_COPY_DONE, UPGRADE, UPGRADE_DONE…` (`Opening.kt:24`, `:73`), solo con la bóveda abierta. Lo fija `theCoreCopyLineBeforeTheUpgradeAndNeverOverTheGate`, que recorre las 49 152 combinaciones.
  - *`appearanceReady`:* espera también a `coreCopyNotice == null` (`AppNavHost.kt:266`, fijado en `OpeningTest`).
  - *Cuándo sale:*
    - tras la copia automática, con su nombre: solo si `complete()` dio `true` (`PendingCoreCopy.kt:117-121`);
    - tras «Exportar una copia antes» con éxito: el diálogo solo pasa `exported = true` en esa rama (`VaultUpgrade.kt:237`) y `completeCoreCopy` solo avisa si `completeCoreLocked` dio `true` (`VaultStore.kt:1771`).
  - *Cuándo no sale:* con «Seguir sin copia», con la copia tardía (el tope devuelve `Failed`) ni con una elección de antes de un bloqueo (`false`). En el caso de RP-8, el bloqueo llega después de la elección y el aviso sí sale, en la siguiente apertura. Es correcto: la copia existe.
  - *Bloqueo y borrado:* se conserva tras un bloqueo, como el de la 2.0, y `destroy` lo quita (`:2093`).
  - *Estado:* solo en memoria, en un `StateFlow` de `PendingCoreCopy`; nada en `rememberSaveable` ni en preferencias. Guarda el nombre del archivo (`CopyResult.Saved.where`, `AutoBackup.kt:891`), que se muestra con `plainReportText`.
  - *Dibujo:* `FilterObscuredTouches`, y cerrarlo de cualquier forma cuenta como mostrado.
  - *Textos:* provisionales y fijados en `CopiaAntesDe30TextosTest`. Dicen la verdad: la automática está apuntada y A6 la borra; la de mano no está en ninguna lista (R15 de la 1.4.0). Un matiz para el Abogado: «esta también se borra» presupone que la copia sigue en la carpeta donde se hizo. Una copia movida o copiada a otro sitio no se borra, como ya dicen `AUTO_BACKUP_REPLACED` y los demás textos de A6.
- **Regresiones y carreras.**
  - Fuera de la espera, `export()` hace lo mismo que antes. `exportBeforeUpgrade` solo corre cuando la copia de la 3.0 ya no espera, porque la subida va después.
  - El aviso se pone después de soltar la puerta y no toca el mutex. `coreCopyRefusal()` solo lee.
  - No he encontrado carreras nuevas.

### [Menor] n-1: el documento vacío del selector cuando la puerta rechaza

- **Dónde:** `ImportScreen.copyTo` (`:373-381`) pasa `refusal = store::coreCopyRefusal` a `ImportFlow`, y `confirm()` vuelve con `CopyFailed` antes de llamar a `copy()` (`ImportFlow.kt:36-40`). Solo `copyToDocument` borra el documento cuando falla (`ImportScreen.kt:400-404`).
- **Qué pasa:** el documento que creó el selector (`CreateDocument`, 0 bytes) se queda con nombre de copia de antes de importar. Va contra la regla de la casa: nunca dejar una copia vacía o cortada que parezca una copia (`copyTo` ya borra «a document not asked for», `:369`).
- **Alcance:** muy estrecho. `confirm()` pregunta antes del selector, así que la puerta tendría que cerrarse entre el selector y su respuesta: un bloqueo y una apertura de una bóveda que no pudo guardar su marca. No se pierde nada.
- **Corrección:** hacer la pregunta dentro de la copia de ese camino. Por ejemplo, `copy = { store.coreCopyRefusal()?.let { discardDocumentNow(appContext, uri); CopyResult.Failed(it) } ?: copyToDocument(uri) }`, quitando `refusal` de ese `ImportFlow`. La otra opción es que `ImportFlow` acepte un `onRefused` que borre el documento. Hay que ajustar con ello el test de código fuente `importarPreguntaALaPuertaAntesDeSuCopia`.

### [Menor] n-2: un test que promete más de lo que prueba

`sinAvisoConSeguirSinCopia` dice en su KDoc «nor after an export that failed (then «Seguir sin copia»)», pero no hace ninguna exportación fallida. Que una exportación fallida no avise depende de la rama del diálogo (`VaultUpgrade.kt:237-243`), que no tiene test de JVM. Hay dos arreglos posibles:
- corregir el KDoc;
- o añadir el caso en la capa del `store`: `exportBeforeCore` que lanza (por ejemplo, la bóveda que no cabe), seguido de `completeCoreCopy(since)` sin `exported`, con `coreCopyNotice` nulo.

### Las inquietudes de la ronda

1. **El aviso al cambiar de bóveda.** Opino que se deje como está, igual que el de la 2.0.
   - El aviso es de esa bóveda: vive en su `VaultStore` y nombra su copia.
   - Si se borrara al cambiar, el usuario podría no saber nunca dónde quedó la copia, porque es el único sitio que lo dice y vive solo en memoria.
   - Enseñarlo al volver a esa bóveda dice la verdad y no tapa nada de la otra.
   - El coste es un toque más, una sola vez.
2. **RP-2 con la carpeta.** Correcto. El texto de la puerta (`CORE_COPY_PENDING` o `CORE_COPY_COPYING`) dice la verdad y sale donde hoy sale un fallo de la copia, sin escribir nada. Con el selector, ver n-1.
3. **Los términos de la §7.** Fuera de esta ronda: es para la 1.7 bis.

### Revisión experto-seguridad-cripto

- **I-1 cerrado por construcción.** Archivo y referencias se leen juntos bajo el mutex, y la puerta los suelta a la vez en `completeCoreLocked` (`VaultStore.kt:1777-1805`, `:1828`). Decisión (b) de la 1.4.0, CWE-367. Comprobado por el oráculo de la 2.1.2 en los dos caminos y en dos versiones.
- **No sale nada cifrado con el código nuevo:** `export()` empaqueta los bytes ya cifrados del disco.
- **RP-8:** ninguna elección hecha antes de un bloqueo se aplica después, y la marca nunca queda puesta sin la elección. Una de más, nunca una de menos.
- **El aviso no guarda secretos:** solo un nombre de archivo, en memoria, mostrado como texto plano.
- **n-1** no es un problema de confidencialidad: el documento queda vacío.

### Revisión Ingeniero Móvil Senior

- **Concurrencia:** `completeCoreCopy` sigue en `NonCancellable`. La comprobación de RP-2 va dentro del `NonCancellable` de `confirm()`, así que salir de la pantalla no la corta. El aviso es un `StateFlow` sin lógica de interfaz en el `store`.
- **Interfaz:** un solo dibujo, detrás de su condición (`AppNavHost.kt:314`; `eachDialogIsDrawnOnceBehindItsCondition`). Va antes de la elección de la v4, así que ningún diálogo cambia bajo el dedo (RP-10). La línea de Aspecto espera a que se cierre.
- **Estado:** solo en memoria. Si Android cierra la app antes de enseñarlo, el aviso se pierde, y se acepta (RP-9, punto 2).
- **Ciclo de vida:** el aviso pendiente sobrevive a un bloqueo y a un cambio de bóveda en el mismo proceso (inquietud 1), como el de la 2.0.

### Revisión Doctor Rust PhD

- La ronda no toca `nucleo/` ni el puente JNI: todo es Kotlin. La ronda de menores anterior (m-5, AD-12) sigue como estaba. Sin hallazgos.

### Textos para el Abogado Digital (revisión final), de la ronda

Todos provisionales:

1. **El aviso «Copia hecha»** (`ui/screens/VaultUpgrade.kt:289-334`):
   - el título;
   - el cuerpo de la copia automática, con el nombre;
   - el cuerpo de la copia a mano;
   - las dos «Más información». En la automática, valorar «si sigue en esa carpeta» junto a «esta también se borra», como dicen los textos de A6;
   - el botón «Entendido», el de la 2.0.
2. **`CORE_COPY_BODY`**, con la redacción de m-5.
3. **`PASSWORD_CHANGE_REPLACE_COPIES`**, con la redacción de m-5, también en el anexo.
