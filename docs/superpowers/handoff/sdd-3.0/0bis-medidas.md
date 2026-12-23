# Clavero 3.0, parte 0 bis: las medidas

Los criterios B1 a B10 están fijados antes de medir en la §2 del plan (`docs/superpowers/plans/2026-12-22-clavero-3.0-parte-0-bis.md`). Aquí solo se apunta lo que da la CI, con el número de su ejecución.

| Criterio | Resultado | Ejecución |
|---|---|---|
| B1, el contrato (16 secuencias, 3 de 3) | **16 de 16, 3 de 3 veces**, ya con el arreglo de la fila 18. Las 6 de más de «Propio» (17 a 22), también | #188 |
| B2, lo que pide al teclado | **Bien**: «Propio», `0x81` y `0x3000005`; el numérico, `0x12` y `0x3000006`. Los dos, sin texto inicial | #188 |
| B3, el teclado no puede releerlo | **Bien**: el propio deja leer 0 unidades; el campo de hoy, 10 de 10 | #188 |
| B4, copiar y cortar no sacan nada | **Bien, 3 de 3 veces**: ninguna de las 12 órdenes copia ni corta, y el menú es el esperado | #188 |
| B5, Gboard en español | **Bien, 3 de 3 veces** | #185, #188 |
| B7, las teclas de adb | **Bien, 3 de 3 veces** | #188 |
| R-24, lo que el campo pide a Gboard | **Bien**: `0x81`, `0x3000005` | #185, #188 |
| H-8, una tecla por una conexión vieja (por el teclado y en la app) | **Bien, 3 de 3 veces** | #185, #188 |
| B8, lo que se da a la accesibilidad (el nodo, los eventos y escribir con TalkBack encendido) | **Bien, 3 de 3 veces**, los eventos campo a campo (S-1); la sesión con TalkBack es una sola | #192 |
| B9, el diálogo, el foco, «Vaciar» con una composición abierta, el giro, «Siguiente» y el teclado que no tapa | **Bien, 3 de 3 veces.** Con el hueco de T-1 cerrado, 0 campos recuperados en las cuatro partes de la #194 | #192, #194 |
| B10, «Medir» (p99 ≤ 16 ms), las órdenes tardías y ningún cierre | **Bien, 3 de 3 veces**: p99 de 93, 86 y 89 µs en la #192. En la #194, las seis órdenes tardías dan `hecho`, 3 de 3 (T-4), y ningún cierre con el contador que no puede callar (T-2) | #192, #194 |
| B6, lo escrito letra a letra no queda en la memoria de la JVM | **Medido, sin veredicto** (es del director, con la pasada nueva). La puerta da bien 3 de 3 veces; las cifras y lo que valen, en «B6 en la #194» | #194 |

## Se apunta, sin ser puerta

| Qué | «Propio» | «De hoy» | Ejecución |
|---|---|---|---|
| Fila 14, el salto de línea | (es puerta) | 6 unidades, con el salto | #184 |
| Filas 17 a 21: composición abierta y reinicio, otro teclado, lote, pegar y tecla | (son puerta) **Bien** (la 18 falló en la #184 y se arregló) | 17: 3 unidades en vez de 5; 18 a 21, como lo previsto | #188 |
| Fila 22, elegir un sitio que no es el final, borrar y confirmar vacío | `abc`, lo previsto | 3 unidades, otra cosa que `abc` | #188 |
| Avisos al teclado tras elegir ese sitio | 0 | 1 | #188 |
| Órdenes de copiar que no copian ni en «Buscar» (fuera de B4) | (control) | Mayús+Supr, por adb y por el teclado | #185 |
| Flechas, Inicio y Fin (en «Propio», desde ahora, las seis son puerta) | **Bien, las seis** (abajo salía a «De hoy» en la #185) | Izquierda, antes de la última; Inicio y arriba, al principio; derecha, Fin y abajo, al final | #188 |
| «´» y vocal, «´» dos veces, «´» con «b» | `á`; nada; `b` | Lo mismo | #185 |
| Un retroceso de Gboard sobre «x😀» | (es puerta: `x`) Bien | `x` | #185 |
| Deslizar sobre borrar, y la letra siguiente | **No cambia nada**; al final. Gboard pide 1 sitio, para elegir hasta el final, se le rechaza, y no manda ningún texto vacío. Queda como diferencia con nombre (R22-1) | **Lo borra todo**; sola | #188 |
| Mantener pulsada 3 s la tecla de borrar de Gboard, con 60 letras: cuántas quedan (R22-1) | **8**, las tres veces (9 en la #190) | 11, 11 y 10 (10, 10 y 9 en la #190) | #192 |
| Deslizar sobre el espacio, y la letra siguiente | No cambia nada; al final. Gboard pide 6 sitios y se rechazan | No cambia nada; al principio | #188 |
| R16-15: borrados y retrocesos de Gboard con una composición abierta (si hay alguno, vuelve al director) | **0**: Gboard no compone aquí. Pide 21 sitios que se rechazan | (no se cuenta) | #185 |
| Palabras en la tira de Gboard con «cas» escrito («Buscar», de comparación) | 0 | 0 (también 0 en «Buscar»: la comparación no prueba nada) | #185 |
| Volver a «Propio» sin tocarlo: si escribe | Tras un diálogo, la persiana u otra app, **sí, 3 de 3**; tras quitarle el foco, no, 3 de 3 | | #192 |
| Tabuladores de «De hoy» a «Propio 2» | | 2, las tres veces | #192 |
| Con TalkBack, tabuladores hasta «Propio» al abrir la pantalla | 0: ya tiene el foco, 3 de 3 | | #192 |
| Pintar 60 cambios con 4 095 unidades, oculto y con «Ver» (`gfxinfo`; el emulador pinta sin tarjeta gráfica) | Mediana de 44 a 48 ms y p99 de 61 a 85 ms | Mediana de 93 a 97 ms y p99 de 125 a 150 ms | #192 |
| Eventos de accesibilidad de texto y de selección al escribir 10 letras (y en el propio, borrar una) | 11 y 0 | (un campo de Android) 10 y 10 | #192 |
| Sesiones de autorrelleno nuevas al tocar el campo y escribir (U-4 de la 0b.9), con un campo normal de Android como control | Sin medir | | |
| Si quien usa TalkBack echa en falta el evento de selección | Solo se sabe escuchándolo en un móvil | | |

## B6 en la #194

El trozo más largo de los 24 caracteres escritos y, entre paréntesis, cuántas veces salió entero. El peor de tres volcados.

| Campo y cómo se escribe | Escrito, antes de recolectar | Escrito, después | Vaciado, antes | Vaciado, después |
|---|---|---|---|---|
| «De hoy», letra a letra (el control) | 24 (3) | 24 (2) | 24 (2) | 4 (0) |
| **«Propio», letra a letra (la puerta)** | **3 (0)** | **3 (0)** | **3 (0)** | **3 (0)** |
| «Propio», en composición | 24 (1) | 4 (0) | 4 (0) | 4 (0) |
| «Propio», pegado | 24 (1) | 4 (0) | 4 (0) | 4 (0) |
| «Propio», con «Ver» (a medias, 4) | 4 (0) | 4 (0) | 4 (0) | 4 (0) |
| «Propio», con Gboard | 4 (0) | 4 (0) | 4 (0) | 4 (0) |

«Basura»: 39 de 39 volcados sin recolectar la ven; después de recolectar no está, 36 de 36.

**Lo que valen estas cifras:**
- **Valen para lo que sigue referenciado.** El guion de la #194 pedía «Basura» después de escribir (U-1), así que las columnas de antes de recolectar no prueban que no se soltara una copia mientras se escribía.
- **No dicen nada de las letras sueltas**, que el teclado entrega una a una (U-2). La #194 no las contaba.
- **Los trozos de 4 no llegan a la puerta** (8 o más), y **un trozo de 4 es lo normal por azar**: en 60 MB de contenido de *jars*, 40 de 50 patrones que nadie escribió dan 4 como máximo (V-1 de `tarea-0b.9-repaso.md`). Encajan con el azar, pero esta pasada no lo comprobaba. Desde la ejecución siguiente a la #196, otro patrón que no se escribe da esa cifra al lado.
- **La #194 no comprobaba qué había escrito** en «Propio», solo que eran 24 unidades (U-5).

La pasada nueva repite la tabla con los cuatro cambios.
