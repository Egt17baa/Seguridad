# Revisión de la tarea 3.6 (`local/parte-3-b`, `1998c1cf`, contra `d9f30e3e`)

## Veredicto: **se arregla antes**

No hay hallazgos críticos ni altos, y nada que afecte a la app publicada. Hay un hallazgo medio, en la medida de partida, y nueve bajos de guiones, tests y textos. El código de la app y los lectores se pueden unir tal como están.

No he ejecutado nada. No he abierto los binarios `.sgbak`. De las listas de orden he leído las cabeceras y las primeras 295 de las 499 líneas de cada `hosts-*.txt`. Esas líneas son iguales en las dos API.

| Gravedad | Hallazgo | Dónde |
|---|---|---|
| Media | M-1. `boveda3` en caliente no calienta el AES de la JVM, que es lo que manda en las puertas | `Medidas.kt:433-437` |
| Baja | B-1. `quita_la_camara` no cierra en fallo si no puede leer | `subida.sh:277,284-288` |
| Baja | B-2. `subida.sh` no llama a `quita_la_camara` | `subida.sh:917-918` |
| Baja | B-3. El test de la rota no ata el error al primer adjunto ni prueba a importarla | `CopiasReales2xTest.kt`, `laRotaDeAndroid13` |
| Baja | B-4. `README.txt` dice más de lo medido | `app/src/test/resources/seguridad/README.txt:21` |
| Baja | B-5. `README.md` y el flujo describen un `copias-2x` que ya no existe | `README.md:216,221`; `build-apk.yml:24,1407` |
| Baja | B-6. `medidas-parte-3.md` calla el p95, la carga del núcleo y el límite del `git diff` | `medidas-parte-3.md:174,215-229` |
| Baja | B-7. Falta arm64, y el informe lo presenta de forma que confunde | `tarea-3.6-informe.md:8`; `medidas-parte-3.md:233` |
| Baja | B-8. Un fallo del oráculo que no sea de memoria tumba todas las medidas | `Medidas.kt:325,357` |
| Baja | B-9. El informe no cuenta el paso 1 ni trae las secciones obligatorias | `tarea-3.6-informe.md` |

## Defectos comprobados en el código

### M-1 (Media). La comparación en caliente no mide lo mismo que el resto del archivo
- **Comprobado:**
  - `Medidas.kt:222-225` dice que la JVM solo compila su AES-GCM tras muchas llamadas, que una bóveda es una sola llamada grande y que sin calentarlo la 2.1.2 tarda el triple o más. Por eso `boveda()`, `puente()`, `bloqueo()` y `contactos()` llaman a `calentarElAesDeLaJvm()`.
  - `hijoBoveda3`, en modo `caliente` (`:433-437`), no lo hace: solo repite 3 s el mismo paso.
- **Por qué importa:**
  - El plan, §8.2 (`2026-12-24-clavero-3.0-parte-3.md:1705`), dice «AES en frío falsea las relaciones… manda el caliente» y que los límites se confirman con las medidas de la 3.6.
  - La fila `:1712` pone 1,10 o menos de 30 ms para abrir y guardar 1 000 entradas.
  - Una 2.1.2 artificialmente lenta deja pasar una regresión de la 3.0.
- **Hipótesis, aunque las cifras encajan** (`medidas-parte-3.md:223-224`):
  - Con 100 entradas, abrir da 0,29 / 0,26.
  - Con 1 000, abrir da 6,17 / 2,10, pero guardar 2,00 / 2,04.
  - Con 10 000, 59,85 / 22,40 y 64,60 / 28,14.
- **Arreglo mínimo:** llamar a `calentarElAesDeLaJvm()` en el hijo `caliente`, en los dos lados, y repetir la tabla.
- **Cómo comprobarlo:** `./gradlew -p jvm-check medidas --no-daemon -Pmedidas=boveda3`. Espero que bajen claramente las cifras de la 2.1.2 al abrir con 1 000 y 10 000 y al guardar con 10 000. Si no cambian, se escribe y se cierra.

### B-1 (Baja). `quita_la_camara` da por bueno lo que no ha podido leer
- **La lista no se lee:** en `subida.sh:284`, el fallo de `adb`, el de `cmd overlay list` y el «no hay ninguna» acaban igual, con `puestas=""`. Si además `dumpsys window displays` responde, `:286-288` dice «sin cámara simulada» y devuelve 0, también con 2146 píxeles.
- **La versión no se lee:** en `:277`, un `getprop` que falla o sale vacío se toma por «no es Android 13» y vuelve sin decir nada.
- **Contradice** la regla del propio guion (`:20`): lo que no se pudo leer nunca se toma por un «no».
- **Alcance:** solo el emulador. Lo normal es que falle más tarde, en «Contactos», con un motivo engañoso.
- **Lo que sí cierra:** si la cámara se ve y no se deja quitar, falla tras cinco intentos.
- **Arreglo:**
  - Exigir que la lectura acabe bien y traiga al menos una línea de *overlay* antes de creer que no hay cámara.
  - Exigir que la versión sea un número.
- **El test no lo ve:** el `adb_` simulado de `MaestraDelEmuladorTest.kt:98-109` nunca falla. Faltan tres casos: la lista falla siempre, la lista sale vacía y `getprop` falla.

### B-2 (Baja). El caso D no quita la cámara
- `subida.sh:917-918` llama a `apaga_teclados` y a `espera_calma`, pero no a `quita_la_camara`. Solo la llama `copias-2x.sh:70`.
- Hoy no falla, porque `emulador-subida` usa Android 16 (`build-apk.yml:1393`).
- El plan (`:1699`) pide el caso D también en Android 13, y usa las mismas pestañas y el «Save» del selector que ese recorte tapa.
- **Arreglo:** llamarla también ahí, y fijarlo en `WorkflowHardeningTest` como en `copias-2x.sh`. En Android 16 no hace nada.

### B-3 (Baja). `laRotaDeAndroid13` prueba casi todo lo que dice, con tres huecos
**Lo que sí prueba:**
- Leer y comprobar dan `BACKUP_DAMAGED`.
- Las entradas del ZIP y su orden son los esperados.
- La bóveda se descifra.
- El primer adjunto da `ZipException`.
- Los demás pasan el SHA-256 y el AES-GCM de `AttachmentStore.open` (`Attachments.kt:156-172`).

**Lo que falta:**
- **El contenido de la marca no se mira, solo su nombre.** Una marca mala también da `BACKUP_DAMAGED` (`Backup.kt:322-333`), así que el test no demuestra que el error venga del adjunto. Basta con exigir `"3\n"`.
- **No se llama a `importReplace` con las rotas.** Por el código, `importStream` usa el mismo `BackupReader` y borra su carpeta (`VaultStore.kt:1773-1786`). Ningún test de esta tarea fija que se rechace y que no quede bóveda ni adjuntos.
- **De los dos adjuntos sanos solo se pide `isNotEmpty()`.** No se comparan nombre ni contenido, aunque `copias-2x.sh:163-169` los hace distintos justo para saber cuál se rompe.

**Cambios que los tests no harían caer:** que importar una copia rota dejara algo a medias, o que los adjuntos sanos fueran otros con su referencia coherente.

Las cuatro copias buenas están bien probadas: contenido campo a campo, el mismo JSON que lee el oráculo, comprobar, importar y volver a abrir.

### B-4 (Baja). `README.txt:21` afirma de más
- Dice «En Android 13, la 2.x estropeaba el primer adjunto de cada copia». La medida propia (`medidas-parte-3.md:200-208`) dice que no se rompe si ese adjunto mide 400 bytes o menos, y que entre 400 y 512 no se ha mirado.
- Con APK de la 2.x en Android 13 solo hay dos copias reales, de la 2.0.0 y la 2.1.2.
- **Arreglo:** «podía estropear el primer adjunto (ver `medidas-parte-3.md`)», o limitarse a lo que pasa en ese archivo.
- «Lo demás está entero» se sostiene para la bóveda y los otros adjuntos. Para la marca, solo cuando se arregle B-3.

### B-5 (Baja). Textos que ya no son verdad
- **`README.md:221`:** dice que `copias-2x` hace las cuatro copias de Android 16 y deja cinco artefactos. La matriz tiene una sola fila (`build-apk.yml:1418-1420`).
- **`build-apk.yml:24`:** la descripción de la entrada dice «con cada APK publicado de la 2.x».
- **`build-apk.yml:1407`:** dice «Only the one still missing», y esa copia ya está en el árbol. Hay que decidir si el trabajo se retira o se queda, y escribirlo.
- **`README.md:216`:** no dice que `emulador-canario` falla también si las listas de orden o de hosts no son las guardadas.

### B-6 (Baja). Lo que `medidas-parte-3.md` no dice
- **Falta el percentil 95.** El programa lo imprime (`Medidas.kt:339`) y la §8.2 lo pide para buscar con 10 000 entradas (`:1716`). Faltan también los rangos y si alguna fila salió «CON RUIDO».
- **`Nucleo.cargar()` corre antes del reloj en los dos procesos** (`Medidas.kt:422`):
  - «En frío, abrir» de hoy no incluye cargar la `.so` ni su autoprueba. El de la 2.1.2 sí incluye el arranque de su criptografía de Java.
  - La memoria residente de la 2.1.2 incluye la `.so` y la autoprueba, que la 2.1.2 no lleva.
  - O se carga solo en el lado de hoy y dentro de «abrir», o se dice en el texto.
- **`:174` concluye que entre versiones no cambia «cómo se escriben».** El `git diff` citado solo mira `vault/`, y esos archivos dependen de `core` (`appJson`) y de `crypto` (`Vault.kt:5-19`). Falta `git diff --stat v2.0.0 v2.1.2 -- app/src/main/java/app/seguridad/core app/src/main/java/app/seguridad/crypto`, o acotar la frase.

Fuera de M-1 y de esto, los dos lados hacen lo mismo: mismo archivo, misma clave, mismos pasos y búsquedas, procesos alternados y el mismo montón.

### B-7 (Baja). El paso 3 no está completo
- El plan pide `boveda3` «en x86_64 y con `medidas-arm64`» (`:926`). `medidas-parte-3.md:233` dice «En arm64, sin medir».
- El informe dice que `medidas-arm64` está en verde en la CI #223. Esa CI corrió sobre `b4ad7d77`, en la línea principal, y `boveda3` llega con este diff.
- **Arreglo:** decirlo en el informe y dejar arm64 como pendiente con nombre, para la CI siguiente a la unión.

### B-8 (Baja). Un fallo del oráculo corta todas las medidas
- Las demás secciones toleran que el oráculo falle y siguen con «SIN MEDIR» (`medirOraculo`, `Medidas.kt:146-168`), porque ya pasó en el arm64 de la CI.
- En `boveda3`, un fallo que no sea de memoria salta en los `check` de `:325` y `:357`. Se pierden `bloqueo`, `contactos`, `diagnostico` y `memoria`, que van detrás.
- Que ocurra con AES-GCM en arm64 es hipótesis. El efecto, si ocurre, está en el código.
- **Arreglo:** para `v2.1.2`, apuntar el fallo y seguir. Para el núcleo, rojo como ahora.

### B-9 (Baja). El informe
- No dice nada del paso 1: ni las listas ni en qué difieren las dos API. El resultado está solo en `director-parte-3-r81.md:100` («ᶉ», comillas, números romanos, «₧» y «₨»). Convendría una línea también en `orden/README.txt`.
- Faltan los riesgos, las decisiones pendientes, las salidas exactas de los tests y las secciones por especialista que pide `CLAUDE.md`.

## Informativo
- **I-1.** `copias-2x.sh:229` (fuera del diff) acepta como «rota» cualquier fallo de `subida.py copia`, también «la bóveda no es la de la app». Mejor exigir el código 3 (no se puede leer).
- **I-2.** `ListasDeOrden.kt:153` lleva una imitación, con letras de otro alfabeto, del nombre de una marca de pagos real. No es un dato personal ni se ve en la app, pero el resto de nombres son inventados. Cambiarla obliga a regenerar los dos `hosts-*.txt`.
- **I-3.** Los topes por paso de `emulador-canario` suman 65 minutos sin contar el arranque (15, 30, 10 y 10), y el trabajo tiene 60 (`build-apk.yml:1764`). Solo importa si varios pasos se acercan a su tope.
- **I-4.** `ListasDeOrdenTest` solo corre en el trabajo `canario`, a mano y fuera de `main`. Solo fija cuatro resultados de hosts; los demás los compara `listas.sh` en el emulador.

## Lo que está bien, por punto del encargo
1. **`EntryQuery.kt`:** solo cambian tres `private` por `internal` (`:26`, `:65`, `:143`). Ningún orden ni resultado cambia.
2. **Copias:** los lectores rechazan la rota al leer y al comprobar, y no aceptan de más. Las sumas del README las fija un test.
3. **24 MiB:** el código soporta lo que se dice. Solo acepta «no cabe» si el error es de memoria, y busca el mínimo de MiB en MiB.
4. **Listas:** el generador está solo en `src/canario`. `comprobar-dex.sh:38` y `check-manifest.sh:116` rechazan esa variante como *release*. `listas.sh` compara byte a byte y exige `FIN` y las tres cabeceras.
5. **Flujo:** el paso nuevo no usa entradas, no añade permisos, secretos ni artefactos. En `quita_la_camara`, el identificador pasa por una expresión cerrada antes de llegar a `adb`, y solo actúa en Android 13.
6. **Privacidad:** en el diff no hay correos reales, nombres de modelos de IA ni rutas privadas. Lo he buscado por patrones y leyéndolo entero. Los datos son inventados y usan dominios `.example` o de prueba.

## Vectores teóricos, sin comprobar
- **Binarios `.sgbak`:** no he mirado sus bytes. `unzip -lv` y `zipinfo -v` sobre los seis deberían dar solo la marca, `vault.json` y `att/<id>.bin`, sin comentarios ni campos de más.
- **`listas.sh` en la CI:** no consta ninguna ejecución con este paso. Espero «Son las guardadas… byte a byte» en `4k33` y en `4k`.
- **Duración de `medidas-arm64`:** `boveda3` entra ahora por defecto (`Medidas.kt:757-759`). Hay que ver que el trabajo cabe en sus 150 minutos.

## Decisión pendiente
`progress.md:1088` dice que «del README se quita la mención al fallo de Android 13 (decisión del dueño sobre la 2.x)». Entiendo que habla de `README.md`, que ya no la tiene. `app/src/test/resources/seguridad/README.txt:21-23` sí lo cuenta, y también se publica. Conviene confirmar que la decisión no lo alcanza.

## Revisión experto-seguridad-cripto
- Sin cambios en formatos, primitivas, claves ni permisos.
- La copia dañada se rechaza entera antes de descifrar (`Backup.kt:274-287`), y lo escrito se borra.
- Las contraseñas de los tests son inventadas y públicas.
- Abiertos: B-1 y B-3.

## Revisión Ingeniero Móvil Senior
- La app no cambia de conducta.
- El orden se mide en ART con el `Collator` y el `searchHost` de la app, no con copias (`ListasDeOrden.kt:55-57`).
- Abiertos: B-2 e I-3.

## Revisión Doctor Rust PhD
El diff no toca `nucleo/` ni el puente. Lo único que afecta al núcleo es su medida: M-1, B-6 y B-8.

## Textos para el Abogado Digital (revisión final)
`README.md:216` y `:221`, cuando se corrijan, y `README.txt:21`.

## Para cerrar
M-1, con la tabla repetida, y de B-1 a B-9. Después basta con revisar ese diff. Si `boveda3` cambia las cifras, se corrigen también `medidas-parte-3.md` y cualquier límite que ya se haya apoyado en ellas.

---

## Segunda vuelta (`3d3296d7`): Veredicto: **se une**

Los hallazgos de la primera vuelta están cerrados en el código. Aparecen dos nuevos, los dos de gravedad Baja, y ninguno afecta a la app, a los formatos ni a un guardián. N-1 se corrige con texto y N-2 con pocas líneas; pueden ir en el mismo commit de la unión y no piden una tercera vuelta. No he ejecutado nada ni he abierto los `.sgbak`.

### Hallazgos antiguos

| Hallazgo | Estado | Evidencia |
|---|---|---|
| M-1 | Cerrado | `Medidas.kt:451-454` calienta el AES con el mismo código en los dos procesos. La tabla está rehecha; he recalculado las relaciones con las medianas y cuadran, salvo redondeo. Ver N-1 |
| B-1 | Cerrado | `subida.sh:276-309` falla si no lee la versión o la lista. Los tests cubren lista fallida, vacía y a medias, versión fallida, vacía y no numérica, y una sola lectura mala (`MaestraDelEmuladorTest.kt:202-215`). Quitar cualquiera de las dos salvaguardas de `lista_de_capas` los hace caer |
| B-2 | Cerrado | `subida.sh:936`. Lo fija `WorkflowHardeningTest`, con su mutante |
| B-3 | Cerrado | `CopiasReales2xTest.kt:139-161`: la marca `"3\n"`, los nombres, el contenido de los adjuntos sanos y la importación sin restos |
| B-4 | Cerrado | `app/src/test/resources/seguridad/README.txt:21-25` solo describe los archivos |
| B-5 | Cerrado | No queda `copias-2x` ni `copias_2x` en `.github`, `.claude` ni `README.md`. Lo demás nombra el guion o es registro histórico |
| B-6 | Cerrado | Están el p95, los rangos, el ruido, la carga de la `.so` (`Medidas.kt:440`) y el `git diff` de `core` y `crypto` |
| B-7 | Cerrado | arm64 queda pendiente con nombre (`medidas-parte-3.md:285`) |
| B-8 | Cerrado, con un resto | `sinMedir` (`Medidas.kt:301-307`). El resto es N-2 |
| B-9 | Cerrado | El informe trae el paso 1, los riesgos, las decisiones, las salidas y las secciones por especialista |
| I-1 | Cerrado | `copias-2x.sh:229-233`. El 3 también sale si la copia no es un ZIP o falta la bóveda (`subida.py:56,74,443`), así que el «no other» del comentario `:232` dice algo de más. El test de la copia guardada lo cubre |
| I-3 | Cerrado | `build-apk.yml:1709` y `stepsThatDoNotFit` (`WorkflowHardeningTest.kt:964-968`) |
| I-2, I-4 | Se quedan | Decidido por quien orquesta |

### Hallazgos nuevos

#### N-1 (Baja). El texto explica solo la mitad de lo que no se explica, y la cifra que va al director depende de ello
- **Dónde:** `medidas-parte-3.md:272,281` y `tarea-3.6-informe.md:69`.
- **Lo que falta decir:** el texto señala que guardar 1 000 sube en el lado de hoy de 2,04 a 2,47. No dice que abrir 1 000 también sube, de 2,10 a 2,35 (un 12 %, `:276`).
- **Por qué importa:**
  - El lado de hoy cifra en Rust, así que calentar el AES de la JVM no debería cambiarlo.
  - Con el 2,10 de la primera medida, la relación al abrir sería 0,98 y no 1,10.
  - El «hoy tarda 0,2 ms más en abrir» sale entero de esa subida, y el informe lleva el 1,10 y el 1,23 al director sin esa reserva.
- **Sentido del posible sesgo:** en contra de la 3.0. No esconde una regresión.
- **También falta en la prosa:** dice «En frío sí abre antes», pero calla que en frío guardar es más lento hoy con 100 entradas (2,10, `:229`) y con 1 000 (1,32, `:245`). Las cifras sí están en las tablas.
- **Arreglo mínimo:** una frase en los dos documentos.
- **Para saber la causa (hipótesis: el calentamiento cambia lo que compila la JVM):** repetir `env -u _JAVA_OPTIONS ./gradlew -p jvm-check medidas --no-daemon -Pmedidas=boveda3` calentando solo el lado `v2.1.2`. Si hoy vuelve a unos 2,10 y 2,04, era el calentamiento. No bloquea la unión.

#### N-2 (Baja). Un fallo del oráculo al calentar se cuenta como fallo del núcleo
- **Dónde:** `Medidas.kt:452` con `:226-233` y `:303`.
- **Qué pasa:** `calentarElAesDeLaJvm()` usa `encryptStreamOraculo` y `decryptStreamOraculo`, y ahora corre también en el proceso `nucleo`. Si el oráculo lanza ahí, el proceso acaba con código 1, `sinMedir("nucleo", …)` lo da por fallo del núcleo y se cortan las medidas. Es lo que B-8 quería evitar.
- **Alcance:** falla en rojo, nunca en verde. Que el AES del oráculo falle en arm64 es teórico: lo que falló en la CI #198 fue la firma de un mensaje (`tarea-2.14-informe.md:56`). `puente`, `boveda`, `bloqueo` y `contactos` ya calentaban sin tolerarlo.
- **Arreglo mínimo:** capturar el fallo del calentamiento en el proceso `nucleo` y seguir, o marcar el error como del oráculo.

### Lo que pedías mirar en especial
- **Guardianes de `WorkflowHardeningTest`:** no se ha aflojado ninguno.
  - `emulatorJob` vuelve a prohibir `upload-artifact` a todos los trabajos con emulador y a exigir `needs` (`:1101-1124`).
  - La regla de 35 días ya no tiene excepción.
  - La lista de artefactos y la de entradas siguen cerradas.
  - Los mutantes retirados eran solo del trabajo eliminado, y las reglas comunes siguen con los suyos en los demás trabajos.
- **Rojo ante un fallo del núcleo:** se mantiene.
  - Un error que no sea de memoria salta en `Medidas.kt:303`, tanto al medir como al buscar el montón mínimo.
  - El paso de la CI usa `pipefail` (`build-apk.yml:1159-1166`).
  - Como antes, `SIN_MEMORIA` del núcleo cuenta como «no cabe».
- **Privacidad y modelos:** ni datos personales ni nombres de modelos en el diff, buscados por patrones y leyéndolo entero.

### Lo que los tests nuevos no harían caer
- **`MedidasTest`:** prueba `sinMedir` y el texto del código fuente, no que `boveda3` la llame con el lado correcto.
- **`stepsThatDoNotFit`:** no ve un paso sin tope propio. Hoy es el caso del paso largo de `emulador-fila-18`, limitado solo por su trabajo.

### Solo se sabe ejecutándolo
En la CI siguiente a la unión:
- `listas.sh`, en verde en `4k33` y en `4k`.
- `emulador-canario`, dentro de 90 minutos.
- `medidas-arm64` con `boveda3`, dentro de 150 minutos.
- `quita_la_camara` en un emulador real. Lo nuevo solo se ha probado con el Android simulado.

### Revisión experto-seguridad-cripto
Sin cambios en formatos, primitivas, claves ni permisos. La copia dañada se rechaza al leer, comprobar e importar, sin dejar restos (`CopiasReales2xTest.kt:134-146`). El flujo pierde un trabajo que subía artefactos.

### Revisión Ingeniero Móvil Senior
La app no cambia. `quita_la_camara` solo toca capas de emulación, en Android 13, y falla si no puede leer.

### Revisión Doctor Rust PhD
El diff no toca `nucleo/` ni el puente. Solo cambia su medida: N-1 y N-2.

### Textos para el Abogado Digital (revisión final)
`README.md` (el punto de `emulador-canario`, la fila «A mano desde otra rama» y la retirada de `copias-2x`) y `app/src/test/resources/seguridad/README.txt:16-25`.
