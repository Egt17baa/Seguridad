# Repaso del delta de code-review, parte 1

**Alcance:** `29f8240a` y `94692b12`. Las pruebas corrieron en un clon del scratchpad, ya borrado; el árbol principal no se ha tocado. Las líneas son de `/home/user/Seguridad/app/src/main/java/app/seguridad/vault/VaultStore.kt`.

**Veredicto: aprobado con cambios.** CR-1, CR-2 y DIR-1 están cerrados. R14-26 cumple en los tramos que tienen test, pero quedan huecos: CR-3 y CR-4 (Menores) y CR-5 (Info). CR-3 lo introduce este delta, así que conviene arreglarlo antes de fijar C. No hay Críticos ni Importantes: no vuelve al director.

## Hallazgos nuevos

| Id | Gravedad | Dónde | Qué pasa | Estado | Origen |
|---|---|---|---|---|---|
| CR-3 | Menor | `:2066-2078` | Si la memoria falta con el archivo **ya escrito**, se deshace igual y la bóveda nueva queda sin sus adjuntos | **Reproducido** | **De este delta** ante un `Error`; ante una excepción ya pasaba |
| CR-4 | Menor | `:2114-2115`, `:2126`, `:2093` | Un segundo `Error` al deshacer corta la devolución de los adjuntos | `putBack`, **reproducido**; lo demás, por lectura | Anterior; no lo cubre R14-26 |
| CR-5 | Info | `:2081` | Un `Error` después de guardar deja la clave nueva sin borrar, y la bóveda antigua abierta sobre el archivo nuevo | **Reproducido** con `onClockReset` lanzando | Anterior |

### CR-3. Se deshace con la bóveda nueva ya en el disco
- **Causa:** «no guardada» se decide por la revisión, que solo sube en `changed()`, después de `save`. Un `Error` entre el `rename` del archivo y `changed()` se toma por un guardado fallido.
- **Prueba:** importar una copia con un adjunto en un hueco vacío, con `writeFile` escribiendo y lanzando después `OutOfMemoryError`.

| | Adjuntos en disco | Ajustes deshechos | Tras reiniciar y abrir |
|---|---|---|---|
| Antes del delta | 1 | 0 | El adjunto se abre |
| Con el delta | 0 | 1 | «El adjunto está dañado o se ha cambiado» |

- **Alcance:** la ventana es mínima y la copia importada sigue existiendo, así que se puede repetir. Aun así, es justo lo que RBB-7 evita al crear.
- **Arreglo:** una marca local que se pone dentro del bloque de `io`, justo después de `writeFile`.
  - Con ella puesta, no se devuelven los adjuntos ni se deshacen los ajustes, y la importación sigue como guardada (`changed()`, `opened`).
  - El `undo` de fuera usa la misma marca, también en el camino sin adjuntos.
  - El test debe lanzar el error al volver de `io`, no dentro de `writeFile`.

### CR-4. Un segundo fallo mientras se deshace
- **`putBack`:** solo captura `Exception`, aunque su KDoc dice «never throws». Con dos adjuntos y un `Error` en uno, el otro no vuelve. Después `importReplace` borra la carpeta temporal, donde está el antiguo.
- **`moveIn`:** `Moved(...)` se crea después de apartar el archivo. Si falta memoria ahí, ese archivo no está en la lista y se pierde con la carpeta temporal.
- **`undo`:** solo captura `Exception`; un `Error` suyo sustituye al original.
- **Alcance:** hacen falta dos fallos seguidos, salvo en `moveIn`, donde basta uno. Solo importa si la copia trae un adjunto con el mismo identificador que uno de la bóveda.
- **Arreglo:** `Throwable` en `putBack` y en `undo`, y en `moveIn` apuntar el movimiento antes de apartar el archivo.

### CR-5. Después de guardar
- `onClockReset` y `opened` quedan fuera de todo `try`. Si el primero lanza, la clave nueva no se borra. La bóveda antigua sigue abierta en memoria, y su siguiente guardado escribiría encima de la importada.
- **Arreglo:** `opened` antes que `onClockReset`, y borrar la clave ante un `Throwable` si la bóveda no quedó abierta con ella, como hace `creationFailed`.

## 1. CR-1 y CR-2: cerrados
- **CR-1:** la copia automática y el diálogo dejan la bóveda abierta, y el siguiente guardado escribe lo retenido. `completeUpgradeLocked` devuelve `false`, conserva la elección y se puede reintentar.
- **CR-2:** la marca va después de guardar al crear, al importar sin adjuntos y con ellos. Si falla el guardado, la siguiente apertura pide la copia.

## 2. `replace` y `moveIn`
- **Bien, con tests:**
  - los fallos al apartar, mover y guardar borran la clave y deshacen los ajustes una sola vez;
  - los adjuntos vuelven si fallan `moveIn` o el guardado antes de escribir;
  - un `Error` en `beforeReplace` borra la clave y no deshace nada.
- **Con la bóveda nueva guardada y abierta no se deshace nada:** la revisión ya ha subido. La excepción es el tramo de CR-3.
- **La clave no se borra estando en uso:** con la revisión sin subir, `opened` aún no ha corrido.

## 3. DIR-1: `null` no crea otro problema
Caso RBB-7, con el archivo nuevo escrito y sin memoria para leerlo. **Ejecutado:**
- **Qué ve el usuario:** «Ahora no hay memoria suficiente para esta operación. Cierra Clavero del todo, vuelve a abrirlo e inténtalo otra vez.», y sigue en «Crea tu bóveda».
- **Al reiniciar:** `load` la lee, sale bloqueada y se abre con su maestra.
- **Si crea otra sin reiniciar:** la primera se aparta entera, idéntica byte a byte, en `vault.bin.bad-…`. Importar pasa por el mismo `keepAside` (por lectura).
- **Pisarla sin apartarla:** solo si `renameTo` falla, que ya va a la parte 3. Desbloquear y guardar no hacen nada sin bóveda en memoria.
- **Borrarla:** `deleteVault` responde `KEPT_DAMAGED` si el hueco no está vacío (por lectura).

Ese caso no tiene test en el delta. Conviene añadirlo: antes quedaba `Locked` y ahora `NoVault`, y nada fija ese cambio.

## 4. Los cuatro desvíos: correctos
1. **La marca, después de `opened`:** bien. Solo se lee al desbloquear, con el mutex.
2. **La falta de memoria al marcar, capturada:** necesario. Sin ello, crear diría que falló con la bóveda hecha.
3. **Dos borrados más de la clave:** correctos, y lo que sale no cambia.
4. **Borrar la clave antes de `putBack`:** correcto, y más seguro visto CR-4.

## 5. Tests
- **Con el `VaultStore.kt` de antes del delta y los tests nuevos:** 67 tests, 14 en rojo, los 14 que dice el informe. `importarGuardadoPoneLaMarca` pasa, como control.
- **Con el delta:** las dos clases, en verde (con mis cuatro sondas).
- **Ninguno anterior pierde fuerza:** ningún valor esperado cambia. El `SinMemoria` común hace lo mismo que el dispatcher que sustituye en `sinMemoriaAlOrdenarNoQuedaLaClave`.

**No comprobado:** la suite completa de la app y de `jvm-check` (son del informe), y la falta de memoria real en un móvil.

## Revisión experto-seguridad-cripto
La clave se borra en todos los fallos anteriores a escribir. Queda sin borrar en el tramo posterior a guardar (CR-5, `:2081`). No cambian formatos ni primitivas.

## Revisión Ingeniero Móvil Senior
CR-3 es un desacuerdo entre estado y disco (`:2066-2078`). El orden de los cerrojos y los hilos no cambia.

## Revisión Doctor Rust PhD
El delta no toca `nucleo/` ni el puente.

## Textos para el Abogado Digital (revisión final)
Ninguno.

---

## Repaso de CR-3 a CR-5, parte 1

Commit `39873644`, leído entero desde `replace` hasta `putBack` y probado en un clon ya borrado. Rutas y líneas: `/home/user/Seguridad/app/src/main/java/app/seguridad/vault/VaultStore.kt`.

**Veredicto: CR-3, CR-4 y CR-5, cerrados. `39873644` vale como candidato para la auditoría.** Solo hay un hallazgo nuevo, informativo y prácticamente inalcanzable (CR-6). No pide otro delta: puede ir a la ronda de la auditoría.

## 1. Los tres hallazgos

| | Estado | Prueba |
|---|---|---|
| CR-3 | Cerrado | `importarConElArchivoYaEscritoNoSeDeshace` (4 casos): falla con el `VaultStore.kt` de `94692b12` y pasa con el nuevo. Mi reproducción literal, con el error *dentro* de `writeFile`, sigue deshaciendo: es CR-6. |
| CR-4 | Cerrado | Mi reproducción (un `Error` con un adjunto) está ahora como test: `unErrorConUnAdjuntoNoImpideDevolverLosDemas`. También `unErrorAlDeshacerNoTapaElPrimero` y `importarQueFallaAlVolverDeMoverDevuelveLosAdjuntos`. Los tres fallan con el código anterior. |
| CR-5 | Cerrado | `importarQueFallaAlBajarElRelojDejaAbiertaLaImportada` y `importarQueFallaAlAbrirQuedaBloqueadaConLaImportada`. Los dos fallan con el código anterior. |

**Ejecuciones:**
- **Con el código nuevo:** `app.seguridad.vault.*` e `InternoTest`, 1 106 tests y 0 fallos (incluye mis 4 sondas; una, P1, solo imprime lo que pasa). `CopiaAntesDe30Test` pasó aparte con `InternoTest`: 80 y 0.
- **Con el `VaultStore.kt` de `94692b12`:** fallan 7 tests, los mismos que dice el informe.

## 2. La tabla, tramo a tramo

Coincide con el código. De lo que estaba «por lectura», he probado:
- **3 bis, volver de `keepAside`** (con adjuntos y sin ellos):
  - la clave se borra, los ajustes se deshacen una vez y el estado queda en `NoVault`;
  - el archivo ilegible y su carpeta de adjuntos quedan enteros en `.bad-…`;
  - después se puede crear otra bóveda.
- **4, entre los dos movimientos del mismo adjunto** (el antiguo apartado, el nuevo sin mover): vuelve el de antes.

Siguen solo por lectura:
- el orden «apuntar y después apartar» de `moveIn` (l. 2129), que es correcto;
- el `Error` que no es de memoria en el tramo 1;
- la limpieza del tramo 8.

## 3. El camino normal

Sondas con bóveda abierta y con hueco vacío, con adjuntos y sin ellos, en cuatro momentos (16 casos):

| Momento | Resultado |
|---|---|
| Bloqueo en los ajustes o al escribir | `Locked` con la importada, clave borrada, nada deshecho; el reloj solo baja |
| Bloqueo al bajar el reloj | `Locked`, clave borrada |
| Quien llama se cancela en los ajustes | La importación termina y queda abierta |

En los 16 casos la revisión sube 1, y la importada se abre después con su maestra y su adjunto, también al reiniciar.

Por lectura:
- **Época y generación:** sin cambios. `nextGeneration()` sigue antes que los ajustes.
- **Reloj (A11):** con adjuntos, el orden pasa de «baja, abre» a «abre, baja», como ya era sin adjuntos. `resetClock` fija la hora actual (`AppContainer.kt:349`), así que el valor final es el mismo.
- **Marca de la copia y recogida de adjuntos:** siempre después de guardar y abrir. La recogida solo actúa con la bóveda abierta.

## 4. Límites declarados

Ninguno es peor de lo que dice el informe. Falta una consecuencia, inocua: si falla `onClockReset` (tramo 7), tampoco se pone la marca ni se recogen los adjuntos. El efecto es una copia de más y una limpieza que queda para después.

## Hallazgos

| | Gravedad | Dónde | Escenario | Estado | Arreglo |
|---|---|---|---|---|---|
| CR-6 | Info | `save`, l. 539; `core/AtomicFile.kt`, `Files.move` | El archivo ya está renombrado y salta un `Error` antes de que vuelva `writeFile`. `written` sigue en `false` y se deshace con el archivo nuevo en el disco. En un hueco vacío queda `NoVault`, y al reiniciar aparece la importada sin sus adjuntos. | Reproducido solo con un `writeFile` de prueba que escribe y después lanza. En producción no veo nada tras el renombrado que reserve memoria. | Ninguno ahora. Basta con añadirlo a los límites declarados. |

**CR-6 frente a la 2.1.3:** con una `Exception` pasa lo mismo. Con un `Error`, la 2.1.3 no devolvía los adjuntos (su `catch` era de `Exception`), así que en esa ventana teórica la rama es algo peor. A cambio, arregla los fallos por memoria antes de escribir, que sí son alcanzables. No justifica otro delta.

## No comprobado

- La falta de memoria real en un móvil.
- La orden completa de la app, `lintDebug` y `assembleDebug`: no los he repetido.
- Al terminar, `HEAD` estaba en `e1e8daeb` y había cambios ajenos sin confirmar en CI, scripts y tests. No los he mirado ni tocado. El código de la app no ha cambiado desde `39873644`.

## Revisión experto-seguridad-cripto

- Si la importación no se guarda, la clave nueva se borra (l. 2075). Si se guarda y no se puede abrir, se borran la nueva y la antigua (l. 2089).
- La bóveda antigua ya no puede escribirse sobre la importada: `opened` va antes que el reloj (l. 2064).
- El reloj solo baja con la bóveda guardada. No cambia ninguna primitiva ni formato.
- Queda el límite ya declarado de la clave sin borrar si falta memoria justo al devolverla `derive`.

## Revisión Ingeniero Móvil Senior

- Un solo `try` dentro de `NonCancellable` cubre los dos caminos, y la cancelación no lo corta.
- `importedNotOpened` llama a `lock()` con el mismo monitor, que es reentrante: no hay bloqueo mutuo.
- `returnMoved` (l. 2097) puede hacer unos pocos renombrados en el hilo que llama, solo si no se puede ir a `io`. Es aceptable.

## Revisión Doctor Rust PhD

Sin cambios en `nucleo/` ni en el puente.

## Textos para el Abogado Digital (revisión final)

Ninguno.
