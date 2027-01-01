# Clavero 3.0, parte 3: medidas

## Tarea 3.4: el canario sobre la app de hoy (24-12-2026)

Es el **rojo esperado** del paso 2: la bóveda abierta sigue en Kotlin. Diez pasadas de `scripts/emulador/canario.sh`, con el código de la ronda de arreglos (`a41ba404`). **Sustituyen a las diez primeras** y no se comparan con ellas (R68-7): qué ha cambiado está al final.

**Dónde:** Android 13 (`android-33;aosp_atd;x86_64`), páginas de 4 KB, emulador sin KVM en el contenedor de la nube. De 175 a 230 s por pasada. **Android 16 y arm64, sin medir.**

### Lo que tiene que estar bien para que lo demás valga

| Comprobación | Resultado |
|---|---|
| Agujas apuntadas | Las 33, en las diez pasadas (65 patrones) |
| Controles: una copia de cada patrón en un bloque vivo del núcleo, en la pila de un hilo, en la del principal, en el montón de Java y en su volcado | 65 de 65 en los cinco sitios, 10 de 10 |
| Cobertura: sin leer, solo `goldfish_address_space` (9 588 KiB, la GPU del emulador); el anillo, sin desbordarse | 10 de 10 |
| Contaminación (R66-3): leer ocho veces más la clave del adjunto y la semilla | Iguales antes y después, 10 de 10: nativas 0, pilas 0 (1 en dos pasadas) y Java 3 |
| Leer `/proc/self/mem` | Sin `PR_SET_DUMPABLE` en esta imagen |
| Lo que el control para el hilo principal | De 1,5 a 2,5 s, sin aviso de Android de que la app no responde |

### Lo que encuentra

Copias por paso, de la pasada que menos a la que más, con el texto testigo incluido. «Java» son las zonas `dalvik-*`, con basura incluida.

| Tras | Nativas | Pilas | Java |
|---|---|---|---|
| crear la bóveda | 0 | 0 a 1 | 1 |
| añadir | 0 | 3 a 5 | 25 |
| **bloquear** | **0** | **3 a 5** | 1 |
| **abrir y bloquear sin más** | **0 o 23** | **3 a 6** | 1 |
| abrir | 0 a 46 | 3 a 7 | 25 a 45 |
| buscar | 5 a 31 | 3 a 7 | 32 a 52 |
| abrir la ficha | 19 a 46 | 5 a 9 | 42 a 62 |
| cerrar la ficha | 15 a 42 | 5 a 9 | 31 a 51 |
| copiar | 15 a 40 | 4 a 8 | 31 |
| **bloquear otra vez** | **15 a 39** | **4 a 8** | 8 |

**Abrir deja la bóveda entera en la memoria nativa (R68-1).**

- Tras **abrir y bloquear sin más**, en 5 de 10 pasadas (1, 2, 4, 7 y 10) hay una copia de 23 agujas: las tres entradas, la semilla y la clave del adjunto en Base64.
- **Las 23 están siempre en UTF-16,** como predijo el director. Encaja con el búfer de `String(bytes, UTF_8)` de Android.
- Con el paso «abrir» que va después, son 7 de 10 (también la 5 y la 6).
- En 3 de 10 (1, 6 y 7) sigue ahí tras el último bloqueo.

**Mira 2, bloqueada: roja, 10 de 10.** Tras el último bloqueo:

| Aguja | Dónde | Pasadas |
|---|---|---|
| Clave de los datos | De 3 a 6 copias en las pilas de `DefaultDispatcher` | 10 |
| Clave del adjunto, en bytes | 1 o 2, en esas pilas | 10 |
| Lo nunca mostrado y la clave del adjunto en Base64 | 1 de cada, en `scudo`: es la copia de abrir | 3 |
| KEK y maestra | Ninguna | 0 |

- **El hilo principal** no tiene ninguna copia en su pila, en ningún paso. Se mira al menos 3 s después y tras volver a dibujar: lo que hubiera al acabar cada llamada no se sabe.
- **Lo pintado frente al testigo.** El testigo deja 2 copias nativas, 10 de 10. En siete pasadas ningún campo deja más. En las tres con la copia de abrir, los campos tienen esa de más: 3. La contraseña llega a 4 en la pasada 6, con una en UTF-8 que aparece al copiar; no sé de qué.
- Ninguna copia de lo mostrado está en una pila ni en un bloque vivo del núcleo.

**Mira 3, el volcado de Java con la bóveda bloqueada:**

- **Las cuatro claves** (maestra, KEK, clave de los datos y la del adjunto en bytes): 0, 10 de 10. Exigido desde ahora.
- **Lo nunca mostrado: rojo, 10 de 10.** Una copia de la semilla de la identidad, en Base64.
- De lo demás, que no se juzga, 7 copias: 1 de la contraseña copiada y 6 del último texto pintado.

**Quién sujeta la semilla,** mirado en la primera tanda, en un volcado aparte: las reservas de búferes de `kotlinx.serialization`, `CharArrayPool` y `ByteArrayPool`. Son estáticas y nadie las borra.

### Qué ha cambiado respecto a las diez primeras

- **La frase «no queda ninguna copia nativa» de lo no mostrado era falsa** salvo para el último bloqueo de aquellas pasadas. En la 2, la 3, la 5 y la 10, tras «abrir», había una copia nativa de 23 agujas, 15 de ellas nunca mostradas.
- **Las llamadas a la bóveda van en el hilo principal.** En su pila no se ve ninguna copia, mirada al menos 3 s después y tras volver a dibujar, no al acabar la llamada.
- **El secreto del 2FA de la entrada 1 cuenta como nunca mostrado,** porque solo se pinta su código.
- **La pasada con dos entradas enteras en el volcado de Java no se ha repetido,** 0 de 10. Es lo que miran las 30 pasadas de R68-5, abajo.
- **La KEK,** que salió en las pilas en 2 de 10, no ha salido.
- **El anillo ya no olvida los bloques entre pasos.** Aparecen más copias en «bloques que el núcleo ya soltó»: otro ha escrito en ese sitio después.
- **Los sucesos del asignador** son unos 14 500 por paso, casi todos del propio barrido.

### Lo que no se ha leído

9 588 KiB de `goldfish_address_space`, en todas las pasadas. Ahí no se sabe si hay algo. El resto del límite R-13 está en `nucleo/src/canario.rs`.

### Tres pasadas con el código del repaso (`adbe73b7`)

De 183 a 189 s. Los cinco veredictos exigidos, BIEN en las tres. `bloqueada` y `java`, en rojo como se esperaba.

- La semilla en Base64, 1 copia en el volcado de Java, 3 de 3.
- La copia de abrir, tras abrir y bloquear sin más, en 2 de 3.
- Cada testigo deja 2 copias nativas en UTF-16 tras el último bloqueo.

### R68-5: 30 pasadas sin las reservas de `kotlinx.serialization` (24 y 27-12-2026)

**La propiedad `kotlinx.serialization.json.pool.size` a 0, solo en la variante** (`CANARIO_SIN_RESERVAS=1`). La app de prueba comprueba que la biblioteca ha hecho caso antes de dar el resultado.

| En el volcado de Java, con la bóveda bloqueada | Con reservas | Sin reservas |
|---|---|---|
| Semilla de la identidad, en Base64 | En todas las pasadas | **0 de 30** |
| Las dos entradas enteras | 1 de 23 pasadas (la 6 de la primera tanda) | **0 de 30** |
| Las cuatro claves | 0 | 0 de 30 |

Los seis veredictos que tenían que salir bien, `java` incluido, dan BIEN en las 30. `bloqueada` sigue en rojo: la opción no toca la memoria nativa.

- **La causa de la semilla queda probada:** son esas reservas. Con el APK del cierre y sin la opción vuelve a salir, 1 copia; con ella, 0.
- **La de las dos entradas queda sin explicar y sin repetir** (R76, que retira la regla de R68-5). Si sale 1 de cada 10 veces, no verla en 30 tiene un 4 % de probabilidad. Contando las 23 pasadas con reservas, donde salió una vez, sería un 26 %. La única vez fue con el código anterior a la ronda; con el de después y con reservas, 0 de 14. Por eso el 0 de 30 no demuestra que la opción quite esa copia (revisión de la 3.4, B-2).
- **Lo que queda en ese volcado** son 8 copias que no se juzgan: 7 del adjunto pintado y 1 de la contraseña copiada.
- La propiedad no borra nada: deja los búferes al recolector.

**En la memoria nativa y en las pilas, sin cambios de fondo:**

- La copia de abrir, tras abrir y bloquear sin más: 12 de 30. Tras el último bloqueo: 14 de 30.
- La clave de los datos sigue en las pilas, 30 de 30. La KEK, en 2 (11 y 12). La del adjunto en bytes sale ya tras el primer bloqueo en 1 (30).

**La copia de la contraseña en UTF-8 (R70, B3).** Solo la contraseña de la entrada 1, la que se copia. Siempre en `scudo:primary`, y aparece siempre en el paso «copiar»: en 6 de 30 (6, 13, 18, 23, 26 y 28).

| Pasada | Tras copiar | Tras bloquear otra vez |
|---|---|---|
| 6, 13 y 23 | 1 | 0 |
| 18 | 2, una en un bloque que el núcleo ya soltó | 0 |
| 26 y 28 | 2 | **1** |

**La 18 volvió al director (R76).** Un bloque que el núcleo ya soltó no señala al núcleo, que lo pone a cero antes de soltarlo; lo que haya ahí lo escribió otro después. Un bloque vivo, sí. De esa pasada no se podrá saber el origen, porque no se guardó la memoria. Desde ahora se mira si la copia lleva la cabecera y el final de un `Parcel` de `ClipData`.

**Cómo se hicieron:**

- El mismo APK en las 30 y el mismo emulador. **El contenedor se reinició entre la 19 y la 20.** La 20 que estaba a medias no cuenta y se repitió entera.
- De 277 a 661 s por pasada, frente a los 185 s de siempre: había otras tareas compilando, con una carga de 2,3 a 11,6. El control paró el hilo principal de 2,7 a 11,8 s, y no de 1,5 a 2,5. El recorrido va más despacio, y eso puede cambiar cuántas copias nativas siguen ahí: **sus frecuencias no se comparan con las de las otras tandas.**
- Ese APK es de antes de unir la rama (27-12-2026) y de partir `SinReservas.kt` en funciones para probarlo. Con el APK de después se ha hecho una pasada con la opción y otra sin ella.
- No se ha guardado ningún volcado: ninguna pasada lo pedía.

### R76: la copia del portapapeles (27-12-2026)

Tres pasadas en Android 13, con reservas y con la marca nueva. De 289 a 360 s, con otras tareas compilando. Se paró en la tercera, donde salió una copia real; el tope era 15.

**El control pasa, 3 de 3.** El texto testigo, escrito en un `Parcel` de `ClipData` y vivo, sale con lo que lo rodea. **En las tres cae en un bloque que el núcleo ya soltó,** aunque lo acaba de escribir Android: confirma que esa marca no señala al núcleo.

**La copia real, en la pasada 3.** Es la contraseña de la entrada 1 en UTF-8, en `scudo:primary`:

| Tras | Copias en UTF-8 | Con la cabecera y el final de un `Parcel` |
|---|---|---|
| cerrar la ficha | 0 | |
| copiar | 2 | 2 |
| bloquear otra vez | 1 | 1 |

Se cuentan aparte, y `bloqueada` no las da como fallo. Sigue en rojo por lo de siempre.

Que esta copia venga del portapapeles queda visto. **De las de antes no se sabe,** porque entonces no se miraba lo que las rodea.

### R79: el primer canario en la CI, en Android 13 y 16 (CI #217, `a378aea5`, 27-12-2026)

Una pasada por API, con el APK de hoy y sin la propiedad de las reservas. Los seis veredictos que tenían que salir bien, `portapapeles` incluido, dan BIEN en las dos API. Sin zonas sin leer nuevas.

| | Android 13 | Android 16 |
|---|---|---|
| `java`, en el volcado final | 1 (la semilla, en Base64) | 18 (la clave del adjunto y la semilla en Base64, un 2FA y las entradas 2 y 3 enteras) |
| Copias en Java tras «abrir y bloquear sin más» | 21 | 21 |
| `bloqueada`, tras solo abrir | 10 | 25 |

- **Son dos causas (R79).** La copia nativa, en UTF-16, es la del texto que se lee al abrir (R68-1): la quita la 3.13. La de Java es, muy probablemente, un búfer de `kotlinx.serialization` de cuando la app escribe la bóveda: le falta el principio, pisado por otro JSON. La quita la propiedad de las reservas, no la sesión en Rust.
- **No es cosa de Android 16:** en Android 13 la copia de Java está en el mismo paso y desaparece después, antes del volcado final.
- **El contenedor no vale por la CI:** en él, ese paso da 1 copia en Java, no 21. Las 30 pasadas sin reservas, de más arriba, se hicieron en el contenedor y no demuestran que en la CI no salga.
- **La copia de «1 de cada 10»** pasa de «sin explicar» a «explicación probable, sin probar»: también le faltaba el principio.

### R79: sin reservas en la app, y dos volcados de Java (27-12-2026)

La propiedad está ya en `core/Json.kt`. Tres pasadas seguidas de `canario.sh … 3`, en Android 13, sin KVM y en el contenedor. **Aquí la copia de Java casi no salía ni con reservas: la prueba que cuenta es la de la CI.**

| Volcado de Java | Nunca mostrado y claves | Lo demás, que no se juzga |
|---|---|---|
| Tras abrir y bloquear sin más | 0, 3 de 3 | 0 |
| Al final, con la bóveda bloqueada | 0, 3 de 3 | 8 copias de lo mostrado |

- `java` da BIEN 3 de 3, y también los seis exigidos. `bloqueada` sigue en rojo por la copia nativa de abrir y la clave de los datos en las pilas.
- El volcado de más no cambia lo que se ve después: tras abrir hay de 23 a 46 copias nativas, dentro de lo de otras tandas (de 0 a 46). Sí se leen unos 14 MiB más en cada barrido.
- **Tiempo:** De 302 a 388 s por pasada en el contenedor, con otras tareas compilando. En la CI, sin medir con el volcado de más.

## Tarea 3.6: el formato de la 2.x (R28-5, punto 1)

`git diff --stat v2.0.0 v2.1.2 -- app/src/main/java/app/seguridad/vault` (27-12-2026) da 12 archivos. Los cuatro que escriben la bóveda y la copia, `VaultData.kt`, `Backup.kt`, `Vault.kt` y `Attachments.kt`, no están entre ellos: son idénticos, byte a byte. Entre versiones cambia qué datos puede haber, no cómo se escriben.

Lo que el oráculo de la JVM no ve, R8 y Android escribiendo, lo cubren las copias `apk-2.0.0.sgbak`, `apk-2.1.0.sgbak`, `apk-2.1.1.sgbak` y `apk-2.1.2.sgbak`, hechas por cada APK publicado (`CopiasReales2xTest`; su origen, en `app/src/test/resources/seguridad/README.txt`).

### R81: qué se rompe en Android 13 (27-12-2026)

En Android 13, cambiar el nivel de un `Deflater` ya usado y seguir escribiendo da datos dañados. La 2.x lo hacía en cada copia, antes del primer adjunto. La causa, zlib 1.2.11, está en `barrido-plataforma.md` §2.

**Máquina:** el contenedor (4 núcleos, sin KVM), con emuladores x86_64. Un programa de Java en `app_process64` escribe el ZIP con las mismas llamadas que `writeBackup` y lo lee con otras.

**Qué Android, con un solo adjunto por copia:**

| Android (imagen) | Copias rotas |
|---|---|
| 13 (`default`) | 600 de 600 con 1 000 bytes o más; ninguna con 100. Sin cambiar el nivel, 0 de 720 |
| 13 (`google_apis`) | falla igual |
| 14, 15 y 16 | 0 |

**Qué adjunto, en Android 13 (`default`), 40 copias por caso y un `vault.json` de unos 5,7 KB.** Los adjuntos van en el orden en que se escriben, que es el de su id:

| Tamaños, en bytes | Rotos, por orden | Copias que se leen seguidas |
|---|---|---|
| 4 613 | 40 | 0 |
| 4 613, cinco veces | 40, 0, 0, 0, 0 | 0 |
| 300 000, cinco veces | 40, 0, 0, 0, 0 | 0 |
| 4 613, 100 y 4 613 | 40, 0, 0 | 0 |
| 100 y cuatro de 4 613 | ninguno | 40 |
| 100 y cuatro de 300 000 | ninguno | 40 |
| 100, 100, 4 613 y 4 613 | ninguno | 40 |
| 400 y 4 613 | ninguno | 40 |
| 0, 4 613 y 4 613 | ninguno | 40 |

- **Solo se rompe el primer adjunto,** y ninguno si ese mide 400 bytes o menos.
- **Lo demás se recupera por el directorio central.** Leída seguida, la copia falla al llegar al roto y se pierde también lo que va detrás.
- **El límite no está medido:** con 512 bytes se rompe (`copiaIdaYVuelta`); entre 400 y 512 no se ha mirado.
- **Falta** el caso de 510 bytes delante de dos de 4 613 y el de cinco de 100: la ejecución se cortó por tiempo (`salida 124`). No se repite: la 3.6 bis guarda sin comprimir.

**`copiaIdaYVuelta`, con el código de la app:** en Android 13 y con `setLevel` puesto, 12 de 16 copias rotas, las que llevan primero 512 bytes o más. Sin él, ninguna, en Android 13 y 16 (`default`).

## Tarea 3.6, paso 3: la bóveda abierta, punto de partida (`medidas=boveda3`, 1-1-2027)

**Máquina:** el contenedor x86_64 (4 núcleos), tranquilo, con Java 21.0.13.1 y los intrínsecos de la JVM encendidos. Cada caso, en procesos propios con 256 MiB de montón. En frío, 20 procesos nuevos; en caliente, 20 muestras tras 3 s. Todo son medianas, **v2.1.2 / hoy**, en ms si no se dice otra cosa. Es la JVM, no ART.

| Qué | 100 entradas | 1 000 | 10 000 |
|---|---|---|---|
| en frío, abrir | 228,09 / 60,83 | 279,58 / 97,38 | 393,48 / 180,28 |
| en frío, guardar | 16,19 / 34,01 | 38,70 / 54,20 | 165,39 / 118,54 |
| en frío, ordenar, con el índice de la primera búsqueda | 59,85 / 68,59 | 130,88 / 123,22 | 328,37 / 342,71 |
| en frío, buscar | 2,53 / 2,52 | 5,74 / 7,04 | 86,07 / 49,70 |
| en caliente, abrir | 0,29 / 0,26 | 6,17 / 2,10 | 59,85 / 22,40 |
| en caliente, guardar | 0,23 / 0,25 | 2,00 / 2,04 | 64,60 / 28,14 |
| en caliente, ordenar, con el índice de la primera búsqueda | 1,04 / 1,06 | 8,83 / 8,80 | 117,66 / 115,33 |
| en caliente, buscar | 0,12 / 0,13 | 1,08 / 1,11 | 10,55 / 10,77 |
| en frío, todo seguido, el pico del montón de Java, con su basura, MiB | 41,6 / 20,8 | 67,8 / 43,7 | 97,5 / 84,1 |
| en frío, todo seguido, la memoria residente máxima, Java y nativa, MiB | 101,4 / 73,7 | 138,7 / 104,5 | 198,1 / 183,5 |
| montón mínimo para todo seguido, MiB | 13 / 3 | 15 / 7 | 55 / 55 |

**Con 24 MiB de entradas (33,5 MB en el disco) ninguna de las dos cabe en 256 MiB.** Abren, pero guardar da `OutOfMemoryError`; no es un tope de tiempo, porque la medida no lo tiene. El montón mínimo para abrir, guardar, ordenar y buscar seguido es de **475 MiB en la v2.1.2 y de 375 MiB hoy**. Con 1 MiB menos, las dos fallan al guardar. No hay tiempos de este tamaño: la referencia de 256 MiB no se cambia.

En arm64, sin medir.
