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
