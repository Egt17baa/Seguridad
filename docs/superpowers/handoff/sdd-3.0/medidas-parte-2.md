# Clavero 3.0, parte 2: medidas

## Tarea 2.5: `.sgenc`, un registro por llamada (23-12-2026)

Sobre `b43f74f8`, en el contenedor de la nube: linux-x86_64, 4 CPU. **No es un móvil, y arm64 está sin medir:** lo hace `medidas-arm64`, a mano. Las de los archivos para un contacto se harán con la 2.12.

| # | Criterio | Resultado en x86_64 | |
|---|---|---|---|
| V1 | Como mucho 1,10 veces el cierre de la parte 1 | De 0,56 a 0,98 veces en los doce casos | Pasa |
| V2 | AES-256, como mucho 1,5 veces la `v2.1.2`; cifra apuntada, no puerta (R23-3) | Al cifrar, mediana 1,02 (de 0,85 a 1,17); al abrir, **1,35 (de 1,18 a 1,57)** | Las dos medianas, por debajo de 1,5; una pareja de diez lo pasa al abrir |
| V3 | Pico nativo del flujo de 1 MiB o menos, igual con 1 MB que con 1 GB | 70 042 bytes con los dos (AES y ChaCha20); la Cascada, 78 970 | Pasa |
| V4 | Montón mínimo de Java, como mucho 1 MiB más que en la parte 1 | 5 MiB antes y ahora (13 en la `v2.1.2`) | Pasa |

### Cómo se midió

- Con el turno de Gradle cogido y lo ajeno parado: carga de 4 y bajando al empezar, 1,1 al acabar. Cada 15 segundos se apuntó lo que gastaban los demás procesos.
- **Una interrupción.** Entre las 11:51:00 y las 11:51:45, más o menos, corrieron una compilación y unos tests de otro árbol. Tocó el final de V1 (la Cascada, que acabó a las 11:51:30) y el principio de V3, que mide memoria y no tiempo. V2 había acabado a las 11:43 y V4 empezó a las 11:52. No se ha repetido: la Cascada queda lejos del límite.
- Todo es tiempo de reloj.
- El programa que turnó los procesos era de usar y tirar, y no está en el repositorio. Lo más parecido es `./gradlew -p jvm-check medidas -Pmedidas=archivo`, en los dos árboles.

### V2: diez parejas de procesos

Cada pareja son dos procesos nuevos, la `v2.1.2` y el de ahora, uno detrás de otro y alternando cuál va primero. De cada uno se toma la mediana de 15 muestras de 50 MB, después de 6 de calentamiento.

| Pareja | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 | 9 | 10 |
|---|---|---|---|---|---|---|---|---|---|---|
| Cifrar | 0,85 | 1,07 | 1,17 | 0,97 | 0,95 | 1,02 | 1,01 | 1,02 | 1,03 | 1,00 |
| Abrir | 1,30 | 1,44 | 1,36 | 1,57 | 1,26 | 1,31 | 1,37 | 1,43 | 1,18 | 1,34 |

### V1: velocidad

Milisegundos por 100 MB: mediana y, entre paréntesis, el mínimo de 15 muestras. Cada muestra es de 50 MB, y las cifras están multiplicadas por dos. Los tres procesos se turnan muestra a muestra. «Antes» es el código de `72fe130a`, que para los archivos es el del cierre de la parte 1.

| Cifrado | | `v2.1.2` | Antes | Ahora | Ahora / antes | Ahora / `v2.1.2` |
|---|---|---|---|---|---|---|
| AES-256 | cifrar | 150 (141) | 281 (268) | 157 (153) | 0,56 | 1,05 |
|  | abrir | 118 (114) | 258 (250) | 160 (156) | 0,62 | 1,35 |
| ChaCha20 | cifrar | 727 (700) | 362 (321) | 209 (202) | 0,58 | 0,29 |
|  | abrir | 691 (644) | 304 (287) | 206 (199) | 0,68 | 0,30 |
| Twofish-256 | cifrar | 1 560 (1 495) | 1 017 (986) | 757 (738) | 0,74 | 0,49 |
|  | abrir | 1 581 (1 473) | 1 004 (966) | 761 (748) | 0,76 | 0,48 |
| Serpent-256 | cifrar | 2 363 (2 240) | 1 671 (1 619) | 1 533 (1 505) | 0,92 | 0,65 |
|  | abrir | 2 224 (2 197) | 1 606 (1 592) | 1 512 (1 496) | 0,94 | 0,68 |
| Camellia-256 | cifrar | 1 966 (1 912) | 1 593 (1 551) | 1 557 (1 429) | 0,98 | 0,79 |
|  | abrir | 1 896 (1 861) | 1 556 (1 523) | 1 465 (1 431) | 0,94 | 0,77 |
| **Cascada** | cifrar | 4 848 (4 014) | 2 622 (2 435) | 2 373 (2 153) | 0,90 | 0,49 |
|  | abrir | 4 975 (4 093) | 2 599 (2 385) | 2 279 (2 154) | 0,88 | 0,46 |

No se comparan con las cifras de `6bac3599` (cuatro registros): aquellas eran tiempo de CPU del hilo, con la máquina cargada.

### Memoria (V3 y V4)

- **V3:** `cargo bench --locked --bench medidas -- flujo`. **Se mide sin el puente:** no cuenta los 16 KiB de pila de cada copia ni la copia del nombre. Los cuatro cifrados lentos se midieron hasta 50 MB, no hasta 1 GB.
- **Más registros por llamada** (el código los admite, la app no los usa): con 4, 266 770 bytes (275 794 con la Cascada); con 16, 1 053 682 (1 063 090), que pasa del MiB. Subir `REGISTROS_POR_LLAMADA` pide un Ruling del director (R23-1).
- **V4:** `./gradlew -p jvm-check medidas -Pmedidas=memoria-archivo`: un archivo de 40 MiB, de disco a disco, en un proceso nuevo por cada tamaño de montón. La memoria residente máxima baja de 110 a 62 MB, con AES y con la Cascada.

### El límite de una cancelación

Los flujos se miran en cada registro, como en la `v2.1.2`. Entre dos miradas hay como mucho un registro de 64 KiB de datos:

| AES-256 | ChaCha20 | Twofish | Serpent | Camellia | Cascada |
|---|---|---|---|---|---|
| 0,1 ms | 0,1 ms | 0,5 ms | 1,0 ms | 1,0 ms | 1,6 ms |

Está calculado: la mediana más alta de V1 entre los 1 526 registros de 100 MB.

## Tarea 2.9: el NFC del núcleo y el del móvil (23-12-2026)

El núcleo normaliza con las tablas de Unicode 18.0 de `unicode-normalization` 0.1.26, y la 2.1.x con las del móvil (R16-10, R25). Esto es lo que da `FirmasDiferencialTest.nfcComoLaJvm`: cada punto de código solo, detrás de una letra y entre marcas.

| Java | Su Unicode | Puntos que conoce | De ellos, con otro NFC | De los que no conoce, con otro NFC | En escrituras de uso corriente |
|---|---|---|---|---|---|
| 21 | 15.0 | 286 717 | 0 | **80** | 20: hebreo 2, árabe 1, árabe extendido C 17 |
| 17 | 13.0 | 281 390 | 0 | **130** | 41: hebreo 2, árabe 18, árabe extendido C 20, telugu 1 |

En los dos, lo que emite el núcleo no cambia al pasarlo por el `Normalizer` de esa JVM (R25-3).

**Por Android.** Es una **cuenta sacada de las propiedades de Unicode, no medida en Android**: los puntos añadidos después de cada versión con clase de combinación distinta de 0, en `DerivedAge.txt` y `UnicodeData.txt` de la 18.0. Con la 13.0 y la 15.0 da lo mismo que las dos JVM.

| Android del móvil que firmó | Su Unicode | Marcas que no conocía |
|---|---|---|
| 13 | 14.0 | 90 |
| 14 | 15.0 | 80 |
| 15 | 15.1 | 80 |
| 16 | 16.0 | 68 |

- La tabla va desde Android 13, el mínimo de la 3.0 (R34-4). Un texto o una tarjeta que creó la 2.1.x en Android 8 a 12 sigue pudiendo llegar, con hasta 188 marcas que ese móvil no conocía.
- El Unicode de cada Android es el de `director-2.9-nfc.md`; el de Android 15 y 16, de memoria. La tabla del director daba cifras aproximadas («unos 189») a partir de 79; el número medido es 80.
- Aparte, 20 letras y vocales nuevas de la 16.0 se componen de otras dos nuevas (todhri, tulu-tigalari, gurung khema y kirat rai), y una más desde la 13.0. El test no las cuenta.

## Tarea 2.14: la bóveda de 24 MiB, la clave pública y la autoprueba (23-12-2026)

Sobre `cd0eebb1`, en el contenedor de la nube: linux-x86_64, 4 CPU, Java 21, con el núcleo en *release*. **No es un móvil.** La máquina estaba callada: carga de 3,8 al empezar (de lo anterior) y 2,0 al acabar, y ningún proceso ajeno por encima del 4 % de un núcleo, ni antes ni después. Tiempo de reloj; mediana y, entre paréntesis, el rango.

| | Muestras | `v2.1.2` | Ahora | Ahora / `v2.1.2` |
|---|---|---|---|---|
| Guardar una bóveda con 24 MiB de entradas | 9 | 579 ms (567 a 688) | 197 ms (193 a 202) | **no vale** (0,34 en frío) |
| Leerla | 9 | 581 ms (555 a 1 012) | 185 ms (166 a 252) | **no vale** (0,32 en frío) |
| Abrir una identidad y sacar sus públicas | 9 de 100 | 0,29 ms (0,18 a 0,31) | 0,18 ms (0,12 a 0,21) | 0,61 |
| Un mensaje firmado de 1 KB, cifrar | 9 de 100 | 0,62 ms (0,47 a 0,82) | 0,51 ms (0,37 a 0,62) | 0,83 |
| Un mensaje firmado de 1 KB, abrir | 9 de 100 | 0,57 ms (0,53 a 0,93) | 0,76 ms (0,54 a 0,84) | **1,33** |
| Un archivo firmado de 100 MB, cifrar | 5 | 1 695 ms (1 382 a 2 078) | 606 ms (509 a 749) | **no vale** (0,36 en frío) |
| Un archivo firmado de 100 MB, abrir | 5 | 1 671 ms (1 612 a 1 742) | 616 ms (585 a 729) | **no vale** (0,37 en frío) |

- **Nada pasa de 1,5 veces la `v2.1.2`.** Lo único más lento es abrir un mensaje, unos 0,2 ms, y los dos rangos se solapan.
- **Corrección (23-12-2026): las proporciones de la bóveda y del archivo para un contacto no valen.** El AES-GCM de la `v2.1.2` es aquí el de la JVM, que solo se compila después de muchas llamadas, y en esa pasada (`boveda,contactos`, sin nada antes) corría en frío. Una bóveda es una sola llamada grande. En un móvil el AES de la `v2.1.2` es el de Android, nativo desde el principio, así que ahí no hay nada que ganar en frío. Con el AES caliente, el servidor arm64 de abajo da 1,10 y 1,13 para la bóveda. `Medidas.kt` ya lo calienta antes de esas secciones. Falta repetir esta tabla con la máquina callada: la pasada de comprobación en x86_64, con ruido, también da alrededor de 1, pero no es una cifra.
- **La bóveda** es guardar y leer enteros, con su JSON y su Base64, sin Argon2id. Los archivos y los mensajes van en memoria, sin disco.
- **Límite:** cada fila mide primero la `v2.1.2` y después el núcleo, sin alternar, así que el calentamiento de la JVM puede favorecer al segundo. Esta máquina lleva desactivadas las instrucciones de Base64 de la JVM, para los dos.
- Para repetirlo: `./gradlew -p jvm-check medidas -Pmedidas=boveda,contactos`.

**La autoprueba,** con 24 casos: la primera de un proceso, **2,8 ms** (2,5 a 3,3; 21 procesos), y las siguientes, 2,3 ms (2,1 a 2,7). El límite son 50. Es la del núcleo, sin la JVM ni cargar la `.so`.

## En arm64: el trabajo `medidas-arm64` de la CI #198 (23-12-2026)

Sobre `1d5b925d`. Es un servidor de GitHub (Neoverse-V3, Temurin 21.0.13.1, montón de 1 GiB), **no un móvil**, y mide la JVM, no ART. Aquí la bóveda se midió con el AES de la JVM ya caliente, porque antes había corrido la sección `archivo`. El trabajo acabó en rojo al llegar a «abrir un mensaje»: falló el oráculo, no el núcleo (`tarea-2.14-informe.md`, «El fallo del oráculo en arm64»).

| | `v2.1.2` | Ahora | Ahora / `v2.1.2` |
|---|---|---|---|
| Cargar la `.so`, con la autoprueba | | 9,42 ms (8,42 a 14,80; n = 15) | |
| Argon2id, 64 MiB y 128 MiB | | | 0,66 y 0,68 |
| Archivo de 100 MB, AES-256-GCM, cifrar | 61,13 ms | 98,43 ms | 1,61 |
| El mismo, abrir | 56,33 ms | 98,86 ms | 1,75 |
| ChaCha20-Poly1305, cifrar y abrir | | | 0,80 y 0,79 |
| Twofish | | | 0,47 y 0,47 |
| Serpent | | | 0,61 y 0,61 |
| Camellia | | | 0,69 y 0,69 |
| Cascada | | | 0,54 y 0,54 |
| Bóveda de 24 MiB, guardar | 64,73 ms | 71,24 ms | 1,10 |
| La misma, leer | 105,51 ms | 119,55 ms | 1,13 |
| Abrir una identidad (de 100 en 100) | 7,77 ms | 6,19 ms | 0,80 |
| Mensaje de 1 KB, cifrar (de 100 en 100) | 16,88 ms | 20,45 ms | 1,21 |
| Mensaje de 1 KB, abrir | | | sin medir |
| Archivo de 100 MB para un contacto | | | sin medir |

- **El AES pasa de 1,5 veces, el límite de V2.** Se apunta y no bloquea: la puerta es la del móvil (R23-3). En la parte 1 eran 2,3 veces en arm64 (CI #165). El rival es el AES de la JVM, no el de Android. Lo demás medido no llega a 1,5.
- **La bóveda pasa de 0,33 a 1,1** porque en x86_64 se comparó con el AES de la JVM en frío (la corrección de arriba). Lo que queda en arm64 cuadra con el AES, 1,61 y 1,75, repartido con el JSON y el Base64, que no cambian, y con las copias del puente. Es una explicación por las cuentas, no una medida aparte.
