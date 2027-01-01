## Revisión de la 3.11 bis

**Veredicto: se une con arreglos.** El lector nuevo es correcto y no pide ningún cambio de lógica. No he encontrado ningún defecto de seguridad, de memoria ni de compatibilidad. El arreglo que importa es de la medida: la tabla con la que se da por cumplido el 1,25 se tomó con la JVM en una configuración que puede favorecer a la 3.0. Lo demás son menores.

Solo he leído; no he ejecutado nada. Las cifras y los «verdes» son del autor.

Rutas relativas a `/home/user/clavero-parte-3/`, commit `f1f67012`.

### Las cinco condiciones

| # | Resultado | Evidencia |
|---|---|---|
| 1. Mismo resultado | Cumple | Ver abajo |
| 2. Sin `unsafe`, crates ni instrucciones de un procesador | Cumple | `nucleo/src/formato/base64.rs:25-33`, `:137-166`. Usa `as_chunks`, que ya usaba `escribir_con_relleno` (`:76`) |
| 3. `Zeroizing` y nada secreto por la tabla | Cumple | `nucleo/src/boveda/json_leer.rs:163-176` |
| 4. Los tests prueban lo que dicen | Cumple, con dos matices (B1 y B2) | `base64.rs:371-463`, `JsonBovedaDiferencialTest.kt:365-386`, `objetivos.rs:762-783` |
| 5. La medida compara lo mismo | Mismos datos y mismo tramo, sí. «Sin algo que favorezca a la 3.0», **no demostrado** (M1) | `Medidas.kt:303-368`, `medidas.rs:565-696` |

**Condición 1, comprobada leyendo:**
- **La tabla.** Los valores buenos son de 0 a 63, así que `a|b|c|d` solo es `0xFF` si hay un byte ajeno (`base64.rs:156`). `-`, `_`, `=` y los no ASCII son `NO_ES`.
- **Dónde se para.** `(len-1)/4` deja siempre fuera el último grupo, entero o a medias (`:149`). Lo que sigue empieza en un múltiplo de 4, que es lo que `seguir` necesita. El relleno, los bits sobrantes y los largos `4n+1` los decide el código de antes.
- **Con error.** La salida parcial también es la de antes: los grupos buenos anteriores al malo.
- **La reserva.** Es una, de `n/4*3+2`. `resize` llega como mucho a `3*((n-1)/4)`, que siempre cabe. Con `overflow-checks` no hay desbordamiento, tampoco en 32 bits.
- **`leer_como_el_jdk` y `leer_canonico`.** Conservan firma, orden (reservar y después leer) y lógica. `leer` se ha partido en `leer` y `seguir` sin más cambios (`:183-235`).
- **Quién lo llama.** Solo `sal()`, `envuelta()` y `datos()` (`json_leer.rs:58-74`), y a estos, `sesion.rs:347`, `:350`, `:419` y el puente de pruebas `jni/mod.rs:801`. Con escapes o no ASCII, los datos van enteros por el lector de antes. La sal y la clave envuelta llegan ya sin escapes y en UTF-8, como antes.

**Condición 3:** por la tabla pasan la sal, la clave envuelta y los datos sellados. Con `?` a mitad, el `Zeroizing` suelta el `Vec` entero. Lo que `truncate` deja detrás son ceros.

---

### Defectos comprobados

**Crítica y Alta:** ninguno.

#### M1 (Media): la tabla del 1,25 se midió con los intrínsecos de Base64 de la JVM apagados
- **Dónde:** `docs/superpowers/handoff/sdd-3.0/tarea-3.11bis-informe.md`, sección «Paso 4», punto «Los intrínsecos de Base64»; `jvm-check/src/test/kotlin/app/seguridad/medidas/Medidas.kt:561`.
- **Qué pasa:** el entorno los apaga con `_JAVA_OPTIONS`. Eso solo puede frenar a la 2.1.2, que al importar decodifica y codifica unos 32 MiB de Base64. El propio informe lo reconoce.
- **La repetición no lo resuelve.** Con ellos encendidos se midió con un emulador ocupando un núcleo. Importar **baja** de 1,09-1,21 a 0,97-1,13, cuando una referencia más rápida tendría que subirlo. Ahí manda el ruido. `reemplazarDatosTemporal` sí sube, de 1,16 y 1,18 a 1,23 y 1,19.
- **Consecuencia:** con 1,21 en la tabla y 1,25 de tope, «importar cumple en x86_64» no está demostrado. No afecta a la seguridad del código.
- **Además, no se ve en la salida.** `main` imprime la arquitectura, la versión de Java y el montón, pero no las opciones de la JVM. Una medida así sale igual que una limpia.
- **Mitigación mínima:**
  1. Repetir `bloqueo` en los dos lados sin `_JAVA_OPTIONS` y con la máquina tranquila, y poner esas cifras en el informe:
     `(cd nucleo && CARGO_INCREMENTAL=0 cargo bench --locked --bench medidas -- bloqueo)` y `env -u _JAVA_OPTIONS ./gradlew -p jvm-check medidas -Pmedidas=bloqueo --no-daemon --max-workers=1`. Se espera importar a 1,25 o menos con 60 KB y con 1 KB. Si `_JAVA_OPTIONS` lleva también algo que el entorno necesita, se quita solo la opción de los intrínsecos.
  2. Imprimir en `main` las opciones de la JVM (`ManagementFactory.getRuntimeMXBean().inputArguments`).
  3. Si importar pasa de 1,25, toca el barrido de `cadena()`, como dice el plan.
- **Matiz:** `medidas-arm64` no debería tener ese problema, si el ejecutor no apaga nada, y sigue pendiente. El paso 4 no está cerrado hasta tener las dos medidas.

#### B1 (Baja): `elBase64PorGrupos` no se ha visto en rojo
- **Dónde:** `app/src/test/java/app/seguridad/nucleo/formatos/JsonBovedaDiferencialTest.kt:365`.
- **Leyendo, sí prueba lo que dice.** `archivo()` compara con Java el código y los bytes de los tres Base64 (`:90-108`), y un byte mal decodificado lo haría fallar.
- **Mitigación:** verlo una vez. En una copia, intercambiar dos valores de `VALORES` y lanzar `./gradlew :app:testDebugUnitTest --tests '*JsonBovedaDiferencialTest.elBase64PorGrupos'`. Se espera `FAILED`, con los bytes distintos. Se anota en el informe.

#### B2 (Baja): un caso del test no es lo que parece
- **Dónde:** `JsonBovedaDiferencialTest.kt:368`.
- **Qué pasa:** `'\uD800'` no llega como sustituto. `toByteArray()` lo convierte en `?` (`:370`), así que se prueba un signo ASCII malo. El sustituto de verdad ya lo cubre `elBase64DelArchivo` (`:358`).
- **Mitigación:** poner `'?'`, o quitarlo.

#### B3 (Baja): el aviso «no se usa con un secreto» está en un solo lector
- **Dónde:** `nucleo/src/formato/base64.rs:121-128`, frente a `:135-136`.
- **Qué pasa:** `leer_de_siempre` es ahora `pub(crate)` y tampoco es de tiempo constante (`valor` va por ramas), pero no lo dice. La clave de cada adjunto es un secreto en Base64 normal: la 2.1.2 lo decodifica en `oraculo/vault/Attachments.kt:162`. Quien haga la parte de los adjuntos (3.19) verá el aviso en uno y podrá creer que el otro sirve.
- **Además,** la cabecera del módulo dice «lo que pasa por aquí es público» (`:4`), y la clave envuelta y los datos están cifrados, no son públicos.
- **Mitigación:** una línea en `leer_de_siempre`, y «público o está cifrado» en la cabecera. La 3.19 decide cómo decodifica esa clave.

#### B4 (Baja): la medida del núcleo no incluye el puente, y no lo dice
- **Dónde:** `nucleo/benches/medidas.rs:563-564`, `:632-651`.
- **Qué pasa:** faltan la copia del archivo de Java a Rust al importar y la creación del array de Java con lo sellado. Con R90 esa creación irá dentro del turno, con la clave viva: son unos 32 MiB cada una.
- **No lo cuento como trampa a favor de la 3.0.** El lado de la 2.1.2 también deja fuera lo suyo: su final es la llamada a `writeFile`, sin pasar el texto a UTF-8 ni escribir, y su clave cae después.
- **Mitigación:** decirlo en el comentario, y repetir la medida con el puente en la 3.12 o en la puerta 1. Con 1,21 de partida, el margen es poco.

#### B5 (Baja): dos comentarios de `Medidas.kt` no son exactos
- **`:70`** dice que el lado del núcleo se lanza justo después. En `medidas-arm64` va antes, con el banco entero, y entre los dos `bloqueo` corren otras secciones (`.github/workflows/build-apk.yml:1122-1123`). En un ejecutor compartido eso mete deriva. Nadie calcula la razón: hay que sacarla a mano de dos salidas.
- **`:300-301`** dice «nothing in between but a counter». Al abrir hay además un `setLastModified` (`VaultStore.kt:449-453`), y eso cae fuera del tramo. Es despreciable y va a favor de la 2.1.2.
- **Mitigación:** corregir las dos frases. Si en arm64 sale cerca de 1,25, repetir solo `bloqueo` en los dos lados, seguidos.

---

### La medida, operación por operación (condición 5)

- **Mismos datos.** El JSON se construye con el mismo bucle y el mismo corte (`Medidas.kt:269-279`, `medidas.rs:493-509`). También coinciden la sal, los nonces, la clave, la maestra, el coste, la revisión y las fechas.
- **Mismo principio:**
  - Guardar, otra maestra, crear e importar: en el primer bloque de cómputo, con la clave ya copiada y los bytes ya leídos.
  - Abrir con la maestra: en el segundo `derive` del oráculo (`VaultStore.kt:623`, `:628`), tras derivar y antes de descifrar. Es el primer `sigue()` de `abrir` (`sesion.rs:550`).
  - Abrir con la huella: al mirar el reloj (`VaultStore.kt:748`), también antes de descifrar.
- **Mismo trabajo.** Los dos lados derivan una sola vez al importar, porque el coste no sube (`sesion.rs:462`; `afterMasterUnlockWithData`, `Vault.kt:609`).
- **Mismo final, o en contra de la 3.0.** El núcleo cuenta además soltar la sesión entera.
- **Mismo criterio.** 20 muestras, la misma mediana y el mismo filtro de ruido, sobre la vuelta entera en los dos.
- **Abrir, a 0,39-0,54,** no es una ventaja del banco: la 3.0 corta en la siguiente marca, y la 2.1.2 termina de leer, sellar y escribir.

### Los tests: qué no harían caer

- **`por_grupos_es_como_hoy`, recortado bajo Miri:** no se pierde nada en la CI. Su lista de Miri no incluye `formato::base64` (`build-apk.yml:937`), y fuera de Miri corre entero, también en aarch64 y armv7. Con el recorte siguen entrando bytes buenos y malos en cada sitio, y largos con los cuatro restos. El código nuevo no tiene `unsafe`, así que no pido añadirlo a la CI.
- **Mandar todo al lector antiguo** (o que `datos_llanos` dé siempre `None`): ningún test cae, y el *fuzzing* dejaría de mirar los datos sin avisar. El informe dice lo primero. Solo lo ve la medida.
- **Romper `seguir`:** `por_grupos_*` y el *fuzzing* no lo verían, porque los dos lectores lo comparten. Lo cubren `base64_lo_que_solo_acepta_el_jdk`, `base64_danado` y los diferenciales contra Java.
- **Quitar `Zeroizing` en el camino de error de `de_utf8`:** `el_base64_se_borra` no lo vería, porque cuenta lo que borra el asignador, que borra todo. No hay fuga, por eso mismo.
- **El objetivo del *fuzzing* sí compara los dos lectores:** código, bytes (también con error) y capacidad, en los tres textos (`objetivos.rs:762-783`). No cuenta reservas; eso lo hace el test unitario. Las dos semillas nuevas llegan a los grupos, y la mala se para en el tercero.

### Vectores teóricos

- **Tiempo de caché de la tabla** sobre la clave envuelta y los datos sellados: no da nada a un atacante, porque ese texto ya está en el disco o en la copia. Cambiaría solo si pasara un secreto (B3).
- **Entradas enormes:** la reserva sigue siendo de tres cuartos del texto y el trabajo, lineal. No hay ningún camino nuevo.

### Sin evidencia suficiente

- Que importar quede en 1,25 con los intrínsecos encendidos y sin ruido, y en arm64 (M1).
- La batería entera de `:app` y `jvm-check`, y ART: el informe dice que no se han ejecutado. Antes de unir falta al menos la batería.
- El valor de `_JAVA_OPTIONS` de este entorno: lo tomo del informe.

### Decisiones pendientes

Ninguna para el dueño. Si M1 da más de 1,25 al importar, el plan ya dice el paso siguiente, y después el director.

### Revisión experto-seguridad-cripto
- Qué se acepta no cambia, y un Base64 malo sigue sin distinguirse de una clave mala (`json_leer.rs:179-184`).
- Ningún secreto en claro pasa por la tabla, y la reserva depende solo del largo.
- Pendiente para la 3.19: la clave de los adjuntos (B3).

### Revisión Doctor Rust PhD
- Sin `unsafe`. El índice es un `u8` sobre 256, y los cortes `salida[desde..]` y `texto[leidos..]` están siempre dentro.
- `resize` y `extend_from_slice` no crecen de lo reservado; `fallando_la(2, …)` lo comprueba en el propio asignador (`base64.rs:375`).
- La tabla se calcula al compilar y sale del mismo `ALFABETO_DE_SIEMPRE` que usa el escritor: no pueden separarse.

### Textos para el Abogado Digital (revisión final)
Ninguno.
