# 2.1.3: `code-review` (alto, 8-12-2026)

**Alcance:** `origin/main...HEAD` en la rama `ccr-ad702c64-hbv0n0`, hasta `0499ccb`.

**Resultado:** cuatro menores, ninguno importante. Se arreglaron todos en `25a7289`, por la regla de los menores.

1. **`VaultList.kt:547`.** `showKeyboardOnFocus = false` puede no tener efecto en el `OutlinedTextField` de `String`. Se dejó un comentario que dice que nada depende de él (F-3 de la auditoría: queda para la limpieza de la 3.0).
2. **`SearchFocusSourceTest`.** Miraba todo `VaultList.kt`. Ahora mira solo el bloque `item(key = "search")`, con la guarda `SEARCH_LABEL`, y se comprobó con un mutante (`focusRequester(focus)` en la búsqueda: RED).
3. **El diseño de la 2.0.** «Buscador listo» (líneas 14 y 130) lleva la nota de «superado por la 2.1.3».
4. **El diseño de la 2.1.3, «Proceso».** Decía «un solo commit». Ahora dice dos commits, en la rama que también lleva los documentos de la 3.0.

Suite `./gradlew -p jvm-check test`: en verde después de los arreglos.
