# El director: el cierre de la parte 2 (R40)

24-12-2026, sobre `536cb7f9`, en solo lectura. He leído los siete documentos del cierre, el registro desde la auditoría, el plan de la parte y el general, y el diff de `28c76f11..5fffad25`. No he ejecutado nada: los resultados de las CI son los del registro.

**La parte 2 se cierra cuando se cumplan cinco cosas, todas cortas (R40-1).** Ninguna es un hallazgo: son dos comprobaciones que faltan, dos pasos de documentos y la CI final.

## R40-1. Se cierra, con esto y en este orden

Lo que ya está: 0 Críticos, Altos y Medios; los Bajos, arreglados; el *fuzzing*; el Abogado con O-1 aplicado; Z2-1 y el inventario de R35-2 en ART (API 36); R6-8 en verde sobre el código final (#207).

Falta exactamente:
1. **Las dos sumas de la 0 bis,** en un commit de su autor. `prueba-campo` tiene que estar en verde: su rojo es de `verification-metadata.xml`, que es de todo el árbol, y con él `emulador-campo` ni corre.
2. **La comprobación de R40-2.**
3. **Las medidas de R40-3.**
4. **Los apuntes de R40-4** en el plan general.
5. **La CI entera, a mano, sobre el commit que lleve todo lo anterior.**
   - En verde, todos los trabajos menos, como mucho, `emulador-campo` y `emulador-fila-18`. Acepto tu propuesta con ese matiz.
   - Un rojo en esos dos solo es de la 0 bis si está en las medidas del campo. Si es al arrancar o al instalar, se mira antes de cerrar.
   - `medidas-arm64`: si sale «La firma del mensaje no es válida», es R1-1 (las medidas van sin la opción, a propósito). Una repetición, apuntada. Cualquier otro rojo es de verdad.
   - Después solo entran la línea de cierre y las casillas. Con otra cosa, CI de nuevo.

- **Porqué:** el plan pide la CI sobre el último commit, y después de `5fffad25` ha cambiado `README.md`, que los tests leen.
- **Coste si me equivoco:** un día.

## R40-2. Los tres commits: dos me bastan y uno pide una comprobación corta

| Commit | Qué he leído | Decisión |
|---|---|---|
| `ac554fd6` | Solo tests y `marcos_del_nucleo` (`scripts/emulador/comun.sh:115-119`). Ese guion ya corrió en la #207, con su control | **Basta** |
| `2cf3e5d4` | La segunda comparación de `titleIs` es un «o» en el último paso antes de `New` (`vault/Contacts.kt:261-262`, `:271-272`). Solo puede convertir un `New` en aviso; no quita ninguno ni toca los pasos 1 a 5 | **Basta.** Tu Ruling vale |
| `c69a0022` | La línea de `contactNameKey` (`:285-286`) es la que propuso el propio repaso, probada en su copia. Las suites enteras pasaron en la #207 | **Comprobación independiente, acotada** |

**Por qué en `c69a0022`:** cambia los pasos 4 y 5, que son los avisos de suplantación. La pasada al azar del repaso casi no los tocó: 0 `KeysChanged` y 12 `NameIsMine` en unas 6 000. Y que los tests nuevos fallen sin el arreglo solo lo ha visto el autor.

**Qué se comprueba,** por alguien que no sea el autor. No es un repaso de la ronda:
- Sin el paso por el núcleo, los tres tests de `TarjetaDiferencialTest` salen en rojo. Sin la segunda comparación, el suyo.
- Al azar contra la 2.1.2, forzando los pasos 4 y 5: 2 000 casos o más de cada uno, con y sin marcas nuevas. Ninguna tarjeta que la 3.0 lea pierde un aviso que daba la 2.1.2.
- **I-1, mío, por lectura y sin ejecutar:** dos nombres iguales salvo las mayúsculas, uno a cada lado de los 64 bytes (por ejemplo, «ẞ» y «ß»), con marcas nuevas en el mismo desorden. Uno pasa por el NFC del núcleo y el otro no, y dejarían de coincidir. Pide tres rarezas a la vez. Si existe, es Info y entra en el límite del KDoc (`Contacts.kt:236-237`), que hoy solo nombra el NFKC. Sin cambio de código.

Va en paralelo con las medidas. Si sale algo por encima de Info, se arregla antes de la CI final.

- **Coste si me equivoco:** un par de horas. Al revés, un aviso de suplantación perdido que nadie vería.

## R40-3. Lo que no se ha comprobado

| Qué | ¿Bloquea? | Dónde va |
|---|---|---|
| **V1, V3 y V4 en x86_64, sobre el código final** | **Sí** | Aquí. Es criterio de aceptación de la 2.14 (plan, `:688` y `:692`). Solo están medidas sobre `b43f74f8`, antes de que la ronda tocara el puente, y con una interrupción sin repetir (`medidas-parte-2.md:17`) |
| La tabla de la bóveda y del archivo de un contacto, hoy «no vale» (`:109`) | Su cifra, no | En la misma sesión |
| Las cifras de arm64 de la #207: abrir un mensaje y el archivo de un contacto, «sin medir» | Solo apuntarlas | `medidas-parte-2.md` |
| Un móvil arm64 de verdad | No | Puertas de la etiqueta (plan general, `:537`, `:495`, `:525`) |
| armv7 | No | Puerta de la etiqueta (R34-5), **que no está en el plan.** Y lo adelanto: abajo |
| Android 13, el núcleo | No | El commit de `minSdk` (R34-4) |
| Android 14 y 15 | No | Límite con nombre, sin tarea |
| Las entradas del puente en ART | No | Parte 3: abajo |
| `security-review`, a mano y sobre el rango anterior a la ronda | No | Límite con nombre. La skill, sobre todo el diff, en el PR final (`:528`) |
| Lo que no cubre el *fuzzing* | No | PR final (`:530`) |

- **Las medidas:** una sesión con la máquina callada, con el criterio de la 2.14 y el cierre de la parte 1 medido otra vez en ella. Un caso interrumpido se repite, no se anota. Si V1 pasa de 1,10, vuelve a mí con la cifra.
- **V2 en arm64 (1,61 y 1,75):** el plan dice que vuelve a mí (`:690`). Se queda apuntado. No es puerta (R23-3): era 2,3 en la parte 1, y el rival es el AES de la JVM en un servidor. La puerta es el móvil.
- **32 bits, adelantado a la parte 3:** un trabajo de la CI que ejecute los tests del núcleo en armv7 con qemu. Si se usa i686, complementa y no sustituye a la puerta de la etiqueta. Porqué: la aritmética de longitudes de los analizadores de esta parte es donde fallarían 32 bits, el *fuzzing* fue solo de 64, y la parte 3 necesita armv7 de todos modos (`:423`).
- **El puente en ART:** hoy solo se llaman allí las entradas que usa la subida y `ComprobarArt`. Las de la clave pública y `tarjetaNombre`, nunca. En la parte 3, `PuenteSolo` llama una vez a cada entrada de `CryptoInventarioTest`, con CheckJNI. Puerta de la etiqueta: no se publica una entrada que no se haya llamado nunca en ART.
- **Android 13:** si `ComprobarArt` difiere en la API 33, se arregla en el bloque. Vuelve a mí solo si cambia la lista cerrada de R35-1 o el inventario.
- **Coste si me equivoco:** en lo que bloqueo, dos horas. En lo que no, nada se publica antes de la etiqueta y cada cosa tiene su puerta.

## R40-4. Dueño y sitio: faltan ocho apuntes

| Pendiente | Sitio en el plan general | Dueño |
|---|---|---|
| R34-1 (commits 2 y 3), R34-2 (A y B) y R34-4. Hoy solo están en `progress.md:648-651` | «Antes de empezarla», parte 3 (`:366`) | Quien haga el bloque |
| R34-5, armv7 | «Puertas de la etiqueta» (`:535`) | Parte 7 |
| El trabajo de 32 bits y el puente en ART | «Pendientes para la parte 3» | El plan de la 3 |
| `jni` #861: en cada subida de `jni` se mira; el remedio de `JNI_OnLoad` se queda | Parte 7, versiones de los crates (`:505`) | Parte 7 |
| `-XX:UseAVX=2` (R1-1): al cambiar el JDK de los tests se repite la prueba de los 12 procesos | Parte 7 | Parte 7. El aviso a OpenJDK, el dueño, sin prisa |
| El corpus del *fuzzing*: copiarlo hoy fuera de `target`. El del PR final parte de él, con `flujo_abrir` más largo | Lista del PR final (`:530`) | Tú, hoy |
| El análisis de los contactos que hace Kotlin, sin *fuzzing* | Parte 3, cuando pase al núcleo | El plan de la 3 |
| Cuánto alarga R1-1 las suites: `jvm-check` de la #201 contra la final | La línea de cierre | Tú |

- **Ya tienen sitio,** comprobado: R-2 y R-4 del Abogado (`:361-364`), las filas de la pila (`:416-417`), el JSON, la semilla y el ZIP (`:399-401`), el manejador del campo (`:450`), O-1 de las notas (`:507`) y el arm64 real (`:525`).
- **Límites con nombre, sin tarea:** lo que `BorradosTest` no ve, el nombre que pasa de 64 bytes, y que de un contacto que no se lee solo se compara el título.
- **Casillas:** R6-8 (`:354`), con el número de la CI final, y los pasos 2 a 6 de la 2.15.

## R40-5. El bloque previo a la parte 3

Un implementador, una revisión al final y una CI entera en la punta. Es puerta del comienzo de la 3.

1. El `applicationId`, con sus textos (R28-4, R29-5).
2. **El caso D de `emulador-subida`** (R28-3). No está escrito: en `scripts/emulador/` no hay nada suyo. Es lo único no mecánico y lo más largo. Se puede escribir desde hoy en una rama local. Entre el 1 y el 2 ese trabajo está en rojo por construcción y no se juzga.
3. `minSdk = 33`, su guarda, la API 33 en `emulador` y `prueba-abort`, y los textos del Abogado.
4. `--platform 33`, que se deshace solo (R34-1).
5. La limpieza A.
6. La limpieza B.

Si la CI de la punta sale en rojo, se repite sobre el commit 4.

**Con la 0 bis abierta, sí** (R29-5, R37-5 y R39-6):
- Su carril une la línea principal el mismo día, tras cada commit del bloque.
- Una pasada de la fila 18 corre sobre un commit con ninguno o con los cuatro primeros, nunca a medias.
- La pasada 2 no se repite después: el identificador y el `minSdk` no cambian el campo, y las puertas de la parte 4 la repiten con el APK de *release*.

**El plan de la parte 3** se puede escribir desde hoy, y viene a mí. Su primera tarea espera a la CI del bloque. La 3 no se cierra sin A o C (R37-5).

- **Coste si me equivoco:** deshacer un commit.

## Lo que no he comprobado

- Ninguna ejecución de la CI: uso lo que dice el registro.
- I-1 es solo lectura.
- No he releído enteras las auditorías de zona ni el `code-review`, ni los archivos sin commit.

## Revisión experto-seguridad-cripto

- Ningún formato ni primitiva cambia tras los repasos. `tarjetaNombre` no toca claves (`nucleo/src/jni/pk.rs:260-273`; `nucleo/src/pk/tarjeta.rs:87-106`).
- Si el núcleo rechaza el nombre, se compara como antes (`crypto/pk/Card.kt:107-118`).
- Los avisos de suplantación (`vault/Contacts.kt:257-262`) son lo único de producción sin repaso: R40-2.

## Revisión Ingeniero Móvil Senior

- La comparación va fuera del hilo principal, y `contactNameKey` solo se usa en `checkIncomingCard` (`Contacts.kt:254-272`).
- `emulador` corre solo en la API 36 (`.github/workflows/build-apk.yml:1206`). La 33 solo está en los trabajos del campo (`:1329-1330`).

## Revisión Doctor Rust PhD

- Miri cubre el `unsafe` de la parte: `flujo`, `formato::sobre` y `pk::identidad` (`build-apk.yml:918-929`).
- Sin ejecutar en 32 bits ni, la mayoría de las entradas, en ART: R40-3.

## Textos para el Abogado Digital (revisión final)

Ninguno nuevo. El KDoc de I-1 no lo ve el usuario.

## Para `progress.md`

- **R40-1 (director, 24-12-2026):** la parte 2 se cierra con cinco condiciones: las dos sumas de la 0 bis (`prueba-campo` en verde), la comprobación de R40-2, las medidas de R40-3, los apuntes de R40-4 y la CI entera sobre ese commit. En verde todo menos, como mucho, `emulador-campo` y `emulador-fila-18`, y solo por las medidas del campo. Un rojo de `medidas-arm64` por el oráculo (R1-1) se repite una vez.
- **R40-2:** `ac554fd6` y `2cf3e5d4` bastan con la lectura; la segunda comparación de `titleIs` solo convierte un `New` en aviso. `c69a0022` pide una comprobación independiente y acotada: los tests en rojo sin el arreglo, 2 000 casos al azar por paso contra la 2.1.2 en los pasos 4 y 5, e I-1 (mayúsculas a los dos lados de los 64 bytes), que si existe entra en el límite del KDoc.
- **R40-3:** bloquean V1, V3 y V4 en x86_64 sobre el código final, con la máquina callada, y apuntar las cifras de arm64 de la #207. V2 en arm64 (1,61 y 1,75) se queda apuntado; la puerta es el móvil. No bloquean, con sitio: el móvil arm64 y armv7 (etiqueta), Android 13 (commit de `minSdk`), Android 14 y 15 (límite), `security-review` a mano (PR final). Nuevos para la parte 3: los tests del núcleo en 32 bits en la CI, y cada entrada del puente llamada una vez en ART con CheckJNI, las dos con puerta de la etiqueta.
- **R40-4:** al plan general, antes del commit de cierre: R34-1, R34-2 y R34-4 en «Antes de empezarla»; R34-5 en las puertas de la etiqueta; `jni` #861 y `-XX:UseAVX=2` en la parte 7; el corpus del *fuzzing*, copiado fuera de `target`, en la lista del PR final.
- **R40-5:** el bloque previo, en orden: `applicationId`; el caso D de `emulador-subida`, que está sin escribir; `minSdk = 33` con la API 33 en `emulador` y `prueba-abort`; `--platform 33`; limpieza A y B. Una CI entera en la punta. Empieza con la 0 bis abierta: su carril une el mismo día, y ninguna pasada de la fila 18 corre con el bloque a medias. El plan de la parte 3 se puede escribir ya; su primera tarea espera a esa CI.
