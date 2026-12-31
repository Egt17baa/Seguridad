---
paths:
  - "app/src/*/java/app/seguridad/imports/**"
  - "app/src/*/java/app/seguridad/ui/**/Import*"
  - "app/src/test/resources/**/import/**"
  - "scripts/import-fixtures/**"
---

# Importar de otra app

**Skills:** `experto-seguridad-cripto`: todo lo que llega en un archivo es hostil. `desarrollo-movil-senior` si cambia la pantalla.

## Decisiones vigentes (1.4.0)

- **(e) Sin exportaciones reales (dueño, 4-11-2026):** los archivos de prueba son sintéticos, escritos desde la documentación pública; los cifrados, con un generador independiente en Python (`scripts/import-fixtures/gen_encrypted.py`). El dueño prueba con sus apps después de publicar; lo que falle va a la versión siguiente. Lo que falta confirmar está en «Pendiente de confirmar» de `sdd-1.4.0/task-10-report.md`.
- **Mostrar sin suplantar (R9, R10):** los títulos, usuarios y URL se guardan tal cual; al mostrarlos en listas, cabeceras y el informe de importar se quitan los controles, las marcas de dirección y los invisibles (`plainReportText`), en cualquier entrada.
- **JSON (R11a, R11c, R11b):** antes de analizarlo se estima el tamaño del árbol (con el crecimiento de las listas y los mapas) y se rechaza por encima de 48 MiB (`JSON_MAX_TREE_BYTES`); `readImport` va fuera del hilo principal y un `OutOfMemoryError` solo se captura ahí, como última defensa.
- **Contraseña de una exportación (fin de R13a):** se pide; una equivocada se puede volver a escribir y nada se reintenta solo.
- **Lo que cabe (R12, R14):** como mucho 20 000 elementos por archivo, contando los que no entran; la bóveda resultante tiene que caber en una copia (adjuntos + 2 ≤ `BACKUP_MAX_ENTRIES`, y el tamaño codificado exacto).
- **Un plan de importar viejo no se aplica (R16):** el plan se hace sobre una instantánea (entradas y revisión) tomada bajo el mutex, y se rechaza si la bóveda cambió; un fallo al guardar da un texto fijo.
- **Pantalla de importar (R17, R37):** confirmada la importación, salir de la pantalla no la corta. Un bloqueo antes de empezar a guardar la cancela (durante la copia, la copia se rechaza; entre la copia y el guardado, `applyImport` da `Stale`): no se importa nada y la copia, si se hizo, se queda. Un guardado ya empezado termina. El resultado no se enseña después del bloqueo; con la carpeta de la copia automática sin permiso sale su error y no se pasa al diálogo (sin copia no se importa).
- **Etiquetas (R18):** como mucho 100 etiquetas nuevas por importación (`IMPORT_MAX_NEW_TAGS`); la vista previa enseña 20 y «y N más».
- **Formatos (R19, R21, R22):** Bitwarden: su CSV, su JSON en claro y «Protegida con contraseña»; «Cuenta restringida» y el `.zip` tienen su texto. Una página HTML se reconoce antes de leerla y nunca se muestra; el TXT de Aegis entra como lista de `otpauth://`; Google Authenticator tiene un texto de ayuda; el CSV de Edge se lee con y sin la columna de notas.
- **Argon2id de Bitwarden (R23)** (en la 3.0 manda «Solo primitivas estándar» de `CLAUDE.md`: Bouncy Castle solo sigue donde aún no se ha migrado; no se añade ni se devuelve)**:** su propia llamada a Bouncy Castle, porque la sal es un SHA-256 de 32 bytes (`Crypto.argon2id` pide 16), con el mismo `checkSane` antes.
- **«Pendiente de confirmar» (R25):** la lista de lo que solo confirma una exportación real vive en `sdd-1.4.0/task-10-report.md`; el código y `import/README.txt` apuntan ahí.
- **Aegis (R24):** solo se prueba la primera ranura de contraseña (una derivación por intento).
- **URI del CSV de Bitwarden (R26, R27):** la celda `login_uri` se parte solo por una coma seguida de un esquema con `://`; la primera es la URL y las demás van a las notas.
- **Duplicados (R34, R36; RT-1 y RT-2):** el título y el usuario se comparan con `compareKey` (lo que enseña `plainReportText`, en NFC y con los espacios seguidos como uno): el título sin distinguir mayúsculas y el usuario distinguiéndolas. El host de la URL lo lee `parseLink`, como un navegador (`\` cierra la autoridad en un enlace web). Lo guardado no cambia. Sustituye a «sin espacios al principio ni al final» del diseño, que tiene su nota de corrección. La fila de un duplicado enseña el usuario y el host que traería «Reemplazar» (`duplicateSubline`).
- **Etiqueta del nombre (R35):** «Nombre (p. ej. «Correo» o «Cartera»)», sin nombres de productos.
- **«Reemplazar» (R58, R63):** conserva el título y el usuario de la bóveda cuando sus claves coinciden (son lo que la hizo duplicado); cambia el 2FA de la bóveda por el del archivo, secreto incluido, y el anterior solo queda en la copia de antes de importar (README P-9).
- **Lo mismo en todo lo que se importa (R64):** las carpetas se leen con `compareKey`, el emisor y la cuenta de un 2FA se quedan los de la bóveda si su clave coincide, y una URL que no enseña nada es «sin URL».
- **Bloqueo durante la copia (R66):** `confirm` y `copyTo` apuntan la época del bloqueo al empezar a guardar, y `applyImport` da `Stale` si cambió, aunque la bóveda se haya abierto otra vez; la copia se queda.
- **2FA de un acceso (R67, R71):** un 2FA del archivo cuyo secreto ya está en cualquier entrada de la bóveda, también un acceso, es duplicado; si es de otro tipo no se puede reemplazar: su fila solo ofrece «Saltar» y «Conservar los dos», y no cuenta como reemplazo ni gasta etiquetas.
- **«Sin cifrar» (R33):** la pantalla de importar y la oferta de quitar el archivo dicen que el archivo exportado está sin cifrar solo si se exportó sin contraseña (`IMPORT_NOT_PROTECTED`, `IMPORT_REMOVE_EXPLAIN`, fijados en `ImportTextsTest`); el README, la ficha y las notas dicen lo mismo.
