# Clavero 3.0, parte 0 bis: las medidas

Los criterios B1 a B10 están fijados antes de medir en la §2 del plan (`docs/superpowers/plans/2026-12-22-clavero-3.0-parte-0-bis.md`). Aquí solo se apunta lo que da la CI, con el número de su ejecución.

| Criterio | Resultado | Ejecución |
|---|---|---|
| B1, el contrato (16 secuencias, 3 de 3) | **16 de 16, 3 de 3 veces**, antes del arreglo de la fila 18 (se repite con él) | #184, 2.º intento |
| B2, lo que pide al teclado | El numérico, bien: `0x12`, `0x3000006`, sin texto inicial. «Propio», sin medir: lo arrastró la fila 18 | #184 |
| B3, el teclado no puede releerlo | «Propio», sin medir en el resumen: lo arrastró la fila 18. El control, bien: el campo de hoy deja leer 10 de 10 | #184 |
| B4, copiar y cortar no sacan nada | Ninguna de las 12 órdenes copia ni corta, 3 de 3. El menú salió repetido por cómo lo vuelca `uiautomator`: el guion, arreglado; se repite | #185 |
| B5, Gboard en español | **Bien, 3 de 3 veces** | #185 |
| B7, las teclas de adb | «Propio», **bien, 3 de 3 veces**. «De hoy», con Intro, se queda en el campo: ahora es lo que espera su control | #185 |
| R-24, lo que el campo pide a Gboard | **Bien**: `0x81`, `0x3000005` | #185 |
| H-8, una tecla por una conexión vieja (por el teclado y en la app) | **Bien, 3 de 3 veces** | #185 |
| B6, B8, B9 y B10 | Tareas 0b.8 y 0b.9 | |

## Se apunta, sin ser puerta

| Qué | «Propio» | «De hoy» | Ejecución |
|---|---|---|---|
| Fila 14, el salto de línea | (es puerta) | 6 unidades, con el salto | #184 |
| Filas 17 a 21: composición abierta y reinicio, otro teclado, lote, pegar y tecla | (son puerta) 17, bien; **18, fallo del campo, ya arreglado**; 19 a 21, arrastradas, sin medir | 17: 3 unidades en vez de 5; 18 a 21, como lo previsto | #184 |
| Fila 22, elegir un sitio que no es el final, borrar y confirmar vacío | Sin medir (el 0 que dio es del campo sin teclado) | 3 unidades, otra cosa que `abc` | #184 |
| Avisos al teclado tras elegir ese sitio | Sin medir (el 0 no vale por lo mismo; por código tiene que ser 0) | 1 | #184 |
| Órdenes de copiar que no copian ni en «Buscar» (fuera de B4) | (control) | Mayús+Supr, por adb y por el teclado | #185 |
| Flechas, Inicio y Fin (en «Propio», desde ahora, las seis son puerta) | Arriba, al final; **abajo salía a «De hoy»**: arreglado, se repite | Izquierda, antes de la última; Inicio y arriba, al principio; derecha, Fin y abajo, al final | #185 |
| «´» y vocal, «´» dos veces, «´» con «b» | `á`; nada; `b` | Lo mismo | #185 |
| Un retroceso de Gboard sobre «x😀» | (es puerta: `x`) Bien | `x` | #185 |
| Deslizar sobre borrar, y la letra siguiente | **No cambia nada**; al final | **Lo borra todo**; sola | #185 |
| Deslizar sobre el espacio, y la letra siguiente | No cambia nada; al final | No cambia nada; al principio | #185 |
| R16-15: borrados y retrocesos de Gboard con una composición abierta (si hay alguno, vuelve al director) | **0**: Gboard no compone aquí. Pide 21 sitios que se rechazan | (no se cuenta) | #185 |
| Palabras en la tira de Gboard con «cas» escrito («Buscar», de comparación) | 0 | 0 (también 0 en «Buscar»: la comparación no prueba nada) | #185 |
