# Tarea 3.3 bis: revisión

**Veredicto: se une con arreglos.** La regla central está bien puesta. En `rotate`, lo que se olvida, `replaced` y «se borraron» salen siempre de la última lista de fiar.

Antes de unir hacen falta tres arreglos, todos pequeños:
- **M-1:** `removed()` da por borrada una copia con una lista vacía sin testigo, aunque `delete` haya fallado. Es una regresión.
- **M-2:** la espera nueva puede borrar en una carpeta que el usuario acaba de quitar.
- **M-3:** la rotación puede borrar la copia recién escrita si la lista aún la enseña con su nombre `.tmp`. Venía de antes.

Solo he leído; no he ejecutado nada. Rutas de código desde `/home/user/clavero-parte-3/app/src/main/java/app/seguridad/`; tests desde `/home/user/clavero-parte-3/app/src/test/java/app/seguridad/`. No hay hallazgos críticos ni altos.

---

## 1. Defectos comprobados en el código

### M-1 (Media, regresión). `removed()` da por borrada una copia sin ninguna prueba
**Dónde:** `vault/AutoBackup.kt:1177-1187`.

**Condición exacta:**
1. La copia recién escrita es el único archivo `seguridad-…` de la carpeta (la primera copia), así que `before` queda vacío.
2. La maestra cambió mientras se escribía.
3. `folder.delete` falla. El `catch` de `:1183` se traga el error.
4. La lista de después viene vacía y sin avisos. Como `before.isEmpty()` hace de testigo (`:1186`), se acepta, y `removed()` da `true`.

**Por qué importa:**
- Es el caso de R85: una carpeta que deja de poder leerse da una lista vacía sin avisos. Además, `SafBackupTarget.delete` lanza justo entonces, porque no ve el id (`android/SafBackupTarget.kt:113`). Ese error es la única señal, y se descarta.
- Antes de este cambio, un `delete` fallido daba `false`.

**Efecto:** la copia, que se abre con la contraseña anterior, no se apunta, no va a `oldLeft` y no se dice en el diálogo (`:1139-1145`; igual en la de antes de importar, `:853-866`). Solo aparecería como «sin apuntar» si después se pide A6.

**Mitigación mínima:** con `before` vacío, exigir también que `delete` no haya lanzado. Con otros archivos, sigue mandando la lista.

**Test:** primera copia, `failDelete` y lista vacía después; tiene que quedar apuntada y dicha. Hoy no hay ninguno: `laDeLaMaestraDeAntesSoloEstaBorradaSiSeVe` parte siempre de `threeCopies`.

**Nota para el director:** el texto de R85 («si no había ninguno, basta con que no traiga avisos») permite este hueco. El arreglo lo precisa.

### M-2 (Media, ventana nueva). Se borra en una carpeta que ya no es destino
**Dónde:** `vault/AutoBackup.kt:1371-1419`.

**Condición exacta:**
1. La primera lista no es de fiar, así que `rotate` espera 2 o 4 s en `:1371`. Ya lleva `owned` y `targets` leídos antes.
2. En esa espera el usuario quita la carpeta o la cambia por otra (`ui/screens/SettingsScreen.kt:465`, `:350`). Eso no toma el cerrojo de las copias ni sube `generation`.
3. El permiso sigue vivo. Pasa, por ejemplo, si otra bóveda usa la misma carpeta: `releaseIfUnused` no lo devuelve (`AppContainer.kt:1045-1048`).

**Efecto:**
- **Con A6 pendiente:** la app dice «Las copias anteriores que ibas a borrar no se borraron: siguen en su carpeta» (`tools/ToolTexts.kt:513`), y segundos después `rotate` las borra.
- **Sin A6:** `target(uri)` es nulo y `keepN` pasa a 5 (`:1373`). Con «Conservar las 10 últimas» y 10 apuntadas, borra 6 (11 con la nueva, quedan 5), tras decir «Las copias ya hechas siguen en ella».
- Contradice el KDoc de `settings/Settings.kt:333-335`. Antes no había ninguna espera entre leer los ajustes y borrar.

**Mitigación mínima:** tras la lista de antes, y junto a la comprobación de `generation` del bucle (`:1413`), volver a leer el destino. Si ya no está, no borrar nada. El valor por defecto de `keepN` no debe usarse para borrar.

**Test:** `alListar` falla una vez, se quita el destino en la espera, y `pedidos` queda vacío; con A6 y sin ella. `aFolderLeftIsNeverTouched` solo quita la carpeta entre copias, no durante una.

### M-3 (Media; la condición depende del proveedor, el camino en el código es seguro). La rotación puede borrar la copia recién escrita
**Dónde:** `vault/AutoBackup.kt:1393-1411`.

**Condición exacta:**
1. El proveedor conserva el id al renombrar.
2. Su lista, sin avisos, enseña aún el nombre de antes, `….sgbak.tmp`.

**Qué ocurre:**
- El testigo se cumple, porque se mira por id (`:1370`).
- `temps()` ve `temp.name == newest.name + TEMP_SUFFIX` (`:1400`) y mete **el id de la copia nueva** en `toDelete`. No hay ningún filtro por `newest.id`.
- Con A6 se borran las anteriores y también la nueva: la carpeta se queda sin ninguna copia.
- La lista de después no trae el testigo, así que no dice «se borraron», pero las copias ya no están.

**Origen:** la línea ya existía. Esta tarea reescribe la función y su premisa son los proveedores con caché atrasada, así que toca arreglarlo aquí. Rompe la promesa del KDoc de la clase, «never the copy just written» (`:358`).

**Mitigación mínima:** saltar `temp.id == newest.id` en `temps()`.

**Test:** un destino con ids estables cuya lista da el nombre `.tmp` a la copia nueva; ese id nunca está en `pedidos`. `MemoryTarget` cambia el id al renombrar (`vault/AutoBackupTest.kt:120`) y por eso no lo ve.

### B-1 (Baja). `removed()` ni siquiera intenta borrar si la primera lista viene a medias
- **Dónde:** `:1179`. La lista de antes se pide una vez; con `EXTRA_LOADING` lanza y se devuelve `false` sin llamar a `delete`. Antes sí se intentaba.
- **Efecto:** queda apuntada y dicha al diálogo, así que no hay afirmación falsa. Pero en una carpeta de la nube la copia de la contraseña anterior se queda donde antes se borraba, y va la última en la rotación.
- **Mitigación:** `trustedList(folder) { l -> l.any { it.id == written.id } }`. Es el testigo que ya nombra la tabla de R85.

### B-2 (Baja, decisión del director). `delete(id)` exige la lista entera para borrar
- **Dónde:** `android/SafBackupTarget.kt:113`. Para saber que un id **está**, basta con verlo, aunque la lista sea parcial. La lista entera solo hace falta para decir que **no está**.
- **Efecto:** si un proveedor pone `EXTRA_LOADING` tras cada cambio, el primer borrado va bien y los demás fallan sin reintento. A6 borraría una copia por pasada.
- **Mitigación:** `children(whole = false)` en `delete`. Cambia lo que pide R84, el test de fuente (`PlatformSourcesTest.kt:583`) y lo que espera `listaAMedias` en `delete`. No bloquea.

### B-3 (Baja). Filas sin id o sin nombre
`android/SafBackupTarget.kt:126-127` las salta también con `whole = true`. Es una lista «de fiar» que puede esconder una copia. Ver la opinión d.

### B-4 (Baja, límite que hay que nombrar). Más tiempo con la copia sin apuntar
Entre `copyTo` y `onResult` (`:996`, `:1080`) ahora puede haber hasta 8 s de espera. Si Android mata el proceso ahí, la copia queda sin apuntar: es L-3.3, con más margen. Los borrados ya hechos se arreglan solos en la copia siguiente. Basta con añadirlo a L-3.3.

---

## 2. Vectores teóricos (dependen del proveedor)

- **T-1. Lista parcial sin avisos y con testigo.** Una caché vieja a la que solo se le ha añadido la copia nueva pasa por entera, y las antiguas se olvidan. Con SAF no hay forma de verlo. Debe constar como límite.
- **T-2. Copia renombrada en un proveedor con id estable.** Sigue en la carpeta con el mismo id, pero `list(COPIES_PREFIX)` filtra por nombre (`SafBackupTarget.kt:107`) y cuenta como ida. El texto nuevo lo cubre («cambiado de nombre»). No propongo borrarla: el usuario pudo renombrarla para conservarla.
- **T-3. El proveedor cambia los ids** al terminar de subir. Se olvidan por id, pero A6 las cuenta por nombre como no apuntadas (`:1433-1436`) y lo dice. Aceptable.
- **T-4. Nombres a medias y mismo segundo.** Si `nombres` no enseña una copia del mismo segundo, que no se pise depende de cómo cree y renombre el proveedor. El proveedor local añade « (1)», según recuerdo de AOSP; hay que verlo en ART.
- **T-5. Proveedor que no contesta.** `query` y `deleteDocument` no tienen tope ni `CancellationSignal`, y el cerrojo de las copias sigue tomado. Ya era así; ahora hay más llamadas por copia (hasta 3 + una lista por borrado + 3).

---

## 3. Lo que se pedía comprobar

**1. La promesa.** Caminos revisados:

| Camino | ¿Con lista de fiar? |
|---|---|
| `rotate`: apuntadas, de antes de importar, destinos y temporales (`:1421-1451`) | Sí; salvo M-3, que borra y no afirma |
| `catch` de `rotate` y `trasEscribirla` (`:1014-1025`, `:965-976`) | No olvidan nada ni dan A6 por hecha |
| `removed()`, desde `oldPassword` y `copyBeforeNow` | Sí, salvo M-1 |
| `a6Summary`, `a6Text`, `replaceStatus`, `a6DialogView` | Solo hablan con un `replaceDone` guardado, que solo sale de `replaced` |
| Importar o crear una bóveda, quitar una carpeta, más de 6 carpetas pasadas | Olvidan la lista por diseño y no dicen «borradas» |
| Archivo exportado de otra app (`ImportScreen.kt:473`, `:682`) | No se puede comprobar; el texto nuevo ya no lo afirma |

**2. R89 sigue en pie.**
- `addsCopies` está intacto en `trasEscribirla` y `oldPasswordLeft`.
- `written = null` es lo primero tras `removed` (`:1141`).
- La petición se mira con lo leído después de la copia (`:1004`, `:1036`).
- `antes` y `ultimo` solo deciden avisos. La lista que escribe el `catch` (`:1024`) sale de `leido`, posterior a la copia, y se vuelve a mirar `generation`.

**3. Esperas y carreras.**

| En medio de la espera | Resultado |
|---|---|
| Importar | Bien: `generation` antes de cada borrado, tras la última lista, en el `catch` y al apuntar |
| Bloquear | Bien: no retiene la bóveda |
| Cambiar la maestra | Bien: `:1088` lo vuelve a mirar una vez apuntada |
| Quitar o cambiar la carpeta | **Mal: M-2** |
| Borrar la bóveda | Bien: la espera se corta y no se confunde con un fallo de la carpeta (`:1016`, `:1189`) |

Coste: hasta 8 s por carpeta, 24 s con tres. Una importación o un A6 que empiece entonces espera. Corre en `Dispatchers.IO`.

**4. La copia se escribe siempre.** Sí, con cualquiera de los tres avisos (`:1293`). Si la consulta falla del todo, no hay copia, como antes. «Nunca pisa otra»: ver T-4.

**5. `SafBackupTarget`.** Los tres avisos están bien leídos: `extras` nulo cuenta como entera, y `EXTRA_ERROR` y `EXTRA_INFO` cuentan aunque vengan vacíos. Si `extras` no se puede leer, la excepción sale y no se borra nada; `nombres` no los toca.

`listaAMedias` tiene que probar, además de los cinco casos en `list` y `delete`:
- `EXTRA_LOADING` a `false` y `extras` nulo: lista entera.
- `nombres` con cada aviso: da los nombres y la copia se escribe.
- `deleteDocument` que no borra y no lo dice, que borra y lanza, y que devuelve `false`.
- El aviso que aparece tras el primer borrado (B-2).
- Una fila sin id y otra sin nombre.
- Crear un nombre que ya existe y renombrar encima de otro, con el proveedor local: ninguno se pisa.
- **El más importante:** crear, renombrar y listar con el proveedor local real, y que el id coincida. Si no coincide, no se rota nunca. Con `AutoBackup` entero y conservar 3: cuatro copias, quedan tres.
- El nombre viejo tras renombrar (M-3).
- Al menos una pasada con el proveedor en otro proceso: con `ContentResolver.wrap` los avisos no cruzan Binder.

**6. Segundo *commit*.** Correcto.
- `missed` cubre el caso y no entra en bucle: la copia siguiente deja una hora posterior.
- Los once `[0-9]` están: siete, dos, uno y uno. No queda ningún `\d` en `app/src/main`.
- Los `%d` que forman nombres o datos guardados llevan `Locale.ROOT`.
- Los `"%02x".format(…)` sin región (`Attachments.kt:77`, `VaultRegistry.kt:112`, `VaultStore.kt:577, 1773, 2252`, `ShareTemp.kt:142`) no dependen del idioma, porque `%x` no se localiza.
- `STAMP` y `COPY_STAMP` usan `ofPattern`, con cifras 0 a 9 por defecto. La pasada `ar-EG` de la 3.6 bis debe confirmar estos dos puntos en ART.
- `lowercase()` y `uppercase()` de Kotlin no dependen del idioma.

**7. Tests.** Los fallos inyectados se alcanzan y casi todos lo afirman. Cambios que **no** harían caer ninguno, según he leído:
- M-1, M-2, M-3 y B-1.
- `importsLeft` calculado con lo que se pidió borrar y no con la última lista (`:1426`). No he encontrado ningún test con una copia de antes de importar que `rotate` no pueda borrar. Es serio: se perdería su id y el A6 siguiente se daría por hecho. Falta un caso en `loQueSeDiceBorradoSeComprueba`.
- Un temporal que el proveedor dice borrar y no borra.
- Nombres a medias: en `MemoryTarget`, `nombres` siempre lo enseña todo (`AutoBackupTest.kt:140`).

---

## 4. Detalles menores (se arreglan todos)

1. `.maestro/semiautomaticas/p04-lo-que-no-se-lee.yaml:129` espera el texto viejo y fallará. También `.maestro/README.md:73` («se borra y lo dice»).
2. `ImportScreen.kt:682` pinta `IMPORT_REMOVED` con `PositiveColor`. Un «compruébalo allí» en verde de éxito dice más de lo que se sabe; mejor un color neutro.
3. El KDoc de `list` (`AutoBackup.kt:64-67`) dice que solo se confía en una lista con testigo. `removed()` tiene la excepción de `before` vacío: hay que decirla.
4. En `rotate`, un temporal que no se deja borrar avisa «no se pudieron borrar las antiguas» aunque no haya copias de más (`:1428`). Ya era así, pero T-4 de R89 dice «en los tres sitios». Que el director confirme si un temporal cuenta; yo lo dejaría avisar.

---

## 5. Las cinco opiniones

**a) Los tres tests: de acuerdo, no se pierde nada.**
- **`AutoBackupTest.kt:1002`:** el fallo se inyecta en el mismo punto y todas las aserciones siguen. El caso de 3 copias conservando 5 pasa a `laPrimeraCopiaConUnFalloDespuesNoAvisa`.
- **`InternoTest.kt:915-924`:** la aserción es más fuerte (seis archivos, todos apuntados y en orden). La primera copia, con su hora y apuntada, la cubre ese mismo test nuevo con `previas = 0`.
- **`AutoBackupTest.kt:824`:** 1 000 ms es el borde exacto de la regla nueva; un margen mayor en `missed` lo haría caer. Que se repita una copia del mismo segundo es lo que R84 aceptó.

**b) `docs/privacidad.html:46`: esta tarea no hace falso nada. No tocarla aquí.**
- Le faltan las copias renombradas, movidas o en la papelera del móvil.
- Lo que sí es falso ya para la 3.0 viene de la 3.7: las copias de antes de la 2.0 y el texto del botón. El plan ya manda las líneas 45-46 al Abogado (línea 962).
- Propuesta para esa revisión: «…ni las que hayas cambiado de nombre, copiado o movido a otro sitio (otra carpeta o la nube) o mandado a la papelera».

**c) Copia movida fuera de la carpeta: se acepta olvidarla.** La app solo ve su carpeta, y perseguirla pediría más permisos. Pero el texto dice «copiado a otro sitio», no «movido». Propongo «copiado o movido a otro sitio» en `AUTO_BACKUP_REPLACED` y `_SEVERAL`; lo deciden el director y el Abogado, porque R85 fijó la frase.

**d) Filas sin id o sin nombre: sí, tratar esa lista como no entera.** SAF pide las dos columnas, así que su falta ya es una respuesta defectuosa. Lanzar `IOException` solo con `whole = true`; `nombres` las sigue saltando. El coste es el que R84 ya eligió: copias de más y un aviso. Lo haría en esta ronda, con el visto bueno del director.

**e) El aviso inexacto: se acepta para unir.** Se equivoca hacia el lado seguro y se corrige en la copia siguiente. Con A6 pedido con la bóveda abierta, volver a intentarlo también lo aclara. Para el Abogado: «La copia automática se hizo, pero no se ha podido comprobar que se borraran las antiguas».

---

## 6. Condiciones para unir

1. M-1, M-2 y M-3, cada uno con su test visto en rojo.
2. B-1, el caso de la copia de antes de importar en `loQueSeDiceBorradoSeComprueba` y los detalles 1 a 3.
3. Decisión del director sobre B-2, B-3 y el detalle 4, y la precisión de R85 que pide M-1.
4. Desde `/home/user/clavero-parte-3`, con 0 fallos:
   - `./gradlew :app:testDebugUnitTest :app:lintDebug --no-daemon --max-workers=1`
   - `./gradlew -p jvm-check test --no-daemon --max-workers=1`

   El autor no ha pasado la batería entera, ni `lint`, ni `jvm-check`.
5. Repaso solo de ese diff. Al releer el destino en el bucle de `rotate`, cuidado con `siYaSeBorraronLasViejasNoDiceQueNoSePudo`: ninguna lectura de ajustes nueva después del último borrado.

**Sin evidencia:** cómo se comporta cualquier proveedor real, incluido si el id tras renombrar coincide con el de la lista. Lo dirá `listaAMedias`.

---

## Revisión experto-seguridad-cripto
- No cambian primitivas, claves, formatos, permisos, dependencias ni registros. Los textos son fijos, sin rutas ni ids.
- «Ausente no es borrada» se cumple en `rotate` (`AutoBackup.kt:1421-1451`) y falla en `removed()` sin testigo (M-1).
- Comprobar y usar: `generation` está bien cubierta; el destino, no (M-2).

## Revisión Ingeniero Móvil Senior
- La espera es `delay`, cancelable y fuera del hilo principal. Las llamadas a SAF siguen sin tope de tiempo (T-5).
- Escribir ya no depende de que la lista esté entera (`:1293`).
- La identidad por id está bien para el testigo, pero los temporales se eligen por nombre sin excluir ese id (M-3).

## Revisión Doctor Rust PhD
No aplica: el diff no toca `nucleo/` ni el puente JNI.

## Textos para el Abogado Digital (revisión final)
- `AUTO_BACKUP_REPLACED` y `_SEVERAL`: «copiado o movido» (c).
- `IMPORT_REMOVED`: el texto coincide con R84; el color, detalle 2.
- `docs/privacidad.html:45-46` (b), el aviso inexacto (e) y L-3.3 con su ventana mayor (B-4).
- `a6PartialText` y `a6StaleText` (`vault/A6Text.kt:160-206`) no llevan la advertencia de las renombradas, movidas o en la papelera.
