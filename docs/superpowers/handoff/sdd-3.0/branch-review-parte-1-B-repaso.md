# Repaso de la ronda, parte 1, zona B

22-12-2026. Commits `1d39159e`, `5475049d`, `ddde1193` y `a977ef29`, en solo lectura. Rutas relativas a `app/src/main/java/app/seguridad/` si no se dice otra cosa.

**Veredicto: aprobado.** RBB-1 a RBB-6 y RA-2 están cerrados. Hay dos hallazgos nuevos, un Menor (RBB-7) y un Info (RBB-8), los dos de pocas líneas. No hay Críticos ni Importantes, así que no vuelve al director (R14-23). Si se arregla RBB-7 antes de `code-review`, su delta es solo `createLocked`.

## 1. Los hallazgos, uno por uno

| Id | Estado | Evidencia |
|---|---|---|
| RBB-1 | Cerrado | `ui/screens/SecurityToolsScreen.kt:316-327`: `CryptoFailure`, cancelación (se relanza), `Exception` y `OutOfMemoryError`. Los textos son fijos, todos con `isCurrent(run)`, y el `finally` borra el secreto. Comprobado por lectura |
| RBB-2 | Cerrado (opción A) | **Reproducción repetida:** con `beforeDecode` lanzando `INTERNO`, crear termina bien, el estado es `Unlocked` y el archivo existe. Sin la `.so`, crear da `INTERNO`, con `NoVault` y sin archivo: el estado y el disco coinciden. Queda RBB-7 |
| RBB-3 | Cerrado | **Reproducción repetida:** un adjunto sano sin núcleo da `NucleoException: INTERNO` (antes, «El adjunto está dañado…»). Uno con un bit cambiado sigue dando el texto de dañado |
| RBB-4 | Cerrado | `PwnedPasswords.times` solo llama al núcleo en el SHA-1, antes de la petición (`net/PwnedPasswords.kt:35`), así que «No se pudo comprobar.» es cierto. `End.FAILED_INSIDE` tiene su texto y ningún otro código distingue `End.FAILED` |
| RBB-5 y RA-2 | Cerrados | `Crypto.kt`, `KdfLock.kt` y `NucleoNativo.kt:124` (0 a 20). `Uso::Reemplazando` existe en `nucleo/src/jni.rs:556`. `NucleoTexts.kt:19-22` vuelve a ser cierto |
| RBB-6 | Cerrado | El README ya no pone puertas en un «PR de la parte 1». Gboard y copiar/cortar son puerta del PR de la 3.0, y abrir la bóveda lo es de la etiqueta. `CLAUDE.md` y el diseño dan FA0-10 por cerrada y dicen lo que no se ha medido |

## 2. RBB-2, opción A

- **No se pierde nada.** Los datos devueltos son el mismo objeto que se cifra (`vault/Vault.kt:394-405`). `withPlainVersions` no cambia una bóveda sin entradas (`vault/VaultLimits.kt:531`).
- **El orden es el mismo:** `sortedForShow` se aplica igual. `InternoTest` compara lo que se enseña con lo que contiene el archivo.
- **Los demás llamantes de `commit`** (`vault/VaultStore.kt:796`, `:965`, `:1143` y `:2002`) ya pasaban siempre los datos. Quitar la relectura no puede dejar cerrada una bóveda que antes se abría.
- **La clave:**
  - queda a cero con cualquier `Throwable` dentro de `createWithData`;
  - la cancelación no corta nada, porque todo `createLocked` va en `NonCancellable`;
  - si hay un bloqueo a mitad, la borra `opened`;
  - queda un tramo sin cubrir ante la falta de memoria: RBB-7.
- **`PlatformSourcesTest`** sigue protegiendo lo suyo. Exige el orden en `compute` y prohíbe `VaultCrypto.read(next`. Además, `read` ya no tiene valor por defecto, y eso lo obliga el compilador.
- **`CryptoInventarioTest`** sigue protegiendo lo suyo. `createWithData` está en la expresión que busca derivaciones, así que una llamada nueva fuera de `derive` lo haría fallar.

## 3. RBB-3: los llamantes

He buscado las dos funciones en `app/src/main` y la tabla del informe es correcta y completa:

- **`AttachmentStore.open`:** solo la llama `VaultStore.openAttachment`, y a esta solo `ui/screens/VaultAttachments.kt:94`. Acaba en «No se pudo guardar el adjunto.» y se borra el documento vacío.
- **`openRecord`:** tres sitios, todos dentro de `decryptFileFor`. Sigue `decryptReceivedFileToTemp`, que borra su carpeta con cualquier `Throwable`, y después `ui/screens/PkActionsScreen.kt:871`. Acaba en el texto genérico, sin el nombre del código.
- **En `crypto/pk`,** el núcleo solo entra por los dos `aead` de `FileMessage.kt`.

## 4. El remate

- **Las cinco filas** (contacto, borrar carpeta, las dos de «Entiendo que…» y subcarpetas) tienen un solo control, con papel, estado y 48 dp como mínimo.
- **Ningún toque dispara dos veces:** el control de dentro tiene `onClick` u `onCheckedChange` a `null`.
- **Ningún error se borra de más.** `error = null` y `result = null` se ejecutan con los mismos toques que antes.
- **`VaultOrganizeSourceTest`, de 2 a 1:** correcto. La nueva condición (`to = option` aparece una sola vez) lo hace más estricto: nada puede elegir sin borrar el rechazo.
- **Los ocho controles con el texto suelto** siguen abiertos y están escritos en `tarea-1.10-informe.md`, §5. No los cuento como nuevos.
- Repasado por lectura, sin TalkBack ni pantalla.

## 5. Los tests nuevos

- **`InternoTest` (7) prueba de verdad.** El fallo sale de la fachada real y hay controles con el núcleo sano. Comprueba la clave a cero, el estado, el disco y la carpeta temporal.
- **`LeakResultsTest`** prueba el comportamiento, con el texto exacto.
- **RBB-1 y la mitad de «¿Filtrada?» de RBB-4** solo tienen un test de código fuente. Fija el orden y los textos, pero no ejecuta el `ViewModel`. Es lo que pedía el encargo.
- **El de las filas** solo mira las cuatro líneas anteriores al control. Vale contra una regresión, pero no es exhaustivo.

## Hallazgos nuevos

### RBB-7 (Menor): sin memoria, la clave nueva puede quedar sin borrar entre crearla y abrir

- **Dónde:** `vault/VaultStore.kt:668` ordena los datos fuera de todo `try`. Además, el `catch` de `beforeCreate`, el de `commit` y el último de `createLocked` son de `Exception`, no de `Throwable`.
- **Escenario:** un `OutOfMemoryError` en ese tramo deja la clave en memoria. Si ocurre al guardar, el estado queda en `Locked` sin bóveda cargada.
- **Alcance:** muy improbable, porque la bóveda está vacía y las reservas son mínimas. No lo he reproducido. Los `catch` de `Exception` ya estaban antes de la ronda. Lo nuevo es la línea 668, aunque antes la relectura sí borraba la clave sin memoria.
- **Arreglo:** un solo `try` desde la línea 668 hasta el final, con `catch (e: Throwable)`, que borre la clave y vuelva a `NoVault` si no se llegó a guardar.

### RBB-8 (Info): dos KDoc seguidos en `LeakResults.End`

`health/LeakResults.kt:60-61`: solo cuenta el segundo, y la descripción general queda suelta. Arreglo: unirlos en uno.

## Comprobado

- **Ejecutado por mí:** la reproducción de RBB-2 y RBB-3, sin Gradle. Usa las clases que ya había compiladas en `jvm-check`, que contienen `createWithData`, y la `.so` de la JVM. Después he borrado la carpeta de prueba.
- **Leído de los resultados de `jvm-check` que ya había:** `InternoTest` 7, `PlatformSourcesTest` 62, `CryptoInventarioTest` 10 y `LeakResultsTest` 23, con 0 fallos.
- **No comprobado:** la suite de la app, `lintDebug` y `VaultOrganizeSourceTest`. Son del informe del implementador, y sus resultados ya no estaban en disco.
- **Fuera de este repaso:** `avisos.yml` y RA-3 a RA-5 (commit `645068e0`), que son de la zona A.

## Revisión experto-seguridad-cripto

Un fallo interno ya no se cuenta como dato dañado, y un dato manipulado sigue dando un único texto, sin decir qué comprobación falló (`vault/Attachments.kt:173-177`, `crypto/pk/FileMessage.kt:349-352`). No cambian formatos ni primitivas. De la clave solo queda RBB-7.

## Revisión Ingeniero Móvil Senior

Ningún `NucleoException` sale ya de `viewModelScope.launch` en «Cifrar texto», y la cancelación se relanza antes del `catch` general (`ui/screens/SecurityToolsScreen.kt:320-325`). El orden de los datos sigue en `compute`. Las filas siguen el patrón de RB-3.

## Revisión Doctor Rust PhD

`5475049d` no toca `nucleo/`. El `INTERNO` del puente llega con su código hasta la pantalla en los tres caminos repasados: texto, adjunto y archivo recibido.

## Textos para el Abogado Digital (revisión final)

La lista del informe de la ronda es completa y no añado ninguno. Su punto 3 merece una decisión expresa: «No se ha podido abrir. Comprueba que está completo.» sale ahora también con un fallo interno, y sugiere un problema del archivo que no existe.
