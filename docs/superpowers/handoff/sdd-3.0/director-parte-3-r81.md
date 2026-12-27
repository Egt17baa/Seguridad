# Ruling R81 (27-12-2026): las copias con adjuntos, dañadas en Android 13

**En corto**
1. Se quita `setLevel`, ya y en su *commit*.
2. Prueba de ida y vuelta en Android 13 y 16, vista antes en rojo.
3. La 3.0 relee cada copia antes de darla por buena y antes de borrar otra (3.23).
4. Sí al rescate, solo como bóveda nueva y nunca encima de otra (3.23 bis).
5. «Comprobar una copia» la detecta. Recomiendo avisar; decide el dueño.
6. Cuatro copias en Android 16 y la rota como caso. Los órdenes de títulos bastan.

**Comprobado por mí**
- En tu copia, `vault.json` se lee entero. El adjunto da `ZipException` con el lector de Java.
- El directorio central está sano: se puede saltar la parte rota.
- La línea está en las etiquetas que he mirado (1.1.1, 1.3.1, 1.4.0 y 2.1.2). En `app/src/main`, solo en `Backup.kt`.
- El fallo empieza antes de los 1 000 bytes: en `mira-…33….txt` ya sale con 512 y no con 400. Con los 28 bytes del cifrado, afecta a casi cualquier adjunto.

**Medir antes de la 3.23 bis (cambia el rescate).** Sospecho que solo se rompe el **primer** adjunto por orden de id, porque el cambio de nivel se aplica una sola vez. Las pruebas tenían un adjunto por copia. Con `Zipea.java` en Android 13: cinco adjuntos grandes, y uno de 100 bytes delante de cuatro grandes.

## 1. El arreglo

Se borran la línea, su comentario y el `import`. En su lugar:

```kotlin
// Never setLevel here: on Android 13, a Deflater already used writes broken data after it (R81).
```

- **¿Basta?** En lo medido, sí: emuladores x86_64 con Android 13 a 16. Sin cambiar el nivel no se pasa por el camino que falla, pero eso es razonado. Faltan arm64 y ART actualizado por Google Play. Por eso existe el punto 3.
- **Coste:** aquí, 5 MiB al azar tardan unos 0,2 s en vez de unos 5 ms, y ocupan 1 600 bytes de más. En un móvil, sin medir.
- **El ZIP no pasa a Rust** (R16-4). La 3.13 y la 3.23 no cambian esto.
- **El oráculo no se toca.** `CaracterizacionTest` compara los bytes de la copia y saldrá en rojo con adjuntos. Ahí pasa a comparar nombres, orden y contenido con los dos lectores. Sin adjuntos, sigue byte a byte.

**§2.2, diferencia nueva:**

> 13. En una copia, los adjuntos se comprimen con el nivel de siempre. La 2.1.2 cambiaba el nivel, y en Android 13 la copia salía dañada (R81). El formato no cambia.

También es falso lo de `director-android-13.md` («el formato no depende del Android que la hizo»): se apunta la corrección.

## 2. La prueba

- **En ART:** en la app de `prueba-abort`, que ya corre en Android 13 y 16, con el `writeBackup` y el `BackupReader` de verdad.
  > `copiaIdaYVuelta`: `vault.json` de 200 y de 5 759 bytes, con adjuntos al azar de 100, 512, 4 613 y 300 000 bytes, cada uno solo, y los cuatro juntos con cada uno de primero. Lo leído es igual, byte a byte.
- **Primero en rojo:** una vez a mano, en Android 13 y con `setLevel` puesto. Si no falla, no vale.
- **En la JVM:** `nadieCambiaElNivelDelZip`, de fuente: ningún archivo de `app/src/main` contiene `setLevel(`.
- **Puerta:** las dos en verde en la CI antes de empezar la 3.13.

## 3. Releer lo escrito: sí, en la 3.23

El motivo de más peso es la rotación: hoy una copia nueva y rota borra una anterior buena. A6 hace lo mismo.

**Texto para la 3.23:**

> - **Una copia se relee antes de darla por buena (R81):** la exportada, la automática y la de antes de importar. Se abre el documento recién escrito y se compara el SHA-256 de `vault.json` y de cada adjunto con lo que se quería escribir. No pide la contraseña, no deriva y no deja archivos.
>   - **Igual:** se dice lo de hoy.
>   - **Distinta o dañada:** se borra esa copia y se avisa. No se borra ninguna otra, y no se importa.
>   - **No se puede releer:** se queda, se dice que no se ha podido comprobar y no borra ninguna otra.
>   - En las automáticas, se relee antes de renombrar y de rotar o cumplir A6.
> - Tests: un destino que cambia un byte, uno que corta el final y uno que no deja leer; en los tres, las copias anteriores siguen.

## 4. Rescatar una copia rota: sí, tarea nueva 3.23 bis

> ### Tarea 3.23 bis: importar una copia a la que le faltan adjuntos (R81)
>
> - **Solo si** la marca y `vault.json` se leen enteros, la contraseña la abre y pasa `checkCopyData`. Lo único que puede fallar son los adjuntos: faltan, no coinciden o el ZIP está roto o cortado en ellos.
> - Lo demás se rechaza como hoy: topes, nombres repetidos, versión más nueva o un error al leer el archivo.
> - **Solo sin bóveda o como bóveda nueva.** «Importar copia», que reemplaza la abierta, la sigue rechazando.
> - **Nunca sola.** El primer intento acaba sin cambiar nada y dice qué adjuntos faltan y de qué entradas, con `plainReportText`. Importar sin ellos es otro botón y vuelve a pedir la contraseña: la clave no espera a que se lea el aviso.
> - El segundo intento lleva la lista de ids aceptados. Si falta alguno que no está en ella, se rechaza.
> - Rust quita esas referencias antes de sellar (`importar` y `sesionNuevaImportada`, con `sin_adjuntos`). Si se quedaran, ninguna copia posterior podría hacerse.
> - Un adjunto solo entra si coinciden su tamaño y su SHA-256. Tras uno roto, los demás se buscan por el directorio central, si la medida de R81 lo confirma.
> - «Comprobar una copia» dice lo mismo, y esa copia no cuenta como comprobada.
> - Tests: la copia rota real; una cortada; una con un adjunto cambiado; una con `vault.json` tocado, que se rechaza; y otro fallo entre los dos intentos, que se rechaza.

- **No abre la puerta a una copia alterada:** la lista de adjuntos va autenticada dentro de `vault.json`. Quien toque el ZIP puede quitar adjuntos, pero no cambiarlos, añadirlos ni ocultar que faltan.
- **Puerta del tramo 4:** una vez, a mano: la 2.1.2 exporta con adjuntos en Android 13 y la 3.0 la rescata. Es también puerta de la etiqueta.

## 5. Qué debe saber quien usa la 2.x

**Confirmado en el código:** «Comprobar una copia» de la 2.1.2 usa el mismo lector y da «La copia está dañada…». Existe desde la 1.4.0. No lo he visto en pantalla.

**A lo que piensas decir al dueño le falta algo:** en Android 13 con adjuntos, puede que nunca salga una copia buena. Propongo:

> - No quites la 2.x ni borres la bóveda. Lo que hay dentro está bien; lo que falla es la copia.
> - Comprueba cada copia en Ajustes → «Comprobar una copia».
> - Si sale dañada y tu móvil puede pasar a Android 14 o posterior, actualízalo y haz otra.
> - Si no puede, guarda aparte los adjuntos desde cada entrada (salen **sin cifrar**). Las contraseñas y lo demás se podrán pasar cuando la 3.0 tenga el rescate.
> - Mientras tanto, no importes una copia encima de la bóveda ni pidas reemplazar las copias al cambiar la maestra. Guarda aparte las copias antiguas: la automática borra las viejas.
> - Android 8 a 12 no está medido: ahí, comprueba también.

**En público decide el dueño.** El 24-12 dijo que de la 2.x no hace falta decir nada, pero entonces este fallo no se conocía. Recomiendo preguntárselo otra vez, con el dictamen del Abogado **ahora** y no al final:

- **(a) Los pasos para pasar a la 3.0** (README y notas de la 3.0). Lo veo necesario: sin esto, los pasos fallan. Entre los pasos 2 y 3:
  > Comprueba cada copia en la app antigua: Ajustes → «Comprobar una copia». En Android 13, si la bóveda tiene adjuntos, la copia de la 2.1.2 sale dañada. La 3.0 puede importar lo demás, pero no todos los adjuntos: guárdalos antes desde la app antigua y vuelve a añadirlos.
- **(b) Un aviso ya en las notas de la `v2.1.2`.** Lo recomiendo, porque hoy alguien puede desinstalar confiando en una copia que no sirve:
  > **Si usas Android 13 y guardas adjuntos, comprueba tus copias.** Las copias de una bóveda con adjuntos salen dañadas y Clavero no las importa. Tu bóveda no se toca. No desinstales la app hasta tener una copia que «Comprobar una copia» dé por buena.

## 6. La tarea 3.6

- **Las cuatro copias, en Android 16,** con su Android apuntado en `README.txt`.
- **La rota que ya tienes** entra como `apk-2.0.0-android13.sgbak`. Test `laRotaDeAndroid13`: hoy da `BACKUP_DAMAGED` al leerla y al comprobarla; la 3.23 bis lo amplía. Si se rompe solo el primer adjunto, hace falta otra con tres, hecha con la 2.1.2.
- **El orden basta (D3-7): manda Android 16.** He comparado las dos listas quitando «ᶉ», las comillas tipográficas, los seis números romanos, «₧» y «₨»: lo demás es idéntico, en los títulos y en los contactos.
- **Se notará algo:** en Android 16 las comillas rectas y las tipográficas empatan, y «₧» se va lejos de «€». No se pierde nada.

## Coste si me equivoco

| Punto | Coste |
|---|---|
| 1 | Copias algo más lentas |
| 2 | Unos segundos más de CI |
| 3 | Exportar tarda más. Si una carpeta no deja releer, las copias se acumulan |
| 4 | Alguien acepta perder adjuntos sin leer el aviso. Nunca sobre una bóveda que ya tenía |
| 5 | Si no se avisa y alguien desinstala, pierde lo guardado. Es el peor de todos |

## Quién

| Qué | Quién |
|---|---|
| El arreglo, los dos tests y `CaracterizacionTest`, ya | Quien lleva la 3.6, en un *commit* propio antes de seguir |
| La medida de los cinco adjuntos y las copias | Quien lleva la 3.6 |
| Releer y rescatar | Quien lleve la 3.23 y la 3.23 bis |
| Textos del plan | La coordinadora |
| Dictamen de (a) y (b) | El Abogado, ahora |
| Decidir (a) y (b), y editar las notas | El dueño |

## Revisiones

- **Revisión experto-seguridad-cripto:** falla la disponibilidad, no el cifrado. El rescate se apoya en la lista autenticada y en el SHA-256 de cada adjunto.
- **Revisión Ingeniero Móvil Senior:** el fallo es de la plataforma y la JVM no lo ve: se prueba en ART. Sin medir: arm64, ART actualizado y un móvil real.
- **Revisión Doctor Rust PhD:** nada cambia en el núcleo ahora. En la 3.23 bis, `importar` quita las referencias antes de sellar.
- **Textos para el Abogado Digital:** (a) y (b), ahora. En la revisión final, los de la app (copia dañada y borrada, copia que no se pudo releer y el aviso del rescate), que escribe quien lleve cada tarea.

### Para `progress.md`

- **Ruling R81 (27-12-2026):** las copias con adjuntos, dañadas en Android 13. **(1)** Se quita `setLevel` de `writeBackup`, ya y en su *commit*; el ZIP sigue en Kotlin; diferencia 13 de la §2.2; `CaracterizacionTest` compara contenido y no bytes cuando hay adjuntos. **(2)** `copiaIdaYVuelta` en `prueba-abort`, en Android 13 y 16, vista antes en rojo, y `nadieCambiaElNivelDelZip` en la JVM; las dos, puerta para empezar la 3.13. **(3)** En la 3.23, toda copia se relee antes de darla por buena; una que no se ha podido comprobar no borra ninguna otra. **(4)** Tarea nueva 3.23 bis: importar sin los adjuntos dañados, solo sin bóveda o como bóveda nueva, con aviso, segunda confirmación y lista de ids aceptados; puerta del tramo 4 y de la etiqueta. Antes se mide si se rompe solo el primer adjunto. **(5)** «Comprobar una copia» la detecta (leído en el código de la 2.1.2). Avisar en los pasos a la 3.0 y en las notas de la `v2.1.2`: recomendado; decide el dueño, con dictamen del Abogado ahora. **(6)** Las cuatro copias de la 3.6, en Android 16, más la rota de la 2.0.0 como caso; el orden de los títulos basta y manda Android 16 (D3-7).
