# Director: R65, FA0-10 en Android 13

Para guardar en `docs/superpowers/handoff/sdd-3.0/director-fa0-10-android13.md`. Leído: `tarea-bloque-3-informe.md` §10 y §11, los dos *commits*, `fa0-10.sh`, `comun.sh`, `fa0-08.sh` y la app de prueba. No he ejecutado nada; las CI, solo consultadas.

**Lo primero: comprueba que la CI corre el código nuevo.** A las 16:25 UTC la rama remota seguía en `439fecdb`, el *commit* de la #212, y no aparecía ninguna ejecución posterior. Tu rama local está en `1e8529ce`. Si se lanzó antes de subir, repite el código viejo y no vale.

## R65-1. Los dos arreglos: aprobados

Se conserva el resultado esperado en todas las API: no vuelve y 20 marcos o más.

### El llenado nuevo

- **En el control no veo un verde falso.** Para pasar tiene que haber acabado de llenar (`PASO_LLENO`), no volver y enseñar 20 marcos del núcleo. Sin recursión se ven de 3 a 10. Si quedan migajas, vuelve y da rojo.
- **En las dos pasadas buenas sí queda un hueco, y ya estaba.** `faltaMemoria` da por bueno cualquier `OutOfMemoryError`, también uno anterior a entrar en el núcleo (`ComprobarArt.kt`). Con el montón más lleno, eso es más fácil. El control usa el mismo programa y lo hace poco probable, pero no lo descarta en cada pasada.

**Arreglo:** cada pasada buena cuenta también sus marcos. Exige de 1 a 19 y los escribe. En `fa0-10.sh`, dentro del bucle de CheckJNI, antes del `di`:

```bash
marcos="$(marcos_del_nucleo "$pid")" || exit 1
mas="${marcos#* }"
[ "$mas" -ge 1 ] && [ "$mas" -lt 20 ] || falla "$que: acaba bien, pero con $mas marcos del núcleo en la pila como mucho: tenían que ser de 1 a 19. Sin ninguno, la memoria faltó antes de llegar al núcleo."
```

El `di` añade el número. En Android 13 se han visto de 3 a 10 en 7 de 7. **En Android 16 no consta:** si sale 0, vuelve al director, no se baja el mínimo.

### `pulsa`

**No veo un verde falso.**

- Si repite un toque que sí llegó, el cierre se sigue comprobando con el proceso, el motivo, el estado y los tres detectores. Tocar otro botón daría otra señal, y rojo.
- Si `adb` no da el proceso, `pulsa` lo toma por cerrado. Después no cuadraría el registro de Android, y daría rojo.
- **Lo que puede tapar** es una app que tarda en reaccionar: el segundo toque la «arregla». Por eso los toques perdidos se cuentan y tienen tope (R65-2).

## R65-2. Cuánta evidencia

**Tu propuesta vale para empezar el bloque A,** con un paso más antes de tocar la bóveda.

| Para | Hace falta |
|---|---|
| Empezar el bloque A (3.4, 3.5 y 3.6, pasos 1 y 3) | Una CI entera en verde, con `emulador` en 33 y 36, sobre el código con los dos arreglos |
| El primer *commit* que toque `vault/`, los formatos o el puente publicado (`nucleo/src/jni`) | **Tres verdes seguidos de `emulador (4k33)`**, contando ese. Al menos uno, en 33 y en 36, con los marcos de R65-1 |
| Cerrar la puerta del tramo 0 | Lo anterior y las CI que haya habido, sin ningún rojo de FA0-10 sin causa |

**Por qué basta con una para empezar.** Los dos fallos dan rojo, nunca un verde falso, y la causa del puente está medida. Nueve de nueve sin KVM todavía admite un fallo de cada cuatro (límite del 95 %), así que lo que falta por saber es si el control es estable. Eso lo dicen las pasadas siguientes.

**Sin modo corto.** Para los verdes que faltan se repite solo el trabajo `emulador (4k33)` de una CI terminada. No hace falta código nuevo. Un toque perdido es demasiado raro para medirlo con unas decenas de pasadas.

**Reglas de la cuenta:**

- Un rojo de FA0-10 la pone a cero. No se borra repitiendo: primero la causa.
- Cada CI apunta en `progress.md` los marcos del control y de las pasadas buenas, los segundos y los toques perdidos.
- Un toque perdido en una CI se apunta y no frena. **Vuelve al director** si hay dos o más en la misma ejecución, o en dos CI seguidas.
- También vuelve si el control regresa o se queda por debajo de 20 marcos, en cualquier API.

## R65-3. `fa0-08.sh` y `abre_crea_tu_boveda`: cuando aparezca

No se tocan ahora. Son dos toques por pasada, un fallo da rojo, y cambiarlos obliga a volver a probar guiones que hoy están en verde.

Si `fa0-08.sh` falla justo después de «Entendido» o de saltar la guía:

- No frena el bloque A.
- Se repite ese trabajo una vez, apuntado.
- Se arregla en ese momento, en `comun.sh` y para los dos: se repite el toque solo si una lectura entera posterior enseña todavía la pantalla de antes con su botón, y queda escrito.

## Coste si me equivoco

- **R65-1:** una pasada buena que no llega al núcleo. Lo cierra el recuento.
- **R65-2:** una CI perdida por un control inestable. El bloque A no toca la bóveda ni el puente publicado.
- **R65-3:** otra CI perdida, sin riesgo para el resultado.

## No comprobado

- El llenado nuevo en Android 16, y en Android 13 con KVM.
- La causa del toque de la #212. Sigue siendo una hipótesis.
- Los marcos de las pasadas buenas en Android 16.

## Tareas

| Qué | Quién | Cuándo |
|---|---|---|
| Comprobar qué *commit* corre la CI; si es el viejo, subir y lanzarla otra vez | La sesión coordinadora | Ya |
| El recuento de marcos en las pasadas buenas, con su caso en el test del guion | Quien hizo `17f22900` | Antes del primer *commit* que toque la bóveda o el puente. No detiene la CI en marcha |
| Los verdes segundo y tercero de `emulador (4k33)` | La sesión coordinadora | Durante el bloque A |

## Revisiones

- **Revisión experto-seguridad-cripto:** el control sigue probando que la búsqueda hace falta, y la app publicada la hace siempre (`nucleo/src/jni/mod.rs:812-818`). Los mensajes nuevos solo enseñan ventanas y textos fijos de la app de prueba.
- **Revisión Ingeniero Móvil Senior:** `SIN_PULSAR` no se guarda en el estado, así que un proceso nuevo siempre la enseña (`PruebaAbortActivity.kt:45`). `pulsa` exige verla antes de tocar.
- **Revisión Doctor Rust PhD:** sin cambios en `nucleo/`.

## Textos para el Abogado Digital (revisión final)

Ninguno: todo es de la app de prueba, que no se publica.

## Para `progress.md`

- **Ruling R65 (24-12-2026):** FA0-10 en Android 13. Aprobados `17f22900` y `4fb1c1ce`, con el mismo resultado esperado en todas las API. Las dos pasadas buenas del puente contarán también sus marcos (de 1 a 19), porque hoy valdría una falta de memoria anterior al núcleo. Para empezar el bloque A basta una CI entera en verde, en 33 y 36, sobre el código arreglado. Antes del primer *commit* que toque `vault/`, los formatos o el puente publicado, tres verdes seguidos de `emulador (4k33)`, repitiendo solo ese trabajo; un rojo de FA0-10 pone la cuenta a cero. Cada CI apunta marcos y toques perdidos; dos toques perdidos en una ejecución, o en dos CI seguidas, vuelven al director. `fa0-08.sh` y `abre_crea_tu_boveda` se arreglan cuando aparezca el fallo.

---

## R65-4. El mínimo cuenta solo los marcos de la `.so` (24-12-2026)

**Decisión: se cambia ya, antes de la siguiente CI, pero no con `base.apk (offset`. Se cuenta por la posición de la `.so` en el APK.** La #213 no se corta.

**Porqué**

- El defecto es mío. R65-1 decía «sin ninguno, la memoria faltó antes de llegar al núcleo», y con el recuento de hoy eso no es cierto.
- `base.apk (offset` separa bien en Android 13, pero no en Android 16. Lo he leído en el código público de Android, etiquetas `android-13.0.0_r1` y `android-16.0.0_r1`:
  - En las dos, ART escribe `(offset …)` si el mapa tiene `elf_start_offset` distinto de 0 (`native_stack_dump.cc:385`).
  - En la 16, `Unwinder::FillInDexFrame` pone ese valor también a los marcos del código de la app. En la 13 no lo hace.
- El APK de prueba lleva los `.dex` sin comprimir (mirado en `/home/user/clavero-bloque/app/build/outputs/apk/pruebaAbort/app-pruebaAbort.apk`), así que su posición nunca es 0. En Android 16, los marcos de la app saldrían como `base.apk (offset 3000)` y seguirían contando.
- La posición de la `.so` sí es única. En ese APK es `2598000`, en hexadecimal. `emulador.py mapeado` ya la calcula.
- El `BuildId` no sirve: la `.so` no lo lleva, y no se añade a lo publicado para una prueba.

He probado los tres recuentos con pilas inventadas, fuera del repositorio:

| Pila | Hoy | `(offset` | Posición de la `.so` |
|---|---|---|---|
| 4 del núcleo y 6 de la app, forma de Android 13 | 10 | 4 | 4 |
| 4 del núcleo y 6 de la app, forma de Android 16 | 10 | **10** | 4 |
| Solo 6 de la app, forma de Android 16 | 6 | **6** | 0 |
| Control: 114 del núcleo y 6 de la app | 120 | 120 | 114 |

**Qué se cambia** (el autor de `e9674702`)

1. **`emulador.py`:** sacar de `mapeado` el cálculo de `inicio` a una función, y añadir la orden `posicion <apk> <abi>`, que lo escribe en hexadecimal, en minúsculas y sin `0x`. `mapeado` usa la misma función.
2. **`comun.sh:118`:** `marcos_del_nucleo <pid> <posición>`. Solo cambia el patrón:
   - antes, `if (\$0 ~ /\/base\.apk/)`
   - después, `if (\$0 ~ /\/base\.apk \(offset $2\)/)` (`$2` va sin escapar: lo pone bash).
   - Sin posición da `0 0`, es decir, rojo.
   - El comentario dice que el código de la app también nombra `base.apk`, y que en Android 16 lleva además su propio `offset`.
3. **`fa0-10.sh`:**
   - Una vez, antes del bucle: `so="$(py posicion "$apk" x86_64)"`, y falla si no cumple `^[0-9a-f]+$`.
   - Se pasa en las dos llamadas.
   - En el comentario del control, «from four to ten» pasa a «four at most».
4. **Lo que no cambia:** de 1 a 19 en las pasadas buenas y 20 o más en el control.
5. **`WorkflowHardeningTest`**, en rojo antes:
   - la línea exacta;
   - `framesOf` con la posición `1000`, que es la que ya usan sus pilas;
   - las tres primeras filas de la tabla, y sin posición, `0 0`;
   - el bucle simulado, con `so` definido.

**Antes de unir,** el autor pasa el recuento nuevo por los 22 registros. Yo no los he visto.

- Las 7 pasadas buenas tienen que dar de 1 a 4.
- Todos los controles que no volvieron tienen que dar 20 o más. Cada vuelta suma cinco marcos del núcleo, así que quitar los de la app debería notarse poco.
- En cada registro, las líneas `base.apk (offset` tienen que llevar un solo valor: la posición de la `.so` en el APK con el que se hizo. Si ese APK ya no está, se usa el valor del registro y se dice.
- Si algo no cuadra, vuelve al director. No se baja ningún mínimo.

**En Android 16 no consta el recuento de una pasada buena.** Lo dirá la siguiente CI:

- Se esperan como mucho 4, porque es la misma `.so`.
- Con 0, sale rojo y vuelve al director.
- De 5 a 19, sale verde, pero se apunta y se mira antes de contarla.

**Cuenta de R65-2**

- La #213, si sale entera en verde, vale para empezar el bloque A y como primer verde de los tres. El bloque A no espera a este cambio.
- El verde «con los marcos de R65-1», en 33 y en 36, tiene que ser con el recuento nuevo.
- Un rojo de FA0-10 sigue poniendo la cuenta a cero, también si es por el formato del registro.

**Coste si me equivoco:** una CI en rojo porque Android escriba la línea de otra forma. Un recuento de más, y con él un verde falso, exigiría que un marco de la app llevara la posición exacta de la `.so`.

**Límites:** he leído el código de Android de la primera etiqueta de cada versión, no el de la imagen exacta del emulador. No he ejecutado nada en un emulador.

**Revisión experto-seguridad-cripto:** solo cambia la prueba. El mínimo pasa a demostrar que la falta de memoria llegó al núcleo, y falla hacia el rojo. Al registro de la CI solo salen los números y la posición de la `.so`.

**Revisión Ingeniero Móvil Senior:** el mapa de los `.dex` sin comprimir explica la diferencia entre Android 13 y 16 (`Unwinder.cpp`, `FillInDexFrame`). El APK publicado no cambia.

**Revisión Doctor Rust PhD:** no se toca `nucleo/` ni las opciones del enlazador. La `.so` no lleva nota GNU (mirado en el APK), por eso se descarta el `BuildId`.

**Textos para el Abogado Digital (revisión final):** ninguno.

### Para `progress.md`

- **Ruling R65-4 (24-12-2026):** el recuento de marcos de FA0-10 cuenta solo los de la `.so`, por su posición en el APK (`base.apk (offset <posición>)`), y se cambia antes de la siguiente CI. `base.apk (offset` a secas no basta: en Android 16 los marcos del código de la app también lo llevan (código público de Android, `Unwinder::FillInDexFrame`). No cambian los límites: de 1 a 19 en las pasadas buenas y 20 o más en el control. Antes de unir, se pasa por los 22 registros guardados: las 7 buenas, de 1 a 4; los controles que no volvieron, 20 o más. La #213, si sale entera en verde, vale para empezar el bloque A y como primer verde de R65-2; el verde con marcos tiene que ser con el recuento nuevo, en 33 y en 36. Un 0 vuelve al director; de 5 a 19 en Android 16 se mira antes de contarlo.

---

## R65-5. Se une el recuento nuevo, y el toque perdido se explica antes de arreglarlo (24-12-2026)

### 1. Los registros: sustituyen a los 22, y `a0be6eab` se une tal cual

He pasado el recuento del *commit* por los 12 registros guardados y sale lo mismo que en `tabla.md`:

- **Las 8 pasadas buenas:** 3 y 4.
- **Los 4 controles:** 243, 243, 243 y 248 como mucho.
- **La posición:** `2598000` es el único `offset` en los 12, y es la que da `emulador.py posicion` para ese APK.

**Por qué valen:** los 22 eran un medio para ver que el recuento separa las pasadas buenas del control. Estos lo demuestran con su APK al lado, que con los otros quizá no se podía. Además hay una pasada con la app compilada, como en la CI. El §13 del informe ya dice que los 22 se borraron y que el recuento nuevo no pasó por ellos; esa frase se queda.

Los registros no se suben al repositorio. Se guardan hasta tener los tres verdes de R65-2.

**Límites:** en Android 16 sigue sin constar el recuento nuevo; lo dirá la siguiente CI, como dice R65-4. No he ejecutado los tests.

### 2. El toque: se mantiene R65-2, sin espera nueva

**Por qué no esperar al foco y al dibujo:**

- `pulsa` ya lee la pantalla entera antes de tocar, y exige ver el botón y la línea «Ningún botón pulsado todavía.».
- En la #213, después de perderse el toque, el foco y el destino eran los de la app de prueba (registro del trabajo `159586211366`). Nada indica que esa espera lo hubiera evitado.
- Si la ponemos ahora y no se repite, no sabremos si lo arregló.

**Lo que sí se hace, antes de la siguiente CI:** que el mensaje del toque perdido diga por qué. Al descartar un toque, Android suele escribir el motivo con la etiqueta `InputDispatcher` («Dropping event because…», «Dropped event because it is stale.»; leído en `InputDispatcher.cpp` de Android 13).

- En `pulsa`, solo cuando un toque se ve perdido, se añaden al mensaje las últimas 3 líneas de `InputDispatcher` que contengan `Dropp`, o «Android no dice que lo haya descartado».
- No cambia el momento del toque ni las veces que se repite.
- Con un caso en `aTapIsRepeatedOnlyWhenItIsSeenToBeLost`, en rojo antes.

**Cómo se cuenta:**

- La #213 lleva un toque perdido. El de la #212 no cuenta como visto, porque aquel guion no lo registraba.
- Si se repite en la siguiente CI, vuelve al director con esa línea:
  - Si Android lo descartó, se espera a lo que diga el motivo, y no a otra cosa.
  - Si Android lo entregó, el fallo está en la app de prueba y se mira ahí.

### 3. Una cosa más, del control en Android 13

«No vuelve en 26 s» no es exacto. El tope eran 90 s, así que el proceso **se acabó solo** a los 26 s.

- **El control vale:** el último paso es el del montón lleno, y se ven 243 marcos del núcleo.
- **La causa no consta.** Lo más probable es que la recursión agotara la pila.
- En el mismo *commit* que el punto 2, el mensaje del control escribe también el código de salida, que `$salida` ya tiene: `$(grep -x -E 'salida [0-9]+' <<< "$salida" || echo "sin salida")`. Es solo informativo; no se añade ninguna condición.

### 4. Orden y puertas

1. Se une `a0be6eab`.
2. El mismo autor hace el *commit* de los puntos 2 y 3, con `jvm-check` entero.
3. Va todo en la siguiente CI.

- **El bloque A puede empezar ya.** Las nueve puertas de R42-4 están en verde en la #213. Los dos `emulador-campo` seguían en marcha cuando lo miré, y no son puerta.
- **La #213 es el primer verde de los tres.** El toque perdido no pone la cuenta a cero.
- **Falta un verde en 33 y en 36 con el recuento nuevo** antes del primer *commit* que toque la bóveda, los formatos o el puente.

**Coste si me equivoco:** otro toque perdido, que se repite solo y queda escrito, o un rojo. Nunca un verde falso.

**Revisión experto-seguridad-cripto:** solo cambia la prueba. Las líneas nuevas son del sistema y solo salen en el emulador de FA0-10, con la app de prueba y sin datos.

**Revisión Ingeniero Móvil Senior:** primero el motivo que da Android y después la espera que toque. El APK publicado no cambia.

**Revisión Doctor Rust PhD:** no se toca `nucleo/`. El control sigue demostrando que buscar antes la clase hace falta en Android 13.

**Textos para el Abogado Digital (revisión final):** ninguno.

### Para `progress.md`

- **Ruling R65-5 (24-12-2026):** se une `a0be6eab`. Los 12 registros nuevos de Android 13 sustituyen a los 22 borrados: el director ha pasado por ellos el recuento del *commit*, con 3 y 4 en las 8 buenas, de 243 a 248 como mucho en los 4 controles y un solo `offset`, `2598000`. Se guardan fuera del repositorio hasta los tres verdes de R65-2. El toque perdido de la #213 se apunta y no frena; no se añade ninguna espera sin conocer la causa. Antes de la siguiente CI, el mensaje del toque perdido lleva el motivo que escribe Android (`InputDispatcher`), y el del control, el código de salida: en Android 13 el proceso se acabó solo a los 26 s, sin que conste la causa, y el control vale. Si el toque se repite en la siguiente CI, vuelve al director con ese motivo. El bloque A puede empezar: las nueve puertas de R42-4 están en verde en la #213, que es el primer verde de los tres.

---

## R65-6. El toque perdido: primero lo dice la app, y de Android solo salen números (24-12-2026)

**Decisión:** no se admite la excepción. El parche no se une y la guarda no se abre. En su lugar, la app de prueba cuenta los toques que le llegan, y del registro sale solo cuántos descartes hay de cada motivo.

El autor hizo bien en parar. Mi R65-5 tenía dos fallos:

- Pedía líneas enteras, y esa regla es buena: pueden llevar nombres de otras ventanas.
- `Dropp` no bastaba. Android 13 y 16 escriben «Not sending touch…» cuando la ventana está en pausa o no responde. El parche lo habría dado por «no descartado». (Leído en `InputDispatcher.cpp` de las dos versiones.)

### 1. Qué se hace

**a) En `PruebaAbortActivity`,** una línea fija más en la pantalla: `Toques: 0; tapados: 0.`

- Se cuenta en `dispatchTouchEvent`, solo con `ACTION_DOWN`. «Tapados» son los que traen `FLAG_WINDOW_IS_OBSCURED`.
- Ahí se ven también los que la app ignora: Android llama a la actividad antes de aplicar `filterTouchesWhenObscured`, que pone `secureWindow()` (`DecorView.java:453` y `ViewGroup.java:2634` de Android 13).
- La línea está siempre, para que un toque no mueva los botones.
- `que_se_ve` ya enseña los textos de la app, así que sale sola en el mensaje.

**b) `motivos_del_toque <segundos>`, en `comun.sh`,** con su línea exacta en `detectors`. La regla no cambia: líneas enteras y solo salen números.

- Lee `logcat -d -v epoch` desde el toque (`SECONDS` menos la hora del toque, más 1) y da ocho números:

```awk
$1 >= d { t++ }
$1 >= d && / InputDispatcher *:/ {
  if (/touchable window|touched window|no targets/) a++; else if (/stale/) b++; else if (/paused/) c++
  else if (/not respon/) e++; else if (/untrusted touch/) f++; else if (/dispatch is disabled/) g++
  else if (/[Dd]ropp|Not sending/) h++ }
END { print t+0, a+0, b+0, c+0, e+0, f+0, g+0, h+0 }
```

- Son: líneas leídas, sin ventana, caducado, en pausa, no responde, tapado por otra app, entrada desactivada y otro motivo. Los nombres los pone el guion.
- Si no son ocho números, o las líneas leídas son 0, dice «no se lee». Nunca un cero falso, y nunca hace fallar la prueba.
- Una sola llamada, la del toque perdido. No se añade nada antes del toque.

He probado ese `awk` con líneas inventadas de las dos versiones, fuera del repositorio, y cuenta cada motivo en su sitio. No lo he probado en un emulador.

**Tests, en rojo antes:**

- Las líneas de Android 13 y 16, cada una en su motivo. Las de antes del toque y las de otra etiqueta no cuentan.
- Una línea con el nombre de una ventana no deja salir ese nombre.
- Un registro vacío da «no se lee».
- Que `por_que_se_perdio`, tal como venía, lo rechace la guarda.

### 2. Sí, el límite cambia la lectura

Se retira «si Android lo entregó, el fallo está en la app». Ahora:

| Toques | Tapados | Motivo de Android | Qué quiere decir |
|---|---|---|---|
| 0 | 0 | Alguno | Android lo descartó. Se espera a lo que diga ese motivo |
| 0 | 0 | Ninguno, o no se lee | **No se sabe.** No se afirma nada |
| 1 o más | 1 o más | – | Llegó con otra ventana encima, y la app lo ignora a propósito. Se mira qué ventana era |
| 1 o más | 0 | – | Llegó y el botón no lo tomó. Se mira la app de prueba, y si a Clavero le pasa lo mismo nada más abrirse |

Los números de Android valen solo para el rato desde el toque. Si hay más de un motivo, se apuntan todos y no se elige uno.

### 3. Lo demás

- `8ab0d3af` se une.
- **La cuenta de verdes no cambia:** no se toca el núcleo ni lo que FA0-10 exige. La #213 sigue siendo el primero.
- Va en la siguiente CI, sin retrasar la 3.4. Si no llega a tiempo, la CI sale sin esto.
- Si el toque se repite, vuelve al director con esa fila de la tabla.

**Coste si me equivoco:** un número que no aclara nada y otra CI. No puede dar un verde falso: ni la línea ni los números deciden nada.

**Quién:** el autor de `8ab0d3af`.

**Revisión experto-seguridad-cripto:** del registro del sistema siguen saliendo solo números, también en un guion de prueba.

**Revisión Ingeniero Móvil Senior:** el recuento va en la actividad de la variante, antes del filtro de ventanas encima. `app/src/main` no cambia.

**Revisión Doctor Rust PhD:** no se toca `nucleo/`.

**Textos para el Abogado Digital (revisión final):** ninguno; esa pantalla no se publica.

### Para `progress.md`

- **Ruling R65-6 (24-12-2026):** no se admite sacar líneas enteras de logcat por el toque perdido; el parche `r65-5-toque-perdido.diff` no se une. La app de prueba enseña cuántos toques le llegan y cuántos tapados, contados en `dispatchTouchEvent`, antes de `filterTouchesWhenObscured`. Del registro sale solo cuántos descartes de `InputDispatcher` hay de cada motivo de una lista cerrada (`motivos_del_toque`, en `detectors`), también los «Not sending touch…», que `Dropp` no veía. Se corrige R65-5: con 0 toques y ningún motivo, no se sabe; con toques tapados, la app los ignora a propósito; con toques sin tapar, se mira la app de prueba. Nada de esto decide el resultado ni cambia la cuenta de verdes. Va en la siguiente CI si llega a tiempo. `8ab0d3af` se une.
