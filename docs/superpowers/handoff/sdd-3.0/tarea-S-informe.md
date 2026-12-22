# 3.0, tarea S: el emulador de Google en la CI y su sonda (informe)

22-12-2026. Rama `ccr-ad702c64-hbv0n0`, desde `61c572b6`. Código en `c01e2829`. Encargo: «Tarea S» de `docs/superpowers/plans/2026-12-22-clavero-3.0-parte-0-bis.md`.

**Estado:** hechos los pasos 1 a 6. Faltan el 7 (la ejecución de la CI) y el 8 (`sonda-google.md`, con las respuestas y la línea en `progress.md`), que son de quien lanza la CI. **La sonda no se ha ejecutado nunca en un emulador:** aquí no hay KVM.

## Qué hay

| Dónde | Qué |
|---|---|
| `arrancar.sh google` | `system-images;android-36;google_apis;x86_64`, páginas de 4 096 |
| `comun.sh:51`, `:152`, `:169`, `:180` | `pantalla_ventanas`, `abre_crea_tu_boveda`, `paquete_del_selector`, `prepara_gboard`. Las tres últimas salen con 1 y dicen por qué en la salida de errores; decide quien las llama |
| `emulador.py` | `tecla` y `editable`, del plan; y `borrar`, `cuantos`, `editor` y `lector`, que usa la sonda. Todas con casos en `autoprueba` |
| `sonda-google.sh` | Las siete líneas y los dos controles |
| `build-apk.yml:1025` | El trabajo `emulador-campo`, al final, calcado de `emulador-16k`: a mano, fuera de `main`, `contents: read`, sin secretos ni subidas |
| `WorkflowHardeningTest` | La regla del trabajo, la del modo, la de la sonda y sus copias alteradas |

`emulador`, `emulador-16k` y `prueba-abort` no cambian. De lo que comparten solo se ha tocado `pantalla` (`comun.sh:46`), que sin argumentos manda la misma orden que antes, y `emulador.py autoprueba`, que comprueba más cosas.

## Cómo da las siete respuestas

- Cada línea sale en el registro en cuanto se sabe. Al final van las siete, en orden, en el resumen de la ejecución.
- Un «no» lleva su motivo y no para la sonda. S2 y S3 comparten el mismo toque; S7, S6 y S5 no dependen de ellas. S4 va la última porque reinicia el emulador.
- El trabajo queda en **verde** con las siete respuestas, sean las que sean. Queda en **rojo** si falla un control, si falta una respuesta («Es un fallo del guion, no un «no»») o si el emulador no llega a arrancar. En ese último caso no hay ninguna línea S.
- Los topes: 45 s por espera. S4 no empieza después de 960 s, para que el límite de 30 minutos no la corte sin respuesta.

## Cambios sobre el plan

1. **El idioma (S4).** El plan ponía solo `persist.sys.locale`. Android guarda también el ajuste `system_locales` y, si está, ese manda al arrancar (`Settings.java`, `adjustConfigurationForUser`, `android16-release`). Se ponen los dos, y después de reiniciar se mira `am get-config`: si no está en español, el «no» lo dice.
2. **El reinicio (S4).** Justo después de `adb reboot`, `sys.boot_completed` todavía vale 1 y `esperar.sh` daría por bueno el arranque anterior. Se espera a que deje de valer 1 y después se comprueba con `/proc/uptime` que se ha reiniciado.
3. **Los controles fallan al final, no en el acto.** El plan dice que paran la sonda; el encargo pide las siete respuestas en una ejecución. La línea afectada responde «no: su control falla…», las demás se miden, y el trabajo acaba en rojo con `falla "Control: …"` (`sonda-google.sh:331`). El resultado es el mismo: nunca se da por buena.
4. **La tecla de borrar.** No he podido confirmar cómo la llama Gboard. Se busca por seis nombres y, si no, por el final de su identificador (`key_pos_del`, sin confirmar). Solo sale el nombre de la tecla.
5. **S7 tiene un cuarto motivo:** «se abre y se lee, pero Atrás no vuelve».
6. **`prepara_gboard`** elige Gboard con `ime set` si a los 15 s Android no lo ha elegido solo.
7. **El asunto del commit,** el del encargo («3.0, tarea S: …»), no el del paso 7 del plan.

## Probado aquí

- **Rojo y verde:** `WorkflowHardeningTest` falló primero con «no emulador-campo job», y `autoprueba` con `busca_tecla` sin definir. Después, `./gradlew -p jvm-check test --tests 'app.seguridad.tools.*'` en verde. En la primera pasada, `EarlyExitPipeTest` rechazó un `head -n 1` mío en `comun.sh`; está arreglado.
- `bash -n` en todos los guiones, `shellcheck -S warning` sin avisos, `check-cabeceras.sh` en verde y el YAML se lee.
- **La sonda entera contra un `adb` falso,** escrito para esto, que no se guarda en el repositorio: el caso bueno da siete «sí». Con 19 combinaciones de fallos, cada «no» sale con su motivo y las demás líneas responden, también con seis fallos a la vez. Los dos controles, rotos a propósito, dan rojo, y las siete líneas salen. Un APK depurable se rechaza antes de empezar.
- **Lo que eso no prueba:** el `adb` falso contesta lo que yo creo que contesta Android. Los formatos de `dumpsys input_method` y `dumpsys accessibility` y los ajustes del idioma están contrastados con el código de Android 16; el de `dumpsys window` y los nombres de las teclas de Gboard, no.

## Lo que solo puede decir la CI

- Que la imagen arranque en el *runner* con 4 GB de datos y acepte `adb root`.
- Las siete respuestas.
- Que el emulador vuelva después de `adb reboot`.
- Que `emulador`, `emulador-16k` y `prueba-abort` sigan en verde con `comun.sh` cambiado.

## Cómo se lanza y cuánto tarda

*Actions → Build APK → Run workflow*, con la rama `ccr-ad702c64-hbv0n0`. No se puede lanzar suelto: el flujo entero corre a la vez, y `emulador-campo` solo espera a `build`.

En la CI #174, `build` tardó 11 min 28 s y `emulador-16k`, 3 min 27 s. Con el adb falso, la sonda tarda unos 25 s, que no sirven de medida. **Estimación, sin medir:** de 6 a 12 minutos de `emulador-campo` si casi todo es «sí», así que unos 20 o 25 desde que se lanza. Tope: 30 minutos la sonda y 60 el trabajo.

Para `sonda-google.md` (paso 8), el resumen de la ejecución trae la revisión de la imagen, lo que tardó en arrancar, el disco libre al principio y al final, lo que tardó la sonda y las siete líneas.

## Pendiente

- El README (líneas 159 y 169) enumera los trabajos de la CI y no nombra `emulador-campo`. No estaba en los archivos de la tarea. Propuesta: en la pasada de documentos de 0b.10.

## Revisión experto-seguridad-cripto

- **Qué se protege:** la clave de subida y que no salga nada de una pantalla. El trabajo no tiene entorno ni secretos (`WorkflowHardeningTest.kt:358`), y `comprobar_apk` rechaza un APK que no lleve la clave pública de prueba.
- **Lo que sale al registro:** textos fijos, cuentas, dos versiones filtradas a `[A-Za-z0-9._-]`, los dos números del campo y el nombre de una tecla, con 40 caracteres imprimibles como mucho (`emulador.py:172`). Si el emulador no vuelve de reiniciar, el motivo es el mensaje de `esperar.sh`, que ya incluía las últimas líneas del propio emulador. Los volcados se quedan en `$trabajo` y se borran al acabar; los eventos se cuentan dentro del emulador.
- **Datos:** no se escribe nada en ningún campo ni se crea ninguna bóveda.
- **O-6 del Abogado:** la imagen no se guarda en la caché ni en artefactos; el test rechaza cualquier otra acción y `pull` en la sonda. Los archivos de Gboard y de TalkBack no se leen.
- **Controles:** los de S3 y S7, vistos fallar con el `adb` falso. S5 exige además que TalkBack esté apagado antes de encenderlo.
- Sin hallazgos. No hay criptografía en esta tarea.

## Revisión Ingeniero Móvil Senior

- S5 no usa `uiautomator`, que apagaría TalkBack mientras está conectado, y lo deja apagado diga lo que diga (`sonda-google.sh:223`).
- S6 mata el `uiautomator events` que pudiera quedar: uno vivo impediría todos los volcados siguientes.
- S7 se abre desde Clavero, no con `am start`. Antes de S7 y en S4, Clavero se abre en un proceso nuevo, sin teclado en pantalla: «Atrás» para esconderlo podría cerrar la app.
- S2 solo cuenta los bloques de `EditorInfo` con el paquete exacto de Clavero y con campo de texto (`emulador.py:188`), y exige que todos cumplan.
- **Riesgo con nombre:** si Gboard nombra sus teclas de otra manera (por ejemplo «Q»), S3 dirá «no» con el número de nodos que sí ve. Eso distingue un teclado que no se lee de una etiqueta que no se conocía.

## Revisión Doctor Rust PhD

No aplica: no se toca `nucleo/`, el puente ni ningún `unsafe`.

## Textos para el Abogado Digital (revisión final)

Ninguno publicado. Los del trabajo salen solo en el registro y en el resumen de la CI. Nombran Gboard, TalkBack y los paquetes de Google para decir qué se mide.
