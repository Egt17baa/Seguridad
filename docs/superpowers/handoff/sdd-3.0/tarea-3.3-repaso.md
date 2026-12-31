# Tarea 3.3: repaso de los arreglos

## Veredicto: SE UNE

- Los hallazgos de la primera revisión quedan cerrados en el código, y donde R89 corregía mis arreglos se ha seguido R89.
- No he encontrado ningún defecto nuevo de severidad Media o mayor. Quedan tres detalles menores que no bloquean.
- Solo he leído (`1ccca80c` → `bd65f420`); no he ejecutado nada. Los 909 tests en verde y los dieciséis mutantes son lo que dice el informe del autor.
- Antes de unir falta la condición 3 de R89: `./gradlew :app:testDebugUnitTest --no-daemon --max-workers=1` y `./gradlew -p jvm-check test --no-daemon --max-workers=1`, con 0 fallos.

Rutas desde `/home/user/clavero-parte-3/app/src/main/java/app/seguridad/`.

## Hallazgo por hallazgo

| Punto | Estado | Evidencia |
|---|---|---|
| M-1, duda (a), R89-1 | Cerrado | `AppContainer.kt:1145`, `:1162`, `:1184`. Los cuatro `catch` usan `esDeLaCarpeta`, con la cancelación por delante: `vault/AutoBackup.kt:847`, `:859`, `:873`, `:1082` |
| M-2 | Cerrado | Los tests nuevos cambian la generación o la maestra tras `copyTo`, dejan los ajustes ilegibles con la petición guardada y afirman que el fallo se alcanzó |
| B-1, condición 1 | Cerrado | `trasEscribirla` ya no toca la carpeta: usa `oldPasswordLeft` (`vault/AutoBackup.kt:949`, `:1123`) |
| B-1, condición 2, R89-6 | Cerrado | `c.written = null` es lo primero tras `removed` (`:1111`). Un fallo posterior va a `:1025` o `:1029`, sin hora ni lista |
| B-2, R89-6 | Cerrado | Una sola lectura después de la copia (`:984`), que es el respaldo en `:1007`. `antes` queda solo para `replaceTold` (`:1046`) |
| B-3, R89-3 | Cerrado | `AppContainer.kt:790-795` |
| Vector teórico, R89-4 | Cerrado | `addsCopies` en `:954` y `:1129`; la suma, en `settings/Settings.kt:422` |
| Detalles 1 a 4 | Cerrados | `InternoTest`, tres KDoc, `importarComoNuevaConUnFalloInternoEnLaDudaLoDice` y la frase del informe |
| Detalle 5 | A la 3.3 bis | R89-5 |

## Lo que pedía mirar el director

**`recording` y `addsCopies`: bien.**
- La generación se compara dentro del mutex de los ajustes (`AppContainer.kt:1140`). Si no coincide, `copies` pasa a nulo antes de sumar (`settings/Settings.kt:407`).
- `oldAfterListed` puede guardar el mismo resultado dos veces sin duplicar nada. `recorded.copies` lleva el id, así que la comprobación de `:1059` sigue funcionando.
- `importCopies` va a nulo y no pisa las copias de antes de importar.
- Los demás usos de `result.copies` solo miran si es nulo (`:598`, `:982`).
- Si una importación falla y se deshace, la copia se suma a la lista restaurada.
- En el hueco de la importación, la marca y la revisión leídas son las viejas. Solo provocan una copia de más.

**`replaceTargets` nulo: bien.** Con una petición guardada sin destinos, nulo sigue siendo «todas las apuntadas». La app siempre pasa una lista en una petición nueva (`AppContainer.kt:1064`), así que no se estrecha ninguna.

**`loQueSeSabe`: bien.** `VAULT_NO_MEMORY` solo sale de abrir o de leer el archivo de antes. Por lectura, no puede coincidir con la duda de escritura, así que su «sigue guardada» es cierto. Con `escrita == NO`, la contraseña incorrecta se sigue diciendo como tal.

## Defectos comprobados (menores)

1. **Comentario falso en un test.** `/home/user/clavero-parte-3/app/src/test/java/app/seguridad/vault/AutoBackupTest.kt:1001` dice que la lista crece desde lo leído antes de la copia. R89-4 lo prohíbe. Mitigación: corregir la frase.
2. **Línea sin test que la sujete.** No he visto ninguno que caiga al quitar `checked = written.id` de `trasEscribirla` (`vault/AutoBackup.kt:951`).
   - Esa línea cubre un cambio de maestra entre el fallo y el apunte. Sin ella, la copia no pasaría a la petición de A6 ni al diálogo.
   - En `siCambiaLaBovedaOLaMaestra…` la maestra cambia antes, y en `sinMemoriaAlSumarla…` no hay fallo tras `copyTo`.
   - Mitigación: un caso con fallo tras `copyTo` y `changeMaster` dentro de `onResult`. Con la línea quitada debe salir rojo.

## Vectores teóricos (Baja)

3. **`target(uri)` sin proteger en `oldAfterListed`** (`vault/AutoBackup.kt:1075`). Es anterior a esta tarea.
   - Condición: la maestra cambia durante la rotación y falla la lectura de los ajustes justo después de apuntar.
   - La copia ya está apuntada, pero no se avisa al diálogo. Con una excepción se pararía además el colector de `:512`, y no habría más copias automáticas por cambios ni al abrir la bóveda hasta reiniciar. Con falta de memoria se cerraría la app.
   - En producción esa lectura es de memoria, así que en la práctica solo cabe la falta de memoria.
   - Mitigación: `targetOr(uri, null)`. Con nulo se salta la petición y se avisa igual.

Los tres caben en unas líneas. Aconsejo hacerlos antes de unir. Si el 3 queda exactamente así, no necesita otro repaso mío. Si no, van en la 3.3 bis, que toca las mismas funciones.

## Opinión 1: la copia que no se suma a la petición guardada (`AutoBackup.kt:1123`)

**Es aceptable; no hay que cerrarlo.**

- **Casi no puede ocurrir.** `runChanged` y `runDue` leen la petición justo antes del intento (`:545-549`, `:582-596`), y las nuevas se guardan con el mismo cerrojo. Para que haya una guardada con `replace == null`, la única vía que he encontrado es una importación que olvida los ajustes, falla y los restaura (`settings/SettingsStore.kt:141-159`) mientras el intento espera.
- **Además tienen que darse otras tres cosas:** cambiar la maestra durante la escritura, que la carpeta no deje borrar y que los ajustes no se puedan leer.
- **Mientras viva el proceso,** la recoge A6 por `oldLeft` (`withOld`, `:1168`).
- **Si el proceso muere,** A6 terminaría sin borrarla ni contarla, porque está en la lista. Pero no diría nada falso: la petición es anterior al cambio de maestra, su marca no coincide y sale `a6StaleText` («puede que alguna se abra con una contraseña anterior. Míralo a mano», `vault/A6Text.kt:60`, `:145`). La copia sigue apuntada y la rotación la acaba borrando.
- **Cerrarlo** pediría otro campo en `AutoBackupResult` y otra regla en `replaceAfter`. No compensa. Basta con añadir el caso al límite L-3.3.

## Opinión 2: falta de memoria al construir el resultado en `trasEscribirla`

**Sí cierra la app. No se cierra barato, y lo aceptaría como límite con nombre.**

- **Por qué la cierra:** la llamada está dentro del `catch` (`:1024`, `:1028`), así que el error sale de `attempt`. Llega al colector (`:512`) y a `backgroundFailure`, que pasa los `Error` al manejador del hilo (`AppContainer.kt:104-106`). Por A6 sale por `await` (`:692`), y `vault/MasterChanged.kt:101` solo recoge `Exception`: acaba igual.
- **No es una regresión:** antes de la 3.3, ese mismo `catch` ya construía ahí un `AutoBackupResult`.
- **Es muy improbable:** son objetos pequeños, y lo que suele agotar la memoria son los búferes de la copia, que ya se han soltado.
- **Protegerlo solo ahí no sirve:** después se siguen creando objetos en `:1040`, `:1048` y al guardar los ajustes. El resultado tampoco se puede preparar antes, porque el id no se conoce hasta que `copyTo` termina.
- **La red barata sería peor:** devolver nulo desde `attempt` no pide memoria, pero para quien llama significa «no se hizo nada». En A6, `failedFor` (`:724`, `:753`) guardaría «No se pudo hacer la copia» con la copia hecha, justo lo que T3 prohíbe.
- **Consecuencia real:** la app se cierra y queda una copia cifrada y entera sin apuntar. A6 la cuenta por su nombre. La hora no se guardó, así que se hará otra copia cuando toque. No se pierde nada de la bóveda.
- **Propuesta para L-3.3:** añadir «o si no queda memoria ni para construir el resultado; en ese caso, además, la app se cierra».

## Lo que no he comprobado

- Los tests y los mutantes: no los he ejecutado.
- ART y una carpeta de Android de verdad.
- Si la espera real de hasta 20 s de `sinMemoriaAlApuntarEsComoElDiscoLleno` es estable en una máquina cargada. Conviene mirarlo en la CI.

## Revisión experto-seguridad-cripto

- No cambian primitivas, formatos, claves ni borrados de memoria. `addsCopies` no se guarda en el disco.
- Ninguna lista leída antes de la copia llega a los ajustes, y no se da por hecha la petición de A6 de una bóveda reemplazada (`:984`, `:1007`).
- Los textos siguen siendo fijos, sin datos de la excepción ni de la bóveda.

## Revisión Ingeniero Móvil Senior

- La falta de memoria al guardar los ajustes tras una copia ya no cierra la app.
- La cancelación sale como cancelación en los siete sitios cambiados. Quedan los dos casos de arriba: el detalle 3 y la opinión 2.

## Revisión Doctor Rust PhD

No aplica: no se toca Rust ni el puente.

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo. Siguen pendientes los que ya anota R89: L-3.3, con los dos añadidos si el director los acepta, y «Lo que has cambiado sí está guardado» al importar como bóveda nueva.
