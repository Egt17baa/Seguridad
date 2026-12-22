# El director: borrar en el campo propio (0b.2, H-1 y H-2)

22-12-2026. Solo lectura. Va aparte del informe de la parte 2, que ya está entregado. Rulings R16-15 y R16-16.

**Decisión: (a).** Se deja `acd`, y las filas del borrado llevan un valor fijo por campo.

## Lo de la plataforma, comprobado

He leído hoy `BaseInputConnection.deleteSurroundingText` en AOSP, etiqueta `android-16.0.0_r1`. Leído, no ejecutado.
- **Salta la composición** (líneas 284 a 295, con el comentario «Ignore the composing text»). Borra lo anterior a ella, así que la fila 6 da `acd`.
- **Borra unidades sin mirar los pares** (líneas 299 a 307). Con «x😀» y borrar 1 queda `x` más medio emoji, igual que el campo de hoy.
- De Android 8 a 15 no lo he leído. De memoria, ese código es muy anterior.

**No hace falta ejecutarlo antes de medir.** El criterio queda fijo con valores escritos, y el código leído no deja duda. El plan lo anota como «leído en AOSP, no ejecutado».

## R16-15. H-1: la fila 6 queda en `acd`

- **Porqué.** Quien escribe solo ve círculos, y su única referencia es el teclado. El teclado está hecho contra el contrato de la plataforma y cree que queda `a` más `cd`. Con (a) se guarda lo que el teclado cree. Con (b) se copiaría un desvío de Compose que guarda otra letra sin que nadie lo vea.
- **Las contraseñas ya creadas no cambian.** La diferencia solo aparece con un borrado en plena composición. Los teclados no suelen componer en un campo de contraseña, y una corrección no forma parte de lo que alguien teclea siempre igual.
- **El criterio, fijado ahora.** Fila 6: «Propio», `acd`; «De hoy», `abc`. La regla «manda el de hoy» sigue solo en las filas 5 y 10.
- **Coste si es un error.** Un teclado que componga en la contraseña y borre a mitad daría otra clave que hoy con las mismas pulsaciones: «contraseña incorrecta» y se escribe de nuevo. No se pierde nada.
- **Vuelve a mí** si la 0b.7 ve que Gboard manda esa orden en un campo de contraseña.

## R16-16. H-2: el búfer no parte un emoji, y se mide Gboard

- **El código no cambia** (`nucleo/src/campo.rs:84-108`). Medio emoji suelto no se ve y deja una contraseña que no es texto válido. Es peor que borrar el emoji entero.
- **Dos filas nuevas en la 0b.6,** con valor por campo:

  | # | Secuencia | «Propio» | «De hoy» |
  |---|---|---|---|
  | 15 | `confirma` «x😀», `borra` 1 | `x` | `x` + U+D83D |
  | 16 | `confirma` «x😀», `borra` 1, dos veces | vacío | `x` |

- **B1 pasa a 16 secuencias.** Las filas 6, 14, 15 y 16 llevan valor por campo.
- **En la 0b.7 (B5):** una pulsación de retroceso de Gboard sobre «x😀» en «Propio» tiene que dejar `x`.
- **La salida, escrita antes de medir.** Si Gboard deja el campo vacío, B5 falla. El arreglo, dentro de las dos rondas, es contar el par como dos unidades: la segunda orden de una unidad seguida no borra nada.
- **Coste si es un error.** Un teclado que borre un emoji con dos órdenes de una unidad se lleva también el carácter anterior. Se ve en la cuenta de círculos y la clave se escribe de nuevo. Por eso se mide Gboard.

## Revisión experto-seguridad-cripto

Ninguna de las dos opciones cambia qué copias del secreto quedan. Lo que se protege aquí es que la contraseña guardada sea la que el teclado cree haber escrito.

## Revisión Ingeniero Móvil Senior

El campo de hoy borra desde el cursor, dentro de la composición, según la medida del revisor con Compose 1.12.1. `EditText` y todo lo que hereda de `BaseInputConnection` hacen lo que hace el búfer nuevo. Sin medir: ningún teclado real hasta la 0b.7.

## Revisión Doctor Rust PhD

`borrar` no cambia. Si hiciera falta la salida de R16-16, sería un estado más en `Campo`, con sus tests y Miri.

## Textos para el Abogado Digital (revisión final)

Ninguno.

## Para `progress.md`

- Ruling (director, 22-12-2026, R16-15): en H-1 de la 0b.2, opción (a). La fila 6 de B1 queda con valor por campo: «Propio», `acd`; «De hoy», `abc`. La plataforma da `acd`: leído en AOSP `android-16.0.0_r1` (`BaseInputConnection.deleteSurroundingText`, «Ignore the composing text»), no ejecutado. Fijado antes de medir (DD-2). Coste si es un error: una contraseña que hay que escribir otra vez. Vuelve al director si Gboard manda ese borrado en un campo de contraseña.
- Ruling (director, 22-12-2026, R16-16): en H-2, `borrar` no cambia, porque nunca parte un emoji. B1 pasa a 16 secuencias, con las filas 15 y 16 (borrar 1 sobre «x😀», una y dos veces) y valor por campo. La 0b.7 mide el retroceso de Gboard sobre un emoji: una pulsación deja `x`. Si deja vacío, B5 falla y el arreglo es contar el par como dos unidades.
