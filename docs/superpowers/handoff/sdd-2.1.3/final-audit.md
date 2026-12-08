# 2.1.3: auditoría completa (8-12-2026)

**Alcance:** rama `ccr-ad702c64-hbv0n0` frente a `origin/main` (base común `1ac2684`, la que dice `CLAUDE.md`), hasta `2d8cd0d`. Proporcionada al cambio, como pide el plan (`docs/superpowers/plans/2026-12-08-clavero-2.1.3.md`, tarea 3, paso 3) y el diseño (`docs/superpowers/specs/2026-12-08-clavero-2.1.3-design.md`, «Proceso»). Skills: `experto-seguridad-cripto`, `auditoria-seguridad-movil` (OWASP MASVS v2) y `auditoria-seguridad`. Revisión del propio proyecto; no es una auditoría independiente.

**Lo que cambia en el código:** `ui/screens/VaultList.kt` solo quita líneas (el `FocusRequester`, el `LaunchedEffect` que pedía el foco una vez por apertura y el campo `EntryListViewModel.focusedOpening`); `versionName` 2.1.3 (`app/build.gradle.kts:35`); los tests `AppNameTest` (la versión) y `SearchFocusSourceTest` (nuevo). Ni el manifiesto ni las dependencias cambian (no están en `git diff --stat`). Los documentos de la 3.0 que lleva la rama solo se miraron por nombres de modelos y datos personales.

**Límites:** no se ejecutó Gradle (encargo), así que los tests no se han visto pasar aquí. La causa del teclado (el foco en «Buscar» al cerrarse el diálogo de la huella) es una hipótesis sin reproducir en el móvil: esta auditoría muestra que el cambio no rebaja la seguridad, no que arregle el síntoma. Eso lo dicen las pruebas del dueño en el móvil.

## Veredicto

**Se puede publicar**, con el arreglo de F-1 en el README (un texto de prueba) y siempre que pasen los tests de la CI y las pruebas del dueño en el móvil («Pruebas de la 2.1.3»), como ya dicen las notas. Ningún hallazgo de seguridad.

## Hallazgos

### [Bajo] F-1 · La prueba «volver de otra app con la bóveda abierta» no se puede hacer a pantalla completa

- **Ubicación:** `README.md:537`; también `docs/superpowers/plans/2026-12-08-clavero-2.1.3.md:26` y `:99`, y el diseño `2026-12-08-clavero-2.1.3-design.md:33`.
- **Evidencia:** la fila dice «volver de otra app con la bóveda abierta (con un bloqueo que no sea «Al salir»): no sale el teclado». Pero salir de la app bloquea siempre, sea cual sea el ajuste de bloqueo: `MainActivity.kt:146` llama a `container.lockOnLeave()` en cada `onStop` (salvo un selector o el escáner de la app, o un giro), y `AppContainer.kt:254-257` bloquea con `LockReason.LEFT_APP` sin mirar el ajuste. El propio README lo dice en `README.md:68` («al salir de la app se bloquea siempre…»). Es el mismo error que corrigió la nota B-4 del diseño de la 2.0 (`2026-11-12-clavero-2.0-design.md:127`).
- **Riesgo:** ninguno de seguridad. Es una prueba que no se puede hacer como está escrita, y el dueño podría darla por buena sin probar el caso que sí existe (la bóveda abierta mientras otra app tiene el foco).
- **Arreglo propuesto (README:537):** «- [ ] 2.1.3, volver de otra app sin bloquear: en pantalla dividida o en ventana flotante, tocar la otra app y volver a Clavero; y, a pantalla completa, elegir un archivo (por ejemplo, «Adjuntar») y volver: no sale el teclado. (A pantalla completa, salir de Clavero bloquea siempre; al volver es la prueba de abrir con la huella o con la maestra.)». En el plan (`:26`, `:99`) y el diseño (`:33`), el mismo matiz.
- **Verificación:** la fila nombra pantalla dividida, ventana flotante o un selector, y no un ajuste de bloqueo.

### [Info] F-2 · La prueba del manifiesto atribuye la comparación al script

- **Ubicación:** `README.md:533` (y el plan, `:95`).
- **Evidencia:** «`bash scripts/check-manifest.sh --release` sobre el APK firmado solo cambia en `versionName` y `versionCode` frente a la 2.1.2». El script comprueba el manifiesto contra su lista fija y pasa o falla (`scripts/check-manifest.sh:4-31`); no compara con la 2.1.2.
- **Arreglo propuesto:** como la fila de la 2.1.2 (`README.md:505`): «…`bash scripts/check-manifest.sh --release` sobre el APK firmado pasa con los mismos permisos de la 2.1.2; frente a la 2.1.2, el manifiesto solo cambia en `versionName` y en el `versionCode` (lo pone la CI).».

### [Info] F-3 · `showKeyboardOnFocus = false` se queda sin función conocida

- **Ubicación:** `VaultList.kt:549`.
- **Evidencia:** sin foco automático, el indicador ya no hace falta, y el comentario (`:544-548`) dice que nada depende de él. El diseño decidió dejarlo («inofensivo»). No pide cambio; queda apuntado para la limpieza de la 3.0.

## Lo que se comprobó (sin hallazgos)

- **Bloqueo y épocas:** el `LaunchedEffect` quitado solo leía `store.lockEpoch` para recordar la apertura ya enfocada; no protegía nada. Las épocas que protegen el trabajo lanzado siguen igual (`VaultList.kt:447, 501, 676, 702, 723`). No queda ninguna referencia a `focusedOpening`, `requestFocus` ni `FocusRequester` en `app/src/main/java`.
- **F-4 (búsqueda y filtros en el ViewModel, borrados al bloquear):** `list.query` sigue en `EntryListViewModel`; `reset()` (`VaultList.kt:350-358`) borra la búsqueda, el filtro, la posición, la caché y la selección, y corre en cuanto la bóveda deja de estar abierta (`VaultList.kt:290`). Sin `rememberSaveable` ni `Bundle` nuevos.
- **Teclado:** `NoLearningInput` sigue envolviendo toda la interfaz (`MainActivity.kt:69`, `ui/NoLearningInput.kt:19`) y el campo mantiene `autoCorrectEnabled = false` (`VaultList.kt:549`). El cambio hace que el teclado se abra menos, no más.
- **FLAG_SECURE:** sin cambios (`android/SecureWindow.kt:24`).
- **MASVS-STORAGE:** no se guarda nada nuevo, ni en disco ni en estado guardado; el campo quitado era un contador `Int` en memoria.
- **MASVS-PLATFORM:** manifiesto, permisos, componentes exportados e *intents*, sin cambios (el manifiesto no está en el diff). Sin superficie nueva de entrada.
- **MASVS-CODE:** sin dependencias nuevas ni cambios de compilación salvo `versionName`. `SearchFocusSourceTest` mira solo el `item(key = "search")` (con una guarda que exige `SEARCH_LABEL` dentro) y el archivo entero para `focusedOpening`; falla con el código anterior, que tenía `requestFocus` y `FocusRequester` en ese bloque.
- **CRYPTO, AUTH, NETWORK:** el cambio no los toca. La huella no cambia; solo lo que pasa en la lista después de abrir.
- **Accesibilidad:** sin foco de entrada al abrir, TalkBack empieza donde lo decide el sistema; la prueba del README lo cubre.
- **Flujos de Maestro:** ninguno escribe en «Buscar» ni espera el foco (búsqueda en `.maestro/`).
- **Lo publicado dice la verdad:** el párrafo «La 2.1.3» (`README.md:93`) y las notas (`docs/superpowers/handoff/2026-12-08-clavero-2.1.3-notas.md`) dicen un solo cambio, sin formato, permiso, conexión, componente exportado ni dependencia nuevos, y es así. «Acerca de» enseña `BuildConfig.VERSION_NAME` (`SettingsScreen.kt:814`), así que dirá «Clavero 2.1.3». No queda en el README, la ficha, la política ni la web (`gh-pages`) ninguna frase sobre la búsqueda lista al abrir. `CLAUDE.md` (fase 2.1.3) coincide con la rama, la base y los documentos. El diseño de la 2.0 marca como superados por la 2.1.3 el «buscador listo» (`2026-11-12-clavero-2.0-design.md:14` y `:130`).
- **Nombres de modelos y datos personales:** ningún archivo cambiado por la rama ni ningún mensaje de commit nombra un modelo (la misma lista que usa `PublishedFilesNameNoModelTest`). No aparece ningún dato personal del dueño; solo su seudónimo. Los commits de la rama no llevan el correo del dueño.

## Revisión experto-seguridad-cripto

El cambio solo borra código de interfaz que no protegía nada. La criptografía, la huella, el bloqueo (`MainActivity.kt:146`, `AppContainer.kt:254-257`), las épocas que invalidan el trabajo tardío (`VaultList.kt:447, 501, 676, 702, 723`) y el borrado de la búsqueda al bloquear (`VaultList.kt:290`, `350-358`) quedan igual. Sin secretos en estado guardado, sin registros y sin portapapeles nuevos. Ningún hallazgo de seguridad; F-1 y F-2 son de documentación.

## Revisión Ingeniero Móvil Senior

En Compose se quitan un `FocusRequester` y un `LaunchedEffect(Unit)` dentro de un `item` de `LazyColumn`, sin tocar el ciclo de vida, el giro (`configChanges` de la 1.4.2) ni el estado del ViewModel. El `OutlinedTextField` conserva su valor en `list.query` (`VaultList.kt:543`). El test de fuente es la herramienta adecuada sin Robolectric; el comportamiento real del teclado (que depende del IME y de la ventana) solo se ve en el móvil, y las pruebas del README lo cubren, con F-1 corregido.

## Textos para el Abogado Digital (revisión final)

- `README.md:93`, el párrafo «La 2.1.3».
- `README.md:531-539`, «Pruebas de la 2.1.3», con los textos nuevos que proponen F-1 y F-2 si se aplican.
- `docs/superpowers/handoff/2026-12-08-clavero-2.1.3-notas.md`, las notas de GitHub y las «Novedades» de Play.
- Sin cambios en la política (`docs/privacidad.html`), la ficha ni la interfaz: ningún texto visible de la app cambia.
