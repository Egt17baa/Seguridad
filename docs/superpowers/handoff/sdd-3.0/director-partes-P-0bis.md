# El director: los planes de las partes P y 0 bis

22-12-2026. Leídos los dos borradores del scratchpad, el dictamen del Abogado sobre ellos, las listas de pendientes del plan general y mis Rulings (R6-8, R6-9, R6-12, R6-13, RP-22 a RP-25 y la tabla C). Solo lectura: no he ejecutado nada.

**Veredicto:** los dos, **aprobados con cambios**. Ninguno hay que rehacerlo. Cubren sus listas de pendientes. Recorto seis cosas que no cambian una decisión ni protegen los datos o la firma, y corrijo tres criterios del 0 bis que daban por medido más de lo que miden. Al dueño le hacen falta dos preguntas, contando la de Francia.

## Lo comprobado

- La pantalla sin núcleo usa los dos esquemas de Material por defecto (`ui/NucleoAbi.kt:35`), sin colores propios.
- `build-apk.yml` no usa ninguna caché de Actions. Eso cuadra con O-6 del Abogado.
- Ya existe el trabajo `dependency-metadata`, que cuenta los cambios de las sumas de Gradle.
- `versionCode` sale hoy de una propiedad (`app/build.gradle.kts:39`) y `versionName` es 2.1.3.
- Los dos planes añaden un modo a `scripts/emulador/arrancar.sh` y tocan `emulador.py`, `comun.sh`, `WorkflowHardeningTest`, `AppNameTest`, `check-manifest.sh`, `app/build.gradle.kts` y el flujo.

## Rulings

**R15-1. Parte P: aprobada con estos cambios.**
1. **P.1, sin el caso D** (desinstalar, volver a la 2.1.2 e importar). Que la 2.1.2 abre la copia ya lo prueban los tests con el oráculo y la comparación byte a byte del `vault.json`. El caso D pasa a la repetición de la parte 7.
2. **P.1, con tope:** si tras la sonda y una ronda no se puede manejar el selector de carpetas, vuelve al director con lo que falló.
3. **P.1, paso 5,** sale de P: la sonda es común (R15-7).
4. **P.2, reducida.** Sin `contraste` sobre capturas y sin `captureToImage`. Queda:
   - `fa0-08.sh` enseña la pantalla con `night no` y con `night yes` y comprueba que el texto está;
   - un test de código fuente: la pantalla usa los dos esquemas de Material y ningún color propio.
5. **P.8, paso 5, fuera:** los trabajos de Play se quitan (DP-7).
6. **P.9, paso 4:** `regenerar-metadatos.sh` se escribe y se ejecuta a mano en P.4 y en la parte 7, en un clon con las cachés vacías. No hay trabajo `metadatos` nuevo.
7. **P.11, cierre:** la revisión de la rama y la auditoría de la cadena van en una sola pasada, con un informe. `code-review` y `security-review` corren como skills. El Abogado, al final.
8. **El resumen de la ejecución** enseña el SHA-256 del APK firmado. Así el dueño ve que el de la etiqueta es el mismo que probó desde `main`.
9. **Lo del Abogado,** en R15-8.

- **Por qué:** lo que queda es lo que protege la clave (P.3, P.5) y lo que evita otra `v2.1.3` (P.6 a P.8).
- **Coste si es un error:** el caso D y el contraste se ven una parte más tarde, sin ningún usuario afectado.

**R15-2. Las decisiones del director en P.**

| | Decisión | Por qué |
|---|---|---|
| DP-0 | Vía A. La imagen es `google_apis`, la misma del 0 bis | Un solo modo nuevo de emulador para las dos partes |
| DP-3 | **Solo v2,** como lo publicado. v1, v3 y v4, no | La v3 no aporta nada hoy: se puede añadir el día de una rotación. Cambiar la firma en la 3.0 es un riesgo sin ganancia |
| DP-4 | JDK 21, con *bytecode* 17 | Ya lo usa `jvm-check`. La versión exacta se escribe en el registro de la compilación |
| DP-5 | Sí, sin el commit en el APK | Sin eso el archivo de fuentes no da el mismo APK. El commit lo dicen la etiqueta y la atestación |
| DP-6 | No, en la 3.0 | La *release* inmutable trae la suya; evita dos permisos de escritura |
| DP-7 | **Quitar los trabajos de Play.** Corrige la tabla C y RP-23 en ese punto | El dueño dijo que Play queda muy lejos. Un trabajo que firma y que nadie ensaya es una segunda puerta a la clave. El texto de Play se traslada a su documento |
| DP-10 | Aplazado | F-Droid no se trabaja ahora. RP-25 sigue como objetivo |

- **Coste si es un error:** rehacer dos trabajos de Play desde el historial, o añadir la v3 más tarde.

**R15-3. Las «del dueño» en P: ninguna hace falta para empezar.**

| | Queda así |
|---|---|
| DP-1 | Es mía, y ya estaba dictada (AD-13, fila 13 de la tabla C): publica el flujo. El Abogado no pone objeción |
| DP-2 | Ya la decidió el dueño en la 1.3.x («Prueba del APK firmado»): la firma a mano desde `main` se conserva |
| DP-8 | No es una pregunta: es la lista de ajustes que el dueño marca en P.10 y P.11, antes de la etiqueta |
| DP-9 | No. Todo fallo anterior a la petición que publica se puede repetir. Queda como riesgo con nombre: la mitad del GitHub real que escribe se ve por primera vez en la `v3.0.0` |

**R15-4. Parte 0 bis: aprobada con estos cambios.**
1. **0b.1 pasa a ser la sonda común** (R15-7).
2. **Las dos funciones nuevas de `BufferUtf16`** van detrás de la *feature* `prueba-campo`. El núcleo publicado no cambia en esta parte.
3. **B3** se titula «El teclado no puede releerlo» (R-6 del Abogado).
4. **B6, dos añadidos:**
   - un control de basura. La pantalla crea y suelta una cadena con otro patrón, y el volcado sin recolección tiene que encontrarla. Si no, el «antes de recolectar» no prueba nada y B6 se enuncia solo para lo que sigue referenciado;
   - se apunta, sin puerta, la misma medida escribiendo con Gboard.
5. **B8** se enuncia como lo que mide: «el nodo y los eventos no llevan el secreto, y con TalkBack encendido escribir y borrar con el teclado de prueba no falla». No dice que TalkBack «lo usa».
6. **B10:** la puerta de tiempo pasa de 2 ms a **16 ms** (un fotograma), y se apuntan p50 y p99. Es un emulador x86_64 en un *runner* compartido: 2 ms daría falsos fallos y no dice nada de un móvil.
7. **0b.7, paso 6, fuera** (buscar una palabra en los archivos de Gboard). El propio plan dice que no se concluye nada de él.
8. **DD-4, fuera.**
9. **0b.10, paso 4:** la revisión de la rama y la auditoría, en una pasada. Mira lo que se queda en `main` y las guardas que lo dejan fuera del APK publicado. `code-review` y `security-review`, como skills.
10. **O-6, O-7, R-6, R-7 y R-8 del Abogado,** tal cual.

- **Coste si es un error:** una medida más floja en un prototipo que la parte 4 repite sobre la app.

**R15-5. Las decisiones del director en el 0 bis.**

| | Decisión |
|---|---|
| DD-1 | La variante `pruebaCampo`. El APK de depuración comparte paquete y `.so` con Clavero |
| DD-2 | Aprobados B1 a B10 con los cambios de R15-4: 8 caracteres, 4 096 unidades, 3 de 3, 16 ms y dos rondas. Después de medir no se mueven |
| DD-3 | Con A o B, el código se queda hasta que la parte 4 escriba el definitivo. Con C, se borran el campo y su Rust, y se quedan el teclado de prueba y los guiones. Sus trabajos de la CI, siempre solo a mano |
| DD-4 | **No.** El dueño decide con la tabla. El aspecto se decide en la parte 4, con el campo de verdad. No se quita `FLAG_SECURE` en ningún modo |
| DD-5 | Sí, reducida y al final (B1 a B3 y B7 en Android 9). Un intento: si la imagen no arranca, pasa a la lista de la parte 4 |
| DD-6 | El salto de línea no se quita ni se cambia. Hay contraseñas que ya lo llevan |

**R15-6. Las preguntas al dueño: dos ahora.**
1. **Francia** (O-4 del Abogado), que ya le haces tú.
2. **DO-1, antes de 0b.2.** «Los secretos de varias líneas (las palabras semilla, las partes de SLIP-0039) ¿siguen en el campo de hoy, con su riesgo escrito, y el campo propio queda para los de una línea?» Recomiendo que sí: sin cursor, corregir la palabra 3 de 24 obliga a borrar las otras 21. Si dice que no, el prototipo necesita cursor y cambia el búfer.

- **Se le avisa, sin esperar respuesta:**
  - el flujo publica solo: empuja la etiqueta, aprueba la firma y no abre *Releases*;
  - los trabajos de Play salen de la CI y se pueden rehacer;
  - la firma sigue como hasta ahora.
- **Más adelante:**
  - DO-2 y DO-3, con el veredicto;
  - DO-4, con R-22, antes de la etiqueta;
  - los ajustes de DP-8, al cerrar P;
  - la verificación de desarrolladores (O-5), antes de 2027.
- **Coste si es un error:** una parada corta en 0b.2.

**R15-7. Los dos árboles, el orden y lo que se revisa.**
- **Primero, una tarea común «S», en la línea principal, antes de crear el árbol de P.**
  - Es la 0b.1 ampliada: el modo `arrancar.sh google` (`google_apis`, Android 16, descargada cada vez), `pantalla_ventanas`, `tecla` y una sola sonda.
  - La sonda trae las seis líneas del 0 bis más la de DocumentsUI de P.1.
  - Su resultado dice a las dos partes si la imagen sirve.
- **Después, en paralelo:** P en su árbol y el 0 bis en la línea principal. Si solo puede avanzar una, va el 0 bis, que es el que desbloquea la línea.
- **Quién toca qué:**

| Archivo | P | 0 bis |
|---|---|---|
| `build-apk.yml` | Todo lo demás | Solo sus dos trabajos, al final del archivo, y el paso del marcador, avisando |
| `app/build.gradle.kts` | Versión, firma y `dependenciesInfo` | Solo el bloque `pruebaCampo` |
| `scripts/emulador/` | Archivos propios (`subida.sh`, `apk-2.1.2.sh` y uno suyo para `entradas` y `copia`) | `emulador.py`, `comun.sh` y sus guiones |
| Tests compartidos y `check-manifest.sh` | Sus reglas | Las suyas; el choque lo resuelve P al unir |

- **Las uniones:** la línea principal entra en el árbol de P antes de P.4, P.5 y P.8 y antes de cerrar. P solo vuelve a la línea al cerrar, entre dos tareas del 0 bis y con la CI a mano en verde.
- **Gradle y cargo:** por turnos en la máquina. Las ejecuciones a mano de la CI, cada parte en su rama.
- **Qué se revisa por tarea:**

| Tarea | Revisión |
|---|---|
| S | Una, corta |
| P.5, P.7, P.8 | Completa (`auditoria-seguridad` y `experto-seguridad-cripto`). P.5 y P.8 pasan por el director |
| P.1, P.4, P.6 | Una cada una. En P.1, que los controles fallan de verdad y que nada sale al registro |
| P.2 con P.3; P.9; P.10 | Una ligera. P.10, con los literales del Abogado |
| 0b.2, 0b.3 | Completa (`revisar-codigo-rust`, `unsafe-ffi`, `seguridad-cripto-rust` y las guardas) |
| 0b.4 con 0b.5 | Una (Ingeniero Móvil Senior: el contrato con el teclado y el ciclo de vida) |
| 0b.6 con 0b.7; 0b.8 con 0b.9 | Una por pareja: que cada control demuestra su medida |

- **Coste si es un error:** un choque de texto al unir, que resuelve P.

**R15-8. El dictamen del Abogado: adoptado, sin choques.**
- O-1 y O-2 entran antes de P.8. O-3 a O-5 y R-1 a R-4, en P.10. O-6 y O-7, en el plan del 0 bis.
- **O-4:** hasta que el dueño conteste, el texto dice «pendiente de que lo decida el dueño».
- **O-6:** su tercera condición queda sin objeto, porque no hay capturas (DD-4).
- **DP-3** no toca su texto de `SECURITY.md`: la huella es la misma.

## Revisión experto-seguridad-cripto

- La clave solo entra en un trabajo que no compila, y quien firma no se aprueba a sí mismo (plan P, P.5 y `comprobar-firma`).
- Mientras C-3 siga, lo impide el test y no GitHub. El plan lo dice.
- B6 mide solo el montón de la JVM, con un teclado y letra a letra. Ningún texto puede decir más (R-8 del Abogado).

## Revisión Ingeniero Móvil Senior

- `versionCode` 20103 supera el 143 publicado y cualquier número de ejecución (`app/build.gradle.kts:39`).
- El paso de foco entre un `View` y Compose (B9) es lo más frágil del prototipo. Por eso su fallo lleva al veredicto B y no al C.
- `ui/NucleoAbi.kt:35` no necesita medir colores.

## Revisión Doctor Rust PhD

- El búfer del campo va detrás de la *feature*, con su marcador en `comprobar-so.sh`, sin `unsafe` y con Miri.
- Un número y no un puntero como identificador: un número viejo nunca lee memoria soltada.

## Textos para el Abogado Digital (revisión final)

- **P:** `SECURITY.md` y `PUBLICAR.md` ya escritos, el bloque generado de las notas y `docs/PUBLICAR-PLAY.md`, que solo se traslada.
- **0 bis:** R-24 con la frase de R-6, R-25, y el texto del riesgo nuevo de DP-9 si sale del diseño.

## Para `progress.md`

- Ruling (director, 22-12-2026, R15-1 a R15-8): los planes de las partes P y 0 bis, aprobados con cambios; el Abogado, adoptado sin choques.
- Parte P: fuera el caso D de P.1 (a la parte 7), el contraste sobre capturas de P.2, los trabajos de Play y el trabajo `metadatos`. La revisión de la rama y la auditoría, en una pasada. DP-0: vía A con `google_apis`. DP-3: solo v2. DP-4 y DP-5: sí. DP-6: no. DP-7: se quitan los trabajos de Play (corrige la tabla C). DP-10: aplazado. DP-1 es del director (publica el flujo), DP-2 ya estaba decidida, DP-8 es una lista para el dueño y DP-9 es no, con riesgo con nombre.
- Parte 0 bis: las funciones nuevas de `BufferUtf16`, detrás de la *feature*; B6 con control de basura; B8 enunciado como lo que mide; B10 con 16 ms; fuera el paso de los archivos de Gboard y las capturas (DD-4). DD-1: la variante. DD-2: aprobados antes de medir. DD-3: se conserva hasta la parte 4. DD-5: reducida, un intento. DD-6: el salto de línea no se toca.
- Al dueño, ahora: Francia (O-4) y DO-1 (los secretos de varias líneas, fuera del campo propio), antes de 0b.2. Se le avisa de que el flujo publica solo y de que los trabajos de Play salen de la CI.
- Orden: primero la tarea común «S» (el modo `google` del emulador y una sola sonda), en la línea principal; después P en su árbol y el 0 bis en la línea, en paralelo. La línea entra en P antes de P.4, P.5 y P.8; P vuelve solo al cerrar. Gradle, por turnos.
