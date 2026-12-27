# Barrido de la plataforma (R82): ampliación a Android 17 (API 37.0 y 37.2)

Amplía el informe ya guardado en `975ce837` y usa sus identificadores (A-1, B-1, B-2, I-1 a I-5, filas 1 a 50). Tiene en cuenta R83 y no propone nada sobre las copias sin comprimir ni sobre la relectura (tarea 3.13 bis).

- **Rutas:** las del código son relativas a `/home/user/Seguridad/app/src/main/java/app/seguridad/`, en `5ed03616`.
- **Solo lectura:** no he cambiado, compilado ni ejecutado nada de la app. **Nada se ha ejecutado en Android 17.**
- **«Leído»:** visto en la documentación o en el código de AOSP, ramas `android17-release` (37.0) y `android17-qpr2-release` (37.2). Lo que está tras un interruptor de AOSP puede estar apagado en un móvil real.

## 1. Resumen

**No he encontrado ningún cambio de Android 17 que por sí solo haga perder datos.** Lo que sí cambia:

1. **El arreglo de A-1 de mi primer informe se queda corto. Lo corrijo aquí.** Mirar `EXTRA_LOADING` y `EXTRA_ERROR` no basta. Si la carpeta existe pero no se puede leer, Android 13 a 17 devuelve una lista **vacía sin ningún aviso**. Clavero entiende que las copias anteriores ya no están, las olvida y da A6 por terminado. No borra nada de más, pero las copias con la contraseña anterior siguen en la carpeta.
2. **Nuevo, A17-1 (Importante): el «portapapeles universal» de Android 17.2 también envía lo marcado como sensible.** Con esa función activada entre dispositivos vinculados, una contraseña copiada en Clavero puede pasar al otro. Hay una marca nueva en 37.2 para impedirlo y la app no la usa. No depende de `targetSdk`.
3. **Buenas noticias en 17:** B-1 y B-2 no ocurren, y los límites de memoria nuevos quedan muy lejos del Argon2id de Clavero (resuelve la duda de I-5).
4. **Para la parte 4 bis (`targetSdk` 37):** ninguna rotura segura. Hay una limitación probable (proxy en la red local) y varias cosas que probar.

| | Con riesgo real | Informativos |
|---|---|---|
| Todas las apps en Android 17 | 2 (A-1 corregido, A17-1) | 6 |
| Solo con `targetSdk` 37 | 1 (A17-2) | 5 |

**El peor sigue siendo A-1**: decide qué copias se dan por borradas.

## 2. Hallazgos por severidad

### 2.1 Todas las apps en Android 17, sin subir `targetSdk`

#### A-1 (corregido) · Importante · la lista de la carpeta puede venir vacía sin aviso · Android 13 a 17

**Dónde:** `android/SafBackupTarget.kt:117` (`children`), `:109` (`delete`) y `vault/AutoBackup.kt`, `rotate` (desde la 1231).

**Qué supone:** que si la consulta no falla, la lista está completa.

**Qué dice la fuente:**
- El proveedor local lista con `FileUtils.listFilesOrEmpty`, que convierte un fallo de lectura en una lista vacía. No pone `EXTRA_LOADING` ni `EXTRA_ERROR`. Leído en las cinco versiones; en 17: [FileSystemProvider.java](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/core/java/com/android/internal/content/storage/FileSystemProvider.java).
- Si la carpeta ya no existe, sí lanza un error, y la app lo trata bien.
- En 37.2 el mismo proveedor aprende a cargar listas por partes con un cursor vacío y `EXTRA_LOADING` ([rama QPR2](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-qpr2-release/core/java/com/android/internal/content/storage/FileSystemProvider.java)). Hoy solo lo hace si quien llama tiene `MANAGE_DOCUMENTS`, así que **Clavero no lo recibe**. Indica hacia dónde va la plataforma.

**Qué le pasaría a una persona:** cambia la contraseña maestra, la tarjeta falla un momento al listar, y Clavero dice que las copias anteriores se han reemplazado. Siguen ahí y se abren con la contraseña de antes. Como la app las ha olvidado, no vuelve a intentar borrarlas.

**Estado:** el comportamiento de Android, leído; el efecto en la app, deducido del código y sin ejecutar.

**Arreglo mínimo, los tres puntos:**
1. En `children()`, `EXTRA_LOADING` o `EXTRA_ERROR` en el cursor es un `IOException`.
2. En `rotate`, si `newest.id` no está en `present`, la lista no es de fiar: fallo, no se olvida nada y la petición de A6 sigue pendiente.
3. En `delete(id)`, la línea `if (children().none { it.id == id }) return` da por borrado lo que no aparece. Debe distinguir «no está en una lista fiable» de «lista vacía o a medias».

**Cuidado:** un proveedor de la nube que tarde en enseñar la copia nueva dejaría la petición pendiente hasta la siguiente copia. Es el lado seguro.

**R83 no lo cubre:** la 3.13 bis relee la copia nueva, no comprueba la lista. Este código es de Android (SAF) y de la rotación. Si la parte 3 mueve `rotate`, la regla tiene que ir con ella.

#### A17-1 (nuevo) · Importante · el portapapeles universal envía lo sensible · Android 17.2

**Dónde:** `android/Clipboard.kt:55-57` (`copyMarked`, por donde pasa todo lo que copia la app).

**Qué supone:** que `EXTRA_IS_SENSITIVE` es toda la protección que la plataforma ofrece al copiar.

**Qué dice la fuente:**
- 37.2 añade [`ClipDescription.setExcludedFromRemoteClipboard`](https://developer.android.com/reference/android/content/ClipDescription), «whether this ClipData should be excluded from remote clipboard syncing», «Added in version 37.2».
- El emisor de AOSP solo deja fuera lo que lleva esa marca o lo que ya vino de otro dispositivo. `EXTRA_IS_SENSITIVE` **no lo detiene**: viaja como un dato más. Leído en [UniversalClipboardController.java](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-qpr2-release/services/companion/java/com/android/server/companion/datatransfer/continuity/universalclipboard/UniversalClipboardController.java) (`sendClip`) y en [OutgoingClipDataTransferManager.java](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-qpr2-release/services/companion/java/com/android/server/companion/datatransfer/continuity/universalclipboard/transfer/OutgoingClipDataTransferManager.java).
- Al vaciar el portapapeles no se manda ningún aviso (`sendClip(null)` vuelve sin enviar). El dispositivo que recibe programa su propio borrado a los 60 s, si tiene activo el borrado automático: [ClipboardService.java](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-qpr2-release/services/core/java/com/android/server/clipboard/ClipboardService.java).
- La sincronización entre dispositivos vinculados está «Disabled by default» ([CompanionDeviceManager.java](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-qpr2-release/core/java/android/companion/CompanionDeviceManager.java), `FLAG_UNIVERSAL_CLIPBOARD`).

**Qué le pasaría a una persona:** tiene un portátil o una tableta vinculados con la función activada, copia una contraseña o un 2FA, y el texto llega al otro dispositivo. El borrado que eligió en Ajustes no actúa allí.

**Severidad:** es Importante porque afecta a secretos en claro y el arreglo existe. La rebajan que hay que tener la función activada y que la app **ya lo avisa** (`tools/ToolTexts.kt:569-572` y `CLIPBOARD_CLEAR_HINT`, `:583`: «si compartes el portapapeles con otros dispositivos, allí puede quedarse»).

**Estado:** leído en AOSP y visto en el código de la app; sin ejecutar. No sé qué móviles lo traen encendido.

**Arreglo mínimo:** en `copyMarked`, `clip.description.setExcludedFromRemoteClipboard(true)` si el móvil es 37.2 o posterior, sin tocar `EXTRA_IS_SENSITIVE`.
- La comprobación es con `SDK_INT_FULL`, protegida por `SDK_INT >= 36`.
- Hace falta compilar contra 37.2, y `app/build.gradle.kts:23` dice `compileSdk = 37`. No he comprobado que AGP 9.5.3 admita la versión menor aquí.
- No hace falta `targetSdk` 37. Decisión del director si entra ahora o en la 4 bis.

#### Informativos

| Id | Qué cambia | Efecto en Clavero |
|---|---|---|
| I17-1 | **Papelera en el gestor de archivos** (`trashDocument`, 17). `deleteDocument` sigue borrando de verdad (leído, mismo `FileSystemProvider`) | A6 borra igual. Si la **persona** manda una copia a la papelera, sigue existiendo y A6 no la ve. Texto para el Abogado, §6 |
| I17-2 | **Límites de memoria por app** ([cambios para todas las apps](https://developer.android.com/about/versions/17/behavior-changes-all), [MemoryLimiter.md](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/services/core/java/com/android/server/am/MemoryLimiter.md)) | El ejemplo de AOSP está en gigas (1948 MB visible, 974 MB en segundo plano) y el máximo de Argon2id es 128 MiB (`crypto/Crypto.kt:214`). Sin riesgo práctico. Los valores de cada fabricante no se conocen |
| I17-3 | **zlib 1.3.0.1 → 1.3.2.1**, con compresión por hardware opcional (QAT) | Los bytes comprimidos pueden cambiar entre móviles. Apoya R83. En lo leído, `inflate.c` no cambia lo que acepta |
| I17-4 | **ICU 78.3 y Unicode 17** (16 lleva 76.1 y Unicode 16; 13 lleva 70.1 y Unicode 14) | Caracteres nuevos en `Normalizer` y `\p{…}`. Solo afecta a lo que se enseña y a la regla de una maestra **nueva**; nunca impide abrir. I-1, I-2 e I-4 siguen igual en 17 |
| I17-5 | **`ImageDecoder` de 37.2**: errores nuevos en el mapa de ganancia de Ultra HDR y modo aislado opcional (`setSandboxEnabled`) | `android/BoundedImageDecoder.kt:33` rechaza imágenes parciales, así que una Ultra HDR con ese mapa dañado se rechazaría. Falla cerrado (deducido). El modo aislado sería una mejora futura y no se usa |
| I17-6 | **El teclado se cierra** si cambian el tamaño de letra, el idioma, el modo noche o la densidad | Molestia menor. El giro está declarado en `MainActivity` |

**Hallazgos del primer informe en 17:** B-1 **no ocurre** (la hora del archivo viene en milisegundos, como en 14 a 16) y B-2 **no ocurre** (el codificador JPEG convierte los 10 bits). I-3 sigue igual. De I-5, lo de memoria queda resuelto; lo de red pasa a §2.2.

### 2.2 Solo con `targetSdk` 37 (parte 4 bis)

Fuente común: [cambios para apps que apuntan a Android 17](https://developer.android.com/about/versions/17/behavior-changes-17).

#### A17-2 · Bajo · «¿Filtrada?» detrás de un proxy de la red local

**Qué cambia:** con `targetSdk` 37, las conexiones a la red local se bloquean sin el permiso `ACCESS_LOCAL_NETWORK` ([guía](https://developer.android.com/privacy-and-security/local-network-permission)).

**Qué le pasaría a una persona:** si su wifi usa un proxy HTTP con dirección local, «¿Filtrada?» y «Comprobar filtraciones» dejarían de conectar y saldría el error de red.

**Estado:** deducido. La guía no habla de proxies.

**Arreglo mínimo:** probarlo y dejarlo como límite con nombre. **No** recomiendo pedir el permiso solo por esto.

#### Informativos

- **Certificate Transparency por defecto (N-04, `android/TrustedChain.kt`).**
  - La segunda validación no recibe las pruebas de TLS ni de OCSP. En Conscrypt 17 solo cuentan entonces las incrustadas en el certificado ([TrustManagerImpl.java](https://android.googlesource.com/platform/external/conscrypt/+/refs/heads/android17-release/common/src/main/java/org/conscrypt/TrustManagerImpl.java)).
  - **Comprobado hoy:** el certificado de `api.pwnedpasswords.com` trae dos incrustadas, así que no espero que falle.
  - Si algún día dejara de traerlas, la comprobación fallaría cerrada. Existe una variante que admite esas pruebas, pero es de [API 36](https://developer.android.com/reference/android/net/http/X509TrustManagerExtensions). No hace falta cambiar nada.
- **`MessageQueue` nuevo.** Puede romper lo que lo lea por reflexión ([guía](https://developer.android.com/about/versions/17/changes/messagequeue)). En la app no hay reflexión (visto). En las bibliotecas solo lo encontré en `androidx.test:monitor`, que es de tests. Si se usan, hacen falta Espresso 3.7.0 y Robolectric 4.17 o posteriores. Se puede ensayar **antes** de subir `targetSdk`, con una compilación depurable: `adb am compat enable USE_NEW_MESSAGEQUEUE <paquete>`.
- **Campos `static final` no modificables por reflexión.** Varias bibliotecas escriben campos por reflexión (`compose ui`, `okio`, `androidx.window`, `core`, `guava`, `appcompat`). No he comprobado si alguno es `static final`.
- **`System.load` exige un archivo de solo lectura.** `Nucleo.kt:60` usa `loadLibrary` desde el APK. Sin efecto esperado.
- **Contraseñas con teclado físico.** El campo actual nunca enseña la última letra. El campo propio de la parte 4 tiene que respetar ese ajuste del sistema.

## 3. Tabla

### 3.1 Las filas 1 a 50 del primer informe en Android 17

| Grupo | Android 17 | Prueba en ART |
|---|---|---|
| Comprimir y descomprimir, ZIP y nombres peligrosos | `Deflater.c/.java`, `Inflater.c`, `ZipInputStream`, `ZipOutputStream` y `SafeZipPathValidatorCallback`, **idénticos** en 16, 17.0 y 17.2; cambia zlib por debajo | Sí, §4 |
| `Normalizer`, `Collator`, IDN, `URI`, `URLDecoder` | Código idéntico; cambian los datos de ICU 78 | Las del primer informe, en 37.0 y 37.2 |
| Base64 | Sin cambio en 17.0 ni en 17.2 | No hace falta |
| Formato con región, `\d`, `%d` | `Formatter`, solo reorganizado. `DateTimeFormatter`, sin cambio para los patrones que usa la app | `nombresConRegion` |
| Archivos y su hora | `UnixFileSystem_md.c`, idéntico | `horaDelArchivo` |
| SAF: listar, borrar, renombrar | A-1, I17-1. En 37.2, renombrar o crear lanza `SecurityException` si el proveedor devuelve una dirección de otra autoridad; `copyTo` ya captura ese fallo | Sí, §4 |
| Ajustes (`SharedPreferences`) | Sin cambio | No hace falta |
| Keystore (cifrador) | `AndroidKeyStoreCipherSpiBase` idéntico en 17.0; en 17.2 solo cambia una anotación. Límite nuevo de 50 000 claves, irrelevante | La ida y vuelta ya prevista |
| Huella | 17 añade opciones alternativas, que no se muestran si la app define el botón negativo, y Clavero lo define (`BiometricVault.kt:237-238`, solo `BIOMETRIC_STRONG`) | No hace falta por esto |
| Portapapeles | A17-1 | Sí, §4 |
| Imágenes | I17-5; B-2 no ocurre | Sí, §4 |
| Copia del sistema (fila 20) | La transferencia entre plataformas exige `allowBackup` y una sección propia; Clavero no participa | No hace falta |
| Red | Sin subir `targetSdk`, igual que en 16 | §2.2 en la 4 bis |
| `Double` como texto | 17 usa la forma más corta; la app no guarda ningún `Double` | No hace falta |
| Las demás | Sin cambio encontrado en las páginas de Android 17 | La batería normal en 37.0 y 37.2 |

### 3.2 Cambios de Android 17 mirados y sin efecto

| Cambio | Por qué no afecta |
|---|---|
| Dirección de archivo sin permiso explícito | `ImageShare.kt:26` ya lo da; `Pickers.kt:147` comparte solo texto |
| `usesCleartextTraffic`, bucle local entre perfiles, audio, Bluetooth, SMS, widgets, *broadcasts* a la propia app (37.2), `PendingIntent` | No se usan |
| La actividad ya no se recrea en algunos cambios de configuración | Sin dependencia de esa recreación |
| Con `targetSdk` 37: orientación en pantallas grandes | El escáner usa `fullSensor` |
| Con `targetSdk` 37: `setContentCaptureEnabled` deja de valer | No se usa; la app lleva `FLAG_SECURE` |
| ECH en TLS | OkHttp pide activarlo aparte. Sería una mejora de privacidad posible, decisión del dueño, fuera del barrido |

## 4. Pruebas que faltan

**En la 3.6 bis, en 37.0 y 37.2, además de 13 a 16:**
1. Las del primer informe: `horaDelArchivo`, `nombresPeligrosos`, `nombresConRegion`, exportar encima de un archivo más largo y las respuestas de la plataforma (IDN, `\s`, NFKC).
2. **`listaAMedias`, ampliada a cuatro casos** con un proveedor de prueba: `EXTRA_LOADING`; `EXTRA_ERROR`; **vacía sin aviso**; y completa salvo la copia nueva. En los cuatro no se olvida ninguna copia y A6 sigue pendiente. Repetir los casos en `delete(id)`.
3. Importar en 17 una copia **comprimida** con adjuntos escrita por la 2.1.2, porque pasa por el zlib nuevo.
4. «Tachar» en 37.2 con salida PNG y una entrada Ultra HDR: la salida no lleva mapa de ganancia ni metadatos.
5. Si se arregla A17-1: en 37.2, lo copiado devuelve `isExcludedFromRemoteClipboard() == true` y sigue marcado como sensible.

**En la parte 4 bis, con `targetSdk` 37:**
1. «¿Filtrada?» con red de verdad (Certificate Transparency y el bloqueo de eMudhra), y otra vez con un proxy en la red local.
2. Arranque y recorrido completo con el `MessageQueue` nuevo, atento a fallos de reflexión.
3. Carga de la `.so` desde el APK firmado.
4. Toda la batería, como ya manda R83.

**Opcional:** desbloquear con el perfil más alto bajo `am memory-limiter manual <pid> <MB>`.

## 5. Lo que no he podido comprobar

- **Nada se ha ejecutado en Android 17**, y A-1 tampoco en ninguna versión.
- Qué funciones de AOSP están encendidas en móviles reales, sobre todo el portapapeles universal y la papelera.
- Si el fabricante ofrece su propio portapapeles compartido y si respeta la marca de 37.2.
- Los límites de memoria que ponga cada fabricante.
- Cómo se comportan los proveedores de la nube (Drive y otros) al listar.
- El analizador de fechas de 37.2 entero y la configuración de red de Conscrypt, que ha cambiado de sitio.
- La captura de color de pantalla sobre ventanas con `FLAG_SECURE`.
- Si algún campo que escriben las bibliotecas es `static final`.
- Las expresiones regulares con `.`, una por una: ART trata `\u000B` y `\u000C` como final de línea y la JVM no. Las de nombres de copia no usan `.` libre.

## 6. Revisiones

### Revisión experto-seguridad-cripto
- **A-1** afecta a la promesa de A6: una copia con la contraseña anterior puede quedarse sin que nadie lo sepa (`vault/AutoBackup.kt`, `rotate`; `android/SafBackupTarget.kt:109,117`).
- **A17-1** es una salida de secretos en claro por un canal nuevo del sistema (`android/Clipboard.kt:55-57`).
- En lo leído, Android 17 no cambia formatos, derivación ni cifrado. El máximo de Argon2id (`crypto/Crypto.kt:214`) no choca con los límites de memoria.
- Certificate Transparency falla cerrado en el peor caso (`android/TrustedChain.kt`).

### Revisión Ingeniero Móvil Senior
- Para A-1, la regla es no deducir un borrado de una ausencia sin comprobar antes que la lista es fiable.
- A17-1 pide compilar contra 37.2 y proteger la llamada por versión; no pide `targetSdk` 37.
- Conviene ensayar ya el `MessageQueue` nuevo con el interruptor de compatibilidad, sin esperar a la 4 bis.

### Revisión Doctor Rust PhD
- No toca el núcleo ni el puente. La `.so` se carga con `System.loadLibrary` (`Nucleo.kt:60`), sin efecto esperado de la regla nueva de `System.load`; se confirma en la 4 bis.
- Si la rotación pasa a Rust en la parte 3, el núcleo debe recibir «lista fiable» o «lista no fiable» como estados distintos, no una lista vacía.

### Textos para el Abogado Digital (revisión final)
- **`AUTO_BACKUP_REPLACED`** (`vault/AutoBackup.kt:181-184`): puede ser falso si la lista falla, hasta que se arregle A-1. Dice que no se borran las copias pasadas a «otro sitio (otra carpeta, la nube o su papelera)»: valorar si «su papelera» cubre también la papelera del propio móvil, nueva en Android 17.
- **`clipboardAboutText`** y **`CLIPBOARD_CLEAR_HINT`** (`tools/ToolTexts.kt:569-590`): hoy son ciertos. Si se arregla A17-1, deben seguir diciendo que lo copiado puede quedarse en otros dispositivos, porque la marca solo vale desde 37.2 y no consta que la respeten los portapapeles de cada fabricante.
