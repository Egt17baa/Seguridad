# Revisión de la tarea 2.8

**Veredicto: aprobada.** 0 críticos, 0 altos, 0 medios, 2 bajos y 5 informativos. El carril C puede apoyarse en ella. Los dos bajos conviene cerrarlos en la 2.9, que usará más estas funciones.

- Rust no aceptó ninguna firma que la 2.1.2 rechazara, en 36 000 casos propios y 222 vectores publicados.
- Las claves, las firmas y la huella son iguales byte a byte que las de la 2.1.2.
- Ninguna firma hecha con la app se rechaza.

Revisado `206c8880` en una copia propia, ya borrada. No he escrito en el árbol; los cambios sin guardar que se ven ahora en él son de la 2.9.

## Hallazgos

### B-1 (Bajo) · `anadir_bytes` se fía de que haya sitio y nadie lo comprueba
- **Dónde:** `nucleo/src/jni/mod.rs:142`; `nucleo/src/jni/pk.rs:25` (`copiar_etiquetado`).
- **Escenario:** quien la use después reserva de menos. `Vec` crece solo y, si entonces falta memoria, el proceso se cierra en lugar de dar `SIN_MEMORIA`. El código de hoy reserva bien.
- **Evidencia:** cambié la reserva de `n + m` a solo `n`, y pasaron todos los tests ejecutados, de Rust y de la JVM.
- **Arreglo:** al empezar, si `copia.capacity() - copia.len() < n`, devolver `Codigo::Interno`, igual que hace `sellar` en `formato/sobre.rs`. Con eso, la alteración falla en los tests de firmas.

### B-2 (Bajo) · Ningún test ve que se borran las copias de la entrada JNI
- **Dónde:** `nucleo/src/jni/pk.rs`, `identidad_nueva` (la semilla) e `identidad_firmar` (el mensaje).
- **Escenario:** se pierde el borrado de la semilla o del mensaje, y nadie se entera. Hoy sí se borran.
- **Evidencia:** puse `mem::forget` en cada una por separado y no falló ningún test.
- **Arreglo:** el contador de bytes borrados expuesto solo para pruebas que propuse en la 2.6 (B-3) sirve para el mensaje: al firmar 1 MiB, tiene que borrarse al menos 1 MiB. La semilla está en la pila, así que basta un test de fuente que exija `copiar_fijo` y su `Zeroizing`.

### Informativos
- **I-1 · Con 64 identidades abiertas, la siguiente es un `OutOfMemoryError` sin texto.** Las pantallas capturan `Exception`, así que la app se cerraría. No he encontrado cómo llegar ahí: cada uso abre una y la cierra con `.use`, y `cadaIdentidadSeCierra` lo exige. No pide cambios ahora. Si la parte 3 trata los `OutOfMemoryError`, se puede incluir.
- **I-2 · `verify` mira la etiqueta antes que la clave** (`Identity.kt:123`). Con una etiqueta no válida y una clave mala, la 2.1.2 daba `false` y hoy lanza `IllegalArgumentException`. No se alcanza, porque las etiquetas son constantes del código.
- **I-3 · Quedan copias de claves en la pila nativa al abrir.** En *release* vi 1 de la clave de Ed25519 y 2 de la de X-Wing; ninguna de la semilla ni del escalar. Al firmar y al sacar las públicas, ninguna. Es el límite R-23, de la parte 3.
- **I-4 · Hasta la 2.12, las claves privadas siguen también en la JVM,** en objetos de Bouncy Castle que no se pueden borrar. El informe y el KDoc lo dicen bien. Ningún texto puede afirmar todavía que «viven solo en Rust».
- **I-5 · La línea de la DD-1** sobre las firmas que dejan de valer no la encontré en el README. Falta para la 2.15, junto con las notas.

## Respuesta a los seis puntos

**1. Firmas**
- Escribí un generador con aritmética de la curva propia, sin usar ninguna biblioteca para predecir el resultado. Cubre:
  - A y R de orden primo, pequeño y mixto, en forma canónica y no canónica;
  - S correcta, con L sumada, con bits altos y equivocada;
  - mensajes de 0 a 40 000 bytes, también en el borde de 16 KiB.
- En 36 000 casos, Rust dio exactamente lo que predice la regla:

| Caso | Hoy | 2.1.2 | Casos |
|---|---|---|---|
| Sin puntos de orden pequeño ni mixto | válida | válida | 3 168 |
| Con punto raro, y la torsión se anula | válida | válida | 1 619 |
| Solo cuadra con el cofactor, o A o R de orden pequeño | rechazada | válida | 15 204 |
| Aceptada hoy y rechazada antes | | | **0** |

- **Vectores publicados:** los 210 de Wycheproof y los 12 de `ed25519-speccheck`. Rust coincide con todos los «valid» e «invalid» de Wycheproof. En los 21 «acceptable», con clave mixta, acepta igual que Bouncy Castle. En `speccheck` solo difieren tres (2, 4 y 5), y en los tres Rust es más estricto. Los descargué solo para esta comprobación; no están en el repositorio.
- **Los 209 casos de más:** son firmas fabricadas a mano, con una clave o un R con parte de orden pequeño.
  - La app no puede producirlos: la clave pública sale de multiplicar el punto base por un escalar derivado de la semilla, y R también es un múltiplo del punto base.
  - Hace falta otro programa y una clave hecha a propósito.

**2. La identidad**
- Las dos claves salen de la semilla de 32 bytes con HKDF-SHA256 sin sal y los dos `info` de siempre.
- 3 000 semillas al azar por ejecución, en cuatro ejecuciones, con mensajes de hasta 4 MB: claves, firma y huella iguales, y cada lado valida lo del otro.
- Copias: en la JVM, I-4 y el `String` de la entrada, como antes. En el montón nativo se borran al soltar. En la pila, I-3.

**3. Las asas**
- La número 65 da `OutOfMemoryError`. Al cerrar, se vuelven a poder abrir.
- Hice 2 400 rondas en 8 hilos: abrir, firmar y cerrar dos veces desde dos hilos. Cada firma terminó o dijo «La identidad está cerrada», y después cabían otra vez las 64.
- La app no puede perder ninguna: guardarla es lo último que hace el núcleo, y anotar el número, lo último del constructor. Tras el cierre, el número no se reutiliza.
- Un bloqueo de la bóveda no corta una operación en marcha: la identidad vive hasta que acaba su `.use`, igual que antes. Un descifrado de archivo la tiene abierta mientras dura.

**4. `unsafe`, JNI y la CI**
- Los cinco registros coinciden con `NucleoPk.kt` en tipos, orden y retorno.
- `anadir_bytes` lee bien desde cada desplazamiento: dos alteraciones suyas fueron cazadas.
- Miré el `unsafe` de `curve25519-dalek` 5.1.0, que quedaba para esta revisión:
  - fuera del código vectorial hay uno, un cambio de tipo entre tipos `repr(transparent)`, correcto;
  - en lo que leí del AVX2 son operaciones sobre valores y dos `transmute` entre tipos de 32 bytes, sin punteros ni índices de fuera, y se elige solo si la CPU lo tiene;
  - AVX-512 no se compila sin pedir esas instrucciones, como dice el informe.
- La opción `serial` de la CI es la correcta. Los 9 tests de `pk` pasan con el código normal, con `serial` de 64 y de 32 bits en x86_64, y en aarch64 y armv7 con qemu. Mi diferencial entero pasa también con `serial` de 32 bits.

**5. `ContactAddScreen`:** correcto.
- La huella llega dentro del mismo resultado que la tarjeta, así que no pueden mezclarse. `i.source == text` sigue impidiendo enseñar la anterior.
- Al girar se vuelve a calcular. Tras un bloqueo la pantalla sale de la composición y el resultado tardío se descarta.
- Un fallo al calcular la huella sale ahora como error de lectura; antes habría saltado en la composición.

**6. Textos y huella:** idénticos con semillas y claves de otros tamaños y con la identidad cerrada, salvo I-2. La huella coincide en todas las identidades.

## Alteraciones y suites
- 14 alteraciones: 9 cazadas, 4 sobreviven y 1 no compiló.
  - Sobreviven la reserva (B-1), los dos borrados (B-2) y escribir las públicas después de guardar la identidad. Esta última solo importaría si la JVM fallara justo entonces; el orden de hoy es el bueno.
- JVM, sin Gradle y con mi `.so`: 803 tests de `crypto`, `nucleo`, `redteam`, contactos y firmas. Fallaron 3 de `RedTeam20Recheck3Test`, porque faltaba una biblioteca de pruebas en mi lanzador; con ella pasan los 13 de esa clase.
- Rust: `clippy -D warnings` y `fmt`, limpios. Miri sobre `pk::identidad`: 2 tests, 95 s, sin avisos.
- **Tiempo de abrir una identidad,** que el autor no midió: 127 µs en la 2.1.2 y 135 µs hoy; solo la parte de Rust, 51 µs (x86_64, *release*). El trabajo doble de la transición no se nota.

## Lo no comprobado
- Gradle, lint, R8, el APK y los tests de `ui` (entre ellos `ScreenSourcesTest`), que no entran en `jvm-check`: había otro Gradle en marcha. El punto 5 está revisado leyendo.
- Nada en un móvil ni en un emulador de Android. La CI no se ha ejecutado.
- Ed25519ph solo con los vectores del autor y del RFC, no con mi generador: todavía no está en el puente. La 2.9 debe pasar por el mismo diferencial.
- No leí entero el código AVX2 ni su aritmética; la cubren los diferenciales.
- El tiempo constante no lo medí.

## Revisión experto-seguridad-cripto
- La regla es la de la DD-1: clave canónica, no de orden pequeño y `verify_strict` (`nucleo/src/pk/firma.rs`). Comprobada contra una predicción independiente.
- La separación por etiqueta se conserva, con su byte 0 (`PkFormat.kt:82`). Poner los datos antes que la etiqueta hace fallar 24 tests.
- X-Wing siempre con rechazo de lo no contributivo (`nucleo/src/pk/hpke.rs`). Quien use `XWing` a secas hace fallar `soloUnArchivoNombraHpke`.
- Sin primitivas ni crates nuevos.

## Revisión Ingeniero Móvil Senior
- MASVS-CRYPTO y CODE: conforme. No encontré ninguna llamada a la huella, a `verify` o a `openIdentity()` en el hilo principal.
- `close()` es idempotente y seguro entre hilos (`Identity.kt:97`).
- I-1 es el único camino nuevo a un cierre de la app, y no lo he podido alcanzar.

## Revisión Doctor Rust PhD
- `unsafe` de producción: solo los cinco registros (`nucleo/src/jni/pk.rs`), con su `SAFETY`. El del test lee memoria viva y Miri lo acepta.
- La tabla suelta fuera del cerrojo y libera el sitio después. `soltar` espera a la firma en curso.
- `identidad_nueva` guarda al final, así que un error no deja nada abierto.
- Pendiente: B-1.

## Textos para el Abogado Digital (revisión final)
Ningún texto visible cambia. Recordatorio para la 2.15: la línea de la DD-1 en el README y en las notas (I-5), y no afirmar que las claves privadas viven solo en Rust hasta que acabe la 2.12 (I-4).
