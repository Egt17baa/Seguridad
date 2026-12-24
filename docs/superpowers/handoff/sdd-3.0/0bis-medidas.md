# Clavero 3.0, parte 0 bis: las medidas

Los criterios B1 a B10 están fijados antes de medir en la §1 del plan (`docs/superpowers/plans/2026-12-22-clavero-3.0-parte-0-bis.md`). Aquí solo se apunta lo que da la CI, con el número de su ejecución.

**Veredicto A, firme** (R41-1, `director-campo-y-bloque-3.md`, 24-12-2026). El campo propio entra en todos los campos secretos de una línea. Falta la revisión final de la parte (tarea 0b.10, paso 4).

**De dónde salen las cifras:**

| CI | Qué midió | Trabajos |
|---|---|---|
| **#210** (`51578915464`, `f7bce598`, 24-12-2026) | La pasada entera: B1 a B10, en Android 13 y en Android 16. Los 15 trabajos que corrieron, en verde | `159431344453` (Android 13) y `159431344525` (Android 16) |
| **#208** (`51476597406`, `f1eb434a`, 24-12-2026) | Solo la fila 18, repetida, y B11 | `159097588919` (Android 13) y `159097589010` (Android 16) |

**Dónde valen:** dos emuladores x86_64 con páginas de 4 KB: Android 13 (API 33) con Gboard 12.4 y TalkBack 14.2, y Android 16 (API 36) con Gboard 15.1 y TalkBack 16.0.

## Los criterios (#210)

| Criterio | Android 13 | Android 16 |
|---|---|---|
| B1, el contrato (16 secuencias) | **Bien: 16 de 16, 3 de 3 veces.** Las 6 de más de «Propio» (17 a 22), también | Igual |
| B2, lo que pide al teclado | **Bien**: «Propio», `0x81` y `0x3000005`; el numérico, `0x12` y `0x3000006`. Los dos, sin texto inicial | Igual |
| B3, el teclado no puede releerlo | **Bien**: el propio deja leer 0 unidades; el campo de hoy, 10 de 10 | Igual |
| B4, copiar y cortar no sacan nada | **Bien, 3 de 3**: ninguna de las 12 órdenes copia ni corta. En «Buscar», el control, las 12 cambian el portapapeles | Igual |
| B5, Gboard en español | **Bien, 3 de 3** | Igual |
| B6, lo escrito letra a letra no queda en la memoria de la JVM (la puerta, trozos de menos de 8) | **Bien, 3 de 3**: el trozo más largo es de 4 | **Bien, 3 de 3**: de 3 |
| B7, las teclas de adb | **Bien, 3 de 3** | Igual |
| B8, lo que se da a la accesibilidad (el nodo, los eventos y escribir con TalkBack encendido) | **Bien, 3 de 3**; la sesión con TalkBack es una sola. El nombre lo dicen la vista y un test, no el volcado: véase «Límites» | **Bien, 3 de 3** |
| B9, el diálogo, el foco, «Vaciar» con una composición abierta, el giro, «Siguiente» y el teclado que no tapa | **Bien, 3 de 3** | Igual |
| B10, «Medir» (p99 de 16 ms como mucho), las órdenes tardías y ningún cierre | **Bien, 3 de 3**: p99 de 102, 76 y 82 µs | **Bien, 3 de 3**: 75, 96 y 79 µs |
| H-8, una tecla por una conexión vieja | **Bien, 3 de 3** | Igual |
| R-24, lo que el campo pide a Gboard | **Bien**: `0x81`, `0x3000005` | Igual |

En las dos versiones: ningún campo que recuperar, ninguna pérdida de foco que el guion no pidiera y ningún cierre.

## La fila 18 y B11 (#208)

La fila 18 cambia de teclado con una composición abierta.

| Dónde | Android 13 | Android 16 |
|---|---|---|
| «Propio» de borde a borde, como la app | 60 veces; pierde el foco, 0 | 30 veces; 0 |
| «Propio del diálogo» | 10 veces; 0 | 10 veces; 0 |
| «Propio» en la ventana antigua, a propósito | 20 veces; pierde el foco, **7** | No se mide |

- **La causa:** en Android 13, `View.sizeChange` quita el foco a una vista que se queda sin alto. Las 7 pérdidas son esa. `FocoSinAltoTest` la fuerza, en Android 13 y 16.
- **B11, al perder el foco el teclado deja de verse:** 7 de 7. Un toque devuelve el campo, 7 de 7.
- **Lo que B11 no ha visto:** un diálogo. Ahí no hubo ninguna pérdida, y es puerta de la parte 4 (R41-2).

## Límites (R41-1)

- **Solo emuladores x86_64.** Nada de un móvil, de arm64 ni de armv7.
- **Sin R8.** La variante hereda de la de depuración. La parte 4 mide sobre el APK de *release*.
- **Solo Gboard y el teclado de prueba.** Ningún teclado de fabricante ni uno físico.
- **Android 14 y 15, sin medir.**
- **El campo que no reaccionaba en la #202 sigue sin causa.** No se ha repetido en 15 pérdidas (8 en la #204 y 7 en la #208), y eso no prueba que no vuelva.
- **M-1: una conexión caída podría no curarse tocando** (R41-3). No se conoce un camino real hasta ella. El prototipo no se toca; el campo definitivo lleva dos curas.
- **TalkBack, sin oír.** Se ven los nodos y los eventos, no lo que dice.
- **En Android 13 el nombre del campo no se ve desde fuera de la app:** el volcado de `uiautomator` no escribe nombres. Lo dicen la propia vista y `NombreParaTalkBackTest`. Por leer esa falta como un campo sin nombre salió en rojo la #209.

## Lo que ha decidido el dueño (23-12-2026)

- **DO-3: sí, en todos los secretos.** Veredicto A: el campo propio entra en todos los campos secretos de una línea. Los de varias líneas siguen en el campo de hoy (DO-1). Las puertas de R33-5, con los cambios de R34-3, están en los pendientes de la parte 4 del plan general.
- **DO-2: sí, solo con «Ver».** Con «Ver» puesto, TalkBack lee la contraseña, como hoy; oculta, solo recibe puntos. El prototipo no cambia: lo escribe la parte 4 y lo mide en B8.

**Qué tiene que cambiar por DO-2:**

| Dónde | Qué dice hoy | Qué tiene que decir |
|---|---|---|
| Diseño, §6, «Accesibilidad» | «`AccessibilityNodeInfo.setPassword(true)`, el nombre del campo y el número de caracteres. TalkBack no lee el contenido.» | Oculta, el nodo y los eventos llevan solo puntos. Con «Ver» puesto, llevan el texto, como el campo de hoy, y el nodo **no** va marcado como contraseña (R41-4). Al quitarlo vuelven los puntos |
| Diseño, §6, «Mostrar» | El texto se pide a Rust para pintarlo; «mientras se ve, está en la JVM» | Lo mismo, y además pasa por la JVM y por el servicio de accesibilidad si hay uno encendido |
| B8 (plan de la 0 bis, §1) | Ni el nodo ni los eventos llevan el texto, tampoco con «Ver» | Oculta, igual que hoy. Con «Ver», el nodo lleva el texto. Al ocultarla otra vez, solo puntos |

**Lo medido aquí en B8 es lo de antes de DO-2:** el prototipo no entrega el texto ni con «Ver».

## Se apunta, sin ser puerta

De la #210. Con una sola cifra, es la misma en Android 13 y en Android 16.

| Qué | «Propio» | «De hoy» |
|---|---|---|
| Fila 14, el salto de línea | (es puerta) | 6 unidades, con el salto |
| Filas 17 a 21: composición abierta y reinicio, otro teclado, lote, pegar y tecla | (son puerta) Bien | 17: 3 unidades en vez de 5; 18 a 21, como lo previsto |
| Fila 22, elegir un sitio que no es el final, borrar y confirmar vacío | 3 unidades, lo previsto | 3 unidades, otra cosa |
| Avisos al teclado tras elegir ese sitio | 0 | 1 |
| Órdenes de copiar que no copian ni en «Buscar» (fuera de B4) | (control) | Mayús+Supr, por adb y por el teclado |
| Flechas, Inicio y Fin | (son puerta) Bien, las seis | Izquierda, antes de la última; Inicio y arriba, al principio; derecha, Fin y abajo, al final |
| «´» y vocal, «´» dos veces, «´» con «b» | `á`; nada; `b` | Lo mismo |
| Un retroceso de Gboard sobre «x😀» | (es puerta: `x`) Bien | `x` |
| Deslizar sobre borrar, y la letra siguiente | **No cambia nada**; al final. Gboard pide 1 sitio, para elegir hasta el final, se le rechaza, y no manda ningún texto vacío. Diferencia con nombre (R22-1) | **Lo borra todo**; sola |
| Mantener pulsada 3 s la tecla de borrar de Gboard, con 60 letras: cuántas quedan (R22-1) | Android 13: 9 dos veces y 8 una. Android 16: 9 las tres | Android 13: 10 dos veces y 11 una. Android 16: 11 dos veces y 10 una |
| Deslizar sobre el espacio, y la letra siguiente | No cambia nada; al final. Gboard pide 6 sitios y se rechazan | No cambia nada; al principio |
| R16-15: borrados y retrocesos de Gboard con una composición abierta | **0**: Gboard no compone aquí. Pide 21 sitios que se rechazan | (no se cuenta) |
| Palabras en la tira de Gboard con «cas» escrito | 0 | 0 (también 0 en «Buscar»: la comparación no prueba nada) |
| Volver a «Propio» sin tocarlo: si escribe | Tras un diálogo, la persiana u otra app, **sí, 3 de 3**; tras quitarle el foco, no, 3 de 3 | |
| Tabuladores de «De hoy» a «Propio 2» | | 2, las tres veces |
| Con TalkBack, tabuladores hasta «Propio» al abrir la pantalla | **Android 13: 1**, 3 de 3. Android 16: 0, 3 de 3 | |
| Pintar 60 cambios con 4 095 unidades, oculto y con «Ver» (`gfxinfo`; el emulador pinta sin tarjeta gráfica) | Android 13: mediana de 40 a 44 ms y p99 de 65 a 77 ms. Android 16: de 44 a 46 ms y de 65 a 89 ms | Android 13: mediana de 85 ms y p99 de 121 a 129 ms. Android 16: de 93 a 97 ms y de 121 a 129 ms |
| Eventos de accesibilidad de texto y de selección al escribir 10 letras (y en el propio, borrar una) | 11 y 0 | (un campo de Android) 10 y 10 |
| Sesiones de autorrelleno nuevas al tocar el campo y escribir (U-4 de la 0b.9) | **0, las tres veces**. Vale porque el control, un campo normal de Android, da 1 las tres veces (V-2) | |
| Si quien usa TalkBack echa en falta el evento de selección | Solo se sabe escuchándolo en un móvil | |

## B6

Se buscan los 24 caracteres escritos en el volcado del montón de Java. Cada celda es el **trozo más largo** y, entre paréntesis, **cuántas veces sale entero**; tras el punto y coma, cuántas **letras sueltas** salen seguidas y en su orden. El peor de tres volcados.

**Android 13:**

| Campo y cómo se escribe | Escrito, antes de recolectar | Escrito, después | Vaciado, antes | Vaciado, después | Por azar |
|---|---|---|---|---|---|
| «De hoy», letra a letra (el control) | 24 (3); 22 | 24 (2); 2 | 24 (2); 2 | 4 (0); 2 | 3 |
| **«Propio», letra a letra (la puerta)** | **4 (0); 24** | **4 (0); 2** | **4 (0); 2** | **4 (0); 2** | 4 |
| «Propio», en composición | 24 (1); 2 | 4 (0); 2 | 4 (0); 2 | 4 (0); 2 | 4 |
| «Propio», pegado | 24 (1); 3 | 4 (0); 3 | 4 (0); 3 | 4 (0); 3 | 3 |
| «Propio», con «Ver» (a medias, 3 (0); 13) | 3 (0); 13 | 3 (0); 2 | 3 (0); 2 | 3 (0); 2 | 4 |
| «Propio», con Gboard | 4 (0); 12 | 4 (0); 3 | 4 (0); 3 | 4 (0); 3 | 4 |

**Android 16:**

| Campo y cómo se escribe | Escrito, antes de recolectar | Escrito, después | Vaciado, antes | Vaciado, después | Por azar |
|---|---|---|---|---|---|
| «De hoy», letra a letra (el control) | 24 (3); 21 | 24 (2); 2 | 24 (2); 2 | 3 (0); 2 | 4 |
| **«Propio», letra a letra (la puerta)** | **3 (0); 22** | **3 (0); 2** | **3 (0); 2** | **3 (0); 2** | 4 |
| «Propio», en composición | 24 (1); 3 | 4 (0); 3 | 4 (0); 3 | 4 (0); 3 | 4 |
| «Propio», pegado | 24 (1); 3 | 3 (0); 2 | 3 (0); 2 | 3 (0); 2 | 4 |
| «Propio», con «Ver» (a medias, 3 (0); 12) | 3 (0); 12 | 3 (0); 2 | 3 (0); 2 | 3 (0); 2 | 3 o 4 |
| «Propio», con Gboard | 4 (0); 11 | 4 (0); 2 | 4 (0); 2 | 4 (0); 2 | 4 |

«Por azar» es el trozo más largo de otros 24 caracteres que nadie escribe, buscados en los mismos volcados: como mucho, 4.

**Los controles valen, en las dos versiones:** el campo de hoy sale entero. «Basura» se ve en 39 de 39 volcados sin recolectar, y la que se soltó antes de la primera letra, en 18 de 18, así que esos volcados ven también lo que se soltó mientras se escribía. Después de recolectar ya no está, 36 de 36.

**Lo que se puede decir:**
- Escrita letra a letra en «Propio», la contraseña no sale entera, ni en un trozo de 8 o más, en ninguno de los cuatro volcados, las tres veces.
- Los trozos de 3 y 4 de «Propio» no pasan de lo que da el azar (4).
- En el campo de hoy sigue entera tras recolectar (2 veces) y tras vaciarlo, antes de recolectar (2 veces).

**Lo que no se puede decir (R33-2):**
- **Que las letras no queden en la memoria.** Antes de recolectar están en el montón una a una y en su orden: las 24 en Android 13 y 22 seguidas en Android 16. Un volcado tomado en ese rato permitiría recomponer la contraseña. Tras recolectar quedan 2 o 3 seguidas. No es puerta.
- **Que el texto no pase entero nunca.** En composición y pegado sale entero **una vez** antes de recolectar, y ninguna después, como preveía la §2 del plan.
- **Nada de la memoria nativa, la pila, ni los procesos del teclado y del sistema.** Aquí no se miran.

Ningún texto público dice «no deja la contraseña en la memoria» (R-8 del Abogado).

## Pasadas anteriores

- **#196** (`51327485358`, `a2ae8904`, 23-12-2026): los diez criterios, bien, solo en Android 16. Con ella se dio el veredicto A con condiciones (R33-1). No llevaba el patrón de «Por azar».
- **#199 y #202:** en Android 13, la fila 18 en rojo. Llevaron a buscar la causa (`tarea-0b.10-fila18-causa.md`) y a suspender el veredicto (R39).
- **#209** (`51488044403`): Android 16, bien; Android 13, rojo solo por el nombre del nodo en B8, que era de la medida (`tarea-0b.10-arreglos.md`).
- **#197, Android 9:** no llegó a medir, y ya no aplica: el mínimo de la 3.0 es Android 13.
- **Por partes, en Android 16:** B1 a B3, B4 y B7 en la #188; B5, en la #185 y la #188; B8, en la #192; B9 y B10, en la #192 y la #194; B6, en la #194, con huecos que la #196 cerró.
