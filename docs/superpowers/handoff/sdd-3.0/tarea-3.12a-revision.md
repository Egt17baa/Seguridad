## Revisión de la 3.12, primera mitad

**Resultado: se une con arreglos.** No hay hallazgos críticos ni altos. Hay 1 defecto medio, 4 bajos y 2 menores, más 1 nota informativa.

No he ejecutado nada: solo tengo lectura. Las salidas de pruebas del informe del autor no las he reproducido. Las rutas relativas parten de `/home/user/clavero-parte-3/`.

## Defectos comprobados

### Media

**M-1. El examen de las `.so` no mira la `.so` del APK.**
- R71 pide que el `.text` con símbolos sea «byte a byte el de la `.so` que va en el APK» (`docs/superpowers/handoff/sdd-3.0/director-parte-3-r71.md:31`). La cabecera del script afirma «what is read here is what is published» (`scripts/nucleo/comprobar-pila-so.sh:9-10`).
- En la CI, el script recibe `$RUNNER_TEMP/jniLibs`, que compila el propio trabajo `nucleo` (`.github/workflows/build-apk.yml:941` y `:952`).
- La `.so` del APK la compila otro trabajo, con `cargoAndroid` (`:108-112`). Allí se extrae (`:124`) y solo pasa `comprobar-so.sh` (`:130`).
- Los flags son equivalentes (`gradle/nucleo.gradle.kts:79-84`), así que lo probable es que coincidan, pero ninguna puerta lo comprueba. Si las dos compilaciones se separan, el examen seguiría en verde sobre un binario que no se publica.
- **Mitigación mínima:** pasar el script sobre `$RUNNER_TEMP/so/lib`, o comparar en la CI el `.text` de las tres `.so` del APK con el de las examinadas.

### Baja

**B-1. Ningún test fija `MARGEN`** (`nucleo/src/pila.rs:30`).
- `solo_si_cabe` (`:163-170`) usa la propia constante. El hilo de 96 KiB (`:185`) ya no cabe solo por `ZONA`. `NucleoFuenteTest` no la nombra.
- Con `MARGEN = 0` no veo ningún test que caiga. Ese margen es lo que aparta la escritura de las páginas que ART protege y deja sitio al marco de una señal. Sin él, el fallo sería un cierre del proceso.
- **Mitigación:** exigir el valor en el test de fuente, o añadir un hilo con una pila entre `ZONA` y `ZONA + MARGEN` que tenga que contar en `NO_CABE`.

**B-2. Dos ramas de `suelo()` sin test que las vigile.**
- El «no se sabe» (`pila.rs:114-116`): el test comprueba `cabe(…, usize::MAX)` (`:169`), pero no que `suelo()` dé ese valor. Cambiarlo por 1 no haría caer nada, y haría borrar sin saber si cabe.
- La suma de la guarda (`:142`): `el_final_es_el_de_este_hilo` admite `sobra <= 64 KiB` (`:207`), así que quitarla también pasa.
- **Mitigación:** separar la conversión de `None` a `usize::MAX` en una función pura con su test, y comprobar la guarda con una `base` y una `guarda` dadas.

**B-3. `comprobar-pila-so.sh` no falla cerrado ante todo salto.** Está en la función `saltos` (`:64-78`).
- En armv7, la expresión de `:71` no reconoce `blx<cond>` ni `bx<cond> rX`, ni las escrituras en `pc` (`ldr pc`, `mov pc`, `add pc`). Se saltan con `next`, sin aviso.
- `:75` descarta los saltos dentro de la propia función. Una entrada con una rama que rodee `borrar_pila` daría la misma lista, «trabajo y borrar_pila», y pasaría.
- El código fuente de hoy no tiene esa rama (`pila.rs:54-58`): es un hueco de la puerta, no una fuga actual.
- **Mitigación:** contar como `*` toda instrucción que escriba `pc` y no sea un retorno, y rechazar los saltos condicionales internos en las entradas que borran.

**B-4. El mismo script no mira lo que hace `poner_a_cero`.**
- Solo comprueba quién la llama (`:124`). No comprueba que reserve `ZONA` ni que tenga las escrituras.
- Lo cubren en ejecución `nucleo/tests/pila.rs`, `pila-puente.sh` y `pila.sh`, pero en otros binarios. R71 quiere la prueba en la `.so` publicada.
- **Mitigación:** exigir en las tres ABI que su marco mida al menos `ZONA` y que haya un almacenamiento en bucle.

### Menor

- **m-1.** `nucleo/src/jni/pk.rs:5` dice «Cada una pasa por `super::entrada`», y tres pasan por `entrada_sin_borrar`. Hay que corregir el comentario.
- **m-2.** El informe del autor deja pendiente si `sesionBloquear` borra. El plan ya lo decide: «`sesionBloquear` nunca llama a `borrar_pila`» (`docs/superpowers/plans/2026-12-24-clavero-3.0-parte-3.md:288`). Basta con citarlo.

### Informativa

- En la app publicada nadie lee `NO_CABE` (`pila.rs:33`). Si la zona no cabe, no se borra y nadie se entera. Es lo previsto (R74, límite con nombre en `pila.rs:12-14`), y solo lo detecta el canario.

## Comprobado y correcto, por punto del encargo

1. **El `unsafe` de `pila.rs`.**
   - Las escrituras son de un marco propio ya reservado, con índice menor que `ZONA / 8` (`:92-100`): nunca van por debajo del puntero de pila.
   - Se comprueba antes y en otra función, así que la zona no se toca si no cabe (`:73-82`).
   - La resta es `checked_sub` y la guarda se cuenta siempre como dentro (`:86`, `:142`). Ese error va hacia no borrar, nunca hacia salirse.
   - Si los límites no se leen, no se borra y se cuenta.
   - La escritura es volátil y el compilador no la puede quitar.
   - El límite se guarda por hilo, y la base de la pila de un hilo no cambia mientras vive. Con el hilo soltando su TLS, se vuelve a mirar.
2. **`con_borrado` y `SinSecreto`.**
   - El borrado es lo último de la entrada. El error y el *panic* se atrapan dentro de `trabajo` (`nucleo/src/jni/mod.rs:69-114`).
   - Con una excepción de Java pendiente no hay llamadas JNI posteriores.
   - `cerrado` es un módulo privado de `pila.rs`: el *trait* no se puede implementar desde fuera. Los tipos son los seis de R71 (`:49`).
   - Los registros quedan fuera, como límite con nombre (R-13).
3. **Las entradas.**
   - Las 5 que no borran (`version`, `autoprueba`, `huella`, `firmaArchivoNueva`, `firmaArchivoNuevaVerificar`) solo tocan vectores públicos, claves públicas o firmas.
   - No he visto ninguna que borre corriendo en el hilo principal. Los usos que he leído van con `Dispatchers.Default`, `Dispatchers.IO` o `KdfLock`: por ejemplo `IdentityScreen.kt:187`, `PkActionsScreen.kt:437`, `:568`, `:751` y `:922`, y `SecurityToolsScreen.kt:305`, `:678` y `:712-716`. No he seguido todos los llamadores.
4. **Las pruebas.**
   - Los dos brazos usan la misma búsqueda, y las copias puestas adrede tienen que verse sin borrar.
   - Tras borrar se lee la pila entera y el marco de la prueba vale 0, así que no se excluye nada (`nucleo/tests/pila.rs:244` y `:265`).
   - El script sí da rojo con fusiones no previstas, entradas que faltan o sobran, llamadas de más, saltos por registro reconocidos y un `.text` distinto del que se le pasa. El control del canario está bien planteado (`:130-137`).
5. **La CI.** `pila-puente.sh` es puerta (`build-apk.yml:913`). Las `.so` con símbolos o con `canario` van a `target/simbolos` y a un temporal, separadas de lo publicado. Los marcadores del APK se miran en `:130`.
6. **`Limite` (`Nucleo.kt:209`).** Los números coinciden con los de `nucleo/src/boveda/limites.rs`: del 1 al 13, menos el 6. Otro número da `INTERNO`, y con otro código se devuelve el error tal cual. Todavía no tiene llamadores.
7. **El cambio `37b970e7`: no afloja la prueba.** No pude ejecutar `git show`, así que comparé `NoMemoryTest.kt` en los dos árboles. Solo trata un `perVault` vacío como ausente (`:94`), y `:108` prueba que cualquier otro ajuste sigue contando.

## Hipótesis que hay que ejecutar

| Qué | Orden | Qué espero |
|---|---|---|
| Profundidad y copias en ART (Android 13 y 16), con y sin CheckJNI | `bash scripts/emulador/pila.sh Clavero-canario.apk` tras `canario.sh` | Ninguna entrada que borra pasa de 70 997 bytes; copias 4 sin borrar y 0 tras borrar; «No cabe: 0» |
| Coste del borrado en arm64 | el trabajo `medidas-arm64` (`build-apk.yml:1148`) | 20 µs o menos; no he comprobado que `medidas` lo mida |
| Mutante de B-1, `MARGEN = 0` | `cargo test --locked --lib pila` y `NucleoFuenteTest` | Siguen en verde, lo que confirma el hueco |
| M-1 | `cmp` de los `.text` del APK y de `jniLibs` | Iguales en las tres ABI |
| `comprobar-blake3.sh target` (`build-apk.yml:962`), que ahora también recorre `target/simbolos` y `target/pila-puente` | el trabajo `nucleo` | Verde |

**Vectores teóricos:**
- **TLS en Android.** Si ese objetivo no usa TLS nativo, el primer uso de `SUELO` en cada hilo reserva unos bytes y, sin memoria, cierra el proceso. Lo leí en la biblioteca estándar de un *nightly*, no en la estable del proyecto. `manejador.rs` y `jni` ya usan TLS, así que la exposición no es de una clase nueva.
- **Variante `pruebaAbort`, no publicada.** `PuenteSolo` podría borrar en el hilo principal de su proceso. No lo he comprobado.

## Opinión para el director

- **`sesionBloquear` no debe borrar su pila.**
  - He leído `bloquear` entero (`nucleo/src/boveda/sesion.rs:1219-1244`). Toma el turno moviendo un `Vec`, es decir, un puntero y no la clave. La borra en el sitio con `borrar_clave` y devuelve el turno. No deriva, no descifra y no copia la clave a la pila.
  - Borrar 104 KiB ahí solo añadiría trabajo al hilo principal.
  - En la segunda mitad hay que sumarla, con su motivo, a `entradas_que_no_borran`, a `medidas_que_no_borran` y a los tests que fijan las cinco.
- **`ZONA` de 104 KiB vale para unir.**
  - Los 261 bytes son el margen sobre la regla del 1,5. Sobre lo más hondo medido por el autor (70 736) sobran unos 35 760 bytes.
  - El riesgo es un rojo en la CI, no una fuga.
  - Si ART pasa del tope, 108 KiB con la cifra en el *commit* (R74). Hay que volver a medir con las entradas de la sesión.

## Revisión experto-seguridad-cripto

No cambian formatos, nonces ni primitivas. El borrado cubre los marcos del trabajo, también con error. Siguen fuera los registros, los marcos de quien llama y las pilas de otros hilos, todos con nombre en `pila.rs:12-14`. Lo que falta es atar la evidencia al binario publicado (M-1, B-3, B-4).

## Revisión Doctor Rust PhD

El `unsafe` es correcto según lo leído, y sus comentarios `SAFETY` dicen lo que hace falta. `extern "C"` en `trabajo` impide que salga un *panic*. `inline(never)` es solo una petición al compilador y el script la comprueba. Faltan los tests de B-1 y B-2.

## Revisión Ingeniero Móvil Senior

No he visto ningún borrado en el hilo principal, con el límite dicho en el punto 3. Falta la prueba en ART con las pilas reales de sus hilos.

## Cierre

- **Archivos revisados:** el diff entero, más el código que toca y los llamadores citados.
- **Cambios:** ninguno.
- **Pruebas ejecutadas:** ninguna.
- **Riesgos:** que la `.so` publicada se separe de la examinada (M-1), y las medidas en ART, que no he visto.
- **Decisiones pendientes:** solo confirmar la `ZONA` cuando haya medidas de ART. Lo de `sesionBloquear` ya está en el plan.
- **Para unir:** M-1, B-1 a B-4, m-1 y m-2. Los bajos y los menores también, porque la regla del proyecto es no aplazar detalles.
- **Textos para el Abogado Digital:** ninguno.

---

## Segunda vuelta: los arreglos

**Veredicto: se une con arreglos.** M-1, B-1, B-3, B-4, m-1 y m-2 están resueltos. De B-2 queda media: la parte de la guarda. No hay nada crítico, alto ni medio. Quedan 2 bajos y 3 menores, y ninguno es una fuga ni un `unsafe` mal hecho.

Solo he leído el diff y el código; no he ejecutado nada. Los rojos que cita el autor no los he reproducido. Las rutas relativas parten de `/home/user/clavero-parte-3/`.

## Lo que queda

### Baja

**S-1. El test de la guarda puede no vigilar nada en la CI** (`nucleo/src/pila.rs:200-218`; el código vigilado está en `:148`).
- **Comprobado:** el test exige `sobra` entre 4096 y 64 KiB. Eso solo caza la suma que falta si la región de `/proc/self/maps` empieza por encima de la guarda, como dice el comentario de `:200`. El contenedor tiene la glibc 2.39. La CI usa Ubuntu 26.04 (`build-apk.yml:752`), con la 2.43 según R77 (`director-parte-3-r77.md:11`).
- **Hipótesis, de memoria:** desde la 2.42, glibc pone la guarda con `madvise(MADV_GUARD_INSTALL)` si el núcleo es 6.13 o posterior, y esa guarda no parte la región. Dos consecuencias:
  - Con la suma, `sobra` daría 8192; sin ella, 4096. Las dos pasan: el mutante sobreviviría en la CI.
  - Las pilas de dos hilos vecinos podrían salir como una sola región. Entonces `sobra` pasaría de 64 KiB y el test fallaría a ratos sin motivo.
- **Cómo verlo:** ejecutar el binario de `cargo test --lib`, con y sin la suma, con la glibc 2.43 que dejó R77 en `/tmp/claude-0/s/660241588741/scratchpad/director-r77/deb/g243/usr/lib/x86_64-linux-gnu/` (el núcleo de este contenedor es 6.18). Filtro: `el_final_es_el_de_este_hilo`, y otra vez con todos los tests a la vez. Si acierto, el mutante pasa.
- **Arreglo mínimo:** sacar la suma a una función pura, como `o_nada`, y probarla con una `base` y una `guarda` dadas. Así no depende de la glibc. El test del mapa queda para «es la pila de este hilo», con un margen que aguante los dos casos.

**S-2. El límite de 20 µs en arm64 no tiene quien lo exija** (`nucleo/benches/medidas.rs:719-747`, `build-apk.yml:1185-1186`).
- **«Leerlo en cada CI» no es posible:** `medidas-arm64` solo corre a mano y fuera de `main`.
- El paso 3 del plan pide la medida (`…-parte-3.md:1340`), pero la tabla de rendimiento de la puerta 1 no la nombra (`:1704-1719`).
- **No pediría una puerta automática:** es un servidor compartido, el ruido daría rojos falsos y no es un móvil.
- **Basta con esto:**
  - una fila en esa tabla: «`borrar_pila`, por llamada, en `medidas-arm64`: 20 µs, puerta 1»;
  - la cifra, con su *commit*, en `medidas-parte-3-pila.md`;
  - repetirla si cambian `ZONA` o `poner_a_cero`, y siempre tras la segunda mitad.
- No impide unir esta mitad, pero el paso 3 no se marca hecho sin la cifra.
- R69 y el plan hablan del coste «por llamada». Entiendo que el límite es el de «las demás» y que «la primera de un hilo» se apunta. Si esa pasa de 20 µs, se le dice al director.

### Menor

**S-3. `d4d4` se salta en cualquier sitio** (`scripts/nucleo/pila-saltos.sh:18`). Es el relleno del enlazador, pero también es una instrucción Thumb válida: `bmi` a 84 bytes más atrás. Dentro de una entrada no se vería. Que el compilador la ponga ahí es casi imposible. Arreglo: saltarla solo después de un retorno o de otro relleno.

**S-4. El marco se suma por epílogo y la zona roja se cuenta siempre** (`pila-saltos.sh:60-64`).
- Una función con media zona y dos salidas sumaría la zona entera y pasaría. Hoy hay una sola salida. Arreglo: exigir un único retorno en `poner_a_cero`.
- Los 128 bytes se suman en cuanto aparece `%rsp`, se usen o no. Con eso, en x86_64 pasaría un marco 128 bytes corto que no usara la zona roja. Arreglo: contarlos solo si hay una escritura con desplazamiento negativo desde `%rsp`.

**S-5. El examen no comprueba hasta dónde llega el bucle** (`pila-saltos.sh:65-69`). Uno que escribiera media zona con el marco entero pasaría aquí. Lo caza `nucleo/tests/pila.rs`, que exige la zona a cero. Basta con decirlo en el comentario de `:50-51`.

## Por punto del encargo

**1. M-1: resuelto.**
- **Se suma lo que va en el APK.** La `.so` se extrae de `app-release-unsigned.apk` (`build-apk.yml:123-124`) y se suma de ahí (`:144`). Ningún paso posterior reconstruye ese APK antes de copiarlo y sumarlo entero (`:160-163`), y `firma` comprueba esa suma (`:432-433`).
- **El otro lado es lo examinado.** `nucleo` suma el mismo `$RUNNER_TEMP/jniLibs` que acaba de pasar el examen.
- **Falla cerrado.** Sin NDK, sin `llvm-objcopy`, sin una `.so` o con un `.text` vacío, `suma-text.sh` acaba con error y el paso cae. Una suma vacía o a medias no pasa la expresión de `:1106`, aunque las dos sean iguales.
- **`firma` no corre sin él.** Está en su `needs` (`:395`) y su `if` no lleva `always()`: si `misma-so` falla o se salta, `firma` se salta. El test fija la cabecera, los pasos y el `needs`, y prueba un `if: always()`.
- **Límite correcto:** compara el código, no las demás secciones. Es lo que pide R71.

**2. B-3: resuelto, con S-3.**
- Ya se ven los saltos internos, los condicionales, los bloques `it`, los saltos por registro o tabla y las escrituras en `pc` que no son un retorno.
- **Siguen sin verse**, además de `d4d4`: `ret xN` con otro registro en arm64, `push` seguido de `ret` en x86_64 y un retorno sin condición entre las dos llamadas. Ninguno puede esconder una entrada que no borra en código normal: sin condición antes, lo que sigue sería código muerto y el compilador lo quitaría, y entonces falta `borrar_pila` y da rojo.
- **Rojos legítimos posibles en la segunda mitad, todos hacia el lado seguro:**
  - dos entradas nuevas que LLVM funda: hay que añadirlas a `fundidas`, que solo admite parejas; tres iguales piden cambiarlo;
  - dos `trabajo` fundidos: la entrada llamaría al de la otra, y el patrón de `:45` lo rechaza;
  - una entrada con tantos argumentos que el compilador llame a `memcpy` para reunirlos. Lo veo poco probable: `textoCifrar`, con 11, ya pasa, y ninguna de la sesión en el plan llega a tantos.
- Si sale uno, se mira y se añade por su nombre; no se afloja el patrón.

**3. B-4: resuelto, con S-4 y S-5. Contar la zona roja es correcto.**
- `poner_a_cero` no llama a nadie, así que la ABI de x86_64 le da los 128 bytes bajo el puntero de pila.
- **Con una señal a mitad del borrado:** el núcleo deja esos 128 bytes y pone su marco debajo, así que no pisa la zona. Lo que guarde de los registros queda por debajo, que es el límite ya escrito en `pila.rs:12`.
- No hay riesgo de salirse: `cabe` exige 64 KiB más que la zona.
- El comentario de `pila.rs:90-91` dice lo justo. Las cuentas cuadran: 106 368 + 128 = 106 496 = 104 KiB.

**4. Los tests, uno a uno.**

| Arreglo | ¿Cae por lo que dice? |
|---|---|
| B-1 (`pila.rs:195`) | Sí. Con `MARGEN = 0` cabe y la cuenta no sube. La pila de 1 MiB del paso anterior no se reutiliza, porque glibc descarta las que pasan de 4 veces lo pedido (también de memoria). Solo caza márgenes por debajo de unos 48 KiB; es suficiente |
| B-2, «no se sabe» (`:124`) | Sí |
| B-2, la guarda (`:218`) | Con la glibc 2.39, sí. En la CI, ver S-1 |
| B-3 y B-4 (`WorkflowHardeningTest`) | Sí, con funciones inventadas que imitan a `llvm-objdump`. La `.so` de verdad la mira el script |
| m-1 | Comentario corregido (`nucleo/src/jni/pk.rs:5`) |
| m-2 | Recogido en el informe, citando el plan `:288` |

**5. El coste en arm64:** ver S-2. Leerlo a mano basta si queda como condición escrita de la puerta 1.

## Por especialista

**Revisión experto-seguridad-cripto.** La evidencia ya está atada al binario publicado, que era lo importante. No cambian formatos ni primitivas.

**Revisión Doctor Rust PhD.** No hay `unsafe` nuevo. `suelo()` hace lo mismo que antes: si no se sabe, no se guarda nada y no se borra. Falta hacer pura la suma de la guarda (S-1).

**Revisión Ingeniero Móvil Senior.** Nada cambia en el hilo principal. Android no usa glibc, así que S-1 afecta al test y no al móvil. Siguen pendientes las medidas en ART de la primera vuelta (`pila.sh`, en Android 13 y 16).

## Cierre

- **Archivos revisados:** el diff entero, `pila.rs`, `pila-saltos.sh`, `medidas.rs`, el flujo de la CI y las tablas del plan.
- **Cambios y pruebas ejecutadas:** ninguno.
- **Para unir:** S-1, S-3, S-4 y S-5, y la fila de la puerta 1 de S-2. Son arreglos pequeños; basta con revisar su diff.
- **Riesgo:** que el test de S-1 falle a ratos en la CI.
- **Decisión pendiente:** que el director confirme que los 20 µs son por llamada y no de la primera de cada hilo.
- **Textos para el Abogado Digital:** ninguno. Lo nuevo del README y de `docs/PUBLICAR.md` es técnico.

---

## Tercera vuelta: el cierre

**Veredicto: se une.** S-1 a S-5 están resueltos y no queda ningún hallazgo abierto. Solo he leído el diff y el código; no he ejecutado nada. Falta ver en verde en la CI `comprobar-pila-so.sh` sobre las `.so` de verdad y los tests con la glibc 2.43. Las rutas parten de `/home/user/clavero-parte-3/`.

**1. S-1, bien.**
- **La función pura caza la suma que falta con cualquier glibc.** `sin_la_guarda` (`nucleo/src/pila.rs:131`) se prueba con números fijos (`:183-184`): si no suma, cae.
- **Si alguien deja de llamarla** en `mirar_suelo` (`:154`), queda sin uso fuera de los tests, y `clippy` con `-D warnings` debería rechazarlo. Solo se escaparía que se la llame con un 0 puesto a mano. No pido nada por eso.
- **El test del mapa ya no depende de la glibc** (`:225-226`). Pasa con la guarda dentro o fuera de la región, con la pila de al lado unida y con una pila reutilizada más grande. No veo por dónde fallaría a ratos.
- **Tampoco ha quedado vacío.** Cae si el final queda por debajo de la región, por encima del marco o a menos de 512 KiB de él, y si no se guarda en el hilo.

**2. S-3, no abre ningún hueco** (`scripts/nucleo/pila-saltos.sh:19` y `:37`).
- Tras un `b.w` sin condición no se sigue. A un `d4d4` de detrás solo se llegaría con otro salto de la misma función, y ese salto ya se apunta (`dentro`, `?` o `*`) y da rojo.
- El propio `b.w` también se apunta. Las llamadas (`bl`, `blx`) y los saltos con condición no activan el permiso, y cualquier otra instrucción lo quita.
- Si el relleno va detrás de datos y no de un salto, se lee como `bmi`: puede dar un rojo de más, nunca un verde de más.
- El test mete un `d4d4` en cada posición intermedia de una entrada y exige el rojo en todas.

**3. S-4, bien.**
- **Un solo retorno** (`:70` y `:79`): cuenta `ret`, `bx lr`, `pop` y `ldm` con `pc`, y las escrituras en `pc`, también con condición. Dos mitades ya no suman una zona, y sin ningún retorno también da rojo.
- **La zona roja** (`:69`) solo cuenta si hay una escritura con desplazamiento negativo desde `%rsp`; una lectura no vale. El test prueba que el marco 128 bytes corto sin esa escritura no pasa.

**S-2 y S-5, bien.** La fila de 20 µs por llamada está en la tabla de la puerta 1 del plan, y el comentario de `pila-saltos.sh:55-56` dice lo que el examen no mira. La cifra de arm64 sigue en «pendiente» en `medidas-parte-3-pila.md`: no impide unir, pero hace falta para la puerta 1.

**Revisión experto-seguridad-cripto:** el examen solo se ha vuelto más estricto; no cambian formatos ni primitivas.
**Revisión Doctor Rust PhD:** no hay `unsafe` nuevo, y `mirar_suelo` hace lo mismo que antes.
**Revisión Ingeniero Móvil Senior:** nada cambia en la app. Siguen pendientes las medidas en ART con `pila.sh`, en Android 13 y 16.

**Cambios y pruebas por mi parte:** ninguno. **Decisiones pendientes:** ninguna. **Textos para el Abogado Digital:** ninguno.
