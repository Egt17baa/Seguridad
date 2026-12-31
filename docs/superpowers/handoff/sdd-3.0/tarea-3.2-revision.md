# Revisión de la tarea 3.2: sin memoria, un texto y no un cierre

## Resultado: SE UNE CON ARREGLOS

Sin hallazgos Críticos ni Altos. Los arreglos A1 a A5 son cortos y van antes de unir. El resto necesita sitio escrito en el plan. Condición: **no se publica nada entre la 3.2 y la 3.13** (punto 4).

Solo he leído; no he ejecutado nada. El dato de la batería (3 295 tests, tres en rojo ya puestos al día) es del encargo.

Rutas desde `/home/user/clavero-parte-3/app/src/main/java/app/seguridad/`, salvo que se diga otra.

## Lo que he comprobado y está bien

- **«Sigue como estaba» no miente.** Solo sale con `Escrito.NO`, o sea antes de `empieza`, y `encodeFile` va antes de ese aviso (`vault/VaultStore.kt:528-546`, `:2091-2110`).
- **Los `catch`.** Los que ponen texto son solo de `OutOfMemoryError` (OOM). Los de `Throwable` borran y relanzan. Ninguno nuevo traga una cancelación ni convierte otro error en «falta memoria».
- **Los textos llegan a la pantalla:** `storeSaveErrorText` (`:2040-2050`), `imports/ImportFlow.kt:60-71`, `copyFailureText`, `masterUnlockErrorText` y `actionErrorMessage` (`vault/PkActions.kt:187`).
- **Bóveda nueva (D-3).** `quedaCerrada` es correcta si falla en `before`, a mitad de `switchTo` o en `made`. Crear se deshace como antes.
- **La huella** no se desactiva por falta de memoria. Una tarjeta propia no sale como ajena (`vault/Contacts.kt:304`, `vault/ContactsView.kt:224`).
- **«Comprobar una copia».** Si falla el apunte de la fecha, `BackupCheckRuns` lo deja en `null`; no lo muestra como fallo de la copia (`vault/BackupCheckSession.kt:114-124`).
- **Cifrar, firmar y descifrar archivos.** Con `PK_NOW_NOT` se borra la salida a medias (`ui/screens/PkActionsScreen.kt:319`, `:503`, `:701`).

**Los tres tests puestos al día no aflojan nada:**
- `Foto.igual` (`CasosHostiles.kt:67-74`) solo empareja el texto viejo entero con el nuevo entero, los dos en `CryptoFailure`. Si hoy saliera el viejo, falla.
- `MatrizDeGuardadoTest.kt:134-141` exige `CryptoFailure` con `NO_SE_SABE` exacto. Conserva las comprobaciones de archivo, estado, reapertura y adjuntos.
- `MatrizDeGuardadoTest` no está en la lista aprobada (R49.2, R62). Lo justifica la misma causa que `InternoTest:280`, pero el director tiene que darle el visto bueno.

## Defectos comprobados en el código

Precondición común: un OOM en el punto exacto que se cita. Los he visto leyendo, no reproducidos.

**A1. Baja. `crypto/KdfLock.kt:65-67`: queda un hueco sin borrar la clave.**
- `hecho` es `Result<T>?`, así que `Result.success(it)` reserva un objeto después de tener la clave y antes de apuntarla. Si esa reserva falla, `hecho` es nulo y la clave no se borra: es el caso que se quería cubrir.
- `KdfLockTest` no lo ve, porque su despachador falla cuando el bloque ya ha terminado.
- Mitigación: guardar la referencia sin reservar (`var valor: T?` y un `Boolean`).

**A2. Baja. `AppContainer.kt:766-771` (`quedaCerrada`) y `:798-815` (`dropVault`): solo capturan `Exception`.**
- Precondición: un segundo OOM al deshacer, probable si ya falta memoria.
- El `Error` tapa el texto original. `runMarked` (`:967-980`) no lo recoge y la app se cierra.
- En `dropVault`, además, no se llega a `registry.remove`: queda una bóveda vacía de más. Ese hueco ya estaba; el de `quedaCerrada` es nuevo y viene literal del plan.
- Mitigación: capturar también `OutOfMemoryError` en cada paso y relanzar el primer fallo.

**A3. Baja. `vault/VaultStore.kt:1551`: OOM al leer el documento en `addAttachment` cierra la app.**
- Está fuera de `modifyData`, y `ui/screens/VaultAttachments.kt:78` solo captura `Exception`. Admite hasta 5 MiB.
- Mitigación: `sinMemoria(SAVE_NO_MEMORY)` en esa lectura. El texto es cierto (no se ha escrito nada) y `storeSaveErrorText` ya lo deja pasar.

**A4. Baja. `vault/VaultStore.kt:1862`: `if (e is Exception) importada = NO` es demasiado ancho.**
- El motivo que da el comentario (el movimiento es lo último que falla) solo vale para lo que lanza `writeFile`. Ese `catch` recoge también lo que lance el cambio de hilo.
- Con `NO`, `newVaultLocked` borra la bóveda (`AppContainer.kt:753`). Si el archivo ya estaba movido, se pierde una bóveda importada; la copia de origen sigue.
- Llegar ahí exige dos fallos seguidos: muy remoto.
- Mitigación: poner `NO` alrededor de `writeFile`, dentro de `io`, o solo con `IOException` y `SecurityException`.

**A5. El informe del autor, antes de unir:**
- §6 tiene el marcador `@PRUEBAS@` sin rellenar: no hay salida de pruebas.
- §5 dice que `TextoDiferencialTest` y `SobreDiferencialTest` no necesitaron cambios. Hizo falta cambiar `Foto.igual`.
- Punto 3: la copia manual **no** cierra la app. `ui/screens/VaultBackup.kt:99` usa `runCatching`, dice «No se pudo guardar la copia» y borra el documento.

**B1. Media si se publicara así; contenida por el plan. `GUARDADO` con la bóveda abierta con lo de antes.**
- `opened` puede fallar tras `vault = v` y `dek = key`, antes de cambiar `_state` (`VaultStore.kt:631-650`). También puede fallar la vuelta de `save`.
- El guardado siguiente escribe la lista vieja encima, y la recolección borra el adjunto recién añadido.
- En `changeMaster` (`:1618-1628`), `vault` sigue siendo el viejo. El guardado siguiente devuelve la maestra anterior tras haber dicho que el cambio estaba guardado. La pantalla tampoco desactiva la huella ni ofrece A6 (`VaultBackup.kt:150-172`).
- Lo resuelve la 3.13 (§3.3, R3).

**B2. Baja. Importar una copia que acaba en `GUARDADO` se salta `BiometricVault.disable`** (`VaultBackup.kt:198-202`, CRY-A02).
- Queda envuelta la clave de la bóveda anterior hasta el siguiente uso de la huella, que da `StaleBiometricKey`.
- La 3.13 solo lo prevé al cambiar la maestra: hay que añadir importar.

**B3. Baja. «Importar de otra app» con `GUARDADO`.**
- Sale el título «No se ha terminado la importación» (`imports/ImportTexts.kt:426`) junto a «Lo que has cambiado sí está guardado».
- No se ofrece quitar el archivo exportado, que lleva contraseñas en claro (`imports/ImportSession.kt:405-408`).
- Sitio: 3.13. Con `SI`, terminar como importado.

**B4. Baja. `COPY_NO_MEMORY` dice que no se ha cambiado nada, y puede no ser exacto.**
- Antes de `empieza` puede haberse apartado el archivo dañado (`VaultStore.kt:1835`).
- Si `beforeReplace` escribe los ajustes y luego falla con OOM, no hay `undo`, porque `prepared` sigue nulo (`:1840-1845`): la lista de copias automáticas queda olvidada.
- Sitio: 3.13. El director decide si se acepta como límite.

## Vectores teóricos

- **T1. Baja.** La reserva al entrar en `withContext(NonCancellable)` queda fuera de todo `try` que borre la clave: `commit` (`VaultStore.kt:596`, llamado desde `:784` y `:1089`), `changeMaster` (`:1612` a `:1618`, la clave nueva) y `replace` (`:1828`). `unlockWithKey` y `createLocked` sí lo cubren. Mitigación: el mismo `catch` exterior. Conviene hacerlo junto con A1.
- **T2. Baja.** `crypto/FileCrypto.kt:86` y `:151`: si el identificador del flujo se pierde al volver de `deriveBlocking`, nadie llama a `flujoSoltar`. Quedan su clave en memoria nativa y un sitio ocupado. `borraLaClave` ignora un `Long`. Ya pasaba antes; ahora existe el parámetro `borrar` para arreglarlo. Ese parámetro hay que añadirlo a `deriveBlocking`.
- **T3. Baja.** `vault/AutoBackup.kt:930-970` y `:1343`: un OOM con la copia ya escrita y fuera del `try` de `rotate` da «No hay memoria suficiente para hacer la copia automática». Sería falso. Sitio: 3.3, que ya reparte los textos de A6 según lo que quedó hecho.
- **T4. Baja.** `VaultStore.kt:785`: si `tellCostKept` falla con la bóveda ya abierta, sale `VAULT_NO_MEMORY`.
- **T5. Baja.** `vault/BackupCheck.kt:140-143`: un OOM en el `finally` sale como `Error`.
- **T6. Baja.** Al importar como bóveda nueva, un fallo que no sea de memoria con `importada = SI` da `VAULT_FAILED`, «No se pudo hacer. Inténtalo de nuevo.» (`AppContainer.kt:976`), y la bóveda se queda en la lista. Repetir crea otra. No he encontrado un camino normal que lo provoque.

## Los siete puntos «Para el director»

1. **`CryptoTest`: se acepta.** El plan se equivocaba: el test llevaba la frase literal. La nueva es la aprobada.
2. **`confirmMaster`: se acepta.** El texto es cierto y está en la lista de `masterUnlockErrorText`. Solo lo usa borrar una bóveda (`AppContainer.kt:847`).
3. **Sitios que aún dejan salir OOM: se reparten.** El plan no los nombra hoy en ninguna tarea; el director tiene que escribirlos.

| Sitio | Dónde va |
|---|---|
| Lectura en `addAttachment` | Esta tarea (A3) |
| `openAttachment` (`VaultStore.kt:1583`; `VaultAttachments.kt:112` relanza) | 3.19 |
| Ficha del contacto (`ContactDetailScreen.kt:87-95`). El autor no lista `ContactAddScreen.kt:169`, `:173` y `:242`: `attempt` solo captura `Exception` (`ContactsScreen.kt:108`) | 3.20 |
| Cifrar, firmar y abrir texto o archivo (`PkActionsScreen.kt:441`, `:766`, `:822`, `:930`), tampoco listados, en lo que `PK_NOW_NOT` no cubra | 3.20 |
| Copia de antes de importar elegida a mano (`ImportScreen.kt:403-406` relanza) | 3.13 bis |
| `exportBackup` manual | No cierra; el texto genérico basta |

4. **`GUARDADO` con la sesión vieja: se acepta con condición.** El plan lo permite hasta la 3.13. La condición (no publicar entre las dos) debe quedar como puerta escrita, no solo como frase. La 3.13 añade B2 y B3.
5. **Copia automática ya hecha: se acepta.** El nuevo texto habría sido falso. Queda el matiz T3.
6. **`borraLaClave` por defecto: se acepta con A1.** Reconoce `ByteArray`, `Pair` y `ConClave`, que cubren las llamadas de la bóveda y `combine` de SLIP-39. Un tipo que no conoce lo ignora en silencio (T2).
7. **OOM que llega como `IllegalStateException`: se acepta como límite, no es regresión.** Sitio: 3.13, con los hilos de la 3.12.
   - La prueba del autor no representa un móvil: `FallaAlVolver` ejecuta el bloque y **después** lanza (`OutOfMemoryForTests.kt:26-31`). Un despachador real fallaría antes de ejecutar. Qué ocurre entonces no lo sé: no hay evidencia.
   - Consecuencia si ocurre con el archivo ya escrito: `storeSaveErrorText` diría «No se pudo guardar», que sería falso.
   - Mitigación en la 3.13: con `Escrito.SI`, cualquier `Exception` que no sea cancelación da `GUARDADO`. A4 se arregla ya.

## Pruebas

**Qué cambios no harían caer los tests nuevos:**
- quitar el apunte de `hecho` antes de volver (A1);
- un segundo OOM en `quedaCerrada` o `dropVault` (A2);
- quitar el motivo `LEFT_APP` de `quedaCerrada`;
- quitar `sinMemoria` de la lectura de la cabecera (`VaultStore.kt:1736`), el `catch` del `finally` de `importStream` (`:1759`) o el envoltorio de `checkMasterToDelete`;
- quitar la captura en `removed` (`AutoBackup.kt:1090`).

`ErrorCleanupSourceTest`: es cierto que no hacía falta cambiarlo. Recorre todo el código y no tiene lista de sitios. No ve limpiezas hechas con funciones que no conoce, como `dropVault` o `borrar`.

**Tests que faltan:**
- OOM en `switchTo` al deshacer: se espera el texto original y ninguna bóveda de más.
- OOM al leer el documento en `addAttachment`: se espera `SAVE_NO_MEMORY` y ningún archivo nuevo.
- `IllegalStateException` al volver de `save` con el archivo escrito, importando como nueva: se espera que la bóveda siga en la lista.

**Para ejecutar tras los arreglos,** desde `/home/user/clavero-parte-3`:
`./gradlew :app:testDebugUnitTest --no-daemon --max-workers=1`
Espero 0 fallos, con los 3 295 tests más los nuevos.

## Riesgos y decisiones pendientes del director

- Visto bueno a `CryptoTest` y a `MatrizDeGuardadoTest`, fuera de la lista aprobada.
- Escribir en el plan: `openAttachment` en la 3.19, contactos y PK en la 3.20, la copia elegida a mano en la 3.13 bis, y B2, B3, B4 y el punto 7 en la 3.13.
- Dejar escrita la puerta de no publicar entre la 3.2 y la 3.13.
- El autor reconoce que escribió los tests de los textos después del código. Se vieron en rojo quitando cada comportamiento.

**Sin comprobar:** el comportamiento de las corrutinas sin memoria en ART.

**Archivos y cambios:** ninguno. Diff revisado: `/home/user/clavero-parte-3/.superpowers/diff-3.2.txt`.

## Revisión experto-seguridad-cripto

No cambian formatos, primitivas ni costes. Las claves se borran en los caminos principales: `VaultStore.kt:606-621` (`commit`), `:777-782`, `:842-846`, `:936-938`, `:1622-1624` y `:1875-1886`. Quedan los huecos A1, T1 y T2. No sale ningún veredicto falso sobre firmas o tarjetas.

## Revisión Ingeniero Móvil Senior

`quedaCerrada` y `dropVault` corren en `NonCancellable`, y la cancelación se relanza. Quedan cierres de la app en A2, A3 y los sitios del punto 3.

## Revisión Doctor Rust PhD

No se toca Rust ni el puente JNI. Solo T2 afecta a un recurso nativo, y ya existía.

## Textos para el Abogado Digital (revisión final)

- `SAVE_NO_MEMORY`, `AUTO_BACKUP_NO_MEMORY`, `PK_NOW_NOT`, `KDF_OUT_OF_MEMORY` y las cuatro frases de `Sabido`.
- El choque entre el título y el texto de B3.
- Si «No se ha cambiado nada» es exacto en los casos de B4.
