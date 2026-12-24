# Revisión adversarial de segunda pasada: diseño de la parte 3 de Clavero 3.0 (la bóveda en Rust)

**Veredicto: el diseño aguanta en su centro (dos fases, R3 a R6), pero no lo congelaría todavía.** Hay 5 hallazgos Altos y 14 Medios que son huecos de especificación, no de arquitectura; casi todos se cierran con una regla y un test en el plan.

**Alcance.** Solo lectura, sin compilar ni ejecutar nada. Leí entero el plan `/home/user/clavero-parte-3/docs/superpowers/plans/2026-12-24-clavero-3.0-parte-3.md` y el código que cito. No leí enteros `README.md` ni `.claude/skills/experto-seguridad-cripto/SKILL.md` (solo búsquedas). «Comprobado» significa leído en el plan y en el código; «Hipótesis» depende de cómo se programe o de un comportamiento que no ejecuté.

**Dos correcciones al encargo:**
- El encargo dice `panic = "abort"`, pero `/home/user/clavero-parte-3/nucleo/Cargo.toml:88` dice `panic = "unwind"`. Es coherente con la fila «Panic dentro → INTERNO» de la §3.2 y con `catch_unwind` en `nucleo/src/jni/mod.rs:21, 71, 87`. Analizo con *unwind*.
- El puente está en `nucleo/src/jni/mod.rs` y `jni/boveda.rs`, no en `nucleo/src/jni.rs`.

Rutas de código relativas a `/home/user/clavero-parte-3/`.

---

## 1. La sesión y el bloqueo (D3-1, D3-5)

### A2-1 (Alta). Un bloqueo mientras se abre no tiene número que revocar
- **Estado:** comprobado en el plan; el efecto en memoria es hipótesis razonada.
- **Plan:** §3.2 («el número es la época»; la tabla no tiene fila «bloqueo mientras se abre»), 3.13 («desaparece… el cálculo de `epoch` para los datos»), D3-1.
- **Código:** `app/src/main/java/app/seguridad/vault/VaultStore.kt:641-676` (`opened`, bajo `synchronized(opening)`, con `epoch != since || !active()`), `:1092-1110` (`lock`), `AppContainer.kt:255-258`. El comportamiento en Kotlin lo fija `app/src/test/java/app/seguridad/vault/VaultStoreTest.kt:362`.
- **Precondición:** el usuario escribe la maestra y sale de la app mientras corre `sesionNuevaMaestra` (Argon2id más leer hasta 24 MiB). Es la ventana más ancha de todas.
- **Cómo falla:**
  1. `onStop` llama a `lock()` en el hilo principal.
  2. Kotlin aún no tiene número, así que `sesionBloquear` no puede llamarse.
  3. Rust termina de derivar, descifra, construye la `Sesion` con la clave y devuelve el número.
  4. Si el sistema congela el proceso antes de que la corrutina reanude, la bóveda descifrada y la clave quedan en memoria nativa con el estado en `Locked`.
- **Consecuencia:** el argumento de D3-1(a) («la clave cae ya en `bloquear`») no vale en esta ventana. Si además se quita `epoch`, el que abre puede publicar `Unlocked` en segundo plano.
- **Cambio mínimo:**
  - Reservar el número antes de abrir: `sesionReservar(): Long` y `sesionNueva*(numero, …)`.
  - `lock()` llama a `sesionBloquear(numero)` también con el número solo reservado.
  - Rust mira la marca tras derivar, antes de descifrar y antes de insertar.
  - Kotlin conserva `epoch` y `opening` para publicar el estado.
  - Fila nueva en la tabla y test `bloquearMientrasSeAbre` en 3.11 y 3.12.

### A2-2 (Media). `sesionCambiarMaestra` no dice que la clave de los datos se renueva ni que la sesión termina
- **Estado:** comprobado.
- **Plan:** §3.2 («cambiar la maestra deriva con una copia de la clave y toma el turno después»), §3.5, 3.11.
- **Código:** `vault/Vault.kt:643-651` («a **new data key**: an old export plus the old (maybe leaked) password must not open anything saved after the change»), `VaultStore.kt:1736-1763`.
- **Precondición:** la propiedad solo la prueba `app/src/test/java/app/seguridad/vault/VaultTotpTest.kt:90-93`, sobre `VaultCrypto.changeMaster`, que desaparece con la 3.13 y la 3.23.
- **Cómo falla:**
  - (a) Rust vuelve a envolver la misma clave. Ningún diferencial lo ve, porque la salida es aleatoria, y se pierde la propiedad en silencio.
  - (b) `Sesion.dek` está fuera de `Estado`. Tras confirmar, `disco.sobre` envuelve la clave nueva y la sesión conserva la vieja. Cualquier guardado antes del bloqueo deja un archivo que nada abre. Hoy lo impide el `lock()` de `:1760`, fijado por `VaultStoreTest.kt:288-292`.
- **Cambio mínimo:** regla en 3.11: clave nueva de `azar::llenar`, el borrador lleva su clave y `confirmar` de ese borrador destruye la sesión. Tests: con el azar inyectado, bytes idénticos al oráculo; y `laClaveViejaNoAbreLoGuardadoDespues` por `sesionNuevaClave`.

### A2-3 (Media). No se dice si una sesión bloqueada y sin soltar ocupa uno de los dos sitios
- **Estado:** hipótesis.
- **Plan:** §3.2.
- **Código:** `AppContainer.kt:609-610` (`switchTo` solo espera el `mutex`, no a `soltar`), `:651-663` (`importAsNewVault` abre la segunda, cambia y vuelve a abrir).
- **Precondición:** abrir justo después de bloquear, con `soltar` aún en cola tras una derivación o un guardado de 24 MiB.
- **Cómo falla:** `ARGUMENTO_INVALIDO` al abrir, que el usuario ve como un error falso.
- **Cambio mínimo:** una sesión bloqueada no cuenta para el límite, con test.

### A2-4 (Media). «Bloquear nunca espera» necesita tres reglas que el plan no escribe
- **Estado:** hipótesis sobre la implementación.
- **Plan:** §3.2, 3.11 paso 2, 3.12, §8.2 (1 ms).
- **Código:** `nucleo/src/manejador.rs:132, 137`.
- **Las tres reglas:**
  1. El cerrojo de la tabla `Sesiones` nunca se tiene durante un `Drop` ni durante la inserción de una apertura. `bloquear_no_espera` solo prueba «un `con` parado dentro»; faltan «durante `soltar` de 24 MiB» y «durante `sesionNueva*`».
  2. Un `try_lock` que da `Poisoned` cuenta como tomado y borra la clave; si se trata como «ocupado», nadie la borra. `un_panico_destruye_la_sesion` debe comprobar la clave a cero, no solo `INTERNO`.
  3. `sesionBloquear` nunca llama a `borrar_pila` (ver A2-19).

---

## 2. El almacén con dos estados (D3-11)

### A2-5 (Alta). Un borrador puede quedar colgado, y `sesionConfirmar(id)` no dice qué confirma
- **Estado:** comprobado en el plan.
- **Plan:** §3.3 (solo el paso 2 va en `NonCancellable`), §3.2 fila «Kotlin cancela: la fachada borra el resultado», §3.5 (`sesionConfirmar(id)` sin testigo).
- **Código:** `VaultStore.kt:1197-1212` (hoy el cálculo es cancelable y nada queda a medias, porque el estado nuevo solo existe en variables locales); `nucleo/src/jni/mod.rs:225` y siguientes (la entrega con `byte_array_from_slice` puede fallar después de que el trabajo se hizo).
- **Precondición:** una de dos.
  - (a) Se cancela el ámbito mientras corre `sesionCambiar`.
  - (b) `NewByteArray` de unos 32 MiB falla al devolver, después de un `preparar` correcto. Ese caso queda fuera de `guardarSinMemoriaEnCadaReserva`.
- **Cómo falla:** Rust tiene borrador y Kotlin no tiene bytes ni llama a `descartar`. Por R1, todo guardado posterior da `CAMBIO_MIENTRAS` hasta bloquear, y el usuario sigue editando sin poder guardar. Cualquier «recuperación» que confirme después confirmaría bytes que nunca se escribieron.
- **Cambio mínimo:**
  - Preparar, escribir y confirmar o descartar en un solo bloque `NonCancellable` con `finally { descartar }` idempotente.
  - La envoltura JNI descarta si no puede entregar.
  - `sesionConfirmar(id, revisión o SHA-256 del borrador)`.
  - Tests `cancelarEntreCambiarYEscribir` y `sinMemoriaAlEntregarElBorrador`.

### A2-6 (Alta, en los tramos 1 a 3). `reemplazarDatosTemporal` no lleva la revisión esperada
- **Estado:** comprobado por las firmas.
- **Plan:** §3.5, 3.13 («`modifyData` calcula en Kotlin sobre la lista temporal»), 3.17, R-4; §2.3 habla de «la revisión no es la esperada», pero ninguna firma la lleva.
- **Código:** `VaultStore.kt:1192` (hoy `current` sale del estado bajo el `mutex`), `:1337-1388` (`applyImport` compara la revisión).
- **Precondición:** desde la 3.17 conviven cambios por `sesionCambiar` y cambios calculados en Kotlin.
- **Cómo falla:**
  1. «A la papelera» va por Rust y se confirma.
  2. La lista temporal de Kotlin no se ha rehecho.
  3. Añadir un adjunto calcula sobre la lista vieja y `reemplazarDatosTemporal` sustituye todo.
  4. La entrada borrada vuelve, o el cambio anterior se pierde.
- **Segundo efecto:** `ajustar` puede recortar el historial en Rust; si Kotlin se queda con su lista sin recortar, la pantalla enseña un estado que no es el guardado.
- **Cambio mínimo:**
  - `entradasParaKotlinTemporal` devuelve la revisión y `reemplazarDatosTemporal` la exige.
  - Tras cada `confirmar`, la lista temporal se invalida y se relee bajo el mismo `mutex`.
  - Tests `unCambioPorRustYOtroPorLaListaTemporal` y de ida y vuelta: `reemplazar(entradasParaKotlin(x))` da `null` para todo el corpus, rarezas incluidas. Ese camino va en JSON UTF-8, no en el UTF-16LE de la §3.4, y un sustituto suelto se convierte en «?» al pasar por `toByteArray(UTF_8)` (`Vault.kt:658`).

### A2-7 (Media). El almacén solo crece: no hay regla de compactación
- **Estado:** comprobado en el plan.
- **Plan:** §3.1 («nunca se modifica una entrada: un cambio añade otra»; «descartar es truncar»). Nada dice qué pasa con lo que `disco` deja de referir tras confirmar.
- **Cómo falla:** cada `USADA`, cada edición, «Vaciar papelera» y «Borrar historial» dejan la entrada vieja en memoria hasta bloquear. En el tramo 1 es peor: cada guardado por `reemplazarDatosTemporal` añade la bóveda entera, hasta 24 MiB por guardado, hasta llegar a `SIN_MEMORIA`.
- **Cambio mínimo:** en `confirmar`, borrar y compactar lo no referido. Tests: memoria tras N guardados; el canario busca un secreto borrado con la bóveda abierta.

### A2-8 (Media). «La misma entrada» no es solo «el mismo índice»
- **Estado:** comprobado.
- **Plan:** §3.1, 3.10.
- **Código:** `vault/VaultLimits.kt:205-222`: `it in old || before[it.id]?.let(it::sameButPlace) == true`. Es identidad o igualdad por valor, salvo carpeta, último uso y borrado.
- **Cómo falla:** por `reemplazarDatosTemporal` todos los índices son nuevos. Una entrada antigua de más de 64 KiB que no cambia haría fallar todos los guardados con el límite.
- **Cambio mínimo:** escribir en 3.10 la comparación por valor y por id, con ese caso en el diferencial.

### A2-9 (Media). R4 no dice que leer el disco y compararlo con `huella` va bajo el `mutex`
- **Estado:** hipótesis.
- **Plan:** §3.3 (R4), 3.23.
- **Código:** hoy `export` va entero bajo el `mutex`, `VaultStore.kt:1902-1927`.
- **Cómo falla:** si la copia automática lee fuera del `mutex` entre el paso 2 y el 3, el disco ya es el nuevo y `huella` aún la vieja. Se toma por «disco dañado», se sella lo confirmado (lo viejo), y la marca de `changeMark` (`:594-599`) puede apuntar el cambio nuevo. La copia por calendario siguiente se salta (D-3 de la 2.0) y la copia queda sin el último cambio.
- **Cambio mínimo:** una línea en R4, «bajo el `mutex`, sin borrador», y un test.

### A2-10 (Baja). Falta una diferencia en la §2.2
- **Estado:** comprobado.
- **Código:** `VaultStore.kt:606-611` y `commit` con `mustSave = false`.
- **Detalle:** si falla la escritura de mantenimiento al abrir (disco lleno), hoy la memoria se queda con la papelera vaciada y `masterCheckedAt` al día. Con «descartar», no.
- **Cambio mínimo:** añadirla a la §2.2 o conservarlo.

**Lo que aguanta aquí:**
- R3. `core/AtomicFile.kt` borra el temporal y relanza, así que una `Exception` significa «no escrito»; solo un `Error` es ambiguo, y la 3.3 lo resuelve con el SHA-256.
- R5 y R6.
- La regla de «un borrador como mucho».

---

## 3. La frontera JNI

### A2-11 (Media). Falta la entrada que lee la cabecera de un archivo cerrado, y otras tres cosas que Kotlin usa hoy
- **Estado:** comprobado.
- **Plan:** §3.5; 3.13 («queda… la cabecera a la vista», sin decir quién la lee).
- **Código que necesita datos sin sesión o que `sesionEstado` no da:**
  - `VaultStore.kt:488-503` (`load`).
  - `:579-583` (`masterMark`, usa la sal).
  - `:594-599` (`changeMark`, usa `vaultTag`).
  - `:916-919` (`biometricRefusal`, síncrona).
  - `:1063-1079`: `checkMasterToDelete` devuelve **el nombre** y promete no tocar estado, papelera ni envoltura. `sesionComprobarMaestra` devuelve `Boolean`, y `sesionNuevaMaestra` prepara un borrador de mantenimiento.
- **Cómo falla:** si Kotlin sigue leyendo el JSON exterior con kotlinx (`Vault.kt:662-666`) hay dos lectores del mismo archivo. Un archivo raro da veredictos distintos (CWE-436). Además, la regla de los 7 días y la del reloj se comprueban sobre una lectura y se abre con otra, en contra de la decisión (b).
- **Cambio mínimo:**
  - `archivoCabecera(archivo)` en Rust, sobre los mismos bytes que luego se pasan a abrir.
  - La etiqueta en `sesionEstado`.
  - `sesionNombreConMaestra(archivo, maestra, montonKiB)` de solo lectura para CR-7.
  - El diferencial y el *fuzzing* cubren también el archivo exterior. Su Base64 pasa de `java.util.Base64` a Rust; no comprobé si la parte 2 ya lo fija.

### A2-12 (Media). La lista de `entradasParaKotlinTemporal` no está completa, y el guardián mira lo que no debe
- **Estado:** comprobado con búsquedas.
- **Lo que falta en la §1.1:** `vault/TrashTexts.kt:156` (`saveRefusedText` lee `Unlocked.trash`).
- **El guardián:** se define por «archivos que leen `Unlocked.data`, `entries` o `trash`». Hay 45 archivos que manejan `VaultEntry` o `VaultData` recibidos por parámetro, sin tocar esos accesores: `health/Missions.kt`, `HealthView.kt`, `Expiry.kt`, `Selection.kt`, `History.kt`, `Templates.kt`, `tools/codes/*`, entre otros.
- **Cómo falla:** el test «solo encoge» puede llegar a cero con entradas descifradas aún circulando por Kotlin.
- **Cambio mínimo:** `EntradasTemporalesTest` lista los archivos de `app/src/main` que nombran `VaultEntry` o `VaultData`, con las excepciones por nombre (formulario hasta la parte 4, `imports/` hasta la 5).

### A2-13 (Baja). Secretos que vuelven y viven más que el bloqueo; tamaños
- `android/BiometricVault.kt:369-420`: al activar la huella, la clave y su copia `spare` viven durante todo el diálogo, también si la bóveda se bloquea mientras. Es lo de hoy. El recorrido del canario (3.24) incluye «abrir con la clave», pero no «activar la huella»: añadirlo.
- `adjuntoNuevoSellar` devuelve en un bloque el id, el sellado y `vault.bin`: unos 37 MiB seguidos en Java y otro tanto en Rust (R-7 solo cuenta 32).
- Hay cinco productores de borrador (`sesionCambiar`, `sesionCambiarMaestra`, `sesionNueva*`, `reemplazarDatosTemporal`, `adjuntoNuevoSellar`). «Un solo sitio que confirma» debe decir «todos pasan por `preparar`», y el *fuzzing* `cambios` debe incluirlos.
- `sesionComprobarMaestra(archivo…)` cruza hasta 33 MiB para una comprobación que solo necesita la cabecera.

---

## 4. El lector propio de JSON (D3-2)

### A2-14 (Media). Las reglas del lector nombran un caso donde hay una regla general
- **Estado:** el modelo, comprobado; el comportamiento exacto de kotlinx en cada caso, hipótesis sin ejecutar.
- **Plan:** 3.8.
- **Código:** `core/Json.kt:8-12` (`coerceInputValues`, `ignoreUnknownKeys`, `explicitNulls = false`), `vault/VaultData.kt:19, 34, 72, 80`, `vault/Vault.kt:112, 146, 172`, `crypto/Totp.kt:14-21`.
- **Lo que falta escribir:**
  - Enumerados desconocidos: el valor por defecto en **todo** enumerado que lo tenga (`notesFormat`, pero también `EntryFilter.sort`), y **rechazo** en los que no lo tienen (`type`, `kind`, los valores de `tagColors`, los elementos de `types`).
  - Enteros de ancho `Int` (`digits`, `period`, `rotateMonths`, `templatesVersion`, `order`, `version`, el coste): fuera de 32 bits se rechazan, no dan la vuelta. La regla del plan habla solo de 64 bits.
  - Booleanos entre comillas, que `CaracterizacionTest.kt:540-612` acepta.
- **Riesgo:** 20 000 mutaciones de bytes al azar casi nunca producen `"sort":"OTRO"`.
- **Cambio mínimo:** regla por clase de campo, y mutaciones generadas por el esquema: cada campo por desconocido, `null`, tipo equivocado y fuera de rango.

**Nota sobre el foco 3 de la §4.** «No pierde nada al volver a guardar» no vale para una clave desconocida: se pierde, hoy también. No es regresión; es la frase la que promete de más.

---

## 5. `keepAside` y los fallos sin memoria

### A2-15 (Media). Con el lector en Rust, falta decir qué fallo aparta
- **Estado:** hipótesis.
- **Plan:** 3.1, 3.13.
- **Código:** `VaultStore.kt:488-503` aparta ante cualquier fallo de `decodeFile`; hoy un `OutOfMemoryError` no es `Exception` y no aparta.
- **Precondición:** `SIN_MEMORIA` o `INTERNO` del núcleo al leer la cabecera en el arranque (R-7 reconoce que en 32 bits 32 MiB pueden no caber).
- **Cómo falla:** una bóveda sana queda apartada como `.bad-…` y la app ofrece «Crea tu bóveda».
- **Cambio mínimo:** en 3.1, «solo el código de formato aparta; `SIN_MEMORIA` e `INTERNO` dejan el archivo en su sitio y dan su texto», con test.

### A2-16 (Baja). El par apartado puede acabar con sellos distintos
- Si «devolver la carpeta» falla, o el proceso muere entre los dos movimientos, el reintento deja `att.bad-T1` y `vault.bin.bad-T2`.
- **Cambio mínimo:** un mismo sello y sufijo para el par, elegido antes de mover nada.

**El arreglo del orden sí cierra la pérdida descrita:** el recolector de la bóveda nueva ya no puede borrar adjuntos de la vieja, y la condición «ningún camino llama a `save` sin archivo propio» es la correcta.

---

## 6. El borrado y el canario

### A2-17 (Alta). El canario puede dar verde sin mirar ninguna clave
- **Estado:** comprobado en el plan.
- **Plan:** 3.4 («cada campo es una cadena única»), puerta 1 («0 copias»).
- **Cómo falla:** el recorrido busca cadenas de campos. La maestra, la clave de los datos, la KEK, las claves de adjunto y la semilla no son agujas. La puerta «tras bloquear, 0 copias» no prueba lo que más importa.
- **Cambio mínimo:**
  - Agujas explícitas: la maestra en UTF-16LE y en los bytes que van a Argon2id; la clave de los datos, pedida con `sesionCopiaClave` antes de bloquear; KEK, clave de adjunto y semilla por un gancho de la *feature* `canario`; el secreto TOTP también decodificado de Base32.
  - Límite R-13 con nombre para lo que una búsqueda de cadenas no ve: claves expandidas de AES, tablas de GHASH, los *pads* de HMAC (AD-19 no los encontrará así), bloques de Argon2id, registros vectoriales y lo que el núcleo del sistema guarda al cambiar de contexto.

### A2-18 (Media). El anillo del asignador no puede decir lo que el plan le pide
- **Estado:** comprobado.
- **Código:** `nucleo/src/asignador.rs:109, 132-133`. Apunta solo reservas, no liberaciones; nunca se reinicia; `total` satura en `ENTRADAS`.
- **Cómo falla:** no distingue vivo de soltado, ni «lleno justo» de «ha dado la vuelta». Una bóveda realista da la vuelta siempre, así que «el resultado no vale» salta siempre o nunca.
- **Cambio mínimo:** el veredicto de «bloqueada» lo da el barrido de `/proc/self/mem`; el anillo sirve solo para atribuir, con contador monótono y reinicio por paso. Para «un canario fuera de la sesión», decir cómo se sabe de quién es un bloque.

### A2-19 (Media). La JVM: `Debug.dumpHprofData` solo ve objetos, no bytes liberados
- **Estado:** hipótesis razonada.
- **Plan:** 3.4 punto 3, puerta 3.
- **Cómo falla:** tras el recolector, lo liberado y no sobrescrito sigue en las zonas `dalvik-*` y el volcado no lo enseña. El verde «para entradas nunca mostradas» puede convivir con restos de la lista temporal.
- **Cambio mínimo:** barrer también las zonas `dalvik-*` con `/proc/self/mem`. Para entradas nunca mostradas tras el tramo 3, ahí debe haber cero. Las agujas, enmascaradas en memoria para que el buscador no se encuentre a sí mismo ni obligue a excluir zonas enteras.

### A2-20 (Media). `borrar_pila` no dice cómo borra ni cómo sabe cuánto queda
- **Estado:** hipótesis.
- **Plan:** 3.12.
- **Código:** `nucleo/src/cierre.rs:64, 76` (un SIGSEGV es un `_exit` silencioso).
- **Lo que falta:**
  - «Los ZONA bytes por debajo de su marco» debe hacerse con un marco propio que baje el puntero de pila. Escribir por debajo del puntero pisa el marco de una señal que llegue en ese momento.
  - Saber «si cabe» pide los límites de la pila, guardados por hilo. Consultarlos en cada llamada es caro, y en el hilo principal bionic lee `/proc/self/maps`.
  - La envoltura `entrada()` es común (`jni/mod.rs`). Las entradas de las partes 1 y 2 corren en otros *dispatchers* con pila no fijada, y `sesionBloquear` corre en el hilo principal con 1 ms de presupuesto.
- **Cambio mínimo:** escribir en 3.12 el mecanismo, la lista de entradas que borran y en qué hilos, y un control con una señal entregada durante el borrado.

**Qué no ve, y debe quedar con nombre:**
- Los marcos por encima de la entrada (registros guardados por los trampolines de ART).
- Las pilas de otros hilos que tocaron el `CharArray`.
- Las copias del proveedor del Keystore.

---

## 7. Orden de las tareas y puertas

### A2-21 (Media). Entre la 3.7 y la 3.13, la matriz de R14-31 se queda sin test
- **Estado:** comprobado en el plan.
- **Plan:** 3.7 paso 3 («se reescribe como casos de la 3.12 antes de borrarla») y el grafo de la §5: 3.7 va antes de 3.12 y `onDiskStill` vive hasta la 3.13.
- **Cambio mínimo:** en la 3.7, pasar la matriz a un test contra el `VaultStore` de hoy, sin la copia de antes de la 3.0, que siga verde hasta la 3.13.

### A2-22 (Media). Las puertas de rendimiento y memoria no dicen qué límite vale en cada tramo
- **Plan:** §8.2.
- **Detalle:** con dos modelos a la vez (tramos 1 a 3), «pico de memoria: el de la 2.1.2» y «guardar una entrada, 1,25» no se pueden cumplir por `reemplazarDatosTemporal`.
- **Cambio mínimo:** una columna «desde qué puerta».

**Pendientes sin tarea:**
- La entrada de cabecera y el nombre para CR-7 (A2-11).
- La renovación de la clave (A2-2).
- La compactación (A2-7).
- R9 y R10 en las filas (A2-25).
- El host con IDN (A2-24).
- `TrashTexts.kt:156` (A2-12).
- Con D3-4, los textos de `BiometricRefusal.UPGRADE` (`Vault.kt:682-688`) para una v2 o v3 suelta, que luego con la maestra dice «no compatible».

---

## 8. Paridad con la 2.1.2

### A2-23 (Media). El oráculo en la JVM no es la referencia del orden
- **Estado:** hipótesis razonada, sin ejecutar.
- **Plan:** 3.14, 3.15 (`mismoResultadoQueHoy`: «el mismo orden que el oráculo»), §8.1.
- **Código:** `vault/EntryQuery.kt:26` (`java.text.Collator`). En Android lo respalda ICU; en la JVM de la CI, las reglas del JDK, que tratan espacios y puntuación de otra manera a fuerza primaria.
- **Cómo falla:** o el test se restringe hasta no probar el orden, o se ajusta `clave_de_orden` al JDK y no a los móviles.
- **Cambio mínimo:** el orden se compara contra las listas de la 3.6; el diferencial con el oráculo compara conjuntos, o usa títulos donde las dos referencias coinciden, dicho por escrito.
- **Además:** la clave se calcula sobre `plainTitle(title)` (`EntryQuery.kt:121, 221`). El generador de la 3.6 debe ordenar lo que da `plainTitle`, no la cadena cruda.

### A2-24 (Media). El host de la búsqueda depende de `java.net.IDN`
- **Estado:** comprobado.
- **Código:** `imports/MergePlan.kt:619` (`link.unicodeHost ?: link.host`), `tools/qr/LinkSignals.kt:128, 179, 195-197` (`IDN.toASCII` y `toUnicode` con `ALLOW_UNASSIGNED`, es decir IDNA 2003).
- **Plan:** 3.14, `enlace(url)`: «el host como un navegador».
- **Cómo falla:** buscar por el host de una URL `xn--…` o con letras no ASCII da otro resultado. El plan de fusión de importar, que sigue en Kotlin hasta la parte 5, usa el otro host, y dos sitios dicen cosas distintas.
- **Cambio mínimo:** elegir una de dos.
  - (a) Reproducir `toUnicodeHost` y `mapLabel` con tablas generadas y un diferencial de hosts IDN.
  - (b) Admitir la diferencia en la §2.2.
- **Lista de M-12:** añadir `imports/ImportModel.kt:129, 185` (`plainReportText`, `compareKey`), `core/Invisible.kt` y `searchHost`.

### A2-25 (Media). R9 y R10 no aparecen en el plan
- **Estado:** comprobado. `plainReportText` y `compareKey` tienen 85 usos en 28 archivos, entre ellos `EntryRow.kt`, `VaultList.kt`, `VaultEntryScreen.kt` y `TrashScreen.kt`.
- **Plan:** `Fila.titulo` y `linea` (3.15) y la ficha (3.18) no dicen qué lado quita controles, marcas de dirección e invisibles, ni cómo decide Rust que una URL «no enseña nada» al componer `linea`.
- **Cambio mínimo:** una regla («Rust da el texto tal cual y Kotlin aplica `plainReportText` al pintar», o al revés con las mismas tablas) y un test de fila con título hostil.

### A2-26 (Baja). Clases de carácter y semántica UTF-16
- **Código:** `vault/FuzzySearch.kt:57, 102` usa `Character.isLetterOrDigit` (letras y Nd). `char::is_alphanumeric` de Rust incluye además Nl y No. `:45-47` y `EntryQuery.kt:24` usan `lowercase(Locale.ROOT)` y NFD sobre UTF-16.
- **Cambio mínimo:** fijar en 3.14 las categorías exactas y la versión de Unicode, y admitir en la §2.2 que el plegado de caracteres posteriores a esa versión puede diferir de un móvil con Android 13.

---

## Qué aguanta el ataque

- R3, R4 (con A2-9), R5, R6 y «un borrador como mucho».
- D3-5(a) y D3-10(a).
- Números que no se repiten: no hay ABA ni número viejo que reviva.
- La derivación nunca corre con el turno tomado.
- `KdfLock` como cerrojo que suspende (`crypto/KdfLock.kt`): no bloquea hilos del grupo.
- El orden de cerrojos propuesto: no encontré inversión.
- El nuevo orden de `keepAside`.
- `cierre.rs` no toca la bandera de volcado: leer `/proc/self/mem` es plausible.
- `realloc` del asignador (`asignador.rs:78`): reserva, copia y libera con borrado.
- El formato de bloque y el UTF-16LE de la §3.4.
- La lista de `que` como único objetivo de *fuzzing*.
- Tramos que se pueden parar sin formato nuevo.

## Decisiones que tomaría de otra manera

| Decisión | Postura |
|---|---|
| **D3-1** | (a), con el número reservado antes de abrir (A2-1) y sin `borrar_pila` en `sesionBloquear`. Sin eso, (a) no da lo que promete en la ventana más ancha. |
| **D3-11** | (a), con cuatro condiciones escritas: testigo en `confirmar` y `finally` (A2-5), revisión en el camino temporal (A2-6), compactación (A2-7), y la clave dentro de lo que el borrador cambia (A2-2). Sin ellas preferiría (b) para el tramo 1 y pasar a (a) en el 2. |
| **D3-2** | (a), con un solo lector también para el archivo exterior y reglas por clase de campo (A2-11, A2-14). |
| **D3-4** | (a), con la limpieza de los textos de `UPGRADE`. |
| **D3-7** | (a), con la referencia de A2-23 por escrito. |
| **D3-9** | (a). R-1, R-6 y R-7 descansan los tres en esa única puerta tardía; que el director lo acepte sabiéndolo. |
| **D3-3, D3-5, D3-6, D3-8, D3-10** | Sin objeción. |

---

## Revisión experto-seguridad-cripto

- Se pueden perder en silencio dos propiedades: la renovación de la clave al cambiar la maestra (`vault/Vault.kt:643-651`, `VaultTotpTest.kt:90-93`; A2-2) y comprobar y usar sobre la misma lectura en la huella (`VaultStore.kt:916-919, 954-1031`; A2-11).
- El canario, tal como está escrito, no prueba el borrado de ninguna clave (plan 3.4; A2-17). Hasta arreglarlo, ningún texto puede decir que bloquear borra la clave; la §2.4 ya lo condiciona al canario verde.
- No hay criptografía nueva ni primitiva fuera de lista en el plan.
- R9 y R10 (mostrar sin suplantar) quedan sin dueño (A2-25).

## Revisión Ingeniero Móvil Senior

- El ciclo de vida es el punto débil: bloqueo durante la apertura (`VaultStore.kt:641-676, 1092-1110`, `AppContainer.kt:255-258`; A2-1) y cancelación entre preparar y escribir (`VaultStore.kt:1197-1212`; A2-5).
- Dos modelos a la vez en los tramos 1 a 3 (`VaultStore.kt:1192`; A2-6, A2-7, A2-22).
- El guardián de la lista temporal mira accesores y no tipos (`vault/TrashTexts.kt:156`; A2-12).
- `load()` no debe apartar por falta de memoria (`VaultStore.kt:488-503`; A2-15).
- La matriz de R14-31 se queda sin test entre la 3.7 y la 3.13 (A2-21).

## Revisión Doctor Rust PhD

- `nucleo/Cargo.toml:88` es `unwind`. `Sesiones` debe tratar el envenenamiento como hace `manejador.rs:132` y borrar la clave también ante `Poisoned` en `try_lock` (A2-4).
- `asignador.rs:132-133`: el anillo no distingue vivo de soltado ni vuelta completa (A2-18).
- `borrar_pila`: marco propio, límites de pila por hilo y lista de entradas e hilos; la envoltura común está en `jni/mod.rs:21, 71, 87`, y con `cierre.rs:64` un fallo es un cierre silencioso (A2-20).
- La entrega con `byte_array_from_slice` (`jni/mod.rs:225` y siguientes) puede fallar con el borrador ya preparado (A2-5).
- `Sesion.dek` fuera de `Estado` es incompatible con un cambio de maestra que renueva la clave (A2-2).
- Miri y *fuzzing* previstos son adecuados; faltan en el objetivo `cambios` los otros cuatro productores de borrador (A2-13).

## Textos para el Abogado Digital (revisión final)

- No propongo textos nuevos de interfaz.
- Dos frases del plan prometen de más y no deben pasar a ningún documento público:
  - «no pierde nada al volver a guardar» (§4, foco 3): una clave desconocida se pierde, hoy también.
  - Cualquier formulación de «bloquear revoca al instante y borra» mientras A2-1 y A2-17 sigan abiertos.
- Si se admite A2-24(b) o A2-26, la §2.2 gana diferencias que el usuario puede ver en la búsqueda; van a las notas de la versión.

## PRIVADO

Nada que añadir. No encontré ningún fallo explotable en la 2.x publicada que no conste ya en los documentos del repositorio. El `renameTo` ignorado de `keepAside` está en el plan general. La ventana de A2-1 es en la 2.x el límite ya nombrado de la memoria de la JVM.
