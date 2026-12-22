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
