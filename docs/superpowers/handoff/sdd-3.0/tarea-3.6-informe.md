# Tarea 3.6: las copias de la 2.x y el punto de partida, a medias (1-1-2027)

**Hecho**
- **Copias de la 2.0.0, la 2.1.0 y la 2.1.1 en Android 16,** por su APK publicado, en la CI #223 (`copias-2x`). Sus sumas, en `README.txt`. La 3.0 las lee, las comprueba y las importa enteras, y el oráculo lee lo mismo.
- **La rota de Android 13 de la 2.0.0,** con un adjunto: `BACKUP_DAMAGED`, y fuera de ese adjunto está entera.
- **Las medidas de `boveda3`,** en `medidas-parte-3.md`. Con 24 MiB ninguna de las dos versiones cabe en 256 MiB.

**Falta**
- **La 2.1.2 en Android 16 y la rota de la 2.1.2 en Android 13, con tres adjuntos.** Las dos filas fallaron en la CI #223:
  - Android 16: el aviso de Android de que otra app no responde tapaba el buscador, a los 18 s.
  - Android 13: las dos maestras no quedaron iguales («No coinciden»). El guion no dejó aviso del largo de «Repítela», así que lo torcido fue casi seguro el primer campo. El registro no dice si fue el teclado de la imagen o escribir sin el foco.
- **El paso 2 bis** y `medidas-arm64`: en la CI.

**Los guiones, tras esos dos fallos** (probados con dobles, no en un emulador):
- **El aviso:** si es de otra app, se toca «Wait», cinco veces como mucho, y se dice. Si es de Clavero, falla. Si Android no dice de quién es, no se toca.
- **La calma:** antes de empezar se espera, 180 s como mucho, a que la carga baje del número de procesadores.
- **Las teclas:** no se escribe sin que una lectura diga que el campo tiene el foco. Un campo con otro largo se vacía y se escribe otra vez, y las dos maestras también si la app dice «No coinciden»: dos repeticiones como mucho. El registro dice los largos y el teclado de Android, nunca el texto.
- **La matriz de `copias-2x`** tiene ya solo las dos filas que faltan.

**`seCompruebanYSeImportan`** esperaba `true` de `importReplace`, que dice si se descartó una petición pendiente, no si ha ido bien (`VaultStore.kt:1702`). En una bóveda nueva es `false`. El test no había corrido nunca con copias.

**En rojo hasta que entren las dos copias de la 2.1.2:** `CopiasReales2xTest` y `DatosAnterioresPorRustTest.cadaArchivoRealTieneSusTests`. Sin esas dos en la lista, los 4 tests del primero pasan en la app y en `jvm-check`.
