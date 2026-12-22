# Tarea 1.6 (cierre): la prueba en el emulador de la CI. Informe del implementador

**Fecha:** 22-12-2026. **Base:** `366a7962`. **Commits:** `a8996912` (los scripts), `1d1cd942` (el trabajo de la CI y su test) y el de este informe. Nada subido; la CI no se ha lanzado.

## 1. Resultado

El trabajo `emulador` de `build-apk.yml` está listo para lanzarse. Además, sus scripts se han probado aquí contra un emulador de verdad: el contenedor no tiene `/dev/kvm`, pero el emulador arranca con emulación por software (`ANDROID_I_WANT_MY_TCG=yes`), muy lento. Imagen: `system-images;android-36;aosp_atd;x86_64`, Android 16 (API 36), `userdebug`.

- **FA0-10, «antes» (sin mecanismo): el control positivo sale.** Tres de tres veces, «encontrado 23 veces (pila: 7, montón: 15, registro: 1)» en un informe de unos 290 KB, y el recuento del tombstone leído con `adb root` es el mismo. El informe de cierre de Android guarda memoria del núcleo cuando aborta: el riesgo de FA0-10 es real, no teórico.
- **FA0-08: pasa.** El APK de *release* (R8, clave de prueba) arranca, el núcleo carga, la autoprueba pasa y la app llega a «Crea tu bóveda».
- **16 KB: pasa.** `zipalign -c -P 16` y los segmentos LOAD de las cuatro `.so` de 64 bits.

Es evidencia local, en x86_64 y con emulación por software. La que cierra la puerta es la de la CI, y arm64 sigue sin medir.

## 2. El trabajo de la CI

`emulador` solo corre con `workflow_dispatch` y fuera de `main`. Necesita `build` y `prueba-abort` y usa sus artefactos, así que prueba los mismos APK que ya han pasado sus comprobaciones. En `main`, a mano, `build` no corre (corre `build-firma`), así que el APK de la clave de subida nunca llega aquí; los scripts comprueban además la huella. Sin entorno, sin secretos, `contents: read`, sin artefactos y con un tope de 60 min. Acciones: solo `checkout` y `download-artifact`, las ya fijadas.

| Paso | Qué comprueba | Cuándo falla |
|---|---|---|
| `alineacion.sh` | `zipalign -c -P 16 4` y los LOAD de cada `.so` de arm64 y x86_64 | También si `zipalign` acepta la copia sin alinear (control) |
| `arrancar.sh` | `/dev/kvm` existe y se puede usar; instala emulador e imagen con `sdkmanager`; `-accel-check`; crea el AVD y lo lanza | Sin KVM no sigue |
| `esperar.sh` | Arranca en 600 s como mucho; `adb root` da uid 0; sin animaciones, red ni Bluetooth | Emulador cerrado, tope o sin root |
| `fa0-10.sh` | Tres veces: pulsa «Provocar el cierre», cierre nativo (`reason=5`) de ese PID, recuento en el tombstone y en la línea de «Leer el informe» | «No encontrado», recuento cero, informe de otra app, sin informe, o dos recuentos distintos |
| `fa0-08.sh` | Clave de prueba, no `debuggable`, marcador de R8 en modo *release*; control: el mismo APK sin su núcleo x86_64 enseña la pantalla de fallo; el real enseña «Antes de empezar», tiene el código del núcleo en `/proc/<pid>/maps` y llega a «Crea tu bóveda» sin cierres | La pantalla de fallo del núcleo, un cierre, o el control que no funciona |

FA0-10 y FA0-08 corren aunque falle un paso anterior distinto de la sonda, para que una ejecución lo conteste todo; el trabajo queda en rojo igual.

**ABI:** los dos APK ya llevan `x86_64` (`gradle/nucleo.gradle.kts`, `cargoAndroid` y `cargoAndroidPruebaAbort`). No hace falta añadir ninguna.

## 3. Qué se ha probado aquí y qué no

Probado:

- `WorkflowHardeningTest`: 10 tests, 0 fallos (dos funciones nuevas, con sus copias alteradas en rojo). `check-cabeceras.sh`: pasa.
- `fa0-08.sh` y `alineacion.sh` enteros, tal como están.
- `arrancar.sh` con dos cambios en una copia temporal (sin la parte de KVM), y `esperar.sh` tal como está: arranque en 812 s, con otra compilación en marcha.
- El bucle de `fa0-10.sh`, tres de tres, sobre la app ya instalada (una copia sin la línea que instala). **Entero, con la instalación, no ha pasado aquí en ninguno de los cinco intentos que llegaron al cierre** (§4).
- Los fallos de `fa0-10.sh` con un `adb` falso: «no encontrado», recuentos distintos, informe de otra app, sin informe y `reason=2`. Los cinco dan error.

No probado: KVM en el *runner* y la regla de `udev`; el espacio en disco del *runner*; el trabajo de GitHub en sí (los artefactos, las condiciones); el tiempo real.

## 4. Lo que hay que saber al leer el log

- **«No hay ningún tombstone» o `reason=2`** no es un informe limpio: es Android sin tiempo. `tombstoned` descarta un informe que tarda más de unos 10 s («failed to notify tombstoned of completion»); aquí pasó en el primer cierre tras cada instalación. Con KVM no debería. Si sale, se repite la ejecución; el script no lo repite solo.
- **La primera corrección con prueba real:** `… | grep -q` con `pipefail` fallaba de vez en cuando por SIGPIPE. Ya no queda ninguno en estos scripts.
- Las versiones del emulador y de la imagen no se pueden fijar con `sdkmanager`; el log las escribe.

## 5. R8-18: viabilidad de la bóveda de la v2.1.2

Viable, sin implementar. `adb root` permite leer los datos privados de la app, y la v2.1.2 no lleva el núcleo, así que corre en x86_64. Haría falta:

1. bajar `Clavero-v2.1.2.apk` de su *release* y comprobar su `.sha256` (fijado en el script);
2. desinstalar antes el APK de prueba (otra firma);
3. crear la bóveda con `input text` y datos inventados;
4. sacar el archivo de `files/` y abrirlo con el test de la ruta de Rust, o instalar encima el APK nuevo.

Lo último no vale tal cual: la firma es otra y Android no actualiza; habría que copiar los archivos con root y devolverles su dueño y su contexto de SELinux. El script ya sabe tocar y leer pantallas; falta escribir en los campos. Lo menos seguro es el paso 3 y no se ha probado.

## 6. Preguntas

1. **Para el director:** con el control positivo visto, ¿qué mecanismo se mide como «después»? `fa0-10.sh` no tiene ese modo a propósito: un «no encontrado» solo valdrá con el control en verde en la misma ejecución, con dos APK (con y sin mecanismo).
2. ¿Vale la imagen `aosp_atd` (más ligera, la probada aquí) o se prefiere `google_apis`? Se cambia en una línea (`IMAGEN`) y en el test. Gboard necesitaría `google_apis`.
3. ¿Se quiere también una imagen con páginas de 16 KB (`google_apis_ps16k`)? Probaría la carga real, no solo la alineación.

*(Hasta aquí, el informe del «antes». La pregunta 1 la contestó el director con R6-1 a R6-5; la 2, con R6-6; la 3, con R6-7: `director-1.6-cierre.md`.)*

## 7. El «después»: el cierre sin informe (22-12-2026)

**Base:** `714533ab`. **Commits:** `7ff7d449` (el núcleo), `23477db2` (el arnés), `d8af2d3e` (los scripts y la CI) y el de este informe. Nada subido; la CI del «después» no se ha lanzado.

### 7.1 Resultado

**No hay parada (R6-3).** En local, con la guarda no queda ningún informe en ningún modo, ART sigue bien y FA0-08 pasa entera. Falta la ejecución de la CI, que es la que cierra la puerta: allí van el control y el «después» juntos, y la app compilada antes.

El control de la CI ya está visto: ejecución #164 sobre `2a0ff744`, con KVM, 3 de 3, 23 veces cada una (pila 7, montón 15, registro 1), igual en la app y en el tombstone, con la app recién instalada; FA0-08 en verde; Android 16 (API 36) x86_64, `aosp_atd` r1, emulador 37.3.10, adb 37.0.3; arranca en 27 s y el trabajo entero tarda 2 min.

### 7.2 Qué se ha hecho

| Pieza | Dónde |
|---|---|
| `instalar`: las ocho señales, `sigaction` de libc, `SA_SIGINFO \| SA_ONSTACK` y la máscara llena. `cerrar`: solo `_exit(128 + señal)`; en la `.so` arm64 de *release*, una suma y la llamada | `nucleo/src/cierre.rs` |
| La llamada, en `JNI_OnLoad`, antes de `registrar` y solo en Android | `nucleo/src/jni.rs` |
| `restaurar` y los cuatro modos, solo con `prueba-abort` | `nucleo/src/cierre.rs`, `nucleo/src/prueba_abort.rs` |
| `libc` 0.2.191 como dependencia directa: una línea en `Cargo.lock`, ningún crate nuevo | `nucleo/Cargo.toml` |
| Un botón por modo, «Comprobar ART» y «Leer el informe» para cualquier motivo | `app/src/pruebaAbort` |
| `fa0-10.sh` (control, tres modos, ART, informativo), `fa0-08.sh` (con `SIGABRT` y vuelta a abrir), los detectores en `comun.sh` | `scripts/emulador` |
| El tope de FA0-10, 25 min, y el trabajo `emulador-16k` | `.github/workflows/build-apk.yml` |

### 7.3 Lo que ha salido en el emulador local

El mismo emulador (37.3.10) y la misma imagen (`aosp_atd` r1, Android 16, x86_64), **sin KVM** y con otras compilaciones en la máquina.

| Prueba | Script | Resultado |
|---|---|---|
| Abortar con la guarda, ×3 | copia sin instalar ni control | `reason=1 (EXIT_SELF) subreason=0 (UNKNOWN) status=134`; sin informe |
| Escribir en nulo con la guarda, ×3 | la misma | `… status=139`; sin informe |
| La trampa con la guarda, ×3 | la misma | `… status=132`; sin informe |
| La línea de la app, ×9 | la misma | «Cierre del 22-12-2026 03:24:52 por la guarda: señal 6 (SIGABRT), estado 134. Android no tiene ningún informe de él.», y lo mismo con 11 (139) y 4 (132) |
| ART: nulo, pila desbordada y recolector | copia sin compilar antes | «ART sigue bien con la guarda: …» |
| Con `debug.ignoreappsignalhandler` a 1 | la misma | `reason=5 (APP CRASH(NATIVE)) … status=6`: el informe vuelve |
| FA0-08 entera, con `SIGABRT` a la app de *release* | **el del repositorio, tal cual** | Pasa: `… status=134`, sin informe, y vuelve a abrir |
| Imagen de 16 KB (`google_apis_ps16k` r7): páginas de 16384 bytes, `adb root`, el código del núcleo en la memoria de Clavero y `SIGABRT` | órdenes sueltas, con las funciones de `comun.sh` | El núcleo carga; `… status=134`, sin informe |

**Lo que aquí no ha salido, por lentitud y no por la guarda:**

- **El control entero.** Android descarta el informe si tarda más de 10 s, y además no se lo da a la app si su hora y la del cierre se llevan más de 10 s (`NativeTombstoneManager.java:398`). En ocho intentos: `reason=2`, `reason=5` sin tombstone, o el tombstone contado y visto por los tres detectores pero «Android no da el informe del cierre». El control de la CI es el que vale; los scripts no se han aflojado.
- **Los tres detectores** ven un cierre que no tiene la guarda: el de la app de prueba en el control (los dos intentos que llegaron a la lectura de la app) y el de un proceso del sistema cerrado con `SIGABRT`.
- **`cmd package compile -m speed -f`:** falla a los 10 min justos; `dex2oat` no acaba. En la CI es obligatorio.
- **FA0-08 en la imagen de 16 KB:** no ha pasado aquí. Tarda 28 min en arrancar y `uiautomator` no llega a leer la pantalla. Que Clavero enseñe «Antes de empezar» con páginas de 16 KB lo dirá `emulador-16k`.
- **FA0-08** en la imagen normal falló dos veces antes por un ANR de 5 s, con el hilo principal libre. Pasó con `ro.hw_timeout_multiplier` a 10, la propiedad de Android para dispositivos lentos, puesta a mano solo en el emulador local.

### 7.4 Los «por comprobar» del director

| Asunto | ¿Resuelto? |
|---|---|
| La marca en `ApplicationExitInfo` (salida propia, 128 + señal) | **Sí:** `reason=1 (EXIT_SELF)`, `status` 134, 139 y 132 |
| `debug.ignoreappsignalhandler` devuelve los informes | **Sí** (local, una vez): `reason=5` |
| El nombre de la imagen de 16 KB | **Sí:** `system-images;android-36;google_apis_ps16k;x86_64` (r7) |
| `adb root` en ella | **Sí** (uid 0); la página, de 16384 bytes |
| Que arranque con KVM | **No:** lo dice `emulador-16k` |
| El diálogo «se ha detenido» con la guarda | **No:** los scripts ocultan esos diálogos |
| Si el informe sobrevive a la desinstalación | **En parte:** Android purga los tombstones del paquete al desinstalar (`NativeTombstoneManager.java:229-257`, leído); de sus copias en DropBox no se ha comprobado nada |
| Con qué clave se cifra en reposo | **No** |
| Qué apps con privilegios lo leen y si sale del móvil con «Uso y diagnóstico» | **No:** la imagen no lleva servicios de Google |
| Que un informe de errores del usuario incluya los tombstones | **No** |
| Si con `SIG_DFL` vuelca el núcleo de Linux; `PR_SET_DUMPABLE` y `/proc/self/mem`; `memfd_secret` y `SIGSYS` | **No, y ya no hace falta:** opciones descartadas |

### 7.5 Desvíos y avisos

1. **`logcat` en los scripts.** El test lo prohibía y R6-4 lo pide. Ahora se admite una sola orden, que cuenta dentro del emulador las líneas «Fatal signal» de un proceso y solo saca el número. Cualquier otro uso sigue en rojo.
2. **Más tests de Rust de los pedidos:** las ocho señales una a una, la trampa y el desbordamiento de pila (por `SA_ONSTACK`). En la CI, bajo qemu, el hijo se lanza con el mismo *runner*.
3. **`emulador-16k` en rojo si la imagen no arranca,** aparte de los demás. Según R6-7, entonces pasa a la 4 bis.
4. **Si `sigaction` fallara,** la app arranca igual y sin guarda (`nucleo/src/jni.rs`): no se puede avisar sin escribir en un registro.
5. **`Fatal signal` se cuenta con `grep -a`:** sin `-a`, el `grep` de Android daba el registro por binario.

### 7.6 Verificación

- **Núcleo:** `fmt`, `clippy::pedantic` y `cargo deny`, bien. Tests: 83 en dev, 84 con `canario`, 86 con `prueba-abort` y 83 en *release*; 0 fallos. Los 5 de `cierre`, también en aarch64 y armv7 bajo qemu, en *release*. `clippy` con `prueba-abort` en las tres ABI de Android, bien.
- **App** (la orden entera de `CLAUDE.md`): 3 056 tests, 0 fallos; compilación, lint, licencias, `checkFragmentVersion`, *assets* y crates, bien.
- **`jvm-check`,** después y no a la vez: 2 922 tests, 0 fallos.
- **Variante `pruebaAbort`:** 14 tests, 0 fallos, y su APK.
- **`comprobar-so.sh`** acepta las tres `.so` del APK de *release* (compilado con `-PfirmaDePrueba=true`). `check-cabeceras.sh`, bien.
- **Los tests, en rojo antes:** los de la guarda, con `instalar` sin hacer nada; los de fuente, sobre copias alteradas.

## 8. La ronda de menores de la revisión (22-12-2026)

La revisión independiente (`tarea-1.6-cierre-revision.md`) dio 0 Críticos, 0 Importantes, 7 Menores y 6 Info. `cierre.rs` no cambia. No se ha vuelto a montar ningún emulador: **los scripts nuevos no han corrido en Android; los prueba la CI.**

| Id | Estado | Qué se ha hecho |
|---|---|---|
| CSI-1 | Arreglado | Los detectores leen primero y cuentan después: si `ls` o `logcat` falla, o el registro está vacío, la ejecución falla. `fa0-08.sh` manda `SIGABRT` a Clavero sin su núcleo, que no tiene la guarda, y exige que los tres detectores vean ese informe; así tienen control los dos trabajos, también `emulador-16k`. Las definiciones, fijadas en `WorkflowHardeningTest`: ni se cambian ni se definen dos veces |
| CSI-2 | Arreglado | Tras compilar, `fa0-10.sh` exige `x86_64: [status=speed]` en `dumpsys package` y lo escribe en el log. `fa0-10-abort.md` §5 dice que la pasada local no asegura que ART usara señales |
| CSI-3 | Arreglado | La app busca en toda la lista un `REASON_CRASH_NATIVE` del mismo PID. La línea dice «Android no da a la app ningún informe de él.» (la del §7.3 es la de entonces) |
| CSI-4 | Arreglado | `/data/tombstones` se vacía justo antes de cada `SIGABRT`, y el fallo dice cuántos informes nombran el paquete. Un servicio que caiga en esos 20 s aún daría rojo, pero el mensaje lo distingue |
| CSI-5 | Arreglado | El comentario de `Cargo.toml` dice que `libc` solo estaba en la `.so` de arm64 |
| CSI-6 | Arreglado | El comentario de `SeguridadApp.kt` nombra la guarda |
| CSI-7 | Arreglado | `comprobar-so.sh` exige `sigaction`, `sigfillset` y `_exit`. Antes se comprobó que nada más los importa: compiladas sin la llamada a `instalar`, ninguna de las tres `.so` tiene ninguno, y el script las rechaza |
| CSI-8 | Arreglado | ` reason=1 ` y ` reason=5 `, con el espacio delante |
| CSI-9 | Arreglado | El fallo «el detector de tombstones no ve el que hay» está ahora en `detectores_ven` (`comun.sh`), que usan los dos scripts, y el test lo fija |
| CSI-10 | Se queda así | La máscara llena solo la fija `NucleoFuenteTest`. Basta: el manejador sale enseguida |
| CSI-11 | Hecho | `libc`, solo para Android y linux. `Cargo.lock` y las licencias no cambian |
| CSI-12 | Frase preparada, abajo | Va en el primer commit del cierre, no en esta ronda |
| CSI-13 | Sin cambios | La primera prueba en un arm64 real sigue siendo puerta de la etiqueta |

**Frase para R-16 (CSI-12):** «Con la guarda, un cierre nativo de Clavero no llega a Play vitals y, probablemente, Android no enseña su diálogo (sin medir): un fallo nativo que se repita en un móvil solo se sabrá si el usuario lo cuenta.»

**En rojo antes:** los detectores y la marca, con un `adb` falso (los 5 fallos de CSI-1 y CSI-8 salen con los scripts de antes y ninguno con los nuevos; los 5 casos del control, también bien); la búsqueda por PID y la línea de la app, con la función sin hacer nada; `comprobar-so.sh`, con las tres `.so` sin la guarda. Las reglas de `WorkflowHardeningTest`, sobre copias alteradas.

**Verificación:** 0 fallos en todo.

- **Núcleo:** `fmt`, `clippy::pedantic` y `cargo deny`, bien; 83 tests, y 86 con `prueba-abort`.
- **App** (la orden entera de `CLAUDE.md`): 3 056 tests. **`jvm-check`,** después: 2 922. **Variante `pruebaAbort`:** 15, y su APK.
- **`comprobar-so.sh`** acepta las tres `.so` de *release* recién compiladas. `check-cabeceras.sh`, bien.

**Las tres revisiones, en esta ronda:**

- **experto-seguridad-cripto:** un detector que no puede leer ya no da cero (`scripts/emulador/comun.sh`, `hay_tombstones` a `senales_fatales`). El registro pasa por un archivo dentro del emulador, que se borra en la misma orden; fuera solo sale el número.
- **Ingeniero Móvil Senior:** el control de FA0-08 es la misma app sin su núcleo, así que no lleva la guarda (`scripts/emulador/fa0-08.sh`). La forma de `[status=…]`, leída en AOSP (`DumpHelper.java` de ART, `android16-release`), no medida.
- **Doctor Rust PhD:** ningún `.rs` cambia; `libc` pasa a dependencia por sistema (`nucleo/Cargo.toml`), con el mismo `cfg` que `mod cierre` (`nucleo/src/lib.rs:36`).

**Textos para el Abogado Digital:** ninguno de la app; la línea nueva es del arnés, que no se publica.

## 9. El fallo del caso «pila» en la CI #169 (22-12-2026)

**La guarda no falla: es del entorno.** En aarch64 bajo QEMU, el proceso hijo moría con la señal 11 porque la recursión del test pisaba la memoria del propio QEMU. `cierre.rs` solo cambia en sus tests.

**Causa, medida:**

1. Desde la 2.42, glibc pide la zona de guarda de la pila de un hilo con `madvise(MADV_GUARD_INSTALL)`; antes usaba `PROT_NONE` (`nptl/allocatestack.c`, leído en 2.39, 2.41, 2.42 y 2.43). El runner tiene glibc 2.43.
2. El modo usuario de QEMU contesta 0 a ese consejo sin hacer nada (`linux-user/mmap.c`, `target_madvise`, leído en 8.2.2 y 10.2.1; en la traza, `madvise(…,65536,0x66) = 0`). El hilo se queda sin guarda.
3. QEMU 10.2.1 coloca la pila del hilo justo encima de la de su propio hilo (en 8.2.2 va en otra zona). Con `gdb`: la pila del programa empieza en `0x7ffff6180000`, QEMU tiene su `rsp` en `0x7ffff617ea20`, su pila está llena de `0x7fd` (el contador de la recursión) y el fallo llega en `0x7ffff613fc80`. QEMU muere sin entregar ninguna señal al programa.

| QEMU, con el test de antes (40 veces) | glibc 2.39 | glibc 2.43 |
|---|---|---|
| 8.2.2, aarch64 | 40 bien | 40 bien |
| 10.2.1, aarch64 | 40 bien | **25 con la señal 11** |
| 10.2.1, armv7 | 40 bien | 40 bien, también sin guarda |

**Descartada: que el marco de la señal no quepa por SVE o SME.** Falla igual con `sve=off,sme=off` (28 de 40) y con `cortex-a57` (28 de 40). QEMU no da `AT_MINSIGSTKSZ`, pero el marco medido es de 4 736 bytes, y la pila alternativa de la `std`, de 16 384.

**El arreglo:** el test desborda la pila de un hilo propio en el que él mismo pone la zona prohibida con `mprotect`, que QEMU sí respeta. Vale para todas las arquitecturas; no se toca la CPU ni la orden de la CI, y la señal 11 sigue siendo un fallo. Con él, 50 de 50 en cada combinación de los dos QEMU, las dos glibc, aarch64 y armv7. Quitando `SA_ONSTACK` de la guarda, el caso sigue en rojo en todas, así que prueba lo mismo que antes.

**¿Puede pasar en un Android de verdad? Por esta causa, no; por el tamaño del marco, tampoco en un tamaño de vector realista. Todo leído, nada medido en un ARM con Android:**

- La guarda de la pila la pone bionic con `PROT_NONE` de verdad (`pthread_create.cpp`, `android-16.0.0_r1`:230-247 y `android-8.0.0_r1`:145-146).
- Cada hilo tiene su pila alternativa: 32 KB en 64 bits y 16 KB en 32 bits (`pthread_internal.h`:256-260, `android-16.0.0_r1`); en Android 8, 16 KB (`android-8.0.0_r1`:148).
- El marco de Linux 6.12 en arm64 (`arch/arm64/kernel/signal.c`:1007-1095 y `sigcontext.h`), calculado aquí: unos 4,6 KB sin SVE o con vectores de 128 y 256 bits; 7,5 KB con SME de 512 bits; 21,6 KB con 1 024. Solo con el máximo de la arquitectura, 2 048 bits (unos 74 KB), no cabría en 32 KB. No conozco ningún móvil así (de memoria).

**Lo que la CI no llegó a pasar, pasado aquí:** todos los pasos de `nucleo` que siguen, sacados del YAML: los tests en armv7, `cargo deny` (también con las dependencias de desarrollo), `cargo audit`, Miri, las `.so` de las tres ABI, `blake3`, los marcadores y el oráculo. Bien. El paso de los tests en *release*, entero con QEMU 8.2.2 y glibc 2.39, y sus dos pruebas de ARM tres veces seguidas con QEMU 10.2.1 y glibc 2.43. Queda para la CI: `prueba-abort` y `emulador`.

**QEMU 10.2.1:** `qemu-user_10.2.1+ds-1ubuntu3.4_amd64.deb`, del archivo de Ubuntu, con su SHA-256 comprobado contra el índice firmado, extraído sin instalar. El runner usa la variante `amd64v3` del mismo paquete.

## Revisión experto-seguridad-cripto

- La clave de subida no puede llegar: `needs` y `if` del trabajo (`.github/workflows/build-apk.yml`, `emulador`) y la huella en `scripts/emulador/comun.sh`, `comprobar_apk`. El control de FA0-08 firma su copia con `app/debug.keystore`, que es pública.
- Un «no encontrado» nunca pasa por bueno: `scripts/emulador/fa0-10.sh`, las cuatro comprobaciones tras leer la línea; el contador se prueba antes (`emulador.py`, `autoprueba`).
- Sin datos en el log: solo textos fijos, recuentos, versiones y la línea del arnés. Ni `logcat`, ni tombstones, ni capturas (`WorkflowHardeningTest`, `emulatorScripts`). El tombstone se borra del *runner* al contarlo.
- Patrones y claves: ninguno real; los patrones se comparan con la fórmula del arnés en el test.
- Hallazgo para FA0-10: confirmado en API 36 x86_64 que quedan los tres sitios (pila, montón y registro).

**Del «después»:**

- El manejador no hace nada más que salir, y un test de fuente lo fija con sus copias alteradas (`NucleoFuenteTest.elCierreSinInformeSoloEnAndroidYAntesDeRegistrar`).
- La guarda está puesta antes de registrar ninguna entrada (`nucleo/src/jni.rs`, `JNI_OnLoad`), así que antes de que entre un secreto.
- Quitarla solo existe con `prueba-abort`, que `comprobar-so.sh` rechaza en *release*; las tres `.so` del APK de *release* pasan.
- Un detector que no se puede leer falla: `cuenta`, en `scripts/emulador/comun.sh`. Los tres tienen que saltar en el control de la misma ejecución.
- No borra memoria y no cubre lo que dice R-16 (GWP-ASan y MTE recuperables, `adb`, antes de la carga, *root*).

## Revisión Ingeniero Móvil Senior

- `FLAG_SECURE` y la marca de accesibilidad de la app no impiden `uiautomator dump`; comprobado con las pantallas de Clavero y del arnés.
- Los textos se leen de las fuentes de Kotlin (`texto_de`), menos «Antes de empezar», «Entendido» y «Crea tu bóveda», que en el código no son constantes: si cambian, FA0-08 falla cerrado.
- Los diálogos de «no responde» se ocultan, porque la app descarta los toques bajo otra ventana (`SecureWindow`, `filterTouchesWhenObscured`).
- Con R8, `JNI_OnLoad`, el registro de los métodos nativos y la autoprueba funcionan en ART: es lo que R8-4 dejaba por estrenar.
- La `.so` va sin comprimir y se mapea desde `base.apk`: por eso se busca por su posición en el APK y no por su nombre.

**Del «después»:**

- `sigaction` y `_exit` son símbolos importados de libc en las tres ABI: `libsigchain` puede interceptar el primero y ART va delante. «Comprobar ART» pasa con el recolector CMC.
- Los ANR siguen funcionando: el que hubo en local dejó su traza y su `reason=6`.
- El control y el «después» salen del mismo APK y de la misma `.so`.
- Sin cambio de manifiesto, permisos ni texto visible de Clavero. Un cierre nativo en *release* deja de llegar a Play vitals.

## Revisión Doctor Rust PhD

- No se toca `nucleo/`. En x86_64, el `asm!` de `nucleo/src/prueba_abort.rs` deja el valor en su registro hasta la señal: el informe lo tiene una vez, en *varint*.
- La autoprueba pasa en x86_64 sobre el perfil de *release*. No dice nada de aarch64 ni de armv7.
- Los LOAD de las `.so` de 64 bits, a 0x4000, también la de AndroidX, que `comprobar-so.sh` no mira.

**Del «después»:**

- Cada `unsafe` de `nucleo/src/cierre.rs` lleva su `SAFETY`. `zeroed` vale para `libc::sigaction`: enteros y un `Option` de puntero a función.
- `cerrar` no puede hacer *panic*: `wrapping_add`, porque *release* lleva `overflow-checks`.
- El fallo en nulo y la trampa van en `asm!`: desde Rust, la escritura en nulo sería comportamiento indefinido.
- Miri no ejecuta `sigaction` ni procesos hijos; el módulo queda fuera, con su motivo escrito.
- Los tests de `cierre` pasan también en aarch64 y armv7 bajo qemu. No sustituye a ART en arm64, que sigue sin medir.

## Textos para el Abogado Digital (revisión final)

Ninguno de la app: no cambia nada de lo que ve el usuario. Los textos nuevos son del arnés, que no se publica. El texto de R-16 es interno (R6-3).
