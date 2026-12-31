# Tarea 3.3: revisión

**Veredicto: se une con arreglos.**
- No hay nada crítico ni alto.
- Las frases de `INTERNO` son ciertas en todos los puntos de fallo que he recorrido.
- T3 está bien resuelto dentro de `attempt`, pero no en el paso que guarda la lista en los ajustes (M-1).
- Dos ramas nuevas que protegen la lista de copias no las mira ningún test (M-2).

Solo he leído; no he ejecutado nada. Commit `1ccca80c`. Rutas de código desde `/home/user/clavero-parte-3/app/src/main/java/app/seguridad/`, y de tests desde `/home/user/clavero-parte-3/app/src/test/java/app/seguridad/`.

## Defectos comprobados (leyendo el código)

### M-1. Media. Si falta memoria al apuntar la copia, queda sin apuntar y la app se cierra
- **Dónde:** `AppContainer.kt:1141` (`recordAutoBackup`) y `:1156` (`recordImportCopy`) solo recogen `Exception`. `vault/AutoBackup.kt:1038` llama a `onResult` fuera de todo `try`.
- **Condición:** la copia ya está en la carpeta y salta un `OutOfMemoryError` en `settings.update`. Ese paso convierte todos los ajustes a JSON (`settings/SettingsStore.kt:165`), así que aquí sí se reserva memoria.
- **Qué pasa:** el error sale de `attempt` y llega al manejador del hilo (`AppContainer.kt:103-105`), que cierra la app. La copia queda entera y fuera de la lista.
- **Por qué importa:** es la consecuencia que T3 quería evitar («Sin apuntarla, A6 no la borraría»). Además rompe el contrato «must not throw» de `AutoBackup.kt:371` y `:377`.
- Es anterior a esta tarea. El plan no lo asigna a ninguna otra: no nombra estas funciones.
- **Mitigación mínima:** tratar ahí `OutOfMemoryError` como el disco lleno, también en `recordA6` (`:1176`). Test con `AppContainer` y `settingsIo` que falle tras escribir la copia. Con esto se cierra también la duda (a).

### M-2. Media (cobertura). Dos ramas nuevas sin test
- **`trasEscribirla`, `AutoBackup.kt:934-937`** (bóveda reemplazada o maestra cambiada). Ningún test llega a ellas:
  - En `conLaCopiaEscritaDeLaMaestraDeAntesOLaBovedaDeAntesComoHoy` (`vault/AutoBackupTest.kt:1021`), con `importa = true` se va por `:968-969`, que no lee los ajustes. El fallo inyectado no llega a saltar y ese caso ya pasaba antes del cambio.
  - Con `importa = false`, el fallo lo absorbe `targetOr` en `:1103`, y tampoco se entra en `trasEscribirla`.
  - Si se borran esas cuatro líneas, no cae ningún test. Sin la primera, una copia de la bóveda reemplazada se apuntaría como de la nueva (CADENAS-3).
- **`targetOr` en `:1033`.** `sinPoderLeerLosAjustesLaCopiaEscritaSeApunta` usa `replaceOldCopies()` con la bóveda abierta, es decir `announce = false`, y la condición se corta antes. En los casos con petición guardada, el fallo solo salta una vez. Volver a `target(uri)` no haría caer nada.
- **Mitigación mínima:**
  - un fallo que salte tras `copyTo`, y que cambie ahí la generación o la maestra;
  - los ajustes ilegibles durante todo el intento, con petición guardada;
  - afirmar en cada caso que el fallo se alcanzó.

### B-1. Baja. `trasEscribirla` puede volver a lanzar o apuntar una copia ya borrada
- **Dónde:** `AutoBackup.kt:935-936` vuelve a llamar a `oldPassword`, que lista y borra otra vez en la carpeta. Se ejecuta dentro del `catch`, sin red.
- **Condición 1:** la maestra cambió durante la escritura y la carpeta lanza un `Error` que no es de memoria. `removed` lo relanza (`:1129`) las dos veces, y ahora sale de `attempt`. Antes lo recogía el `catch (e: Throwable)`. Es una regresión respecto a «Never closes the app» (`:1014`).
- **Condición 2:** el primer `removed` borró la copia y después falló algo (`:1097-1099`). El segundo no la encuentra en la lista y devuelve `false` (`:1125`). Se apunta como existente y con hora una copia que ya no está, contra O-3.
- Los dos caminos están en el código. Que algo los dispare es muy improbable.
- **Mitigación mínima:** que `trasEscribirla` no toque la carpeta. Con la maestra cambiada, apuntarla directamente como la que no se pudo borrar.

### B-2. Baja. Puede decir «no se pudieron borrar las antiguas» cuando sí se borraron
- **Dónde:** `AutoBackup.kt:994` usa `target(uri)`, no `targetOr`, y va después de `rotate`.
- **Condición:** A6 con petición guardada, `rotate` ya borró las anteriores y falla esa lectura.
- El error va por el lado prudente. La petición sigue y la copia siguiente lo corrige.
- **Mitigación mínima:** `targetOr(uri, antes)` en `:994`.

### B-3. Baja, de la 3.2. Importar como bóveda nueva aún puede invitar a repetir con la bóveda ya escrita
- **Dónde:** `AppContainer.kt:791` deja pasar cualquier `CryptoFailure` tal cual.
- **Condición:** la importación ya se guardó y falta memoria en la segunda derivación, la de `store.unlock` (`:675`). Sale `KDF_NO_MEMORY_NOW` («…inténtalo otra vez», `crypto/Crypto.kt:98`) o `KDF_OUT_OF_MEMORY`.
- No dice que la bóveda ya está en la lista. Repetir crea otra, que es lo que C3 de R88 quería evitar. No se pierde nada.
- `SAVE_NO_MEMORY` al guardar el nombre tiene el mismo problema, pero la pantalla siempre pasa `name = ""` (`ui/screens/VaultPickerScreen.kt:408`).
- **Mitigación mínima:** con `escrita != NO`, dar `escrita.sabido.frase` también para esos textos. `VAULT_NO_MEMORY` se queda: ya dice que la bóveda sigue guardada.

### Detalles menores
1. **`internoSinEmpezar` no hace nada hoy** (`vault/VaultStore.kt:2131`, usado en `:1705` y `:1751`). Antes de `replace` no hay ninguna llamada al núcleo: `Backup.kt` usa `MessageDigest`, y en `vault/` solo `Vault.kt` llama a `Nucleo`. Dentro de `replace` ya responde `conImportada`. Quitarlo no haría caer ningún test. O se le pone uno, con `beforeCopyRead` lanzando `INTERNO`, o se quita.
2. **KDoc sin actualizar** en `VaultStore.kt`: `:1071`, `:1627` y `:1791` solo hablan de la falta de memoria, no del fallo del núcleo.
3. **Falta un caso de test:** importar como nueva con un `INTERNO` en la duda (`NO_SE_SABE`). Leyéndolo sale bien: el almacén ya da la frase y `loQueSeSabe` la deja pasar.
4. **El informe del autor dice que «apuntarla no pide memoria».** Es cierto para `copia.written = written`. No lo es para construir el resultado (`:939-944`) ni para guardarlo (M-1).
5. **Para la 3.3 bis:** su regla «si no era A6 y no había ninguna copia de más, no se avisa» tiene que valer también en `trasEscribirla`. Hoy avisa aunque la copia sea la primera.

## Vectores teóricos
- **`antes` se lee antes que la generación** (`AutoBackup.kt:930` frente a `:956`).
  - Hace falta que una importación acabe justo entre las dos líneas y que después fallen las lecturas de los ajustes de `:973` y `:939`.
  - Entonces la lista de la bóveda de antes se apuntaría a la nueva, y una rotación o A6 podría borrar esas copias.
  - Se cierra leyendo `store.generation` antes que `antes`.
- **Con el núcleo de hoy, `GUARDADO` y `NO_SE_SABE` por un `INTERNO` casi no se dan.** Tras escribir ya no se llama al núcleo, salvo al abrir la recién importada como nueva. Los tests lo fuerzan. Cobrará sentido cuando las escrituras pasen por Rust.

## Lo comprobado, por punto del encargo

**1. Frases.**

| Operación | Antes de escribir | Durante la escritura | Escrito |
|---|---|---|---|
| Guardar (`VaultStore.kt:1080`, `:1107`) | `NADA_CAMBIADO` | `NO_SE_SABE` | `GUARDADO` |
| Cambiar la maestra (`:1630`, `:1641`) | igual | igual | igual |
| Importar una copia (`:1801`, `:1876-1886`) | igual | `NO_SE_SABE`; `NO` si es de disco o permiso | `GUARDADO` |
| Importar de otra app (`imports/ImportFlow.kt:61`, `:76`) | `COPIA_HECHA_SIN_IMPORTAR` | `NO_SE_SABE` | `GUARDADO` |
| Importar como nueva (`AppContainer.kt:788`) | `NADA_CAMBIADO`, y se deshace | `NO_SE_SABE`, se queda | `GUARDADO` |

- `COPIA_HECHA_SIN_IMPORTAR` solo sale tras `CopyResult.Saved`: con el nombre definitivo en la automática y con el documento cerrado en la manual (`ui/screens/ImportScreen.kt:393`).
- Otras excepciones tras escribir siguen dando un texto genérico, por ejemplo «No se pudo importar la copia» (`ui/screens/VaultBackup.kt:204`). Es de la 3.13 («Manda `Escrito`»), con la puerta P-3.2.
- He mirado las pantallas que llaman al almacén. Cada una hace un solo guardado por acción, así que «No se ha cambiado nada» no tapa un paso anterior ya guardado.

**2. Copia automática.**
- Tras `:966`, los fallos dentro del `try` dejan la copia apuntada y con hora. Las excepciones son M-1 y B-1.
- Cancelación del ámbito: `ensureActive` (`:1010`) sale sin apuntar. Solo pasa al borrar la bóveda, y es correcto.
- Maestra cambiada y bóveda reemplazada, en el camino normal: como antes.
- Dos copias seguidas: van bajo `lock`, y la segunda parte de la lista que dejó la primera.

**3. Estado, claves y cancelación.**
- Los `catch` nuevos van por fuera de los borrados: `:1098-1101`, `:1647-1649`, `:1847-1850` y `:1899-1911` siguen igual.
- Solo se convierte `NucleoException`; ninguna `CancellationException` cambia de tipo.
- `targetOr` recoge cualquier `Exception`, pero `targets()` no es `suspend`, así que no se traga una cancelación real.
- `markUsed` y «Comprobar una copia» ya recogían cualquier `Exception`. Que ahora les llegue `CryptoFailure` no cambia lo que enseñan (`vault/BackupCheckSession.kt:119`).

**4. Casos del plan.** Están los cinco tests pedidos, `conLaCopiaEscritaNuncaDiceQueNoHay` y `nucleoInternoSoloEnSusSitios`. Los huecos son M-2 y los detalles 1 y 3.

## Las tres dudas

**a) La copia de antes de importar, sin memoria al apuntarla (`AutoBackup.kt:849`).**
- **La 3.13 bis no lo cubre.** Su línea 1364 habla de quedarse sin memoria «al hacer» la copia y de borrar «el documento a medias». Aquí la copia está entera.
- **Hoy «No se pudo hacer la copia» es falso.** Además, con varias carpetas, `copyBeforeAny` (`:809-814`) prueba la siguiente. Si esa va bien, se importa y la primera copia queda suelta sin decirlo.
- **Propuesta: arreglarlo en la ronda de esta tarea.** Es el mismo archivo y la misma causa que M-1.
  - Que `recordImportCopy` recoja la falta de memoria.
  - Que los tres `catch` interiores (`:841`, `:852` y `:864`) usen `esDeLaCarpeta`.
- **No hace falta ningún texto.** Queda como con el disco lleno, que ya está decidido en `:853`: la copia vale, sale `Saved` y la importación sigue.
- Si el director prefiere no importar, el texto existente y cierto es `Sabido.COPIA_HECHA_SIN_IMPORTAR.frase`.
- Si no entra ahora, su sitio es la 3.3 bis, que ya toca `AutoBackup.kt` y va antes que la 3.13 bis.
- Test: el fallo al apuntar, con una y con dos carpetas.

**b) Un fallo dentro de `copyTo`, con el nombre ya puesto.**
- **Dónde puede pasar:**
  - al leer `temp.id` o crear el `BackupEntry` (`:1216`, `:1221`);
  - si el proveedor renombra y luego falla. `discard` usa entonces la dirección de antes, que puede no existir ya.
- **Consecuencia:** una copia entera, cifrada, que no se rota y que A6 no borra. Si después cambia la maestra, se sigue abriendo con la anterior.
- **No queda en silencio.** Al terminar A6, `rotate` cuenta por su nombre exacto las copias sin apuntar (`:1338-1341`). El aviso dice que queda una, que puede abrirse con una contraseña anterior y que se borre a mano (`:202-227`). Si nunca se pide A6, no se dice nada.
- **Opinión:** severidad Baja, aceptable como límite con nombre. Es de la misma clase que el A-4 ya aceptado (`android/SafBackupTarget.kt:82-85`). No conviene borrarla por el nombre: rompería la regla de borrar solo por id. La 3.13 bis relee antes de renombrar, así que ni lo agrava ni lo cierra.

**c) Crear y abrir, con el texto genérico. Ninguno engaña.**
- **Abrir con la maestra:** «No se pudo abrir la bóveda» (`ui/screens/VaultScreen.kt:491`). Es cierto. `NucleoException` no es `CryptoFailure`, así que no se dice «Contraseña incorrecta».
- **Abrir con la huella:** `BIOMETRIC_UNLOCK_FAILED`, y la huella no se desactiva. Eso solo lo hace `StaleBiometricKey`.
- **Crear la primera:** el núcleo falla en la derivación (`VaultStore.kt:693`), antes de apartar o escribir nada. «No se pudo crear la bóveda. Inténtalo de nuevo.» es cierto. Si algo fallara tras escribir, el estado pasa a `Locked` y esa pantalla desaparece con su texto.
- **Bóveda nueva:** `VAULT_FAILED`, y `dropVault` la deshace. Queda el límite L-3.2, ya aceptado.
- **Opinión:** dejarlos como están.

## Lo que solo se sabe ejecutando
- `./gradlew :app:testDebugUnitTest --tests '*AutoBackup*' --tests '*InternoTest' --tests '*AppContainer*' --no-daemon --max-workers=1`: espero 0 fallos.
- Los mismos tests quitando `AutoBackup.kt:934-937`, luego `internoSinEmpezar`, y luego cambiando `targetOr` por `target` en `:1033`. Espero que sigan en verde, lo que confirmaría M-2 y el detalle 1.
- Cómo se comporta en ART y con un proveedor de carpetas de verdad: sin comprobar.

## Revisión experto-seguridad-cripto
- No cambian formatos, primitivas, nonces, claves ni borrados.
- Los textos son fijos y se comparan contra listas cerradas (`VaultStore.kt:2079`, `ImportFlow.kt:76`). No sale nada de la excepción.
- Un `INTERNO` no se dice nunca como datos dañados ni como contraseña incorrecta.
- Riesgo que queda: copias con la maestra anterior sin apuntar, por M-1 y por las dudas (a) y (b).

## Revisión Ingeniero Móvil Senior
- La cancelación y los bloqueos se respetan.
- M-1 es un cierre de la app en segundo plano por falta de memoria, y B-1 abre otro muy improbable.

## Revisión Doctor Rust PhD
No aplica: el diff no toca Rust ni el puente.

## Textos para el Abogado Digital (revisión final)
Ningún texto nuevo. Son `NUCLEO_INTERNO` y las cuatro frases de `Sabido`, ahora juntas. Que mire «Lo que has cambiado sí está guardado» cuando lo que se ha hecho es importar una bóveda nueva.

## Decisiones pendientes para el director
1. M-1 y la duda (a): ¿en esta ronda, como propongo, o en la 3.3 bis?
2. Duda (b): aceptarla como límite con nombre.
3. B-3: ¿se arregla ahora o va a la 3.13?
