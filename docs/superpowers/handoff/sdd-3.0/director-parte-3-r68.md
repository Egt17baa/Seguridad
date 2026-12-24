# Ruling R68 (24-12-2026): lo que mide el canario de la 3.4

**Decisión.** Las cuatro dudas quedan resueltas y la 3.4 sigue adelante. Nada de esto frena de la 3.5 a la 3.11. Hay **un hallazgo que el informe no recoge** y que cambia una firma del plan (R68-1).

He leído el informe, las medidas, `Recorrido.kt`, `Juicio.kt`, las diez pasadas y el código público de Android 13 y 16. No he ejecutado nada.

## R68-1. Nuevo: al abrir, la bóveda entera queda en la memoria nativa

- **Qué se ve.** En 4 de 10 pasadas (2, 3, 5 y 10), tras «abrir» hay una copia nativa de 23 agujas, 15 de ellas de cosas nunca mostradas, incluida la semilla. Aún no se había pintado nada. Las medidas lo dan como «0-23», sin explicarlo.
- **Causa muy probable.** `String(bytes, UTF_8)` de Android, con más de 256 bytes, reserva un búfer nativo, escribe ahí el texto entero y lo suelta sin borrarlo. El código es igual en 13 y en 16 (`StringFactory_newStringFromUtf8Bytes`). `Vault.kt:469` lo hace con todo el JSON en claro. Se confirma si esas copias están en UTF-16 (R68-6).
- **El recorrido lo tapa.** Los pasos siguientes reutilizan ese sitio. Nadie ha mirado qué queda si se abre y se bloquea sin más.
- **En el plan volvería a pasar.** `entradasParaKotlinTemporal` da «JSON en UTF-8» (§3.5) y se relee tras cada guardado. La puerta 1 no podría dar cero.

**Se decide:**
1. `entradasParaKotlinTemporal` devuelve un `CharArray`, como `entradaSecreto`. Kotlin hace `String(chars)`, que no pasa por memoria nativa, y borra el array.
2. `reemplazarDatosTemporal` se queda en `ByteArray`: `toByteArray(UTF_8)` escribe directo en el array de Java en las dos versiones.
3. Guarda de fuente en la 3.13: en `vault/`, `String(bytes, UTF_8)`, `toString(UTF_8)` y `decodeToString` solo con lo cifrado o público, en una lista que solo encoge.
4. Paso nuevo del canario antes de la puerta 1: **abrir y bloquear sin hacer nada más**.
5. `Crypto.kt:489` («Cifrar texto») y `Message.kt:147, 201` hacen lo mismo con texto descifrado. Van a «Pendientes para la parte 6».

## R68-2. Duda 1: el texto pintado. Se acepta, con cuatro condiciones

**Cero** tras bloquear, en nativa y pilas, en las claves y en lo nunca mostrado. Lo mostrado **se cuenta**, así:

1. **En una pila o en un bloque vivo del núcleo, lo mostrado también es fallo.** En un bloque «ya soltado» se cuenta aparte: el núcleo borra al soltar, y otro puede haber usado ese sitio después.
2. **Texto testigo.** El recorrido pinta además un texto inventado que nunca pasa por la bóveda ni por el núcleo.
   - Un campo mostrado no puede dejar más copias que el testigo.
   - Si el testigo no deja ninguna, la causa no es el dibujo y vuelve a mí.
3. **«Mostrado» es solo lo que se pinta o se copia.** El secreto del 2FA de la entrada 1 no se pinta nunca (solo su código), así que pasa a «nunca mostrado», en texto y en bytes. Hoy `aguja()` lo da por mostrado.
4. **Límite escrito,** en R-13: «Lo que se ha enseñado en pantalla puede seguir en la memoria del dibujo de Android después de bloquear, hasta que se reutilice o se cierre la app. Clavero no puede borrarlo».

**Desde cuándo se exige cada clave,** porque las puertas del plan no lo distinguen:

| Aguja | Exigida en nativa y pilas |
|---|---|
| Maestra, KEK y clave de los datos | Puerta 1 |
| Clave del adjunto | 3.19 |
| Semilla | En nativa, puerta 1; en pilas, 3.20 |

Se siguen mirando **las pilas de todos los hilos**. La mira 2 del plan las reduce tras la 3.12 a las del núcleo y la principal. Eso escondería la clave del adjunto en `DefaultDispatcher`, y se corrige.

## R68-3. Duda 2: las claves en el volcado de Java. Desde ya

- Maestra, KEK, clave de los datos y clave del adjunto en bytes pasan a `exige`, con veredicto propio. Dan 0 en 10 de 10, y exigirlo ahora detecta una regresión.
- Si Android 16 no da 0 en la primera CI, allí se queda en `informa` y vuelve a mí.
- **Lo que ese 0 no dice:** la maestra del recorrido no pasa por ningún campo de texto. Lo tecleado es de la parte 4.

## R68-4. Duda 3: los búferes de `kotlinx.serialization`

- **Solo los llena escribir JSON.** Leer desde un texto no los usa (mirado en el `.jar` 1.13.0). Guardan hasta 2 097 152 elementos por reserva.
- **Dónde se comprueba:** en la **puerta del tramo 3**, para lo nunca mostrado, y entero en la **3.24**.
- **Guarda de fuente,** con la que ya trae la 3.23: ningún Kotlin **escribe** tampoco el JSON de una bóveda, salvo importar.
- **Qué queda después:**
  - **Importar** escribe entradas en claro (`MergePlan.kt:457`). Es un límite con nombre hasta la **parte 5**, y va a sus pendientes con su paso del canario.
  - **Ajustes, `vaults.json` y el archivo exterior** no llevan secretos en claro. Nada que hacer.
- **Arreglo barato, si se prueba (R68-5):** `System.setProperty("kotlinx.serialization.json.pool.size", "0")`. Con 0, la biblioteca no guarda ningún búfer.
  - Entra en la 3.13, en `core/Json.kt`, antes de crear `appJson`. Lleva un test que falle si otra versión de la biblioteca deja de hacerle caso.
  - **No borra nada:** deja los búferes al recolector. Ningún texto puede decir otra cosa.
- No se saca una 2.x por esto. La app publicada hace lo mismo, y queda como riesgo con nombre.

## R68-5. Duda 4: la de 1 de 10. Se investiga ahora, con tope

**Lo que veo en la pasada 6:**
- En el volcado están la web, las notas, el campo oculto y el 2FA de la entrada 1, pero **no su título ni su usuario**.
- Las entradas 2 y 3 están enteras, y hay una semilla de más.
- El JSON se escribe en ese orden: título, usuario, contraseña, web, notas.

Parece **un solo texto JSON con el principio pisado**, es decir, el mismo búfer del hallazgo 2, y no entradas que la app retenga. Es una hipótesis, no una prueba.

**Prueba, en el emulador del contenedor:** 30 pasadas con esa propiedad a 0, solo en la variante. Son unas 1 h 40 min, a 200 s cada una.
- **Semilla y entradas a 0 en las 30:** la causa de la semilla queda probada y la de 1 de 10 se da por la misma. Si esta saliera 1 de cada 10 veces, no verla en 30 tendría un 4 % de probabilidad.
- **Si vuelve a salir:** se guarda ese volcado, se mira quién lo sujeta, solo con nombres de clases, y se borra. Nunca en la CI ni como artefacto. Si es un objeto de la app, vuelve a mí antes de la 3.13, porque la sesión en Rust no lo arreglaría.

Tiene que estar resuelto antes de empezar la 3.13.

## R68-6. Ajustes a la 3.4

Un solo *commit*, después de la revisión independiente y con sus arreglos:
1. El informe dice la **forma** de cada copia. `Hallazgo.forma` ya la trae y `lineas()` no la escribe.
2. El secreto del 2FA de la entrada 1, como «nunca mostrado».
3. El texto testigo.
4. El paso «abrir y bloquear sin más».
5. Las cuatro claves en Java, a `exige`.
6. En `medidas-parte-3.md`, las 4 pasadas de 10 de R68-1. La frase «no queda ninguna copia nativa» de lo no mostrado vale solo para el último bloqueo.

Las `.so` de *release* y la de `pruebaAbort` siguen idénticas (R66-2). Lo afirma el autor, y lo confirma la CI. «Se acepta si» de la 3.4 sigue abierto hasta que corra Android 16.

## Coste si me equivoco

- **R68-1:** si la causa fuera otra, el `CharArray` cuesta el doble de bytes al cruzar, a cambio del búfer nativo que hoy reserva Android. La puerta 1 lo diría.
- **R68-2:** si el testigo se comporta distinto que una ficha, contaríamos como dibujo una copia nuestra. Lo acotan las claves y lo nunca mostrado, que van a cero.
- **R68-4:** más trabajo del recolector al guardar. Se ve en las filas de rendimiento de la puerta 1.
- **R68-5:** 1 h 40 min de emulador.

## Quién

- **Autor de la 3.4:** R68-6 y las 30 pasadas.
- **3.13:** el `CharArray`, la guarda de textos y la propiedad de `kotlinx`.
- **Coordinadora:**
  - en el plan de la parte 3: la firma de §3.5, la mira 2, las puertas 1 y 3, y R-13;
  - en el plan general: los pendientes de las partes 5 y 6.

## Revisiones

- **Experto-seguridad-cripto:** el cero de las claves no se relaja, y lo que no se puede borrar queda escrito como límite. No cambian formatos ni primitivas.
- **Ingeniero Móvil Senior:** visto el código de Android en los dos sentidos: `String(bytes, UTF_8)` pasa por memoria nativa; `toByteArray(UTF_8)` y `String(chars)`, no.
- **Doctor Rust PhD:** el núcleo borra al soltar (`asignador.rs:38, 71-78`), y por eso solo un bloque **vivo** suyo es fallo directo. El `CharArray` nuevo sigue el patrón de `entradaSecreto`, sin `unsafe` nuevo previsto.

## Textos para el Abogado Digital (revisión final)

- El límite de R68-2, punto 4: ningún texto puede decir que bloquear borra lo que se ha visto.
- `README.md:89` dice que el estado de tres herramientas «se borra» al bloquear. Que se compruebe que habla del estado de la app y no promete borrar la memoria.

### Para `progress.md`

**Ruling R68 (24-12-2026):** la 3.4 sigue y nada frena de la 3.5 a la 3.11. Nuevo: al abrir, `String(bytes, UTF_8)` de Android deja muy probablemente el JSON entero en memoria nativa (4 de 10 pasadas, `Vault.kt:469`); `entradasParaKotlinTemporal` pasa a `CharArray`, con guarda de fuente en la 3.13 y un paso «abrir y bloquear sin más». Cero en claves y en lo nunca mostrado; lo pintado se cuenta frente a un texto testigo, nunca en pilas ni en bloques vivos del núcleo, con su límite en R-13. Maestra, KEK y clave de los datos, desde la puerta 1; clave del adjunto, 3.19; semilla, en nativa desde la puerta 1 y en pilas desde la 3.20; se miran las pilas de todos los hilos. Las cuatro claves en el volcado de Java, exigidas ya. Los búferes de `kotlinx.serialization` se comprueban en la puerta del tramo 3 y en la 3.24; importar queda como límite hasta la parte 5; si se prueba, `pool.size` a 0 en la 3.13. La de 1 de 10, 30 pasadas con esa propiedad a 0, antes de la 3.13. Android 16, pendiente de la CI.
