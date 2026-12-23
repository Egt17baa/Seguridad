# 3.0, tarea P.5: la firma, en un trabajo que no compila (informe)

Plan: `docs/superpowers/plans/2026-12-22-clavero-3.0-parte-P.md`, «Tarea P.5» (RP-22, RA-5, DP-3, DP-7). **La clave de verdad no se ha usado**: todo se ha ensayado con claves creadas en el ensayo y con la de prueba pública.

## Qué hay

- **Gradle ya no conoce la clave** (`app/build.gradle.kts`): `release` sale sin firmar. Fuera `signingConfigs.release`, `keystore.properties`, los `SEGURIDAD_*` y `checkReleaseKey`. Con `-PfirmaDePrueba=true`, la clave pública.
- **`scripts/publicar/firmar.sh`** firma solo con v2. Las contraseñas van en el entorno; el almacén, en una carpeta temporal 0700 que se borra al salir. Si no puede firmar, no deja APK y no escribe ningún valor.
- **`scripts/publicar/comprobar-firma.py`** exige que el APK firmado sea el que se comprobó, byte a byte, más una sola firma v2 de la clave pedida.
- **`scripts/publicar/ensayo-firma.sh`**: 10 casos con una clave RSA de 4096 de usar y tirar.
- **El flujo:**

| Trabajo | Cuándo | Qué cambia |
|---|---|---|
| `build` | Siempre | Compila sin firmar y hace ahí todas las comprobaciones, incluida la de `comprobar-dex.sh` con el `mapping.txt` de esa compilación. Publica `Clavero-sin-firmar` y `Clavero-apk-prueba`, y escribe el SHA-256 en el resumen |
| `ensayo-firma` | Etiqueta, o a mano | Nuevo, sin entorno ni secretos |
| `firma` | Etiqueta empujada, o a mano desde `main` | Sustituye a `build-firma`. Es el único con secretos, y no ejecuta Gradle, cargo ni `setup-java` |
| `comprobar-firma` | Tras `firma` | Nuevo, sin secretos. Escribe la huella y el SHA-256 del APK firmado |
| `release-apk` | Etiqueta | Depende de `firma` y `comprobar-firma`, hasta P.8 |
| `play-bundle` | — | Quitado (DP-7) |

- **Las reglas** (`WorkflowHardeningTest`): las líneas de `firma`, `comprobar-firma` y `ensayo-firma` están escritas enteras en el test. Cualquier línea de más, de menos o en otro orden falla. `FirmarTest` prueba `firmar.sh` en cada CI con un `apksigner` de mentira.

## Lo que he visto al hacerlo

- **Un artefacto podía sustituir al guion que firma.** `download-artifact` descomprime en la carpeta de trabajo, y un `Clavero-sin-firmar` con un `scripts/publicar/firmar.sh` dentro lo habría reemplazado justo antes del paso con la clave. Ahora se descarga en `$RUNNER_TEMP`, fuera del código, y hay una copia alterada que lo exige. **P.6 y P.8 tienen que hacer lo mismo** en todo trabajo que descargue artefactos.
- **Lo que se firma es lo que se comprobó:** `build` da el SHA-256 como salida del trabajo, y los otros tres lo comparan antes de usar el APK.
- **`apksigner` reescribe el APK al firmar** (cambia el relleno de alineación de las entradas). Con `--alignment-preserved true` no lo toca, y se puede comparar byte a byte en lugar de entrada a entrada.
- **Nadie firma el resto de la zona de firma:** `apksigner` acepta un APK al que se le añade un bloque después. `comprobar-firma.py` solo deja el bloque v2 y el relleno a cero.

## Cambios sobre el plan

1. `needs` de `firma` es `[build, nucleo, jvm-check, ensayo-firma]`: `reproducible` (P.6), `ensayo-publicar` y `puerta` (P.8) no existen todavía. Cada tarea añade el suyo, y el test obliga a cambiarlo a la vez.
2. El commit en `main` y el orden de la etiqueta se miran dentro de `firma`, como hasta ahora, porque no hay `puerta`. Se ven, pues, **después** de aprobar. P.8 los pasa delante.
3. El ensayo tiene 10 casos y no 8: se añaden `bloque_de_mas` y `datos_en_el_relleno` (la nota del revisor de P.4).
4. `comprobar-firma.py` es más estricto que el plan: compara bytes, además de las entradas.
5. El README se corrige ya, no en P.10, porque describía trabajos que no existen. En `PUBLICAR.md` solo se corrige la compilación local (§5). Siguen citando `build-firma` y `play-bundle` los apartados 1 y 3.6, y el artefacto `Clavero-apk` de los PR, el 2: son de P.10. También CLAUDE.md, «Firma en CI».

## Pruebas

- **Rojo antes:** 10 fallos de 37 en `WorkflowHardeningTest` y `FirmarTest`, con el flujo y los guiones anteriores.
- **Suite entera, el 22-12-2026:** `:app`, 3 174 tests sin fallos, con `assembleDebug`, `lintDebug`, `lintRelease` y las cuatro comprobaciones (`checkLicense`, `checkFragmentVersion`, `checkAssets` y `checkCrateLicenses`). `jvm-check`, 3 037 tests sin fallos. Incluyen ya el paso de los complementos (informe de P.4, «Añadido»).
- **Con el APK de esta versión, compilado sin firmar:** `check-manifest.sh --release` y `comprobar-dex.sh` con su `mapping.txt`, bien; `zipalign -c -P 16 4`, bien; `ensayo-firma.sh`, 10 casos de 10. `:app:assembleRelease -PfirmaDePrueba=true` también compila.
- **Ocho cambios a propósito** en `firmar.sh` y `comprobar-firma.py`: el ensayo los caza todos.
- La firma con la clave de verdad **no se ha ejecutado**: todo se ha firmado con claves creadas en el ensayo.

## Ronda de la revisión (`tarea-P.5-revision.md` y `director-P.5-firma.md`)

| Hallazgo | Qué se ha hecho | Qué lo prueba |
|---|---|---|
| M-1 | `secrets` y `SEGURIDAD_` se buscan sin distinguir mayúsculas, y `\u`, `\U` y `\x` se rechazan en el flujo | Cinco copias con el secreto escrito de otra forma |
| M-2 | Todo lo que va fuera de `jobs:` está fijado línea a línea | `BASH_ENV`, `JAVA_TOOL_OPTIONS`, otro disparador y un `defaults` al final |
| B-1 | `comprobar-firma.py` recorre el bloque v2: un firmante, un resumen, un certificado, una firma, sin atributos y sin un byte de más | Aceptaba los datos añadidos; dos casos más en el ensayo, que `apksigner` da por buenos |
| B-2 | `FirmarTest` exige que la salida buena sea esa línea y nada más, y que no quede nada en `TMPDIR` ni en `HOME`. El `apksigner` de mentira escribe el alias y las contraseñas | Los cuatro cambios de la revisión, cazados |
| B-4 | `ComprobarFirmaTest`, con APK inventados, corre en cada CI. En el ensayo, tres casos más: `byte`, `entrada` y `desalineado` | 18 cambios a propósito en `comprobar-firma.py`, cazados |
| B-5 | Un test rechaza apagar las sumas de Gradle en los flujos, los guiones, los `gradle.properties` y los archivos de compilación: opciones, propiedad y `disableDependencyVerification`. Solo `regenerar-metadatos.sh` puede escribirlas | Ocho formas de hacerlo |
| B-6 | `\|\| true`, `\|\| :` y `set +e` se rechazan en `build`, `nucleo`, `jvm-check` y `release-apk`, con una sola excepción escrita (la etiqueta del oráculo, que el guion siguiente exige). Los comentarios al final de una orden ya no se recortan, y uno en medio de una orden partida se rechaza | Copias alteradas de cada uno |
| I-1 | La suma se exige de 64 cifras y una línea antes de usarla, en los cuatro trabajos que la reciben. El test ejecuta el paso | La suma de tres líneas pasaba |
| B-3, I-3 | En el plan de P.8, como puerta de su cierre | — |
| R20-2 | README, «Entorno de firma»: la regla de no borrar los secretos, y los pasos 4 y 5 dejan de contradecirla | — |

**El rojo.** Con el flujo y los guiones anteriores fallaban los tests de I-1 y B-1. En M-1, M-2 y B-6 lo que cambia es el propio test, así que he vuelto a poner cada regla antigua con las copias nuevas: falla en todas. La copia del comentario de B-6 no fallaba al principio, porque estaba en la última línea de la orden; ya está donde debe. B-2, B-4 y B-5 no tenían un fallo que arreglar: se prueban con los cambios a propósito y con las formas escritas de la tabla.

**Pruebas.** `ensayo-firma.sh`, 15 casos de 15 con el APK de esta versión. Suite entera, 23-12-2026: `:app`, 3 185 tests, y `jvm-check`, 3 048, sin fallos. Después solo ha cambiado esa copia del comentario en `WorkflowHardeningTest`; las cinco clases que tocan la firma y el flujo se han repetido, sin Gradle: 41 tests, bien.

**Límite con nombre (I-2, R20-3): P.5 protege la clave, no el contenido.** Un complemento de Gradle hostil puede cambiar el APK antes de que se firme, y las comprobaciones de `build` corren en su misma máquina. P.6 ve una alteración que no se repite, pero no la de un complemento que esté en las dos compilaciones. Lo reducen las sumas de cada dependencia, el SHA-256 del APK sin firmar y que cualquiera puede recompilar.

## Ronda del repaso (`tarea-P.6-revision.md`, RP5-1 a RP5-5)

| Hallazgo | Qué se ha hecho |
|---|---|
| **RP5-1 y RP5-1 bis** | README, «Entorno de firma». Paso 4: antes de lanzar tienen que verse los cuatro nombres en *Environment secrets*, escritos igual; si falta uno, se usa el del repositorio y la firma no prueba la copia. Paso 5: la misma condición, y ante una ejecución desconocida, parar y preguntar antes de borrar. Fuera el encabezado de la 1.3.0 y el paso 8. El camino con ordenador y SDK, puerta de P.10. |
| **RP5-2** | `disguises` rechaza una expresión que no se cierra en su misma línea. |
| **RP5-3** | `FirmarTest` da el resumen, `GITHUB_OUTPUT` y `GITHUB_ENV` como archivos y exige que queden vacíos, y que en la carpeta de salida solo esté el APK. |
| **RP5-4** | Tres casos más: los atributos internos del índice, el final del ZIP y otro algoritmo en la firma. |
| **RP5-5** | En `build`, `nucleo` y `jvm-check`: ningún `if:` ni `shell:` (hoy no hay ninguno), ningún `&` suelto ni `set +`, y ninguna tubería antes de `set -o pipefail` salvo una lista exacta. `checksumsOff` lee también `gradlew` y `gradlew.bat`, quita las comillas y rechaza `-I` y `--init-script`. |

## Para el dueño

Nada que hacer ahora, y **ninguna aprobación del entorno `firma` hasta que P esté cerrada** (RP-22). Para entonces:
- los cuatro secretos `SEGURIDAD_*` conservan su nombre y su valor: no hay que tocarlos **ni borrarlos** (README, «Entorno de firma»);
- una publicación pide **una** aprobación, no dos;
- mientras los secretos sigan también en el repositorio (C-3), una rama con el flujo cambiado los puede leer. El test no lo impide: solo lo impide borrarlos de ahí, y eso no se hace hasta que una copia del dueño haya firmado de verdad con la huella de siempre (R20-2).

## Lo que solo puede decir la CI

- Que `build` publica los dos artefactos y los emuladores reciben `Clavero-apk-prueba`.
- `ensayo-firma` en verde a mano sobre la rama, y `firma` y `comprobar-firma` **saltados**.
- Que el Java del *runner* sirve para `apksigner` (el trabajo no instala otro). `ensayo-firma` usa el mismo, así que se ve antes de aprobar.
- `firma` con la clave de verdad: la primera vez, en la ejecución a mano del dueño desde `main` (P.11).

## Revisión experto-seguridad-cripto

- **Dónde está la clave:** `WorkflowHardeningTest.secrets` rechaza la palabra `secrets` y `SEGURIDAD_` en cualquier otro trabajo, también `toJSON(secrets)`.
- **Fuga por argumentos, registro o disco:** `scripts/publicar/firmar.sh` pasa las contraseñas con `env:`, quita `CLAVE_BASE64` del entorno antes de llamar a `apksigner` y de sus errores solo enseña el tipo. El alias sí va en los argumentos: `apksigner` no tiene otra forma, y no es una contraseña.
- **Primitivas:** ninguna nueva. Firma `apksigner` de Google, con su SHA-256 comprobado (P.3).
- **Falla cerrado:** sin una variable, con otra contraseña, con una suma vacía o con una zona de firma ilegible, no hay APK.
- **Qué no protege:** quien pueda cambiar `main` puede cambiar también estas reglas. Eso lo frenan los ajustes de GitHub y la aprobación.

## Revisión Ingeniero Móvil Senior

- **Compatibilidad:** v2 basta con `minSdk` 26, y es el esquema de todo lo publicado: la actualización encima no cambia.
- **Alineación a 16 KB:** `comprobar-firma.py` ejecuta `zipalign -c -P 16 4` sobre el APK firmado.
- **Variantes:** `debug`, `pruebaAbort` y `pruebaCampo` siguen con la clave pública; `FirmarTest.gradleKnowsNothingOfTheKey` lo fija.
- **Auditoría de la cadena (`auditoria-seguridad`):** acciones fijadas por SHA, `contents: read` en los tres trabajos, `persist-credentials: false`, y ninguna expresión `${{ }}` dentro de un `run`.

## Revisión Doctor Rust PhD

`nucleo/` y el puente no cambian. `cargoAndroid` se compila en `build`, sin clave en ningún momento, y las `.so` se comprueban en el APK sin firmar.

## Textos para el Abogado Digital (revisión final)

- `README.md`: «Compilar», «Integración continua», «Firma» y «Entorno de firma».
- `docs/PUBLICAR.md`, §5, «Compilación local».
- Los resúmenes de la ejecución: «APK sin firmar», «APK firmado» y el aviso de la clave de prueba.
