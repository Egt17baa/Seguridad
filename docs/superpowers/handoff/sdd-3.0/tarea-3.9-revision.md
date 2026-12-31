# Revisión de la 3.9

`10391340..f22792f5`, revisada por *commit* en una copia mía, ya quitada.

## Veredicto: **se une con arreglos**

- **Arreglo obligatorio, M-1:** la pasada de la forma tiene un coste cuadrático. Una copia de 2 MB, que la 2.1.2 acepta en 0,08 s, tarda 59 s en el núcleo. El informe dice «sin coste cuadrático», y no es así. Se arregla con tres líneas, ya probadas.
- **Datos:** en mis pruebas, ninguna copia que hoy se importa se rechaza, salvo la familia de la duda 2, que solo se escribe a mano. Ninguna que hoy se rechaza se acepta fuera de la diferencia 4.
- Nada de esto está todavía en una `.so` publicada. Compilé las tres de *release* y sus sumas coinciden con las del informe.

## Hallazgos

### M-1 (Medio). Cada `:` vuelve a recorrer el último texto entero
`nucleo/src/boveda/forma.rs:284`: `if n.que != Que::Colores && ultimo.contains(&b'\\')`.

- **Precondición:** una persona importa o comprueba una copia hecha por otra, con la contraseña que esa otra le da. Los datos llevan un texto largo y después muchos `:` seguidos dentro de objetos desconocidos: `{"zz":["xxxx…",{:::…},{:::…}]}`. El tope de 10 000 es por objeto, así que basta con poner más objetos.
- **Por qué ocurre:** lo que se salta admite esos `:` sueltos, igual que la 2.1.2. Los datos son válidos y los dos lados los aceptan.
- **Comprobado**, contra el Kotlin de la 2.1.2, con la `.so` de host:

| Datos | 2.1.2 | Núcleo | Núcleo con el arreglo |
|---|---|---|---|
| 0,5 MB | 100 ms | 3,8 s | 7 ms |
| 1 MB | 71 ms | 14,2 s | 18 ms |
| 2 MB | 82 ms | **58,9 s** | 24 ms |

- **Calculado, no medido:** a 24 MiB serían más de dos horas en este equipo.
- **Consecuencia:** en la 2.1.2 la importación lee dentro del mutex y del cerrojo de derivación, y no se puede cortar. Si al importar se mantiene así, no se podría abrir ni guardar ninguna bóveda hasta cerrar la app. No se pierden datos.
- **Arreglo mínimo:** guardar un `bool` al leer cada texto y mirar ese `bool` en el `:`, como hace `lastStringEscaped` en la 2.1.2.
  ```rust
  let mut con_barra = false;                      // junto a `ultimo`
  con_barra = ultimo.contains(&b'\\');            // tras `ultimo = &json[…]`, línea 264
  if n.que != Que::Colores && con_barra {         // línea 284
  ```
  Con él pasan los seis tests de `FormaCopiaDiferencialTest`.
- **Test que falta:** esa forma, con 1 MB y un límite de tiempo, como el que ya tiene `json_leer.rs`. El *fuzzing* no lo ve porque sus entradas son pequeñas.
- La línea sigue igual en `8eb52682`, la cabeza actual de la rama.

### B-1 (Bajo). Ningún test fija el tope de 262 MiB
`forma.rs:24` y sus tests.

- **Comprobado:** con `ARBOL` a 300 MiB o a 230 MiB pasan todos: los de Rust, las semillas con las once formas de 24 MiB y los seis de Kotlin. Solo cae con 380 MiB.
- **Causa:** `rt21_el_arbol` calcula sus textos a partir de la propia constante.
- **Consecuencia:** el informe dice que caen los cambios de «cada tope con uno de más o de menos», y con este no ocurre. Un cambio por descuido pasaría sin aviso.
- **Arreglo mínimo:** en el test, comparar con el número escrito: `assert_eq!(ARBOL, 274_726_912)`.

### I-1 (Informativo). La duda 2 está incompleta: hay otra familia, y ya está probada
- El informe solo habla de claves `tags` repetidas y dice «calculado, no probado». **Lo he probado**, con 380 000 entradas mínimas. La última columna es la importación completa de la 2.1.2, con `checkCopyData`:

| Además de las mínimas | Datos | Núcleo | 2.1.2 |
|---|---|---|---|
| 440 000 `tags` repetidas (versión 3) | 28,4 MB | acepta | importa |
| 480 000 `tags` repetidas (versión 3) | 28,8 MB | **rechaza** | importa |
| Una lista `entries` repetida, de 60 000 (versión 4) | 27,3 MB | acepta | importa |
| Una lista `entries` repetida, de 80 000 (versión 4) | 28,5 MB | **rechaza** | importa |

- El segundo caso también entra por la vía del JSON suelto de hasta 40 MiB, porque `importText` no mira la versión.
- No cabe en un `.sgbak`: sus datos llegan a 24,75 MiB. Ninguna versión de Clavero lo escribe. No es más grave, pero el límite con nombre debería decir «claves repetidas», no solo `tags`.

### I-2 (Informativo). En datos que los dos rechazan, a veces cambia el código
El núcleo da `Danado` y la 2.1.2 «La copia está dañada…» en estos casos:
- una raíz que es una lista de más de 10 000 en la versión 4;
- `entries` como objeto de más de 10 000 miembros;
- 40 datos mal hechos de 3,3 millones al azar.

Solo cambia la frase que verá la persona. Conviene apuntarlo donde se escriban los textos de importar.

### I-3 (Informativo). Una frase del informe es inexacta
«24 MiB y 4 KiB […] lo más que puede tener una copia». Ese tope es el de los datos **vueltos a escribir**. En crudo caben 24,75 MiB en un `.sgbak` y unos 30 MiB en un JSON suelto. No cambia la conclusión: a 24,75 MiB, con las 381 362 entradas que caben y el resto en claves repetidas, se cuentan 252,8 MB y se acepta.

## Punto por punto

1. **Lo mismo que la 2.1.2.** Con mi generador, contra `readAsImported` y `copyExtraTags`:

| Tope | Qué he probado | Resultado |
|---|---|---|
| 10 000 por lista u objeto | 9 999, 10 000 y 10 001 en los 31 sitios que salen de los descriptores (v3 y v4), y también en listas y objetos desconocidos, `entries` y `tagColors` fuera de sitio | iguales, salvo el código de I-2 |
| Lista de entradas | 10 001 en las versiones 2, 3 y 4, y repetida | iguales |
| Etiquetas sobrantes | 6 681 copias al azar con totales de 9 998 a 10 002, con `tags`, `history`, `entry` y `entries` repetidos, `null` y versiones hondas | 0 diferencias |
| Profundidad | de 13 a 18 en cada clase | se acepta 16 y se rechaza 17 en los dos |
| `\` en un nombre | un escape en cada campo de cada clase, y escapes que no son nombres | iguales |
| Árbol | 183 copias grandes, hasta el 98,65 % del tope de la 2.1.2 | el núcleo rechaza 43, y las 43 las rechaza hoy la importación: 40 por `checkCopyData` y 3 por mala forma |
| Al azar | 3,3 millones (857 152 aceptadas) | ninguna aceptada en un solo lado |

2. **Memoria.**
   - Repetidas las once formas: las cifras salen **exactas**, con 229 579 924 bytes la mayor.
   - La peor que he encontrado son 405 966 entradas sin comas: 244 391 532 reservados y 247 654 172 contados. La 2.1.2 no la importa, porque al volver a escribirla pasa de 24 MiB. Con nueve etiquetas vacías por entrada llega a 255,9 MB, y su árbol tampoco cabe en la 2.1.2 (este último, calculado).
   - En todo lo que se acepta y se lee, lo contado nunca fue menos que lo reservado.
   - **La cuenta y la lectura no discrepan:** en 2 158 001 datos (833 105 leídos), la lista de entradas y 1 892 843 historiales quedaron con la capacidad justa.
3. **Entradas hostiles.**
   - A 24 MiB, la forma tarda como mucho 0,33 s y leer 1,3 s en 19 de las 20 formas de mi prueba de tiempos. La otra es M-1.
   - Con el historial en cuatro niveles, contar tarda 0,3 s.
   - Contar no se sale de la lista cuando los cierres no casan.
   - En 32 bits, las cuentas van en `u64` y ningún índice pasa del final. Es lectura del código: no lo he ejecutado en ARM.
4. **`probarJsonLeer` en negativo.**
   - No está en ninguna `.so` de *release*: compiladas las tres, su nombre no aparece.
   - Solo la llaman los dos tests diferenciales, y el de la 3.8 pasa siempre versiones positivas.
   - Con `Int.MIN_VALUE` no falla: `saturating_abs`.
5. **Código 28.** Coincide en `error.rs:75`, `Codigo.kt:89` y `Nucleo.kt:188`, donde se clasifica entre los errores esperados. No tiene texto propio, como dice el plan. `NucleoPuenteTest` exige del 1 al 28.
6. **Mis cambios a propósito.** 24 cambios distintos en `forma.rs` y `json_leer.rs`:
   - Caen 21: 18 con los tests de Rust o las semillas, la doble cuenta de la barra solo con Kotlin y `ARBOL` a 380 MiB también con Kotlin.
   - No caen tres: `ARBOL` a 300 y a 230 MiB (B-1), y no contar lo que ocupan los tipos de un filtro. Este último son unos bytes, porque se guardan diez como mucho.

**`8a92a6a7`:** B-1, I-1 e I-2 de la 3.8, bien resueltos. El control de campos ya compara `tipo.campo`.

**Las tres dudas:** la 1 y la 3 están bien descritas. La 3 es una condición de verdad para quien importe: hay que volver a sumar las etiquetas después de ajustar. La 2, con I-1.

## No comprobado

- Nada en ART ni en un móvil: ni el tiempo ni lo que redondea el asignador de Android (duda 1).
- M-1 a 24 MiB solo está calculado.
- No he usado Gradle ni `jvm-check`: pasé los tests con el compilador y JUnit sueltos, sobre las clases que ya estaban compiladas en el árbol del autor.
- No he repetido Miri, el *fuzzing* ni `qemu`.

**Aviso:** al probar los cambios, un `git stash` mío quedó unos minutos en la lista compartida del repositorio. Comprobé que era el mío y lo quité. No he tocado los archivos del autor. Mis temporales también están borrados.

## Revisión experto-seguridad-cripto

- La profundidad se mira primero y la forma va antes de reservar nada por los datos (`forma.rs:244`). Los topes son los de la 2.1.2, pero el de 262 MiB no lo fija ningún test (B-1).
- Datos hostiles: M-1 incumple la decisión (a) sobre entradas enormes. Lo demás es lineal, con un factor fijo por nivel de historial.
- RT-25 y RT-26 se conservan, también con claves repetidas.
- El 28 no lleva contenido de la copia. No cambian formatos, primitivas ni borrado.

## Revisión Ingeniero Móvil Senior

- No hay llamadas nativas nuevas, y las tres `.so` de *release* son idénticas a las de `10391340`.
- M-1 importa más en el móvil: la llamada nativa no se puede cancelar y su procesador es más lento.
- Contar antes cuesta poco: la pasada entera, de 0,12 a 0,33 s a 24 MiB en este equipo.

## Revisión Doctor Rust PhD

- No hay `unsafe` nuevo en `nucleo/src` ni recursión. La pila es fija, de 16 niveles, y con cierres de más o textos cortados no se sale.
- `cuantos` usa el mismo código que salta valores y distingue `SinMemoria` de los datos malos (`json_leer.rs:141`).
- M-1 es un `contains` sobre un trozo que no cambia dentro del bucle. El arreglo no toca nada más.

## Textos para el Abogado Digital (revisión final)

Ninguno.
