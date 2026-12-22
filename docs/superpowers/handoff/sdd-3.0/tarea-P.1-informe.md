# 3.0, parte P, tarea P.1: la subida desde la 2.1.2 publicada, en el emulador (R6-8)

22-12-2026. Rama `local/parte-P`, commit `6bc205a7`. **Falta la CI:** la subida no se ha visto nunca en un Android real ni en el emulador; aquí no hay KVM. Todo lo que sigue se ha probado contra un `adb` falso o con archivos reales, y se dice cuál.

## Qué hay

| Archivo | Qué hace |
|---|---|
| `scripts/emulador/apk-2.1.2.sh` | Descarga el APK publicado sin credenciales y lo comprueba (suma, firmante, `versionCode` 143 y commit). Firma una copia con la clave de prueba, con las mismas 460 entradas, y pasa dos controles |
| `scripts/emulador/subida.sh` | Los casos A, B y C, cada uno desde una instalación limpia de la 2.1.2 y luego `install -r`, y el control de la firma |
| `scripts/emulador/subida.py` | Compara APK, copias y bóvedas, y lee pantallas. Tres salidas: 0 sí, 1 no, 3 no se puede leer |
| Trabajo `emulador-subida` | A mano, fuera de `main`, `needs: [build]`, `contents: read`, sin entorno ni secretos |
| `WorkflowHardeningTest` | Las reglas del trabajo y de los guiones, con copias alteradas, y las copias y bóvedas reales con `subida.py` |

## Los dos defectos de S que no se repiten

- **Una lectura fallida nunca es un «no».** `mira` (`subida.sh:72`) devuelve sí, no o ilegible. Cada fallo dice cuántas lecturas hubo de cada clase, y si no se leyó ninguna lo dice así. Solo se desliza tras una lectura que dice «no está».
- **Atrás solo se pulsa para cerrar el teclado,** una vez y si Android dice `mInputShown=true` (`subida.sh:168`). Un toque se repite como mucho una vez, y solo si una lectura nueva dice que sigue haciendo falta.

## Qué dirá si falla

Los selectores de carpeta y de guardar no se han visto nunca funcionando en esta imagen. Cada fallo da el caso, el paso, el texto o campo esperado, las lecturas y qué pantalla hay: su paquete, cuántos nodos y campos tiene, qué textos de una lista fija están y, si no es de Clavero, los identificadores de sus botones. Ejemplo real, con el `adb` falso:

> Caso B, paso «abrir el selector de guardar»: en 9 s no se ha visto «Save» o «Guardar» de com.google.android.documentsui (7 lecturas sin él, 0 fallidas). En la ventana: com.google.android.documentsui (5 nodos, 1 campos); de los textos conocidos: ninguno; botones: android:id/button1.

La excepción son los recuentos de archivos: si `cuenta` (de `comun.sh`) no puede contar, dice qué contaba, pero no el paso.

Los textos «Use this folder», «Allow» y «Save» no están supuestos: se han leído en el `DocumentsUIGoogle.apk` de la imagen `google_apis` de Android 16 que lista hoy el repositorio de Google (suma comprobada). La imagen se borró; no se ha subido nada.

## Qué se ha probado aquí

- **Rojo primero:** `theEmulatorJobIsManualReadOnlyAndHasItsControls` falló con «no emulador-subida job» antes de escribir los guiones. `subida.py` no tuvo un rojo propio: su autoprueba se escribió a la vez que el código.
- **Verde:** los tests de `app.seguridad.tools.*` en `jvm-check`. No se ha pasado la suite entera ni el trabajo de Gradle de la app.
- **`apk-2.1.2.sh`, de verdad:** salida 0 y las tres líneas del plan. Con cada comprobación alterada (suma, huella, `versionCode`, commit, otra versión y los dos controles anulados), falla por su motivo.
- **`subida.py` con archivos reales:** `backup-2.1.2.sgbak` y `vault-2.1.2.json`, sí; cruzados con los de la 1.1, no; lo que no es una copia o no está, ilegible.
- **`subida.sh` contra un `adb` falso** (no está en el repositorio), con el APK de *release* que había compilado en este árbol: sale bien entero, y también con la mitad de los volcados fallidos, con volcados cortados, con el teclado en pantalla y con toques perdidos.
- **23 fallos provocados, todos en rojo por su motivo.** Entre ellos: ninguna lectura, botón desactivado, sin la carpeta, permiso de otra carpeta, copia distinta en A y en B, ninguna copia o dos, copia en C, otra copia después, otra maestra aceptada, la misma versión, otra fecha de instalación, la firma aceptada, la segunda entrada perdida y un archivo cortado.
- `shellcheck` y `check-cabeceras.sh`, sin avisos.

El `adb` falso lo he escrito yo desde el código de las pantallas: prueba la lógica del guion, no que las pantallas sean así.

## Qué solo puede decir la CI

1. Que los dos selectores se manejan como dice su código.
2. Que los campos de Compose dan su etiqueta, su foco y su longitud en el volcado. La longitud solo sirve para explicar un fallo; no decide nada.
3. Que `input text` escribe en Clavero con los teclados apagados.
4. La subida misma y la copia byte a byte.

**Tiempo, estimado:** el ensayo hace unos 200 volcados y tarda 3 minutos sin contarlos. Suponiendo unos 3 s por volcado, `subida.sh` tardaría entre 12 y 25 minutos, más unos 5 de imagen y arranque. Topes: 45 minutos el paso y 75 el trabajo.

## Desvíos del plan

1. **El orden de A después de actualizar:** primero la maestra equivocada y luego la buena. Así se ve también que la equivocada no hace ninguna copia.
2. **Las entradas son notas,** el formulario más corto.
3. **La carpeta de A se crea en tres sitios** (raíz, `Documents` y `Download`), porque no se sabe dónde se abre el selector. La pregunta del permiso tiene que nombrarla.
4. **Reglas de más en el test:** las dos maestras inventadas tienen que pasar `newMasterProblem`, y ninguna línea que escribe en el registro puede llevarlas.
5. **`RUNNER_TEMP`** es la carpeta de destino si no está puesto, para que valga la orden del paso 4.

## Pendiente

- La ejecución de la CI. Si el selector no se maneja tras una ronda, el plan manda volver al director.
- El README (§ de los trabajos) y `docs/PUBLICAR.md` no nombran `emulador-subida`; no estaba en el encargo.
- Volver a la 2.1.2 no se prueba aquí: es de la parte 7.
- Al unir con la línea principal, la lista de guiones de `WorkflowHardeningTest` puede chocar.

## Revisión experto-seguridad-cripto

- **Procedencia:** la suma fijada se comprueba antes de que nada lea el APK (`apk-2.1.2.sh:28`, `:41`). `curl -q` no lee ningún `.curlrc`, y solo admite HTTPS, también al redirigir. El test prohíbe credenciales y `--insecure`.
- **Claves:** solo la de prueba, que es pública (`apk-2.1.2.sh:52`). La de subida solo se compara por su huella.
- **La copia:** se compara `vault.json` con `vault.bin` byte a byte (`subida.py:74`), y lo que llega del emulador se comprueba con SHA-256 a los dos lados (`subida.sh:235`). No se descifra nada ni cambia ningún formato.
- **Registro:** textos fijos, cuentas, versiones, paquetes e identificadores. En el ensayo, ninguna maestra ni título en la salida. Los volcados, la bóveda y la copia se borran al salir (`subida.sh:34`), y el trabajo no sube nada.
- **Límite:** la bóveda de prueba tiene una nota y ningún adjunto. Las copias con adjuntos las cubren los tests de la JVM, no esta prueba.

## Revisión Ingeniero Móvil Senior

- **Es una actualización y no otra instalación:** misma `firstInstallTime` y `versionCode` mayor (`subida.sh:291`). El único `uninstall` está en `desde_cero` (`subida.sh:264`), y el test falla si aparece otro.
- **La bóveda se lee con la app cerrada** (`am force-stop`), para que nadie la escriba a la vez.
- **Botones de Compose:** el texto de un botón desactivado es hijo suyo y sale como activado; se mira también a sus padres (`subida.py`, `recorre`).
- **Lo escrito en un campo no cuenta como visto en la lista** (`subida.py:123`): sin eso, el nombre a medio escribir pasaría por una entrada guardada.
- **Límite:** una sola imagen, Android 16 en x86_64. No dice nada de otras versiones ni de los selectores de otros fabricantes.

## Revisión Doctor Rust PhD

No toca `nucleo/` ni el puente. `comprobar_apk` exige que el APK nuevo lleve `libclavero_nucleo.so` para x86_64, y el camino pasa por el núcleo: abre con Argon2id, rechaza otra maestra, guarda y vuelve a abrir la bóveda de la 2.1.2. No sustituye a sus tests con vectores.

## Textos para el Abogado Digital (revisión final)

Ninguno de la app, la política ni la ficha. Para que conste: se descarga el APK propio, ya publicado, y la imagen de Google se baja en cada ejecución, sin caché ni artefactos (O-6 del Abogado para la 0 bis).
