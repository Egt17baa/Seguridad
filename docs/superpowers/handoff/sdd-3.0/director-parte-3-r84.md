# Ruling R84 (27-12-2026): lo que sale del barrido de la plataforma

**En corto**
- **A-1 es real, y más ancho de lo que dice el informe: Important.** Se arregla ahora, en una tarea corta nueva, la **3.3 bis**. Es puerta 1.
- **La copia se sigue escribiendo aunque la lista llegue a medias.** Lo que exige la lista entera es borrar, olvidar y decir «borrado».
- **B-1, I-1, I-2 e I-4** van en la misma tarea. **B-2**, al cierre, con una prueba que no necesita ningún HEIC.
- **No lo hace el carril V, sino el K.** `AutoBackup.kt` ya lo tocan la 3.2 (`1e12bdd4`) y la 3.3.
- **I-5** se mide en `4k37`, en la puerta 1. No antes.
- **R81:** no cambia ningún aviso ni `laRotaDeAndroid13`.

Todo lo que digo aquí de otros proveedores y de Android está **leído, sin ejecutar**.

## 1. A-1: «borrado» solo si se ha visto

**Lo que he comprobado**
- **El fallo está en nuestro código.** En `rotate` (`AutoBackup.kt:1232-1298`), un destino que falta en la lista sale de `old`, no cuenta en `targetsLeft` y da la petición por hecha.
- **Hay un proveedor real que lo provoca.** Nextcloud para Android (código abierto, rama `stable-3.33.0`) admite elegir una carpeta. Responde con su caché local y pone `EXTRA_LOADING` si tiene más de un minuto (`DocumentsStorageProvider.java:97, 181-191, 907`). Si esa caché está vacía o vieja, ocurre A-1.
- **Hay un segundo camino, que el informe no tiene.** Si ese proveedor no puede borrar, enseña un aviso y vuelve sin error (`:661-670`). `DocumentsContract.deleteDocument` devuelve `true` siempre que no haya excepción (Android 16, `:1463-1477`). La app diría «se borraron» sin que nadie lo haya hecho.
- **La memoria del móvil no manda esos avisos.** `ExternalStorageProvider` y `FileSystemProvider` no los usan al listar una carpeta, en Android 13 ni en 16.

**El arreglo propuesto vale, con dos cambios**
1. **Escribir no puede depender de él.** `copyTo` llama a la misma `list`. Tal como está, con `EXTRA_LOADING` no habría copia.
2. **Después de borrar, se mira otra vez.** Es lo que ya hace `removed()` (`:1080`).

**Un proveedor que siempre mande el aviso** sigue teniendo copias, no rota y lo dice en Ajustes. Se acumulan, pero no se pierde nada ni se afirma nada falso.

**Avisar ya a quien usa la 2.x:** no lo veo urgente. Hace falta una carpeta en la nube con la caché vacía o sin permiso de borrar, y el texto de A6 ya dice que mire la nube. La línea está en el §7; decide el dueño.

## 2. Tarea nueva, para el plan

> ### Tarea 3.3 bis: una copia está borrada cuando ya no se ve (R84)
>
> **Cuándo:** carril K, justo después de la 3.3. Antes de la 3.13 bis. Es puerta del tramo 1.
> **Archivos:** `SafBackupTarget.kt`, `AutoBackup.kt`, `Backup.kt`, `BackupFolder.kt`, `ContactsView.kt`, `QrContent.kt`, `ImportTexts.kt`; tests `AutoBackupTest`, `AutoBackupF3Test` y el de fuente.
>
> **Primer *commit*: A6 y la rotación.** La regla: una copia está borrada solo si una lista **entera** de la carpeta ya no la trae.
> - `list(prefix)` lanza `IOException` si el cursor trae `EXTRA_LOADING` a `true`, `EXTRA_ERROR` o `EXTRA_INFO`. La documentación pone como ejemplo de `EXTRA_INFO` que no estén todos los documentos. `delete(id)` usa la misma lista.
> - `nombres(prefix)`, nueva, da lo que se vea, entero o no. Solo la usa `freeName`: **la copia se escribe siempre.**
> - Para rotar o cumplir A6, si la lista no es entera se pide hasta tres veces, con 2 s entre una y otra y sin el mutex de la bóveda. Si sigue a medias, no se borra ni se olvida nada, y la petición de A6 y sus destinos se quedan.
> - Tras borrar algo, se lista otra vez. Lo que siga ahí cuenta como no borrado. Si esa lista no es entera, no se da nada por borrado: la próxima copia lo mira.
> - Si no era A6 y no había ninguna copia de más, no se avisa.
> - Rojo, en la JVM: `conLaListaAMediasA6NoTermina`, `conLaListaAMediasLaCopiaSeEscribe`, `loQueSeDiceBorradoSeComprueba` (el proveedor no da error y no borra), `laListaQueAcabaDeCargarseRota` y `sinNadaQueBorrarNoAvisa`. Los índices de `listCount` y `failListAt` se ajustan; ninguna aserción se relaja.
> - Los textos del §7 de R84.
>
> **Segundo *commit*: horas y cifras.**
> - `missed`: `changed >= last - last % 1000`. Rojo: un cambio guardado 400 ms después de `lastAt`, con la hora del archivo sin milisegundos.
> - `[0-9]` en los once `\d` de `app/src/main`: siete en `AutoBackup.kt`, dos en `BackupFolder.kt`, uno en `ContactsView.kt` y uno en `QrContent.kt`. Los vigila `nadieUsaClasesUnicodeParaCifras`, sin excepciones. `\s` se queda.
> - `backupFileName` con `Locale.ROOT`. Rojo: con `ar-EG` por defecto en la JVM.
>
> **Se acepta si:** ningún camino dice «se borraron» sin una lista entera posterior al borrado.
> ***Commits:*** «3.0, parte 3: una copia está borrada cuando ya no se ve» y «3.0, parte 3: las horas y las cifras, iguales en todos los Android».

En la §5 del plan, el carril K pasa a ser: `3.1 → 3.7 → 3.2 → 3.3 → 3.3 bis`.

**B-2, para la línea de las imágenes de la 3.6 bis:**

> `heifToJpeg` comprime desde una imagen `ARGB_8888`: si la decodificada tiene otra configuración, la dibuja antes, como ya hace «Tachar». `jpegDeDiezBits` lo prueba con una `Bitmap` `RGBA_1010102` creada en el test, sin HEIC ni descodificador. Vista antes en rojo en Android 13; si ahí sale verde, B-2 no era cierto y se dice.

## 3. Las pruebas 1 a 7

| # | Dónde | Cómo queda |
|---|---|---|
| 1 `horaDelArchivo` | 3.6 bis, puerta 1 | Solo apunta lo que da cada Android. No es puerta: el arreglo vale en los dos casos |
| 2 `listaAMedias` | 3.6 bis, puerta 1 | Con el `SafBackupTarget` real y un proveedor de prueba, mejor con `ContentResolver.wrap` y sin tocar el manifiesto. Dos casos: lista a medias, y borrado que no borra y no lo dice |
| 3 `nombresPeligrosos` | 3.6 bis, puerta 1 | Ningún archivo fuera y la app sigue viva. **No se iguala el veredicto:** en Android 13 se ignora ese nombre y desde el 14 la copia sale dañada. Ninguna copia de Clavero lo lleva |
| 4 `nombresConRegion` | 3.6 bis, puerta 1 | Dentro de la pasada `ar-EG` que ya tiene |
| 5 Exportar encima de uno más grande | Caso D, como tarde en la puerta 4 | En las copias, la 3.13 bis ya lo detecta. Esta cubre el «wt» de lo demás |
| 6 Respuestas de la plataforma | 3.6 bis, puerta 1 | Todas. `IDN` y `\s`, contra una regla escrita y no contra la JVM |
| 7 Imágenes | Cierre de la parte | HEIC de 10 bits: si el emulador no lo descodifica, se dice «sin medir», no «bien» |

**Texto para la 3.6 bis, tras el punto de `ar-EG`:**

> - [ ] Las pruebas 1, 2, 3, 4 y 6 de `barrido-plataforma.md` §4, como las reparte R84. La 5, en el caso D; la 7, con las imágenes.

**Texto para la puerta del tramo 1:**

> - La 3.3 bis, unida y revisada, con `listaAMedias` en verde en los cinco Android. El barrido queda revisado por el director (R84), salvo lo que añada Android 17.

## 4. I-5: la memoria en Android 17

**Se mide en `4k37`, en la puerta 1.** No hace falta antes:
- El pico no es nuevo: la 2.x ya deriva con ese coste.
- La documentación dice que el límite sale de la memoria total del móvil, va contra casos extremos y espera poco efecto en la gran mayoría de las sesiones.
- El límite real de un móvil no consta.

**Fila nueva en la §8.2:**

> | Límite de memoria por app de Android 17: abrir con el coste más alto (128 MiB) e importar 24 MiB, en `4k37`. Se apuntan `VmHWM`, `RssAnon`, `VmSwap` y lo que diga `am memory-limiter status` | Ninguna salida de la app con `REASON_MEMORY_LIMITER` (`dumpsys activity exit-info`). Si la imagen no impone límites, se dice: entonces solo consta el pico | Puerta 1 |

- En las otras dos filas de memoria de esa tabla, «Android 13 y 16» pasa a «Android 13, 16 y 17».
- **Para la etiqueta,** en las pruebas en un móvil con Android 17: apuntar `adb shell am memory-limiter status`, sin nombrar el móvil. Si el pico pasa de la mitad del límite, vuelve al director.

## 5. R81: la causa en zlib

- **Los avisos se quedan.** Dicen «en las pruebas, hechas en emuladores», no «siempre», y piden comprobar cada copia. Eso vale también para un Android 13 que no falle.
- **`laRotaDeAndroid13` se queda.** Es un archivo ya roto y no depende del Android que lo lea.
- **La 3.0 no depende de la causa:** con `STORED` no hay compresor.
- **Un cambio en la 3.6 bis,** en el caso D de Android 13:

> El paso comprueba primero que la copia de la 2.1.2 sale dañada. Si un día sale bien (otra imagen, con zlib o ART más nuevos), falla y dice que ya no prueba el rescate. El rescate se prueba también con `laRotaDeAndroid13`.

## 6. Quién y coste

**Quién**
- **Carril K:** la 3.3 bis, con revisión completa. La 3.3 no se para.
- **Carril V:** las pruebas de la 3.6 bis. No arregla código.
- **Coordinadora:** pegar los textos en el plan y corregir en el barrido «Cómo se sabe» de A-1. Lo del efecto pasa a «leído en un proveedor real, sin ejecutar», y se añade el segundo camino.
- **Director:** lo que añada Android 17, y cualquier proveedor real que mande siempre `EXTRA_INFO`.

**Coste si me equivoco**
- **Si soy demasiado estricto:** en una carpeta en la nube quedan copias de más y un aviso en Ajustes.
- **Si lo fuera poco:** alguien cree borrada una copia que se abre con su contraseña anterior. Por eso elijo lo primero.
- **En B-1,** una copia de más.

## 7. Textos para el Abogado Digital (revisión final)

1. **`AUTO_BACKUP_REPLACED` y `AUTO_BACKUP_REPLACED_SEVERAL`, última frase.** En la memoria del móvil, cambiar el nombre de una copia le cambia el identificador, y la app deja de reconocerla. Propuesta:
   > Las que hayas cambiado de nombre o copiado a otro sitio (otra carpeta, la nube o su papelera) pueden seguir ahí.

   La política, línea 46, en el mismo sentido.
2. **`IMPORT_REMOVED`**, hoy «Archivo borrado. Mira si…». Tiene el mismo segundo camino, y aquí el archivo puede estar **sin cifrar**. No se puede comprobar: Android retira el permiso sobre ese documento tras pedir el borrado, se haya borrado o no. Propuesta:
   > La app donde está el archivo no ha dado error al borrarlo. Compruébalo allí, y mira si queda alguna copia en la nube, en la papelera o en otras apps.
3. **Opcional, notas de `v2.1.2`; decide el dueño:**
   > Si guardas las copias automáticas en una carpeta de la nube y pediste borrar las anteriores al cambiar la contraseña, mira en esa carpeta si siguen ahí.
4. `PHOTO_DAMAGED` no cambia: con B-2 arreglado, es cierto.

**Revisión experto-seguridad-cripto:** A-1 es una afirmación de seguridad sin comprobar (`AutoBackup.kt:1232-1298`, `SafBackupTarget.kt:109-129`, `ImportScreen.kt:473`). Ningún formato ni cifrado cambia.
**Revisión Ingeniero Móvil Senior:** SAF solo garantiza lo que se vuelve a leer. Escribir se separa de borrar, y la espera no retiene la bóveda.
**Revisión Doctor Rust PhD:** sin cambios en `nucleo/` ni en el puente.

### Para `progress.md`

- **Ruling R84 (27-12-2026):** lo que sale del barrido de la plataforma. **(1)** A-1, Important, leído en un proveedor real de carpetas en la nube y sin ejecutar. Hay un segundo camino: un proveedor puede no borrar sin dar error, y Android devuelve `true`. Regla: una copia está borrada solo si una lista entera ya no la trae; la copia se escribe siempre; con la lista a medias no se borra ni se olvida nada, y A6 sigue pendiente. **(2)** Tarea nueva 3.3 bis, del carril K tras la 3.3, porque `AutoBackup.kt` es suyo: A-1 en un *commit*, y B-1, I-1 (los once `\d`), I-2 e I-4 en otro. Puerta 1. **(3)** B-2, al cierre, con una imagen `RGBA_1010102` creada en el test. **(4)** De las pruebas del barrido, la 1, 2, 3, 4 y 6 en la 3.6 bis; la 5, en el caso D (puerta 4); la 7, al cierre. No se iguala el veredicto de los nombres con «..». **(5)** El límite de memoria de Android 17 se mide en `4k37`, en la puerta 1, y se apunta en un móvil para la etiqueta. **(6)** R81: la causa en zlib no cambia los avisos ni `laRotaDeAndroid13`; el caso D de Android 13 comprueba primero que la copia de la 2.1.2 sale dañada. **(7)** Al Abogado: la frase final de A6, `IMPORT_REMOVED` y una línea opcional en las notas de `v2.1.2`, que decide el dueño.
