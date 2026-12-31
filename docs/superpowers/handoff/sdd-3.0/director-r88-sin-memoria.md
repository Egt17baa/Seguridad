# Ruling R88: lo que deja abierto la 3.2

## Veredicto: APROBADO CON CAMBIOS

La 3.2 se une tras una ronda corta en `AppContainer.kt` y `addAttachment` (C1 a C5). El resto queda repartido con texto para el plan. La 3.11 puede empezar en cuanto esté unido el *commit* de R87. Nada que preguntar al dueño. No hace falta el revisor adversarial.

Solo he leído. Rutas de código desde `/home/user/clavero-parte-3/app/src/main/java/app/seguridad/`. El plan es `/home/user/Seguridad/docs/superpowers/plans/2026-12-24-clavero-3.0-parte-3.md`.

---

## Decisiones

**R88-1. El añadido a A2 se acepta, con cinco cambios antes de unir la 3.2.**
- **C1. Un cambio de bóveda cortado se puede repetir.** `switchTo` solo vuelve sin hacer nada si `id` es `activeId` **y** es la que está a la vista (`_activeVault.value.id`). La que deja es `slot(_activeVault.value.id)`, no `slot(activeId)`. `quedaCerrada` también lo intenta dos veces.
  - Test, en los dos sentidos: con `activeId` ya cambiado y la otra a la vista (por reflexión, como `AppContainerVaultsTest.kt:1000`), repetir `switchTo` lo termina, y `lockEpoch` es mayor que antes.
- **C2. El hueco declarado.** En el `catch` de `newVaultLocked`, lo primero es cerrar la bóveda nueva, fuera del `withContext(NonCancellable)` y dentro de `alDeshacer`, con el motivo que ya calcula `quedaCerrada`. Lo que queda se acepta como límite L-3.2 (texto T-1).
  - Test: `FallaAlEntrar("newVaultLocked")` con la nueva ya abierta y la app abandonada. Queda `Locked` con `LEFT_APP`.
- **C3 (T6, aquí y no después).** Al importar como nueva con `importada != NO`, una `Exception` que no sea `CryptoFailure` ni cancelación, o un `OutOfMemoryError`, sale como `CryptoFailure` con `Sabido.GUARDADO` (`SI`) o `Sabido.NO_SE_SABE` (duda). Otro `Error` pasa tal cual.
  - `importarComoNuevaConElArchivoEscritoYOtroFalloSeQueda` (`AppContainerVaultsTest.kt:1041`) pasa a esperar `NO_SE_SABE`. Doy aquí el visto bueno a ese cambio.
- **C4 (nadie lo había listado).** `runMarked` recoge también `OutOfMemoryError` y da `KDF_NO_MEMORY_NOW`. Hoy cierra la app.
  - Test: `FallaAlEntrar("switchTo")` por `runVaultsAction`. Sale el texto y `vaultsBusy` vuelve a falso.
- **C5.** El arreglo de `addAttachment` (R88-5).

**R88-2. Visto bueno a los cinco tests fuera de la lista (R49.2, R62). Ninguno afloja nada.**
- `CryptoTest`: lleva el literal aprobado.
- `MatrizDeGuardadoTest`: antes miraba la clase; ahora, la frase exacta.
- `Foto.igual`: empareja la frase vieja entera con la nueva entera. Si hoy saliera la vieja, falla.
- `NucleoFuenteTest`: exige más (`borrar` con el `Soltar` de su prefijo, y dos contrapruebas).
- `CryptoInventarioTest`: la misma línea literal, con `borrar`.

Falta una fila en la tabla de la 3.13 (T-8) y una regla en la 3.12 (T-4).

**R88-3. Reparto.**

| Punto | Dónde va |
|---|---|
| B1, B2, B3, punto 7 | 3.13, reglas (T-5) |
| B4, los ajustes | 3.13, paso 3. **Se arregla:** se perdería en silencio una petición pendiente de A6 (T-7) |
| B4, el archivo dañado ya apartado | Límite con nombre: el archivo sigue entero con otro nombre. Al Abogado en la revisión final (T-7) |
| T3 | 3.3 (T-2) |
| T6 | 3.2, ahora (C3) |
| Copia de antes de importar elegida a mano | 3.13 bis (T-10). La automática ya recoge todo |
| `openAttachment` | 3.19 (T-14) |
| Ficha y alta de contacto; cifrar, firmar, comprobar y abrir | 3.20 (T-15) |
| `exportBackup` manual | Nada: no cierra, y basta el texto genérico |

**R88-4. La puerta se llama P-3.2** y se escribe en cinco sitios (T-1, T-3, T-9, T-16 y T-17). La levanta el director en la puerta 1. Sin guarda ejecutable: ya no se publica nada hasta la 3.0 entera.

**R88-5. `addAttachment` se arregla ahora, en la 3.2.** Se apuntan los bytes dentro del `withContext` y se borran en el `finally`, como ya hace `openAttachment`. Fila en `BorradosTest` y, si se puede observar, un test de cancelación al volver de leer.

**R88-6. El orden por título (`sortedForShow`).** Cierra lo que R87 dejó abierto.
- La 3.11 no lo porta. `Estado.orden` es siempre el orden del archivo.
- Hasta la 3.17 lo sigue poniendo Kotlin sobre la lista temporal, y Rust respeta el orden que recibe.
- La función la porta la **3.14**. La **3.15** la usa para los empates y la **3.17** la aplica al borrador antes de cada cambio.
- No hay diferencia nueva en la §2.2: las letras de un Unicode posterior ya están en la 8.

---

## Textos para el plan

**T-1. Tarea 3.2.**
- Tras el párrafo «**Crear se deshace como hoy, en los tres casos.**»:

> **Si no se puede volver a la de antes (R88).** `dropVault` lo intenta dos veces. Si la nueva sigue a la vista, la cierra y la deja en la lista: una carpeta que no está en ella la borra `pruneOrphans` al arrancar. La nueva se cierra antes de deshacer nada y fuera del bloque. **Límite L-3.2:** sin memoria ni para deshacer, queda en la lista una bóveda de más, cerrada, que se borra a mano. No se pierde ningún dato. Importar como nueva, con el archivo escrito o en la duda, da `GUARDADO` o `NO_SE_SABE`, nunca `VAULT_FAILED`.

- En «**Límite hasta la 3.13:** en la duda, `putBack`», la última frase pasa a ser: «No se publica nada entre las dos tareas (puerta P-3.2).»

**T-2. Tarea 3.3.** Tras «Un `Error` justo tras escribir (CR-6) no es de esta tarea»:

> **La copia automática ya escrita (R88, T3).** Desde que `copyTo` devuelve la copia, ningún fallo da `AUTO_BACKUP_NO_MEMORY` ni `AUTO_BACKUP_FAILED`. La copia queda en la lista de su carpeta, con su hora, y sale `AUTO_BACKUP_OLD_NOT_DELETED`, o su `_NO_RETRY` sin petición guardada. Sin apuntarla, A6 no la borraría. Si mientras se escribía cambió la maestra o se reemplazó la bóveda, como hoy. Test `conLaCopiaEscritaNuncaDiceQueNoHay`, con `OutOfMemoryError` y con otra excepción, fuera de `rotate`.

**T-3. Puerta del tramo 0.** Tras «**Puerta del tramo 0** (3.1 a 3.7):»:

> **Puerta P-3.2 (R88): entre la 3.2 y la 3.13 no se publica, no se etiqueta y no se da ningún APK para usarlo con datos de verdad.** Un cambio que se dijo guardado puede quedar pisado por el siguiente (B1), y en la duda se quitan los adjuntos (CR-6). La levanta el director en la puerta 1, con la 3.13 unida y `trasGuardadoElSiguienteCambioNoPisa`, `trasCambiarLaMaestraLaDeAntesNoVuelve` e `importarEnLaDudaNoTocaLosAdjuntos` en verde en la CI.

**T-4. Tarea 3.12, reglas.** Tras «- `cadaManejadorSeSuelta` admite una segunda excepción con nombre»:

> - `cadaManejadorSeSuelta` exige `borrar` también cuando el manejador nace dentro de `KdfLock.derive` (R88).

**T-5. Tarea 3.13, reglas.** Tras «- **Cambiar la maestra** termina en `Locked`, salvo si se sabe que no se escribió»:

> - **Manda `Escrito`, no el tipo del fallo (R88).** Con `SI`, cualquier fallo que no sea una cancelación da la columna `SI` de R3; con `NO_SE_SABE`, la de la duda; con `NO`, el texto de hoy. Las corrutinas pueden entregar la falta de memoria como `IllegalStateException`. Test: esa excepción al volver de `save` con el archivo escrito, en cada fila de R3. Límite: si fallan sin llegar al `catch`, la app se cierra con el archivo entero.
> - **Nada pisa lo que se dijo guardado (R88, B1).** `trasGuardadoElSiguienteCambioNoPisa`: un cambio y un adjunto, cada uno con un fallo tras escribir, y otro cambio después; al reabrir están todos y el adjunto se abre. `trasCambiarLaMaestraLaDeAntesNoVuelve`.
> - **La huella, también al importar (R88, B2).** Se desactiva si importar acaba en `GUARDADO` o en la duda, como en D-5 (CRY-A02); con `NO` no se toca. Lo dice `importada`, que pasa a `NO` al entrar en `importReplace`, antes de leer nada. Función pura, con el test `importarYaEscritaODudosaDesactivaLaHuella`.
> - **Importar de otra app, ya escrito (R88, B3).** Con `SI`, `applyImport` termina como importado, con sus cuentas, y se ofrece quitar el archivo exportado. En la duda, lo de hoy, y no se ofrece quitarlo: puede ser lo único que queda. Si además se bloqueó, `IMPORT_WIPED_WHILE_SAVING`, como hoy.

**T-6. Tarea 3.13, reglas.** Al final del punto «- `modifyData` calcula en Kotlin sobre la lista temporal y guarda con `reemplazarDatosTemporal`.»:

> La lista temporal se ordena en Kotlin con `sortedForShow` cada vez que se lee, como hoy (R88).

**T-7. Tarea 3.13, paso 3.** Añadir `settings/SettingsStore.kt` a «**Archivos:**». Tras el subpunto «  - **En la duda:** no se mueve ningún adjunto»:

>   - **Los ajustes vuelven (R88, B4).** `forgetAutoBackupCopiesForImport` prepara el `undo` antes de escribir y, si algo falla después de empezar, los devuelve ahí mismo. Test `losAjustesVuelvenSiFallanTrasEscribirse`: disco y memoria, con una petición de A6 pendiente. Límite: que falle también devolverlos.
>   - **Límite con nombre (R88, B4):** `COPY_NO_MEMORY` puede salir con el archivo dañado de antes ya apartado. Sigue entero, con otro nombre. Al Abogado en la revisión final.

**T-8. Tarea 3.13, tabla de tests.**
- Tras la fila «| `InternoTest:295` | Se abre |»:

> | `MatrizDeGuardadoTest`, sin memoria al escribir | `NO_SE_SABE` (desde la 3.2) | `SAVE_NO_MEMORY`. El archivo y la reapertura, igual; sigue abierta si no hubo bloqueo | Comprobado: no se escribió (R59) |

- Tras «Cualquier otro valor que cambie al programar vuelve al director.»:

> Los tests de la 3.2 que provocan la duda con un `OutOfMemoryError` inyectan `comparar` para seguir en la duda (R88).

**T-9. Puerta del tramo 1.** Tras «- El director, siempre (R49), con el canario, las medidas y esa revisión.»:

> - La puerta P-3.2 se levanta aquí, o se dice por qué no.

**T-10. Tarea 3.13 bis.** Tras «- **No se puede releer, o se corta:** se queda y se dice»:

> - **Sin memoria al hacer la de antes de importar (R88),** también en el documento elegido a mano (`copyToDocument`): `IMPORT_COPY_FAILED`, se borra el documento a medias y no se importa. Sin memoria al releer, vale el punto anterior.

**T-11. Tarea 3.11.** *Sustituye* al punto «- [ ] **Antes de empezar (R87):** quién porta el orden por título al abrir»:

> - [ ] **El orden por título (R88).** Esta tarea no lo porta. `Estado.orden` es el del archivo: abrir, importar y cambiar la maestra lo escriben como estaba, igual que la 2.1.2. `reemplazarDatosTemporal` guarda el orden que recibe, y si solo cambia el orden da `None`. Test `el_orden_recibido_se_conserva`. Hasta la 3.17, los tests que comparan otro cambio con el oráculo parten de una bóveda ya ordenada por título, y lo dicen.

**T-12. Tarea 3.14.** Tras «- Cada camino ordena lo de hoy: la lista y Favoritos,»:

> - **`orden_por_titulo` (R88),** en `orden.rs`: el `sortedForShow` de la 2.1.2 (`VaultData.kt:102`). Título en minúsculas sin idioma, como `lowercase()` (con sus casos especiales y los sustitutos sueltos), comparado por unidades UTF-16; los empates, por su sitio en `Estado.orden`. Devuelve otra lista de índices, con `reservar` y sin una ordenación que reserve. Las claves revelan el título: se borran. No es `clave_de_orden`. Diferencial contra el oráculo, con `İ`, `Σ` final, `ß` y títulos repetidos, y `sin_memoria_en_cada_reserva`.

**T-13. Tareas 3.15 y 3.17.**
- 3.15, tras «**Reglas de la búsqueda:** mira lo mismo que `SearchIndex`»:

> **Los empates (R88):** toda consulta que hoy los deja en el orden de la lista (Favoritos, Recientes y la papelera; en la 3.21, «Salud») parte de `orden_por_titulo`, no de `Estado.orden`. Test con títulos que solo difieren en mayúsculas o tildes y un archivo desordenado, contra el oráculo.

- 3.17, tras «El encargo lleva una tabla con cada `que` de `sesionCambiar`»:

> **El orden (R88).** `sesionCambiar` y, en la 3.19, `adjuntoNuevoSellar` ponen el borrador en `orden_por_titulo` **antes** de aplicar el cambio, y después no lo vuelven a ordenar: así salen el mismo JSON y los mismos empates al recortar que en la 2.1.2. Cambiar la maestra no ordena. El diferencial incluye archivos desordenados y versiones con la misma fecha al borde del tope. `sortedForShow` queda solo para la lista temporal y se borra con ella.

**T-14. Tarea 3.19.** Tras «**Reglas:** el formato v1 (nonce, AES-256-GCM, AAD con el id) no cambia.»:

> **Sin memoria al abrir un adjunto (R88),** o al escribir el documento: `PK_NOW_NOT`, nunca `ATTACHMENT_DAMAGED` ni un cierre. Se borran el documento a medias y los bytes en claro. Test `sinMemoriaAlAbrirElAdjuntoNoDiceDanado`.

**T-15. Tarea 3.20.** Tras «**Reglas:** la semilla se crea en Rust y no cruza:»:

> **Sin memoria (R88).** Ningún `OutOfMemoryError` sale de la ficha, el alta, `attempt` ni `PkActionsScreen.kt`: sale `PK_NOW_NOT`, salvo que el almacén ya dé su texto. La ficha, también si le llega como `CryptoFailure(PK_NOW_NOT)`, **no** dice que la tarjeta no se puede leer, porque ese texto invita a borrar el contacto: estado propio, sin «Marcar como verificado». El alta, sin veredicto y sin poder guardar. Comprobar una firma, sin veredicto. La salida a medias se borra, como hoy. Un test por pantalla.

**T-16. §8.3.** Tras «Todas las de tramo, y además:», primer elemento: «P-3.2, levantada;».

**T-17. `/home/user/Seguridad/docs/agents/CURRENT.md`.**
- Al final de «- **En curso:** la 3.0, el núcleo nuevo en Rust.»: «**Puerta P-3.2 (R88):** entre la 3.2 y la 3.13, ningún APK para usarlo con datos de verdad.»
- En «- **Importar copias v2 y v3 (R87,», la última frase pasa a ser: «El orden por título (`sortedForShow`), en la 3.14, la 3.15 y la 3.17 (R88).»

**Para `progress.md`:**

> **Ruling R88 (31-12-2026):** la 3.2 se une con C1 a C5. Se acepta que `dropVault` deje en la lista, cerrada, una bóveda que no puede deshacer (límite L-3.2). `switchTo` se puede repetir si se cortó a mitad. `runMarked` ya no deja salir la falta de memoria. Importar como nueva no dice «Inténtalo de nuevo» con el archivo escrito. `addAttachment` borra lo leído si se cancela. Visto bueno a cinco tests fuera de la lista de R62. Reparto: T3 a la 3.3; B1 a B4 y el punto 7 a la 3.13; la copia elegida a mano a la 3.13 bis; `openAttachment` a la 3.19; contactos y acciones a la 3.20. Puerta P-3.2. El orden por título lo porta la 3.14, y lo usan la 3.15 y la 3.17; cierra lo abierto en R87.

---

## Motivos

- **El motivo del autor es cierto.** `pruneOrphans` borra al arrancar las carpetas que no están en la lista (`vault/VaultRegistry.kt:158-169`).
- **C1.** `activeId = id` (`AppContainer.kt:600`) va antes que `_activeVault.value` (`:613`).
  - Si falla en medio, el segundo intento sale en `:592` sin hacer nada. «Elegir» esa bóveda tampoco hace nada (`ui/screens/VaultPickerScreen.kt:251-259`) y `destroyActive` da falso (`:802`), hasta reiniciar.
  - En el otro sentido, `:593` y `:611` suman la época de una bóveda que no era la mostrada. `lockEpoch` puede bajar, contra lo que promete `:569-570`.
  - Los tests actuales de volver a la de antes hacen fallar solo la entrada (`AppContainerVaultsTest.kt:955, 975`).
- **C2.** Si falla la entrada de `:753`, la nueva puede quedar abierta, y con ella se salta el bloqueo por salir de la app de `:750`.
- **C3.** `:984-985` da `VAULT_FAILED`, «No se pudo hacer. Inténtalo de nuevo.» (`vault/VaultsTexts.kt:80`). Repetir crea otra.
- **C4.** `:976-988` solo captura `Exception`, y un `Error` llega al manejador del hilo (`:99-101`).
- **B1.** `opened` pone `vault = v` y `dek = key` antes de `_state` (`vault/VaultStore.kt:643-660`). En `changeMaster`, `vault = next` va después de `save` (`:1636-1638`).
- **B4.** `settings/SettingsStore.kt:143-144`: escribe y después crea el `undo`. En `write`, el disco va antes que la memoria (`:165-166`).
- **T3.** Fuera del `try` de `rotate` (`vault/AutoBackup.kt:943-949`), un fallo llega a `:976-978`: sale sin hora y sin apuntar la copia.
- **Copia elegida a mano.** `ui/screens/ImportScreen.kt:403-406` borra y relanza el `Error`. La automática lo recoge (`vault/AutoBackup.kt:859-868`).
- **Ficha de contacto.** Cualquier `Exception` lleva a «Puedes borrarlo» (`ui/screens/ContactDetailScreen.kt:92-93, 114-115`).
- **R88-5.** `vault/VaultStore.kt:1567` pierde los bytes si se cancela al volver. El patrón bueno está en `:1604-1610`. Es la función que ya tocó A3, y la 3.19 queda lejos.
- **R88-6.** En el oráculo (`app/src/test/java/app/seguridad/oraculo/vault/`):
  - `modifyData` calcula sobre lo ordenado y escribe el resultado sin reordenar (`VaultStore.kt:931-939`).
  - Abrir con la huella escribe el orden leído y ordena solo lo que enseña (`:773`).
  - Cambiar la maestra vuelve a leer el archivo y sella ese orden (`Vault.kt:646-651`). Por eso no basta con ordenar la sesión al abrir: rompería los «bytes idénticos» que pide la 3.11.
  - El orden decide también empates a la vista: `vault/EntryQuery.kt:216, 221` y `ui/screens/TrashScreen.kt:71` ordenan sin desempate.
  - La 3.14 ya hace las tablas de minúsculas y va antes que la 3.15 y la 3.17 (§5 del plan).

---

## Condiciones

1. **Autor de la 3.2, antes de unir:** C1 a C5, cada test visto en rojo, y la salida de las pruebas en su informe. No se toca nada más.
2. **Revisor:** solo ese diff, con atención a `switchTo` (la puerta `active()` y `lockEpoch`).
3. **Quien orquesta, antes de unir,** desde `/home/user/clavero-parte-3`:
   - `./gradlew -p jvm-check test --no-daemon --max-workers=1`
   - `./gradlew :app:testDebugUnitTest --no-daemon --max-workers=1`

   Espero 0 fallos, con los 3 295 tests más los nuevos. La batería entera no se ha pasado aún con los arreglos. Si cae `LeaveDuringNewVaultTest`, `ActiveGateTest`, `LastVaultTest` o `RedTeam20VaultsTest`, C1 vuelve a mí.
4. **Quien orquesta, al unir:** pega T-1 a T-17 y la entrada del registro. T-11, T-12 y T-13, antes del encargo de la 3.11.
5. **La 3.11** empieza con el *commit* de R87 (`pasar_a_version_4`) unido.
6. **Abogado Digital, revisión final:** el límite de B4 y el uso de `KDF_NO_MEMORY_NOW` en «Bóvedas» y de `PK_NOW_NOT` en los adjuntos. No hay textos nuevos.

## Lo que no he podido comprobar

- No se ha ejecutado nada: ni tests, ni ART, ni emulador. Los fallos de C1 a C4 los he visto leyendo, no reproducidos.
- Cómo se comportan las corrutinas sin memoria en un móvil.
- Si `contactCard()` o `cardFingerprint` llegan a lanzar `PK_NOW_NOT`. T-15 cubre los dos casos.
- Si hoy alguien crea un manejador dentro de `KdfLock.derive` sin `borrar`. Lo dirá T-4.
- Los búferes internos de la lectura del adjunto si falla a mitad: que lo mire la 3.19.
- Que `lowercase()` de Android y las tablas de la 3.14 coincidan en todo. El diferencial de T-12 lo mira solo en la JVM.

**Revisión experto-seguridad-cripto:** no cambian primitivas, claves ni formatos. C2 cierra una bóveda que podía quedar abierta tras salir de la app, B2 desactiva la huella de una bóveda sustituida y R88-5 borra un adjunto en claro.
**Revisión Ingeniero Móvil Senior:** C1 y C4 quitan un estado sin salida hasta reiniciar y un cierre de la app en «Bóvedas».
**Revisión Doctor Rust PhD:** sin `unsafe` nuevo. `orden_por_titulo` usa reservas falibles y borra sus claves.
