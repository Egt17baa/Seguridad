# Director: el plan de la parte 3 (R43 a R49)

24-12-2026. Solo lectura: no he compilado, ejecutado ni cambiado nada.

**Veredicto: el plan se aprueba con cambios.** El diseño no cambia: sesión en Rust, dos fases y almacén que solo crece hasta confirmar. Faltan reglas escritas.
- **D3-1 a D3-11:** la opción (a) en las once, con condiciones.
- **A2-1 a A2-26:** 21 aceptados, 5 aceptados de otra forma, ninguno rechazado.
- **De 26 tareas a 24,** sin renumerar.
- **La lista de la 3.7 estaba incompleta.** Va completada y aprobada.
- **Se puede empezar con lo que no toca `vault/`** en cuanto la CI esté en verde y sus tres apartados corregidos.

**Leído:**
- el plan (`5473c769`), la revisión adversarial, el diseño (§5 a §18) y el código citado;
- `director-parte-2-plan.md`, `-u180e-cr1`, `-1.10-*`, `-al-lado`, `-2.9-nfc`, `-cierre-parte-2` y `-fila-18`.

**Recuento de la revisión.** Su lista da **4 Altos** (A2-1, A2-5, A2-6 y A2-17), 18 Medios y 4 Bajos. Su resumen dice 5 y 14. No hay quinto Alto.

Rutas relativas a `/home/user/clavero-parte-3/`. `VS` es `app/src/main/java/app/seguridad/vault/VaultStore.kt`. «C-n» es la lista de cambios del final.

---

## R43. D3-1 a D3-11

| | Decisión | Porqué y condición | Coste si me equivoco |
|---|---|---|---|
| **D3-1** Bloquear en el hilo principal | **(a)** | Con (b), si Android congela la app al salir, la clave sigue en memoria. Tres condiciones: el número existe antes de abrir (A2-1), la llamada nunca espera (A2-4) y no borra la pila (A2-20) | Bajo: una función |
| **D3-2** Lector de JSON propio | **(a)** | El plan no da la razón de más peso: `serde_json` hace crecer sus cadenas y listas con reservas que abortan. Quedarse sin memoria cerraría la app, y la regla es `try_reserve`. Tampoco admite sustitutos sueltos. Un solo lector también para la cabecera (A2-11) | Alto: una bóveda que no abre. Lo cubren el diferencial, el *fuzzing*, las copias reales y que el formato no cambia |
| **D3-3** `getrandom` | **(a)** | Con (b), la semilla y las claves de los adjuntos nacen en la JVM. **Hoy el repositorio lo prohíbe en la `.so`:** `funciones-revisadas.txt:4` y `CrateLicensesTest.kt:151, 207, 241-245`. Entra solo como dependencia directa del crate propio; sigue prohibido como *feature* de otro crate. Antes, el Abogado | Bajo |
| **D3-4** Retirar también `PendingUpgrade` | **(a)** | Comprobado: otro `applicationId` (`app/build.gradle.kts:30`), `allowBackup="false"` (`AndroidManifest.xml:14`), e importar guarda siempre en v4 (`Vault.kt`, `wrap`; `VS`, `replace`). Lista en R46 | Medio: una v2 o v3 suelta diría «no compatible», sin tocarla. Se importa su copia |
| **D3-5** Guardado a medias | **(a)** termina | Cortarlo pierde lo escrito. Los «menos de 200 ms» del plan no constan: se miden | Medio: la clave vive hasta que acaba |
| **D3-6** `NUCLEO_INTERNO` | **(a)** | R14-16 ya pedía conectarlo o quitarlo. Frases en R47 | Bajo |
| **D3-7** Orden | **(a)** | Una tabla por versión haría que la misma bóveda se vea distinta según el móvil. Si las listas de Android 13 y 16 difieren en letras latinas, vuelve a mí | Bajo: un título cambia de sitio |
| **D3-8** Tope de Argon2id | **(a)** | DC-6: el presupuesto no cambia. Pasa a la 3.2 | Bajo |
| **D3-9** Prueba del dueño | **(a)** puerta de la etiqueta | Si antes llega un APK a un móvil por R41-4, ese día se importan también las copias | Medio: un fallo real se ve tarde |
| **D3-10** Filas por ids | **(a)** | Por posición se repiten o se saltan filas. La medida de buscar incluye el cruce de los ids | Bajo |
| **D3-11** Almacén con dos estados | **(a)**, con seis condiciones | Las seis van debajo de la tabla | Alto: es el centro. La 3.11 se prueba y se revisa sola |

**Las seis condiciones de D3-11:**
1. Cada borrador lleva su número (A2-5).
2. Cambiar la maestra termina la sesión (A2-2).
3. El camino temporal lleva la revisión (A2-6).
4. Confirmar borra lo que ya no se usa (A2-7).
5. «La misma entrada» se decide por valor (A2-8).
6. **Confirmar no reserva memoria ni puede fallar por ella** (mía). Todo se reserva al preparar. Si confirmar fallara tras escribir, el disco y la memoria dirían cosas distintas.

---

## R44. A2-1 a A2-26

### Los cuatro Altos, comprobados en el código

- **A2-1, cierto. Se acepta** (C-3, C-6, C-20 y C-21). Hoy lo protege `epoch`: `create` y `unlock` lo leen antes del `mutex`, y `opened` lo mira bajo `opening` antes de guardar la clave (`VS:641-676`, `lock` en `:1092`; `VaultStoreTest.kt:362`). El plan quita ese cálculo y no da número hasta el final.
- **A2-5, cierto. Se acepta** (C-3, C-4, C-5, C-20 y C-21). En `modifyData` el cálculo es cancelable y el resultado solo vive en variables locales (`VS:1197-1211`). Con el borrador en Rust ya no es así, y `entrada` (`nucleo/src/jni/mod.rs`) devuelve el error sin deshacer nada.
- **A2-6, cierto. Se acepta** (C-5 y C-22). Hoy `current` sale del estado bajo el `mutex` (`VS:1192`). La firma nueva no lleva revisión.
- **A2-17, cierto. Se acepta** (C-13). Las agujas de la 3.4 son solo campos: el verde no diría nada de ninguna clave.

### El resto

| | Decisión | Qué entra |
|---|---|---|
| A2-2 | Se acepta | La clave nueva se borra tras sellar, y confirmar termina la sesión. Test: la clave vieja no abre lo guardado después (C-20) |
| A2-3 | Se acepta | Una sesión bloqueada no cuenta para el límite (C-3) |
| A2-4 | **De otra forma** | Sus reglas 1 y 3, sí. La 2 (cerrojo envenenado) desaparece: el turno es una marca bajo un cerrojo corto, como en `manejador.rs`, y no un `Mutex` por sesión (C-3 y C-20) |
| A2-7 | **De otra forma** | Sin compactar ni renumerar: la entrada que nadie usa se borra y su hueco se reutiliza. Compactar pediría memoria al confirmar (C-2) |
| A2-8 | Se acepta | Comprobado en `VaultLimits.kt:205-222`: por identidad o por valor (C-19) |
| A2-9 | Se acepta | R4, bajo el `mutex` y sin borrador (C-4) |
| A2-10 | Se acepta | Diferencia admitida 6. Falla del lado seguro (C-1) |
| A2-11 | Se acepta | `archivoCabecera`, la etiqueta y `sesionNombreConMaestra` (C-5) |
| A2-12 | Se acepta | El guardián mira tipos y no accesores, con tres excepciones por nombre (C-22) |
| A2-13 | Se acepta | El adjunto y `vault.bin` se piden por separado, comprobar la maestra usa la sesión abierta y el canario activa la huella (C-5 y C-26) |
| A2-14 | Se acepta | Reglas por clase de campo y mutaciones por esquema (C-17) |
| A2-15 | Se acepta | Solo un fallo de formato aparta la bóveda (C-10) |
| A2-16 | Se acepta | Un mismo sello para el par (C-10) |
| A2-18 | Se acepta | El veredicto lo da el barrido; el anillo solo atribuye (C-13) |
| A2-19 | **De otra forma** | El `hprof` sigue siendo la puerta (DC-2). Las zonas `dalvik-*` se barren y se cuentan. Serán puerta si dan 0 en 3 de 3 en las dos versiones; si no, límite con nombre. Cuándo borra la JVM lo liberado no lo decide la app (C-13) |
| A2-20 | Se acepta | Mecanismo, hilos y control con una señal (C-21) |
| A2-21 | Se acepta, con una corrección | `onDiskStill` no vive hasta la 3.13: solo lo pone `completeCoreLocked` (`VS:1885`), y se va en la 3.7. La matriz pasa antes a un test contra el almacén de hoy (C-16) |
| A2-22 | Se acepta | Columna «desde qué puerta» (C-28) |
| A2-23 | Se acepta, con un matiz | La lista ordena `plainTitle(title)` (`EntryQuery.kt:121, 221`), pero la búsqueda de contactos ordena el título crudo (`:41`). Cada camino, con su entrada (C-15 y C-23) |
| A2-24 | **De otra forma** | Ni reproducir `java.net.IDN` ni quitar resultados: el índice guarda **las dos formas** del host. Solo puede encontrar de más, y ese texto no se enseña (`EntryRow.kt:141` usa el usuario o la URL) (C-1 y C-23) |
| A2-25 | Se acepta | Rust da las partes tal cual, y Kotlin compone la línea y la limpia al pintar (C-24) |
| A2-26 | **De otra forma** | Categorías L y Nd exactas, con la versión de Unicode del crate que ya fijó R25. La diferencia se admite (C-1 y C-23) |

**Coste si me equivoco:** con A2-24, alguna fila de más en una búsqueda. Con A2-19, un resto en la JVM que se cuenta y no frena. Los demás son reglas y tests de más.

---

## R45. Mis objeciones: orden, recortes, paralelo y puertas

1. **La 3.7 va justo después de la 3.1.** Borra el código que la 3.2 y la 3.3 tendrían que endurecer. El plan la dejaba al final porque faltaba mi visto bueno, que doy en R46.
2. **Recortes, sin perder ninguna propiedad:**
   - CR-6 sale de la 3.3 y pasa a la 3.13. La regla R3 lo resuelve, y ese código se reescribe allí.
   - La 3.22 (un texto) entra en la 3.2.
   - La 3.25 entra en la 3.24.
3. **No se pasa nada más a otra parte.** «Salud», contactos y adjuntos tienen que estar aquí: si uno falta, Kotlin sigue leyendo la lista temporal y la parte no cumple su objetivo.
4. **Paralelo:** tras la 3.8 van a la vez la 3.9, la 3.10 y la 3.14. Tras la 3.10 pueden escribirse las mitades puras de Rust de la 3.18 a la 3.21. Como mucho, tres carriles.
5. **Faltaba R42-1** («Comprobar una copia» en el caso D). Entra en la 3.6.
6. **La 3.6 no puede rehacer `backup-2.1.2.sgbak`.** Lo escribió el oráculo en la JVM, lo leen `DatosFijosTest` y `DatosAnterioresPorRustTest`, y R42-1 lo usa. Las copias de los APK llevan otros nombres.
7. **R35-2 aplicada al lector.** La prueba en ART compara el decodificador **estricto** de UTF-8 (`ComprobarPlataforma.kt`). La bóveda usa el que **sustituye** (`Vault.kt`, `read`). La regla «`ED A0 80` da un U+FFFD» está fijada en la JVM; sospecho que Android puede dar otro número. **No consta:** se mide antes de congelar la 3.8.
8. **`/proc/self/mem` puede no abrirse.** Una app no depurable nace marcada como no volcable, y ese archivo pasa a ser de `root`. Es una hipótesis: la 3.4 la comprueba lo primero y lleva una salida.
9. **`Texto` esconde su representación.** UTF-16 ocupa el doble que hoy para texto latino. Si el pico de memoria no cumple en la puerta 3, se cambia por dentro sin tocar nada más.
10. **CI de las puertas 1 a 4:** no esperan a `emulador-campo`, porque la parte no toca el campo. En el cierre, sí.
11. **El revisor adversarial, una vez más, en la puerta 1,** sobre lo que dejan la 3.11 a la 3.13. Encaja en lo que decidió el dueño: cambios críticos del puente y de `unsafe`.
12. **Rendimiento:** un límite de 1,00 sin margen falla por ruido. Donde lo que se nota es el tiempo, manda el absoluto. La tabla nueva está en C-28.

**Coste si me equivoco:** en 1 y 2, mover una tarea de sitio. En 4, una fusión más difícil. En 12, notar tarde una lentitud, que la puerta 3 y `medidas-arm64` acotan.

---

## R46. La lista de borrado de la 3.7: aprobada, completada

**A la lista del plan le faltaba:**
- **`VaultStore.kt`:** `onDiskStill`, `held`, `upgraded`, `Waiting` y `NOTHING_WAITS`, `afterOpening`, `afterCoreCopy`, `coreCopyNotNeeded`, `coreCopyDoneNow`, `coreCopyRefusal`, `needsMaster`, `needsMasterForContacts`, `export(beforeUpgradeOnly)` y los parámetros `beforeUpgrade`, `coreCopyDone`, `onCoreCopyDone` y `beforeCore`.
- **`AppContainer.kt:469-474`** y `copiaAntesDe30` en `Settings.kt` (un `settings.json` que lo traiga se sigue leyendo).
- **`Opening.kt`:** `CORE_COPY`, `CORE_COPY_DONE`, `UPGRADE`, `UPGRADE_DONE` y sus campos.
- **`Vault.kt`:** `UPGRADE_NEEDS_MASTER` (`:333`) y `BiometricRefusal.UPGRADE` (`:684`, `:696`), con `VaultScreen.kt:85, 505`. Una v2 o v3 suelta pasa a `UNSUPPORTED`.
- **Contactos:** `contactsGate` y `NEEDS_MASTER_NOTICE` (`ContactsView.kt:54-75`), sus usos en `ContactsScreen.kt:60, 84-147` y `NEEDS_MASTER_FOR_CONTACTS`.
- **`AutoBackup.kt`:** `copyBeforeUpgrade`, `copyBeforeCore` y las esperas de `:544-546`, `:586-588` y `:956`.
- **Tests:** `CopiaAntesDe30TextosTest`, `VaultUpgradeTextsTest`, los casos de `OpeningTest`, `ContactsViewTest`, `AutoBackup*Test`, `VaultV3Test`, `VaultV4Test`, `VaultStoreSinceLockTest`, `UnlockErrorTextTest` y `EntryHistoryTest:366`, `AppNameTest:181`, y las cuentas de `PlatformSourcesTest:146` y `DocumentUriTest:74`.

**Se conserva, además de lo que dice el plan:**
- El nombre `seguridad-antes-de-2-0-` y sus dos expresiones (`AutoBackup.kt:121-127, 146, 1295, 1339`). Se puede elegir para la 3.0 la carpeta donde están las copias de la 2.x: así se siguen contando como no apuntadas y no se borran por nombre.
- La conversión **dentro de una copia:** `upgraded`, `afterMasterUnlockWithData`, `readAsImported`, `resolve` y `openVersion`.
- El oráculo, `DatosFijosTest`, `CaracterizacionTest` y la guarda del caso D (`subida.sh:693`).

**Textos que dejan de ser ciertos** y cambian en la misma tarea: la 3.0 nunca apunta copias de antes de la 2.0 ni de la 3.0.

| Dónde | Queda |
|---|---|
| `ToolTexts.kt:501` | «Hacer una copia nueva y borrar las anteriores (automáticas y de antes de importar)» |
| `AutoBackup.kt:196, 206` y `A6Text.kt:195` | Se quita «y las de antes de la 2.0 y de la 3.0»: «las copias automáticas y las de antes de importar hechas antes del cambio de contraseña…» |
| `AutoBackup.kt:219-233` y `A6Text.kt:212, 216` | «(automática, de antes de importar o de antes de la 2.0)», y en plural |
| `SettingsScreen.kt:405-409` | «Solo se borran las copias automáticas más antiguas (seguridad-auto-…) y, si lo pides tras cambiar la contraseña maestra, las de antes de importar (seguridad-antes-de-importar-…); nunca otros archivos de la carpeta. Cada carpeta solo borra las copias que la app hizo en ella.» |

`BackupCheckTexts.kt:104` no cambia: sigue siendo verdad. `docs/privacidad.html:45-46` describe la subida en el sitio y el botón antiguo: al Abogado, en su revisión final. La línea de prefijos de `CLAUDE.md` nombra `seguridad-antes-de-3-0-`: la corrige la sesión coordinadora al unir la 3.7.

**Coste si me equivoco:** un nombre de más o de menos da un error de compilación o un test en rojo, no una pérdida. La bóveda de la 2.x sigue instalada y sus copias se importan.

---

## R47. Los textos de la 3.1 a la 3.3

| Caso | Texto |
|---|---|
| **3.1**, no se puede apartar | «No se ha podido apartar el archivo de la bóveda anterior, que no se puede leer. Sigue en su sitio, y no se ha creado ni importado nada. Reinicia el móvil y vuelve a intentarlo.» |
| **3.2**, guardar | «No hay memoria suficiente para guardar, y la bóveda sigue como estaba. Vuelve a intentarlo. Si sigue igual, cierra Clavero del todo y ábrelo otra vez: lo que no hayas guardado se perderá.» |
| **3.2**, copia automática | «No hay memoria suficiente para hacer la copia automática.» |
| **3.2**, identidad o archivo que se firma | «Clavero no puede hacer esto ahora. Ciérralo del todo, vuelve a abrirlo e inténtalo otra vez.» |
| **3.3** `NADA_CAMBIADO` | «No se ha cambiado nada.» |
| **3.3** `COPIA_HECHA_SIN_IMPORTAR` | «La copia de antes de importar sí está hecha, pero no se ha importado nada.» |
| **3.3** `GUARDADO` | «Lo que has cambiado sí está guardado.» |
| **3.3** `NO_SE_SABE` | «No se sabe si se ha guardado: abre la bóveda otra vez y compruébalo.» |
| **3.2** (antes 3.22) | El de `KDF_OUT_OF_MEMORY`, literal como en el plan |

**Porqué:**
- «Cierra otras apps» no ayuda cuando lo que se agota es el montón propio de la app. Y si solo se dice que se cierre Clavero, se pierde el formulario sin avisar.
- El de guardar vale **solo si el fallo es anterior a empezar a escribir**. Después manda R3 y sale `NO_SE_SABE`.
- Con las 64 identidades ocupadas, el núcleo da el mismo código que sin memoria (`manejador.rs`, `meter`). El texto no puede decir cuál de las dos cosas es.
- «Importar» son dos casos: una copia (`replace`) usa `COPY_NO_MEMORY`, y otra app (`applyImport`) usa `IMPORT_NO_MEMORY`.
- En A6, si ya hay un texto que dice lo que queda, se usa ese y no una frase nueva.

Todos, al Abogado en su revisión final. **Coste si me equivoco:** textos.

---

## R48. Qué se puede empezar ya

**Nada antes de que estén en verde** los trabajos de R42-4 en la CI siguiente. La #211 no basta: a las 13:44 UTC tenía en rojo `jvm-check`, `medidas-arm64` y `ensayo-firma`.

| Bloque | Tareas | Condición |
|---|---|---|
| **A** | 3.4 → 3.5 → 3.6 (pasos 1 y 3) | R42-4 en verde, **sin esperar al caso D**. Antes, C-13, C-14 y C-15 aplicados y cotejados: son lo primero que corrige el autor |
| **B** | 3.1 → 3.7 → 3.2 → 3.3, y 3.6 (paso 2) | Lo mismo y **el caso D en verde**. C-10, C-11, C-12 y C-16 aplicados |
| **C** | 3.8 | Lo mismo que B y C-17 aplicado. `azar.rs` espera al Abogado; `bloque`, `texto`, `modelo` y el JSON no |
| **No** | 3.9 en adelante | El plan entero corregido y cotejado |

La 3.8 es el lector del formato de la bóveda: por R42-4 espera al caso D, aunque aún no esté conectada.

**Coste si me equivoco:** en A, rehacer parte de una variante de prueba. Nada de A llega al APK publicado.

---

## R49. Qué vuelve al director y cómo se cierra el plan

**El plan se cierra sin otra pasada entera mía** cuando el autor aplique C-1 a C-31 y otra mano lo coteje punto por punto, con la línea del plan de cada uno. Vuelve a mí solo si:
- el autor se aparta de un punto;
- dos puntos se contradicen;
- cambia una firma de la §3.5 que no esté en C-5.

**Durante la parte vuelve:**
1. **La puerta 1, siempre:** informe con canario, medidas y revisión adversarial.
2. Un valor esperado que cambie en los tests de `vault/`.
3. Una diferencia nueva para la §2.2.
4. El canario en rojo tras dos rondas, o imposible de medir.
5. Un límite de rendimiento que haya que relajar.
6. Listas de orden distintas en letras latinas, o las dos API en desacuerdo entre sí en el UTF-8.
7. Más de 400 KB de aumento por ABI.
8. Un texto nuevo o distinto de los de R46 y R47.
9. Un Crítico o un Alto.
10. **El cierre, siempre.**

Las puertas 2, 3 y 4 no vuelven si no hay nada de lo anterior.

**Coste si me equivoco:** un desvío visto en la puerta 1 y no antes. Esa puerta está justo antes de que las pantallas dependan de la sesión.

---

# Lista de cambios al plan (para su autor)

Aplicar en este orden: C-10 a C-17, después el resto.

### §2 y §3

**C-1. §2.2, añadir:**
> 6. Una escritura de mantenimiento que falla (la de abrir, «Recientes») se descarta: la papelera caducada, la fecha de la maestra y el último uso siguen como en el disco hasta la próxima vez. Hoy se quedaban en memoria.
> 7. Buscar por un host internacional puede encontrar también su otra forma (`xn--…` y la Unicode). Nunca deja de encontrar lo que hoy encuentra.
> 8. Las letras y las cifras de una versión de Unicode posterior a la del móvil se tratan como en el núcleo.

En la §2.3, `CAMBIO_MIENTRAS`: «hay otro borrador, el borrador no es el que se dice o la revisión no es la esperada».

**C-2. §3.1, sustituir la estructura y su párrafo:**
```rust
pub(crate) struct Sesion {
    dek: Secreto<[u8; 32]>,        // la del estado `disco`
    almacen: Vec<Hueco>,           // una entrada no se modifica: un cambio ocupa otro hueco
    disco: Estado,
    borrador: Option<Borrador>,    // como mucho uno
    huella: [u8; 32],
}
struct Borrador { numero: i64, estado: Estado, huella: [u8; 32], termina: bool }
```
> `preparar` reserva todo lo que hará falta. `confirmar` y `descartar` no reservan y no pueden fallar por memoria. Al confirmar, la entrada que ya no usa `disco` se borra y su hueco queda libre; al descartar, la que solo usaba el borrador. Los demás índices no cambian. `termina` lo pone el cambio de maestra: confirmar ese borrador destruye la sesión.

**C-3. §3.2:**
- Sustituir «Un número por apertura…» por: «El número se reserva antes de abrir, con `sesionReservar()`, y no se repite. `epoch` y `opening` siguen en Kotlin para publicar el estado».
- Sustituir la frase de los dos sitios por: «Dos bóvedas abiertas como mucho, sin contar las bloqueadas, y cuatro sitios en total. Abrir suelta antes las bloqueadas que tengan el turno libre».
- Filas nuevas:

| Caso | Qué pasa |
|---|---|
| Bloqueo con el número solo reservado (mientras se abre) | `bloquear` pone la marca. Abrir la mira después de derivar, antes de descifrar y antes de guardar la sesión en su sitio: borra lo suyo y da `BLOQUEADA` |
| Abrir falla o se cancela | Quien reservó suelta el número en su `finally` |
| El núcleo no puede entregar el resultado | La envoltura descarta el borrador antes de lanzar el error |

- Reglas de `bloquear`: «(1) El cerrojo de la tabla nunca se tiene durante un `Drop`, una derivación, un descifrado ni una entrega. (2) El turno es una marca bajo ese cerrojo, como en `manejador.rs`; no hay un `Mutex` por sesión. Un *panic* destruye la sesión, y el test comprueba la clave a cero. (3) `sesionBloquear` nunca llama a `borrar_pila`».

**C-4. §3.3:**
- Pasos: «Preparar, escribir y confirmar van en un solo bloque `NonCancellable`, con `finally { sesionDescartar(id, borrador) }`, que es idempotente. La cancelación se atiende antes de preparar».
- R1: «cada borrador tiene su número, y confirmar otro da `CAMBIO_MIENTRAS`; todos los que preparan (`sesionCambiar`, `sesionCambiarMaestra`, `sesionNueva*`, `reemplazarDatosTemporal` y `adjuntoNuevoSellar`) pasan por `preparar`».
- R4, añadir: «Leer el disco, compararlo con `huella` y tomar los adjuntos va bajo el `mutex` y sin borrador».

**C-5. §3.5, firmas** (`resultado[0]`, el número del borrador; `resultado[1]`, el detalle):
```kotlin
external fun archivoCabecera(archivo: ByteArray): ByteArray      // bloque: versión, coste, revisión, revisada, formato y sal; sin sesión
external fun sesionReservar(): Long
external fun sesionNuevaCreada(id: Long, …): Long                // las cuatro sesionNueva* llevan el id delante y dan el borrador, o 0
external fun sesionBorrador(id: Long, borrador: Long): ByteArray
external fun sesionConfirmar(id: Long, borrador: Long)
external fun sesionDescartar(id: Long, borrador: Long)           // con otro número no hace nada
external fun sesionTextos(id: Long): ByteArray                   // en lugar de sesionNombre: bloque con el nombre y la etiqueta
external fun sesionComprobarMaestra(id: Long, maestra: CharArray, montonKiB: Long): Boolean      // sobre la sesión abierta
external fun sesionNombreConMaestra(archivo: ByteArray, maestra: CharArray, montonKiB: Long): ByteArray  // CR-7; ni sesión ni borrador
external fun sesionCambiarMaestra(id: Long, …, resultado: LongArray): ByteArray
external fun entradasParaKotlinTemporal(id: Long, revision: LongArray): ByteArray
external fun reemplazarDatosTemporal(id: Long, revision: Long, json: ByteArray, ahora: Long, resultado: LongArray): ByteArray?
external fun adjuntoNuevoSellar(id: Long, …, resultado: LongArray): ByteArray   // bloque: id y sellado; vault.bin, con sesionBorrador
```
Añadir: «Las reglas de los 7 días y del reloj se miran sobre `archivoCabecera` de los mismos bytes que después se abren. Kotlin no lee el JSON exterior». Y: «En el JSON temporal, un sustituto suelto va escapado (`\uXXXX`) en los dos sentidos».

**C-6. §3.2, segunda nota:** «Mientras se abre no hay turno que tomar: solo la marca».

### §4 y §5

**C-7. §4, foco 3:** «Se espera: abre igual y, al guardar, escribe lo mismo que escribiría la 2.1.2. Una clave desconocida se pierde, hoy también». En el foco 2, añadir «y mientras se abre».

**C-8. §5, el grafo:**
```
  ├─ carril K:  3.1 → 3.7 → 3.2 → 3.3 ─────────────────┐
  ├─ carril V:  3.4 → 3.5 → 3.6 ───────────────────────┤
  └─ carril R:  3.8 ─┬→ 3.9 ──┐                        │
                     ├→ 3.10 ─┴→ 3.11 ────────────────┴→ 3.12 → 3.13 ═ puerta 1
                     └→ 3.14 (con las listas de la 3.6)
```
Añadir: «Tras la 3.10 pueden escribirse, sin conectar, las funciones puras de `ficha.rs`, `adjuntos.rs`, `contactos.rs` y `salud.rs`. Como mucho tres carriles. `jni/mod.rs`, `error.rs`, `Cargo.toml` y `build-apk.yml`, un carril cada vez». La 3.7 pasa al tramo 0.

**C-9. §5, CI:** «Las puertas 1 a 4 no esperan a `emulador-campo`, pero su resultado se mira. La del cierre, sí».

### Tramo 0 y tareas 3.7 y 3.8

**C-10. 3.1:**
- El texto de R47.
- «Solo el código de formato aparta. Con `SIN_MEMORIA` o `INTERNO` el archivo se queda en su sitio y el estado es `Locked` sin cabecera: la huella no se ofrece, y abrir vuelve a leer y da su texto. Nunca `NoVault`». Test `sinMemoriaAlArrancarNoAparta`.
- «El par usa un mismo sello y sufijo, elegido antes de mover nada. Si un intento anterior dejó apartada solo la carpeta, el siguiente usa su sello».

**C-11. 3.2:**
- Los textos de R47, y dos filas: «Importar una copia» con `COPY_NO_MEMORY` e «Importar de otra app» con `IMPORT_NO_MEMORY`.
- «El texto de guardar vale solo si el fallo es anterior a empezar a escribir».
- Entra la 3.22 entera. El apartado 3.22 queda como «integrada en la 3.2».

**C-12. 3.3:** las cuatro frases de R47. CR-6 y `unErrorTrasEscribirNoDeshaceLoEscrito` pasan a la 3.13. «En A6, si ya hay un texto que dice lo que queda, se usa ese; `InternoTest` fija cuál».

**C-13. 3.4:**
- **Paso 0:** «comprobar que la variante puede abrir `/proc/self/mem`. Si no puede, `prctl(PR_SET_DUMPABLE, 1)` solo con la *feature* `canario`, o `process_vm_readv` sobre sí misma. Se apunta cuál».
- **Agujas, además de los campos:** la maestra en UTF-16LE y en los bytes que van a Argon2id; la clave de los datos; la KEK, la clave de un adjunto y la semilla, por un gancho de la *feature*; y el secreto TOTP también decodificado. Se guardan enmascaradas, y el original se borra.
- **Límite R-13 con nombre:** claves expandidas de AES, tablas de GHASH, *pads* de HMAC, bloques de Argon2id, registros y lo que guarda el sistema.
- **Bloqueada:** «el veredicto lo da el barrido; el anillo solo dice de quién era un bloque, con contador que no satura y reinicio por paso». Se quita «si se ha dado la vuelta, el resultado no vale».
- **JVM:** «el `hprof` es la puerta. Las zonas `dalvik-*` se barren y se cuentan; serán puerta desde la 3 si dan 0 en 3 de 3 en las dos API; si no, límite con nombre».

**C-14. 3.5,** paso nuevo: «En ART, API 33 y 36, `ComprobarPlataforma` compara con la JVM el decodificador que sustituye (`String(bytes, UTF_8)`) y `toByteArray(UTF_8)` con sustitutos sueltos. Si difieren, manda Android (R35-2), con su caso en una lista cerrada, antes de congelar la 3.8».

**C-15. 3.6:**
- **Paso 1:** «el generador ordena dos veces: lo que da `plainTitle(title)`, para la lista y Favoritos, y el título crudo, para los contactos (`EntryQuery.kt:41`). Escribe además qué da `searchHost` para unos 500 hosts, internacionales incluidos».
- **Paso 2:** «copias nuevas `apk-2.0.0.sgbak`, `apk-2.1.0.sgbak`, `apk-2.1.1.sgbak` y `apk-2.1.2.sgbak`, cada una con 2FA, papelera, historial y adjunto. `backup-2.1.2.sgbak` no se toca».
- **Paso 2 bis (R42-1):** «en el caso D, la 3.0 de *release* ejecuta «Comprobar una copia» con `backup-2.1.2.sgbak`, sin importarla: 4 entradas, una por tipo». Se repite en las puertas 1 y 4 y en la 3.24.

**C-16. 3.7:**
- Sustituir la lista por la del plan más la de R46, con lo que se conserva y los textos.
- Paso 3: «Antes de borrar, la matriz de R14-31 pasa a `MatrizDeGuardadoTest`, contra el `VaultStore` de hoy y sin la copia de antes de la 3.0. Sigue verde hasta la 3.13, que la hereda».
- `SubidaEnElSitioFuenteTest` exceptúa `seguridad-antes-de-2-0-` en `AutoBackup.kt`.

**C-17. 3.8:**
- **Reglas por clase de campo**, cada una fijada antes con el oráculo:
  - un enumerado con valor por defecto (`notesFormat`, `sort`) toma ese valor ante uno desconocido o `null`; uno sin él (`type`, `kind`, los colores, los elementos de `types`) se rechaza;
  - un `Int` fuera de 32 bits se rechaza y nunca da la vuelta;
  - un booleano se admite con y sin comillas.
- **Mutaciones por esquema:** cada campo por desconocido, `null`, tipo equivocado y fuera de rango, además de las 20 000 al azar.
- **El mismo lector lee el archivo exterior,** con su Base64, su diferencial y su *fuzzing*.
- «`Texto` no enseña su representación fuera de `texto.rs`».
- **`getrandom`:** dictamen del Abogado, OSV y RustSec; se cambian `funciones-revisadas.txt` y `CrateLicensesTest` para admitirlo solo como dependencia directa; y en ART, dos llamadas distintas y un fallo que da `Interno`, nunca ceros.

### Tramo 1

**C-18. 3.9:** sin cambios, salvo que va a la vez que la 3.10.

**C-19. 3.10:** «Una entrada es la misma si es el mismo hueco **o** si, con el mismo id, solo cambian la carpeta, el último uso o la papelera (`sameButPlace`)». Caso nuevo en el diferencial: una de más de 64 KiB que llega por `reemplazarDatosTemporal` sin cambios.

**C-20. 3.11:**
- «Cambiar la maestra: clave nueva de `azar::llenar`; se sella con ella, se borra y el borrador lleva `termina`». Tests: con el azar inyectado, bytes idénticos al oráculo; y `laClaveViejaNoAbreLoGuardadoDespues`.
- Tests nuevos: `bloquear_mientras_se_abre`, `bloquear_durante_soltar_24_mib`, `un_panico_deja_la_clave_a_cero`, `confirmar_otro_borrador`, `confirmar_no_reserva`, `lo_borrado_no_queda_en_el_almacen`, `una_bloqueada_no_ocupa_sitio` y `mil_guardados_no_crecen`.
- El *fuzzing* `cambios` incluye los cinco que preparan.
- Se mide cuánto vive la clave cuando el bloqueo llega en un guardado de 24 MiB.

**C-21. 3.12:**
- **`borrar_pila`:** «reserva su propio marco (`[u8; ZONA]`) y lo escribe con volátiles; nunca escribe por debajo del puntero de pila. Los límites de la pila se leen una vez por hilo y se guardan. No corre nunca en el hilo principal. La lista de entradas e hilos que borran está en un test, con las de las partes 1 y 2 que llevan secretos. Control: una señal entregada durante el borrado».
- Tests: `bloquearMientrasSeAbre`, `cancelarEntreCambiarYEscribir` y `sinMemoriaAlEntregarElBorrador`.
- Límites con nombre: los marcos por encima de la entrada, las pilas de otros hilos que tocaron el `CharArray` y las copias del Keystore.

**C-22. 3.13:**
- «Bajo el mismo `mutex`, tras cada `confirmar` la lista temporal se vuelve a leer con su revisión, y `reemplazarDatosTemporal` la exige». Tests: `unCambioPorRustYOtroPorLaListaTemporal`; y, para todo el corpus, devolver la lista sin cambios da `null`.
- **`EntradasTemporalesTest`:** «lista los archivos de `app/src/main` que nombran `VaultEntry`, `VaultData` o `EntryVersion`. Al cerrar la parte solo quedan tres grupos, por nombre: el formulario (parte 4), `imports/` (parte 5) y los que crean una entrada nueva (`tools/codes`, `WifiQr.kt`), más sus definiciones». `saveRefusedText`, hoy en `TrashTexts.kt`, entra en la §1.1.
- Entra CR-6, con su test. Desaparece la mención a `held` y `onDiskStill`: se fueron en la 3.7.
- **Puerta 1:** añadir la revisión adversarial del diff de la 3.11 a la 3.13.

### Tramos 2 a 5

**C-23. 3.14:**
- «El orden se compara **solo** con las listas de Android. Con el oráculo de la JVM se comparan los conjuntos».
- **`enlace(url)`** da las dos formas del host, y el índice guarda las dos. Test: toda búsqueda que hoy encuentra una entrada la sigue encontrando; con hosts ASCII, el resultado es idéntico.
- Palabra: categorías L y Nd, no `char::is_alphanumeric`. Las tablas, de la misma versión de Unicode que `unicode-normalization` 0.1.26, generadas por un script, con su atribución.
- A la lista de M-12: `ImportModel.kt:129, 185`, `core/Invisible.kt` y `searchHost`.

**C-24. 3.15 y 3.18:**
- `Fila` lleva `titulo`, `usuario`, `url`, `emisor`, `cuenta` y `palabras` en lugar de `linea`: «Rust da el texto tal cual, con 4 096 unidades como mucho por texto. Kotlin compone la línea como hoy y aplica `plainReportText` al pintar». Tests `filaConTituloHostil` y `fichaConTituloHostil`.
- En `mismoResultadoQueHoy`, los mismos ids; el orden, contra las listas de Android.

**C-25. 3.19:** el sellado y `vault.bin` se entregan por separado (C-5).

**C-26. 3.24:** absorbe la 3.25, que queda como «integrada en la 3.24». El recorrido añade activar la huella. Entra C-15, paso 2 bis.

**C-27. 3.26:** la CI del cierre incluye `emulador-campo`.

### §8 a §12 y el diseño

**C-28. §8.2, sustituir la tabla:**

| Medida | Límite | Desde |
|---|---|---|
| Abrir con la clave y guardar una entrada, 24 MiB, **solo la sesión** | 1,25 | Puerta 1 |
| Lo mismo, la operación entera | 1,25 | Puerta 3 (antes se cuenta) |
| Abrir y guardar, 1 000 entradas | 1,10, o menos de 30 ms | Puerta 3 |
| `lock()` en el hilo principal: sesión libre, ocupada, abriéndose y soltándose | Mediana de 1 ms y nunca más de 5 ms en 1 000 | Puerta 1 |
| Buscar con 10 000 entradas, percentil 95, con el cruce y la lista de ids en Kotlin | 50 ms en arm64. La relación se apunta; más de 1,10, al director | Puerta 2 |
| Primera búsqueda | 1,10 | Puerta 2 |
| Pedir 100 filas | 4 ms en arm64 | Puerta 2 |
| Pico de memoria, Java más nativa, 24 MiB | El de la 2.1.2 | Puerta 3 (antes se cuenta) |
| La bóveda de 24 MiB que hoy abre y guarda en el emulador lo sigue haciendo | Sí | Puerta 1 |

Añadir: «`medidas-arm64` es una JVM en arm64, no ART: ninguna cifra dice lo que tardará un móvil».

**C-29. §9 y §10:** en la §9.1, «Decidido: R43» en cada fila. En la §10, corregir las filas de CR-6 (3.13), `KDF_OUT_OF_MEMORY` (3.2), R14-31 (3.7 y 3.13), R42-1 (3.6) y R6-8 (3.24).

**C-30. §11:**
- En R-2: «si la sesión está ocupada, la clave cae al terminar esa operación».
- Riesgo nuevo, **R-10:** «Restos en la JVM de la lista temporal y de lo mostrado, en memoria liberada. Se cuentan».
- En la §12, lo que esta lista deja sin medir.

**C-31. Notas de corrección en el diseño,** en el mismo commit:
- I-2 (`:486`): `sesionBloquear` es la segunda excepción.
- §5.2: filas por ids.
- §7.4 (`:234`) y §10 (`:312`): sin `serde_json`, con lector propio y su porqué.
- §10 (`:315`): `getrandom` entra en la `.so`.

---

# Tareas que salen

| # | Tarea | A quién | Cuándo |
|---|---|---|---|
| 1 | C-10 a C-17 en el plan | El autor | Ya |
| 2 | El resto de C-1 a C-31, con las notas del diseño | El autor | Después |
| 3 | Cotejo punto por punto | Un revisor que no lo haya escrito | Tras 1, y otra vez tras 2 |
| 4 | Licencia y avisos de `getrandom` 0.4.4 | El Abogado | Ya |
| 5 | Bloque A | Un implementador | R42-4 en verde y su parte cotejada |
| 6 | Bloques B y C | Uno por carril | Además, el caso D en verde |
| 7 | Prefijo de `CLAUDE.md` | La sesión coordinadora | Al unir la 3.7 |
| 8 | Revisión adversarial de la 3.11 a la 3.13 | El revisor adversarial | Puerta 1 |

# Para el dueño (sin nada que decidir)

> El plan de la parte 3 está aprobado con correcciones. Cuando acabe, algún título con símbolos o letras de otros alfabetos puede cambiar de sitio en la lista. Antes de publicar tendrás que instalar la versión firmada e importar ahí tus copias.

# No comprobado

- **La CI #211 no ha terminado.** A las 13:44 UTC, en verde: `build`, `reproducible`, `dependency-metadata`, `emulador-16k` y `ensayo-publicar`. En marcha: `nucleo` y el caso D. Aún no aparecían `prueba-abort` ni `emulador`.
- Las tres hipótesis mías: cómo sustituye Android el UTF-8 malo, si la variante puede abrir `/proc/self/mem`, y cómo reserva `serde_json` (lo digo de memoria).
- Lo que dice la revisión adversarial de kotlinx en cada caso raro: por eso C-17 lo fija antes con el oráculo.
- De los Medios y Bajos aceptados he abierto el código de A2-2, A2-8, A2-10, A2-12, A2-18, A2-20, A2-21, A2-23, A2-24 y A2-25. En los demás me fío de sus citas.
- Ninguna medida: ni el rendimiento, ni el pico de memoria, ni la profundidad de la pila, ni el orden en Android.
- No he leído enteros `director-1.6-cierre`, `-1.7*`, `-1.8`, `-1.9*`, ni los de la parte P.

# Revisión experto-seguridad-cripto

- **Clave nueva al cambiar la maestra:** hoy la dan `Vault.kt`, `changeMaster`, y el `lock()` de `VS:1760`. El plan no la escribía; C-20 la fija con un test.
- **Comprobar y usar los mismos bytes** en la huella: C-5, frente a `VS:916-919` y `:975`.
- **Bloqueo en la ventana más ancha,** mientras se deriva: C-3, frente a `VS:655-660`.
- Hasta que el canario busque claves (C-13), ningún texto dice que bloquear las borra.
- Sin primitivas nuevas. `getrandom` es el aleatorio del sistema, no un algoritmo propio.

# Revisión Ingeniero Móvil Senior

- **Cancelación:** el cálculo cancelable de `VS:1197-1211` deja de ser inocuo con el borrador en Rust; C-4 lo cierra.
- **Sin memoria al arrancar:** `load` (`VS:488-503`) aparta ante un fallo de lectura del formato; C-10 evita que un fallo de memoria del núcleo cuente como tal.
- **Copias:** `AutoBackup.attempt` captura `Exception` y no la falta de memoria (`AutoBackup.kt:986, 1299`): sigue en la 3.2.
- **Borrado de la 3.7:** los nombres están en 20 archivos de `app/src/main` o menos y en más de 20 de tests; la lista de R46 sale de esa búsqueda.

# Revisión Doctor Rust PhD

- `nucleo/src/jni/mod.rs`, `entrada`: un `Err` después del trabajo no lo deshace; de ahí la envoltura que descarta.
- `nucleo/src/manejador.rs`: el turno como marca evita un cerrojo envenenado con la clave dentro. Se copia el patrón.
- `nucleo/src/asignador.rs:132-133`: `total` satura y solo se apuntan reservas; no puede dar un veredicto de «soltado».
- `nucleo/src/cierre.rs`: pasarse de pila es un cierre silencioso; `borrar_pila` mira los límites antes.
- `confirmar` sin reservas es lo que hace seguras las dos fases.

# Textos para el Abogado Digital (revisión final)

- Los de R46 y R47.
- `docs/privacidad.html:45-46`: la subida en el sitio y el botón de A6 dejan de ser ciertos en la 3.0.
- La licencia de `getrandom` 0.4.4, **antes** de la 3.8.
- La atribución de las tablas de Unicode nuevas, si las hay.
- Notas de la 3.0: el orden de algunos títulos (O-6, ya previsto) y la búsqueda por hosts internacionales.

# Para `progress.md`

- **R43** (`director-parte-3-plan.md`): el plan de la parte 3 se aprueba con cambios. D3-1 a D3-11, la opción (a) en las once, con condiciones. D3-11 lleva seis; la nueva: confirmar no reserva ni puede fallar por memoria. `getrandom` está hoy prohibido en la `.so` (`CrateLicensesTest`, `funciones-revisadas.txt`): se cambia, tras el Abogado.
- **R44:** A2-1 a A2-26: 21 aceptados y 5 de otra forma (A2-4, A2-7, A2-19, A2-24 y A2-26); ninguno rechazado. Los Altos son 4 y no 5, comprobados. El host internacional se indexa en sus dos formas.
- **R45:** la 3.7 va tras la 3.1; CR-6 pasa a la 3.13, la 3.22 a la 3.2 y la 3.25 a la 3.24 (24 tareas, sin renumerar). Paralelo: 3.9, 3.10 y 3.14. `backup-2.1.2.sgbak` no se rehace. Se mide en ART el UTF-8 que sustituye. Revisor adversarial otra vez en la puerta 1.
- **R46:** la lista de borrado de la 3.7, aprobada y completada (faltaban `onDiskStill`, `held`, `BiometricRefusal.UPGRADE`, contactos, ajustes y textos de A6). `seguridad-antes-de-2-0-` se sigue reconociendo.
- **R47:** los textos de la 3.1 a la 3.3, literales. Al Abogado final.
- **R48:** con R42-4 en verde y sus apartados cotejados empiezan 3.4, 3.5 y 3.6 (pasos 1 y 3). Con el caso D en verde, 3.1, 3.7, 3.2, 3.3, 3.6 (paso 2) y 3.8. De la 3.9 en adelante, con el plan entero cotejado.
- **R49:** el plan se cierra con C-1 a C-31 aplicados y cotejados por otra mano, sin otra pasada del director. Vuelven siempre la puerta 1 y el cierre, y los ocho casos de la lista.
