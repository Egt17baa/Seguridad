# El director: un registro por llamada

23-12-2026. Solo lectura. He leído M-1, B-1, B-3 y los apartados 5 y 6 de la revisión de la 2.4 y la 2.5. No he repetido ninguna medida.

## R23-1. Un registro por llamada, ya

**`REGISTROS_POR_LLAMADA = 1`.** No se espera a medir en ART.

**Porqué:**
- **Agrupar no acelera.** Con 1 y con 4, AES tarda lo mismo. La mejora frente a la parte 1 viene de expandir la clave una sola vez. La premisa de R14-8 y de DD-4, que era mía, estaba sin perfilar y era falsa.
- **Con 1, el comportamiento es el de la 2.1.2:** mismo error y misma salida a medias, también con dos y tres fallos. No queda nada que admitir.
- **ART no cambia la cuenta.** 100 MB son 1 600 llamadas. Aunque cada cruce costara 10 µs, serían 16 ms. Lo que cuesta de verdad son las copias, que van por bytes y no por llamadas. Es un cálculo, no una medida.
- **De paso** bajan los arrays de Java y una cancelación espera un registro, no cuatro.

**Qué pasa con lo anterior:**
- **R18-2:** la diferencia 2 sale de la lista, en `.sgenc` y en los archivos para un contacto (2.12). Se quedan sus condiciones 3 y 4, que no dependen del lote: los fallos de escritura, `flush` y cierre dan lo mismo que el oráculo, y los cuatro llamadores borran la salida.
- **R21-1:** retirado. Sus dos tests se cambian por uno estricto: con uno, dos y tres fallos a la vez, el mismo error y la misma salida a medias que el oráculo. Sirve el generador del revisor, reducido y con semilla fija.
- **`CaracterizacionTest`** vuelve a exigir la salida exacta (B-5 de la 2.2).
- **El código por lotes se queda como está.** Simplificarlo es reescribir lo ya revisado. Los tests de Rust siguen probando lotes de varios registros, para que ese camino no quede sin prueba.
- **Junto a la constante, una línea:** subirla devuelve las diferencias y pide un Ruling del director. El test estricto es su guarda, porque falla si alguien la sube.
- **V1 a V4** se repiten con 1, en la ronda.

**Coste si es un error:** si en un móvil cruzar el puente pesara, se vería en la medida de la etiqueta y se volvería a 4 cambiando una constante, con las diferencias ya estudiadas.

## R23-2. La frase de los pendientes de la parte 7

> «Si la medida del móvil sale mal (AES a más de 2 veces la 2.1.x o por debajo de 100 MB/s), una tarea corta antes de la etiqueta **perfila primero** dónde se va el tiempo: las copias del puente, los borrados y el AES del núcleo frente al de la plataforma. Subir `REGISTROS_POR_LLAMADA` no acelera en x86_64 (1 y 4, igual; 16, entre un 14 y un 18 % peor, y supera V3) y devuelve las diferencias de R18-2 y R21-1: solo con una medida en ART que lo justifique y un Ruling del director. No se toca el formato.»

Sustituye a R21-2. El plan de la parte 2 pierde también «se prueba una vez con 16».

## R23-3. V2: cifra apuntada, no puerta

- El plan ya decía que V2 no bloquea: la puerta es la del móvil, donde la `v2.1.2` usa otro AES.
- **En la 2.14 se apunta así:** la mediana y el rango de 10 pares de procesos, con el reloj y la máquina libre. No se cruzan extremos.
- **Si la mediana pasa de 1,5,** vuelve a mí con la cifra. No para la tarea.
- **Coste si es un error:** ninguno aquí. La lentitud real se ve en el móvil, antes de la etiqueta.

## Para `progress.md`

- Ruling (director, 23-12-2026, R23-1): **`REGISTROS_POR_LLAMADA = 1`, ya.** Agrupar no acelera (1 y 4 dan lo mismo en x86_64; la mejora viene de expandir la clave una vez), y con 1 el error y la salida a medias son los de la 2.1.2. La diferencia admitida 2 (R18-2) se retira, en `.sgenc` y en la 2.12; quedan sus condiciones 3 y 4. R21-1 queda retirado: sus dos tests se cambian por uno estricto con uno, dos y tres fallos contra el oráculo. `CaracterizacionTest` vuelve a exigir la salida exacta. El código por lotes se queda, con sus tests de Rust. Subir la constante pide un Ruling. V1 a V4 se repiten con 1. Sin medir en ART: es un cálculo. La premisa de R14-8 y DD-4 era falsa.
- Ruling (director, 23-12-2026, R23-2): la frase de los pendientes de la parte 7 cambia. Si el móvil sale mal, primero se perfila (las copias del puente, los borrados, el AES del núcleo). Subir registros no acelera y devuelve las diferencias: solo con una medida en ART y un Ruling. Sustituye a R21-2.
- Ruling (director, 23-12-2026, R23-3): V2 es una cifra apuntada, no una puerta. En la 2.14, la mediana y el rango de 10 pares de procesos, con el reloj. Si la mediana pasa de 1,5, vuelve al director.
