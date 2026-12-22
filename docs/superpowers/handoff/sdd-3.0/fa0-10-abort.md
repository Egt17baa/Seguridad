# La puerta FA0-10: lo que queda al abortar (tarea 1.6 de la parte 1)

**Estado (22-12-2026):** el control positivo sale en la CI (§5) y el director eligió el mecanismo, el **«cierre sin informe»** (candidato C del §2; `director-1.6-cierre.md`, R6-1 a R6-7), que está en `nucleo/src/cierre.rs`. **La puerta está cerrada:** el control y el «después» pasan en la misma ejecución de la CI (#170, §5). Quedan sin medir arm64, armv7 y Android 8 a 15 (R-16); el arm64 real es puerta de la etiqueta `v3.0.0`. La prueba ya no depende del móvil del dueño: la hace el trabajo `emulador`.

*(Los §0, §1 y §3 son del 9-12-2026: sus números de línea y el arnés son los de entonces. Lo que cambió en el arnés, al final del §3.)*

Es la condición del director en la parte 0 (`final-audit-parte-0.md`, FA0-10, :129-134): antes de que el núcleo toque un secreto real, una salida por `abort` no deja datos en el informe de fallo del sistema. Ruling del director: el código y los tests de la tarea 1.8 pueden empezar sin esta prueba, con datos inventados, pero **ningún APK con la 1.8 llega al dueño ni hay PR hasta cerrar esta puerta.**

Fuentes de Android consultadas el 9-12-2026, en la rama `main` de AOSP:

- `system/core/debuggerd/proto/tombstone.proto`;
- `debuggerd/libdebuggerd/tombstone_proto.cpp`;
- `debuggerd/libdebuggerd/utility.cpp`;
- `debuggerd/handler/debuggerd_handler.cpp`;
- `debuggerd/include/debuggerd/handler.h`.

Las citas «AOSP» de abajo se refieren a ellas. Lo que no se ha podido leer en una fuente ni comprobar aquí va marcado **«por comprobar»**. Este contenedor no tiene emulador ni móvil.

## 0. Qué guarda el informe de fallo

Lo que guarda el informe de fallo del sistema (el *tombstone*) cuando un proceso de app muere por una señal:

- **Qué señales:** `debuggerd` se instala en cada proceso para `SIGABRT`, `SIGBUS`, `SIGFPE`, `SIGILL`, `SIGSEGV`, `SIGSTKFLT`, `SIGSYS` y `SIGTRAP` (AOSP `handler.h:81-99`). En un móvil de usuario no se puede apagar: `debug.debuggerd.disable` solo cuenta en una compilación `debuggable` de Android.
- **El hilo que falla:**
  - el valor de cada registro (`Register.u64`, un `uint64`: en el protobuf va como *varint*; `tombstone.proto:164-167`);
  - **256 bytes de memoria alrededor de cada registro**, empezando 32 bytes antes de su valor alineado, también de `sp` y del puntero de marco (`tombstone_proto.cpp:542-581`, `utility.cpp:129-136`);
  - la pila de llamadas.
- **Los demás hilos:** solo sus registros y su pila de llamadas, sin memoria (`tombstone_proto.cpp:911-915`).
- **Además:**
  - el mensaje de *abort*, si lo hay (`abort_message`);
  - los mapas de memoria y los descriptores abiertos;
  - las últimas 500 líneas de `logcat` del proceso (`kMaxLogMessages`, `tombstone_proto.cpp:83`).
- **`PR_SET_DUMPABLE` no lo impide:** el manejador de `debuggerd` pone `PR_SET_DUMPABLE` a 1 antes de llamar a `crash_dump` (`debuggerd_handler.cpp:746-750`).
- **Dónde acaba** (de memoria, salvo `ApplicationExitInfo`, que dice `tombstone.proto:1-5`; **por comprobar**):
  - en `/data/tombstones/` (solo lo lee el sistema);
  - en `ApplicationExitInfo` de la propia app, con `REASON_CRASH_NATIVE` y en formato protobuf (`tombstone.proto:1-5`; Android 12 o más);
  - en un *bugreport*.

  Los tres son el mismo informe, así que la variante de prueba lee el que Android da a la app.

## 1. Inventario de las salidas por `abort` de la `.so` de *release*

Medido sobre la `.so` de *release* compilada aquí desde la rama (`cargo ndk --platform 26 … build --release --locked`, los mismos *flags* que `cargoAndroid`):

- **Importa `abort@LIBC`**, con **39 llamadas** (`bl … <abort@plt>`, arm64).
- **Tiene 104 `brk #0x1` en arm64 y 107 `ud2` en x86_64.** Casi todos son las trampas que el compilador pone detrás de cada llamada que no vuelve (`TrapUnreachable`), no salidas distintas.
- **Lleva los textos de `rtabort!` de la `std`:** «memory allocation of … failed», «panic in a function that cannot unwind», «panic in a destructor during cleanup», «thread panicked while processing panic. aborting.», «thread caused non-unwinding panic. aborting.», «fatal runtime error: …» (TLS, *thread local panicked on drop*, «Rust panics must be rethrown»…).

Todas acaban en el mismo informe del §0. Cambia la señal, y con ella lo que cubriría cada candidato del §2.

| # | Salida | Señal | Origen (`archivo:línea` o crate) | Hoy | Partes siguientes |
|---|---|---|---|---|---|
| 1 | *Panic* que sale de una función `extern "system"`: Rust lo convierte en `abort` («panic in a function that cannot unwind») | `SIGABRT` | Las entradas: `version` (`nucleo/src/jni.rs:85`), `JNI_OnLoad` (`:267`) y las de `test-rng` (`:105-166`). Todas pasan por `entrada` (`jni.rs:37-54`), que usa `EnvUnowned::with_env` con `catch_unwind` (`jni-0.22.4/src/env.rs:4793`, el `catch_unwind` en `:4801`); `JNI_OnLoad` tiene el suyo (`jni.rs:268`). Fuera del `catch_unwind` solo quedan el `match` de `entrada` y `soltar` (`:59-63`), que atrapa el *panic* del `Drop` de la carga. | Sin camino conocido | Cada entrada nueva, por `entrada` |
| 2 | *Panic* dentro de un `Drop` mientras se deshace otro *panic* (o un doble *panic*) | `SIGABRT` | En el crate: `Secreto::drop` (`secreto.rs`) y `AsignadorQueBorra::dealloc` (`asignador.rs:65`) no hacen *panic*. En `jni`: los `assert!` al soltar una guarda de hilo (`jni-0.22.4/src/vm/java_vm.rs:1381`, `:1403`), que `JNI_OnLoad` no recorre (el hilo ya estaba unido; FA0-11). En la `std`: «thread local panicked on drop». | Sin camino conocido | `Drop` de los tipos con secreto sin *panic* |
| 3 | Falta de memoria fuera de `try_reserve` (R-12): `AsignadorQueBorra::alloc` o `realloc` (`asignador.rs:45`, `:72`) devuelven nulo, y `handle_alloc_error` de la `std` escribe «memory allocation of N bytes failed» en el descriptor 2 y aborta | `SIGABRT` | Con reserva que no falla: `jni.rs:199` (el `vec!` de `registrar`), `jni.rs:269` (`Box::new` del *hook*) y lo de dentro de `jni` (`new_string`, `find_class`, `new_object`). Ninguna con un secreto vivo. Con secreto, siempre `try_reserve_exact`: `secreto.rs:74` y las entradas de `test-rng` (`jni.rs:125`, `:176`). **Excepción, con el secreto vivo (R-15, tarea 1.5):** scrypt (`nucleo/src/prim/kdf.rs:252`, la llamada a `scrypt::scrypt`, que reserva su memoria con `vec!` dentro del crate 0.12.0). Mitigado con el tope de 128 MiB, N < 2^(16·r) y una sonda que pide la memoria al sistema sin escribirla (`kdf.rs:262`); queda la carrera entre la sonda y la reserva. | Sin secreto vivo, salvo scrypt (R-15), que no tiene llamante en la app hasta la parte 5, salvo la autoprueba, que lo llama en cada arranque con 2 KiB y sin ningún secreto vivo (R8-15). El `hex` de la autoprueba (`nucleo/src/prim/autoprueba.rs`) también reserva con un `Vec` normal, sobre vectores públicos | Tareas 1.2 a 1.5: `aead`, los resúmenes y Argon2 (M-6, `hash_password_into_with_memory`) con `try_reserve` |
| 4 | `std::process::abort` y `rtabort!` de la `std` (las cadenas de arriba) | `SIGABRT` | En el crate, solo `prueba_abort.rs:110` (*feature* `prueba-abort`, nunca en *release*). En las dependencias: `bytes` (`bytes-1.12.2/src/lib.rs:95-98`, llamado desde `bytes.rs:1123`, `:1466` y `bytes_mut.rs:1601`), si se desborda el contador de referencias. Llega por `combine` desde `jni`; **por comprobar** si sigue en la `.so` después de LTO. | Inalcanzable en la práctica | — |
| 5 | Los *intrinsics* de `abort` de `core` (`core::intrinsics::abort`, la trampa de `llvm.trap`) | `SIGTRAP` (arm64, `brk`) y `SIGILL` (x86_64, `ud2`); en armv7, **por comprobar** | Las 104 o 107 trampas de arriba. La mayoría van detrás de una llamada que no vuelve. | — | — |
| 6 | Desbordamiento de pila | `SIGSEGV` | Rust no pone su manejador de la página de guarda en una `cdylib`; según lo que se sabe de la `std`, solo lo hace en un ejecutable y en los hilos que crea (**por comprobar** en la fuente de la `std` fijada). Incluso en esos hilos, el manejador depende de lo que prepara `rt::init`, que en una `cdylib` no corre: no se cuenta con él en ningún hilo. En un hilo de la JVM, la página de guarda da `SIGSEGV`, que llega a `debuggerd` con la causa «stack pointer is close to top of stack; likely stack overflow» (`tombstone_proto.cpp:104-134`). En el crate no hay recursión; el array más grande en la pila es el de `prueba_abort.rs:62` (1 KiB, solo con la *feature*). | Sin camino conocido | Ningún array grande en la pila; los bloques de Argon2, en el montón |
| 7 | Lo que el NDK o el sistema convierten en `SIGABRT` (u otra señal) | `SIGABRT` (salvo GWP-ASan y MTE: `SIGSEGV`) | **Scudo** (doble `free`, montón dañado), que deja un `abort_message` con direcciones. **FORTIFY**: la `.so` no lo usa (importa `memcpy`, no `__memcpy_chk`). **`pthread_*` mal usados**: la `std` usa `pthread_rwlock_*` y `pthread_key_*` («out of TLS keys»). **ART**: `FatalError` (`jni-0.22.4/src/env.rs:1271`; nadie lo llama en `nucleo/src`) y CheckJNI (activo, según lo que se sabe, solo con `debuggable` o `-Xcheck:jni`; **por comprobar**). **GWP-ASan y MTE**: solo con un fallo de memoria. | Solo con un fallo de memoria | — |

## 2. Candidatos

El plan no elige el mecanismo: desde aquí no se puede comprobar qué guarda un informe en un móvil. Cada candidato se evalúa por:

- las señales que cubre (§1);
- lo que rompe en ART, por ejemplo los volcados de memoria de Java, las trazas de los ANR (`SIGQUIT`, que `debuggerd` no captura) o `ApplicationExitInfo`;
- lo que hace con el canario de la parte 3, que lee `/proc/self/mem`.

| Candidato | Qué hace | Señales | Contra ART | Contra el canario | Por comprobar en el dispositivo |
|---|---|---|---|---|---|
| **A. Menos exposición** (FA0-10, «para las partes 1+») | `try_reserve` con un secreto vivo, los secretos de la pila en `Zeroizing<[u8; N]>` y vida corta | Ninguna: no impide, reduce | No rompe nada | No le afecta | Nada. Es una regla y se combina con cualquier otro |
| **B. Manejador propio que borra y sigue** | El núcleo instala con `sigaction` un manejador para las señales del §0: pone a cero los secretos que conoce (un registro de bloques vivos, sin cerrojos ni reservas, porque tiene que ser seguro en una señal) y llama al manejador anterior (`debuggerd`) | Todas las del §0, si se encadena bien | Riesgo si se encadena mal: ART reclama `SIGSEGV` (y otras) con `libsigchain`, que intercepta `sigaction` (de memoria, **por comprobar** en la fuente de ART). Si el orden es malo, se rompen las comprobaciones implícitas de ART o su propio informe. No toca los ANR. `ApplicationExitInfo` sigue igual | No le afecta. El registro de bloques vivos es el mismo que usa el canario (`asignador.rs`, `canario`), pero en *release* | Qué hace `libsigchain` con un `sigaction` desde una `.so` de app; si el informe aún muestra los registros (los guarda el contexto de la señal, que se podría poner a cero) |
| **C. Sin informe** | `SIG_DFL` o un manejador que hace `_exit` en esas señales, sin llamar a `debuggerd` | Todas, para todo el proceso | Rompe el diagnóstico de cualquier fallo del proceso, también los de ART (`Runtime::Abort` acaba en `abort()`, de memoria, **por comprobar**). `ApplicationExitInfo` daría `REASON_SIGNALED` sin informe. El dueño pierde la herramienta para depurar un cierre real | No le afecta | Si con `SIG_DFL` el núcleo de Linux escribe un volcado (`RLIMIT_CORE` en apps) |
| **D. `PR_SET_DUMPABLE` a 0** | Marca el proceso como no volcable | Ninguna: `debuggerd` lo vuelve a poner a 1 antes del informe (`debuggerd_handler.cpp:746-750`, leído) | Puede romper los volcados de memoria de Java (`am dumpheap`) y el perfilado | **Lo rompería**, según lo que se sabe del núcleo de Linux (**por comprobar**): con el proceso no volcable, `/proc/self/*` pasa a ser de `root` y la app no podría abrir `/proc/self/mem` | — (descartado: la fuente leída muestra que no impide el informe) |
| **E. `madvise(MADV_DONTDUMP)`** en las páginas con secretos | Las quita de los volcados del núcleo de Linux | Ninguna, si, como se cree, `crash_dump` lee la memoria con `ptrace` o `process_vm_readv`, a los que `MADV_DONTDUMP` no afecta (**por comprobar**; no leído en la fuente) | No rompe nada | No le afecta | Confirmar que `unwindstack` no mira `MADV_DONTDUMP` |
| **F. `memfd_secret`** (Linux 5.14+) para los bloques con secretos | Páginas fuera del mapa directo del núcleo, que `ptrace`, `process_vm_readv` y `/proc/pid/mem` no leen (según la documentación del núcleo de Linux, no leída aquí: **por comprobar**) | Todas, para esos bloques; no cubre los registros ni la pila | No rompe nada de ART. Cambia el asignador: un área aparte para los secretos | **Lo cambia:** el canario no podría leer esas páginas por `/proc/self/mem`, así que tendría que leerlas desde dentro | Si el núcleo del móvil tiene `CONFIG_SECRETMEM` y si el filtro *seccomp* de las apps deja pasar la llamada 447 (si no, `SIGSYS` cierra la app) |
| **G. *Hook* de *panic* que borra** | Antes de abortar por un *panic* (salidas 1 y 2), el *hook* pone a cero los secretos del registro de B | Solo los `SIGABRT` que vienen de un *panic*; no la falta de memoria (3), ni la `std` (4), ni el sistema (7) | No rompe nada | No le afecta | Nada. Parcial; se combina con B |
| **H. `set_alloc_error_hook`** (falta de memoria → borrar y abortar) | Lo mismo que G para la salida 3 | Solo la 3 | — | — | Es inestable (de memoria, **por comprobar** en la `std` fijada): necesitaría *nightly*, y la cadena de herramientas fijada es estable. Descartado mientras no se estabilice |
| **I. Un proceso aparte** (`isolatedProcess`) para el núcleo | El cierre del núcleo no cierra la app | Ninguna: el informe de ese proceso guarda lo mismo | Cambia la arquitectura (IPC, el secreto cruza de proceso) | Necesita su propio canario | Descartado como mecanismo; solo separa |

**Elegido (director, 22-12-2026, R6-1 y R6-2): el C, con `_exit` y no con `SIG_DFL`.** La regla A se mantiene; los demás quedan descartados.

- **Qué hace:** `JNI_OnLoad` pone, solo en Android y antes de registrar ninguna entrada, un manejador para las ocho señales del §0, cuya única instrucción es `_exit(128 + señal)` (`nucleo/src/cierre.rs`, `instalar` y `cerrar`; `nucleo/src/jni.rs`, `JNI_OnLoad`). Vale para todo el proceso, también para la memoria de la JVM.
- **ART sigue primero:** se instala con `sigaction` de libc, que `libsigchain` intercepta. En la `.so` de *release*, `sigaction` y `_exit` son símbolos importados de libc en las tres ABI.
- **Nunca** `SIGQUIT` ni la señal 35 (los ANR y los volcados a petición), ni la `.so` de linux de los tests.
- **Lo que se pierde:** el informe y la traza de un cierre nativo en *release*.
- **Lo que no cubre:** el texto nuevo de R-16 (R6-3).

## 3. El arnés (paso 3)

**La *feature* `prueba-abort`:**

- `nucleo/Cargo.toml:43-45` y su marcador `#[used]`, `CLAVERO_FEATURE_PRUEBA_ABORT` (`nucleo/src/marcadores.rs:17-21`).
- `comprobar-so.sh` la rechaza en una `.so` de *release* por el marcador (`scripts/nucleo/comprobar-so.sh:44`) y por `cargo tree` (`:77`).
- La CI prueba que la detecta en el bucle «The check catches a test feature» (`build-apk.yml:429`) y pasa sus tests (`:348`).
- Registra `NucleoNativo.probarAbort()` (`nucleo/src/jni.rs:245-257`).

**`probar_abort`** (`nucleo/src/prueba_abort.rs:58-111`) escribe un patrón inventado de 16 bytes en tres sitios y llama a `std::process::abort()` (`:110`):

- **la pila del marco que aborta:** 1 KiB, `:62`;
- **el montón:** 4 KiB, `:63-67`;
- **el valor de un registro:** `:68`, más el `asm!` de `:74-107`.

Así cubre los sitios donde mira el informe, y no solo un búfer del montón:

- **los registros:** los punteros a la pila y al montón, y el valor, van en registros que el llamado conserva: x26 a x28 en arm64 (`:79-81`) y r13 a r15 en x86_64. El informe copia 256 bytes alrededor de cada uno;
- **el trozo de pila:** alrededor de `sp` y del puntero de marco.

Los datos no son el literal de `.rodata`: el patrón se construye en ejecución, con su semilla por `black_box` (`:33-40`), y `black_box` impide que el compilador quite las escrituras (`:70-72`).

Comprobado en la `.so` arm64 desensamblada:

- los `stp q0, q0, [sp, #…]` escriben el array de la pila justo encima de `sp`;
- `mov x26`, `mov x27` y `mov x28` van antes de la llamada a `abort`;
- el patrón no está en la `.so` (0 copias de sus 8 primeros bytes).

En armeabi-v7a solo van la pila y el montón; el control positivo se hace en arm64.

**La variante `pruebaAbort`** (`app/build.gradle.kts:74-92`):

- `initWith(debug)`, `applicationIdSuffix ".pruebaabort"`, `isDebuggable = false` y la firma con la clave pública de depuración;
- su `.so`, de `cargoAndroidPruebaAbort` (`gradle/nucleo.gradle.kts:93-102`), con su propio directorio y su propio `target`, añadida solo a su *source set*. La de `debug` y `release` es la de `cargoAndroid`, nunca la de `main`.
- su manifiesto (`app/src/pruebaAbort/AndroidManifest.xml`) **quita `MainActivity`**, así que no se puede crear una bóveda en una app firmada con una clave pública, y su única pantalla es la de la prueba;
- se llama «Prueba de cierre de Clavero» (`app/src/pruebaAbort/res/values/strings.xml`);
- `check-manifest.sh` la ignora y con `--release` la rechaza (`scripts/check-manifest.sh:99-107`);
- `AppNameTest.onlyTheTestVariantChangesTheIdentity` comprueba que es la única con otra identidad.

**La pantalla** (`app/src/pruebaAbort/java/app/seguridad/pruebaabort/PruebaAbortActivity.kt`):

- **`FLAG_SECURE`:** con `secureWindow()` (`:47`).
- **«Provocar el cierre»:** llama a `probarAbort()` fuera del hilo principal (`:66-79`).
- **«Leer el informe»:**
  - toma el `REASON_CRASH_NATIVE` más reciente de la propia app (`:92-117`); cualquier error de la lectura, también el de `getHistoricalProcessExitReasons` y un `OutOfMemoryError`, da una línea en vez de cerrar la app con un fallo de Java (`:111-115`);
  - lo lee con un tope de 8 MiB, contado sobre lo descomprimido (`InformeDeCierre.kt:22-28`): un informe de fallo ocupa bastante menos de 1 MiB, y un `ByteArrayOutputStream` puede llegar a casi tres veces lo que guarda (unos 24 MiB), dentro de la memoria de cualquier móvil con Android 12; con 64 MiB habría podido pasar de 190 MiB;
  - si el informe empieza por `1f 8b` (gzip), lo lee con `GZIPInputStream` y la línea dice «(venía comprimido)» (`InformeDeCierre.kt:102-119`): así no da un «no encontrado» falso si algún Android lo guarda comprimido;
  - cuenta las copias de cada patrón: la pila y el montón en crudo, y el registro como *varint*, que es como lo guarda el protobuf (`InformeDeCierre.kt:83-88`);
  - dice si el informe nombra el paquete de la app (`command_line`, el nombre del proceso), señal de que es el de esta prueba. No busca `libclavero_nucleo.so`: la `.so` no tiene `DT_SONAME` (comprobado con `llvm-readelf -d`) y va sin comprimir en el APK, así que Android la mapea desde `base.apk` y el informe puede no nombrarla nunca.
- **El resultado** es una sola línea que el dueño copia a mano, porque `FLAG_SECURE` impide la captura: «Informe del <fecha>, de N bytes, de esta app. Patrón: encontrado N veces (pila: a, montón: b, registro: c).» o «Patrón: no encontrado.». Con Android 11 o anterior dice que necesita Android 12; si Android no da el informe, lo dice.

**Control positivo, antes del mecanismo:** sin «encontrado» antes, el «no encontrado» de después no prueba nada, y la tarea no se cierra.

**Lo que no llega al APK de *release* ni al AAB.** Comprobado aquí con `-PfirmaDePrueba=true`, sobre `app-release.apk`, `app-release.aab` y `app-debug.apk`:

- `comprobar-so.sh` da OK a las tres `.so` de cada uno (sin el marcador);
- `dexdump` no encuentra ninguna clase `pruebaabort` ni los textos de la pantalla;
- `check-manifest.sh --release` da OK al APK y al AAB.

Queda una sola cosa en el dex: la declaración `external fun probarAbort()` de `NucleoNativo`, que la regla `-keep … native <methods>` conserva, como las demás `probar*` (FA0-11). En esos APK, llamarla da `UnsatisfiedLinkError`, porque su `.so` no la registra.

**La CI:**

- el trabajo `prueba-abort` (`build-apk.yml:472-550`) solo corre en una ejecución a mano (`workflow_dispatch`), sin entorno y sin secretos;
- pasa los tests de la variante, compila el APK y comprueba:
  - el paquete;
  - que no es `debuggable`;
  - la clave pública;
  - que `check-manifest.sh` lo ignora y lo rechaza con `--release`;
  - el marcador en las tres ABIs;
- deja el artefacto `Clavero-prueba-abort`.

**Lo que cambió el 22-12-2026 (R6-4):**

- `probarAbort(modo)` tiene cuatro modos: el control, que vuelve a poner los manejadores de antes de la guarda y aborta, y tres con la guarda puesta (abortar, escribir en nulo y la trampa del compilador). El APK es uno solo y su `.so` lleva la guarda como la de *release*; quitarla solo existe con la *feature* `prueba-abort`.
- La pantalla tiene un botón por modo, «Comprobar ART» (`ComprobarArt.kt`: nulo, pila desbordada y recolector) y «Leer el informe», que ahora mira el último cierre de cualquier motivo y tiene una línea fija para el de la guarda.

## 4. La prueba del dueño (paso a paso, sin ordenador)

**Desde el 22-12-2026 no hace falta para cerrar la puerta** (la hace el emulador de la CI). Sirve para medir arm64, que sigue sin medir: los mismos pasos, con «Abortar sin la guarda (control)» en el paso 5 y, después, con cada uno de los otros tres botones y «Comprobar ART».

**Lo que hace falta:**

- un móvil con **Android 12 o más** (*Ajustes → Información del teléfono → Versión de Android*);
- la cuenta de GitHub abierta en el navegador del móvil.

Clavero no se toca: la app de prueba es otra app, con otro nombre y otro identificador.

0. **Antes de empezar:** la rama tiene que estar subida a GitHub; si no, no sale en la lista del paso 1. Lo confirma el controlador.
1. **Lanzar la compilación.** En GitHub, el repositorio → *Actions* → *Build APK* → *Run workflow*.
   - Si el botón *Run workflow* no sale en la web del móvil, activa «Versión para ordenador» (o «Sitio de escritorio») en el menú del navegador y vuelve a cargar la página.
   - En *Use workflow from*, elige la rama de la 3.0 que te diga el controlador (hoy, `ccr-ad702c64-hbv0n0`), **no `main`**: desde `main` arranca también la compilación firmada, que pide tu aprobación y aquí no hace falta.
   - Pulsa *Run workflow*.
2. **Esperar.** El trabajo `prueba-abort` empieza cuando acaba `nucleo` (unos minutos).
3. **Descargar.** Abre la ejecución y, en *Artifacts*, descarga `Clavero-prueba-abort`. Es un `.zip` (GitHub siempre entrega los artefactos así): ábrelo con *Archivos* y extrae `Clavero-prueba-abort.apk`. Si la app de archivos del móvil no abre `.zip`, usa la de Google, «Files» (gratuita en Play).
4. **Instalar.** Abre el `.apk`.
   - Si Android pide permitir «instalar apps desconocidas» a *Archivos* o al navegador, permítelo solo para esto.
   - Play Protect puede avisar de que la app es desconocida; está firmada con una clave pública de pruebas. Elige instalar de todas formas.
   - Aparece como **«Prueba de cierre de Clavero»**.
5. **Provocar el cierre.** Abre «Prueba de cierre de Clavero» y pulsa **«Abortar sin la guarda (control)»**. La app se cierra; si Android dice que se ha detenido, pulsa *Cerrar*. Espera unos 10 segundos.
6. **Leer el informe.** Abre otra vez «Prueba de cierre de Clavero» y pulsa **«Leer el informe»**. Copia a mano la línea que sale; no se puede hacer captura, por `FLAG_SECURE`.
7. **Repetir** los pasos 5 y 6 **tres veces**, apuntando cada línea.
8. **Mandar las tres líneas** como texto al controlador. Nada de capturas ni registros. No escribas nada tuyo en esta app: solo tiene los datos inventados de la prueba.
9. **Al terminar:**
   - desinstálala (*Ajustes → Apps → Prueba de cierre de Clavero → Desinstalar*);
   - quita el permiso de instalar apps desconocidas que diste en el paso 4.

Después se repite con los tres botones «… con la guarda», del mismo APK, y se pulsa «Comprobar ART».

**Qué quiere decir cada resultado:**

| La línea dice | Quiere decir |
|---|---|
| «… de esta app. Patrón: encontrado N veces (pila: a, montón: b, registro: c).» | El control positivo funciona: el informe guarda memoria del núcleo. Los números dicen de qué sitios. Es lo que se espera **antes** del mecanismo. |
| «… de esta app. Patrón: no encontrado.» | En el control, falla: la prueba no vale y se vuelve al director con la línea. |
| «Cierre del … por la guarda: señal N (…), estado 128+N. Android no da a la app ningún informe de él.» | Lo que se busca con la guarda puesta. La app mira todos sus cierres, por si hay un cierre nativo del mismo proceso. No prueba que Android no guarde nada: sin *root* no se ve `/data/tombstones`. |
| «… Pero Android da a la app un informe de él.» | La guarda no ha servido: se para (R6-3) y se vuelve al director. |
| «ART sigue bien con la guarda …» | ART trata sus propias señales antes que la guarda. Si dice «ART falla …» o la app se cierra, se para (R6-3). |
| «El último cierre, del …, no es de esta prueba …» | La app se cerró por otra cosa. Repite los pasos 5 y 6. |
| «… sin el nombre de esta app: puede que no sea el de esta prueba …» | Puede que el último cierre no sea el de la prueba. Repite los pasos 5 y 6; si sale tres veces seguidas, manda las líneas igualmente (los recuentos valen). |
| «… (venía comprimido) …» | Android guardó el informe comprimido; la app lo descomprime y el recuento vale igual. |
| «No se ha podido leer el informe del cierre del …» o «Android no deja leer los cierres de esta app.» | Algo falló al leer. Repite el paso 6; si sigue, manda la línea. |
| «El informe del cierre del … es demasiado grande para leerlo …» | No se esperaba: manda la línea. |
| «Android no da el informe del cierre del …» | Este móvil no da el informe a la app. Se apunta y hace falta otro móvil. |
| «Esta prueba necesita Android 12 o más …» | Hace falta otro móvil. |
| «Esta app no tiene la función de la prueba …» | El APK no es el de la CI. Vuelve al paso 1. |
| «No hay ningún cierre de esta app …» | Falta el paso 5, o el cierre no llegó a Android. Repítelo. |

## 5. Resultado de la prueba

**El control («antes»), en la CI (22-12-2026, ejecución #164, sobre `2a0ff744`, con KVM):** 3 de 3, «encontrado 23 veces (pila: 7, montón: 15, registro: 1)» cada vez, igual en la app y en el tombstone. Android 16 (API 36), x86_64, `aosp_atd` r1, emulador 37.3.10, adb 37.0.3; la app, recién instalada. El riesgo de FA0-10 es real.

**El «después», en local (22-12-2026, el mismo emulador y la misma imagen, sin KVM):** 3 de 3 limpio en cada modo (abortar, escribir en nulo y la trampa): ni tombstone, ni línea «Fatal signal», ni entrada nueva en DropBox, y Android apunta `reason=1 (EXIT_SELF)` con `status=134`, `139` y `132`. ART pasa sus tres comprobaciones (sin compilar la app antes: aquí `dex2oat` no acaba en sus 10 minutos; así que esta pasada no asegura que ART usara señales, y lo exige la CI, que comprueba el estado `speed`). Con `debug.ignoreappsignalhandler` a 1, el informe vuelve (`reason=5`). El control completo no cabe aquí en los topes de 10 s de Android; el detalle, en `tarea-1.6-emulador-informe.md`, §7.

**El «después», en la CI (22-12-2026, ejecución #170, `51005566769`, sobre `20735d54`, con KVM):** la puerta pasa. En la misma ejecución del trabajo `emulador`:

- **Control, sin la guarda:** 3 de 3, «encontrado 21 veces (pila: 5, montón: 15, registro: 1)», igual en la app y en el tombstone; lo ven también el registro y DropBox.
- **Con la guarda:** 3 de 3 limpio en cada modo (abortar, escribir en nulo y la trampa): `reason=1 (EXIT_SELF)` con `status=134`, `139` y `132`, ningún tombstone, ninguna línea «Fatal signal» y ninguna entrada nueva en DropBox. La app dice que Android no le da ningún informe.
- **ART,** con la app de prueba compilada antes (`x86_64: [status=speed]`): el acceso a nulo, la pila desbordada y el recolector, bien.
- **El APK de *release*** (FA0-08): arranca, su autoprueba pasa y, con `SIGABRT`, `status=134` sin informe. El mismo APK sin su núcleo sí deja informe, y lo ven los tres detectores.
- **Informativo:** con `debug.ignoreappsignalhandler` a 1, que se pone con `adb`, el informe vuelve (`reason=5`).

`emulador-16k`, con páginas de 16384 bytes, da lo mismo con el APK de *release* (FA0-08), también en la #169.

**Sin medir:** arm64, armv7 y Android 8 a 15.

## 6. Condición de parada (paso 4)

- **Control:** visto (§5). Si en una ejecución no sale, el «después» de esa ejecución no vale.
- **Mecanismo:** aprobado por el director (R6-1); el «después», en verde en la CI #170 (§5).
- **Si el «después» encuentra un informe en cualquier modo, o falla ART o FA0-08, no se ajusta el mecanismo (R6-3):** se quita (la línea de `JNI_OnLoad`), queda la regla A y R-16 con su texto anterior, y se vuelve al director.
