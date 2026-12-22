# El director: el final del cierre de la parte 1

22-12-2026, rama `ccr-ad702c64-hbv0n0`, con la ronda a medio confirmar (`d3dc27b9` y cambios sin confirmar en el árbol). Solo lectura: no he ejecutado tests, Gradle ni `cargo`. Lo comprobado es por lectura; las reproducciones son las de los informes.

**Resumen:** CS-1 a CS-3 son Menores, pero el arreglo de CS-2 se repasa como si fuera Importante. Apruebo ese arreglo tal como está en el árbol, con un test más. El Abogado tiene razón en O-4. Tu plan para `security-review` vale, y es su último intento en esta parte. Abajo va la lista cerrada de lo que falta y la regla de lo que ya no abre otra ronda.

## Lo comprobado

- **CS-1, cierto.** `nucleo/src/jni.rs:42-46` convierte cualquier error de `jni` en `Interno`, también la falta de memoria.
- **CS-2, cierto.** `exportBeforeCore` lee los bytes del disco (`vault/VaultStore.kt:1821`), pero sus adjuntos salen del `vault` de memoria con el que se abrió (`:1814`). Si la memoria va por delante del disco, la pareja no casa.
- **No hay un arreglo más simple.** Probé a no poner `held` en `vault` cuando falla el guardado. No sirve: `export` (`:1914-1915`) juntaría el archivo sin purgar con los adjuntos ya purgados, y «Exportar una copia» daría copias que no se restauran hasta el siguiente guardado.
- **El arreglo del árbol (`onDiskStill`):**
  - se pone en un solo sitio, `completeCoreLocked` (`:1885`);
  - lo olvidan las dos únicas funciones que escriben el archivo, `save` y `saveBookkeeping` (`:549`, `:561`), y `lock()` (`:1106-1108`);
  - borrar la bóveda, cambiar la maestra e `importedNotOpened` pasan antes por `lock()` o por `save`.
- **CS-3, cierto en C.** En el árbol, `lock()` ya pone `Locked` antes de soltar `coreCopies`.
- **`origin/main` es `0df4ac9f`,** el mismo commit que la base común con la rama. `refs/remotes/origin/HEAD` no existe.
- **El informe de la ronda** (`final-audit-parte-1-ronda.md`) tiene dos resultados sin rellenar: `@APP@` y `@JVM@`.

## Rulings

**R14-30. CS-1, CS-2 y CS-3 son Menores.**
- **CS-1:** sale un error genérico en lugar del de memoria. No se pierden datos y la huella se conserva.
- **CS-3:** la ventana es de unas instrucciones, y la bóveda no se daña.
- **CS-2:** hacen falta dos escrituras fallidas, un adjunto caducado y abrir sin reiniciar. Aun así toca I-6, porque una copia anunciada como buena no se restaura.
- Por eso el arreglo de CS-2 se repasa como un Importante (R14-31), sin cambiarle la gravedad.
- **Coste si es un error:** ninguno; los tres se arreglan en esta ronda.

**R14-31. El arreglo de CS-2 se aprueba como está, con una condición.**
- **El riesgo que importa** es un `onDiskStill` atrasado: `lock()` pondría en memoria un archivo viejo, y el siguiente guardado pisaría datos nuevos. Eso sería peor que CS-2.
- **Condición:** un test de código fuente que falle si aparece una escritura del archivo de la bóveda fuera de `save` y `saveBookkeeping`, o si alguna de las dos deja de olvidar `onDiskStill` justo tras escribir.
- **No se amplía a `commit`.** Allí la copia no se vuelve a pedir con adjuntos distintos, y el KDoc lo dice.
- **Qué hay que probar,** en `CopiaAntesDe30Test`. Cada copia la importa el oráculo (la 2.1.2):
  1. Fallan la marca y el apunte, se bloquea y se abre sin reiniciar. «Exportar una copia antes» y la copia automática se restauran, con el adjunto caducado dentro.
  2. Lo mismo tras reiniciar.
  3. Lo mismo abriendo con la huella.
  4. Tras el apunte fallido, un cambio del usuario se guarda bien; se bloquea y se abre. El cambio está en memoria y en disco, y otro guardado lo conserva.
  5. Falla solo el apunte (la marca queda). Al abrir no se pide copia, no se pierde nada y los adjuntos se recogen entonces.
  6. El bloqueo llega mientras falla el apunte: queda el archivo del disco y la siguiente copia es buena.
  7. Con la bóveda aún abierta tras el fallo, «Exportar una copia» de Ajustes se restaura.
  8. Tras el fallo, cambiar la maestra o borrar la bóveda no devuelven el archivo viejo.
  9. CS-3: una exportación en el estado intermedio de `lock()` da `false` o una copia buena, nunca éxito con la pareja mezclada.
- **Además:** la suite entera de la app, que el revisor no pasó con el arreglo.
- **Vuelve al director** si un test anterior cambia un valor esperado, o si el arreglo necesita tocar `opened` o el desbloqueo más de lo que hay hoy en el árbol.
- **Coste si es un error:** un caso de cuatro fallos sin cubrir; el test de código fuente tapa el peor.

**R14-32. O-4, confirmado: la fecha de `NOTICE` se queda en `2026-12-19`.**
- Mi Ruling RB-2 y el paso «obligatorio» del día del PR quedan retirados. Valían para una fusión a los pocos días.
- **Por qué:**
  - con un solo PR al final, mover la fecha concedería la Apache-2.0 a lo que la rama publica como GPL sin cabecera propia (documentos, JSON, *assets*);
  - esa concesión no tiene vuelta atrás. Dejar la fecha sí la tiene: se puede ampliar después.
- **Una nota para el Abogado,** para su revisión final: su frase condicional solo nombra `main`. Si la web (`gh-pages`) publica algo antes de la 3.0, tiene la misma duda.
- **O-3:** el implementador hizo bien en parar. El literal afirma algo falso sobre el código, y su propuesta vuelve al Abogado.
- **Coste si es un error:** ninguno irreversible.

**R14-33. `security-review`: tu plan vale, con dos ajustes, y es el último intento en esta parte.**
- **La referencia:** mejor simbólica, `refs/remotes/origin/HEAD` → `refs/remotes/origin/main`. Es el estado normal de un clon y da el mismo rango (`0df4ac9..` la punta). Se quita al acabar; no se sube ni toca el árbol.
- **Cuándo:** con la ronda confirmada y el árbol sin cambios pendientes. La skill solo ve commits.
- **El agente** dice en su informe qué leyó de verdad, por si el diff no le cabe entero.
- **Basta para el delta,** junto con los repasos de R14-34. `code-review` no se repite.
- **Si vuelve a fallar como skill,** no hay tercer intento. Queda como límite con nombre y como puerta del PR final de la 3.0. No bloquea el cierre de la parte 1.
- **Coste si es un error:** el límite queda escrito y la puerta está antes de publicar.

**R14-34. Quién repasa qué.** Un repaso por zona, del mismo auditor, sobre el commit final de la ronda.

| Quién | Qué |
|---|---|
| Zona 1 | AU1-1 a AU1-4, el paso de Miri, CS-1 con su test y el comentario de `jni.rs` |
| Zona 2 | AU2-1, AU2-2, CR-6, CS-2 y CS-3 con la matriz de R14-31, CS-4, CS-5, CS-8 y los comentarios de CS-7 |
| Zona 3 | AU3-1 a AU3-6 y lo cambiado en el README, `PUBLICAR.md` y el plan |
| Abogado | Solo el delta: el texto nuevo de O-3, el de CS-6 y que sus literales estén como los dictó |

- **CS-1:** el test hace fallar una reserva real de la JVM, no una excepción puesta a mano. Sin medir en ART: límite con nombre.
- **CS-8:** la copia sale byte a byte igual que antes, con un test que lo compare.
- **Coste si es un error:** ninguno.

**R14-35. Lo que falta para aprobar el cierre, y lo que ya no abre otra ronda.**
- **La lista, cerrada:**
  1. La ronda confirmada, con su informe completo: `@APP@` y `@JVM@` con las cifras reales.
  2. Los tres repasos, sin Críticos ni Importantes abiertos.
  3. El visto bueno del Abogado al delta.
  4. `security-review` como skill sobre la punta, o su límite apuntado (R14-33).
  5. La CI en verde sobre el último commit, con `nucleo` y su Miri nuevo, `jvm-check`, `build`, `prueba-abort`, `emulador` y `emulador-16k`, y su número en el registro.
  6. La pasada final de documentos: `CLAUDE.md`, `progress.md` y las listas de pendientes de las partes 2 y 3.
- Con eso me llega un solo mensaje y apruebo el cierre. No leeré más que esos seis puntos.
- **Solo reabre,** como delta con repaso del mismo revisor y nunca como otra ronda de revisiones:
  - un Crítico o un Alto;
  - una pérdida o un daño de datos, o una copia anunciada como buena que no se restaura, con un solo fallo o ninguno;
  - una regresión de la propia ronda: algo que en C funcionaba y ahora no;
  - una afirmación falsa en un texto de pantalla o de licencia.
- **Todo lo demás va con nombre** a la lista de pendientes de la parte que reescribe ese código: la 2 (formatos) o la 3 (la bóveda, la sesión, las pantallas). Entra ahí:
  - lo anterior a la rama;
  - lo que pide dos o más fallos a la vez sin perder datos;
  - las hipótesis sin medir;
  - los comentarios y las mejoras.
- No es aplazar fuera de la versión: todo se arregla antes del PR único, y cada lista es puerta del cierre de su parte.
- **Coste si es un error:** un Menor vive unas semanas más en una rama que no se publica.

## Revisión experto-seguridad-cripto

- I-6 depende de que el archivo y sus adjuntos salgan del mismo sitio (`vault/VaultStore.kt:1814`, `:1821`). El arreglo lo garantiza al bloquear (`:1106-1108`).
- CS-1 no cambia ninguna primitiva: solo el código de error (`nucleo/src/jni.rs:42-46`).
- O-4 evita conceder una licencia sin querer (`NOTICE:19-23`).

## Revisión Ingeniero Móvil Senior

- `lock()` corre en el hilo principal sin el mutex. Por eso `onDiskStill` se cambia bajo `opening` (`VaultStore.kt:1883-1886`, `:1106`) y el desbloqueo lee `vault` bajo el mismo monitor (`:807`, `:955`).
- Un disco lleno sigue sin dejar al usuario fuera: `vault = held` se mantiene (`:1884`).

## Revisión Doctor Rust PhD

- El arreglo de CS-1 distingue un solo caso (`JniError::NoMemory`) y deja el resto en `Interno`. Pasa por `clippy` pedante, y su test reserva de verdad.
- `nucleo/src` no cambia por lo demás en la ronda, salvo comentarios.

## Textos para el Abogado Digital (revisión final)

- **O-3:** la propuesta del implementador («Operaciones criptográficas que aún no hace el núcleo en Rust; entre ellas…»).
- **CS-6:** «El adjunto «X» falta o está dañado y la copia no se puede hacer. Puedes seguir sin copia.», también en el diálogo del paso a v4.
- **La nota de R14-32** sobre `gh-pages`, para la revisión legal final.

## Para `progress.md`

- Ruling (director, 22-12-2026, R14-30 a R14-35): CS-1 a CS-3, Menores; el arreglo de CS-2 se repasa como un Importante.
- CS-2: aprobado el arreglo de `onDiskStill` (el archivo que sigue en disco vuelve a `vault` al bloquear; lo olvidan `save` y `saveBookkeeping`), con un test de código fuente que impide otra escritura del archivo fuera de esas dos, y la matriz de nueve casos de R14-31 con el oráculo. No se amplía a `commit`. Descartado no poner `held` en `vault`: rompería «Exportar una copia» — coste si es un error: un caso de cuatro fallos sin cubrir.
- O-4 del Abogado, confirmado: la fecha de `NOTICE` se queda en `2026-12-19`; RB-2 y el paso del día del PR, retirados. O-3: bien parado; su texto vuelve al Abogado. Nota para la revisión legal final: la frase condicional de O-4 solo nombra `main`, no `gh-pages`.
- `security-review`: con `refs/remotes/origin/HEAD` → `origin/main` (`0df4ac9f`) en el árbol principal, la ronda confirmada y un agente nuevo, sobre todo el rango; la referencia se quita al acabar. Último intento en esta parte: si falla como skill, límite con nombre y puerta del PR final.
- Repasos: uno por zona, del mismo auditor (zona 1 con CS-1; zona 2 con AU2, CR-6 y CS-2 a CS-5, CS-7 y CS-8; zona 3 con AU3 y los documentos), y el Abogado sobre el delta (O-3 y CS-6).
- Para aprobar el cierre: la ronda confirmada con su informe completo (`@APP@` y `@JVM@`), los tres repasos, el Abogado, `security-review` o su límite, la CI en verde sobre el último commit y la pasada final de documentos.
- Desde aquí solo reabre, como delta: un Crítico o un Alto; una pérdida de datos o una copia mala anunciada como buena con un fallo o ninguno; una regresión de la ronda; un texto de pantalla o de licencia falso. Lo demás, con nombre, a los pendientes de la parte 2 o de la 3, que son puerta de su cierre.
