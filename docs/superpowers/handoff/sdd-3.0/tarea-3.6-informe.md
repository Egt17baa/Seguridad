# Tarea 3.6: las copias de la 2.x y el punto de partida (1-1-2027)

**Resultado:** hecha, con los arreglos de su revisión (abajo). Falta, con nombre, «`boveda3` en arm64».

**Hecho**
- **Paso 1, las listas:** `api33.txt` y `api36.txt`, y los hosts de cada una, en `app/src/test/resources/orden`. `listas.sh` las compara byte a byte en `emulador-canario`; ese paso no ha corrido todavía en la CI. Las dos API difieren en «ᶉ», las comillas tipográficas, seis números romanos (ↀ, ↁ, ↂ, ↆ, ↇ y ↈ), «₧» y «₨». Sin ellos el orden es idéntico (comprobado con un programa) y los hosts son iguales. No difieren en las letras latinas corrientes, y el director decidió que manda Android 16 (`director-parte-3-r81.md:100`).
- **Copias de la 2.0.0, la 2.1.0, la 2.1.1 y la 2.1.2 en Android 16,** por su APK publicado, en la CI #223 y, la última, en la #224 (`copias-2x`). Sus sumas, en `README.txt`. La 3.0 las lee, las comprueba y las importa enteras, y el oráculo lee lo mismo.
- **La rota de Android 13 de la 2.0.0,** con un adjunto: `BACKUP_DAMAGED`, y fuera de ese adjunto está entera.
- **Las medidas de `boveda3`,** en `medidas-parte-3.md`. Con 24 MiB ninguna de las dos versiones cabe en 256 MiB.
- **La rota de la 2.1.2 en Android 13, con tres adjuntos,** hecha con el mismo guion en un emulador del contenedor (`android-33;default`, sin KVM, 80 min), el camino entero. Está roto el primer adjunto; la bóveda y los otros dos están enteros.
- **El paso 2 bis** (`emulador-subida`) y `medidas-arm64`, en verde en la CI #223. Esa CI corrió sobre `b4ad7d77`, sin `boveda3`: **en arm64, `boveda3` no se ha medido** y queda para la CI siguiente a la unión.

**Por qué falló la rota en la CI,** reproducido en ese emulador:
- **#223 y #224, al crear la bóveda:** el guion apaga el teclado recién arrancado Android, y Android 13 lo vuelve a encender. `cierra_teclado` no lo veía, porque Android 13 escribe `mInputShown` en medio de una línea. El toque en «Crear bóveda» caía en una tecla y añadía una letra a «Repítela».
- **#225, al abrir «Contactos»:** el `pixel_6` simula una cámara en la pantalla. Android 13 descuenta su alto (128 píxeles) del de las apps, y `uiautomator` corta por abajo a esa altura: 2146 en vez de 2274. El texto de las pestañas, desde 2179, se queda sin caja. `copias-2x.sh` quita esa cámara, solo en Android 13.

**Los guiones, tras los fallos de la #223 y la #224:**
- **El teclado:** se apaga hasta que sigue apagado unos segundos después, se reconoce en las dos formas de decirlo y se cierra antes de tocar «Crear bóveda». En el emulador con Android 13 y el teclado encendido, el guion viejo falla y el nuevo crea la bóveda a la primera.
- **Las maestras:** una lectura fallida ya no vale por «coinciden», y se miran otra vez antes de tocar el botón. Si difieren, se dice el largo, el sitio y la clase del primer carácter distinto, nunca el texto (`MaestraDelEmuladorTest`).
- **El aviso:** si es de otra app, se toca «Wait», cinco veces como mucho, y se dice. Si es de Clavero, falla. Si Android no dice de quién es, no se toca.
- **La calma:** antes de empezar se espera, 180 s como mucho, a que la carga baje del número de procesadores.
- **Las teclas:** no se escribe sin que una lectura diga que el campo tiene el foco. Un campo con otro largo se vacía y se escribe otra vez, y las dos maestras también si la app dice «No coinciden»: dos repeticiones como mucho. El registro dice los largos y el teclado de Android, nunca el texto.
- **El trabajo `copias-2x`** se ha retirado: las seis copias están en el árbol, con su suma. El guion se queda, para lanzarlo a mano.

**`seCompruebanYSeImportan`** esperaba `true` de `importReplace`, que dice si se descartó una petición pendiente, no si ha ido bien (`VaultStore.kt:1702`). En una bóveda nueva es `false`. El test no había corrido nunca con copias.

## Ronda de arreglos de la revisión (1-1-2027)

| Hallazgo | Qué se ha hecho |
|---|---|
| M-1 | El hijo «caliente» calienta el AES en los dos lados (`Medidas.kt`, `hijoBoveda3`), y `boveda3` se ha medido entero otra vez, sin ruido. Confirmado: al abrir 10 000, la 2.1.2 baja de 59,85 a 23,58 ms |
| B-1 | `quita_la_camara` exige una versión que sea un número y una lista de capas leída; si no, falla tras cinco intentos y dice qué no pudo leer |
| B-2 | `subida.sh` la llama antes del caso D. En Android 16 no hace nada |
| B-3 | `laRotaDeAndroid13` exige la marca `"3\n"`, el nombre y el contenido de cada adjunto sano, y que importar la copia dé `BACKUP_DAMAGED` sin dejar bóveda, archivos ni carpeta temporal |
| B-4 | `seguridad/README.txt` describe solo las dos copias dañadas |
| B-5 | Fuera `copias-2x` y su entrada, de `build-apk.yml`, `README.md` y los tests. Ningún `needs` lo nombraba. `README.md` dice lo de las listas |
| B-6 | Percentil 95, rangos y ruido, en la tabla. El proceso de la 2.1.2 ya no carga la `.so`; que la de hoy la carga antes de contar, escrito. El `git diff` mira también `core` y `crypto` |
| B-7 | arm64, pendiente con nombre |
| B-8 | Un fallo del oráculo que no sea de memoria se apunta como «SIN MEDIR» y se sigue; uno del núcleo para en rojo (`sinMedir`) |
| B-9 | Este informe y `orden/README.txt` |
| I-1 | `copias-2x.sh` solo da por buena la copia dañada con el código 3 |
| I-3 | `emulador-canario` pasa de 60 a 90 minutos (sus pasos suman 65), y un test exige que los topes de los pasos quepan en cada trabajo con emulador |
| I-2, I-4 | Se quedan como están: el nombre homógrafo es un caso de prueba legítimo, y las listas enteras las compara el emulador |
| Vector teórico de los `.sgbak` | Mirados por dentro los seis: solo la marca, `vault.json` y `att/…`, sin comentarios ni campos de más |

**Límites del plan (§8.2).** Nadie más ha citado las cifras viejas: `git grep` solo las encuentra en `medidas-parte-3.md` y en la revisión. Los límites están en el plan (`:1705-1717`) y en `director-parte-3-plan.md:378-383`. No se ha tocado ninguno.

## Archivos

`Medidas.kt` y `MedidasTest.kt` (nuevo) en `jvm-check/src/test/kotlin/app/seguridad/medidas/`; `scripts/emulador/{subida,copias-2x}.sh`; `.github/workflows/build-apk.yml`; `README.md`; los `README.txt` de `app/src/test/resources/{orden,seguridad}/`; `CopiasReales2xTest`, `MaestraDelEmuladorTest`, `WorkflowHardeningTest` y `PublicarTest`; `medidas-parte-3.md` y este informe. Nada de `app/src/main` ni de `nucleo/`.

## Pruebas

Dirigidas: `app.seguridad.tools.*`, `CopiasReales2xTest`, `DatosAnterioresPorRustTest`, `DatosFijosTest` y, en `jvm-check`, `MedidasTest`.

- **En rojo, antes de los arreglos:** la app, `764 tests completed, 6 failed`; `jvm-check`, `766 tests completed, 8 failed`, los mismos seis y los dos de `MedidasTest`.
- **B-3:** sus comprobaciones nuevas pasaron a la primera, porque la app ya lo hacía bien. Con un mutante que no borra la carpeta de la importación, `laRotaDeAndroid13` falla.
- **En verde:** la app, `BUILD SUCCESSFUL in 5m 12s`, 764 tests y 0 fallos; `jvm-check`, `BUILD SUCCESSFUL in 5m 11s`, 766 tests y 0 fallos. Ninguno saltado.
- `scripts/check-cabeceras.sh`: `check-cabeceras: 760 files with the GPL-3.0-only header; 837 tracked files left out by name (the oracle, Gradle's files, the copy of twofish and docs/)`
- **Sin ejecutar:** los guiones en un emulador de verdad tras estos cambios (B-1, B-2 e I-1 están probados con el Android simulado del test o por su texto), la CI y la batería entera.

## Riesgos

- El paso de las listas y los 90 minutos de `emulador-canario` no han corrido en la CI.
- `boveda3` en arm64 puede dar otras relaciones, y alarga `medidas-arm64`, que tiene 150 minutos.

## Decisiones pendientes (del director)

- **«Abrir y guardar, 1 000 entradas: 1,10, o menos de 30 ms».** Sin la ventaja falsa, hoy está en 1,10 al abrir y 1,23 al guardar (0,92 y 1,14 en otra pasada: la relación varía más que el propio límite, `medidas-parte-3.md`), y cumple solo por los 30 ms, unas doce veces lo que tarda. Si ese límite tiene que avisar de una regresión, habría que bajar los 30 ms.
- **«Primera búsqueda: 1,10».** En caliente, que es lo que manda, 1,01, 0,98 y 0,98. En frío, 1,13 con 100 entradas y 1,10 con 10 000: no hay margen si alguien lo mira en frío.
- Los de 24 MiB (1,25) no se pueden confirmar con `boveda3`: no caben en 256 MiB.

## Revisión experto-seguridad-cripto

- Sin cambios en formatos, primitivas, claves, permisos ni dependencias. El flujo pierde un trabajo y una entrada, y no gana permisos, secretos ni artefactos.
- La copia dañada se rechaza entera al leer, al comprobar y al importar, y no deja restos (`CopiasReales2xTest`, `laRotaDeAndroid13`).
- Los guiones no dicen contraseñas ni textos de la pantalla; lo nuevo que escriben son frases fijas y un código de salida.

## Revisión Ingeniero Móvil Senior

- La app no cambia. `quita_la_camara` solo actúa en Android 13 y solo en el emulador (`scripts/emulador/subida.sh`).

## Revisión Doctor Rust PhD

- `nucleo/` y el puente no cambian. Cambia su medida: un fallo del núcleo sigue parando en rojo (`MedidasTest`, `onlyTheOracleMayFail`).

## Textos para el Abogado Digital (revisión final)

`README.md`: el punto de `emulador-canario`, la fila «A mano desde otra rama» y la retirada de `copias-2x`. `app/src/test/resources/seguridad/README.txt`: las dos copias dañadas.
