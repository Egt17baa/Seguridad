# Ruling R72: los arreglos de la 3.1 y el JDK de la CI

He leído el código de `b9a6ea32`, el plan y el flujo. No he ejecutado nada.

## 1. H-1: aceptado, pero más estricto

**Regla:** «con cabecera, `replace` no lee ni mira el estado» vale solo si la había **al empezar**. Si se empezó sin bóveda y ahora hay una, se rechaza **siempre, también si está abierta**.

El arreglo propuesto deja pasar la abierta. Si, mientras se lee la copia, alguien crea una bóveda o abre la que se ha vuelto a leer, la importación la pisaría igual. Quien pidió importar en un hueco vacío no pidió reemplazar nada.

```kotlin
// checkCanReplace(): Boolean
val vacia = vault == null                       // antes de esperar el mutex
if (vacia) mutex.withLock { if (vault != null || cierraElPaso(leerDelDisco())) throw CryptoFailure(REPLACE_NEEDS_OPEN) }
// … lo demás, igual; devuelve vacia
// replace(), con el mutex tomado y antes de leer el disco:
if (vacia && vault != null) throw CryptoFailure(REPLACE_NEEDS_OPEN)
```

- **Test:** con las dos formas de importar, y en medio `create`, `unlock` y otra importación. Exige `vault.bin` y los adjuntos byte a byte, y que la bóveda abierta siga abierta. Cubre también la primera fila de H-4.
- **Texto:** «Abre la bóveda antes de importar una copia» no es exacto si ya está abierta. Se acepta: el caso es raro, y volver a importar funciona.

**La 3.13 tiene el mismo agujero.** El plan no dice cómo distingue «cerrada mientras se leía la copia», que se guarda, de «encontrada por otra operación», que se rechaza. En los dos casos `abierta` es nula. Se añade a su apartado:
- «`vacia` se decide al empezar, mirando si hay cabecera, y se comprueba con el `mutex` tomado, antes de `sesionNuevaImportada`. No se deduce de `abierta` ni de `preparada`.»
- El test de H-1 pasa a la 3.13 sin cambiar un valor.

## 2. La pantalla: se arregla, en un *commit* aparte tras unir la 3.1

No bloquea: con la regla de arriba no se pierde nada. Pero ahora, al importar, el diálogo se cierra y no se ve que siga en marcha, así que es normal volver a pulsar.

- **El aviso va en el almacén, no en la pantalla:** `importando: StateFlow<Boolean>`, puesto en `importReplace` y quitado en su `finally`. La importación sigue aunque se cambie de pestaña, y un `remember` lo olvidaría.
- `CreateVault` desactiva los dos botones y enseña el círculo que ya tiene. Así vale para todas las pantallas que usan `VaultGate`, sin textos nuevos.
- **Tests:** vuelve a falso con éxito, con error y con cancelación.
- Lo hace el mismo autor, con revisión corta y antes de la 3.13, que toca esos archivos.

## 3. H-5: se acepta una `att/` vacía

La condición pasa a ser «no existe, o su `list()` está vacío». No se borra antes: el cambio de nombre ya sustituye de una vez una carpeta vacía y falla si tiene algo dentro.

- Un `list()` nulo cuenta como «con algo».
- La condición de R70 (ningún `vault.bin.bad-…`) no cambia.
- **Tests:** con una `att/` vacía, vuelve; con un solo archivo dentro, no vuelve y no se pierde nada de ninguna de las dos.
- El KDoc y el plan dicen «en el siguiente arranque», no «en la siguiente lectura».

## 4. H-3: el mismo cambio en los dos, y en un tercero

**Regla:** lo que no se puede saber cuenta como que hay bóveda.

- **`anyVaultFile` y `firstVaultMade`** (`AppContainer.kt:517`): una sola función, `!Files.notExists(…)`. En la duda, no se llena el hueco ni se tocan los ajustes protegidos.
- **`isEmptySlot`** es el que más importa. Hoy, si la carpeta no se puede listar, dice «vacía», y eso permite borrar la bóveda sin maestra ni nombre. Pasa a:
  ```kotlin
  val names = dir.list() ?: return Files.notExists(dir.toPath())
  ```
- **Tests:** el enlace a sí mismo de la revisión, y un archivo normal en el sitio de la carpeta: `KEPT_DAMAGED`.
- `VaultFileWritesSourceTest` cambia otra vez su lista de líneas permitidas. Va en esta ronda.

**H-2, H-4 y H-6,** como los propone la revisión. Después, repaso corto solo del diff y unión.

## 5. El JDK de la CI

**La CI sigue parada.** Confirmo lo decidido: ni reintentos en bucle, ni otro sitio, ni otra versión para esquivarlo. Lo he mirado una vez, a las 23:58 UTC, y seguía apagado. No consta que ningún JDK esté alterado, ni que no lo esté.

**Lo que he visto en el flujo:**
- `setup-java` comprueba la firma, pero **solo avisa** si falla, porque no se pide `verify-signature: true`. La suma que compara viene de la misma API que está apagada.
- Los trabajos con `java-version: 21` a secas usan el JDK que ya trae la máquina, sin comprobar nada.
- **`firma` no instala ningún JDK.** `apksigner` corre, con la clave delante, con el Java de la máquina de GitHub, que según su README es el 25. Es lo más importante de todo esto.

**Qué exijo antes de volver a confiar en ese JDK:**
1. El comunicado final de Adoptium: qué se tocó, entre qué fechas, y si afecta a los binarios, a la compilación o a la clave de firma. Que la API vuelva no basta.
2. Que la firma GPG sea válida con la clave `3B04D753…65F8F04B`, siempre que el comunicado no la dé por comprometida.
3. Que el SHA-256 coincida con el que GitHub calculó para ese archivo en la *release* de Adoptium, y que la fecha del archivo sea anterior al incidente. No lo he podido mirar: esta sesión no tiene acceso a ese repositorio.

**Qué comprueba la CI desde entonces: el SHA-256 fijado.** La firma acepta cualquier cosa que ellos firmen, también algo malo; la suma, solo ese archivo. La firma se comprueba una vez, al fijarlo.
- `scripts/jdk.sh`, como `android-sdk.sh`: dirección y SHA-256 en `sdk-versions.properties`, para x64 y arm64. Así tampoco depende de esa API.
- Lo usan **todos** los trabajos que ejecutan Java, también los que no lo piden hoy: `firma`, `ensayo-firma` y `comprobar-firma`.
- `WorkflowHardeningTest` exige que ningún trabajo use el Java de la máquina.
- Se puede escribir ya; la suma se pone cuando se cumplan los tres puntos.

**Puerta de la etiqueta `v3.0.0`:** además, compilar el mismo *commit* con el OpenJDK 21 de Ubuntu y comparar el APK sin firmar, byte a byte, con el de la CI. Dos JDK de distinta procedencia que dan lo mismo valen más que cualquier suma. No consta que hoy salgan iguales. Si no lo son, vuelve a mí con la diferencia.

**Si el comunicado dice que hubo binarios alterados,** vuelve a mí el mismo día, con tres preguntas:
- si alcanza a las versiones ya publicadas;
- si la clave antigua pasó por uno, porque hasta la 2.1.3 la CI compilaba con ella delante;
- con qué JDK se creó la clave nueva.

**Mientras tanto,** el trabajo local sigue. Si la CI es lo único que falta para la puerta del tramo 1 y Adoptium no ha dicho nada, vuelve a mí. El recurso sería el OpenJDK de Ubuntu, solo para probar y nunca para una versión.

## Coste si me equivoco

- **1:** una importación rechazada de más. Se repite, y la copia sigue ahí.
- **4:** con un fallo raro del disco no se puede crear o borrar hasta reiniciar. No se pierde nada.
- **5:** días sin emulador en la CI, y unos 200 MB más de descarga por trabajo (estimado).

## Quién

- **Autor de la 3.1:** los puntos 1, 3 y 4 ahora; el 2, después.
- **Coordinadora:** la 3.13 en el plan, el comunicado de Adoptium y a quién le toca `scripts/jdk.sh`.

## Revisiones

- **experto-seguridad-cripto:** en la duda, ni se pisa, ni se borra, ni se da por vacío. La clave de firma deja de pasar por un Java sin comprobar.
- **Ingeniero Móvil Senior:** el aviso de importación vive lo que la operación, no lo que la pantalla.
- **Doctor Rust PhD:** no aplica.

**Textos para el Abogado Digital (revisión final):** ninguno nuevo. `REPLACE_NEEDS_OPEN` puede salir con la bóveda ya abierta (punto 1). Si el incidente alcanzara a algo publicado, el aviso pasa antes por el Abogado.

### Para `progress.md`

**Ruling R72 (24-12-2026):** H-1 de la 3.1, más estricto que la propuesta: si la importación empezó sin bóveda y ahora hay una, se rechaza siempre, también abierta (`vacia`, decidido antes de esperar el `mutex`). La 3.13 tenía el mismo hueco: se añade la regla y hereda el test. La pantalla, en un *commit* aparte tras unir y antes de la 3.13: `importando`, en `VaultStore`. H-5: una `att/` vacía no impide que vuelva la apartada. H-3: lo que no se puede saber cuenta como que hay bóveda, en `anyVaultFile`, `firstVaultMade` e `isEmptySlot`; este último permitía borrar sin maestra si la carpeta no se podía listar. JDK: la CI sigue parada hasta el comunicado de Adoptium. Antes de fiarse: comunicado, firma GPG y SHA-256 contrastado con la *release*, con fecha anterior al incidente. Después, `scripts/jdk.sh` con el SHA-256 fijado en todos los trabajos con Java, también `firma`, que hoy firma con el Java de la máquina. Puerta de la etiqueta: el mismo APK sin firmar con el OpenJDK de Ubuntu.
