# 2.1.2: `security-review` de la rama

**Alcance:** `git diff 0a08629...HEAD` en la rama `ccr-0aa27f95-u038cd`, hasta `99c4ffb` (59 commits). Solo lo que introduce la rama y solo lo que está en commit.

**Método:** la skill `security-review`. El paso 1 (búsqueda) no dejó ningún candidato con confianza de 8 o más, así que el paso 2 (un filtro de falsos positivos por candidato) no tuvo nada que filtrar. Lectura del código; no se ejecutó nada.

**Modelo de amenaza:** un atacante con el móvil desbloqueado después de que la bóveda se bloquee; otra app en el mismo móvil, también un proveedor de documentos hostil; quien mire la pantalla o las capturas; un archivo, una copia, un QR o una tarjeta de contacto preparados; la red hasta Have I Been Pwned; la CI con etiquetas preparadas.

## Resultado

**Ninguno.** No hay ninguna vulnerabilidad nueva de severidad alta o media con confianza de 8 o más.

## Qué se ha revisado y por qué no queda nada

### SAF y copias (V-1 y R-19)
Archivos: `SafBackupTarget.kt` y `BackupFolder.kt`.
- `documentOfTree` solo acepta un URI con:
  - el esquema exacto `content`;
  - la autoridad del árbol;
  - la forma `/document/<id>` o `/tree/<id>/document/<id>`.
- Después se usa la cadena comprobada (`Uri.parse(checked)`) y no el objeto `Uri` del proveedor.
- Un `file:` o una autoridad ajena lanzan `FileNotFoundException` sin escribir nada.
- En `rename`, un URI que no pasa la comprobación no se guarda. Solo se borra el documento anterior, que ya estaba comprobado.
- `open` usa el URI del permiso que coincide (`folderGrant`), no la grafía que guarda la configuración.
- `releaseFolder` solo suelta permisos de la misma carpeta (`sameFolder`). Además, `releaseIfUnused` comprueba antes `folderInUse`.

Conclusión: el cambio cierra el camino de un proveedor hostil hacia los archivos propios y no abre ninguno nuevo.

### Época del bloqueo y cambio de bóveda (C-1, R-1 a R-4, B1-1 y B1-2)
Archivos: `VaultStore.kt`, `AppContainer.kt`, `MainActivity.kt`, `Trash.kt` y las pantallas.
- Las acciones que modifican la bóveda pasan a recibir `sinceLock`, la época del toque.
- `openAttachment` borra lo descifrado si hubo un bloqueo durante el descifrado.
- `completeUpgrade(since)` ya no tiene la variante sin época.
- `destroy` no se corta a medias y no borra si la bóveda ya no está activa. `destroyActive` comprueba bajo `switching` que la bóveda sigue siendo la activa.
- `newVault` bloquea la bóveda nueva si se salió de la app mientras se creaba (el contador `leaves`).

Todo esto estrecha las comprobaciones; no se quita ninguna.

### Portapapeles y copia en dos pasos (R-7)
Archivos: `ClipboardNotice.kt` y `TwoStepCopy.kt`. Se añade la generación de la bóveda a la comprobación de la época. Es más estricto.

### QR (R-9 y C-4)
- `QrHandoff.claim` y `clearUnclaimed`: un texto que ninguna pantalla recogió se borra al salir del inspector, y `take`, `clear` y `appLeft` funcionan igual que antes.
- `LinkSignals.mapLabel` y `normalizeLabel` conservan ZWNJ y ZWJ, de modo que «ban‍co.es» ya no se lee como «banco.es» y la señal PUNYCODE salta.
- `MergePlan.markJoiners` y `FormHelpers` muestran el host con `plainReportText`.

### Contactos (R-24, R-25, B2-2 y B2-3)
Archivos: `Contacts.kt` y `ContactsView.kt`.
- `NameIsMine` hace que una tarjeta con mi nombre y otras claves no se trate nunca como nueva: solo se guarda como contacto nuevo, con aviso.
- `contactNameKey` usa `compareKey`, en NFKC, sin invisibles y en minúsculas.
- `suggestedNewName` no propone el nombre repetido.
- Las claves públicas se comparan con `contentEquals`, que es adecuado porque no son secretas.

### Importadores (C-3, R-21 a R-23 y R-26)
- `folderWithinCap` limita el nombre de carpeta en todos los lectores.
- En `BitwardenJson.fieldName`, el nombre se usa solo como texto de las notas. Si no está bien formado se devuelve tal cual, pero no se interpreta.
- En `Slip39`, un `groupIndex >= groupCount` se rechaza.
- En `EntryForm.loadFields`, un campo guardado como `HIDDEN` no rellena un campo visible de la plantilla.
- En `BackupCheck.attachmentNotInCopy`, el nombre del adjunto se muestra con `plainReportText` y cortado a 120 unidades.

No hay deserialización de tipos nueva.

### Fotos y otros datos en memoria (R-12 y R-15)
- `Jpeg` y `Png` limitan el número de piezas.
- `PhotoCleanScreen` y `RedactScreen` borran el búfer leído.
- `CipherSessions.DecryptedReady` pasa a la sesión, y su `toString` no muestra el nombre.
- En `CodesSession`, una escritura fallida no reaparece después de borrar.
- `BiometricVault.clear` guarda con `commit` antes de que la clave desaparezca.

### Registro de bóvedas (R-17)
`VaultRegistry.pruneOrphans` cumple estas condiciones:
- solo actúa si `vaults.json` se leyó entero;
- solo borra carpetas con nombre de id dentro de `files/vaults/`;
- corre bajo `changingVaults`, igual que `newVault`.

El archivo está en el almacenamiento interno y no hay ninguna entrada que pueda controlar un atacante.

### Escritura atómica (R-18)
`AtomicFile` borra el temporal si falla la escritura.

### KdfLock (R-10)
SLIP-0039 pasa a tomar el cerrojo. El orden de los cerrojos no cambia: el de la bóveda y después `KdfLock`, que SLIP-0039 toma solo.

### CI (R-29, R-30 y B2-1)
- En `check-tag-order.sh`:
  - la etiqueta se valida antes con `^v(0|[1-9][0-9]*)\.(…)\.(…)$`;
  - el bucle `for t in $earlier` solo recorre etiquetas que cumplen esa misma expresión, así que no hay inyección por nombres de etiqueta;
  - las variables `GITHUB_*` son de confianza.
- En `check-manifest.sh` con un `.aab`, se usan `unzip` y `zip` sobre un artefacto compilado por el propio trabajo, con rutas fijas y un `mktemp -d`.
- En `build-apk.yml`, los pasos nuevos solo restringen cuándo se firma.

No hay ningún camino de entrada no confiable.

## Observación sin severidad (por debajo del umbral, confianza 2)
En `SafBackupTarget.rename` (`app/src/main/java/app/seguridad/android/SafBackupTarget.kt:85-97`), si el proveedor devuelve un URI rechazado, se llama a `delete()` sobre el documento anterior. Ese documento ya se había comprobado con `documentOfTree` y es del mismo proveedor que custodia la carpeta, así que no da acceso a nada que el proveedor no controle ya. Es el límite A-4, documentado en el KDoc. No es una vulnerabilidad.

## Revisión experto-seguridad-cripto
- Sin cambios en las primitivas. En `crypto/Crypto.kt:374` solo se añade un comentario sobre `SecretKeySpec`.
- `Generator.kt:41-74`: solo cambia el KDoc de la entropía.
- `VaultStore.kt` (en `openAttachment`): el texto en claro se borra con `fill(0)` si cambia la época o se cancela.
- `KdfLock.kt:28-36`: SLIP-0039 queda dentro del cerrojo y no hay riesgo de bloqueo mutuo, porque SLIP-0039 solo toma ese cerrojo.

## Revisión Ingeniero Móvil Senior
- SAF: `SafBackupTarget.kt:37-49` y `:85-97`, más `BackupFolder.kt:60-84`. Se usan solo URI `content:` de la autoridad del árbol, a partir de la cadena comprobada.
- Ciclo de vida:
  - `QrInspectScreen.kt` (`DisposableEffect`) respeta `isChangingConfigurations`;
  - `MainActivity.kt:146` pasa por `container.lockOnLeave()`;
  - `OtpQrScreen` oculta el QR en `ON_STOP`.
- Sin componentes exportados nuevos, sin permisos nuevos y sin *intents* nuevos (según el diff del manifiesto y de `check-manifest.sh`).

## Textos para el Abogado Digital (revisión final)
Esta revisión no añade textos. Los textos nuevos del rango que tienen que ver con la seguridad son:
- `IMPORT_COPY_MASTER_CHANGED` (`imports/ImportTexts.kt`);
- el aviso de `CardCheck.NameIsMine` (`vault/ContactsView.kt`, «Esta tarjeta lleva tu nombre»).

Los dos ya están en el plan.
