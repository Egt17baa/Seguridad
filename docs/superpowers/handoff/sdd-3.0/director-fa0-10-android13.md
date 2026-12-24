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
