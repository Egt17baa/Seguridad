# Clavero 3.0, parte 3: medidas

## Tarea 3.4: el canario sobre la app de hoy (24-12-2026)

Es el **rojo esperado** del paso 2: la bóveda abierta sigue en Kotlin. Diez pasadas de `scripts/emulador/canario.sh`, con el código final de la tarea.

**Dónde:** Android 13 (`android-33;aosp_atd;x86_64`), páginas de 4 KB, emulador sin KVM en el contenedor de la nube. De 169 a 241 s por pasada. **Android 16 y arm64, sin medir.**

### Lo que tiene que estar bien para que lo demás valga

| Comprobación | Resultado |
|---|---|
| Agujas apuntadas | Las 32, en las diez pasadas (63 patrones) |
| Controles: una copia de cada patrón en un bloque, en una pila, en el montón de Java y en su volcado | 63 de 63 en los cuatro sitios, 10 de 10 |
| Contaminación (R66-3): leer ocho veces más la clave del adjunto y la semilla | Nativas 0 y 0, pilas 0 y 0, Java 3 y 3, 10 de 10 |
| Leer `/proc/self/mem` | Sin `PR_SET_DUMPABLE` en esta imagen |

### Lo que encuentra

Copias por paso, de la pasada que menos a la que más. «Java» son las zonas `dalvik-*`, con basura incluida.

| Tras | Nativas | Pilas | Java |
|---|---|---|---|
| crear la bóveda | 0 | 0 a 1 | 1 |
| añadir | 0 | 4 a 6 | 25 |
| **bloquear** | **0** | **4 a 6** | 1 |
| abrir | 0 a 23 | 4 a 9 | 25 a 45 |
| buscar | 3 a 5 | 4 a 9 | 30 a 50 |
| abrir la ficha | 13 a 20 | 5 a 11 | 37 a 60 |
| cerrar la ficha | 13 a 20 | 5 a 11 | 30 a 50 |
| copiar | 13 a 20 | 4 a 10 | 30 a 50 |
| **bloquear otra vez** | **13 a 20** | **4 a 10** | 7 a 27 |

**Mira 2, bloqueada: roja, 10 de 10.** De 4 a 6 copias en el primer bloqueo y de 19 a 30 en el segundo:

| Aguja | Dónde | Pasadas |
|---|---|---|
| Clave de los datos | De 3 a 7 copias en las pilas de `DefaultDispatcher` | 10 |
| Clave del adjunto, en bytes | 1 o 2, en esas pilas | 10 |
| KEK | 2, en esas pilas | 2 |
| Los seis textos pintados de la entrada 1 y el del adjunto | De 1 a 3 cada uno, en `scudo` | 10 |

De las dos entradas que no se enseñan no queda ninguna copia nativa ni en las pilas.

**Mira 3, el volcado de Java con la bóveda bloqueada: roja, 10 de 10.**

- En nueve pasadas, una copia de algo nunca mostrado: la semilla de la identidad, en Base64.
- En una, 16 copias de 15 agujas: las dos entradas nunca mostradas, enteras. No se sabe qué las sujetaba.
- De lo demás, que no se juzga, 6 copias (11 en esa pasada): el texto del adjunto y la contraseña copiada.

**Quién sujeta la semilla,** mirado en un volcado aparte: las reservas de búferes de `kotlinx.serialization`, `CharArrayPool` (un `char[]` de 9 200 bytes) y `ByteArrayPool` (512 bytes). Son estáticas y nadie las borra.

### Lo que no se ha leído

9 588 KiB de `goldfish_address_space`, la memoria de la GPU del emulador, en todas las pasadas. Ahí no se sabe si hay algo. El resto del límite R-13 está en `nucleo/src/canario.rs`.
