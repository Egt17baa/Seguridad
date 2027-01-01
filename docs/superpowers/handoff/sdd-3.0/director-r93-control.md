## Ruling R93

**Veredicto: aprobado con cambios.** Opción A con N = 3, pero solo se repite si el control vuelve exactamente igual que una pasada buena. B no se abre ahora. C vale solo hasta que A esté unida.

**Qué afloja A.** El rojo a la primera era el único aviso de que el llenado empeora, y eso también afecta a las pasadas buenas: si quedan migas, salen bien sin probar nada. Si volviera la mitad de las veces, el control pasaría el 87 % con tres intentos. Por eso cada vuelta se escribe y tiene tope (R93-3).

**Decisiones (para `progress.md`)**
1. **R93-1:** el control «sin buscar antes la clase» tiene hasta 3 procesos y vale si uno no vuelve y enseña 20 marcos o más. Solo se repite si sale todo lo de una pasada buena: los pasos, su línea, salida 0 y de 1 a 19 marcos. Cualquier otro resultado es rojo al momento, y tres vueltas también. Es igual en todas las API. Las pasadas buenas no se repiten nunca.
2. **R93-2:** el control va siempre con `PuenteSolo`. Si la 3.6 bis lo saca a `ida-y-vuelta.sh`, el control va con él, en los cinco Android.
3. **R93-3:** cada vuelta se apunta en `progress.md`. Vuelve al director, y entonces se abre B, con dos vueltas en un mismo trabajo, vueltas en dos CI seguidas o una sola fuera de Android 13. Sustituye en R65-2 a «también vuelve si el control regresa»; por debajo de 20 marcos sigue volviendo.
4. **R93-4:** el rojo de la #225 queda con causa probable (migas), no probada. No reabre la cuenta de R65-2 ni frena la 3.12. Hasta unir A, un rojo con «fin de los pasos» y de 1 a 19 marcos se repite una vez y se apunta; el segundo vuelve al director.
5. **R93-5:** no cambian el 5 de 5 de `java` ni la puerta 1. Allí se busca una fuga y un rojo en cualquier pasada es rojo (R79). R93 no es precedente para pruebas que tienen que salir bien.

**Texto para el guion.** Sustituye a las líneas 260-263, tras el `setprop … 1` y su comprobación. En el comentario de arriba se quita desde «That holds only».
```bash
# R93: a process that comes back just as a good run does had some bytes left (`jni` asks for 48) and shows nothing. The search is
# kept for the whole process, so only a new one can try again: three at most, each return is told, and anything else fails at once.
for intento in 1 2 3; do
    puente_solo "$ESPERA" ""
    marcos="$(marcos_del_nucleo "$pid" "$so")" || exit 1
    mas="${marcos#* }"
    [ "$salida" = "$pid 0"$'\n'"$pasos"$'\n'"$bien"$'\nsalida 0' ] && [ "$mas" -ge 1 ] && [ "$mas" -lt 20 ] || break
    di "$que, intento $intento de 3: vuelve, con $mas marcos del núcleo en la pila como mucho. Quedaba memoria y no prueba nada."
    echo "::warning::El control del puente ha vuelto en el intento $intento de 3 (R93)."
done
adb_ shell setprop debug.clavero.sinbusqueda 0
```
Los dos `falla` y el `di` del final siguen detrás y sin sangrar, con «intento $intento de 3». El primero añade la línea «El puente falla: …», si la hay, y la salida.

**Prueba que lo fija:** `theControlOfTheBridgeIsRepeatedOnlyWhenItComesBackWell`, en `WorkflowHardeningTest`, en rojo antes. Ejecuta el bloque real con funciones simuladas, como `goodRuns`:
- **Verde:** recursión en el intento 1, 2 o 3, con ese número de procesos, cada vuelta escrita y la propiedad a 0 al acabar.
- **Rojo tras tres procesos:** tres vueltas. **Rojo tras uno:** vuelta con 0 o con 20 marcos, «El puente falla», salida distinta de 0, parado en «llenando el montón», o no vuelve con 19 marcos.
- **Mutantes que tiene que ver:** cuatro intentos, sin `|| break`, sin el `di` de la vuelta, y un bucle de las pasadas buenas que repita.

**Motivos**
- Repetir exige otro proceso: la clase buscada se queda en un `OnceLock` (`/home/user/Seguridad/nucleo/src/jni/mod.rs:1163-1173`).
- La causa de la #211 está medida: `jni` pide 48 bytes y quedaban de 0 a 144 (`/home/user/Seguridad/docs/superpowers/handoff/sdd-3.0/tarea-bloque-3-informe.md:141-142`). La #225 da el mismo síntoma (`/tmp/claude-0/s/660241588741/scratchpad/emu225.log:288-290`).
- Según el registro, desde el arreglo hay 1 vuelta en unas 13 pasadas de Android 13: un 8 %, y hasta un 32 % con el 95 % de confianza. Con tres intentos, el rojo falso baja al 0,05 % (3 % en el peor caso), si son independientes.
- La búsqueda está además fijada en la fuente, también para *release* (`/home/user/Seguridad/app/src/test/java/app/seguridad/nucleo/NucleoFuenteTest.kt:1087-1110`).
- B no sale barato: ya se guardan los errores y se piden cinco negativas seguidas (`/home/user/Seguridad/app/src/pruebaAbort/java/app/seguridad/pruebaabort/ComprobarArt.kt:98-138`), y aun así queda algo.

**Condiciones**
- **Implementador de la 3.6 bis:** guion, test y `jvm-check` entero. Además, en el emulador de Android 13 sin KVM, la sección del puente con el llenado de antes de `17f22900` (volvía 4 de 5), para ver una vuelta real y su repetición. Si esa vuelta no cumple la condición del bucle, vuelve a mí; no se ensancha.
- **Revisor:** lee el diff antes de unir. **Coordinadora:** registro y plan de la 3.6 bis, ya. Hecho cuando una CI entera salga en verde con el guion nuevo.

**No he podido comprobar:** no he ejecutado nada. El registro de la #225 no dice cuánta memoria quedaba, ni si aquel proceso acabó con la línea buena y salida 0. Tampoco sé si los intentos son independientes, ni cómo se porta el control en Android 14, 15 y 17. Las 13 pasadas salen de `progress.md`, no de los trabajos.
