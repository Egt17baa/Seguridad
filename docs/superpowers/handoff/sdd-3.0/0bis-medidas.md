# Clavero 3.0, parte 0 bis: las medidas

Los criterios B1 a B10 están fijados antes de medir en la §2 del plan (`docs/superpowers/plans/2026-12-22-clavero-3.0-parte-0-bis.md`). Aquí solo se apunta lo que da la CI, con el número de su ejecución.

**Las cifras son de la CI #196** (`51327485358`, `a2ae8904`, 23-12-2026), que midió los diez criterios en una sola pasada. Donde sale otra, se dice. El director dio con ellas el **veredicto A, con condiciones** (`director-0b.10-veredicto.md`, R33-1), y el dueño lo ha aceptado. Falta la pasada de cierre sobre el último commit (R33-4), que además llenará la columna «Por azar» de B6.

**Dónde valen:** un emulador x86_64 con Android 16, Gboard 15.1 y TalkBack 16. Ni arm64, ni un móvil, ni el teclado de un fabricante, ni Android 13 a 15, ni el APK reducido con R8.

| Criterio | Resultado |
|---|---|
| B1, el contrato (16 secuencias, 3 de 3) | **Bien: 16 de 16, 3 de 3 veces.** Las 6 de más de «Propio» (17 a 22), también |
| B2, lo que pide al teclado | **Bien**: «Propio», `0x81` y `0x3000005`; el numérico, `0x12` y `0x3000006`. Los dos, sin texto inicial |
| B3, el teclado no puede releerlo | **Bien**: el propio deja leer 0 unidades; el campo de hoy, 10 de 10 |
| B4, copiar y cortar no sacan nada | **Bien, 3 de 3 veces**: ninguna de las 12 órdenes copia ni corta. En «Buscar», el control, las 12 cambian el portapapeles |
| B5, Gboard en español | **Bien, 3 de 3 veces** |
| B6, lo escrito letra a letra no queda en la memoria de la JVM | **Bien, 3 de 3 veces**: el trozo más largo es de 4, y la puerta, de 8. Lo que vale y lo que no, en «B6» |
| B7, las teclas de adb | **Bien, 3 de 3 veces** |
| B8, lo que se da a la accesibilidad (el nodo, los eventos y escribir con TalkBack encendido) | **Bien, 3 de 3 veces**; la sesión con TalkBack es una sola |
| B9, el diálogo, el foco, «Vaciar» con una composición abierta, el giro, «Siguiente» y el teclado que no tapa | **Bien, 3 de 3 veces** |
| B10, «Medir» (p99 ≤ 16 ms), las órdenes tardías y ningún cierre | **Bien, 3 de 3 veces**: p99 de 99, 98 y 143 µs. Ningún cierre |
| H-8, una tecla por una conexión vieja (por el teclado y en la app) | **Bien, 3 de 3 veces** |
| R-24, lo que el campo pide a Gboard | **Bien**: `0x81`, `0x3000005` |
| Android 13, el mínimo de la 3.0 (B1 a B3 y B7) | **Sin medir todavía.** Véase abajo |

Campos que hubo que recuperar: 0 en los cuatro pasos.

## Lo que ha decidido el dueño (23-12-2026)

- **DO-3: sí, en todos los secretos.** Veredicto A: el campo propio entra en todos los campos secretos de una línea. Los de varias líneas siguen en el campo de hoy (DO-1). Las puertas de R33-5, con los cambios de R34-3, están en los pendientes de la parte 4 del plan general.
- **DO-2: sí, solo con «Ver».** Con «Ver» puesto, TalkBack lee la contraseña, como hoy; oculta, solo recibe puntos. El prototipo no cambia: lo escribe la parte 4 y lo mide en B8.

**Qué tiene que cambiar por DO-2:**

| Dónde | Qué dice hoy | Qué tiene que decir |
|---|---|---|
| Diseño, §6, «Accesibilidad» | «`AccessibilityNodeInfo.setPassword(true)`, el nombre del campo y el número de caracteres. TalkBack no lee el contenido.» | Oculta, el nodo y los eventos llevan solo puntos. Con «Ver» puesto, llevan el texto, como el campo de hoy, y al quitarlo vuelven los puntos |
| Diseño, §6, «Mostrar» | El texto se pide a Rust para pintarlo; «mientras se ve, está en la JVM» | Lo mismo, y además pasa por la JVM y por el servicio de accesibilidad si hay uno encendido |
| B8 (plan de la 0 bis, §2) | Ni el nodo ni los eventos llevan el texto, tampoco con «Ver» | Oculta, igual que hoy. Con «Ver», el nodo lleva el texto. Al ocultarla otra vez, solo puntos |

**Lo medido aquí en B8 es lo de antes de DO-2:** el prototipo no entrega el texto ni con «Ver».

## Se apunta, sin ser puerta

| Qué | «Propio» | «De hoy» |
|---|---|---|
| Fila 14, el salto de línea | (es puerta) | 6 unidades, con el salto |
| Filas 17 a 21: composición abierta y reinicio, otro teclado, lote, pegar y tecla | (son puerta) Bien (la 18 falló en la #184 y se arregló) | 17: 3 unidades en vez de 5; 18 a 21, como lo previsto |
| Fila 22, elegir un sitio que no es el final, borrar y confirmar vacío | 3 unidades, lo previsto | 3 unidades, otra cosa |
| Avisos al teclado tras elegir ese sitio | 0 | 1 |
| Órdenes de copiar que no copian ni en «Buscar» (fuera de B4) | (control) | Mayús+Supr, por adb y por el teclado |
| Flechas, Inicio y Fin (en «Propio», las seis son puerta) | Bien, las seis (abajo salía a «De hoy» en la #185) | Izquierda, antes de la última; Inicio y arriba, al principio; derecha, Fin y abajo, al final |
| «´» y vocal, «´» dos veces, «´» con «b» | `á`; nada; `b` | Lo mismo |
| Un retroceso de Gboard sobre «x😀» | (es puerta: `x`) Bien | `x` |
| Deslizar sobre borrar, y la letra siguiente | **No cambia nada**; al final. Gboard pide 1 sitio, para elegir hasta el final, se le rechaza, y no manda ningún texto vacío. Queda como diferencia con nombre (R22-1) | **Lo borra todo**; sola |
| Mantener pulsada 3 s la tecla de borrar de Gboard, con 60 letras: cuántas quedan (R22-1) | **8**, las tres veces | 13 una vez y 10 dos |
| Deslizar sobre el espacio, y la letra siguiente | No cambia nada; al final. Gboard pide 6 sitios y se rechazan | No cambia nada; al principio |
| R16-15: borrados y retrocesos de Gboard con una composición abierta (si hay alguno, vuelve al director) | **0**: Gboard no compone aquí. Pide 21 sitios que se rechazan | (no se cuenta) |
| Palabras en la tira de Gboard con «cas» escrito («Buscar», de comparación) | 0 | 0 (también 0 en «Buscar»: la comparación no prueba nada) |
| Volver a «Propio» sin tocarlo: si escribe | Tras un diálogo, la persiana u otra app, **sí, 3 de 3**; tras quitarle el foco, no, 3 de 3 | |
| Tabuladores de «De hoy» a «Propio 2» | | 2, las tres veces |
| Con TalkBack, tabuladores hasta «Propio» al abrir la pantalla | 0: ya tiene el foco, 3 de 3 | |
| Pintar 60 cambios con 4 095 unidades, oculto y con «Ver» (`gfxinfo`; el emulador pinta sin tarjeta gráfica) | Mediana de 44 a 46 ms y p99 de 61 a 89 ms | Mediana de 93 a 97 ms y p99 de 125 a 150 ms |
| Eventos de accesibilidad de texto y de selección al escribir 10 letras (y en el propio, borrar una) | 11 y 0 | (un campo de Android) 10 y 10 |
| Sesiones de autorrelleno nuevas al tocar el campo y escribir (U-4 de la 0b.9) | **0, las tres veces**. Vale porque el control, un campo normal de Android, da 1 las tres veces (V-2) | |
| Si quien usa TalkBack echa en falta el evento de selección | Solo se sabe escuchándolo en un móvil | |

## B6

Se buscan los 24 caracteres escritos en el volcado del montón de Java. Cada celda es el **trozo más largo** y, entre paréntesis, **cuántas veces sale entero**; tras el punto y coma, cuántas **letras sueltas** salen seguidas y en su orden. El peor de tres volcados.

| Campo y cómo se escribe | Escrito, antes de recolectar | Escrito, después | Vaciado, antes | Vaciado, después |
|---|---|---|---|---|
| «De hoy», letra a letra (el control) | 24 (3); 21 | 24 (2); 2 | 24 (2); 2 | 4 (0); 2 |
| **«Propio», letra a letra (la puerta)** | **4 (0); 24** | **4 (0); 2** | **4 (0); 2** | **4 (0); 2** |
| «Propio», en composición | 24 (1); 2 | 4 (0); 2 | 4 (0); 2 | 4 (0); 2 |
| «Propio», pegado | 24 (1); 2 | 4 (0); 2 | 4 (0); 2 | 4 (0); 2 |
| «Propio», con «Ver» (a medias, 4 (0); 12) | 4 (0); 12 | 4 (0); 2 | 4 (0); 2 | 4 (0); 2 |
| «Propio», con Gboard | 4 (0); 13 | 4 (0); 3 | 4 (0); 3 | 4 (0); 3 |

**Los controles valen:** el campo de hoy sale entero. «Basura» se ve en 39 de 39 volcados sin recolectar, y la que se soltó antes de la primera letra, en 18 de 18, así que esos volcados ven también lo que se soltó mientras se escribía. Después de recolectar ya no está, 36 de 36.

**Lo que se puede decir:**
- Escrita letra a letra en «Propio», la contraseña no sale entera, ni en un trozo de 8 o más, en ninguno de los cuatro volcados, las tres veces.
- En el campo de hoy sigue entera tras recolectar (2 veces) y tras vaciarlo, antes de recolectar (2 veces).

**Lo que no se puede decir (R33-2):**
- **Que las letras no queden en la memoria.** Antes de recolectar, las 24 están en el montón una a una y en su orden. Un volcado tomado en ese rato permitiría recomponer la contraseña. Tras recolectar quedan 2 o 3 seguidas. No es puerta.
- **Que el texto no pase entero nunca.** En composición y pegado sale entero **una vez** antes de recolectar, y ninguna después, como preveía la §2 del plan.
- **Que los trozos de 4 sean azar.** Es lo que cabe esperar: en 60 MB de contenido de *jars*, 40 de 50 patrones que nadie escribió dan 4 como máximo (V-1 de `tarea-0b.9-repaso.md`). Pero la #196 no llevaba el patrón de comparación, y por eso su aviso «MIRAR ANTES DEL VEREDICTO» saltó con los trozos de 4. La columna «Por azar» la llena la pasada de cierre.
- **Nada de la memoria nativa, la pila, ni los procesos del teclado y del sistema.** Aquí no se miran.

Ningún texto público dice «no deja la contraseña en la memoria» (R-8 del Abogado).

La #194 dio la misma tabla con la puerta en 3 en vez de 4. Tenía tres huecos que la #196 ya no tiene: pedía «Basura» después de escribir (U-1), no contaba las letras sueltas (U-2) y no comprobaba qué se había escrito (U-5).

## Android 13, el mínimo de la 3.0

**Sin medir todavía.** Una pasada reducida, B1 a B3 y B7, con un solo intento, y no bloquea nada (R34-3). Si no mide, lo hace la parte 4, que de todos modos mide el campo en Android 13 y en el más alto.

**Android 9: un intento que no midió, y ya no aplica.** En la #197 (`51332705223`, API 28, x86_64) el guion no encontró los campos en la pantalla, tampoco los de los controles. No dice nada del campo, ni a favor ni en contra. La causa no se ha buscado, porque el dueño eligió Android 13 como mínimo.

## Pasadas anteriores

Los mismos criterios salieron bien antes, por partes: B1 a B3, B4 y B7 en la #188; B5, en la #185 y la #188; B8, en la #192; B9 y B10, en la #192 y la #194; B6, en la #194, con los huecos dichos arriba.
