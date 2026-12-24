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
