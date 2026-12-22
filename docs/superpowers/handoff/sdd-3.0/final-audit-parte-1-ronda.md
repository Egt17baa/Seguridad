# Ronda de la auditoría de la parte 1: las tres zonas, el complemento y los textos del Abogado

22-12-2026, rama `ccr-ad702c64-hbv0n0`. Responde a `final-audit-parte-1-1.md`, `-2.md` y `-3.md`, `complemento-revisiones-parte-1.md`, `abogado-parte-1-textos.md` (con su adenda) y `director-1.10-final.md` (R14-31 y R14-34).

## Resumen

- Todo lo de las tres zonas y el complemento está hecho o, si es un ajuste de GitHub, apuntado para el dueño.
- Los literales del Abogado están todos, con los de su adenda (O-3, R-9, O-6 y la frase de O-4).
- Ningún test anterior a la ronda ha cambiado un valor esperado, salvo los tres textos que mandó el dictamen (O-1, O-2 y R-3). `opened` no se ha tocado.

| Commit | Qué |
|---|---|
| `02e8c7b6` | AU1-1 y Miri |
| `72e7279e` | AU1-2 a AU1-4 y AU3-1 a AU3-6 |
| `1a2a283e` | Los textos del Abogado |
| `d3dc27b9` | AU2-1, AU2-2 y CR-6 |
| `4ad73d9d` | CS-1 a CS-8 |
| `708b55e4` | CS-5: el nombre de una variable (abajo, «Desvíos») |
| `30d52307` | La matriz y la regla de R14-31; O-3, R-9, O-6 y O-4 |

## Zonas 1 y 3

| # | Estado | Dónde |
|---|---|---|
| AU1-1 | Hecho | `scripts/nucleo/comprobar-so.sh`, `scripts/check-manifest.sh`, `scripts/emulador/comun.sh`, `build-apk.yml`; `EarlyExitPipeTest` |
| AU1-2 | Hecho | R-23 del diseño; comentarios de `aead.rs` y `resumen.rs`; la lista y el método, en el plan `2026-12-08-clavero-3.0.md`, «Pendientes para la parte 3» |
| AU1-3 | Hecho | `nucleo/README.md` |
| AU1-4 | Hecho | `scripts/nucleo/licencias-crates.sh` |
| Miri con contraseñas y resúmenes | Hecho | `build-apk.yml` y `WorkflowHardeningTest` |
| AU3-1 | Hecho | `README.md`, «Integración continua»; `docs/PUBLICAR.md` §3.4 |
| AU3-2, AU3-6 | Apuntados para el dueño | `docs/PUBLICAR.md` §3.7 |
| AU3-3 | Hecho | `fa0-10-abort.md` §6 |
| AU3-4 | Hecho | `docs/PUBLICAR.md` §3.7, primera casilla de la 3.0 |
| AU3-5 | Hecho | `README.md`, «El núcleo en Rust» |
| `httpclient` 4.5.6 | Hecho, medido | `dependencias-parte-1.md` §8 |

### AU1-1: el inventario

Con `pipefail`, el lector que termina antes corta la tubería y el `if` puede dar falso aunque el texto esté.

| Sitio | Antes | Ahora |
|---|---|---|
| `comprobar-so.sh`, arm64 (AES y GHASH) | **Falla abierto** | Salida entera en una variable |
| `comprobar-so.sh`, `liblog` | **Falla abierto** | Igual |
| `check-manifest.sh`, `uses-library` | **Falla abierto** | `grep -q … <<< "$tree"` |
| `build-apk.yml`, `lib/x86/` | Falla cerrado (lleva `!`, y ese paso no activa `pipefail`) | Variable |
| `comprobar-so.sh`, `head -3` del mensaje de las rutas | Sin efecto: el fallo ya está contado | `sed -n '1,3p'` |
| `comun.sh`, `awk … exit` y `head -n 1` | Sin efecto: llevan `\|\| true` | Leen hasta el final |
| `arrancar.sh`, `yes \| sdkmanager` | Ya resuelto allí (`set +o pipefail`) | Sin cambio |

- **Rojo primero, determinista:** herramientas falsas que escriben más de lo que cabe en una tubería. Con los scripts de antes, los tres controles que fallan abiertos aceptaban siempre lo que debían rechazar, y el detector listaba los siete usos.
- **Con `.so` reales de arm64** (60 veces cada una):

| Prueba | Script de antes | Script nuevo |
|---|---|---|
| Compilada sin las instrucciones de AES y GHASH | 2 aceptadas | 0 aceptadas |
| La buena | — | 60 con la comprobación completa |

- **El test que lo prohíbe** (`EarlyExitPipeTest.noScriptReadsAPipeWithACommandThatEndsEarly`) mira todos los scripts y flujos, sin ninguna excepción: `grep -q`, `-m`, `-l`, `head`, `sed q` y `awk exit` tras una tubería. Tiene sus casos malos y buenos. Límite: es una lectura del texto; no ve una orden guardada en una variable ni un `while read … break`.

### Miri

- Entran `prim::contrasena` (9 tests) y `prim::resumen` (15), con 8 casos por propiedad.
- `PROPTEST_CASES` a secas no basta: con el aislamiento de Miri, `proptest` se para al pedir el directorio. Se le dan las dos variables con `-Zmiri-env-set`, sin quitar el aislamiento.
- El paso entero tarda aquí 1 min 54 s; antes, unos 50 s.

### `httpclient`

- `releaseRuntimeClasspath` resuelto: 134 componentes, ninguno de `org.apache.httpcomponents`.
- La única configuración del proyecto que lo trae es `androidLintTool` (Android Lint). No va en el APK.

## Zona 2

| # | Estado | Dónde |
|---|---|---|
| AU2-1 | Hecho | `VaultStore.kt`: `completeCoreLocked` y `commit` solo recogen adjuntos si el guardado salió bien |
| AU2-2 | Hecho | `Throwable` en `modifyData`, `changeMaster` y los sitios de abajo |
| CR-6 | Declarado | `code-review-parte-1-arreglos.md`, «Lo que la tabla no cubre, por lectura» |

**Rojo primero:** los dos tests de AU2-1 («the file on disk still names it»), los de `modifyData`, `changeMaster` y la copia a medias, y el detector `ErrorCleanupSourceTest`, que listó 19 sitios.

### Los `catch` mirados

**Arreglados:**
- `VaultStore.kt`: `unlockLocked`, `modifyData`, `openAttachment` y `destroyLocked` (este, con `OutOfMemoryError`).
- `Vault.kt`, `changeMaster`; `Backup.kt`, `BackupReader.read`; `AutoBackup.kt`, `copyTo`; `tools/share/ShareTemp.kt`.
- Documentos y temporales a medio escribir: `ImportScreen.kt` (2), `PhotoCleanScreen.kt`, `RedactScreen.kt`, `VaultAttachments.kt`, `PkActionsScreen.kt` (4) y `SecurityToolsScreen.kt` (4).

**Mirados y dejados:**

| Sitio | Por qué |
|---|---|
| `unlockWithKeyLocked` | El `Throwable` de `unlockWithKey` ya borra la clave |
| `RedactRender` | Ya captura la falta de memoria |
| `BiometricVault` | Activar borra en `finally`; desbloquear ya tiene `Throwable` |
| `beforeReplace` en `replace` | Lo cubre el `Throwable` exterior (R14-26) |
| `AutoBackup.attempt` y `rotate` | Un `Error` acaba en «sin copia»; cambiarlo cambiaría lo que se ve |
| `AppContainer`: `deleteVault`, `dropVault`, `forgetOrphanVaults`, `newVaultLocked` | Mejor esfuerzo, y el arranque lo limpia; el último ya tiene `Throwable` |
| `LeakResults`, `BackupCheck` | Limpian en `finally` |
| `VaultScreen`, `undo.forget()` | Solo estado |
| `VaultBackup`, `VaultUpgrade` | `runCatching` ya lo recoge todo |
| `KeyPlacement`, `AtomicFile`, `PkActions.decryptReceivedFileToTemp`, `AutoBackup.fill` | Ya tienen `Throwable` |
| `VaultRegistry`, `SafBackupTarget` | No borran claves ni deshacen nada a medias |

**Límites:** el detector lee el texto; no ve una limpieza hecha por una función que no está en su lista. Queda, teórico y parecido a CR-6, un `Error` justo después de escribir en `changeMaster` o `commit`.

## El complemento

| # | Estado | Qué |
|---|---|---|
| CS-1 | Hecho | `jni.rs`: `NoMemory` da `SIN_MEMORIA` |
| CS-2 | Hecho | `onDiskStill`: el archivo que sigue en disco vuelve a `vault` al bloquear; lo olvidan `save` y `saveBookkeeping` |
| CS-3 | Hecho | `coreCopies` se suelta después de `Locked`. Mirados los que lo observan (`AutoBackup`, `AppNavHost`, `Opening`): ninguno depende del orden de antes |
| CS-4, CS-5 | Hechos | `FileCrypto.kt` y `encryptText` borran sus búferes y la clave ante cualquier fallo |
| CS-6 | Hecho, con R-9 y O-6 | Abajo |
| CS-7 | Hecho | Los tres comentarios (`FileMessage.kt`, `NucleoNativo.kt`, `jni.rs`) |
| CS-8 | Hecho | `writeBackup` acepta los bytes; `exportBeforeCore` ya no pasa por texto |

**Rojo primero:** CS-1 (`INTERNO`), CS-2 (el oráculo: «falta o no coincide el adjunto»), CS-3 (la exportación daba `true`), CS-4 (búferes sin borrar) y los textos de CS-6, R-9, O-6 y O-3. **Sin rojo:** CS-5, que no tiene test propio (haría falta quedarse sin memoria justo en `toByteArray`), y CS-8, que no cambia nada visible.

- **CS-1:** el test hace fallar una reserva real: una JVM hija con 64 MB, el montón lleno y un resultado de 8 MiB que no cabe (`NucleoPuenteTest.sinSitioParaElResultadoLlegaComoSinMemoria`). Después, con sitio, la misma llamada funciona. Sin medir en ART.
- **CS-8:** la copia entera, byte a byte igual que la que escribe la 2.1.2 con el mismo archivo, con una v4 con adjunto y con una v3 (`laCopiaEnteraEsLaQueEscribeLa212`).

### La matriz de R14-31 (`CopiaAntesDe30Test`)

| Caso | Test | Importada por el oráculo |
|---|---|---|
| 1. Sin reiniciar | `trasUnApunteFallidoLaCopiaDeLaSiguienteAperturaEsBuena` (diálogo) y `laCopiaAutomaticaTrasUnApunteFallidoSeRestaura` (carpeta) | Sí |
| 2. Tras reiniciar | Los dos mismos, y `siElApunteNoSeGuardaLosAdjuntosDelArchivoSeQuedan` | Sí |
| 3. Con la huella | `trasUnApunteFallidoLaCopiaEsBuenaTambienConLaHuella` | Sí |
| 4. Un cambio guardado después | `unCambioTrasElApunteFallidoSigueTrasBloquear` y `unGuardadoTrasElApunteFallidoNoSePierdeAlBloquear` | Sí |
| 5. Falla solo el apunte | `siSoloFallaElApunteNoSeVuelveAPedirLaCopia` | Sí |
| 6. Bloqueo a mitad | `unBloqueoMientrasFallaElApunteDejaElArchivoDelDisco` | Sí |
| 7. «Exportar una copia» con la bóveda abierta | `trasUnApunteFallidoLaCopiaDeLaSiguienteAperturaEsBuena`, su primera parte | Sí |
| 8. Cambiar la maestra o borrar | `unGuardadoTrasElApunteFallidoNoSePierdeAlBloquear` («maestra») y `borrarTrasElApunteFallidoNoDevuelveElArchivoViejo` | No hay copia |
| 9. CS-3 | `unaExportacionDuranteElBloqueoNoMezclaLosAdjuntos` (da `false`, nada escrito) | No hay copia |

- **Control:** sin la línea que repone el archivo en `lock()`, fallan los tests de los casos 1, 2 y 3.
- Las copias de los casos 1, 2, 3 y 6 las importa también esta versión.

**La regla** (`VaultFileWritesSourceTest`): solo `save` y `saveBookkeeping` escriben el archivo, y las dos olvidan `onDiskStill` en la línea siguiente. Se prueba también sobre el código real estropeado de doce maneras. Límite: es una lectura del texto; no ve el archivo pasado con otro nombre a una función nueva.

**No ampliado a `commit`** (R14-31). El KDoc de `onDiskStill` dice de qué caso es.

### CS-6: los dos diálogos

- El del paso a v4 tenía el mismo problema: usa `export`, bloquea y tampoco deja guardar. Arreglado con O-6.
- `VaultStore` da la razón («…falta o está dañado y la copia no se puede hacer») y cada diálogo añade qué se puede hacer: R-9 en el de antes de la 3.0 y `UPGRADE_DOES_NOT_FIT_TODO` en el de v4.
- «Exportar» en Ajustes y la copia de antes de importar conservan su texto. Todo, con tests.

## Los textos del Abogado

| # | Estado |
|---|---|
| O-1, O-2 | Hechos, literales, con sus comentarios y `CopiaAntesDe30TextosTest` |
| O-3 | Hecho con el literal de la adenda; `FinalLegalReviewTest.theNoteOfBouncyCastleSaysWhatItStillDoes` |
| O-4 | `NOTICE` no cambia. Quitado el paso de la fecha en `director-1.7bis-brief.md`, `director-1.7bis-lectura-L1.md`, `director-1.6-cierre.md` y `tarea-1.7bis-informe.md`, con la referencia al dictamen. `PUBLICAR.md` no lo tenía. La frase condicional, en el plan, «Lista del PR final de la 3.0: la licencia», ya nombra `gh-pages`, con sus notas |
| O-5 | Hecho, literal; `comprobar-twofish.sh` pasa |
| R-1, R-3, R-5, R-6 | Hechos, literales. R-3, con `InternoTest` y `PkActionsTest`; el oráculo no se toca |
| R-2 | En el plan, «Pendientes para la parte 3» |
| R-4 | En `medidas-parte-1.md`, con la medida en el móvil |
| R-8 | En la lista del PR final, con quitar la línea de R-1 |
| R-9, O-6 (adenda) | Hechos, literales (arriba, CS-6) |
| KDoc de `Crypto.kt` | Hecho: decidido no nombrar otras apps, y por qué |

O-1, O-2 y R-3: los tres tests, en rojo antes de cambiar el texto. Cambian tres valores esperados, los que manda el dictamen.

### O-3: por qué se paró

El primer literal hablaba de «algoritmos que aún no hace el núcleo», y el núcleo ya sabe hacer varios de los que la app sigue pidiendo a Bouncy Castle (importar, «Laboratorio de hashes», SLIP-0039, identidad). El commit `1a2a283e` no lo nombra por eso. La adenda aprueba la propuesta, que habla de usos, y el plan dice que cada parte quita el suyo al pasarlo al núcleo.

## Comprobaciones

| Qué | Resultado |
|---|---|
| Núcleo: `fmt`, `clippy` pedante, `cargo deny` | Bien |
| Núcleo: `cargo test --locked` y en `--release` | 87 tests en cada una, 0 fallos; con `--all-features`, 91 |
| Miri, el paso de la CI tal cual | 6, 5, 8, 6, 9 y 15 tests, 0 fallos; pasado antes de CS-1, que solo cambia `jni.rs`, fuera de Miri |
| `.so` de las tres ABI, con las opciones de la CI y el código final, con `comprobar-so.sh` | Bien |
| `comprobar-blake3.sh`, `comprobar-twofish.sh --tests`, `barrido-cabeceras.sh`, `check-cabeceras.sh` | Bien |
| App: la orden completa de `CLAUDE.md` | 3 134 tests, 0 fallos, 0 saltados, sobre `708b55e4`; lint, licencias y *assets*, bien |
| `jvm-check` | 2 999 tests, 0 fallos, 0 saltados, sobre el mismo commit y después de la app |

**Sin comprobar aquí:** los cambios de `comun.sh` en el emulador (son dos lectores equivalentes; el de `awk`, comparado con una salida de ejemplo), el flujo en GitHub y `cargo audit`, que no está instalado.

## Revisión experto-seguridad-cripto

- Los tres controles que fallaban abiertos ahora fallan cerrados, también si la herramienta falla (`scripts/nucleo/comprobar-so.sh`, `scripts/check-manifest.sh`).
- R-23 ya nombra las claves de cifrado, H0 y la contraseña del SHA-1. Ninguna primitiva, formato ni byte cambia.
- Ningún adjunto se borra mientras el archivo en disco lo nombra, y una copia anunciada como hecha se puede restaurar también tras un guardado fallido (`VaultStore.kt`, `completeCoreLocked`; la matriz).
- Las claves y los textos en claro se borran también ante un `Error` (`Vault.kt`, `Crypto.kt`, `FileCrypto.kt`).
- El borrado de la pila sigue sin hacerse: es de la parte 3 (I-5), con su medida y su control.

## Revisión Ingeniero Móvil Senior

- `lock()` pone `Locked` antes de soltar la copia pendiente, y los desbloqueos leen `vault` dentro del mismo monitor, así que nunca caen entre dos pasos de un bloqueo (`VaultStore.kt`, `lock`, `unlockLocked`, `unlockWithKeyLocked`).
- Tras un guardado fallido, abrir de nuevo sin reiniciar da lo mismo que reiniciar.
- `exportBeforeCore` tiene en memoria una copia de la bóveda menos (CS-8).
- `httpclient` es de Lint, no del APK.
- Los dos emuladores quedan atados al PR final. El flujo nuevo aún tiene que pasar en la CI.

## Revisión Doctor Rust PhD

- En `nucleo/src` solo cambian `From<jni::errors::Error> for Codigo` (`jni.rs`) y comentarios. No hay `unsafe` nuevo; `clippy` pedante, sin avisos.
- Miri cubre ahora todos los módulos de `prim` menos la mayor parte de `aead`, y conserva el aislamiento.

## Textos para el Abogado Digital (revisión final)

- Sus literales de la adenda (O-3, R-9, O-6 y la frase de O-4), ya aplicados: solo hay que comprobar que están como los dictó.
- **`README.md`,** «Integración continua»: los trabajos nuevos, la tabla y el párrafo de `avisos.yml`. Y la lista de crates que no van en la `.so`.
- **`docs/PUBLICAR.md`:** §3.4 y las tres casillas nuevas de §3.7.
- **`dependencias-parte-1.md`,** la nota de `httpclient`.

## Desvíos

- **CS-6 y O-6:** el texto se compone en el diálogo, no en `VaultStore`, para reutilizar `UPGRADE_DOES_NOT_FIT_TODO`. Lo que se lee es el literal.
- **AU2-2** llega también a los documentos y temporales a medio escribir de `ui`.
- **O-4** se aplicó con notas fechadas en los registros del director; `abogado-3.0-gplv3-adenda.md` no se ha tocado.
- **El detector de tuberías** cambió también usos inocuos, y el paso de Miri tiene otro nombre.
- **La primera pasada entera falló en dos tests** de `CryptoInventarioTest`: esa regla fija el texto de la llamada a `aead` de `encryptText`, y CS-5 había cambiado el nombre del argumento. No se ha tocado la lista: `708b55e4` devuelve la línea a como estaba. Las cifras de arriba son de la segunda pasada, entera.
