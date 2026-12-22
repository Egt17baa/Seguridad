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

## Revisión experto-seguridad-cripto

- La clave de subida no puede llegar: `needs` y `if` del trabajo (`.github/workflows/build-apk.yml`, `emulador`) y la huella en `scripts/emulador/comun.sh`, `comprobar_apk`. El control de FA0-08 firma su copia con `app/debug.keystore`, que es pública.
- Un «no encontrado» nunca pasa por bueno: `scripts/emulador/fa0-10.sh`, las cuatro comprobaciones tras leer la línea; el contador se prueba antes (`emulador.py`, `autoprueba`).
- Sin datos en el log: solo textos fijos, recuentos, versiones y la línea del arnés. Ni `logcat`, ni tombstones, ni capturas (`WorkflowHardeningTest`, `emulatorScripts`). El tombstone se borra del *runner* al contarlo.
- Patrones y claves: ninguno real; los patrones se comparan con la fórmula del arnés en el test.
- Hallazgo para FA0-10: confirmado en API 36 x86_64 que quedan los tres sitios (pila, montón y registro).

## Revisión Ingeniero Móvil Senior

- `FLAG_SECURE` y la marca de accesibilidad de la app no impiden `uiautomator dump`; comprobado con las pantallas de Clavero y del arnés.
- Los textos se leen de las fuentes de Kotlin (`texto_de`), menos «Antes de empezar», «Entendido» y «Crea tu bóveda», que en el código no son constantes: si cambian, FA0-08 falla cerrado.
- Los diálogos de «no responde» se ocultan, porque la app descarta los toques bajo otra ventana (`SecureWindow`, `filterTouchesWhenObscured`).
- Con R8, `JNI_OnLoad`, el registro de los métodos nativos y la autoprueba funcionan en ART: es lo que R8-4 dejaba por estrenar.
- La `.so` va sin comprimir y se mapea desde `base.apk`: por eso se busca por su posición en el APK y no por su nombre.

## Revisión Doctor Rust PhD

- No se toca `nucleo/`. En x86_64, el `asm!` de `nucleo/src/prueba_abort.rs` deja el valor en su registro hasta la señal: el informe lo tiene una vez, en *varint*.
- La autoprueba pasa en x86_64 sobre el perfil de *release*. No dice nada de aarch64 ni de armv7.
- Los LOAD de las `.so` de 64 bits, a 0x4000, también la de AndroidX, que `comprobar-so.sh` no mira.

## Textos para el Abogado Digital (revisión final)

Ninguno: no cambia nada de lo que ve el usuario.
