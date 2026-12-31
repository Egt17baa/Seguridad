# El director: comparar dos entradas en la tarea 3.10 (R86)

**En corto: basta así. No se compara todo sin parar y no se vuelve a la igualdad normal.** Solo cambia un comentario. La 3.10 no espera por esto y la revisión independiente no tiene que abrirlo como hallazgo.

He leído el código de `/home/user/clavero-parte-3r` (`63556bec`). No he ejecutado ni medido nada.

## Ruling R86

**1. Se queda `Texto::igual` como está** (`nucleo/src/boveda/texto.rs:56`). Si los largos son iguales, recorre todas las unidades y junta las diferencias. Al comparar entradas se para en el primer campo distinto (`modelo.rs`, `mismo_contenido`), y eso también se acepta.

**2. Por qué no hace falta más.**
- El tiempo constante protege cuando alguien de fuera pone uno de los dos lados y puede medir muchas veces. Aquí los dos textos son de la misma bóveda abierta y ya están en claro en el proceso.
- Lo que se notaría, si la entrada cambió o no, se ve igual: aparece una versión en el historial.
- Recorrer todos los campos no lo taparía. Se seguirían notando los largos y cuántas etiquetas, campos y versiones hay. Costaría código y no protegería nada.

**3. Por qué no se vuelve a la igualdad normal,** aunque aquí también sería segura.
- `Texto` no tiene `==` a propósito. Con una sola forma de comparar secretos, nadie usa por descuido una que pare pronto donde sí importe.
- Cumple la decisión (b) del dueño sin abrir una excepción.
- El resultado es el mismo que el de `==` de la 2.1.2, así que no hay diferencia admitida nueva.

**4. El comentario dice hasta dónde llega.** El de `Texto::igual` pasa a ser:

> Si los dos son iguales, unidad a unidad. Recorre todo el texto aunque la primera ya no lo sea, porque pueden ser contraseñas. No promete tiempo constante: se notan los largos y, al comparar entradas, el primer campo distinto. Basta porque los dos son de la bóveda abierta. Una etiqueta, un MAC o una clave que llegan de fuera se comprueban con la verificación de su crate, no con esto.

Ningún informe ni texto público dice que las entradas se comparan en tiempo constante.

**5. El coste, sin medir.**
- En un guardado normal casi no cuenta: lo que sigue en el mismo hueco no se compara (`limites.rs`, `conservadas`).
- Sí se compara entera la bóveda que se vuelve a leer con `reemplazarDatosTemporal`. La medida de 24 MiB de la §8.2 tiene que incluir ese caso.
- Si ahí se nota, se puede pasar `black_box` de cada unidad a una sola vez, sobre el resultado final, sin volver a mí. Se sigue recorriendo todo.

**Coste si me equivoco:** casi nulo. Haría falta alguien capaz de medir dentro del proceso con la bóveda abierta, y ese ya puede leer las contraseñas. Cambiarlo después es una función, sin tocar formatos.

**Quién:** el autor de la 3.10 cambia el comentario en la ronda de su revisión. Quien haga la medida de la §8.2 añade el caso del punto 5.

**Revisión experto-seguridad-cripto:** no hay quien aporte un lado ni mida; la decisión (b) se cumple (`texto.rs:56`, `historial.rs:21-41`).
**Revisión Ingeniero Móvil Senior:** no cambia el comportamiento ni lo que ve la persona; falta medir la relectura entera.
**Revisión Doctor Rust PhD:** el recorrido con `fold` y `black_box` no tiene salida temprana en el código fuente; `black_box` no es una garantía del lenguaje, y por eso el comentario no la promete.
**Textos para el Abogado Digital (revisión final):** ninguno.

### Para `progress.md`

- **Ruling R86 (27-12-2026):** la comparación de entradas de la 3.10 se queda como está: `Texto::igual` recorre cada texto entero y la entrada se para en el primer campo distinto; ni se recorren todos los campos ni se vuelve a `==`, porque los dos lados son de la misma bóveda abierta y el resultado ya se ve en el historial. El comentario dice que no promete tiempo constante y que lo que llega de fuera se comprueba con la verificación de su crate. La medida de 24 MiB (§8.2) incluye la relectura entera con `reemplazarDatosTemporal`; si se nota, un solo `black_box` al final, sin volver al director. No frena la 3.10.
