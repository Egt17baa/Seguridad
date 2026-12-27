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


---

# Repaso corto de la 3.1 (`8859584a` y `65c3b213`): **se une**

H-1 a H-6 están cerrados según R72, y no encuentro nada que bloquee. Quedan dos notas Info, N-1 y N-2.

**Cómo lo he comprobado,** en una copia mía, ya quitada, con una ejecución de Gradle:
- **18 cambios a propósito,** cada uno contra `ApartarTest` o `AppContainerVaultsTest`. Caen los 18, cada uno en el test que le toca. Sin cambios: 46 y 37 tests, 0 fallos.
- **Sondas:** seis órdenes de pasos para importar, un archivo en el sitio de la carpeta y un móvil recién instalado.

`VS` es `VaultStore.kt`; `AC`, `AppContainer.kt`.

## 1. H-1: cerrado (`VS:2104`, `VS:2181`)

- **Ya no pisa nada** con `create`, `unlock` (la encuentra o la abre) ni otra importación en medio, con las dos formas de importar. Los tests del autor lo exigen byte a byte.
- **Decidir `vacia` antes del `mutex` es correcto.** Si se decide después, la importación pisa la recién creada, y `importarQueEsperaElMutex…` lo caza.
- **La propuesta mía, más floja,** también cae: falla en «unlock opens it».
- **Otros órdenes que empiezan sin bóveda,** probados con la forma del JSON:

| Mientras se lee la copia | Resultado |
|---|---|
| Se crea una y se bloquea | Se rechaza |
| Aparece una sana que nadie ha leído | Se rechaza |
| Aparece una dañada, con adjuntos | Se aparta el par y se importa |
| Se crea una y se borra | Se importa |

### N-1 [Info, no bloquea, ya venía de antes] Empezar con una bóveda abierta y acabar encima de otra
- **Pasos:** importar con la bóveda A abierta y, mientras se lee la copia, bloquear, borrar A y crear B. La importación sustituye a B sin apartarla (comprobado).
- **No es de esta ronda:** el `replace` de la 2.1.2 tampoco mira nada (leído). El plan lo permite, porque había cabecera al empezar.
- **Exige** borrar y crear a propósito en esos segundos, así que no pido cambiarlo ahora.
- **Si el director quiere cerrarlo,** el sitio natural es la 3.13: guardar `generation` al empezar y rechazar en `replace` si cambió. No lo he probado. También rechazaría la segunda de dos importaciones seguidas sobre la misma bóveda abierta.
- **`importando` (R72, 2) no lo evita entero:** solo desactiva los botones de `CreateVault`.

## 2. H-2, H-3 y H-5: cerrados

- **H-2 (`VS:629`):** con el arranque cancelado, la carpeta vuelve. Al quitar `NonCancellable`, su test falla.
- **H-3, móvil normal:** sin ninguna carpeta creada todavía, da `NoVault`, y `canAddVault`, `mayFillEmptySlot` y `settingsEditableNow` son verdaderos. La primera bóveda se crea.
- **H-3, borrar una vacía de verdad:** sigue saliendo sin maestra (`DELETED`), con la carpeta existente y sin nada de la bóveda dentro. Si la carpeta no existe, `isEmptySlot` también da vacía.
- **`anyVaultFile`, `firstVaultMade` e `isEmptySlot` (`AC:685`, `518`, `915`):** cada uno tiene un test que cae por separado. Eso cubre lo que el autor decía no haber visto en rojo de `firstVaultMade`.
- **H-5 (`VS:632`):** vuelve sobre una `att/` vacía, y no sobre una con algo ni sobre lo que no se puede listar. Si apareciera algo entre mirar y mover, `renameTo` fallaría sin borrar nada.

### N-2 [Info] `keepAside` sigue usando `exists()` a secas (`VS:597`, `VS:601`)
- Es la misma duda de H-3, en el único sitio donde queda. Si no se puede saber si `att` está, se aparta solo `vault.bin`. Si `att` reaparece, el recolector de la bóveda nueva borraría esos adjuntos.
- **Es hipotético:** hacen falta una bóveda dañada y, a la vez, un fallo pasajero justo en `att`. No lo he ejecutado.
- **Arreglo de una línea, sin probar:** `val conCarpeta = !Files.notExists(carpeta.toPath())`. Si no se puede mover, sale `KEEP_ASIDE_FAILED` y no se escribe nada.
- Puede ir en el *commit* de `importando`.

## 3. H-4 y H-6: cerrados

Cada protección tiene un test que falla al quitarla:

| Protección | Test |
|---|---|
| Volver a mirar `vault` con el `mutex` tomado | `importarQueEsperaElMutexNoPisaLaRecienCreada` |
| `active()` al abrir y al borrar | `laQueYaNoEsLaActivaNoSeLeeNiSeAparta`, en cada una de sus dos partes |
| Listado que falla | `sinPoderListarLaCarpetaNoVuelve` |
| Abrir desde `NoVault` sin poder leer | `abrirDesdeNoVaultSinPoderLeerQuedaBloqueada` |
| Importar desde `Locked` sin cabecera (H-6) | `importarDesdeLockedSinCabeceraYSinBovedaEntra` |

## 4. Un archivo en el sitio de la carpeta: es seguro

Lo he ejecutado con la única bóveda del móvil, desde la primera lectura:
- Queda `Locked`. Abrir da `IOException`, que la pantalla enseña como «No se pudo abrir la bóveda».
- Crear e importar se rechazan. El archivo sigue intacto en todos los pasos.
- **Límite con nombre:** «He olvidado la contraseña» la deja en `NoVault`, pero crear vuelve a `Locked`. No se sale de ahí desde la app. No se pierde nada, y no veo ningún camino de la app que ponga un archivo en ese sitio.
- Con varias bóvedas, borrarla pide la maestra y no se puede leer, así que tampoco se borra (leído).

## Sin comprobar

- Nada en emulador ni en móvil: `Files.notExists` está probado en la JVM, no en Android.
- No he repetido las baterías enteras; sus resultados son los del autor.

## Revisiones

- **experto-seguridad-cripto:** en la duda ya no se pisa ni se borra sin maestra (`VS:499`, `VS:2181`, `AC:915`). Al quitar la segunda mirada con el `mutex`, el almacén queda `Locked` justo después de crear la bóveda; ahora hay un test que lo caza.
- **Ingeniero Móvil Senior:** la cancelación en `devolverAdjuntos` está bien resuelta. No hay esperas nuevas ni riesgo de interbloqueo.
- **Doctor Rust PhD:** no aplica; los dos *commits* no tocan `nucleo/`.
- **Textos para el Abogado:** ninguno nuevo. `REPLACE_NEEDS_OPEN` puede salir con la bóveda ya abierta, como acepta R72.

**Limpieza:** mi copia está quitada y tu árbol, sin cambios, en `65c3b213`. Queda el registro `/tmp/claude-0/s/660241588741/scratchpad/rev31-g3.log`.


---

# Repaso de «importando» y del tope de `keepAside`

**Veredicto: se une** (`2fc55861` y `916ecb34`). No hay ningún hallazgo que bloquee. Quedan tres Info.

Lo he probado en una copia mía en `916ecb34`, ya quitada. Las líneas son de ese *commit*. Sin mutar, `ApartarTest` (53), `VaultStoreTest` (79), `AttachmentsTest` (22), `InternoTest` (31) y `AppContainerVaultsTest` (37) dan 0 fallos.

## 1. `importando`
- **Vuelve a falso: comprobado.**
  - Hice 60 rondas de 4 importaciones a la vez en hilos reales (texto y flujo), con cancelaciones al azar. En las 60 acabó en falso, y 63 importaciones terminaron bien.
  - La cuenta (`VaultStore.kt:328-335`) hace que siga en verdadero hasta que acaba la última.
- **Ningún camino se lo salta: por lectura.** Las dos formas de `importReplace` (l. 2114 y 2162) pasan por `mientrasImporta`, y son las que usan `VaultBackup.kt:198` y `AppContainer.kt:658`. «Importar de otra app» no pasa, pero pide la bóveda abierta.
- **Botones apagados para siempre:** solo en el caso de I-1.

## 2. `keepAside` y `carpetasSinPareja`
- **Un `att` que no se sabe si está:** se aparta con el archivo. Si después el archivo no se puede mover, vuelven los dos.
- **Un sello anterior dudoso:** no se pisa. Con `att.bad-5000` dudoso, el par pasa entero a `-2` y el enlace sigue igual.
- **Al rendirse no mueve ni escribe nada:** con los 100 nombres ocupados, el archivo sigue intacto y `create` lo rechaza con «No se ha podido apartar…».
- **Móvil normal:** como en la 3.1. El *diff* de `ApartarTest` solo quita una línea, la de limpieza, y las cinco clases pasan.
- **Otros `exists()` a secas en `VaultStore.kt`:**
  - **l. 519:** lo sigue `noEsta`.
  - **l. 631:** es inofensivo. Con un `att` dudoso que no se puede mover, pide además devolver algo que no existe; falla y no cambia nada (comprobado).
  - **l. 2357 y 2376:** son de los adjuntos, anteriores a la tarea, y no dependen de esto.
- **Bucles:** no queda ninguno sin tope en `VaultStore.kt`.

## 3. Mutaciones
Cayeron 13 de 14: 9 de 10 en `VaultStore.kt` y 4 de 4 en `VaultScreen.kt`.

| Protección quitada | Test que cae |
|---|---|
| Bajar la cuenta al fallar | los tres de `importando…` |
| La cuenta de varias | `importandoSigueHastaQueAcabaLaUltima` |
| `mientrasImporta` en la forma de texto | `importandoSeQuitaConExito…` |
| `mientrasImporta` en la forma de flujo | `importandoSeQuitaConExito…` e `importandoSigueHasta…` |
| `noEsta` en `conCarpeta` | `losAdjuntosQueNoSeSabeSiEstan…` |
| `noEsta` del archivo en la búsqueda del sello | `nuncaSustituyeUnApartado…` y `sinNingunNombreLibre…` |
| `noEsta` en `carpetasSinPareja` | `nuncaSustituyeUnApartado…` |
| Lanzar al rendirse | `sinNingunNombreLibre…` |
| `noEsta` en `leerDelDisco` | `siNoSeSabeSiEstaNoEsQueNoHaya` |
| Los dos botones, el círculo y `busy \|\| importando` | `crearEImportarEsperanEnLaPantalla` |
| **`noEsta` de la carpeta en la búsqueda del sello (l. 624)** | **ninguno (I-2)** |

El tope en sí no lo he quitado, para no dejar un bucle infinito. Que ese test lo cubre lo digo por lectura: tiene un límite de 20 s.

## Hallazgos (Info)

**I-1. Un documento que nunca responde deja los botones apagados hasta reiniciar la app.**
- **Dónde:** `VaultScreen.kt:360-361`, `412` y `438`; `VaultBackup.kt:191-198`.
- **Precondición:** el proveedor del archivo elegido se queda colgado durante la lectura y no devuelve ni datos ni error.
- **Comprobado en el almacén:** aunque se cancele, `importando` sigue en verdadero hasta que la lectura se suelta. La importación va en `NonCancellable`.
- **Consecuencia:** no se pueden pulsar «Crear bóveda» ni «Importar una copia exportada» en esa bóveda hasta cerrar el proceso. Antes bastaba con salir de la pantalla y volver. No se pierde nada, y el almacén sigue dejando crear.
- **Arreglo:** ninguno obligatorio. Es lo que pide R72, y basta con dejarlo escrito como límite con nombre. Cerrar el `InputStream` pasado un tiempo sería otra tarea.

**I-2. Falta un test para la carpeta apartada dudosa (`VaultStore.kt:624`).**
- **Comprobado:** el código es correcto. Con `!exists()` en su lugar no se pierde nada; solo deja de apartar y el par se queda en su sitio.
- **Arreglo mínimo:** `vault.bin` dañado, `att/uno` y `att.bad-5000` como enlace a sí mismo. Se espera `att.bad-5000-2/uno`, `vault.bin.bad-5000-2` y el enlace intacto.

**I-3. «Importar copia» de Ajustes no mira `importando`.** Lo he visto por lectura (`SettingsScreen.kt`, `canImport`). R72 solo pide `CreateVault`, y sobre un hueco vacío la segunda importación la rechaza el almacén (`vacia`). No hace falta cambiarlo.

## No comprobado
- Nada en un emulador ni en un móvil: la pantalla solo la cubre un test que lee el código fuente.
- «No se sabe» lo he simulado con enlaces a sí mismos, no con errores reales de disco (EIO, EACCES).
- No he revisado `Bloque.kt`, `BloqueTest` ni `JsonBovedaDiferencialTest`. Aparecen en el rango entre `65c3b213` y `916ecb34`, pero no son del encargo.

## Revisión experto-seguridad-cripto
Sin hallazgos de seguridad. La duda cuenta como «puede haber algo» (`VaultStore.kt:519`, `597`, `605`, `620-625`) y rendirse no cambia el disco. No cambian la criptografía, los formatos ni los textos. RT-22 no se toca: `importando` solo apaga botones, y la barrera sigue en el almacén.

## Revisión Ingeniero Móvil Senior
Correcto. El estado vive en el almacén y sobrevive al giro y al cambio de pestaña. La cuenta y el valor cambian bajo el mismo cerrojo, sin suspender dentro (`VaultStore.kt:329` y `333`), y la pantalla lo recoge con `collectAsStateWithLifecycle` (`VaultScreen.kt:360`). Queda I-1 como límite.

## Revisión Doctor Rust PhD
No aplica: lo revisado no toca `nucleo/`.
