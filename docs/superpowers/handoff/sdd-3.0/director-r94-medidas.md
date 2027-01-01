# R94: los dos cambios provisionales de `sesionCambiar`, la lista de `SinSecreto` y cómo se mide la velocidad

**Veredicto:**
- **1 y 2:** aprobadas.
- **3:** aprobada con cambios.
- **Uniones:** la 3.6 se une ya. La 3.12b se une al cerrar su ronda de arreglos. R94 solo le añade una prueba (R94-2).
- No hay nada para el dueño, ni hace falta el revisor adversarial.

Solo he leído; no he ejecutado nada. Bases de las rutas:
- `P` = `/home/user/clavero-parte-3`
- `B` = `/home/user/clavero-parte-3b`
- Plan = `/home/user/Seguridad/docs/superpowers/plans/2026-12-24-clavero-3.0-parte-3.md`

## Decisiones

### R94-1. `sesionCambiar` se queda con `A_LA_PAPELERA` y `USADA` hasta la 3.17. Basta para la 3.13 y la puerta 1

**Motivos**
- En la 3.13 todos los cambios se guardan por `reemplazarDatosTemporal` (plan:1376). `sesionCambiar` solo hace falta en `unCambioPorRustYOtroPorLaListaTemporal` y en la medida de «guardar una», y para las dos vale el 11: escribe y sella la bóveda entera.
- El formato cumple la §3.4 del plan. No se guarda en el disco, así que la 3.17 puede cambiarlo sin migrar nada.

**Dónde se aplica**
- **3.13: ninguna ruta de la app llama a `sesionCambiar`.** La 2.1.2 ordena por título antes de cambiar (R88). `usada` y `papelera` dejan el orden del disco (`P/nucleo/src/boveda/cambios.rs:340-400`), y `orden_por_titulo` llega en la 3.14. El test llama al puente, con una bóveda ya ordenada por título.
- **3.17, el tope:** en 512 KiB caben 6 898 ids de 36 caracteres, y «Seleccionar todo» no tiene límite (`P/app/src/main/java/app/seguridad/vault/Selection.kt:43-46`). Los `que` con lista de ids (4, 5, 6, 8, 9 y 10) pasan al tope de `ANADIR`, 24 MiB + 4 KiB. Test: `todasALaPapelera`, con 10 000 entradas.
- **3.17, lo que vuelve:** su tabla dice qué devuelve cada cambio. Hoy `trash` da los ids movidos, y deshacer usa solo esos (`P/app/src/main/java/app/seguridad/vault/VaultStore.kt:1427-1442`). `sesionCambiar` solo da los bytes.

**Vuelve a mí si** la 3.13 necesita otro `que` o llamarla desde la app, o si la 3.17 tiene que cambiar su firma.

### R94-2. La prueba de `sesionCambiarMaestra` entra en la ronda actual de la 3.12b

La revisión lo dejaba a mi decisión (hueco 7).
- **Qué:** bloqueo y falta de memoria en cada punto, con 8 KiB de coste.
- **Motivo:** de las que guardan en una bóveda abierta, es la única que cambia la clave de los datos.

**Vuelve a mí si** la prueba descubre un fallo que pida cambiar la §3.2 o la §3.3.

### R94-3. Se amplía R71: `SinSecreto` queda cerrado a ocho tipos

`()`, `jlong`, `jint`, `jboolean`, `JByteArray`, `JString`, `JCharArray` y `JLongArray`.

**Motivos**
- Los tres arrays son el mismo tipo de `jni`, `JPrimitiveArray`: una referencia, no los datos (`jni-0.22.4/src/objects/jprimitive_array.rs:348-360`). Sigue sin poder salir una clave por valor.
- Del contenido se ocupa R90: se pone a cero si la sesión ya no vale.
- Cubren todo lo que devuelven las entradas de la §3.5, así que la parte 3 no debería pedir más.
- El test fija la lista exacta y rechaza otra implementación (`P/app/src/test/java/app/seguridad/nucleo/NucleoFuenteTest.kt:883-886`, `:927-928`).

**Vuelve a mí si** hace falta cualquier otro tipo, sobre todo `JObject`, una tupla o un array de Rust.

### R94-4. Cómo se mide en caliente, para que un 1,10 signifique algo

1. **Cinco procesos por lado, por turnos,** como ya se hace en frío (`B/jvm-check/src/test/kotlin/app/seguridad/medidas/Medidas.kt:344-351`). Cada uno calienta como hoy y da 10 muestras.
2. **La cifra de un lado es la mediana de las cinco medianas.** La fila enseña también la menor y la mayor de las cinco, y la diferencia en ms. El percentil 95 sale de las 50 muestras juntas.
3. **Un proceso con ruido se repite,** hasta 10 por lado. Si no bastan, la fila dice «CON RUIDO» y no decide.
4. **Si una fila pasa de su límite, se mide una vez más.** Solo cuenta si pasa las dos veces, y se apuntan las dos. Vale también para `bloqueo`. No vale para pruebas de seguridad (R93-5).

**Motivo:** hoy cada lado en caliente es un solo proceso (`Medidas.kt:360`). Entre pasadas, el lado de hoy va de 2,04 a 2,47 ms al guardar 1 000 sin tocar el código. Más muestras en el mismo proceso no lo arreglan.

**Comprobación del método:** dos pasadas seguidas en x86_64, con la máquina tranquila:
`env -u _JAVA_OPTIONS ./gradlew -p jvm-check medidas --no-daemon -Pmedidas=boveda3`
- En las filas de 10 000 y de 24 MiB, la relación no debe cambiar más de 0,10 entre las dos.
- Si cambia más, se pasa a 9 procesos.

**Vuelve a mí si** con 9 tampoco se cumple, o si una fila pasa de su límite las dos veces.

### R94-5. Los límites

Cambia C-28 de R43: se quita «o menos de 30 ms». Manda el caliente; el frío se apunta. Con 100 entradas no hay límite.

| Medida | Límite | Desde |
|---|---|---|
| Abrir y guardar, 1 000 y 10 000 entradas | 1,10, o como mucho 1 ms más que la 2.1.2 | Puerta 3 |
| Primera búsqueda, 1 000 y 10 000 entradas | Lo mismo | Puerta 2 |

**Motivos**
- Con 1 000 entradas, un 10 % son 0,2 ms: nadie lo nota y la medida no lo distingue. Con 1 ms de margen, el aviso salta hacia 1,5 veces; con 30 ms, hacia 12.
- Con 10 000 manda el 1,10, que ahí son de 2 a 12 ms y sí se puede medir.
- Lo de hoy cumple en la segunda medida: 1 000 entradas, +0,21 y +0,45 ms; 10 000, 1,00 y 1,02; primera búsqueda, 0,98 en las dos.

**Vuelve a mí** cualquier petición de relajarlos.

### R94-6. No se busca por qué guardar 1 000 sale más lento

**Motivos**
- La diferencia no crece con el tamaño: 0,04 ms con 100 entradas, de 0,04 a 0,45 con 1 000, y de −0,11 a 0,49 con 10 000. No parece un coste por byte ni uno fijo.
- El 1,02 de la primera pasada no es una diferencia.
- La 3.13 sustituye ese camino por la sesión.
- En frío, guardar también sale más lento, pero abrir y guardar juntos tardan 98 ms frente a 258 con 100 entradas, y 158 frente a 331 con 1 000.

**Vuelve a mí si,** ya con la sesión, pasa el límite de R94-5.

### R94-7. Los de 24 MiB se miden con 1 GiB de montón en los dos lados

- **Tiempos:** `boveda3` usa 1 GiB solo en ese tamaño. Es el que ya tiene `medidas` para `boveda` y `bloqueo` (`B/jvm-check/build.gradle.kts:104`). Los demás siguen en 256 MiB. El límite sigue en 1,25, con el método de R94-4.
- **Pico de memoria:** es la memoria residente de cada lado con su montón mínimo. El proceso hijo ya la da (`Medidas.kt:461-463`) y la búsqueda del mínimo la tira (`:372`). Con un montón holgado se contaría basura. El límite, «el de la 2.1.2», vale para el montón mínimo y para esa memoria. Punto de partida del mínimo: 475 MiB la 2.1.2 y 375 hoy.
- **«Solo la sesión» (puerta 1), en la 3.13:** el lado de hoy pasa a la sesión.
  - Abrir es `sesionNuevaClave`. Guardar una es `sesionCambiar` con el 11, y se descarta fuera del reloj.
  - La 2.1.2 cuenta lo mismo: `withUsed`, `fittedForSave`, `write` y `encodeFile`. Hoy su lado no cuenta los dos primeros.
  - La operación entera, con la lista temporal, se apunta hasta la puerta 3.

**Vuelve a mí si** algún lado no cabe en 1 GiB, o si «solo la sesión» pasa de 1,25 las dos veces.

### R94-8. Dónde entra, y nada frena la 3.6

- **La 3.6 se une tal cual.** Sus medidas ya dicen que una sola pasada no distingue. R94 contesta sus tres «Decisiones pendientes».
- **Paso 4 de la 3.6,** en un *commit* aparte tras la unión y antes de la 3.13, que toca el mismo archivo: R94-4, R94-5 y los dos primeros puntos de R94-7. Solo `Medidas.kt`, `MedidasTest.kt` y `medidas-parte-3.md`.
- **No se lanza una CI solo para esto.**
- **Tiempo:** la parte en caliente pasa de unos 2 minutos a 11 como mínimo (40 procesos de al menos 16 s, por las constantes del programa). Si `medidas-arm64` pasa de 120 de sus 150 minutos, se quitan las 100 entradas de esa parte.

**Vuelve a mí si** ni así cabe en los 150 minutos.

## Textos para el plan, de abajo arriba

- **:1720**, límite: «El de la 2.1.2, en el montón mínimo y en la memoria residente con ese montón (R94)».
- **:1718** y **:1712:** las dos filas de R94-5.
- **:1705:** «mediana de 20» pasa a «en frío, mediana de 20 procesos; en caliente, mediana de las medianas de 5 procesos por lado, por turnos (R94-4)». «Los límites se confirman con las medidas de la 3.6» pasa a «Los límites son los de R94».
- **:1549**, al final: «Dice también qué devuelve cada cambio. Los que llevan una lista de ids tienen el tope de `ANADIR`; test `todasALaPapelera`, con 10 000 entradas (R94)».
- **:1376**, al final: «En esta tarea ninguna ruta de la app llama a `sesionCambiar`: `orden_por_titulo` llega en la 3.14 (R94). `boveda3` pasa a medir la sesión (R94-7)».
- **:1316:** la lista de ocho tipos de R94-3.
- **:387:** «salvo en `ANADIR`» pasa a «salvo en `ANADIR`, en los cambios con una lista de ids (desde la 3.17, R94)».
- **Tras la :926:** «- [ ] **Paso 4 (R94):** `boveda3` con cinco procesos por lado en caliente y 24 MiB con 1 GiB. En un *commit* aparte, antes de la 3.13».

## Condiciones

| Quién | Qué | Hecho cuando |
|---|---|---|
| Autor de la 3.12b | La prueba de R94-2, en esta ronda | Un mutante que entregue tras el bloqueo la hace fallar |
| Revisor de la 3.12b | Ese diff, con lo demás de la ronda | Antes de unir |
| `implementer`, paso 4 de la 3.6 | R94-4 y R94-7. En `MedidasTest`, con cifras inventadas: un proceso lento de cinco no cambia la fila, y el límite se cumple por 1,10 o por 1 ms | Las dos pasadas, en `medidas-parte-3.md` |
| Un revisor | El diff del paso 4: mismo trato a los dos lados, y un fallo del núcleo sigue en rojo | Antes de unirlo |
| Revisor de la 3.13 | Que nadie en `app/src/main` llama a `sesionCambiar`, y las medidas de R94-7 | Puerta 1 |
| Quien orquesta | Los textos del plan y el registro | Ya |

## Lo que no he podido comprobar

- **Que cinco procesos basten.** Lo estimo con tres pasadas de un proceso por lado. Lo dirán las dos pasadas de R94-4.
- **arm64.** No hay cifras de `boveda3`, y no sé cuánto tarda hoy `medidas-arm64`.
- **La causa exacta de la diferencia al guardar 1 000.** Solo he visto que no crece con el tamaño.
- **La ronda en marcha de la 3.12b.** No he visto sus arreglos. Tampoco las cifras de la pila en ART y arm64 (CI #228): de ellas depende la `ZONA`, no R94.

**Revisión experto-seguridad-cripto:** no cambian formatos, primitivas ni claves, y ninguna garantía baja. R94-2 añade una prueba al cambio de clave.
**Revisión Doctor Rust PhD:** los dos tipos nuevos de `SinSecreto` son referencias locales, sin `unsafe` nuevo.
**Revisión Ingeniero Móvil Senior:** estas cifras son de una JVM y no dicen lo que tarda un móvil.

## Para `progress.md`

> - **Ruling R94 (1-1-2027), `director-r94-medidas.md`:** **(1)** `sesionCambiar` se queda con `A_LA_PAPELERA` y `USADA` hasta la 3.17; basta para la 3.13 y la puerta 1. En la 3.13 ninguna ruta de la app la llama, porque el orden por título llega en la 3.14. La 3.17 sube el tope de las listas de ids y dice qué devuelve cada cambio. **(2)** La prueba de `sesionCambiarMaestra`, punto por punto, entra en la ronda de la 3.12b. **(3)** Amplía R71: `SinSecreto` admite también `JCharArray` y `JLongArray`, y queda cerrado a ocho tipos. **(4)** En caliente, `boveda3` mide cinco procesos por lado, por turnos, y compara las medianas de sus medianas; un límite cuenta si se pasa en dos medidas. **(5)** Cambia C-28 de R43: abrir y guardar, y la primera búsqueda, con 1 000 y 10 000 entradas, 1,10 o como mucho 1 ms más que la 2.1.2; se quitan los 30 ms. **(6)** No se busca la causa de que guardar 1 000 salga más lento: no crece con el tamaño y la 3.13 sustituye ese camino. **(7)** Los 24 MiB se miden con 1 GiB en los dos lados, y el pico, con el montón mínimo de cada uno; «solo la sesión», en la 3.13. **(8)** La 3.6 se une ya; lo de medir es su paso 4, antes de la 3.13.
