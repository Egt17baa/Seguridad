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

`git diff --stat v2.0.0 v2.1.2 -- app/src/main/java/app/seguridad/vault` (27-12-2026) da 12 archivos. Los cuatro que escriben la bóveda y la copia, `VaultData.kt`, `Backup.kt`, `Vault.kt` y `Attachments.kt`, no están entre ellos: son idénticos, byte a byte.

Esos cuatro usan código de `core` y de `crypto`, así que se mira también (1-1-2027): `git diff --stat v2.0.0 v2.1.2 -- app/src/main/java/app/seguridad/core app/src/main/java/app/seguridad/crypto` da 6 archivos. En `Crypto.kt`, `KdfLock.kt`, `FileCrypto.kt` y `Generator.kt` solo cambian comentarios. `AtomicFile.kt` borra el archivo temporal si la escritura falla; lo que escribe es lo mismo. `FileMessage.kt` es de los archivos para un contacto, no de la bóveda ni de la copia. El JSON (`appJson`) no cambia. Entre versiones cambia qué datos puede haber, no cómo se escriben.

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

**Máquina:** el contenedor x86_64 (4 núcleos), con Java 21.0.13.1 y los intrínsecos de la JVM encendidos (`env -u _JAVA_OPTIONS`). Cada caso, en procesos propios con 256 MiB de montón. En frío, 20 procesos nuevos; en caliente, 20 muestras tras 3 s. En ms si no se dice otra cosa: **mediana (de menos a más; percentil 95)**. Es la JVM, no ART.

**Segunda medida, 1-1-2027, que sustituye a la primera** (revisión de la 3.6, M-1 y B-6):
- **El AES de la JVM se calienta antes en los dos lados** en las filas «en caliente», como en las demás secciones. En la primera medida no se hacía, y la 2.1.2 salía más lenta de lo que es.
- **La 2.1.2 ya no carga la `.so`,** que no lleva. Hoy la carga antes de empezar a contar, como hace la app al arrancar: «en frío, abrir» no la incluye (la mide la sección `carga`), y el de la 2.1.2 sí incluye el arranque de su criptografía de Java.
- **Sin ruido:** ninguna fila salió «CON RUIDO», y en las muestras de cada 10 s no hubo ningún otro proceso por encima del 15 % de un procesador. Una pasada anterior, a la vez que otro agente compilaba Rust, salió con ruido en todas las filas en frío y en dos en caliente con 10 000, y no se usa.

**100 entradas**

| Qué | v2.1.2 | Hoy | Hoy / v2.1.2 |
|---|---|---|---|
| en frío, abrir | 240,86 (228,13 a 248,46; 247,80) | 63,08 (60,73 a 65,33; 65,11) | 0,26 |
| en frío, guardar | 16,76 (16,12 a 17,83; 17,58) | 35,22 (33,74 a 37,00; 36,63) | 2,10 |
| en frío, ordenar, con el índice de la primera búsqueda | 61,64 (58,56 a 68,64; 65,38) | 69,65 (65,75 a 71,99; 71,47) | 1,13 |
| en frío, buscar | 2,76 (2,52 a 5,19; 3,82) | 2,43 (2,17 a 2,76; 2,68) | 0,88 |
| en caliente, abrir | 0,33 (0,30 a 0,40; 0,38) | 0,30 (0,26 a 0,36; 0,34) | 0,92 |
| en caliente, guardar | 0,22 (0,20 a 0,29; 0,26) | 0,26 (0,23 a 0,31; 0,31) | 1,21 |
| en caliente, ordenar, con el índice de la primera búsqueda | 1,06 (1,00 a 1,15; 1,14) | 1,07 (1,02 a 1,27; 1,13) | 1,01 |
| en caliente, buscar | 0,12 (0,05 a 0,21; 0,20) | 0,13 (0,05 a 0,18; 0,18) | 1,07 |
| el pico del montón de Java, con su basura, MiB | 41,6 (41,6 a 41,6) | 20,9 (20,9 a 20,9) | 0,50 |
| la memoria residente máxima, Java y nativa, MiB | 100,0 (97,2 a 101,5) | 73,6 (73,1 a 74,1) | 0,74 |
| montón mínimo para todo seguido, MiB | 13 | 3 | 0,23 |

**1 000 entradas**

| Qué | v2.1.2 | Hoy | Hoy / v2.1.2 |
|---|---|---|---|
| en frío, abrir | 288,87 (262,79 a 301,07; 298,08) | 102,38 (96,08 a 107,68; 106,37) | 0,35 |
| en frío, guardar | 42,02 (36,65 a 53,62; 49,02) | 55,62 (49,71 a 60,55; 60,26) | 1,32 |
| en frío, ordenar, con el índice de la primera búsqueda | 135,20 (130,12 a 148,44; 140,66) | 125,13 (118,88 a 130,87; 128,93) | 0,93 |
| en frío, buscar | 6,15 (5,15 a 6,70; 6,70) | 7,37 (6,62 a 8,32; 8,24) | 1,20 |
| en caliente, abrir | 2,14 (1,95 a 2,33; 2,23) | 2,35 (2,24 a 2,60; 2,50) | 1,10 |
| en caliente, guardar | 2,02 (1,87 a 2,21; 2,11) | 2,47 (2,33 a 2,85; 2,75) | 1,23 |
| en caliente, ordenar, con el índice de la primera búsqueda | 9,09 (8,55 a 12,49; 10,96) | 8,89 (8,53 a 9,01; 9,00) | 0,98 |
| en caliente, buscar | 1,16 (0,60 a 1,94; 1,87) | 1,12 (0,62 a 1,97; 1,94) | 0,97 |
| el pico del montón de Java, con su basura, MiB | 67,8 (67,7 a 67,8) | 42,7 (42,7 a 43,8) | 0,63 |
| la memoria residente máxima, Java y nativa, MiB | 138,0 (134,3 a 143,4) | 104,2 (101,8 a 105,6) | 0,76 |
| montón mínimo para todo seguido, MiB | 15 | 7 | 0,47 |

**10 000 entradas**

| Qué | v2.1.2 | Hoy | Hoy / v2.1.2 |
|---|---|---|---|
| en frío, abrir | 409,70 (397,59 a 452,79; 420,94) | 192,72 (179,30 a 269,56; 228,69) | 0,47 |
| en frío, guardar | 159,69 (145,83 a 217,02; 183,77) | 126,86 (118,75 a 179,56; 144,82) | 0,79 |
| en frío, ordenar, con el índice de la primera búsqueda | 339,55 (328,18 a 363,19; 351,38) | 373,20 (356,72 a 472,44; 388,98) | 1,10 |
| en frío, buscar | 100,73 (67,45 a 120,31; 119,56) | 64,48 (37,60 a 79,26; 75,66) | 0,64 |
| en caliente, abrir | 23,58 (22,80 a 32,35; 24,91) | 23,58 (22,48 a 25,21; 24,68) | 1,00 |
| en caliente, guardar | 29,16 (27,31 a 33,10; 30,32) | 29,65 (28,24 a 31,14; 30,66) | 1,02 |
| en caliente, ordenar, con el índice de la primera búsqueda | 124,97 (119,94 a 130,85; 129,00) | 122,74 (119,51 a 125,40; 124,99) | 0,98 |
| en caliente, buscar | 11,18 (4,63 a 23,53; 23,16) | 11,10 (4,59 a 26,81; 25,10) | 0,99 |
| el pico del montón de Java, con su basura, MiB | 97,5 (97,3 a 97,6) | 92,4 (84,0 a 92,5) | 0,95 |
| la memoria residente máxima, Java y nativa, MiB | 191,3 (187,0 a 193,1) | 185,4 (177,7 a 194,7) | 0,97 |
| montón mínimo para todo seguido, MiB | 55 | 55 | 1,00 |

**Lo que cambia frente a la primera medida** (v2.1.2 / hoy, medianas en caliente, en ms). Las demás filas en caliente siguen igual, salvo lo que varía de una pasada a otra:

| Qué | Primera | Segunda |
|---|---|---|
| abrir, 1 000 | 6,17 / 2,10 (0,34) | 2,14 / 2,35 (1,10) |
| guardar, 1 000 | 2,00 / 2,04 (1,02) | 2,02 / 2,47 (1,23) |
| abrir, 10 000 | 59,85 / 22,40 (0,37) | 23,58 / 23,58 (1,00) |
| guardar, 10 000 | 64,60 / 28,14 (0,44) | 29,16 / 29,65 (1,02) |

**En caliente, hoy no es más rápida que la 2.1.2 al abrir ni al guardar:** la ventaja de la primera medida era el AES frío. En frío sí abre antes. En frío también guarda más despacio: 2,10 con 100 entradas y 1,32 con 1 000. Con 1 000 entradas en caliente, hoy tarda 0,2 ms más en abrir y 0,45 ms más en guardar. Pero el lado de hoy, que cifra en Rust, también sube entre las dos medidas: al abrir, de 2,10 a 2,35, y al guardar, de 2,04 a 2,47.

**¿Es el calentamiento?** Una tercera medida, sin ruido, calentó solo el lado de la 2.1.2 (medianas en caliente, en ms; no sustituye a la tabla):

| Qué | v2.1.2 / hoy |
|---|---|
| abrir, 1 000 | 2,37 / 2,19 (0,92) |
| guardar, 1 000 | 2,07 / 2,36 (1,14) |
| abrir, 10 000 | 21,93 / 23,33 (1,06) |
| guardar, 10 000 | 29,60 / 29,49 (1,00) |
| ordenar, 10 000 | 118,79 / 149,79 (1,26) |

No lo explica: sin calentar, hoy no vuelve a 2,10 ni a 2,04. Lo que se ve es que la relación cambia de una pasada a otra sin tocar el código medido: abrir 1 000, de 1,10 a 0,92, y ordenar 10 000, de 0,98 a 1,26. Las 20 muestras en caliente de cada lado salen de un solo proceso, y eso no mide lo que cambia entre procesos. **Con una sola pasada, una relación de 1,10 no distingue una regresión de esa variación.** Guardar 1 000 ha salido siempre más lento hoy (1,02, 1,23 y 1,14).

**Con 24 MiB de entradas (33,5 MB en el disco) ninguna de las dos cabe en 256 MiB.** Abren, pero guardar da `OutOfMemoryError`; no es un tope de tiempo, porque la medida no lo tiene. El montón mínimo para abrir, guardar, ordenar y buscar seguido es de **475 MiB en la v2.1.2 y de 375 MiB hoy**, como en la primera. Con 1 MiB menos, las dos fallan al guardar. No hay tiempos de este tamaño: la referencia de 256 MiB no se cambia.

**«boveda3» en arm64:** medido en la CI #229 con el método anterior; está más abajo, en el paso 4.

## Tarea 3.6, paso 4: `boveda3` con el método de R94 (1-1-2027)

**Qué cambia (R94-4, R94-5 y R94-7):**
- **En caliente, cinco procesos por lado, por turnos,** de 10 muestras cada uno. La cifra de un lado es la mediana de sus cinco medianas. Un proceso con ruido se repite, hasta 10 por lado.
- **Un límite cuenta si se pasa en dos medidas.** En `bloqueo`, cuyos dos lados son dos programas distintos, la segunda medida se lanza a mano.
- **Con 24 MiB, los tiempos se miden con 1 GiB de montón en los dos lados.** Los demás tamaños siguen con 256 MiB.
- **La memoria residente se da con el montón mínimo de cada lado,** de un solo proceso: el último que cabe al buscarlo.

**Máquina:** el contenedor x86_64 (4 núcleos), con Java 21.0.13.1 y los intrínsecos de la JVM encendidos. Es la JVM, no ART.

**Dos pasadas seguidas:**

| | Primera | Segunda |
|---|---|---|
| Carga al empezar (1, 5 y 15 min) | 0,32, 1,21 y 1,30 | 0,44, 0,99 y 1,21 |
| Carga al acabar | 1,37, 1,28 y 1,32 | 2,22, 1,67 y 1,51 |
| Carga de 1 min durante la pasada, mediana y máxima | 1,28 y 1,90 | 1,54 y 2,26 |
| Otros procesos por encima del 15 % de un procesador, mirando cada 10 s | Ninguno | Ninguno |
| Filas «CON RUIDO» | Ninguna | Ninguna |
| Segundas medidas por pasarse de un límite | Ninguna | Ninguna |
| Lo que tarda la orden entera | 16 min 5 s | 16 min 53 s |

La segunda fue más lenta en los dos lados en casi todas las filas en caliente, sin que se viera otro proceso. No sé por qué.

### Comprobación del método: cumple con cinco procesos

La relación hoy / v2.1.2 no puede cambiar más de 0,10 entre las dos pasadas con 10 000 entradas y con 24 MiB. Calculado con las medianas de las tablas de abajo:

| Qué | Primera | Segunda | Cambio |
|---|---|---|---|
| abrir, 10 000 entradas | 1,091 | 1,038 | 0,052 |
| guardar, 10 000 entradas | 1,061 | 1,073 | 0,012 |
| ordenar, con el índice de la primera búsqueda, 10 000 entradas | 0,990 | 1,034 | 0,044 |
| buscar, 10 000 entradas | 1,003 | 0,965 | 0,038 |
| abrir, 24 MiB | 1,118 | 1,021 | 0,097 |
| guardar, 24 MiB | 1,038 | 1,090 | 0,052 |
| ordenar, con el índice de la primera búsqueda, 24 MiB | 0,987 | 0,951 | 0,036 |
| buscar, 24 MiB | 0,977 | 1,037 | 0,060 |

**Abrir 24 MiB cumple por muy poco:** 0,097 de 0,10.

### En caliente

En ms: **mediana de las medianas (la menor a la mayor; percentil 95 de las 50 muestras)**. La diferencia es hoy menos v2.1.2.

**100 entradas**

| Qué | Pasada | v2.1.2 | Hoy | Hoy / v2.1.2 | Diferencia |
|---|---|---|---|---|---|
| abrir | 1.ª | 0,30 (0,29 a 0,34; 0,38) | 0,30 (0,29 a 0,33; 0,38) | 0,99 | −0,00 |
| abrir | 2.ª | 0,33 (0,30 a 0,38; 0,50) | 0,34 (0,30 a 0,40; 0,45) | 1,02 | +0,01 |
| guardar | 1.ª | 0,20 (0,20 a 0,23; 0,26) | 0,23 (0,20 a 0,25; 0,30) | 1,15 | +0,03 |
| guardar | 2.ª | 0,27 (0,23 a 0,31; 0,34) | 0,28 (0,24 a 0,36; 0,40) | 1,04 | +0,01 |
| ordenar, con el índice de la primera búsqueda | 1.ª | 1,03 (1,01 a 1,06; 1,19) | 1,05 (0,99 a 1,11; 1,20) | 1,02 | +0,02 |
| ordenar, con el índice de la primera búsqueda | 2.ª | 1,15 (1,07 a 1,27; 1,50) | 1,14 (1,07 a 1,20; 1,41) | 0,99 | −0,01 |
| buscar | 1.ª | 0,12 (0,11 a 0,15; 0,19) | 0,12 (0,12 a 0,15; 0,19) | 1,05 | +0,01 |
| buscar | 2.ª | 0,15 (0,13 a 0,16; 0,24) | 0,14 (0,13 a 0,17; 0,22) | 0,98 | −0,00 |

**1 000 entradas**

| Qué | Pasada | v2.1.2 | Hoy | Hoy / v2.1.2 | Diferencia |
|---|---|---|---|---|---|
| abrir | 1.ª | 2,10 (2,03 a 2,19; 2,26) | 2,22 (2,17 a 2,34; 2,65) | 1,06 | +0,12 |
| abrir | 2.ª | 2,37 (2,30 a 2,78; 3,50) | 2,40 (2,40 a 2,91; 3,42) | 1,01 | +0,04 |
| guardar | 1.ª | 1,68 (1,60 a 1,83; 1,96) | 1,98 (1,87 a 2,01; 2,11) | 1,18 | +0,30 |
| guardar | 2.ª | 2,14 (1,89 a 2,54; 2,93) | 2,47 (2,27 a 2,97; 3,38) | 1,15 | +0,32 |
| ordenar, con el índice de la primera búsqueda | 1.ª | 8,64 (8,29 a 9,16; 11,88) | 8,83 (8,47 a 9,23; 9,71) | 1,02 | +0,18 |
| ordenar, con el índice de la primera búsqueda | 2.ª | 9,78 (9,34 a 12,28; 13,33) | 9,74 (9,39 a 11,24; 12,78) | 1,00 | −0,04 |
| buscar | 1.ª | 1,14 (1,10 a 1,25; 1,95) | 1,06 (0,97 a 1,31; 1,84) | 0,93 | −0,08 |
| buscar | 2.ª | 1,26 (1,14 a 1,46; 2,51) | 1,32 (1,11 a 1,36; 2,04) | 1,05 | +0,06 |

**10 000 entradas**

| Qué | Pasada | v2.1.2 | Hoy | Hoy / v2.1.2 | Diferencia |
|---|---|---|---|---|---|
| abrir | 1.ª | 18,70 (17,63 a 22,13; 22,75) | 20,40 (19,48 a 22,14; 28,10) | 1,09 | +1,70 |
| abrir | 2.ª | 22,62 (20,72 a 25,37; 33,19) | 23,49 (22,60 a 33,43; 34,28) | 1,04 | +0,87 |
| guardar | 1.ª | 20,87 (19,54 a 22,66; 24,43) | 22,15 (21,82 a 22,61; 23,29) | 1,06 | +1,28 |
| guardar | 2.ª | 26,22 (23,00 a 29,39; 35,65) | 28,13 (26,18 a 31,57; 35,92) | 1,07 | +1,91 |
| ordenar, con el índice de la primera búsqueda | 1.ª | 107,27 (103,41 a 112,93; 117,07) | 106,20 (105,08 a 110,29; 115,26) | 0,99 | −1,07 |
| ordenar, con el índice de la primera búsqueda | 2.ª | 124,94 (115,23 a 128,87; 144,89) | 129,15 (117,13 a 142,71; 155,13) | 1,03 | +4,21 |
| buscar | 1.ª | 10,97 (10,72 a 11,12; 23,43) | 11,00 (10,60 a 11,04; 23,76) | 1,00 | +0,03 |
| buscar | 2.ª | 12,20 (11,36 a 12,66; 32,83) | 11,77 (11,24 a 12,92; 28,00) | 0,96 | −0,44 |

**24 MiB**

| Qué | Pasada | v2.1.2 | Hoy | Hoy / v2.1.2 | Diferencia |
|---|---|---|---|---|---|
| abrir | 1.ª | 119,70 (110,01 a 133,07; 134,22) | 133,77 (126,36 a 146,64; 152,55) | 1,12 | +14,07 |
| abrir | 2.ª | 141,13 (122,42 a 161,41; 170,26) | 144,04 (137,71 a 146,18; 164,58) | 1,02 | +2,90 |
| guardar | 1.ª | 207,83 (189,23 a 230,65; 321,39) | 215,65 (207,66 a 251,97; 333,90) | 1,04 | +7,83 |
| guardar | 2.ª | 243,45 (221,44 a 273,19; 381,80) | 265,35 (231,43 a 276,52; 348,70) | 1,09 | +21,90 |
| ordenar, con el índice de la primera búsqueda | 1.ª | 16,49 (15,96 a 16,73; 17,95) | 16,27 (15,76 a 17,07; 18,54) | 0,99 | −0,22 |
| ordenar, con el índice de la primera búsqueda | 2.ª | 18,35 (16,66 a 19,85; 22,71) | 17,45 (16,94 a 22,11; 29,58) | 0,95 | −0,91 |
| buscar | 1.ª | 1,32 (1,23 a 1,34; 1,86) | 1,29 (1,25 a 1,54; 1,77) | 0,98 | −0,03 |
| buscar | 2.ª | 1,35 (1,30 a 1,64; 2,23) | 1,40 (1,25 a 1,60; 2,16) | 1,03 | +0,04 |

**Todos los límites se cumplen en las dos pasadas:** 1,10 o como mucho 1 ms más con 1 000 y 10 000 entradas (abrir, guardar y primera búsqueda), y 1,25 con 24 MiB (abrir y guardar, la operación entera). «Buscar» y las 100 entradas no tienen límite. Guardar 1 000 pasa de 1,10 en las dos, pero son 0,30 y 0,32 ms.

### Montón mínimo y memoria residente máxima con ese montón, en MiB

| Tamaño | Pasada | v2.1.2, montón | v2.1.2, residente | Hoy, montón | Hoy, residente |
|---|---|---|---|---|---|
| 100 entradas | 1.ª | 13 | 77,9 | 3 | 61,2 |
| 100 entradas | 2.ª | 13 | 76,7 | 3 | 61,2 |
| 1 000 entradas | 1.ª | 15 | 83,9 | 7 | 73,3 |
| 1 000 entradas | 2.ª | 15 | 90,0 | 7 | 72,9 |
| 10 000 entradas | 1.ª | 55 | 140,0 | 55 | 138,4 |
| 10 000 entradas | 2.ª | 55 | 141,5 | 55 | 140,2 |
| 24 MiB | 1.ª | 475 | 499,1 | 375 | 450,1 |
| 24 MiB | 2.ª | 475 | 495,9 | 375 | 449,4 |

Con 24 MiB, hoy necesita menos que la 2.1.2 en las dos cuentas.

### En frío (se apunta; manda el caliente)

Mediana de 20 procesos, en ms, v2.1.2 / hoy (relación):

| Qué | Primera | Segunda |
|---|---|---|
| abrir, 100 entradas | 233,84 / 64,27 (0,27) | 258,06 / 69,80 (0,27) |
| guardar, 100 entradas | 16,50 / 35,31 (2,14) | 17,82 / 38,12 (2,14) |
| ordenar, con el índice de la primera búsqueda, 100 entradas | 59,54 / 69,52 (1,17) | 68,92 / 73,30 (1,06) |
| buscar, 100 entradas | 2,62 / 2,64 (1,01) | 2,79 / 2,53 (0,91) |
| abrir, 1 000 entradas | 282,10 / 98,62 (0,35) | 315,96 / 110,29 (0,35) |
| guardar, 1 000 entradas | 43,08 / 53,78 (1,25) | 46,67 / 60,43 (1,29) |
| ordenar, con el índice de la primera búsqueda, 1 000 entradas | 130,84 / 122,56 (0,94) | 151,47 / 139,42 (0,92) |
| buscar, 1 000 entradas | 5,92 / 7,08 (1,20) | 7,08 / 7,86 (1,11) |
| abrir, 10 000 entradas | 401,45 / 185,83 (0,46) | 416,40 / 191,73 (0,46) |
| guardar, 10 000 entradas | 148,37 / 119,08 (0,80) | 169,98 / 125,70 (0,74) |
| ordenar, con el índice de la primera búsqueda, 10 000 entradas | 330,64 / 349,51 (1,06) | 341,08 / 370,64 (1,09) |
| buscar, 10 000 entradas | 94,06 / 57,03 (0,61) | 93,48 / 48,97 (0,52) |
| abrir, 24 MiB | 856,27 / 352,04 (0,41) | 979,65 / 430,89 (0,44) |
| guardar, 24 MiB | 718,64 / 381,18 (0,53) | 824,90 / 466,76 (0,57) |
| ordenar, con el índice de la primera búsqueda, 24 MiB | 104,29 / 121,36 (1,16) | 119,49 / 148,89 (1,25) |
| buscar, 24 MiB | 10,45 / 9,59 (0,92) | 11,46 / 11,54 (1,01) |

### arm64, con el método anterior (CI #229, `a8e69129`, 1-1-2027)

**No comprueba los límites de R94.** Es el código de antes de este paso: en caliente, un solo proceso por lado con 20 muestras. Es un servidor arm64 con una JVM, no un móvil. En ms si no se dice otra cosa: mediana (de menos a más; percentil 95).

**100 entradas**

| Qué | v2.1.2 | Hoy | Hoy / v2.1.2 |
|---|---|---|---|
| en frío, abrir | 253,89 (244,03 a 270,80; 261,31) | 76,01 (70,69 a 78,78; 78,76) | 0,30 |
| en frío, guardar | 19,99 (18,97 a 23,04; 20,81) | 39,07 (36,72 a 41,92; 41,15) | 1,95 |
| en frío, ordenar, con el índice de la primera búsqueda | 65,73 (62,55 a 69,41; 68,86) | 74,62 (68,99 a 80,60; 79,04) | 1,14 |
| en frío, buscar | 2,69 (2,48 a 3,10; 2,98) | 2,84 (2,68 a 3,91; 3,26) | 1,05 |
| en caliente, abrir | 0,46 (0,34 a 0,51; 0,51) | 0,45 (0,33 a 0,50; 0,48) | 0,97 |
| en caliente, guardar | 0,21 (0,20 a 0,25; 0,25) | 0,23 (0,22 a 0,27; 0,26) | 1,06 |
| en caliente, ordenar, con el índice de la primera búsqueda | 1,36 (1,07 a 1,41; 1,39) | 1,32 (1,01 a 1,34; 1,33) | 0,97 |
| en caliente, buscar | 0,12 (0,06 a 0,18; 0,17) | 0,12 (0,06 a 0,19; 0,16) | 0,98 |
| el pico del montón de Java, con su basura, MiB | 41,4 (41,4 a 41,4) | 22,3 (22,3 a 22,3) | 0,54 |
| la memoria residente máxima, Java y nativa, MiB | 97,9 (96,0 a 99,1) | 72,0 (71,6 a 72,3) | 0,74 |
| montón mínimo para todo seguido, MiB | 13 | 3 | 0,23 |

**1 000 entradas**

| Qué | v2.1.2 | Hoy | Hoy / v2.1.2 |
|---|---|---|---|
| en frío, abrir | 300,34 (286,47 a 307,62; 306,28) | 118,29 (109,97 a 122,69; 121,80) | 0,39 |
| en frío, guardar | 44,43 (41,93 a 49,38; 47,04) | 59,77 (54,85 a 73,83; 73,26) | 1,35 |
| en frío, ordenar, con el índice de la primera búsqueda | 124,18 (118,49 a 127,58; 126,88) | 134,93 (126,90 a 139,89; 137,35) | 1,09 |
| en frío, buscar | 6,46 (5,75 a 11,99; 7,98) | 6,63 (6,06 a 8,36; 7,68) | 1,03 |
| en caliente, abrir | 3,08 (2,34 a 3,12; 3,12) | 3,20 (2,43 a 3,24; 3,23) | 1,04 |
| en caliente, guardar | 1,68 (1,65 a 1,73; 1,72) | 1,87 (1,81 a 1,92; 1,90) | 1,11 |
| en caliente, ordenar, con el índice de la primera búsqueda | 9,69 (9,19 a 9,98; 9,82) | 9,38 (8,88 a 9,53; 9,51) | 0,97 |
| en caliente, buscar | 1,08 (0,46 a 1,90; 1,79) | 1,18 (0,44 a 1,88; 1,86) | 1,10 |
| el pico del montón de Java, con su basura, MiB | 64,4 (64,4 a 65,7) | 44,9 (43,6 a 45,0) | 0,70 |
| la memoria residente máxima, Java y nativa, MiB | 127,5 (125,3 a 130,3) | 102,3 (101,1 a 107,1) | 0,80 |
| montón mínimo para todo seguido, MiB | 15 | 7 | 0,47 |

**10 000 entradas**

| Qué | v2.1.2 | Hoy | Hoy / v2.1.2 |
|---|---|---|---|
| en frío, abrir | 416,03 (402,70 a 433,58; 426,88) | 191,35 (182,28 a 204,20; 196,88) | 0,46 |
| en frío, guardar | 143,24 (125,30 a 155,54; 153,89) | 139,65 (128,04 a 145,65; 144,59) | 0,97 |
| en frío, ordenar, con el índice de la primera búsqueda | 385,66 (368,26 a 404,86; 404,24) | 369,25 (358,23 a 388,17; 379,85) | 0,96 |
| en frío, buscar | 60,33 (56,95 a 70,87; 66,00) | 103,71 (58,49 a 123,64; 115,59) | 1,72 |
| en caliente, abrir | 22,33 (22,21 a 22,74; 22,72) | 24,00 (22,58 a 25,17; 24,88) | 1,07 |
| en caliente, guardar | 18,85 (18,45 a 19,36; 19,35) | 18,98 (18,74 a 19,20; 19,14) | 1,01 |
| en caliente, ordenar, con el índice de la primera búsqueda | 130,72 (127,98 a 134,97; 134,26) | 132,15 (126,57 a 136,79; 136,50) | 1,01 |
| en caliente, buscar | 12,60 (5,68 a 34,07; 30,55) | 10,32 (4,72 a 30,66; 28,76) | 0,82 |
| el pico del montón de Java, con su basura, MiB | 101,3 (99,5 a 103,1) | 113,0 (91,1 a 113,3) | 1,12 |
| la memoria residente máxima, Java y nativa, MiB | 193,7 (189,6 a 199,6) | 198,9 (174,4 a 204,3) | 1,03 |
| montón mínimo para todo seguido, MiB | 55 | 55 | 1,00 |

**24 MiB:** no cabe en 256 MiB en ninguno de los dos lados. El montón mínimo es de 383 MiB en la v2.1.2 y de 375 MiB hoy. Con 1 GiB, desde este paso, habrá tiempos.

**En frío, hoy sale más lento** al guardar con 100 entradas (1,95) y con 1 000 (1,35), y al buscar con 10 000 (1,72). No son límites y no se busca la causa (R94-6).

### Si cabe en los 150 minutos de `medidas-arm64`

- **Medido:** en la CI #229 el trabajo entero tardó 34 minutos, y `boveda3`, 4 min 20 s de ellos. En x86_64, con el método nuevo, `boveda3` tarda de 16 a 17 minutos.
- **Calculado, sin medir en arm64:** si allí tarda lo mismo que aquí, el trabajo pasa a unos 47 minutos. Si además se repitiera entera, unos 64. Queda lejos de los 120 minutos a partir de los que R94-8 quita las 100 entradas.
