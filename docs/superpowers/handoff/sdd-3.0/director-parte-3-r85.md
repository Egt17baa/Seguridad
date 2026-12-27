# Ruling R85 (27-12-2026): la copia testigo, y lo de Android 17

**En corto**
- **1.** Sí: el hueco es cierto y la regla de R84 se queda corta. Entra en la **3.3 bis**. **El testigo es la copia recién escrita, por su id.** Después de borrar manda la segunda lista, no lo que diga `delete`.
- **2.** A17-1 se queda en la **4 bis**, como puerta suya y de la etiqueta. **Sin reflexión.** La 4 bis ya prevé `compileSdk` 37.2 en el plan general.
- **3.** A17-2, el `MessageQueue` y lo demás, a la 4 bis. La copia comprimida de la 2.1.2 en Android 17 ya la cubre la 3.6 bis: solo hay que nombrarla.

Lo que digo de Android está **leído en AOSP, sin ejecutar**.

## 1. La lista vacía sin aviso

**Comprobado**
- `FileSystemProvider` usa `listFilesOrEmpty` al listar una carpeta en Android 13, 16 y 17.0. Esa función convierte un `listFiles()` nulo en una lista vacía, sin avisos.
- En `rotate`, con esa lista, `old` queda vacío y A6 se da por hecha.
- El proveedor local sí da error si no puede borrar (`deleteDocument`, Android 13 y 16). El borrado callado de R84 es de los de la nube.

**El testigo en cada camino**

| Lista | Testigo |
|---|---|
| La de antes de rotar o de cumplir A6 | La copia recién escrita (`newest.id`). `rotate` siempre va detrás de una |
| La de después de borrar | La misma: esa copia nunca se borra |
| `removed()`, antes de borrar | La copia que se va a borrar. Ya lo hace hoy (`AutoBackup.kt:1082`) |
| `removed()`, después de borrar | Cualquier otro archivo que saliera en la lista de antes. Si no había ninguno, basta con que no traiga avisos |
| Los nombres ocupados (`nombres`) | Ninguno: la copia se escribe siempre |

**Por id y no por nombre.** Si el nombre sale con otro id, los ids de esa carpeta no se pueden comparar, y «no está» no significa «borrada».

**`delete(id)`: más sencillo que distinguir dos casos.** Si no ve el id, lanza `IOException`. Solo se llama con ids recién vistos, así que no verlo ya es raro. Decide la segunda lista:
- lo que no sale en ella está borrado, aunque `delete` diera error;
- lo que sale no lo está, aunque dijera que sí.

**Si un proveedor tarda en enseñar la copia**
- Se pide la lista hasta tres veces, con 2 s entre una y otra.
- Si no aparece, la copia se queda, no se borra ni se olvida nada y A6 sigue pendiente. Se avisa si era A6 o si había copias de más. La próxima copia lo intenta otra vez.
- **Límite con nombre:** si un proveedor tarda siempre más, no rota nunca y la lista de copias apuntadas crece una por copia. No me consta ninguno. Si aparece uno real, vuelve al director.

**Texto para la 3.3 bis.** Sustituye los puntos de `list`, de la espera y de «Tras borrar algo»:

> - Una lista es **de fiar** si no trae `EXTRA_LOADING` a `true`, `EXTRA_ERROR` ni `EXTRA_INFO`, **y trae el testigo**: el id de la copia recién escrita. Android 13 a 17 da una lista vacía, sin avisos, de una carpeta que no puede leer (R85).
> - `list(prefix)` lanza `IOException` con cualquiera de los tres avisos. El testigo lo mira `AutoBackup`.
> - Para rotar o cumplir A6, si la lista no es de fiar se pide hasta tres veces, con 2 s entre una y otra y sin el mutex de la bóveda. Si sigue igual, no se borra ni se olvida nada, y la petición de A6 y sus destinos se quedan.
> - `delete(id)` lanza `IOException` si no ve ese id.
> - Tras intentar borrar algo se lista otra vez, con el mismo testigo y la misma espera. Decide esa lista, no lo que diga `delete`. Si no es de fiar, nada se da por borrado.
> - `removed()`: la lista de después tiene que traer otro archivo de los que salían antes, si había alguno.
> - Se corrige el KDoc de `removed()`: con una copia guardada fuera de la carpeta, A6 ya no termina.
> - Rojo, en la JVM, además de los de R84: `unaListaQueNoEsDeFiarNoOlvidaNada`. Cinco casos (`EXTRA_LOADING`, `EXTRA_ERROR`, `EXTRA_INFO`, vacía sin aviso, y completa salvo la copia nueva), en la lista de antes y en la de después. En los diez siguen todas las copias apuntadas y A6 sigue pendiente.

**Se acepta si**, reescrito:

> Ningún camino dice «se borraron» ni olvida una copia sin una lista de fiar posterior al borrado.

**Texto para la 3.6 bis**, junto a las pruebas del barrido:

> `listaAMedias`: los cinco casos de la 3.3 bis con el `SafBackupTarget` real, en `list` y en `delete(id)`, más el borrado que no borra y no lo dice.

**Coste si me equivoco:** copias de más y un aviso, nunca un «se borraron» falso.

## 2. A17-1: el portapapeles de Android 17.2

**Se queda en la 4 bis**
- **Adelantarlo no protege a nadie antes.** No se publica nada hasta la 3.0, y la 4 bis va delante.
- Subir `compileSdk` ahora toca la compilación con los carriles en marcha.
- La función viene apagada, y la app ya avisa de que lo copiado puede quedarse en otros dispositivos.
- `platforms;android-37.2` ya está en el canal estable (comprobado hoy). Que AGP 9.5.3 admita la versión menor, sin comprobar.

**Reflexión, no.** Funcionaría, porque el método es público. Pero ni el compilador ni `lint` la vigilan: si fallara, el secreto saldría sin que nadie lo viera. Y no gana tiempo.

**Texto para «Pendientes para la parte 4 bis» del plan general:**

> - [ ] **Primer *commit*: `compileSdk` 37.2 y la marca del portapapeles** (R85, A17-1), sin subir aún `targetSdk`. En `copyMarked`, antes de `setPrimaryClip`, `setExcludedFromRemoteClipboard(true)` desde Android 17.2: se comprueba con `SDK_INT_FULL`, y antes `SDK_INT >= 36`. `EXTRA_IS_SENSITIVE` se queda. Sin reflexión. `PlatformSourcesTest` exige las dos marcas en el único sitio que copia. En el emulador de 37.2, lo copiado da `isExcludedFromRemoteClipboard()` y sigue marcado como sensible; en Android 13 se copia igual que hoy.
> - [ ] **Puerta de la etiqueta:** la 3.0 no se publica sin esa marca, aunque la subida de `targetSdk` se aplace.

Los textos que avisan de otros dispositivos no cambian: la marca solo vale desde 17.2, y no consta que la respete el portapapeles propio de cada fabricante.

## 3. Lo demás

**Texto para la 4 bis, con `targetSdk` 37:**

> - [ ] «¿Filtrada?» detrás de un proxy de la red local (A17-2). Si falla, límite con nombre: no se pide `ACCESS_LOCAL_NETWORK` por esto.
> - [ ] El recorrido entero con el `MessageQueue` nuevo. Antes de subir `targetSdk` se ensaya con `am compat enable USE_NEW_MESSAGEQUEUE`. Las versiones de Espresso y Robolectric, las que pida la guía.
> - [ ] La `.so` se carga desde el APK de versión.
> - [ ] El campo propio respeta el ajuste del sistema de no enseñar la última letra con teclado físico.

**La copia comprimida de la 2.1.2 en Android 17.** No hace falta un paso nuevo. La 3.6 bis ya dice que cada Android lee las copias reales de la 3.6, y `apk-2.1.2.sgbak` va comprimida y con adjunto. El caso D en `google37` lo repite por pantalla. Texto, tras «Cada Android lee las copias reales de la 3.6»:

> También en `android-37.0` y `android-37.2`, que llevan un zlib más nuevo: `apk-2.1.2.sgbak` va comprimida y con adjunto (R85).

**«Tachar» con Ultra HDR en 37.2:** con las imágenes, al cierre de la parte.
**La fila de memoria de la §8.2** (R84) se queda. El ejemplo de AOSP está muy lejos de 128 MiB, pero no dice lo que pone cada fabricante.

## 4. Quién

- **Carril K:** la 3.3 bis, con estos textos. Si ya la ha empezado, se cambian los puntos y no se parte en dos tareas.
- **Carril V:** `listaAMedias` y la línea de Android 17.
- **Coordinadora:** los planes, y «A-1 corregido» como puerta 1.
- **Director:** con esto queda revisado el barrido de Android 17. No falta nada más de él para la puerta 1.

## 5. Textos para el Abogado Digital (revisión final)

Sustituye el punto 1 del §7 de R84, porque Android 17 añade una papelera en el propio móvil:

> Las que hayas cambiado de nombre, copiado a otro sitio (otra carpeta o la nube) o mandado a la papelera pueden seguir ahí.

**Revisión experto-seguridad-cripto:** de una ausencia no se deduce un borrado sin un testigo (`AutoBackup.kt:1080-1090, 1232-1298`; `SafBackupTarget.kt:109-129`). La marca del portapapeles es puerta de la etiqueta.
**Revisión Ingeniero Móvil Senior:** el testigo no pide permisos ni otra API. La versión menor de `compileSdk` se cambia donde ya estaba prevista.
**Revisión Doctor Rust PhD:** sin cambios en `nucleo/`. Si algún día la rotación pasa a Rust, recibe «de fiar» y «no de fiar» como estados distintos, nunca una lista vacía.

### Para `progress.md`

- **Ruling R85 (27-12-2026):** la copia testigo, y lo de Android 17. **(1)** Android 13 a 17 da una lista vacía, sin avisos, de una carpeta que no puede leer (leído, sin ejecutar). En la 3.3 bis, una lista es de fiar solo si no trae avisos **y** trae la copia recién escrita, por su id. `delete(id)` da error si no ve el id, y decide la lista de después de borrar. Si un proveedor tarda, se pide tres veces; después no se borra ni se olvida nada y A6 sigue pendiente. Límite con nombre: uno que tarde siempre no rota nunca. Cinco casos en la JVM, antes y después de borrar, y en ART con el `SafBackupTarget` real. **(2)** A17-1: `setExcludedFromRemoteClipboard`, en el primer *commit* de la 4 bis, con `compileSdk` 37.2 y sin reflexión; puerta de la 4 bis y de la etiqueta. **(3)** El proxy local, el `MessageQueue` nuevo, la carga de la `.so` y el teclado físico, a la 4 bis. **(4)** La copia comprimida de la 2.1.2 en Android 17 ya está en la 3.6 bis, que nombra ahora 37.0 y 37.2. **(5)** El texto de A6 nombra también la papelera del móvil. El barrido, con Android 17, queda revisado por el director para la puerta 1.
