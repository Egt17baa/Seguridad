# 3.0, tarea S: el emulador de Google en la CI y su sonda (informe)

22-12-2026. Rama `ccr-ad702c64-hbv0n0`, desde `61c572b6`. Código en `c01e2829` y, tras la revisión, en el commit «3.0, tarea S: los arreglos de su revisión». Encargo: «Tarea S» de `docs/superpowers/plans/2026-12-22-clavero-3.0-parte-0-bis.md`.

**Estado:** terminada. La CI #176 dio seis «sí» y un «no», S4 (`sonda-google.md`). La revisión (`tarea-S-revision.md`) la aprobó con cambios, y están hechos (abajo). La CI #179 ejecutó los arreglos, en verde, y dio la causa de S4: la tecla está y se llama «N, tilde». `emulador.py` ya la reconoce; ese último cambio no se ha ejecutado en un emulador.

## La ronda de la revisión

Cada caso se vio primero en rojo, con el guion de antes, contra el `adb` falso.

| | Antes | Ahora |
|---|---|---|
| **M-1** | Sin poder leer el foco: S5 «no sale ninguna pantalla suya encima»; S7 «no se abre» | S5 «no se ha podido mirar si sale una pantalla encima»; S7 «no se ve ningún nodo suyo, y no se sabe si se abre» |
| **M-2** | Sin poder leer la pantalla tras el toque: «el teclado no sale en la pantalla» | «la pantalla no se ha podido leer después de tocar el campo». Si es `dumpsys` lo que falla, también lo dice. Vale para S3 y S4 (`sin_nodos`) |
| **M-3** | Reproducido: un volcado fallido tras el primer Atrás cerraba Clavero y daba «Atrás no vuelve» | Se vuelve a leer hasta cinco veces y solo se repite Atrás si lo último leído sigue siendo el selector |
| **M-4** | Clavero no llega a la primera pantalla: cuatro «no» y verde | Salen las siete líneas y el trabajo acaba en rojo, con la causa en el resumen |
| **I-1** | Al soltar la «n» se podía escribir una letra | Se suelta con `CANCEL`, y la frase de este informe está corregida |
| **I-2** | El test solo miraba el texto de los controles | Exige las condiciones enteras y la de M-4, con una copia alterada de cada una. El comentario ya no promete más de lo que comprueba |

**S4:** el registro de la #176 no permite saber la causa. La línea añade ahora lo que la distingue: `emulador.py fila` da cuántas teclas tiene la fila de la «a» y el nombre de la última, y salen la de borrar y los nodos antes y durante la pulsación. Con eso, la #179 la encontró.

**El nombre de las teclas (tras la #179):** `NOMBRES`, en `emulador.py`, es la única lista de nombres de la «ñ» y de la tecla de borrar, y la usan `tecla`, `borrar` y `fila`. `tecla … borrar` da también dónde está, para la 0b.7. En `autoprueba`, la disposición española con los nombres vistos falló primero y ahora pasa, junto con copias alteradas («N», «Ñ», «O, tilde», «Eliminar todo»…), que no se reconocen. Con «N, tilde», «Eliminar», «Delete» o el identificador quitados del código, o con «Ñ» añadida, `autoprueba` falla. Con el `adb` falso, S4 da «sí» con «N, tilde» y sigue dando «no» sin esa tecla.

**Probado en esta ronda:** `autoprueba`, `bash -n`, `shellcheck -S warning` y el `adb` falso con el caso bueno y los fallos de la ronda y de antes. `theEmulatorJobIsManualReadOnlyAndHasItsControls` falló primero y ahora pasa. En el árbol compartido, `WorkflowHardeningTest` tenía además dos tests en rojo de la 0b.3, que estaba a medias; no son de esta tarea ni están en su commit. Sobre un árbol limpio con solo lo confirmado, `./gradlew -p jvm-check test --tests 'app.seguridad.tools.*'` pasa entero, y `check-cabeceras.sh` también.

Lo que sigue es el informe de antes de la CI #176, con la frase de I-1 corregida.

## Qué hay

| Dónde | Qué |
|---|---|
| `arrancar.sh google` | `system-images;android-36;google_apis;x86_64`, páginas de 4 096 |
| `comun.sh:51`, `:152`, `:169`, `:180` | `pantalla_ventanas`, `abre_crea_tu_boveda`, `paquete_del_selector`, `prepara_gboard`. Las tres últimas salen con 1 y dicen por qué en la salida de errores; decide quien las llama |
| `emulador.py` | `tecla` y `editable`, del plan; y `borrar`, `cuantos`, `editor` y `lector`, que usa la sonda. Todas con casos en `autoprueba`. Los nombres de la «ñ» y de borrar, en `NOMBRES` |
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
- **Datos:** no se crea ninguna bóveda. S4 mantiene pulsada la «n» y la suelta con `CANCEL`, que no debería escribir nada; hasta la #176 la soltaba con `UP`, que pudo escribir una letra en el campo vacío de la maestra.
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
