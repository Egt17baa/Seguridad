# Revisión independiente: tarea 3.5, pasos 1 y 4 (`b94344f5`, `211ab358`)

## Veredicto: se une con arreglos

- **Antes de unir:** M-1 y M-2.
- **En la misma ronda, porque son pequeños:** B-1 a B-4.
- **Antes de la 3.12:** M-3, como condición escrita.

No hay hallazgos Críticos ni Altos. Nada toca `nucleo/src/` ni `app/src/main/`, según el informe y los archivos leídos.

**Límite de esta revisión:** solo he tenido lectura y búsqueda. No he compilado ni ejecutado nada, ni he visto el diff de los *commits*, solo el árbol. Lo «comprobado» lo está por lectura.

Rutas relativas a `/home/user/clavero-parte-3b/`. `EntradasDelPuente.kt` está en `app/src/pruebaAbort/java/app/seguridad/pruebaabort/` y su test en `app/src/testPruebaAbort/…`.

---

## Defectos comprobados

### M-1 (Media). Falta la fila de la bóveda, y nadie lo dice

- **Qué pide el plan:** «un caso por fila de la tabla del plan general» (`2026-12-24-clavero-3.0-parte-3.md:812`). Esa tabla tiene la fila «Bóveda, abrir o envolver su clave: la clave derivada de la maestra, 1 entera; 2 tras un fallo» (`2026-12-08-clavero-3.0.md:437`).
- **Qué hay:** `pila.rs` no llama nunca a `formato::sobre::abrir_clave` ni a `envolver_clave`, aunque compila `formato` (`:34-35`) y las dos son `pub(crate)`.
- **El resultado engaña:** el caso «Argon2id» usa `argon2id_del_puente` (`:562-564`), que devuelve un `Vec` en el montón, y da «la clave derivada: —» (`medidas-parte-3-pila.md:141`). La bóveda usa `derivar_contrasena`, que devuelve `Zeroizing<[u8; 32]>` por valor (`nucleo/src/prim/kdf.rs:139-147`). La revisión de la 2.6 ya midió que «con solo derivar ya queda 1» (`tarea-2.6-revision.md:66`).
- **El documento lo tapa:** «Lo que no dice» (`medidas…:233`) enumera lo no medido como lo «que el plan no nombra». Esto el plan sí lo nombra.
- **Por qué importa:** la KEK se exige a cero en la puerta 1 (plan, `:793`). Hoy no tiene medida ni control.
- **Lo mismo, a medias, con la identidad** (`2026-12-08-clavero-3.0.md:438`): tiene casos (`pila.rs:1008-1018`), pero no está en `FILAS` (`:216-225`), así que nada la exige. En las cuatro configuraciones se ve entera (`medidas…:212-213`).
- **Arreglo mínimo:**
  - casos de abrir, envolver y abrir con una maestra mala, buscando la KEK y la clave de los datos;
  - esas filas y las dos de la identidad, en `FILAS`;
  - corregir el documento y repetir la tabla.

### M-2 (Media). El test que cuenta las entradas puede pasar con una sin llamar

- **Dónde:** `CryptoInventarioTest.kt:707-717` busca el texto `Clase.metodo(` en cualquier sitio de `EntradasDelPuente.kt`. No mira si esa función está en `ENTRADAS`.
- **Precondición exacta:** alguien añade la función con su llamada y olvida su línea en `ENTRADAS` (`EntradasDelPuente.kt:19-32`), o borra una línea de esa lista. Entonces:
  - `puenteSoloLlamaACadaEntrada` sigue verde;
  - `todasVanBien` recorre la lista que queda y sigue verde (`EntradasDelPuenteTest.kt:31-35`);
  - `fa0-10.sh` recibe `PUENTE_BIEN` y sigue verde;
  - Kotlin, como mucho, avisa de una función privada sin uso. No hay `allWarningsAsErrors` en ningún `.kts`.
- **Contradice** el paso 4 («una entrada nueva sin su llamada no pasa la CI») y el informe (`tarea-3.5-informe.md:32`), que dice que `EntradasDelPuenteTest` enseña que se ejecutan todas.
- **Hoy no pasa:** las doce funciones están en la lista, y he cotejado las 43 entradas una a una (4 de bóveda, 7 de formatos, 9 de `NucleoNativo` y 23 de la clave pública).
- **Arreglo mínimo:** en ese test, que cada `private fun x(): Boolean` del archivo aparezca una vez como `::x` en `ENTRADAS`, con su contraprueba (quitar una línea lo pone en rojo).

### M-3 (Media, para la 3.12). El control es flojo por operación

- **Dónde:** `pila.rs:1119-1122` y `:1127-1133`. Una fila vale si se ve en **alguna** operación.
- **Caso concreto, ChaCha20-Poly1305:** la tabla habla de «sellar y abrir». Entera solo se ve al «preparar» (`medidas…:104-108`), y en arm64 y armv7 al sellar y abrir no se ve nada. Un 0 tras el borrado en esas operaciones no probaría nada, y el control seguiría verde.
- **Otro, Serpent en la Cascada al abrir:** solo se ve en arm64 (`medidas…:126`).
- **HIBP** se da por vista con **1 trozo de 5** (`:1119`), mientras la cabecera dice «con todos sus trozos» (`:16`).
- **Lo añadido no tiene control:** `ml-kem`, `x-wing`, `hpke`, las curvas, HMAC, HKDF y los resúmenes solo se imprimen.
- **Arreglo mínimo:**
  - ahora, corregir la frase de la cabecera;
  - para la 3.12, condición escrita: en el mismo binario, cada par (operación, secreto) se mide sin borrar y borrando, y un 0 solo cuenta si sin borrar había algo. Los pares que ya daban 0 se listan como «sin control». El informe apunta en esa dirección (`:27`), pero no está en el plan ni en el test.

### B-1 (Baja). La propia prueba deja copias, y el documento las cuenta como del núcleo

- **Causas, en el código:**
  - `olvidar` recibe el valor y evita su `Drop` (`pila.rs:334-336`): un resultado que en la app se borraría al soltarse se queda en el marco de la prueba.
  - `*m1`, `*m2` y `*s2` (`:936`, `:947`, `:957`) copian la clave privada del montón a la pila de la clausura.
  - `Box::new(...)` sobre un valor devuelto (`:716`, `:777`, `:922`, `:1009`) lo hace pasar por ese mismo marco.
- **Encaja con las cifras:** varias copias están pegadas a quien llama. Por ejemplo, X25519 acordar, a 95 bytes; Montgomery, a 63; `ml-kem`, `d` a 70 y `z` a 103; desencapsular en armv7, a 43 (`medidas…:165-171, 206, 209`). Que sean justo esas copias lo deduzco de la distancia; no lo he medido.
- **Consecuencias:**
  - El punto 5 (`medidas…:31`) dice que «quedan» los secretos acordados, los escalares y la semilla de Ed25519, sin separar lo que pone la prueba.
  - En la 3.12, un `borrar_pila` llamado dentro de la operación no puede borrar un marco que está por encima. Saldría un rojo que no es del núcleo, o un límite falso.
- **No afecta a `FILAS`:** en esas ocho la clave entra por referencia desde el montón.
- **Arreglo mínimo:** dejar el resultado en el montón desde una función `#[inline(never)]`, o marcar en la tabla las filas cuya copia está en el marco de la prueba, y matizar el punto 5.

### B-2 (Baja). Ocho operaciones pueden fallar sin que se note

- **Dónde:** el `Result` se olvida sin mirarlo en `pila.rs:399, 405, 588, 625, 640, 643, 781` y `788`.
- **Precondición:** la llamada da `Err`. El caso imprime «—» y poca profundidad, y el test sigue verde si la fila no está en `FILAS`.
- **Los peores:** `Preparado::nuevo` de Twofish y Camellia, `hmac_sha512` y `XWing::decap`, que no se comprueban en ningún sitio del archivo. A `decap` tampoco se le compara el secreto con el acordado al encapsular, a diferencia de `ml-kem` (`:699`).
- **Hoy sí se ejecutan:** lo indican sus profundidades y lo encontrado.
- **Arreglo mínimo:** `.expect(...)` en los ocho y un `assert!` del secreto de X-Wing al prepararlo.

### B-3 (Baja). La profundidad tiene un suelo que no es de la operación

- **Evidencia:** 1 879 bytes exactos en operaciones sin relación, y en HMAC-SHA256 igual con instrucciones de SHA que por software. En arm64 el suelo es 2 012 (seis filas) y en armv7, 1 483 (cinco) (`medidas…:61-88`).
- **Causa probable, sin medir:** el arranque del hilo, que corre en la misma pila antes de la operación.
- **Efecto:** ninguno en la `ZONA`, que sale de 68 KB. Pero las filas en el suelo no miden lo que dice el título, solo un máximo.
- **Arreglo mínimo:** medir una operación vacía, imprimirla y decir que por debajo de ese valor no se distingue.

### B-4 (Baja). Resultados fijos sin su origen comprobado, o que no fallarían

- **El comentario promete de más:** `EntradasDelPuente.kt:14-16` dice que `EntradasDelPuenteTest` comprueba también los vectores de las RFC. No lo hace: solo los cifrados, los textos, la bóveda y los de `seguridad-pk.json`. Tampoco mira `DE_ABC` ni la huella (`:226`). La huella coincide con `IdentityTest.kt:450` y con `identidad.rs:116`; los vectores de RFC 9106, RFC 7914 y SHA-1 los reconozco como los publicados.
- **`version()`** vale con cualquier `n.n.n` (`:60`).
- **Los cuatro `…Soltar`** pasarían aunque no hicieran nada: no se comprueba que el número deje de valer.
- **`clave` siempre es `null`** en `textoCifrar`, `textoAbrir` y los dos `flujoNuevo…`. En ART no se prueba nunca la forma con archivo de clave.
- **Arreglo mínimo:** corregir el comentario; tras soltar, una llamada que tenga que dar `ARGUMENTO_INVALIDO`; y un caso con `tipo` de clave (`DatosFijosTest` ya tiene `TEXTO_CLAVE_130`).

### Informativos

- **I-1. `SAFETY` incompleto** (`pila.rs:173-178`). Se leen los 4 MiB mientras el hilo sigue en su bucle, y en x86_64 cada `sched_yield` escribe su dirección de retorno en esa pila. Es una carrera formal de datos, sin efecto práctico en el resultado: esa posición es la de una dirección de retorno. Basta decirlo y no leer por encima de `base`.
- **I-2. La operación cruza a otro hilo sin `Sync`** (`:103`, `:318`), por un puntero crudo. Hoy es correcto, porque el principal solo espera. `dyn Fn() + Sync` haría que lo comprobara el compilador.
- **I-3. No hay página de guarda.** Un desbordamiento de los 4 MiB escribiría fuera antes de llegar al `assert!` (`:191`). Con 68 KB queda muy lejos.
- **I-4. La CI no deja constancia de las entradas.** `PUENTE_BIEN` solo nombra el montón y las excepciones. Bastaría que el `di` de `fa0-10.sh` lo dijera, sin tocar la salida que se compara.
- **I-5. `EntradasDelPuenteTest` solo corre a mano** (`build-apk.yml:1110`, `:1148`). En un PR solo protege el test de fuente, y eso da más peso a M-2.

---

## Hipotético: requiere verificación externa

- **H-1. El margen de la `ZONA`.** `anadir_tramo` y `escribir_tramo` tienen cada uno un búfer de 16 KiB en la pila (`nucleo/src/jni/mod.rs:120, 161, 180`). Si el compilador los pone en línea en la entrada, se suman a los 68 KB y se comen casi todo el factor 1,5. **La `ZONA` no debe fijarse hasta el paso 2.** El documento avisa de que esta no es la `.so`, pero no de este búfer.
- **H-2. «La más honda es abrir un mensaje firmado»** vale solo entre los 50 casos. Abrir un archivo para un contacto (`pk/archivo.rs:85`) pasa por el mismo HPKE y no está medido.
- **H-3. Rojo falso en la CI** si su procesador elige otro *backend*, o al cambiar de compilador. Falla hacia el rojo.
- **H-4. `MessageDigest` en `app_process64`** (`EntradasDelPuente.kt:56`). Espero que funcione, pero nadie lo ha ejecutado. Si no, da rojo.

---

## Mirado y bien

**`pila.rs`**
- La pila es nueva y se pinta entera en cada medida, y se devuelve tras `pthread_join`. Los restos de un caso no llegan al siguiente.
- El orden `Acquire`/`Release` es correcto, y lo que se lee es volátil.
- La profundidad y la distancia se calculan bien. `control()` comprueba el método con un marco conocido, con trozos sueltos y con bytes del revés.
- Un *panic* en la operación aborta: rojo. El control pide la fila en las 5 repeticiones.
- `XWING_EXPANDIDA` y `de_hpke` se comprueban contra el crate antes de buscar nada.
- Compila con `--cfg test` y `reservar` cambia un poco; está dicho.

**Puente**
- Tipos y tamaños cuadran con las firmas de Kotlin: 32, 1 216, 1 132, 101, 64, 33, 12 y 7 bytes. En la bóveda los he comparado también con sus firmas JNI de Rust.
- El orden de `campos` es el de `boveda.rs:21-22`, y los seis entran en los datos asociados de la versión 2: uno cambiado de sitio fallaría.
- `porRegistros` evalúa `flujoLote` antes de copiar.
- Nada depende de la hora, del azar ni del orden: `masterCheckedAt`, sales y *nonces* son fijos.
- Cada manejador se suelta en un `finally`.

**`fa0-10.sh`**
- La salida esperada no cambia (`:234`), y los nombres de los fallos encajan en su expresión.
- Las entradas van después de soltar el montón, así que no deberían añadir errores de memoria ni marcos (de 1 a 19). El control no vuelve y no llega a ellas.
- El tiempo no preocupa: esa parte tardó 2 s de 90 en una CI anterior (`progress.md:760`), y lo nuevo son derivaciones de 1 MiB o menos y unas pocas operaciones de X-Wing.

**Documento**
- Son 50 casos, y las `ZONA` están bien calculadas: 104, 104, 100 y 104 KiB. Los puntos 1 a 4 y 6 coinciden con sus tablas.
- Las cifras son las que imprime el código. Lo que falla es lo que se afirma sobre ellas (M-1, B-1 y B-3).

## No comprobado

- Ninguna ejecución: ni las cifras, ni los tests, ni `clippy`, ni la CI.
- ART con CheckJNI y sin él, en las API 33 y 36. **Hasta verlo, el paso 4 está escrito, no cumplido.**
- Que en *debug* no se vean la clave de entrada de la Cascada ni H0 (`medidas…:234`).
- Las firmas JNI de `formatos.rs` y `pk.rs`: no las he leído en Rust.

---

## Revisión experto-seguridad-cripto

- Ningún formato, parámetro ni primitiva cambia. Los secretos son inventados o de vectores públicos, y la tabla imprime cuentas, nunca bytes.
- Los *nonces* fijos están solo en la variante que no se publica.
- El hueco es la KEK (M-1): el secreto que más importa en la 3.12 es el único de la tabla sin medir.
- Un «—» no es una garantía; el documento lo dice bien (`:34`).

## Revisión Ingeniero Móvil Senior

- El código nuevo está solo en `src/pruebaAbort`. Los tests se relanzan si cambia esa carpeta (`app/build.gradle.kts:320`).
- `comprobarEntradas` captura excepciones y errores de enlace. Lo demás cierra el proceso y da rojo.
- M-2 es lo que falta para que el paso 4 cumpla su promesa.

## Revisión Doctor Rust PhD

- El `unsafe` está en `mod hilo`, con su `SAFETY` en cada bloque. No veo ningún fallo de memoria con efecto práctico; I-1 a I-3 son de rigor.
- `[[test]] harness = false` es correcto, sin dependencias nuevas. `libc` ya estaba, y solo para Linux y Android.
- B-1 y B-2 son los arreglos que hacen fiable la medida como base de `borrar_pila`.

## Textos para el Abogado Digital (revisión final)

Ninguno.


---

# Repaso de la ronda de la 3.5 (pasos 1 y 4)

**Veredicto: se une con arreglos.** Son 1 Alto (compilación), 2 Medios y 3 Bajos. Ningún Crítico.

He leído el árbol `/home/user/clavero-parte-3b` en `9de1bacd`: los tres *commits* de la ronda y, encima, un avance rápido que trae la 3.4. Solo lectura: no he compilado ni ejecutado nada, y las cifras son las del autor.

## Defectos comprobados

### N-1 (Alta, bloquea la CI): `pila.rs` no compila con la *feature* `canario`
- **Dónde:** `nucleo/src/formato/sobre.rs:154-155` y `:174-175` llaman a `crate::canario::apuntar_claves`. `nucleo/tests/pila.rs:35-44` compila `formato/` dentro de sí y no declara `mod canario`. `semillas.rs:14-18` y `benches/medidas.rs:32-36` sí lo declaran.
- **Precondición:** la 3.4 y la 3.5 juntas, como están hoy. Fallan `cargo clippy --all-features` (`build-apk.yml:851`) y `cargo test --features canario` (`:868`). El «sin avisos» del informe no vale para este árbol: o es de antes de unir la 3.4, o no la incluía.
- **Arreglo:** el mismo módulo vacío que `semillas.rs:14-18`, y repetir esas dos órdenes.

### N-2 (Media; B-1 mal cerrado): el «marco de la prueba» sí esconde copias del núcleo
- **Dónde:** `pila.rs:16-17` («no lo deja el núcleo») y `medidas-parte-3-pila.md:39` («Lo que es de la prueba y no del núcleo»). `buscar` (`:328-370`) las saca de `enteras`, `trozos` y `honda`.
- **Precondición:** el compilador pone en línea una función del núcleo o de un crate en el cierre que llama. Sus variables locales pasan entonces a contar como «prueba».
- **Pruebas, en la propia tabla:**
  - **«mensaje firmado, abrir», el texto: «prueba 6/6» en las cuatro** (`medidas:309`). `Abierto` devuelve `texto: &'a str`, una referencia al montón (`nucleo/src/pk/mensaje.rs:134-135`), y el cierre solo clona el cifrado (`pila.rs:1104-1108`). El texto en claro ni entra ni sale por valor: esa copia es del núcleo o de sus crates.
  - **HMAC-SHA512, «la clave ⊕ opad»: «prueba 4/4» en arm64** (`:245`). La prueba no calcula ese valor en la operación.
  - **Montgomery, «el escalar ajustado»: «prueba 4/4»** (`:294`). Lo ajusta `mul_clamped`, dentro del crate.
- **Consecuencia:** hoy el control no da un verde falso, porque esas copias no cuentan como señal. En la 3.12 sí podría: si reutiliza `buscar`, el brazo que borra daría 0 con el texto descifrado todavía en la pila.
- **Arreglo:**
  1. Llamar al núcleo a través de una función `#[inline(never)]` (`olvidar(llamar(|| …))`), con los argumentos por valor preparados fuera. Así solo queda en «prueba» lo que se devuelve. Es la misma forma que la 3.12 necesita en la `.so`.
  2. Repetir las medidas y corregir la cabecera y la línea 39.
  3. En la 3.12, que el brazo que borra mire también `de_la_prueba`.

### N-3 (Media; M-3 y R69-3 a medias): una operación con secretos puede perder su señal sin que falle nada
- **Sin fila, nunca hay rojo.** `tiene_senal` empieza en `true` si el caso no tiene ninguna fila exigida (`pila.rs:1577-1583`). Así están todos los archivos, los de un contacto, scrypt, PBKDF2, HMAC, HKDF y los mensajes. La lista de «sin control» solo se imprime (`:1622-1632`) y no se compara con nada.
  - Ejemplo: crear un archivo para un contacto y empezar a abrirlo dejan su clave entera en las cuatro (`medidas:353, 368`). Si mañana no se viera, el test seguiría verde.
- **En la bóveda, H0 tapa a la KEK.** Vale la señal de cualquier fila (`:1599-1601`), y las tres operaciones llevan `H0` y `BOVEDA` (`:1151-1157`). Al envolver en x86_64 por software, la KEK da 1 de 4 (`medidas:317`), sin señal, y la operación pasa por H0. El informe lo cuenta; la tabla «Operación sin ninguna señal» no lo recoge.
- **Precondición:** otro compilador, otro *backend* o un caso nuevo sin `.de(…)`.
- **Arreglo:**
  1. Dar fila a «la clave del archivo» en esas dos operaciones.
  2. En la bóveda, exigir la señal de `BOVEDA`, no la de cualquiera, con la excepción escrita de envolver por software.
  3. Que la 3.12 no use la tabla escrita a mano: en la misma ejecución, cada **par** sin señal recibe la copia puesta adrede, o el test falla.

### N-4 (Baja): falta la guarda de la `ZONA`
- **Dónde:** `pila.rs:1617-1621` solo imprime la cifra. R69 («Quién») la pone en esta ronda; el informe la deja para la 3.12.
- **Precondición:** un caso que pase de 104 KiB × 2/3, unos 71 000 bytes. Hoy el máximo es 68 235.
- **Arreglo:** una constante provisional de 104 KiB y un `assert!`.

### N-5 (Baja): M-2 está cerrado para la forma de hoy, con un hueco
- **Dónde:** `CryptoInventarioTest.kt:716` solo ve `private fun x(): Boolean`.
- **Precondición:** una comprobación `internal`, o sin el tipo escrito (`private fun x() = …`), fuera de `ENTRADAS`. `sinLlamar` cuenta sus llamadas y el test pasa.
- **Arreglo:** mirar toda función de primer nivel sin parámetros, con cualquier visibilidad y con tipo o sin él, salvo una lista cerrada (`archivo`).

### N-6 (Baja): el documento se contradice con Ed25519
`medidas:39` dice que la semilla de Ed25519 «solo» se ha visto en el marco de la prueba. La `:298` la da entera fuera de él, a unos 15 300 bytes, al abrir una identidad (ahí se llama «la privada de Ed25519»), y el punto 9 también. **Arreglo:** decir que eso vale solo para el caso suelto del crate.

## Uno por línea

| Punto | Estado |
|---|---|
| M-1, R69-1 | Los casos están y llaman a las funciones de verdad. La KEK se comprueba sellando con ella (`:1145-1150`) y la clave del archivo, abriendo su nombre (`:1363-1370`). La bóveda y la identidad están en `FILAS`; scrypt, PBKDF2 y los archivos, no (N-3) |
| M-2 | Cerrado, salvo N-5. Las contrapruebas (quitada, comentada, repetida y nueva) son buenas |
| R69-3, Poly1305 en arm64 | Bien: 3 de 4 al sellar y al abrir, y es lo que da la señal allí |
| R69-4, Camellia | Bien: en `FILAS`, exigida en las tres operaciones, y con la nota en el plan general (`:436`) |
| B-1 | Mal cerrado (N-2) |
| B-2 | Cerrado |
| B-3 | Cerrado: el suelo se mide y se imprime |
| B-4 | Cerrado: comentario, llamada tras soltar en los cuatro tipos de manejador, archivo de clave, `DE_ABC` y huella contra el oráculo. `version()` sigue igual; acepto la razón del autor |
| I-1 | Cerrado en *release*; la carrera de *debug* queda dicha |
| I-2 | Cerrado (`dyn Fn() + Sync`) |
| I-3 | Cerrado (64 KiB `PROT_NONE`) |

**El documento, por lo demás:** los puntos 1 a 9 cuadran con sus tablas, y las cuentas de 100 y 124 KiB son correctas. Dice que la `ZONA` es provisional, que los 85 KB son una cuenta y que «—» no es «no queda».

## Hipotético
- `marcar()` escribe justo debajo del cierre y podría tapar los primeros bytes de un resto del núcleo. Son pocos y no cambia ninguna conclusión.

## Sin comprobar
- Ninguna ejecución: ni las cuatro configuraciones, ni ART, ni la CI. N-1 sale de leer los módulos, no de un error visto.
- Qué función exacta deja el texto en claro de N-2. Lo comprobado es que no lo pone la prueba ni se devuelve por valor.

## Revisión experto-seguridad-cripto
La KEK ya se mide en las tres operaciones de la bóveda. Lo que más importa es N-2: un texto descifrado que queda en la pila está apuntado como si no fuera del núcleo. No he visto cambios de formato ni de primitiva; el gancho de `sobre.rs` es de la 3.4.

## Revisión Ingeniero Móvil Senior
`EntradasDelPuente.kt` suelta cada manejador, también los nuevos, y sigue solo en `src/pruebaAbort`. En ART sigue sin ejecutarse.

## Revisión Doctor Rust PhD
El `unsafe` de `mod hilo` y sus `SAFETY` son correctos en *release*. Antes de unir: N-1 y N-2 (`#[inline(never)]` alrededor de la llamada al núcleo).


---

# Revisión de los pasos 2, 3 y 5 (`70149565`)

**Veredicto: se une.** Sin Críticos, Altos ni Medios. Hay cuatro Bajos. P-1, P-2 y P-3 tienen que estar cerrados antes de que la 3.12 use esta medida como puerta; P-4 es solo de texto.

**Alcance:** solo he leído. No tengo consola, así que no he compilado, ni ejecutado tests, qemu o ART, ni recalculado las sumas SHA-256 o las cifras. Tampoco he visto los *diffs*: he leído el árbol en `70149565`. Lo que sigue sale del código. Rutas bajo `/home/user/clavero-parte-3b/`.

## Hallazgos comprobados en el código

**P-1 (Baja). `leer` no da siempre «lo más hondo que se ha escrito».**
- **Dónde:** `nucleo/src/canario/medida_pila.rs:29-32` y `:60-74`.
- **Qué pasa:** salta toda palabra escrita que no tenga al menos 16 distintas entre las 128 que empiezan en ella (1 KiB en 64 bits, 512 bytes en armv7).
- **Precondición:** que el marco más hondo escriba pocas palabras y tenga encima un hueco sin escribir. Entonces mide de menos. El control (`fondo`, `:136`) escribe 64 KiB seguidos y no lo detecta.
- **Por qué importa:** la regla de la `ZONA` pasa a 108 KiB con 70 998 bytes, y el máximo medido es 70 624, a 374 bytes.
- **Qué no sé:** no he comprobado que ocurra en ninguna entrada. En contra, la misma operación da 68 199 en `pila.rs` y 70 336 por el puente (x86_64), que cuadra.
- **Arreglo mínimo:** según el propio comentario, el filtro solo hace falta en HotSpot. En ART y en `pila-puente.sh`, dar también el byte más hondo sin filtro, o añadir un control disperso. Corregir `:7`, `:52` y `docs/superpowers/handoff/sdd-3.0/medidas-parte-3-pila.md:179`.

**P-2 (Baja). Sí se escapan entradas con secretos de la lista.**
- **Dónde:** `app/src/canario/java/app/seguridad/canario/PilaDelPuente.kt:83-144`, contra los `external fun` de `NucleoNativo`, `NucleoFormatos`, `NucleoBoveda` y `NucleoPk`.
- **Con secretos o datos privados, sin medir:**
  - `argon2id`, `argon2idCrudo`, `scrypt`, `pbkdf2`, `sha1HexContrasena`
  - `textoCifrar`, `textoAbrir`, `bovedaAbrirDatos`, `bovedaSellarDatos`
  - `identidadFirmar`, `textoFirmar`, `firmaArchivoFirmar`, `tarjetaEscribir`, `contactoCerrar`
- **Se llaman, pero sin medir:** `flujoNuevoCifrar`, `flujoNuevoAbrir`, `flujoNombre`, `contactoNombre`.
- **Otros huecos:** tampoco se miden `textoVerificar`, `firmaVerificar`, `tarjetaLeer`, `huella` y el resto de `firmaArchivo*`. `aead` solo se mide cifrando.
- **El documento** dice «lo que baja cada entrada de la `.so`» (`medidas…:179`). Su «Lo que no dice» (`:437-446`) nombra los textos firmados, las tarjetas y los datos de la bóveda, pero no las demás.
- **Riesgo hoy, bajo:** las que tienen caso en `pila.rs` bajan menos de 10 KB sin el puente. Las que no lo tienen no las puedo acotar.
- **Arreglo mínimo:** corregir la frase ahora. Antes de la puerta de la 3.12, un test que exija cada `external fun` de *release* medida o excluida por su nombre y con motivo.

**P-3 (Baja). La lista puede perder hasta cuatro líneas sin que falle.**
- **Dónde:** `scripts/emulador/pila.sh:30` pide 30 o más, y hoy salen 34. La cabecera (`:9-10`) promete que falla con «a list that is not whole».
- **Precondición:** quitar de `PilaDelPuente.kt` hasta cuatro medidas, también la más honda.
- **Arreglo mínimo:** comparar los nombres exactos, o al menos exigir 34.

**P-4 (Baja). «La CI falla si un binario de tests no ejecuta ninguno» solo es verdad en armv7.**
- **Dónde:** `todos-con-tests.sh` se usa solo en `.github/workflows/build-apk.yml:892`. No lo llevan las demás ejecuciones (`:867-870`, `:881`, `:883`, `:891`, `:1089-1090`).
- **Hueco concreto:** `tests/canario.rs` está exceptuado en armv7 porque necesita su *feature*, y donde sí la tiene (`:868`) nadie comprueba que ejecute algo.
- **El plan** solo pedía armv7, así que cumple.
- **Arreglo mínimo:** escribir «en armv7», o usar el guion también en `:868` y exigir ahí ese binario.

## Informativos

- La entrada se llama a través de una lambda (`PilaDelPuente.kt:87`), no «a la misma altura» que `pintar` y `leer` (`medida_pila.rs:6-7`). Mide de más, hacia el lado seguro.
- Las cifras de arm64 y armv7 salen de `pila-puente.sh`, a mano; pasa a la CI en la 3.12. ART solo se mide en x86_64, y el documento dice que aún no está medido.
- `nucleo/tests/direcciones.rs` llama a `derivar_contrasena` sin cruzar JNI. Que `KDF_NO_CABE` llegue a Kotlin en armv7 no lo prueba este test.
- Si falla CS-1, `fa0-10.sh:272` sale antes de escribir las potencias de diez.

## Respuesta a los cinco puntos

1. **Medida por el puente:** en qemu usa las entradas de verdad con un `JNIEnv` de mentira. Mide lo que dice, con el matiz de P-1. La autoprueba está medida y marcada por su nombre (`PilaDelPuente.kt:101-102`); el test que lo exige es de la 3.12. La lista está incompleta (P-2). La cuenta de la `ZONA` es correcta.
2. **CS-1 y armv7:** `ResultadoSinSitio` distingue `SIN_MEMORIA` de cualquier otro código y prueba antes y después con sitio. En `direcciones.rs`, quitar `reservar` o el cambio a `KdfNoCabe` haría fallar sus aserciones. **Es por lectura:** no he visto ninguno en rojo.
3. **Binarios sin tests:** verdad solo en armv7 (P-4). Ahí la lógica es correcta y conserva el código de salida de `cargo`.
4. **CI y `.so` publicada:**
   - No hay ningún `continue-on-error` en `build-apk.yml`.
   - `Cargo.toml` tiene `[[test]] direcciones`, y `canario` no está en ninguna *feature* por defecto.
   - `medida_pila` cuelga del módulo `canario`; `comprobar-so.sh` y `comprobar-dex.sh` rechazan esa variante.
   - R8 no puede quitar ni renombrar las clases de prueba: las variantes parten de `debug` y solo `release` está minificada (`app/build.gradle.kts:58, 73-96`).
5. **Emulador:**
   - `fa0-10.sh` ejecuta `PuenteSolo` con CheckJNI y sin él (`:239-249`), más su control (`:255-265`).
   - El UTF-8 va dentro de `comprobarArt` (`ComprobarArt.kt:136`), y otra respuesta impide el resultado bueno (`:209`).
   - `ResultadoSinSitio` exige la salida exacta (`:272`).
   - Los fallos acaban en `falla`, que sale con 1 y lo escribe en el resumen. Una diferencia en las potencias solo informa, como pide R73-7.
   - Estos trabajos solo corren al lanzarlos a mano y fuera de `main`, como antes. **Falta verlos en verde en la CI.**

## Vectores teóricos (requieren ejecución)

- ART o la bóveda (3.11) pueden pasar de 70 998 bytes. R74 ya lo prevé: el autor puede subir la zona hasta 128 KiB.
- `pila.sh` tiene 90 s por pasada. No sé cuánto tarda en el emulador; si no llega, falla en rojo.

## Revisión experto-seguridad-cripto

La medida no saca ningún dato: solo nombres y números, con datos inventados. No he visto cambios de formato ni de primitivas en lo que he leído. Lo que queda es de cobertura (P-2): una entrada con secretos sin medir no puede darse por cubierta por la `ZONA`.

## Revisión Ingeniero Móvil Senior

Variantes separadas, con `applicationId` propio, no depurables y firmadas con la clave pública de prueba. El hilo de la medida pide 4 MiB, más que la ventana de 512 KiB. Los procesos sueltos llevan tope de tiempo y su código de salida se comprueba.

## Revisión Doctor Rust PhD

- Las firmas de los siete métodos registrados (`medida_pila.rs:144-181`) coinciden con sus `external fun`.
- Leer y escribir la pila por debajo de los marcos vivos queda fuera de lo que garantiza Rust. Se apoya en accesos volátiles, en `MARGEN` y en que las tres llamadas vayan en el mismo hilo. Es aceptable en código de prueba que no se publica, y el control de 64 KiB lo vigila en parte (P-1).
- No he pasado `clippy` ni Miri.

**Textos para el Abogado Digital (revisión final):** ninguno.


---

# Repaso de los cuatro Bajos (`be088f8b`, `2c2105d3`, `ec446405`)

**Veredicto: se une.** P-1, P-3, P-4 y las potencias de diez están cerrados. P-2 también, con un hueco Bajo (Q-1) que puede ir a la 3.12. Conviene subir ya el tope de `pila.sh` a 180 s.

Solo he leído el árbol, sin ejecutar nada ni ver los *diffs*. Las cifras y los rojos son del autor. Rutas bajo `/home/user/clavero-parte-3b/`.

## 1. P-1: cerrado
- **La medida sin filtro da lo más hondo escrito.** `leer(true)` recorre desde el fondo de la ventana y se para en la primera palabra distinta de la pintura (`nucleo/src/canario/medida_pila.rs:66-80`). Vale en ART y en qemu.
- **Límites que quedan:**
  - No ve nada por encima de 4 096 bytes (escrito en el documento, `:185`).
  - No ve lo reservado sin escribir (también escrito).
  - No ve una palabra que valga justo lo mismo que la pintura.
- **El control disperso cae con el filtro puesto.** `disperso` escribe una sola palabra al fondo (`:148-153`). Con filtro sale 4 096, y `mal_la_pila` exige de 65 472 a 69 631 (`scripts/nucleo/pila-entradas.sh:36-39`). `WorkflowHardeningTest.kt:762` prueba ese caso.
- **El margen de la `ZONA` sigue bien contado:** 70 640 × 1,5 = 105 960, por debajo de 106 496. Faltan 358 bytes para 70 998.

## 2. P-2: cerrado, con un hueco

`laPilaSeMideEnCadaEntrada` (`CryptoInventarioTest.kt:771-786`) exige cada `external fun` que no empiece por `probar`, en Kotlin y en C. Cada línea de medida tiene que llevar una sola llamada al núcleo. Una línea quitada, comentada (`//`) o llamada sin medir da rojo.

**Q-1 (Baja). Una medida que no se ejecuta puede pasar sin que se note.**
- **Dónde:** `CryptoInventarioTest.kt:752-764` mira el texto, no si la función se llama. En C tampoco quita `/* … */` ni `#if 0`.
- **Precondición:** una entrada nueva con su `mide(…)` o `MIDE(…)` en una función que nadie llama, y sin añadir su nombre a `nombres_de_la_pila`. El test pasa, y `pila.sh` no echa en falta un nombre que no conoce.
- **Hoy no ocurre:** he cotejado los nombres de Kotlin y de C con la lista, y coinciden (126 en ART y 123 sin él). Una entrada actual que dejara de ejecutarse sí daría «falta».
- **Arreglo mínimo, antes de que la 3.12 la use como puerta:** que el test exija también el número de líneas o los nombres de `pila-entradas.sh`. Así, una medida nueva sin su nombre daría rojo.

## 3. P-3: cerrado
`mal_la_pila` compara con `diff` las dos listas ordenadas, sin quitar repetidos (`pila-entradas.sh:34-35`):
- si falta una, dice «falta»;
- si sobra o se repite, dice «sobra».

`WorkflowHardeningTest.kt:755-758` prueba los tres casos, y el primero con cada nombre. La llamada de `pila.sh:30-31` también está fijada (`:1635-1638`).

## 4. P-4 y potencias de diez: cerrados
- **`todos-con-tests.sh` con `canario`:** `build-apk.yml:869` lo usa y ahí `tests/canario.rs` ya no está exceptuado (`todos-con-tests.sh:19`).
- **`tests/direcciones.rs`:** solo puede salir vacío fuera de armv7 (`:20`), y es cierto que solo mide en 32 bits.
- **Contrapruebas:** cubren las dos órdenes (`WorkflowHardeningTest.kt:713-735`), y volver a `cargo test` a secas da rojo (`:833`).
- **Potencias:** se escriben antes de que CS-1 pueda fallar (`fa0-10.sh:271-274`). Si no salen, dice «sin resultado» y la línea siguiente falla igual. No se ha aflojado nada.
- **CI:** no veo nada debilitado en estos pasos.

## 5. Tope de `pila.sh`: súbelo ya a 180 s
- **Lo que calculo:** son 126 medidas × 8 vueltas, unas 1 000 por pasada. Pintar y leer 512 KiB cuesta décimas de milisegundo, y las derivaciones usan 1 MiB o menos. Deberían ser segundos, así que 90 s probablemente bastan.
- **Lo que no sé:** nadie lo ha ejecutado en ART. Las variantes de prueba no se compilan antes, y el emulador de la CI puede ir lento.
- **Por qué subirlo:** si se corta, no queda ninguna línea, porque el programa escribe todo al final (`PilaDelPuente.kt:65`). Se perdería la ejecución entera.
- **Cómo, solo en `scripts/emulador/pila.sh:27`:** `tope="${EMULADOR_ESPERA:-180}"`, usado en `timeout -s KILL` y en `ADB_TOPE=$((tope + 30))`. No toques `ESPERA` en `comun.sh`, que la usan los demás guiones.
- **Cabe en el paso:** dos pasadas al máximo son 7 minutos, y el paso tiene 10 (`build-apk.yml:1673`). No hace falta cambiar el flujo.
- **Recomendable:** escribir en el resumen los segundos de cada pasada, para ajustar el tope con un dato.

## Informativo, sin comprobar
En ART, la propia llamada JNI puede escribir algo por debajo de los 4 096 bytes. Entonces las entradas poco hondas («Versión», las de soltar) saldrían con unos miles de bytes en lugar de 4 096. No afecta a las hondas ni a la `ZONA`.

**Revisión experto-seguridad-cripto:** las 43 entradas publicadas se miden en los dos sitios. La salida solo lleva nombres y cifras, con datos inventados.

**Revisión Ingeniero Móvil Senior:** todo lo nuevo está en la variante `canario` y en los guiones. Falta verlo en verde en ART, en Android 13 y 16.

**Revisión Doctor Rust PhD:** las ocho firmas registradas (`medida_pila.rs:158-203`) coinciden con Kotlin, incluida `(Z)I`. El `unsafe` de `disperso` escribe dentro de su propio búfer. No he pasado `clippy`.

**Textos para el Abogado Digital (revisión final):** ninguno.
