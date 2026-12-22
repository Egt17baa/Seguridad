# El director: FA0-10 (el cierre sin informe), el emulador y el cierre de la parte 1 con un solo PR

**Fecha:** 22-12-2026. **Rama:** `ccr-ad702c64-hbv0n0`, punta `2a0ff744`. Solo lectura: no he cambiado, confirmado ni subido nada.

Formato: «Ruling: qué — por qué — coste si es un error». Los Rulings son R6-1 a R6-13.

## 0. Resumen

| Id | Asunto | Decisión |
|---|---|---|
| R6-1 | Mecanismo de FA0-10 | Sí, el mínimo: el núcleo cierra el proceso sin informe ante las ocho señales de `debuggerd` |
| R6-2 | Lo descartado | B, `SIG_DFL`, D, E, F, G, H, I y el alcance parcial |
| R6-3 | Si el «después» no sale | Sin mecanismo: regla A y riesgo R-16 |
| R6-4 | Encargo del «después» | §3: un solo APK con dos modos |
| R6-5 | Si la CI con KVM sale distinta | §2.4 |
| R6-6 | Imagen | `aosp_atd` se queda para FA0-10 y FA0-08 |
| R6-7 | 16 KB | Sí, en un trabajo aparte; no bloquea si la imagen no arranca |
| R6-8 | R8-18 y R-22 | Ahora no: primera tarea de la parte P y puerta del cierre de la parte 2 |
| R6-9 | Gboard y copiar y cortar | Pasan al PR final, sobre el campo propio; riesgo R-24 |
| R6-10 | Un solo PR | Confirmo el Ruling del controlador, con seis correcciones |
| R6-11 | La 1.10 | Pasa a ser «Cierre de la parte 1», sin PR |
| R6-12 | Por parte y al final | Tabla de §6.3 |
| R6-13 | Orden | Vale RP-27: P en paralelo y 0 bis; después 2 → 3 → 4 → 4 bis → E → 5 → 6 → 7 |

## 1. Lo leído y lo comprobado

- **Leído:** lo que pedía el encargo: `CLAUDE.md`, las tareas 1.6 y 1.10 del plan, `fa0-10-abort.md`, `tarea-1.6-emulador-informe.md`, R-D y R-F de la auditoría, `director-1.8.md`, `director-1.7-y-plan.md` §E, `tarea-1.8bis-revision.md`, el final de `progress.md`, `nucleo/src/{prueba_abort,asignador,jni,lib}.rs`, `app/src/pruebaAbort`, `scripts/emulador/` y el trabajo `emulador` de la CI.
- **Leído hoy en AOSP, rama `main`** (no es por fuerza lo que lleva cada versión de Android):
  - `debuggerd_handler.cpp:746-750`: `debuggerd` pone `PR_SET_DUMPABLE` a 1 antes del informe.
  - `sigchain.cc:430-545`: van primero los manejadores de ART, después `android_handle_signal` (GWP-ASan y MTE recuperables) y al final el de la app.
  - `sigchain.cc:528-541`: con `SIG_DFL` escribe la pila en el registro y deja que el fallo se repita.
  - `sigchain.cc:552-554`: con el modo de depuración activo, `sigaction` no hace nada y devuelve 0.
  - `fault_handler.cc:122-125`: ART reclama `SIGSEGV` y `SIGBUS`.
  - `runtime.cc:1909-1921`: comprobaciones implícitas de nulo y de pila en x86_64 y arm64; en arm64, además, las de suspensión.
  - `ProcessList.java:1989-1991`: la propiedad `debug.ignoreappsignalhandler`.
  - `BootReceiver.java:89-92` y `NativeTombstoneManager.java:585-604`: cada tombstone se copia a DropBox.
  - `abort.cpp` de bionic.
- **No he ejecutado nada:** ni suites, ni emulador, ni CI. Lo que afirmo de Android sin haberlo leído ni medido va marcado «por comprobar».

## 2. FA0-10: el mecanismo

### 2.1 Quién lee un informe de cierre

- **La propia app:** `ApplicationExitInfo`, Android 12 o más. No es una exposición nueva, pero es una copia en disco de memoria que la app solo tenía en RAM.
- **El sistema y quien tenga root:** `/data/tombstones` y sus copias en DropBox, con las etiquetas `SYSTEM_TOMBSTONE` y `SYSTEM_TOMBSTONE_PROTO_WITH_HEADERS` (leído). De memoria, por comprobar: qué apps con privilegios las leen en un móvil con servicios de Google, y si salen del móvil con «Uso y diagnóstico» activado.
- **Quien reciba un informe de errores** que comparta el usuario (por comprobar que incluye los tombstones).
- **Dónde queda:** fuera de la zona privada de la app. Por comprobar: con qué clave se cifra en reposo y si sobrevive a la desinstalación.

### 2.2 Proporción

- No hay ningún camino conocido que aborte con un secreto vivo (`fa0-10-abort.md:39-47`).
- La exposición no nace con Rust. Cualquier cierre nativo de la 1.0 a la 2.1.x ya copiaba 256 bytes alrededor de cada registro del hilo que fallaba, memoria de la JVM incluida. Esto es deducido de la fuente, no medido.
- Por eso **no merece la pena un mecanismo complejo**: ni borrar y encadenar, ni memoria aparte, ni otro proceso.
- **Sí merece la pena el mínimo.** Son unas 40 líneas sin estado. Es el equivalente en Android a desactivar los volcados de memoria, práctica habitual en los gestores de contraseñas de escritorio. Se mide con el arnés que ya existe y se quita con una línea. Cubre también la memoria de la JVM, que hoy nadie cubre.
- Si su prueba falla, no se pelea: R6-3.

### 2.3 Las opciones

| Opción | Qué cubre | Qué rompe | Decisión |
|---|---|---|---|
| A. Ninguna reserva que aborte con un secreto vivo | Reduce; no impide el informe de un fallo ajeno (fila 7 del inventario, pila, trampas) | Nada | Se mantiene (R-D, punto 3) |
| B. Manejador que borra y encadena con `debuggerd` | Para servir tiene que borrar la pila y los registros, y entonces `debuggerd` ya no puede reconstruir la pila de llamadas | Lo mismo que C, más un registro de bloques seguro en una señal dentro de la `.so` de *release*; su cobertura no se puede demostrar | Descartada |
| C. Manejador que cierra sin informe | Las ocho señales de `debuggerd`, todo el proceso | El tombstone y la pila de llamadas de un cierre nativo; los cierres nativos en Play vitals; el diálogo «se ha detenido» (por comprobar) | **Elegida** |
| C con `SIG_DFL` | Lo mismo | Sigchain escribe la pila en el registro y el fallo se repite sin manejador; el núcleo de Linux podría volcar (por comprobar) | Descartada |
| D. `PR_SET_DUMPABLE` a 0 | Nada: `debuggerd` lo vuelve a poner a 1 (leído) | `/proc/self/mem` del canario de la parte 3 (por comprobar) | Descartada |
| E y F. `MADV_DONTDUMP`, `memfd_secret` | Ni la pila ni los registros | F puede cerrar la app con `SIGSYS` (por comprobar) | Descartadas |
| G y H. *Hooks* de *panic* y de falta de memoria | Solo parte de los `SIGABRT`; H no es estable | — | Descartadas |
| I. Otro proceso | Nada | La arquitectura | Descartada |
| No hacer nada | — | — | Es la salida de R6-3 |

Lo que C no toca:

- **Los ANR:** van por `SIGQUIT` y por la señal 35, que no se instalan.
- **La depuración:** un depurador ve las señales antes que cualquier manejador.
- **Las comprobaciones implícitas de ART** (nulo, pila, suspensión) y su recolector, que usa `SIGBUS`: sigchain llama primero a ART (leído). Esto solo vale si se instala con la función `sigaction` de libc; con la llamada al sistema directa se rompería.

### 2.4 Decisiones

**R6-1.** Ruling: el núcleo instala en `JNI_OnLoad`, solo en Android, un manejador para `SIGABRT`, `SIGBUS`, `SIGFPE`, `SIGILL`, `SIGSEGV`, `SIGSTKFLT`, `SIGSYS` y `SIGTRAP`. Su única instrucción es `_exit(128 + señal)`. Se llama **«cierre sin informe»**, es para todo el proceso y está siempre puesto. La regla A sigue.
- **Por qué siempre:** hay secretos en la JVM desde que se escribe la maestra, y desde la parte 3 el núcleo guardará la bóveda. «Solo dentro del núcleo» acabaría siendo «siempre», con un estado más que mantener.
- **Por qué `_exit` y no reenviar la señal:**
  - no pasa por el volcado del núcleo de Linux;
  - no repite el fallo, así que sigchain no escribe la pila;
  - deja en `ApplicationExitInfo` una marca que solo puede venir de aquí (salida propia con estado 128+N; por comprobar en el emulador). Eso lo distingue de un `debuggerd` lento, que dejaba `reason=2`.
- **Coste si es un error:**
  - Si rompe ART en algo no medido (arm64, Android 8 a 15), la app se cierra al arrancar o al poco. Se ve en la primera prueba en arm64, que es puerta de la etiqueta. Se quita con una línea y no pierde datos, porque los guardados ya son atómicos.
  - Si resulta innecesario, se pierden los informes de cierres nativos en *release*. Quien depura los recupera con `adb shell setprop debug.ignoreappsignalhandler 1` (por comprobar).

**R6-2.** Ruling: quedan descartadas B, `SIG_DFL`, D, E, F, G, H, I y el alcance parcial — motivos en la tabla — coste si es un error: ninguno; no cierran nada que C no cierre.

**R6-3.** Ruling: si el «después» de R6-4 encuentra un informe en cualquier modo, o falla la prueba de ART o FA0-08, **no se ajusta el mecanismo**. Se vuelve al director. La salida por defecto es no instalar nada, mantener A y dejar R-16 con su texto actual — R-D, punto 2: un manejador sin probar es peor que el riesgo — coste si es un error: el de R-D.

R-16 cambia si el «después» pasa. Texto para la lista de riesgos (interno):

> «Ante un fallo nativo, Clavero cierra el proceso antes de que Android escriba su informe de cierre. Medido en un emulador (Android 16, x86_64). Sin medir: arm64, armv7 y Android 8 a 15. No lo cubre: un informe de GWP-ASan o de MTE en modo recuperable, que Android escribe antes de avisar a la app; un móvil con `debug.ignoreappsignalhandler` puesto por `adb`; un fallo anterior a la carga del núcleo; quien tenga root.»

No se toca `android:gwpAsanMode` ni el manifiesto: ese residuo exige un fallo de memoria real en un proceso muestreado.

**R6-5.** Ruling sobre la ejecución de la CI con KVM, de la que esta decisión no depende:
- **Control «encontrado» con otros recuentos:** no cambia nada.
- **Control «no encontrado», o sin tombstone:** el script no se afloja. El mecanismo se implementa igual, porque lo justifican la fuente y el 3 de 3 local. R-16 queda como «medido solo en local» hasta una ejecución en verde.
- **El *runner* no arranca el emulador:** vale como evidencia el control y el «después» en una misma ejecución local, apuntada como local. El trabajo de la CI pasa a la parte P.

— porque el control solo prueba el instrumento — coste si es un error: cerrar la parte 1 con evidencia de emulación por software.

## 3. El encargo del «después» (R6-4)

**Un solo APK, con dos modos, en la misma ejecución.** El de `pruebaAbort` lleva el cierre sin informe, como el de *release*. Además lleva, solo con la *feature* `prueba-abort`, una entrada que restaura los manejadores anteriores antes de abortar: ese es el control. No hay segundo APK ni otra variante de Gradle. El binario del control y el del «después» es el mismo, y la `.so` de *release* no puede llevar el interruptor, porque `comprobar-so.sh` ya rechaza esa *feature*.

**Archivos:**
- **Crear** `nucleo/src/cierre.rs`:
  - `instalar()` usa `libc::sigaction` con `SA_SIGINFO | SA_ONSTACK` y la máscara llena. Nunca `syscall`. Nunca `SIGQUIT` ni la señal 35.
  - El manejador es `extern "C"` y solo llama a `_exit`: sin reservas, sin TLS, sin cerrojos.
  - Las acciones anteriores se guardan solo con `prueba-abort`.
- **Modificar en el núcleo:**
  - `nucleo/src/lib.rs`: el módulo.
  - `nucleo/src/jni.rs:779-796`: la llamada va antes de `registrar`, bajo `#[cfg(target_os = "android")]`. **Nunca en la `.so` de linux de los tests de la JVM:** de memoria, la JVM de escritorio usa `SIGSEGV` y no tiene sigchain.
  - `nucleo/src/prueba_abort.rs`: los modos control, abort, escritura en nulo y trampa, todos con los patrones puestos.
  - `nucleo/Cargo.toml`: `libc` como dependencia directa, la 0.2.191 que ya está en `Cargo.lock:422` y en `NOTICE:121`. Ningún crate nuevo.
- **Modificar en la app y el arnés:**
  - `NucleoNativo.kt`: la firma del arnés.
  - `PruebaAbortActivity.kt` e `InformeDeCierre.kt`: un botón por modo, «Comprobar ART» y «Leer el informe».
  - «Leer el informe» hoy solo mira `REASON_CRASH_NATIVE` (`:105`). Tiene que leer el cierre más reciente de cualquier motivo y dar una línea fija para el cierre por la guarda: la señal, y que no hay traza.
- **Modificar en los scripts y la CI:** `scripts/emulador/{fa0-10.sh,fa0-08.sh,emulador.py,comun.sh}`, `build-apk.yml` (el tope del paso, de 15 a 25 min) y `WorkflowHardeningTest`.
- **Documentos:** `fa0-10-abort.md` §2, §4, §5 y §6.

**Tests:**
- **Rust**, sin Miri, en dev y *release*. Un test que se lanza a sí mismo como proceso hijo:
  - con la guarda, `abort` sale con el código 134 y una escritura en nulo con el 139, sin señal;
  - sin la guarda, muere por la señal.
- **JVM:**
  - `InformeDeCierreTest` con las líneas nuevas;
  - un test de fuente: `JNI_OnLoad` instala bajo `cfg(target_os = "android")` y antes de `registrar`;
  - `emulatorScripts` al día.
- **Emulador, `fa0-10.sh`.** El orden es control ×3 y después cada modo con guarda ×3.
  - **Control:** como hoy. Además tienen que saltar los detectores del «después»: la línea «Fatal signal» de ese PID en `logcat` y una entrada nueva en DropBox. Un detector que no salta en el control invalida la ejecución.
  - **«Después»**, tras esperar 20 s fijos:
    - el cierre de ese PID tiene la marca de la guarda (salida propia y estado 128+N);
    - `/data/tombstones` está vacío;
    - no hay «Fatal signal» de ese PID;
    - no hay entrada nueva en DropBox;
    - la línea de la app dice lo mismo.
  - Al registro van solo textos fijos y recuentos, nunca `logcat`.
- **Emulador, «Comprobar ART».** Antes, `cmd package compile -m speed -f`. Después:
  - un acceso a nulo sin comprobación explícita da `NullPointerException`;
  - una recursión da `StackOverflowError`;
  - varias recolecciones con hilos leyendo pasan sin fallo.
- **Emulador, `fa0-08.sh`** con el APK de *release*:
  - todo lo de hoy;
  - `kill -ABRT` como root: marca de la guarda, ningún tombstone;
  - la app vuelve a abrir sin bucle.
- **Informativo, no falla el trabajo:** con `debug.ignoreappsignalhandler=1`, si el informe vuelve.

**Criterio de aceptación:**
1. Núcleo: fmt, clippy pedantic, tests (dev, *release*, *features*) y `cargo deny`. App y `jvm-check`: 0 fallos. `checkCrateLicenses` pasa.
2. CI a mano sobre un mismo commit, en verde: `build`, `jvm-check`, `nucleo`, `prueba-abort` y `emulador`.
3. En `emulador`: control 3 de 3 con los dos recuentos iguales; cada modo 3 de 3 sin informe; ART bien; FA0-08 con su cierre por señal.
4. El informe da las líneas exactas de `ApplicationExitInfo`, las versiones del emulador y de la imagen, y cada «por comprobar» de este documento resuelto con sí o no.
5. Ningún texto visible, ningún cambio de manifiesto, ningún crate nuevo.

**Parada:** cualquier fallo del punto 3 va a R6-3.

**Commits:** el núcleo; el arnés; los scripts y la CI; el informe.

**Vuelve al director:** solo si hay parada o un Importante en su repaso (como R8-22).

## 4. El emulador

**R6-6.** Ruling: `aosp_atd` se queda para FA0-10 y FA0-08 — es la imagen medida, es ligera, permite `adb root` y no lleva servicios que lean DropBox por su cuenta; `google_apis` solo hará falta cuando se pruebe Gboard (R6-9) — coste si es un error: cambiar una línea.

**R6-7.** Ruling: la imagen de 16 KB **sí**, ahora, como ya decía E.1, fila 7.
- Va en un trabajo aparte, `emulador-16k`, en paralelo y con los mismos artefactos.
- Corre solo FA0-08, con su cierre por señal.
- Por comprobar: el nombre de la imagen (`google_apis_ps16k`, API 36 o 35), que permite `adb root` y que arranca con KVM.
- Si tras un intento real no arranca, pasa a la 4 bis como pendiente con nombre y no bloquea el cierre de la parte 1.

— la alineación estática es buena evidencia, pero una `.so` que no carga deja la app sin núcleo — coste si es un error: unos minutos de CI.

**R6-8.** Ruling: R8-18 (la bóveda del APK `v2.1.2` en el emulador) **no se hace ahora**.
- Es la **primera tarea de la parte P**: crear la bóveda con el APK publicado y datos inventados, llevarla al APK de la rama, abrirla, comprobar la copia `seguridad-antes-de-3-0-` y volver a guardar.
- Es **puerta del cierre de la parte 2** y se repite en las partes 3 y 7.
- R-22 sigue siendo puerta de la etiqueta.

— su paso menos seguro (escribir en los campos) retrasaría la puerta de FA0-10; con un solo PR conviene probar la subida pronto, pero donde ya se trabaja la CI; los diferenciales contra el oráculo cubren los mismos bytes — coste si es un error: una incompatibilidad vista una parte más tarde, sin ningún usuario afectado.

## 5. Gboard y copiar y cortar (R6-9)

Ruling: dejan de ser puerta de la parte 1. Pasan a **puerta del PR final, medidas sobre el campo propio de la parte 4** y repetidas tras la 4 bis. Su automatización se construye en la parte 0 bis.

- **Por qué:** los campos de Compose 1.12 que hoy tienen secretos se sustituyen en la parte 4, antes de publicar nada. Probarlos ahora mide algo que no se va a publicar.
- **Coste si es un error:** la rama sigue meses con esos campos sin medir. No llega a nadie.

**Lo que se prueba en el emulador** (0 bis y 4, con una imagen con Gboard). Cada prueba lleva su control en «Buscar», que no es un campo secreto:
- **Lo que el campo le dice al teclado:** `IME_FLAG_NO_PERSONALIZED_LEARNING` y el tipo de entrada, leídos con `dumpsys input_method`, sea cual sea el teclado.
- **Copiar y cortar por teclas:** Ctrl+C, Ctrl+X, Ctrl+Insert, `KEYCODE_COPY` y `KEYCODE_CUT`. El portapapeles sigue con «prueba» y el campo conserva su texto.
- **La barra flotante:** solo «Pegar» y «Seleccionar todo», si `uiautomator` ve esa ventana (por comprobar).
- **Las órdenes del teclado al campo** (`performContextMenuAction` copiar y cortar): con un test directo sobre el campo propio, que para eso es nuestro.

**Riesgo con nombre R-24:**

> «No está medido que Gboard respete la marca de no aprender, ni su historial del portapapeles, ni su panel de edición, ni el teclado del fabricante, ni un teclado físico en un móvil real. La app cumple su parte del contrato, medida en el emulador.»

Hasta la parte 4, además, nada de esto está medido sobre Compose 1.12.

## 6. Un solo PR

### 6.1 El Ruling del controlador (R6-10)

Ruling: **confirmo** el Ruling de `progress.md:202`, con seis correcciones:

1. **El Abogado no va en el cierre de cada parte como revisión final.** Por parte da la puerta de licencias, si entran crates, y un dictamen de los textos nuevos. La revisión final es una, antes del PR.
2. **R-20 se acorta, pero R-17 se alarga.** La rama pública dice GPL y `main` dice Apache-2.0 durante toda la 3.0. Las dos frases son ciertas. Va como pregunta al Abogado en el dictamen de textos de la parte 1 y no bloquea.
3. **Si `main` recibe un arreglo urgente** (base `v2.1.3`), se fusiona `main` en la rama el mismo día. Nunca se reescribe lo subido (RP-13).
4. **El cierre de cada parte es un commit apuntado en `progress.md`.** Esta sesión no puede subir etiquetas. El rango de revisión de la parte siguiente empieza ahí.
5. **La revisión del final no repite línea a línea.** Va por zonas, sobre `main..punta`, y busca lo que ninguna parte ve sola: las costuras entre partes, lo temporal que sobra y Bouncy Castle fuera.
6. **`CLAUDE.md`, el plan general y la nota del diseño** dejan de decir «cada parte con su PR», en el primer commit del cierre.

— `main` nunca queda con la 3.0 a medias y el dueño fusiona una vez — coste si es un error: un PR enorme, mitigado con los informes por parte enlazados en su descripción.

### 6.2 El cierre de la parte 1 (R6-11)

Ruling: la tarea 1.10 pasa a ser «Cierre de la parte 1», sin PR — coste si es un error: ninguno; es lo mismo sin el botón de fusionar.

**R-F queda así:** la puerta FA0-10 bloquea el cierre de la parte 1.

**Orden:** el «después» de R6-4, con la 1.9 mientras corre la CI, y después el cierre:

1. **Primer commit:**
   - RB-1 a RB-4 del repaso de la 1.8 bis;
   - Info-1 e Info-4 de la 1.7 ter;
   - N-3;
   - AD-06 y AD-08;
   - los avisos `unused_dependencies`, a 0;
   - R-16 con su texto nuevo, R-22, R-23 y R-24 en la lista de riesgos;
   - la corrección 6 de R6-10.
2. **Revisiones** sobre `0df4ac9..punta`:
   - revisión de la rama;
   - `code-review` alto;
   - `security-review`;
   - la auditoría, con `revisar-codigo-rust`, `unsafe-ffi` y `seguridad-cripto-rust`.

   Cada fase la aprueba el director.
3. **Vulnerabilidades:** OSV y `cargo audit`.
4. **Abogado:** dictamen de los textos de la parte 1.
5. **Repaso de documentos.**
6. **CI a mano en verde** sobre el último commit: `build`, `jvm-check`, `nucleo`, `prueba-abort`, `emulador` y, si existe, `emulador-16k`.
7. **La línea de cierre en `progress.md`**, con el hash.

**No se hace ahora:** el PR, la declaración de O-1, la pregunta al dueño sobre el APK de la parte 0 y sus pruebas en el móvil.

### 6.3 Qué va en cada parte y qué solo al final (R6-12)

Ruling: la tabla — coste si es un error: repetir al final algo ya hecho por parte.

| Qué | En cada parte | Solo al final |
|---|---|---|
| Revisión de la rama, `code-review`, `security-review`, auditoría | Sobre el rango de la parte | Sobre todo el diff, por zonas, más el ataque de la parte 7 |
| Director | Cada fase | Cada fase y la puerta del APK |
| CI a mano en verde (R-B) y emulador | Sí | Sobre el commit del PR |
| OSV, `cargo audit`, repaso de documentos | Sí | Sí |
| Abogado | Licencias de crates nuevos; textos de la parte; el inicio de P y de E | La revisión final entera |
| Declaración (la fecha de `NOTICE` no se cambia: O-4 de `abogado-parte-1-textos.md`, 22-12-2026), `Signed-off-by` del dueño, política y su fecha | No | El día del PR |
| Gboard y copiar y cortar (R-24) | Emulador, en 0 bis y 4 | Puerta del PR |
| Arm64 real: R-14, R-22 y el cierre sin informe | No | Puerta de la etiqueta `v3.0.0` |
| La web (7.W) | No | Después de la *release* |

### 6.4 El orden (R6-13)

Ruling: vale RP-27. Tras el cierre de la parte 1:
- **P**, en un árbol aparte y en paralelo, empezando por la subida de R6-8.
- **0 bis** en la línea principal, con la automatización de R6-9.
- Después, **2 → 3 → 4 → 4 bis → E → 5 → 6 → 7**.
- El diseño de E sigue en paralelo, con el dueño.

— un solo PR no cambia las dependencias entre partes — coste si es un error: ninguno; las partes siguientes aún no tienen plan.

## 7. Líneas para `progress.md`

- Ruling (director, 22-12-2026, R6-1 a R6-13): FA0-10 se cierra con el «cierre sin informe»: un manejador del núcleo que hace `_exit(128 + señal)` ante las ocho señales de `debuggerd`, instalado solo en Android con `sigaction` de libc. Se mide con un solo APK de prueba y dos modos (control y guarda) en la misma ejecución; si su «después» falla, no se instala nada y queda R-16. `aosp_atd` se queda; la imagen de 16 KB, en un trabajo aparte. R8-18 pasa a ser la primera tarea de la parte P y puerta del cierre de la parte 2. Gboard y copiar y cortar pasan a puerta del PR final, sobre el campo propio (R-24). Confirmado el PR único, con seis correcciones. La 1.10 es «Cierre de la parte 1», sin PR. Orden: RP-27.
- R-16, texto nuevo (R6-3), si el «después» pasa. R-24, nuevo (R6-9).
- R-F: la puerta FA0-10 bloquea el cierre de la parte 1.

## Revisión experto-seguridad-cripto

- **El asignador no basta.** Pone a cero al soltar (`nucleo/src/asignador.rs:67`) y no cubre la pila ni los registros (`:10`), que es justo lo que copia el informe (`fa0-10-abort.md:24-27`).
- **La regla A se cumple hoy.** Scrypt va con sonda (`nucleo/src/prim/kdf.rs:253-255`) y cada entrada atrapa los *panics* (`nucleo/src/jni.rs:50-66`). No impide el informe de un fallo ajeno (`fa0-10-abort.md:47`).
- **El control no admite un falso «bien».** `scripts/emulador/fa0-10.sh:97` y `:101`. El «después» añade la regla de que sus detectores salten en el control.
- **Residuos con nombre:** GWP-ASan y MTE recuperables (`sigchain.cc:475-493`), `debug.ignoreappsignalhandler` (`sigchain.cc:552-554`) y arm64 sin medir.
- **Nada se afirma como probado** fuera del emulador x86_64.

## Revisión Ingeniero Móvil Senior

- **El núcleo se carga antes de cualquier pantalla** (`app/src/main/java/app/seguridad/SeguridadApp.kt:58`), así que la guarda está puesta antes de que exista un secreto.
- **ART va primero** en `SIGSEGV` y `SIGBUS` (`fault_handler.cc:122-125`), siempre que se use `sigaction` de libc.
- **En arm64 una cadena rota fallaría enseguida,** porque cada suspensión es una señal (`runtime.cc:1909-1912`).
- **«Leer el informe» solo ve cierres nativos** (`PruebaAbortActivity.kt:105`) y hay que ampliarlo.
- **FA0-08 ya mira los tombstones de Clavero** (`scripts/emulador/fa0-08.sh:76-78`) y gana el cierre por señal.
- **Sin cambio de manifiesto,** de permisos ni de texto visible.

## Revisión Doctor Rust PhD

- **Sitio de la instalación:** `nucleo/src/jni.rs:781`, junto al *hook* de *panic*, bajo `cfg(target_os = "android")`.
- **El manejador** es `extern "C"`, sin *panic* posible y con una sola llamada segura en una señal.
- **`unsafe`:** cada bloque con su `SAFETY`, revisado con `unsafe-ffi`. Miri no ejecuta `sigaction`: el módulo queda fuera de Miri, con su motivo.
- **`panic = "unwind"`** (`nucleo/src/lib.rs:28`) no cambia.
- **`libc` 0.2.191** ya está en `Cargo.lock:422` y atribuido en `NOTICE:121`. Pasa a dependencia directa sin crate nuevo.
- **Los modos del arnés** salen de `nucleo/src/prueba_abort.rs:60-123`, con los mismos patrones.

## Textos para el Abogado Digital (revisión final)

1. El texto nuevo de R-16 (R6-3) y el de R-24 (R6-9). Son internos. Si alguno llega al README o a las notas, no puede decir «probado» más allá del emulador.
2. La pregunta sobre R-17: la rama con GPL y `main` con Apache-2.0 durante toda la 3.0 (R6-10, corrección 2).
3. Los textos del arnés no se publican. Ningún texto visible de la app cambia con este dictamen.
4. Si se quiere contar el cierre sin informe en la política o en el README, la frase pasa antes por el Abogado. Por defecto no se cuenta.
