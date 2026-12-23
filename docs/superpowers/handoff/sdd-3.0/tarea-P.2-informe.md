# 3.0, tarea P.2: la pantalla sin núcleo, con tema claro y oscuro (informe)

22-12-2026. Rama `local/parte-P`. Código en `5a5999d2`. Encargo: «Tarea P.2» de `docs/superpowers/plans/2026-12-22-clavero-3.0-parte-P.md`, con R15-1 (punto 4) del director.

**Estado:** hecho, salvo la ejecución a mano de la CI (paso 2). **El guion cambiado no se ha ejecutado nunca en un emulador:** aquí no hay KVM.

## Qué hay

- `scripts/emulador/fa0-08.sh:46`: dentro del control (el APK sin su núcleo), para `night no` y `night yes`: pone el tema, comprueba que Android lo tiene, cierra la app, la abre y espera el texto `NUCLEO_NO_CARGA`.
- `WorkflowHardeningTest` (`bothThemes`): ese bucle, exacto, y antes de los detectores. Cinco copias alteradas lo hacen fallar: sin `no`, sin `yes`, sin esperar el texto, sin comprobar el tema y sin cerrar la app.
- `NucleoAbiSourceTest`: la pantalla usa `darkColorScheme()` y `lightColorScheme()` sin argumentos, según `isSystemInDarkTheme()`, y ningún color propio. Siete copias alteradas.

## Pruebas

- **Rojo:** `theEmulatorJobIsManualReadOnlyAndHasItsControls` falla sin el bucle. `NucleoAbiSourceTest` nace en verde, como decía el plan; su rojo son las copias alteradas.
- **Verde:** los dos, en `:app:testDebugUnitTest`. `WorkflowHardeningTest`, también en `jvm-check`.
- **El bucle, con un `adb` falso:** pasa si todo va bien; falla si Android no cambia de tema y si el texto no sale con el oscuro.
- La salida `Night mode: no` / `Night mode: yes` está comprobada en el código de Android 16 (`UiModeManagerService.java`, `printCurrentNightMode`, `android16-release`).

## Cambios sobre el plan

- El guion **comprueba** el tema con `cmd uimode night`. El plan solo lo ponía: si la orden no hiciera nada, el control pasaría sin haber visto los dos temas.

## Lo que solo puede decir la CI

- Que la pantalla sale con los dos temas en `emulador` (`aosp_atd`) y en `emulador-16k` (`google_apis_ps16k`): los dos usan `fa0-08.sh`.
- El emulador se queda en oscuro para el resto del guion. Las comprobaciones siguientes buscan textos, no colores.

## Ronda de arreglos (H-3 y H-4 de `tarea-P.2-P.3-revision.md`)

- **H-3:** `NucleoAbiSourceTest` compara la lista exacta de `import` de `NucleoAbi.kt`, exige un solo `MaterialTheme(` y un solo `Surface(Modifier.fillMaxSize())`, y rechaza `background`, `alpha`, `LocalContentColor`, `provides` y los nombres completos de `androidx.`. Rojo antes: con las expresiones anteriores se escapaban las cinco copias de la revisión. Hay una sexta, con un `import` de más.
- **H-4, sin cambios.** `am get-config` escribe la configuración global del sistema (`ActivityManagerShellCommand.runGetConfig`, `android16-release`), no la de la actividad. No probaría con qué tema arranca la app, y aquí no hay emulador para ver si añade algo a `cmd uimode night`.

## Revisión experto-seguridad-cripto

- No hay criptografía ni secretos. Al registro salen textos fijos; la pantalla no se vuelca ni se captura.
- Sigue usándose solo la clave pública de prueba (`comprobar_apk`). Sin hallazgos.

## Revisión Ingeniero Móvil Senior

- `am force-stop` antes de abrir (`fa0-08.sh:49`): el proceso nuevo lee el tema al arrancar, y no se mide una recreación de la actividad.
- El `pid` para SIGABRT se lee después del bucle, así que es el del último arranque.
- El contraste no se mide (R15-1): se apoya en los esquemas de Material (`ui/NucleoAbi.kt:35`).

## Revisión Doctor Rust PhD

No aplica: no se toca `nucleo/`, el puente ni ningún `unsafe`.

## Textos para el Abogado Digital (revisión final)

Ninguno.
