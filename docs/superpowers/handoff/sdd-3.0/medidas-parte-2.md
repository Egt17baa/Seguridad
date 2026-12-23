# Clavero 3.0, parte 2: medidas

## Tarea 2.5: `.sgenc` por lotes (23-12-2026)

En el contenedor de la nube: linux-x86_64, 4 CPU. **No es un móvil, y arm64 está sin medir:** lo hace `medidas-arm64`, a mano.

| # | Criterio | Resultado en x86_64 | |
|---|---|---|---|
| V1 | Como mucho 1,10 veces el cierre de la parte 1 | De 0,51 a 0,96 veces en los doce casos | Pasa |
| V2 | AES-256, como mucho 1,5 veces la `v2.1.2` | 1,07 al cifrar y 1,41 al abrir | Pasa con 4 registros |
| V3 | Pico nativo del flujo de 1 MiB o menos, igual con 1 MB que con 1 GB | 266 770 bytes con los dos (AES y ChaCha20); la Cascada, 275 794 | Pasa |
| V4 | Montón mínimo de Java, como mucho 1 MiB más que en la parte 1 | 5 MiB antes y ahora (13 en la `v2.1.2`) | Pasa |

### Velocidad (V1 y V2)

Milisegundos de CPU del hilo por 100 MB: mediana y, entre paréntesis, el mínimo de 25 muestras. Cada muestra es de 50 MB, y las cifras están multiplicadas por dos. «Antes» es el código de `72fe130a`, que para los archivos es el del cierre de la parte 1.

| Cifrado | | `v2.1.2` | Antes | Ahora | Ahora / antes | Ahora / `v2.1.2` |
|---|---|---|---|---|---|---|
| AES-256 | cifrar | 64,5 (60,8) | 134,7 (121,0) | 69,1 (58,5) | 0,51 | 1,07 |
| | abrir | 50,8 (47,6) | 123,4 (104,7) | 71,8 (60,5) | 0,58 | 1,41 |
| ChaCha20 | cifrar | 430 (369) | 202 (179) | 135 (110) | 0,67 | 0,31 |
| | abrir | 417 (402) | 187 (183) | 135 (133) | 0,72 | 0,32 |
| Twofish-256 | cifrar | 1 093 (965) | 697 (589) | 536 (474) | 0,77 | 0,49 |
| | abrir | 1 068 (1 027) | 692 (679) | 547 (531) | 0,79 | 0,51 |
| Serpent-256 | cifrar | 1 675 (1 611) | 1 326 (1 274) | 1 253 (1 113) | 0,95 | 0,75 |
| | abrir | 1 609 (1 521) | 1 311 (1 271) | 1 254 (1 105) | 0,96 | 0,78 |
| Camellia-256 | cifrar | 1 438 (1 422) | 1 268 (1 259) | 1 194 (1 160) | 0,94 | 0,83 |
| | abrir | 1 358 (1 344) | 1 250 (1 240) | 1 194 (1 188) | 0,96 | 0,88 |
| **Cascada** | cifrar | 2 784 (2 451) | 1 943 (1 663) | 1 778 (1 725) | 0,91 | 0,64 |
| | abrir | 2 602 (2 418) | 1 919 (1 697) | 1 771 (1 582) | 0,92 | 0,68 |

- **Por qué CPU del hilo y no tiempo de reloj.** Había otras compilaciones en la máquina, con una carga de 9 a 11 para 4 CPU. `Medidas.kt` (sección `archivo`) descartó casi todas sus muestras, así que esas cifras no se usan. Aquí corren tres procesos a la vez y se turnan muestra a muestra: la `v2.1.2`, el código de antes y el de ahora. No cuenta lo que esperan al procesador, pero sí la competencia por la memoria y la caché. Tampoco cuenta los hilos del recolector de basura.
- **Con los mínimos, la Cascada al cifrar da 1,04 veces** lo de antes (mediana, 0,91). Es ruido o una mejora pequeña: ahí el tiempo es de los tres cifrados, no del puente.
- El programa que turnó los procesos era de usar y tirar, y no está en el repositorio. Para repetirlo en una máquina tranquila basta `./gradlew -p jvm-check medidas -Pmedidas=archivo` en los dos árboles.

### Memoria (V3 y V4)

- **V3:** `cargo bench --locked --bench medidas -- flujo`. Con 16 registros por lote el pico es de 1 053 682 bytes (1 063 090 con la Cascada): **supera el MiB de V3** por 5 106 y 14 514 bytes. Si la medida del móvil obliga a subir `REGISTROS_POR_LLAMADA` a 16, ese criterio hay que revisarlo. Los cuatro cifrados lentos se midieron hasta 50 MB, no hasta 1 GB.
- **V4:** `./gradlew -p jvm-check medidas -Pmedidas=memoria-archivo`: un archivo de 40 MiB, de disco a disco, en un proceso nuevo por cada tamaño de montón. La memoria residente máxima baja de 114 a 58 MB con AES y de 110 a 58 con la Cascada.

### El límite de una cancelación

Los flujos solo se miran entre lotes. Entre dos miradas hay como mucho un lote de 256 KiB de datos:

| AES-256 | ChaCha20 | Twofish | Camellia | Serpent | Cascada |
|---|---|---|---|---|---|
| 0,2 ms | 0,4 ms | 1,4 ms | 3,1 ms | 3,3 ms | 4,7 ms |

Está calculado: la mediana de arriba entre los 381 lotes de 100 MB. Antes se miraba en cada registro, la cuarta parte.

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
| 8.0 y 8.1 | 9.0 | 188 |
| 9 | 10.0 | 176 |
| 10 | 11.0 | 153 |
| 11 y 12 | 13.0 | 130 |
| 13 | 14.0 | 90 |
| 14 | 15.0 | 80 |
| 15 | 15.1 | 80 |
| 16 | 16.0 | 68 |

- El Unicode de cada Android es el de `director-2.9-nfc.md`; el de Android 15 y 16, de memoria. La tabla del director daba cifras aproximadas («unos 189») a partir de 79; el número medido es 80.
- Aparte, 20 letras y vocales nuevas de la 16.0 se componen de otras dos nuevas (todhri, tulu-tigalari, gurung khema y kirat rai), y una más desde la 13.0. El test no las cuenta.
