# Revisión del cierre sin informe

**Rango:** `714533ab..54e71e78` (rama `local/emulador`). **Fecha:** 22-12-2026. Revisión independiente y de solo lectura. Las pruebas se hicieron en un clon en `/tmp/claude-0/s/660241588741/scratchpad/rev-cierre`, sin Gradle ni emuladores.

## Resumen

- **0 Críticos, 0 Importantes, 7 Menores y 6 Info.**
- El mecanismo es sólido: el manejador es mínimo, está en las tres `.so` de Android y no está en la de linux.
- ART va delante de la guarda. Lo dice la fuente y lo confirma una medida del implementador en API 36 (punto 1).
- No he encontrado ningún caso en que la guarda mate la app y ART lo hubiera resuelto. En Android 8 a 15 y en ARM con ART no está medido.
- **La puerta FA0-10 sigue abierta.** Falta la CI con el control y el «después» en la misma ejecución.
- La unión con `ccr-ad702c64-hbv0n0` (`babda7a7`) sale sin ningún conflicto, y el núcleo unido pasa.

| Id | Severidad | Asunto | Dónde |
|---|---|---|---|
| CSI-1 | Menor | Tres detectores dan 0 si no pueden leer; FA0-08 y `emulador-16k` no tienen control para ellos | `scripts/emulador/comun.sh:73-81` |
| CSI-2 | Menor | «Comprobar ART» no demuestra que ART haya usado señales | `scripts/emulador/fa0-10.sh`, bloque ART; `ComprobarArt.kt` |
| CSI-3 | Menor | La línea «Android no tiene ningún informe de él» no prueba nada por sí sola | `PruebaAbortActivity.kt:118-125` |
| CSI-4 | Menor | FA0-08 puede dar un rojo falso por el cierre de otro proceso | `scripts/emulador/fa0-08.sh:47`, `:81-83`; `comun.sh`, `sin_informe` |
| CSI-5 | Menor | «`libc` ya venía en la `.so`» solo es cierto en arm64 | `nucleo/Cargo.toml:23-24` |
| CSI-6 | Menor | Un comentario de la app ha dejado de ser cierto | `SeguridadApp.kt:55` |
| CSI-7 | Menor | Nada comprueba la guarda en las `.so` ARM de *release* | `scripts/nucleo/comprobar-so.sh` |
| CSI-8 a CSI-13 | Info | Véase abajo | |

## Lo ejecutado

| Prueba | Resultado |
|---|---|
| `cargo fmt --check`, `cargo clippy --all-targets --all-features` con pedantic, clippy de arm64-android en *release* | Bien (solo el aviso de `subtle` sin usar, que no es de esta tarea) |
| Tests de `cierre` en x86_64 | 6 de 6 con `prueba-abort` |
| Los mismos en aarch64 y armv7 con qemu, en *release* | 5 de 5 en cada uno |
| `cargo deny check` | Bien |
| `.so` de *release* de las tres ABI y `comprobar-so.sh` | Las tres pasan; importan `sigaction`, `sigfillset` y `_exit` de `@LIBC` |
| Desensamblado de arm64 | El manejador es prólogo, `add w0, w0, #0x80` y `bl _exit`. Hay 8 llamadas a `sigaction`: 6, 7, 8, 4, 11, 16, 31 y 5 |
| `.so` de linux | Ni símbolos de `cierre` ni importa `_exit`, `sigaction` o `sigfillset` |
| `.so` con `--features prueba-abort` | `comprobar-so.sh` la rechaza por su marcador |
| 6 mutaciones de `cierre.rs` | 5 en rojo; la de la máscara vacía sobrevive (CSI-10) |
| `sin_informe` con un `adb` falso, 5 casos | CSI-1 y CSI-8 |
| La excepción de `logcat`, con su regla pasada a Python, y 4 mutaciones | Las 4 en rojo |
| Unión con la rama de la 1.9 bis | Punto 7 |

**Leído, no ejecutado:** los tests de Kotlin y la app. También AOSP: `sigchain.cc`, `NativeTombstoneManager.java`, `ApplicationExitInfo.java` y `ProcessList.java` en `main`, y `BootReceiver.java` y `DropboxRateLimiter.java` en `android-16.0.0_r1`.

## 1. `cierre.rs`

**`unsafe` y SAFETY.** Correctos.
- `zeroed` vale para `libc::sigaction`.
- `accion` y `anteriores` viven durante cada llamada.
- `cerrar` tiene la firma de `SA_SIGINFO`.
- La escritura en nulo va en `asm!`, así que no es comportamiento indefinido de Rust.

**Seguridad en una señal.** `_exit` es la única llamada. No hay reservas, cerrojos ni *panic* (`wrapping_add`, comprobado en el desensamblado).

**Pila alternativa.** Quitar `SA_ONSTACK` pone en rojo el caso «pila». En Android la pila alternativa la pone bionic en cada hilo, sea de ART o de Rust (de memoria, no lo he leído ni medido).

**Convivencia con ART.**
- `SignalChain::Handler` llama primero a los manejadores de ART y vuelve si lo resuelven. Después va `android_handle_signal` (GWP-ASan recuperable) y al final el de la app.
- La guarda solo corre cuando ART ya ha dicho que el fallo no es suyo.
- Si ART falla dentro de su propio manejador, `sigchain` pasa el fallo al de la app. Eso también habría sido un cierre sin la guarda.
- Hay una prueba indirecta y fuerte de que `libsigchain` intercepta la llamada desde la `.so` de la app. Con `debug.ignoreappsignalhandler=1` el informe volvió (informe de la tarea, §7.3), y ese modo solo existe en el `sigaction` de `libsigchain`. Es una sola medida, en API 36 x86_64.

**Orden.** La guarda se instala tras el *hook* de *panic* y antes de `registrar`, es decir, antes de que entre un secreto.

**Doble carga.** Repetir `instalar` no cambia nada en *release*. Con `prueba-abort`, `OnceLock::set` conserva los manejadores del principio, que es lo correcto.

**Si `sigaction` falla.** La app sigue sin guarda y sin avisar. Está decidido y documentado en `jni.rs`, y lo acepto.

## 2. La `.so` de linux y las variantes de prueba

- La llamada va bajo `#[cfg(target_os = "android")]`. La `.so` de linux no lleva el código (comprobado con `nm`).
- `restaurar` y los modos solo existen con `prueba-abort`. `comprobar-so.sh` se aplica al APK de *release*, a la `.so` de la CI y al AAB (`build-apk.yml:172`, `:421-423`, `:817`).
- No veo camino para que `prueba-abort` o `canario` lleguen a lo publicado.

## 3. Efectos de cerrar con `_exit`

- **Guardados.** `writeBytesAtomically` escribe en un temporal, hace `fsync` y renombra. Un `_exit` a mitad deja el archivo viejo o el nuevo, igual que cualquier muerte del proceso. No hay regresión.
- **Copias.** Una copia a medias queda como temporal, igual que antes con un cierre nativo.
- **Descifrados en caché.** `borrarRestos` y `wipePkTemp` corren en el siguiente arranque, no al cerrar. También es igual que antes.
- **Lo que ve el usuario.** Es de esperar que la app desaparezca sin el diálogo «se ha detenido», y que Android no la cuente como app que falla una y otra vez. No está medido: el informe lo reconoce para el diálogo, y no menciona lo segundo (CSI-12).

## 4. Hallazgos en los scripts y el arnés

### CSI-1 (Menor). Tres detectores confunden «no se puede leer» con «no hay nada»

- **Dónde:** `comun.sh`, `hay_tombstones`, `en_dropbox` y `senales_fatales`.
- **Qué pasa:** la orden es `ls … | wc -l`, `ls … | grep -c` o `logcat … | grep -c`. Si `ls` o `logcat` falla, sale «0», que es un número válido, y `cuenta` no se queja. El informe afirma lo contrario («Un detector que no se puede leer falla»).
- **Reproducido:** con un `adb` falso, sin `/data/tombstones`, sin DropBox y sin `logcat`, `sin_informe` termina bien y dice «ningún tombstone, ninguna línea «Fatal signal» y ninguna entrada nueva en DropBox». Con `adb` caído o colgado sí falla.
- **Alcance:**
  - En `fa0-10.sh` lo tapa el control de la misma ejecución.
  - En `fa0-08.sh` y en todo `emulador-16k`, que es otra imagen, esos detectores no tienen control. La regla de R6-4 es que un detector que no salta en el control invalida la ejecución.
- **Por qué no es Importante:** `sin_informe` exige además `reason=1` y `status=134` de ese PID, que es prueba positiva de la guarda.
- **Arreglo:**
  - Que la lectura falle por sí misma: `f="$(ls /data/tombstones/)" || exit 1; printf '%s' "$f" | grep -c .`, y lo mismo con DropBox. Con `logcat`, exigir antes que el registro tenga alguna línea.
  - En `emulador-16k`, provocar antes un cierre con informe (un `kill -ABRT` a un proceso sin la guarda) y exigir que los tres detectores lo vean.
  - Fijar en `WorkflowHardeningTest` las definiciones de `hay_tombstones` y `en_dropbox`. Hoy se pueden cambiar por `echo 0` sin que el test lo vea.

### CSI-2 (Menor). «Comprobar ART» no demuestra que haya habido señales

- **Qué pasa:** si el código corre interpretado, los nulos y la pila se comprueban sin `SIGSEGV`, y la prueba pasa sin tocar la guarda. Solo se mira que `compile` diga «Success». La pasada local, sin compilar antes, por tanto prueba poco; el documento sí dice que fue así.
- **Arreglo:** después de compilar, exigir que `dumpsys package` dé el estado `speed` para el paquete, y escribirlo en el log. En `fa0-10-abort.md` §5, decir que la pasada local no asegura que ART usara señales.

### CSI-3 (Menor). La línea de la app dice más de lo que sabe

- **Qué pasa:**
  - `NativeTombstoneManager.matches` solo une un informe a un cierre con `REASON_CRASH_NATIVE`. Un cierre `EXIT_SELF` no lleva traza de tombstone, aunque exista uno.
  - Si existiera, Android lo daría como **otra** entrada, con `REASON_CRASH_NATIVE`. La app solo mira la más reciente (`maxByOrNull`) y no la vería.
- **Alcance:** en el emulador lo cubre `/data/tombstones`, leído como root. En la prueba de arm64 en un móvil real no hay root, y `fa0-10-abort.md` §4 da esa línea como «lo que se busca».
- **Arreglo:** buscar en toda la lista un `REASON_CRASH_NATIVE` con el mismo PID y pasarlo como `hayInforme`. Cambiar el texto a «Android no da a la app ningún informe de él.» El texto está en `InformeDeCierre.kt`, en `fa0-10.sh` y en su test.

### CSI-4 (Menor). Posible rojo falso en FA0-08

- **Qué pasa:** `fa0-08.sh:81` cuenta solo los tombstones de Clavero, porque «un servicio del emulador puede cerrarse solo». Luego `sin_informe` exige `/data/tombstones` vacío del todo y DropBox sin cambios de nadie. El vaciado se hace al principio (`:47`), no antes del `kill`.
- **Consecuencia:** el cierre de cualquier servicio pone el trabajo en rojo. Es más fácil con `google_apis_ps16k`, y R6-3 mandaría parar sin motivo.
- **Arreglo:** repetir `rm -f /data/tombstones/*` justo antes de `kill -ABRT`, y que el mensaje de fallo diga cuántos nombran el paquete.

**Comprobado y descartado:**
- **DropBox como detector.** Android 16 limita a 6 entradas por proceso y tipo cada 10 minutos. El control gasta 3, y el primer informe del «después» ya para el script, así que el detector sigue vivo. No conviene subir el control a más de 5 veces.
- **Tiempo agotado y cierre ausente.** Los dos fallan cerrado.

## 5. El flujo de CI

- **`emulador-16k`:** solo a mano y fuera de `main`, `contents: read`, sin entorno ni secretos, `needs: [build]`, tope de 60 min.
- **Acciones:** `checkout` y `download-artifact`, con los mismos SHA que en el resto del archivo.
- **Excepción de `logcat`:** es tan estrecha como dice. Solo quita esa orden exacta. Quitar `-c`, cambiar de búfer, añadir otra orden o encadenar otro `logcat` da rojo. No cubre `dumpsys dropbox --print` ni `cat` de un tombstone, que ningún script usa hoy.

## 6. `libc`, licencias y documentos

### CSI-5 (Menor). «Ya venía en la `.so` con otras dependencias»

- **Qué pasa:** con `cargo tree -i libc` sobre `714533ab`, `libc` solo entraba en arm64, por `cpufeatures`. En x86_64 y armv7 no estaba.
- **Lo que sí es cierto:** no entra ningún crate nuevo en `Cargo.lock`, y `NOTICE:121` lo atribuye (0.2.191, Apache-2.0). No cambia la licencia ni `deny`.
- **Arreglo:** «Ya estaba en `Cargo.lock` y en la `.so` de arm64 (por `cpufeatures`)».

### CSI-6 (Menor). Comentario falso

- **Qué pasa:** `SeguridadApp.kt:55` dice «its JNI_OnLoad only registers the native methods». Ahora también cambia los manejadores de ocho señales de todo el proceso.
- **Arreglo:** añadir «and, on Android, installs the guard of cierre.rs».

### CSI-7 (Menor). La guarda no se comprueba en las `.so` ARM de *release*

- **Qué pasa:** en x86_64 la prueba FA0-08. En arm64 y armv7 solo hay un test de fuente. Hoy está en las tres (comprobado).
- **Arreglo:** que `comprobar-so.sh` exija que la `.so` importe `sigaction`, `sigfillset` y `_exit`. Antes, confirmar que ninguna otra parte los importa; en la `.so` de linux no están.

**Queda sin medir, y los documentos lo dicen:**
- arm64 y armv7 con ART, y Android 8 a 15;
- el «después» con KVM, y la imagen de 16 KB con KVM;
- el diálogo del sistema;
- dónde y cómo quedan los informes en reposo.

## 7. La unión con `ccr-ad702c64-hbv0n0`

- **Conflictos:** ninguno. Git une solo `build-apk.yml`, `Cargo.lock`, `Cargo.toml` y `nucleo/README.md`. `WorkflowHardeningTest`, `NucleoFuenteTest` y `lib.rs` solo cambian en un lado.
- **Sobre el árbol unido:**
  - `fmt`, `clippy -D warnings` y `cargo deny --locked`: bien.
  - Tests con `prueba-abort`: 90, 0 fallos.
  - `check-cabeceras.sh` y `comprobar-twofish.sh`: bien.
- **La regla nueva** «ningún otro `.rs` de `nucleo/src` usa `libc::`» se cumple también con la 1.9 bis.
- **Falta ejecutar sobre la unión:** la suite de Kotlin (`CrateLicensesTest`, `LicenciaGplTest`, `WorkflowHardeningTest`, `NucleoFuenteTest`), `jvm-check` y la CI.

## Info

- **CSI-8.** `comun.sh:95` y `fa0-10.sh:88`: `reason=1 ` también casa con `subreason=1 `. Reproducido con una línea inventada (`reason=2 … subreason=1 … status=134`), que pasa. En Android no parece posible. Arreglo: poner un espacio delante, ` reason=1 `, y ajustar la cadena del test.
- **CSI-9.** `WorkflowHardeningTest` no fija el fallo «el detector de tombstones no ve el que hay» de `fa0-10.sh`; los otros dos sí. Añadirlo.
- **CSI-10.** Cambiar `sigfillset` por `sigemptyset` no lo ve ningún test de Rust, solo `NucleoFuenteTest`. Basta, porque el manejador sale enseguida.
- **CSI-11.** `libc` se declara para todos los sistemas, y solo se usa en Android y Linux. Podría ir en `[target.'cfg(any(target_os = "android", target_os = "linux"))'.dependencies]`. Opcional.
- **CSI-12.** Conviene apuntar junto a R-16 que un cierre nativo ya no se ve en Play vitals ni, probablemente, en un diálogo. Un fallo repetido en un móvil solo se sabrá si el usuario lo cuenta.
- **CSI-13.** En arm64, ART usa además señales para las suspensiones, y el emulador x86_64 no las ejercita. La primera prueba en un arm64 real sigue siendo puerta de la etiqueta.

## Veredicto

**Se puede unir, con cambios menores.** No hay motivo de parada según R6-3 en lo que he podido comprobar.

1. **Antes de lanzar la CI:** CSI-1, CSI-2 y CSI-4. Así el verde vale lo que dice y no sale un rojo ajeno.
2. **En la misma ronda:** CSI-3, CSI-5, CSI-6, CSI-7, CSI-8 y CSI-9. Son cambios de pocas líneas.
3. **La puerta FA0-10 no se cierra** hasta ver en verde, sobre el commit unido, `emulador` con el control y el «después». `emulador-16k` puede pasar a la 4 bis según R6-7.

## Revisión experto-seguridad-cripto

- La guarda reduce una exposición real: memoria del núcleo en el informe, vista en el control de la CI (`fa0-10-abort.md` §5). No la presenta como borrado de memoria (`nucleo/src/cierre.rs:11-12`).
- Está puesta antes de que exista un secreto (`nucleo/src/jni.rs`, `JNI_OnLoad`).
- Quitarla en la app publicada no es posible sin la *feature* de prueba, que `scripts/nucleo/comprobar-so.sh:52` rechaza (ejecutado). `adb` con `debug.ignoreappsignalhandler` sí la anula, y R-16 lo dice.
- Los residuos de R-16 coinciden con la fuente (`sigchain.cc`).
- El log no saca datos: solo recuentos y textos fijos (`scripts/emulador/comun.sh:73-81`).

## Revisión Ingeniero Móvil Senior

- MASVS-STORAGE mejora: no se crea un archivo del sistema con memoria de la app. Se pierde diagnóstico de fallos nativos (CSI-12).
- Los guardados son atómicos (`app/src/main/java/app/seguridad/core/AtomicFile.kt`), y los restos se borran al arrancar (`app/src/main/java/app/seguridad/Arranque.kt:24-29`).
- Sin cambios de manifiesto, de permisos ni de componentes.
- «Comprobar ART» necesita demostrar que el código estaba compilado (CSI-2).
- La lectura en el móvil necesita mirar todos los cierres (CSI-3), porque es la que se usará en arm64.

## Revisión Doctor Rust PhD

- Cada `unsafe` de `nucleo/src/cierre.rs` tiene un SAFETY correcto. No he encontrado comportamiento indefinido.
- El manejador no puede hacer *panic* ni reservar (desensamblado de arm64).
- `OnceLock` solo existe con `prueba-abort`, y nunca se toca desde el manejador.
- Los tests con un proceso hijo son buenos: 5 de las 6 mutaciones los ponen en rojo, y pasan en aarch64 y armv7 con qemu.
- Miri no puede ejecutar este módulo, y está dicho en `cierre.rs:28-30`. No lo he lanzado.
- Los segmentos LOAD de las tres `.so` siguen a 16 KB, y la única exportación es `JNI_OnLoad`.

## Textos para el Abogado Digital (revisión final)

1. Ningún texto visible de Clavero cambia. Los del arnés no se publican, incluida la propuesta de CSI-3.
2. El texto nuevo de R-16 es interno. Si llega al README o a las notas, no puede decir «probado» más allá de un emulador con Android 16 x86_64.
3. Si algún día se cuenta la guarda, no se puede decir que «borra» los secretos ni que Android «nunca» guarda un informe.
4. `libc` 0.2.191 ya está atribuido en `NOTICE:121`. No hace falta ninguna atribución nueva.
