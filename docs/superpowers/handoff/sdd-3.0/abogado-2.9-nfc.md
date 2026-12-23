# Abogado: el caso raro del NFC

**Propongo otra redacción.** La descripción del fallo sigue siendo exacta, pero «raro» ya no: hay marcas del árabe y del hebreo, y no se ha medido con qué frecuencia se usan ni qué pasa en los Android antiguos. Quito «raro» y nombro esas escrituras como ejemplo, sin lista cerrada ni número. Sustituye a los textos del punto 4 de `abogado-2.1-puerta.md`.

**O-1. README (párrafo de la línea 111).** Desde «Dos casos raros se comprueban de otra manera.» hasta el final:

> Hay dos excepciones, que se comprueban de otra manera. Una firma o una tarjeta fabricada a propósito con puntos especiales de la curva, que Clavero nunca crea, puede dejar de darse por válida. Y un texto firmado, o el nombre de una tarjeta, con caracteres que el móvil que lo creó con la 2.1.x aún no conocía (por ejemplo, marcas añadidas hace pocos años a la escritura árabe, a la hebrea o a otras) puede no comprobarse bien: la firma sale como no válida o la tarjeta no se puede leer, también la de un contacto ya guardado. Cuanto más antiguo es el Android de ese móvil, más caracteres puede no conocer. Este segundo caso se arregla con la 3.0 en el móvil de quien lo creó: firmando otra vez el texto o dando de nuevo la tarjeta.

**O-2. Notas de la 3.0.** El apartado entero:

> **Firmas y contactos.** Los formatos no cambian: lo que firmaste o cifraste con versiones anteriores se sigue leyendo, con dos excepciones.
> - Un texto firmado, o el nombre de una tarjeta, con caracteres que el móvil de quien lo creó aún no conocía (por ejemplo, marcas añadidas hace pocos años a la escritura árabe, a la hebrea o a otras) puede salir como no válido, también en un contacto ya guardado. Es más fácil que pase si ese móvil tenía un Android antiguo. Se arregla cuando esa persona, con la 3.0, firma otra vez el texto o te da de nuevo su tarjeta.
> - Una firma o una tarjeta fabricada a propósito de una forma que Clavero nunca usa puede dejar de darse por válida.
>
> El cifrado entre contactos sigue usando X-Wing, publicado como borrador (`draft-ietf-hpke-pq-05`) y todavía no como estándar.

**Qué no se dice:** que el árabe o el hebreo «no se ven afectados». Solo está medido contra la JVM 21, no contra cada Android.

Son obligatorios por la regla de veracidad. Valen con el NFC tal como está planeado: si el director cambia la parte técnica, el texto vuelve a mí. Me baso en los datos de tu mensaje; no he visto la medida ni la he repetido. Solo lectura, sin cambios.
