# Revisión de la 0b.9 (B6) y repaso de T-1 a T-4

## Veredicto

- **La medida es válida para lo que dice medir.** El buscador es correcto, el control del campo de hoy sirve y un volcado cortado no pasa. **Aprobada con cambios:** dos Importantes, U-1 (el control de la basura) y U-2 (qué se puede afirmar).
- **Las cifras de la #194 valen** para lo que sigue referenciado. El «antes de recolectar» todavía no prueba nada sobre las copias que se sueltan **mientras se escribe**.
- **Autorrelleno: el campo propio no se ofrece y su contenido no llega a ningún servicio**, según el código de Android 16 y de Compose 1.12.1. Las 20 líneas no miden eso: 20 es el tope del historial de Android.
- **T-1 a T-4, cerrados.**

Todo lo del autorrelleno está leído, no ejecutado.

## ¿Puede salir limpia con copias vivas?

| Dónde o cómo está la copia | ¿La ve? |
|---|---|
| `String` en Latin-1 o UTF-16, `char[]`, `byte[]` en UTF-8 o UTF-16 | **Sí**, entera o en trozos seguidos (`hprof.cc` escribe las cadenas y los *arrays* de corrido) |
| Texto referenciado o basura aún no recolectada | Sí. `VisitObjectsPaused` recorre también lo que nadie guarda |
| **Letras sueltas, una por objeto** | **No.** Con 24 cadenas de una letra el buscador da 1 |
| Trozos de 7 que se solapan | Da 7 y B6 pasa, aunque se pueda reconstruir entera |
| Puntos de código en `int[]` | No |
| Basura ya recolectada, cuya memoria no se ha reutilizado | No: ya no es un objeto |
| Rust, pila, JNI, *binder*, Skia | No: es memoria nativa |
| Teclado, portapapeles y `system_server` | No: son otros procesos |

**Lo que se puede afirmar:** «en el montón de Java de la app, tras escribir letra a letra con el teclado de prueba, no hay ningún trozo seguido de 8 o más caracteres». Nada sobre la memoria nativa, Gboard, pegar o componer.

## Hallazgos

### U-1 (Importante, de la prueba): la basura se crea después de escribir
`campo-memoria.sh:58`

- **Escenario:** el orden es escribir 24 letras, esperar, pedir «Basura» y volcar. Si el recolector pasa entre la escritura y «Basura», las copias intermedias ya no están y la basura recién creada sí. Sale «control bien» y «propio limpio» sin haber podido ver esas copias.
- El guion cumple la letra de R15-4 («justo antes del volcado»), pero el control no cubre el rato que importa.
- **Arreglo:** en `pon_patron`, pedir `basura` **antes de la primera letra** y no repetirla en el primer volcado «antes» (en «Ver», el de «a medias»). Si esa basura sobrevive, también habría sobrevivido lo soltado después. En los demás volcados «antes», como ahora.
- **Con la #194:** si no se repite, B6 se enuncia solo para lo que sigue referenciado, aunque el control salga siempre.

### U-2 (Importante, de lo que se afirma): las letras sueltas no se ven ni se dicen
`campo-memoria.sh:182`

- Cada `commitText("x")` llega como una cadena de una letra. El volcado va por zonas de memoria, así que pueden salir en su orden. B6 no las cuenta, y la lista de «No lo dice esta medida» no las nombra.
- **Arreglo mínimo:** añadir ahí «ni las letras sueltas, que el teclado entrega una a una».
- **Mejor, apuntarlo sin que sea puerta:** cuántas letras del patrón salen en orden entre las cadenas de una letra. Lo probé con registros inventados: da 24 con las letras sueltas en orden y 1 sin ellas.
  ```python
  re.finditer(rb"\x23.{8}\x00\x00\x00\x01\x08([a-z0-9])", d, re.S)
  ```
- Un trozo máximo de 4 a 7 en «Propio» pasa la puerta, pero hay que mirarlo antes del veredicto. Con 60 MB al azar el buscador da 3.

### U-3
Va aparte, al director.

### U-4 (Menor): la medida del autorrelleno no mide nada
`campo-pantalla.sh`, `autorrelleno`. `mRequestsHistory` es `LocalLog(20)`: al llenarse dice siempre 20. Arreglo, más abajo.

### U-5 (Menor): no se comprueba qué se escribió
De «Propio» solo se mira que tenga 24 unidades (`tiene`). Con Gboard, una tecla equivocada da 24 unidades de otro texto y la fila sale limpia sin serlo. **Arreglo:** pedir el resumen **después** de los dos volcados de «escrito» y antes de vaciar. En una pasada de «Propio» los campos de hoy están vacíos, y el del propio es una huella hecha en Rust. Habrá que ajustar la prohibición en `WorkflowHardeningTest`.

### U-6 (Info)
- **Nombre repetido:** `campo-memoria.sh:56` redefine `vuelca`, que en `comun.sh:231` es un `dumpsys` y lo usa `lector_esta`. Hoy no se cruzan, pero conviene llamarla `vuelca_memoria`.
- **Cierres:** Android guarda 16 por app y aquí hay unos 18 procesos. Un fallo de la primera vuelta podría no salir en `mira_cierres`. El control del `pid` en cada volcado lo cubre casi todo.
- **Si «Basura» no sale nunca**, mirar primero R8: la cadena no se usa (`PruebaCampoActivity.kt:336`) y podría haberla quitado. Falla hacia el lado prudente.

## El control y los desvíos

| Punto | Opinión |
|---|---|
| «De hoy» tiene que salir entero, escrito, antes y después de recolectar | Bien. Mismo teclado, misma manera y proceso nuevo |
| Rojo si falla el volcado de «De hoy» ya vacío | Bien, dejarlo |
| Patrón de Gboard solo con letras | Aceptado: no es puerta. Con U-5 |
| «Basura» por orden | Aceptado, con U-1 |
| El teclado pone el portapapeles | Mejor que el plan: la app solo tiene el texto si el campo lo lee |
| 230 minutos | Aceptado. Los pasos con tope suman 210 y quedan 20 para arrancar. Buscar en 60 MB tarda 3 s |

## La duda del autorrelleno

**¿Se ofrece el campo propio? No.**
- `CampoSecretoView` hereda de `View`, cuyo `getAutofillType()` es `AUTOFILL_TYPE_NONE`. `isAutofillable()` sale con `false` en su primera línea y no avisa a nadie, ni al sistema.
- Además lleva `IMPORTANT_FOR_AUTOFILL_NO` (`CampoSecretoView.kt:85`) y la ventana está excluida.

**¿Puede llegar su contenido? No, tampoco si se pide a mano.** Una petición manual incluye las vistas no importantes, pero `onProvideStructure` solo da la clase, el sitio, el estado y la descripción, que está vacía. El valor solo se añade si el tipo no es `NONE`.

**Consecuencia:** un gestor de contraseñas tampoco puede rellenarlo. Es lo buscado.

**Cómo medirlo** (barato, para la 0b.10):
1. `estrena` y guardar las líneas del historial con ` a=` y el paquete.
2. Tocar «Propio» con `toca_campo` y escribir. No usar `enfoca`, que puede tocar «De hoy».
3. Contar las líneas **nuevas** por su `id=`: tienen que ser **0**.
4. Control: lo mismo con un `EditText` normal, que tiene que dar 1 o más. Si no, no prueba nada.

Para el contenido, el control fuerte es un servicio de autorrelleno en la app de prueba que diga solo cuántos nodos y cuántos caracteres recibe, también con una petición manual. Lo dejaría para la parte 4.

**Para el veredicto de la 0b.10:** se puede decir «por el código, el campo propio no participa en el autorrelleno». No se puede citar el 20 ni a favor ni en contra.

## T-1 a T-4

- **T-1 y T-2, cerrados.** `autoprueba_de_lo_comun` sale bien. Volví a poner cada fallo y lo detecta: «da por bueno un campo sordo» y «da por bueno lo que no se ha podido contar».
- **T-3, cerrado:** dice en qué medida pasó. La #192 dio 0 en los dos guiones que miré (contrato y pantalla).
- **T-4, cerrado:** apunta la respuesta de cada orden. Si la #194 da `hecho` en todas, se puede exigir.
- La #192 corrió con `enfoca` sin T-1. La causa 2 se confirma si la #194 sale verde.

## Lo no comprobado

- Nada en un emulador. La #194 seguía en marcha: `build`, `jvm-check` y `nucleo` sin acabar.
- No ejecuté Gradle ni `WorkflowHardeningTest`; leí su diff.
- Si R8 quita la cadena de «Basura».

Borré mi copia y no he escrito en el árbol.

## Revisión experto-seguridad-cripto

- El patrón sale de `secrets`, es nuevo cada vez y no se imprime. El volcado se borra tras buscar y al salir (`campo-memoria.sh:27` y `:67`).
- El límite de B6 está bien separado de «no deja la contraseña en la memoria» (R-8 del Abogado). Faltan las letras sueltas (U-2).

## Revisión Ingeniero Móvil Senior

- Cerrar el proceso por su número y comprobar que cambia es lo correcto (`campo-memoria.sh:41`).
- `esta_entero` recorre los registros de ART hasta el `0x2C`. Un `am dumpheap` a medias no pasa.
- Con `-g` hay dos recolecciones antes de volcar, confirmado en `ActivityThread`.

## Revisión Doctor Rust PhD

No toca `nucleo/` ni el puente. B6 no dice nada del búfer de Rust: que se borre lo prueban sus propios tests.

## Textos para el Abogado Digital (revisión final)

- Si se cita B6, con la frase de arriba y sin «no queda en la memoria».

## Para `progress.md`

- 0b.9 (`e3d62bb5`): **aprobada con cambios**. El buscador y el control del campo de hoy, bien. T-1 a T-4 (`aa483076`, `7a14374d`), cerrados.
- **U-1 (Importante):** pedir «Basura» antes de la primera letra. Hasta entonces, B6 vale solo para lo que sigue referenciado.
- **U-2 (Importante):** decir que las letras sueltas no se ven y, si se puede, apuntarlas. Un trozo de 4 a 7 en «Propio» se mira antes del veredicto.
- **U-4 y U-5 (Menores):** medir el autorrelleno por sesiones nuevas, con un campo normal de control; comprobar el contenido de «Propio» tras los volcados de «escrito». **U-6 (Info):** `vuelca` repetida, 16 cierres guardados, R8 y «Basura».
- Autorrelleno, para la 0b.10: el campo propio no se ofrece ni entrega su contenido (`AUTOFILL_TYPE_NONE`), leído en Android 16. Las «20 líneas» son el tope del historial.
