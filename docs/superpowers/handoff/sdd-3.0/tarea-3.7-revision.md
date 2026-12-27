# Revisión de la 3.7

**Veredicto: se une con arreglos.** Bloquea uno: M-1. Vale para `88608c28` más `2344f81f` (R78).

No he encontrado pérdida de datos ni claves sin borrar en el código entregado. `2344f81f` cumple los cinco puntos de `director-parte-3-r78.md` y no trae hallazgos nuevos.

## Crítico y Alto

Ninguno.

## Medio

### M-1. El trabajo `emulador-subida` (caso D) falla siempre en la preparación

- **Dónde:** `scripts/emulador/subida.sh:80`. Lee `CORE_COPY_PREFIX` de `AutoBackup.kt` con `texto_de`, y esa constante se ha borrado en esta tarea. Sigue así en `2344f81f`.
- **Precondición:** lanzar el caso D sobre esta rama.
- **Consecuencia:**
  - `texto_de` llama a `falla` (`comun.sh:39-43`) y el guion acaba antes del primer paso. Falla en rojo, no da un verde falso.
  - El caso D (2.1.2 → 3.0 por copia) es puerta de la parte 3, y el plan manda conservar su guarda de `subida.sh:693`.
  - El informe del autor dice «sin tocar `scripts/`» y no lo avisa.
- **Comprobado ejecutando el lector de constantes:** con `40c510ba` da `seguridad-antes-de-3-0-`; con `88608c28`, código 1 y sin salida. No he ejecutado `subida.sh` entero.
- **Arreglo mínimo:** `prefijo="seguridad-antes-de-3-0-"` literal en la línea 80, con un comentario que diga que la app ya no lo tiene. Después, lanzar `emulador-subida`.
- **Recomendable:** un test que compruebe que cada constante que pide `texto_de` existe en su archivo. Las otras que lee `subida.sh` de la app (`VaultsTexts.kt` y las de ruta directa) existen.

## Bajo

### B-1. `BorradosTest` sigue sin ver un borrado inalcanzable en la misma línea

- **Dónde:** `BorradosTest.kt:25` (`salto`) y `:79`. La sospecha solo mira la línea anterior.
- **Comprobado ejecutando:** repetí el fallo del autor (función sin resultado y `return.also { key.fill(0) }` en las cuatro salidas) y actualicé las filas, como hizo él. `BorradosTest` da **OK (3 tests)**. Solo avisa si nadie toca la tabla.
- **El compilador tampoco lo dice por defecto:** Kotlin 2.5.0 compila sin avisos. Con `-Wextra` sí sale «unreachable code» en las cuatro. Ningún `.kts` ni `.properties` del proyecto lo activa.
- **Hoy protege otra cosa:** `unlockWithKeyLocked` devuelve `Boolean`, y con ese tipo `return.also {…}` no compila. El valor no lo usa nadie; si alguien lo «limpia» a `Unit`, la protección se va.
- **Arreglo mínimo:** que `borrados()` marque como sospecha `\b(return|break|continue)(@\w+)?\s*\.` en la propia línea, con su caso en `unBorradoQueNoSeEjecutaSeVe`. R78 dice que «no hace falta nada más», así que lo decide el director. No bloquea.

### B-2. Cinco borrados solo los defiende la comparación de texto

- **Comprobado ejecutando:** quité cada borrado por separado y pasé 491 tests. En estos cinco solo cae `BorradosTest`:

| Salida (`VaultStore.kt`) | Qué queda sin borrar |
|---|---|
| `unlockWithKeyLocked`, primer `!active()` (`:818`) | La clave de la huella |
| `unlockWithKeyLocked`, último `!active()` (`:878`) | Lo mismo |
| `unlockLocked`, `!active()` tras derivar | La clave de datos |
| `unlockLocked`, `catch OutOfMemoryError` y `catch Throwable` | Lo mismo |

- Junto con B-1, un error como el del autor en `:818` o `:878` puede pasar inadvertido.
- El `key.fill(0)` del rechazo de una versión antigua también se puede quitar sin que caiga otro test, pero ahí no importa: lo cubre el `catch` exterior de `unlockWithKey`.
- Es un hueco anterior a esta tarea; el código de ahora está bien.
- **Tests que faltan:** escribí dos y los probé. Son verdes con el código entregado y rojos con `return.also`:
  1. `active = { false }`, `unlockWithKey(key)`: bloqueada y clave a cero.
  2. Un `compute` que desactiva la bóveda en su tercer trabajo (volver a cifrar): bloqueada, clave a cero y archivo igual byte a byte.
- Los dos caben en `ActiveGateTest`. Para `unlockLocked` haría falta un gancho que entregue la clave derivada.

### B-3. Los temporales de antes de la 2.0 sí se borran por nombre

- **Dónde:** `AutoBackup.kt:1249-1262`, frente a su KDoc nuevo (`:115-118`, «never listed nor deleted by name») y al texto de Ajustes «nunca otros archivos de la carpeta» (`SettingsScreen.kt:405-409`).
- **Precondición:** elegir para la 3.0 la carpeta de la 2.x, con la 2.x aún instalada.
- **Consecuencia:** se borran los `seguridad-antes-de-2-0-….sgbak.tmp`, y también los temporales automáticos y de importar de la 2.x. `folderShared` solo conoce las bóvedas de esta app, así que puede borrar uno reciente que la 2.x esté escribiendo. Esa copia de la 2.x fallaría. **Ninguna copia completa se borra.**
- **Comprobado:** solo leyendo. El comportamiento es anterior, y `aCutUpgradeCopyGoesWithTheNextRotation` lo fija por orden del plan.
- **Arreglo mínimo:** corregir el KDoc a «las completas nunca; las cortadas (`.tmp`), sí». La frase de Ajustes, al Abogado.

### B-4. Textos publicados que dejan de ser ciertos y el informe no lista

- `README.md:415` y `:496` citan el botón antiguo («…y de antes de la 2.0»). `README.md:531` prueba el paso a la 2.0 instalando encima.
- `docs/privacidad.html:46` también describe un borrado que ya no ocurre: «Las de antes de la 2.0 que la app tiene apuntadas […] se borran igual». La 3.0 no apunta ninguna.
- **Comprobado:** leyendo. **Arreglo:** añadirlos a la lista del Abogado.

## Info

- **I-1.** La sobrecarga `writeBackup(out, ByteArray, …)` (`Backup.kt:153-154`) solo la llama ya la otra `writeBackup`: puede ser privada.
- **I-2.** `UPGRADE_COPY_PREFIX` queda en `main` sin más uso que su declaración. Lo pide el plan.

## Los seis puntos del encargo

1. **Pérdida de datos:** nada nuevo.
   - Una v2, una v3 o un archivo sin versión, sueltos, se rechazan antes de derivar y quedan byte a byte.
   - Dentro de una copia se importan y se guardan como v4.
   - Un apunte fallido no recoge adjuntos.
2. **Lo que se quita:** ninguna referencia viva en `app/src/main`. Fuera queda M-1.
3. **Borrado de claves:** leídas todas las salidas de `unlockLocked`, `unlockWithKey` y `unlockWithKeyLocked`, y `commit` y `opened`; todas borran o guardan la clave. La maestra la borra quien llama (`VaultScreen.kt:484-497`; `VaultPickerScreen.kt`, `finally`).
4. **Huella, reloj y 7 días:** solo cambia `UNSUPPORTED`, antes del reloj, como pide el plan. `StaleBiometricKey`, igual.
5. **Tests:** los cambiados y borrados cuadran con la lista del plan y con R78. No he visto ninguno relajado.
6. **Textos de la app:** coinciden con la tabla del plan, con el reparo de B-3.

## Qué he ejecutado

Con el compilador suelto y JUnit, en una copia mía de `88608c28`, sin Gradle. La copia ya está borrada.

- **Base:** 1 288 tests (`vault`, `AppContainer*`, `redteam` y dos clases más), 0 fallos.
- **R78 (`2344f81f`):** `ContactsViewTest`, `SubidaEnElSitioFuenteTest`, `VaultV3Test` y `CaracterizacionTest`: 97 tests, 0 fallos. `CaracterizacionTest.boveda` ya está en verde.
- **24 cambios a propósito** con resultado, cada uno contra 491 tests. Además de los borrados de B-2:

| Cambio | Fallos |
|---|---|
| Sin el rechazo antes de derivar | 4 |
| Aceptar sueltas la v3 / la v2 / sin versión | 4 / 6 / 9 |
| Reloj antes que la versión | 5 |
| No pasar por la marca del reloj al abrir con la maestra | 3 |
| Apunte obligatorio, con la maestra / con la huella | 12 / 1 (la matriz) |
| Recoger adjuntos aunque falle el apunte | 2 |
| Importar solo v4 | 22 |
| Exportar con la bóveda bloqueada | 2 |
| Borrar las copias `-2-0-` completas | 2 |

## Qué no he comprobado

- `subida.sh` entero, el emulador y nada en un móvil.
- `:app:testDebugUnitTest`, `jvm-check` enteros y `lintDebug`: son la puerta de R78 y los ejecuta el autor. Tampoco los tests de `ui/`.
- Un cambio más (que las `-2-0-` dejen de contarse como sin apuntar) terminó, pero borré la copia antes de leer su resultado: no cuenta.
- La muerte real del proceso a mitad de una escritura: solo leída. No cambian `save` ni `saveBookkeeping`, salvo lo que tenían de la subida.

## Revisión experto-seguridad-cripto

- El rechazo va antes de Argon2id (`VaultStore.kt:715`) y, con la huella, antes de usar la clave (`:823`). La huella no se desactiva.
- No cambian formatos, datos asociados ni primitivas.
- La atadura de la versión sigue probada con `VaultCrypto` (`VaultV3Test`, `VaultTamperTest`).
- Pendiente: B-1 y B-2.

## Revisión Ingeniero Móvil Senior

- Exclusión mutua, `NonCancellable` y las comprobaciones de `epoch` y `active()` siguen donde estaban. Derivar y cifrar siguen en `compute`.
- MASVS-STORAGE: ninguna copia completa ajena se borra. MASVS-AUTH: sin huella para lo que no es v4.
- Un `settings.json` con `copiaAntesDe30` se sigue leyendo.
- Pendiente: M-1, que es de la CI.

## Revisión Doctor Rust PhD

No aplica: no cambian `nucleo/` ni el puente. Los tests usaron el `.so` que ya estaba compilado.

## Textos para el Abogado Digital (revisión final)

- Los de la tabla del plan y sus ocho líneas del anexo.
- `docs/privacidad.html:45-46`: el paso al formato nuevo con su copia, el borrado de las de antes de la 2.0 y el nombre del botón.
- `README.md:124`, `:415`, `:496` y `:531`.
- `SettingsScreen.kt:405-409`, «nunca otros archivos de la carpeta»: no cuenta los temporales cortados (B-3).
- Se retira «No se pudo guardar: hace falta la contraseña maestra o ya existe una identidad»; sale «No se pudo guardar», que ya existía.


---

# Repaso de los arreglos de la 3.7 (`14ff9742`)

**Veredicto: se une.** No falta nada que bloquee. Queda pendiente lanzar `emulador-subida` en la CI: ni el autor ni yo hemos ejecutado el guion en un emulador.

Lo he probado con JUnit directo, en una copia mía ya borrada. Sin tocar nada: 20 tests de las cuatro clases cambiadas, 0 fallos.

## M-1: cerrado
- `subida.sh:81` lleva el prefijo escrito, así que la preparación ya no pide la constante borrada.
- **`ConstantesDeLosGuionesTest` ve todas las llamadas.**
  - Con la línea antigua cae y nombra `CORE_COPY_PREFIX`.
  - Rompí uno a uno 39 nombres en los guiones y cayó las 39 veces. Ahí están todas las llamadas con el nombre escrito, los tres `PROVOCAR_*` que pasan por `read -r nombre` (`fa0-10.sh:180-182`) y tres de los seis `PASO_*` del `for` (`fa0-10.sh:218`).
- Una llamada que no entiende es un fallo, no un salto. La expresión que busca la constante es la misma que la de `emulador.py:1078`.
- Un cambio solo en `scripts/` vuelve a lanzar los tests: esa carpeta es entrada en `app/build.gradle.kts:339` y `jvm-check/build.gradle.kts:86`.

## B-1: cerrado
Repetí el fallo del autor: función sin resultado y `return.also { key.fill(0) }` en las cuatro salidas. `BorradosTest` cae sin tocar la tabla y también con las filas copiadas, que antes lo dejaba en verde.

**Info, no bloquea:** partido en dos líneas (`return.also {` y debajo `k.fill(0)`), la fila no dice `INALCANZABLE`, aunque sí enseña `if (a) return.also` como bloque. `BorradosTest.kt:81` mira solo la línea del borrado; bastaría con mirar también `abre`.

## B-2: cerrado para la huella
- Con el fallo del autor caen tres tests de `ActiveGateTest`, los dos nuevos entre ellos.
- Quitando solo el primer borrado por `!active()` cae `aFingerprintForAVaultNoLongerShownWipesItsKey`. Quitando solo el último, `aSwitchWhileTheVaultIsEncryptedAgainWipesTheKey`.
- Las tres salidas de `unlockLocked` siguen defendidas solo por la comparación de texto. El informe del autor lo dice como límite, hasta la 3.13. Me parece aceptable: el código de hoy las borra.

## `LimitedMarkupTest`: no se ha relajado
- Mantiene el tope de 200 ms, las mismas entradas y las mismas aserciones. El lector trabaja en un solo hilo, así que el tiempo de CPU mide todo su trabajo.
- Con el lector hecho cuadrático cae: 6840 ms de CPU. El test antiguo, con reloj, también caía (1855 ms).
- Lo único que deja de contar es la espera y el trabajo de otros hilos, como el recolector de memoria.

## Lo demás
- El KDoc de `AutoBackup.kt:115-118` ya es cierto (B-3).
- `writeBackup` privada compila (I-1).
- Los textos de B-4 están en la lista para el Abogado.

**No comprobado:** `subida.sh` en un emulador, y `:app`, `jvm-check` y `lintDebug` enteros. El árbol del autor tiene ahora cambios sin *commit* en `AppContainer.kt` y `AppContainerVaultsTest.kt`; no son míos ni entran en este repaso.
