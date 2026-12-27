# R76. Lo que cambia R68-5: las reservas del JSON, la copia del portapapeles y Android 16

**Resumen:**
- **1: sí,** la propiedad se pone en la 3.13. Lo de «1 de 10» deja de darse por la misma causa.
- **2: la excepción vale también tras bloquear, pero cambia la forma de reconocer la copia.** Se mira la cabecera que Android le pone delante, no de quién era el bloque. Lo hace ahora quien llevó la 3.4.
- **3: la unión está bien hecha.** Android 16 es puerta de la 3.12, no del final del tramo 1.

He leído los 45 registros que dicen la forma de cada copia, `asignador.rs`, `canario.rs`, `Recorrido.kt`, `Juicio.kt`, el `.jar` 1.13.0 y el código público de Android 13 y 16. No he ejecutado nada.

## 1. Las reservas de `kotlinx.serialization`

**Se pone.** La semilla sale siempre con reservas y nunca sin ellas. Hace falta hasta que Kotlin deje de escribir el JSON de la bóveda.

**Retiro la regla de R68-5 sobre «1 de 10».** El revisor tiene razón: con el código de después de la ronda no ha salido en ninguna pasada, ni con reservas (14) ni sin ellas (30). Queda **sin explicar y sin repetir**, y no frena la 3.13.

**Texto para el plan, 3.13** (sustituye al punto de los búferes):

> - **Los búferes de `kotlinx.serialization`** (R68-4, R76): `kotlinx.serialization.json.pool.size` a `"0"` en `core/Json.kt`, antes de crear `appJson`. La biblioteca la lee una sola vez.
>   - Test en un cargador de clases aparte, para que no dependa del orden: carga `appJson` y comprueba que el tope leído es 0.
>   - Guarda de fuente: en `app/src/main`, solo `appJson` escribe JSON.
>   - El canario comprueba siempre que el tope es 0. Se quitan `SinReservas` y `CANARIO_SIN_RESERVAS`.
>   - No borra nada, y ningún texto dice otra cosa.

**La puerta 1 cambia.** El plan dice que la JVM «se cuenta y aún falla», y sin reservas ha dado BIEN 30 de 30 con la lista en Kotlin:

> `java` pasa a `exige` en la puerta 1 si da BIEN 3 de 3 en cada API. Si no, sigue informativo hasta el tramo 3. Si con el tope a 0 aparece una entrada nunca mostrada, vuelve al director.

## 2. La copia de la contraseña en UTF-8

**Que siga tras bloquear ya estaba previsto.** R70 partía de la pasada 6 de la ronda, donde también seguía. En total sale en 8 de 45 pasadas, y en 3 sigue tras bloquear: esa, la 26 y la 28. Ninguna de esas tres lleva la marca de bloque soltado.

**La condición del bloque soltado estaba mal puesta, y fue mía.** El núcleo pone a cero el bloque, lo apunta como soltado y después lo suelta (`asignador.rs`, `dealloc`). Lo que haya ahí lo escribió otro más tarde. Esa marca no señala al núcleo; un bloque **vivo**, sí.

**La pasada 18:**
- No se podrá saber de quién era esa copia, porque no se guardó la memoria.
- Que en 45 pasadas ningún otro campo salga en UTF-8 apunta al portapapeles. En ese mismo paso se exporta la bóveda, y una copia de ese JSON traería más campos.

**Cómo se averigua, sin depender del azar.** Al copiar, Android 13 y 16 escriben el texto así:

| Antes | Texto | Después |
|---|---|---|
| `1` y el largo en bytes, cada uno en 4 bytes LE | En UTF-8 | Un cero, relleno a cero hasta múltiplo de 4, y `FF FF FF FF` |

Es `TextUtils.writeToParcel`, `writeString8` y el `mHtmlText` nulo de `ClipData`. Un trozo de JSON llevaría unas comillas delante. El canario ya lee lo que hay antes de cada copia para buscar su sello (`con_sello_antes`), así que es la misma técnica.

**Texto para el plan, 3.13** (sustituye al punto de R70, B3):

> - **La copia del portapapeles** (R70, B3; R76): se cuentan aparte, sin dar fallo y también tras bloquear, solo las copias que cumplan **las cuatro** cosas:
>   1. del campo copiado y en UTF-8;
>   2. desde el paso «copiar», sin ninguna en el paso anterior;
>   3. en memoria nativa, fuera de las pilas y de todo bloque **vivo** del núcleo;
>   4. con la cabecera y el final de un `Parcel` de `ClipData`.
>
>   Cualquier otra es fallo y vuelve al director. No se añade un testigo que se copie durante el recorrido.

**Lo que se hace ahora, antes de la 3.13:**
- En `canario.rs`, una marca más por copia: si lleva esa cabecera y ese final.
- En `Juicio.kt`, las cuatro condiciones, con un caso en `JuicioTest` por cada una que falte.
- **Un control nuevo, exigido:** al final, con todo juzgado, un `ClipData` con el texto testigo se escribe en un `Parcel`, se barre con él vivo y se recicla. La copia tiene que salir con la marca. Así se prueba en cada Android sin esperar a que la copia aparezca sola.
- Pasadas en Android 13 hasta ver una copia real, con tope de 15. Si sale 8 de cada 45 veces, no verla en 15 tiene un 5 %. Si no sale, basta el control.

**Límite para R-13:** «Lo que se copia puede seguir en la memoria de la app después de bloquear, hasta que se reutilice o se cierre la app. Lo deja Android al pasarlo al portapapeles, y Clavero no puede borrarlo».

Android puede borrar ese búfer si se marca como sensible, pero la interfaz del portapapeles no lo hace, y la app solo podría con una llamada interna. No se usa.

## 3. Unir la 3.4 antes de Android 16

**Bien unida.** Es el orden de R68-11, y no toca nada publicado. Pero esperar a la puerta del tramo 1 es tarde: la 3.12 se mide con el canario, y la 3.13 lo pasa a exigido.

- **Puerta:** los controles, en verde en Android 13 y 16, **antes de empezar la 3.12**. Lo da la primera CI con R74 unido.
- **La cabecera va en esa CI si llega a tiempo.** No se la espera, pero su control tiene que haber pasado en las dos API antes de la 3.13.
- **Un rojo del canario en Android 16** no frena de la 3.9 a la 3.11. Una zona sin leer nueva o una clave en el volcado de Java vuelven a mí.
- **Las `.so`:** según R73, punto 10.

## Coste si me equivoco

- **1:** más trabajo del recolector al guardar; lo miden las filas de la puerta 1. Si `java` resulta inestable, algún rojo de más.
- **2:** si otro pisa la cabecera y no el texto, sale un rojo falso, que vuelve a mí. Lo contrario pide una copia nuestra con esos mismos bytes alrededor.
- **3:** ninguno en lo publicado.

## Quién

- **Quien llevó la 3.4:** la marca, el control y las pasadas. Revisión independiente corta.
- **3.13:** la propiedad y pasar `bloqueada` y `java` a `exige`.
- **Coordinadora:**
  - los textos del plan, R-13 y la puerta de Android 16, que en `progress.md` está como del tramo 1;
  - en `medidas-parte-3.md`, «se da por la misma» pasa a «sin explicar», y se corrige lo del bloque soltado.

**Revisión experto-seguridad-cripto:** la excepción pasa a pedir una prueba del origen. No se relaja nada en claves, pilas ni bloques vivos. Mientras el portapapeles no se vacía, Android ya tiene esa misma contraseña.

**Revisión Ingeniero Móvil Senior:** el control usa solo llamadas públicas (`Parcel.obtain`, `ClipData.writeToParcel`). El formato es igual en 13 y 16; si otra versión lo cambia, falla el control.

**Revisión Doctor Rust PhD:** el orden de `dealloc` es lo que hace fiable la marca de bloque soltado. Leer la cabecera no pide `unsafe`: va por `/proc/self/mem`, como el sello.

**Textos para el Abogado Digital (revisión final):** el límite nuevo de R-13. Ningún texto puede decir que bloquear borra lo que se ha copiado.

### Para `progress.md`

- **Ruling R76 (27-12-2026):** lo que cambia R68-5. **(1)** `kotlinx.serialization.json.pool.size` a 0 en la 3.13, en `core/Json.kt`, con su test en un cargador aparte y el tope comprobado siempre por el canario. Se retira «se da por la misma»: la copia de «1 de 10» queda sin explicar y sin repetir (0 de 44 con el código de después de la ronda), y no frena. `java` pasa a `exige` en la puerta 1 si da 3 de 3 en cada API. **(2)** La copia de la contraseña en UTF-8 (8 de 45 pasadas; en 3 sigue tras bloquear) se cuenta aparte, también tras bloquear, solo si es del campo copiado, nace en «copiar», está fuera de las pilas y de todo bloque vivo del núcleo, y lleva la cabecera y el final de un `Parcel` de `ClipData`. Corrige R70, B3: un bloque ya soltado no señala al núcleo, que borra antes de soltar. De la pasada 18 no se podrá saber el origen. La marca, un control con un `Parcel` vivo y hasta 15 pasadas las hace ahora quien llevó la 3.4. Límite nuevo en R-13. **(3)** La 3.4, bien unida; los controles en Android 13 y 16 son puerta de la **3.12**, en la primera CI con R74, y el de la cabecera, de la 3.13. Un rojo del canario no frena de la 3.9 a la 3.11.
