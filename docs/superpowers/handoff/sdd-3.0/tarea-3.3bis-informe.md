# Tarea 3.3 bis: una copia está borrada cuando ya no se ve (R84, R85, R89). Informe

Rama `local/parte-3-k33bis`, sobre `67b34d1d`. Dos *commits* y la ronda de R91, sin subir. Rutas desde `app/src/main/java/app/seguridad/`.

**Resultado:** hecha en la JVM. Ningún camino de `AutoBackup` borra, olvida una copia ni dice «se borraron» sin una lista de fiar. Si ha borrado algo, manda la lista de después. **Falta verlo en Android de verdad** (`listaAMedias`, 3.6 bis): `SafBackupTarget` no se ejecuta en la JVM y aquí solo se comprueba su fuente.

## 1. Lo que quedaba por decidir

R91 lo resuelve: visto bueno a los tres tests con la preparación cambiada (`AutoBackupTest.conLaCopiaEscritaNuncaDiceQueNoHay`, caso «normal»; `InternoTest.copiasAutomaticas`; `AutoBackupTest.upToDateCopyIsNotRepeatedAtUnlock`), la política no se toca, y el flujo `p04` y la fila sin nombre se arreglan (abajo, «Tras la revisión»).

Sigue como límite la copia suelta fuera de la carpeta: si el proveedor enseña las copias nuevas y no una anterior, la lista es de fiar y esa se olvida.

Las líneas de las secciones 2 a 4 son las de `503b5651`; las de los arreglos, las de «Tras la revisión».

## 2. Qué cambia

- **Lista de fiar** (`vault/AutoBackup.kt:1201`): hasta tres veces, con 2 s entre una y otra, y con el testigo. Solo se repite ante una `IOException` o sin testigo; otra excepción (permiso, memoria) sale a la primera y tampoco borra nada.
- **`rotate`** (`:1369`): el testigo es el id de la copia nueva. Tras borrar, todo sale de la última lista (`:1421`): lo que queda, los destinos, los temporales y las no apuntadas.
- **Sin lista de fiar** (`:1016-1025`): siguen todas las apuntadas, la petición y sus destinos. Si se importó durante la espera, no se apunta nada de la bóveda anterior. Si se borra la bóveda, la espera se corta.
- **Aviso** (`:971`, `:1023`, `:1221`): sin A6 y con menos copias apuntadas que las que se guardan, no se avisa.
- **`removed()`** (`:1177`): la lista de después trae otro de los archivos de antes, si lo había. Vale cualquiera de Clavero, no solo del mismo tipo. (La de antes se pedía una vez; desde R91-2, también con testigo.)
- **`nombres`** (`:71`, `:1293`; `android/SafBackupTarget.kt:109`) y los tres avisos (`SafBackupTarget.kt:123`, `:138`); `delete` lanza si no ve el id (`:113`).
- **Horas y cifras:** `missed` (`:917`), los once `[0-9]` y `backupFileName` con `Locale.ROOT`.
- **Textos:** `AUTO_BACKUP_REPLACED`, `_SEVERAL` (`:195`, `:205`) e `IMPORT_REMOVED` (`imports/ImportTexts.kt:438`).

**Archivos fuera de la lista del plan,** porque sin ellos no quedaba en verde: `InternoTest`, `AutoBackupTargetsTest` (espera los 4 s), `FinalLegalReviewTest`, `ImportTextsTest`, `BackupTest` y el anexo `specs/2026-10-27-seguridad-1.3.0-textos.md`, que `ToolTextsTest` compara letra por letra.

## 3. Pruebas

**Rojo 1,** con `nombres` declarada y sin usar: `234 tests completed, 19 failed`. Varios caían antes de llegar a la rotación; se reordenaron.
**Rojo 2,** solo `AutoBackupTest`, con el nombre ya sacado de `nombres`: doce fallos. Entre ellos:

| Test | Por qué cae |
|---|---|
| `unaListaQueNoEsDeFiarNoOlvidaNada` | con la carpeta vacía y sin aviso, A6 se daba por hecha |
| `conLaListaAMediasA6NoTermina` | lo mismo |
| `loQueSeDiceBorradoSeComprueba` | olvidaba tres copias que seguían ahí |
| `laListaQueAcabaDeCargarseRota` | no volvía a pedir la lista |
| `sinNadaQueBorrarNoAvisa`, `laPrimeraCopiaConUnFalloDespuesNoAvisa` | avisaba en la primera copia |
| `laDeLaMaestraDeAntesSoloEstaBorradaSiSeVe` | mandaba lo que decía `delete` |
| `unCambioDelMismoSegundoQueLaCopiaSeCopia` | 0 copias, se esperaba 1 |

`conLaListaAMediasLaCopiaSeEscribe` se ve en rojo por lo suyo en la tabla siguiente. `elNombreDeLaCopiaNoDependeDeLaRegion` dio `٢٠٢٦١٠٢٦`, y `nadieUsaClasesUnicodeParaCifras`, las once líneas.

**Verde:** `BUILD SUCCESSFUL in 6m 45s`, 2508 tests, 0 omitidos, 0 fallos. Entran `vault`, `settings`, `imports` y `tools` enteros, `InternoTest`, `AppContainerVaultsTest`, `PlatformSourcesTest`, `BorradosTest`, `CryptoInventarioTest` y `PublishedFilesNameNoModelTest`. `check-cabeceras`: 748 archivos, bien.
**Sin ejecutar:** la batería entera, `jvm-check`, `lint` y Android.

**Con el código roto a propósito,** y restaurado (12 cambios, todos detectados):

| Cambio | Cae, entre otros |
|---|---|
| Rotar sin testigo | `unaListaQueNoEsDeFiarNoOlvidaNada`, `conLaListaAMediasA6NoTermina` |
| Manda `delete` | `loQueSeDiceBorradoSeComprueba` y once más de A6 y rotación |
| Vale la lista de después aunque no sea de fiar | `unaListaQueNoEsDeFiarNoOlvidaNada` |
| El nombre sale de `list` | `conLaListaAMediasLaCopiaSeEscribe` |
| Avisar siempre; no avisar nunca | `laPrimeraCopiaConUnFalloDespuesNoAvisa`, `sinNadaQueBorrarNoAvisa` |
| `removed()` sin testigo | `laDeLaMaestraDeAntesSoloEstaBorradaSiSeVe` |
| Pedir la lista una sola vez | `laListaQueAcabaDeCargarseRota` |
| Seguir tras la cancelación | `siSeCancelaMientrasSeEsperaLaListaNoSigue` |
| No mirar la bóveda si la lista falla | `siSeImportaMientrasSeEsperaLaListaNoSeBorraNiSeApunta` |
| Sin `EXTRA_INFO`; `delete` calla si no ve el id | `laListaDeLaCarpetaMiraLosTresAvisosYBorrarLaUsa` |

En la JVM, los tres avisos llegan a `AutoBackup` como la misma `IOException`: allí son un solo caso. Los distingue el test de fuente.

## 4. Riesgos

- **Espera:** hasta 8 s por carpeta con el cerrojo de las copias, no el de la bóveda. Una importación que empiece entonces espera su copia.
- **Proveedor que nunca da una lista de fiar:** no rota, y la lista de copias crece (límite de R85).
- **Aviso inexacto:** si se borró y la lista de después no es de fiar, sale «no se pudieron borrar las antiguas», aunque quizá sí. La próxima copia lo aclara.

## Revisión experto-seguridad-cripto

- La ausencia solo cuenta con testigo por id (`vault/AutoBackup.kt:1201`, `:1369`, `:1421`). Ante la duda, la copia sigue apuntada y A6, pendiente.
- La bóveda se vuelve a mirar antes de cada borrado y tras cada espera; ninguna lista leída antes de la copia se escribe (R89-4, intacta).
- Sin cambios en primitivas, claves, formatos, dependencias ni registros.

## Revisión Ingeniero Móvil Senior

- La espera es `delay`, cancelable y fuera del hilo principal; una cancelación no se confunde con un fallo de la carpeta (`:1016`, `:1189`).
- Escribir ya no depende de que la lista esté entera (`:1293`).
- `EXTRA_ERROR` y `EXTRA_INFO` cuentan con solo estar, aunque vengan vacíos.

## Textos para el Abogado Digital (revisión final)

- `AUTO_BACKUP_REPLACED` y `_SEVERAL`: el final de R85 §5, con «copiado o movido» (R91-9). `IMPORT_REMOVED`: el de R84 §7.
- La política no cambia (R91).
- El aviso inexacto de §4.

## Tras la revisión (R91)

Líneas de `vault/AutoBackup.kt` si no se dice otra cosa.

| Punto | Arreglo | Test | Rojo, antes del arreglo |
|---|---|---|---|
| R91-1 | `:1200` | `laUnicaCopiaDeLaMaestraDeAntesNoSeDaPorBorradaSiFallaElBorrado` | `listed expected:<[doc-1]> but was:<[]>` |
| R91-2 | `:1193`, `:1195`; quien la llama, `:861` y `:1157` | `laDeLaMaestraDeAntesEsperaALaLista` | `import copy: false, imported in the wait: false: asked again` |
| R91-3 | `:1014`, `:1393`, `:1436-1438` | `siSeQuitaLaCarpetaMientrasSeEsperaNoSeBorra` | `waiting, A6: null: nothing more is deleted expected:<0> but was:<7>` |
| R91-3 | los mismos | `siLosAjustesNoSeLeenAMitadDeBorrarDecideLaLista` | `after 1 deleted: it stops expected:<1> but was:<5>` |
| R91-4 | `:1415`, `:1421` | `unaCopiaApuntadaConNombreTemporalNoSeBorra` | `previous, A6: false: only what was asked for expected:<[]> but was:<[doc-2]>` |
| R91-5, R91-6 | `android/SafBackupTarget.kt:114`, `:129-130` | `laListaDeLaCarpetaMiraLosTresAvisosYBorrarLaUsa` (fuente) | seguía `children(whole = true).none` |
| R91-7 | ya se cumplía, `:1453` | `unTemporalQueNoSeBorraSeAvisa` | en verde desde el principio; rojo solo con la línea rota |
| R91-9 | `:203`, `:213` y el anexo | `o2AndR6TheA6TextsAreTheProposedOnes`, `m1 the replacement's text…` | `copiado [o movido ]a otro sitio` |
| Copia de antes de importar | ya se cumplía, `:1451` | `loQueSeDiceBorradoSeCompruebaTambienEnLaDeAntesDeImportar` | en verde desde el principio; rojo solo con la línea rota |

- **Rojo:** 290 tests, 8 fallos, los de la tabla. Cada test recorre varios casos y se para en el primero que falla; los demás casos se ven en las mutaciones.
- **M-3 con solo la copia nueva excluida: rojo.** No basta el arreglo de la revisión; hacen falta también las listas de copias y de antes de importar.
- **Detalles:** el flujo `p04` y `.maestro/README.md:73`; `IMPORT_REMOVED` sin verde (`ui/screens/ImportScreen.kt:681`); los KDoc de `list` (`:67`) y de la clase, con L-3.3 (`:384`).
- **El caso de antes de importar** es un test aparte, con el nombre de `loQueSeDiceBorradoSeComprueba` y un final, para que cada uno falle por lo suyo.
- **Carpeta quitada mientras se escribe:** no se borra nada y sus listas vuelven enteras. La copia nueva queda en la carpeta sin apuntar (límite de R91-10), salvo que se vuelva a elegir antes de acabar.

**Tests de antes tocados:** la espera de 4 s de `inFlightCopyNeverListedIsNotCountedAsDeleted` y los textos de R91-9 (R91-8); en `AutoBackupTargetsTest`, el doble tiene `nombres` propio y por eso un `failListFrom` pasa de 1 a 0. Ningún otro valor esperado cambia.

**Con el código roto a propósito** (16 cambios, 219 tests cada vez, todos detectados y restaurados):

| Cambio | Cae |
|---|---|
| R91-1: no contar el error de `delete` | `laUnicaCopiaDeLaMaestraDeAntes…` |
| R91-2: pedir la lista de antes una vez; no mirar la bóveda antes de borrar; apuntar la automática; apuntar la de importar | `laDeLaMaestraDeAntesEsperaALaLista`, en los cuatro |
| R91-3: valor por defecto en `rotate` | `siLosAjustesNoSeLeen…` |
| R91-3: seguir borrando | `siLosAjustesNoSeLeen…`, `siSeQuitaLaCarpeta…` |
| R91-3: valor por defecto si se quitó al escribir | `siSeQuitaLaCarpeta…` |
| R91-3: leer ajustes tras el último borrado | `siYaSeBorraronLasViejasNoDiceQueNoSePudo`, `siLosAjustesNoSeLeen…` |
| R91-4: excluir solo la nueva; todas menos las de importar; todas menos la nueva | `unaCopiaApuntadaConNombreTemporalNoSeBorra`, en los tres |
| R91-5: `delete` pide la lista entera. R91-6: saltarse la fila en `list` | `laListaDeLaCarpetaMira…`, en los dos |
| R91-7: no avisar del temporal | `unTemporalQueNoSeBorraSeAvisa` |
| Olvidar la de antes de importar | `loQueSeDiceBorradoSeCompruebaTambien…`, `siLosAjustesNoSeLeen…` |

**Verde:** 2415 tests, 0 omitidos, 1 fallo que no es de esta tarea. Entran `vault`, `imports` y `tools` enteros, `AutopruebaTest`, `InternoTest`, `PlatformSourcesTest`, `BorradosTest`, `AppContainerVaultsTest` y `AppNameTest`. `PublishedFilesNameNoModelTest`, aparte, con el informe puesto: 0 fallos. `check-cabeceras`: 748 archivos, bien.

**El fallo:** `AutopruebaTest.siFallaNoSeCreaNiCambiaNingunArchivo`. Cae igual en `503b5651` y en `67b34d1d`, sin nada de la 3.3 bis. En el proceso hijo, sin núcleo, la importación lanza `CryptoFailure` desde `VaultStore.replace` (`vault/VaultStore.kt:2530`, `:2130`), y el test solo recoge `NucleoException` (`nucleo/AutopruebaTest.kt:217-222`, `:228`). No se ha tocado: hay que decidir si cambia el test o el código.

**Sin ejecutar:** la batería entera, `lint`, `jvm-check`, Maestro y Android. R91-5 y R91-6 solo se comprueban en la fuente.
