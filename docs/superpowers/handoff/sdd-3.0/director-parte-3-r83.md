# Ruling R83 (27-12-2026): copias que no dependen del compresor de Android, y Android 17 en la CI

**En corto**
1. **Las copias se escriben sin comprimir** (`STORED`), también `vault.json`. Ningún byte pasa por el `Deflater`. Las leen los lectores de todas las versiones desde la 1.1.
2. **Releer se adelanta:** tarea nueva 3.13 bis, justo tras la puerta 1. Sin segundo camino si sale mal.
3. **Android 17 entra ya:** ida y vuelta y caso D. El canario, informativo ahora y obligatorio en la 3.24.
4. **Ninguna puerta pide un móvil con Android 13, 14 o 15.** Los móviles serán de Android 16 o 17.
5. **El *commit* de `setLevel` no cambia.** `STORED` va en otro, el primero de la 3.6 bis.

## 1. Copias sin comprimir: sí, y mejor que solo quitar `setLevel`

**Comprobado por mí, en la JVM y no en ART:**
- De la 1.1.0 a la 2.1.3 hay cuatro variantes del lector. He compilado las cuatro y han leído 336 copias `STORED`, sin un fallo. Había adjuntos vacíos, de 100, 512, 4 613 y 300 000 bytes y del máximo, con `vault.json` comprimido y sin comprimir. `python3` lee las cuatro que le di.
- Coste, en memoria y en esta máquina:

| Copia | Hoy (comprimida, sin `setLevel`) | `STORED` |
|---|---|---|
| Datos de 20 KB | 20 497 bytes | 26 934 bytes |
| Datos de 24 MiB | 25,4 MB, 1 145 ms | 33,6 MB, 28 ms |
| 1 MiB y diez adjuntos de 5 MiB | 53,5 MB, 1 247 ms | 53,8 MB, 40 ms |

- La parte de la bóveda ocupa un tercio más, porque va en Base64. Los adjuntos, casi lo mismo. Los topes no cambian: se cuentan sin comprimir.

**Por qué no basta con quitar `setLevel` y releer:** releer dice que la copia está mal, pero no da una buena. Si otro compresor fallase, esa persona se quedaría sin copias, como hoy en Android 13.

**`vault.json` también.** Si se queda comprimido, lo más importante sigue pasando por el compresor.

**Lo que pesaba en contra se resuelve:** cada adjunto se lee entero en memoria, uno cada vez (6 MiB como mucho). Se comprueba y se escribe **el mismo** bloque de bytes, así que no importa si el archivo cambia después.

**Sigue dependiendo de Android:** las cabeceras del ZIP, el CRC-32 y la carpeta. Al importar una copia de la 2.x se sigue usando el `Inflater`; no se ha visto fallar, y si falla no se pierde nada.

**Primer *commit* de la 3.6 bis:**

> - [ ] **Las copias, sin comprimir (R83).** `writeBackup` escribe todas las entradas `STORED`, con tamaño y CRC-32 en la cabecera. Cada adjunto se lee entero en memoria, con su tope; se comprueba su SHA-256 **antes** de escribirlo, y se escribe ese mismo bloque. El ZIP sigue en `java.util.zip` (R16-4).
>   - `lasCopiasNoSeComprimen`, en la JVM: cada entrada lleva el método 0, sin descriptor, y su contenido sale literal tras su cabecera. Ningún archivo de `app/src/main` nombra `Deflater` ni `DEFLATED`. Sustituye a `nadieCambiaElNivelDelZip`.
>   - `CaracterizacionTest`: también sin adjuntos se comparan nombres, orden y contenido con los dos lectores, y no los bytes.
>   - `copiaIdaYVuelta`, en los cinco Android, con un adjunto vacío y otro de 5 MiB. En rojo antes, cambiando un byte tras calcular el CRC.
>   - El caso D comprueba que la 2.1.2 importa una copia hecha por la 3.0 sin comprimir, con adjunto, en Android 16.

**§2.2, la diferencia 13 pasa a ser:**

> 13. Una copia guarda sus archivos sin comprimir. La 2.1.2 los pasaba por el compresor de Android, y en Android 13 la copia salía dañada (R81, R83). El formato no cambia y la 2.1.2 la lee. La parte de la bóveda ocupa hasta un tercio más.

## 2. Releer en el propio móvil: se adelanta

- **No protege a nadie antes,** porque no se publica nada hasta la 3.0 entera. Pero así el caso D lo ejercita en todas las puertas que quedan, y la 3.23 queda más corta.
- **No retrasa:** mientras la 3.15 va en Rust, nadie toca `VaultStore.kt`.
- **Con qué se relee:** con el lector de importar. Sin compresión no usa el `Inflater`, así que no hace falta escribir otro.
- **Sin segundo camino.** Si una copia sin comprimir vuelve distinta, falla la carpeta o el almacenamiento, y comprimirla no lo arregla. Además, taparía el fallo.

**Tarea nueva, tras la 3.13. El bloque «Una copia se relee…» sale de la 3.23 y viene aquí:**

> ### Tarea 3.13 bis: releer cada copia en el propio móvil (R81, R83)
>
> **Cuándo:** tras la puerta 1, a la vez que la 3.15. Es de las que tocan `VaultStore.kt`: nunca en paralelo con otra de esa lista.
> **Archivos:** `VaultStore.kt` (`exportBackup`), `AutoBackup.kt`, `SafBackupTarget.kt`, `VaultBackup.kt`, `ImportScreen.kt`.
>
> - Vale para la exportada, la automática y la de antes de importar.
> - Al escribir se apunta el SHA-256 de cada entrada y el de la copia entera. Después se vuelve a abrir el documento por su dirección y se lee una vez, hasta el final. Tiene que coincidir todo, y nada va comprimido.
> - No pide la contraseña, no deriva, no usa la clave (un bloqueo no la corta) y no deja archivos.
> - **Igual:** se dice lo de hoy.
> - **Distinta o dañada:** se borra esa copia y se avisa. No se borra ninguna otra y no se importa.
> - **No se puede releer, o se corta:** se queda y se dice que no se ha podido comprobar. No borra ninguna otra y **no se importa**: sin copia comprobada no hay importación.
> - En las automáticas, se relee antes de renombrar y de rotar o cumplir A6.
> - Tests: un destino que cambia un byte, uno que corta el final, uno que deja detrás restos del archivo anterior y uno que no deja leer. En los cuatro, las copias anteriores siguen.
>
> **Commit:** «3.0, parte 3: cada copia se relee».

**Límite con nombre:** una carpeta en la nube puede devolver lo que guarda en el móvil y no lo que ha subido.

**Se añade a la regla de R82:**

> - **El diseño aguanta aunque Android falle (R83):**
>   - lo que no hace falta transformar no pasa por una función de la plataforma que lo transforme;
>   - lo que no se puede repetir se relee en el propio móvil antes de borrar o sustituir lo anterior;
>   - si algo falla, se dice y no se borra nada;
>   - ninguna garantía depende de una prueba a mano en un Android concreto.

La bóveda en disco no cambia: sus bytes los hace el núcleo, se escriben tal cual y el archivo se sustituye entero. El `.sgenc` tampoco: la app ya dice que se pruebe a descifrarlo antes de borrar el original.

## 3. Android 17 en la CI

Las imágenes están en la lista de hoy (`p36/list.txt`). No he arrancado ninguna.

| Trabajo | Android 17 | Desde |
|---|---|---|
| `emulador`: ida y vuelta, FA0-10 y FA0-08 | `4k37`: `android-37.2;aosp_atd;x86_64` | Ida y vuelta, puerta 1. FA0-10 y FA0-08, cierre de la parte |
| El trabajo propio de 14 y 15, solo ida y vuelta | También `android-37.0;aosp_atd;x86_64` | Puerta 1 |
| Caso D | `google37`: `android-37.2;google_apis;x86_64` | Puerta 1, con la salvedad de R82 si solo falla el guion. **En verde como tarde en la puerta 4** |
| Canario | `4k37` | Informativo en la puerta 1; obligatorio en la 3.24 |
| Páginas de 16 KB | `android-37.2;google_apis_ps16k;x86_64` | Parte 4 bis |
| Campo de contraseña, B1 a B10 | `google37` | Parte 4 |

- **Por qué 37.0 y 37.2:** un móvil con Android 17 puede llevar cualquiera de las dos.
- **El canario no manda aún en 17** porque cada Android ha necesitado su propia lista de límites. La pasada informativa evita la sorpresa al final.
- **«El más alto» pasa a ser Android 17** en todas las puertas pendientes (R34-3, R41-4).
- **Fila 18 en Android 14:** la imagen existe (`android-34;google_apis;x86_64`). Se quita «Sin imagen de Android 14, el test en SDK 34», salvo que no arranque.
- **Barrido de R82:** se añaden los cambios de conducta de Android 17.

**Cambios en los textos de R82:**
- **3.6 bis, §8.1, puerta 1 y §8.3:** «Android 13, 14, 15, 16 y 17», y el caso D «en 13, 16 y 17».
- **Tarea 3.24:** el canario, «verde en las API 33, 36 y 37».
- **Parte 4 bis, punto nuevo:**
  > - [ ] **Con `targetSdk` 37, todo otra vez:** ida y vuelta en los cinco Android y caso D en 13, 16 y 17 (R82, R83).

## 4. Las puertas de la etiqueta

**Plan general, puertas de la etiqueta. Sustituye al texto de R82:**

> - [ ] **Ida y vuelta en Android 13 a 17 y caso D en 13, 16 y 17,** sobre el código final.
> - [ ] **En un móvil de verdad con Android 16 o 17,** con el APK firmado: exportar una copia con adjuntos, pasarle «Comprobar una copia» e importarla como bóveda nueva (R82, R83).
> - [ ] **Ninguna puerta pide un móvil con Android 13, 14 o 15.** Lo que no se pueda ver en el emulador queda como límite con nombre.

- **«Un arm64 real» y R-22:** en el Android que tenga ese móvil, 16 o 17.
- **Parte 4, la línea «En el móvil: los contadores…» pasa a ser:**
  > - [ ] En el móvil, con Android 16 o 17: los contadores, el menú «Pegar» y la letra grande. El tabulador de más de TalkBack en Android 13, en el emulador; si ahí no se puede, límite con nombre.

**Qué se puede decir de Android 13, 14 y 15:** probado en emulador, y cada copia se comprueba en el propio móvil. **No** se dice «probado en móviles». Nadie habrá visto ahí el teclado, la huella ni los selectores de cada fabricante. Un fallo de esos se nota al momento y no daña la bóveda ni las copias.

**Privacidad:** en el repositorio se escribe «las pruebas en móvil se hacen en Android 16 y 17». Nada de quién tiene esos móviles.

## 5. El *commit* que ya está en marcha

Se queda como está, con `setLevel` quitado y sus pruebas. Es pequeño, su rojo ya se ha visto en Android 13 y vale por sí solo si `STORED` fallase en algún Android. La 3.13 sigue esperando solo a ese *commit*.

**Si `STORED` falla en alguno de los cinco Android,** no se une y vuelve al director. Mientras, queda lo de R81.

## Coste si me equivoco

| Decisión | Coste |
|---|---|
| Sin comprimir | Copias hasta un tercio más grandes en la parte de la bóveda |
| Sin segundo camino | Quien tenga una carpeta que falla no tiene copia ahí. Lo sabe y puede elegir otra |
| No importar sin copia comprobada | Con una carpeta que no deja leer, hay que elegir otra para importar |
| Adelantar la relectura | Un turno más en `VaultStore.kt` |
| Android 17 | Más CI. El guion del caso D puede necesitar arreglos |
| Canario en 17 solo al final | Si aparece algo, se ve en la pasada informativa, no en la etiqueta |

## Quién

| Qué | Quién |
|---|---|
| `STORED` e imágenes nuevas (3.6 bis) | El carril V, tras el *commit* de R81 y la 3.6 |
| 3.13 bis | Quien haga la 3.13 |
| Textos del plan | La coordinadora |
| Puerta 1, con la pasada informativa del canario | El director |

## Revisiones

- **Revisión experto-seguridad-cripto:** `vault.json` y los adjuntos ya van cifrados; no comprimir no enseña nada nuevo. El SHA-256 se comprueba sobre los mismos bytes que se escriben.
- **Revisión Ingeniero Móvil Senior:** `STORED` probado solo en la JVM: su puerta es ART en cinco Android. Sin cubrir en la CI: arm64, armv7, ART actualizado por Google Play y los fabricantes. Ahí solo queda la relectura.
- **Revisión Doctor Rust PhD:** nada cambia en el núcleo.
- **Textos para el Abogado Digital (revisión final):** los avisos de la 3.13 bis y, en el README y las notas, que Android 13, 14 y 15 se han probado en emulador.

### Para `progress.md`

- **Ruling R83 (27-12-2026):** ninguna garantía depende de una prueba a mano en Android 13, 14 o 15 (dueño). **(1)** Las copias se escriben sin comprimir (`STORED`), también `vault.json`: ningún byte pasa por el `Deflater`. Los cuatro lectores publicados, de la 1.1.0 a la 2.1.3, leen 336 copias así en la JVM; falta ART, en cinco Android. Cambia la diferencia 13 de la §2.2; la parte de la bóveda ocupa hasta un tercio más. Va en su *commit*, el primero de la 3.6 bis; el de `setLevel` no cambia. **(2)** Releer cada copia se adelanta a la tarea nueva 3.13 bis, tras la puerta 1; sin reintento por otro camino, y sin copia comprobada no se importa. **(3)** Android 17 en la CI: ida y vuelta (37.0 y 37.2) desde la puerta 1; caso D en 13, 16 y 17, en verde como tarde en la puerta 4; FA0-10 y FA0-08 al cierre de la parte; canario informativo en la puerta 1 y obligatorio en la 3.24. «El más alto» pasa a ser Android 17. **(4)** Etiqueta: las pruebas en móvil, en Android 16 o 17; ninguna pide 13, 14 o 15. En público se dice «probado en emulador» para esos tres.
