# El director: los círculos del campo

22-12-2026. Solo lectura. He leído H-6 y el código del prototipo (`CampoSecretoView.kt`, `LogicaDelCampo.kt`).

## R19-1. Oculto, un círculo por punto de código

**Conforme con el revisor.** La regla es: un círculo es lo que quita un Retroceso.

- **Porqué.** Quien escribe solo ve círculos. Si Retroceso borra y la cuenta no baja, la contraseña cambia sin que nadie lo vea. Con un círculo por punto de código, cada Retroceso quita exactamente uno. El riesgo que R16-16 aceptaba vuelve a verse: si un teclado se lleva de más, desaparecen dos círculos.
- **Los grafemas, solo con «Ver».** Ahí se pinta texto de verdad.
- **Oculto, el campo no lee el texto para pintar.** Hoy `pintar` recibe el secreto en un `CharArray` en cada dibujo, también oculto, solo para contar grafemas (`CampoSecretoView.kt:310`, `:320-321`). Con puntos de código basta `largo(enPuntos = true)`. `conTexto` queda solo para «Ver». Es una copia menos en la JVM, y cuenta para B6.
- **Un sustituto suelto cuenta como uno,** como ya hace `largo`.

**La accesibilidad cuenta lo mismo que la pantalla: puntos de código.**
- El nodo lleva tantos puntos como círculos hay, con la selección al final (`CampoSecretoView.kt:356-361`). Los eventos llevan añadidos y borrados en la misma unidad (`:126-133`).
- Quien usa TalkBack no tiene otra referencia que esa cuenta.
- **Lo que va al teclado no cambia.** `updateSelection` sigue en unidades UTF-16, que es el contrato de `InputConnection` (`:122`).

**Los criterios:**
- **B1 y B5 no cambian.** Comparan el contenido, no los círculos.
- **B8 se fija ahora, antes de medirlo (DD-2):** el nodo y los eventos cuentan puntos de código.
- **Tests nuevos, en la JVM:**

  | Texto | Círculos tras cada Retroceso |
  |---|---|
  | «a» y «n» + U+0303 (3 al empezar) | 2, 1, 0 |
  | 👩‍💻 (3 al empezar) | 2, 1, 0 |
  | «x😀» (2 al empezar) | 1, 0 |
  | Un sustituto suelto (1 al empezar) | 0 |

  El nodo da siempre el mismo número que la pantalla.

**Límites que siguen, con nombre:** un emoji compuesto se ve como varios círculos, y una letra con tilde suelta, como dos. El campo de hoy pinta un círculo por unidad UTF-16 (de memoria, no ejecutado), así que un emoji pasa de dos círculos a uno.

**Coste si es un error:** alguien cuenta un círculo distinto que hoy en una contraseña con emojis. La contraseña guardada no cambia.

## Para `progress.md`

- Ruling (director, 22-12-2026, R19-1): en H-6 de la revisión de la 0b.4 y la 0b.5, el campo propio pinta oculto **un círculo por punto de código**, que es lo que borra un Retroceso; los grafemas, solo con «Ver». Oculto, no lee el texto para pintar: le basta `largo(enPuntos = true)`. La accesibilidad (el nodo y los eventos) cuenta puntos de código, igual que la pantalla; `updateSelection` sigue en unidades UTF-16. B1 y B5 no cambian. B8 queda fijado antes de medirlo: el nodo y los eventos cuentan puntos de código. Tests nuevos de la cuenta tras cada Retroceso («n» + U+0303, 👩‍💻, «x😀» y un sustituto suelto). Coste si es un error: una cuenta de círculos distinta de la de hoy con emojis; la contraseña no cambia.
