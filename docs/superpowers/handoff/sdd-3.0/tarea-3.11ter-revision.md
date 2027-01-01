## Revisión de la 3.11 ter

**Veredicto: se une con arreglos, todos de severidad baja.** El código de los dos *commits* hace lo que pide R92. No hay hallazgos críticos, altos ni medios. Los arreglos son un caso de test, varios comentarios y una decisión sobre un texto. Basta con revisar ese diff.

Solo he leído; no he ejecutado nada. Las rutas salen de `/home/user/clavero-parte-3/`.

### Lo que pediste mirar

**1. `Texto::igual` (`nucleo/src/boveda/texto.rs:58-65`): correcto.**
- El `black_box` va sobre el `fold` entero (`:62`), y el `== 0` queda fuera (`:64`).
- Los largos se miran antes, con `&&`. Si coinciden, `zip` no recorta nada y se recorre todo.
- El resultado es el de antes para cualquier par: el OR de los XOR vale 0 solo si todas las unidades son iguales. Dos textos vacíos dan `true`.
- Hay una sola representación interna, `Zeroizing<Vec<u16>>` (`:15`).
- Las llamadas están en `cambios.rs`, `historial.rs` y `modelo.rs`, todas dentro de `boveda/`. Ninguna compara una etiqueta ni un MAC.
- No garantiza tiempo constante, y el comentario lo dice (`:54-57`).

**2. `nucleo/benches/medidas.rs`: correcto, con un matiz en el comentario (B-4).**
- Sin la lectura, el cambio se construye antes del reloj (`:611-612`), como antes.
- Con la lectura, se bloquea y después se lee, dentro del reloj (`:612-614`). También cuenta cambiar una entrada, que es despreciable.
- Crear e importar conservan su tramo (`:654-668`): mismo arranque, mismo `bloquear`, mismo final y mismo orden de ejecución.

**3. `AutoBackup.kt`: correcto.**
- **Misma lista:** `temps(list)` saca de `list` el testigo y los nombres (`:1421-1437`).
- **Ningún temporal borrado:** en `rotate` solo se borra lo de `toDelete` (`:1439-1445`), y su única parte elegida por nombre es `temps(before).first`, que queda vacía. Los otros borrados son de la copia propia: `removed` (`:1197`), `discard` (`:1352`) y `fill` (`:1339`).
- **Lo apuntado** se sigue borrando por su id (`old` y `surplus`, `:1401` y `:1438`).
- **Sin el testigo en la lista:** `trustedList` devuelve `null` y `rotate` lanza `IOException` (`:1394`, `:1453`). No se llega a `temps` con esa lista.
- **A6:** queda pendiente si hay algún temporal con fecha legible sin apuntar. Uno con fecha imposible no la frena, como antes (`:1431`).
- **Sin peligro para las copias nuevas:** los destinos que quedan se guardan como lista, aunque sea vacía, así que una petición pendiente no pasa a borrarlas.
- **Proveedor normal:** `oldNames` es falso y el resultado es el de antes. Si el nombre viejo es pasajero, A6 termina en la copia siguiente.

**4. Tests.** El diff solo añade líneas en `AutoBackupTest.kt` y `texto.rs`, así que ningún test anterior se ha relajado. `unaCopiaApuntadaConNombreTemporalNoSeBorra` sigue vigilando el id nuevo en `listed`, por su caso con A6.

| Cambio en el código | ¿Cae algún test? |
|---|---|
| Quitar la regla entera | Sí, los dos nuevos |
| Quitar `it.id == newest.id` | Sí, `rotationRemovesAStaleTemp` |
| Quitar `endsWith(TEMP_SUFFIX)` | Sí, los de limpieza de temporales |
| Quitar `leftovers.isNotEmpty()` | Sí, `siLaNuevaSale…` |
| **Quitar `fresh`** | **No** (B-1) |
| **Calcular `oldNames` una vez, con `before`** | **No** (B-2) |
| `^` por `\|`, o saltar la última unidad | Sí, `iguales_en_cada_sitio` |
| Quitar el `black_box` | No, y un test funcional no puede verlo |

### Defectos comprobados

**B-1 (Baja). Falta un test para el temporal reciente en una carpeta compartida.** `AutoBackup.kt:1436`; `AutoBackupTest.kt:2818-2854`.
- **Qué pasa:** en los dos casos nuevos, lo ajeno cae en `leftovers`: uno va sin compartir y el otro tiene días. Con `emptyList() to leftovers.isNotEmpty()`, todos los tests siguen en verde.
- **Por qué importa:** con ese cambio, A6 diría que ha terminado dejando una copia entera de menos de 24 h, quizá con la maestra de antes. Pasaría tras importar en una carpeta que usa otra bóveda.
- **Arreglo:** un tercer caso, tras importar y con `shared = true`. Hay que verlo en rojo quitando `fresh ||`.

**B-2 (Baja). Con nombres que cambian entre las dos listas, el texto de A6 no es exacto, y nada lo prueba.** `AutoBackup.kt:1460-1475`.
- **Precondición:** A6, la lista de antes con la nueva en `.tmp`, la de después con los nombres bien, y un resto de verdad sin apuntar.
- **Qué pasa:** ese resto sale en `leftovers` sin que se haya intentado borrar. Se dice `AUTO_BACKUP_OLD_NOT_DELETED` («no se pudieron borrar las antiguas») aunque todos los destinos se hayan borrado. Según su KDoc (`:187-189`), tocaría `AUTO_BACKUP_TEMP_LEFT`.
- **Impacto:** solo el texto. No se borra nada de más y la petición sigue pendiente.
- **Arreglo:** para elegir el texto, contar solo los `leftovers` que estaban en `toDelete`, sin tocar `done`. Si se deja así, decirlo en el comentario. En los dos casos, un test con los nombres viejos solo en la primera lista, que además cubre «la misma lista».

**B-3 (Baja). Cuatro comentarios ya no son ciertos del todo.** Todos en `AutoBackup.kt`.
- `:1406-1408`: «at the latest [STALE_TEMP_MS] later it is stale and goes, so the request always ends».
- `:188-191`: que lo que frena A6 es un temporal de las últimas 24 h en una carpeta compartida, y que se irá en 24 h como mucho.
- `:109`: «cut copies, never complete ones». R92 existe porque pueden estar enteras.
- `:361-363`: el KDoc de la clase cuenta qué temporales se borran sin la excepción de R92.
- **Arreglo:** añadir la excepción en cada uno.

**B-4 (Baja). El comentario de la medida no dice todo lo que queda fuera.** `nucleo/benches/medidas.rs:566-570`.
- La lista de lo que no se mide nombra el puente al importar, al abrir y al entregar. No nombra lo de esta entrada: que Kotlin escriba el JSON y que se copie a Rust, unos 24 MiB.
- Tal como está, «con la lectura» puede tomarse por la operación completa, y R92 dice que esa no existe hasta la 3.13.
- **Arreglo:** una frase más. De paso, citar la 3.11 ter en `:11`.

**B-5 (Baja). `iguales_en_cada_sitio` alarga el Miri de la CI sin aportar nada allí.** `texto.rs:162-181`; `.github/workflows/build-apk.yml:943`.
- El código no lleva `unsafe`, y el autor midió 2 min 40 s. El trabajo tiene un tope de 60 minutos (`:746`).
- **Arreglo:** menos largos solo con `cfg!(miri)`, por ejemplo hasta 20, y 70 en lo demás.
- No sé cuánto margen queda: se ve en la duración del trabajo `nucleo` de la última CI.

### Vectores teóricos

**T-1 (Baja; al director, para el texto de L-3.3b-5). Si A6 no termina nunca, las copias antiguas se van perdiendo.**
- **Precondición:** un proveedor que siempre enseña la nueva con `.tmp` y un temporal sin apuntar. R92 no conoce ninguno así.
- **Qué pasa:** con la petición pendiente, `runDue` hace una copia en cada desbloqueo y en cada apertura con la bóveda abierta, aunque no haya cambios (`AutoBackup.kt:602-615`). `surplus` sigue rotando por id (`:1401`).
- **Efecto:** con «Conservar las 5», unas cinco aperturas dejan cinco copias del mismo estado. Antes, un temporal reciente frenaba A6 24 h como mucho; ahora puede no tener fin. L-3.3b-5 dice que A6 no termina, pero no dice esto.
- **Mínimo:** añadirlo al límite. La salida es borrar a mano el temporal de la carpeta.

**T-2 (Informativa). La regla solo reconoce nombres que acaban en `.tmp`,** como está escrita en R92. Si un proveedor enseñara la nueva como `….sgbak.tmp (1)` y las demás con `.tmp`, la regla no saltaría. No tengo evidencia de ninguno. Si apareciera, la condición más fuerte es «la lista no enseña la nueva con su nombre definitivo».

### Sin comprobar

- **La medida** sigue pendiente, como dice el informe del autor. No la pido aquí: la decide R92.
- **Antes de unir, según R92:** `:app:testDebugUnitTest :app:lintDebug`, `jvm-check` y la lista de `nucleo-rust.md`, con 0 fallos. El autor solo ejecutó 18 clases de `:app`.
- **Los rojos del informe** los he contrastado leyendo el código y encajan; no los he reproducido.
- **La regla con el `SafBackupTarget` real** no se prueba hasta `listaAMedias`, en la 3.6 bis (línea 946 del plan).

### Secciones de especialista

**Revisión experto-seguridad-cripto:** no cambian primitivas, claves, formatos ni `zeroize`. `igual` no crea copias del secreto (`texto.rs:59-63`). La regla nueva solo quita borrados por nombre (`AutoBackup.kt:1436`), y A6 no se da por hecho mientras quede un temporal con fecha legible (`:1468`). Ningún registro ni texto lleva datos.

**Revisión Ingeniero Móvil Senior:** sin estado, ajustes, permisos ni llamadas nuevas a la carpeta. `generation` y el destino se siguen mirando antes de cada borrado (`AutoBackup.kt:1441-1443`).

**Revisión Doctor Rust PhD:** sin `unsafe`, crates ni cambios de FFI. `black_box` sobre el acumulado obliga en la práctica a calcularlo entero; no es una garantía del lenguaje, y el código no la promete. El test rota el bit por las 16 posiciones y llega a 70 unidades, suficiente para el bucle vectorizado y su resto.

**Textos para el Abogado Digital (revisión final):** ningún texto nuevo. Sigue pendiente lo que apuntó R92: `AUTO_BACKUP_TEMP_LEFT` dice «a medio escribir» de un archivo que puede estar entero (`AutoBackup.kt:193-195`).

**Decisiones pendientes:** T-1, del director. En B-2, arreglar el texto o dejarlo dicho en el comentario.

---

### Segunda vuelta de la 3.11 ter

**Veredicto: se une.** R92-7 está bien hecha y B-1 a B-5 están cerrados. Quedan dos detalles de severidad baja, de comentarios y de un test; no cambian el comportamiento ni piden otra vuelta. Solo he leído, no he ejecutado nada. Las rutas salen de `/home/user/clavero-parte-3/`.

### Lo que pediste comprobar

**1. R92-7: correcta** (`app/src/main/java/app/seguridad/vault/AutoBackup.kt`).

| Lista con nombres viejos | Qué se borra por el nombre | A6 |
|---|---|---|
| La de antes (`:1441`) | Nada | Los temporales no la frenan (`:1463-1464`) y se cuentan |
| Solo la de después | Los restos que la de antes daba como temporales, cuando enseñaba bien la copia nueva | Lo que siga en la carpeta se cuenta; lo ya borrado no está en `last` y no se cuenta |
| Las dos | Nada | Como la primera fila |

- **Solo la de después:** lo borrado antes salió de una lista cuyos nombres valían. El riesgo que queda es el que L-3.3b-5 ya nombra. Si la carpeta no dejó borrar un resto, A6 termina, lo cuenta, y la rotación normal lo reintenta.
- **Sin contar de más:** se recorre `last` una sola vez (`:1467-1471`), así que cada archivo cuenta una vez. La copia nueva se excluye por su id, y las apuntadas, por `ownedIds` e `importIds`.

**2. `done` y el caso normal: correctos.**
- `done` sigue pidiendo `targetsLeft` vacío (`:1473`), y `targetsLeft` sale de los ids, no de los nombres (`:1472`).
- Sin nombres viejos, `namesLost` es falso: `toDelete`, `temps(last)`, el recuento, `done` y el error salen igual que en `fdff1467`. Sin A6 se vuelve antes de llegar a lo nuevo (`:1459-1461`).

**3. El texto es cierto en cada caso.**
- **Termina con archivos sin apuntar:** el texto de hecho solo habla de las copias apuntadas, y `autoBackupUnlistedText` dice que las otras no se han borrado y que «puede» que se abran con una contraseña anterior. También es cierto si se intentó borrar un resto y la carpeta no dejó.
- **Queda un destino:** sale `AUTO_BACKUP_OLD_NOT_DELETED`, y la petición sigue pendiente.
- **`AUTO_BACKUP_TEMP_LEFT`** ya solo sale con los nombres bien, así que sus comentarios (`:188-192` y `:1406-1409`) vuelven a ser ciertos.

**4. B-1 a B-5: cerrados.**
- **B-1:** está el caso tras importar con la carpeta compartida.
- **B-2:** resuelto al mirar las dos listas, con un test para cada una.
- **B-3:** corregidos los cuatro comentarios que pide la adenda.
- **B-4:** el comentario de la medida dice que falta que Kotlin escriba el JSON y que se copie a Rust (`nucleo/benches/medidas.rs:571`).
- **B-5:** con Miri, hasta 20 unidades (`nucleo/src/boveda/texto.rs`); fuera de Miri siguen las 70.

**Los cuatro tests caen al quitar cada parte.** La tabla de rojos del informe encaja con el código; no la he reproducido. Solo cambian de valor esperado los dos tests de R92. En `cuandoLosNombresVuelvenSeLimpianLosRestos` ya no se mira `replaced` en la copia siguiente, y es correcto: la petición terminó en la anterior.

T-1 queda cerrado: `conNombresViejosA6NoRepiteCopias` comprueba seis desbloqueos sin copias nuevas. El plan ya lleva L-3.3b-5 corregido y L-3.3b-6.

### Hallazgos

**Críticos, altos y medios:** ninguno.

**C-1 (Baja). Otros comentarios aún dicen que A6 solo termina sin ningún temporal.** Con R92-7 hay una excepción: con nombres viejos termina y los cuenta.
- `AutoBackup.kt:275-278`, `:378-379`, `:1050-1051` y `:1278`, y `settings/Settings.kt:434`.
- `AutoBackup.kt:297` dice que `unlistedLeft` cuenta archivos con «exactly a copy's name»; ahora también los que se enseñan con `.tmp`.
- **Arreglo:** «or counted as unlisted (R92)» en cada uno.

**C-2 (Baja). Ningún test comprueba que una copia apuntada que se queda no se cuenta cuando hay nombres viejos.**
- En `siLaNuevaSale…`, A6 borra todas las apuntadas, así que al final no queda ninguna que se pudiera contar por error.
- `unaCopiaApuntadaConNombreTemporalNoSeBorra`, en su caso «new» con A6, sí deja dos automáticas y una de antes de importar, pero no mira `unlistedLeft` (`AutoBackupTest.kt:2791-2796`).
- Hoy el código lo hace bien, porque la exclusión es la misma que con nombres normales (`AutoBackup.kt:1470`).
- **Arreglo:** añadir ahí `assertEquals(que, 0, results.last().unlistedLeft)`. No cambia ningún valor esperado.

### Sin comprobar

- Las pruebas que R92 pide antes de unir: `:app:testDebugUnitTest :app:lintDebug`, `jvm-check` y la lista de `nucleo-rust.md`, con 0 fallos. El informe solo trae 18 clases de `:app`.
- La medida de arm64, en la CI siguiente. Las de x86_64 del informe quedan por debajo de 1,75; la más alta, 1,45.

**Revisión experto-seguridad-cripto:** sin cambios en primitivas, claves ni formatos. El arreglo no añade ningún borrado por nombre (`AutoBackup.kt:1441`), y una copia apuntada con la maestra de antes sigue dejando A6 pendiente (`:1472-1473`).
**Revisión Ingeniero Móvil Senior:** sin estado, ajustes ni llamadas nuevas a la carpeta. Se quita la repetición de copias en cada apertura por nombres viejos.
**Revisión Doctor Rust PhD:** en Rust solo cambian un test y comentarios.
**Textos para el Abogado Digital (revisión final):** `autoBackupUnlistedText` no cambia, pero ahora cuenta también archivos que la carpeta enseña con `.tmp`, como ya apunta la adenda.

**Decisiones pendientes:** ninguna.
