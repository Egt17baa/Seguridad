# Tarea 3.1: apartar una bóveda ilegible sin escribir encima. Informe

Rama local `local/parte-3-k`, desde `edcfe8f8`. Nada subido. Especificación: la tarea 3.1 del plan de la parte 3, con R47, R49, R59 y R62.

`VS` es `app/src/main/java/app/seguridad/vault/VaultStore.kt`; `AT`, `app/src/test/java/app/seguridad/vault/ApartarTest.kt`.

## 0 ter. «Importando», y N-2 del repaso (R72, 2)

*Commit* aparte, con la 3.1 ya unida.

- **`VaultStore.importando`** (`VS:325`): verdadero desde que empieza `importReplace`, en sus dos formas, hasta que acaba la última en marcha. Lo pone y lo quita `mientrasImporta` (`VS:328`), con una cuenta y un `finally`. «Importar como bóveda nueva» pasa por ahí también. «Importar de otra app» (`applyImport`) no: solo funciona con la bóveda abierta, y entonces «Crea tu bóveda» no se ve.
- **«Crea tu bóveda»** (`VaultScreen.kt:360`): los dos botones se desactivan y sale el círculo que ya había. Sin textos nuevos.
- **N-2:** `keepAside` ya no usa `exists()` a secas (`noEsta`, `VS:597`). Si no se sabe si la carpeta de adjuntos está, va con el archivo o no se mueve nada. He cambiado también un tercer sitio con la misma duda, `carpetasSinPareja` (`VS:605`): sin él, podía reutilizarse el sello de un `vault.bin.bad-…` que no se sabe si está, y pisarlo.

| Test nuevo (`ApartarTest`, ahora 52) | Visto en rojo |
|---|---|
| `losAdjuntosQueNoSeSabeSiEstanSeApartanConElArchivo` | Sí, antes del arreglo: solo se apartaba `vault.bin` |
| `nuncaSustituyeUnApartadoQueNoSeSabeSiEsta` | Sí, antes del arreglo: el apartado anterior desaparecía. Y otra vez con solo el tercer sitio como estaba |
| `importandoSigueHastaQueAcabaLaUltima` | Con la cuenta quitada a propósito |
| `importandoSeQuitaConExitoConErrorYConCancelacion` y `importandoSeQuitaSiSeRechaza` | Con el `finally` quitado a propósito |
| `crearEImportarEsperanEnLaPantalla` | No. Lee el código de la pantalla: aquí no hay tests de Compose |

**Ejecutado:** los tests de `app.seguridad.vault.*`, `AppContainer*`, `InternoTest`, `BorradosTest` y los que leen el código: **1240 tests, 0 fallos**. `scripts/check-cabeceras.sh`, verde.

Las baterías enteras van con la 3.7. No se ha visto en una pantalla real.

**Después, en otro *commit*: `keepAside` podía no acabar nunca.** Lo encontró la sesión coordinadora. Al dejar de contar «no se sabe» como libre, si no se podía saber de ningún nombre el bucle no terminaba, con el `mutex` tomado. Ahora prueba 100 nombres como mucho (`APARTADOS_MAX`) y después da `KEEP_ASIDE_FAILED`, sin mover ni escribir nada.

- **Test:** `sinNingunNombreLibreSeRindeYNoMueveNada`, con un nombre de archivo tan largo que ningún apartado cabe en el disco. Rojo antes, por tiempo (`TestTimedOutException`, 20 s). `ApartarTest` tiene ahora 53.
- **Otros sitios que usan `noEsta`:** los demás miran una sola vez cada archivo; ninguno repite ni espera.
- **Ejecutado:** `ApartarTest`, `VaultFileWritesSourceTest`, `VaultStoreTest`, `InternoTest` y `BorradosTest`, en verde.

## 0 bis. La ronda de la revisión independiente (R72)

*Commit* aparte, tras unir `b9a6ea32`. Los hallazgos son los de `tarea-3.1-revision.md`, con lo que cambió el director en R72. H-1, H-2 y H-3 eran ciertos: los tres se han visto fallar.

| Hallazgo | Qué se ha hecho | Test | Rojo antes |
|---|---|---|---|
| H-1 | `checkCanReplace` decide `vacia` antes de esperar el `mutex` (`VS:2104`). `replace` rechaza si `vacia` y ahora hay bóveda, también abierta, antes de leer el disco (`VS:2181`) | `importarEnUnHuecoVacioNoPisaLaQueAparezca…`: las dos formas por cinco casos (`create` y `unlock` que la encuentran, `unlock` que la abre, `create` que la hace y otra importación) | Sí: `vault.bin` era otro |
| H-1, y la primera fila de H-4 | Lo mismo, con la bóveda creada mientras se espera el `mutex` | `importarQueEsperaElMutexNoPisaLaRecienCreada` | Sí: la había reemplazado |
| H-2 | `NonCancellable + io` en `devolverAdjuntos` (`VS:629`) | `laCarpetaVuelveAunqueSeCanceleElArranque` | Sí: seguía apartada |
| H-3, almacén | `NoHay` solo si `Files.notExists` (`VS:499`) | `siNoSeSabeSiEstaNoEsQueNoHaya` | Sí: `NoVault` |
| H-3, `anyVaultFile` y `firstVaultMade` | Una sola función con `!Files.notExists` (`AppContainer.kt:685`, `:518`) | `aVaultFileNotKnownNotToBeThereCountsAsThere` | Sí, en la primera comprobación, `canAddVault`; la de `firstVaultMade` va detrás y no se ha visto en rojo por separado |
| H-3, `isEmptySlot` | Sin lista, vacío solo si se sabe que no está (`AppContainer.kt:913`) | `aSlotThatCannotBeListedIsNotEmpty` (`KEPT_DAMAGED`) | Sí: decía «vacío» |
| H-5 | Vuelve también sobre una `att/` vacía (`VS:632`) | `laCarpetaVuelveSobreUnaVacia…` | Sí, con la vacía. Con algo dentro ya pasaba |
| H-4 y H-6 | Solo tests: el código ya lo cumplía | Los de la tabla siguiente | Solo con cambios a propósito |

**Con el código cambiado a propósito,** y restaurado después:

| Cambio | Test que falla |
|---|---|
| Listado que falla: mover igualmente | `sinPoderListarLaCarpetaNoVuelve` |
| Abrir desde `NoVault` sin poder leer: no pasar a `Locked` | `abrirDesdeNoVaultSinPoderLeerQuedaBloqueada` |
| Quitar `active()` al borrar, y aparte al abrir | `laQueYaNoEsLaActivaNoSeLeeNiSeAparta`, en cada una de sus dos partes |
| Rechazar la importación desde `Locked` sin cabecera | `importarDesdeLockedSinCabeceraYSinBovedaEntra` |
| `att` que no se puede listar: tratarla como vacía | `laCarpetaNoVuelveSobreLoQueNoSePuedeListar` |
| La propuesta de la revisión para H-1, que deja pasar la bóveda abierta | `importarEnUnHuecoVacio…`, en «unlock opens it» |

- **Tests de hoy que cambian:** solo la lista de líneas permitidas de `VaultFileWritesSourceTest`, como dice R72: la de `firstVaultMade` desaparece y la de `anyVaultFile` cambia.
- **`ApartarTest`** tiene ahora 46 tests, y `AppContainerVaultsTest`, 37.
- **El plan** dice ya «en el siguiente arranque» y admite la carpeta vacía (R72, 3). No he tocado la 3.13.
- **Un archivo en el sitio de la carpeta de la bóveda:** `KEPT_DAMAGED` sale si la bóveda ya se mostraba vacía. Si se lee por primera vez así, con H-3 queda `Locked`, y borrarla pide la maestra. Tampoco se borra. Lo segundo está leído en el código, sin test.
- **Pendiente, para después de unir:** `importando` en la pantalla (R72, 2). No está hecho.
- **Corregidas** las dos frases falsas que señaló la revisión, en las secciones de revisión del final.

**Ejecutado al cerrar la ronda** (`jvm-check`, el 27-12-2026, sobre `8859584a`; lo demás, el 25-12-2026, con el mismo código):

| Orden | Resultado |
|---|---|
| `ApartarTest` y `AppContainerVaultsTest` antes del arreglo, con los cambios a propósito de H-4 | 83 tests, 10 fallos, los de arriba |
| `ApartarTest` con el arreglo y los cambios a propósito | 46 tests, 4 fallos, los de arriba |
| `:app:testDebugUnitTest` entera | **3431 tests, 0 fallos**, 0 saltados |
| `:app:assembleDebug` y `:app:lintDebug` | Verde; lint, 0 errores y 12 avisos |
| `./gradlew -p jvm-check test` entera | **3290 tests, 0 fallos**, 0 saltados |
| `scripts/check-cabeceras.sh` | Verde |

El emulador queda para la CI de la unión.

## 0. La ronda de R70 (parte A)

*Commit* aparte, tras unir `49655297`. Solo cambian los seis archivos de su lista cerrada, y este informe.

| Punto | Qué se ha hecho | Rojo antes |
|---|---|---|
| A1 | `falloEnHuecoVacio`, sin `vaultFile.mkdirs()` y con su KDoc al día | Los tres de D-0 |
| A2 | `anyVaultFile(salvo)` (`AppContainer.kt:684`) y `mayFillEmptySlot` (`AppContainer.kt:698`), como los escribe R70 | `theOnlyVaultWithADamagedFileInItsPlaceCanBeFilled` |
| A3 | `devolverAdjuntos` (`VS:623`): no vuelve si hay algún `vault.bin.bad-…` | `laCarpetaDeOtraBovedaNoVuelve`: `att.bad-5000` había desaparecido, así que D-2 era real. También `conUnaBovedaApartadaAntesLaCarpetaNoVuelve` |
| A4 | `VaultFileWritesSourceTest` ve `mover(…, file)`, con dos contrapruebas y la línea permitida de `anyVaultFile` | `theRuleSeesEachWayOfBreakingIt` |
| A5 | `sinMemoriaAlBorrarRestosArrancaIgual` | Con el `catch` de `load` quitado a propósito, porque el arreglo ya estaba: `OutOfMemoryError` |

- **Un detalle mío en A3:** si la carpeta no se puede listar, tampoco se mueve nada. Su test llegó en la ronda siguiente (§0 bis).
- **El otro test de A2,** `aDamagedVaultWithAnotherOnThePhoneCannotBeFilled`, ya pasaba: fija que RT-22 no se debilita. Los de RT-22 siguen sin tocar.
- **`ApartarTest`** tenía al cerrar esa ronda 36 tests: 28 del plan y 8 míos.
- **Límites con nombre de R70:** «Bóvedas» y Ajustes siguen diciendo «abre antes una de las que tienes» con la única bóveda dañada y sin apartar; y con un `vault.bin.bad-…` de antes, la carpeta sola no vuelve por sí misma.

**Ejecutado al cerrar la ronda:**

| Orden | Resultado |
|---|---|
| `:app:testDebugUnitTest` entera | **3416 tests, 0 fallos**, 0 saltados |
| `:app:assembleDebug` y `:app:lintDebug` | Verde |
| `./gradlew -p jvm-check test` entera | **3275 tests, 0 fallos**, 0 saltados |
| `scripts/check-cabeceras.sh` | Verde |

El emulador queda para la CI de la unión.

Las §1 a §6 son las de la primera entrega (`26c8f01f`). Sus números de línea y sus resultados son los de entonces. D-0 a D-4 están resueltas aquí.

## 1. Para el director, primero (primera entrega; todo resuelto en R70)

**D-0. Hay tres tests en rojo que no están en la lista del plan. No los he tocado; la tarea no se puede dar por cerrada hasta que lo decidas.** Son de `CopiaAntesDe30Test`: `crearQueFallaNoPoneLaMarca`, `importarSinAdjuntosQueFallaNoPoneLaMarca` e `importarConAdjuntosQueFallaNoPoneLaMarca`. Fallan en `:app` y en `jvm-check`.

- **Por qué:** los tres usan `falloEnHuecoVacio` (`CopiaAntesDe30Test.kt:1092`), que pone un directorio en el sitio de `vault.bin` y espera `NoVault` (línea 1099). Es la misma premisa que la primera fila de la tabla del plan: un `IOException` da ahora `Locked`. El código hace lo que manda la especificación.
- **Propuesta:** quitar la línea `vaultFile.mkdirs()` de esa ayuda. Así el hueco está vacío de verdad y el fallo al guardar sigue dejando el archivo antiguo en su sitio, que es lo que estos tests comprueban. Cambia el montaje, no los valores. Lo he probado de forma temporal, y la clase entera pasa; después he dejado el archivo como estaba.
- La 3.7 borra esa clase, así que la otra salida es que la 3.7 vaya justo detrás.

**D-1. El texto de R47 casi nunca llega a verse, por una regla anterior a esta tarea.** Leído en el código, no probado en pantalla:

- Si al arrancar no se puede apartar el archivo ilegible, el estado es `NoVault` y `vault.bin` sigue en su sitio, como manda el plan.
- «Crea tu bóveda» y «Importar copia» preguntan antes a `mayFillEmptySlot` (`AppContainer.kt:694`), que da falso si **cualquier** bóveda tiene su `vault.bin`, también la que se está mostrando (`anyVaultFile`, `AppContainer.kt:680`).
- La pantalla enseña entonces «Para crear o importar otra bóveda, abre antes una de las que tienes.» y no llega a llamar al almacén. Si es la única bóveda, no hay ninguna que abrir: solo queda reiniciar la app, que lo vuelve a intentar.

No se pierde nada, y en la 2.1.2 pasaba lo mismo. Pero el consejo es falso en ese caso, y el texto nuevo solo sale si el archivo deja de poder leerse, o de poder apartarse, después de esa pregunta. No lo he tocado: es la regla de RT-22 y está fuera de los archivos de la tarea.

**D-2. Un caso en el que la regla de devolver la carpeta la daría a otra bóveda.** Hace falta todo esto, en orden:

1. Una carpeta `att.bad-A` queda apartada sola y no puede volver.
2. La bóveda se abre igual y se le añade un adjunto, que crea otra `att`.
3. Su `vault.bin` se daña, y el par se aparta con otro sello, `B`. `att.bad-A` sigue sola.
4. Se crea otra bóveda y se reinicia la app antes de añadirle adjuntos.

Al arrancar hay exactamente una carpeta sin pareja y ninguna en su sitio, así que vuelve, y el recolector de la bóveda nueva borra esos archivos. Solo servían para recuperar a mano la bóveda dañada. He seguido el plan al pie de la letra. No hay test de este caso.

**D-3. `VaultFileWritesSourceTest` no ve `mover(otro, file)`.** Su expresión busca `renameTo(file` y `copyTo(file`. Hoy ningún `mover` tiene `vault.bin` como destino. No está en la lista de tests que pueden cambiar, y no lo he ampliado.

**D-4. Una decisión mía, pequeña.** En `load`, si falta memoria al borrar los restos de una importación, se sigue adelante (`VS:553`). Antes, ese `OutOfMemoryError` cerraba la app justo antes de leer la bóveda, y la regla de «sin memoria al arrancar» no se habría cumplido.

## 2. Qué cambia

| Qué | Dónde |
|---|---|
| El único lector, `leerDelDisco`, y su resultado, `EnDisco` | `VS:495`, `VS:2485` |
| `load`: solo aparta lo ilegible; lo que no se sabe queda `Locked` sin cabecera | `VS:551` |
| `keepAside`: el par con un sello, primero la carpeta; o los dos o ninguno | `VS:593` |
| `devolverAdjuntos`: la carpeta apartada sola vuelve | `VS:622` |
| `createLocked`: rechaza con `Locked`, vuelve a leer y aparta antes de los ajustes | `VS:808` |
| `creationFailed`: sin poder releer, `Locked`, nunca `NoVault`. Sustituye a `writtenVault` | `VS:845` |
| `unlockLocked` sin cabecera vuelve a leer (`releerParaAbrir`, `sinPoderLeer`) | `VS:924`, `VS:996`, `VS:1011` |
| `checkMasterToDelete` sin cabecera vuelve a leer, y no aparta ni cambia nada | `VS:1206` |
| `importReplace`: `since` va antes de `checkCanReplace`, en las dos formas | `VS:2083`, `VS:2127` |
| `checkCanReplace`, `suspend`: solo sin cabecera toma el `mutex` y lee | `VS:2094` |
| `replace`: solo sin cabecera lee, y aparta antes de los ajustes | `VS:2160`, `VS:2221` |
| El parámetro `mover`, para los tests | `VS:283` |
| El texto de R47, literal, y `createVaultErrorText`, que lo deja llegar a «Crea tu bóveda» | `VS:2458`, `VS:2463`; `ui/screens/VaultScreen.kt` |

«Importar copia» no necesitaba cambios: `copyFailureText` ya deja pasar el texto.

No cambian el núcleo, los formatos, las dependencias, los permisos, `.github/` ni `scripts/`.

## 3. La tabla de caminos, fila a fila

Los tests son de `ApartarTest`, salvo que se diga otro.

| Camino | `NoHay` | `Hay` | `Ilegible` | `NoSeSabe` |
|---|---|---|---|---|
| `load` | `salirDeLaApp…` (parte de `NoVault`) | `laCarpetaApartadaVuelveSiElArchivoSeLeeBien` | `nuncaSustituyeOtroApartado`; sin poder, `crearNoEscribeEncima…` | `sinMemoriaAlArrancarNoAparta`, `unIOExceptionAlArrancarNoAparta` |
| `createLocked` | `crearFallidoSinPoderReleer…` (llega a escribir) | `crearVuelveALeerAunqueDigaNoVault` | `losAjustesNoSeTocan…` | `crearSinPoderLeerQuedaBloqueada` |
| `checkCanReplace` | `salirDeLaApp…` | `importarVuelveALeerAunqueDigaNoVault` | `losAjustesNoSeTocan…` | `importarCopiaConLocked…`, `importarTextoConLocked…` |
| `replace` | `salirDeLaApp…` | `importarVuelveALeerTambienAlReemplazar` | `losAjustesNoSeTocan…`, `importarNoEscribeEncima…` | `importarSinPoderLeerAlReemplazarSeRechaza` |
| `creationFailed` | `InternoTest.sinMemoriaAlGuardarNoQuedaLaClave…` | `InternoTest.sinMemoriaConElArchivoYaGuardado…` | `crearFallidoConElArchivoAMediasNoLoToca` | `crearFallidoSinPoderReleer…`, `InternoTest.creadaYSinMemoria…` |
| `unlockLocked` | `abrirSinCabeceraYSinBovedaDejaCrearla` | `abrirSinCabeceraVuelveALeer` | `abrirSinCabeceraYSinBovedaDejaCrearla` | `abrirSinCabeceraVuelveALeer`, `abrirConIOException…` |
| `checkMasterToDelete` | `borrarSinCabeceraVuelveALeer` | El mismo | El mismo | El mismo, con los dos errores |
| `unlockWithKeyLocked` | No lee | `conLaClaveSinCabeceraNoSeAbreYSeBorra` | No lee | No lee |

**Los sitios donde se llama a `keepAside`** son tres: `apartarSiSePuede` (`VS:538`, desde `load` y `releerParaAbrir`), `createLocked` (`VS:825`) y `replace` (`VS:2221`). En los tres se llega solo con un `Ilegible` leído en esa misma llamada, con el `mutex` tomado. Si falla en `createLocked` o en `replace`, la excepción sale antes de `save`.

## 4. El rojo

Para que `ApartarTest` compilara sobre el código de antes puse primero el parámetro `mover`, el texto y `createVaultErrorText`, sin cambiar lo que hacía `keepAside`. Resultado: **32 tests, 27 en rojo**.

| Por qué fallaban | Tests |
|---|---|
| `vault.bin` era ya el nuevo | `crearNoEscribeEncima…`, `importarNoEscribeEncima…` |
| Crear o importar entraba en lugar de rechazarse | `crearConLocked…`, `importarCopiaConLocked…`, `importarTextoConLocked…`, `crearVuelveALeer…`, `importarVuelveALeer…` (los dos), `crearSinPoderLeer…`, `losAjustesNoSeTocan…`, `apartarVaAntes…`, `siNoSeApartanLosAdjuntos…` |
| El orden, el sello o el destino del par | `siFallaElArchivo…`, `nuncaSustituye…`, `elParLleva…` |
| La carpeta no volvía | `laCarpetaApartadaVuelve…` (los dos), `siLaCarpetaNoPuedeVolver…` |
| `NoVault` en lugar de `Locked` | `unIOExceptionAlArrancar…`, `crearFallidoSinPoderReleer…` |
| No había `IOException` al abrir, porque no se releía | `abrirConIOException…` |
| `OutOfMemoryError` sin capturar en `load`, que cierra la app | `sinMemoriaAlArrancar…`, `abrirSinCabeceraVuelveALeer`, `abrirSinCabeceraYSinBoveda…`, `borrarSinCabecera…`, `conLaClaveSinCabecera…` |
| `checkCanReplace` no leía el disco | `salirDeLaApp…` |

**Los cinco que ya pasaban** no cuentan como rojo:

- `conDosCarpetasSinPareja…`: antes no se devolvía ninguna carpeta.
- `importarConLaAbierta…` y `bloquearMientrasSeLee…`: fijan lo que ya se hacía con la bóveda abierta.
- `crearFallidoConElArchivoAMedias…`: fija que `creationFailed` no toca un archivo ilegible.
- `elTextoLlegaALasPantallas`: el texto entró con el andamiaje.

Para saber que cuatro de ellos protegen algo, y también `salirDeLaApp…`, cambié el código a propósito en cinco sitios, en una sola ejecución. Fallaron esos cinco tests y ninguno más, y después restauré el archivo:

| Cambio | Test que falla |
|---|---|
| Devolver la primera carpeta aunque haya dos | `conDosCarpetasSinPareja…` |
| Tomar `since` después de `checkCanReplace`, en la forma del texto | `salirDeLaApp…` |
| Tomar el `mutex` siempre en `checkCanReplace` | `importarConLaAbierta…` |
| Rechazar en `replace` si la bóveda se bloqueó | `bloquearMientrasSeLee…` |
| Apartar en `creationFailed` | `crearFallidoConElArchivoAMedias…` |

`importarSinPoderLeerAlReemplazarSeRechaza` lo añadí después, con el código ya hecho: no lo he visto en rojo.

## 5. Tests de hoy que cambian

He modificado solo los cuatro de la tabla del plan. Los tres de D-0 también cambian, y están sin tocar.

- `VaultStoreTest`, el de importar sobre una bóveda que no se lee: `Locked`, `REPLACE_NEEDS_OPEN` y el directorio en su sitio. Le cambio también el nombre, porque el de antes decía lo contrario: ahora es «importing over an unreadable vault is refused and leaves the old file in its place».
- `InternoTest.sinMemoriaParaLeerElDiscoNoSeSuponeQueEsLaNueva`, `InternoTest.creadaYSinMemoriaParaLeerlaNoSePierde` y `InternoTest.importarConElArchivoYaEscritoNoSeDeshace`: como dice la tabla. El último exige ahora que el archivo esté ya escrito cuando llega la falla.

`VaultFileWritesSourceTest` no cambia: el literal `    private fun keepAside() {\n` se conserva. De los 33 tests de `ApartarTest`, 25 son los del plan y 8 los he añadido para filas sin test: `laCarpetaApartadaVuelveAlQuererCrearOImportar`, `siLaCarpetaNoPuedeVolverSeAbreIgual`, `crearSinPoderLeerQuedaBloqueada`, `importarVuelveALeerTambienAlReemplazar`, `importarSinPoderLeerAlReemplazarSeRechaza`, `abrirSinCabeceraYSinBovedaDejaCrearla`, `crearFallidoConElArchivoAMediasNoLoToca` y `elTextoLlegaALasPantallas`.

## 6. Qué se ha ejecutado

| Orden | Resultado |
|---|---|
| `ApartarTest` sobre el código de antes | 32 tests, 27 fallos (§4) |
| `ApartarTest`, `InternoTest`, `VaultStoreTest`, `VaultFileWritesSourceTest`, `BorradosTest` y `ErrorCleanupSourceTest`, con el arreglo | Verde |
| `ApartarTest` con los cinco cambios a propósito | 32 tests, 5 fallos, los esperados |
| `:app:testDebugUnitTest` entera, con `app.seguridad.vault.*` dentro | **3410 tests, 3 fallos, los de D-0** |
| `./gradlew -p jvm-check test` entera | **3269 tests, 3 fallos, los mismos** |
| `CopiaAntesDe30Test` con la propuesta de D-0, sin conservarla | Verde |
| `scripts/check-cabeceras.sh` | Verde, con `ApartarTest.kt` incluido |

No he ejecutado `assembleDebug`, `lintDebug`, las demás comprobaciones de `:app`, las órdenes de Rust ni nada en un emulador.

## 7. Para las tareas 3.2 y 3.7

- **3.2:** `save` y `saveBookkeeping` están sin tocar. `replace` empieza ahora con la lectura del disco; `importada = NO` va antes de ella. `importarSinMemoriaAlApartarElArchivo…` ya falla al guardar, como prevé su tabla, y conserva su nombre. Un `OutOfMemoryError` dentro del `keepAside` de `replace` sale todavía sin capturar, igual que antes: es la fila «Importar una copia» de la 3.2.
- **3.7:** las líneas de `coreCopies` y `upgrade` de `checkCanReplace` y `unlockLocked` siguen como estaban.

## Revisión experto-seguridad-cripto

- **Pérdida de datos:** en las dos primeras entregas esto decía que ningún camino escribía sobre un archivo sin apartar, y era falso: importar en un hueco vacío podía pisar una bóveda sana encontrada mientras se leía la copia (H-1). Desde esta ronda, esa importación se rechaza siempre que haya bóveda (`VS:2181`). Lo ilegible se aparta antes de escribir (`VS:832`, `VS:2236`), y lo que no se sabe si está dañado, o si está, ni se aparta ni se pisa (`VS:496`).
- **Borrar sin maestra:** una carpeta que no se puede listar ya no cuenta como bóveda vacía (`AppContainer.kt:913`).
- **Claves:** si apartar falla, la clave nueva o la de la copia se borra en los `catch` de siempre (`creationFailed`, `VS:845`, y el de `replace`). `BorradosTest` no cambia: no se añade ni se pierde ningún borrado. `checkMasterToDelete` sigue borrando la suya en su `finally`.
- **Huella:** sin cabecera, `biometricAllowed` es falso, y una clave que llegue se borra sin leer el disco. Sin cabecera no hay regla de los 7 días ni del reloj que aplicar, así que solo abre la maestra.
- **Bloqueo:** `since` se toma antes de mirar el disco. Salir de la app durante esa lectura deja cerrada la importada.
- **Mensajes:** una lectura fallida nunca dice «Contraseña incorrecta». La `IOException` sale del almacén con su ruta, pero la pantalla da un texto fijo (`VaultScreen.kt`, `catch (e: Exception)`).
- **Riesgos:** D-1 y D-2, arriba. No veo ninguno explotable por otra app: los archivos están en la carpeta privada.

## Revisión Ingeniero Móvil Senior

- **Hilos:** todas las lecturas y los cambios de nombre van en `io`; ninguno en el hilo principal. Con la bóveda abierta, importar no añade ninguna lectura ni espera (`importarConLaAbiertaNoLeeElDiscoAntes`).
- **Cancelación:** `leerDelDisco` deja pasar `CancellationException`. Si `load` se cancela antes de terminar de leer, el estado sigue en `Loading` y se repite. Si se cancela después, termina: la carpeta de adjuntos vuelve y el estado pasa a `Locked`. Hasta esta ronda no era así: la carpeta podía quedarse apartada con la bóveda ya en `Locked` (H-2). Apartar, en crear y en importar, va dentro de `NonCancellable`.
- **Cierre de la app entre los dos cambios de nombre:** queda la carpeta apartada sola. El siguiente intento usa su sello o, si el archivo se lee bien, la devuelve.
- **`mutex`:** `checkCanReplace` lo suelta antes de leer la copia y `replace` lo toma después, así que no hay anidamiento. `replace` vuelve a leer porque entre los dos puede cambiar el disco.
- **Pantalla:** solo cambia la llamada que elige el texto en «Crea tu bóveda». No hay estado nuevo que sobreviva al giro.

## Revisión Doctor Rust PhD

No aplica: no toca `nucleo/` ni el puente. Los códigos del núcleo que serán `NoSeSabe` llegan en la 3.13; `leerDelDisco` ya trata así cualquier excepción que no sea la de formato.

## Textos para el Abogado Digital (revisión final)

- `KEEP_ASIDE_FAILED` (`VS:2458`), literal de R47: «No se ha podido apartar el archivo de la bóveda anterior, que no se puede leer. Sigue en su sitio, y no se ha creado ni importado nada. Reinicia el móvil y vuelve a intentarlo.» Es cierto en el código: se aparta antes de escribir nada (`apartarVaAntesDeEscribirNada`).
- Sin cambios, pero dudoso en el caso D-1: «Para crear o importar otra bóveda, abre antes una de las que tienes.»
