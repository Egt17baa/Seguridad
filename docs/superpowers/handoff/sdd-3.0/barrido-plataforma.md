# Barrido de la plataforma (R82)

Rama `ccr-ad702c64-hbv0n0`, `a90e4494`. Solo lectura: no he cambiado ningún archivo del repositorio. Rutas relativas a `/home/user/Seguridad/app/src/main/java/app/seguridad/`.

**Lo primero: lo que hoy puede hacer perder datos**
- **Lo ya conocido sigue en este árbol.** `vault/Backup.kt:169` todavía llama a `zip.setLevel(...)`. Falta aplicar R81.
- **No he encontrado otro fallo que pierda datos por sí solo.** Hay dos que dejan las copias peor de lo que la app dice: A-1 y B-1.

Cómo leer las etiquetas: **visto** = ejecutado; **leído** = en la documentación o en el código de AOSP; **deducido** = razonado a partir de lo leído, sin ejecutar en Android.

## 1. Resumen

- **50 grupos de sitios** en la tabla del §3.
- **Cuatro con riesgo de verdad:** `setLevel` (conocido) y tres nuevos.

| | Fallo nuevo | Severidad | Cómo se sabe |
|---|---|---|---|
| A-1 | A6 puede decir que borró las copias con la contraseña anterior cuando la carpeta solo dio parte de la lista | **Important** (R84) | Leído en un proveedor real, sin ejecutar |
| B-1 | En Android 13, la hora del archivo viene sin milisegundos, y un cambio puede quedarse sin su copia automática | Baja | Leído en AOSP, efecto deducido |
| B-2 | En Android 13 a 15, «Limpiar foto» puede rechazar una foto HEIC de 10 bits sana diciendo que está dañada | Baja | Leído en AOSP, efecto deducido |

- **El peor nuevo es A-1:** la app afirma algo de seguridad que puede ser falso.

**Las cuatro pistas del §5 de R82**

| Pista | Respuesta |
|---|---|
| `\d` de `AutoBackup.kt` | **Ninguno decide solo qué se borra.** Ver I-1 |
| `%04d` en `Backup.kt:100` | Solo cambia el nombre propuesto. Ver I-2 |
| `ZipInputStream` desde Android 14 | Da `ZipException`, y la app ya la convierte en su texto de copia dañada. Ver I-3 |
| `Normalizer` | **No decide ninguna clave**, tampoco en SLIP-0039. Ver filas 30 y 31 |

## 2. Hallazgos por severidad

### Conocido (R81): `vault/Backup.kt:169`, `setLevel` con el compresor ya usado

He encontrado la causa en el código de Android 13. Leído; encaja con la medida de R81.

1. El [zlib de Android 13](https://android.googlesource.com/platform/external/zlib/+/refs/heads/android13-release/deflate.c) (1.2.11) decide si vaciar el bloque mirando `s->high_water`. `deflateReset` no lo pone a cero.
2. Al cambiar de nivel en la entrada siguiente, vacía y ya procesa datos. Si llena el búfer de salida, devuelve `Z_BUF_ERROR`.
3. El [`Deflater.c` de Android 13](https://android.googlesource.com/platform/libcore/+/refs/heads/android13-release/ojluni/src/main/native/Deflater.c) trata ese error como «0 bytes escritos» y pierde lo que zlib ya había sacado.

- Por eso falla con 512 bytes y no con 400: el búfer es de 512.
- Por eso solo falla el primer adjunto: el cambio se aplica una vez.

**Android 14 se salva por zlib, no por Java.** Su `Deflater.c` es idéntico (mismo md5); lo que cambia es zlib 1.2.13, que mira `last_flush`. Llamar a `setLevel` a mitad de una entrada seguiría siendo peligroso en Android 14 (deducido).

**Android 13 con ART actualizado:** el `Deflater.c` de 15 y 16 sí cuenta lo escrito. Un Android 13 actualizado por Google Play podría no fallar (deducido, sin verificar). Que un móvil con Android 13 vaya bien no demuestra nada.

**Arreglo:** el de R81. Sin `setLevel` no se llega a `deflateParams`: basta, según el código leído.

### Media

**A-1. `android/SafBackupTarget.kt:117` (`children`) y `vault/AutoBackup.kt:1232-1298` (`rotate`)**

*Corrección (R84): hay un segundo camino. Un proveedor puede no borrar y volver sin error, y `DocumentsContract.deleteDocument` da `true`. La app diría que se borró sin que nadie lo haya hecho. Leído en un proveedor real; sin ejecutar.*

- **Supone** que la lista de la carpeta está completa.
- **La fuente:** [`DocumentsContract.EXTRA_LOADING`](https://developer.android.com/reference/android/provider/DocumentsContract#EXTRA_LOADING) dice que un proveedor puede devolver «some results» y seguir esperando a la red. Está igual en Android 13 a 16. El código no mira ese aviso (visto: no aparece en `app/src/main`).
- **Qué le pasaría a una persona:** cambia la contraseña maestra, pide borrar las copias anteriores, y su carpeta está en un proveedor con red.
  - Una copia vieja que no sale en la lista cuenta como ya borrada: `targetsLeft` queda vacío y `done` es verdadero.
  - Lee «se borraron las copias automáticas…» (`AUTO_BACKUP_REPLACED`), pero la copia sigue ahí y se abre con la contraseña anterior.
  - Además sale de la lista propia, y ninguna rotación posterior la borra.
- **No se pierden datos.** `SafBackupTarget.delete` (`:109`) tiene el mismo problema: si no ve el documento, vuelve sin error.
- **Sin verificar:** qué proveedores con selector de carpeta mandan ese aviso.
- **Arreglo mínimo:** en `children()`, si `c.extras.getBoolean(DocumentsContract.EXTRA_LOADING)` es verdadero, o hay `EXTRA_ERROR`, lanzar `IOException`. `attempt` ya convierte ese fallo en «no se han borrado» y conserva los destinos para el siguiente intento.
- **La parte 3 no borra este código:** la 3.23 dice que A6 y las listas propias no cambian.

### Baja

**B-1. `vault/AutoBackup.kt:870` (`missed`) con `vault/VaultStore.kt:536` (`lastChangeSavedAt`)**

- **Supone** que `File.lastModified()` da milisegundos: compara `changed > lastAt`, y `lastAt` sí los lleva.
- **La fuente:**
  - La [referencia de `File`](https://developer.android.com/reference/java/io/File#setLastModified(long)) solo garantiza la precisión de un segundo.
  - En [Android 13](https://android.googlesource.com/platform/libcore/+/refs/heads/android13-release/ojluni/src/main/native/UnixFileSystem_md.c) el código es `1000 * st_mtime`. Desde Android 14 suma los milisegundos. La JVM también los da (visto).
- **Qué le pasaría a una persona,** en Android 13 y con copias «con cada cambio»: guarda algo en el mismo segundo en que empezó una copia, y Android cierra la app antes de la siguiente.
  - Al abrir, la app cree que no falta nada, y la última copia no lleva ese cambio hasta que haga otro.
  - La bóveda sí lo tiene.
- **Arreglo mínimo:** `changed >= last - last % 1000`. Lo peor que puede pasar es una copia de más.
- `changeMark` (`VaultStore.kt:558`) usa la misma hora, pero no veo un camino real que falle. Si Android pasa de segundos a milisegundos, se hace una copia de más.

**B-2. `android/HeifToJpeg.kt:29`, HEIC de 10 bits**

- **Supone** que `compress(JPEG)` acepta cualquier imagen que dé `ImageDecoder`.
- **La fuente:**
  - `ImageDecoder` elige `RGBA_1010102` para una imagen de 10 bits ([`SkAndroidCodec`](https://android.googlesource.com/platform/external/skia/+/refs/heads/android13-release/src/codec/SkAndroidCodec.cpp)).
  - El codificador JPEG de [Android 13](https://android.googlesource.com/platform/external/skia/+/refs/heads/android13-release/src/images/SkJpegEncoder.cpp), y los de 14 y 15, no tienen ese caso y devuelven `false`.
  - El de [Android 16](https://android.googlesource.com/platform/external/skia/+/refs/heads/android16-release/src/encode/SkJpegEncoderImpl.cpp) convierte antes.
- **Qué le pasaría a una persona:** elige una foto HEIC de 10 bits y lee «el archivo está dañado o tiene un formato que no conocemos». La foto está bien. No se guarda nada ni se toca el original.
- Depende del descodificador del móvil: desde Android 14, sin P010 cae a 8 bits y funciona.
- **«Tachar» no falla:** `RedactRender.kt` dibuja primero en `ARGB_8888`.
- **Arreglo mínimo:** antes de comprimir, si `bitmap.config == Bitmap.Config.RGBA_1010102`, usar `bitmap.copy(Bitmap.Config.ARGB_8888, false)` y reciclar las dos.

### Informativo

**I-1. Los `\d` de `vault/AutoBackup.kt:98-132` (siete expresiones)**

- [`Pattern`](https://developer.android.com/reference/java/util/regex/Pattern#UNICODE_CHARACTER_CLASS): en Android las clases Unicode se usan siempre. En la JVM, `\d` es solo ASCII (visto).
- Por qué ninguna decide sola:
  - Una copia entera se borra solo por su id, de la lista propia.
  - Un temporal se borra si su nombre es exactamente el de la copia recién hecha, o si `tempAge` puede leer su fecha.
  - `LocalDateTime.parse` solo acepta cifras ASCII: `DecimalStyle.STANDARD` en las cuatro versiones (leído); con cifras árabes da error (visto en la JVM).
- Único efecto: un archivo ajeno con cifras no ASCII podría contar en «queda 1 copia…».
- **Arreglo:** `[0-9]`. Las dos de `antes-de-2-0-` se quedan en la 3.7, así que también.

**I-2. `vault/Backup.kt:100`, `%04d` sin región**

- [`Formatter`](https://developer.android.com/reference/java/util/Formatter) localiza `%d`. Con `ar-EG` sale `٢٠٢٦` (visto en la JVM).
- Solo cambia el nombre propuesto al exportar. Ninguna regla lee ese nombre.
- **Arreglo:** `Locale.ROOT`.

**I-3. `vault/Backup.kt:275-288`, nombres con «..» o «/»**

- [Cambios de Android 14](https://developer.android.com/about/versions/14/behavior-changes-14#zip-path-traversal): `ZipException` con `targetSdk` 34 o más.
- [El código](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android14-release/core/java/com/android/internal/os/SafeZipPathValidatorCallback.java) es más estrecho que la documentación: rechaza un nombre que empieza por «/» o que tiene «..» como carpeta. `foo..bar` pasa.
- La misma copia manipulada se ignora en Android 13 y en la JVM, y sale como «dañada» desde Android 14.
- Ninguna copia de Clavero lleva esos nombres, y `BackupReader` ya convierte esa excepción.
- **Arreglo:** ninguno en el código; una prueba. Si se quiere el mismo veredicto en todos, rechazar esos nombres también en Android 13.

**I-4. `tools/qr/QrContent.kt:300-306`, `geo:` con cifras no ASCII**

- En Android la expresión acepta `geo:٣,٤`, y `toDouble()` lanza `NumberFormatException` (visto en la JVM con esas cifras).
- **No cierra la app:** `classifyQr` lo captura y lo enseña como texto. Pero incumple lo que promete el KDoc de `classifyQrUnguarded`, y la JVM no lo ve.
- **Arreglo:** `[0-9]`.

**I-5. Android 17 queda fuera de los cuatro de la CI**

El proyecto compila ya con `compileSdk` 37. Dos cambios que le tocan:
- [Límites de memoria por app](https://developer.android.com/about/versions/17/behavior-changes-all), para **todas** las apps, sin subir `targetSdk`. Argon2id llega a 128 MiB. Efecto sin verificar.
- [Certificate Transparency por defecto](https://developer.android.com/about/versions/17/behavior-changes-17) al subir `targetSdk` a 37. Es el riesgo N-04 de `android/TrustedChain.kt`, que ya tiene fecha.

## 3. La tabla entera

«Páginas» = las de cambios de comportamiento de [14](https://developer.android.com/about/versions/14/behavior-changes-14), [15](https://developer.android.com/about/versions/15/behavior-changes-15) y [16](https://developer.android.com/about/versions/16/behavior-changes-16), y sus «all apps». «Nada» = no he visto ahí un cambio que afecte.

### Primero: borrar, guardar o abrir

| # | Sitio | Supone | Android 13 a 16 | Si cambia | Prueba en ART |
|---|---|---|---|---|---|
| 1 | `Backup.kt:169` | `setLevel` se puede llamar entre entradas | Falla en 13 (§2) | Copia dañada | `CopiaIdaYVuelta` (R81) |
| 2 | `Backup.kt:160-200`, `ZipOutputStream` | Lo escrito se lee | Reescrito en 15; igual en 13-14 y en 15-16 (leído) | Copia dañada | `CopiaIdaYVuelta` y `python3` |
| 3 | `Backup.kt:275` | Un nombre raro se ignora | `ZipException` desde 14 (I-3) | Otro veredicto | Sí: copia con `../x` y `/x` |
| 4 | `AutoBackup.kt:98-132` | `\d` es 0-9 | Unicode en las cuatro (I-1) | Cuenta de más | Sí, con `ar-EG` |
| 5 | `AutoBackup.kt:143, 1212, 1342`; `ImportSession.kt:62` | Las fechas de los nombres llevan cifras ASCII | `DecimalStyle.STANDARD` y `withLocale` no lo cambia, 13-16 (leído) | No se reconocería un temporal | Sí, con `ar-EG` |
| 6 | `Backup.kt:100` | `%04d` da ASCII | Depende de la región (I-2) | Solo el nombre | Con el arreglo basta un test de JVM |
| 7 | `AutoBackup.kt:870`, `VaultStore.kt:536` | Hora con milisegundos | Segundos en 13; milisegundos desde 14 (B-1) | Falta un cambio en la copia | Sí |
| 8 | `VaultStore.kt:525, 558` | La hora se puede volver a poner | Truncada, pero estable (leído) | Una copia de más | Con la 7 |
| 9 | `SafBackupTarget.kt:106-130` | Lista completa | `EXTRA_LOADING` en las cuatro (A-1) | A6 dice algo falso | JVM con un cursor falso; en ART, un proveedor de prueba |
| 10 | Los 11 `openOutputStream(…, "wt")` | «wt» vacía el archivo | «w» puede no truncar según el proveedor; «wt» es escribir y truncar ([`ContentResolver`](https://developer.android.com/reference/android/content/ContentResolver)) | Restos al final | Caso D con un archivo que ya existe |
| 11 | `SafBackupTarget.rename` | Devuelve la URI nueva o la misma; null si falla | Documentado así ([`renameDocument`](https://developer.android.com/reference/android/provider/DocumentsContract#renameDocument(android.content.ContentResolver,%20android.net.Uri,%20java.lang.String))) | Ya hay camino sin renombrar | Caso D |
| 12 | `SafBackupTarget.delete`, `ImportScreen.kt:464` | `true` si se borró | Sin cambio en las páginas | Se dice que no se borró | Caso D |
| 13 | `BackupFolder.kt:48, 65`, `(?:\d+@)?` | Prefijo numérico | Unicode en Android | Ninguno: es un prefijo que ya se admite | No hace falta |
| 14 | `core/AtomicFile.kt` | Mover es atómico y `fd.sync()` llega al disco | Nada. No se sincroniza la carpeta | Tras un corte de luz, la versión anterior | No hace falta: no se ve en un emulador |
| 15 | `VaultStore.kt:420-480`, `renameTo`, `notExists`, `list` | Como POSIX | `Libcore.os.rename` en las cuatro (leído) | Falla y no se toca nada | Crear, apartar y devolver una carpeta |
| 16 | `"%02x"`/`"%02X"`: `VaultStore.kt:546, 1704, 2090`, `VaultRegistry.kt:112`, `Attachments.kt:77`, `ShareTemp.kt:142`, `DistrustedCertificates.kt:69` | Hex en ASCII | «No localization is applied» en 13-16 (leído); con `ar-EG`, `0a` (visto en la JVM) | No reconocería ids propios | La pasada `ar-EG` |
| 17 | `VaultStore.kt:343`, `Vault.kt:466, 492`, `Backup.kt:347` | UTF-8 inválido se sustituye | ART y JVM no cuentan igual los sustitutos | Texto raro distinto | **Ya la hay:** `ComprobarPlataforma.kt` |
| 18 | `BackupSchedule.kt:92` | Fechas de `java.time` y zona del móvil | Nada | Copia un día antes o después | No hace falta |
| 19 | `BiometricVault.kt:495` (`apply`), `PrefsPlaceStore.kt` | Las preferencias llegan al disco | Nada | Hay que activar la huella otra vez | La 3.24 |
| 20 | `res/xml/data_extraction_rules.xml` | Nada sale en una transferencia | [16 QPR2](https://developer.android.com/identity/data/autobackup) añade el paso a iOS. Clavero no declara esa sección, pero [exige `allowBackup` y declararla](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android16-qpr2-release/services/backup/java/com/android/server/backup/utils/BackupEligibilityRules.java) (leído) | Saldrían archivos | No hace falta: con `allowBackup="false"` no participa |
| 21 | `BiometricVault.kt:126-153, 473, 644` | Fallos y claves del Keystore como hoy | Nada en 14-16. El límite de claves de 17 no nos afecta | Se pide la maestra | La 3.24; StrongBox, solo en un móvil |
| 22 | Todo el código, `compileSdk` 37 con `minSdk` 33 | No se llama a métodos de listas de Java 21 | [Android 15](https://developer.android.com/about/versions/15/behavior-changes-15): `NoSuchMethodError` en 14 y anteriores | La app se cierra | No hace falta: ninguna llamada en los `.class` de debug (visto con `javap`); `lint`, 0 errores |

### Segundo: derivar o comparar secretos

| # | Sitio | Supone | Android 13 a 16 | Si cambia | Prueba en ART |
|---|---|---|---|---|---|
| 23 | `crypto/Crypto.kt`, UTF-8 de la contraseña | Nada: está hecho a mano y no normaliza | — | — | No hace falta |
| 24 | `crypto/Totp.kt:125`, `slip39/Shamir.kt:38`, `Mac` | HMAC del proveedor por defecto | Nada | Error, no un código falso | Sí: los vectores de RFC 6238 y de SLIP-0039 |
| 25 | `java.util.Base64` | Rechaza lo mal formado | Nada | Otro veredicto | Base64url ya está; falta el normal |
| 26 | `MessageDigest` SHA-256 | Igual en todas | Nada | Todo fallaría | La cubre `CopiaIdaYVuelta` |
| 27 | `SecureRandom` en Kotlin | Azar del sistema | Nada; el cambio de 15 es de `Random.ints` | — | No hace falta |
| 28 | `crypto/Totp.kt:208`, `URI`, `URLDecoder`, `URLEncoder` | Mismo análisis | `URI` solo cambia con IPv6 (leído) | 2FA rechazado | Ida y vuelta de `otpauth://` |
| 29 | `\s` en `Bip39.kt:28`, `Vault.kt:703`, `VaultEntryScreen.kt:571` | Espacios | Unicode en Android; la JVM no parte por U+00A0 (visto) | Android es más tolerante | Una frase con U+00A0 |
| 30 | `Slip39.kt:324`, `SecretShareInput.kt:71`, NFKC | Las palabras acaban en una lista ASCII | ICU en las cuatro (leído) | Un carácter raro se rechaza, nunca cambia el secreto. La frase de paso exige ASCII 32-126 | Vectores oficiales; ancho completo |
| 31 | `MasterPolicy.kt:57-131`, `Health.kt:155` | Unicode | ICU cambia con la versión | Otro aviso al **crear** una maestra. Nunca impide abrir | No hace falta |
| 32 | `TrustedChain.kt`, `HttpClient.kt` | La segunda validación TLS acepta lo que la primera | Nada en 14-16; CT con `targetSdk` 37 (I-5) | «No se ha podido comprobar» | A mano y con red, en cada subida |
| 33 | `ImportModel.kt:185` (`compareKey`), `MergePlan.kt:577` | Dos textos iguales lo son en todos los móviles | ICU | Un duplicado de más o de menos, a la vista | Una tabla de casos |

### Tercero: solo se enseña

| # | Sitio | Supone | Android 13 a 16 | Si cambia | Prueba en ART |
|---|---|---|---|---|---|
| 34 | `QrContent.kt:300` | `\d` es 0-9 | Unicode (I-4) | Sale como texto | Un caso |
| 35 | `ContactsView.kt:412` | La huella lleva cifras ASCII | Unicode | Ninguno: las escribe Rust | No hace falta |
| 36 | `LinkSignals.kt:179, 197`, `IDN` | IDNA2003 | Igual en 13-16 (mismo md5), sobre ICU; la JVM usa otra tabla | Otro aviso, o un duplicado al importar | Sí: la tabla de hosts de los tests |
| 37 | `HeifToJpeg.kt:29` | JPEG acepta cualquier imagen | No en 13-15 con 10 bits (B-2) | «Foto dañada» falso | Sí: un HEIC de 10 bits |
| 38 | `HeifToJpeg.kt`, mapa de ganancia | El JPEG lleva una sola imagen | Desde 14, `compress` puede escribir dos (leído) | `PhotoCleaner` quita la segunda y comprueba la salida | Sí: Ultra HDR en 14 o más |
| 39 | `RedactRender.kt:95-140` | Lo negro queda negro | Dibuja en una imagen nueva, relee los píxeles y limpia el JPEG | Falla cerrado | Sí, con las imágenes |
| 40 | `BoundedImageDecoder.kt`, `QrFromImage.kt` | Respeta el tamaño pedido | Nada; se comprueba después | «No se puede leer» | Sí, con el QR |
| 41 | Fechas «MEDIUM» en es-ES: `SettingsScreen.kt:276`, `VaultEntryScreen.kt:202` | El texto de ICU | Cambia con los datos de cada versión | Otra forma de la fecha | No hace falta |
| 42 | `String.format` en `ClassicLabScreen.kt:352, 369`, `VaultAttachments.kt:46`, `Expiry.kt`, `ToolTexts.kt:427` | Formato válido | Más estricto en 15 | — | No hace falta: llevan región, y no usan el índice 0 que pasa a rechazarse |
| 43 | `Invisible.kt`, `BigPasswordScreen.kt:77`, `FileCrypto.kt:232-340`, `ContactsView.kt:291-384` | Categorías de Unicode | Según la versión | Un carácter nuevo se ve de otra forma | No hace falta |
| 44 | `EntryQuery.kt`, `FuzzySearch.kt`, `searchHost` | `Collator`, `\p{M}`, NFD | ICU | — | **No se arregla:** lo borra la 3.16 |
| 45 | `RestoredFileMime.kt` | Tipo por extensión | Tabla del móvil | Archivo genérico | No hace falta: los tests ya usan región `tr` |
| 46 | `Clipboard.kt` | `EXTRA_IS_SENSITIVE` oculta la vista previa | Desde la API 33; nada en 14-16 | Se vería al copiar | No hace falta |
| 47 | Manifiesto: `configChanges`, atrás predictivo, orientación | «Atrás» llega a la app | En 16 con `targetSdk` 36, [`onBackPressed` ya no se llama](https://developer.android.com/about/versions/16/behavior-changes-16) | «Atrás» no haría lo suyo | No hace falta: el código no usa `onBackPressed` ni `KEYCODE_BACK` |
| 48 | `SecureWindow.kt`, `Glass.kt` | API de Android 14 | Protegidas con `SDK_INT` | — | No hace falta |
| 49 | `ImageShare.kt:26` | La otra app puede leer la imagen | El permiso implícito se retira en Android 18 | — | No hace falta: el permiso ya es explícito |
| 50 | Alarmas y trabajos programados | — | Muchos cambios en 14-16 | — | No hace falta: la app no usa ninguno |

## 4. Las pruebas que faltan en la tarea 3.6 bis

**Antes de la puerta del tramo 1:**
1. **`horaDelArchivo`:** escribir un archivo y ver si `lastModified()` da milisegundos. Se espera que no en 13 y que sí desde 14. Con un test de JVM de `missed()` con la hora truncada, visto antes en rojo.
2. **`listaAMedias`:** un `ContentProvider` de prueba que devuelve parte de los documentos con `EXTRA_LOADING`. A6 no puede decir que terminó. Basta en la JVM con un cursor falso si `children()` recibe el cursor.
3. **`nombresPeligrosos`:** una copia con `../x` y otra con `/x`; en todos los Android, el texto de siempre y ningún archivo fuera.
4. **`nombresConRegion`:** con `ar-EG`, crear una copia, un temporal y un id de bóveda. Todo en ASCII y reconocido por sus expresiones. Añadir un nombre ajeno con cifras árabes: ni se borra ni retiene A6.
5. **Exportar encima de un archivo más grande que ya existe:** no quedan restos al final.
6. **Respuestas de la plataforma, además de las tres de hoy:** Base64 normal, `Mac` con los vectores de RFC 6238, NFKC sobre una muestra, `IDN` sobre la tabla de hosts, `\s`, y la ida y vuelta de `otpauth://`.
   - `IDN` y `\s` no se comparan con la JVM, sino con una regla escrita, como ya se hace con el UTF-8 sustituido.

**Antes del cierre de la parte, con las imágenes y el QR:**
7. HEIC de 8 y de 10 bits, Ultra HDR en «Limpiar foto» y en «Tachar», y PNG de 16 bits. Un emulador puede no tener descodificador HEVC de 10 bits: sin él, la prueba no dice nada y hay que repetirla en un móvil.

**En la JVM:** `nadieUsaClasesUnicodeParaCifras`, ningún `\d` en `app/src/main`.

**Decisión para el director:** si Android 17 entra en la CI.

## 5. Lo que no he podido comprobar

- **Nada se ha ejecutado en Android.** Solo un programa Java pequeño en la JVM 21, y el examen de los `.class`.
- **Esos `.class` son del 23-12-2026,** anteriores a los últimos commits. Lo he completado buscando en el código de hoy: el único `removeFirst()` es el de `Folders.kt:83`.
- **Qué lleva un ART actualizado por Google Play** en cada móvil, y si en Android 13 cambia el resultado de `setLevel` o el de B-1.
- **Los cambios de cada fabricante:** solo he leído AOSP.
- **Qué proveedores de documentos** mandan `EXTRA_LOADING` a una app.
- **La versión de ICU y Unicode de Android 13 a 16:** la [página oficial](https://developer.android.com/guide/topics/resources/internationalization) solo da tabla hasta Android 6.
- **Huella y StrongBox** en cada versión: solo por documentación.
- **Dentro de las bibliotecas** (OkHttp, Compose, zxing, Bouncy Castle, `androidx.biometric`) no he leído el código.

## 6. Revisiones

**Revisión experto-seguridad-cripto**
- Ninguna clave ni comparación de secretos depende de la región, de ICU ni de `Normalizer`: `crypto/Crypto.kt`, `Slip39.kt:324` y la frase de paso solo en ASCII.
- A-1 es una afirmación de seguridad que puede ser falsa (`SafBackupTarget.kt:117`, `AutoBackup.kt:1298`). El director la ha leído en un proveedor real: Important (R84).
- Ningún arreglo propuesto cambia un formato ni un cifrado.

**Revisión Ingeniero Móvil Senior**
- La causa de R81 está en zlib y en el código nativo de `Deflater`, no en `ZipOutputStream`: la clase de fallo es «lo que hay debajo de Java».
- SAF es lo más frágil que queda: lista a medias, nombre cambiado y modos de escritura.
- Los arreglos son de una a tres líneas cada uno: `SafBackupTarget.kt:117`, `AutoBackup.kt:98-132` y `:870`, `Backup.kt:100` y `:169`, `HeifToJpeg.kt:29`, `QrContent.kt:300`.
- La parte 3 no borra ninguno de esos sitios. El Kotlin que sí borra está en la fila 44.

**Revisión Doctor Rust PhD**
- Sin cambios en `nucleo/` ni en el puente. No he revisado el código de Rust: el barrido es de `app/src/main`.
- Mover búsqueda y orden a Rust (3.16) quita la dependencia de `Collator` e ICU de la fila 44.

**Textos para el Abogado Digital (revisión final)**
- No hay textos nuevos.
- Dos existentes pueden no ser ciertos hasta que se arregle el código:
  - `AUTO_BACKUP_REPLACED` (`AutoBackup.kt:181`), por A-1.
  - `PHOTO_DAMAGED` (`tools/photo/PhotoReport.kt:6`), por B-2.
