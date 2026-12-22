# Arreglos de code-review, parte 1 (CR-1, CR-2, R14-26 y DIR-1)

22-12-2026. Todo en `app/src/main/java/app/seguridad/vault/VaultStore.kt`; los tests, en `CopiaAntesDe30Test` (CR-1 y CR-2) e `InternoTest` (R14-26 y DIR-1). No cambian formatos, textos, permisos ni dependencias.

## CR-1. Sin memoria después de la copia

- **`completeCoreLocked`:** la falta de memoria al apuntar lo que retuvo la apertura se trata como un disco lleno. La bóveda sigue abierta, lo retenido queda en memoria y el siguiente guardado lo escribe. Lo mismo si falla al poner la marca.
- **`completeUpgradeLocked`:** devuelve `false`, como con un disco lleno. El archivo sigue siendo el de antes, el usuario recibe la pregunta de siempre y puede reintentar.
- **Claves y estado en el paso a v4:** la función no maneja ninguna clave propia: la de la bóveda abierta sigue en el almacén y se borra al bloquear. `vault` y `upgrades` solo cambian después de guardar, así que no queda nada a medias.

## CR-2 (OBS-1). La marca, solo con la bóveda guardada

- **Crear:** se pone después del `try` de `createLocked`.
- **Importar sin adjuntos** (exportación JSON): después de `commit`.
- **Importar una copia `.sgbak`,** el camino con adjuntos: después de `save` y de `opened`.
- **Nada la necesita antes:** solo se lee en `coreCopyDoneNow`, al desbloquear con la maestra o con la huella, y siempre con el mutex, que crear e importar retienen hasta el final.
- **Un fallo entre guardar y marcar** (la muerte del proceso, un error o la falta de memoria) deja la bóveda guardada sin marca: en su siguiente apertura se pide una copia de más.

## R14-26. Importar sin memoria: la mitad del almacén

- En `replace`, los `catch` de mover los adjuntos, de guardar y el de fuera, y el de dentro de `moveIn`, recogen cualquier `Throwable`. Devuelven los adjuntos, borran la clave y deshacen los ajustes como con una excepción, y relanzan el `Error` tal cual.
- Las pantallas no cambian y no hay textos nuevos: el `Error` sigue saliendo del almacén (parte 3).

## DIR-1. No se supone lo que hay en el disco

**Reproducido.** Con la bóveda antigua en su sitio (`keepAside` no puede moverla), el guardado fallido y sin memoria para leer, el almacén daba por suya la bóveda nueva, que no se había escrito. Al abrirla con su maestra escribía encima de la antigua. Ahora `writtenVault` devuelve `null` en ese caso.

**Cómo queda la app con un archivo que no se ha podido leer:** en «Crea tu bóveda» (`NoVault`), sin clave ni bóveda en memoria.
- Los dos caminos que escriben desde ahí, crear e importar, llaman antes a `keepAside`, que mueve el archivo entero a `vault.bin.bad-<hora>`. El test lo comprueba byte a byte al crear.
- Desbloquear y guardar no hacen nada sin bóveda en memoria.
- Al reiniciar, `load` vuelve a leer el archivo: si se lee, sale bloqueada, con su maestra.
- **Queda un hueco, el que R14-26 manda a la parte 3:** `keepAside` no mira el resultado de `renameTo`. Si no puede apartar el archivo y el guardado sí funciona, la bóveda nueva se escribe encima de la antigua. Ya era así antes, no depende de la memoria, y vale para crear y para importar.
- Si lo que había era la bóveda nueva, ya escrita, también sale «Crea tu bóveda». No se pierde nada: está recién creada y vacía, y se aparta igual.

## Rojo primero

**CR-1 y CR-2,** ocho tests nuevos. Antes del arreglo fallaban siete:

| Camino | Test |
|---|---|
| Copia automática | `sinMemoriaTrasLaCopiaAutomaticaSigueAbierta` |
| Diálogo | `sinMemoriaTrasElDialogoSigueAbierta` |
| Paso a v4 | `sinMemoriaEnElPasoAV4DejaLaEleccion` |
| Crear | `crearQueFallaNoPoneLaMarca` y `crearSinPoderPonerLaMarcaDejaLaBovedaAbierta` |
| Importar sin adjuntos | `importarSinAdjuntosQueFallaNoPoneLaMarca` |
| Importar con adjuntos | `importarConAdjuntosQueFallaNoPoneLaMarca` |

El octavo, `importarGuardadoPoneLaMarca`, es un control.

En los tres de CR-2 que fallan al guardar, la bóveda de la 2.1.x sigue en su sitio, y al abrirla después se pide su copia sin haber escrito nada.

**R14-26 y DIR-1,** otros siete tests, todos en rojo antes:

| Camino | Test |
|---|---|
| Mover los adjuntos | `importarSinMemoriaAlMoverLosAdjuntosDeshaceTodo` |
| A mitad de `moveIn` | `sinMemoriaAMitadDeMoverLosAdjuntosVuelvenLosDeAntes` |
| Guardar con adjuntos | `importarSinMemoriaAlGuardarConAdjuntosDeshaceTodo` |
| Guardar sin adjuntos | `importarSinMemoriaAlGuardarSinAdjuntosDeshaceLosAjustes` |
| Apartar el archivo | `importarSinMemoriaAlApartarElArchivoDeshaceLosAjustes` |
| Los ajustes (`beforeReplace`) | `importarSinMemoriaEnLosAjustesBorraLaClave` |
| DIR-1 | `sinMemoriaParaLeerElDiscoNoSeSuponeQueEsLaNueva` |

Ningún test anterior cambia un valor esperado, tampoco los de RBB-7: `sinMemoriaConElArchivoYaGuardadoQuedaBloqueada` sigue igual, porque ahí el archivo sí se lee.

## Desvíos

1. **Con adjuntos, la marca va después de `opened`** y no justo antes de `onClockReset`, como proponía la revisión. Así va igual que en el otro camino, y escribir los ajustes no deja una ventana con la bóveda nueva en el disco y la antigua en memoria.
2. **La falta de memoria al poner la marca también se captura,** en los dos sitios. Al ir ahora después de guardar, si no se capturara, crear diría que ha fallado con la bóveda ya hecha.

3. **Dos sitios más de `replace` borran ya la clave,** que R14-26 no nombra: un `Error` en `beforeReplace` y un fallo al apartar el archivo. Eran huecos del mismo tipo, y lo que sale no cambia.
4. **Al fallar el guardado con adjuntos, la clave se borra antes de devolverlos** y no después, por si devolverlos falla también.

## Abierto

- Para la parte 3, con nombre: lo que ven las pantallas al guardar un cambio o una importación sin memoria, y el resultado de `renameTo` en `keepAside`.
- La falta de memoria real en un móvil, sin probar: los tests la lanzan a mano.

## Comprobaciones

Sobre `94692b12`:

| Comprobación | Resultado |
|---|---|
| Orden completa de la app de `CLAUDE.md` | Bien a la segunda: 3 094 tests, 0 fallos, con `assembleDebug`, `lintDebug` y las cuatro comprobaciones |
| `jvm-check` | Bien: 2 960 tests, 0 fallos |
| `check-cabeceras.sh` | Bien, 570 archivos |

**La primera pasada de la app falló en un test de tiempo,** `RedTeam20Recheck2Test.resistsALongTagOrTitleCostsTheListLinearly`, línea 455: el tiempo de construir el índice de la lista pasó del límite de 4 veces. No toca nada de este cambio. Pasó en `jvm-check` justo después, solo y al repetir la orden completa. No lo he modificado; puede volver a fallar en la CI con la máquina cargada. El orden real fue: app, `jvm-check` y otra vez la app, nunca a la vez.

`nucleo/` y `.github/` no cambian, y no se han repetido sus comprobaciones.

## Revisión experto-seguridad-cripto

La garantía de I-6 («una copia más, nunca una menos») se cumple ahora también cuando falla crear o importar en un hueco vacío. Una importación que falla, por lo que sea, después de comprobar la copia ya no deja su clave en memoria, y una bóveda que no se escribió ya no puede pisar otra. No cambia ninguna primitiva ni formato.

## Revisión Ingeniero Móvil Senior

El arreglo está en el almacén, no en cada pantalla, y cubre los tres llamantes (la maestra, la huella y el diálogo). El orden de los cerrojos y los hilos no cambian. La marca se escribe con el mutex del almacén retenido, como antes.

## Revisión Doctor Rust PhD

Sin cambios en `nucleo/` ni en el puente.

## Textos para el Abogado Digital (revisión final)

Ninguno.
