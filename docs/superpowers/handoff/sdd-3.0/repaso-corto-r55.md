# Repaso corto de lo pegado de R55, R59 y R60

Solo lectura. P = línea de `/home/user/clavero-parte-3/docs/superpowers/plans/2026-12-24-clavero-3.0-parte-3.md`, tal como estaba al leerlo. VS = `/home/user/clavero-parte-3/app/src/main/java/app/seguridad/vault/VaultStore.kt`. AC = `/home/user/clavero-parte-3/app/src/main/java/app/seguridad/AppContainer.kt`. No he compilado ni ejecutado nada.

## Veredicto

| Tarea | Veredicto |
|---|---|
| **3.11** | **Empieza.** Con una línea en la lista de `Cerrando` (D-6) |
| **3.12** | **Empieza.** Sin defecto propio |
| **3.13** | **No empieza** hasta corregir D-1 a D-4. D-5 y D-7, en la misma pasada |

Lo pegado de R55, R59 y R60 coincide con los Rulings en lo que he comparado (§3.2, §3.3, §3.5 y las tareas 3.11 a 3.13). Los defectos están en los propios literales, frente al código de hoy.

## Defectos comprobados

**D-1. Alta. P233 (R55): publicar pierde `active()` y no cubre un guardado normal.**
- El plan pasa `preparada` a `abierta` «solo si `epoch == since`». Hoy la condición es `epoch != since || !active()` (`VS:656`).
- *Precondición 1:* «Importar como bóveda nueva». El almacén nuevo aún no es el activo, y lo único que lo mantiene cerrado es `active()` (`AC:653-657`). Quedaría abierto antes de tiempo. Salir de la app en ese momento bloquea la activa, no la nueva (`AC:255-257`), que seguiría abierta con su clave hasta `AC:736`.
- *Precondición 2:* cambiar de bóveda mientras se abre. `switchTo` cambia `activeId` antes de bloquear la antigua, y cuenta con esa comprobación (`AC:602`).
- *Precondición 3:* un guardado normal. P233 solo habla de `preparada`, y P1036 dice «cambiar el estado» sin condición. Si `lock()` llega entre releer la lista y publicarla, el estado volvería a `Unlocked` con los datos a la vista.
- *Mínimo:* una sola función de publicar, bajo `opening`, para abrir, crear, importar y guardar. Publica solo si `epoch == since && active()` y, al guardar, si `abierta === s`. Si no, `Locked`.
- Al abrir, `active()` se mira además tras derivar y antes de escribir el mantenimiento, como en `VS:841` y `VS:1023`. Lo exige `ActiveGateTest.kt:47, 69`, que R55 deja como está.

**D-2. Media. P195, P212 y P225 (R55): la clave sigue viva si el bloqueo llega después de confirmar.**
- `guardando` no se limpia hasta `acabar`, en el `finally`. Entre confirmar y `acabar` van releer la lista y recoger adjuntos (P1036-1037).
- *Precondición:* `lock()` en ese tramo. Llama a `bloquear(guarda = true)` sin borrador. La tabla no trata ese caso, y Rust no puede distinguir «aún no ha preparado» de «ya ha confirmado». Queda en `Cerrando` y no borra la clave.
- Hoy cae en el acto, porque tras `opened` la clave es la del almacén (`VS:666` y `1094`).
- No se puede leer nada, porque `Cerrando` da `BLOQUEADA`. Lo que falla es el borrado inmediato y la medida de 1,25 veces.
- *Mínimo:* justo después de `sesionConfirmar` y antes de releer, bajo `opening`: `guardando = null; if (epoch != since) s.bloquear(guarda = false)`. Test `bloquearTrasConfirmarBorraLaClaveEnElActo`, con la recolección parada.

**D-3. Alta. P1056-1059 (R60) y P649-650: con una bóveda nueva, un fallo después de escribir la borra y el texto dice que está guardada.**
- `newVaultLocked` llama a `dropVault` ante **cualquier** excepción (`AC:737-739`), y eso quita la bóveda nueva del registro y su carpeta.
- *Precondición:* `importAsNewVault` o `createVault`, y un fallo que hoy se lanza tras escribir (los de `InternoTest.kt:593, 608`) o una escritura en la duda.
- `runMarked` enseña el texto del `CryptoFailure` (`AC:941-942`). Saldría «Lo que has cambiado sí está guardado.» o «abre la bóveda otra vez y compruébalo», de una bóveda que se acaba de borrar. El usuario puede quitar su copia creyéndolo.
- Contradice «en la duda no se toca nada» (R60).
- *Mínimo:* que `newVaultLocked` distinga los tres valores. Con `NO`, `dropVault`, como hoy. Con `SI` o `NO_SE_SABE`, la bóveda se queda en la lista, `Locked`. Un test con cada valor, para crear y para importar.

**D-4. Media. P279 (R59): `enElDisco` puede dar un `NO` falso si «no hay archivo» se deduce mal.**
- El plan no dice cómo se sabe. `File.exists()` y el `FileNotFoundException` de `FileInputStream` salen también por otros fallos al abrir, como no quedar descriptores.
- *Precondición:* un `Error` justo después del movimiento y un fallo así al abrir para comparar.
- R59 da el coste para un guardado, no para importar. Con `NO`, «todo vuelve»: `putBack` borra los adjuntos nuevos (`VS:2175`) mientras el disco tiene la bóveda nueva. Si la app se cierra antes de otro guardado, al abrir faltan esos adjuntos, y el recolector borra los de la antigua.
- *Mínimo:* abrir con `Files.newInputStream` y contar como «no hay archivo» solo `NoSuchFileException`. Cualquier otro fallo es `NO_SE_SABE`. Si antes había bóveda, que falte el archivo también es `NO_SE_SABE`, porque el movimiento atómico nunca lo deja sin ninguno.

**D-5. Media. P285 (R59): cambiar la maestra con `SI` o en la duda se salta lo que va detrás.**
- `GUARDADO` y `NO_SE_SABE` llegan como excepción. `VaultBackup.kt:150-172` solo desactiva la huella y llama a `onMasterChanged` (el diálogo de A6) si `changeMaster` da `true`.
- *Precondición:* un fallo después de escribir la maestra nueva. Las copias con la contraseña antigua se quedan sin que la app ofrezca cambiarlas.
- *Mínimo:* con `SI`, `changeMaster` termina y da `true`, porque ya se sabe que se escribió. En la duda se desactiva la huella, y el director decide si se ofrece A6.

**D-6. Baja. P206 y P327 (R55): `sesionAdjuntos` da datos en claro con `Cerrando`.**
- Da nombre, tamaño y SHA-256 de los adjuntos. Está en la lista para importar, pero vale también para una sesión que solo guarda un cambio.
- Es la única de la lista cerrada que da datos de la bóveda en claro. Las demás dan bytes sellados, un número o nada.
- *Mínimo:* «`sesionAdjuntos`, solo si `disco` está vacío (crear e importar, R5)». Con `disco`, `BLOQUEADA`.

**D-7. Baja. P234 y P1059, dos detalles.**
- **La `abierta` antigua al importar.** «Se suelta después de publicar» deja un hueco: hasta que corre `soltar`, un `lock()` ya no la alcanza. Hoy su clave se borra en el mismo paso (`VS:665`). *Mínimo:* `antigua.bloquear(guarda = false)` y `soltarLuego()` en el mismo `synchronized` que publica.
- **La cabecera en la duda.** Solo queda sin cabecera «si no había bóveda». Si la había, la que está a la vista puede no ser la del disco, y de ella salen `masterMark` y si se ofrece la huella. *Mínimo:* sin cabecera siempre que se importe o se cambie la maestra en la duda.

## Lo que he buscado y está bien

- **`lock()` frente a `empezarAGuardar`:** los dos van bajo `opening`. O la época ya cambió y no se empieza, o `guardando` ya está puesto y el cambio termina.
- **Bloqueo entre preparar y entregar, o después de entregar:** no se pierde el cambio y la clave cae. Dos bloqueos seguidos no cortan el guardado.
- **`acabar`:** si no se publicó o hubo un bloqueo, bloquea y suelta. No deja sitios ocupados.
- **`Exception` significa «no escrito»: sí** en `/home/user/clavero-parte-3/app/src/main/java/app/seguridad/core/AtomicFile.kt:21-38`. El movimiento es la última instrucción; lo anterior solo toca el `.tmp`. Queda como supuesto que el sistema no dé error después de mover.
- **El `Error` se compara:** con el movimiento atómico, «distinto» es el archivo de antes. Leer a trozos exige comparar solo lo leído en cada vuelta.
- **«Mismo id, mismos bytes»: se sostiene.** El id y la clave nacen en `add`, que escribe el archivo una vez (`Attachments.kt:130-148`). Cambiar la maestra no lo reescribe, y `moveIn` solo aparta los del mismo id (`VS:2149-2166`). Importando sobre la bóveda que se ve, en la duda no se pierde ningún adjunto; la excepción es D-3.
- **El recolector tras un bloqueo:** `sesionAdjuntos` da `BLOQUEADA` y no se borra nada. Nunca debe leerse como «ningún id vivo».
- **D1 (P1181):** la bóveda se queda en `Cerrando` hasta entregar `vault.bin`, y las dos entregas van antes de escribir. Si falla `vault.bin`, el adjunto se queda. Bien.

## No comprobado

- Que lo leído sea `9e66f4de`: el archivo se estaba editando y las líneas pueden moverse.
- El código fuente de la plataforma, para el movimiento atómico y los errores al abrir. Lo de D-4 es conocimiento general.
- `ActiveGateTest`, `InternoTest` y `LeaveDuringNewVaultTest` los he leído en parte; no los he ejecutado.
- Los `SKILL.md`, en esta entrega.

## Revisión experto-seguridad-cripto

- D-1 y D-2 son los puntos de bloqueo: uno puede dejar una bóveda abierta (`VS:656`) y el otro, la clave viva más que hoy (`VS:1094`).
- D-6 es la única lectura en claro que he encontrado con `Cerrando`.

## Revisión Ingeniero Móvil Senior

- D-3 y D-5 salen de quien llama al almacén, no del almacén: `AC:737-739` y `VaultBackup.kt:150-172`.
- `guardando` se pone antes de cualquier *dispatch*, como debe.

## Revisión Doctor Rust PhD

- `Marca` solo avanza y se mira bajo el cerrojo de la tabla. D-2 se corrige en Kotlin sin tocar Rust; D-6 es una condición en la entrada.
- No hay `unsafe` nuevo en lo repasado.

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo. `GUARDADO` y `NO_SE_SABE` (P649-650) serían falsos con una bóveda nueva hasta corregir D-3.

## Para `progress.md`

> **Repaso corto de R55, R59 y R60, 24-12-2026.** La 3.11 y la 3.12 pueden empezar; la 3.11, con `sesionAdjuntos` en `Cerrando` solo si `disco` está vacío (D-6). La 3.13 no empieza hasta corregir: D-1, publicar bajo `opening` con `epoch == since && active()`, también al guardar; D-2, limpiar `guardando` tras confirmar, para que un bloqueo posterior borre la clave en el acto; D-3, que `newVaultLocked` no borre una bóveda nueva ya escrita o en la duda; D-4, que `enElDisco` dé «no hay archivo» solo con `NoSuchFileException`. Con ellos, D-5 (cambiar la maestra con `SI` da `true`) y D-7. Comprobado en el código: una `Exception` de `AtomicFile.kt` es «no escrito», y «mismo id, mismos bytes» se sostiene. Para el director: si en la duda se ofrece A6 (D-5). Solo lectura, sin ejecutar tests.
