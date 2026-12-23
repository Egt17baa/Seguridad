# Revisión de las tareas 2.11 y 2.12 (y repaso de la ronda de la 2.9 y la 2.10)

**Veredicto: aprobadas la 2.11, la 2.12 y la ronda.** No hay Críticos, Altos, Medios ni Bajos: solo cuatro Info, y ninguno bloquea. Los tres resultados principales:
- **Aceptación:** la 3.0 no ha aceptado ningún mensaje ni archivo que la 2.1.2 rechace.
- **Fallos a la vez:** con uno, dos y tres, no hay ninguna diferencia.
- **Unir `d92f0eaf`:** no cambia ningún resultado mío.

**Falta antes de cerrar la parte:** la suite entera de Gradle. No la he lanzado, porque había cola.

He revisado `734c32bf`, `ae34aca0` y `840f2e6b` sobre `c8b415d2`, y después `a29d77ae` (la unión con `d92f0eaf`). Lo posterior no lo he mirado (`cfc4fa39` y los cambios sin commit que había en ese árbol).

## Hallazgos

**I-1 (Info). Miri no debe llevar `pk::archivo` entero en la CI.**
- Escenario: el informe de la 2.12 lo deja apuntado para cuando se unan los carriles.
- Evidencia: sobre `a29d77ae`, ya con registros de 1 KiB, lo paré tras más de 26 minutos de CPU sin acabar. `nucleo/src/pk/` solo tiene `unsafe` en un test (`identidad.rs:132-138`).
- Arreglo: quitar ese pendiente, o llevar solo un test corto. La lista de `a29d77ae` ya incluye `--lib flujo`, que me pasa 7 de 7, y basta.

**I-2 (Info). Tres comprobaciones defensivas que ningún test ve si se quitan.** La app no llega a ninguna hoy.

| Dónde | Qué pasa si se quita | Test que lo cubriría |
|---|---|---|
| `jni/pk.rs`, `contacto_nuevo_abrir`: tope de 1 132 bytes de `cabeza` | Da `DANADO` en vez de `ARGUMENTO_INVALIDO` | Una cabeza de 1 133 bytes en `losArgumentosDelPuente` |
| `FileMessage.kt`, `nameBytes.size > MAX_FILE_NAME_BYTES` | Sale `NucleoException` en vez de «No se ha podido cifrar el archivo para este contacto» | `encryptFileForNameBytes` con 1 025 bytes, contra el oráculo |
| `Message.kt`, `if (e.codigo == Codigo.NO_ES_PARA_TI) continue else throw e` | Un fallo interno del núcleo se leería como «No es para ti o está dañado» (contra RBB-3) | Un test de fuente con esa línea |

**I-3 (Info). La comprobación de que la semilla efímera se ha gastado (`hpke.rs`, `enviar`) sigue sin test que falle si se quita.**
- Confirma lo que dice el autor. Con el crate fijado no se puede alcanzar.
- `la_semilla_se_da_una_vez` sí prueba el generador. Dejarla y repasarla al subir `hpke` (R16-11).

**I-4 (Info). El plan de la parte 2 no recoge en la 2.12 lo que pedía B-1 del repaso de la 2.5.**
- El código ya lo hace; es solo el texto de los pasos.
- Falta escribir la clase del flujo, el registro corto sin marca y el test de tres fallos (`variosFallos`).
- `variosFallos` no compara los bytes leídos. Conviene añadirlo; en mi comparación coinciden.

## Lo que pedía el añadido: B-1 y R23

**B-1 está resuelto en el código:**
- **Clase del flujo:** `flujoLote` toma la del propio flujo (`flujo.rs`, `self.tomar(self.de)`). Las demás entradas exigen la suya.
- **Registro corto:** va ligado a `De::Contacto`. Pasa a `Paso::Final`, y detrás solo cabe `contactoCerrar`. En `.sgenc` la regla no se ha aflojado.
- **Un registro por llamada:** `FileMessage.kt` ya lo hacía en `c8b415d2`, sin usar `REGISTROS_POR_LLAMADA`.

**Mi comparación con uno, dos y tres fallos, con y sin firma, abriendo y cifrando:**

| Código | Rondas | Diferencias |
|---|---|---|
| `c8b415d2` | 18 000 | 0 |
| `c8b415d2` con el `FileCrypto.kt` de `d92f0eaf` | 18 000 | 0 |
| `a29d77ae` | 8 400 | 0 |

- **Fallos:**
  - entrada, salida y `flush`;
  - byte cambiado, corte, bytes de más y final repetido;
  - registros quitados, repetidos o cambiados de orden.
- **Excepciones:** `IOException`, `EOFException`, `CancellationException`, `SecurityException`, `IllegalStateException` y `OutOfMemoryError`.
- **Qué se compara:**
  - el error, y que sea la misma excepción y no una copia;
  - los bytes leídos y los escritos;
  - el tamaño de cada escritura, los `flush` y los cierres.

## Lo que he comprobado

**HPKE con X-Wing**
- He bajado el borrador `draft-ietf-hpke-pq-05` publicado: todos los campos de `hpke-pq-05-A5.txt` están en él, y los largos salen enteros en su apéndice A.5.
- Pasan los vectores de la 04 y la 05, los 636 casos malos en las dos columnas y los archivos guardados de la 1.2.0.

**Diferencial propio contra la 2.1.2: 0 diferencias en 37 800 casos** (12 600 de cada clase)
- **Archivos hechos a mano, registro a registro:**
  - marcas y clave de quien firma (de orden pequeño, no canónicas o al azar);
  - nombre que no es UTF-8, contadores, marca de último antes de tiempo y registro de datos vacío;
  - registros quitados, repetidos o barajados;
  - firma con otro contexto, para otra persona o sin una de sus partes;
  - destinatario equivocado, y fallos de la entrada y de la salida.
- **Mensajes hechos a mano:** lo mismo, con texto pegado de un chat y trozos de más.
- **Cifrar con el mismo azar:** mismos bytes. Unos 6 000 archivos se abrieron cruzados, en los dos sentidos.
- La salvedad de la DD-1 (firmas que solo rechaza la 3.0) no apareció ninguna vez.

**Nada a la vista antes de tiempo**
- La salida a medias es la de la 2.1.2.
- `decryptReceivedFileToTemp` borra su carpeta con cualquier excepción. El nombre y quien firma solo salen si todo ha ido bien.
- Con la falta de memoria en cada una de las 40 primeras reservas, nunca quedó un temporal.

**Claves**
- `Identity.kt` ya no deriva nada: pasa la semilla y recibe las públicas. En `crypto/pk` no queda Bouncy Castle.
- El sondeo de X25519 está solo en `ClaveDestinatario::leer`, y solo `pk/hpke.rs` nombra el crate `hpke`.

**Memoria, manejadores e hilos**
- Tras los errores, el barrido de memoria y 12 hilos a la vez, quedan libres los 64 sitios de archivos. También los de identidades, comprobados tras los errores y el barrido.
- Sin memoria sale `OutOfMemoryError`. Que las pantallas lo traten sigue siendo de la parte 3.

**Alteraciones: 52, y los tests ven 47** (31 en Rust, 29 vistas; 21 en Kotlin, 18 vistas)
- Cubren las de `archivo.rs`, `flujo.rs`, `hpke.rs` y `jni/pk.rs`, que el autor tenía en curso.
- Los 12 borrados que quité, uno a uno, los ve algún test.
- Las cinco que no se ven: las tres de I-2, la de I-3 y una equivalente (`signer[0] == 1`).

**Suites**

| Qué | Resultado |
|---|---|
| Tests de la JVM (contactos, formatos, fuentes, inventario y textos), en `c8b415d2` | 465, sin fallos |
| Tests de la JVM afectados por la unión, en `a29d77ae` | 86, sin fallos |
| Tests de Rust en `c8b415d2` | 187, sin fallos |
| `cargo fmt` y `clippy` con todos los avisos, en `c8b415d2` | Limpios |

**Textos, por comparación exacta**
- El README lleva el literal del Abogado, con la línea de la DD-1.
- O-2, las notas de la 3.0, está literal en los pendientes de la parte 7.
- La nota de Bouncy Castle y los dos cambios de `PUBLICAR.md` coinciden. La coma añadida tras «en el IETF» es correcta.

## Estado de mis hallazgos anteriores

| Hallazgo | Estado |
|---|---|
| 2.9/2.10, B-1 (cuatro borrados sin test) | **Cerrado.** Hay test para los cuatro. Quité tres (`text()`, el bloque de 64 KiB y la clave de la semilla) y falla su test. El del texto normalizado con la firma mala lo he leído y pasa, sin quitar el borrado |
| 2.9/2.10, I-1 (identidad cerrada al firmar) | **Cerrado**, dicho en el informe de la 2.9 |
| 2.9/2.10, I-2 («ni se borra») | **Cerrado** en el comentario y en el informe |
| 2.9/2.10, I-3 (claves sin escribir si falla) | **Cerrado**, con test para la tarjeta y para el texto |
| 2.9/2.10, I-4 (frases y líneas largas) | **Cerrado.** «No salen de Rust» ya es verdad |
| 2.8, I-1 (64 sitios y falta de memoria) | Sigue abierto, en la parte 3; ya nombra también la tabla de los archivos firmados |
| 2.8, I-4 (claves también en la JVM) | **Cerrado** por la 2.12 |
| 2.8, I-5 (línea de la DD-1) | **Cerrado** en el README; las notas, en la parte 7 |

**Desviaciones del autor, aceptadas**
- Una `Card` hecha a mano con una Ed25519 de otro tamaño se rechaza al cifrar. `parseCard` no puede darla.
- Cerrar la identidad a mitad de un archivo firmado da `IllegalStateException`. La app no llega.
- `contactoNombre`, la función de más en el puente, y la falta del paso en rojo, que las alteraciones compensan.

## No comprobado
- La suite entera de `:app` y `jvm-check` con Gradle, ni la compilación de `ui/`. De esta solo cambia el texto de Licencias, y su test pasa.
- Miri de `pk::archivo` completo.
- ARM, 32 bits, ART y un móvil real.
- El tiempo constante, medido: solo por lectura.

## Revisión experto-seguridad-cripto
- El KEM es siempre `XWingRejectNonContrib` (`pk/hpke.rs`). Con `XWing` a secas fallan dos tests.
- La firma cubre la cabecera, las dos claves de quien recibe y el contenido (`pk/mensaje.rs`, `a_firmar`; `pk/archivo.rs`, `firma`). Su contexto no es el de `.sgsig`.
- El contador nunca vuelve a empezar, y el *nonce* final es distinto del de los datos (`formato/flujo.rs`, `contador_siguiente` y `nonce`).
- Una firma mala no se da nunca como «sin firmar» (`pk/archivo.rs`, `cerrar`).

## Revisión Ingeniero Móvil Senior
- La cancelación se mira en cada lectura y escritura al cifrar, y en cada escritura al abrir (`PkActions.kt:393-406` y `:570`). Sale la misma excepción.
- El manejador se suelta siempre (`Nucleo.conManejador`), y cada búfer con texto en claro se borra en su `finally` (`FileMessage.kt`).
- Los flujos no se cierran, y hay un solo `flush`, al final, como en la 2.1.2.

## Revisión Doctor Rust PhD
- Las dos tablas de manejadores no se usan una dentro de otra (`jni/pk.rs`, `contacto_cerrar`), así que no hay bloqueo mutuo.
- `Semilla` no entra en *panic* ni repite bytes (`pk/hpke.rs`), y la firma se saca una sola vez con `take()`.
- Los tamaños se miran antes de copiar en `mensajeAbrir`, y la cabeza se escribe antes de guardar el flujo en la tabla. Las firmas JNI que he leído coinciden con sus tipos.
- No hay `unsafe` nuevo fuera del registro del puente y de los tests.

## Textos para el Abogado Digital (revisión final)
- Los de la 2.12 están puestos con sus literales: `README.md:111`, `docs/PUBLICAR.md:100` y `LicensesScreen.kt:43`. No hay textos nuevos.
- El autor apunta para la parte P que la casilla del README «instalado encima de la 2.1.3» deja de valer con otro identificador (R28).

## Para `progress.md`
- Revisión de la 2.11 y la 2.12, con la ronda de la 2.9 y la 2.10: **aprobadas**, solo con cuatro Info.
- Diferencial propio contra la 2.1.2: 37 800 casos y 0 diferencias. Con uno, dos y tres fallos a la vez, con y sin firma: 44 400 rondas y 0 diferencias en el error, la salida, el `flush`, el cierre y lo leído. Unir `d92f0eaf` (`a29d77ae`) no cambia nada.
- Alteraciones: 52, vistas 47. Las otras cinco son tres defensivas (I-2), la semilla gastada (I-3) y una equivalente.
- Cerrados: B-1 e I-1 a I-4 de la 2.9/2.10, e I-4 e I-5 de la 2.8 (las notas, en la parte 7). Abierto: I-1 de la 2.8, en la parte 3.
- Pendientes: no llevar `pk::archivo` entero a Miri; los tres tests de I-2 y los bytes leídos en `variosFallos`; el texto del plan (I-4); y la suite entera de Gradle sobre el último commit.

He borrado mi copia y no he tocado el árbol del autor.
