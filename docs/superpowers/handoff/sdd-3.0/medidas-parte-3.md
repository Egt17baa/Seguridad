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
- **La pasada con dos entradas enteras en el volcado de Java no se ha repetido,** 0 de 10. Sigue sin explicación: es lo que miran las 30 pasadas de R68-5, sin hacer.
- **La KEK,** que salió en las pilas en 2 de 10, no ha salido.
- **El anillo ya no olvida los bloques entre pasos.** Aparecen más copias en «bloques que el núcleo ya soltó»: otro ha escrito en ese sitio después.
- **Los sucesos del asignador** son unos 14 500 por paso, casi todos del propio barrido.

### Lo que no se ha leído

9 588 KiB de `goldfish_address_space`, en todas las pasadas. Ahí no se sabe si hay algo. El resto del límite R-13 está en `nucleo/src/canario.rs`.
