# Ruling R70: las cinco dudas de la 3.1 y las tres de la ronda de la 3.4

**Decisión.**
- **La 3.1** (`26c8f01f`) no va todavía a su revisión. Antes, una ronda corta con A1 a A5, en su árbol; después, la revisión independiente, completa y sola.
- **La ronda de la 3.4** (`a41ba404`) vale. Su repaso sigue y nada de B lo frena.

He leído el código de las dos ramas. No he ejecutado nada.

---

## A. Tarea 3.1

### A1. Los tres tests en rojo: se quita `vaultFile.mkdirs()`

**Siguen probando lo mismo.** El fallo no lo pone el directorio, sino `saveHook`: escribe el archivo antiguo y lanza «disco lleno» al guardar. Además no pueden dar verde sin llegar ahí. La ayuda borra `vault.bin` al empezar, así que solo si ha corrido `saveHook` se cumple `assertArrayEquals(old, vaultFile.readBytes())`.

Lo que se pierde es el camino de entrada, que ya no existe. Un `IOException` da `Locked`, y eso lo cubren `crearConLockedSinCabeceraSeRechaza` y los dos de importar.

- Entran en la lista cerrada, por su nombre: cambia el montaje, no los valores.
- Hay que corregir el KDoc de `falloEnHuecoVacio`: ya no es «una bóveda que no se pudo leer al arrancar», sino un hueco vacío en el que falla el guardado.
- No se espera a que la 3.7 borre la clase.

### A2. RT-22 y el texto de R47: se arregla ahora, en la 3.1

Sin esto, el texto casi nunca se ve: la pantalla pregunta a la guardia al dibujarse y otra vez justo antes de crear. El consejo que sale en su lugar es falso si solo hay una bóveda.

**Regla:** la guardia pregunta por las **otras** bóvedas. De la que se está mostrando se encarga el almacén, que desde esta tarea vuelve a leer antes de escribir.

```kotlin
private fun anyVaultFile(salvo: String? = null) = registry.vaults.value.any { it.id != salvo && File(registry.dirOf(it.id), "vault.bin").exists() }

suspend fun mayFillEmptySlot(): Boolean = withContext(Dispatchers.IO) {
    val id = activeId // Una sola lectura: el estado y la excepción son de la misma bóveda.
    canAddVault() || (slot(id).store.state.value is VaultState.NoVault && !anyVaultFile(salvo = id))
}
```

- **No cambian** `canAddVault` (que usa «Bóveda nueva»), `settingsEditableNow` ni `newVault`.
- **RT-22 no se debilita:** si otra bóveda tiene archivo, se sigue rechazando. Con la única dañada, quien tenga el móvil no gana nada: si apartar funciona a la primera, ya podía crear una.
- **Tests,** en `AppContainerVaultsTest`. No hace falta inyectar `mover`: se arranca sin archivo y después se escribe un `vault.bin` ilegible.
  - Una sola bóveda: `mayFillEmptySlot()` es verdadero (hoy, falso) y `canAddVault()` sigue falso.
  - Con otra que tiene archivo: falso.
  - Los de RT-22 que ya hay no se tocan.
- `AppContainer.kt` entra en los archivos de la tarea. Cambia una línea de la lista permitida de `VaultFileWritesSourceTest`.
- **Límite con nombre:** en ese estado, «Bóvedas» y Ajustes siguen diciendo «abre antes una de las que tienes», y Ajustes puede decir también «aún no tiene archivo». Para llegar ahí tiene que fallar un cambio de nombre dentro de la carpeta privada. La pestaña Bóveda, que es donde se arregla, dirá la verdad.

### A3. Devolver la carpeta de adjuntos

**Regla:** la carpeta apartada sola vuelve solo si, además de lo que ya se pide, **no hay ningún `vault.bin.bad-…`** en la carpeta de esa bóveda.

**Por qué basta:**
- Los adjuntos solo se abren con las claves de su bóveda. Si la carpeta es de otra que aún se puede recuperar, esa otra es un `vault.bin.bad-…`.
- Si no hay ninguno, no queda nadie más a quien quitársela. Al borrar una bóveda se borran también sus apartados (`destroyLocked`), y al importar encima, sus adjuntos se recogen igual.
- No usa la hora ni compara sellos, así que un reloj hacia atrás no la rompe.

**Dónde:** una condición más en `devolverAdjuntos`. `keepAside` se queda como está: elige el nombre con el sello de la carpeta sola, y eso nunca borra nada.

**Tests,** en `ApartarTest`:

```kotlin
@Test fun laCarpetaDeOtraBovedaNoVuelve()             // los cuatro pasos de D-2; reiniciar, abrir y dejar pasar el recolector: att.bad-A intacta, byte a byte. También con la hora hacia atrás
@Test fun conUnaBovedaApartadaAntesLaCarpetaNoVuelve() // vault.bin.bad-1000 de antes y att.bad-5000 sola: no vuelve, la bóveda abre, el adjunto da su error y no se borra nada
```

El primero tiene que verse en rojo antes del arreglo. `laCarpetaApartadaVuelveSiElArchivoSeLeeBien` sigue igual, en verde.

**Límite con nombre:** si esa bóveda ya tuvo antes un archivo dañado apartado, la carpeta sola no vuelve por sí misma. Los adjuntos dicen que están dañados y sus archivos siguen en el móvil.

### A4. `VaultFileWritesSourceTest`: se amplía ahora

- A `otherWrites` se le añade `|\bmover\(.*,\s*file\s*\)`. Hoy ninguna línea del almacén casa con ella (comprobado).
- Dos contrapruebas más: `mover(otro, file)` y `mover(apartado(file, "1"), file)`.
- Exige más, no menos. Entra en la lista de tests que cambian.

### A5. Sin memoria al borrar restos: se acepta

Solo se salta la limpieza, que se repite en el siguiente arranque. Lo que sigue no depende de ella: cada importación usa una carpeta con nombre al azar. Cerrar la app ahí era peor.

Falta su test: `sinMemoriaAlBorrarRestosArrancaIgual`, con el fallo en el primer salto a `io`, como en `InternoTest`. La bóveda tiene que quedar `Locked` y abrirse, y los restos, irse en el arranque siguiente.

### Lista cerrada de la ronda

| Archivo | Qué cambia |
|---|---|
| `VaultStore.kt` | `devolverAdjuntos`, una condición |
| `AppContainer.kt` | `anyVaultFile(salvo)` y `mayFillEmptySlot`, con su KDoc |
| `CopiaAntesDe30Test` | La ayuda y su KDoc |
| `VaultFileWritesSourceTest` | La expresión, dos contrapruebas y una línea permitida |
| `ApartarTest` | Tres tests nuevos |
| `AppContainerVaultsTest` | Los de A2 |

**Antes de la revisión:** `:app` y `jvm-check` enteros sin fallos, y también `assembleDebug` y `lintDebug`, que el informe dice que no se ejecutaron. El emulador, con la CI de la unión.

**Coste si me equivoco:**
- A2: se abre un camino para llenar un hueco. Lo paran `createLocked` y `replace`, que releen, y los tests de RT-22.
- A3: unos adjuntos que podían volver se quedan apartados. No se borra ninguno.

**Quién:** quien hizo la 3.1. La coordinadora pasa al plan la regla de A3, los archivos y las filas nuevas de la tabla.

---

## B. Ronda de la 3.4

### B1. `addAttachment` y `exportBackup` en `Dispatchers.IO`: vale

Corrige R68-7, que estaba mal escrita. La regla es: **cada llamada, en el hilo en que la hace su pantalla.** Lo he comprobado en `VaultAttachments.kt:71` y en la exportación de `VaultBackup.kt`. Las demás siguen en el principal.

### B2. La clave del adjunto en Base64: que se juzgue, pero no en `claves-java`

R68-3 nombra solo la de bytes, así que se hizo lo que decía. Pero esa clave ni se pinta ni se copia, y contarla sin juzgarla la deja sin puerta.

- Entra en el veredicto **`java`**, que está en `informa` y pasa a `exige` en la puerta del tramo 3. No va a `claves-java`: hasta que la lista esté en Rust, esa clave viaja en el JSON.
- Es una condición en `Recorrido.kt` y un caso en `JuicioTest`.
- Va con lo que devuelva el repaso. Si no devuelve nada, en el primer cambio del canario antes de la 3.13. No frena la unión.

### B3. La cuarta copia en UTF-8: basta con contarla, con una regla para la puerta 1

**Lo que consta** (registro de la pasada 6): antes de copiar no hay ninguna. Tras copiar hay dos y, tras bloquear, una. Es solo de la contraseña, que es lo único que se copia. Ninguna está en un bloque del núcleo, ni vivo ni soltado, y no sale en las otras nueve pasadas.

**Causa muy probable,** leída en el código público de Android 13 y 16, sin probarla aparte: al copiar, `TextUtils.writeToParcel` escribe el texto en UTF-8 en un búfer nativo, y ese búfer se suelta sin borrar si no está marcado como sensible. La interfaz del portapapeles (`IClipboard`) no lo marca. Es Android, no Clavero.

**Hay que decidirlo ya,** porque si no la puerta 1 saldría roja alguna vez por azar. Regla, antes de pasar `bloqueada` a `exige` en la 3.13:

- Se cuentan aparte, en su propia línea y sin dar fallo, solo las copias que cumplan **las cuatro** cosas: del campo copiado, en UTF-8, tras el paso de copiar, y en memoria nativa que el núcleo nunca ha dado.
- Cualquier otra copia en UTF-8 sigue siendo fallo. El núcleo escribe en UTF-8, así que una en un bloque suyo, vivo o soltado, o en una pila, puede ser nuestra. Si aparece, vuelve a mí.
- **No se añade un testigo que también se copie:** reutilizaría el sitio de la contraseña y podría tapar justo lo que se busca.
- Lleva su caso en `JuicioTest`. En las 30 pasadas de R68-5 se apuntan la forma y el paso. El límite va a R-13.

**Las tres pasadas con un campo por encima del testigo** (1, 6 y 7) ya están explicadas: es la copia de abrir (R68-1). Se va con el `CharArray` de la 3.13 y se exige en la puerta 1. No se investiga más.

**Coste si me equivoco:** se toleraría una copia que no es del portapapeles. Tendría que ser de la contraseña, en UTF-8, posterior al copiado y fuera de todo bloque del núcleo.

**Quién:** quien lleva la 3.4. La regla de B3 va en la 3.13.

---

## No consta

- El estado de A2 en una pantalla real: leído en el código, sin ejecutar.
- La causa de B3: ningún experimento la confirma.
- El canario en Android 16: falta la CI de la unión.

## Revisiones

- **experto-seguridad-cripto:** A2 mantiene RT-22 frente a otras bóvedas; A3 evita que el recolector borre lo de otra bóveda; B2 y B3 no quitan ningún control del núcleo.
- **Ingeniero Móvil Senior:** en A2, el estado y la excepción salen de una sola lectura de `activeId`; B1 sigue el hilo real de cada pantalla.
- **Doctor Rust PhD:** sin cambios en Rust. B3 conserva como fallo todo UTF-8 en bloques o pilas del núcleo.

## Textos para el Abogado Digital (revisión final)

- Ningún texto nuevo. El de R47 pasa a verse de verdad en «Crea tu bóveda» y en «Importar copia».
- Con nombre: `VAULT_NEW_NEEDS_OPEN`, en «Bóvedas» y en Ajustes, y `VAULT_EMPTY_NOTHING_TO_COPY`, en Ajustes, no son exactos si la única bóveda está dañada y no se puede apartar.

### Para `progress.md`

**Ruling R70 (24-12-2026):** la 3.1 (`26c8f01f`) lleva una ronda corta antes de su revisión independiente. A1: los tres de `CopiaAntesDe30Test` entran en la lista cerrada; se quita `vaultFile.mkdirs()` y se corrige el KDoc, porque el fallo lo pone `saveHook`. A2: `mayFillEmptySlot` mira si **otra** bóveda tiene archivo; la propia la relee el almacén; `canAddVault` y los ajustes no cambian. A3: la carpeta de adjuntos apartada sola vuelve solo si no hay ningún `vault.bin.bad-…`, con los tests `laCarpetaDeOtraBovedaNoVuelve` y `conUnaBovedaApartadaAntesLaCarpetaNoVuelve`. A4: `VaultFileWritesSourceTest` ve también `mover(…, file)`. A5: aceptado, con su test. La ronda de la 3.4 (`a41ba404`) vale. B1 corrige R68-7: cada llamada va en el hilo de su pantalla. B2: la clave del adjunto en Base64 se juzga en `java`, no en `claves-java`. B3: la copia en UTF-8 de la contraseña viene muy probablemente del portapapeles de Android (leído, sin probar); desde la puerta 1 se cuenta aparte solo si es del campo copiado, en UTF-8, tras copiar y fuera de todo bloque del núcleo; cualquier otra es fallo. Sin testigo copiado.
