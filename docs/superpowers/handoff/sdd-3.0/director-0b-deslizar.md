# El director: deslizar sobre la tecla de borrar

23-12-2026. Solo lectura. He leído el apartado del informe de la 0b.7, `ConexionDelCampo.kt`, `LogicaDelCampo.kt:112-125` y el apunte de la CI #188. Documento aparte del de los lotes.

## R22-1. Se queda como diferencia con nombre; el campo propio no acepta selecciones

**En la 0 bis no se construye.** En la parte 4 tampoco, salvo que se cumpla la condición de abajo.

**Porqué:**
- **El riesgo no es simétrico.** Si el gesto no borra, se ve: los círculos siguen ahí. Si una selección aceptada se queda olvidada, la letra siguiente sustituye la contraseña y nadie lo ve.
- **No se sabe si serviría.** Gboard pide una selección hasta el final y, al rechazarla, no manda nada más. Qué mandaría si se aceptara no está medido.
- **Cambia el contrato entero:** el cursor deja de estar siempre al final, hay que pintar lo elegido con círculos, avisar a la accesibilidad y añadir filas a B1. Es mucho para un gesto, y el prototipo es desechable.
- **Hay otras maneras de borrar todo:** «Vaciar» y mantener pulsada la tecla.

**Una sola medida más en la 0 bis:** mantener pulsada la tecla de borrar de Gboard unos tres segundos en «Propio». Hoy está sin medir y es la alternativa que se le ofrece a quien usa el gesto. Se apunta y no bloquea: B5 se fijó sin ella (DD-2).

**Para la parte 4:**
- **Borrar todo tiene que tener un camino a la vista.** Si mantener pulsado no funciona en la medida, el campo definitivo lleva un control visible para vaciar. «Vaciar» en el menú de la pulsación larga no basta por sí solo.
- **Aceptar selecciones solo se reabre con un Ruling mío**, si el dueño pide el gesto. Condiciones de seguridad:
  1. Antes de programar, medir qué manda Gboard tras una selección aceptada. Si necesita leer el texto, se descarta.
  2. Solo una selección que acabe en el final. Las demás se siguen rechazando.
  3. Lo elegido se ve en pantalla y se dice a la accesibilidad.
  4. Cualquier otra orden, cambio de foco, de conexión o de texto la anula sin borrar nada.
  5. Las lecturas siguen dando nada, nunca se parte un par, y copiar y cortar siguen cerrados.
  6. Filas nuevas en B1 para cada camino.

**Coste si es un error:** quien use el gesto tiene que mantener pulsada la tecla o usar «Vaciar». No se pierde ni cambia ninguna contraseña.

## R22-2. H-4: sin `restartInput`

- **En el prototipo, nada.** Con Gboard no ha hecho falta: tras el rechazo, la letra siguiente va bien, 3 de 3.
- **En la parte 4,** tras rechazar una selección el campo vuelve a decir su cursor real con `updateSelection`. Es más barato que reiniciar la entrada y no corta una composición.
- `restartInput` solo entra si se mide un teclado que se queda desajustado.
- **Coste si es un error:** un teclado que crea tener algo elegido. El campo añade al final igualmente, y se ve en los círculos.

## Para el dueño

Nada que decidir ahora. Para su conocimiento, en una frase: «En los campos de contraseña nuevos, deslizar sobre la tecla de borrar de Gboard no borrará; se borra manteniéndola pulsada o con "Vaciar". Recomiendo dejarlo así: admitir el gesto obliga a aceptar selecciones a ciegas, y un fallo ahí cambiaría la contraseña sin que se vea.»

## Textos para el Abogado Digital (revisión final)

La frase de arriba, si va a las notas de la 3.0 o al manual.

## Para `progress.md`

- Ruling (director, 23-12-2026, R22-1): deslizar sobre la tecla de borrar de Gboard queda como **diferencia con nombre**. El campo propio no acepta selecciones, ni en el prototipo ni, por defecto, en la parte 4. Motivo: una selección olvidada cambiaría la contraseña sin verse, y no está medido que Gboard borrase aunque se aceptara. La 0 bis añade una medida, que se apunta y no bloquea: mantener pulsada la tecla de borrar en «Propio». Para la parte 4: borrar todo tiene un camino a la vista (un control visible si mantener pulsado no funciona); aceptar selecciones solo con un Ruling del director y sus seis condiciones. Coste si es un error: un gesto menos; ninguna contraseña cambia.
- Ruling (director, 23-12-2026, R22-2): H-4, sin `restartInput`. En la parte 4, tras rechazar una selección, el campo repite su cursor real con `updateSelection`. `restartInput` solo si se mide un teclado desajustado.
- Para el dueño, sin decisión: una frase sobre el gesto, con la recomendación de dejarlo así.
