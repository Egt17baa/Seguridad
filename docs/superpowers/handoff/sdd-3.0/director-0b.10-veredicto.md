# El director: el veredicto de la 0b.10 (el campo propio de contraseña)

Solo lectura. He leído el plan de la 0 bis, `0bis-medidas.md`, el informe y el repaso de la 0b.9, el final de `progress.md`, los dos registros (`ci196-campo.log`, `ci197-campo.log`) y los guiones `comun.sh` y `campo.sh`. No he ejecutado nada.

**Veredicto: A, el campo propio entra en la 3.0**, en los campos de una línea con secreto (DO-1). Android 9 no lo bloquea. La 0 bis no se cierra todavía.

## Lo que he comprobado en el registro de la #196 (`a2ae8904`, Android 16, x86_64)

- **B1 a B3:** 16 de 16 secuencias, 3 de 3, y 6 de 6 en las de más de «Propio». `inputType` 0x81 y 0x12, sin texto inicial. El campo de hoy deja leer 10 de 10 unidades y el propio, 0.
- **B4, B5, B7, B8, B9, B10 y H-8:** bien, 3 de 3. Ningún cierre. p99 de 98 a 143 µs.
- **B6:** bien, 3 de 3. Lo detallo en R33-2, porque hay que decir bien qué vale.
- **V-2:** el control abre 1 sesión y «Propio» 0, las tres veces.
- 0 campos recuperados en los cuatro pasos.

## R33-1. Veredicto A, con condiciones

- **Por qué:** B1 a B10 salen bien con sus controles, y la regla se fijó antes de medir (DD-2). No falla nada de lo que llevaría a B o a C.
- **Condiciones:**
  1. La pasada de cierre (R33-4) no trae nada que vuelva a mí.
  2. Las revisiones del paso 4 no dejan ningún Medio o superior en lo que se queda en `main` ni en sus guardas.
  3. Las puertas de R33-5 pasan a la parte 4 tal cual.
- **Alcance:** un emulador x86_64 con Android 16, Gboard 15.1 y TalkBack 16. Ni arm64, ni móvil, ni teclado de fabricante, ni Android 8 a 15, ni el APK reducido con R8.
- **Coste si me equivoco:** la parte 4 descubre tarde que el campo falla en un teclado o en un Android que no medimos. Lo acota la salida de C, que queda como repuesto (R33-5, puerta 4).

## R33-2. Qué vale B6 y qué no

- **Se cumple como se definió:** en «Propio», letra a letra, el trozo más largo es de 4 (la puerta es 8) en los cuatro volcados, las tres veces.
- **Los controles valen:** el campo de hoy sale entero 3 veces. La basura se ve en 39 de 39 volcados sin recolectar, y la de antes de la primera letra en 18 de 18.
- **Lo que hay que decir al lado:**
  - Antes de recolectar, las 24 letras están en el montón **una a una y en su orden** (columna «Letras sueltas seguidas»: 24; en «De hoy», 21). Tras recolectar quedan 2 o 3. No es puerta, pero un volcado tomado en ese rato permitiría recomponerla.
  - En composición y pegado, el texto entero sale una vez antes de recolectar y ninguna después, como preveía la §2 del plan.
- **La ventaja medida:** en el campo de hoy la contraseña sigue entera tras recolectar (2 veces) y tras vaciarlo (2 veces). En el propio no queda ninguna copia entera referenciada.
- **Consecuencia:** R-8 del Abogado sigue en pie. Ningún texto dice «no deja la contraseña en la memoria». J-3 y J-4 se escriben con estas cifras, incluidas las letras sueltas.

## R33-3. Android 9: no bloquea; un diagnóstico acotado ahora

- **No es un fallo del campo.** Los controles tampoco se pudieron medir, así que la medida no vale ni a favor ni en contra.
- **DD-5 no preveía este caso.** La imagen arranca (64 s) y lo que falla es la lectura de la pantalla del guion. Su «un intento» quería evitar gastar tiempo en una imagen que no arranca y en pulir el prototipo. El guion es otra cosa: la parte 4 lo hereda.
- **Lo que se ve, sin comprobar la causa:**
  - La lectura falla a ratos: la vez 3 de B7 acaba sin fallos, y «De hoy» se encontró una vez en el contrato.
  - «0 nodos de la app» puede querer decir que no hubo volcado. `pantalla()` tira la salida y el código de `uiautomator dump` (`comun.sh:48`), y el contador da 0 si no hay archivo (`campo.sh:130`).
  - Cada intento fallido tarda unos 33 s (seis en 199 s).
  - Candidatos: que el volcado de Android 9 no llegue a «en reposo» o dé raíz nula; que la ventana activa sea otra; que el deslizamiento con coordenadas fijas (`campo.sh`, `BAJA`) no valga para esa pantalla.
- **Decisión:**
  - Un diagnóstico sobre el guion, sin tocar el campo, y **como mucho dos ejecuciones cortas** de la pasada reducida: una que diga por qué no lee y otra con el arreglo del guion.
  - La primera guarda, sin contenido de la pantalla: el código y el mensaje de error de `uiautomator`, si hay archivo, cuántos nodos hay por paquete, el tamaño de la pantalla y qué ventana tiene el foco.
  - Va en paralelo con el cierre y no retrasa nada más.
- **Qué vuelve a mí:** que, con los controles ya válidos, «Propio» falle en B1, B2, B3 o B7. Entonces el veredicto se revisa para los Android viejos.
- **Si tras esas dos sigue sin medir:** no hay más intentos en la 0 bis; pasa a la parte 4 como puerta 2.
- **Coste si me equivoco:** dos ejecuciones cortas de la CI. Sin el diagnóstico, la parte 4 escribiría el campo definitivo sin saber nada de Android 8 y 9.

## R33-4. No hace falta una pasada más por V-1: va en la del paso 2

- El paso 2 de la 0b.10 ya pide una ejecución entera sobre el último commit. La #196 es de `a2ae8904`, y después han entrado `ecc05639` (V-1 y V-3), la parte 2 y el componente único de los campos, que usa el control «De hoy».
- **Es puerta del cierre de la 0 bis, no del veredicto.**
  - Los 4 no llegan a la puerta de 8.
  - Salen iguales en las 21 filas de «Propio» y en «De hoy» ya vaciado y recolectado. Eso encaja con un suelo de azar, pero la #196 no lo midió: no llevaba el patrón de comparación.
- **Qué vuelve a mí de esa pasada:**
  - un trozo de 8 o más en «Propio» letra a letra;
  - el aviso de U-2 saltando ya con el patrón de comparación;
  - cualquier criterio que deje de dar 3 de 3.
- Un control o una basura que no valgan no son un resultado: se repite.
- **Coste si me equivoco:** ninguno añadido; la pasada es obligatoria de todos modos.

## R33-5. Puertas que pasan a la parte 4

1. **B1 a B10 otra vez sobre la app de verdad**, con el APK de *release* y R8, 3 de 3 y con sus controles; B6, con el patrón de comparación.
2. **Android viejo:** B1 a B3 y B7 con controles válidos, en la imagen más baja que fije el plan de la parte 4 (API 28 como mínimo; si baja a la 26, lo dice ese plan). Regla fijada ya: el campo propio no se usa por debajo de la versión más baja en que se haya medido bien; ahí va la salida de C.
3. **Un móvil de verdad (arm64) con su teclado**, en cuanto exista el campo definitivo en la primera pantalla, y no solo antes de la etiqueta. Es DO-4, del dueño; se lo recomiendo así. La prueba con el APK firmado antes de la etiqueta sigue siendo puerta (R-22, R-24).
4. **La salida de C queda como repuesto.** El campo definitivo va detrás de un solo componente, para que una pantalla no sepa cuál de los dos tiene debajo. No hay que escribir el repuesto mientras no falle una puerta.
5. **TalkBack de oído** (R-25, DO-4): sin esa prueba, las notas no afirman nada bueno de la accesibilidad. Se apunta el dato medido: el propio manda 11 eventos de texto y 0 de selección, y un campo de Android 10 y 10.
6. **Lo que empeora se escribe** en las notas de la 3.0 (O-6 y O-7): sin cursor, sin «Seleccionar todo» ni deshacer, y deslizar sobre la tecla de borrar de Gboard no borra (R22-1).
7. **DO-2**, según conteste el dueño: la parte 4 lo escribe y lo mide en B8.

## R33-6. Orden del cierre de la 0 bis

- `0bis-medidas.md` está sin poner al día: B6 sigue como «sin veredicto» y las sesiones de autorrelleno como «sin medir». Se completa con la #196 y con R33-2.
- Después: la pasada del paso 2, las revisiones del paso 4 (con mi aprobación), el paso 6 con A (todo se queda hasta que la parte 4 escriba el definitivo) y los documentos del paso 7.
- **Paso 8:** el `git diff --stat` de `app/src/main` tiene que descontar, además de la parte P, la parte 2 y el componente único de los campos, que han entrado en la línea principal.
- **La pregunta al dueño** va cuando acabe el diagnóstico de Android 9, mida o no, para preguntarle una sola vez. Si se alarga más de un día, se le pregunta igual con «Android 9, sin medir».

## Para el dueño: DO-3 y DO-2, en palabras llanas

**DO-3. ¿Entra el campo nuevo de contraseña en la 3.0?**

- **Qué ganas, medido en un emulador con Android 16:**
  - el teclado ya no puede releer lo que llevas escrito (hoy sí);
  - no se puede copiar ni cortar por ninguna vía probada;
  - escrita letra a letra, la contraseña no queda entera en la memoria de Java de la app (hoy sí, incluso después de vaciar el campo).
- **Qué no cambia:**
  - el teclado sigue viendo cada tecla;
  - lo que pegas pasa entero un momento por esa memoria;
  - las letras sueltas quedan en ella un rato, en su orden.
- **Qué empeora:**
  - no hay cursor: para corregir una letra del medio se borra desde el final;
  - no hay «Seleccionar todo» ni deshacer; hay «Vaciar»;
  - deslizar sobre la tecla de borrar de Gboard no borra.
- **Qué no se ha probado:** ningún móvil de verdad, ningún teclado de fabricante, Android 8 a 15 (el 9 se intentó y no llegó a medir), ni la app final reducida.
- **Opciones:** A, en todos los campos de una línea con secreto; B, solo en la maestra, la de una copia y la de cifrar; C, no entra.
- **Recomiendo A.** Todo lo medido sale bien, y la parte 4 lo repite sobre la app de verdad con un repuesto preparado por si falla en tu móvil.
- **Te pido** probarlo en tu móvil, con tu teclado, en cuanto esté en la primera pantalla.

**DO-2. Con «Ver» puesto, ¿el lector de pantalla (TalkBack) lee la contraseña?**

- Hoy la lee. El campo nuevo, como está en el diseño, no la lee nunca.
- **Si dices sí (como hoy):** quien no ve la pantalla puede comprobar lo que ha escrito. Mientras «Ver» está puesto, un servicio de accesibilidad activo recibe el texto, igual que ahora.
- **Si dices no:** ningún servicio de accesibilidad recibe la contraseña. Quien no ve no tiene cómo comprobarla, y sin cursor tampoco cómo corregirla. Habría que decirlo en las notas.
- **Recomiendo sí, solo mientras «Ver» está puesto.** No empeora nada respecto a hoy, y el «no» deja sin salida justo a quien más lo necesita. Con el campo oculto solo se entregan puntos en los dos casos.
- **Razonado, no medido:** el «no» protege poco de una app espía con permiso de accesibilidad, que en muchos teclados puede ver las teclas que se pulsan.

## Revisión experto-seguridad-cripto

- B3 y B4 con control válido (`ci196-campo.log`: «el campo de hoy deja leer 10 de 10 unidades; el propio, 0»; «12 órdenes de copiar o cortar cambian el portapapeles en «Buscar»»).
- B6: tabla del registro; «De hoy», 24 (3); «Propio» letra a letra, 4 (0) en las cuatro columnas; basura, 39 de 39 y 18 de 18.
- Límite con nombre: las letras sueltas en su orden antes de recolectar. La memoria nativa, la pila y los procesos del teclado y del sistema no se miden aquí.

## Revisión Ingeniero Móvil Senior

- Android 9: `comun.sh:46-50` descarta la salida y el código de `uiautomator dump`; `campo.sh:120-131` (`sitio_de`) da «0 nodos» también sin archivo.
- B9 y B10 bien. Tras un diálogo, la persiana u otra app, el campo sigue escribiendo sin tocarlo, 3 de 3.
- Pintar con 4 095 unidades: p50 de 44 a 46 ms en el propio y de 93 a 97 ms en el de hoy, en un emulador sin tarjeta gráfica. No es puerta.

## Revisión Doctor Rust PhD

- Nada nuevo en `nucleo/` ni en el puente desde la ronda de la 0b.9.
- La revisión del puente (`unsafe-ffi`, `revisar-codigo-rust`) es del paso 4, y es condición de R33-1.

## Textos para el Abogado Digital (revisión final)

- R-24 con su frase y el número de la ejecución (#196), y R-25, a la §13 del diseño.
- Notas de la 3.0 (O-6 y O-7): lo que empeora; la línea de TalkBack, solo si DO-2 acaba en «no».
- J-3 y J-4 con lo medido, sin «no deja la contraseña en la memoria» (R-8).

## Para `progress.md`

- **R33-1 (director):** veredicto **A** para la 0b.10. B1 a B10 bien en la #196 (Android 16, x86_64), con sus controles. Condiciones: la pasada de cierre sin nada que vuelva, las revisiones del paso 4 sin Medios ni superiores, y las puertas de R33-5 a la parte 4. DO-3 y DO-2, al dueño, con recomendación A y «sí, mientras «Ver» está puesto».
- **R33-2:** B6 se cumple como se definió (trozo máximo de 4; la puerta es 8). Antes de recolectar, las 24 letras están sueltas y en su orden; en composición y pegado, el texto entero una vez. R-8 sigue: ningún texto dice «no deja la contraseña en la memoria».
- **R33-3:** Android 9 no bloquea el veredicto; no midió nada, tampoco los controles. Un diagnóstico del guion y como mucho dos ejecuciones cortas, sin tocar el campo. Vuelve al director si «Propio» falla con controles válidos; si sigue sin medir, pasa a la parte 4.
- **R33-4:** V-1 va en la pasada del paso 2, sobre el último commit; es puerta del cierre, no del veredicto. Vuelve al director con un trozo de 8 o más, con el aviso de U-2 ya comparado con el azar, o con un criterio que no dé 3 de 3.
- **R33-5:** puertas de la parte 4: B1 a B10 sobre el APK de *release*; Android viejo con la regla «no se usa por debajo de lo medido»; un móvil de verdad en cuanto exista la primera pantalla; la salida de C como repuesto tras un solo componente; TalkBack de oído; lo que empeora, en las notas; DO-2.
- **R33-6:** poner al día `0bis-medidas.md` con la #196; el paso 8 descuenta también la parte 2 y el componente único de los campos; la pregunta al dueño, tras el diagnóstico de Android 9 y como mucho un día después.
