# Cotejo de la parte 3, primera entrega: C-10 a C-17, R46, R47 y el Abogado

Plan cotejado: el archivo tal como está hoy (`1b940c7a`, según tu aviso; no he comprobado el hash). Solo lectura: no he compilado ni ejecutado nada.

**Veredicto: lo pedido está aplicado y los textos literales coinciden. Solo C-17 queda a medias.** Para programar faltan reglas que ni el director ni el plan escribieron.

| Bloque | Cotejo | ¿Se puede empezar? |
|---|---|---|
| **A** (3.4, 3.5, 3.6 pasos 1 y 3) | Cotejado | **Sí.** En la 3.4, resolver A1 a A5 antes de su paso 2. La 3.5 (paso 2) y la 3.6 (pasos 1 y 3) necesitan la variante de la 3.4 |
| **B** (3.1, 3.7, 3.2, 3.3, 3.6 paso 2) | Cotejado | **Todavía no.** Antes, B1 a B9. La 3.6, paso 2, sí, con el caso D en verde |
| **C** (3.8) | C-17 a medias | **En parte.** Las estructuras y el lector, sí. El diferencial y ART esperan a C1; el `Int` de la línea 599, al director |

**La segunda entrega (C-1 a C-9, C-18 a C-31, las notas del diseño y las contradicciones) no está hecha ni empezada.** Este informe cierra mi ejecución: hay que volver a lanzarme. Hasta entonces, la 3.9 en adelante sigue parada (R48).

Abreviaturas:
- **P** = `/home/user/clavero-parte-3/docs/superpowers/plans/2026-12-24-clavero-3.0-parte-3.md`
- **VS** = `/home/user/clavero-parte-3/app/src/main/java/app/seguridad/vault/VaultStore.kt`
- Las demás rutas, desde `/home/user/clavero-parte-3/`. Los tests sin ruta están en `app/src/test/java/app/seguridad/`.

## 1. Tabla

| Punto | Estado | Línea del plan |
|---|---|---|
| **C-10**, texto de R47 | Cumplido, literal | P399 |
| C-10, solo el formato aparta; test | Cumplido | P395, P410 |
| C-10, mismo sello y sufijo | Cumplido | P397, P409 |
| **C-11**, los tres textos de R47 | Cumplido, literal | P431, P434, P435 |
| C-11, filas `COPY_NO_MEMORY` e `IMPORT_NO_MEMORY` | Cumplido | P432, P433 |
| C-11, «vale solo si…» | Cumplido | P439, P444, P447 |
| C-11, la 3.22 entera | Cumplido. Texto idéntico al del plan general, línea 446 | P440-442, P909 |
| **C-12**, cuatro frases | Cumplido, literal | P457-460 |
| C-12, CR-6 a la 3.13; regla de A6 | Cumplido | P462 |
| **C-13**, paso 0 | Cumplido | P494 |
| C-13, agujas | Cumplido | P475-482 |
| C-13, límite R-13 | Cumplido | P490 |
| C-13, bloqueada, y la frase retirada | Cumplido | P487 |
| C-13, JVM | Cumplido | P488 |
| **C-14** | Cumplido | P510 |
| **C-15**, pasos 1, 2 y 2 bis | Cumplido | P518, P519, P520 |
| **C-16 y R46**, lista de borrado | Cumplido: están todos los nombres de R46 | P531-538 |
| R46, lo que se conserva | Cumplido | P544-547 |
| R46, tabla de textos | Cumplido, literal | P553-556 |
| R46, `BackupCheckTexts`, privacidad, `CLAUDE.md` | Cumplido | P558 |
| C-16, `MatrizDeGuardadoTest` | Cumplido (es el paso 2, no el 3; sin efecto) | P561 |
| C-16, excepción del test de fuentes | Cumplido, pero no basta (B1) | P560 |
| **C-17**, enumerados, `Int`, booleanos | Cumplido | P591, P589, P592 |
| C-17, mutaciones; archivo exterior; `Texto` | Cumplido | P632; P596; P597 |
| C-17, `getrandom` | **A medias:** lo de ART está en P628, sin paso, test ni forma de llamarlo | P601-628 |
| **Abogado O-1** | Cumplido, literal. Omite «la nota no cambia» (menor) | P603-605 |
| **O-2** | Cumplido | P607 |
| **O-3**, comentario, seis líneas, función, cabecera y test | Cumplido, literal | P608-622 |
| **R-1**, **R-2** | Cumplido; R-2, literal | P623; P624-626 |
| **§5**, 1: Ajustes | Cumplido | P564 |
| §5, 2: la 3.1 | Cumplido | P411, P417 |
| §5, 3: la 3.2 | Cumplido | P447 |
| §5, 4 y 5: `COPIA_HECHA_SIN_IMPORTAR` y `GUARDADO` | Cumplido | P458, P459, P464, P467 |

R-3 del Abogado es del dueño: con razón, no entra.

**Lista de borrado contra el código:** existen todos los nombres. Dos referencias no son correctas:
- P534 pone usos en `SettingsScreen.kt`, y no hay ninguno.
- Lo de `ImportScreen.kt` no es de `Opening.kt`: usa `store.coreCopyRefusal()` (`:355`, `:398`).

## 2. Defectos comprobados que obligan a decidir

### Bloque A

**A1. Media. El recorrido no crea lo que busca.** P473 no crea adjunto ni identidad, y P479 busca la clave de un adjunto y la semilla. Esas agujas no pueden aparecer, y su verde no diría nada.
- *Mínimo:* el recorrido añade un adjunto, una identidad y un 2FA. Falla si una aguja no se registró.

**A2. Media. Faltan archivos en P471.**
- `gradle/nucleo.gradle.kts:118-125`: sin una rama para `mergeCanarioJniLibFolders`, la variante empaqueta la `.so` normal. Hacen falta también su `cargoAndroidCanario` y su carpeta.
- `tools/AppNameTest.kt:130-136`: lista exacta de `applicationIdSuffix`; quedará en rojo.
- También listan variantes o trabajos `SourceTextsTest:73-78`, `PublicarTest:301` y `WorkflowHardeningTest`.

**A3. Media. «`check-manifest.sh` no cambia» (P499) es ambiguo.**
- El script conoce las variantes una a una (`scripts/check-manifest.sh:113-116`), y `AppNameTest:144` lo exige para cada variante de su lista.
- Un paquete desconocido pasa por todas las comprobaciones y falla.
- *Mínimo:* se añade la línea de `canario`; lo que no cambia es el resultado con el APK de *release*.

**A4. Baja. «Las pilas de los hilos del núcleo» (P487) aún no tienen hilos:** `NucleoHilos` llega en la 3.12.
- *Mínimo:* hasta entonces, todas las pilas del proceso.

**A5. Baja. Sin definir:**
- «copia» (portapapeles o `.sgbak`);
- por qué capa se busca y se abre la ficha sin `MainActivity`;
- qué cuenta como «mostrado» en el `hprof`;
- «perfil *release*»: `pruebaAbort` parte de `debug` sin depuración, así que debe de ser el de cargo.

**A6. Baja. 3.6, paso 1:**
- `plainTitle` y el `Collator` son privados en `EntryQuery.kt`: ¿se abren o se duplican?
- `hosts.txt` es uno solo para dos API: falta qué hacer si difieren.
- Falta el formato de los empates.
- En el paso 3 falta el valor del tope del montón.

**A7. Baja. P525 está desfasada:** manda al director la lista de la 3.7 y los textos, ya decididos en R46 y R47. Además, la puerta del tramo 0 va escrita antes de la 3.7, que es de ese tramo (P343).

La 3.5 no tiene ambigüedades que la bloqueen.

### Bloque B

**B1. Alta para el proceso. `SubidaEnElSitioFuenteTest` (P560) no puede quedar en verde tal como está escrito.** Falla «mientras exista uno de esos nombres en `app/src/main`», y estos se quedan:
- `held`: variable en `imports/ImportKdf.kt:112` y `tools/qr/QrHandoff.kt:115`, y decenas de comentarios;
- `upgraded`: se conserva en `Vault.kt:356` (P546);
- `UPGRADE_*` casa con `UPGRADE_COPY_PREFIX` y los nombres que se conservan en `AutoBackup.kt`. La excepción solo cubre el literal.
- *Mínimo:* lista cerrada de nombre y archivo, sin mirar comentarios.

**B2. Alta. 3.1: `Locked` con `vault` nulo deja apartar una bóveda sana.**
- *Precondición:* `SIN_MEMORIA` al arrancar, con el archivo bien.
- `checkCanReplace` (VS:1945) y `createLocked` (VS:697) solo se paran si `vault != null`. Con `vault` nulo, crear o importar seguiría hasta `keepAside`.
- `unlockLocked` (VS:807) vuelve en silencio con `vault` nulo: «abrir vuelve a leer» no dice dónde.
- No he comprobado que la interfaz ofrezca crear o importar en ese estado; la guarda tiene que estar en el almacén.
- *Mínimo:* los dos rechazan `Locked` sin cabecera, y `unlockLocked` lee el archivo si falta. Con un test para cada uno.

**B3. Media. 3.1: el mismo efecto con `IOException`.** `load` da `NoVault` (VS:498-499) y crear aparta el archivo. Choca con «solo el código de formato aparta» (P395), y el plan no lo nombra.
- *Mínimo:* el mismo estado que `SIN_MEMORIA`, o una excepción escrita.

**B4. Media. 3.1: `beforeCreate()` corre antes de `keepAside()`** (VS:708-709) y cambia los ajustes de las copias. Si no se puede apartar, no hay forma de deshacerlo. El plan exige los ajustes como estaban solo al importar (P405).
- *Mínimo:* apartar primero, o deshacer también al crear.

**B5. Media. 3.2: el texto de guardar no llegaría a la pantalla.** `storeSaveErrorText` (VS:2282-2290) solo deja pasar límites, `OrganizeRefused` y una lista cerrada de `IllegalStateException`. Un `CryptoFailure` da el texto genérico.
- *Mínimo:* incluir ahí la función y su test.

**B6. Media. 3.2: orden entre `applyImport` y `modifyData`.** El primero pasa por el segundo (VS:1342). Si los dos llevan `sinMemoria`, gana el de dentro y nunca sale `IMPORT_NO_MEMORY` (P433).
- *Mínimo:* el texto se pasa como parámetro.
- `changeMaster` (VS:1740-1763) guarda por su cuenta y no está en la lista de P421.

**B7. Media. La 3.2 usa algo que crea la 3.3.** P439 pide `NO_SE_SABE`, que nace en la 3.3 (P453), posterior en el carril (P352). Tampoco se dice qué frase exacta sale, porque quedarse sin memoria no es un `INTERNO`, ni si ya se bloquea la sesión, que es R3 y llega en la 3.13.
- *Mínimo:* crear `Sabido` en la 3.2, o ponerla detrás.

**B8. Media. 3.7: falta decir dónde se rechaza una v2 o v3 suelta** (P562). Si se rechaza en `VaultCrypto.unlock`, deja de importarse una copia antigua: `replace` usa la misma función (VS:2012).
- *Mínimo:* en `VaultStore.unlockLocked`, antes de derivar. Y decir qué pasa con un archivo sin versión.

**B9. Media. Tests que cambian y no se nombran.** R49.2 manda al director los valores esperados que cambien en los tests de `vault/`.
- **3.7:**
  - `vault/VaultFileWritesSourceTest.kt:39, 52-60` exige `onDiskStill = null` tras cada escritura;
  - `VaultStoreTest:450, 1092-1114, 1260`; `ErrorTextsTest:58-61, 119`; `PasswordMarkTest:119`;
  - `FinalLegalReviewTest:91-92`; `ToolTextsTest:236`; `EntryHistoryTest:233`;
  - probablemente, `BorradosTest:210-224`.
- **3.1:** `InternoTest:311-335` bloquea el nombre `.bad-5000`; con el sufijo `-2` cambia de resultado.
- **3.2:** `InternoTest:285, 399, 429, 445, 458` espera hoy `OutOfMemoryError`.

**B10. Baja. Nombres que quedan colgados tras la 3.7.** Casi todos los delata la compilación:
- `pendingUpgrade`, `upgradeCopying`, `upgradeRefusal`, `upgradeAutoCopy*`, `upgradeDone*`, `completeUpgradeLocked` y `upgrade`;
- `coreCopyPending`, `coreCopyBlocking`, `coreAutoCopy*`, `coreCopyNotice*`, `completeCoreLocked` y el parámetro `core`;
- `_needsMaster`, `ContactsGate`, `MasterPrompt` y `CORE_TEMP_NAME` (`AutoBackup.kt:137`);
- las guardas de VS:1179-1185, 1396 y 1947-1949, y la lista de VS:2287.

La compilación **no** delata `ATTACHMENT_NOT_COPIED` y `attachmentNotCopied` (VS:2333-2337).

`AutoBackup.kt:146, 1295, 1339` figuran como «se conserva», pero llevan también la parte de la 3.0, que hay que quitar.

La rama antigua de `VaultCrypto.changeMaster` se queda: la prueba `CaracterizacionTest:520-535`.

**B11. Baja. 3.3, referencias falsas:**
- `NucleoFuenteTest.kt:220` es el final de una función auxiliar.
- «El test que hoy fija que no los tiene» (P467) no aparece en `app/src`: la única mención en los tests es `:779`, que fija el texto.
- `InternoTest.kt` ya existe.
- Falta decir qué texto de A6 se usa.

### Bloque C

**C1. Media. Ni el diferencial ni ART tienen por dónde llamar a Rust.** `JsonBovedaDiferencialTest.kt` corre en la JVM, pero P574 no nombra `jni/mod.rs` ni ninguna entrada. Lo mismo para probar `azar::llenar` en ART (P628).
- *Mínimo:* entradas bajo `test-rng` y bajo la *feature* de una variante de prueba, con su nombre, y que la `.so` publicada no las lleve.

**C2. Media. La regla de `Long` (P590) no da la condición exacta.** `CaracterizacionTest` fija que:
- `18446744073709551621` se acepta en `revision` (`:562`);
- `9223372036854775808`, `5e19` y `1e19` se rechazan (`:556`, `:597`).

*Mínimo:* escribir el algoritmo observado, dígito a dígito.

**C3. Baja. Dependencia que falta en el grafo:** la regla del UTF-8 espera al paso 6 de la 3.5 (P594), y P350-362 no tiene esa flecha. Lo demás de la 3.8 no espera.

**C4. Baja. Sin definir:** `Archivo`, `Datos` y `DatosRef`; en qué test se fija «antes» cada regla, ya que `CaracterizacionTest` no se toca; y los dos `Cargo.lock` (`nucleo/` y `nucleo/fuzz/`), que faltan en «Archivos».

**C5. Baja. R-1:** el test debe saltarse `nucleo/target`. El alcance que dio el Abogado no mira `app/build.gradle.kts` ni `gradle.properties`.

## 3. Vectores teóricos (piden verificación externa)

- **`/proc/self/mem` en una app no depurable** puede no abrirse. El paso 0 de la 3.4 lo cubre.
- **`String(bytes, UTF_8)` en ART** puede sustituir de otra forma que la JVM. La 3.5, paso 6, lo cubre.
- **`renameTo` sobre un destino que existe** lo sustituye. Lo cubre `nuncaSustituyeOtroApartado`.

## 4. No comprobado

- El diff del plan frente a su versión anterior, los registros de la CI y el comportamiento en un emulador.
- Que `backup-2.1.2.sgbak` tenga 4 entradas; `AutoBackup.kt:941, 1275`; los modos de `Medidas.kt`; qué entradas faltan en `PuenteSolo`.
- Las líneas del README que nombran las copias de antes de la 2.0 y la 3.0.
- No he leído los `SKILL.md` que pide `CLAUDE.md`: las tres secciones que siguen salen del código y de los documentos.

## Revisión experto-seguridad-cripto
- Lo de más peso es B2 y B3: la tarea que protege la bóveda antigua deja dos caminos para apartar una sana. El archivo no se borra, pero deja de abrirse.
- `getrandom`: atribución y prohibiciones, literales; el fallo da `Interno`, nunca ceros (P628, P633).
- Los datos fijos de `DatosFijosTest` son una bóveda v4 (`:248`): la 3.7 no los rompe.

## Revisión Ingeniero Móvil Senior
- B5: sin tocar `storeSaveErrorText`, el usuario ve el texto genérico aunque el almacén dé el bueno.
- A2: sin su rama en `gradle/nucleo.gradle.kts:118-125`, la variante mediría otra `.so`.

## Revisión Doctor Rust PhD
- C1 es lo que impide ver en rojo el paso 1 de la 3.8.
- C2: sin el algoritmo exacto del desbordamiento, el diferencial fallaría, o la regla se escribiría para contentar al test.
- La *feature* `canario` ya existe y la CI la prueba (`build-apk.yml:868`); `comprobar-so.sh` ya busca su marcador (`:1011`).

## Textos para el Abogado Digital (revisión final)
- Ninguno nuevo. Siguen R46, R47, `KDF_OUT_OF_MEMORY` y `docs/privacidad.html:45-46`.
- Si B7 pide una frase para «sin memoria tras empezar a escribir», es un texto nuevo: director (R49.8) y Abogado.

## Para `progress.md`

> **Cotejo de la parte 3, primera entrega (R49, 24-12-2026):** C-10 a C-17, R46, R47 y el dictamen de `getrandom`, aplicados al plan; textos literales comprobados. A medias, C-17: la prueba de `getrandom` en ART no tiene paso ni entrada del puente. **Bloque A:** cotejado, puede empezar; antes del paso 2 de la 3.4, el recorrido crea adjunto, identidad y 2FA, y se añaden `gradle/nucleo.gradle.kts`, `AppNameTest` y la línea de `check-manifest.sh`. **Bloque B:** cotejado, pero antes de programar hay que cerrar B1 a B9; los de más peso, que `Locked` sin cabecera (y un `IOException`) no permita apartar una bóveda sana, y que `SubidaEnElSitioFuenteTest` lleve una lista cerrada. **Bloque C:** faltan la entrada del puente para el diferencial y la condición exacta de `Long`; el `Int` de la línea 599 sigue con el director. Pendiente la segunda entrega: C-1 a C-9, C-18 a C-31 y las notas del diseño.
