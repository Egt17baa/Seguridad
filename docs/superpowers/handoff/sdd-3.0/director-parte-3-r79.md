# R79 (27-12-2026): el primer canario en Android 16

**Decisión:**
- **Son dos causas, no una.** La 3.13 solo quita la nativa. La de Java la quita la propiedad de las reservas.
- **El orden de la 3.9 a la 3.12 no cambia.**
- **La propiedad se adelanta:** sale de la 3.13 y se hace ahora, en un *commit* pequeño.
- **`java` pasa a exigido con 5 de 5 en cada API,** en una CI con la propiedad puesta y mirando también tras «abrir y bloquear sin más».

He leído los dos registros, `Recorrido.kt`, `canario.sh`, el código que escribe JSON y las reservas del `.jar` 1.13.0. No he ejecutado nada.

## 1. Qué es cada copia

| | En la memoria nativa | En Java, y en el volcado |
|---|---|---|
| **Qué es** | El texto que `String(bytes, UTF_8)` de Android deja al **leer** la bóveda (`Vault.kt:469`, R68-1) | Un búfer de `kotlinx.serialization` de cuando la app **escribe** la bóveda, que también pasa al abrir (`Vault.kt:658`) |
| **Quién la quita** | La 3.13, con el `CharArray` | La propiedad de R76 |
| **Certeza** | Alta: UTF-16, en `scudo` y desde que se abre, como en Android 13 | Alta, sin probar en Android 16 |

**Por qué la de Java no es el texto que se lee:**
- **Le falta el principio.** En Android 16 no están el título, el usuario ni la contraseña de la entrada 1, y sí todo lo que va detrás. En Android 13, en el mismo paso, faltan esos mismos tres campos de la entrada 2.
- **Un `String` no se puede pisar; un búfer reutilizado, sí.** Encaja con un JSON corto escrito después en el mismo búfer, como `settings.json` o `vaults.json`.
- **Aguanta el recolector,** así que algo la sujeta. Esas reservas son estáticas.

**La sesión en Rust no bastaría para la de Java.** Hasta la 3.20, Kotlin sigue escribiendo ese JSON para `reemplazarDatosTemporal`, y al importar, hasta la parte 5.

**No es cosa de Android 16.** Tras «abrir y bloquear sin más», la CI da 21 copias en Java **en las dos API**. En el contenedor eran 1, en las diez pasadas de la tabla de medidas. En Android 13 la copia desapareció más tarde, en el paso «copiar». De ahí salen dos cosas:
- **Las 30 pasadas sin reservas no valen como prueba para la CI.** Se hicieron en el contenedor, donde esa copia casi no sale ni con reservas.
- **La de «1 de 10» es muy probablemente esta misma.** También le faltaba el principio. Pasa de «sin explicar» a «explicación probable, sin probar».

**El campo oculto de la entrada 1 sin su testigo** es de la copia nativa de abrir. En ese paso aún no se había pintado nada, así que no es un problema del dibujo.

La clave de los datos en las pilas (10) y la del adjunto (1) son lo esperado: la primera se va con la 3.12, y la segunda se exige desde la 3.19.

## 2. Cuántas pasadas

El 3 de 3 de R76 se sustituye por esto:

- **Un volcado más,** tras el barrido de «abrir y bloquear sin más» y antes de «abrir». Es donde la copia sale 2 de 2 en la CI. El volcado final se la puede perder, como pasó en Android 13. El veredicto `java` junta los dos.
- **Cinco pasadas por API en cada CI.** Una tarda menos de un minuto, así que son unos 5 minutos más por API, dentro del tope de 30 del paso. `canario.sh` recibe el número y repite el recorrido entero, instalando y desinstalando. Un rojo en cualquiera es rojo, y se hacen las cinco aunque una falle. A mano, una por defecto.
- **Con 5 de 5 en las dos API, `java` pasa a `exige` ya,** sin esperar a la puerta 1. Si la copia saliera la mitad de las veces, no verla en cinco tendría un 3 %.
- **La puerta 1** pide lo mismo, 5 de 5 en cada API, con `bloqueada` y `java` exigidos.
- **Si con el tope a 0 sale algo nunca mostrado,** no se repite hasta que dé verde: vuelve a mí **antes de la 3.13**. Se mira quién lo sujeta, solo con nombres de clases, como en R68-5.

## 3. Qué se hace en el código de hoy

**Solo la propiedad.** No sobra después: hace falta mientras Kotlin escriba el JSON de la bóveda. Y desde ahora el canario avisa si algo la rompe, antes de tocar `VaultStore`.

Un *commit*, con lo que R76 pedía para la 3.13:
1. `kotlinx.serialization.json.pool.size` a `"0"` en `core/Json.kt`, antes de crear `appJson`.
2. El test en un cargador de clases aparte y la guarda de fuente: solo `appJson` escribe JSON en `app/src/main`.
3. El canario comprueba siempre que el tope es 0. Se van `SinReservas`, su proveedor, su test y `CANARIO_SIN_RESERVAS`, con sus líneas de `WorkflowHardeningTest`.
4. El volcado de más y las cinco pasadas.

**La copia nativa no se toca hoy.** Un arreglo en `Vault.kt:469` se tiraría en la 3.13, y `bloqueada` ya la vigila. No se saca una 2.x por esto (R68-4).

## Textos para el plan de la parte 3

- **Tarea 3.13, «Los búferes de `kotlinx.serialization`»:** «Hecho antes, en la 3.4 (R79). Aquí solo se comprueba que sigue: la sesión en Rust no lo sustituye mientras Kotlin escriba el JSON».
- **Puerta del tramo 1:** «`java` pasa a `exige` en la puerta 1 si da BIEN 3 de 3 en cada API. Si no, sigue informativo hasta el tramo 3» pasa a «`bloqueada` y `java`, exigidos, 5 de 5 en cada API (R79)».

## Coste si me equivoco

- **Si la de Java no fuera de las reservas,** la primera CI con la propiedad lo dice, con la 3.13 sin empezar. Es la razón de adelantarla.
- **Rendimiento:** más trabajo del recolector al guardar. Lo miden las filas de la puerta 1, y quitarlo es una línea.
- **Las cinco pasadas:** unos 5 minutos más de CI por API.

## Quién

- **Quien llevó la 3.4:** el *commit* de la §3, con revisión independiente corta. `local/parte-3-b` también cambia `WorkflowHardeningTest`: que se una primero una de las dos. No choca con la 3.9 ni la 3.10.
- **Coordinadora:** los textos del plan; en `medidas-parte-3.md`, esta CI, la diferencia con el contenedor y lo de «1 de 10»; y en `progress.md`, que la 3.13 no quita la de Java.
- **Orden:** va en la próxima CI. No frena de la 3.9 a la 3.12, pero tiene que estar en verde **antes de empezar la 3.13**.

## Revisiones

- **experto-seguridad-cripto:** no se relaja nada; `java` se exige antes y se mira en un paso más. La propiedad no borra: deja los búferes al recolector, y ningún texto puede decir otra cosa.
- **Ingeniero Móvil Senior:** la biblioteca lee la propiedad una sola vez, al usar las reservas por primera vez (`ArrayPoolsKt`), y todo el JSON de la app pasa por `appJson`. Por eso basta ponerla ahí.
- **Doctor Rust PhD:** no aplica; no cambian `nucleo/` ni las `.so`.

**Textos para el Abogado Digital (revisión final):** ninguno nuevo.

### Para `progress.md`

- **Ruling R79 (27-12-2026):** el primer canario en Android 16 (CI #217). Son **dos causas**: la copia nativa en UTF-16 es la de `String(bytes, UTF_8)` al abrir (R68-1) y la quita la 3.13; la de Java es, con mucha probabilidad, un búfer de `kotlinx.serialization` de cuando la app escribe la bóveda (le falta el principio, pisado por otro JSON), y **no la quita la sesión en Rust, sino la propiedad de R76**. No es cosa de Android 16: tras «abrir y bloquear sin más», la CI da 21 copias en Java en las dos API, y el contenedor, 1; las 30 pasadas sin reservas no valen como prueba para la CI. La de «1 de 10» pasa a «explicación probable, sin probar». **La propiedad se adelanta** de la 3.13 a un *commit* propio, con su test y su guarda, y se va `SinReservas`. El canario añade un volcado de Java tras «abrir y bloquear sin más» y hace cinco pasadas por API en cada CI; con 5 de 5 en las dos, `java` pasa a `exige` ya, y la puerta 1 pide 5 de 5 con `bloqueada` y `java` exigidos (sustituye al 3 de 3 de R76). Si con el tope a 0 sale algo nunca mostrado, vuelve al director. El orden de la 3.9 a la 3.12 no cambia; esto, en verde antes de la 3.13.
