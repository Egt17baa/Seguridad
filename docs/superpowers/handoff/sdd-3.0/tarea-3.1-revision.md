# Revisión independiente de la tarea 3.1 (`26c8f01f` y `0698e2ca`)

## Veredicto: **se une con arreglos**

**Hay un hallazgo que bloquea, H-1 (Media).** Al importar en un hueco vacío queda un camino que pisa una bóveda sana sin apartarla y borra sus adjuntos. La 2.1.2, en el mismo caso, la conservaba en `.bad-…`. Hace falta que coincidan dos cosas poco probables, pero la pérdida es total y el arreglo es pequeño.

Lo demás es Bajo o Info. La tabla de caminos se cumple en el código, y RT-22 no se debilita en ningún camino de pantalla.

`VS` es `app/src/main/java/app/seguridad/vault/VaultStore.kt`, con las líneas de `0698e2ca`. `AT` es `ApartarTest.kt`.

**Cómo lo he comprobado,** en una copia mía, ya quitada, con dos ejecuciones de Gradle:
- **Mutaciones:** 55 cambios a propósito, 52 en `VS` y 3 en `AppContainer.kt`. Cada uno lo pasé por `ApartarTest`. A los que sobrevivían les pasé `VaultStoreTest`, `AttachmentsTest`, `InternoTest` y `AppContainerVaultsTest`.
- **Sondas:** 10, sobre cortes, carreras, cancelación, bloqueo, listado que falla y bóveda no activa.
- **Arreglos:** he probado los de H-1, H-2 y H-3 juntos. Las sondas de los tres quedan bien. Esas cuatro clases, `ApartarTest` y `CopiaAntesDe30Test` suman 263 tests con 0 fallos.

## Hallazgos

### H-1 [Media, bloquea] Importar pisa una bóveda sana que otra operación encontró mientras se leía la copia
- **Dónde:** `VS:2096-2098` (`checkCanReplace`) y `VS:2171` (`replace`: `if (vault == null) leerDelDisco() else null`).
- **Precondición exacta, en orden:**
  1. El almacén no tiene cabecera (`vault == null`), y `checkCanReplace` ve `NoHay` o `Ilegible`, aunque la bóveda existe.
  2. Mientras se lee la copia, el archivo vuelve a leerse bien y **otra** llamada (`create`, `unlock` u otra importación) lo encuentra. Pone `vault`, deja `Locked` y rechaza lo suyo.
  3. `replace` ve `vault != null`. No lee, no mira el estado y guarda encima.
- **Consecuencia comprobada:**
  - La sonda, con `create` y con `unlock` en medio, da la importación por buena. `vault.bin` queda cambiado, no hay ningún `.bad-…` y la carpeta de adjuntos queda con 0 archivos.
  - La misma sonda, con `unlock` en medio, sobre el almacén de la 2.1.2 (`oraculo/vault/VaultStore.kt`) deja la bóveda entera en `vault.bin.bad-5000`, con sus adjuntos. Es una regresión, e incumple el «Se acepta si».
- **Se puede provocar desde la pantalla (leído, sin ejecutar):** `VaultBackup.kt` cierra el diálogo y lanza la importación, pero `CreateVault` no lo sabe. Su `busy` es propio (`VaultScreen.kt:409, 435`), así que «Crear bóveda» y un segundo «Importar» siguen activos.
- **Lo que es hipotético:** el parpadeo del disco. Es la misma premisa por la que el plan manda leer otra vez.
- **Arreglo mínimo, probado:** `checkCanReplace` devuelve si al empezar no había bóveda conocida (`val vacia = vault == null`), y ese valor llega a `replace`:
  ```kotlin
  if (vacia && vault != null && _state.value !is VaultState.Unlocked) throw CryptoFailure(REPLACE_NEEDS_OPEN)
  ```
  - No toca «abierta al empezar y bloqueada mientras se lee»: `VaultStoreTest` y `bloquearMientrasSeLeeLaCopiaLaGuarda` siguen en verde.
  - Falta su test, con las dos formas de importar.
- **Para el director:** precisa la regla «con cabecera no lee ni mira el estado». Vale si la había **al empezar**.

### H-2 [Baja] `devolverAdjuntos` se traga la cancelación, y la carpeta puede no volver nunca
- **Dónde:** `VS:623-633`, el `catch (e: Throwable)`. `load` se lanza desde `LaunchedEffect(store)` en `VaultScreen.kt` y se puede cancelar.
- **Precondición:** hay una carpeta apartada sola, y `load` se cancela entre leer el archivo y devolverla, por ejemplo al cambiar de pestaña.
- **Consecuencia comprobada:**
  - El `withContext` no llega a ejecutarse, y aun así queda `Locked` con cabecera.
  - En ese proceso ya no se vuelve a leer, así que los adjuntos salen como dañados.
  - Si la persona añade otro adjunto, aparece `att/` y la carpeta no vuelve tampoco al reiniciar. No se borra nada.
- **Arreglo mínimo, probado:** `withContext(NonCancellable + io)` en esa función.

### H-3 [Info] `NoHay` se decide con `File.exists()`, que también da falso cuando no se puede saber
- **Dónde:** `VS:497`. Lo mismo hacen `anyVaultFile` (`AppContainer.kt:684`) e `isEmptySlot`; esto último ya venía de antes.
- **Comprobado:** con un enlace que apunta a sí mismo, `exists()` y `Files.notExists()` dan falso los dos, y el almacén dice `NoVault`.
- **Hipotético:** que un fallo del disco dé lo mismo en un móvil. Escribir encima exigiría además que ese fallo cesara justo antes de guardar.
- **Arreglo de una línea, probado:** si `exists()` da falso, solo es `NoHay` cuando `Files.notExists(file.toPath())` es verdadero. Si no, `NoSeSabe(IOException())`. Conserva la llamada a `exists()`, que usa `ApartarTest`.

### H-4 [Baja] Cuatro protecciones sin test
Al quitarlas no falla nada en las cinco clases:

| Protección | Qué pasa sin ella |
|---|---|
| Volver a mirar `vault == null` con el `mutex` tomado (`VS:2098`) | Si se crea la bóveda mientras se espera, queda `Locked` **con la clave viva en memoria** (visto en la sonda). El código actual está bien |
| `active()` antes de leer al abrir (`VS:928`) | Un almacén que ya no es el activo aparta archivos (visto en la sonda) |
| El primer `active()` de `checkMasterToDelete` (`VS:1210`) | Lee el disco de una bóveda que no se muestra |
| `?: true` si el listado falla (`VS:627`) | Es el caso que el autor declara sin test |

- **El último sí se puede probar:** un `File` cuyo `getAbsoluteFile().getParentFile()` devuelve otro con `list()` nulo. Mi sonda lo hizo y nada se movió.
- **Las dos primeras merecen test ya;** las otras dos, si salen baratas.
- **También sin test, y menor:** abrir desde `NoVault` con `NoSeSabe` tiene que dejar `Locked` (`VS:1001`).

### H-5 [Info] «Se intenta otra vez en la siguiente lectura» promete de más
- **Dónde:** el KDoc de `devolverAdjuntos` y el plan.
- La siguiente lectura es, en la práctica, el siguiente arranque.
- Una `att/` **vacía** basta para impedirlo siempre (comprobado). El recolector borra los archivos, no la carpeta, así que queda vacía al quitar el último adjunto.
- **Arreglo opcional:** aceptar también una `att/` vacía. Si no, apuntarlo como límite con nombre.

### H-6 [Info] Importar desde `Locked` sin cabecera
- Con `Ilegible` o `NoHay` entra y aparta, como manda la tabla (comprobado). No hay test que parta de ese estado.
- `VaultBackup.kt:195` solo pregunta a la guardia de RT-22 con `NoVault`. No he encontrado forma de llegar desde la pantalla, porque «Bóveda bloqueada» no ofrece importar.
- Basta con apuntarlo o con añadir el test.

## La tabla de caminos

En todas, el código coincide con el plan. «Cae» es el test que falla al quitar ese comportamiento.

| Camino | `NoHay` | `Hay` | `Ilegible` | `NoSeSabe` |
|---|---|---|---|---|
| `load` (`VS:551`) | Cae casi todo `AT` | `laCarpetaApartadaVuelve…`; no muté esta celda | `nuncaSustituye…`, `siFallaElArchivo…` | `sinMemoriaAlArrancar…`, `unIOExceptionAlArrancar…` |
| `createLocked` (`VS:810`) | Leído, y visto en las sondas | `crearVuelveALeer…` | `crearNoEscribeEncima…`, `losAjustesNoSeTocan…` | `crearSinPoderLeer…` |
| `checkCanReplace` (`VS:2096`) | `salirDeLaApp…` | Bien, pero lo tapa `replace` | Bien, ídem | Bien, ídem |
| `replace` (`VS:2171`, `2223`) | Bien | `importarVuelveALeerTambien…`. **Falla si otra llamada la encontró antes (H-1)** | `importarNoEscribeEncima…`, `losAjustesNoSeTocan…` | `importarSinPoderLeer…` |
| `creationFailed` (`VS:847`) | `VaultStoreTest:472` | `InternoTest.sinMemoriaConElArchivoYaGuardado…` | `crearFallidoConElArchivoAMedias…` | `crearFallidoSinPoderReleer…` |
| `unlockLocked` (`VS:928`, `998`) | `abrirSinCabeceraYSinBoveda…` | `laCarpetaApartadaVuelve…` | `abrirSinCabeceraYSinBoveda…` | `abrirSinCabeceraVuelveALeer`, `abrirConIOException…` |
| `checkMasterToDelete` (`VS:1208`) | `borrarSinCabecera…`; no muté esta celda | El mismo | El mismo | El mismo |
| `unlockWithKeyLocked` | No lee (leído) | `conLaClaveSinCabecera…` | No lee | No lee |

La lectura de `checkCanReplace` solo la protege una aserción de `salirDeLaApp…`: las celdas de rechazo pasarían igual sin ella, porque `replace` rechaza después. No hay pérdida.

## Mirado y bien

- **Cortes:** probé el corte antes de mover nada, tras la carpeta y tras el archivo, y también sin corte. Al reiniciar y crear otra bóveda, el archivo y los adjuntos quedan siempre en su par `.bad-5000`, byte a byte.
- **`keepAside`:** orden, vuelta atrás, sello común y destinos ocupados; cada mutación la caza un test. Las tres llamadas parten de un `Ilegible` recién leído con el `mutex` tomado.
- **`devolverAdjuntos` (R70):**
  - Cazan su mutación las carpetas de otra bóveda, la hora hacia atrás y las varias apartadas.
  - Quitar la condición «no hay `att/`» no lo caza nadie, pero `renameTo` no sustituye una carpeta con contenido.
- **Recolector:** solo corre tras abrir o guardar, y siempre después de `encontrada`. El único mal momento es H-1.
- **Concurrencia:**
  - No hay interbloqueo: `checkCanReplace` suelta el `mutex` antes de leer la copia.
  - `since` va antes de la lectura en las dos formas de importar.
  - Salir de la app durante la relectura al abrir deja la bóveda cerrada y sin clave (sonda).
- **`mayFillEmptySlot`:** las tres mutaciones caen. Con otra bóveda que tiene archivo, sigue siendo falso.
- **Errores:**
  - Un fallo de lectura nunca dice «Contraseña incorrecta»; la mutación cae.
  - `leerDelDisco` separa bien cancelación, memoria y formato.
- **Texto de R47:** es cierto en los dos sitios donde sale, porque se aparta antes de los ajustes y de escribir. Si además la carpeta no pudo volver, sigue siéndolo, porque solo habla del archivo.
- **Tests que cambian:** solo los de la lista cerrada, con lo que dice el plan. En `VaultStoreTest` cambia también el nombre del test, de forma correcta.

## Sin comprobar

- Nada en un emulador ni en un móvil. La carrera de H-1 desde la pantalla está leída en el código.
- El orden en que el sistema de archivos conserva los cambios de nombre tras un apagón. Las sondas simulan el cierre de la app, no un corte de luz.
- No he repetido las baterías enteras, `jvm-check`, `assembleDebug` ni `lintDebug`. Los resultados del informe del autor son suyos.

## Sobre el informe del autor

- Coincide con lo que he visto. Lo leí después de analizar el código, y antes de tener los resultados de las sondas.
- Dos afirmaciones no se sostienen enteras: «ningún camino escribe sobre un archivo que no se ha podido apartar» (H-1) y «si `load` se cancela, el estado sigue en `Loading`» (H-2).

## Revisión experto-seguridad-cripto

- **Integridad de los datos:** H-1 es el único camino encontrado que pisa una bóveda sana sin conservarla (`VS:2098`, `VS:2171`).
- **Claves:** se borran al fallar apartar (`VS:847` y el `catch` de `replace`). La protección de `VS:2098` evita una clave viva con `Locked`, y debe tener test (H-4).
- **Huella:** sin cabecera no se ofrece, y una clave que llegue se borra sin leer el disco.
- Sin cambios de criptografía ni de formatos. No veo nada explotable por otra app.

## Revisión Ingeniero Móvil Senior

- **Hilos:** el disco va siempre en `io`. Con la bóveda abierta, importar no añade lecturas ni esperas.
- **Cancelación:** correcta en `leerDelDisco`; mal en `devolverAdjuntos` (H-2).
- **Estado de pantalla:** `CreateVault` no sabe que hay una importación en marcha. Desactivar sus botones sería una mejora aparte; no sustituye al arreglo de H-1.

## Revisión Doctor Rust PhD

No aplica: los dos *commits* no tocan `nucleo/` ni el puente.

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo por mi parte. `KEEP_ASIDE_FAILED` (`VS:2460`) es cierto donde sale. El arreglo de H-1 reutiliza `REPLACE_NEEDS_OPEN`, también cierto ahí.

**Limpieza:** mi copia está quitada y el árbol del autor, sin cambios, en `0698e2ca`. Quedan en el scratchpad los registros `/tmp/claude-0/s/660241588741/scratchpad/rev31-g1.log`, `/tmp/claude-0/s/660241588741/scratchpad/rev31-g2.log` y `/tmp/claude-0/s/660241588741/scratchpad/rev31-mut.txt`.
