# Revisión independiente del bloque previo a la parte 3

Revisados los commits `37705815`, `69bf186c`, `2404a0bc`, `8f04906a`, `e562e8ed` y `26ebb5a2`, en `/home/user/clavero-bloque`. La punta es `26ebb5a2` y el árbol sigue limpio.

## Veredicto

**Se puede unir, con cambios menores.** No hay hallazgos Críticos, Altos ni Medios; hay 5 Bajos y 6 Info.

- **Antes de unir:** B-1, B-2 y B-3. Son pocas líneas de tests y de guion.
- **Al unir, o por decisión del director:** B-4 y B-5.
- **La puerta de la parte 3 sigue siendo la CI entera sobre la punta.** Este código no se ha ejecutado nunca en Android. No he visto en verde el caso D, FA0-10 ni FA0-08 en API 33, ni `reproducible` y el tamaño de las `.so` con `--platform 33`.

## Hallazgos

### Bajo

**B-1. Ningún test fija las condiciones de la clave de la huella** (comprobado; el hueco es anterior al bloque, pero el bloque toca esas líneas).
- **Dónde:** `app/src/main/java/app/seguridad/android/BiometricVault.kt:138-142`.
- **Cómo falla:** hice dos mutaciones y todos los tests que ejecuté siguieron en verde.
  - `setUserAuthenticationRequired(false)` con `AUTH_BIOMETRIC_STRONG or AUTH_DEVICE_CREDENTIAL`.
  - `setUserAuthenticationRequired(false)` con `setInvalidatedByBiometricEnrollment(false)`.
  - No pasé la suite entera. Un `grep` de `setUserAuthentication…`, `setInvalidatedBy…` y `BIOMETRIC_STRONG` en `app/src/test`, sin el oráculo, no da nada.
- **Código actual:** correcto e igual que antes en Android 13 o posterior.
- **Arreglo mínimo:** un test en `PlatformSourcesTest` que exija las tres llamadas de `createKey` con sus valores exactos (`true`, `true` y `(0, KeyProperties.AUTH_BIOMETRIC_STRONG)`).

**B-2. La guarda del caso D no protege las dos funciones que hacen las comprobaciones en pantalla** (comprobado; el hueco es anterior al bloque).
- **Dónde:** `scripts/emulador/subida.sh:125` (`espera_ver`) y `:169` (`pulsa`); `app/src/test/java/app/seguridad/tools/WorkflowHardeningTest.kt`, `exactFunctions`, que solo fija `mira` y `trae`.
- **Cómo falla:** puse `return 0` al principio de `espera_ver`, y aparte hice que `pulsa` no mirase el resultado. En los dos casos `WorkflowHardeningTest` siguió en verde.
- **Qué quedaría sin comprobar:** el texto de la nota, la contraseña de la segunda bóveda y el rechazo de la contraseña ajena. El adjunto y las copias se seguirían comparando byte a byte.
- **Código actual:** el guion de hoy está bien.
- **Arreglo mínimo:** añadir `espera_ver` y `pulsa` a `exactFunctions`, con esas dos mutaciones en la lista.

**B-3. Verde falso si se repite el caso D en el mismo emulador** (hipótesis razonada, no ejecutada).
- **Dónde:** `scripts/emulador/subida.sh:316-323` (`desde_cero`).
- **Cómo falla:** borra las `*.sgbak`, pero no los `Vuelto-N.txt` de una pasada anterior. El selector guardaría «Vuelto-1 (1).txt», y `espera_archivo "Vuelto-1.txt"` encontraría el viejo, que tiene el mismo contenido (`seq 5083 5999`). El `cmp` del adjunto pasaría sin probar nada.
- **Alcance:** en la CI no ocurre, porque el emulador es nuevo cada vez.
- **Arreglo mínimo:** borrar también `Vuelto-*.txt` y comprobar que no queda ninguno.

**B-4. Cobertura perdida al retirar A, B y C** (comprobado leyendo los guiones).
- **Qué falta en el APK de release en ART:** crear una bóveda en la 3.0, añadir una entrada y guardarla, exportar desde la 3.0, y elegir carpeta con la primera copia automática. Antes, `segunda_entrada` guardaba con la versión nueva y volvía a leer en otro proceso. `elige_carpeta` era de la 2.1.2, y la versión nueva escribía su copia en esa carpeta.
- **Qué sí queda:** la 3.0 escribe al importar, y un proceso nuevo lo lee. `fa0-08.sh` acaba en «Crea tu bóveda» y `sonda-google.sh` tampoco crea ninguna.
- **Arreglo mínimo:** al final del caso D, crear en la 3.0 una bóveda con una entrada, cerrar el proceso, reabrir y mirar. O apuntarlo como tarea con nombre de la parte 3, que reescribe esa capa. La copia automática, igual.

**B-5. `CLAUDE.md` contradice el código** (comprobado; el autor lo declara).
- **Dónde:** la línea 38 dice que el `applicationId` antiguo «no cambia y `AppNameTest` lo comprueba», y ya es falso. La 176 (A14, Android 8 a 12) también es vieja.
- **Por qué importa:** R28-1 pide reescribir «No cambian», y todo implementador lee ese archivo.
- **Arreglo mínimo:** poner el identificador nuevo («desde la 3.0; hasta la 2.1.x, el antiguo») y marcar la A14 como retirada en la 3.0.

### Info

- **I-1. Comprobación casi vacía:** `subida.sh:584-586` busca copias `seguridad-antes-de-3-0-`, pero en el caso D no hay carpeta de copias automáticas, así que difícilmente aparecerían. No molesta, pero no debe contarse como prueba.
- **I-2. Lo que el caso D no mira en la 3.0:** el nombre de la segunda bóveda y el del adjunto. Tampoco 2FA, papelera ni «Comprobar una copia» (lo dice el autor). Para 2FA y papelera me basta el diferencial de R28-5.2, si se mantiene como puerta de la parte 3.
- **I-3. Límite de `oldVersionBranches`** (`PlatformSourcesTest.kt:1159`): no ve una versión guardada antes en otra variable (`val v = SDK_INT; v < 33`). Es aceptable; conviene decirlo en su KDoc.
- **I-4. Comentario viejo:** `TrustedChain.kt:15` dice «minSdk is 26».
- **I-5. Casillas del README con `adb … io.github.egt17baa.seguridad`** (entre `:399` y `:550`): son historia de la 2.x. Si alguna se repite con la 3.0, hay que cambiar el identificador; la `:548` (`taskAffinity`) es la más clara.
- **I-6. `backup_rules.xml` y `KEY_IN_STRONGBOX`:** los dos se pueden quedar. El primero ya no tiene efecto. El segundo sigue haciendo falta cuando `KeyInfo` no se puede leer.

## Respuesta a los seis puntos

1. **Identidad: bien.**
   - El identificador antiguo no queda en ningún sitio que rompa algo. La autoridad y el permiso salen de `applicationId`, y ProGuard solo usa `app.seguridad`.
   - Lo que R28-1 deja igual sigue igual.
   - Las dos apps no comparten permisos, filtros ni `taskAffinity`. Las copias completas se borran por id; los `.tmp`, por nombre, son el límite ya aceptado en R28-2.
2. **Caso D: comprueba lo que dice, leído y sin ejecutar.**
   - Rechaza antes la contraseña de la otra bóveda y lee en un proceso nuevo.
   - Mira la nota y la contraseña tras «Mostrar», y compara el adjunto con `cmp`.
   - Compara cada copia con su `vault.bin` byte a byte, y comprueba que la 2.1.2 queda intacta y que la 3.0 sigue funcionando sola.
   - El APK de la 2.1.2 sale de la *release* publicada. `apk-2.1.2.sh` comprueba su SHA-256, un único firmante con la huella antigua, la versión 143/2.1.2 y el commit, que coincide con la etiqueta `v2.1.2`. Lleva un control con un byte alterado.
3. **`minSdk` 33: ninguna rama quitada servía a Android 13 o posterior.**
   - Siguen las de Android 14 (`SecureWindow.kt` y «Transparente»).
   - El portapapeles marca la copia como sensible antes de `setPrimaryClip`, y el borrado no cambia.
   - `ClipboardNoticeTest` solo cubría código retirado.
   - Los permisos y la exclusión de copias del sistema siguen igual.
4. **`--platform 33`:** coherente en los cuatro sitios y atado a `minSdk` por un test. `git apply -R --check` del commit pasa sobre la punta.
5. **Guardas:** fallan cuando deben en lo nuevo del bloque. Los huecos son B-1 y B-2.
6. **Workflow:**
   - `[4k33, 4k]` con `fail-fast: false`, `contents: read`, sin secretos ni artefactos.
   - Las dos imágenes existen en el repositorio de Google para x86_64.
   - Tiempos: 60 min por imagen, con pasos que suman 55 más el arranque. No cambian respecto a antes, pero hay poco margen si la descarga va lenta.

## Qué ejecuté

| Prueba | Resultado |
|---|---|
| Tests dirigidos sobre la punta (9 clases, entre ellas `PlatformSourcesTest`, `AppNameTest`, `WorkflowHardeningTest`, `EarlyExitPipeTest`) | 167 tests, 0 fallos |
| `check-manifest.sh` con el APK de depuración ya compilado | OK. `aapt2` da `minSdkVersion(0x0101020c)=33`, el formato que lee la guarda |
| `check-manifest.sh --release` con un APK de release antiguo de otra rama | Lo rechaza por `minSdkVersion 26` y por el identificador |
| `subida.py autoprueba`, `bash -n` de los guiones, `git apply -R --check` | Bien |

**Mutaciones**, en un *worktree* propio ya borrado:

| Mutación | ¿Detectada? |
|---|---|
| Marca de sensible después de `setPrimaryClip` | Sí (`PlatformSourcesTest`) |
| Rama nueva `SDK_INT >= 31` | Sí (`PlatformSourcesTest`) |
| `--platform 26` en Gradle | Sí (`VersionTest`) |
| Identificador antiguo en `PickerPlaces.kt` | Sí (`AppNameTest`) |
| Guarda de `minSdk` anulada en `check-manifest.sh` | Sí (`EarlyExitPipeTest`) |
| Clave de la huella sin autenticación, o sin invalidación (dos variantes) | **No** (B-1) |
| `espera_ver` vacía | **No** (B-2) |
| `pulsa` sin mirar el resultado | **No** (B-2) |

## Qué no miré

- Nada en un emulador ni en un móvil, y ninguna CI.
- Las suites enteras, `jvm-check`, lint, los tests del núcleo y Miri.
- `--release` sobre un APK de release de esta rama: no hay ninguno compilado.
- `reproducible` y el tamaño de las `.so` con el nivel 33.
- No descargué el APK de la 2.1.2: leí sus comprobaciones, no las ejecuté.

## Revisión experto-seguridad-cripto

- **Huella:** mismas condiciones de clave en Android 13 o posterior (`BiometricVault.kt:138-142`); falta el test (B-1).
- **Portapapeles:** marcado antes de copiar (`Clipboard.kt`, `copyMarked`) y borrado con la misma regla. Al quitar A14 desaparece un secreto que esperaba en memoria.
- **Formatos, alias y prefijos:** sin cambios (`AppNameTest.theIdentityTheFormatsAndTheClipboardLabelDoNotChange`).
- **Copia del sistema:** `allowBackup="false"` y `data_extraction_rules.xml` lo excluyen todo.
- **Origen de la 2.1.2:** suma, firmante, versión y commit, sin credenciales (`scripts/emulador/apk-2.1.2.sh`).

## Revisión Ingeniero Móvil Senior

- **`MainActivity.kt`:** quitar `onPause`/`onResume` es correcto. Solo actuaban por debajo de Android 10, y `onTopResumedActivityChanged` cubre el resto.
- **`mipmap-anydpi`:** los mismos dos archivos, sin el sufijo `-v26`.
- **Ajustes:** `appJson` ignora claves desconocidas (`core/Json.kt:9`), así que quitar el campo del aviso no rompe la lectura.
- **Pruebas en dispositivo:** faltan las de B-4.

## Revisión Doctor Rust PhD

- Sin cambios en `nucleo/`: ni código, ni `unsafe`, ni `Cargo.lock`, ni firmas JNI.
- El nivel del NDK es igual al `minSdk`, que es lo recomendado (`gradle/nucleo.gradle.kts:84`, `scripts/publicar/reproducir.sh:52`, `build-apk.yml:938` y `:1013`). Las páginas de 16 KB se siguen pidiendo.
- Por medir en la CI: tamaño de las `.so`, `reproducible` y FA0-10 en API 33. Si algo cambia, vuelve al director (R34-1).

## Textos para el Abogado Digital (revisión final)

- `README.md:91`: «Admite JPEG, PNG y WebP; HEIC, HEIF y AVIF. Estas tres se guardan…» queda raro al quitar las versiones. Propuesta: «Admite JPEG, PNG, WebP, HEIC, HEIF y AVIF. Las tres últimas se guardan como JPEG…».
- Los siete textos sin redacción literal suya que lista el autor en su informe.
- Que sepa que O-2 y parte de O-1 no entran, por decisión del dueño del 24-12-2026.

## Para `progress.md`

> **Revisión del bloque previo a la parte 3 (24-12-2026, sobre `26ebb5a2`):** se puede unir con cambios menores; sin Críticos, Altos ni Medios. Bajos: B-1, ningún test fija las condiciones de la clave de la huella (`BiometricVault.kt:138-142`); B-2, `WorkflowHardeningTest` no ve `espera_ver` ni `pulsa` vaciadas en `subida.sh`; B-3, `desde_cero` no borra los `Vuelto-*.txt` (solo afecta al repetir en el mismo emulador); B-4, sin A, B y C ya no se prueba en ART crear una bóveda, guardar una entrada, exportar ni la copia automática en la 3.0; B-5, `CLAUDE.md:38` y `:176` están viejos (R28-1). 167 tests dirigidos en verde; de las mutaciones, detectadas cinco y no detectadas las de B-1 (dos) y B-2 (dos). Nada ejecutado en Android: la puerta sigue siendo la CI entera sobre la punta (caso D, FA0-10 y FA0-08 en API 33, `reproducible` y tamaño de las `.so`).
