---
paths:
  - "app/src/main/java/app/seguridad/*.kt"
  - "app/src/*/java/app/seguridad/{ui,android,tools,core,net}/**"
  - "app/src/main/AndroidManifest.xml"
  - "app/src/main/res/**"
  - ".maestro/**"
  - "app/src/main/assets/**"
  - "app/src/test/java/app/seguridad/*.kt"
---

# Android, Compose y herramientas

**Skills:** `experto-seguridad-cripto` (`SKILL.md`), siempre que haya código; `desarrollo-movil-senior` de Ingeniero Móvil Senior; `seguridad-criptografia-movil` si se toca Keystore, la huella, el portapapeles, los *intents* o los permisos. En las revisiones, `auditoria-seguridad-movil`.

## Decisiones vigentes de la 2.1 y de la 1.4.x

- **Búsqueda, filtros y posición de la lista (F-4):** en `EntryListViewModel`, nunca en estado guardado; se borran al bloquear.
- **Selectores de archivos (M-2, `core/PickerPlaces.kt`):** en disco, solo el sitio de las copias de la bóveda, de Limpiar foto y Tachar y del texto cifrado guardado; lo demás, solo en memoria con la bóveda abierta.
- **Texto mínimo (M-3):** los avisos, los errores, las confirmaciones y lo que no protege cada herramienta quedan a la vista, nunca bajo «Más información».
- **Navegación y giro:** cada pantalla solo se quita a sí misma y si está arriba (`backOnce`, F-1); `MainActivity` declara `configChanges` para el giro y el tamaño (F-5).
- **Dueño, 24-11-2026:** «Transparente», solo desde Android 14 y sin toques al fondo de pantalla; sin difuminado de ese fondo; la barra flotante no lleva contenido debajo; las filtradas de «Salud», solo en memoria hasta bloquear.

## Decisiones vigentes de la 2.0

- **Logo y aspecto (dueño, 12-11-2026):** logo nuevo que no se parece a ninguna marca ni app (sin escudo, candado ni cerradura), «Cristal», seis paletas y «Personalizado» (tarea 5 bis, con el visto bueno del Abogado en `sdd-2.0/abogado-2.0-cristal.md`). El icono cambiable (`activity-alias`) sigue fuera hasta que lo apruebe el dueño, y antes de publicar el icono el dueño busca anterioridades del logo y de la marca (O-C1, fila 15).
- **Wifi (dueño, 14-11-2026):** `T:WPA2` se lee como WPA; `T:WPA3` y `T:SAE` se rechazan para la bóveda. Guía corta de novedades al actualizar (14-11-2026).
- **B-2 (dueño, 21-11-2026):** `android:taskAffinity=""` solo en `MainActivity`; es la única diferencia aceptada del manifiesto frente a la 1.4.3 (además de `versionName` y, en el APK firmado, el `versionCode` de la CI); `check-manifest.sh` la exige.
- **B-1:** la navegación nunca ve el *intent* de arranque (`MainActivity` lo sustituye antes de `setContent`).
- **B-4 (Ruling):** «Copiar contraseña» tras «Copiar usuario» sale en pantalla dividida o ventana flotante; a pantalla completa salir bloquea y no sale. La opción (b) se descarta en la 2.0.

## Decisiones vigentes de la 1.4.0

- **(g) Pruebas en el móvil (dueño, 8-11-2026):** el dueño usa su plugin «Android qa libre» (Mobile MCP y Maestro) en su ordenador, con el emulador de Android Studio o el móvil por USB, no en el contenedor de la nube (sin `/dev/kvm` ni emulador). Claude prepara como flujos de Maestro en `.maestro/` las pruebas del README que se puedan automatizar: hecho (`93b3f71`), 25 flujos sin ejecutar aquí; `.maestro/README.md` dice cuáles borran datos, cómo se ejecutan y qué queda a mano.
- **SLIP-0039 (R4)** (en la 3.0 manda «Solo primitivas estándar» de `CLAUDE.md`: Bouncy Castle solo sigue donde aún no se ha migrado; no se añade ni se devuelve)**:** la lista desde `assets`, PBKDF2 de Bouncy Castle, exponente de iteraciones de 0 a 8, y al recomponer secretos de hasta 64 bytes.
- **Mostrar sin suplantar (R9, R10):** los títulos, usuarios y URL se guardan tal cual; al mostrarlos en listas, cabeceras y el informe de importar se quitan los controles, las marcas de dirección y los invisibles (`plainReportText`), en cualquier entrada.
- **`BiometricVault` (tarea 1):** todas sus operaciones van en `KeyOpsQueue`, sobre un dispatcher de un solo hilo, cada una entera (activar: de crear la clave a `doFinal` y las preferencias, con el diálogo dentro); `disable` es `suspend` y sus seis llamadas lo esperan; un `disable` cancela la activación en curso. La fila no es reentrante.

## Decisiones vigentes de la 1.3.x

- **Nombre de salida de Limpiar foto:** `copia-de-foto.<ext>`, y no `foto-limpia`, porque «limpio» es una palabra prohibida. Tachar sigue con `imagen-tachada.<ext>`.
- **Estado que sobrevive al giro:** la imagen y los recuadros de Tachar, la copia de Limpiar foto, el PIN, los códigos, las respuestas, el diálogo de A6, el texto pendiente del QR y el formulario de una entrada viven en un ViewModel o en `AppContainer`, **nunca** en `rememberSaveable` ni en un `Bundle` si son secretos o imágenes. Se pierden si Android cierra la app, y eso se acepta.
- **«PIN y códigos»:** el PIN, los códigos y las respuestas se borran:
  - al volver atrás;
  - con cualquier bloqueo de la bóveda mientras la app está en otra ventana o en otra app;
  - al bloquear la bóveda con la app en primer plano;
  - con el bloqueo por inactividad, solo si la pantalla no se ha usado durante `max(bloqueo, 60 s)`;
  - al volver después de ese tiempo fuera.

  Los sitios y las preguntas se conservan.
- **Huella (A11):** se guarda la hora más alta vista. La huella pide la maestra si el reloj va más de 5 min por detrás. Un desbloqueo con la maestra baja esa marca, pero una importación solo la baja después de guardar la bóveda.
- **Portapapeles en Android 8 a 12 (A14):** retirado en la 3.0, que pide Android 13 (R34-2). La copia se marca siempre como dato sensible.
- **Enlaces en el QR (lote MN):** un enlace con datos de usuario (`usuario@` o `usuario:clave@`) se trata como secreto: se borra al salir de la app y al bloquear.
- **Prueba de palabras prohibidas:** `SourceTextsTest` revisa todas las cadenas de `app/src/main/java`, no solo `ToolTexts.kt`.
- **Zoom en «Tachar»:** un segundo dedo antes de que el primero se mueva es zoom, y una cancelación del sistema no deja ningún bloque.
- **Huella (CRY-A02):** se desactiva solo cuando su clave no autentica la bóveda (`StaleBiometricKey`, con el texto `FINGERPRINT_STALE`, que dice «Puede deberse a» un cambio de la maestra, una copia importada o datos dañados, porque AES-GCM no distingue esos casos). Crear la bóveda y borrarla desactivan la huella antes; cambiar la maestra e importar una copia, justo después de guardar. Una clave que autentica pero cuyas entradas no se decodifican conserva la huella; desde la 2.0 (R-7 del Abogado) dice `FINGERPRINT_DATA_UNREADABLE` en lugar del error de siempre. Con un archivo que dice su versión (2 o 3), primero van la regla de los 7 días y la del reloj (A11), antes de usar la clave, como en la 1.3.0. Sin versión, primero la clave, que es la que dice qué versión es.
- **TOTP (CRY-B02):** fuera de 6 a 8 dígitos, de 10 a 120 s o de SHA1, SHA256 y SHA512, el código se rechaza, no se cambia. El editor y el Inspector de QR lo dicen, y el Inspector no ofrece «Añadir a la bóveda». La lista dice «2FA no admitido» y la ficha explica por qué. Solo un parámetro que falta toma el valor por defecto.
- **Cada subida de `targetSdk`:** se repite en el móvil «¿Filtrada?» y «Comprobar filtraciones» con red. La segunda validación TLS de CRY-B01 no recibe el OCSP grapado ni las SCT de la extensión TLS, y podría rechazar de más si Android llega a exigir Certificate Transparency (N-04).
