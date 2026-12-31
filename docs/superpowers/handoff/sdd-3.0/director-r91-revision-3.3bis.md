# R91: la revisión de la 3.3 bis

## Veredicto: APROBADO CON CAMBIOS

M-1, M-2, M-3 y B-1 son ciertos: los he visto en el código. M-1 se arregla como propone la revisión. Los otros tres arreglos, tal como están escritos, dejan o abren un hueco, y doy el bueno de cada uno. No hay nada que preguntar al dueño ni hace falta el revisor adversarial.

Solo he leído; no he ejecutado nada. Rutas de código desde `/home/user/clavero-parte-3/app/src/main/java/app/seguridad/`; tests desde `/home/user/clavero-parte-3/app/src/test/java/app/seguridad/`.

---

## Decisiones

**R91-1. M-1: vale el arreglo propuesto.** Si no había otro archivo que sirva de testigo, la copia solo cuenta como borrada si `delete` no ha dado error y la lista, sin avisos, no la trae.
- **Motivo:** en una carpeta que no se puede leer, `delete` siempre falla, porque no ve el id (`android/SafBackupTarget.kt:113`). Esa es la señal que hoy se tira (`vault/AutoBackup.kt:1183`). Sigue valiendo con R91-5.
- Precisa R85, que decía «basta con que no traiga avisos».

**R91-2. B-1: se pide la lista con testigo, y además se vuelve a mirar `generation` antes de borrar.**
- **Motivo:** el arreglo propuesto pone hasta 4 s de espera delante de un borrado, y `removed()` no recibe la generación (`:1177`). Si se importa en esa espera, borraría una copia de la bóveda reemplazada, que nunca se toca (`:1251-1257`).
- No hace falta mirar si la carpeta sigue siendo destino. `removed()` retira una copia que acaba de escribir, como `discard`.

**R91-3. M-2: se relee el destino. Si no está o no se puede leer, no se borra.**
- **Tras la lista de antes:** una sola lectura, `targetOr(uri, null)`, da `keep` y las copias de antes de importar. Si es nula, `IOException`, que ya recoge el `catch` de `attempt` (`:1014-1025`): todo sigue apuntado y A6, pendiente. Desaparece el valor por defecto de `:1373`.
- **Por qué no basta con «no borrar nada» y seguir:** con el destino nulo, `imports` queda vacío (`:1409`). A6 podría darse por hecha sin mirar esas copias (`:1410`, `:1438`), y su lista guardada se vaciaría (`:1426`; `settings/Settings.kt:429-430`).
- **En el bucle:** la misma lectura, junto a `generation` y antes de cada borrado. Si es nula, se deja de borrar y decide la lista de después. Lanzar ahí diría que no se borró nada cuando algo ya se borró.
- **El aviso del punto 6.5 se cumple:** `rotate` no lee ajustes después del último borrado. En `siYaSeBorraronLasViejasNoDiceQueNoSePudo` el fallo sigue cayendo en `:1036`.
- **Cierra otro hueco:** hoy, si la carpeta se quita mientras se escribe la copia, `rotate` sigue, borra temporales en ella y da A6 por hecha (`:1006`, `:1409-1411`, `:1438`).

**R91-4. M-3: se excluyen todas las copias apuntadas, no solo la nueva.**
- **Motivo:** el mismo nombre atrasado puede tocarle a la copia anterior. Si la carpeta no se comparte, `!shared` la mete entre los restos (`:1402`), y se borraría una copia entera que había que conservar. Igual con una de antes de importar, que nunca se rota.
- **Regla:** un id de la lista de copias, de la de antes de importar o de la copia nueva nunca es un temporal. Lo borran solo `keep` y A6.

**R91-5. B-2: sí, `delete(id)` borra con ver el id, aunque la lista sea parcial.** Cambia R84 («`delete(id)` usa la misma lista»).
- **Motivo:** ver un id prueba que está. La lista entera solo hace falta para decir que falta.
- No se pierde ninguna garantía: antes de borrar ya hubo una lista de fiar, y después decide otra.
- Sin esto, un proveedor que avise tras cada cambio borraría una copia por pasada.

**R91-6. B-3: sí, una fila sin id o sin nombre hace que la lista no sea entera.** Solo en `list`; `nombres` y `delete` se la saltan.
- **Motivo:** hoy puede esconder una copia y darla por borrada (`android/SafBackupTarget.kt:126-127`).
- **Coste:** una carpeta con una fila así siempre no rota nunca y lo avisa (L-3.3b-4).

**R91-7. Detalle 4: sí, un temporal que sigue ahí tras intentar borrarlo cuenta para avisar.** Solo en `rotate`, que es donde hay lista de fiar.
- **Motivo:** la carpeta no deja borrar, y «se volverá a intentar» es cierto. En los otros dos sitios no se sabe si lo hay.

**R91-8. Tests (R49.2, R62): visto bueno a los tres.** `vault/AutoBackupTest.kt:1002` y `:824`, y `nucleo/InternoTest.kt:915-928`. El fallo se alcanza y ninguna aserción se relaja. Lo que se quitó lo cubren `laPrimeraCopiaConUnFalloDespuesNoAvisa` y `unCambioDelMismoSegundoQueLaCopiaSeCopia`. Visto bueno también a:
- **Esperar 4 s más donde lo pida B-1.** Lo pedirá `A6InFlightCopyTest.inFlightCopyNeverListedIsNotCountedAsDeleted` (`:261`). Solo la espera.
- **`PlatformSourcesTest.kt:1767-1782`,** por R91-5 y R91-6.
- **El texto de R91-9** en `FinalLegalReviewTest.kt:93`, `AutoBackupF3Test.kt:183` y `:189`, y el anexo de la 1.3.0.

Cualquier otro valor esperado que cambie vuelve a mí.

**R91-9. Textos.**
- **«Copiado o movido» se cambia ahora,** en las dos constantes. El de hoy engaña: una copia movida se olvida, sale «se borraron… las que la app tenía apuntadas», y la lista de excepciones no la nombra. Cambia el texto de R85.
- **El aviso inexacto se queda.** Se equivoca hacia el lado seguro y la copia siguiente lo corrige.
- **La política no se toca aquí.** Ya va al Abogado (plan, línea 962).

**R91-10. Límites:** cuatro nuevos, L-3.3b-1 a L-3.3b-4. B-4 y las dos propuestas del repaso de la 3.3 entran en L-3.3. Añado otro caso que ya existía: quitar o cambiar la carpeta mientras se hace la copia, porque el resultado solo se apunta si sigue siendo destino (`settings/Settings.kt:398`).

**R91-11. `listaAMedias`:** entra casi toda la lista de la revisión. Dos cambios:
- **La rotación con el proveedor del móvil va en el caso D.** Pide elegir la carpeta en el selector, y `elige_carpeta` ya lo hace (`/home/user/clavero-parte-3/scripts/emulador/subida.sh:518`).
- **La pasada en otro proceso usa un `ContentProvider` sencillo, sin exportar.** `check-manifest.sh:222` rechaza cualquier otro componente exportado, también en la variante de prueba. Cambia el «sin tocar el manifiesto» de R84, solo para esa variante.

---

## Textos para el plan

Archivo: `/home/user/Seguridad/docs/superpowers/plans/2026-12-24-clavero-3.0-parte-3.md`. Los números de línea son los de hoy: conviene pegar de abajo arriba.

**P-1. Sustituye a las líneas 801 y 802:**

> - Una lista es **de fiar** si no trae `EXTRA_LOADING` a `true`, `EXTRA_ERROR` ni `EXTRA_INFO`, si todas sus filas tienen id y nombre (R91), **y si trae el testigo**: el id de la copia recién escrita. Android 13 a 17 da una lista vacía, sin avisos, de una carpeta que no puede leer (R85).
> - `list(prefix)` lanza `IOException` con cualquiera de los tres avisos o con una fila sin id o sin nombre. `nombres` y `delete` se saltan esa fila. El testigo lo mira `AutoBackup`.

**P-2. Sustituye a la línea 804:**

> - `delete(id)` lanza `IOException` si no ve ese id. Le basta con verlo, aunque la lista sea parcial (R91): la lista entera solo hace falta para decir que algo no está.

**P-3. Tras la línea 805:**

> - **La carpeta se vuelve a mirar (R91).** Tras la lista de antes, una sola lectura del destino da `keep` y las copias de antes de importar. Si ya no es destino, o no se puede leer, `rotate` lanza `IOException`: no se borra nada y todo sigue apuntado. `keep` nunca sale de un valor por defecto. La misma lectura se repite antes de cada borrado, junto a `generation`; si falla, se deja de borrar y decide la lista de después. `rotate` no lee ajustes tras el último borrado.
> - **Una copia apuntada nunca es un temporal (R91).** Los ids de la lista de copias, de la de antes de importar y de la copia nueva no cuentan como restos, aunque la carpeta los enseñe con un nombre `.tmp`. Solo los borran `keep` y A6.

**P-4. Sustituye a la línea 806:**

> - `removed()` (R91): pide la lista de antes hasta tres veces, con la propia copia como testigo; sin ella, no borra. Justo antes de borrar mira `generation`: si se importó en la espera, no borra, y la copia queda sin apuntar, como la de cualquier bóveda reemplazada. La lista de después tiene que traer otro archivo de los que salían antes. Si no había ninguno, la copia solo cuenta como borrada si `delete` no ha dado error y la lista, sin avisos, no la trae.

**P-5. Al final de la línea 809:**

> Un temporal que se ha intentado borrar y sigue en la lista también se avisa, aunque no haya copias de más (R91). Sin lista de fiar no se sabe si lo hay, y solo cuentan las copias apuntadas.

**P-6. Tras la línea 811:**

> - Rojo, de la revisión (R91):
>   - `laUnicaCopiaDeLaMaestraDeAntesNoSeDaPorBorradaSiFallaElBorrado`: primera copia, borrado que falla y lista vacía después; queda apuntada y dicha al diálogo.
>   - `laDeLaMaestraDeAntesEsperaALaLista`: la primera lista está cargando y la segunda no; se borra. Si se importa en la espera, no se borra ni se apunta.
>   - `siSeQuitaLaCarpetaMientrasSeEsperaNoSeBorra`: con A6 y sin ella, y con diez copias y «Conservar las 10». Ningún borrado pedido; al volver a elegir la carpeta, sus listas están enteras. También quitándola entre dos borrados y mientras se escribe la copia.
>   - `siLosAjustesNoSeLeenAMitadDeBorrarDecideLaLista`: se deja de borrar, siguen apuntadas justo las que siguen en la carpeta, y las de antes de importar no se olvidan.
>   - `unaCopiaApuntadaConNombreTemporalNoSeBorra`: ids que no cambian al renombrar y una lista con el nombre `.tmp` en la copia nueva, en la anterior y en una de antes de importar, sin otra bóveda en la carpeta.
>   - `loQueSeDiceBorradoSeComprueba`, con una copia de antes de importar que no se deja borrar: su id sigue en la lista y A6, pendiente.
>   - `unTemporalQueNoSeBorraSeAvisa`: el proveedor dice que lo borra y no lo borra; sin A6 y sin copias de más.

**P-7. Sustituye a la línea 812:**

> - Los textos del §7 de R84, con el de A6 del §5 de R85 corregido por R91: «Las que hayas cambiado de nombre, copiado o movido a otro sitio (otra carpeta o la nube) o mandado a la papelera pueden seguir ahí.»

**P-8. Sustituye a la línea 819:**

> **Se acepta si:** ningún camino dice «se borraron» ni olvida una copia sin una lista de fiar posterior al borrado. Única excepción, `removed()` cuando no había otra copia en la carpeta: vale lo que dice su punto (R91).
>
> **Límites con nombre (R91).** Todos dependen del proveedor de la carpeta. Si aparece uno real, vuelve al director.
> - **L-3.3b-1, lista corta sin aviso.** Si la carpeta enseña la copia nueva, no avisa de nada y aun así calla otras, la app las olvida y A6 puede decir que se borraron. Lo mismo con una única copia de la maestra de antes, si el proveedor no da error al borrarla, no la borra y luego no la enseña. Android no da forma de saberlo.
> - **L-3.3b-2, mismo segundo con nombres a medias.** Si la carpeta no enseña una copia cuyo nombre lleva ese mismo segundo, que la nueva no la pise depende de cómo cree y renombre el proveedor.
> - **L-3.3b-3, proveedor que no contesta.** Las llamadas a la carpeta no tienen tope de tiempo. Mientras no conteste, esa bóveda no hace más copias, y A6 y la copia de antes de importar esperan. La bóveda se puede usar.
> - **L-3.3b-4, proveedor que nunca da una lista de fiar.** Se escriben copias, pero no se rota nunca, la lista crece una por copia y A6 no termina. Si hay copias de más o A6 pendiente, se avisa.

**P-9. Sustituye al párrafo «Límite L-3.3» (línea 786):**

> **Límite L-3.3 (R89, R91): una copia entera puede quedar sin apuntar.** Pasa:
> - si no se pueden guardar los ajustes;
> - si algo falla dentro de `copyTo` con el nombre definitivo ya puesto; entonces, además, sale «No se pudo hacer la copia» con una copia en la carpeta;
> - en el A-4 de la 2.1.2;
> - si Android cierra la app entre escribir la copia y apuntarla: las esperas de la 3.3 bis alargan ese rato hasta 8 s;
> - si se quita o se cambia la carpeta mientras se hace la copia;
> - si no queda memoria ni para construir el resultado; entonces, además, la app se cierra. La bóveda no pierde nada.
>
> No se rota y A6 no la borra. A6 la cuenta por su nombre al terminar y dice que se borre a mano; si nunca se pide A6, no se dice nada. No se apunta ni se borra nada por su nombre.
>
> **Apuntada, pero fuera de la petición:** si la maestra cambió mientras se escribía, la carpeta no deja borrar la copia y no se puede leer la petición de A6, la copia no se suma a ella. Mientras la app siga abierta, la recoge la siguiente petición. Si se cierra, A6 termina sin ella y avisa de que alguna puede abrirse con una contraseña anterior; la rotación la acaba borrando. Todo L-3.3, al Abogado en la revisión final.

**P-10. 3.6 bis, sustituye a la línea 909:**

> - `listaAMedias`, con el `SafBackupTarget` real y un proveedor de prueba, en los cinco Android (R84, R85, R91):
>   - **`list`:** los cinco casos de la 3.3 bis. Con `EXTRA_LOADING` a `false` y con `extras` nulo, lista entera. Con una fila sin id y con otra sin nombre, `IOException`.
>   - **`nombres`:** con cada aviso y con esas filas, da los demás nombres, y la copia se escribe.
>   - **`delete(id)`:** con cada aviso, borra si ve el id; si no lo ve, `IOException` y no se pide el borrado.
>   - **Borrados que mienten:** uno que no borra y no lo dice, otro que borra y da error y, si se puede provocar, otro que devuelve `false`. Decide la lista de después.
>   - **Aviso tras cada cambio,** que se quita antes de 2 s: A6 borra tres copias en una sola pasada.
>   - **Nombre viejo:** el proveedor conserva el id y sigue enseñando `.tmp`; ninguna copia apuntada se borra como temporal.
>   - **Otro proceso:** al menos una pasada de los tres avisos con un `ContentProvider` sencillo, sin exportar, en otro proceso de la variante de prueba. Con `ContentResolver.wrap` los avisos no cruzan Binder, y con un proveedor de verdad sí.
> - **Rotar con el proveedor del móvil (R91),** en el caso D de Android 16 antes de la puerta 1, y en 13 y 17 cuando entren los suyos: «Conservar las 3 últimas» y «Hacer una copia ahora» hasta sumar cuatro. Quedan las tres más nuevas y Ajustes no enseña ningún error. Si quedan cuatro, el id tras renombrar no es el de la lista, y vuelve al director.
> - Crear un nombre que ya existe y renombrar encima de otro, con el proveedor del móvil: se intenta en la variante de prueba, con la carpeta elegida en el selector, y se apunta lo que da. No es puerta (L-3.3b-2).

**P-11. Puerta del tramo 1, línea 1380.** Tras «con `listaAMedias` en verde en los cinco Android», añadir:

> y la rotación del caso D en verde en Android 16 (R91)

---

## Condiciones para unir

1. **Autor de la 3.3 bis, ahora:**
   - R91-1 a R91-7 y R91-9, más lo ya decidido (el caso de la copia de antes de importar y los detalles 1 a 3), con cada test de P-6 visto en rojo y su salida en el informe.
   - En M-3, el rojo tiene que salir también con solo la copia nueva excluida. Si sale verde, me equivoco y basta el arreglo de la revisión.
   - El KDoc de la clase dice «Nothing here can close the app» (`vault/AutoBackup.kt:377`): añadir la excepción de L-3.3.
2. **Revisor, antes de unir:** repaso solo de ese diff. Atención al orden dentro del bucle de `rotate`, a `removed()` y a que ninguna lectura nula acabe en una lista vacía guardada.
3. **Quien orquesta, antes de unir,** desde `/home/user/clavero-parte-3`, con 0 fallos:
   - `./gradlew :app:testDebugUnitTest :app:lintDebug --no-daemon --max-workers=1`
   - `./gradlew -p jvm-check test --no-daemon --max-workers=1`

   Un valor esperado que cambie fuera de R91-8 vuelve a mí.
4. **Quien orquesta, al unir:** pega P-1 a P-11 y el Ruling.
5. **Carril V, puerta 1:** `listaAMedias` y la rotación del caso D en Android 16.
6. **Abogado Digital, revisión final:**
   - «Copiado o movido», L-3.3 y L-3.3b-1.
   - La política, líneas 45 y 46.
   - El aviso inexacto. Propuesta de la revisión: «La copia automática se hizo, pero no se ha podido comprobar que se borraran las antiguas».
   - `a6PartialText` y `a6StaleText`, que no nombran las renombradas, movidas o en la papelera.
   - `AUTO_BACKUP_REPLACE_DROPPED` (`tools/ToolTexts.kt:513`), «no se borraron: siguen en su carpeta». Si la carpeta se quita justo después de borrar, puede no ser cierto. Propuesta: «Las copias anteriores que ibas a borrar pueden seguir en su carpeta».

## Lo que no he podido comprobar

- Ningún test ni mutante: solo he leído. No he visto el diff contra `67b34d1d`, sino el código tal como queda.
- Ningún proveedor real, tampoco si el id tras renombrar coincide con el de la lista. Lo dirá la rotación del caso D.
- Que el `ContentProvider` sin exportar baste para la pasada en otro proceso. Si no basta, el carril V lo dice antes de tocar `check-manifest.sh`.
- Entre la última comprobación y cada borrado queda un instante sin cubrir, igual que ya pasaba con `generation`.

**Revisión experto-seguridad-cripto:** no cambian primitivas, claves, formatos ni permisos de la app publicada. R91-2, R91-3 y R91-4 evitan borrar copias que no tocaba; R91-1 y R91-6, decir «borrada» sin prueba.
**Revisión Ingeniero Móvil Senior:** la espera sigue siendo cancelable y fuera del hilo principal. Ver un id basta para borrar; para decir que falta hace falta la lista entera.
**Revisión Doctor Rust PhD:** no aplica.

---

## Para `progress.md`

> **Ruling R91 (31-12-2026):** la 3.3 bis se une con M-1, M-2, M-3, B-1, B-2, B-3 y los detalles 1 a 4 arreglados. Tres arreglos de la revisión se corrigen. En B-1, `removed()` vuelve a mirar `generation` antes de borrar, porque la espera nueva dejaría borrar una copia de una bóveda reemplazada. En M-2, si la carpeta ya no es destino o los ajustes no se pueden leer, `rotate` no borra ni calcula nada con listas vacías, y a mitad de borrar se para y decide la lista de después. En M-3, ninguna copia apuntada cuenta como temporal, no solo la nueva. Precisa R85: sin otro archivo de testigo, una copia solo cuenta como borrada si `delete` no ha dado error y la lista, sin avisos, no la trae. Cambia R84: a `delete(id)` le basta con ver el id, aunque la lista sea parcial. Una fila sin id o sin nombre hace que la lista no sea de fiar. Un temporal que no se deja borrar se avisa. Visto bueno a los tres tests cuya preparación cambió. El texto de A6 dice ahora «copiado o movido», porque el de antes daba por borrada una copia movida; el aviso inexacto se queda y va al Abogado. Límites nuevos L-3.3b-1 a L-3.3b-4 (lista corta sin aviso, mismo segundo, proveedor que no contesta, y proveedor que nunca da una lista de fiar), y L-3.3 ampliado con cuatro casos. `listaAMedias` suma una pasada con el proveedor en otro proceso, y la rotación con el proveedor del móvil se prueba en el caso D de Android 16, puerta 1. Entero: `director-r91-revision-3.3bis.md`.
