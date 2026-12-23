# El director: el cierre de la parte P

**Veredicto: P no se cierra todavía con la #193. Se cierra, sin volver a mí, cuando se cumplan las cuatro condiciones de R29-3.** La unión puede hacerse ya, y es lo que desbloquea el resto.

Solo lectura. He leído los informes, el plan de P (su «Cierre de la parte», líneas 519-525) y el diff `d86a020d..c9ff1f8e`. He consultado la #193 por la API: todos los trabajos de P están en verde (`build`, `jvm-check`, `nucleo`, `reproducible`, `ensayo-firma`, `ensayo-publicar`, los emuladores), los cinco de publicar saltados como deben, y solo sigue en marcha `emulador-campo`, que es del 0 bis. No he ejecutado ninguna suite.

## R29-1. La CI que vale es la de la unión, no la #193

- **Porqué:** `c9ff1f8e` no es un commit de documentos. Cambia `scripts/publicar/publicar.py` en la lectura de **todas** las respuestas de GitHub (`sin_repetidas`) y en la comprobación de los revisores, además de `ensayo-publicar.py` y `PublicarTest.kt`. El repaso lo aprobó leyendo y con sus propias pruebas, pero dice que no pasó las suites, los 63 controles ni `PublicarTest`. Solo los ha ejecutado el autor.
- **La propuesta del coordinador vale:** la CI a mano sobre el commit de la unión lo lleva dentro y lo prueba donde va a vivir. Tienen que salir en verde `build`, `jvm-check`, `nucleo`, `reproducible`, `ensayo-firma` y `ensayo-publicar`.
- **Si la #193 acabara en rojo** por algo que no sea `emulador-campo`, se mira antes de unir.
- **Coste si es un error:** un rojo en la unión es más difícil de atribuir. Regla: `emulador-campo` y `prueba-campo` son del 0 bis; lo demás, de P o de la unión.

## R29-2. La unión: ya, con la 0b.9 en su commit, y con un repaso propio

- **Orden:**
  1. En el árbol de P se une la línea principal.
  2. CI a mano sobre ese commit (nunca `main`). Sirve a la vez para P, T-1, T-2 y la 0b.9.
  3. Repaso de la unión.
  4. La línea principal avanza a ese commit entre dos tareas del 0 bis. La 0b.10 sigue encima.
  5. Los carriles de la parte 2 la unen en su siguiente cambio de tarea.
- **Quién la repasa:** un revisor nuevo, que no sea autor de P ni del 0 bis, con un encargo cerrado:
  - la resolución de `README.md` y de `WorkflowHardeningTest.kt`;
  - que de P no se pierde nada: el diff de la unión contra `c9ff1f8e` en `scripts/publicar/`, `build-apk.yml` y los tests de P solo trae líneas del 0 bis, y al revés para la zona del 0 bis;
  - que `WorkflowHardeningTest` no tiene menos tests ni menos bloques fijados que cada padre.
- **Vuelve a mí** solo si para unir hubo que cambiar o aflojar una regla de `WorkflowHardeningTest`, o si sale un Medio o más.
- **Porqué:** ese test es el que fija el flujo de publicación. Un conflicto mal resuelto ahí puede dejar una regla fuera sin que nada se ponga rojo.
- **Coste si es un error:** una regla del flujo perdida, que no se notaría hasta la auditoría.

## R29-3. Qué es puerta del cierre de P y qué no

**Puerta del cierre (todo de agentes, nada del dueño):**
1. La unión repasada (R29-2).
2. La CI de la unión en verde (R29-1).
3. La pasada de cierre de R29-4, sin Críticos, Altos ni Medios abiertos.
4. El visto bueno corto del Abogado sobre lo ya aplicado de `abogado-P.10.md`, con la coma de N-4.

Con las cuatro, P queda cerrada y se levanta RP-22. Aun así no hay nada que firmar hasta que la 3.0 esté en `main`.

**No es puerta de P:**

| Qué | De qué es puerta |
|---|---|
| La prueba `VACIO` | Del cierre de C-3 (R27-2) y de poner los secretos nuevos. Se hace en cuanto el dueño dé el permiso de la rama; se sube solo ese archivo (I-2 del repaso) |
| Crear `publicacion` y repasar los ajustes (paso 6) | De la primera ejecución a mano desde `main`. `puerta.sh` se para si falta |
| Los cuatro secretos nuevos en `firma` | De esa misma ejecución, en la parte 7 y después de `VACIO` y de R29-4 (b) |
| La ejecución a mano desde `main` (paso 8) y la prueba del dueño con sus copias | De la etiqueta `v3.0.0` |
| Las notas de `v3.0.0` y RO-1 | De la parte 7 |
| El caso D y las copias reales de cada 2.x (R28-5) | De la parte 3 y del APK final |

- **Dos comprobaciones más para el repaso de ajustes del dueño:** las *deploy keys* y las aplicaciones de GitHub con permiso de escritura. `ejecuciones-firma-antigua.md` dice que no se han mirado. Si aparece algo, vuelve al Abogado (su O-3).
- **La copia de la clave:** en el cierre de cada parte, el dueño abre su copia del almacén y mira la huella (R27-1). Son treinta segundos. Hasta la parte 7 es lo único que prueba que la clave nueva sigue en sus manos.
- **Porqué:** la primera firma real necesita el flujo en `main`, y eso llega con el PR único de la 3.0. Atar el cierre de P a pasos del dueño lo dejaría abierto meses sin proteger nada.
- **Coste si es un error:** un ajuste mal puesto se descubre en la ejecución a mano, que no publica nada.

## R29-4. La auditoría de la zona de P: ahora, una pasada, sobre el commit de la unión

- **(a) Ahora.** Es lo que pide el plan de P: la revisión de la rama y la auditoría de la cadena (`auditoria-seguridad`, CI/CD) en **una sola pasada y un informe**, más `code-review` y `security-review` como skills. Se hace sobre el commit de la unión y **en paralelo**: no frena el avance de la línea principal (paso 4 de R29-2). Sus arreglos entran como commits normales.
- **(b) En la parte 7, solo por diferencia.** La auditoría final mira en esta zona lo que haya cambiado desde este informe: el identificador nuevo, RO-1 y el caso D. Es puerta de poner los secretos nuevos.
- **Porqué:** hoy el contexto está fresco y el diff es pequeño. En el final, la zona competiría con todo el núcleo de Rust. Avanzar la línea antes de terminar la pasada no arriesga nada: GitHub no guarda ninguna clave y el flujo no está en `main`.
- **Coste si es un error:** una pasada de agentes de más. Dejarlo todo para el final costaría más: un hallazgo en el flujo a días de la etiqueta.

## R29-5. El `applicationId` nuevo espera al cierre de la parte 2

- **Cambia la primera frase de R28-4.** No entra al unir P, ni espera al veredicto del 0 bis. Entra como primer commit **después de que los carriles de la parte 2 estén unidos a la línea principal**, y sigue siendo puerta del inicio de la parte 3. Si el 0 bis sigue abierto ese día, lo une el mismo día.
- **Lo demás de R28-4 sigue:** un solo commit, un implementador y la misma revisión.
- **Porqué:** nada necesita el identificador nuevo antes del caso D. Hoy chocaría con dos carriles en marcha, y esperar solo añade unas pocas apariciones más a un cambio mecánico.
- **Coste si es un error:** ninguno técnico. Lo paran la guarda de `AppNameTest` y los emuladores.

## Revisión experto-seguridad-cripto

`c9ff1f8e` endurece lo que se acepta de GitHub (`publicar.py`: `sin_repetidas`, `es_revisor`, el nombre del entorno) y ningún camino publica de más, según las 13 simulaciones del repaso. El límite con nombre sigue: crear, subir y publicar contra el GitHub real se ven por primera vez con `v3.0.0` (DP-9).

## Revisión Ingeniero Móvil Senior

P no toca la app ni el manifiesto. La firma sigue siendo solo v2.

## Revisión Doctor Rust PhD

No aplica: sin Rust ni puente en este rango.

## Para `progress.md`

- **R29-1 (director):** P no se cierra con la #193 (verde en todo lo de P sobre `d86a020d`; `emulador-campo` en marcha). `c9ff1f8e` cambia `publicar.py` y sus controles, y solo los ha ejecutado el autor. Vale la CI a mano del commit de la unión, con `build`, `jvm-check`, `nucleo`, `reproducible`, `ensayo-firma` y `ensayo-publicar` en verde.
- **R29-2:** la unión se hace ya, con la 0b.9 en su commit: línea principal dentro del árbol de P, CI a mano (sirve para P, T-1, T-2 y la 0b.9), repaso, y la línea principal avanza entre dos tareas del 0 bis. La repasa un revisor nuevo: `README.md`, `WorkflowHardeningTest.kt`, que no se pierde nada de cada zona y que el test no tiene menos reglas. Vuelve al director si se afloja una regla o sale un Medio o más.
- **R29-3:** puertas del cierre de P: la unión repasada, su CI en verde, la pasada de R29-4 sin Medios o más abiertos y el visto bueno corto del Abogado sobre lo aplicado. Con ellas P queda cerrada sin volver al director y se levanta RP-22. `VACIO` es puerta de C-3 y de los secretos nuevos. `publicacion`, los ajustes, los secretos y la ejecución a mano desde `main` son de la parte 7 y de la etiqueta. El caso D es de la parte 3. El dueño mira además las *deploy keys* y las aplicaciones con escritura, y abre su copia de la clave en cada cierre de parte.
- **R29-4:** la revisión de la rama, la auditoría de la cadena, `code-review` y `security-review` se hacen ahora, en una pasada y un informe, sobre el commit de la unión y en paralelo. En la parte 7, la zona de P se audita solo por diferencia, como puerta de poner los secretos.
- **R29-5:** el `applicationId` nuevo entra como primer commit tras unir los carriles de la parte 2, puerta del inicio de la parte 3. No espera al veredicto del 0 bis. Sustituye la primera frase de R28-4.
- **Sin comprobar:** el director no ha ejecutado suites ni ha visto los ajustes de GitHub; el estado de la #193 es el de la consulta a la API.
