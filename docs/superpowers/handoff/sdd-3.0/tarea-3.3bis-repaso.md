# Tarea 3.3 bis: repaso de los arreglos

**Veredicto: se une.** Los nueve puntos de R91 están hechos como dice el director y cierran M-1, M-2, M-3, B-1, B-2, B-3, los huecos de test y los detalles. No he encontrado ningún defecto nuevo de seguridad. Quedan un detalle de los tests y un vector teórico que pide una línea en los límites; ninguno bloquea.

Solo he leído: el diff `503b5651..51f3c3ca`, el código que toca y los tests. No he ejecutado nada; los rojos y las mutaciones son los que declara el autor. Rutas de código desde `/home/user/clavero-parte-3/app/src/main/java/app/seguridad/`; tests desde `/home/user/clavero-parte-3/app/src/test/java/app/seguridad/`.

## Los siete puntos

**1. Cada arreglo hace lo que dice R91: sí.**

| Punto | Dónde | Comprobado |
|---|---|---|
| R91-1 (M-1) | `vault/AutoBackup.kt:1196-1201` | Sin otro archivo de antes, un error de `delete` da `false`. Con otros, decide la lista de después. |
| R91-2 (B-1) | `:1193`, `:1195` | Lista de antes con la propia copia de testigo; `generation`, justo antes de borrar. |
| R91-3 (M-2) | `:1014`, `:1393`, `:1436-1438` | Sin destino, `IOException` y ningún borrado. Ya no hay valor por defecto de `keep`. |
| R91-4 (M-3) | `:1414-1415`, `:1421` | Excluye las copias apuntadas, las de antes de importar y la nueva. |
| R91-5, R91-6 | `android/SafBackupTarget.kt:114`, `:129-132` | `delete` y `nombres` se saltan la fila incompleta; `list` lanza. |
| R91-7 | `vault/AutoBackup.kt:1453` | Un temporal que sigue ahí tras pedir su borrado cuenta para avisar. |
| R91-9 y detalles | `:203`, `:213`, `ui/screens/ImportScreen.kt:681`, `.maestro/semiautomaticas/p04-lo-que-no-se-lee.yaml:129` | El texto del flujo coincide con `imports/ImportTexts.kt:438-440`. |

**2. Orden en el bucle de `rotate`: correcto.**
- El orden es destino (`:1436`), `generation` (`:1437`), salida si ya no es destino (`:1438`), borrado (`:1440`) y, fuera del bucle, lista de después (`:1446`).
- Mirar `generation` después del destino es lo acertado: si el destino falta por una importación, sale por «bóveda reemplazada» y no se apunta nada. Entre esa comprobación y el borrado no hay suspensión.
- Tras el último borrado, `rotate` no lee ajustes. Si la relectura falla a mitad, `targetOr` la recoge y decide la lista. Las lecturas posteriores de `attempt` (`:1046`, `:1078`, `:1085`) también van con `targetOr`.
- Tras un corte a mitad, A6 solo puede darse por hecha si la lista de después no trae ningún destino pedido ni temporales (`:1462-1463`), así que la frase sigue siendo cierta.

**3. `removed()`: correcto, y sus dos llamadores cumplen R91-2.**
- `copyBeforeNow` mira `generation` antes de `keepOld`, `onImportCopy` y `tellOldPassword` (`:859-862`), y devuelve `IMPORT_COPY_VAULT_CHANGED`.
- `oldPassword` devuelve `stale`, con `copies = null` (`:1157`). Por eso tampoco se avisa al diálogo (`:1010`).
- Si se importa en la segunda espera, tras borrar, y no llega una lista de fiar, pasa por esas mismas comprobaciones.
- Si se importa justo después de ellas, `withImportCopy` y `withResult` lo paran por generación (`settings/Settings.kt:370`, `:406-407`).
- Sin testigo no se pide ningún borrado: la copia queda apuntada y dicha.

**4. Ninguna lectura nula acaba en una lista vacía guardada: sí.**
- `leido` nulo lanza (`vault/AutoBackup.kt:1014`). `trasEscribirla` solo suma la copia nueva (`addsCopies`) y deja `importCopies` a null, que conserva la lista guardada (`settings/Settings.kt:430`).
- `current` nulo lanza (`:1393`). El `catch` guarda todas las apuntadas con `importsLeft = null` (`:1034`).
- Los `orEmpty()` que quedan en `:736`, `:785` y `:1085` no los toca este diff y no escriben listas de copias.

**5. Ids que excluye R91-4: bien.**
- Las de antes de importar se leen después de la espera (`:1393`, `:1414`). Las automáticas son de la lectura de después de la copia (`:1014-1016`), anterior a la espera. Vale igual: con el cerrojo de las copias tomado nadie más añade, y una importación cambia `generation`.
- No deja temporales de verdad para siempre. Un id solo se apunta cuando `copyTo` ya ha devuelto la copia entera. Si una apuntada enseñara siempre `.tmp`, es una copia completa: la borran `keep` y A6, o solo A6 si es de antes de importar.
- Con A6 tampoco se pierde el freno: una copia pedida con nombre `.tmp` cuenta en `targetsLeft` (`:1462`).

**6. Tests nuevos: caen por su motivo, y para los dos que nacieron en verde basta.**
- Comprueban algo que el código ya hacía, así que no podía haber rojo previo. Lo que prueba que sirven es romper esa línea, y está hecho.
- Los dos demuestran que se llega al fallo: `importada in target.pedidos` y `pedidos.size == 1`. Las aserciones miran el resultado, lo guardado y el aviso.
- El caso de excluir solo la copia nueva, que pedía R91, lo cubre `unaCopiaApuntadaConNombreTemporalNoSeBorra` con `previous` e `import`.
- El valor por defecto de `keep` en `rotate` solo lo caza `siLosAjustesNoSeLeenAMitadDeBorrarDecideLaLista`, no el de quitar la carpeta. Conviene no quitarlo.
- Lo que no harían caer:
  - intercambiar `:1436` y `:1437`, que hoy no cambia nada apreciable porque no hay suspensión entre ellas;
  - R91-5 y R91-6 en ejecución: solo se mira la fuente, y lo cubre `listaAMedias`.

**7. `failListFrom`, de 1 a 0: es solo un índice.**
- Antes el nombre salía de `list` y gastaba la llamada 0; ahora sale de `nombres`, que no cuenta. En los dos casos falla desde la primera lista de la rotación, las tres veces. Las aserciones son las mismas (`vault/AutoBackupTargetsTest.kt:985-997`).
- Es el único uso de `failListFrom`, así que ningún otro test pierde el fallo al buscar nombre.

## Hallazgos

**Defectos comprobados:** ninguno de severidad Baja o superior.

**Detalle menor**
- `vault/AutoBackupTargetsTest.kt:139`, `:157-159` y `:980`: con `failListFrom = 0`, el contador `lists` y `resetLists()` ya no influyen en nada. Se pueden quitar y dejar un simple «falla al listar». No cambia lo que se prueba.

**Vector teórico (Baja): una copia completa que no está en las listas de este destino aún puede borrarse como temporal** (`vault/AutoBackup.kt:1420-1427`).
- **Condición común:** el proveedor conserva el id al renombrar y sigue enseñando el nombre `.tmp` en una lista sin avisos que ya trae la copia nueva. R91-4 solo protege los ids de este destino.
- **Caso 1, la que R91-2 deja sin apuntar.** Se importa en la espera, no hay otra bóveda en la carpeta y la primera copia de la bóveda nueva la ve como `.tmp`: `!shared` la borra. Lo mismo vale para la última copia de cualquier bóveda reemplazada, que según `:1267-1271` no se toca.
- **Caso 2, la de otra bóveda en la misma carpeta.** Con la carpeta como destino de las dos, solo pasados 24 h (`:147`). Si la otra bóveda la quitó de sus destinos, al momento, porque `folderInUseByAnother` no mira `pastTargets` (`settings/Settings.kt:259-260`).
- Ya existía antes de este diff y no hay evidencia de un proveedor así.
- **Mitigación mínima:** nombrarlo como límite junto a L-3.3b-1 a L-3.3b-4, y que `listaAMedias` lo observe en «Nombre viejo». Si el director quiere cerrar el caso 1, basta recordar en memoria los ids que ya devolvió `copyTo` y excluirlos en `temps()`. Lo decide él.

## Lo que falta por ejecutar

- La condición 3 de R91, desde `/home/user/clavero-parte-3`, con 0 fallos:
  - `./gradlew :app:testDebugUnitTest :app:lintDebug --no-daemon --max-workers=1`
  - `./gradlew -p jvm-check test --no-daemon --max-workers=1`

  La batería entera, `lint` y `jvm-check` no se han pasado, según el autor. `AutopruebaTest` depende de `52da2b6b`: sin ese *commit* en la rama, ese fallo seguirá saliendo.
- `listaAMedias` y la rotación del caso D en Android, antes de la puerta 1. Es lo único que comprueba `SafBackupTarget` de verdad.

## Revisión experto-seguridad-cripto

- Ningún camino nuevo dice «se borraron» ni olvida una copia sin una lista de fiar posterior. La única excepción es la que fija R91-1 (`vault/AutoBackup.kt:1200-1203`).
- Se borra solo lo comprobado: destino y bóveda se miran antes de cada borrado (`:1436-1438`) y la bóveda también en `removed()` (`:1195`).
- Sin cambios en primitivas, claves, formatos, permisos, dependencias ni registros.

## Revisión Ingeniero Móvil Senior

- La espera nueva de `removed()` usa `delay`, es cancelable y no toma el cerrojo de la bóveda (`:1217-1228`). La cancelación propia se propaga (`:1205`).
- La relectura del destino es un valor en memoria (`AppContainer.kt:491`): repetirla antes de cada borrado no cuesta nada.

## Revisión Doctor Rust PhD

No aplica: el diff no toca `nucleo/` ni el puente.

## Textos para el Abogado Digital (revisión final)

«Copiado o movido» está en las dos constantes y en el anexo de la 1.3.0, igual en todos. Lo demás es lo que ya lista R91.
