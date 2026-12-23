# El director: dos fallos en el mismo lote

23-12-2026. Solo lectura. He leído los dos bucles de `crypto/FileCrypto.kt` en `bf36f4c6` y los límites del informe de la 2.5. No he ejecutado nada.

## R21-1. Se acepta como diferencia admitida; no se procesa el lote a medias

**Porqué no merece el arreglo:**
- **Lo que cuesta.** `readFully` pierde lo leído cuando la entrada lanza (`FileCrypto.kt:40-48`). Habría que capturar cualquier fallo de la lectura, también una cancelación, pasar al núcleo los registros enteros que llegaron, escribirlos y relanzar. Son unas veinte líneas por sentido. Al cifrar es peor, porque se cruza con la lectura adelantada (`:107-117`). Hay que hacerlo también en los archivos para un contacto, con sus tests y otra revisión.
- **Lo que rompe.** Obligaría a seguir cifrando o abriendo después de una cancelación, que hoy corta en seco.
- **Lo que gana.** Solo cambia qué texto sale cuando coinciden dos fallos en 256 KiB, y los dos textos son verdad. Al abrir sale «No se pudo leer el archivo.» en vez de «Contraseña incorrecta o archivo dañado». Al cifrar, los dos fallos dan el mismo texto.
- **Lo que no cambia.** Siempre hay error, nunca se da nada por bueno y la salida se borra en los cuatro sitios (R18-2).

**Redacción, añadida a la diferencia 2:**

> «Con un solo fallo, el error es el mismo que en la 2.1.2. Si en un mismo lote coinciden dos (un registro dañado y, más adelante, un fallo o una cancelación de la entrada; o, al cifrar, un fallo de la salida y otro de la entrada), sale el de la entrada y no el primero. En todos los casos hay error y quien llama borra la salida.»

**Condiciones:**
1. Un test por sentido fija el caso doble: hay error, es el de la entrada, y la salida lleva solo los lotes enteros anteriores.
2. Vale igual para la 2.12.
3. Corrige R18-2 solo en esa frase. Sus cuatro condiciones siguen.

**Coste si es un error:** alguien lee «No se pudo leer el archivo.» de un archivo que además está dañado. Al reintentar sale el otro texto. No se pierde nada.

## R21-2. La frase de los pendientes de la parte 7

V3 pide 1 MiB de pico como mucho. Dieciséis registros son 1 MiB justo, más las etiquetas, así que 16 no puede cumplirlo. La frase queda así:

> «Si la medida del móvil sale mal (AES a más de 2 veces la 2.1.x o por debajo de 100 MB/s), una tarea corta antes de la etiqueta sube `REGISTROS_POR_LLAMADA` a **8** y repite V1 a V4. No toca el formato. Con 16 se supera V3 por entre 5 y 15 KB: solo con un Ruling del director, y con la cifra delante.»

**Coste si es un error:** si 8 no basta, vuelve a mí y decido con la medida si V3 cede 64 KiB.

## Una nota sobre las medidas

V1 y V2 se midieron con el tiempo de CPU del hilo, no con el reloj, porque la máquina estaba ocupada. Vale para la tarea. La 2.14 las repite con el reloj y con la máquina libre. V2 al abrir da 1,41 con tope de 1,5: es la cifra que hay que mirar.

## Para `progress.md`

- Ruling (director, 23-12-2026, R21-1): dos fallos en el mismo lote de un `.sgenc`. Se acepta como diferencia admitida y no se procesa el lote a medias. Con un solo fallo, el error es el de la 2.1.2. Con dos en el mismo lote (un registro dañado y un fallo o cancelación de la entrada; o, al cifrar, la salida y la entrada), sale el de la entrada. Siempre hay error y la salida se borra. Un test por sentido lo fija, y vale para la 2.12. Corrige R18-2 solo en «el error es el mismo». Coste si es un error: otro texto de error, también cierto.
- Ruling (director, 23-12-2026, R21-2): la frase de los pendientes de la parte 7 sube `REGISTROS_POR_LLAMADA` a 8, no a 16, y repite V1 a V4. Dieciséis superan V3 por entre 5 y 15 KB y piden un Ruling del director con la cifra.
- La 2.14 repite V1 y V2 con el reloj y la máquina libre. V2 al abrir está en 1,41 de 1,5.
