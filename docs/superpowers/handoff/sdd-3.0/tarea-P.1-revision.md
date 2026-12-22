# Revisión de la tarea P.1

Commit `6bc205a7`, revisado sobre una copia propia, ya borrada. No he cambiado nada en los árboles.

**Veredicto: aprobada con cambios. Ningún Crítico; 2 Importantes, 1 Medio y 2 Menores.**
- La comparación byte a byte, la actualización y la procedencia del APK están bien hechas. Sus controles fallan por su motivo.
- Antes de usarla como puerta de la parte 2 hay que arreglar I-1 e I-2. Las dos dan verde sin haber probado algo que el verde da a entender.

## Hallazgos

**I-1. Importante. Nada comprueba que la 3.0 escriba en disco una bóveda que se pueda volver a abrir** (`subida.sh`, `segunda_entrada`; también `caso_c`).
- **Escenario:** la 3.0 abre la bóveda, hace la copia y «guarda» la segunda entrada, pero el archivo no se escribe o queda mal. El guion pulsa «Bloquear» y desbloquea en el mismo proceso.
- **Evidencia en el código:** `unlockLocked` usa la `vault` que ya está en memoria (`VaultStore.kt:807`). El archivo solo se lee en `load()`, y solo desde `Loading` (`VaultStore.kt:488-494`).
- **Evidencia al ejecutar:** con el `adb` falso y un fallo nuevo, «la versión nueva no escribe nada en disco», sale 0 y «Casos A, B y C: bien».
- El informe dice «guarda y vuelve a abrir la bóveda». Eso solo es cierto en memoria.
- **Arreglo:**
  - En `segunda_entrada`, después de «Bloquear», llamar a `abre` (`am force-stop` y arranque) antes de `abre_con`.
  - En `caso_c`, lo mismo tras «Seguir sin copia»: cerrar, abrir con la maestra, ver la entrada y ver que no se vuelve a preguntar.
  - Exigir en el test un `abre` dentro de `segunda_entrada`.

**I-2. Importante. «Con sus datos» se reduce a un título** (`subida.sh`, `crea_entrada`).
- **Escenario:** la entrada es una nota con solo el nombre, y después de actualizar solo se busca ese nombre en la lista. Si la 3.0 perdiera el contenido, saldría verde.
- La comparación byte a byte no lo cubre: mira la copia, no lo que la 3.0 enseña.
- **Arreglo:** escribir también un texto inventado en las notas. Tras actualizar, y otra vez tras cerrar y abrir (I-1), entrar en la entrada y comprobarlo. Basta con el caso A.

**M-1. Medio. El test que protege los guiones mira que las líneas estén, no que obliguen** (`WorkflowHardeningTest.kt`, `updateScripts`).
- He ejecutado la clase ya compilada en el árbol, contra copias alteradas. Sin alterar, da verde.
- **De 17 alteraciones, 15 siguen en verde:**
  - En `subida.sh`:
    - no exigir la comparación de la copia;
    - no exigir `firstInstallTime`;
    - no exigir que suba el `versionCode`;
    - tolerar un `install -r` fallido;
    - `mira` siempre «sí»;
    - `copias_de_antes` que no exige nada;
    - `trae` sin comparar sumas;
    - sin `comprobar_apk`;
    - `exit 0` antes de los casos;
    - `trap … exit 0`.
  - En `apk-2.1.2.sh`: cambiar `falla` por `di` (o `true ||`) en la suma, la huella, el `versionCode`, el commit y las entradas.
- Solo ve dos: `caso_b || true` y volcar la pantalla al registro.
- Los guiones de hoy están bien. El riesgo es que una edición futura vacíe la puerta sin que nada avise, y se usa en las partes 2, 3 y 7.
- **Arreglo:** exigir las líneas enteras con su `|| falla` o `|| aqui_falla`, como ya se hace con `comun.sh`. Además, fijar `mira` y `trae` exactas, prohibir `exit 0`, y añadir estas copias alteradas al test.

**m-1. Menor. El título inventado sí sale al registro cuando falla.**
- La cabecera de `subida.sh` dice «never a title or a password» y el informe dice que no sale ningún título.
- **Evidencia:** «en 6 s no se ha visto «Prueba-uno» de Clavero», en la salida y en el resumen de 3 de mis fallos provocados (`nombre_de`).
- Es un texto fijo del guion, no algo leído de la bóveda, así que no es una fuga.
- **Arreglo:** corregir la frase, o decir «la primera entrada».

**m-2. Menor. Un verde no dice qué APK nuevo se probó.**
- `comprobar_apk` mira el paquete, la clave, que no sea depurable y el núcleo. No enseña su suma ni su versión, y en este commit `versionName` es todavía 2.1.3 (`app/build.gradle.kts:42`).
- El APK sale del `build` de la misma ejecución, así que hoy no hay riesgo de que sea otro.
- **Arreglo:** escribir en el resumen su SHA-256 y su `versionCode`, para poder citarlo al cerrar cada parte.

## Lo que sí aguanta

- **Lecturas fallidas:** ningún volcado fallido se toma por un «no». Sin ninguna lectura sale rojo y lo dice; un archivo que no llega entero, también.
- **Es una actualización:** cambiar la fecha de instalación da rojo. El único `uninstall` está en `desde_cero`.
- **`adb` falso:** es una copia del que escribió el autor, con cuatro fallos míos.
  - Un recorrido entero, bien.
  - 12 fallos provocados: 11 en rojo por su motivo; el duodécimo es I-1. Entre los rojos están perder los datos al actualizar, perder la primera entrada al bloquear, repetir la pregunta, copia distinta, copia en C, ninguna copia en A y firma aceptada.
- **Procedencia, con el APK real descargado aquí:** salida 0, con 460 entradas iguales.
  - Servido otro APK, o una página de error, falla la suma.
  - Con la suma cambiada a la del otro APK, falla la huella.
  - Con el `versionCode` o el commit cambiados, falla cada uno por lo suyo.
  - Los dos controles fallan al anularlos.
- **Qué se vuelve a firmar:** solo una copia del APK publicado, con `app/debug.keystore`, que es pública, y solo con firma v2. La clave de subida no interviene.
- **Trabajo de la CI:** manual, fuera de `main`, con `contents: read`. Sin entorno, secretos, caché ni artefactos que suban nada, y `persist-credentials: false`.
- **Registro:** ninguna maestra en las salidas ni en los resúmenes de mis ejecuciones. Los volcados, la bóveda y la copia se borran al salir.

## Fragilidad: rojos sin fallo real

Vistos leyendo el código, sin provocarlos. Ninguno puede dar un falso verde.
- GitHub sin servicio al descargar, u otra revisión de la imagen de Google que cambie los textos del selector.
- La carpeta por defecto del selector de guardar: si se abre donde no se puede escribir, «Save» queda apagado y falla a los 90 s.
- `find` devuelve error si un archivo desaparece mientras recorre el almacenamiento, y `cuenta` lo trata como fallo. Conviene un reintento.
- El bloqueo de Clavero es de 5 minutos por defecto (`Settings.kt:45`), así que hay margen en los selectores.

## Lo no comprobado

- La CI y cualquier Android real: no la he esperado. Los selectores, los campos de Compose e `input text` quedan para ella.
- El `adb` falso prueba la lógica del guion, no que las pantallas sean así.
- La clase del test que ejecuté es la compilada en el árbol, donde hay cambios sin confirmar de otro agente. No la he recompilado desde `6bc205a7`.
- No he pasado Gradle ni la suite.

## Revisión experto-seguridad-cripto

- La suma se comprueba antes de que ninguna herramienta lea el APK (`apk-2.1.2.sh`, `suma_bien` tras `curl`). Después van la huella, la versión y el commit.
- `vault.json` se compara con el `vault.bin` anterior byte a byte (`subida.py:82`), y las dos lecturas se verifican con SHA-256 en los dos lados (`trae`).
- Ningún secreto real ni clave de subida. No cambia ningún formato.
- Abiertos: I-1 (lo que escribe el núcleo nuevo no se relee del disco) y M-1.

## Revisión Ingeniero Móvil Senior

- `install -r`, la misma `firstInstallTime` y un `versionCode` mayor demuestran una actualización real (`subida.sh`, `actualiza`).
- La bóveda se lee con la app cerrada. El botón desactivado de Compose se mira también en sus padres (`subida.py:110-116`).
- I-1 es un problema de ciclo de vida: bloquear no es lo mismo que cerrar el proceso.
- Límite: solo Android 16 en x86_64.

## Revisión Doctor Rust PhD

- El commit no toca `nucleo/` ni el puente. Se exige `libclavero_nucleo.so` para x86_64 (`comun.sh`, `comprobar_apk`).
- El recorrido usa el núcleo para derivar, abrir, rechazar otra maestra y volver a cifrar. Hasta arreglar I-1, el archivo que resulta no se vuelve a leer desde un proceso nuevo.

## Textos para el Abogado Digital (revisión final)

Ninguno. No cambia ningún texto de la app, la política ni la ficha. Se descarga el APK propio ya publicado y la imagen de Google, sin guardarlos ni subirlos.
