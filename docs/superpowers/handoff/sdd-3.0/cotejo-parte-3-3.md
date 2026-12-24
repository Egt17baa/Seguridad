# Último cotejo del plan de la parte 3 (R49)

Solo lectura, sobre `/home/user/clavero-parte-3/docs/superpowers/plans/2026-12-24-clavero-3.0-parte-3.md` (P = su línea). VS = `/home/user/clavero-parte-3/app/src/main/java/app/seguridad/vault/VaultStore.kt`. Los tests están en `/home/user/clavero-parte-3/app/src/test/java/app/seguridad/`. No he compilado ni ejecutado nada: lo que digo de los tests sale de leerlos.

## Veredicto por bloque

| Bloque | Veredicto |
|---|---|
| **A:** 3.4, 3.5 y 3.6, pasos 1 y 3 | **Empieza.** A1 a A7, aplicados. Al empezar la 3.4, añadir a sus «Archivos» lo de A-1; no obliga a decidir nada |
| **B: 3.1** | **No empieza** hasta corregir B-1, B-2 y B-3 |
| **B: 3.2** | **No empieza** hasta corregir B-4. B-5, en la misma pasada |
| **B: 3.7, 3.3 y 3.6, paso 2** | **Sin impedimento propio.** Van detrás de la 3.1 y la 3.2 donde el plan lo diga |
| **C: 3.8** | **Puede empezar**, salvo la profundidad de los datos (P782), que está con el director. R50, literal |
| **R51 a R54 y las E pedidas** | **Aplicados.** Quedan R-1 y R-2, que no bloquean A, B ni C |

**B2, B3 y B4, que ningún camino aparte una bóveda sana:** se cumple tal como está escrito. Solo se aparta con un `Ilegible` recién leído bajo el `mutex`. Hoy `decodeFile` solo da `CryptoFailure` por el formato, y la falta de memoria pasa como `Error` (`vault/Vault.kt:662-666`). Lo que falla en la 3.1 es otra cosa: una importación que hoy se guarda pasaría a rechazarse (B-1), y una bóveda podría quedar abierta después de salir de la app (B-2).

## Defectos comprobados

### Bloque A

**A-1. Media. P584, faltan archivos en la 3.4.**
- `nucleo/NucleoFuenteTest.kt:533-583` lleva la lista exacta de variantes, `jniLibs`, tareas, carpetas y ramas `merge…JniLibFolders`. Con `canario` queda en rojo, y no está en «Archivos».
- `app/build.gradle.kts:320-321` declara `inputs.dir` de `src/pruebaAbort` y `src/pruebaCampo`. Sin el de `src/canario`, un cambio solo en esa carpeta no vuelve a lanzar los tests que la lean.
- *Mínimo:* añadir los dos, y ampliar la lista del test sin quitar ninguna comprobación.

**A-2. Baja; afecta a la 3.16, no a este bloque. P635 y P637 frente a P1004 y P1035.**
- El generador de `app/src/canario/` usa `collator`, `nameCollator`, `plainTitle` y `searchHost`. La 3.16 los borra, y la variante canario dejaría de compilar.
- *Mínimo:* la 3.16 retira también el generador, porque sus listas ya están guardadas. Añadir a sus «Archivos» el generador e `imports/MergePlan.kt`, donde vive `searchHost` (`:615`).

### Bloque B

**B-1. Alta. P447 y P455 (3.1): `replace` rechazaría una importación que hoy se guarda.**
- El plan dice que, «con `Locked`, con cabecera o sin ella, los dos rechazan antes de leer».
- *Precondición:* importar con la bóveda abierta, y que se bloquee mientras se lee la copia o se espera el `mutex`.
- Hoy la importación se guarda y la bóveda queda cerrada. Lo dicen `VS:1976` y `vault/VaultStoreTest.kt:411-430`. Con el plan daría `REPLACE_NEEDS_OPEN`, y ese test no está en la tabla de P490.
- *Mínimo:* en `replace`, leer y rechazar **solo si `vault == null`**. El rechazo por `Locked` con cabecera se queda en `checkCanReplace`, como hoy (`VS:1945`). `createLocked` no cambia.

**B-2. Media. P447 (3.1): la bóveda importada puede quedar abierta después de salir de la app.**
- `checkCanReplace` pasa a leer el disco con el `mutex` tomado, así que suspende. Las dos formas de `importReplace` leen `epoch` **después** de llamarla (`VS:1936-1937` y `1975-1976`).
- *Precondición:* sin bóveda abierta, salir de la app durante esa lectura. `since` toma ya la época nueva, y el bloqueo no cuenta para esa importación.
- *Mínimo:*
  - `val since = epoch` antes de `checkCanReplace`, en las dos formas;
  - con la bóveda abierta, `checkCanReplace` no lee ni toma el `mutex`;
  - un test que bloquee durante esa lectura y exija `Locked`.

**B-3. Media. P456 y P490-498 (3.1): un test puede dejar de probar CR-3.**
- `nucleo/InternoTest.kt:519-534`, `importarConElArchivoYaEscritoNoSeDeshace`, elige en qué salto a `io` falla con `io.en = 1 + (if (conBoveda) 0 else 1) + …`. El 1 de «sin bóveda» es el salto de `keepAside`.
- Al cambiar los saltos de ese camino, la falla cae en otro y el test deja de comprobar el guardado.
- *Mínimo:* una fila más, «cambia el montaje, no el valor». Se vuelve a contar `io.en` y el test comprueba que la falla llega con el archivo ya escrito.

**B-4. Media. P527 (3.2): «antes de llamar a `writeFile`» no se puede distinguir en el código.**
- `save` hace `writeFile(file, VaultCrypto.encodeFile(v))` en una sola línea (`VS:547-551`). `encodeFile`, que reserva todo el texto, corre antes de escribir, pero desde fuera su fallo es igual que uno de `writeFile`.
- Separarlo rompe `vault/VaultFileWritesSourceTest.kt:38-39` y `51-57`, que exigen esa línea exacta y no están en la tabla de la 3.2.
- *Mínimo:* fijar en `save` y `saveBookkeeping` tres pasos: `val texto = VaultCrypto.encodeFile(v)`, el aviso «empieza a escribir» y `writeFile(file, texto)`. Añadir ese test a la tabla.

**B-5. Baja. P529 y P539-550 (3.2).**
- `modifyData` gana un parámetro, e `InternoTest.kt:673-684` la llama por reflexión con cinco. Además, `:686-704` espera el `OutOfMemoryError` tal cual y cambia si la conversión va dentro.
- Falta también `:553`, `unErrorAlDeshacerNoTapaElPrimero`, que usa `assertImportarNoCambiaNada`; pasa a `NO_SE_SABE`.
- *Mínimo:* tres filas más. Solo lo señalo, porque las listas de tests están con el director.

**B-6. Baja. P457-458 (3.1), dos huecos en el sello del par.**
- «El siguiente usa su sello» choca con «si uno existe, el sufijo pasa a `-2`»: la carpeta ya apartada es uno de esos destinos. *Mínimo:* la comprobación solo mira los destinos que quedan por mover.
- Si la carpeta quedó apartada y `vault.bin` vuelve a leerse bien (`Hay`), los adjuntos de una bóveda sana se quedan fuera. *Mínimo:* devolver la carpeta en ese caso, o nombrarlo como límite.

**B-7. Baja. P450 (3.1).** Con `Ilegible`, `checkMasterToDelete` da nulo y `deleteVault` responde `LOCKED`, no `KEPT_DAMAGED` (`AppContainer.kt:803-852`). Se corrige solo al intentar abrir. *Mínimo:* nombrarlo como límite.

### Bloque C

Sin defectos en C1, C3, C4, C5 ni R50.

### R51 a R54 y las E

**R-1. Baja. P311-315.** `totpRepetidos` no fija un tope para `claves`, y la §2.1 del plan pide uno antes de reservar. *Mínimo:* un máximo de elementos y un largo máximo por clave.

**R-2. Baja. P82 frente a P74 y P1039.**
- P82 dice que desde la 3.16 la lista solo se pide para el plan y se suelta con él. Pero la ficha, el formulario, los contactos y «Salud» la leen hasta las tareas 3.18 a 3.21, y P1039 no dice dónde vive ni cuándo se borra.
- *Mínimo:* en P82, «entre la 3.16 y la 3.21, en un campo privado de `VaultStore` que se borra al bloquear; desde el cierre del tramo 3, solo para el plan».

**R-3. Baja.** No he visto qué da `con` con un número reservado que aún no tiene sesión. *Mínimo:* una frase con el código que devuelve.

## Vectores teóricos (requieren comprobación externa)

- **`Ilegible` desde la 3.13.** Cuando lea el núcleo, un código que no sea de formato, como un tope superado, no debe apartar. *Mínimo:* una lista cerrada de los códigos que apartan; cualquier otro es `NoSeSabe`.
- **`File.exists()`** da falso también ante un error de acceso, y ese caso se leería como `NoHay`. No he comprobado si puede darse en la carpeta privada de la app.

## No comprobado

- La CI, y que el archivo leído sea el de `dab6c228`: no puedo ejecutar `git`.
- El efecto real en los tests, que solo he leído.
- Las líneas citadas de `PublicarTest`, `WorkflowHardeningTest`, `AppNameTest`, `SourceTextsTest` y `ComprobarDexTest`, una a una.
- No he abierto los `SKILL.md` en esta entrega.
- Lo que está con el director no lo he juzgado.

## Revisión experto-seguridad-cripto

- Una bóveda sana no se aparta por ningún camino de la tabla de P443-451.
- B-2 es el punto de seguridad pendiente: rompe «salir de la app bloquea» (`VS:1975-1976`).
- B-4 decide si el texto «la bóveda sigue como estaba» es cierto.

## Revisión Ingeniero Móvil Senior

- B-1 y B-2 salen de que una función que no suspendía pasa a hacerlo y a tomar el `mutex` (`VS:1944`).
- A-1 es la única falta en la configuración de la variante nueva.

## Revisión Doctor Rust PhD

- Las entradas `probar*` de la 3.8 siguen el patrón de `NucleoNativo.kt`: declaradas en `main` y registradas solo con su *feature*. `cargoHost` ya lleva `test-rng,prueba-campo` (`gradle/nucleo.gradle.kts:13-17`).
- `Danado` y `Autenticacion` existen en `error.rs`, como pide E6.
- No hay `unsafe` nuevo que revisar: es un plan.

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo. El de guardar sin memoria (P518) solo es cierto con B-4 corregido.

## Para `progress.md`

> **Último cotejo del plan de la parte 3 (R49), 24-12-2026.** Bloque A (3.4, 3.5 y 3.6, pasos 1 y 3): empieza; la 3.4 añade a sus archivos `NucleoFuenteTest.kt` y el `inputs.dir` de `src/canario` (A-1). Bloque B: la 3.1 no empieza hasta corregir B-1 (`replace` rechaza una importación que hoy se guarda si la bóveda se bloquea a mitad), B-2 (`since` se lee después de una comprobación que ahora suspende) y B-3 (el montaje de `InternoTest.kt:519`); la 3.2, hasta corregir B-4 (separar `encodeFile` de `writeFile`). La 3.7, la 3.3 y la 3.6, paso 2, sin impedimento propio. Bloque C (3.8): puede empezar, salvo la profundidad de los datos (P782, director). Ningún camino de la tabla de la 3.1 aparta una bóveda sana. R50 a R54 y las E pedidas, aplicados; quedan A-2, B-5 a B-7 y R-1 a R-3, menores. Solo lectura, sin ejecutar tests.
