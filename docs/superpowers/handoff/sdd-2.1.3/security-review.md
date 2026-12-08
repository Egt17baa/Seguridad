# 2.1.3: `security-review` (8-12-2026)

**Alcance:** `git diff origin/main...HEAD -- app/` en la rama `ccr-ad702c64-hbv0n0`, hasta `25a7289`. Los documentos quedan excluidos por las reglas de la skill.

**Resultado:** ningún hallazgo con una confianza de 8 o más. No hizo falta filtrar falsos positivos.

## Por qué

- **Bloqueo:** el `LaunchedEffect` quitado solo leía `store.lockEpoch` para pedir el foco una vez por apertura (`focusedOpening`). Las comprobaciones de la época que protegen las escrituras no cambian (`VaultList.kt:447, 501, 676, 702, 723`).
- **Estado guardado:** no hay ningún `rememberSaveable` ni `Bundle` nuevo. `list.query` sigue en el ViewModel. El campo quitado era un contador `Int`.
- **Teclado:** `NoLearningInput` sigue cubriendo toda la interfaz (`MainActivity.kt:69`, `ui/NoLearningInput.kt:19`), y el campo mantiene `autoCorrectEnabled = false`. El teclado se abre solo menos veces, no más.
- **Portapapeles, registros, criptografía y validación:** el cambio no los toca.

## Revisión experto-seguridad-cripto

No cambian la criptografía, el bloqueo ni cómo se tratan los secretos (`VaultList.kt:540-551`).

## Revisión Ingeniero Móvil Senior

En Compose solo se quita código (un `FocusRequester` y un `LaunchedEffect`). No afecta al ciclo de vida ni al estado guardado.
