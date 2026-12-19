# Clavero 3.0, parte 1, tarea 1.7: la copia `seguridad-antes-de-3-0-` y su puerta (informe del implementador)

Fecha: 19-12-2026. Rama `ccr-ad702c64-hbv0n0`, desde `7f521e2` (el último commit con código, `2663954`). El trabajo de un implementador anterior se perdió al cambiar de contenedor sin confirmar; esta tarea se hizo de cero. Manda la tarea 1.7 del plan (`docs/superpowers/plans/2026-12-08-clavero-3.0-parte-1.md`), con I-6 del diseño (§17), los Ruling de `progress.md` y la auditoría del director (`auditoria-director-3.0-hasta-1.5.md`, §6 y §9, R-F).

Dos commits: el de la tarea (código, tests, el anexo de textos y este informe) y, aparte, la ronda de menores ya decididos (m-5, AD-05 y AD-12).

## 1. Qué hace

**La copia.** Un `.sgbak` escrito con `writeBackup` que lleva:
- el **archivo de la bóveda leído del disco**, byte a byte (`VaultStore.exportBeforeCore`, `app/src/main/java/app/seguridad/vault/VaultStore.kt:1709-1731`). Se lee con el mutex, con tope antes de leer (`readAtMost`, el tope de una entrada de copia, decisión (a)), y se comprueba que su texto da los mismos bytes. Nunca se codifica otra vez desde memoria;
- los adjuntos **tal como están en el disco antes de purgar la papelera**. La lista sale de los datos descifrados dentro de `prepare`, antes de `purgedTrash` (`:744-753` con la maestra, `:908-918` con la huella), y cada archivo se comprueba con su SHA-256 mientras se escribe (`writeCopy`, `:1734-1742`).

No se cifra nada de nuevo: nada pasa por el código que cambia esta parte.

**Dónde.**
- En la carpeta de las copias automáticas, si la hay: `AutoBackup.copyBeforeCore` (`app/src/main/java/app/seguridad/vault/AutoBackup.kt:824`), como `copyBeforeUpgrade`.
- Si no hay carpeta, o la copia falla, el diálogo `CoreCopyDialog` (`app/src/main/java/app/seguridad/ui/screens/VaultUpgrade.kt:213`) con «Exportar una copia antes» y «Seguir sin copia». Lo dibuja la navegación (`app/src/main/java/app/seguridad/ui/AppNavHost.kt:309`), en la cola de lo que sale solo, delante del de la 2.0 (`OpeningItem.CORE_COPY`, `app/src/main/java/app/seguridad/settings/Opening.kt:68`).

**La puerta** (`PendingCoreCopy`, `app/src/main/java/app/seguridad/vault/PendingCoreCopy.kt`, sobre el modelo de `PendingUpgrade`). Mientras la copia está pendiente:
- todo guardado se rechaza con códigos propios: `CORE_COPY_COPYING` mientras se hace la copia automática y `CORE_COPY_PENDING` mientras se pregunta (`VaultStore.kt:435`, `:2103-2112`). Pasa por `modifyData` (`:1079`), `changeMaster` (`:1641`) y `checkCanReplace` (`:1825`);
- el guardado de contabilidad (el que vuelve a envolver la clave al desbloquear, la marca del reloj y la papelera purgada) se queda en memoria (`held`) y no se escribe hasta después de la copia (`completeCoreLocked`, `:1757-1784`);
- `collectGarbage`, que borra los archivos de adjuntos huérfanos y los de la papelera vaciada, espera a la copia.

Las escrituras incluyen los borrados.

**Las copias automáticas y su rotación** esperan a esta copia en las dos pasadas, justo antes de esperar a la de la 2.0, que sigue justo antes del cerrojo (RC-3): `AutoBackup.kt:542` y `:584`. La copia programada se aplaza también (`:954`). La espera dura **mientras se copia y mientras se pregunta** (`coreCopyBlocking`). Es una diferencia con la 2.0, que solo esperaba mientras se copiaba: el plan pide que no salga ninguna copia automática hecha con Rust ni se rote una de la 2.1.x antes de esta copia o de «Seguir sin copia».

**Las dos copias** (bóveda v2 o v3): primero la de la 3.0 y después, con su propia elección, la de la subida a v4. Cada una lleva su prefijo y su A6 (`afterOpening` y `afterCoreCopy`, `VaultStore.kt:712-727`).

**La marca** `copiaAntesDe30` va por bóveda en los ajustes (`app/src/main/java/app/seguridad/settings/Settings.kt:202`). Se pone tras una copia guardada o tras «Seguir sin copia» (`AppContainer.kt:471-472`). La llevan desde el principio una bóveda creada con esta versión y una importada en un hueco vacío (`coreCopyNotNeeded`, `VaultStore.kt:445`, `:663`, `:1946`).

**Lo que hereda de la 2.0:**
- el tope de espera D-1, `UPGRADE_COPY_WAIT_MS` de 120 s, tras el cual se pregunta (`coreAutoCopyNotDone`);
- una copia cortada se borra y una completa que llega tarde solo se cuenta, sin anunciarse como la de antes de la 3.0;
- A6 la borra tras cambiar la maestra, apuntada con las de antes de importar;
- una bóveda que no cabe en una copia (fila 104) falla con el texto de siempre y deja el diálogo.

**Prefijo y nombres.** `CORE_COPY_PREFIX = "seguridad-antes-de-3-0-"`, `CORE_TEMP_NAME`, `CORE_COPY_NAME`, `TEMP_STAMP` y el recuento de las copias sin apuntar (`AutoBackup.kt:132-144`, `:1336`). `AppNameTest` fija el prefijo.

## 2. Ruling del implementador (para que el director los confirme)

- **R-1.7-a. La copia va después de derivar y antes de cualquier escritura.** El plan deja decidirlo. La copia del archivo no necesita la clave, pero la lista de adjuntos y su SHA-256 sí necesitan las entradas descifradas. Por eso la copia va tras la derivación, en el mismo desbloqueo, y antes de toda escritura: ni el guardado de contabilidad (`held`) ni `collectGarbage` corren hasta `completeCoreLocked`. Coste: ninguno para el usuario, porque es la misma derivación del desbloqueo.
- **R-1.7-b. La puerta resiste la cancelación.** `unlock` y `unlockWithKey` apuntan qué espera dentro del bloque `NonCancellable` y llaman a `afterOpening` en un `finally` también `NonCancellable` (`VaultStore.kt:680-695`). `completeCoreCopy` va entero en `NonCancellable` (`:1750`). Si la pantalla se va a mitad, la bóveda no se queda abierta sin preguntar ni guarda sin copia.
- **R-1.7-c. Sin aviso de «copia hecha» para la 3.0.** La 2.0 enseñaba una línea tras su copia (`UPGRADE_DONE`). Esta no, porque el plan no lo pide y sería un texto nuevo más para el Abogado. Si se quiere, es un `OpeningItem` más. **Inquietud 3**.
- **R-1.7-d. `CORE_COPY_PENDING` dice lo mismo que `UPGRADE_PENDING`.** Es un código propio, como pide el plan, con las mismas palabras, que ya pasaron por el Abogado. `CORE_COPY_COPYING` es nuevo y provisional.
- **R-1.7-e. `destroy` no pasa por la puerta.** Borrar una bóveda pide su maestra y su nombre (CR-7) y sus copias siguen en su carpeta, como en la 2.0.
- **R-1.7-f. `exportBeforeCore` es una función nueva.** No se reescribe `export()`: la de la 2.0 sigue intacta y las dos comparten solo `writeCopy`.

## 3. Tests (TDD)

`app/src/test/java/app/seguridad/vault/CopiaAntesDe30Test.kt`, 23 tests. Primero no compilaban (faltaban `CORE_COPY_PREFIX`, `coreCopyDone`…) y después pasaron a verde. Los nombres del plan son `laCopiaEsElArchivoDelDiscoTalCual` (:251, y la exportación del diálogo en :264), `lasCopiasAutomaticasEsperan` (:283, y con la copia lenta en :309), `lasDosCopiasEnOrden` (:336), `elOraculoAbreLaCopia` (:375), `laCopiaLlevaLosAdjuntosDeLaPapeleraCaducada` (:386), `unaBovedaQueNoCabePideElDialogo` (:487) e `importadaEnHuecoVacioNoPide` (:515). El `nadaSeEscribeAntesDeLaCopia` del plan va en cinco tests, uno por camino (:404-:460):
- maestra;
- huella;
- huella sin carpeta;
- subida a v4;
- un adjunto, un borrado y la contabilidad.

En los cinco, una `writeFile` y una carpeta que apuntan las escrituras comprueban que la primera llega después de la copia.

Además:
- `antesQueLaDeLa20`;
- `sinCarpetaPreguntaYSeguirSinCopiaPoneLaMarca`;
- `unBloqueoDejaLaEleccionParaLaProximaVez`;
- `unaBovedaNuevaNoPide`;
- `soloUnaVezPorBoveda`;
- `a6BorraLaCopia`;
- `unaCopiaCortadaSeBorraYUnaCompletaSoloSeCuenta`;
- `laCopiaTieneSuNombre`;
- `lasDosPasadasEsperanALaCopiaAntesQueALaDeLa20` (:643), un test del código fuente como el RC-3 de la 2.0.

**Mutaciones comprobadas:**
- con la lista de adjuntos tomada después de purgar, falla `laCopiaLlevaLosAdjuntosDeLaPapeleraCaducada`;
- sin las dos esperas de `AutoBackup`, falla `lasCopiasAutomaticasEsperan`.

En los dos casos se volvió atrás después.

**Tests que cambian:**
- `AppNameTest`: el prefijo nuevo;
- `OpeningTest`: `CORE_COPY` en `wanted` y en el recorrido de todas las combinaciones (ahora 2·4·1024·3), más `theCoreCopyFirstAndOnlyWithTheVaultOpen` y la llamada del diálogo detrás de su condición;
- `PlatformSourcesTest` y `DocumentUriTest`: 32 selectores en vez de 31 (el de «Exportar una copia antes», con `PickerPlace.EXPORT_COPY` y la guarda);
- los textos de A6 fijados (`AutoBackupF3Test`, `FinalLegalReviewTest`, `ToolTextsTest`, y `AutoBackupTargetsTest`, que además exige «de la 3.0» en todos);
- el anexo de textos `docs/superpowers/specs/2026-10-27-seguridad-1.3.0-textos.md`, que `ToolTextsTest` compara literal a literal, con cada línea cambiada marcada «en la 3.0, tarea 1.7, provisional para el Abogado».

## 4. Suites

Todas en este contenedor, con el SDK instalado en `/home/user/android-sdk`: cmdline-tools 17093898 con su suma comprobada, `platforms;android-37.0`, `build-tools;36.0.0`, `platform-tools`, el NDK `30.0.16248370` de la CI y `cargo-ndk` 4.1.2.

1. La orden completa de la app de CLAUDE.md, con el entorno tal cual y sin la ronda de menores: 2960 tests con 4 fallos.
   - Dos eran de esta tarea (los recuentos de selectores, 31 → 32) y se arreglaron.
   - Los otros dos eran los de AD-05 (`NucleoCargaTest.laCargaEsPerezosaEIdempotente` y `NucleoPuenteTest.elHookNoEscribe`), por `_JAVA_OPTIONS`.
2. La misma orden con `--continue`, sin `_JAVA_OPTIONS` en el entorno (AD-05): **BUILD SUCCESSFUL**, 2960 tests y 0 fallos, con `assembleDebug`, `lintDebug`, `checkLicense`, `checkFragmentVersion`, `checkAssets` y `checkCrateLicenses`.
3. `./gradlew -p jvm-check test --no-daemon --max-workers=1`, aparte, con el entorno tal cual y ya con el arreglo de AD-05: **BUILD SUCCESSFUL**, 2831 tests y 0 fallos.
4. El núcleo, tras la ronda de menores: `cargo fmt --check` limpio; `cargo clippy --all-targets --all-features -- -D warnings` limpio (solo queda el aviso de manifiesto sobre `subtle`, que ya estaba y es AD-08); `cargo test --locked` con 62 + 7 en verde, incluido el test nuevo. Miri (`nightly-2026-11-15`) en `prim::kdf::tests::la_sonda*`: `la_sonda_no_aborta` pasa y el test nuevo queda ignorado, como debe.
5. La orden completa de la app, otra vez con el entorno tal cual (con `_JAVA_OPTIONS`) y ya con la ronda de menores: **BUILD SUCCESSFUL**, 2960 tests y 0 fallos, con todas las tareas de la orden. AD-05 queda arreglado.

## 5. La ronda de menores (commit aparte)

- **m-5 y AD-12 (`nucleo/src/prim/kdf.rs`).**
  - El KDoc de `la_sonda_no_aborta` (`:663-667`) ya no promete que ese test recorra lo que el sistema no da. Ahora dice que por encima de `isize::MAX` no cabe en un `Layout` y es `SIN_MEMORIA` sin llegar al sistema.
  - El nulo de `System.alloc` lo recorre el test nuevo `la_sonda_dice_sin_memoria_si_el_sistema_no_la_da` (`:681-690`), fuera de Miri. Comprueba primero que `isize::MAX` cabe en un `Layout` y después que `sondear(isize::MAX.cast_unsigned())` es `SinMemoria`.
  - La documentación de `scrypt` (`:222-226`) ya dice que sondea con `sondear`, que pide la memoria directamente al sistema y la suelta sin escribirla, no con `reservar`.
  - El test nuevo cubre una rama que ya existía: pasa con el código tal cual, porque no arregla un fallo. Fallaría si esa rama abortara.
- **AD-05.** `NucleoCargaTest.kt:39` y `NucleoPuenteTest.kt:80` quitan también `_JAVA_OPTIONS` del entorno de la JVM hija. No se filtra «Picked up»: el test sigue exigiendo una salida de errores vacía.

## 6. Inquietudes

1. **Los textos de A6, más allá de `SettingsScreen.kt:406`.** El plan nombra esa línea, pero la copia de antes de la 3.0 también la borra A6 y también cuenta entre las copias sin apuntar. Para que los textos digan la verdad, cambian todos los que enumeran lo que A6 borra o deja:
   - `AUTO_BACKUP_REPLACED` y `AUTO_BACKUP_REPLACED_SEVERAL`;
   - `autoBackupUnlistedText`, con 4 variantes;
   - `a6PartialText`;
   - `a6UnlistedInDoneText`;
   - `PASSWORD_CHANGE_REPLACE_COPIES`;
   - la nota de Ajustes.

   Todos van al Abogado como provisionales. Si el director prefiere otra redacción («de antes de la 2.0 o de la 3.0» frente a «y de la 3.0»), es solo texto.
2. **La política y el README no cambian.** I-6 dice que el texto de la política espera a la parte 7 (O-9). El README tampoco nombra todavía el prefijo nuevo, y queda para el repaso de documentos de la parte.
3. **No hay línea de «copia hecha» para la 3.0** (R-1.7-c). Si el dueño o el Abogado la quieren, es un texto nuevo.
4. **La puerta de Contactos.** Con una bóveda v2 o v3 que espera la copia de la 3.0, `contactsGate` sigue diciendo el texto de la 2.0 (`UPGRADE_COPYING`) mientras se hace la copia, porque mira solo la subida. No guarda nada (la puerta rechaza el guardado) y no se tocó para no cambiar lo de la 2.0. Si se quiere el texto de la 3.0 también ahí, es un cambio de una línea.
5. **La espera de las copias automáticas mientras se pregunta** es más larga que en la 2.0 (§1). Es lo que pide el plan; lo apunto porque es una diferencia de comportamiento.
6. **El orden de la §9 de la auditoría** pone la ronda AD-05 y AD-12 antes de la 1.7. El coordinador pidió la 1.7 primero y los menores en un commit aparte después, y así se hizo; no cambia nada, porque son independientes.
7. **El contenedor.** Al probar Miri, `rustup` instaló solo el *nightly* más reciente, que no tiene Miri. Se usó el `nightly-2026-11-15`, que sí lo tiene. Es solo del contenedor y no toca el repositorio.

## Revisión experto-seguridad-cripto

- **Ningún secreto nuevo ni cifrado nuevo.** La copia lleva los bytes del disco tal cual (`VaultStore.kt:1709-1728`), ya cifrados con la maestra anterior. Nada se deriva ni se cifra otra vez, y no hay primitivas nuevas.
- **Integridad.** Cada adjunto se comprueba con su SHA-256 al escribirse (`writeCopy`, `:1734-1742`), y uno que no coincide es `CryptoFailure` con su nombre. El texto del archivo se compara con sus bytes antes de usarlo (`:1726`).
- **Decisión (a) de la 1.4.0, entradas enormes.** Se lee con tope antes de reservar (`readAtMost(max + 1)`, `:1721`), y por encima del tope sale el texto de «no cabe» (fila 104).
- **Decisión (b), carreras entre comprobar y usar.**
  - El archivo se lee bajo el mutex, y ningún guardado corre mientras la copia espera porque todos se rechazan bajo ese mutex (`:1079`).
  - `completeCoreLocked` comprueba la época del bloqueo dos veces, dentro y fuera de `synchronized(opening)` (`:1759`, `:1766`): un bloqueo o una reapertura a mitad no aplica una elección vieja (`unBloqueoDejaLaEleccionParaLaProximaVez`).
- **No se pierden datos.**
  - La papelera caducada no se borra del disco antes de la copia: `collectGarbage` va después (`:1779`), y la lista sale de los datos de antes de purgar (`:753`, `:918`).
  - Si falla la marca (`onCoreCopyDone`), la próxima apertura pregunta otra vez: puede haber una copia de más, nunca una de menos (`:1761-1764`).
- **A6.** La copia guarda la maestra anterior y A6 la borra tras cambiarla (`a6BorraLaCopia`). Todos los textos que dicen lo que se borra la nombran.
- **MASVS-STORAGE.** La copia va a la carpeta que eligió el usuario o al documento que crea él con la guarda de los selectores (`DocumentUriTest`). No hay registros con datos.

## Revisión Ingeniero Móvil Senior

- **Concurrencia.**
  - `unlock` y `unlockWithKey` sobreviven a la cancelación del llamante: `afterOpening` va en un `finally` con `NonCancellable` (`VaultStore.kt:680-695`).
  - `completeCoreCopy` también (`:1750`).
  - La copia automática corre en el `scope` de `AutoBackup` con su cerrojo (`AutoBackup.kt:824`) y nunca espera a `coreCopyBlocking`, que sería esperarse a sí misma (lo comprueba `lasDosPasadasEsperanALaCopiaAntesQueALaDeLa20`).
- **Estado.** El estado de la puerta vive en `PendingCoreCopy`, con `StateFlow` y `@Volatile`, cambiado bajo `synchronized(opening)` (`PendingCoreCopy.kt:60-70`). No hay `rememberSaveable` ni `Bundle` con secretos: la lista de adjuntos y el `held` se quedan en memoria y se borran al bloquear (`VaultStore.kt:1004`).
- **Interfaz.**
  - El diálogo lo dibuja una sola vez la navegación, detrás de su condición (`AppNavHost.kt:309`; `OpeningTest.eachDialogIsDrawnOnceBehindItsCondition`).
  - Va delante del de la 2.0 y solo con la bóveda abierta (`Opening.kt:68`).
  - El selector de «Exportar una copia antes» pasa por `rememberDocumentPicker` con `PickerPlace.EXPORT_COPY` (`VaultUpgrade.kt:225`).
- **Rendimiento.** La lectura del archivo va en `io` (`:1721`) y la copia, fuera del hilo principal. El desbloqueo no añade ninguna derivación.
- **Lint** sin errores (`lintDebug` en verde).

## Revisión Doctor Rust PhD

- La tarea 1.7 no toca `nucleo/` ni el puente: es Kotlin. La ronda de menores sí toca el núcleo:
  - `nucleo/src/prim/kdf.rs:222-226`: la documentación de `scrypt` ya nombra `sondear`.
  - `nucleo/src/prim/kdf.rs:662-667`: el KDoc de `la_sonda_no_aborta` dice lo que recorre.
  - `nucleo/src/prim/kdf.rs:681-690`: el test nuevo, con `cfg_attr(miri, ignore = …)`. Recorre la rama `bloque.is_null()` de `sondear` (`:275-277`) con un `Layout` válido. Ese bloque `unsafe` no cambia: su `SAFETY` (`:272-273`) sigue cierto (tamaño distinto de cero y alineación 1).
  - `nucleo/src/prim/kdf.rs:338`: `use std::alloc::Layout` en el módulo de tests.
- `cargo fmt --check`, `clippy -D warnings` (todas las features y todos los objetivos), `cargo test --locked` y Miri en las dos sondas, en verde (§4).
- AD-05, en los tests del puente de la JVM (`NucleoCargaTest.kt:39`, `NucleoPuenteTest.kt:80`): solo el entorno del proceso hijo. Siguen exigiendo una salida de errores vacía.

## Textos para el Abogado Digital (revisión final)

Todos provisionales:

1. **El diálogo de la copia antes del núcleo nuevo** (`ui/screens/VaultUpgrade.kt:174-195`):
   - título: «Copia antes de seguir»;
   - cuerpo: «Esta versión cambia por dentro cómo se cifra la bóveda, sin cambiar su formato. Antes de guardar nada, exporta una copia de la bóveda tal como está.»;
   - «Más información», el mismo texto que el de la 2.0: «La copia guarda la bóveda tal como está ahora, cifrada con tu contraseña maestra. Hasta que elijas, la bóveda se puede ver pero no se guarda ningún cambio.»;
   - botones: «Exportar una copia antes» y «Seguir sin copia»;
   - errores: «No se pudo guardar la copia. Vuelve a intentarlo o sigue sin copia.», «No se pudo seguir. Vuelve a intentarlo.», «No se pudo hacer la copia automática de antes de seguir.» y la línea de la copia que no terminó a tiempo;
   - con una bóveda que no cabe: «Puedes seguir sin copia: la bóveda se guardará con esta versión.»
2. **Los rechazos de un guardado mientras la copia espera** (`vault/VaultStore.kt:2103-2112`):
   - `CORE_COPY_PENDING`, con las palabras de `UPGRADE_PENDING`: «Antes de guardar nada, elige en el aviso si exportas una copia de la bóveda.»;
   - `CORE_COPY_COPYING`, nuevo: «Clavero está preparando la bóveda para esta versión, con su copia automática si la hay. Espera a que termine e inténtalo otra vez.»
3. **Los textos de A6 con la copia de antes de la 3.0** (inquietud 1):
   - la nota de Ajustes: «… y las de antes de la 2.0 y de la 3.0 (seguridad-antes-de-2-0-… y seguridad-antes-de-3-0-…); nunca otros archivos de la carpeta…»;
   - `AUTO_BACKUP_REPLACED` y `AUTO_BACKUP_REPLACED_SEVERAL` («… y las de antes de la 2.0 y de la 3.0 hechas antes del cambio…»);
   - `autoBackupUnlistedText` y `a6UnlistedInDoneText` («(automática, de antes de importar o de antes de la 2.0 o de la 3.0)»);
   - `a6PartialText`;
   - el botón `PASSWORD_CHANGE_REPLACE_COPIES` («… (automáticas, de antes de importar y de antes de la 2.0 o de la 3.0)»).

   Están todos en el anexo `docs/superpowers/specs/2026-10-27-seguridad-1.3.0-textos.md`, marcados.
4. **La política** (`docs/privacidad.html`) no cambia en esta tarea: espera a la parte 7 (I-6, O-9).

## Ronda de arreglos

Fecha: 19-12-2026. Rama `ccr-ad702c64-hbv0n0`, empezada sobre `426f478` (el coordinador subió documentos mientras tanto, hasta `9f27395`). Fuentes: la revisión (`tarea-1.7-revision.md`: I-1 y m-1 a m-5) y la parte A del dictamen del director (`director-1.7-y-plan.md`, RP-1 a RP-11; m-6 nuevo). TDD: cada test nuevo se vio fallar antes del arreglo. Los que cubren código que ya existía se vieron fallar con una mutación, revertida después:
- `laExportacionDeAjustesDuranteLaCopiaSeRestaura`, `laCopiaDeAntesDeImportarDuranteLaEsperaSeRestauraYNoSeImporta` y `unBloqueoAlPonerLaMarcaNoGuardaDespues` fallaban con el código de antes;
- los dos tests de cancelación fallan si `afterOpening` deja de ir en el `finally` y hay un punto de suspensión antes;
- `unaCarpetaQueNoContestaDejaLaEleccion` falla sin `autoCopyNotDone`;
- `unaPasadaQueEsperoAlCerrojoSeAplaza` falla sin la guarda de `attempt`;
- los demás no compilaban antes de la API nueva.

### Qué cambia

| Punto | Qué | Dónde |
|---|---|---|
| I-1 (RP-1) | `export()` empareja el archivo con sus adjuntos: mientras la copia de antes de la 3.0 espera, `refs = coreCopies.refs ?: las del estado ?: return false`. El KDoc de `export()` explica por qué. Cubre «Exportar una copia» de Ajustes, la copia de antes de importar (en la carpeta y en un documento) y cualquier camino nuevo | `vault/VaultStore.kt:1803-1828` |
| m-6 (RP-2) | «Importar de otra app» pregunta a la bóveda antes de su copia: mientras la copia de antes de la 3.0 espera, da el texto de la puerta y no hace ninguna copia. Es solo de cortesía: el guardado lo sigue rechazando la puerta | `VaultStore.coreCopyRefusal` (`:442`); `imports/ImportFlow.kt:36-40` (`refusal`); `ui/screens/ImportScreen.kt:350` y `:379` |
| m-3 (RP-8) | `completeCoreLocked` primero comprueba la época y suelta la puerta, y después pone la marca, fuera del monitor. Un bloqueo después de la elección deja la marca puesta y no guarda nada después; lo retenido se rehace en la siguiente apertura. El KDoc de `completeCoreCopy` dice ahora la verdad | `VaultStore.kt:1760-1793` |
| m-4 | `exportBeforeCore` usa `backupMaxEntryBytes(version)` | `VaultStore.kt:1736-1738` |
| m-5 | `CORE_COPY_BODY` y `PASSWORD_CHANGE_REPLACE_COPIES`, con la redacción de la revisión (y en el anexo de textos) | `ui/screens/VaultUpgrade.kt:177-179`; `tools/ToolTexts.kt:510` |
| D-3.0-1 (RP-6) | Apuntada como diferencia aceptada en el registro y en el KDoc de `PendingCoreCopy.blocking` | `progress.md:166` (entró con `6d446a8`); `vault/PendingCoreCopy.kt` |
| Aviso (RP-9, RP-10) | «Copia hecha»: un `AlertDialog` con el patrón de la 2.0 y su estado solo en memoria (`PendingCoreCopy.notice`, `VaultStore.coreCopyNotice` y `coreCopyNoticeShown`). Sale tras la copia automática (con su nombre) y tras «Exportar una copia antes» con éxito (`completeCoreCopy(since, exported = true)`). No sale con «Seguir sin copia», con una exportación fallida, con una copia tardía ni con una elección anterior a un bloqueo. Se conserva tras un bloqueo, como el de la 2.0, y borrar la bóveda lo quita. Orden de la cola: `NOTICE, CORE_COPY, CORE_COPY_DONE, UPGRADE, UPGRADE_DONE…`, solo con la bóveda abierta; `appearanceReady` espera también a que se cierre | `vault/PendingCoreCopy.kt:23-45`, `:117-121`, `:131-139`; `VaultStore.kt:444-452`, `:1769-1773`, `:2093`; `settings/Opening.kt:24`, `:49`, `:73`; `ui/AppNavHost.kt:263-266`, `:307`, `:314`; `ui/screens/VaultUpgrade.kt:289-334` |

**Tests nuevos.** En `CopiaAntesDe30Test.kt` (de la línea 680 en adelante), 21:
- para I-1, la exportación de Ajustes y la copia de antes de importar durante la espera, cada una con una v4 y con una v3, todas abiertas por el oráculo, y en el camino de importar sin que se guarde nada;
- para RP-2, el código fuente de `ImportScreen`;
- para m-1, «Comprobar una copia» con una v4 y con una v3, más el oráculo;
- para m-2, el llamante cancelado (con carpeta y sin ella), el tope D-1 de 120 s (la copia tardía queda apuntada, no pone la marca y no se avisa) y la guarda de `attempt`;
- para m-3, un bloqueo al poner la marca;
- cinco del aviso (`elAvisoDeLaCopiaAutomaticaSaleUnaVez`, `elAvisoDeLaExportacionSaleUnaVez`, `sinAvisoConSeguirSinCopia`, `unBloqueoAntesDeVerloLoDejaParaLaProximaApertura` y `unaCarpetaQueNoContestaDejaLaEleccion`).

Fuera de ese archivo:
- `ui/screens/CopiaAntesDe30TextosTest.losTextosDeLaRonda`: los textos fijados y un nombre con controles que sale como texto plano. Va en `ui/` porque `jvm-check` deja fuera esa carpeta;
- `ImportFlowTest.whileTheCopyBefore30WaitsNoCopyIsMade`;
- en `OpeningTest`, `theCoreCopyLineBeforeTheUpgradeAndNeverOverTheGate` (el orden, nunca sobre la puerta y la espera de `appearanceReady`), con el recorrido de todas las combinaciones ampliado (2·4·2048·3) y el diálogo dibujado una sola vez detrás de su condición;
- en `ToolTextsTest`, el botón de A6 y su anexo.

### Suites

1. **La orden completa de la app** (CLAUDE.md, con el entorno tal cual, `--continue`): **BUILD SUCCESSFUL**, 2979 tests y 0 fallos, con `assembleDebug`, `lintDebug` y los `check*`.
2. **`./gradlew -p jvm-check test`**, aparte: **BUILD SUCCESSFUL**, 2849 tests y 0 fallos.
   - La primera vez no compiló, porque `CopiaAntesDe30Test` importaba textos de `ui/`, que `jvm-check` excluye. Se arregló moviendo ese test a `ui/screens/CopiaAntesDe30TextosTest.kt`.
   - Las dos suites se volvieron a pasar después.
3. **El núcleo**: no se toca en esta ronda.

### Inquietudes de la ronda

1. **Cambiar de bóveda con el aviso pendiente.** El aviso vive en el `VaultStore` de cada bóveda, como el de la 2.0. Cambiar de bóveda lo quita de la pantalla porque la navegación mira la bóveda activa. Si se vuelve a la primera con el mismo objeto, el aviso sale entonces. Es lo mismo que hace la 2.0; lo apunto por si el director prefiere borrarlo al cambiar.
2. **RP-2 con la carpeta.** `confirm()` pregunta a la puerta antes de `copyBeforeImport()`, así que con la carpeta no se hace la copia. El texto que ve el usuario es el de la puerta (`CORE_COPY_PENDING` o `CORE_COPY_COPYING`), en el sitio donde hoy sale un fallo de la copia.
3. **Los términos de la §7.** La decisión del dueño de `f4f3d9d` (los mismos términos que EgtKorin) cambia la parte B del dictamen. No toca esta ronda; es para la 1.7 bis.

### Revisión experto-seguridad-cripto

- **I-1 cerrado en la raíz.** Bajo el mutex, `coreCopies.refs` no es nulo exactamente mientras `vault` es el archivo de disco de antes de purgar (`VaultStore.kt:1828`; `completeCoreLocked` suelta las dos cosas juntas, `:1782-1785`). Los archivos de esos adjuntos siguen en disco hasta `collectGarbage`, que va después (`:1800`). Decisión (b) de la 1.4.0: una sola lectura coherente.
- **No sale nada cifrado con el código nuevo.** La copia empaqueta lo que ya está cifrado en disco. Comprobado con el oráculo de la 2.1.2 en los dos caminos y con dos versiones (`CopiaAntesDe30Test.kt:691-779`).
- **RP-8.** Una elección hecha antes de un bloqueo nunca deja la marca sin la elección aplicada (`:1780-1793`). Tras el bloqueo no se escribe nada (`unBloqueoAlPonerLaMarcaNoGuardaDespues`).
- **El aviso no guarda nada secreto.** Solo el nombre del archivo, nunca una ruta ni un URI, y en memoria. Se muestra con `plainReportText` (`VaultUpgrade.kt:303-308`) y con `FilterObscuredTouches` (`:327`). Lo de A6 que dice es cierto en los dos casos (R15 de la 1.4.0).
- **«Comprobar una copia»** da por buena la copia de una v4 y la de una v3 (m-1), y el aviso remite a ella con respaldo.

### Revisión Ingeniero Móvil Senior

- **Concurrencia.** `completeCoreCopy` sigue en `NonCancellable`. El aviso se pone después de `complete()` en el camino automático (`PendingCoreCopy.kt:117-121`) y después de `completeCoreLocked` en el manual (`VaultStore.kt:1771`). Un `StateFlow` sin lógica de UI en el `store`.
- **Interfaz.** El aviso lo dibuja la navegación una sola vez, detrás de `showing == OpeningItem.CORE_COPY_DONE` (`AppNavHost.kt:314`), antes de la elección de la v4 (RP-10: ningún diálogo cambia bajo el dedo). Cerrarlo de cualquier forma cuenta como mostrado. La línea de Aspecto espera a que se cierre (`:266`).
- **Estado.** Nada en `rememberSaveable` ni en preferencias: si Android cierra la app antes, el aviso se pierde y se acepta (RP-9, punto 2).
- **Importar.** La comprobación va dentro del `withContext(NonCancellable)` de `confirm()` (`ImportScreen.kt:350`), así que salir de la pantalla no la corta.

### Revisión Doctor Rust PhD

- Esta ronda no toca `nucleo/` ni el puente JNI: todo es Kotlin. No he corrido el núcleo. La ronda de menores anterior (m-5, AD-12) sigue como estaba.

### Textos para el Abogado Digital (revisión final), de la ronda

Todos provisionales:

1. **El aviso «Copia hecha»** (`ui/screens/VaultUpgrade.kt:289-334`):
   - título: «Copia hecha»;
   - cuerpo de la copia automática: «Antes de guardar nada con esta versión, Clavero ha hecho una copia de la bóveda tal como estaba. Está en la carpeta de la copia automática: «NOMBRE».»;
   - cuerpo de la copia a mano: «La copia de la bóveda tal como estaba se ha escrito en el sitio que elegiste.»;
   - «Más información» de la automática: «La copia está cifrada con tu contraseña maestra de ahora. Si cambias la contraseña maestra y eliges borrar las copias anteriores, esta también se borra. Puedes revisarla con «Comprobar una copia».»;
   - «Más información» de la copia a mano: «La copia está cifrada con tu contraseña maestra de ahora. Clavero no la apunta, así que no la borra si cambias la contraseña maestra. Puedes revisarla con «Comprobar una copia».»;
   - botón: «Entendido», el de la 2.0.
2. **`CORE_COPY_BODY`**, nuevo: «Esta versión cambia por dentro el código que cifra la bóveda, sin cambiar el cifrado ni su formato. Antes de guardar nada, exporta una copia de la bóveda tal como está.»
3. **`PASSWORD_CHANGE_REPLACE_COPIES`**, nuevo: «Hacer una copia nueva y borrar las anteriores (automáticas, de antes de importar y de antes de la 2.0 y de la 3.0)». En el anexo de textos, marcado.
4. **Lo que dice «Importar de otra app»** mientras espera la copia de antes de la 3.0: los textos ya listados de la puerta (`CORE_COPY_PENDING` y `CORE_COPY_COPYING`), sin texto nuevo.

## Menores del repaso de la ronda (n-1 y n-2)

19-12-2026: arreglados los dos menores del «Repaso de la ronda de arreglos» de `tarea-1.7-revision.md`.
- **n-1.** En el camino del selector, `copyTo` ya no pasa `refusal` a `ImportFlow`. Su copia es `copyToDocumentUnlessShut(uri)`, que pregunta a la puerta justo antes de escribir y, si la puerta rechaza, borra el documento vacío del selector (`discardDocumentNow`) y devuelve `CopyResult.Failed` con el texto de la puerta (`ui/screens/ImportScreen.kt`).
  - `ImportFlow` pierde el parámetro `refusal`, que ya no usaba nadie, y su test (`ImportFlowTest.whileTheCopyBefore30WaitsNoCopyIsMade`). Su KDoc dice ahora que la puerta la miran las copias de quien llama.
  - `importarPreguntaALaPuertaAntesDeSuCopia` exige la pregunta dentro de la copia, con el borrado entre la pregunta y `copyToDocument(uri)`, y que no quede ningún `refusal =`. Lo vi fallar antes del arreglo.
- **n-2.** `sinAvisoConSeguirSinCopia` hace ahora, en la capa del store, una exportación que falla: `exportBeforeCore` sobre un documento que no se puede escribir lanza la excepción, no hay aviso, la copia sigue pendiente y «Seguir sin copia» después tampoco avisa.
  - El caso pasaba ya con el código actual. Para comprobar que el test detecta el fallo, hice que `exportBeforeCore` avisara al empezar y el test falló (`expected null, but was:<Manual>`). Después lo dejé como estaba.
- **Suites:**
  - app, con la orden completa de CLAUDE.md: BUILD SUCCESSFUL, 2978 tests y 0 fallos (uno menos, porque se quita el test de `ImportFlow`);
  - `jvm-check`, aparte: BUILD SUCCESSFUL, 2848 tests y 0 fallos;
  - núcleo: no se toca.
- **Sin textos nuevos.**
- **Revisiones:**
  - experto-seguridad-cripto: ya no queda ningún documento vacío con nombre de copia;
  - Ingeniero Móvil Senior: el borrado va dentro de `NonCancellable`, igual que el de `copyToDocument`;
  - Doctor Rust PhD: nada de Rust.
