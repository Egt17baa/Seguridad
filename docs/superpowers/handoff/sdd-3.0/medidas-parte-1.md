# Clavero 3.0, parte 1: medidas (tarea 1.9)

22-12-2026, en el contenedor de la nube: linux-x86_64, 4 CPU Intel Xeon a 2,10 GHz con AES-NI, VAES y AVX-512. **No es un móvil.**

## Lo que supera un umbral

- **La Cascada (R-14).** El umbral del director es más de 3 veces la 2.1.x o más de 60 s por 100 MB, medido **en arm64**. En esta máquina, 100 MB tardan **47,6 s al cifrar y 51,6 s al abrir**, **17,5 y 16,3 veces** la `v2.1.2`. Pasa el primer criterio y se queda cerca del segundo. El 94 % del tiempo es la capa de Twofish. En arm64 está **sin medir**; es la puerta de la etiqueta `v3.0.0`, y la decisión es del dueño.
- **Twofish-256** tarda entre 40 y 45 veces la `v2.1.2` (45 y 48 s por 100 MB). Ya no se ofrece para lo nuevo; afecta a abrir lo que se cifró con él.
- **Nada más.** Camellia-256 tarda 0,95 y 0,97 veces la `v2.1.2` (1,2 y 1,3 s por 100 MB). La autoprueba tarda 0,9 ms y el límite es 50.

## Cómo se ha medido

- `nucleo/benches/medidas.rs` mide el núcleo solo, sin el puente: `cargo bench --locked --bench medidas`. Compila los archivos de `src/` con el perfil de *release* del APK, sin abrir nada en el núcleo ni añadirle una *feature*.
- `jvm-check/src/test/kotlin/app/seguridad/medidas/Medidas.kt` mide las funciones de la app, con el puente y la `.so` de *release*, frente al oráculo de la `v2.1.2`: `./gradlew -p jvm-check medidas --no-daemon`. No es un test: ninguna suite lo ejecuta.
- **Cifras:** la mediana y, entre paréntesis, el mínimo y el máximo de las muestras limpias.
- **Ruido:** había un emulador de otro trabajo, que ocupaba una de las cuatro CPU, y compilaciones a ratos.
  - Cada tanda esperó a tener la mitad de las CPU libres.
  - Cada muestra apunta cuánto estuvo su hilo esperando procesador (`/proc/thread-self/schedstat`). Si fue más del 2 % de su duración, se descartó y se repitió.
  - Ninguna medida se quedó sin bastantes muestras limpias, y la hipervisión quitó de media menos del 0,3 % de la CPU.
  - Ese filtro no ve la competencia por la memoria. Por eso la dispersión de Argon2id, que es memoria, es la mayor.

**Qué representa y qué no:**
- El código de Rust es el del APK, pero en arm64 usa otras instrucciones (AES de ARMv8, NEON) y otro procesador. Las proporciones entre Twofish y el resto deberían parecerse, porque Twofish no usa instrucciones propias de ninguna arquitectura; los segundos, no.
- El oráculo corre aquí en una JVM de escritorio. En el móvil, el AES de la 2.1.x es el de Conscrypt, y Bouncy Castle pasa por R8 y por ART. Las proporciones con la `v2.1.2` son orientativas.

## La autoprueba (R8-4)

| | Tiempo |
|---|---|
| La primera de un proceso, como en la app | 0,94 ms (0,87 a 1,02; n = 21) |
| Las siguientes | 0,43 ms (0,41 a 0,53; n = 9) |
| `Nucleo.cargar` en un proceso nuevo: cargar la `.so` y pasar la autoprueba | 16,5 ms (13,2 a 20,3; n = 15) |

Muy por debajo de los 50 ms. La última fila es casi toda de la JVM (cargar clases y enlazar), no de la autoprueba.

## Un archivo de 100 MB con «Cifrar archivos»

`encryptStream` y `decryptStream`, con registros de 64 KiB, en memoria (sin disco) y con una clave en bruto (sin Argon2id). n = 5, y n = 3 en lo que pasa de 20 s. MB = 10⁶ bytes.

| Cifrado | | `v2.1.2` | Núcleo | Núcleo / `v2.1.2` |
|---|---|---|---|---|
| AES-256 | cifrar | 0,065 s (0,062 a 0,111) | 0,125 s (0,117 a 0,138) | 1,93 |
| | abrir | 0,050 s (0,047 a 0,053) | 0,123 s (0,116 a 0,127) | 2,49 |
| ChaCha20 | cifrar | 0,452 s (0,370 a 0,462) | 0,198 s (0,186 a 0,198) | 0,44 |
| | abrir | 0,443 s (0,354 a 0,446) | 0,185 s (0,182 a 0,190) | 0,42 |
| Twofish-256 | cifrar | 1,14 s (1,11 a 1,18) | **44,9 s** (41,7 a 47,9) | **39,6** |
| | abrir | 1,06 s (1,06 a 1,11) | **48,2 s** (45,3 a 48,3) | **45,3** |
| Serpent-256 | cifrar | 1,81 s (1,50 a 1,89) | 1,28 s (1,21 a 1,33) | 0,71 |
| | abrir | 1,99 s (1,73 a 2,05) | 1,29 s (1,15 a 1,35) | 0,65 |
| Camellia-256 | cifrar | 1,30 s (1,19 a 1,62) | 1,24 s (1,09 a 1,28) | 0,95 |
| | abrir | 1,31 s (1,28 a 1,33) | 1,27 s (1,14 a 1,30) | 0,97 |
| **Cascada** | cifrar | 2,72 s (2,43 a 2,87) | **47,6 s** (46,3 a 51,0) | **17,5** |
| | abrir | 3,16 s (2,91 a 3,33) | **51,6 s** (49,9 a 53,6) | **16,3** |

- **El aviso de la Cascada es cierto aquí** («Más lenta que las demás opciones. Con archivos grandes puede tardar bastante.»): tarda unas 240 a 280 veces más que ChaCha20 y unas 38 a 41 veces más que Camellia-256. Confirma lo que pedía `abogado-1.8-textos.md` §4. En arm64, por comprobar.
- **La frase de las notas** (R-2 de ese dictamen, la lentitud al abrir) también se cumple aquí, pero el Abogado la condiciona a la medida de arm64: sigue pendiente.
- **AES-256 tarda más que en la `v2.1.2`**, hasta 2,5 veces, y sigue siendo el más rápido (0,12 s por 100 MB). El umbral no lo nombra. Aquí el rival es el AES de la JVM con sus instrucciones, no Conscrypt: en arm64 hay que mirarlo.

## Una llamada de 16 MiB

El núcleo solo (`nucleo/benches/`, n = 9) y por el puente frente a la `v2.1.2` (n = 7):

| Cifrado | | Núcleo solo | Por el puente | `v2.1.2` |
|---|---|---|---|---|
| AES-256 | cifrar | 7,2 ms (7,1 a 8,1) | 18,7 ms (18,0 a 19,6) | ver la nota |
| | abrir | 11,0 ms (10,9 a 11,9) | 19,7 ms (18,7 a 21,2) | ver la nota |
| ChaCha20 | cifrar | 18,7 ms (18,6 a 20,0) | 30,2 ms (28,5 a 30,9) | 71,3 ms (69,6 a 71,9) |
| | abrir | 22,5 ms (22,3 a 24,8) | 30,1 ms (29,7 a 30,4) | 70,3 ms (68,6 a 71,1) |
| Twofish-256 | cifrar | 9 247 ms (9 088 a 9 559) | 8 892 ms (8 861 a 8 948) | 192 ms (190 a 195) |
| | abrir | 9 631 ms (9 164 a 10 045) | 8 888 ms (8 847 a 8 906) | 190 ms (189 a 191) |
| Serpent-256 | cifrar | 230 ms (216 a 239) | 252 ms (246 a 254) | 304 ms (297 a 306) |
| | abrir | 220 ms (219 a 225) | 246 ms (244 a 249) | 295 ms (291 a 297) |
| Camellia-256 | cifrar | 210 ms (205 a 224) | 234 ms (232 a 235) | 257 ms (257 a 260) |
| | abrir | 234 ms (231 a 239) | 234 ms (230 a 237) | 245 ms (243 a 247) |
| Cascada | cifrar | 9 930 ms (9 295 a 10 208) | 9 170 ms (8 955 a 9 567) | 538 ms (498 a 549) |
| | abrir | 9 988 ms (9 895 a 10 383) | 8 984 ms (8 901 a 9 011) | 488 ms (480 a 491) |

- **La nota de AES:** el oráculo dio 246 ms al cifrar y 245 al abrir (68 MB/s), y en registros de 64 KiB da más de 1 500 MB/s. Es lo que tarda la JVM en compilar su código con pocas llamadas largas, no la velocidad de la `v2.1.2`. No se usa para comparar; para eso, la tabla de 100 MB.
- **El puente** cuesta unos 8 a 12 ms por cada 16 MiB: las copias de la entrada y de la salida, y borrarlas.
- **El núcleo solo salió algo más lento que el puente en Twofish y la Cascada** probablemente porque su tanda coincidió con más carga. El orden de magnitud es el mismo.
- **Con registros de 64 KiB** (el tamaño de «Cifrar archivos») el núcleo solo da lo mismo por MB: AES 2 879 y 1 389 MB/s, ChaCha20 973 y 802, Serpent 74 y 72, Camellia 73 y 72, Twofish 1,9 y 1,8, y la Cascada 1,8 y 1,8 (cifrar y abrir). El tamaño del registro no explica la lentitud.

## La Cascada, capa a capa

Al cifrar 16 MiB, con la clave de cada capa (n = 9):

| Capa | Tiempo | Parte de la Cascada |
|---|---|---|
| AES-256 | 7,9 ms (7,7 a 8,3) | 0,1 % |
| **Twofish-256** | **9 123 ms** (8 916 a 10 122) | **94,4 %** |
| Serpent-256 | 211 ms (210 a 219) | 2,2 % |
| La Cascada entera | 9 665 ms (9 254 a 10 888) | 100 % |

Las capas suman 9 342 ms, un 3,3 % menos que la Cascada entera: es menos que la dispersión de esas medidas. Sin la capa de Twofish quedarían unos 0,2 s por cada 16 MiB, así que cualquier mejora de la Cascada pasa por Twofish. Repartir los registros entre las 4 CPU, una de las mejoras propuestas para la parte 2, dejaría 100 MB en unos 12 s en el mejor caso, todavía más de 4 veces la `v2.1.2`.

## Argon2id

3 pasadas y 1 carril, por las funciones de la app (n = 9):

| Memoria | `v2.1.2` | Núcleo | Núcleo / `v2.1.2` |
|---|---|---|---|
| 64 MiB (por defecto) | 223 ms (192 a 288) | 194 ms (170 a 209) | 0,87 |
| 128 MiB (el máximo) | 513 ms (438 a 595) | 387 ms (355 a 454) | 0,75 |

Con 64 MiB los intervalos se solapan: lo que se puede decir es que el núcleo no es más lento.

**AD-17, el segundo borrado.** Con y sin el borrado del asignador, en muestras intercaladas (n = 21 de cada una):

| Memoria | Como en el APK | Sin el borrado del asignador | Diferencia | Un borrado suelto |
|---|---|---|---|---|
| 64 MiB | 158 ms (144 a 178) | 154 ms (140 a 189) | 4,5 ms (2,9 %) | 2,8 ms (2,8 a 3,4) |
| 128 MiB | 387 ms (341 a 463) | 369 ms (331 a 454) | 17,6 ms (4,8 %) | 15,2 ms (14,3 a 16,3) |

La diferencia es menor que la dispersión, pero coincide con lo que tarda un borrado suelto. Borrar dos veces cuesta entre un 3 y un 5 %. No hay motivo para quitar ninguno de los dos.

## La memoria (AD-15, R-11)

**La memoria nativa de una llamada**, contada en el asignador:

| Llamada | Pico nativo |
|---|---|
| `aead`, un adjunto de 5 MiB (el máximo), con AES o con la Cascada | 10 MiB |
| `aead`, una bóveda de 24 MiB (el máximo), con AES o con la Cascada | 48 MiB |
| Argon2id de 64 MiB | 64 MiB |
| Argon2id de 128 MiB | 128 MiB |
| La autoprueba | 32 KiB |

- Son dos veces la entrada: su copia y el búfer del resultado. **La Cascada no gasta más que AES**: cifra las tres capas en el mismo búfer. Los «dos intermedios» del plan ya no existen.
- Los 24 MiB son `VAULT_MAX_DATA_BYTES`. Los archivos van en registros de 64 KiB.

**El proceso entero**, cifrando y abriendo, en procesos nuevos con SerialGC. «Montón mínimo» es el `-Xmx` más bajo con el que termina, con 1 MiB de margen; «residente», el máximo de Java y lo nativo juntos con un montón de 512 MiB (sin hacer nada son 46 MiB):

| Operación | Montón mínimo, `v2.1.2` | Núcleo | Residente, `v2.1.2` | Núcleo |
|---|---|---|---|---|
| 5 MiB, AES | 21 MiB | 19 MiB | 95 MiB | 72 MiB |
| 5 MiB, Cascada | 29 MiB | 19 MiB | 139 MiB | 73 MiB |
| 24 MiB, AES | 91 MiB | 91 MiB | 143 MiB | **195 MiB** |
| 24 MiB, Cascada | 115 MiB | 91 MiB | 251 MiB | 196 MiB |
| Argon2id de 64 MiB | 75 MiB | 5 MiB | 146 MiB | 110 MiB |
| Argon2id de 128 MiB | 177 MiB | 177 MiB | 210 MiB | 174 MiB |

- **R-11:** el núcleo no pide más montón de Java en ningún caso. Solo una bóveda en su tope gasta más memoria en total, unos 52 MiB más, que son los 48 nativos. Es menos que los 64 MiB que Argon2id ya usa al desbloquear, y no a la vez. No parece necesario un Ruling por esto; el director lo confirma.
- **AD-15:** Argon2id de 128 MiB sigue pidiendo 177 MiB de montón con el núcleo aunque no lo usa. No es memoria: es `comprobar`, que exige que quepa en ¾ del montón. Rechaza de más, nunca de menos, y da el mismo resultado que la `v2.1.2`.
- Lo que hace Android con la memoria nativa cuando falta (`lmkd`) no se ve en esta máquina.

## El tamaño del APK

`./gradlew :app:assembleRelease -PfirmaDePrueba=true`, sobre `647ce6a`:

| | 2.1.3 | Parte 0 | Parte 1 | Parte 1 frente a la parte 0 |
|---|---|---|---|---|
| APK entero | 3 369 958 B | 4 703 314 B | 5 602 611 B | +899 297 B (+19 %) |
| `.so` de arm64-v8a | — | 465 992 B | 694 992 B | +229 000 B (+49 %) |
| `.so` de armeabi-v7a | — | 312 564 B | 507 088 B | +194 524 B (+62 %) |
| `.so` de x86_64 | — | 516 024 B | 880 688 B | +364 664 B (+71 %) |

- Las tres `.so` suman 788 188 B de la diferencia. El resto, unos 109 KiB, son el resto de los cambios de la parte 1 (dependencias al día, código de Kotlin y textos de licencias); no se ha desglosado.
- Bouncy Castle sigue en el APK hasta la parte 7.

## Lo que falta: arm64 (R-14)

- **En la CI:** el trabajo `medidas-arm64` de `build-apk.yml`, a mano y fuera de `main`, corre los tests del núcleo y estos dos bancos en un *runner* Linux arm64 de GitHub. **No se ha ejecutado**: falta saber si el repositorio dispone de esos *runners*. Es un servidor, no un móvil.
- **En un móvil:** README, «Pruebas de la 3.0, parte 1». Sigue siendo la puerta de la etiqueta `v3.0.0`.
- **armeabi-v7a:** no hay medida posible sin un móvil de ese tipo.
