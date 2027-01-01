# Ruling R92

**La entrada temporal y los nombres `.tmp` (1-1-2027)**

## Veredicto: APROBADO CON CAMBIOS

- La 3.11 bis se cierra.
- Antes de la 3.12 entra una tarea corta, la 3.11 ter, con dos arreglos pequeños. La 3.12 espera a que se una, no a la cifra de arm64.
- No hay nada para el dueño, ni hace falta el revisor adversarial ahora.

Solo he leído; no he ejecutado nada. Rutas desde `/home/user/Seguridad/`.

## Dos correcciones al encargo

1. **La medida no lee el JSON.** `nucleo/benches/medidas.rs:604` lo lee y el reloj arranca en la `:605`. El 1,30 es comparar, soltar lo recibido, ajustar y sellar. El barrido de `cadena()` no lo movería, y la cifra de verdad es más alta.
2. **El remedio ya estaba decidido** (R86, punto 5; plan, línea 1685): si la comparación se nota, un solo `black_box` al final de `Texto::igual`. Hoy hay uno por unidad (`nucleo/src/boveda/texto.rs:59`), unos 25 millones por guardado.

## Decisiones

**R92-1. La referencia es la justa: «guardar una» de la 2.1.2.**
- Es la misma acción de la persona, con el bloqueo en el mismo punto. Allí el tramo incluye el cambio, escribir el JSON y sellar (`oraculo/vault/VaultStore.kt:930-941`).
- Lo que falla es nuestro lado, que no cuenta la lectura. Se añade.
- También cuenta de más: suelta la sesión entera, y la clave cae la primera (`sesion.rs:47`, `:824`). Se deja así, porque va en contra nuestra.

**R92-2. Se hace ya lo de R86:** un solo `black_box`, sobre el acumulado y no sobre el `== 0`. Se sigue recorriendo todo el texto.

**R92-3. No se hace nada más por esta entrada.**
- **Barrido de `cadena()`:** no. Toca el lector de datos hostiles por un código que se va, e importar y abrir ya cumplen.
- **Leer y comparar antes de tener la clave en uso:** no sirve. La clave es de la sesión y, con un guardado en curso, vive hasta entregar los bytes (`sesion.rs:1226-1236`, `:1103-1116`).
- **Más marcas:** tampoco. Un guardado en curso tiene que acabar (R55; `sesion.rs:134-136`); cortarlo perdería el cambio.

**R92-4. Para esta entrada, el 1,25 pasa a ser un límite con nombre, L-3.11b.**
- Cambia la medida de R55 y el «no se relaja» de R90-7, solo para `reemplazarDatosTemporal`. Guardar por `sesionCambiar`, otra maestra, crear e importar una copia siguen en 1,25.
- **Por qué:** con dos modelos a la vez, la bóveda se escribe y se lee dos veces. Ya lo decía A2-22 de la revisión adversarial.
- **Por qué no es del dueño:** nada se publica hasta la 3.0 entera (plan general, línea 10), y la entrada se borra en la parte 5. Si algo fuera a publicarse con ella, sí lo sería.
- **Alarma:** si con la lectura pasa de 1,75, vuelve al director. Con las cifras de x86_64 estimo entre 1,3 y 1,7.

**R92-5. En la puerta 1 se mide con el puente de verdad** (cierra B4): `bloqueo` de `Medidas.kt`, también con el `VaultStore` nuevo.

**R92-6. Duda 2: ni solo un límite, ni recordar ids. Se usa la copia recién escrita como prueba de los nombres.**
- **El hueco es mayor de lo que dice el encargo.** Importar olvida todas las listas (`settings/Settings.kt:358-363`). Con un proveedor así, caen como temporales todas las copias de la bóveda anterior. También las de otra bóveda con más de 24 horas, aunque la carpeta se comparta (`vault/AutoBackup.kt:1427`).
- **Recordar ids no basta:** se pierden al cerrar la app, y las de más de 24 horas casi nunca son de este proceso.
- **Regla:** si la lista enseña la copia nueva, por su id, con un nombre que acaba en `.tmp`, los nombres de esa lista no valen y no se borra ningún temporal. No guarda nada nuevo.
- **Con A6:** la petición sigue pendiente, porque uno de esos archivos puede ser una copia entera con la maestra de antes.

## Textos para el plan

Se pegan en este orden, de abajo arriba.

**P-1.** `docs/superpowers/plans/2026-12-08-clavero-3.0.md`, tras la línea 542:

> - [ ] **`reemplazarDatosTemporal` se borra** (R92, L-3.11b): del puente, de `Cambio` y del inventario. La parte no se cierra con ella.

Los demás van en `docs/superpowers/plans/2026-12-24-clavero-3.0-parte-3.md`.

**P-2. Sustituye a la línea 1688:**

> | De bloquear a la clave borrada y al fin de `soltar`, 24 MiB: al guardar, al cambiar la maestra, al crear y al importar (3.11 y 3.11 bis). Al abrir, se apunta | 1,25 | Puerta 1 |
> | Lo mismo con `reemplazarDatosTemporal`, sin leer el JSON y leyéndolo, frente a guardar una (R92, L-3.11b) | Se apunta. Si leyéndolo pasa de 1,75, al director | Desde la 3.11 ter hasta que se borre |

**P-3. Línea 1685.** Sustituye a «Se apunta. Si se nota, un solo `black_box` al final de `Texto::igual`»:

> Se apunta. El `black_box` único de `Texto::igual`, en la 3.11 ter (R92)

**P-4. Al final de la línea 1420:**

> `bloqueo` de `Medidas.kt`, también con el `VaultStore` nuevo y el mismo gancho, de `lock()` a `writeFile` (R92): otra maestra, crear e importar, 1,25; guardar una, que aquí va por la entrada temporal, se apunta (L-3.11b).

**P-5. Tras la línea 1352:**

> - **Límite L-3.11b (R92): el guardado temporal tarda más en borrar la clave.** Mientras un cambio vaya por `reemplazarDatosTemporal` (hasta la 3.17, la 3.19 o la 3.20, y al importar de otra app hasta la parte 5), guardar escribe y vuelve a leer la bóveda entera. Si se bloquea a mitad, la clave vive ese rato de más, que crece con el tamaño de la bóveda. Sin un guardado en curso, cae en el acto. Ninguna versión publicada lo lleva.

**P-6. Tras la línea 1263:**

> **Cerrada (R92):** en arm64, importar da 1,03 y 0,96. Lo de `reemplazarDatosTemporal` pasa a la 3.11 ter. El barrido de `cadena()` no se hace.
>
> ### Tarea 3.11 ter: la comparación de textos y los nombres `.tmp` (R92)
>
> **Cuándo:** antes de la 3.12. **Archivos:** `boveda/texto.rs`, `nucleo/benches/medidas.rs`; `AutoBackup.kt`, `AutoBackupTest.kt`.
>
> - [ ] **Primer *commit*.** `Texto::igual`: los largos y después `black_box(self.unidades().zip(otro.unidades()).fold(0, |a, (x, y)| a | (x ^ y))) == 0`.
>   - Test `iguales_en_cada_sitio`: largos de 0 a 70, con un solo bit distinto en cada posición, y dos diferencias iguales. Visto en rojo con `^` en lugar de `|` y saltando la última unidad.
>   - `medidas.rs`: «reemplazar los datos» da dos cifras, como hasta ahora y con `leer_datos` dentro del reloj. El comentario dice qué cuenta cada una.
>   - Se mide en x86_64, antes y después, con la máquina tranquila y los intrínsecos encendidos; en arm64, en la CI siguiente.
> - [ ] **Segundo *commit*.** La regla de los nombres de la 3.3 bis (R92), con sus dos tests.
>
> **Revisión:** `security-ffi-reviewer`, sobre los dos diffs. **Commits:** «3.0, parte 3: comparar textos, más deprisa» y «3.0, parte 3: un nombre viejo no borra una copia entera».

**P-7. Línea 1242.** Sustituye a «Al importar se cumple en la 3.11 bis (R90).»:

> Al importar se cumple en la 3.11 bis (R90). Con `reemplazarDatosTemporal` se apunta: L-3.11b (R92).

**P-8. Sustituye a la línea 942:**

>   - **Nombre viejo:** el proveedor conserva el id y sigue enseñando `.tmp` en todas; no se borra ninguna como temporal, apuntada o no (R92).

**P-9. Tras la línea 845:**

> - **L-3.3b-5, nombres viejos a medias (R92).** Si la carpeta enseña bien la copia nueva y a la vez da a otra, entera y sin apuntar, su nombre `.tmp` de antes, esa puede borrarse como temporal: con más de 24 horas, siempre; con menos, solo si ninguna otra bóveda usa la carpeta. Y si siempre enseña la nueva con `.tmp`, no se limpian restos y, si hay alguno sin apuntar, A6 no termina y se avisa.

**P-10. Tras la línea 831:**

>   - `siLaNuevaSaleConNombreTemporalNoSeBorraNingunTemporal` (R92): ids que no cambian y todos los nombres con `.tmp`. Dos casos: tras importar, sin otra bóveda en la carpeta, y con copias de otra bóveda de hace más de 24 horas. Sin A6, ningún borrado pedido y ningún aviso. Con A6, solo sus destinos, y la petición sigue pendiente.
>   - `cuandoLosNombresVuelvenSeLimpianLosRestos` (R92): en la copia siguiente, con los nombres bien, un temporal de verdad se borra y A6 termina.

**P-11. Tras la línea 817:**

> - **Si la lista enseña la copia nueva con un nombre que acaba en `.tmp`, sus nombres no valen (R92).** Se mira por el id del testigo, en la misma lista. No se borra ningún temporal, y los que hoy se borrarían cuentan como recientes: sin A6 no se dice nada; con A6, sigue pendiente con el texto de hoy. Lo apuntado se borra por su id, como siempre.

**P-12. Línea 496.** Sustituye a `3.11 bis ─────┴→ 3.12`:

> `3.11 bis, ter ┴→ 3.12`

## Condiciones

| Quién | Qué | Cuándo |
|---|---|---|
| Un `implementer` nuevo | La 3.11 ter: dos *commits*, cada test visto antes en rojo | Ya |
| `security-ffi-reviewer` | Los dos diffs. Mira que el `black_box` va sobre el acumulado, y que `temps` usa la misma lista para el testigo y los nombres | Antes de unir |
| La sesión | La lista de `nucleo-rust.md`, `:app:testDebugUnitTest :app:lintDebug` y `jvm-check`, con 0 fallos. La medida en x86_64. Los textos P-1 a P-12 | Antes de unir |
| La sesión | `medidas-arm64` en la CI siguiente, con las dos cifras en el registro | Antes de la puerta 1; no frena la 3.12 |
| Abogado Digital | L-3.3b-5, y `AUTO_BACKUP_TEMP_LEFT`, que dice «a medio escribir» de un archivo que puede estar entero | Revisión final |

**Qué cambiaría la decisión:**
- Con la lectura, más de 1,75 en cualquiera de las dos máquinas: vuelve al director con el desglose.
- Sin la lectura y por encima de 1,25 tras el arreglo: se apunta y no se toca nada más.
- Un test existente de `AutoBackupTest` que cambie de valor esperado: vuelve al director.

## Lo que no he podido comprobar

- **Cuánto gana el `black_box` único.** En arm64 hay que bajar 13 y 17 ms para quedar en 1,25, y la diferencia con guardar una es de unos 54 y 65. En x86_64 esa diferencia es de 65 a 105 ms, y soltar 24 MiB explica solo unos 14 y 36. Por eso creo que manda la comparación, pero no hay desglose medido.
- **Cuánto tarda la lectura sola.** Su techo es lo que tarda abrir con la huella en x86_64: unos 170 y 208 ms.
- **La operación entera,** con el JSON de Kotlin y el puente: no existe hasta la 3.13.
- **Si hay un proveedor real que enseñe `.tmp` tras renombrar.** No conozco ninguno.

**Revisión experto-seguridad-cripto:** no cambian primitivas, claves ni formatos. Los dos textos que se comparan son de la bóveda abierta (R86). La clave de más vive solo con un guardado en curso y en código que no se publica.
**Revisión Ingeniero Móvil Senior:** la regla de los nombres no añade estado, ajustes ni llamadas a la carpeta.
**Revisión Doctor Rust PhD:** con `black_box` sobre el acumulado hay que calcularlo entero, y el bucle se puede vectorizar. No es una garantía del lenguaje, y el comentario de R86 ya no la promete.

## Para `progress.md`

> - **Ruling R92 (1-1-2027):** la 3.11 bis se cierra. El 1,30 de `reemplazarDatosTemporal` en arm64 no incluía leer el JSON (`medidas.rs:604`), así que el barrido de `cadena()` no lo arreglaba, y no se hace. La referencia, guardar una en la 2.1.2, es la justa. Se aplica lo que ya decía R86, un solo `black_box` en `Texto::igual`, y se mide también con la lectura. Cambia R55 y R90-7 solo para esa entrada: el 1,25 pasa a ser el límite con nombre L-3.11b, con alarma en 1,75, hasta que se borre en la parte 5; ninguna versión publicada la lleva. Lo demás sigue en 1,25, y en la puerta 1 se mide con el `VaultStore` nuevo y el puente (B4). De la 3.3 bis: si la carpeta enseña la copia recién escrita con `.tmp`, no se borra ningún temporal y A6 sigue pendiente; recordar ids en memoria no bastaba, porque importar olvida todas las listas. Límite nuevo, L-3.3b-5. Las dos cosas, en la tarea 3.11 ter, antes de la 3.12. Entero: `director-r92-temporal.md`.

---

#

## Adenda a R92

**La petición de A6 que no terminaba (T-1, 1-1-2027)**

**Veredicto: hay que evitarlo, con código mínimo.** No basta con decirlo en L-3.3b-5. El efecto lo introdujo mi regla de R92: para no borrar copias enteras, acababa echando otras. Solo he leído; no he ejecutado nada. El código está en `/home/user/clavero-parte-3/app/src/main/java/app/seguridad/vault/AutoBackup.kt`.

### Decisión

**R92-7. Con nombres que no valen, A6 termina y dice qué copias quedan.** Cambia la parte de A6 de R92-6 («la petición sigue pendiente»).
- **Regla:** si la lista de antes o la de después enseña la copia nueva con `.tmp`, los `.tmp` sin apuntar no frenan A6. Cuentan como copias sin apuntar, mirando su nombre sin `.tmp`. Siguen sin borrarse.
- **Por qué:** es lo que ya pasa con esos mismos archivos si la carpeta enseña bien sus nombres: se cuentan, no se borran y A6 termina (`:1463-1468`). El texto que sale ya existe (`autoBackupUnlistedText`): no se han borrado, puede que se abran con una contraseña anterior, y se borran a mano.
- **Lo que no cambia:** un destino apuntado que sigue en la carpeta deja A6 pendiente, como hoy.
- **Un resto de verdad** lo borra la rotación normal, sin A6, en la siguiente copia que vea bien los nombres.
- **Proveedor normal:** la condición es falsa y todo queda igual.

**Lo que descarto:**
- **No copiar si no hay cambios.** Con un proveedor normal, un fallo pasajero de A6 tardaría más en reintentarse, y las copias con la maestra de antes durarían más.
- **No rotar.** La carpeta crecería con una copia en cada apertura.

**R92-8. Hay otro caso con el mismo efecto, y es de antes.** Si la carpeta no deja borrar nunca uno de los destinos, A6 también queda pendiente y cada apertura copia y rota. La 2.1.2 hace lo mismo (`oraculo/vault/AutoBackup.kt:570-583`, `:1247`, `:1303`). Se le pone nombre, L-3.3b-6, y no se toca.

**T-2 se queda como está.** Exigir el nombre definitivo exacto dejaría sin limpiar restos a cualquier proveedor que retoque los nombres.

### Cómo afecta a la revisión

- **B-1:** el tercer caso se añade, pero con A6 terminada.
- **B-2:** queda resuelto al mirar las dos listas.
- **B-3:** los comentarios de `:188-191` y `:1406-1408` vuelven a ser ciertos. Se corrigen los de `:109`, `:361-363`, `:1389-1390` y `:1419-1420`.

### Textos para el plan

`/home/user/Seguridad/docs/superpowers/plans/2026-12-24-clavero-3.0-parte-3.md`, de abajo arriba.

**A-1. Línea 849.** Sustituye a «Y si siempre enseña la nueva con `.tmp`, no se limpian restos y, si hay alguno sin apuntar, A6 no termina y se avisa.»:

> Y si siempre enseña la nueva con `.tmp`, no se limpian restos: A6 termina y dice cuántas copias quedan sin apuntar, para borrarlas a mano.

Y detrás, una línea nueva:

> - **L-3.3b-6, un destino que nunca se deja borrar (R92).** A6 sigue pendiente, y cada vez que se abre la app o la bóveda se hace otra copia aunque no haya cambios. Como la rotación sigue, las hechas después de cambiar la maestra acaban siendo todas del mismo estado. Ya era así en la 2.1.2. Se avisa, y se arregla borrando ese archivo a mano.

**A-2. Sustituye a las líneas 833 y 834:**

>   - `siLaNuevaSaleConNombreTemporalNoSeBorraNingunTemporal` (R92): ids que no cambian y todos los nombres con `.tmp`. Tres casos: tras importar, sin otra bóveda en la carpeta; tras importar, con la carpeta compartida; y con copias de otra bóveda de hace más de 24 horas. Sin A6, ningún borrado pedido y ningún aviso. Con A6, solo se borran sus destinos, termina, y `unlistedLeft` es el número de las ajenas.
>   - `conNombresViejosA6NoRepiteCopias` (R92): con «Conservar las 5», A6 y seis desbloqueos sin cambios: después de la copia de A6 no se escribe ninguna más, y siguen los mismos archivos.
>   - `unDestinoSinBorrarDejaA6PendienteAunqueLosNombresNoValgan` (R92).
>   - `cuandoLosNombresVuelvenSeLimpianLosRestos` (R92): con los nombres viejos solo en la primera lista, y solo en la segunda, A6 termina y cuenta el resto. En la copia siguiente, con los nombres bien, el resto se borra.

**A-3. Sustituye a la línea 818:**

> - **Si la lista enseña la copia nueva con un nombre que acaba en `.tmp`, sus nombres no valen (R92).** Se mira por el id del testigo. Con una lista así no se borra ningún temporal. Con A6, si pasa en la de antes o en la de después, los temporales sin apuntar no la frenan: se cuentan como copias sin apuntar, mirando su nombre sin `.tmp`, y salen en el texto de siempre. Un destino que sigue ahí la deja pendiente, como hoy. Lo apuntado se borra por su id.

### Condiciones

| Quién | Qué | Cuándo |
|---|---|---|
| El mismo `implementer` de la 3.11 ter | R92-7 y los arreglos de la revisión, solo en `rotate`. Visto en rojo cada test nuevo o cambiado, también mirando solo una de las dos listas | Antes de unir |
| El mismo revisor | Ese diff. Que `done` siga pidiendo `targetsLeft` vacío, y que sin nombres viejos el resultado sea el de hoy | Antes de unir |
| Abogado Digital | `autoBackupUnlistedText`, que ahora cuenta también archivos que la carpeta enseña con `.tmp`. Ya no hace falta mirar `AUTO_BACKUP_TEMP_LEFT` por R92 | Revisión final |

Solo cambian de valor esperado los dos tests de R92. Si cambia otro, vuelve al director.

### Lo que no he podido comprobar

- Que exista un proveedor así: sigo sin conocer ninguno.
- El efecto de L-3.3b-6 en la 2.1.2: leído en el oráculo, no ejecutado.

### Para `progress.md`

> - **Adenda a R92 (1-1-2027):** por T-1 de la revisión de la 3.11 ter cambia R92-6. Con nombres que no valen, A6 ya no se queda pendiente: termina, no borra ningún temporal y los cuenta como copias sin apuntar, con el texto de siempre. Dejarla pendiente hacía una copia en cada apertura y la rotación echaba las antiguas. Se miran las dos listas, la de antes y la de después, y eso resuelve B-2. Un destino que sigue en la carpeta la deja pendiente, como hoy. Límite nuevo, L-3.3b-6, para el destino que nunca se deja borrar, que ya era así en la 2.1.2. T-2 se queda como está.
