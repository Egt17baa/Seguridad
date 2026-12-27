# Tarea 3.7: retirar la subida en el sitio. Informe

Rama `local/parte-3-k`, sobre `40c510ba` (la rama principal, con la 3.1, la 3.4 y la 3.5). Un *commit*, sin subir.

## 0 bis. La ronda de la revisión independiente

`tarea-3.7-revision.md`: «se une con arreglos». Hecho, después de unir la rama principal:

| Punto | Qué cambia | Cómo se ha visto |
|---|---|---|
| M-1 | `subida.sh:81`, el prefijo escrito en el guion. `ConstantesDeLosGuionesTest` busca en su archivo cada constante que los guiones piden con `texto_de` | En rojo antes, solo con `CORE_COPY_PREFIX` |
| B-1 | `BorradosTest` marca `INALCANZABLE` un borrado detrás de `return.`, `break.` o `continue.` en su misma línea | Su caso, en rojo antes. Con el fallo del punto 1.1 repetido y las filas cambiadas igual, ahora cae |
| B-2 | Dos tests en `ActiveGateTest`: la primera y la última comprobación de bóveda activa con la huella | Verdes con el código de hoy y rojos con `return.also` |
| B-3 | El KDoc de `UPGRADE_COPY_PREFIX`: las completas no se borran por nombre; las cortadas, sí | El comportamiento no cambia |
| B-4 | La lista para el Abogado, abajo | |
| I-1 | La sobrecarga de `writeBackup` con bytes, privada | Compila |
| `hugeInputIsBoundedAndFast` | Mide el tiempo de CPU del hilo, con el mismo tope de 200 ms: el reloj contaba también la espera con la máquina ocupada (214 ms una vez, sin cambios en el lector) | Con el lector hecho cuadrático cae: 1869 ms |

**Límite:** los borrados de `unlockLocked` (el `!active()` tras derivar y sus dos `catch`) solo los defiende la comparación de texto de `BorradosTest`. Probarlos pediría un gancho nuevo que entregue la clave derivada, y esa función pasa a Rust en la 3.13.

**Corrección a la primera entrega:** decía que `scripts/` quedaba sin tocar, y no avisaba de que `subida.sh` leía una constante borrada. El caso D habría fallado siempre al empezar. No se ha ejecutado `subida.sh` en un emulador: solo `bash -n` y los tests.

## 0. La ronda de R78

El director contestó a las cinco dudas de la primera entrega (`88608c28`). Aplicado encima:

1. **`CaracterizacionTest.boveda`** fallaba con el archivo que no dice su versión (el plan lo conservaba y a la vez cambiaba su valor). Ese archivo sale de la comparación con el oráculo, y los dos valores se afirman en los nueve pares: la 2.1.2, `UPGRADE`; hoy, `UNSUPPORTED`.
2. **`NOT_SAVED_STATE`** se borra y sale «No se pudo guardar». Cambian dos aserciones de `ContactsViewTest`.
3. **`masterFailureMessage` y `NOT_OPENED`** se borran, con su test. La aserción de `VAULT_CLOSED` pasa a `guardarSinExitoDiceElMotivoYGuardarBienNoDiceNada`. Los tres nombres entraron antes en la lista cerrada: `noQuedaNingunNombreDeLaListaEnSuArchivo` se vio en rojo con ellos.
4. **El anexo de textos**, conforme: sin cambios.
5. **`VaultV3Test.cambiarLaVersionDeUnArchivoRompeLaApertura`**, conforme: solo cambia su comentario.

Los puntos de abajo son los de la primera entrega, con lo que R78 resolvió.

## 1. Para el director, además

1. **Un fallo mío que cazaron los tests, ya arreglado.** Al dejar `unlockWithKeyLocked` sin resultado escribí `return.also { key.fill(0) }`. En Kotlin eso vuelve **antes** de `also`, y la clave de datos no se borraba en cuatro salidas. Lo vieron `ActiveGateTest.aSwitchWhileTheKeyIsCheckedIsNeverAStaleFingerprint`, `ApartarTest.conLaClaveSinCabeceraNoSeAbreYSeBorra` y `VaultStoreTest.unlockWithKeyEarlyExitWipesKey`. **`BorradosTest` no lo vio**, porque compara texto y yo había cambiado sus filas igual. La función sigue devolviendo `Boolean` y las cuatro líneas son las de antes, así que tampoco cambia `CryptoInventarioTest.kt:781`, que fija ese literal y no está en la lista.
2. **El anexo de textos cambia, y el plan no lo nombra:** `docs/superpowers/specs/2026-10-27-seguridad-1.3.0-textos.md`, ocho líneas. `ToolTextsTest` exige que coincida letra por letra con la app. Solo lleva los textos de la tabla del plan, marcados como provisionales para el Abogado.
3. **`NOT_SAVED_STATE`** (`ContactsView.kt:74`), «No se pudo guardar: hace falta la contraseña maestra o ya existe una identidad», deja de ser cierto en su primera mitad. Resuelto: se borra (punto 0).
4. **`masterFailureMessage`** (`ContactsView.kt:490`) solo lo usa ya `ContactsViewTest`, al irse `MasterPrompt`. Resuelto: se borra (punto 0).
5. **`VaultV3Test.cambiarLaVersionDeUnArchivoRompeLaApertura`** no está en la lista, pero usa la ayuda `phone11()`, que ahora importa la copia real. Cambia su montaje, no su cuerpo ni su valor.
6. **El borrado temprano de la maestra** en `unlock` desaparece: existía para no tenerla en memoria mientras corría la copia de antes. La borra quien llama, como en el resto. Es la fila que pierde `BorradosTest`.

## 2. Qué cambia

- **Borrados:** `vault/PendingCoreCopy.kt`, `vault/PendingUpgrade.kt`, `ui/screens/VaultUpgrade.kt` y los cinco archivos de tests del plan.
- **`vault/Vault.kt`:** `isCurrent` (`:503`, en lugar de `opens`), `biometricRefusal` (`:682`) y `BiometricRefusal` sin `UPGRADE` (`:693`).
- **`vault/VaultStore.kt`:** el rechazo con la maestra, antes de derivar (`:715`); el de la huella, sin probar la clave (`:823`); `unlock`, `opened` y `exportBackup` sin esperas (`:701`, `:600`, `:1612`); `storeSaveErrorText` solo con `ONLY_ONE_IDENTITY` (`:1972`).
- **`vault/AutoBackup.kt`:** fuera las dos copias, sus nombres de la 3.0 y las esperas; `UPGRADE_COPY_PREFIX` y sus expresiones se quedan (`:119`, `:131`).
- **Pantallas y ajustes:** `Opening.kt`, `AppNavHost.kt`, `ContactsScreen.kt`, `ContactsView.kt`, `ImportScreen.kt`, `VaultScreen.kt`, `SettingsScreen.kt`, `Settings.kt`, `AppContainer.kt`, `ToolTexts.kt` y `A6Text.kt`. En otros cinco archivos solo cambian comentarios.
- **Sin tocar:** `nucleo/`, formatos, dependencias, `.github/`, `scripts/`, `CLAUDE.md` y `docs/privacidad.html`.

## 3. El rojo

Con el código de antes: 16 tests, 10 en rojo.

| Test | Por qué falla |
|---|---|
| `unaV2SueltaNoSeAbreNiSeToca`, `unaV3SueltaTampoco`, `sinVersionTampoco` | `UPGRADE` en lugar de `UNSUPPORTED` |
| `laListaPropiaNoTieneCopiasDeAntesDeLa20NiDeLa30` | Al abrir aparece una copia `seguridad-antes-de-3-0-` |
| `noQuedaNingunNombreDeLaListaEnSuArchivo` | Están los 106 pares de la lista de entonces (109 con R78) |
| `losTresArchivosNoEstan`, `elNombreDeLaCopiaDeAntesDeLa30NoEstaEnLaApp` | Están |
| Tres de `MatrizDeGuardadoTest` | **No cuentan como rojo:** eran errores míos al contar los archivos de adjuntos. «Borrar» manda a la papelera, con su adjunto; y si la bóveda se bloquea durante el guardado, el huérfano se recoge en la apertura siguiente. Corregidos los valores, la matriz pasa entera **con el código de antes**, como pide el paso 2 |

Ya pasaban, y no cuentan: `importarUnaV2OV3GuardaV4` (es la red), `loQueSeConservaSigue` y `laReglaVeElCodigoYNoLosComentarios`. `unosAjustesConLaMarcaDeLaCopiaSeLeen` se escribió después del cambio: no se ha visto en rojo.

**I-2 del repaso de la 3.1:** `ApartarTest.unSelloQueNoSeSabeSiEstaLibreNoSeUsa`. La unió el encargo a esta entrega. Con `!exists()` en lugar de `noEsta` para la carpeta en la búsqueda del sello (hoy `VaultStore.kt:447`), `ApartarTest` da 54 tests y 1 fallo: ese.

## 4. Tests de hoy que cambian

He cruzado con un guion los tests cambiados o borrados con la tabla del plan: todos están en ella, salvo el montaje del punto 1.5. `CaracterizacionTest.boveda` tampoco estaba y lo añade R78 (punto 0). Además:

- Dos tests de `VaultStoreTest` cambian de nombre, porque el viejo decía lo contrario: ahora son «a 1_9_2 vault on disk, without its version, does not open and is left as it is» y «CRY-A02 with the master password due, a vault of unknown version is still not supported…». También `VaultFileWritesSourceTest.onlyTheTwoSavesWriteTheVaultFile`.
- `OpeningTest` pierde tres casos de la subida y gana `theSevenLeftInTheSameOrder`.
- La tabla de `BorradosTest` pierde la fila de `unlock` (punto 1.6) y cambia `opens` por `isCurrent`.

## 5. Qué se ha ejecutado

Con el código de la primera entrega (`88608c28`), ya unida la rama principal; las baterías de la ronda de R78, en la entrega a la sesión coordinadora:

| Orden | Resultado |
|---|---|
| `:app:testDebugUnitTest` | 3377 tests, **1 fallo** (`CaracterizacionTest.boveda`, punto 0), 0 omitidos |
| `:app:assembleDebug`, `checkLicense`, `checkFragmentVersion`, `checkAssets` y `checkCrateLicenses` | Sin fallos |
| `:app:lintDebug` | 0 errores, 12 avisos |
| `./gradlew -p jvm-check test` | 3242 tests, **1 fallo**, el mismo |
| `scripts/check-cabeceras.sh` y `git diff --check` | Sin fallos |

La CI no se ha ejecutado: la rama no está subida.

## Revisión experto-seguridad-cripto

- **Una bóveda suelta que no es v4** se rechaza antes de derivar, con el archivo byte a byte (`VaultStore.kt:715`). La clave de la huella se borra sin probarla y la huella no se desactiva (`:823`).
- **Los datos antiguos se siguen leyendo** dentro de una copia: v2, v3 y sin versión (`importarUnaV2OV3GuardaV4`), con los archivos reales de la 1.1 y la 1.4.3. Ningún formato cambia.
- **Borrados de claves:** los que quedan son los de antes; ver el punto 1.1.
- **Las copias completas de otras versiones no se borran por nombre** (las cortadas, `.tmp`, sí, como antes)**:** las `seguridad-antes-de-2-0-` solo se cuentan. Las `-3-0-` que hubiera en una carpeta ya no se cuentan; ninguna versión publicada las escribe.

## Revisión Ingeniero Móvil Senior

- `unlock` y `unlockWithKey` siguen enteros bajo el mutex y con `NonCancellable`; ya no queda trabajo con el mutex libre después de abrir.
- Un apunte que falla abre igual, y no se pierde nada al bloquear en ningún momento (`MatrizDeGuardadoTest`, que hereda la 3.13).
- El orden de los siete avisos que quedan al abrir no cambia. No se ha probado en un móvil ni en un emulador.

## Revisión Doctor Rust PhD

No aplica: no hay cambios en Rust ni en el puente.

## Textos para el Abogado Digital (revisión final)

- Los de la tabla del plan: `ToolTexts.kt:501`, `AutoBackup.kt:180` y siguientes, `A6Text.kt:194` y siguientes, y `SettingsScreen.kt:405`; y sus líneas del anexo.
- `docs/privacidad.html:45-46`: describe la copia de antes de la 2.0 y cita el botón antiguo. La línea 46 dice además que las de antes de la 2.0 «que la app tiene apuntadas» se borran igual, y la 3.0 no apunta ninguna. Sin tocar.
- `README.md:124`: dice que la 2.0 pasa la bóveda a la versión 4 al abrirla. Conviene revisarlo para la 3.0. Sin tocar.
- `README.md:416` y `:497` (`:415` y `:496` en la revisión): citan el botón antiguo, «…y de antes de la 2.0». Sin tocar.
- `README.md:532` (`:531` en la revisión): prueba el paso a la 2.0 instalando encima. Sin tocar.
- `SettingsScreen.kt:405-409`, «nunca otros archivos de la carpeta»: no cuenta los temporales cortados (`.tmp`), que sí se borran por nombre, también los que dejó la 2.x (B-3).
- Se retira «No se pudo guardar: hace falta la contraseña maestra o ya existe una identidad»; en su lugar sale «No se pudo guardar», que ya existía.
