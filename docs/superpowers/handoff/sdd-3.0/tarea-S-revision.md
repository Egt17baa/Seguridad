# Revisión de la tarea S

**Veredicto: aprobada con cambios menores.** No hay nada crítico, alto ni medio, y no hace falta parar la CI. Ningún «sí» de S1 a S7 sale sin su medida. Los dos controles fallan de verdad. Pero la coletilla de S5 puede afirmar algo que no se ha medido, y algún «no» puede llevar un motivo falso. M-1 y M-2 deben arreglarse antes de copiar las respuestas a `sonda-google.md`, o anotarse allí.

La CI #176 (id 51076978348, commit `9e7a8555`) seguía en curso cuando la miré, sin esperarla. Del commit revisado a ese solo cambian el informe y `progress.md`.

## Hallazgos

**M-1 (Menor). S5 dice «no sale ninguna pantalla suya encima» sin haber podido mirar.** `sonda-google.sh:52` y `:233-240`.
- **Escenario:** `con_foco` acaba en `|| true` y da vacío si `dumpsys window` falla o no tiene el formato esperado. El propio informe dice que ese formato no está contrastado. `encima` ya empieza con el «no sale ninguna», así que se publica como un hecho.
- **Evidencia:** con un `adb` falso en el que `dumpsys window` siempre falla, sale «S5: sí, TalkBack se conecta y se apaga; no sale ninguna pantalla suya encima.»
- **Arreglo:** empezar con «no se ha podido mirar si sale una pantalla encima» y pasar a «no sale ninguna» solo si `con_foco` ha dado algún paquete.
- **La misma raíz en S7** (`:176`, `:184-185`): si el foco no se lee, «se abre, pero no se lee» se convierte en «no se abre». Son dos motivos que el plan pide separar. Falta un texto para «no se sabe si se abre».

**M-2 (Menor). S3 puede dar un motivo falso cuando lo que falla es la lectura.** `sonda-google.sh:141-156`.
- **Escenario:** el campo ya está tocado y todos los `uiautomator dump --windows` fallan (por ejemplo, porque la pantalla no llega a estar quieta). `n` sigue en 0. Si además `dumpsys input_method` no trae ninguna de las dos marcas, o falla, sale «el teclado no sale en la pantalla». Si las trae, sale «uiautomator no ve ningún nodo suyo».
- **Evidencia:** con el volcado fallando después del toque, sale «S3: no: el teclado no sale en la pantalla.», y el trabajo queda en verde.
- **Arreglo:** apuntar si algún volcado posterior al toque se ha leído, y distinguir «la pantalla no se ha podido leer después de tocar el campo». Distinguir también `vuelca` fallido de «no visible». Lo mismo en S4 (`:300`).

**M-3 (Menor). «Atrás» puede dar un «no» falso en S7.** `sonda-google.sh:188-197`.
- **Escenario:** el primer Atrás vuelve bien, pero ese volcado falla. El segundo Atrás cierra Clavero, y sale «Atrás no vuelve». Visto por lectura, no reproducido.
- **Arreglo:** antes de repetir Atrás, volver a leer unos segundos y pulsar solo si siguen viéndose nodos del selector.

**M-4 (Menor). Un fallo del guion al llegar a la primera pantalla parece un «no», y en verde.** `sonda-google.sh:318`.
- **Escenario:** si cambia `GUIDE_SKIP` o un paso de la guía, `abre_crea_tu_boveda` falla. S2, S3, S7 y S4 dicen «Clavero no llega a «Crea tu bóveda»». La causa concreta sale con `echo`, así que solo está en el registro y no en el resumen. El plan pide que un «no» no se confunda con un fallo del guion.
- **Arreglo:** como mínimo, `di` en lugar de `echo`. Mejor, que ese caso acabe en rojo después de las siete líneas, como los controles.

**I-1 (Info). El informe afirma algo inexacto.** `tarea-S-informe.md:67` dice «no se escribe nada en ningún campo».
- Si la «ñ» no tiene tecla propia, S4 mantiene pulsada la «n» y la suelta (`sonda-google.sh:304-311`). Eso puede escribir una «n» o una «ñ» en el campo de la maestra.
- No es un secreto, no se envía, no crea ninguna bóveda y no sale al registro.
- **Arreglo:** corregir la frase, o soltar con `CANCEL`.

**I-2 (Info). El test promete más de lo que comprueba.** `WorkflowHardeningTest.kt`, regla de `sonda-google.sh` en `emulatorScripts`.
- El comentario dice que nada de una ventana llega al registro, pero solo se buscan tres cadenas (`cat "$trabajo`, `di "$(cat` y `pull `). Un `sed -n p "$trabajo/ui.xml"` pasaría.
- La condición de los controles tampoco se fija: `false && control_roto+="S3, …"` pasaría, porque solo se exige el texto de la asignación.
- **Arreglo:** exigir las dos líneas enteras (`[ "$antes" = 0 ] || control_roto+=…` y el `if` de S7), con una copia alterada de cada una, y rebajar el comentario.

## Lo que está bien

- **Los otros trabajos:** el diff del YAML no borra ninguna línea. `fa0-08.sh`, `fa0-10.sh` y `esperar.sh` no cambian. `pantalla` sin argumentos manda la misma orden (solo un espacio de más). Los modos `4k` y `16k` son iguales. `autoprueba` solo añade casos y una línea de texto. `prueba-abort` no cambia.
- **Cada «sí»:** S1 exige las dos versiones. S2 exige `0x81` y la marca en todos los pares del paquete exacto. S3 y S4 exigen teclas del paquete de Gboard. S5 exige apagado, conectado y apagado. S6 exige eventos de Ajustes. S7 exige nodos del selector y la vuelta a Clavero.
- **Los controles, rotos a propósito:** la línea afectada dice «no: su control falla…», las demás líneas siguen saliendo y el guion termina con `::error::Control: S3…` o `S7…`. Moverlos al final (cambio 3 del informe) es correcto.
- **El reinicio de S4:** se comprueba con `/proc/uptime`, y un emulador sin reiniciar no pasa.
- **O-6 y permisos:** `contents: read`, sin entorno, secretos, caché ni subidas, y `persist-credentials: false`. Solo usa `checkout` y `download-artifact`, fijadas por commit. Es solo a mano y fuera de `main`. El emulador arranca con `-no-snapshot`. El test rechaza `actions/cache` y `|| true` en este trabajo.

## No comprobado

- El emulador real: la imagen, Gboard, TalkBack y el reinicio. Es lo que dirá la CI #176.
- El formato real de `dumpsys window` y los nombres de las teclas de Gboard.
- S4 más allá del corte por tiempo: mi `adb` falso no simula el reinicio, así que esa parte solo está leída.
- No he ejecutado `WorkflowHardeningTest`, solo leído. Su `jvm-check` corría en la CI #176.
- En mis pruebas anulé `comprobar_apk` e `instala`. El rechazo de un APK depurable solo está leído.
- Sí ejecuté `autoprueba` y `bash -n` en todos los guiones, en verde. El clon está borrado y no he cambiado nada en el árbol principal.

## Revisión experto-seguridad-cripto

- Sin vulnerabilidades ni criptografía en esta tarea.
- **Lo que sale al registro:** textos fijos, cuentas, versiones filtradas (`sonda-google.sh:65`), dos números en hexadecimal y el nombre de una tecla, con 40 caracteres imprimibles como mucho (`emulador.py`, `etiqueta_de_borrar`).
- Ninguna contraseña, ni inventada, ni ningún volcado. Los volcados van a `$trabajo` y se borran (`:324`). Los eventos se cuentan dentro del emulador (`:205-211`).
- El motivo del «no» de S4 puede llevar las últimas líneas del propio emulador, como ya hacía `esperar.sh`, y pierde el prefijo `::error::` (`:275`).
- La clave de subida no interviene: `comprobar_apk` exige la huella de la clave pública de prueba (`comun.sh:138`).
- M-1 y M-2 son de veracidad: lo no medido no se afirma.

## Revisión Ingeniero Móvil Senior

- S5 no usa `uiautomator` y apaga TalkBack en todos los casos (`:243`). S6 cierra el proceso que pudiera quedar (`:213`).
- S7 abre el selector desde Clavero, como pide el plan.
- **Tiempos:** S4 no empieza después de 960 s. Sumando sus esperas, cabe en los 30 minutos salvo que varias órdenes de `adb` se cuelguen hasta su tope.
- Pendientes de este apartado: M-2 y M-3.

## Revisión Doctor Rust PhD

No aplica: el commit no toca `nucleo/`, el puente ni ningún `unsafe`.

## Textos para el Abogado Digital (revisión final)

Ninguno publicado. Los textos solo salen en el registro y en el resumen de la CI, y nombran Gboard, TalkBack y paquetes de Google para decir qué se mide. O-6 se cumple en el trabajo y en los guiones.
