# Tarea 3.3 bis: una copia está borrada cuando ya no se ve (R84, R85, R89). Informe

Rama `local/parte-3-k33bis`, sobre `67b34d1d`. Dos *commits*, sin subir. Rutas desde `app/src/main/java/app/seguridad/`.

**Resultado:** hecha en la JVM. Ningún camino de `AutoBackup` borra, olvida una copia ni dice «se borraron» sin una lista de fiar. Si ha borrado algo, manda la lista de después. **Falta verlo en Android de verdad** (`listaAMedias`, 3.6 bis): `SafBackupTarget` no se ejecuta en la JVM y aquí solo se comprueba su fuente.

## 1. Para decidir

1. **Tres tests de antes chocan con la regla nueva.** He cambiado su preparación, no el valor esperado. Hay que confirmarlo:
   - `AutoBackupTest.conLaCopiaEscritaNuncaDiceQueNoHay`, caso «normal»: esperaba el aviso con 3 copias de 5. Ahora guarda 3 (`:1002`).
   - `InternoTest.copiasAutomaticas`: esperaba el aviso en la primera copia. Ahora hay 5 antes (`:915-924`), y la comprobación de la lista pasa de «el único archivo» a «todos, en su orden».
   - `AutoBackupTest.upToDateCopyIsNotRepeatedAtUnlock`: la copia era 1 ms posterior al cambio, y con `last - last % 1000` ese caso se copia. Ahora es 1 s posterior (`:824`).
2. **La política (`docs/privacidad.html:46`) no se ha tocado.** R84 pide cambiarla «en el mismo sentido», sin dar el texto, y `FinalLegalReviewTest` fija el de hoy.
3. **`.maestro/semiautomaticas/p04-lo-que-no-se-lee.yaml:129`** espera «Archivo borrado…». Fallará con el texto nuevo. Está fuera del encargo.
4. **Copia suelta fuera de la carpeta.** Si el proveedor enseña las copias nuevas y no una anterior, la lista es de fiar y esa se olvida: A6 termina. Si no enseña ninguna, A6 no termina, como dice el plan. Queda en el KDoc de `removed()`.
5. **Fila sin nombre.** `SafBackupTarget` se salta los documentos sin id o sin nombre, como antes. Si un proveedor diera así una copia nuestra, contaría como borrada. Se cerraría tratando esa lista como no entera; el plan no lo dice.

## 2. Qué cambia

- **Lista de fiar** (`vault/AutoBackup.kt:1201`): hasta tres veces, con 2 s entre una y otra, y con el testigo. Solo se repite ante una `IOException` o sin testigo; otra excepción (permiso, memoria) sale a la primera y tampoco borra nada.
- **`rotate`** (`:1369`): el testigo es el id de la copia nueva. Tras borrar, todo sale de la última lista (`:1421`): lo que queda, los destinos, los temporales y las no apuntadas.
- **Sin lista de fiar** (`:1016-1025`): siguen todas las apuntadas, la petición y sus destinos. Si se importó durante la espera, no se apunta nada de la bóveda anterior. Si se borra la bóveda, la espera se corta.
- **Aviso** (`:971`, `:1023`, `:1221`): sin A6 y con menos copias apuntadas que las que se guardan, no se avisa.
- **`removed()`** (`:1177`): la lista de después trae otro de los archivos de antes, si lo había. Vale cualquiera de Clavero, no solo del mismo tipo. La de antes se pide una vez.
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

- `AUTO_BACKUP_REPLACED` y `_SEVERAL`: el final de R85 §5. `IMPORT_REMOVED`: el de R84 §7.
- La política, línea 46: pendiente de texto.
- El aviso inexacto de §4.
