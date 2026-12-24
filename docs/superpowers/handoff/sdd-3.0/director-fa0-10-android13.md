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
