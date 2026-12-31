# Repaso de la 3.2 (segunda ronda) y de la 3.10 (tercera)

Solo he leído; no he ejecutado nada.

| Tarea | Veredicto |
|---|---|
| **A. 3.2** (`924a2477`) | **Se une con arreglos**: H-1 y H-2, bajos y cortos. |
| **B. 3.10** (`0c7babb4`) | **Se une.** |

---

## A. La 3.2

Rutas desde `/home/user/clavero-parte-3/app/src/main/java/app/seguridad/`. AC = `AppContainer.kt`, VS = `vault/VaultStore.kt`.

### Qué queda cerrado

| Punto | Estado | Evidencia |
|---|---|---|
| A1 | Cerrado para claves | `crypto/KdfLock.kt:66-83`: dos asignaciones. Para un `Long`, ver V-1 |
| A2 | Cerrado en el texto y en la lista. El estado que queda no siempre es bueno (H-1) | AC:751-760, 768-785, 814-824 |
| A3 | Cerrado | VS:1567. Se lee antes de `modifyData`, así que el texto es cierto |
| A4 | Cerrado | VS:1879. Lo que lanza `core/AtomicFile.kt:21-38` por disco o permisos es `IOException` o `SecurityException`. En la duda queda en la lista, y sin archivo se puede borrar |
| T1 | Cerrado | VS:527-532, 607, 1633-1644, 1844 |
| T2 | Cerrado | `crypto/FileCrypto.kt:86`, `:151` |
| T4, T5 | Cerrados | VS:828-832; `vault/BackupCheck.kt:142-148` |

### Los huecos por los que preguntas

- **Clave borrada mientras la usa la bóveda abierta: no.**
  - `sinClaveSiFalla` compara `dek !== key` por identidad y bajo `opening`.
  - `modifyData` trabaja con una copia (VS:1083).
  - Si `opened` ya tomó la clave y falla lo siguiente, no se borra. `InternoTest.kt:606-612` caería si se quitara esa condición, porque guarda después y vuelve a abrir.
- **Doble borrado:** ocurre en `commit`, `replace` y `creationFailed`. Es poner a cero dos veces el mismo array, sin efecto.
- **Flujo soltado dos veces: no.** Si `crear` lanza, `conManejador` nunca recibe el número (`nucleo/Nucleo.kt:215-222`).
- **Primer fallo perdido: no.** `throw e` va tras los `catch` (AC:759).
- **Cancelación tragada: no.** `alDeshacer` captura `Exception`, pero corre dentro de `NonCancellable`. `changeMaster` conserva el orden de guardar, cambiar y bloquear.
- **`deriveBlocking`:** en la app solo lo llaman las dos líneas de `FileCrypto.kt`, las dos con `borrar`. Los tests que pasan la comprobación por posición siguen valiendo, porque sigue siendo el primer parámetro.

### Defectos comprobados por lectura

**H-1. Baja. El cambio de bóveda puede quedar a medias, y el segundo intento no lo arregla.**

- **Dónde:** AC:590-621 (`switchTo`) y AC:815-816 (`dropVault`).
- **Causa:** `switchTo` pone `activeId = id` (AC:600) mucho antes que `_activeVault.value` (AC:613). Si falla entre los dos, nadie devuelve `activeId`. `dropVault` solo mira `_activeVault`.
- **Caso 1:** crear falla con la nueva ya en pantalla, y la vuelta falla después de AC:600.
  - El segundo intento sale en AC:592 sin hacer nada, porque `id == activeId`.
  - Queda `activeId` = la de antes y en pantalla la nueva.
  - «Elegir» la de antes no hace nada. Desbloquear la nueva tampoco, y no avisa (VS:755).
- **Caso 2:** el cambio a la nueva falla tras AC:600, y los dos intentos de volver fallan antes de AC:600.
  - En pantalla está la de antes, así que `dropVault` borra la nueva, pero `activeId` sigue siendo la borrada.
  - La de antes no se abre, sin aviso. Todo `switchTo` falla con «Unknown vault» en AC:593.
  - Antes de este arreglo, el `Error` cerraba la app, y reabrirla lo curaba. Ahora la app sigue viva y bloqueada.
- **Caso 3:** lo mismo en `quedaCerrada` (AC:770), si el cambio falla a medias y la vuelta falla antes de AC:600.
- **Precondición:** dos faltas de memoria en el caso 1 y en el 3, y tres en el caso 2, en esos puntos exactos.
- **Impacto:** no se pierden datos. El usuario no puede abrir su bóveda hasta cerrar la app del todo.
- **Arreglo mínimo:** en `switchTo`, si algo falla desde AC:600, hacer `activeId = _activeVault.value.id` y relanzar. No reserva memoria, hace real el segundo intento y deja bien los tres casos.
- **Test:** `importarSinMemoriaNiParaCerrarlaDaElPrimerTexto`, con `switchTo`, ya fabrica el caso 3, pero solo mira el texto y la lista.
  - Ese test escribe `activeId` por reflexión, así que el arreglo dentro de `switchTo` solo actúa si la vuelta entra y falla después de AC:600. Hay que provocar el fallo dentro de `switchTo`.
  - Al final, bloquear `c.vault`, abrirla y cambiar a la otra. Hoy no se abriría.

**H-2. Baja. Si la primera falta de memoria es del propio cambio, la app se cierra.**

- **Dónde:** AC:743-748 y AC:759, y «Elegir» en `ui/screens/VaultPickerScreen.kt:255`. `runMarked` (AC:975-988) captura `Exception`, no `OutOfMemoryError`.
- **Precondición:** una sola falta de memoria en `registry.create`, `startClock`, `slot` o `switchTo`.
- **Origen:** ya pasaba antes y no estaba en la revisión anterior. Los tests nuevos no lo ven, porque su primer fallo siempre sale del guardado, ya convertido en `CryptoFailure`.
- **Arreglo mínimo:** en `runMarked`, `catch (e: OutOfMemoryError) { VAULT_FAILED }`, que no afirma nada falso. Tiene que ir **junto con H-1**: sin él, cambiaría un cierre que se cura solo por una app bloqueada. Si el director prefiere otra tarea, debe quedar escrito en el plan.

### El añadido de `dropVault`: finales posibles

| Qué pasa | En pantalla | En la lista | `activeId` |
|---|---|---|---|
| Vuelve a la primera o a la segunda | la de antes | solo la de antes | bien |
| No vuelve y falla antes de AC:600 | la nueva, cerrada | las dos | bien |
| No vuelve y falla después de AC:600 | la nueva, cerrada | las dos | **mal (caso 1)** |
| El cambio quedó a medias y no vuelve | la de antes | solo la de antes | **mal (caso 2)** |
| No hay memoria ni para entrar en AC:753 | la que estuviera | las dos | bien, salvo cambio a medias |
| Falla `registry.remove` antes de escribir | la de antes | las dos, la nueva sin contenido o recién creada | bien |
| Falla `registry.remove` al borrar la carpeta | la de antes | solo la de antes | bien |

**`pruneOrphans`** (`vault/VaultRegistry.kt:158-169`) borra solo carpetas que no están en `vaults.json`.
- En los finales en que la nueva sigue en la lista, no la toca.
- En el último, borra los restos de la nueva, que es lo correcto.

**Mi opinión: el añadido es correcto y mejor que lo de antes.** Sin él, quedaba en pantalla una bóveda fuera de la lista: se podía llenar, y el siguiente arranque la borraba. Pero necesita H-1 para cumplir lo que dice su comentario («the switch is tried twice»).

### Vectores teóricos

- **V-1. Baja.** En `FileCrypto.kt:86` y `:151`, `block()` devuelve un `Long` genérico, y ese objeto se reserva después de crear el flujo y antes de `valor = it`.
  - Si falla justo ahí, el flujo no se suelta. Lo mismo si falla `runBlocking` tras terminar `derive`.
  - El comentario de `KdfLock.kt:65` («no object») es exacto para claves, no para números. Basta corregirlo y aceptarlo como límite.
- **V-2. Baja.** Si no hay memoria ni para entrar en AC:753, no se ejecuta el `store.lock` de `quedaCerrada`. Una bóveda ya abierta seguiría abierta aunque se hubiera salido de la app. Con `name = ""`, que es lo que pasa la pantalla, no he encontrado un camino normal. Se cierra llamando a `store.lock`, que no suspende, antes de `withContext`.
- **V-3. Baja.** `registry.remove` puede escribir el archivo y fallar antes de AC → `VaultRegistry.kt:187`. La nueva seguiría en la lista de memoria, pero no en el archivo.
  - Si el usuario la llena y además falla la escritura de `setLastOpened`, que se traga (AC:615-619), el siguiente arranque la borraría.
  - Hacen falta falta de memoria y disco lleno. Cualquier otra escritura del registro lo cura.

### Tests

- **Los que faltaban** están: vuelta atrás, adjunto, `IllegalStateException`, `LEFT_APP`, cabecera, carpeta de importar, `checkMasterToDelete` y `removed`.
- **Qué cambios no harían caer:**
  - quitar `alDeshacer` de `slots.remove`, `forgetClock`, `registry.remove` o `settings.update`;
  - todo H-1 y H-2.
- `laClaveSeApuntaSinReservarNada` lee el código fuente, no el comportamiento. Lo dice, y es razonable.

**Para ejecutar**, desde `/home/user/clavero-parte-3`: `./gradlew :app:testDebugUnitTest --no-daemon --max-workers=1`. Espero 0 fallos. `FallaAlEntrar` depende del nombre del método en la pila (`OutOfMemoryForTests.kt:50`), así que solo se confirma ejecutándolo.

---

## B. La 3.10

Rutas desde `/home/user/clavero-parte-3r/nucleo/src/`. **Sin hallazgos que impidan unir.**

**El `Vec` nuevo** (`boveda/limites.rs:178-195`):
- **Orden e índices:** `zip` numera la lista original antes de filtrar, con los mismos índices con los que `Recorte` midió.
- **Empates:** se deciden antes, por fecha e índice global (`:402`). El cambio no los toca.
- **Reserva justa:** `try_reserve_exact` con la cuenta de las que quedan (`prim/mod.rs:22`). `extend` pone exactamente esas, así que no crece ni reserva sin control.
- **Si falla la reserva:** ocurre antes de `take`, con el historial entero en su sitio. Sale `SinMemoria`, y lo suelta quien llama.
- **Borrado:** las quitadas se sueltan al filtrar y la lista vieja al acabar. Las dos pasan por el asignador que pone a cero.
- **Si no queda ninguna:** `Vec::new()`, sin reserva.
- **Si no se quita ninguna:** no se toca nada.

**`sin_borrar`** (`asignador.rs:334-344`) mide lo que dice, con dos matices:
- Suma las reservas de `alloc` y `alloc_zeroed`; `realloc` pasa por `alloc` y cuenta una vez. Las que fallan no cuentan.
- Cuenta los bytes que pasan por `poner_a_cero`, no mira si quedan a cero. Si se quitara `bloque.zeroize()` y se dejara la cuenta (`:38-40`), este test no caería.
- Es por hilo, y solo vale la diferencia. El comentario lo dice, y el test lo usa así.

**Lo demás:**

| Punto | Estado | Evidencia |
|---|---|---|
| B-1 | Cerrado | `capacity() == 20` en las dos entradas (`limites.rs:1469-1472`). La cuenta pasa de 98 a 99 por la reserva de la entrada `b` |
| B-2 | Cerrado | `jni/mod.rs:845-849`. El test de 24 MiB pasa ya por `pasar_a_version_4` y caería con `usize::MAX`, porque compara con el oráculo |
| Empate | Cerrado | En Rust (`limites.rs:1404-1416`) y contra el oráculo (`LimitesDiferencialTest.kt:468-477`), en los dos órdenes. Caería si se diera prioridad a las convertidas o a las propias |
| Textos | Cerrados | El invariante «sin repetir» en `modelo.rs` y el matiz de las 111 llamadas son exactos |

**Para ejecutar:**
- `cd /home/user/clavero-parte-3r/nucleo && cargo test --locked --lib`, y lo mismo con `--release`. Espero verde, con 99 y 110 en los dos perfiles.
- `LimitesDiferencialTest`, en verde.

---

## Archivos, riesgos y decisiones

- **Archivos y cambios:** ninguno.
- **Riesgo principal:** H-1. No pierde datos, pero deja al usuario sin poder abrir su bóveda hasta cerrar la app del todo.
- **Para el director:** aceptar el añadido de `dropVault` (yo lo aceptaría, con H-1), decidir si H-2 entra aquí, y aceptar V-1 y V-3 como límites.

## Revisión experto-seguridad-cripto
No cambian primitivas, formatos ni costes. Las claves se borran en los caminos nuevos sin tocar la de la bóveda abierta (VS:527-532, 1642-1644). Queda V-1 para el flujo nativo.

## Revisión Ingeniero Móvil Senior
Quedan el cambio a medias (H-1, AC:592-613) y un cierre de la app (H-2, AC:975-988). La cancelación y el bloqueo al salir se respetan, salvo V-2.

## Revisión Doctor Rust PhD
Sin `unsafe` nuevo. Las dos llamadas añadidas al asignador son solo de tests (`asignador.rs:56-57`, `:72-73`) y no reservan. `mem::take` y `extend` mueven estructuras, no copian textos.

## Textos para el Abogado Digital (revisión final)
Ningún texto visible nuevo. H-2 reutilizaría `VAULT_FAILED`.
