# El director: R55 a R63, bloqueo a mitad, papelera, escritura en la duda y listas de tests

Para guardar como `docs/superpowers/handoff/sdd-3.0/director-parte-3-r55.md`. 24-12-2026. Las líneas `L…` son del plan en `b6be1a0c`; si se mueven, busca por el título. VS = `vault/VaultStore.kt`, VST = `vault/VaultStoreTest.kt`. Solo lectura: no he compilado ni ejecutado nada.

| | Decisión |
|---|---|
| **R55** (D4) | Acepto tu preferencia. Lo que hoy se guarda se guarda. Solo se corta abrir. La clave cae al entregar los bytes, antes de escribirlos |
| **R56** (D5) | `marcaPapelera` entra en las dos formas de abrir. No es la marca de la huella |
| **R57** (R50) | El revisor tiene razón y yo me equivoqué: tope de 16 siempre en los datos |
| **R58** (R52) | Faltaban esos tres archivos y otro que el revisor no vio: `Templates.kt` |
| **R59** (R3, D1, D3 y los cinco tests) | Sí a comparar con el disco, con dos cambios: el búfer se reserva antes, y una escritura de mantenimiento nunca bloquea |
| **R60** (D2) | No al código nuevo del arranque. En la duda no se toca nada y la carpeta temporal se borra como hoy |
| **R61** (E4 y E14) | Sí, con condiciones |
| **R62** (listas de tests) | 3.1, 3.2 y 3.7, sí, con sus filas nuevas. 3.13, con cambios |
| **R63** (E5, E7, E10 y E11) | E7 y E10, sí. E5 y E11, sí con un cambio cada una |

---

## R55. Un bloqueo a mitad (D4)

| Operación | Con un bloqueo a mitad |
|---|---|
| Guardar un cambio, adjuntos y «Recientes» incluidos | **Termina** si ya había empezado: con el `mutex` y la época comprobada. Antes, `false`, como hoy (VS:1191-1196) |
| Cambiar la maestra | **Termina**, también durante Argon2id (VS:1740-1765) |
| Crear e importar una copia | **Termina** y queda `Locked`, también si el bloqueo llegó esperando el `mutex` (VST:405-430) |
| «Importar de otra app» | Como hoy (R37, R66): `Stale` si el bloqueo es anterior a empezar. La comprobación sigue dentro de `change` |
| Abrir, con la maestra o la huella | **Se corta.** Ni abre ni escribe el mantenimiento. Con la maestra, antes dice si era buena |
| `confirmMaster` | **Se corta:** `false`, y el reloj no baja |
| Leer o copiar la clave | `BLOQUEADA` al instante |
| Exportar | `false` si llega antes de acabar la instantánea. Con ella tomada, la copia se acaba sin sesión, como hoy (`AutoBackupImportCopyTest:369`, `AutoBackupTargetsTest:391`) |

**Porqué.**
- Lo que hoy termina es lo que el usuario acaba de pedir; cortarlo lo pierde. Abrir no tiene nada que perder: su mantenimiento se repite en la siguiente apertura.
- La clave vive menos que hoy. Hoy la copia dura hasta el final de la escritura (`commit`). Así cae antes de tocar el disco.
- El plan actual no lo cumple. `sesionBorrador` da `BLOQUEADA` entre preparar y entregar (L195), y publicar el número exige `epoch == since` (L207). Las dos cosas pierden una importación que hoy se guarda.

### Literales

**§3.2, bloque de Rust (L183).** `bloquear` pasa a:

```rust
pub(crate) enum Marca { Libre, Cerrando, Bloqueada }   // solo avanza
pub(crate) fn bloquear(id: i64, guardando: bool);      // nunca espera el turno ni reserva
```

**§3.2, tabla (L193 a L198).** Sustituye las seis filas del bloqueo:

| Caso | Qué pasa |
|---|---|
| Bloqueo mientras se lee (`con`) | Se mira la marca antes, en cada tramo largo y al final: el resultado se borra y sale `BLOQUEADA`, con `Cerrando` y con `Bloqueada` |
| Bloqueo mientras se guarda (`guardando`, bytes sin entregar) | `Cerrando`. Solo pasa lo del guardado en curso (lista de abajo). Al entregar los bytes, en la misma llamada, se borra la sesión entera, clave incluida, y queda solo el número entregado. Kotlin escribe después |
| Bloqueo con los bytes ya entregados | `Bloqueada`: la clave cae ahí mismo. `sesionConfirmar` del número entregado va bien y no hace nada; nunca da `BLOQUEADA` |
| Bloqueo con el turno libre, sin guardado en curso | `bloquear` toma el turno, suelta el cerrojo de la tabla y borra ahí mismo la clave de 32 bytes. El resto lo borra `soltar`, en el hilo del núcleo |
| Bloqueo con el turno ocupado | Con `Bloqueada`, quien lo tiene borra la sesión entera al terminar. Con `Cerrando`, quien lee devuelve el turno sin borrarla, y el guardado sigue |
| Bloqueo mientras se abre (número solo reservado) | `Bloqueada`. El número sigue valiendo para la apertura que lo reservó. Con la maestra, la marca se mira **después de abrir la clave envuelta** y antes de la segunda derivación (A8), de descifrar y de guardar la sesión: pone `maestraBuena`, borra lo suyo y da `BLOQUEADA`. Con la huella, antes de descifrar. Una maestra mala da su error, como hoy |

**Debajo de la tabla:**

> **Lo que pasa en `Cerrando`, lista cerrada:** `sesionNuevaCreada`, `sesionNuevaImportada`, `sesionCambiar`, `sesionCambiarMaestra`, `reemplazarDatosTemporal`, `adjuntoNuevoSellar`, `sesionAdjuntos`, `sesionBorrador` y `sesionConfirmar`. Más `sesionDescartar`, `sesionSoltar` y `sesionBloquear`, que nunca lanzan. Un segundo guardado no entra: no tiene el `mutex`, la época ha cambiado y `abierta` ya es nula. `bloquear(id, false)` sobre `Cerrando` la pasa a `Bloqueada` y borra.

**§3.2, «Dos sesiones y un bloqueo» (L205 a L211, nota incluida):**

> **Dos sesiones y un bloqueo.** `VaultStore` guarda, bajo `opening`: `abierta`, la publicada; `preparada`, la de una creación, una apertura o una importación en curso; y `guardando`, que apunta a la que tiene un guardado en curso.
>
> ```kotlin
> fun lock(reason: LockReason = LockReason.MANUAL) = synchronized(opening) {
>     epoch++
>     abierta?.let { it.bloquear(guarda = it === guardando); if (it !== guardando) it.soltarLuego() }
>     preparada?.let { it.bloquear(guarda = it === guardando) }   // la suelta su operación
>     abierta = null
>     // el estado y el motivo, como hoy
> }
>
> /** Con el mutex. Síncrona y antes de cualquier dispatch o llamada nativa: donde hoy está `dek?.copyOf()`. */
> private fun empezarAGuardar(sinceLock: Int): SesionBoveda? = synchronized(opening) {
>     if (epoch != sinceLock) null else abierta?.also { guardando = it }
> }
>
> /** En el `finally` de quien guarda, crea, importa o abre. */
> private fun acabar(s: SesionBoveda) = synchronized(opening) {
>     if (guardando === s) guardando = null
>     if (preparada === s) preparada = null
>     if (abierta !== s) { s.bloquear(guarda = false); s.soltarLuego() }   // no se publicó, o hubo un bloqueo
> }
> ```
>
> - **Publicar el número.** Recién reservado, se apunta siempre en `preparada`. Al crear e importar, también en `guardando` y, si `epoch != since`, se marca con `bloquear(guarda = true)` y sigue. Al abrir, si `epoch != since`, se marca con `bloquear(guarda = false)` y sigue hasta saber si la maestra era buena.
> - **Publicar el estado.** Confirmado el borrador, `preparada` pasa a `abierta` bajo `opening` solo si `epoch == since`; si no, el estado es `Locked`.
> - La `abierta` de antes se suelta después de publicar la nueva. Si se importa sobre una abierta y llega un bloqueo, la clave de la antigua cae en el acto.

**§3.5.**
- L263: `external fun sesionBloquear(id: Long, guardando: Boolean)`.
- L279: `sucesos` es `[costeMantenido, papeleraVaciada, saltada, subida, maestraBuena, detalle]`. El puente escribe `maestraBuena` y `detalle` antes de lanzar.

**3.11 (L904).** `abrir_con_maestra` recibe además `maestra_buena: &mut bool`, que se pone al comprobar la etiqueta de la clave envuelta.

**3.12 (L941).** `fun bloquear(guarda: Boolean)`, desde cualquier hilo y sin esperar; y `fun soltarLuego()`, que lanza `soltar` en el hilo del núcleo.

**3.13, tras la regla de `lock()` (L973):**

> - **Abrir cortado por un bloqueo:** `if (sucesos[4] == 1L && active()) onClockReset(now())`, y vuelve sin error, `Locked`. La marca del reloj baja una vez, como hoy (VST:841).
> - **`confirmMaster`** con `BLOQUEADA` da `false`. **Exportar** con `BLOQUEADA` antes de acabar la instantánea da `false`.
> - En los tests, el hilo de la sesión es el `compute` que se inyecta. Si no, el bloqueo de VST:342-359 no caería a mitad.

**§2.2, diferencia nueva 9:**

> 9. Si la app se bloquea mientras se abre, no se guarda el mantenimiento de esa apertura (fecha de la maestra, papelera caducada, clave reenvuelta) ni `confirmMaster` baja la marca del reloj. Se hace en la siguiente apertura.

**Tres sitios más.**
- L358 (foco 2), al final: «y tras el bloqueo solo pasa el guardado en curso».
- L1248 (D3-5), coste: «la clave vive hasta entregar los bytes, antes de escribir; se mide (3.11 y canario)».
- L1304 (R-2), segunda frase: «Si hay un guardado en curso, cae al entregar sus bytes; si la sesión está ocupada por otra cosa, al terminar esa operación».

**No cambian** el orden de los cerrojos ni la regla de derivar sin el turno. El guardado en curso lo vuelve a tomar aunque esté `Cerrando`.

### Tests y medida

- **De hoy que cambian de valor por R55: ninguno.** VST:342-374, 392-430, 744-784, 801-841, `OrganizeStoreTest:180-198` y `ActiveGateTest` se quedan como están.
- **3.11, paso 2:** `trasBloquearSoloPasaElGuardadoEnCurso`, `laClaveCaeAlEntregar`, `bloquearConLosBytesEntregados`, `dosBloqueosSeguidos`, `bloquearAlAbrirConLaMaestraBuenaLoDice` y `conLaMalaNoLoDice`. El *fuzzing* `cambios` usa las dos formas de bloquear.
- **3.12, paso 1:** `cadaEntradaConNumeroViejo` recorre el inventario con `Bloqueada` y con `Cerrando`, con las excepciones por su nombre.
- **3.13:** `bloquearMientrasSeCalculaElCambio`, `bloquearMientrasSeDerivaAlCambiarLaMaestra`, `bloquearMientrasSeCreaYSeImporta`, `elSegundoGuardadoNoEntra` y `elNumeroSeSueltaSiElGuardadoFallaTrasBloquear`.
- **Medida (3.11, paso 4, y canario).** Con 24 MiB: tiempo de `sesionBloquear` a la clave borrada y al fin de `soltar`, al guardar una entrada, con `reemplazarDatosTemporal`, al cambiar la maestra, al crear y al importar. Se compara con la 2.1.2 (de `lock()` a `key.fill(0)`): 1,25 veces como mucho, desde la puerta 1.
- **Paso nuevo del canario:** con `writeFile` parado tras un bloqueo, 0 copias nativas de la clave.

**Coste si me equivoco.** Medio. Un fallo en `Cerrando` deja leer tras bloquear, o deja la clave viva; por eso la lista es cerrada y hay un test por entrada. Al revés, cortar de más pierde un cambio.

---

## R56. La marca de la papelera (D5)

Sí. `purgedTrash(now, clockMark)` usa la marca para decidir si salta el vaciado (`Trash.kt:41-48`). Es `trashClockMark()`, no `clockHighWater()`, la de la huella (VS:216-226).

**§3.5 (L257, L258; se quita la nota de L288):**

```kotlin
external fun sesionNuevaMaestra(id: Long, archivo: ByteArray, maestra: CharArray, montonKiB: Long, coste: IntArray, ahora: Long, marcaPapelera: Long, sucesos: LongArray): Long
external fun sesionNuevaClave(id: Long, archivo: ByteArray, clave: ByteArray, ahora: Long, marcaPapelera: Long, sucesos: LongArray): Long
```

> `marcaPapelera` es `trashClockMark()`, nunca `clockHighWater()`. Se lee junto a `ahora`, antes de decir la hora a nadie (VS:812-814, 960-962). Crear e importar no la reciben, porque hoy no vacían la papelera (`TrashTest.backupKeepsTrash`).

**3.10 (L887; se quita la nota de L877):**

```rust
pub(crate) fn vaciar_caducadas(almacen: &mut Vec<Hueco>, e: &mut Estado, ahora: i64, marca: i64) -> Result<Vaciado, Codigo>;
```

> Un `deletedAt` futuro pasa a `ahora`, y eso ocupa un hueco nuevo: se reserva antes de tocar `e` y, si no hay memoria, `e` queda igual. Las restas van con `wrapping_sub`, como en Kotlin; con `overflow-checks = true`, una resta normal cerraría la sesión.

**3.11 (L904, L905):** `marca: i64` detrás de `ahora` en las dos.

**Tests.** `TrashTest:199-217`, mismos valores. Nuevos: `laMarcaDeLaPapeleraNoEsLaDeLaHuella`, con dos valores distintos, y el diferencial con los extremos de `i64`.

**Coste si me equivoco.** Con la marca cambiada, un reloj adelantado vaciaría la papelera antes de tiempo, y eso no se recupera.

---

## R57. La profundidad en los datos (corrige R50)

**Confirmo al revisor.** Probé la biblioteca y no `VaultCrypto.read`, que rechaza por encima de 16 **siempre**, antes de mirar si es una copia (`Vault.kt:464-466`). `CaracterizacionTest:431-435`: 16 abre; 17 y 100 000, no.

Sale además el error genérico y no `COPY_DAMAGED`, porque va antes de `checkCopyShape`. Si se deja como parte de la forma (3.9), una copia cambiaría de texto.

**3.8 (L813), en lugar de las frases en negrita:**

> **El archivo exterior no tiene tope de profundidad. Los datos, 16 siempre,** en la bóveda propia y en una copia. `leer_datos` lo comprueba en una pasada por los bytes, antes de construir nada y antes de `comprobar_forma`, con la regla de `jsonNestingWithin` (`VaultLimits.kt:507`): cuenta `{` y `[` fuera de las cadenas. Da el mismo código que unos datos que no se decodifican; en una copia tampoco es `COPIA_CON_MALA_FORMA`.

**3.8, paso 1 (L848):**

> `unCampoDesconocidoMuyHondo`: en el archivo exterior, 100 000 niveles se aceptan. En los datos, 16 abre, y 17 y 100 000 dan el error genérico, con y sin copia. Los corchetes dentro de un texto no cuentan.

**3.9, en la regla de los topes:** se quita «profundidad 16» y se añade «la profundidad ya la ha mirado `leer_datos`».

**Tests de hoy que cambian:** ninguno. **Coste si me equivoco:** bajo.

---

## R58. La lista de R52 (corrige R52)

Faltan los tres, y uno más. He cruzado todos los archivos que nombran los tipos, con palabra entera, con lo que llama `MergePlan.kt`:

| Archivo | Lo que usa importar |
|---|---|
| `VaultLimits.kt` | `jsonBytes`, `entryLimitProblem`, `historyBytes`, `bytesWithoutHistory`, `fitted`, `fittedWithSize`, `fittedHistory` |
| `EntryHistory.kt` | `withVersion` y lo que llama: `changedFrom`, `comparable`, `asVersion`, `frozenPasswordMark`, `lastPasswordChange` |
| `History.kt` | `withNewPassword` |
| **`Templates.kt`** (no lo vio el revisor) | `passwordForHealth` (`:115`) |

Mi frase de R52 «`Templates.kt` sale en la 3.21» era falsa. En `VaultStore.kt` faltan `modify`, `modifyData` y `checkCanHold`, que usa `applyImport`.

**§1.1, fila «Tramo 4 y la parte» (L76), detrás de «Importar (parte 5)»; se quita la nota de L78:**

> **Reglas que usa importar (parte 5):** `VaultLimits.kt`, `EntryHistory.kt`, `History.kt` y `Templates.kt`, solo en las funciones que nombra R58 (`entryLimitProblem`, también el formulario, parte 4). **`VaultStore.kt`,** solo en `upsert`, `addAll`, `importSnapshot`, `applyImport`, `VaultSnapshot` y, para `applyImport`, `modify`, `modifyData` y `checkCanHold`. El test los mira por función y busca la palabra entera.

**§1.1, otras dos filas.** L54 (`Templates.kt`): «3.21 quita el uso de «Salud»; la función, la **parte 5**». L50: «3.10, 3.17; lo que usa importar, la **parte 5**».

**3.10, regla nueva:** mientras haya dos versiones de esas reglas, `LimitesDiferencialTest` compara la de Kotlin que se queda con la de Rust. Se borra en la parte 5.

**Coste si me equivoco.** Bajo: el test saldría rojo y otro nombre vuelve aquí.

---

## R59. Qué se sabe de una escritura (R3, D1, D3 y los cinco tests)

**Sí a comparar con el disco.** Los cinco tests tienen razón: bloquear una bóveda sana porque falta memoria es peor que hoy. Cada sellado lleva un nonce nuevo, así que unos bytes iguales en el disco son esa escritura y no otra. Dos cambios sobre la propuesta del autor:

1. **El búfer se reserva antes de escribir.** Quien falla es la memoria, y la comparación no puede pedir más. Va en el mismo bloque de `io`, sin otro salto.
2. **Una escritura de mantenimiento nunca bloquea**, ni en la duda. Con la propuesta tal cual, `InternoTest:295` pasaría, porque ahí la relectura funciona. En un móvil sin memoria de verdad, la bóveda no se abriría.

**B-4 sirve y se queda como está en la 3.2:** `empieza` separa lo que falla al preparar el texto. En la 3.13, los dos avisos pasan a ser uno con tres valores.

**§3.3, R3 (L235 a L238):**

> - **R3:** quien guarda empieza con `Escrito.NO`, y solo `save` y `saveBookkeeping` lo cambian, en `io`:
>
> ```kotlin
> internal enum class Escrito { NO, SI, NO_SE_SABE }
>
> private suspend fun save(bytes: ByteArray, sabe: (Escrito) -> Unit) = withContext(io) {
>     val trozo = ByteArray(8 * 1024)          // antes de empezar: comparar no pide memoria cuando ya falta
>     sabe(Escrito.NO_SE_SABE)
>     try {
>         writeFile(file, bytes)
>     } catch (e: Exception) {
>         sabe(Escrito.NO)                     // AtomicFile.kt:21-38: el movimiento es lo último que puede fallar
>         throw e
>     } catch (e: Throwable) {
>         sabe(enElDisco(bytes, trozo))
>         throw e
>     }
>     sabe(Escrito.SI)
> }
> ```
>
>   `enElDisco` nunca lanza. No hay archivo, o no es igual de principio a fin: `NO`. Igual: `SI`. Cualquier fallo al leerlo: `NO_SE_SABE`.
>
> | | `NO` | `SI`, y algo falla después | `NO_SE_SABE` |
> |---|---|---|---|
> | Guardar un cambio | Se descarta y sigue abierta | Se confirma, sigue abierta, `GUARDADO` | Se bloquea, `NO_SE_SABE` |
> | Mantenimiento (abrir, «Recientes», fecha de comprobar una copia) | Se descarta y sigue; abrir, abre | Se confirma | **Se descarta y sigue; no se recogen adjuntos** |
> | Cambiar la maestra | Abierta con la de antes | `Locked`, `masterChanges` sube, `GUARDADO` | `Locked`, `masterChanges` sube, `NO_SE_SABE` |
> | Importar | Todo vuelve | Sigue (CR-3, CR-5) | R60 |
> | Crear | `leerDelDisco` (3.1), en los tres casos | | |
>
>   Con `NO` por falta de memoria sale el texto de la tabla de la 3.2: ya se sabe que no se escribió. Con la bóveda ya bloqueada (R55), la comparación vale igual, porque no usa la sesión.

**Por qué el mantenimiento puede seguir en la duda.** `disco` es lo leído, y los dos archivos posibles tienen la misma clave de datos y los mismos cambios del usuario. El siguiente guardado escribe el archivo entero. Al exportar, R4 nota la diferencia y sella lo confirmado.

**`saveBookkeeping`,** igual, con su fecha alrededor. **CR-6 (L976):** «lo resuelve R3», sin más.

**3.2, «Se acepta si», desde la 3.13:** «…solo si el fallo es anterior a empezar a escribir **o se ha comprobado en el disco que no se escribió**».

**D3:** resuelto con esto.

**D1 (3.19):** sí, con un cambio. El adjunto **no se borra nunca** si falla `vault.bin`; hoy tampoco (VS:1679-1735). Literal: «si falla `vault.bin`, el adjunto se queda y lo recoge la siguiente recolección». Es menos código, y ninguno borra adjuntos a partir de una suposición.

**Tests nuevos (3.13):** `unErrorSinEscribirSigueAbierta`, `unErrorYaEscritoSeConfirma`, `enLaDudaSeBloquea`, `enLaDudaAlAbrirSeAbreIgual` y `compararNoReserva`. Para la duda, el almacén recibe `comparar` en los tests, como `mover` en la 3.1. `VaultFileWritesSourceTest` cambia otra vez sus literales y sigue exigiendo que nada se cuele junto a la escritura.

**Coste si me equivoco.** Un `NO` falso con la bóveda abierta deja en memoria lo de antes, y el siguiente guardado pisaría un cambio que la app dijo no haber guardado. No es una pérdida callada.

---

## R60. Importar en la duda (D2)

**No** a que el arranque conserve `prev/` ni a que la siguiente apertura mueva adjuntos.

**Porqué.**
- Solo se aparta un archivo **con el mismo id** (`moveIn`, VS:2140-2163). El id son 16 bytes al azar (`Attachments.kt:134`), el archivo no cambia una vez escrito y la copia lo lleva «exactly as stored» (`Backup.kt:29`). Mismo id, mismos bytes: lo que hay en `prev/` ya está en su sitio.
- Los demás adjuntos de la bóveda antigua no se mueven. Solo los borraría el recolector, que no corre en la duda.
- Hoy un cierre de la app a mitad de importar ya borra esa carpeta en el arranque (VS:2187). La propuesta añade código que mueve adjuntos para un caso que no pierde nada.

**3.13, paso 3, «En la duda» (L993):**

> - **En la duda:** no se mueve ningún adjunto, no se deshacen los ajustes, no pasa el recolector y no baja la marca del reloj. La clave se borra y el estado es `Locked` (sin cabecera, si no había bóveda). La carpeta `import-…` se borra como hoy, y el arranque no cambia. Abra la bóveda que abra después, sus adjuntos están en su sitio, y los que sobren los quita el recolector. Test `importarEnLaDudaNoTocaLosAdjuntos`: con las dos bóvedas posibles en el disco, un adjunto común y uno propio de cada una, y todos los de la que se abre se abren.

Se conservan `written` (ahora `Escrito.SI`), CR-3, CR-4 y CR-5.

**Riesgo con nombre:** una copia fabricada con el id de un adjunto tuyo y otro contenido, más un `Error` al escribir, más un disco que no se puede leer. Ese adjunto saldría como dañado, nunca cambiado en silencio, porque su SHA-256 no cuadra. Fabricarla exige conocer un id de 128 bits.

---

## R61. E4 y E14

**E4: sí, con condiciones.** En L975, tras «sale `GUARDADO`»:

> `sesionConfirmar` y `changed()` van antes de releer, y los bytes sellados se sueltan antes. Si la bóveda ya se bloqueó, no se relee. Si falla al abrir, sale `VAULT_NO_MEMORY`, como hoy; si falla tras un mantenimiento, se bloquea sin texto. Dura hasta la 3.20.

**§2.2, diferencia nueva 10:**

> 10. Hasta la 3.20, si falta memoria al releer la lista tras guardar, la bóveda se bloquea con `GUARDADO`. El cambio está guardado.

**E14: sí.** La diferencia 6 se queda y nombra también «la fecha de la última comprobación de una copia». Hallazgo al comprobarlo: `recordBackupChecked` devuelve `own` si no se guardó (VS:1515), es decir, `true` sin haberlo apuntado. Con la escritura descartada debe dar nulo. Test `comprobarUnaCopiaSinPoderApuntarloNoDiceQueSi`.

**Coste si me equivoco.** Bajo: un último uso que no se apunta, o un bloqueo de más.

---

## R62. Las listas de tests que cambian

| Lista | Veredicto |
|---|---|
| **3.1** (L505-511) | **Sí,** las tres y la nueva (`InternoTest:519`). `sinMemoriaParaLeerElDisco…` deja de probar su caso de antes; lo cubren `:652` y `crearFallidoSinPoderReleer…` |
| **3.2** (L568-579) | **Sí,** todas. Había encontrado por mi cuenta las de `:553`, `:686` y `:673`. Cuatro vuelven a cambiar en la 3.13 (abajo) |
| **3.7** (L735 y siguientes) | **Sí.** He buscado en todos los tests quién usa lo que se borra o pone una v2 o v3 suelta. Solo quedan fuera de la lista `SimpleModeFirstVaultTest:90, 125` y `AppContainerVaultsTest:570`, que no la abren y no cambian. Las ayudas con `beforeUpgrade` (`VaultV3Test:45`, `VaultV4Test:47`, `PasswordMarkTest:119`) cambian solo de montaje |
| **3.13** (L984-988) | **Con cambios:** la tabla de abajo sustituye la fila y la nota |

| Test (3.13) | Antes | Después | Por qué |
|---|---|---|---|
| `OrganizeStoreTest:153`, `markUsedWithAFailedWrite` | `markUsed` da `true`; `lastUsedAt` es `clock`; tras reabrir y en otro almacén, `usedAt` | `false`; `null` en los tres sitios. Siguen igual `Unlocked`, el archivo y que no salga ninguna excepción. Se añade: con el disco bien, un segundo `markUsed` sí se guarda | Diferencia 6. `login()` nace sin `lastUsedAt` |
| `InternoTest:280` | `NO_SE_SABE` (desde la 3.2) | El texto de guardar sin memoria. **Sigue abierta** | Comprobado: no se escribió (R59) |
| `InternoTest:416, 423, 553` | `NO_SE_SABE` (desde la 3.2) | `COPY_NO_MEMORY`. **Siguen abiertas, con adjuntos y ajustes como estaban** | Lo mismo |
| `InternoTest:295` | Se abre | **Se abre.** No cambia | El mantenimiento no bloquea |

No llevo la comparación a la 3.2 para no pararla: ahí todavía no se bloquea nada. El precio es que cuatro textos cambian dos veces, y queda escrito. Cualquier otro valor que cambie al programar vuelve al director.

---

## R63. Donde el autor pasa del mínimo

- **E5: sí, con un cambio.** El detalle del 28 va en `sucesos[5]`, propio, y no en `sucesos[0]`, que ya es `costeMantenido`. El `&mut i64` se queda en `importar` y `preparar`, y **se quita de `ajustar`**: L123 se lo pone, pero ya devuelve `NoAjusta` con su `Limite`. Corregir también la §2.3 y la tabla del 28.
- **E7: sí.** No es de más: `attachmentInCopy` compara el tamaño (`BackupCheck.kt:329-340`) y sin él se perdería una comprobación de hoy. La excepción de R5 vale solo para `sesionAdjuntos`.
- **E10: sí,** tal cual. `SinMemoria` pasa a `SIN_MEMORIA`, nunca a `NO_CABE`.
- **E11: sí, con un cambio.** `SesionBoveda` recibe el hilo, `NucleoHilos.sesion` por defecto, y `VaultStore` le pasa su `compute` en los tests (R55).

**Coste si me equivoco:** bajo en las cuatro.

---

## Qué sigue

| Tarea | A quién | Cuándo |
|---|---|---|
| Pegar los literales de R55 a R63 y quitar las notas «Espera al director» | El autor del plan | Ya |
| Repaso corto, **solo** de lo pegado de R55, R59 y R60 (§3.2, §3.3 y 3.13) | El revisor del cotejo | Después |
| 3.1, 3.7, 3.2 y 3.3 | Implementadores | Por esta parte, libres. Siguen las condiciones de CI de R48 |
| 3.8 y 3.10 | Implementadores | Con R57 y R56 pegados, y las condiciones de R48 |
| 3.11 a 3.13 | Implementadores | Tras el repaso corto |

## No comprobado

- Nada compilado ni ejecutado. Los literales de Kotlin y Rust son firmas y forma, no código probado.
- Cuánto dura cada operación tras un bloqueo: no hay medida.
- Que en Android el movimiento atómico no pueda fallar después de hacerse. Lo deduzco de `AtomicFile.kt`.
- Que `File.exists()` no dé falso por un error de acceso en la carpeta privada. Si lo diera, saldría `NO`; el coste está en R59.
- El estado de la CI: no lo he mirado para esta entrega. Tampoco el rojo de `emulador (4k33)`, que vuelve aparte.
- De las E, solo E4, E5, E7, E10, E11 y E14. Del último commit, solo lo que toca a R3, D2, D4 y las listas.

## Revisión experto-seguridad-cripto

- La clave deja de vivir durante la escritura, y tras bloquear no se puede leer nada (R55).
- La marca A11 y la de la papelera no se mezclan (VS:216-226).
- Comparar no abre un canal: los bytes son cifrados y del propio usuario.
- Ninguna primitiva ni formato nuevo.

## Revisión Ingeniero Móvil Senior

- `guardando` se pone antes de cualquier *dispatch*. Es lo que hace que salir de la app a mitad no pierda el cambio (VST:342-359).
- Sin memoria, la bóveda se abre (`InternoTest:295`).
- `lock()` sigue siendo síncrona y con una sola llamada nativa por sesión.

## Revisión Doctor Rust PhD

- `Marca` solo avanza y se mira bajo el cerrojo de la tabla. `confirmar` sigue sin reservar.
- `vaciar_caducadas` reserva antes de cambiar nada, y sus restas son explícitas por `overflow-checks` (`nucleo/Cargo.toml:90`).
- No hay `unsafe` nuevo.

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo. Cambia **cuándo** sale uno que ya vio: «la bóveda sigue como estaba» también si se ha comprobado en el disco que no se escribió (`abogado-getrandom.md`, L84). Sigue siendo cierto; que lo confirme al final.

## Para `progress.md`

- **R55** (`director-parte-3-r55.md`): con un bloqueo a mitad, guardar, cambiar la maestra, crear e importar terminan; abrir y `confirmMaster` se cortan. `sesionBloquear(id, guardando)`, marca `Cerrando` con lista cerrada, y la clave cae al entregar los bytes, antes de escribir. `sucesos` lleva `maestraBuena`. Diferencia admitida 9. Ningún test de hoy cambia de valor.
- **R56:** `marcaPapelera` (`trashClockMark()`, no la de la huella) en `sesionNuevaMaestra` y `sesionNuevaClave`; `vaciar_caducadas` recibe el almacén y la marca, y puede fallar.
- **R57:** corrige R50. Los datos llevan siempre el tope de 16 niveles, con el error genérico también en una copia; solo el archivo exterior va sin tope.
- **R58:** corrige R52. Hasta la parte 5 se quedan, por función, `VaultLimits.kt`, `EntryHistory.kt`, `History.kt` y `Templates.kt`, y en `VaultStore.kt`, `modify`, `modifyData` y `checkCanHold`.
- **R59:** R3 con tres valores (`Escrito`). Un `Error` al escribir se resuelve comparando el disco con los bytes, con el búfer reservado antes; solo se bloquea si no se puede saber, y el mantenimiento nunca bloquea. Un adjunto no se borra si falla `vault.bin`.
- **R60:** al importar en la duda no se toca nada y la carpeta temporal se borra como hoy. Sin código nuevo en el arranque: mismo id de adjunto, mismos bytes. Riesgo con nombre: una copia fabricada.
- **R61:** E4 y E14, sí. Diferencia admitida 10. `recordBackupChecked` da nulo si no se pudo apuntar.
- **R62:** listas de tests de la 3.1, la 3.2 y la 3.7, aprobadas con sus filas nuevas; la de la 3.13, sustituida.
- **R63:** E7 y E10, sí. E5, con el detalle en `sucesos[5]` y sin `&mut` en `ajustar`. E11, con el hilo inyectable.
- La 3.1, la 3.2, la 3.3, la 3.7, la 3.8 y la 3.10 no esperan nada más del director. De la 3.11 a la 3.13, tras un repaso corto de lo pegado de R55, R59 y R60.
