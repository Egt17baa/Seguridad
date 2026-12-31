---
paths:
  - "app/src/*/java/app/seguridad/{vault,crypto,health,settings}/**"
  - "app/src/*/java/app/seguridad/android/Biometric*"
  - "app/src/test/java/app/seguridad/{nucleo,redteam}/**"
  - "nucleo/src/{boveda,formato,prim,pk}/**"
  - "app/src/test/resources/{seguridad,formatos,vectors,criptopanel,emudhra}/**"
---

# Bóveda, claves, formatos y copias

**Skills:** `experto-seguridad-cripto` (`SKILL.md` y `references/cripto-moderna.md`) y `seguridad-criptografia-movil` de Ingeniero Móvil Senior si se toca Keystore, StrongBox o la huella. Cambiar una primitiva, un parámetro, una clave o un formato pide la decisión del director y la revisión de `security-ffi-reviewer`.

## Decisiones vigentes de la 2.0

- **Formato v4 sin vuelta atrás:** el primer desbloqueo con la maestra pasa la bóveda a v4; antes, si hay copia automática, `seguridad-antes-de-2-0-…sgbak` en su carpeta, y si no, «Exportar una copia antes» o «Seguir sin copia». La 1.4.3 no abre la bóveda nueva ni sus copias (`BackupV3Test.aCopyOfAV4IsRefusedByThe143Reader`). Mientras se hace esa copia, un guardado se rechaza con `UPGRADE_COPYING` y las copias automáticas esperan a que acabe (CR-2). La subida espera esa copia como mucho 120 s y después pregunta, con `UPGRADE_AUTO_COPY_NOT_DONE` (D-1); la copia sigue y, si acaba tarde, no se anuncia como la de la subida.
- **Nombre de la bóveda cifrado (dueño, 12-11-2026, opción A):** va dentro de ella; antes de abrirla, «Bóveda N» y su color; `vaults.json` no guarda nombres. Hasta 10 bóvedas, una abierta a la vez.
- **Copias con calendario (dueño, 13-11-2026, D-3):** se saltan si la bóveda no cambió desde la última de esa carpeta; hasta 3 carpetas por bóveda; A6 por bóveda y por carpeta.
- **Bóveda vacía (dueño, 17-11-2026, RT-22):** con otra bóveda con archivo, la vacía solo se puede borrar; crear o importar otra pide abrir antes una propia (`canAddVault`, `VAULT_NEW_NEEDS_OPEN`).
- **Etiqueta de una copia (dueño, 19-11-2026):** solo 32 hex ASCII en minúsculas; otra cosa es `COPY_DAMAGED`, y `newVaultTag` no depende de la configuración regional.
- **Entradas hostiles (decisión (a) aplicada a las copias, Rulings de RT-21 y RT-25):** el análisis de la copia va antes de decodificarla (`COPY_LIST_MAX` 10 000, `COPY_TREE_MAX_BYTES` 262 MiB) con el tope de etiquetas sobrantes; la falta de memoria es la última defensa, fuera del hilo principal y sin decir «Contraseña incorrecta» (`LIST_NO_MEMORY`, `COPY_NO_MEMORY`, `VAULT_NO_MEMORY`, `IMPORT_NO_MEMORY`). La densidad del JSON compacto (1,28×) se publica tal cual y es un riesgo con nombre (fila 62).
- **«Comprobar una copia» comprueba lo que «Importar» sellaría (R5 de la 1.4.0, ampliada por el Ruling del director en el cierre de la ronda 2 del ataque, fila 61):** `readAsImported` y `checkCopyData`, en el mismo orden.
- **La fecha del último cambio de contraseña se congela (CR-1):** `frozenPasswordMark`; no cuenta en el tope de 64 KiB de una entrada (E-1).
- **Borrar una bóveda (CR-7, A-1 y B-3):** pide su maestra y su nombre, la comprueba sin abrirla y olvida antes su huella (`forget` con `commit`); sus copias siguen en su carpeta.
- **Adjuntos:** como mucho 1 998 por bóveda, contando la papelera (lo que cabe en una copia, `ATTACHMENTS_COUNT_WOULD_PASS`); una bóveda de la 1.4.3 con más sigue sin poder copiarse (riesgo con nombre, fila 104).
- **Abogado final (dueño, 21-11-2026):** R-7 sí: tras la huella, unos datos que autentican y no se decodifican dicen `FINGERPRINT_DATA_UNREADABLE` en lugar de «Contraseña incorrecta o datos dañados», y la huella se conserva (CRY-A02 solo cambia en ese texto). La descripción completa de la ficha es la corta del anexo A (3 927 de 4 000 caracteres en la 2.0; 3 948 en la 2.1; `PublishedTextsTest.theFullPlayDescriptionFits`); la larga queda en la ficha como «Versión larga (no cabe en Play)».

## Decisiones vigentes de la 1.4.0

- **(h) Maestra nueva en *leet* o en ancho completo (dueño, 8-11-2026, RT-3):** amplía CRY-A01. Una maestra nueva que es una sola palabra conocida en *leet* (0→o, 3→e, 4/@→a, 5/$→s, 7/+→t, 8→b, 6/9→g, 1/!/| como i o l; cifras y símbolos solo alrededor) o en letras de ancho completo (NFKC) se rechaza con `MASTER_TOO_WEAK`, sin cambiar el texto. Solo una maestra nueva.
- **Comprobar una copia (R5, R6):** comparte con «Importar copia» sus comprobaciones (`checkCopyEntries`, `attachmentInCopy`), en el mismo orden; llama a `store.touch()` como «Importar copia», que puede subir la marca del reloj (A11), y sus textos no dicen que no toque nada.
- **A6 y las copias de antes de importar (R15):** A6 también borra las copias de antes de importar que la app tiene apuntadas en la carpeta; sus textos y la política lo dicen. La copia guardada con el diálogo no está en la lista y no se borra.
- **Un solo cerrojo de derivación (R38, R40):** `crypto/KdfLock` hace que nunca corran dos derivaciones a la vez en todo el proceso: las Argon2id de `VaultStore`, «Comprobar una copia», «Importar de otra app» con contraseña, «Cifrar texto» y la clave de «Cifrar archivo» (no el cifrado del flujo). Una derivación cancelada suelta el cerrojo cuando termina por dentro.
- **`BiometricVault` (tarea 1):** todas sus operaciones van en `KeyOpsQueue`, sobre un dispatcher de un solo hilo, cada una entera (activar: de crear la clave a `doFinal` y las preferencias, con el diálogo dentro); `disable` es `suspend` y sus seis llamadas lo esperan; un `disable` cancela la activación en curso. La fila no es reentrante.

## Decisiones vigentes de la 1.3.x

- **Huella (A11):** se guarda la hora más alta vista. La huella pide la maestra si el reloj va más de 5 min por detrás. Un desbloqueo con la maestra baja esa marca, pero una importación solo la baja después de guardar la bóveda.
- **Importar (A8):** si la copia tiene un Argon2id más débil, se vuelve a envolver con el máximo, eje por eje, entre el de la copia y el del perfil (también el paralelismo). Nunca se baja el coste. Volver a envolver en un desbloqueo normal cuando el perfil cuesta más es lo previsto.
- **Copias tras cambiar la maestra (A6):** la petición de reemplazo se guarda en `Settings.autoBackupReplacePending`, con la lista de destinos de ese momento (`autoBackupReplaceTargets`). Primero se hace la copia nueva y después se borran solo las de la lista propia. La petición sigue hasta borrar todos los destinos; cada fallo distinto se avisa una vez. «Se volverá a intentar en la próxima copia.» solo aparece donde hay un reintento real. Una bóveda nueva siempre olvida la lista anterior.
- **Nombres de archivo (A16b):** se cortan por puntos de código, con un máximo de 255 bytes al escribir y guardar. Al leer se siguen aceptando hasta 1024 bytes (`MAX_FILE_NAME_BYTES`). Un nombre recibido se corta a 120 puntos de código.
- **Contraseñas (F5):** `PasswordUse.EXISTING` acepta lo que aceptaba Bouncy Castle 1.80 para abrir lo de antes; `PasswordUse.NEW` rechaza el texto que no es Unicode válido (`PASSWORD_NOT_TEXT`).
- **«Importar copia»** deja elegir cualquier archivo y mira su cabecera antes de pedir la contraseña (`mayBeVaultImport`).
- **Un archivo restaurado se guarda con el tipo de su extensión** (`restoredFileMime`): imagen salvo SVG, vídeo, audio, texto plano y PDF; lo demás, `application/octet-stream`.
- **CriptoPanel (dueño):** Clavero deja de leer `CP1:`, `.cpenc` y `criptopanel-vault`, y el nombre sale de la interfaz. Lo de CriptoPanel recibe el mismo error que cualquier dato que no es de Clavero. El dueño no tenía ninguna bóveda en CriptoPanel.
- **Maestra nueva (CRY-A01, dueño):** solo al crear la bóveda y al cambiar la maestra. Abrir la bóveda, la huella e importar una copia no cambian (la contraseña de una copia sigue pidiendo solo 10 caracteres). Una maestra nueva necesita:
  - 10 caracteres contados de las dos maneras: unidades UTF-16 y puntos de código en NFC sin caracteres de formato (Cf);
  - una estimación de 50 bits o más (`WEAK_BITS`, la de «Salud»), que se mide de esas dos maneras y se queda con la menor;
  - que no sea una sola palabra conocida: su núcleo (en NFKC, en minúsculas, sin acentos y solo letras) no está en la lista común de «Salud» ni en las listas EFF, BIP-39 en inglés y BIP-39 en español, y tampoco lo está la palabra escrita en *leet* con cifras y símbolos alrededor (decisión (h) de la 1.4.0, `isKnownWordInLeet`, con un tope de 128 puntos de código). Así, «P4ssw0rd2024!» y «ｐａｓｓｗｏｒｄ12345» se rechazan, con el mismo `MASTER_TOO_WEAK`.

  Es una estimación: «Barcelona1» y dos palabras juntas pasan. Las listas se leen una vez por proceso, fuera del hilo principal, y `checkAssets` falla si falta alguna en el APK.
- **Huella (CRY-A02):** se desactiva solo cuando su clave no autentica la bóveda (`StaleBiometricKey`, con el texto `FINGERPRINT_STALE`, que dice «Puede deberse a» un cambio de la maestra, una copia importada o datos dañados, porque AES-GCM no distingue esos casos). Crear la bóveda y borrarla desactivan la huella antes; cambiar la maestra e importar una copia, justo después de guardar. Una clave que autentica pero cuyas entradas no se decodifican conserva la huella; desde la 2.0 (R-7 del Abogado) dice `FINGERPRINT_DATA_UNREADABLE` en lugar del error de siempre. Con un archivo que dice su versión (2 o 3), primero van la regla de los 7 días y la del reloj (A11), antes de usar la clave, como en la 1.3.0. Sin versión, primero la clave, que es la que dice qué versión es.
- **Un archivo que esta versión no abre** (otro formato, o una versión 1, 4…): la huella no se ofrece ni prueba la clave (`BiometricRefusal.UNSUPPORTED`, sin aviso), y la maestra dice «No es una bóveda compatible» en lugar de «Contraseña incorrecta».
- **TOTP (CRY-B02):** fuera de 6 a 8 dígitos, de 10 a 120 s o de SHA1, SHA256 y SHA512, el código se rechaza, no se cambia. El editor y el Inspector de QR lo dicen, y el Inspector no ofrece «Añadir a la bóveda». La lista dice «2FA no admitido» y la ficha explica por qué. Solo un parámetro que falta toma el valor por defecto.
- **RT-11 (R50), decidido (dueño, 10-11-2026):** opción B, la que recomendó Claude. La regla de la maestra nueva no lee más sustituciones (`(`, `<`, `©`, `§`, `°`, `#`) ni letras parecidas («ı», versalitas); queda como límite documentado en el KDoc de `newMasterProblem`, con ejemplos. Las contraseñas de prueba siguen en `docs/superpowers/handoff/sdd-1.4.0/redteam-second-recheck.md`, RT-11.
