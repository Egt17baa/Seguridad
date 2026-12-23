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
| B8, lo que se da a la accesibilidad (el nodo, los eventos y escribir con TalkBack encendido) | Sin medir: guion hecho en la 0b.8 | |
| B9, el diálogo, el foco, «Vaciar» con una composición abierta, el giro, «Siguiente» y el teclado que no tapa | Sin medir: guion hecho en la 0b.8 | |
| B10, «Medir» (p99 ≤ 16 ms), las órdenes tardías y ningún cierre | Sin medir: guion hecho en la 0b.8 | |
| B6 | Tarea 0b.9 | |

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
| Mantener pulsada 3 s la tecla de borrar de Gboard, con 60 letras: cuántas quedan (R22-1) | Sin medir | Sin medir | |
| Deslizar sobre el espacio, y la letra siguiente | No cambia nada; al final. Gboard pide 6 sitios y se rechazan | No cambia nada; al principio | #188 |
| R16-15: borrados y retrocesos de Gboard con una composición abierta (si hay alguno, vuelve al director) | **0**: Gboard no compone aquí. Pide 21 sitios que se rechazan | (no se cuenta) | #185 |
| Palabras en la tira de Gboard con «cas» escrito («Buscar», de comparación) | 0 | 0 (también 0 en «Buscar»: la comparación no prueba nada) | #185 |
| Volver a «Propio» tras quitarle el foco, un diálogo, la persiana u otra app: si escribe sin tocarlo | Sin medir (0b.8) | | |
| Tabuladores de «De hoy» a «Propio 2» | | Sin medir (0b.8) | |
| Pintar 60 cambios con 4 095 unidades, oculto y con «Ver» (`gfxinfo`; el emulador pinta sin tarjeta gráfica) | Sin medir (0b.8) | Sin medir (0b.8) | |
| Eventos de accesibilidad de texto y de selección al escribir 10 letras | Sin medir (0b.8) | (se compara con un campo de Android) | |
| Líneas de `dumpsys autofill` que nombran la app | Sin medir (0b.8) | | |
| Si quien usa TalkBack echa en falta el evento de selección | Solo se sabe escuchándolo en un móvil | | |
